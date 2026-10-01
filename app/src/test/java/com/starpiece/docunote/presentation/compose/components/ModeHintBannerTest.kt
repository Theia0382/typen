package com.starpiece.docunote.presentation.compose.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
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
 * [ModeHintBanner] 실노드 — 받은 안내 문구 · 취소 버튼 라벨을 그대로 보이고, 취소 버튼이 콜백을 부른다.
 *
 * 문구 · 라벨 리터럴은 이 테스트의 지역 값이다 — 배너는 문자열을 해상하지 않고 호출자가 준 값을 그린다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class ModeHintBannerTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `배너 - 받은 안내 문구와 취소 라벨을 보인다`() {
        composeRule.setContent {
            DocunoteTheme {
                ModeHintBanner(message = "이미지를 넣을 위치를 누르세요", cancelLabel = "취소", onCancel = {})
            }
        }

        composeRule.onNodeWithTag(ModeHintBannerTestTags.BANNER).assertIsDisplayed()
        composeRule.onNodeWithText("이미지를 넣을 위치를 누르세요").assertIsDisplayed()
        composeRule.onNodeWithTag(ModeHintBannerTestTags.CANCEL, useUnmergedTree = false)
            .assertTextEquals("취소")
    }

    @Test
    fun `배너 - 취소 버튼을 누르면 취소 콜백이 한 번 불린다`() {
        var cancelCount = 0
        composeRule.setContent {
            DocunoteTheme {
                ModeHintBanner(message = "색을 가져올 곳을 누르세요", cancelLabel = "취소", onCancel = { cancelCount++ })
            }
        }

        composeRule.onNodeWithTag(ModeHintBannerTestTags.CANCEL).performClick()

        assertThat(cancelCount).isEqualTo(1)
    }
}
