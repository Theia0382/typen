package com.starpiece.docunote.presentation.compose.preview

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import kotlin.reflect.full.memberProperties

/**
 * 컴파일된 M3 테마 객체(`ColorScheme`/`Typography`/`Shapes`)를 반사로 전수 열거해
 * 프리뷰 CSS 토큰으로 변환합니다.
 *
 * 역할 이름을 하드코딩하지 않고 실제 프로퍼티를 열거하므로, 라이브러리 버전이 바뀌어
 * 역할이 추가·제거돼도 자동으로 대조·emit 대상에 포함됩니다(Preview 규약 C3).
 */
object DesignTokenReflector {

    /** [scheme] 의 [Color] 타입 역할 프로퍼티 전부를 [ColorRoleToken] 으로 변환합니다. */
    fun reflectColorRoles(scheme: ColorScheme): List<ColorRoleToken> =
        ColorScheme::class.memberProperties
            .filter { it.returnType.classifier == Color::class }
            .also { check(it.isNotEmpty()) { "ColorScheme 에서 Color 타입 역할 프로퍼티를 찾지 못했다 (반사 열거 실패)" } }
            .map { role ->
                val color = role.getter.call(scheme) as Color
                ColorRoleToken(roleName = role.name, argbHex = color.toArgbHex())
            }
            .sortedBy { it.roleName }

    /**
     * [typography] 의 [TextStyle] 타입 스타일 프로퍼티 전부를 [TypeStyleToken] 으로 변환합니다.
     *
     * `fontFamily` 는 값을 그대로 옮기는 대신 [sansFamily] 와의 참조 동일성으로 [sansDisplayName] 에
     * 매핑합니다 — Compose `FontFamily` 는 내부 자형 소스를 노출하지 않는 합성 객체이므로,
     * 주입된 SANS 브리지 객체와의 동일성 판정이 신뢰 가능한 유일한 반사 지점입니다.
     *
     * 크기·행간은 원시 sp 값 그대로 반사한다 — px 파생은 emit 시점에 (밀도, 폰트 스케일) 을
     * 명시 인자로 받는 [DesignPreviewProfile.spToPx] 가 전담한다.
     */
    fun reflectTypeStyles(
        typography: Typography,
        sansFamily: FontFamily,
        sansDisplayName: String
    ): List<TypeStyleToken> =
        Typography::class.memberProperties
            .filter { it.returnType.classifier == TextStyle::class }
            .also { check(it.isNotEmpty()) { "Typography 에서 TextStyle 타입 스타일 프로퍼티를 찾지 못했다 (반사 열거 실패)" } }
            .map { role ->
                val style = role.getter.call(typography) as TextStyle
                val sizeSp = style.fontSize.value.toDouble()
                val lineHeightSp = style.lineHeight.value.toDouble()
                val trackingSp = style.letterSpacing.value.toDouble()
                val weight = style.fontWeight?.weight
                    ?: error("스타일 ${role.name} 에 fontWeight 가 지정되지 않았다")
                val fontName = if (style.fontFamily === sansFamily) sansDisplayName else "system-ui"
                TypeStyleToken(
                    styleName = role.name,
                    sizeSp = sizeSp,
                    lineHeightSp = lineHeightSp,
                    trackingEm = if (sizeSp == 0.0) 0.0 else trackingSp / sizeSp,
                    weight = weight,
                    fontFamilyName = fontName
                )
            }
            .sortedBy { it.styleName }

    /**
     * [shapes] 의 [CornerBasedShape] 타입 corner 프로퍼티 전부를 [CornerToken] 으로 변환합니다.
     *
     * 반경은 원시 dp 값 그대로 반사한다 — px 파생은 emit 시점에 밀도 프로파일을 명시 인자로
     * 받는 [DesignPreviewDisplayProfile.dpToPx] 가 전담한다.
     */
    fun reflectCornerRoles(shapes: Shapes): List<CornerToken> =
        Shapes::class.memberProperties
            .filter { it.returnType.classifier == CornerBasedShape::class }
            .also { check(it.isNotEmpty()) { "Shapes 에서 CornerBasedShape 타입 역할 프로퍼티를 찾지 못했다 (반사 열거 실패)" } }
            .map { role ->
                val shape = role.getter.call(shapes) as CornerBasedShape
                val dp = shape.topStart.toPx(Size(0f, 0f), Density(density = 1f))
                CornerToken(roleName = role.name, dp = dp.toDouble())
            }
            .sortedBy { it.roleName }

    private fun Color.toArgbHex(): String {
        val argb = this.toArgb()
        return "#%02X%02X%02X%02X".format(
            (argb ushr 24) and 0xFF,
            (argb shr 16) and 0xFF,
            (argb shr 8) and 0xFF,
            argb and 0xFF
        )
    }
}
