package com.starpiece.docunote.domain.layout.model

import com.starpiece.docunote.domain.document.model.PageId

/**
 * Page boundary metric — LayoutEngine spec §12.3 의 Tier 3 캐시 값.
 *
 * Page-First Domain Model 의 Auto-Creation / Reflow 알고리즘이 PermanentPage 별 fit
 * 영역의 마지막 단락 / 마지막 char 위치를 캐싱하여 Reflow / Hit Test / cursor query 시
 * 재계산 비용을 제거하는 데 사용된다.
 *
 * # char-level 보강
 *
 * 단일 인덱스 `lastFitParaIndex` 만으로는 paragraph 한 페이지를 초과하는 경우 (1
 * paragraph 가 N line 을 차지하여 page boundary 에서 char-level 분할이 필요한 경우) 분할 위치를 표현할 수 없다.
 * 이를 `(lastFitParaIndex, lastFitCharInPara)` tuple 로 확장하여 char-level boundary
 * 위치를 정확히 표현한다.
 *
 * # 산출 정책 (LayoutEngine spec §3.4 — `computeFitRange(P)`)
 *
 * - paragraph 단위 분배 (paragraph 가 fit 영역 안에 완전히 들어감) → `lastFitCharInPara = 0`
 * - char-level 분할 (paragraph 가 fit 영역 boundary 에 걸침) → `lastFitCharInPara` =
 *   해당 paragraph 안 line break boundary 의 paragraph-안 char offset (exclusive,
 *   `LineInfo.endCharOffset` 직접 사용)
 *
 * # 무효화 정책 (spec §3.4.2 규칙 3 / §12.4)
 *
 * 캐시 정합은 조회 시 산출 원본 자기 검증(`PageBoundaryCache.getFresh` — 산출 원본 `TextFlow`
 * identity + `contentArea` 동등 대조)이 보장한다. PermanentPage 의 `flow` 변경(Paragraph
 * 추가/삭제/수정)이나 `pageSettings` 변경은 그 자체로 자기 검증을 stale 로 만들어 다음 조회에서
 * 동기 재산출을 유발하므로 명시 무효화가 정합의 필요조건이 아니다. `invalidateAllCaches()` /
 * PageId 단위 `invalidateForPages` 는 그 재산출 시점을 앞당기는 **선택적 조기 evict** 다.
 *
 * @property contentArea Page 의 텍스트 영역 (Page-local EMU, margins 적용 후) — spec §3.1
 * @property lastFitParaIndex spec §3.4 의 `computeFitRange(P)` 결과 — fit 영역의 마지막 paragraph index
 *                            (PermanentPage.flow.paragraphs 안 0-based index, paragraph 단위 분배 시 첫
 *                             over-fit paragraph 의 직전 index)
 * @property lastFitCharInPara spec §3.4 의 `computeFitRange(P)` 결과 — fit 영역 마지막 paragraph 안
 *                            char offset (exclusive). paragraph 단위 분배 시 0, char-level 분할 시
 *                            line break boundary char offset.
 * @property paragraphTopOffsets PermanentPage.flow.paragraphs 의 누적 Y 오프셋 list (Page-local EMU,
 *                              `contentArea.top` 기준 paragraph 시작 Y 좌표 — 자기 paragraph 의
 *                              `spaceBefore` 는 **제외**한 값으로,
 *                              [com.starpiece.docunote.domain.layout.model.ParagraphSliceEntry.topYInContent]
 *                              (spaceBefore 포함)와 반대 의미). list size = `flow.paragraphs.size`.
 *                              유일한 소비자는 PermanentPage split(ADR-0033 산식) — cursor / Hit
 *                              Test 는 [com.starpiece.docunote.domain.layout.LayoutEngine.computePageTextSlice]
 *                              를 통해 이 필드를 거치지 않는다.
 *
 * @see com.starpiece.docunote.domain.layout.LayoutEngine
 * @see com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
 * @see <a href="/Docs/Specs/layout-engine/docunote-layout-engine-spec">LayoutEngine spec §3.4 / §12.3</a>
 */
data class PageBoundaryMetric(
    val pageId: PageId,
    val contentArea: RectEMU,
    val lastFitParaIndex: Int,
    val lastFitCharInPara: Int,
    val paragraphTopOffsets: List<Long>
) {
    init {
        require(lastFitParaIndex >= 0) {
            "lastFitParaIndex must be non-negative: $lastFitParaIndex"
        }
        require(lastFitCharInPara >= 0) {
            "lastFitCharInPara must be non-negative: $lastFitCharInPara"
        }
        require(paragraphTopOffsets.all { it >= 0L }) {
            "paragraphTopOffsets must all be non-negative: $paragraphTopOffsets"
        }
    }
}
