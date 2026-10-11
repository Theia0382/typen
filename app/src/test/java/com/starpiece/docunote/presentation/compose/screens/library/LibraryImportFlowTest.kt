package com.starpiece.docunote.presentation.compose.screens.library

import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.notice.UserNotice
import com.starpiece.docunote.testing.compose.LibraryCardRobot
import com.starpiece.docunote.testing.compose.LibraryScreenHarness
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

/**
 * LIB-INT-IMPORT-1 — 실제 [LibraryScreen] 에서 앱 바 "가져오기" → 문서 선택기 결과가 SAF 결선 컴포넌트를 거쳐 저장소의
 * 가져오기에 닿고, 등재된 문서가 카드로 돌아오는지 본다.
 *
 * [LibraryScreenHarness] 가 실제 화면을 실 상태 보유자 · 실 SAF 결선 컴포넌트 위에 합성하고, 시스템 문서 선택기 대신 테스트
 * 선택기 등록부를 넣는다. 화면이 띄운 선택기의 입력(MIME 목록)이 등록부에 기록되고, 테스트가 돌려준 문서 Uri 는 화면의 선택기
 * 결과 콜백 → 결선 컴포넌트의 가져오기 → 제공자 호출 경계 대역(표시명 · 입력 스트림) → 가짜 저장소로 간다. 결과 알림은 결선
 * 컴포넌트가 알림 포트로 낸다 — 알림이 Toast 로 뜨는 것은 알림 구현의 몫이라 여기서는 알림 종류를 본다.
 *
 * | ID | 시나리오 |
 * |---|---|
 * | A | 앱 바 "가져오기" — 문서 열기 선택기가 `.dnote` MIME 목록으로 한 번 뜬다 |
 * | B | 선택기 결과 문서 — 끝의 `.dnote` 를 뗀 표시명으로 등재 · 카드 표시 · 가져오기 완료 알림 |
 * | C | 저장소 가져오기 실패 — 카드 없음 · 빈 상태 유지 · 가져오기 실패 알림 |
 *
 * 실제 시스템 문서 선택기 UI 와 `ContentResolver` 는 이 계층이 보지 못한다(실기기 확인).
 *
 * @see LibraryScreen
 * @see LibraryAppBar
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h800dp-land")
class LibraryImportFlowTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private var harness: LibraryScreenHarness? = null

    @After
    fun closeHarness() {
        harness?.close()
    }

    private fun host(): LibraryScreenHarness =
        LibraryScreenHarness().also {
            harness = it
            it.setContent(composeTestRule)
        }

    /** 앱 바 "가져오기" 를 눌러 띄운 선택기에 [document] 를 결과로 돌려준다. */
    private fun LibraryScreenHarness.pickDocument(document: Uri) {
        LibraryCardRobot(composeTestRule).clickImportButton()
        val launch = pickers.launches.single()
        composeTestRule.runOnIdle { pickers.complete(launch, document) }
        composeTestRule.waitForIdle()
    }

    /** LIB-INT-IMPORT-1-COMPOSE-A: 앱 바 "가져오기" — 문서 열기 선택기가 `.dnote` MIME 목록으로 한 번 뜬다. */
    @Test
    fun `LIB-INT-IMPORT-1-COMPOSE-A app bar import click invokes on import`() {
        val h = host()

        LibraryCardRobot(composeTestRule)
            .assertEmptyState()
            .clickImportButton()

        val launch = h.pickers.launches.single()
        assertThat((launch.input as Array<*>).toList())
            .containsExactly("application/vnd.docunote.document+zip", "application/octet-stream", "application/zip")
            .inOrder()
        assertThat(h.repository.imported).isEmpty()
    }

    /** LIB-INT-IMPORT-1-COMPOSE-B: 선택기가 돌려준 문서가 등재돼 카드로 보이고, 가져오기 완료를 알린다. */
    @Test
    fun `LIB-INT-IMPORT-1-COMPOSE-B post import card appears in grid`() {
        val h = host()
        LibraryCardRobot(composeTestRule).assertEmptyState()

        h.pickDocument(Uri.parse("content://test/documents/1"))

        composeTestRule.waitUntil(timeoutMillis = 5_000L) { h.repository.snapshot().isNotEmpty() }

        assertThat(h.repository.imported).containsExactly("가져온 문서")
        composeTestRule.onNodeWithText("가져온 문서").assertIsDisplayed()
        assertThat(h.notices).containsExactly(UserNotice.ImportCompleted("가져온 문서"))
    }

    /** LIB-INT-IMPORT-1-COMPOSE-C: 저장소가 가져오기에 실패하면 카드가 생기지 않고 가져오기 실패를 알린다. */
    @Test
    fun `LIB-INT-IMPORT-1-COMPOSE-C import failure does not add card`() {
        val h = host()
        h.repository.importFailure = IOException("가져오기 실패 대역")
        LibraryCardRobot(composeTestRule).assertEmptyState()

        h.pickDocument(Uri.parse("content://test/documents/2"))

        assertThat(h.repository.imported).containsExactly("가져온 문서")
        assertThat(h.repository.snapshot()).isEmpty()
        // 코루틴의 예외 복원이 원인을 같은 메시지의 새 인스턴스로 바꿀 수 있어 종류와 메시지로 본다
        val notice = h.notices.single()
        assertThat(notice).isInstanceOf(UserNotice.ImportFailed::class.java)
        val cause = (notice as UserNotice.ImportFailed).cause
        assertThat(cause).isInstanceOf(IOException::class.java)
        assertThat(cause).hasMessageThat().isEqualTo("가져오기 실패 대역")
        LibraryCardRobot(composeTestRule).assertEmptyState()
    }
}
