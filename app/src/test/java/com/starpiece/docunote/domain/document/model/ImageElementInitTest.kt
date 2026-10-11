package com.starpiece.docunote.domain.document.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Assert.assertThrows
import org.junit.Test
import com.starpiece.docunote.testMedia
import com.starpiece.docunote.testImage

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
        newImage(RectEMU(0, 0, 100_000, 100_000))
    }

    @Test
    fun `I-PE1 init violation when bounds is zero-area`() {
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newImage(RectEMU(0, 0, 0, 0))
        }
        assertThat(ex.invariantId).isEqualTo("I-PE1")
    }

    @Test
    fun `I-PE1 init violation when bounds has zero width`() {
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newImage(RectEMU(left = 100, top = 0, right = 100, bottom = 100_000))
        }
        assertThat(ex.invariantId).isEqualTo("I-PE1")
    }

    @Test
    fun `I-PE1 init violation when bounds has zero height`() {
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            newImage(RectEMU(left = 0, top = 100, right = 100_000, bottom = 100))
        }
        assertThat(ex.invariantId).isEqualTo("I-PE1")
    }
}
