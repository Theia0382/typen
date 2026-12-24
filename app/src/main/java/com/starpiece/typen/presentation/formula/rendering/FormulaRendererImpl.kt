package com.starpiece.typen.presentation.formula.rendering

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import com.starpiece.typen.core.document.formula.FormulaCurveCommand
import com.starpiece.typen.core.document.formula.FormulaFillRule
import com.starpiece.typen.core.document.formula.FormulaGeometry
import com.starpiece.typen.core.document.formula.FormulaItem
import com.starpiece.typen.core.document.formula.FormulaLayout
import com.starpiece.typen.core.document.formula.FormulaPaint
import com.starpiece.typen.core.document.formula.FormulaStroke
import com.starpiece.typen.core.document.geometry.CoordinateSystem
import com.starpiece.typen.presentation.layout.PaintPoolRole
import com.starpiece.typen.presentation.rendering.FormulaRenderer
import com.starpiece.typen.presentation.rendering.RenderMediaContext
import com.starpiece.typen.presentation.rendering.util.LinePaintConfigurator

/**
 * [FormulaRenderer] 표준 구현.
 *
 * - 원점: `save` → `translate(originX, baselineY)` 뒤 수식 좌표(EMU → px)만 쓰고 끝에 `restore`.
 * - 글리프 묶음: `drawGlyphs` 한 번 — 폰트는 [FormulaGlyphFonts], 크기 · 위치는 EMU → px, 색은 칠. 텍스트 플래그는 본문
 *   래스터와 같은 [PaintPoolRole.RASTER] 값이다(글리프 위치의 정수 px 스냅 없음).
 * - 도형: 도형 원점으로 `translate` 한 뒤 선 · 곡선은 `drawPath`(선 끝 · 연결 · 점선을 한 경로로), 채운 사각형은 `drawRect`.
 *   선 끝 · 연결 대응은 [LinePaintConfigurator.paintCap] · [LinePaintConfigurator.paintJoin]. 점선 간격은 [dashIntervals].
 * - 그룹: 변환을 `concat`(선형 부분은 그대로, 평행 이동만 EMU → px), clip 이면 그 경로로 `clipPath`.
 * - 칠: [FormulaPaint.RunColor] 는 인자 글자 색, [FormulaPaint.Solid] 는 그 색(ADR-0284).
 *
 * EMU → px 는 [CoordinateSystem.emuToPixel] 만 쓴다. 상태가 없다 — `Paint` · 경로는 호출마다 만든다.
 */
class FormulaRendererImpl(private val fonts: FormulaGlyphFonts) : FormulaRenderer {

    override fun render(
        canvas: Canvas,
        layout: FormulaLayout,
        originX: Float,
        baselineY: Float,
        runColor: Int,
        mediaContext: RenderMediaContext,
    ) {
        val pass = Pass(canvas, runColor, mediaContext.dpi)
        canvas.save()
        canvas.translate(originX, baselineY)
        pass.items(layout.items)
        canvas.restore()
    }

    /** 한 번의 렌더 — 매체 dpi · 글자 색 · 재사용하는 Paint 를 묶는다. */
    private inner class Pass(val canvas: Canvas, val runColor: Int, val dpi: Float) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        fun px(emu: Long): Float = CoordinateSystem.emuToPixel(emu, dpi)

        fun color(p: FormulaPaint): Int = when (p) {
            FormulaPaint.RunColor -> runColor
            is FormulaPaint.Solid -> p.argb
        }

        fun items(items: List<FormulaItem>) = items.forEach { item ->
            when (item) {
                is FormulaItem.Glyphs -> glyphs(item)
                is FormulaItem.Shape -> shape(item)
                is FormulaItem.Group -> group(item)
            }
        }

        fun glyphs(g: FormulaItem.Glyphs) {
            val positions = FloatArray(g.glyphIds.size * 2)
            for (i in g.glyphIds.indices) {
                positions[i * 2] = px(g.xs[i])
                positions[i * 2 + 1] = px(g.ys[i])
            }
            paint.reset()
            paint.isAntiAlias = true
            paint.style = Paint.Style.FILL
            paint.isLinearText = PaintPoolRole.RASTER.linearText
            paint.isSubpixelText = PaintPoolRole.RASTER.subpixelText
            paint.color = color(g.paint)
            paint.textSize = px(g.size)
            canvas.drawGlyphs(g.glyphIds.toIntArray(), 0, positions, 0, g.glyphIds.size, fonts.fontOf(g.font), paint)
        }

        fun shape(s: FormulaItem.Shape) {
            canvas.save()
            canvas.translate(px(s.x), px(s.y))
            s.fill?.let { fill ->
                paint.reset()
                paint.isAntiAlias = true
                paint.style = Paint.Style.FILL
                paint.color = color(fill)
                when (val geometry = s.geometry) {
                    is FormulaGeometry.Rect -> canvas.drawRect(0f, 0f, px(geometry.width), px(geometry.height), paint)
                    else -> canvas.drawPath(path(geometry, s.fillRule), paint)
                }
            }
            s.stroke?.let { stroke ->
                strokePaint(stroke)
                canvas.drawPath(path(s.geometry, s.fillRule), paint)
            }
            canvas.restore()
        }

        fun group(g: FormulaItem.Group) {
            canvas.save()
            val t = g.transform
            canvas.concat(
                Matrix().apply {
                    setValues(
                        floatArrayOf(
                            t.sx.toFloat(), t.kx.toFloat(), px(t.tx),
                            t.ky.toFloat(), t.sy.toFloat(), px(t.ty),
                            0f, 0f, 1f,
                        )
                    )
                }
            )
            g.clip?.let { canvas.clipPath(path(it, FormulaFillRule.NON_ZERO)) }
            items(g.items)
            canvas.restore()
        }

        fun strokePaint(stroke: FormulaStroke) {
            paint.reset()
            paint.isAntiAlias = true
            paint.style = Paint.Style.STROKE
            paint.color = color(stroke.paint)
            paint.strokeWidth = px(stroke.thickness)
            paint.strokeCap = LinePaintConfigurator.paintCap(stroke.cap)
            paint.strokeJoin = LinePaintConfigurator.paintJoin(stroke.join)
            paint.strokeMiter = stroke.miterLimit.toFloat()
            paint.pathEffect = dashIntervals(stroke.dash, dpi)?.let { DashPathEffect(it, px(stroke.dashPhase)) }
        }

        fun path(geometry: FormulaGeometry, fillRule: FormulaFillRule): Path = Path().apply {
            fillType = when (fillRule) {
                FormulaFillRule.NON_ZERO -> Path.FillType.WINDING
                FormulaFillRule.EVEN_ODD -> Path.FillType.EVEN_ODD
            }
            when (geometry) {
                is FormulaGeometry.Line -> {
                    moveTo(0f, 0f)
                    lineTo(px(geometry.dx), px(geometry.dy))
                }
                is FormulaGeometry.Rect -> addRect(0f, 0f, px(geometry.width), px(geometry.height), Path.Direction.CW)
                is FormulaGeometry.Curve -> geometry.commands.forEach { c ->
                    when (c) {
                        is FormulaCurveCommand.MoveTo -> moveTo(px(c.x), px(c.y))
                        is FormulaCurveCommand.LineTo -> lineTo(px(c.x), px(c.y))
                        is FormulaCurveCommand.CubicTo -> cubicTo(px(c.x1), px(c.y1), px(c.x2), px(c.y2), px(c.x3), px(c.y3))
                        FormulaCurveCommand.Close -> close()
                    }
                }
            }
        }
    }

    internal companion object {
        /**
         * 점선 패턴(EMU, 그리기 · 띄우기 반복)을 [DashPathEffect] 간격(px)으로. 비어 있으면 null(실선).
         *
         * 수식 엔진은 개수가 홀수인 패턴(`dash: (1pt, 2pt, 3pt)` · `(0pt,)`)도 그대로 넘긴다 — SVG · PDF 처럼 목록을 두 번
         * 이어 짝수로 만든다. [DashPathEffect] 는 짝수 개(2 개 이상)의 간격만 받는다 — 하나뿐이면 생성자가 예외를 던진다.
         */
        fun dashIntervals(dash: List<Long>, dpi: Float): FloatArray? {
            if (dash.isEmpty()) return null
            val once = FloatArray(dash.size) { CoordinateSystem.emuToPixel(dash[it], dpi) }
            return if (once.size % 2 == 0) once else once + once
        }
    }
}
