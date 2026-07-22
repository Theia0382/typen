package com.starpiece.docunote.presentation.compose.preview

/**
 * 반사로 얻은 단일 M3 색 역할 토큰.
 *
 * @property roleName [androidx.compose.material3.ColorScheme] 의 프로퍼티 이름 (예: `onPrimary`)
 * @property argbHex 8자리 ARGB 16진수 문자열 (예: `#FF1976D2`)
 */
data class ColorRoleToken(
    val roleName: String,
    val argbHex: String
) {
    /** [roleName] 에서 기계적으로 파생한 CSS 변수 접미사 (예: `on-primary`). */
    val cssVarSuffix: String get() = roleName.toCssKebabCase()

    /**
     * CSS `color` 값으로 유효한 6자리 `#RRGGBB` 표현.
     *
     * [argbHex] 는 알파를 앞에 두는 `#AARRGGBB` 순서(반사 원본 표현)이며, CSS 8자리 hex 는
     * 알파를 뒤에 두는 `#RRGGBBAA` 순서라 그대로 쓸 수 없다. Docunote 테마 역할은 전부
     * 완전 불투명(alpha=FF)이므로 알파를 생략한 6자리로 사상해 순서 혼동을 원천 차단한다.
     */
    val cssHex: String get() = "#" + argbHex.substring(3)
}

/**
 * 반사로 얻은 단일 M3 타이포그래피 스타일 토큰.
 *
 * @property styleName [androidx.compose.material3.Typography] 의 프로퍼티 이름 (예: `bodyLarge`)
 * @property sizePx `fontSize` 를 [DesignPreviewProfile] 배율로 사상한 px 값
 * @property lineHeightPx `lineHeight` 를 [DesignPreviewProfile] 배율로 사상한 px 값
 * @property trackingEm `letterSpacing` 을 `fontSize` 대비 비율로 사상한 em 값
 * @property weight `fontWeight` 수치 (100~900)
 * @property fontFamilyName 렌더에 사용할 폰트 패밀리 이름
 */
data class TypeStyleToken(
    val styleName: String,
    val sizePx: Double,
    val lineHeightPx: Double,
    val trackingEm: Double,
    val weight: Int,
    val fontFamilyName: String
) {
    /** [styleName] 에서 기계적으로 파생한 CSS 변수 접미사 (예: `body-large`). */
    val cssVarSuffix: String get() = styleName.toCssKebabCase()
}

/**
 * 반사로 얻은 단일 M3 corner(모양) 역할 토큰.
 *
 * @property roleName [androidx.compose.material3.Shapes] 의 프로퍼티 이름 (예: `extraSmall`)
 * @property px corner 반경을 [DesignPreviewProfile] 배율로 사상한 px 값
 */
data class CornerToken(
    val roleName: String,
    val px: Double
) {
    /** [roleName] 에서 기계적으로 파생한 CSS 변수 접미사 (예: `extra-small`). */
    val cssVarSuffix: String get() = roleName.toCssKebabCase()
}
