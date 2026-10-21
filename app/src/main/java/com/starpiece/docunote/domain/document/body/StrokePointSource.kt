package com.starpiece.docunote.domain.document.body

import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.model.PointEMU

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
}

/** [StrokePointSource] 를 만드는 자리. */
object StrokePoints {

    /** 원본 점 열 — [origin] 은 점에 더할 원점(보통 그 획 element 의 원점 = bounds 좌상단, 화면 강조 글로우는 0). */
    fun of(body: StrokeBody, origin: PointEMU): StrokePointSource = BodySource(body.points, origin)

    /** LOD 점 열 — [origin] 은 점에 더할 원점(보통 그 획 element 의 원점 = bounds 좌상단, 화면 강조 글로우는 0). */
    fun of(lod: StrokeLod, origin: PointEMU): StrokePointSource = LodSource(lod, origin)

    /** 절대 EMU 점 목록 그대로 — 진행 중 획. */
    fun ofAbsolute(points: List<StrokePoint>): StrokePointSource = AbsoluteSource(points)

    private class BodySource(private val points: List<StrokePoint>, private val origin: PointEMU) : StrokePointSource {
        override val size: Int get() = points.size
        override fun xEmu(i: Int): Long = origin.x + points[i].x
        override fun yEmu(i: Int): Long = origin.y + points[i].y
        override fun pressure(i: Int): Float = points[i].pressure
    }

    private class LodSource(private val lod: StrokeLod, private val origin: PointEMU) : StrokePointSource {
        override val size: Int get() = lod.size
        override fun xEmu(i: Int): Long = origin.x + lod.x(i)
        override fun yEmu(i: Int): Long = origin.y + lod.y(i)
        override fun pressure(i: Int): Float = lod.pressure(i)
    }

    private class AbsoluteSource(private val points: List<StrokePoint>) : StrokePointSource {
        override val size: Int get() = points.size
        override fun xEmu(i: Int): Long = points[i].x
        override fun yEmu(i: Int): Long = points[i].y
        override fun pressure(i: Int): Float = points[i].pressure
    }
}

/**
 * [element] 의 점 열(page-local 절대 EMU) — 원본이 이 저장소에 상주하면 원본, 아니면 LOD. 지우개 · 올가미 판정이 함께 쓰는
 * 단일 규칙이다(원본을 읽어 오지 않는다 — 판정은 상주 여부에 따라 원본 또는 저용량 상세판으로 한다).
 *
 * @param element 판정할 획.
 * @return 점 공급.
 */
fun BodyLookup.strokePointsOf(element: StrokeElement): StrokePointSource =
    peek(element.body)?.let { StrokePoints.of(it, element.origin) } ?: StrokePoints.of(element.lod, element.origin)
