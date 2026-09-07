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
 * 전이를 그 안에서 동기 감지해 [notifyComposing] 을 호출한 뒤 buffer 를 대입하고, 이어서
 * [expectedEcho] 토큰을 무조건 무효화한 뒤 [closedComposingText] staging 을 재판정한다. buffer 를
 * 바꾸는 모든 경로(아래 세 공개 메서드)가 이 단일 지점을 경유하므로, 전이 통지 · 기대 에코
 * 무효화 · staging 재판정이 항상 함께 일어난다.
 *
 * - [onImeValueChange] 는 IME 가 되돌려보낸 값이 직전 프로그래밍적 버퍼 비움에 대한 "기대 에코"
 *   인지([isExpectedEcho]) 먼저 판정한다. 참이면 [updateBuffer] 를 호출하지 않고 dispatch·통지도
 *   생략한 채 그대로 흡수한다(토큰은 살아 있는 동안 소비 횟수 제한이 없다). 거짓이면 직전
 *   [bufferValue] 의 text 를 기준으로 diff 를 산출해 [updateBuffer] 로 전이 통지 + buffer 대입을
 *   수행한 뒤, 그 diff 를 [EditorCommand] 로 매핑해 [dispatch] 한다.
 * - [finalizeComposingIfActive] 는 composing 활성 시 text 를 보존한 채 composition 만 null 로
 *   [updateBuffer] 대입한다 — 그 대입이 text 보존 close 이므로 [closedComposingText] staging 이
 *   세워진다.
 * - [resetBuffer] 는 buffer 를 빈 [TextFieldValue] 로 [updateBuffer] 대입하기 **전에** 현재
 *   staging 을 캡처해 대입 뒤 [expectedEcho] 로 무장한다.
 *
 * # 계측
 *
 * `BuildConfig.DEBUG` 게이트 안에서 태그 "ImeInputCoordinator" 로 [onImeValueChange] 진입(판정
 * 결과 · diff 종류·길이 · composition/selection 구간) · [updateBuffer] composition 전이 ·
 * [finalizeComposingIfActive]/[resetBuffer] 호출 시점의 buffer/staging/무장 상태를 채록한다.
 * [onImeValueChange] 에서 기대 에코 토큰이 무장된 상태로 그와 다른 값이 도착하면(억제되지 않고
 * 그대로 진행) 별도 경고를 남긴다 — 실기기에서 예측 후보 표시 등으로 에코 판별이 어긋나는
 * 경계 상황을 구분해 관측하기 위함이다. 사용자 입력 텍스트 원문은 로그에 싣지 않고 길이·구간·
 * 판정 결과 문자열만 남긴다 — 값 판정은 실기기 로그가 소유하고, release 빌드에는 채록 비용이
 * 남지 않는다.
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
     * 직전 [updateBuffer] 호출이 text 를 보존한 채 조합을 닫으며 세운 staging 값 — 다음
     * [resetBuffer] 가 [expectedEcho] 로 무장하는 원본이다. text 보존 close(구성이 널이 아니던
     * 상태에서 text 변화 없이 composition 만 null 이 되는 대입)에서만 세워지고, 그 밖의 모든
     * [updateBuffer] 대입(빈 값 대입 포함)에서는 무조건 `null` 로 무효화된다.
     */
    private var closedComposingText: String? = null

    /**
     * IME 가 직전 프로그래밍적 버퍼 비움 직후 그대로 되돌려보낼 것으로 기대하는 텍스트 —
     * 무장되면 [onImeValueChange] 가 동일 텍스트 도착을 [isExpectedEcho] 로 식별해 dispatch·버퍼
     * 대입·통지 없이 흡수한다. 살아 있는 동안 소비 횟수 제한이 없으며, 다음 [updateBuffer] 호출
     * 에서 무조건 `null` 로 무효화된다.
     */
    private var expectedEcho: String? = null

    /**
     * [bufferValue] 쓰기 단일 지점.
     *
     * composition 널↔비널 전이를 동기 감지해 전이가 있을 때만 [notifyComposing] 을 호출한 뒤
     * buffer 를 [newValue] 로 대입하고, 이어서 [expectedEcho] 를 무조건 무효화한 뒤 이 대입이
     * text 를 보존한 채 조합을 닫는 것이었는지 판정해 [closedComposingText] staging 을 재판정한다.
     * [bufferValue] 를 바꾸는 모든 공개 메서드가 이 함수를 경유하므로, buffer 대입·composing 상태
     * 통지·기대 에코 무효화·staging 재판정이 항상 함께 일어난다.
     */
    private fun updateBuffer(newValue: TextFieldValue) {
        val oldValue = bufferValue
        val wasComposing = oldValue.composition != null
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
        expectedEcho = null
        val isTextPreservingClose = wasComposing && !isComposing && newValue.text == oldValue.text
        closedComposingText = if (isTextPreservingClose) newValue.text.takeIf { it.isNotEmpty() } else null
    }

    /**
     * IME 발 텍스트 변경 — BasicTextField.onValueChange 위임 대상.
     *
     * 직전 [bufferValue] 를 기준으로 [newValue] 가 무장된 [expectedEcho] 를 그대로 되돌려보낸
     * 값인지([isExpectedEcho]) 먼저 판정한다. 참이면 [updateBuffer] 를 호출하지 않고 dispatch·
     * 통지 없이 그대로 흡수한다. 거짓이면 diff 를 산출해 [updateBuffer] 로 전이 통지 + buffer
     * 대입을 수행한 뒤, 그 diff 를 [EditorCommand] 로 매핑해 [dispatch] 한다.
     */
    fun onImeValueChange(newValue: TextFieldValue) {
        val oldValue = bufferValue
        val suppressed = isExpectedEcho(oldValue, newValue, expectedEcho)
        val diff = computeImeTextDiff(oldValue.text, newValue.text)
        val mismatchesArmedToken = !suppressed && expectedEcho != null
        if (BuildConfig.DEBUG) {
            Log.d(
                TAG,
                "onImeValueChange: oldLen=${oldValue.text.length} newLen=${newValue.text.length} " +
                    "oldComposition=${compositionRangeLabel(oldValue.composition)} " +
                    "newComposition=${compositionRangeLabel(newValue.composition)} " +
                    "oldSelection=${oldValue.selection.start}-${oldValue.selection.end} " +
                    "selection=${newValue.selection.start}-${newValue.selection.end} " +
                    "diff=${diff.debugKind()} diffLen=${diff.debugLength()} " +
                    "verdict=${if (suppressed) "SuppressEcho" else "Dispatch"}"
            )
        }
        if (BuildConfig.DEBUG && mismatchesArmedToken) {
            Log.w(
                TAG,
                "Expected echo mismatch: expectedLen=${expectedEcho?.length} " +
                    "arrivedLen=${newValue.text.length} composing=${newValue.composition != null}"
            )
        }
        if (suppressed) return
        updateBuffer(newValue)
        diff.toEditorCommands().forEach(dispatch)
    }

    /**
     * composing 활성 시 강제 commit(text 보존) — Handle guard / Undo·Redo 선행 호출 대상.
     *
     * composition 이 활성이면 selection 을 text 끝으로 두고 composition 을 null 로
     * [updateBuffer] 대입한다(전이 시 [notifyComposing] 자동 발화, text 보존 close 이므로
     * [closedComposingText] staging 이 세워진다). composition 이 비활성이면 [updateBuffer] 를
     * 호출하지 않으므로 기존 staging 이 그대로 보존된다.
     */
    fun finalizeComposingIfActive() {
        val wasComposing = bufferValue.composition != null
        val stagesOnClose = wasComposing && bufferValue.text.isNotEmpty()
        if (BuildConfig.DEBUG) {
            Log.d(
                TAG,
                "finalizeComposingIfActive: bufferLen=${bufferValue.text.length} " +
                    "composing=$wasComposing staged=$stagesOnClose"
            )
        }
        if (wasComposing) {
            val closed = bufferValue.text
            updateBuffer(
                TextFieldValue(
                    text = closed,
                    selection = TextRange(closed.length),
                    composition = null,
                )
            )
        }
    }

    /**
     * buffer reset — Handle 라우팅 dispatch 직후 / Undo·Redo 후 / tap 발 baseline 재정합.
     *
     * 현재 [closedComposingText] staging 을 buffer 를 비우기 **전에** 캡처해 [expectedEcho] 로
     * 무장한 뒤, buffer 를 빈 [TextFieldValue] 로 [updateBuffer] 대입한다(composing 활성 중이었다면
     * 전이 시 [notifyComposing] 자동 발화). staging 이 비어 있으면 무장하지 않는다.
     */
    fun resetBuffer() {
        val armed = closedComposingText?.takeIf { it.isNotEmpty() }
        if (BuildConfig.DEBUG) {
            Log.d(
                TAG,
                "resetBuffer: bufferLen=${bufferValue.text.length} " +
                    "composing=${bufferValue.composition != null} " +
                    "clears=${bufferValue.text.isNotEmpty()} arms=${armed != null}"
            )
        }
        updateBuffer(TextFieldValue(""))
        expectedEcho = armed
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
