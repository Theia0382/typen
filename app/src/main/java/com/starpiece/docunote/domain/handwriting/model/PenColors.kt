package com.starpiece.docunote.domain.handwriting.model

/**
 * 일반 펜 색상 팔레트
 *
 * PEN 및 PRESSURE_PEN 타입에서 사용하는 색상 정의.
 * ARGB 형식의 Int 값으로 저장됩니다.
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
    /** 검정 (기본 필기) */
    val BLACK = 0xFF000000.toInt()

    /** 진한 파랑 (강조, 주석) */
    val BLUE = 0xFF0066CC.toInt()

    /** 진한 빨강 (중요 표시, 오류) */
    val RED = 0xFFCC0000.toInt()

    /** 진한 초록 (확인, 추가 정보) */
    val GREEN = 0xFF009900.toInt()

    /** 보라 (참고, 메모) */
    val PURPLE = 0xFF6633CC.toInt()

    /**
     * 모든 일반 펜 색상 리스트
     *
     * DrawTab UI에서 색상 선택 버튼을 렌더링할 때 사용됩니다.
     * 순서: 검정 → 파랑 → 빨강 → 초록 → 보라
     */
    val ALL = listOf(BLACK, BLUE, RED, GREEN, PURPLE)
}
