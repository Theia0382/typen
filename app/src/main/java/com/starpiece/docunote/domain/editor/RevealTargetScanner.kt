package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.textLength

/**
 * 복원 전후 두 문서의 **instance identity diff** 로 [RevealTarget] 을 산출한다.
 *
 * `android.*` / `androidx.*` 의존 0 — [before] / [after] 두 인자만으로 결정되는 순수 함수다.
 *
 * # 알고리즘
 *
 * 1. **구조 판정** — [before]/[after] 어느 한쪽에만 있는 [PermanentPage] 가 있으면(페이지
 *    신설·삭제) "구조 변경" 이다. 격상([EphemeralPage] → [PermanentPage], 같은 id 승계)·강등은
 *    id 가 양쪽에 남아 있으므로 구조 변경이 아니다.
 * 2. **구조 변경이 아니면** — [after] 의 페이지(Permanent·Ephemeral 전량)를 문서 순서로 훑어
 *    overlay 변경을 먼저 찾는다([findOverlayTarget]). 찾으면 그 자리에서 즉시 반환한다("무엇이
 *    바뀌었는가" 가 "어느 페이지가 그 변경 순간 소유했는가" 보다 우선한다 — 페이지 횡단 이동·
 *    격상/강등 동반 entry 를 이 단계가 닫는다).
 * 3. 위에서 못 찾았으면(또는 구조 변경이면) [after] 의 [PermanentPage] 들을 문서 순서대로
 *    훑으며 다음 우선순위로 좁힌다 — 찾으면 그 자리에서 즉시 반환한다(문서 순서 첫 대상 하나만
 *    낸다. 한 entry 가 여러 페이지를 바꿔도 화면은 하나뿐이다):
 *    1. [before] 에 같은 id 의 [PermanentPage] 가 없으면 → 이 되돌림이 페이지를 만들었다
 *       ([RevealArea.WholePage]).
 *    2. 같은 id 의 페이지가 있고 두 인스턴스가 참조 동일([Any.equals] 아닌 `===`)하면 →
 *       건너뛴다(무변동).
 *    3. 인스턴스가 다르면 좁힌다 — **overlays → flow → pageSettings** 순. 어느 것도 걸리지
 *       않으면(래퍼 인스턴스만 다른 경우) 건너뛴다.
 *
 * 끝까지 대상을 못 찾았으면, [before] 에만 있던 [PermanentPage](이 되돌림이 지운 페이지)의
 * 자리를 [after] 의 같은 슬롯(넘치면 마지막)으로 매핑해 [RevealArea.WholePage] 를 낸다.
 * 그마저 없으면(공집합 변경 — `PromotionFailed` 처럼 Document 무변동인데 push 된 entry)
 * `null` 이다.
 *
 * # 거짓 양성 차단 (3단계 우선순위 3)
 *
 * [Document]·[PermanentPage]·[PageElement]·[com.starpiece.docunote.domain.document.model.TextFlow]·
 * [Paragraph] 는 전부 평범한 `class` 로 `equals` override 가 없다 — `==` 는 이미 참조
 * 동일성이다. `undo`/`redo` 는 [before] 를 재계산 전 문서, [after] 를 재계산 전 snapshot
 * 문서로 넘기지만, 두 인자 중 하나가 [com.starpiece.docunote.domain.layout.LayoutEngine.layoutDocument]
 * 를 지난 재계산 세대일 수 있다 — 그 재계산은 자식 chain 을 보유한 [PermanentPage] 를 전량
 * 새 인스턴스로 만들되 `pageSettings`/`overlays`/`flow` 는 **인스턴스까지 보존**한다. 3단계
 * 우선순위 3 이 이 사실에 의존해 "래퍼만 다른" 페이지를 실 변경과 구별한다.
 *
 * # 다중 변경(여러 [PermanentPage] 를 함께 바꾼 entry)
 *
 * 문서 순서 첫 대상 하나만 낸다 — 화면은 하나뿐이고, 나머지 대상은 버린다.
 *
 * @param before 복원 직전 문서(재계산 전)
 * @param after 복원 직후 문서 — 호출자는 **재계산 전** 문서를 넘긴다. 재계산 후 문서를 넘겨도
 *              결과 자체는 같지만, 자식 chain 보유 페이지가 전량 새 인스턴스가 되어 무변동
 *              페이지까지 우선순위 3 의 래퍼 흡수에만 의존하게 된다
 * @return 산출된 [RevealTarget], 변경이 없으면 `null`
 */
internal fun computeRevealTarget(before: Document, after: Document): RevealTarget? {
    val identityIndex = RevealIdentityIndex(before, after)
    val structural = isStructuralChange(before, after)

    if (!structural) {
        val overlayTarget = findOverlayTarget(after = after, before = before, index = identityIndex)
        if (overlayTarget != null) return overlayTarget
    }

    val afterPermanentPages = after.pages.filterIsInstance<PermanentPage>()

    for (afterPage in afterPermanentPages) {
        val beforePage = before.pages.find { it.id == afterPage.id } as? PermanentPage
        if (beforePage == null) {
            // before 에 같은 id 의 PermanentPage 가 없다 — 이 되돌림이 페이지를 만들었다.
            return RevealTarget(afterPage.id, RevealArea.WholePage)
        }
        if (beforePage === afterPage) {
            // 참조 동일 — 이 페이지는 이 되돌림으로 건드려지지 않았다.
            continue
        }

        val overlayElements = overlayChangesForPermanentPage(afterPage, beforePage, identityIndex)
        if (overlayElements != null) {
            return RevealTarget(afterPage.id, RevealArea.Overlays(overlayElements))
        }

        val flowArea = diffFlow(beforePage, afterPage)
        if (flowArea != null) {
            return RevealTarget(afterPage.id, flowArea)
        }

        if (beforePage.pageSettings != afterPage.pageSettings) {
            return RevealTarget(afterPage.id, RevealArea.WholePage)
        }

        // 우선순위 1~3 모두 무변경 — pageSettings/overlays/flow 인스턴스만 다른 래퍼
        // 재생성이다(거짓 양성). 이 페이지는 건너뛰고 다음 페이지로 진행한다.
    }

    // after 안에서 실 변경을 못 찾았다 — before 에만 있던 PermanentPage(삭제된 페이지)가
    // 있는지 확인한다.
    val beforePermanentPages = before.pages.filterIsInstance<PermanentPage>()
    val afterPermanentIds = afterPermanentPages.mapTo(HashSet()) { it.id }
    val deletedSlotIndex = beforePermanentPages.indexOfFirst { it.id !in afterPermanentIds }
    if (deletedSlotIndex >= 0) {
        if (afterPermanentPages.isEmpty()) {
            return null
        }
        val slotPage = afterPermanentPages[deletedSlotIndex.coerceAtMost(afterPermanentPages.lastIndex)]
        return RevealTarget(slotPage.id, RevealArea.WholePage)
    }

    return null
}

/**
 * [before]/[after] 어느 한쪽에만 있는 [PermanentPage] 가 있는지 — 페이지 신설·삭제(구조
 * 변경) 판정.
 *
 * 판정 기준은 [Page.id] 가 상대 문서의 **[Document.pages] 전량**(Permanent·Ephemeral 구분
 * 없이)에 존재하는지다 — 격상([EphemeralPage] → [PermanentPage])은 같은 id 를 승계하므로
 * (`I-FP3`), 격상·강등만으로는 이 판정이 참이 되지 않는다. 참이면 [RevealTargetScanner] 는
 * overlay 우선 탐색([findOverlayTarget])을 건너뛰고 현행 페이지 순서 규칙(3단계)으로만
 * 대상을 낸다 — 그렇지 않으면 신설·삭제된 페이지의 overlay 내용이 "새로 나타난 element" 로
 * 오판되어 페이지 전체 강조가 element 강조로 잘못 좁혀진다.
 */
private fun isStructuralChange(before: Document, after: Document): Boolean {
    val beforeIds = before.pages.mapTo(HashSet()) { it.id }
    val afterIds = after.pages.mapTo(HashSet()) { it.id }
    val afterHasNewPermanent = after.pages.any { it is PermanentPage && it.id !in beforeIds }
    val beforeHasRemovedPermanent = before.pages.any { it is PermanentPage && it.id !in afterIds }
    return afterHasNewPermanent || beforeHasRemovedPermanent
}

/**
 * [before]/[after] 에서 **인스턴스가 다른(또는 한쪽에만 없는) 페이지들**의 overlay element 를
 * [ElementId] 기준으로 전역 색인한다.
 *
 * 같은 인스턴스인 페이지는 overlay 리스트도 같은 인스턴스이므로 element 가 들고 나지 못한다 —
 * 따라서 "다른 페이지로 옮겨 갔다/왔다" 의 상대편은 반드시 인스턴스가 다른 페이지에 있고, 색인을
 * 그 페이지들로 한정해도 판정이 같다. 비용은 변경된 페이지 수에 비례한다(문서당 획 10 만 개
 * 목표에서 매 Undo/Redo 마다 전 문서를 도는 비용을 피한다).
 *
 * [beforeElements]/[afterElements] 는 각각 `ElementId → (element, 소유 [Page.id])` 맵이다.
 */
private class RevealIdentityIndex(before: Document, after: Document) {
    val beforeElements: Map<ElementId, Pair<PageElement, PageId>>
    val afterElements: Map<ElementId, Pair<PageElement, PageId>>

    init {
        val beforeAcc = HashMap<ElementId, Pair<PageElement, PageId>>()
        val afterAcc = HashMap<ElementId, Pair<PageElement, PageId>>()
        val beforeById = before.pages.associateBy { it.id }
        val afterById = after.pages.associateBy { it.id }
        for (id in beforeById.keys + afterById.keys) {
            val beforePage = beforeById[id]
            val afterPage = afterById[id]
            if (beforePage === afterPage) continue // 같은 인스턴스 — 무변경 페이지, 색인 제외.
            beforePage?.overlays?.forEach { element -> beforeAcc[element.id] = element to id }
            afterPage?.overlays?.forEach { element -> afterAcc[element.id] = element to id }
        }
        beforeElements = beforeAcc
        afterElements = afterAcc
    }
}

/**
 * [after] 의 페이지(Permanent·Ephemeral 전량)를 문서 순서로 훑어 overlay 변경을 찾는다 —
 * 찾으면 그 자리에서 즉시 반환한다. "무엇이 바뀌었는가" 를 "어느 페이지가 그 변경 순간
 * 소유했는가" 보다 우선해, 페이지 횡단 이동(R-C4)·격상/강등(EphemeralPage ↔ PermanentPage)
 * 동반 entry 를 이 함수가 닫는다.
 *
 * - [PermanentPage] `p` — [overlayChangesForPermanentPage] 로 `p` 자신의 overlay 변경을 찾는다.
 * - [EphemeralPage] `e` — `e` 는 [com.starpiece.docunote.domain.document.model.Page.overlays]
 *   가 항상 빈 리스트다(`I-EP1`) — 직접 변경을 실을 수 없다. 대신 [before] 의 같은 id 페이지가
 *   [PermanentPage] 였다면(**강등** — 격상의 역방향) 그 페이지가 갖고 있던 overlay 가 `e` 로는
 *   옮겨질 수 없으므로(빈 리스트 invariant), 그 overlay 가 전역적으로 사라졌는지([RevealIdentityIndex
 *   .afterElements] 에 없는지)를 확인해 **`e` 의 부모 [PermanentPage]** 를 대상으로 삼는다
 *   ([RevealArea.Overlays.overflowChildIndex] 로 `e` 의 표시 자리를 함께 싣는다).
 *
 * @return 찾은 [RevealTarget], 없으면 `null`
 */
private fun findOverlayTarget(after: Document, before: Document, index: RevealIdentityIndex): RevealTarget? {
    val beforeById = before.pages.associateBy { it.id }
    val afterPermanentPages = after.pages.filterIsInstance<PermanentPage>()

    for (page in after.pages) {
        when (page) {
            is PermanentPage -> {
                val beforeSameId = beforeById[page.id] as? PermanentPage
                val changed = overlayChangesForPermanentPage(page, beforeSameId, index)
                if (changed != null) {
                    return RevealTarget(page.id, RevealArea.Overlays(changed))
                }
            }
            is EphemeralPage -> {
                val beforeSameId = beforeById[page.id] as? PermanentPage ?: continue // 격상 이력 없음 — 평범한 오버플로 자식.
                val changed = overlayChangesForDemotedPage(beforeSameId, index)
                if (changed != null) {
                    val parent = afterPermanentPages.find { it.ephemeralPageIds.contains(page.id) } ?: continue
                    val childIndex = parent.ephemeralPageIds.indexOf(page.id)
                    return RevealTarget(parent.id, RevealArea.Overlays(changed, overflowChildIndex = childIndex))
                }
            }
        }
    }
    return null
}

/**
 * [afterPage]([PermanentPage])의 overlay 변경분을 전역 색인([index])으로 판정한다(P32).
 *
 * 후보 id = (`beforePermanentSameId` 자신의 overlay id) + (`afterPage` 자신의 overlay id),
 * 등장 순서로 중복 제거. 각 후보에 대해:
 * - `afterPage` 에 있음 — 전역 [RevealIdentityIndex.beforeElements] 에 없거나(신설) 인스턴스가
 *   다르거나(변경) 소유 페이지가 다르면(이동해 옴) **after 인스턴스**를 싣는다.
 * - `afterPage` 에 없음(`beforePermanentSameId` 에만 있음) — 전역 [RevealIdentityIndex
 *   .afterElements] 에 없으면(소멸) **before 인스턴스**를 싣는다. 전역 어딘가에 있으면(다른
 *   페이지로 옮겨 감) 싣지 않는다 — 그 도착 페이지가 스캔 순서상 자기 차례에 "신설"로 잡는다.
 *
 * `beforePermanentSameId` 가 `null` 이면(before 쪽 같은 id 페이지가 없거나 그때는 [PermanentPage]
 * 가 아니었음 — 신설 또는 격상) 후보는 `afterPage` 자신의 overlay id 뿐이다.
 *
 * @return 변경된 element 목록(비어 있지 않음), 변경이 없으면 `null`
 */
private fun overlayChangesForPermanentPage(
    afterPage: PermanentPage,
    beforePermanentSameId: PermanentPage?,
    index: RevealIdentityIndex
): List<PageElement>? {
    val ownById = afterPage.overlays.associateBy { it.id }
    val beforeSameById = beforePermanentSameId?.overlays?.associateBy { it.id } ?: emptyMap()
    val candidateIds = LinkedHashSet<ElementId>().apply {
        addAll(beforeSameById.keys)
        addAll(ownById.keys)
    }

    val elements = mutableListOf<PageElement>()
    for (id in candidateIds) {
        val ownInstance = ownById[id]
        if (ownInstance != null) {
            val beforeEntry = index.beforeElements[id]
            val isNew = beforeEntry == null
            val instanceDiffers = beforeEntry != null && beforeEntry.first !== ownInstance
            val ownerDiffers = beforeEntry != null && beforeEntry.second != afterPage.id
            if (isNew || instanceDiffers || ownerDiffers) {
                elements += ownInstance
            }
        } else {
            val beforeInstance = beforeSameById.getValue(id)
            val vanished = index.afterElements[id] == null
            if (vanished) {
                elements += beforeInstance
            }
        }
    }
    return elements.ifEmpty { null }
}

/**
 * 강등된 페이지(격상의 역방향 — [before] 에서는 [PermanentPage] 였다가 [after] 에서 그 같은
 * id 가 [EphemeralPage] 로 되돌아간 경우)의 overlay 중, [after] 어디에도 없어(전역 소멸)
 * before 인스턴스로 실어야 할 것들을 찾는다.
 *
 * [EphemeralPage.overlays] 는 항상 빈 리스트다(`I-EP1`) — 강등된 페이지가 갖고 있던 overlay는
 * 다른 페이지가 흡수하지 않는 한 문서에서 완전히 사라진다. 다른 페이지로 이미 옮겨진(전역에
 * 남아 있는) element 는 그 도착 페이지의 몫이므로 여기서는 싣지 않는다.
 *
 * @return 사라진 element 목록(비어 있지 않음), 없으면 `null`
 */
private fun overlayChangesForDemotedPage(
    beforePermanentSameId: PermanentPage,
    index: RevealIdentityIndex
): List<PageElement>? {
    val vanished = beforePermanentSameId.overlays.filter { element -> index.afterElements[element.id] == null }
    return vanished.ifEmpty { null }
}

/**
 * 한 페이지의 [com.starpiece.docunote.domain.document.model.TextFlow] 변경분을
 * [RevealArea.ParagraphSpan] 으로 좁힌다.
 *
 * `flow` 인스턴스가 같으면(참조 동일) 이 페이지의 텍스트는 무변경이므로 즉시 `null` 이다.
 * 인스턴스가 다르면 `ParagraphId` 기준으로 paragraph 를 대조해 변경분(추가/삭제/인스턴스
 * 상이)을 모으고, [after] 에 남아있는 변경 문단이 있으면 그 중 문서 순서 첫·마지막으로
 * [RevealArea.ParagraphSpan] 을 만든다. 변경분이 [after] 에 전혀 없으면(순수 삭제) [before]
 * 안 삭제 지점의 인덱스를 [after] 의 같은 슬롯(넘치면 마지막)에 매핑해 그 한 문단을 시작·끝
 * 양쪽으로 삼는다(합류 지점이 곧 사용자가 볼 자리). [after] 의 `paragraphs` 가 비어 있으면
 * [RevealArea.WholePage] 로 떨어진다.
 *
 * 두 반환 지점 모두 [RevealArea.ParagraphSpan.removedRuns] 에 변경된 문단들의 **before 측**
 * run 전체(문서 순서)를 싣는다 — 표시 rect 해상이 fragment 를 못 만드는 붕괴 갈래에서 밴드
 * 폭 측정의 입력이 된다(presentation 은 이 값을 재해석하지 않고 그대로 측정에 넘긴다).
 */
private fun diffFlow(before: PermanentPage, after: PermanentPage): RevealArea? {
    if (before.flow === after.flow) return null

    val beforeParagraphs = before.flow.paragraphs
    val afterParagraphs = after.flow.paragraphs
    val beforeMap = beforeParagraphs.associateBy { it.id }
    val afterMap = afterParagraphs.associateBy { it.id }
    val changedIds = (beforeMap.keys + afterMap.keys).filter { id -> beforeMap[id] !== afterMap[id] }
    if (changedIds.isEmpty()) return null

    val changedIdSet = changedIds.toHashSet()
    val removedRuns = beforeParagraphs.filter { it.id in changedIdSet }.flatMap { it.runs }

    val afterOrder = afterParagraphs.map { it.id }
    val survivingIndices = changedIds.mapNotNull { id -> afterOrder.indexOf(id).takeIf { it >= 0 } }
    if (survivingIndices.isNotEmpty()) {
        val first = afterParagraphs[survivingIndices.min()]
        val last = afterParagraphs[survivingIndices.max()]
        return RevealArea.ParagraphSpan(
            startParagraphId = first.id,
            startCharOffset = 0,
            endParagraphId = last.id,
            endCharOffset = last.textLength(),
            removedRuns = removedRuns
        )
    }

    // 순수 삭제 — 변경된 문단이 after 에 하나도 남아있지 않다.
    if (afterParagraphs.isEmpty()) return RevealArea.WholePage
    val beforeOrder = beforeParagraphs.map { it.id }
    val deletionIndex = changedIds.minOf { id -> beforeOrder.indexOf(id) }
    val slotParagraph = afterParagraphs[deletionIndex.coerceAtMost(afterParagraphs.lastIndex)]
    return RevealArea.ParagraphSpan(
        startParagraphId = slotParagraph.id,
        startCharOffset = 0,
        endParagraphId = slotParagraph.id,
        endCharOffset = slotParagraph.textLength(),
        removedRuns = removedRuns
    )
}
