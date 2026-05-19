package com.starpiece.docunote.domain.document.exception

/**
 * Domain Model invariant 위반을 표현하는 예외.
 *
 * Domain Model spec v0.2 §5 의 invariant (I-D2 / I-PP3 / I-EP1 / I-PE1 등) 가
 * 정적 검증 시점 또는 init 블록에서 위반되었을 때 throw 됩니다.
 *
 * [invariantId] 는 spec §5 의 invariant ID (예: `"I-D2"`, `"I-PP3"`, `"I-EP1"`, `"I-PE1"`) 를
 * 그대로 노출하여, 위반 원인을 호출자가 식별할 수 있도록 합니다. read-only.
 *
 * Domain Layer 순수성 원칙에 따라 [RuntimeException] 만 사용하며,
 * `android.*` / `androidx.*` 의존성을 가지지 않습니다.
 *
 * 사용 예시:
 * ```kotlin
 * if (overlays.isNotEmpty()) {
 *     throw DomainInvariantViolation(
 *         message = "EphemeralPage.overlays must be empty (got ${overlays.size})",
 *         invariantId = "I-EP1"
 *     )
 * }
 * ```
 *
 * @property invariantId Domain Model spec v0.2 §5 의 invariant ID
 * @see <a href="/Docs/Specs/domain-model/docunote-domain-model-spec-v0.2">Domain Model spec v0.2 §5</a>
 */
class DomainInvariantViolation(
    message: String,
    val invariantId: String
) : RuntimeException(message)
