package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * [EXPECTED_FS1_MOVE_DP] 원장의 자기 정합 게이트 — 원장에 손전사한 역할별 fs=1.0 이동량이
 * [DesignPreviewGeometryReference.naturalLineBoxDp](신모델, 폰트 자산 파싱 파생 [DesignPreviewFontMetrics.LINE_BOX_RATIO]
 * 경유)와 [DesignPreviewGeometryReference.ROLE_LINE_HEIGHT_SP](구모델 값 원천)의 차와
 * 정확히 일치하는지를 8역할 전건 대조한다.
 *
 * 원장 값은 손전사이지만 그 파생 경로(폰트 자산 hhea 파싱 → `LINE_BOX_RATIO`)는 이 값을
 * 재유도하는 코드와 독립이다 — 폰트 자산이나 [DesignPreviewGeometryReference.ROLE_FONT_SIZE_SP]/
 * [DesignPreviewGeometryReference.ROLE_LINE_HEIGHT_SP] 가 바뀌면 이 게이트가 원장의 정체를
 * RED 로 잡는다. 산출물을 신모델로 재생성한 뒤 실 diff 를 이 원장과 대조하는 것("원장 밖
 * 이동 0건" 판정)은 그 재생성 이후의 범위다.
 */
class DesignPreviewFs1MoveLedgerGateTest {

    @Test
    fun `fs=1_0 예상 이동량 원장이 신모델-구모델 차와 8역할 전건 일치한다`() {
        assertWithMessage("원장 역할 집합이 ROLE_LINE_HEIGHT_SP 8역할과 다르다")
            .that(EXPECTED_FS1_MOVE_DP.keys).isEqualTo(DesignPreviewGeometryReference.ROLE_LINE_HEIGHT_SP.keys)

        for ((role, expectedMoveDp) in EXPECTED_FS1_MOVE_DP) {
            val newModelDp = DesignPreviewGeometryReference.naturalLineBoxDp(role, DesignPreviewProfile.BASE_FONT_SCALE)
            val oldModelDp = DesignPreviewGeometryReference.ROLE_LINE_HEIGHT_SP.getValue(role)
            val actualMoveDp = newModelDp - oldModelDp
            assertWithMessage("역할 '$role' 의 fs=1.0 이동량이 원장과 다르다(신모델 파생 drift)")
                .that(actualMoveDp).isWithin(1e-9).of(expectedMoveDp)
        }
    }

    @Test
    fun `자기검증 RED — 원장 값을 위조하면 대조가 실제로 잡는다`() {
        val forgedExpectedMoveDp = 999.0
        val newModelDp = DesignPreviewGeometryReference.naturalLineBoxDp("headline-small", DesignPreviewProfile.BASE_FONT_SCALE)
        val oldModelDp = DesignPreviewGeometryReference.ROLE_LINE_HEIGHT_SP.getValue("headline-small")
        val actualMoveDp = newModelDp - oldModelDp

        assertWithMessage("위조된 원장 값이 실제 이동량과 우연히 같으면 자기검증이 무의미하다")
            .that(actualMoveDp).isNotEqualTo(forgedExpectedMoveDp)
    }
}
