package com.starpiece.docunote.domain.layout.engine

import com.starpiece.docunote.domain.document.flowSegmentsBetween
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.layout.model.CursorAffinity
import com.starpiece.docunote.domain.layout.model.PageTextSlice
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.SelectionFragment

/**
 * 선택 경계 질의 — 선택 구간을 표시 페이지별 줄 사각형 fragment 로 산출한다 (LayoutEngine Spec §10.2 —
 * 책임 I). PermanentPage 흐름 경계를 넘는 선택은 흐름마다 나눠 이어 붙인다.
 */
internal class SelectionGeometry(
    private val metrics: PageLayoutMetrics,
    private val locator: ParagraphLocator,
    private val lineX: LineXGeometry
) {

    /**
     * LayoutEngine Spec §10.2 — selection (anchor + focus) → displayPage 별 selection rectangle list 산출.
     *
     * # 책임 (책임 I)
     *
     * `(startParagraphId, startCharOffset)` ~ `(endParagraphId, endCharOffset)` 범위의 selection 영역을
     * displayPage 별 [SelectionFragment] list 로 반환. paragraph 가 PermanentPage fit + 자식
     * EphemeralPage viewport 에 걸친 경우, 동일 paragraph 의 line 들이 두 displayPage 별로
     * 분할 — 각 displayPage 마다 별도 [SelectionFragment] 생성.
     *
     * # 알고리즘 (의사코드)
     *
     * ```
     * 1. start / end ParagraphLocation 식별 (findParagraphLocation, charOffset disambiguate)
     * 2. start.containingPermanentPage != end.containingPermanentPage → multi-PermanentPage selection 분기
     * 3. paraIdx (startParaIdx ~ endParaIdx) 순회:
     *    a. paragraph 의 selection char range 산출 (charStart, charEnd)
     *    b. paragraph 가 표시되는 displayPage list 산출 (findDisplayPagesForParaIndex)
     *    c. 각 displayPage 마다:
     *       - lineLayout 조회
     *       - viewport 안 line index 범위 (vpStartLine, vpEndLine)
     *       - selection char range 와 viewport line range 의 교차 line 별 RectEMU 산출
     *       - fragmentsByPageId[displayPage.id] 에 추가
     * 4. document.pages 순서로 SelectionFragment list 빌드
     * ```
     *
     * # multi-page 정밀
     *
     * paragraph 가 두 displayPage (P fit + 자식 EphemeralPage) 에 걸친 경우, 동일 paragraph 의
     * line 들이 두 displayPage 의 viewport 별로 line 단위 분할. 각 displayPage 마다 viewport 안
     * 표시되는 line 들에 대해서만 selection rectangle 산출.
     *
     * # multi-PermanentPage selection
     *
     * selection 이 두 PermanentPage 에 걸친 경우 (예: 페이지 1 ~ 페이지 3), [resolveSelectionBoundsAcrossPermanentPages]
     * 위임. 각 PermanentPage 안에서 단일 PermanentPage selection 알고리즘 재귀 호출 (분기 종료 보장).
     *
     * # 캐시 활용 (책임 K — Tier 1 + Tier 3)
     *
     * - **Tier 1** (lineLayout): paragraph 별 [PageLayoutMetrics.getOrComputeLineLayout].
     * - **Tier 3** (boundaryMetric): PermanentPage 별 [PageLayoutMetrics.ensurePageBoundaryMetric].
     * - **신규 캐시 0**: 매번 lookup.
     *
     * # 빈 paragraph 처리
     *
     * 빈 paragraph 도 단일 빈 line 보유 → [computeLineRectsInRange] 가 빈 segments 의 line 에서
     * 빈 list 반환. selection 시각상 0 너비 — 정상 동작.
     *
     * @param document 입력 Document
     * @param startParagraphId selection 시작 paragraph
     * @param startCharOffset selection 시작 paragraph 안 char offset (0-based)
     * @param endParagraphId selection 끝 paragraph
     * @param endCharOffset selection 끝 paragraph 안 char offset (0-based, exclusive)
     * @return displayPage 별 [SelectionFragment] list (Document.pages 순서). selection 이 비어있거나
     *         paragraph 미발견 시 빈 list.
     */
    fun resolveSelectionBounds(
        document: Document,
        startParagraphId: ParagraphId,
        startCharOffset: Int,
        endParagraphId: ParagraphId,
        endCharOffset: Int
    ): List<SelectionFragment> {
        // Step 1 — start / end ParagraphLocation 식별 (charOffset disambiguate)
        // 선택 산출은 affinity 를 받지 않는다 — 축이 도달하지 않는 경로라 Downstream 을
        // 명시한다(ADR-0107 5항).
        val startLocation = locator.findParagraphLocation(
            document, startParagraphId, startCharOffset, CursorAffinity.Downstream
        ) ?: return emptyList()
        val endLocation = locator.findParagraphLocation(document, endParagraphId, endCharOffset, CursorAffinity.Downstream)
            ?: return emptyList()

        // Step 2 — multi-PermanentPage selection 분기
        if (startLocation.containingPermanentPage.id != endLocation.containingPermanentPage.id) {
            return resolveSelectionBoundsAcrossPermanentPages(
                document = document,
                startLocation = startLocation,
                startCharOffset = startCharOffset,
                endLocation = endLocation,
                endCharOffset = endCharOffset
            )
        }

        // 동일 PermanentPage 안 selection — start / end paragraph 순서 검증
        val parentPermanentPage = startLocation.containingPermanentPage
        val startParaIndex = startLocation.paraIndexInPermanentPage
        val endParaIndex = endLocation.paraIndexInPermanentPage
        if (startParaIndex > endParaIndex) {
            // 사용자가 역순으로 selection 시도 — 빈 결과 (정상화 책임은 Editor 영역).
            return emptyList()
        }

        // Step 3 — displayPage 별 RectEMU list 누적
        val fragmentsByPageId = LinkedHashMap<PageId, MutableList<RectEMU>>()
        // displayPage 당 슬라이스 재구성을 1회로 묶는 호출 스코프 로컬 캐시 (엔진 Tier 캐시 신설
        // 아님 — 위 "캐시 활용" 절의 "신규 캐시 0" 은 엔진 캐시 계열을 뜻한다). paraIndex ×
        // displayPage 이중 루프에서 같은 displayPage 의 슬라이스를 문단 수만큼 반복 재구성하면
        // buildParagraphSliceEntries 의 O(구간 길이) 순회가 선택 문단 수만큼 곱해져 O(n²) 이 된다.
        val sliceByPage = HashMap<PageId, PageTextSlice?>()
        for (paraIndex in startParaIndex..endParaIndex) {
            val paragraph = parentPermanentPage.flow.paragraphs[paraIndex]
            val paragraphTextLength = paragraph.runs.sumOf { it.text.length }

            // paragraph 의 selection char range 산출
            val charStart = if (paraIndex == startParaIndex) {
                startCharOffset.coerceIn(0, paragraphTextLength)
            } else {
                0
            }
            val charEnd = if (paraIndex == endParaIndex) {
                endCharOffset.coerceIn(0, paragraphTextLength)
            } else {
                paragraphTextLength
            }
            if (charStart >= charEnd && !(paraIndex == startParaIndex && paraIndex == endParaIndex && charStart == charEnd)) {
                // 빈 char range — caret-only 케이스가 아니라면 skip.
                if (charStart >= charEnd) continue
            }

            // paragraph 가 표시되는 displayPage list (한 paragraph 가 두 displayPage 에 분할 가능)
            val displayPagesForParagraph = locator.findDisplayPagesForParaIndex(
                document = document,
                parentPermanentPage = parentPermanentPage,
                paraIndex = paraIndex
            )

            for (displayPage in displayPagesForParagraph) {
                val contentArea = metrics.computeContentArea(displayPage.pageSettings)
                // getOrComputeLineLayout / LineLayoutCache.Key.contentWidthEmu 는 Long 폭을 받으므로
                // contentArea.width(Long) 를 narrow 없이 넘긴다.
                val lineLayout = metrics.getOrComputeLineLayout(paragraph, contentArea.width)

                // displayPage 의 viewport 안 line index 범위 + paragraph 시작 Y — computePageTextSlice
                // entry lookup (ADR-0036 단일 생산자). entry 부재(= 이 displayPage 에 이 paragraph 가
                // 표시되지 않음)는 selection 이 displayPage 를 순회하며 묻는 정상 입력이므로 skip
                // (caret 의 fail-loud 처분과 다르다 — §3.4).
                val slice = sliceByPage.getOrPut(displayPage.id) {
                    metrics.computePageTextSlice(document, displayPage.id)
                } ?: continue
                val entry = slice.entries.firstOrNull { it.paraIndex == paraIndex } ?: continue
                val viewportStartLine = entry.visibleLines.first
                val viewportEndLine = entry.visibleLines.last

                if (viewportStartLine > viewportEndLine) continue

                // selection char range 와 viewport line range 의 교차 line 별 RectEMU 산출
                val rects = computeLineRectsInRange(
                    lineLayout = lineLayout,
                    charStart = charStart,
                    charEnd = charEnd,
                    viewportStartLine = viewportStartLine,
                    viewportEndLine = viewportEndLine,
                    contentArea = contentArea,
                    paragraphTopInDisplay = entry.topYInContent
                )
                if (rects.isNotEmpty()) {
                    fragmentsByPageId.getOrPut(displayPage.id) { mutableListOf() }.addAll(rects)
                }
            }
        }

        // Step 4 — Document.pages 순서로 SelectionFragment list 빌드
        return document.pages
            .filter { it.id in fragmentsByPageId.keys }
            .map { page ->
                SelectionFragment(
                    pageId = page.id,
                    rects = fragmentsByPageId.getValue(page.id).toList()
                )
            }
    }

    /**
     * selection 이 두 PermanentPage 에 걸친 케이스 처리.
     *
     * # 책임
     *
     * selection 이 두 PermanentPage 에 걸친 경우 (예: 페이지 1 ~ 페이지 3), 그 범위를
     * [Document.flowSegmentsBetween] 로 흐름(PermanentPage)별 구간으로 나눈 뒤, 구간마다 동일
     * PermanentPage selection 알고리즘 (`resolveSelectionBounds`) 을 재귀 호출하여 displayPage 별
     * [SelectionFragment] list 를 통합 반환한다.
     *
     * # 무한 루프 차단
     *
     * 각 구간의 시작/끝 문단은 그 구간의 owner 안에서만 나오므로, 재귀 호출은 항상 동일
     * PermanentPage selection 분기(`startLocation.containingPermanentPage.id ==
     * endLocation.containingPermanentPage.id`)로만 진입한다 — 1-level 재귀로 자연 종료.
     *
     * @param document 입력 Document
     * @param startLocation selection 시작 ParagraphLocation
     * @param startCharOffset selection 시작 char offset
     * @param endLocation selection 끝 ParagraphLocation
     * @param endCharOffset selection 끝 char offset
     * @return PermanentPage 별 SelectionFragment list 통합. [Document.flowSegmentsBetween] 이
     *   `null`(owner 미해상 또는 역순 selection)이면 빈 list.
     */
    private fun resolveSelectionBoundsAcrossPermanentPages(
        document: Document,
        startLocation: ParagraphLocation,
        startCharOffset: Int,
        endLocation: ParagraphLocation,
        endCharOffset: Int
    ): List<SelectionFragment> {
        val startParagraphId =
            startLocation.containingPermanentPage.flow.paragraphs[startLocation.paraIndexInPermanentPage].id
        val endParagraphId =
            endLocation.containingPermanentPage.flow.paragraphs[endLocation.paraIndexInPermanentPage].id
        val segments = document.flowSegmentsBetween(
            startParagraphId = startParagraphId,
            startCharOffset = startCharOffset,
            endParagraphId = endParagraphId,
            endCharOffset = endCharOffset
        ) ?: return emptyList()

        return segments.flatMap { segment ->
            resolveSelectionBounds(
                document = document,
                startParagraphId = segment.owner.flow.paragraphs[segment.startParaIndex].id,
                startCharOffset = segment.startCharOffset,
                endParagraphId = segment.owner.flow.paragraphs[segment.endParaIndex].id,
                endCharOffset = segment.endCharOffset
            )
        }
    }

    /**
     * selection char range 와 viewport line range 의 교차 line 별 RectEMU 산출.
     *
     * # 책임
     *
     * paragraph 안 selection char range [charStart, charEnd) 와 displayPage viewport 의 line index
     * range [viewportStartLine, viewportEndLine] 의 교차에 대해, 각 line 마다 selection rectangle
     * (Page-local EMU) 빌드. 한 line 안 selection 시작 / 끝 X 좌표는 segment 누적 + 부분 폭 산출.
     *
     * # 알고리즘 (line 별 처리)
     *
     * 1. line 의 paragraph-안 char range [lineStartChar, lineEndChar) 산출.
     * 2. selection 과 line 의 char 교차 [intersectStart, intersectEnd) 산출.
     *    intersectStart = max(charStart, lineStartChar), intersectEnd = min(charEnd, lineEndChar).
     * 3. 교차가 비어있으면 (intersectStart >= intersectEnd) skip.
     * 4. line 안 segment 누적 X 산출:
     *    - intersectStart 가 속한 segment 까지 누적 + segment 안 부분 폭.
     *    - intersectEnd 가 속한 segment 까지 누적 + segment 안 부분 폭.
     * 5. RectEMU(left, top, right, bottom) 빌드 (line 의 viewport-local Y 기준 + paragraphTopInDisplay
     *    + contentArea.left/top 적용).
     *
     * # caret-only 케이스 (charStart == charEnd)
     *
     * 호출자 ([resolveSelectionBounds]) 가 사전 차단 — 본 helper 는 caret 케이스 처리 안 함
     * (selection 비어있음 = 빈 list 반환).
     *
     * @param lineLayout paragraph 의 line layout
     * @param charStart selection 시작 char offset (paragraph 안 0-based)
     * @param charEnd selection 끝 char offset (paragraph 안 0-based, exclusive)
     * @param viewportStartLine viewport 시작 line index (inclusive)
     * @param viewportEndLine viewport 끝 line index (inclusive)
     * @param contentArea displayPage 의 contentArea (Page-local EMU)
     * @param paragraphTopInDisplay paragraph 의 contentArea-local Y 시작 위치
     * @return line 별 RectEMU list (Page-local EMU). selection 교차 없으면 빈 list.
     */
    private fun computeLineRectsInRange(
        lineLayout: ParagraphLineLayout,
        charStart: Int,
        charEnd: Int,
        viewportStartLine: Int,
        viewportEndLine: Int,
        contentArea: RectEMU,
        paragraphTopInDisplay: Long
    ): List<RectEMU> {
        if (charStart >= charEnd) return emptyList()
        if (viewportStartLine > viewportEndLine) return emptyList()
        if (lineLayout.lines.isEmpty()) return emptyList()

        val result = mutableListOf<RectEMU>()
        val safeStart = viewportStartLine.coerceIn(0, lineLayout.lines.lastIndex)
        val safeEnd = viewportEndLine.coerceIn(safeStart, lineLayout.lines.lastIndex)

        // viewport 시작 line 의 paragraph-안 char start offset 산출
        var lineStartCharOffset = lineLayout.lineStartCharOffset(safeStart)
        // viewport-local Y 누적 (viewport 첫 line 의 Y = 0 기준)
        var accumulatedYInViewport = 0L

        for (lineIdx in safeStart..safeEnd) {
            val line = lineLayout.lines[lineIdx]
            val lineEndCharOffset = line.endCharOffset

            val intersectStart = kotlin.math.max(charStart, lineStartCharOffset)
            val intersectEnd = kotlin.math.min(charEnd, lineEndCharOffset)

            if (intersectStart < intersectEnd) {
                // 교차 영역 — line 안 X 좌표 산출
                val xStartInLine = lineX.computeXOffsetInLine(line, intersectStart - lineStartCharOffset)
                val xEndInLine = lineX.computeXOffsetInLine(line, intersectEnd - lineStartCharOffset)
                val rectLeft = contentArea.left + xStartInLine
                val rectRight = contentArea.left + xEndInLine
                val rectTop = contentArea.top + paragraphTopInDisplay + accumulatedYInViewport
                val rectBottom = rectTop + line.lineHeight
                result.add(
                    RectEMU(
                        left = rectLeft,
                        top = rectTop,
                        right = rectRight.coerceAtLeast(rectLeft),
                        bottom = rectBottom
                    )
                )
            }

            accumulatedYInViewport += line.lineHeight
            lineStartCharOffset = lineEndCharOffset
        }
        return result
    }
}
