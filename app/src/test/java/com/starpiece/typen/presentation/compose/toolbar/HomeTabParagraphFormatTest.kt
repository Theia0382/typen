package com.starpiece.typen.presentation.compose.toolbar

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.TextAlignment
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.core.ui.theme.TypenTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.Pt

/**
 * HOME 탭의 문단 서식 컨트롤 — 정렬 버튼 4종과 줄 간격 칸(직접 입력 + 프리셋 메뉴).
 *
 * 단독 호스트에서 표시 상태와 콜백 방출을 잰다. 규칙: 켜진 정렬 버튼 · 현재 값과 같은 줄 간격은 보내지 않는다
 * (문단 서식 명령은 문서가 그대로여도 Undo 단계를 남긴다), 줄 간격 칸의 글자를 바꾸지 않고 확정하면 보내지 않는다,
 * 숫자가 아니면 표시값으로 되돌리고, 범위 밖은 0.5 ~ 5.0 으로 접는다. 칸 상태는 바깥 값이 바뀌어도 다시 만들지 않는다 —
 * 고친 글자는 그대로 두고, 고치지 않은 칸만 바깥 값을 따라간다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h1280dp-land")
class HomeTabParagraphFormatTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private val alignments = mutableListOf<TextAlignment>()
    private val lineSpacings = mutableListOf<Float>()
    private val trace = mutableListOf<String>()

    private fun setHomeTab(alignment: TextAlignment? = TextAlignment.LEFT, lineSpacing: Float? = 1.0f) {
        composeRule.setContent {
            TypenTheme {
                HomeTab(
                    isBold = false,
                    isItalic = false,
                    isUnderline = false,
                    isStrikethrough = false,
                    currentFontSize = Pt(12f),
                    currentColor = 0xFF000000.toInt(),
                    customStartColor = 0xFF000000.toInt(),
                    onFormatToggled = { _, _ -> },
                    onFontSizeChanged = {},
                    currentAlignment = alignment,
                    currentLineSpacing = lineSpacing,
                    onAlignmentChanged = { alignments += it },
                    onLineSpacingChanged = { lineSpacings += it; trace += "commit:$it" },
                    onColorSelected = {},
                    onFocusClaimChanged = { trace += "claim:$it" },
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeRule.waitForIdle()
    }

    /** 바깥 줄 간격 값 — [setStatefulHomeTab] 호스트가 방출을 받아 이 값을 바꾼다(편집 화면처럼 적용된 값이 표시로 돌아온다). */
    private var hostLineSpacing by mutableStateOf<Float?>(1.0f)

    /** 방출한 값을 바깥 값으로 되돌려 주는 호스트 — 칸 표시가 적용 결과를 따라가는 흐름을 잰다. */
    private fun setStatefulHomeTab(initial: Float?) {
        hostLineSpacing = initial
        composeRule.setContent {
            TypenTheme {
                HomeTab(
                    isBold = false,
                    isItalic = false,
                    isUnderline = false,
                    isStrikethrough = false,
                    currentFontSize = Pt(12f),
                    currentColor = 0xFF000000.toInt(),
                    customStartColor = 0xFF000000.toInt(),
                    onFormatToggled = { _, _ -> },
                    onFontSizeChanged = {},
                    currentAlignment = TextAlignment.LEFT,
                    currentLineSpacing = hostLineSpacing,
                    onAlignmentChanged = {},
                    onLineSpacingChanged = { lineSpacings += it; hostLineSpacing = it },
                    onColorSelected = {},
                    onFocusClaimChanged = {},
                    modifier = Modifier.width(240.dp)
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun toggleState(description: String): ToggleableState? =
        composeRule.onNodeWithContentDescription(description).fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.ToggleableState)

    private fun fieldText(): String =
        composeRule.onNodeWithTag(LineSpacingFieldTags.FIELD).fetchSemanticsNode()
            .config[SemanticsProperties.EditableText].text

    // ---------------------------------------------------------------- 정렬

    @Test
    fun `alignment buttons show the current alignment`() {
        setHomeTab(alignment = TextAlignment.CENTER)

        assertWithMessage("왼쪽").that(toggleState("왼쪽 정렬")).isEqualTo(ToggleableState.Off)
        assertWithMessage("가운데").that(toggleState("가운데 정렬")).isEqualTo(ToggleableState.On)
        assertWithMessage("오른쪽").that(toggleState("오른쪽 정렬")).isEqualTo(ToggleableState.Off)
        assertWithMessage("양쪽").that(toggleState("양쪽 정렬")).isEqualTo(ToggleableState.Off)
    }

    @Test
    fun `mixed alignment turns every alignment button off`() {
        setHomeTab(alignment = null)

        listOf("왼쪽 정렬", "가운데 정렬", "오른쪽 정렬", "양쪽 정렬").forEach {
            assertWithMessage(it).that(toggleState(it)).isEqualTo(ToggleableState.Off)
        }
    }

    @Test
    fun `pressing an off alignment button emits it and the on button emits nothing`() {
        setHomeTab(alignment = TextAlignment.CENTER)

        composeRule.onNodeWithContentDescription("가운데 정렬").performClick()
        composeRule.onNodeWithContentDescription("양쪽 정렬").performClick()

        assertThat(alignments).containsExactly(TextAlignment.JUSTIFY)
    }

    @Test
    fun `under mixed alignment any button emits its alignment`() {
        setHomeTab(alignment = null)

        composeRule.onNodeWithContentDescription("왼쪽 정렬").performClick()

        assertThat(alignments).containsExactly(TextAlignment.LEFT)
    }

    // ---------------------------------------------------------------- 줄 간격 표시

    @Test
    fun `line spacing field shows the value without trailing zeros`() {
        setHomeTab(lineSpacing = 1.15f)
        assertThat(fieldText()).isEqualTo("1.15")
    }

    @Test
    fun `line spacing field shows an integral value without decimals`() {
        setHomeTab(lineSpacing = 2.0f)
        assertThat(fieldText()).isEqualTo("2")
    }

    @Test
    fun `mixed line spacing shows an empty field`() {
        setHomeTab(lineSpacing = null)
        assertThat(fieldText()).isEqualTo("")
    }

    // ---------------------------------------------------------------- 직접 입력

    @Test
    fun `typing a value and pressing done emits it`() {
        setHomeTab(lineSpacing = 1.0f)
        val field = composeRule.onNodeWithTag(LineSpacingFieldTags.FIELD)
        field.performClick()
        field.performTextReplacement("1.3")
        field.performImeAction()
        composeRule.waitForIdle()

        assertThat(lineSpacings).containsExactly(1.3f)
    }

    @Test
    fun `the field holds a claim while focused and releases it before the value is committed`() {
        // 편집 화면은 양보가 풀리면 선택을 접는다 — 확정이 양보 해제와 같은 focus 콜백 안에서 이어 나가야 선택 범위에 적용된다
        setHomeTab(lineSpacing = 1.0f)
        val field = composeRule.onNodeWithTag(LineSpacingFieldTags.FIELD)
        field.performClick()
        field.performTextReplacement("1.3")
        field.performImeAction()
        composeRule.waitForIdle()

        assertThat(trace).containsExactly("claim:true", "claim:false", "commit:1.3").inOrder()
    }

    @Test
    fun `a comma decimal separator is accepted`() {
        setHomeTab(lineSpacing = 1.0f)
        val field = composeRule.onNodeWithTag(LineSpacingFieldTags.FIELD)
        field.performClick()
        field.performTextReplacement("1,5")
        field.performImeAction()
        composeRule.waitForIdle()

        assertThat(lineSpacings).containsExactly(1.5f)
    }

    @Test
    fun `an out of range value is folded to the bound`() {
        // 적용된 값이 표시로 돌아오는 호스트 — 칸은 바깥 값을 따라가므로 접힌 값이 보이려면 적용 결과가 돌아와야 한다
        setStatefulHomeTab(initial = 1.0f)
        val field = composeRule.onNodeWithTag(LineSpacingFieldTags.FIELD)
        field.performClick()
        field.performTextReplacement("9")
        field.performImeAction()
        composeRule.waitForIdle()

        assertThat(lineSpacings).containsExactly(5.0f)
        assertThat(fieldText()).isEqualTo("5")
    }

    @Test
    fun `a non numeric entry emits nothing and restores the shown value`() {
        setHomeTab(lineSpacing = 1.5f)
        val field = composeRule.onNodeWithTag(LineSpacingFieldTags.FIELD)
        field.performClick()
        field.performTextReplacement("abc")
        field.performImeAction()
        composeRule.waitForIdle()

        assertThat(lineSpacings).isEmpty()
        assertThat(fieldText()).isEqualTo("1.5")
    }

    @Test
    fun `leaving the field without editing emits nothing`() {
        // 표시 문자열(소수 둘째 자리)과 저장값이 다른 문단이어도 글자를 바꾸지 않았으면 보내지 않는다
        setHomeTab(lineSpacing = 1.155f)
        val field = composeRule.onNodeWithTag(LineSpacingFieldTags.FIELD)
        field.performClick()
        field.performImeAction()
        composeRule.waitForIdle()

        assertThat(lineSpacings).isEmpty()
    }

    @Test
    fun `entering the current value emits nothing`() {
        setHomeTab(lineSpacing = 1.5f)
        val field = composeRule.onNodeWithTag(LineSpacingFieldTags.FIELD)
        field.performClick()
        field.performTextReplacement("1.50")
        field.performImeAction()
        composeRule.waitForIdle()

        assertThat(lineSpacings).isEmpty()
    }

    // ---------------------------------------------------------------- 프리셋 메뉴

    @Test
    fun `choosing a preset emits it`() {
        setHomeTab(lineSpacing = 1.0f)
        composeRule.onNodeWithTag(LineSpacingFieldTags.MENU_BUTTON).performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasText("2.5")).performClick()
        composeRule.waitForIdle()

        assertThat(lineSpacings).containsExactly(2.5f)
    }

    @Test
    fun `choosing the current preset emits nothing`() {
        setHomeTab(lineSpacing = 1.5f)
        composeRule.onNodeWithTag(LineSpacingFieldTags.MENU_BUTTON).performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasText("1.5") and hasNoEditableText()).performClick()
        composeRule.waitForIdle()

        assertThat(lineSpacings).isEmpty()
    }

    // ---------------------------------------------------------------- 칸이 focus 를 쥔 동안의 앵커 열기

    @Test
    fun `opening the font size menu while the field holds an edit commits the edit`() {
        setHomeTab(lineSpacing = 1.0f)
        val field = composeRule.onNodeWithTag(LineSpacingFieldTags.FIELD)
        field.performClick()
        field.performTextReplacement("1.3")
        composeRule.waitForIdle()
        assertThat(lineSpacings).isEmpty()

        composeRule.onNode(hasText("12 pt") and hasEditableText()).performClick()
        composeRule.waitForIdle()

        assertThat(lineSpacings).containsExactly(1.3f)
        // focus 를 놓지 않는다 — 양보가 풀리면 편집 화면이 텍스트 선택을 접어 메뉴에서 고른 값이 선택 문단들에 닿지 못한다
        field.assertIsFocused()
        assertThat(trace).doesNotContain("claim:false")
    }

    @Test
    fun `opening the preset menu while the field holds an edit commits the edit first`() {
        setHomeTab(lineSpacing = 1.0f)
        val field = composeRule.onNodeWithTag(LineSpacingFieldTags.FIELD)
        field.performClick()
        field.performTextReplacement("1.3")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(LineSpacingFieldTags.MENU_BUTTON).performClick()
        composeRule.waitForIdle()

        assertThat(lineSpacings).containsExactly(1.3f)
        field.assertIsFocused()
        assertThat(trace).doesNotContain("claim:false")
    }

    @Test
    fun `a value committed by opening a menu is not committed again when the field later loses focus`() {
        setHomeTab(lineSpacing = 1.0f)
        val field = composeRule.onNodeWithTag(LineSpacingFieldTags.FIELD)
        field.performClick()
        field.performTextReplacement("1.3")
        composeRule.onNodeWithTag(LineSpacingFieldTags.MENU_BUTTON).performClick()
        composeRule.waitForIdle()

        field.performImeAction()
        composeRule.waitForIdle()

        assertThat(lineSpacings).containsExactly(1.3f)
    }

    // ---------------------------------------------------------------- 바깥 값 변화와 칸 상태

    @Test
    fun `retyping a committed value after a preset changed it is committed again`() {
        setStatefulHomeTab(initial = 1.0f)
        val field = composeRule.onNodeWithTag(LineSpacingFieldTags.FIELD)
        field.performClick()
        field.performTextReplacement("1.3")
        composeRule.onNodeWithTag(LineSpacingFieldTags.MENU_BUTTON).performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasText("2") and hasNoEditableText()).performClick()
        composeRule.waitForIdle()
        assertWithMessage("메뉴로 고른 값이 칸에 보이지 않는다").that(fieldText()).isEqualTo("2")

        field.performTextReplacement("1.3")
        composeRule.onNode(hasText("12 pt") and hasEditableText()).performClick()
        composeRule.waitForIdle()

        assertThat(lineSpacings).containsExactly(1.3f, 2.0f, 1.3f).inOrder()
    }

    @Test
    fun `an outside value change keeps the typed text of an edited field`() {
        setStatefulHomeTab(initial = 1.0f)
        val field = composeRule.onNodeWithTag(LineSpacingFieldTags.FIELD)
        field.performClick()
        field.performTextReplacement("2.5")
        composeRule.waitForIdle()

        hostLineSpacing = 3.0f
        composeRule.waitForIdle()
        assertWithMessage("바깥 값 변화가 고친 글자를 덮었다").that(fieldText()).isEqualTo("2.5")

        field.performImeAction()
        composeRule.waitForIdle()
        assertThat(lineSpacings).containsExactly(2.5f)
    }

    @Test
    fun `a committed field returns to the outside value when the value it shows stays the same`() {
        // 바깥 값이 1.0 그대로인 호스트 — 확정 직후 커서가 같은 값(1.0)의 다른 문단으로 옮겨진 경우와 같다
        setHomeTab(lineSpacing = 1.0f)
        val field = composeRule.onNodeWithTag(LineSpacingFieldTags.FIELD)
        field.performClick()
        field.performTextReplacement("2.5")
        field.performImeAction()
        composeRule.waitForIdle()

        assertThat(lineSpacings).containsExactly(2.5f)
        assertWithMessage("확정 뒤 바깥 값이 1.0 그대로면 칸이 \"1\" 로 돌아와야 한다").that(fieldText()).isEqualTo("1")
    }

    @Test
    fun `an unedited field follows an outside value change`() {
        setStatefulHomeTab(initial = 1.0f)

        hostLineSpacing = 3.0f
        composeRule.waitForIdle()

        assertThat(fieldText()).isEqualTo("3")
        assertThat(lineSpacings).isEmpty()
    }

    @Test
    fun `a stored value finer than the shown digits survives focusing and leaving the field`() {
        setStatefulHomeTab(initial = 1.157f)
        val field = composeRule.onNodeWithTag(LineSpacingFieldTags.FIELD)
        assertThat(fieldText()).isEqualTo("1.16")

        field.performClick()
        composeRule.waitForIdle()
        field.performImeAction()
        composeRule.waitForIdle()

        assertThat(lineSpacings).isEmpty()
    }

    @Test
    fun `opening the preset menu without a focused field touches no focus`() {
        setHomeTab(lineSpacing = 1.0f)

        composeRule.onNodeWithTag(LineSpacingFieldTags.MENU_BUTTON).performClick()
        composeRule.waitForIdle()

        // 칸이 focus 를 갖지 않았으므로 양보 신호가 없고, 버튼 자신도 focus 를 갖지 않는다
        assertThat(trace.filter { it.startsWith("claim:") }).isEmpty()
        composeRule.onNodeWithTag(LineSpacingFieldTags.MENU_BUTTON).assertIsNotFocused()
        assertThat(lineSpacings).isEmpty()
    }

    private fun hasEditableText() = androidx.compose.ui.test.SemanticsMatcher("editable") {
        it.config.contains(SemanticsProperties.EditableText)
    }

    private fun hasNoEditableText() = androidx.compose.ui.test.SemanticsMatcher("not editable") {
        !it.config.contains(SemanticsProperties.EditableText)
    }
}
