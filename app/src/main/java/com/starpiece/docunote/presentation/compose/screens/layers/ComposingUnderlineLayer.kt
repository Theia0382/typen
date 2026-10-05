package com.starpiece.docunote.presentation.compose.screens.layers

import com.starpiece.docunote.domain.layout.model.RectPx

/** 밑줄 한 줄 — 가드 선행 stub(구현 전). */
internal data class UnderlineSegment(val startX: Float, val endX: Float, val y: Float)

/** 가드 선행 stub(구현 전). */
internal fun computeComposingUnderlineSegments(rects: List<RectPx>, strokeWidthPx: Float): List<UnderlineSegment> =
    emptyList()

/** 가드 선행 stub(구현 전). */
object ComposingUnderlineLayerTestTags {
    const val UNDERLINE_CANVAS: String = "composing_underline_layer_canvas"
}
