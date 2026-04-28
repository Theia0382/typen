package com.starpiece.docunote.presentation.compose.screens.library

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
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
 * [LibraryAppBar] Compose UI 단위 테스트 (DOCUNOTE-137 Stage 3, Planning §6.3.1).
 *
 * # 검증 시나리오
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | LAB-1 | 제목 표시 | "라이브러리" 텍스트 노드 노출 |
 * | LAB-2 | Import IconButton 클릭 | onImport 1회 호출 |
 *
 * # 테스트 환경
 *
 * Robolectric `RobolectricTestRunner` + `@Config(sdk = [33])` + Theme [DocunoteTheme]
 * (DOCUNOTE-136 / DOCUNOTE-137 Stage 2 패턴 계승).
 *
 * # ContentDescription 정책
 *
 * Import IconButton 의 `contentDescription = "가져오기"` (LibraryAppBar.kt 참조).
 * 본 테스트는 a11y 의도와 동일한 한글 라벨로 검증한다.
 *
 * @see LibraryAppBar
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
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
                LibraryAppBar(onImport = {})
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
                LibraryAppBar(onImport = { importCount++ })
            }
        }

        composeTestRule
            .onNodeWithContentDescription("가져오기")
            .performClick()

        composeTestRule.waitForIdle()

        assertThat(importCount).isEqualTo(1)
    }
}
