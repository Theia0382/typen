package com.starpiece.docunote.domain.layout.model

import kotlinx.serialization.Serializable

/**
 * 편집 핸들 위치
 *
 * 선택된 도형의 크기 조절/회전 핸들 위치를 나타냅니다.
 * 바운딩 박스의 8방향 + 회전 핸들 + 선형 도형의 시작/끝점으로 구성됩니다.
 *
 * 사용 위치:
 * - [ShapeElement.getHandlePositions]: 핸들 좌표 계산
 * - [ShapeElement.getHandleAt]: 탭 위치의 핸들 판별
 * - ShapeRenderer: 핸들 렌더링
 * - ShapeViewModel: 핸들 드래그 시 크기 조절/회전 처리
 *
 * @see ShapeElement
 */
@Serializable
enum class HandlePosition {
    /** 좌상단 */
    TOP_LEFT,
    /** 상단 중앙 */
    TOP_CENTER,
    /** 우상단 */
    TOP_RIGHT,
    /** 좌측 중앙 */
    MIDDLE_LEFT,
    /** 우측 중앙 */
    MIDDLE_RIGHT,
    /** 좌하단 */
    BOTTOM_LEFT,
    /** 하단 중앙 */
    BOTTOM_CENTER,
    /** 우하단 */
    BOTTOM_RIGHT,
    /** 회전 핸들 (바운딩 박스 상단 위) */
    ROTATION,
    /** 선형 도형 시작점 핸들 */
    LINE_START,
    /** 선형 도형 끝점 핸들 */
    LINE_END;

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
}
