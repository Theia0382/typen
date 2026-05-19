package com.starpiece.docunote.domain.layout.model

import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.RunId

/**
 * 문서 안 위치 — `PositionCalculator.calculateRect` / `calculateCursorRect` 의 입력 타입.
 *
 * paragraph + (선택) Run + paragraph-안 char offset 으로 문서 안 임의 위치 (cursor / selection
 * boundary) 를 표현합니다. 본 타입은 v1 (DOCUNOTE 초기) 의 동명 타입을 DOCUNOTE-153 Stage 5 에서
 * Page-First Domain Model (v2) 식별자 기반으로 재정의한 것입니다 (Investigation D5 / Planning §3.5.1
 * 정합).
 *
 * # v1 → v2 변경
 *
 * | 항목 | v1 | v2 (본 정의) |
 * |------|----|----|
 * | paragraph 식별 | `Paragraph` 인스턴스 직접 노출 | [ParagraphId] (typed value class) |
 * | run 식별 | `Run` 인스턴스 직접 노출 (nullable) | [RunId]? (nullable, 빈 paragraph case) |
 * | char offset | `localOffset: Int` (paragraph-기반) | [paragraphCharOffset] (paragraph-기반, 동일 의미) |
 *
 * # paragraph-기반 char offset 의미
 *
 * [paragraphCharOffset] 은 paragraph 의 textLength (`runs.sumOf { it.text.length }`) 안의
 * 0-based char offset 입니다. Run-안 offset 이 아니므로 Run 경계를 가로지르는 cursor 이동도
 * 단일 정수로 표현 가능합니다 (Domain Model spec v0.4 §3.7 의 textLength 정의 정합).
 *
 * # D7 정합 (PositionCalculator 195 errors → 0)
 *
 * v1 entity (`Paragraph` / `Run`) 의존이 195 errors 의 원인 일부였으며, 본 v2 재정의로 PositionCalculator
 * 의 인터페이스 시그니처는 보존하면서 (호출자 broad 변경 0 — Acceptance Criteria #5) 내부 식별자만
 * v2 기반으로 갱신합니다.
 *
 * 호출자 (CursorViewModel / TextEditorViewModel / EditorEvent / CursorViewState 등) 는
 * `position.paragraph` / `position.run` 직접 참조 코드를 갖고 있으며, 이는 DOCUNOTE-155 (Editor
 * 영역) 가 v2 entity 기반으로 일괄 마이그레이션 합니다.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. Page-First v2 entity ([ParagraphId] / [RunId]) 만 의존.
 *
 * @property paragraphId 위치가 속한 paragraph 의 식별자
 * @property runId 위치가 속한 Run 의 식별자 (nullable — 빈 paragraph case)
 * @property paragraphCharOffset paragraph 안 절대 char offset (0-based, 0 ~ paragraph.textLength)
 *
 * @see com.starpiece.docunote.domain.layout.PositionCalculator.calculateRect
 * @see com.starpiece.docunote.domain.layout.PositionCalculator.calculateCursorRect
 */
data class DocumentPosition(
    val paragraphId: ParagraphId,
    val runId: RunId?,
    val paragraphCharOffset: Int
)
