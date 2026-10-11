package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.platform.InspectableValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.screens.editor.PageNavigationGuardHarness
import com.starpiece.docunote.testing.compose.ClipObservationGraphicsLayerScope
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 콘텐츠 캔버스 inner Box(GRAPHICS_LAYER_BOX)의 블록형 graphicsLayer 가 layer 에 싣는 배율 · 이동 · transformOrigin 이
 * 진입 변환의 정변환과 같다.
 *
 * 변환 읽기를 composition 밖(layer 속성 갱신 블록)으로 옮기면서 값형 graphicsLayer 가 블록형이 됐다. 블록형은 inspector 에
 * 값을 싣지 않으므로, 이 테스트는 노드의 블록을 꺼내 관측 scope 에서 실행해 속성을 읽고 손으로 계산한 값과 비교한다.
 *
 * # 손계산 (산식을 테스트에서 다시 부르지 않는다)
 *
 * 하네스(`w1280dp-h1280dp-land-mdpi`, density 1)의 viewport 는 폭 920 px(1280 − 좌 패널 120 − 우 툴바 240)이고 높이
 * `H` 는 실측이다. 한 페이지 400 × 900 px 문서는 fit 배율 1 이다(하네스 전제 검사). 진입 변환은 페이지 가운데를 화면 가운데에
 * 둔다 — center-pivot 정변환 `screen = (c − offset)·s + P·(1 − s)` 에서 s = 1 이면 `screen = c − offset` 이므로
 * `offsetX = 200 − 920/2 = −260`, `offsetY = 450 − H/2`. 그러면
 *
 * - scaleX = scaleY = 1
 * - visibleW = 920 / 1 = 920, visibleH = H
 * - translationX = (−offsetX − visibleW)·s = (260 − 920)·1 = −660
 * - translationY = (−offsetY − visibleH)·s = (H/2 − 450 − H)·1 = −H/2 − 450
 * - padded = (400 + 2·920, 900 + 2·H) = (2240, 900 + 2H)
 * - transformOrigin = ((920/2) / 2240, (H/2) / (900 + 2H)) = (460 / 2240, H / (1800 + 4H))
 *
 * 콘텐츠 원점의 화면 위치(하네스 실측 `contentAnchorRootX` = 380 px — 좌 패널 120 + 260)가 같은 offset 을 이미 보인다
 * (`PageNavigationGuardHarness.contentAnchorRootX` KDoc).
 *
 * # 대조
 *
 * 블록이 진입 변환의 정변환을 정말로 싣는지 — translation 이 0 이 아닌 값이라 항등 블록(빈 블록)으로는 성립하지 않는다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
class EditorCanvasGraphicsLayerBlockEquivalenceTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `진입 변환에서 inner Box 블록의 배율 · 이동 · transformOrigin 이 손계산 정변환과 같다`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(pageCount = 1))
        PageNavigationGuardHarness.hostEditor(composeTestRule)
        composeTestRule.waitForIdle()
        val viewport = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewport)
        assertWithMessage("전제 — viewport 폭 920 px(1280 − 120 − 240)").that(viewport.width).isEqualTo(920f)
        val h = viewport.height

        val scope = runInnerBoxBlock()

        assertWithMessage("scaleX").that(scope.scaleX).isEqualTo(1f)
        assertWithMessage("scaleY").that(scope.scaleY).isEqualTo(1f)
        assertWithMessage("translationX = (260 − 920)·1").that(scope.translationX).isWithin(TOLERANCE).of(-660f)
        assertWithMessage("translationY = −H/2 − 450 (H=$h)").that(scope.translationY).isWithin(TOLERANCE).of(-h / 2f - 450f)
        assertWithMessage("transformOrigin X = 460 / 2240")
            .that(scope.transformOrigin.pivotFractionX).isWithin(FRACTION_TOLERANCE).of(460f / 2240f)
        assertWithMessage("transformOrigin Y = H / (1800 + 4H) (H=$h)")
            .that(scope.transformOrigin.pivotFractionY).isWithin(FRACTION_TOLERANCE).of(h / (1800f + 4f * h))
        assertWithMessage("블록은 clip 을 켜지 않는다(viewport clip 의 소유는 VIEWPORT_BOX 단독)").that(scope.clip).isFalse()
    }

    /** GRAPHICS_LAYER_BOX 의 람다형 graphicsLayer 블록을 그 노드 크기의 관측 scope 에서 실행해 scope 를 돌려준다. */
    private fun runInnerBoxBlock(): ClipObservationGraphicsLayerScope {
        val node = composeTestRule.onNodeWithTag(EditorCanvasTestTags.GRAPHICS_LAYER_BOX).fetchSemanticsNode()
        val blocks = node.layoutInfo.getModifierInfo().mapNotNull { info ->
            (info.modifier as? InspectableValue)
                ?.takeIf { it.nameFallback == "graphicsLayer" }
                ?.inspectableElements?.firstOrNull { it.name == "block" }?.value
        }
        assertWithMessage("inner Box 의 람다형 graphicsLayer 블록이 정확히 하나여야 한다").that(blocks).hasSize(1)
        @Suppress("UNCHECKED_CAST")
        val block = blocks.single() as (GraphicsLayerScope) -> Unit
        val scope = ClipObservationGraphicsLayerScope(
            size = Size(node.size.width.toFloat(), node.size.height.toFloat()),
            density = 1f,
            fontScale = 1f
        )
        block(scope)
        return scope
    }

    private companion object {
        const val TOLERANCE = 0.01f
        const val FRACTION_TOLERANCE = 1e-6f
    }
}
