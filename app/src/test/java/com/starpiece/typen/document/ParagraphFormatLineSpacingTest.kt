package com.starpiece.typen.document

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.ParagraphFormat
import org.junit.Test

/** 줄 간격 프리셋([ParagraphFormat.lineSpacingPresets] · [ParagraphFormat.normalizeLineSpacing]) — 프리셋 목록과 직접 입력 정규화(범위 접기 · 0.01 반올림). */
class ParagraphFormatLineSpacingTest {

    @Test
    fun `presets are the fixed ascending list`() {
        assertThat(ParagraphFormat.lineSpacingPresets).containsExactly(1.0f, 1.15f, 1.5f, 2.0f, 2.5f, 3.0f).inOrder()
    }

    @Test
    fun `normalize folds out of range values to the bounds`() {
        assertThat(ParagraphFormat.normalizeLineSpacing(9f)).isEqualTo(5.0f)
        assertThat(ParagraphFormat.normalizeLineSpacing(0.1f)).isEqualTo(0.5f)
    }

    @Test
    fun `normalize rounds to two decimals`() {
        assertThat(ParagraphFormat.normalizeLineSpacing(1.234f)).isEqualTo(1.23f)
        assertThat(ParagraphFormat.normalizeLineSpacing(1.236f)).isEqualTo(1.24f)
        assertThat(ParagraphFormat.normalizeLineSpacing(1.3f)).isEqualTo(1.3f)
    }
}
