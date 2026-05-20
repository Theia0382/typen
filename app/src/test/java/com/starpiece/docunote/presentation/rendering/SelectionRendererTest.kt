package com.starpiece.docunote.presentation.rendering

import com.starpiece.docunote.BaseTest
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * SelectionRenderer Unit Test — v2 Page-First Domain Model 정합 (DOCUNOTE-178 Stage 4).
 *
 * # v1 → v2 mapping
 *
 * v1 [SelectionRenderer] 는 SelectionManager 의 State Machine 에 직접 의존했으며,
 * v1 `Selection` (sealed `Single` / `Multi` 구조 + Section / Paragraph 인스턴스 보유) 를
 * 입력으로 받았습니다. v2 에서는 다음과 같이 변경되었습니다:
 *
 * 1. **Selection 구조 변경** — v2 [com.starpiece.docunote.domain.editor.Selection] 은
 *    두 [com.starpiece.docunote.domain.editor.Cursor] (anchor / focus) 쌍 data class
 *    (Editor spec v0.3 §3.2 UDQ-2 = C). v1 의 `Selection.Single` / `Selection.Multi`
 *    sealed 변형은 폐기되었습니다.
 * 2. **SelectionManager 폐기** — v2 에서는 [com.starpiece.docunote.domain.editor.EditorEngine]
 *    가 selection 상태를 immutable copy 패턴으로 관리합니다.
 * 3. **Section → PermanentPage** — v2 에서는 [com.starpiece.docunote.domain.document.model.PermanentPage]
 *    가 Section 의 책임을 대체합니다.
 *
 * v1 test 의 시나리오들 (Single Selection 렌더 / Multi Selection 멀티 paragraph / 빈 selection
 * skip 등) 은 v2 의 [com.starpiece.docunote.domain.editor.EditorEngine.querySelectionBounds]
 * + [com.starpiece.docunote.domain.layout.model.SelectionFragment] list 산출 영역으로
 * 분리됩니다. SelectionRenderer 단위 test 는 v2 SelectionFragment 입력 기반으로 재설계되어야
 * 합니다 (별도 sub-issue).
 *
 * 본 placeholder 는 v2 SelectionRenderer 재설계 명세가 확정될 때까지 @Ignore.
 */
@RunWith(RobolectricTestRunner::class)
@Ignore("v2 SelectionRenderer 재설계 — DOCUNOTE-178 Stage 4 (별도 sub-issue 재설계 예정)")
class SelectionRendererTest : BaseTest() {

    @Test
    fun `placeholder — v2 재설계 예정`() {
        // 의도적으로 비어있음 — @Ignore 클래스 레벨 적용으로 모든 메서드 skip.
    }
}
