package com.starpiece.typen.document.storage.adapter.typen.serializer.typen

import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenDocumentSerializer.Companion.toLowerHex
import java.security.MessageDigest

/**
 * `.typen` manifest 의 항목 체크섬 — SHA-256 을 [TypenFormat.CHECKSUM_ALGORITHM_PREFIX] + 소문자 hex 로 적는다.
 *
 * 쓰기(체크섬 산출)와 읽기(대조)가 모두 이 표기를 쓴다.
 */
internal class TypenChecksum {

    /** 체크섬을 누적할 새 다이제스트. */
    fun newDigest(): MessageDigest = MessageDigest.getInstance(ALGORITHM)

    /** [digest] 에 누적된 바이트의 체크섬 표기 — [digest] 는 재설정된다. */
    fun of(digest: MessageDigest): String = TypenFormat.CHECKSUM_ALGORITHM_PREFIX + digest.digest().toLowerHex()

    /** [bytes] 의 체크섬 표기. */
    fun of(bytes: ByteArray): String = of(newDigest().apply { update(bytes) })

    private companion object {
        const val ALGORITHM = "SHA-256"
    }
}
