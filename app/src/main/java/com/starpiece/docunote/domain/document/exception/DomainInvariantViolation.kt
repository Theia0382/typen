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

/**
 * 이 [Throwable] 자신 또는 cause 사슬 안의 [DomainInvariantViolation] 의 invariant ID.
 *
 * atomic transaction 실패 예외 (`PromotionFailureException` / `DeletePageFailureException` 등,
 * [com.starpiece.docunote.domain.layout.exception] / [com.starpiece.docunote.domain.editor])
 * 는 근본 원인이 [DomainInvariantViolation] 인 경우와 아닌 경우(staged build 등 비-invariant
 * 원인) 를 모두 cause 로 보존한다. 본 확장은 그 cause 사슬을 self 부터 순회하며 첫
 * [DomainInvariantViolation] 을 찾아 그 [DomainInvariantViolation.invariantId] 를 반환한다 —
 * 예외가 한 단계만 감싸는 경우(예: `PromotionFailureException(cause = DomainInvariantViolation)`)
 * 뿐 아니라, 다른 atomic transaction 예외를 다시 감싸는 경우(예:
 * `DeletePageFailureException(cause = PromotionFailureException(cause = DomainInvariantViolation))`)
 * 도 동일하게 지원한다.
 *
 * cause 사슬 어디에도 [DomainInvariantViolation] 이 없으면 (예: staged build 중 발생한
 * [IllegalStateException] 등 비-invariant 원인) `null` — 소비자가 fallback 문면을 붙인다.
 */
val Throwable.invariantIdOrNull: String?
    get() = generateSequence(this) { it.cause }
        .filterIsInstance<DomainInvariantViolation>()
        .firstOrNull()
        ?.invariantId
