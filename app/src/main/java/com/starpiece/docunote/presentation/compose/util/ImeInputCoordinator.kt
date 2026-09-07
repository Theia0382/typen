package com.starpiece.docunote.presentation.compose.util

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.editor.EditorCommand

/**
 * invisible `BasicTextField` 의 IME composing/commit buffer 를 보유하는 state-holder.
 *
 * [EditorScreen] 의 IME 결선이 참조하는 [TextFieldValue] 를 소유하며, IME 발 텍스트 변경
 * (onValueChange) / composing 강제 commit / buffer reset 을 처리한다.
 *
 * # 현재 동작
 *
 * [bufferValue] 대입은 private [updateBuffer] 단일 지점으로 수렴한다 — composition 널↔비널
 * 전이를 그 안에서 동기 감지해 [notifyComposing] 을 호출한 뒤 buffer 를 대입하므로, buffer 를
 * 바꾸는 모든 경로(아래 세 공개 메서드)가 전이 시 항상 통지를 수반한다.
 *
 * - [onImeValueChange] 는 직전 [bufferValue] 의 text 를 기준으로 diff 를 먼저 산출한 뒤
 *   [updateBuffer] 로 전이 통지 + buffer 대입을 수행하고, 마지막으로 그 diff 를 [EditorCommand]
 *   로 매핑해 [dispatch] 한다(통지가 후속 dispatch 에 선행).
 * - [finalizeComposingIfActive] 는 composing 활성 시 text 를 보존한 채 composition 만 null 로
 *   [updateBuffer] 대입한다.
 * - [resetBuffer] 는 buffer 를 빈 [TextFieldValue] 로 [updateBuffer] 대입한다.
 *
 * # 계측
 *
 * `BuildConfig.DEBUG` 게이트 안에서 태그 "ImeInputCoordinator" 로 [onImeValueChange] 진입 ·
 * [updateBuffer] composition 전이 · [finalizeComposingIfActive]/[resetBuffer] 호출 시점의
 * buffer 상태를 채록한다. 사용자 입력 텍스트 원문은 로그에 싣지 않고 길이·구간·불리언만
 * 남긴다 — 값 판정은 실기기 로그가 소유하고, release 빌드에는 채록 비용이 남지 않는다.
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
     * 직전 [finalizeComposingIfActive] 가 보존한 text — [onImeValueChange] 계측의 에코 판별
     * 전용 내부 상태다(`BuildConfig.DEBUG` 게이트 안에서만 갱신). 로그에는 원문 대신 동일
     * 여부 불리언만 남긴다.
     */
    private var lastFinalizedText: String? = null

    /**
     * [bufferValue] 쓰기 단일 지점.
     *
     * composition 널↔비널 전이를 동기 감지해 전이가 있을 때만 [notifyComposing] 을 호출한 뒤
     * buffer 를 [newValue] 로 대입한다. [bufferValue] 를 바꾸는 모든 공개 메서드가 이 함수를
     * 경유하므로, buffer 대입과 composing 상태 통지가 항상 함께 일어난다.
     */
    private fun updateBuffer(newValue: TextFieldValue) {
        val wasComposing = bufferValue.composition != null
        val isComposing = newValue.composition != null
        val notifies = wasComposing != isComposing
        if (BuildConfig.DEBUG) {
            Log.d(
                TAG,
                "updateBuffer: transition=${compositionTransitionLabel(wasComposing, isComposing)} " +
                    "notifies=$notifies"
            )
        }
        if (notifies) {
            notifyComposing(isComposing)
        }
        bufferValue = newValue
    }

    /**
     * IME 발 텍스트 변경 — BasicTextField.onValueChange 위임 대상.
     *
     * 직전 [bufferValue] 의 text 를 기준으로 diff 를 먼저 산출하고, [updateBuffer] 로 전이 통지 +
     * buffer 대입을 수행한 뒤, 그 diff 를 [EditorCommand] 로 매핑해 [dispatch] 한다.
     */
    fun onImeValueChange(newValue: TextFieldValue) {
        val oldValue = bufferValue
        val diff = computeImeTextDiff(oldValue.text, newValue.text)
        if (BuildConfig.DEBUG) {
            Log.d(
                TAG,
                "onImeValueChange: oldLen=${oldValue.text.length} newLen=${newValue.text.length} " +
                    "oldComposition=${compositionRangeLabel(oldValue.composition)} " +
                    "newComposition=${compositionRangeLabel(newValue.composition)} " +
                    "selection=${newValue.selection.start}-${newValue.selection.end} " +
                    "diff=${diff.debugKind()} diffLen=${diff.debugLength()} " +
                    "echoOfLastFinalize=${newValue.text.isNotEmpty() && newValue.text == lastFinalizedText}"
            )
        }
        updateBuffer(newValue)
        diff.toEditorCommands().forEach(dispatch)
    }

    /**
     * composing 활성 시 강제 commit(text 보존) — Handle guard / Undo·Redo 선행 호출 대상.
     *
     * composition 이 활성이면 selection 을 text 끝으로 두고 composition 을 null 로
     * [updateBuffer] 대입한다(전이 시 [notifyComposing] 자동 발화).
     */
    fun finalizeComposingIfActive() {
        val wasComposing = bufferValue.composition != null
        if (BuildConfig.DEBUG) {
            Log.d(
                TAG,
                "finalizeComposingIfActive: bufferLen=${bufferValue.text.length} composing=$wasComposing"
            )
            if (wasComposing) {
                lastFinalizedText = bufferValue.text
            }
        }
        if (wasComposing) {
            updateBuffer(
                TextFieldValue(
                    text = bufferValue.text,
                    selection = TextRange(bufferValue.text.length),
                    composition = null,
                )
            )
        }
    }

    /**
     * buffer reset — Handle 라우팅 dispatch 직후 / Undo·Redo 후 / tap 발 baseline 재정합.
     *
     * buffer 를 빈 [TextFieldValue] 로 [updateBuffer] 대입한다(composing 활성 중이었다면 전이 시
     * [notifyComposing] 자동 발화).
     */
    fun resetBuffer() {
        if (BuildConfig.DEBUG) {
            Log.d(
                TAG,
                "resetBuffer: bufferLen=${bufferValue.text.length} composing=${bufferValue.composition != null}"
            )
        }
        updateBuffer(TextFieldValue(""))
    }

    private companion object {
        private const val TAG = "ImeInputCoordinator"
    }
}

/** [TextRange] composition 구간의 로그 표기 — null 이면 "null", 아니면 "start-end". */
private fun compositionRangeLabel(composition: TextRange?): String =
    if (composition == null) "null" else "${composition.start}-${composition.end}"

/** composition 널↔비널 전이 방향의 로그 표기 — [ImeInputCoordinator.updateBuffer] I2 계측 전용. */
private fun compositionTransitionLabel(wasComposing: Boolean, isComposing: Boolean): String = when {
    !wasComposing && isComposing -> "null->set"
    wasComposing && !isComposing -> "set->null"
    wasComposing && isComposing -> "set->set"
    else -> "null->null"
}

/** [ImeTextDiff] 분기 이름의 로그 표기 — 사용자 텍스트 원문 대신 종류만 남긴다. */
private fun ImeTextDiff.debugKind(): String = when (this) {
    is ImeTextDiff.InsertText -> "InsertText"
    is ImeTextDiff.DeleteBackward -> "DeleteBackward"
    is ImeTextDiff.DeleteForward -> "DeleteForward"
    is ImeTextDiff.Replace -> "Replace"
    ImeTextDiff.NoChange -> "NoChange"
}

/** [ImeTextDiff] 가 표현하는 변경 폭(char 수)의 로그 표기 — 사용자 텍스트 원문 대신 길이만 남긴다. */
private fun ImeTextDiff.debugLength(): Int = when (this) {
    is ImeTextDiff.InsertText -> text.length
    is ImeTextDiff.DeleteBackward -> count
    is ImeTextDiff.DeleteForward -> count
    is ImeTextDiff.Replace -> removedCount + insertedText.length
    ImeTextDiff.NoChange -> 0
}
