package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.RectEMU
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 이미지 element ([PageElement] 의 sealed 자식 3/3).
 *
 * Page-First Domain Model v2 재작성: 기존 v1 의 `ImageElement: ParagraphElement` 에서
 * `ImageElement: PageElement` 로 sealed 분기를 변경합니다.
 *
 * **변경 요약 (v1 → v2)**:
 * - 부모 sealed: `ParagraphElement` → [PageElement]
 * - `parentParagraph: Paragraph?` 양방향 참조 **폐기** (v2 단방향 트리)
 * - `bounds` 가 `var` (mutable) → `val` (immutable, [PageElement] 공통)
 * - `id` 타입: `String` → [ElementId] (v2 식별자 표준)
 * - `SelectableElement` 인터페이스 구현 **폐기** → **삭제** (DOCUNOTE-166 D3=A, 선택/핸들 책임은 Application/Presentation 으로 이전)
 * - `imageData: String` (Base64 inline) **폐기** → [referenceKey] 단일화
 *   (DOCUNOTE-120 패턴, .dnote v2.1 §6.6.4 — 이미지 바이너리는 `.dnote` media/ 파트로 분리)
 * - `originalWidth` / `originalHeight` 필드 폐기 (실 이미지 크기는 [referenceKey] 가
 *   참조하는 media 파트에서 디코딩 단계에서 결정. 모델은 [bounds] 만 보유 — Page 좌표계 의 시각 크기)
 *
 * **inline 필드 보존**: [mimeType] / [transform] 필드는 v1 의 의미를 그대로 유지합니다.
 * 회전 / crop 등 부가 속성은 향후 spec 확장 영역.
 *
 * 직렬화: `@SerialName("image")` 으로 [PageElement] sealed polymorphism discriminator 부여.
 *
 * **invariant**:
 * - **I-PE1** ([PageElement] 공통): `bounds.width > 0 && bounds.height > 0` —
 *   init 블록에서 검증, 위반 시 [DomainInvariantViolation] throw.
 *
 * **referenceKey 형식**: `.dnote` v2.1 §6.6.4 명명 규칙 (예: `media/img-{uuid}.png`).
 * 형식 검증은 본 element 책임이 아니며, [com.starpiece.docunote.domain.document.validation.DocumentValidator]
 * (Stage 7 추가 예정) 또는 .dnote reader 가 별도로 수행합니다.
 *
 * **v1 break 의도된 영역** (Acceptance Criteria #1 단서, Stage 8 누적 break):
 * - `Paragraph.elements: List<ParagraphElement>` 의 `ImageElement` 사용처
 * - `ImageElement.parentParagraph` 참조 코드
 * - `ImageElement.imageData` (Base64 inline) 사용 코드 — referenceKey 기반으로 전환 필요
 * - `ImageElement.originalWidth` / `originalHeight` 사용 코드 — bounds 기반 또는 media 디코딩으로 전환
 * - `SelectableElement` 다형 사용 (containsPoint / getHandlePositions 등) — DOCUNOTE-166 Stage 3 에서 인터페이스 삭제 완료
 * - `ImageElement.id: String` 사용 (이제 [ElementId])
 *
 * 위 break 는 Stage 8 (v1 폐기) / 후속 이슈 (Application / Presentation 흡수) 에서 해소됩니다.
 *
 * @property id element 식별자 ([ElementId], Document 안 유일)
 * @property bounds Page-local EMU 바운딩 박스 (이미지 시각 크기)
 * @property zOrder 같은 Page overlay 안 렌더 순서 (작을수록 아래)
 * @property referenceKey `.dnote` 안 media/ 파트 entry key (예: `media/img-{uuid}.png`).
 *                        실제 이미지 바이너리는 `.dnote` media 파트에 저장됨 (DOCUNOTE-120 패턴).
 * @property mimeType MIME 타입 (`"image/png"`, `"image/jpeg"`, `"image/webp"`)
 * @property transform 변환 정보 (이동, 회전, 스케일)
 *
 * @see PageElement
 * @see ElementTransform
 * @see <a href="/Docs/Specs/domain-model/docunote-domain-model-spec-v0.2">Domain Model spec v0.2 §3.9.3 / §5.8</a>
 * @see <a href="/Docs/Specs/dnote/dnote-format-spec-v2.1">.dnote format spec v2.1 §6.6.4</a>
 */
@Serializable
@SerialName("image")
class ImageElement(
    override val id: ElementId,
    override val bounds: RectEMU,
    override val zOrder: Int,
    val referenceKey: String,
    val mimeType: String,
    val transform: ElementTransform = ElementTransform.IDENTITY
) : PageElement {

    init {
        // I-PE1: bounds.width > 0 && bounds.height > 0
        if (bounds.width <= 0 || bounds.height <= 0) {
            throw DomainInvariantViolation(
                message = "ImageElement.bounds must have positive width and height " +
                        "(got width=${bounds.width}, height=${bounds.height})",
                invariantId = "I-PE1"
            )
        }
    }

    /**
     * Y 축 평행 이동된 새 [ImageElement] 반환 ([PageElement.translatedY] override).
     *
     * **평행 이동 대상 좌표**:
     * - [bounds] 의 `top` / `bottom` 만 [deltaY] 만큼 이동.
     *
     * **referenceKey / mimeType / transform 보존 근거**:
     * - [referenceKey] / [mimeType] 은 좌표 무관 (`.dnote` media/ 파트 entry key + MIME).
     * - [transform] ([com.starpiece.docunote.domain.layout.model.ElementTransform]) 은 base
     *   bounds 위에 적용되는 보조 affine 변환 (Scale → Rotate → Translate). offsetX /
     *   offsetY 는 base 좌표 위 추가 이동량이므로 bounds 가 Y 평행 이동된 상태에서도 그
     *   대로 적용 가능 (transform 자체는 평행 이동 보조량을 변경하지 않음).
     *
     * **inline 필드 보존**: [id] / [zOrder] / [referenceKey] / [mimeType] / [transform] 모두 보존.
     *
     * **타입** (DOCUNOTE-163 Phase 1 Stage 3, D9=A 정합): [bounds] (RectEMU, Long) 산술은
     * Long 자연 처리.
     *
     * @param deltaY Y 방향 평행 이동량 (EMU). 양수 = 아래로, 음수 = 위로.
     * @return 좌표가 평행 이동된 새 [ImageElement] (id / zOrder / image 속성 보존).
     */
    override fun translatedY(deltaY: Long): ImageElement {
        // DOCUNOTE-163 Phase 1 Stage 3 (D9=A 정합): bounds 산술 Long 자연 처리.
        val translatedBounds = bounds.copy(
            top = bounds.top + deltaY,
            bottom = bounds.bottom + deltaY
        )
        return ImageElement(
            id = id,
            bounds = translatedBounds,
            zOrder = zOrder,
            referenceKey = referenceKey,
            mimeType = mimeType,
            transform = transform
        )
    }
}
