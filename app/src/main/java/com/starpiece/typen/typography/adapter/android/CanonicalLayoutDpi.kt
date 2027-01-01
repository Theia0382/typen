package com.starpiece.typen.typography.adapter.android

/**
 * 레이아웃 측정의 정준 DPI.
 *
 * 줄바꿈·fit·caret 측정([AndroidTextMeasurement])은 항상 이 값을 쓴다 — 렌더 시점의 매체 래스터 DPI(화면 ·
 * PDF · 썸네일)와 무관하게, 매체 DPI 가 바뀌어도 같은 줄 경계가 나온다.
 *
 * `PdfFormat.RASTER_DPI` / `CanvasThumbnailGenerator.THUMBNAIL_DPI` /
 * [com.starpiece.typen.document.model.domain.geometry.CoordinateSystem.MIN_DPI] 와 값(72f)이 같지만
 * 서로 다른 SSoT 다 — 어느 쪽도 이 상수를 import 하지 않으며, 이 상수도 그쪽을 import 하지
 * 않는다.
 */
object CanonicalLayoutDpi {
    const val DPI: Float = 72f
}
