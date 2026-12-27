package com.starpiece.typen.presentation.compose.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.presentation.compose.screens.editor.PageNavigationGuardHarness
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 편집 화면 콘텐츠 Canvas([EditorCanvasTestTags.CONTENT_CANVAS])와 페이지 chrome 레이어([EditorCanvasTestTags.PAGE_CHROME])가
 * 가시 페이지가 그대로인 viewport 조작에서 그리기 원소를 바꾸지 않는다는 구조 가드. 두 노드는 content anchor 와 같은 content
 * origin 배치를 쓴다. 콘텐츠 Canvas 는 pan · pinch 모두 다시 기록하지 않는다. chrome 레이어는 테두리 두께가 화면 1 px 라
 * 배율이 바뀐 프레임에 그리기 단계의 배율 상태 읽기로 다시 기록되지만(그 상태의 통지 축은 `PageChromeScaleStateTest`), 그리기
 * 원소는 pan · pinch 모두 그대로다.
 *
 * # 무엇을 재는가 — 그리기 원소의 동치
 *
 * 콘텐츠 Canvas 는 `Spacer(modifier.drawBehind(onDraw))` 이고, `onDraw` 람다는 Compose 컴파일러가 캡처 값(가시 페이지
 * 목록 · 문서 · 매체 문맥 등)을 키로 기억한다. 키가 하나라도 바뀌면 새 람다가 만들어지고, `drawBehind` 원소
 * (`DrawBehindElement` — equals 는 `onDraw` 참조 비교)가 이전 원소와 달라져 노드의 그리기가 무효화된다 — 그 노드는
 * 자기 격리 layer 를 가지므로 이것이 본문 전체의 재기록이다. 원소가 같으면 무효화도 재기록도 없다.
 *
 * Robolectric 에서는 Compose `Canvas` 의 그리기 람다가 실행되지 않으므로 재기록 횟수를 직접 셀 수 없다. 이 가드는
 * 재기록을 일으키는 원소 갱신이 없다는 **구조**만 증명한다. 실제 재기록 횟수의 근거는 실기기 프레임 측정의
 * `Typen:renderViewport` 구간 횟수다.
 *
 * # fixture
 *
 * [PageNavigationGuardHarness] 의 실 편집 화면 조립(400 × 900 px 페이지 3 장, density 1.0, 진입 배율 1.0)이다. 가시
 * 페이지는 viewport 의 세로 화면 구간을 content 좌표로 되돌린 구간과 교차하는 페이지다(페이지 i 의 content 구간 `[(900 +
 * 9.448819) i, (900 + 9.448819) i + 900]` — 페이지 사이 간격 54,000 EMU 를 dpi 160 으로 환산한 9.448819 px 포함). 되돌림은 content anchor 노드의 화면 위치와 화면 배율(anchor 의 화면 높이 ÷ layout 높이)로 한다 — 조작
 * 전후의 가시 페이지 집합을 이 값으로 자기 단언한다.
 *
 * # 기하 — 콘텐츠 Canvas 는 content anchor 와 같은 배치
 *
 * 콘텐츠 Canvas 의 노드 원점 · 크기가 content anchor 노드([EditorCanvasTestTags.CONTENT_ANCHOR])와 같아야 배율이 바뀌어도
 * 노드 크기 · 그리기 본문이 그대로다. 기대 크기는 문서 치수에서 손으로 계산한 리터럴이다 — 페이지 폭 400 px
 * (`400 × 5,715 EMU`, dpi 160 에서 `400 × 5,715 × 160 / 914,400 = 400`), 높이 3 × 900 + 페이지 사이 간격 2 × (54,000 / 5,715 =
 * 9.448819) = 2,718.8976 px → 노드 2,719 px(반올림). density 1.0 이라 노드
 * 치수의 dp 왕복에 반올림이 없다.
 *
 * # 기하 — 변환 layer 를 담는 inner Box 는 배율과 무관
 *
 * inner Box([EditorCanvasTestTags.GRAPHICS_LAYER_BOX])의 크기와 그 안 content origin 배치는 viewport 크기 · 문서 치수만의
 * 함수다 — 여백은 viewport ÷ 최소 배율 0.25 를 올림한 값(폭 920 → 3,680, 높이 H → 4H). pinch 가 배율을 바꿔도 크기 ·
 * 배치가 그대로라야 Compose 가 레이아웃 변화를 알리지 않는다(접근성 서비스가 켜진 기기의 semantics 재계산 계기).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
class EditorCanvasContentRedrawIdentityGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `입력이 없으면 콘텐츠 Canvas 의 그리기 원소는 그대로다`() {
        hostEditor()
        val before = contentDrawElement()

        composeTestRule.waitForIdle()
        composeTestRule.waitForIdle()

        assertWithMessage("입력 없이 idle 을 다시 기다린 뒤에도 그리기 원소가 같아야 한다")
            .that(contentDrawElement()).isEqualTo(before)
    }

    @Test
    fun `가시 페이지가 그대로인 pan 은 콘텐츠 Canvas 의 그리기 원소를 바꾸지 않는다`() {
        val viewport = hostEditor()
        val pagesBefore = visiblePageIndices(viewport)
        val anchorYBefore = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule)
        val before = contentDrawElement()

        panUp(viewport, distancePx = SMALL_PAN_PX)

        val anchorYAfter = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule)
        assertWithMessage("전제 — pan 이 일어나지 않았다(content anchor root Y $anchorYBefore → $anchorYAfter)")
            .that(Math.abs(anchorYAfter - anchorYBefore).toDouble()).isGreaterThan(1.0)
        assertWithMessage("전제 — 작은 pan 은 가시 페이지 집합을 바꾸지 않아야 한다")
            .that(visiblePageIndices(viewport)).isEqualTo(pagesBefore)

        assertWithMessage(
            "가시 페이지가 그대로인 pan 뒤 콘텐츠 Canvas 의 그리기 원소가 바뀌었다 — 가시 페이지 목록이 새 인스턴스로 " +
                "그리기 람다에 들어가 본문 전체가 다시 기록된다(가시 페이지 ${pagesBefore})"
        ).that(contentDrawElement()).isEqualTo(before)
    }

    @Test
    fun `대조 - 가시 페이지가 바뀌는 pan 은 콘텐츠 Canvas 의 그리기 원소를 바꾼다`() {
        val viewport = hostEditor()
        val pagesBefore = visiblePageIndices(viewport)
        val before = contentDrawElement()

        panUp(viewport, distancePx = viewport.height - 2 * SWIPE_EDGE_INSET_PX)

        val pagesAfter = visiblePageIndices(viewport)
        assertWithMessage("전제 — 큰 pan 은 가시 페이지 집합을 바꿔야 한다(전 $pagesBefore · 후 $pagesAfter)")
            .that(pagesAfter).isNotEqualTo(pagesBefore)

        assertWithMessage("가시 페이지가 바뀐 pan 뒤에는 그리기 원소가 달라야 한다 — 새 페이지를 그려야 하기 때문이다")
            .that(contentDrawElement()).isNotEqualTo(before)
    }

    @Test
    fun `가시 페이지가 그대로인 pinch 는 콘텐츠 Canvas 의 그리기 원소와 노드 크기를 바꾸지 않는다`() {
        val viewport = hostEditor()
        val pagesBefore = visiblePageIndices(viewport)
        val scaleBefore = screenScale()
        val canvasSizeBefore = layoutSize(EditorCanvasTestTags.CONTENT_CANVAS)
        val before = contentDrawElement()

        pinchOut(viewport, fromHalfSpanPx = PINCH_HALF_SPAN_PX, toHalfSpanPx = PINCH_HALF_SPAN_PX * PINCH_RATIO)

        val scaleAfter = screenScale()
        // 배율이 바뀌면 가시 치수 visibleW · visibleH(= viewport ÷ 배율)가 바뀐다 — 그리기 람다가 배율에 따라 바뀌는 값을
        //   캡처하거나 노드 크기가 배율을 따르면 아래 판별 단언이 실패한다.
        assertWithMessage("전제 — pinch 가 배율을 바꾸지 않았다(화면 배율 $scaleBefore → $scaleAfter)")
            .that(Math.abs(scaleAfter - scaleBefore).toDouble()).isGreaterThan(0.01)
        assertWithMessage("전제 — 작은 확대 pinch 는 가시 페이지 집합을 바꾸지 않아야 한다")
            .that(visiblePageIndices(viewport)).isEqualTo(pagesBefore)

        assertWithMessage("배율이 바뀐 뒤 콘텐츠 Canvas 노드 크기가 바뀌었다 — 노드 크기가 배율에 따라 바뀌면 본문을 다시 기록한다")
            .that(layoutSize(EditorCanvasTestTags.CONTENT_CANVAS)).isEqualTo(canvasSizeBefore)
        assertWithMessage(
            "가시 페이지가 그대로인 pinch 뒤 콘텐츠 Canvas 의 그리기 원소가 바뀌었다 — 그리기 람다가 배율에 따라 바뀌는 값을 " +
                "캡처해 본문 전체가 다시 기록된다(가시 페이지 ${pagesBefore})"
        ).that(contentDrawElement()).isEqualTo(before)
    }

    @Test
    fun `pinch 는 inner Box 크기와 content origin 의 부모 안 배치를 바꾸지 않는다`() {
        val viewport = hostEditor()
        val h = viewport.height
        assertWithMessage("전제 — viewport 폭 920 px").that(viewport.width).isEqualTo(920f)
        assertWithMessage("전제 — viewport 높이가 정수 px(여백 4H 가 올림 없이 정수)").that(h % 1f).isEqualTo(0f)
        val scaleBefore = screenScale()
        // 높이 = round(문서 2,718.8976 + 여백 8H) = 2,719 + 8H (H 는 정수 px — 위 전제).
        val expectedInnerSize = IntSize(400 + 2 * 3_680, 2_719 + (8f * h).toInt())
        val expectedOriginInParent = Offset(3_680f, 4f * h)

        assertWithMessage("pinch 전 inner Box 크기 = (400 + 2·3,680, 2,719 + 8H) (H=$h)")
            .that(coordinatesSize(EditorCanvasTestTags.GRAPHICS_LAYER_BOX)).isEqualTo(expectedInnerSize)
        assertWithMessage("pinch 전 content origin 의 inner Box 안 위치 = (3,680, 4H) (H=$h)")
            .that(positionInParent(EditorCanvasTestTags.CONTENT_ANCHOR)).isEqualTo(expectedOriginInParent)

        pinchOut(viewport, fromHalfSpanPx = PINCH_HALF_SPAN_PX, toHalfSpanPx = PINCH_HALF_SPAN_PX * PINCH_RATIO)

        val scaleAfter = screenScale()
        assertWithMessage("전제 — pinch 가 배율을 바꾸지 않았다(화면 배율 $scaleBefore → $scaleAfter)")
            .that(Math.abs(scaleAfter - scaleBefore).toDouble()).isGreaterThan(0.01)
        assertWithMessage("pinch 뒤 inner Box 크기가 바뀌었다 — 배율에 따라 노드 크기가 바뀌면 레이아웃 변화가 알려진다")
            .that(coordinatesSize(EditorCanvasTestTags.GRAPHICS_LAYER_BOX)).isEqualTo(expectedInnerSize)
        assertWithMessage("pinch 뒤 content origin 의 inner Box 안 위치가 바뀌었다 — 배율에 따라 배치가 바뀌면 레이아웃 변화가 알려진다")
            .that(positionInParent(EditorCanvasTestTags.CONTENT_ANCHOR)).isEqualTo(expectedOriginInParent)
    }

    @Test
    fun `대조 - content anchor 노드 크기는 문서 치수의 손계산 값이다`() {
        hostEditor()

        assertWithMessage("content anchor 노드 layout 크기(px)")
            .that(layoutSize(EditorCanvasTestTags.CONTENT_ANCHOR)).isEqualTo(EXPECTED_CONTENT_SIZE_PX)
    }

    @Test
    fun `콘텐츠 Canvas 노드는 content anchor 와 같은 원점 · 크기다`() {
        hostEditor()

        assertWithMessage("콘텐츠 Canvas 노드 layout 크기(px) — content anchor 와 같은 문서 치수여야 한다")
            .that(layoutSize(EditorCanvasTestTags.CONTENT_CANVAS)).isEqualTo(EXPECTED_CONTENT_SIZE_PX)
        assertWithMessage("콘텐츠 Canvas 노드 원점(root) — content anchor 원점과 같아야 한다")
            .that(rootOrigin(EditorCanvasTestTags.CONTENT_CANVAS)).isEqualTo(rootOrigin(EditorCanvasTestTags.CONTENT_ANCHOR))
    }

    @Test
    fun `가시 페이지가 그대로인 pinch 는 페이지 chrome 레이어의 그리기 원소와 노드 크기를 바꾸지 않는다 — 배율은 상태 읽기로 받는다`() {
        val viewport = hostEditor()
        val pagesBefore = visiblePageIndices(viewport)
        val scaleBefore = screenScale()
        val chromeSizeBefore = layoutSize(EditorCanvasTestTags.PAGE_CHROME)
        val before = drawElement(EditorCanvasTestTags.PAGE_CHROME)

        pinchOut(viewport, fromHalfSpanPx = PINCH_HALF_SPAN_PX, toHalfSpanPx = PINCH_HALF_SPAN_PX * PINCH_RATIO)

        val scaleAfter = screenScale()
        assertWithMessage("전제 — pinch 가 배율을 바꾸지 않았다(화면 배율 $scaleBefore → $scaleAfter)")
            .that(Math.abs(scaleAfter - scaleBefore).toDouble()).isGreaterThan(0.01)
        assertWithMessage("전제 — 작은 확대 pinch 는 가시 페이지 집합을 바꾸지 않아야 한다")
            .that(visiblePageIndices(viewport)).isEqualTo(pagesBefore)

        assertWithMessage("배율이 바뀐 뒤 페이지 chrome 레이어 노드 크기가 바뀌었다 — 노드 크기가 배율에 따라 바뀌면 다시 기록한다")
            .that(layoutSize(EditorCanvasTestTags.PAGE_CHROME)).isEqualTo(chromeSizeBefore)
        assertWithMessage(
            "가시 페이지가 그대로인 pinch 뒤 페이지 chrome 레이어의 그리기 원소가 바뀌었다 — 그리기 람다가 배율 값을 캡처해 " +
                "원소가 교체된다(배율은 그리기 단계에서 상태로 읽어야 한다, 가시 페이지 ${pagesBefore})"
        ).that(drawElement(EditorCanvasTestTags.PAGE_CHROME)).isEqualTo(before)
    }

    @Test
    fun `가시 페이지가 그대로인 pan 은 페이지 chrome 레이어의 그리기 원소를 바꾸지 않는다`() {
        val viewport = hostEditor()
        val pagesBefore = visiblePageIndices(viewport)
        val anchorYBefore = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule)
        val before = drawElement(EditorCanvasTestTags.PAGE_CHROME)

        panUp(viewport, distancePx = SMALL_PAN_PX)

        val anchorYAfter = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule)
        assertWithMessage("전제 — pan 이 일어나지 않았다(content anchor root Y $anchorYBefore → $anchorYAfter)")
            .that(Math.abs(anchorYAfter - anchorYBefore).toDouble()).isGreaterThan(1.0)
        assertWithMessage("전제 — 작은 pan 은 가시 페이지 집합을 바꾸지 않아야 한다")
            .that(visiblePageIndices(viewport)).isEqualTo(pagesBefore)

        assertWithMessage(
            "가시 페이지가 그대로인 pan 뒤 페이지 chrome 레이어의 그리기 원소가 바뀌었다 — 변환을 읽는 값이 그리기 람다에 " +
                "들어가 pan 프레임마다 다시 기록된다(가시 페이지 ${pagesBefore})"
        ).that(drawElement(EditorCanvasTestTags.PAGE_CHROME)).isEqualTo(before)
    }

    @Test
    fun `페이지 chrome 레이어 노드는 content anchor 와 같은 원점 · 크기다`() {
        hostEditor()

        assertWithMessage("페이지 chrome 레이어 노드 layout 크기(px) — content anchor 와 같은 문서 치수여야 한다")
            .that(layoutSize(EditorCanvasTestTags.PAGE_CHROME)).isEqualTo(EXPECTED_CONTENT_SIZE_PX)
        assertWithMessage("페이지 chrome 레이어 노드 원점(root) — content anchor 원점과 같아야 한다")
            .that(rootOrigin(EditorCanvasTestTags.PAGE_CHROME)).isEqualTo(rootOrigin(EditorCanvasTestTags.CONTENT_ANCHOR))
    }

    private fun hostEditor(): Rect {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(PAGE_COUNT))
        PageNavigationGuardHarness.hostEditor(composeTestRule)
        val viewport = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewport)
        return viewport
    }

    /** viewport 가운데 세로선에서 손가락 하나로 [distancePx] 만큼 위로 끈다(content 가 위로 이동 — 아래 페이지 쪽 pan). */
    private fun panUp(viewport: Rect, distancePx: Float) {
        val x = viewport.left + viewport.width / 2f
        val startY = viewport.bottom - SWIPE_EDGE_INSET_PX
        composeTestRule.onRoot().performTouchInput {
            swipe(start = Offset(x, startY), end = Offset(x, startY - distancePx), durationMillis = 300)
        }
        composeTestRule.waitForIdle()
    }

    /**
     * viewport 가운데에서 두 손가락을 세로로 [fromHalfSpanPx] 만큼 벌린 자리에 두고 [toHalfSpanPx] 까지 벌린다(확대).
     * 두 손가락은 연달아 닿아 두 손가락 시작 창 안에서 pinch 로 판정된다.
     */
    private fun pinchOut(viewport: Rect, fromHalfSpanPx: Float, toHalfSpanPx: Float) {
        val center = viewport.center
        composeTestRule.onRoot().performTouchInput {
            down(0, Offset(center.x, center.y - fromHalfSpanPx))
            down(1, Offset(center.x, center.y + fromHalfSpanPx))
            for (step in 1..PINCH_STEPS) {
                val half = fromHalfSpanPx + (toHalfSpanPx - fromHalfSpanPx) * step / PINCH_STEPS
                moveTo(0, Offset(center.x, center.y - half))
                moveTo(1, Offset(center.x, center.y + half))
            }
            up(0)
            up(1)
        }
        composeTestRule.waitForIdle()
    }

    /** 화면 배율 — content anchor 노드의 화면 높이 ÷ layout 높이(조상 graphicsLayer 의 scale 을 반영한다). */
    private fun screenScale(): Float {
        val node = composeTestRule.onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR).fetchSemanticsNode()
        val top = node.layoutInfo.coordinates.localToRoot(Offset.Zero).y
        val bottom = node.layoutInfo.coordinates.localToRoot(Offset(0f, node.size.height.toFloat())).y
        return (bottom - top) / node.size.height
    }

    private fun layoutSize(tag: String) =
        composeTestRule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().size

    /** [tag] 노드 layout 좌표의 크기 — testTag 가 붙은 바깥 modifier 가 아니라 노드 자신의 측정 크기(inner Box 는 padded). */
    private fun coordinatesSize(tag: String) =
        composeTestRule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().layoutInfo.coordinates.size

    private fun positionInParent(tag: String): Offset =
        composeTestRule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
            .layoutInfo.coordinates.positionInParent()

    private fun rootOrigin(tag: String): Offset =
        composeTestRule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
            .layoutInfo.coordinates.localToRoot(Offset.Zero)

    private fun contentDrawElement(): Any = drawElement(EditorCanvasTestTags.CONTENT_CANVAS)

    /** [tag] 노드(`Canvas` = `Spacer(modifier.drawBehind(onDraw))`)의 drawBehind 원소 — equals 는 `onDraw` 참조 비교다. */
    private fun drawElement(tag: String): Any {
        val elements = composeTestRule
            .onNodeWithTag(tag, useUnmergedTree = true)
            .fetchSemanticsNode()
            .layoutInfo.getModifierInfo()
            .map { it.modifier }
            .filter { it.javaClass.simpleName == "DrawBehindElement" }
        assertWithMessage("전제 — $tag 노드에 drawBehind 원소가 정확히 하나 있어야 한다")
            .that(elements).hasSize(1)
        return elements.single()
    }

    /** viewport 세로 화면 구간을 content 좌표로 되돌린 구간과 교차하는 페이지 번호(0 부터). */
    private fun visiblePageIndices(viewport: Rect): List<Int> {
        val anchorTop = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule)
        val scale = screenScale()
        val start = (viewport.top - anchorTop) / scale
        val end = (viewport.bottom - anchorTop) / scale
        return (0 until PAGE_COUNT).filter { index ->
            val pageTop = index * (PageNavigationGuardHarness.PAGE_HEIGHT_PX + PageNavigationGuardHarness.PAGE_GAP_PX)
            maxOf(start, pageTop) < minOf(end, pageTop + PageNavigationGuardHarness.PAGE_HEIGHT_PX)
        }
    }

    private companion object {
        const val PAGE_COUNT = 3

        /** 가시 페이지 집합을 바꾸지 않는 작은 pan 거리(px) — 진입 배치에서 다음 페이지 경계까지는 수백 px 남는다. */
        const val SMALL_PAN_PX = 100f

        /** swipe 시작 · 끝을 viewport 가장자리에서 띄우는 거리(px). */
        const val SWIPE_EDGE_INSET_PX = 20f

        /** pinch 시작 때 두 손가락의 세로 반 간격(px). */
        const val PINCH_HALF_SPAN_PX = 100f

        /** pinch 확대 비율 — 가시 구간이 1/1.1 로 좁아질 뿐 진입 배치의 가시 페이지(첫 두 장)는 그대로다. */
        const val PINCH_RATIO = 1.1f

        const val PINCH_STEPS = 5

        /** 문서 치수 손계산(px) — 폭 400, 높이 round(3 × 900 + 페이지 사이 간격 2 × 9.448819 = 2,718.8976) = 2,719. */
        val EXPECTED_CONTENT_SIZE_PX = IntSize(400, 2719)
    }
}
