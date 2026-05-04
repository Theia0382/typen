package com.starpiece.docunote.domain.shape

import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType

/**
 * [ShapeEngine] 의 표준 구현 — Page-First Domain Model v2 정합 (DOCUNOTE-158 Stage 3).
 *
 * # 책임 (builder-only)
 *
 * 사용자 도형 그리기 입력으로부터 immutable [ShapeElement] (PageElement sealed 자식 2/3)
 * 를 산출합니다. Document mutation 책임은 보유하지 않습니다 (v1 의 `Paragraph.addElement`
 * 직접 호출 / `parentParagraph` 양방향 참조 설정 패턴 폐기) — Page.overlays 추가는 호출자
 * (ShapeViewModel) 가 [com.starpiece.docunote.domain.editor.EditorCommand.AddOverlay] 로
 * dispatch 합니다.
 *
 * # v1 → v2 마이그레이션 (DOCUNOTE-158 Stage 3 — Tier B-2)
 *
 * - v1 `Document` 인자 의존 → 폐기 (Document mutation 책임 제거 — Page.overlays 추가는
 *   EditorEngine.execute 4-step atomic transaction 으로 통합).
 * - v1 `Paragraph` 인자 의존 → 폐기 (도형은 v2 에서 Page.overlays 에 보유, Paragraph
 *   계층과 분리 — Page-First 정합).
 * - v1 `ShapeElement.id: String` / `parentParagraph` / `updateBounds()` / `containsPoint()`
 *   / `data class copy()` 의존 → 폐기. v2 [ShapeElement] 는 immutable `class` (PageElement
 *   sealed) 이며 ElementId 식별, bounds 는 init 단계에서 calculateBounds 결과로 산출.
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
 * editorViewModel.dispatch(EditorCommand.AddOverlay(targetPageId, element))
 * ```
 */
class ShapeEngineImpl : ShapeEngine {

    override fun buildShape(
        type: ShapeType,
        startEMU: PointEMU,
        endEMU: PointEMU,
        style: ShapeStyle,
        zOrder: Int
    ): ShapeElement {
        // 1. Geometry 산출 (ShapeType.createGeometry 활용 — v1 알고리즘 보존).
        val geometry = type.createGeometry(startEMU, endEMU)

        // 2. bounds 산출 (geometry.calculateBounds 결과 사용).
        val rawBounds = geometry.calculateBounds()

        // 3. I-PE1 invariant 보장: width / height > 0 (단일 점 / 정지 도형 padding).
        val bounds = ensurePositiveBounds(rawBounds)

        // 4. immutable ShapeElement 산출 (ElementId 신규 발급).
        return ShapeElement(
            id = ElementId.generate(),
            bounds = bounds,
            zOrder = zOrder,
            shapeType = type,
            geometry = geometry,
            style = style
        )
    }

    /**
     * I-PE1 invariant 보장 — `bounds.width > 0 && bounds.height > 0` 를 위한 epsilon padding
     * 적용.
     *
     * 단일 점 도형 / 동일 좌표 시작점-끝점의 경우 calculateBounds 가 width / height = 0 인
     * RectEMU 를 산출할 수 있으므로, [ShapeEngine.BOUNDS_EPSILON_EMU] padding 을 right /
     * bottom 에 적용합니다 (1 EMU = 1/914400 inch, 시각적 영향 0).
     */
    private fun ensurePositiveBounds(bounds: RectEMU): RectEMU {
        val right = if (bounds.right > bounds.left) {
            bounds.right
        } else {
            bounds.left + ShapeEngine.BOUNDS_EPSILON_EMU
        }
        val bottom = if (bounds.bottom > bounds.top) {
            bounds.bottom
        } else {
            bounds.top + ShapeEngine.BOUNDS_EPSILON_EMU
        }
        return RectEMU(
            left = bounds.left,
            top = bounds.top,
            right = right,
            bottom = bottom
        )
    }
}
