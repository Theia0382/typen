package com.starpiece.docunote.presentation.compose.screens

import com.starpiece.docunote.domain.document.pageNumberOf
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId

/**
 * 1-based 평탄 인덱스 ↔ [PageId] 사상의 판정 (renderer Spec §16.5). 부수효과 없음.
 *
 * - `currentPageId == null` (미상향, 최초 진입) → 1 (정당 초기값)
 * - 문서에서 발견 → 평탄 인덱스 + 1
 * - 미발견 (정당 소실 — 삭제·병합) → 직전 유효 인덱스 유지 (1..`pages.size` 로 clamp).
 *   단 보유 값이 없는 상태(문서 전환 직후 / 최초 진입)나 `pages` 가 빈 퇴화 문서에서는 미상향과
 *   같이 1 이다. 보유 값은 표시 캐시일 뿐 채널 권위는 `currentPageId` 단일이다 — 다음 상향 통지가
 *   자연 정정한다.
 *
 * @param lastValidIndex 직전에 이 함수가 반환한 값 (0 = 미보유 — 문서 전환 직후 / 최초 진입).
 */
internal fun computeCurrentPageIndex(
    pages: List<Page>,
    currentPageId: PageId?,
    lastValidIndex: Int
): Int {
    if (currentPageId == null) return 1
    pages.pageNumberOf(currentPageId)?.let { return it }
    if (lastValidIndex < 1 || pages.isEmpty()) return 1
    return lastValidIndex.coerceAtMost(pages.size)
}

/**
 * 사상 지점 전용 표시 캐시 — 판정과 보유 갱신을 **함께** 수행한다. 호출부에 write-back 을
 * 남기지 않으므로 "갱신 누락" 회귀가 호출부가 아니라 이 클래스 안에서 산다.
 *
 * snapshot state 가 아니다 — 다른 컴포지션 지점이 관찰하는 값이 아니고, 컴포지션 중 state
 * write 가 유발하는 불필요 무효화를 피한다. `remember(document.id)` 키로 인스턴스 자체의
 * 수명이 문서 전환과 동기 리셋된다 (호출부 책임).
 */
internal class CurrentPageIndexCache {
    private var lastValidIndex: Int = 0

    /** 같은 인자로 반복 호출해도 같은 값을 준다 (멱등 — 컴포지션 폐기·재시도에서 오염 없음). */
    fun resolve(pages: List<Page>, currentPageId: PageId?): Int =
        computeCurrentPageIndex(pages, currentPageId, lastValidIndex)
            .also { lastValidIndex = it }
}
