package com.starpiece.docunote.presentation.gesture

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.editor.SelectionEdge
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.presentation.gesture.FingerPenTouch.Verdict
import org.junit.Test

/**
 * [FingerPenTouch] — 손가락 펜 켬의 손가락 판정과 직행 술어.
 *
 * 판정(기기 long-press 400 ms 기준, 위에서부터 첫 매칭):
 *
 * | 경과 ms | slop 넘음 | 손 뗌 | 기대 |
 * |---|---|---|---|
 * | 0 | 아니오 | 아니오 | PENDING |
 * | 60 | 예 | 예 | INK (이동이 손 뗌보다 먼저) |
 * | 150 | 아니오 | 예 | TAP (경계 포함) |
 * | 151 | 아니오 | 예 | DOT |
 * | 399 | 아니오 | 아니오 | PENDING |
 * | 400 | 아니오 | 아니오 | LONG_PRESS (경계 포함) |
 * | 100 (기기 long-press 100 ms) | 아니오 | 아니오 | LONG_PRESS (기기 설정이 tap 한도보다 짧으면 정지 hold 가 먼저 long-press) |
 *
 * 직행: 텍스트 선택 핸들 · 선택된 element(핸들 · 본체) 만 참.
 */
class FingerPenTouchTest : BaseTest() {

    private val longPress = 400L
    private val base = GrabBase(PageId("p-1"), PointEMU(1_000L, 2_000L))

    @Test
    fun `같은 프레임 제자리는 판정을 기다린다`() {
        assertThat(FingerPenTouch.classify(0L, movedBeyondSlop = false, released = false, longPressMillis = longPress))
            .isEqualTo(Verdict.PENDING)
    }

    @Test
    fun `slop 을 넘은 뒤 짧게 떼면 tap 이 아니라 잉크다`() {
        assertThat(FingerPenTouch.classify(60L, movedBeyondSlop = true, released = true, longPressMillis = longPress))
            .isEqualTo(Verdict.INK)
    }

    @Test
    fun `slop 을 넘으면 손을 떼기 전에도 잉크다`() {
        assertThat(FingerPenTouch.classify(30L, movedBeyondSlop = true, released = false, longPressMillis = longPress))
            .isEqualTo(Verdict.INK)
    }

    @Test
    fun `150 ms 에 떼면 경계에 포함되어 tap 이다`() {
        assertThat(FingerPenTouch.classify(150L, movedBeyondSlop = false, released = true, longPressMillis = longPress))
            .isEqualTo(Verdict.TAP)
    }

    @Test
    fun `151 ms 에 떼면 점이다`() {
        assertThat(FingerPenTouch.classify(151L, movedBeyondSlop = false, released = true, longPressMillis = longPress))
            .isEqualTo(Verdict.DOT)
    }

    @Test
    fun `long-press 직전까지 정지하면 판정을 기다린다`() {
        assertThat(FingerPenTouch.classify(399L, movedBeyondSlop = false, released = false, longPressMillis = longPress))
            .isEqualTo(Verdict.PENDING)
    }

    @Test
    fun `기기 long-press 시간에 이르면 long-press 다`() {
        assertThat(FingerPenTouch.classify(400L, movedBeyondSlop = false, released = false, longPressMillis = longPress))
            .isEqualTo(Verdict.LONG_PRESS)
    }

    @Test
    fun `기기 long-press 가 tap 한도보다 짧으면 정지 hold 가 먼저 long-press 다`() {
        assertThat(FingerPenTouch.classify(100L, movedBeyondSlop = false, released = false, longPressMillis = 100L))
            .isEqualTo(Verdict.LONG_PRESS)
    }

    @Test
    fun `tap 한도는 150 ms 다`() {
        assertThat(FingerPenTouch.TAP_MAX_MILLIS).isEqualTo(150L)
    }

    @Test
    fun `텍스트 선택 핸들은 직행한다`() {
        assertThat(FingerPenTouch.routesToEngine(HitTarget.SelectionHandle(SelectionEdge.End))).isTrue()
    }

    @Test
    fun `선택된 element 의 핸들은 직행한다`() {
        assertThat(FingerPenTouch.routesToEngine(HitTarget.Element(ElementId("el-1"), HandlePosition.TOP_LEFT, base)))
            .isTrue()
    }

    @Test
    fun `선택된 element 의 본체는 직행한다`() {
        assertThat(FingerPenTouch.routesToEngine(HitTarget.Element(ElementId("el-1"), null, base, selected = true)))
            .isTrue()
    }

    @Test
    fun `미선택 element 의 본체는 직행하지 않는다`() {
        assertThat(FingerPenTouch.routesToEngine(HitTarget.Element(ElementId("el-1"), null, base))).isFalse()
    }

    @Test
    fun `텍스트 · 선택 element 가 있는 텍스트 · 빈 곳은 직행하지 않는다`() {
        assertThat(FingerPenTouch.routesToEngine(HitTarget.Text)).isFalse()
        assertThat(FingerPenTouch.routesToEngine(HitTarget.TextWithElementSelected)).isFalse()
        assertThat(FingerPenTouch.routesToEngine(HitTarget.Empty)).isFalse()
    }

    @Test(expected = IllegalArgumentException::class)
    fun `핸들 grab 을 미선택으로 만들 수 없다`() {
        HitTarget.Element(ElementId("el-1"), HandlePosition.TOP_LEFT, base, selected = false)
    }
}
