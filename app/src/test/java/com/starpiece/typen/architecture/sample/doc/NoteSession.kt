package com.starpiece.typen.architecture.sample.doc

import com.starpiece.typen.architecture.sample.doc.model.NoteId

/** doc 의 루트 인터페이스 — 엔티티를 드러내지 않는다. */
interface NoteSession {
    fun title(id: NoteId): String
}
