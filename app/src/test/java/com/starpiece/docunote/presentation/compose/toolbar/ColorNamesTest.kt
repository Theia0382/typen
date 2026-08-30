package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.ui.graphics.toArgb
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.domain.handwriting.model.HighlighterColors
import com.starpiece.docunote.domain.handwriting.model.PenColors
import org.junit.Test

/**
 * [ColorNames] 계약 테스트 (P15) — 팔레트 5집합(`PenColors.ALL` · `HighlighterColors.ALL` ·
 * `TextColors.palette` flatten · `ShapeColors.LINE_PALETTE` · `ShapeColors.FILL_PALETTE`) 전
 * 색이 이름을 갖는다는 drift 가드 + 대표색 독립 리터럴 이름 단언 + `describe()` 미등재 폴백
 * 포맷 단언.
 *
 * Stage 3 Step1 시점(스텁 — [ColorNames.of] 항상 `null`)에서는 본 스위트 전건이 단언 실패로
 * RED 여야 한다 (guard-first — 컴파일 실패가 아닌 assertion 실패).
 */
class ColorNamesTest {

    private val allPaletteColors: List<Int> =
        PenColors.ALL +
            HighlighterColors.ALL +
            TextColors.palette.flatten().map { it.toArgb() } +
            ShapeColors.LINE_PALETTE +
            ShapeColors.FILL_PALETTE

    @Test
    fun `팔레트 5집합 전 색이 이름을 가진다`() {
        allPaletteColors.forEach { argb ->
            assertWithMessage("color 0x%08X 의 이름".format(argb))
                .that(ColorNames.of(argb))
                .isNotNull()
        }
    }

    @Test
    fun `PenColors 대표색 이름은 독립 리터럴과 일치한다`() {
        assertThat(ColorNames.of(PenColors.BLACK)).isEqualTo("검정")
        assertThat(ColorNames.of(PenColors.BLUE)).isEqualTo("파랑")
        assertThat(ColorNames.of(PenColors.RED)).isEqualTo("빨강")
        assertThat(ColorNames.of(PenColors.GREEN)).isEqualTo("초록")
        assertThat(ColorNames.of(PenColors.PURPLE)).isEqualTo("보라")
    }

    @Test
    fun `HighlighterColors 대표색 이름은 독립 리터럴과 일치한다`() {
        assertThat(ColorNames.of(HighlighterColors.YELLOW)).isEqualTo("노랑")
        assertThat(ColorNames.of(HighlighterColors.GREEN)).isEqualTo("초록")
        assertThat(ColorNames.of(HighlighterColors.PINK)).isEqualTo("분홍")
    }

    @Test
    fun `값이 다른 동명색은 같은 이름으로 수렴한다`() {
        // PenColors.BLUE(0xFF0066CC) 와 TextColors.Blue(0xFF1976D2) — 값은 다르지만 둘 다 파랑
        assertThat(PenColors.BLUE).isNotEqualTo(TextColors.Blue.toArgb())
        assertThat(ColorNames.of(PenColors.BLUE)).isEqualTo("파랑")
        assertThat(ColorNames.of(TextColors.Blue.toArgb())).isEqualTo("파랑")
    }

    @Test
    fun `미등재 색은 null 을 반환한다`() {
        val unregistered = 0xFF123456.toInt()
        assertThat(ColorNames.of(unregistered)).isNull()
    }

    @Test
    fun `describe는 등재된 색은 이름을 반환한다`() {
        assertThat(ColorNames.describe(PenColors.BLACK)).isEqualTo("검정")
    }

    @Test
    fun `describe는 미등재 색은 지정 색 RRGGBB 포맷을 반환한다`() {
        val unregistered = 0xFF123456.toInt()
        assertThat(ColorNames.describe(unregistered)).isEqualTo("사용자 지정 색 #123456")
    }
}
