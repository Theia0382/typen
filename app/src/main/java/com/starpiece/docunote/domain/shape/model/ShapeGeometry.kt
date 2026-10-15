package com.starpiece.docunote.domain.shape.model

import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import kotlinx.serialization.Serializable

/**
 * 도형의 기하학적 정보
 *
 * 꼭짓점과 제어점으로 도형의 형태를 정의합니다.
 * 모든 좌표는 EMU (English Metric Unit) 단위입니다.
 *
 * 도형별 꼭짓점 해석:
 * - LINE/ARROW: vertices[0] = 시작점, vertices[1] = 끝점
 * - RECTANGLE/ELLIPSE/TEXT_BOX: vertices[0] = 좌상단, vertices[1] = 우하단
 * - POLYGON: vertices[0..N-1] = 순서대로 연결되는 꼭짓점
 *
 * @property vertices 꼭짓점 리스트 (EMU 좌표)
 * @property controlPoints 베지어 제어점 (향후 확장, 초기에는 빈 리스트)
 *
 * @see ShapeType
 * @see ShapeElement
 */
@Serializable
data class ShapeGeometry(
    val vertices: List<PointEMU>,
    val controlPoints: List<PointEMU> = emptyList()
) {
    /**
     * 꼭짓점 수
     */
    val vertexCount: Int get() = vertices.size

    /**
     * 유효성 검증
     *
     * @param shapeType 검증 대상 도형 타입
     * @return 꼭짓점 수가 최소 요구사항을 충족하면 true
     */
    fun validate(shapeType: ShapeType): Boolean {
        return vertices.size >= shapeType.minVertices
    }

    /**
     * 바운딩 박스 계산
     *
     * 모든 꼭짓점을 포함하는 최소 사각형을 계산합니다.
     *
     * @return RectEMU 바운딩 박스. 꼭짓점이 없으면 empty RectEMU 반환
     */
    fun calculateBounds(): RectEMU {
        if (vertices.isEmpty()) {
            return RectEMU.empty()
        }

        // RectEMU(Long) cascade — Int → Long 격상.
        var minX = Long.MAX_VALUE
        var minY = Long.MAX_VALUE
        var maxX = Long.MIN_VALUE
        var maxY = Long.MIN_VALUE

        for (vertex in vertices) {
            if (vertex.x < minX) minX = vertex.x
            if (vertex.y < minY) minY = vertex.y
            if (vertex.x > maxX) maxX = vertex.x
            if (vertex.y > maxY) maxY = vertex.y
        }

        return RectEMU(minX, minY, maxX, maxY)
    }

    /**
     * 정규화된 꼭짓점 반환
     *
     * RECTANGLE/ELLIPSE/TEXT_BOX의 경우 vertices[0]이 항상 좌상단,
     * vertices[1]이 항상 우하단이 되도록 정규화합니다.
     * 꼭짓점이 2개가 아닌 경우 (POLYGON 등) 원본을 그대로 반환합니다.
     *
     * @return 정규화된 꼭짓점 리스트
     */
    fun normalizedVertices(): List<PointEMU> {
        if (vertices.size != 2) return vertices

        val v0 = vertices[0]
        val v1 = vertices[1]
        val minX = minOf(v0.x, v1.x)
        val minY = minOf(v0.y, v1.y)
        val maxX = maxOf(v0.x, v1.x)
        val maxY = maxOf(v0.y, v1.y)

        return listOf(PointEMU(minX, minY), PointEMU(maxX, maxY))
    }
}
