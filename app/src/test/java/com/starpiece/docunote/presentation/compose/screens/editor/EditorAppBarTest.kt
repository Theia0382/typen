package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasClickAction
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
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.library.model.SaveFailureKind
import com.starpiece.docunote.domain.library.model.SaveFailureReason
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
 * | **EAB-12b** | savingState=Error(settled=false) | 저장 실패 contentDescription 노드 가시 (표출
 *   유예와 무관한 즉시 반응 계약) |
 * | **EAB-13** | Error 팝업 "지금 저장" 결선 | 아이콘 클릭 가능(`assertHasClickAction`) → 메뉴 →
 *   "지금 저장" 클릭 → 콜백 1회 + 메뉴 소멸 |
 * | **EAB-14** | Error 팝업 "에러 전문 보기" 결선 | 아이콘 → 메뉴 → "에러 전문 보기" 클릭 →
 *   상세 다이얼로그 가시 → "닫기" → 다이얼로그 소멸 |
 * | **EAB-15** | TARGET_ABSENT(manualSaveEnabled=false) | 팝업은 열리나 "지금 저장" disabled +
 *   클릭 무발화, "에러 전문 보기" 는 가용 |
 * | **EAB-16** | 미확정(settled=false, manualSaveEnabled=false) | 팝업·전문 보기 가용 +
 *   "지금 저장" disabled |
 * | **EAB-17** | 팝업 자기 제거 + capture-at-open | Error→Saving 전이 시 열린 메뉴 소멸 /
 *   상세 다이얼로그를 연 채 Saving 전이해도 캡처된 문면 잔존 |
 *
 * # 테스트 환경
 *
 * Robolectric `RobolectricTestRunner` + 전역 SDK(`robolectric.properties`) + Theme [DocunoteTheme].
 *
 * # SAF / PdfExporter 결선 검증 범위 외
 *
 * 본 테스트는 [EditorAppBar] 의 시그니처 + 메뉴 결선만 검증한다. PDF 선택기를 띄우는 것은
 * [com.starpiece.docunote.presentation.compose.screens.editor.EditorScreenHost], 선택기 결과의 PDF 출력은
 * SAF 결선 컴포넌트([com.starpiece.docunote.presentation.saf.SafDocumentTransfers])의 몫이다 — 그 결선은 이
 * 테스트의 범위 밖이다. Undo/Redo 의 host end-to-end (StateFlow → dispatch → 원복) 도 동일하게
 * 별도 instrumented/manual 검증 영역이며, 본 테스트는 enabled-gating 바인딩 + 클릭 콜백만
 * 검증한다.
 *
 * @see EditorAppBar
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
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
                    saveFailureMessage = null,
                    manualSaveEnabled = false,
                    onManualSave = {},
                    pageFlowAxis = PageFlowAxis.VERTICAL,
                    defaultPageFlowAxis = PageFlowAxis.VERTICAL,
                    onPageFlowAxisSelected = {},
                    onSetPageFlowAxisAsDefault = {},
                    rotationSnapEnabled = true,
                    onRotationSnapEnabledChange = {},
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
                    saveFailureMessage = null,
                    manualSaveEnabled = false,
                    onManualSave = {},
                    pageFlowAxis = PageFlowAxis.VERTICAL,
                    defaultPageFlowAxis = PageFlowAxis.VERTICAL,
                    onPageFlowAxisSelected = {},
                    onSetPageFlowAxisAsDefault = {},
                    rotationSnapEnabled = true,
                    onRotationSnapEnabledChange = {},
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
                    saveFailureMessage = null,
                    manualSaveEnabled = false,
                    onManualSave = {},
                    pageFlowAxis = PageFlowAxis.VERTICAL,
                    defaultPageFlowAxis = PageFlowAxis.VERTICAL,
                    onPageFlowAxisSelected = {},
                    onSetPageFlowAxisAsDefault = {},
                    rotationSnapEnabled = true,
                    onRotationSnapEnabledChange = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("저장 중 문서").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("뒤로가기").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("더보기").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("저장 실패 — 마지막 변경이 저장되지 않았습니다 (옵션 열기)").assertDoesNotExist()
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
                    saveFailureMessage = null,
                    manualSaveEnabled = false,
                    onManualSave = {},
                    pageFlowAxis = PageFlowAxis.VERTICAL,
                    defaultPageFlowAxis = PageFlowAxis.VERTICAL,
                    onPageFlowAxisSelected = {},
                    onSetPageFlowAxisAsDefault = {},
                    rotationSnapEnabled = true,
                    onRotationSnapEnabledChange = {},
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
                    saveFailureMessage = null,
                    manualSaveEnabled = false,
                    onManualSave = {},
                    pageFlowAxis = PageFlowAxis.VERTICAL,
                    defaultPageFlowAxis = PageFlowAxis.VERTICAL,
                    onPageFlowAxisSelected = {},
                    onSetPageFlowAxisAsDefault = {},
                    rotationSnapEnabled = true,
                    onRotationSnapEnabledChange = {},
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
                    saveFailureMessage = null,
                    manualSaveEnabled = false,
                    onManualSave = {},
                    pageFlowAxis = PageFlowAxis.VERTICAL,
                    defaultPageFlowAxis = PageFlowAxis.VERTICAL,
                    onPageFlowAxisSelected = {},
                    onSetPageFlowAxisAsDefault = {},
                    rotationSnapEnabled = true,
                    onRotationSnapEnabledChange = {},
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
                    saveFailureMessage = null,
                    manualSaveEnabled = false,
                    onManualSave = {},
                    pageFlowAxis = PageFlowAxis.VERTICAL,
                    defaultPageFlowAxis = PageFlowAxis.VERTICAL,
                    onPageFlowAxisSelected = {},
                    onSetPageFlowAxisAsDefault = {},
                    rotationSnapEnabled = true,
                    onRotationSnapEnabledChange = {},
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
                    saveFailureMessage = null,
                    manualSaveEnabled = false,
                    onManualSave = {},
                    pageFlowAxis = PageFlowAxis.VERTICAL,
                    defaultPageFlowAxis = PageFlowAxis.VERTICAL,
                    onPageFlowAxisSelected = {},
                    onSetPageFlowAxisAsDefault = {},
                    rotationSnapEnabled = true,
                    onRotationSnapEnabledChange = {},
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
                    saveFailureMessage = null,
                    manualSaveEnabled = false,
                    onManualSave = {},
                    pageFlowAxis = PageFlowAxis.VERTICAL,
                    defaultPageFlowAxis = PageFlowAxis.VERTICAL,
                    onPageFlowAxisSelected = {},
                    onSetPageFlowAxisAsDefault = {},
                    rotationSnapEnabled = true,
                    onRotationSnapEnabledChange = {},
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
                    saveFailureMessage = null,
                    manualSaveEnabled = false,
                    onManualSave = {},
                    pageFlowAxis = PageFlowAxis.VERTICAL,
                    defaultPageFlowAxis = PageFlowAxis.VERTICAL,
                    onPageFlowAxisSelected = {},
                    onSetPageFlowAxisAsDefault = {},
                    rotationSnapEnabled = true,
                    onRotationSnapEnabledChange = {},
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
                    saveFailureMessage = null,
                    manualSaveEnabled = false,
                    onManualSave = {},
                    pageFlowAxis = PageFlowAxis.VERTICAL,
                    defaultPageFlowAxis = PageFlowAxis.VERTICAL,
                    onPageFlowAxisSelected = {},
                    onSetPageFlowAxisAsDefault = {},
                    rotationSnapEnabled = true,
                    onRotationSnapEnabledChange = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        // 양성 앵커 — AppBar 가 실제로 렌더된 상태임을 먼저 고정한다.
        composeTestRule.onNodeWithText("테스트 문서").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("더보기").assertIsDisplayed()

        composeTestRule
            .onNodeWithContentDescription("저장 실패 — 마지막 변경이 저장되지 않았습니다 (옵션 열기)")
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
                    savingState = SavingState.Error(NO_SPACE_REASON, snapshotPreserved = true, settled = true, failedVersion = 1L),
                    canUndo = true,
                    canRedo = true,
                    onUndo = {},
                    onRedo = {},
                    onNavigateUp = {},
                    onPdfExport = {},
                    saveFailureMessage = "저장 실패: 디스크 공간 부족.",
                    manualSaveEnabled = false,
                    onManualSave = {},
                    pageFlowAxis = PageFlowAxis.VERTICAL,
                    defaultPageFlowAxis = PageFlowAxis.VERTICAL,
                    onPageFlowAxisSelected = {},
                    onSetPageFlowAxisAsDefault = {},
                    rotationSnapEnabled = true,
                    onRotationSnapEnabledChange = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithContentDescription("저장 실패 — 마지막 변경이 저장되지 않았습니다 (옵션 열기)")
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
                    savingState = SavingState.Error(NO_SPACE_REASON, snapshotPreserved = null, settled = false, failedVersion = 1L),
                    canUndo = true,
                    canRedo = true,
                    onUndo = {},
                    onRedo = {},
                    onNavigateUp = {},
                    onPdfExport = {},
                    saveFailureMessage = "저장 실패: 디스크 공간 부족.",
                    manualSaveEnabled = false,
                    onManualSave = {},
                    pageFlowAxis = PageFlowAxis.VERTICAL,
                    defaultPageFlowAxis = PageFlowAxis.VERTICAL,
                    onPageFlowAxisSelected = {},
                    onSetPageFlowAxisAsDefault = {},
                    rotationSnapEnabled = true,
                    onRotationSnapEnabledChange = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithContentDescription("저장 실패 — 마지막 변경이 저장되지 않았습니다 (옵션 열기)")
            .assertIsDisplayed()
    }

    /**
     * EAB-13 (a-1): Error 팝업 "지금 저장" 결선 — 아이콘 클릭 가능 → 메뉴 "지금 저장" 클릭 →
     * 콜백 1회 + 메뉴 소멸.
     *
     * 사전 필연 RED — 도입 이전의 bare `Icon` 은 click action 이 없어 `assertHasClickAction` 이
     * 결정론적으로 실패한다(기능 부재형). IconButton 화 + 결선 도입이 GREEN 으로 전환시킨다.
     */
    @Test
    fun EAB13_manualSaveMenuItemInvokesCallback() {
        var manualSaveCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                EditorAppBar(
                    displayName = "테스트 문서",
                    savingState = SavingState.Error(NO_SPACE_REASON, snapshotPreserved = true, settled = true, failedVersion = 1L),
                    canUndo = true,
                    canRedo = true,
                    onUndo = {},
                    onRedo = {},
                    onNavigateUp = {},
                    onPdfExport = {},
                    saveFailureMessage = "저장 실패: 디스크 공간 부족. 편집 내용은 복구용으로 보존되었습니다.",
                    manualSaveEnabled = true,
                    onManualSave = { manualSaveCount++ },
                    pageFlowAxis = PageFlowAxis.VERTICAL,
                    defaultPageFlowAxis = PageFlowAxis.VERTICAL,
                    onPageFlowAxisSelected = {},
                    onSetPageFlowAxisAsDefault = {},
                    rotationSnapEnabled = true,
                    onRotationSnapEnabledChange = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        val errorIcon = composeTestRule.onNodeWithContentDescription(
            "저장 실패 — 마지막 변경이 저장되지 않았습니다 (옵션 열기)",
        )
        errorIcon.assertHasClickAction()
        errorIcon.performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("지금 저장").assertIsDisplayed()
        composeTestRule.onNodeWithText("지금 저장").performClick()
        composeTestRule.waitForIdle()

        assertThat(manualSaveCount).isEqualTo(1)
        composeTestRule.onNodeWithText("지금 저장").assertDoesNotExist()
    }

    /**
     * EAB-14 (a-2): Error 팝업 "에러 전문 보기" 결선 — 아이콘 → 메뉴 → "에러 전문 보기" 클릭 →
     * 상세 다이얼로그 가시 → "닫기" → 다이얼로그 소멸.
     *
     * 사전 필연 RED — 메뉴 자체가 없어 "에러 전문 보기" 노드가 존재하지 않는다(기능 부재형).
     */
    @Test
    fun EAB14_viewDetailMenuItemShowsDialogAndCloses() {
        val detailMessage = "저장 실패: 디스크 공간 부족. 편집 내용은 복구용으로 보존되었습니다."

        composeTestRule.setContent {
            DocunoteTheme {
                EditorAppBar(
                    displayName = "테스트 문서",
                    savingState = SavingState.Error(NO_SPACE_REASON, snapshotPreserved = true, settled = true, failedVersion = 1L),
                    canUndo = true,
                    canRedo = true,
                    onUndo = {},
                    onRedo = {},
                    onNavigateUp = {},
                    onPdfExport = {},
                    saveFailureMessage = detailMessage,
                    manualSaveEnabled = true,
                    onManualSave = {},
                    pageFlowAxis = PageFlowAxis.VERTICAL,
                    defaultPageFlowAxis = PageFlowAxis.VERTICAL,
                    onPageFlowAxisSelected = {},
                    onSetPageFlowAxisAsDefault = {},
                    rotationSnapEnabled = true,
                    onRotationSnapEnabledChange = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription(
            "저장 실패 — 마지막 변경이 저장되지 않았습니다 (옵션 열기)",
        ).performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("에러 전문 보기").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText(detailMessage).assertIsDisplayed()

        composeTestRule.onNodeWithText("닫기").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText(detailMessage).assertDoesNotExist()
    }

    /**
     * EAB-15 (b): TARGET_ABSENT — `manualSaveEnabled=false` 확정값에서도 팝업 자체는 항상
     * 열리나, "지금 저장" 은 disabled + 클릭 무발화, "에러 전문 보기" 는 가용하다.
     *
     * 신설 계약 가드 — 사전 RED 는 노드 부재형(팝업 자체가 없다). 필연적 기능 부재형이 아니라
     * TARGET_ABSENT 활성 조건 결선을 새로 도입하는 계약 탄생 가드다.
     */
    @Test
    fun EAB15_targetAbsentDisablesManualSaveButKeepsDetailAvailable() {
        var manualSaveCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                EditorAppBar(
                    displayName = "테스트 문서",
                    savingState = SavingState.Error(TARGET_ABSENT_REASON, snapshotPreserved = null, settled = true, failedVersion = 1L),
                    canUndo = true,
                    canRedo = true,
                    onUndo = {},
                    onRedo = {},
                    onNavigateUp = {},
                    onPdfExport = {},
                    saveFailureMessage = "저장 실패: 문서가 삭제되어 저장할 수 없습니다.",
                    manualSaveEnabled = false,
                    onManualSave = { manualSaveCount++ },
                    pageFlowAxis = PageFlowAxis.VERTICAL,
                    defaultPageFlowAxis = PageFlowAxis.VERTICAL,
                    onPageFlowAxisSelected = {},
                    onSetPageFlowAxisAsDefault = {},
                    rotationSnapEnabled = true,
                    onRotationSnapEnabledChange = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription(
            "저장 실패 — 마지막 변경이 저장되지 않았습니다 (옵션 열기)",
        ).performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("지금 저장").assertIsNotEnabled()
        composeTestRule.onNodeWithText("지금 저장").performClick()
        composeTestRule.waitForIdle()
        assertThat(manualSaveCount).isEqualTo(0)

        composeTestRule.onNodeWithText("에러 전문 보기").assertIsEnabled()
    }

    /**
     * EAB-16 (c): 미확정(settled=false) — `manualSaveEnabled=false` 에서도 팝업·전문 보기는
     * 가용하고 "지금 저장" 만 disabled.
     *
     * 계약 탄생 가드 — 사전 RED 는 노드 부재형(팝업 자체가 없다).
     */
    @Test
    fun EAB16_unsettledErrorDisablesManualSave() {
        composeTestRule.setContent {
            DocunoteTheme {
                EditorAppBar(
                    displayName = "테스트 문서",
                    savingState = SavingState.Error(NO_SPACE_REASON, snapshotPreserved = null, settled = false, failedVersion = 1L),
                    canUndo = true,
                    canRedo = true,
                    onUndo = {},
                    onRedo = {},
                    onNavigateUp = {},
                    onPdfExport = {},
                    saveFailureMessage = "저장 실패: 디스크 공간 부족.",
                    manualSaveEnabled = false,
                    onManualSave = {},
                    pageFlowAxis = PageFlowAxis.VERTICAL,
                    defaultPageFlowAxis = PageFlowAxis.VERTICAL,
                    onPageFlowAxisSelected = {},
                    onSetPageFlowAxisAsDefault = {},
                    rotationSnapEnabled = true,
                    onRotationSnapEnabledChange = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription(
            "저장 실패 — 마지막 변경이 저장되지 않았습니다 (옵션 열기)",
        ).performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("지금 저장").assertIsNotEnabled()
        composeTestRule.onNodeWithText("에러 전문 보기").assertIsEnabled()
    }

    /**
     * EAB-17: 팝업 자기 제거 + capture-at-open.
     *
     * ① Error 팝업을 연 상태에서 Saving 전이 → 메뉴 노드 소멸(Error 분기 이탈이 `remember`
     * 된 `errorMenuExpanded` 를 forget 시켜 팝업이 자동으로 닫힌다 — 추가 lockout 없이도
     * 자기 제거된다는 ADR-0054 Consequences 의 논거).
     * ② "에러 전문 보기" 로 다이얼로그를 연 채 Saving 전이 → 문면 텍스트 노드 잔존(캡처-at-open
     * — 다이얼로그 문면은 열기 시점 스냅샷이라 저장 상태 변화에 흔들리지 않는다).
     *
     * 계약 탄생 가드 — 사전 RED 는 노드 부재형(팝업·다이얼로그 자체가 없다).
     *
     * `saveFailureMessage` 하네스 파라미터를 `state` 에서 파생시킨다(프로덕션 host 산출과
     * 동형) — 상수로 고정하면 문면이 판별 변수를 구동하지 않아, live-read 로 구현해도 이
     * 케이스가 GREEN 이 된다. Saving 전이 시 이 파라미터가 null 로 내려가므로, 캡처
     * 스냅샷을 보유한 구현만 문면 노드를 유지하고 live-read 구현은 RED 가 된다.
     */
    @Test
    fun EAB17_popupSelfDismissesOnSavingTransitionAndDialogCapturesAtOpen() {
        var state by mutableStateOf<SavingState>(
            SavingState.Error(NO_SPACE_REASON, snapshotPreserved = true, settled = true, failedVersion = 1L),
        )
        val detailMessage = "저장 실패: 디스크 공간 부족. 편집 내용은 복구용으로 보존되었습니다."

        composeTestRule.setContent {
            DocunoteTheme {
                EditorAppBar(
                    displayName = "테스트 문서",
                    savingState = state,
                    canUndo = true,
                    canRedo = true,
                    onUndo = {},
                    onRedo = {},
                    onNavigateUp = {},
                    onPdfExport = {},
                    saveFailureMessage = (state as? SavingState.Error)?.let { detailMessage },
                    manualSaveEnabled = true,
                    onManualSave = {},
                    pageFlowAxis = PageFlowAxis.VERTICAL,
                    defaultPageFlowAxis = PageFlowAxis.VERTICAL,
                    onPageFlowAxisSelected = {},
                    onSetPageFlowAxisAsDefault = {},
                    rotationSnapEnabled = true,
                    onRotationSnapEnabledChange = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        // ① 메뉴를 연 상태에서 Saving 전이 → 메뉴 자기 제거
        composeTestRule.onNodeWithContentDescription(
            "저장 실패 — 마지막 변경이 저장되지 않았습니다 (옵션 열기)",
        ).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("지금 저장").assertIsDisplayed()

        state = SavingState.Saving
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("지금 저장").assertDoesNotExist()

        // ② 다이얼로그를 연 상태에서 Saving 전이 → 캡처된 문면 잔존
        state = SavingState.Error(NO_SPACE_REASON, snapshotPreserved = true, settled = true, failedVersion = 1L)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription(
            "저장 실패 — 마지막 변경이 저장되지 않았습니다 (옵션 열기)",
        ).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("에러 전문 보기").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText(detailMessage).assertIsDisplayed()

        state = SavingState.Saving
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText(detailMessage).assertIsDisplayed()
    }
}

/** AppBar 가 받는 상태의 원인 — AppBar 는 문면을 산출하지 않고 host 가 내려준 문자열을 그대로 표시한다. */
private val NO_SPACE_REASON = SaveFailureReason(SaveFailureKind.INSUFFICIENT_STORAGE, "InsufficientStorageException")
private val TARGET_ABSENT_REASON = SaveFailureReason(SaveFailureKind.TARGET_ABSENT, null)
