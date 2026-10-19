package com.starpiece.docunote.presentation.compose.screens

import com.starpiece.docunote.presentation.logging.AndroidLogger
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.IntSize
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.application.viewmodel.RevealRequest
import com.starpiece.docunote.application.viewmodel.ViewportHoldRequest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.RevealTarget
import com.starpiece.docunote.domain.layout.TextGeometryQuery
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.ViewportAnchor
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.compose.screens.layers.RevealHighlight
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.InputCoordinateResolver
import com.starpiece.docunote.presentation.rendering.ViewportCalculator
import com.starpiece.docunote.presentation.rendering.resolveTextViewportAnchor

/**
 * 편집 화면 뷰포트 writer 의 처리 순서 — 이 enum 의 선언 순서가 한 처리 안의 실행 순서다(코드 한 곳).
 *
 * [DOCUMENT_RESET] ~ [VIEWPORT_HOLD] 는 [EditorViewportArbiter.onWriterInputs] 한 번의 처리에서, 키가 바뀐 것만 이 순서로 돈다.
 * [INITIAL_PLACEMENT] 는 composition 밖 상태를 관측하는 장수명 수집이 따로 부르고, [GESTURE] 는 입력 계층이 프레임마다 부른다 —
 * 둘은 이 순서 밖이다.
 */
internal enum class ViewportWriter {
    DOCUMENT_RESET, AXIS_SWITCH, RECLAMP, PAGE_JUMP, CARET_FOLLOW, REVEAL, VIEWPORT_HOLD, INITIAL_PLACEMENT, GESTURE
}

/**
 * writer [ViewportWriter.DOCUMENT_RESET] ~ [ViewportWriter.VIEWPORT_HOLD] 의 발화 키 — composition 이 만든 값. 이 값 전체가 처리
 * 효과의 키이고, writer 별로 어느 필드가 자기 키인지는 [EditorViewportArbiter.onWriterInputs] 의 비교가 정한다:
 *
 * | writer | 키 |
 * |---|---|
 * | 문서 전환 래치 초기화 | [documentId] |
 * | 방향 전환 | [pageFlowAxis] · [documentId] |
 * | 재-clamp | [cumulativeContentHeightPx] · [cumulativeContentWidthPx] · [viewportSize] · [appliedAxis] |
 * | 페이지 점프 | [pageJumpRequest] · [viewportSize] |
 * | 커서 추종 | [caretFollowKey] · [formulaPanelOpen] |
 * | 되돌림 노출 | [revealRequest] · [viewportSize] |
 * | 화면 유지 | [viewportHoldRequest] · [viewportSize] |
 */
internal data class ViewportWriterInputs(
    val documentId: DocumentId,
    val pageFlowAxis: PageFlowAxis,
    val appliedAxis: PageFlowAxis,
    val cumulativeContentHeightPx: Float,
    val cumulativeContentWidthPx: Float,
    val viewportSize: IntSize,
    val pageJumpRequest: PageId?,
    val caretFollowKey: CaretFollowKey?,
    val revealRequest: RevealRequest?,
    val viewportHoldRequest: ViewportHoldRequest?,
    val formulaPanelOpen: Boolean = false,
)

/**
 * 처리 시점의 나머지 입력 — composition 이 만든 값(처리 효과 · 초기 배치 수집이 진입 시점에 holder 에서 한 번 읽는다).
 *
 * @property appliedAxis composition 시점 적용 축 — 같은 처리 안에서 방향 전환이 바꾼 문서별 적용 축이 아니다.
 * @property viewportCalculator composition 시점 적용 축의 산출점. 재-clamp · 점프 · 추종 · 되돌림 · 화면 유지 · 초기 배치가 쓴다.
 * @property viewportCalculatorFor 방향 전환이 새 축의 산출점을 고른다.
 * @property inputCoordinateResolverFor 방향 전환이 옛 축의 캡처 · 새 축의 추종 표지에 쓴다.
 * @property caretFollowKeyFor 축 · 해상자 · 문서로 커서 추종 키를 산출한다(방향 전환의 억제 표지).
 * @property viewportSize 유효(IME 축소) viewport 크기 — 읽는 순간의 측정 값.
 * @property centerBasisSize 초기 배치 기준 크기(IME 이전 측정 높이) — 읽는 순간의 측정 값.
 * @property crossExtentPx 문서 교차축 최대 길이(composition 시점 적용 축 기준).
 * @property restoreAnchor 재열기 복원 앵커.
 * @property selectionFragmentsEmpty 선택 하이라이트가 없는가(추종 규칙 7).
 * @property selectionDragActive 선택 핸들 드래그 중인가(추종 규칙 8).
 */
internal class ViewportWriterContext(
    val document: Document,
    val dpi: Float,
    val appliedAxis: PageFlowAxis,
    val viewportCalculator: ViewportCalculator,
    val viewportCalculatorFor: (PageFlowAxis) -> ViewportCalculator,
    val inputCoordinateResolverFor: (PageFlowAxis) -> InputCoordinateResolver,
    val caretFollowKeyFor: (PageFlowAxis, InputCoordinateResolver, Document) -> CaretFollowKey?,
    val viewportSize: () -> IntSize,
    val centerBasisSize: () -> IntSize,
    val crossExtentPx: Float,
    val restoreAnchor: ViewportAnchor?,
    val layoutEngine: TextGeometryQuery,
    val cursor: Cursor,
    val inputMode: InputMode,
    val selectionFragmentsEmpty: Boolean,
    val selectionDragActive: Boolean,
)

/** 요청형 writer 의 소진 통지 — 처리 효과가 뜬 composition 의 콜백. */
internal class ViewportWriterCallbacks(
    val onPageJumpHandled: () -> Unit,
    val onRevealHandled: () -> Unit,
    val onViewportHoldHandled: () -> Unit,
)

/**
 * 문서마다 새로 만드는 뷰포트 상태 — 문서 전환 시 이전 문서의 적용 축 · 추종 arming · 초기 배치 commit · 재-clamp 기준값이 새 문서로
 * 새지 않는다(`remember(document.id)`).
 *
 * @param initialAxis 새 문서의 적용 축 초기값(호스트의 유효 축).
 */
@Stable
internal class ViewportDocumentState(initialAxis: PageFlowAxis) {
    /** 적용 축 — 렌더 · 입력 · 파생이 모두 이 축의 인스턴스를 쓴다. composition 이 읽고, 방향 전환 writer 만 쓴다. */
    var appliedAxis: PageFlowAxis by mutableStateOf(initialAxis)
        internal set

    /**
     * 커서 추종 arming — 문서당 첫 non-null 추종 키 관측을 억제한다(로드 · 복구 주입 · 재생성 프레임은 초기 배치가 소유하고 추종은 그
     * 이후 caret 변화부터 발화한다). 처리 안에서만 읽어 State 가 아니다.
     */
    var followArmed: Boolean = false
        internal set

    /** 초기 배치 writer 가 이 문서에서 마지막으로 commit 한 트리거 — 점프 · 추종 · 되돌림의 기준값 분기가 읽는다. */
    val initialPlacementCommit = InitialPlacementCommitHolder()

    /**
     * 재-clamp 의 직전 교차축 크기 보관소 — 문서마다 **현재 크기로 seed** 한다([seedReclampBasis]). null 로 시작하면 높이 · 폭이 우연히
     * 같은 두 문서를 오갈 때 재-clamp 가 재발화하지 않아 새 문서의 첫 교차축 크기 변화에서 중심축 보정이 한 번 누락된다.
     */
    lateinit var reclampBasis: ContentWidthBasisHolder
        private set

    /** 재-clamp 보관소를 [seed] 로 채운다 — 이 객체를 만든 composition 에서 한 번(적용 축으로 산출한 교차축 크기가 필요하다). */
    fun seedReclampBasis(seed: ContentWidthBasis) {
        reclampBasis = ContentWidthBasisHolder(seed)
    }
}

/**
 * 편집 화면 뷰포트 변환의 단일 writer 중재기 — 변환과 그 래치 · 표지 · 강조 대상을 소유하고, writer 들의 발화를 [ViewportWriter] 에 적힌
 * 순서로 처리한다(UI 조립 Spec §15.2 · Renderer Spec §11.9.1).
 *
 * # 같은 프레임 의미
 *
 * 처리 효과 하나가 [ViewportWriterInputs] 를 키로 두고 [onWriterInputs] 를 부른다. 중재기는 직전 처리 입력과 writer 별 키를 비교해
 * **바뀐 writer 만** 코드 순서로 실행한다(첫 처리는 전부). writer 본문은 suspend 지점이 없어 동기 완주한다 — writer 마다 keyed effect 를
 * 선언 순서로 두고 키가 바뀐 것만 재시작하는 것과 같은 의미다. writer 가 쓴 결과(적용 축 · 변환)가 다른 writer 의 키를 바꾸는 경우는 다음 composition 이 만든
 * 새 입력으로 다음 처리에서 실행된다 — 같은 처리 안에서 자기 결과로 키 변화를 판정하지 않는다.
 *
 * # 읽기 시점
 *
 * 같은 처리 안에서 앞 writer 가 바꾸는 값(변환 · 래치 · 포인터 배치 마크 · 축 전환 표지 · 문서별 상태)은 실시간으로, 나머지는 처리 진입
 * 시점의 [ViewportWriterContext] 로 읽는다 — 같은 처리에서 방향 전환이 적용 축을 바꿔도 재-clamp · 점프 · 추종 · 되돌림은 composition
 * 시점 축의 산출점([ViewportWriterContext.viewportCalculator])으로 돈다.
 *
 * # 관측
 *
 * writer 한 번마다 [ViewportWriteRecord] 를 [observer] 에 낸다 — DEBUG 로그와 테스트 관측의 단일 원천.
 *
 * @param observer 기록 수신자(프로덕션 = [DebugLogViewportWriteObserver]).
 */
@Stable
internal class EditorViewportArbiter(private val observer: ViewportWriteObserver) {
    /** 화면 변환 — zoom/pan 의 단일 원천. 모든 쓰기는 이 중재기의 writer 를 거친다. */
    var transformState: TransformState by mutableStateOf(TransformState.IDENTITY)
        private set

    /**
     * 사용자 변형 래치 — 초기 중앙 정렬과 사용자 조작 보존을 가른다. 제스처 · 점프 · 추종 · 되돌림 이동 · 방향 전환 · 화면 유지가 세우고,
     * 문서 전환이 내린다. 초기 배치는 세우지 않는다(세우면 split-view · 문서 전환 재center 가 소진된다).
     */
    var userHasTransformed: Boolean by mutableStateOf(false)
        private set

    /** 되돌림 강조 대상 — 되돌림 노출 writer 가 쓰고, 강조 레이어의 페이드 종료가 지운다. */
    var revealHighlight: RevealHighlight? by mutableStateOf(null)
        private set

    /** 탭 · long-press 로 배치된 커서 표지 — 추종 규칙 3 이 소비한다. */
    private var pointerPlacedCursor: Cursor? = null

    /** 방향 전환이 남긴 새 축 추종 키 — 추종 규칙 3(축 전환)이 소비한다. */
    private var axisSwitchFollowMark: CaretFollowKey? = null

    private var lastInputs: ViewportWriterInputs? = null

    /**
     * writer 2~7 의 처리 — 바뀐 키의 writer 만 [ViewportWriter] 순서로 실행한다.
     *
     * @param inputs 이번 composition 의 키.
     * @param documentState 이번 composition 의 문서별 상태.
     * @param context 처리 진입 시점의 나머지 입력.
     * @param callbacks 요청 소진 통지.
     */
    fun onWriterInputs(
        inputs: ViewportWriterInputs,
        documentState: ViewportDocumentState,
        context: ViewportWriterContext,
        callbacks: ViewportWriterCallbacks,
    ) {
        val previous = lastInputs
        lastInputs = inputs
        fun changed(vararg fields: (ViewportWriterInputs) -> Any?): Boolean =
            previous == null || fields.any { it(previous) != it(inputs) }

        // 실행 순서는 [ViewportWriter] 의 선언 순서 하나다 — 갈래마다 그 writer 의 키 부분집합을 비교한다. 포괄 갈래가 없어 writer 를
        //   더하면 여기 갈래가 없을 때 컴파일이 멈춘다.
        for (writer in ViewportWriter.entries) {
            when (writer) {
                ViewportWriter.DOCUMENT_RESET -> if (changed({ it.documentId })) resetForDocument()
                ViewportWriter.AXIS_SWITCH ->
                    if (changed({ it.pageFlowAxis }, { it.documentId })) writeAxisSwitch(inputs, documentState, context)
                ViewportWriter.RECLAMP -> if (
                    changed(
                        { it.cumulativeContentHeightPx }, { it.cumulativeContentWidthPx }, { it.viewportSize }, { it.appliedAxis }
                    )
                ) {
                    writeReclamp(documentState, context)
                }
                ViewportWriter.PAGE_JUMP ->
                    if (changed({ it.pageJumpRequest }, { it.viewportSize })) writePageJump(inputs, documentState, context, callbacks)
                ViewportWriter.CARET_FOLLOW ->
                    if (changed({ it.caretFollowKey }, { it.formulaPanelOpen })) writeCaretFollow(inputs, documentState, context)
                ViewportWriter.REVEAL ->
                    if (changed({ it.revealRequest }, { it.viewportSize })) writeReveal(inputs, documentState, context, callbacks)
                ViewportWriter.VIEWPORT_HOLD ->
                    if (changed({ it.viewportHoldRequest }, { it.viewportSize })) writeViewportHold(inputs, context, callbacks)
                // 이 처리 밖 — 초기 배치는 장수명 수집이([onInitialPlacementTrigger]), 제스처는 입력 계층이([onGestureTransform]) 부른다.
                ViewportWriter.INITIAL_PLACEMENT, ViewportWriter.GESTURE -> Unit
            }
        }
    }

    /**
     * 초기 배치(1 회 중앙 정렬 · 재열기 복원) — 장수명 수집이 [CenterTrigger] 가 바뀔 때마다 부른다. 가드([CenterTriggerDecision])를 통과하면
     * 변환을 쓰고 commit 을 남긴다. 래치는 세우지 않는다.
     */
    fun onInitialPlacementTrigger(
        trigger: CenterTrigger,
        documentState: ViewportDocumentState,
        context: ViewportWriterContext,
    ) {
        if (!CenterTriggerDecision.shouldCenter(
                viewportWidth = trigger.viewportWidth,
                viewportHeight = trigger.viewportHeight,
                crossExtentPx = trigger.crossExtentPx,
                userHasTransformed = trigger.userHasTransformed
            )
        ) {
            record(ViewportWriter.INITIAL_PLACEMENT, ViewportWriteOutcome.Skipped(ViewportSkipReason.INITIAL_GUARD_BLOCKED))
            return
        }
        // viewportSize = centerBasisSize(basis 기준 fit · offset 산출) → 그 결과를 다시 viewportSize = 유효 높이로 clamp 합성한다 —
        //   computeInitialTransform 내부도 constrainTransform 으로 끝나므로 그 내부 clamp 밴드까지 basis 가 아닌 유효 밴드로 맞춘다.
        //   IME 축소가 0 이면 두 크기가 같아 이 합성은 항등이다.
        val basis = context.centerBasisSize()
        val viewportSize = context.viewportSize()
        val before = transformState
        val centered = context.viewportCalculator.constrainTransform(
            document = context.document,
            transformState = context.viewportCalculator.computeInitialTransform(
                document = context.document,
                viewportSize = basis,
                dpi = context.dpi,
                anchor = context.restoreAnchor
            ),
            viewportSize = viewportSize,
            dpi = context.dpi
        )
        transformState = centered
        documentState.initialPlacementCommit.last = trigger
        record(
            ViewportWriter.INITIAL_PLACEMENT,
            ViewportWriteOutcome.Wrote(
                before, centered,
                ViewportWriteDetail.InitialPlacement(basis, viewportSize, context.appliedAxis, context.restoreAnchor)
            )
        )
    }

    /** 제스처(1-finger pan · 2-finger pinch) — 입력 계층이 constrain 된 변환을 넘긴다. 사용자 조작이라 래치를 세운다. */
    fun onGestureTransform(transform: TransformState) {
        val before = transformState
        transformState = transform
        userHasTransformed = true
        record(ViewportWriter.GESTURE, ViewportWriteOutcome.Wrote(before, transform, null))
    }

    /** 탭 · long-press 가 놓은 커서를 표시한다 — 그 커서로의 추종을 한 번 건너뛴다(포인터 배치는 추종 제외, Renderer Spec §20.1). */
    fun markPointerPlaced(cursor: Cursor) {
        pointerPlacedCursor = cursor
    }

    /** 강조 레이어의 페이드가 끝나면 강조 대상을 지운다. */
    fun clearRevealHighlight() {
        revealHighlight = null
    }

    // ------------------------------------------------------------------ writers

    // 문서 전환 — 래치만 내린다(문서별 상태는 composition 이 새로 만든다). document 객체가 아니라 id 가 키다 — 편집마다 내리면 pan 뒤
    //   한 글자 입력으로 재center 되어 조작이 사라진다.
    private fun resetForDocument() {
        userHasTransformed = false
        record(ViewportWriter.DOCUMENT_RESET, ViewportWriteOutcome.LatchCleared)
    }

    // 방향 전환 — 유효 축이 적용 축과 다르면 옛 축 인스턴스로 화면 중앙 지점을 캡처하고, 새 축 인스턴스가 그 지점을 화면 중앙에 두는
    //   변환(배율 유지)을 산출해 적용 축 · 변환 · 래치 · 추종 억제 표지를 한 번에 쓴다(다음 재구성은 네 값을 함께 본다). 캡처가 null(측정
    //   전 · 빈 문서)이면 축만 바꾼다 — 그 상태의 배치는 초기 배치와 재-clamp 가 새 축으로 맡는다. 문서 전환 프레임은 적용 축이 이미
    //   유효 축으로 다시 시작해 무동작이다.
    private fun writeAxisSwitch(inputs: ViewportWriterInputs, documentState: ViewportDocumentState, context: ViewportWriterContext) {
        val previousAxis = documentState.appliedAxis
        val nextAxis = inputs.pageFlowAxis
        if (nextAxis == previousAxis) {
            record(ViewportWriter.AXIS_SWITCH, ViewportWriteOutcome.Skipped(ViewportSkipReason.SAME_AXIS))
            return
        }
        val viewportSize = context.viewportSize()
        val anchor = context.inputCoordinateResolverFor(previousAxis).captureViewportAnchor(
            document = context.document,
            transformState = transformState,
            viewportSize = viewportSize,
            dpi = context.dpi
        )
        if (anchor == null) {
            documentState.appliedAxis = nextAxis
            record(ViewportWriter.AXIS_SWITCH, ViewportWriteOutcome.Skipped(ViewportSkipReason.NO_CAPTURE))
            return
        }
        val before = transformState
        val switched = context.viewportCalculatorFor(nextAxis).computeAnchorCenteredTransform(
            document = context.document,
            anchor = anchor,
            scale = before.scale,
            viewportSize = viewportSize,
            dpi = context.dpi
        )
        axisSwitchFollowMark = context.caretFollowKeyFor(nextAxis, context.inputCoordinateResolverFor(nextAxis), context.document)
        documentState.appliedAxis = nextAxis
        transformState = switched
        userHasTransformed = true
        record(
            ViewportWriter.AXIS_SWITCH,
            ViewportWriteOutcome.Wrote(before, switched, ViewportWriteDetail.AxisSwitch(previousAxis, nextAxis, anchor))
        )
    }

    // 재-clamp — 문서 · viewport 기하 변화 시 변환을 clamp 밴드 안으로 정정한다. 문서 교차축 크기 변화면 확대 상태의 교차축 중심축을
    //   고정한다 — 초기 배치 재-fit 과의 이중 적용은 래치가 내려간 구간을 배제하는 술어([ContentWidthReclampDecision])가 막는다(그
    //   구간은 초기 배치가 절대값을 쓴다).
    private fun writeReclamp(documentState: ViewportDocumentState, context: ViewportWriterContext) {
        val previous = documentState.reclampBasis.last
        val current = ContentWidthBasis(context.document.id, context.dpi, context.appliedAxis, context.crossExtentPx)
        documentState.reclampBasis.last = current
        val viewportSize = context.viewportSize()
        val before = transformState
        if (ContentWidthReclampDecision.keepsCenterAxis(previous, current, userHasTransformed)) {
            val kept = context.viewportCalculator.constrainTransformKeepingCenterAxis(
                document = context.document,
                transformState = before,
                previousCrossExtentPx = previous!!.crossExtentPx,
                viewportSize = viewportSize,
                dpi = context.dpi
            )
            transformState = kept
            record(
                ViewportWriter.RECLAMP,
                ViewportWriteOutcome.Wrote(
                    before, kept,
                    ViewportWriteDetail.ReclampKeepAxis(current.axis, previous.crossExtentPx, current.crossExtentPx)
                )
            )
        } else {
            val clamped = context.viewportCalculator.constrainTransform(
                document = context.document,
                transformState = before,
                viewportSize = viewportSize,
                dpi = context.dpi
            )
            transformState = clamped
            record(ViewportWriter.RECLAMP, ViewportWriteOutcome.Wrote(before, clamped, null))
        }
    }

    // 페이지 점프 — 사이드바 · 키보드 페이지 이동의 단발 요청(주축 중앙 배치 · 교차축 보존). viewport 미측정이면 소진하지 않고 보류한다
    //   (측정 뒤 viewportSize 키로 재시도).
    private fun writePageJump(
        inputs: ViewportWriterInputs,
        documentState: ViewportDocumentState,
        context: ViewportWriterContext,
        callbacks: ViewportWriterCallbacks,
    ) {
        val request = inputs.pageJumpRequest ?: return record(
            ViewportWriter.PAGE_JUMP, ViewportWriteOutcome.Skipped(ViewportSkipReason.NO_REQUEST)
        )
        val viewportSize = context.viewportSize()
        if (viewportSize.width <= 0 || viewportSize.height <= 0) {
            record(ViewportWriter.PAGE_JUMP, ViewportWriteOutcome.Skipped(ViewportSkipReason.UNMEASURED))
            return
        }
        val before = transformState
        val target = context.viewportCalculator.computePageJumpTransform(
            document = context.document,
            targetPageId = request,
            currentTransform = placementBase(documentState, context),
            viewportSize = viewportSize,
            dpi = context.dpi
        )
        transformState = target
        userHasTransformed = true
        record(ViewportWriter.PAGE_JUMP, ViewportWriteOutcome.Wrote(before, target, null))
        callbacks.onPageJumpHandled()
    }

    // 커서 추종 — 무동작 규칙 11종을 순서대로 본다(Renderer Spec §20):
    //   1 키 미해상 · 2 문서당 첫 non-null 관측(arming) · 3 포인터 배치 커서 / 축 전환 표지(소진은 규칙 1 뒤 — 키가 non-null 로 관측된
    //   처리에서만 소비해야 모드 전환 · 문서 전이창의 중간 null 이 표지를 삼키지 않고, 표지가 무한 존속해 정당한 후속 추종을 막지 않는다) ·
    //   4 비-TextInput 모드 · 5 viewport 미측정 · 6 산출 target 이 base 와 같음(write 0 · 래치 0 — 동일값에 래치를 세우면 이후 split-view
    //   재measure 의 초기 center 가 영구 소진된다) · 7 선택 활성 · 8 선택 드래그 · 9 되돌림 요청 미소진(그 처리의 배치는 되돌림 writer
    //   한 경로만 소유) · 10 화면 유지 요청 미소진(ADR-0234 — 그 처리의 배치는 화면 유지 writer 한 경로만 소유) ·
    //   11 수식 편집 패널 열림(ADR-0289 — 열린 동안 반영이 커서를 옮겨도 dim 아래 문서를 스크롤하지 않아 편집 위치 카드와 수식이
    //   붙어 있다. 닫힘 전이도 이 writer 의 키라 그 처리에서 지금 커서를 한 번 다시 평가한다).
    //   규칙 1~6 의 순서는 규범이고 7~11 은 그 뒤다 — 규칙 6 이 순수 산출이라 그 뒤에 두어도 write 도달 여부는 같다.
    private fun writeCaretFollow(inputs: ViewportWriterInputs, documentState: ViewportDocumentState, context: ViewportWriterContext) {
        val pointerOrigin = pointerPlacedCursor != null && pointerPlacedCursor == context.cursor
        val axisSwitchOrigin = axisSwitchFollowMark != null && axisSwitchFollowMark == inputs.caretFollowKey
        val key = inputs.caretFollowKey ?: return skipFollow(ViewportSkipReason.FOLLOW_KEY_UNRESOLVED)     // 규칙 1
        pointerPlacedCursor = null                                                                         // 마크 소진(규칙 1 뒤)
        axisSwitchFollowMark = null                                                                        // 전환 표지 소진(같은 자리)
        if (!documentState.followArmed) {
            documentState.followArmed = true
            return skipFollow(ViewportSkipReason.FOLLOW_ARMING)                                            // 규칙 2
        }
        if (pointerOrigin) return skipFollow(ViewportSkipReason.FOLLOW_POINTER_PLACED)                    // 규칙 3
        if (axisSwitchOrigin) return skipFollow(ViewportSkipReason.FOLLOW_AXIS_SWITCH)                    // 규칙 3 (축 전환)
        if (context.inputMode !is InputMode.TextInput) return skipFollow(ViewportSkipReason.FOLLOW_NOT_TEXT_INPUT) // 규칙 4
        val viewportSize = context.viewportSize()
        if (viewportSize.width <= 0 || viewportSize.height <= 0) return skipFollow(ViewportSkipReason.UNMEASURED) // 규칙 5
        val base = placementBase(documentState, context)
        val target = context.viewportCalculator.computeBringIntoViewTransform(
            document = context.document,
            pageId = key.pageId,
            rectPageLocal = key.rect,
            currentTransform = base,
            viewportSize = viewportSize,
            dpi = context.dpi
        )
        if (target == base) return skipFollow(ViewportSkipReason.FOLLOW_SAME_TARGET)                      // 규칙 6
        if (!context.selectionFragmentsEmpty) return skipFollow(ViewportSkipReason.FOLLOW_SELECTION_ACTIVE) // 규칙 7
        if (context.selectionDragActive) return skipFollow(ViewportSkipReason.FOLLOW_SELECTION_DRAG)      // 규칙 8
        if (inputs.revealRequest != null) return skipFollow(ViewportSkipReason.FOLLOW_REVEAL_PENDING)     // 규칙 9
        if (inputs.viewportHoldRequest != null) return skipFollow(ViewportSkipReason.FOLLOW_HOLD_PENDING) // 규칙 10
        if (inputs.formulaPanelOpen) return skipFollow(ViewportSkipReason.FOLLOW_FORMULA_PANEL)           // 규칙 11
        val before = transformState
        transformState = target
        userHasTransformed = true
        record(
            ViewportWriter.CARET_FOLLOW,
            ViewportWriteOutcome.Wrote(before, target, ViewportWriteDetail.CaretFollow(key, base, viewportSize.height))
        )
    }

    // 되돌림(Undo/Redo) 지점 노출 — 요청 소비 + 뷰포트 이동 + 강조 대상 갱신. 이동과 강조는 분리된다 — 이동이 0(target == base)이어도
    //   강조는 발화한다("이미 화면 안이면 이동하지 않는다" 와 "변경 영역이 강조된다" 는 별개 요구). 기하가 진짜 미해상(대상 페이지 소멸 ·
    //   caret 미해상 · 문단 id 소멸)이면 소진만 한다. viewport 미측정이면 소진하지 않고 보류한다.
    private fun writeReveal(
        inputs: ViewportWriterInputs,
        documentState: ViewportDocumentState,
        context: ViewportWriterContext,
        callbacks: ViewportWriterCallbacks,
    ) {
        val request = inputs.revealRequest ?: return record(
            ViewportWriter.REVEAL, ViewportWriteOutcome.Skipped(ViewportSkipReason.NO_REQUEST)
        )
        val viewportSize = context.viewportSize()
        if (viewportSize.width <= 0 || viewportSize.height <= 0) {
            record(ViewportWriter.REVEAL, ViewportWriteOutcome.Skipped(ViewportSkipReason.UNMEASURED))
            return
        }
        val geometry = resolveRevealGeometry(request.target, context.document, context.layoutEngine)
        if (geometry == null) {
            record(
                ViewportWriter.REVEAL,
                ViewportWriteOutcome.Skipped(
                    ViewportSkipReason.REVEAL_UNRESOLVED, ViewportWriteDetail.RevealUnresolved(request.target)
                )
            )
            callbacks.onRevealHandled()
            return
        }
        val band = ViewportWriteDetail.RevealBand(
            resolution = geometry.resolution,
            pageNumber = context.document.pages.indexOfFirst { it.id == geometry.bandPageId } + 1,
            bandRect = geometry.bandRect
        )
        val before = transformState
        val base = placementBase(documentState, context)
        val target = context.viewportCalculator.computeBringIntoViewTransform(
            document = context.document,
            pageId = geometry.bandPageId,
            rectPageLocal = geometry.bandRect,
            currentTransform = base,
            viewportSize = viewportSize,
            dpi = context.dpi
        )
        if (target != base) {
            transformState = target
            userHasTransformed = true
            record(ViewportWriter.REVEAL, ViewportWriteOutcome.Wrote(before, target, band))
        } else {
            record(ViewportWriter.REVEAL, ViewportWriteOutcome.Skipped(ViewportSkipReason.REVEAL_SAME_TARGET, band))
        }
        revealHighlight = RevealHighlight(request.sequence, geometry.bands)
        callbacks.onRevealHandled()
    }

    // 페이지 명령 뒤 화면 유지(ADR-0234) — 내용 앵커가 지금 문서에서 해상되면(보던 글자가 옮겨 간 페이지 · 자리) 그 자리, 아니면 page
    //   앵커(페이지가 사라졌으면 평탄 순번 폴백 — 삭제한 슬롯)를 화면 중앙에 둔다. 배율은 유지한다. 처리 순서의 마지막 writer 라 같은
    //   처리의 재-clamp 결과를 덮는다(산출이 이미 clamp 를 지나 충돌하지 않는다). viewport 미측정이면 소진하지 않고 보류한다.
    private fun writeViewportHold(
        inputs: ViewportWriterInputs,
        context: ViewportWriterContext,
        callbacks: ViewportWriterCallbacks,
    ) {
        val request = inputs.viewportHoldRequest ?: return record(
            ViewportWriter.VIEWPORT_HOLD, ViewportWriteOutcome.Skipped(ViewportSkipReason.NO_REQUEST)
        )
        val viewportSize = context.viewportSize()
        if (viewportSize.width <= 0 || viewportSize.height <= 0) {
            record(ViewportWriter.VIEWPORT_HOLD, ViewportWriteOutcome.Skipped(ViewportSkipReason.UNMEASURED))
            return
        }
        val textAnchor = request.anchor.text?.let { text ->
            resolveTextViewportAnchor(context.document, context.layoutEngine, text)
        }
        val anchor = textAnchor ?: request.anchor.page
        val before = transformState
        val target = context.viewportCalculator.computeAnchorCenteredTransform(
            document = context.document,
            anchor = anchor,
            scale = before.scale,
            viewportSize = viewportSize,
            dpi = context.dpi
        )
        transformState = target
        userHasTransformed = true
        record(
            ViewportWriter.VIEWPORT_HOLD,
            ViewportWriteOutcome.Wrote(before, target, ViewportWriteDetail.ViewportHold(textAnchor != null, anchor))
        )
        callbacks.onViewportHoldHandled()
    }

    // 점프 · 추종 · 되돌림의 기준값 — [InitialPlacementBaseDecision]: 초기 배치의 마지막 commit 이 지금 트리거와 여전히 같으면(또는 래치가
    //   서 있으면) 화면에 보이는 현재 변환, 다르면 초기 배치를 다시 산출한 값. 재산출의 크기 인자는 기준 크기(IME 이전 측정)다 — 초기 배치가
    //   commit 하는 변환과 같은 basis 여야 한다.
    private fun placementBase(documentState: ViewportDocumentState, context: ViewportWriterContext): TransformState {
        val basis = context.centerBasisSize()
        val currentTrigger = CenterTrigger(
            viewportWidth = basis.width,
            viewportHeight = basis.height,
            crossExtentPx = context.crossExtentPx,
            axis = context.appliedAxis,
            userHasTransformed = false,
            documentId = context.document.id
        )
        return if (
            InitialPlacementBaseDecision.usesCurrentTransform(
                userHasTransformed = userHasTransformed,
                committed = documentState.initialPlacementCommit.last,
                current = currentTrigger
            )
        ) {
            transformState
        } else {
            context.viewportCalculator.computeInitialTransform(
                document = context.document,
                viewportSize = basis,
                dpi = context.dpi,
                anchor = context.restoreAnchor
            )
        }
    }

    private fun skipFollow(reason: ViewportSkipReason) =
        record(ViewportWriter.CARET_FOLLOW, ViewportWriteOutcome.Skipped(reason))

    private fun record(writer: ViewportWriter, outcome: ViewportWriteOutcome) {
        observer.onRecord(ViewportWriteRecord(writer, outcome))
    }
}

/**
 * 편집 캔버스의 뷰포트 writer 효과 — 초기 배치 수집 하나와 writer 2~7 처리 효과 하나.
 *
 * # 초기 배치 수집
 *
 * `snapshotFlow` 다값 관찰 — 초기 배치 기준 크기(IME inset 이전 측정 높이)의 너비 · 높이 / 교차축 크기 / 적용 축 / 사용자 변형 래치 /
 * 문서 id 중 어느 값이 바뀌어도 재방출한다([centerTrigger] 가 읽는 순간의 값으로 만든다). 측정 생명주기에서 한 번뿐인 크기 전이에
 * 가드가 차단되면(예: 측정 프레임의 래치 참) 영구 미발화로 좌상단에 고착되므로, 래치가 거짓으로 돌아오는 등 비-키 입력 변화에도
 * 재방출해 가드 충족 시점에 commit 을 보장한다. 높이도 트리거 · 가드에 넣는다 — 재사용 산식 `computeInitialTransform` 의 IDENTITY
 * early-return 게이트(너비 > 0 AND 높이 > 0)와 맞추지 않으면 높이 0 인 측정 중간 프레임이 IDENTITY 를 commit · 소진한다. 기준
 * 크기는 유효 viewport 크기가 아니라 IME 이전 측정 높이다 — IME 표출로 유효 크기만 줄고 기준은 그대로인 프레임에서 트리거 자체가
 * 재방출되지 않는다(재-fit 억제). 결과가 같은 재방출은 `distinctUntilChanged` 가 흡수한다.
 *
 * # writer 처리 효과
 *
 * [writerInputs] 를 키로 둔 효과 하나가 [EditorViewportArbiter.onWriterInputs] 를 부른다 — 키가 바뀐 writer 만 [ViewportWriter] 순서로
 * 실행한다(UI 조립 Spec §15.2 · Renderer Spec §11.9.1).
 *
 * writer 문맥은 두 효과 모두 홀더로 읽고, 초기 배치 수집은 문서별 상태도 홀더로 읽는다 — 그 수집은 `LaunchedEffect(Unit)` 장수명
 * 수집이라, 붙잡으면 문서 전환 뒤 commit 이 옛 문서 상태로 가고 점프 · 추종 · 되돌림의 기준값 분기가 매번 재산출로 떨어진다. 처리
 * 효과는 문서 id 를 담은 [writerInputs] 가 키라 문서별 상태 · 콜백을 효과가 뜬 구성의 값으로 쓴다.
 *
 * @param centerTrigger 초기 배치 트리거 — 첫 composition 의 람다를 수집이 계속 부르므로, 읽는 값은 State · 홀더여야 한다.
 */
@Composable
internal fun EditorViewportWriterEffects(
    arbiter: EditorViewportArbiter,
    documentState: ViewportDocumentState,
    writerContext: ViewportWriterContext,
    writerInputs: ViewportWriterInputs,
    callbacks: ViewportWriterCallbacks,
    centerTrigger: () -> CenterTrigger,
) {
    val currentDocumentState by rememberUpdatedState(documentState)
    val currentWriterContext by rememberUpdatedState(writerContext)
    LaunchedEffect(Unit) {
        snapshotFlow(centerTrigger)
            .distinctUntilChanged()
            .collect { trigger ->
                // 가드 · center write · commit 은 중재기가 한다(distinct 통과 후 가드 상태 평가 — 차단된 트리거도 방출은 되어
                //   distinct 상태가 정확히 진행). center write 는 래치를 세우지 않는다 — 세우면 split-view · 문서 swap 재center 가
                //   1 회로 소진된다.
                arbiter.onInitialPlacementTrigger(trigger, currentDocumentState, currentWriterContext)
            }
    }
    LaunchedEffect(writerInputs) {
        arbiter.onWriterInputs(
            inputs = writerInputs,
            documentState = documentState,
            context = currentWriterContext,
            callbacks = callbacks,
        )
    }
}

/** writer 한 번의 결과 — DEBUG 로그와 테스트 관측의 단일 원천. */
internal data class ViewportWriteRecord(val writer: ViewportWriter, val outcome: ViewportWriteOutcome)

/** writer 결과. */
internal sealed interface ViewportWriteOutcome {
    /** 변환을 [before] 에서 [after] 로 썼다. [detail] 은 writer 별 부가 관측. */
    data class Wrote(
        val before: TransformState,
        val after: TransformState,
        val detail: ViewportWriteDetail?,
    ) : ViewportWriteOutcome

    /** 변환을 쓰지 않았다. [detail] 은 쓰지 않아도 남기는 관측(되돌림 미해상 대상 · 이미 화면 안인 되돌림 밴드). */
    data class Skipped(val reason: ViewportSkipReason, val detail: ViewportWriteDetail? = null) : ViewportWriteOutcome

    /** 문서 전환으로 사용자 변형 래치를 내렸다(변환은 그대로). */
    data object LatchCleared : ViewportWriteOutcome
}

/** writer 가 변환을 쓰지 않은 이유. */
internal enum class ViewportSkipReason {
    /** 요청형 writer 에 요청이 없다. */
    NO_REQUEST,

    /** viewport 가 아직 측정되지 않았다(요청은 소진하지 않는다). */
    UNMEASURED,

    /** 방향 전환: 유효 축이 이미 적용 축이다. */
    SAME_AXIS,

    /** 방향 전환: 화면 중앙 지점을 캡처하지 못해 적용 축만 바꿨다. */
    NO_CAPTURE,

    /** 추종 규칙 1: 추종 키 미해상. */
    FOLLOW_KEY_UNRESOLVED,

    /** 추종 규칙 2: 문서당 첫 관측(arming). */
    FOLLOW_ARMING,

    /** 추종 규칙 3: 포인터가 놓은 커서. */
    FOLLOW_POINTER_PLACED,

    /** 추종 규칙 3: 방향 전환이 만든 키 변화. */
    FOLLOW_AXIS_SWITCH,

    /** 추종 규칙 4: 텍스트 입력 모드가 아니다. */
    FOLLOW_NOT_TEXT_INPUT,

    /** 추종 규칙 6: 산출 목표가 기준값과 같다. */
    FOLLOW_SAME_TARGET,

    /** 추종 규칙 7: 선택 하이라이트가 보인다. */
    FOLLOW_SELECTION_ACTIVE,

    /** 추종 규칙 8: 선택 핸들 드래그 중. */
    FOLLOW_SELECTION_DRAG,

    /** 추종 규칙 9: 되돌림 요청이 소진되지 않았다. */
    FOLLOW_REVEAL_PENDING,

    /** 추종 규칙 10: 화면 유지 요청이 소진되지 않았다. */
    FOLLOW_HOLD_PENDING,

    /** 추종 규칙 11: 수식 편집 패널이 열려 있다. */
    FOLLOW_FORMULA_PANEL,

    /** 되돌림: 대상 기하 미해상(요청은 소진한다). */
    REVEAL_UNRESOLVED,

    /** 되돌림: 대상 밴드가 이미 화면 안이다(강조는 한다). */
    REVEAL_SAME_TARGET,

    /** 초기 배치: 가드 차단(미측정 · 빈 문서 · 사용자 변형). */
    INITIAL_GUARD_BLOCKED,
}

/** writer 별 부가 관측 — 실기기 판정 로그가 싣던 값. */
internal sealed interface ViewportWriteDetail {
    /** 초기 배치 — 기준 크기 · 유효 크기 · 적용 축 · 복원 앵커. */
    data class InitialPlacement(
        val basisSize: IntSize,
        val viewportSize: IntSize,
        val axis: PageFlowAxis,
        val restoreAnchor: ViewportAnchor?,
    ) : ViewportWriteDetail

    /** 방향 전환 — 옛 축 · 새 축 · 캡처한 화면 중앙 지점. */
    data class AxisSwitch(val previousAxis: PageFlowAxis, val nextAxis: PageFlowAxis, val anchor: ViewportAnchor) :
        ViewportWriteDetail

    /** 재-clamp 중심축 보존 — 축 · 직전 · 현재 교차축 크기. */
    data class ReclampKeepAxis(val axis: PageFlowAxis, val previousCrossExtentPx: Float, val currentCrossExtentPx: Float) :
        ViewportWriteDetail

    /** 커서 추종 — 키 · 기준값(현재 변환 또는 재산출 초기 배치) · 유효 viewport 높이. */
    data class CaretFollow(val key: CaretFollowKey, val base: TransformState, val viewportHeight: Int) : ViewportWriteDetail

    /** 되돌림 미해상 — 요청 대상. */
    data class RevealUnresolved(val target: RevealTarget) : ViewportWriteDetail

    /** 되돌림 밴드 — 해상 종류 · 1-based 페이지 번호(문서에 없으면 0) · 밴드 사각형. */
    data class RevealBand(val resolution: RevealResolution, val pageNumber: Int, val bandRect: RectEMU) : ViewportWriteDetail

    /** 화면 유지 — 내용 앵커로 해상됐는가 · 배치한 앵커. */
    data class ViewportHold(val textAnchor: Boolean, val anchor: ViewportAnchor) : ViewportWriteDetail
}

/** 기록의 수신자. */
internal fun interface ViewportWriteObserver {
    fun onRecord(record: ViewportWriteRecord)
}

/**
 * 프로덕션 기록 수신자 — DEBUG 빌드에서 기록을 실기기 판정 로그 문면(태그 [EDITOR_CANVAS_LOG_TAG])으로 찍는다. 문면은 실기기 로그 앵커라
 * [debugLogLines] 한 곳에서만 만든다.
 */
internal object DebugLogViewportWriteObserver : ViewportWriteObserver {
    override fun onRecord(record: ViewportWriteRecord) {
        if (!BuildConfig.DEBUG) return
        debugLogLines(record).forEach { AndroidLogger.debug(EDITOR_CANVAS_LOG_TAG, it) }
    }
}

/**
 * 기록 하나의 DEBUG 로그 문면 — 없으면 빈 목록. 접두는 실기기 판정의 로그 앵커다: `"center basis="` · `"restore anchor "` ·
 * `"axis switch "` · `"reclamp keep-axis "` · `"follow offsetY "` · `"reveal geometry unresolved "` · `"reveal band "` ·
 * `"reveal geometry fallback "` · `"hold anchor="`. 접두끼리 겹치지 않는다(`"reveal "` 계열과 `"follow offsetY "` 포함).
 */
internal fun debugLogLines(record: ViewportWriteRecord): List<String> {
    val outcome = record.outcome
    val detail = when (outcome) {
        is ViewportWriteOutcome.Wrote -> outcome.detail
        is ViewportWriteOutcome.Skipped -> outcome.detail
        ViewportWriteOutcome.LatchCleared -> null
    } ?: return emptyList()
    return when (detail) {
        is ViewportWriteDetail.InitialPlacement -> {
            val centered = (outcome as ViewportWriteOutcome.Wrote).after
            // 기준 크기가 IME 축소 전후 상수인지 · 그 결과 배율이 흔들리지 않는지의 채록 근거.
            val basisLine = "center basis=(${detail.basisSize.width},${detail.basisSize.height}) " +
                "shrink=${detail.basisSize.height - detail.viewportSize.height} fit=${centered.scale}"
            // 복원 배치 commit — page# 는 앵커에 저장된 순번 그대로. 좌우 배치의 주축은 X 라 두 축을 다 싣는다.
            val restoreLine = detail.restoreAnchor?.let { anchor ->
                "restore anchor page#=${anchor.pageIndex + 1} " +
                    "id=${anchor.pageId.raw.take(8)} axis=${detail.axis} " +
                    "x=${anchor.point.x} y=${anchor.point.y} " +
                    "fit=${centered.scale} offsetX=${centered.offsetX} offsetY=${centered.offsetY}"
            }
            listOfNotNull(basisLine, restoreLine)
        }
        is ViewportWriteDetail.AxisSwitch -> {
            val wrote = outcome as ViewportWriteOutcome.Wrote
            listOf(
                "axis switch ${detail.previousAxis}→${detail.nextAxis} anchor page#=${detail.anchor.pageIndex + 1} " +
                    "point=${detail.anchor.point} scale=${wrote.before.scale}→${wrote.after.scale} " +
                    "offset (${wrote.before.offsetX},${wrote.before.offsetY})→(${wrote.after.offsetX},${wrote.after.offsetY})"
            )
        }
        is ViewportWriteDetail.ReclampKeepAxis -> {
            val wrote = outcome as ViewportWriteOutcome.Wrote
            listOf(
                "reclamp keep-axis ${detail.axis} cross ${detail.previousCrossExtentPx}→${detail.currentCrossExtentPx} " +
                    "offset (${wrote.before.offsetX},${wrote.before.offsetY})→(${wrote.after.offsetX},${wrote.after.offsetY})"
            )
        }
        is ViewportWriteDetail.CaretFollow -> {
            val target = (outcome as ViewportWriteOutcome.Wrote).after
            // 접두 "follow offsetY " 와 그 뒤 첫 값(기준 offsetY)은 가드가 파싱한다. scale 은 commit 되는 배율, vpH 는 유효 높이.
            listOf(
                "follow offsetY ${detail.base.offsetY}→${target.offsetY} offsetX ${detail.base.offsetX}→${target.offsetX} " +
                    "key=(page=${detail.key.pageId.raw.take(8)}," +
                    "rect=${detail.key.rect},pageMain=${detail.key.pageMainOriginPx}) scale=${target.scale} " +
                    "vpH=${detail.viewportHeight}"
            )
        }
        is ViewportWriteDetail.RevealUnresolved -> listOf("reveal geometry unresolved target=${detail.target}")
        is ViewportWriteDetail.RevealBand -> listOfNotNull(
            "reveal band resolution=${detail.resolution} page#=${detail.pageNumber} bandRect=${detail.bandRect}",
            // 0 자 되돌림 대상이 caret 줄 × 측정 폭 폴백으로 해상됐다는 채록 — "unresolved" 와 다른 접두.
            if (detail.resolution == RevealResolution.TEXT_COLLAPSED_FALLBACK) {
                "reveal geometry fallback bandRect=${detail.bandRect}"
            } else {
                null
            }
        )
        is ViewportWriteDetail.ViewportHold -> {
            val wrote = outcome as ViewportWriteOutcome.Wrote
            listOf(
                "hold anchor=${if (detail.textAnchor) "text" else "page"} page#=${detail.anchor.pageIndex + 1} " +
                    "point=${detail.anchor.point} offset (${wrote.before.offsetX},${wrote.before.offsetY})→" +
                    "(${wrote.after.offsetX},${wrote.after.offsetY})"
            )
        }
    }
}

/** 편집 캔버스가 뷰포트 기록을 내는 곳 — 테스트가 기록 수집기를 주입한다. */
internal val LocalViewportWriteObserver = staticCompositionLocalOf<ViewportWriteObserver> { DebugLogViewportWriteObserver }

/**
 * 중앙 정렬 center 발화 트리거 입력 묶음 — snapshotFlow 재방출 동치 비교
 * ([distinctUntilChanged]) 단위.
 *
 * 6 필드 모두 center 발화 조건 또는 측정 생명주기에 영향을 주는 입력이다. [viewportWidth]/
 * [viewportHeight] 는 `viewportSize`(IME 로 축소된 유효 높이)가 아니라 `centerBasisSize`(IME
 * inset 이전 측정 높이)에서 읽는다 — IME 표출로 유효 viewport 만 줄고 basis 가 불변인 프레임에서는
 * 이 트리거 자체가 재방출되지 않아야 초기 center(fit) 가 재적용되지 않기 때문이다.
 *
 * - [viewportWidth] : 측정 완료 판정 source 이자 가로 offsetX 산식 입력.
 * - [viewportHeight] : centering 도메인 전제 — `computeInitialTransform` 의 IDENTITY
 *   early-return 게이트 (width>0 AND height>0) 정합. `computeFitScale` 이 세로 binding 인
 *   문서 기하(태블릿 landscape 캔버스 위 세로로 긴 페이지)에서는 이 값이 **배율(scale) 자체를
 *   바꾸고**, 배율이 `centered(...)` 의 offsetX 산식 입력이라 결과 offsetX 도 함께 바뀐다 — 순수
 *   측정-게이트 입력이 아니다. height 미측정 프레임이 IDENTITY 를 commit·소진하는 것을 차단하는
 *   게이트 역할은 여전히 겸한다.
 * - [crossExtentPx] : 문서 교차축 최대 길이(상하 = 최대 폭, 좌우 = 최대 높이) — 빈 문서 판정 source.
 * - [axis] : 적용 페이지 배열 축 — 축이 바뀐 뒤의 기준값 분기가 옛 축의 commit 을 "지금 트리거와 같다"
 *   로 오판하지 않게 한다(교차축 크기가 우연히 같은 경우 포함).
 * - [userHasTransformed] : 사용자 조작 가드. false 복귀가 재방출을 일으켜 재center 를 보장.
 * - [documentId] : 문서 swap 1 회 재center 트리거.
 *
 * 동일 6 값이면 `==` 가 true → 재방출 억제. 어느 한 필드라도 변하면 `==` 가 false → 재방출.
 *
 * `internal` 가시성 — 순수 단위 테스트(재방출 동치 · [InitialPlacementBaseDecision] 의 기준값
 * 분기 판정)가 테스트 로컬 재현 없이 이 실 값 타입을 직접 구성해 검증한다.
 */
internal data class CenterTrigger(
    val viewportWidth: Int,
    val viewportHeight: Int,
    val crossExtentPx: Float,
    val axis: PageFlowAxis,
    val userHasTransformed: Boolean,
    val documentId: DocumentId
)

/**
 * 커서 추종 스크롤 트리거 키 — [CaretPosition] 의 content-space rect 가 바뀌는 모든 경로
 * 를 관측하기 위한 최소 튜플.
 *
 * - [pageId] : 오버플로 자식 진입·백스페이스 병합 상향 등 표시 페이지 전환을 포착한다.
 * - [rect] : page-local EMU 전체(top/bottom 뿐 아니라 left 도 포함) — 같은 줄 타이핑은 left 만
 *   바뀌므로, 세로 성분만으로 키를 줄이면 첫 글자 입력이 키 변화로 관측되지 않는다.
 * - [pageMainOriginPx] : 커서 페이지 이전 페이지의 `ApplyPageSettings` 등 reflow 로 page-local
 *   rect 는 불변인 채 content rect 만 옮겨지는 경로를 포착한다. 페이지 원점의 **주축** 성분만
 *   싣는다(상하 = Y, 좌우 = X) — 교차축 성분을 실으면 다른 페이지의 교차축 크기 변화만으로 이
 *   페이지 원점의 교차축 성분(문서 교차축 최대 길이 중심축 정렬)이 바뀌어 caret 이동과 무관한 재추종이
 *   발화한다. 그 경우의 화면은 재-clamp 의 교차축 중심축 보존이 고정한다.
 *
 * `transformState`/`viewportSize`/`document` 인스턴스는 의도적으로 제외한다 — 포함하면 pan/zoom·
 * 리사이즈·caret 무관 편집마다 재평가되어 자기 루프 또는 과다 발화가 된다.
 */
internal data class CaretFollowKey(
    val pageId: PageId,
    val rect: RectEMU,
    val pageMainOriginPx: Float
)

/**
 * 중앙 정렬 center 발화 가드 술어 — Android/Compose 비의존 순수 함수.
 *
 * 가드 정의 SSoT (DRY) 로, center 결선의 collect 본문에서 호출되어 distinctUntilChanged
 * 통과 후 가드 상태를 fresh 평가한다.
 */
internal object CenterTriggerDecision {
    /**
     * 측정 완료(width>0 AND height>0) + 비어있지 않은 문서 + 사용자 미조작 시에만 center 발화.
     *
     * viewport 게이트 (`width>0 AND height>0`)는 재사용 도메인 산식
     * `computeInitialTransform` 의 IDENTITY early-return 게이트와 동치 — height>0 을 누락하면
     * width>0 & height==0 측정 중간 프레임에서 IDENTITY(offsetX=0)가 commit·소진되어 좌상단
     * 고착이 height 축에서 재현되므로, viewport 유효성 게이트를 도메인 산식과 정확히 일치시킨다.
     *
     * @param viewportWidth viewport pixel 가로 (측정 완료 판정).
     * @param viewportHeight viewport pixel 세로 (centering 도메인 전제).
     * @param crossExtentPx 문서 교차축 최대 길이 pixel (빈 문서 판정).
     * @param userHasTransformed 사용자 pan/zoom 발생 가드.
     * @return 위 4 조건을 모두 충족하면 true.
     */
    fun shouldCenter(
        viewportWidth: Int,
        viewportHeight: Int,
        crossExtentPx: Float,
        userHasTransformed: Boolean
    ): Boolean =
        viewportWidth > 0 && viewportHeight > 0 && crossExtentPx > 0f && !userHasTransformed
}

/**
 * 페이지 점프 · 커서 추종 · 되돌림 노출 세 기준값 분기가 "지금 화면에 보이는 변환" 을 기준으로
 * 쓸지 "초기 배치를 다시 산출한 값" 을 기준으로 쓸지 가르는 가드 술어 — Android/Compose
 * 비의존 순수 함수([CenterTriggerDecision] 과 동형).
 *
 * [userHasTransformed] 가 참(사용자가 이미 뷰포트를 조작했다)이면 무조건 현재 변환을 쓴다.
 * 거짓이면 초기 배치 writer 가 이 문서에서 마지막으로 commit 한 트리거([committed])와 지금
 * 시점의 트리거([current])가 같은지로 가른다.
 *
 * - 같으면 — 초기 배치가 지금의 기준 입력(기준 크기 · 문서 교차축 최대 길이 · 축 · 문서 id)으로 이미 화면에
 *   반영됐다. 그 뒤 화면 변환을 바꾼 것은 재-clamp 보정뿐이므로(사용자 조작 · 점프 · 추종 ·
 *   되돌림 · 방향 전환 · 화면 유지는 래치를 세운다) 지금 화면에 보이는 변환이 곧 기준이다. 트리거는 문서 **구조**
 *   (페이지 수 · 높이)를 담지 않으므로, commit 이후 앵커 페이지 앞에 페이지가 끼어들어도 이
 *   갈래에 남는다 — 그때 초기 배치를 재산출하면 앵커가 새 문서 위의 다른 위치로 해상되어 화면에
 *   보이지 않는 기준값이 되기 때문에, 재산출하지 않는 것이 이 갈래의 목적이다.
 * - 다르면 — 아직 한 번도 commit 되지 않았거나 commit 이후 기준 입력이 바뀌어 writer 가 곧
 *   재commit 할 창이다. 그 writer 가 commit 할 값과 같은 초기 배치를 다시 산출해 기준으로 쓴다
 *   (첫 commit 전에 요청이 와도 초기 중앙 정렬을 잃지 않는다).
 */
internal object InitialPlacementBaseDecision {
    fun usesCurrentTransform(
        userHasTransformed: Boolean,
        committed: CenterTrigger?,
        current: CenterTrigger
    ): Boolean = userHasTransformed || committed == current
}

/**
 * [CenterTrigger] 초기 배치 writer 가 최근 commit 한 값의 composition 비관측 보관소
 * ([ContentWidthBasisHolder] 와 동형 — `State` 가 아니므로 갱신이 재구성을 유발하지 않는다).
 * 문서마다 새로 만들어지며(문서 전환 시 이전 commit 은 새 문서와 무관), commit 전에는 null 이다.
 */
internal class InitialPlacementCommitHolder(var last: CenterTrigger? = null)

/**
 * 뷰포트 이탈 캡처 판정 결과 — 이탈 캡처 효과가 집행할 행동 3갈래.
 *
 * - [Record] : 캡처된 지점을 새 앵커로 기록한다.
 * - [Retain] : 아무 것도 하지 않는다(진입 앵커를 그대로 둔다, 또는 방어적 null 캡처를 버린다).
 * - [Clear] : 저장된 앵커를 지운다(순수 fit-whole 세션).
 */
internal sealed interface ViewportAnchorCaptureOutcome {
    data class Record(val anchor: ViewportAnchor) : ViewportAnchorCaptureOutcome
    data object Retain : ViewportAnchorCaptureOutcome
    data object Clear : ViewportAnchorCaptureOutcome
}

/**
 * 뷰포트 이탈 캡처 판정 가드 술어 — Android/Compose 비의존 순수 함수([CenterTriggerDecision] 과
 * 동형).
 *
 * 사용자가 뷰포트를 조작한 적이 있으면([userHasTransformed]) 이번 캡처가 최신 위치다 — 해상되면
 * ([captured] non-null) 그 지점을 [ViewportAnchorCaptureOutcome.Record] 로 기록하고, 방어적으로
 * null(측정 전·빈 문서)이면 [ViewportAnchorCaptureOutcome.Retain](아무 것도 하지 않는다).
 *
 * 사용자가 조작한 적이 없으면 이번 캡처는 진입 배치를 그대로 되읽은 것일 뿐이라 새 정보가
 * 아니다 — 진입 앵커가 있으면([hasRestoreAnchor]) 그 값을 재캡처로 덮어쓰지 않고
 * [ViewportAnchorCaptureOutcome.Retain] 하고(재캡처는 clamp 된 지점이 원 앵커를 덮어 viewport 가
 * 세션마다 표류하게 한다), 진입 앵커도 없으면(순수 fit-whole 세션) [ViewportAnchorCaptureOutcome
 * .Clear] 로 저장된 앵커를 지운다.
 */
internal object ViewportAnchorCaptureDecision {
    fun decide(
        userHasTransformed: Boolean,
        hasRestoreAnchor: Boolean,
        captured: ViewportAnchor?
    ): ViewportAnchorCaptureOutcome = if (userHasTransformed) {
        captured?.let { ViewportAnchorCaptureOutcome.Record(it) } ?: ViewportAnchorCaptureOutcome.Retain
    } else if (hasRestoreAnchor) {
        ViewportAnchorCaptureOutcome.Retain
    } else {
        ViewportAnchorCaptureOutcome.Clear
    }
}

/**
 * 문서 교차축 크기 재-clamp 보정의 직전 기준값 — 재-clamp writer 가 매 실행마다 문서별 상태의
 * 보관소([ViewportDocumentState.reclampBasis])에 남기는 (문서 · dpi · 축 · 교차축 크기) 스냅숏이다.
 *
 * @property documentId 스냅숏 시점 문서 id — 문서 전환 프레임을 판별하는 키.
 * @property dpi 스냅숏 시점 화면 dpi — 화면 density 가 바뀌어(표시 크기 변경 등) 폭 px 의 격자가
 *   달라진 프레임을 판별하는 키(격자가 다른 두 폭 px 의 반-차는 중심축 이동량이 아니다).
 * @property axis 스냅숏 시점 적용 페이지 배열 축 — 축이 바뀐 프레임은 "같은 배치의 교차축 크기 변화" 가
 *   아니다(전환 writer 가 이미 맞춘 변환에 보정이 이중으로 얹히지 않게 한다).
 * @property crossExtentPx 스냅숏 시점 문서 교차축 최대 길이(px — 상하 = 최대 폭, 좌우 = 최대 높이).
 */
internal data class ContentWidthBasis(
    val documentId: DocumentId,
    val dpi: Float,
    val axis: PageFlowAxis,
    val crossExtentPx: Float
)

/** [ContentWidthBasis] 의 composition 비관측 보관소 — `State` 가 아니므로 갱신이 재구성을 유발하지 않는다. */
internal class ContentWidthBasisHolder(var last: ContentWidthBasis)

/**
 * 교차축 최대 길이 변화 시 확대 상태 교차축 중심축 고정
 * ([constrainTransformKeepingCenterAxis][ViewportCalculator.constrainTransformKeepingCenterAxis]) 발화 가드 술어 — Android/Compose 비의존 순수 함수 ([CenterTriggerDecision] 과 동형).
 */
internal object ContentWidthReclampDecision {
    /**
     * 사용자 변형 상태(확대/이동 등으로 clamp 가 수동 위치를 보존해야 하는 상태) + 같은 문서 +
     * 같은 dpi + 같은 축 + 교차축 크기 변화 5 조건을 모두 충족할 때만 중심축 보정을 발화한다.
     *
     * [previous] 가 null(재-clamp writer 최초 실행 — [ContentWidthBasisHolder] 는 항상 현재 크기로
     * seed 되므로 실제로는 도달하지 않는 방어적 분기)이거나 [userHasTransformed] 가 false(문서
     * 전환 직후·초기 진입 등 CenterTrigger 가 절대값을 쓰는 구간)이면 false — 두 writer 의 발화
     * 조건이 서로 소라 이중 적용이 writer 실행 순서와 무관하게 차단된다. 문서·dpi·축이 다르면(문서
     * 전환·화면 density 변화·방향 전환) 두 크기 px 비교 자체가 무의미하므로 false. 크기가 같으면
     * 보정량이 0 이라 false(무해하나 불필요한 재-clamp 재계산을 피한다).
     *
     * @param previous 직전 스냅숏 (재-clamp writer 최초 실행 시 이론상 null).
     * @param current 이번 스냅숏.
     * @param userHasTransformed 사용자 pan/zoom/점프/추종/되돌림/방향 전환/화면 유지 발생 가드.
     * @return 5 조건을 모두 충족하면 true.
     */
    fun keepsCenterAxis(
        previous: ContentWidthBasis?,
        current: ContentWidthBasis,
        userHasTransformed: Boolean
    ): Boolean =
        previous != null && userHasTransformed &&
            previous.documentId == current.documentId &&
            previous.dpi == current.dpi &&
            previous.axis == current.axis &&
            previous.crossExtentPx != current.crossExtentPx
}
