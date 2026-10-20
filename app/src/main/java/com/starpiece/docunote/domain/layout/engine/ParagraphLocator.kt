package com.starpiece.docunote.domain.layout.engine

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.layout.ITextMeasurement
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.CursorAffinity
import com.starpiece.docunote.domain.layout.model.PageBoundaryMetric
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.SelectionFragment

/**
 * 문단 위치 해상 — `(paragraphId, charOffset, affinity)` 를 그 문단이 표시되는 페이지(PermanentPage 또는
 * 자식 EphemeralPage)로 해상하고, 한 문단이 어느 표시 페이지들에 걸치는지 · 한 offset 이 어느 표시
 * 페이지에 귀속되는지를 판정한다 (LayoutEngine Spec §10.1 — 책임 I). caret · 상하 이웃 · 선택 질의의
 * 공용 기반이다.
 */
internal class ParagraphLocator(private val metrics: PageLayoutMetrics) {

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
     * 소비자가 [PageLayoutMetrics.computePageTextSlice] 의 entry(`visibleLines.first`)로 직접 얻는다 (표시 슬라이스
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
     * 깨진 문서의 방어는 [CaretQueries.resolveCaretPosition]·[CaretQueries.locateVisualLine] 의 재질의가 맡는다.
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
    fun findParagraphLocation(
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
                val ownerContentArea = metrics.computeContentArea(page.pageSettings)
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
    fun findDisplayPagesForParaIndex(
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
     * 후보 표시 페이지 [displayPage] 가 [paraIndex] 에 부여하는 raw char 구간 — arm 마다 원천이
     * 다르다.
     *
     * - [EphemeralPage]: 자기 [EphemeralPage.flowRange] 의 원본 char 구간(스냅 없음, layout-engine
     *   spec §10.1) — `CaretQueries.reconcileCharOffsetWithDisplayPage` 의 보정 경로가 실제로 타는 유일 arm.
     * - [PermanentPage]: 부모 fit 경계 구간(스냅 산출과 같은 원천이라 raw 가 아니다) — sealed
     *   `when` 완결을 위한 total-function arm 이며, 부모 표시 페이지의 재확인 불일치는 구조적으로
     *   불가능하다(입력 커서와 (a)/(b) arm 후보가 같은 [PageLayoutMetrics.ensurePageBoundaryMetric] 산출을 공유).
     *
     * @param inclusiveEnd 이 문단의 이음매 offset 을 [displayPage] 에 포함할지 — 호출자
     *        `CaretQueries.reconcileCharOffsetWithDisplayPage` 가 재확인 대상 offset 의 압축 affinity 로 정한다
     * @return raw char 구간, 또는 null([paraIndex] 가 [displayPage] 밖)
     */
    fun rawCharRangeOnDisplayPage(displayPage: Page, paraIndex: Int, inclusiveEnd: Boolean): IntRange? =
        when (displayPage) {
            is PermanentPage -> parentFitCharRange(metrics.ensurePageBoundaryMetric(displayPage), paraIndex, inclusiveEnd)
            is EphemeralPage -> displayPage.flowRange.rawCharRangeInParagraph(paraIndex, inclusiveEnd)
        }

    /**
     * [CaretQueries.resolveVerticalNeighbor] 이 재확인의 재료로 쓰는 술어 — [charOffset] 이 귀속 권위
     * ([findParagraphLocation])가 `(paragraphId, charOffset)` 에 부여하는 표시 페이지와
     * [displayPageId] 가 같은지, 엄격 동일성으로만 판정한다.
     *
     * 예외를 던지지 않는다 — [CaretQueries.resolveCaretPosition]·`runCatching` 을 쓰지 않는다. null(문단
     * 미발견 — 정상 경로 도달 불가)은 동일성 실패로 취급한다. [CaretPosition.pageId] 는
     * [findParagraphLocation] 산출 `displayPage.id` 와 구성상 동일하므로, 이 술어는
     * [CaretQueries.resolveCaretPosition] 과 같은 권위를 X·Y 산출(슬라이스 재조립 + [ITextMeasurement] 위임)
     * 없이 소비한다.
     *
     * @param affinity [charOffset] 이 압축하는 [CursorAffinity] — 재확인은 이 축까지 포함해
     *        귀속 권위와 같은 조건으로 판정한다(ADR-0107). 기본값 없음 — 호출자가 매번
     *        압축한 값을 명시한다
     * @return [charOffset] 의 귀속 표시 페이지가 [displayPageId] 와 같으면 true
     */
    fun isAttributedToDisplayPage(
        document: Document,
        paragraphId: ParagraphId,
        charOffset: Int,
        affinity: CursorAffinity,
        displayPageId: PageId
    ): Boolean = findParagraphLocation(document, paragraphId, charOffset, affinity)?.displayPage?.id == displayPageId
}

/**
 * paragraph 의 displayPage 위치 — `findParagraphLocation` 결과 컨테이너.
 *
 * # 책임
 *
 * `findParagraphLocation` 이 paragraph 를 검색한 결과를 단일 컨테이너로 묶어 cursor / selection
 * query 메서드 ([CaretQueries.resolveCaretPosition] / [SelectionGeometry.resolveSelectionBounds])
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
 *   소비자가 [PageLayoutMetrics.computePageTextSlice] 의 entry(`visibleLines.first`)로 직접 얻는다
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
 *   [findParagraphLocation] 이 charOffset 으로 disambiguate 하여 단일
 *   displayPage 를 반환한다. Selection 시 [findDisplayPagesForParaIndex] 가
 *   모든 displayPage list 를 별도 산출한다.
 * - 본 컨테이너는 value-typed leaf 로 `data class` 를 채택한다 (invariant 강도 약한 단순 위치
 *   메타정보).
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. Domain Layer entity (Page / PermanentPage) 만 의존.
 *
 * @see ParagraphLocator.findParagraphLocation
 * @see CaretQueries.resolveCaretPosition
 * @see SelectionGeometry.resolveSelectionBounds
 */
internal data class ParagraphLocation(
    val containingPermanentPage: PermanentPage,
    val paraIndexInPermanentPage: Int,
    val displayPage: Page,
    val effectiveAffinity: CursorAffinity
)

/**
 * [paraIndex] 가 이 [FlowRange] 의 char-level 구간 안에 있는지 — [ParagraphLocator] 의 자식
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
 * [findDisplayPagesForParaIndex] 가 복제해 두던 fit 술어의 range 형 정의.
 *
 * [paraIndex] 가 fit 경계 전이면 문단 전체([Int.MIN_VALUE], `MAX)` — 호출부
 * ([findParagraphLocation])가 `charOffset` 을 coerce 하기 전에 이 술어를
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
