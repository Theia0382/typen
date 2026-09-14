package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.screens.EditorCanvasTestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * P37(`EditorInputLayer` 의 `layerWidthHeightModifier` 제거) 행동 가드 — content 폭 밖 터치의 pan
 * 도달 **범위**를 잰다(P1 의 K-1 입력 도달 영역 자동 대응).
 *
 * # 무엇을 재는가
 *
 * 실 [EditorScreenHost] 조립([PageNavigationGuardHarness.hostEditor] — 실 VM·실 입력 레이어) 위에서
 * 3 페이지 정적 문서([PageNavigationGuardHarness.buildStaticDocument], 400×900px 페이지, cum
 * 2,700px > viewport 높이)를 부팅하고, **content 폭([PageNavigationGuardHarness.PAGE_WIDTH_PX] =
 * 400px) 밖**(viewport 정중앙 방향, `+200px`)에서 큰 up-swipe 를 수행한 뒤
 * [EditorCanvasTestTags.CONTENT_ANCHOR] 의 `localToRoot` 로 pan 이 clamp 한계까지 도달하는지를
 * 판정한다.
 *
 * # 현행(pre-fix) 결선 — `layerWidthHeightModifier`
 *
 * `EditorInputLayer` 는 outer viewport Box 전체가 아니라 **content 영역**(가로
 * [PageNavigationGuardHarness.PAGE_WIDTH_PX], 세로 `min(cumulativeContentHeightPx,
 * viewportHeightPx)`, origin = viewport 좌상단)만 hit-test 한다 — `EditorCanvas.kt` 의
 * `layerWidthHeightModifier`(P37 이 제거 대상)가 [EditorInputLayer] 자신의 `fillMaxSize()` 보다
 * 우선 제약한다([DocumentGrowthPanGuardTest] 가 실측으로 확인한 전제 — "터치 hit-test 영역"
 * 절). 터치 x 가 그 content 폭 밖이면 `awaitFirstDown` 이 영원히 미해결이라 pan 이 전혀
 * 발생하지 않는다(Δ=0) — 본 가드의 pre-fix RED 관측형이다.
 *
 * # 오라클 — 닫힌 형태 리터럴 ([DocumentGrowthPanGuardTest.kt:195-201] 형식)
 *
 * [PageNavigationGuardHarness.assertFitScaleIsOne] 전제(fitScale=1.0) 아래
 * `maxOffsetY = cumulativeContentHeightPx − viewportHeightPx`([PageNavigationGuardHarness] 클래스
 * KDoc "페이지 기하" 의 닫힌 형태 재사용 — production `constrainTransform` 재호출로 기대값을
 * 만드는 순변환 재유도가 아니다) 이므로, up-swipe 가 그 한계를 확실히 넘으면(초과폭은 clamp 가
 * 흡수) 최종 `CONTENT_ANCHOR.localToRoot(Offset.Zero).y` 는
 * `viewportRect.top − (cumulativeContentHeightPx − viewportRect.height)` 로 닫힌다. 부호 단언
 * (pan 이 위로 이동했다, Δ<0)은 보조로만 둔다 — 주 단언은 도달 **범위**(닫힌 리터럴)다.
 *
 * @see PageNavigationGuardHarness
 * @see DocumentGrowthPanGuardTest
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class InputLayerViewportReachGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `content 폭 밖 터치의 pan 이 clamp 한계까지 도달한다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(pageCount = 3)
        PageNavigationGuardHarness.startTestKoin(document)
        PageNavigationGuardHarness.hostEditor(composeTestRule)

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        fun anchorRootY(): Float = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode()
            .layoutInfo.coordinates.localToRoot(Offset.Zero).y

        val anchorRootYBeforePan = anchorRootY()

        val cumulativeContentHeightPx = PAGE_COUNT * PageNavigationGuardHarness.PAGE_HEIGHT_PX
        assertWithMessage(
            "전제 — cum 높이($cumulativeContentHeightPx)가 viewport 높이(${viewportRect.height}) 이하다" +
                "(pan 자체가 무의미해진다)"
        ).that(cumulativeContentHeightPx.toDouble()).isGreaterThan(viewportRect.height.toDouble())

        // content 폭([PageNavigationGuardHarness.PAGE_WIDTH_PX]) 밖(+200px, viewport 정중앙 방향) 터치.
        val touchX = viewportRect.left + PageNavigationGuardHarness.PAGE_WIDTH_PX + 200f
        assertWithMessage("전제 — 터치 x 가 viewport 폭 밖이다(hit-test 영역과 무관한 위치)")
            .that(touchX.toDouble()).isLessThan((viewportRect.left + viewportRect.width).toDouble())

        val startPos = Offset(touchX, viewportRect.top + viewportRect.height - 20f)
        val endPos = Offset(touchX, startPos.y - (cumulativeContentHeightPx + viewportRect.height))
        composeTestRule.onRoot().performTouchInput {
            swipe(start = startPos, end = endPos, durationMillis = 300)
        }
        composeTestRule.waitForIdle()

        val anchorRootYAfterPan = anchorRootY()

        // scale=1.0 전제 → clamp maxOffsetY = cum - viewportHeight (PageNavigationGuardHarness
        //   클래스 KDoc "페이지 기하" 의 닫힌 형태).
        val expectedOffsetYPostFix = (cumulativeContentHeightPx - viewportRect.height).coerceAtLeast(0f)
        val expectedRootYPostFix = viewportRect.top - expectedOffsetYPostFix

        // 이 지점이 절사 도입 후 전용 주 단언 — 절사 미도입 현재 HEAD 는 pan 전후 anchorRootY 가 불변(Δ=0,
        //   awaitFirstDown 미해결)이라 RED 다(클래스 KDoc "현행(pre-fix) 결선" 참조).
        assertWithMessage(
            "P37 — content 폭 밖 터치의 pan 이 새 clamp 한계까지 도달하지 못했다(EditorInputLayer 가 " +
                "여전히 content 폭만 hit-test 한다). pan 전=$anchorRootYBeforePan, pan 후=" +
                "$anchorRootYAfterPan, 기대(viewport 전체 hit-test 후) root Y=$expectedRootYPostFix"
        ).that(anchorRootYAfterPan.toDouble()).isWithin(1.0).of(expectedRootYPostFix.toDouble())

        // 보조 단언 — 부호(pan 이 위로 이동했다, Δ<0). 주 단언은 위 닫힌 리터럴이다.
        assertWithMessage(
            "보조 — pan 이 위로 이동하지 않았다(Δ=${anchorRootYAfterPan - anchorRootYBeforePan} ≥ 0)"
        ).that((anchorRootYAfterPan - anchorRootYBeforePan).toDouble()).isLessThan(0.0)
    }

    private companion object {
        const val PAGE_COUNT: Int = 3
    }
}
