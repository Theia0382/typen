package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.model.RectEMU
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 손글씨 스트로크 element ([PageElement] 의 sealed 자식 1/3).
 *
 * Page-First Domain Model v2 에서 손글씨 스트로크는 [PageElement] 자식으로 직접 정의됩니다.
 *
 * **D4 결정** (Planning §결정 매트릭스): v1 의 `Stroke` 클래스 (handwriting/model/Stroke.kt) 는
 * 본 이슈 범위에서 폐기됩니다. v2 에서는 손글씨 고유 속성 ([penType] / [color] / [baseWidth] /
 * [points]) 을 본 element 의 inline 필드로 직접 보유합니다.
 *
 * Stroke 클래스 자체의 폐기는 Stage 8 (v1 폐기) 에서 수행됩니다. 본 Stage 에서는
 * Stroke 클래스를 import 하지 않고, [PenType] / [StrokePoint] 만 재사용합니다.
 *
 * 좌표계: 모든 좌표는 Page-local EMU. [bounds] 는 Page 좌상단 = `(0, 0)` 기준 절대 좌표.
 * 직렬화: `@SerialName("stroke")` 으로 [PageElement] sealed polymorphism discriminator 부여.
 *
 * **invariant**:
 * - **I-PE1** ([PageElement] 공통): `bounds.width > 0 && bounds.height > 0` —
 *   init 블록에서 검증, 위반 시 [DomainInvariantViolation] throw.
 *
 * @property id element 식별자 ([ElementId], Document 안 유일)
 * @property bounds Page-local EMU 바운딩 박스
 * @property zOrder 같은 Page overlay 안 렌더 순서 (작을수록 아래)
 * @property penType 펜 타입 (PEN / PRESSURE_PEN / HIGHLIGHTER / ERASER)
 * @property color 펜 색상 (ARGB Int)
 * @property baseWidth 펜 기본 굵기 (Points 단위, [PenType.getDefaultWidth] 등 참고)
 * @property points 스트로크 점 sequence (EMU 좌표 + 필압 + 시각)
 *
 * @see PageElement
 * @see PenType
 * @see StrokePoint
 * @see <a href="/Docs/Specs/domain-model/docunote-domain-model-spec-v0.2">Domain Model spec v0.2 §3.9.1 / §5.8</a>
 */
@Serializable
@SerialName("stroke")
class StrokeElement(
    override val id: ElementId,
    override val bounds: RectEMU,
    override val zOrder: Int,
    val penType: PenType,
    val color: Int,
    val baseWidth: Float,
    val points: List<StrokePoint>
) : PageElement {

    init {
        // I-PE1: bounds.width > 0 && bounds.height > 0
        if (bounds.width <= 0 || bounds.height <= 0) {
            throw DomainInvariantViolation(
                message = "StrokeElement.bounds must have positive width and height " +
                        "(got width=${bounds.width}, height=${bounds.height})",
                invariantId = "I-PE1"
            )
        }
    }
}
