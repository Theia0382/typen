package com.starpiece.docunote.testing.compose

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput

/**
 * Library 카드/다이얼로그 액션 캡슐화 Robot.
 *
 * # Robot 패턴 (Test 가독성)
 *
 * Compose semantics 트리 노출 (`onNodeWithContentDescription`, `onNodeWithText` 등) 을
 * 테스트 메서드에서 직접 다루지 않고, 의미 단위 메서드 (`clickRenameMenuItem()`, `enterRenameText()`
 * 등) 로 추상화한다. 여러 테스트에서 재사용한다.
 *
 * # 진입점 정책
 *
 * 본 Robot 은 [LibraryScreenContent] 를 직접 합성한 화면과 [LibraryScreenHarness] 가 합성한 실제 [LibraryScreen] 양쪽에서
 * 동일한 시맨틱 (contentDescription / 텍스트) 을 노출한다는 가정 하에 작동한다.
 * `LibraryItemCard` 의 Material3 시맨틱 정책:
 *
 * | 액션 | Compose Node 식별자 | 출처 |
 * |---|---|---|
 * | 카드 ⋮ 메뉴 열기 | `contentDescription = "더보기"` 이면서 격자 안 — [cardMoreButton] | LibraryItemCard.kt |
 * | "이름 변경" 메뉴 항목 | `text = "이름 변경"` | LibraryItemCard.kt |
 * | "내보내기" 메뉴 항목 | `text = "내보내기"` | LibraryItemCard.kt |
 * | "PDF로 내보내기" 메뉴 항목 | `text = "PDF로 내보내기"` | LibraryItemCard.kt |
 * | "삭제" 메뉴 항목 | `text = "삭제"` | LibraryItemCard.kt |
 * | RenameDialog 입력 필드 | `text = "새 이름"` (label 매칭) | RenameDialog.kt |
 * | RenameDialog 확인 | `text = "확인"` | RenameDialog.kt |
 * | RenameDialog 취소 / DeleteDialog 취소 | `text = "취소"` | Both dialogs |
 * | DeleteConfirmDialog 삭제 | `text = "삭제"` | DeleteConfirmDialog.kt |
 * | AppBar Import | `contentDescription = "가져오기"` | LibraryAppBar.kt |
 * | AppBar 더보기 메뉴 열기 | `contentDescription = "더보기"` (격자 밖) | LibraryAppBar.kt |
 * | FAB 새 문서 | `contentDescription = "새 문서"` | `LibraryScreenContent` (LibraryScreen.kt) |
 *
 * # 다중 카드의 메뉴 조작
 *
 * 한 화면에 여러 카드가 있을 때 "더보기" contentDescription 노드도 여러 개다(앱 바 더보기 버튼도 같은 설명이다).
 * [clickCardMenu] 는 `displayName` 카드가 보이는지 먼저 확인한 뒤 **첫 카드 "더보기" 노드**([cardMoreButton] — 격자 안의
 * "더보기")를 누른다 — 카드가 여럿이면 표시 순서 맨 앞 카드의 메뉴가 열린다. 그래서
 * 다중 카드 시나리오는 메뉴를 열 카드가 맨 앞에 오도록 목록을 구성한다(맨 앞이 아닌 카드의 메뉴는 이 helper 로 열지 않는다).
 *
 * # 사용 패턴 (표시 · 콜백 시나리오)
 *
 * ```kotlin
 * @Test
 * fun `rename via menu item triggers callback`() {
 *     val item = makeItem(displayName = "Original")
 *     var renamed: LibraryItem? = null
 *     LibraryScreenTestSetup.setupLibraryScreen(
 *         rule = composeTestRule,
 *         items = listOf(item),
 *         callbacks = LibraryScreenCallbacks(onRename = { renamed = it }),
 *     )
 *
 *     LibraryCardRobot(composeTestRule)
 *         .clickCardMenu(displayName = "Original")
 *         .clickRenameMenuItem()
 *
 *     assertThat(renamed).isEqualTo(item)
 * }
 * ```
 *
 * @param rule Compose 테스트 룰 (`createComposeRule()` 결과)
 */
class LibraryCardRobot(
    private val rule: ComposeContentTestRule,
) {

    // ─────────── 카드 시각 검증 ───────────

    /**
     * 카드 displayName 이 화면에 표시되는지 검증한다.
     */
    fun assertCardVisible(displayName: String): LibraryCardRobot {
        rule.waitForIdle()
        rule.onNodeWithText(displayName).assertIsDisplayed()
        return this
    }

    /**
     * 카드 displayName 이 화면에 표시되지 않는지 검증한다 (삭제 후 등).
     */
    fun assertCardNotVisible(displayName: String): LibraryCardRobot {
        rule.waitForIdle()
        rule.onNodeWithText(displayName).assertIsNotDisplayed()
        return this
    }

    /**
     * 빈 라이브러리 안내 텍스트 ("문서가 없습니다") 가 표시되는지 검증한다 (LIB-COMPOSE-EMPTYSTATE-1).
     */
    fun assertEmptyState(): LibraryCardRobot {
        rule.waitForIdle()
        rule.onNodeWithText("문서가 없습니다").assertIsDisplayed()
        return this
    }

    // ─────────── 카드 ⋮ 메뉴 ───────────

    /**
     * 첫 카드 "더보기" (MoreVert) 버튼을 클릭하여 DropdownMenu 를 연다 — 카드가 여럿이면 표시 순서 맨 앞 카드의 메뉴다.
     *
     * @param displayName 메뉴를 열 카드의 displayName — 그 카드가 보이는지만 먼저 확인한다(누를 버튼을 고르지는 않는다)
     */
    fun clickCardMenu(displayName: String): LibraryCardRobot {
        rule.waitForIdle()
        // 1) 카드가 화면에 존재하는지 사전 검증 (실패 시 메시지가 명확)
        rule.onNodeWithText(displayName).assertIsDisplayed()
        // 2) 첫 카드 "더보기" IconButton 클릭 — 여러 카드면 표시 순서 맨 앞 카드(앱 바 더보기는 격자 밖이라 제외)
        rule.onAllNodes(cardMoreButton)[0].performClick()
        rule.waitForIdle()
        return this
    }

    /**
     * DropdownMenu 의 "이름 변경" 항목을 클릭한다.
     */
    fun clickRenameMenuItem(): LibraryCardRobot {
        rule.waitForIdle()
        rule.onNodeWithText("이름 변경").performClick()
        rule.waitForIdle()
        return this
    }

    /**
     * DropdownMenu 의 "내보내기" 항목을 클릭한다 (.dnote Export).
     */
    fun clickExportMenuItem(): LibraryCardRobot {
        rule.waitForIdle()
        rule.onNodeWithText("내보내기").performClick()
        rule.waitForIdle()
        return this
    }

    /**
     * DropdownMenu 의 "PDF로 내보내기" 항목을 클릭한다.
     */
    fun clickPdfExportMenuItem(): LibraryCardRobot {
        rule.waitForIdle()
        rule.onNodeWithText("PDF로 내보내기").performClick()
        rule.waitForIdle()
        return this
    }

    /**
     * DropdownMenu 의 "삭제" 항목을 클릭한다.
     *
     * "삭제" 텍스트는 (a) 카드 메뉴 항목, (b) DeleteConfirmDialog 의 confirm 버튼 양쪽에서 사용된다.
     * 본 메서드는 카드 메뉴 항목 (DropdownMenuItem) 클릭에 사용된다 — 호출 시점에 Dialog 가 아직
     * 열려 있지 않은 상태가 보장되어야 한다.
     */
    fun clickDeleteMenuItem(): LibraryCardRobot {
        rule.waitForIdle()
        rule.onNodeWithText("삭제").performClick()
        rule.waitForIdle()
        return this
    }

    // ─────────── RenameDialog ───────────

    /**
     * RenameDialog 의 이름 칸(상태 기반 외곽선 필드)에 텍스트를 입력한다 (기존 텍스트 clear 후 입력).
     *
     * @param text 입력할 새 displayName (trim 전 raw)
     */
    fun enterRenameText(text: String): LibraryCardRobot {
        rule.waitForIdle()
        // 이름 칸의 label 텍스트 "새 이름" 을 통해 노드 식별 (RenameDialog)
        val field = rule.onNodeWithText("새 이름")
        field.performTextClearance()
        field.performTextInput(text)
        rule.waitForIdle()
        return this
    }

    /**
     * RenameDialog 의 "확인" 버튼을 클릭한다.
     */
    fun confirmRenameDialog(): LibraryCardRobot {
        rule.waitForIdle()
        rule.onNodeWithText("확인").performClick()
        rule.waitForIdle()
        return this
    }

    // ─────────── DeleteConfirmDialog ───────────

    /**
     * DeleteConfirmDialog 의 destructive "삭제" 버튼을 클릭한다.
     *
     * 본 메서드는 이미 Dialog 가 열려 있다는 전제로 호출되어야 한다.
     */
    fun confirmDeleteDialog(): LibraryCardRobot {
        rule.waitForIdle()
        // Dialog 가 표시된 시점에서 "삭제" 텍스트 노드는 destructive 버튼만 포함한다
        // (메뉴 항목은 onClick 으로 닫힘 후 사라짐).
        rule.onNodeWithText("삭제").performClick()
        rule.waitForIdle()
        return this
    }

    // ─────────── 공용 ───────────

    /**
     * 현재 열려 있는 Dialog 의 "취소" 버튼을 클릭한다 (Rename / Delete 공용).
     */
    fun cancelDialog(): LibraryCardRobot {
        rule.waitForIdle()
        rule.onNodeWithText("취소").performClick()
        rule.waitForIdle()
        return this
    }

    // ─────────── AppBar / FAB ───────────

    /**
     * LibraryAppBar 의 "가져오기" IconButton 을 클릭한다 (LS-7).
     */
    fun clickImportButton(): LibraryCardRobot {
        rule.waitForIdle()
        rule.onNodeWithContentDescription("가져오기").performClick()
        rule.waitForIdle()
        return this
    }

    /**
     * LibraryScreen 의 "새 문서" FAB 를 클릭한다 (LS-5, LIB-COMPOSE-FAB-1).
     */
    fun clickNewDocumentFab(): LibraryCardRobot {
        rule.waitForIdle()
        rule.onNodeWithContentDescription("새 문서").performClick()
        rule.waitForIdle()
        return this
    }
}

/**
 * 카드의 더보기(⋮) 버튼 — 설명 "더보기" 이면서 스크롤 가능한 격자 안에 있는 노드.
 *
 * Library 앱 바의 더보기 버튼도 설명이 "더보기" 라, 설명만으로 찾으면 앱 바 버튼이 함께 걸린다. 카드는 격자(스크롤
 * 동작을 가진 조상) 안에 있고 앱 바는 밖에 있으므로 조상 조건으로 카드만 고른다.
 */
val cardMoreButton: SemanticsMatcher = hasContentDescription("더보기") and hasAnyAncestor(hasScrollAction())
