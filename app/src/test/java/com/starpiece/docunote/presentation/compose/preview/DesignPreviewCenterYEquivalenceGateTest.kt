package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * centerY 2급 등가성 가드(D123=B, 방침 ⑩) — 커밋 산출물 안에서 **같은 값을 두 번 emit 하는**
 * 두 지점의 등호를 대조한다: (가) `<script id="geometry-engine">` 의 `GEO` 데이터 리터럴
 * `centerY:` 필드(엔진 생성기 `centeredBlockSection` 이 emit) (나) `libraryEmptyState` 가
 * 커밋 DOM 에 emit 한 `chrome-empty-icon` 인라인 top 리터럴(생성기가 `centerY − totalBlockHeight/2`
 * 로 계산해 emit). 둘 다 [DesignPreviewGeometryReference.centerY] 를 소비하는 **생산측 emit**
 * 이므로 이 대조는 2급(emit-emit)이다 — 실기기 앵커(1급)는 별도 V-M1′ 실측 게이트가 담당한다.
 *
 * `totalBlockHeightDp`(아이콘 80 + 간격 16 + 제목 자연 라인박스 34.752 + 간격 8 + 부제 자연
 * 라인박스 20.272 = 159.024)는 [RowRecorderGeometryReferenceTest] 가 이미 손계산으로 검증한
 * 동일 리터럴이다 — 이 파일이 재유도하지 않고 그대로 재사용한다(D24=A 규율 승계, 값 자체의
 * 정당성은 그 파일이 담당).
 *
 * **검출력 실증(R25 필수)**: 신설 시점부터 GREEN 인 가드는 "통과"와 "항진"을 구분할 증거가
 * 없다 — 판정 본체를 공유하는 위조 입력(한쪽 emit 값을 임의로 바꿔치기)으로 같은 판정 함수가
 * 실제로 RED 를 내는지 자기검증한다.
 */
class DesignPreviewCenterYEquivalenceGateTest {

    companion object {
        /** [RowRecorderGeometryReferenceTest] 와 공유하는 독립 손계산 리터럴 — 재유도 아님. */
        private const val TOTAL_BLOCK_HEIGHT_DP = 80.0 + 16.0 + 34.752 + 8.0 + 20.272

        /**
         * DOM top 은 `formatPx`(px 소수 2자리 HALF_UP) 로 양자화된 emit 이라, 역산 dp 에는 px
         * 반올림이 남긴 잔차가 남는다(최대 0.005px, 최소 배율 1.5 에서 dp 환산 상한
         * `0.005/1.5 ≈ 0.00333`). 이 tolerance 는 그 표시 정밀도 손실만 흡수한다 — 판정 완화가
         * 아니라 emit 포맷의 정확한 재현이다(EN-6 formatPx 양자화 규율과 동형 근거).
         */
        private const val EPS_DP = 0.004

        private val GEO_CENTER_Y = Regex("""\{s:([0-9.]+),di:\d+,mode:"centeredBlock",centerY:([0-9.]+),""")
        private val EMPTY_ICON_TOP = Regex(""""chrome-empty-icon" style="left:[0-9.]+px; top:([0-9.]+)px;""")

        /**
         * 실 판정과 위조 자기검증이 공유하는 단일 구현 — GEO `centerY` 리터럴과 DOM
         * `chrome-empty-icon` top 리터럴(스케일 역산 dp)이 [TOTAL_BLOCK_HEIGHT_DP] 절반만큼
         * 어긋나면(= `domTopDp != geoCenterYDp − totalHeight/2`) 밀도 색인의 설명 문자열을
         * 반환한다(전건 일치면 빈 목록).
         */
        fun centerYMismatches(
            geoCenterYByScale: List<Pair<Double, Double>>,
            domTopPxByScale: List<Pair<Double, Double>>
        ): List<String> {
            assertThat(geoCenterYByScale.map { it.first }).isEqualTo(domTopPxByScale.map { it.first })
            return geoCenterYByScale.zip(domTopPxByScale).mapNotNull { (geo, dom) ->
                val (scale, geoCenterYDp) = geo
                val (_, domTopPx) = dom
                val domTopDp = domTopPx / scale
                val expectedDomTopDp = geoCenterYDp - TOTAL_BLOCK_HEIGHT_DP / 2.0
                if (kotlin.math.abs(domTopDp - expectedDomTopDp) <= EPS_DP) {
                    null
                } else {
                    "scale=$scale — GEO centerY=$geoCenterYDp dp, DOM top 역산=$domTopDp dp(기대 $expectedDomTopDp dp)"
                }
            }
        }
    }

    @Test
    fun `GEO centerY 리터럴과 커밋 DOM chrome-empty-icon top 리터럴이 5밀도 전건 등가다`() {
        val html = GeometryEngineBlockExtractor.committedHtml()

        val geoCenterY = GEO_CENTER_Y.findAll(html).map { it.groupValues[1].toDouble() to it.groupValues[2].toDouble() }.toList()
        assertWithMessage("GEO centerY 리터럴을 5개(밀도 5종) 찾지 못했다 — 실측: ${geoCenterY.size}")
            .that(geoCenterY).hasSize(5)

        // chrome-empty-icon 은 Light/Dark 쌍으로 2회씩 emit 된다 — 밀도별 첫 등장(scale 순 정렬,
        // 문서 emit 순서가 이미 DISPLAY_PROFILES 순서다)만 취한다.
        val domTop = EMPTY_ICON_TOP.findAll(html).map { it.groupValues[1].toDouble() }.toList()
        assertWithMessage("chrome-empty-icon top 리터럴이 10개(밀도5×Light/Dark2) 가 아니다 — 실측: ${domTop.size}")
            .that(domTop).hasSize(10)
        val domTopByDensity = domTop.filterIndexed { index, _ -> index % 2 == 0 }
        val domTopByScale = geoCenterY.map { it.first }.zip(domTopByDensity)

        val mismatches = centerYMismatches(geoCenterY, domTopByScale)
        assertWithMessage("GEO centerY 와 커밋 DOM chrome-empty-icon top 이 어긋났다").that(mismatches).isEmpty()
    }

    @Test
    fun `자기검증 RED — 한쪽 emit 리터럴을 위조하면 같은 판정 함수가 실제로 잡는다`() {
        val geoCenterY = listOf(1.5 to 663.0, 1.75 to 575.143, 2.0 to 509.0, 2.25 to 457.6111111111111, 2.625 to 399.0475)
        val domTop = listOf(1.5 to 875.23, 1.75 to 867.35, 2.0 to 858.98, 2.25 to 850.72, 2.625 to 838.78)

        val forgedDomTop = domTop.toMutableList().also { it[1] = 1.75 to 999.0 }
        val mismatches = centerYMismatches(geoCenterY, forgedDomTop)
        assertWithMessage("위조한 DOM top 이 실 판정 함수에서 검출되지 않았다(자기검증 무력)")
            .that(mismatches).hasSize(1)
        assertThat(mismatches.single()).contains("scale=1.75")

        val forgedGeoCenterY = geoCenterY.toMutableList().also { it[3] = 2.25 to 999.0 }
        val mismatches2 = centerYMismatches(forgedGeoCenterY, domTop)
        assertWithMessage("위조한 GEO centerY 가 실 판정 함수에서 검출되지 않았다(자기검증 무력)")
            .that(mismatches2).hasSize(1)
        assertThat(mismatches2.single()).contains("scale=2.25")
    }
}
