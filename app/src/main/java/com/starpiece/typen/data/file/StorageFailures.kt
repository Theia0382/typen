package com.starpiece.typen.data.file

import android.system.ErrnoException
import android.system.OsConstants
import com.starpiece.typen.core.document.exception.DocumentException
import com.starpiece.typen.core.document.exception.IOException
import com.starpiece.typen.core.document.exception.InsufficientStorageException
import java.util.Collections
import java.util.IdentityHashMap

/** 원인 사슬을 따라가는 최대 깊이 — 순환 · 과도한 래핑에서도 판별이 끝나도록 한다. */
private const val MAX_CAUSE_DEPTH = 8

/** errno 원인이 없는 원소의 메시지에서 공간 부족을 알아보는 토큰. */
private val NO_SPACE_TOKENS = listOf("ENOSPC", "EDQUOT")

/**
 * 원자 쓰기의 쓰기 · 동기화 단계에서 난 표준 입출력 실패를 도메인 예외로 분류한다 — Data 계층
 * 쓰기 실패 분류의 SSoT (ADR-0190).
 *
 * 공간 부족([isNoSpaceLeft])이면 [InsufficientStorageException], 그 밖이면 도메인 [IOException] 이며,
 * 둘 다 [failure] 를 원인으로 보존한다. 여유 공간을 따로 조회하지 않는다 — 실제 쓰기 실패가
 * 공간 부족의 유일한 판별 근거다.
 *
 * @param path 쓰려던 목적지 경로 (개발자 진단용 메시지 — 사용자 문면은 예외 타입으로 만든다)
 * @param failure 쓰기 · 동기화 단계에서 잡힌 표준 입출력 예외
 */
internal fun classifyWriteFailure(path: String, failure: java.io.IOException): DocumentException =
    if (failure.isNoSpaceLeft()) {
        InsufficientStorageException("Not enough storage space while writing: $path", failure)
    } else {
        IOException("Failed to write temporary file for: $path", failure)
    }

/**
 * 이 예외(또는 원인 사슬의 한 원소)가 저장 공간 부족을 뜻하는지 판별한다.
 *
 * 원인 사슬([causeChain])의 각 원소를:
 * - [ErrnoException] 이면 `errno` 로만 판정한다 — [OsConstants.ENOSPC] 또는 [OsConstants.EDQUOT].
 *   이 원소의 메시지는 errno 에서 파생된 문면이라 읽지 않는다.
 * - 그 밖의 원소는 메시지에 `ENOSPC` · `EDQUOT` 토큰이 있으면 공간 부족으로 본다. Android 의
 *   스트림 쓰기 실패는 `"write failed: ENOSPC (No space left on device)"` 형식 메시지를 싣고,
 *   동기화 실패(`SyncFailedException`)가 errno 원인을 싣는지는 보장되지 않아 토큰이 보조 판별이다.
 *
 * 어느 원소도 해당하지 않으면 `false` — 호출자는 도메인 입출력 실패로 분류한다.
 */
internal fun Throwable.isNoSpaceLeft(): Boolean = causeChain().any { element ->
    if (element is ErrnoException) {
        element.errno == OsConstants.ENOSPC || element.errno == OsConstants.EDQUOT
    } else {
        val message = element.message
        message != null && NO_SPACE_TOKENS.any { message.contains(it) }
    }
}

/**
 * 이 예외부터 원인 사슬을 최대 [MAX_CAUSE_DEPTH] 원소까지, 같은 인스턴스를 두 번 지나지 않게 모은다 — Data 계층 원인 사슬
 * 순회의 SSoT.
 */
internal fun Throwable.causeChain(): List<Throwable> {
    val visited = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
    val chain = ArrayList<Throwable>()
    var current: Throwable? = this
    while (current != null && visited.size < MAX_CAUSE_DEPTH && visited.add(current)) {
        chain += current
        current = current.cause
    }
    return chain
}
