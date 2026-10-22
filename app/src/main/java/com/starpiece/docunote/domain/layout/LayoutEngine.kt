package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.document.body.StrokePointSource
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.layout.exception.PromotionFailureException
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.CursorAffinity
import com.starpiece.docunote.domain.layout.model.PageBoundaryMetric
import com.starpiece.docunote.domain.layout.model.PageTextSlice
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.PromotionResult
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.SelectionFragment
import com.starpiece.docunote.domain.layout.model.TextHitResult
import com.starpiece.docunote.domain.layout.model.VerticalDirection
import com.starpiece.docunote.domain.layout.model.VisualLineBounds
import com.starpiece.docunote.domain.layout.model.VisualLineNeighbor

/**
 * 페이지 텍스트 배치 조회 — 페이지의 본문 영역 · 문단 line layout · 페이지 표시 슬라이스를 묻는 역할.
 * 렌더러와 배치 기준 영역 소비자가 이 역할만 받는다(ADR-0256).
 *
 * default body 정책의 정본은 layout-engine Spec §13.1 "default body 정책" 이다.
 */
interface PageTextLayout {

    /**
     * Page 의 contentArea 산출 (margins 적용 후 텍스트 영역) — spec §3.1.
     *
     * 결과 [RectEMU] 의 좌표계는 Page-local EMU (PageSettings.pageSize 안 좌표).
     *
     * @param pageSettings Page 의 설정 (pageSize + margins)
     * @return contentArea (Page-local EMU, margins 적용 후)
     */
    fun computeContentArea(pageSettings: PageSettings): RectEMU

    /**
     * Paragraph 의 line layout 조회 (캐시 hit / miss 분기) — spec §3.2 + §12.1.
     *
     * Tier 1 (lineLayout) 캐시 hit 시 캐시 결과 반환, miss 시 [com.starpiece.docunote.domain.layout.ILineBreaker]
     * 위임 뒤 줄마다의 가로 배치(정렬 · 첫 줄 들여쓰기 · 양쪽 정렬 간격 —
     * [com.starpiece.docunote.domain.layout.model.LineInfo.startX] 등)를 채워 캐시 store 후 반환. 호출 시점:
     * Renderer 가 paragraph 그릴 때 — 레이아웃 질의(caret · 선택 · hit test)가 쓰는 배치와 같은 값이다.
     *
     * @param document 입력 문서 (paragraphId 가 속한 PermanentPage 검색용)
     * @param paragraphId 조회 대상 paragraph 식별자
     * @param contentWidthEmu 줄 바꿈 기준 너비 ([Long] EMU, contentArea.width). 내부
     *                        [com.starpiece.docunote.domain.layout.ILineBreaker] /
     *                        [com.starpiece.docunote.domain.layout.cache.LineLayoutCache.Key.contentWidthEmu]
     *                        모두 Long 으로 처리.
     * @return [ParagraphLineLayout] (캐시 결과 또는 신규 산출), paragraph 가 Document 안에 없으면 null
     */
    fun getLineLayout(
        document: Document,
        paragraphId: ParagraphId,
        contentWidthEmu: Long
    ): ParagraphLineLayout?

    /**
     * 페이지 표시 슬라이스 query — 렌더 / hit-test / caret·selection 이 공유하는 "이 Page 가
     * 어느 텍스트의 어느 line 을 어느 Y 에 표시하는가" 의 단일 생산자.
     *
     * [pageId] 가 가리키는 Page 가 표시하는 문단별 line 범위·배치 Y·부분 높이를
     * [PageTextSlice] 로 반환한다 — [PermanentPage] 는 fit 경계([PageBoundaryMetric.lastFitParaIndex]
     * / `lastFitCharInPara`) 까지, [EphemeralPage] 는 자기 `flowRange` 가 가리키는 구간까지
     * 절단한다. 표준 구현은 [LayoutEngineImpl].
     *
     * # default body fallback
     *
     * 본 default body 는 null 반환 (layout-engine Spec §13.1 default body 정책 — H 계열 nullable query 의 합리적 무흠집
     * default — caller 는 null 을 "슬라이스 산출 불가" 로 해석).
     *
     * # 경계 스냅 — fit 생산과 슬라이스 소비가 같은 함수로 스냅한다
     *
     * fit 경계·`flowRange` 의 char 위치는 **이 엔진의 line 격자와 다른 격자**(다른
     * [ILineBreaker] 인스턴스, 또는 wire 로부터 복원된 문서)가 산출했을 수 있다. fit 을
     * 생산하는 쪽(`PageLayoutMetrics.computeFitRangeForViewport` — viewport 시작 문단의
     * 시작 line)과 표시 슬라이스를 소비하는 쪽(`PageLayoutMetrics.buildParagraphSliceEntries`)은 **같은 함수**
     * `ParagraphLineLayout.findLineBoundaryIndex` 로 char 경계를 이 엔진의 line 경계로
     * **정규화(스냅)** 한다. 그 결과 이 격자의 어떤 line 도 완결하지 못하는 char 경계는 그
     * 문단의 표시 구간을 빈 것으로 만들 수 있다 — [com.starpiece.docunote.domain.layout.model.ParagraphSliceEntry.visibleLines] 가
     * [IntRange.EMPTY] 인 entry 참조. 이 정규화가 "이 Page 가 표시하는 line" 을 항상
     * **이 엔진 자신의 격자 안에서만** 서로소·완비로 정의한다 — 입력 경계가 이 격자와 다른
     * 격자에서 왔더라도, 그 격자가 어떻게 분할했는지와 무관하게 이 질의의 답은 자기 자신과만
     * 정합한다.
     *
     * # Tier 3 유발 (성능 계약) 과 warm 의 출처
     *
     * [pageId] 가 [PermanentPage] 이고 [PageBoundaryMetric] Tier 3 캐시가 miss 상태면, 본 질의는
     * `ensurePageBoundaryMetric` 경유로 그 Page 의 fit 을 **동기 재산출**한다(전 문단 line
     * layout 순회 + 캐시 mutation). 이 warm 은 항상 **같은 엔진 인스턴스**가 만든다 —
     * `layoutDocument` 가 그 엔진으로 문단을 fit 하며 이미 채우거나(cold export/썸네일/화면
     * 로드 진입점), 또는 `applyTextFlowChange` 가 편집 중 채운다. 두 warm 경로 모두 이 질의를
     * 던지는 엔진 자신이 채운 캐시이므로, 위 "경계 스냅" 절이 규정하는 자기정합과 warm 여부는
     * 독립 축이다 — cache evict·무효화 직후 프레임에서는 이 재산출이 렌더 스레드에서 동기
     * 실행될 수 있으나, 그렇게 채워지는 fit 도 이 엔진 자신의 격자다.
     *
     * @return [PageTextSlice], 또는 null (default body / Page 미발견 / EphemeralPage orphan —
     *         부모 [PermanentPage] lookup 실패)
     */
    fun computePageTextSlice(
        document: Document,
        pageId: PageId
    ): PageTextSlice? = null
}

/**
 * 텍스트 기하 질의 — 텍스트 hit test · caret · 시각 라인 · 상하 이웃 · 선택 경계 · run 폭 측정 역할
 * (책임 H 의 텍스트 쪽 · I). 페이지 텍스트 배치 조회([PageTextLayout])를 포함한다 — 질의 결과를 화면 좌표로 옮기는
 * 소비자는 본문 영역도 함께 쓴다. 화면의 caret · 선택 · 되돌림 강조 · 뷰포트 앵커 소비자가 이 역할만
 * 받는다(ADR-0256).
 *
 * default body 정책의 정본은 layout-engine Spec §13.1 "default body 정책" 이다.
 */
interface TextGeometryQuery : PageTextLayout {

    /**
     * (paragraphId, charOffset) 이 놓인 시각 라인 (wrap 라인) 의 사실 — 시작 offset · 그 라인 위 마지막 caret offset ·
     * contentArea-local caret X ([xInContent][VisualLineBounds.xInContent] 좌표계 성립 전제는
     * [VisualLineBounds] 참조). 표시 페이지 정체는 싣지 않는다 (§10.1 이 권위). 경계 offset (비말단
     * 라인의 endCharOffset) 의 귀속은 [affinity] 가 정한다 — [CursorAffinity.Downstream] 이면
     * [ParagraphLineLayout.findLineIndexForOffset] 과 같이 다음 라인, [CursorAffinity.Upstream]
     * 이고 그 경계가 유효하면 그 앞 라인([ParagraphLineLayout.upstreamLineIndexOrNull]).
     *
     * @param document 입력 Document (paragraphId 검색용)
     * @param paragraphId 조회 대상 paragraph 식별자
     * @param charOffset paragraph 안 0-based char offset
     * @param affinity [charOffset] 의 시각 축 — wrap 경계에서 앞 줄(Upstream) / 다음 줄(Downstream)
     *        중 어느 줄을 겨냥하는지. 기본값 없음 — 호출부의 명시 배선을 컴파일이
     *        강제한다.
     * @return [VisualLineBounds], 또는 null — 문단이 Document 안에 없거나, charOffset 이 속한 라인
     *         격자가 비어 lineIndex 가 [ParagraphLineLayout.lines] 밖인 경우 (방어 경로 — 현행
     *         [ILineBreaker] 는 빈 문단에도 1행을 내므로 production 도달 불가)
     */
    fun locateVisualLine(
        document: Document,
        paragraphId: ParagraphId,
        charOffset: Int,
        affinity: CursorAffinity
    ): VisualLineBounds?

    /**
     * (paragraphId, charOffset) 이 놓인 시각 라인의 위/아래 인접 시각 라인을 찾아 goalXInContent 를 그 라인의
     * charOffset 으로 역매핑한다. 후보는 표시 슬라이스 ([computePageTextSlice]) 의 non-EMPTY entry 의
     * `visibleLines` 이며, 현재 표시 페이지 안에서 찾지 못하면 `Document.pages` 순서로 표시 페이지를 ±1
     * 전진한다 — 부모↔자식 EphemeralPage 경계와 PermanentPage (흐름) 경계를 모두 넘는다. 문서 끝까지
     * 후보가 없을 때만 null (그 방향으로 시각 라인 없음).
     *
     * goalXInContent 는 contentArea-local EMU 의 시각 열(줄 가로 배치 포함 — [VisualLineBounds] 참조)이며
     * 페이지가 바뀌어도 그대로 적용된다. 산출
     * charOffset 은 `[lineStartCharOffset, lineEndCaretOffset]` 안이다 — goalXInContent 가 대상
     * 라인이 화면에 끝나는 X(`startX + visualWidth`) 이상이면 `lineEndCaretOffset`(말단·비말단을 가리지 않는 그 라인의
     * `endCharOffset` 그대로 — I-EE8), 아니면 [hitTestText] 와 같은 X→offset 산식 (floor). 착지
     * 커서의 [CursorAffinity] 는 그 (line, offset) 쌍을 [ParagraphLineLayout.affinityForLine] 으로
     * 재압축한 값이다. 산출 offset 이 후보 라인의 표시 페이지로
     * 귀속되지 않으면([resolveCaretPosition] 의 문단 위치 해상이 다른 표시 페이지를 고르는 교차
     * 세대 이음매 형상) 같은 라인 안에서 그 페이지의 raw 귀속 구간과의 교집합 중 가장 가까운
     * offset 으로 보정하고 그 (line, 보정된 offset) 쌍으로 affinity 를 다시 압축한다 — 착지
     * 라인은 바뀌지 않고 X 만 이동하며, goal X 는 입력값 그대로 보존된다.
     *
     * 입력 문단이 Document 안에 없거나, 입력 커서가 놓인 표시 페이지의 슬라이스에서 그 문단 entry 가
     * 없거나 EMPTY 이면 [resolveCaretPosition] 과 같은 불변식 위반이므로 fail-loud
     * ([IllegalStateException]) — 이 질의의 null 은 "문서 끝" 한 가지 뜻만 가진다.
     *
     * **산출 커서의 표시 페이지 정합**: 산출 커서는 **같은 [LayoutEngine] 인스턴스**(같은 line
     * 격자)의 [resolveCaretPosition] 이 고르는 표시 페이지와 정합한다 — 후보 라인이 발견된 표시
     * 페이지와 산출 offset 의 귀속 페이지가 같음을 질의 안에서 재확인하고, 어긋나면 위 보정으로
     * 맞춘다. 이 보장은 후보 라인의 char 구간과 그 표시 페이지의 귀속 구간이 겹치는 형상(경계
     * 스냅이 EMPTY entry 를 만드는 교차 세대 축)에서 성립하며, 한 line 이 두 페이지에 중복/결락
     * 배정되는 격자 발산(dup/loss)은 범위 밖이다 — 그 축에서는 보정 없이 역매핑값을 그대로
     * 돌려주고 크래시는 없다. 다른 인스턴스가 같은 커서를 해상할 때 고르는 표시 페이지는 이
     * 보장의 범위 밖이다.
     *
     * @param document 입력 Document
     * @param paragraphId 현재 커서가 놓인 paragraph 식별자
     * @param charOffset paragraph 안 0-based char offset (현재 커서 위치)
     * @param affinity [charOffset] 의 시각 축 — 기점 라인 해상에 쓰인다. 기본값 없음 —
     *        호출부의 명시 배선을 컴파일이 강제한다.
     * @param direction 탐색 방향
     * @param goalXInContent 보존할 목표 X 좌표 (contentArea-local EMU)
     * @return [VisualLineNeighbor], 또는 null (그 방향으로 더 이상 시각 라인이 없음 — 문서 끝)
     * @throws IllegalStateException 입력 (document, paragraphId, charOffset) 이 표시 슬라이스
     *         불변식을 위반한 경우 (문단 미발견 / entry 부재 / EMPTY), 또는 질의 안에서 얻은
     *         표시 페이지 식별자가 `document.pages` 에서 사라진 내부 모순
     */
    fun resolveVerticalNeighbor(
        document: Document,
        paragraphId: ParagraphId,
        charOffset: Int,
        affinity: CursorAffinity,
        direction: VerticalDirection,
        goalXInContent: Long
    ): VisualLineNeighbor?

    /**
     * caret 의 화면 좌표 query — spec §10.1.
     *
     * cursor (paragraphId / charOffset) 의 caret 좌표 ([CaretPosition]) 반환. 표준 구현은
     * [LayoutEngineImpl].
     *
     * # default body fallback
     *
     * 본 default body 는 null 반환 (layout-engine Spec §13.1 default body 정책 — nullable query 의 합리적 무흠집 default —
     * caller 는 null 을 "caret 위치 매핑 불가" 로 해석).
     *
     * @param affinity [charOffset] 의 시각 축 — wrap·페이지 fit 경계에서 앞/다음 라인 중 어느
     *        쪽을 겨냥하는지. 기본값 없음 — 호출부의 명시 배선을 컴파일이 강제한다.
     * @return caret 의 화면 좌표 [CaretPosition], 또는 null (default body / paragraph 미발견).
     */
    fun resolveCaretPosition(
        document: Document,
        paragraphId: ParagraphId,
        charOffset: Int,
        affinity: CursorAffinity
    ): CaretPosition? = null

    /**
     * selection 영역 query — spec §10.2.
     *
     * (start, end) 의 paragraphId / charOffset 가 표현하는 selection 의 화면 좌표 fragment 들
     * 반환. 표준 구현은 [LayoutEngineImpl].
     *
     * # default body fallback
     *
     * 본 default body 는 emptyList 반환 (layout-engine Spec §13.1 default body 정책 — List return 의 합리적 무흠집 default —
     * caller 는 emptyList 를 "selection fragment 0" 으로 해석).
     *
     * @return selection 의 [SelectionFragment] list, 또는 emptyList (default body / paragraph 미발견).
     */
    fun resolveSelectionBounds(
        document: Document,
        startParagraphId: ParagraphId,
        startCharOffset: Int,
        endParagraphId: ParagraphId,
        endCharOffset: Int
    ): List<SelectionFragment> = emptyList()

    /**
     * 텍스트 hit test — spec §11.1.
     *
     * Page-local EMU 좌표를 paragraph / line / segment / charOffset 4-tuple ([TextHitResult])
     * 로 매핑. 표준 구현은 [LayoutEngineImpl].
     *
     * # default body fallback
     *
     * 본 default body 는 null 반환 (layout-engine Spec §13.1 default body 정책 — 빈 영역 hit = null). tap → cursor placement
     * chain 의 진입 조건 충족 — NotImplementedError throw 0.
     *
     * # override 정합
     *
     * - [LayoutEngineImpl.hitTestText] : production 구현(`TextHitTester.hitTestText`) (PermanentPage / EphemeralPage 분기 +
     *   적중 게이트 검사(contentArea 또는 텍스트 extent ∩ page bounds) + paragraph
     *   순회 + line / segment / charOffset 산출 + 게이트 안 miss 시 마지막 표시 line 으로의
     *   Y clamp — 상세는 그 KDoc "라인 아래 clamp" 참조).
     * - [com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement] / [com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker]
     *   기반 Domain 단위 테스트 (`LayoutEngineImplHitTestTest.kt`) 가 본문 정합 검증.
     *
     * @return hit 한 텍스트 위치의 [TextHitResult], 또는 null (default body / Page 미발견 /
     *         적중 게이트 밖(텍스트 extent 밖 여백) / EphemeralPage orphan / 빈 슬라이스(슬라이스에
     *         비-EMPTY entry 없음)인 경우. 게이트 안이고 표시 line 이
     *         하나라도 있으면, production override 는 어떤 paragraph line 에도 hit 하지
     *         못해도 마지막 표시 line 으로 clamp 해 non-null 을 반환한다.
     */
    fun hitTestText(
        document: Document,
        pageId: PageId,
        pointPageLocal: PointEMU
    ): TextHitResult? = null

    /**
     * run 열의 advance 폭 합(EMU) — 되돌림(Undo/Redo) 대상이 0 자로 붕괴해 표시 fragment 가 없을 때
     * (예: 빈 문단에 쓴 글자를 도로 지우는 되돌림) 사라진 텍스트의 폭으로 강조 밴드 폭을 매기는
     * 측정 질의. 표준 구현은 [LayoutEngineImpl].
     *
     * 측정 격자는 이 엔진 자신의 [com.starpiece.docunote.domain.layout.ITextMeasurement] 권위
     * (측정 정준 DPI 72)다. 줄바꿈·wrap 을 고려하지 않는 **단순 합** — 여러 줄로 나뉘었을 원문의
     * 실제 표시 폭보다 클 수 있으므로, 호출측이 본문 폭 상한으로 clamp 하는 것을 전제한다.
     *
     * # default body fallback
     *
     * 본 default body 는 `0L` 반환 (layout-engine Spec §13.1 default body 정책 — Long 측정 질의의 합리적 무흠집 default).
     * **`0L` 은 빈 텍스트(runs 가 전부 빈 문자열)의 실제 측정값과 구별되지 않는다** — 호출측이
     * "측정 안 됨"과 "빈 텍스트"를 이 반환값만으로 가르려 하면 안 된다.
     *
     * @param runs 폭을 잴 [Run] 열 (문서 순서).
     * @return `runs` 전체의 advance 폭 합(EMU), 또는 `0L`(default body — 빈 `runs`도 `0L`).
     */
    fun measureRunsWidth(runs: List<Run>): Long = 0L
}

/**
 * Page-First Domain Model 의 LayoutEngine — 두 역할([PageTextLayout] · [TextGeometryQuery])의 합성에
 * 문서 layout · reflow · 격상 · overlay hit test · 캐시 무효화를 더한 엔진 전체 계약.
 *
 * # 역할 분리 (ADR-0256)
 *
 * 소비자는 쓰는 역할 타입만 받는다 — 렌더러는 [PageTextLayout], 화면 질의 소비자는 [TextGeometryQuery].
 * 엔진을 보유 · 조립 · 재바인딩하는 쪽(편집 엔진, 편집 의존 묶음, PDF · 썸네일 렌더 스택)은 합성
 * 타입을 유지한다. 한 구현 인스턴스가 모든 역할을 구현하므로 어느 타입으로 받든 같은 엔진 인스턴스
 * (같은 line 격자)를 본다. 세 인터페이스를 한 파일에 두는 것은 엔진의 공개 계약을 한 곳에서 읽게 하려는
 * 것이다.
 *
 * # 책임 (layout-engine Spec §13.1 의 14 메서드 · §1.2 책임 표)
 *
 * | 책임 | 영역 | 선언 |
 * |---|---|---|
 * | A | Layout 계산 (§3) · 페이지 표시 슬라이스 | [PageTextLayout] |
 * | B · C · D · J | EphemeralPage 자동 생성 · 소멸 · Reflow · 흐름 격리 (§4 · §5 · §6) | [LayoutEngine] |
 * | E | 격상 (Promotion — §7) | [LayoutEngine] |
 * | H | Hit Test — 텍스트 (§11.1) · overlay (§11.2) | [TextGeometryQuery] · [LayoutEngine] |
 * | I | cursor / selection 위치 query · 시각 라인 · run 폭 측정 (§10) | [TextGeometryQuery] |
 * | K | 캐시 (§12) — 무효화 진입점 | [LayoutEngine] |
 *
 * 표준 구현은 [LayoutEngineImpl] — 협력 객체에 위임하는 파사드다.
 *
 * # default body 정책
 *
 * 7 메서드는 interface default body 를 노출한다: [promote] (`error` throw) · [resolveCaretPosition]
 * (`null`) · [resolveSelectionBounds] (`emptyList`) · [hitTestText] (`null`) · [hitTestOverlay] (`null`) ·
 * [computePageTextSlice] (`null`) · [measureRunsWidth] (`0L`). 나머지 7 메서드(시각 라인 질의 2종 포함 —
 * ADR-0061)는 default body 가 없다. 반환 타입별 fallback 과 production 진입 경로의 정본은 layout-engine
 * Spec §13.1 "default body 정책" 이다.
 *
 * # Domain Layer 순수성
 *
 * 세 인터페이스 + 모든 시그니처 타입 (`Document` / `PageSettings` / `PageElement` / `PageId` / `ParagraphId`
 * / `RectEMU` / `PointEMU` / `ParagraphLineLayout` / `CaretPosition` / `SelectionFragment` /
 * `TextHitResult` / `PageBoundaryMetric` / `LayoutCacheConfig` / `PageTextSlice` /
 * `ParagraphSliceEntry` / `PromotionFailureException` /
 * `VerticalDirection` / `VisualLineBounds` / `VisualLineNeighbor` / `Run`)
 * 은 Domain Layer 위치 — `android.*` / `androidx.*` 의존 0.
 *
 * @see com.starpiece.docunote.domain.layout.LayoutEngineImpl
 * @see com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
 * @see com.starpiece.docunote.domain.layout.model.PageBoundaryMetric
 * @see <a href="/Specs/layout-engine/docunote-layout-engine-spec">LayoutEngine Spec §13.1</a>
 */
interface LayoutEngine : TextGeometryQuery {

    /**
     * 문서 전체의 layout 을 계산하고 (필요 시) EphemeralPage 자동 생성/소멸을 수행한 결과 [Document] 반환.
     *
     * 처리 (spec §3 + §4 + §5):
     * 1. 모든 PermanentPage 에 대해 Auto-Creation (§4.2) 순차 실행 — fit 영역 boundary 검출
     *    → 자식 EphemeralPage chain 생성
     * 2. 모든 PermanentPage 에 대해 Auto-Disposal (§5.2) 순차 실행 — 빈 char range 자식 제거
     * 3. Tier 1 (lineLayout) / Tier 3 (boundaryMetric) 캐시 갱신
     *
     * 결과: Document.pages 가 PermanentPage + 자식 EphemeralPage chain 으로 갱신.
     * 호출 시점: 최초 문서 로딩 / 전체 재계산.
     *
     * @param document 입력 문서
     * @return 자동 생성/소멸 후 갱신된 [Document] (immutable copy-on-write)
     */
    fun layoutDocument(document: Document): Document

    /**
     * 변경된 PermanentPage 들을 reflow.
     *
     * 처리 (spec §6.2 4-step):
     * 1. lineLayout 캐시 무효화 (paragraph 별)
     * 2. Auto-Creation (§4.2) — boundary 검출 후 자식 EphemeralPage chain 갱신
     * 3. Auto-Disposal (§5.2) — 빈 char range 자식 제거
     * 4. boundary metric 캐시 갱신 (PageId 별)
     *
     * # I-FP5 흐름 격리 (책임 J — spec §6.4)
     *
     * 한 PermanentPage 의 reflow 는 자기 자식 EphemeralPage chain 만 cascading. 다른
     * PermanentPage 의 흐름 (자기 TextFlow + 자식 EphemeralPage chain) 은 영향 받지 않음.
     *
     * @param document 입력 문서
     * @param changedPermanentPageIds reflow 대상 PermanentPage 식별자 set
     * @param invalidatedParagraphIds Tier 1 lineLayout 캐시 무효화 대상 paragraph 식별자 set
     *                                (default: empty — 무효화 없음. 표준 구현([LayoutEngineImpl])은 이
     *                                set 이 비어있으면 Tier 1 evict 를 0 회 수행한다. `LineLayoutCache.Key`
     *                                의 `contentHash` 가 콘텐츠 변경을 자동으로 반영해 무효화
     *                                없이도 (거의 항상) miss 로 재계산되므로, 이 인자는 stale
     *                                entry 의 eager evict — LRU 위생 목적이다)
     * @return reflow 후 갱신된 [Document] (immutable copy-on-write)
     */
    fun applyTextFlowChange(
        document: Document,
        changedPermanentPageIds: Set<PageId>,
        invalidatedParagraphIds: Set<ParagraphId> = emptySet()
    ): Document

    /**
     * 캐시 전체 무효화 (Tier 1 + Tier 3).
     *
     * 호출 시점: ITextMeasurement 구현 변경 / 측정 정준 DPI 상수 또는 폰트 자산 변경 /
     * 글로벌 lineSpacing 정책 변경.
     */
    fun invalidateAllCaches()

    /**
     * 격상 (Promotion) atomic transaction — spec §7.2.
     *
     * EphemeralPage 를 PermanentPage 로 격상합니다. PageId 는 그대로 승계 (I-FP3) — 외부 참조
     * 의 PageId 기반 안정성 보장. 표준 구현은 [LayoutEngineImpl] 이다. 본 default body 는 layout-engine
     * Spec §13.1 "default body 정책" 의 mutation operation 에 해당하므로 silent no-op 회피를 위해 `error` throw.
     *
     * `newOverlay` 는 선택 인자다 — overlay element 를 트리거로 한 격상(손글씨/도형/이미지
     * 삽입)뿐 아니라, overlay 없이 순수 구조 조작으로 격상만을 요구하는 호출(예: PermanentPage
     * 삭제 시 EphemeralPage 자식을 승계시키는 경로)도 같은 atomic transaction 으로 처리한다.
     *
     * @throws PromotionFailureException atomic transaction 실패 시 (override 본문 정합).
     * @throws IllegalStateException default body 진입 — override 누락 시 명시적 실패.
     */
    @Throws(PromotionFailureException::class)
    fun promote(
        document: Document,
        ephemeralPageId: PageId,
        newOverlay: PageElement?
    ): PromotionResult = error(
        "LayoutEngine.promote default body invoked — LayoutEngineImpl override required " +
            "(mutation no-op 회피)."
    )

    /**
     * overlay (PageElement) hit test — spec §11.2.
     *
     * Page-local EMU 좌표가 자유 배치 element ([PageElement]) 에 hit 했는지 검사 + 합성 순서
     * 최상위 후보 element 반환. 후보는 [isCandidate] 가 참인 element 로 한정된다 — 합성 순서
     * 자체가 높아도 [isCandidate] 가 거짓이면 그 아래 후보를 계속 찾는다. 표준 구현은
     * [LayoutEngineImpl].
     *
     * # 후보 술어에 기본값을 두지 않는 이유
     *
     * `{ true }` 가 조용히 기본으로 들어가면, 겹침 층이 더 높은 element(예: 손글씨)가 그 아래
     * 모든 후보의 첫 선택을 가려도 caller 가 이를 알아채지 못한다. 호출부는 자신이 다룰 수
     * 있는 element 종류를 [isCandidate] 로 명시해야 한다.
     *
     * # default body fallback
     *
     * 본 default body 는 null 반환 (layout-engine Spec §13.1 default body 정책 — nullable query 의 합리적 무흠집 default —
     * caller 는 null 을 "어떤 element 에도 hit 없음" 으로 해석).
     *
     * @param isCandidate 선택 가능 여부 판정 — 참인 element 만 hit 후보로 삼는다.
     * @return hit 한 [PageElement] (합성 순서 최상위 후보), 또는 null (default body / Page
     *         미발견 / 어떤 후보의 bounds 에도 hit 안 함).
     */
    fun hitTestOverlay(
        document: Document,
        pageId: PageId,
        pointPageLocal: PointEMU,
        isCandidate: (PageElement) -> Boolean
    ): PageElement? = null

    /**
     * layout-engine Spec §11.4 — 올가미 판정: 닫힌 다각형 [lasso](page-local EMU, 마지막 점 → 첫 점을 잇는다)에 보이는 잉크가
     * 일부라도 걸친 element 를 [pageId] 페이지 overlays 의 합성 순서로 돌려준다(ADR-0299).
     *
     * 걸침은 보이는 형상 기준이다 — 획은 중심선 + 잉크 반폭, 도형은 선(직선 · 화살표) · 윤곽(채우기 없는 닫힌 도형) · 면(채운
     * 도형 · 텍스트 상자) + 선 잉크 돌출, 이미지는 변환된 사각형 면 + 테두리. [isCandidate] 가 거짓인 element 는 보지 않는다
     * (종류 필터 — 기본값 없음, [hitTestOverlay] 와 같은 후보 술어 형태). 획의 판정 점은 [strokePoints] 가 공급한다.
     *
     * # default body fallback
     *
     * 빈 목록 (layout-engine Spec §13.1 default body 정책 — 빈 결과는 "아무것도 걸치지 않음").
     *
     * @param lasso 올가미 점 (page-local EMU). 3개 미만이면 빈 목록.
     * @param isCandidate 참인 element 만 판정 후보로 삼는다.
     * @param strokePoints 획의 판정 점 — 원본 상주 시 원본, 아니면 LOD.
     * @return 걸친 element (합성 순서), EphemeralPage · 페이지 부재면 빈 목록.
     */
    fun hitTestLasso(
        document: Document,
        pageId: PageId,
        lasso: List<PointEMU>,
        isCandidate: (PageElement) -> Boolean,
        strokePoints: (StrokeElement) -> StrokePointSource
    ): List<PageElement> = emptyList()
}
