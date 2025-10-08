package com.starpiece.docunote.presentation.rendering.cache

import com.starpiece.docunote.domain.document.model.Paragraph

/**
 * 렌더링 캐시
 *
 * 책임:
 * - Paragraph 단위 무효화 추적
 * - 변경된 Paragraph ID 관리
 *
 * MVP Phase 1 간소화:
 * - Paragraph ID Set으로 무효화 추적만 수행
 * - 실제 Bitmap 캐싱 없음 (Phase 2)
 * - 단순 메모리 기반 관리
 *
 * Phase 2 추가:
 * - Paragraph별 Bitmap 캐싱
 * - LRU 캐시 정책
 * - 더티 렉트(Dirty Rect) 관리
 *
 * Phase 3 최적화:
 * - 레이어별 캐싱
 * - GPU 텍스처 캐싱
 * - 디스크 캐싱 (대용량 문서)
 *
 * 사용 예:
 * ```kotlin
 * val cache = RenderCache()
 * cache.invalidate(paragraph)  // Paragraph 변경 시
 * if (cache.isInvalidated(paragraph)) {
 *     // 재렌더링 필요
 * }
 * cache.clear()  // 렌더링 완료 후
 * ```
 *
 * @see RenderingPipeline
 */
class RenderCache {

    // 무효화된 Paragraph ID 집합
    // MVP: Paragraph ID만 추적 (Bitmap 캐싱 없음)
    private val invalidatedParagraphs: MutableSet<String> = mutableSetOf()

    /**
     * 특정 Paragraph 무효화
     *
     * Paragraph가 변경되었음을 표시합니다.
     * 다음 렌더링 시 해당 Paragraph를 재렌더링해야 합니다.
     *
     * @param paragraph 변경된 Paragraph
     *
     * MVP 간소화:
     * - ID만 Set에 추가
     * - 캐시된 Bitmap 삭제 없음 (캐싱 자체가 없음)
     *
     * Phase 2:
     * - 캐시된 Bitmap 삭제
     * - 더티 렉트 업데이트
     *
     * 용도:
     * - 텍스트 입력 시
     * - 서식 변경 시
     * - Paragraph 구조 변경 시
     */
    fun invalidate(paragraph: Paragraph) {
        invalidatedParagraphs.add(paragraph.id)
    }

    /**
     * 특정 Paragraph가 무효화되었는지 확인
     *
     * @param paragraph 확인할 Paragraph
     * @return true if invalidated, false otherwise
     *
     * MVP 간소화:
     * - ID가 Set에 있는지 확인만
     *
     * Phase 2:
     * - 캐시 히트/미스 통계 수집
     */
    fun isInvalidated(paragraph: Paragraph): Boolean {
        return invalidatedParagraphs.contains(paragraph.id)
    }

    /**
     * 전체 무효화
     *
     * 모든 Paragraph를 무효화합니다.
     * 전체 문서 재렌더링이 필요할 때 호출됩니다.
     *
     * 용도:
     * - 스크롤 시
     * - 줌 레벨 변경 시
     * - 화면 회전 시 (태블릿에서는 드물지만)
     * - 테마 변경 시
     *
     * MVP: Set을 비우기만
     * Phase 2: 모든 캐시 삭제
     */
    fun invalidateAll() {
        invalidatedParagraphs.clear()
        // Phase 2: bitmapCache.evictAll()
    }

    /**
     * 무효화 목록 초기화
     *
     * 렌더링 완료 후 호출하여 무효화 목록을 비웁니다.
     * 다음 프레임을 위한 준비입니다.
     *
     * MVP 간소화:
     * - invalidatedParagraphs Set 비우기
     *
     * Phase 2:
     * - 무효화 목록만 초기화 (캐시는 유지)
     */
    fun clear() {
        invalidatedParagraphs.clear()
    }

    /**
     * 무효화된 Paragraph 개수 반환
     *
     * 디버깅 및 통계 목적으로 사용됩니다.
     *
     * @return 무효화된 Paragraph 개수
     */
    fun getInvalidatedCount(): Int {
        return invalidatedParagraphs.size
    }

    /**
     * 전체 초기화
     *
     * 모든 상태를 초기화합니다.
     *
     * 용도:
     * - 문서 닫기 시
     * - 새 문서 열기 시
     * - 메모리 정리 시
     */
    fun reset() {
        invalidatedParagraphs.clear()
        // Phase 2: bitmapCache.evictAll()
    }

    /**
     * 캐시 통계 반환 (Phase 2+)
     *
     * 캐시 효율성을 측정하기 위한 통계 정보입니다.
     *
     * @return 캐시 통계 (히트율, 미스율, 메모리 사용량 등)
     */
    fun getStatistics(): CacheStatistics {
        // MVP: 기본 통계만
        return CacheStatistics(
            invalidatedCount = invalidatedParagraphs.size,
            cacheHitRate = 0.0f,  // Phase 2에서 구현
            cacheMissRate = 0.0f,  // Phase 2에서 구현
            memoryUsageBytes = 0L  // Phase 2에서 구현
        )
    }
}

/**
 * 캐시 통계 (Phase 2+)
 *
 * 캐시 성능 측정을 위한 통계 정보입니다.
 *
 * @property invalidatedCount 현재 무효화된 Paragraph 개수
 * @property cacheHitRate 캐시 히트율 (0.0 ~ 1.0)
 * @property cacheMissRate 캐시 미스율 (0.0 ~ 1.0)
 * @property memoryUsageBytes 캐시 메모리 사용량 (바이트)
 */
data class CacheStatistics(
    val invalidatedCount: Int,
    val cacheHitRate: Float,
    val cacheMissRate: Float,
    val memoryUsageBytes: Long
) {
    /**
     * 통계 문자열 표현
     */
    override fun toString(): String {
        return "CacheStatistics(invalidated=$invalidatedCount, " +
                "hitRate=${String.format("%.2f%%", cacheHitRate * 100)}, " +
                "missRate=${String.format("%.2f%%", cacheMissRate * 100)}, " +
                "memory=${memoryUsageBytes / 1024}KB)"
    }
}
