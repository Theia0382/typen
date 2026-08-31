package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.autosave.SavingState
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [EditorAppBar] Compose UI 단위 테스트.
 *
 * # 검증 시나리오
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | **EAB-1** | displayName 표시 | TopAppBar title 노드 가시 |
 * | **EAB-2** | 뒤로가기 IconButton 클릭 | onNavigateUp 콜백 1회 |
 * | **EAB-3** | savingState=Saving | CircularProgressIndicator 가시 (Robolectric semantics 한계로
 *   tag 검증 대신 onNavigateUp 정상 동작 확인 — 레이아웃 무파손 단언) |
 * | **EAB-4** | overflow ⋮ IconButton 가시 | "더보기" contentDescription 노드 가시 |
 * | **EAB-5** | overflow ⋮ 클릭 → DropdownMenu 노출 | "PDF로 내보내기" 텍스트 가시 |
 * | **EAB-6** | DropdownMenu "PDF로 내보내기" 클릭 → onPdfExport 1회 | onPdfExport 콜백 1회 |
 * | **EAB-7** | canUndo=false → Undo 버튼 disabled | "실행 취소" 노드 assertIsNotEnabled |
 * | **EAB-8** | canUndo=true → Undo 버튼 enabled + click → onUndo 1회 | enabled + 콜백 1회 |
 * | **EAB-9** | canRedo=false → Redo 버튼 disabled | "다시 실행" 노드 assertIsNotEnabled |
 * | **EAB-10** | canRedo=true → Redo 버튼 enabled + click → onRedo 1회 | enabled + 콜백 1회 |
 * | **EAB-11** | savingState=Idle | 저장 실패 contentDescription 노드 부재 (`assertDoesNotExist`) —
 *   3-상태 중 무표시 축 |
 * | **EAB-12** | savingState=Error | 저장 실패 contentDescription 노드 가시 (`onNodeWithContentDescription`
 *   실행형 단언 — Error 는 [CircularProgressIndicator] 와 달리 semantics 를 노출해 자동 가드 가능) |
 *
 * # 테스트 환경
 *
 * Robolectric `RobolectricTestRunner` + `@Config(sdk = [33])` + Theme [DocunoteTheme].
 *
 * # SAF / PdfExporter 결선 검증 범위 외
 *
 * 본 테스트는 [EditorAppBar] 의 시그니처 + 메뉴 결선만 검증한다. SAF launcher / PdfExporter
 * 호출 흐름은 [com.starpiece.docunote.presentation.compose.screens.editor.EditorScreenHost]
 * 의 책임 (Robolectric 의 SAF mock 한계로 단위 테스트 범위 밖 — 별도 통합
 * 테스트). Undo/Redo 의 host end-to-end (StateFlow → dispatch → 원복) 도 동일하게
 * 별도 instrumented/manual 검증 영역이며, 본 테스트는 enabled-gating 바인딩 + 클릭 콜백만
 * 검증한다.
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
                    savingState = SavingState.Idle,
                    canUndo = true,
                    canRedo = true,
                    onUndo = {},
                    onRedo = {},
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
                    savingState = SavingState.Idle,
                    canUndo = true,
                    canRedo = true,
                    onUndo = {},
                    onRedo = {},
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
     * EAB-3: savingState=Saving 에서도 displayName / 뒤로가기 / 더보기 모두 정상 동작.
     *
     * Robolectric semantics 트리에서 `CircularProgressIndicator` 자체는 별도
     * contentDescription 이 없어 직접 검증이 어렵다. 본 테스트는 Saving 상태에서도
     * AppBar 의 다른 요소가 정상 노출되는지 (회귀 보호, 레이아웃 무파손) 검증하고,
     * 오류 아이콘이 나타나지 않음을 함께 단언한다 — 이로써 3-상태 전 축(Idle/Saving/Error)
     * 에서 오류 아이콘의 가시/부재가 결정된 상태로 고정된다.
     */
    @Test
    fun EAB3_savingStateDoesNotBreakLayout() {
        composeTestRule.setContent {
            DocunoteTheme {
                EditorAppBar(
                    displayName = "저장 중 문서",
                    savingState = SavingState.Saving,
                    canUndo = true,
                    canRedo = true,
                    onUndo = {},
                    onRedo = {},
                    onNavigateUp = {},
                    onPdfExport = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("저장 중 문서").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("뒤로가기").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("더보기").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("저장 실패 — 마지막 변경이 저장되지 않았습니다").assertDoesNotExist()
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
                    savingState = SavingState.Idle,
                    canUndo = true,
                    canRedo = true,
                    onUndo = {},
                    onRedo = {},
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
                    savingState = SavingState.Idle,
                    canUndo = true,
                    canRedo = true,
                    onUndo = {},
                    onRedo = {},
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
                    savingState = SavingState.Idle,
                    canUndo = true,
                    canRedo = true,
                    onUndo = {},
                    onRedo = {},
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

    /**
     * EAB-7: canUndo=false → Undo 버튼 (contentDescription="실행 취소") disabled.
     *
     * Material 3 `IconButton.enabled` 가 disabled 상태를 직접 구동 — 빈 UndoStack 진입 시
     * 버튼이 회색(disabled) 으로 표시됨을 semantics 트리로 검증.
     */
    @Test
    fun EAB7_undoDisabledWhenCannotUndo() {
        composeTestRule.setContent {
            DocunoteTheme {
                EditorAppBar(
                    displayName = "테스트 문서",
                    savingState = SavingState.Idle,
                    canUndo = false,
                    canRedo = false,
                    onUndo = {},
                    onRedo = {},
                    onNavigateUp = {},
                    onPdfExport = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription("실행 취소").assertIsNotEnabled()
    }

    /**
     * EAB-8: canUndo=true → Undo 버튼 enabled + 클릭 → onUndo 1회 + onRedo 0회.
     */
    @Test
    fun EAB8_undoEnabledAndClickInvokesOnUndo() {
        var undoCount = 0
        var redoCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                EditorAppBar(
                    displayName = "테스트 문서",
                    savingState = SavingState.Idle,
                    canUndo = true,
                    canRedo = false,
                    onUndo = { undoCount++ },
                    onRedo = { redoCount++ },
                    onNavigateUp = {},
                    onPdfExport = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription("실행 취소").assertIsEnabled()
        composeTestRule.onNodeWithContentDescription("실행 취소").performClick()
        composeTestRule.waitForIdle()

        assertThat(undoCount).isEqualTo(1)
        assertThat(redoCount).isEqualTo(0)
    }

    /**
     * EAB-9: canRedo=false → Redo 버튼 (contentDescription="다시 실행") disabled.
     */
    @Test
    fun EAB9_redoDisabledWhenCannotRedo() {
        composeTestRule.setContent {
            DocunoteTheme {
                EditorAppBar(
                    displayName = "테스트 문서",
                    savingState = SavingState.Idle,
                    canUndo = false,
                    canRedo = false,
                    onUndo = {},
                    onRedo = {},
                    onNavigateUp = {},
                    onPdfExport = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription("다시 실행").assertIsNotEnabled()
    }

    /**
     * EAB-10: canRedo=true → Redo 버튼 enabled + 클릭 → onRedo 1회 + onUndo 0회.
     */
    @Test
    fun EAB10_redoEnabledAndClickInvokesOnRedo() {
        var undoCount = 0
        var redoCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                EditorAppBar(
                    displayName = "테스트 문서",
                    savingState = SavingState.Idle,
                    canUndo = false,
                    canRedo = true,
                    onUndo = { undoCount++ },
                    onRedo = { redoCount++ },
                    onNavigateUp = {},
                    onPdfExport = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription("다시 실행").assertIsEnabled()
        composeTestRule.onNodeWithContentDescription("다시 실행").performClick()
        composeTestRule.waitForIdle()

        assertThat(redoCount).isEqualTo(1)
        assertThat(undoCount).isEqualTo(0)
    }

    /**
     * EAB-11: savingState=Idle → 저장 실패 contentDescription 노드 부재.
     *
     * 3-상태 표시 가드의 무표시 축 — [SavingState.Idle] 은 spinner / 오류 아이콘 어느 쪽도
     * 렌더하지 않는다. 부정 단언 단독은 "AppBar 가 아예 조립되지 않은" 상태도 통과시키므로,
     * AppBar 가 실제로 렌더된 상태에서의 부재임을 양성 앵커로 함께 고정한다.
     */
    @Test
    fun EAB11_idleStateShowsNoFailureIcon() {
        composeTestRule.setContent {
            DocunoteTheme {
                EditorAppBar(
                    displayName = "테스트 문서",
                    savingState = SavingState.Idle,
                    canUndo = true,
                    canRedo = true,
                    onUndo = {},
                    onRedo = {},
                    onNavigateUp = {},
                    onPdfExport = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        // 양성 앵커 — AppBar 가 실제로 렌더된 상태임을 먼저 고정한다.
        composeTestRule.onNodeWithText("테스트 문서").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("더보기").assertIsDisplayed()

        composeTestRule
            .onNodeWithContentDescription("저장 실패 — 마지막 변경이 저장되지 않았습니다")
            .assertDoesNotExist()
    }

    /**
     * EAB-12: savingState=Error → 저장 실패 contentDescription 노드 가시.
     *
     * [SavingState.Error] 는 [CircularProgressIndicator] 와 달리 contentDescription 을
     * 부여하므로 `onNodeWithContentDescription` 실행형 단언이 가능하다 — AC2-a 표시 결선의
     * 자동 가드.
     */
    @Test
    fun EAB12_errorStateShowsFailureIcon() {
        composeTestRule.setContent {
            DocunoteTheme {
                EditorAppBar(
                    displayName = "테스트 문서",
                    savingState = SavingState.Error("디스크 공간 부족", snapshotPreserved = true, settled = true, failedVersion = 1L),
                    canUndo = true,
                    canRedo = true,
                    onUndo = {},
                    onRedo = {},
                    onNavigateUp = {},
                    onPdfExport = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithContentDescription("저장 실패 — 마지막 변경이 저장되지 않았습니다")
            .assertIsDisplayed()
    }

    /**
     * EAB-12b: savingState=Error(settled=false)(1차 전이 값)에서도 저장 실패
     * contentDescription 노드가 가시 — 표출 유예(seam 이 `settled` 확정값만 골라 Snackbar 를
     * 접는다)와 무관하게 AppBar 는 실패 즉시 반응해야 한다는 계약의 가드다.
     */
    @Test
    fun EAB12b_unsettledErrorStateStillShowsFailureIcon() {
        composeTestRule.setContent {
            DocunoteTheme {
                EditorAppBar(
                    displayName = "테스트 문서",
                    savingState = SavingState.Error("디스크 공간 부족", snapshotPreserved = null, settled = false, failedVersion = 1L),
                    canUndo = true,
                    canRedo = true,
                    onUndo = {},
                    onRedo = {},
                    onNavigateUp = {},
                    onPdfExport = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithContentDescription("저장 실패 — 마지막 변경이 저장되지 않았습니다")
            .assertIsDisplayed()
    }
}
