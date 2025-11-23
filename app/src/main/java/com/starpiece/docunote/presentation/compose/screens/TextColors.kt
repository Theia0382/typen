package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/**
 * 텍스트 색상 팔레트 (Material Design 3 기반)
 *
 * DOCUNOTE-36 Stage 2: UI Layer 구현
 *
 * 12개 색상을 3x4 그리드로 구성:
 * - Row 1: Grayscale (Black, DarkGray, Gray, LightGray)
 * - Row 2: Warm colors (Red, Orange, Yellow, Brown)
 * - Row 3: Cool colors (Blue, Cyan, Green, Purple)
 *
 * **색상 선정 기준**:
 * - Material Design 3 Color System 500/700 톤 기반
 * - 텍스트 가독성 고려 (대비 비율 4.5:1 이상)
 * - 일반적인 문서 작성 시 자주 사용되는 색상
 *
 * **사용법**:
 * ```kotlin
 * // 개별 색상 사용
 * val redColor = TextColors.Red.toArgb()
 *
 * // 그리드 순회
 * TextColors.palette.forEach { row ->
 *     row.forEach { color ->
 *         // ColorButton에 전달
 *     }
 * }
 * ```
 */
object TextColors {
    // Row 1: Grayscale
    val Black = Color(0xFF000000)
    val DarkGray = Color(0xFF424242)
    val Gray = Color(0xFF757575)
    val LightGray = Color(0xFFBDBDBD)

    // Row 2: Warm colors
    val Red = Color(0xFFD32F2F)
    val Orange = Color(0xFFF57C00)
    val Yellow = Color(0xFFFBC02D)
    val Brown = Color(0xFF795548)

    // Row 3: Cool colors
    val Blue = Color(0xFF1976D2)
    val Cyan = Color(0xFF0097A7)
    val Green = Color(0xFF388E3C)
    val Purple = Color(0xFF7B1FA2)

    /**
     * 3x4 그리드 레이아웃용 색상 팔레트
     *
     * 각 행은 색상 카테고리를 나타냄:
     * - Row 0: Grayscale
     * - Row 1: Warm colors
     * - Row 2: Cool colors
     */
    val palette: List<List<Color>> = listOf(
        listOf(Black, DarkGray, Gray, LightGray),
        listOf(Red, Orange, Yellow, Brown),
        listOf(Blue, Cyan, Green, Purple)
    )

    /**
     * 평면화된 색상 리스트 (순회용)
     */
    val all: List<Color> = palette.flatten()

    /**
     * 기본 색상 (검정)
     *
     * SimpleTextFormat의 기본 color 값과 일치
     */
    val Default = Black
}

/**
 * Color를 SimpleTextFormat.color 형식(Int ARGB)으로 변환
 *
 * @return ARGB Int 값
 */
fun Color.toFormatColor(): Int = this.toArgb()
