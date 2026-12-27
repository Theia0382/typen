package com.starpiece.typen.presentation.compose.toolbar

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 줄 간격 칸 편집 상태([LineSpacingEditState] · [rememberLineSpacingEditState]) — 무편집 기준 · 바깥 표시 동기화 · 확정.
 *
 * 호스트는 [rememberLineSpacingEditState] 만 부르고 바깥 표시를 호스트 상태로 든다. **호스트의 컴포지션은 칸 글자를 읽지
 * 않는다** — 칸 글자 · 기준은 테스트가 홀더에서 직접 읽는다. 호스트가 글자를 읽으면 글자 쓰기가 호스트를 다시
 * 컴포지션해, 기준 쓰기가 재구성을 예약하지 못하는 구현에서도 동기화가 돌아 결함을 가린다.
 *
 * 핵심 경우: 칸에 "2.5" 를 확정한 뒤 바깥 표시가 확정 전과 같은 "1" 로 남으면(확정 직후 커서가 같은 값의 다른 문단으로
 * 옮겨진 경우) 칸은 다음 프레임에 "1" 로 돌아와야 한다. 바깥 표시 인자가 바뀌지 않으므로 이 동기화는 확정의 기준
 * 쓰기가 예약하는 재구성만이 부른다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class LineSpacingEditStateTest : BaseTest() {

    @get:Rule
    val composeRule = createComposeRule()

    private var display by mutableStateOf("1")
    private lateinit var edit: LineSpacingEditState

    private fun host(initial: String = "1") {
        display = initial
        composeRule.setContent { edit = rememberLineSpacingEditState(display) }
        composeRule.waitForIdle()
    }

    private fun type(text: String) {
        composeRule.runOnIdle { edit.text.setTextAndPlaceCursorAtEnd(text) }
        composeRule.waitForIdle()
    }

    private fun commit(): Float? {
        var result: Float? = null
        composeRule.runOnIdle { result = edit.commit() }
        composeRule.waitForIdle()
        return result
    }

    private fun fieldText(): String = composeRule.runOnIdle { edit.text.text.toString() }

    private fun baseline(): String = composeRule.runOnIdle { edit.baseline }

    @Test
    fun `a committed field returns to the outside display when the display ends unchanged`() {
        host("1")
        type("2.5")

        assertThat(commit()).isEqualTo(2.5f)

        assertWithMessage("확정 뒤 바깥 표시가 그대로 \"1\" 이면 칸이 \"1\" 로 돌아와야 한다").that(fieldText()).isEqualTo("1")
        assertThat(baseline()).isEqualTo("1")
    }

    @Test
    fun `a committed field follows a changed outside display`() {
        host("1")
        type("2.5")
        commit()

        composeRule.runOnIdle { display = "3" }
        composeRule.waitForIdle()

        assertThat(fieldText()).isEqualTo("3")
    }

    @Test
    fun `an unedited field follows the outside display`() {
        host("1")

        composeRule.runOnIdle { display = "1.5" }
        composeRule.waitForIdle()

        assertThat(fieldText()).isEqualTo("1.5")
        assertThat(baseline()).isEqualTo("1.5")
    }

    @Test
    fun `an edited field keeps its text when the outside display changes`() {
        host("1")
        type("2.5")

        composeRule.runOnIdle { display = "3" }
        composeRule.waitForIdle()

        assertThat(fieldText()).isEqualTo("2.5")
        assertThat(baseline()).isEqualTo("3")
        assertThat(commit()).isEqualTo(2.5f)
    }

    @Test
    fun `committing an unedited field returns nothing`() {
        host("1.16")

        assertThat(commit()).isNull()
        assertThat(fieldText()).isEqualTo("1.16")
    }

    @Test
    fun `a non numeric entry is restored to the baseline and returns nothing`() {
        host("1")
        type("abc")

        assertThat(commit()).isNull()
        assertThat(fieldText()).isEqualTo("1")
    }

    @Test
    fun `a value is folded to range and step and shown in its normalized form`() {
        host("1")
        type("1.234")

        // 확정 직후(바깥 표시 동기화 전)의 칸 글자 · 기준 — 정규화 값의 표시
        val committed = composeRule.runOnIdle { Triple(edit.commit(), edit.text.text.toString(), edit.baseline) }
        assertThat(committed).isEqualTo(Triple(1.23f, "1.23", "1.23"))

        type("9")
        assertThat(commit()).isEqualTo(5.0f)
    }

    @Test
    fun `a comma decimal separator is accepted`() {
        host("1")
        type("1,5")

        assertThat(commit()).isEqualTo(1.5f)
    }

    @Test
    fun `a mixed display shows an empty field and a typed value is committed`() {
        host("")
        type("2")

        assertThat(commit()).isEqualTo(2.0f)
    }
}
