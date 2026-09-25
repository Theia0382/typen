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
 * - constrainTransform (scale clamp, 양축 중앙 수렴, 저배율 pan boundary)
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
            scrollOffsetY = scrollOffsetY,
            transformState = TransformState.IDENTITY,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(viewportPages).hasSize(1)
        assertThat(viewportPages[0].page.id).isEqualTo(document.pages[0].id)
        assertThat(viewportPages[0].pageOriginContentPx.y).isEqualTo(0f)
    }

    /**
     * getPageViewports: 다중 page 가시 (2 페이지 모두 viewport 교차) — 멤버십·순서와
     * `pageOriginContentPx` 누적 산출(2번째 page top == 첫 page 높이 리터럴)을 함께 봉인한다.
     * 기대값은 A4 세로 높이 리터럴(10,692,000 EMU → px)이며 누적 산출점을 재유도하지 않는다.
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
        assertThat(viewportPages[0].page.id).isEqualTo(document.pages[0].id)
        assertThat(viewportPages[1].page.id).isEqualTo(document.pages[1].id)
        assertThat(viewportPages[0].pageOriginContentPx.y).isEqualTo(0f)
        assertThat(viewportPages[1].pageOriginContentPx.y).isEqualTo(firstPageHeightPx)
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
     * pageOriginContentPx(document, pageId, dpi) — 대상 page 좌상단의 content px. [A4 세로, A5 세로]
     * 에서 문서 최대 폭 page(A4) 원점은 정확히 `(0f, 0f)`, A5 원점은 x = (1322.8346 − 932.28345) / 2 =
     * 195.27557, y = A4 높이 1870.8661 이다(160dpi 손 산출 리터럴 — 누적 산출점을 재유도하지 않는다).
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
        assertThat(second.y).isWithin(1e-3f).of(1870.8661f)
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
            scrollOffsetY = scrollOffsetY,
            transformState = TransformState(scale = scale, offsetX = 0f, offsetY = scrollOffsetY),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        // FIX 관측 (production 실측): 멤버십 2건 + 순서 + pageOriginContentPx.
        assertThat(viewportPages).hasSize(2)
        assertThat(viewportPages[0].page.id).isEqualTo(document.pages[0].id)
        assertThat(viewportPages[1].page.id).isEqualTo(document.pages[1].id)
        assertThat(viewportPages[0].pageOriginContentPx.y).isEqualTo(0f)
        assertThat(viewportPages[1].pageOriginContentPx.y).isEqualTo(firstPageHeightPx)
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
    // ==============================

    /**
     * content ≥ viewport (scale = 1.0) — top/left edge 가 화면 0 정지하는 minOffset (= 0,
     * pivot 항 P·(1−scale) = 0). 큰 음수 offset 이 0 으로 clamp.
     *
     * A4 portrait (1322.83 × 1870.87 px @160dpi) vs viewport 1000×800: 양축 모두
     * content ≥ visible (scale=1.0) 이라 (b) pan regime. minOffsetX = minOffsetY = 0.
     */
    @Test
    fun `constrainTransform pan boundary clamps negative offset to top-left edge at scale 1`() {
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

        // pivot 항 0 (scale=1.0) → minOffset = 0 (top/left edge 화면 0 정지).
        assertThat(constrained.offsetX).isEqualTo(0f)
        assertThat(constrained.offsetY).isEqualTo(0f)
    }

    /**
     * 저배율 (scale = 0.5) — X 는 content < viewport 중앙 수렴, Y 는 content ≥ viewport
     * pan regime 의 minOffsetY (pivot 항 반영) 으로 clamp.
     *
     * viewport 1000×800: visibleW = 2000 > content 1322.83 → X 중앙 수렴 161.42.
     * visibleH = 1600 < cumulative 1870.87 → Y (b) pan, minOffsetY = Py·(1−0.5)/0.5 = 400.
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

        // X: content < visibleW → 중앙 수렴 (contentW − viewportW)/2.
        assertThat(kotlin.math.abs(constrained.offsetX - 161.41733f)).isLessThan(0.01f)
        // Y: content ≥ visibleH → minOffsetY = Py·(1−scale)/scale = 400.
        assertThat(constrained.offsetY).isEqualTo(400f)
    }

    /**
     * 고배율 (scale = 2.0) — 양축 모두 content ≥ viewport pan regime. pivot 항이 음수
     * minOffset 을 만든다 (P·(1−2)/2 = −P/2).
     *
     * viewport 1000×800: visibleW = 500, visibleH = 400 둘 다 content 보다 작음 → 양축 (b).
     * minOffsetX = 500·(−1)/2 = −250, minOffsetY = 400·(−1)/2 = −200.
     */
    @Test
    fun `constrainTransform zoomed in clamps both axes to pivot-aware min offset`() {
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

        assertThat(constrained.offsetX).isEqualTo(-250f)
        assertThat(constrained.offsetY).isEqualTo(-200f)
    }

    /**
     * maxOffset 산식 검증 (scale = 1.0) — bottom/right edge 가 화면 viewport 정지하는
     * 상한. 큰 양수 offset 이 `contentPixel − viewport` 로 clamp (pivot 항 0).
     *
     * maxOffsetX = 1322.83 − 1000 = 322.83, maxOffsetY = 1870.87 − 800 = 1070.87.
     */
    @Test
    fun `constrainTransform clamps positive offset to bottom-right edge at scale 1`() {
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

        // scale=1.0 pivot 항 0 → maxOffset = contentPixel − viewport.
        val expectedMaxOffsetX = contentWidthPx - viewportSize.width.toFloat()
        val expectedMaxOffsetY = contentHeightPx - viewportSize.height.toFloat()
        assertThat(kotlin.math.abs(constrained.offsetX - expectedMaxOffsetX)).isLessThan(0.01f)
        assertThat(kotlin.math.abs(constrained.offsetY - expectedMaxOffsetY)).isLessThan(0.01f)
    }

    /**
     * T6 — content < viewport 양축 중앙 수렴 (scale 무관). 첫 페이지가 viewport-in-content
     * (`viewport / scale`) 보다 가로·세로 모두 작으면 content 중심을 화면 중앙에 고정한다.
     *
     * viewport 2000×1000, scale = 0.5: visibleW = 4000 > content 1322.83, visibleH = 2000 >
     * cumulative 1870.87 → 양축 중앙 수렴. offsetX = (1322.83 − 2000)/2 = −338.58,
     * offsetY = (firstPage 1870.87 − 1000)/2 = 435.43.
     */
    @Test
    fun `constrainTransform converges both axes to center when content fits viewport`() {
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
        assertThat(kotlin.math.abs(constrained.offsetY - 435.43307f)).isLessThan(0.01f)
    }

    /**
     * T6-Y — 단일 페이지 진입 fit-whole offsetY (세로 중앙) 가 중앙 수렴으로 보존된다.
     * 판정 = cumulative < raw viewportH (`ViewportManager.kt:306`, scale 무관). 입력 offsetY 와
     * 무관하게 동일 결과 (중앙성).
     *
     * viewport 2000×1000, scale = 0.5, 단일 A4 cumulative 1870.87: raw 판정 1870.87 < 1000 은
     * 거짓이라 degenerate 갈래(min 500 > max 370.866, `ViewportManager.kt:314`)를 경유해 문서
     * 전체 세로 중앙 `(cumulative − viewportH)/2` = 435.43 으로 수렴한다 (단일 페이지라
     * cumulative == firstPage 이므로 리터럴 435.43307 는 불변이지만, 그 불변은 우연이다).
     */
    @Test
    fun `constrainTransform preserves vertical center for single page entry`() {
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

        // 단일 페이지 세로 중앙은 입력 offsetY 와 무관하게 동일 (중앙 수렴 regime).
        assertThat(kotlin.math.abs(constrainedFromEntry.offsetY - 435.43307f)).isLessThan(0.01f)
        assertThat(constrainedFromArbitrary.offsetY).isEqualTo(constrainedFromEntry.offsetY)
    }

    /**
     * T6-Y-multipage — 멀티페이지 저배율에서 Y 가 문서 전체 중앙 으로 PIN 되지 않고 하위
     * 페이지로 pan-down 가능함을 봉인한다. 중앙 수렴 **판정 기준** 이 cumulative 전체 높이 vs
     * raw viewportH (scale 무관, UDQ-6 (b)) 이므로, cumulative ≥ viewportH 인 멀티페이지는
     * 모든 scale 에서 (b) pan regime 으로 진입해 세로 스크롤이 차단되지 않는다.
     *
     * 2-page A4 (cumulative 3741.73 px), viewport 2000×1000, scale = 0.5: cumulative 3741.73 ≥
     * viewportH 1000 → (b) pan. 큰 양수 offsetY 가 maxOffsetY (page 2 bottom edge) 로 clamp
     * 되며, 이는 문서 전체 중앙 (1370.87) 보다 훨씬 큼 → page 2 reachable.
     */
    @Test
    fun `constrainTransform allows pan-down to lower pages at low zoom multipage`() {
        val document = buildTwoPagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)
        val documentCenterY = 1370.8661f // (cumulative − viewportH)/2 — PIN 되면 안 되는 값.

        val pannedDown = viewportManager.constrainTransform(
            document = document,
            transformState = TransformState(scale = 0.5f, offsetX = -338.58267f, offsetY = 999_999f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        // 멀티페이지 (b) pan regime — maxOffsetY = cumulative − (viewportH − Py·(1−scale))/scale.
        val py = viewportSize.height.toFloat() / 2f
        val scale = 0.5f
        val cumulativeHeightPx = viewportManager.computeCumulativeContentHeightPx(
            document,
            CoordinateSystem.DEFAULT_DPI
        )
        val expectedMaxOffsetY =
            cumulativeHeightPx - (viewportSize.height.toFloat() - py * (1f - scale)) / scale
        assertThat(kotlin.math.abs(pannedDown.offsetY - expectedMaxOffsetY)).isLessThan(0.01f)
        // 핵심: 문서 전체 중앙 (1370.87) 으로 PIN 되지 않고 하위 페이지로 전진 (offsetY 훨씬 큼).
        assertThat(pannedDown.offsetY).isGreaterThan(documentCenterY)
    }

    /**
     * T6-Y-multipage-minscale (UDQ-6 (b) scale-독립 + degeneracy guard) — MIN_SCALE 저배율에서
     * 중앙 수렴 판정이 raw viewportH 기준 (scale 무관) 임을 봉인하고, (b) regime 의 degenerate
     * band (`viewportH ≤ cumulative < viewportH/scale`) 가 `coerceIn` crash 없이 문서 전체
     * 세로 중앙으로 안전 수렴함을 가드한다.
     *
     * 2-page A4 (cumulative 3741.73 px), viewport 2000×1000, scale = MIN_SCALE (0.25):
     * - 판정: cumulative 3741.73 ≥ viewportH 1000 → (b) pan regime (scale 무관 — 폐기된
     *   `< visibleHeightPx` (= 4000) 였다면 중앙 regime 으로 잘못 라우팅).
     * - (b) 산식: minOffsetY = Py·(1−scale)/scale = 1500, maxOffsetY = cumulative −
     *   (viewportH − Py·(1−scale))/scale = 1241.73 → minOffsetY > maxOffsetY (degenerate).
     *   가드 없으면 `coerceIn(1500, 1241.73)` IllegalArgumentException. 가드로 문서 전체
     *   세로 중앙 `(cumulative − viewportH)/2` = (3741.73 − 1000)/2 = 1370.87 안전 수렴
     *   (scale 0.25 에서 scaled content 935.4 < viewportH → 전체 가시, 문서 전체 중앙이
     *   기하학적 정답).
     */
    @Test
    fun `constrainTransform converges to vertical center at min scale degenerate band multipage`() {
        val document = buildTwoPagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)
        val documentCenterY = 1370.8661f // (cumulative − viewportH)/2 = (3741.7322 − 1000)/2.

        // 가드 없으면 coerceIn(min>max) 가 던지므로, 이 호출이 예외 없이 반환되는 것 자체가 가드 봉인.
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

        // degenerate band → 문서 전체 세로 중앙 안전 수렴 (입력 큰 offsetY 와 무관).
        assertThat(kotlin.math.abs(constrained.offsetY - documentCenterY)).isLessThan(0.01f)
    }

    // ==============================
    // T5 (DOCUNOTE-228) — 3+페이지 clamp 산식 봉인 보강.
    //
    // 기존 2페이지 fixture (buildTwoPagePortraitA4Document) 커버리지 공백 해소 — 3페이지에서도
    // maxOffsetY 산식이 scale 0.5/1.0/2.0 전 구간에서 동일하게 성립하고, degeneracy band(§2.3.4)
    // 도 2페이지와 동형으로 안전 수렴함을 봉인한다. **pre-fix GREEN 이 정상** — 산식 자체는
    // 정상이고(Investigation 방침 8), 이 절은 stale document 가드가 아니라 산식 커버리지 보강이다.
    // ==============================

    /**
     * T5-Y-threepage-scale-half — 3페이지 A4, scale=0.5 에서 maxOffsetY 손계산 리터럴 봉인.
     *
     * cumulative(3×A4, dpi 160) = 5612.598 px. viewport 2000×1000, Py=500.
     * maxOffsetY = cumulative − (viewportH − Py·(1−scale))/scale
     *            = 5612.598 − (1000 − 500·0.5)/0.5 = 5612.598 − 1500 = 4112.598.
     */
    @Test
    fun `constrainTransform maxOffsetY threepage scale half`() {
        val document = buildThreePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)
        val cumulativeHeightPx = viewportManager.computeCumulativeContentHeightPx(
            document,
            CoordinateSystem.DEFAULT_DPI
        )
        val expectedMaxOffsetY = 4112.598f

        val constrained = viewportManager.constrainTransform(
            document = document,
            transformState = TransformState(scale = 0.5f, offsetX = -338.58267f, offsetY = 999_999f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(cumulativeHeightPx - 5612.598f)).isLessThan(0.01f)
        assertThat(kotlin.math.abs(constrained.offsetY - expectedMaxOffsetY)).isLessThan(0.01f)
    }

    /**
     * T5-Y-threepage-scale-one — 3페이지 A4, scale=1.0(pivot 항 소거) 에서 maxOffsetY 손계산
     * 리터럴 봉인.
     *
     * maxOffsetY = cumulative − viewportH = 5612.598 − 1000 = 4612.598 (pivot 항 0).
     */
    @Test
    fun `constrainTransform maxOffsetY threepage scale one`() {
        val document = buildThreePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)
        val expectedMaxOffsetY = 4612.598f

        val constrained = viewportManager.constrainTransform(
            document = document,
            transformState = TransformState(scale = 1.0f, offsetX = 0f, offsetY = 999_999f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(constrained.offsetY - expectedMaxOffsetY)).isLessThan(0.01f)
    }

    /**
     * T5-Y-threepage-scale-two — 3페이지 A4, scale=2.0(확대) 에서 maxOffsetY 손계산 리터럴 봉인.
     *
     * Py=500. maxOffsetY = cumulative − (viewportH − Py·(1−scale))/scale
     *                    = 5612.598 − (1000 − 500·(−1))/2 = 5612.598 − 750 = 4862.598.
     */
    @Test
    fun `constrainTransform maxOffsetY threepage scale two`() {
        val document = buildThreePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)
        val expectedMaxOffsetY = 4862.598f

        val constrained = viewportManager.constrainTransform(
            document = document,
            transformState = TransformState(scale = 2.0f, offsetX = 0f, offsetY = 999_999f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(constrained.offsetY - expectedMaxOffsetY)).isLessThan(0.01f)
    }

    /**
     * T5-Y-threepage-degeneracy — 3페이지 A4, degeneracy band(`viewportH ≤ cumulative <
     * viewportH/scale`) 경계에서 세로 중앙 안전 수렴을 봉인(2페이지 `constrainTransform converges
     * to vertical center at min scale degenerate band multipage` 와 동형, 3페이지로 커버리지
     * 확장).
     *
     * viewport 2000×2000(Py=1000), scale=0.25: minOffsetY = Py·(1−scale)/scale = 3000,
     * maxOffsetY = cumulative − (viewportH − Py·0.75)/scale = 5612.598 − (2000−750)/0.25 =
     * 5612.598 − 5000 = 612.598 → minOffsetY(3000) > maxOffsetY(612.598) = degenerate.
     * 세로 중앙 수렴값 = (cumulativeHeightPx − viewportH)/2 = (5612.598 − 2000)/2 = 1806.299.
     */
    @Test
    fun `constrainTransform converges to vertical center at degenerate band threepage`() {
        val document = buildThreePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 2000)
        val expectedCenterY = 1806.299f

        val constrained = viewportManager.constrainTransform(
            document = document,
            transformState = TransformState(scale = 0.25f, offsetX = 0f, offsetY = 999_999f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(constrained.offsetY - expectedCenterY)).isLessThan(0.01f)
    }

    // ==============================
    // D8 — 축소 degeneracy 밴드 수렴값 = 문서 전체 세로 중앙 (신설 (a)~(d)).
    //
    // constrainTransform 의 Y 축 수렴값이 (D8 이전) 단일 첫 페이지 중앙에서 문서 전체
    // cumulative 세로 중앙으로 바뀐 것을 raw 갈래(외곽 판정)·경계 연속·D8 위임 등가 세 각도로
    // 봉인한다. threepage-degeneracy(위)·min-scale-degenerate(T6) 는 이미 리터럴을 갱신했다.
    // ==============================

    /**
     * 신설 (a) 축소 degeneracy 전량 가시·대칭 여백 (D8=A) — 2페이지 A4, 극저배율 degenerate
     * band 에서 offsetY 가 문서 전체 세로 중앙([TransformState.pageVerticalCenterOffsetY]
     * 위임값)으로 수렴하고, 문서 `[0, cumulative]` 전량이 화면 안에 상하 대칭 여백으로
     * 들어온다(§2.2.4 「전량 가시」).
     *
     * 2p A4 (cumulative 3741.7322), viewport 2000×1000(Py=500), scale=0.25 — degenerate.
     * offsetY = (3741.7322 − 1000)/2 = 1370.8661. content(0,0)·(0,3741.7322) 를 pivot 반영
     * `contentToScreen` 으로 투영하면 screenY = 32.283 / 967.717 — 둘 다 `[0, 1000]` 안
     * (전량 가시) + 상하 여백 32.283 대칭(1000 − 967.717 = 32.283).
     */
    @Test
    fun `constrainTransform degenerate band shows whole document with symmetric screen margin`() {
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

        assertThat(kotlin.math.abs(constrained.offsetY - 1370.8661f)).isLessThan(0.01f)

        val pivotX = viewportSize.width.toFloat() / 2f
        val pivotY = viewportSize.height.toFloat() / 2f
        val (_, screenTop) = constrained.contentToScreen(0f, 0f, pivotX, pivotY)
        val (_, screenBottom) = constrained.contentToScreen(0f, cumulativeHeightPx, pivotX, pivotY)

        assertThat(kotlin.math.abs(screenTop - 32.283f)).isLessThan(0.01f)
        assertThat(kotlin.math.abs(screenBottom - 967.717f)).isLessThan(0.01f)
        // 전량 가시 + 상하 여백 대칭 (상단 여백 = viewportH − 하단 위치).
        assertThat(
            kotlin.math.abs(screenTop - (viewportSize.height.toFloat() - screenBottom))
        ).isLessThan(0.01f)
    }

    /**
     * 신설 (b) 경계 연속 (D8=A) — degeneracy 판정 임계 `s·cumulative = viewportH` 양쪽에서
     * clamp 결과가 불연속 없이 이어진다(§2.2.4 「경계 연속」).
     *
     * 2p A4 (cumulative 3741.7322), scale=0.25 → `s·cumulative` = 935.4331.
     * - viewportH 935 (비-degenerate, `s·cumulative` 935.4331 ≥ 935): min = Py(1−s)/s =
     *   1402.5, max = cumulative − (viewportH − Py(1−s))/s = 1404.2322. 합법 출발 offsetY
     *   1403.15(범위 안) → clamp 항등 → **1403.15**.
     * - viewportH 936 (degenerate, `s·cumulative` 935.4331 < 936): 문서 전체 세로 중앙
     *   `(cumulative − 936)/2` = **1402.8661**(입력 offsetY 무관).
     * 두 결과 차 = |1403.15 − 1402.8661| = 0.2839 < 1.0 — 경계에서 불연속 없음.
     */
    @Test
    fun `constrainTransform is continuous across degenerate band boundary`() {
        val document = buildTwoPagePortraitA4Document()

        val nonDegenerate = viewportManager.constrainTransform(
            document = document,
            transformState = TransformState(scale = 0.25f, offsetX = 0f, offsetY = 1403.15f),
            viewportSize = IntSize(width = 2000, height = 935),
            dpi = CoordinateSystem.DEFAULT_DPI
        )
        val degenerate = viewportManager.constrainTransform(
            document = document,
            transformState = TransformState(scale = 0.25f, offsetX = 0f, offsetY = 999_999f),
            viewportSize = IntSize(width = 2000, height = 936),
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(nonDegenerate.offsetY - 1403.15f)).isLessThan(0.01f)
        assertThat(kotlin.math.abs(degenerate.offsetY - 1402.8661f)).isLessThan(0.01f)
        assertThat(kotlin.math.abs(nonDegenerate.offsetY - degenerate.offsetY)).isLessThan(1.0f)
    }

    /**
     * 신설 (c) raw 갈래 멀티페이지 (D8=A) — outer 판정 `cumulativeContentHeightPx <
     * viewportHeightPx`(scale 무관, raw 갈래)로 즉시 수렴하는 멀티페이지 케이스에서도 문서
     * 전체 세로 중앙 + 상하 대칭 여백을 봉인한다(§2.2.3 (iii)).
     *
     * 2p A4 (cumulative 3741.7322), viewport 2000×4000, scale=1.0 — cumulative(3741.7322) <
     * viewportH(4000) → raw 갈래. offsetY = (3741.7322 − 4000)/2 = **−129.1339**. scale=1
     * 이라 pivot 항이 소거 — 상단 여백 = −offsetY, 하단 여백 = viewportH − (cumulative −
     * offsetY), 둘 다 129.1339(대칭).
     */
    @Test
    fun `constrainTransform raw branch multipage converges to document center with symmetric margin`() {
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

        assertThat(kotlin.math.abs(constrained.offsetY - (-129.1339f))).isLessThan(0.01f)
        val topMargin = -constrained.offsetY
        val bottomMargin = viewportSize.height.toFloat() - (cumulativeHeightPx - constrained.offsetY)
        assertThat(kotlin.math.abs(topMargin - bottomMargin)).isLessThan(0.01f)
        assertThat(kotlin.math.abs(topMargin - 129.1339f)).isLessThan(0.01f)
    }

    /**
     * 신설 (d) 위임 등가 (R25) — [constrainTransform] 의 degeneracy 수렴값과
     * [TransformState.pageVerticalCenterOffsetY] 를 **양쪽 production 경로 직접 대조**로
     * 봉인한다 — 향후 어느 한쪽만 바뀌면 이 leg 이 갈라진다(함수 재호출로 기대를 만드는
     * replica 가 아니라, 서로 다른 두 production 진입점의 교차 검증).
     *
     * 2p A4·vp 2000×1000·s 0.25(퇴화 갈래) — `constrainTransform` 결과 offsetY 는
     * `pageVerticalCenterOffsetY(0f, cumulative, 1000f)` 와 정확히 같고, 둘 다 1370.8661 이다
     * (리터럴 교차).
     */
    @Test
    fun `constrainTransform degenerate convergence matches pageVerticalCenterOffsetY delegation`() {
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
        val delegated = TransformState.pageVerticalCenterOffsetY(
            pageTopPx = 0f,
            pageHeightPx = cumulativeHeightPx,
            viewportHeightPx = viewportSize.height.toFloat()
        )

        assertThat(kotlin.math.abs(constrained.offsetY - delegated)).isLessThan(0.001f)
        assertThat(kotlin.math.abs(constrained.offsetY - 1370.8661f)).isLessThan(0.01f)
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
    // computeFirstPageContentHeightPx Tests (UDQ-1 — 단일 첫 페이지 ≠ cumulative, R3)
    // ==============================

    /**
     * 단일 (첫) 페이지 A4 height (px) 산출 — fit-whole scale + 세로 중앙 offset 의 대상 높이.
     * 단일 페이지 문서에서는 cumulative 와 동치이나, 의미적으로 1급 분리된 source 임을 봉인한다.
     */
    @Test
    fun `computeFirstPageContentHeightPx returns first A4 page height in pixels`() {
        val document = buildSinglePagePortraitA4Document()
        val expectedHeightPx = CoordinateSystem.emuToPixel(10_692_000, CoordinateSystem.DEFAULT_DPI)

        val result = viewportManager.computeFirstPageContentHeightPx(
            document = document,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(result - expectedHeightPx)).isLessThan(1f)
    }

    /**
     * ★UDQ-1/R3 — 멀티페이지에서 첫 페이지 높이는 cumulative 의 절반 (단일 페이지) 이며,
     * cumulative 와 명시적으로 분리된다 (긴 문서 fit 과축소 차단의 keystone).
     */
    @Test
    fun `computeFirstPageContentHeightPx is single page height not cumulative for multipage`() {
        val document = buildTwoPagePortraitA4Document()
        val singlePageHeightPx = CoordinateSystem.emuToPixel(10_692_000, CoordinateSystem.DEFAULT_DPI)

        val firstPage = viewportManager.computeFirstPageContentHeightPx(
            document = document,
            dpi = CoordinateSystem.DEFAULT_DPI
        )
        val cumulative = viewportManager.computeCumulativeContentHeightPx(
            document = document,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(firstPage - singlePageHeightPx)).isLessThan(1f)
        // 단일 첫 페이지 ≠ cumulative (멀티페이지에서 명시적 분리).
        assertThat(kotlin.math.abs(cumulative - firstPage * 2f)).isLessThan(1f)
    }

    /**
     * 빈 Document.pages 에 대해 0f 반환 (firstOrNull null-safe 경로).
     */
    @Test
    fun `computeFirstPageContentHeightPx returns zero for empty pages`() {
        val emptyDocument = Document(
            id = DocumentId.generate(),
            pages = emptyList(),
            metadata = null
        )

        val result = viewportManager.computeFirstPageContentHeightPx(
            document = emptyDocument,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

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
     * 양축 모두 content < (viewport/scale) 이라 X·Y 중앙 수렴 regime 으로 clamp 된다.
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
        val firstPageHeightPx = viewportManager.computeFirstPageContentHeightPx(
            document = document,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        val initial = viewportManager.computeInitialTransform(
            document = document,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        // 가로 중앙 산식: offsetX = (contentW − viewportW)/2 (X 중앙 수렴 regime).
        val expectedOffsetX = (contentWidthPx - viewportSize.width.toFloat()) / 2f
        // 세로 중앙 산식: offsetY = (firstPageHeightPx − viewportH)/2 (Y 중앙 수렴 regime).
        val expectedOffsetY = (firstPageHeightPx - viewportSize.height.toFloat()) / 2f
        // fit-whole scale: 가로·세로 fit 중 binding axis. landscape A4 에서 세로 지배 < 1.0.
        val expectedScale = TransformState.computeFitScale(
            viewportWidthPx = viewportSize.width.toFloat(),
            viewportHeightPx = viewportSize.height.toFloat(),
            contentWidthPx = contentWidthPx,
            pageHeightPx = firstPageHeightPx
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
            val firstPageHeightPx = viewportManager.computeFirstPageContentHeightPx(
                document = document,
                dpi = dpi
            )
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
                contentWidthPx = contentWidthPx,
                pageHeightPx = firstPageHeightPx
            )
            assertThat(kotlin.math.abs(initial.offsetX - expectedOffsetX)).isLessThan(0.01f)
            assertThat(kotlin.math.abs(initial.offsetY - expectedOffsetY)).isLessThan(0.01f)
            assertThat(kotlin.math.abs(initial.scale - expectedScale)).isLessThan(0.0001f)
        }
    }

    /**
     * T10 — 광폭 페이지 (contentW > viewportW, narrow viewport) 양축 중앙 봉인.
     *
     * narrow viewport (A4 portrait 폭보다 좁음) 에서도 fit-whole scale 하에서는 content 가
     * viewport-in-content (`viewportW/scale`) 보다 작아 X 중앙 수렴 regime 이 firing 하므로
     * offsetX 는 `(contentW − viewportW)/2 > 0` 양수가 된다 (가로 중앙). 세로도 첫 페이지
     * 중앙으로 수렴한다. fit-whole scale 은 양축 fit 중 binding axis (= min(widthFit, heightFit))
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
        val firstPageHeightPx = viewportManager.computeFirstPageContentHeightPx(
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
        // 가로 중앙 산식: offsetX = (contentW − viewportW)/2 > 0 (X 중앙 수렴 regime).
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
            contentWidthPx = contentWidthPx,
            pageHeightPx = firstPageHeightPx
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
        // center 1회 적용 결과는 IDENTITY 가 아님 (실제 fit-whole center 적용 봉인).
        assertThat(centeredOnSwitch).isNotEqualTo(TransformState.IDENTITY)
        // fit-whole retarget → scale < 1.0, 세로 중앙 → offsetY > 0 (양축 중앙 진입).
        assertThat(centeredOnSwitch.scale).isLessThan(1.0f)
        assertThat(centeredOnSwitch.offsetY).isGreaterThan(0f)
    }

    // ==============================
    // T6 (DOCUNOTE-228) — computePageJumpTransform 계약 (§2.3.3 5항)
    //
    // ① scale 무관 (middle page) ② clamp 접촉 3 갈래(top-pin 동치 / bottom-pin 리터럴 /
    // degenerate band 폴백) ③ 미발견 PageId no-op ④ viewportSize 퇴화 no-op ⑤ UDQ-1=A
    // (확대 상태에서도 순수 세로 중앙, 분기 0). 리터럴은 T5 fixture(3페이지 A4, cumulative
    // 5612.598px @ dpi160)를 재사용한다.
    // ==============================

    /**
     * ① scale 무관 — 중간 page(idx1) 점프 offsetY 가 scale 0.5/2.0 양쪽에서 동일 리터럴로 수렴.
     *
     * pageTop(idx1)=1870.866, pageHeightPx=1870.866, viewportH=1000 → raw = 1870.866 +
     * (1870.866−1000)/2 = 2306.299. scale 0.5: minOffsetY=500, maxOffsetY=4112.598. scale 2.0:
     * minOffsetY=−250, maxOffsetY=4862.598. 양쪽 다 raw 가 clamp 범위 안이라 그대로 통과한다.
     */
    @Test
    fun `computePageJumpTransform yields scale invariant vertical center for middle page`() {
        val document = buildThreePagePortraitA4Document()
        val targetPageId = document.pages[1].id
        val viewportSize = IntSize(width = 2000, height = 1000)
        val expectedOffsetY = 2306.299f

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
     * ②-a 첫 page 점프 == computeInitialTransform offsetY (§2.3.4). 두 production 경로
     * (computeInitialTransform / computePageJumpTransform)를 직접 대조하는 독립 오라클 —
     * replica 재유도 없음.
     *
     * **판별력 확보** — currentTransform 의 offsetY 를 결과와 명백히 다른 값(초기 배치 + 3000)
     * 으로 주어 `return currentTransform` no-op 구현이 통과하지 못하게 한다. 입력을 그대로
     * 기대값으로 삼으면(초기 배치를 그대로 투입) 점프가 아무 일도 하지 않아도 GREEN 이 된다.
     */
    @Test
    fun `computePageJumpTransform to first page converges to computeInitialTransform top pin`() {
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
     * ②-d offsetX 보존 (D3=B "가로 위치 불변", §2.3.3 구현 계약 4항).
     *
     * 다른 T6 케이스는 전부 `currentTransform.offsetX = 0f` 라, 구현이 offsetX 를 파괴해도
     * (예: 0f 로 재구성) 전건 GREEN 이다. 이 케이스는 clamp 의 X 축이 **중앙 수렴 분기를 타지
     * 않는** regime 을 고른다 — viewport 2000×1000, scale 2.0 → visibleWidth = 2000/2 = 1000 <
     * contentWidth(1322.83) 이므로 `constrainTransform` 은 `coerceIn(minOffsetX, maxOffsetX)`
     * 분기로 간다. 손계산: pivotX=1000, minOffsetX = 1000×(1−2)/2 = −500,
     * maxOffsetX = 1322.83 − (2000 − 1000×(1−2))/2 = −177.17 → 출발 offsetX(−300)는 범위 안이라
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
        assertThat(kotlin.math.abs(jumped.offsetY - 2306.299f)).isLessThan(0.01f)
    }

    /**
     * 가로 위치 보존 — 이종 폭 문서([A4 세로, A4 가로, A5 세로])에서도 `computePageJumpTransform`·
     * `computeBringIntoViewTransform` 은 offsetX 를 그대로 보존한다(원점 X 가 y 전용 접근자
     * `pageOriginContentPx(...)?.y` 만 소비하므로 페이지마다 다른 원점 X 가 전혀 관여하지
     * 않는다). scale=2·viewport 2000×1000 은 위 "preserves offsetX in horizontal pan regime"
     * leg 와 같은 pan regime 조건(contentWidth 1870.8661 ≥ visibleWidthPx 1000, minOffsetX=−500,
     * maxOffsetX=370.8661 손계산)이라 startOffsetX(10)가 clamp 범위 안에 있다.
     */
    @Test
    fun `offsetX is preserved across heterogeneous width pages for jump and bringIntoView`() {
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
        assertThat(kotlin.math.abs(broughtIntoView.offsetX - startOffsetX)).isLessThan(0.01f)
    }

    /**
     * ②-b 마지막 page 점프 → bottom-pin (손계산 리터럴, R8).
     *
     * pageTop(idx2)=3741.732, pageHeightPx=1870.866, viewportH=3000 → raw = 3741.732 +
     * (1870.866−3000)/2 = 3177.165. scale=1.0(pivot 항 0): maxOffsetY = cumulative(5612.598) −
     * viewportH(3000) = 2612.598 < raw → bottom-pin 으로 clamp.
     *
     * 이 offsetY 가 소비 측(EditorCanvas 의 currentPage 파생, §2.4.4)에서 뷰포트 세로 중앙점을
     * 산출하는 데 쓰이면, 그 중앙점이 대상 page 밖(이전 page)에 걸릴 수 있어 파생 currentPage 가
     * 탭한 page 와 달라질 수 있다 — 결함이 아니라 D4=A 의미상 "실제로 보이는 페이지" 가 정본이라는
     * 수용된 설계 귀결이다(R10, Planning §2.3.4). 이 클래스는 offsetY 리터럴만 봉인하고, 그 수용
     * 문면은 `SidebarPageJumpGuardTest`(T2) 의 클래스 KDoc 이 함께 진다.
     */
    @Test
    fun `computePageJumpTransform to last page clamps to bottom pin maxOffsetY`() {
        val document = buildThreePagePortraitA4Document()
        val lastPageId = document.pages[2].id
        val viewportSize = IntSize(width = 2000, height = 3000)
        val expectedOffsetY = 2612.598f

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
     * ②-c 저배율 중간 page 점프 → degenerate band(§2.3.4) 폴백. target page 와 무관하게
     * [constrainTransform] 자체의 세로 중앙 안전 수렴값(문서 전체 기준)으로 떨어진다 — clamp SSoT
     * 경유(C1/C6)의 그대로 상속 계약이다. 리터럴은 `constrainTransform converges to vertical
     * center at degenerate band threepage`(T5, 동일 fixture·viewport·scale)의 기지값을 재사용
     * (독립 오라클).
     */
    @Test
    fun `computePageJumpTransform under degenerate band converges to clamp vertical center fallback`() {
        val document = buildThreePagePortraitA4Document()
        val middlePageId = document.pages[1].id
        val viewportSize = IntSize(width = 2000, height = 2000)
        val expectedOffsetY = 1806.299f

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
     * ⑤ UDQ-1=A — 대상 page 가 viewport 세로 가시 범위보다 커도(확대 상태 유사 — pageHeightPx
     * 1870.866 >> viewportH 200) 항상 순수 세로 중앙(top 정렬 하이브리드 분기 없음). 손계산
     * 리터럴: pageTop(1870.866) + (1870.866−200)/2 = 2706.299.
     */
    @Test
    fun `computePageJumpTransform stays purely vertical centered when target page exceeds viewport height`() {
        val document = buildThreePagePortraitA4Document()
        val targetPageId = document.pages[1].id
        val viewportSize = IntSize(width = 2000, height = 200)
        val expectedOffsetY = 2706.299f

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
     * T8 교차검증 — clamp 본문이 `pageVerticalCenterOffsetY`(`TransformState.pageVerticalCenterOffsetY`)
     * 로 위임하므로(D8), 두 production 경로 — 이 위임 함수를 cumulative 인자로 직접 호출한 값과
     * [constrainTransform] 의 중앙 수렴 regime 산출값 — 을 대조한다 (`ViewportManager.constrainTransform`
     * 의 세로 수렴 갈래, §2.3.2). 독립 손계산 리터럴로 replica 오라클을 배제한다: 단일 A4
     * dpi160 cumulative 1870.8661px, viewport 높이 2500 → (1870.8661 − 2500)/2 = **−314.567**
     * (단일 페이지라 firstPage == cumulative 이나, 이는 우연 — expected 산출은 cumulative 를
     * 직접 사용한다).
     */
    @Test
    fun `pageVerticalCenterOffsetY at pageTop zero matches constrainTransform vertical center convergence`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 2500)
        val cumulativeContentHeightPx = viewportManager.computeCumulativeContentHeightPx(
            document = document,
            dpi = CoordinateSystem.DEFAULT_DPI
        )
        val expected = TransformState.pageVerticalCenterOffsetY(
            pageTopPx = 0f,
            pageHeightPx = cumulativeContentHeightPx,
            viewportHeightPx = viewportSize.height.toFloat()
        )

        val constrained = viewportManager.constrainTransform(
            document = document,
            transformState = TransformState(scale = 1.0f, offsetX = 0f, offsetY = 999_999f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(constrained.offsetY - expected)).isLessThan(0.01f)
        // 독립 손계산 리터럴 — expected 가 pageVerticalCenterOffsetY 오구현과 함께 이동해도
        // 이 단언은 계속 실측한다.
        assertThat(kotlin.math.abs(constrained.offsetY - (-314.567f))).isLessThan(0.01f)
    }

    // ==============================
    // T7 — computeBringIntoViewTransform 계약 (§2.3.2)
    //
    // ①~⑭ 는 Planning §2.7.3 리터럴 표 그대로다(D9 여백 반영 — p = 0.04 × viewportH / scale =
    // 40/scale, Py=500). 3페이지 fixture(page 1870.866px @dpi160, cumulative 5612.598px)를
    // 재사용하고, `RectEMU` 밴드는 page-local pixel 정수 입력을 `CoordinateSystem.pixelToEMU`
    // 로 환산해 구성한다(dpi160 exact — 정수 px 입력은 truncation 없이 EMU 로 왕복). 기대값은
    // 전부 §2.2.2 FOLLOW-Y′ 산식을 손으로 유도한 리터럴이며, 검증 대상 함수를 재호출해 기대값을
    // 만들지 않는다.
    // ==============================

    /**
     * page-local pixel 종좌표 [topPx, bottomPx) 로 [RectEMU] 밴드를 구성한다(테스트 로컬).
     * left/right 는 [computeBringIntoViewTransform] 이 사용하지 않아 0 으로 둔다.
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
     * 밴드 성분에서 상쇄돼 아래 T7 리터럴만으로는 드러나지 않는다. 이 단언이 그 상쇄 경로와
     * 독립적으로 계수를 봉인한다 — 손으로 유도한 EMU 리터럴(20px × 914400/160 = 114300)을
     * [CoordinateSystem.emuToPixel] 에 직접 넣어 20f 로 돌아옴을 확인한다.
     */
    @Test
    fun `EMU-px round-trip coefficient used by bandPx is pinned to a hand-derived literal`() {
        val roundTripped = CoordinateSystem.emuToPixel(114300L, CoordinateSystem.DEFAULT_DPI)

        assertThat(kotlin.math.abs(roundTripped - 20f)).isLessThan(0.01f)
    }

    /**
     * ① scale 1, 밴드 page idx1 [1870.866, 1890.866] → 아래 이탈, p=40 → 930.866
     * (`= bandBottom + p − viewportH` — clamp [0, 4612.598] 안, clamp 미개입).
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

        assertThat(kotlin.math.abs(result.offsetY - 930.866f)).isLessThan(0.01f)
        assertThat(result.scale).isEqualTo(1f)
    }

    /**
     * ② scale 2, 동일 밴드, p=20 → inset [270, 730] → 1160.866 (clamp [-250, 4862.598] 안).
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

        assertThat(kotlin.math.abs(result.offsetY - 1160.866f)).isLessThan(0.01f)
        assertThat(result.scale).isEqualTo(2f)
    }

    /**
     * ③ scale 0.5, 밴드 page idx2 [3741.732, 3761.732] → visible [-500, 1500], p=80 →
     * inset [-420, 1420] → 2341.732 (clamp [500, 4112.598] 안).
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

        assertThat(kotlin.math.abs(result.offsetY - 2341.732f)).isLessThan(0.01f)
    }

    /**
     * ④ **clamp 경유 증명 leg (합법 출발점, D9 재설계)** — scale 0.5, 출발 offsetY **500**(그
     * scale 의 clamp 밴드 `[500, 4112.598]` 안 — 합법 프로덕션 입력), 밴드 page0 `[0, 20]` →
     * visibleTop 0·visibleH 2000·p 80 → inset `[80, 1920]` → `bandTop 0 < 80` 위로 이탈 →
     * raw `500 + (0 − 80) = 420` < minOffsetY 500 → post-clamp **500**(상단 여백 흡수 — 여백
     * `p` 가 문서 최상단에서 전량 흡수되고 caret 은 잘리지 않는다). 값 오라클만으로는 대조군
     * (`FOLLOW_EDGE_INSET_FACTOR = 0f`)을 판별할 수 없다 — 대조군에서는 `bandTop 0 < visibleTop
     * 0` 이 strict 부등호로 false 라 술어가 null 을 반환하고 [computeBringIntoViewTransform] 이
     * `currentTransform` 을 **그대로**(offsetY 500, 동일 인스턴스) 반환해 (α) 도 우연히
     * GREEN 이기 때문이다 — 대조군 RED 를 실제로 내는 것은 (β) 단독이다.
     */
    @Test
    fun `computeBringIntoViewTransform result is clamped when raw alignment exceeds legal band`() {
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

        // (α) clamp 경유 값 — 오구현(clamp 미경유)은 raw 300 을 그대로 반환해 이 단언에서 RED.
        assertThat(kotlin.math.abs(result.offsetY - 500f)).isLessThan(0.01f)
        // (β) 여백 경유 값 — 대조군(무여백)에서는 currentTransform 이 그대로 반환돼 이 단언만이
        //     대조군을 실제로 가른다(오구현이 없어도 (α) 는 대조군에서도 GREEN 이다).
        assertThat(result).isNotSameInstanceAs(currentTransform)
    }

    /**
     * ⑤ 여백 밴드 안(offsetY 0, 밴드 page0 `[300, 320]`, inset `[40, 960]` 안) →
     * [currentTransform] 그대로(동일 인스턴스, `===`) — write 자체가 없음을 참조 동일성으로
     * 봉인한다.
     */
    @Test
    fun `computeBringIntoViewTransform returns same instance when band is inside padded band`() {
        val document = buildThreePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)
        val band = bandPx(300f, 320f)
        val currentTransform = TransformState(scale = 1f, offsetX = 0f, offsetY = 0f)

        val result = viewportManager.computeBringIntoViewTransform(
            document = document,
            pageId = document.pages[0].id,
            rectPageLocal = band,
            currentTransform = currentTransform,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(result).isSameInstanceAs(currentTransform)
    }

    /**
     * ⑥ 위로 이탈(offsetY 3000, 밴드 page idx1), p=40 → 1830.866 (clamp [0, 4612.598] 안).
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

        assertThat(kotlin.math.abs(result.offsetY - 1830.866f)).isLessThan(0.01f)
    }

    /**
     * ⑦ displaced-start 판별력 — 같은 밴드, 출발 offsetY 3000 / 5000 → 둘 다 1830.866 로 수렴하고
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

        assertThat(kotlin.math.abs(fromStart3000.offsetY - 1830.866f)).isLessThan(0.01f)
        assertThat(kotlin.math.abs(fromStart5000.offsetY - 1830.866f)).isLessThan(0.01f)
        assertThat(kotlin.math.abs(fromStart3000.offsetY - 3000f)).isGreaterThan(1f)
        assertThat(kotlin.math.abs(fromStart5000.offsetY - 5000f)).isGreaterThan(1f)
    }

    /**
     * ⑧ 밴드 > 여백 밴드 높이, top 우선(scale 4) — viewportH 1000·Py 500 → visibleH 250·p 10 →
     * inset 높이 230, 밴드 page idx1 [1870.866, 2170.866](300px, 여백 밴드 높이 초과). 출발
     * offsetY 1520 은 가시 창을 밴드 안에 완전히 가두어(양쪽 이탈 동시 성립) top 우선 분기를
     * 실제로 시험한다. raw = bandTop − p + Py·(1−s)/s = 1870.866 − 10 + 500·(−3)/4 = 1485.866
     * (clamp [−375, 4987.598] 안).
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

        assertThat(kotlin.math.abs(result.offsetY - 1485.866f)).isLessThan(0.01f)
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
     * ⑪ offsetX 보존(scale 2 regime, T6 ②-d 동형) — 이 fixture·viewport·scale 조합은
     * `constrainTransform` 의 X 축이 `coerceIn(minOffsetX, maxOffsetX)` 분기(중앙 수렴이 아닌
     * pan 분기)를 타므로, 구현이 offsetX 를 파괴하면(예: 0f 로 재구성) 이 leg 에서만 드러난다.
     * 손계산: pivotX=1000, minOffsetX = 1000×(1−2)/2 = −500,
     * maxOffsetX = 1322.83 − (2000 − 1000×(1−2))/2 = −177.17(T6 ②-d 리터럴 재사용) → 출발
     * offsetX(−300)는 범위 안이라 그대로 보존돼야 한다. offsetY 는 ② 와 동일 밴드·scale 이라
     * 1160.866 로 이동한다(offsetX 보존만 재는 vacuous 케이스가 아님을 함께 봉인).
     */
    @Test
    fun `computeBringIntoViewTransform preserves offsetX in horizontal pan regime`() {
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

        assertThat(kotlin.math.abs(result.offsetX - startOffsetX)).isLessThan(0.01f)
        assertThat(result.scale).isEqualTo(2f)
        assertThat(kotlin.math.abs(result.offsetY - 1160.866f)).isLessThan(0.01f)
    }

    /**
     * ⑫′ **CLAMP-FREE 불변식 분기 (i) — 항등**(§2.2.3) — clamp 적법한 출발 offsetY 3종(near-min
     * 200 / 중간 2306.299 / near-max 4400, 전부 legal 범위 `[0, 4612.598]` 안) × 위·아래 이탈
     * 각각(6 조합)에서, 밴드가 문서 양끝 여백(p=40) 안쪽에 있어 결과가 손계산 raw 정렬값과
     * 정확히 일치함을 봉인한다 — 정렬 결과가 clamp 밴드를 물지 않는다(clamp 는 이 6 조합 모두에서
     * 항등이다). 리터럴은 전부 §2.2.2 FOLLOW-Y′ raw 산식(`bandTop − p` / `bandBottom + p −
     * viewportH`, scale=1·p=40 이라 pivot 항 0)의 손 유도이며, 검증 대상 함수를 재호출해 만든
     * 값이 아니다. (a)·(f) 는 여백 반영 후 branch (i) 조건(`bandTop ≥ p ∧ bandBottom ≤
     * cumulative − p`)을 유지하도록 밴드를 재배치했다 — 원래 fixture([50,70] / [1850,1868])는
     * 여백 흡수(분기 (ii))로 넘어가 아래 신설 leg 로 옮겼다.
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

        // (c) start=2306.299(중간), 위 이탈 — page1 [0,20] → raw 1830.866.
        val resultC = viewportManager.computeBringIntoViewTransform(
            document, document.pages[1].id, bandPx(0f, 20f),
            scale1.copy(offsetY = 2306.299f), viewportSize, CoordinateSystem.DEFAULT_DPI
        )
        assertThat(kotlin.math.abs(resultC.offsetY - 1830.866f)).isLessThan(0.01f)

        // (d) start=2306.299(중간), 아래 이탈 — page2 [0,20] → raw 2801.732.
        val resultD = viewportManager.computeBringIntoViewTransform(
            document, document.pages[2].id, bandPx(0f, 20f),
            scale1.copy(offsetY = 2306.299f), viewportSize, CoordinateSystem.DEFAULT_DPI
        )
        assertThat(kotlin.math.abs(resultD.offsetY - 2801.732f)).isLessThan(0.01f)

        // (e) start=4400(near-max), 위 이탈 — page2 [0,20] → raw 3701.732.
        val resultE = viewportManager.computeBringIntoViewTransform(
            document, document.pages[2].id, bandPx(0f, 20f),
            scale1.copy(offsetY = 4400f), viewportSize, CoordinateSystem.DEFAULT_DPI
        )
        assertThat(kotlin.math.abs(resultE.offsetY - 3701.732f)).isLessThan(0.01f)

        // (f) start=4400(near-max), 아래 이탈 — page2 [1700,1718] → raw 4499.732
        //     (maxOffsetY 4612.598 아래 — clamp 미개입을 경계 근접 지점에서 시험).
        val resultF = viewportManager.computeBringIntoViewTransform(
            document, document.pages[2].id, bandPx(1700f, 1718f),
            scale1.copy(offsetY = 4400f), viewportSize, CoordinateSystem.DEFAULT_DPI
        )
        assertThat(kotlin.math.abs(resultF.offsetY - 4499.732f)).isLessThan(0.01f)
    }

    /**
     * ⑫″ **CLAMP-FREE 불변식 분기 (ii) — 여백 흡수**(§2.2.3) — 문서 첫/끝 줄에 가까운 밴드는
     * D9 여백 반영 raw 정렬값이 clamp 밴드를 벗어나고, clamp 가 여백만 문서 경계에 흡수한다.
     * (a) 는 page0 `[0,20]`(⑤ 의 D9 이전 fixture 재사용 — p=100 이던 구 fixture `[50,70]` 는
     * p=50 에서 raw 가 정확히 minOffsetY(0) 에 걸려 branch (i)/(ii) 경계가 모호해지므로 재배치했다.
     * f=0.05→0.04 전환 후에도 이 재배치된 `[0,20]` 은 raw 를 여전히 음수로 유지해 branch (ii) 판별력이
     * 보존된다 — 재배치 불요) 를 쓴다 — 위 이탈 raw = bandTop − p = 0 − 40 = **−40** < minOffsetY(0)
     * → clamp 흡수 **0**(여백 없이 문서 최상단에 가시, 잘리지 않는다).
     * (b) 는 구 (f) fixture(page2 [1850,1868])를 재사용한다 — 아래 이탈
     * raw = bandBottom + p − viewportH = (1868 + pageTop 3741.732) + 40 − 1000 =
     * 5609.732 + 40 − 1000 = **4649.732** > maxOffsetY(4612.598) → clamp 흡수 **4612.598**.
     */
    @Test
    fun `computeBringIntoViewTransform absorbs padding into document boundary when band is near document edge`() {
        val document = buildThreePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)
        val scale1 = TransformState(scale = 1f, offsetX = 0f, offsetY = 0f)

        // (a) start=200, 위 이탈, page0 [0,20] — raw −40 < minOffsetY 0 → 0.
        val resultA = viewportManager.computeBringIntoViewTransform(
            document, document.pages[0].id, bandPx(0f, 20f),
            scale1.copy(offsetY = 200f), viewportSize, CoordinateSystem.DEFAULT_DPI
        )
        assertThat(kotlin.math.abs(resultA.offsetY - 0f)).isLessThan(0.01f)

        // (b) start=4400, 아래 이탈, page2 [1850,1868] — raw 4649.732 > maxOffsetY 4612.598 → 4612.598.
        val resultB = viewportManager.computeBringIntoViewTransform(
            document, document.pages[2].id, bandPx(1850f, 1868f),
            scale1.copy(offsetY = 4400f), viewportSize, CoordinateSystem.DEFAULT_DPI
        )
        assertThat(kotlin.math.abs(resultB.offsetY - 4612.598f)).isLessThan(0.01f)
    }

    /**
     * ⑫′ 경계 등호 — 마지막 page 마지막 줄 밴드 bottom(page-local 그대로 page height EMU) 이
     * cumulative content height 와 정확히 같을 때, 결과가 `maxOffsetY`(=cumulative − viewportH,
     * scale 1) 와 같다. D9 여백 반영 후 raw 정렬값(`bandBottom + p − viewportH`)은 `maxOffsetY`
     * 를 약 40px 넘어서므로, 이 값은 더 이상 경계 등호 접촉이 아니라 clamp 가 여백을 문서 경계에
     * 흡수하는 CLAMP-FREE 분기 (ii)(§2.7.3 ⑫″ · §2.2.5 E-e)의 사례다(리터럴은 우연히 불변).
     */
    @Test
    fun `computeBringIntoViewTransform matches maxOffsetY when band bottom equals cumulative height`() {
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
        val cumulative = viewportManager.computeCumulativeContentHeightPx(document, CoordinateSystem.DEFAULT_DPI)
        val expectedMaxOffsetY = cumulative - viewportSize.height.toFloat()

        val result = viewportManager.computeBringIntoViewTransform(
            document = document,
            pageId = lastPage.id,
            rectPageLocal = band,
            currentTransform = TransformState(scale = 1f, offsetX = 0f, offsetY = 0f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(result.offsetY - expectedMaxOffsetY)).isLessThan(0.01f)
        assertThat(kotlin.math.abs(expectedMaxOffsetY - 4612.598f)).isLessThan(0.01f)
    }

    /**
     * 규칙 6 no-op ② — **퇴화 밴드 clamp 상수 흡수** (D8×D9 coupling 정본 단언면,
     * [EditorCanvas.kt:708][com.starpiece.docunote.presentation.compose.screens.EditorCanvas]
     * "여백 밴드 안 · 퇴화 밴드 상수 흡수 · 문서 경계 여백 흡수" 세 무동작 사유 중 두 번째를
     * 직접 실측한다) — 2페이지 A4 dpi160·vp 2000×1000·s 0.25(퇴화, `s·cumulative 935.433 <
     * viewportH 1000`)에서 `base = constrainTransform(임의 offsetY)` 는 D8 수렴 상수
     * `(cumulative − viewportH)/2 = 1370.866` 로 떨어진다. 밴드 = page0 `[0, 20]`(⑤ 의 D9
     * 이전 fixture `[0,20]` 을 재사용 — ⑤ 자신은 `[300,320]` 으로 재배치됐다) — 여백 밴드
     * 유도: `visibleTop = (0 − 500·0.75)/0.25 + 1370.866 =
     * −129.134`, `visibleH = 4000`, `p = 160` → inset `[30.866, 3710.866]` → `bandTop 0 <
     * 30.866` 이라 **술어는 "밖"**(D9=A 이후 통상 "밖" 이 되는 축소 regime 의 실사례)이지만,
     * raw 정렬값 `1370.866 + (0 − 30.866) = 1340.0` 이 [constrainTransform] 의 퇴화 분기(clamp
     * 밴드 공집합)를 지나며 D8 수렴 상수로 다시 흡수돼 `base` 와 정확히 같다 — 무동작의 근거가
     * 술어(D9=B 라면 "가시")가 아니라 **clamp 상수 흡수**임을 3면(리터럴·구조 동등·술어 "밖")으로
     * 봉인한다. `result` 는 `TransformState.copy` 를 경유하므로 `===` 가 아니라 `==`([TransformState]
     * data class 구조 동등)로 비교한다 — `EditorCanvas.kt:738` `if (target == base)` 규칙 6 판정과
     * 1:1 대응.
     */
    @Test
    fun `computeBringIntoViewTransform is a no-op via clamp constant absorption not visibility when band is outside padded band in degenerate regime`() {
        val document = buildTwoPagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)

        val base = viewportManager.constrainTransform(
            document = document,
            transformState = TransformState(scale = 0.25f, offsetX = 0f, offsetY = 0f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )
        assertThat(kotlin.math.abs(base.offsetY - 1370.866f)).isLessThan(0.01f)

        val result = viewportManager.computeBringIntoViewTransform(
            document = document,
            pageId = document.pages[0].id,
            rectPageLocal = bandPx(0f, 20f),
            currentTransform = base,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )
        assertThat(result).isEqualTo(base)

        // 술어가 "밖" 임을 직접 확인 — 무동작이 D9=B(가시) 로 인한 게 아니라 clamp 흡수임을 봉인.
        assertThat(
            base.bringBandIntoViewOffsetY(
                bandTopPx = 0f,
                bandBottomPx = 20f,
                viewportWidthPx = 2000f,
                viewportHeightPx = 1000f,
                transformOriginX = 1000f,
                transformOriginY = 500f
            )
        ).isNotNull()
    }

    /**
     * ⑬ 사각지대 (a) — 1페이지 문서(cumulative < viewportH) 에서 정렬 raw 값과 무관하게
     * [constrainTransform] 의 세로 중앙 안전 수렴값 `(cumulativeH − viewportH)/2` 로 강제
     * 수렴한다(방침 10). 이 leg 와 ④ 가 함께 "구현이 [constrainTransform] 을 실제로 경유하는가"
     * 를 판별한다 — no-op 구현은 raw(0) 를 그대로 반환해 이 leg 에서 GREEN 이 아니다. 1페이지
     * 문서는 cumulative == firstPage 라 리터럴이 D8 이전과 bit-동일하다(우연 — §2.2.4 1페이지
     * 불변). 오라클을 [computeFirstPageContentHeightPx] 재호출로 만들면 D8 이후 그 호출은
     * 프로덕션 수렴 산식(cumulative 입력)의 replica 가 아니므로 리터럴 단독 단언으로 고정한다.
     */
    @Test
    fun `computeBringIntoViewTransform converges to vertical center fallback for single page degenerate band`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 3000)
        val expectedOffsetY = -564.567f

        val result = viewportManager.computeBringIntoViewTransform(
            document = document,
            pageId = document.pages[0].id,
            rectPageLocal = bandPx(0f, 20f),
            currentTransform = TransformState(scale = 1f, offsetX = 0f, offsetY = 500f),
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kotlin.math.abs(result.offsetY - expectedOffsetY)).isLessThan(0.01f)
    }

    /**
     * ⑬ 사각지대 (b) — 2페이지 문서 + scale 0.5 degeneracy band
     * (`viewportH ≤ cumulative < viewportH/scale`) 에서도 [constrainTransform] 의 세로 중앙
     * 안전 수렴값 `(cumulativeH − viewportH)/2` 로 강제 수렴한다 — 두 leg 상수가 갈린다
     * (370.87 vs −564.57): 수렴값이 문서 높이(cumulative)에 의존함을 판별한다.
     */
    @Test
    fun `computeBringIntoViewTransform converges to vertical center fallback for two page scale half degenerate band`() {
        val document = buildTwoPagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 3000)
        val expectedOffsetY = 370.8661f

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
     * 가시(viewportH 6000, cumulative 5612.598 < 6000) 조건에서 봉인한다. 두 산출점이 같은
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
            scrollOffsetY = 0f,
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
            scrollOffsetY = 0f,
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
            scrollOffsetY = 0f,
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
    // contentPixelToPageLocalEMU hit-test (T10 — 양축 정합, R1)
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
    fun `contentPixelToPageLocalEMU recovers page-local EMU across scale with center pivot supply`() {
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

            val hit = viewportManager.contentPixelToPageLocalEMU(
                document = document,
                contentX = screenX,
                contentY = screenY,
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
    fun `contentPixelToPageLocalEMU zero-pivot supply mismatches forward at non-unit scale (R1 negative oracle)`() {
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
        val correct = viewportManager.contentPixelToPageLocalEMU(
            document = document,
            contentX = screenX,
            contentY = screenY,
            dpi = dpi,
            transformStateProvider = { state },
            transformOriginScreenXProvider = { px },
            transformOriginScreenYProvider = { py }
        )
        // 잘못된 0 pivot 공급: 타겟에서 벗어남.
        val wrong = viewportManager.contentPixelToPageLocalEMU(
            document = document,
            contentX = screenX,
            contentY = screenY,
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
    //   가시 폭 = 1000 / scale. 최대 폭 W 가 가시 폭 이상이면 offsetX 범위 =
    //   [500·(1−scale)/scale, W − (1000 − 500·(1−scale))/scale] — scale 0.25 에서 [1500, W − 2500],
    //   scale 1 에서 [0, W − 1000]. W 가 가시 폭보다 작으면 중앙값 (W − 1000)/2 로 수렴.
    //   보정량 = (새 W − 직전 W)/2 를 offsetX 에 먼저 더한 뒤 위 범위로 clamp.

    /**
     * 확대 상태(scale 0.25) 에서 최대 폭 6000 → 8000: 옛 중앙값 2500 이 새 중앙값 3500 으로 이동한다.
     * 보정 없이 clamp 만 하면 2500 이 새 범위 [1500, 5500] 안이라 그대로 남는다(대조).
     */
    @Test
    fun `constrainTransformKeepingCenterAxis moves old center to new center when max width grows while zoomed`() {
        val document = buildDocumentOfSizes(pxPageSize(8_000, 900), pxPageSize(2_000, 900))
        val viewportSize = IntSize(width = 1000, height = 1200)
        val input = TransformState(scale = 0.25f, offsetX = 2_500f, offsetY = 0f)

        val kept = viewportManager.constrainTransformKeepingCenterAxis(
            document = document,
            transformState = input,
            previousContentWidthPx = 6_000f,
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
     * 중앙 수렴 구간(scale 1, W 800 < 가시 폭 1000 — offsetX −100)에서 pan 구간(W 1400)으로 전이:
     * 옛 중앙값 −100 이 보정 +300 으로 새 중앙값 200 에 도달한다. 보정 없이 clamp 만 하면 범위
     * [0, 400] 의 하한 0 에 붙는다(대조).
     */
    @Test
    fun `constrainTransformKeepingCenterAxis carries center across regime transition when max width grows`() {
        val document = buildDocumentOfSizes(pxPageSize(1_400, 900))
        val viewportSize = IntSize(width = 1000, height = 1200)
        val input = TransformState(scale = 1f, offsetX = -100f, offsetY = 0f)

        val kept = viewportManager.constrainTransformKeepingCenterAxis(
            document = document,
            transformState = input,
            previousContentWidthPx = 800f,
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
        assertThat(clampOnly.offsetX).isWithin(0.01f).of(0f)
    }

    /**
     * 최대 폭 축소(6000 → 4400, scale 0.25, offsetX 3500 = 옛 범위 상한): 보정 −800 으로 2700 이
     * 되지만 새 범위 [1500, 1900] 의 상한 1900 으로 묶인다 — clamp 만 한 결과와 같다(축소로 범위가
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
            previousContentWidthPx = 6_000f,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )
        val clampOnly = viewportManager.constrainTransform(
            document = document,
            transformState = input,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(kept.offsetX).isWithin(0.01f).of(1_900f)
        assertThat(clampOnly.offsetX).isWithin(0.01f).of(1_900f)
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
            previousContentWidthPx = unchangedWidthPx,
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
            previousContentWidthPx = 6_000f,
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
     * A4 portrait 3 PermanentPage Document 빌드 helper — T5(DOCUNOTE-228) 3+페이지 clamp 커버리지
     * 보강 전용([buildTwoPagePortraitA4Document] 동형, 페이지 수만 3).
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
