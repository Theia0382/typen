package com.starpiece.docunote.domain.layout.model

/**
 * 선택/변환 가능한 요소 인터페이스
 *
 * ISP (Interface Segregation Principle)에 따라, ParagraphElement를 오염시키지 않으면서
 * 선택(Selection), 핸들 히트 테스트(Handle Hit Test), 바운딩 박스 관리를 공통으로 제공합니다.
 *
 * ShapeElement, ImageElement, 그리고 향후 추가될 MathElement 등
 * 바운딩 박스 기반의 선택/크기조절/회전이 필요한 모든 요소가 구현합니다.
 *
 * 텍스트 Run이나 DrawingElement(손글씨)는 이 인터페이스를 구현하지 않습니다.
 * Run은 커서/텍스트 선택으로 처리되고, DrawingElement는 스트로크 단위 선택이므로
 * 바운딩 박스 기반 핸들 인터랙션과 성격이 다릅니다.
 *
 * 핵심 제공 기능:
 * - [containsPoint]: 요소 영역 내 점 포함 여부 (히트 테스트)
 * - [getHandleAt]: 특정 좌표에 위치한 편집 핸들 검색
 * - [getHandlePositions]: 모든 편집 핸들 좌표 반환
 * - [updateBounds]: 내부 데이터 기반 바운딩 박스 재계산
 *
 * 구현체 예시:
 * ```kotlin
 * // ShapeElement (Stage 2에서 구현)
 * class ShapeElement(...) : ParagraphElement, SelectableElement {
 *     override val id: String = ...
 *     override val bounds: RectEMU = ...
 *     override val transform: ElementTransform = ...
 *     // ...
 * }
 * ```
 *
 * @see HandlePosition
 * @see HandlePosition.boundsHandlePositions
 * @see HandlePosition.findHandleAt
 * @see ElementTransform
 */
interface SelectableElement {

    /**
     * 요소 고유 ID
     *
     * UUID 문자열로, Document 내에서 유일합니다.
     * 선택 상태 추적, 핸들 드래그 대상 식별 등에 사용합니다.
     */
    val id: String

    /**
     * 바운딩 박스 (EMU 좌표)
     *
     * 요소의 경계 영역을 나타냅니다.
     * [updateBounds]로 갱신되며, 핸들 좌표 계산과 히트 테스트의 기준이 됩니다.
     */
    val bounds: RectEMU

    /**
     * 변환 정보 (이동, 회전, 스케일)
     *
     * ISO/IEC 29500의 a:xfrm (CT_Transform2D)에 대응합니다.
     * 히트 테스트 시 역변환(inverseApply)을 적용하여 원본 좌표계로 매핑합니다.
     */
    val transform: ElementTransform

    /**
     * 점이 요소 내부에 있는지 확인 (히트 테스트)
     *
     * transform이 적용된 경우 내부적으로 역변환한 후 판정합니다.
     * 구현체별로 다른 알고리즘을 적용할 수 있습니다:
     * - 직사각형 요소(이미지): 바운딩 박스 포함 판정
     * - 도형: 타입별 알고리즘 (점-선분 거리, 타원 방정식, Ray casting 등)
     *
     * **DOCUNOTE-163 Phase 1 Stage 4 (D3 + D5=A)**: x/y 인자 Int → Long 격상.
     * PointEMU/RectEMU/PositionCalculator Long cascade — Domain 좌표 SSoT 단일화. threshold 는
     * EMU 길이 (좌표 차) 이므로 Int 유지 (UDQ-163-1 = "EMU 길이 영역 Int 보존" 정합).
     *
     * @param x 검사할 X 좌표 (EMU, Long)
     * @param y 검사할 Y 좌표 (EMU, Long)
     * @param threshold 근접 판정 임계값 (EMU 길이, Int). 기본 [DEFAULT_HIT_THRESHOLD] (약 0.5mm)
     * @return 요소 내부이면 true
     */
    fun containsPoint(x: Long, y: Long, threshold: Int = DEFAULT_HIT_THRESHOLD): Boolean

    /**
     * 지정한 좌표에 위치한 편집 핸들 반환
     *
     * transform이 적용된 경우 내부적으로 역변환한 후 판정합니다.
     * 일반적으로 [HandlePosition.findHandleAt]에 위임하여 구현합니다.
     *
     * **DOCUNOTE-163 Phase 1 Stage 4 (D3 + D5=A)**: x/y 인자 Int → Long 격상.
     * handleRadius 는 EMU 길이이므로 Int 유지.
     *
     * @param x 검사할 X 좌표 (EMU, Long)
     * @param y 검사할 Y 좌표 (EMU, Long)
     * @param handleRadius 핸들 판정 반경 (EMU 길이, Int). 기본 [HandlePosition.DEFAULT_HANDLE_RADIUS] (약 1mm)
     * @return 해당 위치의 [HandlePosition], 없으면 null
     *
     * @see HandlePosition.findHandleAt
     */
    fun getHandleAt(
        x: Long,
        y: Long,
        handleRadius: Int = HandlePosition.DEFAULT_HANDLE_RADIUS
    ): HandlePosition?

    /**
     * 모든 편집 핸들 좌표 반환
     *
     * 요소 타입에 따라 반환되는 핸들 구성이 다릅니다:
     * - 닫힌 도형 / 이미지: 8방향 + 회전 핸들 ([HandlePosition.boundsHandlePositions] 사용)
     * - 선형 도형: LINE_START + LINE_END
     *
     * @return [HandlePosition]과 EMU 좌표([PointEMU])의 Map
     *
     * @see HandlePosition.boundsHandlePositions
     */
    fun getHandlePositions(): Map<HandlePosition, PointEMU>

    /**
     * 바운딩 박스 재계산
     *
     * 내부 데이터(geometry, 이미지 크기 등)를 기반으로 [bounds]를 갱신합니다.
     * 요소 생성, 크기 변경, 이동 등의 조작 후 호출해야 합니다.
     */
    fun updateBounds()

    companion object {
        /**
         * 히트 테스트 기본 임계값 (EMU, 약 0.5mm)
         *
         * 스타일러스 펜의 정밀도를 고려한 근접 판정 기준입니다.
         * 선형 도형(LINE, ARROW)의 점-선분 거리 판정에 주로 사용됩니다.
         *
         * 원래 ShapeElement.Companion에만 정의되어 있던 상수를
         * 공유 인터페이스로 추출했습니다 (DOCUNOTE-114).
         */
        const val DEFAULT_HIT_THRESHOLD = 45720
    }
}
