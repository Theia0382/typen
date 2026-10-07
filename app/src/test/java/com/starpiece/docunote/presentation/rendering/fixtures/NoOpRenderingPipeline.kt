package com.starpiece.docunote.presentation.rendering.fixtures

import android.graphics.Canvas
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderingPipeline

/**
 * 아무것도 그리지 않는 [RenderingPipeline] 대역.
 *
 * `compose/screens` 계열 가드가 함께 쓰는 단일 정의처다. 인터페이스 [RenderingPipeline] 의
 * 3개 메서드를 전부 override 하며 본문은 비워 둔다 — 페이지 본문을 실제로 그리지 않아도 되는
 * 가드(구조·좌표·격리 검증)가 소비 대상이다.
 *
 * spy(호출 카운트·결과 override)가 필요하면 본 클래스가 아니라 동거 파일의
 * [RenderingFixtures.MockRenderingPipeline]
 * 을 쓴다 — 배치 규약: 프로덕션 인터페이스의 test 대역은 그 프로덕션 패키지를 미러링한
 * `fixtures` 에 두고, 가드 판별 오라클·단언 헬퍼는 `testing.compose` 에 둔다.
 */
class NoOpRenderingPipeline : RenderingPipeline {
    override fun renderPage(
        canvas: Canvas,
        document: Document,
        page: Page,
        mediaContext: RenderMediaContext
    ) { /* no-op */ }

    override fun renderDocument(
        document: Document,
        mediaContext: RenderMediaContext,
        onPageBegin: (page: Page, pageIndex: Int) -> Canvas,
        onPageEnd: (page: Page, pageIndex: Int) -> Unit
    ) { /* no-op */ }

    override fun renderViewport(
        canvas: Canvas,
        document: Document,
        viewportPages: List<PageViewport>,
        mediaContext: RenderMediaContext,
        skipElementIds: Set<ElementId>
    ) { /* no-op */ }
}
