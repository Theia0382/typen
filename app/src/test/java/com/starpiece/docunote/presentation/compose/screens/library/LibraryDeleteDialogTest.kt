package com.starpiece.docunote.presentation.compose.screens.library

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.presentation.compose.screens.library.dialogs.DeleteConfirmDialog
import com.starpiece.docunote.testing.compose.LibraryCardRobot
import com.starpiece.docunote.testing.compose.LibraryScreenHarness
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * LIB-INT-DELETE-1 — 실제 [LibraryScreen] 에서 카드 메뉴 "삭제" → [DeleteConfirmDialog] → 확인이 상태 보유자를 거쳐 저장소의
 * 삭제에 닿고, 카드가 사라지는지 본다.
 *
 * [LibraryScreenHarness] 가 실제 화면을 실 상태 보유자 위에 합성한다 — 대화상자 확인은 화면의 결선대로 상태 보유자의 삭제를
 * 부르고, 상태 보유자는 앱 수명 실행기에서 가짜 저장소를 부른다. 카드의 표시 순서도 상태 보유자가 정한다(수정 시각
 * 내림차순) — 가짜 저장소는 넣은 순서 그대로 내보낸다.
 *
 * | ID | 시나리오 |
 * |---|---|
 * | A | 두 카드 중 맨 앞 카드 삭제 — 맨 앞은 수정 시각이 더 늦은 항목이고, 저장소 삭제 1회 뒤 다른 카드만 남음 |
 * | B | 취소 — 저장소 미호출 · 항목 유지 |
 * | C | 마지막 카드 삭제 — 빈 상태 문구 |
 * | D | 대화상자 본문에 대상 표시명 |
 *
 * @see LibraryScreen
 * @see DeleteConfirmDialog
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h800dp-land")
class LibraryDeleteDialogTest : BaseTest() {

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
        }

    /**
     * LIB-INT-DELETE-1-A: 저장소에는 수정 시각이 이른 항목을 먼저 넣는다. 화면의 맨 앞 카드는 수정 시각이 늦은 "삭제 대상" 이어야
     * 하고, 맨 앞 ⋮([LibraryCardRobot.clickCardMenu] 는 첫 더보기 버튼을 누른다) → "삭제" → 확인이 그 항목만 지운다. 목록을
     * 받은 순서대로 그렸다면 맨 앞 카드가 "유지 대상" 이라 삭제 기록이 달라진다.
     */
    @Test
    fun `LIB-INT-DELETE-1-A happy path removes card and updates repository`() {
        val h = host(
            makeItem(id = "keep-a", displayName = "유지 대상", modifiedAt = 100L),
            makeItem(id = "delete-b", displayName = "삭제 대상", modifiedAt = 200L),
        )

        LibraryCardRobot(composeTestRule)
            .assertCardVisible("삭제 대상")
            .assertCardVisible("유지 대상")
            .clickCardMenu("삭제 대상")
            .clickDeleteMenuItem()

        composeTestRule.onNodeWithText("문서 삭제").assertIsDisplayed()

        LibraryCardRobot(composeTestRule).confirmDeleteDialog()

        composeTestRule.waitUntil(timeoutMillis = 5_000L) { h.repository.snapshot().size == 1 }

        assertThat(h.repository.deleted).containsExactly("delete-b")
        assertThat(h.repository.snapshot().single().id).isEqualTo("keep-a")
        composeTestRule.onNodeWithText("유지 대상").assertIsDisplayed()
        assertThat(h.notices).isEmpty()
    }

    /** LIB-INT-DELETE-1-B: 대화상자 "취소" — 저장소 미호출, 항목 유지. */
    @Test
    fun `LIB-INT-DELETE-1-B cancel preserves item`() {
        val item = makeItem(id = "cancel-target", displayName = "취소 대상")
        val h = host(item)

        LibraryCardRobot(composeTestRule)
            .clickCardMenu("취소 대상")
            .clickDeleteMenuItem()

        composeTestRule.onNodeWithText("문서 삭제").assertIsDisplayed()

        LibraryCardRobot(composeTestRule).cancelDialog()
        composeTestRule.waitForIdle()

        assertThat(h.repository.deleted).isEmpty()
        assertThat(h.repository.snapshot()).containsExactly(item)
        LibraryCardRobot(composeTestRule).assertCardVisible("취소 대상")
    }

    /** LIB-INT-DELETE-1-C: 마지막 카드를 지우면 빈 상태 문구가 보인다. */
    @Test
    fun `LIB-INT-DELETE-1-C last item delete shows empty state`() {
        val h = host(makeItem(id = "last-target", displayName = "마지막 카드"))

        LibraryCardRobot(composeTestRule)
            .assertCardVisible("마지막 카드")
            .clickCardMenu("마지막 카드")
            .clickDeleteMenuItem()
            .confirmDeleteDialog()

        composeTestRule.waitUntil(timeoutMillis = 5_000L) { h.repository.snapshot().isEmpty() }

        LibraryCardRobot(composeTestRule).assertEmptyState()
        assertThat(h.repository.deleted).containsExactly("last-target")
    }

    /** LIB-INT-DELETE-1-D: 대화상자 본문이 대상 표시명을 적는다. */
    @Test
    fun `LIB-INT-DELETE-1-D dialog displays target display name`() {
        host(makeItem(id = "named-target", displayName = "이름표시 검증용"))

        LibraryCardRobot(composeTestRule)
            .clickCardMenu("이름표시 검증용")
            .clickDeleteMenuItem()

        composeTestRule
            .onNodeWithText("\"이름표시 검증용\" 을(를) 삭제하시겠습니까?\n이 작업은 되돌릴 수 없습니다.")
            .assertIsDisplayed()
    }
}
