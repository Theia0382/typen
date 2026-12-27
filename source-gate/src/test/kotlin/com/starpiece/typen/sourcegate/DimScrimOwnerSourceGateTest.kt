package com.starpiece.typen.sourcegate

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * 테마 scrim 에 농도를 직접 씌우는 구문(`scrim.copy(alpha`)은 `Dim.kt` 한 곳뿐이다 — 다른 곳은 `dimColor(DimLevel.…)` 로 색을
 * 얻고, 소비자 네 파일은 각자 기대한 단계로 부른다. 단계별 농도 값은 `core/ui` 의 `DimDefinitionGateTest` 가 본다.
 */
class DimScrimOwnerSourceGateTest {

    private val sources = RepositorySources.repository

    @Test
    fun `scrim 에 농도를 씌우는 구문은 Dim_kt 한 곳뿐이다`() {
        val owners = sources.mainKotlin()
            .filter { SCRIM_ALPHA_REGEX.containsMatchIn(it.readText()) }
            .map { it.name }

        assertThat(owners).containsExactly("Dim.kt")
    }

    @Test
    fun `dim 소비자는 기대한 단계로 dimColor 를 부른다`() {
        for ((path, levels) in CONSUMERS) {
            val source = sources.mainKotlin().single { sources.packagePathOf(it) == path }.readText()
            val calls = DIM_COLOR_CALL_REGEX.findAll(source).map { it.groupValues[1] }.toList()
            assertWithMessage("$path 의 dimColor 호출 단계").that(calls).containsExactlyElementsIn(levels)
        }
    }

    private companion object {
        val SCRIM_ALPHA_REGEX = Regex("""scrim\s*\.\s*copy\s*\(\s*alpha""")

        val DIM_COLOR_CALL_REGEX = Regex("""\bdimColor\(\s*DimLevel\.(\w+)\s*\)""")

        val CONSUMERS: Map<String, List<String>> = mapOf(
            "presentation/compose/components/ModalCardWindow.kt" to listOf("LIGHT"),
            "presentation/compose/toolbar/EyedropperCard.kt" to listOf("LIGHT"),
            "presentation/compose/screens/EditorContentLayers.kt" to listOf("LIGHT"),
            "presentation/compose/screens/layers/ImageLayer.kt" to listOf("STRONG", "LIGHT")
        )
    }
}
