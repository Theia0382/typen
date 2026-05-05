package com.starpiece.docunote.presentation.compose.screens.layers

import android.util.Log
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.HandwritingViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.presentation.rendering.PageLocalHit
import com.starpiece.docunote.presentation.rendering.ViewportManager

private const val TAG = "InkInputLayer"

/**
 * 손글씨 입력 Layer Composable (DOCUNOTE-158 Iteration 4 Stage 3 — D_ITER4-4 = C +
 * D_ITER4-6 = B + UDQ_ITER4-2 = A + UDQ_ITER4-3 = A + UDQ_ITER4-4 = B + UDQ_ITER4-6 = A;
 * Iteration 5 Stage 5 — D_ITER5-3 = A silent failure 로깅 보강;
 * Iteration 6 Stage 4 — D_ITER6-3 = A + D_ITER6-9 = A always-on mount + PointerType +
 * fingerAsPenEnabled 결합 routing;
 * Iteration 7 Stage 3 — D_ITER7-2 = B-1 + UDQ_ITER7-2 = A awaitFirstDown Initial pass +
 * immediate consume — verticalScroll 흡수 회피 (F2 + F7 P0 회귀 복구) [폐기];
 * Iteration 8 Stage 2 — D_ITER8-2 = A + UDQ_ITER8-4 = A awaitFirstDown default Main pass
 * 원복 + firstDown.consume() defensive guard 보존 — Stage 1 의 verticalScroll 폐기 후 경쟁
 * path 0 → Pre-144 정합 회복).
 *
 * # DOCUNOTE-158 Iteration 6 Stage 4 — always-on mount + PointerType + fingerAsPenEnabled
 *   결합 routing (D_ITER6-3 = A + D_ITER6-9 = A + UDQ_ITER6-7 = A + UDQ_ITER6-8 = A)
 *
 * 본 Stage 4 영역에서 본 Layer 의 mount 위치가 [com.starpiece.docunote.presentation.compose.screens.EditorCanvas]
 * 의 `when (inputMode)` 분기 안 `is InputMode.HandwritingInput` branch → **Box sibling
 * always-on (when 분기 외부)** 으로 이동하였다 (UDQ_ITER6-8 = A 정합). 기존의 InputMode 기반
 * 진입 분기는 폐기되고, 본 Layer 의 awaitEachGesture body 안에서 [PointerType] +
 * [fingerAsPenEnabled] 결합으로 routing 결정한다 (D_ITER6-9 = A 정합).
 *
 * ## Product Semantics (Reworked Investigation 정합)
 *
 * | 입력 | InputMode | fingerAsPenEnabled | 처리 |
 * |------|:---------:|:------------------:|------|
 * | [PointerType.Stylus] / [PointerType.Eraser] | 무관 | 무관 | **항상 본 Layer 처리** |
 * | [PointerType.Touch] + Switch ON | 무관 | true | 본 Layer 처리 (Finger as Pen fallback) |
 * | [PointerType.Touch] + Switch OFF + InputMode.TextInput | TextInput | false | **skip** (consume 0 → 부모 path 위임) |
 *
 * skip 동작은 awaitFirstDown 의 consume 미수행 + return@awaitEachGesture 로 구현된다.
 * 부모 [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 의 multi-touch only
 * `awaitEachGesture` path (Iteration 4 Stage 1 산출) + sibling [com.starpiece.docunote.presentation.compose.screens.layers.TapToMoveCursorLayer]
 * (Iteration 5 Stage 3 산출) 가 자연 dispatch 받는다.
 *
 * ## pointerInput key — fingerAsPenEnabled
 *
 * `pointerInput(fingerAsPenEnabled)` key 를 명시 — Switch toggle 시 awaitEachGesture 가 cancel
 * + 재진입한다. 진행 중 stroke 가 있는 경우 [HandwritingViewModel.cancelLiveStroke] 가 호출되지
 * 않으나, `pointerInput` 의 key 변경은 coroutine cancel 만 수행 (HandwritingViewModel 의
 * liveStrokePoints state 는 다음 Switch toggle 또는 다음 stroke 의 startLiveStroke 시점에 자연
 * reset). KISS 정합 — Switch toggle 빈도 낮음 + 진행 중 stroke 의 cancel 처리는 v0.x scope 외.
 *
 * # 책임 (Iteration 4 Stage 3 — 손글씨 결선; Iteration 5 Stage 5 — silent failure 로깅 보강;
 *   Iteration 6 Stage 4 — always-on + PointerType routing)
 *
 * [InputMode][com.starpiece.docunote.presentation.input.InputMode.HandwritingInput] 활성 시
 * [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 의 Box 안 (Canvas 와
 * sibling) 에 placement 되어 다음을 책임진다:
 *
 * 1. **1-finger pointer event 추적** (`awaitEachGesture` + `awaitFirstDown`) — 사용자 stylus /
 *    finger 의 down → drag → up sequence 를 추적하여 [HandwritingViewModel.startLiveStroke] /
 *    [HandwritingViewModel.continueLiveStroke] / [HandwritingViewModel.endLiveStroke] 를
 *    dispatch.
 * 2. **content-pixel → page-local EMU 변환** ([ViewportManager.contentPixelToPageLocalEMU]) —
 *    UDQ_ITER4-3 = A 정합 (SSoT — ViewportManager 단일 위치). 본 Layer 는 좌표 변환 로직을
 *    직접 보유하지 않고 ViewportManager 에 위임한다.
 * 3. **target page 결정** (D_ITER4-6 = B + UDQ_ITER4-6 = A 정합) — endLiveStroke 의 targetPageId
 *    는 [Cursor.pageId] 를 우선 사용. cursor.pageId 가 [Document.pages] 안에 존재하지 않는
 *    경우 (defensive) 첫 [PermanentPage] 를 fallback 으로 사용 (UDQ_ITER4-6 = A).
 * 4. **1-finger / 2-finger 분기** (R4 정합) — 1-finger 입력은 본 Layer 가 consume 하여 EditorCanvas
 *    의 [androidx.compose.foundation.verticalScroll] 자연 차단 (HandwritingInput 모드에서는
 *    사용자가 그리기를 의도). 2-finger 진입 시점에 live stroke 를 cancel + 본 Layer 는 추가
 *    consume 0 → EditorCanvas 의 multi-touch only `awaitEachGesture` path (Stage 1 산출) 가
 *    pinch zoom + pan 흡수 (Z-order 상 부모이므로 동시 dispatch 됨).
 * 5. **PenConfig default 고정** (UDQ_ITER4-4 = B 정합 — KISS + YAGNI) — 본 Stage 3 영역에서는
 *    [PenConfig.default] (PEN / 검정 / 2.0pt) 만 사용. Toolbar 의 onPenConfigChanged 결선
 *    (UDQ_ITER4-7 = B Iteration 5+) 에서 [HandwritingViewModel] 의 penConfig StateFlow 가
 *    도입되면 본 Layer 의 인자로 격상될 예정.
 *
 * # R4 — pointer consume 정합 (1-finger / 2-finger 분기)
 *
 * Compose 의 `pointerInput` modifier 는 Z-order 상 부모 ↔ 자식 양쪽이 awaitEachGesture 안에서
 * 동시 dispatch 된다 — 자식 (본 Layer) 이 1-finger drag 을 consume 하면 부모의
 * `awaitFirstDown(requireUnconsumed = false)` 는 여전히 down 을 받을 수 있으나, 부모의 후속
 * `awaitPointerEvent(PointerEventPass.Main)` 는 consume 된 change 의 position 을 그대로
 * 받는다. 부모는 `pressedCount >= 2` 분기 (Touch 만 1-finger panning 결선) + Stylus / Eraser
 * 의 outer Box 미consume path 에서만 분기하므로 1-finger consume 충돌 없음 (Iteration 8
 * Stage 1 산출 정합).
 *
 * 2-finger 진입 시점 (`event.changes.size > 1` 또는 `pressedCount >= 2`) 에 본 Layer 는:
 *
 * 1. 진행 중 live stroke 를 [HandwritingViewModel.cancelLiveStroke] 로 cancel.
 * 2. 본 gesture 를 종료 (`return@awaitEachGesture`) — 추가 consume 0.
 * 3. 부모 EditorCanvas 의 multi-touch only path 가 pinch zoom + pan 을 자연 흡수 (consume yes).
 *
 * # Iteration 8 Stage 2 — awaitFirstDown default Main pass 원복 + firstDown.consume()
 *   defensive guard 보존 (D_ITER8-2 = A + UDQ_ITER8-4 = A — Pre-144 정합 회복)
 *
 * ## Compose Foundation pointer dispatch ordering (Compose Foundation 1.7.x — BOM 2024.09.03)
 *
 * Compose 의 PointerInputChange 는 `Initial → Main → Final` 3-pass 로 dispatch 된다:
 *
 * | Pass | 방향 | 용도 |
 * |------|------|------|
 * | [PointerEventPass.Initial] | parent → child (top-down) | 부모가 먼저 흡수 (e.g., scroll 부모) |
 * | [PointerEventPass.Main] | child → parent (bottom-up) | 자식이 먼저 흡수 (default) |
 * | [PointerEventPass.Final] | parent → child (top-down) | 처리 완료 알림 |
 *
 * ## Iteration 7 Stage 3 의 Initial pass 결선 폐기 (Stage 2 본 영역 — D_ITER8-2 = A)
 *
 * Iteration 7 Stage 3 은 부모 EditorCanvas 의 `Modifier.verticalScroll` 의 자체 pointerInput
 * 이 default Main pass 에서 1-finger drag 을 흡수하는 path (F2 + F7 P0 회귀의 root cause)
 * 를 회피하기 위해 본 Layer 의 awaitFirstDown 을 `pass = PointerEventPass.Initial` 로
 * 결선했다.
 *
 * Iteration 8 Stage 1 영역에서 [androidx.compose.foundation.verticalScroll] 가 폐기되고
 * page scroll = TransformState.offsetY 단일 path 로 결선됨에 따라, 부모 path 의 1-finger
 * drag 흡수 경쟁이 사라졌다 — outer Box 의 awaitEachGesture body 안 PointerType 분기
 * (Iteration 8 Stage 1 산출) 가 Stylus / Eraser 의 outer Box 단계 consume 을 0 으로 보존
 * 하고 InkInputLayer 에 위임. 본 Stage 2 영역에서 Initial pass 결선이 폐기되고 default
 * Main pass 로 원복된다 (Pre-144 정합 회복).
 *
 * ## firstDown.consume() defensive guard 보존 (UDQ_ITER8-4 = A)
 *
 * shouldHandle = true 시점의 `firstDown.consume()` 즉시 호출 path 는 본 Stage 2 영역에서
 * **보존**된다 (UDQ_ITER8-4 = A). 의도:
 *
 * 1. **defensive guard** — Stage 1 의 outer Box PointerType 분기 (Stylus / Eraser → consume
 *    0 → InkInputLayer 위임) 와 결선 정합 보장. 본 Layer 가 Stylus / Eraser / Touch+
 *    fingerAsPenEnabled 입력을 routing 결정한 시점에 명시적 consume 으로 outer Box / sibling
 *    Layer (TapToMoveCursorLayer) 에 race condition 미발생.
 * 2. **후속 Layer 추가 시 안정성** — 본 Layer 위 / 아래에 추가 pointerInput modifier 가 부착
 *    될 경우 (e.g., DrawTab 외 후속 Layer), 본 consume 이 명시적 routing 보호 역할 수행.
 *
 * ## 후속 PointerInputChange 의 처리 (R3 정합 — KISS)
 *
 * Stage 2 영역에서는 awaitFirstDown 의 pass 결선만 변경된다 — first down 의 Main pass
 * 진입 + (UDQ_ITER8-4 = A 정합) consume 호출 후, 후속 drag / up 의 `awaitPointerEvent` 는
 * default **Main pass** 를 그대로 사용한다 (Iteration 4 Stage 3 / Iteration 5 Stage 5 /
 * Iteration 6 Stage 4 산출 보존).
 *
 * ## sibling TapToMoveCursorLayer 와의 dispatch 정합 (R4 정합)
 *
 * Iteration 7 Stage 2 산출의 [com.starpiece.docunote.presentation.compose.screens.layers.TapToMoveCursorLayer]
 * 는 default Main pass 의 awaitFirstDown 사용 — Stylus / Eraser 진입 시 firstDown.type 분기
 * 에서 skip (consume 0). Touch 진입 시:
 *
 * | Touch + fingerAsPenEnabled | 본 Layer (Stage 2) | TapToMoveCursorLayer (Iter 7 Stage 2) |
 * |---|---|---|
 * | true | Main pass 에서 awaitFirstDown(requireUnconsumed=false) 흡수 + consume | Main pass 의 awaitFirstDown(requireUnconsumed=false) 가 down 흡수 |
 * | false | shouldHandle=false → skip (consume 0) | Main pass 에서 진입 (cursor placement) |
 *
 * Touch + fingerAsPenEnabled=true 의 경우 두 Layer 가 동시 dispatch 되는 것은 v0.x 의 의도된
 * trade-off (Finger as Pen fallback 시점에 cursor placement 도 동시 발생). v0.x scope 외의
 * 추가 정밀화는 후속 Stage / Iteration 영역.
 *
 * # R3 — content-pixel → page-local EMU 변환 (UDQ_ITER4-3 = A SSoT 정합)
 *
 * Compose pointer event 의 `change.position` 은 본 Layer 의 layout-local 좌표 (px). 본 Layer
 * 는 EditorCanvas 의 Box 안 [androidx.compose.foundation.verticalScroll] 의 자식 (Canvas 와
 * sibling) 으로 placement 되며, layout-local = content space 가 정합한다 (verticalScroll 의
 * scroll offset 은 자식 layout 좌표에 자연 흡수). [TransformState] 의 visual scale 합성은
 * Stage 1 에서 미적용 (Modifier.graphicsLayer 미사용) 이므로 좌표 변환 path 도 미반영 —
 * 본 변환은 `ViewportManager.contentPixelToPageLocalEMU` 단일 위치에 위임된다 (UDQ_ITER4-3 = A
 * SSoT).
 *
 * # 도메인 명명 — `InkInputLayer`
 *
 * 약식 식별자 (`IL`, `InkLayer`) 사용 금지. 기존 sibling [com.starpiece.docunote.presentation.compose.editor.layers.InkLayer]
 * (Stage 14 의 렌더링 전용 Layer) 와 책임 명확히 분리:
 *
 * - **InkInputLayer (본 Composable, Stage 3 신설)**: 손글씨 *입력* (pointer event 추적 + AddOverlay
 *   dispatch).
 * - **InkLayer (기존, package `presentation.compose.editor.layers`)**: 손글씨 *렌더링* (live preview
 *   path + eraser cursor draw).
 *
 * Stage 3 영역에서는 InkInputLayer 의 *입력 본문* 만 신설되었으며, Iteration 5 Stage 5 에서는
 * sibling Layer [com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer]
 * 가 신규 작성되어 [HandwritingViewModel.liveStrokePoints] StateFlow → 화면 path 출력의 시각화
 * 본문이 결선되었다 (UDQ_ITER5-6 = A — SRP 분리, 입력 / 시각화).
 *
 * # Iteration 5 Stage 5 — silent failure 로깅 보강 (D_ITER5-3 = A)
 *
 * UDQ_ITER4-6 = A 의 fallback 진입 (cursor.pageId 가 [Document.pages] 에 미존재하여 첫
 * [PermanentPage] 가 fallback 으로 선택되는 경로) 은 기존 본문에서 silent 였으나, Iteration 5
 * Stage 5 에서 [Log.w] 로 명시 보고된다 — Investigation §2.3 (silent fallback 가시성 결여) 정합.
 * 본 fallback 의 진입은 v0.x 의 invariant 위반 (cursor.pageId 동기화 실패) 의 신호이므로 디버깅
 * 진단성 정합 차원에서 명시 로깅이 필수.
 *
 * # placement 정합 (R5)
 *
 * 본 Composable 은 [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 의 Box
 * 안 `when (inputMode)` 분기 안 `is InputMode.HandwritingInput` branch 에서 호출된다 — Box 의
 * Canvas 자식 다음 위치 (Z-order 상 Canvas 위 overlay). 본 Layer 의 size 는 `Modifier.fillMaxSize`
 * 로 Box 의 자식 layout (= cumulative content height) 전체를 차지하도록 한다 — 사용자가 어느
 * page 위에서든 stylus 입력 가능.
 *
 * @param document 현재 [Document] (target page 결정 + cumulative content 좌표 변환의 source).
 *   본 인자는 [Cursor.pageId] resolution 의 immutable snapshot — Composable recomposition 시
 *   최신 인스턴스가 자동 흡수됨.
 * @param cursor 현재 [Cursor] (D_ITER4-6 = B 정합 — endLiveStroke targetPageId 는 cursor.pageId).
 * @param handwritingViewModel [HandwritingViewModel] 인스턴스 (Stage 3 의 DI 등록 + EditorScreen
 *   의 koinViewModel 결선 결과). 본 Layer 는 [HandwritingViewModel.startLiveStroke] /
 *   [HandwritingViewModel.continueLiveStroke] / [HandwritingViewModel.endLiveStroke] /
 *   [HandwritingViewModel.cancelLiveStroke] 4 메서드를 dispatch.
 * @param editorViewModel [EditorViewModel] 인스턴스 — Stage 3 영역에서는 직접 호출 0 (본 Layer
 *   는 HandwritingViewModel 만 의존). Stage 4+ 의 cursor StateFlow 직접 구독 / 추가 dispatch
 *   진입점 자리로 시그니처에 보존.
 * @param viewportManager [ViewportManager] 인스턴스 (UDQ_ITER4-3 = A 정합 — content-pixel →
 *   page-local EMU 변환의 SSoT 단일 위치).
 * @param dpi content space pixel ↔ EMU 변환의 dpi (Editor 매체 — `LocalDensity.current.density
 *   * 160f`). EditorCanvas 가 caller 로서 동일 dpi 를 cascading 한다 (RenderMediaContext.dpi 와
 *   SSoT 정합).
 * @param fingerAsPenEnabled DrawTab Section 0 Switch 의 toggle state (DOCUNOTE-158 Iteration
 *   6 Stage 4 — D_ITER6-3 = A + D_ITER6-9 = A + UDQ_ITER6-7 = A 정합). [PointerType.Touch] 입력
 *   처리 여부를 결정한다 — `true` 시 Touch 도 본 Layer 에서 stroke 시작 (Finger as Pen fallback),
 *   `false` 시 Touch 는 skip (consume 0 → 부모 [com.starpiece.docunote.presentation.compose.screens.EditorCanvas]
 *   awaitEachGesture path / sibling [com.starpiece.docunote.presentation.compose.screens.layers.TapToMoveCursorLayer]
 *   에 위임). [PointerType.Stylus] / [PointerType.Eraser] 는 본 인자 무관 항상 처리.
 *   [com.starpiece.docunote.presentation.compose.editor.EditorScreen] 의 rememberSaveable state
 *   가 SSoT — DrawTab 의 Section 0 Switch 가 toggle 시 본 인자가 갱신된다.
 * @param penConfig 현재 [PenConfig] (DOCUNOTE-158 Iteration 7 Stage 4 — D_ITER7-3 = A +
 *   UDQ_ITER7-5 = A 정합 — F8 P1 회귀 복구). 본 Layer 의 [HandwritingViewModel.startLiveStroke]
 *   / [HandwritingViewModel.endLiveStroke] dispatch 시 사용되는 PEN type / color / baseWidth
 *   의 source. Iteration 4 Stage 3 의 `val penConfig = remember { PenConfig.default() }` 본문
 *   default 고정 path 는 본 Stage 4 영역에서 폐기되었다 — 호출자 EditorCanvas 가 본 인자를
 *   [com.starpiece.docunote.presentation.compose.editor.EditorScreen] 의 rememberSaveable
 *   state (SSoT) 와 결선하여 cascading. DrawTab Section 1~4 의 PenType / 색상 / baseWidth
 *   toggle 시 본 인자가 recomposition 통해 갱신된다.
 * @param modifier Compose [Modifier] (호출자 EditorCanvas 가 [Modifier.fillMaxSize] 등으로 layout
 *   결정).
 *
 * @see HandwritingViewModel
 * @see ViewportManager.contentPixelToPageLocalEMU
 * @see PageLocalHit
 * @see InkPreviewLayer
 * @see com.starpiece.docunote.presentation.compose.screens.EditorCanvas
 */
@Composable
fun InkInputLayer(
    document: Document,
    cursor: Cursor,
    handwritingViewModel: HandwritingViewModel,
    editorViewModel: EditorViewModel,
    viewportManager: ViewportManager,
    dpi: Float,
    fingerAsPenEnabled: Boolean,
    penConfig: PenConfig,
    modifier: Modifier = Modifier
) {
    // editorViewModel 시그니처 보존 — Stage 4+ 의 cursor StateFlow 직접 구독 / 추가 dispatch
    // 진입점 자리 (Stage 3 영역에서는 직접 호출 0). UnusedParameter warning 회피.
    @Suppress("UNUSED_EXPRESSION")
    editorViewModel

    // ============================================================================
    // DOCUNOTE-158 Iteration 7 Stage 4 — penConfig 인자 결선 (D_ITER7-3 = A + UDQ_ITER7-5 = A
    //   정합 — F8 P1 회귀 복구).
    //
    // ## 변경 — default 고정 path 폐기
    //
    // 기존 (Iteration 4 Stage 3 산출):
    //   `val penConfig = remember { PenConfig.default() }`
    // 본 Stage 4 영역에서 함수 인자 [penConfig] 로 격상 (UDQ_ITER4-4 = B 정합 → UDQ_ITER7-5 = A
    // 정합 갱신). EditorScreen 의 rememberSaveable<PenConfig> state (SSoT) 가 EditorCanvas →
    // 본 Layer 의 인자 path 를 통해 cascading. DrawTab Section 1~4 의 PenType / 색상 / baseWidth
    // toggle 시 본 인자가 recomposition 통해 갱신.
    //
    // ## startLiveStroke / endLiveStroke 의 PenConfig 활용 path 보존
    //
    // 본 Layer 의 awaitEachGesture body 안 [HandwritingViewModel.startLiveStroke] /
    // [HandwritingViewModel.endLiveStroke] 호출의 PenConfig 인자 (penConfig.penType /
    // penConfig.color / penConfig.baseWidth) path 는 변경 0 — Stage 4 영역의 변경은 penConfig
    // 의 source 만 (default 고정 → 인자 결선).
    //
    // ## R1 정합 — pointerInput key 보존 (fingerAsPenEnabled 단독)
    //
    // 본 Layer 의 awaitEachGesture body 의 pointerInput key 는 [fingerAsPenEnabled] 단독 (Iter 6
    // Stage 4 산출 보존). penConfig 변경 시 awaitEachGesture cancel 0 → 진행 중 stroke 의
    // mid-stroke cancel 회피. penConfig 변경은 다음 stroke 의 startLiveStroke / endLiveStroke
    // 시점에 자연 흡수 (recomposition 으로 본문의 penConfig 인자 capture 갱신).
    // ============================================================================

    // 본 Layer 는 placement 만 담당 (size = fillMaxSize from caller). 자체 paint 는 0 —
    // live preview rendering 은 후속 Stage / Iteration 영역에서 별도 Layer 로 결선.
    //
    // DOCUNOTE-158 Iteration 6 Stage 4 — pointerInput key = fingerAsPenEnabled (D_ITER6-9 = A).
    //   Switch toggle 시 awaitEachGesture coroutine 이 cancel + 재진입한다 — 새 Switch 상태가
    //   본 awaitEachGesture body 안 PointerType branching 분기에 즉시 반영. KISS 정합 —
    //   진행 중 stroke 의 cancel 처리는 v0.x scope 외 (Switch toggle 빈도 낮음, R3 정합).
    Layout(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(fingerAsPenEnabled) {
                // R4 정합 — 1-finger consume / 2-finger 미consume (부모 EditorCanvas 의
                // multi-touch only path 위임).
                awaitEachGesture {
                    // ============================================================================
                    // DOCUNOTE-158 Iteration 8 Stage 2 — awaitFirstDown default Main pass 원복
                    //   (D_ITER8-2 = A — Pre-144 정합 회복).
                    //
                    // ## Iteration 7 Stage 3 의 Initial pass 결선 폐기 (Stage 2 본 영역)
                    // Iteration 7 Stage 3 은 부모 EditorCanvas 의 `Modifier.verticalScroll` 의 자체
                    // pointerInput 이 default Main pass 에서 1-finger drag 을 흡수하는 path (F2 + F7
                    // P0 회귀의 root cause) 를 회피하기 위해 awaitFirstDown 을 `pass =
                    // PointerEventPass.Initial` 로 결선했다.
                    //
                    // Iteration 8 Stage 1 영역에서 verticalScroll 가 폐기되고 page scroll =
                    // TransformState.offsetY 단일 path 로 결선됨에 따라, 부모 path 의 1-finger drag
                    // 흡수 경쟁이 사라졌다 — outer Box 의 awaitEachGesture body 안 PointerType 분기
                    // (Iter 8 Stage 1 산출) 가 Stylus / Eraser 의 outer Box 단계 consume 을 0 으로
                    // 보존하고 본 Layer 에 위임. 본 Stage 2 영역에서 Initial pass 결선이 폐기되고
                    // default Main pass 로 원복된다.
                    //
                    // ## awaitFirstDown signature (R1 정합)
                    // Compose Foundation 1.7.x (BOM 2024.09.03) 의 awaitFirstDown 시그니처:
                    //   awaitFirstDown(requireUnconsumed: Boolean = true,
                    //                  pass: PointerEventPass = PointerEventPass.Main)
                    // 본 Stage 2 영역에서 `pass` 인자 명시 폐기 → default Main pass 사용. 후속
                    // awaitPointerEvent(PointerEventPass.Main) (drag / up loop) 의 결선은 Main pass
                    // 명시 보존 (Iteration 4 Stage 3 산출 정합 — `import PointerEventPass` 사용 path).
                    // ============================================================================
                    // 1) 첫 down — 1-finger pointer 만 처리. default Main pass 사용 (Stage 1 의
                    //    verticalScroll 폐기 후 경쟁 path 0 → Pre-144 정합 회복).
                    val firstDown = awaitFirstDown(requireUnconsumed = false)

                    // ============================================================================
                    // DOCUNOTE-158 Iteration 6 Stage 4 — PointerType + fingerAsPenEnabled 결합
                    //   routing 분기 (D_ITER6-3 = A + D_ITER6-9 = A + UDQ_ITER6-7 = A 정합).
                    //
                    // ## Product Semantics
                    // | 입력 | 처리 |
                    // |------|------|
                    // | PointerType.Stylus / Eraser | 항상 처리 (true) |
                    // | PointerType.Touch + fingerAsPenEnabled = true | 처리 (true) |
                    // | PointerType.Touch + fingerAsPenEnabled = false | skip (false) |
                    // | PointerType.Mouse / Unknown / 등 | skip (false) |
                    //
                    // ## skip 동작 (Iteration 8 Stage 2 갱신)
                    // skip 분기는 firstDown.consume() 미수행 + `return@awaitEachGesture` 로 구현.
                    // 부모 EditorCanvas 의 awaitEachGesture path (Iter 8 Stage 1 산출 — 1-finger
                    // Touch drag → TransformState.offsetY + multi-touch only pinch zoom + pan) +
                    // sibling TapToMoveCursorLayer (Iter 5 Stage 3 / Iter 7 Stage 2) 가 자연 dispatch
                    // 받는다 (consume 0 → 후속 Layer 의 awaitFirstDown(requireUnconsumed = false)
                    // 가 down 흡수). default Main pass 사용 — Stage 1 의 verticalScroll 폐기 후 부모
                    // path 의 1-finger drag 흡수 경쟁 0 (Pre-144 정합 회복).
                    //
                    // ## R2 정합 (Planning §3) — PointerType.Eraser
                    // Compose Foundation 의 PointerType API 는 Stylus / Eraser / Touch / Mouse /
                    // Unknown 5 enum 을 지원 (Iteration 1 부터의 GestureContext / GestureEvent /
                    // GestureState 정합). PointerType.Eraser 는 stylus 의 뒷면 (eraser end) 을
                    // 의미 — 본 분기에서 Stylus 와 동일하게 항상 처리. Eraser 의 actual erase
                    // semantics (지우기 동작) 는 PenConfig.penType 영역 (Iteration 5+ 영역).
                    // ============================================================================
                    val shouldHandle = when (firstDown.type) {
                        PointerType.Stylus, PointerType.Eraser -> true
                        PointerType.Touch -> fingerAsPenEnabled
                        else -> false
                    }
                    if (!shouldHandle) {
                        if (BuildConfig.DEBUG) {
                            Log.d(
                                TAG,
                                "skip — pointerType=${firstDown.type}, " +
                                    "fingerAsPenEnabled=$fingerAsPenEnabled (Main pass " +
                                    "consume 0 → 부모/sibling path 위임)"
                            )
                        }
                        return@awaitEachGesture
                    }

                    // ============================================================================
                    // DOCUNOTE-158 Iteration 8 Stage 2 — firstDown.consume() defensive guard 보존
                    //   (UDQ_ITER8-4 = A — Stage 1 outer Box PointerType 분기와 결선 정합).
                    //
                    // shouldHandle = true 시점에 firstDown.consume() 즉시 호출 path 보존. 의도:
                    //
                    // 1. **defensive guard** — Iter 8 Stage 1 의 outer Box awaitEachGesture body 안
                    //    PointerType 분기 (Stylus / Eraser → consume 0 → InkInputLayer 위임,
                    //    Touch + 1-finger → TransformState.offsetY page panning) 와 결선 정합 보장.
                    //    본 Layer 가 Stylus / Eraser / Touch+fingerAsPenEnabled 입력을 routing
                    //    결정한 시점에 명시적 consume 으로 outer Box / sibling Layer 와 race 미발생.
                    //
                    // 2. **후속 Layer 추가 시 안정성** — 본 Layer 위 / 아래에 추가 pointerInput
                    //    modifier 가 부착될 경우 (e.g., DrawTab 외 후속 Layer), 본 consume 이 명시적
                    //    routing 보호 역할 수행.
                    //
                    // 본 consume 은 viewportManager 의 hit test (page-local EMU 변환) *전* 에 수행
                    // — hit miss 의 경우 (cumulative content 영역 밖) gesture 종료 시점에도 consume
                    // 은 유지 (defensive guard 의도 보존).
                    // ============================================================================
                    firstDown.consume()

                    // 첫 down 시점에 이미 multi-touch 라면 (e.g., 2 finger 동시 down) 즉시
                    // gesture 종료 — 부모 EditorCanvas 의 transform path 위임.
                    val initialPressedCount = currentEvent.changes.count { it.pressed }
                    if (initialPressedCount >= 2) {
                        return@awaitEachGesture
                    }

                    // 2) start live stroke — 첫 down 의 content-pixel 을 page-local EMU 로 변환.
                    val firstHit = viewportManager.contentPixelToPageLocalEMU(
                        document = document,
                        contentX = firstDown.position.x,
                        contentY = firstDown.position.y,
                        dpi = dpi
                    )
                    if (firstHit == null) {
                        // 어느 page 에도 hit 안 함 (cumulative content 영역 밖) — gesture 종료.
                        return@awaitEachGesture
                    }

                    handwritingViewModel.startLiveStroke(
                        StrokePoint(
                            x = firstHit.point.x,
                            y = firstHit.point.y,
                            pressure = firstDown.pressure.coerceIn(0.0f, 1.0f)
                        )
                    )

                    if (BuildConfig.DEBUG) {
                        Log.d(
                            TAG,
                            "startLiveStroke: pageId=${firstHit.pageId.raw}, " +
                                "pageLocalEMU=(${firstHit.point.x}, ${firstHit.point.y})"
                        )
                    }

                    // 3) drag / up loop.
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val pressedCount = event.changes.count { it.pressed }

                        // R4 — 2-finger 진입 → live stroke cancel + gesture 종료 (consume 0).
                        if (pressedCount >= 2) {
                            handwritingViewModel.cancelLiveStroke()
                            if (BuildConfig.DEBUG) {
                                Log.d(TAG, "cancelLiveStroke: 2-finger detected mid-stroke")
                            }
                            return@awaitEachGesture
                        }

                        // 1-finger 만 — change 추적.
                        val change = event.changes.first()

                        if (change.changedToUp()) {
                            // up — endLiveStroke (D_ITER4-6 = B + UDQ_ITER4-6 = A).
                            val targetPageId = resolveTargetPageId(document, cursor)
                            if (targetPageId != null) {
                                handwritingViewModel.endLiveStroke(
                                    targetPageId = targetPageId,
                                    penType = penConfig.penType,
                                    color = penConfig.color,
                                    baseWidth = penConfig.baseWidth
                                )
                                if (BuildConfig.DEBUG) {
                                    Log.d(
                                        TAG,
                                        "endLiveStroke: targetPageId=${targetPageId.raw}, " +
                                            "penType=${penConfig.penType}"
                                    )
                                }
                            } else {
                                // defensive — document.pages 가 빈 list (이론상 도달 불가, R1 정합).
                                handwritingViewModel.cancelLiveStroke()
                                if (BuildConfig.DEBUG) {
                                    Log.w(
                                        TAG,
                                        "endLiveStroke skipped: no resolvable target PageId " +
                                            "(cursor.pageId=${cursor.pageId.raw}, document.pages.empty)"
                                    )
                                }
                            }
                            change.consume()
                            return@awaitEachGesture
                        } else {
                            // drag — continueLiveStroke (page-local EMU 변환).
                            val hit = viewportManager.contentPixelToPageLocalEMU(
                                document = document,
                                contentX = change.position.x,
                                contentY = change.position.y,
                                dpi = dpi
                            )
                            if (hit != null) {
                                handwritingViewModel.continueLiveStroke(
                                    StrokePoint(
                                        x = hit.point.x,
                                        y = hit.point.y,
                                        pressure = change.pressure.coerceIn(0.0f, 1.0f)
                                    )
                                )
                            }
                            // hit == null (cumulative content 영역 밖) 인 경우 누적 skip —
                            // stroke 의 마지막 hit 점을 그대로 보존 (사용자가 viewport 밖으로
                            // stylus 를 끌고 나갔다 다시 들어올 때 자연스러운 path 재개).
                            change.consume()
                        }
                    }
                }
            }
    ) { _, constraints ->
        // 자체 자식 0 — placement 만 담당 (gesture 만 처리하는 invisible Layer).
        layout(constraints.maxWidth, constraints.maxHeight) { /* no children */ }
    }
}

/**
 * [Cursor.pageId] 를 우선 사용하여 endLiveStroke targetPageId 를 결정한다
 * (D_ITER4-6 = B + UDQ_ITER4-6 = A 정합; Iteration 5 Stage 5 — D_ITER5-3 = A silent failure
 * 로깅 보강).
 *
 * # 결정 정책
 *
 * 1. **D_ITER4-6 = B**: [Cursor.pageId] 를 우선 사용 — cursor 가 위치한 page 가 일반적으로
 *    사용자 시각 focus 와 일치 (사용자가 그리기 시작한 page 와 다를 수 있으나, 본 v0.x 의
 *    설계 결정).
 * 2. **UDQ_ITER4-6 = A fallback**: cursor.pageId 가 [Document.pages] 안에 존재하지 않는
 *    경우 (defensive — Cursor 의 invariant I-CUR2 가 paragraph 길이 검증을 호출자 책임에
 *    위임하므로 page 존재 검증도 같은 정책 — 도메인 모델 변경 시점에 호출자 책임) 첫
 *    [PermanentPage] 를 fallback 으로 사용. **Iteration 5 Stage 5** — fallback 진입 시점에
 *    [Log.w] 로 명시 로깅한다 (D_ITER5-3 = A — Investigation §2.3 silent failure 가시성 정합).
 *    fallback 의 진입 자체가 v0.x 의 invariant 위반 (cursor.pageId 동기화 실패) 신호.
 * 3. **fallback 도 실패** (document.pages 가 모두 [com.starpiece.docunote.domain.document.model.EphemeralPage]
 *    이거나 빈 list — 이론상 도달 불가, document.pages.first() 가 PermanentPage 보장은 EditorScreenHost
 *    의 invariant — defensive `null` 반환). 호출자 ([InkInputLayer]) 가 별도 [Log.w] + cancelLiveStroke
 *    처리 (기존 본문 정합 보존).
 *
 * @param document 현재 [Document].
 * @param cursor 현재 [Cursor].
 * @return endLiveStroke 의 targetPageId. 결정 불가 시 `null`.
 */
private fun resolveTargetPageId(
    document: Document,
    cursor: Cursor
): com.starpiece.docunote.domain.document.model.PageId? {
    // 1. cursor.pageId 가 document.pages 안에 존재하면 그대로 사용 (D_ITER4-6 = B).
    val cursorPage = document.pages.firstOrNull { it.id == cursor.pageId }
    if (cursorPage != null) {
        return cursorPage.id
    }

    // 2. UDQ_ITER4-6 = A fallback — 첫 PermanentPage.
    //   Iteration 5 Stage 5 — D_ITER5-3 = A silent failure 로깅 보강. fallback 진입은 v0.x 의
    //   invariant 위반 (cursor.pageId 동기화 실패) 의 신호 — Log.w (Release 빌드에서도 노출,
    //   BuildConfig.DEBUG 가드 미적용) 로 진단성 정합 보장.
    val firstPermanent = document.pages.firstOrNull { it is PermanentPage }
    if (firstPermanent != null) {
        Log.w(
            TAG,
            "endLiveStroke fallback to first PermanentPage (cursor.pageId=${cursor.pageId.raw} " +
                "not found in document.pages — UDQ_ITER4-6=A fallback). " +
                "fallbackPageId=${firstPermanent.id.raw}"
        )
        return firstPermanent.id
    }
    return null
}
