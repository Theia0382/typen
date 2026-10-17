package com.starpiece.docunote.presentation.compose.screens.library

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [LibraryAppBar] Compose UI 단위 테스트.
 *
 * # 검증 시나리오
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | LAB-1 | 제목 표시 | "라이브러리" 텍스트 노드 노출 |
 * | LAB-2 | Import IconButton 클릭 | onImport 1회 호출 |
 * | LAB-3 | 더보기 → "오픈소스 라이선스" 클릭 | onOpenLicenses 1회 호출, 메뉴 닫힘 |
 * | LAB-4 | 더보기 버튼 위치 | 가져오기 버튼의 오른쪽(앱 바 동작의 맨 오른쪽) |
 *
 * # 테스트 환경
 *
 * Robolectric `RobolectricTestRunner` + 전역 SDK(`robolectric.properties`) + Theme [DocunoteTheme]
 * (기존 패턴 계승).
 *
 * # ContentDescription 정책
 *
 * Import IconButton 의 `contentDescription = "가져오기"`, 더보기 IconButton 의 `contentDescription = "더보기"`
 * (LibraryAppBar.kt 참조).
 * 본 테스트는 a11y 의도와 동일한 한글 라벨로 검증한다.
 *
 * @see LibraryAppBar
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class LibraryAppBarTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /**
     * LAB-1: AppBar 의 제목 "라이브러리" 가 가시 영역에 표시된다.
     */
    @Test
    fun LAB1_titleIsDisplayed() {
        composeTestRule.setContent {
            DocunoteTheme {
                LibraryAppBar(onImport = {}, onOpenLicenses = {})
            }
        }

        composeTestRule
            .onNodeWithText("라이브러리")
            .assertIsDisplayed()
    }

    /**
     * LAB-2: Import IconButton 클릭 → onImport 콜백 1회 호출.
     */
    @Test
    fun LAB2_importIconClickInvokesOnImport() {
        var importCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryAppBar(onImport = { importCount++ }, onOpenLicenses = {})
            }
        }

        composeTestRule
            .onNodeWithContentDescription("가져오기")
            .performClick()

        composeTestRule.waitForIdle()

        assertThat(importCount).isEqualTo(1)
    }

    /**
     * LAB-3: 더보기 → "오픈소스 라이선스" 클릭 → onOpenLicenses 1회 호출, 메뉴가 닫힌다.
     */
    @Test
    fun LAB3_moreMenuLicensesItemInvokesOnOpenLicenses() {
        var licensesCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryAppBar(onImport = {}, onOpenLicenses = { licensesCount++ })
            }
        }

        // 대조 — 메뉴를 열기 전에는 항목이 없다
        composeTestRule.onAllNodesWithText("오픈소스 라이선스").assertCountEquals(0)

        composeTestRule.onNodeWithContentDescription("더보기").performClick()
        composeTestRule.onNodeWithText("오픈소스 라이선스").performClick()
        composeTestRule.waitForIdle()

        assertThat(licensesCount).isEqualTo(1)
        composeTestRule.onAllNodesWithText("오픈소스 라이선스").assertCountEquals(0)
    }

    /**
     * LAB-4: 더보기 버튼은 가져오기 버튼의 오른쪽 — 앱 바 동작의 맨 오른쪽이다.
     */
    @Test
    fun LAB4_moreButtonIsRightOfImport() {
        composeTestRule.setContent {
            DocunoteTheme {
                LibraryAppBar(onImport = {}, onOpenLicenses = {})
            }
        }

        val importBounds = composeTestRule.onNodeWithContentDescription("가져오기").getUnclippedBoundsInRoot()
        val moreBounds = composeTestRule.onNodeWithContentDescription("더보기").getUnclippedBoundsInRoot()

        assertThat(moreBounds.left.value).isAtLeast(importBounds.right.value)
    }
}
