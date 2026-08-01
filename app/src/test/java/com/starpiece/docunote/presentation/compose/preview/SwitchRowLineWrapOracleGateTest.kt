package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlin.math.abs
import org.junit.Test

/**
 * [SwitchRowLineWrapOracle](hmtx greedy 폭 예산 해석 오라클)과 [ChromeFontScaleLineCounts] census
 * 를 교차 대조해, census 가 실제 필요한 줄 수보다 적게 보고하는 상황("census 과소보고" — 실
 * 렌더가 census 가 예약한 박스 높이를 침범할 위험)을 검출한다.
 *
 * # 판정 방향 — 왜 "오라클 > census" 방향만 위반인가
 *
 * 오라클이 census 보다 **적은** 줄을 예측하는 방향(오라클 < census)은 위험이 아니다 — census(실
 * 기기 truth)가 이미 오라클의 최소 추정보다 넉넉하게 박스를 예약한 것이므로 침범 위험이 없다.
 * 위험한 방향은 오라클이 census 보다 **많은** 줄을 요구하는 경우(오라클 > census)뿐이다 —
 * census 가 예약한 박스보다 실제 텍스트가 더 필요하다는 뜻이기 때문이다. 그래서 이 축은
 * `오라클 lineCount > census lineCount` 인 셀만 위반 후보로 취급한다.
 *
 * # 경계 셀 면제
 *
 * 위반 후보 중에서도, census 가 주장하는 줄 수를 오라클이 근소한 초과율(< [MARGIN_THRESHOLD_PERCENT]%)
 * 로만 넘어서는 셀은 폰트 셰이핑의 subpixel/hinting 오차가 실기기에서 흡수하는 경계 상황으로
 * 보고 면제한다 — 단, 면제는 [EXEMPT_CELLS] pin 에 등재된 셀만 적용된다(마진 조건을 만족해도
 * 목록 밖이면 위반으로 판정 — 침묵 확장 차단). [EXEMPT_CELLS] 는 `draw.switch0.subtitle` fs=0.9
 * 1건뿐이다(실측 초과율 약 1.3%, 임계 4% 미만).
 */
class SwitchRowLineWrapOracleGateTest {

    /** 판정 결과 — null 이면 위반 없음(안전 방향이거나 면제). */
    private data class Violation(
        val rowId: String,
        val fsToken: Int,
        val censusLineCount: Int,
        val oracleLineCount: Int,
        val marginPercent: Double
    )

    /**
     * 실 판정 본체 — 실 테스트와 자기검증이 공유하는 단일 구현이다(판정식을 테스트 안에
     * 복제하면 실 판정이 약해져도 자기검증이 GREEN 을 유지할 위험이 있다).
     */
    private fun evaluate(slot: SwitchRowLineWrapOracle.Slot, fs: Double, censusLineCount: Int): Violation? {
        val overflowPercents = SwitchRowLineWrapOracle.wrapOverflowPercents(slot, fs)
        val oracleLineCount = overflowPercents.size + 1
        if (oracleLineCount <= censusLineCount) return null // 안전 방향 — census 가 이미 넉넉하다.

        val marginPercent = overflowPercents[censusLineCount - 1]
        val fsToken = fs.toFontScaleToken()
        val isPinnedExempt = (slot.rowId to fsToken) in EXEMPT_CELLS
        val isBoundary = abs(marginPercent) < MARGIN_THRESHOLD_PERCENT
        if (isBoundary && isPinnedExempt) return null

        return Violation(slot.rowId, fsToken, censusLineCount, oracleLineCount, marginPercent)
    }

    @Test
    fun `census 과소보고 위반이 4행 x 9fs = 36셀 전건에서 0건이다`() {
        var checkedCells = 0
        val violations = mutableListOf<Violation>()
        for (slot in SwitchRowLineWrapOracle.SLOTS) {
            for (fs in DesignPreviewProfile.FONT_SCALES) {
                val fsToken = fs.toFontScaleToken()
                val censusLineCount = ChromeFontScaleLineCounts.table.getValue(slot.rowId).getValue(fsToken).lineCount
                evaluate(slot, fs, censusLineCount)?.let { violations += it }
                checkedCells++
            }
        }

        assertWithMessage("검사 셀 수가 4행x9fs=36 이 아니다 — 스코프 붕괴").that(checkedCells).isEqualTo(36)
        assertWithMessage(
            "census 과소보고 위반 발견 — ${violations.joinToString { v ->
                "row=${v.rowId} fs=${v.fsToken} census=${v.censusLineCount} oracle=${v.oracleLineCount} " +
                    "margin=${"%.3f".format(v.marginPercent)}%"
            }}"
        ).that(violations).isEmpty()
    }

    // ===== 손전사 리터럴 drift 결속 =====

    private fun drawTabTextLiterals(): List<String> {
        val source = java.io.File(DRAW_TAB_SOURCE_PATH).readText(Charsets.UTF_8)
        val texts = Regex("""text\s*=\s*"([^"]+)"""").findAll(source).map { it.groupValues[1] }.toList()
        check(texts.isNotEmpty()) { "DrawTab 소스에서 text 리터럴을 하나도 추출하지 못했다 — 정규식 이탈" }
        return texts
    }

    @Test
    fun `오라클 슬롯 문자열 손전사가 DrawTab 생산 소스 리터럴과 일치한다`() {
        val sourceTexts = drawTabTextLiterals()
        for (slot in SwitchRowLineWrapOracle.SLOTS) {
            assertWithMessage(
                "오라클 슬롯 '${'$'}{slot.rowId}' 의 손전사 문자열이 DrawTab 생산 소스에 없다 — " +
                    "생산 문자열이 길어지면 census 만 오르고 오라클은 그대로라 안전 방향으로 무음 통과한다"
            ).that(sourceTexts).contains(slot.text)
        }
        assertWithMessage("결속 대상 슬롯 수가 4건이 아니다").that(SwitchRowLineWrapOracle.SLOTS).hasSize(4)
    }

    @Test
    fun `자기검증 - 위조 슬롯 문자열은 생산 소스 대조에서 검출된다`() {
        assertWithMessage("위조 문자열이 생산 소스에 존재하면 자기검증이 무의미하다")
            .that(drawTabTextLiterals()).doesNotContain("손글씨 입력 모드(위조)")
    }

    @Test
    fun `면제 셀 목록이 draw switch0 subtitle fs=0-9 1건뿐이다`() {
        assertThat(EXEMPT_CELLS).containsExactly("draw.switch0.subtitle" to 90)
    }

    @Test
    fun `면제 대상 실측 초과율이 임계 4퍼센트 미만인 경계 셀이다`() {
        val slot = SwitchRowLineWrapOracle.SLOTS.single { it.rowId == "draw.switch0.subtitle" }
        val fs = 0.9
        val censusLineCount = ChromeFontScaleLineCounts.table.getValue(slot.rowId).getValue(fs.toFontScaleToken()).lineCount
        val overflowPercents = SwitchRowLineWrapOracle.wrapOverflowPercents(slot, fs)

        assertWithMessage("draw.switch0.subtitle fs=0.9 census lineCount 가 1이 아니다 — 면제 전제가 깨졌다")
            .that(censusLineCount).isEqualTo(1)
        assertWithMessage("오라클 예측이 census 를 초과하지 않는다 — 면제 대상 전제 자체가 성립하지 않는다")
            .that(overflowPercents.size + 1).isGreaterThan(censusLineCount)

        val marginPercent = overflowPercents[censusLineCount - 1]
        assertWithMessage("면제 대상 실측 초과율(${marginPercent}%)이 임계(${MARGIN_THRESHOLD_PERCENT}%) 이상이다")
            .that(abs(marginPercent)).isLessThan(MARGIN_THRESHOLD_PERCENT)
    }

    @Test
    fun `자기검증 - 면제 밖 셀에 census 과소 주입 시 검출된다`() {
        // draw.switch0.title fs=1.7 — 실 census=2, 오라클=2(무위반). census 를 1로 과소 주입해
        // 오라클(2)이 그 값을 넘어서게 만든다. 이 셀은 EXEMPT_CELLS 목록 밖이다.
        val slot = SwitchRowLineWrapOracle.SLOTS.single { it.rowId == "draw.switch0.title" }
        val fs = 1.7
        val realCensus = ChromeFontScaleLineCounts.table.getValue(slot.rowId).getValue(fs.toFontScaleToken()).lineCount
        assertWithMessage("자기검증 기준선 붕괴 — 실 census 가 이미 2가 아니다").that(realCensus).isEqualTo(2)
        assertWithMessage("자기검증 대상 셀이 면제 목록 안에 있다 — vacuous 자기검증이 된다")
            .that("draw.switch0.title" to fs.toFontScaleToken() in EXEMPT_CELLS).isFalse()

        val forgedCensus = 1
        val violation = evaluate(slot, fs, forgedCensus)

        assertWithMessage("면제 밖 셀의 census 과소 주입이 검출되지 않았다 — 판정이 vacuous 하다")
            .that(violation).isNotNull()
        assertWithMessage("검출된 위반의 census 값이 주입값과 다르다")
            .that(violation!!.censusLineCount).isEqualTo(forgedCensus)
    }

    @Test
    fun `한계 케이스 - 면제 셀의 census 과소는 이 축이 검출하지 못한다`() {
        // draw.switch0.subtitle fs=0.9 는 EXEMPT_CELLS 에 등재된 유일한 셀이다 — 실 census(1)가
        // 오라클(2)보다 적은 상황 자체가 이미 "census 과소" 이지만, 경계 마진 면제 규칙 때문에
        // 이 축은 이 셀을 위반으로 표면화하지 않는다. 사각 크기는 EXEMPT_CELLS.size(1)로 공시된다.
        val slot = SwitchRowLineWrapOracle.SLOTS.single { it.rowId == "draw.switch0.subtitle" }
        val fs = 0.9
        val realCensus = ChromeFontScaleLineCounts.table.getValue(slot.rowId).getValue(fs.toFontScaleToken()).lineCount

        val violation = evaluate(slot, fs, realCensus)

        assertWithMessage("면제 셀의 실측 과소 상황이 검출됐다 — 면제 규칙이 작동하지 않는다")
            .that(violation).isNull()
        assertWithMessage("이 축의 검출 사각 크기(면제 셀 수)가 1이 아니다").that(EXEMPT_CELLS.size).isEqualTo(1)
    }

    private companion object {
        /** DRAW 탭 생산 소스 — 슬롯 문자열 손전사의 결속 대상(Gradle Test 작업 디렉터리 기준). */
        private const val DRAW_TAB_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/DrawTab.kt"

        /** 위반 후보 중 경계로 면제할 초과율 임계(%). */
        private const val MARGIN_THRESHOLD_PERCENT = 4.0

        /**
         * 경계 마진 규칙을 만족해도 이 pin 에 등재된 셀만 면제된다(마진 조건 단독으로는 면제
         * 되지 않는다 — 침묵 확장 차단). 신규 경계 셀이 생기면 이 목록이 먼저 갱신돼야
         * 위반으로 표면화하지 않는다.
         */
        private val EXEMPT_CELLS: Set<Pair<String, Int>> = setOf("draw.switch0.subtitle" to 90)
    }
}
