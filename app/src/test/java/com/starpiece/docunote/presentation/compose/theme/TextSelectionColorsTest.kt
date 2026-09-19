package com.starpiece.docunote.presentation.compose.theme

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

/**
 * [TextSelectionColors.HIGHLIGHT_ALPHA] 상수 값과, 두 소비자(`SelectionLayer` · `SelectionHandleLayer`)
 * 소스가 그 값·색 원천을 직접 인라인하지 않고 [TextSelectionColors] 하나만을 색 SSoT 로
 * 참조하는지를 검사하는 소스 드리프트 게이트([TextSelectionColors] KDoc 의 "어느 소비자도
 * 인라인하지 않는다" 와 스캔 범위를 일치시킨다).
 *
 * # 오라클 성격 — denylist 가 아니라 구조적 정규식 family
 *
 * 정확한 문자열 하나(`"primary.copy(alpha = 0.35f)"`)만 금지하는 denylist 는
 * `copy(alpha=0.35f)`·`primary.copy(0.35f)`·`MaterialTheme.colorScheme.primary` 같은 표기
 * 변형이 재도입돼도 걸리지 않는다(false-green). 대신 [SELECTION_LAYER_DRIFT_REGEX] 로 그
 * 변형 계열 자체를 구조적으로 매칭한다 — 주석은 제거한 뒤 검사해 KDoc 예시 문구가 오탐을
 * 일으키지 않게 한다(선례 `TextClipboardWiringSourceGateTest` 의 `File(path).readText()`
 * 패턴).
 */
class TextSelectionColorsTest {

    @Test
    fun `HIGHLIGHT_ALPHA is 0-35`() {
        assertThat(TextSelectionColors.HIGHLIGHT_ALPHA).isEqualTo(0.35f)
    }

    @Test
    fun `SelectionLayer source no longer inlines primary or alpha color literal variants`() {
        val source = File(SELECTION_LAYER_SOURCE_PATH).readText().stripComments()

        assertThat(SELECTION_LAYER_DRIFT_REGEX.containsMatchIn(source)).isFalse()
    }

    @Test
    fun `SelectionLayer source calls TextSelectionColors-highlight exactly once`() {
        val source = File(SELECTION_LAYER_SOURCE_PATH).readText().stripComments()

        val callCount = HIGHLIGHT_CALL_REGEX.findAll(source).count()
        assertThat(callCount).isEqualTo(1)
    }

    @Test
    fun `SelectionHandleLayer source does not inline primary or alpha color literal variants`() {
        val source = File(SELECTION_HANDLE_LAYER_SOURCE_PATH).readText().stripComments()

        assertThat(SELECTION_LAYER_DRIFT_REGEX.containsMatchIn(source)).isFalse()
    }

    @Test
    fun `SelectionHandleLayer source calls TextSelectionColors-handle exactly once`() {
        val source = File(SELECTION_HANDLE_LAYER_SOURCE_PATH).readText().stripComments()

        val callCount = HANDLE_CALL_REGEX.findAll(source).count()
        assertThat(callCount).isEqualTo(1)
    }

    @Test
    fun `drift regex detects the known variant strings, assembled at runtime`() {
        val variants = listOf(
            "copy(alpha" + " = " + "0.35f)",
            "primary.copy(" + "0.35f)",
            "MaterialTheme" + "." + "colorScheme" + "." + "primary"
        )

        for (variant in variants) {
            assertThat(SELECTION_LAYER_DRIFT_REGEX.containsMatchIn(variant)).isTrue()
        }
    }

    private companion object {
        private const val SELECTION_LAYER_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/SelectionLayer.kt"

        private const val SELECTION_HANDLE_LAYER_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/SelectionHandleLayer.kt"

        private val SELECTION_LAYER_DRIFT_REGEX =
            Regex("""MaterialTheme\.colorScheme\.primary|alpha\s*=\s*0\.35|0\.35f""")

        private val HIGHLIGHT_CALL_REGEX = Regex("""TextSelectionColors\.highlight\(\)""")

        private val HANDLE_CALL_REGEX = Regex("""TextSelectionColors\.handle\(\)""")

        /** 라인 주석과 블록 주석(KDoc 포함)을 제거한다 — 주석 안 예시 문구의 오탐을 막는다. */
        private fun String.stripComments(): String =
            this.replace(Regex("""/\*[\s\S]*?\*/"""), "")
                .replace(Regex("""//.*"""), "")
    }
}
