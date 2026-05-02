package com.starpiece.docunote.presentation.layout

import android.graphics.Paint
import android.graphics.Typeface
import android.util.Log
import android.util.LruCache
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.TextFormat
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
 * val fontResolver = FontResolver(context.assets)
 * val paintPool = PaintPool(dpi, fontResolver)
 * val paint = paintPool.acquirePaint(textFormat)
 * canvas.drawText(text, x, y, paint)
 * // release() 불필요 (자동 재사용)
 * ```
 *
 * DOCUNOTE-142 Stage 3:
 * - `Typeface.create("sans-serif"/"serif"/"monospace", style)` 시스템 호출 제거
 * - 모든 Typeface 로딩을 [FontResolver] 통해 일원화 (앱 내장 폰트 + fallback chain)
 * - Italic 은 Typeface 자체에 미반영 — Paint.textSkewX 로 처리 (D5 fake italic)
 *
 * @property dpi 화면 DPI 값
 * @property fontResolver 폰트 해석기 (DOCUNOTE-142 Stage 3, 앱 내장 폰트 + fallback chain)
 * @property maxPoolSize Paint 풀 크기 (기본 10)
 * @property maxTypefaceCache Typeface 캐시 크기 (기본 20)
 *
 * @see FontResolver
 * @see com.starpiece.docunote.presentation.rendering.TextRenderer
 * @see AndroidTextMeasurement
 * @see com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer
 */
class PaintPool(
    private val dpi: Float,
    private val fontResolver: FontResolver,
    private val maxPoolSize: Int = DEFAULT_POOL_SIZE,
    private val maxTypefaceCache: Int = DEFAULT_TYPEFACE_CACHE_SIZE,
    private val maxFontMetricCache: Int = DEFAULT_FONTMETRIC_CACHE_SIZE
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

        /**
         * 기본 FontMetric 캐시 크기
         *
         * FontFamily(3) × Style(4) × FontSize(~10) = 이론적 120가지.
         * 실제 사용: 30-45개 (일반 문서).
         * 여유분 포함하여 50개로 설정.
         */
        private const val DEFAULT_FONTMETRIC_CACHE_SIZE = 50

        /**
         * Fake italic skew 계수 (DOCUNOTE-142 Stage 3, D5)
         *
         * Paint.textSkewX 에 적용하여 가상의 italic 효과를 생성합니다.
         * `-0.25f` 는 Android 시스템 폰트 italic 변형의 기본 기울기와 동일 — 약 14° 기울임.
         *
         * 본 앱의 내장 폰트 (NotoSansKR / NotoSerifKR / NotoSansMono) 는 italic 폰트를
         * 동봉하지 않으므로 모든 italic 표현은 Paint 레벨 fake italic 으로 처리됩니다.
         */
        const val ITALIC_SKEW_X = -0.25f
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
     * FontMetric 캐시 (LRU)
     *
     * Key: FontMetricKey (fontFamily + bold + italic + fontSize)
     * Value: CachedFontMetrics (불변 복사본)
     *
     * LRU 정책:
     * - 최대 50개 유지
     * - 가장 오래 사용되지 않은 항목 자동 제거
     *
     * 성능:
     * - 캐시 히트 시: ~100-150ns (네이티브 호출 대비 100x+ 빠름)
     * - 캐시 히트율: 95%+ 예상
     */
    private val fontMetricCache = object : LruCache<FontMetricKey, CachedFontMetrics>(maxFontMetricCache) {
        override fun sizeOf(key: FontMetricKey, value: CachedFontMetrics): Int {
            return 1  // 각 항목을 1로 계산
        }

        override fun entryRemoved(
            evicted: Boolean,
            key: FontMetricKey,
            oldValue: CachedFontMetrics,
            newValue: CachedFontMetrics?
        ) {
            if (evicted) {
                android.util.Log.d(TAG, "FontMetric cache: Evicted $key")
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
     * 통계: FontMetric 캐시 히트 횟수
     */
    private var fontMetricCacheHits: Long = 0

    /**
     * 통계: FontMetric 캐시 미스 횟수
     */
    private var fontMetricCacheMisses: Long = 0

    /**
     * 통계: FontMetric 생성 횟수
     */
    private var fontMetricCacheCreations: Long = 0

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
     * 캐시에 있으면 반환, 없으면 [FontResolver] 를 통해 생성하여 캐싱 후 반환.
     *
     * DOCUNOTE-142 Stage 3:
     * - 기존 `Typeface.create("sans-serif"/"serif"/"monospace", style)` 시스템 호출 제거
     * - [FontResolver.resolve] 를 통해 앱 내장 폰트 + fallback chain 적용된 Typeface 획득
     * - Italic 은 Typeface 자체에 미반영 — Paint.textSkewX 로 처리 (D5 fake italic, [configurePaint])
     * - 캐시 키 (TypefaceKey) 는 (fontFamily, bold, italic) 3-tuple 유지 — italic 별 Paint 분기 가능성 대비
     *
     * @param fontFamily 폰트 패밀리
     * @param isBold 굵게 여부
     * @param isItalic 기울임 여부 (Typeface 빌드 시 무시, Paint.textSkewX 로 처리)
     * @return Typeface 인스턴스 (fallback chain 적용됨)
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

        // 캐시 미스 → FontResolver 위임 (DOCUNOTE-142 Stage 3)
        typefaceCacheMisses++
        typefaceCreationCount++

        // italic 은 Typeface 에 미반영 — Paint.textSkewX 로 처리 (D5)
        val typeface = fontResolver.resolve(fontFamily, isBold)

        // 캐시에 저장
        typefaceCache.put(key, typeface)

        android.util.Log.d(TAG, "Typeface created via FontResolver and cached: $key")

        return typeface
    }

    /**
     * Paint 속성 설정
     *
     * Typeface를 제외한 모든 속성을 설정합니다.
     * Paint 재사용 시 이전 상태가 남아있을 수 있으므로 모든 속성을 명시적으로 설정.
     *
     * # half-point 단위 정책 (DOCUNOTE-146 Stage 10, D11)
     *
     * `fontSize` 의 half-point → point 변환은 [TextFormat.getFontSizeInPoints] 에서
     * 단일 진실 공급원으로 응집. PaintPool 은 본 SSoT 를 직접 호출하여 DRY 충족.
     * 직접 산술 (`format.fontSize / 2.0f`) 사용 금지 — Code Review 차단.
     *
     * @param paint 설정할 Paint
     * @param format 텍스트 서식
     * @param typeface 설정할 Typeface
     */
    private fun configurePaint(paint: Paint, format: TextFormat, typeface: Typeface) {
        // Typeface 설정
        paint.typeface = typeface

        // 폰트 크기 설정
        // DOCUNOTE-146 Stage 10 (D11): TextFormat 도메인 SSoT 직접 활용 — DRY 위반 제거.
        // half-point 단위 정책 (`fontSize / 2.0f`) 은 TextFormat.getFontSizeInPoints() 에서
        // 단일 진실 공급원으로 응집. 변경 시 TextFormat 1 곳만 수정.
        val fontSizeInPoints = format.getFontSizeInPoints()
        // dpi 필드 직접 사용 (getDPI() 호출 불필요)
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

        // 취소선 설정
        paint.isStrikeThruText = format.strikethrough

        // DOCUNOTE-142 Stage 3 (D5): Fake italic — Paint.textSkewX 로 처리
        //
        // 배경:
        // - FontResolver.resolve() 는 항상 FONT_SLANT_UPRIGHT 로 Typeface 를 빌드
        //   (NotoSansKR / NotoSerifKR / NotoSansMono 모두 italic 폰트 미동봉)
        // - italic 효과는 Paint.textSkewX 로 fake italic 적용 (-0.25f 는 Android 표준 기울기)
        //
        // 풀 재사용 안전성:
        // - Paint 는 풀에서 순환 재사용되므로 italic=false 인 경우에도 명시적으로 0f 설정 필요
        // - 명시 미보장 시 직전 사용의 -0.25f 잔여값이 italic=false 호출에 누수
        paint.textSkewX = if (format.italic) ITALIC_SKEW_X else 0f
    }

    /**
     * FontMetrics 조회 (캐싱)
     *
     * TextFormat에 대한 FontMetrics를 반환합니다.
     * 캐시에 있으면 재사용, 없으면 Paint에서 측정하여 캐싱합니다.
     *
     * 플로우:
     * 1. FontMetricKey 생성 (fontFamily + style + fontSize)
     * 2. fontMetricCache 조회
     * 3. 캐시 히트: CachedFontMetrics → Paint.FontMetrics 변환 후 반환
     * 4. 캐시 미스: acquirePaint() → paint.fontMetrics 측정 → 캐싱 → 반환
     *
     * 성능:
     * - 캐시 히트: ~100-150ns (Paint.fontMetrics 네이티브 호출 대비 100x+ 빠름)
     * - 캐시 히트율: 95%+ 예상 (일반 문서는 3-5개 서식 조합 사용)
     *
     * @param format 텍스트 서식
     * @return Paint.FontMetrics 인스턴스
     *
     * Thread-Safety: 단일 스레드 가정, 동시 호출 시 동작 보장 안 됨
     */
    fun getFontMetrics(format: TextFormat): Paint.FontMetrics {
        val key = FontMetricKey(
            fontFamily = format.fontFamily,
            isBold = format.bold,
            isItalic = format.italic,
            fontSize = format.fontSize
        )

        // 캐시 조회
        val cached = fontMetricCache.get(key)
        if (cached != null) {
            fontMetricCacheHits++
            return cached.toPaintFontMetrics()
        }

        // 캐시 미스 → Paint에서 계산
        fontMetricCacheMisses++
        fontMetricCacheCreations++

        val paint = acquirePaint(format)
        val metrics = paint.fontMetrics

        // 캐시에 저장
        val cachedMetrics = CachedFontMetrics.from(metrics)
        fontMetricCache.put(key, cachedMetrics)

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "FontMetric created and cached: $key")
        }

        return metrics
    }

    /**
     * 통계 조회
     *
     * 디버깅 및 성능 분석용 통계 정보.
     *
     * @return PaintPoolStatistics 객체
     */
    fun getStatistics(): PaintPoolStatistics {
        val typefaceCacheHitRate = if (typefaceCacheHits + typefaceCacheMisses > 0) {
            typefaceCacheHits.toFloat() / (typefaceCacheHits + typefaceCacheMisses)
        } else {
            0f
        }

        val fontMetricCacheHitRate = if (fontMetricCacheHits + fontMetricCacheMisses > 0) {
            fontMetricCacheHits.toFloat() / (fontMetricCacheHits + fontMetricCacheMisses)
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
            cacheHitRate = typefaceCacheHitRate,
            fontMetricCacheSize = fontMetricCache.size(),
            maxFontMetricCacheSize = maxFontMetricCache,
            fontMetricCacheHits = fontMetricCacheHits,
            fontMetricCacheMisses = fontMetricCacheMisses,
            fontMetricCacheCreations = fontMetricCacheCreations,
            fontMetricCacheHitRate = fontMetricCacheHitRate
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
     * - FontMetric 캐시 크기 및 히트율
     * - 캐시 히트/미스 횟수
     */
    fun logStatistics() {
        val stats = getStatistics()
        android.util.Log.d(TAG, """
            === PaintPool Statistics ===
            Paint Pool: ${stats.poolSize} objects, ${stats.acquireCount} acquisitions
            Typeface Cache: ${stats.cacheSize}/${stats.maxCacheSize} entries
            Typeface Cache Hit Rate: ${(stats.cacheHitRate * 100).toInt()}%
            Typeface Cache Hits: ${stats.typefaceCacheHits}
            Typeface Cache Misses: ${stats.typefaceCacheMisses}
            Typeface Created: ${stats.typefaceCreationCount}
            FontMetric Cache: ${stats.fontMetricCacheSize}/${stats.maxFontMetricCacheSize} entries
            FontMetric Cache Hit Rate: ${(stats.fontMetricCacheHitRate * 100).toInt()}%
            FontMetric Cache Hits: ${stats.fontMetricCacheHits}
            FontMetric Cache Misses: ${stats.fontMetricCacheMisses}
            FontMetric Created: ${stats.fontMetricCacheCreations}
            ===========================
        """.trimIndent())
    }

    /**
     * 캐시 초기화
     *
     * Typeface 캐시와 FontMetric 캐시를 모두 제거합니다.
     * 메모리 압박 시 또는 Document 변경 시 호출.
     */
    fun clearCache() {
        typefaceCache.evictAll()
        fontMetricCache.evictAll()
        android.util.Log.d(TAG, "Typeface and FontMetric cache cleared")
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
        fontMetricCacheHits = 0
        fontMetricCacheMisses = 0
        fontMetricCacheCreations = 0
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
 * FontMetric 캐시 키
 *
 * FontMetrics는 fontFamily + style + fontSize 조합으로 고유하게 식별됩니다.
 * underline, strikethrough, color는 FontMetrics에 영향을 주지 않으므로 제외.
 *
 * @property fontFamily 폰트 패밀리
 * @property isBold 굵게 여부
 * @property isItalic 기울임 여부
 * @property fontSize 폰트 크기 (half-points 단위)
 */
data class FontMetricKey(
    val fontFamily: FontFamily,
    val isBold: Boolean,
    val isItalic: Boolean,
    val fontSize: Int
)

/**
 * FontMetrics 캐시 데이터 (불변)
 *
 * Paint.FontMetrics의 불변 복사본입니다.
 * LRU 캐시에 안전하게 저장할 수 있습니다.
 *
 * Paint.FontMetrics는 mutable 객체이므로 캐시에 직접 저장하면 부작용 위험.
 * 이 클래스는 불변 data class로 안전한 캐싱을 제공합니다.
 *
 * @property top FontMetrics.top (상단 여백)
 * @property ascent FontMetrics.ascent (기준선 위 높이)
 * @property descent FontMetrics.descent (기준선 아래 높이)
 * @property bottom FontMetrics.bottom (하단 여백)
 * @property leading FontMetrics.leading (줄 간격)
 */
data class CachedFontMetrics(
    val top: Float,
    val ascent: Float,
    val descent: Float,
    val bottom: Float,
    val leading: Float
) {
    companion object {
        /**
         * Paint.FontMetrics로부터 생성
         *
         * @param metrics Paint.FontMetrics 인스턴스
         * @return CachedFontMetrics 불변 복사본
         */
        fun from(metrics: Paint.FontMetrics): CachedFontMetrics {
            return CachedFontMetrics(
                top = metrics.top,
                ascent = metrics.ascent,
                descent = metrics.descent,
                bottom = metrics.bottom,
                leading = metrics.leading
            )
        }
    }

    /**
     * Paint.FontMetrics로 변환
     *
     * 새 Paint.FontMetrics 인스턴스를 생성하여 반환합니다.
     *
     * @return Paint.FontMetrics 인스턴스
     */
    fun toPaintFontMetrics(): Paint.FontMetrics {
        return Paint.FontMetrics().apply {
            top = this@CachedFontMetrics.top
            ascent = this@CachedFontMetrics.ascent
            descent = this@CachedFontMetrics.descent
            bottom = this@CachedFontMetrics.bottom
            leading = this@CachedFontMetrics.leading
        }
    }
}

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
 * @property cacheHitRate Typeface 캐시 히트율 (0.0 ~ 1.0)
 * @property fontMetricCacheSize 현재 FontMetric 캐시 크기
 * @property maxFontMetricCacheSize 최대 FontMetric 캐시 크기
 * @property fontMetricCacheHits FontMetric 캐시 히트 횟수
 * @property fontMetricCacheMisses FontMetric 캐시 미스 횟수
 * @property fontMetricCacheCreations FontMetric 생성 총 횟수
 * @property fontMetricCacheHitRate FontMetric 캐시 히트율 (0.0 ~ 1.0)
 */
data class PaintPoolStatistics(
    val poolSize: Int,
    val cacheSize: Int,
    val maxCacheSize: Int,
    val acquireCount: Long,
    val typefaceCacheHits: Long,
    val typefaceCacheMisses: Long,
    val typefaceCreationCount: Long,
    val cacheHitRate: Float,
    val fontMetricCacheSize: Int,
    val maxFontMetricCacheSize: Int,
    val fontMetricCacheHits: Long,
    val fontMetricCacheMisses: Long,
    val fontMetricCacheCreations: Long,
    val fontMetricCacheHitRate: Float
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
                cacheHitRate=${(cacheHitRate * 100).toInt()}%,
                fontMetricCacheSize=$fontMetricCacheSize/$maxFontMetricCacheSize,
                fontMetricCacheHits=$fontMetricCacheHits,
                fontMetricCacheMisses=$fontMetricCacheMisses,
                fontMetricCacheCreations=$fontMetricCacheCreations,
                fontMetricCacheHitRate=${(fontMetricCacheHitRate * 100).toInt()}%
            )
        """.trimIndent()
    }
}
