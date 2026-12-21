package com.starpiece.typen.domain.editor.fixtures

import com.starpiece.typen.domain.document.model.Document
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.layout.TextGeometryQuery
import com.starpiece.typen.domain.layout.model.CaretPosition

/**
 * [cursor] 지점의 caret — 편집 엔진이 쥔 바로 그 엔진에 커서의 식별자(paragraphId · charOffset ·
 * affinity)로 묻는다. 화면이 caret 을 산출하는 경로와 같은 질의다.
 */
internal fun TextGeometryQuery.caretOf(document: Document, cursor: Cursor): CaretPosition? =
    resolveCaretPosition(document, cursor.paragraphId, cursor.charOffset, cursor.affinity)
