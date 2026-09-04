package com.starpiece.docunote.presentation.compose.screens.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.screens.model.SelectedElementMenuAction
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * TC-5 — [SelectedElementContextMenu] 표시 · 액션 · 닫힘 라이프사이클 UI 검증.
 *
 * | ID | 시나리오 | 검증 |
 * |----|---------|------|
 * | SCM-1 | actions = [Delete] 전달 | 삭제 항목 노출 |
 * | SCM-2 | 삭제 항목 tap | onAction(Delete) 1회 |
 * | SCM-3 | 범위 불변식 | 복제 / 스타일 항목 부재 |
 * | SCM-4 | 신호 null 전이 (닫힘) | 메뉴 conditional 소멸 |
 *
 * SCM-4 는 호출부 ([com.starpiece.docunote.presentation.compose.screens.EditorCanvas]) 가
 * `if (request != null)` conditional 로 메뉴를 표시하는 라이프사이클의 닫힘 측을 재현한다 —
 * 닫기 트리거 (back / 외부 tap / 선택 해제 / 삭제) 가 신호를 null 로 전이시키면 메뉴가 소멸한다.
 *
 * # 테스트 환경
 *
 * Robolectric `RobolectricTestRunner` + `@Config(sdk = [33])` + Theme [DocunoteTheme].
 *
 * @see SelectedElementContextMenu
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class SelectedElementContextMenuTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private val deleteLabel = "삭제"
    private val cropLabel = "자르기"

    /**
     * SCM-1 — actions = [Delete] 전달 시 삭제 항목이 표시된다.
     */
    @Test
    fun `menu shows delete item when actions contain Delete`() {
        composeRule.setContent {
            DocunoteTheme {
                SelectedElementContextMenu(
                    anchorScreenPx = Offset(100f, 100f),
                    actions = listOf(SelectedElementMenuAction.Delete),
                    onAction = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText(deleteLabel).assertIsDisplayed()
    }

    /**
     * SCM-2 — 삭제 항목 tap 시 onAction(Delete) 가 정확히 1회 호출된다.
     */
    @Test
    fun `tapping delete item invokes onAction with Delete`() {
        var actioned: SelectedElementMenuAction? = null
        var actionCount = 0

        composeRule.setContent {
            DocunoteTheme {
                SelectedElementContextMenu(
                    anchorScreenPx = Offset(100f, 100f),
                    actions = listOf(SelectedElementMenuAction.Delete),
                    onAction = {
                        actioned = it
                        actionCount++
                    },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText(deleteLabel).performClick()

        assertThat(actioned).isEqualTo(SelectedElementMenuAction.Delete)
        assertThat(actionCount).isEqualTo(1)
    }

    /**
     * SCM-3 — 범위 불변식: 복제 / 스타일 항목이 노출되지 않는다 (삭제 1종만).
     */
    @Test
    fun `menu does not expose duplicate or style items`() {
        composeRule.setContent {
            DocunoteTheme {
                SelectedElementContextMenu(
                    anchorScreenPx = Offset(100f, 100f),
                    actions = listOf(SelectedElementMenuAction.Delete),
                    onAction = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText("복제").assertDoesNotExist()
        composeRule.onNodeWithText("스타일").assertDoesNotExist()
    }

    /**
     * SCM-4 — 신호 null 전이 (닫힘) 시 메뉴가 소멸한다.
     *
     * 호출부 ([EditorCanvas]) 의 `if (request != null)` conditional 표시 라이프사이클의 **닫힘 측** 만
     * 재현한다 — 닫기 트리거 (back / 외부 tap / 선택 해제 / 삭제) 가 controller 신호를 null 로
     * 전이시키면 conditional 이 노드를 제거한다.
     *
     * # 본 테스트가 커버하지 않는 것 (oracle 경계)
     *
     * Popup 자신의 `onDismissRequest` (외부 tap / back 의 실제 dismiss 경로) 구동과 anchor 의
     * localToRoot 실 노드 측정은 본 JVM/Robolectric 단위에서 검증하지 않는다 — non-focusable Popup
     * (back 은 팝업에 배달되지 않고 EditorScreen 의 BackHandler 가 소비한다) 의 outside-tap 가로채기는
     * Robolectric window plumbing 에서 비결정적이라 flaky 위험이 크다.
     * `onDismiss` 결선 자체는 [SelectedElementContextMenu] 의 `Popup(onDismissRequest = onDismiss)`
     * 계약 (소스 가드) 이며, EditorScreen-host end-to-end (T1 BackHandler / T2 Popup onDismissRequest /
     * T4 선택 해제) 검증은 instrumented suite (현 전역 차단, MEMORY project_instrumented_test_blocked)
     * 와 manual 검증으로 이연된다. anchor 정합은 TC-2 round-trip oracle 이 N3 수준에서 커버한다.
     */
    @Test
    fun `menu disappears when request transitions to null`() {
        var visible by mutableStateOf(true)

        composeRule.setContent {
            DocunoteTheme {
                if (visible) {
                    SelectedElementContextMenu(
                        anchorScreenPx = Offset(100f, 100f),
                        actions = listOf(SelectedElementMenuAction.Delete),
                        onAction = {},
                        onDismiss = {}
                    )
                }
            }
        }

        // 신호 non-null → 메뉴 표시.
        composeRule.onNodeWithText(deleteLabel).assertIsDisplayed()

        // 닫기 트리거가 신호를 null 로 전이 → 메뉴 소멸.
        visible = false
        composeRule.onNodeWithText(deleteLabel).assertDoesNotExist()
    }

    // ==================== 자르기 (이미지 전용 보조 진입) ====================

    /**
     * SCM-5 — actions = [Crop, Delete] (이미지 선택 신호) 전달 시 자르기 + 삭제 항목이 함께 노출된다.
     */
    @Test
    fun `menu shows crop and delete items for image actions`() {
        composeRule.setContent {
            DocunoteTheme {
                SelectedElementContextMenu(
                    anchorScreenPx = Offset(100f, 100f),
                    actions = listOf(
                        SelectedElementMenuAction.Crop,
                        SelectedElementMenuAction.Delete
                    ),
                    onAction = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText(cropLabel).assertIsDisplayed()
        composeRule.onNodeWithText(deleteLabel).assertIsDisplayed()
    }

    /**
     * SCM-6 — 자르기 항목 tap 시 onAction(Crop) 가 정확히 1회 호출된다.
     */
    @Test
    fun `tapping crop item invokes onAction with Crop`() {
        var actioned: SelectedElementMenuAction? = null
        var actionCount = 0

        composeRule.setContent {
            DocunoteTheme {
                SelectedElementContextMenu(
                    anchorScreenPx = Offset(100f, 100f),
                    actions = listOf(
                        SelectedElementMenuAction.Crop,
                        SelectedElementMenuAction.Delete
                    ),
                    onAction = {
                        actioned = it
                        actionCount++
                    },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText(cropLabel).performClick()

        assertThat(actioned).isEqualTo(SelectedElementMenuAction.Crop)
        assertThat(actionCount).isEqualTo(1)
    }

    /**
     * SCM-7 — 도형 선택 신호 (actions = [Delete]) 에는 자르기 항목이 노출되지 않는다 (이미지 전용).
     */
    @Test
    fun `menu does not expose crop item for shape actions`() {
        composeRule.setContent {
            DocunoteTheme {
                SelectedElementContextMenu(
                    anchorScreenPx = Offset(100f, 100f),
                    actions = listOf(SelectedElementMenuAction.Delete),
                    onAction = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText(cropLabel).assertDoesNotExist()
    }
}
