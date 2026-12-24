package com.starpiece.typen.presentation.compose.theme

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 화면 dim 정의 하나 — 농도는 [DimLevel] 에만 있고, 소비자는 `dimColor(DimLevel.…)` 로 색을 얻으며 구멍 뚫기는
 * [com.starpiece.typen.presentation.rendering.util.DimOverlay] 하나로 그린다.
 *
 * - 단계 농도 리터럴: 1단계 0.2(팔레트 · 스포이드 · 이미지 배치의 dim 과 같은 값), 2단계 0.5.
 * - dim 소비자 네 파일은 각자 기대한 단계로 `dimColor` 를 부른다.
 *
 * 테마 scrim 에 농도를 직접 씌우는 곳이 `Dim.kt` 뿐인지는 모든 모듈을 훑는 `DimScrimOwnerSourceGateTest`(source-gate 모듈)가
 * 본다.
 */
class DimDefinitionGateTest {

    @Test
    fun `단계 농도는 1단계 0_2 · 2단계 0_5`() {
        assertThat(DimLevel.LIGHT.alpha).isEqualTo(0.2f)
        assertThat(DimLevel.STRONG.alpha).isEqualTo(0.5f)
    }

    @Test
    fun `dim 소비자는 기대한 단계로 dimColor 를 부른다`() {
        for ((path, levels) in CONSUMERS) {
            val calls = DIM_COLOR_CALL_REGEX.findAll(File(path).readText()).map { it.groupValues[1] }.toList()
            assertWithMessage("$path 의 dimColor 호출 단계").that(calls).containsExactlyElementsIn(levels)
        }
    }

    private companion object {
        const val PRESENTATION = "src/main/java/com/starpiece/typen/presentation"

        val DIM_COLOR_CALL_REGEX = Regex("""\bdimColor\(\s*DimLevel\.(\w+)\s*\)""")

        val CONSUMERS: Map<String, List<String>> = mapOf(
            "$PRESENTATION/compose/components/ModalCardWindow.kt" to listOf("LIGHT"),
            "$PRESENTATION/compose/toolbar/EyedropperCard.kt" to listOf("LIGHT"),
            "$PRESENTATION/compose/screens/EditorContentLayers.kt" to listOf("LIGHT"),
            "$PRESENTATION/compose/screens/layers/ImageLayer.kt" to listOf("STRONG", "LIGHT")
        )
    }
}
