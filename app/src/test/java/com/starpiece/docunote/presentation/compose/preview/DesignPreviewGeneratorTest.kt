package com.starpiece.docunote.presentation.compose.preview

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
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
    fun `토큰 갤러리 HTML 을 docs design-preview index html 에 생성한다 — 커밋본과 byte 동일`() {
        val outputDir = File(DesignPreviewFontEmbed.findRepoRoot(), "docs/design-preview")
        outputDir.mkdirs()
        val outputFile = File(outputDir, "index.html")

        // byte 결정론 round-trip pin — 생성기 변경 후 산출물 재생성·재커밋 누락(stale 산출물)을
        // 수동 규율이 아닌 자동 게이트로 차단한다(golden-file 규율). 기존 파일 내용을 쓰기 전에
        // 읽어 두고, 파일 갱신 후 SHA-256 으로 대조한다 — 생성기를 의도적으로 변경한 경우 이
        // 실행이 파일을 새 내용으로 이미 갱신했으므로, 재실행 + 산출물 커밋으로 GREEN 이 된다.
        // (방금 쓴 문자열 되읽기 동어반복이 아니다 — 대조 상대는 쓰기 전에 존재하던 커밋본이다.)
        val committedBytes = outputFile.takeIf { it.exists() }?.readBytes()
        outputFile.writeText(generatedHtml, Charsets.UTF_8)

        // `exists()`/`length() > 0` 단언은 여기 없다 — 방금 이 테스트 자신이 writeText 로 쓴
        // 파일에 대한 확인이라 항상 참인 vacuous 단언이었다(쓰기 실패는 writeText 자체가
        // 예외로 던진다). 아래 SHA-256 대조가 유일한 실 오라클이다(subset-chars.txt round-trip
        // pin 과 동일 처분).
        assertWithMessage(
            "커밋된 docs/design-preview/index.html 이 생성본과 byte 불일치(stale 산출물) — " +
                "이 실행이 파일을 생성본으로 갱신했으므로, 산출물 diff 를 확인·커밋한 뒤 재실행하라"
        ).that(committedBytes?.let { sha256Hex(it) })
            .isEqualTo(sha256Hex(generatedHtml.toByteArray(Charsets.UTF_8)))
    }

    /** [bytes] 의 SHA-256 hex — round-trip pin 대조를 파일 전문 diff 출력 없이 수행하기 위한 요약. */
    private fun sha256Hex(bytes: ByteArray): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    /**
     * 재생성 경로에 `.stage` 서브트리 문자 census 기계 수집 도구를 편입한다 — 커밋 산출물이
     * 실제로 쓰는 문자 전수를 [DesignPreviewSubsetCensus] 로 산출해 `pyftsubset --text-file`
     * 입력 형식으로 `docs/design-preview/fonts/subset-chars.txt` 에 emit 한다.
     * [DesignPreviewSubsetCmapCoverageGateTest] 가 같은 census 함수를 소비하므로 이원 구현이
     * 아니다 — 수기 라벨 목록은 두지 않고 이 기계 산출물이 서브셋 입력의 단일 원천이다.
     *
     * index.html 과 동일한 byte 결정론 round-trip pin — census 가 변했는데 이 파일이
     * 재생성·재커밋되지 않은 스테일 상태를 RED 로 잡는다.
     */
    @Test
    fun `stage 서브트리 문자 census 를 subset-chars txt 로 emit 한다 — 커밋본과 byte 동일`() {
        val charsText = DesignPreviewSubsetCensus.stageCharsText(generatedHtml)
        val outputFile = File(DesignPreviewFontEmbed.findRepoRoot(), "docs/design-preview/fonts/subset-chars.txt")

        val committedBytes = outputFile.takeIf { it.exists() }?.readBytes()
        outputFile.writeText(charsText, Charsets.UTF_8)

        assertWithMessage(
            "커밋된 docs/design-preview/fonts/subset-chars.txt 가 생성본과 byte 불일치(스테일 census) — " +
                "이 실행이 파일을 생성본으로 갱신했으므로, 산출물 diff 를 확인·커밋한 뒤 재실행하라"
        ).that(committedBytes?.let { sha256Hex(it) })
            .isEqualTo(sha256Hex(charsText.toByteArray(Charsets.UTF_8)))
    }

    /**
     * [DesignPreviewGeometryReference.ROLE_LINE_HEIGHT_SP] 손전사 리터럴 표의 drift 게이트 —
     * 등재된 전 역할의 sp 값이 반사 스냅샷([DesignTokenReflector] 가 실 `Typography.kt` 에서
     * 얻은 [TypeStyleToken.lineHeightSp])과 정확히 일치해야 한다. 참조 기하는 순수 JUnit
     * 배치라 반사 스냅샷을 직접 소비하지 못하므로, 이 게이트가 두 원천의 동등을 봉인한다 —
     * `Typography.kt` 변경 시 CSS emit 은 자동 추종하고 참조 표만 정체되는 무음 괴리를 RED 로
     * 만든다.
     */
    @Test
    fun `참조 기하 ROLE_LINE_HEIGHT_SP 손전사 표가 반사 typescale lineHeightSp 와 전 역할 일치한다`() {
        val reflectedBySuffix = typeStyleTokens.associateBy { it.cssVarSuffix }
        for ((role, sp) in DesignPreviewGeometryReference.ROLE_LINE_HEIGHT_SP) {
            val reflected = reflectedBySuffix[role]
                ?: error("ROLE_LINE_HEIGHT_SP 역할 '$role' 이 반사 typescale 에 없다 — 표 갱신 필요")
            assertWithMessage("역할 '$role' 의 손전사 line-height sp 가 반사 값과 다르다(drift)")
                .that(sp).isEqualTo(reflected.lineHeightSp)
        }
    }

    /**
     * [DesignPreviewGeometryReference.ROLE_FONT_SIZE_SP] 손전사 리터럴 표의 drift 게이트 —
     * [ROLE_LINE_HEIGHT_SP] 반사 대조 게이트와 동형으로, 자연 라인박스 모델의 신규 입력 축인
     * fontSize sp 표가 반사 스냅샷([TypeStyleToken.sizeSp])과 전 역할 일치해야 한다.
     * `Typography.kt` 의 `fontSize` 가 바뀌면 이 게이트가 참조 표의 정체를 RED 로 잡는다.
     */
    @Test
    fun `참조 기하 ROLE_FONT_SIZE_SP 손전사 표가 반사 typescale sizeSp 와 전 역할 일치한다`() {
        val reflectedBySuffix = typeStyleTokens.associateBy { it.cssVarSuffix }
        for ((role, sizeSp) in DesignPreviewGeometryReference.ROLE_FONT_SIZE_SP) {
            val reflected = reflectedBySuffix[role]
                ?: error("ROLE_FONT_SIZE_SP 역할 '$role' 이 반사 typescale 에 없다 — 표 갱신 필요")
            assertWithMessage("역할 '$role' 의 손전사 fontSize sp 가 반사 값과 다르다(drift)")
                .that(sizeSp).isEqualTo(reflected.sizeSp)
        }
    }

    /**
     * [SwitchRowLineWrapOracle] 이 폭 산정에 쓰는 letterSpacing 손전사 리터럴의 drift 게이트 —
     * fontSize·line-height 축과 같은 강도로 tracking 축도 반사 스냅샷에 결속한다(그 축만 무가드로
     * 남으면 `Typography.kt` letterSpacing 변경이 오라클 폭 산정만 조용히 스테일하게 만든다).
     */
    @Test
    fun `해석 오라클 tracking 손전사가 반사 typescale letterSpacing 과 일치한다`() {
        val reflectedBySuffix = typeStyleTokens.associateBy { it.cssVarSuffix }
        val expected = mapOf(
            "body-medium" to SwitchRowLineWrapOracle.TITLE_TRACKING_SP,
            "body-small" to SwitchRowLineWrapOracle.SUBTITLE_TRACKING_SP
        )
        for ((role, trackingSp) in expected) {
            val reflected = reflectedBySuffix[role] ?: error("반사 typescale 에 역할 '$role' 이 없다")
            // 반사 스냅샷은 tracking 을 em(letterSpacing sp / fontSize sp)으로 보관한다 —
            // 되짚는 곱은 Compose 의 float32 sp 값을 거치므로 tolerance 는 float32 해상도다.
            assertWithMessage("역할 '$role' 의 손전사 letterSpacing sp 가 반사 값과 다르다(drift)")
                .that(trackingSp).isWithin(1e-6).of(reflected.trackingEm * reflected.sizeSp)
        }
        assertWithMessage("해석 오라클 슬롯 역할 집합이 결속 대상과 다르다 — 새 역할이 결속 밖으로 샌다")
            .that(SwitchRowLineWrapOracle.SLOTS.map { it.role }.toSet()).isEqualTo(expected.keys)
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
                .isWithin(0.01).of(
                    DesignPreviewProfile.spToPx(
                        expected.sizeSp,
                        DesignPreviewProfile.BASE_FONT_SCALE,
                        DesignPreviewProfile.BASE
                    )
                )
            assertThat(extractCssVarNumeric(generatedHtml, "--md-sys-typescale-$suffix-line-height"))
                .isWithin(0.01).of(
                    DesignPreviewProfile.BASE.dpToPx(
                        DesignPreviewGeometryReference.naturalLineBoxDp(
                            expected.sizeSp,
                            DesignPreviewProfile.BASE_FONT_SCALE
                        )
                    )
                )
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
                .isWithin(0.01).of(DesignPreviewProfile.BASE.dpToPx(corner.dp))
        }
    }

    // ========== G-html: Preview 규약 조항 리터럴 강제 ==========

    @Test
    fun `G-html 고정 px 프레임 치수가 Contract 확정 배율로 emit 된다`() {
        val expectedWidth = "%.2f".format(Locale.ROOT, DesignPreviewProfile.BASE.frameWidthPx) + "px"
        val expectedHeight = "%.2f".format(Locale.ROOT, DesignPreviewProfile.BASE.frameHeightPx) + "px"

        assertThat(generatedHtml).contains("width: $expectedWidth")
        assertThat(generatedHtml).contains("height: $expectedHeight")
        // 독립 리터럴 대조 — Profile 상수 오타 시 파생 기대값과 emit 이 동시 오염되는
        // 약한 replica 성격을 보강한다(1691dp × 1.75 / 1056dp × 1.75 손계산 값).
        assertThat(generatedHtml).contains("width: 2959.25px")
        assertThat(generatedHtml).contains("height: 1848.00px")

        // 프레임 pin 점별 5쌍 확장(손계산) — 밀도 세트별 `.viewer-chrome .stage--ds-{D}`
        // 오버라이드 블록의 width/height 리터럴. DS2 가 AppBar/Toolbar/패널 keystone 을 전담하는
        // 것과 달리, 이 테스트는 프레임 W/H 그 자체(순수 CSS 블록 값)만 다룬다.
        val framePins = mapOf(
            240 to ("2959.50px" to "1848.00px"),
            280 to ("2959.25px" to "1848.00px"),
            320 to ("2960.00px" to "1848.00px"),
            360 to ("2958.75px" to "1847.25px"),
            420 to ("2958.38px" to "1848.00px")
        )
        for ((dpi, expected) in framePins) {
            val (w, h) = expected
            assertThat(generatedHtml).contains(".viewer-chrome .stage--ds-$dpi {")
            assertThat(generatedHtml).contains("width: $w;")
            assertThat(generatedHtml).contains("height: $h;")
        }
    }

    @Test
    fun `V-7 미디어쿼리류 at-rule 반응형이 부재한다`() {
        assertThat(generatedHtml).doesNotContain("@media")
        // `@container`/`@supports`/`@import` 우회 사각까지 확장 봉인 — 미디어쿼리류 at-rule 계열
        // 전체가 반응형 회귀 통로다.
        assertThat(Regex("""@(media|container|supports|import)""").containsMatchIn(generatedHtml)).isFalse()
    }

    // ========== C7: 뷰어 레이어 구조 게이트 (V-1~V-6) ==========

    /**
     * 게이트 V-1 — 문서 말미 스크립트 블록이 정확히 2개다(증식·산개 차단) — 콘텐츠 소속
     * `geometry-engine` 블록과 뷰어 소속 `viewer-script` 블록(C7 ③ 2블록 확정).
     */
    @Test
    fun `V-1 문서 말미 스크립트 블록이 geometry-engine,viewer-script 2개로 폐쇄된다`() {
        val lower = generatedHtml.lowercase()
        assertThat(Regex("<script").findAll(lower).count()).isEqualTo(2)
        assertThat(Regex("</script>").findAll(lower).count()).isEqualTo(2)
        assertThat(generatedHtml).contains("<script id=\"geometry-engine\">")
        assertThat(generatedHtml).contains("<script id=\"viewer-script\">")
    }

    /** 게이트 V-2 — 뷰어 스크립트 블록(문서 말미 마지막 `<script`)이 전 스테이지 `</section>` 뒤에 위치한다. */
    @Test
    fun `V-2 스크립트 블록은 전 스테이지 뒤에 위치한다`() {
        assertThat(generatedHtml.lastIndexOf("<script")).isGreaterThan(generatedHtml.lastIndexOf("</section>"))
    }

    /** 뷰어 스크립트 블록(`id="viewer-script"`)의 텍스트만 추출한다 — V-3 스코프 좁히기용. */
    private fun extractViewerScriptText(html: String): String {
        val start = html.indexOf("<script id=\"viewer-script\">")
        check(start >= 0) { "viewer-script 블록 시작을 찾지 못했다" }
        val end = html.indexOf("</script>", start)
        check(end >= 0) { "viewer-script 블록 종료를 찾지 못했다" }
        return html.substring(start, end)
    }

    /**
     * 게이트 V-3 — 뷰어 스크립트 자신은 콘텐츠 DOM 접근 경로가 구조적으로 차단된다.
     *
     * 스코프는 `viewer-script` 블록 텍스트로 좁힌다 — `geometry-engine` 블록은 콘텐츠 소속이며
     * `apply()` 가 positional order-manifest 서수(`panelEl.children[ord]`)로 콘텐츠 DOM 을
     * 정당하게 재기입하므로, 이 게이트가
     * 원래 겨냥하는 "뷰어 스크립트가 콘텐츠 노드에 도달하지 못한다"는 불변식과 무관하다.
     *
     * 1차(allowlist): 뷰어 스크립트 블록 내 `id="..."` 값이 전건 `viewer-` 접두다. script 의
     * DOM 조회 API 는 `getElementById` 뿐이며(`querySelector`/`getElementsBy*`/`document.write`
     * 부재), `getElementById` 인자 리터럴도 전건 `viewer-` 접두다. `document.body` 참조는
     * 테마 마커 `classList` 형태만 존재한다. 유일한 콘텐츠 접점은 `DocunoteGeometryEngine.apply(f)`
     * 호출 자체(fs 토큰 전달)이며, 이는 콘텐츠 노드를 직접 조회·조작하는 것이 아니다.
     *
     * 2차(denylist, 회귀 tripwire): 스크립트가 고정 emit 리터럴(표면 유계)이므로 변이 API
     * 부재를 유계 목록으로 재확인한다 — adversarial 봉쇄가 아니라 회귀 차단이다.
     */
    @Test
    fun `V-3 뷰어 스크립트는 콘텐츠 DOM 접근 경로가 구조적으로 차단된다`() {
        val viewerScript = extractViewerScriptText(generatedHtml)

        // 문서 전역 id 폐쇄 — 콘텐츠 마크업에는 id 가 없다. 문서 전체의 id 값은 뷰어 소유
        // (`viewer-` 접두, viewer-script 포함)와 콘텐츠 소속 기하 엔진 블록의 자기 id
        // (`geometry-engine`) 두 계열로 완전 폐쇄된다 — 그 밖의 id 유입은 콘텐츠 마크업
        // 오염이므로 RED 다.
        val allIds = Regex("""id="([^"]+)"""").findAll(generatedHtml).map { it.groupValues[1] }.toList()
        assertThat(allIds).isNotEmpty()
        for (id in allIds) {
            assertWithMessage("문서 전역 id 폐쇄 위반 — 허용 계열(viewer-*, geometry-engine) 밖 id: $id")
                .that(id.startsWith("viewer-") || id == "geometry-engine").isTrue()
        }

        val idValues = Regex("""id="([^"]+)"""").findAll(viewerScript).map { it.groupValues[1] }.toList()
        assertThat(idValues).isNotEmpty()
        for (id in idValues) {
            assertThat(id).startsWith("viewer-")
        }

        assertThat(Regex("""querySelector|getElementsBy|document\.write""").containsMatchIn(viewerScript))
            .isFalse()

        val getElementByIdArgs = Regex("""getElementById\(\s*'([^']+)'\s*\)""").findAll(viewerScript)
            .map { it.groupValues[1] }
            .toList()
        assertThat(getElementByIdArgs).isNotEmpty()
        for (arg in getElementByIdArgs) {
            assertThat(arg).startsWith("viewer-")
        }

        assertThat(Regex("""document\.body(?!\.classList)""").containsMatchIn(viewerScript)).isFalse()

        val mutationApis = Regex(
            """(inner|outer)HTML|innerText|insertAdjacent|appendChild|removeChild|replaceChild|""" +
                """replaceChildren|replaceWith|insertBefore|createElement|createTextNode|cloneNode|""" +
                """textContent|nodeValue|setAttribute|\.append\(|\.prepend\(|\.before\(|\.after\(|""" +
                """\.remove\(\)"""
        )
        assertThat(mutationApis.findAll(viewerScript).map { it.value }.toList()).isEmpty()

        // geometry-engine 호출은 정확히 1건(f 토큰 전달)만 존재 — 그 이상의 콘텐츠 접점 없음.
        assertThat(Regex("""DocunoteGeometryEngine\.apply\(f\);""").findAll(viewerScript).count()).isEqualTo(1)
    }

    /**
     * 게이트 V-4 — 뷰어 `FRAME` 맵·`.viewer-scale` 밀도별 폭 오버라이드·배율 상한 1 clamp 가
     * fit·preset 두 분기 각각 독립 리터럴로 pin 된다.
     *
     * `Math.min([^)]*, 1)` 형 정규식은 fit 분기의 중첩 괄호를 매치하지 못해 preset clamp 만으로
     * GREEN 되는 false-green 을 낼 수 있어, 양 분기를 각각의 정확한 리터럴 문자열로 독립
     * 단언한다. `FRAME` 맵은 전체 선언문 리터럴(5개 밀도 점의 `[width, height]` 쌍)로 앵커한다 —
     * bare 수치(`1848`)는 chrome 콘텐츠의 `height:1848.00px` 에도 등장해 스크립트 상수가
     * 삭제되어도 GREEN 으로 남는 부분적 false-green 이 되기 때문이다.
     */
    @Test
    fun `V-4 뷰어 FRAME 맵과 배율 상한 1 clamp 가 fit·preset 양 분기 독립 리터럴로 존재한다`() {
        assertThat(generatedHtml).contains(
            "var FRAME = { '240': [2959.50, 1848.00], '280': [2959.25, 1848.00], " +
                "'320': [2960.00, 1848.00], '360': [2959.25, 1848.00], '420': [2959.25, 1848.00] };"
        )
        assertThat(generatedHtml).contains("var TOOLBAR_H = 112.00;")
        assertThat(generatedHtml).contains("/ frameH, 1)")
        assertThat(generatedHtml).contains("Math.min(zoom, 1)")
        assertThat(generatedHtml)
            .contains(".viewer-scale { transform-origin: 0 0; width: 2959.25px; }")

        val dsScaleWidths = mapOf(
            240 to "2959.50px",
            280 to "2959.25px",
            320 to "2960.00px",
            360 to "2959.25px",
            420 to "2959.25px"
        )
        for ((dpi, width) in dsScaleWidths) {
            assertThat(generatedHtml).contains("body.viewer-ds-$dpi .viewer-scale { width: $width; }")
        }
    }

    /**
     * 게이트 V-5 — 뷰어 CSS 마커 사이에서 `.stage` 선택자를 포함하는 규칙은 본문이 정확히
     * `display: none;` 뿐이다(콘텐츠 기하 개입 차단).
     */
    @Test
    fun `V-5 뷰어 CSS 의 stage 선택자 규칙은 display 전용이다`() {
        val begin = generatedHtml.indexOf("/* viewer-css:begin */")
        val end = generatedHtml.indexOf("/* viewer-css:end */")
        check(begin >= 0 && end > begin) { "뷰어 CSS 마커를 찾지 못했다" }
        val viewerCss = generatedHtml.substring(begin, end)

        val stageRules = Regex("""([^{}]*\.stage[^{}]*)\{([^}]*)}""").findAll(viewerCss).toList()
        assertThat(stageRules).isNotEmpty()
        for (rule in stageRules) {
            assertThat(rule.groupValues[2].trim()).isEqualTo("display: none;")
        }
    }

    /**
     * 게이트 V-5b — 뷰어 CSS 마커 내 규칙 중 셀렉터가 `.stage`/`.chrome-`/`.viewer-chrome` 를
     * 겨냥하거나 본문에 `--md-sys-` 선언을 포함하면 본문이 정확히 `display: none;` 뿐이다
     * (V-5 의 `.stage` 전용 앵커를 콘텐츠 계열 선택자·토큰 선언 전반으로 일반화한 기계 가드 —
     * `.viewer-scale`/`.viewer-btn` 등 뷰어 소유 셀렉터는 이 조건에 매치하지 않아 대상이 아니다).
     *
     * 현재 HEAD 는 이 조건을 위반하는 규칙이 emit 구조상 존재하지 않아(fs 오버라이드 블록은
     * 콘텐츠 CSS 영역에, ds `.viewer-scale` 규칙은 뷰어 소유 셀렉터로 배치) 회귀형 RED 를 관측할
     * 수 없다 — 자기검증형 게이트다. 위반 규칙(`.chrome-` 선택자에 `--md-sys-` 선언을 지닌 채
     * `display: none;` 이 아닌 본문)을 뷰어 CSS 에 임시 주입해 이 단언이 실제로 RED 를 내는지
     * 확인한 뒤 되돌렸다(이 파일에는 주입 흔적이 남지 않는다).
     */
    @Test
    fun `V-5b 뷰어 CSS 의 stage,chrome,md-sys 겨냥 규칙은 display 전용이다`() {
        val begin = generatedHtml.indexOf("/* viewer-css:begin */")
        val end = generatedHtml.indexOf("/* viewer-css:end */")
        check(begin >= 0 && end > begin) { "뷰어 CSS 마커를 찾지 못했다" }
        val viewerCss = generatedHtml.substring(begin, end)

        val allRules = Regex("""([^{}]+)\{([^}]*)}""").findAll(viewerCss).toList()
        assertThat(allRules).isNotEmpty()

        val targetedRules = allRules.filter { rule ->
            val selector = rule.groupValues[1]
            val body = rule.groupValues[2]
            selector.contains(".stage") ||
                selector.contains(".chrome-") ||
                selector.contains(".viewer-chrome") ||
                body.contains("--md-sys-")
        }
        assertThat(targetedRules).isNotEmpty()
        for (rule in targetedRules) {
            assertThat(rule.groupValues[2].trim()).isEqualTo("display: none;")
        }
    }

    /** 게이트 V-6 — 뷰어 툴바 마크업이 `transform` 래퍼(`.viewer-outer`)보다 문서상 앞선다. */
    @Test
    fun `V-6 뷰어 툴바가 transform 래퍼보다 문서상 앞선다`() {
        // CSS 규칙(`.viewer-outer { ... }`)은 `<head>` 안에 emit 되어 부분 문자열 "viewer-outer"
        // 가 본문보다 먼저 등장한다 — 순서 판정은 마크업 태그(`<div class="viewer-outer"`) 기준.
        val toolbarIndex = generatedHtml.indexOf("<div class=\"viewer-toolbar\">")
        val outerIndex = generatedHtml.indexOf("<div class=\"viewer-outer\"")
        check(toolbarIndex >= 0) { "viewer-toolbar 마크업을 찾지 못했다" }
        check(outerIndex >= 0) { "viewer-outer 마크업을 찾지 못했다" }
        assertThat(toolbarIndex).isLessThan(outerIndex)
    }

    /**
     * 게이트 V-8 — 뷰어 2행 선택기 버튼 22개(화면 그룹 4 + 탭 4 + 폰트 스케일 9 + 밀도 5)와
     * 라벨 4개(화면/탭/글꼴/밀도)의 정확한 id·초기 클래스·라벨이 존재한다. 초기 상태는
     * D31=A(전체 표시) + D58(기본점 280dpi·글꼴 100%) — 전체·100%·280 버튼만 active,
     * 탭 4버튼은 disabled 표시.
     */
    @Test
    fun `V-8 뷰어 2행 선택기 버튼 22개와 라벨 4개의 id·초기 클래스·라벨이 존재한다`() {
        assertThat(generatedHtml).contains("<span class=\"viewer-toolbar-label\">화면</span>")
        assertThat(generatedHtml).contains("<span class=\"viewer-toolbar-label\">탭</span>")
        assertThat(generatedHtml).contains("<span class=\"viewer-toolbar-label\">글꼴</span>")
        assertThat(generatedHtml).contains("<span class=\"viewer-toolbar-label\">밀도</span>")

        assertThat(generatedHtml)
            .contains("id=\"viewer-group-all\" class=\"viewer-btn viewer-btn--active\"")
        assertThat(generatedHtml).contains("id=\"viewer-group-toolbar\" class=\"viewer-btn\"")
        assertThat(generatedHtml).contains("id=\"viewer-group-library\" class=\"viewer-btn\"")
        assertThat(generatedHtml).contains("id=\"viewer-group-overlays\" class=\"viewer-btn\"")

        for (tab in listOf("home", "draw", "insert", "layout")) {
            assertThat(generatedHtml)
                .contains("id=\"viewer-tab-$tab\" class=\"viewer-btn viewer-btn--disabled\"")
        }

        val fsTokens = listOf(80, 90, 100, 108, 115, 130, 150, 170, 200)
        for (token in fsTokens) {
            val expectedClass = if (token == 100) "viewer-btn viewer-btn--active" else "viewer-btn"
            assertThat(generatedHtml).contains("id=\"viewer-fs-$token\" class=\"$expectedClass\">$token%</button>")
        }

        val dsTokens = listOf(240, 280, 320, 360, 420)
        for (token in dsTokens) {
            val expectedClass = if (token == 280) "viewer-btn viewer-btn--active" else "viewer-btn"
            assertThat(generatedHtml).contains("id=\"viewer-ds-$token\" class=\"$expectedClass\">$token</button>")
        }
    }

    /**
     * 게이트 V-9 — 화면 그룹·탭·밀도 은닉 규칙 38건이 정확한 리터럴로 존재하고, 뷰어 CSS 마커
     * 구간의 `.stage` 선택자 규칙 총수가 40(테마 2 + 그룹 6 + 탭 12 + 밀도 20)으로 폐쇄된다.
     * `:not(` 부정 선택자 부재(positive 기전 봉인)와 `.stage` 규칙 선택자 전건 `body.viewer-`
     * 접두(무JS 폴백 봉인 — 무조건부 은닉 규칙 금지)도 함께 확인한다.
     */
    @Test
    fun `V-9 은닉 규칙 38건이 존재하고 stage 규칙 family 가 40건으로 폐쇄된다`() {
        val groups = listOf("toolbar", "library", "overlays")
        for (selected in groups) {
            for (other in groups.filter { it != selected }) {
                assertThat(generatedHtml).contains(
                    "body.viewer-group-$selected .viewer-chrome .stage--group-$other { display: none; }"
                )
            }
        }

        val tabs = listOf("home", "draw", "insert", "layout")
        for (selected in tabs) {
            for (other in tabs.filter { it != selected }) {
                assertThat(generatedHtml).contains(
                    "body.viewer-tab-$selected .viewer-chrome .stage--tab-$other { display: none; }"
                )
            }
        }

        val densities = listOf(240, 280, 320, 360, 420)
        for (selected in densities) {
            for (other in densities.filter { it != selected }) {
                assertThat(generatedHtml).contains(
                    "body.viewer-ds-$selected .viewer-chrome .stage--ds-$other { display: none; }"
                )
            }
        }

        val begin = generatedHtml.indexOf("/* viewer-css:begin */")
        val end = generatedHtml.indexOf("/* viewer-css:end */")
        check(begin >= 0 && end > begin) { "뷰어 CSS 마커를 찾지 못했다" }
        val viewerCss = generatedHtml.substring(begin, end)

        val stageRules = Regex("""([^{}]*\.stage[^{}]*)\{([^}]*)}""").findAll(viewerCss).toList()
        assertThat(stageRules).hasSize(40)
        for (rule in stageRules) {
            assertThat(rule.groupValues[1]).doesNotContain(":not(")
            assertThat(rule.groupValues[1].trim()).startsWith("body.viewer-")
        }
    }

    // ========== F1: 타이포 행높이 국소·체인 게이트 (D11/D12/D13) ==========

    /**
     * 게이트 F-1 — 각 행 트랙이 해당 스타일의 line-height 를 수용하는지 확인한다.
     *
     * 이중 형식 파싱(`grid-template-rows` 리스트 우선, 부재 시 `grid-auto-rows` 단일값을 전
     * 행 균일 적용으로 해석)이 guard-first 를 성립시킨다 — 교정 전 산출물은 `grid-auto-rows`
     * 단일값(52px)이 전 행에 균일 적용되어 `display*`/`headline*` 6개 스타일에서 RED 를 낸다.
     *
     * post-fix 항진 한계: 교정 후 트랙 값 자체가 `max(52, lineHeightPx)` 로 동일 reflector
     * 값에서 파생되므로 이 단언은 항진이 된다 — 보호력은 pre-fix RED 관측과 "트랙 공식이
     * 상수/축소형으로 회귀"하는 것의 차단에 한정된다. 실질 회귀 방어는 게이트 F-2 의
     * 독립 리터럴 앵커가 담당한다.
     */
    @Test
    fun `G-html 타이포 각 행 트랙이 해당 스타일 자연 라인박스를 수용한다`() {
        val rowCount = typeStyleTokens.size + 1
        val rowHeights = extractTypeTableRowHeights(generatedHtml, rowCount)
        val styleOrder = extractTypeTableRowStyleOrder(generatedHtml)

        assertThat(styleOrder).isEqualTo(typeStyleTokens.map { it.cssVarSuffix })

        for ((index, suffix) in styleOrder.withIndex()) {
            val expected = typeStyleTokens.single { it.cssVarSuffix == suffix }
            val assignedHeight = rowHeights[index + 1] // 인덱스 0 = 헤더 행
            val naturalLineBoxPx = DesignPreviewProfile.BASE.dpToPx(
                DesignPreviewGeometryReference.naturalLineBoxDp(
                    expected.sizeSp,
                    DesignPreviewProfile.BASE_FONT_SCALE
                )
            )
            // 파싱된 트랙 높이는 CSS 2자리 반올림 표기라 원시 자연 라인박스 값보다 최대
            // 0.005px 작을 수 있다(formatPx 반올림) — 그 여유만 흡수한다.
            assertThat(assignedHeight).isAtLeast(naturalLineBoxPx - 0.005)
        }
    }

    /**
     * 게이트 F-2 — 섹션 체인이 갤러리 프레임(콘텐츠 유래)에 수용되는지, 독립 리터럴 앵커로
     * 확인한다.
     *
     * 토큰 갤러리(`stage--light`)는 도형 섹션 종단까지의 실제 콘텐츠 높이에 여백
     * ([DesignPreviewHtmlGenerator] `GALLERY_BOTTOM_PAD` 손계산 11.00px)을 더한 값을 인라인
     * height 로 갖는다 — chrome 스테이지가 쓰는 물리 고정 프레임과는 별개다(갤러리는 실기기
     * 대응물이 없는 토큰 카탈로그). 체인 부등식 자체는 산출물 수치끼리의 대조라 동어반복이지만
     * (회귀 가드 목적), 하단 앵커 3건은 실 산출물이 아닌 손계산 리터럴이다:
     * - `typographyTop == 664.00` = 80(HEADER_HEIGHT) + 34(SECTION_GAP) +
     *   6×(80+6)(colorsHeight) + 34(SECTION_GAP) — 색상 그리드 아래 위치는 타이포 스타일과
     *   무관해 자연 라인박스 전환의 영향을 받지 않는다.
     * - `shapeRowTop == 1784.30` = 664 + 52(헤더) + (8×52(자연 라인박스가 52dp 클램프 하한에
     *   못 미치는 8 스타일) + 144.44+114.03+91.22+81.09+70.95+60.82+55.75(52 를 넘는 7 스타일
     *   자연 라인박스 실측 합)) + 34
     * - `galleryFrameHeightPx == 1945.30` = shapeRowTop + 150.00(SHAPE_CELL_HEIGHT) +
     *   11.00(GALLERY_BOTTOM_PAD) — `stage--light` 섹션의 인라인 height 와 문자열 등호.
     */
    @Test
    fun `G-html 섹션 체인이 갤러리 프레임(콘텐츠 유래)에 수용된다 — 독립 리터럴 앵커`() {
        val rowCount = typeStyleTokens.size + 1
        val rowHeights = extractTypeTableRowHeights(generatedHtml, rowCount)
        val typographyTop = extractInlineTopPx(generatedHtml, "type-table")
        val shapeRowTop = extractInlineTopPx(generatedHtml, "shape-row")
        val typographyHeight = rowHeights.sum()
        val galleryFrameHeightPx = extractStageHeightPx(generatedHtml, "stage--light")

        // 체인 부등식 — 산출물끼리의 상호 정합(회귀 가드). 파싱된 각 행 높이는 CSS 2자리
        // 반올림 표기라, 그 합을 그대로 더하면 이진 부동소수 표현 오차(마지막 자리 ulp)가
        // 누적될 수 있다 — 비교 전 formatPx 와 같은 2자리 반올림으로 흡수한다(D105 곱 순서
        // SSoT 와 동일 취지).
        assertThat(roundPx(typographyTop + typographyHeight + 34.00)).isAtMost(roundPx(shapeRowTop))
        assertThat(roundPx(shapeRowTop + 150.00 + 11.00)).isEqualTo(roundPx(galleryFrameHeightPx))
        assertThat(roundPx(shapeRowTop + 150.00)).isAtMost(roundPx(galleryFrameHeightPx))

        // 독립 리터럴 앵커 — 손계산 (intra-derivation 아님)
        assertThat(typographyTop).isEqualTo(664.00)
        assertThat(shapeRowTop).isEqualTo(1784.30)
        assertThat(galleryFrameHeightPx).isEqualTo(1945.30)
    }

    @Test
    fun `F1 SAMPLE_TEXT 리터럴이 예산 산술 전제와 동일하다`() {
        // 세로 봉쇄·가로 적합 산술 보증은 이 한글 전용 샘플에 결부된다 — 값이 바뀌면
        // 이 pin 이 RED 로 재검을 강제한다(DesignPreviewHtmlGenerator.SAMPLE_TEXT KDoc 참조).
        assertThat(generatedHtml).contains("다람쥐 헌 쳇바퀴에 타고파")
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
        // 신 리터럴 pin — 360dpi ds 스코프 블록은 절삭 유래 서브픽셀 프레임 높이(1847.25px)를
        // emit 한다. 위 두 pin 은 밀도 파라메트릭화 이전부터 존재하던 값이라 이 새
        // emit 경로(ds 스코프 루프)의 Locale 안전성은 별도로 확인해야 한다.
        assertThat(html).contains("height: 1847.25px;")
    }

    // ========== oracle 헬퍼 (실 산출물 텍스트 파싱 — replica 아님) ==========

    /**
     * `.stage--light`/`.stage--dark` CSS 블록을 파싱하기 위한 행-앵커 블록 정규식.
     *
     * 뷰어 CSS 의 테마 표시 규칙(`body.viewer-theme-light .viewer-chrome .stage--dark { ... }`)은
     * 선택자 부분 문자열로 `.stage--dark {` 를 포함하지만 행 시작이 `body.viewer-theme-*` 라
     * `(?m)^` 앵커와 비매치한다 — 변수 값 블록(`appendLine(".stage--light {")` 로 행 시작에
     * emit) 만 매치해 첫-매치 파싱 오염을 이중 방어한다(V-5·emit 순서와 별개의 방어선).
     */
    private fun stageBlockRegex(stageSelector: String): Regex =
        Regex("""(?m)^""" + Regex.escape(stageSelector) + """\s*\{([^}]*)}""")

    private fun extractColorVarSuffixes(html: String, stageSelector: String): Set<String> {
        val block = stageBlockRegex(stageSelector).find(html)?.groupValues?.get(1)
            ?: error("$stageSelector CSS 블록을 찾지 못했다")
        return Regex("""--md-sys-color-([a-z0-9-]+):""").findAll(block)
            .map { it.groupValues[1] }
            .toSet()
    }

    private fun extractColorValue(html: String, stageSelector: String, suffix: String): String {
        val block = stageBlockRegex(stageSelector).find(html)?.groupValues?.get(1)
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

    /**
     * `.type-table` 의 행 트랙 모델을 산출물 CSS 텍스트에서 파싱한다.
     *
     * 이중 형식: `grid-template-rows: (px 리스트);` 가 존재하면 리스트를 그대로 파싱하고,
     * 부재 시(교정 전 산출물) `grid-auto-rows: (px 단일값);` 을 전체 [rowCount] 행에
     * 균일 적용한 것으로 해석한다 — 두 형식을 모두 이해해야 guard-first RED 관측이 성립한다.
     */
    private fun extractTypeTableRowHeights(html: String, rowCount: Int): List<Double> {
        val cssBlock = Regex("""\.type-table\s*\{([^}]*)}""").find(html)?.groupValues?.get(1)
            ?: error(".type-table CSS 블록을 찾지 못했다")

        val templateRows = Regex("""grid-template-rows:\s*([^;]+);""").find(cssBlock)
        if (templateRows != null) {
            val values = Regex("""([0-9.]+)px""").findAll(templateRows.groupValues[1])
                .map { it.groupValues[1].toDouble() }
                .toList()
            check(values.size == rowCount) {
                "grid-template-rows 값 개수(${values.size})가 예상 행 수($rowCount)와 다르다"
            }
            return values
        }

        val autoRows = Regex("""grid-auto-rows:\s*([0-9.]+)px;""").find(cssBlock)
            ?: error(".type-table 에 grid-template-rows 도 grid-auto-rows 도 없다")
        val uniformHeight = autoRows.groupValues[1].toDouble()
        return List(rowCount) { uniformHeight }
    }

    /**
     * light 스테이지 `.type-table` 첫 열(스타일명) 셀의 등장 순서를 파싱한다.
     *
     * 행 순서를 하드코딩하지 않고 실 마크업 등장 순서에서 도출한다 — 각 스타일 행은
     * `class="type-cell"`(속성 추가 없는 형태)로 5칸(스타일명·크기·행간·자간·굵기)을 emit
     * 하므로, 5칸 주기의 첫 칸이 스타일명이다(라이브 샘플 칸은 `style=` 속성이 붙어
     * 이 정확 일치 클래스 매치에서 자연 제외된다).
     */
    private fun extractTypeTableRowStyleOrder(html: String): List<String> {
        val start = html.indexOf("<div class=\"type-table\"")
        check(start >= 0) { "type-table 블록을 찾지 못했다" }
        val end = html.indexOf("<div class=\"shape-row\"", start)
        check(end >= 0) { "shape-row 블록을 찾지 못했다" }
        val block = html.substring(start, end)

        val plainCellValues = Regex("""<div class="type-cell">([^<]+)</div>""").findAll(block)
            .map { it.groupValues[1] }
            .toList()
        return plainCellValues.filterIndexed { index, _ -> index % 5 == 0 }
    }

    /** [x] 를 formatPx 와 동일한 2자리 반올림으로 흡수한다(부동소수 합산 오차 흡수용). */
    private fun roundPx(x: Double): Double = Math.round(x * 100.0) / 100.0

    /** `<div class="$divClass" style="top: (X)px;">` 형태의 인라인 top 오프셋을 파싱한다. */
    private fun extractInlineTopPx(html: String, divClass: String): Double {
        val regex = Regex("""<div class="${Regex.escape(divClass)}" style="top:\s*([0-9.]+)px;""")
        val raw = regex.find(html)?.groupValues?.get(1)
            ?: error("$divClass 의 top 을 찾지 못했다")
        return raw.toDouble()
    }

    /**
     * `<section class="stage $stageClass" style="...height: (X)px;">` 형태의 인라인 height 를
     * 파싱한다 — 갤러리 스테이지(콘텐츠 유래 프레임 높이)의 인라인 오버라이드 값 확인용.
     */
    private fun extractStageHeightPx(html: String, stageClass: String): Double {
        val regex = Regex(
            """<section class="stage ${Regex.escape(stageClass)}" style="[^"]*height:\s*([0-9.]+)px;"""
        )
        val raw = regex.find(html)?.groupValues?.get(1)
            ?: error("$stageClass 섹션의 인라인 height 를 찾지 못했다")
        return raw.toDouble()
    }
}
