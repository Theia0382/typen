package com.starpiece.typen.presentation.compose.navigation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.presentation.compose.util.rememberResumedOnly
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 이동 입력의 재진입 가드([rememberResumedOnly])와 외부 열기 스택 규칙([openEditorReplacingStack])을 실제
 * `NavHost`(destination 전환 미지정 — Compose Navigation 기본 전환) 위에서 본다.
 *
 * 연타는 Compose 시계를 멈추고(`autoAdvance = false`) 첫 입력 뒤 85 ms 만 진행한 다음 같은 노드를 다시 눌러
 * 재현한다 — 2026-09-27 실기기에서 결함이 재현된 탭 간격이다. 85 ms 시점에 나가는 화면이 아직 합성돼 있음을
 * 먼저 단언해, 두 번째 입력이 실제로 나가는 화면에 닿는 조건에서 가드를 잰다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class NavigationGuardsTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var navController: NavHostController

    private fun routes(): List<String> =
        navController.currentBackStack.value.mapNotNull { it.destination.route }

    /** a → b → c 세 destination. 각 화면의 버튼은 가드를 지난 이동이다. */
    private fun setGuardedGraph() {
        composeTestRule.setContent {
            navController = rememberNavController()
            NavHost(navController = navController, startDestination = "a") {
                composable("a") {
                    val go = rememberResumedOnly { navController.navigate("b") }
                    Box(Modifier.size(100.dp).testTag("a-go").clickable { go() })
                }
                composable("b") {
                    val go = rememberResumedOnly { navController.navigate("c") }
                    val up = rememberResumedOnly { navController.popBackStack() }
                    // 두 버튼이 겹치면 위의 것이 탭을 받는다 — 세로로 나눠 각자 자기 탭만 받게 한다. 또 a 의 버튼
                    // 자리(위쪽 100 dp)를 비워, 전환 중 a-go 를 누른 탭이 들어오는 b 가 아니라 나가는 a 에만 닿게 한다
                    Column(Modifier.padding(top = 200.dp)) {
                        Box(Modifier.size(100.dp).testTag("b-go").clickable { go() })
                        Box(Modifier.size(100.dp).testTag("b-up").clickable { up() })
                    }
                }
                composable("c") {
                    Box(Modifier.size(100.dp).testTag("c-screen"))
                }
            }
        }
    }

    private fun settle() {
        composeTestRule.mainClock.advanceTimeBy(SETTLE_MS)
        composeTestRule.waitForIdle()
    }

    @Test
    fun `G1a - 나가는 화면의 연타는 이동을 한 번만 낸다`() {
        composeTestRule.mainClock.autoAdvance = false
        setGuardedGraph()
        settle()

        composeTestRule.onNodeWithTag("a-go").performClick()
        composeTestRule.mainClock.advanceTimeBy(DOUBLE_TAP_GAP_MS)
        composeTestRule.onNodeWithTag("a-go").assertExists()
        composeTestRule.onNodeWithTag("a-go").performClick()
        settle()

        assertThat(routes()).containsExactly("a", "b").inOrder()
    }

    @Test
    fun `G1a 대조 - 진입이 끝난 화면의 이동 입력은 실행된다`() {
        composeTestRule.mainClock.autoAdvance = false
        setGuardedGraph()
        settle()

        composeTestRule.onNodeWithTag("a-go").performClick()
        settle()
        composeTestRule.onNodeWithTag("b-go").performClick()
        settle()

        assertThat(routes()).containsExactly("a", "b", "c").inOrder()
    }

    @Test
    fun `G1b - 위로 이동 연타는 시작 destination 까지 꺼내지 않는다`() {
        composeTestRule.mainClock.autoAdvance = false
        setGuardedGraph()
        settle()
        composeTestRule.onNodeWithTag("a-go").performClick()
        settle()

        composeTestRule.onNodeWithTag("b-up").performClick()
        composeTestRule.mainClock.advanceTimeBy(DOUBLE_TAP_GAP_MS)
        composeTestRule.onNodeWithTag("b-up").assertExists()
        composeTestRule.onNodeWithTag("b-up").performClick()
        settle()

        assertThat(routes()).containsExactly("a")
        assertThat(navController.currentDestination?.route).isEqualTo("a")
    }

    @Test
    fun `G1b 대조 - 위로 이동 한 번은 직전 항목으로 간다`() {
        composeTestRule.mainClock.autoAdvance = false
        setGuardedGraph()
        settle()
        composeTestRule.onNodeWithTag("a-go").performClick()
        settle()

        composeTestRule.onNodeWithTag("b-up").performClick()
        settle()

        assertThat(routes()).containsExactly("a")
    }

    /** library · editor/{itemId} 만 담은 테스트 그래프 — 외부 열기 스택 규칙이 닿는 앱 라우트이고, 앱 그래프의 다른 destination 은 두지 않는다. */
    private fun setAppRouteGraph() {
        composeTestRule.setContent {
            navController = rememberNavController()
            NavHost(navController = navController, startDestination = AppRoutes.LIBRARY) {
                composable(AppRoutes.LIBRARY) { Box(Modifier.size(100.dp)) }
                composable(
                    route = AppRoutes.EDITOR_PATTERN,
                    arguments = listOf(navArgument(AppRoutes.EDITOR_ARG_ITEM_ID) { type = NavType.StringType }),
                ) { Box(Modifier.size(100.dp)) }
            }
        }
        composeTestRule.waitForIdle()
    }

    @Test
    fun `G1c - Editor 위에서 외부 열기는 Library 위로 교체한다`() {
        setAppRouteGraph()
        composeTestRule.runOnIdle { navController.navigate("editor/A") }
        composeTestRule.runOnIdle { navController.openEditorReplacingStack("B") }
        composeTestRule.waitForIdle()

        assertThat(routes()).containsExactly("library", "editor/{itemId}").inOrder()
        assertThat(navController.currentBackStackEntry?.arguments?.getString("itemId")).isEqualTo("B")
    }

    @Test
    fun `G1c 대조 - Library 에서 외부 열기는 그 위에 연다`() {
        setAppRouteGraph()
        composeTestRule.runOnIdle { navController.openEditorReplacingStack("B") }
        composeTestRule.waitForIdle()

        assertThat(routes()).containsExactly("library", "editor/{itemId}").inOrder()
        assertThat(navController.currentBackStackEntry?.arguments?.getString("itemId")).isEqualTo("B")
    }

    private companion object {
        /** 2026-09-27 실기기에서 결함이 재현된 탭 간격 */
        const val DOUBLE_TAP_GAP_MS = 85L

        /** 기본 전환(700 ms)을 넉넉히 넘기는 진행량 */
        const val SETTLE_MS = 2_000L
    }
}
