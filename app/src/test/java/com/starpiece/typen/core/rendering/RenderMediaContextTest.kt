package com.starpiece.typen.core.rendering

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.RectEMU
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.TestBodies

/**
 * RenderMediaContext / RenderTarget / ColorSpaceHint / RenderingException 단위 테스트.
 *
 * Renderer spec §3.2 / §11.4 / §11.5 / §11.6 / §11.7 정합 검증.
 *
 */
class RenderMediaContextTest {

    /**
     * RenderMediaContext default 값 검증.
     * - dirtyRect = null
     * - reservedColor = ColorSpaceHint.SRGB
     */
    @Test
    fun `default values - dirtyRect null, reservedColor SRGB`() {
        val context = RenderMediaContext(
            target = RenderTarget.Screen,
            dpi = 320f,
            bodies = TestBodies.store
        )

        assertThat(context.target).isEqualTo(RenderTarget.Screen)
        assertThat(context.dpi).isEqualTo(320f)
        assertThat(context.dirtyRect).isNull()
        assertThat(context.reservedColor).isEqualTo(ColorSpaceHint.SRGB)
    }

    /**
     * RenderMediaContext data class equality 검증.
     * 동일 필드 값을 가진 두 인스턴스는 equals = true.
     */
    @Test
    fun `data class equality - identical fields produce equal instances`() {
        val rect = RectEMU(Emu(0), Emu(0), Emu(914_400), Emu(914_400))
        val a = RenderMediaContext(
            target = RenderTarget.Pdf,
            dpi = 72f,
            dirtyRect = rect,
            reservedColor = ColorSpaceHint.SRGB,
            bodies = TestBodies.store
        )
        val b = RenderMediaContext(
            target = RenderTarget.Pdf,
            dpi = 72f,
            dirtyRect = rect,
            reservedColor = ColorSpaceHint.SRGB,
            bodies = TestBodies.store
        )

        assertThat(a).isEqualTo(b)
        assertThat(a.hashCode()).isEqualTo(b.hashCode())
    }

    /**
     * RenderMediaContext copy 검증.
     * 일부 필드만 변경한 사본 생성이 가능해야 함.
     */
    @Test
    fun `data class copy - changes only specified fields`() {
        val original = RenderMediaContext(
            target = RenderTarget.Screen,
            dpi = 320f,
            bodies = TestBodies.store
        )
        val copy = original.copy(target = RenderTarget.Thumbnail, dpi = 96f)

        assertThat(copy.target).isEqualTo(RenderTarget.Thumbnail)
        assertThat(copy.dpi).isEqualTo(96f)
        assertThat(copy.dirtyRect).isNull()
        assertThat(copy.reservedColor).isEqualTo(ColorSpaceHint.SRGB)
    }

    /**
     * RenderMediaContext init invariant - dpi > 0 강제.
     */
    @Test(expected = IllegalArgumentException::class)
    fun `init invariant - dpi zero throws`() {
        RenderMediaContext(target = RenderTarget.Screen, dpi = 0f, bodies = TestBodies.store)
    }

    /**
     * RenderMediaContext init invariant - dpi 음수 거부.
     */
    @Test(expected = IllegalArgumentException::class)
    fun `init invariant - dpi negative throws`() {
        RenderMediaContext(target = RenderTarget.Screen, dpi = -160f, bodies = TestBodies.store)
    }

    /**
     * RenderTarget enum 3 값 검증 (Screen / Pdf / Thumbnail).
     */
    @Test
    fun `RenderTarget enum has exactly Screen, Pdf, Thumbnail`() {
        val values = RenderTarget.values().toList()

        assertThat(values).containsExactly(
            RenderTarget.Screen,
            RenderTarget.Pdf,
            RenderTarget.Thumbnail
        ).inOrder()
    }

    /**
     * ColorSpaceHint enum 1 값 검증 (SRGB only).
     */
    @Test
    fun `ColorSpaceHint enum has exactly SRGB`() {
        val values = ColorSpaceHint.values().toList()

        assertThat(values).containsExactly(ColorSpaceHint.SRGB)
    }

    /**
     * RenderingException - message 와 cause 보존 검증.
     */
    @Test
    fun `RenderingException preserves message and cause`() {
        val cause = IllegalStateException("upstream failure")
        val exception = RenderingException("Orphan EphemeralPage abc-123", cause)

        assertThat(exception.message).isEqualTo("Orphan EphemeralPage abc-123")
        assertThat(exception.cause).isSameInstanceAs(cause)
    }

    /**
     * RenderingException - cause 없이 생성 가능.
     */
    @Test
    fun `RenderingException can be created without cause`() {
        val exception = RenderingException("Sub-renderer failed")

        assertThat(exception.message).isEqualTo("Sub-renderer failed")
        assertThat(exception.cause).isNull()
    }
}
