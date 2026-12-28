package com.starpiece.typen.architecture.sample.doc.layout.domain

import com.starpiece.typen.architecture.sample.doc.domain.NoteIndex
import com.starpiece.typen.architecture.sample.doc.layout.Measure
import com.starpiece.typen.architecture.sample.doc.model.Note
import com.starpiece.typen.architecture.sample.doc.model.NoteStyle
import com.starpiece.typen.architecture.sample.doc.model.domain.NoteRules

/**
 * 형제 하위 모듈의 엔티티(Note)와 루트(NoteStyle)는 쓸 수 있고, 형제의 안쪽(NoteRules)과 부모의 안쪽(NoteIndex)은 쓰지 못한다.
 */
class Layouter(private val rules: NoteRules, private val index: NoteIndex) {
    fun measure(note: Note, style: NoteStyle): Measure =
        Measure(if (rules.isBlank(note) || style == NoteStyle.BOLD) index.size() else note.title.length)
}
