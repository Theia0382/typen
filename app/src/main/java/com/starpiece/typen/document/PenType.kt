package com.starpiece.typen.document

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 펜 타입 열거형
 *
 * Typen에서 지원하는 손글씨 펜 타입을 정의합니다.
 *
 * 향후 추가 예정:
 * - PEN: 일반 펜 (균일한 굵기, 불투명)
 * - PRESSURE_PEN: 압력 펜 (필압 반응, 불투명)
 * - HIGHLIGHTER: 형광펜 (넓은 굵기, 반투명)
 * - ERASER: 지우개 (획 단위 삭제, 불투명)
 *
 * 추가 확장 예정:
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
     * - 기본 크기 값 15.0pt — 반경 30pt(지름 60pt). 크기 값에서 반경·지름을 내는 산식은 `EraserSize`
     * - 불투명 (alpha: 255)
     * - 색상 무시 (사용하지 않음)
     * - 크기는 DRAW 탭에서 조절, 필압 반영은 `PenConfig.eraserPressureEnabled` 로 켠다(기본 꺼짐 — 일정한 크기)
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
    fun getDefaultWidth(): Pt {
        return when (this) {
            PEN -> Pt(2.0f)
            PRESSURE_PEN -> Pt(2.0f)
            HIGHLIGHTER -> Pt(10.0f)
            ERASER -> Pt(15.0f)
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
    fun getDefaultMinWidth(): Pt {
        return when (this) {
            PEN -> Pt(1.0f)
            PRESSURE_PEN -> Pt(1.0f)
            HIGHLIGHTER -> Pt(10.0f)
            ERASER -> Pt(15.0f)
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
    fun getDefaultMaxWidth(): Pt {
        return when (this) {
            PEN -> Pt(4.0f)
            PRESSURE_PEN -> Pt(4.0f)
            HIGHLIGHTER -> Pt(10.0f)
            ERASER -> Pt(15.0f)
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

    /**
     * 이 펜 종류의 굵기 · 투명도 프로필 — 결정론적 굵기 산식([BrushProfile.calculateWidth])의 입력.
     */
    val profile: BrushProfile
        get() = PROFILES.getValue(this)

    companion object {
        /** 펜 종류별 프로필 — 한 번 만들어 둔 인스턴스를 돌려준다. */
        private val PROFILES: Map<PenType, BrushProfile> = mapOf(
            PenType.PEN to BrushProfile(
                minWidthFactor = 1.0f,
                maxWidthFactor = 1.0f,
                widthMultiplier = 1.0f,
                alpha = 255,
                usePressure = false
            ),
            PenType.PRESSURE_PEN to BrushProfile(
                minWidthFactor = 0.2f,
                maxWidthFactor = 1.0f,
                widthMultiplier = 1.0f,
                alpha = 255,
                usePressure = true
            ),
            PenType.HIGHLIGHTER to BrushProfile(
                minWidthFactor = 1.0f,
                maxWidthFactor = 1.0f,
                widthMultiplier = 3.0f,
                alpha = 128,
                usePressure = false
            ),
            PenType.ERASER to BrushProfile(
                minWidthFactor = 1.0f,
                maxWidthFactor = 1.0f,
                widthMultiplier = 1.0f,
                alpha = 255,
                usePressure = false
            )
        )
    }
}
