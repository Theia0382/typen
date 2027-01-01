package com.starpiece.typen.document.model

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.OverlayReorder
import com.starpiece.typen.document.ElementId

/**
 * Page overlay element (자유 배치 element) 의 sealed super type.
 *
 * Page 의 `overlays` 에서 사용되는 element 들의 공통 super type 으로, Page 좌상단을
 * `(0, 0)` 으로 하는 Page-local EMU 좌표계의 절대 좌표 [bounds] 와 [zOrder] 를 공통
 * 약속으로 가집니다.
 *
 * 현행 자식: [StrokeElement] / [ShapeElement] / [ImageElement] (3 종).
 * 새 자식 종류는 추상 멤버([withZOrder])를 구현하고 포괄 갈래(`else`) 없는
 * 종류 `when` 들에서 자기 갈래를 정해야 컴파일되며, 컴파일이 가리키지 않는 참여 지점까지 담은
 * 절차는 element 종류 추가 가이드(아래 `@see`)에 있습니다.
 *
 * **단일 list + 겹침 층 zOrder** 정책: `Page.overlays: List<PageElement>` 단일 리스트에
 * 모든 element 를 보관합니다. [zOrder] 는 [StackingTier] 가 정하는 겹침 층 값(합성 1차
 * 키 — 도형·이미지 층 < 손글씨 층)이고, 같은 층 안 순서는 이 리스트의 배열 순서로 정해집니다
 * (합성 순서 함수는 [inCompositionOrder]).
 *
 * Domain Layer 순수성 원칙에 따라 본 sealed interface 와 모든 자식은
 * `android.*` / `androidx.*` 의존을 가지지 않습니다.
 *
 * 직렬화: 이 타입은 직렬화 어노테이션을 갖지 않는다 — Page 의 `overlays` 는 contextual 값이고, `.typen` wire
 * (`"type"` 갈래 + 종류별 필드)는 Data 층의 overlay 직렬화기가 쓰고 읽는다.
 *
 * @property id element 식별자 ([ElementId], Document 안 유일 — I-D6)
 * @property bounds Page-local EMU 절대 좌표 (Page 좌상단 = `(0, 0)` 기준).
 *                  invariant I-PE1: `bounds.width > 0 && bounds.height > 0`
 * @property zOrder 겹침 층 값(합성 1차 키, [StackingTier] 배정 — 작을수록 아래)
 *
 * @see <a href="docs/Specs/domain-model/domain-model-spec.md">Domain Model spec §3.9 / §5.8</a>
 * @see <a href="/Guidelines/element종류추가가이드">element 종류 추가 가이드</a>
 */
sealed interface PageElement {
    val id: ElementId
    val bounds: RectEMU
    val zOrder: Int

    /**
     * 겹침 층 값([zOrder])만 바꾼 [PageElement] 를 반환합니다 — 로드 정규화 전용 메서드.
     *
     * sealed 자식 3 종 ([StrokeElement] / [ShapeElement] / [ImageElement]) 이 각자 전 필드를
     * 재생성해 구현합니다. 추상 멤버이므로 새 자식이
     * 추가되면 이 메서드를 구현하기 전까지 컴파일이 실패합니다.
     *
     * **사용 시나리오**: `.typen` reader 의 로드 정규화
     * ([Document.normalizedStacking]) 가
     * 구·외래 문서의 [zOrder] 를 [StackingTier] 값으로 다시 맞출 때 씁니다.
     *
     * **identity 보존**: 요청한 값이 현재 [zOrder] 와 같으면 **같은 인스턴스**를 반환합니다
     * (이미 정규형인 element 를 다시 만들지 않음 — 되돌림 강조의 identity 대조 보호).
     *
     * **inline 필드 보존**: [id] / [bounds] / 자식 inline 필드 모두 보존. [StrokeElement] 와
     * [ImageElement] 는 원본 키(`body`) · LOD(`lod`) 인스턴스를 **그대로 옮기고** 원본을 읽지 않습니다
     * (획이 많은 문서의 로드 재생성이 점을 복제하거나 원본을 조회하지 않도록).
     *
     * @param zOrder 새로 배정할 겹침 층 값.
     * @return [zOrder] 를 가진 [PageElement] — 값이 같으면 this, 아니면 zOrder 외 필드를
     *         전부 보존한 새 인스턴스.
     */
    fun withZOrder(zOrder: Int): PageElement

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
     * - [StrokeElement] — `transform` 필드가 없으므로(획의 위치는 점 자체가 정하고, 그 범위가 `bounds`
     *   다) `bounds` 를 그대로 반환합니다.
     * - [ShapeElement] / [ImageElement] — `transform.transformedAabb(bounds)`
     *   ([com.starpiece.typen.document.ElementTransform.transformedAabb]) 로,
     *   변환이 반영된 축 정렬 경계 상자를 반환합니다.
     *
     * 꼭짓점 변환 산식 자체는 이 함수가 아니라
     * [com.starpiece.typen.document.ElementTransform.transformedCorners] 가 단일
     * 소유합니다(Layout 모듈) — 이 함수는 element 종류별 dispatch 만 담당합니다.
     *
     * @return 변환이 반영된 표시 rect (Page-local EMU).
     * @see <a href="/Guidelines/element종류추가가이드">element 종류 추가 가이드</a>
     */
    fun displayBoundsEmu(): RectEMU = when (this) {
        is StrokeElement -> bounds
        is ShapeElement -> transform.transformedAabb(bounds)
        is ImageElement -> transform.transformedAabb(bounds)
    }

    /**
     * element 의 **잉크 경계** — 표시 rect([displayBoundsEmu])를 선 잉크가 그 밖으로 나가는 만큼 넓힌 rect.
     * 도형·이미지를 페이지 안에 두는 배치 판정과 올가미 묶음 이동 · 붙여넣기의 배치 판정 입력이다(벽에 닿은 선이 잘리지 않게).
     *
     * 단일 element 의 선택 메뉴 anchor · 되돌림 강조 · 뷰포트 착지 · 탭 hit 는 [displayBoundsEmu] 를 그대로 쓴다. 이 함수의
     * 다른 소비자는 올가미 묶음의 메뉴 anchor · 손가락 재-grab hit · 점선 사각형(묶음 경계 — [unionInkBoundsEmu])과 올가미 판정의
     * 사전 필터(보이는 잉크가 이 사각형 밖에 없으므로 겹치지 않으면 정밀 판정을 건너뛴다)다.
     *
     * sealed `when` 으로 종류를 분기하며 `else` 가 없다 — 새 자식이 추가되면 이 함수가 그 종류의 잉크를
     * 정하지 않는 한 컴파일이 실패한다.
     *
     * - [ShapeElement] — 외곽선 돌출량([ShapeElement.inkOutsetEmu])만큼 넓힌다.
     * - [ImageElement] — 테두리 돌출량([ImageElement.inkOutsetEmu])만큼 넓힌다(테두리가 없으면 표시 rect 그대로).
     * - [StrokeElement] — 렌더 곡선(점 사이 보간 · 끝 캡)과 반폭이 넘지 않는 상한([StrokeElement.strokeInkBoundsEmu] — 점 범위 · LOD · 펜
     *   종류 · 굵기만으로 산출, 점 범위를 반폭 상한만큼 넓힌 사각형을 언제나 포함). 그리기는 페이지 밖으로 이어 그릴 수
     *   있지만(그리기 경로는 이 함수를 쓰지 않는다), 올가미로 고른 묶음을 옮기거나 붙일 때는 획 잉크도 페이지 안에 든다.
     *
     * 돌출량 산식(cap · join · miter 한도 · 레거시 배율)은
     * [com.starpiece.typen.document.LineStyle.outsetEmu] 가 단일 소유한다.
     *
     * @return 잉크 경계 (Page-local EMU).
     * @see <a href="/Guidelines/element종류추가가이드">element 종류 추가 가이드</a>
     */
    fun inkBoundsEmu(): RectEMU = when (this) {
        is StrokeElement -> strokeInkBoundsEmu()
        is ShapeElement -> displayBoundsEmu().expand(inkOutsetEmu().value)
        is ImageElement -> displayBoundsEmu().expand(inkOutsetEmu().value)
    }

    /**
     * element 를 ([deltaX], [deltaY]) 평행 이동한 결과 — 종류별 단일 산출점으로 위임한다(올가미 묶음 이동 · 붙여넣기 위치 맞춤).
     *
     * - [StrokeElement] — [StrokeElement.translated](bounds 만 옮김, 원본 키 · LOD 그대로).
     * - [ShapeElement] / [ImageElement] — `translated`(변형 오프셋 가산 — 표시 rect 가 정확히 그만큼 옮겨진다).
     *
     * sealed `when` 으로 종류를 분기하며 `else` 가 없다 — 새 자식이 추가되면 이 함수가 그 종류의 평행 이동을 정하지 않는 한
     * 컴파일이 실패한다.
     *
     * @param deltaX 가로 이동량 (EMU).
     * @param deltaY 세로 이동량 (EMU).
     * @return 평행 이동한 element.
     * @see <a href="/Guidelines/element종류추가가이드">element 종류 추가 가이드</a>
     */
    fun translatedBy(deltaX: Emu, deltaY: Emu): PageElement = when (this) {
        is StrokeElement -> translated(deltaX, deltaY)
        is ShapeElement -> translated(deltaX, deltaY)
        is ImageElement -> translated(deltaX, deltaY)
    }

    companion object {
        /**
         * domain-model Spec §3.9 / §5.8 — overlay 리스트의 합성 순서(아래 → 위) SSoT.
         *
         * # 책임
         *
         * `PermanentPage.overlays` 처럼 [PageElement] 를 보유하는 리스트가 화면·PDF·hit-test·되돌림
         * 대조에서 그리기/판정되는 순서는 이 함수 하나가 정한다. 순서 = [PageElement.zOrder]
         * (겹침 층 값, [com.starpiece.typen.document.StackingTier]) 오름차순, 같은
         * 값을 가진 원소끼리는 리스트의 배열 순서를 그대로 보존한다(stable sort — "같은 겹침 층
         * 안 순서 = 리스트 순서" 규칙의 코드상 정의).
         *
         * # 소비자
         *
         * - 렌더: 이 순서 그대로 아래에서 위로 그린다.
         * - hit-test: 이 순서의 역순([List.asReversed]) 에서 첫 후보를 고른다.
         * - 로드 정규화: 구 문서의 실효 순서를 이 함수로 구해 새 zOrder 배정에 넘긴다.
         * - 순서 연산(앞으로/뒤로/맨 앞/맨 뒤 — [com.starpiece.typen.document.OverlayReorder], [canReorder] / [reordered]): "같은
         *   겹침 층 부분열" 을 이 함수의 결과에서 같은 [PageElement.zOrder] 원소를 걸러 얻는다 — 동률
         *   규칙이 바뀌면 순서 연산도 함께 따라오도록, 재유도하지 않고 이 함수 하나에 의존한다.
         * - 되돌림 대조: undo/redo 의 노출 대상을 좁힐 때 순서만 바뀐 overlay 를 이 순서로 대조한다.
         *
         * [elements] 를 합성 순서(아래 → 위)로 정렬한 새 리스트 — [PageElement.zOrder] 오름차순, 같은 값은 리스트 순서 보존(stable).
         */
        fun inCompositionOrder(elements: List<PageElement>): List<PageElement> = elements.sortedBy { it.zOrder }

        /**
         * [elements] 안에서 [elementId] 가 [reorder] 연산을 받을 수 있는지 판정한다.
         *
         * # 이웃 부분열
         *
         * "이웃" 은 대상과 **같은 [PageElement.zOrder]** 를 가진 원소들이며, 그 상대 순서는
         * [inCompositionOrder] 의 결과에서 대상과 같은 zOrder 인 원소만 걸러 얻는다(재유도하지
         * 않음 — 같은 겹침 층 안 순서 = 리스트 순서 규칙의 단일 정의처는 [inCompositionOrder]
         * 하나이고, 그 규칙이 바뀌면 이 함수도 함께 따라온다).
         *
         * 이 부분열에서 대상의 위치를 `pos` 라 하면:
         * - [TO_FRONT] / [FORWARD] — `pos` 가 부분열의 마지막이면 더 옮길 곳이 없어 불가.
         * - [BACKWARD] / [TO_BACK] — `pos` 가 0(부분열의 처음)이면 더 옮길 곳이 없어 불가.
         *
         * [elementId] 가 [elements] 안에 없으면 항상 false. 이 함수는 명령의 NoOp 조건과
         * UI 활성 술어를 겸한다 — 두 자리가 서로 다른 판정을 갖지 않도록 [reordered] 가 이 함수를
         * 그대로 재사용한다.
         *
         * @param elementId 판정 대상 element 의 식별자.
         * @param reorder 판정할 순서 연산.
         * @return [elements]에 [reordered] 를 적용했을 때 결과가 나올 수 있으면 true.
         */
        fun canReorder(elements: List<PageElement>, elementId: ElementId, reorder: OverlayReorder): Boolean {
            val target = elements.firstOrNull { it.id == elementId } ?: return false
            val tier = inCompositionOrder(elements).filter { it.zOrder == target.zOrder }
            val pos = tier.indexOfFirst { it.id == elementId }
            return when (reorder) {
                OverlayReorder.TO_FRONT, OverlayReorder.FORWARD -> pos != tier.lastIndex
                OverlayReorder.BACKWARD, OverlayReorder.TO_BACK -> pos != 0
            }
        }

        /**
         * [elements]에서 [elementId] 를 [reorder] 만큼 옮긴 새 리스트를 반환한다.
         *
         * [canReorder] 가 거짓이면 `null` — 명령의 NoOp 조건과 정확히 같다. 대상 원소 하나만
         * 리스트 안에서 자리를 옮기고, **대상 외 원소의 상대 순서는 그대로 유지**된다(다른 겹침
         * 층 원소는 대상이 지나가며 절대 인덱스만 밀릴 수 있다).
         *
         * # 구현
         *
         * 1. 대상과 같은 zOrder 를 가진 "이웃 부분열"([inCompositionOrder] 필터, [canReorder] 문서
         *    참조)에서 기준 이웃을 고른다 — [TO_FRONT] 는 부분열 마지막 원소, [FORWARD] 는 다음
         *    이웃, [BACKWARD] 는 이전 이웃, [TO_BACK] 는 부분열 첫 원소.
         * 2. 대상을 리스트에서 제거한 뒤, 그 리스트에서 기준 이웃의 새 인덱스를 찾는다.
         * 3. [TO_FRONT] / [FORWARD] 는 그 인덱스 바로 뒤에, [BACKWARD] / [TO_BACK] 는 그 인덱스에
         *    대상을 삽입한다.
         *
         * 연산은 element 종류에 중립이다(스트로크 id 에도 정의됨) — 도형·이미지로의 한정은 선택
         * 표면(스트로크는 선택 경로가 없다)이 지고, 이 함수 자체는 타입을 해석하지 않는다.
         *
         * @param elementId 이동 대상 element 의 식별자.
         * @param reorder 적용할 순서 연산.
         * @return 이동을 반영한 새 리스트, 또는 [canReorder] 가 거짓이면 `null`.
         */
        fun reordered(elements: List<PageElement>, elementId: ElementId, reorder: OverlayReorder): List<PageElement>? {
            if (!canReorder(elements, elementId, reorder)) return null
            val target = elements.first { it.id == elementId }
            val tier = inCompositionOrder(elements).filter { it.zOrder == target.zOrder }
            val pos = tier.indexOfFirst { it.id == elementId }
            val neighborId = when (reorder) {
                OverlayReorder.TO_FRONT -> tier.last().id
                OverlayReorder.FORWARD -> tier[pos + 1].id
                OverlayReorder.BACKWARD -> tier[pos - 1].id
                OverlayReorder.TO_BACK -> tier.first().id
            }
            val withoutTarget = elements.filterNot { it.id == elementId }
            val neighborIndex = withoutTarget.indexOfFirst { it.id == neighborId }
            val insertIndex = when (reorder) {
                OverlayReorder.TO_FRONT, OverlayReorder.FORWARD -> neighborIndex + 1
                OverlayReorder.BACKWARD, OverlayReorder.TO_BACK -> neighborIndex
            }
            return withoutTarget.toMutableList().apply { add(insertIndex, target) }
        }

        /**
         * [elements] 의 **잉크 경계 합집합** — 각 [inkBoundsEmu] 를 모두 덮는 최소 사각형. 올가미 묶음의 이동 벽 · 점선 사각형 · 붙여넣기
         * 페이지 안 들이기의 배치 판정 입력이다.
         *
         * @return 합집합 잉크 경계 (Page-local EMU), 묶음이 비었으면 null.
         */
        fun unionInkBoundsEmu(elements: Collection<PageElement>): RectEMU? = elements.map { it.inkBoundsEmu() }.reduceOrNull(RectEMU::union)

        /**
         * [elements] 의 **표시 rect 합집합** — 각 [displayBoundsEmu] 를 모두 덮는 최소 사각형. 붙여넣기가 이 사각형의 중심을 누른 점에
         * 둔다.
         *
         * @return 합집합 표시 rect (Page-local EMU), 묶음이 비었으면 null.
         */
        fun unionDisplayBoundsEmu(elements: Collection<PageElement>): RectEMU? = elements.map { it.displayBoundsEmu() }.reduceOrNull(RectEMU::union)
    }
}
