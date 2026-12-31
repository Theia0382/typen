package com.starpiece.typen.core.document.body

import com.starpiece.typen.core.document.stroke.StrokePoint

/**
 * 브러시 엔진이 읽는 점 열 — 위치는 만들 때 준 원점에 상대 좌표를 더한 EMU 로 돌려준다. 원점이 그 획의 원점이면
 * page-local 절대 EMU 다.
 *
 * 원본([StrokeBody]) · LOD([StrokeLod]) · 진행 중 획(절대 점 목록)이 같은 엔진으로 그려지도록 출처를 감춘다.
 * 상대 좌표 출처의 절대 위치는 원점과 상대 좌표를 `Long` 으로 한 번 더한 값이다 — 원점과 상대 좌표를 따로 매체
 * 단위로 바꿔 더하지 않는다(반올림이 달라진다). 예외는 화면 강조 글로우 하나다: 위치와 무관한 경로를 만들어 다시 쓰려고
 * 원점 0 으로 만든 점 열(획 원점 기준 상대 EMU)을 쓰고, 원점은 그릴 때 따로 옮긴다 — 차는 부동소수 반올림 수준이고
 * 잉크 · 판정 · 저장 · 출력은 이 예외를 쓰지 않는다.
 */
interface StrokePointSource {

    /** 점 수. */
    val size: Int

    /** [i] 번째 점의 X — 원점 + 상대 EMU(원점이 그 획의 원점이면 page-local 절대 EMU). */
    fun xEmu(i: Int): Long

    /** [i] 번째 점의 Y — 원점 + 상대 EMU(원점이 그 획의 원점이면 page-local 절대 EMU). */
    fun yEmu(i: Int): Long

    /** [i] 번째 점의 필압(0.0 ~ 1.0). */
    fun pressure(i: Int): Float

    companion object {
        /** 절대 EMU 점 목록 그대로 — 진행 중 획. */
        fun ofAbsolute(points: List<StrokePoint>): StrokePointSource = AbsolutePointSource(points)
    }
}

private class AbsolutePointSource(private val points: List<StrokePoint>) : StrokePointSource {
    override val size: Int get() = points.size
    override fun xEmu(i: Int): Long = points[i].x
    override fun yEmu(i: Int): Long = points[i].y
    override fun pressure(i: Int): Float = points[i].pressure
}
