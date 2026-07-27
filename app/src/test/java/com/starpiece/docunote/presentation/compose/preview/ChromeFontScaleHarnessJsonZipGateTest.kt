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
 * 나머지 9행(`MANUAL_CAPTURE_ROW_IDS`, 실기기 수동 screencap 판독)은 이 JSON 의 대상이 아니라
 * 실기기 세션에서 orchestrator 가 직접 제공한 값이며 이 파일의 zip 대조 범위 밖이다(그 9행은
 * [ChromeFontScaleMonotonicityGateTest]/probe census pin 이 별도로 방어한다).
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
        val body: Map<String, List<Int>>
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
     * witness 축① 2행(`tabs.insert`/`tabs.layout`) 이 표의 확정 곡선과 정확히 일치한다 —
     * 하니스가 채취 당시 검증한 관측 곡선과, 표에 전사한 값이 갈라지지 않았는지의
     * 3차 방어.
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
     */
    @Test
    fun `JSON body 20행이 표와 셀 단위 tolerance 0 으로 zip 일치한다`() {
        val parsed = loadHarnessJson()
        var checked = 0
        val mismatches = mutableListOf<String>()
        for ((rowId, values) in parsed.body) {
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
        assertWithMessage("JSON↔표 zip 불일치 ${mismatches.size}건:\n${mismatches.joinToString("\n")}")
            .that(mismatches).isEmpty()
        assertWithMessage("zip 대조 셀 수가 180(20행 x fs 9) 이 아니다").that(checked).isEqualTo(180)
    }

    /** 자기검증 RED — JSON body 값 하나를 위조하면 zip 대조가 실제로 검출하는지 확인한다(vacuous 방지). */
    @Test
    fun `자기검증 - JSON body 값 위조 시 zip 대조가 이탈을 검출한다`() {
        val parsed = loadHarnessJson()
        val rowId = "tabs.home"
        val forgedValues = parsed.body.getValue(rowId).toMutableList()
        forgedValues[0] = forgedValues[0] + 1
        val forgedBody = parsed.body.toMutableMap().apply { put(rowId, forgedValues) }

        val tableCells = ChromeFontScaleLineCounts.table.getValue(rowId)
        val fsToken = DesignPreviewProfile.FONT_SCALES.first().toFontScaleToken()
        assertWithMessage("위조 JSON body 값 주입이 표 값과 우연히 같아 검출력이 없다(vacuous)")
            .that(forgedBody.getValue(rowId)[0])
            .isNotEqualTo(tableCells.getValue(fsToken).lineCount)
    }
}
