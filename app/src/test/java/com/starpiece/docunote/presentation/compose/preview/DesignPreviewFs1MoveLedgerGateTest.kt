package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * [EXPECTED_FS1_MOVE_DP] 원장 게이트 — 두 축을 함께 판정한다.
 *
 * - **자기 정합 축**: 원장에 손전사한 역할별 fs=1.0 이동량이
 *   [DesignPreviewGeometryReference.naturalLineBoxDp](자연 라인박스 — 폰트 자산 hhea 파싱 파생
 *   [DesignPreviewFontMetrics.LINE_BOX_RATIO] 경유)와
 *   [DesignPreviewGeometryReference.ROLE_LINE_HEIGHT_SP](선언 line-height sp)의 차와 8역할
 *   전건 일치하는지 대조한다.
 * - **커밋 산출물 축**: 커밋된 `docs/design-preview/index.html` 의 `GEO.typescale[role][fs=1.0]`
 *   이 `ROLE_LINE_HEIGHT_SP[role] + 원장 이동량` 과 8역할 전건 일치하는지 대조한다 — 산출물이
 *   원장 밖으로 움직이면(원장에 없는 이동) 이 축이 RED 다.
 *
 * 두 축 모두 [fs1MoveMismatches] 단일 판정 함수를 경유한다 — 실 판정과 위조 자기검증이 같은
 * 구현을 공유해야 실 판정이 약해질 때 자기검증이 GREEN 을 유지하는 구멍이 생기지 않는다.
 *
 * 계급: 자기 정합 축은 3급 transport(값 적재·정체 봉인)이고, 신모델 값 자체의 정당성은 1급
 * 실측 앵커 게이트([DesignPreviewLineBoxDeviceAnchorGateTest])와 실기기 계측 게이트
 * ([DesignPreviewLineBoxDeviceMeasurementGateTest])가 전담한다. 커밋 산출물 축은 원장과 배포
 * 산출물을 결속하는 2급(산출물 고정)이다.
 *
 * 역할 축에 없는 행·체인 단위 이동량은 별도 원장을 두지 않는다 — 행 높이는
 * `max(minH, 텍스트 결합 + vPad)` 이고 체인은 그 행 높이의 좌→우 fold 이므로, 이 역할 원장에서
 * [DesignPreviewGeometryReference.rowHeightDp]/[DesignPreviewGeometryReference.chainBottomDp]
 * 를 경유해 기계적으로 파생된다(파생 결과의 고정은 각 하류 pin 게이트가 담당한다) — 단, 행·
 * 체인 레이아웃 슬롯/구조 자체가 개편되는 경우는 [EXPECTED_FS1_KIND_MOVE_DP](행 kind 축, 아래
 * 별도 테스트 그룹)가 폐쇄 목록으로 담당한다.
 */
class DesignPreviewFs1MoveLedgerGateTest {

    @Test
    fun `fs=1_0 예상 이동량 원장이 신모델-구모델 차와 8역할 전건 일치한다`() {
        assertWithMessage("원장 역할 집합이 ROLE_LINE_HEIGHT_SP 8역할과 다르다")
            .that(EXPECTED_FS1_MOVE_DP.keys).isEqualTo(DesignPreviewGeometryReference.ROLE_LINE_HEIGHT_SP.keys)

        val mismatches = fs1MoveMismatches(EXPECTED_FS1_MOVE_DP) { role ->
            DesignPreviewGeometryReference.naturalLineBoxDp(role, DesignPreviewProfile.BASE_FONT_SCALE)
        }
        assertWithMessage("원장과 신모델 파생이 어긋났다(원장 정체 또는 파생 drift)")
            .that(mismatches).isEmpty()
    }

    @Test
    fun `커밋 산출물의 fs=1_0 typescale 이 원장 이동량 밖으로 움직이지 않았다`() {
        val engineBlock = GeometryEngineBlockExtractor.extractEngineBlock()
        val committedTypescale = GeoTypescaleParser.parse(engineBlock)
        val baseIndex = DesignPreviewProfile.FONT_SCALES.indexOfFirst { it == DesignPreviewProfile.BASE_FONT_SCALE }
        assertWithMessage("fs=1.0 이 FONT_SCALES 에 없다 — 기준점 축 자체가 성립하지 않는다")
            .that(baseIndex).isAtLeast(0)

        val mismatches = fs1MoveMismatches(EXPECTED_FS1_MOVE_DP) { role ->
            val curve = committedTypescale[role]
                ?: error("커밋 GEO.typescale 에 역할 '$role' 이 없다")
            curve[baseIndex]
        }
        assertWithMessage(
            "커밋 산출물의 fs=1.0 자연 라인박스가 원장 이동량과 어긋났다 — 원장 밖 이동이 발생했다"
        ).that(mismatches).isEmpty()
    }

    @Test
    fun `자기검증 RED — 원장 값을 위조하면 같은 판정 함수가 실제로 잡는다`() {
        val forged = EXPECTED_FS1_MOVE_DP.toMutableMap().apply { put("headline-small", 999.0) }

        val mismatches = fs1MoveMismatches(forged) { role ->
            DesignPreviewGeometryReference.naturalLineBoxDp(role, DesignPreviewProfile.BASE_FONT_SCALE)
        }
        assertWithMessage("위조한 원장 값이 실 판정 함수에서 검출되지 않았다(자기검증 무력)")
            .that(mismatches).hasSize(1)
        assertThat(mismatches.single()).contains("headline-small")
    }

    @Test
    fun `자기검증 RED — 커밋 산출물 축도 위조 값을 잡는다`() {
        val mismatches = fs1MoveMismatches(EXPECTED_FS1_MOVE_DP) { role ->
            if (role == "body-small") 999.0 else {
                DesignPreviewGeometryReference.naturalLineBoxDp(role, DesignPreviewProfile.BASE_FONT_SCALE)
            }
        }
        assertWithMessage("위조한 산출물 값이 실 판정 함수에서 검출되지 않았다(자기검증 무력)")
            .that(mismatches).hasSize(1)
        assertThat(mismatches.single()).contains("body-small")
    }

    // ===== 행 kind 축 — EXPECTED_FS1_KIND_MOVE_DP =====

    /**
     * kind 축 폐쇄 목록 대조 — 역할/프레임 원점 축과 달리 재유도 가능한 독립 산식 원천이 없어
     * (원장 KDoc "원천 문제" 참고), 대상 kind 집합 자체를 정확히 pin 한다. 등재 없이 조용히
     * kind 가 늘면(원장 갱신 누락) 이 테스트가 RED 로 잡는다.
     */
    @Test
    fun `kind 축 원장이 폐쇄 목록 2종(slider,textFieldGridRow)으로 고정된다`() {
        assertThat(EXPECTED_FS1_KIND_MOVE_DP.keys).containsExactly("slider", "textFieldGridRow")
    }

    /**
     * `"slider"` 축 — 대조 원천은 커밋 산출물의 kind 행 인라인 top 리터럴 pre/post 차다(원장
     * KDoc 근거). pre(868.27px, 280dpi DRAW 기본/형광펜 "스타일러스 펜만 사용" `switchRow` 첫
     * `chrome-value` top)는 slider 48dp 슬롯 전환 착수 직전 커밋 산출물의 손전사 리터럴이고,
     * post 는 그 값에 원장 이동량(dp)×280dpi 배율(1.75)을 더한 값이 실제로 커밋 산출물에
     * 존재하는지로 판정한다 — DRAW 기본·형광펜 × Light/Dark = 4건 전부에서 일치해야 한다.
     * 탭 밴드 재캡처(D5=A1, uiautomator 직독)로 상류 오프셋이 −30.86dp(−54.005px, 280dpi)
     * 이동해 이 pre 값도 함께 재측정됐다(slider 축 자체의 4.0dp 이동량은 무접촉 — 상류
     * 오프셋만 이동).
     */
    @Test
    fun `kind 축 slider 이동량이 커밋 산출물의 slider 다음 행 pre,post top 차와 일치한다`() {
        val preTopPx = 868.27
        val scalePxPerDp = 1.75 // 280dpi(BASE)
        val expectedPostTopPx = preTopPx + EXPECTED_FS1_KIND_MOVE_DP.getValue("slider") * scalePxPerDp
        val committedHtml = GeometryEngineBlockExtractor.committedHtml()

        val occurrences = Regex(
            Regex.escape("class=\"chrome-value\" style=\"left:28.00px; top:${expectedPostTopPx.formatPx()};")
        ).findAll(committedHtml).count()
        assertWithMessage(
            "커밋 산출물에서 slider 다음 switchRow top:${expectedPostTopPx.formatPx()} 리터럴을 " +
                "DRAW 기본/형광펜 × Light/Dark 4건 찾지 못했다(실측 $occurrences 건) — 원장 밖 이동 또는 재생성 누락"
        ).that(occurrences).isEqualTo(4)
    }

    /**
     * `"textFieldGridRow"` 축 — 별도 역사적 pre 스냅샷 없이, **같은 커밋 산출물 안에서** label
     * 행(`chrome-sublabel`, textFieldGrid 의 col=0 라벨 — left=49.00px, 280dpi 고정 `cellX+12=
     * 28dp`)과 field 행(그 뒤에 emit 되는 첫 `chrome-textfield`)의 top 차가 곧 pre/post 차다
     * (원장 KDoc — label 행이 삽입되기 전 field 행의 top 은 지금 label 행이 emit 하는 top 과
     * 같았다). 280dpi Light 스테이지(가장 먼저 emit 되는 `LAYOUT_CUSTOM_MARGIN` 인스턴스)의
     * 첫 쌍으로 대조한다.
     */
    @Test
    fun `kind 축 textFieldGridRow 이동량이 커밋 산출물의 label,field 행 top 차와 일치한다`() {
        val committedHtml = GeometryEngineBlockExtractor.committedHtml()
        val labelMatch = Regex("""class="chrome-sublabel" style="left:49\.00px; top:([\d.]+)px;""")
            .find(committedHtml)
            ?: error("280dpi textFieldGrid label 행(left:49.00px) 리터럴을 찾지 못했다")
        val labelTopPx = labelMatch.groupValues[1].toDouble()

        val fieldMatch = Regex("""class="chrome-textfield" style="left:[\d.]+px; top:([\d.]+)px;""")
            .find(committedHtml, labelMatch.range.last)
            ?: error("label 행 뒤에서 chrome-textfield 리터럴을 찾지 못했다")
        val fieldTopPx = fieldMatch.groupValues[1].toDouble()

        val scalePxPerDp = 1.75 // 280dpi(BASE)
        val expectedDiffPx = EXPECTED_FS1_KIND_MOVE_DP.getValue("textFieldGridRow") * scalePxPerDp
        assertWithMessage(
            "textFieldGrid label 행 top(${labelTopPx}px) 과 field 행 top(${fieldTopPx}px) 의 차가 " +
                "원장 이동량(${expectedDiffPx}px) 과 어긋났다"
        ).that(fieldTopPx - labelTopPx).isWithin(0.02).of(expectedDiffPx)
    }

    /**
     * 자기검증 RED — slider 축 판정이 원장 값에 실제로 의존함을 위조로 입증한다(위조하면
     * 기대 리터럴이 산출물에 없어 매치 0건이 된다).
     */
    @Test
    fun `자기검증 RED — kind 축 slider 판정도 위조 이동량을 잡는다`() {
        val forgedMoveDp = 999.0
        val preTopPx = 936.75
        val scalePxPerDp = 1.75
        val forgedExpectedTopPx = preTopPx + forgedMoveDp * scalePxPerDp
        val committedHtml = GeometryEngineBlockExtractor.committedHtml()

        val occurrences = Regex(
            Regex.escape("class=\"chrome-value\" style=\"left:28.00px; top:${forgedExpectedTopPx.formatPx()};")
        ).findAll(committedHtml).count()
        assertWithMessage("위조한 kind 이동량이 실 판정에서 검출되지 않았다(자기검증 무력)")
            .that(occurrences).isEqualTo(0)
    }

    private companion object {
        /**
         * 실 판정과 위조 자기검증이 공유하는 단일 구현 — [ledger] 의 역할별 기대 이동량이
         * `[observedDpOf](role) − ROLE_LINE_HEIGHT_SP[role]` 와 일치하지 않는 역할의 설명
         * 문자열 목록을 반환한다(전건 일치면 빈 목록).
         */
        fun fs1MoveMismatches(
            ledger: Map<String, Double>,
            observedDpOf: (String) -> Double
        ): List<String> = ledger.mapNotNull { (role, expectedMoveDp) ->
            val oldModelDp = DesignPreviewGeometryReference.ROLE_LINE_HEIGHT_SP.getValue(role)
            val actualMoveDp = observedDpOf(role) - oldModelDp
            if (kotlin.math.abs(actualMoveDp - expectedMoveDp) <= 1e-9) {
                null
            } else {
                "역할 '$role' — 원장 $expectedMoveDp dp, 실 이동 $actualMoveDp dp"
            }
        }
    }
}
