package com.starpiece.typen.document.model

import com.starpiece.typen.document.StrokeBody
import com.starpiece.typen.document.StrokeLod
import com.starpiece.typen.document.model.domain.body.ArrayStrokeLod
import com.starpiece.typen.document.model.domain.body.StrokeLodConstructor

/**
 * 획 LOD 를 만드는 자리 — 원본에서 만들거나([of]) 저장된 레코드에서 되살린다([restore]). 저장 계층은 이 인터페이스를 받아
 * 쓴다.
 */
interface StrokeLodFactory {

    /** [body] 의 LOD ([ArrayStrokeLod.of]). @throws IllegalArgumentException 상대 좌표가 `Int` 범위를 넘는 점이 있는 경우. */
    fun of(body: StrokeBody): StrokeLod

    /**
     * 저장된 레코드의 좌표 · 필압 단계로 LOD 를 되살린다. 배열의 소유권이 LOD 로 넘어간다 — 호출자는 넘긴 뒤 배열을 쓰지 않는다.
     *
     * @throws IllegalArgumentException 세 배열의 길이가 다른 경우.
     */
    fun restore(xs: IntArray, ys: IntArray, pressureSteps: ByteArray): StrokeLod

    companion object {
        /** 배열 LOD([ArrayStrokeLod])를 만드는 구현. */
        fun create(): StrokeLodFactory = ArrayStrokeLodFactory()
    }
}

@OptIn(StrokeLodConstructor::class)
private class ArrayStrokeLodFactory : StrokeLodFactory {
    override fun of(body: StrokeBody): StrokeLod = ArrayStrokeLod.of(body)
    override fun restore(xs: IntArray, ys: IntArray, pressureSteps: ByteArray): StrokeLod = ArrayStrokeLod(xs, ys, pressureSteps)
}
