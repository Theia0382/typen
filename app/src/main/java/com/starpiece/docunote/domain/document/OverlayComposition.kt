package com.starpiece.docunote.domain.document

import com.starpiece.docunote.domain.document.model.PageElement

/**
 * domain-model Spec §3.9 / §5.8 — overlay 리스트의 합성 순서(아래 → 위) SSoT.
 *
 * # 책임
 *
 * `PermanentPage.overlays` 처럼 [PageElement] 를 보유하는 리스트가 화면·PDF·hit-test·되돌림
 * 대조에서 그리기/판정되는 순서는 이 함수 하나가 정한다. 순서 = [PageElement.zOrder]
 * (겹침 층 값, [com.starpiece.docunote.domain.document.model.StackingTier]) 오름차순, 같은
 * 값을 가진 원소끼리는 리스트의 배열 순서를 그대로 보존한다(stable sort — "같은 겹침 층
 * 안 순서 = 리스트 순서" 규칙의 코드상 정의).
 *
 * # 소비자
 *
 * - 렌더: 이 순서 그대로 아래에서 위로 그린다.
 * - hit-test: 이 순서의 역순([List.asReversed]) 에서 첫 후보를 고른다.
 * - 로드 정규화: 구 문서의 실효 순서를 이 함수로 구해 새 zOrder 배정에 넘긴다.
 * - 순서 연산(앞으로/뒤로/맨 앞/맨 뒤 — [OverlayReorder], [canReorder] / [reordered]): "같은
 *   겹침 층 부분열" 을 이 함수의 결과에서 같은 [PageElement.zOrder] 원소를 걸러 얻는다 — 동률
 *   규칙이 바뀌면 순서 연산도 함께 따라오도록, 재유도하지 않고 이 함수 하나에 의존한다.
 * - 되돌림 대조: undo/redo 의 노출 대상을 좁힐 때 순서만 바뀐 overlay 를 이 순서로 대조한다.
 */

/**
 * 이 리스트를 합성 순서(아래 → 위)로 정렬한 새 리스트를 반환한다.
 *
 * [PageElement.zOrder] 오름차순, 같은 값은 리스트 순서 보존(stable).
 */
fun List<PageElement>.inCompositionOrder(): List<PageElement> = sortedBy { it.zOrder }
