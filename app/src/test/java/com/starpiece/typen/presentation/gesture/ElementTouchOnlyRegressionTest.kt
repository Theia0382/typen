package com.starpiece.typen.presentation.gesture

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Px
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.domain.common.input.PointerKind
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.presentation.input.InputMode
import org.junit.Test

/**
 * 회귀 가드 — element 조작은 Touch 전용.
 *
 * # 불변식
 *
 * element 조작 6 제스처(tap-select / body-drag-move / handle-resize / handle-rotate /
 * contextmenu / deselect)는 [PointerKind.Touch] 에서만 발동한다. element hit 위에 Stylus /
 * Eraser 가 내려오면 엔진 진입 판정이 손글씨([GestureState.Handwriting])로 보내 element 조작 path 에
 * 진입조차 못 한다 — 어댑터는 이 진입 전이가 낸 상태로 경로를 고르므로 이 테스트가 재는 분기가 production 판정이다. 손가락 펜 켬의 Touch 는 미선택
 * element 위 down 이면 손글씨이고, 선택된 element(핸들 · 본체) 위 down 은 손가락 펜 꺼짐 Touch 처럼
 * 의도 미확정 대기로 간다([FingerPenTouch.routesToEngine]).
 *
 * 본 테스트는 [DefaultGestureEngine] 이 그 불변식을 PointerKind 축에서 지키는지 — element hit
 * 가 있어도 Stylus/Eraser 는 [GestureState.Handwriting] 으로 가고 [GestureAction.ElementGrab]
 * / [GestureState.ElementManipulating] 이 절대 산출되지 않는지 — 를 고정한다.
 */
class ElementTouchOnlyRegressionTest {

    private val engine = DefaultGestureEngine()
    private val downPos = PointPx(Px(40f), Px(50f))

    private fun elementHit(): HitTarget.Element = HitTarget.Element(
        elementId = ElementId("el-1"),
        grabbedHandle = null,
        grabBase = GrabBase(PageId("p-1"), PointEMU(Emu(1_000L), Emu(2_000L)))
    )

    private fun ctx(fingerAsPen: Boolean = false) = GestureContext(
        inputMode = InputMode.TextInput,
        fingerAsPenEnabled = fingerAsPen,
        shapeAvailable = false,
        hitTarget = elementHit(),
        touchSlop = Px(8f)
    )

    @Test
    fun `Stylus down on element routes to Handwriting not element manipulation`() {
        val t = engine.process(
            GestureState.Idle,
            GestureEvent.PointerDown(downPos, PointerKind.Stylus),
            ctx()
        )

        assertThat(t.newState).isInstanceOf(GestureState.Handwriting::class.java)
        assertThat(t.actions).doesNotContain(GestureAction.ElementGrab(elementHit()))
        assertThat(t.newState).isNotInstanceOf(GestureState.ElementManipulating::class.java)
    }

    @Test
    fun `Eraser down on element routes to Handwriting not element manipulation`() {
        val t = engine.process(
            GestureState.Idle,
            GestureEvent.PointerDown(downPos, PointerKind.Eraser),
            ctx()
        )

        assertThat(t.newState).isInstanceOf(GestureState.Handwriting::class.java)
        assertThat(t.newState).isNotInstanceOf(GestureState.ElementManipulating::class.java)
    }

    @Test
    fun `Touch finger-as-pen down on element routes to Handwriting not element manipulation`() {
        // fingerAsPen 활성 Touch 가 미선택 element 위에 내려오면 손글씨로 간다 — 그림 위 주석.
        val t = engine.process(
            GestureState.Idle,
            GestureEvent.PointerDown(downPos, PointerKind.Touch),
            ctx(fingerAsPen = true)
        )

        assertThat(t.newState).isInstanceOf(GestureState.Handwriting::class.java)
        assertThat(t.newState).isNotInstanceOf(GestureState.ElementManipulating::class.java)
    }

    @Test
    fun `Touch down on element waits in SingleTouch enabling deferred element grab`() {
        // Touch (fingerAsPen=false) 만 element 조작 진입(SingleTouch 대기 → move 시 grab).
        val t = engine.process(
            GestureState.Idle,
            GestureEvent.PointerDown(downPos, PointerKind.Touch),
            ctx(fingerAsPen = false)
        )

        assertThat(t.newState).isEqualTo(GestureState.SingleTouch(downPos))

        // 이어지는 slop 초과 move 에서 element grab 이 비로소 발동(Touch 한정).
        val far = PointPx(downPos.x + Px(100f), downPos.y + Px(100f))
        val t2 = engine.process(
            t.newState,
            GestureEvent.PointerMove(far),
            ctx(fingerAsPen = false)
        )
        assertThat(t2.newState).isInstanceOf(GestureState.ElementManipulating::class.java)
        assertThat(t2.actions).contains(GestureAction.ElementGrab(elementHit()))
    }
}
