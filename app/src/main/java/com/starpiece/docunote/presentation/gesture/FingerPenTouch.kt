package com.starpiece.docunote.presentation.gesture

/**
 * 손가락 펜 켬의 손가락 입력 판정 — 잉크 · 점 · tap · long-press 를 시간과 움직인 거리로 가른다.
 *
 * 손가락 펜이 켜지면 손가락은 펜이다. 다만 텍스트 · element 조작의 표면은 손가락뿐이라, 그리지 않은 짧은 누르기만은 손가락
 * 조작으로 돌려준다. 첫 down 에서 잉크를 바로 그리고(그리기를 늦추지 않는다), 이 판정이 tap · long-press 로 나면 그리던 것을
 * 거두고 엔진의 손가락 규칙(의도 미확정 대기의 손 뗌 · 타임아웃)으로 넘긴다. 판정 규칙은 이 object 하나다 — 어댑터의 그리기
 * 경로가 프레임 · deadline 마다 [classify] 를 부르고 결과를 실행한다.
 *
 * 판정은 첫 down 위치 · 시각 기준이며 위에서부터 첫 매칭이다:
 *
 * | 조건 | 판정 |
 * |---|---|
 * | 첫 down 위치에서 touch slop 을 넘은 적이 있음 | [Verdict.INK] |
 * | 손 뗌 ∧ 경과 ≤ [TAP_MAX_MILLIS] | [Verdict.TAP] |
 * | 손 뗌 (그 밖) | [Verdict.DOT] |
 * | 경과 ≥ 기기 long-press 시간 | [Verdict.LONG_PRESS] |
 * | 그 밖 | [Verdict.PENDING] |
 *
 * 한 번 [Verdict.PENDING] 이 아닌 판정이 나면 그 gesture 의 판정은 끝난다 — 호출자가 더 부르지 않는다. 거리 기준은 엔진의
 * 의도 미확정 대기 · 그리기 시작 창과 같은 [movedBeyondSlop] 이다. 기기 long-press 시간이 [TAP_MAX_MILLIS] 이하로 설정돼
 * 있으면 정지 hold 는 손을 떼기 전에 long-press 가 된다(기기 설정이 먼저다).
 *
 * 그리기 시작 창([DrawingYieldWindow])은 이 판정보다 먼저 본다 — 창 안에 닿은 두 번째 손가락은 판정과 무관하게 viewport 조작
 * 으로 넘어간다.
 */
object FingerPenTouch {

    /** 손가락 펜 켬의 손가락이 slop 안에서 이 시간(ms) 이하로 떼면 tap 이다. */
    const val TAP_MAX_MILLIS: Long = 150L

    /** 손가락 펜 켬의 손가락 입력 판정 결과. */
    enum class Verdict {
        /** 아직 정해지지 않음 — 잉크를 그리며 다음 프레임 · deadline 을 기다린다. */
        PENDING,

        /** 그리기 — slop 을 넘게 움직였다. 판정을 끝내고 그리기를 잇는다. */
        INK,

        /** 점 — slop 안에서 tap 한도보다 길게 눌렀다 뗐다. 그리던 점을 확정한다. */
        DOT,

        /** tap — slop 안에서 tap 한도 이내에 뗐다. 그리던 것을 거두고 엔진의 손 뗌으로 넘긴다. */
        TAP,

        /** long-press — slop 안에서 기기 long-press 시간에 이르렀다. 그리던 것을 거두고 엔진의 타임아웃으로 넘긴다. */
        LONG_PRESS
    }

    /**
     * 이 프레임(또는 long-press deadline)의 판정.
     *
     * @param elapsedMillis 첫 down 뒤 경과(ms) — 같은 프레임이면 0
     * @param movedBeyondSlop 첫 down 위치에서 slop 을 넘은 적이 있는지 — 호출자가 [movedBeyondSlop] 으로 누적한다(한 번 넘으면
     *   제자리로 돌아와도 참)
     * @param released 이 프레임에 손을 뗐는지
     * @param longPressMillis long-press 시간(ms) — 기기 값(`ViewConfiguration.longPressTimeoutMillis`)
     * @return 판정. 표는 object KDoc
     */
    fun classify(
        elapsedMillis: Long,
        movedBeyondSlop: Boolean,
        released: Boolean,
        longPressMillis: Long
    ): Verdict = when {
        movedBeyondSlop -> Verdict.INK
        released && elapsedMillis <= TAP_MAX_MILLIS -> Verdict.TAP
        released -> Verdict.DOT
        elapsedMillis >= longPressMillis -> Verdict.LONG_PRESS
        else -> Verdict.PENDING
    }

    /**
     * 손가락 펜 켬의 손가락 down 이 판정 없이 엔진 경로로 가는지 — 텍스트 선택 핸들, 선택된 element(핸들 · 본체), 올가미 묶음
     * 경계 위(묶음 hit 는 올가미 모드에서만 생긴다).
     *
     * 화면 위 명시 조작물(핸들)과 방금 고른 element 는 그리기가 아니라 조작 의도다. 이 down 은 손가락 펜 꺼짐 손가락과 같이
     * 엔진의 의도 미확정 대기로 가고, 잉크가 아니므로 텍스트 선택을 접지 않는다. 미선택 element 위는 잉크다(그림 위 주석).
     *
     * @param hit down 시점 hit
     * @return 엔진 경로로 가면 `true`
     */
    fun routesToEngine(hit: HitTarget): Boolean = when (hit) {
        is HitTarget.SelectionHandle, is HitTarget.Bundle -> true
        is HitTarget.Element -> hit.selected
        HitTarget.Text, HitTarget.TextWithElementSelected, HitTarget.Empty -> false
    }
}
