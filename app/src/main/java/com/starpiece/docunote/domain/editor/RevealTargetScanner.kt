package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.inCompositionOrder
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage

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
 * 2. **구조 변경이 아니면** — 먼저 [before]·[after] 양쪽에 같은 id 로 있는 [PermanentPage] 중
 *    `pageSettings` 가 값으로 달라진 첫 페이지를 찾아 그 페이지 전체([RevealArea.WholePage])를 낸다
 *    ([pageSettingsTarget]). 사용자가 되돌린 조작은 용지·방향·여백 변경이고, 그 명령이 새 치수 밖으로
 *    나간 도형·이미지를 페이지 안으로 옮긴 것은 부수 결과이므로 요소가 아니라 페이지를 가리킨다.
 *    페이지 설정 변경이 없으면 [after] 의 페이지(Permanent·Ephemeral 전량)를 문서 순서로 훑어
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
 *    3. 인스턴스가 다르면 좁힌다 — **overlays → flow → pageSettings** 순(overlays 는 identity
 *       변경이 없으면 양쪽 공통 요소의 합성 순서 대조로 다시 좁힌다 — [movedByCompositionOrder]).
 *       어느 것도 걸리지 않으면(래퍼 인스턴스만 다른 경우) 건너뛴다.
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
 * # 다중 변경(여러 페이지를 함께 바꾼 entry)
 *
 * 대상은 하나만 낸다 — 화면은 하나뿐이고, 나머지 대상은 버린다. 구조 변경이 아닌 entry 에서는
 * pageSettings 변경 → overlay 변경 → 텍스트 변경 순으로 먼저 대상이 된다(2단계 — pageSettings 가
 * 바뀐 페이지가 있으면 같은 entry 가 옮긴 요소가 있어도 그 페이지 전체이고, 없으면 앞 페이지에
 * 텍스트 변경이 남아 있어도 뒤 페이지의 요소가 대상일 수 있다). 그 밖에는 문서 순서 첫 대상이다.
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
        val pageSettingsTarget = pageSettingsTarget(after = after, before = before)
        if (pageSettingsTarget != null) return pageSettingsTarget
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

        val flowArea = diffFlow(beforePage, afterPage, identityIndex)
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
 * 페이지 설정 변경 우선 단계 — [after] 의 [PermanentPage] 를 문서 순서로 훑어, [before] 에도 같은 id 의
 * [PermanentPage] 가 있고 인스턴스가 다르며 `pageSettings` 가 값으로 다른 첫 페이지의 전체
 * ([RevealArea.WholePage])를 낸다. 없으면 null.
 *
 * 양쪽 모두 [PermanentPage] 인 페이지만 본다 — 격상·강등(같은 id 가 한쪽에서 EphemeralPage)을 동반한
 * 항목은 요소 우선 규칙이 그대로 다룬다. 오버플로 자식 EphemeralPage 가 부모 설정을 복사해 가진 값은
 * 판정에 넣지 않는다.
 */
private fun pageSettingsTarget(after: Document, before: Document): RevealTarget? {
    for (afterPage in after.pages) {
        if (afterPage !is PermanentPage) continue
        val beforePage = before.pages.find { it.id == afterPage.id } as? PermanentPage ?: continue
        if (beforePage === afterPage) continue
        if (beforePage.pageSettings != afterPage.pageSettings) {
            return RevealTarget(afterPage.id, RevealArea.WholePage)
        }
    }
    return null
}

/**
 * [before]/[after] 어느 한쪽에만 있는 [PermanentPage] 가 있는지 — 페이지 신설·삭제(구조
 * 변경) 판정.
 *
 * 판정 기준은 [Page.id] 가 상대 문서의 **[Document.pages] 전량**(Permanent·Ephemeral 구분
 * 없이)에 존재하는지다 — 격상([EphemeralPage] → [PermanentPage])은 같은 id 를 승계하므로
 * (`I-FP3`), 격상·강등만으로는 이 판정이 참이 되지 않는다. 참이면 [computeRevealTarget] 은
 * 페이지 설정 변경 우선 단계([pageSettingsTarget])와 overlay 우선 탐색([findOverlayTarget])을
 * 건너뛰고 현행 페이지 순서 규칙(3단계)으로만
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
 * [before]/[after] 에서 **인스턴스가 다른(또는 한쪽에만 없는) 페이지들**의 overlay element ·
 * [PermanentPage.flow] 문단을 각각 [ElementId] / [ParagraphId] 기준으로 전역 색인한다.
 *
 * 같은 인스턴스인 페이지는 overlay·문단 리스트도 같은 인스턴스이므로 그 안의 요소·문단이 들고
 * 나지 못한다 — 따라서 "다른 페이지로 옮겨 갔다/왔다" 의 상대편은 반드시 인스턴스가 다른
 * 페이지에 있고, 색인을 그 페이지들로 한정해도 판정이 같다. 비용은 변경된 페이지 수에
 * 비례한다(문서당 획 10 만 개 목표에서 매 Undo/Redo 마다 전 문서를 도는 비용을 피한다).
 *
 * [beforeElements]/[afterElements] 는 각각 `ElementId → (element, 소유 [Page.id])` 맵,
 * [beforeParagraphs]/[afterParagraphs] 는 각각 `ParagraphId → (문단, 소유 [Page.id])` 맵이다
 * — [EphemeralPage] 는 자기 [com.starpiece.docunote.domain.document.model.TextFlow] 가 없어
 * 문단 색인에서 제외된다.
 */
private class RevealIdentityIndex(before: Document, after: Document) {
    val beforeElements: Map<ElementId, Pair<PageElement, PageId>>
    val afterElements: Map<ElementId, Pair<PageElement, PageId>>
    val beforeParagraphs: Map<ParagraphId, Pair<Paragraph, PageId>>
    val afterParagraphs: Map<ParagraphId, Pair<Paragraph, PageId>>

    init {
        val beforeElementAcc = HashMap<ElementId, Pair<PageElement, PageId>>()
        val afterElementAcc = HashMap<ElementId, Pair<PageElement, PageId>>()
        val beforeParagraphAcc = HashMap<ParagraphId, Pair<Paragraph, PageId>>()
        val afterParagraphAcc = HashMap<ParagraphId, Pair<Paragraph, PageId>>()
        val beforeById = before.pages.associateBy { it.id }
        val afterById = after.pages.associateBy { it.id }
        for (id in beforeById.keys + afterById.keys) {
            val beforePage = beforeById[id]
            val afterPage = afterById[id]
            if (beforePage === afterPage) continue // 같은 인스턴스 — 무변경 페이지, 색인 제외.
            beforePage?.overlays?.forEach { element -> beforeElementAcc[element.id] = element to id }
            afterPage?.overlays?.forEach { element -> afterElementAcc[element.id] = element to id }
            (beforePage as? PermanentPage)?.flow?.paragraphs?.forEach { p -> beforeParagraphAcc[p.id] = p to id }
            (afterPage as? PermanentPage)?.flow?.paragraphs?.forEach { p -> afterParagraphAcc[p.id] = p to id }
        }
        beforeElements = beforeElementAcc
        afterElements = afterElementAcc
        beforeParagraphs = beforeParagraphAcc
        afterParagraphs = afterParagraphAcc
    }
}

/**
 * [after] 의 페이지(Permanent·Ephemeral 전량)를 문서 순서로 훑어 overlay 변경을 찾는다 —
 * 찾으면 그 자리에서 즉시 반환한다. "무엇이 바뀌었는가" 를 "어느 페이지가 그 변경 순간
 * 소유했는가" 보다 우선해, 페이지 횡단 이동(요소를 앞 페이지에서 뒤 페이지로 되돌려 보내는
 * 경우 포함)·격상/강등(EphemeralPage ↔ PermanentPage) 동반 entry 를 이 함수가 닫는다.
 * [before] 와 같은 인스턴스로 공유된 페이지는 건너뛴다 — 그 overlay 는 들고 나지 못한다.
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
        // 두 문서가 같은 인스턴스로 공유하는 페이지 — 그 overlay 는 들고 나지 못해 변경 후보가
        //   아니다. 전역 색인도 이 페이지를 담지 않으므로, 건너뛰지 않으면 그 overlay 가 전부
        //   "색인에 없음 = 신설" 로 오판되어 되돌림과 무관한 앞 페이지가 대상으로 잡힌다.
        if (beforeById[page.id] === page) continue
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
 * [afterPage]([PermanentPage])의 overlay 변경분을 전역 색인([index])으로 판정한다 — 페이지
 * 안 두 리스트만 대조하면 다른 페이지로 옮겨 간 요소를 "삭제", 옮겨 온 요소를 "추가" 로 오판한다.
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
 * 위 판정이 빈 목록이면(신설·소멸·이동 어느 것도 없음 — id·인스턴스·소유 페이지가 모두 같고
 * 리스트 배열 순서만 달라졌을 수 있는 경우) [movedByCompositionOrder] 로 다시 좁힌다 — 양쪽에
 * 모두 있는 element 의 합성 순서(겹침 층 → 층 안 리스트 순서)가 바뀌었는지를 본다.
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
    if (elements.isNotEmpty()) return elements
    if (beforePermanentSameId == null) return null
    return movedByCompositionOrder(beforePermanentSameId.overlays, afterPage.overlays).ifEmpty { null }
}

/**
 * 합성 순서만 바뀐 overlay 의 이동 집합을 산출한다 — [before]/[after] 양쪽에 모두 있는 id 의
 * 인스턴스는 같은데(호출자가 이미 identity 변경이 없음을 확인했다) 리스트 배열 순서만 달라졌을
 * 때, 그 순서 변화를 설명하는 최소 element 집합을 낸다.
 *
 * [before]/[after] 가 같은 리스트 인스턴스면(`===`) 정렬 비용 없이 즉시 빈 목록을 낸다 — 이
 * 조기 종료가 없으면 overlay 는 그대로인 페이지(텍스트만 바뀐 되돌림)에서도 매번 정렬이 두 번
 * 돈다. 그 밖에는 양쪽에 모두 있는 id 로만 좁혀(한쪽에만 있는 id 는 이 페이지의 변경이 아니다
 * — 다른 페이지로 옮겨 갔거나 온 것은 그 페이지의 몫) [inCompositionOrder] 로 정렬한 뒤
 * ([before] 를 `b`, [after] 를 `a`) 처음·마지막 불일치 인덱스 `i..j` 를 찾는다. 불일치가 없으면
 * 빈 목록이다.
 *
 * 합성 순서는 인덱스가 작을수록 아래(먼저 그려짐 — 화면상 뒤)다. 창 `[i..j]` 가 한 원소의
 * 회전으로 설명되면 그 한 원소만 낸다 — `b[i]` 가 위쪽(`j` 자리, 화면상 앞)으로 올라갔거나
 * `b[j]` 가 아래쪽(`i` 자리, 화면상 뒤)으로 내려갔고, 창 안의 나머지 원소는 그 빈자리를 메우며
 * 한 칸씩 밀렸을 뿐인 경우다. 두 해석이 동시에 성립하면(인접한 두 원소의 맞바꿈 — 문서
 * 대조만으로는 어느 쪽이 옮겨졌는지 가릴 수 없다) 두 원소를 `a[i..j]` 순서로 낸다. 어느
 * 것도 아니면 창 전체를 `a[i..j]` 순서로 낸다. 결과 순서를 복원 후 합성 순서로 고정해 두는
 * 것은 목록을 리터럴로 대조할 수 있게 하기 위해서다 — 강조는 요소마다 같은 규칙으로 그리므로
 * 순서가 시각에 영향을 주지 않는다.
 *
 * raw 리스트 배열 순서가 아니라 합성 순서로 대조하므로, 서로 다른 겹침 층 원소 사이에서
 * 리스트 위치만 바뀐 경우(합성 순서·화면 무변화)는 이동으로 잡히지 않는다.
 *
 * @return 이동한 element 목록(순서는 위 규칙), 순서 변화가 없으면 빈 목록
 */
internal fun movedByCompositionOrder(before: List<PageElement>, after: List<PageElement>): List<PageElement> {
    if (before === after) return emptyList()

    val afterIds = after.mapTo(HashSet()) { it.id }
    val commonIds = before.mapNotNullTo(HashSet()) { element -> element.id.takeIf { it in afterIds } }
    val b = before.filter { it.id in commonIds }.inCompositionOrder()
    val a = after.filter { it.id in commonIds }.inCompositionOrder()
    if (b.isEmpty()) return emptyList()

    var i = 0
    while (i < b.size && b[i] === a[i]) i++
    if (i == b.size) return emptyList()
    var j = b.size - 1
    while (b[j] === a[j]) j--

    val rotatedForward = b[i] === a[j] && (i + 1..j).all { k -> b[k] === a[k - 1] }
    val rotatedBackward = b[j] === a[i] && (i until j).all { k -> b[k] === a[k + 1] }
    return when {
        rotatedForward && rotatedBackward -> listOf(a[i], a[j])
        rotatedForward -> listOf(b[i])
        rotatedBackward -> listOf(b[j])
        else -> a.subList(i, j + 1)
    }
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
 * **실제로 바뀐 문자 범위 하나**([RevealArea.ParagraphSpan])로 좁힌다.
 *
 * `flow` 인스턴스가 같으면(참조 동일) 이 페이지의 텍스트는 무변경이므로 즉시 `null` 이다.
 * 다른 페이지로 옮겨 가거나 옮겨 온 문단은 전역 색인([index])으로 걸러 양쪽 목록에서
 * 뺀다 — 페이지만 바뀐 문단은 텍스트 변경이 아니다. 남은 [afterParagraphs] 가 비어 있으면
 * [RevealArea.WholePage] 로 떨어지고, 그렇지 않으면 [changedTextRange] 가 문단 단위 정렬 +
 * 한 열 비교로 산출한 범위를 그대로 [RevealArea.ParagraphSpan] 에 싣는다.
 */
private fun diffFlow(before: PermanentPage, after: PermanentPage, index: RevealIdentityIndex): RevealArea? {
    if (before.flow === after.flow) return null

    val beforeParagraphs = before.flow.paragraphs.filterNot { paragraph ->
        val movedTo = index.afterParagraphs[paragraph.id]
        movedTo != null && movedTo.first === paragraph && movedTo.second != before.id
    }
    val afterParagraphs = after.flow.paragraphs.filterNot { paragraph ->
        val movedFrom = index.beforeParagraphs[paragraph.id]
        movedFrom != null && movedFrom.first === paragraph && movedFrom.second != after.id
    }

    if (afterParagraphs.isEmpty()) return RevealArea.WholePage

    val range = changedTextRange(beforeParagraphs, afterParagraphs) ?: return null
    return RevealArea.ParagraphSpan(
        startParagraphId = range.startParagraphId,
        startCharOffset = range.startCharOffset,
        endParagraphId = range.endParagraphId,
        endCharOffset = range.endCharOffset,
        removedRuns = range.removedRuns
    )
}
