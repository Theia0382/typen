package com.starpiece.typen.document.model.domain.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.DomainInvariantViolation
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.RectEMU
import org.junit.Assert.assertThrows
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement

/**
 * [ImageElement] init 블록 invariant 단위 테스트.
 *
 * spec §5.8 의 단일 인스턴스 invariant 가 init 시점에 강제됨을 검증:
 * - **I-PE1** (`bounds.width > 0 && bounds.height > 0`)
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class ImageElementInitTest {

    private fun newImage(bounds: RectEMU): ImageElement = testImage(
        id = ElementId.generate(),
        bounds = bounds,
        zOrder = 0,
        media = testMedia("media/img-test.png"),
        mimeType = "image/png"
    )

    @Test
    fun `ImageElement with positive bounds passes init`() {
        newImage(RectEMU(Emu(0), Emu(0), Emu(100_000), Emu(100_000)))
    }

    @Test
    fun `I-PE1 init violation when bounds is zero-area`() {
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newImage(RectEMU(Emu(0), Emu(0), Emu(0), Emu(0)))
        }
        assertThat(ex.invariantId).isEqualTo("I-PE1")
    }

    @Test
    fun `I-PE1 init violation when bounds has zero width`() {
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newImage(RectEMU(left = Emu(100), top = Emu(0), right = Emu(100), bottom = Emu(100_000)))
        }
        assertThat(ex.invariantId).isEqualTo("I-PE1")
    }

    @Test
    fun `I-PE1 init violation when bounds has zero height`() {
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newImage(RectEMU(left = Emu(0), top = Emu(100), right = Emu(100_000), bottom = Emu(100)))
        }
        assertThat(ex.invariantId).isEqualTo("I-PE1")
    }
}
