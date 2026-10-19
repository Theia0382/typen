package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.formula.FormulaDisplay
import kotlinx.serialization.Serializable

/**
 * 단락 (Paragraph) — Page-First Domain Model entity.
 *
 * [TextFlow] 안의 paragraph 단위로, 동일 흐름을 공유하는 모든 [EphemeralPage] 들이 본
 * paragraph 시퀀스의 슬라이스를 노출합니다. 현재는 `runs: List<Run>` 만 직접 보유하며,
 * `ParagraphElement` sealed 분기는 사용하지 않습니다.
 *
 * # 구조 요약
 *
 * - 자식 컬렉션은 `runs: List<Run>` (immutable, Run 만 보유).
 * - id 는 [ParagraphId] (typed value class) 입니다.
 * - `format` / `runs` 모두 `val` 로 immutable 입니다.
 * - sealed 분기 없이 [Run] 을 직접 사용합니다. ShapeElement / ImageElement /
 *   StrokeElement 는 [PageElement] 영역에 정의됩니다.
 * - Run-level helper 는 top-level 확장 함수 (`getRunAt` 등) 로 제공됩니다.
 * - Paragraph 는 invariant 가 강한 entity 로 `class` 로
 *   정의됩니다. `data class` 의 `copy()` init 우회 위험을 회피합니다.
 *
 * # invariant
 *
 * - **I-PA2** (`runs` 안 [RunId] 유일): primary constructor 의 `init` 블록에서 검증,
 *   위반 시 [DomainInvariantViolation] (`invariantId = "I-PA2"`) throw.
 * - **I-PA4** (블록 수식 문단): 표시 형식이 블록인 수식 Run 이 든 문단은 Run 이 그 하나뿐이다(빈 carrier 도 두지
 *   않는다) — `init` 에서 검증, 위반 시 [DomainInvariantViolation] (`invariantId = "I-PA4"`) throw. 역직렬화도 이
 *   생성자를 거치므로 위반 문서는 열리지 않는다. 블록 수식은 수식 하나만 담은 문단이다(ADR-0281).
 * - **I-R1 / I-R2** (Run 시그니처 검증): [Run] 의 init 시점에서 자연 만족 (단일 인스턴스
 *   시점), 본 클래스 단독으로는 추가 검증 불필요.
 * - **I-D7** ([ParagraphId] Document 안 유일): 모든 [PermanentPage.flow] 의
 *   [TextFlow.paragraphs] 안 [ParagraphId] 가 Document 차원에서 유일해야 합니다
 *   (spec §5.1). 본 클래스 단독으로는 검증 불가 — `DocumentValidator` 가 Document
 *   level 에서 검증합니다 (PageId / ElementId 와 동일한 Document-level 유일성 패턴, I-D6 와
 *   일관). textLength 도출 (`runs.sumOf { it.text.length }`) 은 [FlowRange] 의
 *   char-level 상한 (I-EP4) 검증 시 사용됩니다.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. 직렬화는 [kotlinx.serialization] 으로 수행됩니다.
 * 양방향 참조 (`@Transient parentSection`) 를 보유하지 않으므로, 직렬화 후
 * `restoreParentReferences` 등 reflection 복원 코드가 필요하지 않습니다.
 *
 * @property id 단락 식별자 ([ParagraphId], TextFlow 안 유일 — I-TF3, Document 안 유일 — I-D7)
 * @property format 단락 서식 ([ParagraphFormat])
 * @property runs Run 시퀀스 (immutable). 빈 리스트 허용.
 *
 * @see Run
 * @see ParagraphFormat
 * @see TextFlow
 * @see <a href="/Specs/domain-model/docunote-domain-model-spec">Domain Model spec §3.7 / §5.6</a>
 */
@Serializable
class Paragraph(
    val id: ParagraphId,
    val format: ParagraphFormat,
    val runs: List<Run>
) {

    init {
        // I-PA2: runs 안 RunId 유일
        val ids = runs.map { it.id }
        val duplicates = ids.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        if (duplicates.isNotEmpty()) {
            throw DomainInvariantViolation(
                message = "Paragraph.runs must have unique RunIds " +
                        "(paragraph=${id.raw}, duplicates: ${duplicates.map { it.raw }})",
                invariantId = "I-PA2"
            )
        }
        // I-PA4: 블록 수식 Run 이 든 문단의 Run 은 그 하나뿐
        if (runs.size > 1 && runs.any { it.formula?.display == FormulaDisplay.BLOCK }) {
            throw DomainInvariantViolation(
                message = "block formula paragraph must hold only its formula run " +
                        "(paragraph=${id.raw}, runs=${runs.size})",
                invariantId = "I-PA4"
            )
        }
    }
}

/**
 * Paragraph 의 textLength — `runs[i].text` 의 길이 합 (`runs.sumOf { it.text.length }`).
 *
 * Domain Model spec §3.7 의 정의에 따라 paragraph 안 char offset 의 자연 상한입니다.
 * [FlowRange.startCharInPara] / [FlowRange.endCharInPara] 의 char-level 상한 검증
 * (I-EP4) 에 사용됩니다 (`DocumentValidator.validatePermanentPageRelations`).
 *
 * 빈 paragraph (`runs.isEmpty()`) 또는 모든 [Run.text] 가 빈 문자열인 경우 textLength
 * 는 0 입니다. EphemeralPage 의 `flowRange` 가 이 paragraph 를 가리킬 때
 * `startCharInPara == 0` ∧ `endCharInPara == 0` 만 허용됩니다 (I-EP4 의 자연 정의역).
 *
 * # Domain Layer 순수성
 *
 * `kotlin.collections.sumOf` 만 사용 — `android.*` / `androidx.*` 의존 0.
 *
 * @see FlowRange
 * @see <a href="/Specs/domain-model/docunote-domain-model-spec">Domain Model spec §3.7 / §5.4</a>
 */
internal fun Paragraph.textLength(): Int = runs.sumOf { it.text.length }

/**
 * 블록 수식 문단인가 — Run 이 표시 형식 블록인 수식 Run 하나뿐이다(I-PA4).
 *
 * 블록 수식 문단은 텍스트 흐름 안 독립 줄의 수식이다(ADR-0281). 문단을 만들거나 잇는 편집 경로가 이 술어로 그 문단을
 * 가려 블록 수식 문단 규칙(ADR-0288)을 적용한다.
 */
internal fun Paragraph.isBlockFormula(): Boolean =
    runs.size == 1 && runs[0].formula?.display == FormulaDisplay.BLOCK
