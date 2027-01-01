package com.starpiece.typen.presentation.gesture

import com.starpiece.typen.document.Px
import com.starpiece.typen.viewport.PointPx

/**
 * [pos] 가 [anchor] 에서 slop([touchSlopPx])을 넘었는지 — 유클리드 거리가 slop 보다 크면 넘었다(거리 = slop 은 넘지 않음).
 *
 * 첫 down(또는 잔여 대기 기준점)에서 touch slop 을 넘어 움직였는지의 규칙은 이 함수 하나다 — 엔진의 의도 미확정 대기 · 잔여
 * 대기 이동 판정과 그리기 경로의 시작 창이 함께 부른다.
 */
internal fun movedBeyondSlop(pos: PointPx, anchor: PointPx, touchSlopPx: Px): Boolean =
    pos.distanceTo(anchor).value > touchSlopPx.value

/**
 * 손가락 그리기(손가락-펜 손글씨 · 손가락 지우개 · 손가락 도형 · 손가락 올가미)의 **시작 창** — 두 번째 손가락을 viewport 조작으로
 * 넘길지 가른다.
 *
 * 첫 손가락이 닿은 순간에는 두 손가락 확대 · 이동인지 그리기인지 알 수 없다(첫 down 프레임은 포인터 하나다). 그래서 첫 down 뒤
 * [WINDOW_MILLIS] 이내이고 그 손가락이 첫 down 위치에서 slop 을 넘지 않은 동안을 "두 손가락을 함께 댐" 으로 본다 — 이 창 안에
 * 닿은 두 번째 손가락만 그리기를 거두고 viewport 조작으로 이어진다. 창이 닫힌 뒤 닿은 손가락은 그리던 조작을 빼앗지 않도록
 * 그리기 경로가 무시한다(두 손가락 판정의 셈에는 들지만 양보하지 않는다).
 *
 * 손가락 지우개(손가락 펜 켬)는 손가락 판정([FingerPenTouch])이 잉크 · 점으로 날 때까지 지우기를 미룬다 — 이 창이 닫히는 것만으로는
 * 재생하지 않고, 창 안에서 두 번째 손가락이 닿으면 아무것도 지우지 않는다(규칙의 정본은 gesture Spec §9.2).
 *
 * 올가미는 잉크를 남기지 않아 시간만 본다([isOpenForLasso]) — 첫 손가락이 창 안에서 slop 을 넘어 올가미를 그리기 시작했어도
 * 두 번째 손가락이 오면 진행 올가미를 거두고 viewport 로 넘긴다(그리던 것을 빼앗아도 잃는 것이 없다).
 *
 * 창은 한 번 닫히면 그 gesture 에서 다시 열리지 않는다 — 호출자가 프레임마다 [isOpen] · [isOpenForLasso] 를 누적 논리곱으로
 * 붙든다(slop 을 넘었다가 제자리로 돌아와도 닫힌 채다).
 */
object DrawingYieldWindow {

    /** 시작 창의 시간 한도 — 첫 down 뒤 이 시간(ms) 이내까지 창이 열려 있다. */
    const val WINDOW_MILLIS: Long = 100L

    /**
     * 이 프레임에서 시작 창이 열려 있는지.
     *
     * @param elapsedMillis 첫 down 뒤 경과 시간(ms) — 같은 프레임이면 0
     * @param downPos 첫 down 위치(화면 px)
     * @param pos 그리는 손가락의 이 프레임 위치(화면 px)
     * @param touchSlopPx touch slop(화면 px)
     * @return [elapsedMillis] 가 [WINDOW_MILLIS] 이하이고 [pos] 가 [downPos] 에서 slop 을 넘지 않았으면 `true`
     */
    fun isOpen(elapsedMillis: Long, downPos: PointPx, pos: PointPx, touchSlopPx: Px): Boolean =
        isOpenForLasso(elapsedMillis) && !movedBeyondSlop(pos, downPos, touchSlopPx)

    /**
     * 이 프레임에서 올가미 경로의 시작 창이 열려 있는지 — 시간만 본다.
     *
     * @param elapsedMillis 첫 down 뒤 경과 시간(ms) — 같은 프레임이면 0
     * @return [elapsedMillis] 가 [WINDOW_MILLIS] 이하면 `true`
     */
    fun isOpenForLasso(elapsedMillis: Long): Boolean = elapsedMillis <= WINDOW_MILLIS
}
