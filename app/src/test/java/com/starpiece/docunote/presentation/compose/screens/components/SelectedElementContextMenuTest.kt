package com.starpiece.docunote.presentation.compose.screens.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.OverlayReorder
import com.starpiece.docunote.presentation.compose.screens.model.SelectedElementDeleteTarget
import com.starpiece.docunote.presentation.compose.screens.model.SelectedElementMenuAction
import com.starpiece.docunote.presentation.compose.screens.model.isEnabledFor
import com.starpiece.docunote.presentation.compose.screens.model.selectedElementMenuActionsFor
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
 * | SCM-5 | actions = [Crop, Delete] 전달 | 자르기 · 삭제 항목 노출 |
 * | SCM-6 | 자르기 항목 tap | onAction(Crop) 1회 |
 * | SCM-7 | actions = [Delete] (도형) | 자르기 항목 부재 |
 * | T-S6-2 | 이미지 8항목 전달 | 노드 순서 = 목록 순서 (잘라내기 → 복사 → 자르기 → 맨 앞으로 → 앞으로 → 뒤로 → 맨 뒤로 → 삭제) |
 * | T-S6-3 | `isActionEnabled` 가 "맨 앞으로" 만 false | 그 항목 비활성 + tap 무시, 나머지 활성 + tap 1회 전달 |
 * | T-S6-4 | "맨 뒤로" tap | onAction(SendToBack) 1회 |
 * | — | 도형 목록의 잘라내기 · 복사 tap | onAction(Cut) · onAction(Copy) 각 1회, 그 순서 |
 *
 * SCM-4 는 호출부 ([com.starpiece.docunote.presentation.compose.screens.EditorCanvas]) 가
 * `if (request != null)` conditional 로 메뉴를 표시하는 라이프사이클의 닫힘 측을 재현한다 —
 * 닫기 트리거 (back / 외부 tap / 선택 해제 / 삭제) 가 신호를 null 로 전이시키면 메뉴가 소멸한다.
 *
 * # 테스트 환경
 *
 * Robolectric `RobolectricTestRunner` + 전역 SDK(`robolectric.properties`) + Theme [DocunoteTheme].
 *
 * @see SelectedElementContextMenu
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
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

    // ==================== 겹침 층 순서 조정 4항목 (T-S6-2~4) ====================

    private fun SemanticsNode.flatten(): List<SemanticsNode> {
        val result = mutableListOf(this)
        children.forEach { result += it.flatten() }
        return result
    }

    /**
     * [SelectedElementContextMenu] 는 [Popup] 안에 렌더되어 activity 루트와 별개인 semantics
     * root 를 하나 더 만든다 — `onRoot()` 단독은 두 root 중 어느 쪽인지 모호해 예외를 던지므로,
     * [tags] 중 하나라도 포함하는 root(= Popup 쪽)를 [isRoot] 전체 목록에서 직접 골라낸다.
     *
     * 골라낸 root 서브트리를 문서 순서(pre-order)로 순회해 [tags] 노드의 출현 순서를 반환한다 —
     * [Column] 이 항목을 emission 순서대로 top-to-bottom 배치하므로, 이 순서가 곧 시각 순서와
     * 같다(좌표/폭을 직접 재지 않는다 — Robolectric 의 텍스트 폭이 실기기와 달라 폭·좌표 단언은
 * 판별력이 없다).
     */
    private fun observedTagOrder(tags: List<String>): List<String> {
        val roots = composeRule.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes()
        val popupRoot = roots.first { root ->
            root.flatten().any { it.config.getOrNull(SemanticsProperties.TestTag) in tags }
        }
        return popupRoot.flatten()
            .mapNotNull { node -> node.config.getOrNull(SemanticsProperties.TestTag) }
            .filter { it in tags }
    }

    /**
     * T-S6-2 — actions = 이미지 전체 8항목([selectedElementMenuActionsFor] IMAGE) 전달 시, 노드
     * 순서가 목록 순서(잘라내기 → 복사 → 자르기 → 맨 앞으로 → 앞으로 → 뒤로 → 맨 뒤로 → 삭제)와 같다.
     */
    @Test
    fun `8항목 전달 시 노드 순서가 목록 순서와 같다`() {
        val expectedOrder = listOf(
            SelectedElementContextMenuTestTags.CUT_ITEM,
            SelectedElementContextMenuTestTags.COPY_ITEM,
            SelectedElementContextMenuTestTags.CROP_ITEM,
            SelectedElementContextMenuTestTags.BRING_TO_FRONT_ITEM,
            SelectedElementContextMenuTestTags.BRING_FORWARD_ITEM,
            SelectedElementContextMenuTestTags.SEND_BACKWARD_ITEM,
            SelectedElementContextMenuTestTags.SEND_TO_BACK_ITEM,
            SelectedElementContextMenuTestTags.DELETE_ITEM
        )

        composeRule.setContent {
            DocunoteTheme {
                SelectedElementContextMenu(
                    anchorScreenPx = Offset(100f, 100f),
                    actions = selectedElementMenuActionsFor(SelectedElementDeleteTarget.IMAGE),
                    onAction = {},
                    onDismiss = {}
                )
            }
        }

        assertThat(observedTagOrder(expectedOrder)).isEqualTo(expectedOrder)
    }

    /**
     * T-S6-3 — `isActionEnabled` 이 false 를 낸 순서 항목은 비활성 표시되고, 탭 해도 `onAction` 이
     * 호출되지 않는다.
     *
     * 대조 leg: 같은 호스트에서 true 를 낸 나머지 항목은 활성이고, 그중 하나("앞으로")를 탭하면
     * `onAction` 이 정확히 1회 전달된다 — 비활성 판정이 항목별 술어 결과를 따른다는 것과, 비활성
     * 항목의 호출 0 이 탭 주입 자체의 실패가 아니라는 것을 한 테스트 안에서 구별한다.
     */
    @Test
    fun `isActionEnabled가 false인 순서 항목은 비활성 표시 + 탭 무시`() {
        var actionCount = 0
        var actioned: SelectedElementMenuAction? = null
        // BringForward·SendBackward·SendToBack 만 활성 — BringToFront 는 겹침 층 맨 위 경계라
        // 비활성인 상황을 흉내낸다(실 호출부는 enabledReorders 로 이 술어를 산출한다).
        val enabledReorders = setOf(
            OverlayReorder.FORWARD,
            OverlayReorder.BACKWARD,
            OverlayReorder.TO_BACK
        )

        composeRule.setContent {
            DocunoteTheme {
                SelectedElementContextMenu(
                    anchorScreenPx = Offset(100f, 100f),
                    actions = selectedElementMenuActionsFor(SelectedElementDeleteTarget.SHAPE),
                    onAction = {
                        actioned = it
                        actionCount++
                    },
                    onDismiss = {},
                    isActionEnabled = { it.isEnabledFor(enabledReorders) }
                )
            }
        }

        composeRule.onNodeWithTag(SelectedElementContextMenuTestTags.BRING_TO_FRONT_ITEM)
            .assertIsNotEnabled()
        composeRule.onNodeWithTag(SelectedElementContextMenuTestTags.BRING_TO_FRONT_ITEM)
            .performClick()

        assertThat(actionCount).isEqualTo(0)

        // 대조 leg — 술어가 true 인 항목은 활성이고 탭이 전달된다.
        composeRule.onNodeWithTag(SelectedElementContextMenuTestTags.BRING_FORWARD_ITEM)
            .assertIsEnabled()
        composeRule.onNodeWithTag(SelectedElementContextMenuTestTags.SEND_BACKWARD_ITEM)
            .assertIsEnabled()
        composeRule.onNodeWithTag(SelectedElementContextMenuTestTags.SEND_TO_BACK_ITEM)
            .assertIsEnabled()
        composeRule.onNodeWithTag(SelectedElementContextMenuTestTags.DELETE_ITEM)
            .assertIsEnabled()
        composeRule.onNodeWithTag(SelectedElementContextMenuTestTags.BRING_FORWARD_ITEM)
            .performClick()

        assertThat(actioned).isEqualTo(SelectedElementMenuAction.BringForward)
        assertThat(actionCount).isEqualTo(1)
    }

    /**
     * T-S6-4 — "맨 뒤로" 항목 탭 시 `onAction(SendToBack)` 이 정확히 1회 호출된다.
     */
    @Test
    fun `맨 뒤로 탭 시 onAction에 SendToBack 전달`() {
        var actioned: SelectedElementMenuAction? = null
        var actionCount = 0

        composeRule.setContent {
            DocunoteTheme {
                SelectedElementContextMenu(
                    anchorScreenPx = Offset(100f, 100f),
                    actions = selectedElementMenuActionsFor(SelectedElementDeleteTarget.SHAPE),
                    onAction = {
                        actioned = it
                        actionCount++
                    },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag(SelectedElementContextMenuTestTags.SEND_TO_BACK_ITEM)
            .performClick()

        assertThat(actioned).isEqualTo(SelectedElementMenuAction.SendToBack)
        assertThat(actionCount).isEqualTo(1)
    }

    /**
     * 잘라내기 · 복사 항목 tap 은 각각 `onAction(Cut)` · `onAction(Copy)` 를 한 번 낸다.
     */
    @Test
    fun `잘라내기 · 복사 탭 시 onAction 에 Cut · Copy 전달`() {
        val actioned = mutableListOf<SelectedElementMenuAction>()

        composeRule.setContent {
            DocunoteTheme {
                SelectedElementContextMenu(
                    anchorScreenPx = Offset(100f, 100f),
                    actions = selectedElementMenuActionsFor(SelectedElementDeleteTarget.SHAPE),
                    onAction = { actioned += it },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag(SelectedElementContextMenuTestTags.CUT_ITEM).performClick()
        composeRule.onNodeWithTag(SelectedElementContextMenuTestTags.COPY_ITEM).performClick()

        assertThat(actioned).containsExactly(SelectedElementMenuAction.Cut, SelectedElementMenuAction.Copy).inOrder()
    }
}
