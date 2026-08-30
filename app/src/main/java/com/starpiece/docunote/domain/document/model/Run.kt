package com.starpiece.docunote.domain.document.model

import kotlinx.serialization.Serializable

/**
 * Run — [Paragraph] 안의 텍스트 조각 (text + format).
 *
 * Page-First Domain Model 의 leaf entity 입니다. 동일한
 * [TextFormat] 을 공유하는 텍스트 조각을 표현합니다. 현재는 [Paragraph] 가 sealed
 * `ParagraphElement` 분기를 사용하지 않고 `runs: List<Run>` 을 직접 보유하므로,
 * Run 은 sealed interface 의 자식이 아닌 독립 클래스로 재정의되었습니다.
 *
 * # 설계
 *
 * - `: ParagraphElement` 구현이 없습니다 (sealed 분기 없음).
 * - spec v0.2 §3.8 일치. `text` / `format` 모두 `val` (immutable).
 *   호출처 (TextEditorEngineImpl 의 insertText / deleteText / 서식 변경) 는 immutable copy
 *   패턴으로 처리합니다.
 * - Run 은 invariant 가 약한 leaf 이지만 spec 이 `class` 로
 *   정의하므로 `class` 채택. `data class` 의 자동 `copy()` 가 invariant 우회 위험을 만들지
 *   않으므로 큰 영향은 없으나 spec 일치 우선.
 *
 * # invariant
 *
 * - **I-R1 / I-R2** (Run 시그니처 검증): 단일 인스턴스 시점 자연 만족 — 별도 init 코드
 *   불필요. 빈 [text] (`""`) 는 빈 [Paragraph] 의 문자 서식 carrier 로 허용됩니다 — 문단당
 *   최대 1 개이며, `.dnote` 에 그대로 실립니다. 비어있지 않은 문단에서는 차기 삽입 시 정리됩니다.
 * - **I-PA2** ([RunId] 유일성): [Paragraph] 의 init 블록에서 검증.
 * - **I-D8** ([RunId] Document 안 유일): 모든 [Paragraph.runs] 안 [RunId] 가 Document 차원에서
 *   유일해야 합니다 (spec v0.4 §5.1). 본 클래스 단독으로는 검증 불가 — `DocumentValidator`
 *   가 Document level 에서 검증합니다 (ParagraphId / PageId / ElementId 와 동일한
 *   Document-level 유일성 패턴, I-D6 / I-D7 과 일관).
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. `@Transient` 양방향 참조 폐기로 reflection 기반
 * `restoreParentReferences` 가 더 이상 필요하지 않습니다.
 *
 * @property id Run 식별자 ([RunId], Paragraph 안 유일 — I-PA2, Document 안 유일 — I-D8)
 * @property text 텍스트 내용 (immutable). 빈 문자열은 빈 [Paragraph] 의 문자 서식 carrier 를
 *   표현합니다 (문단당 최대 1 개).
 * @property format 텍스트 서식 ([TextFormat], immutable)
 *
 * @see Paragraph
 * @see TextFormat
 * @see RunId
 * @see <a href="/Docs/Specs/domain-model/docunote-domain-model-spec">Domain Model Spec §3.8 / §5.7</a>
 */
@Serializable
class Run(
    val id: RunId,
    val text: String,
    val format: TextFormat
)
