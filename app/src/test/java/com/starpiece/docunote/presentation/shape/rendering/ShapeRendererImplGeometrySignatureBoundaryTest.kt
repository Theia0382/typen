package com.starpiece.docunote.presentation.shape.rendering

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * [ShapeRendererImpl.geometrySignature] 의 vertices↔controlPoints 경계 sentinel 단위 검증.
 *
 * geometrySignature 는 vertices 와 controlPoints 를 하나의 rolling hash 로 누적한다. 두 리스트
 * 사이에 경계 마커가 없으면 좌표 시퀀스(vertices ++ controlPoints)가 동일하고 분할 위치만 다른
 * geometry 가 같은 서명으로 aliasing 되어 cache 오적중을 유발한다. 경계 sentinel 이 이 aliasing 을
 * 제거함을 검증한다.
 *
 * non-empty controlPoints 의 순서민감 oracle 은 베지어 실착수까지 이연한다(경계 마커만 검증).
 *
 * geometrySignature 는 private 이므로 reflection 으로 호출한다. bounds 는 I-SE1 invariant 정합을
 * 위해 vertices 의 calculateBounds() 로 파생하며, 각 vertices 집합은 I-PE1(양의 width/height)을
 * 만족하도록 2D 로 벌어진 점을 쓴다.
 */
@RunWith(RobolectricTestRunner::class)
class ShapeRendererImplGeometrySignatureBoundaryTest : BaseTest() {

    private val renderer = ShapeRendererImpl(dpi = 320f)

    /**
     * geometry 만 다르게 하여 서명 경계를 검증하기 위한 최소 [ShapeElement].
     * geometrySignature 는 geometry 의 vertices/controlPoints 만 읽으므로 shapeType 은 서명에
     * 무관하다. bounds 는 vertices 의 bbox 로 파생(I-SE1).
     */
    private fun shapeWith(
        vertices: List<PointEMU>,
        controlPoints: List<PointEMU>
    ): ShapeElement {
        val geometry = ShapeGeometry(vertices = vertices, controlPoints = controlPoints)
        return ShapeElement(
            id = ElementId.generate(),
            bounds = geometry.calculateBounds(),
            zOrder = 0,
            shapeType = ShapeType.POLYGON,
            geometry = geometry,
            style = ShapeStyle.DEFAULT
        )
    }

    private fun geometrySignature(element: ShapeElement): String {
        val m = ShapeRendererImpl::class.java
            .getDeclaredMethod("geometrySignature", ShapeElement::class.java)
        m.isAccessible = true
        return m.invoke(renderer, element) as String
    }

    // 연속 좌표 시퀀스 [P1, P2, P3, P4]. 모든 사용 분할에서 vertices 앞부분이 2D 로 벌어져 I-PE1 만족.
    private val p1 = PointEMU(0, 0)
    private val p2 = PointEMU(1000, 1000)
    private val p3 = PointEMU(2000, 500)
    private val p4 = PointEMU(3000, 2000)

    @Test
    fun `좌표 시퀀스가 같고 vertices controlPoints 분할만 다르면 서명이 다르다`() {
        // 동일 concat 시퀀스 [P1, P2, P3] 을 경계 3|0 vs 2|1 로 분할.
        val allVertices = shapeWith(vertices = listOf(p1, p2, p3), controlPoints = emptyList())
        val splitBoundary = shapeWith(vertices = listOf(p1, p2), controlPoints = listOf(p3))

        // 경계 sentinel 이 없으면 두 서명이 aliasing(동일)되어 cache 오적중을 유발한다.
        assertThat(geometrySignature(allVertices))
            .isNotEqualTo(geometrySignature(splitBoundary))
    }

    @Test
    fun `controlPoints 로 좌표가 이동한 경계 분할도 서명이 다르다`() {
        // 동일 concat 시퀀스 [P1, P2, P3, P4] 의 경계를 3|1 vs 2|2 로 배치(각 vertices 는 2D).
        val split31 = shapeWith(vertices = listOf(p1, p2, p3), controlPoints = listOf(p4))
        val split22 = shapeWith(vertices = listOf(p1, p2), controlPoints = listOf(p3, p4))

        assertThat(geometrySignature(split31)).isNotEqualTo(geometrySignature(split22))
    }

    @Test
    fun `경계 sentinel 은 결정성을 보존한다`() {
        val vertices = listOf(p1, p2)
        val controlPoints = listOf(p3)

        val first = shapeWith(vertices = vertices, controlPoints = controlPoints)
        val second = shapeWith(vertices = vertices, controlPoints = controlPoints)

        // 동일 geometry 는 sentinel 혼입 후에도 매번 같은 서명(결정성 불변).
        assertThat(geometrySignature(first)).isEqualTo(geometrySignature(second))
        assertThat(geometrySignature(first)).isEqualTo(geometrySignature(first))
    }

    @Test
    fun `controlPoints 가 비어도 서명이 결정적이다`() {
        // 현행 production geometry(controlPoints 빈 리스트)의 결정성 비회귀.
        val vertices = listOf(p1, p2)
        val a = shapeWith(vertices = vertices, controlPoints = emptyList())
        val b = shapeWith(vertices = vertices, controlPoints = emptyList())

        assertThat(geometrySignature(a)).isEqualTo(geometrySignature(b))
    }
}
