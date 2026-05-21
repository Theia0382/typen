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

        // RectEMU(Long) cascade — Int → Long 격상 (DOCUNOTE-163 Phase 1 Stage 1 정합).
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
     * Y 축 평행 이동된 새 [ShapeGeometry] 반환.
     *
     * [vertices] 와 [controlPoints] 의 모든 점에 대해 `y += deltaY` 를 적용한 새 인스턴스
     * 를 반환합니다. [vertices] / [controlPoints] 는 Page-local 절대 EMU 좌표를 보유하므
     * 로 (`calculateBounds()` 가 vertices 로 bounds 를 산출하는 구조에서 입증), Y 평행 이동
     * 시 모든 점을 함께 이동시켜야 합니다.
     *
     * **사용처**: [com.starpiece.docunote.domain.document.model.ShapeElement.translatedY]
     * 의 내부 helper. LayoutEngine 의 Split / Merge atomic 알고리즘 (spec v0.3 §8.3 Step 4
     * / §9.3 Step 4) 에서 overlay 좌표계 변환에 간접 사용됩니다.
     *
     * **타입** (DOCUNOTE-163 Phase 1 Stage 3, D3 + D9=A 정합): [PointEMU] x/y 가 Long 격상되
     * 면서 [deltaY] 도 Long 시그니처로 통일.
     *
     * @param deltaY Y 방향 평행 이동량 (EMU). 양수 = 아래로, 음수 = 위로.
     * @return 모든 점의 y 좌표가 [deltaY] 만큼 이동된 새 [ShapeGeometry].
     */
    fun translatedY(deltaY: Long): ShapeGeometry = ShapeGeometry(
        vertices = vertices.map { vertex -> PointEMU(x = vertex.x, y = vertex.y + deltaY) },
        controlPoints = controlPoints.map { controlPoint ->
            PointEMU(x = controlPoint.x, y = controlPoint.y + deltaY)
        }
    )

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
