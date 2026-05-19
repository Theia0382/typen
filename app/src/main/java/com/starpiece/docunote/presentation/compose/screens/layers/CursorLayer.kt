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
 * Caret (text cursor) Layer Composable (DOCUNOTE-158 Iteration 5 Stage 3 — D_ITER5-7 = A +
 * UDQ_ITER5-3 = A — placeholder 21 줄 → 실 cursor 표시 본문 rewrite).
 *
 * # 책임 (Iteration 5 Stage 3 — caret 표시)
 *
 * [com.starpiece.docunote.presentation.input.InputMode.TextInput] 활성 시
 * [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 의 Box 안 (Canvas 와
 * sibling, [TapToMoveCursorLayer] 와 sibling) 에 placement 되어 다음을 책임진다:
 *
 * 1. **caret 위치 산출** ([LayoutEngine.resolveCaretPosition]) — Stage 2 산출 본문 정합 (Iter 5
 *    Stage 2 default body fallback `null` 정책 + LayoutEngineImpl override 본문). 입력 [cursor]
 *    의 paragraphId / charOffset 을 [com.starpiece.docunote.domain.layout.model.CaretPosition]
 *    (display PageId + Page-local EMU rect + baseline) 으로 매핑.
 * 2. **page-local EMU → content space pixel 변환** — [PageViewport.pageTopContentPx] 누적 +
 *    [PositionCalculator.documentToScreenRect] 위임 (DOCUNOTE-162 Stage 3 — DEF-5 분류 D 정합).
 *    본 Layer 는 [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 의 Box 안
 *    자식 (Canvas / 다른 Layer 와 sibling) 으로 placement 되어 layout-local = content space 가
 *    정합한다 (Stage 1 의 graphicsLayer 합성은 본 Layer 가 EditorCanvas 의 Box 안 자식이지만
 *    안 Canvas 와는 별개의 자식이므로 본 Layer 의 native 좌표는 unzoomed content space — R1 정합).
 *
 *    **DOCUNOTE-162 Stage 3 — DEF-5 분류 D 정합** — 기존 `CoordinateSystem.emuToPixel` 직접 호출
 *    (분류 D 잔재) 폐기 + [PositionCalculator.documentToScreenRect] 위임 (SSoT 단일화). caret 의
 *    left/top/bottom 변환은 `documentToScreenRect(caretRect)` 단일 호출로 산출 ([Rectangle2D]
 *    left/top/bottom 접근 — KISS 처방). 변환식 자체는 동일 (`PositionCalculatorImpl.documentToScreenRect`
 *    내부가 `documentToScreenPixel` × 2 호출 — `CoordinateSystem.emuToPixel` SSoT 통과) — 시각
 *    결과 100% 동일.
 *
 *    **R6 정합** — Iteration 3 산출의 [PageViewport.pageTopContentPx] (cumulative content space
 *    안에서 본 page 의 top Y, px) 가 본 변환의 SSoT 다. 안 Canvas 의 page-by-page translate
 *    (Iteration 3 Stage 1 산출) 와 동일 누적 정책으로 caret 의 Y 좌표가 정확한 page 의 위치에
 *    그려진다.
 *
 *    **본 Layer 의 graphicsLayer 정책** — 본 Layer 는 안 Canvas 와 sibling 으로 EditorCanvas Box
 *    안에 직접 placement 되며, Stage 1 의 [androidx.compose.ui.graphics.graphicsLayer] 는 안
 *    Canvas 에만 적용된다 (UDQ_ITER5-1 = A 정합). 즉 본 Layer 의 좌표 영역은 unzoomed —
 *    Iteration 6+ 에서 visual zoom 합성이 본 Layer 까지 확장되면 graphicsLayer / 좌표 변환 path
 *    가 추가될 예정.
 *
 * 3. **caret 시각 표시** — Compose [Canvas] + [drawLine] 으로 1px wide vertical line 표시.
 *    blink 애니메이션은 [rememberInfiniteTransition] + [animateFloat] alpha (500ms cycle, KISS
 *    정합 — 단순 alpha 0 ↔ 1 toggle).
 * 4. **invalid state 시 표시 0** (UDQ_ITER5-13 = A null fallback 정합) — 다음 케이스에서 caret
 *    표시 0 (return early):
 *    - [resolveCaretPosition] null 반환 (paragraph 미발견 / displayPage 식별 실패 / Stage 2
 *      default body fallback).
 *    - [pageViewports] 안에 caret.pageId 와 일치하는 [PageViewport] 미존재 (caret 이 viewport
 *      외 page 에 위치 — page culling 정합).
 *
 * # KISS 정책 (UDQ_ITER5-3 = A — Stage 3 영역)
 *
 * 본 rewrite 는 **단순 1px vertical line + alpha blink** 의 KISS 본문에 한정된다. 향후 보강
 * 영역 (DOCUNOTE-88 Stage 23 정합 / Iteration 6+):
 * - 빈 paragraph 시각적 피드백 (paragraph height 가 line height 보다 작은 경우 fallback rect)
 * - bidi text caret 방향 표시 (LTR / RTL caret bias)
 * - composing text caret style (한글 IME — Iteration 6 영역)
 *
 * # 도메인 명명 — `CursorLayer`
 *
 * 약식 식별자 (`CL`, `CursorL`) 사용 금지. 기존 placeholder (Stage 1 의 21 줄 placeholder, 폐기된
 * v1 [com.starpiece.docunote.domain.layout.model.DocumentPosition] 의존 + Compose drawBehind
 * cursor blink 의 v1 본문 폐기 — DOCUNOTE-155 정합) 의 본 Layer 책임을 보존하면서 v2 단일 cursor
 * StateFlow + LayoutEngine.resolveCaretPosition 의존으로 본문 격상.
 *
 * @param cursor 현재 [Cursor] (paragraphId / charOffset SSoT 식별자).
 * @param document 현재 [Document] (LayoutEngine 호출의 source — page 식별 / paragraph 검색).
 * @param layoutEngine [LayoutEngine] 인스턴스 (Stage 2 산출 [LayoutEngine.resolveCaretPosition]
 *   호출 — Iter 5 Stage 2 default body fallback `null` 정책 정합).
 * @param pageViewports 현재 가시 영역 안 [PageViewport] list ([com.starpiece.docunote.presentation.rendering.ViewportManager.getPageViewports]
 *   결과). 본 Layer 는 caret 의 displayPage 가 본 list 안에 있을 때만 표시 — viewport 외 caret
 *   은 자연 culling.
 * @param dpi content space pixel ↔ EMU 변환의 dpi (Editor 매체 — `LocalDensity.current.density
 *   * 160f`). EditorCanvas 가 caller 로서 동일 dpi 를 cascading 한다 (RenderMediaContext.dpi 와
 *   SSoT 정합). DOCUNOTE-162 Stage 3 정합 — 본 인자는 `positionCalculator` 도입 후 본 Layer 안
 *   직접 활용 0 (보존된 시그니처 — caller (EditorCanvas) hoist chain 정합 + 후속 Iteration 의
 *   diagnostic / debug 활용 가능성 보존).
 * @param positionCalculator [PositionCalculator] 인스턴스 (DOCUNOTE-162 Stage 3 — DEF-5 분류 D
 *   정합 신규 인자). caret 의 page-local EMU rect 를 content space pixel rect 로 변환할 때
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
    // Step 1 — caret 의 page-local EMU rect 산출 (Stage 2 산출 [LayoutEngine.resolveCaretPosition]).
    //   null 반환 시 (paragraph 미발견 / displayPage 식별 실패 / Stage 2 default body fallback)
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

    // Step 3 — page-local EMU → content space pixel 변환 (R6 정합 — pageTopContentPx 누적).
    //   caret rect 는 page-local EMU 좌표 — page top 의 cumulative content space top Y
    //   (pageTopContentPx) 를 누적하여 content space pixel 좌표 산출.
    //
    //   DOCUNOTE-162 Stage 3 — DEF-5 분류 D 정합 (KISS 처방):
    //     positionCalculator.documentToScreenRect(caretRect) 단일 호출로 caret 의 left/top/bottom
    //     변환을 산출 (Rectangle2D left/top/bottom 접근). 기존 CoordinateSystem.emuToPixel × 3
    //     직접 호출 (분류 D 잔재) 폐기 — SSoT 단일화 + DIP 강화. 변환식 자체는 동일
    //     (PositionCalculatorImpl.documentToScreenRect 내부가 documentToScreenPixel × 2 호출 —
    //     CoordinateSystem.emuToPixel SSoT 통과) — 시각 결과 100% 동일.
    //
    //     pageTopContentPx 누적은 호출자 (본 Layer) 의 책임 보존 — PositionCalculator 의 책임
    //     영역 외 (page 누적 SSoT 는 ViewportManager / PageViewport — Iteration 3 산출).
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
    //   color = Color.Black (theme 무관 단순 본문, Iteration 6+ 영역에서 MaterialTheme.colorScheme.onSurface 등으로 격상 예정).
    Canvas(modifier = modifier.fillMaxSize()) {
        drawLine(
            color = Color.Black.copy(alpha = alpha),
            start = Offset(caretLeftPx, caretTopPx),
            end = Offset(caretLeftPx, caretBottomPx),
            strokeWidth = 2f
        )
    }
}
