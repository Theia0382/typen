package com.starpiece.typen.core.document.body

import com.starpiece.typen.core.document.geometry.PointEMU
import com.starpiece.typen.core.document.image.MediaBytes
import com.starpiece.typen.core.document.stroke.StrokePoint

/**
 * 원본 본문 — 문서 값 밖, 본문 저장소([BodyStore])가 키([BodyKey])로 쥔다.
 *
 * 본문은 자기 키를 참조하지 않는다 — 저장소가 키를 약하게 쥐므로, 본문이 키를 쥐면 키가 영원히 도달 가능해져
 * 원본이 풀리지 않는다.
 */
sealed interface Body {
    /**
     * 이 원본이 메모리에서 차지하는 무게 추정(바이트) — 상주 계획이 쓴다. 획은 점 수 × [StrokeBody.MEMORY_BYTES_PER_POINT],
     * 이미지는 원본 바이트 수.
     */
    fun memoryWeight(): Long = when (this) {
        is StrokeBody -> points.size * StrokeBody.MEMORY_BYTES_PER_POINT
        is MediaBody -> bytes.size.toLong()
    }
}

/**
 * 획 원본 — 점 좌표는 **element-local 상대 EMU** 다: 그 획 element 의 원점(bounds 좌상단)을 뺀 값. 절대 위치는
 * 원점과 상대 좌표를 `Long` 으로 더한 page-local EMU 다([pointSource]).
 *
 * @property points 상대 EMU 점 + 필압 + 시각. 앱이 만드는 획은 비어 있지 않지만, 점 없는 획을 실은 파일도 지금처럼
 *   열리도록 빈 목록을 허용한다(렌더 · 지우개는 점이 모자란 획을 건너뛴다).
 */
class StrokeBody(val points: List<StrokePoint>) : Body {

    /** 원본 점 열 — [origin] 은 점에 더할 원점(보통 그 획 element 의 원점 = bounds 좌상단, 화면 강조 글로우는 0). */
    fun pointSource(origin: PointEMU): StrokePointSource = BodyPointSource(points, origin)

    companion object {

        /**
         * 메모리 위 점 하나의 무게 추정(바이트) — `StrokePoint` 인스턴스와 목록이 쥔 참조 하나. 실측(SM-X910 힙 덤프, 100 쪽
         * 합성 손글씨 문서): 점 999,321 개의 `StrokePoint` 와 점 목록 배열 합 40,292,840 B — 점 하나 약 40.3 B.
         */
        const val MEMORY_BYTES_PER_POINT: Long = 40

        /**
         * 절대 EMU 점 목록에서 [origin] 기준 상대 점의 원본을 만든다 — [pointSource] 의 역방향(점마다 `Long` 뺄셈 한 번).
         *
         * @throws ArithmeticException 뺄셈이 `Long` 범위를 넘는 경우 — 호출자가 자기 문맥의 예외로 바꾼다.
         */
        fun fromAbsolute(points: List<StrokePoint>, origin: PointEMU): StrokeBody =
            StrokeBody(points.map { it.copy(x = Math.subtractExact(it.x, origin.x), y = Math.subtractExact(it.y, origin.y)) })
    }
}

private class BodyPointSource(private val points: List<StrokePoint>, private val origin: PointEMU) : StrokePointSource {
    override val size: Int get() = points.size
    override fun xEmu(i: Int): Long = origin.x + points[i].x
    override fun yEmu(i: Int): Long = origin.y + points[i].y
    override fun pressure(i: Int): Float = points[i].pressure
}

/**
 * 이미지 원본 — 인코딩 바이트(PNG / JPEG / WebP).
 *
 * @property bytes 원본 바이트 — 배열을 내보내지 않고 복사하지 않는다([MediaBytes]).
 */
class MediaBody(val bytes: MediaBytes) : Body
