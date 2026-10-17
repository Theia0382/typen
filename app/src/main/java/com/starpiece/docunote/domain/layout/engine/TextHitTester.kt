package com.starpiece.docunote.domain.layout.engine

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.layout.ILineBreaker
import com.starpiece.docunote.domain.layout.ITextMeasurement
import com.starpiece.docunote.domain.layout.model.PageTextSlice
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.ParagraphSliceEntry
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.TextHitResult

/**
 * 텍스트 hit test — Page-local 좌표를 (문단, 줄, segment, offset) 으로 사상한다 (LayoutEngine Spec §11.1 —
 * 책임 H). 표시 슬라이스는 [PageLayoutMetrics] 에서, 줄 안 X 역사상은 [LineXGeometry] 에서 얻는다.
 */
internal class TextHitTester(
    private val metrics: PageLayoutMetrics,
    private val lineX: LineXGeometry
) {

    /**
     * LayoutEngine Spec §11.1 — 텍스트 hit test (Page-local PointEMU →
     * `(paragraphId, paragraphIndex, lineIndex, segmentIndex, charOffset)` 5-tuple).
     *
     * # 책임 (char 단위 정밀도)
     *
     * 사용자 펜 / 터치 좌표 [pointPageLocal] (Page-local EMU) 가 텍스트 영역에 hit 했을 때
     * paragraph / line / segment / char offset 을 매핑하여 [TextHitResult] 반환. char-level
     * 정밀도는 [LineXGeometry.locateXInLine] 이 줄 시작 X 를 뺀 줄 안 X 로 산출한다 (간격 없는 줄은
     * [ITextMeasurement.breakText] 위임, 양쪽 정렬 줄은 분배 단위 순회).
     *
     * # 알고리즘 (의사코드)
     *
     * ```
     * 1. Page 식별 (Document.pages.firstOrNull { it.id == pageId })
     * 2. contentArea 산출 (게이트 입력 — bounds 검사는 4단계 게이트가 한다)
     * 3. computePageTextSlice(document, pageId) 로 표시 슬라이스 질의 — 렌더 / hit-test /
     *    caret 이 공유하는 단일 생산자 (Page 미발견 / EphemeralPage orphan → null)
     * 4. 적중 게이트 검사 — `contentArea.contains(p) || (textExtent.contains(p) &&
     *    pageBounds.contains(p))`. textExtent 는 [computeTextExtentPageLocal] 이
     *    슬라이스에서 산출한다(게이트 밖 → null). 슬라이스·owner 해석이 게이트보다 앞이라
     *    게이트가 결국 null 을 내는 여백 탭도 슬라이스·owner 해석을 선행 지불하지만
     *    탭·long-press 경로 한정이라 수용한다
     * 5. slice.entries 순회 + Y hit 검출 (paragraph-level. entry 의 topYInContent/
     *    partialHeight 로 판정 — 누적 산식은 재유도하지 않는다). `visibleLines` 가 비어 있는
     *    entry(경계 스냅이 만든 EMPTY entry)는 이 순회와 아래 7 의 clamp 양쪽 모두에서 판정
     *    대상에서 제외한다 — 두 arm 이 대칭으로 EMPTY 를 skip 한다
     * 6. hit 한 entry 안에서 hitTestInLineLayout 호출 (line / segment / charOffset 산출,
     *    entry.visibleLines 가 line 범위를 제공)
     * 7. TextHitResult 반환. 어떤 entry 에도 hit 없음 → 마지막 entry 로 Y 를 clamp 해
     *    hitTestInLineLayout 재호출 (아래 "라인 아래 clamp" 참조). entries 가 비어 클램프
     *    대상 자체가 없으면 null — 슬라이스에 비-EMPTY entry 가 없는 경우(정상 경로
     *    미도달 — §3.4 강제 1줄 배치가 최소 한 줄을 놓는다. 진행 없는 line 을 내는 결함
     *    ILineBreaker 또는 격자 발산으로 entry 전부 EMPTY 인 방어 분기)에 한정된다.
     * ```
     *
     * # 라인 아래 clamp (적중 게이트 안 전역 적용)
     *
     * 적중 게이트 안이지만 어떤 entry 에도 hit 하지 못한 경우(순회가 자연 종료된 경우),
     * X 는 그대로 두고 Y 만 슬라이스의 **마지막 entry(마지막 표시 line)** 로 clamp 하여
     * hit 을 성립시킨다 — 일반 워드프로세서 관례(문서 하단 여백 클릭 = 마지막 줄 끝
     * 커서)와 일치한다. clamp 시 `yInParagraph = entry.partialHeight - 1` (그 entry 의
     * viewport 부분 마지막 Y) 로 [hitTestInLineLayout] 을 재호출한다. `entry.visibleLines`
     * 가 EphemeralPage 슬라이스의 가시 범위를 이미 상한하므로, clamp 결과는 "마지막 가시
     * line 을 같은 X 로 직접 탭한 결과"와 정의상 동일하다 — 새 offset 의미론을 도입하지
     * 않는다. 적중 게이트 밖(텍스트 extent 밖 여백)은 4단계 게이트 검사에서 이미 null 로
     * 걸러지므로 이 clamp 의 영향을 받지 않는다(여백 무반응 정책 불변).
     *
     * # 표시 슬라이스 소비 (spec §13.5 — 단일 생산자)
     *
     * PermanentPage / EphemeralPage 의 분기 산출(fit 경계 vs `flowRange`)은
     * [PageLayoutMetrics.computePageTextSlice] 가 전담한다 — 본 메서드는 그 결과 [PageTextSlice.entries] 를
     * 순회할 뿐, paragraph 슬라이스 · line 범위 · Y 배치를 직접 산출하지 않는다. 각
     * `entry.paraIndex` 는 `slice.ownerPermanentPageId` 로 식별한 owner [PermanentPage] 의
     * `flow.paragraphs` 안 절대 index — [TextHitResult.paragraphIndex] 로 그대로 반환된다.
     *
     * # 빈 paragraph 처리
     *
     * paragraph.runs 가 모두 빈 경우 (또는 runs 가 empty), [ILineBreaker] 가 segments=0 인
     * 단일 빈 line 을 반환 (Mock / Default 구현 모두 정합). [hitTestInLineLayout] 안에서 segments
     * 순회 loop 가 빈 segments 에서 자연 종료 — `charOffset = 0`, `segmentIndex = 0`,
     * `lineIndex = 0` 반환 (Enter 직후 빈 paragraph 의 cursor 위치 정합).
     *
     * # cache 활용 (책임 K — Tier 1 + Tier 3)
     *
     * - **Tier 1** ([PageLayoutMetrics] 소유): paragraph 별 [ParagraphLineLayout] 조회 — 캐시 hit /
     *   miss 분기는 [PageLayoutMetrics.getOrComputeLineLayout] 위임 (자동).
     * - **Tier 3** ([PageLayoutMetrics] 소유): [PageLayoutMetrics.computePageTextSlice] 가 PermanentPage 분기에서
     *   경유하는 [PageLayoutMetrics.ensurePageBoundaryMetric] 이 fresh miss(부재 또는 산출 원본 불일치) 시 즉시
     *   산출 + store.
     *
     * # Domain Layer 순수성
     *
     * 본 메서드 + helper ([hitTestInLineLayout] / [PageLayoutMetrics.computePageTextSlice]) 는 `android.*` /
     * `androidx.*` 의존 0. char-level 산출은 [LineXGeometry] 가 [ITextMeasurement.breakText] 에
     * 위임한다 (Domain Layer interface).
     *
     * @param document hit test 대상 Document
     * @param pageId hit test 대상 Page 의 PageId (PermanentPage / EphemeralPage 모두 가능)
     * @param pointPageLocal Page-local EMU 좌표 (Page 좌상단 = `(0, 0)` 기준)
     * @return hit 한 텍스트 위치의 [TextHitResult]. 적중 게이트 밖(텍스트 extent 밖 여백)
     *         / Page 미발견 / EphemeralPage orphan / `slice.ownerPermanentPageId` 가
     *         `document.pages` 에서 [PermanentPage] 로 해석되지 않는 경우(프로그래밍 오류 —
     *         유효 Document 에서 도달 불가, layout-engine Spec §13.1 "default body 정책" 의 nullable
     *         query null 완화를 그대로 따른다) 케이스는 null. 게이트 안이지만 어떤 entry 에도 hit 하지 못한
     *         경우는 마지막 entry 로 clamp 되어 non-null 반환("라인 아래 clamp" 참조) —
     *         슬라이스에 비-EMPTY entry 가 없는 경우(정상 경로 미도달 — §3.4 강제 1줄
     *         배치가 최소 한 줄을 놓는다. 진행 없는 line 을 내는 결함 ILineBreaker 또는
     *         격자 발산으로 entry 전부 EMPTY 인 방어 분기)만 예외적으로 null.
     */
    fun hitTestText(
        document: Document,
        pageId: PageId,
        pointPageLocal: PointEMU
    ): TextHitResult? {
        // 1. Page 식별 (Document.pages.firstOrNull)
        val page = document.pages.firstOrNull { it.id == pageId } ?: return null

        // 2. contentArea 산출 (게이트 입력 — bounds 검사는 4단계 게이트가 한다).
        //    hitTestInLineLayout 의 xInContent · yInParagraph 는 Long 이라
        // PointEMU.x/y(Long) - RectEMU.left/top(Long) 결과를 narrow 없이 넘긴다.
        val contentArea = metrics.computeContentArea(page.pageSettings)
        //    getOrComputeLineLayout / LineLayoutCache.Key.contentWidthEmu 는 Long 폭을 받으므로
        // contentArea.width(Long) 를 narrow 없이 넘긴다.
        val contentWidthEmu = contentArea.width

        // 3. 표시 슬라이스 질의 — 렌더 / hit-test / caret 공유 SSoT (ADR-0036). PermanentPage /
        // EphemeralPage 분기의 fit 경계 vs flowRange 산출은 computePageTextSlice 가 전담한다.
        val slice = metrics.computePageTextSlice(document, pageId) ?: return null
        val owner = document.pages.firstOrNull { it.id == slice.ownerPermanentPageId } as? PermanentPage
            ?: return null
        val ownerParagraphs = owner.flow.paragraphs

        // 4. 적중 게이트 — contentArea 안이거나 (텍스트 extent ∩ page bounds) 안이면 hit
        // 성립. contentArea 밖일 때만 extent 를 산출한다 — OR 게이트의 자연 단락 평가이며,
        // 정상(fit) 페이지의 흔한 경로(contentArea 안)에서 불필요한 extent 산출을 피한다.
        val insideContentArea = contentArea.contains(pointPageLocal.x, pointPageLocal.y)
        if (!insideContentArea) {
            val textExtent = computeTextExtentPageLocal(slice, ownerParagraphs, contentArea, contentWidthEmu)
            val pageBounds = page.pageSettings.pageSize.toRectEMU()
            val insideTextExtent = textExtent != null &&
                textExtent.contains(pointPageLocal.x, pointPageLocal.y) &&
                pageBounds.contains(pointPageLocal.x, pointPageLocal.y)
            if (!insideTextExtent) return null
        }

        // contentArea-local 좌표 (paragraph 위치 산출 기준)
        val xInContent = pointPageLocal.x - contentArea.left
        val yInContent = pointPageLocal.y - contentArea.top

        // 5. entries 순회 + Y hit 검출 (paragraph-level)
        for (entry in slice.entries) {
            // 빈 entry(visibleLines.isEmpty()) 는 hit 판정에서 제외한다 — 아래 clamp arm 과
            // 대칭인 필수 정정이다. hit 조건(topYInContent + partialHeight)은 포함 검사가
            // 아니라 아래 경계 초과 스캔이라, partialHeight == 0 인 entry 는 topYInContent
            // "미만"의 모든 y (앞 문단 spaceAfter 간격 포함)를 가로챈다 — 가로채면
            // hitTestInLineLayout 이 빈 line range 로 호출돼 엉뚱한 line 을 반환하거나
            // (lines 가 비면) 예외를 던진다.
            if (entry.visibleLines.isEmpty()) continue
            if (yInContent < entry.topYInContent + entry.partialHeight) {
                // 이 entry 안 hit — line / segment / charOffset 산출
                val paragraph = ownerParagraphs[entry.paraIndex]
                val lineLayout = metrics.getOrComputeLineLayout(paragraph, contentWidthEmu)
                return hitTestInLineLayout(
                    lineLayout = lineLayout,
                    xInContent = xInContent,
                    yInParagraph = yInContent - entry.topYInContent,
                    paragraph = paragraph,
                    paragraphIndex = entry.paraIndex,
                    lineRangeStart = entry.visibleLines.first,
                    lineRangeEnd = entry.visibleLines.last
                )
            }
        }

        // 적중 게이트 안이지만 entry 어디에도 hit 없음 — 마지막 entry 로 Y 를 clamp 해
        // hit 을 성립시킨다 (게이트 전역 적용 — KDoc "라인 아래 clamp").
        // X 는 그대로(xInContent) 두고 Y 만 그 entry 의 viewport 부분 마지막 지점으로
        // clamp — 일반 워드프로세서 관례(문서 하단 클릭 = 마지막 줄 끝 커서).
        // visibleLines 가 비어 있는 entry(빈 paragraph — line 0 placeholder) 는 clamp 대상에서
        // 제외한다 — .first/.last 가 lines 를 갖지 않는 entry 에 대해 정의되지 않는다.
        val lastEntry = slice.entries.lastOrNull { !it.visibleLines.isEmpty() }
            // 슬라이스에 비-EMPTY entry 가 없는 경우(정상 경로 미도달 — §3.4 강제 1줄
            // 배치가 최소 한 줄을 놓는다. 진행 없는 line 을 내는 결함 ILineBreaker 또는
            // 격자 발산으로 entry 전부 EMPTY 인 방어 분기).
            ?: return null
        val lastParagraph = ownerParagraphs[lastEntry.paraIndex]
        val lastLineLayout = metrics.getOrComputeLineLayout(lastParagraph, contentWidthEmu)
        return hitTestInLineLayout(
            lineLayout = lastLineLayout,
            xInContent = xInContent,
            yInParagraph = (lastEntry.partialHeight - 1).coerceAtLeast(0),
            paragraph = lastParagraph,
            paragraphIndex = lastEntry.paraIndex,
            lineRangeStart = lastEntry.visibleLines.first,
            lineRangeEnd = lastEntry.visibleLines.last
        )
    }

    /**
     * [hitTestText] 적중 게이트의 텍스트 extent 산출 — `contentArea` 만으로는 놓치는
     * 강제 1줄·1문자를 페이지 경계까지 되찾기 위해, [slice] 가 실제로 그리는 텍스트의
     * page-local bounding box 를 낸다.
     *
     * # 산식
     *
     * 비-EMPTY entry(`visibleLines` 가 [IntRange.EMPTY] 가 아닌 entry) 전수에서:
     * - `top` = `contentArea.top + min(entry.topYInContent)` — `spaceBefore < 0`(로드
     *   전용)에서 음수가 될 수 있다.
     * - `bottom` = `contentArea.top + max(entry.topYInContent + entry.partialHeight)`
     * - x 성분 — 그 entry 의 **가시 줄**(`entry.visibleLines`)마다 줄 상자
     *   `[contentArea.left + line.startX, contentArea.left + line.startX + line.visualWidth)` 의 합집합:
     *   `left` = `contentArea.left + min(startX)`, `right` = `contentArea.left + max(startX + visualWidth)`.
     *   줄 상자는 렌더러가 글자를 그리는 가로 배치([LineHorizontalPlacement] — 정렬 · 첫 줄 들여쓰기 ·
     *   양쪽 정렬 간격)와 같은 값이라, 본문 밖으로 그려진 글자(강제 1문자 줄의 오른쪽, 내어쓰기 첫 줄의
     *   왼쪽 여백)가 정렬 · 들여쓰기와 무관하게 게이트 안에 든다.
     *
     * 비-EMPTY entry 가 하나도 없으면 `null` (게이트는 contentArea 만으로 판정).
     *
     * # 산출 위치 — `PageTextSlice` 필드 신설 없음
     *
     * extent 의 유일 소비처는 이 게이트다 — 렌더는 소비하지 않으므로 공유 data class
     * ([PageTextSlice] / [ParagraphSliceEntry])를 넓히지 않고 이 메서드가 슬라이스 +
     * [PageLayoutMetrics.getOrComputeLineLayout] 조회로 직접 산출한다(YAGNI). [hitTestText] 가 [PageLayoutMetrics.computePageTextSlice]
     * 직후 호출하며 그 안의 `buildParagraphSliceEntries` 가 entry 마다 이미
     * [PageLayoutMetrics.getOrComputeLineLayout] 을 호출해 Tier 1([PageLayoutMetrics] 소유)을 채우므로, 여기서 같은 키
     * (`paragraphId × contentWidthEmu × contentHash`)로 다시 읽는 조회는 warm hit 이 구성상
     * 보장된다(한 페이지 문단 수 ≪ 캐시 용량) — O(entries) 해시 조회이며 줄바꿈 재산출은
     * 없다. 탭 · long-press 경로(편집 엔진의 `SelectionEditing.selectTextUnit` /
     * `CursorNavigation.resolveCursorAtPoint`) 한정이고 매 프레임 렌더 경로에는 없다.
     *
     * @param slice 대상 [PageTextSlice] (호출자가 이미 질의)
     * @param ownerParagraphs 슬라이스 owner [PermanentPage] 의 `flow.paragraphs`
     * @param contentArea page-local contentArea (extent 좌표 변환 기준)
     * @param contentWidthEmu [PageLayoutMetrics.getOrComputeLineLayout] 캐시 키의 폭 — [hitTestText] 가 이미
     *                        산출한 `contentArea.width` 를 그대로 전달한다
     * @return page-local [RectEMU] extent, 또는 비-EMPTY entry 가 없으면 `null`
     */
    private fun computeTextExtentPageLocal(
        slice: PageTextSlice,
        ownerParagraphs: List<Paragraph>,
        contentArea: RectEMU,
        contentWidthEmu: Long
    ): RectEMU? {
        val visibleEntries = slice.entries.filter { !it.visibleLines.isEmpty() }
        if (visibleEntries.isEmpty()) return null

        var minTopYInContent = Long.MAX_VALUE
        var maxBottomYInContent = Long.MIN_VALUE
        var minLineLeft = Long.MAX_VALUE
        var maxLineRight = Long.MIN_VALUE
        for (entry in visibleEntries) {
            minTopYInContent = minOf(minTopYInContent, entry.topYInContent)
            maxBottomYInContent = maxOf(maxBottomYInContent, entry.topYInContent + entry.partialHeight)
            val paragraph = ownerParagraphs[entry.paraIndex]
            val lineLayout = metrics.getOrComputeLineLayout(paragraph, contentWidthEmu)
            for (lineIndex in entry.visibleLines) {
                val line = lineLayout.lines[lineIndex]
                minLineLeft = minOf(minLineLeft, line.startX)
                maxLineRight = maxOf(maxLineRight, line.startX + line.visualWidth)
            }
        }

        return RectEMU(
            left = contentArea.left + minLineLeft,
            top = contentArea.top + minTopYInContent,
            right = contentArea.left + maxLineRight,
            bottom = contentArea.top + maxBottomYInContent
        )
    }

    /**
     * paragraph 안 (line, segment, charOffset) 산출 (char 단위 4-tuple).
     *
     * # 책임
     *
     * paragraph 의 [ParagraphLineLayout] 안에서 contentArea-local 좌표 (xInContent, yInParagraph)
     * 가 hit 한 line / segment / paragraph-안 char offset 을 산출하여 [TextHitResult] 반환.
     *
     * # 알고리즘 (3-step)
     *
     * **Step 1 — line index 결정**: viewport 안 line 범위 (`lineRangeStart..lineRangeEnd`)
     * 에서 yInParagraph 가 속한 line 검색. 누적 line height 가 yInParagraph 를 초과하는
     * 첫 line 의 index 반환. 못 찾으면 viewport 의 마지막 line ([lineRangeEnd]) 반환 (fallthrough).
     *
     * **Step 2·3 — X→(segment, charOffset) 역매핑**: hit line 이 정해진 뒤의 나머지 산식
     * (줄 시작 X 차감 + segment 누적 X 스캔과 [ITextMeasurement.breakText] 또는 양쪽 정렬 단위 순회 +
     * paragraph-안 absolute char offset 산출)은
     * [LineXGeometry.locateXInLine] 에 위임한다 — 수직 이동 이웃 해상([CaretQueries.resolveVerticalNeighbor])과
     * 같은 함수를 쓴다.
     *
     * # 빈 paragraph 처리
     *
     * paragraph.runs 가 모두 빈 경우, [ILineBreaker] 가 segments=0 인 단일 빈 line 반환.
     * [LineXGeometry.locateXInLine] 의 segments 순회 loop 가 자연 종료 (segments 가 empty) — `hitSegmentIndex = 0`,
     * `charOffsetInSegment = 0` 반환. paragraph-안 absolute char offset 도 0 자연 산출
     * (lineIndex == 0 → lineStartCharOffset = 0, segments 0 합 = 0, charOffsetInSegment = 0).
     *
     * # Domain Layer 순수성
     *
     * `android.*` / `androidx.*` 의존 0. 측정은 [LineXGeometry] 를 거쳐 Domain Layer interface
     * [ITextMeasurement] 에 위임한다 (EMU 직접 산술은 [LineXGeometry.locateXInLine] 참조).
     *
     * @param lineLayout paragraph 의 line layout (Tier 1 캐시 hit / miss 산출 결과)
     * @param xInContent contentArea-local X 좌표 (EMU)
     * @param yInParagraph paragraph-local Y 좌표 (EMU, paragraph 시작 기준)
     * @param paragraph hit 한 paragraph (TextHitResult.paragraphId 산출용)
     * @param paragraphIndex hit 한 paragraph 가 owner PermanentPage.flow.paragraphs 안 0-based
     *                       index ([ParagraphSliceEntry.paraIndex] 그대로)
     * @param lineRangeStart viewport 안 line index 범위 시작 (inclusive)
     * @param lineRangeEnd viewport 안 line index 범위 끝 (inclusive)
     * @return hit 한 (line, segment, charOffset) 5-tuple 의 [TextHitResult]
     */
    private fun hitTestInLineLayout(
        lineLayout: ParagraphLineLayout,
        xInContent: Long,
        yInParagraph: Long,
        paragraph: Paragraph,
        paragraphIndex: Int,
        lineRangeStart: Int,
        lineRangeEnd: Int
    ): TextHitResult {
        // === Step 1: line index 결정 (viewport 안 line 범위에서 yInParagraph 검색) ===
        // yInParagraph 는 슬라이스 entry 기준(entry.topYInContent 를 0 으로 보는) 좌표다.
        // 누적 주체는 [PageLayoutMetrics.buildParagraphSliceEntries] 다 — 그 helper 가 viewport 안 부분 height
        // 만 [PageLayoutMetrics.computeParagraphPartialHeight] 로 누적해 entry 에 실으므로, 본 helper 는
        // viewport 의 첫 line ([lineRangeStart]) 부터 0 누적으로 시작 — paragraph 절대
        // 시작점 기준이 아닌 viewport 부분 표시 기준.
        var hitLineIndex = lineRangeEnd  // default — viewport 마지막 line (fallthrough)
        var accumulatedLineY = 0L
        for (lineIdxCandidate in lineRangeStart..lineRangeEnd) {
            val candidateLine = lineLayout.lines[lineIdxCandidate]
            if (yInParagraph < accumulatedLineY + candidateLine.lineHeight) {
                hitLineIndex = lineIdxCandidate
                break
            }
            accumulatedLineY += candidateLine.lineHeight
        }

        // === Step 2·3: X→(segment, charOffset) 역매핑 (locateXInLine 위임) ===
        val (hitSegmentIndex, charOffset) = lineX.locateXInLine(lineLayout, hitLineIndex, xInContent)

        // affinity 압축 — X 초과 arm 이 낸 offset 만 그 라인의 upstream 경계와 일치해
        // Upstream 을 싣는다. 라인 내부·빈 문단 fallback 은 항상 Downstream.
        return TextHitResult(
            paragraphId = paragraph.id,
            paragraphIndex = paragraphIndex,
            lineIndex = hitLineIndex,
            segmentIndex = hitSegmentIndex,
            charOffset = charOffset,
            affinity = lineLayout.affinityForLine(hitLineIndex, charOffset)
        )
    }
}
