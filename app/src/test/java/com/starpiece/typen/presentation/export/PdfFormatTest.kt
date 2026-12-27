package com.starpiece.typen.presentation.export

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** PDF 의 래스터 DPI 는 72 다 — 그래야 1pt 가 1px, 곧 PDF point 하나가 된다. */
class PdfFormatTest {

    @Test
    fun `PDF 래스터 DPI 는 72 다`() {
        assertThat(PdfFormat.RASTER_DPI).isEqualTo(72f)
    }
}
