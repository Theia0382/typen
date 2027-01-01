package com.starpiece.typen.core.rendering

import com.starpiece.typen.document.Emu
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.Px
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
import com.starpiece.typen.viewport.ViewportAnchor
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 뷰포트 writer 산출 — 페이지 점프(주축 중앙 · 교차축 보존), 커서 추종 · 되돌림의 양축 최소 이동,
 * 이탈 캡처의 최근접 page 해상, 앵커 주축 끝 1 px 안쪽, 방향 전환 배치.
 *
 * fixture: dpi 254 (1mm = 10 px, 1 px = 3,600 EMU), A4 세로 page 2100×2970 px, viewport 2000×1500
 * (pivot (1000, 750)). 이웃한 page 사이 주축 간격은 1.5mm = 54,000 EMU = 15 px 라 page k 원점 주축 성분은
 * k × (page 주축 길이 + 15), 주축 누적 길이는 page 주축 길이 합 + 15 × (page 수 − 1) 이다. 리터럴은 각 테스트 KDoc 의 산식으로 손으로 유도했다. "현재 페이지" 는 화면 중앙의
 * 소속 page 이므로 [ViewportManagerImpl.captureViewportAnchor] 의 pageIndex 로 읽는다 — 테스트가 판정
 * 산식을 다시 쓰지 않는다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class ViewportWriterAxisGuardTest : BaseTest() {

    private val dpi = 254f
    private val viewportSize = IntSize(width = 2000, height = 1500)

    private val vertical = ViewportManagerImpl(PageFlowAxis.VERTICAL)
    private val horizontal = ViewportManagerImpl(PageFlowAxis.HORIZONTAL)

    private val a4Portrait = PageSize(widthEmu = Emu(7_560_000L), heightEmu = Emu(10_692_000L)) // 2100×2970 px

    /**
     * 이탈 캡처의 문서 끝 — 상하 A4 세로 2장(높이 합 + 간격 = 2970 + 15 + 2970 = 5955), scale 1, offsetY =
     * 5955 − 750 = 5205 이면 화면 중앙 content y = 5955 = 문서 끝값(간격만큼 끝값이 밀려 offsetY 를 옮겼다). 캡처는 마지막 page(pageIndex 1)의 끝 변 y = 2970 px =
     * 10,692,000 EMU. (offsetX 50 → 화면 중앙 x = 1050 px = 3,780,000 EMU.) 반열린 소속 판정만 쓰는
     * 캡처라면 문서 끝값이 구간 밖이라 null 이다 — 이 가드가 가르는 값이다. 대조 leg: offsetY 5000 → 중앙
     * 5750, page 2(원점 y 2985) 의 y = 2765 px = 9,954,000 EMU.
     *
     * 이 클래스의 가드는 대조 leg 를 결함 leg 보다 먼저 단언한다 — 결함 leg 가 실패할 때 대조 leg 의
     * 통과가 같은 실행에서 함께 관측된다.
     */
    @Test
    fun capture_atDocumentEnd_belongsToLastPage() {
        val doc = buildDocument(a4Portrait, a4Portrait)

        val inside = vertical.captureViewportAnchor(doc, TransformState(scale = 1f, offsetX = Px(50f), offsetY = Px(5000f)), viewportSize, dpi)
        assertThat(inside!!.pageIndex).isEqualTo(1)
        assertThat(inside.point.y).isEqualTo(Emu(9_954_000L))

        val end = vertical.captureViewportAnchor(doc, TransformState(scale = 1f, offsetX = Px(50f), offsetY = Px(5205f)), viewportSize, dpi)
        assertThat(end).isNotNull()
        assertThat(end!!.pageIndex).isEqualTo(1)
        assertThat(end.point).isEqualTo(PointEMU(Emu(3_780_000L), Emu(10_692_000L)))
    }

    /**
     * 상하 모드 가로 추종 — A4 세로 1장, scale 2, base (offsetX 0, offsetY −325). caret 사각형 page-local
     * x 1900~1902 px · y 100~140 px. 가시 왼쪽 = (0 − 1000·(1 − 2))/2 + 0 = 500, 가시 폭 1000, 여백
     * 0.04·1000 = 40 → 여백 밴드 오른쪽 1460 → offsetX = 0 + (1902 − 1460) = 442. 세로: 가시 위 =
     * (0 − 750·(1 − 2))/2 − 325 = 50, 여백 30 → [80, 770] 안이라 offsetY 불변 −325. 교차축 밴드
     * [−620, 720] · 주축 밴드 [−750, 2220] 안이라 clamp 항등. 세로 성분만 정렬하고 offsetX 를 보존하는
     * 산출이라면 offsetX 는 0 그대로다 — 이 가드가 가르는 값이다. 대조 leg: caret x 1000~1002 px 는 두 축
     * 모두 여백 밴드 안 — 이동 없음(입력 인스턴스 그대로).
     */
    @Test
    fun bringIntoView_movesHorizontallyInVerticalModeWhenZoomed() {
        val doc = buildDocument(a4Portrait)
        val base = TransformState(scale = 2f, offsetX = Px(0f), offsetY = Px(-325f))

        val still = vertical.computeBringIntoViewTransform(
            doc, doc.pages[0].id, RectEMU(left = Emu(3_600_000L), top = Emu(360_000L), right = Emu(3_607_200L), bottom = Emu(504_000L)), base, viewportSize, dpi
        )
        assertThat(still).isSameInstanceAs(base)

        val moved = vertical.computeBringIntoViewTransform(
            doc, doc.pages[0].id, RectEMU(left = Emu(6_840_000L), top = Emu(360_000L), right = Emu(6_847_200L), bottom = Emu(504_000L)), base, viewportSize, dpi
        )
        assertThat(moved.offsetX.value).isWithin(TOL).of(442f)
        assertThat(moved.offsetY.value).isWithin(TOL).of(-325f)
    }

    /**
     * 좌우 모드 주축 추종 — A4 세로 3장(원점 x 0 · 2100+15=2115 · 2×2115=4230), scale 1, base (0, 0). page 2 의 caret
     * page-local x 100~102 px · y 100~140 px → content x 2215~2217. 가시 가로 [0, 2000], 여백 80 → 오른쪽
     * 여백 경계 1920 → offsetX = 0 + (2217 − 1920) = 297. 세로: 가시 [0, 1500], 여백 60 → [60, 1440] 안이라
     * offsetY 불변 0. 주축 밴드 [−1000, 6330 − 1000 = 5330](C = 3 × 2100 + 2 × 15) · 교차축 밴드 [−180, 1650] 안이라 clamp 항등.
     */
    @Test
    fun bringIntoView_horizontal_followsAlongMainAxis() {
        val doc = buildDocument(a4Portrait, a4Portrait, a4Portrait)
        val base = TransformState(scale = 1f, offsetX = Px(0f), offsetY = Px(0f))

        val moved = horizontal.computeBringIntoViewTransform(
            doc, doc.pages[1].id, RectEMU(left = Emu(360_000L), top = Emu(360_000L), right = Emu(367_200L), bottom = Emu(504_000L)), base, viewportSize, dpi
        )
        assertThat(moved.offsetX.value).isWithin(TOL).of(297f)
        assertThat(moved.offsetY.value).isWithin(TOL).of(0f)
    }

    /**
     * 좌우 페이지 점프 — A4 세로 5장, scale 0.25, page 3 점프 → offsetX = 2·(2100 + 15) + 1050 − 1000 = 4280,
     * offsetY(교차축)는 보존 735, 화면 중앙의 소속 page = page 3(pageIndex 2). 원점 세로 성분만 쓰는
     * 점프라면 offsetX 를 움직이지 않는다 — 이 가드가 가르는 값이다.
     */
    @Test
    fun pageJump_horizontal_centersTargetOnMainAxis() {
        val doc = buildDocument(a4Portrait, a4Portrait, a4Portrait, a4Portrait, a4Portrait)
        val current = TransformState(scale = 0.25f, offsetX = Px(0f), offsetY = Px(735f))

        val jumped = horizontal.computePageJumpTransform(doc, doc.pages[2].id, current, viewportSize, dpi)

        assertThat(jumped.offsetX.value).isWithin(TOL).of(4280f)
        assertThat(jumped.offsetY.value).isWithin(TOL).of(735f)
        assertThat(horizontal.captureViewportAnchor(doc, jumped, viewportSize, dpi)!!.pageIndex).isEqualTo(2)
    }

    /**
     * 상하 페이지 점프 — 같은 문서 · 배율, page 3 → offsetY = 2·(2970 + 15) + 1485 − 750 = 6705, 중앙 소속 page 3.
     * 첫 page 점프도 clamp 에 걸리지 않고 가운데: offsetY = 1485 − 750 = 735.
     */
    @Test
    fun pageJump_vertical_centersTargetIncludingFirstPage() {
        val doc = buildDocument(a4Portrait, a4Portrait, a4Portrait, a4Portrait, a4Portrait)
        val current = TransformState(scale = 0.25f, offsetX = Px(50f), offsetY = Px(0f))

        val third = vertical.computePageJumpTransform(doc, doc.pages[2].id, current, viewportSize, dpi)
        assertThat(third.offsetY.value).isWithin(TOL).of(6705f)
        assertThat(vertical.captureViewportAnchor(doc, third, viewportSize, dpi)!!.pageIndex).isEqualTo(2)

        val first = vertical.computePageJumpTransform(doc, doc.pages[0].id, current, viewportSize, dpi)
        assertThat(first.offsetY.value).isWithin(TOL).of(735f)
    }

    /**
     * 방향 전환 — 상하 A4 세로 3장, scale 0.5, 상하 변환 (offsetX 50, offsetY 3720) 의 화면 중앙 = page 2(원점 y
     * 2970 + 15 = 2985) 의 (1050, 1485) px — offsetY = 2985 + 1485 − 750(간격만큼 원점이 밀려 offsetY 를 옮겼다). 좌우
     * 배치로 바꾸면 page 2 원점 (2115, 0) → content (3165, 1485), offset = (3165 − 1000, 1485 − 750) = (2165, 735), 배율
     * 0.5 유지(교차축 밴드 [390, 1080] · 주축 밴드 [−1000, 5330] 안). 전환 뒤 중앙 소속 page 는 page 2(pageIndex 1).
     */
    @Test
    fun axisSwitch_keepsCenterPointAndScale() {
        val doc = buildDocument(a4Portrait, a4Portrait, a4Portrait)
        val before = TransformState(scale = 0.5f, offsetX = Px(50f), offsetY = Px(3720f))

        val anchor = vertical.captureViewportAnchor(doc, before, viewportSize, dpi)!!
        assertThat(anchor.pageIndex).isEqualTo(1)
        assertThat(anchor.point).isEqualTo(PointEMU(Emu(3_780_000L), Emu(5_346_000L)))

        val after = horizontal.computeAnchorCenteredTransform(doc, anchor, before.scale, viewportSize, dpi)
        assertThat(after.scale).isEqualTo(0.5f)
        assertThat(after.offsetX.value).isWithin(TOL).of(2165f)
        assertThat(after.offsetY.value).isWithin(TOL).of(735f)
        assertThat(horizontal.captureViewportAnchor(doc, after, viewportSize, dpi)!!.pageIndex).isEqualTo(1)
    }

    /**
     * 앵커 주축 끝 1 px 안쪽 — 좌우 A4 세로 5장, 앵커 (pageIndex 2, (7,560,000, 5,346,000) EMU = page 3 의
     * 오른쪽 끝 변). x 를 7,560,000 − 3,600(1 px) = 7,556,400 EMU = 2099 px 로 자른다 → content x =
     * 2·(2100 + 15) + 2099 = 6329, offsetX = 5329, 중앙 소속 page 3(pageIndex 2). 끝 변 그대로 두는 해상이라면
     * content 6330(page 3 끝 = page 4 와의 간격 시작) 이라 offsetX 5330 이다 — 이 가드가 가르는 값이다. (fit =
     * min(2000·0.92/2100, 1500·0.92/2970) = 0.464646 — 교차축이 맞춤을 정해 1380 + 360 > 1500 이라 pan
     * 밴드 [476.74, 993.26] 이고 앵커 세로 성분의 offsetY 735 는 그 안, 주축 밴드 [−1000, 5 × 2100 + 4 × 15 − 1000 =
     * 9560] 안.) 대조 leg: x 3,600,000 EMU(1000 px) → offsetX 4230 + 1000 − 1000 = 4230, page 3.
     */
    @Test
    fun anchor_onMainAxisEndEdge_staysOnItsPage() {
        val doc = buildDocument(a4Portrait, a4Portrait, a4Portrait, a4Portrait, a4Portrait)

        val middle = ViewportAnchor(pageId = doc.pages[2].id, pageIndex = 2, point = PointEMU(Emu(3_600_000L), Emu(5_346_000L)))
        val placedMiddle = horizontal.computeInitialTransform(doc, viewportSize, dpi, middle)
        assertThat(placedMiddle.offsetX.value).isWithin(TOL).of(4230f)
        assertThat(horizontal.captureViewportAnchor(doc, placedMiddle, viewportSize, dpi)!!.pageIndex).isEqualTo(2)

        val edge = ViewportAnchor(pageId = doc.pages[2].id, pageIndex = 2, point = PointEMU(Emu(7_560_000L), Emu(5_346_000L)))
        val placed = horizontal.computeInitialTransform(doc, viewportSize, dpi, edge)
        assertThat(placed.offsetX.value).isWithin(TOL).of(5329f)
        assertThat(horizontal.captureViewportAnchor(doc, placed, viewportSize, dpi)!!.pageIndex).isEqualTo(2)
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
