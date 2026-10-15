package com.starpiece.docunote.domain.document

import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId

/**
 * Run 을 가로질러 가를 때 분할 위치를 정하는 규칙 — [splitRunsAtCharOffset] 의 호출자가 고른다.
 *
 * 두 엔진이 같은 Run 분할 산식을 쓰되 분할 위치 규칙만 다르다. 편집 엔진의 문자 단위 연산(커서
 * 좌우 이동 · 한 글자 삭제 · 문단 분할)은 UTF-16 코드 유닛 한 칸 단위라 분할도 받은 offset
 * 그대로 가르고, 격상의 문단 범위 추출은 깨진 문자를 만들지 않도록 서로게이트 쌍을 보존한다.
 */
internal enum class RunSplitBoundary {
    /** 받은 코드 유닛 offset 그대로 가른다 — 편집 엔진의 문단 분할. */
    CodeUnit,

    /** offset 이 서로게이트 쌍 한가운데면 쌍 앞으로 한 칸 당긴다([adjustForSurrogatePair]) — 격상의 문단 범위 추출. */
    SurrogatePairSafe
}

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
 * 검사하고, 격상의 문단 범위 추출은 검증된 [com.starpiece.docunote.domain.document.model.FlowRange]
 * 만 넘긴다).
 *
 * @param runs 분할 대상 Run 시퀀스.
 * @param charOffset 문단 안 char offset.
 * @param boundary Run 을 가로지를 때의 분할 위치 규칙.
 * @return Pair(좌측 Run 목록, 우측 Run 목록).
 */
internal fun splitRunsAtCharOffset(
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
