package com.starpiece.typen.document.model.domain.stroke

/**
 * 형광펜 색상 프리셋
 *
 * 형광펜 렌더링 시 사용하는 색상 팔레트입니다.
 * 각 색상은 반투명 (alpha: 128)으로 설정되어 있습니다.
 */
object HighlighterColors {
    val YELLOW = 0x80FFFF00.toInt()   // 반투명 노랑
    val GREEN = 0x8000FF00.toInt()    // 반투명 초록
    val PINK = 0x80FF00FF.toInt()     // 반투명 분홍
    val ORANGE = 0x80FF8000.toInt()   // 반투명 주황
    val BLUE = 0x800080FF.toInt()     // 반투명 파랑
    val PURPLE = 0x808000FF.toInt()   // 반투명 보라

    /**
     * 모든 형광펜 색상 리스트
     */
    val ALL = listOf(YELLOW, GREEN, PINK, ORANGE, BLUE, PURPLE)
}
