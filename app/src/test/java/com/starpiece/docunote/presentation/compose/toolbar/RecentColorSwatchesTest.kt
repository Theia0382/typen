package com.starpiece.docunote.presentation.compose.toolbar

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.handwriting.model.HighlighterColors
import com.starpiece.docunote.domain.handwriting.model.PenColors
import org.junit.Test

/**
 * [visibleRecentSwatches] 순수 함수 계약 — 저장은 표면 무관 RGB 목록 하나지만 표시는 표면마다
 * 다르다는 것을 판정한다: 표면 alpha 합성, 이 표면 팔레트에 이미 있는 합성값 제외, 순서 보존.
 */
class RecentColorSwatchesTest {

    /**
     * 같은 최근 목록이라도 표면 팔레트에 이미 있는 색은 그 표면에서 제외된다.
     *
     * `0x0066CC` 를 불투명(0xFF)으로 합성하면 `0xFF0066CC` 인데 이는 [PenColors.BLUE] 와
     * 정확히 같은 값이다 — 그래서 이 항목만 빠지고 `0x1A5E9C`·`0xFFFF00` 은 펜 팔레트 밖이라
     * 남는다.
     */
    @Test
    fun `펜 표면에서는 펜 팔레트에 이미 있는 합성색이 제외된다`() {
        val result = visibleRecentSwatches(
            recentRgb = listOf(0x1A5E9C, 0x0066CC, 0xFFFF00),
            palette = PenColors.ALL,
            customAlpha = 0xFF,
        )

        assertThat(result).containsExactly(0xFF1A5E9C.toInt(), 0xFFFFFF00.toInt()).inOrder()
    }

    /**
     * 같은 원본 최근 목록이라도 표면이 바뀌면(팔레트·alpha 모두 다름) 필터 결과가 달라진다.
     *
     * `0xFFFF00` 을 반투명(0x80)으로 합성하면 `0x80FFFF00` 인데 이는 [HighlighterColors.YELLOW]
     * 와 정확히 같은 값이다 — 그래서 이 항목만 빠지고 `0x1A5E9C`·`0x0066CC` 는 형광펜 팔레트
     * 밖이라 남는다(펜 표면 판정의 첫 테스트와는 반대로 이번엔 `0x0066CC` 가 살아남는다 — 표면
     * 무관 저장·표면별 표시라는 계약의 핵심 판별력).
     */
    @Test
    fun `같은 최근 목록도 표면이 다르면 그 표면 팔레트 기준으로 다시 필터링된다`() {
        val result = visibleRecentSwatches(
            recentRgb = listOf(0x1A5E9C, 0x0066CC, 0xFFFF00),
            palette = HighlighterColors.ALL,
            customAlpha = 0x80,
        )

        assertThat(result).containsExactly(0x801A5E9C.toInt(), 0x800066CC.toInt()).inOrder()
    }

    @Test
    fun `최근 색 목록이 비어 있으면 빈 결과다`() {
        assertThat(visibleRecentSwatches(emptyList(), PenColors.ALL, 0xFF)).isEmpty()
    }
}
