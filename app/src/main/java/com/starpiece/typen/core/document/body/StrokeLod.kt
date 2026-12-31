package com.starpiece.typen.core.document.body

import com.starpiece.typen.core.document.geometry.PointEMU

/**
 * 획 LOD — 획 원본([StrokeBody])에서 결정론적으로 만든 저용량 상세판. 원본이 메모리에 없을 때 화면이 원본 대신 같은
 * 브러시 엔진으로 그린다. 만드는 자리는 [StrokeLodFactory] 다.
 *
 * 좌표는 원본과 같은 element-local 상대 EMU(`Int`), 필압은 8 bit 양자화 값이다.
 */
interface StrokeLod {

    /** 점 수. 점 없는 원본의 LOD 는 0 이다. */
    val size: Int

    /** [i] 번째 점의 상대 EMU X. */
    fun x(i: Int): Int

    /** [i] 번째 점의 상대 EMU Y. */
    fun y(i: Int): Int

    /** [i] 번째 점의 양자화 필압 단계(0 ~ [PRESSURE_STEPS]). */
    fun pressureStep(i: Int): Int

    /** [i] 번째 점의 필압 — 양자화 단계를 [PRESSURE_STEPS] 로 나눈 값(0.0 ~ 1.0). */
    fun pressure(i: Int): Float = pressureStep(i) / PRESSURE_STEPS.toFloat()

    /** [other] 와 점 수 · 좌표 · 필압이 모두 같은가. */
    fun contentEquals(other: StrokeLod): Boolean =
        size == other.size && (0 until size).all { x(it) == other.x(it) && y(it) == other.y(it) && pressureStep(it) == other.pressureStep(it) }

    /** LOD 점 열 — [origin] 은 점에 더할 원점(보통 그 획 element 의 원점 = bounds 좌상단, 화면 강조 글로우는 0). */
    fun pointSource(origin: PointEMU): StrokePointSource = LodPointSource(this, origin)

    companion object {
        /** 필압 양자화 단계 수 — 0 ~ 255 (8 bit). */
        const val PRESSURE_STEPS: Int = 255
    }
}

private class LodPointSource(private val lod: StrokeLod, private val origin: PointEMU) : StrokePointSource {
    override val size: Int get() = lod.size
    override fun xEmu(i: Int): Long = origin.x + lod.x(i)
    override fun yEmu(i: Int): Long = origin.y + lod.y(i)
    override fun pressure(i: Int): Float = lod.pressure(i)
}
