package com.starpiece.docunote.presentation.compose.screens.library

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.presentation.compose.screens.library.dialogs.RenameDialog
import com.starpiece.docunote.testing.compose.LibraryCardRobot
import com.starpiece.docunote.testing.compose.LibraryScreenHarness
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * LIB-INT-RENAME-1 — 실제 [LibraryScreen] 에서 카드 메뉴 "이름 변경" → [RenameDialog] → 확인이 상태 보유자를 거쳐 저장소의
 * 이름 변경에 닿고, 바뀐 이름이 카드에 돌아오는지 본다.
 *
 * [LibraryScreenHarness] 가 실제 화면을 실 상태 보유자 위에 합성한다 — 대화상자 확인은 화면의 결선대로 상태 보유자의
 * 이름 변경을 부르고, 상태 보유자는 앱 수명 실행기에서 가짜 저장소를 부른다. 가짜 저장소의 목록 흐름이 상태 보유자의
 * 목록 상태를 거쳐 카드로 돌아온다. 대화상자의 입력 정책(빈 이름 · 같은 이름 · 길이 제한 없음)도 같은 화면에서 본다.
 *
 * | ID | 시나리오 |
 * |---|---|
 * | A | 정상 이름 변경 — 저장소 이름 변경 1회 + 카드가 새 이름 |
 * | B | 빈 입력 — 확인 비활성 · 안내 문구 · 저장소 미호출 |
 * | C | 취소 — 저장소 미호출 · 원래 이름 유지 |
 * | D | 같은 이름 — 확인 비활성 · 저장소 미호출 |
 * | E | 256자 이름 — 길이 제한 없이 그대로 저장소에 닿음 |
 *
 * @see LibraryScreen
 * @see RenameDialog
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h800dp-land")
class LibraryRenameDialogTest : BaseTest() {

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

    /** LIB-INT-RENAME-1-A: 카드 ⋮ → "이름 변경" → "변경된 이름" → "확인" — 저장소 이름 변경 + 카드 갱신. */
    @Test
    fun `LIB-INT-RENAME-1-A happy path updates card display name`() {
        val h = host(makeItem(id = "rename-a", displayName = "원본 이름"))

        LibraryCardRobot(composeTestRule)
            .assertCardVisible("원본 이름")
            .clickCardMenu("원본 이름")
            .clickRenameMenuItem()

        composeTestRule.onNodeWithText("이름 변경").assertIsDisplayed()

        LibraryCardRobot(composeTestRule)
            .enterRenameText("변경된 이름")
            .confirmRenameDialog()

        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            h.repository.snapshot().single().displayName == "변경된 이름"
        }

        assertThat(h.repository.renamed).containsExactly("rename-a" to "변경된 이름")
        LibraryCardRobot(composeTestRule).assertCardVisible("변경된 이름")
        composeTestRule.onNodeWithText("원본 이름").assertIsNotDisplayed()
        assertThat(h.notices).isEmpty()
    }

    /** LIB-INT-RENAME-1-B: 빈 입력이면 안내 문구가 보이고 "확인" 이 꺼진다. */
    @Test
    fun `LIB-INT-RENAME-1-B blank input disables confirm button`() {
        val h = host(makeItem(id = "rename-b", displayName = "원본 이름"))

        LibraryCardRobot(composeTestRule)
            .clickCardMenu("원본 이름")
            .clickRenameMenuItem()
            .enterRenameText("")

        composeTestRule.onNodeWithText("이름을 입력해 주세요").assertIsDisplayed()
        composeTestRule.onNodeWithText("확인").assertIsNotEnabled()
        assertThat(h.repository.renamed).isEmpty()
    }

    /** LIB-INT-RENAME-1-C: 입력 뒤 "취소" — 저장소 미호출, 원래 이름 유지. */
    @Test
    fun `LIB-INT-RENAME-1-C cancel preserves original name`() {
        val h = host(makeItem(id = "rename-c", displayName = "원본 이름"))

        LibraryCardRobot(composeTestRule)
            .clickCardMenu("원본 이름")
            .clickRenameMenuItem()
            .enterRenameText("변경하려다 취소")
            .cancelDialog()

        composeTestRule.waitForIdle()

        assertThat(h.repository.renamed).isEmpty()
        assertThat(h.repository.snapshot().single().displayName).isEqualTo("원본 이름")
        LibraryCardRobot(composeTestRule).assertCardVisible("원본 이름")
    }

    /** LIB-INT-RENAME-1-D: 입력이 처음 이름 그대로면 "확인" 이 꺼진다. */
    @Test
    fun `LIB-INT-RENAME-1-D unchanged input disables confirm button`() {
        val h = host(makeItem(id = "rename-d", displayName = "원본 이름"))

        LibraryCardRobot(composeTestRule)
            .clickCardMenu("원본 이름")
            .clickRenameMenuItem()

        composeTestRule.onNodeWithText("확인").assertIsNotEnabled()
        assertThat(h.repository.renamed).isEmpty()
    }

    /**
     * LIB-INT-RENAME-1-E: 256자 이름도 대화상자 · 상태 보유자 · 저장소 어디서도 잘리지 않고 그대로 닿는다 — 길이 상한이
     * 생기면 이 테스트가 빨개진다.
     */
    @Test
    fun `LIB-INT-RENAME-1-E long name passes through trim only no length cap`() {
        val h = host(makeItem(id = "rename-e", displayName = "원본 이름"))
        val longName = "긴".repeat(256)

        LibraryCardRobot(composeTestRule)
            .clickCardMenu("원본 이름")
            .clickRenameMenuItem()
            .enterRenameText(longName)
            .confirmRenameDialog()

        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            h.repository.snapshot().single().displayName == longName
        }

        assertThat(h.repository.renamed).containsExactly("rename-e" to longName)
    }
}
