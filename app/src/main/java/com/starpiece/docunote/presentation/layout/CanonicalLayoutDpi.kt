package com.starpiece.docunote.presentation.layout

/**
 * 레이아웃 측정의 정준 DPI.
 *
 * 줄바꿈·fit·caret 측정([AndroidTextMeasurement])은 항상 이 값을 쓴다 — 화면 densityDpi 나
 * PDF·썸네일 targetDPI 와 무관하게, 매체 DPI 가 바뀌어도 같은 줄 경계가 나온다.
 *
 * [com.starpiece.docunote.presentation.export.PdfRenderingStackFactory.PDF_DPI] /
 * [com.starpiece.docunote.presentation.library.thumbnail.ThumbnailRenderingStackFactory.THUMBNAIL_DPI] /
 * [com.starpiece.docunote.domain.layout.CoordinateValidator.MIN_DPI] 와 값(72f)이 같지만
 * 서로 다른 SSoT 다 — 어느 쪽도 이 상수를 import 하지 않으며, 이 상수도 그쪽을 import 하지
 * 않는다.
 */
object CanonicalLayoutDpi {
    const val DPI: Float = 72f
}
