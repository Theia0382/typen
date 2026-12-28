package com.starpiece.typen.architecture.sample.alpha.application

import com.starpiece.typen.architecture.sample.doc.NoteSource

/** 엔티티를 import 없이 추론된 타입으로 쓴다 — 엔티티 규칙의 위반이다. doc 의 루트 인터페이스를 쓰는 것은 괜찮다. */
class AlphaReader(private val source: NoteSource) {
    fun titleLength(): Int = source.load().title.length
}
