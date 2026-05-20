package com.starpiece.docunote.presentation.export

import com.starpiece.docunote.BaseTest
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * PdfExporterImpl Unit Test — v2 Page-First Domain Model 정합 (DOCUNOTE-178 Stage 4).
 *
 * # v1 → v2 mapping
 *
 * v1 [PdfExporterImpl] 은 RenderingPipeline 의 `renderDocumentOnly(canvas, pageIndex, ...)`
 * 시그니처에 의존했고 Section / PageInfo 의 v1 구조를 직접 받았습니다. v2 에서는 다음과 같이
 * 변경되었습니다:
 *
 * - **RenderingPipeline.renderDocumentOnly 폐기** — v2 에서는 [com.starpiece.docunote.presentation.rendering.RenderingPipeline]
 *   가 `renderPage(canvas, document, page, mediaContext)` 단일 시그니처로 통합. PDF 매체별
 *   격리는 [PdfRenderingStackFactory] 가 단일 진입점.
 * - **Section / PageInfo 폐기** — v2 에서는 [com.starpiece.docunote.domain.document.model.PermanentPage]
 *   가 Section + PageInfo 의 책임을 대체.
 * - **PdfExporter interface 화** — v2 에서는 [PdfExporter] 가 interface, 구현은 [PdfExporterImpl].
 *
 * v1 test 의 시나리오들 (PDF 매체별 격리 / pageIndex 별 dispatch / 좌표 변환) 은 v2 의 새
 * 시그니처 기반으로 재설계되어야 합니다 (별도 sub-issue — PdfExporter 단위 + 통합 test).
 *
 * 본 placeholder 는 v2 PdfExporter 재설계 명세 가 확정될 때까지 @Ignore.
 */
@RunWith(RobolectricTestRunner::class)
@Ignore("v2 PdfExporter 재설계 — DOCUNOTE-178 Stage 4 (별도 sub-issue 재설계 예정)")
class PdfExporterImplTest : BaseTest() {

    @Test
    fun `placeholder — v2 재설계 예정`() {
        // 의도적으로 비어있음 — @Ignore 클래스 레벨 적용으로 모든 메서드 skip.
    }
}
