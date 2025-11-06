package com.starpiece.docunote.domain.handwriting.model

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/**
 * 일반 펜 색상 팔레트
 *
 * PEN 및 PRESSURE_PEN 타입에서 사용하는 색상 정의.
 * ARGB 형식의 Int 값으로 저장되며, Compose Color와 상호 변환 가능합니다.
 *
 * Phase 3 Stage 8: DrawTab UI 구현
 *
 * 색상 선택:
 * - 검정: 기본 필기
 * - 파랑: 강조, 주석
 * - 빨강: 중요 표시, 오류
 * - 초록: 확인, 추가 정보
 * - 보라: 참고, 메모
 *
 * @see HighlighterColors 형광펜 색상 팔레트
 */
object PenColors {
    /**
     * 검정 (기본 필기)
     */
    val BLACK = Color.Black.toArgb()  // 0xFF000000

    /**
     * 진한 파랑 (강조, 주석)
     */
    val BLUE = Color(0xFF0066CC).toArgb()

    /**
     * 진한 빨강 (중요 표시, 오류)
     */
    val RED = Color(0xFFCC0000).toArgb()

    /**
     * 진한 초록 (확인, 추가 정보)
     */
    val GREEN = Color(0xFF009900).toArgb()

    /**
     * 보라 (참고, 메모)
     */
    val PURPLE = Color(0xFF6633CC).toArgb()

    /**
     * 모든 일반 펜 색상 리스트
     *
     * DrawTab UI에서 색상 선택 버튼을 렌더링할 때 사용됩니다.
     * 순서: 검정 → 파랑 → 빨강 → 초록 → 보라
     */
    val ALL = listOf(BLACK, BLUE, RED, GREEN, PURPLE)
}
