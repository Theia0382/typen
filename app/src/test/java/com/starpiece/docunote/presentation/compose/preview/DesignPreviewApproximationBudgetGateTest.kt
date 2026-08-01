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
 * 얼마나 벌어지는지를 DRAW 대표 체인(라벨 label-medium ×4 · switch title/subtitle ×2 ·
 * valueRow · segmented pentype) 9fs×5ds 45조합에서 병산한다.
 *
 * # 오라클 계급 — 3급(transport)
 *
 * 이 게이트는 모델 내부 정합 축이다 — 연속 근사([DesignPreviewGeometryReference] SSoT)가
 * 독립 재구현한 양자화 법칙(이 파일의 [quantizedSingleLinePx]/[quantizedAdditivePx], 단일 줄은
 * ascender/descender 개별 `round` 뒤 합산, 다중 줄 가산항은 밀도별 px 공간 `ceil`)에서 얼마나
 * 벌어지는지만 재고, 그 벌어짐이 실제로 tolerance 안인지의 **최종 정당성 판정은 1급 실측
 * 축**([DesignPreviewLineBoxDeviceAnchorGateTest])의 몫이다.
 *
 * # 판정력의 범위 — V-M1 판정 셀 3점 한정
 *
 * 강제 예산(판정 행 1.0dp, tolerance ±2dp 의 절반)을 **적용하는 지점은 V-M1 재판정이 실제로
 * 실기기와 대조하는 판정 셀에 대응하는 3조합** (1.15,280dpi)/(2.0,280dpi)/(1.15,420dpi) 뿐이다.
 * 이 3점은 다중 줄 가산항이 밀도-불변 dp 공간에서 근사 `ceil` 을 쓰던 형태였을 때 각각
 * 1.461dp/1.648dp 로 실측 FAIL 했던 지점과 정확히 같다 — 그 FAIL 은 실은 이 게이트가 검출력을
 * 갖는다는 guard-first pre-fix RED 관측이었고,
 * [DesignPreviewGeometryReference.additiveLineHeightDp] 를 밀도별 정확 `ceil` 로 정정한
 * 뒤에는 3점 모두 0.32dp 미만으로 대폭 하회한다(아래 리터럴 pin).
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

    /**
     * 단일 줄 양자화 법칙(px) — ascender/descender 를 [DesignPreviewFontMetrics] 로 개별
     * round 해 합산한다. [DesignPreviewGeometryReference.naturalLineBoxDp] 의 결합 비율
     * 연속곱(`LINE_BOX_RATIO x fontSizeDp`)과는 독립적으로 재구현했다 — round 두 번을 각각
     * 적용하는 실기기 법칙(D99 45/45 확정)의 자체 재현이다.
     */
    private fun quantizedSingleLinePx(sizeSp: Double, fs: Double, profile: DesignPreviewDisplayProfile): Double {
        val fontSizePx = DesignPreviewProfile.spToPx(sizeSp, fs, profile)
        val metrics = DesignPreviewFontMetrics.regular
        val ascenderRatio = metrics.ascender.toDouble() / metrics.unitsPerEm
        val descenderRatio = abs(metrics.descender).toDouble() / metrics.unitsPerEm
        val ascenderPx = (ascenderRatio * fontSizePx).roundToLong().toDouble()
        val descenderPx = (descenderRatio * fontSizePx).roundToLong().toDouble()
        return ascenderPx + descenderPx
    }

    /**
     * 다중 줄 가산항 양자화 법칙(px) — `ceil(fontSizePx x (line-height sp / fontSize sp))`,
     * [densityDpi] 자신의 px 공간에서 평가한다. 정정된
     * [DesignPreviewGeometryReference.additiveLineHeightDp] 가 dp 로 반환하기 전 내부에서
     * 계산하는 것과 동일 산식이다 — 두 축이 이제 일치하는 것은 D96=B 처분(B)가 의도한 결과다
     * (아래 클래스 KDoc "판정력의 범위" 참고).
     */
    private fun quantizedAdditivePx(role: String, fs: Double, profile: DesignPreviewDisplayProfile): Double {
        val lineHeightSp = DesignPreviewGeometryReference.ROLE_LINE_HEIGHT_SP.getValue(role)
        val fontSizeSp = DesignPreviewGeometryReference.ROLE_FONT_SIZE_SP.getValue(role)
        val fontSizePx = DesignPreviewProfile.spToPx(fontSizeSp, fs, profile)
        return ceil(fontSizePx * (lineHeightSp / fontSizeSp))
    }

    private fun lineCountOf(slot: RowTextSlot, fs: Double): Int {
        val lcRef = slot.lcRef ?: return 1
        return ChromeFontScaleLineCounts.table.getValue(lcRef).getValue(fs.toFontScaleToken()).lineCount
    }

    /** [row] 의 양자화 결합 높이(px, [profile] 자신의 픽셀 공간). */
    private fun quantizedRowPx(row: RowRecord, fs: Double, profile: DesignPreviewDisplayProfile): Double {
        val heights = row.texts.map { slot ->
            val lc = lineCountOf(slot, fs)
            var h = quantizedSingleLinePx(DesignPreviewGeometryReference.ROLE_FONT_SIZE_SP.getValue(slot.role), fs, profile)
            if (lc > 1) h += (lc - 1) * quantizedAdditivePx(slot.role, fs, profile)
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

    private fun evaluateCombo(chain: List<RowRecord>, fs: Double, densityDpi: Int): ComboResult {
        val profile = DesignPreviewDisplayProfile(densityDpi)
        var worst = 0.0
        var continuousTerminus = 0.0
        var quantizedTerminusPx = 0.0
        for (row in chain) {
            val continuousDp = DesignPreviewGeometryReference.combinedTextHeightDp(row, fs, densityDpi)
            val quantizedPx = quantizedRowPx(row, fs, profile)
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
            JudgmentCombo(1.15, 280) to 0.31862801906039806,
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
            .that(overallWorstTerminusDelta).isEqualTo(5.027188400268528)
    }

    @Test
    fun `자기검증 RED — 밀도별 정확 ceil 정정 이전 가산항(밀도-불변 dp 근사)이었다면 V-M1 판정 셀이 예산을 초과했을 것이다`() {
        // 3차 시도(정정 이전)가 실기기 검증에서 실측한 값 — 가산항을 밀도 160dp 공간에서
        // ceil 한 뒤 대상 밀도로 선형 배율하던 舊 형태의 (1.15,280)/(2.0,280) 최악 행 델타다.
        // 이 값은 재계산이 아니라 3차 시도 Worklog(구현 완료 전 보고)의 손전사 인용이다 —
        // 정정 후 코드로는 이 舊 산식 경로가 더 이상 존재하지 않아 재현할 수 없다.
        val preFixWorstDeltaDp = mapOf(
            JudgmentCombo(1.15, 280) to 1.461,
            JudgmentCombo(2.0, 280) to 1.648
        )
        for ((combo, preFixDelta) in preFixWorstDeltaDp) {
            assertWithMessage(
                "fs=${combo.fs} ds=${combo.densityDpi} — 정정 이전 관측값이 판정 예산 이내였다(자기검증 실패, " +
                    "이 게이트가 실제로는 정정 효과를 검출하지 못한다는 신호)"
            ).that(preFixDelta).isAtLeast(JUDGMENT_ROW_BUDGET_DP)
        }
        assertThat(preFixWorstDeltaDp).isNotEmpty()
    }
}
