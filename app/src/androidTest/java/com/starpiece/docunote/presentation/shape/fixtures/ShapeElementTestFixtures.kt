package com.starpiece.docunote.presentation.shape.fixtures

import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType

/**
 * androidTest 공유 [ShapeElement] v2 fixture (DOCUNOTE-185 D-185-3=A SSoT).
 *
 * v1 `ShapeElement(shapeType, geometry, style).also { it.updateBounds() }` 패턴을
 * v2 immutable ctor 단일 호출 site로 캡슐화합니다.
 *
 * # 공유 파일 (Stage 3 / Stage 4에서 호출)
 *
 * - `ShapeRenderingTest` (`presentation/shape/`) — 14 testcase × 14 ctor site
 * - `ShapeLayerTest` (`presentation/compose/shape/`) — 7 testcase × 3 ctor site
 *
 * # SSoT 정합
 *
 * - [id] = [ElementId.generate] 자동 발급 (testcase에 ID 검증 부재 정합, UDQ-185-3=A)
 * - [bounds] = [ShapeGeometry.calculateBounds] 자동 계산
 * - [zOrder] = 0 기본값 (overload로 명시 가능)
 * - [ShapeElement.transform] = [ElementTransform.IDENTITY] 고정
 *
 * # I-PE1 invariant 보장
 *
 * `bounds.width > 0 && bounds.height > 0`을 보장하기 위해, vertices가 동일 좌표 또는
 * 단일 점인 경우 1 EMU 보강합니다 (`ShapeViewModelTest.shapeElementAt` 패턴 정합).
 *
 * @param type [ShapeType] — RECTANGLE / ELLIPSE / LINE / POLYGON / ARROW / TEXT_BOX
 * @param vertices 꼭짓점 (Page-local EMU 좌표) — bounds 자동 계산 대상
 * @param style 선 / 채우기 스타일 (기본값 = [ShapeStyle.DEFAULT])
 * @param zOrder zOrder (기본값 = 0)
 * @return v2 [ShapeElement] (id 자동 발급, bounds 자동 계산, transform IDENTITY 고정)
 */
fun makeShapeElement(
    type: ShapeType,
    vertices: List<PointEMU>,
    style: ShapeStyle = ShapeStyle.DEFAULT,
    zOrder: Int = 0
): ShapeElement {
    val geometry = ShapeGeometry(vertices = vertices)
    val rawBounds = geometry.calculateBounds()
    // I-PE1 invariant 보장 — 동일 좌표 / 단일 점이면 RectEMU.EPSILON 보강.
    val safeBounds = RectEMU(
        left = rawBounds.left,
        top = rawBounds.top,
        right = if (rawBounds.right > rawBounds.left) rawBounds.right else rawBounds.left + RectEMU.EPSILON,
        bottom = if (rawBounds.bottom > rawBounds.top) rawBounds.bottom else rawBounds.top + RectEMU.EPSILON
    )
    return ShapeElement(
        id = ElementId.generate(),
        bounds = safeBounds,
        zOrder = zOrder,
        shapeType = type,
        geometry = geometry,
        style = style,
        transform = ElementTransform.IDENTITY
    )
}
