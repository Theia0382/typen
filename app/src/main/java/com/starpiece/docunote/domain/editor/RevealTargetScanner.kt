package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageElement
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
 * [after] 의 [PermanentPage] 들을 문서 순서대로 훑으며, 각 페이지에서 다음 우선순위로
 * "진짜 변경"을 찾는다 — 찾으면 **그 자리에서 즉시 반환**한다(문서 순서 첫 대상 하나만
 * 낸다. 한 entry 가 여러 페이지를 바꿔도 화면은 하나뿐이다):
 *
 * 1. [before] 에 같은 id 의 [PermanentPage] 가 없으면 → 이 되돌림이 페이지를 만들었다
 *    ([RevealArea.WholePage]).
 * 2. 같은 id 의 페이지가 있고 두 인스턴스가 참조 동일([Any.equals] 아닌 `===`)하면 →
 *    건너뛴다(무변동).
 * 3. 인스턴스가 다르면 좁힌다 — **overlays → flow → pageSettings** 순. 어느 것도 걸리지
 *    않으면(래퍼 인스턴스만 다른 경우) 건너뛴다.
 *
 * 끝까지 대상을 못 찾았으면, [before] 에만 있던 [PermanentPage](이 되돌림이 지운 페이지)의
 * 자리를 [after] 의 같은 슬롯(넘치면 마지막)으로 매핑해 [RevealArea.WholePage] 를 낸다.
 * 그마저 없으면(공집합 변경 — `PromotionFailed` 처럼 Document 무변동인데 push 된 entry)
 * `null` 이다.
 *
 * # 거짓 양성 차단 (위 우선순위 3)
 *
 * [Document]·[PermanentPage]·[PageElement]·[com.starpiece.docunote.domain.document.model.TextFlow]·
 * [Paragraph] 는 전부 평범한 `class` 로 `equals` override 가 없다 — `==` 는 이미 참조
 * 동일성이다. `undo`/`redo` 는 [before] 를 재계산 전 문서, [after] 를 재계산 전 snapshot
 * 문서로 넘기지만, 두 인자 중 하나가 [com.starpiece.docunote.domain.layout.LayoutEngine.layoutDocument]
 * 를 지난 재계산 세대일 수 있다 — 그 재계산은 자식 chain 을 보유한 [PermanentPage] 를 전량
 * 새 인스턴스로 만들되 `pageSettings`/`overlays`/`flow` 는 **인스턴스까지 보존**한다. 우선순위
 * 3 이 이 사실에 의존해 "래퍼만 다른" 페이지를 실 변경과 구별한다.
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

        val overlayArea = diffOverlays(beforePage.overlays, afterPage.overlays)
        if (overlayArea != null) {
            return RevealTarget(afterPage.id, overlayArea)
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
 * 한 페이지의 overlays 변경분을 [RevealArea.Overlays] 로 좁힌다.
 *
 * `ElementId` 기준으로 두 리스트를 대조해, 어느 한쪽에만 있거나(추가/삭제) 양쪽에 있지만
 * 인스턴스가 다른(이동/스타일 변경) element 를 "변경됨"으로 표시한다. `before[id] !== after[id]`
 * 한 조건으로 두 경우(한쪽 부재 · 인스턴스 상이)를 함께 잡는다(부재 쪽은 맵 조회가 `null`
 * 이라 자연히 `!==` 가 참이다). 변경된 각 id 에 대해 살아있으면 after 쪽 인스턴스를, 삭제됐으면
 * before 쪽 인스턴스를 그대로 싣는다 — bounds 를 읽지도 합치지도 않는다(표시 rect 산출은
 * presentation 이 [com.starpiece.docunote.domain.document.model.displayBoundsEmu] 로 읽는다, P19).
 *
 * @return 변경된 element 가 있으면 그 목록(`(beforeMap.keys + afterMap.keys)` 순서 — 결정론적),
 *   없으면 `null`
 */
private fun diffOverlays(before: List<PageElement>, after: List<PageElement>): RevealArea.Overlays? {
    val beforeMap = before.associateBy { it.id }
    val afterMap = after.associateBy { it.id }
    val changedIds = (beforeMap.keys + afterMap.keys).filter { id -> beforeMap[id] !== afterMap[id] }
    if (changedIds.isEmpty()) return null

    val elements = changedIds.map { id -> afterMap[id] ?: beforeMap.getValue(id) }
    return RevealArea.Overlays(elements)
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
