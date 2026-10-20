package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.TextFormat

/**
 * [com.starpiece.docunote.domain.document.model.TextFormat] 의 partial diff — nullable field 만
 * 변경 적용.
 *
 * **사용 예**:
 * - `TextFormatPatch(bold = true)` → bold 만 true 로 변경, 나머지 field 는 보존.
 * - `TextFormatPatch(fontSize = 24, color = 0xFFFF0000.toInt())` → fontSize 와 color 만 변경.
 * - 모든 field 가 null 이면 no-op 패치 (의미 없는 변경).
 *
 * **적용 정책** — Editor spec §4.3.1:
 * - selection 안의 Run 들에 charOffset 위치에서 split / merge 적용.
 * - 인접 Run 의 format 이 정확히 동일하면 텍스트 concat + 단일 Run 으로 병합.
 * - patch 의 nullable field 만 변경되며, null field 는 기존 값 보존.
 *
 * **fontSize 단위**: Half-points (220 = 11pt). [com.starpiece.docunote.domain.document.model.TextFormat.fontSize]
 * 와 동일한 단위입니다.
 *
 * **color 형식**: ARGB Int (예: `0xFF000000.toInt()` = 검정).
 * [com.starpiece.docunote.domain.document.model.TextFormat.color] 와 동일한 형식입니다.
 *
 * @property fontFamily 폰트 패밀리 변경. null 이면 기존 값 보존.
 * @property fontSize 폰트 크기 (half-points). null 이면 기존 값 보존.
 * @property bold 굵게 토글. null 이면 기존 값 보존.
 * @property italic 기울임 토글. null 이면 기존 값 보존.
 * @property underline 밑줄 토글. null 이면 기존 값 보존.
 * @property strikethrough 취소선 토글. null 이면 기존 값 보존.
 * @property color ARGB 색상. null 이면 기존 값 보존.
 *
 * @see EditorCommand.ApplyTextFormat
 * @see <a href="/Specs/editor/docunote-editor-spec">Editor spec §4.3.2</a>
 */
data class TextFormatPatch(
    val fontFamily: FontFamily? = null,
    val fontSize: Int? = null,
    val bold: Boolean? = null,
    val italic: Boolean? = null,
    val underline: Boolean? = null,
    val strikethrough: Boolean? = null,
    val color: Int? = null
) {

    /**
     * [base] [TextFormat] 에 본 patch 를 적용한 새 [TextFormat] 반환.
     *
     * null 인 field 는 [base] 의 값을 보존하고, non-null field 만 교체합니다.
     *
     * **공통 유틸리티 — DRY 추출**:
     * EditorEngineImpl, EditorViewModel, EditorScreen 등 여러 레이어에서
     * 동일한 "patch 적용" 로직이 필요하므로 [TextFormatPatch] 의 인스턴스 메서드로
     * 추출하여 단일 진실 공급원을 유지합니다.
     *
     * @param base 패치 적용 대상 [TextFormat].
     * @return [base] 에 본 patch 의 non-null field 를 overlay 한 새 [TextFormat].
     */
    fun applyTo(base: TextFormat): TextFormat = base.copy(
        fontFamily = fontFamily ?: base.fontFamily,
        fontSize = fontSize ?: base.fontSize,
        bold = bold ?: base.bold,
        italic = italic ?: base.italic,
        underline = underline ?: base.underline,
        strikethrough = strikethrough ?: base.strikethrough,
        color = color ?: base.color
    )

    /**
     * 수식 Run 서식 [base] 에 본 patch 를 적용한 새 [TextFormat] — 글자 크기 · 색만 바꾸고 나머지 필드는 [base] 그대로다.
     *
     * 수식에 쓰는 문자 서식은 글자 크기 · 색뿐이라(ADR-0281) 굵게 · 기울임 · 밑줄 · 취소선 · 글꼴 토글은 수식 자리를 건너뛴다.
     *
     * @param base 수식 Run 의 [TextFormat].
     * @return [base] 에 본 patch 의 `fontSize` · `color` 만 overlay 한 새 [TextFormat].
     */
    fun applyToFormula(base: TextFormat): TextFormat = base.copy(
        fontSize = fontSize ?: base.fontSize,
        color = color ?: base.color
    )
}
