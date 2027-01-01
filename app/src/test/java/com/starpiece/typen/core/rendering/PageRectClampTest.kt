package com.starpiece.typen.core.rendering

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Px
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.starpiece.typen.viewport.ScreenPxProvider

/**
 * [PointEMU.clampTo] 산출점(domain `PointEMU` 멤버 — 화면 역변환의 page-local 사상 5단계와 도형 그리기 끝점이
 * 공유한다) 자체를 대상으로 하는 동치 하네스 — A5 사각형 `[0, 5,328,000] × [0, 7,560,000]` 위 4 leg(우측·하단·
 * 좌상단·경계 항등) + `ViewportManagerImpl` 결합 leg 1건(X 하한, 기존 [ViewportManagerPageExtentTest] ⓒ leg 가
 * X 상한을 봉인하므로 여기서는 기존 가드가 관측하지 않던 축만 추가한다).
 *
 * RED 가 없는 것이 정직하다 — 화면 역변환 안의 `coerceIn` 산식을 값 동치로 helper 에 모은 것뿐이며, 화면 역변환에
 * `coerceIn(0L, page` 형태가 0건인 구조 확인이 helper 경유를 봉인한다.
 */
@RunWith(RobolectricTestRunner::class)
class PageRectClampTest : BaseTest() {

    private val pageRect = RectEMU(left = Emu(0L), top = Emu(0L), right = Emu(5_328_000L), bottom = Emu(7_560_000L))

    @Test
    fun clampTo_clampsRightOnly_whenXExceedsRightAndYInBound() {
        val result = PointEMU(Emu(6_350_000L), Emu(5_080_000L)).clampTo(pageRect)

        assertThat(result).isEqualTo(PointEMU(Emu(5_328_000L), Emu(5_080_000L)))
    }

    @Test
    fun clampTo_clampsBottomOnly_whenYExceedsBottomAndXInBound() {
        val result = PointEMU(Emu(3_810_000L), Emu(10_160_000L)).clampTo(pageRect)

        assertThat(result).isEqualTo(PointEMU(Emu(3_810_000L), Emu(7_560_000L)))
    }

    @Test
    fun clampTo_clampsBothToOrigin_whenBothBelowLeftAndTop() {
        val result = PointEMU(Emu(-100L), Emu(-2_480_000L)).clampTo(pageRect)

        assertThat(result).isEqualTo(PointEMU(Emu(0L), Emu(0L)))
    }

    @Test
    fun clampTo_isIdentity_atBottomRightBoundary() {
        val boundary = PointEMU(Emu(5_328_000L), Emu(7_560_000L))

        val result = boundary.clampTo(pageRect)

        assertThat(result).isEqualTo(boundary)
    }

    /**
     * X 하한 — 기존 `ViewportManagerPageExtentTest.screenPixelToPageLocalEMU_clampsOnlyOnNarrowerPageBand_andRoundTrips`
     * ⓒ leg 는 X 상한(`7,560,000`)만 봉인한다. 음수 content 좌표가 page-local `0` 으로
     * clamp 되는지는 그 가드가 관측하지 않던 축이라 여기서 추가한다.
     */
    @Test
    fun screenPixelToPageLocalEMU_clampsXToZero_whenContentXNegative() {
        val document = buildSinglePageA5Document()
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val identityState = { TransformState.IDENTITY }
        val zeroPivot = ScreenPxProvider { Px(0f) }

        val hit = viewportManager.screenPixelToPageLocalEMU(
            document = document,
            screenX = Px(-50f),
            screenY = Px(500f),
            dpi = Px.DEFAULT_DPI,
            transformStateProvider = identityState,
            transformOriginScreenXProvider = zeroPivot,
            transformOriginScreenYProvider = zeroPivot
        )

        assertThat(hit).isNotNull()
        assertThat(hit!!.point.x).isEqualTo(Emu(0L))
    }

    private fun buildSinglePageA5Document(): Document {
        val run = Run(id = RunId.generate(), text = "", format = TextFormat())
        val paragraph = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(run))
        val flow = TextFlow(paragraphs = listOf(paragraph))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize(widthEmu = Emu(5_328_000L), heightEmu = Emu(7_560_000L)),
                margins = PageMargins.DEFAULT_40MM
            ),
            overlays = emptyList(),
            flow = flow,
            ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
    }
}
