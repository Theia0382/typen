package com.starpiece.typen.core.document.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** [LineSpacingPresets] — 프리셋 목록과 직접 입력 정규화(범위 접기 · 0.01 반올림). */
class LineSpacingPresetsTest {

    @Test
    fun `presets are the fixed ascending list`() {
        assertThat(LineSpacingPresets.values).containsExactly(1.0f, 1.15f, 1.5f, 2.0f, 2.5f, 3.0f).inOrder()
    }

    @Test
    fun `normalize folds out of range values to the bounds`() {
        assertThat(LineSpacingPresets.normalize(9f)).isEqualTo(5.0f)
        assertThat(LineSpacingPresets.normalize(0.1f)).isEqualTo(0.5f)
    }

    @Test
    fun `normalize rounds to two decimals`() {
        assertThat(LineSpacingPresets.normalize(1.234f)).isEqualTo(1.23f)
        assertThat(LineSpacingPresets.normalize(1.236f)).isEqualTo(1.24f)
        assertThat(LineSpacingPresets.normalize(1.3f)).isEqualTo(1.3f)
    }
}
