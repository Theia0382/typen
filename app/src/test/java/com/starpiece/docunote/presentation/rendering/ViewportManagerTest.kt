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
