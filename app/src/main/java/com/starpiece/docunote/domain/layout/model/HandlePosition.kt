package com.starpiece.docunote.domain.layout.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 편집 핸들 위치
 *
 * 선택/변환 가능한 요소(도형, 이미지 등)의 크기 조절/회전 핸들 위치를 나타냅니다.
 * 바운딩 박스의 8방향 + 회전 핸들 + 선형 도형의 시작/끝점 + crop 편집 mode(CROPPING)의 crop 창
 * 8방향(CROP_\*)으로 구성됩니다.
 *
 * 각 핸들은 [deltaXSign], [deltaYSign] 프로퍼티를 통해 드래그 방향 정보를 제공합니다.
 * 이를 통해 크기 조절 로직에서 방향별 분기 없이 부호 곱셈으로 통일된 처리가 가능합니다.
 * CROP_\* 핸들은 대응 resize 핸들과 부호를 공유하되 좌표·시각·라우팅이 분리됩니다.
 *
 * 사용 위치:
 * - ShapeElement / ImageElement: 핸들 좌표 계산 및 히트 테스트
 * - ShapeRenderer / ImageRenderer: 핸들 렌더링
 * - ShapeViewModel / ImageViewModel: 핸들 드래그 시 크기 조절/회전 처리
 * - [Companion.boundsHandlePositions]: 바운딩 박스 기반 8방향+회전 핸들 좌표 일괄 계산
 * - [Companion.cropHandlePositions]: crop 창 8방향 crop 핸들 좌표 일괄 계산
 * - [isCropHandle] / [Companion.CROP_HANDLES]: crop 핸들 판별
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
    LINE_END(deltaXSign = 0, deltaYSign = 0),

    /** crop 좌상단 */
    @SerialName("CROP_TOP_LEFT")
    CROP_TOP_LEFT(deltaXSign = -1, deltaYSign = -1),
    /** crop 상단 중앙 */
    @SerialName("CROP_TOP_CENTER")
    CROP_TOP_CENTER(deltaXSign = 0, deltaYSign = -1),
    /** crop 우상단 */
    @SerialName("CROP_TOP_RIGHT")
    CROP_TOP_RIGHT(deltaXSign = 1, deltaYSign = -1),
    /** crop 좌측 중앙 */
    @SerialName("CROP_MIDDLE_LEFT")
    CROP_MIDDLE_LEFT(deltaXSign = -1, deltaYSign = 0),
    /** crop 우측 중앙 */
    @SerialName("CROP_MIDDLE_RIGHT")
    CROP_MIDDLE_RIGHT(deltaXSign = 1, deltaYSign = 0),
    /** crop 좌하단 */
    @SerialName("CROP_BOTTOM_LEFT")
    CROP_BOTTOM_LEFT(deltaXSign = -1, deltaYSign = 1),
    /** crop 하단 중앙 */
    @SerialName("CROP_BOTTOM_CENTER")
    CROP_BOTTOM_CENTER(deltaXSign = 0, deltaYSign = 1),
    /** crop 우하단 */
    @SerialName("CROP_BOTTOM_RIGHT")
    CROP_BOTTOM_RIGHT(deltaXSign = 1, deltaYSign = 1);

    /**
     * 크기 조절 핸들인지 확인
     *
     * 회전 핸들, 선형 도형 핸들, crop 핸들은 크기 조절 핸들이 아닙니다.
     * crop 핸들은 [deltaXSign]/[deltaYSign] 부호를 resize 핸들과 공유하지만
     * bounds 크기 조절이 아닌 crop 창(window) 조정에 사용되므로 별도로 분리합니다.
     *
     * @return 크기 조절 핸들이면 true
     */
    fun isResizeHandle(): Boolean =
        this != ROTATION && this != LINE_START && this != LINE_END && !isCropHandle()

    /**
     * 선형 도형 핸들인지 확인
     *
     * LINE, ARROW 도형의 시작점/끝점 핸들 여부를 판별합니다.
     *
     * @return 선형 도형 핸들이면 true
     */
    fun isLineHandle(): Boolean = this == LINE_START || this == LINE_END

    /**
     * crop 핸들인지 확인
     *
     * crop 편집 mode(CROPPING)에서 crop 창(window)의 8방향 조정 핸들 여부를 판별합니다.
     * resize 핸들과 좌표·시각·라우팅이 분리되며, drag 라우팅에서 resize 분기보다 앞서
     * crop 분기로 보내는 판별자로 사용됩니다.
     *
     * @return crop 핸들이면 true
     */
    fun isCropHandle(): Boolean = this in CROP_HANDLES

    companion object {

        // ========== 공유 상수 (#4) ==========

        /**
         * 회전 핸들의 바운딩 박스 상단으로부터의 오프셋 (EMU, 약 5mm)
         *
         * 회전 핸들은 바운딩 박스 상단 중앙에서 이 오프셋만큼 위쪽에 배치됩니다.
         * ShapeElement, ImageElement 등 모든 선택/변환 가능한 요소에서 공통으로 사용합니다.
         *
         * 원래 ShapeElement.Companion, ImageElement.Companion에 각각 중복 정의되어 있던 상수를
         * 공유 인프라로 추출했습니다.
         */
        const val ROTATION_HANDLE_OFFSET = 180000

        /**
         * 핸들 판정 기본 반경 (EMU, 약 1mm)
         *
         * [findHandleAt]에서 터치 좌표와 핸들 좌표 사이의 거리가 이 반경 이내이면
         * 해당 핸들이 탭된 것으로 판정합니다.
         *
         * 원래 ShapeElement.Companion, ImageElement.Companion에 각각 중복 정의되어 있던 상수를
         * 공유 인프라로 추출했습니다.
         */
        const val DEFAULT_HANDLE_RADIUS = 91440

        /**
         * crop 핸들 집합 (8방향)
         *
         * crop 편집 mode(CROPPING)에서 노출되는 crop 창 조정 핸들의 집합입니다.
         * [isCropHandle] 판별과 [cropHandlePositions] 좌표 계산의 단일 정의원(SSoT)입니다.
         */
        val CROP_HANDLES: Set<HandlePosition> = setOf(
            CROP_TOP_LEFT, CROP_TOP_CENTER, CROP_TOP_RIGHT,
            CROP_MIDDLE_LEFT, CROP_MIDDLE_RIGHT,
            CROP_BOTTOM_LEFT, CROP_BOTTOM_CENTER, CROP_BOTTOM_RIGHT
        )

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
         * 동일하게 중복되어 있던 코드를 공통 함수로 추출했습니다.
         *
         * @param bounds 요소의 바운딩 박스 (EMU 좌표)
         * @param rotationHandleOffsetEmu 회전 핸들을 바운딩 박스 상단에서 위로 띄우는 오프셋
         *   (EMU). 기본값을 두지 않는다 — 렌더 축과 hit 축 중 한쪽이 배선을 잊어도 컴파일이
         *   통과하면 "보이는 자리 ≠ 잡히는 자리" 회귀가 조용히 되살아난다. 호출자가 화면
         *   상수(dp)를 표시 시점 배율로 보정한 EMU 값을 주입한다.
         * @return HandlePosition -> PointEMU 매핑 (9개: 8방향 + ROTATION)
         *
         * @see com.starpiece.docunote.domain.document.model.ShapeElement
         * @see com.starpiece.docunote.domain.document.model.ImageElement
         */
        fun boundsHandlePositions(
            bounds: RectEMU,
            rotationHandleOffsetEmu: Long
        ): Map<HandlePosition, PointEMU> {
            return mapOf(
                TOP_LEFT to PointEMU(bounds.left, bounds.top),
                TOP_CENTER to PointEMU(bounds.centerX, bounds.top),
                TOP_RIGHT to PointEMU(bounds.right, bounds.top),
                MIDDLE_LEFT to PointEMU(bounds.left, bounds.centerY),
                MIDDLE_RIGHT to PointEMU(bounds.right, bounds.centerY),
                BOTTOM_LEFT to PointEMU(bounds.left, bounds.bottom),
                BOTTOM_CENTER to PointEMU(bounds.centerX, bounds.bottom),
                BOTTOM_RIGHT to PointEMU(bounds.right, bounds.bottom),
                ROTATION to PointEMU(bounds.centerX, bounds.top - rotationHandleOffsetEmu)
            )
        }

        /**
         * crop rect 기반 8방향 crop 핸들 좌표 계산
         *
         * crop 편집 mode(CROPPING)에서 crop 창(window)의 8방향(꼭짓점 4 + 변 중점 4) 조정
         * 핸들 좌표를 계산합니다. [boundsHandlePositions] 와 좌표 규칙(꼭짓점/변 중점)은 동일하나
         * 회전 핸들을 포함하지 않으며(crop 은 회전 없음) resize 핸들과 hit·시각이 분리됩니다.
         *
         * @param cropRect crop 창의 바운딩 박스 (EMU 좌표)
         * @return HandlePosition -> PointEMU 매핑 (8개: 8방향, 회전 없음)
         */
        fun cropHandlePositions(cropRect: RectEMU): Map<HandlePosition, PointEMU> {
            return mapOf(
                CROP_TOP_LEFT to PointEMU(cropRect.left, cropRect.top),
                CROP_TOP_CENTER to PointEMU(cropRect.centerX, cropRect.top),
                CROP_TOP_RIGHT to PointEMU(cropRect.right, cropRect.top),
                CROP_MIDDLE_LEFT to PointEMU(cropRect.left, cropRect.centerY),
                CROP_MIDDLE_RIGHT to PointEMU(cropRect.right, cropRect.centerY),
                CROP_BOTTOM_LEFT to PointEMU(cropRect.left, cropRect.bottom),
                CROP_BOTTOM_CENTER to PointEMU(cropRect.centerX, cropRect.bottom),
                CROP_BOTTOM_RIGHT to PointEMU(cropRect.right, cropRect.bottom)
            )
        }

        /**
         * 핸들 히트 테스트 (#2)
         *
         * 지정한 좌표에 위치한 핸들을 찾습니다.
         * 반경 안에 있는 후보가 여럿이면 거리가 가장 짧은(최근접) 핸들을 반환합니다 — 판정
         * 원의 겹침을 단순 순회 순서(첫 매치)가 아니라 최근접으로 가른다. 거리가 동률이면
         * [handles] 의 순회 순서상 먼저 나온 핸들을 반환합니다([boundsHandlePositions] 는
         * TOP_LEFT → … → BOTTOM_RIGHT → ROTATION, [cropHandlePositions] 는 CROP_TOP_LEFT →
         * … → CROP_BOTTOM_RIGHT 순으로 그 순서가 tie-break 규칙이 됩니다).
         *
         * 호출자는 역변환(inverseTransformPoint)을 수행한 후의 좌표를 전달해야 합니다.
         * 즉, 이 함수는 원본 geometry 공간의 좌표를 기대합니다.
         *
         * 원래 ShapeElement.getHandleAt()와 ImageElement.getHandleAt()에
         * 동일하게 중복되어 있던 순회+거리 비교 로직을 추출했습니다.
         *
         * @param x 검사할 X 좌표 (EMU, Long — 역변환 완료된 좌표)
         * @param y 검사할 Y 좌표 (EMU, Long — 역변환 완료된 좌표)
         * @param handles 핸들 위치 맵 ([boundsHandlePositions] resize 핸들 / [cropHandlePositions]
         *                crop 핸들 / 커스텀 핸들) — 호출자가 mode 에 따라 선택해 전달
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
            // x/y(Long) ↔ PointEMU(Long) 동형 정합.
            val testPoint = PointEMU(x, y)
            var best: HandlePosition? = null
            var bestDistance = Double.MAX_VALUE
            for ((handle, point) in handles) {
                val distance = point.distanceTo(testPoint)
                // distance < bestDistance(등호 없음) — 동률이면 먼저 순회한 쪽을 유지해
                // "동률 시 순회 순서 먼저" tie-break 를 보장한다.
                if (distance <= radius && distance < bestDistance) {
                    best = handle
                    bestDistance = distance
                }
            }
            return best
        }
    }
}
