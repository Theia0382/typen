package com.starpiece.docunote.presentation.layout

import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectPx

/**
 * Android Geometry ↔ Domain Geometry 변환 Extension Function
 *
 * Clean Architecture:
 * - Domain Layer (RectPx, PointPx) 는 Platform-agnostic 순수 data class 로 유지
 * - Android Framework (RectF / Rect / PointF) 변환은 Presentation Layer 책임
 * - 본 Extension Function 이 변환 책임을 Presentation Layer 에 보유하여 Domain 순수성을 보존합니다
 *
 * 변환 API:
 * - `rectF.toRectPx()` / `rect.toRectPx()`
 * - `rectPx.toAndroidRectF()`
 * - `pointF.toPointPx()`
 * - `pointPx.toAndroidPointF()`
 *
 * @see com.starpiece.docunote.domain.layout.model.RectPx
 * @see com.starpiece.docunote.domain.layout.model.PointPx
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
