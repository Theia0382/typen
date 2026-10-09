package com.starpiece.docunote.presentation.gesture

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.common.input.PointerKind
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.presentation.input.InputMode
import kotlinx.coroutines.runBlocking
import org.junit.Test

/**
 * [simulateTwoPhasePump] 의 long-press deadline 결함/Fix 단위 구별 게이트(AC1).
 *
 * ## 결함/Fix 의 의미
 *
 * 어댑터의 long-press 2-펌프는 **첫 펌프를 deadline 으로 감싸고, SingleTouch 이탈 즉시 첫 펌프를
 * 종료(deadline 해제)한 뒤 deadline 없는 둘째 펌프로 인계**한다(Fix). 결함(단일-펌프)은
 * 종료조건이 `state is Idle` 단일이라 SingleTouch 이탈 시 **첫 펌프가 종료되지 않고
 * deadline 이 계속 armed 상태로 남는다** — drag / pinch 진행 중에도 long-press deadline 이 살아있는
 * stale 상태다.
 *
 * ## 구별 메커니즘 (술어 주입 대조)
 *
 * [simulateTwoPhasePump] 는 종료판정을 `exitPredicate` 로 주입받는다. 프로덕션은 기본값
 * [shouldExitPump] 만 사용하므로 동작 무변경이 보존된다 — 결함 술어 [shouldExitPumpDefective]
 * (`state is Idle`, SingleTouch-이탈 술어 부재)는 **본 test source 에만 존재**한다.
 *
 * 두 술어를 **동일 토큰 시퀀스**에 통과시켜, 첫 펌프가 SingleTouch 를 이탈한 뒤
 * **둘째 펌프([PumpPhase.SecondUnbounded])로 인계되는지**를 대조한다. 인계 = deadline 해제 = Fix.
 * 인계 부재(첫 펌프 [PumpPhase.FirstDeadlineBounded] 잔류) = deadline stale = 결함.
 *
 * 인계 여부는 종료판정 [exitPredicate] 가 질의받는 `phase` 궤적으로 관측한다(시뮬레이터의 유일한
 * phase-의존 지점 = 종료판정). 결함은 절대 [PumpPhase.SecondUnbounded] 로 질의되지 않고(=RED),
 * Fix 는 SingleTouch 이탈 직후 [PumpPhase.SecondUnbounded] 로 인계된다(=GREEN). 핸드오프 2분기
 * (PointerMove-drag / MultiFingerMove) 모두 동일 대조로 커버한다.
 *
 * RED 판별은 핸드오프 궤적(SecondUnbounded 미인계 = deadline armed 잔류)이다. stale long-press 의
 * 실제 발화는 시뮬레이터 Deadline guard(`current is SingleTouch`)로 인해 양 술어 모두에서 미발화이므로
 * 직접 단언 대상이 아니다 — 단, Deadline 토큰을 SingleTouch-이탈 상태에서 실제 주입하는 분기 2 의
 * GREEN suppression 단언만이 'stale long-press 미발화'를 능동 관측한다.
 */
class TwoPhasePumpTest : BaseTest() {

    private val engine = DefaultGestureEngine()

    private val downPos = PointPx(0f, 0f)
    private val touchSlop = 8f

    /** SingleTouch+Empty-hit baking 컨텍스트 — 첫 펌프 진입 컨텍스트와 동일. */
    private val ctx = GestureContext(
        inputMode = InputMode.TextInput,
        pointerKind = PointerKind.Touch,
        fingerAsPenEnabled = false,
        shapeAvailable = false,
        hitTarget = HitTarget.Empty,
        touchSlop = touchSlop
    )

    /** 첫 펌프 진입 상태(SingleTouch). */
    private val initial = GestureState.SingleTouch(downPos, PointerKind.Touch, 1L)

    /**
     * 결함(단일-펌프) 종료 술어 — `state is Idle` 단일.
     *
     * SingleTouch-이탈 술어가 부재해 첫 펌프가 이탈 후에도 종료되지 않는다(deadline stale).
     * **test source 에만 존재** — 프로덕션은 정식 [shouldExitPump] 만 사용한다.
     */
    private fun shouldExitPumpDefective(state: GestureState, @Suppress("UNUSED_PARAMETER") phase: PumpPhase): Boolean =
        state is GestureState.Idle

    /**
     * 주어진 토큰 시퀀스를 [exitPredicate] 로 시뮬레이트하고, 종료판정이 질의받은 `phase` 궤적을 수집.
     *
     * [PumpToken.Event] → 콜백이 해당 이벤트 반환, [PumpToken.Deadline] → 콜백이 `null` 반환.
     * 토큰 소진 후에도 루프가 종료되지 않으면(결함이 break 를 누락하는 경우 대비) 안전 종료를 위해
     * 큐 소진 시 `null`(Deadline) 을 반복 공급하지 않고 즉시 예외로 차단한다 — 본 시퀀스들은 양 술어
     * 모두에서 Idle 도달로 정상 종료하도록 구성한다.
     */
    private fun runWithPredicate(
        tokens: List<PumpToken>,
        exitPredicate: (GestureState, PumpPhase) -> Boolean,
        context: GestureContext = ctx
    ): Pair<TwoPhasePumpResult, List<PumpPhase>> {
        val queue = ArrayDeque(tokens)
        val queriedPhases = mutableListOf<PumpPhase>()
        val recordingPredicate: (GestureState, PumpPhase) -> Boolean = { state, phase ->
            queriedPhases += phase
            exitPredicate(state, phase)
        }
        val result = runBlocking {
            simulateTwoPhasePump(
                engine = engine,
                ctx = context,
                initial = initial,
                awaitGestureEvent = {
                    val token = queue.removeFirstOrNull()
                        ?: error("토큰 소진 — 시뮬레이터가 Idle 종료에 도달하지 못함(시퀀스 구성 오류)")
                    when (token) {
                        is PumpToken.Event -> token.event
                        PumpToken.Deadline -> null
                    }
                },
                applyActions = { _, _ -> /* 부작용 없음 — trace 는 result.emittedActions 로 관측 */ },
                exitPredicate = recordingPredicate
            )
        }
        return result to queriedPhases
    }

    // ── 분기 1: PointerMove-drag 핸드오프 ───────────────────────────────────────────

    /**
     * SingleTouch 에서 slop 초과 PointerMove → Panning 이탈 후 PointerUp → Idle 종료.
     *
     * Fix: 이탈 즉시 [PumpPhase.SecondUnbounded] 인계(deadline 해제) = GREEN.
     * 결함: 인계 없이 [PumpPhase.FirstDeadlineBounded] 잔류(deadline stale) = RED.
     */
    private val dragHandoffTokens: List<PumpToken> = listOf(
        // slop(8f) 초과 drag → Panning
        PumpToken.Event(GestureEvent.PointerMove(PointPx(100f, 0f), pressure = 0.5f)),
        // PointerUp from Panning → Idle (양 술어 공통 종료)
        PumpToken.Event(GestureEvent.PointerUp(PointPx(100f, 0f)))
    )

    @Test
    fun `drag handoff - Fix predicate hands off to SecondUnbounded (GREEN)`() {
        val (result, phases) = runWithPredicate(dragHandoffTokens, ::shouldExitPump)

        // 드래그가 SingleTouch 를 이탈하면 둘째 펌프로 인계(deadline 해제).
        assertThat(phases).contains(PumpPhase.SecondUnbounded)
        // long-press deadline 발화 없이 drag 진행: ViewportTransform 산출, 종결 Idle.
        assertThat(result.finalState).isEqualTo(GestureState.Idle)
        assertThat(result.emittedActions.first())
            .containsExactly(
                GestureAction.ViewportTransform(
                    centroid = PointPx(100f, 0f),
                    factor = 1f,
                    panDelta = PointPx(100f, 0f)
                )
            )
    }

    @Test
    fun `drag handoff - defective predicate never hands off, deadline stays armed (RED)`() {
        val (result, phases) = runWithPredicate(dragHandoffTokens, ::shouldExitPumpDefective)

        // 결함: SingleTouch 이탈 후에도 첫 펌프 deadline 이 해제되지 않음(둘째 펌프 미인계).
        assertThat(phases).doesNotContain(PumpPhase.SecondUnbounded)
        assertThat(phases).containsExactly(
            PumpPhase.FirstDeadlineBounded,
            PumpPhase.FirstDeadlineBounded
        )
        // 종결 상태 자체는 동일(Idle) — 차이는 deadline 생명주기(phase 궤적)에 있다.
        assertThat(result.finalState).isEqualTo(GestureState.Idle)
    }

    // ── 분기 2: MultiFingerMove 핸드오프 ────────────────────────────────────────────

    /**
     * SingleTouch 에서 MultiFingerMove → ZoomPan 이탈(promoteToZoomPan) 후 후속 Deadline 무발화 +
     * PointerUp → Idle 종료.
     *
     * Fix: 이탈 즉시 [PumpPhase.SecondUnbounded] 인계 → 후속 Deadline 이 와도 stale long-press 미발화 = GREEN.
     * 결함: [PumpPhase.FirstDeadlineBounded] 잔류(deadline stale) = RED.
     */
    private val multiFingerHandoffTokens: List<PumpToken> = listOf(
        // 2-finger pinch+pan → ZoomPan (promoteToZoomPan, 모든 상태 최우선)
        PumpToken.Event(
            GestureEvent.MultiFingerMove(
                centroid = PointPx(50f, 50f),
                zoomChange = 1.2f,
                panChange = PointPx(2f, 0f)
            )
        ),
        // wall-clock deadline 경과 — ZoomPan(비-SingleTouch)에서는 stale long-press 미발화(시뮬레이터 guard)
        PumpToken.Deadline,
        // PointerUp from ZoomPan → Idle (양 술어 공통 종료)
        PumpToken.Event(GestureEvent.PointerUp(PointPx(50f, 50f)))
    )

    @Test
    fun `multi-finger handoff - Fix predicate hands off to SecondUnbounded, no stale long-press (GREEN)`() {
        val (result, phases) = runWithPredicate(multiFingerHandoffTokens, ::shouldExitPump)

        // ZoomPan 이탈 즉시 둘째 펌프 인계.
        assertThat(phases).contains(PumpPhase.SecondUnbounded)
        // 후속 Deadline 이 와도 stale long-press(TextLongPress/ElementContextMenu) 미발화.
        val flatActions = result.emittedActions.flatten()
        assertThat(flatActions).doesNotContain(GestureAction.TextLongPress(downPos))
        assertThat(flatActions.none { it is GestureAction.ElementContextMenu }).isTrue()
        // 첫 산출은 ViewportTransform(ZoomPan 승격), 종결 Idle.
        assertThat(result.emittedActions.first().last())
            .isInstanceOf(GestureAction.ViewportTransform::class.java)
        assertThat(result.finalState).isEqualTo(GestureState.Idle)
    }

    @Test
    fun `multi-finger handoff - defective predicate never hands off, deadline stays armed (RED)`() {
        val (_, phases) = runWithPredicate(multiFingerHandoffTokens, ::shouldExitPumpDefective)

        // 결함: ZoomPan 이탈 후에도 첫 펌프 deadline 잔류(둘째 펌프 미인계).
        assertThat(phases).doesNotContain(PumpPhase.SecondUnbounded)
        assertThat(phases.all { it == PumpPhase.FirstDeadlineBounded }).isTrue()
    }

    @Test
    fun `multi-finger handoff - defective predicate still terminates at Idle (RED symmetry)`() {
        val (result, _) = runWithPredicate(multiFingerHandoffTokens, ::shouldExitPumpDefective)

        // 분기 1 RED 와 대칭 — 종결 상태 자체는 Idle 로 동일하고, 차이는 오직 deadline 생명주기(phase 궤적).
        // 결함 술어 하에서도 후속 Deadline 은 ZoomPan(비-SingleTouch) guard 로 long-press 미발화.
        assertThat(result.finalState).isEqualTo(GestureState.Idle)
    }

    // ── 분기 3: SingleTouch(hit=Text) Deadline → SelectionDragging 인계 ─────────────

    /**
     * SingleTouch(hit=Text) 에서 wall-clock deadline 경과 → [GestureState.SelectionDragging] 진입
     * (비-Idle) 후 PointerMove·PointerUp 으로 드래그가 이어지는 시나리오 — long-press 유지 드래그가
     * 첫 펌프 deadline 해제 없이도(둘째 펌프 인계) 정상 진행됨을 실증한다.
     *
     * Fix: Timeout 즉시 [PumpPhase.SecondUnbounded] 인계, 이후 Move/Up 이 SelectionDragging 을
     * 정상 종결(`SelectionDragEnd`)한다.
     */
    private val textLongPressDragTokens: List<PumpToken> = listOf(
        // wall-clock deadline 경과 — SingleTouch(hit=Text) → SelectionDragging(End) + [TextLongPress]
        PumpToken.Deadline,
        // 잡은 채 드래그 이동
        PumpToken.Event(GestureEvent.PointerMove(PointPx(1_000f, 1_000f), pressure = 0.5f)),
        // 손을 뗌 → 드래그 종료
        PumpToken.Event(GestureEvent.PointerUp(PointPx(1_000f, 1_000f)))
    )

    @Test
    fun `text long-press deadline hands off to SecondUnbounded and drags to SelectionDragEnd (GREEN)`() {
        val textCtx = ctx.copy(hitTarget = HitTarget.Text)
        val (result, phases) = runWithPredicate(
            textLongPressDragTokens,
            ::shouldExitPump,
            context = textCtx
        )

        // Timeout 이탈 즉시 둘째 펌프로 인계(deadline 해제) — SelectionDragging 은 SingleTouch 가 아니다.
        assertThat(phases).contains(PumpPhase.SecondUnbounded)
        assertThat(result.emittedActions).containsExactly(
            listOf(GestureAction.TextLongPress(downPos)),
            listOf(GestureAction.SelectionDragTo(PointPx(1_000f, 1_000f))),
            listOf(GestureAction.SelectionDragEnd)
        ).inOrder()
        assertThat(result.finalState).isEqualTo(GestureState.Idle)
    }
}
