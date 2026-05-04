package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import com.starpiece.docunote.presentation.rendering.RenderingPipeline

/**
 * Editor 의 Compose Canvas — [RenderingPipeline] 단일 entry 결선 (DOCUNOTE-158 Iteration 2 Stage 1).
 *
 * # 책임
 *
 * Editor 화면의 메인 렌더링 영역으로서, [Document] 의 페이지들을 [RenderingPipeline.renderViewport]
 * 단일 진입점을 통해 Compose [Canvas] 에 그린다. v0.2 시그니처 (UDQ_ITER2-5 = D 사전 적용) 정합 —
 * `viewportPages: List<PageViewport>` 인자를 사용하여 sub-renderer 가 page-local clip 으로 culling
 * 정밀도를 결정할 수 있도록 위임한다.
 *
 * # Stage 1 단순 path 정책
 *
 * Stage 2 의 [com.starpiece.docunote.presentation.rendering.ViewportManager.getPageViewports]
 * 결선이 추가되기 전, 본 Stage 1 은 단순 path 만 사용한다:
 *
 * - `viewportPages = document.pages.map { PageViewport(page = it, pageLocalClip = null) }`
 *   — 모든 페이지를 viewport 로 간주, page-local clip 미적용 (Page 전체 그리기).
 *
 * Stage 2 에서 가시 page 만 + page-local clip 산출이 추가되면 본 컴포저블의 `viewportPages`
 * 산출 path 가 ViewportManager 호출로 격상된다.
 *
 * # DPI 정합 (UDQ-3 = B)
 *
 * [RenderMediaContext.dpi] 는 [LocalDensity.current] 의 `density * 160f` 로 산출한다 — Compose
 * 의 dp ↔ px 변환 단위와 정합. Stage 5 의 Tier D / E 영역에서 도입된 DPI SSoT (Editor 매체 =
 * LocalDensity 기반) 를 보존한다.
 *
 * # 회귀 즉시 복구 (UDQ-2 = A)
 *
 * Iteration 1 의 placeholder Box 가 빈 영역만 표시하던 회귀 (Stage 5 종료 시점 EditorCanvas
 * 미표시) 를 즉시 복구한다 — 본 컴포저블이 [Canvas] + [drawIntoCanvas] + [nativeCanvas] 결선
 * 으로 [RenderingPipeline.renderViewport] 호출 본문을 제공한다.
 *
 * # 도메인 명명 — `EditorCanvas`
 *
 * 약식 식별자 (`EC`, `Canvas`) 사용 금지. Renderer spec v0.2 의 도메인 명명 강제.
 *
 * @param document 렌더링 대상 [Document] (EditorViewModel.document StateFlow 로부터 collect 된 값).
 * @param renderingPipeline 매체 무관 단일 진입점 ([com.starpiece.docunote.di.EditorDependencies]
 *   가 캡슐화한 [RenderingPipeline] 인스턴스).
 * @param modifier Compose [Modifier] (호출자가 [androidx.compose.foundation.layout.RowScope.weight]
 *   / [androidx.compose.foundation.layout.fillMaxHeight] 등으로 layout 결정).
 *
 * @see RenderingPipeline.renderViewport
 * @see PageViewport
 * @see com.starpiece.docunote.presentation.rendering.ViewportManager
 */
@Composable
fun EditorCanvas(
    document: Document,
    renderingPipeline: RenderingPipeline,
    modifier: Modifier = Modifier
) {
    // DPI SSoT — Editor 매체는 Compose LocalDensity 기반 (UDQ-3 = B).
    val density = LocalDensity.current
    val mediaContext = remember(density) {
        RenderMediaContext(
            target = RenderTarget.Screen,
            dpi = density.density * 160f
        )
    }

    // Stage 1 단순 path — 전체 페이지 + page-local clip 미적용.
    // Stage 2 에서 ViewportManager.getPageViewports(scrollState, document) 결선 후
    // 가시 page + page-local clip 산출로 격상 예정.
    val viewportPages = remember(document) {
        document.pages.map { page ->
            PageViewport(page = page, pageLocalClip = null)
        }
    }

    Canvas(modifier = modifier) {
        drawIntoCanvas { canvas ->
            renderingPipeline.renderViewport(
                canvas = canvas.nativeCanvas,
                document = document,
                viewportPages = viewportPages,
                mediaContext = mediaContext
            )
        }
    }
}
