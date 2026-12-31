package com.starpiece.typen.core.layout.model

import com.starpiece.typen.core.document.model.FormulaPiece
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.TextFormat

/**
 * 줄 바꿈 계산 결과
 *
 * 하나의 Paragraph를 여러 줄로 분할한 레이아웃 정보.
 * ILineBreaker.calculateLineLayout()의 반환 타입 — 줄 분할 · 높이는 줄바꿈기가 정하고, 줄마다의
 * 가로 배치([LineInfo.startX] · [LineInfo.justifyGap] · [LineInfo.justifyUnitStarts])는
 * [com.starpiece.typen.core.layout.engine.LineHorizontalPlacement] 가 덧붙인다.
 *
 * 설계 결정:
 * - data class 사용: 순수 데이터 전달 객체이므로 data class가 적합 (equals, hashCode, copy 자동 생성)
 * - 줄 수가 적으므로 (대부분 1~20줄) 순차 탐색이 충분
 *
 * # `totalHeight` 계약
 *
 * `totalHeight == lines.sumOf { it.lineHeight }` — [ILineBreaker] 구현체가 지켜야 하는 불변식.
 * [com.starpiece.typen.core.layout.LayoutEngine.computePageTextSlice] 를 포함한 부분 높이
 * 산출(`computeParagraphPartialHeight`)이 `lines[].lineHeight` 합산에 의존하고, 문단 통째 표시
 * (advance)는 이 필드로 진행하므로, 두 경로가 같은 답을 내려면 이 동치가 반드시 성립해야 한다.
 *
 * @property paragraphId Paragraph UUID
 * @property lines 각 줄의 레이아웃 정보 (순서 보장)
 * @property totalHeight 모든 줄 높이 합산 (EMU, lineSpacing 적용 후) — `lines.sumOf { it.lineHeight }`
 *                        와 정확히 일치해야 하는 계약값 (위 "totalHeight 계약" 참조)
 *
 * @see com.starpiece.typen.core.layout.ILineBreaker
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
     * ([com.starpiece.typen.core.layout.LayoutEngineImpl.resolveCaretPosition]) 전용.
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
     * (`PageLayoutMetrics.computeFitRangeForViewport` —
     * viewport 시작 문단의 시작 line lookup)과 표시 슬라이스 소비측(
     * `PageLayoutMetrics.buildParagraphSliceEntries`)의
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
     * 감지 경로([com.starpiece.typen.core.layout.LayoutEngineImpl] 의 이음매 불일치 감지)가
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
     * lineIndex 줄의 시작 char offset — paragraph 안 0-based.
     *
     * lineIndex == 0 이면 0, 아니면 `lines[lineIndex - 1].endCharOffset`.
     *
     * 이 값과 [lineEndCaretOffset] 은 `hitTestInLineLayout`(Step 3) · `resolveCaretPosition`
     * (Step 3) · `computeLineRectsInRange`(viewport 시작 line 의 char start offset 산출)에 세
     * 벌로 복제됐던 같은 산식을 접은 단일 정의다 — 세 소비 지점 모두 이 메서드 호출로 치환됐다.
     *
     * @param lineIndex 줄 인덱스 (0-based)
     * @return 그 줄의 시작 char offset
     */
    fun lineStartCharOffset(lineIndex: Int): Int =
        if (lineIndex == 0) 0 else lines[lineIndex - 1].endCharOffset

    /**
     * lineIndex 줄의 segment 문자 수 — `endCharOffset - lineStartCharOffset(lineIndex)`.
     *
     * [LineInfo.endCharOffset] 이 그 줄까지 segment 문자수 누적과 같다는 전제([LineInfo] 클래스
     * KDoc "산출 정책")에서, 이 값은 그 줄 자체의 segment 문자수와 같다.
     *
     * @param lineIndex 줄 인덱스 (0-based)
     * @return 그 줄의 segment 문자 수 (0 이면 빈 줄)
     */
    private fun lineCharCount(lineIndex: Int): Int =
        lines[lineIndex].endCharOffset - lineStartCharOffset(lineIndex)

    /**
     * offset 이 비말단·비공 줄의 [LineInfo.endCharOffset] 인지를 판정하는 정규화 술어 — wrap
     * 경계 upstream affinity 정의의 단일 정의처.
     *
     * [findLineIndexForOffset] 이 그 offset 을 사상하는 줄(Downstream, `d`)의 **앞** 줄부터 거슬러
     * 올라가며, 0자 줄(다음 문자를 하나도 담지 않아 그 자체로는 wrap 경계가 아닌 줄)을
     * 건너뛴다. 거슬러 올라간 줄이 존재하고 그 줄의 `endCharOffset` 이 정확히 이 offset 과
     * 같으면 그 줄 인덱스를, 아니면(offset 이 말단이거나 줄 내부이거나 문단 첫 offset
     * 이거나) `null` 을 낸다.
     *
     * @param offset paragraph 안 0-based char offset
     * @return upstream 으로 그려질 수 있는 비말단·비공 줄의 인덱스, 없으면 `null`
     */
    fun upstreamLineIndexOrNull(offset: Int): Int? {
        val downstreamIndex = findLineIndexForOffset(offset)
        var candidate = downstreamIndex - 1
        while (candidate >= 0 && lineCharCount(candidate) == 0) {
            candidate--
        }
        return if (candidate >= 0 && lines[candidate].endCharOffset == offset) candidate else null
    }

    /**
     * offset 을 [affinity] 축에 따라 시각 라인 인덱스로 사상한다 — wrap 경계 char→line 사상의
     * 프로덕션 진입점.
     *
     * [CursorAffinity.Upstream] 이고 [upstreamLineIndexOrNull] 이 값을 내면 그 줄, 아니면(무효한
     * upstream 요청 포함) [findLineIndexForOffset] 의 Downstream 원시 사상으로 접힌다.
     *
     * @param offset paragraph 안 0-based char offset
     * @param affinity 그 offset 을 그릴 축
     * @return offset 이 놓인 시각 라인 인덱스 (0-based)
     */
    fun resolveLineIndex(offset: Int, affinity: CursorAffinity): Int =
        if (affinity == CursorAffinity.Upstream) {
            upstreamLineIndexOrNull(offset) ?: findLineIndexForOffset(offset)
        } else {
            findLineIndexForOffset(offset)
        }

    /**
     * lineIndex·offset 쌍에서 [CursorAffinity] 1비트를 압축한다 — 생산 시점 압축 규칙의 단일
     * 정의.
     *
     * `lineIndex` 가 그 offset 의 [upstreamLineIndexOrNull] 과 같으면 [CursorAffinity.Upstream],
     * 아니면 [CursorAffinity.Downstream].
     *
     * @param lineIndex 그 offset 이 실제로 그려진 시각 라인 인덱스
     * @param offset paragraph 안 0-based char offset
     * @return 그 (lineIndex, offset) 쌍이 표현하는 affinity
     */
    fun affinityForLine(lineIndex: Int, offset: Int): CursorAffinity =
        if (upstreamLineIndexOrNull(offset) == lineIndex) CursorAffinity.Upstream else CursorAffinity.Downstream

    /**
     * lineIndex 줄 위에 그려지는 마지막 caret offset — `lines[lineIndex].endCharOffset` 그대로.
     *
     * 말단·비말단을 가리지 않는다 — 비말단 줄의 그 자리는 [CursorAffinity.Upstream] 커서로
     * 표현되므로 값 자체에 clamp 가 필요 없다. I-EE8 (editor Spec §23.4) 의 코드 정의처다.
     *
     * @param lineIndex 줄 인덱스 (0-based)
     * @return 그 줄의 `endCharOffset`
     * @see <a href="docs/Specs/editor/editor-spec.md">Editor Spec §23.4</a>
     */
    fun lineEndCaretOffset(lineIndex: Int): Int = lines[lineIndex].endCharOffset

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
 * 산출 정책 (LineBreaker):
 * - 첫 line: `lines[0].endCharOffset = lines[0].segments.sumOf { it.length }`
 * - 후속 line: `lines[i].endCharOffset = lines[i-1].endCharOffset + lines[i].segments.sumOf { it.length }`
 * - 빈 paragraph (segments 0 인 단일 빈 line): `endCharOffset = 0`
 *
 * 산출 비용: O(N) 1-pass (segment.endOffset - segment.startOffset 합산만 추가).
 *
 * # `width` 와 contentWidthEmu
 *
 * 강제 1문자 line(폭이 0 인 contentArea 에서도 최소 1문자를 배치하는 정책)의 [width] 는
 * `contentWidthEmu` 를 넘을 수 있다 — [ILineBreaker] 구현체가 지켜야 하는 계약이며, 적중
 * 게이트의 텍스트 extent(줄 상자 `[startX, startX + visualWidth)` 의 합집합)가 이 값을 그대로 소비한다.
 *
 * # 가로 배치 필드
 *
 * [startX] · [justifyGap] · [justifyUnitStarts] 는 [ILineBreaker] 가 아니라 도메인의
 * [com.starpiece.typen.core.layout.engine.LineHorizontalPlacement] 가 채운다 — 줄바꿈기가
 * 낸 줄에 문단 정렬 · 첫 줄 들여쓰기를 적용한 결과이며, 렌더러와 레이아웃 질의(caret · 선택 ·
 * hit test · 상하 이웃 · 적중 게이트)가 같은 값을 소비한다. 기본값(0 · 빈 목록)은 왼쪽 정렬 ·
 * 들여쓰기 0 과 같은 배치다.
 *
 * @property lineIndex 0-based 줄 인덱스
 * @property segments 이 줄에 포함된 Run 조각들 (왼쪽 -> 오른쪽 순서)
 * @property lineHeight 이 줄의 높이 (EMU, lineSpacing 적용 후)
 * @property baselineOffset 이 줄의 baseline 오프셋 (EMU, 줄 top 기준 — [leading] 을 포함한다)
 * @property width 이 줄의 segment 폭 합 (EMU) — 들여쓰기 · 양쪽 정렬 간격을 포함하지 않는다
 * @property endCharOffset 이 line 끝의 paragraph-안 char offset (exclusive, 0-based) —
 *                          LayoutEngine `computeFitRange(P)` 의 char-level boundary 위치 산출에 사용.
 * @property leading 줄 간격 배수로 늘어난 공간 (EMU, 0 이상) — 줄 박스 위쪽에 놓여 글자가 줄 박스
 *                   아래쪽에 붙는다. 줄 간격 1.0 이하이면 0
 * @property startX 줄의 첫 글자가 시작하는 X (contentArea-local EMU) — 첫 줄 들여쓰기와 정렬 오프셋의 합
 * @property justifyGap 양쪽 정렬 분배 단위 사이에 더하는 간격 (EMU, 0 이상) — 양쪽 정렬 비말단 줄에서만 0 보다 크다
 * @property justifyUnitStarts 간격이 앞에 들어가는 분배 단위의 줄 안 시작 offset 들 (0 제외, 오름차순) —
 *                             [justifyGap] 이 0 이면 빈 목록
 *
 * @see LineSegment
 * @see com.starpiece.typen.core.layout.LayoutEngine
 * @see <a href="docs/Specs/layout-engine/layout-engine-spec.md">LayoutEngine Spec §3.4</a>
 */
data class LineInfo(
    val lineIndex: Int,
    val segments: List<LineSegment>,
    val lineHeight: Long,
    val baselineOffset: Long,
    val width: Long,
    val endCharOffset: Int,
    val leading: Long = 0L,
    val startX: Long = 0L,
    val justifyGap: Long = 0L,
    val justifyUnitStarts: List<Int> = emptyList()
) {
    /**
     * 줄이 화면에 차지하는 폭 (EMU) — [width] + [justifyGap] × 간격 수. 양쪽 정렬 비말단 줄이면
     * 가용 폭과 같다(간격의 정수 나눗셈 나머지만큼 작을 수 있다).
     */
    val visualWidth: Long get() = width + justifyGap * justifyUnitStarts.size
}

/**
 * 줄 내 Run 조각
 *
 * Run이 줄 경계에서 분할될 수 있으므로, 원본 Run의 일부를 표현한다.
 * 예: "Hello World"가 "Hello " (줄 1) + "World" (줄 2)로 분할.
 *
 * 문서 엔티티를 담지 않고 그 Run 의 값만 싣는다 — 렌더링이 이 결과를 받아 그린다. [runText] 는 Run 이 가진 문자열
 * 참조를 그대로 넘긴 것이라 복사가 없다. startOffset/endOffset 는 [runText] 안의 인덱스이다.
 *
 * @property runId 이 조각이 속한 Run
 * @property format 그 Run 의 문자 서식
 * @property runText 그 Run 의 텍스트 전체 — 이 조각의 글은 [text]
 * @property startOffset [runText] 안 시작 offset (inclusive)
 * @property endOffset [runText] 안 끝 offset (exclusive)
 * @property widthEMU 이 조각의 너비 (EMU)
 * @property formula 수식 자리의 상자 — 수식 Run 의 조각(길이 1)이면 그 상자, 텍스트 조각이면 null. 줄바꿈 시점에 한 번
 *   정해 hit · 렌더가 다시 판정하지 않는다. 수식 조각의 [widthEMU] 는 상자의 advance 와 같다
 * @property formulaPiece 수식 Run 의 조각이면 그 수식 — 저장 결과가 없을 때 렌더가 자리 표지를 그리는 원문. 텍스트 조각이면 null
 *
 * @see LineInfo
 */
data class LineSegment(
    val runId: RunId,
    val format: TextFormat,
    val runText: String,
    val startOffset: Int,
    val endOffset: Int,
    val widthEMU: Long,
    val formula: FormulaBox? = null,
    val formulaPiece: FormulaPiece? = null
) {
    /** 이 세그먼트의 텍스트 */
    val text: String get() = runText.substring(startOffset, endOffset)

    /** 이 세그먼트의 문자 수 */
    val length: Int get() = endOffset - startOffset
}
