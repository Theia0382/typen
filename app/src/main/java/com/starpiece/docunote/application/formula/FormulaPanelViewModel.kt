package com.starpiece.docunote.application.formula

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.common.logging.NoOpLogger
import com.starpiece.docunote.domain.document.model.FormulaPiece
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorResult
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.FormulaTarget
import com.starpiece.docunote.domain.editor.orderSelectionByDocumentPosition
import com.starpiece.docunote.domain.formula.FormulaDisplay
import com.starpiece.docunote.domain.formula.FormulaRequest
import com.starpiece.docunote.domain.formula.FormulaTypesetResult
import com.starpiece.docunote.domain.formula.FormulaTypesetter
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "FormulaPanel"

/**
 * 수식 편집 패널의 상태 보유자 — 소스 · 표시 형식 · 미리보기 · 진단을 갖고, 성공한 조판마다 문서의 그 수식을 고친다(ADR-0289).
 *
 * # 조판
 *
 * 소스 · 표시 형식이 바뀔 때마다 조판을 요청한다. 단일 소비 코루틴이 최신 요청 하나만 받아([Channel.CONFLATED]) 작업 스레드
 * ([typesetDispatcher])에서 조판 포트를 부른다. 기다리는 스레드를 인터럽트하지 않는다 — 조판 포트는 인터럽트를 시간 초과와 같이
 * 처분해 작업자를 버리므로(ADR-0285), 연속 입력을 인터럽트로 끊으면 정상 수식도 곧바로 시간 초과로 실패할 수 있다. 진행 중인
 * 조판은 끝까지 기다리고(상한은 조판 포트의 시간 제한), 지금 입력과 다른 요청의 결과는 미리보기 · 반영에 쓰지 않는다. 빈 소스는
 * 조판하지 않는다.
 *
 * # 반영
 *
 * 사용자가 소스 · 표시 형식을 바꾼 뒤 지금 입력의 조판이 성공하면 그 결과로 문서를 고친다 — 새 수식의 첫 반영은
 * [EditorCommand.InsertFormula], 이후는 [EditorCommand.ReplaceFormula](표시 형식이 바뀌면 전환). 실패 · 빈 소스 동안 문서는
 * 마지막 성공을 유지해 미리보기와 문서가 같은 그림이다. 명령은 끝난 결과를 담으므로 레이아웃 · 명령은 엔진을 부르지 않는다
 * (ADR-0282). 첫 반영 직전 Undo 묶음을 열어 패널 세션 하나가 되돌리기 1 단위다. 반영 뒤 커서는 새 수식 바로 뒤라 고칠 수식의
 * 자리는 언제나 결과 커서 − 1 이다(패널이 열린 동안은 패널 밖 편집이 없다).
 *
 * # 닫힘
 *
 * [close] 는 마지막 처분을 끝낸 뒤에 패널을 닫는다 — 최종 입력의 결과를 기다려 반영하고(실패면 결과 없이, 빈 소스면 재편집은
 * 수식 삭제 · 새 수식은 넣지 않은 상태로 되돌림), Undo 묶음을 닫은 뒤 [state] 를 null 로 두고 [closed] 를 낸다. 처분 중에는
 * 입력을 받지 않는다. 사용자가 아무것도 바꾸지 않았으면 문서를 건드리지 않는다.
 *
 * @param editor 문서 · 명령 dispatch 의 권위
 * @param typesetter 조판 포트
 * @param warmUpEngine 엔진 선적재 — 작업 스레드에서 부른다(수식이 없던 문서의 첫 미리보기가 적재 비용을 떠안지 않게)
 * @param typesetDispatcher 조판을 부를 작업 스레드
 * @param logger 로깅 포트
 */
class FormulaPanelViewModel(
    private val editor: EditorViewModel,
    private val typesetter: FormulaTypesetter,
    private val warmUpEngine: () -> Unit = {},
    private val typesetDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val logger: Logger = NoOpLogger,
) : ViewModel() {

    private val _state = MutableStateFlow<FormulaPanelState?>(null)

    /** 열린 패널의 표시 상태 — 닫혀 있으면 null. */
    val state: StateFlow<FormulaPanelState?> = _state.asStateFlow()

    private val _closed = MutableSharedFlow<FormulaPanelClosed>(extraBufferCapacity = 1)

    /** 닫힘 완료 신호 — 마지막 반영과 Undo 묶음 확정 뒤 한 번. */
    val closed: SharedFlow<FormulaPanelClosed> = _closed.asSharedFlow()

    /** 조판 소비 코루틴의 작업 — 최신 하나만 남는다. */
    private sealed interface Job {
        data object WarmUp : Job
        data class Typeset(val request: FormulaRequest) : Job
    }

    /** 요청과 그 조판 결과 — 닫힘이 최종 입력의 결과를 기다리는 데 쓴다. */
    private data class Outcome(val request: FormulaRequest, val result: FormulaTypesetResult)

    private val jobs = Channel<Job>(Channel.CONFLATED)
    private val outcomes = MutableStateFlow<Outcome?>(null)

    // ── 패널 세션 ─────────────────────────────────────────────────────────────────────────
    /** 새 수식의 Run 서식 · 재편집 수식의 Run 서식(전환도 이 서식) — 열 때 고정. */
    private var runFormat: TextFormat = TextFormat.DOCUMENT_DEFAULT

    /** 고칠 수식의 자리 — 새 수식은 첫 반영 전까지 null. */
    private var target: FormulaTarget? = null

    /** 문서의 그 수식 조각(마지막 반영 · 재편집이면 연 시점) — 같은 조각을 다시 반영하지 않는다. */
    private var documentPiece: FormulaPiece? = null

    private var openedWithSession = false

    /** 닫힘 처분 중에 편집 화면이 일시정지됐다 — 앱 안 닫힘이었어도 세션을 다시 켜지 않는다. */
    private var pausedWhileClosing = false
    private var userEdited = false
    private var groupOpen = false

    init {
        viewModelScope.launch {
            for (job in jobs) {
                when (job) {
                    Job.WarmUp -> withContext(typesetDispatcher) { warmUpEngine() }
                    is Job.Typeset -> {
                        val result = withContext(typesetDispatcher) { typesetter.typeset(job.request) }
                        onTypeset(Outcome(job.request, result))
                    }
                }
            }
        }
    }

    /**
     * 새 수식으로 연다 — 넣을 서식은 지금 넣는 자리의 서식(대기 서식 포함), 카드는 지금 커서(선택이 있으면 그 시작)에 붙는다.
     * 이미 열려 있으면 무시한다.
     *
     * @param imeSessionActive 지금 문서 입력 세션이 켜져 있는가 — 닫힐 때 다시 켤지 정한다
     */
    fun openNew(imeSessionActive: Boolean) {
        if (_state.value != null) return
        val format = editor.formulaInsertionFormat()
        val selection = editor.selection.value
        val anchorCursor =
            if (selection.isCollapsed) selection.focus else orderSelectionByDocumentPosition(editor.document.value, selection).start
        startSession(format, target = null, piece = null, imeSessionActive)
        _state.value = FormulaPanelState(
            mode = FormulaPanelMode.NEW,
            source = "",
            display = FormulaDisplay.INLINE,
            fontSizeHalfPoints = format.fontSize,
            runColor = format.color,
            preview = null,
            previewCurrent = false,
            failure = null,
            anchor = FormulaPanelAnchor.Caret(anchorCursor),
            closing = false,
        )
        jobs.trySend(Job.WarmUp)
    }

    /**
     * 문서의 수식 [formula] 를 고치려고 연다 — 소스 · 표시 형식 · 서식은 그 수식의 것이고 카드는 그 수식에 붙는다. 그 자리가
     * 수식이 아니거나 이미 열려 있으면 무시한다.
     *
     * @param imeSessionActive 지금 문서 입력 세션이 켜져 있는가 — 닫힐 때 다시 켤지 정한다
     */
    fun openEdit(formula: FormulaTarget, imeSessionActive: Boolean) {
        if (_state.value != null) return
        val (piece, format) = editor.formulaPieceAt(formula) ?: return
        startSession(format, target = formula, piece = piece, imeSessionActive)
        _state.value = FormulaPanelState(
            mode = FormulaPanelMode.EDIT,
            source = piece.source,
            display = piece.display,
            fontSizeHalfPoints = format.fontSize,
            runColor = format.color,
            preview = null,
            previewCurrent = false,
            failure = null,
            anchor = FormulaPanelAnchor.Formula(formula),
            closing = false,
        )
        requestTypesetting()
    }

    /** 소스 칸이 바뀌었다 — 조판을 요청한다(빈 소스는 조판하지 않는다). 닫혀 있거나 닫는 중이면 무시한다. */
    fun onSourceChanged(source: String) {
        val current = _state.value ?: return
        if (current.closing || current.source == source) return
        userEdited = true
        _state.value = current.copy(source = source, previewCurrent = false, failure = null)
        requestTypesetting()
    }

    /** 인라인 / 블록 선택이 바뀌었다 — 조판을 요청한다. 닫혀 있거나 닫는 중이면 무시한다. */
    fun onDisplayChanged(display: FormulaDisplay) {
        val current = _state.value ?: return
        if (current.closing || current.display == display) return
        userEdited = true
        _state.value = current.copy(display = display, previewCurrent = false, failure = null)
        requestTypesetting()
    }

    /**
     * 패널을 닫는다 — 마지막 처분(최종 입력의 반영 · 빈 소스 처분)과 Undo 묶음 확정을 끝낸 뒤 [state] 를 null 로 두고 [closed] 를
     * 낸다. 닫혀 있을 때의 호출은 무시하고, 처분 중의 두 번째 호출은 처분을 다시 하지 않는다 — 다만 그것이 일시정지면 닫힘 뒤
     * 세션 재개를 거둔다(앱 전환은 문서 입력 세션을 되살리지 않는다).
     */
    fun close(reason: FormulaPanelCloseReason) {
        val current = _state.value ?: return
        if (current.closing) {
            if (reason == FormulaPanelCloseReason.PAUSE) pausedWhileClosing = true
            return
        }
        _state.value = current.copy(closing = true)
        viewModelScope.launch {
            if (userEdited) settle(current)
            if (groupOpen) {
                editor.commitFormulaEditGroup()
                groupOpen = false
            }
            _state.value = null
            val resume = openedWithSession && reason == FormulaPanelCloseReason.DISMISS && !pausedWhileClosing
            _closed.tryEmit(FormulaPanelClosed(resumeImeSession = resume))
        }
    }

    override fun onCleared() {
        if (groupOpen) editor.commitFormulaEditGroup()
        jobs.close()
    }

    private fun startSession(format: TextFormat, target: FormulaTarget?, piece: FormulaPiece?, imeSessionActive: Boolean) {
        runFormat = format
        this.target = target
        documentPiece = piece
        openedWithSession = imeSessionActive
        pausedWhileClosing = false
        userEdited = false
        groupOpen = false
        outcomes.value = null
    }

    /** 지금 입력의 조판 요청 — 빈 소스면 null. */
    private fun currentRequest(): FormulaRequest? {
        val current = _state.value ?: return null
        if (current.source.isBlank()) return null
        return FormulaRequest(current.source, current.display, current.fontSizeHalfPoints)
    }

    private fun requestTypesetting() {
        currentRequest()?.let { jobs.trySend(Job.Typeset(it)) }
    }

    /** 조판 결과 — 지금 입력의 결과일 때만 미리보기 · 반영에 쓴다. */
    private fun onTypeset(outcome: Outcome) {
        outcomes.value = outcome
        val current = _state.value ?: return
        if (outcome.request != currentRequest()) return
        when (val result = outcome.result) {
            is FormulaTypesetResult.Success -> {
                _state.value = current.copy(preview = result.layout, previewCurrent = true, failure = null)
                if (userEdited && !current.closing) {
                    reflect(FormulaPiece(outcome.request.source, outcome.request.display, result.layout))
                }
            }
            is FormulaTypesetResult.Failure ->
                _state.value = current.copy(previewCurrent = false, failure = FormulaPanelFailure(result.kind, result.diagnostics))
        }
    }

    /** 마지막 처분 — 최종 입력을 문서에 남긴다. */
    private suspend fun settle(atClose: FormulaPanelState) {
        val finalRequest = currentRequest()
        if (finalRequest == null) {
            // 빈 소스 — 재편집은 그 수식을 지우고, 새 수식은 넣은 것을 무른다(넣지 않은 것과 같은 결과).
            val formula = target ?: return
            if (atClose.mode == FormulaPanelMode.EDIT) {
                openGroupIfNeeded()
                editor.dispatchFormulaEdit(EditorCommand.RemoveFormula(formula.paragraphId, formula.charOffset))
            } else {
                editor.cancelFormulaEditGroup()
                groupOpen = false
            }
            return
        }
        val outcome = outcomes.filterNotNull().first { it.request == finalRequest }
        val layout = (outcome.result as? FormulaTypesetResult.Success)?.layout
        reflect(FormulaPiece(finalRequest.source, finalRequest.display, layout))
    }

    /** [piece] 를 문서에 반영한다 — 문서의 그 수식이 이미 [piece] 면 아무것도 하지 않는다. */
    private fun reflect(piece: FormulaPiece) {
        if (piece == documentPiece) return
        val formula = target
        openGroupIfNeeded()
        val result = if (formula == null) {
            editor.dispatchFormulaEdit(EditorCommand.InsertFormula(piece, runFormat))
        } else {
            editor.dispatchFormulaEdit(EditorCommand.ReplaceFormula(formula.paragraphId, formula.charOffset, piece))
        }
        if (result.outcome !is ExecutionOutcome.Success) {
            // 패널이 열린 동안 대상이 수식이 아니게 될 경로는 없다 — 방어로 남기고 대상을 그대로 둔다.
            logger.warning(TAG, "formula panel reflection was not applied: ${result.outcome}")
            return
        }
        val displayChanged = documentPiece?.display != piece.display
        if (formula == null || displayChanged) target = formulaBefore(result)
        documentPiece = piece
    }

    private fun openGroupIfNeeded() {
        if (groupOpen) return
        editor.beginFormulaEditGroup()
        groupOpen = true
    }

    /** 넣기 · 전환 뒤 커서는 새 수식 바로 뒤다 — 그 수식의 자리. */
    private fun formulaBefore(result: EditorResult) =
        FormulaTarget(result.cursor.paragraphId, result.cursor.charOffset - 1)
}
