package com.starpiece.docunote.presentation.compose.util

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.starpiece.docunote.domain.editor.EditorCommand

/**
 * invisible `BasicTextField` 의 IME composing/commit buffer 를 보유하는 state-holder.
 *
 * [EditorScreen] 의 IME 결선이 참조하는 [TextFieldValue] 를 소유하며, IME 발 텍스트 변경
 * (onValueChange) / composing 강제 commit / tap 발 buffer reset 을 처리한다.
 *
 * # 현재 동작
 *
 * - [onImeValueChange] 는 composition 전이(널↔비널)를 감지해 [notifyComposing] 을 호출한 뒤,
 *   `oldText`/`newText` diff 를 [EditorCommand] 로 매핑해 [dispatch] 하고 buffer 를 대입한다.
 * - [finalizeComposingIfActive] 는 composing 활성 시 text 를 보존한 채 composition 만 null 로
 *   강제 대입한다. buffer 는 직접 대입되며 [notifyComposing] 은 호출되지 않는다.
 * - [resetBufferSilently] 는 buffer 를 빈 [TextFieldValue] 로 직접 대입한다.
 *   [notifyComposing] 은 호출되지 않는다.
 *
 * @property bufferValue invisible BasicTextField 의 value 바인딩 대상.
 */
internal class ImeInputCoordinator(
    private val dispatch: (EditorCommand) -> Unit,
    private val notifyComposing: (Boolean) -> Unit,
) {

    var bufferValue: TextFieldValue by mutableStateOf(TextFieldValue(""))
        private set

    /**
     * IME 발 텍스트 변경 — BasicTextField.onValueChange 위임 대상.
     *
     * composition 전이를 감지해 [notifyComposing] 을 호출한 뒤, 직전 [bufferValue] 의 text 를
     * 기준으로 diff 를 산출해 [EditorCommand] 로 [dispatch] 하고, 마지막으로 buffer 를 [newValue]
     * 로 대입한다.
     */
    fun onImeValueChange(newValue: TextFieldValue) {
        val wasComposing = bufferValue.composition != null
        val isComposing = newValue.composition != null
        if (wasComposing != isComposing) {
            notifyComposing(isComposing)
        }

        val diff = computeImeTextDiff(bufferValue.text, newValue.text)
        diff.toEditorCommands().forEach(dispatch)

        bufferValue = newValue
    }

    /**
     * composing 활성 시 강제 commit(text 보존) — Handle guard / Undo·Redo 선행 호출 대상.
     *
     * composition 이 활성이면 selection 을 text 끝으로 두고 composition 을 null 로 대입한다.
     * [notifyComposing] 은 호출되지 않는다.
     */
    fun finalizeComposingIfActive() {
        if (bufferValue.composition != null) {
            bufferValue = TextFieldValue(
                text = bufferValue.text,
                selection = TextRange(bufferValue.text.length),
                composition = null,
            )
        }
    }

    /**
     * tap 발 buffer reset — [notifyComposing] 은 호출되지 않는다.
     */
    fun resetBufferSilently() {
        bufferValue = TextFieldValue("")
    }
}
