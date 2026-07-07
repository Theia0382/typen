package com.starpiece.docunote.domain.layout.cache

/**
 * LayoutEngine 현재 3-tier LRU 캐시 entry 한도 설정 — LayoutEngine spec v0.3 §13.2 정합.
 *
 * # 3-tier 캐시 (spec default)
 *
 * | tier | 키 | 값 | 책임 위치 |
 * |---|---|---|---|
 * | Tier 1 (Paragraph lineLayout) | `LineLayoutCacheKey(paragraphId, contentWidthEmu, contentHash)` | `ParagraphLineLayout` | LayoutEngine (Domain Layer) |
 * | Tier 2 (Run baseline) | `(TextFormat hash)` | `FontMetrics` | PaintPool (Presentation Layer 위임) |
 * | Tier 3 (Page boundary metric) | `PageId` | `PageBoundaryMetric` | LayoutEngine (Domain Layer) |
 *
 * # default 값 정책 (spec §13.2 기준)
 *
 * - `maxLineLayoutEntries = 2_000` — 1,000 paragraph 문서 기준 캐시 hit ~100% 보장. 평균 entry
 *   메모리 ~1KB → ~2MB. 캐시 키가 콘텐츠-aware (`contentHash`) 이므로, 명시 무효화를 경유하지
 *   않는 경로 (undo / redo / load) 에서는 동일 paragraphId 아래 여러 content-version entry 가
 *   공존할 수 있다. 이는 leak 이 아니라 LRU cap 으로 유계이며 (초과 시 가장 오래된 entry 자동
 *   evict), 편집 경로의 명시 무효화 `invalidateForParagraphs` 가 옛 version entry 를 eager evict
 *   하여 정상 편집 중 누적을 억제한다.
 * - `maxBaselineEntries = 200` — Tier 2 는 PaintPool 위임 영역 (본 config 는 명목 한도, 실제
 *   eviction 은 PaintPool 자체 정책). PaintPool 의 LRU 20 / 200 등의 자체
 *   설정과 별개로 문서 안 활성 TextFormat 다양성 한도.
 * - `maxBoundaryMetricEntries = 500` — PermanentPage + 자식 EphemeralPage 합 ~500 페이지 문서까지
 *   캐시 hit 100%. 평균 entry 메모리 ~200B → ~100KB.
 *
 * # 무효화 정책 (LayoutEngine spec v0.3 §12.4)
 *
 * - Document.pages 변경 → 변경된 PageId entry 만 evict (Tier 3)
 * - PermanentPage.flow 변경 → 영향 paragraphId entry evict (Tier 1) + PageId entry evict (Tier 3)
 * - 폰트 / TextMeasurement 구현 변경 → `invalidateAllCaches()` 전체 evict
 *
 * @property maxLineLayoutEntries Tier 1 LRU entry 최대 수
 * @property maxBaselineEntries Tier 2 명목 한도 (실제 eviction 은 PaintPool 위임)
 * @property maxBoundaryMetricEntries Tier 3 LRU entry 최대 수
 *
 * @see com.starpiece.docunote.domain.layout.LayoutEngine
 * @see com.starpiece.docunote.domain.layout.model.PageBoundaryMetric
 * @see <a href="/Docs/Specs/layout-engine/docunote-layout-engine-spec-v0.3">LayoutEngine spec v0.3 §12 / §13.2</a>
 */
data class LayoutCacheConfig(
    val maxLineLayoutEntries: Int,
    val maxBaselineEntries: Int,
    val maxBoundaryMetricEntries: Int
) {
    init {
        require(maxLineLayoutEntries > 0) {
            "maxLineLayoutEntries must be positive: $maxLineLayoutEntries"
        }
        require(maxBaselineEntries > 0) {
            "maxBaselineEntries must be positive: $maxBaselineEntries"
        }
        require(maxBoundaryMetricEntries > 0) {
            "maxBoundaryMetricEntries must be positive: $maxBoundaryMetricEntries"
        }
    }

    companion object {
        /**
         * spec v0.3 §13.2 기준의 default 설정.
         *
         * 1,000 paragraph + 500 페이지 문서 기준 캐시 hit ~100% 보장.
         * 메모리 사용량 ~2.1MB (Tier 1 + Tier 3, Tier 2 는 PaintPool 위임).
         */
        fun default(): LayoutCacheConfig = LayoutCacheConfig(
            maxLineLayoutEntries = 2_000,
            maxBaselineEntries = 200,
            maxBoundaryMetricEntries = 500
        )
    }
}
