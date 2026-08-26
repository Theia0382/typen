package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.RunId

/**
 * Hit Test 결과 — `PositionCalculator.hitTest` 의 반환 타입.
 *
 * 화면 터치 좌표 → 문서 위치 매핑의 결과를 sealed hierarchy 로 표현합니다. Page-First
 * Domain Model 식별자 기반으로 정의됩니다.
 *
 * # 식별자 기반 표현
 *
 * - 식별자: [PageId] / [ParagraphId] / [RunId] (typed value class) 를 노출한다.
 * - Run 위치: [RunId] + segment 식별 (line / segment / charOffset).
 * - page 분기: [PageId] (있으면 정합 page) 만 노출한다.
 *
 * entity 인스턴스를 직접 노출하지 않고 식별자 기반으로 표현하여, PositionCalculator 의
 * 인터페이스 시그니처를 유지하면서 내부 식별자만 노출합니다.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. Page-First entity ([PageId] / [ParagraphId] / [RunId]) 만 의존.
 *
 * @see PositionCalculator.hitTest
 * @see com.starpiece.docunote.domain.layout.LayoutEngine.hitTestText
 */
sealed interface HitTestResult {

    /**
     * 성공 — 좌표가 텍스트 위치에 hit.
     *
     * @property pageId hit 한 Page 의 식별자 (PermanentPage / EphemeralPage 모두 가능 — displayPage)
     * @property paragraphId hit 한 paragraph 의 식별자
     * @property runId hit 한 segment 가 속한 [com.starpiece.docunote.domain.document.model.Run] 의 식별자
     * @property paragraphIndex 부모 PermanentPage.flow.paragraphs 안 0-based paragraph index
     * @property lineIndex paragraph 의 line layout 안 0-based line index
     * @property segmentIndex line 의 segments 안 0-based segment index
     * @property charOffset paragraph-안 절대 char offset (0-based, paragraph 의 textLength 안)
     */
    data class Success(
        val pageId: PageId,
        val paragraphId: ParagraphId,
        val runId: RunId,
        val paragraphIndex: Int,
        val lineIndex: Int,
        val segmentIndex: Int,
        val charOffset: Int
    ) : HitTestResult

    /**
     * 좌표가 contentArea 밖 (페이지 margin / 페이지 사이 / Document 시작 위 / Document 끝 아래).
     *
     * @property pageId 좌표가 가장 가까운 Page 의 식별자 (있으면). null = Document 가 비어있음.
     */
    data class OutOfBounds(
        val pageId: PageId?
    ) : HitTestResult

    /**
     * Page contentArea 안이지만 어떤 paragraph 에도 hit 안 함 (예: paragraph 들 사이 빈 영역).
     *
     * `PositionCalculatorImpl.hitTest` 가 [LayoutEngine.hitTestText] 의 **모든** null 반환을 이
     * 값으로 사상하므로, 위 첫 줄의 정의문("contentArea 안")보다 실제 사상 범위가 넓다 —
     * production override 를 쓰더라도 contentArea 밖(margin) / EphemeralPage orphan / 빈
     * 슬라이스(contentArea 높이 < 첫 line 높이)가 전부 이 값으로 귀결되고, `LayoutEngine`
     * default body(override 누락)도 마찬가지다.
     *
     * 반면 [LayoutEngineImpl.hitTestText] 는 contentArea 안이고 표시 line 이 하나라도 있으면
     * 마지막 표시 line 으로 Y clamp 를 수행하므로(DOCUNOTE-256 — 라인 아래 clamp), 첫 줄이
     * 정의하는 "paragraph 사이 빈 영역" 자체로는 이 값에 도달하지 않는다.
     * `PositionCalculatorImpl` 은 production 호출자가 없어 런타임 영향은 없다 (KDoc 정합 목적).
     *
     * @property pageId hit 한 Page 의 식별자
     */
    data class NoParagraphFound(
        val pageId: PageId
    ) : HitTestResult

    /**
     * paragraph 안 좌표이지만 어떤 Run 에도 hit 안 함 (빈 paragraph — runs 가 모두 빈 case).
     *
     * @property pageId hit 한 Page 의 식별자
     * @property paragraphId hit 한 paragraph 의 식별자
     * @property paragraphIndex 부모 PermanentPage.flow.paragraphs 안 0-based paragraph index
     */
    data class NoRunFound(
        val pageId: PageId,
        val paragraphId: ParagraphId,
        val paragraphIndex: Int
    ) : HitTestResult
}
