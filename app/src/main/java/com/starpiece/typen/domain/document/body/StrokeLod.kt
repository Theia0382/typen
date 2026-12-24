package com.starpiece.typen.domain.document.body

/**
 * 획 LOD — 획 원본([StrokeBody])에서 [LodFactory.strokeLod] 로 결정론적으로 만든 저용량 상세판. 원본이 메모리에
 * 없을 때 화면이 원본 대신 같은 브러시 엔진으로 그린다.
 *
 * 좌표는 원본과 같은 element-local 상대 EMU(`Int`), 필압은 8 bit 양자화 값이다. 배열은 밖으로 내보내지 않는다 —
 * 문서 값 · Undo 스냅샷이 같은 인스턴스를 공유하므로 내보내지 않는 것이 변이를 막는 방벽이다.
 */
class StrokeLod @StrokeLodConstructor constructor(
    private val xs: IntArray,
    private val ys: IntArray,
    private val pressures: ByteArray,
) {

    init {
        require(xs.size == ys.size && xs.size == pressures.size) {
            "StrokeLod arrays must be the same size (x=${xs.size}, y=${ys.size}, p=${pressures.size})"
        }
    }

    /** 점 수. 점 없는 원본의 LOD 는 0 이다. */
    val size: Int get() = xs.size

    /** [i] 번째 점의 상대 EMU X. */
    fun x(i: Int): Int = xs[i]

    /** [i] 번째 점의 상대 EMU Y. */
    fun y(i: Int): Int = ys[i]

    /** [i] 번째 점의 양자화 필압 단계(0 ~ [LodFactory.PRESSURE_STEPS]). */
    fun pressureStep(i: Int): Int = pressures[i].toInt() and 0xFF

    /** [i] 번째 점의 필압 — 양자화 단계를 [LodFactory.PRESSURE_STEPS] 로 나눈 값(0.0 ~ 1.0). */
    fun pressure(i: Int): Float = pressureStep(i) / LodFactory.PRESSURE_STEPS.toFloat()

    /** [other] 와 좌표 · 필압이 모두 같은가. */
    fun contentEquals(other: StrokeLod): Boolean =
        xs.contentEquals(other.xs) && ys.contentEquals(other.ys) && pressures.contentEquals(other.pressures)
}
