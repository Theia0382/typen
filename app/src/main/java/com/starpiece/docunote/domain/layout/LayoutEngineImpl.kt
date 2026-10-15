package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.common.logging.NoOpLogger
import com.starpiece.docunote.domain.common.logging.identityHex
import com.starpiece.docunote.domain.document.flowSegmentsBetween
import com.starpiece.docunote.domain.document.inCompositionOrder
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.cache.LineLayoutCache
import com.starpiece.docunote.domain.layout.engine.FlowPagination
import com.starpiece.docunote.domain.layout.engine.LAYOUT_ENGINE_LOG_TAG
import com.starpiece.docunote.domain.layout.engine.PageLayoutMetrics
import com.starpiece.docunote.domain.layout.engine.PagePromotion
import com.starpiece.docunote.domain.layout.exception.PromotionFailureException
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.CursorAffinity
import com.starpiece.docunote.domain.layout.model.PageBoundaryMetric
import com.starpiece.docunote.domain.layout.model.PageTextSlice
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.ParagraphSliceEntry
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.PromotionResult
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.SelectionFragment
import com.starpiece.docunote.domain.layout.model.TextHitResult
import com.starpiece.docunote.domain.layout.model.VerticalDirection
import com.starpiece.docunote.domain.layout.model.VisualLineNeighbor
import com.starpiece.docunote.domain.layout.model.VisualLineBounds

/**
 * Page-First Domain Model 의 LayoutEngine 표준 구현 — 협력 객체를 조립해 위임하는 파사드.
 *
 * # 구성
 *
 * - [PageLayoutMetrics] (`metrics`) — 책임 A · K: contentArea · line layout · fit 경계 · 표시 슬라이스와
 *   캐시 3개(Tier 1 line layout · Tier 3 boundary metric · 이음매 채록 억제 맵)의 유일한 소유자.
 *   캐시 정책과 무효화 표는 그 KDoc 이 소유한다
 * - [FlowPagination] (`pagination`) — 책임 B · C · D · J: EphemeralPage 자동 생성 · 소멸, 문서 layout ·
 *   reflow, PermanentPage 별 흐름 격리
 * - [PagePromotion] (`promotion`) — 책임 E: 격상 commit-or-throw. reflow 는 `pagination` 에 위임
 * - 이 클래스 본문 — 책임 H · I(hit test · cursor / selection 질의). 모두 `metrics` 의 조회 API 만 쓴다
 *
 * 모든 협력 객체가 `metrics` 한 인스턴스를 공유하므로 레이아웃 · 렌더 · 질의가 같은 line 격자를 본다
 * ("같은 엔진 인스턴스" 전제 — layout-engine Spec §13.1).
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. [textMeasurement] / [lineBreaker] 는 Domain Layer interface
 * (Presentation Layer 가 구현체 주입 — DI 정합).
 *
 * @property textMeasurement 텍스트 폭/높이 측정 interface
 * @property lineBreaker 줄 바꿈 계산 interface
 * @property cacheConfig 캐시 entry 한도 설정 (default: LayoutEngine Spec §13.2 — Tier 1 2,000 /
 *                      Tier 2 200 (정보적 — 측정 구현체 위임) / Tier 3 500).
 * @property logger 이음매 불일치 · caret 격자 불일치 · 상하 이웃 해상 관측 채널. default [NoOpLogger] —
 *                  화면 밖 조립 지점(테스트 전량 + PDF·썸네일 렌더 스택 조립)은 명명 인자만 써서 기본
 *                  [NoOpLogger] 로 남고, 화면 조립(Presentation DI 의 `LayoutEngine` factory)만 실 [Logger] 를
 *                  주입한다 — PDF·썸네일 경로의 감지는 의도적으로 무음이다.
 *
 * @see LayoutEngine
 * @see <a href="/Specs/layout-engine/docunote-layout-engine-spec">LayoutEngine Spec</a>
 */
class LayoutEngineImpl(
    private val textMeasurement: ITextMeasurement,
    private val lineBreaker: ILineBreaker,
    private val cacheConfig: LayoutCacheConfig = LayoutCacheConfig.default(),
    private val logger: Logger = NoOpLogger
) : LayoutEngine {

    /** 캐시 3개의 유일한 소유자 — 계산 · 표시 슬라이스 · 무효화. 모든 협력 객체가 이 인스턴스를 공유한다. */
    internal val metrics = PageLayoutMetrics(lineBreaker, cacheConfig, logger)

    /** EphemeralPage 자동 생성 · 소멸과 문서 layout · reflow. */
    internal val pagination = FlowPagination(metrics)

    override fun computeContentArea(pageSettings: PageSettings): RectEMU = metrics.computeContentArea(pageSettings)

    override fun layoutDocument(document: Document): Document = pagination.layoutDocument(document)

    override fun getLineLayout(
        document: Document,
        paragraphId: ParagraphId,
        contentWidthEmu: Long
    ): ParagraphLineLayout? = metrics.getLineLayout(document, paragraphId, contentWidthEmu)

    override fun invalidateAllCaches() = metrics.invalidateAllCaches()

    override fun applyTextFlowChange(
        document: Document,
        changedPermanentPageIds: Set<PageId>,
        invalidatedParagraphIds: Set<ParagraphId>
    ): Document = pagination.applyTextFlowChange(document, changedPermanentPageIds, invalidatedParagraphIds)

    override fun computePageTextSlice(document: Document, pageId: PageId): PageTextSlice? =
        metrics.computePageTextSlice(document, pageId)

    /** 격상 commit-or-throw (책임 E). */
    internal val promotion = PagePromotion(pagination)

    @Throws(PromotionFailureException::class)
    override fun promote(
        document: Document,
        ephemeralPageId: PageId,
        newOverlay: PageElement?
    ): PromotionResult = promotion.promote(document, ephemeralPageId, newOverlay)

    // ===== Hit Test (책임 H — spec §11) =====

    /**
     * LayoutEngine Spec §11.1 — 텍스트 hit test (Page-local PointEMU →
     * `(paragraphId, paragraphIndex, lineIndex, segmentIndex, charOffset)` 5-tuple).
     *
     * # 책임 (char 단위 정밀도)
     *
     * 사용자 펜 / 터치 좌표 [pointPageLocal] (Page-local EMU) 가 텍스트 영역에 hit 했을 때
     * paragraph / line / segment / char offset 을 매핑하여 [TextHitResult] 반환. char-level
     * 정밀도는 [ITextMeasurement.breakText] 위임으로 산출 (segment 안 X 좌표 → char count).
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
     * [computePageTextSlice] 가 전담한다 — 본 메서드는 그 결과 [PageTextSlice.entries] 를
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
     * - **Tier 3** ([PageLayoutMetrics] 소유): [computePageTextSlice] 가 PermanentPage 분기에서
     *   경유하는 [PageLayoutMetrics.ensurePageBoundaryMetric] 이 fresh miss(부재 또는 산출 원본 불일치) 시 즉시
     *   산출 + store.
     *
     * # Domain Layer 순수성
     *
     * 본 메서드 + helper ([hitTestInLineLayout] / [computePageTextSlice]) 는 `android.*` /
     * `androidx.*` 의존 0. char-level 산출은 [textMeasurement] 의 [ITextMeasurement.breakText]
     * 위임 (Domain Layer interface).
     *
     * @param document hit test 대상 Document
     * @param pageId hit test 대상 Page 의 PageId (PermanentPage / EphemeralPage 모두 가능)
     * @param pointPageLocal Page-local EMU 좌표 (Page 좌상단 = `(0, 0)` 기준)
     * @return hit 한 텍스트 위치의 [TextHitResult]. 적중 게이트 밖(텍스트 extent 밖 여백)
     *         / Page 미발견 / EphemeralPage orphan / `slice.ownerPermanentPageId` 가
     *         `document.pages` 에서 [PermanentPage] 로 해석되지 않는 경우(프로그래밍 오류 —
     *         유효 Document 에서 도달 불가, 위 H 계열 nullable query 의 null 완화 정책을
     *         그대로 따른다) 케이스는 null. 게이트 안이지만 어떤 entry 에도 hit 하지 못한
     *         경우는 마지막 entry 로 clamp 되어 non-null 반환("라인 아래 clamp" 참조) —
     *         슬라이스에 비-EMPTY entry 가 없는 경우(정상 경로 미도달 — §3.4 강제 1줄
     *         배치가 최소 한 줄을 놓는다. 진행 없는 line 을 내는 결함 ILineBreaker 또는
     *         격자 발산으로 entry 전부 EMPTY 인 방어 분기)만 예외적으로 null.
     */
    override fun hitTestText(
        document: Document,
        pageId: PageId,
        pointPageLocal: PointEMU
    ): TextHitResult? {
        // 1. Page 식별 (Document.pages.firstOrNull)
        val page = document.pages.firstOrNull { it.id == pageId } ?: return null

        // 2. contentArea 산출 (게이트 입력 — bounds 검사는 4단계 게이트가 한다).
        //    hitTestInLineLayout 의 xInContent · yInParagraph 는 Long 이라
        // PointEMU.x/y(Long) - RectEMU.left/top(Long) 결과를 narrow 없이 넘긴다.
        val contentArea = computeContentArea(page.pageSettings)
        //    getOrComputeLineLayout / LineLayoutCache.Key.contentWidthEmu 는 Long 폭을 받으므로
        // contentArea.width(Long) 를 narrow 없이 넘긴다.
        val contentWidthEmu = contentArea.width

        // 3. 표시 슬라이스 질의 — 렌더 / hit-test / caret 공유 SSoT (ADR-0036). PermanentPage /
        // EphemeralPage 분기의 fit 경계 vs flowRange 산출은 computePageTextSlice 가 전담한다.
        val slice = computePageTextSlice(document, pageId) ?: return null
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
     * - `right` = `contentArea.left + max(그 문단 [ParagraphLineLayout.maxLineWidth])` — 그
     *   페이지 표시 line 의 `line.width` 최댓값보다 넓은 **문단 전체** 최댓값이다. 정렬
     *   안전: CENTER/RIGHT 의 line 시작 X 가 문단 전체 최대 폭 기준(TextRendererImpl)이라
     *   글리프 advance 박스가 `[left, left+maxLineWidth)` 를 넘지 않는 것은 이 값일 때만
     *   보장된다. 편차는 문단이 페이지를 걸치고 최대 폭 line 이 다른 페이지에 있을 때만
     *   생기며 상한은 강제 1문자에서 한 글리프 advance 차다.
     * - `left` = `contentArea.left`
     *
     * 비-EMPTY entry 가 하나도 없으면 `null` (게이트는 contentArea 만으로 판정).
     *
     * # 산출 위치 — `PageTextSlice` 필드 신설 없음
     *
     * extent 의 유일 소비처는 이 게이트다 — 렌더는 소비하지 않으므로 공유 data class
     * ([PageTextSlice] / [ParagraphSliceEntry])를 넓히지 않고 이 메서드가 슬라이스 +
     * [PageLayoutMetrics.getOrComputeLineLayout] 조회로 직접 산출한다(YAGNI). [hitTestText] 가 [computePageTextSlice]
     * 직후 호출하며 그 안의 `buildParagraphSliceEntries` 가 entry 마다 이미
     * [PageLayoutMetrics.getOrComputeLineLayout] 을 호출해 Tier 1([PageLayoutMetrics] 소유)을 채우므로, 여기서 같은 키
     * (`paragraphId × contentWidthEmu × contentHash`)로 다시 읽는 조회는 warm hit 이 구성상
     * 보장된다(한 페이지 문단 수 ≪ 캐시 용량) — O(entries) 해시 조회이며 줄바꿈 재산출은
     * 없다. 탭 · long-press 경로([EditorEngineImpl.executeSelectWordAt] /
     * [EditorEngineImpl.resolveCursorAtPoint]) 한정이고 매 프레임 렌더 경로에는 없다.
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
        var maxWidth = 0L
        for (entry in visibleEntries) {
            minTopYInContent = minOf(minTopYInContent, entry.topYInContent)
            maxBottomYInContent = maxOf(maxBottomYInContent, entry.topYInContent + entry.partialHeight)
            val paragraph = ownerParagraphs[entry.paraIndex]
            val lineLayout = metrics.getOrComputeLineLayout(paragraph, contentWidthEmu)
            maxWidth = maxOf(maxWidth, lineLayout.maxLineWidth)
        }

        return RectEMU(
            left = contentArea.left,
            top = contentArea.top + minTopYInContent,
            right = contentArea.left + maxWidth,
            bottom = contentArea.top + maxBottomYInContent
        )
    }

    /**
     * LayoutEngine Spec §11.2 — overlay (PageElement) hit test
     * (Page-local PointEMU → 합성 순서 최상위 후보).
     *
     * # 책임 (합성 역순 + 후보 한정 + 첫 hit)
     *
     * 사용자 좌표 [pointPageLocal] 이 자유 배치 element ([PageElement]) 에 hit 했는지 검사.
     * [inCompositionOrder] 결과를 뒤집어(합성 순서 최상위부터) [isCandidate] 를 만족하는
     * element 중 첫 hit element 를 반환한다 — 후보가 아닌 element 는 그 자체가 위에 있어도
     * 그 아래 후보의 hit 를 막지 않는다.
     *
     * # EphemeralPage 처리 (I-EP1)
     *
     * EphemeralPage 의 overlays 는 항상 빈 list (I-EP1) 이므로 EphemeralPage 의 hit test 는
     * 항상 null 반환 (spec §11.2 정합).
     *
     * # 정밀 hit test 위임 (spec §11.2)
     *
     * 본 메서드는 element 의 단순 [PageElement.bounds] 검사만 수행. element 자체의 정밀 hit
     * test (예: Stroke 의 path 안 hit / Image 의 alpha 채널 검사) 는 호출자 (Editor) 영역.
     *
     * @param document hit test 대상 Document
     * @param pageId hit test 대상 Page 의 PageId
     * @param pointPageLocal Page-local EMU 좌표
     * @param isCandidate 선택 가능 여부 판정 — 참인 element 만 hit 후보로 삼는다.
     * @return hit 한 [PageElement] (합성 순서 최상위 후보) 또는 null (Page 미발견 / EphemeralPage /
     *         어떤 후보의 bounds 에도 hit 안 함)
     */
    override fun hitTestOverlay(
        document: Document,
        pageId: PageId,
        pointPageLocal: PointEMU,
        isCandidate: (PageElement) -> Boolean
    ): PageElement? {
        // 1. Page 식별
        val page = document.pages.firstOrNull { it.id == pageId } ?: return null

        // 2. EphemeralPage 분기 — overlays 항상 빈 list (I-EP1) → null
        if (page is EphemeralPage) return null

        // 3. PermanentPage 분기 — overlays 의 합성 순서 역순에서 후보 중 첫 hit 반환
        val permanentPage = page as? PermanentPage ?: return null
        return permanentPage.overlays
            .inCompositionOrder()
            .asReversed()
            .firstOrNull { element ->
                if (!isCandidate(element)) return@firstOrNull false
                // transform 보유 type (Shape/Image) 은 탭점을 element 의 변환으로 역변환한 뒤
                // raw bounds.contains 로 검사한다. 회전·이동·스케일된 element 의 화면상 가시
                // 위치를 정확히 hit 하기 위함 (회전 사각형 → 역회전 환원).
                // PageElement sealed interface 는 transform 을 노출하지 않으므로 구체 type 으로
                // narrowing 한다. 역변환 산식 (inverseApplyWithBounds) 의 pivot 은 element.bounds
                // 중심이다. ShapeElement 는 bounds ≈ geometry.calculateBounds() (RectEMU.EPSILON 이내)
                // 이고 handle 경로도 bounds 중심이라 ≤1 EMU 동치. crop 이 적용된 ImageElement 도
                // handle·committed 렌더·first-select 판정이 모두 가시 crop-window 중심(bounds 중심)
                // pivot 으로 통일되어 있어, off-center crop 이미지의 body 재선택이 렌더와 정합한다.
                // isIdentity() 변환은 point 를 그대로 반환하므로 미변환 element 는 raw contains 와 동치.
                // 종류별 갈래는 포괄 갈래 없이 쓴다 — 새 PageElement 종류는 여기서 변환 보유
                // 여부를 정해야 컴파일된다(element 종류 추가 가이드: Wiki /Guidelines/element종류추가가이드).
                val testPoint = when (element) {
                    is ShapeElement ->
                        element.transform.inverseApplyWithBounds(pointPageLocal, element.bounds)
                    is ImageElement ->
                        element.transform.inverseApplyWithBounds(pointPageLocal, element.bounds)
                    is StrokeElement -> pointPageLocal   // transform 미보유 → raw
                }
                element.bounds.contains(testPoint.x, testPoint.y)
            }
    }

    /**
     * run 열의 advance 폭 합(EMU) — [textMeasurement] 에 위임하는 단순 합. 줄바꿈·wrap 을
     * 고려하지 않는다 (LayoutEngine KDoc "measureRunsWidth" 참조).
     */
    override fun measureRunsWidth(runs: List<Run>): Long =
        runs.sumOf { textMeasurement.measureTextWidth(it.format, it.text) }

    // ===== helper — Hit Test =====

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
     * ([locateXInLine] 위임 — segment 누적 X 스캔 + [textMeasurement.breakText] + paragraph-안
     * absolute char offset 산출)은 이 helper 가 수직 이동 이웃 해상
     * ([resolveVerticalNeighbor])과 공유한다. 산식 자체는 위임 전과 한 글자도 바뀌지 않았다.
     *
     * # 빈 paragraph 처리
     *
     * paragraph.runs 가 모두 빈 경우, [ILineBreaker] 가 segments=0 인 단일 빈 line 반환.
     * [locateXInLine] 의 segments 순회 loop 가 자연 종료 (segments 가 empty) — `hitSegmentIndex = 0`,
     * `charOffsetInSegment = 0` 반환. paragraph-안 absolute char offset 도 0 자연 산출
     * (lineIndex == 0 → lineStartCharOffset = 0, segments 0 합 = 0, charOffsetInSegment = 0).
     *
     * # EMU 직접 산술 (textMeasurement.breakText 위임)
     *
     * [textMeasurement.breakText] 의 `maxWidthEmu` 인자에 segment 안 X 좌표 (xInSeg, EMU) 를
     * 직접 전달. 단위 변환은 ITextMeasurement 구현체 내부 책임 — Domain Layer에서는 EMU만 취급.
     *
     * # Domain Layer 순수성
     *
     * `android.*` / `androidx.*` 의존 0. [textMeasurement] 는 Domain Layer interface 위임.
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
        // 누적 주체는 [buildParagraphSliceEntries] 다 — 그 helper 가 viewport 안 부분 height
        // 만 [computeParagraphPartialHeight] 로 누적해 entry 에 실으므로, 본 helper 는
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
        val (hitSegmentIndex, charOffset) = locateXInLine(lineLayout, hitLineIndex, xInContent)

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

    /**
     * line 안 contentArea-local X 좌표 → (segment, paragraph-안 absolute char offset) 역매핑.
     *
     * [hitTestInLineLayout] (탭 hit-test)과 [resolveVerticalNeighbor] (수직 이동 goal X 역매핑)가
     * 공유하는 X→offset 산식의 유일한 정의 — 두 소비자 모두 line index 를 먼저 정한 뒤 (탭은 Y
     * 스캔으로, 수직 이동은 이웃 line 탐색으로) 이 helper 로 X 를 char offset 으로 바꾼다.
     *
     * # 알고리즘 (2-step)
     *
     * **segment / charOffsetInSegment 결정**: [lineIndex] 줄의 segments 순회 + 누적 X 검사.
     * `xInContent` 가 segment 의 누적 X + widthEMU 를 초과하지 않는 첫 segment 가 hit. segment 안
     * char offset 은 [textMeasurement.breakText] 위임으로 산출 (segment 의 Run.text 의
     * [LineSegment.startOffset] ~ [LineSegment.endOffset] 범위, 최대 폭 = xInSeg EMU). 두 fallthrough
     * arm 은 결과가 다르다 — segments 가 비어있으면(빈 paragraph) segmentIndex 0 / offset 0, X 가
     * 모든 segment 너비 합을 초과하면 마지막 segment 의 끝으로 clamp.
     *
     * **paragraph-안 absolute char offset 산출**: [ParagraphLineLayout.lineStartCharOffset] +
     * hit line 안 이전 segments 의 length 합 + segment 안 char offset.
     *
     * # EMU 직접 산술 (textMeasurement.breakText 위임)
     *
     * [textMeasurement.breakText] 의 `maxWidthEmu` 인자에 segment 안 X 좌표 (xInSeg, EMU) 를
     * 직접 전달. 단위 변환은 ITextMeasurement 구현체 내부 책임 — Domain Layer에서는 EMU만 취급.
     *
     * # Domain Layer 순수성
     *
     * `android.*` / `androidx.*` 의존 0. [textMeasurement] 는 Domain Layer interface 위임.
     *
     * @param lineLayout paragraph 의 line layout (Tier 1 캐시 hit / miss 산출 결과)
     * @param lineIndex 대상 줄의 0-based 인덱스 ([lineLayout].lines 안)
     * @param xInContent contentArea-local X 좌표 (EMU)
     * @return (segmentIndex, paragraph-안 absolute char offset)
     */
    private fun locateXInLine(
        lineLayout: ParagraphLineLayout,
        lineIndex: Int,
        xInContent: Long
    ): Pair<Int, Int> {
        val hitLine = lineLayout.lines[lineIndex]

        var segmentCumulativeX = 0L
        var hitSegmentIndex = 0
        var charOffsetInSegment = 0
        var foundSegment = false

        for ((segmentIdxCandidate, lineSegment) in hitLine.segments.withIndex()) {
            if (xInContent < segmentCumulativeX + lineSegment.widthEMU) {
                hitSegmentIndex = segmentIdxCandidate
                // segment 안 char offset 산출 — textMeasurement.breakText 위임 (EMU 직접 전달)
                val xInSegmentEmu = (xInContent - segmentCumulativeX).coerceAtLeast(0L)
                // breakText 는 Run.text[start..end) 안에서 maxWidthEmu 안에 들어가는 char count 반환.
                // start = lineSegment.startOffset (LineSegment.startOffset — Run.text 안 0-based offset),
                // end = lineSegment.endOffset.
                val segmentRunText = lineSegment.run.text
                val segmentStartInRun = lineSegment.startOffset
                val segmentEndInRun = lineSegment.endOffset
                val charsFitWithinXInSegment = textMeasurement.breakText(
                    format = lineSegment.run.format,
                    text = segmentRunText,
                    start = segmentStartInRun,
                    end = segmentEndInRun,
                    maxWidthEmu = xInSegmentEmu
                )
                // breakText 반환값은 segment 안 fit char count (segment-local) — 그대로 사용.
                // 단, segment 의 length (= segmentEndInRun - segmentStartInRun) 를 초과하면 clamp.
                charOffsetInSegment = charsFitWithinXInSegment.coerceIn(0, lineSegment.length)
                foundSegment = true
                break
            }
            segmentCumulativeX += lineSegment.widthEMU
        }

        // segments 가 비어있거나 (빈 paragraph) X 가 모든 segment 너비 합을 초과한 경우,
        // 마지막 segment 의 끝 위치로 fallthrough.
        if (!foundSegment) {
            if (hitLine.segments.isEmpty()) {
                // 빈 paragraph  — segmentIndex = 0 / charOffsetInSegment = 0 자연 정합.
                hitSegmentIndex = 0
                charOffsetInSegment = 0
            } else {
                // X 가 line 의 모든 segment 폭 합 초과 — 마지막 segment 의 끝으로 clamp.
                hitSegmentIndex = hitLine.segments.lastIndex
                charOffsetInSegment = hitLine.segments[hitSegmentIndex].length
            }
        }

        // paragraph-안 absolute char offset 산출.
        val lineStartCharOffset = lineLayout.lineStartCharOffset(lineIndex)
        // hit line 안 이전 segments 의 length 합.
        val charOffsetInLineBeforeHitSegment = hitLine.segments
            .take(hitSegmentIndex)
            .sumOf { it.length }
        val charOffset = lineStartCharOffset + charOffsetInLineBeforeHitSegment + charOffsetInSegment

        return hitSegmentIndex to charOffset
    }

    // =============================================================
    // cursor / selection query (책임 I — spec §10)
    // =============================================================

    /**
     * LayoutEngine Spec §10.1 — `(paragraphId, charOffset)` → caret rectangle 산출.
     *
     * # 책임 (책임 I)
     *
     * 사용자 텍스트 cursor 의 `(paragraphId, charOffset)` 가 표시되는 화면 위치를 [CaretPosition]
     * 으로 반환. caret 의 [RectEMU] width = [CARET_WIDTH_EMU] (1 EMU — 시각상 의미 없음, 단순
     * 위치 marker). height = paragraph 의 line height. 좌표계는 displayPage Page-local EMU.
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
     * 5. effectiveLineIndex 라인 기준으로 line 안 char offset + segment 누적 X 산출
     *    (textMeasurement.measureTextWidth 위임)
     * 6. paragraphTopInDisplay 산출 (computePageTextSlice 의 entry lookup — entry.topYInContent)
     * 7. caret RectEMU 빌드 (left = contentArea.left + xOffset, top = contentArea.top +
     *    paragraphTopInDisplay + lineTopOffset, width = CARET_WIDTH_EMU, height = line.lineHeight)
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
     * (paraIndex == lastFitParaIndex && lastFitCharInPara > 0), [findParagraphLocation] 이
     * `charOffset` 을 활용하여 cursor 가 P 안 (charOffset < lastFitCharInPara) / 자식 안 (>=)
     * 인지 disambiguate. 시각상 cursor 가 정확한 displayPage 안에 위치 보장.
     *
     * # EphemeralPage 의 paragraph viewport 보정
     *
     * paragraph 가 자식 EphemeralPage 안에 표시되는 경우, viewport 시작점이 paragraph 시작 char
     * offset 0 이 아닌 `flowRange.startCharInPara` 이므로 line / Y 계산 시 보정 필요. 본 구현은
     * paragraph 의 *전체* line layout 을 산출하지만, [computePageTextSlice] 가 반환하는 entry 의
     * `visibleLines.first` 를 viewport 시작 line 으로 삼아 [computeLineTopOffsetInViewport] 가
     * 그 line 을 0 으로 보정 (paragraph 의 viewport 안 부분만 누적).
     *
     * # 빈 paragraph 처리
     *
     * paragraph.runs 가 모두 빈 경우, [ILineBreaker] 가 segments=0 인 단일 빈 line 반환. line.segments
     * 순회 loop 가 자연 종료 — `xOffsetEmu = 0` (line 시작점). caret = paragraph 시작 위치
     * (Enter 직후 빈 paragraph 의 cursor 정합).
     *
     * # Domain Layer 순수성
     *
     * `android.*` / `androidx.*` 의존 0. [textMeasurement] / [lineBreaker] (Domain Layer interface)
     * 위임만 수행.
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
    override fun resolveCaretPosition(
        document: Document,
        paragraphId: ParagraphId,
        charOffset: Int,
        affinity: CursorAffinity
    ): CaretPosition? {
        // Step 1 — paragraph 위치 (containingPermanentPage, paraIndexInPermanentPage, displayPage) 식별
        var location = findParagraphLocation(document, paragraphId, charOffset, affinity) ?: return null
        val paragraph = location.containingPermanentPage.flow.paragraphs[location.paraIndexInPermanentPage]
        val safeCharOffset = charOffset.coerceAtLeast(0)

        // Step 2 — contentArea + line layout 조회 (Tier 1 cache hit / miss)
        //    getOrComputeLineLayout / LineLayoutCache.Key.contentWidthEmu 는 Long 폭을 받으므로
        // contentArea.width(Long) 를 narrow 없이 넘긴다.
        var displayPage = location.displayPage
        var contentArea = computeContentArea(displayPage.pageSettings)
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
            location = findParagraphLocation(document, paragraphId, charOffset, CursorAffinity.Downstream)
                ?: return null
            displayPage = location.displayPage
            contentArea = computeContentArea(displayPage.pageSettings)
            lineLayout = metrics.getOrComputeLineLayout(paragraph, contentArea.width)
        }

        // Step 3 — line index 결정 (경계 offset 은 effectiveAffinity 가 앞/다음 라인을 가른다)
        val lineIndex = lineLayout.resolveLineIndex(safeCharOffset, location.effectiveAffinity)
        if (lineIndex !in lineLayout.lines.indices) return null

        // Step 4 — paragraphTopInDisplay 산출 (computePageTextSlice entry lookup — ADR-0036 단일 생산자)
        // entry 부재는 findParagraphLocation 이 이미 확정한 displayPage 안에 이 paragraph 의 슬라이스
        // 항목이 없다는 뜻 — caret 은 이미 disambiguate 된 displayPage 1곳을 묻는 점 질의이므로
        // 부재가 불변식 위반이다. fail-loud (§3.4 caret 처분 — selection 의 skip 처분과 다르다).
        val slice = computePageTextSlice(document, displayPage.id)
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

        // Step 6 — line 안 segment 누적 X + segment 안 부분 폭 산출 (textMeasurement 위임)
        // segment.widthEMU 는 EMU 단위 — line 안 누적 X 산출에 직접 사용. segment 안 부분 폭은
        // textMeasurement.measureTextWidth (EMU 반환) 로 segment 안 부분 폭 산출.
        val xOffsetEmu = computeXOffsetInLine(targetLine, targetCharOffsetInLine)

        // Step 7 — line 의 paragraph-local Y 산출 (paragraph 의 line 0 기준)
        // EphemeralPage viewport 안 paragraph 의 경우, viewport 시작 line 까지의 누적 height 가
        // paragraphTopInDisplay 에 이미 반영되었으므로 lineTopOffset 은 paragraph 시작 line 0 기준.
        val lineTopOffsetInViewport = computeLineTopOffsetInViewport(
            lineLayout = lineLayout,
            viewportLineStart = viewportLineStart,
            targetLineIndex = effectiveLineIndex
        )

        // Step 8 — caret RectEMU 빌드 (Page-local EMU)
        val caretLeft = contentArea.left + xOffsetEmu
        val caretTop = contentArea.top + paragraphTopInDisplay + lineTopOffsetInViewport
        val caretRect = RectEMU(
            left = caretLeft,
            top = caretTop,
            right = caretLeft + CARET_WIDTH_EMU,
            bottom = caretTop + targetLine.lineHeight
        )

        return CaretPosition(
            pageId = displayPage.id,
            rect = caretRect,
            baselineOffsetEmu = targetLine.baselineOffset
        )
    }

    /**
     * (paragraphId, charOffset) 이 놓인 시각 라인 (wrap 라인) 의 사실 — [resolveCaretPosition] 의
     * 부분집합(Y 산출 없음, 슬라이스 조회 없음).
     *
     * @see com.starpiece.docunote.domain.layout.LayoutEngine.locateVisualLine
     */
    override fun locateVisualLine(
        document: Document,
        paragraphId: ParagraphId,
        charOffset: Int,
        affinity: CursorAffinity
    ): VisualLineBounds? {
        var location = findParagraphLocation(document, paragraphId, charOffset, affinity) ?: return null
        val paragraph = location.containingPermanentPage.flow.paragraphs[location.paraIndexInPermanentPage]
        val safeCharOffset = charOffset.coerceAtLeast(0)
        var contentArea = computeContentArea(location.displayPage.pageSettings)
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
            location = findParagraphLocation(document, paragraphId, charOffset, CursorAffinity.Downstream)
                ?: return null
            contentArea = computeContentArea(location.displayPage.pageSettings)
            lineLayout = metrics.getOrComputeLineLayout(paragraph, contentArea.width)
        }

        val lineIndex = lineLayout.resolveLineIndex(safeCharOffset, location.effectiveAffinity)
        val line = lineLayout.lines.getOrNull(lineIndex) ?: return null
        val lineStart = lineLayout.lineStartCharOffset(lineIndex)
        // X 는 현행 그대로 이 라인 안 char offset 산식을 쓴다 — upstream 이면 charOffsetInLine 이
        // 그 라인의 전체 segment 문자수와 같아, 별도 산식 없이 그 라인 끝 X 가 그대로
        // 나온다(ADR-0106).
        val x = computeXOffsetInLine(line, (safeCharOffset - lineStart).coerceAtLeast(0))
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
     * step 1 의 [findParagraphLocation] 실패는 null 이 아니라 fail-loud 다 — 정상 경로에서는
     * 호출자가 같은 (document, paragraphId, charOffset) 으로 [locateVisualLine] 을 먼저 불러
     * 이미 성공을 확인했고 [findParagraphLocation] 은 결정론적이므로, 두 호출 사이에 결과가
     * 갈릴 수 없다. 이 질의의 null 이 "문서 끝" 한 가지 뜻만 갖게 하려면(슬라이스 불변식 위반
     * 3 지점과 같은 처분) step 1 도 같은 등급으로 올려야 한다.
     *
     * 후보 라인이 발견된 표시 페이지와 역매핑 산출 offset 의 귀속 페이지가 어긋나는 교차 세대
     * 이음매 형상의 재확인·보정은 [isAttributedToDisplayPage]·[reconcileCharOffsetWithDisplayPage]
     * 로 위임된다(ADR-0064).
     *
     * 후보 확정 뒤 `reconcileCharOffsetWithDisplayPage` 직후를 `logger.debug` 로 채록한다
     * — 문서 끝(반환 null) 경로는 채록하지 않는다.
     *
     * @see com.starpiece.docunote.domain.layout.LayoutEngine.resolveVerticalNeighbor
     */
    override fun resolveVerticalNeighbor(
        document: Document,
        paragraphId: ParagraphId,
        charOffset: Int,
        affinity: CursorAffinity,
        direction: VerticalDirection,
        goalXInContent: Long
    ): VisualLineNeighbor? {
        val location = findParagraphLocation(document, paragraphId, charOffset, affinity)
            ?: error(
                "resolveVerticalNeighbor: paragraph not found (paragraphId=${paragraphId.raw}, " +
                    "charOffset=$charOffset) — 정상 경로는 locateVisualLine 이 먼저 같은 인자로 " +
                    "성공한 뒤에만 이 질의를 부른다"
            )
        val displayPage = location.displayPage
        val paraIndex = location.paraIndexInPermanentPage
        val contentArea = computeContentArea(displayPage.pageSettings)
        val paragraph = location.containingPermanentPage.flow.paragraphs[paraIndex]
        val lineLayout = metrics.getOrComputeLineLayout(paragraph, contentArea.width)
        val lineIndex = lineLayout.resolveLineIndex(charOffset.coerceAtLeast(0), location.effectiveAffinity)

        val slice = computePageTextSlice(document, displayPage.id)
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
        val resolvedCharOffset = if (goalXInContent >= targetLine.width) {
            targetLayout.lineEndCaretOffset(candidate.lineIndex)
        } else {
            locateXInLine(targetLayout, candidate.lineIndex, goalXInContent).second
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
                "aff=$reconciledAffinity engine=${identityHex(this)}"
        )
        return VisualLineNeighbor(
            targetParagraph.id,
            candidate.lineIndex,
            reconciledCharOffset,
            reconciledAffinity
        )
    }

    /**
     * 후보 표시 페이지 [displayPage] 가 [paraIndex] 에 부여하는 raw char 구간 — arm 마다 원천이
     * 다르다.
     *
     * - [EphemeralPage]: 자기 [EphemeralPage.flowRange] 의 원본 char 구간(스냅 없음, layout-engine
     *   spec §10.1) — [reconcileCharOffsetWithDisplayPage] 의 보정 경로가 실제로 타는 유일 arm.
     * - [PermanentPage]: 부모 fit 경계 구간(스냅 산출과 같은 원천이라 raw 가 아니다) — sealed
     *   `when` 완결을 위한 total-function arm 이며, 부모 표시 페이지의 재확인 불일치는 구조적으로
     *   불가능하다(입력 커서와 (a)/(b) arm 후보가 같은 [PageLayoutMetrics.ensurePageBoundaryMetric] 산출을 공유).
     *
     * @param inclusiveEnd 이 문단의 이음매 offset 을 [displayPage] 에 포함할지 — 호출자
     *        [reconcileCharOffsetWithDisplayPage] 가 재확인 대상 offset 의 압축 affinity 로 정한다
     * @return raw char 구간, 또는 null([paraIndex] 가 [displayPage] 밖)
     */
    private fun rawCharRangeOnDisplayPage(displayPage: Page, paraIndex: Int, inclusiveEnd: Boolean): IntRange? =
        when (displayPage) {
            is PermanentPage -> parentFitCharRange(metrics.ensurePageBoundaryMetric(displayPage), paraIndex, inclusiveEnd)
            is EphemeralPage -> displayPage.flowRange.rawCharRangeInParagraph(paraIndex, inclusiveEnd)
        }

    /**
     * [resolveVerticalNeighbor] 이 재확인의 재료로 쓰는 술어 — [charOffset] 이 귀속 권위
     * ([findParagraphLocation])가 `(paragraphId, charOffset)` 에 부여하는 표시 페이지와
     * [displayPageId] 가 같은지, 엄격 동일성으로만 판정한다.
     *
     * 예외를 던지지 않는다 — [resolveCaretPosition]·`runCatching` 을 쓰지 않는다. null(문단
     * 미발견 — 정상 경로 도달 불가)은 동일성 실패로 취급한다. [CaretPosition.pageId] 는
     * [findParagraphLocation] 산출 `displayPage.id` 와 구성상 동일하므로, 이 술어는
     * [resolveCaretPosition] 과 같은 권위를 X·Y 산출(슬라이스 재조립 + [ITextMeasurement] 위임)
     * 없이 소비한다.
     *
     * @param affinity [charOffset] 이 압축하는 [CursorAffinity] — 재확인은 이 축까지 포함해
     *        귀속 권위와 같은 조건으로 판정한다(ADR-0107). 기본값 없음 — 호출자가 매번
     *        압축한 값을 명시한다
     * @return [charOffset] 의 귀속 표시 페이지가 [displayPageId] 와 같으면 true
     */
    private fun isAttributedToDisplayPage(
        document: Document,
        paragraphId: ParagraphId,
        charOffset: Int,
        affinity: CursorAffinity,
        displayPageId: PageId
    ): Boolean = findParagraphLocation(document, paragraphId, charOffset, affinity)?.displayPage?.id == displayPageId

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
        if (isAttributedToDisplayPage(
                document, targetParagraphId, resolvedCharOffset, resolvedAffinity, candidate.displayPageId
            )
        ) {
            return resolvedCharOffset
        }
        val displayPage = document.pages.firstOrNull { it.id == candidate.displayPageId }
            ?: throw IllegalStateException(
                "Internal: candidate displayPage not found (displayPageId=${candidate.displayPageId.raw})"
            )
        val rawRange = rawCharRangeOnDisplayPage(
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
        return if (isAttributedToDisplayPage(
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
     * [pageIndices] 의 각 페이지에서 [computePageTextSlice] 가 null 이거나 non-EMPTY entry 가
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
            val pageSlice = computePageTextSlice(document, page.id) ?: continue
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
                    contentArea = computeContentArea(page.pageSettings),
                    displayPageId = page.id
                )
            }
        }
        return null
    }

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
    override fun resolveSelectionBounds(
        document: Document,
        startParagraphId: ParagraphId,
        startCharOffset: Int,
        endParagraphId: ParagraphId,
        endCharOffset: Int
    ): List<SelectionFragment> {
        // Step 1 — start / end ParagraphLocation 식별 (charOffset disambiguate)
        // 선택 산출은 affinity 를 받지 않는다 — 축이 도달하지 않는 경로라 Downstream 을
        // 명시한다(ADR-0107 5항).
        val startLocation = findParagraphLocation(
            document, startParagraphId, startCharOffset, CursorAffinity.Downstream
        ) ?: return emptyList()
        val endLocation = findParagraphLocation(document, endParagraphId, endCharOffset, CursorAffinity.Downstream)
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
            val displayPagesForParagraph = findDisplayPagesForParaIndex(
                document = document,
                parentPermanentPage = parentPermanentPage,
                paraIndex = paraIndex
            )

            for (displayPage in displayPagesForParagraph) {
                val contentArea = computeContentArea(displayPage.pageSettings)
                // getOrComputeLineLayout / LineLayoutCache.Key.contentWidthEmu 는 Long 폭을 받으므로
                // contentArea.width(Long) 를 narrow 없이 넘긴다.
                val lineLayout = metrics.getOrComputeLineLayout(paragraph, contentArea.width)

                // displayPage 의 viewport 안 line index 범위 + paragraph 시작 Y — computePageTextSlice
                // entry lookup (ADR-0036 단일 생산자). entry 부재(= 이 displayPage 에 이 paragraph 가
                // 표시되지 않음)는 selection 이 displayPage 를 순회하며 묻는 정상 입력이므로 skip
                // (caret 의 fail-loud 처분과 다르다 — §3.4).
                val slice = sliceByPage.getOrPut(displayPage.id) {
                    computePageTextSlice(document, displayPage.id)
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

    // ===== helper — paragraph 위치 식별 (책임 I) =====

    /**
     * paragraph 의 displayPage 식별 (charOffset disambiguate).
     *
     * # 책임
     *
     * Document 안 모든 PermanentPage 를 순회하여 [paragraphId] 가 속한 PermanentPage P 를 검색
     * 후, P 의 fit 영역 + 자식 EphemeralPage chain 중 paragraph 의 (paraIndex, charOffset) 위치가
     * 표시되는 displayPage 를 disambiguate. paragraph 한 페이지 초과 케이스 (paragraph 가 P fit +
     * 자식 EphemeralPage 에 걸친 경우) 에서 [charOffset] 으로 정확한 displayPage 식별.
     *
     * # disambiguate 알고리즘
     *
     * 1. paragraph 의 paraIndex < lastFitParaIndex → 완전히 P fit 안. displayPage = P.
     * 2. paragraph 의 paraIndex == lastFitParaIndex && lastFitCharInPara > 0 → P fit + 자식 분할.
     *    - charOffset < lastFitCharInPara → P fit 안. displayPage = P.
     *    - charOffset >= lastFitCharInPara → 자식 안. [findChildEphemeralForParaIndexAndCharOffset]
     *      로 자식 검색.
     * 3. paragraph 의 paraIndex == lastFitParaIndex && lastFitCharInPara == 0 → 완전히 자식 안.
     *    [findChildEphemeralForParaIndexAndCharOffset] 로 자식 검색.
     * 4. paragraph 의 paraIndex > lastFitParaIndex → 완전히 자식 chain 안.
     *    [findChildEphemeralForParaIndexAndCharOffset] 로 자식 chain 안 disambiguate.
     *
     * 이 부모 fit 경계 술어(1·2 의 `< lastFitParaIndex` / `lastFitCharInPara > 0` 분기)의 range 형
     * 정의는 [parentFitCharRange] 가 SSoT 다 — 이 메서드 본문은 charOffset 을 포함한 술어라
     * 동치가 `charOffset ≥ 0`(I-CUR1, `com.starpiece.docunote.domain.editor.Cursor`) 위에서만
     * 성립해 그대로 유지한다.
     *
     * # viewport 안 paragraph 시작 line 산출
     *
     * viewport 안 paragraph 시작 line index 는 이 메서드가 산출하지 않는다 — caret / selection
     * 소비자가 [computePageTextSlice] 의 entry(`visibleLines.first`)로 직접 얻는다 (표시 슬라이스
     * 단일 생산자 — ADR-0036).
     *
     * # 캐시 활용
     *
     * Tier 3([PageLayoutMetrics] 소유) 활용 — [PageLayoutMetrics.ensurePageBoundaryMetric] 으로 fresh hit 보장(산출
     * 원본 자기 검증).
     *
     * # affinity 정규화 (ADR-0106 · ADR-0107)
     *
     * [affinity] 가 [CursorAffinity.Upstream] 이면, 이 문단의 소유 [PermanentPage] 자신의
     * `pageSettings` 로 얻은 line 격자에서 `charOffset` 이 비말단·비공 라인의 `endCharOffset`
     * 인지를 [ParagraphLineLayout.upstreamLineIndexOrNull] 로 먼저 검사한다 — 그 결과
     * ([ParagraphLocation.effectiveAffinity])가 부모 fit 술어([parentFitCharRange])와 자식
     * chain 술어([FlowRange.rawCharRangeInParagraph]) 양쪽의 `inclusiveEnd` 를 함께 결정해,
     * 페이지 귀속과 라인 귀속이 같은 정규화 값에서 파생된다(ADR-0107 2항). 이 정규화 격자(소유
     * PermanentPage)가 소비 시점 렌더 격자(표시 Page)와 같다는 전제는 I-EP2 다 — 그 전제가
     * 깨진 문서의 방어는 [resolveCaretPosition]·[locateVisualLine] 의 재질의가 맡는다.
     *
     * @param document 입력 Document
     * @param paragraphId 검색 대상 paragraph 식별자
     * @param charOffset paragraph 안 0-based char offset (paragraph 한 페이지 초과 disambiguate 용)
     * @param affinity charOffset 이 wrap 경계일 때 앞 라인(Upstream) / 다음 라인(Downstream) 중
     *        어느 쪽을 겨냥하는지 — 기본값 없음, 페이지 fit 경계도 같은 축을
     *        받는다(ADR-0107)
     * @return 식별된 [ParagraphLocation] 또는 null (paragraph 가 어느 PermanentPage 에도 없음 또는
     *         자식 chain 안에서도 미발견 — I-PP4 위반 케이스 시)
     */
    private fun findParagraphLocation(
        document: Document,
        paragraphId: ParagraphId,
        charOffset: Int,
        affinity: CursorAffinity
    ): ParagraphLocation? {
        for (page in document.pages) {
            if (page !is PermanentPage) continue
            val paraIndex = page.flow.paragraphs.indexOfFirst { it.id == paragraphId }
            if (paraIndex < 0) continue

            val metric = metrics.ensurePageBoundaryMetric(page)

            // 정규화 — Upstream 요청일 때만 소유 PermanentPage 자신의 line 격자를 조회한다
            // (Downstream 요청은 조회 없이 즉시 Downstream — 선택 경로 비용 0).
            val effectiveAffinity = if (affinity == CursorAffinity.Upstream) {
                val ownerContentArea = computeContentArea(page.pageSettings)
                val paragraph = page.flow.paragraphs[paraIndex]
                val ownerLineLayout = metrics.getOrComputeLineLayout(paragraph, ownerContentArea.width)
                if (ownerLineLayout.upstreamLineIndexOrNull(charOffset) != null) {
                    CursorAffinity.Upstream
                } else {
                    CursorAffinity.Downstream
                }
            } else {
                CursorAffinity.Downstream
            }
            val inclusiveEnd = effectiveAffinity == CursorAffinity.Upstream

            // 부모 fit 술어 — 인라인 비교를 range 의 contains 로 접은 단일
            // 정의(parentFitCharRange).
            val fitRange = parentFitCharRange(metric, paraIndex, inclusiveEnd)
            if (fitRange != null && charOffset in fitRange) {
                return ParagraphLocation(
                    containingPermanentPage = page,
                    paraIndexInPermanentPage = paraIndex,
                    displayPage = page,
                    effectiveAffinity = effectiveAffinity
                )
            }

            // 자식 EphemeralPage 안 — charOffset 기반 disambiguate
            val childEphemeralPage = findChildEphemeralForParaIndexAndCharOffset(
                document = document,
                parent = page,
                paraIndex = paraIndex,
                charOffset = charOffset,
                inclusiveEnd = inclusiveEnd
            ) ?: return null

            return ParagraphLocation(
                containingPermanentPage = page,
                paraIndexInPermanentPage = paraIndex,
                displayPage = childEphemeralPage,
                effectiveAffinity = effectiveAffinity
            )
        }
        return null
    }

    /**
     * paragraph 가 여러 자식에 걸친 경우 charOffset 으로 disambiguate.
     *
     * # 책임
     *
     * paragraph 가 두 자식 EphemeralPage 의 viewport 에 걸친 경우, charOffset 이 속한 자식을 정확히
     * 식별 (각 자식의 flowRange 안 char range 와 charOffset 비교).
     *
     * # disambiguate 알고리즘
     *
     * 자식들을 ephemeralPageIds 순서대로 순회 (chain 순서 = 흐름 순서, I-PP4 인접 결합 보장):
     * - 자식이 paraIndex 의 일부만 cover 하는 경우, 자식의 paragraph 안 char range 를 산출.
     *   - 자식이 paraIndex 의 시작 (paraIndex == startParaIndex): char range = [startCharInPara, ...].
     *   - 자식이 paraIndex 의 끝 (paraIndex == endParaIndex): char range = [..., endCharInPara).
     *   - 자식이 paraIndex 를 완전히 cover (startParaIndex < paraIndex < endParaIndex): char range = [0, paragraphLength].
     * - charOffset 이 char range 안 [startCharInPara, endCharInPara) 인지 검사.
     *
     * # boundary 케이스
     *
     * charOffset 이 자식 chain 의 마지막 자식 끝점 (= paragraph 끝) 과 정확히 일치하는 경우, 마지막
     * 매칭 자식 반환. 사용자 cursor 가 paragraph 끝에서 다음 paragraph 시작점 사이의 boundary 위치.
     *
     * @param document 입력 Document
     * @param parent 부모 PermanentPage
     * @param paraIndex paragraph 의 paraIndex
     * @param charOffset paragraph 안 char offset
     * @param inclusiveEnd 자식 chain 이음매 offset 을 그 앞 자식에 포함할지 — Upstream 정규화가
     *        참일 때만 true(ADR-0107 — 첫 매칭 자식이 이기므로 앞 자식이 이긴다)
     * @return charOffset 을 cover 하는 자식 EphemeralPage, 없으면 마지막 매칭 자식 (boundary 케이스)
     *         또는 null (어느 자식도 cover 안 함 — I-PP4 위반 케이스)
     */
    private fun findChildEphemeralForParaIndexAndCharOffset(
        document: Document,
        parent: PermanentPage,
        paraIndex: Int,
        charOffset: Int,
        inclusiveEnd: Boolean
    ): EphemeralPage? {
        var lastMatchingChild: EphemeralPage? = null
        for (childId in parent.ephemeralPageIds) {
            val child = document.pages.firstOrNull { it.id == childId } as? EphemeralPage ?: continue
            val range = child.flowRange.rawCharRangeInParagraph(paraIndex, inclusiveEnd) ?: continue
            lastMatchingChild = child
            if (charOffset in range) {
                return child
            }
        }
        // boundary 케이스 (charOffset == 마지막 자식의 endCharInPara) — 마지막 매칭 자식 반환
        return lastMatchingChild
    }

    /**
     * paragraph 가 표시되는 displayPage list 산출 (multi-page 정밀).
     *
     * # 책임
     *
     * 한 paragraph 가 PermanentPage P 의 fit 영역 + 자식 EphemeralPage chain 안의 viewport 에
     * 걸쳐 분할 표시되는 경우, **모든** displayPage 를 list 로 반환. selection bounds 산출 시 동일
     * paragraph 의 line 들이 두 displayPage 별로 분할되어 각각 별도 [SelectionFragment] 빌드.
     *
     * # 알고리즘
     *
     * 1. P 의 metric 조회 (lastFitParaIndex, lastFitCharInPara)
     * 2. paraIndex 가 P fit 영역에 일부라도 포함 → P 추가
     *    (paraIndex < lastFitParaIndex || (paraIndex == lastFitParaIndex && lastFitCharInPara > 0))
     * 3. P.ephemeralPageIds 순회 — 각 자식의 flowRange 가 paraIndex cover → 자식 추가
     *
     * # multi-page 정밀 케이스
     *
     * paragraph 가 (lastFitParaIndex == paraIndex && lastFitCharInPara > 0) 인 경우 — paragraph 가
     * P fit + 자식 첫 EphemeralPage 에 분할. 결과 list = [P, firstChildEphemeral].
     *
     * @param document 입력 Document
     * @param parentPermanentPage 부모 PermanentPage
     * @param paraIndex paragraph 의 paraIndex
     * @return paragraph 를 표시하는 displayPage list (Document 안 page 순서, 일반적으로 1 ~ 2 개)
     */
    private fun findDisplayPagesForParaIndex(
        document: Document,
        parentPermanentPage: PermanentPage,
        paraIndex: Int
    ): List<Page> {
        val result = mutableListOf<Page>()
        val metric = metrics.ensurePageBoundaryMetric(parentPermanentPage)

        // P fit 영역에 일부라도 포함되는지 검사 — 선택 산출은 affinity 를 받지 않는다
        // (`inclusiveEnd = false` 고정): 산출이 문자 그대로 같아야 하는 계약이다.
        if (parentFitCharRange(metric, paraIndex, inclusiveEnd = false) != null) {
            result.add(parentPermanentPage)
        }

        // 자식 EphemeralPage chain 순회 — flowRange cover 자식 추가
        for (childId in parentPermanentPage.ephemeralPageIds) {
            val child = document.pages.firstOrNull { it.id == childId } as? EphemeralPage ?: continue
            if (child.flowRange.coversParaIndex(paraIndex)) {
                result.add(child)
            }
        }
        return result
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
                val xStartInLine = computeXOffsetInLine(line, intersectStart - lineStartCharOffset)
                val xEndInLine = computeXOffsetInLine(line, intersectEnd - lineStartCharOffset)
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

    /**
     * line 안 char offset 의 X 위치 산출 (line 의 segment 누적 X + 부분 폭).
     *
     * # 책임
     *
     * line 의 segments 를 순회하면서 charOffsetInLine 이 속한 segment 까지의 누적 widthEMU + segment
     * 안 부분 폭 ([textMeasurement.measureTextWidth] 위임, EMU 반환) 합산.
     *
     * # boundary 케이스 (segment.widthEMU fast path)
     *
     * - charOffsetInLine == 0 → 0 반환 (line 시작점).
     * - charOffsetInLine 이 segment 의 끝과 정확히 일치 → 누적된 segment.widthEMU 반환 (정밀
     *   재측정 회피 — segment.widthEMU 가 line break 시점의 권위 EMU 값).
     * - charOffsetInLine 이 segment 안 중간 → measureTextWidth (EMU) 로 부분 폭 산출.
     * - charOffsetInLine == line 의 char 합 (또는 초과) → 전체 line.width 반환 (line 끝점).
     * - segments 비어있음 (빈 paragraph / line) → 0 반환.
     *
     * # segment.widthEMU vs measureTextWidth fast path 사유
     *
     * `LineSegment.widthEMU` 는 [ILineBreaker] 가 line break 시점에 산출하여 보유한 권위 EMU 값.
     * `textMeasurement.measureTextWidth` 는 내부적으로 플랫폼 측정 → EMU 변환을 수행하므로 부동
     * 소수점 round-off 가 발생할 수 있음 (line break 시점의 segment.widthEMU 와 미세 차이). segment 끝
     * boundary 케이스 (charOffsetInLine == 누적 + segmentLength) 에서 fast path 적용으로 권위
     * widthEMU 정합 보장.
     *
     * @param line paragraph 의 한 [LineInfo]
     * @param charOffsetInLine line 안 char offset (0-based, 0 ~ line 의 char 합)
     * @return line 의 시작점 기준 X 위치 (EMU)
     */
    private fun computeXOffsetInLine(
        line: com.starpiece.docunote.domain.layout.model.LineInfo,
        charOffsetInLine: Int
    ): Long {
        if (charOffsetInLine <= 0) return 0L
        if (line.segments.isEmpty()) return 0L

        var xOffsetEmu = 0L
        var consumed = 0
        for (segment in line.segments) {
            val segmentLength = segment.length
            val segmentEndChar = consumed + segmentLength
            if (segmentEndChar >= charOffsetInLine) {
                val charOffsetInSegment = (charOffsetInLine - consumed).coerceIn(0, segmentLength)
                when {
                    charOffsetInSegment <= 0 -> {
                        // segment 시작점 = 누적 X 그대로
                    }
                    charOffsetInSegment == segmentLength -> {
                        // segment 끝점 — segment.widthEMU fast path (권위 EMU 값)
                        xOffsetEmu += segment.widthEMU
                    }
                    else -> {
                        // segment 안 중간 — measureTextWidth 가 EMU Long 직접 반환
                        val partialWidthEmu = textMeasurement.measureTextWidth(
                            format = segment.run.format,
                            text = segment.run.text,
                            start = segment.startOffset,
                            end = segment.startOffset + charOffsetInSegment
                        )
                        xOffsetEmu += partialWidthEmu
                    }
                }
                return xOffsetEmu
            }
            xOffsetEmu += segment.widthEMU
            consumed += segmentLength
        }
        // charOffsetInLine 이 line 끝점을 초과하는 경우 — 전체 line.width 반환
        return xOffsetEmu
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

    // =============================================================
    // 상수 (CARET_WIDTH_EMU)
    // =============================================================

    /**
     * caret rectangle width 상수.
     *
     * # 의미
     *
     * caret ([CaretPosition.rect]) 의 [RectEMU.width] = 1 EMU. EMU (English Metric Unit) 1 단위는
     * 시각상 무시할 수 있는 크기 (1 EMU = 1/914,400 inch) 로, 사용자 화면에는 보이지 않는 단순 위치 marker.
     *
     * # 사용 위치
     *
     * - [resolveCaretPosition] — caret RectEMU.right = caret RectEMU.left + CARET_WIDTH_EMU.
     *
     * # 정책 (단일 변경점)
     *
     * - **하드코딩 금지**: `1` 직접 사용 금지. 본 const 참조.
     * - **단일 변경점**: caret width 정책 변경 시 본 const 1 곳만 수정.
     * - **변경 시 영향**: caret 의 화면 표시 width 시각 영향 (caret 자체 시각 그리기는 Renderer 영역).
     *
     * # 단위
     *
     * EMU (Long → 본 const 는 Int. EMU 좌표계 [RectEMU] 의 좌표 type 정합).
     */
    private companion object {
        const val CARET_WIDTH_EMU: Int = 1
    }
}

// ============================================================================
// cursor / selection query 의 paragraph 위치 컨테이너
// ============================================================================

/**
 * paragraph 의 displayPage 위치 — `findParagraphLocation` 결과 컨테이너.
 *
 * # 책임
 *
 * `findParagraphLocation` 이 paragraph 를 검색한 결과를 단일 컨테이너로 묶어 cursor / selection
 * query 메서드 ([LayoutEngineImpl.resolveCaretPosition] / [LayoutEngineImpl.resolveSelectionBounds])
 * 에 일관 입력으로 사용된다.
 *
 * # 필드
 *
 * @property containingPermanentPage paragraph 가 속한 부모 [PermanentPage] (paragraph 가 항상 PermanentPage 의
 *   `flow.paragraphs` 안에 존재 — TextFlow owner 단일 invariant I-TF1).
 * @property paraIndexInPermanentPage `containingPermanentPage.flow.paragraphs` 안의 0-based paragraph index.
 * @property displayPage paragraph 가 시각적으로 표시되는 [Page] (containingPermanentPage 자체 또는 자식
 *   [EphemeralPage]). cursor / selection query 의 좌표 산출은 displayPage 의 contentArea / pageSettings
 *   기준으로 수행. viewport 시작 line index 는 이 컨테이너가 보유하지 않는다 — caret / selection
 *   소비자가 [LayoutEngineImpl.computePageTextSlice] 의 entry(`visibleLines.first`)로 직접 얻는다
 *   (표시 슬라이스 단일 생산자 — ADR-0036).
 * @property effectiveAffinity 정규화된 [CursorAffinity] — 요청 affinity 가
 *   [CursorAffinity.Upstream] 이고 소유 [containingPermanentPage] 의 line 격자에서 그 charOffset 이
 *   비말단·비공 라인의 `endCharOffset` 일 때만 [CursorAffinity.Upstream], 그 외(요청이
 *   Downstream 이거나 Upstream 요청이 무효)에는 [CursorAffinity.Downstream]. [displayPage]
 *   와 [paraIndexInPermanentPage] 는 이 값에서 파생된 같은 판단을 공유한다 — 페이지 귀속과
 *   라인 귀속이 서로 다른 정규화를 쓰지 않는다(ADR-0107 2항).
 *
 * # 동작 정밀
 *
 * - displayPage 는 PermanentPage / EphemeralPage 만 가능하다.
 * - paragraph 가 P fit + 자식 EphemeralPage 에 걸친 경우,
 *   [LayoutEngineImpl.findParagraphLocation] 이 charOffset 으로 disambiguate 하여 단일
 *   displayPage 를 반환한다. Selection 시 [LayoutEngineImpl.findDisplayPagesForParaIndex] 가
 *   모든 displayPage list 를 별도 산출한다.
 * - 본 컨테이너는 value-typed leaf 로 `data class` 를 채택한다 (invariant 강도 약한 단순 위치
 *   메타정보).
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. Domain Layer entity (Page / PermanentPage) 만 의존.
 *
 * @see LayoutEngineImpl.findParagraphLocation
 * @see LayoutEngineImpl.resolveCaretPosition
 * @see LayoutEngineImpl.resolveSelectionBounds
 */

private data class ParagraphLocation(
    val containingPermanentPage: PermanentPage,
    val paraIndexInPermanentPage: Int,
    val displayPage: Page,
    val effectiveAffinity: CursorAffinity
)

// ============================================================================
// raw 귀속 구간 helper
// ============================================================================

/**
 * [paraIndex] 가 이 [FlowRange] 의 char-level 구간 안에 있는지 — [LayoutEngineImpl] 의 자식
 * cover 가드(`findChildEphemeralForParaIndexAndCharOffset`·`findDisplayPagesForParaIndex`)가
 * 복제해 두던 3줄과 동치인 단일 정의.
 *
 * `paraIndex == endParaIndex && endCharInPara == 0` 이면 이 [FlowRange] 는 그 paragraph 를
 * 포함하지 않는다(다음 paragraph 직전까지의 경계 표현, FlowRange 문서 참조).
 */
private fun FlowRange.coversParaIndex(paraIndex: Int): Boolean =
    paraIndex >= startParaIndex &&
        paraIndex <= endParaIndex &&
        !(paraIndex == endParaIndex && endCharInPara == 0)

/**
 * 이 [FlowRange] 가 [paraIndex] 안에서 가리키는 raw char 구간(end exclusive) — [coversParaIndex]
 * 가 false 면 null.
 *
 * [paraIndex] 가 시작 paragraph 면 `startCharInPara` 부터, 아니면 `0` 부터. [paraIndex] 가 종료
 * paragraph 면 `endCharInPara` 까지(exclusive), 아니면 `Int.MAX_VALUE` 까지(paragraph 의 모든
 * char).
 */
private fun FlowRange.rawCharRangeInParagraph(paraIndex: Int, inclusiveEnd: Boolean): IntRange? {
    if (!coversParaIndex(paraIndex)) return null
    val start = if (paraIndex == startParaIndex) startCharInPara else 0
    val end = if (paraIndex == endParaIndex) endCharInPara else Int.MAX_VALUE
    return if (paraIndex == endParaIndex && inclusiveEnd) start..end else start until end
}

/**
 * [metric] 이 표현하는 부모 fit 경계가 [paraIndex] 에 부여하는 raw char 구간 —
 * [LayoutEngineImpl.findDisplayPagesForParaIndex] 가 복제해 두던 fit 술어의 range 형 정의.
 *
 * [paraIndex] 가 fit 경계 전이면 문단 전체([Int.MIN_VALUE], `MAX)` — 호출부
 * ([LayoutEngineImpl.findParagraphLocation])가 `charOffset` 을 coerce 하기 전에 이 술어를
 * 묻으므로 음수 입력도 이 arm 을 통과해야 한다), fit 경계 paragraph 이며 fit 문자수가 0
 * 초과면 그 앞부분(`[0, lastFitCharInPara)`, [inclusiveEnd] 면 그 경계 문자까지 포함한
 * `[0, lastFitCharInPara]` — upstream 정규화가 그 경계 offset 을 이 부모로 남긴다, ADR-0107),
 * 그 외에는 이 부모로 귀속되지 않는다(null).
 */
private fun parentFitCharRange(metric: PageBoundaryMetric, paraIndex: Int, inclusiveEnd: Boolean): IntRange? = when {
    paraIndex < metric.lastFitParaIndex -> Int.MIN_VALUE until Int.MAX_VALUE
    paraIndex == metric.lastFitParaIndex && metric.lastFitCharInPara > 0 ->
        if (inclusiveEnd) 0..metric.lastFitCharInPara else 0 until metric.lastFitCharInPara
    else -> null
}

/**
 * [LayoutEngineImpl.resolveVerticalNeighbor] 이 후보 탐색 중 찾은 착지 시각 라인 — owner
 * PermanentPage 식별자 + 그 flow 안 paraIndex + line index + 그 line 격자를 산출할 contentArea +
 * 이 후보가 발견된 표시 페이지 식별자.
 *
 * `ownerPermanentPageId`/`paraIndex` 는 [PageTextSlice]/[ParagraphSliceEntry] 와 같은 식별
 * 방식(문단 원본 소유 PermanentPage + flow 안 절대 index)을 그대로 쓴다 — 최종 단계에서
 * `document.pages.first { it.id == ownerPermanentPageId }` 로 실제 [Paragraph] 를 얻는다.
 *
 * `displayPageId` 는 이 질의 1회 안에서만 사는 지역 값이며 [VisualLineNeighbor] 에 실리지
 * 않는다 — 표시 페이지 권위는 [LayoutEngineImpl.resolveCaretPosition] 하나다(ADR-0037). 산출
 * offset 이 이 표시 페이지로 귀속되는지 재확인하는 재료로만 쓰인다(ADR-0064).
 *
 * @see LayoutEngineImpl.resolveVerticalNeighbor
 */
private data class VerticalLineCandidate(
    val ownerPermanentPageId: PageId,
    val paraIndex: Int,
    val lineIndex: Int,
    val contentArea: RectEMU,
    val displayPageId: PageId
)
