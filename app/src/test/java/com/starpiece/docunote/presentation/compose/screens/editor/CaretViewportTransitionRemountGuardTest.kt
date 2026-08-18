package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.screens.layers.CursorLayerTestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DOCUNOTE-244 O1 — full-mount viewport 전이 후 caret 노드 재등장 예방 가드.
 *
 * # 예방 라벨 — 이번 회귀의 pre-fix RED 로 계상하지 않는다
 *
 * 본 가드가 관측하는 것은 caret [androidx.compose.foundation.Canvas] 노드(composition 존재)가
 * viewport culling 으로 사라졌다 되돌아오는지 **단독**이다 — "노드 미복귀" 계열 전용 예방 가드다.
 * 이번 회귀(노드는 계속 존재하되 draw layer 격리로 표시가 마지막 record 에 latch 되어 미표시되는
 * 기록-표시 단절 계열)는 본 가드가 원리적으로 관측 불가하다 — Robolectric 은 software draw 경로를
 * 실행하고 draw layer 격리(`GraphicsLayer` invalidate 의미론)를 재현하지 않으므로, 이 가드는
 * 격리 유무와 무관하게 항상 같은 결과를 낸다. **이번 회귀의 pre-fix RED 로 계상하지 않는다.**
 * 관측 축은 composition 노드 존재 단독이다.
 *
 * # fixture 선정 — 산술로 강제된다
 *
 * culling 은 버퍼 없는 순수 Y밴드 교차다([com.starpiece.docunote.presentation.rendering
 * .ViewportManager] 의 `viewportTopContent`/`viewportBottomContent` 교차 판정). scale=1.0 전제
 * (fitScale=1.0, [PageNavigationGuardHarness.assertFitScaleIsOne]) 아래 pan clamp 상한은
 * `cumulativeContentHeightPx − viewportHeightPx` 로 단순화되므로(center-pivot 보정항이 scale=1.0
 * 에서 0), page 0(`[0, PAGE_HEIGHT_PX)`)이 최대 pan 에서 가시 밴드 밖으로 완전히 밀려나려면
 *
 * ```
 * N × PAGE_HEIGHT_PX − viewportHeightPx >= PAGE_HEIGHT_PX
 * ```
 *
 * 이 성립해야 한다. 하네스가 봉인하는 fitScale=1.0 전제(`viewportHeightPx × 0.92 >= PAGE_HEIGHT_PX`
 * → `viewportHeightPx >= 978.3px`)와 root 상한(1280px, `@Config` qualifiers `h1280dp`) 아래,
 * N=2([PageNavigationGuardHarness.buildGrowableDocument])는 `cumulative=1800,
 * maxOffsetY <= 1800 − 978.3 = 821.7 < 900` 이라 **원리적으로 도달 불가**다 — 이 문서로는 중간
 * 부재 단언이 통과할 수 없다. N=3([PageNavigationGuardHarness.buildStaticDocument])은
 * `cumulative=2700, maxOffsetY = 2700 − viewportHeightPx ∈ [1420, 1722] >= 900` 으로 여유 있게
 * 성립하고, cursor 는 [com.starpiece.docunote.application.viewmodel.EditorViewModel] 의
 * `initialCursor`(`pages.first()` 의 첫 단락, `charOffset = 0`)이므로 page 0(이탈 대상 페이지)에
 * 놓인다 — 이탈 페이지와 caret 소재 페이지가 일치한다.
 *
 * # 조립 실증 레그 (⓪) — 별도 단독 [Test]
 *
 * full-mount(실 `LayoutEngine` + 실 Koin 그래프)에서 caret 노드가 emit 되는 관측은 저장소 어디에도
 * 없었다(caret 은 이전까지 `mockk<LayoutEngine>` 직접 호스팅으로만 조립됐다). 실
 * `resolveCaretPosition` 이 null 을 반환하면 [com.starpiece.docunote.presentation.compose.screens
 * .layers.CursorLayer] 의 early-return 으로 노드 자체가 없어 O1 구축이 불성립한다 — 이 레그를
 * 전이 단언과 분리해, 조립 실패가 전이 단언 설계와 뒤섞이지 않게 한다. **실패 시 단언을 약화해
 * GREEN 을 만들지 않는다** — 실패하면 이 Stage 를 NEEDS_WORK 로 표면화하고 caret 조립 성립 조건을
 * 별도 확인한다.
 *
 * # 판별력 확인 절차 (기존 두 격리 가드와 동일 규약)
 *
 * 복귀 swipe(단계 ③ 구동)를 제거하면 최종 `assertExists` 가 RED 여야 한다 — GREEN 이면 본 가드는
 * 노드 복귀를 실제로 보고 있지 않다(중간 부재 단언은 *전이 발생*만 실증할 뿐, 최종 단언이
 * *미복귀*를 잡는지는 증명하지 않는다).
 *
 * @see PageNavigationGuardHarness
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class CaretViewportTransitionRemountGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `⓪ full-mount 에서 caret 노드가 emit 된다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(3)
        PageNavigationGuardHarness.startTestKoin(document)

        PageNavigationGuardHarness.hostEditor(composeTestRule)

        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertExists()
    }

    @Test
    fun `caret 이 viewport 이탈 후 pan 복귀로 재등장한다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(3)
        PageNavigationGuardHarness.startTestKoin(document)

        PageNavigationGuardHarness.hostEditor(composeTestRule)

        // 준비 pan — pointerInput coroutine 을 gesture 로 가동한다
        //   (DocumentGrowthPanGuardTest KDoc "첫 pan 이 필수인 이유" 동형 규약 — 작은 이동으로 충분).
        run {
            val vr = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
            val tx = vr.left + PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f
            composeTestRule.onRoot().performTouchInput {
                swipe(start = Offset(tx, vr.top + 100f), end = Offset(tx, vr.top + 50f), durationMillis = 100)
            }
            composeTestRule.waitForIdle()
        }

        // ① 초기 상태 + 기하 전제 단언 — culling 성립 조건을 프로덕션 clamp 함수 호출 없이
        //   실측 viewportRect 로 먼저 검증한다. fixture·@Config 가 표류하면 이 단언이 먼저
        //   실패해야 한다("도달 불가" != "전이 미발생").
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        val cumulativeHeightPx = 3 * PageNavigationGuardHarness.PAGE_HEIGHT_PX
        assertWithMessage(
            "전제 — page 0 이 최대 pan 에서도 가시 밴드를 완전히 벗어날 수 없다 " +
                "(cumulative=$cumulativeHeightPx, viewportHeight=${viewportRect.height}, " +
                "필요 조건: cumulative − viewportHeight >= ${PageNavigationGuardHarness.PAGE_HEIGHT_PX})"
        ).that((cumulativeHeightPx - viewportRect.height).toDouble())
            .isAtLeast(PageNavigationGuardHarness.PAGE_HEIGHT_PX.toDouble())
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertExists()

        // ② 이탈 — 대형 up-swipe (clamp 흡수 규약, touch x 는 content 폭 안 —
        //   DocumentGrowthPanGuardTest KDoc "터치 hit-test 영역" 동형).
        val touchX = viewportRect.left + PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f
        val departStart = Offset(touchX, viewportRect.top + viewportRect.height - 20f)
        val departEnd = Offset(touchX, departStart.y - (cumulativeHeightPx + viewportRect.height))
        composeTestRule.onRoot().performTouchInput {
            swipe(start = departStart, end = departEnd, durationMillis = 300)
        }
        composeTestRule.waitForIdle()

        // 중간 부재 단언 — culling 발화 실증 (본 가드의 비-vacuous 조건).
        assertWithMessage("전제 — 대형 up-swipe 이후에도 caret 노드가 가시 밴드에 남아 있다(culling 미발화)")
            .that(
                composeTestRule.onAllNodesWithTag(CursorLayerTestTags.CARET_CANVAS)
                    .fetchSemanticsNodes()
            ).isEmpty()

        // ③ 복귀 — 동량 down-swipe (탭 금지 — tap→MoveCursor 라우팅으로 cursor 가 바뀌면
        //   구동자 리셋이 섞여 관측이 오염된다. swipe 는 pan 전용). down 지점(returnStart)은
        //   EditorInputLayer 의 hit-test 영역(content 영역, origin = viewport 좌상단, 세로
        //   min(cumulative, viewportHeight) — pan 으로 이동하지 않는 화면 고정 영역) **안**이어야
        //   한다 — departEnd 는 그 영역 밖(대형 이탈 swipe 의 종점)이라 down 지점으로 쓸 수 없다
        //   (한 번 down 이 잡히면 이후 move 는 좌표가 영역 밖이어도 같은 핸들러가 계속 수신하므로
        //   종점 좌표 자체는 영역 밖이어도 무방하다).
        val returnStart = Offset(touchX, viewportRect.top + 20f)
        val returnEnd = Offset(touchX, returnStart.y + (cumulativeHeightPx + viewportRect.height))
        composeTestRule.onRoot().performTouchInput {
            swipe(start = returnStart, end = returnEnd, durationMillis = 300)
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertExists()
    }
}
