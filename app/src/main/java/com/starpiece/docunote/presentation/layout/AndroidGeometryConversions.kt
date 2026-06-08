package com.starpiece.docunote.presentation.layout

import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import com.starpiece.docunote.domain.layout.model.Point2D
import com.starpiece.docunote.domain.layout.model.Rectangle2D

/**
 * Android Geometry ↔ Domain Geometry 변환 Extension Function
 *
 * Clean Architecture:
 * - Domain Layer (Rectangle2D, Point2D) 는 Platform-agnostic 순수 data class 로 유지
 * - Android Framework (RectF / Rect / PointF) 변환은 Presentation Layer 책임
 * - 본 Extension Function 이 변환 책임을 Presentation Layer 에 보유하여 Domain 순수성을 보존합니다
 *
 * 사용 위치:
 * - `presentation/rendering/RenderingPipeline.kt` (line 934, 1088): `viewportManager.getViewport().toRectangle2D()`
 * - `presentation/rendering/ViewportManager.kt` (line 290): `currentViewport.toRectangle2D()`
 * - `domain/editor/SelectionManagerImpl.kt` (line 149, 786): 임시 잔존 — SelectionState Domain 이관 시 자연 해소
 *
 * 변환 API:
 * - `Rectangle2D.from(rectF)` → `rectF.toRectangle2D()`
 * - `rectangle2D.toAndroidRectF()`
 * - `Point2D.from(pointF)` → `pointF.toPoint2D()`
 * - `point2D.toAndroidPointF()`
 *
 * @see com.starpiece.docunote.domain.layout.model.Rectangle2D
 * @see com.starpiece.docunote.domain.layout.model.Point2D
 */

// ============================================================================
// Rectangle2D ↔ android.graphics.RectF / android.graphics.Rect
// ============================================================================

/**
 * android.graphics.RectF → Domain Rectangle2D 변환
 *
 * @return Rectangle2D (left/top/right/bottom Float 동등)
 */
fun RectF.toRectangle2D(): Rectangle2D =
    Rectangle2D(left, top, right, bottom)

/**
 * android.graphics.Rect → Domain Rectangle2D 변환 (Int → Float)
 *
 * @return Rectangle2D (Int 좌표를 Float 으로 승격)
 */
fun Rect.toRectangle2D(): Rectangle2D =
    Rectangle2D(
        left = left.toFloat(),
        top = top.toFloat(),
        right = right.toFloat(),
        bottom = bottom.toFloat()
    )

/**
 * Domain Rectangle2D → android.graphics.RectF 변환
 *
 * Canvas API (drawRect 등) 호출 직전 사용
 *
 * @return android.graphics.RectF (left/top/right/bottom Float 동등)
 */
fun Rectangle2D.toAndroidRectF(): RectF =
    RectF(left, top, right, bottom)

// ============================================================================
// Point2D ↔ android.graphics.PointF
// ============================================================================

/**
 * android.graphics.PointF → Domain Point2D 변환
 *
 * @return Point2D (x/y Float 동등)
 */
fun PointF.toPoint2D(): Point2D =
    Point2D(x, y)

/**
 * Domain Point2D → android.graphics.PointF 변환
 *
 * @return android.graphics.PointF (x/y Float 동등)
 */
fun Point2D.toAndroidPointF(): PointF =
    PointF(x, y)
