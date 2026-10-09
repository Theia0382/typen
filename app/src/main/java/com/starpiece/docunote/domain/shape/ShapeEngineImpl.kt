package com.starpiece.docunote.domain.shape

import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.StackingTier
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType

/**
 * [ShapeEngine] 의 표준 구현 — Page-First Domain Model.
 *
 * # 책임 (builder-only)
 *
 * 사용자 도형 그리기 입력으로부터 immutable [ShapeElement] (PageElement sealed 자식 2/3)
 * 를 산출합니다. Document mutation 책임은 보유하지 않습니다 — Page.overlays 추가는 호출자
 * (ShapeViewModel) 가 [com.starpiece.docunote.domain.editor.EditorCommand.AddOverlay] 로
 * dispatch 합니다.
 *
 * # 도메인 모델
 *
 * - Document mutation 책임이 없다 (Page.overlays 추가는
 *   EditorEngine.execute 4-step atomic transaction 으로 통합).
 * - 도형은 Page.overlays 에 보유되며 Paragraph 계층과 분리된다 (Page-First).
 * - [ShapeElement] 는 immutable `class` (PageElement
 *   sealed) 이며 ElementId 로 식별하고, bounds 는 init 단계에서 calculateBounds 결과로 산출한다.
 *
 * # 사용 예
 *
 * ```kotlin
 * val engine: ShapeEngine = ShapeEngineImpl()
 * val element = engine.buildShape(
 *     type = ShapeType.RECTANGLE,
 *     startEMU = PointEMU(100, 200),
 *     endEMU = PointEMU(500, 400)
 * )
 * editorViewModel.dispatch(EditorCommand.AddOverlay(EditorCommand.AddOverlay.Target.Page(ownerPageId), element))
 * ```
 */
class ShapeEngineImpl : ShapeEngine {

    override fun buildShape(
        type: ShapeType,
        startEMU: PointEMU,
        endEMU: PointEMU,
        style: ShapeStyle
    ): ShapeElement {
        // 1. Geometry 산출 (ShapeType.createGeometry 활용).
        val geometry = type.createGeometry(startEMU, endEMU)

        // 2. bounds 산출 (geometry.calculateBounds 결과 사용).
        val rawBounds = geometry.calculateBounds()

        // 3. I-PE1 invariant 보장: width / height > 0 (단일 점 / 정지 도형 padding).
        val bounds = rawBounds.ensurePositive()

        // 4. immutable ShapeElement 산출 (ElementId 신규 발급, 도형·이미지 겹침 층 배정).
        return ShapeElement(
            id = ElementId.generate(),
            bounds = bounds,
            zOrder = StackingTier.GRAPHICS.zOrder,
            shapeType = type,
            geometry = geometry,
            style = style
        )
    }

}
