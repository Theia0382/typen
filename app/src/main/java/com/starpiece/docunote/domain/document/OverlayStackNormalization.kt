package com.starpiece.docunote.domain.document

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.StackingTier

/**
 * `.dnote` reader 의 겹침 층 로드 정규화 — writer 가 [StackingTier] 값을 지키지 않은
 * 구·외래 문서를 읽어도, 그 문서의 **구 실효 순서**(옛 `zOrder` 오름차순, 동률은 리스트
 * 순서 — `inCompositionOrder`)를 그대로 보존한 채 각 element 의 `zOrder` 를 자기 겹침 층
 * 값으로 다시 맞춘다.
 *
 * # 관용 정책 — reader 만 정규화, 모델은 강제하지 않는다
 *
 * [com.starpiece.docunote.domain.document.model.PageElement.zOrder] 는 모델 차원에서
 * [StackingTier] 값과의 일치를 강제하지 않는다(writer 정책일 뿐). 본 정규화는 단 하나의
 * 지점 — `.dnote` reader(2.x `DnoteV2Reader.read` · 3.x 판 `DnoteV3Reader.read`) — 에만 적용되고,
 * reader 는 정규화 결과를 파일에 다시 쓰지 않는다. 편집 없이 문서를 열기만 하면 디스크는
 * 그대로이고, 정규형은 그 문서를 다시 저장하는 쓰기(편집 뒤 자동 저장, 이름 변경의
 * 로드 → 저장, 복구본 저장)에 실려서만 파일에 남는다.
 *
 * # 재정렬이 아니라 재배정이다
 *
 * 리스트를 [StackingTier] 로 다시 정렬하지 않는다 — 구 실효 순서로 **한 번** 정렬한 뒤
 * 그 순서를 그대로 둔 채 값만 바꾼다. 그 결과 원시 리스트 순서 자체는 겹침 층을 어긴
 * 것처럼 보일 수 있으나(예: 손글씨가 도형보다 앞), 이후 [inCompositionOrder] 가 다시
 * `zOrder` 로 정렬할 때는 같은 겹침 층 원소끼리의 상대 순서(구 실효 순서에서 이미 옳게
 * 정렬돼 있음)가 보존되므로 렌더·hit·되돌림 대조가 보는 합성 순서는 항상 옳다.
 *
 * # identity 보존
 *
 * 이미 정규형인 [Document] / [PermanentPage] / 각 element 는 **같은 인스턴스**를
 * 그대로 반환한다 — 되돌림(undo/redo) 강조가 인스턴스 동일성으로 변경 요소를 좁히므로,
 * 정규화가 불필요한 재생성을 하면 그 좁히기가 거짓 변경을 만든다.
 */

/**
 * 이 [Document] 의 모든 [PermanentPage] 를 정규화한 새 [Document] 를 반환한다.
 *
 * 바뀐 [PermanentPage] 가 하나도 없으면 [this] 를 그대로 반환한다.
 * [com.starpiece.docunote.domain.document.model.EphemeralPage] 는 건드리지 않는다 —
 * `overlays` 가 항상 빈 리스트(I-EP1)라 정규화 대상이 없다.
 */
fun Document.normalizedStacking(): Document {
    var changed = false
    val normalizedPages = pages.map { page ->
        if (page is PermanentPage) {
            val normalizedPage = page.normalizedStacking()
            if (normalizedPage !== page) changed = true
            normalizedPage
        } else {
            page
        }
    }
    return if (changed) Document(id = id, pages = normalizedPages, metadata = metadata) else this
}

/**
 * 이 [PermanentPage] 의 `overlays` 를 정규화한 새 [PermanentPage] 를 반환한다.
 *
 * 모든 원소의 `zOrder` 가 이미 [StackingTier.of] 값과 같으면 [this] 를 그대로 반환한다.
 * 아니면 `overlays` 를 [inCompositionOrder] (구 실효 순서, 옛 `zOrder` 오름차순 stable)로
 * 정렬한 뒤, 각 원소를 [com.starpiece.docunote.domain.document.model.PageElement.withZOrder]
 * 로 자기 겹침 층 값으로 재배정한다 — `zOrder` 가 이미 목표 값인 원소는 `withZOrder` 가
 * 그 인스턴스를 그대로 돌려준다.
 */
fun PermanentPage.normalizedStacking(): PermanentPage {
    val alreadyNormalized = overlays.all { it.zOrder == StackingTier.of(it).zOrder }
    if (alreadyNormalized) return this

    val normalizedOverlays = overlays.inCompositionOrder()
        .map { it.withZOrder(StackingTier.of(it).zOrder) }

    return PermanentPage(
        id = id,
        pageSettings = pageSettings,
        overlays = normalizedOverlays,
        flow = flow,
        ephemeralPageIds = ephemeralPageIds
    )
}
