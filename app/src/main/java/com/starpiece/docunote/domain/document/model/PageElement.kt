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
 * @see <a href="/Docs/Specs/layout-engine/docunote-layout-engine-spec-v0.3">LayoutEngine spec v0.3 §8.3 Step 4 / §9.3 Step 4 (translatedY 사용처)</a>
 */
@Serializable
sealed interface PageElement {
    val id: ElementId
    val bounds: RectEMU
    val zOrder: Int

    /**
     * Page-local Y 축 평행 이동 — overlay 좌표계 변환 전용 메서드.
     *
     * Y 방향으로 [deltaY] EMU 만큼 평행 이동된 새 [PageElement] 인스턴스를 반환합니다.
     * 자식 sealed 자식 3 종 ([StrokeElement] / [ShapeElement] / [ImageElement]) 이 각자
     * 자기 좌표 표현 (bounds + 도형 안 점 sequence / Stroke 점 sequence) 을 일관 평행
     * 이동합니다.
     *
     * **사용 시나리오** (LayoutEngine spec v0.3):
     * - **Split** (§8.3 Step 4): 분할 후 newPermanentPage 측 overlay 좌표계 변환 —
     *   `overlay.translatedY(-splitLineY)` (위로 이동, 분할선이 새 page 의 (0, 0) 이 됨).
     * - **Merge** (§9.3 Step 4): merged 측 overlay 를 anchor 좌표계로 결합 —
     *   `overlay.translatedY(deltaY)` (아래로 이동, deltaY > 0 — merged 의 (0, 0) 이
     *   anchor 의 (0, deltaY) 가 됨).
     *
     * **invariant 보존**:
     * - **I-PE1**: bounds 평행 이동은 width / height 를 변경하지 않으므로 자동 보존.
     * - **id / zOrder / 자식 inline 필드** 모두 보존 (좌표 외 모든 필드 불변).
     *
     * **deltaY 타입** (UDQ-4 결정):
     * - 시그니처는 `Long` 으로 선언 — Spec §9.3 Step 1 의 `deltaY` 산출 공식 (overlay
     *   배치 / contentArea 산출 등) 이 의미 단위로 long-safe (오버플로우 0).
     * - 자식 구현체 안에서 [RectEMU] (Int 보유) 와 [com.starpiece.docunote.domain.handwriting.model.StrokePoint]
     *   (Int 좌표 보유) 평행 이동 시 `Int` 로 narrow conversion. 단일 페이지 height 가
     *   Int 안전 영역에 충분 (PermanentPage height 최댓값 << Int.MAX_VALUE).
     *
     * @param deltaY Y 방향 평행 이동량 (EMU). 양수 = 아래로, 음수 = 위로. 0 이면 동등 의미
     *               의 인스턴스를 반환합니다 (idempotent).
     * @return Y 좌표가 [deltaY] 만큼 이동된 새 [PageElement] 인스턴스. id / zOrder / 좌표
     *         외 inline 필드는 모두 보존.
     */
    fun translatedY(deltaY: Long): PageElement
}
