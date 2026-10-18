package com.starpiece.docunote.presentation.formula.engine

import com.starpiece.docunote.domain.formula.FormulaDisplay

/**
 * 수식 엔진 네이티브 라이브러리(`libdocunote_formula.so` — Rust 크레이트 `docunote-formula`)의 JNI 선언.
 *
 * `external` 함수는 Rust `src/jni.rs` 의 `Java_com_starpiece_docunote_presentation_formula_engine_TypstNative_*` 진입점과
 * 짝이다 — 이 객체의 패키지 · 이름 · 함수 이름을 바꾸면 그 진입점 이름도 함께 바꾼다. 진입점은 모두 Rust 패닉을 잡아 예외
 * 없이 돌려준다. World 핸들은 [nativeCreate] 를 부른 스레드에서만 쓴다.
 */
internal object TypstNative {

    /** 네이티브 라이브러리 이름 — `System.loadLibrary` 인자. */
    private const val LIBRARY = "docunote_formula"

    @Volatile
    private var loaded: Result<Unit>? = null

    /**
     * 라이브러리를 한 번 적재하고 그 결과를 기억한다. 적재하지 못하면(예: `arm64-v8a` 가 아닌 기기 — 라이브러리는 그 ABI 로만
     * 빌드된다) 원인을 담은 실패를 돌려준다.
     */
    @Synchronized
    fun load(): Result<Unit> = loaded ?: runCatching { System.loadLibrary(LIBRARY) }.also { loaded = it }

    /**
     * 엔진에 넘기는 표시 형식 정수 — Rust `wrap::Display::from_jni`(0 인라인 · 1 블록)와 짝인 유일한 대응.
     */
    fun displayCode(display: FormulaDisplay): Int = when (display) {
        FormulaDisplay.INLINE -> 0
        FormulaDisplay.BLOCK -> 1
    }

    /** 수식 폰트 · 본문 폰트 바이트로 World 를 만든다. 폰트를 읽지 못하면 0. */
    external fun nativeCreate(mathFont: ByteArray, textFont: ByteArray): Long

    /** 수식 하나를 조판해 레코드 v1 을 돌려준다(성공 · 소스 오류 · 엔진 패닉 모두 레코드 — 형식은 [FormulaRecordDecoder]). */
    external fun nativeTypeset(handle: Long, source: String, display: Int, sizePt: Double): ByteArray

    /** World 를 해제한다. 0 이면 아무것도 하지 않는다. */
    external fun nativeDestroy(handle: Long)

    /** 내장 엔진 판(`"typst 0.15.1"` 꼴). */
    external fun nativeEngineVersion(): String
}
