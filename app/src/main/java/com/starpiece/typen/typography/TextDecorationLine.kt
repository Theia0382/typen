package com.starpiece.typen.typography

import com.starpiece.typen.document.Px

/**
 * 밑줄 · 취소선 선 하나의 치수 ([PaintPool.decorationLines] 산출).
 *
 * @property offsetFromBaselinePx 선 윗변 − baseline (px, 아래가 양수 — 밑줄 > 0, 취소선 < 0)
 * @property thicknessPx 선 두께 (px)
 * @property color 선 색 (ARGB — 글자 색과 같다)
 */
data class TextDecorationLine(
    val offsetFromBaselinePx: Px,
    val thicknessPx: Px,
    val color: Int
)
