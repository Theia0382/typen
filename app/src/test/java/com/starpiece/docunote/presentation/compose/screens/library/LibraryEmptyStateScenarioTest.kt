package com.starpiece.docunote.presentation.compose.screens.library

import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.testing.compose.LibraryCardRobot
import com.starpiece.docunote.testing.compose.LibraryScreenHarness
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * LIB-COMPOSE-EMPTYSTATE-1 + LIB-COMPOSE-FAB-1 — 실제 [LibraryScreen] 의 빈 상태 분기와 새 문서 버튼.
 *
 * [LibraryScreenHarness] 가 실제 화면을 실 상태 보유자 위에 합성한다. 빈 상태 분기는 상태 보유자의 목록 상태가 비었을 때만
 * 보이고, 새 문서 버튼은 화면의 결선대로 상태 보유자의 생성을 부른다 — 상태 보유자가 앱 수명 실행기에서 가짜 저장소의 생성을
 * 마치면 생성 완료 사건이 화면의 이동 콜백으로 간다. [LibraryEmptyState] 단독 컴포저블의 문구는 [LibraryEmptyStateTest] 가 본다.
 *
 * | ID | 시나리오 |
 * |---|---|
 * | EMPTYSTATE-1-A | 빈 라이브러리 — 빈 상태 두 문구 |
 * | EMPTYSTATE-1-B | 빈 라이브러리에서도 새 문서 버튼이 보인다 |
 * | EMPTYSTATE-1-C | 목록이 빈 상태에서 항목 하나로 바뀌면 빈 상태가 사라지고 카드가 보인다 |
 * | EMPTYSTATE-1-D | 항목이 있으면 빈 상태 문구가 트리에 없다 |
 * | FAB-1-A | 새 문서 버튼 — 저장소 생성 1회 + 만든 항목 id 로 생성 완료 이동 |
 * | FAB-1-B | 항목이 있어도 새 문서 버튼이 보인다 |
 * | FAB-1-C | 새 문서 버튼에 "새 문서" 설명과 클릭 동작이 있다 |
 *
 * @see LibraryScreen
 * @see LibraryEmptyStateTest
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h800dp-land")
class LibraryEmptyStateScenarioTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private var harness: LibraryScreenHarness? = null

    @After
    fun closeHarness() {
        harness?.close()
    }

    private fun makeItem(id: String, displayName: String, modifiedAt: Long = 100L): LibraryItem = LibraryItem(
        id = id,
        displayName = displayName,
        sourceUri = "/tmp/test/$id.dnote",
        createdAt = 0L,
        modifiedAt = modifiedAt,
    )

    private fun host(vararg items: LibraryItem): LibraryScreenHarness =
        LibraryScreenHarness(items.toList()).also {
            harness = it
            it.setContent(composeTestRule)
            composeTestRule.waitForIdle()
        }

    /** LIB-COMPOSE-EMPTYSTATE-1-A: 빈 라이브러리는 빈 상태 두 문구를 보인다. */
    @Test
    fun `LIB-COMPOSE-EMPTYSTATE-1-A empty library shows empty state text`() {
        host()

        composeTestRule.onNodeWithText("문서가 없습니다").assertIsDisplayed()
        composeTestRule.onNodeWithText("새 문서를 만들어 시작하세요").assertIsDisplayed()
    }

    /** LIB-COMPOSE-EMPTYSTATE-1-B: 빈 상태에서도 새 문서 버튼이 보인다. */
    @Test
    fun `LIB-COMPOSE-EMPTYSTATE-1-B empty library still shows fab`() {
        host()

        LibraryCardRobot(composeTestRule).assertEmptyState()
        composeTestRule.onNodeWithContentDescription("새 문서").assertIsDisplayed()
    }

    /** LIB-COMPOSE-EMPTYSTATE-1-C: 저장소 목록이 빈 상태에서 항목 하나로 바뀌면 카드가 보이고 빈 상태가 사라진다. */
    @Test
    fun `LIB-COMPOSE-EMPTYSTATE-1-C transition empty to populated removes empty state`() {
        val h = host()
        LibraryCardRobot(composeTestRule).assertEmptyState()

        h.repository.replaceAll(listOf(makeItem(id = "new-doc-id", displayName = "신규 문서")))
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("신규 문서").assertIsDisplayed()
        composeTestRule.onNodeWithText("문서가 없습니다").assertDoesNotExist()
    }

    /** LIB-COMPOSE-EMPTYSTATE-1-D: 항목이 있으면 빈 상태 문구가 트리에 없다. */
    @Test
    fun `LIB-COMPOSE-EMPTYSTATE-1-D non empty library does not show empty state`() {
        host(makeItem(id = "id-1", displayName = "기존 문서"))

        composeTestRule.onNodeWithText("기존 문서").assertIsDisplayed()
        composeTestRule.onNodeWithText("문서가 없습니다").assertDoesNotExist()
        composeTestRule.onNodeWithText("새 문서를 만들어 시작하세요").assertDoesNotExist()
    }

    /** LIB-COMPOSE-FAB-1-A: 새 문서 버튼 — 저장소 생성이 한 번 돌고, 만든 항목 id 로 생성 완료 이동이 한 번 온다. */
    @Test
    fun `LIB-COMPOSE-FAB-1-A fab click invokes on create document`() {
        val h = host()

        LibraryCardRobot(composeTestRule).clickNewDocumentFab()
        composeTestRule.waitUntil(timeoutMillis = 5_000L) { h.openedCreated.isNotEmpty() }

        assertThat(h.repository.createCalls).isEqualTo(1)
        assertThat(h.openedCreated).containsExactly("created-1")
        assertThat(h.openedEditor).isEmpty()
    }

    /** LIB-COMPOSE-FAB-1-B: 항목이 있어도 새 문서 버튼이 보인다. */
    @Test
    fun `LIB-COMPOSE-FAB-1-B fab visible in populated state`() {
        host(makeItem(id = "id-1", displayName = "Populated 문서"))

        composeTestRule.onNodeWithText("Populated 문서").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("새 문서").assertIsDisplayed()
    }

    /** LIB-COMPOSE-FAB-1-C: 새 문서 버튼은 "새 문서" 설명과 클릭 동작을 노출한다. */
    @Test
    fun `LIB-COMPOSE-FAB-1-C fab content description is present and clickable`() {
        host()

        composeTestRule
            .onNodeWithContentDescription("새 문서")
            .assertIsDisplayed()
            .assertHasClickAction()
            .performClick()

        composeTestRule.waitForIdle()
    }
}
