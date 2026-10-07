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
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.ViewportAnchor
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 뷰포트 writer 산출 — 페이지 점프(주축 중앙 · 교차축 보존), 커서 추종 · 되돌림의 양축 최소 이동,
 * 이탈 캡처의 최근접 page 해상, 앵커 주축 끝 1 px 안쪽, 방향 전환 배치.
 *
 * fixture: dpi 254 (1mm = 10 px, 1 px = 3,600 EMU), A4 세로 page 2100×2970 px, viewport 2000×1500
 * (pivot (1000, 750)). 리터럴은 각 테스트 KDoc 의 산식으로 손으로 유도했다. "현재 페이지" 는 화면 중앙의
 * 소속 page 이므로 [ViewportManagerImpl.captureViewportAnchor] 의 pageIndex 로 읽는다 — 테스트가 판정
 * 산식을 다시 쓰지 않는다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class ViewportWriterAxisGuardTest : BaseTest() {

    private val dpi = 254f
    private val viewportSize = IntSize(width = 2000, height = 1500)

    private val vertical = ViewportManagerImpl(PageFlowAxis.VERTICAL)
    private val horizontal = ViewportManagerImpl(PageFlowAxis.HORIZONTAL)

    private val a4Portrait = PageSize(widthEmu = 7_560_000L, heightEmu = 10_692_000L) // 2100×2970 px

    /**
     * 이탈 캡처의 문서 끝 — 상하 A4 세로 2장(높이 합 5940), scale 1, offsetY = 5940 − 750 = 5190 이면
     * 화면 중앙 content y = 5940 = 문서 끝값. 캡처는 마지막 page(pageIndex 1)의 끝 변 y = 2970 px =
     * 10,692,000 EMU. (offsetX 50 → 화면 중앙 x = 1050 px = 3,780,000 EMU.) 반열린 소속 판정만 쓰는
     * 캡처라면 문서 끝값이 구간 밖이라 null 이다 — 이 가드가 가르는 값이다. 대조 leg: offsetY 5000 → 중앙
     * 5750, page 2 의 y = 2780 px = 10,008,000 EMU.
     *
     * 이 클래스의 가드는 대조 leg 를 결함 leg 보다 먼저 단언한다 — 결함 leg 가 실패할 때 대조 leg 의
     * 통과가 같은 실행에서 함께 관측된다.
     */
    @Test
    fun capture_atDocumentEnd_belongsToLastPage() {
        val doc = buildDocument(a4Portrait, a4Portrait)

        val inside = vertical.captureViewportAnchor(doc, TransformState(scale = 1f, offsetX = 50f, offsetY = 5000f), viewportSize, dpi)
        assertThat(inside!!.pageIndex).isEqualTo(1)
        assertThat(inside.point.y).isEqualTo(10_008_000L)

        val end = vertical.captureViewportAnchor(doc, TransformState(scale = 1f, offsetX = 50f, offsetY = 5190f), viewportSize, dpi)
        assertThat(end).isNotNull()
        assertThat(end!!.pageIndex).isEqualTo(1)
        assertThat(end.point).isEqualTo(PointEMU(3_780_000L, 10_692_000L))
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
        val base = TransformState(scale = 2f, offsetX = 0f, offsetY = -325f)

        val still = vertical.computeBringIntoViewTransform(
            doc, doc.pages[0].id, RectEMU(left = 3_600_000L, top = 360_000L, right = 3_607_200L, bottom = 504_000L), base, viewportSize, dpi
        )
        assertThat(still).isSameInstanceAs(base)

        val moved = vertical.computeBringIntoViewTransform(
            doc, doc.pages[0].id, RectEMU(left = 6_840_000L, top = 360_000L, right = 6_847_200L, bottom = 504_000L), base, viewportSize, dpi
        )
        assertThat(moved.offsetX).isWithin(TOL).of(442f)
        assertThat(moved.offsetY).isWithin(TOL).of(-325f)
    }

    /**
     * 좌우 모드 주축 추종 — A4 세로 3장(원점 x 0 · 2100 · 4200), scale 1, base (0, 0). page 2 의 caret
     * page-local x 100~102 px · y 100~140 px → content x 2200~2202. 가시 가로 [0, 2000], 여백 80 → 오른쪽
     * 여백 경계 1920 → offsetX = 0 + (2202 − 1920) = 282. 세로: 가시 [0, 1500], 여백 60 → [60, 1440] 안이라
     * offsetY 불변 0. 주축 밴드 [−1000, 5300] · 교차축 밴드 [−180, 1650] 안이라 clamp 항등.
     */
    @Test
    fun bringIntoView_horizontal_followsAlongMainAxis() {
        val doc = buildDocument(a4Portrait, a4Portrait, a4Portrait)
        val base = TransformState(scale = 1f, offsetX = 0f, offsetY = 0f)

        val moved = horizontal.computeBringIntoViewTransform(
            doc, doc.pages[1].id, RectEMU(left = 360_000L, top = 360_000L, right = 367_200L, bottom = 504_000L), base, viewportSize, dpi
        )
        assertThat(moved.offsetX).isWithin(TOL).of(282f)
        assertThat(moved.offsetY).isWithin(TOL).of(0f)
    }

    /**
     * 좌우 페이지 점프 — A4 세로 5장, scale 0.25, page 3 점프 → offsetX = 2·2100 + 1050 − 1000 = 4250,
     * offsetY(교차축)는 보존 735, 화면 중앙의 소속 page = page 3(pageIndex 2). 원점 세로 성분만 쓰는
     * 점프라면 offsetX 를 움직이지 않는다 — 이 가드가 가르는 값이다.
     */
    @Test
    fun pageJump_horizontal_centersTargetOnMainAxis() {
        val doc = buildDocument(a4Portrait, a4Portrait, a4Portrait, a4Portrait, a4Portrait)
        val current = TransformState(scale = 0.25f, offsetX = 0f, offsetY = 735f)

        val jumped = horizontal.computePageJumpTransform(doc, doc.pages[2].id, current, viewportSize, dpi)

        assertThat(jumped.offsetX).isWithin(TOL).of(4250f)
        assertThat(jumped.offsetY).isWithin(TOL).of(735f)
        assertThat(horizontal.captureViewportAnchor(doc, jumped, viewportSize, dpi)!!.pageIndex).isEqualTo(2)
    }

    /**
     * 상하 페이지 점프 — 같은 문서 · 배율, page 3 → offsetY = 2·2970 + 1485 − 750 = 6675, 중앙 소속 page 3.
     * 첫 page 점프도 clamp 에 걸리지 않고 가운데: offsetY = 1485 − 750 = 735.
     */
    @Test
    fun pageJump_vertical_centersTargetIncludingFirstPage() {
        val doc = buildDocument(a4Portrait, a4Portrait, a4Portrait, a4Portrait, a4Portrait)
        val current = TransformState(scale = 0.25f, offsetX = 50f, offsetY = 0f)

        val third = vertical.computePageJumpTransform(doc, doc.pages[2].id, current, viewportSize, dpi)
        assertThat(third.offsetY).isWithin(TOL).of(6675f)
        assertThat(vertical.captureViewportAnchor(doc, third, viewportSize, dpi)!!.pageIndex).isEqualTo(2)

        val first = vertical.computePageJumpTransform(doc, doc.pages[0].id, current, viewportSize, dpi)
        assertThat(first.offsetY).isWithin(TOL).of(735f)
    }

    /**
     * 방향 전환 — 상하 A4 세로 3장, scale 0.5, 상하 변환 (offsetX 50, offsetY 3705) 의 화면 중앙 = page 2 의
     * (1050, 1485) px. 좌우 배치로 바꾸면 page 2 원점 (2100, 0) → content (3150, 1485), offset =
     * (3150 − 1000, 1485 − 750) = (2150, 735), 배율 0.5 유지(교차축 밴드 [390, 1080] · 주축 밴드
     * [−1000, 5300] 안). 전환 뒤 중앙 소속 page 는 page 2(pageIndex 1).
     */
    @Test
    fun axisSwitch_keepsCenterPointAndScale() {
        val doc = buildDocument(a4Portrait, a4Portrait, a4Portrait)
        val before = TransformState(scale = 0.5f, offsetX = 50f, offsetY = 3705f)

        val anchor = vertical.captureViewportAnchor(doc, before, viewportSize, dpi)!!
        assertThat(anchor.pageIndex).isEqualTo(1)
        assertThat(anchor.point).isEqualTo(PointEMU(3_780_000L, 5_346_000L))

        val after = horizontal.computeAxisSwitchTransform(doc, anchor, before.scale, viewportSize, dpi)
        assertThat(after.scale).isEqualTo(0.5f)
        assertThat(after.offsetX).isWithin(TOL).of(2150f)
        assertThat(after.offsetY).isWithin(TOL).of(735f)
        assertThat(horizontal.captureViewportAnchor(doc, after, viewportSize, dpi)!!.pageIndex).isEqualTo(1)
    }

    /**
     * 앵커 주축 끝 1 px 안쪽 — 좌우 A4 세로 5장, 앵커 (pageIndex 2, (7,560,000, 5,346,000) EMU = page 3 의
     * 오른쪽 끝 변). x 를 7,560,000 − 3,600(1 px) = 7,556,400 EMU = 2099 px 로 자른다 → content x =
     * 4200 + 2099 = 6299, offsetX = 5299, 중앙 소속 page 3(pageIndex 2). 끝 변 그대로 두는 해상이라면
     * content 6300 = page 4 원점이라 offsetX 5300 · page 4 다 — 이 가드가 가르는 값이다. (fit =
     * min(2000·0.92/2100, 1500·0.92/2970) = 0.464646 — 교차축이 맞춤을 정해 1380 + 360 > 1500 이라 pan
     * 밴드 [476.74, 993.26] 이고 앵커 세로 성분의 offsetY 735 는 그 안, 주축 밴드 [−1000, 9500] 안.)
     * 대조 leg: x 3,600,000 EMU(1000 px) → offsetX 4200, page 3.
     */
    @Test
    fun anchor_onMainAxisEndEdge_staysOnItsPage() {
        val doc = buildDocument(a4Portrait, a4Portrait, a4Portrait, a4Portrait, a4Portrait)

        val middle = ViewportAnchor(pageId = doc.pages[2].id, pageIndex = 2, point = PointEMU(3_600_000L, 5_346_000L))
        val placedMiddle = horizontal.computeInitialTransform(doc, viewportSize, dpi, middle)
        assertThat(placedMiddle.offsetX).isWithin(TOL).of(4200f)
        assertThat(horizontal.captureViewportAnchor(doc, placedMiddle, viewportSize, dpi)!!.pageIndex).isEqualTo(2)

        val edge = ViewportAnchor(pageId = doc.pages[2].id, pageIndex = 2, point = PointEMU(7_560_000L, 5_346_000L))
        val placed = horizontal.computeInitialTransform(doc, viewportSize, dpi, edge)
        assertThat(placed.offsetX).isWithin(TOL).of(5299f)
        assertThat(horizontal.captureViewportAnchor(doc, placed, viewportSize, dpi)!!.pageIndex).isEqualTo(2)
    }

    private fun buildDocument(vararg sizes: PageSize): Document {
        val pages = sizes.map { size ->
            val run = Run(id = RunId.generate(), text = "", format = SimpleTextFormat().toTextFormat())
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
