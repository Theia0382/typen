package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.presentation.compose.screens.layers.CursorLayerTestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 색상 팔레트 인라인 HEX 필드와 IME 세션의 결합을 HOME 표면 실호스팅으로 봉인한다
 * (editor Spec §18.9 — 커스텀 피커 인라인 이관의 claim 4홉 배선).
 *
 * HEX 필드로의 focus 획득이 [com.starpiece.docunote.presentation.compose.screens.ImeFocusReclaimEffect]
 * 의 즉시 재획득을 억제하고(claim 채널 결선) 그 순간 문서 세션이 비활성화됨(T32)을, 반대로
 * 스와치 탭(claim 무관 경로)은 선택·세션·caret 을 그대로 둠(T33, 서식 표면 유지 회귀 대조)을
 * 함께 봉인해 두 경로의 대비를 한 클래스에 담는다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class ImeSessionColorSurfaceGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun extendSelectionByWord(editorViewModel: EditorViewModel) {
        editorViewModel.dispatch(
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.ParagraphStart, MoveGranularity.Character))
        )
        repeat(5) {
            editorViewModel.dispatch(
                EditorCommand.ExtendSelection(CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character))
            )
        }
    }

    /**
     * `readOnly = !imeSessionActive` IME 통로 [BasicTextField][androidx.compose.foundation.text.BasicTextField]
     * (`EditorScreen.kt` `value = imeCoordinator.bufferValue` 앵커 — 1dp·alpha 0 의 숨은 IME
     * 캐리어 필드) 를 focus 여부와 무관하게 지목한다. [PageNavigationGuardHarness.assertSessionInactive]
     * 의 `focusedTextFieldNode` 오라클은 "focus 를 쥔 EditableText 필드가 정확히 1개" 를
     * 전제하는데, HEX 필드가 focus 를 쥔 순간에는 그 전제가 HEX 쪽으로 옮겨가(HEX 는 readOnly
     * 토글이 없는 상시-편집 가능 필드라 `SetText` 액션이 항상 있다) 문서 세션 판정에 쓸 수
     * 없다 — 그 순간의 세션 판정은 caret 부재([CursorLayerTestTags.CARET_CANVAS])와 이 필드
     * 자신의 `SetText` 부재로 직접 잰다.
     */
    private fun documentImeCarrierFieldSetTextPresent(): Boolean {
        val editableFields = composeTestRule
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText))
            .fetchSemanticsNodes()
        // 캐리어는 `.size(1.dp).alpha(0f)` 로 고정된 1x1px 노드다(EditorScreen.kt 의 IME 통로
        // BasicTextField) — HOME 표면에는 ExposedDropdownMenuBox 앵커류의 read-only
        // OutlinedTextField 도 EditableText 를 갖는 동명 후보가 섞이므로, testTag 배제가 아니라
        // 이 물리적 크기로 유일하게 지목한다.
        val carrier = editableFields.singleOrNull {
            it.size.width <= 2 && it.size.height <= 2
        }
        assertWithMessage(
            "EditableText 보유 노드 중 1x1px 문서 IME 캐리어 필드를 정확히 1개 찾지 못했다" +
                "(전체 실측 ${editableFields.size}개, 크기=${editableFields.map { it.size }}) —" +
                " 캐리어 지목이 깨졌다"
        ).that(carrier).isNotNull()
        return hasSetTextAction().matches(carrier!!)
    }

    /**
     * T32 — HOME "사용자 지정…" → HEX 클릭은 claim 채널로 IME 기본 focus 재획득을 억제해
     * HEX 가 focus 를 유지하고, 그 순간(claims 0→1) 문서 세션은 이미 비활성이다(caret 소거 ∧
     * 문서 캐리어 필드 `SetText` 부재). 이어 유효 HEX 입력 뒤 완료(Done)하면 HEX 가 focus 를
     * 잃고(claims 1→0) 문서 필드가 reclaim 으로 focus 만 되찾되, `readOnly` 라 `SetText`
     * 액션이 없어 세션은 비활성인 채다(재상승 없음).
     */
    @Test
    fun `HEX 필드 claim 획득은 세션을 비활성화하고 완료 뒤 focus만 문서 필드로 복귀한다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        PageNavigationGuardHarness.hostEditor(composeTestRule)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        PageNavigationGuardHarness.assertSessionActive(
            composeTestRule, "사전조건(T32) — 프렐류드 뒤 세션이 활성이어야 한다"
        )

        composeTestRule.onNodeWithTag("paletteTrigger-textColor").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("palettePicker-custom").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("palettePicker-hex").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("palettePicker-hex").assertIsFocused()
        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertDoesNotExist()
        assertWithMessage(
            "T32 — HEX 필드 claim 획득 순간(claims 0→1) 문서 IME 캐리어 필드가 SetText 액션을" +
                " 갖는다(세션이 비활성화되지 않았다 — EDITABLE_FIELD_CLAIM)"
        ).that(documentImeCarrierFieldSetTextPresent()).isFalse()

        composeTestRule.onNodeWithTag("palettePicker-hex").performTextInput("FF0000")
        composeTestRule.onNodeWithTag("palettePicker-hex").performImeAction()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("palettePicker-hex").assertIsNotFocused()
        PageNavigationGuardHarness.assertSessionInactive(
            composeTestRule,
            "T32 — Done 뒤 문서 필드가 focus 만 되찾고(reclaim) 세션은 비활성인 채여야 한다" +
                "(readOnly 유지 — SetText 부재, 재상승 없음)"
        )
    }

    /**
     * T33 — 서식 표면 유지 회귀 대조군. 스와치 탭은 claim 채널을 타지 않으므로(팝업 그리드
     * 탭은 [ColorPalettePopup] 의 `onColorSelected` 직결, focus 요구 없음) 세션·선택·caret 이
     * 전부 유지된다. [PageNavigationGuardHarness.assertSessionActive] 는 focus 를 쥔
     * `EditableText` 필드가 정확히 1개임을 이미 내부에서 강제하므로(문서 필드 focus 배타
     * 유지), 비-collapsed selection 이 함께 띄우는 텍스트 컨텍스트 메뉴([TextContextMenuController])
     * 항목의 별도 focus 소유와는 간섭하지 않는다 — 원시 `isFocused()` 전역 계수는 그 메뉴
     * 항목까지 세어 오탐하므로 쓰지 않는다.
     *
     * Robolectric 은 팔레트 창의 실 IME 효과(창 flags)를 재현하지 않으므로 이 leg 는 창
     * 속성의 증명이 아니라 claim 무관 경로의 회귀 대조군이다 — 판정면은 실기기다.
     */
    @Test
    fun `팝업 스와치 탭은 세션과 선택을 그대로 둔다`() {
        val document = PageNavigationGuardHarness.buildStaticDocument(1)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        extendSelectionByWord(editorViewModel)
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건(T33) — 비-collapsed selection 이 성립해야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()

        composeTestRule.onNodeWithTag("paletteTrigger-textColor").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodes(SwatchNodesMatcher).onFirst().performClick()
        composeTestRule.waitForIdle()

        PageNavigationGuardHarness.assertSessionActive(
            composeTestRule, "T33 — 팝업 스와치 탭 뒤에도 세션은 활성이어야 한다(회귀 대조군)"
        )
        assertWithMessage("T33 — 팝업 스와치 탭 뒤에도 selection 은 비-collapsed 여야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()
    }

    private companion object {
        /** `paletteColor-` 접두 그리드 스와치 노드 전건 매처 — [ColorPaletteSelectorTest] 동형. */
        private val SwatchNodesMatcher =
            SemanticsMatcher("testTag starts with paletteColor-") {
                it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("paletteColor-") == true
            }
    }
}
