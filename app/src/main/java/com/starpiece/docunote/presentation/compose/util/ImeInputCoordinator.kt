package com.starpiece.docunote.presentation.compose.util

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.TextFormatPatch
import com.starpiece.docunote.presentation.logging.AndroidLogger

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
 * 바꾸는 모든 경로(아래 공개 메서드들)가 이 단일 지점을 경유하므로, 전이 통지 · 기대 에코
 * 무효화 · staging 재판정이 항상 함께 일어난다.
 *
 * - [onImeValueChange] 는 [observeModel] 로 사용 시점에 동기로 읽은 모델 스냅샷과 함께 IME 값을
 *   [judgeImeValue] 에 넘겨 판정을 위임한다 — 판정이 `SuppressEcho` 면 [updateBuffer] 도, dispatch
 *   도, 통지도 없이 그대로 흡수한다(토큰은 살아 있는 동안 소비 횟수 제한이 없다). `Reject` 면
 *   dispatch 없이 [resyncBufferToModel] 로 buffer 를 비우고 재기준선만 남긴다. `Dispatch` 면
 *   [updateBuffer] 로 전이 통지 + buffer 대입을 수행한 뒤 명령을 [dispatch] 하고, 그 dispatch 뒤
 *   buffer 가 모델 tail 과 어긋났으면([requiresResync]) 곧바로 [resyncBufferToModel] 로
 *   재동기하며, 어긋나지 않았으면 관측 결과를 다음 재기준선으로 남긴다.
 * - [finalizeComposingIfActive] 는 composing 활성 시 text 를 보존한 채 composition 만 null 로
 *   [updateBuffer] 대입한다 — 그 대입이 text 보존 close 이므로 [closedComposingText] staging 이
 *   세워진다.
 * - [resetBuffer] 는 buffer 를 빈 [TextFieldValue] 로 [updateBuffer] 대입하기 **전에** 현재
 *   staging 을 캡처해 대입 뒤 [expectedEcho] 로 무장하고, [observeModel] 로 재기준선을 남긴다.
 * - [applyFormatToComposition] 은 조합 중이면 조합 중인 글자(모델의 커서 앞 N자)에 툴바 서식을
 *   곧바로 입히는 명령을 [dispatch] 하고 재기준선을 다시 잡는다 — buffer 는 쓰지 않는다(텍스트가
 *   바뀌지 않으므로). 판정은 [compositionFormatLength] 가 한다.
 * - [dispatchTextNeutral] 은 텍스트 · 커서를 바꾸지 않는 명령(문단 정렬 · 줄 간격)을 [dispatch] 하고, dispatch
 *   직전 재기준선이 관측과 맞았을 때만 재기준선을 다시 잡는다 — buffer 는 쓰지 않는다.
 * - [composingRange] 는 같은 판정으로 조합 중인 글자의 모델 범위를 돌려준다 — 화면의 조합 구간
 *   표지가 소비한다. 아무것도 쓰지 않는다.
 *
 * # 모델 관측 재동기
 *
 * [observeModel] 은 coordinator 가 사용 시점마다 동기로 pull 하는 무인자 공급자다 —
 * composition 캡처 값이 아니라 VM `StateFlow.value` + [com.starpiece.docunote.domain.editor.CursorPrecedingText]
 * 순수 질의를 그 자리에서 읽는다. `dispatch` 가 `Main.immediate` 위에서 suspend 없이 완주하므로
 * dispatch 반환 시점에는 모델이 이미 결과를 반영하고 있다는 전제 위에서, coordinator 는 그
 * 결과를 [expectedModel] 재기준선으로 남겨 다음 IME 값이 밖에서 바뀐 모델 위에 잘못 사상되지
 * 않도록 [assessImeMappingHealth] 로 검사한다. 순수 삽입은 기대 불일치와
 * 무관하게 항상 건전하다고 본다 — 모델 커서가 진실이고 삽입은 그 자리에 착지하며, 제거를
 * 동반한 편집만 접미 일치·기대 일치를 요구한다.
 *
 * # 계측
 *
 * `BuildConfig.DEBUG` 게이트 안에서 태그 "ImeInputCoordinator" 로 [onImeValueChange] 진입(판정
 * 결과 · diff 종류·길이 · composition/selection 구간) · [updateBuffer] composition 전이 ·
 * [finalizeComposingIfActive]/[resetBuffer] 호출 시점의 buffer/staging/무장 상태 ·
 * [applyFormatToComposition] 의 조합 구간 적용 여부 · 구간 길이 · 불성립 사유를 가르는 입력(composition
 * 구간 · buffer 길이 · 기대 상태 어긋남 [isExpectationStale] · 버퍼 tail 불일치 [requiresResync]) ·
 * [dispatchTextNeutral] 의 명령 종류와 재기준선을 다시 잡는지(`fresh`)를 채록한다.
 * [onImeValueChange] 에서 기대 에코 토큰이 무장된 상태로 그와 다른 값이 도착하면(억제되지 않고
 * 그대로 진행) 경고를 남기고, 판정이 값을 거부하면(`Reject`) 사유·구간 길이와 함께 경고를
 * 남긴다 — 실기기에서 예측 후보 표시 등으로 판정이 어긋나는 경계 상황을 구분해 관측하기
 * 위함이다. 두 경고는 `BuildConfig.DEBUG` 게이트 밖에 있어 비디버그 빌드에서도 나간다. 사용자 입력
 * 텍스트 원문은 로그에 싣지 않고 길이·구간·판정 결과 문자열만 남긴다 — 값 판정은 실기기 로그가
 * 소유하고, 게이트 안 채록의 비용은 release 빌드에 남지 않는다.
 *
 * @property bufferValue invisible BasicTextField 의 value 바인딩 대상.
 */
internal class ImeInputCoordinator(
    private val dispatch: (EditorCommand) -> Unit,
    private val notifyComposing: (Boolean) -> Unit,
    private val observeModel: () -> ImeModelObservation,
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
     * 직전 자기 dispatch(또는 [resetBuffer]/[resyncBufferToModel]) 직후 기록한 기대 모델 상태 —
     * 다음 IME 값의 [assessImeMappingHealth] 판정이 참조하는 재기준선이다. `null`
     * 이면 아직 재기준선이 없다는 뜻이며 그 경우 건전성 판정은 기대 불일치 검사를 면제한다.
     */
    private var expectedModel: ImeModelExpectation? = null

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
            AndroidLogger.debug(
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
     * [observeModel] 로 사용 시점 모델 스냅샷을 읽고 [judgeImeValue] 에 위임해 판정을 받는다 —
     * `SuppressEcho` 는 그대로 흡수(쓰기·통지·dispatch 0), `Reject` 는 경고 후
     * [resyncBufferToModel], `Dispatch` 는 [updateBuffer] 대입 + 명령 dispatch 뒤 buffer 가 모델
     * tail 과 어긋났으면([requiresResync]) [resyncBufferToModel], 아니면 관측 결과를
     * [expectedModel] 재기준선으로 남긴다.
     */
    fun onImeValueChange(newValue: TextFieldValue) {
        val oldValue = bufferValue
        val observation = observeModel()
        val verdict = judgeImeValue(oldValue, newValue, expectedEcho, expectedModel, observation)
        val mismatchesArmedToken = verdict !is ImeValueVerdict.SuppressEcho && expectedEcho != null
        if (BuildConfig.DEBUG) {
            val diff = computeImeTextDiff(oldValue.text, newValue.text)
            AndroidLogger.debug(
                TAG,
                "onImeValueChange: oldLen=${oldValue.text.length} newLen=${newValue.text.length} " +
                    "oldComposition=${compositionRangeLabel(oldValue.composition)} " +
                    "newComposition=${compositionRangeLabel(newValue.composition)} " +
                    "oldSelection=${oldValue.selection.start}-${oldValue.selection.end} " +
                    "selection=${newValue.selection.start}-${newValue.selection.end} " +
                    "diff=${diff.debugKind()} diffLen=${diff.debugLength()} " +
                    "verdict=${verdict.debugLabel()}"
            )
        }
        if (mismatchesArmedToken) {
            AndroidLogger.warning(
                TAG,
                "Expected echo mismatch: expectedLen=${expectedEcho?.length} " +
                    "arrivedLen=${newValue.text.length} composing=${newValue.composition != null}"
            )
        }
        when (verdict) {
            is ImeValueVerdict.SuppressEcho -> Unit
            is ImeValueVerdict.Reject -> {
                AndroidLogger.warning(
                    TAG,
                    "IME value rejected: reason=${verdict.reason} " +
                        "removedLen=${verdict.span.removedText.length} " +
                        "insertedLen=${verdict.span.insertedText.length} " +
                        "bufferLen=${oldValue.text.length}"
                )
                resyncBufferToModel(reason = "reject")
            }
            is ImeValueVerdict.Dispatch -> {
                updateBuffer(newValue)
                verdict.commands.forEach(dispatch)
                val after = observeModel()
                if (requiresResync(after, bufferValue.text)) {
                    resyncBufferToModel(after, reason = "stale-tail")
                } else {
                    expectedModel = after.toExpectation()
                }
            }
        }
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
            AndroidLogger.debug(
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
     * 전이 시 [notifyComposing] 자동 발화). staging 이 비어 있으면 무장하지 않는다. 마지막으로
     * [observeModel] 로 재기준선([expectedModel])을 남긴다 — Handle/Ctrl+Z·Y/tap/long-press 경로의
     * dispatch 는 coordinator 를 지나지 않으므로 이 지점에서 관측해야 한다.
     */
    fun resetBuffer() {
        val armed = closedComposingText?.takeIf { it.isNotEmpty() }
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(
                TAG,
                "resetBuffer: bufferLen=${bufferValue.text.length} " +
                    "composing=${bufferValue.composition != null} " +
                    "clears=${bufferValue.text.isNotEmpty()} arms=${armed != null}"
            )
        }
        updateBuffer(TextFieldValue(""))
        expectedEcho = armed
        expectedModel = observeModel().toExpectation()
    }

    /**
     * 조합 중 툴바 서식 변경 — 조합 중이면 조합 중인 글자에 [patch] 를 곧바로 입히고 `true`, 아니면 `false`.
     *
     * 조합 중인 글자를 선택된 텍스트처럼 다룬다(editor Spec §4.3.3.5). [compositionFormatLength] 가
     * 지금 버퍼 · 직전 재기준선 · 지금 관측으로 조합 구간 길이를 판정하고, 성립하면
     * [EditorCommand.ApplyTextFormatToPrecedingText] 를 [dispatch] 한 뒤 [observeModel] 로 재기준선을
     * 다시 잡는다. 서식 적용으로 문서 세대가 올라가므로, 재기준선을 다시 잡지 않으면 이어지는 조합
     * 갱신(제거 동반)이 "밖에서 바뀐 모델" 로 거부되어 조합이 깨진다. 판정이 직전 재기준선과 관측의
     * 일치를 요구하므로, 다시 잡는 재기준선이 전진시키는 것은 이 자기 dispatch 의 문서 세대뿐이다.
     *
     * buffer 는 쓰지 않는다 — 텍스트가 바뀌지 않으므로 [updateBuffer] 를 거치지 않고, 기대 에코 ·
     * staging 도 건드리지 않는다.
     *
     * `false` 를 받은 호출자는 서식 변경을 선택 범위 · 대기 서식 경로로 보낸다.
     *
     * @param patch 적용할 서식 패치 — 바꾼 필드 하나만 채운다.
     * @return 조합 구간에 적용했으면 `true`.
     */
    fun applyFormatToComposition(patch: TextFormatPatch): Boolean {
        val observation = observeModel()
        val length = compositionFormatLength(bufferValue, expectedModel, observation)
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(
                TAG,
                "applyFormatToComposition: applies=${length != null} length=${length ?: 0} " +
                    "composition=${compositionRangeLabel(bufferValue.composition)} " +
                    "bufferLen=${bufferValue.text.length} " +
                    "stale=${isExpectationStale(expectedModel, observation)} " +
                    "tailMismatch=${requiresResync(observation, bufferValue.text)}"
            )
        }
        if (length == null) return false
        dispatch(EditorCommand.ApplyTextFormatToPrecedingText(length, patch))
        expectedModel = observeModel().toExpectation()
        return true
    }

    /**
     * 텍스트 · 커서를 바꾸지 않는 명령(문단 정렬 · 줄 간격)을 [dispatch] 하고, dispatch 직전 재기준선이 지금
     * 관측과 맞았으면 dispatch 뒤 관측으로 재기준선을 다시 잡는다.
     *
     * 명령이 문서 세대를 올리므로 재기준선을 다시 잡지 않으면, 조합 중인 글자의 다음 갱신이나 확정된 글자의
     * IME 삭제처럼 제거를 동반한 다음 IME 값이 "밖에서 바뀐 모델" 로 거부된다([assessImeMappingHealth] ④).
     * 명령이 텍스트와 커서를 그대로 두므로 다시 잡는 재기준선이 전진시키는 것은 이 자기 dispatch 의 문서
     * 세대뿐이다([applyFormatToComposition] 과 같은 논리). 직전 재기준선이 이미 어긋나 있었으면(밖에서 모델이
     * 바뀐 상태) 재기준선을 건드리지 않는다 — 이 dispatch 가 다른 출처의 변경을 덮지 않게.
     *
     * buffer · 기대 에코 · staging 은 건드리지 않는다.
     *
     * @param command 텍스트 · 커서를 바꾸지 않는 명령.
     */
    fun dispatchTextNeutral(command: EditorCommand) {
        val fresh = !isExpectationStale(expectedModel, observeModel())
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(TAG, "dispatchTextNeutral: command=${command::class.simpleName} fresh=$fresh")
        }
        dispatch(command)
        if (fresh) expectedModel = observeModel().toExpectation()
    }

    /**
     * 조합 중인 글자의 모델 범위 — 커서 문단의 `[커서 − N, 커서)` 를 [Selection] 으로, 판정이 서지
     * 않으면 `null`.
     *
     * 화면이 이 범위 아래에 조합 구간 표지(밑줄)를 긋는다(editor Spec §32). "조합 중인 글자"는
     * [applyFormatToComposition] 이 서식을 입히는 글자와 같다 — 같은 판정 [compositionFormatLength]
     * (조합 구간이 버퍼 끝에 붙어 있고 · 직전 재기준선이 지금 관측과 같고 · 모델 커서 직전 텍스트가
     * 버퍼로 끝날 때만 N)을 쓴다. 판정이 서지 않으면(조합 없음 · 버퍼 중간 조합 · 밖에서 모델이 바뀜 ·
     * 커서 미해상) 표지를 그리지 않는 쪽으로 `null` 이다.
     *
     * 범위의 끝 커서는 판정에 쓴 **같은 관측**의 모델 커서다 — 화면이 collect 한 커서와 IME 버퍼가 한
     * 프레임 어긋나도 다른 글자를 가리키지 않게 하기 위함이다(어긋난 프레임에서는 범위가 화면 문서의
     * 문단 길이를 넘어 비거나 같은 글자를 가리킨다).
     *
     * 시작 offset 이 음수가 되면 `null` 이다. 판정 4번 조건은 버퍼의 마지막 [IME_PRECEDING_TEXT_WINDOW]
     * 자만 대조하므로, 그보다 긴 조합에서는 커서 앞 글자 수가 조합 길이보다 짧을 수 있다.
     *
     * 아무것도 쓰지 않는다 — 버퍼 · 재기준선 · 기대 에코 · staging 을 판정 입력으로 읽기만 한다.
     */
    fun composingRange(): Selection? {
        val observation = observeModel()
        val length = compositionFormatLength(bufferValue, expectedModel, observation) ?: return null
        val cursor = observation.cursor
        val start = cursor.charOffset - length
        if (start < 0) return null
        return Selection(
            anchor = Cursor(cursor.paragraphId, start),
            focus = cursor,
        )
    }

    /**
     * 모델 관측 재동기 — [onImeValueChange] 가 값을 거부했거나(`Reject`) 자기 dispatch 뒤 buffer
     * 가 모델 tail 과 어긋났을 때([requiresResync]) 호출된다.
     *
     * 대입 **전** [bufferValue] 의 text 를 [expectedEcho] 로 무장한 뒤 buffer 를 빈
     * [TextFieldValue] 로 [updateBuffer] 대입하고, 재기준선을 남긴다. "finalize+reset" 을
     * 한 함수로 합성한 것이므로 무장도 그 합성이 그대로 함의한다 —
     * 무장하지 않으면 재동기와 recomposition 사이 창에서 flush 된 배치 잔존물이 빈 버퍼 기준
     * 순수 삽입으로 dispatch 되어 원 증상과 같은 클래스의 stale 삽입이 재발한다. buffer 가 이미
     * 빈 상태였다면(armed == null) 무장하지 않는다.
     *
     * [observed] 가 주어지면 그 스냅샷을 재기준선으로 쓴다 — 호출자가 같은 프레임에서 이미
     * [observeModel] 을 호출해 둔 경우([onImeValueChange] 의 `Dispatch` 분기가 [requiresResync]
     * 판정에 쓴 `after`) 문서를 또 순회하지 않기 위함이다. 생략하면(`Reject` 분기처럼 아직 아무
     * 스냅샷도 없을 때) [observeModel] 을 새로 호출한다.
     *
     * @param reason 재동기 사유 — 실기기 로그 판별용("reject" / "stale-tail"). 사용자 입력 원문은
     *   싣지 않는다.
     */
    private fun resyncBufferToModel(observed: ImeModelObservation? = null, reason: String) {
        val armed = bufferValue.text.takeIf { it.isNotEmpty() }
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(
                TAG,
                "resyncBufferToModel: reason=$reason bufferLen=${bufferValue.text.length} " +
                    "composing=${bufferValue.composition != null} arms=${armed != null}"
            )
        }
        updateBuffer(TextFieldValue(""))
        expectedEcho = armed
        expectedModel = (observed ?: observeModel()).toExpectation()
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

/** [ImeValueVerdict] 종류의 로그 표기 — `Reject` 는 사유를 함께 싣는다. */
private fun ImeValueVerdict.debugLabel(): String = when (this) {
    ImeValueVerdict.SuppressEcho -> "SuppressEcho"
    is ImeValueVerdict.Reject -> "Reject:$reason"
    is ImeValueVerdict.Dispatch -> "Dispatch"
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
