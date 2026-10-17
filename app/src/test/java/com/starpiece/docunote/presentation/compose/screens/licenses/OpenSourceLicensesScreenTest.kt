package com.starpiece.docunote.presentation.compose.screens.licenses

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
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
 * [OpenSourceLicensesScreen] · [OpenSourceLicensesContent] Compose UI 단위 테스트.
 *
 * # 검증 시나리오
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | OSL-1 | 실제 자산으로 화면 합성 | 제목과, 고지 전문에 든 폰트 · 아이콘 · 라이선스 · 라이브러리 이름이 보인다 |
 * | OSL-2 | 뒤로가기 탭 | `onNavigateUp` 1회 |
 * | OSL-3 | 읽기 실패 상태 | 실패 문구가 보이고, 읽은 상태에서는 보이지 않는다 |
 * | OSL-4 | 읽는 중 상태 | 진행 표시가 있고 본문이 없다, 읽은 상태에서는 진행 표시가 없다 |
 *
 * OSL-1 의 오라클은 고지 파일 문면의 안정 이름(폰트 패밀리명 · 아이콘 이름 · 라이선스 이름 · 라이브러리 묶음 이름)만
 * 쓴다 — 문장 단위 리터럴은 고지를 고칠 때마다 깨진다. 이 이름들은 자산을 읽어야만 화면에 나타나므로, 화면이 자산이 아닌
 * 다른 원천을 그리거나 읽기에 실패하면 OSL-1 이 실패한다(대조: OSL-3 의 실패 상태에는 본문 이름이 없다).
 *
 * # 테스트 환경
 *
 * Robolectric + `isIncludeAndroidResources = true` 라 앱 자산(`LICENSE.txt`)을 실제로 읽는다. Theme [DocunoteTheme].
 * 읽기는 `Dispatchers.IO` 에서 Compose idling 밖에 끝나므로 `waitForIdle` 만으로는 완료가 보장되지 않는다 — OSL-1 은 진행
 * 표시가 걷힐 때까지 기다린다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h800dp-land")
class OpenSourceLicensesScreenTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val progressBar = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)

    @Test
    fun `OSL-1 실제 자산의 고지 전문을 보인다`() {
        composeTestRule.setContent {
            DocunoteTheme { OpenSourceLicensesScreen(onNavigateUp = {}) }
        }
        // 자산 읽기는 Compose idling 밖(IO)에서 끝난다 — 진행 표시가 걷힐 때까지 기다린 뒤 본다(대기 조건은 오라클이 아니다:
        // 읽기 실패로 끝나도 걷힌다)
        composeTestRule.waitUntil(timeoutMillis = LOAD_TIMEOUT_MS) {
            composeTestRule.onAllNodes(progressBar).fetchSemanticsNodes().isEmpty()
        }

        composeTestRule.onNodeWithText("오픈소스 라이선스").assertIsDisplayed()
        for (name in NOTICE_NAMES) {
            composeTestRule.onNode(hasText(name, substring = true)).assertExists()
        }
    }

    @Test
    fun `OSL-2 뒤로가기는 onNavigateUp 을 한 번 부른다`() {
        var upCount = 0
        composeTestRule.setContent {
            DocunoteTheme {
                OpenSourceLicensesContent(state = LicenseNoticeState.Loaded("x"), onNavigateUp = { upCount++ })
            }
        }
        assertThat(upCount).isEqualTo(0)

        composeTestRule.onNodeWithContentDescription("뒤로가기").performClick()

        assertThat(upCount).isEqualTo(1)
    }

    @Test
    fun `OSL-3 읽기 실패는 실패 문구를 보인다`() {
        var state: LicenseNoticeState by mutableStateOf(LicenseNoticeState.Failed)
        composeTestRule.setContent {
            DocunoteTheme { OpenSourceLicensesContent(state = state, onNavigateUp = {}) }
        }

        composeTestRule.onNodeWithText(FAILED_TEXT).assertIsDisplayed()
        for (name in NOTICE_NAMES) {
            composeTestRule.onAllNodes(hasText(name, substring = true)).assertCountEquals(0)
        }

        // 대조 — 읽은 상태에서는 실패 문구가 없다
        state = LicenseNoticeState.Loaded("x")
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithText(FAILED_TEXT).assertCountEquals(0)
    }

    @Test
    fun `OSL-4 읽는 중에는 진행 표시만 있다`() {
        var state: LicenseNoticeState by mutableStateOf(LicenseNoticeState.Loading)
        composeTestRule.setContent {
            DocunoteTheme { OpenSourceLicensesContent(state = state, onNavigateUp = {}) }
        }

        composeTestRule.onNode(progressBar).assertExists()
        composeTestRule.onAllNodesWithText("본문").assertCountEquals(0)

        // 대조 — 읽은 상태에서는 진행 표시가 없고 본문이 있다
        state = LicenseNoticeState.Loaded("본문")
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodes(progressBar).assertCountEquals(0)
        composeTestRule.onNodeWithText("본문").assertExists()
    }

    private companion object {
        const val FAILED_TEXT = "라이선스 정보를 불러오지 못했습니다"

        /** 자산 읽기 완료 대기 상한. */
        const val LOAD_TIMEOUT_MS = 5_000L

        /** 고지 전문에 있어야 하는 안정 이름 — 폰트 패밀리명 · 아이콘 · 라이선스 · 라이브러리 묶음. */
        val NOTICE_NAMES = listOf(
            "Noto Sans KR",
            "Noto Serif KR",
            "Noto Sans Mono",
            "ink_highlighter",
            "SIL OPEN FONT LICENSE Version 1.1",
            "Apache License",
            "Koin",
            "kotlinx.coroutines",
        )
    }
}
