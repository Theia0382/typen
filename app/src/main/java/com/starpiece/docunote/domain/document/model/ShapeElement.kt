package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 도형 element ([PageElement] 의 sealed 자식 2/3).
 *
 * Page-First Domain Model v2 재작성: 기존 v1 의 `ShapeElement: ParagraphElement` 에서
 * `ShapeElement: PageElement` 로 sealed 분기를 변경합니다.
 *
 * **변경 요약 (v1 → v2)**:
 * - 부모 sealed: `ParagraphElement` → [PageElement]
 * - `parentParagraph: Paragraph?` 양방향 참조 **폐기** (v2 단방향 트리)
 * - `bounds` 가 `var` (mutable) → `val` (immutable, [PageElement] 공통)
 * - `id` 타입: `String` → [ElementId] (v2 식별자 표준)
 * - `SelectableElement` 인터페이스 구현 **폐기** → **삭제** (DOCUNOTE-166 D3=A, 선택/핸들 책임은 Application/Presentation 으로 이전)
 *
 * **inline 필드 보존**: [shapeType] / [geometry] / [style] / [transform] 4 필드는 v1 의
 * 의미를 그대로 유지합니다. 좌표계는 모두 Page-local EMU.
 *
 * 직렬화: `@SerialName("shape")` 으로 [PageElement] sealed polymorphism discriminator 부여.
 *
 * **SSoT 정책 (DOCUNOTE-166 D1=A)**:
 * - [geometry] (꼭짓점 / 제어점) 가 도형의 **단일 진실 공급원 (SSoT)**.
 * - [bounds] 는 [geometry] 에서 파생된 캐시 값 (`geometry.calculateBounds()` + epsilon padding).
 * - wire format (.dnote) 에는 두 필드 모두 저장 (역직렬화 호환).
 * - invariant **I-SE1** 이 bounds-geometry 정합을 보호.
 *
 * **invariant**:
 * - **I-PE1** ([PageElement] 공통): `bounds.width > 0 && bounds.height > 0` —
 *   init 블록에서 검증, 위반 시 [DomainInvariantViolation] throw.
 * - **I-SE1** (DOCUNOTE-166 D2=A): `bounds ≈ geometry.calculateBounds()` —
 *   bounds 의 각 값 (left/top/right/bottom) 이 geometry.calculateBounds() 의
 *   대응 값과 [RectEMU.EPSILON] 이내여야 함. 위반 시 [DomainInvariantViolation] throw.
 *
 * **v1 break 의도된 영역** (Acceptance Criteria #1 단서, Stage 8 누적 break):
 * - `Paragraph.elements: List<ParagraphElement>` 의 `ShapeElement` 사용처
 * - `ShapeElement.parentParagraph` 참조 코드
 * - `SelectableElement` 다형 사용 (containsPoint / getHandlePositions 등) — DOCUNOTE-166 Stage 3 에서 인터페이스 삭제 완료
 * - `ShapeElement.id: String` 사용 (이제 [ElementId])
 *
 * 위 break 는 Stage 8 (v1 폐기) / 후속 이슈 (Application / Presentation 흡수) 에서 해소됩니다.
 *
 * @property id element 식별자 ([ElementId], Document 안 유일)
 * @property bounds Page-local EMU 바운딩 박스 — [geometry] 에서 파생된 캐시 값.
 *                  [geometry].calculateBounds() 와 정합 (I-SE1 invariant, epsilon [RectEMU.EPSILON] 허용).
 * @property zOrder 같은 Page overlay 안 렌더 순서 (작을수록 아래)
 * @property shapeType 도형 타입 (LINE / RECTANGLE / ELLIPSE / POLYGON / ARROW / TEXT_BOX)
 * @property geometry 꼭짓점 / 제어점 (EMU 좌표) — 도형의 **SSoT** (DOCUNOTE-166 D1=A).
 *                    [bounds] 는 본 필드에서 파생.
 * @property style 선 스타일 + 채우기 스타일
 * @property transform 변환 정보 (이동, 회전, 스케일)
 *
 * @see PageElement
 * @see ShapeType
 * @see ShapeGeometry
 * @see ShapeStyle
 * @see ElementTransform
 * @see RectEMU.EPSILON
 * @see <a href="/Docs/Specs/domain-model/docunote-domain-model-spec-v0.2">Domain Model spec v0.2 §3.9.2 / §5.8</a>
 */
@Serializable
@SerialName("shape")
class ShapeElement(
    override val id: ElementId,
    override val bounds: RectEMU,
    override val zOrder: Int,
    val shapeType: ShapeType,
    val geometry: ShapeGeometry,
    val style: ShapeStyle = ShapeStyle.DEFAULT,
    val transform: ElementTransform = ElementTransform.IDENTITY
) : PageElement {

    init {
        // I-PE1: bounds.width > 0 && bounds.height > 0
        if (bounds.width <= 0 || bounds.height <= 0) {
            throw DomainInvariantViolation(
                message = "ShapeElement.bounds must have positive width and height " +
                        "(got width=${bounds.width}, height=${bounds.height})",
                invariantId = "I-PE1"
            )
        }

        // I-SE1 (DOCUNOTE-166 D1=A + D2=A): bounds ≈ geometry.calculateBounds() (epsilon 허용).
        // geometry 가 도형의 SSoT 이므로, bounds 는 geometry.calculateBounds() 와
        // RectEMU.EPSILON (1 EMU) 이내로 정합해야 한다.
        val geometryBounds = geometry.calculateBounds()
        val epsilon = RectEMU.EPSILON
        if (!(withinEpsilon(bounds.left, geometryBounds.left, epsilon) &&
                    withinEpsilon(bounds.top, geometryBounds.top, epsilon) &&
                    withinEpsilon(bounds.right, geometryBounds.right, epsilon) &&
                    withinEpsilon(bounds.bottom, geometryBounds.bottom, epsilon))
        ) {
            throw DomainInvariantViolation(
                message = "ShapeElement.bounds must match geometry.calculateBounds() " +
                        "within epsilon $epsilon EMU " +
                        "(bounds=$bounds, geometryBounds=$geometryBounds)",
                invariantId = "I-SE1"
            )
        }
    }

    companion object {
        /**
         * I-SE1 epsilon 비교 (bounds 와 geometry.calculateBounds() 정합 검증).
         *
         * @param actual bounds 필드 값
         * @param expected geometry.calculateBounds() 필드 값
         * @param epsilon 허용 오차 (EMU)
         * @return 오차 범위 내이면 true
         */
        private fun withinEpsilon(actual: Long, expected: Long, epsilon: Long): Boolean =
            kotlin.math.abs(actual - expected) <= epsilon
    }

    /**
     * Y 축 평행 이동된 새 [ShapeElement] 반환 ([PageElement.translatedY] override).
     *
     * **평행 이동 대상 좌표** (Page-local 절대 EMU 좌표 보유):
     * - [bounds] 의 `top` / `bottom` 만 [deltaY] 만큼 이동.
     * - [geometry] 의 `vertices` / `controlPoints` 모든 점의 `y` 좌표를 [deltaY] 만큼 이동
     *   ([ShapeGeometry.calculateBounds] 가 vertices 로 bounds 를 산출하는 구조에서
     *   vertices 가 Page-local 절대 좌표임이 입증). [ShapeGeometry.translatedY] helper 사용.
     *
     * **bounds-geometry 동기화**: bounds 와 geometry 에 동일한 [deltaY] 를 병행 적용하므로
     * I-SE1 invariant (bounds ≈ geometry.calculateBounds()) 가 자동 보존됩니다.
     *
     * **transform 보존 근거**: [transform] ([com.starpiece.docunote.domain.layout.model.ElementTransform])
     * 은 base geometry 위에 적용되는 보조 affine 변환 (Scale → Rotate → Translate). offsetX /
     * offsetY 는 base 좌표 위 추가 이동량이므로 base geometry / bounds 가 Y 평행 이동된
     * 상태에서도 그대로 적용 가능 (transform 자체는 평행 이동 보조량을 변경하지 않음).
     *
     * **inline 필드 보존**: [id] / [zOrder] / [shapeType] / [style] / [transform] 모두 보존.
     *
     * **타입** (DOCUNOTE-163 Phase 1 Stage 3, D9=A 정합): [bounds] (RectEMU, Long) 및
     * [geometry] ([ShapeGeometry.translatedY] Long 시그니처) 모두 Long 자연 처리.
     *
     * @param deltaY Y 방향 평행 이동량 (EMU). 양수 = 아래로, 음수 = 위로.
     * @return 좌표가 평행 이동된 새 [ShapeElement] (id / zOrder / shape 속성 보존).
     */
    override fun translatedY(deltaY: Long): ShapeElement {
        // DOCUNOTE-163 Phase 1 Stage 3 (D9=A 정합): bounds / geometry 모두 Long 자연 처리.
        val translatedBounds = bounds.copy(
            top = bounds.top + deltaY,
            bottom = bounds.bottom + deltaY
        )
        val translatedGeometry = geometry.translatedY(deltaY)
        return ShapeElement(
            id = id,
            bounds = translatedBounds,
            zOrder = zOrder,
            shapeType = shapeType,
            geometry = translatedGeometry,
            style = style,
            transform = transform
        )
    }
}
