package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * EN-7(참조-실노드 성장 하한) — [DesignPreviewGeometryReference] 의 참조 산식이 실 노드 h(fs)
 * 곡선의 **성장분**(fs=1.0 앵커 대비 delta)에 미달하지 않는지 대조한다.
 *
 * # 존재 이유
 *
 * [DesignPreviewGeometryEngineParityGateTest](EN-1) 는 참조≡엔진 parity 렌즈라 양쪽이 같은
 * 방향으로 틀린 공동 결함에 GREEN 이다 — 참조 산식이 텍스트 슬롯 결합 높이만 보고 실 컴포저블의
 * 수직 패딩·컨테이너 상수 성분을 놓치면(vPad 부재), 참조·엔진 둘 다 성장 0 을 내면서도
 * parity 는 유지된다. 이 클래스는 참조 산식을 **엔진과 무관한 실 노드 관측**에 대조하는
 * 독립 축이다.
 *
 * # 오라클과 단언 형태
 *
 * 오라클은 이미 커밋된 손전사 리터럴 4계열이다: dropdown
 * ([ChromeFontScaleClassBHeightRegressionPinTest] — 68/68/68/68/68/67/67/70/74), 탭 밴드
 * ([ToolbarPanelFontScaleProbeTest] F12 — 52/54/56/57/58/59/62/64/72), outlinedButton·segmented
 * ([ChromeVPadRowRealNodeGrowthPinTest] — 52/52/52/52/52/51/52/51/54, 둘 다 동일 곡선). raw
 * 절대값을 직결하지 않고(delta-정규화 규율) fs=1.0 앵커 대비 성장분만 소비한다.
 *
 * 단언은 **하한 부등식**이다 — 실노드 성장분이 양(+)인 (행, fs) 지점에서만
 * `참조 성장분(fs) ≥ 실노드 성장분(fs)`. 오차 방향성 규율(조기-wrap/과대 할당은
 * artifact-safe, 과소 추종이 유일 위험축)에 따라 하한 단언이 위험축을 검출한다. 실노드
 * 성장분이 0 이하인 지점은 검출 표면 밖이다(과대 검출은 이 축의 목적이 아니다) —
 * switchRow Section 0 는 9단계 전 구간 실노드 성장분이 0([ChromeVPadRowRealNodeGrowthPinTest]
 * 실측 — `Switch` 컴포넌트 자신의 고정 높이가 텍스트 결합 높이를 상회해 Row 전체 높이를
 * 지배)이라 유효 검출 지점이 없다(제외 사유는 실 성장 부재이지 커버리지 결손이 아니다).
 *
 * # 증거력 한계
 *
 * dropdown 은 9점 중 fs=1.7(+2.0)·fs=2.0(+6.0) 2점만 유효(그 외 구간은 실노드 성장분이
 * 0 이하). outlinedButton/segmented 는 fs=2.0(+2.0) 1점만 유효. 탭 밴드는 fs=1.08~2.0
 * 6점 전부 유효(단조 성장 곡선). 앵커 구조 불일치(dropdown 실노드 fs=1.0 앵커 68.0dp 는
 * 참조 행 minH 56.0dp 와 다른 박스 구조) 로, GREEN 이 vPad 절대값에 주는 증거력은 하한
 * 방향에 한정된다 — 값 확정은 fs=1.0 계약(등호/부등식) + M-b 몫이다.
 */
class DesignPreviewGeometryEngineRealNodeFloorGateTest {

    // ===== 오라클 — 손전사 리터럴(9단계, fs 토큰 80/90/100/108/115/130/150/170/200 순) =====

    private val dropdownRealNodeHeightsDp = listOf(68.0, 68.0, 68.0, 68.0, 68.0, 67.0, 67.0, 70.0, 74.0)
    private val tabBandRealNodeHeightsDp = listOf(52.0, 54.0, 56.0, 57.0, 58.0, 59.0, 62.0, 64.0, 72.0)
    private val outlinedButtonRealNodeHeightsDp = listOf(52.0, 52.0, 52.0, 52.0, 52.0, 51.0, 52.0, 51.0, 54.0)
    private val segmentedRealNodeHeightsDp = listOf(52.0, 52.0, 52.0, 52.0, 52.0, 51.0, 52.0, 51.0, 54.0)

    private val fsTokens = DesignPreviewProfile.FONT_SCALES.map { it.toFontScaleToken() }
    private val anchorIndex = fsTokens.indexOf(DesignPreviewProfile.BASE_FONT_SCALE.toFontScaleToken())

    /** [heightsDp] 를 fs=1.0 앵커 대비 델타로 옮긴다(delta-정규화 규율). */
    private fun deltas(heightsDp: List<Double>): List<Double> {
        val anchor = heightsDp[anchorIndex]
        return heightsDp.map { it - anchor }
    }

    /**
     * [row] 의 참조 성장분(fs)([DesignPreviewGeometryReference.rowHeightDp] 소비, fs=1.0 대비
     * delta)이 [realNodeHeightsDp] 의 실노드 성장분이 양(+)인 전 지점에서 그 값 이상인지
     * 단언한다.
     */
    private fun assertReferenceGrowthAtLeastRealNode(label: String, row: RowRecord, realNodeHeightsDp: List<Double>) {
        val refDeltas = fsTokens.indices.map { i ->
            DesignPreviewGeometryReference.rowHeightDp(row, DesignPreviewProfile.FONT_SCALES[i]) -
                DesignPreviewGeometryReference.rowHeightDp(row, DesignPreviewProfile.BASE_FONT_SCALE)
        }
        val realDeltas = deltas(realNodeHeightsDp)

        var checkedPositivePoints = 0
        fsTokens.indices.forEach { i ->
            if (realDeltas[i] > 0.0) {
                checkedPositivePoints++
                assertWithMessage(
                    "$label fs=${fsTokens[i]} — 참조 성장분(${refDeltas[i]})이 실노드 성장분" +
                        "(${realDeltas[i]}) 미만이다(과소 추종 — EN-7 위반)"
                ).that(refDeltas[i]).isAtLeast(realDeltas[i])
            }
        }
        assertWithMessage("$label — 실노드 성장분이 양(+)인 유효 검출 지점이 0개다(오라클 리터럴 확인 필요)")
            .that(checkedPositivePoints).isGreaterThan(0)
    }

    private val generator = DesignPreviewChromeMockupGenerator(DesignPreviewDisplayProfile(280))

    private fun dropdownRow(): RowRecord {
        var r: List<RowRecord> = emptyList()
        generator.homeTabContent(rowRecorderOut = { r = it.records })
        return r.single { it.kind == "dropdown" }
    }

    private fun tabRecords(): List<RowRecord> {
        var r: List<RowRecord> = emptyList()
        generator.tabRow(DesignPreviewChromeMockupGenerator.ChromeTab.HOME, recorderOut = { r = it.records })
        return r
    }

    private fun outlinedButtonRow(): RowRecord {
        var r: List<RowRecord> = emptyList()
        generator.insertTabContent(rowRecorderOut = { r = it.records })
        return r.first { it.kind == "outlinedButton" }
    }

    private fun segmentedRow(): RowRecord {
        var r: List<RowRecord> = emptyList()
        generator.drawTabContent(rowRecorderOut = { r = it.records })
        return r.single { it.kind == "segmented" }
    }

    @Test
    fun `EN-7 dropdown 참조 성장분이 실노드 성장분(fs1_7,fs2_0) 을 하회하지 않는다`() {
        assertReferenceGrowthAtLeastRealNode("dropdown", dropdownRow(), dropdownRealNodeHeightsDp)
    }

    @Test
    fun `EN-7 탭 밴드 참조 성장분이 실노드 성장분(fs1_08~2_0) 을 하회하지 않는다`() {
        val tabs = tabRecords()
        val refDeltas = fsTokens.indices.map { i ->
            DesignPreviewGeometryReference.maxRowHeightDp(tabs, DesignPreviewProfile.FONT_SCALES[i]) -
                DesignPreviewGeometryReference.maxRowHeightDp(tabs, DesignPreviewProfile.BASE_FONT_SCALE)
        }
        val realDeltas = deltas(tabBandRealNodeHeightsDp)

        var checkedPositivePoints = 0
        fsTokens.indices.forEach { i ->
            if (realDeltas[i] > 0.0) {
                checkedPositivePoints++
                assertWithMessage(
                    "탭 밴드 fs=${fsTokens[i]} — 참조 성장분(${refDeltas[i]})이 실노드 성장분" +
                        "(${realDeltas[i]}) 미만이다(과소 추종 — EN-7 위반)"
                ).that(refDeltas[i]).isAtLeast(realDeltas[i])
            }
        }
        assertThat(checkedPositivePoints).isGreaterThan(0)
    }

    @Test
    fun `EN-7 outlinedButton 참조 성장분이 실노드 성장분(fs2_0) 을 하회하지 않는다`() {
        assertReferenceGrowthAtLeastRealNode("outlinedButton", outlinedButtonRow(), outlinedButtonRealNodeHeightsDp)
    }

    @Test
    fun `EN-7 segmented 참조 성장분이 실노드 성장분(fs2_0) 을 하회하지 않는다`() {
        assertReferenceGrowthAtLeastRealNode("segmented", segmentedRow(), segmentedRealNodeHeightsDp)
    }

    // ===== 참조 fs=1.0 계약 이원화(§2.2.3) — vPad 후보 값의 독립 산술 자기 검증 =====

    /**
     * javap/소스로 실증한 vPad 후보(§2.2.2 근거 표)가 fs=1.0 텍스트 결합 높이와 함께 minH 를
     * 벗어나지 않는지 — **[RowRecord.vPad] 를 아직 참조하지 않는다**(이 값은 Stage 40 Step 2
     * 가 신설한다). `DesignPreviewGeometryReference.textSlotHeightDp` 로 fs=1.0 텍스트 높이만
     * 독립 재계산하고, vPad 후보는 이 테스트가 리터럴로 직접 쥔다(생성기 상수 재유도 아님 —
     * 실 emit 상수 `OUTLINED_BUTTON_HEIGHT_DP` 등은 아래 [row.minH] 값 그 자체로 이미
     * 대조된다).
     *
     * **분해-유래 minH 행**(등호 — vPad 자유도 0): dropdown(24+32=56), outlinedButton
     * (20+16=36 ≤ 40, 실은 클램프 지배라 아래 분류 재확인), switchRow Section 0(36+16=52).
     * **클램프 토큰 minH 행**(부등식): switchRow Section 4(36+0=36 ≤ 48), segmented
     * (labelLarge 20+16=36 ≤ 40, labelSmall 16+16=32 ≤ 40).
     *
     * outlinedButton 은 §2.2.2 표에서 "M3 토큰 유래 vPad" 로 분류되지만 fs=1.0 산술은
     * `20+16=36 < 40` 로 등호가 아니라 클램프가 지배함이 이 계산에서 재확인된다(표 각주 —
     * `ButtonDefaults.MinHeight` 자체가 텍스트+패딩 합보다 큰 M3 최소 치수 토큰).
     */
    @Test
    fun `참조 fs=1_0 계약 — vPad 후보가 텍스트 결합 높이와 함께 minH 부등식을 만족한다`() {
        fun textH(role: String, fs: Double = 1.0) = DesignPreviewGeometryReference.textSlotHeightDp(RowTextSlot(role), fs)

        // 분해-유래(등호) — dropdown/switchRow Section 0
        assertWithMessage("dropdown — bodyLarge(fs=1.0) + vPad(32) 가 minH(56) 와 다르다")
            .that(textH("body-large") + 32.0).isEqualTo(56.0)
        assertWithMessage("switchRow Section 0 — bodyMedium+bodySmall(fs=1.0) + vPad(16) 가 minH(52) 와 다르다")
            .that(textH("body-medium") + textH("body-small") + 16.0).isEqualTo(52.0)

        // 클램프 토큰(부등식) — outlinedButton/switchRow Section 4/segmented
        assertThat(textH("label-large") + 16.0).isAtMost(40.0) // outlinedButton
        assertThat(textH("body-medium") + textH("body-small") + 0.0).isAtMost(48.0) // switchRow Section 4
        assertThat(textH("label-large") + 16.0).isAtMost(40.0) // segmented(기본 labelLarge)
        assertThat(textH("label-small") + 16.0).isAtMost(40.0) // segmented(패턴 labelSmall)
    }
}
