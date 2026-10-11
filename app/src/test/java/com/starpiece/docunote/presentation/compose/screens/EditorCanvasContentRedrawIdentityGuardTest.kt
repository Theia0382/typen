package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.screens.editor.PageNavigationGuardHarness
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 편집 화면 콘텐츠 Canvas([EditorCanvasTestTags.CONTENT_CANVAS])가 가시 페이지가 그대로인 viewport 조작에서 다시
 * 기록되지 않는다는 구조 가드.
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
 * `Docunote:renderViewport` 구간 횟수다.
 *
 * # fixture
 *
 * [PageNavigationGuardHarness] 의 실 편집 화면 조립(400 × 900 px 페이지 3 장, density 1.0, 진입 배율 1.0)이다. 배율
 * 1.0 에서 화면 root Y = viewport top − content offsetY 이므로, 가시 페이지는 content 구간 `[viewportTop − anchorRootY,
 * + viewport 높이]` 와 교차하는 페이지다(페이지 i 의 content 구간 `[900 i, 900 (i + 1)]`). 이 손계산으로 조작 전후의 가시
 * 페이지 집합을 자기 단언한다.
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

    private fun contentDrawElement(): Any {
        val elements = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.CONTENT_CANVAS, useUnmergedTree = true)
            .fetchSemanticsNode()
            .layoutInfo.getModifierInfo()
            .map { it.modifier }
            .filter { it.javaClass.simpleName == "DrawBehindElement" }
        assertWithMessage("전제 — 콘텐츠 Canvas 노드에 drawBehind 원소가 정확히 하나 있어야 한다")
            .that(elements).hasSize(1)
        return elements.single()
    }

    /** 배율 1.0 손계산 — content 구간 `[viewportTop − anchorRootY, + viewport 높이]` 와 교차하는 페이지 번호(0 부터). */
    private fun visiblePageIndices(viewport: Rect): List<Int> {
        val start = viewport.top - PageNavigationGuardHarness.contentAnchorRootY(composeTestRule)
        val end = start + viewport.height
        return (0 until PAGE_COUNT).filter { index ->
            val pageTop = index * PAGE_HEIGHT_PX
            maxOf(start, pageTop) < minOf(end, pageTop + PAGE_HEIGHT_PX)
        }
    }

    private companion object {
        const val PAGE_COUNT = 3

        /** 하네스 페이지 높이(px) — [PageNavigationGuardHarness.PAGE_HEIGHT_PX] 와 같은 손계산 리터럴. */
        const val PAGE_HEIGHT_PX = 900f

        /** 가시 페이지 집합을 바꾸지 않는 작은 pan 거리(px) — 진입 배치에서 다음 페이지 경계까지는 수백 px 남는다. */
        const val SMALL_PAN_PX = 100f

        /** swipe 시작 · 끝을 viewport 가장자리에서 띄우는 거리(px). */
        const val SWIPE_EDGE_INSET_PX = 20f
    }
}
