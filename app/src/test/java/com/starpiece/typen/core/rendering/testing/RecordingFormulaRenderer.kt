package com.starpiece.typen.core.rendering.testing

import android.graphics.Canvas
import com.starpiece.typen.document.FormulaLayout
import com.starpiece.typen.document.Px
import com.starpiece.typen.core.rendering.FormulaRenderer
import com.starpiece.typen.core.rendering.RenderMediaContext

/**
 * 호출 인자를 기록하는 [FormulaRenderer] — 텍스트 렌더러 · 렌더 스택을 만드는 테스트가 실제 글리프 폰트 없이 쓴다.
 *
 * 그리지 않는다. 텍스트 렌더러가 수식 segment 를 이 렌더러에 넘겼는지와 그 인자(결과 · 원점 · 글자 색 · dpi)를 [calls] 로
 * 단언한다.
 */
class RecordingFormulaRenderer : FormulaRenderer {

    /** 한 번의 [render] 호출. */
    data class Call(val layout: FormulaLayout, val originX: Float, val baselineY: Float, val runColor: Int, val dpi: Float)

    val calls = mutableListOf<Call>()

    override fun render(
        canvas: Canvas,
        layout: FormulaLayout,
        originX: Px,
        baselineY: Px,
        runColor: Int,
        mediaContext: RenderMediaContext,
    ) {
        calls += Call(layout, originX.value, baselineY.value, runColor, mediaContext.dpi)
    }
}
