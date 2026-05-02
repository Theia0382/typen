package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import kotlinx.serialization.Serializable

/**
 * EphemeralPage viewport 범위 — 부모 [PermanentPage.flow] 의 [TextFlow.paragraphs] 안에서
 * `[startParaIndex, endParaIndex)` 범위를 viewport 처럼 가리킵니다.
 *
 * Page-First Domain Model v2 의 paragraph slice 표현입니다. [EphemeralPage] 는 자체적으로
 * paragraph 컬렉션을 보유하지 않고, 부모 [PermanentPage] 의 [TextFlow] 를 share 한 뒤
 * 본 [FlowRange] 가 가리키는 슬라이스만 노출합니다.
 *
 * # 결정 매트릭스 반영
 *
 * - **UDQ-5** (data class vs class 일관 정책, 옵션 A — mixed): FlowRange 는 value-typed
 *   leaf 영역 (start / end 두 Int 필드) 로 `data class` 로 정의됩니다 (spec v0.2 §3.6 일치).
 *   `equals` / `hashCode` 자동 가치 (페이지 페이지화 알고리즘 비교) 가 큽니다.
 *
 * # invariant
 *
 * - **I-EP3** (`startParaIndex <= endParaIndex`): primary constructor 의 `init` 블록에서
 *   검증, 위반 시 [DomainInvariantViolation] (`invariantId = "I-EP3"`) throw.
 *   `start == end` 빈 범위는 허용됩니다 (paragraph 0 개 viewport).
 *
 * # 약속 / 운영 의미
 *
 * - 인덱스는 0-based, 부모 [TextFlow.paragraphs] 의 인덱스 공간 그대로.
 * - 상한 검증 (`endParaIndex <= flow.paragraphs.size`) 은 본 클래스 단독으로 불가합니다 —
 *   후속 Stage 7 의 `DomainValidator` 가 Document level 에서 검증합니다 (spec §5.6 I-EP1).
 * - `data class` 의 `copy()` 는 다시 [init] 을 거치므로 (Kotlin 표준 동작), I-EP3 우회 위험은
 *   없습니다.
 *
 * @property startParaIndex 시작 paragraph 인덱스 (inclusive, 0-based)
 * @property endParaIndex 종료 paragraph 인덱스 (exclusive, 0-based)
 *
 * @see EphemeralPage
 * @see PermanentPage
 * @see TextFlow
 * @see <a href="/Docs/Specs/domain-model/docunote-domain-model-spec-v0.2">Domain Model spec v0.2 §3.6 / §5.6</a>
 */
@Serializable
data class FlowRange(
    val startParaIndex: Int,
    val endParaIndex: Int
) {

    init {
        // I-EP3: startParaIndex <= endParaIndex (start == end 빈 범위 허용)
        if (startParaIndex > endParaIndex) {
            throw DomainInvariantViolation(
                message = "FlowRange requires startParaIndex <= endParaIndex " +
                        "(got start=$startParaIndex, end=$endParaIndex)",
                invariantId = "I-EP3"
            )
        }
    }
}
