package com.starpiece.docunote.presentation.compose.screens.library

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.testing.compose.LibraryScreenHarness
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * LIB-COMPOSE-SCROLL-PERF-1 — 실제 [LibraryScreen] 이 대량 목록(100 · 1000)을 충돌 없이 합성 · 스크롤하는지 본다.
 *
 * [LibraryScreenHarness] 가 실제 화면을 실 상태 보유자 위에 합성한다. 가짜 저장소에는 수정 시각이 이른 항목부터(`Doc 0` →
 * `Doc N-1`) 넣는다 — 표시 순서는 상태 보유자가 수정 시각 내림차순으로 정하므로 맨 앞 카드는 `Doc N-1`, 맨 끝 카드는
 * `Doc 0` 이다. 정렬 규칙 자체의 판정은 상태 보유자 테스트가 하고, 여기서는 그 결과가 격자에 그려지는 것을 본다.
 *
 * 정량 성능(프레임 시간 · 메모리)은 이 테스트의 범위가 아니다 — Macrobenchmark 측정 모듈이 잰다.
 *
 * | ID | 시나리오 | 확인 |
 * |---|---|---|
 * | A | 100 항목 | 맨 앞 카드 표시 + 합성된 더보기 버튼이 1 ~ 50 개(지연 격자가 보이는 칸만 합성) |
 * | B | 1000 항목 | 같은 확인 — 1000 항목에서도 보이는 칸만 합성 |
 * | C | 1000 항목 + 마지막 칸으로 스크롤 | 맨 끝 카드 `Doc 0` 표시 |
 * | D | 1000 항목 + 첫 더보기 | 카드 메뉴의 "이름 변경" 표시 |
 * | E | 0 → 1000 → 0 | 빈 상태로 돌아오고 카드가 트리에 남지 않음 |
 *
 * @see LibraryScreen
 * @see LibraryEmptyStateScenarioTest
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h800dp-land")
class LibraryScrollScenarioTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private var harness: LibraryScreenHarness? = null

    @After
    fun closeHarness() {
        harness?.close()
    }

    /** `Doc 0` ~ `Doc count-1` — 수정 시각이 인덱스와 같아, 이른 항목부터 넣은 목록이다. */
    private fun seedItems(count: Int): List<LibraryItem> = List(count) { i ->
        LibraryItem(
            id = "id-$i",
            displayName = "Doc $i",
            sourceUri = "/tmp/test/id-$i.dnote",
            createdAt = 0L,
            modifiedAt = i.toLong(),
        )
    }

    private fun host(items: List<LibraryItem>): LibraryScreenHarness =
        LibraryScreenHarness(items).also {
            harness = it
            it.setContent(composeTestRule)
            composeTestRule.waitForIdle()
        }

    private fun assertOnlyVisibleCellsComposed() {
        val visibleMoreNodes = composeTestRule
            .onAllNodesWithContentDescription("더보기", useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertThat(visibleMoreNodes.size).isAtMost(50)
        assertThat(visibleMoreNodes.size).isAtLeast(1)
    }

    /** LIB-COMPOSE-SCROLL-PERF-1-A: 100 항목 — 맨 앞 카드 `Doc 99` 가 보이고 보이는 칸만 합성된다. */
    @Test
    fun `LIB-COMPOSE-SCROLL-PERF-1-A 100 items composes without crash`() {
        host(seedItems(100))

        composeTestRule.onNodeWithText("Doc 99").assertIsDisplayed()
        assertOnlyVisibleCellsComposed()
    }

    /** LIB-COMPOSE-SCROLL-PERF-1-B: 1000 항목 — 맨 앞 카드 `Doc 999` 가 보이고 보이는 칸만 합성된다. */
    @Test
    fun `LIB-COMPOSE-SCROLL-PERF-1-B 1000 items composes without crash`() {
        host(seedItems(1000))

        composeTestRule.onNodeWithText("Doc 999").assertIsDisplayed()
        assertOnlyVisibleCellsComposed()
    }

    /**
     * LIB-COMPOSE-SCROLL-PERF-1-C: 1000 항목에서 격자를 마지막 칸으로 스크롤하면 맨 끝 카드 `Doc 0` 이 보인다.
     *
     * 화면에서 스크롤 동작을 가진 노드는 격자 하나다 — 앱 바 · 새 문서 버튼 · 카드는 스크롤 동작을 갖지 않는다.
     */
    @Test
    fun `LIB-COMPOSE-SCROLL-PERF-1-C 1000 items scroll to last index reaches end`() {
        host(seedItems(1000))

        composeTestRule.onNode(hasScrollAction()).performScrollToIndex(999)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Doc 0").assertIsDisplayed()
    }

    /**
     * LIB-COMPOSE-SCROLL-PERF-1-D: 1000 항목에서 보이는 첫 더보기 버튼을 누르면 카드 메뉴가 열린다.
     *
     * 스크롤 직후에는 첫 더보기 노드가 화면 경계에 남은 칸을 가리킬 수 있어, 메뉴는 스크롤하지 않은 처음 화면에서 본다
     * (스크롤 자체는 C 가 본다).
     */
    @Test
    fun `LIB-COMPOSE-SCROLL-PERF-1-D large library card menu click shows menu`() {
        host(seedItems(1000))

        composeTestRule.onNodeWithText("Doc 999").assertIsDisplayed()

        val moreButtons = composeTestRule.onAllNodesWithContentDescription("더보기", useUnmergedTree = true)
        assertThat(moreButtons.fetchSemanticsNodes().size).isAtLeast(1)
        moreButtons[0].performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("이름 변경").assertIsDisplayed()
    }

    /** LIB-COMPOSE-SCROLL-PERF-1-E: 빈 목록 → 1000 항목 → 빈 목록 — 빈 상태로 돌아오고 카드가 트리에 남지 않는다. */
    @Test
    fun `LIB-COMPOSE-SCROLL-PERF-1-E empty to thousand then back to empty restores empty state`() {
        val h = host(emptyList())
        composeTestRule.onNodeWithText("문서가 없습니다").assertIsDisplayed()

        h.repository.replaceAll(seedItems(1000))
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Doc 999").assertIsDisplayed()

        h.repository.replaceAll(emptyList())
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("문서가 없습니다").assertIsDisplayed()
        composeTestRule.onNodeWithText("Doc 999").assertDoesNotExist()
    }
}
