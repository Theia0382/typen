package com.starpiece.docunote.presentation.layout

import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.RectPx

/**
 * Android Geometry ↔ Domain Geometry 변환 Extension Function
 *
 * Clean Architecture:
 * - Domain Layer (RectPx, PointPx, RectEMU) 는 Platform-agnostic 순수 data class 로 유지
 * - Android Framework (RectF / Rect / PointF) 변환은 Presentation Layer 책임
 * - 본 Extension Function 이 변환 책임을 Presentation Layer 에 보유하여 Domain 순수성을 보존합니다
 *
 * 변환 API:
 * - `rectF.toRectPx()` / `rect.toRectPx()`
 * - `rectPx.toAndroidRectF()`
 * - `pointF.toPointPx()`
 * - `pointPx.toAndroidPointF()`
 * - `rectEMU.toMediaRectF(dpi)`
 *
 * @see com.starpiece.docunote.domain.layout.model.RectPx
 * @see com.starpiece.docunote.domain.layout.model.PointPx
 * @see com.starpiece.docunote.domain.layout.model.RectEMU
 */

// ============================================================================
// RectPx ↔ android.graphics.RectF / android.graphics.Rect
// ============================================================================

/**
 * android.graphics.RectF → Domain RectPx 변환
 *
 * @return RectPx (left/top/right/bottom Float 동등)
 */
fun RectF.toRectPx(): RectPx =
    RectPx(left, top, right, bottom)

/**
 * android.graphics.Rect → Domain RectPx 변환 (Int → Float)
 *
 * @return RectPx (Int 좌표를 Float 으로 승격)
 */
fun Rect.toRectPx(): RectPx =
    RectPx(
        left = left.toFloat(),
        top = top.toFloat(),
        right = right.toFloat(),
        bottom = bottom.toFloat()
    )

/**
 * Domain RectPx → android.graphics.RectF 변환
 *
 * Canvas API (drawRect 등) 호출 직전 사용
 *
 * @return android.graphics.RectF (left/top/right/bottom Float 동등)
 */
fun RectPx.toAndroidRectF(): RectF =
    RectF(left, top, right, bottom)

// ============================================================================
// PointPx ↔ android.graphics.PointF
// ============================================================================

/**
 * android.graphics.PointF → Domain PointPx 변환
 *
 * @return PointPx (x/y Float 동등)
 */
fun PointF.toPointPx(): PointPx =
    PointPx(x, y)

/**
 * Domain PointPx → android.graphics.PointF 변환
 *
 * @return android.graphics.PointF (x/y Float 동등)
 */
fun PointPx.toAndroidPointF(): PointF =
    PointF(x, y)

// ============================================================================
// RectEMU → android.graphics.RectF (매체 DPI 스칼라 변환)
// ============================================================================

/**
 * Domain [RectEMU] → 매체 DPI 기반 android.graphics.RectF(pixel) 변환.
 *
 * 스칼라 변환 패턴([CoordinateSystem.emuToPixel], EMU × dpi / EMU_PER_INCH) 을 4 개 경계에
 * 각각 적용해 조립한다 — 자기 산식은 없고 개별 스칼라 변환 위임뿐이다. `canvas.scale` 로 EMU
 * 좌표계를 그대로 쓰지 않는 이유는 Android [android.graphics.Paint] API 의 `textSize` /
 * `strokeWidth` 가 pixel 단위만 지원하기 때문이다(Renderer spec §3.3 / §8.3 정합).
 *
 * 페이지 사각형 clip 의 rect 산출점을 [com.starpiece.docunote.presentation.rendering.DefaultPageRenderer]
 * 의 committed clip 과 [com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer]
 * 의 live 프리뷰 clip 이 이 함수 하나로 공유한다 — 같은 함수를 같은 dpi 인자로 소비해야 두 clip 이
 * 같은 px 공간에 선다.
 *
 * @param dpi 매체 DPI (예: [com.starpiece.docunote.presentation.rendering.RenderMediaContext.dpi]).
 * @return pixel 단위 [RectF].
 */
internal fun RectEMU.toMediaRectF(dpi: Float): RectF =
    RectF(
        CoordinateSystem.emuToPixel(left, dpi),
        CoordinateSystem.emuToPixel(top, dpi),
        CoordinateSystem.emuToPixel(right, dpi),
        CoordinateSystem.emuToPixel(bottom, dpi)
    )
