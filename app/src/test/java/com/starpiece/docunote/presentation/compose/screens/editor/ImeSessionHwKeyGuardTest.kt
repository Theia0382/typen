package com.starpiece.docunote.presentation.compose.screens.editor

import android.view.KeyEvent as NativeKeyEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.plainText
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.presentation.compose.editor.InactiveSessionKeyDisposition
import com.starpiece.docunote.presentation.compose.editor.handleEditorPreviewKey
import com.starpiece.docunote.presentation.compose.editor.resolveBareKeyRoute
import com.starpiece.docunote.presentation.compose.editor.resolveInactiveSessionKeyDisposition
import com.starpiece.docunote.presentation.compose.screens.EditorCanvasTestTags
import com.starpiece.docunote.presentation.compose.screens.layers.CursorLayerTestTags
import com.starpiece.docunote.testing.compose.keyDown
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * IME 세션 비활성 상태의 하드웨어 키 물리(editor Spec §18.8 "비활성 키 처분") 실호스팅
 * 가드 — 세션 비활성 중 문자 키(K8)·Tab(K9) 이 `readOnly` 물리로 폐기됨을(T11·T12),
 * 커서 의존 키가 비활성 키 처분 순수 함수로 삼켜지고 커서 비의존 5종은 위임됨을(T10),
 * Back·VolumeUp 등 무관 키가 회귀 없음을(T13) 확인한다. 이 클래스는 [PageNavigationGuardHarness]
 * 가 hostEditor 직후 IME 필드가 곧 focus 소유자라는 전제(ADR-0105 — focus 는 상시 유지) 위에서 그
 * 필드에 직접 키를 주입한다.
 *
 * T11·T12 의 비활성 leg 는 readOnly 물리만의 것이지 비활성 키 처분 순수 함수(resolveInactiveSessionKeyDisposition)의
 * 것이 아니다 — 조상 Box `onPreviewKeyEvent` 는 문자 키·Tab 을 오늘도 `PassThrough` 로 그대로
 * 흘려보내고, `readOnly` 가 그 아래 BasicTextField 안에서 foundation `TextFieldKeyInput.process`
 * 의 `editable` 게이트(K8)·`KeyCommand.TAB editsText` 조건(K9)으로 폐기한다. T10 은 그 앞
 * 단계(조상 Box)에서 커서 의존 키가 아예 소비(consume=true)되어 BasicTextField 에 도달조차
 * 하지 않음을 재는 별개 축이다.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class ImeSessionHwKeyGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun firstParagraphPlainText(
        editorViewModel: com.starpiece.docunote.application.viewmodel.EditorViewModel,
    ): String = (editorViewModel.document.value.pages.first() as PermanentPage)
        .flow.paragraphs.first().plainText()

    private fun paragraphCount(
        editorViewModel: com.starpiece.docunote.application.viewmodel.EditorViewModel,
    ): Int = (editorViewModel.document.value.pages.first() as PermanentPage).flow.paragraphs.size

    /**
     * T11(K8) — 비활성 상태에서 KEYCODE_A 를 IME 필드에 주입해도 첫 문단 텍스트가 불변이다
     * (문자 키는 앱이 판정하지 않고 readOnly BasicTextField 가 그대로 폐기한다).
     *
     * 양성 대조 — Active 프렐류드 뒤 같은 키는 실제로 문자를 삽입한다. 이 대조가 JVM 에서
     * 성립하지 않으면(Robolectric `ShadowKeyCharacterMap` 이 KEYCODE_A → 'a' 매핑을 지원하지
     * 않으면) 비활성 leg 자체가 무엇을 재는지 증명할 길이 없으므로(vacuous), 이 가드는 그
     * 사실을 표면화하고 실기기 검증 항목으로 강등한다.
     */
    @Test
    fun inactiveSession_characterKeyIsDiscarded() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val textBefore = firstParagraphPlainText(editorViewModel)

        val imeFieldNode = composeTestRule.onNode(isFocused())
        imeFieldNode.performKeyPress(keyDown(NativeKeyEvent.KEYCODE_A))
        composeTestRule.waitForIdle()

        assertWithMessage(
            "비활성 상태에서 KEYCODE_A 가 첫 문단 텍스트를 바꿨다(readOnly 물리 미작동, K8). " +
                "전=$textBefore, 후=${firstParagraphPlainText(editorViewModel)}"
        ).that(firstParagraphPlainText(editorViewModel)).isEqualTo(textBefore)
    }

    /** T11 양성 대조 — Active 프렐류드 뒤 KEYCODE_A 는 실제로 문자를 삽입한다. */
    @Test
    fun activeSession_characterKeyIsInserted_positiveControl() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        val textBefore = firstParagraphPlainText(editorViewModel)

        val imeFieldNode = composeTestRule.onNode(isFocused() and hasSetTextAction())
        imeFieldNode.performKeyPress(keyDown(NativeKeyEvent.KEYCODE_A))
        composeTestRule.waitForIdle()

        // 활성화 tap 지점(페이지 중앙 X · 원점 아래 100px)은 한 줄짜리 첫 문단 텍스트의 오른쪽·아래라
        // MoveCursor(Coordinate) 가 caret 을 문단 끝에 놓는다 — 삽입 결과는 `textBefore + "a"` 로 고정된다.
        assertWithMessage(
            "양성 대조 실패 — Active 상태에서 KEYCODE_A 가 문단 끝에 문자를 삽입하지 못했다(JVM " +
                "ShadowKeyCharacterMap 미지원 의심 — 성립하지 않으면 비활성 leg 는 실기기 검증 항목으로 " +
                "강등해야 한다). 전=$textBefore, 후=${firstParagraphPlainText(editorViewModel)}"
        ).that(firstParagraphPlainText(editorViewModel)).isEqualTo(textBefore + "a")
    }

    /**
     * T12(K9) — 비활성 상태에서 Tab 을 주입해도 첫 문단 텍스트에 `\t` 가 삽입되지 않는다
     * (readOnly 필드에서는 foundation `KeyCommand.TAB` 의 `editsText` 분기가 성립하지 않는다).
     */
    @Test
    fun inactiveSession_tabKeyDoesNotInsertTab() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        val imeFieldNode = composeTestRule.onNode(isFocused())
        imeFieldNode.performKeyPress(keyDown(NativeKeyEvent.KEYCODE_TAB))
        composeTestRule.waitForIdle()

        assertWithMessage("비활성 상태에서 Tab 이 첫 문단 텍스트에 '\\t' 를 삽입했다(K9 미작동)")
            .that(firstParagraphPlainText(editorViewModel)).doesNotContain("\t")
        composeTestRule.onAllNodes(isFocused()).assertCountEquals(1)
        composeTestRule.onNode(isFocused()).assert(hasSetTextAction().not())
    }

    /** T12 양성 대조 — Active 상태의 Tab 은 실제로 '\t' 를 삽입한다. */
    @Test
    fun activeSession_tabKeyInsertsTab_positiveControl() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)

        val imeFieldNode = composeTestRule.onNode(isFocused() and hasSetTextAction())
        imeFieldNode.performKeyPress(keyDown(NativeKeyEvent.KEYCODE_TAB))
        composeTestRule.waitForIdle()

        assertWithMessage(
            "양성 대조 실패 — Active 상태에서 Tab 이 '\\t' 를 삽입하지 못했다. 실제 텍스트=" +
                firstParagraphPlainText(editorViewModel)
        ).that(firstParagraphPlainText(editorViewModel)).contains("\t")
    }

    // ================================================================================
    // T10(비활성 키 처분 종단) — 비활성 세션에서 커서 의존 키는 삼켜지고(Swallow), 커서 비의존 5종은
    // 위임된다(Delegate). T11/T12 와 달리 조상 Box 의 처분 선행 블록이 소비해 BasicTextField 에
    // 도달조차 하지 않는지를 잰다.
    // ================================================================================

    /** T10 — 비활성 상태에서 DPAD_LEFT(커서 의존, bare Handle)는 삼켜져 커서가 움직이지 않는다. */
    @Test
    fun inactiveSession_dpadLeftIsSwallowed_cursorOffsetUnchanged() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        val moveRight = EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character))
        repeat(3) { editorViewModel.dispatch(moveRight) }
        composeTestRule.waitForIdle()
        assertWithMessage("전제 — 사전조건 커서 offset 이 3 이 아니다")
            .that(editorViewModel.cursor.value.charOffset).isEqualTo(3)

        val imeFieldNode = composeTestRule.onNode(isFocused())
        imeFieldNode.performKeyPress(keyDown(NativeKeyEvent.KEYCODE_DPAD_LEFT))
        composeTestRule.waitForIdle()

        assertWithMessage(
            "비활성 상태에서 DPAD_LEFT 가 커서를 이동시켰다(삼킴 미작동, T10) — offset=" +
                "${editorViewModel.cursor.value.charOffset}"
        ).that(editorViewModel.cursor.value.charOffset).isEqualTo(3)
    }

    /**
     * T10 — 비활성 상태에서 Backspace(커서 의존, bare Handle)는 삼켜져 문서가 바뀌지 않는다.
     * 커서를 문단 시작(offset 0)에 그대로 두면 `BackspaceImpact.NoOp`(PermanentPage 첫 char)로
     * 삼킴 여부와 무관하게 항상 무변화라 오라클이 공허해진다 — 사전에 offset 2 로 옮겨 두어
     * 삼킴이 풀리면 실제로 삭제가 일어나는 위치에서 잰다.
     */
    @Test
    fun inactiveSession_backspaceIsSwallowed_plainTextUnchanged() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        val moveRight = EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character))
        repeat(2) { editorViewModel.dispatch(moveRight) }
        composeTestRule.waitForIdle()
        assertWithMessage("전제 — 사전조건 커서 offset 이 2 가 아니다")
            .that(editorViewModel.cursor.value.charOffset).isEqualTo(2)
        val textBefore = firstParagraphPlainText(editorViewModel)

        val imeFieldNode = composeTestRule.onNode(isFocused())
        imeFieldNode.performKeyPress(keyDown(NativeKeyEvent.KEYCODE_DEL))
        composeTestRule.waitForIdle()

        assertWithMessage(
            "비활성 상태에서 Backspace 가 첫 문단 텍스트를 바꿨다(삼킴 미작동, T10). 전=$textBefore, " +
                "후=${firstParagraphPlainText(editorViewModel)}"
        ).that(firstParagraphPlainText(editorViewModel)).isEqualTo(textBefore)
    }

    /** T10 — 비활성 상태에서 Ctrl+A(커서 의존, SelectAll)는 삼켜져 selection 이 collapsed 를 유지한다. */
    @Test
    fun inactiveSession_ctrlAIsSwallowed_selectionStaysCollapsed() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        assertWithMessage("전제 — 초기 selection 이 collapsed 가 아니다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()

        val imeFieldNode = composeTestRule.onNode(isFocused())
        imeFieldNode.performKeyPress(keyDown(NativeKeyEvent.KEYCODE_A, metaState = NativeKeyEvent.META_CTRL_ON))
        composeTestRule.waitForIdle()

        assertWithMessage("비활성 상태에서 Ctrl+A 가 selection 을 확장했다(삼킴 미작동, T10)")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
    }

    /** T10 — 비활성 상태에서 Enter(커서 의존, bare Handle)는 삼켜져 문단 수가 바뀌지 않는다. */
    @Test
    fun inactiveSession_enterIsSwallowed_paragraphCountUnchanged() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val countBefore = paragraphCount(editorViewModel)

        val imeFieldNode = composeTestRule.onNode(isFocused())
        imeFieldNode.performKeyPress(keyDown(NativeKeyEvent.KEYCODE_ENTER))
        composeTestRule.waitForIdle()

        assertWithMessage(
            "비활성 상태에서 Enter 가 문단 수를 바꿨다(삼킴 미작동, T10). 전=$countBefore, " +
                "후=${paragraphCount(editorViewModel)}"
        ).that(paragraphCount(editorViewModel)).isEqualTo(countBefore)
    }

    /**
     * T10 — 비활성 상태에서 Ctrl+Z(커서 비의존, Undo)는 위임(Delegate)되어 실제로 undo 를
     * 실행하되, 세션은 여전히 비활성이므로 caret 은 뜨지 않는다(caret 세션 게이트) — Undo 로 이동한
     * cursor 는 커서 추종 규칙(renderer Spec §20.1)이 발화해도 caret 자체가 미마운트다.
     */
    @Test
    fun inactiveSession_ctrlZDelegatesUndo_plainTextRevertsAndCaretStaysAbsent() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val textBefore = firstParagraphPlainText(editorViewModel)

        editorViewModel.dispatch(EditorCommand.InsertText("x"))
        composeTestRule.waitForIdle()
        assertWithMessage("전제 — InsertText(\"x\") 가 첫 문단 텍스트를 바꾸지 않았다")
            .that(firstParagraphPlainText(editorViewModel)).isNotEqualTo(textBefore)

        val imeFieldNode = composeTestRule.onNode(isFocused())
        imeFieldNode.performKeyPress(keyDown(NativeKeyEvent.KEYCODE_Z, metaState = NativeKeyEvent.META_CTRL_ON))
        composeTestRule.waitForIdle()

        assertWithMessage(
            "비활성 상태에서 Ctrl+Z 가 위임되지 못했다(undo 미실행, T10). 기대=$textBefore, " +
                "실제=${firstParagraphPlainText(editorViewModel)}"
        ).that(firstParagraphPlainText(editorViewModel)).isEqualTo(textBefore)
        assertWithMessage("Ctrl+Z 위임 뒤에도 세션이 비활성인데 caret 이 나타났다(caret 세션 게이트 위반)")
            .that(composeTestRule.onAllNodesWithTag(CursorLayerTestTags.CARET_CANVAS).fetchSemanticsNodes())
            .isEmpty()
        assertWithMessage("Ctrl+Z 뒤 selection 이 collapsed 가 아니다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
    }

    /**
     * T10 — 비활성 상태에서 PageDown(커서 비의존, PageNavigate)은 위임(Delegate)되어 오늘과
     * 동일하게 뷰포트를 다음 페이지로 이동시킨다. 오라클 리터럴은
     * [KeyboardPageNavigationGuardTest.kt:74-79] 와 동일 산식(수기 독립).
     */
    @Test
    fun inactiveSession_pageDownDelegatesNavigation() {
        val document = PageNavigationGuardHarness.buildStaticDocument(pageCount = 3)
        PageNavigationGuardHarness.startTestKoin(document)
        PageNavigationGuardHarness.hostEditor(composeTestRule)

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        val pageTopOfPage2 = PageNavigationGuardHarness.PAGE_HEIGHT_PX
        val jumpRawOffsetY = pageTopOfPage2 +
            (PageNavigationGuardHarness.PAGE_HEIGHT_PX - viewportRect.height) / 2f
        val expectedRootYAfterJump = viewportRect.top - jumpRawOffsetY

        composeTestRule.onRoot().performKeyInput { pressKey(Key.PageDown) }
        composeTestRule.waitForIdle()

        val anchor = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode().layoutInfo.coordinates.localToRoot(Offset.Zero)
        assertWithMessage(
            "비활성 상태에서 bare PageDown 이 page2(중간) 로 점프하지 못했다(위임 미작동, T10). " +
                "실측 root Y=${anchor.y}, 기대 root Y=$expectedRootYAfterJump"
        ).that(anchor.y.toDouble()).isWithin(1.0).of(expectedRootYAfterJump.toDouble())
    }

    /**
     * 비활성 상태에서 Ctrl+Home(커서 비의존, JumpFirstPage)은 위임(Delegate)되어 page1
     * 로 직접 점프해 그 page 를 세로 중앙에 둔다(먼저 PageDown 으로 page2 로 옮겨 실제 이동이
     * 일어나는 위치에서 잰다 — page2 에 머물면 root Y 가 PAGE_HEIGHT_PX 만큼 다르다). 오라클
     * 리터럴은 [KeyboardPageNavigationGuardTest] 의 Ctrl+Home 산식과 동형(수기 독립) —
     * `offsetY = (PAGE_HEIGHT_PX − viewportHeight)/2`(주축 clamp 밴드 `[−viewportHeight/2, …]`
     * 안이라 clamp 비접촉), 기대 root Y = `viewportRect.top − offsetY`. 비활성 상태이므로 caret 은
     * 뜨지 않는다(caret 세션 게이트).
     */
    @Test
    fun inactiveSession_ctrlHomeDelegatesJumpFirstPage() {
        val document = PageNavigationGuardHarness.buildStaticDocument(pageCount = 3)
        PageNavigationGuardHarness.startTestKoin(document)
        PageNavigationGuardHarness.hostEditor(composeTestRule)

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        composeTestRule.onRoot().performKeyInput { pressKey(Key.PageDown) }
        composeTestRule.waitForIdle()

        composeTestRule.onRoot().performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.MoveHome) } }
        composeTestRule.waitForIdle()

        val firstPageJumpOffsetY = (PageNavigationGuardHarness.PAGE_HEIGHT_PX - viewportRect.height) / 2f
        val expectedRootYAtFirst = viewportRect.top - firstPageJumpOffsetY
        val anchor = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode().layoutInfo.coordinates.localToRoot(Offset.Zero)
        assertWithMessage(
            "비활성 상태에서 Ctrl+Home 이 page1(세로 중앙) 로 점프하지 못했다(위임 미작동). " +
                "실측 root Y=${anchor.y}, 기대 root Y=$expectedRootYAtFirst"
        ).that(anchor.y.toDouble()).isWithin(1.0).of(expectedRootYAtFirst.toDouble())
        assertWithMessage("Ctrl+Home 위임 뒤에도 세션이 비활성인데 caret 이 나타났다(caret 세션 게이트 위반)")
            .that(composeTestRule.onAllNodesWithTag(CursorLayerTestTags.CARET_CANVAS).fetchSemanticsNodes())
            .isEmpty()
    }

    /**
     * T10 — 비활성 상태에서 Shift+DPAD_RIGHT(커서 의존, ExtendSelection)는 삼켜져(Swallow)
     * selection 이 collapsed 를 유지하고 커서도 이동하지 않는다.
     */
    @Test
    fun inactiveSession_shiftRightIsSwallowed_selectionStaysCollapsed() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val cursorBefore = editorViewModel.cursor.value
        assertWithMessage("전제 — 초기 selection 이 collapsed 가 아니다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()

        val imeFieldNode = composeTestRule.onNode(isFocused())
        imeFieldNode.performKeyPress(
            keyDown(NativeKeyEvent.KEYCODE_DPAD_RIGHT, metaState = NativeKeyEvent.META_SHIFT_ON)
        )
        composeTestRule.waitForIdle()

        assertWithMessage("비활성 상태에서 Shift+DPAD_RIGHT 가 selection 을 확장했다(삼킴 미작동, T10)")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
        assertWithMessage("비활성 상태에서 Shift+DPAD_RIGHT 가 커서를 이동시켰다(삼킴 미작동, T10)")
            .that(editorViewModel.cursor.value).isEqualTo(cursorBefore)
    }

    /**
     * T10 — 비활성 상태에서 Ctrl+Y(커서 비의존, Redo)는 위임(Delegate)되어 직전 Ctrl+Z 로 되돌린
     * 편집을 다시 적용한다. 사전조건으로 InsertText → Ctrl+Z(위임 undo, 위 leg 가 봉인) 를 거쳐
     * redo 가 실제로 일어나는 위치에서 잰다. 세션은 여전히 비활성이라 caret 은 뜨지 않는다.
     */
    @Test
    fun inactiveSession_ctrlYDelegatesRedo_plainTextReappliesAndCaretStaysAbsent() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val textBefore = firstParagraphPlainText(editorViewModel)

        editorViewModel.dispatch(EditorCommand.InsertText("x"))
        composeTestRule.waitForIdle()
        val textAfterInsert = firstParagraphPlainText(editorViewModel)
        assertWithMessage("전제 — InsertText(\"x\") 가 첫 문단 텍스트를 바꾸지 않았다")
            .that(textAfterInsert).isNotEqualTo(textBefore)

        val imeFieldNode = composeTestRule.onNode(isFocused())
        imeFieldNode.performKeyPress(keyDown(NativeKeyEvent.KEYCODE_Z, metaState = NativeKeyEvent.META_CTRL_ON))
        composeTestRule.waitForIdle()
        assertWithMessage("전제 — Ctrl+Z 위임 undo 가 텍스트를 되돌리지 못했다")
            .that(firstParagraphPlainText(editorViewModel)).isEqualTo(textBefore)

        imeFieldNode.performKeyPress(keyDown(NativeKeyEvent.KEYCODE_Y, metaState = NativeKeyEvent.META_CTRL_ON))
        composeTestRule.waitForIdle()

        assertWithMessage(
            "비활성 상태에서 Ctrl+Y 가 위임되지 못했다(redo 미실행, T10). 기대=$textAfterInsert, " +
                "실제=${firstParagraphPlainText(editorViewModel)}"
        ).that(firstParagraphPlainText(editorViewModel)).isEqualTo(textAfterInsert)
        assertWithMessage("Ctrl+Y 위임 뒤에도 세션이 비활성인데 caret 이 나타났다(caret 세션 게이트 위반)")
            .that(composeTestRule.onAllNodesWithTag(CursorLayerTestTags.CARET_CANVAS).fetchSemanticsNodes())
            .isEmpty()
        composeTestRule.onAllNodes(isFocused()).assertCountEquals(1)
        composeTestRule.onNode(isFocused()).assert(hasSetTextAction().not())
    }

    /**
     * 비활성 상태에서 Ctrl+End(커서 비의존, JumpLastPage)는 위임(Delegate)되어 마지막 페이지
     * (page3)로 직접 점프해 그 page 를 세로 중앙에 둔다. 오라클 리터럴은
     * [KeyboardPageNavigationGuardTest] 의 Ctrl+End 산식과 동형(수기 독립) —
     * `offsetY = 2×PAGE_HEIGHT_PX + (PAGE_HEIGHT_PX − viewportHeight)/2`(주축 clamp 상한
     * `3×PAGE_HEIGHT_PX − viewportHeight/2` 아래라 clamp 비접촉), 기대 root Y = `viewportRect.top − offsetY`.
     * 비활성 상태이므로 caret 은 뜨지 않는다.
     */
    @Test
    fun inactiveSession_ctrlEndDelegatesJumpLastPage() {
        val document = PageNavigationGuardHarness.buildStaticDocument(pageCount = 3)
        PageNavigationGuardHarness.startTestKoin(document)
        PageNavigationGuardHarness.hostEditor(composeTestRule)

        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        val lastPageJumpOffsetY = 2 * PageNavigationGuardHarness.PAGE_HEIGHT_PX +
            (PageNavigationGuardHarness.PAGE_HEIGHT_PX - viewportRect.height) / 2f
        val expectedRootYAtLast = viewportRect.top - lastPageJumpOffsetY

        composeTestRule.onRoot().performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.MoveEnd) } }
        composeTestRule.waitForIdle()

        val anchor = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode().layoutInfo.coordinates.localToRoot(Offset.Zero)
        assertWithMessage(
            "비활성 상태에서 Ctrl+End 가 page3(세로 중앙) 로 점프하지 못했다(위임 미작동). " +
                "실측 root Y=${anchor.y}, 기대 root Y=$expectedRootYAtLast"
        ).that(anchor.y.toDouble()).isWithin(1.0).of(expectedRootYAtLast.toDouble())
        assertWithMessage("Ctrl+End 위임 뒤에도 세션이 비활성인데 caret 이 나타났다(caret 세션 게이트 위반)")
            .that(composeTestRule.onAllNodesWithTag(CursorLayerTestTags.CARET_CANVAS).fetchSemanticsNodes())
            .isEmpty()
    }

    /**
     * T10 — 비활성 상태에서 Ctrl+X/C/V(커서 의존, Clipboard)는 삼켜져(Swallow) host 클립보드 액션이
     * 한 번도 호출되지 않고 문서도 불변이다. [RecordingTextClipboardHost] 로 호출 계수를 직접
     * 관측한다 — `EditorScreenHost` 는 `onCopyAction` 등을 selection 상태와 무관하게 host 로
     * 직결하므로, 삼킴이 풀리면 collapsed selection 에서도 계수가 오른다(오라클 비공허).
     */
    @Test
    fun inactiveSession_ctrlXCVAreSwallowed_hostClipboardNeverCalled() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val host = RecordingTextClipboardHost()
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val textBefore = firstParagraphPlainText(editorViewModel)

        val imeFieldNode = composeTestRule.onNode(isFocused())
        for (keyCode in listOf(NativeKeyEvent.KEYCODE_X, NativeKeyEvent.KEYCODE_C, NativeKeyEvent.KEYCODE_V)) {
            imeFieldNode.performKeyPress(keyDown(keyCode, metaState = NativeKeyEvent.META_CTRL_ON))
            composeTestRule.waitForIdle()
        }

        assertWithMessage("비활성 상태에서 Ctrl+X 가 host.cut() 을 호출했다(삼킴 미작동, T10)")
            .that(host.cutCalls).isEqualTo(0)
        assertWithMessage("비활성 상태에서 Ctrl+C 가 host.copy() 를 호출했다(삼킴 미작동, T10)")
            .that(host.copyCalls).isEqualTo(0)
        assertWithMessage("비활성 상태에서 Ctrl+V 가 host.paste() 를 호출했다(삼킴 미작동, T10)")
            .that(host.pasteCalls).isEqualTo(0)
        assertWithMessage("비활성 상태에서 Ctrl+X/C/V 뒤 첫 문단 텍스트가 바뀌었다. 전=$textBefore")
            .that(firstParagraphPlainText(editorViewModel)).isEqualTo(textBefore)
        composeTestRule.onAllNodes(isFocused()).assertCountEquals(1)
        composeTestRule.onNode(isFocused()).assert(hasSetTextAction().not())
    }

    /** Ctrl+X/C/V 삼킴 leg 의 양성 대조 — Active 프렐류드 뒤 같은 Ctrl+C 는 host.copy() 를 정확히 1회 호출한다. */
    @Test
    fun activeSession_ctrlCReachesHost_positiveControl() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val host = RecordingTextClipboardHost()
        PageNavigationGuardHarness.hostEditor(composeTestRule, host)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)

        val imeFieldNode = composeTestRule.onNode(isFocused() and hasSetTextAction())
        imeFieldNode.performKeyPress(keyDown(NativeKeyEvent.KEYCODE_C, metaState = NativeKeyEvent.META_CTRL_ON))
        composeTestRule.waitForIdle()

        assertWithMessage("양성 대조 실패 — Active 상태에서 Ctrl+C 가 host.copy() 에 도달하지 못했다")
            .that(host.copyCalls).isEqualTo(1)
    }

    // ================================================================================
    // T13 — 회귀 대조군(RED 아님 — 선재 가드 봉인). Back·VolumeUp 처럼 처분 판정 밖의 키가
    // 이번 변경으로 흔들리지 않는지 확인한다.
    // ================================================================================

    /**
     * T13(a) — 순수 함수: Back 은 bare 라우팅에서 [com.starpiece.docunote.presentation.compose.editor.BareKeyRoute.PassThrough]
     * 다(어느 분기에도 걸리지 않음) → [resolveInactiveSessionKeyDisposition] 은
     * [InactiveSessionKeyDisposition.Untouched]. [handleEditorPreviewKey] 에 직접 Back
     * KeyDown 을 넘기면 미소비(false)를 반환한다(`HandleEditorPreviewKeyTest` C-6d 와 동형 —
     * 선재 가드의 회귀 봉인이지 이 Stage 의 신규 동작이 아니다).
     */
    @Test
    fun t13a_backKey_isUntouchedAndUnconsumed() {
        val bareRoute = resolveBareKeyRoute(
            key = Key.Back, utf16CodePoint = 0, editableFieldFocused = false, shiftPressed = false,
        )
        assertThat(resolveInactiveSessionKeyDisposition(null, bareRoute))
            .isEqualTo(InactiveSessionKeyDisposition.Untouched)

        val consumed = handleEditorPreviewKey(
            keyEvent = keyDown(NativeKeyEvent.KEYCODE_BACK),
            editableFieldFocused = false,
            transformActive = false,
            onCommand = {},
            onFinalizeComposing = {},
            onResetBuffer = {},
            onPageNavigate = {},
            onClipboardAction = {},
        )
        assertThat(consumed).isFalse()
    }

    /**
     * T13(b) — 실호스팅: VolumeUp(라우팅표 밖 키)만 주입해도 IME 필드의 `SetText` 액션 유무·
     * 문서·cursor·selection 이 전부 무변화다. Back 은 `BackHandler` 가 비활성(`EditorScreen.kt:991`)
     * 이라 Activity 기본 `onBackPressed` 로 흘러 finish 될 수 있어 "무변화" 가 finish 동결과
     * 구분되지 않으므로 실호스팅에 넣지 않는다.
     */
    @Test
    fun t13b_volumeUpKey_hostedNoChange() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val textBefore = firstParagraphPlainText(editorViewModel)
        val cursorBefore = editorViewModel.cursor.value
        val selectionBefore = editorViewModel.selection.value

        val imeFieldNode = composeTestRule.onNode(isFocused())
        imeFieldNode.performKeyPress(keyDown(NativeKeyEvent.KEYCODE_VOLUME_UP))
        composeTestRule.waitForIdle()

        imeFieldNode.assert(hasSetTextAction().not())
        assertWithMessage("VolumeUp 뒤 첫 문단 텍스트가 바뀌었다")
            .that(firstParagraphPlainText(editorViewModel)).isEqualTo(textBefore)
        assertWithMessage("VolumeUp 뒤 cursor 가 바뀌었다")
            .that(editorViewModel.cursor.value).isEqualTo(cursorBefore)
        assertWithMessage("VolumeUp 뒤 selection 이 바뀌었다")
            .that(editorViewModel.selection.value).isEqualTo(selectionBefore)
    }
}
