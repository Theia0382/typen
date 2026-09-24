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
 * 현행 자식: [StrokeElement] / [ShapeElement] / [ImageElement] (3 종).
 * `TextBoxElement` / `MathFormulaElement` 는 현재 미작성.
 *
 * **단일 list + 겹침 층 zOrder** 정책: `Page.overlays: List<PageElement>` 단일 리스트에
 * 모든 element 를 보관합니다. [zOrder] 는 [StackingTier] 가 정하는 겹침 층 값(합성 1차
 * 키 — 도형·이미지 층 < 손글씨 층)이고, 같은 층 안 순서는 이 리스트의 배열 순서로 정해집니다
 * (합성 순서 함수는 `domain/document/OverlayComposition.kt` 의 `inCompositionOrder`).
 *
 * Domain Layer 순수성 원칙에 따라 본 sealed interface 와 모든 자식은
 * `android.*` / `androidx.*` 의존을 가지지 않습니다.
 *
 * 직렬화: kotlinx.serialization sealed polymorphism (`@SerialName` discriminator) 사용.
 *
 * @property id element 식별자 ([ElementId], Document 안 유일 — I-D6)
 * @property bounds Page-local EMU 절대 좌표 (Page 좌상단 = `(0, 0)` 기준).
 *                  invariant I-PE1: `bounds.width > 0 && bounds.height > 0`
 * @property zOrder 겹침 층 값(합성 1차 키, [StackingTier] 배정 — 작을수록 아래)
 *
 * @see <a href="/Docs/Specs/domain-model/docunote-domain-model-spec">Domain Model spec §3.9 / §5.8</a>
 * @see <a href="/Docs/Specs/layout-engine/docunote-layout-engine-spec">LayoutEngine spec §8.3 Step 4 / §9.3 Step 4 (translatedY 사용처)</a>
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
     * **사용 시나리오** (LayoutEngine spec):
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
     * **deltaY 타입**:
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

/**
 * element 의 겹침 층 값([zOrder])만 바꾼 새 [PageElement] 인스턴스를 반환한다 —
 * [translatedY] 와 같은 방식으로 자식 sealed 3 종이 각자 전 필드를 재생성해 구현한다.
 *
 * `.dnote` reader 의 로드 정규화(`domain/document/OverlayStackNormalization.kt` 의
 * `normalizedStacking`)가 구·외래 문서의 [zOrder] 를 [StackingTier] 값으로 다시 맞출 때
 * 쓴다.
 *
 * 요청한 [zOrder] 가 현재 값과 같으면 **[this] 를 그대로 반환**한다 — 이미 정규형인
 * element 를 다시 만들지 않기 위한 가드다. [StrokeElement] 는 [StrokeElement.points]
 * 리스트를 새로 만들지 않고 **참조를 그대로 옮긴다** — 손글씨 획이 많은 문서를 로드할 때
 * 이 재생성이 점 리스트 전체를 복제하지 않도록 한다.
 *
 * sealed `when` 에 `else` 가 없다 — [PageElement] 에 새 자식이 추가되면 이 함수가 그
 * 종류의 재생성을 다루지 않는 한 컴파일이 실패한다.
 *
 * @param zOrder 새로 배정할 겹침 층 값.
 * @return [zOrder] 를 가진 [PageElement] — 그 외 필드는 전부 보존.
 */
fun PageElement.withZOrder(zOrder: Int): PageElement {
    if (this.zOrder == zOrder) return this
    return when (this) {
        is StrokeElement -> StrokeElement(
            id = id,
            bounds = bounds,
            zOrder = zOrder,
            penType = penType,
            color = color,
            baseWidth = baseWidth,
            points = points
        )
        is ShapeElement -> ShapeElement(
            id = id,
            bounds = bounds,
            zOrder = zOrder,
            shapeType = shapeType,
            geometry = geometry,
            style = style,
            transform = transform
        )
        is ImageElement -> ImageElement(
            id = id,
            bounds = bounds,
            zOrder = zOrder,
            referenceKey = referenceKey,
            mimeType = mimeType,
            transform = transform,
            style = style
        )
    }
}

/**
 * element 가 화면에 실제로 보이는 **표시 rect** — [PageElement.bounds] 에 변환을 반영한 결과.
 *
 * [PageElement.bounds] 는 변환 이전의 base rect 입니다(move/rotate 는 [ShapeElement.transform] /
 * [ImageElement.transform] 의 누적으로 표현되고 `bounds` 자체는 불변으로 둡니다). 선택 메뉴
 * anchor·되돌림 강조 밴드·뷰포트 착지처럼 사용자가 실제로 보는 위치가 필요한 소비자는 `bounds`
 * 가 아니라 이 함수를 읽어야 합니다.
 *
 * sealed `when` 으로 종류를 분기하며 `else` 가 없습니다 — [PageElement] 에 새 자식이 추가되면
 * 이 함수가 그 종류를 다루지 않는 한 컴파일이 실패합니다. 표시 경로가 필요 없는 종류라면
 * `bounds` 를 그대로 반환하는 한 줄이 최소 구현입니다.
 *
 * - [StrokeElement] — `transform` 필드가 없으므로(손글씨는 좌표 자체가 `points` 에 절대
 *   Page-local EMU 로 저장됨) `bounds` 를 그대로 반환합니다.
 * - [ShapeElement] / [ImageElement] — `transform.transformedAabb(bounds)`
 *   ([com.starpiece.docunote.domain.layout.model.ElementTransform.transformedAabb]) 로,
 *   변환이 반영된 축 정렬 경계 상자를 반환합니다.
 *
 * 꼭짓점 변환 산식 자체는 이 함수가 아니라
 * [com.starpiece.docunote.domain.layout.model.ElementTransform.transformedCorners] 가 단일
 * 소유합니다(Layout 모듈) — 이 함수는 element 종류별 dispatch 만 담당합니다.
 *
 * @return 변환이 반영된 표시 rect (Page-local EMU).
 */
fun PageElement.displayBoundsEmu(): RectEMU = when (this) {
    is StrokeElement -> bounds
    is ShapeElement -> transform.transformedAabb(bounds)
    is ImageElement -> transform.transformedAabb(bounds)
}
