package com.starpiece.docunote.domain.handwriting.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 펜 타입 열거형
 *
 * Docunote에서 지원하는 손글씨 펜 타입을 정의합니다.
 *
 * MVP Phase 2:
 * - PEN: 일반 펜 (균일한 굵기, 불투명)
 * - PRESSURE_PEN: 압력 펜 (필압 반응, 불투명)
 * - HIGHLIGHTER: 형광펜 (넓은 굵기, 반투명)
 * - ERASER: 지우개 (획 단위 삭제, 불투명)
 *
 * Phase 3+:
 * - PENCIL: 연필 (질감 효과)
 * - MARKER: 마커 (부드러운 질감)
 *
 * 각 펜 타입은 고유한 시각적 특성과 렌더링 속성을 갖습니다.
 */
@Serializable
enum class PenType {
    /**
     * 일반 펜
     *
     * 특성:
     * - 균일한 선 굵기 (필압 무시)
     * - 불투명 (alpha: 255)
     * - 기본 색상: 검정
     * - 기본 굵기: 2.0pt
     *
     * 사용 시나리오:
     * - 정확한 선 그리기
     * - 도형 그리기
     * - 서명
     */
    @SerialName("PEN")
    PEN,

    /**
     * 압력 펜
     *
     * 특성:
     * - 필압에 따라 굵기 변화 (1.0pt ~ 4.0pt)
     * - 불투명 (alpha: 255)
     * - 매끄러운 두께 변화 보간
     *
     * 사용 시나리오:
     * - 자연스러운 손글씨
     * - 캘리그라피
     * - 예술적 스케치
     */
    @SerialName("PRESSURE_PEN")
    PRESSURE_PEN,

    /**
     * 형광펜
     *
     * 특성:
     * - 넓은 선 굵기 (10.0pt)
     * - 반투명 (alpha: 128, 50%)
     * - 형광 색상 팔레트 (노랑, 초록, 분홍, 주황)
     * - 일정한 굵기 (필압 무시)
     *
     * 사용 시나리오:
     * - 텍스트 강조 표시
     * - 중요 부분 마킹
     * - 색상 구분
     */
    @SerialName("HIGHLIGHTER")
    HIGHLIGHTER,

    /**
     * 지우개
     *
     * 특성:
     * - 넓은 선 굵기 (15.0pt, 지우개 팁 크기)
     * - 불투명 (alpha: 255)
     * - 색상 무시 (사용하지 않음)
     * - 일정한 굵기 (필압 무시)
     *
     * 사용 시나리오:
     * - DrawingElement (획) 삭제
     * - 손글씨 수정
     * - 개별 스트로크 제거
     */
    @SerialName("ERASER")
    ERASER;

    /**
     * 기본 선 굵기 (Points 단위)
     *
     * 각 펜 타입의 기본 baseWidth를 정의합니다.
     * PenConfig 팩토리 메서드 등에서 SSoT(Single Source of Truth)로 참조됩니다.
     *
     * @return 펜 타입별 기본 굵기 (pt)
     */
    fun getDefaultWidth(): Float {
        return when (this) {
            PEN -> 2.0f
            PRESSURE_PEN -> 2.0f
            HIGHLIGHTER -> 10.0f
            ERASER -> 15.0f
        }
    }

    /**
     * 기본 최소 굵기 (Points 단위)
     *
     * PRESSURE_PEN에서 필압이 최소일 때의 굵기입니다.
     * 고정 굵기 펜(PEN, HIGHLIGHTER, ERASER)은 baseWidth와 동일합니다.
     *
     * @return 펜 타입별 기본 최소 굵기 (pt)
     */
    fun getDefaultMinWidth(): Float {
        return when (this) {
            PEN -> 1.0f
            PRESSURE_PEN -> 1.0f
            HIGHLIGHTER -> 10.0f
            ERASER -> 15.0f
        }
    }

    /**
     * 기본 최대 굵기 (Points 단위)
     *
     * PRESSURE_PEN에서 필압이 최대일 때의 굵기입니다.
     * 고정 굵기 펜(HIGHLIGHTER, ERASER)은 baseWidth와 동일합니다.
     *
     * @return 펜 타입별 기본 최대 굵기 (pt)
     */
    fun getDefaultMaxWidth(): Float {
        return when (this) {
            PEN -> 4.0f
            PRESSURE_PEN -> 4.0f
            HIGHLIGHTER -> 10.0f
            ERASER -> 15.0f
        }
    }

    /**
     * 기본 투명도 (0 ~ 255)
     *
     * @return 펜 타입별 기본 알파 값
     */
    fun getAlpha(): Int {
        return when (this) {
            PEN -> 255          // 불투명
            PRESSURE_PEN -> 255 // 불투명
            HIGHLIGHTER -> 128  // 반투명 (50%)
            ERASER -> 255       // 불투명
        }
    }

    /**
     * 가변 굵기 지원 여부
     *
     * @return 필압에 따라 굵기가 변하면 true
     */
    fun supportsVariableWidth(): Boolean {
        return this == PRESSURE_PEN
    }

    /**
     * 지우개 펜인지 확인
     *
     * @return 지우개 타입이면 true
     */
    fun isEraser(): Boolean {
        return this == ERASER
    }
}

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
