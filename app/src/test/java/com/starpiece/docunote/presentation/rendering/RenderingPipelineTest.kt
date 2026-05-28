package com.starpiece.docunote.presentation.rendering

import com.starpiece.docunote.BaseTest
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * RenderingPipeline Unit Test — Page-First Domain Model 정합.
 *
 * # legacy → mapping
 *
 * legacy [RenderingPipeline] 의 [renderPage] 시그니처는 (pageIndex / pageInfo / getParagraphBounds)
 * 파라미터를 받았습니다. 현재는 다음과 같이 변경되었습니다:
 *
 * - **pageIndex / pageInfo 폐기** — 현재는 [com.starpiece.docunote.domain.document.model.Page]
 *   sealed (PermanentPage / EphemeralPage) 가 page identity 를 보유. pageIndex 별도 인자 폐기.
 * - **getParagraphBounds 폐기** — 현재는 [com.starpiece.docunote.domain.layout.LayoutEngine]
 *   가 paragraph bounds 산출의 단일 진입점. RenderingPipeline 은 LayoutEngine 결과를 직접 받음.
 * - **page / mediaContext 신설** — renderPage 시그니처는 (canvas, document, page, mediaContext).
 * - **Section / PageInfo 폐기** — 현재는 PermanentPage / EphemeralPage 가 대체.
 *
 * legacy test 의 시나리오들 (multi-page 단일 캔버스 렌더 / paragraph bounds 변환 / pageIndex 별
 * dispatch) 은 현재 새 RenderingPipeline / PageRenderer / LayoutEngine 시그니처 기반으로
 * 재설계되어야 합니다 (별도 sub-issue — 단위 test).
 *
 * 본 placeholder 는 RenderingPipeline 재설계 명세 가 확정될 때까지 @Ignore. 통합 검증은
 * 동일 패키지의 [com.starpiece.docunote.presentation.rendering.integration.RenderingPipelineIntegrationTest]
 * 가 cover.
 */
@RunWith(RobolectricTestRunner::class)
@Ignore("RenderingPipeline 재설계 (RenderingPipelineIntegrationTest 가 cover)")
class RenderingPipelineTest : BaseTest() {

    @Test
    fun `placeholder — 재설계 예정`() {
        // 의도적으로 비어있음 — @Ignore 클래스 레벨 적용으로 모든 메서드 skip.
    }
}
