package com.starpiece.typen.typography.adapter.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * [PaintPool.decorationLines] · [PaintPool.acquireGlyphPaint] — 실 폰트(NATIVE 그래픽 모드)로 장식 치수가
 * 플랫폼 metrics 에서 나오는지.
 *
 * "0 이 아님" 만으로는 값의 출처가 틀려도 통과하므로, 부호(밑줄은 baseline 아래 > 0, 취소선은 위 < 0)와
 * 글자 크기 2배에서 위치 · 두께가 2배가 되는 비례를 함께 단언한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PaintPoolDecorationLinesTest : BaseTest() {

    private fun pool() = PaintPool.raster(280f, FontResolver(ApplicationProvider.getApplicationContext<Context>().assets))

    @Test
    fun `no decoration yields no lines`() {
        assertThat(pool().decorationLines(TextFormat())).isEmpty()
    }

    @Test
    fun `underline sits below and strikethrough above the baseline`() {
        val lines = pool().decorationLines(TextFormat(underline = true, strikethrough = true))
        assertThat(lines).hasSize(2)
        val (underline, strike) = lines
        assertWithMessage("밑줄 위치는 baseline 아래(양수)").that(underline.offsetFromBaselinePx.value).isGreaterThan(0f)
        assertWithMessage("취소선 위치는 baseline 위(음수)").that(strike.offsetFromBaselinePx.value).isLessThan(0f)
        assertThat(underline.thicknessPx.value).isGreaterThan(0f)
        assertThat(strike.thicknessPx.value).isGreaterThan(0f)
    }

    @Test
    fun `decoration geometry scales with the font size`() {
        val pool = pool()
        // fontSize 는 half-point — 24 = 12pt, 48 = 24pt
        val small = pool.decorationLines(TextFormat(underline = true, fontSize = 24)).single()
        val large = pool.decorationLines(TextFormat(underline = true, fontSize = 48)).single()
        assertThat(large.offsetFromBaselinePx.value).isWithin(small.offsetFromBaselinePx.value * 0.05f).of(small.offsetFromBaselinePx.value * 2f)
        assertThat(large.thicknessPx.value).isWithin(small.thicknessPx.value * 0.05f).of(small.thicknessPx.value * 2f)
    }

    @Test
    fun `decoration color follows the text color`() {
        val red = 0xFFFF0000.toInt()
        assertThat(pool().decorationLines(TextFormat(underline = true, color = red)).single().color).isEqualTo(red)
    }

    @Test
    fun `glyph paint turns the decoration flags off and the next plain acquire restores them`() {
        val pool = pool()
        val format = TextFormat(underline = true, strikethrough = true)
        val glyph = pool.acquireGlyphPaint(format)
        assertThat(glyph.isUnderlineText).isFalse()
        assertThat(glyph.isStrikeThruText).isFalse()
        // 링 버퍼를 한 바퀴 돌아 같은 슬롯이 다시 와도 acquirePaint 는 서식대로 플래그를 다시 켠다
        val paints = (0 until 10).map { pool.acquirePaint(format) }
        assertWithMessage("링 버퍼 한 바퀴 뒤 같은 슬롯").that(paints.last()).isSameInstanceAs(glyph)
        assertThat(paints.last().isUnderlineText).isTrue()
        assertThat(paints.last().isStrikeThruText).isTrue()
    }
}
