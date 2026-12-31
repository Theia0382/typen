package com.starpiece.typen.core.document.formula

import java.security.MessageDigest

/**
 * 수식 엔진에 등록하는 폰트의 정체 — 저장된 조판 결과가 지금 폰트로 만든 것인지 가르는 기준.
 *
 * [fontDigest] 는 조판 결과의 [FormulaLayoutKey.fontDigest] 와 같은 정의다(등록 순서대로 이은 폰트 바이트의 SHA-256 —
 * [sha256Hex]). 앱이 번들 폰트 파일을 바꾸면 값이 바뀌고, 그 폰트로 만든 저장 결과는 무효가 된다(ADR-0280).
 */
interface FormulaFontIdentity {
    val fontDigest: String

    companion object {
        /**
         * 바이트열들을 이어 SHA-256 소문자 16 진으로 — 조판 결과의 무효 판정 키([FormulaLayoutKey])에 실리는 폰트 digest 와
         * 소스 digest([com.starpiece.typen.core.document.model.FormulaPiece.sourceDigest])의 유일한 계산. 조판 어댑터가 키를 채울 때와
         * 저장된 결과가 지금 수식과 맞는지 가를 때 같은 함수를 쓴다 — 산식이 둘이면 유효한 결과가 무효로 읽혀 다시 조판된다.
         */
        fun sha256Hex(vararg parts: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256")
            parts.forEach { digest.update(it) }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
