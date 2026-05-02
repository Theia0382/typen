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
 * - `SelectableElement` 인터페이스 구현 **폐기** (선택/핸들 책임은 Application/Presentation 으로 이전)
 *
 * **inline 필드 보존**: [shapeType] / [geometry] / [style] / [transform] 4 필드는 v1 의
 * 의미를 그대로 유지합니다. 좌표계는 모두 Page-local EMU.
 *
 * 직렬화: `@SerialName("shape")` 으로 [PageElement] sealed polymorphism discriminator 부여.
 *
 * **invariant**:
 * - **I-PE1** ([PageElement] 공통): `bounds.width > 0 && bounds.height > 0` —
 *   init 블록에서 검증, 위반 시 [DomainInvariantViolation] throw.
 *
 * **v1 break 의도된 영역** (Acceptance Criteria #1 단서, Stage 8 누적 break):
 * - `Paragraph.elements: List<ParagraphElement>` 의 `ShapeElement` 사용처
 * - `ShapeElement.parentParagraph` 참조 코드
 * - `SelectableElement` 다형 사용 (containsPoint / getHandlePositions 등)
 * - `ShapeElement.id: String` 사용 (이제 [ElementId])
 *
 * 위 break 는 Stage 8 (v1 폐기) / 후속 이슈 (Application / Presentation 흡수) 에서 해소됩니다.
 *
 * @property id element 식별자 ([ElementId], Document 안 유일)
 * @property bounds Page-local EMU 바운딩 박스
 * @property zOrder 같은 Page overlay 안 렌더 순서 (작을수록 아래)
 * @property shapeType 도형 타입 (LINE / RECTANGLE / ELLIPSE / POLYGON / ARROW / TEXT_BOX)
 * @property geometry 꼭짓점 / 제어점 (EMU 좌표)
 * @property style 선 스타일 + 채우기 스타일
 * @property transform 변환 정보 (이동, 회전, 스케일)
 *
 * @see PageElement
 * @see ShapeType
 * @see ShapeGeometry
 * @see ShapeStyle
 * @see ElementTransform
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
    }
}
