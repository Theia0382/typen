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
 * (11/12/14/16/24sp) 각각 × fs 9토큰이다. 실측 원천은 **커밋 계측 리소스**
 * `app/src/test/resources/chrome-font-scale-line-counts.json` 의 `boxHeightPx` 이며, 이 파일이
 * 그 값을 리터럴로 다시 옮겨 적지 않고 직접 파싱한다(같은 실측을 두 곳에 전사하면 한쪽만
 * 갱신되는 drift 가 생긴다 — 리소스가 값 SSoT). dp 환산은 `px x 160/densityDpi`(소수 3자리)다.
 * 대표 역할은 각 sizeSp 그룹의 GEO 역할 하나(label-small=11sp/label-medium=12sp/
 * body-medium=14sp/body-large=16sp/headline-small=24sp)로 고정한다 —
 * [naturalLineBoxDp][DesignPreviewGeometryReference.naturalLineBoxDp] 가 역할이 아니라
 * fontSize sp 값에만 의존하므로 같은 sizeSp 를 공유하는 다른 역할(body-small/title-small/
 * label-large)도 이 대표값이 그대로 봉인한다. 이 계열이 **모델의 입력 축(line-height sp 가
 * 아니라 fontSize sp)을 직접 봉인하는 1급 증거**이며, GEO 8역할의 fontSize 전 우주를 덮는다.
 *
 * 1급 지위는 GEO·모델에 대한 독립을 뜻하지 그 실측 원천 파일에 대한 독립을 뜻하지 않는다 —
 * 리소스 참조로 손실되지 않는다.
 *
 * **(B) 교차 밀도 역산 1점(d=420dpi)** — label-medium fs=1.15/d=420 점(19.810dp). 이 점의
 * 유래는 **역산**이다(DRAW 첫 행 실측 높이에서 vPad 등 행 모델을 되짚어 얻은 값 — 박스를
 * 직접 계측한 값이 아니라 순도가 그보다 낮다). sp 축 계측 하니스가 밀도 280 고정 가드
 * ([ChromeFontScaleLineCountHarnessTest] 참고)라 d=420 sp 축 직접 계측이 없어, 이 1점이 유일한
 * 교차 밀도 증거다.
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
 * 각 점의 판정 tolerance 는 해당 밀도의 dp 당 1px(`1 / scalePxPerDp`, 라운드 2회 근사의
 * 이론 상한)다 — 배율 정의는 [DesignPreviewDisplayProfile.scalePxPerDp] 단일 지점이 쥔다.
 *
 * # 무면제 대조
 *
 * `GEO.typescale` 은 [DesignPreviewGeometryReference.naturalLineBoxDp] 자연 라인박스를 emit
 * 한다 — 앵커 46점을 면제 없이 대조한다.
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

        /** 커밋 계측 리소스의 `boxHeightPx` 슬롯 키 → GEO 대표 역할(같은 fontSize sp 그룹). */
        private val SP_SLOT_TO_ROLE = mapOf(
            "sp11" to "label-small",
            "sp12" to "label-medium",
            "sp14" to "body-medium",
            "sp16" to "body-large",
            "sp24" to "headline-small"
        )

        /** 실측 채취 밀도 — 계측 하니스가 밀도 280 고정 가드를 갖는다. */
        private const val MEASUREMENT_DENSITY_DPI = 280

        /**
         * ① sp 축 전수 직접 계측(45점, d=280) — 값은 커밋 계측 리소스
         * `chrome-font-scale-line-counts.json` 의 `boxHeightPx` 를 그대로 파싱해 dp 로 환산한
         * 것이다(리터럴 재전사 없음). expectedDp = `px x 160/280` 을 소수 3자리로 반올림한 값.
         */
        private val SP_AXIS_ANCHORS: List<DeviceAnchor> = run {
            val boxHeightPx = HarnessBoxHeightResource.boxHeightPx
            SP_SLOT_TO_ROLE.flatMap { (slot, role) ->
                val pxByFs = boxHeightPx[slot]
                    ?: error("계측 리소스 boxHeightPx 에 슬롯 '$slot' 이 없다")
                check(pxByFs.size == DesignPreviewProfile.FONT_SCALES.size) {
                    "계측 리소스 슬롯 '$slot' 곡선 길이(${pxByFs.size})가 FONT_SCALES 와 다르다"
                }
                DesignPreviewProfile.FONT_SCALES.zip(pxByFs).map { (fs, px) ->
                    val dp = Math.round(px * 160.0 / MEASUREMENT_DENSITY_DPI * 1000.0) / 1000.0
                    DeviceAnchor(role = role, fontScale = fs, densityDpi = MEASUREMENT_DENSITY_DPI, expectedDp = dp)
                }
            }
        }

        /** ② 교차 밀도 역산 1점(d=420) — DRAW 첫 행 실측 높이에서 역산한 label-medium fs=1.15. */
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
                // 밀도 축도 fs 축과 같은 강도로 봉인한다 — 미등재 밀도를 오타로 넣으면
                // tolerance 만 조용히 바뀌어 판정 강도가 무음 이동한다.
                val profile = DesignPreviewProfile.DISPLAY_PROFILES.singleOrNull { it.densityDpi == anchor.densityDpi }
                    ?: error("앵커 densityDpi ${anchor.densityDpi} 가 DISPLAY_PROFILES 에 없다")
                val observedDp = roleDp.getOrNull(fsIndex)
                    ?: error("GEO.typescale ${anchor.role} 배열에 fsIndex $fsIndex 가 없다")
                val tolerance = 1.0 / profile.scalePxPerDp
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
