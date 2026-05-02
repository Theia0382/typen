package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.domain.layout.model.RectEMU
import kotlinx.serialization.Serializable

/**
 * Page overlay element (자유 배치 element) 의 sealed super type.
 *
 * Page 의 `overlays` 에서 사용되는 element 들의 공통 super type 으로, Page 좌상단을
 * `(0, 0)` 으로 하는 Page-local EMU 좌표계의 절대 좌표 [bounds] 와 [zOrder] 를 공통
 * 약속으로 가집니다.
 *
 * v0.x 자식: [StrokeElement] / [ShapeElement] / [ImageElement] (3 종, Planning D6).
 * `TextBoxElement` / `MathFormulaElement` 는 본 버전에서 미작성 (Planning D6 명시).
 *
 * **단일 list + 명시 zOrder** 정책: `Page.overlays: List<PageElement>` 단일 리스트에
 * 모든 element 를 보관하고, 렌더 순서는 [zOrder] 필드로 명시합니다 (작을수록 아래).
 *
 * Domain Layer 순수성 원칙에 따라 본 sealed interface 와 모든 자식은
 * `android.*` / `androidx.*` 의존을 가지지 않습니다.
 *
 * 직렬화: kotlinx.serialization sealed polymorphism (`@SerialName` discriminator) 사용.
 *
 * @property id element 식별자 ([ElementId], Document 안 유일 — I-D6)
 * @property bounds Page-local EMU 절대 좌표 (Page 좌상단 = `(0, 0)` 기준).
 *                  invariant I-PE1: `bounds.width > 0 && bounds.height > 0`
 * @property zOrder 같은 Page overlay 안 렌더 순서 (작을수록 아래)
 *
 * @see <a href="/Docs/Specs/domain-model/docunote-domain-model-spec-v0.2">Domain Model spec v0.2 §3.9 / §5.8</a>
 */
@Serializable
sealed interface PageElement {
    val id: ElementId
    val bounds: RectEMU
    val zOrder: Int
}
