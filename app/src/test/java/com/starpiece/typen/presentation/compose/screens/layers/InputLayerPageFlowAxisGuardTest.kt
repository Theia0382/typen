package com.starpiece.typen.presentation.compose.screens.layers

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.BaseTest
import com.starpiece.typen.domain.document.model.Document
import com.starpiece.typen.domain.document.model.DocumentId
import com.starpiece.typen.domain.document.model.PageId
import com.starpiece.typen.domain.document.model.PageSettings
import com.starpiece.typen.domain.document.model.PageSize
import com.starpiece.typen.domain.document.model.Paragraph
import com.starpiece.typen.domain.document.model.ParagraphFormat
import com.starpiece.typen.domain.document.model.ParagraphId
import com.starpiece.typen.domain.document.model.PermanentPage
import com.starpiece.typen.domain.document.model.Run
import com.starpiece.typen.domain.document.model.RunId
import com.starpiece.typen.domain.document.model.TextFlow
import com.starpiece.typen.domain.document.model.TextFormat
import com.starpiece.typen.domain.layout.PageFlowAxis
import com.starpiece.typen.domain.layout.TransformState
import com.starpiece.typen.domain.layout.model.PointEMU
import com.starpiece.typen.presentation.compose.screens.input.PlacementPoint
import com.starpiece.typen.presentation.compose.screens.input.resolvePlacementMove
import com.starpiece.typen.presentation.compose.screens.input.resolvePlacementStart
import com.starpiece.typen.presentation.rendering.ViewportManagerImpl
import org.junit.Test

/**
 * 입력 계층의 축 판정 — 포인터 band(주축 누적 · 문서 밖은 가까운 끝 page)와 페이지 사각형 밖 게이트(교차축).
 *
 * 소비자 경로로 잰다: band 는 이미지 배치 끌기 [resolvePlacementMove](element 이동 재귀속과 같은 band 함수),
 * 게이트는 이미지 배치 누르기 [resolvePlacementStart](도형 그리기 · 손글씨 시작 · 텍스트 tap 과 같은 게이트).
 * resolver 는 축별 실 [ViewportManagerImpl] 이다.
 *
 * fixture: 화면 dpi 72(1 px = 12,700 EMU — Float 정확), page 1 = 360×720 px, page 2 = 720×360 px(가로),
 * page 3 = 360×720 px. 변환 IDENTITY · pivot 0 이라 입력 px 가 곧 content px. 기대 EMU 는 `px × 12,700`.
 * 이웃한 page 사이에는 주축 간격 1.5mm = 54,000 EMU(= 4.251969 px)가 있어 page k 의 주축 원점 EMU 는 간격 없는 값 +
 * k × 54,000 이다.
 * - 좌우: 주축 x 누적 [0, 360) · [364.252, 1084.252) · [1088.504, 1448.504], 교차축 최대 높이 720 에 중심축 정렬 → 원점
 *   (0, 0) · (364.252, 180) · (1088.504, 0).
 * - 상하: 주축 y 누적 [0, 720) · [724.252, 1084.252) · [1088.504, 1808.504], 교차축 최대 폭 720 → 원점 (180, 0) ·
 *   (0, 724.252) · (180, 1088.504).
 */
class InputLayerPageFlowAxisGuardTest : BaseTest() {

    private val dpi = 72f
    private val p1 = PageId.generate()
    private val p2 = PageId.generate()
    private val p3 = PageId.generate()
    private val document = Document(
        id = DocumentId.generate(),
        pages = listOf(page(p1, 360, 720), page(p2, 720, 360), page(p3, 360, 720)),
        metadata = null
    )
    private val horizontal = ViewportManagerImpl(PageFlowAxis.HORIZONTAL)
    private val vertical = ViewportManagerImpl(PageFlowAxis.VERTICAL)

    /**
     * 좌우 band — 문서 주축 시작 앞 (−50, 300) 은 첫 page(무절단 (−50, 300) px). 주축 부호가 아니라 세로 부호로
     * 끝 page 를 고르면 y 300 ≥ 0 이라 마지막 page 가 된다. 끝 뒤 (1500, 300) 은 마지막 page(주축 (1500 − 1080) ×
     * 12,700 − 2 × 54,000 = 5,226,000 EMU). 대조 leg: page 2 위 교차축 회색 (700, 100) 은 band 그대로 page 2(주축
     * (700 − 360) × 12,700 − 54,000 = 4,264,000 EMU, 교차축 −80 px).
     */
    @Test
    fun horizontalBand_usesMainAxisAndNearestEndPage() {
        assertThat(move(horizontal, -50f, 300f)).isEqualTo(PlacementPoint(p1, PointEMU(-635_000L, 3_810_000L)))
        assertThat(move(horizontal, 1_500f, 300f)).isEqualTo(PlacementPoint(p3, PointEMU(5_226_000L, 3_810_000L)))
        assertThat(move(horizontal, 700f, 100f)).isEqualTo(PlacementPoint(p2, PointEMU(4_264_000L, -1_016_000L)))
    }

    /**
     * 상하 band(봉인) — y −50 → 첫 page((300 − 180, −50) px), y 1900 → 마지막 page(x 120 px, 주축 (1900 − 1080) × 12,700 −
     * 2 × 54,000 = 10,306,000 EMU).
     */
    @Test
    fun verticalBand_usesMainAxisAndNearestEndPage() {
        assertThat(move(vertical, 300f, -50f)).isEqualTo(PlacementPoint(p1, PointEMU(1_524_000L, -635_000L)))
        assertThat(move(vertical, 300f, 1_900f)).isEqualTo(PlacementPoint(p3, PointEMU(1_524_000L, 10_306_000L)))
    }

    /**
     * 좌우 게이트 — page 2(원점 y 180, 높이 360) 위 회색 (700, 100) 과 아래 회색 (700, 600) 은 페이지 밖이라 시작하지
     * 않는다. X 만 비교하면 page-local x 335.748 이 폭 720 안이라 시작해 버린다. 대조 leg: (700, 300) 은 page 2(원점 x
     * 364.252) 의 (4,264,000, 1,524,000) EMU(주축 (700 − 360) × 12,700 − 54,000)에서 시작한다.
     */
    @Test
    fun horizontalGate_comparesCrossAxis() {
        assertThat(start(horizontal, 700f, 100f)).isNull()
        assertThat(start(horizontal, 700f, 600f)).isNull()
        assertThat(start(horizontal, 700f, 300f)).isEqualTo(PlacementPoint(p2, PointEMU(4_264_000L, 1_524_000L)))
    }

    /** 상하 게이트(봉인) — page 1(원점 x 180, 폭 360) 왼쪽 회색 (100, 300) 은 시작하지 않고, (300, 300) 은 (120, 300) px. */
    @Test
    fun verticalGate_comparesCrossAxis() {
        assertThat(start(vertical, 100f, 300f)).isNull()
        assertThat(start(vertical, 300f, 300f)).isEqualTo(PlacementPoint(p1, PointEMU(1_524_000L, 3_810_000L)))
    }

    private fun move(resolver: ViewportManagerImpl, x: Float, y: Float): PlacementPoint? = resolvePlacementMove(
        documentProvider = { document },
        resolver = resolver,
        screenX = x,
        screenY = y,
        dpi = dpi,
        transformStateProvider = { TransformState.IDENTITY },
        transformOriginScreenXProvider = { 0f },
        transformOriginScreenYProvider = { 0f }
    )

    private fun start(resolver: ViewportManagerImpl, x: Float, y: Float): PlacementPoint? = resolvePlacementStart(
        documentProvider = { document },
        resolver = resolver,
        screenX = x,
        screenY = y,
        dpi = dpi,
        transformStateProvider = { TransformState.IDENTITY },
        transformOriginScreenXProvider = { 0f },
        transformOriginScreenYProvider = { 0f }
    )

    private fun page(id: PageId, widthPx: Int, heightPx: Int): PermanentPage {
        val run = Run(id = RunId.generate(), text = "", format = TextFormat())
        val paragraph = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(run))
        return PermanentPage(
            id = id,
            pageSettings = PageSettings(pageSize = PageSize(widthEmu = widthPx * 12_700L, heightEmu = heightPx * 12_700L)),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
    }
}
