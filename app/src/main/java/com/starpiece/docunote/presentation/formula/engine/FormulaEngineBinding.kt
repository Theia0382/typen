package com.starpiece.docunote.presentation.formula.engine

/**
 * 조판 어댑터가 엔진을 부르는 seam. 운영 구현은 [TypstNativeBinding] 하나이고, 테스트는 적재 실패 · 계산 지연 · 패닉
 * 레코드를 결정적으로 만드는 가짜를 넣는다.
 */
internal interface FormulaEngineBinding {

    /** 엔진을 쓸 수 있게 한다 — 여러 번 불러도 결과가 같다. */
    fun load(): Result<Unit>

    /** World 를 만든다. 실패하면 0. */
    fun create(mathFont: ByteArray, textFont: ByteArray): Long

    /** 수식 하나를 조판해 레코드 v1 을 돌려준다. [display] 는 [TypstNative.displayCode] 값이다. */
    fun typeset(handle: Long, source: String, display: Int, sizePt: Double): ByteArray

    /** World 를 해제한다. */
    fun destroy(handle: Long)

    /** 엔진 판. */
    fun engineVersion(): String
}

/** [TypstNative] 위임 — 운영 엔진. */
internal object TypstNativeBinding : FormulaEngineBinding {
    override fun load(): Result<Unit> = TypstNative.load()
    override fun create(mathFont: ByteArray, textFont: ByteArray): Long = TypstNative.nativeCreate(mathFont, textFont)
    override fun typeset(handle: Long, source: String, display: Int, sizePt: Double): ByteArray =
        TypstNative.nativeTypeset(handle, source, display, sizePt)
    override fun destroy(handle: Long) = TypstNative.nativeDestroy(handle)
    override fun engineVersion(): String = TypstNative.nativeEngineVersion()
}
