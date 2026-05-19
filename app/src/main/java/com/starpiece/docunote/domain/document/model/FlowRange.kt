package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import kotlinx.serialization.Serializable

/**
 * EphemeralPage viewport 범위 — 부모 [PermanentPage.flow] 의 [TextFlow.paragraphs] 안에서
 * char-level `[(startParaIndex, startCharInPara), (endParaIndex, endCharInPara))` 범위를
 * viewport 처럼 가리킵니다.
 *
 * Page-First Domain Model v0.4 의 char-level slice 표현입니다 (spec v0.4 §3.6). [EphemeralPage]
 * 는 자체적으로 paragraph 컬렉션을 보유하지 않고, 부모 [PermanentPage] 의 [TextFlow] 를 share
 * 한 뒤 본 [FlowRange] 가 가리키는 char-level 슬라이스만 노출합니다.
 *
 * v0.3 의 paragraph-only 시그니처 (`startParaIndex` / `endParaIndex` 두 필드) 와 달리 v0.4 는
 * paragraph 인덱스 + paragraph 안 char offset 의 두 차원으로 viewport 를 표현합니다. 이는
 * **paragraph 한 개가 단일 페이지 안에 들어가지 않는 경우** 를 표현하기 위한 확장으로,
 * 한 paragraph 의 일부만 EphemeralPage 가 viewport 로 표시할 수 있게 합니다 (LayoutEngine
 * spec v0.3 §3.4).
 *
 * # 4 필드 의미
 *
 * | 필드 | 의미 |
 * |------|------|
 * | [startParaIndex] | 시작 paragraph 인덱스 (inclusive, 0-based) |
 * | [startCharInPara] | 시작 paragraph 안 char offset (inclusive, 0-based). 부모 paragraph 의 textLength (`runs.sumOf { it.text.length }`) 안 |
 * | [endParaIndex] | 종료 paragraph 인덱스 |
 * | [endCharInPara] | 종료 paragraph 안 char offset (**exclusive**, 사전적 비교 기준) |
 *
 * 비교는 **사전적 (lexicographic)** 입니다 — `(startParaIndex, startCharInPara)` 를
 * `(endParaIndex, endCharInPara)` 와 tuple 로 비교합니다. 즉:
 *
 * - `startParaIndex < endParaIndex` 이면 `startCharInPara` / `endCharInPara` 무관하게 valid
 * - `startParaIndex == endParaIndex` 이면 `startCharInPara <= endCharInPara` 필수
 * - `startParaIndex > endParaIndex` 이면 항상 invalid (I-EP3 위반)
 *
 * # 정상 케이스 (paragraph 가 단일 페이지 안에 fit)
 *
 * `flowRange` 가 paragraph 경계로 자연 정렬됩니다:
 *
 * - `startCharInPara == 0` (시작 paragraph 의 처음부터)
 * - 종료는 두 가지 형태 중 하나:
 *   - `endParaIndex == paragraphs.size`, `endCharInPara == 0` (TextFlow 끝까지)
 *   - `endParaIndex == 다음 paragraph 의 시작 인덱스`, `endCharInPara == 0` (다음 paragraph 직전까지)
 *
 * # paragraph 한 페이지 초과 케이스
 *
 * 한 paragraph 가 단일 페이지 안에 들어가지 않을 때, EphemeralPage 가 paragraph 의 char range
 * 단위로 viewport 를 표시합니다. `startCharInPara` / `endCharInPara` 가 0 이 아닌 값으로
 * paragraph 안 줄 분할 위치를 가리킵니다. 격상 (Promotion) 시점에 LayoutEngine 이 paragraph
 * 자체를 두 paragraph 로 split 하여 char range 가 paragraph 경계로 재정렬됩니다 (LayoutEngine
 * spec v0.3 §6).
 *
 * # 결정 매트릭스 반영
 *
 * - **UDQ-5** (data class vs class 일관 정책, 옵션 A — mixed): FlowRange 는 value-typed leaf
 *   영역 (4 Int 필드) 으로 `data class` 로 정의됩니다 (spec v0.4 §3.6 일치). `equals` /
 *   `hashCode` 자동 가치 (페이지 페이지화 알고리즘 비교) 가 큽니다.
 *
 * # invariant
 *
 * - **I-EP3** (`(startParaIndex, startCharInPara) <= (endParaIndex, endCharInPara)` 사전적
 *   비교): primary constructor 의 `init` 블록에서 검증, 위반 시 [DomainInvariantViolation]
 *   (`invariantId = "I-EP3"`) throw. 빈 범위 (tuple 동등) 는 허용됩니다 (자동 소멸 트리거 —
 *   spec v0.4 §4.4).
 * - **non-negative** (I-EP3 일부): 4 필드 모두 `>= 0`. 음수 입력 시 [DomainInvariantViolation]
 *   (`invariantId = "I-EP3"`) throw. char offset 의 자연 정의역 (paragraph 안 위치) 위반 방지.
 *
 * # 약속 / 운영 의미
 *
 * - 인덱스 / offset 모두 0-based.
 * - `endCharInPara` 는 **exclusive** — 사전적 비교에서 `< endCharInPara` 가 자연 의미. paragraph
 *   인 textLength 와의 등호 (`endCharInPara == textLength`) 는 paragraph 끝 직후 (다음
 *   paragraph 직전) 위치를 가리킵니다.
 * - 상한 검증 (`endParaIndex <= flow.paragraphs.size`, `endCharInPara <=
 *   flow.paragraphs[endParaIndex].textLength`) 은 본 클래스 단독으로 불가합니다 — 부모 reference
 *   가 있어야 가능 → `DocumentValidator` 가 Document level 에서 검증합니다 (spec §5.4 I-EP4).
 * - `data class` 의 `copy()` 는 다시 [init] 을 거치므로 (Kotlin 표준 동작), I-EP3 우회 위험은
 *   없습니다.
 *
 * @property startParaIndex 시작 paragraph 인덱스 (inclusive, 0-based, `>= 0`)
 * @property startCharInPara 시작 paragraph 안 char offset (inclusive, 0-based, `>= 0`)
 * @property endParaIndex 종료 paragraph 인덱스 (exclusive 의미는 `endCharInPara` 와의 tuple)
 * @property endCharInPara 종료 paragraph 안 char offset (exclusive, 0-based, `>= 0`)
 *
 * @see EphemeralPage
 * @see PermanentPage
 * @see TextFlow
 * @see <a href="/Docs/Specs/domain-model/docunote-domain-model-spec-v0.4">Domain Model spec v0.4 §3.6 / §5.4</a>
 */
@Serializable
data class FlowRange(
    val startParaIndex: Int,
    val startCharInPara: Int,
    val endParaIndex: Int,
    val endCharInPara: Int    // exclusive (사전적 비교 기준)
) {

    init {
        // I-EP3 (non-negative): 4 필드 모두 >= 0
        if (startParaIndex < 0 || startCharInPara < 0 ||
            endParaIndex < 0 || endCharInPara < 0
        ) {
            throw DomainInvariantViolation(
                message = "FlowRange requires all fields >= 0 " +
                        "(got start=($startParaIndex, $startCharInPara), " +
                        "end=($endParaIndex, $endCharInPara))",
                invariantId = "I-EP3"
            )
        }

        // I-EP3: (startParaIndex, startCharInPara) <= (endParaIndex, endCharInPara) 사전적 비교
        // (start == end 빈 범위 허용 — Auto-Disposal 트리거)
        if (compareLexicographic(
                startParaIndex, startCharInPara,
                endParaIndex, endCharInPara
            ) > 0
        ) {
            throw DomainInvariantViolation(
                message = "FlowRange requires (startParaIndex, startCharInPara) <= " +
                        "(endParaIndex, endCharInPara) " +
                        "(got start=($startParaIndex, $startCharInPara), " +
                        "end=($endParaIndex, $endCharInPara))",
                invariantId = "I-EP3"
            )
        }
    }

    /**
     * `(aPara, aChar)` tuple 과 `(bPara, bChar)` tuple 의 사전적 비교.
     *
     * - 음수: `(aPara, aChar) < (bPara, bChar)`
     * - 0: 동등
     * - 양수: `(aPara, aChar) > (bPara, bChar)`
     */
    private fun compareLexicographic(
        aPara: Int, aChar: Int,
        bPara: Int, bChar: Int
    ): Int {
        if (aPara != bPara) return aPara.compareTo(bPara)
        return aChar.compareTo(bChar)
    }
}
