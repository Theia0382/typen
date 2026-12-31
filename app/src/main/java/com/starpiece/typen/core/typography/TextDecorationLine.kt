package com.starpiece.typen.core.typography

/**
 * 밑줄 · 취소선 선 하나의 치수 ([PaintPool.decorationLines] 산출).
 *
 * @property offsetFromBaselinePx 선 윗변 − baseline (px, 아래가 양수 — 밑줄 > 0, 취소선 < 0)
 * @property thicknessPx 선 두께 (px)
 * @property color 선 색 (ARGB — 글자 색과 같다)
 */
data class TextDecorationLine(
    val offsetFromBaselinePx: Float,
    val thicknessPx: Float,
    val color: Int
)
