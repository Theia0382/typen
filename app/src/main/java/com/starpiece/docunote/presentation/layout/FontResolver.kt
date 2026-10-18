package com.starpiece.docunote.presentation.layout

import android.content.res.AssetManager
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontStyle
import androidx.annotation.RequiresApi
import com.starpiece.docunote.domain.document.model.FontFamily
import android.graphics.fonts.FontFamily as AndroidFontFamily

/**
 * Domain `FontFamily` × bold → Android `Typeface` 매핑.
 *
 * 책임 (SRP):
 * - 앱 내 폰트 자산 (assets/fonts/) 로드
 * - `Typeface.CustomFallbackBuilder` 기반 fallback chain 빌드
 * - `AndroidFontFamily` lazy 캐싱 (인스턴스 1회 빌드, 재사용)
 *
 * 비책임:
 * - Italic 처리 → `PaintPool.configurePaint` 의 `paint.textSkewX`
 * - Typeface 캐싱 → `PaintPool.typefaceCache` 의 LRU
 * - FontMetrics 캐싱 → `PaintPool.fontMetricCache`
 *
 * Fallback 정책:
 * - SANS_SERIF: 앱 내 NotoSansKR → system "sans-serif"
 * - SERIF: 앱 내 NotoSerifKR → system "serif"
 * - MONOSPACE: 앱 내 NotoSansMono (Latin only) → 앱 내 NotoSansKR (한글 fallback)
 *              → system "sans-serif" (이모지 등)
 *
 * Thread-Safety:
 * - `by lazy(SYNCHRONIZED)` — 멀티스레드 안전 (단일 렌더 스레드 가정이지만 보수적 선택)
 * - `resolve()` 는 stateless (lazy fields read-only)
 *
 * 메모리 최적화:
 * - `monospaceKoreanFallbackFamily = sansSerifMainFamily` 단일 인스턴스 재사용
 *   (둘 다 NotoSansKR Reg + Bold 동일 자산 → mmap 영역 공유)
 *
 * 사용 예:
 * ```kotlin
 * val resolver = FontResolver(context.assets)
 * val tf = resolver.resolve(FontFamily.SANS_SERIF, bold = true)
 * paint.typeface = tf
 * ```
 *
 * Architecture (Clean Architecture):
 * - Presentation Layer (`presentation/layout`)
 * - Domain (`FontFamily` enum) → Presentation (`FontResolver`) 의존성 방향 준수
 *
 * @see PaintPool
 */
@RequiresApi(29) // CustomFallbackBuilder, Font.Builder 모두 API 29+. minSdk=31 이므로 안전.
class FontResolver(private val assets: AssetManager) {

    /** SANS_SERIF 메인 family (NotoSansKR Reg + Bold) — 첫 호출 시 빌드. */
    private val sansSerifMainFamily: AndroidFontFamily by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        buildFamily(ASSET_NOTO_SANS_CJK_REGULAR, ASSET_NOTO_SANS_CJK_BOLD)
    }

    /** SERIF 메인 family (NotoSerifKR Reg + Bold) — 첫 호출 시 빌드. */
    private val serifMainFamily: AndroidFontFamily by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        buildFamily(ASSET_NOTO_SERIF_CJK_REGULAR, ASSET_NOTO_SERIF_CJK_BOLD)
    }

    /** MONOSPACE 메인 family (NotoSansMono Reg + Bold, Latin only) — 첫 호출 시 빌드. */
    private val monospaceMainFamily: AndroidFontFamily by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        buildFamily(ASSET_NOTO_SANS_MONO_REGULAR, ASSET_NOTO_SANS_MONO_BOLD)
    }

    /**
     * Domain `FontFamily` × bold → Android `Typeface` 매핑 (메인 진입점).
     *
     * `PaintPool.getOrCreateTypeface` 가 호출.
     *
     * @param fontFamily Domain `FontFamily` (SANS_SERIF / SERIF / MONOSPACE)
     * @param bold Bold 여부 (true → weight 700, false → weight 400)
     * @return fallback chain 이 적용된 Android `Typeface`
     */
    fun resolve(fontFamily: FontFamily, bold: Boolean): Typeface {
        val targetWeight = if (bold) FontStyle.FONT_WEIGHT_BOLD else FontStyle.FONT_WEIGHT_NORMAL
        val style = FontStyle(targetWeight, FontStyle.FONT_SLANT_UPRIGHT)

        return when (fontFamily) {
            FontFamily.SANS_SERIF -> Typeface.CustomFallbackBuilder(sansSerifMainFamily)
                .setSystemFallback(SYSTEM_FALLBACK_SANS_SERIF)
                .setStyle(style)
                .build()

            FontFamily.SERIF -> Typeface.CustomFallbackBuilder(serifMainFamily)
                .setSystemFallback(SYSTEM_FALLBACK_SERIF)
                .setStyle(style)
                .build()

            FontFamily.MONOSPACE -> Typeface.CustomFallbackBuilder(monospaceMainFamily)
                .addCustomFallback(sansSerifMainFamily) // 한글 fallback (sansSerifMainFamily 인스턴스 재사용)
                .setSystemFallback(SYSTEM_FALLBACK_SANS_SERIF) // 이모지 등은 system 위임
                .setStyle(style)
                .build()
        }
    }

    /**
     * Reg + Bold 두 `Font` 를 묶어 `AndroidFontFamily` 빌드.
     *
     * @param regularPath assets/ 기준 상대 경로 (예: `"fonts/NotoSansKR-Regular.otf"`)
     * @param boldPath assets/ 기준 상대 경로
     */
    private fun buildFamily(regularPath: String, boldPath: String): AndroidFontFamily {
        val regularFont = Font.Builder(assets, regularPath)
            .setWeight(FontStyle.FONT_WEIGHT_NORMAL) // 400
            .setSlant(FontStyle.FONT_SLANT_UPRIGHT)
            .build()
        val boldFont = Font.Builder(assets, boldPath)
            .setWeight(FontStyle.FONT_WEIGHT_BOLD) // 700
            .setSlant(FontStyle.FONT_SLANT_UPRIGHT)
            .build()
        return AndroidFontFamily.Builder(regularFont)
            .addFont(boldFont)
            .build()
    }

    companion object {
        // 폰트 자산 경로 상수 (DRY: PaintPool / 테스트 코드 공통 참조)
        // 상수명은 도메인 의미 (CJK 표기) 보존, 경로 문자열은 GitHub 표준 명명 (NotoSansKR 등) 사용.

        /** NotoSansKR Regular — SANS_SERIF 메인 (한글 + 라틴) */
        const val ASSET_NOTO_SANS_CJK_REGULAR = "fonts/NotoSansKR-Regular.otf"

        /** NotoSansKR Bold — SANS_SERIF 메인 */
        const val ASSET_NOTO_SANS_CJK_BOLD = "fonts/NotoSansKR-Bold.otf"

        /** NotoSerifKR Regular — SERIF 메인 (한글 + 라틴) */
        const val ASSET_NOTO_SERIF_CJK_REGULAR = "fonts/NotoSerifKR-Regular.otf"

        /** NotoSerifKR Bold — SERIF 메인 */
        const val ASSET_NOTO_SERIF_CJK_BOLD = "fonts/NotoSerifKR-Bold.otf"

        /** NotoSansMono Regular — MONOSPACE 메인 (Latin only, 한글 없음 → fallback 필요) */
        const val ASSET_NOTO_SANS_MONO_REGULAR = "fonts/NotoSansMono-Regular.ttf"

        /** NotoSansMono Bold — MONOSPACE 메인 */
        const val ASSET_NOTO_SANS_MONO_BOLD = "fonts/NotoSansMono-Bold.ttf"

        /**
         * New Computer Modern Math Book — 수식 폰트. 수식 엔진에 등록하는 폰트 바이트와 수식 렌더러의 글리프 폰트가 함께 읽는
         * 유일한 경로다(같은 바이트여야 글리프 ID 가 맞는다). 문자 서식의 [FontFamily] 해석에는 쓰지 않는다. 수식 안 한글 ·
         * 문자열 텍스트는 [ASSET_NOTO_SANS_CJK_REGULAR] 로 엔진이 셰이핑한다.
         */
        const val ASSET_FORMULA_MATH = "fonts/NewCMMath-Book.otf"

        /** 시스템 fallback 명 (Android Typeface 표준) — SANS_SERIF / MONOSPACE 공통. */
        const val SYSTEM_FALLBACK_SANS_SERIF = "sans-serif"

        /** 시스템 fallback 명 (Android Typeface 표준) — SERIF 전용. */
        const val SYSTEM_FALLBACK_SERIF = "serif"
    }
}
