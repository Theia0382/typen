package com.starpiece.typen.core.document.formula

import java.security.MessageDigest

/**
 * 수식 조판의 digest — 조판 결과의 무효 판정 키([FormulaLayoutKey])에 실리는 소스 · 폰트 digest 의 유일한 계산.
 *
 * 조판 어댑터가 키를 채울 때와 저장된 결과가 지금 수식과 맞는지 가를 때 같은 함수를 쓴다 — 산식이 둘이면 유효한 결과가
 * 무효로 읽혀 다시 조판된다.
 */
object FormulaDigests {

    /** 바이트열들을 이어 SHA-256 소문자 16 진으로. */
    fun sha256Hex(vararg parts: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        parts.forEach { digest.update(it) }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** 수식 소스의 digest — UTF-8 바이트의 SHA-256([FormulaLayoutKey.sourceDigest]). */
    fun sourceDigest(source: String): String = sha256Hex(source.toByteArray(Charsets.UTF_8))
}
