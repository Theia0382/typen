package com.starpiece.docunote.presentation.rendering.util

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path

/**
 * 구멍 뚫린 dim 그리기 — 바깥 도형을 칠하되 구멍들을 뺀다(EvenOdd). 화면 dim 소비자(이미지 배치 모드 · 스포이드 · 자르기
 * 미리보기)가 이 하나를 쓴다(ADR-0278). 색은 소비자가 테마에서 해상해 넘긴다
 * ([com.starpiece.docunote.presentation.compose.theme.dimColor]).
 *
 * Compose 쪽 소비자는 `drawContext.canvas.nativeCanvas` 로 부른다. 인스턴스가 칠하기 Paint 와 바깥 · 구멍을 합치는 Path 를
 * 재사용하므로 그리는 쪽이 하나씩 쥔다 — 같은 스레드에서만 쓴다. 바깥 · 구멍 도형 경로는 호출자 몫이다 — [rectPath] ·
 * [polygonPath] 에 재사용할 `out` 을 넘기면 프레임마다 경로를 새로 만들지 않는다.
 *
 * 구멍끼리 겹치면 겹친 곳이 다시 칠해진다(EvenOdd) — 소비자는 겹치지 않는 구멍을 넘긴다(페이지 사각형 · 고를 영역 ·
 * source rect 하나 · crop rect 하나).
 */
class DimOverlay {

    private val paint = Paint().apply {
        style = Paint.Style.FILL
        isAntiAlias = true
    }

    private val combined = Path()

    /**
     * [outer] 를 [colorArgb] 로 칠하되 [holes] 를 뚫는다. 좌표는 [canvas] 의 현재 좌표계.
     *
     * @param canvas 그릴 Canvas.
     * @param outer 칠할 바깥 도형.
     * @param holes 뚫을 도형들(서로 겹치지 않게).
     * @param colorArgb dim 색(ARGB, 농도 포함).
     */
    fun draw(canvas: Canvas, outer: Path, holes: List<Path>, colorArgb: Int) {
        combined.reset()
        combined.fillType = Path.FillType.EVEN_ODD
        combined.addPath(outer)
        holes.forEach { combined.addPath(it) }
        paint.color = colorArgb
        canvas.drawPath(combined, paint)
    }

    companion object {
        /** 축 정렬 사각형 경로 — 바깥 · 구멍을 사각형으로 만드는 소비자용. [out] 을 비우고 채워 돌려준다. */
        fun rectPath(left: Float, top: Float, right: Float, bottom: Float, out: Path = Path()): Path = out.apply {
            reset()
            addRect(left, top, right, bottom, Path.Direction.CW)
        }

        /**
         * 꼭짓점을 차례로 이은 닫힌 다각형 경로 — [points] 는 `x0, y0, x1, y1, …`(`Matrix.mapPoints` 와 같은 배치, 꼭짓점 3개
         * 이상). [out] 을 비우고 채워 돌려준다.
         */
        fun polygonPath(points: FloatArray, out: Path = Path()): Path = out.apply {
            reset()
            moveTo(points[0], points[1])
            for (i in 2 until points.size step 2) lineTo(points[i], points[i + 1])
            close()
        }
    }
}
