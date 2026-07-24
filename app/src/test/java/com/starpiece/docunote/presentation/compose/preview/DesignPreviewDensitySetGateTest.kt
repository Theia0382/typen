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

/**
 * 밀도 5세트(§3.3) emit 의 구조적 폐쇄·점별 keystone 기하·emit 순서를 산출물 전수에서
 * 검증한다 — [DesignPreviewContainmentGateTest] 가 containment(포함 관계)를 다루는 것과
 * 달리, 이 파일은 "세트 자체가 존재·폐쇄하는가"(DS1) · "점별 수치가 손계산과 일치하는가"(DS2) ·
 * "emit 순서가 O-1 규약을 지키는가" 를 전담한다(SRP — 신설 게이트는 신 파일, 기존 게이트 파일은
 * 무개정 유지).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DesignPreviewDensitySetGateTest : BaseTest() {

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

    // ===== DS1: ds 세트 존재·폐쇄 =====

    @Test
    fun `DS1 밀도 세트별 stage--ds 섹션 수가 각 24개·총 122개로 폐쇄된다`() {
        for (profile in DesignPreviewProfile.DISPLAY_PROFILES) {
            // 각 chrome 섹션의 class 목록 맨 끝 토큰이 `stage--ds-{D}` 다(stagePair emit 순서 —
            // 공백 다음 토큰, 닫는 따옴표 직전) — 부분 문자열 오매치(예: ds-24 가 ds-240 에
            // 매치) 방지를 위해 토큰 경계(공백·따옴표)를 명시한다.
            val marker = " stage--ds-${profile.densityDpi}\""
            val count = Regex(Regex.escape(marker)).findAll(generatedHtml).count()
            assertThat(count).isEqualTo(24)
        }

        val totalSections = Regex("""<section class="stage""").findAll(generatedHtml).count()
        assertThat(totalSections).isEqualTo(122)
    }

    // ===== DS2: 점별 keystone 기하 =====

    /** 밀도 하나의 keystone px 리터럴 — §1.2 표 손계산(생성기 상수 재유도 금지). */
    private data class DensityKeystone(
        val densityDpi: Int,
        val frameWidthPx: String,
        val frameHeightPx: String,
        val appbarWidthPx: String,
        val toolbarLeftPx: String,
        val panelTopPx: String,
        val panelHeightPx: String
    )

    private val DENSITY_KEYSTONE_TABLE = listOf(
        DensityKeystone(240, "2959.50px", "1848.00px", "2959.50px", "2599.50px", "96.00px", "1752.00px"),
        DensityKeystone(280, "2959.25px", "1848.00px", "2959.25px", "2539.25px", "112.00px", "1736.00px"),
        DensityKeystone(320, "2960.00px", "1848.00px", "2960.00px", "2480.00px", "128.00px", "1720.00px"),
        DensityKeystone(360, "2958.75px", "1847.25px", "2958.75px", "2418.75px", "144.00px", "1703.25px"),
        DensityKeystone(420, "2958.38px", "1848.00px", "2958.38px", "2328.38px", "168.00px", "1680.00px")
    )

    @Test
    fun `DS2 각 ds 세트의 프레임·AppBar·Toolbar left·Editor 패널 top,height px 리터럴이 §1_2 표 손계산과 일치한다`() {
        for (k in DENSITY_KEYSTONE_TABLE) {
            // 프레임 블록(§3.3 오버라이드) — .viewer-chrome .stage--ds-{D} { width: ...; height: ...; }
            val frameBlock = Regex(
                """(?m)^\.viewer-chrome \.stage--ds-${k.densityDpi} \{([^}]*)}"""
            ).find(generatedHtml)?.groupValues?.get(1)
                ?: error("ds-${k.densityDpi} 프레임 블록을 찾지 못했다")
            assertThat(frameBlock).contains("width: ${k.frameWidthPx};")
            assertThat(frameBlock).contains("height: ${k.frameHeightPx};")

            // AppBar 폭(inline, editorAppBar/libraryAppBar 공유 산식) — 프레임 폭과 값은 같지만
            // 별도 emit 지점(inline style)이라 독립 검증 대상이다.
            assertThat(generatedHtml).contains("width:${k.appbarWidthPx};")
            // Toolbar 패널 left(inline) — 논리 폭 − 240dp 를 이 밀도 배율로 환산한 값.
            assertThat(generatedHtml).contains("left:${k.toolbarLeftPx};")
            // Editor 3패널 top(inline) — AppBar 밴드 높이(64dp)의 이 밀도 배율 환산값.
            assertThat(generatedHtml).contains("top:${k.panelTopPx};")
            // Editor 3패널 height(inline) — 전고 − AppBar 밴드의 이 밀도 배율 환산값.
            assertThat(generatedHtml).contains("height:${k.panelHeightPx};")
        }
    }

    // ===== DS3: Library Adaptive 열 수 산식(D62) 점별 카드 기하 =====

    /**
     * 밀도 하나의 Library 카드 3장(index 0~2) 기하 px 리터럴 — §4 표 손계산(생성기 상수
     * 재유도 금지). `cardWidthDp`/`cols` 는 Compose `GridCells.Adaptive(minSize = 160.dp)` +
     * `contentPadding(12.dp)` + `spacedBy(12.dp)`(`LibraryScreen.kt:430-436`) 의 정수 나눗셈
     * 열 수 결정을 손으로 재현한 산식이다 — **이 pin 은 그 산식의 replica 등급이며, 산식
     * 자체의 정당성(실제로 열 수가 이렇게 나오는가)은 [LibraryAdaptiveColumnRealNodeTest]
     * (DS4, 실 `LazyVerticalGrid` 노드 대조)가 전담한다.**
     */
    private data class LibraryCardGeometry(
        val densityDpi: Int,
        val leftPx: String,
        val topPx: String,
        val widthPx: String,
        val heightPx: String
    )

    private val LIBRARY_CARD_TABLE = listOf(
        // 240dpi — cols=11, cardWidthDp=166.2727... → 249.41px(×1.5)
        LibraryCardGeometry(240, "18.00px", "114.00px", "249.41px", "349.17px"),
        LibraryCardGeometry(240, "285.41px", "114.00px", "249.41px", "349.17px"),
        LibraryCardGeometry(240, "552.82px", "114.00px", "249.41px", "349.17px"),
        // 280dpi(기본점) — cols=9, cardWidthDp=174.5556... → 305.47px(×1.75, UDQ-7=A 전 밀도
        // 일괄 — 기본점도 260dp 고정 손배치가 아니라 이 산식의 한 점).
        LibraryCardGeometry(280, "21.00px", "133.00px", "305.47px", "427.66px"),
        LibraryCardGeometry(280, "347.47px", "133.00px", "305.47px", "427.66px"),
        LibraryCardGeometry(280, "673.94px", "133.00px", "305.47px", "427.66px"),
        // 320dpi — cols=8, cardWidthDp=171.5 → 343.00px(×2.0, 정수 배율이라 소수점 없음)
        LibraryCardGeometry(320, "24.00px", "152.00px", "343.00px", "480.20px"),
        LibraryCardGeometry(320, "391.00px", "152.00px", "343.00px", "480.20px"),
        LibraryCardGeometry(320, "758.00px", "152.00px", "343.00px", "480.20px"),
        // 360dpi — cols=7, cardWidthDp=174.142857... → 391.82px(×2.25)
        LibraryCardGeometry(360, "27.00px", "171.00px", "391.82px", "548.55px"),
        LibraryCardGeometry(360, "445.82px", "171.00px", "391.82px", "548.55px"),
        LibraryCardGeometry(360, "864.64px", "171.00px", "391.82px", "548.55px"),
        // 420dpi — cols=6, cardWidthDp=173.833333... → 456.31px(×2.625)
        LibraryCardGeometry(420, "31.50px", "199.50px", "456.31px", "638.84px"),
        LibraryCardGeometry(420, "519.31px", "199.50px", "456.31px", "638.84px"),
        LibraryCardGeometry(420, "1007.13px", "199.50px", "456.31px", "638.84px")
    )

    @Test
    fun `DS3 각 ds 의 Library 카드 3장 left,top,width,height px 리터럴이 D62 열 수 산식 손계산과 일치한다`() {
        for (g in LIBRARY_CARD_TABLE) {
            val expected = "class=\"chrome-card\" style=\"left:${g.leftPx}; top:${g.topPx}; " +
                "width:${g.widthPx}; height:${g.heightPx};\""
            assertWithMessage(
                "DS3 — ${g.densityDpi}dpi Library 카드(left=${g.leftPx}) 기하 리터럴을 찾지 못했다"
            ).that(generatedHtml).contains(expected)
        }
    }

    // ===== DS5: HOME/DRAW badge 정직성 — 세로 예산 부기는 자체 체인 초과 시에만 =====

    /**
     * HOME/DRAW 계열 badge 가 전 밀도에서 "`{변형 라벨} — {D}dpi`" 로 닫히는지(초과 부기
     * 없음) 정확 리터럴로 pin 한다. HOME(~512dp)/DRAW(~544dp 이하) 자체 콘텐츠 체인은 최소
     * Editor 패널 예산(420dpi 640dp)보다도 작아 어느 밀도에서도 세로 예산을 넘지 않는다 —
     * 다른 탭(INSERT ~906dp)의 최장 체인을 이 탭들에 귀속시킨 초과 부기는 허위 정량이므로
     * 금지된다. 향후 HOME/DRAW 콘텐츠가 실제로 예산을 넘게 되면 부기가 다시 나타나 이 pin
     * 이 RED 가 된다 — 그 시점에 손계산 재확인과 함께 pin 을 의식적으로 갱신한다.
     */
    @Test
    fun `DS5 HOME,DRAW 계열 badge 는 전 밀도에서 밀도 병기로만 닫힌다 — 세로 예산 초과 부기 없음`() {
        val nonScrollingBadges = listOf(
            "Toolbar + HOME 탭",
            "Toolbar + DRAW 탭",
            "Toolbar + DRAW 탭 — 형광펜",
            "Toolbar + DRAW 탭 — 지우개"
        )
        for (profile in DesignPreviewProfile.DISPLAY_PROFILES) {
            for (badge in nonScrollingBadges) {
                val expected = ">$badge — ${profile.densityDpi}dpi</div>"
                assertWithMessage(
                    "DS5 — \"$badge\"(${profile.densityDpi}dpi) badge 가 밀도 병기로 닫히지 않는다" +
                        "(초과 부기 등 접미 잔존 의심)"
                ).that(generatedHtml).contains(expected)
            }
        }
    }

    // ===== O-1: emit 순서 =====

    @Test
    fun `O-1 emit 순서가 root 다음 ds 스코프 블록 다음 fs,ds 블록 다음 뷰어 css 마커 순으로 단조 증가한다`() {
        val rootIndex = generatedHtml.indexOf(":root {")
        check(rootIndex >= 0) { ":root 블록을 찾지 못했다" }

        val dsBlockIndices = DesignPreviewProfile.DISPLAY_PROFILES.map { profile ->
            val index = generatedHtml.indexOf(".viewer-chrome .stage--ds-${profile.densityDpi} {")
            check(index >= 0) { "ds-${profile.densityDpi} 프레임 블록을 찾지 못했다(인덱스 -1)" }
            index
        }
        val lastDsBlockIndex = dsBlockIndices.max()

        // (fs,ds) typescale 블록(§2.3) — 45개 전건이 ds 스코프 블록들보다 뒤, 뷰어 CSS 마커보다
        // 앞에 위치해야 한다(O-1 확장 — 신 emit 단계 삽입).
        val fsDsBlockIndices = DesignPreviewProfile.FONT_SCALES.flatMap { fontScale ->
            val fsToken = Math.round(fontScale * 100).toInt()
            DesignPreviewProfile.DISPLAY_PROFILES.map { profile ->
                val index = generatedHtml.indexOf(
                    "body.viewer-fs-$fsToken .viewer-chrome .stage--ds-${profile.densityDpi} {"
                )
                check(index >= 0) {
                    "(fs=$fsToken, ds=${profile.densityDpi}) typescale 블록을 찾지 못했다(인덱스 -1)"
                }
                index
            }
        }

        val viewerCssIndex = generatedHtml.indexOf("/* viewer-css:begin */")
        check(viewerCssIndex >= 0) { "뷰어 CSS 시작 마커를 찾지 못했다" }

        for (dsIndex in dsBlockIndices) {
            assertThat(rootIndex).isLessThan(dsIndex)
        }
        for (fsDsIndex in fsDsBlockIndices) {
            assertThat(lastDsBlockIndex).isLessThan(fsDsIndex)
            assertThat(fsDsIndex).isLessThan(viewerCssIndex)
        }
    }
}
