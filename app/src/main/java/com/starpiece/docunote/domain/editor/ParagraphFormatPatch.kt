package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.TextAlignment

/**
 * [com.starpiece.docunote.domain.document.model.ParagraphFormat] 의 partial diff — nullable
 * field 만 변경 적용.
 *
 * **사용 예**:
 * - `ParagraphFormatPatch(alignment = TextAlignment.CENTER)` → 정렬만 변경.
 * - `ParagraphFormatPatch(lineSpacing = 1.5f)` → 줄 간격만 변경.
 * - `ParagraphFormatPatch(spaceBefore = 114_300L)` → 단락 앞 간격만 변경 (0.125 inch).
 * - 모든 field 가 null 이면 no-op 패치.
 *
 * **적용 정책** — Editor spec v0.3 §4.5:
 * - cursor 또는 selection 의 owner paragraph 들에 paragraph 단위로 paragraph.format 만 교체.
 * - Run 분할 / 병합은 발생하지 않음 (paragraph-level 속성이므로 Run 영향 0).
 * - patch 의 nullable field 만 변경되며, null field 는 기존 값 보존.
 *
 * **indent / spacing 단위**: EMU (English Metric Unit, 914,400 EMU = 1 inch).
 * [com.starpiece.docunote.domain.document.model.ParagraphFormat] 의 indent / spacing field 들과
 * 동일한 [Long] 타입.
 *
 * **lineSpacing**: 배수 (1.0 = 100%, 1.5 = 150%).
 *
 * @property alignment 텍스트 정렬. null 이면 기존 값 보존.
 * @property leftIndent 왼쪽 들여쓰기 (EMU). null 이면 기존 값 보존.
 * @property rightIndent 오른쪽 들여쓰기 (EMU). null 이면 기존 값 보존.
 * @property firstLineIndent 첫 줄 들여쓰기 (EMU, 음수 = 내어쓰기). null 이면 기존 값 보존.
 * @property lineSpacing 줄 간격 배수. null 이면 기존 값 보존.
 * @property spaceBefore 단락 앞 간격 (EMU, 0 이상). null 이면 기존 값 보존.
 * @property spaceAfter 단락 뒤 간격 (EMU, 0 이상). null 이면 기존 값 보존.
 *
 * @see EditorCommand.ApplyParagraphFormat
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec-v0.3">Editor spec v0.3 §4.5</a>
 */
data class ParagraphFormatPatch(
    val alignment: TextAlignment? = null,
    val leftIndent: Long? = null,
    val rightIndent: Long? = null,
    val firstLineIndent: Long? = null,
    val lineSpacing: Float? = null,
    val spaceBefore: Long? = null,
    val spaceAfter: Long? = null
)
