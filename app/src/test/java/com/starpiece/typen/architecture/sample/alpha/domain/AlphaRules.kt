package com.starpiece.typen.architecture.sample.alpha.domain

import com.starpiece.typen.architecture.sample.beta.BetaKey
import com.starpiece.typen.architecture.sample.beta.BetaPort
import com.starpiece.typen.architecture.sample.beta.domain.BetaRecord
import com.starpiece.typen.architecture.sample.doc.layout.Measure
import com.starpiece.typen.architecture.sample.doc.model.NoteId

/**
 * 다른 모듈의 루트(BetaKey · BetaPort)와 루트로 갈 이름(NoteId)은 쓸 수 있다. 다른 모듈의 안쪽(BetaRecord)과 다른 모듈의
 * 하위 모듈(Measure)은 쓰지 못한다.
 */
class AlphaRules(private val key: BetaKey, private val port: BetaPort) {
    fun record(): BetaRecord = BetaRecord(port.value().raw)

    fun width(measure: Measure): Int = measure.width

    fun id(raw: String): NoteId = NoteId(raw + key.hashCode())
}
