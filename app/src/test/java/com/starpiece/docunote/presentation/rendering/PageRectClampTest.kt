package com.starpiece.docunote.presentation.rendering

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
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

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

    private val pageRect = RectEMU(left = 0L, top = 0L, right = 5_328_000L, bottom = 7_560_000L)

    @Test
    fun clampTo_clampsRightOnly_whenXExceedsRightAndYInBound() {
        val result = PointEMU(6_350_000L, 5_080_000L).clampTo(pageRect)

        assertThat(result).isEqualTo(PointEMU(5_328_000L, 5_080_000L))
    }

    @Test
    fun clampTo_clampsBottomOnly_whenYExceedsBottomAndXInBound() {
        val result = PointEMU(3_810_000L, 10_160_000L).clampTo(pageRect)

        assertThat(result).isEqualTo(PointEMU(3_810_000L, 7_560_000L))
    }

    @Test
    fun clampTo_clampsBothToOrigin_whenBothBelowLeftAndTop() {
        val result = PointEMU(-100L, -2_480_000L).clampTo(pageRect)

        assertThat(result).isEqualTo(PointEMU(0L, 0L))
    }

    @Test
    fun clampTo_isIdentity_atBottomRightBoundary() {
        val boundary = PointEMU(5_328_000L, 7_560_000L)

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
        val zeroPivot = { 0f }

        val hit = viewportManager.screenPixelToPageLocalEMU(
            document = document,
            screenX = -50f,
            screenY = 500f,
            dpi = CoordinateSystem.DEFAULT_DPI,
            transformStateProvider = identityState,
            transformOriginScreenXProvider = zeroPivot,
            transformOriginScreenYProvider = zeroPivot
        )

        assertThat(hit).isNotNull()
        assertThat(hit!!.point.x).isEqualTo(0L)
    }

    private fun buildSinglePageA5Document(): Document {
        val run = Run(id = RunId.generate(), text = "", format = SimpleTextFormat().toTextFormat())
        val paragraph = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(run))
        val flow = TextFlow(paragraphs = listOf(paragraph))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize(widthEmu = 5_328_000L, heightEmu = 7_560_000L),
                margins = PageMargins.DEFAULT_40MM
            ),
            overlays = emptyList(),
            flow = flow,
            ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
    }
}
