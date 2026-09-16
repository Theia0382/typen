package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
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
 * `EditorInputLayer` hit-test 범위 행동 가드 — content 폭 밖 터치의 pan 도달 **범위**를 잰다.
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
 * # 결선 — `EditorInputLayer` 는 별도 치수 modifier 없이 viewport 전체를 hit-test 한다
 *
 * `EditorInputLayer` 는 자신의 `fillMaxSize()` 로 outer viewport Box 전체를 hit-test 한다 —
 * content 영역으로 좁히는 치수 modifier 를 EditorCanvas 가 넘기지 않는다. 따라서 content 폭 밖
 * 터치도 `awaitFirstDown` 이 정상 해결되어 pan 이 clamp 한계까지 도달한다. content 영역으로
 * hit-test 를 좁히는 결선이었다면 그 밖 터치는 `awaitFirstDown` 이 영원히 미해결이라 pan 이
 * 전혀 발생하지 않았을 것이다(Δ=0) — 본 가드는 그 결선이 아님을 실측으로 봉인한다.
 *
 * # 인접 안전 대조 leg
 *
 * `content 폭 안 터치의 pan 이 clamp 한계까지 도달한다(대조)` 는 같은 문서·같은 swipe 를 content
 * 폭 안(viewport hit-test 범위 안이자 content hit-test 범위 안)의 한 점에서 수행한다. 이 leg 가
 * pre-fix(치수 modifier 로 hit-test 를 좁히던 이전 결선)에서도 GREEN 일 것이라는 판단은
 * **미실측 추론**이다 — content 안 터치는 결선과 무관하게 pan 을 만들고 clamp 산식
 * (ViewportManager)도 Iteration 2 에서 무변경이라 같은 닫힌 형태에 도달했을 것이기 때문이다
 * (DOCUNOTE-223 Iteration 2 Implementation Finalize §6.6-2). 주 leg 의 Δ=0 이 "pan 자체가
 * 전혀 발생하지 않음"이 아니라 "hit-test 범위 밖이라 발생하지 않음"임을 이 대조가 귀속한다.
 *
 * # 오라클 — 닫힌 형태 리터럴 ([DocumentGrowthPanGuardTest] 의 닫힌 형태 기대값 블록 형식)
 *
 * [PageNavigationGuardHarness.assertFitScaleIsOne] 전제(fitScale=1.0) 아래
 * `maxOffsetY = cumulativeContentHeightPx − viewportHeightPx`([PageNavigationGuardHarness] 클래스
 * KDoc "페이지 기하" 의 닫힌 형태 재사용 — production `constrainTransform` 재호출로 기대값을
 * 만드는 순변환 재유도가 아니다) 이므로, up-swipe 가 그 한계를 확실히 넘으면(초과폭은 clamp 가
 * 흡수) 최종 `CONTENT_ANCHOR.localToRoot(Offset.Zero).y` 는
 * `viewportRect.top − (cumulativeContentHeightPx − viewportRect.height)` 로 닫힌다. 부호 단언
 * (pan 이 위로 이동했다, Δ<0)은 보조로만 둔다 — 주 단언은 도달 **범위**(닫힌 리터럴)다. 두 leg
 * 모두 같은 닫힌 형태에 도달해야 한다(터치 x 는 도달 범위에 관여하지 않는다).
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
        val viewportRect = hostAndMeasureViewport()
        val touchX = viewportRect.left + PageNavigationGuardHarness.PAGE_WIDTH_PX + 200f
        assertWithMessage(
            "전제 — 터치 x 가 content 폭 밖이면서 viewport 폭 안이다(입력 레이어가 viewport 규모로 " +
                "넓어지면 닿아야 하는 위치)"
        ).that(touchX.toDouble()).isLessThan((viewportRect.left + viewportRect.width).toDouble())

        assertSwipeReachesClampLimit(viewportRect, touchX)
    }

    @Test
    fun `content 폭 안 터치의 pan 이 clamp 한계까지 도달한다 대조`() {
        val viewportRect = hostAndMeasureViewport()
        // content 폭([PageNavigationGuardHarness.PAGE_WIDTH_PX]) 안의 한 점 — 인접 안전 대조.
        //   [DocumentGrowthPanGuardTest] 의 touchX 산식과 동형이다.
        val touchX = viewportRect.left + PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f

        assertSwipeReachesClampLimit(viewportRect, touchX)
    }

    /** 문서 부팅 + viewport 실측 — 두 leg 공용, touchX 산정 전 전제(fitScale·density)를 봉인한다. */
    private fun hostAndMeasureViewport(): Rect {
        val document = PageNavigationGuardHarness.buildStaticDocument(pageCount = PAGE_COUNT)
        PageNavigationGuardHarness.startTestKoin(document)
        PageNavigationGuardHarness.hostEditor(composeTestRule)

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertDensityIsOne(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        return viewportRect
    }

    /**
     * up-swipe 수행 + 닫힌 형태 도달 판정 — 두 leg 공용, `touchX` 만 leg 마다 가른다(클래스 KDoc
     * "오라클" 절 — 터치 x 는 도달 범위 자체에는 관여하지 않는다).
     */
    private fun assertSwipeReachesClampLimit(viewportRect: Rect, touchX: Float) {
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

        // 주 단언 — EditorInputLayer 가 viewport 전체를 hit-test 하므로 content 폭 밖 터치도 clamp
        //   한계까지 pan 이 도달한다(클래스 KDoc "결선" 절). 치수 modifier 로 hit-test 를 좁히던
        //   이전 결선에서는 awaitFirstDown 미해결로 Δ=0 이었다(pre-fix 실측: Stage 15 Worklog §4).
        assertWithMessage(
            "P37 — touchX=$touchX 터치의 pan 이 새 clamp 한계까지 도달하지 못했다(EditorInputLayer 가 " +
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
