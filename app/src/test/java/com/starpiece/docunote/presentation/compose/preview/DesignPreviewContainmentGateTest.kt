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
import com.starpiece.docunote.presentation.compose.toolbar.SCROLLING_TAB_SOURCE_FILES
import com.starpiece.docunote.presentation.compose.toolbar.TOOLBAR_TAB_SOURCE_PATHS
import java.io.File
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 산출물의 모든 positioned 박스가 "자식⊂부모⊂프레임" containment 를 지키는지 [PreviewHtmlBoxParser]
 * 로 실 산출물을 파싱해 검증한다 — 좌표공간 혼용·이중 오프셋 결함(구조 family)을 겨냥한다.
 *
 * [DesignPreviewChromeMockupGeneratorTest] 의 flat left-bound·C2 리터럴 앵커 게이트와는 독립된
 * 파일로 신설한다 — containment 는 파서 결합의 독자 관심사(SRP)이고, 기존 게이트 파일은 무개정
 * 유지하며, 전체 산출물(갤러리 포함) 스코프는 chrome 단독 스캔으로는 불가하다.
 *
 * oracle 성립 논거(replica 금지 준수): 이 게이트는 산출물 문자열 파싱 + 손계산 독립 리터럴(프레임
 * 치수 2959.25/1848.00, [CLASS_GEOMETRY_TABLE])만 사용한다 — 생성기 상수(`TOOLBAR_LEFT_DP` 등)를
 * import 하거나 재유도하지 않는다.
 *
 * **불변식 범위(D34)**: containment 만 검사한다 — 형제 겹침은 단언하지 않는다(의도적 겹침 —
 * slider fill⊂track, switch thumb⊂track — 과 무충돌).
 *
 * **축별 부분 검사(D25 일반화)**: width/height 가 부재한 박스는 해당 축을 anchor 검사만 하고
 * 상한 포함(anchor+길이 ≤ parent) 검사는 생략한다 — `.chrome-dialog`/`.chrome-menu`(height
 * 부재), `.chrome-badge`/`.stage-heading`/`.section-label`/`.color-grid`/`.shape-row`(width 부재)가
 * 이 규칙을 탄다. 단 CT-3 의 anchor 검사는 하한(≥ 0)뿐 아니라 **기점 상한**(top ≤ parent 높이,
 * 실효y ≤ 프레임 높이)도 포함한다 — 명시 height 가 없는 박스가 부모/프레임 아래로 통째로
 * 밀려나 전량 클립되는 결함(기점 자체가 밖)은 길이 없이도 판정 가능하므로 생략 대상이 아니다.
 * 명시 치수가 없는 축에서 생략되는 것은 "anchor+길이" 형 상한뿐이다. 단 `chrome-toolbar` 하위
 * 박스는 스크롤 보유 탭 면제([SCROLLING_TAB_STAGE_MARKERS] 절 참조)로 세로 상한 축(기점 상한
 * 포함)에서 제외되며, 현행 산출물에서 `chrome-toolbar` 를 보유하는 스테이지는 탭 4종뿐이라 이
 * 축의 검사 대상은 그 서브트리에서 공집합이다. 이 한계는 in-flow 콘텐츠
 * ([PreviewHtmlBoxParser] 의 positioned 판별 KDoc)의 자연 연장이다 — 명시 치수가 없는 축은
 * 애초에 이 게이트가 다룰 수치 자체가 없다.
 *
 * **프레임 층위 우측-기준 제외**: CT-2(프레임 층위 수평)는 `자신 left` 를 누적 기준으로 삼는다.
 * 우측-기준(right-anchored, `left:auto`+`right`) 박스는 이 누적에 자연 참여하지 못하므로 프레임
 * 층위 검사에서 제외한다 — 안전성은 CT-1(부모 층위)의 우측-기준 전용 분기가 별도로 보장한다(그
 * 부모 자체는 CT-1/CT-2 양쪽으로 이미 봉인되어 있어 이행적으로 안전하다).
 *
 * **근사 모델**: 오프셋 누적은 [PreviewHtmlBoxParser] 의 KDoc 이 명시한 border-box 원점 근사를
 * 그대로 상속한다(`.chrome-segmented` 1.75px 클리핑 등 — 이 파일에서 재서술하지 않는다).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DesignPreviewContainmentGateTest : BaseTest() {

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

    private val styleBlock by lazy {
        generatedHtml.substringAfter("<style>").substringBefore("</style>")
    }

    private val stages by lazy { PreviewHtmlBoxParser.parse(generatedHtml, CLASS_GEOMETRY) }
    private val galleryStages by lazy { stages.filter { !it.isChrome } }
    private val chromeStages by lazy { stages.filter { it.isChrome } }

    // ===== class 기하 테이블 (D24=A — 손계산 독립 리터럴, 생성기 상수 재유도 금지) =====

    /** class 명 → CSS 근거 기하 + drift 탐지용 CSS 리터럴 pin. */
    private data class ClassGeometryPin(
        val className: String,
        val geometry: PreviewHtmlBoxParser.BoxGeometry,
        val cssLiteralPin: String
    )

    private val CLASS_GEOMETRY_TABLE = listOf(
        ClassGeometryPin(
            "chrome-panel",
            PreviewHtmlBoxParser.BoxGeometry(top = 0.0),
            ".chrome-panel { position: absolute; top: 0;"
        ),
        ClassGeometryPin(
            "chrome-tab",
            PreviewHtmlBoxParser.BoxGeometry(top = 0.0),
            ".chrome-tab { position: absolute; top: 0;"
        ),
        ClassGeometryPin(
            "chrome-statusbar",
            PreviewHtmlBoxParser.BoxGeometry(top = 0.0, left = 0.0),
            ".chrome-statusbar { position: absolute; top: 0; left: 0;"
        ),
        ClassGeometryPin(
            // top 은 상태바 밴드 신설로 밀도별 값(D123=B)이라 class 기본값(오버레이 테이블)에는
            // 없다 — 실 인스턴스가 항상 인라인 top 을 갖고(overlaidBy 가 우선), 별도 인스턴스
            // top px pin(밀도 5종)이 아래에서 drift 를 봉인한다. left 만 전 밀도 공통 class 기본값.
            "chrome-appbar",
            PreviewHtmlBoxParser.BoxGeometry(left = 0.0),
            ".chrome-appbar { position: absolute; box-sizing: border-box; left: 0;"
        ),
        ClassGeometryPin(
            "chrome-card-thumb",
            PreviewHtmlBoxParser.BoxGeometry(top = 0.0, left = 0.0),
            "top: 0; left: 0;"
        ),
        ClassGeometryPin(
            "chrome-card-meta",
            PreviewHtmlBoxParser.BoxGeometry(left = 0.0, right = 0.0),
            "left: 0; right: 0;"
        ),
        ClassGeometryPin(
            "stage-heading",
            PreviewHtmlBoxParser.BoxGeometry(top = 0.0, left = 24.0),
            "top: 0px; left: 24.00px;"
        ),
        ClassGeometryPin(
            "section-label",
            PreviewHtmlBoxParser.BoxGeometry(left = 24.0),
            "left: 24.00px;"
        ),
        ClassGeometryPin(
            "color-grid",
            PreviewHtmlBoxParser.BoxGeometry(left = 24.0),
            "left: 24.00px;"
        ),
        ClassGeometryPin(
            "type-table",
            PreviewHtmlBoxParser.BoxGeometry(left = 24.0, width = 2900.0),
            "left: 24.00px; width: 2900.00px;"
        ),
        ClassGeometryPin(
            "shape-row",
            PreviewHtmlBoxParser.BoxGeometry(left = 24.0),
            "left: 24.00px;"
        )
    )

    companion object {
        /** 프레임 폭(px) — 1691dp × 1.75 손계산(갤러리 기준점 — 생성기 상수 재유도 금지). */
        private const val FRAME_WIDTH_PX = 2959.25

        /** 프레임 높이(px) — 1056dp × 1.75 손계산(갤러리 기준점). */
        private const val FRAME_HEIGHT_PX = 1848.00

        /** chrome 이전에 emit 되는 갤러리 섹션 수(DS1 폐쇄 계수 — light+dark 2개, ds 무관). */
        private const val GALLERY_SECTION_COUNT = 2

        /** 밀도 세트 하나가 차지하는 chrome 섹션 수(12 변형 × light/dark 2 — DS1 폐쇄 계수). */
        private const val SECTIONS_PER_DENSITY_SET = 24

        /**
         * CT-3 세로 상한(overflow·기점 상한) 검사를 면제하는 chrome-toolbar 하위 박스의 소속
         * 탭 마커 토큰 — [SCROLLING_TAB_SOURCE_FILES](정의처, 앱 main 의 스크롤 보유 탭 소스
         * 집합)에서 `"stage--tab-" + 파일명.removeSuffix("Tab.kt").lowercase()` 로 지역
         * 파생한다. 마커 토큰 문자열 자체는 생성기가 emit 하는 채널 어휘라 이 정의처는 보유하지
         * 않는다 — 이 파생식은 파일명↔토큰 사상을 한 곳으로 모으는 것까지만 하고, 채널 어휘와의
         * 실등식은 emit 측 계수 pin([DesignPreviewChromeMockupGeneratorTest] 의 `stage--tab-*`
         * 스테이지 계수 단언)이 봉인한다 — 생산 정본([DesignPreviewChromeMockupGenerator]
         * `stageMarkerClasses` 의 손작성 완전 `when`)에서 토큰이 개명되면 그 pin 이 RED 가 된다.
         *
         * 4탭(HOME 포함) 전건이 대상이다 — 4탭 모두 실 앱 소스에 `verticalScroll` 이 있다는
         * 사실은 [ToolbarTabVerticalScrollGateTest](전수 스윕)와 이 파일의 force-text 가드가
         * 함께 확인한다. 실기기에서는 콘텐츠가 패널 예산을 넘으면 스크롤되고 잘리지 않는다 —
         * 이 정적 목업은 스크롤을 재현하지 않아 flat 레이아웃이 예산을 넘는 것이 정상이므로,
         * 그 하위 박스에 한해 검사를 면제한다.
         *
         * **4탭 전건 면제 — chrome-toolbar 세로 상한 축의 검사 대상이 공집합이 됐다.** 이는
         * 항진화가 아니라 자연 종결이다(무스크롤 탭의 flat 초과 검출이라는 존재 이유가 함께
         * 소멸했다). 수평·기점 하한 검사는 전 탭·전 프로파일 유지된다. 이 축소는 채널 계약
         * "알려진 한계 총괄"에 등재하지 않는다 — 계약 문서는 게이트 판정 축 자체를 서술하지
         * 않으며(전문에 CT-3·containment 문자열 부재), 공시는 이 KDoc 과 구현 Worklog 로
         * 이중 기록된다.
         *
         * 면제를 밀도 목록으로 인코딩하지 않는 이유 — 밀도 목록은 "스크롤 보유 탭"이라는 근본
         * 술어를 밀도로 간접 재부호화한 대리 표현이라 기하·예산이 움직일 때마다 근본 술어와
         * 독립적으로 표류한다. 같은 측정점 하나의 이동이 그 표류를 그대로 보여 준다 — 280dpi
         * INSERT_SOLID_FILL 의 채우기 스와치 행 top 은 탭 밴드 재캡처 이전 기하에서 943.492dp
         * (`chrome-swatch` 하단 = + swatch 36dp = 979.492dp)여서 그 밀도의 예산(961.714dp)을
         * 넘었는데 밀도 목록형 면제에는 280 이 들어 있지 않았고, 재캡처 이후 현행 pin
         * (912.632dp — [ChromeControlDimensionParityTest] CY8)에서는 하단이 948.632dp 로 같은
         * 예산을 넘지 않는다. 밀도 목록이라면 이 이동마다 목록을 재편집해야 하지만 탭 정체성을
         * 직접 술어로 삼으면 그럴 필요가 없다 — 술어가 구체적 수치에 의존하지 않기 때문이다.
         */
        private val SCROLLING_TAB_STAGE_MARKERS: Set<String> =
            SCROLLING_TAB_SOURCE_FILES
                .map { "stage--tab-" + it.removeSuffix("Tab.kt").lowercase() }
                .toSet()

        /**
         * 밀도별 프레임 폭(px) — 손계산(반올림 2자리 리터럴). 실제 emit 은 이 값을
         * [formatPx] 로 반올림한 문자열이므로, containment 비교 상대 값도 반올림 후 값을
         * 써야 한다 — [DesignPreviewDisplayProfile.frameWidthPx] 의 미반올림 원시 double(예:
         * 420dpi 2958.375)을 그대로 쓰면 파싱된 자식 폭(반올림 2958.38)과 0.005 격차가 생겨
         * 참 위반이 아닌데도 RED 가 된다 — 생성기 프로퍼티 재유도가 아니라 독립 손계산 pin.
         */
        private val DENSITY_FRAME_WIDTH_PX = mapOf(
            240 to 2959.50, 280 to 2959.25, 320 to 2960.00, 360 to 2958.75, 420 to 2958.38
        )

        /** 밀도별 프레임 높이(px) — 손계산(반올림 2자리 리터럴, 위와 동일 사유). */
        private val DENSITY_FRAME_HEIGHT_PX = mapOf(
            240 to 1848.00, 280 to 1848.00, 320 to 1848.00, 360 to 1847.25, 420 to 1848.00
        )
    }

    /**
     * [stage] 가 속한 밀도 프로파일 — emit 순서(ds 외측 루프·변형 내측 루프)가 만드는
     * 구조적 색인이다: 갤러리 [GALLERY_SECTION_COUNT]개 다음, [SECTIONS_PER_DENSITY_SET]개씩
     * [DesignPreviewProfile.DISPLAY_PROFILES] 순서대로 밀도 세트가 이어진다. 생성기 상수를
     * import 하지 않고 이 색인 산술만으로 도출한다(호출은 chrome 스테이지에 한정).
     */
    private fun densityProfileForChromeStage(stage: PreviewHtmlBoxParser.StageBoxes): DesignPreviewDisplayProfile {
        check(stage.isChrome) { "gallery 스테이지는 밀도 프로파일이 없다: stage${stage.stageIndex}" }
        val chromeLocalIndex = stage.stageIndex - GALLERY_SECTION_COUNT
        val profileIndex = chromeLocalIndex / SECTIONS_PER_DENSITY_SET
        return DesignPreviewProfile.DISPLAY_PROFILES[profileIndex]
    }

    /** [stage] 의 프레임 폭(px) — 갤러리는 기준점 상수, chrome 은 소속 밀도 세트의 반올림 pin. */
    private fun stageFrameWidth(stage: PreviewHtmlBoxParser.StageBoxes): Double =
        if (stage.isChrome) {
            DENSITY_FRAME_WIDTH_PX.getValue(densityProfileForChromeStage(stage).densityDpi)
        } else {
            FRAME_WIDTH_PX
        }

    /** [stage] 의 프레임 높이(px) — 갤러리는 기준점 상수, chrome 은 소속 밀도 세트의 반올림 pin. */
    private fun stageFrameHeight(stage: PreviewHtmlBoxParser.StageBoxes): Double =
        if (stage.isChrome) {
            DENSITY_FRAME_HEIGHT_PX.getValue(densityProfileForChromeStage(stage).densityDpi)
        } else {
            FRAME_HEIGHT_PX
        }

    /**
     * [root] 자신을 제외한 모든 positioned 후손을 평평하게 나열한다 — CT-3 의 chrome-toolbar
     * 세로 상한 면제 대상을 식별하는 데 쓰인다. [PreviewHtmlBoxParser.Box] 는 일반
     * class(참조 동일성)라 반환된 인스턴스를 `Set` 원소로 그대로 식별 키에 쓸 수 있다.
     */
    private fun PreviewHtmlBoxParser.Box.descendants(): List<PreviewHtmlBoxParser.Box> =
        children.flatMap { listOf(it) + it.descendants() }

    /**
     * 산출물의 각 `<section class="stage...">` 여는 태그에서 마커 클래스 문자열을 등장 순서대로
     * 추출한다 — [PreviewHtmlBoxParser] 가 [stages] 를 만들 때 순회하는 것과 동일한
     * `<section class="stage...">` 매치 순서라, 이 리스트의 색인이 [PreviewHtmlBoxParser.StageBoxes.stageIndex]
     * 와 1:1 대응한다(양쪽 다 같은 스캔 순서 위에서 성립 — `CT-4 섹션 수는 갤러리 2 + chrome
     * 120 = 122 이다` 가 매치 총수 정합을 봉인).
     */
    private val stageMarkerClasses: List<String> by lazy {
        Regex("""<section class="(stage[^"]*)"""").findAll(generatedHtml).map { it.groupValues[1] }.toList()
    }

    /**
     * [stage] 가 실 소스에 `verticalScroll` 을 가진 탭(4탭 전건 — HOME/INSERT/LAYOUT/DRAW)의
     * chrome 미러인지 — [stageMarkerClasses] 의 해당 인덱스가 [SCROLLING_TAB_STAGE_MARKERS]
     * 토큰을 포함하는지로 판별한다. gallery 스테이지는 chrome 마커 자체가 없어 항상 `false` 다.
     */
    private fun isScrollingTabStage(stage: PreviewHtmlBoxParser.StageBoxes): Boolean {
        if (!stage.isChrome) return false
        val markerClass = stageMarkerClasses.getOrNull(stage.stageIndex)
            ?: error("stage${stage.stageIndex} 의 section 마커 클래스를 찾지 못했다")
        return SCROLLING_TAB_STAGE_MARKERS.any { it in markerClass }
    }

    private val CLASS_GEOMETRY: Map<String, PreviewHtmlBoxParser.BoxGeometry> by lazy {
        CLASS_GEOMETRY_TABLE.associate { it.className to it.geometry }
    }

    // ===== 실효좌표 계산 =====

    /**
     * [box] 의 실효 x — positioned 조상 left 누적 합 + 자신의 left. 우측-기준 박스나 left 가
     * 부재한 박스는 `null` 을 반환한다(호출자가 axis-absent 로 처리).
     */
    private fun effectiveLeft(box: PreviewHtmlBoxParser.Box): Double? {
        val ownLeft = box.geometry.left ?: return null
        val ancestorSum = box.parentChain.reversed().sumOf { ancestor ->
            ancestor.left ?: error("조상 left 부재 — 실효좌표 계산 전제 위반: ${box.classes}")
        }
        return ancestorSum + ownLeft
    }

    /** [box] 의 실효 y — positioned 조상 top 누적 합 + 자신의 top. */
    private fun effectiveTop(box: PreviewHtmlBoxParser.Box): Double? {
        val ownTop = box.geometry.top ?: return null
        val ancestorSum = box.parentChain.reversed().sumOf { ancestor ->
            ancestor.top ?: error("조상 top 부재 — 실효좌표 계산 전제 위반: ${box.classes}")
        }
        return ancestorSum + ownTop
    }

    /** [box] 의 부모 폭 — 최근접 positioned 조상의 폭, 스테이지 직속이면 그 스테이지의 [frameW]. */
    private fun parentWidth(box: PreviewHtmlBoxParser.Box, frameW: Double): Double =
        box.parentChain.firstOrNull()?.width
            ?: frameW.takeIf { box.parentChain.isEmpty() }
            ?: error("부모 폭 부재 — CT-1 전제 위반(컨테이너는 폭을 가져야 함): ${box.classes}")

    /** [box] 의 부모 높이 — 최근접 positioned 조상의 높이, 스테이지 직속이면 그 스테이지의 [frameH]. */
    private fun parentHeight(box: PreviewHtmlBoxParser.Box, frameH: Double): Double =
        box.parentChain.firstOrNull()?.height
            ?: frameH.takeIf { box.parentChain.isEmpty() }
            ?: error("부모 높이 부재 — CT-3 전제 위반(컨테이너는 높이를 가져야 함): ${box.classes}")

    private fun stageLabel(stage: PreviewHtmlBoxParser.StageBoxes): String =
        "stage${stage.stageIndex}(${if (stage.isChrome) "chrome" else "gallery"})"

    // ===== CT-1: 부모 층위 수평 containment — 전 산출물(갤러리 2 + chrome 120) =====

    @Test
    fun `CT-1 부모 층위 수평 containment 이 전 산출물에서 성립한다`() {
        val violations = mutableListOf<String>()
        val violatingStages = mutableSetOf<Int>()
        for (stage in stages) {
            val frameW = stageFrameWidth(stage)
            for (box in stage.flatten()) {
                val parentW = parentWidth(box, frameW)
                when {
                    box.geometry.isRightAnchored -> {
                        val right = requireNotNull(box.geometry.right)
                        if (right < 0.0) {
                            violations += "${stageLabel(stage)} ${box.classes}: right=$right < 0"
                            violatingStages += stage.stageIndex
                        }
                        val width = box.geometry.width
                        if (width != null && right + width > parentW) {
                            violations += "${stageLabel(stage)} ${box.classes}: " +
                                "right=$right + width=$width > parent.width=$parentW"
                            violatingStages += stage.stageIndex
                        }
                    }
                    box.geometry.left != null -> {
                        val left = box.geometry.left
                        if (left < 0.0) {
                            violations += "${stageLabel(stage)} ${box.classes}: left=$left < 0"
                            violatingStages += stage.stageIndex
                        }
                        val width = box.geometry.width
                        if (width != null && left + width > parentW) {
                            violations += "${stageLabel(stage)} ${box.classes}: " +
                                "left=$left + width=$width > parent.width=$parentW"
                            violatingStages += stage.stageIndex
                        }
                    }
                    else -> error("positioned 박스가 left/right 모두 부재 — CT-1 전제 위반: ${box.classes}")
                }
            }
        }
        assertWithMessage(
            "CT-1 위반 섹션 수=${violatingStages.size}, 위반 박스 수=${violations.size}, " +
                "예시(최대 5건):\n${violations.take(5).joinToString("\n")}"
        ).that(violations).isEmpty()
    }

    // ===== CT-2: 프레임 층위 수평 containment — 전 산출물 =====

    @Test
    fun `CT-2 프레임 층위 수평 containment 이 전 산출물에서 성립한다`() {
        val violations = mutableListOf<String>()
        val violatingStages = mutableSetOf<Int>()
        for (stage in stages) {
            val frameW = stageFrameWidth(stage)
            for (box in stage.flatten()) {
                if (box.geometry.isRightAnchored) continue // 프레임 층위 제외(클래스 KDoc 근거)
                val effX = effectiveLeft(box) ?: continue
                if (effX < 0.0) {
                    violations += "${stageLabel(stage)} ${box.classes}: 실효x=$effX < 0"
                    violatingStages += stage.stageIndex
                }
                val width = box.geometry.width
                if (width != null && effX + width > frameW) {
                    violations += "${stageLabel(stage)} ${box.classes}: " +
                        "실효x=$effX + width=$width > $frameW"
                    violatingStages += stage.stageIndex
                }
            }
        }
        assertWithMessage(
            "CT-2 위반 섹션 수=${violatingStages.size}, 위반 박스 수=${violations.size}, " +
                "예시(최대 5건):\n${violations.take(5).joinToString("\n")}"
        ).that(violations).isEmpty()
    }

    // ===== CT-3: 수직 containment — chrome 120섹션 한정(D23=B, 갤러리 수직은 F-2 존치) =====

    /**
     * CT-3 세로 상한(overflow) 검사를 면제할 [stage] 의 chrome-toolbar 하위 박스 집합 —
     * [isScrollingTabStage] 가 `true` 인(4탭 전건 — HOME/INSERT/LAYOUT/DRAW 탭 미러) chrome
     * 스테이지에서, `.chrome-toolbar` 최상위 박스의 후손(자신 제외)이 대상이다. 기점(top/실효y
     * ≥ 0)·수평 검사는 이 집합과 무관하게 전 탭·전 프로파일 유지된다.
     */
    private fun toolbarOverflowExemptBoxes(
        stage: PreviewHtmlBoxParser.StageBoxes
    ): Set<PreviewHtmlBoxParser.Box> {
        if (!isScrollingTabStage(stage)) return emptySet()
        return stage.rootBoxes
            .filter { "chrome-toolbar" in it.classes }
            .flatMap { it.descendants() }
            .toSet()
    }

    @Test
    fun `CT-3 부모·프레임 층위 수직 containment 이 chrome 스테이지에서 성립한다`() {
        val violations = mutableListOf<String>()
        val violatingStages = mutableSetOf<Int>()
        for (stage in chromeStages) {
            val frameH = stageFrameHeight(stage)
            val overflowExempt = toolbarOverflowExemptBoxes(stage)
            for (box in stage.flatten()) {
                val exempt = box in overflowExempt
                val parentH = parentHeight(box, frameH)
                val top = box.geometry.top
                if (top != null) {
                    if (top < 0.0) {
                        violations += "${stageLabel(stage)} ${box.classes}: top=$top < 0"
                        violatingStages += stage.stageIndex
                    }
                    // 기점 상한 — height 부재 박스가 부모 아래로 통째로 밀려나면 top+height
                    // 검사가 skip 되어 무통과였던 공백을 메운다(클래스 KDoc "축별 부분 검사" 절).
                    if (!exempt && top > parentH) {
                        violations += "${stageLabel(stage)} ${box.classes}: " +
                            "top=$top > parent.height=$parentH (기점이 부모 밖 — 전량 클립)"
                        violatingStages += stage.stageIndex
                    }
                    val height = box.geometry.height
                    if (!exempt && height != null && top + height > parentH) {
                        violations += "${stageLabel(stage)} ${box.classes}: " +
                            "top=$top + height=$height > parent.height=$parentH"
                        violatingStages += stage.stageIndex
                    }
                }
                val effY = effectiveTop(box)
                if (effY != null) {
                    if (effY < 0.0) {
                        violations += "${stageLabel(stage)} ${box.classes}: 실효y=$effY < 0"
                        violatingStages += stage.stageIndex
                    }
                    if (!exempt && effY > frameH) {
                        violations += "${stageLabel(stage)} ${box.classes}: " +
                            "실효y=$effY > $frameH (기점이 프레임 밖 — 전량 클립)"
                        violatingStages += stage.stageIndex
                    }
                    val height = box.geometry.height
                    if (!exempt && height != null && effY + height > frameH) {
                        violations += "${stageLabel(stage)} ${box.classes}: " +
                            "실효y=$effY + height=$height > $frameH"
                        violatingStages += stage.stageIndex
                    }
                }
            }
        }
        assertWithMessage(
            "CT-3 위반 섹션 수=${violatingStages.size}, 위반 박스 수=${violations.size}, " +
                "예시(최대 5건):\n${violations.take(5).joinToString("\n")}"
        ).that(violations).isEmpty()
    }

    @Test
    fun `CT-3 면제 대상 탭 HOME,INSERT,LAYOUT,DRAW 에서 chrome-toolbar 하위 박스가 실제로 면제된다`() {
        // 면제 판별 술어(스크롤 보유 탭 마커 토큰)를 손계산 리터럴로 pin 한다 — 대상 집합이
        // 정확히 이 네 토큰인지, 그리고 그 네 탭의 chrome 스테이지(전 밀도 5종)에서 면제
        // 대상 박스가 실제로 1건 이상 존재하는지(면제 로직이 공집합으로 조용히 무력화되지
        // 않았는지) 확인한다. 파생값([SCROLLING_TAB_STAGE_MARKERS]) 대 이 손전사의 이중 pin이
        // 5번째 탭 편입 시 RED 로 의식적 재봉인을 강제한다.
        assertThat(SCROLLING_TAB_STAGE_MARKERS)
            .containsExactly("stage--tab-home", "stage--tab-insert", "stage--tab-layout", "stage--tab-draw")
        for (stage in chromeStages) {
            if (!isScrollingTabStage(stage)) continue
            val toolbarBoxes = stage.rootBoxes.filter { "chrome-toolbar" in it.classes }
            if (toolbarBoxes.isEmpty()) continue // HOME/INSERT/LAYOUT/DRAW 는 항상 toolbar 를 갖지만 대칭 방어
            assertWithMessage("${stageLabel(stage)} chrome-toolbar 하위 면제 대상 박스가 비어 있다")
                .that(toolbarOverflowExemptBoxes(stage)).isNotEmpty()
        }
    }

    @Test
    fun `CT-3 면제 근거인 verticalScroll 이 HOME,INSERT,LAYOUT,DRAW 4탭 실 소스에 존재한다`() {
        // 면제가 "실코드 verticalScroll 보유 탭" 술어에 근거하므로, 그 근거 자체를 force-text
        // 로 대조한다(doc-SSoT) — 판정 예산·조합 재산출이 아니라 4탭 소스 전건에 실제로
        // .verticalScroll( 호출이 존재하는지를 확인해, 면제가 죽은 가정(코드 변경으로 스크롤이
        // 사라져도 조용히 GREEN 유지) 위에 서지 않도록 막는다. 경로는 [TOOLBAR_TAB_SOURCE_PATHS]
        // (정의처 — 모듈 루트 상대 경로의 유일 보유처)에서 얻는다 — Gradle Test 작업 디렉터리
        // (모듈 루트) 기준이다(선례 [ChromeControlDimensionParityTest.CS1_editorScreenPanelWidthLiteralsAreUnique]).
        // 5번째 탭이 우주에 들어오면 이 순회도 함께 확장된다(경로 손전사 없음).
        for ((fileName, path) in TOOLBAR_TAB_SOURCE_PATHS) {
            val source = File(path).readText()
            assertWithMessage("$fileName 에 .verticalScroll( 호출이 없다 — CT-3 면제 근거 훼손")
                .that(source).contains(".verticalScroll(")
        }
    }

    // ===== class 기하 테이블 — CSS drift pin (D24=A) =====

    @Test
    fun `class 기하 테이블 11종의 CSS 근거 리터럴이 drift 없이 존재한다`() {
        for (pin in CLASS_GEOMETRY_TABLE) {
            assertWithMessage("${pin.className} 의 CSS pin 을 찾지 못했다 — CSS 규칙이 변경되었을 수 있다")
                .that(generatedHtml).contains(pin.cssLiteralPin)
        }
    }

    /**
     * `chrome-appbar` 인스턴스 top(px) — 상태바 밴드 신설로 top 이 밀도별 값(inset(d))으로
     * 갈라져 전역 CSS 규칙(구 `top: 0;`)이 아니라 인스턴스 인라인으로 emit 된다(D123=B). 손계산
     * 독립 리터럴이다 — [DesignPreviewGeometryReference.appBarBandDp] 를 재유도하지 않고 밀도별
     * 상태바 inset(dp) x 배율을 직접 계산한다(D24=A 규율 승계).
     */
    private val CHROME_APPBAR_TOP_PX = mapOf(
        240 to "45.00px", 280 to "53.00px", 320 to "60.00px", 360 to "68.00px", 420 to "79.00px"
    )

    @Test
    fun `chrome-appbar 인스턴스 top px 리터럴이 밀도별 상태바 inset 손계산과 drift 없이 존재한다`() {
        for ((densityDpi, topPx) in CHROME_APPBAR_TOP_PX) {
            assertWithMessage("chrome-appbar 인스턴스 top(${densityDpi}dpi=$topPx) 리터럴을 찾지 못했다")
                .that(generatedHtml).contains("top:$topPx;")
        }
    }

    // ===== CT-4: 게이트 자기 무결성 =====

    @Test
    fun `CT-4 섹션 수는 갤러리 2 + chrome 120 = 122 이다`() {
        assertThat(stages).hasSize(122)
        assertThat(galleryStages).hasSize(2)
        assertThat(chromeStages).hasSize(120)
    }

    @Test
    fun `CT-4 파싱된 positioned 박스 총수가 보수적 하한을 상회한다`() {
        val total = stages.sumOf { it.flatten().size }
        // 보수적 하한 — chrome 120섹션(밀도 5세트 × 24) × 최소 십수 박스 수준의 손확정
        // 리터럴(산출물 정확 개수 재유도 아님). 빈 파싱·파서 조기 종료 false-green 을 차단한다.
        assertWithMessage("파싱된 박스 총수=$total").that(total).isAtLeast(2500)
    }

    @Test
    fun `CT-4 양성 실효좌표 앵커 5건 — 상이한 오프셋 합산 경로를 각각 값으로 입증한다`() {
        // 밀도 세트 emit 순서(ds 외측 루프)는 DesignPreviewProfile.DISPLAY_PROFILES 순서
        // [240, 280, 320, 360, 420] 다 — 280dpi(BASE) 는 두 번째 세트라 chrome 로컬 색인
        // 24(=SECTIONS_PER_DENSITY_SET)만큼 오프셋된다. 앵커 1~3 은 기존 280dpi 기준 손계산을
        // 그대로 유지하고 색인만 이 오프셋을 반영한다.
        val baseSetOffset = DesignPreviewProfile.DISPLAY_PROFILES.indexOf(DesignPreviewProfile.BASE) *
            SECTIONS_PER_DENSITY_SET
        check(baseSetOffset == 24) { "BASE(280dpi) 는 두 번째 밀도 세트여야 한다 — 실제 오프셋=$baseSetOffset" }

        // 앵커 1 — HOME Light "폰트 크기" chrome-label (패널 중첩, 다중 appendLine 경로).
        val homeLight = chromeStages[
            baseSetOffset + DesignPreviewChromeMockupGenerator.ChromeStageVariant.HOME_DEFAULT.ordinal * 2
        ]
        val firstLabel = homeLight.flatten().first { "chrome-label" in it.classes }
        assertWithMessage("HOME Light 첫 chrome-label 실효 x").that(effectiveLeft(firstLabel)).isEqualTo(2567.25)

        // 앵커 2 — 마지막 스와치(기점 순회 emit 경로). D8=C·D11=A 인라인 팔레트 4슬롯
        // `Arrangement.SpaceEvenly` 미러값 — n=4, slotDp=48, gap=(208−192)/5=3.2 → 3번째
        // 프리셋(4번째 슬롯은 `chrome-color-trigger` 별도 class 라 chrome-swatch 밖) 슬롯
        // left=16+3×3.2+2×48=121.6dp, 시각 오프셋(48−36)/2=6dp → 패널상대 127.6dp → 실효
        // (1451+127.6)×1.75 (생성기 산식 재유도 아닌 손계산 독립 리터럴). 3행×4색 상시 그리드
        // (justified 175.2dp)였던 이전 값은 이 pin 이 RED 로 봉인한다.
        val lastSwatch = homeLight.flatten().last { "chrome-swatch" in it.classes }
        assertWithMessage("HOME Light 마지막 chrome-swatch 실효 x").that(effectiveLeft(lastSwatch))
            .isEqualTo(2762.55)

        // 앵커 3 — LIBRARY appbar 내 icon-btn(단일 appendLine 중첩 subtree + class 오버레이 경로).
        // Library AppBar Import 아이콘 이원 모델(D51=A) — visual left = 1691−4−48+(48−40)/2 =
        // 1643dp → 실효 1643×1.75 (Editor AppBar trailing 산식과 동형 손계산).
        val libraryLight = chromeStages[
            baseSetOffset + DesignPreviewChromeMockupGenerator.ChromeStageVariant.LIBRARY.ordinal * 2
        ]
        val importIconBtn = libraryLight.flatten().first { "chrome-icon-btn" in it.classes }
        assertWithMessage("LIBRARY appbar icon-btn 실효 x").that(effectiveLeft(importIconBtn))
            .isEqualTo(2875.25)

        // 앵커 4 — 갤러리 .color-grid 실효 우단(grid-template-columns 폭 파생 경로, R9 — 밀도
        // 무관, 갤러리는 상시 기준점).
        val galleryLight = galleryStages[0]
        val colorGrid = galleryLight.flatten().first { "color-grid" in it.classes }
        val derivedWidth = deriveClassGridWidth("color-grid")
        val effectiveRight = requireNotNull(effectiveLeft(colorGrid)) + derivedWidth
        assertWithMessage(".color-grid 실효 우단").that(effectiveRight).isEqualTo(2860.00)

        // 앵커 5(비기본점 신설) — 420dpi(다섯 번째·마지막 세트, 로컬 오프셋 96) LIBRARY appbar
        // Import 아이콘. visual left = 1127(420dpi logicalWidthDp) − 4 − 48 + (48−40)/2 = 1079dp
        // → 실효 1079 × 2.625(s) = 2832.375 → 2 소수 반올림 2832.38(앵커 3 과 동형 손계산).
        val library420Set = 4 * SECTIONS_PER_DENSITY_SET
        val library420Light = chromeStages[
            library420Set + DesignPreviewChromeMockupGenerator.ChromeStageVariant.LIBRARY.ordinal * 2
        ]
        val importIconBtn420 = library420Light.flatten().first { "chrome-icon-btn" in it.classes }
        assertWithMessage("420dpi LIBRARY appbar icon-btn 실효 x").that(effectiveLeft(importIconBtn420))
            .isEqualTo(2832.38)
    }

    /**
     * [className] 의 CSS 규칙에서 `grid-template-columns`/`gap` 값을 추출해
     * [PreviewHtmlBoxParser.deriveGridColumnsWidth] 로 폭을 파생한다 — 게이트는 파생 결과만
     * 소비할 뿐 파생 로직 자체는 파서 파일에 위치한다(SRP).
     */
    private fun deriveClassGridWidth(className: String): Double {
        val block = Regex("""\.${Regex.escape(className)}\s*\{([^}]*)}""").find(styleBlock)?.groupValues?.get(1)
            ?: error("$className CSS 블록을 찾지 못했다")
        val columns = Regex("""grid-template-columns:\s*([^;]+);""").find(block)?.groupValues?.get(1)?.trim()
            ?: error("$className 에 grid-template-columns 선언이 없다")
        val gap = Regex("""gap:\s*([0-9.]+)px;""").find(block)?.groupValues?.get(1)?.toDouble()
            ?: error("$className 에 gap 선언이 없다")
        return PreviewHtmlBoxParser.deriveGridColumnsWidth(columns, gap)
    }

    @Test
    fun `CT-4 positioned 검출 완전성 — CSS position 보유 콘텐츠 class 전건이 검출 가능하다`() {
        // 규칙 선택자가 `.viewer-chrome .stage--ds-{D} .chrome-X {` 형 ds 스코프 접두를
        // 가질 수 있어, 여는 행 맨 앞 토큰이 아니라 `{` 바로 앞의 마지막 leaf 토큰을 캡처한다
        // (접두 세그먼트는 비capture 그룹으로 0개 이상 건너뛴다 — 단일 토큰 규칙도 계속 매치).
        val positionedClasses = Regex(
            """(?m)^(?:\.[\w-]+(?::[\w-]+)?\s+)*\.([a-zA-Z0-9-]+)(?::[a-zA-Z-]+)?\s*\{([^{}]*)}"""
        )
            .findAll(styleBlock)
            .filter { Regex("""position:\s*(absolute|relative)""").containsMatchIn(it.groupValues[2]) }
            .map { it.groupValues[1] }
            .toSet()
            // "stage" 자체는 프레임 루트(스테이지 컨테이너)이고 파서는 <section> 태그를 Box 로
            // 만들지 않는다 — Box 트리에 나타나지 않는 것이 정상이라 스캔 대상에서 제외한다.
            .minus("stage")
            .filterNot { it.startsWith("viewer-") }

        val tagWithClass = Regex("""<(?:div|span|h2|h3)\s+class="([^"]*)"([^>]*)>""")
        val classHasInlineCoord = mutableMapOf<String, MutableList<Boolean>>()
        for (match in tagWithClass.findAll(generatedHtml)) {
            val classes = match.groupValues[1].split(Regex("""\s+""")).filter { it.isNotEmpty() }
            val hasCoord = Regex("""style="[^"]*\b(left|top|right)\s*:""").containsMatchIn(match.groupValues[2])
            for (cls in classes) {
                classHasInlineCoord.getOrPut(cls) { mutableListOf() }.add(hasCoord)
            }
        }

        val undetectable = positionedClasses.filterNot { cls ->
            cls in CLASS_GEOMETRY ||
                (classHasInlineCoord[cls]?.isNotEmpty() == true && classHasInlineCoord[cls]!!.all { it })
        }
        assertWithMessage(
            "검출 불가 positioned class(인라인 좌표 없음 + 테이블 미등재): $undetectable — " +
                "새 CSS-only positioned 컨테이너를 추가했다면 CLASS_GEOMETRY_TABLE 등재가 선행 조건이다"
        ).that(undetectable).isEmpty()
    }
}
