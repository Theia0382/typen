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
import com.starpiece.typen.presentation.compose.screens.input.PlacementGestureSession
import com.starpiece.typen.presentation.compose.screens.input.PlacementPoint
import com.starpiece.typen.presentation.compose.screens.input.resolvePlacementMove
import com.starpiece.typen.presentation.compose.screens.input.resolvePlacementStart
import com.starpiece.typen.presentation.rendering.ViewportManagerImpl
import org.junit.Test

/**
 * 이미지 배치 누르기·끌기의 좌표 사상([resolvePlacementStart] · [resolvePlacementMove])과 배치 끌기 세션
 * holder([PlacementGestureSession])의 전이를 잰다.
 *
 * # 결선
 *
 * resolver 는 실 [ViewportManagerImpl] 이다 — 기대 점은 실 역변환(band 판정 · 연속 content-global ·
 * owner 기준 무절단)을 거친 값이어야 하므로 resolver 를 바꿔 끼우면 오라클을 우회한다. 문서는
 * `{ document }` 람다로 넘긴다(편집 화면 입력 계층은 문서를 provider 로만 받는다).
 *
 * # fixture
 *
 * 두 페이지 문서, 각 페이지 127 × 254 mm = 4,572,000 × 9,144,000 EMU. 화면 dpi 72 에서 1 px = 12,700 EMU
 * (`914400f / 72f` 가 Float 로 정확)라 페이지 한 장은 360 × 720 px 다. 두 페이지 폭이 같아 페이지 원점 X 는 0
 * 이고, 편집 화면 페이지는 세로로 이웃한 페이지 사이 간격 1.5mm(54,000 EMU = 4.251969 px)을 두고 쌓이므로 둘째 페이지
 * 원점 Y 는 724.251969 px(EMU 로 9,144,000 + 54,000), 문서 세로는 1,444.251969 px 다. 변환은 `TransformState.IDENTITY` · pivot 0 이라 입력 px 가 곧 content px 다. 기대 EMU 는
 * `px × 12,700` 으로 손 계산한 리터럴이다(좌표 API 를 다시 불러 만들지 않는다).
 *
 * 검증 항목:
 * 1. 끌기 — 첫 페이지 위 밖 → 첫 페이지 · 무절단 음수 Y, 마지막 페이지 아래 밖 → 마지막 페이지 · 페이지 높이
 *    초과 Y, 문서 안 band → 그 페이지(대조), 세로 band 안이어도 페이지 좌측 밖 X 는 무절단
 * 2. 누르기 — 문서 밖이면 시작하지 않는다, 문서 안 페이지면 시작한다(대조), 좌우 회색이면 시작하지 않는다
 * 3. 세션 — 밖에서 시작한 gesture 는 끝까지 아무것도 내지 않는다, 활성 gesture 의 이동·확정·취소
 */
class PlacementPointResolutionTest : BaseTest() {

    private val dpi = 72f
    private val firstPageId = PageId.generate()
    private val secondPageId = PageId.generate()
    private val document: Document = Document(
        id = DocumentId.generate(),
        pages = listOf(page(firstPageId), page(secondPageId)),
        metadata = null
    )
    private val resolver = ViewportManagerImpl(PageFlowAxis.VERTICAL)

    // ========================================================================
    // 끌기 — resolvePlacementMove
    // ========================================================================

    @Test
    fun `끌기 - 첫 페이지 위 문서 밖이면 첫 페이지 기준 음수 Y 로 이어진다`() {
        assertThat(move(100f, -50f)).isEqualTo(PlacementPoint(firstPageId, PointEMU(1_270_000L, -635_000L)))
    }

    @Test
    fun `끌기 - 마지막 페이지 아래 문서 밖이면 마지막 페이지 기준 페이지 높이를 넘는 Y 로 이어진다`() {
        // (1,470 − 720) × 12,700 − 간격 54,000
        assertThat(move(100f, 1_470f)).isEqualTo(PlacementPoint(secondPageId, PointEMU(1_270_000L, 9_471_000L)))
    }

    @Test
    fun `끌기 - 문서 안에서는 포인터가 놓인 페이지다`() {
        // (800 − 720) × 12,700 − 간격 54,000
        assertThat(move(100f, 800f)).isEqualTo(PlacementPoint(secondPageId, PointEMU(1_270_000L, 962_000L)))
    }

    @Test
    fun `끌기 - 세로 band 안이어도 페이지 좌측 밖 X 는 자르지 않는다`() {
        assertThat(move(-40f, 300f)).isEqualTo(PlacementPoint(firstPageId, PointEMU(-508_000L, 3_810_000L)))
    }

    // ========================================================================
    // 누르기 — resolvePlacementStart
    // ========================================================================

    @Test
    fun `누르기 - 문서 위 밖이면 시작하지 않는다`() {
        assertThat(start(100f, -50f)).isNull()
    }

    @Test
    fun `누르기 - 페이지 안이면 그 페이지와 page-local 점으로 시작한다`() {
        assertThat(start(100f, 300f)).isEqualTo(PlacementPoint(firstPageId, PointEMU(1_270_000L, 3_810_000L)))
    }

    @Test
    fun `누르기 - 세로 band 안이어도 페이지 좌우 밖이면 시작하지 않는다`() {
        assertThat(start(-40f, 300f)).isNull()
        assertThat(start(400f, 300f)).isNull()
    }

    // ========================================================================
    // 세션 — PlacementGestureSession
    // ========================================================================

    @Test
    fun `세션 - 밖에서 시작한 gesture 는 안으로 끌어 들어와도 이동과 확정을 내지 않는다`() {
        val session = PlacementGestureSession()

        assertThat(session.start(null)).isNull()
        assertThat(session.move(PlacementPoint(firstPageId, PointEMU(1L, 1L)))).isNull()
        assertThat(session.end()).isNull()
        assertThat(session.cancel()).isFalse()
    }

    @Test
    fun `세션 - 활성 gesture 는 이동을 따라가고 점이 없는 프레임은 마지막 점을 유지한 채 확정한다`() {
        val session = PlacementGestureSession()
        val started = PlacementPoint(firstPageId, PointEMU(10L, 20L))
        val moved = PlacementPoint(secondPageId, PointEMU(30L, -40L))

        assertThat(session.start(started)).isEqualTo(started)
        assertThat(session.move(moved)).isEqualTo(moved)
        assertThat(session.move(null)).isNull()
        assertThat(session.end()).isEqualTo(moved)
        assertThat(session.active).isFalse()
        assertThat(session.end()).isNull()
    }

    @Test
    fun `세션 - 취소는 활성일 때만 참이고 뒤이은 확정을 막는다`() {
        val session = PlacementGestureSession()
        session.start(PlacementPoint(firstPageId, PointEMU(10L, 20L)))

        assertThat(session.cancel()).isTrue()
        assertThat(session.cancel()).isFalse()
        assertThat(session.end()).isNull()
    }

    // ========================================================================
    // helpers
    // ========================================================================

    private fun move(x: Float, y: Float): PlacementPoint? = resolvePlacementMove(
        documentProvider = { document },
        resolver = resolver,
        screenX = x,
        screenY = y,
        dpi = dpi,
        transformStateProvider = { TransformState.IDENTITY },
        transformOriginScreenXProvider = { 0f },
        transformOriginScreenYProvider = { 0f }
    )

    private fun start(x: Float, y: Float): PlacementPoint? = resolvePlacementStart(
        documentProvider = { document },
        resolver = resolver,
        screenX = x,
        screenY = y,
        dpi = dpi,
        transformStateProvider = { TransformState.IDENTITY },
        transformOriginScreenXProvider = { 0f },
        transformOriginScreenYProvider = { 0f }
    )

    private fun page(id: PageId) = PermanentPage(
        id = id,
        pageSettings = PageSettings(pageSize = PageSize(widthEmu = 4_572_000L, heightEmu = 9_144_000L)),
        overlays = emptyList(),
        flow = TextFlow(
            paragraphs = listOf(
                Paragraph(
                    id = ParagraphId.generate(),
                    format = ParagraphFormat(),
                    runs = listOf(Run(id = RunId.generate(), text = "", format = TextFormat()))
                )
            )
        ),
        ephemeralPageIds = emptyList()
    )
}
