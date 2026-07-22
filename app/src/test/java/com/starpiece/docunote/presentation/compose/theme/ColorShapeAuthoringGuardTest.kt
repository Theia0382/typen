package com.starpiece.docunote.presentation.compose.theme

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.reflect.full.memberProperties

/**
 * Docunote 테마의 색·모양 역할이 Material 3 baseline(무인자 `lightColorScheme()` /
 * `darkColorScheme()` / `Shapes()`)과 다른 값으로 전부 명시 authoring 되었는지 검증한다.
 *
 * `ColorScheme`/`Shapes` 의 역할 프로퍼티를 반사로 열거해 Docunote 값과 baseline 값을
 * 역할별로 비교한다. 역할 이름을 하드코딩하지 않으므로 라이브러리에 새 역할이 추가돼도
 * 자동으로 대조 대상에 포함된다. baseline 과 값이 동일한 역할은 "미authoring" 로 간주하며,
 * 이 집합이 허용목록(정당한 우연 일치만 등재)을 벗어나면 실패한다.
 */
class ColorShapeAuthoringGuardTest {

    // 정당한 baseline 우연 일치로 허용되는 역할. 전 역할 명시 authoring 이 목표이므로 최소로 유지한다.
    // scrim: 모달/다이얼로그 딤 오버레이는 브랜드 색상과 무관한 범용 값이며, M3 baseline 과
    // 동일하게 불투명 검정(#000000)이 정당한 authoring 값이다(authoring 누락이 아님).
    // onError(Light): 에러 색 위 텍스트로 의도한 순백(#FFFFFF)이며, M3 baseline Light onError
    // 와의 일치는 정당한 우연이다(authoring 누락이 아님).
    private val allowedLightBaselineMatches = setOf("scrim", "onError")
    private val allowedDarkBaselineMatches = setOf("scrim")
    private val allowedShapeBaselineMatches = emptySet<String>()

    @Test
    fun `LightColorScheme 는 모든 M3 역할을 baseline 과 다르게 authoring 한다`() {
        val matches = colorRolesMatchingBaseline(LightColorScheme, lightColorScheme())
        assertThat(matches).isEqualTo(allowedLightBaselineMatches)
    }

    @Test
    fun `DarkColorScheme 는 모든 M3 역할을 baseline 과 다르게 authoring 한다`() {
        val matches = colorRolesMatchingBaseline(DarkColorScheme, darkColorScheme())
        assertThat(matches).isEqualTo(allowedDarkBaselineMatches)
    }

    @Test
    fun `DocunoteShapes 는 모든 corner 역할을 baseline 과 다르게 authoring 한다`() {
        val matches = shapeRolesMatchingBaseline(DocunoteShapes, Shapes())
        assertThat(matches).isEqualTo(allowedShapeBaselineMatches)
    }

    /**
     * `ColorScheme` 의 `Color` 타입 프로퍼티를 전수 반사 열거해, [actual] 과 [baseline] 사이에
     * 값이 동일한 역할 이름 집합을 반환한다.
     */
    private fun colorRolesMatchingBaseline(actual: ColorScheme, baseline: ColorScheme): Set<String> {
        val colorRoles = ColorScheme::class.memberProperties
            .filter { it.returnType.classifier == Color::class }
        check(colorRoles.isNotEmpty()) { "ColorScheme 에서 Color 타입 역할 프로퍼티를 찾지 못했다 (반사 열거 실패)" }
        return colorRoles
            .filter { role -> role.getter.call(actual) == role.getter.call(baseline) }
            .map { it.name }
            .toSet()
    }

    /**
     * `Shapes` 의 `CornerBasedShape` 타입 프로퍼티를 전수 반사 열거해, [actual] 과 [baseline] 사이에
     * 값이 동일한 역할 이름 집합을 반환한다.
     */
    private fun shapeRolesMatchingBaseline(actual: Shapes, baseline: Shapes): Set<String> {
        val shapeRoles = Shapes::class.memberProperties
            .filter { it.returnType.classifier == CornerBasedShape::class }
        check(shapeRoles.isNotEmpty()) { "Shapes 에서 CornerBasedShape 타입 역할 프로퍼티를 찾지 못했다 (반사 열거 실패)" }
        return shapeRoles
            .filter { role -> role.getter.call(actual) == role.getter.call(baseline) }
            .map { it.name }
            .toSet()
    }
}
