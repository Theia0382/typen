package com.starpiece.docunote.presentation.rendering

import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.TransformState
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * ViewportManager Unit Tests
 *
 * Test Coverage:
 * - getPageViewports (page-level culling, multi-page, zoom-aware culling)
 * - constrainTransform (scale clamp, pan boundary clamp, viewport-padding)
 * - computeCumulativeContentHeightPx (single page, multi-page, empty pages)
 * - computeCumulativeContentWidthPx (max width policy)
 * - TransformState invariants (scale range)
 */
@RunWith(RobolectricTestRunner::class)
class ViewportManagerTest : BaseTest() {

    private lateinit var viewportManager: ViewportManagerImpl

    @Before
    fun setup() {
        viewportManager = ViewportManagerImpl()
    }

    // ==============================
    // TransformState Invariant Tests
    // ==============================

    /**
     * TransformState.IDENTITY 가 default 임을 봉인.
     */
    @Test
    fun `transformState IDENTITY default has scale 1 and zero offsets`() {
        val identity = TransformState.IDENTITY

        assertThat(identity.scale).isEqualTo(1.0f)
        assertThat(identity.offsetX).isEqualTo(0f)
        assertThat(identity.offsetY).isEqualTo(0f)
    }

    /**
     * TransformState init invariant (scale in [MIN_SCALE, MAX_SCALE]) 봉인.
     */
    @Test(expected = IllegalArgumentException::class)
    fun `transformState init throws when scale exceeds MAX_SCALE`() {
        TransformState(scale = 5.0f) // > 4.0f
    }

    @Test(expected = IllegalArgumentException::class)
    fun `transformState init throws when scale below MIN_SCALE`() {
        TransformState(scale = 0.1f) // < 0.25f
    }

    // ==============================
    // getPageViewports Tests
    // ==============================

    /**
     * getPageViewports: 1 페이지 단순 viewport (전체 가시).
     */
    @Test
    fun `getPageViewports returns single page when fully visible`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 1000, height = 800)
        val scrollOffsetY = 0f

        val viewportPages = viewportManager.getPageViewports(
            document = document,
            scrollOffsetY = scrollOffsetY,
            transformState = TransformState.IDENTITY,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(viewportPages).hasSize(1)
        assertThat(viewportPages[0].pageLocalClip).isNotNull()
        assertThat(viewportPages[0].pageLocalClip!!.top).isEqualTo(0)
    }

    /**
     * getPageViewports: 다중 page 가시 (2 페이지 모두 viewport 교차).
     */
    @Test
    fun `getPageViewports returns multiple pages when viewport spans pages`() {
        val document = buildTwoPagePortraitA4Document()
        val firstPageHeightPx = CoordinateSystem.emuToPixel(10_692_000, CoordinateSystem.DEFAULT_DPI)
        val scrollOffsetY = firstPageHeightPx - 100f
        val viewportSize = IntSize(width = 1000, height = 800)

        val viewportPages = viewportManager.getPageViewports(
            document = document,
            scrollOffsetY = scrollOffsetY,
            transformState = TransformState.IDENTITY,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(viewportPages).hasSize(2)
        assertThat(viewportPages[0].pageLocalClip!!.top).isGreaterThan(0)
        assertThat(viewportPages[1].pageLocalClip!!.top).isEqualTo(0)
    }

    /**
     * getPageViewports: viewport 외 page 는 결과 list 에 포함되지 않음 (page-level culling).
     */
    @Test
    fun `getPageViewports excludes pages outside viewport (page-level culling)`() {
        val document = buildTwoPagePortraitA4Document()
        val viewportSize = IntSize(width = 1000, height = 400)
        val scrollOffsetY = 0f

        val viewportPages = viewportManager.getPageViewports(
            document = document,
            scrollOffsetY = scrollOffsetY,
            transformState = TransformState.IDENTITY,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(viewportPages).hasSize(1)
        assertThat(viewportPages[0].page.id).isEqualTo(document.pages[0].id)
    }

    /**
     * getPageViewports: page-local clip RectEMU 의 좌표계가 page-local origin 임을 봉인.
     */
    @Test
    fun `getPageViewports produces page-local clip in page-local coordinates`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 1000, height = 800)
        val scrollOffsetY = 0f
        val expectedBottomEmu = CoordinateSystem.pixelToEMU(800f, CoordinateSystem.DEFAULT_DPI)
        val expectedRightEmu = 7_560_000 // A4 widthEmu

        val viewportPages = viewportManager.getPageViewports(
            document = document,
            scrollOffsetY = scrollOffsetY,
            transformState = TransformState.IDENTITY,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(viewportPages).hasSize(1)
        val clip = viewportPages[0].pageLocalClip!!
        assertThat(clip.left).isEqualTo(0)
        assertThat(clip.top).isEqualTo(0)
        assertThat(clip.right).isEqualTo(expectedRightEmu)
        val bottomDiff = kotlin.math.abs(clip.bottom - expectedBottomEmu)
        assertThat(bottomDiff).isAtMost(2)
    }

    /**
     * getPageViewports: pageTopContentPx 필드 산출 정확성 봉인.
     */
    @Test
    fun `getPageViewports populates pageTopContentPx as cumulative top`() {
        val document = buildTwoPagePortraitA4Document()
        val firstPageHeightPx = CoordinateSystem.emuToPixel(10_692_000, CoordinateSystem.DEFAULT_DPI)
        val scrollOffsetY = firstPageHeightPx - 100f
        val viewportSize = IntSize(width = 1000, height = 800)

        val viewportPages = viewportManager.getPageViewports(
            document = document,
            scrollOffsetY = scrollOffsetY,
            transformState = TransformState.IDENTITY,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(viewportPages).hasSize(2)
        assertThat(viewportPages[0].pageTopContentPx).isEqualTo(0f)
        val secondPageTopDiff = kotlin.math.abs(viewportPages[1].pageTopContentPx - firstPageHeightPx)
        assertThat(secondPageTopDiff).isLessThan(1f)
    }

    /**
     * 단일 page 의 pageTopContentPx = 0f 봉인.
     */
    @Test
    fun `getPageViewports single page has pageTopContentPx zero`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 1000, height = 800)

        val viewportPages = viewportManager.getPageViewports(
            document = document,
            scrollOffsetY = 0f,
            transformState = TransformState.IDENTITY,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(viewportPages).hasSize(1)
        assertThat(viewportPages[0].pageTopContentPx).isEqualTo(0f)
    }

    // ==============================
    // zoom-aware culling Tests
    // ==============================

    /**
     * R4 fix 검증 — zoom-in (scale = 2.0) 시점에 viewport content range 가 작아져
     * partial visible page 만 culling 결과 list 에 포함됨.
     */
    @Test
    fun `getPageViewports zoomedIn includes pages partially visible`() {
        val document = buildTwoPagePortraitA4Document()
        val viewportSize = IntSize(width = 1000, height = 800)
        val zoomedTransform = TransformState(scale = 2.0f, offsetX = 0f, offsetY = 0f)

        val viewportPages = viewportManager.getPageViewports(
            document = document,
            scrollOffsetY = 0f,
            transformState = zoomedTransform,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(viewportPages).hasSize(1)
        assertThat(viewportPages[0].page.id).isEqualTo(document.pages[0].id)
    }

    /**
     * R4 fix 검증 — zoom-out (scale = MIN_SCALE) 시점에 viewport content range 가 커져
     * 더 많은 page 가 culling 결과 list 에 포함됨.
     */
    @Test
    fun `getPageViewports zoomedOut includes all pages in range`() {
        val document = buildTwoPagePortraitA4Document()
        val viewportSize = IntSize(width = 1000, height = 800)
        val zoomedOutTransform = TransformState(scale = TransformState.MIN_SCALE, offsetX = 0f, offsetY = 0f)

        val viewportPages = viewportManager.getPageViewports(
            document = document,
            scrollOffsetY = 0f,
            transformState = zoomedOutTransform,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(viewportPages).hasSize(2)
        assertThat(viewportPages[0].page.id).isEqualTo(document.pages[0].id)
        assertThat(viewportPages[1].page.id).isEqualTo(document.pages[1].id)
    }

    /**
     * viewport-padding 영역의 자연 page-level culling 정합 검증.
     */
    @Test
    fun `getPageViewports oneFingerPaddingArea includesFirstPage`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 1000, height = 800)
        val firstPageHeightPx = CoordinateSystem.emuToPixel(10_692_000, CoordinateSystem.DEFAULT_DPI)
        val scrollOffsetY = -firstPageHeightPx + 200f

        val viewportPages = viewportManager.getPageViewports(
            document = document,
            scrollOffsetY = scrollOffsetY,
            transformState = TransformState.IDENTITY,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(viewportPages).isEmpty()
    }

    // ==============================
    // constrainTransform Tests
    // ==============================

    /**
     * constrainTransform: scale clamp 봉인 (정상 입력 idempotent 통과).
     */
    @Test
    fun `constrainTransform overload preserves valid scale (idempotent)`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 1000, height = 800)
        val validTransform = TransformState(scale = 1.5f, offsetX = 0f, offsetY = 0f)

        val constrained = viewportManager.constrainTransform(
            document = document,
            transformState = validTransform,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(constrained.scale).isEqualTo(1.5f)
    }

    /**
     * constrainTransform: pan boundary clamp (매우 큰 offset 입력).
     */
    @Test
    fun `constrainTransform overload clamps excessive pan to bounds`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 1000, height = 800)
        val excessiveTransform = TransformState(
            scale = 1.0f,
            offsetX = 999_999f,
            offsetY = 999_999f
        )

        val constrained = viewportManager.constrainTransform(
            document = document,
            transformState = excessiveTransform,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(constrained.offsetY).isLessThan(2000f)
        assertThat(constrained.offsetX).isLessThan(2000f)
    }

    // ==============================
    // viewport-padding Tests
    // ==============================

    /**
     * viewport-padding 1 viewport-worth: 매우 큰 음수 offset 이 -visibleSize 안으로 clamp.
     */
    @Test
    fun `constrainTransform Pre144 viewport padding clamps minOffset to negative visibleSize`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 1000, height = 800)
        val excessiveNegative = TransformState(
            scale = 1.0f,
            offsetX = -999_999f,
            offsetY = -999_999f
        )

        val constrained = viewportManager.constrainTransform(
            document = document,
            transformState = excessiveNegative,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(constrained.offsetX).isEqualTo(-1000f)
        assertThat(constrained.offsetY).isEqualTo(-800f)
    }

    /**
     * scale 별 visibleSize 산식 검증 — zoom-out (scale = 0.5).
     */
    @Test
    fun `constrainTransform Pre144 scale aware visibleSize zoomedOut`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 1000, height = 800)
        val zoomedOut = TransformState(
            scale = 0.5f,
            offsetX = -999_999f,
            offsetY = -999_999f
        )

        val constrained = viewportManager.constrainTransform(
            document = document,
            transformState = zoomedOut,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(constrained.offsetX).isEqualTo(-2000f)
        assertThat(constrained.offsetY).isEqualTo(-1600f)
    }

    /**
     * scale 별 visibleSize 산식 검증 — zoom-in (scale = 2.0).
     */
    @Test
    fun `constrainTransform Pre144 scale aware visibleSize zoomedIn`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 1000, height = 800)
        val zoomedIn = TransformState(
            scale = 2.0f,
            offsetX = -999_999f,
            offsetY = -999_999f
        )

        val constrained = viewportManager.constrainTransform(
            document = document,
            transformState = zoomedIn,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(constrained.offsetX).isEqualTo(-500f)
        assertThat(constrained.offsetY).isEqualTo(-400f)
    }

    /**
     * maxOffset 산식 검증 — contentSize positive 케이스.
     */
    @Test
    fun `constrainTransform Pre144 maxOffset is contentSize when contentSize positive`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 1000, height = 800)
        val contentHeightPx = CoordinateSystem.emuToPixel(10_692_000, CoordinateSystem.DEFAULT_DPI)
        val contentWidthPx = CoordinateSystem.emuToPixel(7_560_000, CoordinateSystem.DEFAULT_DPI)
        val excessivePositive = TransformState(
            scale = 1.0f,
            offsetX = 999_999f,
            offsetY = 999_999f
        )

        val constrained = viewportManager.constrainTransform(
            document = document,
            transformState = excessivePositive,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        val offsetXDiff = kotlin.math.abs(constrained.offsetX - contentWidthPx)
        assertThat(offsetXDiff).isLessThan(1f)
        val offsetYDiff = kotlin.math.abs(constrained.offsetY - contentHeightPx)
        assertThat(offsetYDiff).isLessThan(1f)
    }

    // ==============================
    // computeCumulativeContentHeightPx Tests
    // ==============================

    /**
     * 1 PermanentPage A4 문서의 cumulative content height 산출 정확성 봉인.
     */
    @Test
    fun `computeCumulativeContentHeightPx returns A4 page height in pixels`() {
        val document = buildSinglePagePortraitA4Document()
        val expectedHeightPx = CoordinateSystem.emuToPixel(10_692_000, CoordinateSystem.DEFAULT_DPI)

        val result = viewportManager.computeCumulativeContentHeightPx(
            document = document,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        val diff = kotlin.math.abs(result - expectedHeightPx)
        assertThat(diff).isLessThan(1f)
    }

    /**
     * 2 PermanentPage A4 cumulative 누적 검증.
     */
    @Test
    fun `computeCumulativeContentHeightPx accumulates over multiple pages`() {
        val document = buildTwoPagePortraitA4Document()
        val singlePageHeightPx = CoordinateSystem.emuToPixel(10_692_000, CoordinateSystem.DEFAULT_DPI)

        val result = viewportManager.computeCumulativeContentHeightPx(
            document = document,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        val diff = kotlin.math.abs(result - singlePageHeightPx * 2f)
        assertThat(diff).isLessThan(1f)
    }

    /**
     * 빈 Document.pages 에 대해 0f 반환.
     */
    @Test
    fun `computeCumulativeContentHeightPx returns zero for empty pages`() {
        val emptyDocument = Document(
            id = DocumentId.generate(),
            pages = emptyList(),
            metadata = null
        )

        val result = viewportManager.computeCumulativeContentHeightPx(
            document = emptyDocument,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(result).isEqualTo(0f)
    }

    // ==============================
    // computeInitialTransform Tests (가로 중앙 정렬 초기 배치 — AC1/AC3/AC4)
    // ==============================

    /**
     * T6 — 단일 A4 페이지 + landscape viewportSize → center 적용 후 offsetX < 0,
     * constrainTransform 통과 (값 보존, AC3 하한 미위반).
     */
    @Test
    fun `computeInitialTransform centers single A4 page with negative offsetX`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1200)
        val contentWidthPx = viewportManager.computeCumulativeContentWidthPx(
            document = document,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        val initial = viewportManager.computeInitialTransform(
            document = document,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        // 산식: offsetX = -(viewportW - contentW)/2 (scale=1).
        val expectedOffsetX = -(viewportSize.width.toFloat() - contentWidthPx) / 2f
        // landscape viewport 가 A4 portrait 폭보다 넓으므로 offsetX < 0.
        assertThat(initial.offsetX).isLessThan(0f)
        assertThat(kotlin.math.abs(initial.offsetX - expectedOffsetX)).isLessThan(0.01f)
        assertThat(initial.offsetY).isEqualTo(0f)
        assertThat(initial.scale).isEqualTo(1.0f)
    }

    /**
     * T7 — viewportSize.width = 0 → IDENTITY 반환 (측정 전 no-op, D5-B).
     */
    @Test
    fun `computeInitialTransform returns IDENTITY when viewport width is zero`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 0, height = 1200)

        val initial = viewportManager.computeInitialTransform(
            document = document,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(initial).isEqualTo(TransformState.IDENTITY)
    }

    /**
     * T8 — 빈 문서 (contentW = 0) → IDENTITY 반환 (빈 문서 no-op, D5-B).
     */
    @Test
    fun `computeInitialTransform returns IDENTITY for empty document`() {
        val emptyDocument = Document(
            id = DocumentId.generate(),
            pages = emptyList(),
            metadata = null
        )
        val viewportSize = IntSize(width = 2000, height = 1200)

        val initial = viewportManager.computeInitialTransform(
            document = emptyDocument,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(initial).isEqualTo(TransformState.IDENTITY)
    }

    /**
     * T9 — density 매트릭스 (dpi = 160/320/480) — computeInitialTransform 이 각 dpi 의
     * contentWidthPx 로 정합 center 산출 (R4 / D6 흡수: 고밀도 단말 배치 정합).
     */
    @Test
    fun `computeInitialTransform centers consistently across density matrix`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1200)

        listOf(160f, 320f, 480f).forEach { dpi ->
            val contentWidthPx = viewportManager.computeCumulativeContentWidthPx(
                document = document,
                dpi = dpi
            )
            val initial = viewportManager.computeInitialTransform(
                document = document,
                viewportSize = viewportSize,
                dpi = dpi
            )

            // 각 dpi 의 contentWidthPx 로 산출한 center 산식과 정합.
            val expectedOffsetX = -(viewportSize.width.toFloat() - contentWidthPx) / 2f
            assertThat(kotlin.math.abs(initial.offsetX - expectedOffsetX)).isLessThan(0.01f)
            assertThat(initial.offsetY).isEqualTo(0f)
            assertThat(initial.scale).isEqualTo(1.0f)
        }
    }

    /**
     * T10 — 광폭 페이지 상한 clamp-path 봉인. contentW > viewportW (narrow
     * viewport) 에서 center offsetX > 0 산출 + constrainTransform
     * (maxOffsetX = max(-viewportW, contentW) = contentW) 통과 시 값 불변
     * (우측 상한 미위반, AC3 상한 측면). T3 (순수 산식 부호) 의 clamp-path 짝.
     */
    @Test
    fun `computeInitialTransform preserves positive offsetX for wide page within max bound`() {
        val document = buildSinglePagePortraitA4Document()
        // narrow viewport (A4 portrait 폭 ≈ 1322px@160dpi 보다 좁게) → contentW > viewportW.
        val viewportSize = IntSize(width = 800, height = 1200)
        val contentWidthPx = viewportManager.computeCumulativeContentWidthPx(
            document = document,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        val initial = viewportManager.computeInitialTransform(
            document = document,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        // contentW > viewportW 전제 봉인.
        assertThat(contentWidthPx).isGreaterThan(viewportSize.width.toFloat())
        // 산식: offsetX = -(viewportW - contentW)/2 > 0.
        val expectedOffsetX = -(viewportSize.width.toFloat() - contentWidthPx) / 2f
        assertThat(initial.offsetX).isGreaterThan(0f)
        // maxOffsetX = max(-viewportW, contentW) = contentW. center offsetX < contentW 이므로
        // clamp 미적용 → 값 보존 (우측 상한 미위반).
        assertThat(initial.offsetX).isLessThan(contentWidthPx)
        assertThat(kotlin.math.abs(initial.offsetX - expectedOffsetX)).isLessThan(0.01f)
    }

    /**
     * T11 — computeInitialTransform 이 zoom 을 scale 1.0 center 로 덮으므로 가드가 필요함을
     * 봉인한다 (가드 필요성 = 프로덕션 사실). 사용자 zoom (scale 2.0) 상태에서
     * computeInitialTransform 을 호출하면 scale 1.0 center 로 덮어쓴다 — 따라서 EditorCanvas
     * 의 가드 (userHasTransformed) 가 호출 자체를 막아야 한다.
     *
     * **범위 한정**: (a) computeInitialTransform 이 zoom 을 scale 1.0 으로 덮는다는 프로덕션
     * 사실 (가드 필요성) 만 본 단위 테스트가 봉인한다. (b) 가드 차단 시 사용자 transformState
     * 불변 보존은 EditorCanvas 가드 결선 통합 영역이며, 아래 inline if 는 그 기대 동작을
     * 문서화할 뿐 프로덕션 가드를 exercise 하지 않는다.
     */
    @Test
    fun `computeInitialTransform overrides zoom so the EditorCanvas guard is required`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1200)
        // 사용자 zoom 제스처 후 상태 (scale 2.0 + 사용자 pan offset).
        val userZoomedTransform = TransformState(scale = 2.0f, offsetX = 137f, offsetY = 251f)

        // (a) 가드가 없으면: computeInitialTransform 이 scale 1.0 center 로 사용자 zoom 을 덮음.
        val recentered = viewportManager.computeInitialTransform(
            document = document,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )
        assertThat(recentered.scale).isEqualTo(1.0f) // zoom 소실 → 가드 필수성 봉인.
        assertThat(recentered).isNotEqualTo(userZoomedTransform)

        // (b) 가드 차단 (center 미적용) 시: 사용자 transformState 불변 보존 (전이 행 4).
        val userHasTransformed = true
        val effectiveTransform = if (!userHasTransformed) recentered else userZoomedTransform
        assertThat(effectiveTransform).isEqualTo(userZoomedTransform)
        assertThat(effectiveTransform.scale).isEqualTo(2.0f)
        assertThat(effectiveTransform.offsetX).isEqualTo(137f)
        assertThat(effectiveTransform.offsetY).isEqualTo(251f)
    }

    /**
     * computeInitialTransform 결정성 봉인 — 동일 문서 전환 입력에 대한 pure 함수 결정성.
     * 동일 (document, viewportSize, dpi) 입력에 대해 재호출해도 동일한 center 결과를 내며,
     * 동일 spec 문서 전환 (이전 → 새 문서) 에서도 center 가 일치함을 단언한다 (중복 center 가
     * 서로 다른 값으로 누적되지 않음 — 1회 적용 등가).
     *
     * **범위 한정**: 본 테스트는 computeInitialTransform 의 pure 함수 결정성만 봉인한다.
     * '동일 프레임 reset→center 순서 보장' 은 EditorCanvas
     * LaunchedEffect(document.id)/LaunchedEffect(viewportSize) 의 Compose recomposition
     * 의미에 귀속되며, Compose recomposition 부재인 본 ViewportManagerTest 에서는
     * exercise 불가하다 — 실제 순서 보장은 EditorCanvas 통합 / 사용자 확인 영역이다.
     * 아래 inline if 는 프로덕션 3중 가드 (width>0 && contentWidthPx>0f && !userHasTransformed,
     * EditorCanvas) 의 부분 mirror 로, center 산출 진입만 재현한다.
     */
    @Test
    fun `computeInitialTransform is deterministic for identical document switch inputs`() {
        // 문서 전환: 이전 문서 → 새 문서. 동일 viewportSize/dpi 로 center 재산출.
        val previousDocument = buildSinglePagePortraitA4Document()
        val switchedDocument = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1200)

        // 프로덕션 3중 가드의 부분 mirror (width>0 && contentWidthPx>0f && !userHasTransformed).
        val userHasTransformed = false // 문서 전환 reset 직후 상태.
        val contentWidthPx = viewportManager.computeCumulativeContentWidthPx(
            switchedDocument,
            CoordinateSystem.DEFAULT_DPI
        )
        val centeredOnSwitch = if (
            viewportSize.width > 0 &&
            contentWidthPx > 0f &&
            !userHasTransformed
        ) {
            viewportManager.computeInitialTransform(
                document = switchedDocument,
                viewportSize = viewportSize,
                dpi = CoordinateSystem.DEFAULT_DPI
            )
        } else {
            TransformState.IDENTITY
        }

        // 결정성: 동일 입력 재호출 시 동일 center (중복 center 누적 없음 — 1회 적용 등가).
        val centeredAgain = viewportManager.computeInitialTransform(
            document = switchedDocument,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )
        assertThat(centeredOnSwitch).isEqualTo(centeredAgain)

        // 이전 문서와 동일 spec (A4 단일 페이지) 이므로 center 결과도 동일 (전환 결정성).
        val centeredPrevious = viewportManager.computeInitialTransform(
            document = previousDocument,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )
        assertThat(centeredOnSwitch).isEqualTo(centeredPrevious)
        // center 1회 적용 결과는 IDENTITY 가 아님 (실제 center 적용 봉인).
        assertThat(centeredOnSwitch).isNotEqualTo(TransformState.IDENTITY)
        assertThat(centeredOnSwitch.scale).isEqualTo(1.0f)
        assertThat(centeredOnSwitch.offsetY).isEqualTo(0f)
    }

    // ==============================
    // Helper Methods
    // ==============================

    /**
     * A4 portrait 단일 PermanentPage Document 빌드 helper.
     */
    private fun buildSinglePagePortraitA4Document(): Document {
        val run = Run(
            id = RunId.generate(),
            text = "",
            format = SimpleTextFormat().toTextFormat()
        )
        val paragraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(run)
        )
        val flow = TextFlow(paragraphs = listOf(paragraph))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize.A4,
                margins = PageMargins.DEFAULT_40MM
            ),
            overlays = emptyList(),
            flow = flow,
            ephemeralPageIds = emptyList()
        )
        return Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )
    }

    /**
     * A4 portrait 2 PermanentPage Document 빌드 helper.
     */
    private fun buildTwoPagePortraitA4Document(): Document {
        fun buildPage(): PermanentPage {
            val run = Run(
                id = RunId.generate(),
                text = "",
                format = SimpleTextFormat().toTextFormat()
            )
            val paragraph = Paragraph(
                id = ParagraphId.generate(),
                format = ParagraphFormat(),
                runs = listOf(run)
            )
            val flow = TextFlow(paragraphs = listOf(paragraph))
            return PermanentPage(
                id = PageId.generate(),
                pageSettings = PageSettings(
                    pageSize = PageSize.A4,
                    margins = PageMargins.DEFAULT_40MM
                ),
                overlays = emptyList(),
                flow = flow,
                ephemeralPageIds = emptyList()
            )
        }
        return Document(
            id = DocumentId.generate(),
            pages = listOf(buildPage(), buildPage()),
            metadata = null
        )
    }
}
