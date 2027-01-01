package com.starpiece.typen.architecture.fixture

import com.starpiece.typen.document.Emu
import kotlinx.serialization.Serializable

// 감싸기 검사(LengthBoxing)의 대조 견본 — 감싸는 자리와 감싸지 않는 자리를 하나씩 둔다.

/** 직렬화기가 값 타입 필드를 감싼다 — 검사는 이 감싸기를 보지 않는다. */
@Serializable
data class SerializedLength(val length: Emu)

class BoxingSamples {

    /** 감싸지 않는다 — nullable 이 아닌 값 타입 인자 · 반환. */
    fun plain(length: Emu): Emu = length + Emu(1)

    /** 감싼다 — 제네릭 자리에 값 타입. */
    fun generic(): List<Emu> = listOf(Emu(1))

    /** 감싼다 — nullable 자리에 값 타입을 넘긴다. */
    fun passNullable(): Long = nullable(Emu(2))

    private fun nullable(length: Emu?): Long = length?.value ?: 0L
}
