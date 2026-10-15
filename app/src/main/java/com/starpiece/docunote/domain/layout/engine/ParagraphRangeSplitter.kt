package com.starpiece.docunote.domain.layout.engine

import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.validation.DocumentValidator
import com.starpiece.docunote.domain.layout.model.PromotionResult

/**
 * 문단 범위 추출 — `FlowRange` 가 가리키는 char 구간을 문단 열에서 떼어 내며, 경계가 문단 중간이면
 * 그 문단을 쪼갠다(LayoutEngine Spec §7.2 Step 1 — 격상의 입력 산출). 상태가 없는 순수 함수 묶음이다.
 *
 * run 을 가르는 위치가 UTF-16 서로게이트 쌍 한가운데면 쌍 앞으로 당겨 깨진 문자를 만들지 않는다
 * ([adjustForSurrogatePair]).
 */
internal object ParagraphRangeSplitter {

    /**
     * LayoutEngine Spec §7.2 Step 1 — `flowRange` 가 가리키는 char range 를 `paragraphs` 에서
     * 추출하면서 (필요 시) paragraph 를 split.
     *
     * # 책임
     *
     * 부모 PermanentPage `parentPermanent` 의 `flow.paragraphs` 에서
     * `ephemeralPage.flowRange` (4-tuple `(startParaIndex, startCharInPara, endParaIndex,
     * endCharInPara)`) 가 가리키는 char range 를 추출하여 격상 후의 새 PermanentPage
     * (spec 의 E') 의 `flow.paragraphs` 후보를 산출한다. 동시에 격상 후의 부모 PermanentPage
     * (spec 의 updated P) 의 `flow.paragraphs` 후보 (잔여) 를 산출한다.
     *
     * # 두 케이스
     *
     * **Case A — 경계 정렬** (`startCharInPara == 0 && endCharInPara == 0`):
     *   paragraph 가 단일 페이지 안에 fit 한 일반 케이스. paragraph 인스턴스 그대로 분배 —
     *   split 0, 새 ParagraphId 발급 0, 새 RunId 발급 0. ParagraphFormat / Run 인스턴스 보존
     *   (immutable copy 패턴, instance 동등 자연 보장).
     *
     * **Case B — paragraph split** (`startCharInPara > 0 || endCharInPara > 0`):
     *   paragraph 한 페이지 초과 케이스. start side / end side 의 paragraph 를 두 개로
     *   split 하여 char range 가 paragraph 경계로 재정렬. split 시 새 [ParagraphId.generate]
     *   를 발급한다. [splitRunsAtCharOffset] 가 Run 들의 split 을 처리한다 (Run 가로지름 시 새
     *   [RunId.generate], 경계 정렬 시 RunId 보존).
     *
     * # `startParaIndex == endParaIndex` 단일 paragraph 케이스
     *
     * 동일 paragraph 안에서 두 번 split (`(0, startCharInPara)` + `(startCharInPara,
     * endCharInPara)` + `(endCharInPara, paragraph 끝)`). 좌측 / 우측은 `forP` 에, 가운데는
     * `extracted` 에 분배. 새 ParagraphId 3 개 발급 (좌 / 가운데 / 우, 단 좌 또는 우가
     * empty paragraph 인 경우 발급 생략).
     *
     * # ParagraphFormat 복제 정책
     *
     * paragraph split 시 새 paragraph 들은 `paragraph.format` 인스턴스를 그대로 공유 —
     * [com.starpiece.docunote.domain.document.model.ParagraphFormat] 자체가 immutable
     * `data class` 이므로 instance share 가 안전. 깊은 복사 불필요.
     *
     * # 인자 / 반환
     *
     * @param paragraphs 부모 PermanentPage 의 `flow.paragraphs` (격상 직전 상태).
     * @param flowRange `ephemeralPage.flowRange` — 격상 대상 char range.
     * @return Triple:
     *   - first ([extractedParagraphs]): 격상 후 새 PermanentPage `E'` 의 `flow.paragraphs` 후보.
     *   - second ([paragraphsForUpdatedPermanent]): 격상 후 부모 PermanentPage `updated P` 의
     *     `flow.paragraphs` 후보 (잔여).
     *   - third ([ParagraphSplitInfo]): split 메타정보 — production 경로는 사용하지 않으며,
     *     단위 테스트 검증 보조용이다.
     *
     * # 단위 테스트 분리
     *
     * 본 helper 의 단위 테스트는 `LayoutEngineImplParagraphSplitTest` 가 담당하며, promote 통합
     * 테스트와는 별개로 helper 자체의 Case A / Case B / surrogate pair 보정 / RunId 보존 정책을
     * 직접 검증한다.
     */
    fun extractCharRangeWithParagraphSplit(
        paragraphs: List<Paragraph>,
        flowRange: FlowRange
    ): Triple<List<Paragraph>, List<Paragraph>, ParagraphSplitInfo> {
        val startParaIndex = flowRange.startParaIndex
        val startCharInPara = flowRange.startCharInPara
        val endParaIndex = flowRange.endParaIndex
        val endCharInPara = flowRange.endCharInPara

        // Case A — 경계 정렬: startCharInPara == 0 && endCharInPara == 0
        // paragraph 인스턴스 그대로 분배 (split 0).
        if (startCharInPara == 0 && endCharInPara == 0) {
            val extractedParagraphs = paragraphs.subList(startParaIndex, endParaIndex).toList()
            val paragraphsForUpdatedPermanent = buildList(paragraphs.size) {
                addAll(paragraphs.subList(0, startParaIndex))
                addAll(paragraphs.subList(endParaIndex, paragraphs.size))
            }
            return Triple(extractedParagraphs, paragraphsForUpdatedPermanent, ParagraphSplitInfo.empty())
        }

        // Case B — paragraph split 필요
        // start side / end side 의 paragraph 를 분할하여 char range 를 paragraph 경계로 재정렬.
        val originalParagraphIds = mutableListOf<ParagraphId>()
        val splitMappings = mutableMapOf<ParagraphId, List<ParagraphId>>()

        // === 단일 paragraph 안 분할 (startParaIndex == endParaIndex) ===
        if (startParaIndex == endParaIndex) {
            // 동일 paragraph 안에서 (0, startCharInPara) + (startCharInPara, endCharInPara) +
            // (endCharInPara, paragraph 끝) 3 분할. 좌 / 우는 forP 에, 가운데는 extracted 에 분배.
            val originalParagraph = paragraphs[startParaIndex]
            originalParagraphIds.add(originalParagraph.id)

            // 1차 split: charOffset = startCharInPara → 좌 (0..startCharInPara) + 우 (startCharInPara..)
            val (firstSplitLeftRuns, firstSplitRightRuns) =
                splitRunsAtCharOffset(originalParagraph.runs, startCharInPara)

            // 2차 split: 우측을 다시 (endCharInPara - startCharInPara) 위치에서 분할
            // → 가운데 (startCharInPara..endCharInPara) + 우 (endCharInPara..)
            val midSplitOffset = endCharInPara - startCharInPara
            val (middleRuns, rightRuns) =
                splitRunsAtCharOffset(firstSplitRightRuns, midSplitOffset)

            // 좌 / 가운데 / 우 paragraph 생성 — 빈 paragraph 도 ParagraphId 발급 (호출자 영역에서
            // 자식 EphemeralPage 의 빈 flowRange 처리 또는 Auto-Disposal 로 자연 정리됨)
            val leftSplitParagraph = Paragraph(
                id = ParagraphId.generate(),
                format = originalParagraph.format,        // 인스턴스 그대로 (immutable)
                runs = firstSplitLeftRuns
            )
            val middleSplitParagraph = Paragraph(
                id = ParagraphId.generate(),
                format = originalParagraph.format,
                runs = middleRuns
            )
            val rightSplitParagraph = Paragraph(
                id = ParagraphId.generate(),
                format = originalParagraph.format,
                runs = rightRuns
            )

            splitMappings[originalParagraph.id] = listOf(
                leftSplitParagraph.id,
                middleSplitParagraph.id,
                rightSplitParagraph.id
            )

            val extractedParagraphs = listOf(middleSplitParagraph)
            val paragraphsForUpdatedPermanent = buildList(paragraphs.size + 1) {
                addAll(paragraphs.subList(0, startParaIndex))
                add(leftSplitParagraph)
                add(rightSplitParagraph)
                addAll(paragraphs.subList(startParaIndex + 1, paragraphs.size))
            }
            return Triple(
                extractedParagraphs,
                paragraphsForUpdatedPermanent,
                ParagraphSplitInfo(originalParagraphIds, splitMappings)
            )
        }

        // === 다중 paragraph (startParaIndex < endParaIndex) — start side / end side 독립 split ===
        val extractedParagraphs = mutableListOf<Paragraph>()
        val paragraphsBeforeStart = paragraphs.subList(0, startParaIndex).toList()
        val midParagraphs = paragraphs.subList(startParaIndex + 1, endParaIndex).toList()

        // start side split (필요 시): startCharInPara > 0
        var startSideLeftSplit: Paragraph? = null     // forP 의 잔여 (좌측)
        if (startCharInPara > 0) {
            val originalStartParagraph = paragraphs[startParaIndex]
            originalParagraphIds.add(originalStartParagraph.id)
            val (leftRuns, rightRuns) =
                splitRunsAtCharOffset(originalStartParagraph.runs, startCharInPara)
            startSideLeftSplit = Paragraph(
                id = ParagraphId.generate(),
                format = originalStartParagraph.format,
                runs = leftRuns
            )
            val startSideRightSplit = Paragraph(
                id = ParagraphId.generate(),
                format = originalStartParagraph.format,
                runs = rightRuns
            )
            splitMappings[originalStartParagraph.id] = listOf(
                startSideLeftSplit.id,
                startSideRightSplit.id
            )
            extractedParagraphs.add(startSideRightSplit)
        } else {
            // startCharInPara == 0 → paragraph[startParaIndex] 통째로 extracted
            extractedParagraphs.add(paragraphs[startParaIndex])
        }

        // mid paragraphs — 인스턴스 그대로 (split 0)
        extractedParagraphs.addAll(midParagraphs)

        // end side split (필요 시): endCharInPara > 0 (단, endParaIndex < paragraphs.size 일 때)
        var endSideRightSplit: Paragraph? = null      // forP 의 잔여 (우측)
        if (endCharInPara > 0) {
            // endParaIndex < paragraphs.size 가정 — endCharInPara > 0 인데 endParaIndex ==
            // paragraphs.size 이면 FlowRange.init 에서 검증되어야 할 invariant (paragraph 인덱스
            // 상한 외). DocumentValidator 가 I-EP4 로 검증하므로 본 helper 는 paragraphs 안
            // 유효 인덱스 가정.
            val originalEndParagraph = paragraphs[endParaIndex]
            originalParagraphIds.add(originalEndParagraph.id)
            val (leftRuns, rightRuns) =
                splitRunsAtCharOffset(originalEndParagraph.runs, endCharInPara)
            val endSideLeftSplit = Paragraph(
                id = ParagraphId.generate(),
                format = originalEndParagraph.format,
                runs = leftRuns
            )
            endSideRightSplit = Paragraph(
                id = ParagraphId.generate(),
                format = originalEndParagraph.format,
                runs = rightRuns
            )
            splitMappings[originalEndParagraph.id] = listOf(
                endSideLeftSplit.id,
                endSideRightSplit.id
            )
            extractedParagraphs.add(endSideLeftSplit)
        }

        // forP 구성: paragraphs[0..startParaIndex) + startSideLeftSplit (있으면) +
        //           endSideRightSplit (있으면) + paragraphs(endParaIndex 또는 +1..paragraphs.size)
        val paragraphsForUpdatedPermanent = buildList(paragraphs.size + 2) {
            addAll(paragraphsBeforeStart)
            startSideLeftSplit?.let { add(it) }
            endSideRightSplit?.let { add(it) }
            // endParaIndex 위치의 paragraph 가 split 되었으면 +1, 안 되었으면 endParaIndex 부터
            val tailStartIndex = if (endCharInPara > 0) endParaIndex + 1 else endParaIndex
            addAll(paragraphs.subList(tailStartIndex, paragraphs.size))
        }

        return Triple(
            extractedParagraphs.toList(),
            paragraphsForUpdatedPermanent,
            ParagraphSplitInfo(originalParagraphIds, splitMappings)
        )
    }

    /**
     * Run 들의 누적 text length 가 [charOffset] 을 가로지르는 지점에서 split.
     *
     * # 알고리즘
     *
     * 1. 누적 길이 `accumulatedTextLength` 추적 + 각 Run 분류:
     *    - `runEnd <= charOffset` → 완전히 좌측 (RunId 보존)
     *    - `runStart >= charOffset` → 완전히 우측 (RunId 보존)
     *    - `runStart < charOffset < runEnd` → Run 가로지름 → split (새 RunId 2 개 발급)
     * 2. Run 가로지름 시 [adjustForSurrogatePair] 로 surrogate pair 안전 보정
     * 3. split 결과 Run 들은 `paragraph.format` 의 Run 별 `format` 보존 (immutable share)
     *
     * # 경계 정렬 시 RunId 보존 정책
     *
     * Run 끝과 charOffset 이 정확히 일치하는 케이스 (예: 첫 Run 30 자 + charOffset == 30):
     *   - 첫 Run 은 `runEnd <= charOffset` (`30 <= 30`) → 좌측, RunId 보존
     *   - 두 번째 Run 은 `runStart >= charOffset` → 우측, RunId 보존
     * split 미발생 — 새 RunId 발급 0. 호출자 (`extractCharRangeWithParagraphSplit`) 가 새
     * Paragraph 를 만들 때 동일 Run 인스턴스를 두 paragraph 에 분배.
     *
     * # 경계 케이스
     *
     * - `charOffset == 0` → 길이 > 0 인 Run 은 전부 우측 (`runStart >= 0`); **선두 zero-length
     *   Run 은 첫 arm `runEnd <= charOffset` (`0 <= 0`) 으로 좌측**에 귀속된다 (RunId 보존).
     * - `charOffset == totalTextLength` → 모든 Run 은 `runEnd <= totalTextLength` 만족 → 좌측 전체
     *   (말미 zero-length Run 도 같은 첫 arm 으로 좌측에 귀속), 우측 빈 list (RunId 보존)
     *
     * # 본 helper 의 invariant 보존
     *
     * - `Paragraph.init` 의 I-PA2 (RunId 유일성) 는 호출자 측 (`extractCharRangeWithParagraphSplit`)
     *   에서 새 Paragraph 생성 시 자연 보장 — 본 helper 가 RunId 보존하는 케이스에서도 동일 Run
     *   이 좌 / 우에 동시에 가지 않음 (좌 또는 우 중 하나로 분배).
     * - I-R1 / I-R2 (Run 시그니처) 는 [Run.init] 시점에서 자연 만족 — 빈 text Run (`""`) 도 허용
     *   (편집 중 임시 상태 정합).
     *
     * # 단위 테스트 분리
     *
     * 본 helper 의 단위 테스트는 `LayoutEngineImplParagraphSplitTest` 가 담당.
     *
     * @param runs 분할 대상 Run 시퀀스
     * @param charOffset paragraph 안 char offset (`0 <= charOffset <= totalTextLength`)
     * @return Pair(leftRuns, rightRuns) — 좌측 / 우측 Run list
     */
    fun splitRunsAtCharOffset(
        runs: List<Run>,
        charOffset: Int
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
                    val safeSplitCharInRun = adjustForSurrogatePair(run.text, splitCharInRun)
                    leftRuns.add(
                        Run(
                            id = RunId.generate(),
                            text = run.text.substring(0, safeSplitCharInRun),
                            format = run.format
                        )
                    )
                    rightRuns.add(
                        Run(
                            id = RunId.generate(),
                            text = run.text.substring(safeSplitCharInRun),
                            format = run.format
                        )
                    )
                }
            }
            accumulatedTextLength = runEnd
        }

        return Pair(leftRuns.toList(), rightRuns.toList())
    }

    /**
     * surrogate pair 경계 안전 보정.
     *
     * UTF-16 surrogate pair 중간에서 split 되면 invalid String 이 생성됨 (high surrogate +
     * low surrogate 가 분리되어 reading 시 문자 깨짐). 본 helper 는 split 위치 직전 / 직후 두
     * char 가 surrogate pair 인지 검사하여, 그렇다면 split 위치를 **1 칸 후퇴** (`splitChar - 1`)
     * 시켜 surrogate pair 를 좌측 / 우측 중 한 쪽에 통째로 보존.
     *
     * # 보정 방향 (후퇴)
     *
     * - 후퇴 (`splitChar - 1`): split 위치가 surrogate pair 를 좌측에 포함시키지 않고 우측으로
     *   넘김 (또는 그 반대). 본 helper 는 후퇴를 채택한다.
     * - 전진 (`splitChar + 1`): 반대 방향. 본 helper 는 채택하지 않는다.
     * - 무시 (그대로): invalid String 생성 위험. 본 helper 는 채택하지 않는다.
     *
     * # 알고리즘
     *
     * ```
     * 1. splitChar <= 0 또는 splitChar >= text.length → 보정 불필요 (boundary 자체)
     * 2. text[splitChar - 1] 가 high surrogate 이고 text[splitChar] 가 low surrogate
     *    → surrogate pair 한 가운데 → splitChar - 1 반환
     * 3. 그 외 → splitChar 그대로 반환
     * ```
     *
     * # Run 가로지름 + surrogate pair 동시 발생
     *
     * Run 의 [Run.text] 자체가 invalid surrogate pair (orphan high surrogate 등) 를 가지면
     * 본 helper 의 후퇴 동작이 의도하지 않은 결과 (1 칸 후퇴해도 여전히 invalid) 를 만들 수
     * 있음. 단, 호출자 (`Editor`) 가 valid UTF-16 만 입력하는 컨벤션 (Android `String` 자체의
     * 일반 컨벤션 정합) 으로 본 helper 는 valid input 만 가정.
     *
     * @param text Run 의 text
     * @param splitChar paragraph 안 char offset 으로부터 환산된 Run 안 split 위치
     *                  (0 <= splitChar <= text.length)
     * @return 보정된 split 위치 (surrogate pair 안 라면 `splitChar - 1`, 그 외 `splitChar` 그대로)
     */
    fun adjustForSurrogatePair(text: String, splitChar: Int): Int {
        if (splitChar <= 0 || splitChar >= text.length) return splitChar
        return if (text[splitChar - 1].isHighSurrogate() && text[splitChar].isLowSurrogate()) {
            splitChar - 1
        } else {
            splitChar
        }
    }
}

/**
 * paragraph split helper ([ParagraphRangeSplitter.extractCharRangeWithParagraphSplit]) 의 split
 * 메타정보 컨테이너.
 *
 * # 책임
 *
 * splitMappings 는 [PromotionResult] 반환 표면으로
 * 노출되며 Editor 가 cursor / selection 재매핑에 소비한다. 본 data class 자체는 internal 로
 * 유지된다 (외부 계약은 [PromotionResult] 가
 * 소유) — helper 의 split 동작 자체 (RunId 보존, surrogate pair 안전 보정 등) 를 단위
 * 테스트에서 직접 검증하기 위한 *부수 정보 통로* 로도 겸용된다.
 *
 * # 필드
 *
 * @property originalParagraphIds split 대상이 된 원래 [Paragraph] 들의 [ParagraphId] 시퀀스.
 *   - Case A (경계 정렬, split 0) → empty list ([empty])
 *   - Case B 단일 paragraph 안 분할 → 길이 1
 *   - Case B 다중 paragraph + start/end side 동시 split → 길이 2
 * @property splitMappings 원래 [ParagraphId] → split 결과로 생성된 새 [ParagraphId] 들의 매핑.
 *   - 단일 paragraph 안 분할 → 원래 1 개 → 새 3 개 (좌 / 가운데 / 우)
 *   - 다중 paragraph 의 start side / end side split → 각 원래 1 개 → 새 2 개 (좌 / 우)
 *
 * # 노출 정책
 *
 * 본 data class 자체는 promote 시그니처에 노출되지 않는다 ([ParagraphRangeSplitter.extractCharRangeWithParagraphSplit]
 * 의 Triple 셋째 슬롯에만 등장). 단
 * `splitMappings` 필드 값은 promote 가 [PromotionResult] 로 복사해 외부 계약으로 노출한다 —
 * data class 컨테이너와 필드 값의 노출
 * 범위가 다르다. 본 컨테이너는 value-typed leaf 로 `data class` 를 채택한다 (`equals` /
 * `hashCode` 자동 — invariant 강도 약한 단순 메타정보).
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. [ParagraphId] (typed value class) 만 의존.
 *
 * @see ParagraphRangeSplitter.extractCharRangeWithParagraphSplit
 * @see ParagraphRangeSplitter.splitRunsAtCharOffset
 */
internal data class ParagraphSplitInfo(
    val originalParagraphIds: List<ParagraphId>,
    val splitMappings: Map<ParagraphId, List<ParagraphId>>
) {
    companion object {
        /**
         * Case A (경계 정렬) — split 0 의 empty 인스턴스 factory.
         */
        fun empty(): ParagraphSplitInfo = ParagraphSplitInfo(
            originalParagraphIds = emptyList(),
            splitMappings = emptyMap()
        )
    }
}
