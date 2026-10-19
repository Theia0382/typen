package com.starpiece.docunote.domain.editor.engine

import com.starpiece.docunote.domain.document.RunSplitBoundary
import com.starpiece.docunote.domain.document.findRunIndexAtOffset
import com.starpiece.docunote.domain.document.model.FormulaPiece
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.document.model.textLength
import com.starpiece.docunote.domain.document.splitRunsAtCharOffset
import com.starpiece.docunote.domain.editor.TextFormatPatch

/**
 * 문단 안 Run 수술 — 삽입 · 한 글자 삭제 · 문단 병합 · 범위 서식 적용 · 인접 동일 서식 병합 · 문단
 * 분할의 순수 산식 묶음. 텍스트 편집 · 서식 · 흐름 범위 삭제가 함께 쓴다. 상태가 없다.
 */
internal object ParagraphRunEdits {

    /**
     * paragraph 안 [charOffset] 위치에 [text] 를 삽입한 새 [Paragraph] 반환.
     *
     * # 알고리즘 (overrideFormat == null 일 때 — 착지 Run 서식 승계)
     *
     * 1. paragraph 가 빈 runs (`isEmpty()`) → 새 Run 1 개로 생성된 paragraph 반환
     *    ([TextFormat.DOCUMENT_DEFAULT] 방어 폴백 — carrier 불변식 성립 후에는 무 carrier
     *    legacy 문단에서만 이 경로에 도달한다).
     * 2. charOffset 이 속한 Run 검색 — Run 의 누적 char offset 으로 식별.
     * 3. 식별된 Run 안 local offset 위치에 [text] 삽입 — Run.format 보존.
     * 4. 착지 Run 은 [findRunIndexAtOffset] (editor Spec §20.2 F · editor Spec §20.6 착지) 로 정한다 —
     *    경계에서는 직전 Run, 선두 carrier 는 offset 0 에서 자연 착지한다. carrier 예외
     *    분기는 두지 않는다 — 경계 정책이 이미 그 형상을 포섭한다.
     * 5. 삽입 결과에서 text 가 빈 Run(carrier) 을 전량 제거한다.
     *
     * 착지 Run 이 인라인 수식(1 자 원자)이면 3 대신 그 수식 Run 의 서식을 overrideFormat 으로 삼아 아래 Pending
     * Format 갈래로 넣는다 — 수식 뒤(또는 문단 맨 앞 수식 앞)에서 친 글자는 수식 Run 에 들어가지 않고 새 텍스트 Run 이
     * 된다.
     *
     * # 알고리즘 (overrideFormat != null 일 때 — Pending Format 소비)
     *
     * 1. paragraph 가 빈 runs → 새 Run(text, format=overrideFormat) 생성.
     * 2. charOffset 위치에서 기존 Run 을 분할하고, 분할 지점에 새 Run(text, format=overrideFormat)
     *    삽입. [mergeAdjacentSameFormat] 호출로 불필요한 Run 분할 정리.
     *
     * @param overrideFormat non-null 이면 cursor 위치의 기존 Run.format 대신 이 format 으로
     *        새 Run 을 생성합니다 (Pending Format 소비). null 이면 착지 Run 의 format 을 따릅니다.
     */
    fun insert(
        paragraph: Paragraph,
        charOffset: Int,
        text: String,
        overrideFormat: TextFormat?
    ): Paragraph {
        // Case 1: paragraph 가 빈 runs — 첫 입력 시 새 Run 으로 생성.
        if (paragraph.runs.isEmpty()) {
            require(charOffset == 0) {
                "charOffset must be 0 for empty paragraph, was $charOffset"
            }
            val newRun = Run(
                id = RunId.generate(),
                text = text,
                format = overrideFormat ?: TextFormat.DOCUMENT_DEFAULT,
                formula = null
            )
            return Paragraph(
                id = paragraph.id,
                format = paragraph.format,
                runs = listOf(newRun)
            )
        }

        // Case 2A: overrideFormat 이 non-null 이면 Run 분할 + 새 Run 삽입.
        if (overrideFormat != null) {
            return insertWithOverrideFormat(paragraph, charOffset, text, overrideFormat)
        }

        // Case 2B: overrideFormat == null — 착지 Run 은 Run 조회 SSoT 와 같은 함수로 정한다
        //   (editor Spec §20.2 F · editor Spec §20.6 착지). 경계에서는 직전 Run, 선두 carrier 는 offset 0
        //   의 첫 Run 이다.
        val landingIndex = paragraph.findRunIndexAtOffset(charOffset)
            ?: error("unreachable: runs.isEmpty() handled by Case 1")
        val runStart = paragraph.runs.take(landingIndex).sumOf { it.text.length }
        val landing = paragraph.runs[landingIndex]
        // 착지 Run 이 수식(1 자 원자)이면 그 텍스트에 끼워 넣지 않는다 — 수식 Run 서식을 이은 새 텍스트 Run 으로 넣고,
        // 이웃 같은 서식 텍스트 Run 과는 병합된다(수식 뒤 · 문단 맨 앞 수식 앞 입력).
        if (landing.isFormula) {
            return insertWithOverrideFormat(paragraph, charOffset, text, landing.format)
        }
        val localOffset = charOffset - runStart
        require(localOffset in 0..landing.text.length) {
            "charOffset $charOffset out of paragraph range [0, ${paragraph.textLength()}]"
        }
        val updatedRun = Run(
            id = landing.id,
            text = landing.text.substring(0, localOffset) + text + landing.text.substring(localOffset),
            format = landing.format,
            formula = null
        )
        val updatedRuns = paragraph.runs.toMutableList().apply { this[landingIndex] = updatedRun }

        // 삽입 결과에서 text 가 빈 Run 을 전량 제거한다 — 문단당 carrier 는 입력을 받아 실
        // Run 이 되거나(위 착지) 이 정리로 제거된다. 삽입 text 는 non-empty 가 보장되므로
        // (텍스트 삽입 실행부의 빈 텍스트 NoOp 가드) 결과가 통째로 비는 경우는 없다.
        return Paragraph(
            id = paragraph.id,
            format = paragraph.format,
            runs = updatedRuns.filter { it.text.isNotEmpty() }
        )
    }

    /**
     * [overrideFormat] 이 non-null 일 때의 삽입 로직 — charOffset 위치에서 기존 Run 분할 + 새 Run 삽입.
     *
     * # 알고리즘
     *
     * charOffset 위치에서 기존 runs 를 split 하고, 분할 지점에 새 Run(text, format=overrideFormat)
     * 을 삽입합니다. 삽입 후 빈 Run(carrier) 을 먼저 제거하고 그 다음 [mergeAdjacentSameFormat]
     * 를 호출합니다 — 이 순서가 중요합니다: 서로 같은 format 의 두 Run 사이에 이질 carrier 가
     * 남아 있으면 병합이 성립하지 않으므로, carrier 제거를 병합보다 먼저 적용해 overrideFormat
     * 이 인접 Run.format 과 동일한 경우의 불필요한 Run 분할이 정리되도록 합니다.
     *
     * # 경계 케이스
     *
     * - charOffset == 0 (paragraph 시작): 새 Run 을 runs 앞에 삽입.
     * - charOffset == paragraphLength (paragraph 끝): 새 Run 을 runs 뒤에 삽입.
     * - charOffset 이 Run 경계: 해당 경계에서 새 Run 삽입 (Run 분할 불필요).
     * - charOffset 이 Run 내부: Run 을 분할하고 그 사이에 새 Run 삽입.
     */
    private fun insertWithOverrideFormat(
        paragraph: Paragraph,
        charOffset: Int,
        text: String,
        overrideFormat: TextFormat
    ): Paragraph = insertRun(paragraph, charOffset, Run(id = RunId.generate(), text = text, format = overrideFormat, formula = null))

    /**
     * paragraph 의 [charOffset] 자리에 인라인 수식 Run [run] 을 끼운다 — 분할 · 빈 Run 정리 · 병합 규칙은
     * [insertWithOverrideFormat] 과 같고, 수식 Run 은 병합되지 않는다([mergeAdjacentSameFormat]).
     *
     * @param run 끼울 수식 Run (`run.isFormula`)
     */
    fun insertFormula(paragraph: Paragraph, charOffset: Int, run: Run): Paragraph {
        require(run.isFormula) { "insertFormula needs a formula Run (run=${run.id.raw})" }
        return insertRun(paragraph, charOffset, run)
    }

    /**
     * paragraph 의 `[charOffset, charOffset + 1)` 자리 수식 Run 의 수식 조각을 [piece] 로 바꾼 문단 — id · 서식은 그대로.
     *
     * 그 수식과 [piece] 의 표시 형식이 같을 때만 바꾼다 — 인라인 ↔ 블록 전환은 문단 구조를 바꾸므로(블록 수식은 수식 하나의
     * 문단, I-PA4) 여기서 하지 않는다.
     *
     * @return 그 자리가 수식 Run 이 아니거나(텍스트 · 범위 밖) 표시 형식이 다르면 null
     */
    fun replaceFormula(paragraph: Paragraph, charOffset: Int, piece: FormulaPiece): Paragraph? {
        var runStart = 0
        for ((index, run) in paragraph.runs.withIndex()) {
            if (run.text.isNotEmpty() && charOffset == runStart && run.formula?.display == piece.display) {
                val runs = paragraph.runs.toMutableList().apply { this[index] = run.withFormula(piece) }
                return Paragraph(id = paragraph.id, format = paragraph.format, runs = runs)
            }
            runStart += run.text.length
        }
        return null
    }

    /** [insertWithOverrideFormat] · [insertFormula] 공통 — [charOffset] 자리에서 분할해 [newRun] 을 끼운다. */
    private fun insertRun(paragraph: Paragraph, charOffset: Int, newRun: Run): Paragraph {
        val resultRuns = mutableListOf<Run>()
        var cumulativeOffset = 0
        var newRunInserted = false

        for ((runIndex, currentRun) in paragraph.runs.withIndex()) {
            val runStart = cumulativeOffset
            val runEnd = cumulativeOffset + currentRun.text.length

            if (!newRunInserted && charOffset in runStart..runEnd) {
                val localOffset = charOffset - runStart
                val isLastRun = runIndex == paragraph.runs.size - 1
                val isAtEndBoundary = charOffset == runEnd

                if (localOffset == 0) {
                    // Run 시작 경계 — 새 Run 을 앞에 삽입.
                    resultRuns.add(newRun)
                    resultRuns.add(currentRun)
                    newRunInserted = true
                } else if (isAtEndBoundary && !isLastRun) {
                    // Run 끝 경계 (마지막 Run 아님) — 현재 Run 뒤에 새 Run 삽입.
                    resultRuns.add(currentRun)
                    resultRuns.add(newRun)
                    newRunInserted = true
                } else {
                    // Run 내부 또는 마지막 Run 끝 — 분할 후 새 Run 삽입.
                    if (localOffset > 0) {
                        resultRuns.add(currentRun.slice(0, localOffset))
                    }
                    resultRuns.add(newRun)
                    if (localOffset < currentRun.text.length) {
                        resultRuns.add(currentRun.slice(localOffset, currentRun.text.length, RunId.generate()))
                    }
                    newRunInserted = true
                }
            } else {
                resultRuns.add(currentRun)
            }
            cumulativeOffset = runEnd
        }

        // charOffset == paragraphLength (모든 Run 끝 뒤) 인데 위 loop 에서 처리되지 않은 경우.
        if (!newRunInserted) {
            resultRuns.add(newRun)
        }

        // 빈 Run 필터를 병합보다 먼저 적용한다 — 서로 같은 format 의 두 Run 사이에 낀 이질
        // carrier 가 병합을 가로막는 상태를 없앤다 (editor Spec §20.4, mergeAdjacentSameFormat
        // 는 인접 동일 format 만 병합하므로 carrier 가 남아 있으면 그 병합이 성립하지 않는다).
        val mergedRuns = mergeAdjacentSameFormat(resultRuns.filter { it.text.isNotEmpty() })
        return Paragraph(
            id = paragraph.id,
            format = paragraph.format,
            runs = mergedRuns
        )
    }

    /**
     * paragraph 안 [absoluteCharOffset] 위치 1 char 삭제 — Run 단위 분할.
     *
     * 삭제 결과 문단이 완전히 비면(삭제 대상 Run 이 그 문단의 유일 Run 이었던 경우) 빈
     * Run 을 제거하지 않고 그 Run 의 (id, format) 을 그대로 잔류시켜 carrier 로 삼는다 —
     * 이후 같은 위치의 입력이 삭제 직전 서식을 승계하도록 하는 문단 서식 운반체다. 문단이
     * 비지 않는 삭제(다른 Run 잔존)는 현행대로 빈 Run 을 제거한다.
     */
    fun deleteCharAt(paragraph: Paragraph, absoluteCharOffset: Int): Paragraph {
        var cumulativeOffset = 0
        val updatedRuns = mutableListOf<Run>()
        var deleted = false
        var deletedRun: Run? = null

        for (currentRun in paragraph.runs) {
            val runStart = cumulativeOffset
            val runEnd = cumulativeOffset + currentRun.text.length

            if (!deleted && absoluteCharOffset in runStart until runEnd) {
                val localOffset = absoluteCharOffset - runStart
                val updatedText = currentRun.text.substring(0, localOffset) +
                    currentRun.text.substring(localOffset + 1)
                if (updatedText.isNotEmpty()) {
                    // 수식 Run 은 1 자라 지우면 늘 비므로 여기는 텍스트 Run 뿐이다
                    updatedRuns.add(
                        Run(
                            id = currentRun.id,
                            text = updatedText,
                            format = currentRun.format,
                            formula = null
                        )
                    )
                } else {
                    // updatedText 가 비면 이 Run 을 carrier 후보로 포착 (문단이 완전히
                    // 빌 때만 잔류시킨다 — 아래 resultRuns 산출부).
                    deletedRun = currentRun
                }
                deleted = true
            } else {
                updatedRuns.add(currentRun)
            }

            cumulativeOffset = runEnd
        }

        require(deleted) {
            "absoluteCharOffset $absoluteCharOffset out of paragraph range [0, $cumulativeOffset)"
        }

        val resultRuns = if (updatedRuns.isEmpty()) {
            val carrierSource = requireNotNull(deletedRun) {
                "deleteCharAt: empty result without a deleted run to carry format from"
            }
            listOf(Run(id = carrierSource.id, text = "", format = carrierSource.format, formula = null))
        } else {
            updatedRuns.toList()
        }

        return Paragraph(
            id = paragraph.id,
            format = paragraph.format,
            runs = resultRuns
        )
    }

    /**
     * 두 paragraph 의 Run 컬렉션을 병합 — paragraph break 가 삭제된 효과.
     *
     * 결과 paragraph 의 id / format 은 [head] 의 값을 보존합니다 (병합 시 head paragraph
     * 가 살아남는 정책 — Backspace / DeleteForward, 그리고 범위 삭제 코어 접합 양쪽에서 동일).
     *
     * concat 결과의 Run 구성에 따라 세 갈래로 정규화한 뒤, 그 산출에 [mergeAdjacentSameFormat]
     * 를 적용해 인접한 동일 format Run 을 추가로 합칩니다(빈 Run 필터는 걸지 않음 — carrier
     * 시드가 있는 산출은 이미 1개 이하이므로 파괴되지 않습니다):
     * - text 가 있는 Run 이 하나라도 있으면 빈 Run(carrier) 을 전량 제거한다 — 병합된
     *   문단에는 실 텍스트만 남는다.
     * - concat 결과가 전부 빈 Run(carrier) 뿐이면 [head] 의 carrier 를 우선 보존해 1개만
     *   남긴다 — 병합 생존자가 head 이므로 head 의 문단 서식 운반체가 이긴다.
     * - concat 결과가 빈 리스트이면(양쪽 모두 무 carrier legacy 문단) 그대로 빈 리스트를
     *   유지한다 — carrier 를 갖지 않는 legacy 문단끼리의 병합 관측을 그대로 유지한다.
     *
     * 인접 동일 format 병합은 Backspace / DeleteForward / 범위 삭제 코어 접합 세 호출자
     * 공통 정규화다 — 단일 Run 문단끼리의 병합이 같은 서식이었을 때 편집 반복마다 동일
     * format Run 이 단조 증가하는 것을 막는다.
     */
    fun mergeContent(head: Paragraph, tail: Paragraph): Paragraph {
        val combined = head.runs + tail.runs
        val nonEmptyRuns = combined.filter { it.text.isNotEmpty() }
        val normalizedRuns = when {
            nonEmptyRuns.isNotEmpty() -> nonEmptyRuns
            combined.isNotEmpty() -> combined.take(1)
            else -> combined
        }
        return Paragraph(
            id = head.id,
            format = head.format,
            runs = mergeAdjacentSameFormat(normalizedRuns)
        )
    }

    /**
     * paragraph 안 [startOffset, endOffset) 범위에 [patch] 적용 — Run 분할 + format 변경 +
     * 인접 동일 format Run 병합.
     *
     * 범위 안 인라인 수식 Run 에는 [TextFormatPatch.applyToFormula] 로 글자 크기 · 색만 반영하고 id · 수식 조각을 그대로
     * 둔다(병합에서도 빠진다 — [mergeAdjacentSameFormat]).
     *
     * zero-length carrier Run(`text.isEmpty()`)은 `runStart in startOffset..endOffset` 로
     * 범위 판정한다 (양끝 포함) — 일반 Run 의 `[runStart, runEnd)` 반열림 판정과 다르다. 텍스트가
     * 없는 위치를 반열림 구간이 항상 범위 밖으로 흘려, 비어있지 않은 문단 선두의 carrier(Run
     * 경계 중간 Enter 가 남긴 것)가 범위 서식 적용에서 매번 제외되고 stale 서식으로 남아
     * `findRunAtOffset(0)` 조회·차기 offset 0 삽입과 어긋나는 결함을 막는다 (editor Spec §20.4).
     *
     * `startOffset == endOffset` 는 원칙적으로 NoOp 이지만, 문단 전체가 carrier 뿐이어서
     * (0, 0) 범위로 호출되는 경우(다중 문단 선택의 빈 중간 문단)에는 예외적으로 위 zero-length
     * 분기까지 진행해 patch 를 적용한다.
     */
    fun applyTextFormat(
        paragraph: Paragraph,
        startOffset: Int,
        endOffset: Int,
        patch: TextFormatPatch
    ): Paragraph {
        require(startOffset <= endOffset) {
            "startOffset ($startOffset) must be <= endOffset ($endOffset)"
        }
        if (startOffset == endOffset && paragraph.runs.none { it.text.isEmpty() }) return paragraph

        var cumulativeOffset = 0
        val splitRuns = mutableListOf<Run>()

        for (currentRun in paragraph.runs) {
            val runStart = cumulativeOffset
            val runEnd = cumulativeOffset + currentRun.text.length

            if (currentRun.text.isEmpty()) {
                // zero-length carrier — 분할 대상 텍스트가 없으므로 위치 포함 여부만 판정한다.
                if (runStart in startOffset..endOffset) {
                    splitRuns.add(
                        Run(id = currentRun.id, text = "", format = patch.applyTo(currentRun.format), formula = null)
                    )
                } else {
                    splitRuns.add(currentRun)
                }
            } else if (runEnd <= startOffset || runStart >= endOffset) {
                // Run 이 적용 범위 밖 — 변경 없음.
                splitRuns.add(currentRun)
            } else {
                // Run 이 적용 범위와 겹침 — 최대 3 분할 (before / target / after).
                val localStart = (startOffset - runStart).coerceAtLeast(0)
                val localEnd = (endOffset - runStart).coerceAtMost(currentRun.text.length)

                if (localStart > 0) {
                    splitRuns.add(currentRun.slice(0, localStart, RunId.generate()))
                }
                val target = currentRun.slice(localStart, localEnd)
                // 수식 Run 은 글자 크기 · 색만 바꾼다(ADR-0281)
                val patched = if (target.isFormula) patch.applyToFormula(target.format) else patch.applyTo(target.format)
                splitRuns.add(target.withFormat(patched))
                if (localEnd < currentRun.text.length) {
                    splitRuns.add(currentRun.slice(localEnd, currentRun.text.length, RunId.generate()))
                }
            }

            cumulativeOffset = runEnd
        }

        // 인접 동일 format Run 병합.
        val mergedRuns = mergeAdjacentSameFormat(splitRuns)

        return Paragraph(
            id = paragraph.id,
            format = paragraph.format,
            runs = mergedRuns
        )
    }

    /**
     * 인접 Run 의 format 이 정확히 동일하면 텍스트 concat + 단일 Run 으로 병합 (spec §4.3.1).
     *
     * 수식 Run 은 병합하지 않는다 — 1 자 원자라 이웃 텍스트와 합치면 수식 조각이 사라진다.
     *
     * 병합된 Run 의 id 는 head Run 의 id 를 보존합니다.
     */
    fun mergeAdjacentSameFormat(runs: List<Run>): List<Run> {
        if (runs.size < 2) return runs.toList()

        val merged = mutableListOf<Run>()
        var pendingRun = runs[0]

        for (i in 1 until runs.size) {
            val nextRun = runs[i]
            if (pendingRun.format == nextRun.format && !pendingRun.isFormula && !nextRun.isFormula) {
                pendingRun = Run(
                    id = pendingRun.id,
                    text = pendingRun.text + nextRun.text,
                    format = pendingRun.format,
                    formula = null
                )
            } else {
                merged.add(pendingRun)
                pendingRun = nextRun
            }
        }
        merged.add(pendingRun)
        return merged.toList()
    }

    /**
     * paragraph 를 [charOffset] 위치에서 두 paragraph 로 split.
     *
     * # 결과 paragraph 시그니처
     *
     * - **leftPart** : 원본 [Paragraph.id] 승계, 원본 [Paragraph.format] 보존, runs = paragraph
     *   의 [0, charOffset) 에 해당하는 Run subset.
     * - **rightPart** : [ParagraphId.generate] 로 새 발급, 원본 [Paragraph.format] 보존,
     *   runs = paragraph 의 [charOffset, end) 에 해당하는 Run subset.
     *
     * # Run 분할 정책
     *
     * Run 분할은 레이아웃 엔진의 문단 범위 추출과 같은 공용 산식 [splitRunsAtCharOffset] 이 맡는다
     * — Run 경계와 정확히 일치하면 그 Run 은 한 쪽에 통째로(RunId 보존), Run 중간이면 두 Run 으로
     * 나누고 새 RunId 2 개를 발급한다(Paragraph.init 의 I-PA2 유일성).
     *
     * 분할 위치 규칙은 [RunSplitBoundary.CodeUnit] 이다 — 편집 엔진의 문자 단위 연산(커서 좌우 이동 ·
     * 한 글자 삭제)이 UTF-16 코드 유닛 한 칸 단위라, 분할도 받은 offset 그대로 가른다. 서로게이트
     * 쌍 보정을 이 함수에만 켜면 흐름 범위 삭제의 접합점(보정 전 offset)이 실제 접합 위치와 한 칸
     * 어긋난다.
     *
     * # 빈 paragraph 분할
     *
     * paragraph 가 빈 [Paragraph.runs] (`runs.isEmpty()`) 이면 charOffset 은 0 만 허용되며
     * leftPart / rightPart 모두 빈 runs 의 paragraph 가 됩니다. charOffset != 0 인 경우
     * fail-loud ([IllegalArgumentException]).
     *
     * # paragraph boundary 케이스 (charOffset == 0 / charOffset == paragraphLength)
     *
     * - charOffset == 0 → 길이 > 0 인 Run 은 전부 rightPart 로 (`runStart >= 0`); **선두
     *   zero-length Run 은 첫 arm `runEnd <= charOffset` (`0 <= 0`) 으로 leftPart 에 귀속**된다.
     * - charOffset == paragraphLength → leftPart 의 runs = 원본 runs 전체 (말미 zero-length Run
     *   도 같은 첫 arm 으로 leftPart 귀속), rightPart 의 runs = empty.
     *
     * @param paragraph 분할 대상 [Paragraph].
     * @param charOffset paragraph 안 split 위치 (`0 <= charOffset <= paragraphLength`).
     * @return Pair<leftPart, rightPart>.
     */
    fun splitAt(
        paragraph: Paragraph,
        charOffset: Int
    ): Pair<Paragraph, Paragraph> {
        val paragraphLength = paragraph.runs.sumOf { it.text.length }
        require(charOffset in 0..paragraphLength) {
            "charOffset $charOffset out of paragraph range [0, $paragraphLength] " +
                "(paragraph=${paragraph.id.raw})"
        }

        val (leftRuns, rightRuns) = splitRunsAtCharOffset(paragraph.runs, charOffset, RunSplitBoundary.CodeUnit)

        val leftPart = Paragraph(
            id = paragraph.id,
            format = paragraph.format,
            runs = leftRuns
        )
        val rightPart = Paragraph(
            id = ParagraphId.generate(),
            format = paragraph.format,
            runs = rightRuns
        )
        return leftPart to rightPart
    }
}
