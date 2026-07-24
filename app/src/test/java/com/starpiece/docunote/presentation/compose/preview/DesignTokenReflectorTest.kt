package com.starpiece.docunote.presentation.compose.preview

import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.presentation.compose.theme.LightColorScheme
import org.junit.Test

/**
 * [DesignTokenReflector] 의 반사 변환 산식(ARGB hex 순서 · 원시 sp/dp 보존 · tracking em 비율 ·
 * fontFamily 참조 동일성 매핑)을 손계산 독립 리터럴로 검증한다. Compose graphics/material3
 * 객체는 JVM 단독 사용이 가능하므로 Robolectric 러너를 필요로 하지 않는다.
 */
class DesignTokenReflectorTest {

    // ========== reflectColorRoles: ARGB hex 순서 ==========

    @Test
    fun `Color 를 알파 선두 ARGB hex 순서로 변환한다`() {
        val scheme = LightColorScheme.copy(primary = Color(0x801976D2))

        val primary = DesignTokenReflector.reflectColorRoles(scheme).single { it.roleName == "primary" }

        assertThat(primary.argbHex).isEqualTo("#801976D2")
    }

    @Test
    fun `실 테마 값을 정확히 전사한다`() {
        val primary = DesignTokenReflector.reflectColorRoles(LightColorScheme).single { it.roleName == "primary" }

        // 독립 대조 — Color.kt 리터럴(0xFF1976D2)을 직접 손으로 옮긴 기대값과 비교한다.
        assertThat(primary.argbHex).isEqualTo("#FF1976D2")
    }

    // ========== reflectTypeStyles: sp→px 배율 ==========

    @Test
    fun `sp 수치를 변환 없이 원시 그대로 반사한다`() {
        val tokens = DesignTokenReflector.reflectTypeStyles(
            typography = Typography(),
            sansFamily = FontFamily.Cursive,
            sansDisplayName = "X"
        )

        val bodyLarge = tokens.single { it.styleName == "bodyLarge" }

        // M3 baseline bodyLarge = 16sp/24sp — 반사는 배율 변환 없이 원시 sp 그대로 보관한다.
        assertThat(bodyLarge.sizeSp).isEqualTo(16.0)
        assertThat(bodyLarge.lineHeightSp).isEqualTo(24.0)
        // px 파생은 emit 시점 함수(DesignPreviewProfile.BASE.dpToPx)가 전담 — 독립 리터럴 대조.
        // 기본점 280dpi 배율 1.75 손계산 — 12×1.75=21.0, 44×1.75=77.0
        assertThat(DesignPreviewProfile.BASE.dpToPx(12.0)).isEqualTo(21.0)
        assertThat(DesignPreviewProfile.BASE.dpToPx(44.0)).isEqualTo(77.0)
    }

    // ========== reflectTypeStyles: tracking→em ==========

    @Test
    fun `letterSpacing 을 fontSize 대비 em 비율로 변환한다`() {
        val bodyLarge = DesignTokenReflector.reflectTypeStyles(
            typography = Typography(),
            sansFamily = FontFamily.Cursive,
            sansDisplayName = "X"
        ).single { it.styleName == "bodyLarge" }

        // M3 baseline bodyLarge letterSpacing = 0.5sp, fontSize = 16sp → 0.5/16 = 0.03125
        assertThat(bodyLarge.trackingEm).isEqualTo(0.03125)
    }

    @Test
    fun `fontSize 0 인 스타일의 tracking em 은 0 으로 가드된다`() {
        val typography = Typography(
            displayLarge = TextStyle(fontSize = 0.sp, fontWeight = FontWeight.Normal)
        )

        val displayLarge = DesignTokenReflector.reflectTypeStyles(
            typography = typography,
            sansFamily = FontFamily.Cursive,
            sansDisplayName = "X"
        ).single { it.styleName == "displayLarge" }

        assertThat(displayLarge.trackingEm).isEqualTo(0.0)
    }

    // ========== reflectTypeStyles: fontFamily 참조 동일성 매핑 ==========

    @Test
    fun `주입 폰트와 참조가 같으면 표시 이름으로 다르면 system-ui 로 매핑한다`() {
        val markedFamily = FontFamily.Cursive
        val otherFamily = FontFamily.Serif
        val typography = Typography(
            bodyLarge = TextStyle(
                fontFamily = markedFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                letterSpacing = 0.5.sp
            ),
            titleMedium = TextStyle(
                fontFamily = otherFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                letterSpacing = 0.15.sp
            )
        )

        val tokens = DesignTokenReflector.reflectTypeStyles(
            typography = typography,
            sansFamily = markedFamily,
            sansDisplayName = "Custom Display Name"
        )

        assertThat(tokens.single { it.styleName == "bodyLarge" }.fontFamilyName)
            .isEqualTo("Custom Display Name")
        assertThat(tokens.single { it.styleName == "titleMedium" }.fontFamilyName)
            .isEqualTo("system-ui")
    }

    // ========== reflectCornerRoles: dp→px ==========

    @Test
    fun `corner 반경을 변환 없이 원시 dp 그대로 반사한다`() {
        val medium = DesignTokenReflector.reflectCornerRoles(Shapes()).single { it.roleName == "medium" }

        // M3 baseline medium = 12dp — 반사는 배율 변환 없이 원시 dp 그대로 보관한다.
        assertThat(medium.dp).isEqualTo(12.0)
        // px 파생은 emit 시점 함수가 전담 — 독립 리터럴 대조 (기본점 280dpi 배율 1.75).
        assertThat(DesignPreviewProfile.BASE.dpToPx(medium.dp)).isEqualTo(21.0)
    }
}
