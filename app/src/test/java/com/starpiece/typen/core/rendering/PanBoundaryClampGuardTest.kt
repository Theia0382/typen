package com.starpiece.typen.core.rendering

import com.starpiece.typen.document.Emu
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Px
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
import org.robolectric.annotation.Config

/**
 * pan 경계 — 주축은 "화면 중앙의 content 좌표가 문서 주축 범위 `[0, C]` 안"(page 가장자리가 화면
 * 중앙까지 · 배율 무관), 교차축은 `scale · W + 2·m ≤ V` 이면 중앙 수렴, 아니면 끝단에 화면 여유
 * `m = 0.12 · V` 만큼 회색이 보이는 데까지.
 *
 * fixture: dpi 254 (1mm = 10 px), viewport 2000×1500 (pivot (1000, 750)), 교차축 여유는 가로 240 px ·
 * 세로 180 px. 리터럴은 각 테스트 KDoc 의 산식으로 손으로 유도했다.
 *
 * - 대형 페이지 끝단 — 1,500mm 정사각을 최대 줌아웃하고 끝까지 밀었을 때 회색이 보이는지를 주축 ·
 *   교차축 두 가드가 가른다(page 변을 화면 변에 붙이는 경계라면 회색 0 px).
 * - 확대한 짧은 문서(문서 높이 < 화면 높이, 배율 > 1)가 주축으로 움직이는지를 주축 가드가 가른다.
 * - 교차축 수렴 경계(맞춤 배율 근방)는 수렴 · pan 두 갈래 leg 로 봉인한다.
 * - 각 가드는 대조 leg(두 경계 모두의 안)를 끝단 leg 보다 먼저 단언한다 — 끝단 leg 가 실패할 때 대조
 *   leg 의 통과가 같은 실행에서 함께 관측된다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class PanBoundaryClampGuardTest : BaseTest() {

    private val dpi = 254f
    private val viewportSize = IntSize(width = 2000, height = 1500)

    private val vertical = ViewportManagerImpl(PageFlowAxis.VERTICAL)
    private val horizontal = ViewportManagerImpl(PageFlowAxis.HORIZONTAL)

    private val square1500 = PageSize(widthEmu = Emu(54_000_000L), heightEmu = Emu(54_000_000L)) // 15000×15000 px
    private val a4Portrait = PageSize(widthEmu = Emu(7_560_000L), heightEmu = Emu(10_692_000L)) // 2100×2970 px
    private val a5Landscape = PageSize(widthEmu = Emu(7_560_000L), heightEmu = Emu(5_328_000L)) // 2100×1480 px

    /**
     * 주축 끝단 — 상하, 1,500mm 정사각 1장, 배율 0.25, offsetY 20000 요청 → 15000 − 750 = 14250
     * (화면 중앙 = 문서 끝, page 아래 변이 화면 중앙). page 변을 화면 변에 붙이는 경계라면
     * `15000 − (1500 − 750·0.75)/0.25 = 11250`(회색 0 px)에서 멈춘다 — 이 가드가 가르는 값이다.
     * 대조 leg: offsetY 5000 은 두 경계 모두의 안이라 그대로.
     */
    @Test
    fun mainAxisEnd_letsPageEdgeReachScreenCenter() {
        val doc = buildDocument(square1500)

        val inside = vertical.constrainTransform(doc, TransformState(scale = 0.25f, offsetX = Px(5000f), offsetY = Px(5000f)), viewportSize, dpi)
        assertThat(inside.offsetY.value).isWithin(TOL).of(5000f)

        val pushed = vertical.constrainTransform(doc, TransformState(scale = 0.25f, offsetX = Px(5000f), offsetY = Px(20_000f)), viewportSize, dpi)
        assertThat(pushed.offsetY.value).isWithin(TOL).of(14_250f)
    }

    /**
     * 교차축 끝단 — 같은 fixture, offsetX 20000 요청 → `15000 − (2000 − 1000·0.75)/0.25 + 240/0.25 = 10960`
     * (화면 오른쪽에 회색 240 px). 여유 없이 page 변을 화면 변에 붙이는 경계라면 10000(회색 0 px).
     * 대조 leg: offsetX 5000 은 그대로.
     */
    @Test
    fun crossAxisEnd_showsMarginOfGray() {
        val doc = buildDocument(square1500)

        val inside = vertical.constrainTransform(doc, TransformState(scale = 0.25f, offsetX = Px(5000f), offsetY = Px(5000f)), viewportSize, dpi)
        assertThat(inside.offsetX.value).isWithin(TOL).of(5000f)

        val pushed = vertical.constrainTransform(doc, TransformState(scale = 0.25f, offsetX = Px(20_000f), offsetY = Px(5000f)), viewportSize, dpi)
        assertThat(pushed.offsetX.value).isWithin(TOL).of(10_960f)
    }

    /**
     * 교차축 수렴 경계 — 좌우 A4 세로 5장(교차축 = 높이 2970). 수렴 조건 `s·2970 + 360 ≤ 1500` 의 임계는
     * s = 0.383838…
     * - s = 0.38: 어떤 요청이든 (2970 − 1500)/2 = 735
     * - s = 0.39: 밴드 `[750·0.61/0.39 − 180/0.39, 2970 − (1500 − 750·0.61)/0.39 + 180/0.39]`
     *   = [711.5385, 758.4615] — 요청 0 → 711.5385, 요청 2000 → 758.4615
     * 여유 없는 수렴 판정(`s·W < V`, 1158.3 < 1500)이나 맞춤 여백 파생 여유 4%(`1158.3 + 120 ≤ 1500`)라면 s = 0.39
     * 에서도 735 고정이다 — s = 0.39 leg 가 가르는 값이다.
     */
    @Test
    fun crossAxisConvergence_boundaryAroundFit() {
        val doc = buildDocument(a4Portrait, a4Portrait, a4Portrait, a4Portrait, a4Portrait)

        for (request in listOf(0f, 2000f)) {
            val converged = horizontal.constrainTransform(doc, TransformState(scale = 0.38f, offsetX = Px(3000f), offsetY = Px(request)), viewportSize, dpi)
            assertThat(converged.offsetY.value).isWithin(TOL).of(735f)
        }
        val low = horizontal.constrainTransform(doc, TransformState(scale = 0.39f, offsetX = Px(3000f), offsetY = Px(0f)), viewportSize, dpi)
        assertThat(low.offsetY.value).isWithin(TOL).of(711.5385f)
        val high = horizontal.constrainTransform(doc, TransformState(scale = 0.39f, offsetX = Px(3000f), offsetY = Px(2000f)), viewportSize, dpi)
        assertThat(high.offsetY.value).isWithin(TOL).of(758.4615f)
    }

    /**
     * 교차축 수렴 — 상하 거울: A4 세로 1장(교차축 = 폭 2100), 수렴 임계 s ≤ (2000 − 480)/2100 = 0.7238…
     * s = 0.72 에서 요청 −500 · 900 모두 (2100 − 2000)/2 = 50.
     */
    @Test
    fun crossAxisConvergence_verticalMirror() {
        val doc = buildDocument(a4Portrait)

        for (request in listOf(-500f, 900f)) {
            val converged = vertical.constrainTransform(doc, TransformState(scale = 0.72f, offsetX = Px(request), offsetY = Px(0f)), viewportSize, dpi)
            assertThat(converged.offsetX.value).isWithin(TOL).of(50f)
        }
    }

    /**
     * 확대한 짧은 문서 — 상하 A5 가로 1장(높이 1480 < 화면 1500), 배율 2: 주축 밴드 [−750, 1480 − 750 = 730]
     * 안에서 움직인다. offsetY 500 요청 → 500. 배율과 무관한 `C < V` 판정으로 문서 중앙에 고정하는
     * 규칙이라면 (1480 − 1500)/2 = −10 에서 움직이지 않는다 — 이 가드가 가르는 값이다. 대조 leg: −10
     * 요청은 두 규칙 모두 −10. 추가 leg: 900 → 730.
     */
    @Test
    fun zoomedShortDocument_pansOnMainAxis() {
        val doc = buildDocument(a5Landscape)

        val center = vertical.constrainTransform(doc, TransformState(scale = 2f, offsetX = Px(0f), offsetY = Px(-10f)), viewportSize, dpi)
        assertThat(center.offsetY.value).isWithin(TOL).of(-10f)

        val moved = vertical.constrainTransform(doc, TransformState(scale = 2f, offsetX = Px(0f), offsetY = Px(500f)), viewportSize, dpi)
        assertThat(moved.offsetY.value).isWithin(TOL).of(500f)

        val end = vertical.constrainTransform(doc, TransformState(scale = 2f, offsetX = Px(0f), offsetY = Px(900f)), viewportSize, dpi)
        assertThat(end.offsetY.value).isWithin(TOL).of(730f)
    }

    private fun buildDocument(vararg sizes: PageSize): Document {
        val pages = sizes.map { size ->
            val run = Run(id = RunId.generate(), text = "", format = TextFormat())
            val paragraph = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(run))
            PermanentPage(
                id = PageId.generate(),
                pageSettings = PageSettings(pageSize = size, margins = PageMargins.DEFAULT_40MM),
                overlays = emptyList(),
                flow = TextFlow(paragraphs = listOf(paragraph)),
                ephemeralPageIds = emptyList()
            )
        }
        return Document(id = DocumentId.generate(), pages = pages, metadata = null)
    }

    private companion object {
        const val TOL = 1e-3f
    }
}
