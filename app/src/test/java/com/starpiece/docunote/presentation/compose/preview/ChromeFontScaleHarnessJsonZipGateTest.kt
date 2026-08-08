package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Test

/**
 * `ChromeFontScaleLineCountHarnessTest`(androidTest) 가 실기기 세션에서 채취해
 * `app/src/test/resources/chrome-font-scale-line-counts.json` 으로 커밋한 결과를, 이 test
 * 소스셋에서 classpath 로 로드해 [ChromeFontScaleLineCounts.table] 과 상시 zip 대조한다.
 *
 * 이 게이트가 필요한 이유 — 하니스 JSON 값을 표로 손전사하는 patch 작업은 그 자체로
 * 전사 오탈 위험을 안는다. 이 파일은 그 전사를 커밋된 JSON(2차 독립 원천, 실기기 세션의 직접
 * 산출물)과 상시(기기 없이) 재대조해 tolerance 0 으로 봉인한다 — 표가 바뀌어도, JSON 이
 * 바뀌어도, 둘이 갈라지면 즉시 RED 다.
 *
 * # 커버 범위
 *
 * JSON 은 [HarnessJsonBody.rowIds] 20행(androidTest 계측 18 + 이미 확정 2)만 담는다 —
 * 나머지 9행(`MANUAL_CAPTURE_ROW_IDS`, 실기기 수동 screencap 판독)은 계측 하니스의 산출이
 * 아니라 사람이 화면을 읽어 확정한 값이라 이 JSON 의 대상이 아니다. 그 사각이 무음으로 넓어지지
 * 않도록, 잔여 집합이 정확히 그 9행이고 표 안에서 원천이
 * [GeometryCellProvenance.DEVICE_OBSERVED] 로 구분돼 있음을 이 파일이 함께 pin 한다
 * (곡선 형태 자체는 [ChromeFontScaleMonotonicityGateTest]/probe census pin 이 방어한다).
 *
 * # 헤더 메타 ↔ 상수 결속
 *
 * `fixtureWidthDp`/`fsTokens`/`rowIds`/`captureAssignment` 4항을 이 소스셋의 독립 SSoT
 * (`TOOLBAR_WIDTH_DP`·`DesignPreviewProfile.FONT_SCALES`·`ChromeFontScaleLineCounts.table` 키
 * 집합)와 대조한다 — `ChromeFontScaleHarnessSourceDriftGateTest` 가 하니스 **소스 텍스트**를
 * 정규식으로 파싱해 같은 SSoT 와 대조하는 것과는 독립된 2차 결속이다(원천이 소스 텍스트가
 * 아니라 커밋된 산출물 JSON).
 */
class ChromeFontScaleHarnessJsonZipGateTest {

    @Serializable
    private data class CaptureAssignment(
        val androidTestRowIds: List<String>,
        val manualCaptureRowIds: List<String>,
        val alreadyConfirmedRowIds: List<String>,
        val manualCaptureRequiredCombo: String
    )

    @Serializable
    private data class Witness(
        val lineCountAxis: Map<String, List<Int>>,
        val continuousAxisSpValuesDp: Map<String, List<Double>>
    )

    @Serializable
    private data class HarnessJsonBody(
        val fixtureWidthDp: Double,
        val fsTokens: List<Int>,
        val rowIds: List<String>,
        val captureAssignment: CaptureAssignment,
        val positiveControl: Map<String, Map<String, Int>>,
        val witness: Witness,
        val body: Map<String, List<Int>>,
        val gridRowCount: List<Int>,
        val boxHeightPx: Map<String, List<Int>>
    )

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * classpath 로 리소스를 로드한다 — `app/src/test/resources/` 에 두면 Gradle 이 test 클래스패스
     * 루트로 복사하므로 파일명만으로 조회 가능하다. **부재 시 즉시 RED**(스킵 금지, fail-loud) —
     * 이 게이트 신설 이후 JSON 미커밋 상태로의 회귀를 차단한다.
     */
    private fun loadJsonText(): String {
        val stream = javaClass.classLoader?.getResourceAsStream("chrome-font-scale-line-counts.json")
            ?: error(
                "chrome-font-scale-line-counts.json 리소스를 classpath 에서 찾지 못했다 — " +
                    "app/src/test/resources/ 커밋 누락(스킵 금지, fail-loud)"
            )
        return stream.bufferedReader(Charsets.UTF_8).readText()
    }

    private fun loadHarnessJson(): HarnessJsonBody = json.decodeFromString(HarnessJsonBody.serializer(), loadJsonText())

    @Test
    fun `JSON 리소스가 classpath 에 존재하고 파싱된다`() {
        val parsed = loadHarnessJson()
        assertWithMessage("JSON body 가 비어있다").that(parsed.body).isNotEmpty()
    }

    @Test
    fun `헤더 메타 fixtureWidthDp 가 TOOLBAR_WIDTH_DP 와 tolerance 0 으로 일치한다`() {
        val parsed = loadHarnessJson()
        assertWithMessage("JSON fixtureWidthDp 가 생성기 TOOLBAR_WIDTH_DP 와 다르다 — 폭 SSoT 이탈")
            .that(parsed.fixtureWidthDp)
            .isEqualTo(DesignPreviewChromeMockupGenerator.TOOLBAR_WIDTH_DP)
    }

    @Test
    fun `헤더 메타 fsTokens 가 FONT_SCALES 파생 토큰과 순서까지 일치한다`() {
        val parsed = loadHarnessJson()
        val expected = DesignPreviewProfile.FONT_SCALES.map { it.toFontScaleToken() }
        assertWithMessage("JSON fsTokens 가 FONT_SCALES 파생 토큰과 다르다 — fs 토큰 SSoT 이탈")
            .that(parsed.fsTokens)
            .isEqualTo(expected)
    }

    @Test
    fun `헤더 메타 rowIds 가 정확히 20행(androidTest 18 + 확정 2)이고 captureAssignment 분담이 표 키 집합 전체를 중복 없이 덮는다`() {
        val parsed = loadHarnessJson()
        assertWithMessage("JSON rowIds 개수가 20(androidTest 18 + 확정 2) 이 아니다")
            .that(parsed.rowIds).hasSize(20)
        assertWithMessage("JSON rowIds 가 body 키 집합과 다르다 — JSON 자기 정합 이탈")
            .that(parsed.rowIds.toSet())
            .isEqualTo(parsed.body.keys)

        val union = parsed.captureAssignment.androidTestRowIds +
            parsed.captureAssignment.manualCaptureRowIds +
            parsed.captureAssignment.alreadyConfirmedRowIds
        assertWithMessage("captureAssignment 세 목록 사이 중복이 있다 — 총합과 합집합 크기가 다르다")
            .that(union.size)
            .isEqualTo(union.toSet().size)
        assertWithMessage("captureAssignment 합집합이 ChromeFontScaleLineCounts 표 키 집합 전체(29행)를 덮지 못한다")
            .that(union.toSet())
            .isEqualTo(ChromeFontScaleLineCounts.table.keys)
    }

    /**
     * positive control 4곡선(fs 경계 민감형) 이 fs=0.8 에서 1줄, fs=2.0 에서 2줄 이상임을
     * 구조적으로 확인한다 — "전건 1(측정 채널 전면 무효)" 극단을 이 커밋 JSON 이 반증함을
     * 상시 재확인한다(측정 채널 생존을 유닛 측에서도 상시 방어).
     */
    @Test
    fun `positiveControl 4곡선이 fs=0_8 1줄, fs=2_0 2줄 이상으로 fs 민감형이다`() {
        val parsed = loadHarnessJson()
        assertWithMessage("positiveControl 곡선 수가 4(rt1/group1/group2/group3) 가 아니다")
            .that(parsed.positiveControl).hasSize(4)
        for ((group, curve) in parsed.positiveControl) {
            assertWithMessage("positiveControl[$group] fs=80 값이 1 이 아니다 — 저 fs 무영향 전제 위반")
                .that(curve["80"]).isEqualTo(1)
            assertWithMessage("positiveControl[$group] fs=200 값이 2 이상이 아니다 — 측정 채널 생존 미증명")
                .that(requireNotNull(curve["200"])).isAtLeast(2)
        }
    }

    /**
     * witness 축① 2행(`tabs.insert`/`tabs.layout`) 이 표의 확정 곡선과 정확히 일치한다.
     *
     * **이 대조의 독립 검출력에 관한 구조 공시**: `witness.lineCountAxis` 와 `body` 는 하니스
     * (`ChromeFontScaleLineCountHarnessTest.rt1`)가 같은 계측 실행에서 같은 `insert`/`layout`
     * lineCount 값을 두 필드에 함께 기록한 것이라 — 즉 이 JSON **안에서는** 서로 다른 원천이
     * 아니다. 그래서 이 테스트는 "JSON 저작이 내부적으로 자기 일관됐는가"(JSON 필드 간 정합)만
     * 확인하고, 위 "JSON body ↔ 표" zip 대조가 이미 `tabs.insert`/`tabs.layout` 두 행을 포함해
     * 덮으므로 그 축과 겹친다. **하니스 측정 자체가 실제로 옳은지(표 전사가 아니라 계측값
     * 자체의 진실성)를 담보하는 독립 축**은 `ChromeFontScaleHarnessSourceDriftGateTest` 가
     * 대조하는, 하니스 **소스 텍스트**의 손전사 리터럴(`OBSERVED_INSERT_CURVE`/
     * `OBSERVED_LAYOUT_CURVE`, 실기기 screencap 재관측으로 확정된 값)이다 — 그 리터럴은 JSON
     * 산출 경로와 완전히 독립적으로 작성됐다.
     */
    @Test
    fun `witness lineCountAxis 2행이 표의 확정 곡선과 tolerance 0 으로 일치한다`() {
        val parsed = loadHarnessJson()
        for (rowId in listOf("tabs.insert", "tabs.layout")) {
            val expected = DesignPreviewProfile.FONT_SCALES.map { fs ->
                ChromeFontScaleLineCounts.table.getValue(rowId).getValue(fs.toFontScaleToken()).lineCount
            }
            assertWithMessage("witness.lineCountAxis[$rowId] 가 표 확정 곡선과 다르다")
                .that(parsed.witness.lineCountAxis[rowId])
                .isEqualTo(expected)
        }
    }

    /**
     * JSON body 20행 × fs 9토큰 = 180셀을 표와 tolerance 0 으로 zip 대조한다(전사 오탈 검출의 핵심 축).
     *
     * 판정 본체는 [zipMismatches] 하나뿐이고, 아래 자기검증 RED 도 같은 함수를 통과한다 —
     * 판정 로직이 망가지면 자기검증도 함께 무너지도록 경로를 단일화했다(replica 오라클 금지).
     */
    @Test
    fun `JSON body 20행이 표와 셀 단위 tolerance 0 으로 zip 일치한다`() {
        val parsed = loadHarnessJson()
        val result = zipMismatches(parsed.body)
        assertWithMessage("JSON↔표 zip 불일치 ${result.mismatches.size}건:\n${result.mismatches.joinToString("\n")}")
            .that(result.mismatches).isEmpty()
        assertWithMessage("zip 대조 셀 수가 180(20행 x fs 9) 이 아니다").that(result.checked).isEqualTo(180)
    }

    /**
     * JSON 이 덮지 못하는 표 행이 정확히 수동 캡처 9행이고, 그 9행 전건이 계측 하니스가 아니라
     * screencap 직접 판독([GeometryCellProvenance.DEVICE_OBSERVED])으로 분류돼 있음을 pin 한다.
     *
     * 하니스 JSON 은 구조상 20행만 담으므로 나머지 9행은 이 zip 대조 밖이다. 그 사각이 무음으로
     * 넓어지지 않도록(예: 새 행이 JSON 밖에 추가되는데 아무도 모르는 상태) 잔여 집합을 정확
     * 집합으로 고정하고, 잔여 행의 원천이 표 안에서 기계로 식별되는지 함께 확인한다 — 원천이
     * 하니스와 뭉뚱그려져 있으면 후속 반증 시 오염 범위를 특정할 수 없다.
     */
    @Test
    fun `JSON 이 덮지 못하는 잔여 9행이 수동 캡처 정확 집합이고 원천이 screencap 판독으로 구분된다`() {
        val parsed = loadHarnessJson()
        val uncovered = ChromeFontScaleLineCounts.table.keys - parsed.body.keys

        assertWithMessage("JSON 미커버 행 집합이 captureAssignment.manualCaptureRowIds 와 다르다 — zip 사각이 무음 확대됐다")
            .that(uncovered)
            .isEqualTo(parsed.captureAssignment.manualCaptureRowIds.toSet())
        assertWithMessage("JSON 미커버 행 수가 9(수동 캡처 분담)가 아니다").that(uncovered).hasSize(9)

        val nonObserved = uncovered.filter { rowId ->
            ChromeFontScaleLineCounts.table.getValue(rowId).values
                .any { it.provenance != GeometryCellProvenance.DEVICE_OBSERVED }
        }
        assertWithMessage("JSON 미커버 행 중 screencap 직접 판독으로 분류되지 않은 행이 있다: $nonObserved")
            .that(nonObserved).isEmpty()
    }

    /**
     * 자기검증 RED — JSON body 값 하나를 위조해 실제 판정 함수([zipMismatches])에 통과시키고,
     * 정확히 1건의 불일치가 보고되는지 확인한다(산술 항등 재확인이 아니라 판정 로직 실행).
     */
    @Test
    fun `자기검증 - JSON body 값 위조 시 zip 대조가 이탈을 정확히 1건 검출한다`() {
        val parsed = loadHarnessJson()
        val rowId = "tabs.home"
        val forgedValues = parsed.body.getValue(rowId).toMutableList()
        forgedValues[0] = forgedValues[0] + 1
        val forgedBody = parsed.body.toMutableMap().apply { put(rowId, forgedValues) }

        val result = zipMismatches(forgedBody)
        assertWithMessage("위조 주입이 zip 판정에서 검출되지 않았다 — 게이트가 vacuous 하다")
            .that(result.mismatches).hasSize(1)
        assertWithMessage("검출된 불일치가 위조 지점이 아니다").that(result.mismatches.single()).contains(rowId)
        assertWithMessage("위조본에서도 대조 셀 수는 180 이어야 한다").that(result.checked).isEqualTo(180)
    }

    /**
     * witness 축②(대표 sp 4건 × fs 9토큰 = 36건) 가 이 소스셋의 값 SSoT 사상과 일치하는지
     * 재대조한다 — 하니스가 실기기에서 관측한 sp→dp 변환이 선형/비선형 어느 분기를 탔는지를
     * 기기 없이도 상시 재검하는 축이다. 이 축이 없으면 JSON 의 축② 데이터는 파싱만 되고 어떤
     * 판정에도 쓰이지 않는다.
     */
    @Test
    fun `witness continuousAxis 36건이 값 SSoT 사상과 tolerance 0_01dp 로 일치한다`() {
        val parsed = loadHarnessJson()
        val profile = DesignPreviewProfile.BASE
        var checked = 0
        val mismatches = mutableListOf<String>()
        for ((spText, values) in parsed.witness.continuousAxisSpValuesDp) {
            val sp = spText.toDouble()
            DesignPreviewProfile.FONT_SCALES.forEachIndexed { index, fs ->
                val expectedDp = DesignPreviewProfile.spToPx(sp, fs, profile) / profile.scalePxPerDp
                if (kotlin.math.abs(values[index] - expectedDp) > 0.01) {
                    mismatches += "sp=$sp fs=${fs.toFontScaleToken()} json=${values[index]} ssot=$expectedDp"
                }
                checked++
            }
        }
        assertWithMessage("witness 축② 불일치 ${mismatches.size}건:\n${mismatches.joinToString("\n")}")
            .that(mismatches).isEmpty()
        assertWithMessage("축② 대조 건수가 36(대표 sp 4 x fs 9) 이 아니다").that(checked).isEqualTo(36)
    }

    /**
     * `gridRowCount` 9셀(fs 토큰 순)이 [DesignPreviewGeometryReference.SHAPE_GRID_ROW_COUNT]
     * (표 확정값)와 tolerance 0 으로 zip 일치한다 — F-4 세로 census 표의 손전사 patch 가 커밋
     * JSON(2차 독립 원천, 실기기 세션 직접 산출물)과 갈리지 않는지 상시(기기 없이) 재대조한다.
     *
     * **이 등호가 이미 봉인하는 사각**: JSON 과 표 어느 한쪽만 오탈나는 경우(전 fs 일률
     * 3→2 붕괴 포함) — 두 원천이 갈리면 tolerance 0 등호가 즉시 RED 다. **이 등호가 닫지
     * 못하는 사각**: JSON 과 표가 **함께** 같은 값으로 오염되는 경우(전사 patch 가 양쪽에
     * 같은 오탈을 넣는 시나리오) — 이 경우 두 원천이 서로 일치해 이 zip 은 GREEN 인 채로
     * 남는다. 그 시나리오의 fs=1.0 성분은 두 원천 밖에서 이미 닫혀 있다 — 참조 체인이
     * `SHAPE_GRID_ROW_COUNT[100]` 을 소비하고 emit 진행은 구조값으로만 정해지므로 표가 함께
     * 오염되면 chainBottom parity 게이트가 즉시 RED 다. 아래
     * `커밋 index.html 의 shapeGrid emit 행 수` 테스트는 같은 등가성을 산출물 면에서 한 번
     * 더 보는 이중화이며(증분 검출력 0 에 수렴), fs≠1.0 은 CSS 층 전환이라 DOM 행 수 자체가
     * 자라지 않아 이 접근이 적용되지 않는다 — 그 구간의 동시 오염 사각은 열려 있다.
     */
    @Test
    fun `JSON gridRowCount 9셀이 SHAPE_GRID_ROW_COUNT 표와 tolerance 0 으로 zip 일치한다`() {
        val parsed = loadHarnessJson()
        val expected = DesignPreviewProfile.FONT_SCALES.map { fs ->
            DesignPreviewGeometryReference.SHAPE_GRID_ROW_COUNT.getValue(fs.toFontScaleToken())
        }
        assertWithMessage("JSON gridRowCount 가 SHAPE_GRID_ROW_COUNT 표와 다르다 — 전사 오탈")
            .that(parsed.gridRowCount)
            .isEqualTo(expected)
        assertWithMessage("gridRowCount 셀 수가 9(fs 9종) 가 아니다").that(parsed.gridRowCount).hasSize(9)
    }

    /**
     * `boxHeightPx` 축의 구조 결속 — 슬롯 키 집합·곡선 길이·값역·단조 비감소를 pin 한다.
     * 이 축의 값은 실기기 계측 truth 라 대조할 2차 원천이 없지만(1급), 구조 이탈(슬롯 누락,
     * 곡선 길이 붕괴, 0/음수 기록, fs 증가에 감소)은 기기 없이도 상시 검출할 수 있다 —
     * 채취 세션이 1회성이라 오염 산출물이 무음 통과하면 회수 비용이 크다.
     */
    @Test
    fun `JSON boxHeightPx 가 슬롯 집합·길이·양수·단조 비감소 구조를 만족한다`() {
        val parsed = loadHarnessJson()
        val expectedSlots = setOf(
            "sp11", "sp12", "sp14", "sp16", "sp24",
            "draw.switch0.subtitle", "draw.switch4.subtitle"
        )
        assertWithMessage("boxHeightPx 슬롯 집합이 기대와 다르다 — 채취 축 증감은 의식적 갱신 대상이다")
            .that(parsed.boxHeightPx.keys).isEqualTo(expectedSlots)

        for ((slot, curve) in parsed.boxHeightPx) {
            assertWithMessage("boxHeightPx 슬롯 '$slot' 곡선 길이가 9(fs 9종) 가 아니다").that(curve).hasSize(9)
            curve.forEachIndexed { index, px ->
                assertWithMessage("boxHeightPx 슬롯 '$slot' fs 인덱스 $index 값이 양수가 아니다(미부착·뷰포트 소진 오염)")
                    .that(px).isGreaterThan(0)
            }
            curve.zipWithNext { lower, higher ->
                assertWithMessage(
                    "boxHeightPx 슬롯 '$slot' 곡선이 fs 증가에 감소했다($lower → $higher) — 물리 법칙 위반(측정 오염)"
                ).that(higher).isAtLeast(lower)
            }
        }
    }

    /**
     * `boxHeightPx` 의 sp 슬롯 키(`sp<N>`)가 실제 typescale fontSize sp 우주와 일치하는지
     * 대조한다 — 키 이름이 조용히 거짓이 되면 그 값이 1급 실측 앵커로 승격되면서 오염이
     * 모델 전체로 전파된다.
     */
    @Test
    fun `JSON boxHeightPx 의 sp 슬롯 키가 ROLE_FONT_SIZE_SP 우주와 일치한다`() {
        val parsed = loadHarnessJson()
        val slotSpValues = parsed.boxHeightPx.keys
            .filter { it.startsWith("sp") && it.removePrefix("sp").all(Char::isDigit) }
            .map { it.removePrefix("sp").toDouble() }
            .toSet()
        val roleSpValues = DesignPreviewGeometryReference.ROLE_FONT_SIZE_SP.values.toSet()
        assertWithMessage("boxHeightPx sp 슬롯 키 집합이 typescale fontSize sp 우주와 다르다")
            .that(slotSpValues).isEqualTo(roleSpValues)
    }

    // ========== fs=1.0 제3 원천 pin — gridRowCount 동시 오염 사각 ==========

    private val stubRoot: DomStubTreeParser.DomStubNode by lazy {
        DomStubTreeParser.parseBody(GeometryEngineBlockExtractor.committedHtml())
    }

    private fun collectByClass(
        node: DomStubTreeParser.DomStubNode,
        cls: String,
        out: MutableList<DomStubTreeParser.DomStubNode>
    ) {
        for (child in node.children) {
            if (cls in child.classes) out += child
            collectByClass(child, cls, out)
        }
    }

    private fun allByClass(root: DomStubTreeParser.DomStubNode, cls: String): List<DomStubTreeParser.DomStubNode> =
        mutableListOf<DomStubTreeParser.DomStubNode>().also { collectByClass(root, cls, it) }

    /** [tops] 의 distinct 값 개수 — shapeGrid DOM 행 수 판정 본체(실 판정·자기검증 공유). */
    private fun distinctRowCount(tops: List<String>): Int = tops.distinct().size

    /**
     * `chrome-shape-btn` 셀은 top 을 공유하는 셀끼리 같은 DOM 행이다 — INSERT_DEFAULT 대표
     * 스테이지(밀도 인덱스 0, Light) 하나에서 distinct top 개수를 세어 DOM 행 수를 구조적으로
     * 얻는다.
     */
    private fun shapeGridCellTopsOfRepresentativeStage(): List<String> {
        val chromeRoot = allByClass(stubRoot, "viewer-chrome").single()
        val stages = allByClass(chromeRoot, "stage")
        val variantIndex = DesignPreviewChromeMockupGenerator.ChromeStageVariant.entries
            .indexOf(DesignPreviewChromeMockupGenerator.ChromeStageVariant.INSERT_DEFAULT)
        // 밀도 5세트 x 변형 12 x Light/Dark 순으로 emit 되므로 첫 밀도 세트(densityIndex=0,
        // 240dpi)의 Light 스테이지를 고른다 — 구조적 DOM 행 수는 밀도 불변이라 어느 밀도를
        // 고르든 같다.
        val lightStageIndex = variantIndex * 2
        val toolbar = allByClass(stages[lightStageIndex], "chrome-toolbar").single()
        return allByClass(toolbar, "chrome-shape-btn").map { it.styleTop }
    }

    /**
     * `gridRowCount` 등호(위 테스트)가 닫지 못하는 "JSON 과 표가 함께 오염되는" 사각을
     * fs=1.0 한정으로 닫는 제3 원천 pin. `shapeGrid()` 는 실 항목 수([DesignPreviewChromeMockupGenerator]
     * `SHAPE_GRID_ITEMS`)와 `itemsPerRow` 로만 DOM 행 수를 정하는 구조값이라(census·JSON·표
     * 어느 쪽도 참조하지 않는다), 커밋 `index.html` 에서 그 구조값을 직접 읽으면 JSON·표
     * 양쪽과 완전히 독립인 제3 원천이 된다 — [DesignPreviewGeometryReference.SHAPE_GRID_ROW_COUNT]
     * KDoc 이 규정한 불변식(문면 SSoT)의 산출물면 이중화다. 참조 체인 쪽 검출은 chainBottom
     * parity 게이트가 이미 수행하므로 이 pin 의 증분 검출력은 0 에 수렴한다 — 새 사각을 여는
     * 축이 아니라 산출물 면에서 같은 등가성을 한 번 더 보는 축이다.
     *
     * fs≠1.0 은 CSS 층 전환이라(구조적 DOM 행 재배치 없음) 이 접근이 적용되지 않는다 — 그
     * 구간의 동시 오염 사각은 열려 있다(계약 공시 대상, 세션 표적 계측으로만 해소).
     */
    @Test
    fun `커밋 index_html 의 shapeGrid emit 행 수(fs=1_0, 제3 원천)가 SHAPE_GRID_ROW_COUNT fs=100 셀과 일치한다`() {
        val tops = shapeGridCellTopsOfRepresentativeStage()
        assertWithMessage("대표 스테이지에 chrome-shape-btn 요소가 없다 — shapeGrid emit 붕괴").that(tops).isNotEmpty()
        assertWithMessage("chrome-shape-btn 개수가 SHAPE_GRID_ITEMS 크기(6) 와 다르다").that(tops).hasSize(6)
        assertWithMessage(
            "커밋 index.html shapeGrid DOM 행 수(distinct top=${distinctRowCount(tops)}) 가 " +
                "SHAPE_GRID_ROW_COUNT[100] 과 다르다"
        ).that(distinctRowCount(tops)).isEqualTo(DesignPreviewGeometryReference.SHAPE_GRID_ROW_COUNT.getValue(100))
    }

    /**
     * 검출력 실증 — 산출물 사본의 grid 행 수를 변조(2행 → 1행으로 붕괴)해도
     * [distinctRowCount] 가 그 불일치를 실제로 잡는지 확인한다(판정 본체 공유형).
     */
    @Test
    fun `자기검증 RED — shapeGrid 행 수를 산출물 사본에서 변조하면 검출된다`() {
        val genuineTops = shapeGridCellTopsOfRepresentativeStage()
        assertWithMessage("위조 전제(2행) 가 성립하지 않는다").that(distinctRowCount(genuineTops)).isEqualTo(2)
        // 2번째 행(뒤쪽 3개 셀)의 top 을 1번째 행의 top 으로 덮어써 1행으로 붕괴시킨다.
        val firstRowTop = genuineTops.first()
        val forgedTops = genuineTops.map { firstRowTop }
        assertWithMessage("위조 grid 행 수 붕괴가 SHAPE_GRID_ROW_COUNT[100] 과 구별되지 않는다 — 자기검증 무력")
            .that(distinctRowCount(forgedTops))
            .isNotEqualTo(DesignPreviewGeometryReference.SHAPE_GRID_ROW_COUNT.getValue(100))
    }

    private data class ZipResult(val mismatches: List<String>, val checked: Int)

    /** JSON body ↔ 표 zip 판정 본체 — 실 테스트와 자기검증이 공유하는 단일 구현. */
    private fun zipMismatches(body: Map<String, List<Int>>): ZipResult {
        var checked = 0
        val mismatches = mutableListOf<String>()
        for ((rowId, values) in body) {
            val tableCells = ChromeFontScaleLineCounts.table[rowId]
                ?: error("JSON rowId \"$rowId\" 가 ChromeFontScaleLineCounts.table 에 없다")
            DesignPreviewProfile.FONT_SCALES.forEachIndexed { index, fs ->
                val fsToken = fs.toFontScaleToken()
                val jsonValue = values[index]
                val tableValue = tableCells.getValue(fsToken).lineCount
                if (jsonValue != tableValue) {
                    mismatches += "$rowId(fs=$fsToken) json=$jsonValue table=$tableValue"
                }
                checked++
            }
        }
        return ZipResult(mismatches, checked)
    }
}
