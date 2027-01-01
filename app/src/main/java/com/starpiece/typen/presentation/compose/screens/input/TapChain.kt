package com.starpiece.typen.presentation.compose.screens.input

import com.starpiece.typen.document.Px
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.domain.editor.TextSelectionUnit
import com.starpiece.typen.presentation.gesture.GestureAction

/**
 * tap 사슬([TapChain]) 산출의 기준이 되는 한 tap 의 up 시각·위치.
 *
 * @property uptimeMillis 이 tap 의 up 이벤트 가상 시각(ms).
 * @property pos 이 tap 의 up 화면 px 위치 — 다음 down 과의 거리(slop) 판정 기준점.
 * @property basis 이 tap 이 위치를 해석한 문서 — 사슬의 다음 tap 이 같은 문서로 위치를 해석하도록 [TapChain] 에 넘긴다.
 */
internal data class TapNote(val uptimeMillis: Long, val pos: PointPx, val basis: Document? = null)

/**
 * 완결된 tap 사슬 — 다음 down 이 이 사슬을 잇는지(더블탭·트리플탭 escalation) 판정하는
 * [nextTapCount] 의 입력. 사슬 상태 기계·절단 조건은 gesture Spec §10 · ADR-0116 이 규정한다.
 *
 * @property count 이 사슬이 지금까지 누적한 탭 횟수([MAX_TAP_COUNT] 상한).
 * @property upUptimeMillis 사슬의 마지막 tap 의 up 가상 시각(ms).
 * @property upPos 사슬의 마지막 tap 의 up 화면 px 위치.
 * @property basis 사슬 첫 tap 이 위치를 해석한 문서 — 다중 tap 은 이 문서로 위치를 해석한다(첫 tap 이 편집형 칸을 확정해
 *   두 tap 사이에 레이아웃이 바뀌어도 사슬 전체가 첫 tap 때 화면에 그려진 글자를 가리킨다). `null` 이면 다중 tap 이 그 시점
 *   문서를 잡는다.
 */
internal data class TapChain(val count: Int, val upUptimeMillis: Long, val upPos: PointPx, val basis: Document? = null)

/** 더블탭·트리플탭 escalation 이 인정하는 탭 사슬의 최대 누적 횟수 — 4번째 이후는 문단 유지. */
internal const val MAX_TAP_COUNT = 3

/**
 * 더블탭 escalation 의 거리 판정 상수(dp) — Compose `ViewConfiguration` 에 대응 API 가 없어
 * 본 어댑터가 고유 상수로 둔다(Android View `ViewConfiguration.getDoubleTapSlop()` 관례 값,
 * gesture Spec §10 · ADR-0116). 어댑터가 `pointerInput` 스코프의 `Density` 로 1회 px 환산해
 * [nextTapCount] 에 공급한다.
 */
internal const val DOUBLE_TAP_SLOP_DP = 100f

/**
 * 다음 down 이 [chain] 을 잇는지(더블탭·트리플탭 escalation) 판정하는 순수 함수(gesture Spec §10
 * · ADR-0116).
 *
 * 창 `[minIntervalMillis, maxIntervalMillis]`(직전 tap 의 up 부터 이 down 까지) 안이고, 거리가
 * [slopPx] 이내(둘째 tap 지점 기준 — [chain] 이 매 tap 마다 갱신되므로 자연히 "직전 tap 대비"가
 * 된다)면 사슬을 이어 `min(chain.count + 1, `[MAX_TAP_COUNT]`)`, 그 밖(사슬 없음·창 밖·slop 밖)이면
 * `1`(새 사슬 시작)을 반환한다.
 *
 * `internal` — [TextMultiTapPolicyTest] 가 직접 호출해 순수 판정을 검증한다.
 *
 * @param chain 직전 tap 이 남긴 사슬. `null` 이면 이 down 은 무조건 새 사슬(`1`)이다.
 * @param downUptimeMillis 이 down 의 가상 시각(ms).
 * @param downPos 이 down 의 화면 px 위치.
 * @param minIntervalMillis 사슬을 잇는 최소 간격(ms) — `ViewConfiguration.doubleTapMinTimeMillis`.
 * @param maxIntervalMillis 사슬을 잇는 최대 간격(ms) — `ViewConfiguration.doubleTapTimeoutMillis`.
 * @param slopPx 사슬을 잇는 최대 거리(화면 px, 어댑터가 [DOUBLE_TAP_SLOP_DP] 를 dp→px 로 환산).
 * @return 이 down 이 속하는 사슬의 누적 탭 횟수.
 */
internal fun nextTapCount(
    chain: TapChain?,
    downUptimeMillis: Long,
    downPos: PointPx,
    minIntervalMillis: Long,
    maxIntervalMillis: Long,
    slopPx: Px
): Int {
    if (chain == null) return 1
    val elapsed = downUptimeMillis - chain.upUptimeMillis
    if (elapsed < minIntervalMillis || elapsed > maxIntervalMillis) return 1
    if (downPos.distanceTo(chain.upPos).value > slopPx.value) return 1
    return minOf(chain.count + 1, MAX_TAP_COUNT)
}

/**
 * 탭 횟수 → 지점 기반 선택 범위 단위 사상의 단일 위치(editor Spec §24.10 · ADR-0116) — 2 번째
 * 탭은 문장, 3 번째(이상) 탭은 문단. [MAX_TAP_COUNT] 가 누적을 3 에서 상한하므로 4 번째 이후
 * 탭도 자연히 문단을 유지한다.
 *
 * `count == 1`(단일 tap)은 이 함수의 대상이 아니다 — 어댑터는 `tapCount ≥ 2` 인 down/up 에서만
 * [GestureAction.TextMultiTap] 을 산출하므로 이 함수는 그 분기에서만 호출된다.
 */
internal fun textMultiTapUnit(count: Int): TextSelectionUnit = when (count) {
    2 -> TextSelectionUnit.Sentence
    else -> TextSelectionUnit.Paragraph
}
