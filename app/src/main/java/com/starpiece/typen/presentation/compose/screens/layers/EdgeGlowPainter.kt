package com.starpiece.typen.presentation.compose.screens.layers

import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LightingColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.animation.core.Easing
import com.starpiece.typen.document.PageSide
import com.starpiece.typen.viewport.RectPx
import com.starpiece.typen.document.Px

/**
 * 사각형 한 변 위의 빛 선분 (content px) — [rect] 의 [side] 위 구간 [from]..[to] 에서 나와 [rect] 밖에만 번진다.
 *
 * 구간 좌표는 왼쪽 · 오른쪽 변이면 y, 위 · 아래 변이면 x 다. [side] 는 페이지가 아닌 임의 사각형의 변으로 쓴다(네 값 ·
 * 의미가 같아 같은 enum 을 쓴다).
 *
 * @property rect 빛이 바깥에 놓이는 사각형 (content px) — 빛은 이 사각형 안을 칠하지 않는다.
 * @property side 선분이 놓인 [rect] 의 변.
 * @property from 구간 시작 (content px).
 * @property to 구간 끝 (content px). [from] 과 같으면 점 하나에서 나오는 원형 빛이다.
 * @property alpha 이 선분 빛 전체에 곱하는 배율 (0..1 — 페이드 등). 0 이하이면 그리지 않는다.
 */
internal data class EdgeGlowSegment(
    val rect: RectPx,
    val side: PageSide,
    val from: Px,
    val to: Px,
    val alpha: Float
)

/**
 * 세로 변(왼쪽 · 오른쪽)인가 — [EdgeGlowSegment] 의 구간 좌표가 y 인 변이다(가로 변은 x). 선분을 만드는 쪽과 그리는 쪽이 같은
 * 판정을 쓴다.
 */
internal fun PageSide.isVerticalEdge(): Boolean = this == PageSide.LEFT || this == PageSide.RIGHT

/** 감쇠 셰이더 정지점 수 — 정지점 사이 선형 보간 오차가 8비트 알파(정점 0.8) 0.5 단계 미만이 되는 수(16 개면 0.385 단계). */
internal const val EDGE_GLOW_STOP_COUNT: Int = 16

/**
 * 빛 감쇠 — 선분까지 거리 비 [t] = d / 반지름 의 세기 `1 − easing(t)`. [t] ≤ 0 이면 1, [t] ≥ 1 이면 0 이다.
 *
 * ease-out 곡선을 넣으면 선분 바로 바깥에서 빠르게 옅어지고 반지름 끝에서 0 에 기울기 0 으로 붙는다 — 바깥 경계가 보이지 않는다.
 *
 * @param t 거리 비.
 * @param easing 감쇠 곡선 (0 → 0, 1 → 1).
 * @return 세기 (0..1).
 */
internal fun edgeGlowFalloff(t: Float, easing: Easing): Float = when {
    t <= 0f -> 1f
    t >= 1f -> 0f
    else -> 1f - easing.transform(t)
}

/**
 * 감쇠 셰이더 정지점의 회색 값 — i 번째(0..[EDGE_GLOW_STOP_COUNT] − 1)는 `round(255 × edgeGlowFalloff(i / 15))`, 위치는 i / 15 다.
 *
 * @param easing 감쇠 곡선.
 * @return 정지점 회색 값 (0..255, 거리 0 에서 반지름 끝 순).
 */
internal fun edgeGlowStopGrays(easing: Easing): IntArray {
    val last = (EDGE_GLOW_STOP_COUNT - 1).toFloat()
    return IntArray(EDGE_GLOW_STOP_COUNT) { i -> (255f * edgeGlowFalloff(i / last, easing) + 0.5f).toInt() }
}

/**
 * 선분들의 빛을 그린다 — 점마다 "선분까지 거리 d" 의 감쇠 `edgeGlowFalloff(d / 반지름)` 에 [EdgeGlowSegment.alpha] 를 곱한 값의
 * **선분별 최댓값**을 정점 알파로 곱해 한 색으로 칠한다. 빛은 선분의 사각형 밖에만 놓인다.
 *
 * # 모양
 *
 * 선분 하나의 빛은 구간 옆 띠(바깥 방향으로 옅어짐)와 구간 두 끝점의 원(끝점에서 둥글게 옅어짐)이다. 감쇠가 거리에 대해
 * 줄어들기만 하므로 "선분별 최댓값" 은 "가장 가까운 선분까지 거리의 감쇠" 와 같다 — 그래서 두 변이 모서리에서 만나면 빛이 모서리를
 * 사분원으로 돌아 이어지고, 두 선분의 배율이 달라도(한쪽이 페이드 중) 밝은 쪽이 남을 뿐 겹친 자리가 밝아지지 않는다. 끝점이
 * 사각형 모서리 가까이 있으면 끝 원은 모서리를 둥글게 돌아 옆 변 바깥까지 번진다(사각형 밖으로만 자르므로).
 *
 * # 최댓값 합성
 *
 * 조각(띠 · 끝 원)을 겹쳐 그리고 겹친 자리에는 큰 값을 남긴다. 오프스크린 층을 불투명 검정으로 채운 뒤 세기를 불투명 회색으로
 * 그리면 `BlendMode.LIGHTEN` 은 화소마다 `max(원본, 대상)` 이다(원본 · 대상이 모두 불투명일 때만 성립한다). 그래서
 * - 선분 배율은 `Paint.alpha` 가 아니라 RGB 만 곱하는 [LightingColorFilter] 로 준다(원본이 반투명이면 최댓값이 아니다),
 * - 안티에일리어스를 쓰지 않는다(가장자리 부분 덮음도 원본을 반투명하게 만든다). 겹친 조각은 맞닿는 자리에서 같은 값이라
 *   화소 경계 맞춤이 보이지 않는다.
 * 층을 닫을 때 색 행렬이 회색을 알파(× 정점 알파)로, RGB 를 칠할 색으로 바꾼다 — 검정(세기 0)은 투명이 된다.
 *
 * # 할당
 *
 * 셰이더는 생성 시 단위 반지름 · 원점 기준으로 한 번 만들고 local matrix 를 바꾸지 않는다(행렬을 바꾸면 native 셰이더를 다시
 * 만든다). 위치 · 반지름은 조각마다 canvas 변환으로 준다. 배율 필터는 256 단계를 지연 생성해 다시 쓰고, 합성 필터는 색 · 정점
 * 알파가 바뀔 때만 다시 만든다 — 같은 색이면 프레임마다 생성하는 객체가 없다.
 *
 * 그리기 스레드 하나에서만 쓴다(상태 있는 캐시).
 *
 * @param easing 감쇠 곡선 — 생성 시 셰이더 정지점([edgeGlowStopGrays])으로 굳는다.
 */
internal class EdgeGlowPainter(easing: Easing) {

    private val bandPaint: Paint
    private val capPaint: Paint
    private val layerPaint = Paint()
    private val scaleFilters = arrayOfNulls<LightingColorFilter>(256)
    private var layerColor = 0
    private var layerPeakAlpha = Float.NaN

    init {
        val grays = edgeGlowStopGrays(easing)
        val colors = IntArray(grays.size) { Color.rgb(grays[it], grays[it], grays[it]) }
        val last = (grays.size - 1).toFloat()
        val positions = FloatArray(grays.size) { it / last }
        // 단위 셰이더 — 띠는 원점에서 +x 로 1 만큼, 끝 원은 원점 중심 반지름 1. 그 밖은 마지막 정지점(검정)이다.
        bandPaint = piecePaint(LinearGradient(0f, 0f, 1f, 0f, colors, positions, Shader.TileMode.CLAMP))
        capPaint = piecePaint(RadialGradient(0f, 0f, 1f, colors, positions, Shader.TileMode.CLAMP))
    }

    /**
     * [segments] 의 빛을 [canvas] 에 그린다.
     *
     * @param canvas 그릴 캔버스 (content px 좌표).
     * @param segments 빛 선분 — 배율 0 이하인 선분은 건너뛴다.
     * @param radiusPx 빛 반지름 (content px) — 선분에서 이 거리에서 세기가 0 이 된다. 0 이하이면 그리지 않는다.
     * @param peakAlpha 선분 위(거리 0) 알파 (0..1).
     * @param color 칠할 색 (ARGB — 알파는 무시하고 [peakAlpha] 를 쓴다).
     */
    fun draw(canvas: Canvas, segments: List<EdgeGlowSegment>, radiusPx: Px, peakAlpha: Float, color: Int) {
        // Canvas 의 그리기 · 맞춤 좌표(px) 산식에 바로 쓴다.
        val radius = radiusPx.value
        if (radius <= 0f) return
        var left = Float.POSITIVE_INFINITY
        var top = Float.POSITIVE_INFINITY
        var right = Float.NEGATIVE_INFINITY
        var bottom = Float.NEGATIVE_INFINITY
        for (segment in segments) {
            if (scaleLevel(segment.alpha) == 0) continue
            val lo = minOf(segment.from.value, segment.to.value) - radius
            val hi = maxOf(segment.from.value, segment.to.value) + radius
            val edge = edgeCoordinate(segment).value
            // 변 방향은 구간 ± 반지름, 변에 수직은 변 ± 반지름(끝 원이 모서리를 돌아 안쪽 좌표로 넘는 몫 포함).
            if (segment.side.isVerticalEdge()) {
                left = minOf(left, edge - radius); right = maxOf(right, edge + radius)
                top = minOf(top, lo); bottom = maxOf(bottom, hi)
            } else {
                left = minOf(left, lo); right = maxOf(right, hi)
                top = minOf(top, edge - radius); bottom = maxOf(bottom, edge + radius)
            }
        }
        if (left > right) return

        updateLayerFilter(color, peakAlpha)
        val layer = canvas.saveLayer(left, top, right, bottom, layerPaint)
        canvas.drawColor(Color.BLACK)
        for (segment in segments) {
            val level = scaleLevel(segment.alpha)
            if (level == 0) continue
            val filter = scaleFilter(level)
            bandPaint.colorFilter = filter
            capPaint.colorFilter = filter
            drawSegment(canvas, segment, radiusPx)
        }
        canvas.restoreToCount(layer)
    }

    private fun drawSegment(canvas: Canvas, segment: EdgeGlowSegment, radiusPx: Px) {
        // Canvas 의 그리기 좌표(px) 산식에 바로 쓴다.
        val radius = radiusPx.value
        val from = minOf(segment.from.value, segment.to.value)
        val to = maxOf(segment.from.value, segment.to.value)
        val edge = edgeCoordinate(segment).value
        val rect = segment.rect
        canvas.save()
        canvas.clipOutRect(rect.left.value, rect.top.value, rect.right.value, rect.bottom.value)

        // 띠 — 변 위 점으로 옮기고 바깥 방향이 +x 가 되게 돌린 뒤 반지름 배율. 단위 좌표에서 x 0..1 이 바깥 방향 거리,
        //   y 는 변 방향 좌표 / 반지름이다(돌림에 따라 부호가 바뀐다).
        canvas.save()
        when (segment.side) {
            PageSide.RIGHT -> {
                canvas.translate(edge, 0f)
                canvas.scale(radius, radius)
                canvas.drawRect(0f, from / radius, 1f, to / radius, bandPaint)
            }
            PageSide.BOTTOM -> {
                canvas.translate(0f, edge)
                canvas.rotate(90f)
                canvas.scale(radius, radius)
                canvas.drawRect(0f, -to / radius, 1f, -from / radius, bandPaint)
            }
            PageSide.LEFT -> {
                canvas.translate(edge, 0f)
                canvas.rotate(180f)
                canvas.scale(radius, radius)
                canvas.drawRect(0f, -to / radius, 1f, -from / radius, bandPaint)
            }
            PageSide.TOP -> {
                canvas.translate(0f, edge)
                canvas.rotate(270f)
                canvas.scale(radius, radius)
                canvas.drawRect(0f, from / radius, 1f, to / radius, bandPaint)
            }
        }
        canvas.restore()

        // 끝 원 — 두 끝점 중심, 반지름 밖은 셰이더가 검정이라 최댓값 합성에 영향이 없다.
        if (segment.side.isVerticalEdge()) {
            drawCap(canvas, Px(edge), Px(from), radiusPx)
            drawCap(canvas, Px(edge), Px(to), radiusPx)
        } else {
            drawCap(canvas, Px(from), Px(edge), radiusPx)
            drawCap(canvas, Px(to), Px(edge), radiusPx)
        }
        canvas.restore()
    }

    private fun drawCap(canvas: Canvas, x: Px, y: Px, radius: Px) {
        canvas.save()
        canvas.translate(x.value, y.value)
        canvas.scale(radius.value, radius.value)
        canvas.drawRect(-1f, -1f, 1f, 1f, capPaint)
        canvas.restore()
    }

    private fun updateLayerFilter(color: Int, peakAlpha: Float) {
        val peak = peakAlpha.coerceIn(0f, 1f)
        if (layerPaint.colorFilter != null && color == layerColor && peak == layerPeakAlpha) return
        // 층 화소(불투명 회색 g)를 알파 g × peak, RGB 는 칠할 색으로 — 오프셋 열은 0..255 단위다.
        layerPaint.colorFilter = ColorMatrixColorFilter(
            ColorMatrix(
                floatArrayOf(
                    0f, 0f, 0f, 0f, Color.red(color).toFloat(),
                    0f, 0f, 0f, 0f, Color.green(color).toFloat(),
                    0f, 0f, 0f, 0f, Color.blue(color).toFloat(),
                    peak, 0f, 0f, 0f, 0f
                )
            )
        )
        layerColor = color
        layerPeakAlpha = peak
    }

    private fun scaleFilter(level: Int): LightingColorFilter =
        scaleFilters[level] ?: LightingColorFilter(Color.rgb(level, level, level), 0).also { scaleFilters[level] = it }

    private companion object {
        fun piecePaint(shader: Shader): Paint = Paint().apply {
            isAntiAlias = false
            style = Paint.Style.FILL
            blendMode = BlendMode.LIGHTEN
            this.shader = shader
        }

        /** 배율(0..1)의 8비트 단계 — 0 이면 그리지 않는다. */
        fun scaleLevel(alpha: Float): Int = (alpha.coerceIn(0f, 1f) * 255f + 0.5f).toInt()

        /** 선분이 놓인 변의 좌표 — 세로 변은 x, 가로 변은 y. */
        fun edgeCoordinate(segment: EdgeGlowSegment): Px = when (segment.side) {
            PageSide.LEFT -> segment.rect.left
            PageSide.TOP -> segment.rect.top
            PageSide.RIGHT -> segment.rect.right
            PageSide.BOTTOM -> segment.rect.bottom
        }
    }
}
