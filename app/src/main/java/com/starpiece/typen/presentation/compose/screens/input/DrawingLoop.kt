package com.starpiece.typen.presentation.compose.screens.input

import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToUp
import com.starpiece.typen.BuildConfig
import com.starpiece.typen.domain.layout.model.PointPx
import com.starpiece.typen.platform.logging.android.AndroidLogger
import com.starpiece.typen.presentation.compose.util.isSystemPointerCancel
import com.starpiece.typen.presentation.gesture.DrawingYieldWindow
import com.starpiece.typen.presentation.gesture.FingerPenTouch
import com.starpiece.typen.presentation.gesture.GestureState
import com.starpiece.typen.presentation.gesture.movedBeyondSlop
import com.starpiece.typen.presentation.rendering.PageLocalHit

/**
 * 그리기 한 종류의 실행 — 펜 · 지우개 · 도형 · 올가미. 이벤트를 받고 어느 끝인지 정하는 일은 [runDrawing] 이 하고, 처리기는 정해진
 * 결과만 받는다.
 *
 * [start] 를 부른 그리기는 [release] · [longPress] · [withdraw] · [yielding] · [cancel] 가운데 하나로 끝나고, 마지막에 언제나 [ended] 가
 * 온다. 진행 상태는 [start] 에서 새로 만든다 — 처리기 하나를 여러 gesture 가 이어 쓴다.
 */
internal interface DrawingHandler {
    val log: DrawingLogText

    /** slop 을 넘은 이동도 시작 창을 닫는가. 잉크를 남기는 그리기는 `true`, 거둬도 잃는 것이 없는 올가미는 `false`(시간만 본다). */
    val moveClosesWindow: Boolean get() = true

    /** 시작하지 못한 down 을 언제 처분하는가. */
    val outsideStart: OutsideStart get() = OutsideStart.Settle

    /** 손가락 판정이 tap 이면 엔진에 넘기는가. `false` 면 [release] 로 온다. */
    val tapGoesToEngine: Boolean get() = true

    /**
     * @param hit 시작점 — 그 페이지가 이 그리기의 소유 페이지다.
     * @param undecided 손가락 판정을 기다리는 중인가. `true` 면 이 그리기가 tap · long-press 로 거둬질 수 있다.
     */
    fun start(hit: PageLocalHit, sample: DrawingSample, undecided: Boolean)

    fun move(sample: DrawingSample)

    /** 손가락 판정이 잉크로 난 프레임에 한 번. 같은 프레임의 [move] 나 [release] 보다 먼저 온다. */
    fun inkDecided(sample: DrawingSample) = Unit

    /** @param verdict 손가락 판정. 판정하지 않는 그리기면 null. */
    fun release(sample: DrawingSample, verdict: FingerPenTouch.Verdict?)

    /** 손가락 판정이 long-press 로 났다. 그리던 것을 거두고, gesture 의 나머지를 어떻게 할지 돌려준다. */
    fun longPress(): LongPressEnd

    /** tap 을 엔진에 넘기기 전에 그리던 것을 거둔다. 놓음이 아니다. */
    fun withdraw()

    /** 두 번째 손가락에 넘기기 직전. 그리던 것은 여기서 거두지 않는다 — 엔진이 낸 취소 액션이 거둔다. */
    fun yielding() = Unit

    /** 시스템 터치 취소 · 입력 코루틴 취소 — 확정하지 않고 거둔다. */
    fun cancel()

    /** 시작하지 못한 down 의 추가 처분 — 페이지 사각형 밖과 문서 밖 모두. */
    fun startedOutside() = Unit

    /** [start] 를 부른 그리기의 마지막. 어떻게 끝나든 한 번 오고, 프레임을 엔진에 넘기기 전이다. */
    fun ended() = Unit
}

/** 시작하지 못한 down 의 처분 시점. */
internal enum class OutsideStart {
    /** 곧바로. */
    Settle,

    /** 손가락이면 두 번째 손가락이 올 수 있는 동안 미룬다 — 두 손가락 확대 · 이동이면 처분하지 않는다. */
    DeferForTwoFingers
}

/** long-press 뒤 이 gesture 의 나머지. */
internal enum class LongPressEnd {
    /** 엔진에 넘겨 손가락 규칙(단어 선택 · 메뉴)이 잇는다. */
    HandToEngine,

    /** 손을 뗄 때까지 흡수한다 — 남은 끌기가 아무것도 하지 않는다. */
    AbsorbRest
}

/**
 * 그리는 포인터의 한 프레임.
 *
 * @property pressure 자르지 않은 원값.
 * @property elapsedMillis 첫 down 뒤 경과. 로그에만 쓴다.
 * @property movedPx 첫 down 에서의 거리. 로그에만 쓴다.
 */
internal class DrawingSample(val pos: PointPx, val pressure: Float, val elapsedMillis: Long, val movedPx: Float)

/**
 * 경로마다 다른 로그 낱말.
 *
 * @property path 경로 이름.
 * @property gate 시작 게이트 로그의 경로 이름.
 * @property yielded 두 번째 손가락에 넘길 때의 낱말. null 이면 남기지 않는다.
 * @property cancelled 시스템 터치 취소에서 부른 취소의 이름. null 이면 남기지 않는다.
 */
internal class DrawingLogText(val path: String, val gate: String, val yielded: String?, val cancelled: String?)

/**
 * 그리기 루프 — 펜 · 지우개 · 도형 · 올가미가 함께 쓴다. 첫 down 부터 끝까지 이벤트를 받아 [handler] 를 부른다. 첫 down 의 소비는 부르는
 * 쪽이 한다.
 *
 * 프레임마다 보는 순서가 계약이다.
 *
 * 1. **다음 프레임** — 손가락 판정을 기다리는 중이면 남은 long-press 시간까지만 기다린다. 오지 않으면 정지한 long-press 다
 * 2. **두 번째 손가락** — 시작 창 안이면 이 프레임을 엔진에 넘긴다. 창이 닫혔으면 그 손가락을 무시하고 계속 그린다([interruptionOf])
 * 3. **시스템 터치 취소** — 손 뗌보다 먼저 본다. 나중에 보면 취소가 이동으로 처리돼 그리기가 끝나지 않고, 다음 터치가 이어 붙는다.
 *    판정보다도 먼저라, 잉크로 정해질 만큼 움직인 취소 프레임도 버린다
 * 4. **손가락 판정** — tap · long-press 면 거두고 끝낸다. 잉크로 정해졌으면 [DrawingHandler.inkDecided]
 * 5. **손 뗌 · 이동** — 부른 뒤 소비한다
 *
 * 엔진에 넘기는 프레임(두 번째 손가락 · tap)은 소비하지 않는다 — 소비된 떨어짐을 펌프가 시스템 취소로 분류한다. 위치 · 필압 · 손 뗌은
 * 첫 down 포인터에서만 읽는다. 함께 눌린 손바닥이 섞이지 않는다.
 *
 * 어느 끝에도 닿지 않고 벗어나면(입력 코루틴 취소) [DrawingHandler.cancel] 이 거둔다.
 *
 * @param judge 손가락 펜 켬의 손가락 · 올가미의 손가락이면 그 판정 추적기. null 이면 판정하지 않는다.
 * @param onTapOutsidePage 페이지 사각형 밖에서 시작했다 — 여백 tap 과 같은 처분(editor Spec §24.5). 문서 밖이면 부르지 않는다.
 */
internal suspend fun AwaitPointerEventScope.runDrawing(
    firstDown: PointerInputChange,
    handler: DrawingHandler,
    mapping: ScreenPageMapping,
    touchSlop: Float,
    judge: FingerPenJudge?,
    onTapOutsidePage: () -> Unit
): DrawPathEnd {
    val downPos = firstDown.position.toPointPx()
    val hit = mapping.pageLocalAt(downPos)
    val outsidePage = hit != null && mapping.isOutsidePageRect(downPos, hit)
    if (hit == null || outsidePage) {
        logGated(handler.log.gate, firstDown, outsidePage)
        val settle = {
            if (outsidePage) onTapOutsidePage()
            handler.startedOutside()
        }
        return when (handler.outsideStart) {
            OutsideStart.Settle -> {
                settle()
                DrawPathEnd.Finished
            }

            OutsideStart.DeferForTwoFingers -> awaitOutsideStartOrSettle(firstDown, handler, touchSlop, settle)
        }
    }

    val path = handler.log.path
    val window = DrawingStartWindow(firstDown, touchSlop, handler.moveClosesWindow)
    var settled = false
    try {
        handler.start(hit, firstDown.sampleSince(firstDown), undecided = judge != null)
        while (true) {
            val event = if (judge != null && judge.pending) {
                withTimeoutOrNull(judge.remainingMillis()) { awaitPointerEvent(PointerEventPass.Main) }
            } else {
                awaitPointerEvent(PointerEventPass.Main)
            }
            if (event == null) {
                // 시한은 판정을 기다릴 때만 건다.
                checkNotNull(judge).onDeadline()
                settled = true
                return finishLongPress(firstDown, handler, judge, reason = "long-press")
            }

            when (interruptionOf(event, firstDown, window, ignoredLogPath = path)) {
                Interruption.SecondFinger -> {
                    handler.yielding()
                    settled = true
                    if (BuildConfig.DEBUG && handler.log.yielded != null) {
                        AndroidLogger.debug(
                            INPUT_LOG_TAG,
                            "$path yield: 2-finger detected ${handler.log.yielded} ${window.describe()}"
                        )
                    }
                    return DrawPathEnd.YieldToViewport(event)
                }

                Interruption.SystemCancel -> {
                    handler.cancel()
                    settled = true
                    if (BuildConfig.DEBUG && handler.log.cancelled != null) {
                        AndroidLogger.debug(INPUT_LOG_TAG, "$path ${handler.log.cancelled}: system pointer cancel")
                    }
                    return DrawPathEnd.Finished
                }

                null -> Unit
            }

            val change = event.trackedChange(firstDown.id)
            val sample = change.sampleSince(firstDown)
            val wasPending = judge?.pending == true
            val verdict = judge?.observe(change)
            if (verdict == FingerPenTouch.Verdict.LONG_PRESS) {
                settled = true
                return finishLongPress(firstDown, handler, judge, reason = verdict.name)
            }
            if (verdict == FingerPenTouch.Verdict.TAP && handler.tapGoesToEngine) {
                handler.withdraw()
                settled = true
                logFingerPen(path, verdict.name, judge)
                return DrawPathEnd.Tap(event)
            }
            if (wasPending && verdict == FingerPenTouch.Verdict.INK) {
                handler.inkDecided(sample)
            }

            if (change.changedToUp()) {
                handler.release(sample, verdict)
                settled = true
                change.consume()
                return DrawPathEnd.Finished
            }
            handler.move(sample)
            change.consume()
        }
    } finally {
        if (!settled) handler.cancel()
        handler.ended()
    }
}

/** long-press 로 끝낸다. 부르기 전에 끝난 것으로 표시한다 — 나머지를 흡수하는 동안 취소돼도 거둘 것이 없다. */
private suspend fun AwaitPointerEventScope.finishLongPress(
    firstDown: PointerInputChange,
    handler: DrawingHandler,
    judge: FingerPenJudge,
    reason: String
): DrawPathEnd = when (handler.longPress()) {
    LongPressEnd.HandToEngine -> {
        logFingerPen(handler.log.path, reason, judge)
        DrawPathEnd.LongPress
    }

    LongPressEnd.AbsorbRest -> {
        absorbUntilUp(firstDown)
        DrawPathEnd.Finished
    }
}

/** 그리기를 끊는 프레임. */
private enum class Interruption { SecondFinger, SystemCancel }

/**
 * 이 프레임이 그리기를 끊는가 — 시작 창을 갱신하고, 창 안의 두 번째 손가락을 시스템 취소보다 먼저 본다.
 *
 * @param ignoredLogPath 창이 닫혀 두 번째 손가락을 무시했을 때 남길 로그의 경로 이름. null 이면 남기지 않는다.
 */
private fun interruptionOf(
    event: PointerEvent,
    firstDown: PointerInputChange,
    window: DrawingStartWindow,
    ignoredLogPath: String?
): Interruption? {
    val open = window.observe(event.trackedChange(firstDown.id))
    if (event.countedTouchCount(firstDown.id) >= 2) {
        if (open) return Interruption.SecondFinger
        if (ignoredLogPath != null) window.noteIgnored(ignoredLogPath)
    }
    return if (event.isSystemPointerCancel()) Interruption.SystemCancel else null
}

/**
 * 시작하지 못한 손가락의 처분 [settle] 을 시작 창 동안 미룬다. 첫 down 프레임에는 포인터가 하나라 두 손가락 확대 · 이동인지 아직 알 수
 * 없다 — 곧바로 처분하면 회색에서 시작한 두 손가락 조작이 선택을 잃는다.
 *
 * - 창 안에 두 번째 손가락: 처분하지 않고 엔진에 넘긴다
 * - 손 뗌(tap) · 창이 닫힘: 처분한다. 창이 닫힌 프레임은 소비하지 않는다 — 남은 포인터는 다음 프레임부터 잔여 대기가 받는다
 * - 시스템 터치 취소: 처분하지 않는다
 * - 손가락이 아닌 포인터: 두 손가락 판정이 없으므로 곧바로 처분한다
 */
private suspend fun AwaitPointerEventScope.awaitOutsideStartOrSettle(
    firstDown: PointerInputChange,
    handler: DrawingHandler,
    touchSlop: Float,
    settle: () -> Unit
): DrawPathEnd {
    val path = handler.log.path
    val window = DrawingStartWindow(firstDown, touchSlop, handler.moveClosesWindow)
    if (!window.applies) {
        logOutsideStart(path, "settle(reason=nonTouch)")
        settle()
        return DrawPathEnd.Finished
    }
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Main)
        when (interruptionOf(event, firstDown, window, ignoredLogPath = null)) {
            Interruption.SecondFinger -> {
                logOutsideStart(path, "yield")
                return DrawPathEnd.YieldToViewport(event)
            }

            Interruption.SystemCancel -> {
                logOutsideStart(path, "cancel")
                return DrawPathEnd.Finished
            }

            null -> Unit
        }
        val change = event.trackedChange(firstDown.id)
        if (change.changedToUp()) {
            logOutsideStart(path, "settle(reason=up)")
            settle()
            change.consume()
            return DrawPathEnd.Finished
        }
        if (!window.isOpen) {
            logOutsideStart(path, "settle(reason=window)")
            settle()
            return DrawPathEnd.Finished
        }
        change.consume()
    }
}

/** 추적 포인터를 뗄 때까지 이 gesture 의 이벤트를 흡수한다(소비). */
private suspend fun AwaitPointerEventScope.absorbUntilUp(firstDown: PointerInputChange) {
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Main)
        val change = event.trackedChange(firstDown.id)
        event.changes.forEach { it.consume() }
        if (change.changedToUp() || event.isSystemPointerCancel() || event.changes.none { it.pressed }) return
    }
}

private fun PointerInputChange.sampleSince(firstDown: PointerInputChange): DrawingSample {
    val pos = position.toPointPx()
    return DrawingSample(pos, pressure, uptimeMillis - firstDown.uptimeMillis, pos.distanceTo(firstDown.position.toPointPx()))
}

private fun logGated(gate: String, firstDown: PointerInputChange, outsidePage: Boolean) {
    if (!BuildConfig.DEBUG) return
    val at = "(${firstDown.position.x}, ${firstDown.position.y})"
    AndroidLogger.debug(
        INPUT_LOG_TAG,
        if (outsidePage) {
            "$gate: start gated (outside page rect) at content $at — 여백 tap ① 처분"
        } else {
            "$gate: firstHit miss at content $at — gesture 종료"
        }
    )
}

private fun logFingerPen(path: String, reason: String, judge: FingerPenJudge) {
    if (BuildConfig.DEBUG) {
        AndroidLogger.debug(INPUT_LOG_TAG, "$path fingerPen $reason: withdraw ${judge.describe()}")
    }
}

private fun logOutsideStart(path: String, outcome: String) {
    if (BuildConfig.DEBUG) {
        AndroidLogger.debug(INPUT_LOG_TAG, "$path outside start: $outcome")
    }
}

/**
 * 그리기 루프([runDrawing])가 끝난 사유.
 *
 * - [Finished] — 손 뗌 · 시스템 터치 취소 · 시작 게이트 미통과 · hit miss. 그리기 경로가 할 일을 마쳤다.
 * - [YieldToViewport] — 세는 Touch 포인터(`PointerTally.kt` `countedTouchCount`)가 2개 이상인 프레임 — 손가락으로
 *   그리는 중이면 시작 창([DrawingYieldWindow]) 안일 때만(올가미는 시작 게이트를 통과하지 못한 손가락의 처분 대기 중에도 —
 *   [OutsideStart.DeferForTwoFingers]). 그리기 경로는 진행 중 그리기를 스스로 취소하지 않고
 *   아직 처리하지 않은 그 프레임([YieldToViewport.event])을 돌려준다. 호출자는 이 down 의 진입 판정이 낸 그리기 상태와
 *   이 프레임으로 엔진 펌프를 연다 — 엔진의 2-finger 승격이 `[StrokeCancel · ShapeDrawCancel · LassoCancel 가운데 하나,
 *   ViewportTransform]` 을 내고 같은 gesture 가 viewport 조작으로 이어진다.
 * - [Tap] · [LongPress] — 손가락 펜 켬의 손가락 판정([FingerPenTouch])이 tap · long-press 로 났다. 그리기 경로는 그리던
 *   것을 거둔 뒤([DrawingHandler.withdraw] · [DrawingHandler.longPress]) 돌려준다. 호출자는 같은 gesture 를 엔진의 의도 미확정
 *   대기([GestureState.SingleTouch])에서 손 뗌 · 타임아웃으로 이어 손가락 규칙(caret · 다중 tap · element 선택 / 단어 선택 ·
 *   메뉴)이 결과를 낸다.
 */
internal sealed interface DrawPathEnd {
    data object Finished : DrawPathEnd

    /**
     * @property event 두 번째 손가락이 처음 보인 프레임. 호출자의 펌프가 기다리지 않고 이 프레임부터 분류한다 — 엔진에 넘길
     *   진행 상태는 이 down 의 진입 판정이 낸 그리기 상태다(호출자가 갖고 있다).
     */
    data class YieldToViewport(val event: PointerEvent) : DrawPathEnd

    /**
     * @property event 손을 뗀 프레임 — 소비하지 않은 채 넘긴다(소비된 떨어짐은 펌프가 시스템 터치 취소로 분류한다). 호출자의 펌프가
     *   기다리지 않고 이 프레임을 손 뗌으로 분류한다.
     */
    data class Tap(val event: PointerEvent) : DrawPathEnd

    data object LongPress : DrawPathEnd
}

/**
 * 그리기 경로의 시작 창 latch — 손가락으로 그릴 때([applies]) 프레임마다 [DrawingYieldWindow.isOpen](올가미는
 * [DrawingYieldWindow.isOpenForLasso])을 누적 논리곱으로 붙들어, 한 번 닫히면 그 gesture 에서 다시 열리지 않게 한다. 추적 포인터가
 * Touch 가 아니면(스타일러스 · 지우개 입력 · 마우스 · Unknown) 열린 채다(스타일러스 · 지우개 입력은 두 손가락 판정이 손가락을 세지
 * 않고, 도형 경로의 마우스 · Unknown 은 두 손가락에서 시점과 무관하게 양보한다). 손가락 지우개의 지우기 지연은 이 창이 아니라 손가락
 * 판정([FingerPenJudge])이 끝낸다([EraserInputHandler]).
 *
 * @param firstDown 그리기를 시작한 첫 down — 경과 시간 · 이동의 기준이고, 그 포인터 종류가 [applies] 를 정한다
 * @param touchSlop touch slop(화면 px)
 * @param slopCloses slop 을 넘은 이동도 창을 닫는지 — 잉크를 남기는 경로는 `true`, 올가미는 `false`(시간만 — 잉크가 없어 그리던
 *   올가미를 거둬도 잃는 것이 없다)
 */
private class DrawingStartWindow(
    private val firstDown: PointerInputChange,
    private val touchSlop: Float,
    private val slopCloses: Boolean
) {
    /** 창을 적용하는지 — 추적 포인터(첫 down)가 손가락(Touch)일 때. 창 적용 판정은 이 술어 하나다. */
    val applies: Boolean = firstDown.type == PointerType.Touch

    private val downPos = firstDown.position.toPointPx()
    private var open = true
    private var ignoredLogged = false
    private var elapsedMillis = 0L
    private var movedPx = 0f

    /** [tracked](추적 포인터의 이 프레임 change)로 창을 갱신하고 열려 있는지 돌려준다. 두 손가락 판정보다 먼저 부른다. */
    fun observe(tracked: PointerInputChange): Boolean {
        val pos = tracked.position.toPointPx()
        elapsedMillis = tracked.uptimeMillis - firstDown.uptimeMillis
        movedPx = pos.distanceTo(downPos)
        if (applies) {
            open = open && if (slopCloses) {
                DrawingYieldWindow.isOpen(elapsedMillis, downPos, pos, touchSlop)
            } else {
                DrawingYieldWindow.isOpenForLasso(elapsedMillis)
            }
        }
        return open
    }

    /** 마지막 [observe] 프레임에서 창이 열려 있었는지. */
    val isOpen: Boolean get() = open

    /** 디버그 로그용 — 마지막 [observe] 프레임의 경과 시간 · 첫 down 위치 대비 거리. */
    fun describe(): String = "elapsed=$elapsedMillis moved=$movedPx"

    /** 창이 닫혀 두 번째 손가락을 무시한 첫 프레임에 한 번 로그를 남긴다. */
    fun noteIgnored(path: String) {
        if (!ignoredLogged) {
            ignoredLogged = true
            if (BuildConfig.DEBUG) {
                AndroidLogger.debug(INPUT_LOG_TAG, "$path 2-finger ignored: start window closed ${describe()}")
            }
        }
    }
}

/**
 * 손가락 펜 켬의 손가락 판정 추적기 — 그리기 경로가 프레임마다 [observe] 로 첫 down 기준 경과 · 이동 누적 · 손 뗌을
 * [FingerPenTouch.classify] 에 넘겨, 판정이 [FingerPenTouch.Verdict.PENDING] 이 아니게 되면 그 결과를 붙든다(한 번 나면 끝).
 *
 * long-press 는 첫 down 기준 절대 deadline 이다 — 그리기 경로는 판정 대기 동안 [remainingMillis] 만큼만 다음 프레임을 기다리고,
 * 그 안에 프레임이 오지 않으면 [onDeadline] 으로 long-press 를 낸다. 남은 시간은 마지막으로 본 프레임의 경과로 줄어들 뿐
 * 다시 늘지 않아, 정지 hold 중 slop 이내 떨림이 deadline 을 재시작하지 않는다.
 *
 * @param firstDown 그리기를 시작한 첫 down — 경과 시간 · 이동의 기준
 * @param touchSlop touch slop(화면 px) — 이동 누적의 거리 한도([movedBeyondSlop])
 * @param longPressMillis 기기 long-press 시간(ms)
 */
internal class FingerPenJudge(
    private val firstDown: PointerInputChange,
    private val touchSlop: Float,
    private val longPressMillis: Long
) {
    private val downPos = firstDown.position.toPointPx()
    private var moved = false
    private var elapsedMillis = 0L

    /** 지금까지의 판정 — 처음은 [FingerPenTouch.Verdict.PENDING]. */
    var verdict: FingerPenTouch.Verdict = FingerPenTouch.Verdict.PENDING
        private set

    /** 판정 대기 중인지. */
    val pending: Boolean get() = verdict == FingerPenTouch.Verdict.PENDING

    /** [tracked](추적 포인터의 이 프레임 change)로 판정을 갱신하고 돌려준다. 판정이 이미 났으면 그대로 돌려준다. */
    fun observe(tracked: PointerInputChange): FingerPenTouch.Verdict {
        if (!pending) return verdict
        elapsedMillis = tracked.uptimeMillis - firstDown.uptimeMillis
        moved = moved || movedBeyondSlop(tracked.position.toPointPx(), downPos, touchSlop)
        verdict = FingerPenTouch.classify(elapsedMillis, moved, tracked.changedToUp(), longPressMillis)
        return verdict
    }

    /** long-press deadline 까지 남은 시간(ms) — 마지막으로 본 프레임의 경과 기준, 0 이상. */
    fun remainingMillis(): Long = (longPressMillis - elapsedMillis).coerceAtLeast(0L)

    /** deadline 까지 프레임이 오지 않았다 — 정지 hold 의 long-press. */
    fun onDeadline(): FingerPenTouch.Verdict {
        verdict = FingerPenTouch.classify(longPressMillis, moved, released = false, longPressMillis = longPressMillis)
        return verdict
    }

    /** 디버그 로그용 — 판정 · 마지막 프레임의 경과 · 이동 누적. */
    fun describe(): String = "verdict=$verdict elapsed=$elapsedMillis moved=$moved"
}
