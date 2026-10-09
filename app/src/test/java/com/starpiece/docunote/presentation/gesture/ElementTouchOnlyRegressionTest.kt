package com.starpiece.docunote.presentation.gesture

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.common.input.PointerKind
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.presentation.input.InputMode
import org.junit.Test

/**
 * 회귀 가드 — element 조작은 Touch 전용.
 *
 * # 불변식
 *
 * element 조작 6 제스처(tap-select / body-drag-move / handle-resize / handle-rotate /
 * contextmenu / deselect)는 [PointerKind.Touch] 에서만 발동한다. element hit 위에 Stylus /
 * Eraser 가 내려오면 PointerKind 선차단(Stylus → Handwriting 우선)에 의해 손글씨로 라우팅되어
 * element 조작 path 에 진입조차 못 한다(Stylus 선차단의 자연 귀결). 손가락 펜 켬의 Touch 는 미선택
 * element 위 down 이면 손글씨이고, 선택된 element(핸들 · 본체) 위 down 은 손가락 펜 꺼짐 Touch 처럼
 * 의도 미확정 대기로 간다([FingerPenTouch.routesToEngine]).
 *
 * 본 테스트는 [DefaultGestureEngine] 이 그 불변식을 PointerKind 축에서 지키는지 — element hit
 * 가 있어도 Stylus/Eraser 는 [GestureState.Handwriting] 으로 가고 [GestureAction.ElementGrab]
 * / [GestureState.ElementManipulating] 이 절대 산출되지 않는지 — 를 고정한다.
 */
class ElementTouchOnlyRegressionTest {

    private val engine = DefaultGestureEngine()
    private val downPos = PointPx(40f, 50f)

    private fun elementHit(): HitTarget.Element = HitTarget.Element(
        elementId = ElementId("el-1"),
        grabbedHandle = null,
        grabBase = GrabBase(PageId("p-1"), PointEMU(1_000L, 2_000L))
    )

    private fun ctx(pointerKind: PointerKind, fingerAsPen: Boolean = false) = GestureContext(
        inputMode = InputMode.TextInput,
        pointerKind = pointerKind,
        fingerAsPenEnabled = fingerAsPen,
        shapeAvailable = false,
        hitTarget = elementHit(),
        touchSlop = 8f
    )

    @Test
    fun `Stylus down on element routes to Handwriting not element manipulation`() {
        val t = engine.process(
            GestureState.Idle,
            GestureEvent.PointerDown(downPos, PointerKind.Stylus, 1L, 0.6f),
            ctx(PointerKind.Stylus)
        )

        assertThat(t.newState).isInstanceOf(GestureState.Handwriting::class.java)
        assertThat(t.actions).doesNotContain(GestureAction.ElementGrab(elementHit()))
        assertThat(t.newState).isNotInstanceOf(GestureState.ElementManipulating::class.java)
    }

    @Test
    fun `Eraser down on element routes to Handwriting not element manipulation`() {
        val t = engine.process(
            GestureState.Idle,
            GestureEvent.PointerDown(downPos, PointerKind.Eraser, 1L, 0.6f),
            ctx(PointerKind.Eraser)
        )

        assertThat(t.newState).isInstanceOf(GestureState.Handwriting::class.java)
        assertThat(t.newState).isNotInstanceOf(GestureState.ElementManipulating::class.java)
    }

    @Test
    fun `Touch finger-as-pen down on element routes to Handwriting not element manipulation`() {
        // fingerAsPen 활성 Touch 가 미선택 element 위에 내려오면 손글씨로 선차단 — 그림 위 주석.
        val t = engine.process(
            GestureState.Idle,
            GestureEvent.PointerDown(downPos, PointerKind.Touch, 1L, 0.6f),
            ctx(PointerKind.Touch, fingerAsPen = true)
        )

        assertThat(t.newState).isInstanceOf(GestureState.Handwriting::class.java)
        assertThat(t.newState).isNotInstanceOf(GestureState.ElementManipulating::class.java)
    }

    @Test
    fun `Touch down on element waits in SingleTouch enabling deferred element grab`() {
        // Touch (fingerAsPen=false) 만 element 조작 진입(SingleTouch 대기 → move 시 grab).
        val t = engine.process(
            GestureState.Idle,
            GestureEvent.PointerDown(downPos, PointerKind.Touch, 7L, 0.5f),
            ctx(PointerKind.Touch, fingerAsPen = false)
        )

        assertThat(t.newState).isEqualTo(GestureState.SingleTouch(downPos, PointerKind.Touch, 7L))

        // 이어지는 slop 초과 move 에서 element grab 이 비로소 발동(Touch 한정).
        val far = PointPx(downPos.x + 100f, downPos.y + 100f)
        val t2 = engine.process(
            t.newState,
            GestureEvent.PointerMove(far, 0.5f),
            ctx(PointerKind.Touch, fingerAsPen = false)
        )
        assertThat(t2.newState).isInstanceOf(GestureState.ElementManipulating::class.java)
        assertThat(t2.actions).contains(GestureAction.ElementGrab(elementHit()))
    }
}
