package com.starpiece.docunote.presentation.compose.theme

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 화면 dim 정의 하나 — 농도는 [DimLevel] 에만 있고, 소비자는 `dimColor(DimLevel.…)` 로 색을 얻으며 구멍 뚫기는
 * [com.starpiece.docunote.presentation.rendering.util.DimOverlay] 하나로 그린다.
 *
 * - 단계 농도 리터럴: 1단계 0.2(팔레트 · 스포이드 · 이미지 배치가 쓰던 값 — 화면 불변), 2단계 0.5.
 * - main 소스에서 테마 scrim 에 농도를 직접 씌우는 구문(`scrim.copy(alpha`)은 `Dim.kt` 한 곳뿐이다.
 * - dim 소비자 네 파일은 각자 기대한 단계로 `dimColor` 를 부른다.
 */
class DimDefinitionGateTest {

    @Test
    fun `단계 농도는 1단계 0_2 · 2단계 0_5`() {
        assertThat(DimLevel.LIGHT.alpha).isEqualTo(0.2f)
        assertThat(DimLevel.STRONG.alpha).isEqualTo(0.5f)
    }

    @Test
    fun `scrim 에 농도를 씌우는 구문은 Dim_kt 한 곳뿐이다`() {
        val owners = File(MAIN_SOURCE_ROOT).walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { SCRIM_ALPHA_REGEX.containsMatchIn(it.readText()) }
            .map { it.name }
            .toList()

        assertThat(owners).containsExactly("Dim.kt")
    }

    @Test
    fun `dim 소비자는 기대한 단계로 dimColor 를 부른다`() {
        for ((path, levels) in CONSUMERS) {
            val calls = DIM_COLOR_CALL_REGEX.findAll(File(path).readText()).map { it.groupValues[1] }.toList()
            assertWithMessage("$path 의 dimColor 호출 단계").that(calls).containsExactlyElementsIn(levels)
        }
    }

    private companion object {
        const val MAIN_SOURCE_ROOT = "src/main/java"
        const val PRESENTATION = "src/main/java/com/starpiece/docunote/presentation"

        val SCRIM_ALPHA_REGEX = Regex("""scrim\s*\.\s*copy\s*\(\s*alpha""")
        val DIM_COLOR_CALL_REGEX = Regex("""\bdimColor\(\s*DimLevel\.(\w+)\s*\)""")

        val CONSUMERS: Map<String, List<String>> = mapOf(
            "$PRESENTATION/compose/toolbar/PaletteModalWindow.kt" to listOf("LIGHT"),
            "$PRESENTATION/compose/toolbar/EyedropperCard.kt" to listOf("LIGHT"),
            "$PRESENTATION/compose/screens/EditorContentLayers.kt" to listOf("LIGHT"),
            "$PRESENTATION/compose/screens/layers/ImageLayer.kt" to listOf("STRONG", "LIGHT")
        )
    }
}
