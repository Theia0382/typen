package com.starpiece.docunote.presentation.compose.util

import androidx.compose.ui.text.input.TextFieldValue
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.EditorCommand

/**
 * [ImeInputCoordinator] 가 라우팅만 담당할 수 있도록 판정을 전담하는 순수 함수 모음.
 *
 * [computeImeTextDiff] 가 변경 영역의 사상(diff → [EditorCommand])을 소유한다면, 본 파일은 그
 * 위에서 네 갈래 판정을 소유한다 — (1) IME 가 앱 발 프로그래밍적 버퍼 비움을 그대로
 * 되돌려보내는 "기대 에코" 인가([isExpectedEcho]), (2) 그 값이 모델에 안전하게 사상될 수 있는
 * "건전" 한 편집인가([assessImeMappingHealth]), (3) 직전 자기 dispatch 뒤 버퍼가 모델 tail 과
 * 어긋나 재동기해야 하는가([requiresResync]), (4) 지금 조합 중인 글자에 툴바 서식을 곧바로 입힐 수
 * 있는가 — 그렇다면 그 글자 수는 몇인가([compositionFormatLength]). [judgeImeValue] 는 (1)~(2)를
 * 합성해 coordinator 가 그대로 실행할 수 있는 [ImeValueVerdict] 하나로 접는다. 기대 상태와 관측의
 * 대조식은 [isExpectationStale] 하나로, (2) 와 (4) 가 함께 쓴다.
 *
 * 전부 무상태 순수 함수다 — [TextFieldValue]/[Cursor] 는 순수 값 타입이라 Compose 런타임
 * 없이 단위 테스트가 가능하다.
 *
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec">Editor spec §25.2 / §25.3</a>
 */

/**
 * coordinator 의 `updateBuffer` 호출 시점(사용 시점)에 동기로 읽은 모델 스냅샷.
 *
 * @property cursor 관측 시점의 모델 커서.
 * @property documentVersion 관측 시점의 모델 문서 버전.
 * @property textBeforeCursor 커서가 속한 문단 안에서 커서 직전 최대 [windowChars] 자
 *   ([com.starpiece.docunote.domain.editor.CursorPrecedingText.textBefore] 산출). 문단 선두면
 *   `""`, 커서가 해상되지 않으면 `null` — 어댑터는 이 두 상태를 `?: ""` 로 축소하지 않는다.
 *   흡수 처분(재동기)은 두 경우가 같아도, 거부 사유가 갈려야 [ImeRejectReason.WINDOW_EXCEEDED]
 *   류의 실기기 로그와 "커서 해상 실패"를 구분할 수 있다.
 * @property windowChars 어댑터가 [textBeforeCursor] 조회에 실제로 사용한 창 크기.
 *   [assessImeMappingHealth] 가 이 값을 [IME_PRECEDING_TEXT_WINDOW] 와 대조해 상한을 자기
 *   계약으로 집행한다.
 */
internal data class ImeModelObservation(
    val cursor: Cursor,
    val documentVersion: Long,
    val textBeforeCursor: String?,
    val windowChars: Int,
)

/**
 * 직전 자기 dispatch(또는 reset/resync) 직후 기록한 기대 모델 상태 — 다음 IME 값이 도착했을 때
 * 모델이 그 사이 밖에서 바뀌지 않았는지 대조하는 재기준선이다.
 *
 * @property cursor 재기준선 시점의 모델 커서.
 * @property documentVersion 재기준선 시점의 모델 문서 버전.
 */
internal data class ImeModelExpectation(
    val cursor: Cursor,
    val documentVersion: Long,
)

/** [ImeModelObservation] 을 그대로 다음 재기준선([ImeModelExpectation])으로 승격한다. */
internal fun ImeModelObservation.toExpectation(): ImeModelExpectation =
    ImeModelExpectation(cursor = cursor, documentVersion = documentVersion)

/**
 * [oldValue]→[newValue] 전이가 직전 앱 발 프로그래밍적 버퍼 비움을 IME 가 그대로 되돌려보낸
 * "기대 에코"인지 판정한다.
 *
 * 결합 술어: [expectedEcho] 토큰이 살아 있고([expectedEcho] != null) · [oldValue] 가 reset 직후
 * 빈 상태이고 · [newValue] 가 조합을 마치고 닫힌 상태([TextFieldValue.composition] == null)이며
 * · [newValue] 의 text 가 정확히 무장된 텍스트와 같을 때 참이다. `oldValue.text.isEmpty()` 항은
 * 토큰이 비널이라는 사실이 이미 "reset 뒤 대입 없음"을 함의하므로 논리적으로는 잉여이지만,
 * 결합 술어를 코드로 그대로 옮기는 방어 항으로 유지한다.
 */
internal fun isExpectedEcho(
    oldValue: TextFieldValue,
    newValue: TextFieldValue,
    expectedEcho: String?,
): Boolean =
    expectedEcho != null &&
        oldValue.text.isEmpty() &&
        newValue.composition == null &&
        newValue.text == expectedEcho

/** [assessImeMappingHealth] 가 [ImeEditSpan] 을 모델에 안전하게 사상할 수 없다고 판정한 사유. */
internal enum class ImeRejectReason {
    /** 편집이 버퍼 끝이 아닌 중간에서 일어났다 — [ImeEditSpan.suffixLength] != 0. */
    MID_BUFFER_EDIT,

    /** 제거를 동반한 편집인데, 버퍼가 관측하지 못한 사이 모델이 밖에서 바뀌었다. */
    OUT_OF_BAND_REMOVAL,

    /** 제거된 문자열이 모델 커서 직전 텍스트의 접미와 일치하지 않는다. */
    PRECEDING_TEXT_MISMATCH,

    /** 제거 길이 또는 조회 창이 [IME_PRECEDING_TEXT_WINDOW] 상한을 넘었다. */
    WINDOW_EXCEEDED,

    /** 모델 커서가 속한 문단을 해상하지 못해 [ImeModelObservation.textBeforeCursor] 가 null. */
    CURSOR_UNRESOLVED,
}

/**
 * 문단 지역 커서 직전 텍스트 조회의 상한 — 이 이상의 제거는 매핑을 거부한다.
 *
 * 한글 IME 의 자연 제거 폭(1~3 — [ImeTextDiff] KDoc)과 Gboard 형 단어 삭제 제스처(~10여 자)를
 * 여유 있게 덮고, 문단 전체를 조회 대상으로 삼는 것을 피하는 값이다. 초과 제거는 거부(1회
 * 유실)로 안전 측에 둔다 — 손상(모델을 잘못된 위치에 사상)보다 유실이 낫다.
 *
 * 상한의 집행자는 [assessImeMappingHealth] 자신이다 — 호출자가 같은 상수로 조회했다는
 * 무검증 합의에 기대지 않도록, 이 함수가 [ImeModelObservation.windowChars] 와
 * [ImeEditSpan.removedText] 의 길이를 직접 이 상수와 대조한다.
 */
internal const val IME_PRECEDING_TEXT_WINDOW = 64

/**
 * [span] 이 [observation]/[expectation] 이 기술하는 모델 위에 안전하게 사상될 수 있는지
 * 판정한다. 안전하면 `null`(건전), 아니면 거부 사유를 반환한다.
 *
 * # 판정 순서
 * 1. 항등(제거·삽입 모두 빈 문자열)이면 `null` — 편집 자체가 없다.
 * 2. [ImeEditSpan.suffixLength] != 0 이면 [ImeRejectReason.MID_BUFFER_EDIT] — 삭제·삽입·치환
 *    어느 축이든 버퍼 접미가 아닌 편집은 커서 위치 사상이 불건전하다.
 * 3. 제거가 있을 때의 입력 자격 검사 — [observation]의 [ImeModelObservation.windowChars] 가
 *    [IME_PRECEDING_TEXT_WINDOW] 미만이거나 제거 길이가 그 상한을 넘으면
 *    [ImeRejectReason.WINDOW_EXCEEDED]; [ImeModelObservation.textBeforeCursor] 가 `null` 이면
 *    [ImeRejectReason.CURSOR_UNRESOLVED].
 * 4. 이어서 [expectation] 이 있고 커서 또는 문서 버전이 [observation] 과 다르면
 *    [ImeRejectReason.OUT_OF_BAND_REMOVAL](버퍼가 보지 못한 모델 위의 제거는 문자가
 *    우연히 일치해도 거부한다), 아니면 [ImeModelObservation.textBeforeCursor] 가 제거된
 *    문자열로 끝나지 않으면 [ImeRejectReason.PRECEDING_TEXT_MISMATCH](문단 지역 창이 제거
 *    길이보다 짧으면 자연히 실패하므로 문단 선두는 fail-closed 다).
 * 5. 순수 삽입(제거 없음)은 [expectation] 과 무관하게 `null` — 모델 커서가 진실이고 삽입은
 *    그 자리에 착지한다.
 */
internal fun assessImeMappingHealth(
    span: ImeEditSpan,
    expectation: ImeModelExpectation?,
    observation: ImeModelObservation,
): ImeRejectReason? {
    if (span.removedText.isEmpty() && span.insertedText.isEmpty()) return null // ①

    if (span.suffixLength != 0) return ImeRejectReason.MID_BUFFER_EDIT // ②

    if (span.removedText.isEmpty()) return null // ⑤ 순수 삽입 — 기대 불일치와 무관하게 건전

    // ③ 제거 동반 편집의 입력 자격 검사 — 상한의 집행자는 이 함수 자신이다.
    if (observation.windowChars < IME_PRECEDING_TEXT_WINDOW ||
        span.removedText.length > IME_PRECEDING_TEXT_WINDOW
    ) {
        return ImeRejectReason.WINDOW_EXCEEDED
    }
    val textBeforeCursor = observation.textBeforeCursor
        ?: return ImeRejectReason.CURSOR_UNRESOLVED

    // ④ 밖에서 바뀐 모델 위의 제거는 거부 — 그 외에는 접미 일치 검사. 대조식은 isExpectationStale.
    return if (isExpectationStale(expectation, observation)) {
        ImeRejectReason.OUT_OF_BAND_REMOVAL
    } else if (!textBeforeCursor.endsWith(span.removedText)) {
        ImeRejectReason.PRECEDING_TEXT_MISMATCH
    } else {
        null
    }
}

/**
 * 직전 재기준선([expectation])이 지금 관측([observation])과 어긋났는가 — 버퍼가 보지 못한 사이 모델이
 * 밖에서 바뀌었다는 신호다.
 *
 * 커서는 [Cursor.samePositionAs](affinity 무감 — 같은 논리 위치에서의 affinity 변화, 예: caret 이동
 * 없는 Up/Down clamp 재캡처는 어긋남으로 세지 않는다), 문서 세대는 값 동일로 대조한다. 기대 상태가
 * 아직 없으면(`null`) 대조를 면제해 `false` 다.
 *
 * [assessImeMappingHealth] ④(제거 동반 편집의 `OUT_OF_BAND_REMOVAL`)와 [compositionFormatLength] 3번
 * 조건이 같은 식을 쓴다 — 사본을 두지 않는다.
 */
internal fun isExpectationStale(
    expectation: ImeModelExpectation?,
    observation: ImeModelObservation,
): Boolean = expectation != null &&
    (
        !expectation.cursor.samePositionAs(observation.cursor) ||
            expectation.documentVersion != observation.documentVersion
    )

/**
 * 지금 조합 중인 글자에 툴바 서식을 곧바로 입힐 수 있으면 그 글자 수(조합 구간 길이), 아니면 `null`.
 *
 * 조합 중(IME 가 아직 확정하지 않은 글자가 있는 상태)에 서식을 바꾸면 그 조합 중인 글자를 선택된
 * 텍스트처럼 다뤄 서식을 바로 입힌다(editor Spec §4.3.3.5). 그 글자들은 모델에서 커서 바로 앞
 * N자이며, 다음 조건이 전부 성립할 때만 그렇다고 판정한다.
 *
 * 1. [bufferValue] 에 조합 구간이 있다(`composition != null`).
 * 2. 조합 구간이 버퍼 **끝**에 붙어 있고 길이가 1 이상이다 — 버퍼 끝이 모델 커서 자리이므로 그래야
 *    조합 구간이 "커서 앞 N자" 다.
 * 3. 직전 재기준선이 지금 관측과 같다([isExpectationStale] 가 `false`). 밖에서 커서가 옮겨진 뒤
 *    옮긴 자리의 직전 텍스트가 우연히 버퍼로 끝나는 국면을 거른다 — 이 판정 뒤 coordinator 가
 *    재기준선을 다시 잡으므로, 대조 없이 진행하면 그 이동을 덮어 다음 조합 갱신의 제거가 엉뚱한
 *    자리에 사상된다(ADR-0085 의 "기대 불일치 + 제거 = 거부" 우회).
 * 4. 모델 커서 직전 텍스트가 버퍼 text 로 끝난다 — [requiresResync] 가 `false`(버퍼가 모델 tail 과
 *    정합). 관측 창 미달 · 커서 미해상도 여기서 걸러진다.
 *
 * 하나라도 어기면 `null` — 호출자는 대기 서식 · 선택 범위 경로로 떨어진다(안전 측).
 *
 * @param bufferValue coordinator 의 현재 IME 버퍼.
 * @param expectation 직전 재기준선. `null` 이면 3번 대조 면제.
 * @param observation 지금 관측한 모델 스냅샷.
 * @return 조합 구간 길이, 또는 `null`.
 */
internal fun compositionFormatLength(
    bufferValue: TextFieldValue,
    expectation: ImeModelExpectation?,
    observation: ImeModelObservation,
): Int? {
    val composition = bufferValue.composition ?: return null
    if (composition.max != bufferValue.text.length || composition.length < 1) return null
    if (isExpectationStale(expectation, observation)) return null
    if (requiresResync(observation, bufferValue.text)) return null
    return composition.length
}

/**
 * 자기 dispatch 직후 coordinator 버퍼가 모델과 어긋났는가 — 모델 커서 직전 텍스트가 버퍼
 * 텍스트로 끝나지 않으면 버퍼는 stale 이므로 재동기(coordinator 의 버퍼 비움 + 재기준선)가
 * 필요하다(editor Spec §25.3).
 *
 * 순수 술어로 두어 판정 SSoT 이 [ImeBufferGuards] 한 파일에 남고, coordinator 쪽에 조건문으로
 * 흩어지지 않는다.
 *
 * - 버퍼는 창([IME_PRECEDING_TEXT_WINDOW])보다 길 수 있으므로 버퍼의 **마지막 창 길이** 만
 *   대조한다 — 정규화 없이 전체 버퍼를 접미로 요구하면 창 초과 순간부터 매 타건 재동기가
 *   발화한다.
 * - 창 적정성의 **집행자는 술어 자신**이다 — 관측 창이 상한 미만이면(`windowChars <
 *   IME_PRECEDING_TEXT_WINDOW`) 관측 계약 위반으로 보고 재동기한다(fail-closed). 같은 파일
 *   [assessImeMappingHealth] ③ 과 동일 규율이며, 호출자가 같은 상수로 조회했다는 무검증 합의에
 *   기대지 않는다.
 * - [ImeModelObservation.textBeforeCursor] 가 `null`(커서 미해상)이면 fail-closed 로 재동기한다.
 * - 빈 버퍼는 항등(`endsWith("")`)이라 재동기하지 않는다 — 빈 버퍼의 재동기는 재기준선 갱신
 *   외에 효과가 없고 그 갱신은 호출부의 else 갈래가 수행한다.
 */
internal fun requiresResync(after: ImeModelObservation, bufferText: String): Boolean {
    if (bufferText.isEmpty()) return false
    if (after.windowChars < IME_PRECEDING_TEXT_WINDOW) return true
    val tail = after.textBeforeCursor ?: return true
    return !tail.endsWith(bufferText.takeLast(IME_PRECEDING_TEXT_WINDOW))
}

/**
 * [ImeInputCoordinator.onImeValueChange] 가 실행해야 할 결과를 표현하는 합성 판정.
 *
 * - [SuppressEcho]: [isExpectedEcho] 가 참 — dispatch·버퍼 대입·통지 모두 0.
 * - [Reject]: [assessImeMappingHealth] 가 거부 사유를 반환 — dispatch 0, 빈 값 재동기.
 * - [Dispatch]: 건전한 편집 — [commands] 를 그대로 dispatch 한다.
 */
internal sealed interface ImeValueVerdict {
    data object SuppressEcho : ImeValueVerdict

    data class Reject(val reason: ImeRejectReason, val span: ImeEditSpan) : ImeValueVerdict

    data class Dispatch(val span: ImeEditSpan, val commands: List<EditorCommand>) : ImeValueVerdict
}

/**
 * [oldValue]→[newValue] 전이에 대해 [isExpectedEcho] → [computeImeEditSpan] →
 * [assessImeMappingHealth] 순서로 판정을 합성해 [ImeValueVerdict] 하나로 접는다.
 *
 * [isExpectedEcho] 가 참이면 [computeImeEditSpan]/[assessImeMappingHealth] 를 아예 실행하지
 * 않고 [ImeValueVerdict.SuppressEcho] 로 즉시 종결한다 — 에코 값은 정의상 `oldValue.text`
 * 가 빈 버퍼 기준의 순수 삽입이라 건전성 판정을 돌려도 항상 건전(`null`)하므로, 에코와
 * 건전성 판정은 직교(둘 중 하나가 다른 하나의 결과를 바꾸지 않는다)한다.
 */
internal fun judgeImeValue(
    oldValue: TextFieldValue,
    newValue: TextFieldValue,
    expectedEcho: String?,
    expectation: ImeModelExpectation?,
    observation: ImeModelObservation,
): ImeValueVerdict {
    if (isExpectedEcho(oldValue, newValue, expectedEcho)) return ImeValueVerdict.SuppressEcho

    val span = computeImeEditSpan(oldValue.text, newValue.text)
    val rejectReason = assessImeMappingHealth(span, expectation, observation)
    return if (rejectReason != null) {
        ImeValueVerdict.Reject(rejectReason, span)
    } else {
        ImeValueVerdict.Dispatch(span, span.toImeTextDiff().toEditorCommands())
    }
}
