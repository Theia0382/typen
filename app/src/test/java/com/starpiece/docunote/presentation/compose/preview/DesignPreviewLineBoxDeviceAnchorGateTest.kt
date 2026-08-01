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
 * # 앵커 — sp 축 전수 직접 계측 + 1점 역산 교차 밀도
 *
 * [DEVICE_ANCHORS] 는 두 계열로 이뤄진다.
 *
 * **(A) sp 축 전수 직접 계측(45점, d=280dpi)** — GEO 8역할이 쓰는 fontSize sp 5종
 * (11/12/14/16/24sp) 각각 × fs 9토큰을, 실기기 계측 하니스(`DesignPreviewLineBoxDeviceMeasurementGateTest`
 * 가 소비하는 채취 축과 동일 원천)의 단일 줄 박스 높이(px) 실측을 dp 로 환산해 그대로 편입한다
 * (`px x 160/densityDpi`, 소수 3자리). 대표 역할은 각 sizeSp 그룹의 GEO 역할 하나
 * (label-small/label-medium/body-medium/body-large/headline-small)로 고정한다 —
 * [naturalLineBoxDp][DesignPreviewGeometryReference.naturalLineBoxDp] 가 역할이 아니라
 * fontSize sp 값에만 의존하므로 같은 sizeSp 를 공유하는 다른 역할(body-small/title-small/
 * label-large)도 이 대표값이 그대로 봉인한다. 이 계열이 **신모델의 신규 축(line-height sp 가
 * 아니라 fontSize sp 가 입력)을 직접 봉인하는 1급 증거**다 — 이전엔 label-medium(12sp) 한
 * 역할뿐이었던 1급 커버리지가 GEO 8역할의 fontSize 전 우주로 넓어졌다.
 *
 * **(B) 교차 밀도 역산 1점(d=420dpi)** — V-M1 재판정 문서 "지점 6 — 첫 행 높이"의 label-medium
 * fs=1.15/d=420 점(19.810dp)만 그대로 유지한다. 이 점의 유래는 **역산**이다(DRAW 첫 행 실측
 * 높이에서 vPad 등 행 모델을 되짚어 얻은 값 — 박스를 직접 계측한 값이 아니라 순도가 그보다
 * 낮다). sp 축 계측 하니스는 밀도 280 고정 가드([ChromeFontScaleLineCountHarnessTest] 참고)라
 * 이 세션에서 d=420 sp 축 직접 계측을 얻지 못했다 — 이 1점이 유일한 교차 밀도 증거로 남는다.
 * (A)의 d=280 fs∈{1.0,1.15,2.0} label-medium 점(구 4점 중 3점)은 이 세션 채취로 **역산→직접
 * 계측값으로 승격 교체**됐다(같은 원천에서 재유도돼 수치는 이전과 동일하되 유래 계급이
 * 오른다).
 *
 * # 다중 줄·라틴 혼재 슬롯 — 별도 게이트가 이미 봉인
 *
 * 다중 줄 가산항 축의 1급 증거([DesignPreviewGeometryReference.additiveLineHeightDp])와
 * 라틴·숫자·괄호 혼재 슬롯(`draw.switch4.subtitle` — "터치 입력 무시 (향후 구현 예정)")의
 * `useFallbackLineSpacing` 비개입 확인은 이 게이트가 아니라
 * `DesignPreviewLineBoxDeviceMeasurementGateTest` 가 담당한다 — 그 게이트가 이미
 * `draw.switch0.subtitle`/`draw.switch4.subtitle` 14/14 셀 정확 일치로 두 축을 동시에 봉인했다
 * (라틴 혼재 문자열을 포함하는 슬롯이 순수 한글 슬롯과 같은 ceil 법칙을 정확히 따랐다는 사실
 * 자체가 `useFallbackLineSpacing` 비개입의 실증이다). 이 파일은 단일 줄 자연 라인박스 축만
 * 전담한다(위 (A)/(B)).
 *
 * # 근사 상한
 *
 * 각 점의 판정 tolerance 는 해당 밀도의 `1/density = 160/densityDpi` dp(라운드 2회 근사의
 * 이론 상한) 다.
 *
 * # 무면제 대조
 *
 * `GEO.typescale` 은 [DesignPreviewGeometryReference.naturalLineBoxDp] 자연 라인박스 신모델을
 * emit 한다 — 앵커 46점을 면제 없이 대조한다.
 */
class DesignPreviewLineBoxDeviceAnchorGateTest {

    private val committedHtml: String by lazy { GeometryEngineBlockExtractor.committedHtml() }
    private val engineBlock: String by lazy { GeometryEngineBlockExtractor.extractEngineBlock(committedHtml) }

    @Test
    fun `1급 실측 앵커 46점이 GEO typescale 과 근사 상한 이내로 일치한다(구모델 사전 면제 등재)`() {
        val geoTypescale = GeoTypescaleParser.parse(engineBlock)
        val result = evaluateAnchors(geoTypescale)

        assertWithMessage(
            "앵커 불일치 ${result.mismatches.size}건:\n${result.mismatches.joinToString("\n")}"
        ).that(result.mismatches).isEmpty()
    }

    @Test
    fun `자기검증 RED — 앵커 대조가 위조된 GEO 값을 실제로 잡는다`() {
        val forgedGeoTypescale = DEVICE_ANCHORS.map { it.role }.toSet().associateWith {
            List(DesignPreviewProfile.FONT_SCALES.size) { 999.0 }
        }
        val result = evaluateAnchors(forgedGeoTypescale)
        assertWithMessage("위조된 GEO 값에도 앵커 대조가 불일치를 검출하지 못했다(자기검증 실패)")
            .that(result.mismatches).isNotEmpty()
        assertWithMessage("위조 케이스는 앵커 46점 전건이 불일치해야 한다")
            .that(result.mismatches).hasSize(DEVICE_ANCHORS.size)
    }

    private companion object {

        data class DeviceAnchor(val role: String, val fontScale: Double, val densityDpi: Int, val expectedDp: Double)

        /**
         * ① sp 축 전수 직접 계측(45점, d=280) — role 은 각 sizeSp 그룹의 대표 역할
         * (label-small=11sp/label-medium=12sp/body-medium=14sp/body-large=16sp/
         * headline-small=24sp). expectedDp 는 실기기 계측 하니스 박스 높이(px) x 160/280 을
         * 소수 3자리로 반올림한 값이다.
         */
        private val SP_AXIS_ANCHORS: List<DeviceAnchor> = run {
            val fsTokens = listOf(0.8, 0.9, 1.0, 1.08, 1.15, 1.3, 1.5, 1.7, 2.0)
            val boxHeightPxByRole = mapOf(
                "label-small" to listOf(22, 25, 28, 30, 32, 36, 41, 47, 56),
                "label-medium" to listOf(24, 27, 30, 33, 35, 40, 46, 51, 61),
                "body-medium" to listOf(29, 32, 35, 39, 41, 47, 56, 60, 66),
                "body-large" to listOf(32, 36, 40, 44, 46, 51, 59, 64, 71),
                "headline-small" to listOf(49, 55, 61, 62, 64, 67, 71, 79, 91)
            )
            boxHeightPxByRole.flatMap { (role, pxByFs) ->
                fsTokens.zip(pxByFs).map { (fs, px) ->
                    val dp = Math.round(px * 160.0 / 280.0 * 1000.0) / 1000.0
                    DeviceAnchor(role = role, fontScale = fs, densityDpi = 280, expectedDp = dp)
                }
            }
        }

        /** ② 교차 밀도 역산 1점(d=420) — V-M1 재판정 문서 "지점 6" label-medium fs=1.15. */
        private val CROSS_DENSITY_ANCHOR = DeviceAnchor(
            role = "label-medium",
            fontScale = 1.15,
            densityDpi = 420,
            expectedDp = 19.810
        )

        val DEVICE_ANCHORS: List<DeviceAnchor> = SP_AXIS_ANCHORS + CROSS_DENSITY_ANCHOR

        data class AnchorResult(val mismatches: List<String>)

        fun evaluateAnchors(geoTypescale: Map<String, List<Double>>): AnchorResult {
            val mismatches = mutableListOf<String>()

            for (anchor in DEVICE_ANCHORS) {
                val roleDp = requireNotNull(geoTypescale[anchor.role]) {
                    "GEO.typescale 에 ${anchor.role} 역할이 없다"
                }
                val fsIndex = DesignPreviewProfile.FONT_SCALES.indexOf(anchor.fontScale)
                check(fsIndex >= 0) { "앵커 fontScale ${anchor.fontScale} 이 FONT_SCALES 에 없다" }
                val observedDp = roleDp.getOrNull(fsIndex)
                    ?: error("GEO.typescale ${anchor.role} 배열에 fsIndex $fsIndex 가 없다")
                val tolerance = 160.0 / anchor.densityDpi
                val delta = abs(observedDp - anchor.expectedDp)

                if (delta > tolerance) {
                    mismatches += "role=${anchor.role} fs=${anchor.fontScale} ds=${anchor.densityDpi} " +
                        "GEO=$observedDp anchor=${anchor.expectedDp} |Δ|=$delta tol=$tolerance"
                }
            }
            return AnchorResult(mismatches)
        }
    }
}
