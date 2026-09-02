package com.starpiece.docunote.domain.layout.model

import com.starpiece.docunote.domain.document.model.Run

/**
 * 줄 바꿈 계산 결과
 *
 * 하나의 Paragraph를 여러 줄로 분할한 레이아웃 정보.
 * ILineBreaker.calculateLineLayout()의 반환 타입.
 *
 * 설계 결정:
 * - data class 사용: 순수 데이터 전달 객체이므로 data class가 적합 (equals, hashCode, copy 자동 생성)
 * - 줄 수가 적으므로 (대부분 1~20줄) 순차 탐색이 충분
 *
 * # `totalHeight` 계약
 *
 * `totalHeight == lines.sumOf { it.lineHeight }` — [ILineBreaker] 구현체가 지켜야 하는 불변식.
 * [com.starpiece.docunote.domain.layout.LayoutEngine.computePageTextSlice] 를 포함한 부분 높이
 * 산출(`computeParagraphPartialHeight`)이 `lines[].lineHeight` 합산에 의존하고, 문단 통째 표시
 * (advance)는 이 필드로 진행하므로, 두 경로가 같은 답을 내려면 이 동치가 반드시 성립해야 한다.
 *
 * @property paragraphId Paragraph UUID
 * @property lines 각 줄의 레이아웃 정보 (순서 보장)
 * @property totalHeight 모든 줄 높이 합산 (EMU, lineSpacing 적용 후) — `lines.sumOf { it.lineHeight }`
 *                        와 정확히 일치해야 하는 계약값 (위 "totalHeight 계약" 참조)
 *
 * @see com.starpiece.docunote.domain.layout.ILineBreaker
 * @see LineInfo
 * @see LineSegment
 */
data class ParagraphLineLayout(
    val paragraphId: String,
    val lines: List<LineInfo>,
    val totalHeight: Long
) {
    /** 총 줄 수 */
    val lineCount: Int get() = lines.size

    /**
     * Paragraph offset을 **포함하는** line 을 찾는다 — caret X 좌표 산출
     * ([com.starpiece.docunote.domain.layout.LayoutEngineImpl.resolveCaretPosition]) 전용.
     *
     * 각 줄의 segment들의 문자 수를 누적하여 offset이 속하는 줄을 찾는다.
     * 줄 수가 적으므로 (대부분 1~20줄) 순차 탐색이 충분하다.
     *
     * fit 경계·표시 슬라이스가 쓰는 char→line **경계** 스냅(line 을 완결/미완결로 가르는
     * 절단)은 이 메서드가 아니라 [findLineBoundaryIndex] 가 유일하게 정의한다 — 이 메서드는
     * "offset 이 어느 line 안에 있는가" 를 답하고, [findLineBoundaryIndex] 는 "offset 이전에
     * 몇 개 line 이 완결됐는가" 를 답해 반환값의 의미 자체가 다르다.
     *
     * @param paragraphOffset Paragraph 내 문자 offset (0-based)
     * @return 줄 인덱스 (0-based), 찾지 못하면 마지막 줄 인덱스
     */
    fun findLineIndexForOffset(paragraphOffset: Int): Int {
        var accumulatedOffset = 0
        for ((index, line) in lines.withIndex()) {
            val lineCharCount = line.segments.sumOf { it.endOffset - it.startOffset }
            if (paragraphOffset < accumulatedOffset + lineCharCount) {
                return index
            }
            accumulatedOffset += lineCharCount
        }
        return (lines.size - 1).coerceAtLeast(0)
    }

    /**
     * charOffset 이전(포함)에서 완결되는 line 의 개수 — 곧 "첫 미완결 line 의 index".
     *
     * `endCharOffset <= charOffset` 인 [lines] 의 개수를 반환한다. [lines] 는 line index 순으로
     * `endCharOffset` 이 단조 비감소이므로, 첫 미완결 line 을 만나면 순회를 종료해도 결과가
     * 같다. 전 line 이 완결되면([lines] 가 비었거나 마지막 line 도 완결) [lines].size.
     *
     * [findLineIndexForOffset] 이 charOffset 을 "포함하는" line 을 찾는 것과 달리, 이 메서드는
     * "완결" 기준의 line 경계 index 자체를 낸다 — char 범위의 절단 경계를 그 절단이 놓인
     * line 이 아니라 그 line 의 앞/뒤 경계로 정규화할 때 쓰인다 (line 경계와 정확히 일치하지
     * 않는 char 경계를, 경계를 그은 쪽 line 격자의 line 경계로 스냅).
     *
     * fit 생산측
     * ([com.starpiece.docunote.domain.layout.LayoutEngineImpl.computeFitRangeForViewport] —
     * viewport 시작 문단의 시작 line lookup)과 표시 슬라이스 소비측(
     * [com.starpiece.docunote.domain.layout.LayoutEngineImpl] 의 `buildParagraphSliceEntries`)의
     * **유일한** char→line 경계 변환이다 — 반환값이 [lines].size 이면 이 문단은 이 격자에서
     * 시작할 line 이 없는 **말미 경계**다.
     *
     * @param charOffset paragraph 안 0-based char offset
     * @return charOffset 이전(포함)에서 완결되는 line 수 — `0..`[lines]`.size`
     */
    fun findLineBoundaryIndex(charOffset: Int): Int {
        var count = 0
        for (line in lines) {
            if (line.endCharOffset > charOffset) break
            count++
        }
        return count
    }

    /**
     * [findLineBoundaryIndex] 결과의 말미 경계 정규화 — 반환값이 [lines].size(이 문단은 이
     * 격자에서 시작할 line 이 없는 말미 경계)면 `null`.
     *
     * 말미 경계 판별("경계 index 가 `lines.size` 다")은 [lines] 를 소유한 본 클래스의 지식이다.
     * 감지 경로([com.starpiece.docunote.domain.layout.LayoutEngineImpl] 의 이음매 불일치 감지)가
     * 이 메서드를 쓰고, fit arm(`computeFitRangeForViewport`)은 비지역 continue 가 필요해 raw
     * [findLineBoundaryIndex] + `>= lines.size` 검사를 직접 수행한다 — 정규화(말미면 다음 문단
     * 선두)의 정의만 이 메서드가 소유한다.
     *
     * @param charOffset paragraph 안 0-based char offset
     * @return charOffset 이전(포함)에서 완결되는 line 수 (`0..`[lines]`.size - 1`), 말미
     *         경계면 `null`
     */
    fun findLineBoundaryIndexOrNull(charOffset: Int): Int? =
        findLineBoundaryIndex(charOffset).takeIf { it < lines.size }

    /**
     * 특정 줄의 시작 Y 오프셋 (EMU, Paragraph 상단 기준)
     *
     * 0번째 줄부터 lineIndex-1번째 줄까지의 lineHeight를 합산한다.
     *
     * @param lineIndex 줄 인덱스 (0-based)
     * @return Y 오프셋 (EMU)
     */
    fun getLineTopOffset(lineIndex: Int): Long {
        var y = 0L
        for (i in 0 until lineIndex.coerceIn(0, lines.size)) {
            y += lines[i].lineHeight
        }
        return y
    }
}

/**
 * 단일 줄의 레이아웃 정보
 *
 * Paragraph 내 한 줄의 위치, 크기, 포함된 Run 조각들을 기술한다.
 *
 * # endCharOffset
 *
 * Page-First Domain Model 의 LayoutEngine 가 char-level boundary 검출
 * (LayoutEngine spec §3.4 의 `computeFitRange(P)`) 시 사용하는 paragraph-안 char
 * offset (exclusive). spec 의 의사코드가 `paragraphLineLayout.lines[lineIdx].endCharOffset`
 * 을 직접 인용하므로 LineInfo 필드 자체로 노출.
 *
 * 산출 정책 (AndroidLineBreaker / DefaultLineBreaker):
 * - 첫 line: `lines[0].endCharOffset = lines[0].segments.sumOf { it.length }`
 * - 후속 line: `lines[i].endCharOffset = lines[i-1].endCharOffset + lines[i].segments.sumOf { it.length }`
 * - 빈 paragraph (segments 0 인 단일 빈 line): `endCharOffset = 0`
 *
 * 산출 비용: O(N) 1-pass (segment.endOffset - segment.startOffset 합산만 추가).
 *
 * @property lineIndex 0-based 줄 인덱스
 * @property segments 이 줄에 포함된 Run 조각들 (왼쪽 -> 오른쪽 순서)
 * @property lineHeight 이 줄의 높이 (EMU, lineSpacing 적용 후)
 * @property baselineOffset 이 줄의 baseline 오프셋 (EMU, 줄 top 기준)
 * @property width 이 줄의 실제 텍스트 너비 (EMU)
 * @property endCharOffset 이 line 끝의 paragraph-안 char offset (exclusive, 0-based) —
 *                          LayoutEngine `computeFitRange(P)` 의 char-level boundary 위치 산출에 사용.
 *                          char-level boundary 산출에 사용.
 *
 * @see LineSegment
 * @see com.starpiece.docunote.domain.layout.LayoutEngine
 * @see <a href="/Docs/Specs/layout-engine/docunote-layout-engine-spec">LayoutEngine Spec §3.4</a>
 */
data class LineInfo(
    val lineIndex: Int,
    val segments: List<LineSegment>,
    val lineHeight: Long,
    val baselineOffset: Long,
    val width: Long,
    val endCharOffset: Int
)

/**
 * 줄 내 Run 조각
 *
 * Run이 줄 경계에서 분할될 수 있으므로, 원본 Run의 일부를 표현한다.
 * 예: "Hello World"가 "Hello " (줄 1) + "World" (줄 2)로 분할.
 *
 * startOffset/endOffset는 원본 Run.text 내의 인덱스이다.
 *
 * 설계 결정:
 * - run 필드는 원본 Run 참조: Run 복사 비용 절감, 서식 정보 직접 접근 가능
 *
 * @property run 원본 Run 참조
 * @property startOffset Run.text 내 시작 offset (inclusive)
 * @property endOffset Run.text 내 끝 offset (exclusive)
 * @property widthEMU 이 조각의 너비 (EMU)
 *
 * @see LineInfo
 */
data class LineSegment(
    val run: Run,
    val startOffset: Int,
    val endOffset: Int,
    val widthEMU: Long
) {
    /** 이 세그먼트의 텍스트 */
    val text: String get() = run.text.substring(startOffset, endOffset)

    /** 이 세그먼트의 문자 수 */
    val length: Int get() = endOffset - startOffset
}
