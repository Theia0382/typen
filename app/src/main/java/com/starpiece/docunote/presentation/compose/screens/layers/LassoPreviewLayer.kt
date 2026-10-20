package com.starpiece.docunote.presentation.compose.screens.layers

import android.graphics.Paint
import android.graphics.Path
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import com.starpiece.docunote.application.viewmodel.element.LassoPathState
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.presentation.layout.pageLocalToContentPx
import com.starpiece.docunote.presentation.rendering.InputCoordinateResolver

/**
 * 진행 중 올가미 경로 — 소유 페이지 원점 위에 page-local 점을 잇는 점선(손 떼기 전이라 닫지 않는다).
 *
 * 경로 · 배율은 그리기 단계에서 읽는다 — 점이 프레임마다 늘어도 이 Composable 은 다시 구성되지 않는다. 소유 페이지 원점이
 * 해상되지 않으면(문서에서 빠진 페이지) 그리지 않는다.
 *
 * @param lassoPath 진행 중 경로(없으면 그리지 않는다).
 * @param document 원점 해상 대상 문서.
 * @param inputCoordinateResolver 소유 페이지 원점(content px) 해상.
 * @param dpi 화면 dpi.
 * @param scaleProvider 표시 시점 배율 — 점선 규격의 dp 고정.
 */
@Composable
internal fun LassoPreviewLayer(
    lassoPath: () -> LassoPathState?,
    document: Document,
    inputCoordinateResolver: InputCoordinateResolver,
    dpi: Float,
    scaleProvider: () -> Float,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val paint = remember { Paint().apply { isAntiAlias = true; style = Paint.Style.STROKE; color = LASSO_CHROME_ARGB } }
    val path = remember { Path() }
    Canvas(modifier = modifier) {
        val state = lassoPath() ?: return@Canvas
        if (state.points.size < 2) return@Canvas
        val origin = inputCoordinateResolver.pageOriginContentPx(document, state.ownerPageId, dpi) ?: return@Canvas
        val chrome = lassoDashChrome(density, scaleProvider())
        drawIntoCanvas { canvas ->
            path.rewind()
            state.points.forEachIndexed { index, point ->
                // page-local 점 → content px 는 위치 합성 함수 하나로(원점 가산을 여기서 조립하지 않는다).
                val p = pageLocalToContentPx(point, origin, dpi)
                if (index == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
            applyDash(paint, chrome)
            canvas.nativeCanvas.drawPath(path, paint)
        }
    }
}
