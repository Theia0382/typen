package com.starpiece.docunote.presentation.compose.screens

import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.Cursor
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.application.viewmodel.RevealRequest
import com.starpiece.docunote.application.viewmodel.ViewportHoldRequest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.editor.RevealArea
import com.starpiece.docunote.domain.editor.RevealTarget
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.ViewportAnchor
import com.starpiece.docunote.domain.layout.ViewportHoldAnchor
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.compose.screens.editor.PageNavigationGuardHarness
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ViewportCalculator
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import io.mockk.mockk
import org.junit.Test

/**
 * [EditorViewportArbiter] 의 처리 구조 가드 — 키 부분집합 · 같은 처리 안 순서 · 읽기 시점(UI 조립 Spec §15.2 · Renderer Spec §11.9.1).
 *
 * 실 [ViewportManagerImpl] 위에서 돈다(Robolectric 없음). 문서는 400 × 900 px 페이지 5 장(@160 dpi), viewport 1000 × 700 px.
 *
 * # 오라클
 *
 * - 키 부분집합의 기대 writer 집합은 아래 표의 **수기 리터럴**이다 — 중재기의 비교 함수를 다시 부르지 않는다.
 * - 같은 처리 안 순서는 관계 오라클이다 — 뒤 writer 기록의 `before` 가 앞 writer 기록의 `after` 와 같다(산식을 다시 계산하지 않는다).
 * - 읽기 시점(방향 전환과 재-clamp 동시)은 산출점 호출 횟수로 잰다 — 재-clamp 가 처리 진입 시점 축(옛 축)의 산출점을 부른다.
 *
 * | 바꾼 키 | 실행되는 writer |
 * |---|---|
 * | 문서 id | 문서 전환 · 방향 전환 |
 * | 유효 축 | 방향 전환 |
 * | 적용 축 · 누적 높이 · 누적 폭 | 재-clamp |
 * | viewport 크기 | 재-clamp · 페이지 점프 · 되돌림 · 화면 유지 |
 * | 점프 요청 | 페이지 점프 |
 * | 추종 키 · 수식 편집 패널 열림 | 커서 추종 |
 * | 되돌림 요청 | 되돌림 |
 * | 화면 유지 요청 | 화면 유지 |
 * | 없음(같은 입력) | 없음 |
 */
class EditorViewportArbiterTest {

    private val dpi = 160f
    private val viewportSize = IntSize(1000, 700)
    private val document: Document = PageNavigationGuardHarness.buildStaticDocument(5)
    private val vertical = ViewportManagerImpl(PageFlowAxis.VERTICAL)
    private val horizontal = ViewportManagerImpl(PageFlowAxis.HORIZONTAL)
    private val recorder = ViewportWriteRecorder()
    private val callbackCalls = mutableListOf<String>()
    private val callbacks = ViewportWriterCallbacks(
        onPageJumpHandled = { callbackCalls += "jump" },
        onRevealHandled = { callbackCalls += "reveal" },
        onViewportHoldHandled = { callbackCalls += "hold" },
    )

    private fun context(
        calculatorFor: (PageFlowAxis) -> ViewportCalculator = { if (it == PageFlowAxis.VERTICAL) vertical else horizontal },
        appliedAxis: PageFlowAxis = PageFlowAxis.VERTICAL,
    ) = ViewportWriterContext(
        document = document,
        dpi = dpi,
        appliedAxis = appliedAxis,
        viewportCalculator = calculatorFor(appliedAxis),
        viewportCalculatorFor = calculatorFor,
        inputCoordinateResolverFor = { if (it == PageFlowAxis.VERTICAL) vertical else horizontal },
        caretFollowKeyFor = { _, _, _ -> null },
        viewportSize = { viewportSize },
        centerBasisSize = { viewportSize },
        crossExtentPx = 400f,
        restoreAnchor = null,
        layoutEngine = mockk<LayoutEngine>(relaxed = true),
        cursor = Cursor(paragraphId = (document.pages[0] as PermanentPage).flow.paragraphs.first().id, charOffset = 0),
        inputMode = InputMode.TextInput,
        selectionFragmentsEmpty = true,
        selectionDragActive = false,
    )

    private val baseInputs = ViewportWriterInputs(
        documentId = document.id,
        pageFlowAxis = PageFlowAxis.VERTICAL,
        appliedAxis = PageFlowAxis.VERTICAL,
        cumulativeContentHeightPx = 4500f,
        cumulativeContentWidthPx = 400f,
        viewportSize = viewportSize,
        pageJumpRequest = null,
        caretFollowKey = null,
        revealRequest = null,
        viewportHoldRequest = null,
    )

    /** 첫 장 위쪽 caret 을 가리키는 추종 키(첫 장 page-local y 10 ~ 30 px). */
    private val firstPageCaretKey = CaretFollowKey(
        pageId = document.pages[0].id,
        rect = RectEMU(left = 0L, top = 10L * 5_715L, right = 2L * 5_715L, bottom = 30L * 5_715L),
        pageMainOriginPx = 0f,
    )

    /** 문서 맨 아래보다 더 아래로 밀린 변환 — 재-clamp 가 반드시 바꾼다(첫 장은 화면 밖). */
    private val overscrolled = TransformState(scale = 1f, offsetX = 0f, offsetY = 1_000_000f)

    private fun writers() = recorder.records.map { it.writer }

    @Test
    fun `첫 처리는 모든 writer 를 ViewportWriter 순서로 실행한다`() {
        val arbiter = EditorViewportArbiter(recorder)

        arbiter.onWriterInputs(baseInputs, documentState(), context(), callbacks)

        assertThat(writers()).containsExactly(
            ViewportWriter.DOCUMENT_RESET,
            ViewportWriter.AXIS_SWITCH,
            ViewportWriter.RECLAMP,
            ViewportWriter.PAGE_JUMP,
            ViewportWriter.CARET_FOLLOW,
            ViewportWriter.REVEAL,
            ViewportWriter.VIEWPORT_HOLD,
        ).inOrder()
    }

    @Test
    fun `키가 바뀐 writer 만 실행한다`() {
        val otherKey = firstPageCaretKey.copy(pageMainOriginPx = 1f)
        val cases: List<Pair<ViewportWriterInputs, Set<ViewportWriter>>> = listOf(
            baseInputs.copy(documentId = DocumentId.generate()) to setOf(ViewportWriter.DOCUMENT_RESET, ViewportWriter.AXIS_SWITCH),
            baseInputs.copy(pageFlowAxis = PageFlowAxis.HORIZONTAL) to setOf(ViewportWriter.AXIS_SWITCH),
            baseInputs.copy(appliedAxis = PageFlowAxis.HORIZONTAL) to setOf(ViewportWriter.RECLAMP),
            baseInputs.copy(cumulativeContentHeightPx = 5400f) to setOf(ViewportWriter.RECLAMP),
            baseInputs.copy(cumulativeContentWidthPx = 500f) to setOf(ViewportWriter.RECLAMP),
            baseInputs.copy(viewportSize = IntSize(1000, 600)) to setOf(
                ViewportWriter.RECLAMP, ViewportWriter.PAGE_JUMP, ViewportWriter.REVEAL, ViewportWriter.VIEWPORT_HOLD
            ),
            baseInputs.copy(pageJumpRequest = document.pages[2].id) to setOf(ViewportWriter.PAGE_JUMP),
            baseInputs.copy(caretFollowKey = otherKey) to setOf(ViewportWriter.CARET_FOLLOW),
            baseInputs.copy(formulaPanelOpen = true) to setOf(ViewportWriter.CARET_FOLLOW),
            baseInputs.copy(revealRequest = revealRequest()) to setOf(ViewportWriter.REVEAL),
            baseInputs.copy(viewportHoldRequest = holdRequest()) to setOf(ViewportWriter.VIEWPORT_HOLD),
            baseInputs to emptySet(),
        )
        for ((changed, expected) in cases) {
            val arbiter = EditorViewportArbiter(recorder)
            arbiter.onWriterInputs(baseInputs, documentState(), context(), callbacks)
            recorder.clear()

            arbiter.onWriterInputs(changed, documentState(), context(), callbacks)

            assertWithMessage("바꾼 입력=$changed").that(writers().toSet()).isEqualTo(expected)
        }
    }

    @Test
    fun `같은 처리에서 재-clamp 와 추종이 함께 돌면 추종은 재-clamp 가 쓴 변환에서 출발한다`() {
        val arbiter = EditorViewportArbiter(recorder)
        val state = documentState()
        arbiter.onWriterInputs(baseInputs.copy(caretFollowKey = firstPageCaretKey.copy(pageMainOriginPx = 1f)), state, context(), callbacks)
        arbiter.onGestureTransform(overscrolled)
        recorder.clear()

        arbiter.onWriterInputs(
            baseInputs.copy(cumulativeContentHeightPx = 4501f, caretFollowKey = firstPageCaretKey),
            state, context(), callbacks
        )

        val reclamp = recorder.wrote(ViewportWriter.RECLAMP).single()
        val follow = recorder.wrote(ViewportWriter.CARET_FOLLOW).single()
        assertWithMessage("전제 — 재-clamp 가 변환을 바꿨다").that(reclamp.after).isNotEqualTo(reclamp.before)
        assertWithMessage("추종의 출발 변환 = 같은 처리 재-clamp 의 결과").that(follow.before).isEqualTo(reclamp.after)
        assertThat(writers()).containsExactly(ViewportWriter.RECLAMP, ViewportWriter.CARET_FOLLOW).inOrder()
    }

    @Test
    fun `되돌림과 추종이 같은 처리에서 돌면 추종은 규칙 9 로 건너뛰고 되돌림이 변환을 쓴다`() {
        val arbiter = EditorViewportArbiter(recorder)
        val state = documentState()
        arbiter.onWriterInputs(baseInputs.copy(caretFollowKey = firstPageCaretKey.copy(pageMainOriginPx = 1f)), state, context(), callbacks)
        arbiter.onGestureTransform(vertical.constrainTransform(document, overscrolled, viewportSize, dpi))
        recorder.clear()

        val request = revealRequest()
        arbiter.onWriterInputs(baseInputs.copy(caretFollowKey = firstPageCaretKey, revealRequest = request), state, context(), callbacks)

        assertThat(recorder.skipped(ViewportWriter.CARET_FOLLOW).map { it.reason })
            .containsExactly(ViewportSkipReason.FOLLOW_REVEAL_PENDING)
        assertThat(recorder.wrote(ViewportWriter.CARET_FOLLOW)).isEmpty()
        val reveal = recorder.wrote(ViewportWriter.REVEAL).single()
        assertThat(arbiter.transformState).isEqualTo(reveal.after)
        assertThat(arbiter.revealHighlight?.sequence).isEqualTo(request.sequence)
        assertThat(callbackCalls).containsExactly("reveal")
    }

    @Test
    fun `수식 편집 패널이 열린 동안 추종은 규칙 11 로 건너뛰고 닫힘 전이에서 지금 커서로 다시 평가한다`() {
        val arbiter = EditorViewportArbiter(recorder)
        val state = documentState()
        arbiter.onWriterInputs(baseInputs.copy(caretFollowKey = firstPageCaretKey.copy(pageMainOriginPx = 1f)), state, context(), callbacks)
        arbiter.onGestureTransform(vertical.constrainTransform(document, overscrolled, viewportSize, dpi)) // 첫 장 caret 은 화면 밖
        recorder.clear()

        // 패널이 열린 채 반영이 커서를 옮겼다 — 추종 키가 바뀌어도 쓰지 않는다
        arbiter.onWriterInputs(baseInputs.copy(caretFollowKey = firstPageCaretKey, formulaPanelOpen = true), state, context(), callbacks)
        assertThat(recorder.skipped(ViewportWriter.CARET_FOLLOW).map { it.reason })
            .containsExactly(ViewportSkipReason.FOLLOW_FORMULA_PANEL)
        assertThat(recorder.wrote(ViewportWriter.CARET_FOLLOW)).isEmpty()
        recorder.clear()

        // 닫힘 — 추종 키는 그대로지만 열림 표지가 바뀌어 추종이 돌고, 화면 밖 커서로 옮긴다
        arbiter.onWriterInputs(baseInputs.copy(caretFollowKey = firstPageCaretKey, formulaPanelOpen = false), state, context(), callbacks)
        val follow = recorder.wrote(ViewportWriter.CARET_FOLLOW).single()
        assertThat(follow.after).isNotEqualTo(follow.before)
    }

    @Test
    fun `대조 — 패널이 닫혀 있으면 같은 추종 키 변화가 바로 쓴다`() {
        val arbiter = EditorViewportArbiter(recorder)
        val state = documentState()
        arbiter.onWriterInputs(baseInputs.copy(caretFollowKey = firstPageCaretKey.copy(pageMainOriginPx = 1f)), state, context(), callbacks)
        arbiter.onGestureTransform(vertical.constrainTransform(document, overscrolled, viewportSize, dpi))
        recorder.clear()

        arbiter.onWriterInputs(baseInputs.copy(caretFollowKey = firstPageCaretKey), state, context(), callbacks)

        assertThat(recorder.wrote(ViewportWriter.CARET_FOLLOW)).hasSize(1)
    }

    @Test
    fun `화면 유지와 재-clamp 가 같은 처리에서 돌면 화면 유지가 마지막에 쓴다`() {
        val arbiter = EditorViewportArbiter(recorder)
        val state = documentState()
        arbiter.onWriterInputs(baseInputs, state, context(), callbacks)
        arbiter.onGestureTransform(overscrolled)
        recorder.clear()

        arbiter.onWriterInputs(baseInputs.copy(cumulativeContentHeightPx = 4501f, viewportHoldRequest = holdRequest()), state, context(), callbacks)

        assertThat(writers()).containsExactly(ViewportWriter.RECLAMP, ViewportWriter.VIEWPORT_HOLD).inOrder()
        val hold = recorder.wrote(ViewportWriter.VIEWPORT_HOLD).single()
        assertThat(hold.before).isEqualTo(recorder.wrote(ViewportWriter.RECLAMP).single().after)
        assertThat(arbiter.transformState).isEqualTo(hold.after)
        assertThat(callbackCalls).containsExactly("hold")
    }

    @Test
    fun `문서 전환은 다른 writer 보다 먼저 래치를 내린다`() {
        val arbiter = EditorViewportArbiter(recorder)
        arbiter.onWriterInputs(baseInputs, documentState(), context(), callbacks)
        arbiter.onGestureTransform(overscrolled)
        assertWithMessage("전제 — 제스처가 래치를 세웠다").that(arbiter.userHasTransformed).isTrue()
        recorder.clear()

        arbiter.onWriterInputs(baseInputs.copy(documentId = DocumentId.generate()), documentState(), context(), callbacks)

        assertThat(recorder.records.first()).isEqualTo(
            ViewportWriteRecord(ViewportWriter.DOCUMENT_RESET, ViewportWriteOutcome.LatchCleared)
        )
        assertThat(arbiter.userHasTransformed).isFalse()
    }

    @Test
    fun `방향 전환과 재-clamp 가 같은 처리에서 돌면 재-clamp 는 처리 진입 시점 축의 산출점을 쓴다`() {
        val oldAxis = CountingCalculator(vertical)
        val newAxis = CountingCalculator(horizontal)
        val calculatorFor: (PageFlowAxis) -> ViewportCalculator = { if (it == PageFlowAxis.VERTICAL) oldAxis else newAxis }
        val arbiter = EditorViewportArbiter(recorder)
        val state = documentState()
        arbiter.onWriterInputs(baseInputs, state, context(calculatorFor), callbacks)
        oldAxis.constrainCalls = 0
        recorder.clear()

        arbiter.onWriterInputs(
            baseInputs.copy(pageFlowAxis = PageFlowAxis.HORIZONTAL, cumulativeContentHeightPx = 4501f),
            state, context(calculatorFor), callbacks
        )

        assertWithMessage("전제 — 방향 전환이 문서별 적용 축을 바꿨다").that(state.appliedAxis).isEqualTo(PageFlowAxis.HORIZONTAL)
        assertThat(writers()).containsExactly(ViewportWriter.AXIS_SWITCH, ViewportWriter.RECLAMP).inOrder()
        assertWithMessage("재-clamp 가 옛 축 산출점의 clamp 를 불렀다").that(oldAxis.constrainCalls).isEqualTo(1)
        assertWithMessage("재-clamp 가 새 축 산출점의 clamp 를 부르지 않았다").that(newAxis.constrainCalls).isEqualTo(0)
    }

    private fun documentState() = ViewportDocumentState(PageFlowAxis.VERTICAL).apply {
        seedReclampBasis(ContentWidthBasis(document.id, dpi, PageFlowAxis.VERTICAL, 400f))
    }

    /** 첫 장 위쪽 사각형 도형의 되돌림 요청. */
    private fun revealRequest(): RevealRequest {
        val bounds = RectEMU(left = 100L * 5_715L, top = 50L * 5_715L, right = 200L * 5_715L, bottom = 150L * 5_715L)
        val shape = ShapeElement(
            id = ElementId.generate(),
            bounds = bounds,
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(vertices = listOf(PointEMU(bounds.left, bounds.top), PointEMU(bounds.right, bounds.bottom))),
            style = ShapeStyle.DEFAULT
        )
        return RevealRequest(sequence = 7L, target = RevealTarget(document.pages[0].id, RevealArea.Overlays(listOf(shape))))
    }

    private fun holdRequest(): ViewportHoldRequest = ViewportHoldRequest(
        sequence = 3L,
        anchor = ViewportHoldAnchor(
            page = ViewportAnchor(pageId = document.pages[1].id, pageIndex = 1, point = PointEMU(200L * 5_715L, 300L * 5_715L)),
            text = null
        )
    )

    /** clamp 호출 수를 세는 산출점 — 위임 대상 내부의 호출은 세지 않는다(중재기가 부른 횟수만). */
    private class CountingCalculator(private val delegate: ViewportCalculator) : ViewportCalculator by delegate {
        var constrainCalls = 0

        override fun constrainTransform(
            document: Document,
            transformState: TransformState,
            viewportSize: IntSize,
            dpi: Float
        ): TransformState {
            constrainCalls++
            return delegate.constrainTransform(document, transformState, viewportSize, dpi)
        }
    }
}
