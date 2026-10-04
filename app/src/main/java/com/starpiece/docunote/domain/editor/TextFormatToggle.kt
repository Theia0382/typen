package com.starpiece.docunote.domain.editor

/**
 * HOME 탭의 켬/끔 서식 토글 4종 — 굵게 · 기울임 · 밑줄 · 취소선.
 *
 * 토글 하나는 [TextFormatPatch] 의 필드 **하나**에만 대응한다. 툴바가 토글을 누르면
 * [patch] 가 그 필드만 채운 패치를 만들고, 나머지 필드는 `null`(보존)로 남는다 — 선택 범위에
 * 섞인 다른 서식(글자 크기 · 색 · 다른 토글)을 덮어쓰지 않는다는 규칙을 타입으로 보장한다.
 * 토글을 누를 때 넘기는 값은 툴바에 보이는 켜짐 여부의 반대다(ADR-0187).
 *
 * editor Spec §11.4.1 · ui-assembly Spec §12.2.
 */
enum class TextFormatToggle {
    BOLD,
    ITALIC,
    UNDERLINE,
    STRIKETHROUGH;

    /**
     * 이 토글의 필드 하나만 [enabled] 로 채운 패치 — 나머지 필드는 `null` 이라 적용 대상의
     * 기존 값이 보존된다.
     *
     * @param enabled 적용할 켬/끔 값.
     * @return 이 토글 필드만 non-null 인 [TextFormatPatch].
     */
    fun patch(enabled: Boolean): TextFormatPatch = when (this) {
        BOLD -> TextFormatPatch(bold = enabled)
        ITALIC -> TextFormatPatch(italic = enabled)
        UNDERLINE -> TextFormatPatch(underline = enabled)
        STRIKETHROUGH -> TextFormatPatch(strikethrough = enabled)
    }
}
