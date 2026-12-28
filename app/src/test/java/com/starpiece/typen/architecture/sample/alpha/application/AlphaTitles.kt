package com.starpiece.typen.architecture.sample.alpha.application

import com.starpiece.typen.architecture.sample.alpha.domain.double
import com.starpiece.typen.architecture.sample.doc.NoteSession
import com.starpiece.typen.architecture.sample.doc.model.NoteId

/** 엔티티의 ID 만 주고받는다 — 위반이 아니다. KDoc 만 [double] 을 가리키는 import 도 최상위 함수 규칙의 위반이 아니다. */
class AlphaTitles(private val session: NoteSession) {
    fun title(id: NoteId): String = session.title(id)
}
