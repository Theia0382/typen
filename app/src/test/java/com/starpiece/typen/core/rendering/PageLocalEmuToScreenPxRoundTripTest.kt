package com.starpiece.typen.core.rendering

import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.viewport.TransformState
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.Px
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testImage

/**
 * TC-2 — `pageLocalEmuToScreenPx`(N3) + `TransformState.contentToScreen` pivot overload(N4)
 * round-trip 검증.
 *
 * forward(`pageLocalEmuToScreenPx`) ∘ inverse(`screenPixelToPageLocalEMU`) == identity 임을
 * **strict-interior anchor**(`0 < x < pageWidthEmu`, `0 < y < pageHeightEmu`)에서 봉인한다.
 * boundary/exterior anchor 는 inverse 의 page-bound clamp(ViewportManager.kt) 정의역 외이므로
 * 제외한다.
 *
 * **replica 금지**: forward 산식을 테스트에서 재유도하지 않는다. 역함수 합성 round-trip(원
 * anchor 복원) + 동일 viewportSize·동일 pivot(`ViewportPivot.center(viewportSize)`) 공유로만
 * 검증한다.
 */
@RunWith(RobolectricTestRunner::class)
class PageLocalEmuToScreenPxRoundTripTest : BaseTest() {

    private lateinit var viewportManager: ViewportManagerImpl

    private val dpi = Px.DEFAULT_DPI

    @Before
    fun setup() {
        viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
    }

    // ==============================
    // TC-2 — forward ∘ inverse round-trip
    // ==============================

    /**
     * scale = 1.0 (pivot 항 0) — strict-interior anchor 가 forward → screen px → inverse 로
     * 원 anchor 복원.
     */
    @Test
    fun `pageLocalEmuToScreenPx round-trips strict-interior anchor at scale 1`() {
        assertRoundTrip(scale = 1.0f, anchor = PointEMU(Emu(2_000_000L), Emu(4_000_000L)))
    }

    /**
     * scale != 1.0 (pivot 활성) — pivot-aware forward(N4) 가 inverse pivot 과 동일 pivot 을
     * 공유하므로 round-trip 정합.
     */
    @Test
    fun `pageLocalEmuToScreenPx round-trips strict-interior anchor at scale below 1 with active pivot`() {
        assertRoundTrip(scale = 0.42f, anchor = PointEMU(Emu(2_000_000L), Emu(4_000_000L)))
    }

    @Test
    fun `pageLocalEmuToScreenPx round-trips strict-interior anchor at scale above 1 with active pivot`() {
        assertRoundTrip(scale = 2.0f, anchor = PointEMU(Emu(3_000_000L), Emu(6_000_000L)))
    }

    /**
     * 멀티페이지 — owner page 가 두 번째 page 일 때 cumulativeTop 가산이 inverse 의 cumulative
     * 차감과 대칭임을 round-trip 으로 봉인.
     */
    @Test
    fun `pageLocalEmuToScreenPx round-trips anchor on second page (cumulativeTop symmetry)`() {
        val firstId = ElementId.generate()
        val secondId = ElementId.generate()
        val document = twoPageDocumentWithOverlays(firstId, secondId)

        val viewportSize = IntSize(width = 2330, height = 1494)
        val pivot = ViewportPivot.center(viewportSize)
        val state = TransformState(scale = 0.5f, offsetX = Px(-7.52f), offsetY = Px(890.01f))
        val anchor = PointEMU(Emu(2_000_000L), Emu(4_000_000L))

        val screen = viewportManager.pageLocalEmuToScreenPx(
            document = document,
            elementId = secondId,
            anchor = anchor,
            dpi = dpi,
            transformStateProvider = { state },
            transformOriginScreenXProvider = { Px(pivot.x) },
            transformOriginScreenYProvider = { Px(pivot.y) }
        )
        assertThat(screen).isNotNull()

        val recovered = viewportManager.screenPixelToPageLocalEMU(
            document = document,
            screenX = Px(screen!!.x),
            screenY = Px(screen.y),
            dpi = dpi,
            transformStateProvider = { state },
            transformOriginScreenXProvider = { Px(pivot.x) },
            transformOriginScreenYProvider = { Px(pivot.y) }
        )
        assertThat(recovered).isNotNull()
        assertThat(recovered!!.pageId).isEqualTo(document.pages[1].id)
        val tol = (6000f / state.scale).toLong()
        assertThat(kotlin.math.abs((recovered.point.x - anchor.x).value)).isAtMost(tol)
        assertThat(kotlin.math.abs((recovered.point.y - anchor.y).value)).isAtMost(tol)
    }

    /**
     * owner page 미발견 (elementId 가 Document 의 어느 overlay 에도 없음) → null.
     */
    @Test
    fun `pageLocalEmuToScreenPx returns null when element has no owner page`() {
        val elementId = ElementId.generate()
        val document = singlePageDocumentWithOverlay(elementId)
        val viewportSize = IntSize(width = 2330, height = 1494)
        val pivot = ViewportPivot.center(viewportSize)

        val result = viewportManager.pageLocalEmuToScreenPx(
            document = document,
            elementId = ElementId.generate(), // 미존재 id
            anchor = PointEMU(Emu(1_000_000L), Emu(1_000_000L)),
            dpi = dpi,
            transformStateProvider = { TransformState.IDENTITY },
            transformOriginScreenXProvider = { Px(pivot.x) },
            transformOriginScreenYProvider = { Px(pivot.y) }
        )

        assertThat(result).isNull()
    }

    /**
     * 빈 Document.pages → null.
     */
    @Test
    fun `pageLocalEmuToScreenPx returns null for empty document`() {
        val emptyDocument = Document(
            id = DocumentId.generate(),
            pages = emptyList(),
            metadata = null
        )

        val result = viewportManager.pageLocalEmuToScreenPx(
            document = emptyDocument,
            elementId = ElementId.generate(),
            anchor = PointEMU(Emu(1_000_000L), Emu(1_000_000L)),
            dpi = dpi
        )

        assertThat(result).isNull()
    }

    // ==============================
    // T-P3 — pageId 키 overload (수치 리터럴 + inverse round-trip + elementId 동치)
    // ==============================

    /**
     * `pageLocalEmuToScreenPx(pageId)` forward 결과를 수치 리터럴로 고정한다 — 프로덕션 forward
     * 산식(`ViewportManager.kt` 의 cumulativeTop 가산 + `contentToScreen`)을 테스트에서 재유도하지
     * 않고, dpi 160 · A4 세로 2페이지 · `scale = 1f` · `offset = 0` 전제 하에서 페이지2 anchor의
     * 기대 화면 좌표를 상수로 미리 계산해 박아 둔다. dpi 전제는 [dpi] 값 자체를 단정해 봉인한다.
     * pivot 무관성(`scale = 1f` 이므로 pivot 항이 소거된다)은 서로 다른 두 pivot((0,0) 과
     * (1165,747))으로 동일 anchor 를 호출해 같은 [Offset] 이 나옴을 직접 관측해 봉인한다 —
     * 서술만으로 남겨두지 않는다.
     */
    @Test
    fun `pageLocalEmuToScreenPx pageId overload matches fixed literal for page2 anchor`() {
        assertThat(dpi).isEqualTo(160f)

        val document = twoPagePlainDocument()
        val secondPageId = document.pages[1].id
        val state = TransformState(scale = 1.0f, offsetX = Px(0f), offsetY = Px(0f))
        val anchor = PointEMU(Emu(2_000_000L), Emu(4_000_000L))

        val screen = viewportManager.pageLocalEmuToScreenPx(
            document = document,
            pageId = secondPageId,
            anchor = anchor,
            dpi = dpi,
            transformStateProvider = { state },
            transformOriginScreenXProvider = { Px(1165f) },
            transformOriginScreenYProvider = { Px(747f) }
        )

        assertThat(screen).isNotNull()
        // 리터럴 산출: cumulativeTop = toPx(A4 heightEmu 10_692_000, 160) ≈ 1870.86609px
        // (page1 높이) + 페이지 사이 간격 54,000 / 5,715 = 9.448819px = 1880.31491px, localPixelX = toPx(2_000_000, 160) ≈ 349.95624px,
        // localPixelY = toPx(4_000_000, 160) ≈ 699.91248px. scale=1·offset=0 이라
        // screenX = localPixelX, screenY = localPixelY + cumulativeTop.
        assertThat(screen!!.x).isWithin(0.01f).of(349.95624f)
        assertThat(screen.y).isWithin(0.01f).of(2570.77856f + 9.448819f)

        // pivot 무관성 관측 — scale=1f 하에서 pivot 을 (0,0) 으로 바꿔도 같은 결과가 나와야 한다.
        val screenWithZeroPivot = viewportManager.pageLocalEmuToScreenPx(
            document = document,
            pageId = secondPageId,
            anchor = anchor,
            dpi = dpi,
            transformStateProvider = { state },
            transformOriginScreenXProvider = { Px(0f) },
            transformOriginScreenYProvider = { Px(0f) }
        )
        assertThat(screenWithZeroPivot).isNotNull()
        assertThat(screenWithZeroPivot!!.x).isEqualTo(screen.x)
        assertThat(screenWithZeroPivot.y).isEqualTo(screen.y)
    }

    /**
     * pageId overload 의 forward 결과를 inverse(`screenPixelToPageLocalEMU`)로 되돌려 동일
     * pageId·anchor 를 복원한다 (round-trip, elementId 버전 기존 케이스와 동일 tolerance 정책).
     */
    @Test
    fun `pageLocalEmuToScreenPx pageId overload round-trips via inverse`() {
        val document = twoPagePlainDocument()
        val secondPageId = document.pages[1].id
        val viewportSize = IntSize(width = 2330, height = 1494)
        val pivot = ViewportPivot.center(viewportSize)
        val state = TransformState(scale = 0.5f, offsetX = Px(-7.52f), offsetY = Px(890.01f))
        val anchor = PointEMU(Emu(2_000_000L), Emu(4_000_000L))

        val screen = viewportManager.pageLocalEmuToScreenPx(
            document = document,
            pageId = secondPageId,
            anchor = anchor,
            dpi = dpi,
            transformStateProvider = { state },
            transformOriginScreenXProvider = { Px(pivot.x) },
            transformOriginScreenYProvider = { Px(pivot.y) }
        )
        assertThat(screen).isNotNull()

        val recovered = viewportManager.screenPixelToPageLocalEMU(
            document = document,
            screenX = Px(screen!!.x),
            screenY = Px(screen.y),
            dpi = dpi,
            transformStateProvider = { state },
            transformOriginScreenXProvider = { Px(pivot.x) },
            transformOriginScreenYProvider = { Px(pivot.y) }
        )
        assertThat(recovered).isNotNull()
        assertThat(recovered!!.pageId).isEqualTo(secondPageId)
        val tol = (6000f / state.scale).toLong()
        assertThat(kotlin.math.abs((recovered.point.x - anchor.x).value)).isAtMost(tol)
        assertThat(kotlin.math.abs((recovered.point.y - anchor.y).value)).isAtMost(tol)
    }

    /**
     * elementId overload 는 owner page 를 lookup 한 뒤 pageId overload 에 위임하므로, owner가
     * 소속된 page 의 pageId 를 직접 넘긴 호출과 동일한 [Offset] 을 산출해야 한다 (동치 — 위임
     * 추출이 값을 바꾸지 않았음을 봉인).
     */
    @Test
    fun `pageLocalEmuToScreenPx elementId overload equals pageId overload for owner page`() {
        val firstId = ElementId.generate()
        val secondId = ElementId.generate()
        val document = twoPageDocumentWithOverlays(firstId, secondId)
        val secondPageId = document.pages[1].id
        val viewportSize = IntSize(width = 2330, height = 1494)
        val pivot = ViewportPivot.center(viewportSize)
        val state = TransformState(scale = 0.5f, offsetX = Px(-7.52f), offsetY = Px(890.01f))
        val anchor = PointEMU(Emu(2_000_000L), Emu(4_000_000L))

        val viaElementId = viewportManager.pageLocalEmuToScreenPx(
            document = document,
            elementId = secondId,
            anchor = anchor,
            dpi = dpi,
            transformStateProvider = { state },
            transformOriginScreenXProvider = { Px(pivot.x) },
            transformOriginScreenYProvider = { Px(pivot.y) }
        )
        val viaPageId = viewportManager.pageLocalEmuToScreenPx(
            document = document,
            pageId = secondPageId,
            anchor = anchor,
            dpi = dpi,
            transformStateProvider = { state },
            transformOriginScreenXProvider = { Px(pivot.x) },
            transformOriginScreenYProvider = { Px(pivot.y) }
        )

        assertThat(viaElementId).isNotNull()
        assertThat(viaPageId).isNotNull()
        assertThat(viaElementId!!.x).isEqualTo(viaPageId!!.x)
        assertThat(viaElementId.y).isEqualTo(viaPageId.y)
    }

    /**
     * [pageId] 가 [Document.pages] 에 없으면 null (owner lookup 을 거치지 않는 key overload 고유
     * 미발견 계약).
     */
    @Test
    fun `pageLocalEmuToScreenPx pageId overload returns null when pageId not in document`() {
        val document = twoPagePlainDocument()

        val result = viewportManager.pageLocalEmuToScreenPx(
            document = document,
            pageId = PageId.generate(),
            anchor = PointEMU(Emu(1_000_000L), Emu(1_000_000L)),
            dpi = dpi
        )

        assertThat(result).isNull()
    }

    // ==============================
    // Helpers
    // ==============================

    /**
     * 단일 page strict-interior anchor round-trip 단정.
     */
    private fun assertRoundTrip(scale: Float, anchor: PointEMU) {
        val elementId = ElementId.generate()
        val document = singlePageDocumentWithOverlay(elementId)

        // page 내부 strict-interior 전제 봉인 (inverse clamp 정의역 외 배제).
        val pageSize = document.pages.first().pageSettings.pageSize
        assertThat(anchor.x.value).isGreaterThan(0L)
        assertThat(anchor.x.value).isLessThan(pageSize.widthEmu.value)
        assertThat(anchor.y.value).isGreaterThan(0L)
        assertThat(anchor.y.value).isLessThan(pageSize.heightEmu.value)

        val viewportSize = IntSize(width = 2330, height = 1494)
        val pivot = ViewportPivot.center(viewportSize)
        val state = TransformState(scale = scale, offsetX = Px(-7.52f), offsetY = Px(890.01f))

        val screen = viewportManager.pageLocalEmuToScreenPx(
            document = document,
            elementId = elementId,
            anchor = anchor,
            dpi = dpi,
            transformStateProvider = { state },
            transformOriginScreenXProvider = { Px(pivot.x) },
            transformOriginScreenYProvider = { Px(pivot.y) }
        )
        assertThat(screen).isNotNull()

        val recovered = viewportManager.screenPixelToPageLocalEMU(
            document = document,
            screenX = Px(screen!!.x),
            screenY = Px(screen.y),
            dpi = dpi,
            transformStateProvider = { state },
            transformOriginScreenXProvider = { Px(pivot.x) },
            transformOriginScreenYProvider = { Px(pivot.y) }
        )
        assertThat(recovered).isNotNull()
        assertThat(recovered!!.pageId).isEqualTo(document.pages.first().id)

        // Px.toEmu 버림 + Float round-trip 허용 오차 (저배율일수록 확대 — scale 의존 tolerance).
        val tol = (6000f / scale).toLong()
        assertThat(kotlin.math.abs((recovered.point.x - anchor.x).value)).isAtMost(tol)
        assertThat(kotlin.math.abs((recovered.point.y - anchor.y).value)).isAtMost(tol)
    }

    private fun imageOverlay(id: ElementId): ImageElement =
        testImage(
            id = id,
            bounds = RectEMU(Emu(0L), Emu(0L), Emu(1_000_000L), Emu(1_000_000L)),
            zOrder = 0,
            media = testMedia("media/img-test.png"),
            mimeType = "image/png",
            transform = ElementTransform.IDENTITY
        )

    private fun singlePageDocumentWithOverlay(elementId: ElementId): Document {
        val page = a4Page(PageId.generate(), listOf(imageOverlay(elementId)))
        return Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )
    }

    /** overlay 없는 A4 세로 2페이지 문서 — pageId 키 overload 는 owner element 를 요구하지 않는다. */
    private fun twoPagePlainDocument(): Document {
        val first = a4Page(PageId.generate(), emptyList())
        val second = a4Page(PageId.generate(), emptyList())
        return Document(
            id = DocumentId.generate(),
            pages = listOf(first, second),
            metadata = null
        )
    }

    private fun twoPageDocumentWithOverlays(firstId: ElementId, secondId: ElementId): Document {
        val first = a4Page(PageId.generate(), listOf(imageOverlay(firstId)))
        val second = a4Page(PageId.generate(), listOf(imageOverlay(secondId)))
        return Document(
            id = DocumentId.generate(),
            pages = listOf(first, second),
            metadata = null
        )
    }

    private fun a4Page(pageId: PageId, overlays: List<PageElement>): PermanentPage {
        val run = Run(
            id = RunId.generate(),
            text = "",
            format = TextFormat()
        )
        val paragraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(run)
        )
        val flow = TextFlow(paragraphs = listOf(paragraph))
        return PermanentPage(
            id = pageId,
            pageSettings = PageSettings(
                pageSize = PageSize.A4,
                margins = PageMargins.DEFAULT_40MM
            ),
            overlays = overlays,
            flow = flow,
            ephemeralPageIds = emptyList()
        )
    }
}
