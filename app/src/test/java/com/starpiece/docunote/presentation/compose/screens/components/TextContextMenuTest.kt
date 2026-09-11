package com.starpiece.docunote.presentation.compose.screens.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.screens.model.TextContextMenuAction
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T-P1 — [TextContextMenu] 표시 · 액션 · 활성/비활성 · 닫힘 라이프사이클 UI 검증.
 *
 * | ID | 시나리오 | 검증 |
 * |----|---------|------|
 * | TCM-1 | actions = [Copy, Paste] 전달 | 복사/붙여넣기 태그 노드가 각각 "복사"/"붙여넣기" 라벨 보유 |
 * | TCM-2 | 복사 항목 tap | onAction(Copy) 1회 |
 * | TCM-3 | actions = [Paste] 전달 | 복사 항목 부재 + 붙여넣기 항목 표시 |
 * | TCM-4 | 신호 null 전이 (닫힘) | 메뉴 conditional 소멸 |
 * | TCM-5 | isActionEnabled(Paste)=false | 붙여넣기 항목 disabled 렌더 + tap 무반응(D6) |
 * | TCM-6 | isActionEnabled 기본값(전 항목 true) | 붙여넣기 항목 enabled 렌더 |
 * | TCM-7 | (대조군) actions = [Paste], isActionEnabled 기본값 상태에서 붙여넣기 tap | onAction(Paste) 1회 |
 * | TCM-8 | actions = [Cut, Copy, Paste, Delete] 전달 | 4항목 태그 노드가 각각 "잘라내기"/"복사"/"붙여넣기"/"삭제" 라벨 보유 |
 * | TCM-9 | 잘라내기 항목 tap | onAction(Cut) 1회 |
 * | TCM-10 | 삭제 항목 tap | onAction(Delete) 1회 |
 * | TCM-11 | isActionEnabled(Cut)=false, isActionEnabled(Delete)=false | 두 항목 disabled 렌더 + tap 무반응 |
 * | TCM-12 | actions = [Cut, Copy, Paste, SelectAll, Delete] 전달(editor Spec §24.4 항목 표) | 5항목 태그 노드가 각각 정확한 라벨 보유("전체 선택" 포함) |
 * | TCM-13 | actions = [Paste, SelectAll] 전달(Caret 갈래, editor Spec §24.4 항목 표) | 2항목 태그 노드 표시 + 라벨 |
 * | TCM-14 | isActionEnabled(SelectAll)=false | 전체 선택 항목 disabled 렌더 + tap 무반응 |
 * | TCM-15 | 전체 선택 항목 tap(enabled) | onAction(SelectAll) 1회 |
 *
 * # 테스트 환경
 *
 * Robolectric `RobolectricTestRunner` + `@Config(sdk = [33])` + Theme [DocunoteTheme].
 *
 * @see TextContextMenu
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class TextContextMenuTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    /**
     * TCM-1 — actions = [Copy, Paste] 전달 시 각 항목 태그 노드가 정확한 리터럴 라벨을 보유한다.
     *
     * 라벨 리터럴은 이 케이스의 지역 값으로 둔다(문자열 리소스를 해상하지 않는다) — 프로덕션이
     * 참조하는 것과 같은 리소스를 오라클도 해상하면 리소스 값이 바뀌어도 항상 같은 값끼리
     * 비교(replica)돼 판별력이 없다. 태그로 항목을 특정한 뒤 그 노드의 병합 텍스트를 리터럴과
     * 대조해, 라벨 값 변경과 두 라벨의 교환 모두를 잡아낸다.
     */
    @Test
    fun `menu shows copy and paste items when both actions present`() {
        composeRule.setContent {
            DocunoteTheme {
                TextContextMenu(
                    anchorScreenPx = Offset(100f, 100f),
                    actions = listOf(TextContextMenuAction.Copy, TextContextMenuAction.Paste),
                    onAction = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertIsDisplayed()
        composeRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).assertIsDisplayed()
        composeRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertTextEquals("복사")
        composeRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).assertTextEquals("붙여넣기")
    }

    /**
     * TCM-2 — 복사 항목 tap 시 onAction(Copy) 가 정확히 1회 호출된다.
     */
    @Test
    fun `tapping copy item invokes onAction with Copy`() {
        var actioned: TextContextMenuAction? = null
        var actionCount = 0

        composeRule.setContent {
            DocunoteTheme {
                TextContextMenu(
                    anchorScreenPx = Offset(100f, 100f),
                    actions = listOf(TextContextMenuAction.Copy, TextContextMenuAction.Paste),
                    onAction = {
                        actioned = it
                        actionCount++
                    },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).performClick()

        assertThat(actioned).isEqualTo(TextContextMenuAction.Copy)
        assertThat(actionCount).isEqualTo(1)
    }

    /**
     * TCM-3 — actions = [Paste] (caret 전용 신호) 에는 복사 항목이 노출되지 않는다.
     */
    @Test
    fun `menu does not expose copy item when actions contain only Paste`() {
        composeRule.setContent {
            DocunoteTheme {
                TextContextMenu(
                    anchorScreenPx = Offset(100f, 100f),
                    actions = listOf(TextContextMenuAction.Paste),
                    onAction = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertDoesNotExist()
        composeRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).assertIsDisplayed()
    }

    /**
     * TCM-4 — 신호 null 전이 (닫힘) 시 메뉴가 소멸한다 (element 메뉴 SCM-4 와 동형).
     */
    @Test
    fun `menu disappears when request transitions to null`() {
        var visible by mutableStateOf(true)

        composeRule.setContent {
            DocunoteTheme {
                if (visible) {
                    TextContextMenu(
                        anchorScreenPx = Offset(100f, 100f),
                        actions = listOf(TextContextMenuAction.Copy, TextContextMenuAction.Paste),
                        onAction = {},
                        onDismiss = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertIsDisplayed()

        visible = false
        composeRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertDoesNotExist()
    }

    /**
     * TCM-5 — `isActionEnabled(Paste) = false` 이면 붙여넣기 항목은 여전히 노출되지만(D6, 목록에서
     * 제거되지 않음) disabled 로 렌더되고 tap 이 무시된다 — 붙여넣기 가능한 텍스트 클립이 host 에
     * 없을 때(host 술어 판정)의 처분.
     */
    @Test
    fun `paste item is disabled and ignores tap when isActionEnabled returns false for Paste`() {
        var actionCount = 0

        composeRule.setContent {
            DocunoteTheme {
                TextContextMenu(
                    anchorScreenPx = Offset(100f, 100f),
                    actions = listOf(TextContextMenuAction.Copy, TextContextMenuAction.Paste),
                    onAction = { actionCount++ },
                    onDismiss = {},
                    isActionEnabled = { action -> action != TextContextMenuAction.Paste }
                )
            }
        }

        composeRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).assertIsDisplayed()
        composeRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).assertIsNotEnabled()
        composeRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertIsEnabled()

        // disabled TextButton 은 클릭 처리를 차단한다 — performClick 자체는 예외 없이 수행되지만
        // onAction 은 호출되지 않는다.
        composeRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).performClick()

        assertThat(actionCount).isEqualTo(0)
    }

    /**
     * TCM-6 — `isActionEnabled` 기본값(미지정)은 전 항목을 활성 상태로 렌더한다.
     */
    @Test
    fun `paste item is enabled by default when isActionEnabled is not supplied`() {
        composeRule.setContent {
            DocunoteTheme {
                TextContextMenu(
                    anchorScreenPx = Offset(100f, 100f),
                    actions = listOf(TextContextMenuAction.Paste),
                    onAction = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).assertIsEnabled()
    }

    /**
     * TCM-7 (대조군) — `isActionEnabled` 기본값(전 항목 활성) 상태에서 붙여넣기 항목을 tap 하면
     * `onAction(Paste)` 가 정확히 1회 호출된다. TCM-5 의 "tap 이 무시되어 `onAction` 호출 0회"
     * 단언이 disabled 처리 결과가 아니라 클릭 결선 자체의 부재로도 성립해버리는 vacuous 판정을
     * 막는 대조군이다 — 이 테스트가 GREEN 이어야 TCM-5 의 0 회 단언이 disabled 축에서만
     * 나온다고 말할 수 있다. Caret 메뉴(붙여넣기·전체 선택)의 실동작 경로를 직접 관측한다.
     */
    @Test
    fun `tapping paste item invokes onAction with Paste when enabled`() {
        var actioned: TextContextMenuAction? = null
        var actionCount = 0

        composeRule.setContent {
            DocunoteTheme {
                TextContextMenu(
                    anchorScreenPx = Offset(100f, 100f),
                    actions = listOf(TextContextMenuAction.Paste),
                    onAction = {
                        actioned = it
                        actionCount++
                    },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).performClick()

        assertThat(actioned).isEqualTo(TextContextMenuAction.Paste)
        assertThat(actionCount).isEqualTo(1)
    }

    /**
     * TCM-8 — actions = [Cut, Copy, Paste, Delete] 전달 시 4항목 태그 노드가 각각 정확한 리터럴
     * 라벨을 보유한다(editor Spec §24.4 항목 표 이전 4항목 입력 조합 — 현행 Selection 갈래 5항목은 TCM-12 가 담당).
     * 라벨 리터럴은 TCM-1 과 동형으로 이 케이스의 지역 값으로 둔다(replica 회피, 242 N1 규율).
     */
    @Test
    fun `menu shows cut, copy, paste, delete items with correct labels`() {
        composeRule.setContent {
            DocunoteTheme {
                TextContextMenu(
                    anchorScreenPx = Offset(100f, 100f),
                    actions = listOf(
                        TextContextMenuAction.Cut,
                        TextContextMenuAction.Copy,
                        TextContextMenuAction.Paste,
                        TextContextMenuAction.Delete
                    ),
                    onAction = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag(TextContextMenuTestTags.CUT_ITEM).assertIsDisplayed()
        composeRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertIsDisplayed()
        composeRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).assertIsDisplayed()
        composeRule.onNodeWithTag(TextContextMenuTestTags.DELETE_ITEM).assertIsDisplayed()
        composeRule.onNodeWithTag(TextContextMenuTestTags.CUT_ITEM).assertTextEquals("잘라내기")
        composeRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertTextEquals("복사")
        composeRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).assertTextEquals("붙여넣기")
        composeRule.onNodeWithTag(TextContextMenuTestTags.DELETE_ITEM).assertTextEquals("삭제")
    }

    /**
     * TCM-9 — 잘라내기 항목 tap 시 onAction(Cut) 이 정확히 1회 호출된다.
     */
    @Test
    fun `tapping cut item invokes onAction with Cut`() {
        var actioned: TextContextMenuAction? = null
        var actionCount = 0

        composeRule.setContent {
            DocunoteTheme {
                TextContextMenu(
                    anchorScreenPx = Offset(100f, 100f),
                    actions = listOf(TextContextMenuAction.Cut, TextContextMenuAction.Delete),
                    onAction = {
                        actioned = it
                        actionCount++
                    },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag(TextContextMenuTestTags.CUT_ITEM).performClick()

        assertThat(actioned).isEqualTo(TextContextMenuAction.Cut)
        assertThat(actionCount).isEqualTo(1)
    }

    /**
     * TCM-10 — 삭제 항목 tap 시 onAction(Delete) 이 정확히 1회 호출된다.
     */
    @Test
    fun `tapping delete item invokes onAction with Delete`() {
        var actioned: TextContextMenuAction? = null
        var actionCount = 0

        composeRule.setContent {
            DocunoteTheme {
                TextContextMenu(
                    anchorScreenPx = Offset(100f, 100f),
                    actions = listOf(TextContextMenuAction.Cut, TextContextMenuAction.Delete),
                    onAction = {
                        actioned = it
                        actionCount++
                    },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag(TextContextMenuTestTags.DELETE_ITEM).performClick()

        assertThat(actioned).isEqualTo(TextContextMenuAction.Delete)
        assertThat(actionCount).isEqualTo(1)
    }

    /**
     * TCM-11 — `isActionEnabled(Cut) = false` · `isActionEnabled(Delete) = false` 이면 두 항목
     * 모두 disabled 로 렌더되고 tap 이 무시된다(TCM-5 와 동형 검증을 Cut/Delete 로 일반화 — 컴포넌트
     * 수준에서 항목별 활성 술어가 여전히 관철되는지 확인한다. 프로덕션 활성 술어는 두 항목을 항상
     * true 로 산출하지만, 컴포넌트 자체는 그 계약에 의존하지 않고 술어를 그대로 반영해야 한다).
     */
    @Test
    fun `cut and delete items are disabled and ignore tap when isActionEnabled returns false`() {
        var actionCount = 0

        composeRule.setContent {
            DocunoteTheme {
                TextContextMenu(
                    anchorScreenPx = Offset(100f, 100f),
                    actions = listOf(TextContextMenuAction.Cut, TextContextMenuAction.Delete),
                    onAction = { actionCount++ },
                    onDismiss = {},
                    isActionEnabled = { false }
                )
            }
        }

        composeRule.onNodeWithTag(TextContextMenuTestTags.CUT_ITEM).assertIsNotEnabled()
        composeRule.onNodeWithTag(TextContextMenuTestTags.DELETE_ITEM).assertIsNotEnabled()

        composeRule.onNodeWithTag(TextContextMenuTestTags.CUT_ITEM).performClick()
        composeRule.onNodeWithTag(TextContextMenuTestTags.DELETE_ITEM).performClick()

        assertThat(actionCount).isEqualTo(0)
    }

    /**
     * TCM-12 — actions = [Cut, Copy, Paste, SelectAll, Delete] 전달 시 5항목 태그 노드가 각각
     * 정확한 리터럴 라벨을 보유한다(editor Spec §24.4 항목 표 — Selection 갈래 5항목). 라벨 리터럴은 TCM-1/TCM-8 과
     * 동형으로 이 케이스의 지역 값으로 둔다(replica 회피, 242 N1 규율).
     */
    @Test
    fun `menu shows cut, copy, paste, select all, delete items with correct labels`() {
        composeRule.setContent {
            DocunoteTheme {
                TextContextMenu(
                    anchorScreenPx = Offset(100f, 100f),
                    actions = listOf(
                        TextContextMenuAction.Cut,
                        TextContextMenuAction.Copy,
                        TextContextMenuAction.Paste,
                        TextContextMenuAction.SelectAll,
                        TextContextMenuAction.Delete
                    ),
                    onAction = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag(TextContextMenuTestTags.CUT_ITEM).assertIsDisplayed()
        composeRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertIsDisplayed()
        composeRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).assertIsDisplayed()
        composeRule.onNodeWithTag(TextContextMenuTestTags.SELECT_ALL_ITEM).assertIsDisplayed()
        composeRule.onNodeWithTag(TextContextMenuTestTags.DELETE_ITEM).assertIsDisplayed()
        composeRule.onNodeWithTag(TextContextMenuTestTags.CUT_ITEM).assertTextEquals("잘라내기")
        composeRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertTextEquals("복사")
        composeRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).assertTextEquals("붙여넣기")
        composeRule.onNodeWithTag(TextContextMenuTestTags.SELECT_ALL_ITEM).assertTextEquals("전체 선택")
        composeRule.onNodeWithTag(TextContextMenuTestTags.DELETE_ITEM).assertTextEquals("삭제")
    }

    /**
     * TCM-13 — actions = [Paste, SelectAll] (Caret 갈래, editor Spec §24.4 항목 표) 는 두 항목 모두 표시되고 잘라내기
     * /복사/삭제 항목은 부재한다.
     */
    @Test
    fun `menu shows paste and select all items for caret kind`() {
        composeRule.setContent {
            DocunoteTheme {
                TextContextMenu(
                    anchorScreenPx = Offset(100f, 100f),
                    actions = listOf(TextContextMenuAction.Paste, TextContextMenuAction.SelectAll),
                    onAction = {},
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).assertIsDisplayed()
        composeRule.onNodeWithTag(TextContextMenuTestTags.SELECT_ALL_ITEM).assertIsDisplayed()
        composeRule.onNodeWithTag(TextContextMenuTestTags.CUT_ITEM).assertDoesNotExist()
        composeRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertDoesNotExist()
        composeRule.onNodeWithTag(TextContextMenuTestTags.DELETE_ITEM).assertDoesNotExist()
    }

    /**
     * TCM-14 — `isActionEnabled(SelectAll) = false` 이면 전체 선택 항목은 여전히 노출되지만
     * disabled 로 렌더되고 tap 이 무시된다 — 표시 페이지에 선택할 텍스트가 없거나 이미 전부
     * 선택돼 있을 때(editor Spec §24.4·§24.8)의 처분.
     */
    @Test
    fun `select all item is disabled and ignores tap when isActionEnabled returns false for SelectAll`() {
        var actionCount = 0

        composeRule.setContent {
            DocunoteTheme {
                TextContextMenu(
                    anchorScreenPx = Offset(100f, 100f),
                    actions = listOf(TextContextMenuAction.Paste, TextContextMenuAction.SelectAll),
                    onAction = { actionCount++ },
                    onDismiss = {},
                    isActionEnabled = { action -> action != TextContextMenuAction.SelectAll }
                )
            }
        }

        composeRule.onNodeWithTag(TextContextMenuTestTags.SELECT_ALL_ITEM).assertIsDisplayed()
        composeRule.onNodeWithTag(TextContextMenuTestTags.SELECT_ALL_ITEM).assertIsNotEnabled()
        composeRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).assertIsEnabled()

        composeRule.onNodeWithTag(TextContextMenuTestTags.SELECT_ALL_ITEM).performClick()

        assertThat(actionCount).isEqualTo(0)
    }

    /**
     * TCM-15 — 활성 상태의 전체 선택 항목 tap 시 `onAction(SelectAll)` 이 정확히 1회 호출된다.
     */
    @Test
    fun `tapping select all item invokes onAction with SelectAll when enabled`() {
        var actioned: TextContextMenuAction? = null
        var actionCount = 0

        composeRule.setContent {
            DocunoteTheme {
                TextContextMenu(
                    anchorScreenPx = Offset(100f, 100f),
                    actions = listOf(TextContextMenuAction.Paste, TextContextMenuAction.SelectAll),
                    onAction = {
                        actioned = it
                        actionCount++
                    },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithTag(TextContextMenuTestTags.SELECT_ALL_ITEM).performClick()

        assertThat(actioned).isEqualTo(TextContextMenuAction.SelectAll)
        assertThat(actionCount).isEqualTo(1)
    }
}
