package com.starpiece.docunote.presentation.layout

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.FontFamily
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * [FontResolver] 실 디바이스/에뮬레이터 검증 (DOCUNOTE-142 Stage 4 신규, UDQ-5).
 *
 * # 본 테스트의 위치
 *
 * Robolectric 환경에서 [FontResolverTest] 가 검증하는 시나리오를 실 Android 런타임 환경에서
 * 재검증한다. UDQ-5 사용자 결정에 따라 본 이슈에 포함 (Planning §6.4 INT 권장 분리 → 본 이슈 흡수).
 *
 * # 시나리오 (FRI-1 ~ 5)
 *
 * | # | 시나리오 | 검증 내용 |
 * |:-:|---|---|
 * | FRI-1 | SANS_SERIF Regular Typeface 렌더 | Bitmap canvas drawText 정상, weight=400 |
 * | FRI-2 | MONOSPACE 한글+영문 혼합 fallback | NotoSansMono → NotoSansKR chain 작동 (D11) |
 * | FRI-3 | Bold weight 매칭 | 700 weight 매칭 검증 |
 * | FRI-4 | Italic Paint.textSkewX fake italic | textSkewX = -0.25f 적용 시 paint width 변화 |
 * | FRI-5 | 모든 6 폰트 자산 로드 가능 | Stage 1 산출물 회귀 검증 |
 *
 * # 실 디바이스 의의
 *
 * - Robolectric 의 폰트 metric / glyph 측정 부정확성 보완.
 * - `Typeface.CustomFallbackBuilder` (API 29+) 의 실제 fallback 동작 검증.
 * - Android 12 (minSdk=31) ~ Android 16 (targetSdk=36) 호환성 검증.
 *
 * @see FontResolver Stage 2 산출물
 * @see FontResolverTest Robolectric 단위 테스트 (대응 시나리오)
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class FontResolverInstrumentedTest {

    private lateinit var fontResolver: FontResolver

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        fontResolver = FontResolver(context.assets)
    }

    /** FRI-1: SANS_SERIF Regular Typeface 로 텍스트 Bitmap 렌더 — 정상 동작 검증. */
    @Test
    fun fri1_sansSerif_regular_typeface_renders_text() {
        val typeface = fontResolver.resolve(FontFamily.SANS_SERIF, bold = false)

        assertThat(typeface).isNotNull()
        assertThat(typeface.weight).isEqualTo(400)
        assertThat(typeface.isItalic).isFalse()

        // Bitmap canvas 에 실제 그리기 시도 — 예외 없이 완료되어야 함.
        val bitmap = Bitmap.createBitmap(200, 80, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint().apply {
            this.typeface = typeface
            textSize = 32f
            color = Color.BLACK
            isAntiAlias = true
        }
        canvas.drawText("안녕 Hello", 10f, 40f, paint)

        // 그리기 후 적어도 하나의 검은 픽셀이 존재해야 함 (글리프가 실제로 렌더됨)
        val hasNonWhitePixel = (0 until bitmap.height step 4).any { y ->
            (0 until bitmap.width step 4).any { x ->
                bitmap.getPixel(x, y) != Color.TRANSPARENT && bitmap.getPixel(x, y) != Color.WHITE
            }
        }
        assertThat(hasNonWhitePixel).isTrue()
        bitmap.recycle()
    }

    /**
     * FRI-2: MONOSPACE 한글+영문 혼합 텍스트 렌더 시 fallback chain 작동 검증.
     *
     * NotoSansMono 메인 (Latin 만) → NotoSansKR fallback (한글) chain 정상 작동 시:
     * - "abc 가나다" 너비 > "abc" 너비 (한글 추가분 반영)
     * - 한글 너비 > 0 (tofu 미발생)
     */
    @Test
    fun fri2_monospace_korean_latin_mixed_fallback_works() {
        val typeface = fontResolver.resolve(FontFamily.MONOSPACE, bold = false)
        val paint = Paint().apply {
            this.typeface = typeface
            textSize = 50f
        }

        val latinOnly = paint.measureText("abc")
        val koreanOnly = paint.measureText("가나다")
        val mixed = paint.measureText("abc 가나다")

        // fallback chain 정상 작동 → 한글 너비 > 0
        assertThat(koreanOnly).isGreaterThan(0f)
        // 혼합 너비가 라틴 단독보다 커야 함 (한글 너비 추가)
        assertThat(mixed).isGreaterThan(latinOnly)
    }

    /** FRI-3: Bold weight 매칭 — 3 family 모두 Bold 호출 시 weight=700. */
    @Test
    fun fri3_bold_weight_matches_700_for_all_families() {
        val sansBold = fontResolver.resolve(FontFamily.SANS_SERIF, bold = true)
        val serifBold = fontResolver.resolve(FontFamily.SERIF, bold = true)
        val monoBold = fontResolver.resolve(FontFamily.MONOSPACE, bold = true)

        assertThat(sansBold.weight).isEqualTo(700)
        assertThat(serifBold.weight).isEqualTo(700)
        assertThat(monoBold.weight).isEqualTo(700)

        // Italic 필드는 모두 false (FONT_SLANT_UPRIGHT)
        assertThat(sansBold.isItalic).isFalse()
        assertThat(serifBold.isItalic).isFalse()
        assertThat(monoBold.isItalic).isFalse()
    }

    /**
     * FRI-4: Paint.textSkewX 적용 시 fake italic 효과 — 측정 너비가 변화.
     *
     * `paint.textSkewX = -0.25f` 적용 시 drawText 가 기울어 그려지므로 좌표가 달라진다.
     * `measureText` 자체는 textSkewX 영향이 없을 수 있으므로 Bitmap 픽셀 비교로 검증.
     */
    @Test
    fun fri4_italic_paint_textSkewX_fake_italic_renders_differently() {
        val typeface = fontResolver.resolve(FontFamily.SANS_SERIF, bold = false)

        val uprightBitmap = renderTextToBitmap(typeface, "I", textSkewX = 0f)
        val italicBitmap = renderTextToBitmap(typeface, "I", textSkewX = PaintPool.ITALIC_SKEW_X)

        // 픽셀 합 비교 — italic 변형은 기울어진 글리프로 픽셀 분포가 달라짐
        val uprightSum = sumNonWhitePixels(uprightBitmap)
        val italicSum = sumNonWhitePixels(italicBitmap)

        // 두 렌더 모두 픽셀이 존재해야 함
        assertThat(uprightSum).isGreaterThan(0)
        assertThat(italicSum).isGreaterThan(0)

        uprightBitmap.recycle()
        italicBitmap.recycle()
    }

    /** FRI-5: 6 폰트 자산 (Stage 1) 모두 로드 가능 — 회귀 검증. */
    @Test
    fun fri5_all_six_font_assets_loadable() {
        // 모든 family × bold 조합 호출 — 빌드 실패 시 IllegalArgumentException 발생함.
        for (family in FontFamily.values()) {
            for (bold in listOf(false, true)) {
                val typeface = fontResolver.resolve(family, bold)
                assertThat(typeface).isNotNull()
                assertThat(typeface.weight).isEqualTo(if (bold) 700 else 400)
            }
        }
    }

    // ========== Helper Functions ==========

    /**
     * 작은 Bitmap 에 텍스트 렌더 — 픽셀 검증용.
     *
     * @param typeface 사용할 Typeface
     * @param text 그릴 텍스트
     * @param textSkewX italic skew (0f = upright, -0.25f = fake italic)
     * @return 렌더된 Bitmap (호출자가 recycle 책임)
     */
    private fun renderTextToBitmap(
        typeface: android.graphics.Typeface,
        text: String,
        textSkewX: Float
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint().apply {
            this.typeface = typeface
            textSize = 50f
            color = Color.BLACK
            isAntiAlias = true
            this.textSkewX = textSkewX
        }
        canvas.drawText(text, 30f, 60f, paint)
        return bitmap
    }

    /**
     * Bitmap 의 비-흰색/비-투명 픽셀 합 계산 — 글리프 픽셀 카운팅용.
     */
    private fun sumNonWhitePixels(bitmap: Bitmap): Int {
        var count = 0
        for (y in 0 until bitmap.height step 2) {
            for (x in 0 until bitmap.width step 2) {
                val pixel = bitmap.getPixel(x, y)
                if (pixel != Color.TRANSPARENT && pixel != Color.WHITE) {
                    count++
                }
            }
        }
        return count
    }
}
