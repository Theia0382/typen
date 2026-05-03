package com.starpiece.docunote.application.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngine
import com.starpiece.docunote.domain.editor.EditorResult
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.Selection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Editor 의 단일 ViewModel — [EditorCommand] dispatch 의 단일 진입점.
 *
 * # 책임 (Editor v0.3 spec §11.2 정합)
 *
 * 본 ViewModel 은 Presentation Layer (Compose Canvas / Toolbar / IME) 와 [EditorEngine] 사이의
 * 중개자입니다. UI 입력 이벤트를 [EditorCommand] 로 변환하여 [dispatch] 한 뒤, 결과의
 * [EditorResult] 로부터 5 개 [StateFlow] 를 갱신합니다. Compose Canvas 는 본 [StateFlow] 를
 * `collectAsState()` 로 구독하여 Document / Cursor / Selection 변경 시 자동 recomposition
 * 됩니다.
 *
 * # 5 ViewModel 통합 (D8 = B — 호환 wrapper 미도입)
 *
 * 본 ViewModel 은 v1 의 5 ViewModel (`TextEditorViewModel` / `CursorViewModel` / `ParagraphViewModel`
 * / `TextInputViewModel` / `LayoutViewModel`) 의 책임을 단일 [EditorCommand] dispatch 로 통합
 * 흡수합니다. v1 의 콜백 / SharedFlow / 분산된 StateFlow 가 모두 본 ViewModel 의 5 [StateFlow]
 * + 단일 [dispatch] 메서드로 일원화됩니다.
 *
 * 호환 wrapper 는 도입하지 않습니다 (D8 = B). v1 ViewModel 호출자는 모두 본 ViewModel 의
 * [dispatch] / [setDocument] / [undo] / [redo] / [StateFlow] 로 마이그레이션됩니다.
 *
 * # 5 [StateFlow]
 *
 *   1. [document] — 현재 [Document] (immutable copy 패턴 — 매 변경마다 새 인스턴스)
 *   2. [cursor] — 현재 [Cursor] (PageId / paragraphId / charOffset 3-tuple)
 *   3. [selection] — 현재 [Selection] (anchor / focus 2 cursor)
 *   4. [documentVersion] — Document 인스턴스 변경 카운터 (UDQ-6 = C)
 *   5. [lastOutcome] — 직전 dispatch 의 [ExecutionOutcome] (사용자 피드백 / 토스트 / 로깅)
 *
 * # documentVersion 정책 (UDQ-6 = C — 별도 [MutableStateFlow])
 *
 * Editor v0.3 spec §11.3: [Document] 인스턴스가 변경되었을 때만 [documentVersion] 이 증가합니다
 * (cursor / selection 만 변경된 [EditorCommand.MoveCursor] / [EditorCommand.ExtendSelection] 에서는
 * 불변). Compose 의 `collectAsState()` 는 [Document] 인스턴스의 referential equality 변경을 감지
 * 하지 못하는 경우가 있으므로, 별도 [Long] counter 를 두어 recomposition 을 강제 트리거합니다.
 *
 * 판정 기준은 [EditorResult.document] 가 직전 [_document.value] 와 referential equality (`!==`)
 * 를 갖는지 입니다 — Editor 의 immutable copy-on-write 정책상 mutation 이 발생하면 항상 새
 * 인스턴스가 산출되므로 referential equality 비교만으로 정확히 판정 가능합니다.
 *
 * # AutoSaveEffect 재사용 (D9 = A)
 *
 * 본 Stage 는 [AutoSaveEffect] (Compose 의 `LaunchedEffect`) 의 변경을 0 으로 유지합니다.
 * AutoSaveEffect 는 본 [documentVersion] [StateFlow] 를 구독하여 [Channel.CONFLATED] +
 * `debounce(2s)` + onPause / onDispose flush 흐름을 보존합니다 (DOCUNOTE-155 Stage 10:
 * v1 `TextEditorEngine.documentVersion` 폐기에 따른 KDoc link 갱신).
 *
 * # Application Layer 위치
 *
 * 본 ViewModel 은 Application Layer (`application/viewmodel/`) 에 위치합니다 — Domain Layer 는
 * Android Lifecycle [ViewModel] 의존 0 정책 (Domain Layer 순수성). [EditorEngine] / [EditorCommand]
 * / [EditorResult] / [Document] / [Cursor] / [Selection] / [ExecutionOutcome] 은 모두 Domain
 * Layer 타입입니다 — 본 ViewModel 은 그 사이의 양방향 통신 + Compose 친화적 [StateFlow]
 * adapter 역할만 수행합니다.
 *
 * # 단일 transaction 정책
 *
 * 1 [dispatch] 호출 = 1 transaction. [EditorEngine.execute] 가 4-step atomic transaction
 * (모델 변경 / [LayoutEngine] 호출 / cursor / selection 재매핑 / UndoStack snapshot 적재) 을 보장
 * 하므로, 본 ViewModel 은 단순히 [EditorResult] 를 [StateFlow] 로 broadcast 하는 역할만 수행
 * 합니다. 중간 실패 시 [EditorResult.outcome] 의 [ExecutionOutcome.PromotionFailed] /
 * [ExecutionOutcome.BackspaceNoOp] 등으로 사유가 보고됩니다.
 *
 * # 사용 예시
 *
 * ```kotlin
 * // Compose Canvas 에서 StateFlow 구독
 * @Composable
 * fun EditorCanvas(viewModel: EditorViewModel = koinViewModel()) {
 *     val document by viewModel.document.collectAsState()
 *     val cursor by viewModel.cursor.collectAsState()
 *     val selection by viewModel.selection.collectAsState()
 *     val docVersion by viewModel.documentVersion.collectAsState()
 *
 *     // Document 변경 시 자동 recomposition (docVersion 증가)
 *     Canvas(modifier = Modifier.fillMaxSize()) {
 *         renderDocument(document, cursor, selection)
 *     }
 * }
 *
 * // 사용자 입력 dispatch
 * viewModel.dispatch(EditorCommand.InsertText("Hello"))
 * viewModel.dispatch(EditorCommand.DeleteBackward)
 * viewModel.undo()
 * viewModel.redo()
 * ```
 *
 * @property editorEngine [EditorCommand] 실행 위임 대상 (Domain Layer 의 [EditorEngine] 인터페이스).
 *
 * @see EditorEngine
 * @see EditorCommand
 * @see EditorResult
 * @see ExecutionOutcome
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec-v0.3">Editor spec v0.3 §11</a>
 */
class EditorViewModel(
    private val editorEngine: EditorEngine,
    initialDocument: Document = Document.createEmpty()
) : ViewModel() {

    // ========================================
    // 초기 cursor / selection 계산
    // ========================================

    private val initialCursor: Cursor = run {
        val firstPage = initialDocument.pages.first()
        // initialDocument.createEmpty() 는 PermanentPage(첫 PageElement) + 첫 Paragraph 보장.
        val firstPermanentPage = firstPage as? com.starpiece.docunote.domain.document.model.PermanentPage
            ?: error("Document.createEmpty() invariant 위반 — pages.first() 가 PermanentPage 가 아님")
        val firstParagraph = firstPermanentPage.flow.paragraphs.first()
        Cursor(
            pageId = firstPermanentPage.id,
            paragraphId = firstParagraph.id,
            charOffset = 0
        )
    }

    private val initialSelection: Selection = Selection.collapsed(initialCursor)

    // ========================================
    // 5 StateFlow (private MutableStateFlow + public StateFlow)
    // ========================================

    private val _document = MutableStateFlow(initialDocument)
    /**
     * 현재 [Document] — Compose Canvas / Renderer 의 single source of truth.
     *
     * 매 [dispatch] 호출마다 [EditorEngine.execute] 가 산출하는 새 [Document] 인스턴스로 갱신됩니다
     * (immutable copy-on-write 패턴 — 변경되지 않은 paragraph / Run / overlay 인스턴스는 그대로
     * 보존되어 구조적 sharing 이 유지됨).
     */
    val document: StateFlow<Document> = _document.asStateFlow()

    private val _cursor = MutableStateFlow(initialCursor)
    /**
     * 현재 [Cursor] — caret rendering / IME composing buffer 위치 결정 source.
     *
     * (PageId / paragraphId / charOffset) 3-tuple. [EditorCommand.MoveCursor] /
     * [EditorCommand.InsertText] / [EditorCommand.DeleteBackward] / [EditorCommand.InsertParagraphBreak]
     * 등의 dispatch 결과로 갱신됩니다.
     */
    val cursor: StateFlow<Cursor> = _cursor.asStateFlow()

    private val _selection = MutableStateFlow(initialSelection)
    /**
     * 현재 [Selection] — selection rectangle rendering source.
     *
     * (anchor / focus) 2 [Cursor]. [Selection.isCollapsed] == true 면 단순 cursor 와 동치 (시각적
     * selection rectangle 면적 0). [EditorCommand.MoveCursor] 는 collapse, [EditorCommand.ExtendSelection]
     * 은 anchor 보존 + focus 이동.
     */
    val selection: StateFlow<Selection> = _selection.asStateFlow()

    private val _documentVersion = MutableStateFlow(0L)
    /**
     * [Document] 인스턴스 변경 counter (UDQ-6 = C).
     *
     * Compose 의 `collectAsState()` 가 [Document] 인스턴스 변경을 referential equality 로 감지하지
     * 못하는 경우 (상위 컴포넌트가 [Document] 를 capture 하는 시점에 따라) 에 대비해, 별도 [Long]
     * counter 로 recomposition 을 강제 트리거합니다.
     *
     * 본 [StateFlow] 는 [EditorResult.document] 가 직전 [_document.value] 와 referential equality
     * (`!==`) 를 갖지 않을 때만 1 증가합니다. cursor / selection 만 변경된 [EditorCommand.MoveCursor]
     * / [EditorCommand.ExtendSelection] dispatch 에서는 불변 (Document 인스턴스 동일).
     */
    val documentVersion: StateFlow<Long> = _documentVersion.asStateFlow()

    private val _lastOutcome = MutableStateFlow<ExecutionOutcome>(ExecutionOutcome.Success)
    /**
     * 직전 dispatch 의 [ExecutionOutcome] — 사용자 피드백 / 토스트 / 로깅.
     *
     * UI 측은 본 [StateFlow] 를 구독하여 [ExecutionOutcome.PromotionFailed] /
     * [ExecutionOutcome.BackspaceNoOp] / [ExecutionOutcome.SelectionClamped] 등 사용자 알림이
     * 필요한 outcome 에 토스트 / Snackbar / Haptic feedback 을 연동할 수 있습니다.
     */
    val lastOutcome: StateFlow<ExecutionOutcome> = _lastOutcome.asStateFlow()

    // ========================================
    // dispatch 진입점
    // ========================================

    /**
     * [EditorCommand] 를 [EditorEngine] 에 위임 + 5 [StateFlow] 갱신.
     *
     * # 처리 흐름
     *
     *   1. [viewModelScope] 안 [launch] (suspend 진입점은 없으나 viewModelScope coroutine context
     *      안에서 일관 처리).
     *   2. [EditorEngine.execute] 호출 — 4-step atomic transaction.
     *   3. [EditorResult.document] 가 [_document.value] 와 referential equality (`!==`) 비교 —
     *      mutation 발생 여부 판정.
     *   4. mutation 발생 시 [_document] 갱신 + [_documentVersion] += 1 (UDQ-6 = C).
     *   5. [_cursor] / [_selection] / [_lastOutcome] 갱신 (mutation 무관 — 항상 갱신).
     *
     * # AutoSave 트리거 (D9 = A)
     *
     * [_documentVersion] 증가가 자동으로 [AutoSaveEffect] 의 `LaunchedEffect` 를 트리거합니다 —
     * 본 ViewModel 안에서 별도 호출은 불필요 (Compose 의 declarative observation).
     *
     * @param command 실행할 [EditorCommand].
     */
    fun dispatch(command: EditorCommand) {
        viewModelScope.launch {
            val result: EditorResult = editorEngine.execute(
                document = _document.value,
                cursor = _cursor.value,
                selection = _selection.value,
                command = command
            )
            applyResult(result)
        }
    }

    /**
     * [Document] 외부 설정 — `.dnote` load / 새 문서 생성 / 다른 문서로 전환 시.
     *
     * UndoStack / RedoStack 변동 0 (외부 설정은 사용자 mutation 이 아님). [_documentVersion] 은
     * 1 증가하여 Compose recomposition 을 트리거합니다 ([Document] 인스턴스가 새로움).
     * [_lastOutcome] 은 [ExecutionOutcome.Success] 로 reset 됩니다.
     *
     * @param document 새 [Document] 인스턴스.
     * @param cursor 새 [Cursor] (보통 첫 paragraph 의 charOffset 0).
     * @param selection 새 [Selection] (보통 [Selection.collapsed]).
     */
    fun setDocument(document: Document, cursor: Cursor, selection: Selection) {
        _document.value = document
        _cursor.value = cursor
        _selection.value = selection
        _documentVersion.value += 1L
        _lastOutcome.value = ExecutionOutcome.Success
    }

    // ========================================
    // helper — Undo / Redo
    // ========================================

    /**
     * Undo 헬퍼 — [EditorCommand.Undo] dispatch 와 동치.
     *
     * UndoStack 이 비어 있으면 [EditorResult] 의 [ExecutionOutcome.NoOp] 으로 보고 + Document /
     * cursor / selection 변동 0.
     */
    fun undo() {
        dispatch(EditorCommand.Undo)
    }

    /**
     * Redo 헬퍼 — [EditorCommand.Redo] dispatch 와 동치.
     *
     * RedoStack 이 비어 있으면 (Undo 후 새 mutation 이 발생하여 RedoStack 이 비워진 경우 포함)
     * [EditorResult] 의 [ExecutionOutcome.NoOp] 으로 보고 + Document / cursor / selection 변동 0.
     */
    fun redo() {
        dispatch(EditorCommand.Redo)
    }

    // ========================================
    // helper — Page Split / Merge (Editor v0.4 spec §8.4 / §8.5)
    // ========================================

    /**
     * 페이지 나누기 헬퍼 — [EditorCommand.SplitPageAtCursor] dispatch 와 동치.
     *
     * Editor spec v0.4 §8.4 정합. 현재 [cursor] 위치의 PermanentPage 를 두 PermanentPage 로
     * 분할합니다. cursor 가 [com.starpiece.docunote.domain.document.model.EphemeralPage] 안이면
     * 부모 PermanentPage 로 자동 resolve 되며, paragraph 중간 cursor 의 경우 paragraph split 이
     * 선행됩니다.
     *
     * # 분할 후 상태 (D2 = A 정합)
     *
     * 분할 후 [cursor] 는 새로 생성된 PermanentPage 의 첫 paragraph 의 charOffset 0 으로 이동
     * 하며, 활성 [selection] 은 cross-PermanentPage 차단 정합으로 해제됩니다 (collapsed
     * selection 으로 변환).
     *
     * # 실패 처리
     *
     * LayoutEngine 의 split atomic transaction 이 실패하면 [lastOutcome] 이
     * [ExecutionOutcome.SplitFailed] 로 갱신되고 [document] / [cursor] / [selection] 은
     * 입력 인자 그대로 보존됩니다 (4-step transaction 의 atomicity 보장).
     */
    fun splitPageAtCursor() {
        dispatch(EditorCommand.SplitPageAtCursor)
    }

    /**
     * 페이지 합치기 헬퍼 — [EditorCommand.MergeAdjacentPages] dispatch 와 동치.
     *
     * Editor spec v0.4 §8.5 정합. 사용자 명시 인자로 전달된 두 인접 PermanentPage 를 결합합니다
     * (D5 = A — 사용자 명시 anchor / merged 정책). [anchorPermanentPageId] 의 PermanentPage 는
     * 결합 후에도 정체성 / pageSettings 가 보존되며, [mergedPermanentPageId] 의 PermanentPage 는
     * anchor 에 흡수되어 Document 에서 제거됩니다.
     *
     * # 합치기 후 cursor 처리
     *
     * 현재 [cursor] 가 anchor PermanentPage 안이면 그대로 유지되며, merged PermanentPage 안이면
     * [Cursor.pageId] 가 [anchorPermanentPageId] 로 갱신됩니다 (paragraphId / charOffset 보존).
     * 활성 [selection] 은 해제됩니다.
     *
     * # 실패 처리
     *
     * LayoutEngine 의 merge atomic transaction 이 실패하면 [lastOutcome] 이
     * [ExecutionOutcome.MergeFailed] 로 갱신되고 [document] / [cursor] / [selection] 은
     * 입력 인자 그대로 보존됩니다 (4-step transaction 의 atomicity 보장). 실패 사유 예시:
     * 두 PageId 가 인접 PermanentPage 가 아님 / I-TF3 ParagraphId 충돌 / PageId 가 Document
     * 안에 부재 등.
     *
     * @param anchorPermanentPageId 결합 대상 anchor (앞 PermanentPage) — 정체성 / pageSettings
     *   보존.
     * @param mergedPermanentPageId 결합 대상 merged (뒤 PermanentPage) — anchor 에 흡수되어
     *   Document 에서 제거됨.
     */
    fun mergeAdjacentPages(
        anchorPermanentPageId: PageId,
        mergedPermanentPageId: PageId
    ) {
        dispatch(
            EditorCommand.MergeAdjacentPages(
                anchorPermanentPageId = anchorPermanentPageId,
                mergedPermanentPageId = mergedPermanentPageId
            )
        )
    }

    // ========================================
    // 내부 helper — [EditorResult] 적용
    // ========================================

    /**
     * [EditorResult] 를 5 [StateFlow] 에 적용 — [dispatch] 의 결과 처리 본문.
     *
     * UDQ-6 = C 의 [_documentVersion] 증가 정책은 본 메서드에서만 결정됩니다.
     */
    private fun applyResult(result: EditorResult) {
        // UDQ-6 = C: Document 인스턴스 변경 시만 documentVersion ++
        if (result.document !== _document.value) {
            _document.value = result.document
            _documentVersion.value += 1L
        }
        _cursor.value = result.cursor
        _selection.value = result.selection
        _lastOutcome.value = result.outcome
    }
}
