package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isEditable
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.isMoveCursorCoordinateUnresolvable
import com.starpiece.docunote.presentation.compose.screens.PageThumbnailPanelTestTags
import com.starpiece.docunote.presentation.compose.screens.layers.CursorLayerTestTags
import org.koin.compose.KoinContext
import org.koin.core.context.GlobalContext
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * IME 세션 활성 축(editor Spec §18.8) 진입·페이지 tap·페이지 밖 tap 실호스팅
 * 가드 — `EditorScreenHost` 진입 직후 세션이 **비활성**으로 존재하며, 페이지 안 명시 tap
 * 만이 활성화하고, 페이지 사각형 밖 tap 이 다시 비활성화함(editor Spec §18.8·§24.5)을 실 IME
 * 필드 semantics 로 봉인한다. 페이지 안 여백 띠 tap 은 세션을 활성화하는 인접 안전 대조다.
 *
 * # 오라클
 *
 * 세션 활성/비활성은 `readOnly` 결선(ADR-0105)이 낳는 IME 필드 semantics 두 축으로 관측한다 —
 * `hasSetTextAction()`(foundation 1.7.3 `CoreTextField` 의 `editable = enabled && !readOnly` 게이트,
 * `SetText`/`InsertTextAtCursor`/`IsEditable` 을 함께 게이트) 과 `isEditable()`. caret 은
 * [CursorLayerTestTags.CARET_CANVAS] 존재 여부(caret 세션 게이트)로 함께 확인한다. 소프트 키보드
 * 가시성 자체는 JVM 오라클이 없어 실기기 검증 항목으로 잔존한다.
 *
 * @see PageNavigationGuardHarness
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
class ImeSessionEntryGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /**
     * T1 — `hostEditor` 직후(진입 직후) IME 세션이 비활성이다: IME 필드에
     * `SetText` 액션이 없고 편집 불가이며, caret 노드가 부재하고, focus 소유자는 여전히 정확히
     * 1개(ADR-0105 의 물리 — focus 는 유지되고 세션만 readOnly 로 꺼진다)다.
     */
    @Test
    fun entry_sessionIsInactive() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        PageNavigationGuardHarness.hostEditor(composeTestRule)

        composeTestRule.onAllNodes(isFocused()).assertCountEquals(1)

        val imeFieldNode = composeTestRule.onNode(isFocused())
        imeFieldNode.assert(hasSetTextAction().not())
        imeFieldNode.assert(isEditable().not())

        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertDoesNotExist()
    }

    /**
     * T2 — 페이지 안 실측 앵커 좌표(`contentAnchorRootX + 200`, `contentAnchorRootY + 100`)
     * 실 tap 이 세션을 활성화한다: IME 필드가 `SetText` 액션·편집 가능을 얻고, caret 이 표시되며,
     * 커서가 실제로 이동한다. 이 leg 는 세션 축 도입 전후 모두 GREEN 이어야
     * 하는 인접 안전 대조다 — `readOnly = true` 로 하드코딩해 오라클을 우회하면 이 leg 가 RED 로
     * 그 우회를 잡아낸다.
     */
    @Test
    fun pageTap_activatesSession() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val cursorBeforeTap = editorViewModel.cursor.value

        val touchX = PageNavigationGuardHarness.contentAnchorRootX(composeTestRule) + 200f
        val touchY = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule) + 100f
        composeTestRule.onRoot().performTouchInput { click(Offset(touchX, touchY)) }
        composeTestRule.waitForIdle()

        val imeFieldNode = composeTestRule.onNode(isFocused() and hasSetTextAction())
        imeFieldNode.assert(isEditable())
        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertExists()
        assertWithMessage("페이지 안 tap 이 커서를 이동시키지 못했다(활성화 실패 의심)")
            .that(editorViewModel.cursor.value).isNotEqualTo(cursorBeforeTap)
    }

    /**
     * T3 — T2 로 세션을 활성화한 뒤, 페이지 사각형 밖 tap(①′ 좌·우 회색 · ① 위/아래 띠)
     * 이 세션을 다시 비활성화한다: `SetText` 부재·caret 부재·selection collapsed·커서 불변(직전
     * 활성화 직후 값과 동일 — 페이지 밖 tap 은 커서를 옮기지 않는다).
     */
    @Test
    fun tapOutsidePage_deactivates() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        val pageLeftX = PageNavigationGuardHarness.contentAnchorRootX(composeTestRule)
        val pageTopY = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule)

        // ①′ 갈래 — 좌 회색(페이지 사각형 좌변 밖).
        run {
            PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
            val cursorAfterTap = editorViewModel.cursor.value

            val touchX = pageLeftX - 30f
            val touchY = pageTopY + 100f
            composeTestRule.onRoot().performTouchInput { click(Offset(touchX, touchY)) }
            composeTestRule.waitForIdle()

            assertSessionInactiveAfterTapOutside(editorViewModel, cursorAfterTap, "좌 회색")
        }

        // ①′ 갈래 — 우 회색(페이지 사각형 우변 밖).
        run {
            PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
            val cursorAfterTap = editorViewModel.cursor.value

            val touchX = pageLeftX + PageNavigationGuardHarness.PAGE_WIDTH_PX + 30f
            val touchY = pageTopY + 100f
            composeTestRule.onRoot().performTouchInput { click(Offset(touchX, touchY)) }
            composeTestRule.waitForIdle()

            assertSessionInactiveAfterTapOutside(editorViewModel, cursorAfterTap, "우 회색")
        }

        // ① 갈래 — 위 띠(세로 extent 밖, hit==null).
        run {
            PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
            val cursorAfterTap = editorViewModel.cursor.value

            val touchX = pageLeftX + PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f
            val touchY = pageTopY - 30f
            composeTestRule.onRoot().performTouchInput { click(Offset(touchX, touchY)) }
            composeTestRule.waitForIdle()

            assertSessionInactiveAfterTapOutside(editorViewModel, cursorAfterTap, "위 띠")
        }

        // ① 갈래 — 아래 띠(세로 extent 밖, hit==null. 1 페이지 900px < 뷰포트 1280px 라 띠 존재).
        run {
            PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
            val cursorAfterTap = editorViewModel.cursor.value

            val touchX = pageLeftX + PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f
            val touchY = pageTopY + PageNavigationGuardHarness.PAGE_HEIGHT_PX + 30f
            composeTestRule.onRoot().performTouchInput { click(Offset(touchX, touchY)) }
            composeTestRule.waitForIdle()

            assertSessionInactiveAfterTapOutside(editorViewModel, cursorAfterTap, "아래 띠")
        }
    }

    /**
     * T3 인접 안전 대조 — 페이지 **안** 하단 여백 띠 tap 은 페이지 밖 tap 이 아니라 텍스트 tap 이다
     * (editor Spec §24.5 ②): `MoveCursor(Coordinate)` 가 미해상 NoOp 으로 떨어지더라도 tap 경로가
     * 완주해 세션을 활성화한다. 비활성에서 시작하면 활성으로 전이하고(첫 leg), 이미 활성이면
     * 활성을 유지한다(둘째 leg — 여백 띠를 페이지 밖으로 오판해 세션을 종료하는 회귀를 잡는다).
     * fixture 는 하단 여백 100px 1 페이지, tap 은 페이지 원점 아래 `900 − 50` px(여백 띠 안,
     * [PageMarginBandTapCollapseGuardTest] 와 동일 좌표).
     */
    @Test
    fun tapOnInsidePageMarginBand_activatesAndKeepsSession() {
        val document = PageNavigationGuardHarness.buildStaticDocumentWithBottomMargin(pageCount = 1, bottomMarginPx = 100f)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        composeTestRule.onNode(isFocused()).assert(hasSetTextAction().not())

        val tapX = PageNavigationGuardHarness.contentAnchorRootX(composeTestRule) +
            PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f
        val tapY = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule) +
            PageNavigationGuardHarness.PAGE_HEIGHT_PX - 50f

        // 첫 leg — 비활성에서 여백 띠 tap → 활성.
        composeTestRule.onRoot().performTouchInput { click(Offset(tapX, tapY)) }
        composeTestRule.waitForIdle()

        val outcomeAfterFirstTap = editorViewModel.lastOutcome.value
        assertWithMessage("전제 — 여백 띠 tap 이 MoveCursor(Coordinate) 미해상 NoOp 을 내지 못했다(outcome=$outcomeAfterFirstTap)")
            .that(outcomeAfterFirstTap.isMoveCursorCoordinateUnresolvable()).isTrue()
        composeTestRule.onAllNodes(isFocused()).assertCountEquals(1)
        composeTestRule.onNode(isFocused())
            .assert(hasSetTextAction())
            .assert(isEditable())

        // 둘째 leg — 활성 상태에서 같은 여백 띠 tap → 활성 유지(페이지 밖 오판 회귀 대조).
        composeTestRule.onRoot().performTouchInput { click(Offset(tapX, tapY)) }
        composeTestRule.waitForIdle()

        composeTestRule.onAllNodes(isFocused()).assertCountEquals(1)
        composeTestRule.onNode(isFocused())
            .assert(hasSetTextAction())
            .assert(isEditable())
    }

    private fun assertSessionInactiveAfterTapOutside(
        editorViewModel: EditorViewModel,
        cursorAfterActivation: Cursor,
        legLabel: String,
    ) {
        composeTestRule.onAllNodes(isFocused()).assertCountEquals(1)
        composeTestRule.onNode(isFocused())
            .assert(hasSetTextAction().not())
            .assert(isEditable().not())
        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertDoesNotExist()
        assertWithMessage("$legLabel tap 뒤 selection 이 collapsed 가 아니다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
        assertWithMessage("$legLabel tap 이 커서를 이동시켰다(페이지 밖 tap 은 커서 불변이어야 한다)")
            .that(editorViewModel.cursor.value).isEqualTo(cursorAfterActivation)
    }

    /**
     * T22(조건부) — `StateRestorationTester` 로 재생성을 에뮬레이트하면 세션이 비활성으로
     * 리셋된다(`rememberSaveable` 비대상 — plain `remember`). [hostEditor] 는 자신의
     * `composeTestRule.setContent` 를 소유해 `StateRestorationTester.setContent` 로 대체할 수
     * 없으므로, 같은 조립 경계([hostEditor] KDoc "조립 경계")를 그대로 손으로 재현한다.
     */
    @Test
    fun recreation_resetsSession() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)

        val store = ViewModelStore()
        val owner = object : ViewModelStoreOwner {
            override val viewModelStore: ViewModelStore = store
        }
        val koin = GlobalContext.get()
        val restorationTester = StateRestorationTester(composeTestRule)
        restorationTester.setContent {
            KoinContext(context = koin) {
                CompositionLocalProvider(
                    LocalViewModelStoreOwner provides owner,
                    LocalTextClipboardHost provides FailingTextClipboardHost,
                    LocalElementClipMarker provides InertElementClipMarker,
                ) {
                    EditorScreenHost(itemId = PageNavigationGuardHarness.ITEM_ID, onNavigateUp = {})
                }
            }
        }
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodesWithTag(PageThumbnailPanelTestTags.PANEL)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.waitForIdle()

        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        assertWithMessage("전제 — 프렐류드 tap 뒤 세션이 활성 상태여야 한다")
            .that(composeTestRule.onAllNodes(isFocused() and hasSetTextAction()).fetchSemanticsNodes())
            .isNotEmpty()

        restorationTester.emulateSavedInstanceStateRestore()
        // 재생성된 호스트는 로드 중 상태부터 다시 시작해 문서를 IO 에서 다시 읽는다. waitForIdle 은 IO 작업을
        //   기다리지 않으므로, 첫 진입과 같이 편집 화면 진입(PANEL 노드)을 기다린 뒤 단언한다 — 기다리지 않으면
        //   로드가 늦을 때 로딩 화면에서 포커스 노드 0개를 본다.
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodesWithTag(PageThumbnailPanelTestTags.PANEL)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.waitForIdle()

        composeTestRule.onAllNodes(isFocused()).assertCountEquals(1)
        composeTestRule.onNode(isFocused())
            .assert(hasSetTextAction().not())
            .assert(isEditable().not())
        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertDoesNotExist()
    }
}
