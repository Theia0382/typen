package com.starpiece.docunote.presentation.compose.theme

import androidx.compose.ui.text.font.FontFamily
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * `buildDocunoteTypography` 가 전달받은 폰트 패밀리를 대표 스타일에 실제로 주입하는지 검증한다.
 *
 * 컴파일 성공만으로는 `.copy(fontFamily = sans)` 누락(주입 없이 `FontFamily.Default` 로 남는
 * 회귀)을 포착하지 못하므로, 주입 결과의 참조 동일성을 직접 assert 한다.
 */
class DocunoteTypographyFontInjectionGuardTest {

    private val stub: FontFamily = FontFamily.Monospace

    @Test
    fun `대표 스타일에 주입한 폰트 패밀리가 참조 동일하게 반영된다`() {
        val typography = buildDocunoteTypography(stub)

        assertThat(typography.displayLarge.fontFamily).isSameInstanceAs(stub)
        assertThat(typography.bodyLarge.fontFamily).isSameInstanceAs(stub)
        assertThat(typography.titleMedium.fontFamily).isSameInstanceAs(stub)
        assertThat(typography.labelSmall.fontFamily).isSameInstanceAs(stub)
    }

    @Test
    fun `주입된 패밀리는 기본값과 다르다`() {
        val typography = buildDocunoteTypography(stub)

        assertThat(typography.bodyLarge.fontFamily).isNotEqualTo(FontFamily.Default)
    }
}
