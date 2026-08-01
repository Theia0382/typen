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
 * 행·체인 단위 이동량은 별도 원장을 두지 않는다 — 행 높이는
 * `max(minH, 텍스트 결합 + vPad)` 이고 체인은 그 행 높이의 좌→우 fold 이므로, 이 역할 원장에서
 * [DesignPreviewGeometryReference.rowHeightDp]/[DesignPreviewGeometryReference.chainBottomDp]
 * 를 경유해 기계적으로 파생된다(파생 결과의 고정은 각 하류 pin 게이트가 담당한다).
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
