package com.starpiece.docunote.domain.shape

import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType

/**
 * 도형 빌더 엔진 인터페이스 — Page-First Domain Model v2 정합 (DOCUNOTE-158 Stage 3).
 *
 * # 책임 (builder-only)
 *
 * 사용자 도형 그리기 입력 (시작점 + 끝점 + 도형 타입 + 스타일) 을 받아 immutable
 * [ShapeElement] (PageElement sealed 자식 2/3) 를 산출합니다. 본 엔진은 *builder 책임만*
 * 수행하며 — Document mutation (Page.overlays 추가) 은 호출자 ([com.starpiece.docunote.application.viewmodel.ShapeViewModel])
 * 가 [com.starpiece.docunote.domain.editor.EditorCommand.AddOverlay] 로 dispatch 합니다.
 *
 * # v1 → v2 마이그레이션 (DOCUNOTE-158 Stage 3 — Tier B-2)
 *
 * - v1 `Paragraph.addElement` 직접 호출 + `parentParagraph` 양방향 참조 설정 책임 폐기
 *   → Document mutation 은 [com.starpiece.docunote.domain.editor.EditorEngine] 의 4-step
 *   atomic transaction 으로 통합.
 * - v1 `getShape(shapeId: String)` / `getShapesInParagraph` / `getAllShapes` /
 *   `updateGeometry` / `updateStyle` / `applyTransform` / `deleteShape` / `findShapeAt`
 *   직접 호출 패턴 폐기 → Page.overlays 조회 / 변경은 호출자 (ViewModel) 가
 *   [com.starpiece.docunote.domain.document.model.Document] / [com.starpiece.docunote.domain.document.model.Page]
 *   immutable copy-on-write 로 직접 수행 (HandwritingViewModel.eraseStrokeElementsAt
 *   패턴 정합).
 * - v1 `id: String` → v2 [com.starpiece.docunote.domain.document.model.ElementId] 정합 —
 *   builder 가 새 ElementId 를 자동 발급.
 *
 * # 사용 예
 *
 * ```kotlin
 * // 사용자 그리기 종료
 * val element: ShapeElement = engine.buildShape(
 *     type = ShapeType.RECTANGLE,
 *     startEMU = PointEMU(100, 200),
 *     endEMU = PointEMU(500, 400),
 *     style = ShapeStyle.DEFAULT
 * )
 * editorViewModel.dispatch(EditorCommand.AddOverlay(targetPageId, element))
 * ```
 *
 * @see ShapeElement
 * @see com.starpiece.docunote.domain.editor.EditorCommand.AddOverlay
 * @see ShapeEngineImpl
 */
interface ShapeEngine {
    /**
     * 도형 빌드 — 시작점 / 끝점 / 도형 타입 / 스타일로부터 immutable [ShapeElement] 산출.
     *
     * # bounds 산출
     *
     * [type] 에 따라 [com.starpiece.docunote.domain.shape.model.ShapeType.createGeometry]
     * 가 [com.starpiece.docunote.domain.shape.model.ShapeGeometry] 를 산출하고, 그 geometry
     * 의 [com.starpiece.docunote.domain.shape.model.ShapeGeometry.calculateBounds] 결과가
     * [ShapeElement.bounds] 로 사용됩니다 (page-local 절대 EMU 좌표).
     *
     * # invariant 보장
     *
     * - **I-PE1**: `bounds.width > 0 && bounds.height > 0` — 단일 점 / 정지 도형의 경우
     *   builder 가 [RectEMU.EPSILON] padding 을 자동 적용합니다.
     *
     * @param type 도형 타입 (LINE / RECTANGLE / ELLIPSE / POLYGON / ARROW / TEXT_BOX).
     * @param startEMU 시작점 (page-local EMU).
     * @param endEMU 끝점 (page-local EMU).
     * @param style 도형 스타일 (선 + 채우기). 기본값 [ShapeStyle.DEFAULT].
     * @param zOrder Page.overlays 안 렌더 순서 (작을수록 아래). 기본값 0 — 호출자가
     *               필요 시 max(existing zOrder) + 1 로 명시 갱신 가능.
     * @return 새 ElementId 가 발급된 immutable [ShapeElement].
     */
    fun buildShape(
        type: ShapeType,
        startEMU: PointEMU,
        endEMU: PointEMU,
        style: ShapeStyle = ShapeStyle.DEFAULT,
        zOrder: Int = 0
    ): ShapeElement

    companion object {
        /**
         * bounds padding (EMU) — I-PE1 invariant 보장을 위한 epsilon.
         *
         * SSoT 는 [RectEMU.EPSILON] 이며, 본 상수는 하위 호환 alias 입니다.
         *
         * @see RectEMU.EPSILON
         */
        @Deprecated(
            message = "RectEMU.EPSILON 을 직접 사용하세요 (DOCUNOTE-166 SSoT 이전).",
            replaceWith = ReplaceWith("RectEMU.EPSILON", "com.starpiece.docunote.domain.layout.model.RectEMU")
        )
        const val BOUNDS_EPSILON_EMU = 1
    }
}
