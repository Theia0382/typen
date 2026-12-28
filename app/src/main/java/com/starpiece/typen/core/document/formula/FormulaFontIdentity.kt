package com.starpiece.typen.core.document.formula

/**
 * 수식 엔진에 등록하는 폰트의 정체 — 저장된 조판 결과가 지금 폰트로 만든 것인지 가르는 기준.
 *
 * [fontDigest] 는 조판 결과의 [FormulaLayoutKey.fontDigest] 와 같은 정의다(등록 순서대로 이은 폰트 바이트의 SHA-256 —
 * [FormulaDigests.sha256Hex]). 앱이 번들 폰트 파일을 바꾸면 값이 바뀌고, 그 폰트로 만든 저장 결과는 무효가 된다(ADR-0280).
 */
interface FormulaFontIdentity {
    val fontDigest: String
}
