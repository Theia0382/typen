package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.RunId

/**
 * Hit Test 결과 — `PositionCalculator.hitTest` 의 반환 타입.
 *
 * 화면 터치 좌표 → 문서 위치 매핑의 결과를 sealed hierarchy 로 표현합니다. 본 타입은 v1
 * (DOCUNOTE 초기) 의 동명 타입을 DOCUNOTE-153 Stage 5 에서 Page-First Domain Model (v2)
 * 식별자 기반으로 재정의한 것입니다 (Investigation D5 / Planning §3.5.1 정합).
 *
 * # v1 → v2 변경
 *
 * | 항목 | v1 | v2 (본 정의) |
 * |------|----|----|
 * | 식별자 | `Section` / `Paragraph` / `Run` 인스턴스 직접 노출 | [PageId] / [ParagraphId] / [RunId] (typed value class) |
 * | Section 보유 | `Success.section: Section` | **폐기** (v2 Section 모델 폐기, [PageId] 가 대체) |
 * | Paragraph 인스턴스 | `Success.paragraph: Paragraph` (mutable v1) | [ParagraphId] (immutable value class) |
 * | Run 인스턴스 | `Success.run: Run` | [RunId] + segment 식별 (line / segment / charOffset) |
 * | NoSection / NoParagraph 분기 | `Section?` 인스턴스 노출 | [PageId] (있으면 정합 page) 만 노출 |
 *
 * # D7 정합 (PositionCalculator 195 errors → 0)
 *
 * v1 entity (`Section` / `Paragraph` / `Run`) 의존이 195 errors 의 핵심 원인이었으며 (DOCUNOTE-152
 * Investigation 의 분포 분석), 본 v2 재정의로 PositionCalculator 의 인터페이스 시그니처는 보존하면서
 * (호출자 broad 변경 0 — Acceptance Criteria #5) 내부 식별자만 v2 기반으로 갱신합니다.
 *
 * 호출자 (CursorViewModel / ParagraphViewModel / TextEditorViewModel 등) 는 `Success.section` /
 * `Success.paragraph` / `Success.run` 직접 참조 코드를 갖고 있으며, 이는 DOCUNOTE-155 (Editor 영역)
 * 가 v2 entity 기반으로 일괄 마이그레이션 합니다 (D5 옵션 A 의 점진적 폐기 정합).
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. Page-First v2 entity ([PageId] / [ParagraphId] / [RunId]) 만 의존.
 *
 * @see PositionCalculator.hitTest
 * @see com.starpiece.docunote.domain.layout.LayoutEngine.hitTestText
 */
sealed interface HitTestResult {

    /**
     * 성공 — 좌표가 텍스트 위치에 hit.
     *
     * @property pageId hit 한 Page 의 식별자 (PermanentPage / EphemeralPage 모두 가능 — v2 displayPage)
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
