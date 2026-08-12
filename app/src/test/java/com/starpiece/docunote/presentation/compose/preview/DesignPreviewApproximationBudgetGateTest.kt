package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToLong
import org.junit.Test

/**
 * 텍스트 라인박스의 연속 근사(D96=B — 밀도 축을 비양자화 연속 산식으로 근사하는 방침)가
 * 실기기 확정 양자화 법칙(D99 판독 — 단일 줄 `round` 두 번, 다중 줄 `ceil` 가산항)에서
 * 얼마나 벌어지는지를 DRAW 대표 체인(텍스트 보유 행 7개 — 라벨 label-medium ×3 ·
 * switch title/subtitle ×2 · valueRow · segmented pentype) 9fs×5ds 45조합에서 병산한다.
 * 이 구성은 손전사가 아니라 [DesignPreviewChromeMockupGenerator.drawTabContent] 가 실제로
 * 기록하는 행에서 [drawDefaultChain] 이 파생한다 — 생성기의 행 구성이 바뀌면 아래 관측
 * 리터럴이 함께 이동하므로, 이 서술도 그때 같이 현행화한다.
 *
 * # 병산 입력 — 커밋 CSS 2자리 리터럴
 *
 * 폰트 크기 입력(F)은 `spToPx` 원시 곱이 아니라 **커밋 CSS 의 `--md-sys-typescale-<role>-size`
 * 2자리 리터럴**이다 — 브라우저가 실제로 받는 값이 그것이므로, 수기 산정과 이 기계 산정이 같은
 * 모델을 쓰려면 입력도 같아야 한다.
 *
 * # 오라클 계급 — 축별로 다르다
 *
 * - **단일 줄 축**: 준독립. ascender/descender 를 개별 `round` 한 뒤 합산하는 이 파일의
 *   [quantizedSingleLinePx] 는 참조의 결합 비율 연속곱(`LINE_BOX_RATIO x fontSize`)과 `round`
 *   배치가 달라, 두 체인이 실제로 갈릴 수 있다.
 * - **다중 줄 가산항 축**: replica. [quantizedAdditivePx] 는
 *   [DesignPreviewGeometryReference.additiveLineHeightDp] 가 내부에서 계산하는 것과 동일
 *   산식이라 이 축의 근사 오차는 구조적으로 0 이다 — 검출력은 참조가 나중에 이 형태에서
 *   이탈할 때의 drift 감지에 한정된다. 이 축의 유효 가드는 1급 실기기 계측 게이트
 *   ([DesignPreviewLineBoxDeviceMeasurementGateTest])다.
 *
 * 어느 축이든 벌어짐이 tolerance 안인지의 **최종 정당성 판정은 1급 실측
 * 축**([DesignPreviewLineBoxDeviceAnchorGateTest])의 몫이다.
 *
 * # 판정력의 범위 — V-M1 판정 셀 3점 한정
 *
 * 강제 예산(판정 행 1.0dp, tolerance ±2dp 의 절반)을 **적용하는 지점은 V-M1 재판정이 실제로
 * 실기기와 대조하는 판정 셀에 대응하는 3조합** (1.15,280dpi)/(2.0,280dpi)/(1.15,420dpi) 뿐이다.
 * 가산항을 밀도-불변 dp 공간에서 `ceil` 하는 형태로 두면 이 3점이 예산을 넘는다 — 그 형태를
 * 이 파일이 [legacyDensityInvariantAdditivePx] 로 보존해 검출력을 실증한다.
 *
 * # 비판정 조합의 한계 — 예산 미적용, 관측값만 pin
 *
 * 이 3점 밖의 42조합은 예산을 강제하지 않는다 — 45조합 전수 스캔에서 fs=1.08/240dpi 의
 * switchRow 행이 1.108dp 로 판정 예산을 실제로 넘는 지점이 존재한다(체인 종단 오차는 같은
 * 조합에서 5.03dp). 이는 새로 발견된 결함이 아니라 연속 근사 누적 산정 설계가 이미 예견한
 * 성질이다 — 연속 근사의 부호 혼재 구간(fs≥1.15 대역)에서 편측 가산항이 실효 누적을 양(+)
 * 방향으로 밀어 올리는 현상은 판정 셀 밖의 다른 (fs,밀도) 조합에서도 나타날 수 있다고
 * 명시했다. 이 게이트는 그 관측값을 **정확 등호로 pin** 해 향후 drift 를 fail-loud 로
 * 잡되, 예산을 그 위에 얹지 않는다(예산을 관측값 위에 놓아 트리거를 무력화하지 않는다는
 * 원칙). 비판정 조합의 실제 tolerance 적합 여부는 이 게이트의 판정 범위 밖이며, preview
 * 채널 계약 문면이 이 한계를 공시해야 한다.
 */
class DesignPreviewApproximationBudgetGateTest {

    companion object {
        /** 판정 행 예산(dp) — tolerance ±2dp 의 절반, 실측 오차 여지 확보. */
        private const val JUDGMENT_ROW_BUDGET_DP = 1.0

        /** V-M1 재판정 판정 셀에 대응하는 3조합 — 이 게이트가 예산을 강제하는 유일한 범위. */
        private val JUDGMENT_COMBOS = listOf(
            JudgmentCombo(fs = 1.15, densityDpi = 280),
            JudgmentCombo(fs = 2.0, densityDpi = 280),
            JudgmentCombo(fs = 1.15, densityDpi = 420)
        )

        private data class JudgmentCombo(val fs: Double, val densityDpi: Int)
    }

    private val committedHtml: String by lazy { GeometryEngineBlockExtractor.committedHtml() }

    /** 커밋 CSS 의 `-size` 2자리 리터럴 — (fsToken, densityDpi) → role → px. */
    private val committedSizePx: Map<CssTypescaleLineHeightParser.FsBlockKey, Map<String, Double>> by lazy {
        CssTypescaleLineHeightParser.parseFontScaleBlockSizes(committedHtml)
            .mapValues { (_, vars) -> vars.mapValues { (_, v) -> CssTypescaleLineHeightParser.parsePx(v) } }
    }

    /**
     * 병산 입력 F — 커밋 CSS 가 실제로 싣는 [role] 의 폰트 크기(px, 2자리 리터럴).
     * 미등재 (fs,밀도,역할) 조합은 fail-loud 로 잡는다(우주 축소가 무음 통과하지 않게).
     */
    private fun committedFontSizePx(role: String, fs: Double, densityDpi: Int): Double {
        val key = CssTypescaleLineHeightParser.FsBlockKey(fs.toFontScaleToken(), densityDpi)
        val block = committedSizePx[key] ?: error("커밋 CSS 에 fs=${key.fsToken}/ds=$densityDpi 블록이 없다")
        return block[role] ?: error("커밋 CSS fs=${key.fsToken}/ds=$densityDpi 블록에 역할 '$role' -size 선언이 없다")
    }

    /**
     * 단일 줄 양자화 법칙(px) — ascender/descender 를 [DesignPreviewFontMetrics] 로 개별
     * round 해 합산한다. [DesignPreviewGeometryReference.naturalLineBoxDp] 의 결합 비율
     * 연속곱(`LINE_BOX_RATIO x fontSizeDp`)과는 독립적으로 재구현했다 — round 두 번을 각각
     * 적용하는 실기기 법칙(45/45 실측 확정)의 자체 재현이다.
     */
    private fun quantizedSingleLinePx(role: String, fs: Double, profile: DesignPreviewDisplayProfile): Double {
        val fontSizePx = committedFontSizePx(role, fs, profile.densityDpi)
        val metrics = DesignPreviewFontMetrics.regular
        val ascenderRatio = metrics.ascender.toDouble() / metrics.unitsPerEm
        val descenderRatio = abs(metrics.descender).toDouble() / metrics.unitsPerEm
        val ascenderPx = (ascenderRatio * fontSizePx).roundToLong().toDouble()
        val descenderPx = (descenderRatio * fontSizePx).roundToLong().toDouble()
        return ascenderPx + descenderPx
    }

    /**
     * 다중 줄 가산항 양자화 법칙(px) — `ceil(fontSizePx x (line-height sp / fontSize sp))`,
     * 대상 밀도 자신의 px 공간에서 평가한다.
     * [DesignPreviewGeometryReference.additiveLineHeightDp] 가 dp 로 반환하기 전 내부에서
     * 계산하는 것과 동일 산식이다(클래스 KDoc "오라클 계급" — 이 축은 replica 다).
     */
    private fun quantizedAdditivePx(role: String, fs: Double, profile: DesignPreviewDisplayProfile): Double {
        val lineHeightSp = DesignPreviewGeometryReference.ROLE_LINE_HEIGHT_SP.getValue(role)
        val fontSizeSp = DesignPreviewGeometryReference.ROLE_FONT_SIZE_SP.getValue(role)
        val fontSizePx = committedFontSizePx(role, fs, profile.densityDpi)
        return ceil(fontSizePx * (lineHeightSp / fontSizeSp))
    }

    /**
     * 가산항의 **밀도-불변 dp 공간 근사** 형태(px) — 160dpi dp 공간에서 `ceil` 한 뒤 대상 밀도로
     * 선형 배율한다. 현행 모델이 채택하지 않은 형태이며, 이 게이트가 실제로 형태 차이를
     * 검출하는지 실증하는 자기검증 전용 경로다.
     */
    private fun legacyDensityInvariantAdditivePx(role: String, fs: Double, profile: DesignPreviewDisplayProfile): Double {
        val lineHeightSp = DesignPreviewGeometryReference.ROLE_LINE_HEIGHT_SP.getValue(role)
        val fontSizeSp = DesignPreviewGeometryReference.ROLE_FONT_SIZE_SP.getValue(role)
        val fontSizeDp = DesignPreviewProfile.spToDp(fontSizeSp, fs)
        return ceil(fontSizeDp * (lineHeightSp / fontSizeSp)) * profile.scalePxPerDp
    }

    private fun lineCountOf(slot: RowTextSlot, fs: Double): Int {
        val lcRef = slot.lcRef ?: return 1
        return ChromeFontScaleLineCounts.table.getValue(lcRef).getValue(fs.toFontScaleToken()).lineCount
    }

    /** [row] 의 양자화 결합 높이(px, [profile] 자신의 픽셀 공간). */
    private fun quantizedRowPx(
        row: RowRecord,
        fs: Double,
        profile: DesignPreviewDisplayProfile,
        additivePx: (String, Double, DesignPreviewDisplayProfile) -> Double = ::quantizedAdditivePx
    ): Double {
        val heights = row.texts.map { slot ->
            val lc = lineCountOf(slot, fs)
            var h = quantizedSingleLinePx(slot.role, fs, profile)
            if (lc > 1) h += (lc - 1) * additivePx(slot.role, fs, profile)
            h
        }
        return if (row.combine == TextSlotCombine.SUM) heights.sum() else heights.max()
    }

    private fun drawDefaultChain(): List<RowRecord> {
        var records: List<RowRecord> = emptyList()
        DesignPreviewChromeMockupGenerator(DesignPreviewDisplayProfile(280))
            .drawTabContent(rowRecorderOut = { records = it.records })
        return records.filter { it.texts.isNotEmpty() }
    }

    /** [chain] 의 (fs,densityDpi) 시점 연속-양자화 최악 행 델타(dp)와 체인 종단 델타(dp). */
    private data class ComboResult(val worstRowDeltaDp: Double, val terminusDeltaDp: Double)

    private fun evaluateCombo(
        chain: List<RowRecord>,
        fs: Double,
        densityDpi: Int,
        additivePx: (String, Double, DesignPreviewDisplayProfile) -> Double = ::quantizedAdditivePx
    ): ComboResult {
        val profile = DesignPreviewDisplayProfile(densityDpi)
        var worst = 0.0
        var continuousTerminus = 0.0
        var quantizedTerminusPx = 0.0
        for (row in chain) {
            val continuousDp = DesignPreviewGeometryReference.combinedTextHeightDp(row, fs, densityDpi)
            val quantizedPx = quantizedRowPx(row, fs, profile, additivePx)
            val quantizedDp = quantizedPx / profile.scalePxPerDp
            worst = maxOf(worst, abs(continuousDp - quantizedDp))
            continuousTerminus += continuousDp
            quantizedTerminusPx += quantizedPx
        }
        val terminusDelta = abs(continuousTerminus - quantizedTerminusPx / profile.scalePxPerDp)
        return ComboResult(worst, terminusDelta)
    }

    @Test
    fun `V-M1 판정 셀 3점은 판정 행 예산(1_0dp) 이내다`() {
        val chain = drawDefaultChain()
        val overBudget = mutableListOf<String>()
        for (combo in JUDGMENT_COMBOS) {
            val result = evaluateCombo(chain, combo.fs, combo.densityDpi)
            if (result.worstRowDeltaDp >= JUDGMENT_ROW_BUDGET_DP) {
                overBudget += "fs=${combo.fs} ds=${combo.densityDpi} worst=${result.worstRowDeltaDp}"
            }
        }
        assertWithMessage(
            "V-M1 판정 셀 중 판정 행 예산(${JUDGMENT_ROW_BUDGET_DP}dp) 초과: $overBudget"
        ).that(overBudget).isEmpty()
    }

    @Test
    fun `V-M1 판정 셀 3점의 최악 행 델타가 관측 리터럴과 정확히 일치한다`() {
        val chain = drawDefaultChain()
        val expected = mapOf(
            JudgmentCombo(1.15, 280) to 0.3186280190604087,
            JudgmentCombo(2.0, 280) to 0.17142857142857792,
            JudgmentCombo(1.15, 420) to 0.3010282952444925
        )
        for ((combo, expectedDelta) in expected) {
            val result = evaluateCombo(chain, combo.fs, combo.densityDpi)
            assertWithMessage("fs=${combo.fs} ds=${combo.densityDpi} 최악 행 델타가 관측 리터럴과 다르다(drift)")
                .that(result.worstRowDeltaDp).isEqualTo(expectedDelta)
        }
    }

    /**
     * 45조합(9fs×5ds) 전수의 관측 최악값 — 행 델타·체인 종단 델타 모두 **정확 등호 pin** 이다
     * (예산이 아니라 관측값 그 자체 고정 — 클래스 KDoc "비판정 조합의 한계" 참고). 이 값이
     * 이동하면 연속 근사나 양자화 법칙 어느 한쪽이 바뀐 것이라 fail-loud 로 재확인을 강제한다.
     */
    @Test
    fun `45조합 전수 관측 최악값이 손전사 리터럴과 정확히 일치한다`() {
        val chain = drawDefaultChain()
        var overallWorstRowDelta = 0.0
        var overallWorstTerminusDelta = 0.0
        var combosChecked = 0

        for (densityDpi in listOf(240, 280, 320, 360, 420)) {
            for (fs in DesignPreviewProfile.FONT_SCALES) {
                val result = evaluateCombo(chain, fs, densityDpi)
                overallWorstRowDelta = maxOf(overallWorstRowDelta, result.worstRowDeltaDp)
                overallWorstTerminusDelta = maxOf(overallWorstTerminusDelta, result.terminusDeltaDp)
                combosChecked++
            }
        }

        assertWithMessage("병산 조합 수(45 = 9fs x 5ds)가 다르다").that(combosChecked).isEqualTo(45)
        assertWithMessage("45조합 전수 행 델타 최악값이 관측 리터럴과 다르다(drift)")
            .that(overallWorstRowDelta).isEqualTo(1.1084775695800815)
        assertWithMessage("45조합 전수 체인 종단 델타 최악값이 관측 리터럴과 다르다(drift)")
            .that(overallWorstTerminusDelta).isEqualTo(5.027188400268557)
    }

    @Test
    fun `자기검증 RED — 가산항을 밀도-불변 dp 근사로 주입하면 같은 판정 경로가 V-M1 예산 초과를 검출한다`() {
        // 실 판정 함수(evaluateCombo)에 가산항 산출만 밀도-불변 dp 형태로 주입한다 — 판정
        // 경로 전체를 그대로 통과시켜 이 게이트가 형태 차이를 실제로 검출하는지 실증한다.
        val chain = drawDefaultChain()
        val overBudget = JUDGMENT_COMBOS.filter { combo ->
            val result = evaluateCombo(chain, combo.fs, combo.densityDpi, ::legacyDensityInvariantAdditivePx)
            result.worstRowDeltaDp >= JUDGMENT_ROW_BUDGET_DP
        }
        assertWithMessage(
            "밀도-불변 dp 근사 가산항으로도 판정 셀이 전부 예산 이내였다 — 이 게이트가 형태 차이를 검출하지 못한다는 신호"
        ).that(overBudget).isNotEmpty()

        // 현행(밀도별 정확 ceil) 형태에서는 같은 셀이 전건 예산 이내라는 대조도 함께 둔다.
        val currentOverBudget = JUDGMENT_COMBOS.filter { combo ->
            evaluateCombo(chain, combo.fs, combo.densityDpi).worstRowDeltaDp >= JUDGMENT_ROW_BUDGET_DP
        }
        assertThat(currentOverBudget).isEmpty()
    }
}
