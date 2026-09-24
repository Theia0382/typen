package com.starpiece.docunote.domain.document

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.PageElement

/**
 * 겹침 층 안에서 element 하나의 순서를 바꾸는 의미 연산.
 *
 * [TO_FRONT] / [FORWARD] 는 대상보다 위(합성 순서상 뒤)로, [BACKWARD] / [TO_BACK] 는
 * 대상보다 아래(합성 순서상 앞)로 옮긴다. 대상의 겹침 층([com.starpiece.docunote.domain.document.model.StackingTier])
 * 은 바뀌지 않는다 — 이동 범위는 대상과 같은 겹침 층을 공유하는 이웃으로 한정된다([canReorder]
 * / [reordered] 의 "이웃 부분열" 참조).
 */
enum class OverlayReorder {
    /** 대상과 같은 겹침 층 안에서 맨 뒤(합성 순서상 가장 위)로 옮긴다. */
    TO_FRONT,

    /** 대상과 같은 겹침 층 안에서 다음 이웃 바로 뒤로 한 칸 옮긴다. */
    FORWARD,

    /** 대상과 같은 겹침 층 안에서 이전 이웃 바로 앞으로 한 칸 옮긴다. */
    BACKWARD,

    /** 대상과 같은 겹침 층 안에서 맨 앞(합성 순서상 가장 아래)으로 옮긴다. */
    TO_BACK
}

/**
 * 이 리스트 안에서 [elementId] 가 [reorder] 연산을 받을 수 있는지 판정한다.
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
 * [elementId] 가 이 리스트 안에 없으면 항상 false. 이 함수는 명령의 NoOp 조건과
 * UI 활성 술어를 겸한다 — 두 자리가 서로 다른 판정을 갖지 않도록 [reordered] 가 이 함수를
 * 그대로 재사용한다.
 *
 * @param elementId 판정 대상 element 의 식별자.
 * @param reorder 판정할 순서 연산.
 * @return 이 리스트에 [reordered] 를 적용했을 때 결과가 나올 수 있으면 true.
 */
fun List<PageElement>.canReorder(elementId: ElementId, reorder: OverlayReorder): Boolean {
    val target = firstOrNull { it.id == elementId } ?: return false
    val tier = inCompositionOrder().filter { it.zOrder == target.zOrder }
    val pos = tier.indexOfFirst { it.id == elementId }
    return when (reorder) {
        OverlayReorder.TO_FRONT, OverlayReorder.FORWARD -> pos != tier.lastIndex
        OverlayReorder.BACKWARD, OverlayReorder.TO_BACK -> pos != 0
    }
}

/**
 * 이 리스트에서 [elementId] 를 [reorder] 만큼 옮긴 새 리스트를 반환한다.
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
fun List<PageElement>.reordered(elementId: ElementId, reorder: OverlayReorder): List<PageElement>? {
    if (!canReorder(elementId, reorder)) return null
    val target = first { it.id == elementId }
    val tier = inCompositionOrder().filter { it.zOrder == target.zOrder }
    val pos = tier.indexOfFirst { it.id == elementId }
    val neighborId = when (reorder) {
        OverlayReorder.TO_FRONT -> tier.last().id
        OverlayReorder.FORWARD -> tier[pos + 1].id
        OverlayReorder.BACKWARD -> tier[pos - 1].id
        OverlayReorder.TO_BACK -> tier.first().id
    }
    val withoutTarget = filterNot { it.id == elementId }
    val neighborIndex = withoutTarget.indexOfFirst { it.id == neighborId }
    val insertIndex = when (reorder) {
        OverlayReorder.TO_FRONT, OverlayReorder.FORWARD -> neighborIndex + 1
        OverlayReorder.BACKWARD, OverlayReorder.TO_BACK -> neighborIndex
    }
    return withoutTarget.toMutableList().apply { add(insertIndex, target) }
}

/**
 * [elementId] 를 owner page 안에서 옮길 수 있는 [OverlayReorder] 전 종류를 반환한다.
 *
 * owner page 는 [com.starpiece.docunote.domain.findOwnerPageId] 로 해상한다 — [elementId]
 * 가 이 Document 안에 없으면(부재) 빈 집합. UI 의 순서 조정 버튼·메뉴 항목 활성 판정이
 * 이 함수를 직접 소비한다(순수 domain 질의 — `EditorEngine` 인터페이스에 별도 메서드를
 * 두지 않는다, [com.starpiece.docunote.domain.document.canDeletePage] 선례).
 *
 * @param elementId 활성 판정 대상 element 의 식별자.
 * @return 지금 적용 가능한 [OverlayReorder] 의 집합. 대상이 없거나 단독 원소면 빈 집합.
 */
fun Document.enabledReorders(elementId: ElementId): Set<OverlayReorder> {
    val ownerPageId = findOwnerPageId(elementId) ?: return emptySet()
    val overlays = findPage(ownerPageId)?.overlays ?: return emptySet()
    return OverlayReorder.entries.filterTo(mutableSetOf()) { overlays.canReorder(elementId, it) }
}
