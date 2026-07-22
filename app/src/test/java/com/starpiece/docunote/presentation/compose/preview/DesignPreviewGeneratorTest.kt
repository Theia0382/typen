package com.starpiece.docunote.presentation.compose.preview

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.presentation.compose.theme.DarkColorScheme
import com.starpiece.docunote.presentation.compose.theme.DocunoteShapes
import com.starpiece.docunote.presentation.compose.theme.LightColorScheme
import com.starpiece.docunote.presentation.compose.theme.buildDocunoteSansFontFamily
import com.starpiece.docunote.presentation.compose.theme.buildDocunoteTypography
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

/**
 * 컴파일된 M3 테마 객체(`Color.kt`/`Typography.kt`/`Shape.kt`)를 읽어 고정 스테이지 토큰
 * 갤러리 `docs/design-preview/index.html` 을 생성하고, Preview 규약 준수를 게이트로 강제한다.
 *
 * "생성 = 테스트" 패턴이다 — 이 테스트가 실행될 때마다 산출물이 실 테마 값으로 재생성되며
 * (기본 스위트 편입, drift 상시 차단), 동시에 전수 대조(G-emit)·규약 조항(G-html) 위반을
 * RED 로 포착한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DesignPreviewGeneratorTest : BaseTest() {

    private val assetManager by lazy {
        ApplicationProvider.getApplicationContext<android.content.Context>().assets
    }

    private val sansFamily by lazy { buildDocunoteSansFontFamily(assetManager) }
    private val typography by lazy { buildDocunoteTypography(sansFamily) }

    private val lightColorTokens by lazy { DesignTokenReflector.reflectColorRoles(LightColorScheme) }
    private val darkColorTokens by lazy { DesignTokenReflector.reflectColorRoles(DarkColorScheme) }
    private val typeStyleTokens by lazy {
        DesignTokenReflector.reflectTypeStyles(typography, sansFamily, DesignPreviewHtmlGenerator.SANS_DISPLAY_NAME)
    }
    private val cornerTokens by lazy { DesignTokenReflector.reflectCornerRoles(DocunoteShapes) }

    private val generatedHtml by lazy {
        DesignPreviewHtmlGenerator.generate(
            lightColors = lightColorTokens,
            darkColors = darkColorTokens,
            typeStyles = typeStyleTokens,
            corners = cornerTokens,
            fontAssets = DesignPreviewFontEmbed.loadSubsetFonts()
        )
    }

    @Test
    fun `토큰 갤러리 HTML 을 docs design-preview index html 에 생성한다`() {
        val outputDir = File(DesignPreviewFontEmbed.findRepoRoot(), "docs/design-preview")
        outputDir.mkdirs()
        val outputFile = File(outputDir, "index.html")
        outputFile.writeText(generatedHtml, Charsets.UTF_8)

        // 내용 검증은 G-emit/G-html 게이트가 담당한다 — 여기서는 산출 파일이 실제로
        // 기록되었다는 최소 불변식만 확인한다(방금 쓴 문자열 되읽기 동어반복 대조 금지).
        assertThat(outputFile.exists()).isTrue()
        assertThat(outputFile.length()).isGreaterThan(0L)
    }

    // ========== G-emit: 색 역할 전수 대조 ==========

    @Test
    fun `G-emit Light 색 역할 CSS 변수 집합이 반사된 역할 집합과 일치한다`() {
        val reflectedRoles = lightColorTokens.map { it.cssVarSuffix }.toSet()
        val emittedRoles = extractColorVarSuffixes(generatedHtml, stageSelector = ".stage--light")

        assertThat(emittedRoles).isEqualTo(reflectedRoles)
    }

    @Test
    fun `G-emit Dark 색 역할 CSS 변수 집합이 반사된 역할 집합과 일치한다`() {
        val reflectedRoles = darkColorTokens.map { it.cssVarSuffix }.toSet()
        val emittedRoles = extractColorVarSuffixes(generatedHtml, stageSelector = ".stage--dark")

        assertThat(emittedRoles).isEqualTo(reflectedRoles)
    }

    @Test
    fun `G-emit 대표 색 역할 값이 반사값과 emit hex 로 동일하다`() {
        val representativeRoles = listOf("primary", "inverseSurface", "surfaceContainerHighest")

        for (roleName in representativeRoles) {
            val lightExpected = lightColorTokens.single { it.roleName == roleName }
            val darkExpected = darkColorTokens.single { it.roleName == roleName }

            assertThat(extractColorValue(generatedHtml, ".stage--light", lightExpected.cssVarSuffix))
                .isEqualTo(lightExpected.cssHex)
            assertThat(extractColorValue(generatedHtml, ".stage--dark", darkExpected.cssVarSuffix))
                .isEqualTo(darkExpected.cssHex)
        }
    }

    // ========== G-emit: 타이포그래피 스타일 전수 대조 ==========

    @Test
    fun `G-emit 타이포그래피 CSS 변수 스타일 집합이 반사된 스타일 집합과 일치한다`() {
        val reflectedStyles = typeStyleTokens.map { it.cssVarSuffix }.toSet()
        val emittedStyles = extractTypeStyleSuffixes(generatedHtml)

        assertThat(emittedStyles).isEqualTo(reflectedStyles)
    }

    @Test
    fun `G-emit 대표 타이포그래피 스타일 값이 반사값과 emit 수치로 동일하다`() {
        val representativeStyles = listOf("bodyLarge", "titleMedium", "labelSmall")

        for (styleName in representativeStyles) {
            val expected = typeStyleTokens.single { it.styleName == styleName }
            val suffix = expected.cssVarSuffix

            assertThat(extractCssVarNumeric(generatedHtml, "--md-sys-typescale-$suffix-size"))
                .isWithin(0.01).of(expected.sizePx)
            assertThat(extractCssVarNumeric(generatedHtml, "--md-sys-typescale-$suffix-line-height"))
                .isWithin(0.01).of(expected.lineHeightPx)
            assertThat(extractCssVarNumeric(generatedHtml, "--md-sys-typescale-$suffix-tracking"))
                .isWithin(0.0001).of(expected.trackingEm)
            assertThat(extractCssVarInt(generatedHtml, "--md-sys-typescale-$suffix-weight"))
                .isEqualTo(expected.weight)
            // 폰트 패밀리 emit 게이트 — Typography 의 SANS 주입이 회귀하면 reflector 가
            // 조용히 system-ui 로 폴백하므로, 산출물 차원에서 RED 로 포착한다(defense-in-depth).
            assertThat(extractCssVarQuoted(generatedHtml, "--md-sys-typescale-$suffix-font"))
                .isEqualTo(DesignPreviewHtmlGenerator.SANS_DISPLAY_NAME)
        }
    }

    // ========== G-emit: corner 역할 전수 대조 ==========

    @Test
    fun `G-emit corner CSS 변수 역할 집합이 반사된 역할 집합과 일치하고 값도 전수 동일하다`() {
        val reflectedRoles = cornerTokens.map { it.cssVarSuffix }.toSet()
        val emittedRoles = extractShapeVarSuffixes(generatedHtml)

        assertThat(emittedRoles).isEqualTo(reflectedRoles)

        for (corner in cornerTokens) {
            assertThat(extractCssVarNumeric(generatedHtml, "--md-sys-shape-corner-${corner.cssVarSuffix}"))
                .isWithin(0.01).of(corner.px)
        }
    }

    // ========== G-html: Preview 규약 조항 리터럴 강제 ==========

    @Test
    fun `G-html 고정 px 프레임 치수가 Contract 확정 배율로 emit 된다`() {
        val expectedWidth = "%.2f".format(Locale.ROOT, DesignPreviewProfile.FRAME_WIDTH_PX) + "px"
        val expectedHeight = "%.2f".format(Locale.ROOT, DesignPreviewProfile.FRAME_HEIGHT_PX) + "px"

        assertThat(generatedHtml).contains("width: $expectedWidth")
        assertThat(generatedHtml).contains("height: $expectedHeight")
        // 독립 리터럴 대조 — Profile 상수 오타 시 파생 기대값과 emit 이 동시 오염되는
        // 약한 replica 성격을 보강한다(1691dp × 1.75 / 1056dp × 1.75 손계산 값).
        assertThat(generatedHtml).contains("width: 2959.25px")
        assertThat(generatedHtml).contains("height: 1848.00px")
    }

    @Test
    fun `G-html 미디어쿼리 반응형이 부재한다`() {
        assertThat(generatedHtml).doesNotContain("@media")
    }

    @Test
    fun `G-html reflow 유발 스크립트가 전혀 없다`() {
        assertThat(generatedHtml.lowercase()).doesNotContain("<script")
    }

    @Test
    fun `G-html GENERATED 배너가 리터럴로 존재한다`() {
        assertThat(generatedHtml).contains("GENERATED — do not edit by hand")
    }

    @Test
    fun `G-html C6 결정용 판정용 경계 배너가 리터럴로 존재한다`() {
        assertThat(generatedHtml).contains("프리뷰 — 최종 판정은 실기기")
    }

    // ========== H1: Locale 독립성 ==========

    @Test
    fun `H1 Locale 강제 하에서도 emit 이 period 소수점으로 결정론적이다`() {
        val originalLocale = Locale.getDefault()
        val html: String
        try {
            Locale.setDefault(Locale.GERMANY)
            html = DesignPreviewHtmlGenerator.generate(
                lightColors = lightColorTokens,
                darkColors = darkColorTokens,
                typeStyles = typeStyleTokens,
                corners = cornerTokens,
                fontAssets = DesignPreviewFontEmbed.loadSubsetFonts()
            )
        } finally {
            Locale.setDefault(originalLocale)
        }

        // comma-decimal 일반형 매치 — 소수 자릿수 무관(px 는 2자리·em 은 4자리 모두 매치).
        // 이 단언을 선두에 두면 실패 시 매치 목록에 px·em 양 경로 오염이 한 번에 드러난다.
        assertThat(Regex("""\d,\d+(px|em)""").findAll(html).toList()).isEmpty()
        // px 경로 양성 pin
        assertThat(html).contains("width: 2959.25px")
        // em 경로 양성 pin — px 만 고정하고 em 이 Locale.ROOT 를 놓친 회귀도 이 단언이 RED 로 포착한다.
        assertThat(html).contains("--md-sys-typescale-body-large-tracking: 0.0313em")
    }

    // ========== oracle 헬퍼 (실 산출물 텍스트 파싱 — replica 아님) ==========

    private fun extractColorVarSuffixes(html: String, stageSelector: String): Set<String> {
        val blockRegex = Regex(Regex.escape(stageSelector) + """\s*\{([^}]*)}""")
        val block = blockRegex.find(html)?.groupValues?.get(1)
            ?: error("$stageSelector CSS 블록을 찾지 못했다")
        return Regex("""--md-sys-color-([a-z0-9-]+):""").findAll(block)
            .map { it.groupValues[1] }
            .toSet()
    }

    private fun extractColorValue(html: String, stageSelector: String, suffix: String): String {
        val blockRegex = Regex(Regex.escape(stageSelector) + """\s*\{([^}]*)}""")
        val block = blockRegex.find(html)?.groupValues?.get(1)
            ?: error("$stageSelector CSS 블록을 찾지 못했다")
        val valueRegex = Regex("""--md-sys-color-${Regex.escape(suffix)}:\s*(#[0-9A-Fa-f]{6});""")
        return valueRegex.find(block)?.groupValues?.get(1)
            ?: error("--md-sys-color-$suffix 값을 $stageSelector 블록에서 찾지 못했다")
    }

    private fun extractTypeStyleSuffixes(html: String): Set<String> =
        Regex("""--md-sys-typescale-([a-z0-9-]+)-(?:font|weight|size|line-height|tracking):""")
            .findAll(html)
            .map { it.groupValues[1] }
            .toSet()

    private fun extractShapeVarSuffixes(html: String): Set<String> =
        Regex("""--md-sys-shape-corner-([a-z0-9-]+):""")
            .findAll(html)
            .map { it.groupValues[1] }
            .toSet()

    private fun extractCssVarNumeric(html: String, varName: String): Double {
        val regex = Regex(Regex.escape(varName) + """:\s*(-?[0-9.]+)(?:px|em);""")
        val raw = regex.find(html)?.groupValues?.get(1)
            ?: error("$varName 값을 찾지 못했다")
        return raw.toDouble()
    }

    private fun extractCssVarInt(html: String, varName: String): Int {
        val regex = Regex(Regex.escape(varName) + """:\s*(-?[0-9]+);""")
        val raw = regex.find(html)?.groupValues?.get(1)
            ?: error("$varName 값을 찾지 못했다")
        return raw.toInt()
    }

    private fun extractCssVarQuoted(html: String, varName: String): String {
        val regex = Regex(Regex.escape(varName) + """:\s*'([^']+)';""")
        return regex.find(html)?.groupValues?.get(1)
            ?: error("$varName 값을 찾지 못했다")
    }
}
