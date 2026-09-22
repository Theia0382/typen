package com.starpiece.docunote.domain.layout

import android.graphics.Paint
import android.graphics.Typeface
import androidx.test.core.app.ApplicationProvider
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.presentation.layout.CanonicalLayoutDpi
import com.starpiece.docunote.presentation.layout.FontResolver
import com.starpiece.docunote.presentation.layout.PaintPool
import com.starpiece.docunote.presentation.layout.PaintPoolRole
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [PaintPool] 단위 테스트 (  갱신).
 *
 * #  변경 사항
 *
 * - **생성자 변경 반영**: `PaintPool(role, dpi, fontResolver, ...)` —  [FontResolver] 의존성 추가,
 *   [PaintPoolRole] 역할 인자 추가(측정/래스터 풀 분리).
 * - **mockk FontResolver 사용**: 단위 테스트는 실제 폰트 로드 비용 회피 — `Typeface.DEFAULT`/Bold 반환.
 * - **PP-NEW-1 ~ 5 추가**:  변경 동작 (FontResolver 위임 + Italic textSkewX) 회귀 검증.
 *
 * # 회귀 보장
 *
 * 기존 7 시나리오는 시그니처 갱신만 수행 — 동작 검증 의도 무변경 (LRU 캐시 / 풀 순환 / 통계).
 *
 * @see FontResolver  신규 의존성
 * @see PaintPool.ITALIC_SKEW_X  신규 상수
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PaintPoolTest : BaseTest() {

    private lateinit var paintPool: PaintPool
    private lateinit var fontResolver: FontResolver

    @Before
    fun setup() {
        // FontResolver mockk — 실제 폰트 로드 회피, Typeface.DEFAULT 반환.
        // 다양한 (fontFamily, bold) 조합 모두 매칭되도록 relaxed 답.
        fontResolver = mockk(relaxed = true)
        every { fontResolver.resolve(any(), bold = false) } returns Typeface.DEFAULT
        every { fontResolver.resolve(any(), bold = true) } returns Typeface.DEFAULT_BOLD

        val screenDensity = 1.0f
        val dpi = CoordinateSystem.DEFAULT_DPI * screenDensity
        paintPool = PaintPool(PaintPoolRole.RASTER, dpi, fontResolver, maxPoolSize = 5, maxTypefaceCache = 10)
    }

    // ========== 기존 시나리오 (회귀 보장) ==========

    @Test
    fun `acquirePaint returns configured Paint`() {
        val format = TextFormat(
            fontFamily = FontFamily.SANS_SERIF,
            fontSize = 28,
            bold = true,
            italic = false,
            underline = false,
            color = android.graphics.Color.BLACK
        )

        val paint = paintPool.acquirePaint(format)

        assertNotNull(paint.typeface)
        // : FontResolver 위임 — Typeface.DEFAULT_BOLD 반환되므로 Bold flag 검증
        assertNotEquals(0, paint.typeface.style and android.graphics.Typeface.BOLD)
        assertEquals(android.graphics.Color.BLACK, paint.color)
        assertTrue(paint.isAntiAlias)
        assertFalse(paint.isUnderlineText)
    }

    @Test
    fun `typeface cache hit on same font combination`() {
        val format = TextFormat(fontFamily = FontFamily.SANS_SERIF, bold = true)

        // 첫 번째 호출: 캐시 미스
        paintPool.acquirePaint(format)
        val stats1 = paintPool.getStatistics()
        assertEquals(1, stats1.typefaceCacheMisses)
        assertEquals(0, stats1.typefaceCacheHits)

        // 두 번째 호출: 캐시 히트
        paintPool.acquirePaint(format)
        val stats2 = paintPool.getStatistics()
        assertEquals(1, stats2.typefaceCacheMisses)
        assertEquals(1, stats2.typefaceCacheHits)
        assertEquals(0.5f, stats2.cacheHitRate)
    }

    @Test
    fun `typeface cache miss on new font combination`() {
        val format1 = TextFormat(fontFamily = FontFamily.SANS_SERIF, bold = true)
        val format2 = TextFormat(fontFamily = FontFamily.SERIF, bold = true)

        paintPool.acquirePaint(format1)
        paintPool.acquirePaint(format2)

        val stats = paintPool.getStatistics()
        assertEquals(2, stats.typefaceCacheMisses)
        assertEquals(2, stats.typefaceCreationCount)
    }

    @Test
    fun `paint pool cycles through pool array`() {
        val format = TextFormat(fontFamily = FontFamily.SANS_SERIF)
        val paints = mutableListOf<Paint>()

        // 풀 크기(5)보다 많이 획득
        repeat(10) {
            paints.add(paintPool.acquirePaint(format))
        }

        // 6번째 Paint는 1번째와 동일 인스턴스 (순환 재사용)
        assertSame(paints[0], paints[5])
        assertSame(paints[1], paints[6])
    }

    @Test
    fun `statistics reflect cache hit rate`() {
        val format = TextFormat(fontFamily = FontFamily.SANS_SERIF, bold = true)

        // 10회 호출 (첫 1회는 미스, 나머지 9회는 히트)
        repeat(10) {
            paintPool.acquirePaint(format)
        }

        val stats = paintPool.getStatistics()
        assertEquals(10, stats.acquireCount)
        assertEquals(1, stats.typefaceCacheMisses)
        assertEquals(9, stats.typefaceCacheHits)
        assertEquals(0.9f, stats.cacheHitRate)
    }

    @Test
    fun `multiple acquires with different formats`() {
        val formats = listOf(
            TextFormat(fontFamily = FontFamily.SANS_SERIF, bold = true, italic = false),
            TextFormat(fontFamily = FontFamily.SANS_SERIF, bold = false, italic = true),
            TextFormat(fontFamily = FontFamily.SERIF, bold = true, italic = false),
            TextFormat(fontFamily = FontFamily.MONOSPACE, bold = false, italic = false)
        )

        formats.forEach { format ->
            val paint = paintPool.acquirePaint(format)
            assertNotNull(paint)
        }

        val stats = paintPool.getStatistics()
        assertEquals(4, stats.typefaceCreationCount)
        assertEquals(4, stats.cacheSize)
    }

    @Test
    fun `clearCache removes all typefaces`() {
        val format = TextFormat(fontFamily = FontFamily.SANS_SERIF, bold = true)

        paintPool.acquirePaint(format)
        assertEquals(1, paintPool.getStatistics().cacheSize)

        paintPool.clearCache()
        assertEquals(0, paintPool.getStatistics().cacheSize)
    }

    // ==========  신규 시나리오 (PP-NEW-1 ~ 5) ==========

    /**
     * **PP-NEW-1**: `acquirePaint` cache miss 시 [FontResolver.resolve] 정확히 1회 호출.
     *
     *  의 핵심 변경 — `Typeface.create(...)` 시스템 호출 제거 후 FontResolver 위임 검증.
     * Italic 인자는 Typeface 빌드에 미반영 (D5) → resolve(family, bold) 만 호출.
     */
    @Test
    fun `PP-NEW-1 acquirePaint delegates Typeface creation to FontResolver on cache miss`() {
        val format = TextFormat(fontFamily = FontFamily.SANS_SERIF, bold = false, italic = false)

        paintPool.acquirePaint(format)

        verify(exactly = 1) { fontResolver.resolve(FontFamily.SANS_SERIF, bold = false) }
    }

    /**
     * **PP-NEW-2**: `format.italic = true` 시 [Paint.textSkewX] 가 [PaintPool.ITALIC_SKEW_X] 로 설정.
     *
     * D5 (Fake italic) — FontResolver 는 항상 FONT_SLANT_UPRIGHT 로 빌드하므로 italic 시각 효과는
     * Paint 레벨 textSkewX 로 처리. `-0.25f` 는 Android 표준 italic 기울기.
     */
    @Test
    fun `PP-NEW-2 configurePaint sets textSkewX to -0_25 when italic true`() {
        val format = TextFormat(fontFamily = FontFamily.SANS_SERIF, italic = true)

        val paint = paintPool.acquirePaint(format)

        assertEquals(PaintPool.ITALIC_SKEW_X, paint.textSkewX, 0.0001f)
        assertEquals(-0.25f, paint.textSkewX, 0.0001f)
    }

    /**
     * **PP-NEW-3**: `format.italic = false` 시 [Paint.textSkewX] = 0f 명시 보장.
     *
     * Paint 풀 재사용 안전성 — italic=true 호출 직후 italic=false 호출 시 -0.25f 잔여값 누수
     * 방지. `configurePaint` 가 두 분기 모두 명시적으로 설정해야 함.
     */
    @Test
    fun `PP-NEW-3 configurePaint resets textSkewX to 0 when italic false after italic true`() {
        // 1) italic=true → textSkewX = -0.25f
        val italicFormat = TextFormat(fontFamily = FontFamily.SANS_SERIF, italic = true)
        paintPool.acquirePaint(italicFormat)

        // 2) 풀 순환을 거쳐 동일 Paint 인스턴스가 다시 사용되도록 충분히 호출
        // 풀 크기 5 → 5회 호출하면 인덱스가 1 바퀴 돌아 첫 인스턴스 재사용
        val nonItalicFormat = TextFormat(fontFamily = FontFamily.SANS_SERIF, italic = false)
        repeat(5) {
            paintPool.acquirePaint(nonItalicFormat)
        }

        // 3) 마지막 회수된 Paint 의 textSkewX 가 0f 인지 확인 (잔여값 누수 없음)
        val nonItalicPaint = paintPool.acquirePaint(nonItalicFormat)
        assertEquals(0f, nonItalicPaint.textSkewX, 0.0001f)
    }

    /**
     * **PP-NEW-4**: 동일 (fontFamily, bold) 키로 두 번째 호출 시 [FontResolver.resolve] 미호출 (캐시 히트).
     *
     * LRU 캐시 회귀 보장 —  변경 후에도 Typeface 캐시가 정상 동작해야 한다.
     * 95% 히트율 회귀 검증의 단순화 형태.
     */
    @Test
    fun `PP-NEW-4 LRU cache hit avoids FontResolver resolve on second call`() {
        val format = TextFormat(fontFamily = FontFamily.SANS_SERIF, bold = true)

        // 첫 번째 호출 — cache miss → resolve 1회
        paintPool.acquirePaint(format)
        verify(exactly = 1) { fontResolver.resolve(FontFamily.SANS_SERIF, bold = true) }

        // 두 번째 호출 — cache hit → resolve 추가 호출 없음 (총 1회 유지)
        paintPool.acquirePaint(format)
        verify(exactly = 1) { fontResolver.resolve(FontFamily.SANS_SERIF, bold = true) }

        // 통계 검증 — hit 1, miss 1
        val stats = paintPool.getStatistics()
        assertEquals(1, stats.typefaceCacheHits)
        assertEquals(1, stats.typefaceCacheMisses)
    }

    /**
     * **PP-NEW-5**: 12 조합 (3 family × Reg/Bold × Italic on/off) 각 2회 호출 시 캐시 히트율 ≥ 50%.
     *
     * **TypefaceKey 무변경 결정 검증** (Planning §3.3): 캐시 키는 (fontFamily, bold, italic)
     * 3-tuple 유지 — italic 별 분기 보존. 12 엔트리 × 2 호출 = 24 acquire 중 12 hit / 12 miss.
     *
     * 95%+ 회귀는 본 테스트 범위 외 (실 사용 패턴 시뮬레이션 필요) — 본 테스트는 캐시 동작 정합성 검증.
     */
    @Test
    fun `PP-NEW-5 LRU cache covers 12 combinations with bold and italic keys distinct`() {
        // 12 조합 모두 보존 가능한 PaintPool (maxTypefaceCache = 20, 운영 기본값)
        val largePool = PaintPool(
            role = PaintPoolRole.RASTER,
            dpi = CoordinateSystem.DEFAULT_DPI,
            fontResolver = fontResolver,
            maxPoolSize = 5,
            maxTypefaceCache = 20
        )

        val combinations = mutableListOf<TextFormat>()
        for (family in FontFamily.values()) {
            for (bold in listOf(false, true)) {
                for (italic in listOf(false, true)) {
                    combinations += TextFormat(fontFamily = family, bold = bold, italic = italic)
                }
            }
        }
        assertEquals(12, combinations.size)

        // 1차: 12 조합 모두 cache miss
        combinations.forEach { largePool.acquirePaint(it) }
        val statsAfterFirst = largePool.getStatistics()
        assertEquals(12, statsAfterFirst.typefaceCacheMisses)
        assertEquals(0, statsAfterFirst.typefaceCacheHits)
        assertEquals(12, statsAfterFirst.cacheSize)

        // 2차: 12 조합 모두 cache hit
        combinations.forEach { largePool.acquirePaint(it) }
        val statsAfterSecond = largePool.getStatistics()
        assertEquals(12, statsAfterSecond.typefaceCacheMisses)
        assertEquals(12, statsAfterSecond.typefaceCacheHits)
        assertEquals(0.5f, statsAfterSecond.cacheHitRate, 0.0001f)
    }

    // ========== PP-ROLE (측정/래스터 역할 분리 — 순수 Kotlin 검사, LEGACY 안전) ==========

    /**
     * PP-ROLE: [PaintPoolRole.MEASUREMENT] 풀은 정준 DPI([CanonicalLayoutDpi.DPI]) 가 아닌
     * DPI 로 만들 수 없다 — [PaintPool.init] 이 강제한다.
     */
    @Test(expected = IllegalArgumentException::class)
    fun `PP-ROLE measurement role rejects non-canonical dpi`() {
        PaintPool(PaintPoolRole.MEASUREMENT, 160f, fontResolver)
    }

    /**
     * PP-ROLE: [PaintPool.measurement] 로 만든 풀은 항상 정준 DPI·[PaintPoolRole.MEASUREMENT].
     */
    @Test
    fun `PP-ROLE measurement factory fixes canonical dpi and role`() {
        val pool = PaintPool.measurement(fontResolver)
        assertEquals(CanonicalLayoutDpi.DPI, pool.dpi)
        assertEquals(PaintPoolRole.MEASUREMENT, pool.role)
    }

    /**
     * PP-ROLE: [PaintPool.raster] 로 만든 풀은 넘긴 매체 DPI 를 그대로 가진다.
     */
    @Test
    fun `PP-ROLE raster factory keeps the given media dpi`() {
        val pool = PaintPool.raster(280f, fontResolver)
        assertEquals(280f, pool.dpi)
        assertEquals(PaintPoolRole.RASTER, pool.role)
    }
}
