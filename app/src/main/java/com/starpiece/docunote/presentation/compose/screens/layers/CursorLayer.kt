package com.starpiece.docunote.presentation.compose.screens.layers

import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.common.logging.identityHex
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.presentation.rendering.PageViewport
import kotlinx.coroutines.delay

/**
 * caret blink 의 반주기(ms) — 1000ms 주기(플랫폼 표준 하드 점멸)의 절반.
 */
private const val CARET_BLINK_HALF_PERIOD_MS = 500L

/**
 * Caret (text cursor) Layer Composable.
 *
 * # 책임 (caret 표시)
 *
 * [com.starpiece.docunote.presentation.input.InputMode.TextInput] 활성 시
 * [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 의 content-anchored
 * sub-Box(`EditorCanvasTestTags.CONTENT_ANCHOR`) 안 자식(다른 시각 Layer 와 sibling)으로
 * placement 되어 다음을 책임진다:
 *
 * 1. **caret 위치 산출** ([LayoutEngine.resolveCaretPosition]) — default body fallback `null`
 *    정책 + LayoutEngineImpl override 본문. 입력 [cursor] 의 paragraphId / charOffset 을
 *    [com.starpiece.docunote.domain.layout.model.CaretPosition]
 *    (display PageId + Page-local EMU rect + baseline) 으로 매핑.
 * 2. **page-local EMU → content space pixel 변환** — [PageViewport.pageTopContentPx] 누적 +
 *    [PositionCalculator.documentToScreenRect] 위임.
 *    본 Layer 는 sub-Box 의 자식으로 placement 되어 layout-local = content space 가 정합한다.
 *
 *    좌표 변환은 [PositionCalculator.documentToScreenRect] 에 위임한다 (SSoT 단일화). caret 의
 *    left/top/bottom 변환은 `documentToScreenRect(caretRect)` 단일 호출로 산출한다 ([RectPx]
 *    left/top/bottom 접근). 내부적으로 `PositionCalculatorImpl.documentToScreenRect` 가
 *    `documentToScreenPixel` × 2 호출로 `CoordinateSystem.emuToPixel` SSoT 를 통과한다.
 *
 *    [PageViewport.pageTopContentPx] (cumulative content space 안에서 본 page 의 top Y, px) 가
 *    본 변환의 SSoT 다. 안 Canvas 의 page-by-page translate 와 동일 누적 정책으로 caret 의
 *    Y 좌표가 정확한 page 의 위치에 그려진다.
 *
 *    **graphicsLayer 정책** — sub-Box 는 EditorCanvas 의 graphicsLayer(zoom + pan) 가 적용된 inner
 *    Box 의 자식이다 (안 Canvas 와 sibling). 본 Layer 는 그 sub-Box 의 자식이므로 zoom 합성 영역
 *    **안**에 위치한다 — pinch zoom / pan 시 caret 도 page 를 따라간다(graphicsLayer transform
 *    이 이미 적용된 좌표계).
 *
 * 3. **caret 시각 표시** — Compose [Canvas] + [drawLine] 으로 2px wide vertical line 표시
 *    (`strokeWidth = 2f` — Material 3 caret thickness 정합).
 *    blink 는 [LaunchedEffect] + `delay` 루프의 이산 토글이다(1000ms 주기 = 500ms 반주기, 플랫폼
 *    표준 하드 점멸 — solid ↔ 미표시 boolean toggle, alpha 보간 없음).
 *
 *    **blink 구동자 수명** — 구동자([LaunchedEffect])는 위 4 의 두 early-return **뒤** 슬롯에
 *    배치된다. 즉 caret 이 비가시인 상태(resolveCaretPosition null / viewport 밖 page)에서는
 *    구동자가 아예 생성되지 않고, 이미 구동 중이던 caret 이 viewport 를 벗어나면 해당 슬롯이
 *    composition 에서 이탈하며 코루틴이 자동 취소된다 — 슬롯 배치 위치가 곧 구동자 수명 규약이다.
 *
 *    **테스트 거동** — 가상시간을 전진시키지 않는 테스트(호스팅 후 `waitForIdle` 만 수행)에서는
 *    `delay` 가 재개되지 않아 caret 이 초기값 `true`(solid)로 동결된다. 이 전제(가상시간 전진 시
 *    delay 루프가 결정론적으로 구동됨)는 `BlinkIdiomVirtualTimeProbeTest` 가 상시 가드한다.
 * 4. **invalid state 시 표시 0** (null fallback) — 다음 케이스에서 caret
 *    표시 0 (return early):
 *    - [resolveCaretPosition] null 반환 (paragraph 미발견 / displayPage 식별 실패 /
 *      default body fallback).
 *    - [pageViewports] 안에 caret.pageId 와 일치하는 [PageViewport] 미존재 (caret 이 viewport
 *      외 page 에 위치 — page culling).
 *
 * # KISS 정책
 *
 * 본 Layer 는 **단순 2px vertical line + 이산 blink 토글** 에 한정된다. 다음은 현재 미지원이다:
 * - 빈 paragraph 시각적 피드백 (paragraph height 가 line height 보다 작은 경우 fallback rect)
 * - bidi text caret 방향 표시 (LTR / RTL caret bias)
 * - composing text caret style (한글 IME)
 *
 * # draw 무효화 격리 계약
 *
 * caret [Canvas] 는 자체 draw 무효화 격리 layer 를 보유하지 않는다 — blink 토글의 draw 무효화는
 * 공유 transform layer([EditorCanvas] inner Box 의 `graphicsLayer`, zoom + pan)로 버블하며,
 * 이산 토글 관용구(반주기당 1회, 초당 2회 — ADR-0027(caret 점멸의 이산 토글 구동))로 무효화
 * 빈도가 한정된다. 이 버블이 곧 caret 표시의 재기록 경로다 — caret Canvas 에 격리 layer 를
 * 부여하면 표시 내용이 마지막 record 로 latch 되어 viewport 전이(가시 영역 이탈 후 복귀) 후
 * 미표시 계열 회귀가 발생하므로 격리를 재부여하지 않는다(ADR-0028(caret 무효화 격리 철회 —
 * 격리는 소비측 단독 배치)). 본문(main 렌더 Canvas) 의 재기록 차단은 그 Canvas 자신의 격리 layer
 * ([com.starpiece.docunote.presentation.compose.util.drawInvalidationIsolation]) 소관이다.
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
    // Step 1 — caret 의 page-local EMU rect 산출 ([LayoutEngine.resolveCaretPosition]).
    //   null 반환 시 (paragraph 미발견 / displayPage 식별 실패 / default body fallback)
    //   caret 표시 0. `.also` 블록은 caret 렌더 채록 — cursor / 착지 page / 질의에 쓰인
    //   [layoutEngine] identity 를 남겨, 재생성으로 편집 엔진과 렌더 엔진의 세대가
    //   갈렸는지를 로그로 구분한다(remember 재평가 시 1회 — 프레임당 아님).
    val caretPosition = remember(cursor, document, layoutEngine) {
        layoutEngine.resolveCaretPosition(
            document = document,
            paragraphId = cursor.paragraphId,
            charOffset = cursor.charOffset
        ).also {
            if (BuildConfig.DEBUG) {
                Log.d(
                    "CursorLayer",
                    "caret cursor=(p=${cursor.paragraphId.raw.take(8)},off=${cursor.charOffset}) " +
                        "page=${it?.pageId?.raw?.take(8)} engine=${identityHex(layoutEngine)}"
                )
            }
        }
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
    //     변환을 산출 (RectPx left/top/bottom 접근). SSoT 단일화 + DIP 강화. 내부적으로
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

    // Step 4 — blink 구동 (이산 토글 — 플랫폼 표준 하드 점멸, 1000ms 주기 = 500ms 반주기).
    //   cursor 변경(타이핑·이동) 시 LaunchedEffect 취소·재기동이 곧 "즉시 solid 후 재점멸" 리셋이다.
    //   delay 루프는 vsync 프레임 콜백을 소비하지 않는다 — 유휴 프레임 콜백 0.
    var caretVisible by remember { mutableStateOf(true) }
    LaunchedEffect(cursor) {
        caretVisible = true
        while (true) {
            delay(CARET_BLINK_HALF_PERIOD_MS)
            caretVisible = !caretVisible
        }
    }

    // Step 5 — Compose Canvas + drawLine 으로 2px vertical caret 표시.
    //   caretVisible 은 draw 람다 안에서만 read — 무효화가 draw-only 로 국한된다(composition
    //   재실행 유발 0). strokeWidth = 2f (px) — 일반적인 caret thickness 정합 (Material 3 default).
    //   color = Color.Black (theme 무관 단순 본문 — MaterialTheme.colorScheme.onSurface 등으로 격상 예정).
    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag(CursorLayerTestTags.CARET_CANVAS)
    ) {
        if (!caretVisible) return@Canvas
        drawLine(
            color = Color.Black,
            start = Offset(caretLeftPx, caretTopPx),
            end = Offset(caretLeftPx, caretBottomPx),
            strokeWidth = 2f
        )
    }
}

/**
 * [CursorLayer] 내부 노드의 테스트 가시성 태그 — 테스트가 실제 렌더 노드를 단언하기 위한
 * 식별자다. 프로덕션 동작/레이아웃에 영향을 주지 않는다 ([androidx.compose.ui.platform.testTag]
 * 는 semantics 메타데이터만 부여).
 *
 * 태그 소유자를 modifier 소유자(본 파일)와 일치시킨다 (SRP) — [EditorCanvasTestTags] 확장은
 * 채택하지 않는다.
 */
object CursorLayerTestTags {
    /**
     * caret 표시 [Canvas] 태그 — draw 무효화 격리 원소의 부재를 단언하는 구조 가드와
     * blink·viewport 전이 가드가 공유 소비하는 노드 식별자다.
     */
    const val CARET_CANVAS: String = "cursor_layer_caret_canvas"
}
