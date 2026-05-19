package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.TextAlignment

/**
 * [com.starpiece.docunote.domain.document.model.ParagraphFormat] 의 partial diff — nullable
 * field 만 변경 적용.
 *
 * **사용 예**:
 * - `ParagraphFormatPatch(alignment = TextAlignment.CENTER)` → 정렬만 변경.
 * - `ParagraphFormatPatch(lineSpacing = 1.5f)` → 줄 간격만 변경.
 * - 모든 field 가 null 이면 no-op 패치.
 *
 * **적용 정책** — Editor spec v0.3 §4.5:
 * - cursor 또는 selection 의 owner paragraph 들에 paragraph 단위로 paragraph.format 만 교체.
 * - Run 분할 / 병합은 발생하지 않음 (paragraph-level 속성이므로 Run 영향 0).
 * - patch 의 nullable field 만 변경되며, null field 는 기존 값 보존.
 *
 * **indent 단위**: EMU (English Metric Unit, 914,400 EMU = 1 inch).
 * [com.starpiece.docunote.domain.document.model.ParagraphFormat] 의 indent field 들과 동일한
 * 단위입니다. patch 시그니처는 의미 단위 long-safe (오버플로우 0) 를 위해 [Long] 으로 노출
 * 되며, 실제 적용 시 [Int] 로 narrow conversion 되어 ParagraphFormat 에 반영됩니다 (Domain
 * Model v2 의 indent field 가 Int 형식이며, 단일 paragraph indent 는 Int 안전 영역에 충분).
 *
 * **lineSpacing**: 배수 (1.0 = 100%, 1.5 = 150%).
 *
 * @property alignment 텍스트 정렬. null 이면 기존 값 보존.
 * @property leftIndent 왼쪽 들여쓰기 (EMU). null 이면 기존 값 보존.
 * @property rightIndent 오른쪽 들여쓰기 (EMU). null 이면 기존 값 보존.
 * @property firstLineIndent 첫 줄 들여쓰기 (EMU, 음수 = 내어쓰기). null 이면 기존 값 보존.
 * @property lineSpacing 줄 간격 배수. null 이면 기존 값 보존.
 *
 * @see EditorCommand.ApplyParagraphFormat
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec-v0.3">Editor spec v0.3 §4.5</a>
 */
data class ParagraphFormatPatch(
    val alignment: TextAlignment? = null,
    val leftIndent: Long? = null,
    val rightIndent: Long? = null,
    val firstLineIndent: Long? = null,
    val lineSpacing: Float? = null
)
