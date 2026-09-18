package com.starpiece.docunote.presentation.compose.theme

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/**
 * [TextSelectionColors.HIGHLIGHT_ALPHA] 상수 값과, `SelectionLayer` 소스가 그 값을 더 이상
 * 인라인 리터럴로 중복하지 않는지를 검사하는 소스 드리프트 게이트.
 *
 * 값 리터럴 `0.35f` 를 `SelectionLayer.kt` 안에서 다시 적으면(리팩터링 되돌림 등) 색상 SSoT
 * 가 두 곳으로 갈라진다 — 그 회귀를 소스 텍스트의 구조적 검색으로 막는다(선례
 * `TextClipboardWiringSourceGateTest` 의 `File(path).readText()` 패턴).
 */
class TextSelectionColorsTest {

    @Test
    fun `HIGHLIGHT_ALPHA is 0-35`() {
        assertThat(TextSelectionColors.HIGHLIGHT_ALPHA).isEqualTo(0.35f)
    }

    @Test
    fun `SelectionLayer source no longer inlines primary-copy alpha 0-35 literal`() {
        val source = File(SELECTION_LAYER_SOURCE_PATH).readText()

        assertThat(source.contains("primary.copy(alpha = 0.35f)")).isFalse()
    }

    private companion object {
        private const val SELECTION_LAYER_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/SelectionLayer.kt"
    }
}
