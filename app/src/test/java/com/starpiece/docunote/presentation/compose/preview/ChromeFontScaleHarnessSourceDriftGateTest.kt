package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * R11 — androidTest 소스셋(`ChromeFontScaleLineCountHarnessTest`)과 이 test 소스셋 사이에는
 * 공유 배선이 전무하다(`sourceSets`/`srcDir`/`testFixtures` 선언 0건 — 빌드 스크립트 실측).
 * 하니스가 손전사한 폭 리터럴(`FIXTURE_WIDTH_DP`)·fs 토큰/실값 배열(`FS_TOKENS`/`FS_VALUES`)·
 * 행 ID 목록(`ROW_IDS`)이 이 소스셋의 SSoT(`DesignPreviewChromeMockupGenerator.TOOLBAR_WIDTH_DP`·
 * `DesignPreviewProfile.FONT_SCALES`·`ChromeFontScaleLineCounts.table` 키 집합)와 이탈해도
 * 두 소스셋은 독립 컴파일되므로 컴파일 타임에 잡히지 않는다.
 *
 * 이 게이트는 하니스 **소스 파일 텍스트**를 구조적 정규식으로 파싱해 세 값을 추출하고, 그
 * 값을 이 소스셋의 독립 SSoT 와 tolerance 0 으로 대조한다 — "하니스 리터럴 대 자기 자신"이
 * 아니라 "하니스 리터럴 대 독립 SSoT" 대조이므로 vacuous 자기대조가 아니다.
 *
 * 하니스 소스 경로는 Gradle Test 작업 디렉터리(모듈 루트) 기준 상대 경로로 해석한다(선례
 * [ChromeControlDimensionParityTest]).
 */
class ChromeFontScaleHarnessSourceDriftGateTest {

    private val harnessSource: String by lazy { File(HARNESS_SOURCE_PATH).readText() }

    private fun extractWidthDp(source: String): Double {
        val match = Regex("""FIXTURE_WIDTH_DP:\s*Double\s*=\s*(\d+(?:\.\d+)?)""").find(source)
            ?: error("하니스 소스에서 FIXTURE_WIDTH_DP 리터럴을 찾지 못했다 — 정규식 또는 선언 형태 이탈")
        return match.groupValues[1].toDouble()
    }

    private fun extractFsTokens(source: String): List<Int> {
        val match = Regex("""FS_TOKENS\s*=\s*listOf\(([^)]*)\)""").find(source)
            ?: error("하니스 소스에서 FS_TOKENS 리터럴을 찾지 못했다 — 정규식 또는 선언 형태 이탈")
        return match.groupValues[1].split(",").map { it.trim().toInt() }
    }

    private fun extractFsValues(source: String): List<Double> {
        val match = Regex("""FS_VALUES\s*=\s*listOf\(([^)]*)\)""").find(source)
            ?: error("하니스 소스에서 FS_VALUES 리터럴을 찾지 못했다 — 정규식 또는 선언 형태 이탈")
        return match.groupValues[1].split(",").map { it.trim().toDouble() }
    }

    private fun extractRowIds(source: String): List<String> {
        val match = Regex("""ROW_IDS\s*=\s*listOf\(([\s\S]*?)\n {8}\)""").find(source)
            ?: error("하니스 소스에서 ROW_IDS 리터럴 블록을 찾지 못했다 — 정규식 또는 선언 형태 이탈")
        return Regex("\"([^\"]+)\"").findAll(match.groupValues[1]).map { it.groupValues[1] }.toList()
    }

    @Test
    fun `하니스 FIXTURE_WIDTH_DP 가 TOOLBAR_WIDTH_DP 와 tolerance 0 으로 일치한다`() {
        assertWithMessage(
            "하니스 FIXTURE_WIDTH_DP(${extractWidthDp(harnessSource)}) 가 생성기 TOOLBAR_WIDTH_DP" +
                "(${DesignPreviewChromeMockupGenerator.TOOLBAR_WIDTH_DP}) 와 다르다 — 폭 SSoT 이탈(R11)"
        )
            .that(extractWidthDp(harnessSource))
            .isEqualTo(DesignPreviewChromeMockupGenerator.TOOLBAR_WIDTH_DP)
    }

    @Test
    fun `하니스 FS_VALUES 가 DesignPreviewProfile FONT_SCALES 와 tolerance 0 으로 일치한다`() {
        assertWithMessage("하니스 FS_VALUES 개수가 FONT_SCALES 개수와 다르다")
            .that(extractFsValues(harnessSource))
            .hasSize(DesignPreviewProfile.FONT_SCALES.size)
        assertWithMessage("하니스 FS_VALUES 가 DesignPreviewProfile.FONT_SCALES 와 다르다 — fs 실값 SSoT 이탈(R11)")
            .that(extractFsValues(harnessSource))
            .isEqualTo(DesignPreviewProfile.FONT_SCALES)
    }

    @Test
    fun `하니스 FS_TOKENS 가 FONT_SCALES 파생 토큰과 tolerance 0 으로 일치한다`() {
        val expectedTokens = DesignPreviewProfile.FONT_SCALES.map { it.toFontScaleToken() }
        assertWithMessage("하니스 FS_TOKENS 가 FONT_SCALES 파생 토큰과 다르다 — fs 토큰 SSoT 이탈(R11)")
            .that(extractFsTokens(harnessSource))
            .isEqualTo(expectedTokens)
    }

    @Test
    fun `하니스 ROW_IDS 가 ChromeFontScaleLineCounts 표 키 집합과 개수·집합 모두 일치한다`() {
        val extracted = extractRowIds(harnessSource)
        assertWithMessage("하니스 ROW_IDS 개수(${extracted.size}) 가 ROW_COUNT(${ChromeFontScaleLineCounts.ROW_COUNT}) 와 다르다")
            .that(extracted)
            .hasSize(ChromeFontScaleLineCounts.ROW_COUNT)
        assertWithMessage("하니스 ROW_IDS 집합이 표 키 집합과 다르다 — 이식 행 ID 이탈(R11)")
            .that(extracted.toSet())
            .isEqualTo(ChromeFontScaleLineCounts.table.keys)
    }

    /** 자기검증 RED — 위장 주입으로 폭 추출 로직이 실제 값 변화를 검출하는지 확인한다(vacuous 방지). */
    @Test
    fun `자기검증 - 폭 리터럴 위조 주입 시 추출값이 실제 원본과 달라진다`() {
        val forged = harnessSource.replaceFirst(
            Regex("""FIXTURE_WIDTH_DP:\s*Double\s*=\s*\d+(?:\.\d+)?"""),
            "FIXTURE_WIDTH_DP: Double = 241.0"
        )
        assertWithMessage("위조 폭 리터럴 주입이 추출 로직에 반영되지 않았다 — 게이트가 vacuous 하다")
            .that(extractWidthDp(forged))
            .isNotEqualTo(extractWidthDp(harnessSource))
    }

    /**
     * 자기검증 RED — 위장 주입으로 행 ID 집합 대조가 실제 이탈을 검출하는지 확인한다(vacuous
     * 방지). `"tabs.home"` 단독 리터럴은 파일 상단 KDoc JSON 스키마 예시에도 등장해
     * [String.replaceFirst] 가 그 예시를 먼저 위조할 위험이 있다 — `ROW_IDS` 선언에만
     * 나타나는 선두열(`"tabs.home", "tabs.draw"`)로 대상을 좁혀 실제 선언을 위조한다.
     */
    @Test
    fun `자기검증 - 행 ID 위조 주입 시 표 키 집합 대조가 이탈을 검출한다`() {
        val forged = harnessSource.replaceFirst(
            "\"tabs.home\", \"tabs.draw\"",
            "\"tabs.homeForged\", \"tabs.draw\""
        )
        val forgedIds = extractRowIds(forged).toSet()
        assertWithMessage("위조 행 ID 주입이 표 키 집합 대조에서 검출되지 않았다 — 게이트가 vacuous 하다")
            .that(forgedIds)
            .isNotEqualTo(ChromeFontScaleLineCounts.table.keys)
    }

    /** 자기검증 RED — 위장 주입으로 fs 토큰 배열 대조가 실제 이탈을 검출하는지 확인한다(vacuous 방지). */
    @Test
    fun `자기검증 - fs 토큰 위조 주입 시 추출 배열이 실제 원본과 달라진다`() {
        val forged = harnessSource.replaceFirst(
            Regex("""FS_TOKENS\s*=\s*listOf\([^)]*\)"""),
            "FS_TOKENS = listOf(81, 90, 100, 108, 115, 130, 150, 170, 200)"
        )
        assertWithMessage("위조 fs 토큰 주입이 추출 로직에 반영되지 않았다 — 게이트가 vacuous 하다")
            .that(extractFsTokens(forged))
            .isNotEqualTo(extractFsTokens(harnessSource))
    }

    companion object {
        private const val HARNESS_SOURCE_PATH =
            "src/androidTest/java/com/starpiece/docunote/presentation/compose/preview/" +
                "ChromeFontScaleLineCountHarnessTest.kt"
    }
}
