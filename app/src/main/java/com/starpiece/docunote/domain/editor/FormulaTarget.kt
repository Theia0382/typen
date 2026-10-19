package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.ParagraphId

/**
 * 문서 안 수식 한 자리 — 수식이 든 문단과 그 수식 글자의 문단 안 offset.
 *
 * 수식 편집 패널이 고칠 수식을 가리키는 주소다 — [EditorCommand.ReplaceFormula] · [EditorCommand.RemoveFormula] 와 같은 주소
 * 체계(문단 id · offset)다.
 *
 * @property paragraphId 수식이 든 문단
 * @property charOffset 수식 글자의 문단 안 offset
 */
data class FormulaTarget(val paragraphId: ParagraphId, val charOffset: Int)
