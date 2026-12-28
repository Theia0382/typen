package com.starpiece.typen.architecture.sample.doc

import com.starpiece.typen.architecture.sample.doc.model.Note

/** doc 의 루트 인터페이스이지만 엔티티를 돌려준다 — 루트 내용 규칙의 위반이다. */
interface NoteSource {
    fun load(): Note
}
