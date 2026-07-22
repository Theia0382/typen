package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * [ColorRoleToken]/[TypeStyleToken]/[CornerToken] 이 파생하는 CSS 표현(`cssHex`/`cssVarSuffix`)을
 * 독립 리터럴로 검증한다.
 */
class DesignTokenSnapshotTest {

    @Test
    fun `cssHex 는 알파를 절삭한 6자리 RGB 다`() {
        val token = ColorRoleToken(roleName = "x", argbHex = "#FF1976D2")

        assertThat(token.cssHex).isEqualTo("#1976D2")
    }

    @Test
    fun `색 역할 이름을 kebab-case CSS 변수 접미사로 변환한다`() {
        val token = ColorRoleToken(roleName = "surfaceContainerHighest", argbHex = "#FF000000")

        assertThat(token.cssVarSuffix).isEqualTo("surface-container-highest")
    }

    @Test
    fun `타이포그래피 스타일 이름을 kebab-case CSS 변수 접미사로 변환한다`() {
        val token = TypeStyleToken(
            styleName = "bodyLarge",
            sizePx = 0.0,
            lineHeightPx = 0.0,
            trackingEm = 0.0,
            weight = 400,
            fontFamilyName = "x"
        )

        assertThat(token.cssVarSuffix).isEqualTo("body-large")
    }
}
