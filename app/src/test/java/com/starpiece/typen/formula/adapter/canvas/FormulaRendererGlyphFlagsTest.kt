package com.starpiece.typen.formula.adapter.canvas

import com.starpiece.typen.document.Emu
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.fonts.Font
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Px
import com.starpiece.typen.document.model.domain.body.MemoryBodyStore
import com.starpiece.typen.document.FormulaDisplay
import com.starpiece.typen.document.FormulaFont
import com.starpiece.typen.document.FormulaItem
import com.starpiece.typen.document.FormulaLayout
import com.starpiece.typen.document.FormulaLayoutKey
import com.starpiece.typen.document.FormulaPaint
import com.starpiece.typen.core.rendering.RenderMediaContext
import com.starpiece.typen.core.rendering.RenderTarget
import com.starpiece.typen.core.testing.BaseTest
import io.mockk.every
import io.mockk.mockk
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * [FormulaRendererImpl] 의 글리프 Paint 텍스트 플래그 — 본문 래스터와 같은 값(LINEAR · SUBPIXEL 켬, 글리프 위치를 정수 px 로
 * 스냅하지 않음).
 *
 * LEGACY 그래픽의 `Paint` 는 텍스트 플래그를 담지 않아 NATIVE 그래픽에서 돈다. 기대값은 리터럴 true 다 — 래스터 역할 값을
 * 다시 읽어 비교하지 않는다.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FormulaRendererGlyphFlagsTest : BaseTest() {

    @Test
    fun `glyph paint uses linear and subpixel text`() {
        val font = mockk<Font>()
        val fonts = mockk<FormulaGlyphFonts> { every { fontOf(any()) } returns font }
        var flags: Pair<Boolean, Boolean>? = null
        val canvas = mockk<Canvas>(relaxed = true) {
            every { drawGlyphs(any<IntArray>(), any(), any<FloatArray>(), any(), any(), any(), any()) } answers {
                val paint = arg<Paint>(6)
                flags = paint.isLinearText to paint.isSubpixelText
            }
        }
        val layout = FormulaLayout(
            advance = Emu(0), ascent = Emu(0), descent = Emu(0),
            items = listOf(FormulaItem.Glyphs(FormulaFont.MATH, Emu(139_700), listOf(3570), listOf(Emu(0L)), listOf(Emu(0L)), FormulaPaint.RunColor)),
            key = FormulaLayoutKey("s".repeat(64), FormulaDisplay.INLINE, 22, "f".repeat(64), "typst 0.15.1"),
        )

        FormulaRendererImpl(fonts).render(
            canvas, layout, Px(0f), Px(0f), 0xFF000000.toInt(), RenderMediaContext(RenderTarget.Screen, 160f, MemoryBodyStore()),
        )

        assertThat(flags).isEqualTo(true to true)
    }
}
