package com.starpiece.typen.architecture.sample.doc.model.domain

import com.starpiece.typen.architecture.sample.doc.model.Note

/** 하위 모듈 model 의 안쪽 — 형제 하위 모듈이 쓰면 루트 규칙의 위반이다. */
class NoteRules {
    fun isBlank(note: Note): Boolean = note.title.isBlank()
}
