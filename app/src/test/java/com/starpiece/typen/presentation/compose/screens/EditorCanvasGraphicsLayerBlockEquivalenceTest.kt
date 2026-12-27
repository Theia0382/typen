package com.starpiece.typen.presentation.compose.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.InspectableValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.presentation.compose.screens.editor.PageNavigationGuardHarness
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 콘텐츠 캔버스 inner Box(GRAPHICS_LAYER_BOX)에는 graphicsLayer modifier 원소가 없고, 변환은 명시 GraphicsLayer 로
 * 실려 진입 변환의 정변환대로 노드가 놓인다.
 *
 * 블록형 graphicsLayer 는 속성이 바뀔 때마다 Compose 가 레이아웃 변화를 알려 접근성 서비스가 켜진 기기에서 화면 전체
 * semantics 를 다시 계산시킨다. 그래서 inner Box 는 명시 layer 를 배치 단계에서 갱신한다. 명시 layer 의 속성은
 * modifier 체인에서 읽히지 않으므로(배치 단계의 layer 는 Compose 내부 `OwnedLayer` 다) 이 테스트는 layer 속성을
 * 직접 읽지 않고 그 결과인 노드의 root 좌표를 손계산과 비교한다 — 속성 값 자체는 `ContentTransformLayerSealTest` 가
 * 맡는다.
 *
 * # 손계산 (산식을 테스트에서 다시 부르지 않는다)
 *
 * 하네스(`w1280dp-h1280dp-land-mdpi`, density 1)의 viewport 는 폭 920 px(1280 − 좌 패널 120 − 우 툴바 240), 왼쪽
 * 120 px 이고 높이 `H` 와 위쪽 `T` 는 실측이다. 한 페이지 400 × 900 px 문서는 fit 배율 1 이다(하네스 전제 검사). 진입
 * 변환은 페이지 가운데를 화면 가운데에 둔다 — center-pivot 정변환 `screen = (c − offset)·s + P·(1 − s)` 에서 s = 1 이면
 * `screen = c − offset` 이므로 `offsetX = 200 − 920/2 = −260`, `offsetY = 450 − H/2`. 여백은 viewport ÷ 최소 배율 0.25
 * 를 올림한 값이라 가로 920 × 4 = 3,680, 세로 4H(H 는 정수 px). 그러면
 *
 * - 이동 = ((−offsetX − 3680)·1, (−offsetY − 4H)·1) = (−3,420, H/2 − 450 − 4H)
 * - inner Box root 좌상단 = viewport 좌상단 + 이동 = (120 − 3,420, T + H/2 − 450 − 4H) = (−3,300, T − 3.5H − 450)
 * - content origin root = inner Box root + 여백 = (380, T + H/2 − 450) — 하네스 실측 `contentAnchorRootX` 380 px 와 같다
 * - inner Box 크기 = (400 + 2·3,680, 900 + 2·4H) = (7,760, 900 + 8H)
 *
 * # 대조
 *
 * root 좌표 단언은 변환이 항등이면 성립하지 않는다(content origin 이 viewport 밖 여백 위치에 남는다). viewport Box 의
 * `clipToBounds` 원소는 그대로 하나다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
class EditorCanvasGraphicsLayerBlockEquivalenceTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `inner Box 에 graphicsLayer 원소가 없고 진입 변환대로 노드가 놓인다`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(pageCount = 1))
        PageNavigationGuardHarness.hostEditor(composeTestRule)
        composeTestRule.waitForIdle()
        val viewport = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewport)
        assertWithMessage("전제 — viewport 폭 920 px(1280 − 120 − 240)").that(viewport.width).isEqualTo(920f)
        assertWithMessage("전제 — viewport 왼쪽 120 px").that(viewport.left).isEqualTo(120f)
        val h = viewport.height
        val t = viewport.top
        assertWithMessage("전제 — viewport 높이가 정수 px(여백 4H 가 올림 없이 정수)").that(h % 1f).isEqualTo(0f)

        assertWithMessage("대조 — viewport Box 의 clipToBounds(graphicsLayer clip) 원소는 그대로 1 개")
            .that(graphicsLayerElementCount(EditorCanvasTestTags.VIEWPORT_BOX)).isEqualTo(1)
        assertWithMessage("inner Box 의 graphicsLayer 원소(블록형 · 값형)는 0 개여야 한다")
            .that(graphicsLayerElementCount(EditorCanvasTestTags.GRAPHICS_LAYER_BOX)).isEqualTo(0)

        val innerBox = composeTestRule.onNodeWithTag(EditorCanvasTestTags.GRAPHICS_LAYER_BOX).fetchSemanticsNode()
        val innerRoot = innerBox.layoutInfo.coordinates.localToRoot(Offset.Zero)
        assertWithMessage("inner Box root X = 120 − 3,420").that(innerRoot.x).isWithin(TOLERANCE).of(-3_300f)
        assertWithMessage("inner Box root Y = T + H/2 − 450 − 4H (T=$t, H=$h)")
            .that(innerRoot.y).isWithin(TOLERANCE).of(t + h / 2f - 450f - 4f * h)
        assertWithMessage("inner Box 폭 = 400 + 2·3,680").that(innerBox.layoutInfo.coordinates.size.width).isEqualTo(7_760)
        assertWithMessage("inner Box 높이 = 900 + 8H (H=$h)").that(innerBox.layoutInfo.coordinates.size.height.toFloat()).isEqualTo(900f + 8f * h)

        val anchorRoot = composeTestRule.onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR).fetchSemanticsNode()
            .layoutInfo.coordinates.localToRoot(Offset.Zero)
        assertWithMessage("content origin root X = 380").that(anchorRoot.x).isWithin(TOLERANCE).of(380f)
        assertWithMessage("content origin root Y = T + H/2 − 450 (T=$t, H=$h)")
            .that(anchorRoot.y).isWithin(TOLERANCE).of(t + h / 2f - 450f)
    }

    /** [tag] 노드의 modifier 체인에서 graphicsLayer 원소(블록형 · 값형 · clipToBounds 별칭)의 개수. */
    private fun graphicsLayerElementCount(tag: String): Int =
        composeTestRule.onNodeWithTag(tag).fetchSemanticsNode().layoutInfo.getModifierInfo().count { info ->
            (info.modifier as? InspectableValue)?.nameFallback == "graphicsLayer"
        }

    private companion object {
        const val TOLERANCE = 0.01f
    }
}
