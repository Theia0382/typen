package com.starpiece.docunote.presentation.rendering

import com.starpiece.docunote.BaseTest
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * TextRenderer companion const SSoT 회귀 차단 테스트.
 *
 * # v2 정합 — DOCUNOTE-178 Stage 4
 *
 * v2 Page-First Domain Model 통합 (DOCUNOTE-144) 이후 [TextRenderer] 의
 * IME_COMPOSITION_UNDERLINE_WIDTH_PX / IME_COMPOSITION_UNDERLINE_Y_OFFSET_PX
 * companion const 가 폐기되었습니다. IME 조합 underline 시각 SSoT 책임은 v2 의
 * Composing Text 렌더 path 가 별도 design 결정 영역으로 이전될 예정 (IME
 * composing 통합 — 별도 sub-issue).
 *
 * 본 테스트는 v2 시점 의미 부재로 전수 @Ignore. 향후 v2 IME composing 디자인
 * 결정 후 별도 sub-issue 에서 재설계 예정.
 */
@RunWith(RobolectricTestRunner::class)
@Ignore("v2 TextRenderer IME composition const 폐기 — DOCUNOTE-178 Stage 4 (별도 sub-issue 재설계 예정)")
class TextRendererCompanionTest : BaseTest() {

    @Test
    fun `placeholder — v2 재설계 예정`() {
        // 의도적으로 비어있음 — @Ignore 클래스 레벨 적용으로 모든 메서드 skip.
    }
}
