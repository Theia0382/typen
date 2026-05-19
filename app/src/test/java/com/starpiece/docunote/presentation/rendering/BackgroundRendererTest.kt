package com.starpiece.docunote.presentation.rendering

import com.starpiece.docunote.BaseTest
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * BackgroundRenderer Unit Test — v2 Page-First Domain Model 정합 (DOCUNOTE-178 Stage 4).
 *
 * # v1 → v2 mapping
 *
 * v1 [BackgroundRenderer] 는 class 였고 `renderPageBackground(canvas, document)` API 가
 * Document 단위로 모든 Page 의 배경 (그림자 + 용지 + 테두리) 을 렌더했습니다. v2 에서
 * [BackgroundRenderer] 는 interface 가 되었고 단일 page 단위로 `render(canvas, pageSettings,
 * mediaContext)` 시그니처로 변경되었습니다. 호출자 (PageRenderer) 가 page 별로 dispatch 합니다.
 *
 * v1 test 의 시나리오들 (Paint 캐싱 / 빈 document / 3-layer 렌더 / dimension 계산) 은 v2
 * 구조에서 별도 sub-issue (BackgroundRendererImpl 단위 + RenderingPipelineIntegrationTest
 * 통합) 영역으로 분리되었습니다. 본 placeholder 는 v2 재설계 명세 가 확정될 때까지 @Ignore.
 *
 * 향후 작업 (별도 sub-issue 영역):
 * - BackgroundRendererImpl 단위 test (render 메서드의 정확한 draw call 검증 — Robolectric)
 * - PageRenderer 와의 통합 test (page 별 dispatch 순서 검증)
 */
@RunWith(RobolectricTestRunner::class)
@Ignore("v2 BackgroundRenderer interface 재설계 — DOCUNOTE-178 Stage 4 (별도 sub-issue 재설계 예정)")
class BackgroundRendererTest : BaseTest() {

    @Test
    fun `placeholder — v2 재설계 예정`() {
        // 의도적으로 비어있음 — @Ignore 클래스 레벨 적용으로 모든 메서드 skip.
    }
}
