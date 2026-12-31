package com.starpiece.typen.files.adapter.local

import android.system.ErrnoException
import android.system.OsConstants
import com.starpiece.typen.files.FileOperationException
import com.starpiece.typen.files.StorageFailureClassifier
import java.util.Collections
import java.util.IdentityHashMap

/**
 * Android 의 저장 실패 판별 — 쓰기 실패 분류의 정본(ADR-0190).
 *
 * 공간 부족 판별은 원인 사슬([causeChain])의 각 원소를:
 * - [ErrnoException] 이면 `errno` 로만 판정한다 — [OsConstants.ENOSPC] 또는 [OsConstants.EDQUOT].
 *   이 원소의 메시지는 errno 에서 파생된 문면이라 읽지 않는다.
 * - 그 밖의 원소는 메시지에 `ENOSPC` · `EDQUOT` 토큰이 있으면 공간 부족으로 본다. Android 의
 *   스트림 쓰기 실패는 `"write failed: ENOSPC (No space left on device)"` 형식 메시지를 싣고,
 *   동기화 실패(`SyncFailedException`)가 errno 원인을 싣는지는 보장되지 않아 토큰이 보조 판별이다.
 *
 * 원인 사슬은 최대 [MAX_CAUSE_DEPTH] 원소까지, 같은 인스턴스를 두 번 지나지 않게 모은다 — 순환 · 과도한 래핑에서도 판별이
 * 끝난다.
 */
class AndroidStorageFailureClassifier : StorageFailureClassifier {

    override fun isNoSpaceLeft(failure: Throwable): Boolean = causeChain(failure).any { element ->
        if (element is ErrnoException) {
            element.errno == OsConstants.ENOSPC || element.errno == OsConstants.EDQUOT
        } else {
            val message = element.message
            message != null && NO_SPACE_TOKENS.any { message.contains(it) }
        }
    }

    override fun causeChain(failure: Throwable): List<Throwable> {
        val visited = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
        val chain = ArrayList<Throwable>()
        var current: Throwable? = failure
        while (current != null && visited.size < MAX_CAUSE_DEPTH && visited.add(current)) {
            chain += current
            current = current.cause
        }
        return chain
    }

    override fun classifyWrite(path: String, failure: java.io.IOException): FileOperationException =
        if (isNoSpaceLeft(failure)) {
            FileOperationException.NoSpace("Not enough storage space while writing: $path", failure)
        } else {
            FileOperationException.Failed("Failed to write temporary file for: $path", failure)
        }

    private companion object {
        /** 원인 사슬을 따라가는 최대 깊이 — 순환 · 과도한 래핑에서도 판별이 끝나도록 한다. */
        const val MAX_CAUSE_DEPTH = 8

        /** errno 원인이 없는 원소의 메시지에서 공간 부족을 알아보는 토큰. */
        val NO_SPACE_TOKENS = listOf("ENOSPC", "EDQUOT")
    }
}
