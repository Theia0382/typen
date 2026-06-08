package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.presentation.rendering.PageViewport

/**
 * Caret (text cursor) Layer Composable.
 *
 * # 책임 (caret 표시)
 *
 * [com.starpiece.docunote.presentation.input.InputMode.TextInput] 활성 시
 * [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 의 Box 안 (Canvas 와
 * sibling, [TapToMoveCursorLayer] 와 sibling) 에 placement 되어 다음을 책임진다:
 *
 * 1. **caret 위치 산출** ([LayoutEngine.resolveCaretPosition]) — default body fallback `null`
 *    정책 + LayoutEngineImpl override 본문. 입력 [cursor] 의 paragraphId / charOffset 을
 *    [com.starpiece.docunote.domain.layout.model.CaretPosition]
 *    (display PageId + Page-local EMU rect + baseline) 으로 매핑.
 * 2. **page-local EMU → content space pixel 변환** — [PageViewport.pageTopContentPx] 누적 +
 *    [PositionCalculator.documentToScreenRect] 위임.
 *    본 Layer 는 [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 의 Box 안
 *    자식 (Canvas / 다른 Layer 와 sibling) 으로 placement 되어 layout-local = content space 가
 *    정합한다 (graphicsLayer 합성은 안 Canvas 에만 적용되므로 본 Layer 의 native 좌표는
 *    unzoomed content space).
 *
 *    좌표 변환은 [PositionCalculator.documentToScreenRect] 에 위임한다 (SSoT 단일화). caret 의
 *    left/top/bottom 변환은 `documentToScreenRect(caretRect)` 단일 호출로 산출한다 ([Rectangle2D]
 *    left/top/bottom 접근). 내부적으로 `PositionCalculatorImpl.documentToScreenRect` 가
 *    `documentToScreenPixel` × 2 호출로 `CoordinateSystem.emuToPixel` SSoT 를 통과한다.
 *
 *    [PageViewport.pageTopContentPx] (cumulative content space 안에서 본 page 의 top Y, px) 가
 *    본 변환의 SSoT 다. 안 Canvas 의 page-by-page translate 와 동일 누적 정책으로 caret 의
 *    Y 좌표가 정확한 page 의 위치에 그려진다.
 *
 *    **graphicsLayer 정책** — 본 Layer 는 안 Canvas 와 sibling 으로 EditorCanvas Box 안에 직접
 *    placement 되며, [androidx.compose.ui.graphics.graphicsLayer] 는 안 Canvas 에만 적용된다.
 *    따라서 본 Layer 의 좌표 영역은 unzoomed 다 — visual zoom 합성이 본 Layer 까지 확장되면
 *    graphicsLayer / 좌표 변환 path 가 추가될 예정이다.
 *
 * 3. **caret 시각 표시** — Compose [Canvas] + [drawLine] 으로 1px wide vertical line 표시.
 *    blink 애니메이션은 [rememberInfiniteTransition] + [animateFloat] alpha (500ms cycle,
 *    단순 alpha 0 ↔ 1 toggle).
 * 4. **invalid state 시 표시 0** (null fallback) — 다음 케이스에서 caret
 *    표시 0 (return early):
 *    - [resolveCaretPosition] null 반환 (paragraph 미발견 / displayPage 식별 실패 /
 *      default body fallback).
 *    - [pageViewports] 안에 caret.pageId 와 일치하는 [PageViewport] 미존재 (caret 이 viewport
 *      외 page 에 위치 — page culling).
 *
 * # KISS 정책
 *
 * 본 Layer 는 **단순 1px vertical line + alpha blink** 에 한정된다. 다음은 현재 미지원이다:
 * - 빈 paragraph 시각적 피드백 (paragraph height 가 line height 보다 작은 경우 fallback rect)
 * - bidi text caret 방향 표시 (LTR / RTL caret bias)
 * - composing text caret style (한글 IME)
 *
 * # 도메인 명명 — `CursorLayer`
 *
 * 약식 식별자 (`CL`, `CursorL`) 사용 금지. 단일 cursor StateFlow +
 * LayoutEngine.resolveCaretPosition 의존으로 caret 을 표시한다.
 *
 * @param cursor 현재 [Cursor] (paragraphId / charOffset SSoT 식별자).
 * @param document 현재 [Document] (LayoutEngine 호출의 source — page 식별 / paragraph 검색).
 * @param layoutEngine [LayoutEngine] 인스턴스 ([LayoutEngine.resolveCaretPosition]
 *   호출 — default body fallback `null` 정책).
 * @param pageViewports 현재 가시 영역 안 [PageViewport] list ([com.starpiece.docunote.presentation.rendering.ViewportCalculator.getPageViewports]
 *   결과). 본 Layer 는 caret 의 displayPage 가 본 list 안에 있을 때만 표시 — viewport 외 caret
 *   은 자연 culling.
 * @param dpi content space pixel ↔ EMU 변환의 dpi (Editor 매체 —
 *   `DpiConstants.densityToDpi(LocalDensity.current.density)`). EditorCanvas 가 caller 로서 동일
 *   dpi 를 cascading 한다 (RenderMediaContext.dpi 와 SSoT). 본 인자는 `positionCalculator`
 *   경로에서 본 Layer 안 직접 활용 0 이나, caller (EditorCanvas) hoist chain 정합 및
 *   diagnostic / debug 활용 가능성을 위해 시그니처에 보존한다.
 * @param positionCalculator [PositionCalculator] 인스턴스. caret 의 page-local EMU rect 를
 *   content space pixel rect 로 변환할 때
 *   `documentToScreenRect(caretRect)` 단일 호출의 SSoT — 기존 `CoordinateSystem.emuToPixel` 직접
 *   호출 폐기. EditorCanvas 가 [com.starpiece.docunote.di.EditorDependencies.positionCalculator]
 *   를 caller 로 cascading 한다.
 * @param modifier Compose [Modifier] (호출자 EditorCanvas 가 [Modifier.fillMaxSize] 등으로 layout
 *   결정).
 *
 * @see TapToMoveCursorLayer
 * @see LayoutEngine.resolveCaretPosition
 * @see PositionCalculator.documentToScreenRect
 * @see com.starpiece.docunote.domain.layout.model.CaretPosition
 * @see PageViewport
 * @see com.starpiece.docunote.presentation.compose.screens.EditorCanvas
 */
@Composable
fun CursorLayer(
    cursor: Cursor,
    document: Document,
    layoutEngine: LayoutEngine,
    pageViewports: List<PageViewport>,
    dpi: Float,
    positionCalculator: PositionCalculator,
    modifier: Modifier = Modifier
) {
    // Step 1 — caret 의 page-local EMU rect 산출 ( 산출 [LayoutEngine.resolveCaretPosition]).
    //   null 반환 시 (paragraph 미발견 / displayPage 식별 실패 /  default body fallback)
    //   caret 표시 0.
    val caretPosition = remember(cursor, document, layoutEngine) {
        layoutEngine.resolveCaretPosition(
            document = document,
            paragraphId = cursor.paragraphId,
            charOffset = cursor.charOffset
        )
    } ?: return

    // Step 2 — caret 의 display PageViewport 검색 (page culling 정합).
    //   pageViewports 는 가시 영역 안 page list 이므로, caretPosition.pageId 가 본 list 에
    //   없으면 caret 이 viewport 외 page 에 위치한 것으로 표시 0.
    val pageViewport = pageViewports.firstOrNull { it.page.id == caretPosition.pageId }
        ?: return

    // Step 3 — page-local EMU → content space pixel 변환 (pageTopContentPx 누적).
    //   caret rect 는 page-local EMU 좌표 — page top 의 cumulative content space top Y
    //   (pageTopContentPx) 를 누적하여 content space pixel 좌표 산출.
    //
    //     positionCalculator.documentToScreenRect(caretRect) 단일 호출로 caret 의 left/top/bottom
    //     변환을 산출 (Rectangle2D left/top/bottom 접근). SSoT 단일화 + DIP 강화. 내부적으로
    //     PositionCalculatorImpl.documentToScreenRect 가 documentToScreenPixel × 2 호출로
    //     CoordinateSystem.emuToPixel SSoT 를 통과한다.
    //
    //     pageTopContentPx 누적은 호출자 (본 Layer) 의 책임이다 — page 누적 SSoT 는
    //     ViewportManager / PageViewport 가 담당한다.
    val caretRect = caretPosition.rect
    val screenRect = positionCalculator.documentToScreenRect(caretRect)
    val caretLeftPx = screenRect.left
    val caretTopPx = screenRect.top + pageViewport.pageTopContentPx
    val caretBottomPx = screenRect.bottom + pageViewport.pageTopContentPx

    // Step 4 — blink 애니메이션 (KISS 정합 — 단순 alpha 0 ↔ 1, 500ms cycle).
    //   rememberInfiniteTransition 의 alpha 0..1 oscillation. Reverse 로 1 → 0 → 1 자연 toggle.
    val infiniteTransition = rememberInfiniteTransition(label = "CursorLayer.blink")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "CursorLayer.alpha"
    )

    // Step 5 — Compose Canvas + drawLine 으로 1px vertical caret 표시.
    //   strokeWidth = 2f (px) — 일반적인 caret thickness 정합 (Material 3 default).
    //   color = Color.Black (theme 무관 단순 본문 — MaterialTheme.colorScheme.onSurface 등으로 격상 예정).
    Canvas(modifier = modifier.fillMaxSize()) {
        drawLine(
            color = Color.Black.copy(alpha = alpha),
            start = Offset(caretLeftPx, caretTopPx),
            end = Offset(caretLeftPx, caretBottomPx),
            strokeWidth = 2f
        )
    }
}
