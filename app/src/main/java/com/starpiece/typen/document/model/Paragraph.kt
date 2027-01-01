package com.starpiece.typen.document.model

import com.starpiece.typen.document.DomainInvariantViolation
import com.starpiece.typen.document.FormulaDisplay
import kotlinx.serialization.Serializable
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.RunId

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
 * - Run 조회 helper 는 멤버 함수(`findRunAtOffset` 등)로 제공됩니다.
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
 * @see <a href="docs/Specs/domain-model/domain-model-spec.md">Domain Model spec §3.7 / §5.6</a>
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

    /**
     * [charOffset] 위치의 Run **index** — 경계 정책의 유일 정의처(editor Spec §20.6).
     *
     * Run 의 누적 char offset 범위에 [charOffset] 이 속하는 Run 의 index 를 반환한다.
     * [charOffset] 이 정확히 Run 경계 (runEnd) 인 경우 그 Run(직전 Run)의 index 가 반환된다.
     *
     * # 경계 케이스
     *
     * - `paragraph.runs.isEmpty()` → `null` 반환.
     * - `charOffset == 0` → 첫 번째 Run 의 index(0) 반환.
     * - `charOffset == paragraphLength` → 마지막 Run 의 index 반환 (안전 fallback).
     * - `charOffset > paragraphLength` → 마지막 Run 의 index 반환 (방어적 처리).
     *
     * @param charOffset paragraph 안의 문자 offset (0-based).
     * @return [charOffset] 위치의 Run index. paragraph.runs 가 비어 있으면 null.
     */
    fun findRunIndexAtOffset(charOffset: Int): Int? {
        if (runs.isEmpty()) return null
        var cumulative = 0
        for ((index, run) in runs.withIndex()) {
            val runEnd = cumulative + run.text.length
            if (charOffset <= runEnd) return index
            cumulative = runEnd
        }
        // charOffset 이 paragraphLength 를 초과하는 경우 마지막 Run index 반환 (안전 fallback).
        return runs.lastIndex
    }

    /**
     * [charOffset] 위치에 해당하는 [Run] 을 검색합니다.
     *
     * [findRunIndexAtOffset] 의 경계 정책(직전 Run) 위에서 그 index 의 Run 을 돌려주는 형제
     * 함수다 — 경계 규칙 자체는 [findRunIndexAtOffset] 가 유일하게 정의한다.
     *
     * @param charOffset paragraph 안의 문자 offset (0-based).
     * @return [charOffset] 위치의 [Run]. paragraph.runs 가 비어 있으면 null.
     */
    fun findRunAtOffset(charOffset: Int): Run? =
        findRunIndexAtOffset(charOffset)?.let(runs::get)

    /**
     * [Paragraph] 의 전체 plain text — `runs` 를 순서대로 이어붙인 문자열.
     *
     * Run 경계를 넘는 char offset 산식(단어 경계 탐색, hit 기준 문서 대조)의 공용 입력이다.
     * 빈 `runs` 또는 모든 Run 이 빈 문자열이면 `""` 를 반환한다.
     */
    fun plainText(): String = runs.joinToString("") { it.text }

    /**
     * [charOffset] 의 글자(`[charOffset, charOffset + 1)`)가 수식 Run 인가 — 수식인지는 Run 의 수식 조각이 정한다(U+FFFC
     * 글자만으로는 수식이 아니다). 범위 밖이면 false.
     */
    fun isFormulaCharAt(charOffset: Int): Boolean = formulaRunAt(charOffset) != null

    /**
     * [charOffset] 의 글자(`[charOffset, charOffset + 1)`)를 담은 수식 Run — 그 글자가 수식이 아니거나 범위 밖이면 null.
     *
     * 수식 Run 은 언제나 1 자라 그 Run 의 시작이 곧 [charOffset] 이다.
     */
    fun formulaRunAt(charOffset: Int): Run? {
        var runStart = 0
        for (run in runs) {
            val runEnd = runStart + run.text.length
            if (charOffset in runStart until runEnd) return run.takeIf { it.isFormula }
            runStart = runEnd
        }
        return null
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
     * @see <a href="docs/Specs/domain-model/domain-model-spec.md">Domain Model spec §3.7 / §5.4</a>
     */
    fun textLength(): Int = runs.sumOf { it.text.length }

    /**
     * 블록 수식 문단인가 — Run 이 표시 형식 블록인 수식 Run 하나뿐이다(I-PA4).
     *
     * 블록 수식 문단은 텍스트 흐름 안 독립 줄의 수식이다(ADR-0281). 문단을 만들거나 잇는 편집 경로가 이 술어로 그 문단을
     * 가려 블록 수식 문단 규칙(ADR-0288)을 적용한다.
     */
    fun isBlockFormula(): Boolean =
        runs.size == 1 && runs[0].formula?.display == FormulaDisplay.BLOCK

    companion object {
        /**
         * [runs] 의 누적 text length 가 [charOffset] 을 가로지르는 지점에서 좌 · 우 두 Run 목록으로 가른다.
         *
         * # 분류 (arm 순서가 결과를 정한다)
         *
         * 1. `runEnd <= charOffset` → 완전히 좌측 (Run 인스턴스 · RunId 보존)
         * 2. `runStart >= charOffset` → 완전히 우측 (Run 인스턴스 · RunId 보존)
         * 3. 그 밖(`runStart < charOffset < runEnd`) → Run 가로지름 — 두 Run 으로 나누고 새 RunId 2 개를
         *    발급한다. 나누는 위치는 [boundary] 가 정한다. 두 조각 모두 원 Run 의 format 인스턴스를 공유한다
         *
         * # 경계 케이스
         *
         * - `charOffset` 이 Run 경계와 정확히 일치하면 가로지르는 Run 이 없어 새 RunId 발급 0 이다
         * - `charOffset == 0` → 길이 > 0 인 Run 은 전부 우측. **선두 zero-length Run 은 첫 arm
         *   (`0 <= 0`) 으로 좌측**에 귀속된다
         * - `charOffset == totalTextLength` → 모든 Run 이 좌측(말미 zero-length Run 포함), 우측은 빈 목록
         *
         * 범위 검사는 하지 않는다 — 범위를 벗어난 offset 의 처리는 호출자의 계약이다(편집 엔진은 호출 전에
         * 검사하고, 격상의 문단 범위 추출은 검증된 [com.starpiece.typen.document.model.FlowRange]
         * 만 넘긴다).
         *
         * @param runs 분할 대상 Run 시퀀스.
         * @param charOffset 문단 안 char offset.
         * @param boundary Run 을 가로지를 때의 분할 위치 규칙.
         * @return Pair(좌측 Run 목록, 우측 Run 목록).
         */
        fun splitRunsAtCharOffset(
            runs: List<Run>,
            charOffset: Int,
            boundary: RunSplitBoundary
        ): Pair<List<Run>, List<Run>> {
            val leftRuns = mutableListOf<Run>()
            val rightRuns = mutableListOf<Run>()
            var accumulatedTextLength = 0

            for (run in runs) {
                val runStart = accumulatedTextLength
                val runEnd = accumulatedTextLength + run.text.length
                when {
                    // 완전히 좌측 — RunId 보존
                    runEnd <= charOffset -> leftRuns.add(run)
                    // 완전히 우측 — RunId 보존
                    runStart >= charOffset -> rightRuns.add(run)
                    // Run 가로지름 — split (새 RunId 2 개 발급)
                    else -> {
                        val splitCharInRun = charOffset - runStart
                        val safeSplitCharInRun = when (boundary) {
                            RunSplitBoundary.CodeUnit -> splitCharInRun
                            RunSplitBoundary.SurrogatePairSafe -> adjustForSurrogatePair(run.text, splitCharInRun)
                        }
                        leftRuns.add(run.slice(0, safeSplitCharInRun, RunId.generate()))
                        rightRuns.add(run.slice(safeSplitCharInRun, run.text.length, RunId.generate()))
                    }
                }
                accumulatedTextLength = runEnd
            }

            return Pair(leftRuns.toList(), rightRuns.toList())
        }

        /**
         * 서로게이트 쌍 경계 안전 보정 — [RunSplitBoundary.SurrogatePairSafe] 의 분할 위치 산식.
         *
         * UTF-16 서로게이트 쌍 한가운데에서 가르면 high surrogate 와 low surrogate 가 서로 다른 문자열로
         * 갈라져 깨진 문자가 된다. 분할 위치 직전 · 직후 두 char 가 쌍이면 분할 위치를 **한 칸 당겨**
         * (`splitChar - 1`) 쌍을 우측에 통째로 보낸다.
         *
         * ```
         * 1. splitChar <= 0 또는 splitChar >= text.length → 그대로 (경계 자체)
         * 2. text[splitChar - 1] 이 high surrogate 이고 text[splitChar] 가 low surrogate → splitChar - 1
         * 3. 그 밖 → 그대로
         * ```
         *
         * 입력은 유효한 UTF-16 문자열이라고 가정한다 — 홀로 남은 high surrogate 처럼 이미 깨진 문자열에서는
         * 한 칸 당겨도 유효해지지 않는다.
         *
         * @param text Run 의 text.
         * @param splitChar Run 안 분할 위치 (`0 <= splitChar <= text.length`).
         * @return 보정된 분할 위치.
         */
        internal fun adjustForSurrogatePair(text: String, splitChar: Int): Int {
            if (splitChar <= 0 || splitChar >= text.length) return splitChar
            return if (text[splitChar - 1].isHighSurrogate() && text[splitChar].isLowSurrogate()) {
                splitChar - 1
            } else {
                splitChar
            }
        }
    }

    /** Run 마다 [transform] 을 적용한 문단 — 바뀐 Run 이 없으면 이 문단 그대로. */
    inline fun mapRuns(transform: (Run) -> Run): Paragraph {
        var changed = false
        val runs = runs.map { run -> transform(run).also { if (it !== run) changed = true } }
        return if (changed) Paragraph(id = id, format = format, runs = runs) else this
    }
}
