package com.starpiece.docunote.domain.layout.engine

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.common.logging.identityHex
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.layout.ILineBreaker
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.CursorAffinity
import com.starpiece.docunote.domain.layout.model.PageTextSlice
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.ParagraphSliceEntry
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.VerticalDirection
import com.starpiece.docunote.domain.layout.model.VisualLineBounds
import com.starpiece.docunote.domain.layout.model.VisualLineNeighbor

/**
 * 커서 기하 질의 — caret 사각형 · 시각 라인 · 상하 인접 시각 라인 (LayoutEngine Spec §10.1 · §13.1 —
 * 책임 I, ADR-0061 · 0064).
 *
 * 관측: caret 격자 불일치 · coerce 와 상하 이웃 해상을 [logger] 로 남긴다. 상하 이웃 debug 로그는
 * [logIdentity](엔진 파사드 인스턴스)의 identity 를 실어 편집 · 질의 · 렌더 세대가 같은 엔진인지 로그로
 * 판정할 수 있게 한다(ADR-0066).
 *
 * @param logIdentity 로그의 `engine=` 값으로 쓸 엔진 인스턴스 — 이 객체 자신이 아니라 파사드다
 */
internal class CaretQueries(
    private val metrics: PageLayoutMetrics,
    private val locator: ParagraphLocator,
    private val lineX: LineXGeometry,
    private val logger: Logger,
    private val logIdentity: Any
) {

    /**
     * LayoutEngine Spec §10.1 — `(paragraphId, charOffset)` → caret rectangle 산출.
     *
     * # 책임 (책임 I)
     *
     * 사용자 텍스트 cursor 의 `(paragraphId, charOffset)` 가 표시되는 화면 위치를 [CaretPosition]
     * 으로 반환. caret 의 [RectEMU] width = [CARET_WIDTH_EMU] (1 EMU — 시각상 의미 없음, 단순
     * 위치 marker). height = 글자 높이 — 줄 박스에서 줄 간격으로 늘어난 공간
     * ([com.starpiece.docunote.domain.layout.model.LineInfo.leading], 줄 박스 위쪽)을 뺀 부분(top = 줄 top + leading, bottom = 줄 박스 아래 끝). 좌표계는 displayPage Page-local EMU.
     *
     * # 알고리즘 (의사코드)
     *
     * ```
     * 1. findParagraphLocation(paragraphId, charOffset, affinity) 으로 paragraph 가 표시되는
     *    displayPage + paraIndexInPermanentPage + effectiveAffinity 식별 (paragraph 한 페이지
     *    초과 케이스 · 페이지 fit 경계 disambiguate — ADR-0107)
     * 2. contentArea 산출 + ParagraphLineLayout 조회 (Tier 1 cache hit 보장)
     * 2.5. 격자 불일치 방어 — effectiveAffinity 가 Upstream 인데 이 렌더 격자에서 그 경계가
     *      (I-EP2 위반) warn 후 Downstream 으로 재질의해 displayPage 까지 되돌린다
     * 3. line index 결정 (resolveLineIndex(charOffset, effectiveAffinity) — 경계 offset 은 축이
     *    앞/다음 라인을 가른다)
     * 4. entry lookup (computePageTextSlice) 으로 viewport 시작 line 확정, effectiveLineIndex 로
     *    coerce (정상 경로에서는 no-op)
     * 5. effectiveLineIndex 라인 기준으로 line 안 char offset → contentArea-local X 산출
     *    ([LineXGeometry.xInContentAt] — 줄 시작 X + 글자 advance + 양쪽 정렬 간격)
     * 6. paragraphTopInDisplay 산출 (computePageTextSlice 의 entry lookup — entry.topYInContent)
     * 7. caret RectEMU 빌드 (left = contentArea.left + xOffset, top = contentArea.top +
     *    paragraphTopInDisplay + lineTopOffset + line.leading, bottom = 줄 박스 아래 끝, width = CARET_WIDTH_EMU —
     *    caret 높이는 글자 높이, 줄 간격으로 늘어난 공간은 caret 위쪽에 남는다)
     * ```
     *
     * # 캐시 활용 (책임 K — Tier 1 + Tier 3)
     *
     * - **Tier 1** ([PageLayoutMetrics] 소유): paragraph 별 [ParagraphLineLayout] 조회 — [PageLayoutMetrics.getOrComputeLineLayout].
     * - **Tier 3** ([PageLayoutMetrics] 소유): PermanentPage 별 metric 조회 — [PageLayoutMetrics.ensurePageBoundaryMetric].
     *   cursor query 는 신규 캐시 0 — Tier 1 + Tier 3 를 매번 lookup 한다.
     *
     * # paragraph 한 페이지 초과 케이스
     *
     * paragraph 가 PermanentPage P 의 fit 영역 + 자식 EphemeralPage viewport 에 걸친 경우
     * (paraIndex == lastFitParaIndex && lastFitCharInPara > 0), [ParagraphLocator.findParagraphLocation] 이
     * `charOffset` 을 활용하여 cursor 가 P 안 (charOffset < lastFitCharInPara) / 자식 안 (>=)
     * 인지 disambiguate. 시각상 cursor 가 정확한 displayPage 안에 위치 보장.
     *
     * # EphemeralPage 의 paragraph viewport 보정
     *
     * paragraph 가 자식 EphemeralPage 안에 표시되는 경우, viewport 시작점이 paragraph 시작 char
     * offset 0 이 아닌 `flowRange.startCharInPara` 이므로 line / Y 계산 시 보정 필요. 본 구현은
     * paragraph 의 *전체* line layout 을 산출하지만, [PageLayoutMetrics.computePageTextSlice] 가 반환하는 entry 의
     * `visibleLines.first` 를 viewport 시작 line 으로 삼아 [computeLineTopOffsetInViewport] 가
     * 그 line 을 0 으로 보정 (paragraph 의 viewport 안 부분만 누적).
     *
     * # 빈 paragraph 처리
     *
     * paragraph.runs 가 모두 빈 경우, [ILineBreaker] 가 segments=0 인 단일 빈 line 반환. 글자 advance 가
     * 0 이라 `xOffsetEmu` 는 그 줄의 시작 X([com.starpiece.docunote.domain.layout.model.LineInfo.startX]
     * — 가운데 정렬이면 본문 가운데, 첫 줄 들여쓰기가 있으면 그만큼 안쪽)다. caret = 빈 문단에서 글자가
     * 시작될 자리 (Enter 직후 빈 paragraph 의 cursor 정합).
     *
     * # Domain Layer 순수성
     *
     * `android.*` / `androidx.*` 의존 0. line layout 은 [PageLayoutMetrics] 를 거쳐 Domain Layer
     * interface [ILineBreaker] 에, 줄 안 X 기하는 [LineXGeometry] 에 위임한다.
     *
     * @param document 입력 Document (paragraphId 검색용)
     * @param paragraphId cursor 가 위치한 paragraph 식별자
     * @param charOffset paragraph 안 0-based char offset (cursor 위치)
     * @param affinity [charOffset] 이 wrap 경계 · 페이지 fit 경계일 때 앞/다음 라인 중 어느
     *        쪽을 겨냥하는지 — 기본값 없음(호출부의 명시 배선을 컴파일이 강제한다)
     * @return caret 의 [CaretPosition] (displayPage Page-local EMU 좌표) 또는 null
     *         (paragraph 가 Document 안에 없거나 displayPage 식별 실패)
     * @throws IllegalStateException disambiguate 된 displayPage 의 슬라이스에 이 paragraph 의
     *         entry 가 없거나(entry 부재), 있어도 `visibleLines` 가 비어 있는 경우(경계 스냅이
     *         이 문단을 완전히 절단) — 둘 다 caret 질의 시점에는 있어야 하는 표시 line 이
     *         없다는 같은 성격의 불변식 위반이다
     */
    fun resolveCaretPosition(
        document: Document,
        paragraphId: ParagraphId,
        charOffset: Int,
        affinity: CursorAffinity
    ): CaretPosition? {
        // Step 1 — paragraph 위치 (containingPermanentPage, paraIndexInPermanentPage, displayPage) 식별
        var location = locator.findParagraphLocation(document, paragraphId, charOffset, affinity) ?: return null
        val paragraph = location.containingPermanentPage.flow.paragraphs[location.paraIndexInPermanentPage]
        val safeCharOffset = charOffset.coerceAtLeast(0)

        // Step 2 — contentArea + line layout 조회 (Tier 1 cache hit / miss)
        //    getOrComputeLineLayout / LineLayoutCache.Key.contentWidthEmu 는 Long 폭을 받으므로
        // contentArea.width(Long) 를 narrow 없이 넘긴다.
        var displayPage = location.displayPage
        var contentArea = metrics.computeContentArea(displayPage.pageSettings)
        var lineLayout = metrics.getOrComputeLineLayout(paragraph, contentArea.width)

        // 격자 불일치 방어(ADR-0107). 정규화 격자(소유 PermanentPage)와 이 렌더 격자(표시
        // 페이지)가 I-EP2 전제대로 일치하면 이 조건은 절대 참이 되지 않는다
        // — 전제가 깨진 문서에서만 발동해 페이지까지 Downstream 으로 되돌린다(조용한
        // 흡수 대신 결정론적 수렴).
        if (location.effectiveAffinity == CursorAffinity.Upstream &&
            lineLayout.upstreamLineIndexOrNull(safeCharOffset) == null
        ) {
            logger.warning(
                LAYOUT_ENGINE_LOG_TAG,
                "caret grid divergence paraIndex=${location.paraIndexInPermanentPage} " +
                    "displayPage=${displayPage.id.raw} offset=$safeCharOffset"
            )
            location = locator.findParagraphLocation(document, paragraphId, charOffset, CursorAffinity.Downstream)
                ?: return null
            displayPage = location.displayPage
            contentArea = metrics.computeContentArea(displayPage.pageSettings)
            lineLayout = metrics.getOrComputeLineLayout(paragraph, contentArea.width)
        }

        // Step 3 — line index 결정 (경계 offset 은 effectiveAffinity 가 앞/다음 라인을 가른다)
        val lineIndex = lineLayout.resolveLineIndex(safeCharOffset, location.effectiveAffinity)
        if (lineIndex !in lineLayout.lines.indices) return null

        // Step 4 — paragraphTopInDisplay 산출 (computePageTextSlice entry lookup — ADR-0036 단일 생산자)
        // entry 부재는 findParagraphLocation 이 이미 확정한 displayPage 안에 이 paragraph 의 슬라이스
        // 항목이 없다는 뜻 — caret 은 이미 disambiguate 된 displayPage 1곳을 묻는 점 질의이므로
        // 부재가 불변식 위반이다. fail-loud (§3.4 caret 처분 — selection 의 skip 처분과 다르다).
        val slice = metrics.computePageTextSlice(document, displayPage.id)
            ?: throw IllegalStateException(
                "Internal: computePageTextSlice null for displayPage id=${displayPage.id.raw} " +
                    "paraIndex=${location.paraIndexInPermanentPage}"
            )
        val entry = slice.entries.firstOrNull { it.paraIndex == location.paraIndexInPermanentPage }
            ?: throw IllegalStateException(
                "Internal: slice entry missing for paraIndex=${location.paraIndexInPermanentPage} " +
                    "displayPage id=${displayPage.id.raw}"
            )
        // entry.visibleLines 가 비어 있으면(경계 스냅이 이 문단을 완전히 절단한 경우) 아래
        // `.first` 가 예외 없이 1(IntRange.EMPTY 는 1..0)을 돌려줘 caret 이 조용히 오배치된다
        // — findParagraphLocation 이 이 paraIndex 를 이 displayPage 로 disambiguate 했다는 것은
        // 그 문단의 표시 line 이 있어야 한다는 뜻이므로, EMPTY 도달은 entry 부재와 동급의
        // 불변식 위반이다. fail-loud. (정규화가 참인 경로에서는 이 arm 이
        // 구조적으로 도달 불가하다 — ADR-0107 3항. 정규화 경로의 무예외 해상은
        // `LayoutEngineImplCrossEngineVerticalMoveGuardTest` 가 봉인한다.)
        if (entry.visibleLines.isEmpty()) {
            throw IllegalStateException(
                "Internal: slice entry has empty visibleLines for paraIndex=${location.paraIndexInPermanentPage} " +
                    "displayPage id=${displayPage.id.raw}"
            )
        }
        val paragraphTopInDisplay = entry.topYInContent

        // Step 5 — viewport 안 line 위치 확정 (effectiveLineIndex). 이 확정 *이후*에만
        // X 입력(line·lineStart·charOffsetInLine·xOffsetEmu)을 산출한다. entry.startChar 의
        // findLineBoundaryIndex 산출과 lineIndex 가 같은 격자에서 나오므로(ADR-0107 2항),
        // charOffset 이 이 entry 의 raw 구간 안이면 coerce 는 구조적으로 no-op 이다 — 그
        // 전제가 깨진 방어 arm(격자 발산 문서)에서만 실제로 무는 안전망으로
        // 남긴다(261 계약).
        val viewportLineStart = entry.visibleLines.first
        val effectiveLineIndex = lineIndex.coerceAtLeast(viewportLineStart)
        if (effectiveLineIndex != lineIndex) {
            logger.warning(
                LAYOUT_ENGINE_LOG_TAG,
                "caret coerce bite lineIndex=$lineIndex viewportLineStart=$viewportLineStart " +
                    "paraIndex=${location.paraIndexInPermanentPage}"
            )
        }
        val resolvedLineIndex = effectiveLineIndex.coerceIn(lineLayout.lines.indices)
        val targetLine = lineLayout.lines[resolvedLineIndex]
        val targetLineStartCharOffset = lineLayout.lineStartCharOffset(resolvedLineIndex)
        val targetCharOffsetInLine = (safeCharOffset - targetLineStartCharOffset).coerceAtLeast(0)

        // Step 6 — contentArea-local caret X — 줄 시작 X(정렬 · 첫 줄 들여쓰기) + 줄 안 글자 advance +
        // 양쪽 정렬 간격 (LineXGeometry.xInContentAt — 렌더러가 글자를 그리는 배치와 같은 값)
        val xOffsetEmu = lineX.xInContentAt(targetLine, targetCharOffsetInLine)

        // Step 7 — line 의 paragraph-local Y 산출 (paragraph 의 line 0 기준)
        // EphemeralPage viewport 안 paragraph 의 경우, viewport 시작 line 까지의 누적 height 가
        // paragraphTopInDisplay 에 이미 반영되었으므로 lineTopOffset 은 paragraph 시작 line 0 기준.
        val lineTopOffsetInViewport = computeLineTopOffsetInViewport(
            lineLayout = lineLayout,
            viewportLineStart = viewportLineStart,
            targetLineIndex = effectiveLineIndex
        )

        // Step 8 — caret RectEMU 빌드 (Page-local EMU). caret 은 글자 높이 — 줄 간격으로 늘어난
        // 공간(leading, 줄 박스 위쪽)을 건너뛴 자리에서 줄 박스 아래 끝까지.
        val caretLeft = contentArea.left + xOffsetEmu
        val lineTop = contentArea.top + paragraphTopInDisplay + lineTopOffsetInViewport
        val caretTop = lineTop + targetLine.leading
        val caretRect = RectEMU(
            left = caretLeft,
            top = caretTop,
            right = caretLeft + CARET_WIDTH_EMU,
            bottom = lineTop + targetLine.lineHeight
        )

        return CaretPosition(
            pageId = displayPage.id,
            rect = caretRect,
            // rect.top 기준 — 줄 top 기준 baselineOffset 에서 leading 을 뺀다
            baselineOffsetEmu = targetLine.baselineOffset - targetLine.leading
        )
    }

    /**
     * (paragraphId, charOffset) 이 놓인 시각 라인 (wrap 라인) 의 사실 — [resolveCaretPosition] 의
     * 부분집합(Y 산출 없음, 슬라이스 조회 없음).
     *
     * @see com.starpiece.docunote.domain.layout.LayoutEngine.locateVisualLine
     */
    fun locateVisualLine(
        document: Document,
        paragraphId: ParagraphId,
        charOffset: Int,
        affinity: CursorAffinity
    ): VisualLineBounds? {
        var location = locator.findParagraphLocation(document, paragraphId, charOffset, affinity) ?: return null
        val paragraph = location.containingPermanentPage.flow.paragraphs[location.paraIndexInPermanentPage]
        val safeCharOffset = charOffset.coerceAtLeast(0)
        var contentArea = metrics.computeContentArea(location.displayPage.pageSettings)
        var lineLayout = metrics.getOrComputeLineLayout(paragraph, contentArea.width)

        // 격자 불일치 방어(resolveCaretPosition 과 같은 논증 — ADR-0107 4항).
        if (location.effectiveAffinity == CursorAffinity.Upstream &&
            lineLayout.upstreamLineIndexOrNull(safeCharOffset) == null
        ) {
            logger.warning(
                LAYOUT_ENGINE_LOG_TAG,
                "caret grid divergence paraIndex=${location.paraIndexInPermanentPage} " +
                    "displayPage=${location.displayPage.id.raw} offset=$safeCharOffset"
            )
            location = locator.findParagraphLocation(document, paragraphId, charOffset, CursorAffinity.Downstream)
                ?: return null
            contentArea = metrics.computeContentArea(location.displayPage.pageSettings)
            lineLayout = metrics.getOrComputeLineLayout(paragraph, contentArea.width)
        }

        val lineIndex = lineLayout.resolveLineIndex(safeCharOffset, location.effectiveAffinity)
        val line = lineLayout.lines.getOrNull(lineIndex) ?: return null
        val lineStart = lineLayout.lineStartCharOffset(lineIndex)
        // X 는 caret 과 같은 contentArea-local 산식(줄 시작 X 포함)을 쓴다 — upstream 이면 charOffsetInLine 이
        // 그 라인의 전체 segment 문자수와 같아, 별도 산식 없이 그 라인 끝 X 가 그대로
        // 나온다(ADR-0106).
        val x = lineX.xInContentAt(line, (safeCharOffset - lineStart).coerceAtLeast(0))
        val lineEndCaretOffset = lineLayout.lineEndCaretOffset(lineIndex)
        return VisualLineBounds(
            paragraphId = paragraphId,
            lineIndex = lineIndex,
            lineStartCharOffset = lineStart,
            lineEndCaretOffset = lineEndCaretOffset,
            xInContent = x,
            lineEndAffinity = lineLayout.affinityForLine(lineIndex, lineEndCaretOffset)
        )
    }

    /**
     * (paragraphId, charOffset) 이 놓인 시각 라인의 위/아래 인접 시각 라인을 찾아 goalXInContent
     * 를 역매핑한다.
     *
     * Y 를 한 번도 산출하지 않는다 — 슬라이스는 "이 페이지가 어느 line 을 표시하는가" 의 열거로만
     * 쓰고, 문단 간격(spacing) 누적이나 [computeLineTopOffsetInViewport] 는 호출·재유도 모두
     * 없다. 문단 간격 / contentArea 밖 / 라인 아래 clamp 세 함정은 이 구조에서 원천적으로
     * 발생하지 않는다 — Y 가 아니라 라인 식별로 이웃을 정하기 때문이다.
     *
     * step 1 의 [ParagraphLocator.findParagraphLocation] 실패는 null 이 아니라 fail-loud 다 — 정상 경로에서는
     * 호출자가 같은 (document, paragraphId, charOffset) 으로 [locateVisualLine] 을 먼저 불러
     * 이미 성공을 확인했고 [ParagraphLocator.findParagraphLocation] 은 결정론적이므로, 두 호출 사이에 결과가
     * 갈릴 수 없다. 이 질의의 null 이 "문서 끝" 한 가지 뜻만 갖게 하려면(슬라이스 불변식 위반
     * 3 지점과 같은 처분) step 1 도 같은 등급으로 올려야 한다.
     *
     * 후보 라인이 발견된 표시 페이지와 역매핑 산출 offset 의 귀속 페이지가 어긋나는 교차 세대
     * 이음매 형상의 재확인·보정은 [ParagraphLocator.isAttributedToDisplayPage]·[reconcileCharOffsetWithDisplayPage]
     * 로 위임된다(ADR-0064).
     *
     * 후보 확정 뒤 `reconcileCharOffsetWithDisplayPage` 직후를 `logger.debug` 로 채록한다
     * — 문서 끝(반환 null) 경로는 채록하지 않는다.
     *
     * @see com.starpiece.docunote.domain.layout.LayoutEngine.resolveVerticalNeighbor
     */
    fun resolveVerticalNeighbor(
        document: Document,
        paragraphId: ParagraphId,
        charOffset: Int,
        affinity: CursorAffinity,
        direction: VerticalDirection,
        goalXInContent: Long
    ): VisualLineNeighbor? {
        val location = locator.findParagraphLocation(document, paragraphId, charOffset, affinity)
            ?: error(
                "resolveVerticalNeighbor: paragraph not found (paragraphId=${paragraphId.raw}, " +
                    "charOffset=$charOffset) — 정상 경로는 locateVisualLine 이 먼저 같은 인자로 " +
                    "성공한 뒤에만 이 질의를 부른다"
            )
        val displayPage = location.displayPage
        val paraIndex = location.paraIndexInPermanentPage
        val contentArea = metrics.computeContentArea(displayPage.pageSettings)
        val paragraph = location.containingPermanentPage.flow.paragraphs[paraIndex]
        val lineLayout = metrics.getOrComputeLineLayout(paragraph, contentArea.width)
        val lineIndex = lineLayout.resolveLineIndex(charOffset.coerceAtLeast(0), location.effectiveAffinity)

        val slice = metrics.computePageTextSlice(document, displayPage.id)
            ?: throw IllegalStateException(
                "Internal: computePageTextSlice null for displayPage id=${displayPage.id.raw}"
            )
        val entryIdx = slice.entries.indexOfFirst { it.paraIndex == paraIndex }
        if (entryIdx < 0) {
            throw IllegalStateException(
                "Internal: slice entry missing for paraIndex=$paraIndex displayPage id=${displayPage.id.raw}"
            )
        }
        val entry = slice.entries[entryIdx]
        if (entry.visibleLines.isEmpty()) {
            throw IllegalStateException(
                "Internal: slice entry has empty visibleLines for paraIndex=$paraIndex " +
                    "displayPage id=${displayPage.id.raw}"
            )
        }
        val effectiveLine = lineIndex.coerceIn(entry.visibleLines.first, entry.visibleLines.last)

        // 정상 경로에서는 displayPage 가 findParagraphLocation 산출로 document.pages 에서
        // 얻어진 값이므로 여기서 반드시 발견된다 — 발견 실패는 다른 슬라이스 불변식 위반
        // 3 지점과 같은 등급의 내부 모순으로 fail-loud 한다 (조용한 오답 순회 방지).
        val displayPageIndex = document.pages.indexOfFirst { it.id == displayPage.id }
        if (displayPageIndex < 0) {
            throw IllegalStateException(
                "Internal: displayPage not found in document.pages (displayPage id=${displayPage.id.raw})"
            )
        }

        val candidate: VerticalLineCandidate = when (direction) {
            VerticalDirection.Up -> if (effectiveLine > entry.visibleLines.first) {
                VerticalLineCandidate(slice.ownerPermanentPageId, paraIndex, effectiveLine - 1, contentArea, displayPage.id)
            } else {
                findVerticalNeighborInSlice(slice, entryIdx - 1 downTo 0, contentArea)
                    ?: findVerticalNeighborAcrossPages(
                        document,
                        (displayPageIndex - 1) downTo 0,
                        fromLast = true
                    )
                    ?: return null
            }
            VerticalDirection.Down -> if (effectiveLine < entry.visibleLines.last) {
                VerticalLineCandidate(slice.ownerPermanentPageId, paraIndex, effectiveLine + 1, contentArea, displayPage.id)
            } else {
                findVerticalNeighborInSlice(slice, (entryIdx + 1) until slice.entries.size, contentArea)
                    ?: findVerticalNeighborAcrossPages(
                        document,
                        (displayPageIndex + 1) until document.pages.size,
                        fromLast = false
                    )
                    ?: return null
            }
        }

        val targetOwner = document.pages.firstOrNull { it.id == candidate.ownerPermanentPageId } as? PermanentPage
            ?: throw IllegalStateException(
                "Internal: owner PermanentPage not found (ownerPermanentPageId=" +
                    "${candidate.ownerPermanentPageId.raw})"
            )
        val targetParagraph = targetOwner.flow.paragraphs[candidate.paraIndex]
        val targetLayout = metrics.getOrComputeLineLayout(targetParagraph, candidate.contentArea.width)
        val targetLine = targetLayout.lines[candidate.lineIndex]
        // 줄 끝 판정은 그 줄이 화면에 끝나는 X(시작 X + 시각 폭)로 한다 — 정렬 · 양쪽 정렬 줄도 같은 시각 열.
        val resolvedCharOffset = if (goalXInContent >= targetLine.startX + targetLine.visualWidth) {
            targetLayout.lineEndCaretOffset(candidate.lineIndex)
        } else {
            lineX.locateXInLine(targetLayout, candidate.lineIndex, goalXInContent).second
                .coerceIn(
                    targetLayout.lineStartCharOffset(candidate.lineIndex),
                    targetLayout.lineEndCaretOffset(candidate.lineIndex)
                )
        }
        val reconciledCharOffset = reconcileCharOffsetWithDisplayPage(
            document, candidate, targetParagraph.id, targetLayout, resolvedCharOffset
        )
        // reconcile 이 offset 을 보정했을 수 있으므로, 반환 affinity 는 그 최종 offset 에서
        // 다시 압축한다("보정 후 재압축" — 보정이 조용한 no-op 이 되는 것을 막는다).
        val reconciledAffinity = targetLayout.affinityForLine(candidate.lineIndex, reconciledCharOffset)
        logger.debug(
            LAYOUT_ENGINE_LOG_TAG,
            "VerticalNeighbor dir=$direction from=(p=${paragraphId.raw.take(8)},off=$charOffset,aff=$affinity) " +
                "candidate=(page=${candidate.displayPageId.raw.take(8)},para=${candidate.paraIndex}," +
                "line=${candidate.lineIndex}) resolved=$resolvedCharOffset reconciled=$reconciledCharOffset " +
                "aff=$reconciledAffinity engine=${identityHex(logIdentity)}"
        )
        return VisualLineNeighbor(
            targetParagraph.id,
            candidate.lineIndex,
            reconciledCharOffset,
            reconciledAffinity
        )
    }

    /**
     * 후보 라인 [candidate] 의 역매핑 산출 [resolvedCharOffset] 을 그 라인의 표시 페이지
     * ([VerticalLineCandidate.displayPageId])와 재확인·정합시킨다(ADR-0064).
     *
     * ⑴ [resolvedCharOffset] 이 그 (line, offset) 쌍이 압축하는 [CursorAffinity] 로 표시
     * 페이지에 귀속되면 그대로 반환(재확인 1회) — 격자 일치 형상의 유일 경로.
     * ⑵ 아니면
     * `[lineStartCharOffset(lineIndex), lineEndCaretOffset(lineIndex)]
     * ∩ rawCharRangeOnDisplayPage` 로 clamp 한 값(교집합 안 최근접값)으로 재확인한다:
     * 교집합이 비면(비말단 0자 줄 — [ILineBreaker] 계약이 금지하지 않으며 `AndroidLineBreaker`
     * 는 firstLineIndent 가 contentWidth 이상일 때 실제로 산출한다, AC7d 가드) [resolvedCharOffset]
     * 그대로.
     * clamp 결과가 [resolvedCharOffset] 과 같으면(교집합 안에 있었으나 표시 페이지로 귀속되지
     * 않음 — 부모 fit 경계 중복 배정 축) 재확인 추가 없이 그대로. 그 외에는 clamp 값을 다시
     * 재확인해(재확인 총 2회) 귀속되면 그 값을, 아니면 [resolvedCharOffset] 을 반환한다.
     *
     * 루프·상한이 없다. 재확인 불일치는 어느 경로에서도 예외를 만들지 않는다 — 실패 축은
     * [resolvedCharOffset] 그대로 반환하는 현행 거동이다. 유일한 throw 는 [candidate] 의
     * `displayPageId` 가 같은 질의 안 `document.pages` 에서 사라진 내부 모순이며, 재확인
     * 판정과는 무관하다([resolveCaretPosition] 의 슬라이스 불변식 위반 fail-loud 와 같은 등급).
     *
     * @return 정합된 charOffset — `[lineStartCharOffset(candidate.lineIndex),
     *         lineEndCaretOffset(candidate.lineIndex)]` 안을 벗어나지 않는다
     */
    private fun reconcileCharOffsetWithDisplayPage(
        document: Document,
        candidate: VerticalLineCandidate,
        targetParagraphId: ParagraphId,
        targetLayout: ParagraphLineLayout,
        resolvedCharOffset: Int
    ): Int {
        val resolvedAffinity = targetLayout.affinityForLine(candidate.lineIndex, resolvedCharOffset)
        if (locator.isAttributedToDisplayPage(
                document, targetParagraphId, resolvedCharOffset, resolvedAffinity, candidate.displayPageId
            )
        ) {
            return resolvedCharOffset
        }
        val displayPage = document.pages.firstOrNull { it.id == candidate.displayPageId }
            ?: throw IllegalStateException(
                "Internal: candidate displayPage not found (displayPageId=${candidate.displayPageId.raw})"
            )
        val rawRange = locator.rawCharRangeOnDisplayPage(
            displayPage, candidate.paraIndex, resolvedAffinity == CursorAffinity.Upstream
        ) ?: return resolvedCharOffset
        val lineFirst = targetLayout.lineStartCharOffset(candidate.lineIndex)
        val lineLast = targetLayout.lineEndCaretOffset(candidate.lineIndex)
        val lo = maxOf(lineFirst, rawRange.first)
        val hi = minOf(lineLast, rawRange.last)
        if (lo > hi) return resolvedCharOffset
        val corrected = resolvedCharOffset.coerceIn(lo, hi)
        if (corrected == resolvedCharOffset) return resolvedCharOffset
        val correctedAffinity = targetLayout.affinityForLine(candidate.lineIndex, corrected)
        return if (locator.isAttributedToDisplayPage(
                document, targetParagraphId, corrected, correctedAffinity, candidate.displayPageId
            )
        ) {
            corrected
        } else {
            resolvedCharOffset
        }
    }

    /**
     * [resolveVerticalNeighbor] 후보 탐색 (b) — 같은 표시 페이지 슬라이스 안 인접 entry.
     *
     * [indices] 를 순서대로 보며 첫 non-EMPTY entry(`visibleLines` 비어있지 않음)를 찾는다 —
     * [entries] 안 경계 스냅 절단 유래 EMPTY entry 는 자연히 건너뛰어진다(빈 flow PermanentPage
     * 는 순회 구조상 entries 자체가 0 이라 EMPTY entry 를 만들지 않는다 — 그 경우는
     * [findVerticalNeighborAcrossPages] 가 처리한다). 진입 line 은 역방향 탐색([indices] 의
     * step 이 음수, 즉 Up)이면 그 entry 의 마지막 표시 line, 순방향(Down)이면 첫 표시 line.
     *
     * @param slice 현재 표시 페이지의 [PageTextSlice]
     * @param indices 탐색할 [slice].entries 인덱스 순서
     * @param contentArea 현재 표시 페이지의 contentArea (페이지가 바뀌지 않으므로 그대로 재사용)
     * @return 찾은 [VerticalLineCandidate], 또는 null ([indices] 안에 non-EMPTY entry 없음)
     */
    private fun findVerticalNeighborInSlice(
        slice: PageTextSlice,
        indices: IntProgression,
        contentArea: RectEMU
    ): VerticalLineCandidate? {
        for (idx in indices) {
            val candidateEntry = slice.entries[idx]
            if (candidateEntry.visibleLines.isEmpty()) continue
            val lineIndex = if (indices.step < 0) candidateEntry.visibleLines.last else candidateEntry.visibleLines.first
            return VerticalLineCandidate(slice.ownerPermanentPageId, candidateEntry.paraIndex, lineIndex, contentArea, slice.pageId)
        }
        return null
    }

    /**
     * [resolveVerticalNeighbor] 후보 탐색 (c) — `document.pages` 를 순서대로 전진하며 표시
     * 페이지를 바꿔 찾는다 (부모↔자식 EphemeralPage 경계와 PermanentPage 흐름 경계를 모두 넘는다).
     *
     * [pageIndices] 의 각 페이지에서 [PageLayoutMetrics.computePageTextSlice] 가 null 이거나 non-EMPTY entry 가
     * 없으면 다음 페이지로 — flow.paragraphs 가 빈 PermanentPage 유래 슬라이스는 entries 자체가
     * non-EMPTY 후보 0 이라 자연히 건너뛰어진다. 진입 line 은 [fromLast] 가 true(Up)면 그 페이지의
     * 마지막 non-EMPTY entry 의 마지막 표시 line, false(Down)면 첫 non-EMPTY entry 의 첫 표시 line.
     *
     * @param document 입력 Document
     * @param pageIndices 탐색할 `document.pages` 인덱스 순서
     * @param fromLast true 면 각 페이지의 마지막 non-EMPTY entry(Up), false 면 첫 non-EMPTY entry(Down)
     * @return 찾은 [VerticalLineCandidate], 또는 null ([pageIndices] 끝까지 non-EMPTY entry 없음 — 문서 끝)
     */
    private fun findVerticalNeighborAcrossPages(
        document: Document,
        pageIndices: IntProgression,
        fromLast: Boolean
    ): VerticalLineCandidate? {
        for (idx in pageIndices) {
            val page = document.pages[idx]
            val pageSlice = metrics.computePageTextSlice(document, page.id) ?: continue
            val nonEmptyEntry = if (fromLast) {
                pageSlice.entries.lastOrNull { !it.visibleLines.isEmpty() }
            } else {
                pageSlice.entries.firstOrNull { !it.visibleLines.isEmpty() }
            }
            if (nonEmptyEntry != null) {
                val lineIndex = if (fromLast) nonEmptyEntry.visibleLines.last else nonEmptyEntry.visibleLines.first
                return VerticalLineCandidate(
                    ownerPermanentPageId = pageSlice.ownerPermanentPageId,
                    paraIndex = nonEmptyEntry.paraIndex,
                    lineIndex = lineIndex,
                    contentArea = metrics.computeContentArea(page.pageSettings),
                    displayPageId = page.id
                )
            }
        }
        return null
    }

    /**
     * 특정 line 의 viewport-local Y top 오프셋 산출 (viewport 시작 line 기준 0 누적).
     *
     * # 책임
     *
     * caret rendering 시 paragraph 안 line 의 Y 위치 산출. viewport 시작 line 부터 targetLineIndex
     * 직전 line 까지의 lineHeight 합산.
     *
     * # PermanentPage / paragraph 통째 표시 케이스
     *
     * viewport 시작 line == 0 → paragraph 시작 line 부터 누적. [ParagraphLineLayout.getLineTopOffset]
     * 과 동일한 결과.
     *
     * # EphemeralPage / paragraph 일부 viewport 표시 케이스
     *
     * viewport 시작 line > 0 → viewport 첫 line 의 Y top offset = 0 으로 보정. paragraph 의
     * viewport 안 부분만의 line top 누적.
     *
     * @param lineLayout paragraph 의 line layout
     * @param viewportLineStart viewport 시작 line index (0-based)
     * @param targetLineIndex 산출 대상 line index (0-based, viewportLineStart 이상)
     * @return viewport 시작 line 기준 targetLineIndex 의 top Y offset (EMU)
     */
    private fun computeLineTopOffsetInViewport(
        lineLayout: ParagraphLineLayout,
        viewportLineStart: Int,
        targetLineIndex: Int
    ): Long {
        if (lineLayout.lines.isEmpty()) return 0L
        val safeStart = viewportLineStart.coerceIn(0, lineLayout.lines.lastIndex)
        val safeTarget = targetLineIndex.coerceIn(safeStart, lineLayout.lines.lastIndex)
        var accumulatedY = 0L
        for (idx in safeStart until safeTarget) {
            accumulatedY += lineLayout.lines[idx].lineHeight
        }
        return accumulatedY
    }
}

/**
 * [resolveVerticalNeighbor] 이 후보 탐색 중 찾은 착지 시각 라인 — owner
 * PermanentPage 식별자 + 그 flow 안 paraIndex + line index + 그 line 격자를 산출할 contentArea +
 * 이 후보가 발견된 표시 페이지 식별자.
 *
 * `ownerPermanentPageId`/`paraIndex` 는 [PageTextSlice]/[ParagraphSliceEntry] 와 같은 식별
 * 방식(문단 원본 소유 PermanentPage + flow 안 절대 index)을 그대로 쓴다 — 최종 단계에서
 * `document.pages.first { it.id == ownerPermanentPageId }` 로 실제 [Paragraph] 를 얻는다.
 *
 * `displayPageId` 는 이 질의 1회 안에서만 사는 지역 값이며 [VisualLineNeighbor] 에 실리지
 * 않는다 — 표시 페이지 권위는 [resolveCaretPosition] 하나다(ADR-0037). 산출
 * offset 이 이 표시 페이지로 귀속되는지 재확인하는 재료로만 쓰인다(ADR-0064).
 *
 * @see CaretQueries.resolveVerticalNeighbor
 */
private data class VerticalLineCandidate(
    val ownerPermanentPageId: PageId,
    val paraIndex: Int,
    val lineIndex: Int,
    val contentArea: RectEMU,
    val displayPageId: PageId
)

/**
 * caret rectangle 폭 — 1 EMU. 화면에 보이지 않는 위치 marker 이며 caret 그리기는 Renderer 의 몫이다.
 */
private const val CARET_WIDTH_EMU: Int = 1
