package com.starpiece.docunote.presentation.compose.screens.editor

import android.view.KeyEvent as NativeKeyEvent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performKeyPress
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.plainText
import com.starpiece.docunote.testing.compose.keyDown
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * IME 세션 비활성 상태의 하드웨어 키 물리(editor Spec §18.8, DOCUNOTE-254 D1·D4) 실호스팅
 * 가드 — 세션 비활성 중 문자 키(K8)·Tab(K9) 이 D1=B 의 `readOnly` 물리로 폐기됨을 확인한다.
 * 이 클래스는 [PageNavigationGuardHarness] 가 hostEditor 직후 IME 필드가 곧 focus 소유자라는
 * 전제(D1=B — focus 는 상시 유지) 위에서 그 필드에 직접 키를 주입한다.
 *
 * 비활성 leg 는 readOnly 물리(D1)만의 것이지 P6 비활성 키 처분 순수 함수(S4)의 것이 아니다 —
 * 조상 Box `onPreviewKeyEvent` 는 문자 키·Tab 을 오늘도 `PassThrough` 로 그대로 흘려보내고,
 * `readOnly` 가 그 아래 BasicTextField 안에서 foundation `TextFieldKeyInput.process` 의
 * `editable` 게이트(K8)·`KeyCommand.TAB editsText` 조건(K9)으로 폐기한다.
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

    /**
     * T11(K8·D1) — 비활성 상태에서 KEYCODE_A 를 IME 필드에 주입해도 첫 문단 텍스트가 불변이다
     * (문자 키는 앱이 판정하지 않고 readOnly BasicTextField 가 그대로 폐기한다).
     *
     * 양성 대조 — Active 프렐류드 뒤 같은 키는 실제로 문자를 삽입한다. 이 대조가 JVM 에서
     * 성립하지 않으면(Robolectric `ShadowKeyCharacterMap` 이 KEYCODE_A → 'a' 매핑을 지원하지
     * 않으면) 비활성 leg 자체가 무엇을 재는지 증명할 길이 없으므로(vacuous), 이 가드는 그
     * 사실을 표면화하고 실기기 확인(§7 O)으로 강등한다.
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

        assertWithMessage(
            "양성 대조 실패 — Active 상태에서 KEYCODE_A 가 문자를 삽입하지 못했다(JVM " +
                "ShadowKeyCharacterMap 미지원 의심 — 성립하지 않으면 비활성 leg 는 실기기(§7 O) 로 " +
                "강등해야 한다). 전=$textBefore, 후=${firstParagraphPlainText(editorViewModel)}"
        ).that(firstParagraphPlainText(editorViewModel)).isNotEqualTo(textBefore)
    }

    /**
     * T12(K9·D1) — 비활성 상태에서 Tab 을 주입해도 첫 문단 텍스트에 `\t` 가 삽입되지 않는다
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
}
