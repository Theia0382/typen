package com.starpiece.docunote.domain.document.model

import kotlinx.serialization.Serializable

/**
 * Run — [Paragraph] 안의 텍스트 조각 (text + format).
 *
 * Page-First Domain Model v2 (DOCUNOTE-144 / DOCUNOTE-150) 의 leaf entity 입니다. 동일한
 * [TextFormat] 을 공유하는 텍스트 조각을 표현합니다. v2 에서는 [Paragraph] 가 sealed
 * `ParagraphElement` 분기를 사용하지 않고 `runs: List<Run>` 을 직접 보유하므로 (D5),
 * Run 은 sealed interface 의 자식이 아닌 독립 클래스로 재정의되었습니다.
 *
 * # v1 → v2 변경 요약
 *
 * | 항목 | v1 | v2 |
 * |------|----|----|
 * | 부모 인터페이스 | `Run : ParagraphElement` (sealed 자식) | **분기 없음** — 독립 클래스 |
 * | id 타입 | `String` | [RunId] (typed value class) |
 * | text mutability | `var text: String` | `val text: String` (UDQ-4 — immutable) |
 * | format mutability | `var format: TextFormat` | `val format: TextFormat` (UDQ-4 — immutable) |
 * | 양방향 참조 | `@Transient parentParagraph: Paragraph?` | **폐기** |
 * | mutator API | `insertText / deleteText / split / canMergeWith / mergeWith` | **폐기** (호출처 144-F 가 immutable copy 패턴으로 흡수) |
 * | validate() | `validate(): Boolean` (`override`) | **폐기** (sealed 분기 없음 → 폐기) |
 *
 * # 결정 매트릭스 반영
 *
 * - **D5** (sealed 분기 없음): `: ParagraphElement` 구현이 폐기되었습니다. [ParagraphElement]
 *   sealed interface 자체의 폐기는 Stage 8 영역이며, 본 Stage 는 Run 의 구현만 제거합니다.
 * - **UDQ-4** (옵션 A — val immutable): spec v0.2 §3.8 일치. `text` / `format` 모두 `val`.
 *   호출처 (TextEditorEngineImpl 의 insertText / deleteText / 서식 변경) 는 immutable copy
 *   패턴으로 후속 이슈 (144-F) 가 흡수합니다.
 * - **UDQ-5** (옵션 A — mixed): Run 은 invariant 가 약한 leaf 이지만 spec 이 `class` 로
 *   정의하므로 `class` 채택. `data class` 의 자동 `copy()` 가 invariant 우회 위험을 만들지
 *   않으므로 큰 영향은 없으나 spec 일치 우선.
 *
 * # invariant
 *
 * - **I-R1 / I-R2** (Run 시그니처 검증): 단일 인스턴스 시점 자연 만족 — 별도 init 코드
 *   불필요. 빈 [text] (`""`) 는 편집 중 임시 상태로 허용됩니다 (v1 동일 정책).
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
 * @property text 텍스트 내용 (immutable, 빈 문자열 허용)
 * @property format 텍스트 서식 ([TextFormat], immutable)
 *
 * @see Paragraph
 * @see TextFormat
 * @see RunId
 * @see <a href="/Docs/Specs/domain-model/docunote-domain-model-spec-v0.4">Domain Model spec v0.4 §3.8 / §5.7</a>
 */
@Serializable
class Run(
    val id: RunId,
    val text: String,
    val format: TextFormat
)
