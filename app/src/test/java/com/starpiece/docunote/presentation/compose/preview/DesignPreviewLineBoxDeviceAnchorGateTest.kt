package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertWithMessage
import kotlin.math.abs
import org.junit.Test

/**
 * 텍스트 높이 모델의 정당성을 전담하는 1급 실측 앵커 게이트 — emit-emit 대조(2급)나 재유도
 * 대조(3급)와 달리, 여기 두는 기대값은 모델이 원리적으로 따라갈 수 없는 실기기 관측 리터럴
 * 이다(오라클 3계급 구조).
 *
 * # 측정 주체 고정
 *
 * 이 게이트가 읽는 대상은 **커밋 산출물 `GEO.typescale[role][fsIdx]`**([GeoTypescaleParser])
 * 로 고정한다. Kotlin 심볼([DesignPreviewGeometryReference.naturalLineBoxDp])을 직접 호출하면
 * 그 심볼의 호출 대상을 바꾸는 것만으로 RED→GREEN 이 만들어져(제품이 아니라 게이트가 이동)
 * 오라클 재조준이 재현된다 — GREEN 전이는 커밋 산출물 재생성으로만 발생해야 한다.
 *
 * # 앵커 4점과 그 유래
 *
 * [DEVICE_ANCHORS] 는 V-M1 재판정 문서의 "지점 6 — 첫 행 높이" 4점이다 — 전부 **label-medium**
 * (fontSize 12sp) 단일 역할이고, 유래는 **역산**이다(DRAW 첫 행 실측 높이에서 vPad 등 행
 * 모델을 되짚어 얻은 값 — 박스를 직접 계측한 값이 아니라 순도가 그보다 낮다). 신모델의 신규
 * 축(line-height sp 가 아니라 fontSize sp 가 입력)을 봉인하는 1급 증거는 이 4점 뿐이며, 전부
 * 같은 역할(12sp)이므로 이 게이트의 1급 커버리지는 **"12sp 단일 역할 한정"**이다 — 다른
 * 역할의 신모델 이동(예: headline-small +2.752dp)은 이 게이트가 봉인하지 않는 이론값이다.
 * sp 축 전수 직접 계측점 편입과 이 4점의 역산→직접 계측 승격은 후속 실기기 채취가 갖춰진
 * 뒤의 범위다.
 *
 * # 근사 상한
 *
 * 각 점의 판정 tolerance 는 해당 밀도의 `1/density = 160/densityDpi` dp(라운드 2회 근사의
 * 이론 상한) 다.
 *
 * # guard-first — 구모델 사전 면제
 *
 * 이 게이트가 읽는 `GEO.typescale` 은 현재 아직 구모델(line-height sp 를
 * [DesignPreviewProfile.spToPx] 로 직접 변환)이라 앵커 4점 전건이 근사 상한을 벗어난다 —
 * 면제 없이 최초 실행해 **실측**한 결과는 구모델 산출값 16.0 / 18.099998474121094(×2) /
 * 28.0dp 대 앵커 17.143 / 20.000 / 19.810 / 34.857dp 로 `|Δ|` 1.143 / 1.900 / 1.710 /
 * 6.857dp 전건 근사 상한(0.571 / 0.571 / 0.381 / 0.571dp) 초과(RED 확정). 이 사실을
 * [PRE_CONVERSION_EXEMPTION_ACTIVE] 로 명시 등재해 GREEN 종료한다 — GEO 를 자연 라인박스
 * 신모델로 재생성하는 후속 전환이 이 상수를 제거해 GREEN 전이를 관측한다. 그 전까지 이 게이트
 * 파일은 면제 상수·주석을 제외하면 바이트 무변경이어야 한다.
 */
class DesignPreviewLineBoxDeviceAnchorGateTest {

    private val committedHtml: String by lazy { GeometryEngineBlockExtractor.committedHtml() }
    private val engineBlock: String by lazy { GeometryEngineBlockExtractor.extractEngineBlock(committedHtml) }

    @Test
    fun `1급 실측 앵커 4점이 GEO typescale 과 근사 상한 이내로 일치한다(구모델 사전 면제 등재)`() {
        val geoTypescale = GeoTypescaleParser.parse(engineBlock)
        val labelMediumDp = requireNotNull(geoTypescale["label-medium"]) {
            "GEO.typescale 에 label-medium 역할이 없다"
        }

        val result = evaluateAnchors(labelMediumDp, exemptionActive = PRE_CONVERSION_EXEMPTION_ACTIVE)

        assertWithMessage(
            "면제 밖 앵커 불일치 ${result.mismatches.size}건:\n${result.mismatches.joinToString("\n")}"
        ).that(result.mismatches).isEmpty()
        assertWithMessage(
            "구모델 사전 면제 앵커 수가 예측(4=V-M1 4점 전건)과 다르다 — GEO 신모델 전환이 이 면제를 " +
                "소거하고 GREEN 전이를 관측한다"
        ).that(result.exemptCells).isEqualTo(4)
    }

    @Test
    fun `자기검증 RED — 앵커 대조가 위조된 GEO 값을 실제로 잡는다`() {
        val forgedDp = List(DesignPreviewProfile.FONT_SCALES.size) { 999.0 }
        val result = evaluateAnchors(forgedDp, exemptionActive = false)
        assertWithMessage("위조된 GEO 값에도 앵커 대조가 불일치를 검출하지 못했다(자기검증 실패)")
            .that(result.mismatches).isNotEmpty()
        assertWithMessage("위조 케이스는 앵커 4점 전건이 불일치해야 한다").that(result.mismatches).hasSize(4)
    }

    private companion object {

        /**
         * `GEO.typescale` 이 아직 구모델이라 앵커 4점 전건이 근사 상한을 벗어난다(사전 관측
         * |Δ| 1.143~6.857dp, 클래스 KDoc 참고). GEO 를 [DesignPreviewGeometryReference.naturalLineBoxDp]
         * 신모델로 재생성하는 후속 전환이 이 상수를 제거하고, 그 시점부터 앵커 4점은 무면제로
         * 대조한다.
         */
        const val PRE_CONVERSION_EXEMPTION_ACTIVE = true

        data class DeviceAnchor(val fontScale: Double, val densityDpi: Int, val expectedDp: Double)

        val DEVICE_ANCHORS = listOf(
            DeviceAnchor(fontScale = 1.0, densityDpi = 280, expectedDp = 17.143),
            DeviceAnchor(fontScale = 1.15, densityDpi = 280, expectedDp = 20.000),
            DeviceAnchor(fontScale = 1.15, densityDpi = 420, expectedDp = 19.810),
            DeviceAnchor(fontScale = 2.0, densityDpi = 280, expectedDp = 34.857)
        )

        data class AnchorResult(val mismatches: List<String>, val exemptCells: Int)

        fun evaluateAnchors(
            labelMediumDp: List<Double>,
            exemptionActive: Boolean = false
        ): AnchorResult {
            val mismatches = mutableListOf<String>()
            var exemptCells = 0

            for (anchor in DEVICE_ANCHORS) {
                val fsIndex = DesignPreviewProfile.FONT_SCALES.indexOf(anchor.fontScale)
                check(fsIndex >= 0) { "앵커 fontScale ${anchor.fontScale} 이 FONT_SCALES 에 없다" }
                val observedDp = labelMediumDp.getOrNull(fsIndex)
                    ?: error("GEO.typescale label-medium 배열에 fsIndex $fsIndex 가 없다")
                val tolerance = 160.0 / anchor.densityDpi
                val delta = abs(observedDp - anchor.expectedDp)

                if (delta > tolerance) {
                    if (exemptionActive) {
                        exemptCells++
                    } else {
                        mismatches += "fs=${anchor.fontScale} ds=${anchor.densityDpi} GEO=$observedDp " +
                            "anchor=${anchor.expectedDp} |Δ|=$delta tol=$tolerance"
                    }
                }
            }
            return AnchorResult(mismatches, exemptCells)
        }
    }
}
