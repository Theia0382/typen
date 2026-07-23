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
 * **축별 부분 검사(D25 일반화)**: width/height 가 부재한 박스는 해당 축을 anchor(좌표 존재 확인)만
 * 검사하고 상한 포함(anchor+길이 ≤ parent) 검사는 생략한다 — `.chrome-dialog`/`.chrome-menu`(height
 * 부재), `.chrome-badge`/`.stage-heading`/`.section-label`/`.color-grid`/`.shape-row`(width 부재)가
 * 이 규칙을 탄다. 이 한계는 in-flow 콘텐츠([PreviewHtmlBoxParser] 의 positioned 판별 KDoc)의 자연
 * 연장이다 — 명시 치수가 없는 축은 애초에 이 게이트가 다룰 수치 자체가 없다.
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
            "chrome-appbar",
            PreviewHtmlBoxParser.BoxGeometry(top = 0.0, left = 0.0),
            "top: 0; left: 0;"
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
        /** 프레임 폭(px) — 1691dp × 1.75 손계산 (생성기 상수 재유도 금지). */
        private const val FRAME_WIDTH_PX = 2959.25

        /** 프레임 높이(px) — 1056dp × 1.75 손계산. */
        private const val FRAME_HEIGHT_PX = 1848.00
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

    /** [box] 의 부모 폭 — 최근접 positioned 조상의 폭, 스테이지 직속이면 프레임 폭. */
    private fun parentWidth(box: PreviewHtmlBoxParser.Box): Double =
        box.parentChain.firstOrNull()?.width
            ?: FRAME_WIDTH_PX.takeIf { box.parentChain.isEmpty() }
            ?: error("부모 폭 부재 — CT-1 전제 위반(컨테이너는 폭을 가져야 함): ${box.classes}")

    /** [box] 의 부모 높이 — 최근접 positioned 조상의 높이, 스테이지 직속이면 프레임 높이. */
    private fun parentHeight(box: PreviewHtmlBoxParser.Box): Double =
        box.parentChain.firstOrNull()?.height
            ?: FRAME_HEIGHT_PX.takeIf { box.parentChain.isEmpty() }
            ?: error("부모 높이 부재 — CT-3 전제 위반(컨테이너는 높이를 가져야 함): ${box.classes}")

    private fun stageLabel(stage: PreviewHtmlBoxParser.StageBoxes): String =
        "stage${stage.stageIndex}(${if (stage.isChrome) "chrome" else "gallery"})"

    // ===== CT-1: 부모 층위 수평 containment — 전 산출물(갤러리 2 + chrome 24) =====

    @Test
    fun `CT-1 부모 층위 수평 containment 이 전 산출물에서 성립한다`() {
        val violations = mutableListOf<String>()
        val violatingStages = mutableSetOf<Int>()
        for (stage in stages) {
            for (box in stage.flatten()) {
                val parentW = parentWidth(box)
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
            for (box in stage.flatten()) {
                if (box.geometry.isRightAnchored) continue // 프레임 층위 제외(클래스 KDoc 근거)
                val effX = effectiveLeft(box) ?: continue
                if (effX < 0.0) {
                    violations += "${stageLabel(stage)} ${box.classes}: 실효x=$effX < 0"
                    violatingStages += stage.stageIndex
                }
                val width = box.geometry.width
                if (width != null && effX + width > FRAME_WIDTH_PX) {
                    violations += "${stageLabel(stage)} ${box.classes}: " +
                        "실효x=$effX + width=$width > $FRAME_WIDTH_PX"
                    violatingStages += stage.stageIndex
                }
            }
        }
        assertWithMessage(
            "CT-2 위반 섹션 수=${violatingStages.size}, 위반 박스 수=${violations.size}, " +
                "예시(최대 5건):\n${violations.take(5).joinToString("\n")}"
        ).that(violations).isEmpty()
    }

    // ===== CT-3: 수직 containment — chrome 24섹션 한정(D23=B, 갤러리 수직은 F-2 존치) =====

    @Test
    fun `CT-3 부모·프레임 층위 수직 containment 이 chrome 스테이지에서 성립한다`() {
        val violations = mutableListOf<String>()
        val violatingStages = mutableSetOf<Int>()
        for (stage in chromeStages) {
            for (box in stage.flatten()) {
                val parentH = parentHeight(box)
                val top = box.geometry.top
                if (top != null) {
                    if (top < 0.0) {
                        violations += "${stageLabel(stage)} ${box.classes}: top=$top < 0"
                        violatingStages += stage.stageIndex
                    }
                    val height = box.geometry.height
                    if (height != null && top + height > parentH) {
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
                    val height = box.geometry.height
                    if (height != null && effY + height > FRAME_HEIGHT_PX) {
                        violations += "${stageLabel(stage)} ${box.classes}: " +
                            "실효y=$effY + height=$height > $FRAME_HEIGHT_PX"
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

    // ===== class 기하 테이블 — CSS drift pin (D24=A) =====

    @Test
    fun `class 기하 테이블 10종의 CSS 근거 리터럴이 drift 없이 존재한다`() {
        for (pin in CLASS_GEOMETRY_TABLE) {
            assertWithMessage("${pin.className} 의 CSS pin 을 찾지 못했다 — CSS 규칙이 변경되었을 수 있다")
                .that(generatedHtml).contains(pin.cssLiteralPin)
        }
    }

    // ===== CT-4: 게이트 자기 무결성 =====

    @Test
    fun `CT-4 섹션 수는 갤러리 2 + chrome 24 = 26 이다`() {
        assertThat(stages).hasSize(26)
        assertThat(galleryStages).hasSize(2)
        assertThat(chromeStages).hasSize(24)
    }

    @Test
    fun `CT-4 파싱된 positioned 박스 총수가 보수적 하한을 상회한다`() {
        val total = stages.sumOf { it.flatten().size }
        // 보수적 하한 — chrome 24섹션 × 최소 십수 박스 수준의 손확정 리터럴(산출물 정확 개수
        // 재유도 아님). 빈 파싱·파서 조기 종료 false-green 을 차단한다.
        assertWithMessage("파싱된 박스 총수=$total").that(total).isAtLeast(500)
    }

    @Test
    fun `CT-4 양성 실효좌표 앵커 4건 — 상이한 오프셋 합산 경로를 각각 값으로 입증한다`() {
        // 앵커 1 — HOME Light "폰트 크기" chrome-label (패널 중첩, 다중 appendLine 경로).
        val homeLight = chromeStages[
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.HOME_DEFAULT.ordinal * 2
        ]
        val firstLabel = homeLight.flatten().first { "chrome-label" in it.classes }
        assertWithMessage("HOME Light 첫 chrome-label 실효 x").that(effectiveLeft(firstLabel)).isEqualTo(2567.25)

        // 앵커 2 — 마지막 스와치(기점 순회 emit 경로). `Arrangement.SpaceEvenly` 미러값 —
        // n=4, gap=(208−144)/5=12.8 → 마지막 left 패널상대 175.2dp → 실효 (1451+175.2)×1.75
        // (생성기 산식 재유도 아닌 손계산 독립 리터럴 — Planning §4.6.1).
        val lastSwatch = homeLight.flatten().last { "chrome-swatch" in it.classes }
        assertWithMessage("HOME Light 마지막 chrome-swatch 실효 x").that(effectiveLeft(lastSwatch))
            .isEqualTo(2845.85)

        // 앵커 3 — LIBRARY appbar 내 icon-btn(단일 appendLine 중첩 subtree + class 오버레이 경로).
        // Library AppBar Import 아이콘 이원 모델(D51=A) — visual left = 1691−4−48+(48−40)/2 =
        // 1643dp → 실효 1643×1.75 (Editor AppBar trailing 산식과 동형 손계산, Planning §4.6.1).
        val libraryLight = chromeStages[
            DesignPreviewChromeMockupGenerator.ChromeStageVariant.LIBRARY.ordinal * 2
        ]
        val importIconBtn = libraryLight.flatten().first { "chrome-icon-btn" in it.classes }
        assertWithMessage("LIBRARY appbar icon-btn 실효 x").that(effectiveLeft(importIconBtn))
            .isEqualTo(2875.25)

        // 앵커 4 — 갤러리 .color-grid 실효 우단(grid-template-columns 폭 파생 경로, R9).
        val galleryLight = galleryStages[0]
        val colorGrid = galleryLight.flatten().first { "color-grid" in it.classes }
        val derivedWidth = deriveClassGridWidth("color-grid")
        val effectiveRight = requireNotNull(effectiveLeft(colorGrid)) + derivedWidth
        assertWithMessage(".color-grid 실효 우단").that(effectiveRight).isEqualTo(2860.00)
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
        val positionedClasses = Regex("""(?m)^\.([a-zA-Z0-9-]+)[^{}]*\{([^{}]*)}""")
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
