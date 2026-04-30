package com.starpiece.docunote.testing.compose

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput

/**
 * Library 카드/다이얼로그 액션 캡슐화 Robot (DOCUNOTE-141 Stage 2, Planning §3.3.3).
 *
 * # Robot 패턴 (Test 가독성)
 *
 * Compose semantics 트리 노출 (`onNodeWithContentDescription`, `onNodeWithText` 등) 을
 * 테스트 메서드에서 직접 다루지 않고, 의미 단위 메서드 (`clickRenameMenuItem()`, `enterRenameText()`
 * 등) 로 추상화한다. Stage 4 (LIB-INT-RENAME-1, LIB-INT-DELETE-1) 에서 재사용한다.
 *
 * # 진입점 정책
 *
 * 본 Robot 은 Tier 2 ([LibraryScreenContent]) 또는 Tier 3 (실제 [LibraryScreen]) 양쪽 모두에서
 * 동일한 시맨틱 (contentDescription / 텍스트) 을 노출한다는 가정 하에 작동한다.
 * `LibraryItemCard` 의 Material3 시맨틱 정책 (Lines 247~322 인용):
 *
 * | 액션 | Compose Node 식별자 | 출처 |
 * |---|---|---|
 * | 카드 ⋮ 메뉴 열기 | `contentDescription = "더보기"` | LibraryItemCard.kt L254 |
 * | "이름 변경" 메뉴 항목 | `text = "이름 변경"` | LibraryItemCard.kt L262 |
 * | "내보내기" 메뉴 항목 | `text = "내보내기"` | LibraryItemCard.kt L275 |
 * | "PDF로 내보내기" 메뉴 항목 | `text = "PDF로 내보내기"` | LibraryItemCard.kt L290 |
 * | "삭제" 메뉴 항목 | `text = "삭제"` | LibraryItemCard.kt L306 |
 * | RenameDialog 입력 필드 | `text = "새 이름"` (label 매칭) | RenameDialog.kt L67 |
 * | RenameDialog 확인 | `text = "확인"` | RenameDialog.kt L83 |
 * | RenameDialog 취소 / DeleteDialog 취소 | `text = "취소"` | Both dialogs |
 * | DeleteConfirmDialog 삭제 | `text = "삭제"` | DeleteConfirmDialog.kt L52 |
 * | AppBar Import | `contentDescription = "가져오기"` | LibraryAppBar.kt (DOCUNOTE-137 Stage 3) |
 * | FAB 새 문서 | `contentDescription = "새 문서"` | LibraryScreen.kt L382 |
 *
 * # 다중 카드의 메뉴 조작
 *
 * 한 화면에 여러 카드가 있을 때 "더보기" contentDescription 노드도 여러 개다. [clickCardMenu] 는
 * `displayName` 으로 카드를 식별 → 같은 카드 내부의 "더보기" IconButton 만 클릭하기 위해, 정확한
 * 카드를 먼저 검증한 뒤 contentDescription 노드 중 첫 번째를 클릭하는 방식 대신, 두 단계로 분리:
 *
 * 1. `assertCardVisible(displayName)` 으로 카드 존재 확인
 * 2. `clickCardMenu(displayName)` — 다중 카드 환경에서는 호출자가 카드별 sub-tree 를 사용해야 한다
 *
 * 본 Stage 의 helper 는 단일 카드 시나리오 (Stage 4 의 RENAME-1, DELETE-1 — 1 개 항목) 를 우선
 * 지원한다. 다중 카드 환경의 정밀 disambiguation 은 Stage 6 (Scroll-Perf) 또는 후속 helper
 * 확장에서 다룬다 (YAGNI).
 *
 * # 사용 패턴 (Stage 4 LIB-INT-RENAME-1)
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
     * 지정한 displayName 카드의 ⋮ (MoreVert) 버튼을 클릭하여 DropdownMenu 를 연다.
     *
     * 단일 카드 시나리오 가정: 화면에 "더보기" contentDescription 노드가 단 하나만 존재.
     * 다중 카드 환경 disambiguation 은 호출자 책임 또는 후속 helper 확장 영역.
     *
     * @param displayName 클릭 대상 카드의 displayName (선검증용)
     */
    fun clickCardMenu(displayName: String): LibraryCardRobot {
        rule.waitForIdle()
        // 1) 카드가 화면에 존재하는지 사전 검증 (실패 시 메시지가 명확)
        rule.onNodeWithText(displayName).assertIsDisplayed()
        // 2) "더보기" IconButton 클릭 — 단일 카드 가정이라 하나의 노드만 매칭
        rule.onAllNodesWithContentDescription("더보기")[0].performClick()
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
     * DropdownMenu 의 "PDF로 내보내기" 항목을 클릭한다 (DOCUNOTE-99).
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
     * RenameDialog 의 OutlinedTextField 에 텍스트를 입력한다 (기존 텍스트 clear 후 입력).
     *
     * @param text 입력할 새 displayName (trim 전 raw)
     */
    fun enterRenameText(text: String): LibraryCardRobot {
        rule.waitForIdle()
        // OutlinedTextField 의 label 텍스트 "새 이름" 을 통해 노드 식별 (RenameDialog.kt L67)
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
     * LibraryAppBar 의 "가져오기" IconButton 을 클릭한다 (DOCUNOTE-137 Stage 3, LS-7).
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
