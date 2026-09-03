package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.testTag
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.RectPx
import com.starpiece.docunote.domain.layout.model.SelectionFragment
import com.starpiece.docunote.presentation.rendering.PageViewport

/**
 * 텍스트 선택 하이라이트 Layer Composable.
 *
 * # 책임 (선택 영역 반투명 하이라이트 표시)
 *
 * [com.starpiece.docunote.presentation.input.InputMode.TextInput] 활성 시
 * [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 의 content-anchored
 * sub-Box(`EditorCanvasTestTags.CONTENT_ANCHOR`) 안 자식(다른 시각 Layer 와 sibling)으로
 * placement 되어 다음을 책임진다:
 *
 * 1. **fragment → 화면 rect 변환** ([computeSelectionScreenRects]) — page-local EMU 좌표인
 *    [fragments] 를 [pageViewports] 의 `pageTopContentPx` 누적과
 *    [PositionCalculator.documentToScreenRect] 로 content space pixel rect list 로 바꾼다.
 *    선택 기하 질의([fragments] 산출) 자체는 호출자([EditorCanvas])가 화면
 *    [com.starpiece.docunote.domain.layout.LayoutEngine] 인스턴스로 hoist하며, 본 Composable
 *    은 이미 산출된 [fragments] 만 소비한다.
 * 2. **반투명 하이라이트 렌더** ([drawSelectionHighlightContent]) — 변환된 rect 마다
 *    `MaterialTheme.colorScheme.primary` 를 alpha 0.35 로 채운 사각형을 그린다.
 *
 * # 위임 계약 (좌표 산식 단일화)
 *
 * 본 Composable 본문에는 좌표 산식이 존재하지 않는다 — `documentToScreenRect` 호출,
 * `pageTopContentPx` 가산, viewport 검색은 전량 [computeSelectionScreenRects] 안이며, 본문은 그
 * 호출과 하이라이트 색상 읽기(composition), `Canvas { drawSelectionHighlightContent(...) }` 로
 * 구성된다. 좌표 산식이 이 파일 밖으로, 또는 이 Composable 본문 안으로 복제되지 않는다.
 *
 * # page culling·미해결 처리
 *
 * [fragments] 의 각 원소는 [pageViewports] 안에 같은 [SelectionFragment.pageId] 를 가진
 * [PageViewport] 가 있을 때만 화면 rect 로 변환된다 — 없으면(viewport 밖 page) 그 fragment 는
 * 결과에서 제외된다(0 좌표 대체 금지). [fragments] 가 빈 list 면 결과도 빈 list 다.
 *
 * # 도메인 명명 — `SelectionLayer`
 *
 * 약식 식별자(`SL`, `SelLayer`) 사용 금지.
 *
 * @param fragments 화면에 그릴 선택 영역 단편 list (page-local EMU 좌표, 호출자가 이미
 *   질의해 hoist 한 결과).
 * @param pageViewports 현재 가시 영역 안 [PageViewport] list. fragment 의 pageId 가 본 list 에
 *   없으면 그 fragment 는 culling.
 * @param positionCalculator [PositionCalculator] 인스턴스 — fragment rect 의 page-local EMU 를
 *   content space pixel 로 변환하는 SSoT (`documentToScreenRect`).
 * @param modifier Compose [Modifier] (호출자가 [Modifier.fillMaxSize] 등으로 layout 결정).
 *
 * @see computeSelectionScreenRects
 * @see drawSelectionHighlightContent
 * @see PositionCalculator.documentToScreenRect
 * @see SelectionFragment
 * @see PageViewport
 * @see <a href="/Docs/Decisions/ADR-0070-선택하이라이트렌더의전용레이어귀속과화면엔진세대결속">ADR-0070</a> —
 *   전용 레이어 귀속과 화면 LayoutEngine 세대 결속 근거.
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec">editor Spec §24.3</a> —
 *   선택 하이라이트 렌더 계약.
 */
@Composable
fun SelectionLayer(
    fragments: List<SelectionFragment>,
    pageViewports: List<PageViewport>,
    positionCalculator: PositionCalculator,
    modifier: Modifier = Modifier
) {
    val rects = remember(fragments, pageViewports, positionCalculator) {
        computeSelectionScreenRects(fragments, pageViewports, positionCalculator)
    }
    val highlightColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag(SelectionLayerTestTags.SELECTION_CANVAS)
    ) {
        drawSelectionHighlightContent(this, rects, highlightColor)
    }
}

/**
 * [fragments](page-local EMU 좌표)를 content space pixel [RectPx] list 로 변환한다 —
 * [SelectionLayer] 좌표 산식의 전부.
 *
 * fragment 별로 [pageViewports] 안에서 같은 [SelectionFragment.pageId] 를 가진
 * [PageViewport] 를 찾아, 없으면 그 fragment 를 결과에서 제외한다(page culling). 찾으면
 * [SelectionFragment.rects] 각각을 [PositionCalculator.documentToScreenRect] 로 변환한 뒤
 * `top`/`bottom` 에 [PageViewport.pageTopContentPx] 를 가산해 cumulative content space 좌표로
 * 맞춘다([RectPx.left]/[RectPx.right] 는 page 내부 좌표이므로 가산 없음).
 *
 * @return 변환된 [RectPx] list. 순서는 [fragments] → 각 fragment 의 [SelectionFragment.rects]
 *   순서를 보존한다.
 */
internal fun computeSelectionScreenRects(
    fragments: List<SelectionFragment>,
    pageViewports: List<PageViewport>,
    positionCalculator: PositionCalculator
): List<RectPx> {
    return fragments.flatMap { fragment ->
        val pageViewport = pageViewports.firstOrNull { it.page.id == fragment.pageId }
            ?: return@flatMap emptyList()

        fragment.rects.map { rect ->
            val screenRect = positionCalculator.documentToScreenRect(rect)
            RectPx(
                left = screenRect.left,
                top = screenRect.top + pageViewport.pageTopContentPx,
                right = screenRect.right,
                bottom = screenRect.bottom + pageViewport.pageTopContentPx
            )
        }
    }
}

/**
 * [rects] 각각을 [color] 로 채운 사각형으로 그린다 — [SelectionLayer] draw 본체(순수 함수).
 *
 * `Canvas { drawSelectionHighlightContent(this, rects, color) }` 형태로만 호출된다(위임 계약).
 * 빈 [rects] 는 아무것도 그리지 않는다.
 */
internal fun drawSelectionHighlightContent(scope: DrawScope, rects: List<RectPx>, color: Color) {
    rects.forEach { rect ->
        scope.drawRect(
            color = color,
            topLeft = Offset(rect.left, rect.top),
            size = Size(rect.width, rect.height)
        )
    }
}

/**
 * [SelectionLayer] 내부 노드의 테스트 가시성 태그 — 테스트가 실제 렌더 노드를 단언하기 위한
 * 식별자다. 프로덕션 동작/레이아웃에 영향을 주지 않는다.
 *
 * 태그 소유자를 modifier 소유자(본 파일)와 일치시킨다(SRP) — [EditorCanvasTestTags][com.starpiece.docunote.presentation.compose.screens.EditorCanvasTestTags]
 * 확장은 채택하지 않는다.
 */
object SelectionLayerTestTags {
    /**
     * 선택 하이라이트 표시 [Canvas] 태그.
     */
    const val SELECTION_CANVAS: String = "selection_layer_canvas"
}
