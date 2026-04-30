package com.starpiece.docunote.presentation.compose.screens.editor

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
 * [EditorAppBar] Compose UI 단위 테스트 (DOCUNOTE-99 Stage 4 신규).
 *
 * # 검증 시나리오
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | **EAB-1** | displayName 표시 | TopAppBar title 노드 가시 |
 * | **EAB-2** | 뒤로가기 IconButton 클릭 | onNavigateUp 콜백 1회 |
 * | **EAB-3** | saving=true | CircularProgressIndicator 가시 (Robolectric semantics 한계로
 *   tag 검증 대신 onNavigateUp 정상 동작 확인) |
 * | **EAB-4** | overflow ⋮ IconButton 가시 | "더보기" contentDescription 노드 가시 |
 * | **EAB-5** | overflow ⋮ 클릭 → DropdownMenu 노출 | "PDF로 내보내기" 텍스트 가시 |
 * | **EAB-6** | DropdownMenu "PDF로 내보내기" 클릭 → onPdfExport 1회 | onPdfExport 콜백 1회 |
 *
 * # 테스트 환경
 *
 * Robolectric `RobolectricTestRunner` + `@Config(sdk = [33])` + Theme [DocunoteTheme].
 *
 * # SAF / PdfExporter 결선 검증 범위 외
 *
 * 본 테스트는 [EditorAppBar] 의 시그니처 + 메뉴 결선만 검증한다. SAF launcher / PdfExporter
 * 호출 흐름은 [com.starpiece.docunote.presentation.compose.screens.editor.EditorScreenHost]
 * 의 책임 (Robolectric 의 SAF mock 한계로 단위 테스트 영역 외 — DOCUNOTE-141 또는 별도 통합
 * 테스트 영역).
 *
 * @see EditorAppBar
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class EditorAppBarTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /**
     * EAB-1: displayName 텍스트 노드가 가시 영역에 표시된다.
     */
    @Test
    fun EAB1_displayNameIsDisplayed() {
        composeTestRule.setContent {
            DocunoteTheme {
                EditorAppBar(
                    displayName = "테스트 문서",
                    saving = false,
                    onNavigateUp = {},
                    onPdfExport = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithText("테스트 문서")
            .assertIsDisplayed()
    }

    /**
     * EAB-2: 뒤로가기 IconButton (contentDescription="뒤로가기") 클릭 → onNavigateUp 1회.
     */
    @Test
    fun EAB2_navigateUpInvokesCallback() {
        var navigateUpCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                EditorAppBar(
                    displayName = "테스트 문서",
                    saving = false,
                    onNavigateUp = { navigateUpCount++ },
                    onPdfExport = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription("뒤로가기").performClick()
        composeTestRule.waitForIdle()

        assertThat(navigateUpCount).isEqualTo(1)
    }

    /**
     * EAB-3: saving=true 에서도 displayName / 뒤로가기 / 더보기 모두 정상 동작.
     *
     * Robolectric semantics 트리에서 `CircularProgressIndicator` 자체는 별도
     * contentDescription 이 없어 직접 검증이 어렵다. 본 테스트는 saving=true 상태에서도
     * AppBar 의 다른 요소가 정상 노출되는지 (회귀 보호) 검증한다.
     */
    @Test
    fun EAB3_savingStateDoesNotBreakLayout() {
        composeTestRule.setContent {
            DocunoteTheme {
                EditorAppBar(
                    displayName = "저장 중 문서",
                    saving = true,
                    onNavigateUp = {},
                    onPdfExport = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("저장 중 문서").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("뒤로가기").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("더보기").assertIsDisplayed()
    }

    /**
     * EAB-4: overflow ⋮ IconButton (contentDescription="더보기") 가시.
     */
    @Test
    fun EAB4_overflowIconIsDisplayed() {
        composeTestRule.setContent {
            DocunoteTheme {
                EditorAppBar(
                    displayName = "테스트 문서",
                    saving = false,
                    onNavigateUp = {},
                    onPdfExport = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithContentDescription("더보기")
            .assertIsDisplayed()
    }

    /**
     * EAB-5: overflow ⋮ 클릭 → DropdownMenu 노출 → "PDF로 내보내기" 텍스트 가시.
     */
    @Test
    fun EAB5_overflowClickShowsPdfExportItem() {
        composeTestRule.setContent {
            DocunoteTheme {
                EditorAppBar(
                    displayName = "테스트 문서",
                    saving = false,
                    onNavigateUp = {},
                    onPdfExport = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription("더보기").performClick()
        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithText("PDF로 내보내기")
            .assertIsDisplayed()
    }

    /**
     * EAB-6: overflow ⋮ → "PDF로 내보내기" 클릭 → onPdfExport 1회 + onNavigateUp 0회.
     */
    @Test
    fun EAB6_pdfExportItemInvokesOnPdfExport() {
        var navigateUpCount = 0
        var pdfExportCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                EditorAppBar(
                    displayName = "테스트 문서",
                    saving = false,
                    onNavigateUp = { navigateUpCount++ },
                    onPdfExport = { pdfExportCount++ },
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription("더보기").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("PDF로 내보내기").performClick()
        composeTestRule.waitForIdle()

        assertThat(pdfExportCount).isEqualTo(1)
        assertThat(navigateUpCount).isEqualTo(0)
    }
}
