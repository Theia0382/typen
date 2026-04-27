package com.starpiece.docunote.domain.shape.model

import com.starpiece.docunote.domain.layout.model.PointEMU
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 도형 타입 열거형
 *
 * 각 도형 타입의 기하학적 특성을 정의합니다.
 * DrawingML prstGeom 매핑: LINE->line, RECTANGLE->rect, ELLIPSE->ellipse,
 * ARROW->rightArrow, POLYGON->custGeom, TEXT_BOX->rect+txbx
 *
 * @property minVertices 최소 필요 꼭짓점 수
 * @property isClosed 닫힌 도형 여부
 * @property supportsText 텍스트 내용 지원 여부
 *
 * @see ShapeGeometry
 * @see ShapeElement
 */
@Serializable
enum class ShapeType(
    val minVertices: Int,
    val isClosed: Boolean,
    val supportsText: Boolean
) {
    /** 직선 (두 끝점) */
    @SerialName("LINE")
    LINE(minVertices = 2, isClosed = false, supportsText = false),

    /** 사각형 (대각선 두 꼭짓점) */
    @SerialName("RECTANGLE")
    RECTANGLE(minVertices = 2, isClosed = true, supportsText = false),

    /** 타원 (바운딩 박스 두 꼭짓점) */
    @SerialName("ELLIPSE")
    ELLIPSE(minVertices = 2, isClosed = true, supportsText = false),

    /** 화살표 (시작점 + 끝점) */
    @SerialName("ARROW")
    ARROW(minVertices = 2, isClosed = false, supportsText = false),

    /** 다각형 (N개 꼭짓점) */
    @SerialName("POLYGON")
    POLYGON(minVertices = 3, isClosed = true, supportsText = false),

    /** 텍스트 박스 (사각형 + 텍스트) */
    @SerialName("TEXT_BOX")
    TEXT_BOX(minVertices = 2, isClosed = true, supportsText = true);

    /**
     * 해당 타입의 기본 ShapeGeometry 생성
     *
     * 시작점과 끝점으로 기본 도형을 생성합니다.
     * POLYGON의 경우 시작점, 끝점, (시작점x, 끝점y) 세 꼭짓점으로 기본 삼각형을 생성합니다.
     *
     * @param start 시작점 (EMU)
     * @param end 끝점 (EMU)
     * @return 기본 ShapeGeometry
     */
    fun createGeometry(start: PointEMU, end: PointEMU): ShapeGeometry {
        return when (this) {
            LINE, RECTANGLE, ELLIPSE, ARROW, TEXT_BOX -> ShapeGeometry(
                vertices = listOf(start, end),
                controlPoints = emptyList()
            )
            POLYGON -> ShapeGeometry(
                vertices = listOf(start, end, PointEMU(start.x, end.y)),
                controlPoints = emptyList()
            )
        }
    }
}
