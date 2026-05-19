package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import kotlinx.serialization.Serializable

/**
 * 텍스트 흐름 (TextFlow) — Permanent-scoped 모델.
 *
 * Page-First Domain Model v2 (DOCUNOTE-144 / DOCUNOTE-150) 의 핵심 entity 입니다.
 * 한 [TextFlow] 인스턴스는 정확히 한 [PermanentPage] 가 소유 (own) 하며 (I-TF1, 인스턴스
 * identity 기반), 그 PermanentPage 와 0..n 개의 자식 [EphemeralPage] 들이 동일한
 * paragraph 시퀀스를 공유합니다. EphemeralPage 는 본 텍스트 흐름의 [paragraphs] 안에서
 * [FlowRange] 가 가리키는 viewport 만 노출합니다.
 *
 * # 결정 매트릭스 반영
 *
 * - **UDQ-5** (data class vs class 일관 정책, 옵션 A — mixed): TextFlow 는 invariant 가
 *   강한 entity 영역으로 `class` 로 정의됩니다 (spec v0.2 §3.5 일치). `data class` 의
 *   `copy()` 가 init 검증을 우회할 위험을 회피합니다.
 * - **D5** (sealed 분기 없음): TextFlow 의 paragraph 트리는 sealed `ParagraphElement` 분기
 *   대신 [Paragraph.runs] 직접 보유 패턴을 사용합니다 (Run 만 분기 없이 직접 사용).
 *
 * # invariant
 *
 * - **I-TF3** (`paragraphs` 안 [ParagraphId] 유일): primary constructor 의 `init` 블록에서
 *   검증, 위반 시 [DomainInvariantViolation] (`invariantId = "I-TF3"`) throw.
 * - **I-TF1** (TextFlow 단일 PermanentPage owned): instance identity 기반 invariant 으로,
 *   본 클래스 단독으로는 검증 불가합니다 — `DocumentValidator` 가 Document level 에서 검증합니다.
 * - **I-TF4** (각 [Paragraph] 인스턴스가 정확히 한 TextFlow 의 `paragraphs` 안에만 등장
 *   — IdentityHashMap 기반 객체 동일성): instance identity 기반 invariant 으로, 본 클래스
 *   단독으로는 검증 불가합니다 — `DocumentValidator` 가 Document level 에서 검증합니다
 *   (spec v0.4 §5.5).
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. 직렬화는 [kotlinx.serialization] 으로 수행되며,
 * `paragraphs` 가 그대로 직렬화됩니다 (sealed 분기 없음 — D5 결과).
 *
 * @property paragraphs TextFlow 의 paragraph 시퀀스 (자식 EphemeralPage 들이 공유). 빈 리스트 허용.
 *
 * @see PermanentPage
 * @see EphemeralPage
 * @see FlowRange
 * @see Paragraph
 * @see <a href="/Docs/Specs/domain-model/docunote-domain-model-spec-v0.4">Domain Model spec v0.4 §3.5 / §5.5</a>
 */
@Serializable
class TextFlow(
    val paragraphs: List<Paragraph>
) {

    init {
        // I-TF3: paragraphs 안 ParagraphId 유일
        val ids = paragraphs.map { it.id }
        val duplicates = ids.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        if (duplicates.isNotEmpty()) {
            throw DomainInvariantViolation(
                message = "TextFlow.paragraphs must have unique ParagraphIds " +
                        "(duplicates: ${duplicates.map { it.raw }})",
                invariantId = "I-TF3"
            )
        }
    }
}
