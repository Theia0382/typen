package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.preferences.RecentColorRepository
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 팔레트 최근 사용 색의 종단 결선을 실 [EditorScreenHost] 호스팅으로 봉인한다. 실 Koin
 * `dataModule`(실 DataStore 기반 [RecentColorRepository])을 그대로 싣는
 * [PageNavigationGuardHarness] 위에서, 커스텀 색 편집 팝업 닫힘 기록이 호출한 표면이 아닌
 * 다른 표면의 팝업에도 나타나고(저장은 표면 무관 RGB 목록 하나), 그 기록이 문서 편집 명령을
 * 전혀 타지 않으며, 호스팅 이전에 저장소에 이미 있던 값이 첫 팝업 오픈에 그대로 반영됨
 * (디스크 → 표시)을 검증한다.
 *
 * 비동기 DataStore 쓰기·읽기를 거치는 leg 는 `waitForIdle()` 대신 `waitUntil` 로 기다린다 —
 * `waitForIdle()` 은 Compose 프레임 유휴만 보고 DataStore 의 IO 코루틴 완료를 기다리지 않는다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class RecentColorEndToEndGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /**
     * HOME 에서 "사용자 지정…" → HEX `1A5E9C` 커밋 → 편집 카드 닫기(기록 지점) 뒤, 같은 색이
     * INSERT 선 색 팝업의 최근 행에도 나타난다 — 저장은 표면 무관 RGB 목록 하나이기 때문이다.
     * 닫기 전후 [editorViewModel] 의 `document` 참조가 그대로임도 함께 확인한다 — 최근 사용 색
     * 기록이 문서 편집 명령을 전혀 타지 않는다는 증거다.
     */
    @Test
    fun `편집 팝업 닫힘 기록은 다른 표면에도 나타나고 문서 편집 명령을 타지 않는다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        composeTestRule.onNodeWithTag("paletteTrigger-textColor").performClick()
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건 — 최초 팝업에는 이 색의 최근 사용 색 스와치가 없어야 한다")
            .that(
                composeTestRule.onAllNodesWithTag("recentColor-textColor-FF1A5E9C")
                    .fetchSemanticsNodes()
            ).isEmpty()
        assertWithMessage("사전조건 — 최근 사용 색이 없는 첫 팝업에는 최근 행 라벨도 없어야 한다")
            .that(composeTestRule.onAllNodesWithText("최근 사용 색").fetchSemanticsNodes())
            .isEmpty()

        composeTestRule.onNodeWithTag("palettePicker-custom").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("palettePicker-hex").performTextClearance()
        composeTestRule.onNodeWithTag("palettePicker-hex").performTextInput("1A5E9C")
        composeTestRule.onNodeWithTag("palettePicker-hex").performImeAction()
        composeTestRule.waitForIdle()

        val documentBeforeCollapse = editorViewModel.document.value
        composeTestRule.onNodeWithContentDescription("사용자 지정 색 닫기").performClick()
        composeTestRule.waitForIdle()
        assertWithMessage(
            "최근 사용 색 기록은 문서 편집 명령이 아니다 — 닫기 전후 document 참조가 같아야 한다"
        ).that(editorViewModel.document.value).isSameInstanceAs(documentBeforeCollapse)

        composeTestRule.onNodeWithTag("paletteTrigger-textColor").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodesWithTag("recentColor-textColor-FF1A5E9C")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("recentColor-textColor-FF1A5E9C").assertExists()
        // 카드 밖(scrim) 탭으로 닫아 두고 탭을 전환한다 — 트리거는 닫혀 있을 때만 열리므로
        // 열려 있는 그리드를 트리거 재클릭으로는 닫을 수 없다. HOME 컴포저블이
        // 컴포지션을 떠나며 이 팝업의 임시 UI 상태(paletteMode)도 함께 소멸하므로 닫지
        // 않아도 안전하지만, 다음 단언 대상과 무관한 열린 창을 남기지 않는다.
        composeTestRule.onNodeWithTag("paletteModal-scrim")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription("삽입").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("paletteTrigger-lineColor").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("recentColor-lineColor-FF1A5E9C").assertExists()
    }

    /**
     * 호스팅 이전에 [RecentColorRepository] 에 이미 기록돼 있던 값이 첫 팝업 오픈에 그대로
     * 보인다 — 앱을 재시작해 디스크에서 복원되는 경로를 재현한다.
     */
    @Test
    fun `호스팅 전 저장소 기록이 첫 팝업에 반영된다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val repository = GlobalContext.get().get<RecentColorRepository>()
        runBlocking { repository.record(0x2A9D8F) }

        PageNavigationGuardHarness.hostEditor(composeTestRule)

        composeTestRule.onNodeWithTag("paletteTrigger-textColor").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodesWithTag("recentColor-textColor-FF2A9D8F")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("recentColor-textColor-FF2A9D8F").assertExists()
    }
}
