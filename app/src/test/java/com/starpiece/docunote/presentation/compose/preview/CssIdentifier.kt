package com.starpiece.docunote.presentation.compose.preview

/**
 * camelCase 프로퍼티 이름을 kebab-case CSS 커스텀 프로퍼티 접미사로 변환합니다.
 *
 * 대문자 앞에 하이픈을 삽입한 뒤 전체를 소문자화합니다
 * (예: `onPrimary` → `on-primary`, `surfaceContainerHighest` → `surface-container-highest`).
 * CSS 변수 이름을 손으로 짓지 않고, 반사로 얻은 테마 프로퍼티 이름에서 기계적으로 1:1
 * 파생하기 위한 유틸리티입니다.
 */
fun String.toCssKebabCase(): String = buildString {
    for ((index, char) in this@toCssKebabCase.withIndex()) {
        if (char.isUpperCase()) {
            if (index != 0) append('-')
            append(char.lowercaseChar())
        } else {
            append(char)
        }
    }
}
