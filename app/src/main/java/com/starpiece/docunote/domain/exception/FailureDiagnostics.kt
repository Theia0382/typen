package com.starpiece.docunote.domain.exception

import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import java.util.Collections
import java.util.IdentityHashMap

/** 진단 코드에 싣는 원인 사슬의 최대 원소 수. */
private const val MAX_DIAGNOSTIC_ELEMENTS = 4

/** 진단 코드 길이 상한 — 상세 표면 한 줄에 들어가는 길이. */
private const val MAX_DIAGNOSTIC_LENGTH = 120

private const val DIAGNOSTIC_SEPARATOR = " ← "

/**
 * 실패 원인의 진단 코드 — 상세 표면(저장 실패 상세 · 로드 실패 다이얼로그 · 복구 제안)에 분류 문면과 함께
 * 싣는 짧은 단서다(ADR-0189).
 *
 * 원인 사슬의 앞에서부터 최대 [MAX_DIAGNOSTIC_ELEMENTS] 원소를, 같은 인스턴스를 두 번 지나지 않게 따라가며
 * 각 원소를 [DomainInvariantViolation] 이면 그 불변식 ID, 아니면 클래스 단순 이름으로 바꿔 ` ← ` 로 잇는다
 * (예: `IOException ← ErrnoException`, `DeserializationException ← I-PP3`). 이름이 없는 익명 클래스는
 * 건너뛴다.
 *
 * **예외 메시지는 읽지 않는다** — 메시지에는 절대 경로 · 문서 ID 가 섞일 수 있으므로, 구조로 막아 사용자
 * 표면에 내부 식별자가 새지 않게 한다. 결과는 [MAX_DIAGNOSTIC_LENGTH] 자로 자른다.
 *
 * @return 진단 코드, 실을 원소가 하나도 없으면 `null`
 */
fun failureDiagnosticCode(cause: Throwable): String? {
    val visited = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
    val parts = mutableListOf<String>()
    var current: Throwable? = cause
    while (current != null && visited.size < MAX_DIAGNOSTIC_ELEMENTS && visited.add(current)) {
        val part = if (current is DomainInvariantViolation) current.invariantId else current::class.simpleName
        if (!part.isNullOrBlank()) parts += part
        current = current.cause
    }
    if (parts.isEmpty()) return null
    return parts.joinToString(DIAGNOSTIC_SEPARATOR).take(MAX_DIAGNOSTIC_LENGTH)
}
