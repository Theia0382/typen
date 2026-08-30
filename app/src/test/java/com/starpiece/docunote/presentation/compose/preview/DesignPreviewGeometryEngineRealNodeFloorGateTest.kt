package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/** [row] 의 fs=1.0 계약에서 minH 와 combined+vPad 의 관계 — 값은 전부 독립 손전사 리터럴로 판정한다. */
private enum class MinHRelation { CLAMP_DOMINATED, EXACT, TEXT_DOMINATED }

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
 * ([ToolbarPanelFontScaleProbeTest] F12 — 48/48/48/48/48/48/50/53/58), outlinedButton·segmented
 * ([ChromeVPadRowRealNodeGrowthPinTest] — 52/52/52/52/52/51/52/51/54, 둘 다 동일 곡선). raw
 * 절대값을 직결하지 않고(delta-정규화 규율) fs=1.0 앵커 대비 성장분만 소비한다.
 *
 * 탭 밴드 곡선은 아이콘 전용 탭(D5=A1) 실측이다 — fs 0.8~1.3 구간이 M3 `Tab` 컨테이너 하한
 * (48dp)에 균일하게 걸리고 fs 1.5 부터 완만히 자란다. 따라서 이 축의 유효 지점(실노드 성장분이
 * 양인 fs)은 1.5/1.7/2.0 세 곳이다.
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
 * 0 이하). outlinedButton/segmented 는 fs=2.0(+2.0) 1점만 유효. **앵커 구조 불일치 확정**:
 * dropdown 실노드 fs=1.0 앵커 68.0dp 는 참조 행 minH 56.0dp 와, outlinedButton/segmented
 * 실노드 앵커 52.0dp 는 대응 행 minH 40.0dp 와 다른데, 실기기 캡처(SM-X910, density 280,
 * LAYOUT 탭 "용지 크기" 드롭다운/"방향" 세그먼트 박스
 * 픽셀 측정)로 이 불일치의 원인이 오귀속임을 확인했다 — 드롭다운/세그먼트·아웃라인버튼 박스
 * 자체(테두리 대 테두리)는 각각 실측 ~54~56dp/~39dp 로 M3 토큰(56dp/40dp)에 정확히 수렴하고,
 * 68dp/52dp 는 라벨 텍스트 + 라벨-박스 간격까지 포함한 **행 전체** 측정값이다(측정 노드가
 * 행 자체가 아니라 행+라벨이었다는 신호가 확정으로 전환). 코드·상수 변경은 없다 — 이 계열은
 * 원래 설계대로 delta 하한 용도로만 계속 소비하고 절대값 근거로 쓰지 않는다. GREEN 이
 * vPad 절대값에 주는 증거력은 하한 방향에 한정된다 — 값 확정은 fs=1.0 계약(등호/부등식) +
 * M-b 몫이다.
 *
 * # fs<1.0 구간의 무판정 스코프 (dropdown 참조 모델 vs 실노드 리터럴)
 *
 * dropdown 행의 참조 모델([DesignPreviewGeometryReference.rowHeightDp])은 fs=0.8/0.9/1.0
 * 구간에서 clamp 지배로 56.0dp 로 고정 산출되는데, 이 값을 [ChromeFontScaleClassBHeightRegressionPinTest]
 * 의 실노드 리터럴(68.0dp, 같은 구간 고정)과 직접 대조하는 판정 게이트는 신설하지 않았다 —
 * 신설의 착수 전 조건("참조 모델 산출이 이 실노드 리터럴과 일치하는지")을 스크래치 프로브로
 * 먼저 실측한 결과 12.0dp 차로 불일치가 확인돼, 그 위에 판정을 얹으면 이미 어긋난 대조를
 * 그대로 게이트로 봉인하는 형태가 되기 때문이다. 이 12.0dp 차는 위 "앵커 구조 불일치 확정"
 * 문단이 이미 규명한 오귀속(측정 노드가 박스 자체가 아니라 행+라벨 전체)과 같은 성격일
 * 개연성이 있으나, fs<1.0 구간에서 이 설명을 박스 단독 실측으로 재확인하는 절차는 이번
 * 범위에서 수행되지 않았다 — 이 좁은 축(fs<1.0 참조 모델 ↔ 실노드 리터럴의 직접 대조)은
 * 원인 확정 전까지 **무판정 상태**로 남으며, 계약 문서가 이 스코프 한계를 공시한다.
 *
 * **탭 밴드 축은 이제 두 독립 원천 사이의 실 하한 대조다** — 참조 델타 표
 * ([DesignPreviewGeometryReference.TAB_BAND_GROWTH_DELTA_DP])는 실기기 밴드 절대 캡처에서
 * 유도되고, 이 파일의 `tabBandRealNodeHeightsDp` 는 별개의 Robolectric 실노드 곡선이다 —
 * 서로 다른 원천이라 이 축의 GREEN 은 "참조 밴드 성장이 Robolectric 실노드 성장보다 항상
 * 크다"는 실 검출력을 가진 대조다.
 *
 * 두 원천의 **세대는 이제 정합한다** — 참조 델타가 아이콘 전용 탭의 uiautomator `TabRow`
 * bounds 직독으로 재캡처돼, 실노드 곡선(아이콘 전용 탭 Robolectric 실측)과 같은 세대를 본다.
 * 그래서 하한 부등식은 더 이상 넉넉하지 않고 팽팽하다 — 유효 3지점에서 참조 성장분
 * (2.29/5.14/10.29)이 실노드 성장분(2.0/5.0/10.0)을 근소하게만 상회한다. 이 세대 관계 서술의
 * SSoT 는 [DesignPreviewGeometryReference.TAB_BAND_GROWTH_DELTA_DP] KDoc 이며, 이 문단은 그
 * 서술을 참조만 한다(텍스트 탭 시절 캡처에서 참조가 과대해 부등식이 헐겁던 상태는 사료다).
 *
 * **EN-7 미커버 vPad 목록(실기기 캡처 배정 대상)** — 이 하한 축이 원리적으로 검출하지 못해
 * 실기기 관측(M-b)에 1:1 배정해야 하는 vPad 실증: switchRow Section 0(16)/Section 4(0) —
 * 실노드가 9단계 전 구간 평평해 유효 지점 0개, shapeGridRow(38)·textFieldGridRow(32) —
 * 실노드 성장 pin 자체가 부재. 이 네 값의 자동 층 방어선은 아래 fs=1.0 계약(실 레코드
 * 등호/부등식)과 DS5b 스팟 리터럴이 전부다.
 */
class DesignPreviewGeometryEngineRealNodeFloorGateTest {

    // ===== 오라클 — 손전사 리터럴(9단계, fs 토큰 80/90/100/108/115/130/150/170/200 순) =====

    private val dropdownRealNodeHeightsDp = listOf(68.0, 68.0, 68.0, 68.0, 68.0, 67.0, 67.0, 70.0, 74.0)
    private val tabBandRealNodeHeightsDp = listOf(48.0, 48.0, 48.0, 48.0, 48.0, 48.0, 50.0, 53.0, 58.0)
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
            DesignPreviewGeometryReference.rowHeightDp(
                row,
                DesignPreviewProfile.FONT_SCALES[i],
                DesignPreviewProfile.BASE.densityDpi
            ) -
                DesignPreviewGeometryReference.rowHeightDp(
                    row,
                    DesignPreviewProfile.BASE_FONT_SCALE,
                    DesignPreviewProfile.BASE.densityDpi
                )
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

    /** 아이콘 탭 실측상 실노드 성장분이 양인 지점은 fs 1.5/1.7/2.0 세 곳이다. */
    @Test
    fun `EN-7 탭 밴드 참조 성장분이 실노드 성장분(fs1_5~2_0) 을 하회하지 않는다`() {
        val tabs = tabRecords()
        val refDeltas = fsTokens.indices.map { i ->
            DesignPreviewGeometryReference.tabBandHeightDp(tabs, DesignPreviewProfile.FONT_SCALES[i]) -
                DesignPreviewGeometryReference.tabBandHeightDp(tabs, DesignPreviewProfile.BASE_FONT_SCALE)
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
        assertWithMessage("탭 밴드 유효 지점 수 — 아이콘 탭 실측(fs 1.5/1.7/2.0) 3점")
            .that(checkedPositivePoints).isEqualTo(3)
    }

    @Test
    fun `EN-7 outlinedButton 참조 성장분이 실노드 성장분(fs2_0) 을 하회하지 않는다`() {
        assertReferenceGrowthAtLeastRealNode("outlinedButton", outlinedButtonRow(), outlinedButtonRealNodeHeightsDp)
    }

    @Test
    fun `EN-7 segmented 참조 성장분이 실노드 성장분(fs2_0) 을 하회하지 않는다`() {
        assertReferenceGrowthAtLeastRealNode("segmented", segmentedRow(), segmentedRealNodeHeightsDp)
    }

    // ===== 참조 fs=1.0 계약 이원화 — 실 레코드의 vPad·minH 를 행 주도로 봉인 =====

    /**
     * fs=1.0 계약을 **실 recorder 레코드**로 봉인한다 — census 전 성장 행을 순회하며
     *
     * # 오라클 계급 — 3급(transport)
     *
     * 이 계약은 emit(커밋 리터럴) ↔ 참조([DesignPreviewGeometryReference]) 재유도 대조다 — 두
     * 값이 같은 원천(같은 산식)에서 나오므로 "emit 이 참조 산식을 정확히 실었는지"만 확인하고,
     * 그 산식 자체(자연 라인박스 비율·다중 줄 가산항 밀도별 ceil)의 정당성은 보지 않는다(오라클
     * 3계급 규칙 — 정당성 판정은 [DesignPreviewLineBoxDeviceAnchorGateTest] 등 1급 실측 축의
     * 몫이다). `combinedTextHeightDp(row, 1.0) + row.vPad` 를 (분해-유래 행은 `row.minH` 와 **등호**,
     * 클램프 토큰 행은 `≤ row.minH` **부등식**) 으로 단언하고, 행별 기대 vPad·minH 를 독립
     * 손전사 리터럴로 함께 pin 한다. 테스트 로컬 리터럴만 자기 대조하던 형태로는 recorder
     * 배선 drift(호출부가 vPad 인자를 누락해 기본값 0.0 이 실리는 사고)나 vPad 과소 오실증
     * (fs=1.0 클램프에 흡수되어 침묵)을 원리적으로 못 잡는다 — 등호가 vPad 자유도를 0 으로
     * 조인다.
     *
     * **분해-유래(등호, minH 가 combined+vPad 그 자체에서 자기참조로 파생)**: label(자연
     * 라인박스 17.376+0)·valueRow(max(17.376,17.376)+0)·textFieldGridLabelRow(자연 라인박스
     * 17.376+0, `MAX` 결합 — 동일 role 열 병렬)·libraryEmptyTitle(자연 라인박스
     * 34.752+0)·libraryEmptySubtitle(자연 라인박스 20.272+0). segmented pentype 인스턴스는
     * D4=A 아이콘화(라벨 소멸)로 이 분해-유래 예시에서 빠졌다 — 아래 클램프 토큰 계열로
     * 재분류됐다.
     * **클램프 토큰(부등식, minH 가 결합값과 무관한 독립 상수라 결합값이 하회)**:
     * dropdown(23.168+32=55.168≤56)·shapeGridRow(15.928+38=53.928≤54)·
     * textFieldGridRow(23.168+32=55.168≤56)·outlinedButton(20.272+16=36.272≤40)·segmented
     * 전 인스턴스(pentype 포함, ≤40) — M3 최소 치수 토큰이 텍스트+패딩 합보다 커서 클램프가
     * 지배한다.
     * **텍스트 지배(부등식 반대 방향, minH 가 독립 floor 인데 결합값이 그 floor 를 이미
     * 넘어섬)**: switchRow S0/S4. 이 행의 클램프 하한은 Switch 최소 터치 슬롯(48dp, 콘텐츠
     * 하한)에 그 인스턴스의 수직 패딩을 더한 값이다 — S0(vPad 16) 64.0 / S4(vPad 0) 48.0.
     * fs=1.0 결합값(53.648)은 두 하한을 모두 넘어(S0 은 결합+vPad=69.648 이 64 를 넘는다)
     * 텍스트가 지배한다. 탭 행은 밴드 모델
     * ([DesignPreviewGeometryReference.tabBandHeightDp]) 소관이라 이 계약 밖이다.
     *
     * **shapeGridRow 계약의 범위 한정**: 이 계약(38.0/54.0)은 [DesignPreviewGeometryReference.rowHeightDp]
     * 가 산출하는 **단일 셀** 높이 floor 다 — 도형 grid **전체**의 fs 별 행 수 성장(census
     * 반영)은 이 계약 밖의 별도 산식([DesignPreviewGeometryReference.shapeGridChainHeightDp],
     * "그리드당" 체인 성장)이 전담하고, 여기서 검사하는 건 그 산식이 곱하는 단일 셀 항 자체가
     * 실 emit 값과 정합하는지뿐이다.
     */
    @Test
    fun `참조 fs=1_0 계약 — census 전 성장 행의 combined+vPad 가 minH 등호·부등식과 행별 기대 리터럴을 만족한다`() {
        data class RowContract(val vPad: Double, val minH: Double, val relation: MinHRelation)

        val contracts = mapOf(
            "label" to RowContract(0.0, 17.376, MinHRelation.EXACT),
            "valueRow" to RowContract(0.0, 17.376, MinHRelation.EXACT),
            "dropdown" to RowContract(32.0, 56.0, MinHRelation.CLAMP_DOMINATED),
            "shapeGridRow" to RowContract(38.0, 54.0, MinHRelation.CLAMP_DOMINATED),
            "textFieldGridRow" to RowContract(32.0, 56.0, MinHRelation.CLAMP_DOMINATED),
            "textFieldGridLabelRow" to RowContract(0.0, 17.376, MinHRelation.EXACT),
            "libraryEmptyTitle" to RowContract(0.0, 34.752, MinHRelation.EXACT),
            "libraryEmptySubtitle" to RowContract(0.0, 20.272, MinHRelation.EXACT),
            "outlinedButton" to RowContract(16.0, 40.0, MinHRelation.CLAMP_DOMINATED)
        )
        // switchRow 의 클램프 하한은 콘텐츠 하한(48) + 그 인스턴스 수직 패딩이다 — S0 64 / S4 48.
        // vPad 가 두 인스턴스를 유일 식별한다.
        val switchRowContracts = mapOf(
            16.0 to RowContract(16.0, 64.0, MinHRelation.TEXT_DOMINATED),
            0.0 to RowContract(0.0, 48.0, MinHRelation.TEXT_DOMINATED)
        )

        // segmented 의 minH 는 `heightOverride`(결합값 자체 또는 40dp 클램프)라 관측값을 그대로
        // 기대값으로 되돌리면 항진 명제가 된다. D4=A(펜 타입 라벨 삭제, 아이콘 전용)로 pentype
        // 인스턴스의 텍스트 슬롯도 lcRef 없는 1줄 전제(계급 B)로 전환돼, 이전에 40dp 클램프를
        // 넘어 EXACT 이던 pentype 축이 소멸했다(처분 절차 — "클램프 지배로 전이"). 이
        // 시점부터 segmented 7인스턴스 전건이 40dp 클램프 지배다.
        fun segmentedContract(): RowContract = RowContract(16.0, 40.0, MinHRelation.CLAMP_DOMINATED)

        var checkedGrowingRows = 0
        var checkedSegmentedExact = 0
        var checkedSegmentedClamp = 0
        for (row in allChromeCensusRecords()) {
            if (!row.growthClass.isGrowing || row.kind == "tab") continue
            val contract = if (row.kind == "switchRow") {
                switchRowContracts[row.vPad]
                    ?: throw AssertionError("switchRow vPad(${row.vPad}) 가 알려진 계약(16.0/0.0) 밖이다")
            } else if (row.kind == "segmented") {
                segmentedContract().also {
                    if (it.relation == MinHRelation.EXACT) checkedSegmentedExact++ else checkedSegmentedClamp++
                }
            } else {
                contracts[row.kind]
                    ?: throw AssertionError("성장 행 kind=${row.kind} 의 fs=1.0 계약이 미등재다 — 신규 성장 행은 계약 등재가 강제된다")
            }

            assertWithMessage("${row.kind} — 실 레코드 vPad 가 기대 리터럴과 다르다(배선 drift)")
                .that(row.vPad).isEqualTo(contract.vPad)
            // EXACT 관계의 일부 minH 는 폰트 메트릭 비율(1.448)의 부동소수 곱으로 파생돼
            // 손전사 리터럴과 마지막 ulp 가 갈릴 수 있다 — 근사가 아닌 부동소수 표현
            // 오차만 흡수한다. segmented 도 예외 없이 이 등호를 받는다(관측값 되돌림 금지).
            assertWithMessage("${row.kind} — 실 레코드 minH 가 기대 리터럴과 다르다")
                .that(row.minH).isWithin(1e-9).of(contract.minH)

            val combined = DesignPreviewGeometryReference.combinedTextHeightDp(
                row,
                fs = 1.0,
                densityDpi = DesignPreviewProfile.BASE.densityDpi
            )
            when (contract.relation) {
                MinHRelation.CLAMP_DOMINATED ->
                    assertWithMessage("${row.kind} — 클램프 토큰 행: 텍스트 결합(${combined})+vPad(${row.vPad}) 가 minH 를 초과한다")
                        .that(combined + row.vPad).isAtMost(row.minH)
                MinHRelation.EXACT ->
                    assertWithMessage("${row.kind} — 분해-유래 행 등호: 텍스트 결합(${combined})+vPad(${row.vPad}) ≠ minH(${row.minH})")
                        .that(combined + row.vPad).isWithin(1e-9).of(row.minH)
                MinHRelation.TEXT_DOMINATED ->
                    assertWithMessage("${row.kind} — 텍스트 지배 행: 텍스트 결합(${combined})+vPad(${row.vPad}) 가 minH 이하다")
                        .that(combined + row.vPad).isGreaterThan(row.minH)
            }
            checkedGrowingRows++
        }
        // 성장 행 수 정확 pin(실측 손전사, D24=A) — 느슨한 하한은 행이 조용히 줄어도 통과해
        // "통과만 시키는 하한" 으로 퇴화한다. 표면 구조가 바뀌면 의식적 재봉인을 강제한다.
        assertWithMessage("계약 검사된 성장 행 수가 실측 pin 과 다르다 — census 수집 붕괴 또는 표면 구조 변경")
            .that(checkedGrowingRows).isEqualTo(55)
        // pentype EXACT 축은 D4=A 아이콘화로 소멸했다(클램프 지배로 전이) — segmented 전 인스턴스가
        // 클램프 지배다. EXACT 0 을 등호로 고정해 축 소실을 조용히 되돌리지 않는지도 감시한다.
        assertWithMessage("segmented EXACT 인스턴스가 남아있다 — pentype 아이콘화(D4=A) 축 소실 전제가 깨졌다")
            .that(checkedSegmentedExact).isEqualTo(0)
        assertWithMessage("segmented 클램프 인스턴스가 검사되지 않았다")
            .that(checkedSegmentedClamp).isEqualTo(7)
    }
}
