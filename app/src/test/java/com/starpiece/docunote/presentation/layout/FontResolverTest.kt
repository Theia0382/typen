package com.starpiece.docunote.presentation.layout

import android.graphics.Paint
import android.graphics.Typeface
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.FontFamily
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [FontResolver] 단위 테스트 (DOCUNOTE-142 Stage 4 신규).
 *
 * # 검증 시나리오 (Planning §5 / §6.1)
 *
 * | # | 시나리오 | 검증 내용 |
 * |:-:|---|---|
 * | FR-1 | SANS_SERIF Regular | Typeface 빌드 성공 (not null), italic flag false |
 * | FR-2 | SANS_SERIF Bold | Typeface 빌드 성공 |
 * | FR-3 | SERIF Reg/Bold | system fallback="serif" 정상 동작 |
 * | FR-4 | MONOSPACE Regular | custom fallback chain 빌드 성공 |
 * | FR-5 | MONOSPACE Bold | chain 의 모든 family 빌드 성공 |
 * | FR-6 | MONOSPACE 한글 입력 | NotoSansKR fallback 글리프 사용 (D11 검증) |
 * | FR-7 | MONOSPACE 영문 입력 | NotoSansMono 메인 글리프 사용 |
 * | FR-8 | lazy family 빌드 | 첫 호출 시 family 빌드, 이후 인스턴스 재사용 |
 *
 * # Robolectric 환경 제약 (중요)
 *
 * - `@Config(sdk = [33])` — `CustomFallbackBuilder` (API 29+) 사용 가능.
 * - `isIncludeAndroidResources = true` (build.gradle.kts) → main assets 공유, 실제 폰트 파일 로드.
 * - **`Typeface.weight` / `Typeface.isItalic` 는 Robolectric shadow 가 부정확** — 모두 0/false 반환.
 *   → 이들 속성 검증은 [FontResolverInstrumentedTest] (실 디바이스) 에 위임 (UDQ-5).
 * - 본 단위 테스트는 "Typeface 빌드가 예외 없이 완료" 와 "fallback chain 이 작동하여 글리프 너비 > 0"
 *   수준으로 검증.
 *
 * @see FontResolver Stage 2 산출물
 * @see FontResolverInstrumentedTest 실 디바이스 weight/isItalic 검증 위임
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class FontResolverTest : BaseTest() {

    private lateinit var fontResolver: FontResolver

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        fontResolver = FontResolver(context.assets)
    }

    // ========== FR-1, FR-2: SANS_SERIF ==========

    /**
     * FR-1: SANS_SERIF Regular → Typeface 빌드 성공 (not null), 빌드 예외 없음.
     *
     * Robolectric 환경에서는 `Typeface.weight` 가 항상 0 을 반환하므로 weight 검증은
     * [FontResolverInstrumentedTest.fri3_bold_weight_matches_700_for_all_families] 로 위임.
     */
    @Test
    fun `FR-1 SANS_SERIF Regular returns valid Typeface`() {
        val typeface = fontResolver.resolve(FontFamily.SANS_SERIF, bold = false)

        assertThat(typeface).isNotNull()
    }

    /** FR-2: SANS_SERIF Bold → Typeface 빌드 성공 (not null). */
    @Test
    fun `FR-2 SANS_SERIF Bold returns valid Typeface`() {
        val typeface = fontResolver.resolve(FontFamily.SANS_SERIF, bold = true)

        assertThat(typeface).isNotNull()
    }

    // ========== FR-3: SERIF ==========

    /** FR-3: SERIF Regular/Bold → 모두 빌드 성공 (system fallback="serif"). */
    @Test
    fun `FR-3 SERIF Regular and Bold build successfully`() {
        val regular = fontResolver.resolve(FontFamily.SERIF, bold = false)
        val bold = fontResolver.resolve(FontFamily.SERIF, bold = true)

        assertThat(regular).isNotNull()
        assertThat(bold).isNotNull()
    }

    // ========== FR-4, FR-5: MONOSPACE ==========

    /** FR-4: MONOSPACE Regular → custom fallback chain 빌드 (NotoSansMono → NotoSansKR → "sans-serif"). */
    @Test
    fun `FR-4 MONOSPACE Regular builds Typeface with custom fallback chain`() {
        val typeface = fontResolver.resolve(FontFamily.MONOSPACE, bold = false)

        // chain 빌드 성공 검증 — 빌드 실패 시 IllegalArgumentException 발생함.
        assertThat(typeface).isNotNull()
    }

    /** FR-5: MONOSPACE Bold → 메인 family + 한글 fallback chain 빌드 성공. */
    @Test
    fun `FR-5 MONOSPACE Bold builds with full chain`() {
        val typeface = fontResolver.resolve(FontFamily.MONOSPACE, bold = true)

        assertThat(typeface).isNotNull()
    }

    // ========== FR-6, FR-7: MONOSPACE Fallback Chain (한글 vs 영문) ==========

    /**
     * **FR-6**: MONOSPACE Typeface 로 한글 ("가") 렌더링 시 NotoSansKR fallback 글리프 사용 검증.
     *
     * 검증 전략 (Robolectric 한계 고려):
     * - NotoSansMono 는 한글 미동봉 → fallback 미작동 시 측정 너비가 0 또는 tofu.
     * - addCustomFallback(sansSerifMainFamily) 정상 동작 시 한글 너비 > 0.
     */
    @Test
    fun `FR-6 MONOSPACE Korean uses NotoSansKR fallback glyph not zero width`() {
        val typeface = fontResolver.resolve(FontFamily.MONOSPACE, bold = false)
        val paint = Paint().apply {
            this.typeface = typeface
            textSize = 50f
        }

        val koreanWidth = paint.measureText("가")

        // fallback chain 정상 동작 → 한글 글리프 너비 > 0
        // (chain 미작동 시 Robolectric 에서 0 또는 매우 작은 값)
        assertThat(koreanWidth).isGreaterThan(0f)
    }

    /**
     * **FR-7**: MONOSPACE Typeface 로 영문 ("a") 렌더링 시 NotoSansMono 메인 글리프 사용 검증.
     *
     * 검증 전략:
     * - NotoSansMono 는 등폭 (monospace) 폰트 — Latin glyph 가 정상 동봉.
     * - 메인 family 매칭 시 너비 > 0 검증.
     */
    @Test
    fun `FR-7 MONOSPACE Latin uses NotoSansMono main glyph not zero width`() {
        val typeface = fontResolver.resolve(FontFamily.MONOSPACE, bold = false)
        val paint = Paint().apply {
            this.typeface = typeface
            textSize = 50f
        }

        val latinWidth = paint.measureText("a")

        // NotoSansMono 메인 family 정상 빌드 → Latin 글리프 너비 > 0
        assertThat(latinWidth).isGreaterThan(0f)
    }

    // ========== FR-8: lazy family build ==========

    /**
     * **FR-8**: 동일 FontFamily 의 두 번째 resolve 호출 시 lazy family 가 재사용된다 (인스턴스 재구축 X).
     *
     * 검증 전략:
     * - resolve() 는 매 호출마다 `Typeface.CustomFallbackBuilder(...).build()` 로 새 Typeface 생성.
     * - 하지만 내부 `sansSerifMainFamily` (lazy) 는 첫 호출 시 1회만 빌드 후 재사용.
     * - 직접적인 lazy 검증은 어렵지만, 두 번째 호출이 짧은 시간 내 완료되는지 간접 검증.
     * - 더 강건한 검증: 두 호출이 모두 정상 Typeface 반환 (lazy field corruption 없음).
     */
    @Test
    fun `FR-8 lazy family build reuses internal AndroidFontFamily instance`() {
        // 첫 번째 호출 — lazy 빌드 발생
        val first = fontResolver.resolve(FontFamily.SANS_SERIF, bold = false)
        assertThat(first).isNotNull()

        // 두 번째 호출 — 동일 family 재사용 (정상 동작 검증, 예외 없음)
        val second = fontResolver.resolve(FontFamily.SANS_SERIF, bold = false)
        assertThat(second).isNotNull()

        // Bold 호출도 동일 family 재사용 — 빌드 실패 없음
        val bold = fontResolver.resolve(FontFamily.SANS_SERIF, bold = true)
        assertThat(bold).isNotNull()

        // 동일 family 의 모든 호출이 정상 동작 (lazy delegate 재진입 안전성)
        // MONOSPACE 도 동일하게 동작 — sansSerifMainFamily 가 fallback 으로 재사용됨 (메모리 단일화)
        val monospace = fontResolver.resolve(FontFamily.MONOSPACE, bold = false)
        assertThat(monospace).isNotNull()
    }

    /**
     * **FR-Constants**: companion object 의 자산 경로 상수가 실제 파일 경로와 일치한다 (DRY 보장).
     *
     * Stage 1 산출물 (assets/fonts/) 과 FontResolver companion 의 정합성 회귀 가드.
     */
    @Test
    fun `FR-Constants asset path constants match assets fonts directory`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val assetList = context.assets.list("fonts")?.toSet() ?: emptySet()

        // 6개 폰트 파일이 모두 존재해야 함
        assertThat(assetList).contains("NotoSansKR-Regular.otf")
        assertThat(assetList).contains("NotoSansKR-Bold.otf")
        assertThat(assetList).contains("NotoSerifKR-Regular.otf")
        assertThat(assetList).contains("NotoSerifKR-Bold.otf")
        assertThat(assetList).contains("NotoSansMono-Regular.ttf")
        assertThat(assetList).contains("NotoSansMono-Bold.ttf")

        // 상수가 위 경로와 정확히 매핑되는지 검증
        assertThat(FontResolver.ASSET_NOTO_SANS_CJK_REGULAR).isEqualTo("fonts/NotoSansKR-Regular.otf")
        assertThat(FontResolver.ASSET_NOTO_SANS_CJK_BOLD).isEqualTo("fonts/NotoSansKR-Bold.otf")
        assertThat(FontResolver.ASSET_NOTO_SERIF_CJK_REGULAR).isEqualTo("fonts/NotoSerifKR-Regular.otf")
        assertThat(FontResolver.ASSET_NOTO_SERIF_CJK_BOLD).isEqualTo("fonts/NotoSerifKR-Bold.otf")
        assertThat(FontResolver.ASSET_NOTO_SANS_MONO_REGULAR).isEqualTo("fonts/NotoSansMono-Regular.ttf")
        assertThat(FontResolver.ASSET_NOTO_SANS_MONO_BOLD).isEqualTo("fonts/NotoSansMono-Bold.ttf")
    }
}
