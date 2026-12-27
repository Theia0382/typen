package com.starpiece.typen.presentation.compose.navigation

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.testing.compose.LibraryScreenHarness
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 실제 [AppNavHost] 위에서 오픈소스 라이선스 화면으로 가고 돌아오는 이동을 본다.
 *
 * 그래프를 테스트 안에서 다시 선언하지 않는다 — 라이선스 destination 이 앱 그래프에 등록되고 Library 앱 바 더보기 메뉴가
 * 그 이동에 결선됐는지는 실제 호스트를 지나야만 드러난다. 가짜 저장소는 빈 목록으로 시작한다 — 화면의 "더보기" 가 앱 바
 * 버튼 하나다.
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | NAV-1 | Library 더보기 → "오픈소스 라이선스" | 백 스택 `[library, licenses]`, 라이선스 화면 제목 · 고지 본문 노출 |
 * | NAV-2 | 라이선스 화면에서 시스템 back | 백 스택 `[library]` |
 * | NAV-3 | 라이선스 화면 뒤로가기 | 백 스택 `[library]` |
 *
 * 라이선스 화면은 고지 자산을 `Dispatchers.IO` 에서 Compose idling 밖에 읽는다 — NAV-1 은 본문을 보기 전에 진행 표시가
 * 걷힐 때까지 기다린다.
 *
 * 외부 열기(라이선스 화면 위에서 Editor 를 여는 경우)는 Editor destination 이 편집 스코프 전체를 요구해 여기서 다루지
 * 않는다 — 스택 규칙은 [NavigationGuardsTest] 와 실기기 검증이 본다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h800dp-land")
class AppNavHostLicensesRouteTest : BaseTest() {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val harness = LibraryScreenHarness()

    @After
    fun tearDown() {
        harness.close()
    }

    private fun routes(): List<String> =
        harness.navController.currentBackStack.value.mapNotNull { it.destination.route }

    private fun openLicenses() {
        composeTestRule.onNodeWithContentDescription("더보기").performClick()
        composeTestRule.onNodeWithText("오픈소스 라이선스").performClick()
        composeTestRule.waitForIdle()
    }

    @Test
    fun `NAV-1 Library 더보기 메뉴는 라이선스 화면을 연다`() {
        harness.setAppNavHost(composeTestRule)
        composeTestRule.waitForIdle()
        assertThat(routes()).containsExactly("library")

        openLicenses()

        assertThat(routes()).containsExactly("library", "licenses").inOrder()
        composeTestRule.waitUntil(timeoutMillis = LOAD_TIMEOUT_MS) {
            composeTestRule.onAllNodes(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate))
                .fetchSemanticsNodes().isEmpty()
        }
        composeTestRule.onNodeWithText("오픈소스 라이선스").assertExists()
        composeTestRule.onNode(hasText("SIL OPEN FONT LICENSE Version 1.1", substring = true)).assertExists()
    }

    @Test
    fun `NAV-2 시스템 back 은 Library 로 돌아간다`() {
        harness.setAppNavHost(composeTestRule)
        composeTestRule.waitForIdle()
        openLicenses()
        assertThat(routes()).containsExactly("library", "licenses").inOrder()

        composeTestRule.runOnUiThread { composeTestRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeTestRule.waitForIdle()

        assertThat(routes()).containsExactly("library")
    }

    @Test
    fun `NAV-3 라이선스 화면 뒤로가기는 Library 로 돌아간다`() {
        harness.setAppNavHost(composeTestRule)
        composeTestRule.waitForIdle()
        openLicenses()
        assertThat(routes()).containsExactly("library", "licenses").inOrder()

        composeTestRule.onNodeWithContentDescription("뒤로가기").performClick()
        composeTestRule.waitForIdle()

        assertThat(routes()).containsExactly("library")
    }

    private companion object {
        /** 고지 자산 읽기 완료 대기 상한. */
        const val LOAD_TIMEOUT_MS = 5_000L
    }
}
