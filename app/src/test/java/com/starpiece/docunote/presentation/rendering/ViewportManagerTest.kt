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
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * ViewportManager Unit Tests
 *
 * Test Coverage:
 * - getPageViewports (page-level culling, multi-page, zoom-aware culling)
 * - constrainTransform (scale clamp, 주축 화면 중앙 경계, 교차축 중앙 수렴 · 끝단 여유 pan boundary)
 * - computeCumulativeContentHeightPx (single page, multi-page, empty pages)
 * - computeCumulativeContentWidthPx (single-page 케이스 — 이종 폭 max 정책 가드는
 *   [ViewportManagerPageExtentTest] 소관)
 * - TransformState invariants (scale range)
 */
@RunWith(RobolectricTestRunner::class)
class ViewportManagerTest : BaseTest() {

    private lateinit var viewportManager: ViewportManagerImpl

    @Before
    fun setup() {
        viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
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
     * getPageViewports: 1 페이지 단순 viewport (전체 가시) — 멤버십과 `pageOriginContentPx`
     * 를 함께 봉인한다 (단일 page 는 누적 원점이 (0f, 0f)).
     */
    @Test
    fun `getPageViewports returns single page when fully visible`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 1000, height = 800)
        val scrollOffsetY = 0f

        val viewportPages = viewportManager.getPageViewports(
            document = document,
            transformState = TransformState.IDENTITY.copy(offsetY = scrollOffsetY),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(viewportPages).hasSize(1)
        assertThat(viewportPages[0].page.id).isEqualTo(document.pages[0].id)
        assertThat(viewportPages[0].pageOriginContentPx.y).isEqualTo(0f)
    }

    /**
     * getPageViewports: 다중 page 가시 (2 페이지 모두 viewport 교차) — 멤버십·순서와
     * `pageOriginContentPx` 누적 산출(2번째 page top == 첫 page 높이 리터럴 + 페이지 사이 간격)을 함께 봉인한다.
     * 기대값은 A4 세로 높이 리터럴(10,692,000 EMU → px) + 간격(54,000 EMU → 54,000 / 5,715 = 9.448819 px) 이며 누적
     * 산출점을 재유도하지 않는다.
     */
    @Test
    fun `getPageViewports returns multiple pages when viewport spans pages`() {
        val document = buildTwoPagePortraitA4Document()
        val firstPageHeightPx = CoordinateSystem.emuToPixel(10_692_000, CoordinateSystem.DEFAULT_DPI)
        val scrollOffsetY = firstPageHeightPx - 100f
        val viewportSize = IntSize(width = 1000, height = 800)

        val viewportPages = viewportManager.getPageViewports(
            document = document,
            transformState = TransformState.IDENTITY.copy(offsetY = scrollOffsetY),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(viewportPages).hasSize(2)
        assertThat(viewportPages[0].page.id).isEqualTo(document.pages[0].id)
        assertThat(viewportPages[1].page.id).isEqualTo(document.pages[1].id)
        assertThat(viewportPages[0].pageOriginContentPx.y).isEqualTo(0f)
        assertThat(viewportPages[1].pageOriginContentPx.y).isEqualTo(firstPageHeightPx + 9.448819f)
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
            transformState = TransformState.IDENTITY.copy(offsetY = scrollOffsetY),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(viewportPages).hasSize(1)
        assertThat(viewportPages[0].page.id).isEqualTo(document.pages[0].id)
    }

    /**
     * pageOriginContentPx(document, pageId, dpi) — 대상 page 좌상단의 content px. [A4 세로, A5 세로]
     * 에서 문서 최대 폭 page(A4) 원점은 정확히 `(0f, 0f)`, A5 원점은 x = (1322.8346 − 932.28345) / 2 =
     * 195.27557, y = A4 높이 1870.8661 + 페이지 사이 간격 9.448819(54,000 / 5,715) = 1880.3150 이다(160dpi 손 산출
     * 리터럴 — 누적 산출점을 재유도하지 않는다).
     * 전체 document 누적 기반이라 viewport 와 무관하게 해결된다.
     */
    @Test
    fun `pageOriginContentPx returns max width centered origin and cumulative top per page`() {
        val document = buildDocumentOfSizes(
            PageSize.A4, // A4 세로(문서 최대 폭)
            PageSize(widthEmu = 5_328_000L, heightEmu = 7_560_000L) // A5 세로
        )
        val dpi = CoordinateSystem.DEFAULT_DPI

        assertThat(viewportManager.pageOriginContentPx(document, document.pages[0].id, dpi))
            .isEqualTo(PointPx(0f, 0f))

        val second = viewportManager.pageOriginContentPx(document, document.pages[1].id, dpi)
        assertThat(second).isNotNull()
        assertThat(second!!.x).isWithin(1e-3f).of(195.27557f)
        assertThat(second.y).isWithin(1e-3f).of(1870.8661f + 9.448819f)
    }

    /**
     * pageOriginContentPx — document.pages 에 없는 pageId 는 null (점프·추종·owner 원점 소비자가 이
     * null 로 no-op / draw skip 한다).
     */
    @Test
    fun `pageOriginContentPx returns null for pageId absent from document`() {
        val document = buildTwoPagePortraitA4Document()
        assertThat(viewportManager.pageOriginContentPx(document, PageId.generate(), CoordinateSystem.DEFAULT_DPI))
            .isNull()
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
            transformState = TransformState.IDENTITY.copy(offsetY = scrollOffsetY),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(viewportPages).isEmpty()
    }

    // ==============================
    // center-pivot culling Tests
    // ==============================

    /**
     * T11-culling (culling pivot fix) — center-pivot 보정폭이 page 경계를 넘는 2-page
     * fit-entry 에서 page 멤버십을 봉인한다. OLD origin-0 culling(viewportTopContent =
     * scrollOffsetY) 은 page 2 단독을 산출하지만, center-pivot 정합 culling 은 top edge
     * content Y 를 scrollOffsetY − Py(1−s)/s 로 당겨 page 1 도 교차한다 — 멤버십 (1건 vs 2건)
     * 이 discriminator 다.
     *
     * # discriminator 여유 (scrollOffsetY = H + 300f)
     *
     * 보정폭 400px 에 대해 여유를 300px 로 좁혀, pivot 항의 **계수** 오류까지 잡는다:
     * `/scale` 누락 변이는 보정폭이 200px 로 줄어 top = H+100 > H → page 1 배제(RED),
     * 보정 전무(OLD) 는 top = H+300 → 배제(RED), 정상 모델만 top = H−100 < H → 2건(GREEN).
     * 여유가 100px 이면 `/scale` 누락 변이(top = H−100)가 GREEN 으로 생존한다.
     */
    @Test
    fun `getPageViewports centerPivotFitEntry includes page above scroll origin`() {
        val document = buildTwoPagePortraitA4Document()
        val viewportSize = IntSize(width = 1000, height = 800)          // Py = 400
        val firstPageHeightPx = CoordinateSystem.emuToPixel(10_692_000, CoordinateSystem.DEFAULT_DPI)
        val scale = 0.5f                                                 // pivotShift = 400·(1−0.5)/0.5 = 400px
        val scrollOffsetY = firstPageHeightPx + 300f                     // OLD top = H+300 > H → page 1 배제 조건

        // fixture 전제 확인 (oracle 아님): OLD·계수 오류 모델은 page 1 을 배제하고 정상 모델만 포함하는 구간.
        assertThat(scrollOffsetY).isGreaterThan(firstPageHeightPx)       // OLD: page 1 비교차
        assertThat(400f * (1f - scale) / scale).isGreaterThan(300f)      // NEW: top = H−100 < H → page 1 교차
        assertThat(400f * (1f - scale)).isLessThan(300f)                 // `/scale` 누락 변이: top = H+100 > H → 비교차

        val viewportPages = viewportManager.getPageViewports(
            document = document,
            transformState = TransformState(scale = scale, offsetX = 0f, offsetY = scrollOffsetY),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        // FIX 관측 (production 실측): 멤버십 2건 + 순서 + pageOriginContentPx (page 2 top = H + 간격 9.448819).
        assertThat(viewportPages).hasSize(2)
        assertThat(viewportPages[0].page.id).isEqualTo(document.pages[0].id)
        assertThat(viewportPages[1].page.id).isEqualTo(document.pages[1].id)
        assertThat(viewportPages[0].pageOriginContentPx.y).isEqualTo(0f)
        assertThat(viewportPages[1].pageOriginContentPx.y).isEqualTo(firstPageHeightPx + 9.448819f)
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
    // Pan boundary (forward 모델 역유도) Tests
    //
    // 상하 배열 — 주축 Y · 교차축 X. P = viewport 축 길이 / 2, s = scale.
    // - 주축 Y: offsetY ∈ [−P, C − P] (C = 문서 세로 누적 길이). 화면 중앙의 content 좌표가 문서
    //   안이며, 배율과 무관하고 밴드가 비지 않아 중앙 수렴 갈래가 없다.
    // - 교차축 X: m = CROSS_AXIS_EDGE_MARGIN_FACTOR · V (0.12 · V). s·W + 2m ≤ V 이면
    //   (W − V)/2 수렴, 아니면 offsetX ∈ [P(1−s)/s − m/s, W − (V − P(1−s))/s + m/s].
    // A4 @160dpi: W = 1322.8346, H = 1870.8661, 페이지 사이 간격 g = 54,000 / 5,715 = 9.448819 (2 page 2H + g = 3751.1811,
    // 3 page 3H + 2g = 5631.4961).
    // m 이 float 로 0.12 와 정확히 같지 않아 교차축 pan 경계 리터럴은 손계산 값과 1e-4 안쪽으로
    // 어긋날 수 있다 — 교차축 단언은 0.01 허용 오차로 잰다.
    // ==============================

    /**
     * scale = 1.0 — 큰 음수 offset 이 주축은 −Py 로(문서 위 끝이 화면 세로 중앙에 정지), 교차축은
     * 끝단 여유만큼 회색을 남기는 하한으로 clamp 된다.
     *
     * A4 portrait (1322.83 × 1870.87 px @160dpi) vs viewport 1000×800:
     * - X: m = 0.12·1000 = 120, s·W+2m = 1322.83+240 > 1000 → pan, min = 500·0/1 − 120/1 = −120.
     * - Y: Py = 400 → min = −400.
     */
    @Test
    fun `constrainTransform pan boundary clamps negative offset to main-axis start and cross-axis margin at scale 1`() {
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

        // X: min = P(1−s)/s − m/s = 0 − 120 = −120 (page 왼쪽 변 밖으로 화면 120 px 회색).
        assertThat(kotlin.math.abs(constrained.offsetX - (-120f))).isLessThan(0.01f)
        // Y: min = −Py = −400 (문서 위 끝이 화면 세로 중앙).
        assertThat(constrained.offsetY).isEqualTo(-400f)
    }

    /**
     * 저배율 (scale = 0.5) — X 는 문서가 여유까지 화면에 들어와 중앙 수렴, Y 는 주축 하한 −Py
     * 로 clamp (배율과 무관).
     *
     * viewport 1000×800: X: m = 120, s·W+2m = 661.42+240 = 901.42 ≤ 1000 → 중앙 수렴
     * (1322.8346 − 1000)/2 = 161.41733. Y: min = −Py = −400.
     */
    @Test
    fun `constrainTransform zoomed out converges X center and clamps Y to pan boundary`() {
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

        // X: s·W+2m ≤ V → 중앙 수렴 (contentW − viewportW)/2.
        assertThat(kotlin.math.abs(constrained.offsetX - 161.41733f)).isLessThan(0.01f)
        // Y: min = −Py = −400 (배율 0.5 와 무관).
        assertThat(constrained.offsetY).isEqualTo(-400f)
    }

    /**
     * 고배율 (scale = 2.0) — X 는 pan 경계의 pivot 항(P·(1−2)/2 = −P/2)에 여유 −m/s 가 더해진 하한,
     * Y 는 배율과 무관한 주축 하한 −Py.
     *
     * viewport 1000×800: X: m = 120, s·W+2m = 2645.67+240 > 1000 → pan,
     * min = 500·(1−2)/2 − 120/2 = −250 − 60 = −310. Y: min = −400.
     */
    @Test
    fun `constrainTransform zoomed in clamps X to pivot-aware margin min and Y to main-axis start`() {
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

        assertThat(kotlin.math.abs(constrained.offsetX - (-310f))).isLessThan(0.01f)
        assertThat(constrained.offsetY).isEqualTo(-400f)
    }

    /**
     * maxOffset 산식 검증 (scale = 1.0) — 큰 양수 offset 이 주축은 `C − Py`(문서 아래 끝이 화면
     * 세로 중앙), 교차축은 `W − V + m`(page 오른쪽 변 밖으로 화면 m px 회색)으로 clamp.
     *
     * maxOffsetX = 1322.8346 − 1000 + 120 = 442.8346, maxOffsetY = 1870.8661 − 400 = 1470.8661.
     */
    @Test
    fun `constrainTransform clamps positive offset to main-axis end and cross-axis margin at scale 1`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 1000, height = 800)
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

        // X: max = W − (V − P·0)/1 + m/1 = 1322.8346 − 1000 + 120 = 442.8346.
        assertThat(kotlin.math.abs(constrained.offsetX - 442.8346f)).isLessThan(0.01f)
        // Y: max = C − Py = 1870.8661 − 400 = 1470.8661.
        assertThat(kotlin.math.abs(constrained.offsetY - 1470.8661f)).isLessThan(0.01f)
    }

    /**
     * 문서가 viewport 안에 다 들어오는 축소 배율에서 교차축은 중앙 수렴하지만 주축은 수렴하지 않고
     * 주축 경계 `[−Py, C − Py]` 로 clamp 된다 — 짧은 문서도 주축으로 움직인다.
     *
     * viewport 2000×1000, scale = 0.5: X: m = 240, s·W+2m = 661.42+480 ≤ 2000 → 중앙 수렴
     * (1322.8346 − 2000)/2 = −338.58267. Y: 큰 양수 → max = C − Py = 1870.8661 − 500 = 1370.8661.
     */
    @Test
    fun `constrainTransform converges cross axis to center and clamps main axis to document end when content fits viewport`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)
        val offCenter = TransformState(
            scale = 0.5f,
            offsetX = -999_999f,
            offsetY = 999_999f
        )

        val constrained = viewportManager.constrainTransform(
            document = document,
            transformState = offCenter,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(constrained.offsetX - (-338.58267f))).isLessThan(0.01f)
        assertThat(kotlin.math.abs(constrained.offsetY - 1370.8661f)).isLessThan(0.01f)
    }

    /**
     * 단일 페이지 진입 fit-whole offsetY (세로 중앙 435.43307) 는 주축 밴드 안이라 그대로 보존되고,
     * 밴드 안의 다른 offsetY 도 중앙으로 끌려가지 않고 그대로 남는다(주축에는 중앙 수렴 갈래가 없다).
     *
     * viewport 2000×1000, scale = 0.5, 단일 A4 C = 1870.8661: 주축 밴드
     * [−Py, C − Py] = [−500, 1370.8661] — 435.43307 과 0 모두 안.
     */
    @Test
    fun `constrainTransform keeps single page entry vertical center and other in-band offsets unchanged`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)

        val constrainedFromEntry = viewportManager.constrainTransform(
            document = document,
            transformState = TransformState(scale = 0.5f, offsetX = -338.58267f, offsetY = 435.43307f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )
        val constrainedFromArbitrary = viewportManager.constrainTransform(
            document = document,
            transformState = TransformState(scale = 0.5f, offsetX = -338.58267f, offsetY = 0f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(constrainedFromEntry.offsetY - 435.43307f)).isLessThan(0.01f)
        assertThat(constrainedFromArbitrary.offsetY).isEqualTo(0f)
    }

    /**
     * 멀티페이지 저배율에서 Y 가 문서 전체 중앙으로 PIN 되지 않고 하위 페이지로 pan-down 가능함을
     * 봉인한다 — 큰 양수 offsetY 는 주축 상한 `C − Py`(문서 아래 끝이 화면 세로 중앙)로 clamp 된다.
     *
     * 2-page A4 (C = 2 × 1870.8661 + 간격 9.448819 = 3751.1811 px), viewport 2000×1000, scale = 0.5: max =
     * 3751.1811 − 500 = 3251.1811 — 문서 전체 중앙 (C − viewportH)/2 = 1375.5906 보다 훨씬 커 page 2 끝까지 도달한다.
     */
    @Test
    fun `constrainTransform allows pan-down to lower pages at low zoom multipage`() {
        val document = buildTwoPagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)
        val documentCenterY = 1375.5906f // (C − viewportH)/2 = (3751.1811 − 1000)/2 — PIN 되면 안 되는 값.

        val pannedDown = viewportManager.constrainTransform(
            document = document,
            transformState = TransformState(scale = 0.5f, offsetX = -338.58267f, offsetY = 999_999f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        // max = C − Py = 3751.1811 − 500 = 3251.1811.
        assertThat(kotlin.math.abs(pannedDown.offsetY - 3251.1811f)).isLessThan(0.01f)
        // 문서 전체 중앙 (1375.59) 으로 PIN 되지 않고 하위 페이지로 전진 (offsetY 훨씬 큼).
        assertThat(pannedDown.offsetY).isGreaterThan(documentCenterY)
    }

    /**
     * MIN_SCALE 저배율 멀티페이지 — 주축 밴드 `[−Py, C − Py]` 는 배율과 무관해 비지 않으므로
     * `coerceIn` 이 min > max 로 던질 구간이 없고, 큰 양수 offsetY 는 문서 아래 끝이 화면 세로 중앙에
     * 오는 상한으로 clamp 된다.
     *
     * 2-page A4 (C = 2 × 1870.8661 + 9.448819 = 3751.1811 px), viewport 2000×1000, scale = 0.25: max = 3751.1811 − 500 =
     * 3251.1811 (scale 0.5 와 같은 값 — 배율 무관).
     */
    @Test
    fun `constrainTransform clamps main axis to document end at min scale multipage`() {
        val document = buildTwoPagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)

        val constrained = viewportManager.constrainTransform(
            document = document,
            transformState = TransformState(
                scale = TransformState.MIN_SCALE,
                offsetX = -338.58267f,
                offsetY = 999_999f
            ),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(constrained.offsetY - 3251.1811f)).isLessThan(0.01f)
    }

    // ==============================
    // 3페이지 clamp 산식 — 2페이지 fixture 와 같은 주축 상한 `C − Py` 가 3페이지 누적 길이에서도
    // 성립하고, 배율(0.25 / 0.5 / 1.0 / 2.0)과 무관하게 같은 값임을 봉인한다.
    // ==============================

    /**
     * 3페이지 A4, scale=0.5 에서 주축 상한 손계산 리터럴 봉인.
     *
     * C(3×A4, dpi 160) = 3 × 1870.8661 + 2 × 9.448819 = 5631.4961 px. viewport 2000×1000, Py=500.
     * maxOffsetY = C − Py = 5631.4961 − 500 = 5131.4961.
     */
    @Test
    fun `constrainTransform maxOffsetY threepage scale half`() {
        val document = buildThreePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)
        val cumulativeHeightPx = viewportManager.computeCumulativeContentHeightPx(
            document,
            CoordinateSystem.DEFAULT_DPI
        )
        val expectedMaxOffsetY = 5131.4961f

        val constrained = viewportManager.constrainTransform(
            document = document,
            transformState = TransformState(scale = 0.5f, offsetX = -338.58267f, offsetY = 999_999f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(cumulativeHeightPx - 5631.4961f)).isLessThan(0.01f)
        assertThat(kotlin.math.abs(constrained.offsetY - expectedMaxOffsetY)).isLessThan(0.01f)
    }

    /**
     * 3페이지 A4, scale=1.0 에서 주축 상한 손계산 리터럴 봉인.
     *
     * maxOffsetY = C − Py = 5631.4961 − 500 = 5131.4961 (C = 3 × 1870.8661 + 2 × 9.448819, scale 0.5 와 같은 값 — 배율 무관).
     */
    @Test
    fun `constrainTransform maxOffsetY threepage scale one`() {
        val document = buildThreePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)
        val expectedMaxOffsetY = 5131.4961f

        val constrained = viewportManager.constrainTransform(
            document = document,
            transformState = TransformState(scale = 1.0f, offsetX = 0f, offsetY = 999_999f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(constrained.offsetY - expectedMaxOffsetY)).isLessThan(0.01f)
    }

    /**
     * 3페이지 A4, scale=2.0(확대) 에서 주축 상한 손계산 리터럴 봉인.
     *
     * Py=500. maxOffsetY = C − Py = 5631.4961 − 500 = 5131.4961 (C = 3 × 1870.8661 + 2 × 9.448819, 확대해도 같은 값 — 배율 무관).
     */
    @Test
    fun `constrainTransform maxOffsetY threepage scale two`() {
        val document = buildThreePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)
        val expectedMaxOffsetY = 5131.4961f

        val constrained = viewportManager.constrainTransform(
            document = document,
            transformState = TransformState(scale = 2.0f, offsetX = 0f, offsetY = 999_999f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(constrained.offsetY - expectedMaxOffsetY)).isLessThan(0.01f)
    }

    /**
     * 3페이지 A4, viewport 2000×2000(Py=1000), scale=0.25 — 문서 전체가 화면 세로보다 짧게 보이는
     * 축소 배율에서도 주축은 수렴하지 않고 상한 `C − Py` 로 clamp 된다.
     *
     * maxOffsetY = 5631.4961 − 1000 = 4631.4961 (C = 3 × 1870.8661 + 2 × 9.448819).
     */
    @Test
    fun `constrainTransform clamps main axis to document end at min scale threepage`() {
        val document = buildThreePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 2000)
        val expectedMaxOffsetY = 4631.4961f

        val constrained = viewportManager.constrainTransform(
            document = document,
            transformState = TransformState(scale = 0.25f, offsetX = 0f, offsetY = 999_999f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(constrained.offsetY - expectedMaxOffsetY)).isLessThan(0.01f)
    }

    // ==============================
    // 주축 경계의 화면 귀결 · 연속성 · 교차축 수렴 위임 등가.
    // ==============================

    /**
     * 극저배율 2페이지 A4 에서 큰 양수 offsetY 는 문서 아래 끝이 정확히 화면 세로 중앙에 오는 데서
     * 멈춘다 — 주축 경계의 화면 귀결(page 가장자리가 화면 중앙까지 온다)을 pivot 반영
     * `contentToScreen` 투영으로 실측한다.
     *
     * 2p A4 (C = 2 × 1870.8661 + 9.448819 = 3751.1811), viewport 2000×1000(Py=500), scale=0.25: offsetY = C − Py = 3251.1811.
     * content y = C 의 화면 y = (3751.1811 − 3251.1811)·0.25 + 500·0.75 = 125 + 375 = 500 (= Py),
     * content y = 0 의 화면 y = (0 − 3251.1811)·0.25 + 375 = −437.7953.
     */
    @Test
    fun `constrainTransform at min zoom stops when document end reaches screen center`() {
        val document = buildTwoPagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)
        val cumulativeHeightPx = viewportManager.computeCumulativeContentHeightPx(
            document,
            CoordinateSystem.DEFAULT_DPI
        )

        val constrained = viewportManager.constrainTransform(
            document = document,
            transformState = TransformState(scale = 0.25f, offsetX = 0f, offsetY = 999_999f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(constrained.offsetY - 3251.1811f)).isLessThan(0.01f)

        val pivotX = viewportSize.width.toFloat() / 2f
        val pivotY = viewportSize.height.toFloat() / 2f
        val (_, screenTop) = constrained.contentToScreen(0f, 0f, pivotX, pivotY)
        val (_, screenBottom) = constrained.contentToScreen(0f, cumulativeHeightPx, pivotX, pivotY)

        assertThat(kotlin.math.abs(screenTop - (-437.7953f))).isLessThan(0.01f)
        assertThat(kotlin.math.abs(screenBottom - 500f)).isLessThan(0.01f)
    }

    /**
     * 주축 경계는 배율·viewport 높이에 따라 갈래가 바뀌지 않는다 — `s·C = viewportH` 를 사이에 둔
     * 두 viewport 높이(937 / 938, scale 0.25, 2p A4 `s·C` = 0.25 × (2 × 1870.8661 + 9.448819) = 937.7953)에서도 상한
     * `C − Py` 하나로 이어지며, 두 상한의 차는 Py 차(0.5)뿐이다. (viewport 높이는 `s·C` 를 사이에 두도록 고른 값이다 —
     * 페이지 사이 간격이 C 를 늘려 `s·C` 가 937.80 이 되었다.)
     *
     * - viewportH 937: max = 3751.1811 − 468.5 = 3282.6811.
     * - viewportH 938: max = 3751.1811 − 469 = 3282.1811.
     * 두 결과 차 = 0.5 < 1.0 — 경계에서 불연속 없음.
     */
    @Test
    fun `constrainTransform main axis bound is continuous across viewport heights around scaled document length`() {
        val document = buildTwoPagePortraitA4Document()

        val shorterViewport = viewportManager.constrainTransform(
            document = document,
            transformState = TransformState(scale = 0.25f, offsetX = 0f, offsetY = 999_999f),
            viewportSize = IntSize(width = 2000, height = 937),
            dpi = CoordinateSystem.DEFAULT_DPI
        )
        val tallerViewport = viewportManager.constrainTransform(
            document = document,
            transformState = TransformState(scale = 0.25f, offsetX = 0f, offsetY = 999_999f),
            viewportSize = IntSize(width = 2000, height = 938),
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(shorterViewport.offsetY - 3282.6811f)).isLessThan(0.01f)
        assertThat(kotlin.math.abs(tallerViewport.offsetY - 3282.1811f)).isLessThan(0.01f)
        assertThat(kotlin.math.abs(shorterViewport.offsetY - tallerViewport.offsetY)).isLessThan(1.0f)
    }

    /**
     * 짧은 멀티페이지 문서(C < viewportH) 에서도 주축은 중앙 수렴하지 않는다 — 큰 양수 offsetY 는
     * 상한 `C − Py` 로 clamp 되어 문서 아래 끝이 화면 세로 중앙에 머문다.
     *
     * 2p A4 (C = 2 × 1870.8661 + 9.448819 = 3751.1811), viewport 2000×4000, scale=1.0: max = 3751.1811 − 2000 = 1751.1811.
     * scale=1 이라 pivot 항이 소거 — 문서 아래 끝의 화면 y = C − offsetY = 2000 (= Py).
     */
    @Test
    fun `constrainTransform short multipage document clamps main axis to document end instead of centering`() {
        val document = buildTwoPagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 4000)
        val cumulativeHeightPx = viewportManager.computeCumulativeContentHeightPx(
            document,
            CoordinateSystem.DEFAULT_DPI
        )

        val constrained = viewportManager.constrainTransform(
            document = document,
            transformState = TransformState(scale = 1f, offsetX = 0f, offsetY = 999_999f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(constrained.offsetY - 1751.1811f)).isLessThan(0.01f)
        assertThat(kotlin.math.abs((cumulativeHeightPx - constrained.offsetY) - 2000f)).isLessThan(0.01f)
    }

    /**
     * 교차축 중앙 수렴값과 [TransformState.segmentCenterOffset] 를 **양쪽 production 경로 직접
     * 대조**로 봉인한다 — 향후 어느 한쪽만 바뀌면 이 leg 이 갈라진다(함수 재호출로 기대를 만드는
     * replica 가 아니라, 서로 다른 두 production 진입점의 교차 검증).
     *
     * 2p A4·vp 2000×1000·s 0.25 — X: m = 240, s·W+2m = 330.7+480 ≤ 2000 → 수렴.
     * `constrainTransform` 결과 offsetX 는 `segmentCenterOffset(0f, W, 2000f)` 와 같고, 둘 다
     * (1322.8346 − 2000)/2 = −338.58267 이다(리터럴 교차).
     */
    @Test
    fun `constrainTransform cross axis convergence matches segmentCenterOffset delegation at min zoom`() {
        val document = buildTwoPagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)
        val crossExtentPx = viewportManager.computeCumulativeContentWidthPx(
            document,
            CoordinateSystem.DEFAULT_DPI
        )

        val constrained = viewportManager.constrainTransform(
            document = document,
            transformState = TransformState(scale = 0.25f, offsetX = 999_999f, offsetY = 0f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )
        val delegated = TransformState.segmentCenterOffset(
            segmentStartPx = 0f,
            segmentLengthPx = crossExtentPx,
            viewportLengthPx = viewportSize.width.toFloat()
        )

        assertThat(kotlin.math.abs(constrained.offsetX - delegated)).isLessThan(0.001f)
        assertThat(kotlin.math.abs(constrained.offsetX - (-338.58267f))).isLessThan(0.01f)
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
     * 2 PermanentPage A4 cumulative 누적 검증 — 두 page 높이 + 페이지 사이 간격 1 개(54,000 EMU = 9.448819 px).
     */
    @Test
    fun `computeCumulativeContentHeightPx accumulates over multiple pages`() {
        val document = buildTwoPagePortraitA4Document()
        val singlePageHeightPx = CoordinateSystem.emuToPixel(10_692_000, CoordinateSystem.DEFAULT_DPI)

        val result = viewportManager.computeCumulativeContentHeightPx(
            document = document,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        val diff = kotlin.math.abs(result - (singlePageHeightPx * 2f + 9.448819f))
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
    // computeFitBoxPx 높이 Tests (UDQ-1 — 단일 첫 페이지 ≠ cumulative, R3)
    // ==============================

    /**
     * 단일 (첫) 페이지 A4 height (px) 산출 — fit-whole scale + 세로 중앙 offset 의 대상 높이.
     * 단일 페이지 문서에서는 cumulative 와 동치이나, 의미적으로 1급 분리된 source 임을 봉인한다.
     */
    @Test
    fun `computeFitBoxPx height returns first A4 page height in pixels`() {
        val document = buildSinglePagePortraitA4Document()
        val expectedHeightPx = CoordinateSystem.emuToPixel(10_692_000, CoordinateSystem.DEFAULT_DPI)

        val result = viewportManager.computeFitBoxPx(
            document = document,
            dpi = CoordinateSystem.DEFAULT_DPI
        ).second

        assertThat(kotlin.math.abs(result - expectedHeightPx)).isLessThan(1f)
    }

    /**
     * ★UDQ-1/R3 — 멀티페이지에서 첫 페이지 높이는 cumulative(두 page 높이 + 간격 9.448819) 와 달리 단일 페이지 높이이며,
     * cumulative 와 명시적으로 분리된다 (긴 문서 fit 과축소 차단의 keystone).
     */
    @Test
    fun `computeFitBoxPx height is single page height not cumulative for multipage`() {
        val document = buildTwoPagePortraitA4Document()
        val singlePageHeightPx = CoordinateSystem.emuToPixel(10_692_000, CoordinateSystem.DEFAULT_DPI)

        val firstPage = viewportManager.computeFitBoxPx(
            document = document,
            dpi = CoordinateSystem.DEFAULT_DPI
        ).second
        val cumulative = viewportManager.computeCumulativeContentHeightPx(
            document = document,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(firstPage - singlePageHeightPx)).isLessThan(1f)
        // 단일 첫 페이지 ≠ cumulative (멀티페이지에서 명시적 분리) — cumulative = 2 × 첫 페이지 + 간격 9.448819.
        assertThat(kotlin.math.abs(cumulative - (firstPage * 2f + 9.448819f))).isLessThan(1f)
    }

    /**
     * 빈 Document.pages 에 대해 0f 반환 (firstOrNull null-safe 경로).
     */
    @Test
    fun `computeFitBoxPx height returns zero for empty pages`() {
        val emptyDocument = Document(
            id = DocumentId.generate(),
            pages = emptyList(),
            metadata = null
        )

        val result = viewportManager.computeFitBoxPx(
            document = emptyDocument,
            dpi = CoordinateSystem.DEFAULT_DPI
        ).second

        assertThat(result).isEqualTo(0f)
    }

    // ==============================
    // computeInitialTransform Tests (가로 중앙 정렬 초기 배치 — AC1/AC3/AC4)
    // ==============================

    /**
     * T6 — 단일 A4 페이지 + landscape viewportSize → fit-whole scale + 양축 중앙.
     *
     * 진입 시 첫 페이지 **전체** 가 viewport 정중앙 (가로 + 세로) 에 오도록 fit-whole scale
     * 과 양축 중앙 offset 을 산출한다. landscape viewport (A4 portrait 폭보다 넓음) 에서
     * X 는 `s·W + 2m = 780.6 + 480 ≤ 2000` 이라 중앙 수렴 갈래, Y 는 주축 밴드 `[−600, C − 600]`
     * 안이라 진입 중앙값이 그대로 남는다.
     * - scale = fit-whole (binding axis = 세로) < 1.0.
     * - offsetX = (contentW − viewportW)/2 < 0 (가로 중앙, 폭 넓은 viewport).
     * - offsetY = (firstPageHeightPx − viewportH)/2 > 0 (세로 중앙).
     */
    @Test
    fun `computeInitialTransform centers single A4 page with negative offsetX`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1200)
        val contentWidthPx = viewportManager.computeCumulativeContentWidthPx(
            document = document,
            dpi = CoordinateSystem.DEFAULT_DPI
        )
        val firstPageHeightPx = viewportManager.computeFitBoxPx(
            document = document,
            dpi = CoordinateSystem.DEFAULT_DPI
        ).second

        val initial = viewportManager.computeInitialTransform(
            document = document,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        // 가로 중앙 산식: offsetX = (contentW − viewportW)/2 (X 중앙 수렴 갈래).
        val expectedOffsetX = (contentWidthPx - viewportSize.width.toFloat()) / 2f
        // 세로 중앙 산식: offsetY = (firstPageHeightPx − viewportH)/2 (주축 밴드 안 — clamp 항등).
        val expectedOffsetY = (firstPageHeightPx - viewportSize.height.toFloat()) / 2f
        // fit-whole scale: 가로·세로 fit 중 binding axis. landscape A4 에서 세로 지배 < 1.0.
        val expectedScale = TransformState.computeFitScale(
            viewportWidthPx = viewportSize.width.toFloat(),
            viewportHeightPx = viewportSize.height.toFloat(),
            fitWidthPx = contentWidthPx,
            fitHeightPx = firstPageHeightPx
        )
        // landscape viewport 가 A4 portrait 폭보다 넓으므로 offsetX < 0.
        assertThat(initial.offsetX).isLessThan(0f)
        assertThat(kotlin.math.abs(initial.offsetX - expectedOffsetX)).isLessThan(0.01f)
        // 세로 중앙 → offsetY 양수.
        assertThat(initial.offsetY).isGreaterThan(0f)
        assertThat(kotlin.math.abs(initial.offsetY - expectedOffsetY)).isLessThan(0.01f)
        // fit-whole → scale < 1.0.
        assertThat(initial.scale).isLessThan(1.0f)
        assertThat(kotlin.math.abs(initial.scale - expectedScale)).isLessThan(0.0001f)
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
     * contentWidthPx/firstPageHeightPx 로 정합 fit-whole + 양축 중앙 산출 (고밀도 단말 배치
     * 정합). 고밀도일수록 페이지 px 가 커져 fit-whole scale 이 작아진다 (binding axis = 세로).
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
            val firstPageHeightPx = viewportManager.computeFitBoxPx(
                document = document,
                dpi = dpi
            ).second
            val initial = viewportManager.computeInitialTransform(
                document = document,
                viewportSize = viewportSize,
                dpi = dpi
            )

            // 각 dpi 의 content 크기로 산출한 양축 중앙 + fit-whole scale 산식과 정합.
            val expectedOffsetX = (contentWidthPx - viewportSize.width.toFloat()) / 2f
            val expectedOffsetY = (firstPageHeightPx - viewportSize.height.toFloat()) / 2f
            val expectedScale = TransformState.computeFitScale(
                viewportWidthPx = viewportSize.width.toFloat(),
                viewportHeightPx = viewportSize.height.toFloat(),
                fitWidthPx = contentWidthPx,
                fitHeightPx = firstPageHeightPx
            )
            assertThat(kotlin.math.abs(initial.offsetX - expectedOffsetX)).isLessThan(0.01f)
            assertThat(kotlin.math.abs(initial.offsetY - expectedOffsetY)).isLessThan(0.01f)
            assertThat(kotlin.math.abs(initial.scale - expectedScale)).isLessThan(0.0001f)
        }
    }

    /**
     * T10 — 광폭 페이지 (contentW > viewportW, narrow viewport) 양축 중앙 봉인.
     *
     * narrow viewport (A4 portrait 폭보다 좁음) 에서도 진입 중앙값 offsetX 는
     * `(contentW − viewportW)/2 > 0` 양수다 (가로 중앙). 폭이 맞춤을 정해 `s·W = 0.92·800 = 736`,
     * 여유 m = 96 이라 `736 + 192 > 800` → X 는 pan 갈래이고, 진입 중앙값 261.42 는 밴드
     * `[146.39, 376.45]` 의 중점이라 clamp 항등이다. 세로는 주축 밴드 안이라 첫 페이지 중앙값이
     * 그대로 남는다. fit-whole scale 은 양축 fit 중 binding axis (= min(widthFit, heightFit))
     * 이며, 이 narrow viewport (800×1200) 에서는 widthFit (0.556) < heightFit (0.590) 이라
     * binding axis = 가로 < 1.0.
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
        val firstPageHeightPx = viewportManager.computeFitBoxPx(
            document = document,
            dpi = CoordinateSystem.DEFAULT_DPI
        ).second

        val initial = viewportManager.computeInitialTransform(
            document = document,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        // contentW > viewportW 전제 봉인.
        assertThat(contentWidthPx).isGreaterThan(viewportSize.width.toFloat())
        // 가로 중앙 산식: offsetX = (contentW − viewportW)/2 > 0 (X pan 밴드의 중점 — clamp 항등).
        val expectedOffsetX = (contentWidthPx - viewportSize.width.toFloat()) / 2f
        assertThat(initial.offsetX).isGreaterThan(0f)
        assertThat(kotlin.math.abs(initial.offsetX - expectedOffsetX)).isLessThan(0.01f)
        // 세로 중앙 산식: offsetY = (firstPageHeightPx − viewportH)/2 > 0.
        val expectedOffsetY = (firstPageHeightPx - viewportSize.height.toFloat()) / 2f
        assertThat(initial.offsetY).isGreaterThan(0f)
        assertThat(kotlin.math.abs(initial.offsetY - expectedOffsetY)).isLessThan(0.01f)
        // fit-whole scale < 1.0 (binding axis = 가로: narrow viewport 라 widthFit < heightFit).
        val expectedScale = TransformState.computeFitScale(
            viewportWidthPx = viewportSize.width.toFloat(),
            viewportHeightPx = viewportSize.height.toFloat(),
            fitWidthPx = contentWidthPx,
            fitHeightPx = firstPageHeightPx
        )
        assertThat(initial.scale).isLessThan(1.0f)
        assertThat(kotlin.math.abs(initial.scale - expectedScale)).isLessThan(0.0001f)
    }

    /**
     * T11-initialTransform — computeInitialTransform 이 zoom 을 fit-whole center 로 덮으므로 가드가 필요함을
     * 봉인한다 (가드 필요성 = 프로덕션 사실). 사용자 zoom (scale 2.0) 상태에서
     * computeInitialTransform 을 호출하면 fit-whole scale + 양축 중앙으로 덮어쓴다 — 따라서
     * EditorCanvas 의 가드 (userHasTransformed) 가 호출 자체를 막아야 한다.
     *
     * **범위 한정**: (a) computeInitialTransform 이 zoom 을 fit-whole retarget 으로 덮는다는
     * 프로덕션 사실 (가드 필요성) 만 본 단위 테스트가 봉인한다. (b) 가드 차단 시 사용자
     * transformState 불변 보존은 EditorCanvas 가드 결선 통합 영역이며, 아래 inline if 는 그
     * 기대 동작을 문서화할 뿐 프로덕션 가드를 exercise 하지 않는다.
     */
    @Test
    fun `computeInitialTransform overrides zoom so the EditorCanvas guard is required`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1200)
        // 사용자 zoom 제스처 후 상태 (scale 2.0 + 사용자 pan offset).
        val userZoomedTransform = TransformState(scale = 2.0f, offsetX = 137f, offsetY = 251f)

        // (a) 가드가 없으면: computeInitialTransform 이 fit-whole center 로 사용자 zoom 을 덮음.
        val recentered = viewportManager.computeInitialTransform(
            document = document,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )
        // fit-whole retarget → 사용자 zoom (2.0) 이 덮인다 (가드 필수성 봉인). landscape A4 에서
        // fit-whole 은 세로 지배라 < 1.0 이며 사용자 scale 2.0 과도 다르다.
        assertThat(recentered.scale).isLessThan(1.0f)
        assertThat(recentered.scale).isNotEqualTo(2.0f)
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
     * '동일 프레임 reset→center 순서 보장' 은 편집 캔버스의 뷰포트 중재기(문서 전환 writer)와
     * 초기 배치 수집(`LaunchedEffect(Unit)` + `snapshotFlow`)의 Compose recomposition
     * 의미에 귀속되며, Compose recomposition 부재인 본 ViewportManagerTest 에서는
     * exercise 불가하다 — 실제 순서 보장은 EditorCanvas 통합 / 사용자 확인 영역이다.
     * 아래 inline if 는 프로덕션 3중 가드 (width>0 && contentWidthPx>0f && !userHasTransformed,
     * 뷰포트 중재기의 초기 배치 writer) 의 부분 mirror 로, center 산출 진입만 재현한다.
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
        // center 1회 적용 결과는 IDENTITY 가 아님 (실제 fit-whole center 적용 봉인).
        assertThat(centeredOnSwitch).isNotEqualTo(TransformState.IDENTITY)
        // fit-whole retarget → scale < 1.0, 세로 중앙 → offsetY > 0 (양축 중앙 진입).
        assertThat(centeredOnSwitch.scale).isLessThan(1.0f)
        assertThat(centeredOnSwitch.offsetY).isGreaterThan(0f)
    }

    // ==============================
    // computePageJumpTransform 계약 — 대상 page 를 주축(세로) 중앙에 두고 교차축 offset · 배율을
    // 보존한 뒤 clamp 한다. 주축 clamp 밴드 [−Py, C − Py] 는 화면 중앙이 문서 안이기만 하면 되므로
    // 첫 · 끝 page 도 정확히 가운데에 놓인다.
    //
    // ① scale 무관 (middle page) ② 첫 · 끝 · 축소 배율 중간 page 도 page 중앙 ③ 미발견 PageId
    // no-op ④ viewportSize 퇴화 no-op ⑤ 확대 상태에서도 순수 세로 중앙(분기 0). 리터럴은 3페이지
    // A4 fixture(cumulative 3 × 1870.866 + 페이지 사이 간격 2 × 9.448819 = 5631.496px @ dpi160)를 재사용한다.
    // ==============================

    /**
     * ① scale 무관 — 중간 page(idx1) 점프 offsetY 가 scale 0.5/2.0 양쪽에서 동일 리터럴로 수렴.
     *
     * pageTop(idx1)=1870.866 + 9.448819 = 1880.315, pageHeightPx=1870.866, viewportH=1000 → raw = 1880.315 +
     * (1870.866−1000)/2 = 2315.748. 주축 clamp 밴드는 배율과 무관하게 [−500, 5631.496 − 500 =
     * 5131.496] 이라 양쪽 다 raw 가 그대로 통과한다.
     */
    @Test
    fun `computePageJumpTransform yields scale invariant vertical center for middle page`() {
        val document = buildThreePagePortraitA4Document()
        val targetPageId = document.pages[1].id
        val viewportSize = IntSize(width = 2000, height = 1000)
        val expectedOffsetY = 2315.748f

        val resultHalfScale = viewportManager.computePageJumpTransform(
            document = document,
            targetPageId = targetPageId,
            currentTransform = TransformState(scale = 0.5f, offsetX = 0f, offsetY = 0f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )
        val resultDoubleScale = viewportManager.computePageJumpTransform(
            document = document,
            targetPageId = targetPageId,
            currentTransform = TransformState(scale = 2.0f, offsetX = 0f, offsetY = 0f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(resultHalfScale.offsetY - expectedOffsetY)).isLessThan(0.01f)
        assertThat(kotlin.math.abs(resultDoubleScale.offsetY - expectedOffsetY)).isLessThan(0.01f)
        assertThat(resultHalfScale.scale).isEqualTo(0.5f)
        assertThat(resultDoubleScale.scale).isEqualTo(2.0f)
    }

    /**
     * ②-a 첫 page 점프 == computeInitialTransform offsetY. 두 production 경로
     * (computeInitialTransform / computePageJumpTransform)를 직접 대조하는 독립 오라클 —
     * replica 재유도 없음.
     *
     * **판별력 확보** — currentTransform 의 offsetY 를 결과와 명백히 다른 값(초기 배치 + 3000)
     * 으로 주어 `return currentTransform` no-op 구현이 통과하지 못하게 한다. 입력을 그대로
     * 기대값으로 삼으면(초기 배치를 그대로 투입) 점프가 아무 일도 하지 않아도 GREEN 이 된다.
     */
    @Test
    fun `computePageJumpTransform to first page converges to computeInitialTransform center`() {
        val document = buildThreePagePortraitA4Document()
        val firstPageId = document.pages[0].id
        val viewportSize = IntSize(width = 2000, height = 1200)

        val initial = viewportManager.computeInitialTransform(
            document = document,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )
        // 결과와 명백히 다른 출발점 — no-op 구현 차단(위 KDoc "판별력 확보").
        val displacedStart = initial.copy(offsetY = initial.offsetY + 3000f)
        val jumped = viewportManager.computePageJumpTransform(
            document = document,
            targetPageId = firstPageId,
            currentTransform = displacedStart,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(jumped.offsetY - initial.offsetY)).isLessThan(0.01f)
        // 출발점과 실제로 달라졌는지 — 위 단언이 우연히 성립하는 경우를 배제한다.
        assertThat(kotlin.math.abs(jumped.offsetY - displacedStart.offsetY)).isGreaterThan(1f)
    }

    /**
     * ②-d 교차축 offsetX 보존 — 크기가 다른 page 로 점프해도 화면 가로 위치는 바뀌지 않는다.
     *
     * 다른 점프 케이스는 전부 `currentTransform.offsetX = 0f` 라, 구현이 offsetX 를 파괴해도
     * (예: 0f 로 재구성) 전건 GREEN 이다. 이 케이스는 clamp 의 X 축이 **중앙 수렴 분기를 타지
     * 않는** regime 을 고른다 — viewport 2000×1000, scale 2.0 → m = 240, s·W+2m = 2645.67+480 >
     * 2000 이므로 pan 분기로 간다. 손계산: pivotX=1000, min = 1000×(1−2)/2 − 240/2 = −620,
     * max = 1322.83 − (2000 − 1000×(1−2))/2 + 240/2 = −57.17 → 출발 offsetX(−300)는 범위 안이라
     * 그대로 보존돼야 한다.
     */
    @Test
    fun `computePageJumpTransform preserves offsetX in horizontal pan regime`() {
        val document = buildThreePagePortraitA4Document()
        val targetPageId = document.pages[1].id
        val viewportSize = IntSize(width = 2000, height = 1000)
        val startOffsetX = -300f

        val jumped = viewportManager.computePageJumpTransform(
            document = document,
            targetPageId = targetPageId,
            currentTransform = TransformState(scale = 2.0f, offsetX = startOffsetX, offsetY = 0f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(jumped.offsetX - startOffsetX)).isLessThan(0.01f)
        assertThat(jumped.scale).isEqualTo(2.0f)
        // 전제 — 이 fixture 가 실제로 세로 점프를 수행했다(offsetX 보존만 재는 vacuous 케이스 차단).
        //   1870.866 + 9.448819 + (1870.866 − 1000)/2 = 2315.748.
        assertThat(kotlin.math.abs(jumped.offsetY - 2315.748f)).isLessThan(0.01f)
    }

    /**
     * 이종 폭 문서([A4 세로, A4 가로, A5 세로])에서 `computePageJumpTransform` 은 offsetX 를 그대로
     * 보존하고, `computeBringIntoViewTransform` 은 **대상 page 의 원점 X** 를 써서 가로로도 최소
     * 이동한다(두 축 모두 여백 밴드 안으로 — 상하 배열에서도 가로로 움직인다).
     *
     * 최대 폭 W = A4 가로 폭 1870.8661 이라 page 원점 X 는 중심축 정렬로 page 마다 다르다 —
     * page0(A4 세로 1322.8346) 원점 X = (1870.8661 − 1322.8346)/2 = 274.01575.
     * scale=2·viewport 2000×1000 → X: m = 240, s·W+2m = 3741.7+480 > 2000 → pan,
     * min = 1000·(−1)/2 − 120 = −620, max = 1870.8661 − 1500 + 120 = 490.8661.
     * - 점프(A5 page): 출발 offsetX 10 은 범위 안이라 그대로 10.
     * - 추종(page0 밴드, 사각형 page-local x = 0 → content x 274.01575): 가시 X 시작 =
     *   (0 − 1000·(1−2))/2 + 10 = 510, p = 0.04·1000 = 40 → inset 시작 550 → 왼쪽 이탈 →
     *   10 + (274.01575 − 550) = −265.98425 (clamp 범위 안).
     */
    @Test
    fun `page jump preserves offsetX across heterogeneous width pages while bringIntoView moves it by the target page origin`() {
        val document = buildHeterogeneousWidthThreePageDocument()
        val viewportSize = IntSize(width = 2000, height = 1000)
        val startOffsetX = 10f

        val jumped = viewportManager.computePageJumpTransform(
            document = document,
            targetPageId = document.pages[2].id, // A5 세로(가장 좁은 page)
            currentTransform = TransformState(scale = 2f, offsetX = startOffsetX, offsetY = 0f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )
        assertThat(kotlin.math.abs(jumped.offsetX - startOffsetX)).isLessThan(0.01f)

        val broughtIntoView = viewportManager.computeBringIntoViewTransform(
            document = document,
            pageId = document.pages[0].id, // A4 세로(page1 과 원점 X 가 다른 page)
            rectPageLocal = bandPx(0f, 20f),
            currentTransform = TransformState(scale = 2f, offsetX = startOffsetX, offsetY = 0f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )
        assertThat(kotlin.math.abs(broughtIntoView.offsetX - (-265.98425f))).isLessThan(0.01f)
    }

    /**
     * ②-b 마지막 page 점프 → page 세로 중앙 (손계산 리터럴).
     *
     * pageTop(idx2)=2 × (1870.866 + 9.448819) = 3760.630, pageHeightPx=1870.866, viewportH=3000 → raw = 3760.630 +
     * (1870.866−3000)/2 = 3196.063. 주축 clamp 밴드 [−1500, 5631.496 − 1500 = 4131.496] 안이라
     * clamp 가 개입하지 않는다 — 마지막 page 도 정확히 가운데.
     */
    @Test
    fun `computePageJumpTransform to last page centers it without clamp`() {
        val document = buildThreePagePortraitA4Document()
        val lastPageId = document.pages[2].id
        val viewportSize = IntSize(width = 2000, height = 3000)
        val expectedOffsetY = 3196.063f

        val jumped = viewportManager.computePageJumpTransform(
            document = document,
            targetPageId = lastPageId,
            currentTransform = TransformState(scale = 1.0f, offsetX = 0f, offsetY = 0f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(jumped.offsetY - expectedOffsetY)).isLessThan(0.01f)
        assertThat(jumped.scale).isEqualTo(1.0f)
    }

    /**
     * ②-c 저배율 중간 page 점프도 page 세로 중앙이다 — 축소 배율에서도 주축 clamp 밴드
     * [−1000, 5631.496 − 1000 = 4631.496] 가 비지 않아 수렴 갈래로 빠지지 않는다.
     * pageTop(idx1)=1870.866 + 9.448819 = 1880.315, viewportH=2000 → 1880.315 + (1870.866 − 2000)/2 = 1815.748.
     */
    @Test
    fun `computePageJumpTransform at min zoom centers the middle page`() {
        val document = buildThreePagePortraitA4Document()
        val middlePageId = document.pages[1].id
        val viewportSize = IntSize(width = 2000, height = 2000)
        val expectedOffsetY = 1815.748f

        val jumped = viewportManager.computePageJumpTransform(
            document = document,
            targetPageId = middlePageId,
            currentTransform = TransformState(scale = 0.25f, offsetX = 0f, offsetY = 0f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(jumped.offsetY - expectedOffsetY)).isLessThan(0.01f)
    }

    /**
     * ③ 미발견 PageId → currentTransform 그대로 반환 (no-op).
     */
    @Test
    fun `computePageJumpTransform returns currentTransform unchanged for unknown pageId`() {
        val document = buildThreePagePortraitA4Document()
        val unknownPageId = PageId.generate()
        val currentTransform = TransformState(scale = 1.5f, offsetX = 20f, offsetY = 30f)

        val result = viewportManager.computePageJumpTransform(
            document = document,
            targetPageId = unknownPageId,
            currentTransform = currentTransform,
            viewportSize = IntSize(width = 2000, height = 1200),
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(result).isEqualTo(currentTransform)
    }

    /**
     * ④ viewportSize 퇴화(width 또는 height <= 0) → currentTransform 그대로 반환 (no-op,
     * [constrainTransform] no-op 계약과 대칭).
     */
    @Test
    fun `computePageJumpTransform returns currentTransform unchanged for degenerate viewport size`() {
        val document = buildThreePagePortraitA4Document()
        val targetPageId = document.pages[0].id
        val currentTransform = TransformState(scale = 1.2f, offsetX = 5f, offsetY = 6f)

        val resultZeroWidth = viewportManager.computePageJumpTransform(
            document = document,
            targetPageId = targetPageId,
            currentTransform = currentTransform,
            viewportSize = IntSize(width = 0, height = 1200),
            dpi = CoordinateSystem.DEFAULT_DPI
        )
        val resultZeroHeight = viewportManager.computePageJumpTransform(
            document = document,
            targetPageId = targetPageId,
            currentTransform = currentTransform,
            viewportSize = IntSize(width = 2000, height = 0),
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(resultZeroWidth).isEqualTo(currentTransform)
        assertThat(resultZeroHeight).isEqualTo(currentTransform)
    }

    /**
     * ⑤ 대상 page 가 viewport 세로 가시 범위보다 커도(확대 상태 유사 — pageHeightPx
     * 1870.866 >> viewportH 200) 항상 순수 세로 중앙(top 정렬 하이브리드 분기 없음). 손계산
     * 리터럴: pageTop(1870.866 + 9.448819 = 1880.315) + (1870.866−200)/2 = 2715.748.
     */
    @Test
    fun `computePageJumpTransform stays purely vertical centered when target page exceeds viewport height`() {
        val document = buildThreePagePortraitA4Document()
        val targetPageId = document.pages[1].id
        val viewportSize = IntSize(width = 2000, height = 200)
        val expectedOffsetY = 2715.748f

        val jumped = viewportManager.computePageJumpTransform(
            document = document,
            targetPageId = targetPageId,
            currentTransform = TransformState(scale = 1.0f, offsetX = 0f, offsetY = 0f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(jumped.offsetY - expectedOffsetY)).isLessThan(0.01f)
    }

    /**
     * 교차검증 — clamp 의 교차축 중앙 수렴 갈래가 [TransformState.segmentCenterOffset] 로
     * 위임하므로, 두 production 경로 — 이 위임 함수를 문서 최대 폭 인자로 직접 호출한 값과
     * [constrainTransform] 의 교차축 수렴 산출값 — 을 대조한다. 독립 손계산 리터럴로 replica
     * 오라클을 배제한다: 단일 A4 dpi160 폭 1322.8346px, viewport 폭 2000(m = 240,
     * 1322.83 + 480 ≤ 2000 → 수렴) → (1322.8346 − 2000)/2 = **−338.58267**.
     */
    @Test
    fun `segmentCenterOffset at start zero matches constrainTransform cross axis convergence`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 2500)
        val crossExtentPx = viewportManager.computeCumulativeContentWidthPx(
            document = document,
            dpi = CoordinateSystem.DEFAULT_DPI
        )
        val expected = TransformState.segmentCenterOffset(
            segmentStartPx = 0f,
            segmentLengthPx = crossExtentPx,
            viewportLengthPx = viewportSize.width.toFloat()
        )

        val constrained = viewportManager.constrainTransform(
            document = document,
            transformState = TransformState(scale = 1.0f, offsetX = 999_999f, offsetY = 0f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(constrained.offsetX - expected)).isLessThan(0.01f)
        // 독립 손계산 리터럴 — expected 가 segmentCenterOffset 오구현과 함께 이동해도
        // 이 단언은 계속 실측한다.
        assertThat(kotlin.math.abs(constrained.offsetX - (-338.58267f))).isLessThan(0.01f)
    }

    // ==============================
    // computeBringIntoViewTransform 계약 — 사각형을 두 축 모두 여백 밴드(각 축 양 끝을
    // p = 0.04 × 그 축 viewport / scale 만큼 들여놓은 가시 구간) 안으로 축별 최소 이동한 뒤 clamp.
    //
    // 3페이지 fixture(page 1870.866px @dpi160, 페이지 사이 간격 54,000 / 5,715 = 9.448819px, page top 0 / 1880.315 /
    // 3760.630, cumulative 3 × 1870.866 + 2 × 9.448819 = 5631.496px)를 재사용하고, `RectEMU`
    // 밴드는 page-local pixel 정수 입력을 `CoordinateSystem.pixelToEMU` 로 환산해 구성한다(dpi160
    // exact — 정수 px 입력은 truncation 없이 EMU 로 왕복). 세로 기대값은 전부 정렬 산식
    // (`bandTop − p + Py·(1−s)/s` / `bandBottom + p − Py·(1+s)/s`)을 손으로 유도한 리터럴이며,
    // 검증 대상 함수를 재호출해 기대값을 만들지 않는다. 주축 clamp 밴드는 [−Py, C − Py]
    // (viewportH 1000 에서 [−500, 5131.496]) 다.
    // ==============================

    /**
     * page-local pixel 종좌표 [topPx, bottomPx) 로 [RectEMU] 밴드를 구성한다(테스트 로컬).
     * 가로 폭은 page 왼쪽 변(left = right = 0)이다 — 가로 축도 여백 밴드 술어에 참여하므로, 가로
     * 성분을 단언하지 않는 leg 는 세로 결과만 본다.
     */
    private fun bandPx(topPx: Float, bottomPx: Float): RectEMU {
        val dpi = CoordinateSystem.DEFAULT_DPI
        return RectEMU(
            left = 0L,
            top = CoordinateSystem.pixelToEMU(topPx, dpi),
            right = 0L,
            bottom = CoordinateSystem.pixelToEMU(bottomPx, dpi)
        )
    }

    /**
     * [bandPx] 는 [CoordinateSystem.pixelToEMU] 로 밴드를 만들고 [computeBringIntoViewTransform]
     * 내부는 [CoordinateSystem.emuToPixel] 로 되돌리므로, 두 변환의 EMU↔px 계수가 서로 어긋나도
     * 밴드 성분에서 상쇄돼 아래 추종 리터럴만으로는 드러나지 않는다. 이 단언이 그 상쇄 경로와
     * 독립적으로 계수를 봉인한다 — 손으로 유도한 EMU 리터럴(20px × 914400/160 = 114300)을
     * [CoordinateSystem.emuToPixel] 에 직접 넣어 20f 로 돌아옴을 확인한다.
     */
    @Test
    fun `EMU-px round-trip coefficient used by bandPx is pinned to a hand-derived literal`() {
        val roundTripped = CoordinateSystem.emuToPixel(114300L, CoordinateSystem.DEFAULT_DPI)

        assertThat(kotlin.math.abs(roundTripped - 20f)).isLessThan(0.01f)
    }

    /**
     * ① scale 1, 밴드 page idx1 [1880.315, 1900.315](page top 1870.866 + 9.448819) → 아래 이탈, p=40 → 940.315
     * (`= bandBottom + p − viewportH` — 주축 clamp [−500, 5131.496] 안, clamp 미개입).
     */
    @Test
    fun `computeBringIntoViewTransform aligns band bottom to viewport bottom at scale one`() {
        val document = buildThreePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)
        val band = bandPx(0f, 20f)

        val result = viewportManager.computeBringIntoViewTransform(
            document = document,
            pageId = document.pages[1].id,
            rectPageLocal = band,
            currentTransform = TransformState(scale = 1f, offsetX = 0f, offsetY = 0f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(result.offsetY - 940.315f)).isLessThan(0.01f)
        assertThat(result.scale).isEqualTo(1f)
    }

    /**
     * ② scale 2, 동일 밴드, p=20 → inset [270, 730] → 1170.315 (= 1900.315 + 20 − 750, 주축 clamp [−500, 5131.496] 안).
     */
    @Test
    fun `computeBringIntoViewTransform aligns band bottom to viewport bottom at scale two`() {
        val document = buildThreePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)
        val band = bandPx(0f, 20f)

        val result = viewportManager.computeBringIntoViewTransform(
            document = document,
            pageId = document.pages[1].id,
            rectPageLocal = band,
            currentTransform = TransformState(scale = 2f, offsetX = 0f, offsetY = 0f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(result.offsetY - 1170.315f)).isLessThan(0.01f)
        assertThat(result.scale).isEqualTo(2f)
    }

    /**
     * ③ scale 0.5, 밴드 page idx2 [3760.630, 3780.630](page top 2 × (1870.866 + 9.448819)) → visible [-500, 1500], p=80 →
     * inset [-420, 1420] → 2360.630 (주축 clamp [−500, 5131.496] 안).
     */
    @Test
    fun `computeBringIntoViewTransform aligns band bottom to viewport bottom at scale half`() {
        val document = buildThreePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)
        val band = bandPx(0f, 20f)

        val result = viewportManager.computeBringIntoViewTransform(
            document = document,
            pageId = document.pages[2].id,
            rectPageLocal = band,
            currentTransform = TransformState(scale = 0.5f, offsetX = 0f, offsetY = 0f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(result.offsetY - 2360.630f)).isLessThan(0.01f)
    }

    /**
     * ④ **clamp 경유 증명 leg** — scale 0.5, 출발 (offsetX 0, offsetY 500), 밴드 page0 `[0, 20]`
     * (page-local x = 0).
     *
     * - 세로: visibleTop = (0 − 500·0.5)/0.5 + 500 = 0, visibleH 2000, p 80 → inset `[80, 1920]` →
     *   `bandTop 0 < 80` 위로 이탈 → 정렬 `500 + (0 − 80) = 420` — 주축 clamp `[−500, 5131.496]`
     *   안이라 **420** 그대로.
     * - 가로: visibleLeft = (0 − 1000·0.5)/0.5 + 0 = −1000, visibleW 4000, p 160 → inset
     *   `[−840, 2840]` → x 0 은 안이라 정렬 없음(raw offsetX 0 유지). 그러나 clamp 의 교차축이
     *   m = 240, s·W+2m = 661.42+480 ≤ 2000 → 중앙 수렴이라 **−338.58267** 로 바뀐다.
     *
     * 주축 밴드는 문서 안 사각형의 정렬값을 대개 포함하므로 clamp 경유는 교차축 수렴이 드러낸다 —
     * clamp 를 건너뛴 오구현은 offsetX 0 을 그대로 내 (α) 에서 RED. 대조군
     * (`FOLLOW_EDGE_INSET_FACTOR = 0f`)에서는 세로 `bandTop 0 < visibleTop 0` 이 strict 부등호로
     * false 라 두 축 모두 null 이고 `currentTransform` 이 **그대로**(동일 인스턴스) 반환돼 (β) 가
     * RED 다.
     */
    @Test
    fun `computeBringIntoViewTransform result passes through clamp so cross axis converges while main axis keeps the alignment`() {
        val document = buildThreePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)
        val band = bandPx(0f, 20f)
        val currentTransform = TransformState(scale = 0.5f, offsetX = 0f, offsetY = 500f)

        val result = viewportManager.computeBringIntoViewTransform(
            document = document,
            pageId = document.pages[0].id,
            rectPageLocal = band,
            currentTransform = currentTransform,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        // (α) clamp 경유 값 — 교차축 중앙 수렴. clamp 미경유 오구현은 raw 0 을 그대로 반환해 RED.
        assertThat(kotlin.math.abs(result.offsetX - (-338.58267f))).isLessThan(0.01f)
        // 세로는 여백 반영 정렬값이 주축 밴드 안이라 그대로 남는다.
        assertThat(kotlin.math.abs(result.offsetY - 420f)).isLessThan(0.01f)
        // (β) 여백 경유 — 대조군(무여백)에서는 currentTransform 이 그대로 반환돼 이 단언이 RED.
        assertThat(result).isNotSameInstanceAs(currentTransform)
    }

    /**
     * ⑤ 여백 밴드 안 — 두 축 모두 안이면 [currentTransform] 그대로(동일 인스턴스, `===`) — write
     * 자체가 없음을 참조 동일성으로 봉인한다. scale 1·offset (0, 0): 세로 inset `[40, 960]` 안에
     * 밴드 page0 `[300, 320]`, 가로 inset `[80, 1920]` 안에 사각형 x `[100, 120]`. 가로도 술어에
     * 참여하므로 사각형을 page 왼쪽 변(x 0 — 가로 inset 밖)이 아니라 가로 inset 안에 둔다.
     */
    @Test
    fun `computeBringIntoViewTransform returns same instance when rect is inside padded band on both axes`() {
        val document = buildThreePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)
        val dpi = CoordinateSystem.DEFAULT_DPI
        val rect = RectEMU(
            left = CoordinateSystem.pixelToEMU(100f, dpi),
            top = CoordinateSystem.pixelToEMU(300f, dpi),
            right = CoordinateSystem.pixelToEMU(120f, dpi),
            bottom = CoordinateSystem.pixelToEMU(320f, dpi)
        )
        val currentTransform = TransformState(scale = 1f, offsetX = 0f, offsetY = 0f)

        val result = viewportManager.computeBringIntoViewTransform(
            document = document,
            pageId = document.pages[0].id,
            rectPageLocal = rect,
            currentTransform = currentTransform,
            viewportSize = viewportSize,
            dpi = dpi
        )

        assertThat(result).isSameInstanceAs(currentTransform)
    }

    /**
     * ⑥ 위로 이탈(offsetY 3000, 밴드 page idx1 top 1880.315), p=40 → 1840.315 (주축 clamp [−500, 5131.496] 안).
     */
    @Test
    fun `computeBringIntoViewTransform aligns band top to viewport top when evicted above`() {
        val document = buildThreePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)
        val band = bandPx(0f, 20f)

        val result = viewportManager.computeBringIntoViewTransform(
            document = document,
            pageId = document.pages[1].id,
            rectPageLocal = band,
            currentTransform = TransformState(scale = 1f, offsetX = 0f, offsetY = 3000f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(result.offsetY - 1840.315f)).isLessThan(0.01f)
    }

    /**
     * ⑦ displaced-start 판별력 — 같은 밴드, 출발 offsetY 3000 / 5000 → 둘 다 1840.315 로 수렴하고
     * (§2.2 성질 (i) — 출발 offsetY 와 무관), 둘 다 자기 출발점과는 다르다(no-op 구현 차단).
     */
    @Test
    fun `computeBringIntoViewTransform converges to same target regardless of displaced start`() {
        val document = buildThreePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)
        val band = bandPx(0f, 20f)

        val fromStart3000 = viewportManager.computeBringIntoViewTransform(
            document = document,
            pageId = document.pages[1].id,
            rectPageLocal = band,
            currentTransform = TransformState(scale = 1f, offsetX = 0f, offsetY = 3000f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )
        val fromStart5000 = viewportManager.computeBringIntoViewTransform(
            document = document,
            pageId = document.pages[1].id,
            rectPageLocal = band,
            currentTransform = TransformState(scale = 1f, offsetX = 0f, offsetY = 5000f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(fromStart3000.offsetY - 1840.315f)).isLessThan(0.01f)
        assertThat(kotlin.math.abs(fromStart5000.offsetY - 1840.315f)).isLessThan(0.01f)
        assertThat(kotlin.math.abs(fromStart3000.offsetY - 3000f)).isGreaterThan(1f)
        assertThat(kotlin.math.abs(fromStart5000.offsetY - 5000f)).isGreaterThan(1f)
    }

    /**
     * ⑧ 밴드 > 여백 밴드 높이, top 우선(scale 4) — viewportH 1000·Py 500 → visibleH 250·p 10 →
     * inset 높이 230, 밴드 page idx1 [1880.315, 2180.315](page top 1870.866 + 9.448819, 300px, 여백 밴드 높이 초과). 출발
     * offsetY 1520 은 가시 창 [1895, 2145](inset [1905, 2135])을 밴드 안에 완전히 가두어(양쪽 이탈 동시 성립) top 우선 분기를
     * 실제로 시험한다. raw = bandTop − p + Py·(1−s)/s = 1880.315 − 10 + 500·(−3)/4 = 1495.315
     * (주축 clamp [−500, 5131.496] 안).
     */
    @Test
    fun `computeBringIntoViewTransform prefers top alignment when band exceeds visible height`() {
        val document = buildThreePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)
        val band = bandPx(0f, 300f)

        val result = viewportManager.computeBringIntoViewTransform(
            document = document,
            pageId = document.pages[1].id,
            rectPageLocal = band,
            currentTransform = TransformState(scale = 4f, offsetX = 0f, offsetY = 1520f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(result.offsetY - 1495.315f)).isLessThan(0.01f)
    }

    /**
     * ⑨ pageId 미발견 → [currentTransform] 그대로(동일 인스턴스).
     */
    @Test
    fun `computeBringIntoViewTransform returns same instance for unknown pageId`() {
        val document = buildThreePagePortraitA4Document()
        val unknownPageId = PageId.generate()
        val currentTransform = TransformState(scale = 1.5f, offsetX = 20f, offsetY = 30f)

        val result = viewportManager.computeBringIntoViewTransform(
            document = document,
            pageId = unknownPageId,
            rectPageLocal = bandPx(0f, 20f),
            currentTransform = currentTransform,
            viewportSize = IntSize(width = 2000, height = 1000),
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(result).isSameInstanceAs(currentTransform)
    }

    /**
     * ⑩ viewportSize 퇴화(width 또는 height <= 0) → [currentTransform] 그대로(동일 인스턴스,
     * [constrainTransform] no-op 계약과 대칭).
     */
    @Test
    fun `computeBringIntoViewTransform returns same instance for degenerate viewport size`() {
        val document = buildThreePagePortraitA4Document()
        val targetPageId = document.pages[0].id
        val currentTransform = TransformState(scale = 1.2f, offsetX = 5f, offsetY = 6f)
        val band = bandPx(0f, 20f)

        val resultZeroWidth = viewportManager.computeBringIntoViewTransform(
            document = document,
            pageId = targetPageId,
            rectPageLocal = band,
            currentTransform = currentTransform,
            viewportSize = IntSize(width = 0, height = 1000),
            dpi = CoordinateSystem.DEFAULT_DPI
        )
        val resultZeroHeight = viewportManager.computeBringIntoViewTransform(
            document = document,
            pageId = targetPageId,
            rectPageLocal = band,
            currentTransform = currentTransform,
            viewportSize = IntSize(width = 2000, height = 0),
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(resultZeroWidth).isSameInstanceAs(currentTransform)
        assertThat(resultZeroHeight).isSameInstanceAs(currentTransform)
    }

    /**
     * ⑪ 가로 최소 이동(scale 2 pan regime) — 상하 배열에서도 사각형이 가로 여백 밴드 밖이면
     * offsetX 가 움직인다. 이 fixture·viewport·scale 조합은 clamp 의 X 축이 pan 분기
     * (m = 240, s·W+2m = 2645.67+480 > 2000)를 타므로 정렬값이 clamp 에 지워지지 않고 드러난다.
     *
     * 가로: visibleLeft = (0 − 1000·(1−2))/2 + (−300) = 200, visibleW 1000, p = 40 → inset 시작 240
     * → 사각형 x 0 < 240 왼쪽 이탈 → −300 + (0 − 240) = −540. clamp X 범위
     * [1000·(1−2)/2 − 240/2, 1322.83 − (2000 + 1000)/2 + 240/2] = [−620, −57.17] 안이라
     * 그대로 −540 (page 왼쪽 변 밖으로 화면 80 px — 교차축 여유 m(240 px)이 여백 p 의 화면 폭 이상이다).
     * offsetY 는 ② 와 동일 밴드·scale 이라 1170.315 으로 이동한다.
     */
    @Test
    fun `computeBringIntoViewTransform moves offsetX into horizontal padded band in pan regime`() {
        val document = buildThreePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)
        val band = bandPx(0f, 20f)
        val startOffsetX = -300f

        val result = viewportManager.computeBringIntoViewTransform(
            document = document,
            pageId = document.pages[1].id,
            rectPageLocal = band,
            currentTransform = TransformState(scale = 2f, offsetX = startOffsetX, offsetY = 0f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(result.offsetX - (-540f))).isLessThan(0.01f)
        assertThat(result.scale).isEqualTo(2f)
        assertThat(kotlin.math.abs(result.offsetY - 1170.315f)).isLessThan(0.01f)
    }

    /**
     * ⑫′ **clamp 항등** — clamp 적법한 출발 offsetY 3종(200 / 중간 2315.748 / 4400, 전부 주축 범위
     * `[−500, 5131.496]` 안) × 위·아래 이탈 각각(6 조합)에서, 결과가 손계산 정렬값과 정확히 일치함을
     * 봉인한다 — 정렬 결과가 주축 clamp 밴드를 물지 않는다(clamp 는 이 6 조합 모두에서 항등이다).
     * 리터럴은 전부 정렬 산식(`bandTop − p` / `bandBottom + p − viewportH`, scale=1·p=40 이라 pivot 항
     * 0)의 손 유도이며, 검증 대상 함수를 재호출해 만든 값이 아니다. 문서 첫 · 끝 줄 근처 밴드는
     * 아래 ⑫″ 가 따로 본다.
     */
    @Test
    fun `computeBringIntoViewTransform stays clamp free across legal starts and eviction directions`() {
        val document = buildThreePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)
        val scale1 = TransformState(scale = 1f, offsetX = 0f, offsetY = 0f)

        // (a) start=200(near-min), 위 이탈 — page0 [150,170] → inset [240,1160] → raw 110.
        val resultA = viewportManager.computeBringIntoViewTransform(
            document, document.pages[0].id, bandPx(150f, 170f),
            scale1.copy(offsetY = 200f), viewportSize, CoordinateSystem.DEFAULT_DPI
        )
        assertThat(kotlin.math.abs(resultA.offsetY - 110f)).isLessThan(0.01f)

        // (b) start=200(near-min), 아래 이탈 — page0 [1400,1420] → raw 460.
        val resultB = viewportManager.computeBringIntoViewTransform(
            document, document.pages[0].id, bandPx(1400f, 1420f),
            scale1.copy(offsetY = 200f), viewportSize, CoordinateSystem.DEFAULT_DPI
        )
        assertThat(kotlin.math.abs(resultB.offsetY - 460f)).isLessThan(0.01f)

        // (c) start=2315.748(중간 — 가운데 page 점프값, 페이지 사이 간격 반영), 위 이탈 — page1 [0,20]
        //     (content top 1880.315) → raw 1880.315 − 40 = 1840.315.
        val resultC = viewportManager.computeBringIntoViewTransform(
            document, document.pages[1].id, bandPx(0f, 20f),
            scale1.copy(offsetY = 2315.748f), viewportSize, CoordinateSystem.DEFAULT_DPI
        )
        assertThat(kotlin.math.abs(resultC.offsetY - 1840.315f)).isLessThan(0.01f)

        // (d) start=2315.748(중간), 아래 이탈 — page2 [0,20](content top 3760.630) → raw 3780.630 + 40 − 1000 = 2820.630.
        val resultD = viewportManager.computeBringIntoViewTransform(
            document, document.pages[2].id, bandPx(0f, 20f),
            scale1.copy(offsetY = 2315.748f), viewportSize, CoordinateSystem.DEFAULT_DPI
        )
        assertThat(kotlin.math.abs(resultD.offsetY - 2820.630f)).isLessThan(0.01f)

        // (e) start=4400(near-max), 위 이탈 — page2 [0,20] → raw 3760.630 − 40 = 3720.630.
        val resultE = viewportManager.computeBringIntoViewTransform(
            document, document.pages[2].id, bandPx(0f, 20f),
            scale1.copy(offsetY = 4400f), viewportSize, CoordinateSystem.DEFAULT_DPI
        )
        assertThat(kotlin.math.abs(resultE.offsetY - 3720.630f)).isLessThan(0.01f)

        // (f) start=4400(near-max), 아래 이탈 — page2 [1700,1718] → raw 3760.630 + 1718 + 40 − 1000 = 4518.630
        //     (주축 상한 5131.496 아래 — clamp 미개입).
        val resultF = viewportManager.computeBringIntoViewTransform(
            document, document.pages[2].id, bandPx(1700f, 1718f),
            scale1.copy(offsetY = 4400f), viewportSize, CoordinateSystem.DEFAULT_DPI
        )
        assertThat(kotlin.math.abs(resultF.offsetY - 4518.630f)).isLessThan(0.01f)
    }

    /**
     * ⑫″ 문서 첫/끝 줄에 가까운 밴드도 여백 p 가 그대로 남는다 — 주축 clamp 밴드 `[−Py, C − Py]`
     * 가 문서 끝에서 화면 절반까지 여유를 주므로, 정렬값이 문서 경계에 흡수되지 않는다.
     * (a) page0 `[0,20]`, 출발 200 — 위 이탈 정렬값 = bandTop − p = 0 − 40 = **−40** (≥ −500,
     * clamp 미개입 — 문서 위 끝 위로 화면 40 px 여백).
     * (b) page2 `[1850,1868]`, 출발 4400 — 아래 이탈 정렬값 = bandBottom + p − viewportH =
     * (1868 + pageTop 2 × (1870.866 + 9.448819) = 3760.630) + 40 − 1000 = **4668.630** (≤ 5131.496, clamp 미개입).
     */
    @Test
    fun `computeBringIntoViewTransform keeps padding at document edges because main axis band contains the alignment`() {
        val document = buildThreePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)
        val scale1 = TransformState(scale = 1f, offsetX = 0f, offsetY = 0f)

        // (a) start=200, 위 이탈, page0 [0,20] — 정렬 −40 (주축 밴드 안).
        val resultA = viewportManager.computeBringIntoViewTransform(
            document, document.pages[0].id, bandPx(0f, 20f),
            scale1.copy(offsetY = 200f), viewportSize, CoordinateSystem.DEFAULT_DPI
        )
        assertThat(kotlin.math.abs(resultA.offsetY - (-40f))).isLessThan(0.01f)

        // (b) start=4400, 아래 이탈, page2 [1850,1868] — 정렬 4668.630 (주축 밴드 안).
        val resultB = viewportManager.computeBringIntoViewTransform(
            document, document.pages[2].id, bandPx(1850f, 1868f),
            scale1.copy(offsetY = 4400f), viewportSize, CoordinateSystem.DEFAULT_DPI
        )
        assertThat(kotlin.math.abs(resultB.offsetY - 4668.630f)).isLessThan(0.01f)
    }

    /**
     * ⑫′ 경계 등호 — 마지막 page 마지막 줄 밴드 bottom(page-local 그대로 page height EMU) 이
     * cumulative content height 와 정확히 같을 때, 결과는 여백 p 를 문서 끝 아래에 남긴 정렬값
     * `C + p − viewportH` = 5631.496 + 40 − 1000 = **4671.496** 이다(C = 3 × 1870.866 + 2 × 9.448819) — 주축 상한 `C − Py`
     * (5131.496) 아래라 clamp 가 개입하지 않는다.
     */
    @Test
    fun `computeBringIntoViewTransform aligns band ending at cumulative height with padding below document end`() {
        val document = buildThreePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)
        val lastPage = document.pages[2]
        val pageHeightEmu = lastPage.pageSettings.pageSize.heightEmu
        val band = RectEMU(
            left = 0L,
            top = CoordinateSystem.pixelToEMU(1850f, CoordinateSystem.DEFAULT_DPI),
            right = 0L,
            bottom = pageHeightEmu
        )

        val result = viewportManager.computeBringIntoViewTransform(
            document = document,
            pageId = lastPage.id,
            rectPageLocal = band,
            currentTransform = TransformState(scale = 1f, offsetX = 0f, offsetY = 0f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(result.offsetY - 4671.496f)).isLessThan(0.01f)
    }

    /**
     * 축소 배율의 무동작 — 2페이지 A4 dpi160·vp 2000×1000·s 0.25 에서
     * `base = constrainTransform(offset (0, 0))` 은 주축 0(밴드 `[−500, 3251.1811]` 안 — 그대로),
     * 교차축 중앙 수렴 −338.58267(m = 240, s·W+2m = 330.7+480 ≤ 2000) 이다. 밴드 = page0 `[0, 20]`
     * (x 0):
     * - 세로: visibleTop = (0 − 500·0.75)/0.25 + 0 = −1500, visibleH 4000, p 160 → inset
     *   `[−1340, 2340]` → 밴드 안.
     * - 가로: visibleLeft = (0 − 1000·0.75)/0.25 − 338.58267 = −3338.58267, visibleW 8000, p 320 →
     *   inset `[−3018.58, 4341.42]` → x 0 안.
     * 두 축 모두 여백 밴드 안이라 술어가 (null, null) 이고 `base` 가 그대로(동일 인스턴스) 돌아온다 —
     * 축소 배율에서는 문서 안 사각형이 대개 여백 밴드 안이라 추종이 쓰기를 내지 않는다.
     */
    @Test
    fun `computeBringIntoViewTransform at min zoom returns base instance because rect is inside padded band on both axes`() {
        val document = buildTwoPagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)

        val base = viewportManager.constrainTransform(
            document = document,
            transformState = TransformState(scale = 0.25f, offsetX = 0f, offsetY = 0f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )
        assertThat(base.offsetY).isEqualTo(0f)
        assertThat(kotlin.math.abs(base.offsetX - (-338.58267f))).isLessThan(0.01f)

        val result = viewportManager.computeBringIntoViewTransform(
            document = document,
            pageId = document.pages[0].id,
            rectPageLocal = bandPx(0f, 20f),
            currentTransform = base,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )
        assertThat(result).isSameInstanceAs(base)

        // 술어가 두 축 모두 "안" 임을 직접 확인 — 무동작의 근거가 가시성임을 봉인.
        val (alignX, alignY) = base.bringRectIntoViewOffset(
            rectLeftPx = 0f,
            rectTopPx = 0f,
            rectRightPx = 0f,
            rectBottomPx = 20f,
            viewportWidthPx = 2000f,
            viewportHeightPx = 1000f,
            transformOriginX = 1000f,
            transformOriginY = 500f
        )
        assertThat(alignX).isNull()
        assertThat(alignY).isNull()
    }

    /**
     * ⑬ (a) 짧은 1페이지 문서(cumulative < viewportH) 에서도 세로는 중앙으로 강제 수렴하지 않고
     * 여백 반영 정렬값에 착지한다. vp 2000×3000, s 1, 출발 (0, 500), 밴드 page0 `[0, 20]`:
     * - 세로: visible `[500, 3500]`, p 120 → inset `[620, 3380]` → 위 이탈 → 500 + (0 − 620) =
     *   **−120** — 주축 밴드 `[−1500, 1870.866 − 1500 = 370.866]` 안.
     * - 가로: visible `[0, 2000]`, p 80 → x 0 왼쪽 이탈 → raw −80, 그러나 교차축 수렴
     *   (m = 240, 1322.83 + 480 ≤ 2000) 으로 clamp 가 **−338.58267** 로 바꾼다 — 구현이 [constrainTransform]
     *   을 실제로 경유하는지 판별한다(no-op · clamp 미경유 구현은 각각 0 · −80 을 반환).
     */
    @Test
    fun `computeBringIntoViewTransform on a short single page document aligns band top with padding instead of centering`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 3000)

        val result = viewportManager.computeBringIntoViewTransform(
            document = document,
            pageId = document.pages[0].id,
            rectPageLocal = bandPx(0f, 20f),
            currentTransform = TransformState(scale = 1f, offsetX = 0f, offsetY = 500f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(result.offsetY - (-120f))).isLessThan(0.01f)
        assertThat(kotlin.math.abs(result.offsetX - (-338.58267f))).isLessThan(0.01f)
    }

    /**
     * ⑬ (b) 2페이지 문서 + scale 0.5 — 축소 배율에서는 위쪽 정렬값이 주축 상한을 넘을 수 있고,
     * 그때 clamp 가 그 값을 주축 상한 `C − Py` 로 자른다. vp 2000×3000(Py 1500), 출발 offsetY
     * 10000, 밴드 page1 `[0, 20]`(content y 1870.866 + 간격 9.448819 = 1880.315):
     * visibleTop = (0 − 1500·0.5)/0.5 + 10000 = 8500, visibleH 6000, p 240 → inset 시작 8740 →
     * 위 이탈 정렬 = 1880.315 − 240 + 1500 = 3140.315 > 상한 (2 × 1870.866 + 9.448819) − 1500 = **2251.181** → clamp.
     */
    @Test
    fun `computeBringIntoViewTransform at half zoom on two page document clamps top alignment to main axis end`() {
        val document = buildTwoPagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 3000)
        val expectedOffsetY = 2251.181f

        val result = viewportManager.computeBringIntoViewTransform(
            document = document,
            pageId = document.pages[1].id,
            rectPageLocal = bandPx(0f, 20f),
            currentTransform = TransformState(scale = 0.5f, offsetX = 0f, offsetY = 10000f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(result.offsetY - expectedOffsetY)).isLessThan(0.01f)
    }

    /**
     * ⑭ **누적 등가(C17)** — [getPageViewports] 가 산출하는 각 [PageViewport.pageOriginContentPx]
     * 가 독립 산출점 `pageOriginContentPx(document, page.id, dpi)`([InputCoordinateResolver],
     * `computeBringIntoViewTransform` 이 내부에서 소비하는 바로 그 SSoT)와 일치함을 전 페이지
     * 가시(viewportH 6000, cumulative 5631.496 < 6000) 조건에서 봉인한다. 두 산출점이 같은
     * [ViewportManagerImpl.forEachPageOrigin] 단일 순회의 같은 가산 순서에서 나오므로
     * 이제 **정확 등식**(`isEqualTo`)으로 구조 보장을 봉인한다 — 근사(`isLessThan`)는 두 산출점이
     * 각자 별도 누적 loop 였던 시절의 잔재다.
     */
    @Test
    fun `getPageViewports pageOriginContentPx matches pageOriginContentPx SSoT when all pages fully visible`() {
        val document = buildThreePagePortraitA4Document()
        val dpi = CoordinateSystem.DEFAULT_DPI
        val viewportSize = IntSize(width = 2000, height = 6000)

        val viewportPages = viewportManager.getPageViewports(
            document = document,
            transformState = TransformState.IDENTITY,
            viewportSize = viewportSize,
            dpi = dpi
        )

        assertThat(viewportPages).hasSize(3)
        viewportPages.forEach { viewportPage ->
            val expected = viewportManager.pageOriginContentPx(document, viewportPage.page.id, dpi)
            assertThat(expected).isNotNull()
            assertThat(viewportPage.pageOriginContentPx).isEqualTo(expected)
        }
    }

    /**
     * ⑭ 누적 등가(C17) — 부분 가시 케이스(viewportH 1000, page idx0 만 교차). 전건 가시가
     * 아닌 regime 에서도 두 산출점이 계속 정확히 일치함을 추가로 봉인한다.
     */
    @Test
    fun `getPageViewports pageOriginContentPx matches pageOriginContentPx SSoT under partial visibility`() {
        val document = buildThreePagePortraitA4Document()
        val dpi = CoordinateSystem.DEFAULT_DPI
        val viewportSize = IntSize(width = 2000, height = 1000)

        val viewportPages = viewportManager.getPageViewports(
            document = document,
            transformState = TransformState.IDENTITY,
            viewportSize = viewportSize,
            dpi = dpi
        )

        assertThat(viewportPages).isNotEmpty()
        assertThat(viewportPages.size).isLessThan(document.pages.size)
        viewportPages.forEach { viewportPage ->
            val expected = viewportManager.pageOriginContentPx(document, viewportPage.page.id, dpi)
            assertThat(expected).isNotNull()
            assertThat(viewportPage.pageOriginContentPx).isEqualTo(expected)
        }
    }

    /**
     * ⑭ 누적 등가(C17) — 이종 폭 leg([A4 세로, A4 가로, A5 세로] 전 page 가시). 폭이 같은
     * fixture([buildThreePagePortraitA4Document])에서는 원점 X 등가가 `0f == 0f` 로 자명하므로,
     * 이 leg 가 X 성분 등가를 비자명하게 만든다(160dpi 손 산출 리터럴).
     */
    @Test
    fun `getPageViewports pageOriginContentPx matches pageOriginContentPx SSoT for heterogeneous widths`() {
        val document = buildHeterogeneousWidthThreePageDocument()
        val dpi = CoordinateSystem.DEFAULT_DPI
        val viewportSize = IntSize(width = 4000, height = 8000)

        val viewportPages = viewportManager.getPageViewports(
            document = document,
            transformState = TransformState.IDENTITY,
            viewportSize = viewportSize,
            dpi = dpi
        )

        assertThat(viewportPages).hasSize(3)
        assertThat(viewportPages[0].pageOriginContentPx.x).isWithin(1e-3f).of(274.01575f)
        assertThat(viewportPages[1].pageOriginContentPx.x).isWithin(1e-3f).of(0f)
        assertThat(viewportPages[2].pageOriginContentPx.x).isWithin(1e-3f).of(469.29132f)
        viewportPages.forEach { viewportPage ->
            val expected = viewportManager.pageOriginContentPx(document, viewportPage.page.id, dpi)
            assertThat(expected).isNotNull()
            assertThat(viewportPage.pageOriginContentPx).isEqualTo(expected)
        }
    }

    // ==============================
    // screenPixelToPageLocalEMU hit-test (T10 — 양축 정합, R1)
    //
    // viewport 중앙 screen pivot forward 모델
    //   screenX = (contentX − offsetX)·scale + Px·(1 − scale)   (Px = viewportW/2)
    //   screenY = (contentY − offsetY)·scale + Py·(1 − scale)   (Py = viewportH/2)
    // 의 inverse 가 hit-test 경로 (provider Px/Py 공급 → screenToContent → page-local EMU) 와
    // 정합함을 scale 전반에서 검증한다. page-local EMU 를 forward 로 화면 좌표화한 뒤
    // resolver 에 입력해 동일 EMU 가 복원되는지 round-trip 단정 (R1 scale-불변).
    // ==============================

    /**
     * page-local EMU 점을 viewport 중앙 pivot forward 모델로 화면 좌표화한다 (테스트 로컬).
     * 첫 페이지는 content top = 0 이므로 page-local pixel = content pixel.
     */
    private fun forwardScreen(
        emu: Long,
        dpi: Float,
        offset: Float,
        pivot: Float,
        scale: Float
    ): Float {
        val contentPixel = CoordinateSystem.emuToPixel(emu, dpi)
        return (contentPixel - offset) * scale + pivot * (1f - scale)
    }

    @Test
    fun `screenPixelToPageLocalEMU recovers page-local EMU across scale with center pivot supply`() {
        // T10 — Px/Py 공급 하에 hit-test inverse 가 scale 전반 정확한 page-local EMU 산출 (R1).
        val document = buildSinglePagePortraitA4Document()
        val dpi = CoordinateSystem.DEFAULT_DPI // 160f
        val firstPageId = document.pages.first().id

        // viewport 2330x1494 → Px=1165, Py=747. fit-whole 진입 offset (실기기 근사).
        val viewportW = 2330f
        val viewportH = 1494f
        val px = viewportW / 2f
        val py = viewportH / 2f
        val offsetX = -7.52f
        val offsetY = 890.01f

        // A4 첫 페이지 내부 page-local EMU 타겟 (page width=7_560_000, height=10_692_000).
        val targetEmuX = 2_000_000L
        val targetEmuY = 4_000_000L

        for (scale in floatArrayOf(0.25f, 0.42f, 0.5f, 1.0f, 2.0f)) {
            val state = TransformState(scale = scale, offsetX = offsetX, offsetY = offsetY)
            val screenX = forwardScreen(targetEmuX, dpi, offsetX, px, scale)
            val screenY = forwardScreen(targetEmuY, dpi, offsetY, py, scale)

            val hit = viewportManager.screenPixelToPageLocalEMU(
                document = document,
                screenX = screenX,
                screenY = screenY,
                dpi = dpi,
                transformStateProvider = { state },
                transformOriginScreenXProvider = { px },
                transformOriginScreenYProvider = { py }
            )

            assertThat(hit).isNotNull()
            assertThat(hit!!.pageId).isEqualTo(firstPageId)
            // pixelToEMU 버림 + Float round-trip 허용 오차. 저배율 (1/scale 확대) 에서 오차가
            // 가장 커지므로 scale 의존 tolerance 로 가드 (1px ≈ 5715 EMU @160dpi).
            val tolEmu = (6000f / scale).toLong()
            assertThat(kotlin.math.abs(hit.point.x - targetEmuX)).isAtMost(tolEmu)
            assertThat(kotlin.math.abs(hit.point.y - targetEmuY)).isAtMost(tolEmu)
        }
    }

    @Test
    fun `screenPixelToPageLocalEMU zero-pivot supply mismatches forward at non-unit scale (R1 negative oracle)`() {
        // T10 negative oracle — pivot (Px/Py) 을 공급하지 않으면 (0 공급) 동일 화면 입력이
        // scale ≠ 1.0 에서 다른 page-local EMU 를 산출함을 단정 (pivot 항이 inverse 에 실재).
        val document = buildSinglePagePortraitA4Document()
        val dpi = CoordinateSystem.DEFAULT_DPI
        val px = 1165f
        val py = 747f
        val offsetX = -7.52f
        val offsetY = 890.01f
        val scale = 0.42f
        val state = TransformState(scale = scale, offsetX = offsetX, offsetY = offsetY)

        val targetEmuX = 2_000_000L
        val targetEmuY = 4_000_000L
        val screenX = forwardScreen(targetEmuX, dpi, offsetX, px, scale)
        val screenY = forwardScreen(targetEmuY, dpi, offsetY, py, scale)

        // 올바른 pivot 공급: 타겟 복원.
        val correct = viewportManager.screenPixelToPageLocalEMU(
            document = document,
            screenX = screenX,
            screenY = screenY,
            dpi = dpi,
            transformStateProvider = { state },
            transformOriginScreenXProvider = { px },
            transformOriginScreenYProvider = { py }
        )
        // 잘못된 0 pivot 공급: 타겟에서 벗어남.
        val wrong = viewportManager.screenPixelToPageLocalEMU(
            document = document,
            screenX = screenX,
            screenY = screenY,
            dpi = dpi,
            transformStateProvider = { state },
            transformOriginScreenXProvider = { 0f },
            transformOriginScreenYProvider = { 0f }
        )

        assertThat(correct).isNotNull()
        assertThat(wrong).isNotNull()
        assertThat(kotlin.math.abs(correct!!.point.x - targetEmuX)).isAtMost(6000L)
        assertThat(kotlin.math.abs(correct.point.y - targetEmuY)).isAtMost(6000L)
        // 0-pivot 은 같은 화면점을 다른 content 로 역사상 → page-local EMU 가 타겟에서 이탈.
        assertThat(kotlin.math.abs(wrong!!.point.x - targetEmuX)).isGreaterThan(6000L)
        assertThat(kotlin.math.abs(wrong.point.y - targetEmuY)).isGreaterThan(6000L)
    }

    // ==============================
    // constrainTransformKeepingCenterAxis Tests
    // ==============================
    //
    // 공통 손계산 (viewport 1000×1200, pivotX 500, dpi 160 — 1 px = 5,715 EMU):
    //   교차축 여유 m = 0.12·1000 = 120. `scale·W + 2m ≤ 1000` 이면 중앙값 (W − 1000)/2 로 수렴,
    //   아니면 offsetX 범위 = [500·(1−scale)/scale − m/scale, W − (1000 − 500·(1−scale))/scale + m/scale]
    //   — scale 0.25 에서 [1500 − 480, W − 2500 + 480] = [1020, W − 2020] (W > 3040),
    //   scale 1 에서 [−120, W − 880] (W > 760).
    //   보정량 = (새 W − 직전 W)/2 를 offsetX 에 먼저 더한 뒤 위 범위로 clamp.

    /**
     * 확대 상태(scale 0.25) 에서 최대 폭 6000 → 8000: 옛 중앙값 2500 이 새 중앙값 3500 으로 이동한다.
     * 보정 없이 clamp 만 하면 2500 이 새 범위 [1020, 5980] 안이라 그대로 남는다(대조).
     */
    @Test
    fun `constrainTransformKeepingCenterAxis moves old center to new center when max width grows while zoomed`() {
        val document = buildDocumentOfSizes(pxPageSize(8_000, 900), pxPageSize(2_000, 900))
        val viewportSize = IntSize(width = 1000, height = 1200)
        val input = TransformState(scale = 0.25f, offsetX = 2_500f, offsetY = 0f)

        val kept = viewportManager.constrainTransformKeepingCenterAxis(
            document = document,
            transformState = input,
            previousCrossExtentPx = 6_000f,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )
        val clampOnly = viewportManager.constrainTransform(
            document = document,
            transformState = input,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kept.offsetX).isWithin(0.01f).of(3_500f)
        assertThat(kept.scale).isEqualTo(0.25f)
        assertThat(clampOnly.offsetX).isWithin(0.01f).of(2_500f)
    }

    /**
     * 중앙 수렴 구간(scale 1, W 700 — 700 + 240 ≤ 1000, offsetX −150)에서 pan 구간(W 1400)으로 전이:
     * 옛 중앙값 −150 이 보정 +350 으로 새 중앙값 200 에 도달한다(범위 [−120, 520] 안). 보정 없이
     * clamp 만 하면 범위의 하한 −120 에 붙는다(대조).
     */
    @Test
    fun `constrainTransformKeepingCenterAxis carries center across regime transition when max width grows`() {
        val document = buildDocumentOfSizes(pxPageSize(1_400, 900))
        val viewportSize = IntSize(width = 1000, height = 1200)
        val input = TransformState(scale = 1f, offsetX = -150f, offsetY = 0f)

        val kept = viewportManager.constrainTransformKeepingCenterAxis(
            document = document,
            transformState = input,
            previousCrossExtentPx = 700f,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )
        val clampOnly = viewportManager.constrainTransform(
            document = document,
            transformState = input,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kept.offsetX).isWithin(0.01f).of(200f)
        // 하한 = 500·0/1 − 120/1 = −120.
        assertThat(clampOnly.offsetX).isWithin(0.01f).of(-120f)
    }

    /**
     * 최대 폭 축소(6000 → 4400, scale 0.25, offsetX 3500): 보정 −800 으로 2700 이 되지만 새 범위
     * [1020, 4400 − 2020 = 2380] 의 상한 2380 으로 묶인다 — clamp 만 한 결과와 같다(축소로 범위가
     * 묶는 위치는 보정 유무와 무관).
     */
    @Test
    fun `constrainTransformKeepingCenterAxis lands on the same bound as clamp-only when max width shrinks`() {
        val document = buildDocumentOfSizes(pxPageSize(4_400, 900), pxPageSize(2_000, 900))
        val viewportSize = IntSize(width = 1000, height = 1200)
        val input = TransformState(scale = 0.25f, offsetX = 3_500f, offsetY = 0f)

        val kept = viewportManager.constrainTransformKeepingCenterAxis(
            document = document,
            transformState = input,
            previousCrossExtentPx = 6_000f,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )
        val clampOnly = viewportManager.constrainTransform(
            document = document,
            transformState = input,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        // 상한 = 4400 − (1000 − 500·0.75)/0.25 + 120/0.25 = 4400 − 2500 + 480 = 2380.
        assertThat(kept.offsetX).isWithin(0.01f).of(2_380f)
        assertThat(clampOnly.offsetX).isWithin(0.01f).of(2_380f)
    }

    /**
     * 최대 폭 불변: 직전 폭이 같은 산출(현 문서의 [ViewportManagerImpl.computeCumulativeContentWidthPx])
     * 이면 보정량이 정확히 0 이라 결과가 clamp 만 한 결과와 같다.
     */
    @Test
    fun `constrainTransformKeepingCenterAxis equals constrainTransform when max width is unchanged`() {
        val document = buildDocumentOfSizes(pxPageSize(6_000, 900), pxPageSize(2_000, 900))
        val viewportSize = IntSize(width = 1000, height = 1200)
        val input = TransformState(scale = 0.25f, offsetX = 2_500f, offsetY = 0f)
        val unchangedWidthPx =
            viewportManager.computeCumulativeContentWidthPx(document, CoordinateSystem.DEFAULT_DPI)

        val kept = viewportManager.constrainTransformKeepingCenterAxis(
            document = document,
            transformState = input,
            previousCrossExtentPx = unchangedWidthPx,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )
        val clampOnly = viewportManager.constrainTransform(
            document = document,
            transformState = input,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kept).isEqualTo(clampOnly)
    }

    /** 미측정 viewport(폭 0)는 [constrainTransform] 과 같이 입력을 그대로 돌려준다(보정 없음). */
    @Test
    fun `constrainTransformKeepingCenterAxis returns input unchanged for unmeasured viewport`() {
        val document = buildDocumentOfSizes(pxPageSize(8_000, 900), pxPageSize(2_000, 900))
        val input = TransformState(scale = 0.25f, offsetX = 2_500f, offsetY = 0f)

        val kept = viewportManager.constrainTransformKeepingCenterAxis(
            document = document,
            transformState = input,
            previousCrossExtentPx = 6_000f,
            viewportSize = IntSize(width = 0, height = 1200),
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kept).isSameInstanceAs(input)
    }

    // ==============================
    // Helper Methods
    // ==============================

    /** 160 dpi 정수 px 치수의 [PageSize] — 1 px = 5,715 EMU. */
    private fun pxPageSize(widthPx: Int, heightPx: Int): PageSize =
        PageSize(widthEmu = widthPx * 5_715L, heightEmu = heightPx * 5_715L)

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

    /**
     * A4 portrait 3 PermanentPage Document 빌드 helper — 3페이지 clamp · 점프 · 추종 fixture
     * ([buildTwoPagePortraitA4Document] 동형, 페이지 수만 3).
     */
    private fun buildThreePagePortraitA4Document(): Document {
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
            pages = listOf(buildPage(), buildPage(), buildPage()),
            metadata = null
        )
    }

    /** [A4 세로, A4 가로, A5 세로] 이종 폭 3페이지 fixture — 원점 X 등가 leg 전용. */
    private fun buildHeterogeneousWidthThreePageDocument(): Document = buildDocumentOfSizes(
        PageSize.A4, // A4 세로
        PageSize(widthEmu = 10_692_000L, heightEmu = 7_560_000L), // A4 가로
        PageSize(widthEmu = 5_328_000L, heightEmu = 7_560_000L) // A5 세로
    )

    /** [sizes] 순서대로 40mm 여백 PermanentPage 를 갖는 문서 — 이종 폭 원점 leg 공용 fixture. */
    private fun buildDocumentOfSizes(vararg sizes: PageSize): Document {
        fun buildPage(size: PageSize): PermanentPage {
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
                pageSettings = PageSettings(pageSize = size, margins = PageMargins.DEFAULT_40MM),
                overlays = emptyList(),
                flow = flow,
                ephemeralPageIds = emptyList()
            )
        }
        return Document(
            id = DocumentId.generate(),
            pages = sizes.map { buildPage(it) },
            metadata = null
        )
    }
}
