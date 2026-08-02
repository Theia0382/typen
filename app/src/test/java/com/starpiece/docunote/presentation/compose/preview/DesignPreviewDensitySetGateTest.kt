package com.starpiece.docunote.presentation.compose.preview

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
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
 * 밀도 5세트 emit 의 구조적 폐쇄·점별 keystone 기하·emit 순서를 산출물 전수에서
 * 검증한다 — [DesignPreviewContainmentGateTest] 가 containment(포함 관계)를 다루는 것과
 * 달리, 이 파일은 "세트 자체가 존재·폐쇄하는가"(DS1) · "점별 수치가 손계산과 일치하는가"(DS2) ·
 * "emit 순서가 O-1 규약을 지키는가" 를 전담한다(SRP — 신설 게이트는 신 파일, 기존 게이트 파일은
 * 무개정 유지).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DesignPreviewDensitySetGateTest : BaseTest() {

    /**
     * DS5b 독립 재계산 예산 초과 조합 수 정확 총량 pin — 실행 결과 그대로 옮겨 적은 값(탭 밴드
     * 실기기 재확정 곡선 반영 후 재실측). 손계산 유도가 아니라 실행 결과 자체가 SSoT다(160조합
     * 중 chainBottom 이 밀도별 예산을 넘는 조합 수). `draw.switch0.subtitle` census 정정(merged-tree
     * 결함 해소 후 재채취, fs=1.0 에서도 2줄)으로 DRAW 3변형(기본/형광펜/지우개)의 Section 0
     * switchRow 텍스트 결합 높이가 자랐고, 자연 라인박스 모델과 다중 줄 가산항의 밀도별 정확
     * ceil 이 그 위에 더해져 chainBottom 이 전반적으로 상승했다 — 상승분은 fs 에 의존하므로
     * 단일 상수로 요약되지 않는다(예: fs=1.0 구간은 minH 클램프 이동분이 지배하고, fs=2.0 은
     * subtitle 한 줄 추가분이 지배한다). 경계에 있던 조합들이 차례로 예산을 넘어 34 가 됐다.
     * [EDITOR_PANEL_HEIGHT_DP_TABLE] 가 의도 상태 파생값으로 이동해 밀도별 예산이 줄면서(예:
     * 280dpi 992.0 → 961.714, 420dpi 640.0 → 609.905dp) `chainBottomDp` 는 그대로인데 예산만
     * 낮아진 경계 조합들이 추가로 넘어가 42 가 됐다.
     */
    private val EXPECTED_OVERFLOW_COMBOS = 42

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

    /** 밀도 하나의 keystone px 리터럴 — 손계산(생성기 상수 재유도 금지). */
    private data class DensityKeystone(
        val densityDpi: Int,
        val frameWidthPx: String,
        val frameHeightPx: String,
        val appbarWidthPx: String,
        val toolbarLeftPx: String,
        val panelTopPx: String,
        val panelHeightPx: String
    )

    // panelTopPx/panelHeightPx — 상태바+AppBar 밴드(D123=B) x 밀도 배율. 상태바 인셋은
    // DesignPreviewGeometryReference.STATUS_BAR_INSET_DP 손계산과 동형(재유도 아닌 독립 계산):
    // 240=(30.0+64.0)×1.5=141.00 · 280=(30.286+64.0)×1.75=165.0005→165.00 ·
    // 320=(30.0+64.0)×2.0=188.00 · 360=(272/9+64.0)×2.25=212.00(정확) ·
    // 420=(30.095+64.0)×2.625=246.999375→247.00. panelHeightPx = (logicalHeightDp − 위 dp) ×
    // 배율: 240=(1232.0−94.0)×1.5=1707.00 · 280=(1056.0−94.286)×1.75=1682.9995→1683.00 ·
    // 320=(924.0−94.0)×2.0=1660.00 · 360=(821.0−272/9)×2.25=1635.25(정확) ·
    // 420=(704.0−94.095)×2.625=1601.000625→1601.00.
    //
    // panelHeightPx 계급 — 2급 성격(실기기 앵커 아님): 이 열의 dp 기준값(logicalHeightDp −
    // 상태바+AppBar 밴드)은 생산측(EDITOR_PANEL_HEIGHT_DP_TABLE, GeometryEngineTestSupport.kt)
    // 과 동일 산식을 공유하므로, 이 축은 정합 대조가 아니라 정의 일치 확인이다. 실기기 대조는
    // V-M1″ 가 별도로 전담한다.
    private val DENSITY_KEYSTONE_TABLE = listOf(
        DensityKeystone(240, "2959.50px", "1848.00px", "2959.50px", "2599.50px", "141.00px", "1707.00px"),
        DensityKeystone(280, "2959.25px", "1848.00px", "2959.25px", "2539.25px", "165.00px", "1683.00px"),
        DensityKeystone(320, "2960.00px", "1848.00px", "2960.00px", "2480.00px", "188.00px", "1660.00px"),
        DensityKeystone(360, "2958.75px", "1847.25px", "2958.75px", "2418.75px", "212.00px", "1635.25px"),
        DensityKeystone(420, "2958.38px", "1848.00px", "2958.38px", "2328.38px", "247.00px", "1601.00px")
    )

    @Test
    fun `DS2 각 ds 세트의 프레임·AppBar·Toolbar left·Editor 패널 top,height px 리터럴이 손계산과 일치한다`() {
        for (k in DENSITY_KEYSTONE_TABLE) {
            // 프레임 블록(ds 스코프 오버라이드) — .viewer-chrome .stage--ds-{D} { width: ...; height: ...; }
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
            // Editor 3패널 top(inline) — 상태바+AppBar 밴드 높이의 이 밀도 배율 환산값(D123=B).
            assertThat(generatedHtml).contains("top:${k.panelTopPx};")
            // Editor 3패널 height(inline) — 전고 − 상태바+AppBar 밴드의 이 밀도 배율 환산값.
            assertThat(generatedHtml).contains("height:${k.panelHeightPx};")
        }
    }

    // ===== DS3: Library Adaptive 열 수 산식(D62) 점별 카드 기하 =====

    /**
     * 밀도 하나의 Library 카드 3장(index 0~2) 기하 px 리터럴 — 손계산(생성기 상수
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

    // topPx — Library 카드 목록 콘텐츠 원점(상태바+AppBar 밴드 하단, D123=B) + LIBRARY_GRID_GAP_DP(12dp)
    // 를 밀도 배율로 환산한 값(생성기 상수 재유도 아닌 독립 손계산 — DesignPreviewGeometryReference.
    // STATUS_BAR_INSET_DP 와 동형 계산): 240=(94.0+12.0)×1.5=159.00 · 280=(94.286+12.0)×1.75=
    // 186.0005→186.00 · 320=(94.0+12.0)×2.0=212.00 · 360=(272/9+12.0)×2.25=239.00(정확) ·
    // 420=(94.095+12.0)×2.625=278.499375→278.50.
    private val LIBRARY_CARD_TABLE = listOf(
        // 240dpi — cols=11, cardWidthDp=166.2727... → 249.41px(×1.5)
        LibraryCardGeometry(240, "18.00px", "159.00px", "249.41px", "349.17px"),
        LibraryCardGeometry(240, "285.41px", "159.00px", "249.41px", "349.17px"),
        LibraryCardGeometry(240, "552.82px", "159.00px", "249.41px", "349.17px"),
        // 280dpi(기본점) — cols=9, cardWidthDp=174.5556... → 305.47px(×1.75, UDQ-7=A 전 밀도
        // 일괄 — 기본점도 260dp 고정 손배치가 아니라 이 산식의 한 점).
        LibraryCardGeometry(280, "21.00px", "186.00px", "305.47px", "427.66px"),
        LibraryCardGeometry(280, "347.47px", "186.00px", "305.47px", "427.66px"),
        LibraryCardGeometry(280, "673.94px", "186.00px", "305.47px", "427.66px"),
        // 320dpi — cols=8, cardWidthDp=171.5 → 343.00px(×2.0, 정수 배율이라 소수점 없음)
        LibraryCardGeometry(320, "24.00px", "212.00px", "343.00px", "480.20px"),
        LibraryCardGeometry(320, "391.00px", "212.00px", "343.00px", "480.20px"),
        LibraryCardGeometry(320, "758.00px", "212.00px", "343.00px", "480.20px"),
        // 360dpi — cols=7, cardWidthDp=174.142857... → 391.82px(×2.25)
        LibraryCardGeometry(360, "27.00px", "239.00px", "391.82px", "548.55px"),
        LibraryCardGeometry(360, "445.82px", "239.00px", "391.82px", "548.55px"),
        LibraryCardGeometry(360, "864.64px", "239.00px", "391.82px", "548.55px"),
        // 420dpi — cols=6, cardWidthDp=173.833333... → 456.31px(×2.625)
        LibraryCardGeometry(420, "31.50px", "278.50px", "456.31px", "638.84px"),
        LibraryCardGeometry(420, "519.31px", "278.50px", "456.31px", "638.84px"),
        LibraryCardGeometry(420, "1007.13px", "278.50px", "456.31px", "638.84px")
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

    // ===== DS5: HOME/DRAW badge 정직성 — fs=1.0 세로 예산 부기는 자체 체인 초과 시에만 =====

    /**
     * HOME/DRAW 계열 badge 의 fs=1.0 기본 문면이 전 밀도에서 "`{변형 라벨} — {D}dpi`" 로
     * **개방** 되는지(뒤 문자가 `</div>` 든 fs 부기 `<span>` 이든 무관) pin 한다(D72=A 경로
     * (b) 도입에 따른 재정의 — 이전에는 `</div>` 로 정확히 닫혔으나, 이제는 fs 부기가 실재하는
     * (variant, ds, fs≠1.0) 조합에 한해 그 뒤로 `<span class="chrome-badge-fs...">` 가
     * 이어붙는다). fs=1.0 기본 문면 자체(부기 없는 상태)는 HOME(~512dp)/DRAW(~544dp 이하) 자체
     * 콘텐츠 체인이 최소 Editor 패널 예산(420dpi 640dp)보다 작아 어느 밀도에서도 fs=1.0 세로
     * 예산을 넘지 않는다는 사실은 그대로 유지된다 — 다른 탭(INSERT ~906dp)의 최장 체인을 이
     * 탭들에 귀속시킨 초과 부기는 여전히 허위 정량이므로 금지된다.
     */
    @Test
    fun `DS5 HOME,DRAW 계열 badge 기본 문면은 전 밀도에서 밀도 병기 직후 개방형으로 emit 된다`() {
        val nonScrollingBadges = listOf(
            "Toolbar + HOME 탭",
            "Toolbar + DRAW 탭",
            "Toolbar + DRAW 탭 — 형광펜",
            "Toolbar + DRAW 탭 — 지우개"
        )
        for (profile in DesignPreviewProfile.DISPLAY_PROFILES) {
            for (badge in nonScrollingBadges) {
                val expected = ">$badge — ${profile.densityDpi}dpi"
                assertWithMessage(
                    "DS5 — \"$badge\"(${profile.densityDpi}dpi) badge 기본 문면이 밀도 병기로 개방되지 않는다"
                ).that(generatedHtml).contains(expected)
            }
        }
    }

    // ===== DS5b: badge fs 부기 span — 표시 규칙 폐쇄 계수 + 폐쇄 조합 전수 실측 =====

    // 밀도별 패널 세로 예산은 EN-3 축② 와 공유하는 단일 정의 [EDITOR_PANEL_HEIGHT_DP_TABLE]
    // (GeometryEngineTestSupport.kt) 를 소비한다 — 동일 판정 기준 값의 이원 보유 drift 차단.

    /**
     * (variant, ds, fs≠1.0) 부기 실재 조합의 실측 — HOME/DRAW 4 non-scrolling 변형 × 밀도 5 ×
     * fs 8(=160조합) 전수를, 각 변형의 공개 `*TabContent(rowRecorderOut=...)` API 로 행 레코드를
     * 직접 재획득해 세로 예산 초과 여부를 판정한다(private `badgeFsSpansFor` 를 호출하지 않는다).
     * **공유 산식 의존의 정직한 명시**: 체인 재계산은 emit 경로와 동일한
     * [DesignPreviewGeometryReference.naturalChainBottomDp]/[DesignPreviewGeometryReference.tabBandHeightDp]
     * 를 소비하므로 그 산식 자체의 결함에는 공동 실패한다 — 이 테스트의 독립 하중은 예산 표
     * 손 pin([EDITOR_PANEL_HEIGHT_DP_TABLE])·대표 스팟 chainBottom 리터럴 pin(아래)·폐쇄 조합
     * ↔ emit 0건 상호 정합 대조에 있다. 콘텐츠 진입 y 는 badge emit 경로와 동일하게 탭 밴드
     * fs 성장 + 실 `TabRow` 하단 구분선 두께(F-1, 1.0)를 반영한다(`tabBandHeightDp(tabRecords,
     * fs) + 1.0 + 16` — 기하 엔진 `y = bandH + TAB_ROW_DIVIDER_HEIGHT_DP + pad` 와 단일 모델.
     * `tabs.layout` 이 fs=1.0 에서도 3줄로 접혀 밴드 항은 fs=1.0 을 포함한 모든 fs 에서 실측
     * 밴드 높이를 반영한다 — 더 이상 고정 64dp 전제가 아니다). [DesignPreviewGeometryReference.naturalChainBottomDp]
     * 는 [DesignPreviewGeometryReference.chainBottomDp](행별 레이아웃 슬롯,
     * [DesignPreviewGeometryReference.rowLayoutHeightDp], F-2 를 반영해 outlinedButton/segmented
     * 행의 48dp 터치 타깃 하한까지 누적)에서 마지막 행 뒤 간격만 뺀 값이다 — 실 콘텐츠 종단(badge
     * 산출 기준)이지, 예산 판정을 위한 보수적 여유 포함 종단이 아니다.
     *
     * **실측 결과**: 탭 밴드가 lc 최대 6줄(`tabs.layout` fs=2.0)까지 자라 모든 toolbarPanel
     * 변형의 콘텐츠 진입 y가 고성장 fs 구간에서 크게 상승한다 — DRAW 기본은 420dpi·fs=2.0 에서
     * (자연) chainBottom 이 1152.359dp 로 최소 예산(609.905dp)을 크게 초과한다(정확한 성분
     * 분해는 emit 실행 결과 자체가 SSoT — 산식 재유도 아님. slider 행의 레이아웃 슬롯이
     * 44→48dp 로 자라 그 뒤를 잇는 "스타일러스 펜만 사용" switchRow 부터 체인 종단까지
     * +4.0dp 씩 밀려 이전 값(1148.359dp)보다 정확히 4.0dp 상승했다). 폐쇄 조합 수는 42 건이고,
     * badge span 도 그 수만큼 emit 된다(폐쇄 조합 수 = emit span 수 상호 정합 — slider 이후
     * 구간의 +4.0dp 상승은 이번 조합들의 문턱을 추가로 넘기지 않아 42 건 그대로 유지된다) — 이
     * 전환의 브라우저 표시 확인은 별도 실기기/브라우저 재열람 절차의 관측 대상이다.
     */
    @Test
    fun `DS5b badge fs 표시 규칙 8건이 폐쇄되고 폐쇄 조합 실측이 emit 건수와 정합한다`() {
        val fsTokens = DesignPreviewProfile.FONT_SCALES.map { it.toFontScaleToken() }
            .filter { it != DesignPreviewProfile.BASE_FONT_SCALE.toFontScaleToken() }
        assertThat(fsTokens).hasSize(8)

        for (fsToken in fsTokens) {
            val expected = "body.viewer-fs-$fsToken .viewer-chrome .chrome-badge-fs--$fsToken { display: inline; }"
            assertWithMessage("DS5b — fs=$fsToken 표시 규칙을 찾지 못했다").that(generatedHtml).contains(expected)
        }
        assertThat(generatedHtml).contains(".chrome-badge-fs { display: none; }")

        var overflowCombos = 0
        var checkedCombos = 0
        var drawDefaultChainBottomAtFs200: Double? = null
        for (profile in DesignPreviewProfile.DISPLAY_PROFILES) {
            val budgetDp = EDITOR_PANEL_HEIGHT_DP_TABLE.getValue(profile.densityDpi)
            val g = DesignPreviewChromeMockupGenerator(profile)

            var tabRecords: List<RowRecord> = emptyList()
            g.tabRow(DesignPreviewChromeMockupGenerator.ChromeTab.DRAW, recorderOut = { tabRecords = it.records })

            var homeRecords: List<RowRecord> = emptyList()
            g.homeTabContent(rowRecorderOut = { homeRecords = it.records })
            var drawDefaultRecords: List<RowRecord> = emptyList()
            g.drawTabContent(rowRecorderOut = { drawDefaultRecords = it.records })
            var drawHighlighterRecords: List<RowRecord> = emptyList()
            g.drawTabContent(
                PenConfig().withPenType(PenType.HIGHLIGHTER),
                rowRecorderOut = { drawHighlighterRecords = it.records }
            )
            var drawEraserRecords: List<RowRecord> = emptyList()
            g.drawTabContent(
                PenConfig().withPenType(PenType.ERASER),
                rowRecorderOut = { drawEraserRecords = it.records }
            )

            val recordsByVariant = listOf(
                "HOME_DEFAULT" to homeRecords,
                "DRAW_DEFAULT" to drawDefaultRecords,
                "DRAW_HIGHLIGHTER" to drawHighlighterRecords,
                "DRAW_ERASER" to drawEraserRecords
            )
            for ((label, records) in recordsByVariant) {
                for (fs in DesignPreviewProfile.FONT_SCALES) {
                    if (fs == DesignPreviewProfile.BASE_FONT_SCALE) continue
                    checkedCombos++
                    val initialY = DesignPreviewGeometryReference.tabBandHeightDp(tabRecords, fs) + 1.0 + 16.0
                    val chainBottomDp =
                        DesignPreviewGeometryReference.naturalChainBottomDp(records, initialY, fs, profile.densityDpi)
                    if (label == "DRAW_DEFAULT" && profile.densityDpi == 420 && fs == 2.0) {
                        drawDefaultChainBottomAtFs200 = chainBottomDp
                    }
                    if (chainBottomDp - budgetDp > 0.0) {
                        overflowCombos++
                    }
                }
            }
        }
        assertWithMessage("실측 조합 수(160 기대)").that(checkedCombos).isEqualTo(160)

        // 대표 스팟 리터럴 pin — DRAW 기본 × 420dpi × fs=2.0(가장 긴 non-scrolling 체인의 최대
        // 성장점). 성분 분해가 아니라 emit 실행 결과 자체가 SSoT 이며(산식 재유도 아님), 행
        // 구성·간격·성장 모델이 바뀌면 이 리터럴이 RED 로 의식적 재확인을 강제한다.
        assertWithMessage("DRAW 기본 fs=2.0 chainBottom(dp) 이 고정 리터럴 pin 과 다르다")
            .that(requireNotNull(drawDefaultChainBottomAtFs200)).isWithin(0.005).of(1152.359)

        // 탭 밴드가 실기기 재확정 곡선(lc 최대 6줄)을 반영해 fs 고성장 구간에서 크게 자라(모든
        // toolbarPanel 변형의 콘텐츠 진입 y 상승) 예산 초과 조합 수가 이 값으로 늘었다(독립
        // 재계산 실측, badgeFsSpansFor 와 별도 경로). 이 수가 커진 것 자체가 실측 결론이지
        // 결함이 아니다 — emit 된 span 수와의 상호 정합만 확인한다.
        assertWithMessage("DS5b 독립 재계산 예산 초과 조합 수가 실측 pin($EXPECTED_OVERFLOW_COMBOS) 과 다르다")
            .that(overflowCombos).isEqualTo(EXPECTED_OVERFLOW_COMBOS)

        // 산출물은 Light/Dark 를 각각 별도 stage 로 emit 하므로(동일 profile/variant 조합에
        // badge() 가 2회 호출된다) 실 span 수는 논리 폐쇄 조합 수의 2배다.
        assertWithMessage("폐쇄 조합 수(2) x Light/Dark 2 와 산출물에 emit 된 chrome-badge-fs span 수가 다르다 — emit/실측 불일치")
            .that(Regex("""chrome-badge-fs chrome-badge-fs--\d+""").findAll(generatedHtml).count())
            .isEqualTo(overflowCombos * 2)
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

        // (fs,ds) typescale 오버라이드 블록 — 45개 전건이 ds 스코프 블록들보다 뒤, 뷰어 CSS 마커보다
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
        val lastFsDsBlockIndex = fsDsBlockIndices.max()

        val viewerCssIndex = generatedHtml.indexOf("/* viewer-css:begin */")
        check(viewerCssIndex >= 0) { "뷰어 CSS 시작 마커를 찾지 못했다" }

        for (dsIndex in dsBlockIndices) {
            assertThat(rootIndex).isLessThan(dsIndex)
        }
        for (fsDsIndex in fsDsBlockIndices) {
            assertThat(lastDsBlockIndex).isLessThan(fsDsIndex)
            assertThat(fsDsIndex).isLessThan(viewerCssIndex)
        }

        // badge-fs 표시 블록(D72=A 경로 (b)) — fs,ds 45블록 전부보다 뒤, 뷰어
        // CSS 시작 마커보다 앞(콘텐츠 소속, 뷰어 마커 구간 밖).
        val badgeFsRuleIndices = DesignPreviewProfile.FONT_SCALES.map { it.toFontScaleToken() }
            .filter { it != DesignPreviewProfile.BASE_FONT_SCALE.toFontScaleToken() }
            .map { fsToken ->
                val index = generatedHtml.indexOf(
                    "body.viewer-fs-$fsToken .viewer-chrome .chrome-badge-fs--$fsToken { display: inline; }"
                )
                check(index >= 0) { "fs=$fsToken badge-fs 표시 규칙을 찾지 못했다(인덱스 -1)" }
                index
            }
        for (badgeFsIndex in badgeFsRuleIndices) {
            assertThat(lastFsDsBlockIndex).isLessThan(badgeFsIndex)
            assertThat(badgeFsIndex).isLessThan(viewerCssIndex)
        }

        // 스크립트 블록 순서(C7 ③ 2블록 확정) — geometry-engine 이 viewer-script
        // 보다 앞(뷰어 setFs 가 엔진 전역을 참조하므로 로드 순서가 선행해야 한다).
        val geometryEngineIndex = generatedHtml.indexOf("<script id=\"geometry-engine\">")
        val viewerScriptIndex = generatedHtml.indexOf("<script id=\"viewer-script\">")
        check(geometryEngineIndex >= 0) { "geometry-engine 스크립트 블록을 찾지 못했다" }
        check(viewerScriptIndex >= 0) { "viewer-script 스크립트 블록을 찾지 못했다" }
        assertThat(geometryEngineIndex).isLessThan(viewerScriptIndex)
    }
}
