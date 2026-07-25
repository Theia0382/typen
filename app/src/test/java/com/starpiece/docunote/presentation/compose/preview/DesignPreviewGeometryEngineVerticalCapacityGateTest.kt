package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Test
import org.mozilla.javascript.Context
import java.io.File

/**
 * EN-3(세로 용량) 와 EN-3w(영구 RED-witness) — 커밋 산출물의 텍스트-역할 박스가 폰트 스케일
 * 성장분을 수용하는지 검증한다.
 *
 * (가) 순수 JUnit — 커밋본 `docs/design-preview/index.html` 을 직접 로드한다(Robolectric 비의존,
 * `DesignPreviewGeneratorTest` 가 이미 그 파일을 재생성·byte 동일성으로 봉인한 상태를 전제).
 *
 * **EN-3** 는 "박스 height ≥ lineCount(fs) × line-height(role,fs)" 불변식을 검사하는 가드다 —
 * 대상 데이터는 이 클래스가 발전하며 바뀌었다: 도입 시점(Stage 36 Step 1, 엔진 부재)에는 커밋
 * DOM 의 fs=1.0 리터럴을 그대로 fs≠1.0 요구값과 대조해 RED 를 실관측했다. 지금(Step 3)은
 * `geometry-engine` 블록을 커밋본에서 byte 추출해 Rhino 로 평가하고, `compute(fsToken)` 산출을
 * (1) 대표 스팟(switchRow 제목, fs=1.15/280dpi) 손계산 리터럴과, (2) 전 성장 행 × 45조합
 * 전수를 [DesignPreviewProfile.spToPx]/[ChromeFontScaleLineCounts] 로 독립 재계산한 요구값과
 * 대조해 GREEN 이다 — `compute()` 만 호출한다(`apply()` DOM 재기입은 이 스위트의 대상이
 * 아니다, §1.4.2 seam).
 *
 * **EN-3w** 는 별도의 영구(committed) 위반-단언 테스트다 — 동결된 커밋 DOM 리터럴(fs=1.0)이
 * fs≠1.0 요구값에 못 미친다는 사실 자체를 단언한다. 커밋 DOM 이 기준점 리터럴을 유지하는 한
 * (Preview 규약 C7 — 기준점은 bit-동일) 이 단언은 영구히 성립하므로, "엔진이 왜 필요한가"의
 * 근거가 developer 의 일회성 기록이 아니라 재실행 가능한 커밋 아티팩트로 남는다.
 */
class DesignPreviewGeometryEngineVerticalCapacityGateTest {

    private val committedHtml: String by lazy {
        val file = File(DesignPreviewFontEmbed.findRepoRoot(), "docs/design-preview/index.html")
        assertWithMessage("커밋본 index.html 이 없다 — DesignPreviewGeneratorTest 선행 실행 필요")
            .that(file.exists()).isTrue()
        file.readText(Charsets.UTF_8)
    }

    /** 밀도 160(배율 1.0)의 가상 프로파일 — sp→dp 순수 변환만 얻기 위한 도구. */
    private val dpOnlyProfile = DesignPreviewDisplayProfile(160)

    private fun lineHeightDp(sp: Double, fs: Double): Double =
        DesignPreviewProfile.spToPx(sp, fs, dpOnlyProfile)

    /**
     * DRAW 스위치 0(Section 0, "손글씨 입력 모드") 제목 박스의 280dpi 커밋 리터럴 — 고정
     * `class="chrome-value"` div, fs=1.0 titleHeight(20dp)×1.75 = 35.00px
     * (`DesignPreviewChromeMockupGenerator.switchRow` 의 `titleHeight = 20.0` 리터럴 손전사,
     * 생성기 상수 재유도 아님).
     */
    private val switch0TitleBoxAt280 =
        "<div class=\"chrome-value\" style=\"left:28.00px; top:182.00px; width:259.00px; " +
            "height:35.00px;\">손글씨 입력 모드</div>"

    /**
     * fs=1.15/280dpi 에서 이 박스가 실제 필요로 하는 최소 높이(px) — bodyMedium(20sp) lineHeight
     * 를 [DesignPreviewProfile.spToPx] 로 독립 재계산한 값(생성기/커밋 리터럴 어느 쪽도 재유도
     * 하지 않는다). 손계산: 20sp → 21.8dp(비선형 스케일) × 1.75(280dpi 배율) = 38.15dp.
     */
    private val requiredHeightAt115x280 = lineHeightDp(20.0, 1.15) * DesignPreviewDisplayProfile(280).scalePxPerDp

    @Test
    fun `switchRow 제목 성장 격차 손계산이 35_00 대 38_15 로 재확인된다`() {
        assertThat(requiredHeightAt115x280).isWithin(0.005).of(38.15)
    }

    // ===== Rhino 추출-실행 인프라 =====

    private fun extractEngineBlock(html: String): String {
        val start = html.indexOf("<script id=\"geometry-engine\">")
        check(start >= 0) { "geometry-engine 스크립트 블록을 찾지 못했다" }
        val contentStart = html.indexOf('>', start) + 1
        val end = html.indexOf("</script>", contentStart)
        check(end >= 0) { "geometry-engine 스크립트 블록 종료를 찾지 못했다" }
        return html.substring(contentStart, end)
    }

    @Serializable
    private data class JsRowText(val r: String, val l: String? = null)

    @Serializable
    private data class JsRow(
        val k: String,
        val g: Boolean,
        val c: String,
        val texts: List<JsRowText>,
        val minH: Double,
        val fix: Double,
        val gap: Double,
        val cls: String? = null,
        val idx: Int = -1,
        val subIdx: Int = -1
    )

    @Serializable
    private data class JsSection(
        val s: Double? = null,
        val mode: String,
        val pad: Double? = null,
        val centerY: Double? = null,
        val tabs: List<JsRow>? = null,
        val rows: List<JsRow>? = null
    )

    @Serializable
    private data class JsComputedRow(
        val top: Double,
        val height: Double,
        val titleTop: Double? = null,
        val titleH: Double? = null,
        val subTop: Double? = null,
        val subH: Double? = null
    )

    @Serializable
    private data class JsComputedSection(val bandH: Double? = null, val rows: List<JsComputedRow>)

    /** 커밋본에서 추출한 엔진 블록을 Rhino 로 1회 평가해 `GEO`/`DocunoteGeometryEngine` 전역을 로드한다. */
    private fun evaluateEngine(context: Context, scope: org.mozilla.javascript.Scriptable) {
        context.evaluateString(scope, extractEngineBlock(committedHtml), "geometry-engine-extract", 1, null)
    }

    private fun geoSectionsJson(context: Context, scope: org.mozilla.javascript.Scriptable): String =
        context.evaluateString(scope, "JSON.stringify(GEO.sections);", "geo-sections", 1, null) as String

    private fun computeJson(context: Context, scope: org.mozilla.javascript.Scriptable, fsToken: Int): String =
        context.evaluateString(
            scope,
            "JSON.stringify(DocunoteGeometryEngine.compute($fsToken));",
            "compute-call",
            1,
            null
        ) as String

    private val json = Json { ignoreUnknownKeys = true }

    /** 텍스트 슬롯 하나가 [fs]/[profile] 에서 필요로 하는 px 높이 — [ChromeFontScaleLineCounts] + [DesignPreviewProfile.spToPx] 독립 재계산. */
    private fun requiredTextHeightPx(text: JsRowText, fs: Double, profile: DesignPreviewDisplayProfile): Double {
        val lineCount = text.l?.let { lcRef ->
            ChromeFontScaleLineCounts.table.getValue(lcRef).getValue(fs.toFontScaleToken()).lineCount
        } ?: 1
        val sp = DesignPreviewGeometryReference.ROLE_LINE_HEIGHT_SP.getValue(text.r)
        return lineCount * DesignPreviewProfile.spToPx(sp, fs, profile)
    }

    private fun requiredRowHeightPx(row: JsRow, fs: Double, profile: DesignPreviewDisplayProfile): Double {
        if (!row.g) return row.fix * profile.scalePxPerDp
        val combined = if (row.c == "max") {
            row.texts.maxOf { requiredTextHeightPx(it, fs, profile) }
        } else {
            row.texts.sumOf { requiredTextHeightPx(it, fs, profile) }
        }
        return maxOf(row.minH * profile.scalePxPerDp, combined)
    }

    /** GEO.sections 는 밀도-major/변형-minor 순서다(§1.3.2) — 12변형 × 인덱스 나눗셈. */
    private fun profileForSectionIndex(index: Int): DesignPreviewDisplayProfile =
        DesignPreviewProfile.DISPLAY_PROFILES[index / 12]

    /**
     * EN-3 — `compute(115)` 가 산출한 DRAW switch0 제목 박스(280dpi) 높이가 손계산 요구값과
     * 동등하다(38.15px). 섹션 인덱스 13 = 밀도 280(`DesignPreviewProfile.DISPLAY_PROFILES`
     * 인덱스 1) × 12변형 + `ChromeStageVariant.DRAW_DEFAULT`(인덱스 1) — GEO.sections 순서
     * 산식의 손전사(생성기 상수 재유도 아님).
     */
    @Test
    fun `EN-3 세로 용량 — switchRow 제목 박스가 fs=1_15 280dpi 요구 line-height 를 충족한다`() {
        val context = Context.enter()
        try {
            context.optimizationLevel = -1
            val scope = context.initStandardObjects()
            evaluateEngine(context, scope)

            val sections = json.decodeFromString<List<JsSection>>(geoSectionsJson(context, scope))
            val drawDefaultAt280SectionIndex = 13
            val section = sections[drawDefaultAt280SectionIndex]
            assertWithMessage("섹션 13 이 toolbarPanel 이 아니다 — GEO.sections 순서가 바뀌었다")
                .that(section.mode).isEqualTo("toolbarPanel")
            val switchRowIndex = requireNotNull(section.rows).indexOfFirst {
                it.k == "switchRow" && it.texts.first().l == "draw.switch0.title"
            }
            assertWithMessage("draw.switch0.title switchRow 를 GEO.sections[13] 에서 찾지 못했다")
                .that(switchRowIndex).isAtLeast(0)

            val computed = json.decodeFromString<List<JsComputedSection?>>(computeJson(context, scope, 115))
            val entry = requireNotNull(computed[drawDefaultAt280SectionIndex]).rows[switchRowIndex]

            assertWithMessage(
                "compute(115) 의 switchRow 제목 titleH(${entry.titleH}) 가 손계산 요구값" +
                    "($requiredHeightAt115x280) 과 다르다"
            ).that(requireNotNull(entry.titleH)).isWithin(0.001).of(requiredHeightAt115x280)

            assertWithMessage(
                "compute(115) 의 switchRow 제목 titleH(${entry.titleH}) 가 fs=1.15/280dpi 요구값" +
                    "($requiredHeightAt115x280 px) 미만이다"
            ).that(entry.titleH).isAtLeast(requiredHeightAt115x280)
        } finally {
            Context.exit()
        }
    }

    /**
     * EN-3 45조합 — `compute(fsToken)` 산출의 전 성장 행(switchRow/outlinedButton/dropdown/
     * segmented/tab, toolbarPanel+centeredBlock 스코프)이 45조합(fs 9 × ds 5) 전수에서
     * [requiredRowHeightPx] 독립 재계산 요구값 이상이다 — §1.5.2 가 명시하는 검출 표면(스코프
     * 누락·내부 텍스트 블록 누락·계급 C/D 면제 정당성)을 전 조합에서 기계 확인한다. 정상
     * 재기입 대상 내부에서는 이 대조가 산식 자기 대조(tautology, §1.5.2 문서화)이지만, 표 자체
     * (`ChromeFontScaleLineCounts`)·typescale 변환(`DesignPreviewProfile.spToPx`) 은 GEO 데이터
     * emit 원본과 무관하게 이 테스트가 독립적으로 재호출하므로 emit 값 손상(예: typescale
     * 테이블 오기재)은 여전히 검출된다.
     */
    @Test
    fun `EN-3 45조합 — 전 성장 행이 fs,ds 45조합 전수에서 line-height 요구값을 충족한다`() {
        val context = Context.enter()
        try {
            context.optimizationLevel = -1
            val scope = context.initStandardObjects()
            evaluateEngine(context, scope)

            val sections = json.decodeFromString<List<JsSection>>(geoSectionsJson(context, scope))
            var checkedGrowingRows = 0

            for (fs in DesignPreviewProfile.FONT_SCALES) {
                val fsToken = fs.toFontScaleToken()
                val computed = json.decodeFromString<List<JsComputedSection?>>(computeJson(context, scope, fsToken))

                for ((sectionIndex, section) in sections.withIndex()) {
                    if (section.mode == "static") continue
                    val profile = profileForSectionIndex(sectionIndex)
                    val computedSection = requireNotNull(computed[sectionIndex]) {
                        "섹션 $sectionIndex(fs=$fsToken) compute 결과가 null 이다"
                    }

                    if (section.mode == "toolbarPanel") {
                        val requiredBand = requireNotNull(section.tabs).maxOf { requiredRowHeightPx(it, fs, profile) }
                        assertWithMessage("섹션 $sectionIndex(fs=$fsToken) 탭 밴드 높이 부족")
                            .that(requireNotNull(computedSection.bandH)).isAtLeast(requiredBand - 0.001)
                        checkedGrowingRows++
                    }

                    val rows = section.rows ?: continue
                    for ((rowIndex, row) in rows.withIndex()) {
                        if (!row.g) continue
                        val entry = computedSection.rows[rowIndex]
                        if (row.k == "switchRow") {
                            val reqTitle = requiredTextHeightPx(row.texts[0], fs, profile)
                            val reqSub = requiredTextHeightPx(row.texts[1], fs, profile)
                            assertWithMessage("섹션 $sectionIndex 행 $rowIndex(fs=$fsToken) switchRow 제목 높이 부족")
                                .that(requireNotNull(entry.titleH)).isAtLeast(reqTitle - 0.001)
                            assertWithMessage("섹션 $sectionIndex 행 $rowIndex(fs=$fsToken) switchRow 설명 높이 부족")
                                .that(requireNotNull(entry.subH)).isAtLeast(reqSub - 0.001)
                        } else {
                            val req = requiredRowHeightPx(row, fs, profile)
                            assertWithMessage("섹션 $sectionIndex 행 $rowIndex(fs=$fsToken, kind=${row.k}) 높이 부족")
                                .that(entry.height).isAtLeast(req - 0.001)
                        }
                        checkedGrowingRows++
                    }
                }
            }

            assertWithMessage("검사된 성장 행(밴드 포함) 수가 0 이다 — 스코프 자체가 비어 vacuous-pass 위험")
                .that(checkedGrowingRows).isGreaterThan(0)
        } finally {
            Context.exit()
        }
    }

    /**
     * EN-3w — 영구 RED-witness. 동결 커밋 DOM(fs=1.0 리터럴)이 fs=1.15/280dpi 요구 line-height
     * 를 충족하지 못한다는 사실 자체를 단언한다(위반이 실재함을 확인하는 결함 문서화형 테스트).
     *
     * 이 메서드는 [switch0TitleBoxAt280] 이 커밋 DOM 에 fs=1.0 고정 리터럴로 남아있는 한 영구히
     * GREEN 이다 — 기하 엔진이 배선된 뒤에도(그 엔진은 `apply()` DOM 재기입 시점에만 height 를
     * 바꾸고, 이 테스트가 읽는 정적 커밋 리터럴 자체는 Preview 규약 C7 기준점 bit-동일 요구사항
     * 때문에 앞으로도 계속 35.00px 로 남는다). Stage 36 Step 1 시점의 pre-fix RED 관측
     * (`EN-3 세로 용량` 메서드가 이 시점에 RED)의 근거를 재현 가능한 커밋 아티팩트로 보존한다.
     */
    @Test
    fun `EN-3w RED-witness — 동결 커밋 DOM 은 fs=1_15 280dpi 요구 line-height 를 충족하지 못한다`() {
        assertWithMessage("커밋본에서 DRAW switch0 제목 박스(280dpi) 리터럴을 찾지 못했다")
            .that(committedHtml).contains(switch0TitleBoxAt280)

        val frozenHeight = 35.00

        assertWithMessage(
            "EN-3w 위반이 사라졌다 — 동결 커밋 리터럴($frozenHeight px) 이 fs=1.15/280dpi 요구값" +
                "($requiredHeightAt115x280 px) 을 충족한다. switch0 제목 박스의 fs=1.0 emit " +
                "height 상수(titleHeight=20.0dp)가 바뀌었다면 이 witness 를 의식적으로 갱신하라"
        ).that(frozenHeight).isLessThan(requiredHeightAt115x280)
    }
}
