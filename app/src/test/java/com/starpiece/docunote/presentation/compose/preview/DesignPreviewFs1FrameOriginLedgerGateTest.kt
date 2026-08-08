package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * [EXPECTED_FS1_FRAME_ORIGIN_MOVE_DP] 원장 게이트 — 프레임 원점 축을 두 축으로 판정한다.
 *
 * - **자기 정합 축**: 원장에 손전사한 밀도별 프레임 원점 이동량이
 *   [DesignPreviewGeometryReference.appBarBandDp](신원점) 와
 *   [DesignPreviewGeometryReference.APPBAR_HEIGHT_DP](구원점, 밀도 무관 상수)의 차와 5밀도
 *   전건 일치하는지 대조한다 — `appBarBandDp` 산식 자체의 오타·drift 를 잡는다.
 * - **커밋 산출물 축**: 커밋된 `docs/design-preview/index.html` 의 `chrome-appbar` 인스턴스
 *   top 인라인 px 리터럴이, 원장 이동량으로 파생한 신원점(inset(d) × 배율)과 5밀도 전건
 *   일치하는지 대조한다 — 산출물이 원장 밖으로 움직이면(재생성 누락 등) 이 축이 RED 다.
 *
 * 두 축 모두 [frameOriginMismatches] 단일 판정 함수를 경유한다 — 실 판정과 위조 자기검증이
 * 같은 구현을 공유해야 실 판정이 약해질 때 자기검증이 GREEN 을 유지하는 구멍이 생기지 않는다
 * (역할 축 [DesignPreviewFs1MoveLedgerGateTest] 와 동형 구조).
 *
 * 자기 정합 축의 한계 — 원장의 값이 `inset(d)` 를 그대로 옮겨 적은 것이고 `appBarBandDp` 의
 * 정의가 `inset(d) + APPBAR_HEIGHT_DP` 이므로, 이 대조는 산식상 항등이다. 실 검출 대상은
 * 원장 손전사 오타·정체에 한정되며 밴드 산식 자체의 오류는 이 축이 잡지 못한다.
 *
 * 계급: 자기 정합 축은 3급 transport(값 적재·정체 봉인)이고, 상태바 인셋 값 자체의 정당성은
 * [DesignPreviewGeometryReference.STATUS_BAR_INSET_DP] KDoc 이 명시하는 실기기 실측(280/420dpi)
 * ·정수 px 외삽 규약(240/320/360dpi)이 담당한다. 커밋 산출물 축은 원장과 배포 산출물을
 * 결속하는 2급(emit-emit, 실기기 앵커가 아니다).
 */
class DesignPreviewFs1FrameOriginLedgerGateTest {

    @Test
    fun `프레임 원점 이동량 원장이 appBarBandDp 파생과 5밀도 전건 일치한다`() {
        assertWithMessage("원장 밀도 집합이 DISPLAY_PROFILES 5밀도와 다르다")
            .that(EXPECTED_FS1_FRAME_ORIGIN_MOVE_DP.keys)
            .isEqualTo(DesignPreviewProfile.DISPLAY_PROFILES.map { it.densityDpi }.toSet())

        val mismatches = frameOriginMismatches(EXPECTED_FS1_FRAME_ORIGIN_MOVE_DP) { densityDpi ->
            DesignPreviewGeometryReference.appBarBandDp(densityDpi)
        }
        assertWithMessage("원장과 appBarBandDp 파생이 어긋났다(원장 정체 또는 파생 drift)")
            .that(mismatches).isEmpty()
    }

    @Test
    fun `커밋 산출물의 chrome-appbar 인스턴스 top 이 원장 이동량이 예고한 신원점 밖으로 움직이지 않았다`() {
        val committedHtml = GeometryEngineBlockExtractor.committedHtml()
        for (profile in DesignPreviewProfile.DISPLAY_PROFILES) {
            val expectedMoveDp = EXPECTED_FS1_FRAME_ORIGIN_MOVE_DP.getValue(profile.densityDpi)
            val expectedTopPx = (expectedMoveDp * profile.scalePxPerDp).formatPx()
            assertWithMessage(
                "${profile.densityDpi}dpi — 커밋 산출물에서 chrome-appbar top:$expectedTopPx 리터럴을 찾지 못했다" +
                    "(원장 밖 이동 또는 재생성 누락)"
            ).that(committedHtml).contains("top:$expectedTopPx;")
        }
    }

    @Test
    fun `자기검증 RED — 원장 값을 위조하면 같은 판정 함수가 실제로 잡는다`() {
        val forged = EXPECTED_FS1_FRAME_ORIGIN_MOVE_DP.toMutableMap().apply { put(280, 999.0) }

        val mismatches = frameOriginMismatches(forged) { densityDpi ->
            DesignPreviewGeometryReference.appBarBandDp(densityDpi)
        }
        assertWithMessage("위조한 원장 값이 실 판정 함수에서 검출되지 않았다(자기검증 무력)")
            .that(mismatches).hasSize(1)
        assertThat(mismatches.single()).contains("280")
    }

    private companion object {
        /**
         * 실 판정과 위조 자기검증이 공유하는 단일 구현 — [ledger] 의 밀도별 기대 이동량이
         * `[observedBandDpOf](densityDpi) − APPBAR_HEIGHT_DP` 와 일치하지 않는 밀도의 설명
         * 문자열 목록을 반환한다(전건 일치면 빈 목록).
         */
        fun frameOriginMismatches(
            ledger: Map<Int, Double>,
            observedBandDpOf: (Int) -> Double
        ): List<String> = ledger.mapNotNull { (densityDpi, expectedMoveDp) ->
            val actualMoveDp = observedBandDpOf(densityDpi) - DesignPreviewGeometryReference.APPBAR_HEIGHT_DP
            if (kotlin.math.abs(actualMoveDp - expectedMoveDp) <= 1e-9) {
                null
            } else {
                "밀도 $densityDpi — 원장 $expectedMoveDp dp, 실 이동 $actualMoveDp dp"
            }
        }
    }
}
