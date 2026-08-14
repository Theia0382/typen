package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertWithMessage
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.mozilla.javascript.Context
import org.mozilla.javascript.Scriptable
import java.io.File

/**
 * 커밋본 `docs/design-preview/index.html` 에서 `<script id="geometry-engine">` 블록 텍스트를
 * byte 단위로 추출한다 — EN-1/EN-3/EN-4/EN-5/EN-6/EN-8/EN-9 게이트가 공유하는 단일 추출
 * 경로다(추출 로직 중복 제거, SSoT).
 */
internal object GeometryEngineBlockExtractor {

    /** 커밋본 전문을 읽는다 — [DesignPreviewGeneratorTest] 가 선행 실행되어 최신 상태임을 전제. */
    fun committedHtml(): String {
        val file = File(DesignPreviewFontEmbed.findRepoRoot(), "docs/design-preview/index.html")
        check(file.exists()) { "커밋본 index.html 이 없다 — DesignPreviewGeneratorTest 선행 실행 필요" }
        return file.readText(Charsets.UTF_8)
    }

    /** [html] 에서 `<script id="geometry-engine">` 블록 내부 텍스트만 잘라낸다(태그 자체는 제외). */
    fun extractEngineBlock(html: String = committedHtml()): String {
        val start = html.indexOf("<script id=\"geometry-engine\">")
        check(start >= 0) { "geometry-engine 스크립트 블록을 찾지 못했다" }
        val contentStart = html.indexOf('>', start) + 1
        val end = html.indexOf("</script>", contentStart)
        check(end >= 0) { "geometry-engine 스크립트 블록 종료를 찾지 못했다" }
        return html.substring(contentStart, end)
    }
}

/**
 * `GEO.typescale` 데이터 리터럴 블록(`typescale: { "role":[v0,...,v8], ... },`)을 role별 dp
 * 배열([Double.toString] 라운드트립 그대로)로 파싱한다 — [DesignPreviewGeoCssTypescaleCrossGateTest]
 * (emit-emit 대조)와 [DesignPreviewLineBoxDeviceAnchorGateTest](1급 실측 앵커 대조)가 공유하는
 * 단일 추출 경로다(파싱 로직 중복 제거, SSoT — 두 게이트가 서로 다른 파서를 쓰면 한쪽만 파싱
 * 결함을 안고도 다른 쪽이 GREEN 을 유지하는 사각이 생긴다).
 */
internal object GeoTypescaleParser {

    /** [engineBlock] 에서 `GEO.typescale` 블록을 잘라 role → dp 9배열([DesignPreviewProfile.FONT_SCALES] 순서)로 파싱한다. */
    fun parse(engineBlock: String): Map<String, List<Double>> {
        val blockStart = engineBlock.indexOf("typescale: {")
        check(blockStart >= 0) { "GEO.typescale 리터럴 블록 시작을 찾지 못했다" }
        val blockEnd = engineBlock.indexOf("\n  },", blockStart)
        check(blockEnd >= 0) { "GEO.typescale 리터럴 블록 종료를 찾지 못했다" }
        val body = engineBlock.substring(blockStart, blockEnd)

        val entries = Regex(""""([a-z-]+)":\[([^\]]*)]""").findAll(body)
            .associate { m -> m.groupValues[1] to m.groupValues[2].split(",").map { it.trim().toDouble() } }
        check(entries.isNotEmpty()) { "GEO.typescale 역할별 배열을 하나도 파싱하지 못했다" }
        return entries
    }
}

/**
 * 커밋본 CSS `--md-sys-typescale-<role>-line-height` emit 을 파싱하는 공유 경로 —
 * [DesignPreviewGeoCssTypescaleCrossGateTest](emit-emit 대조)와
 * [DesignPreviewGeometryEngineVerticalCapacityGateTest](EN-3, 이 파서로 원천을 커밋 CSS emit 에
 * 고정 — 방침 2 ① 이행)이 공유하는 단일 추출 경로다(중복 제거 — 두 게이트가 서로 다른 파서를
 * 쓰면 한쪽만 파싱 결함을 안고도 다른 쪽이 GREEN 을 유지하는 사각이 생긴다).
 */
internal object CssTypescaleLineHeightParser {

    data class FsBlockKey(val fsToken: Int, val densityDpi: Int)

    private val LINE_HEIGHT_DECL_REGEX = Regex("""--md-sys-typescale-([a-z-]+)-line-height:\s*([0-9.]+px);""")
    private val SIZE_DECL_REGEX = Regex("""--md-sys-typescale-([a-z-]+)-size:\s*([0-9.]+px);""")

    /**
     * fs 오버라이드 블록 셀렉터 — 이 형상의 정의를 소비처마다 재타이핑하면 셀렉터 변경 시
     * 정의가 갈리므로 여기 한 곳에만 둔다([DesignPreviewFontScaleBlockGateTest]·
     * [DesignPreviewGeoCssTypescaleCrossGateTest] 가 이 상수를 공유한다).
     */
    val FS_BLOCK_REGEX = Regex("""(?m)^body\.viewer-fs-(\d+) \.viewer-chrome \.stage--ds-(\d+) \{([^}]*)}""")

    /** `:root { ... }` 블록 안의 `-line-height` 선언을 (role → "N.NNpx") 로 파싱한다. */
    fun parseRootLineHeights(html: String): Map<String, String> {
        val start = html.indexOf(":root {")
        check(start >= 0) { ":root 블록 시작을 찾지 못했다" }
        val end = html.indexOf("\n}", start)
        check(end >= 0) { ":root 블록 종료를 찾지 못했다" }
        val body = html.substring(start, end)
        return LINE_HEIGHT_DECL_REGEX.findAll(body).associate { it.groupValues[1] to it.groupValues[2] }
    }

    /**
     * `body.viewer-fs-{F} .viewer-chrome .stage--ds-{D} { ... }` 블록 전수를 (fs,ds) →
     * (role → "N.NNpx") 로 파싱한다 — 블록 본문은 단순 변수 선언만 담아 중괄호 중첩이 없으므로
     * `[^}]*` 로 안전하다.
     */
    fun parseFontScaleBlocks(html: String): Map<FsBlockKey, Map<String, String>> =
        FS_BLOCK_REGEX.findAll(html).associate { m ->
            val fsToken = m.groupValues[1].toInt()
            val densityDpi = m.groupValues[2].toInt()
            val vars = LINE_HEIGHT_DECL_REGEX.findAll(m.groupValues[3]).associate { it.groupValues[1] to it.groupValues[2] }
            FsBlockKey(fsToken, densityDpi) to vars
        }

    /**
     * `body.viewer-fs-{F} .viewer-chrome .stage--ds-{D} { ... }` 블록 전수를 (fs,ds) →
     * (role → "N.NNpx") 로 파싱한다 — 값은 `-size`(폰트 크기) 선언이다. 브라우저가 실제로
     * 받는 값은 이 2자리 리터럴이므로, 근사 오차를 병산하는 축은 `spToPx` 원시 곱이 아니라
     * 이 값을 입력으로 써야 수기 산정과 기계 산정이 같은 모델을 쓴다.
     */
    fun parseFontScaleBlockSizes(html: String): Map<FsBlockKey, Map<String, String>> =
        FS_BLOCK_REGEX.findAll(html).associate { m ->
            val fsToken = m.groupValues[1].toInt()
            val densityDpi = m.groupValues[2].toInt()
            val vars = SIZE_DECL_REGEX.findAll(m.groupValues[3]).associate { it.groupValues[1] to it.groupValues[2] }
            FsBlockKey(fsToken, densityDpi) to vars
        }

    /** `:root { ... }` 블록 안의 `-size` 선언을 (role → "N.NNpx") 로 파싱한다. */
    fun parseRootSizes(html: String): Map<String, String> {
        val start = html.indexOf(":root {")
        check(start >= 0) { ":root 블록 시작을 찾지 못했다" }
        val end = html.indexOf("\n}", start)
        check(end >= 0) { ":root 블록 종료를 찾지 못했다" }
        val body = html.substring(start, end)
        return SIZE_DECL_REGEX.findAll(body).associate { it.groupValues[1] to it.groupValues[2] }
    }

    /** [pxString]("N.NNpx") 을 [Double] 로 변환한다 — fail-loud("px" 접미 없으면 형식 이상). */
    fun parsePx(pxString: String): Double {
        check(pxString.endsWith("px")) { "px 표기가 아니다: '$pxString'" }
        return pxString.removeSuffix("px").toDouble()
    }
}

/**
 * 밀도별 Editor 패널 세로 예산(dp) — 의도 상태 파생값 `logicalHeightDp(d) − appBarBandDp(d)`
 * (DS2 keystone 표의 `panelHeightPx ÷ 배율` 과 동일 원장). DS5b(`DesignPreviewDensitySetGateTest`)와
 * EN-3 축②(`DesignPreviewGeometryEngineTextRoleCoverageGateTest`)가 공유하는 단일 정의다 —
 * 판정 기준 값의 이원 보유는 한쪽만 갱신되는 drift 를 만들므로 여기 한 곳에서만 유지한다.
 *
 * **계급 — 2급 성격(실기기 앵커 아님)**: 이 표는 생산측([DesignPreviewChromeMockupGenerator]
 * `EDITOR_PANEL_HEIGHT_DP` — 전고 − 상태바+AppBar 밴드)과 **동일 산식을 공유**하므로, 이 값을
 * 소비하는 판정 축(DS5b·EN-3 축②)은 "정합 대조"가 아니라 "정의 일치 확인"이다("생성기 private
 * 상수를 재유도하지 않는 독립 판정 기준 지위"는 파생 전환과 함께 소멸했다). 인셋 이중 계상이
 * 해소된 이후 실기기에서 실측한 패널 top(280dpi 165px/420dpi 247px, bottom 인셋 0 실측 포함)이
 * appBarBandDp(94.286dp/94.095dp)와 px 수준에서 정확히 일치한다 — 이 표의 값(961.714dp/609.905dp)은
 * 그 실측 위에서 산식으로 파생된 것이지 그 자체가 실측치는 아니다. 실기기 대조는 별도 축(V-M1″)이
 * 전담한다.
 */
internal val EDITOR_PANEL_HEIGHT_DP_TABLE: Map<Int, Double> =
    DesignPreviewProfile.DISPLAY_PROFILES.associate { profile ->
        profile.densityDpi to
            (profile.logicalHeightDp - DesignPreviewGeometryReference.appBarBandDp(profile.densityDpi))
    }

@Serializable
internal data class JsRowText(val r: String, val l: String? = null)

/**
 * [RowElement.nestedCells] 하나의 GEO 노출 — [NestedCell.childIndex]([ci])와
 * [NestedCell.heightMode] 압축 문자열([m], 현재 `"r"`=`ROW` 단일).
 */
@Serializable
internal data class JsNestedCell(val ci: Int, val m: String)

/**
 * 행이 emit 한 패널-직속 자식 div 하나의 GEO 노출 — [RowElement.ordinal]([o])·
 * [RowElement.dyDp]([dy])·[RowElement.heightMode] 를 압축 문자열로 인코딩한 [m]("n"=`None`,
 * "r"=`Row`, "t:<role>"=`Text(role)`, "s"=`SwitchRowSpecial` — switchRow 4요소 전용, apply()
 * 가 별도 산식으로 처리하므로 이 문자열 자체를 소비하지 않는다)로 구성된다. [k]([RowRecord.kind])
 * 와 무관하게 **모든 행**이 자신이 등록한 요소 전수를 이 배열로 노출한다("(라) apply 전 요소
 * 전파"의 데이터 기반 — `addr`/`titleAddr`/`subAddr` 처럼 특정 kind 로 노출을 제한하지 않는다).
 * [kids] 는 [RowElement.nestedCells] 노출 — 없으면 빈 목록(segmented 외 대다수 요소).
 * [gr] 은 [RowElement.gridRowIndex] 노출 — 격자 셀만 0 이 아니고, 실 오프셋은
 * `dy + gr x (행 높이(fs) + 격자 행간)` 이다(격자 셀 높이 성장 추종).
 */
@Serializable
internal data class JsElement(
    val o: Int,
    val dy: Double,
    val m: String,
    val kids: List<JsNestedCell> = emptyList(),
    val gr: Int = 0
)

/**
 * `n` 은 이 행이 emit 한 패널-직속 자식 div 총수([RowRecord.elements] 크기 그대로) — 성장
 * 여부·주소화 여부와 무관하게 실 DOM 등록 개수를 노출해, EN-4 가 GEO 등록 총량과 실 DOM 직속
 * 자식 총수를 대조할 수 있게 한다. `addr`(단일 요소 주소, -1 은 미주소)/`titleAddr`+`subAddr`
 * (switchRow 전용)는 positional order-manifest 서수 — `apply()` 가 `panelEl.children[addr]`
 * 로 직접 해석한다(EN-4/EN-6 이 소비하는 레거시 축소 노출). [els] 는 그 상위 집합 —
 * [RowRecord.elements] 전수를 kind 무관하게 노출하는 전 요소 노출이다(EN-8 이 소비).
 */
@Serializable
internal data class JsRow(
    val k: String,
    val g: Boolean,
    val c: String,
    val texts: List<JsRowText>,
    val minH: Double,
    val fix: Double,
    val gap: Double,
    val n: Int = 0,
    val addr: Int = -1,
    val titleAddr: Int = -1,
    val subAddr: Int = -1,
    val els: List<JsElement> = emptyList()
)

@Serializable
internal data class JsSection(
    val s: Double? = null,
    val mode: String,
    val pad: Double? = null,
    val centerY: Double? = null,
    val tabs: List<JsRow>? = null,
    val rows: List<JsRow>? = null
)

/** [JsElement.kids] 원소별 `compute()` 산출 — [ci] 는 [JsNestedCell.ci] 그대로, [height] 는 이미 `section.s` 로 스케일된 px(현재 ROW 단일 모드 — 소속 행 높이 rh×s 균일 기입). */
@Serializable
internal data class JsComputedNestedCell(val ci: Int, val height: Double)

/** [JsRow.els] 의 원소별 `compute()` 산출 — [top]/[height]는 이미 `section.s` 로 스케일된 px, [o] 는 [JsElement.o] 그대로(주소 재해석 없이 바로 소비). [height] 는 `None` 모드 요소는 `null`("top 만 재기입"). [kids] 는 [JsElement.kids] 산출 — 없으면 빈 목록. */
@Serializable
internal data class JsComputedElement(
    val o: Int,
    val top: Double,
    val height: Double? = null,
    val kids: List<JsComputedNestedCell> = emptyList()
)

@Serializable
internal data class JsComputedRow(
    val top: Double,
    val height: Double,
    val titleTop: Double? = null,
    val titleH: Double? = null,
    val subTop: Double? = null,
    val subH: Double? = null,
    val titleLineHeight: Double? = null,
    val subLineHeight: Double? = null,
    val trackTop: Double? = null,
    val thumbTop: Double? = null,
    val els: List<JsComputedElement> = emptyList()
)

@Serializable
internal data class JsComputedSection(val bandH: Double? = null, val rows: List<JsComputedRow>)

/**
 * 커밋본에서 추출한 `geometry-engine` 블록을 Rhino 로 1회 평가하고, `GEO.sections`/
 * `DocunoteGeometryEngine.compute(fsToken)` 을 JVM 값(kotlinx.serialization 역직렬화)으로
 * 가교한다 — EN-1/EN-3/EN-4/EN-6/EN-9 가 공유하는 추출→평가→역직렬화 경로다(중복 제거).
 * EN-9 는 이 브릿지의 `provenance` 프로퍼티(GEO 최상위 provenance 코드 표)를 소비한다.
 *
 * `compute()` 만 호출한다 — `apply()` DOM 재기입은 이 브릿지의 대상이 아니다. `apply()` 의
 * 실행 봉인은 EN-8(`DesignPreviewGeometryEngineApplyStubGateTest` 의 [DomStubApplyHarness]
 * DOM 스텁)이 담당하고, 라이브 브라우저 DOM 정합의 1차 게이트는 여전히 브라우저 재열람이다.
 */
internal class RhinoGeometryEngineBridge private constructor(
    private val context: Context,
    private val scope: Scriptable
) {
    private val json = Json { ignoreUnknownKeys = true }

    /** `GEO.sections` 전문(밀도-major/변형-minor 순서, 60항목) — 최초 접근 시 1회만 evaluate. */
    val sections: List<JsSection> by lazy {
        val raw = context.evaluateString(scope, "JSON.stringify(GEO.sections);", "geo-sections", 1, null) as String
        json.decodeFromString(raw)
    }

    /**
     * `GEO.provenance` 전문(rowId → fs 토큰 순 9자 코드 문자열, D86=A) — 최초 접근 시 1회만
     * evaluate.
     */
    val provenance: Map<String, String> by lazy {
        val raw = context.evaluateString(scope, "JSON.stringify(GEO.provenance);", "geo-provenance", 1, null) as String
        json.decodeFromString(raw)
    }

    /** `DocunoteGeometryEngine.compute(fsToken)` 산출(섹션 순서, static 섹션은 `null`). */
    fun compute(fsToken: Int): List<JsComputedSection?> {
        val raw = context.evaluateString(
            scope,
            "JSON.stringify(DocunoteGeometryEngine.compute($fsToken));",
            "compute-call",
            1,
            null
        ) as String
        return json.decodeFromString(raw)
    }

    companion object {
        /**
         * [engineBlockText] 를 Rhino 컨텍스트에서 1회 평가한 뒤 [block] 을 실행하고 컨텍스트를
         * 정리한다 — interpreted 모드(`optimizationLevel = -1`)로 런타임 bytecode 생성을 피한다.
         */
        fun <T> withEngine(
            engineBlockText: String = GeometryEngineBlockExtractor.extractEngineBlock(),
            block: (RhinoGeometryEngineBridge) -> T
        ): T {
            val context = Context.enter()
            try {
                context.optimizationLevel = -1
                val scope = context.initStandardObjects()
                context.evaluateString(scope, engineBlockText, "geometry-engine-extract", 1, null)
                return block(RhinoGeometryEngineBridge(context, scope))
            } finally {
                Context.exit()
            }
        }
    }
}

/**
 * EN-4/EN-6 공유 — [rows] 를 [computedRows] 와 나란히 순회하며, `switchRow` 는 제목/설명
 * top+height 를, 그 외 `addr` 보유 성장 행은 [boxAt] 이 그 서수로 해석한 박스의 top+height
 * 를 [entry] 의 해당 산출과 formatPx 양자화 문자열 동등으로 대조한다. 두 게이트가 각자
 * 재유도하던 동형 비교 로직(switchRow 4필드 + generic 2필드)을 단일 정의로 합친 것 — 대조한
 * 요소 수를 반환하며, 이 반환값이 호출부의 정확 총량 pin(EN-4 350·EN-6 740)을 구성한다.
 *
 * [requireAddressed] 가 `true` 면 `switchRow` 가 아니면서 `addr` 가 없는 행을 즉시 실패시킨다
 * (centeredBlock 스코프처럼 그 컨텍스트의 전 행이 주소를 보유해야 하는 불변식을 봉인할 때
 * 사용 — toolbarPanel 콘텐츠 행처럼 주소 미노출 성장 행이 정상 존재하는 스코프는 기본값
 * `false` 로 그 행을 건너뛴다).
 */
internal fun assertAddressedRowGeometryMatches(
    where: String,
    boxAt: (Int) -> PreviewHtmlBoxParser.Box,
    rows: List<JsRow>,
    computedRows: List<JsComputedRow>,
    requireAddressed: Boolean = false
): Int {
    var checked = 0
    rows.forEachIndexed { rowIndex, row ->
        val entry = computedRows[rowIndex]
        val rowWhere = "$where row=$rowIndex(${row.k})"
        when {
            row.k == "switchRow" -> {
                // requireAddressed 스코프(centeredBlock — "전 행 주소 보유" 불변식)에서는
                // switchRow 도 예외 없이 주소를 보유해야 한다 — 이 분기가 requireAddressed
                // 검사보다 먼저 평가되므로 여기서 명시 단언해 불변식 강도를 보존한다.
                if (requireAddressed) {
                    assertWithMessage("$rowWhere 이 스코프의 switchRow 는 titleAddr/subAddr 를 보유해야 한다")
                        .that(row.titleAddr >= 0 && row.subAddr >= 0).isTrue()
                }
                val titleBox = boxAt(row.titleAddr)
                val subBox = boxAt(row.subAddr)
                assertWithMessage("$rowWhere switchRow title top 불일치")
                    .that(requireNotNull(titleBox.geometry.top).formatPx())
                    .isEqualTo(requireNotNull(entry.titleTop).formatPx())
                assertWithMessage("$rowWhere switchRow title height 불일치")
                    .that(requireNotNull(titleBox.geometry.height).formatPx())
                    .isEqualTo(requireNotNull(entry.titleH).formatPx())
                assertWithMessage("$rowWhere switchRow subtitle top 불일치")
                    .that(requireNotNull(subBox.geometry.top).formatPx())
                    .isEqualTo(requireNotNull(entry.subTop).formatPx())
                assertWithMessage("$rowWhere switchRow subtitle height 불일치")
                    .that(requireNotNull(subBox.geometry.height).formatPx())
                    .isEqualTo(requireNotNull(entry.subH).formatPx())
                checked += 2
            }
            row.addr >= 0 -> {
                val box = boxAt(row.addr)
                assertWithMessage("$rowWhere top 불일치")
                    .that(requireNotNull(box.geometry.top).formatPx())
                    .isEqualTo(entry.top.formatPx())
                assertWithMessage("$rowWhere height 불일치")
                    .that(requireNotNull(box.geometry.height).formatPx())
                    .isEqualTo(entry.height.formatPx())
                checked++
            }
            requireAddressed -> throw AssertionError("$rowWhere 에 addr 가 없다 — 이 스코프의 전 행은 주소를 보유해야 한다")
        }
    }
    return checked
}
