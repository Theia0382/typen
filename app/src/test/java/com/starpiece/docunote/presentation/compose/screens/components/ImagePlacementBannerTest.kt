package com.starpiece.docunote.presentation.compose.screens.components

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
 * [ImagePlacementBanner] 실노드 — 안내 문구 · 취소 버튼 라벨 · 취소 콜백.
 *
 * 문구 리터럴은 이 테스트의 지역 값이다(문자열 리소스를 다시 해상하지 않는다 — 프로덕션과 같은 리소스를
 * 오라클도 해상하면 리소스가 바뀌어도 같은 값끼리 비교돼 판별력이 없다).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class ImagePlacementBannerTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `배너 - 안내 문구와 취소 버튼을 보인다`() {
        composeRule.setContent {
            DocunoteTheme { ImagePlacementBanner(onCancel = {}) }
        }

        composeRule.onNodeWithTag(ImagePlacementBannerTestTags.BANNER).assertIsDisplayed()
        composeRule.onNodeWithText("이미지를 넣을 위치를 누르세요").assertIsDisplayed()
        composeRule.onNodeWithTag(ImagePlacementBannerTestTags.CANCEL, useUnmergedTree = false)
            .assertTextEquals("취소")
    }

    @Test
    fun `배너 - 취소 버튼을 누르면 취소 콜백이 한 번 불린다`() {
        var cancelCount = 0
        composeRule.setContent {
            DocunoteTheme { ImagePlacementBanner(onCancel = { cancelCount++ }) }
        }

        composeRule.onNodeWithTag(ImagePlacementBannerTestTags.CANCEL).performClick()

        assertThat(cancelCount).isEqualTo(1)
    }
}
