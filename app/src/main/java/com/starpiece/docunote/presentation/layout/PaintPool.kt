package com.starpiece.docunote.presentation.layout

import android.graphics.Paint
import android.graphics.Typeface
import android.util.Log
import android.util.LruCache
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.PositionCalculatorImpl
import com.starpiece.docunote.domain.layout.CoordinateSystem

/**
 * Paint 객체 풀 관리자
 *
 * 책임:
 * - Paint 객체 풀링 (순환 재사용)
 * - Typeface 캐싱 (LRU)
 * - Paint 설정 관리
 * - 통계 수집
 *
 * Clean Architecture 위치:
 * - Presentation Layer (presentation/layout)
 * - AndroidTextMeasurement, TextRenderer에서 사용
 *
 * 성능 목표:
 * - Paint 생성 비용 100% 제거
 * - Typeface 생성 비용 90% 감소 (캐시 히트)
 * - GC 압박 100% 제거
 *
 * Thread-Safety:
 * - 단일 렌더링 스레드 가정
 * - Thread-safe 아님 (필요 시 synchronized 추가 가능)
 *
 * 사용 예:
 * ```kotlin
 * val paintPool = PaintPool(positionCalculator)
 * val paint = paintPool.acquirePaint(textFormat)
 * canvas.drawText(text, x, y, paint)
 * // release() 불필요 (자동 재사용)
 * ```
 *
 * @property positionCalculator DPI 조회용
 * @property maxPoolSize Paint 풀 크기 (기본 10)
 * @property maxTypefaceCache Typeface 캐시 크기 (기본 20)
 *
 * @see com.starpiece.docunote.presentation.rendering.TextRenderer
 * @see AndroidTextMeasurement
 * @see com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer
 */
class PaintPool(
    private val positionCalculator: PositionCalculator,
    private val maxPoolSize: Int = DEFAULT_POOL_SIZE,
    private val maxTypefaceCache: Int = DEFAULT_TYPEFACE_CACHE_SIZE
) {
    companion object {
        private const val TAG = "PaintPool"

        /**
         * 기본 Paint 풀 크기
         *
         * 순차 렌더링 시 동시 사용 Paint는 1-2개이므로 10개면 충분.
         * 병렬 렌더링 (Phase 3+)을 고려한 여유분 포함.
         */
        private const val DEFAULT_POOL_SIZE = 10

        /**
         * 기본 Typeface 캐시 크기
         *
         * FontFamily(3) × Style(4) = 12가지 조합.
         * 확장 고려하여 20개로 설정.
         */
        private const val DEFAULT_TYPEFACE_CACHE_SIZE = 20
    }

    /**
     * Typeface 캐시 (LRU)
     *
     * Key: TypefaceKey (fontFamily + bold + italic)
     * Value: Typeface 인스턴스
     *
     * LRU 정책:
     * - 최대 20개 유지
     * - 가장 오래 사용되지 않은 항목 자동 제거
     */
    private val typefaceCache = object : LruCache<TypefaceKey, Typeface>(maxTypefaceCache) {
        override fun sizeOf(key: TypefaceKey, value: Typeface): Int {
            return 1  // 각 항목을 1로 계산
        }

        override fun entryRemoved(
            evicted: Boolean,
            key: TypefaceKey,
            oldValue: Typeface,
            newValue: Typeface?
        ) {
            if (evicted) {
                android.util.Log.d(TAG, "Typeface cache: Evicted $key")
            }
        }
    }

    /**
     * Paint 객체 풀
     *
     * 고정 크기 배열로 Paint 객체 관리.
     * 순환 재사용 방식: nextPoolIndex를 증가시키며 사용.
     */
    private val paintPool: Array<Paint> = Array(maxPoolSize) {
        Paint().apply {
            isAntiAlias = true  // 모든 Paint 공통 설정
        }
    }

    /**
     * 다음 사용할 Paint 풀 인덱스
     *
     * 순환 재사용: 0 → 1 → ... → 9 → 0 → ...
     */
    private var nextPoolIndex: Int = 0

    /**
     * 통계: Paint 획득 횟수
     */
    private var acquireCount: Long = 0

    /**
     * 통계: Typeface 캐시 히트 횟수
     */
    private var typefaceCacheHits: Long = 0

    /**
     * 통계: Typeface 캐시 미스 횟수
     */
    private var typefaceCacheMisses: Long = 0

    /**
     * 통계: Typeface 생성 횟수
     */
    private var typefaceCreationCount: Long = 0

    /**
     * Paint 획득
     *
     * TextFormat을 기반으로 설정된 Paint 객체를 반환합니다.
     * Paint는 풀에서 순환 재사용되며, release() 호출 불필요합니다.
     *
     * 플로우:
     * 1. 풀에서 다음 Paint 가져오기
     * 2. Typeface 조회/생성 (캐시 사용)
     * 3. Paint 속성 설정
     * 4. 통계 업데이트
     *
     * @param format 텍스트 서식
     * @return 설정된 Paint 객체
     *
     * Thread-Safety: 단일 스레드 가정, 동시 호출 시 동작 보장 안 됨
     */
    fun acquirePaint(format: TextFormat): Paint {
        // 1. 풀에서 다음 Paint 가져오기
        val paint = paintPool[nextPoolIndex]
        nextPoolIndex = (nextPoolIndex + 1) % paintPool.size

        // 2. Typeface 조회/생성
        val typeface = getOrCreateTypeface(
            fontFamily = format.fontFamily,
            isBold = format.bold,
            isItalic = format.italic
        )

        // 3. Paint 속성 설정
        configurePaint(paint, format, typeface)

        // 4. 통계 업데이트
        acquireCount++

        return paint
    }

    /**
     * Paint 반환 (No-op)
     *
     * 순환 재사용 방식이므로 명시적 반환 불필요.
     * API 일관성을 위해 제공되지만 실제로는 아무 동작도 하지 않음.
     *
     * @param paint 반환할 Paint (무시됨)
     */
    fun releasePaint(paint: Paint) {
        // No-op: 순환 재사용으로 자동 관리
    }

    /**
     * Typeface 조회 또는 생성
     *
     * 캐시에 있으면 반환, 없으면 생성하여 캐싱 후 반환.
     *
     * @param fontFamily 폰트 패밀리
     * @param isBold 굵게 여부
     * @param isItalic 기울임 여부
     * @return Typeface 인스턴스
     */
    private fun getOrCreateTypeface(
        fontFamily: FontFamily,
        isBold: Boolean,
        isItalic: Boolean
    ): Typeface {
        val key = TypefaceKey(fontFamily, isBold, isItalic)

        // 캐시 조회
        val cached = typefaceCache.get(key)
        if (cached != null) {
            typefaceCacheHits++
            return cached
        }

        // 캐시 미스 → 새로 생성
        typefaceCacheMisses++
        typefaceCreationCount++

        val style = when {
            isBold && isItalic -> Typeface.BOLD_ITALIC
            isBold -> Typeface.BOLD
            isItalic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }

        val typeface = Typeface.create(
            fontFamily.toAndroidFontFamily(),
            style
        )

        // 캐시에 저장
        typefaceCache.put(key, typeface)

        android.util.Log.d(TAG, "Typeface created and cached: $key")

        return typeface
    }

    /**
     * Paint 속성 설정
     *
     * Typeface를 제외한 모든 속성을 설정합니다.
     * Paint 재사용 시 이전 상태가 남아있을 수 있으므로 모든 속성을 명시적으로 설정.
     *
     * @param paint 설정할 Paint
     * @param format 텍스트 서식
     * @param typeface 설정할 Typeface
     */
    private fun configurePaint(paint: Paint, format: TextFormat, typeface: Typeface) {
        // Typeface 설정
        paint.typeface = typeface

        // 폰트 크기 설정
        val fontSizeInPoints = format.fontSize / 2.0f
        val dpi = getDPI()
        paint.textSize = fontSizeInPoints * (dpi / CoordinateSystem.POINTS_PER_INCH)

        if (BuildConfig.DEBUG) {
            Log.d("PaintPool", """
                ===== configurePaint 호출 =====
                format.fontSize: ${format.fontSize}
                fontSizeInPoints: $fontSizeInPoints
                dpi: $dpi
                CoordinateSystem.POINTS_PER_INCH: ${CoordinateSystem.POINTS_PER_INCH}
                paint.textSize (설정 후): ${paint.textSize}
                format.color: ${format.color}
                format.bold: ${format.bold}
                format.italic: ${format.italic}
                format.underline: ${format.underline}
                ========================================
            """.trimIndent())
        }

        // 색상 설정
        paint.color = format.color

        // 안티앨리어싱 (이미 풀 생성 시 설정했지만 명시적 유지)
        paint.isAntiAlias = true

        // 밑줄 설정
        paint.isUnderlineText = format.underline

        // 취소선 (Phase 2+)
        // if (format.strikethrough) {
        //     paint.flags = paint.flags or Paint.STRIKE_THRU_TEXT_FLAG
        // } else {
        //     paint.flags = paint.flags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
        // }
    }

    /**
     * 현재 화면 DPI 조회
     *
     * @return 화면 DPI
     */
    private fun getDPI(): Float {
        return (positionCalculator as? PositionCalculatorImpl)?.getDPI()
            ?: CoordinateSystem.DEFAULT_DPI
    }

    /**
     * 통계 조회
     *
     * 디버깅 및 성능 분석용 통계 정보.
     *
     * @return PaintPoolStatistics 객체
     */
    fun getStatistics(): PaintPoolStatistics {
        val cacheHitRate = if (typefaceCacheHits + typefaceCacheMisses > 0) {
            typefaceCacheHits.toFloat() / (typefaceCacheHits + typefaceCacheMisses)
        } else {
            0f
        }

        return PaintPoolStatistics(
            poolSize = maxPoolSize,
            cacheSize = typefaceCache.size(),
            maxCacheSize = maxTypefaceCache,
            acquireCount = acquireCount,
            typefaceCacheHits = typefaceCacheHits,
            typefaceCacheMisses = typefaceCacheMisses,
            typefaceCreationCount = typefaceCreationCount,
            cacheHitRate = cacheHitRate
        )
    }

    /**
     * 통계 로깅
     *
     * 현재 PaintPool 통계를 로그로 출력합니다.
     * 성능 모니터링 및 디버깅용.
     *
     * 출력 내용:
     * - Paint 풀 크기 및 획득 횟수
     * - Typeface 캐시 크기 및 히트율
     * - 캐시 히트/미스 횟수
     */
    fun logStatistics() {
        val stats = getStatistics()
        android.util.Log.d(TAG, """
            === PaintPool Statistics ===
            Paint Pool: ${stats.poolSize} objects, ${stats.acquireCount} acquisitions
            Typeface Cache: ${stats.cacheSize}/${stats.maxCacheSize} entries
            Cache Hit Rate: ${(stats.cacheHitRate * 100).toInt()}%
            Cache Hits: ${stats.typefaceCacheHits}
            Cache Misses: ${stats.typefaceCacheMisses}
            Typeface Created: ${stats.typefaceCreationCount}
            ===========================
        """.trimIndent())
    }

    /**
     * 캐시 초기화
     *
     * Typeface 캐시를 모두 제거합니다.
     * 메모리 압박 시 또는 Document 변경 시 호출.
     */
    fun clearCache() {
        typefaceCache.evictAll()
        android.util.Log.d(TAG, "Typeface cache cleared")
    }

    /**
     * 리소스 정리
     *
     * PaintPool 사용 종료 시 호출.
     * 통계 초기화 및 캐시 제거.
     */
    fun cleanup() {
        clearCache()
        acquireCount = 0
        typefaceCacheHits = 0
        typefaceCacheMisses = 0
        typefaceCreationCount = 0
        android.util.Log.d(TAG, "PaintPool cleaned up")
    }
}

/**
 * Typeface 캐시 키
 *
 * Typeface는 fontFamily + style 조합으로 고유하게 식별됩니다.
 *
 * @property fontFamily 폰트 패밀리
 * @property isBold 굵게 여부
 * @property isItalic 기울임 여부
 */
data class TypefaceKey(
    val fontFamily: FontFamily,
    val isBold: Boolean,
    val isItalic: Boolean
)

/**
 * PaintPool 통계
 *
 * 성능 분석 및 디버깅용 통계 정보.
 *
 * @property poolSize Paint 풀 크기
 * @property cacheSize 현재 Typeface 캐시 크기
 * @property maxCacheSize 최대 Typeface 캐시 크기
 * @property acquireCount Paint 획득 총 횟수
 * @property typefaceCacheHits Typeface 캐시 히트 횟수
 * @property typefaceCacheMisses Typeface 캐시 미스 횟수
 * @property typefaceCreationCount Typeface 생성 총 횟수
 * @property cacheHitRate 캐시 히트율 (0.0 ~ 1.0)
 */
data class PaintPoolStatistics(
    val poolSize: Int,
    val cacheSize: Int,
    val maxCacheSize: Int,
    val acquireCount: Long,
    val typefaceCacheHits: Long,
    val typefaceCacheMisses: Long,
    val typefaceCreationCount: Long,
    val cacheHitRate: Float
) {
    override fun toString(): String {
        return """
            PaintPoolStatistics(
                poolSize=$poolSize,
                cacheSize=$cacheSize/$maxCacheSize,
                acquireCount=$acquireCount,
                typefaceCacheHits=$typefaceCacheHits,
                typefaceCacheMisses=$typefaceCacheMisses,
                typefaceCreationCount=$typefaceCreationCount,
                cacheHitRate=${(cacheHitRate * 100).toInt()}%
            )
        """.trimIndent()
    }
}
