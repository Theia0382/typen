package com.starpiece.docunote.domain.layout.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 편집 핸들 위치
 *
 * 선택/변환 가능한 요소(도형, 이미지 등)의 크기 조절/회전 핸들 위치를 나타냅니다.
 * 바운딩 박스의 8방향 + 회전 핸들 + 선형 도형의 시작/끝점으로 구성됩니다.
 *
 * 각 핸들은 [deltaXSign], [deltaYSign] 프로퍼티를 통해 드래그 방향 정보를 제공합니다.
 * 이를 통해 크기 조절 로직에서 방향별 분기 없이 부호 곱셈으로 통일된 처리가 가능합니다.
 *
 * 사용 위치:
 * - ShapeElement / ImageElement: 핸들 좌표 계산 및 히트 테스트
 * - ShapeRenderer / ImageRenderer: 핸들 렌더링
 * - ShapeViewModel / ImageViewModel: 핸들 드래그 시 크기 조절/회전 처리
 * - [Companion.boundsHandlePositions]: 바운딩 박스 기반 8방향+회전 핸들 좌표 일괄 계산
 * - [Companion.findHandleAt]: 좌표 기반 핸들 히트 테스트
 */
@Serializable
enum class HandlePosition(
    /**
     * 핸들의 X축 방향 부호
     *
     * - LEFT 계열 핸들: -1 (왼쪽으로 드래그하면 확대)
     * - RIGHT 계열 핸들: +1 (오른쪽으로 드래그하면 확대)
     * - CENTER/기타: 0 (X축 크기 변경 없음)
     */
    val deltaXSign: Int,

    /**
     * 핸들의 Y축 방향 부호
     *
     * - TOP 계열 핸들: -1 (위로 드래그하면 확대)
     * - BOTTOM 계열 핸들: +1 (아래로 드래그하면 확대)
     * - CENTER/기타: 0 (Y축 크기 변경 없음)
     */
    val deltaYSign: Int
) {
    /** 좌상단 */
    @SerialName("TOP_LEFT")
    TOP_LEFT(deltaXSign = -1, deltaYSign = -1),
    /** 상단 중앙 */
    @SerialName("TOP_CENTER")
    TOP_CENTER(deltaXSign = 0, deltaYSign = -1),
    /** 우상단 */
    @SerialName("TOP_RIGHT")
    TOP_RIGHT(deltaXSign = 1, deltaYSign = -1),
    /** 좌측 중앙 */
    @SerialName("MIDDLE_LEFT")
    MIDDLE_LEFT(deltaXSign = -1, deltaYSign = 0),
    /** 우측 중앙 */
    @SerialName("MIDDLE_RIGHT")
    MIDDLE_RIGHT(deltaXSign = 1, deltaYSign = 0),
    /** 좌하단 */
    @SerialName("BOTTOM_LEFT")
    BOTTOM_LEFT(deltaXSign = -1, deltaYSign = 1),
    /** 하단 중앙 */
    @SerialName("BOTTOM_CENTER")
    BOTTOM_CENTER(deltaXSign = 0, deltaYSign = 1),
    /** 우하단 */
    @SerialName("BOTTOM_RIGHT")
    BOTTOM_RIGHT(deltaXSign = 1, deltaYSign = 1),
    /** 회전 핸들 (바운딩 박스 상단 위) */
    @SerialName("ROTATION")
    ROTATION(deltaXSign = 0, deltaYSign = 0),
    /** 선형 도형 시작점 핸들 */
    @SerialName("LINE_START")
    LINE_START(deltaXSign = 0, deltaYSign = 0),
    /** 선형 도형 끝점 핸들 */
    @SerialName("LINE_END")
    LINE_END(deltaXSign = 0, deltaYSign = 0);

    /**
     * 크기 조절 핸들인지 확인
     *
     * 회전 핸들과 선형 도형 핸들은 크기 조절 핸들이 아닙니다.
     *
     * @return 크기 조절 핸들이면 true
     */
    fun isResizeHandle(): Boolean = this != ROTATION && this != LINE_START && this != LINE_END

    /**
     * 선형 도형 핸들인지 확인
     *
     * LINE, ARROW 도형의 시작점/끝점 핸들 여부를 판별합니다.
     *
     * @return 선형 도형 핸들이면 true
     */
    fun isLineHandle(): Boolean = this == LINE_START || this == LINE_END

    companion object {

        // ========== 공유 상수 (#4) ==========

        /**
         * 회전 핸들의 바운딩 박스 상단으로부터의 오프셋 (EMU, 약 5mm)
         *
         * 회전 핸들은 바운딩 박스 상단 중앙에서 이 오프셋만큼 위쪽에 배치됩니다.
         * ShapeElement, ImageElement 등 모든 선택/변환 가능한 요소에서 공통으로 사용합니다.
         *
         * 원래 ShapeElement.Companion, ImageElement.Companion에 각각 중복 정의되어 있던 상수를
         * 공유 인프라로 추출했습니다 (DOCUNOTE-114).
         */
        const val ROTATION_HANDLE_OFFSET = 180000

        /**
         * 핸들 판정 기본 반경 (EMU, 약 1mm)
         *
         * [findHandleAt]에서 터치 좌표와 핸들 좌표 사이의 거리가 이 반경 이내이면
         * 해당 핸들이 탭된 것으로 판정합니다.
         *
         * 원래 ShapeElement.Companion, ImageElement.Companion에 각각 중복 정의되어 있던 상수를
         * 공유 인프라로 추출했습니다 (DOCUNOTE-114).
         */
        const val DEFAULT_HANDLE_RADIUS = 91440

        // ========== 공유 함수 (#1, #2) ==========

        /**
         * 바운딩 박스 기반 8방향 + 회전 핸들 좌표 계산 (#1)
         *
         * 닫힌 도형(RECTANGLE, ELLIPSE, POLYGON, TEXT_BOX)과 이미지에 공통으로 적용되는
         * 핸들 좌표 계산 로직입니다. 바운딩 박스의 꼭짓점, 변 중점, 회전 핸들을 반환합니다.
         *
         * 선형 도형(LINE, ARROW)은 이 함수 대신 LINE_START/LINE_END 핸들을 직접 계산합니다.
         *
         * 원래 ShapeElement.getHandlePositions()와 ImageElement.getHandlePositions()에
         * 동일하게 중복되어 있던 코드를 공통 함수로 추출했습니다 (DOCUNOTE-114).
         *
         * @param bounds 요소의 바운딩 박스 (EMU 좌표)
         * @return HandlePosition -> PointEMU 매핑 (9개: 8방향 + ROTATION)
         *
         * @see com.starpiece.docunote.domain.document.model.ShapeElement
         * @see com.starpiece.docunote.domain.document.model.ImageElement
         */
        fun boundsHandlePositions(bounds: RectEMU): Map<HandlePosition, PointEMU> {
            return mapOf(
                TOP_LEFT to PointEMU(bounds.left, bounds.top),
                TOP_CENTER to PointEMU(bounds.centerX, bounds.top),
                TOP_RIGHT to PointEMU(bounds.right, bounds.top),
                MIDDLE_LEFT to PointEMU(bounds.left, bounds.centerY),
                MIDDLE_RIGHT to PointEMU(bounds.right, bounds.centerY),
                BOTTOM_LEFT to PointEMU(bounds.left, bounds.bottom),
                BOTTOM_CENTER to PointEMU(bounds.centerX, bounds.bottom),
                BOTTOM_RIGHT to PointEMU(bounds.right, bounds.bottom),
                ROTATION to PointEMU(bounds.centerX, bounds.top - ROTATION_HANDLE_OFFSET)
            )
        }

        /**
         * 핸들 히트 테스트 (#2)
         *
         * 지정한 좌표에 위치한 핸들을 찾습니다.
         * 터치 좌표와 각 핸들 좌표 사이의 유클리드 거리가 radius 이내인 첫 번째 핸들을 반환합니다.
         *
         * 호출자는 역변환(inverseTransformPoint)을 수행한 후의 좌표를 전달해야 합니다.
         * 즉, 이 함수는 원본 geometry 공간의 좌표를 기대합니다.
         *
         * 원래 ShapeElement.getHandleAt()와 ImageElement.getHandleAt()에
         * 동일하게 중복되어 있던 순회+거리 비교 로직을 추출했습니다 (DOCUNOTE-114).
         *
         * **DOCUNOTE-163 Phase 1 Stage 4 (D3 + D5=A)**: x/y 인자 Int → Long 격상.
         * PointEMU(Long) 정합 — 임시 `.toLong()` 변환 자연 해소.
         *
         * @param x 검사할 X 좌표 (EMU, Long — 역변환 완료된 좌표)
         * @param y 검사할 Y 좌표 (EMU, Long — 역변환 완료된 좌표)
         * @param handles 핸들 위치 맵 ([boundsHandlePositions] 또는 커스텀 핸들)
         * @param radius 핸들 판정 반경 (EMU 길이, Int). 기본값 [DEFAULT_HANDLE_RADIUS]
         * @return 해당 위치의 HandlePosition, 없으면 null
         *
         * @see com.starpiece.docunote.domain.document.model.ShapeElement
         * @see com.starpiece.docunote.domain.document.model.ImageElement
         */
        fun findHandleAt(
            x: Long,
            y: Long,
            handles: Map<HandlePosition, PointEMU>,
            radius: Int = DEFAULT_HANDLE_RADIUS
        ): HandlePosition? {
            // DOCUNOTE-163 Phase 1 Stage 4 — x/y(Long) ↔ PointEMU(Long) 동형 정합 (변환 부재).
            val testPoint = PointEMU(x, y)
            for ((handle, point) in handles) {
                if (point.distanceTo(testPoint) <= radius) {
                    return handle
                }
            }
            return null
        }
    }
}
