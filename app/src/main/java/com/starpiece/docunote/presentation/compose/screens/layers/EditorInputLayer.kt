package com.starpiece.docunote.presentation.compose.screens.layers

import android.util.Log
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.HandwritingViewModel
import com.starpiece.docunote.application.viewmodel.ShapeViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.PageLocalHit
import com.starpiece.docunote.presentation.rendering.ViewportManager
import kotlin.math.abs

private const val TAG = "EditorInputLayer"

/**
 * 통합 입력 Layer Composable (DOCUNOTE-158 Iteration 9 Stage 1 — D_ITER9-1 = A +
 * D_ITER9-2 = ε + UDQ_ITER9-1 = A + UDQ_ITER9-2 = A + UDQ_ITER9-3 = A + UDQ_ITER9-4 = A +
 * UDQ_ITER9-5 = A 정합).
 *
 * # 책임 (Iteration 9 Stage 1 — Iter 4~8 산출 흡수 + firstDown.type when 분기 통합 routing)
 *
 * 본 Composable 은 기존 [InkInputLayer] (Iter 4 Stage 3 + Iter 5 Stage 5 + Iter 6 Stage 4 +
 * Iter 7 Stage 4 + Iter 8 Stage 2) + [TapToMoveCursorLayer] (Iter 5 Stage 3 + Iter 6 Stage 3 +
 * Iter 7 Stage 2) 두 Layer 의 본문을 흡수하여 단일 [pointerInput] modifier + 단일
 * [awaitEachGesture] body 안에서 [firstDown.type] when 분기로 routing 결정한다 (UDQ_ITER9-1 =
 * A 정합 — sub-area A2-1 Z-order 충돌 회피).
 *
 * ## Product Semantics (Reworked Investigation 정합 + Iteration 13 Stage 3 ShapeDrawing 분기)
 *
 * | 입력 | InputMode | fingerAsPenEnabled | 처리 path |
 * |------|:---------:|:------------------:|-----------|
 * | 모든 PointerType (Stylus/Eraser/Touch/Mouse) | ShapeDrawing | 무관 | [runShapePath] (도형 그리기 — Iter 13 Stage 3) |
 * | [PointerType.Stylus] / [PointerType.Eraser] | TextInput / HandwritingInput | 무관 | [runStrokePath] (손글씨 입력) |
 * | [PointerType.Touch] | TextInput / HandwritingInput | true | [runStrokePath] (Finger as Pen fallback) |
 * | [PointerType.Touch] | TextInput | false | [runTapPath] (cursor placement) |
 * | [PointerType.Touch] | HandwritingInput | false | skip (consume 0 → outer Box 위임) |
 * | [PointerType.Mouse] / Unknown | TextInput / HandwritingInput | 무관 | skip (defensive — consume 0) |
 *
 * skip 동작은 firstDown.consume() 미수행 + `return@awaitEachGesture` 로 구현된다. 부모 (outer
 * Box) 의 [androidx.compose.foundation.gestures.awaitEachGesture] path (Iter 8 Stage 1 산출 —
 * 1-finger Touch panning + multi-touch pinch zoom + pan) 가 자연 dispatch 받는다.
 *
 * **Iteration 13 Stage 3 — InputMode.ShapeDrawing 분기 우선 routing**: [InputMode.ShapeDrawing]
 * 진입 시점은 PointerType 무관하게 [runShapePath] 로 routing 된다. 사용자가 ShapeDrawing 모드
 * 토글 후 발생하는 모든 pointer 입력은 도형 그리기 path 로 흡수 (Pre-144 UnifiedGestureLayer
 * 정합 — ShapeDrawing 은 mode-driven path). [shapeViewModel] 인자가 null 인 경우 (Preview /
 * 테스트 호출자) ShapeDrawing 분기 진입 0 → 기존 firstDown.type when 분기로 fallback.
 *
 * # UDQ_ITER9-1 = A — 통합 Composable 신설 (sub-area A2-1 Z-order 충돌 회피)
 *
 * 기존 두 Layer (InkInputLayer + TapToMoveCursorLayer) 는 outer Box 의 sibling 으로 placement
 * 되어 동일한 PointerType.Touch + fingerAsPenEnabled=true 입력에 대해 두 Layer 가 동시 dispatch
 * 받는 sub-area A2-1 Z-order 충돌이 존재했다 (Iteration 8 Stage 2 의 trade-off 영역). 본 Stage
 * 1 영역에서 두 Layer 의 본문을 단일 Composable 에 흡수하여 awaitEachGesture body 안 firstDown.type
 * when 분기로 routing 결정 — 충돌 path 제거.
 *
 * # UDQ_ITER9-3 = A — 기존 두 Layer 폐기 (Stage 3 영역)
 *
 * 본 Stage 1 영역에서는 [EditorInputLayer] 만 신설된다. 기존 [InkInputLayer] +
 * [TapToMoveCursorLayer] 의 폐기는 Stage 3 영역으로 분리 — Stage 2 의 EditorCanvas 호출 site
 * 정합 + Stage 4 의 Verification 후 Stage 3 에서 폐기 안전 확정.
 *
 * # UDQ_ITER9-4 = A — when (inputMode) 분기 폐기 (Stage 2 영역)
 *
 * 본 Composable 의 caller 인 [com.starpiece.docunote.presentation.compose.screens.EditorCanvas]
 * 의 `when (inputMode)` 분기 path (Iter 4 Stage 2 산출 — TextInput / HandwritingInput /
 * ShapeDrawing 별 Layer Composable instantiation) 는 본 Composable 에 [inputMode] 인자 cascading
 * 만 수행하고 분기 path 자체는 본 Stage 1 영역 외 (Stage 2 영역). 본 Composable 은 항상 mount
 * 되고 awaitEachGesture body 의 when (firstDown.type) + when (inputMode) inner 분기로 routing.
 *
 * # UDQ_ITER9-5 = A — touchSlop / drag detection (runTapPath helper 안 직접)
 *
 * [runTapPath] 본문 안에서 [PointerInputScope.viewConfiguration].touchSlop 사용 + drag detection
 * (cumulative position - initialPosition 거리 비교) 를 직접 수행 (Iter 7 Stage 2 산출 정합 보존).
 *
 * # pointerInput key — (fingerAsPenEnabled, inputMode, penConfig) — Iteration 11 Stage 2 갱신
 *
 * `pointerInput(fingerAsPenEnabled, inputMode, penConfig)` key 명시 — Switch toggle / InputMode
 * 전환 / **PenConfig 변경** 시점에 awaitEachGesture coroutine 이 cancel + 재진입한다. 진행 중
 * stroke 가 있는 경우 [HandwritingViewModel.cancelLiveStroke] 가 호출되지 않으나, `pointerInput`
 * 의 key 변경은 coroutine cancel 만 수행 (HandwritingViewModel 의 liveStrokePoints state 는 다음
 * toggle 또는 다음 stroke 의 startLiveStroke 시점에 자연 reset). KISS 정합 — toggle 빈도 낮음.
 *
 * ## Iteration 11 Stage 2 — D_ITER11-2 = A 정합 (RC-F2BCD root cause 차단)
 *
 * Iteration 9 Stage 1 산출 시점의 key 는 `pointerInput(fingerAsPenEnabled, inputMode)` 였다 —
 * PenConfig 인자는 외부에서 closure 로 capture 되며, key 에 미포함. PenConfig 가 변경 (DrawTab
 * Section 의 pen color / penType / baseWidth toggle) 되어도 awaitEachGesture coroutine 은
 * restart 되지 않으므로, awaitEachGesture body 의 [runStrokePath] 호출 site 가 capture 한
 * **stale PenConfig** 인스턴스가 다음 stroke 의 endLiveStroke 까지 그대로 사용된다 (RC-F2BCD —
 * Iteration 11 Investigation 식별). 이로 인해 사용자가 PenConfig 를 toggle 한 직후의 stroke 가
 * 직전 PenConfig 으로 dispatch 되는 결함 path 가 존재했다.
 *
 * Stage 2 영역에서 `penConfig` 를 pointerInput key 에 추가하여 PenConfig 변경 시점에 coroutine
 * 이 cancel + 재진입 → awaitEachGesture body 가 fresh PenConfig 인스턴스를 closure capture 한다.
 * Switch toggle 의존 path 자체를 차단 (사용자가 pen 종류 / 색 toggle 직후 곧바로 stroke 시작해도
 * 정상 dispatch).
 *
 * **R_ITER11-2 정합** — pointerInput key 변경 시 coroutine restart 로 진행 중 stroke 가 cancel
 * 되나, PenConfig 변경 시점은 사용자 toggle (DrawTab 클릭) 으로 drag 진행 중 발생 빈도 0 →
 * 무해. Iteration 6 Stage 4 산출의 fingerAsPenEnabled key 와 동일 패턴.
 *
 * # Iteration 11 Stage 3 — RC-ERASER per-frame eraseStrokeElementsAt 결선
 *
 * Iteration 9 Stage 1 시점 [runStrokePath] 본문은 [com.starpiece.docunote.domain.handwriting.model.PenType]
 * 분기 0 — [com.starpiece.docunote.domain.handwriting.model.PenType.ERASER] 도 일반 stroke path
 * (startLiveStroke + endLiveStroke + AddOverlay) 로 dispatch 되어 Document 에 ERASER stroke 가
 * 추가되는 의미 위반이 존재했다 (RC-ERASER — Iteration 11 Investigation 식별, 사용자 정정 —
 * "라인 지우개 — 브러시에 닿은 라인을 제거"). Pre-144 의 path 는 (1) drag 시점에 매 frame
 * [HandwritingViewModel.eraseStrokeElementsAt] 호출 (선분-원 hit-test, radius =
 * `penConfig.baseWidth * 2` typography point) (2) up 시점에 [HandwritingViewModel.cancelLiveStroke]
 * (mutation 0 — Document 오염 회피) 였다.
 *
 * Stage 3 영역에서 [runStrokePath] 본문 안 [com.starpiece.docunote.domain.handwriting.model.PenType.ERASER]
 * 분기를 신설 + 별도 [runEraserPath] helper 로 분리. ERASER path 는 startLiveStroke /
 * continueLiveStroke / endLiveStroke / [com.starpiece.docunote.domain.editor.EditorCommand.AddOverlay]
 * dispatch 0 (mutation 0 정합) — 매 frame eraseStrokeElementsAt + up 시점 cancelLiveStroke 만
 * 수행. PEN / PRESSURE_PEN / HIGHLIGHTER path 는 보존.
 *
 * **D_ITER11-3 = A 정합 — per-frame eraseStrokeElementsAt**: drag 시점 매 frame
 * [HandwritingViewModel.eraseStrokeElementsAt] 호출 (Pre-144 per-frame line-circle hit-test 의미
 * 정합). frame 단위 호출 빈도는 viewportManager + HandwritingViewModel 의 immutable copy-on-write
 * 패턴이 흡수.
 *
 * **D_ITER11-4 = A 정합 — 기존 intersectsWithEraser v1 알고리즘 보존**: radius 산출 공식 =
 * `CoordinateSystem.pointToEMU(penConfig.baseWidth * 2f)` (Pre-144 정합). [HandwritingViewModel.eraseStrokeElementsAt]
 * 본문은 변경 0 — bounding box 빠른 필터 + 선분-원 정밀 검사 (DOCUNOTE-51 알고리즘 보존).
 *
 * **UDQ_ITER11-4 = A 정합 — cancelLiveStroke (mutation 0)**: ERASER up 시점에
 * [HandwritingViewModel.cancelLiveStroke] 만 호출 — endLiveStroke / AddOverlay dispatch 0 —
 * Document 에 ERASER stroke 자체가 추가되지 않음.
 *
 * **UDQ_ITER11-5 = A 정합 — InkPreviewLayer ERASER cursor 시각화 보존**: 본 Stage 영역은
 * EditorInputLayer 만 변경 — [com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer]
 * 본문은 변경 0 (Iter 10 Stage X 산출 ERASER cursor 시각화 분기 그대로 보존). ERASER path 는
 * liveStrokePoints state 갱신 0 이므로 InkPreviewLayer 의 cursor preview 분기가 자연 routing.
 *
 * # Iteration 13 Stage 3 — InputMode.ShapeDrawing 분기 + runShapePath sibling helper (RC-SHAPE-4)
 *
 * Iter 9 Stage 1 산출 시점의 awaitEachGesture body 는 [InputMode.ShapeDrawing] 진입 시점의
 * [PointerType.Touch] 입력을 단순 skip path 로 처리했다 (consume 0 → outer Box 위임). 이로 인해
 * Pre-144 UnifiedGestureLayer 의 도형 그리기 path 가 결선 0 — 사용자가 ShapeDrawing 모드
 * 진입 + drag 해도 도형 산출 0 (RC-SHAPE-4 — Iteration 13 Investigation 식별).
 *
 * 본 Stage 3 영역에서 awaitEachGesture body 안 [InputMode.ShapeDrawing] 분기 우선 routing
 * 신설 — [shapeViewModel] non-null + [inputMode] is [InputMode.ShapeDrawing] 시점에 PointerType
 * 무관하게 [runShapePath] 로 routing. [runShapePath] 본문은 [runStrokePath] / [runEraserPath]
 * sibling 패턴 정합 (UDQ_ITER13-4 = A — runStrokePath sibling pattern 정합) — drag start
 * ([ShapeViewModel.startDrawing]) → drag move ([ShapeViewModel.updateDrawing]) → drag up
 * ([ShapeViewModel.commitShape]) path. [ShapeViewModel.liveShapeState] StateFlow 가 SSoT
 * 으로 도형 preview 활성 (UDQ_ITER13-5 = B — Shape drag preview SSoT — ShapeLayer 의
 * collectAsState 결선 정합).
 *
 * **D_ITER13-1 = A 정합 — Pre-144 정합 회복**: ShapeDrawing 분기 부재로 인한 도형 그리기 결선
 * 결손은 RC-SHAPE-4 root cause. 본 Stage 3 의 분기 결선으로 Pre-144 도형 그리기 path 가
 * 자연 회복.
 *
 * **UDQ_ITER13-4 = A 정합 — runShapePath sibling helper**: [runStrokePath] / [runEraserPath]
 * sibling 패턴 (private suspend AwaitPointerEventScope 확장 함수) 정합으로 본 helper 신설.
 * EditorInputLayer 본문 안 awaitEachGesture body 는 firstDown.consume() + [runShapePath] 호출
 * 만 수행 — 본 helper 가 first hit 변환 + startDrawing + drag/up loop + commitShape 를 캡슐화.
 *
 * **UDQ_ITER13-5 = B 정합 — Shape drag preview SSoT**: [runShapePath] 본문 안 drag 매 frame
 * 마다 [ShapeViewModel.updateDrawing] 호출 — [ShapeViewModel.liveShapeState] StateFlow 갱신.
 * [com.starpiece.docunote.presentation.compose.editor.layers.ShapeLayer] 의 [collectAsState]
 * (EditorCanvas Stage 2 결선) 가 자연 시각화 — 별도 preview path 부재 (SSoT 정합).
 *
 * **R_ITER13-4 정합 — Pre-144 ShapeDrawing 결선**: [ShapeViewModel.commitShape] 본문은
 * 최소 도형 크기 검증 (`MIN_SHAPE_SIZE_EMU = 91440 EMU` ≈ 1mm) + [EditorCommand.AddOverlay]
 * dispatch 를 자체 수행 — EditorInputLayer 의 [runShapePath] 는 commitShape 호출 후 별도
 * dispatch path 부재 (책임 분리 — ShapeViewModel = 도형 산출 + dispatch SSoT, EditorInputLayer
 * = 입력 routing).
 *
 * # placement 정합 (R5 — Iter 6 Stage 6 + Iter 8 Stage 1 산출 정합 보존)
 *
 * 본 Composable 은 [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 의 outer
 * Box 직접 자식으로 placement 된다 — graphicsLayer 외부 → pointer event 좌표가 screen space
 * (zoomed) 다 (Iter 5 Stage 1 + Iter 6 Stage 6 산출 — graphicsLayer 가 inner Box 에 적용).
 * 본 Layer 의 size 는 [Modifier.fillMaxSize] (caller 가 cumulativeContentWidthPx /
 * cumulativeContentHeightPx 의 layerWidthHeightModifier 적용) 로 cumulative content 영역 전체
 * 흡수.
 *
 * # Iteration 14 Stage 3 — transformState 인자 cascading (D_ITER14-2 = A + UDQ_ITER14-4 = A 정합)
 *
 * Iter 9 Stage 1 ~ Iter 13 Stage 3 산출 시점의 [ViewportManager.contentPixelToPageLocalEMU]
 * 호출은 transformState 인자 없는 시그니처를 사용했다 (Iter 4 Stage 3 산출 보존). 그러나
 * Iter 5 Stage 1 + Iter 6 Stage 6 의 graphicsLayer 결선 이후 outer pointerInput Layer 의 좌표
 * 가 screen space (zoomed) 가 되었으므로, transformState 인자 부재 → default
 * [TransformState.IDENTITY] 적용 → zoom 활성 시점에 inverse transform 미적용 → cursor placement /
 * 손글씨 / ShapeDrawing 좌표 mismatch 의 결함 path (H_GESTURE_1 — Iter 14 Investigation 식별)
 * 가 존재했다.
 *
 * 본 Stage 3 영역에서 [EditorInputLayer] 시그니처에 [transformState] 인자가 추가되고, 4 helper
 * ([runTapPath] / [runStrokePath] / [runEraserPath] / [runShapePath]) + [dispatchTapAtContentPixel]
 * 시그니처에도 동일 cascading 된다 (UDQ_ITER14-4 = A — 각 helper 시그니처 추가, KISS + DRY 정합).
 * 6 호출 site 의 [ViewportManager.contentPixelToPageLocalEMU] 호출이 transformState 인자를 명시
 * 결선하여 inverse transform 이 매 호출마다 정확히 적용된다 — H_GESTURE_1 PASS 정합 회복.
 *
 * # Iteration 15 Stage 2 — transformStateProvider lambda 전환 (D_ITER15-1 = B + UDQ_ITER15-2 = C 정합)
 *
 * Iter 14 Stage 3 산출 시점의 [transformState] 인자는 매 recomposition 시점에 evaluate 된 snapshot
 * 이었다. Compose recomposition 정책상 caller (EditorCanvas) 의 graphicsLayer scaleX / scaleY 가
 * `Modifier.graphicsLayer(scaleY = transformState.scale)` 로 binding 되어 있어 transform 이
 * 변하면 recomposition 이 trigger 된다. 그러나 현재 [pointerInput] key 는 (fingerAsPenEnabled,
 * inputMode, penConfig) 만 포함 — transformState 가 변경되어도 awaitEachGesture coroutine 은
 * restart 되지 않는다. 그 결과 awaitEachGesture body 의 closure 가 capture 한 **stale TransformState**
 * 인스턴스가 다음 stroke 의 endLiveStroke 까지 그대로 사용되어, gesture 시작 후 zoom / pan 이
 * 변경되어도 inverse transform 이 stale 값으로 적용되는 결함 path (RC-GESTURE-TRANSFORM-PERSIST —
 * Iter 15 Investigation 식별) 가 존재했다.
 *
 * 본 Stage 2 영역에서 [transformState] 인자가 `transformStateProvider: () -> TransformState`
 * lambda 로 전환된다 (D_ITER15-1 = B 정합). lambda 자체는 closure 안에서 capture 되나, 각 helper
 * 본문의 [ViewportManager.contentPixelToPageLocalEMU] 호출 시점마다 `transformStateProvider()`
 * invoke 가 fresh read 를 보장 — gesture 진행 중 transform 변화에 정확히 적용된다.
 *
 * **UDQ_ITER15-2 = C — pointerInput key 미포함 정합**: lambda 자체는 매 recomposition 시점에
 * 재생성되지 않으므로 (caller EditorCanvas 가 안정적 lambda reference 를 cascading), pointerInput
 * key 에 transformStateProvider 를 추가하면 awaitEachGesture coroutine 이 self-cancel 된다 —
 * gesture 진행 중 transform 변화 시 stroke 가 끊기는 결함이 발생. 본 Stage 2 영역에서
 * pointerInput key 변경 0 — `(fingerAsPenEnabled, inputMode, penConfig)` 보존. 매 호출 fresh read
 * 의 정합은 lambda invoke 자체가 흡수.
 *
 * # Iteration 17 Stage 3 — transformOriginFraction lambda cascading (D_ITER17-2 = α + UDQ_ITER17-3 = A 정합)
 *
 * Iter 16 Stage 1 의 graphicsLayer 결선에서 [androidx.compose.ui.graphics.TransformOrigin]
 * fraction (0~1, X / Y 두 축) 이 pinch zoom 의 anchor pivot 으로 활성화되었다 (Pre-144 정합 회복).
 * 그러나 Iter 14 Stage 3 ~ Iter 16 산출 시점의 [TransformState.screenToContent] 본문은
 * `transformOriginX` / `transformOriginY` (screen pixel pivot) 인자 부재 — pivot 0 (top-left)
 * 가정으로 inverse transform 이 적용되어 zoom anchor 가 center 인 경우 hit 좌표가 mismatch 되는
 * 결함 path (RC-ORIGIN-PIVOT-IGNORED — Iter 17 Investigation P1 실현) 가 존재했다.
 *
 * 본 Stage 3 영역에서 [EditorInputLayer] 시그니처에 [transformOriginFractionXProvider] /
 * [transformOriginFractionYProvider] (`() -> Float` lambda) 인자 2 가 추가되고, 4 helper
 * ([runTapPath] / [runStrokePath] / [runEraserPath] / [runShapePath]) + [dispatchTapAtContentPixel]
 * 시그니처에도 동일 cascading 된다 (UDQ_ITER17-3 = A — Iter 15 Stage 2 sibling lambda 패턴 정합).
 * 6 호출 site 의 [ViewportManager.contentPixelToPageLocalEMU] 호출이 transformOriginFraction lambda
 * 인자를 명시 결선하여 pinch zoom anchor 변경 시점에도 fresh fraction read → screen pixel pivot 환산
 * → inverse transform 정확 적용 — RC-ORIGIN-PIVOT-IGNORED PASS 정합 회복.
 *
 * **R_ITER17-5 정합 — pointerInput key 미포함**: lambda 자체는 매 recomposition 시점에 재생성되지
 * 않으므로 (caller EditorCanvas 가 안정적 lambda reference 를 cascading), pointerInput key 에
 * transformOriginFractionProvider 를 추가하면 awaitEachGesture coroutine 이 self-cancel 된다 —
 * gesture 진행 중 anchor 변화 시 stroke 가 끊기는 결함이 발생. 본 Stage 3 영역에서 pointerInput
 * key 변경 0 — `(fingerAsPenEnabled, inputMode, penConfig)` 보존 (Iter 15 Stage 2 sibling 정합).
 * 매 호출 fresh read 의 정합은 lambda invoke 자체가 흡수 (closure stale capture 차단).
 *
 * # 도메인 명명 — `EditorInputLayer` (UDQ_ITER9-2 = A 정합)
 *
 * 약식 식별자 (`InputLayer`, `EIL`) 사용 금지. 본 Composable 의 책임 (Editor 의 통합 입력 Layer —
 * 손글씨 + cursor placement) 을 명시. 기존 sibling Layer 명명 (`InkInputLayer` /
 * `TapToMoveCursorLayer`) 와 명확히 구분 (Stage 3 영역에서 두 Layer 폐기 후 본 Layer 가 단일
 * SSoT 결선).
 *
 * @param document 현재 [Document] (target page 결정 + cumulative content 좌표 변환의 source).
 * @param cursor 현재 [Cursor] (D_ITER4-6 = B 정합 — endLiveStroke targetPageId 는 cursor.pageId).
 *   nullable — 호출자 (EditorCanvas) 의 defensive guard path (cursor null 시 본 Composable
 *   진입 0 — caller 가 wrap if 분기). 본 Composable 안에서는 non-null 가정 (시그니처 정합) +
 *   resolveTargetPageId 의 fallback path 가 cursor.pageId null 시점에 첫 PermanentPage 사용.
 * @param inputMode 현재 [InputMode] (UDQ_ITER9-4 = A 정합 — caller 의 `when (inputMode)` 분기
 *   path 폐기, 본 Composable 안 inner 분기 전환). [InputMode.TextInput] 시점에서만 [PointerType.Touch] +
 *   fingerAsPenEnabled=false 의 [runTapPath] 진입 — 다른 InputMode (HandwritingInput /
 *   ShapeDrawing) 시점은 skip (consume 0 → outer Box 위임).
 * @param fingerAsPenEnabled DrawTab Section 0 Switch 의 toggle state (Iter 6 Stage 4 산출 정합
 *   보존). [PointerType.Touch] 입력 처리 path 결정 — `true` 시 [runStrokePath] (Finger as Pen),
 *   `false` 시 [InputMode.TextInput] 만 [runTapPath] 진입, 그 외 InputMode 는 skip.
 * @param penConfig 현재 [PenConfig] (Iter 7 Stage 4 산출 정합 보존 — F8 P1 회귀 복구).
 *   [HandwritingViewModel.startLiveStroke] / [HandwritingViewModel.endLiveStroke] dispatch 시
 *   사용되는 PEN type / color / baseWidth 의 source.
 * @param handwritingViewModel [HandwritingViewModel] 인스턴스 (Stage 3 의 DI 등록 + EditorScreen
 *   의 koinViewModel 결선 결과). [runStrokePath] 의 startLiveStroke / continueLiveStroke /
 *   endLiveStroke / cancelLiveStroke dispatch 진입점.
 * @param editorViewModel [EditorViewModel] 인스턴스. [runTapPath] 의 [EditorCommand.MoveCursor]
 *   dispatch 진입점.
 * @param viewportManager [ViewportManager] 인스턴스 (UDQ_ITER4-3 = A 정합 — content-pixel →
 *   page-local EMU 변환의 SSoT 단일 위치).
 * @param transformStateProvider 현재 [TransformState] 를 제공하는 lambda (DOCUNOTE-158 Iteration
 *   15 Stage 2 — D_ITER15-1 = B + UDQ_ITER15-2 = C 정합 — Iter 14 Stage 3 의 `transformState:
 *   TransformState` snapshot 인자 폐기). [ViewportManager.contentPixelToPageLocalEMU] 의 inverse
 *   transform 결선을 매 호출 fresh read 로 보장 — closure 안 capture 된 stale snapshot 차단
 *   (RC-GESTURE-TRANSFORM-PERSIST). caller (EditorCanvas) 의 transformState state 를 capture 한
 *   lambda 가 cascading 된다. 본 인자는 [pointerInput] key 에 미포함 (UDQ_ITER15-2 = C — lambda
 *   자체가 매 호출 fresh read 정합 → pointerInput key 추가 시 self-cancel 결함 회피).
 * @param transformOriginFractionXProvider graphicsLayer 의
 *   [androidx.compose.ui.graphics.TransformOrigin] X fraction (0~1) 을 제공하는 lambda (DOCUNOTE-158
 *   Iteration 17 Stage 3 — D_ITER17-2 = α + UDQ_ITER17-3 = A 정합 — Iter 15 Stage 2 sibling
 *   lambda 패턴). pinch zoom anchor 의 X 축 pivot fraction (centroid X / cumulativeContentWidthPx)
 *   의 fresh read source — [ViewportManager.contentPixelToPageLocalEMU] 본문에서 cumulative content
 *   width pixel 곱으로 screen pixel pivot 환산 → [TransformState.screenToContent] 의 inverse
 *   transform pivot 결선. caller (EditorCanvas) 의 transformOriginFraction state 를 capture 한 lambda
 *   가 cascading. default `{ 0f }` — 호출자 인자 생략 시 pivot top-left (Pre-144 default 정합).
 *   본 인자는 [pointerInput] key 에 미포함 (R_ITER17-5 — Iter 15 Stage 2 sibling 정합 — lambda
 *   자체가 매 호출 fresh read 정합 → pointerInput key 추가 시 self-cancel 결함 회피).
 * @param transformOriginFractionYProvider graphicsLayer 의
 *   [androidx.compose.ui.graphics.TransformOrigin] Y fraction (0~1) 을 제공하는 lambda (DOCUNOTE-158
 *   Iteration 17 Stage 3 — D_ITER17-2 = α + UDQ_ITER17-3 = A 정합 — Iter 15 Stage 2 sibling
 *   lambda 패턴). pinch zoom anchor 의 Y 축 pivot fraction (centroid Y / cumulativeContentHeightPx)
 *   의 fresh read source — [ViewportManager.contentPixelToPageLocalEMU] 본문에서 cumulative content
 *   height pixel 곱으로 screen pixel pivot 환산 → [TransformState.screenToContent] 의 inverse
 *   transform pivot 결선. caller (EditorCanvas) 의 transformOriginFraction state 를 capture 한 lambda
 *   가 cascading. default `{ 0f }` — 호출자 인자 생략 시 pivot top-left (Pre-144 default 정합).
 *   본 인자는 [pointerInput] key 에 미포함 (R_ITER17-5 — Iter 15 Stage 2 sibling 정합).
 * @param dpi content space pixel ↔ EMU 변환의 dpi (Editor 매체 — `LocalDensity.current.density
 *   * 160f`).
 * @param onTapDispatched [EditorCommand.MoveCursor] dispatch 직후 호출되는 callback (Iter 5
 *   Stage 3 + Iter 6 Stage 3 산출 정합 보존). 호출자 (EditorScreen) 가 closure 본문 안에서
 *   invisible BasicTextField 의 imeFocusRequester.requestFocus() +
 *   LocalSoftwareKeyboardController.show() + imeTextFieldValue reset 을 수행. default `{}` —
 *   호출자 인자 생략 시 IME 활성화 0 (defensive).
 * @param shapeViewModel [ShapeViewModel] 인스턴스 (DOCUNOTE-158 Iteration 13 Stage 3 — RC-SHAPE-4
 *   + UDQ_ITER13-4 = A + UDQ_ITER13-5 = B 정합). [InputMode.ShapeDrawing] 진입 시점에 [runShapePath]
 *   path 의 [ShapeViewModel.startDrawing] / [ShapeViewModel.updateDrawing] /
 *   [ShapeViewModel.commitShape] / [ShapeViewModel.cancelDrawing] dispatch 진입점. nullable +
 *   default null — Preview / 테스트 호출자가 인자 생략 시 ShapeDrawing 분기 진입 0 (defensive
 *   guard, 다른 ViewModel 인자와 동일 정책 — handwritingViewModel / editorViewModel 정합).
 * @param modifier Compose [Modifier] (호출자 EditorCanvas 가 layerWidthHeightModifier 등으로
 *   layout 결정).
 *
 * @see InkInputLayer
 * @see TapToMoveCursorLayer
 * @see HandwritingViewModel
 * @see ShapeViewModel
 * @see EditorCommand.MoveCursor
 * @see ViewportManager.contentPixelToPageLocalEMU
 * @see com.starpiece.docunote.presentation.compose.screens.EditorCanvas
 */
@Composable
fun EditorInputLayer(
    document: Document,
    cursor: Cursor,
    inputMode: InputMode,
    fingerAsPenEnabled: Boolean,
    penConfig: PenConfig,
    handwritingViewModel: HandwritingViewModel,
    editorViewModel: EditorViewModel,
    viewportManager: ViewportManager,
    transformStateProvider: () -> TransformState,
    transformOriginFractionXProvider: () -> Float = { 0f },
    transformOriginFractionYProvider: () -> Float = { 0f },
    dpi: Float,
    onTapDispatched: () -> Unit = {},
    shapeViewModel: ShapeViewModel? = null,
    modifier: Modifier = Modifier
) {
    Layout(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(fingerAsPenEnabled, inputMode, penConfig) {
                // ============================================================================
                // DOCUNOTE-158 Iteration 9 Stage 1 — touchSlop SSoT (UDQ_ITER9-5 = A 정합)
                //
                // PointerInputScope 안 viewConfiguration property 는 Compose Foundation 의
                // PointerInputScope interface 가 자체 노출하는 ViewConfiguration. runTapPath 의
                // drag detection 본문 안에서 awaitPointerEventScope 단계의 viewConfiguration
                // 직접 사용 (R_ITER9-2 정합 — touchSlop 보존).
                // ============================================================================
                val touchSlop = viewConfiguration.touchSlop

                awaitEachGesture {
                    // 1) 첫 down — default Main pass 사용 (Iter 8 Stage 2 산출 정합 보존).
                    val firstDown = awaitFirstDown(requireUnconsumed = false)

                    // ============================================================================
                    // DOCUNOTE-158 Iteration 13 Stage 3 — InputMode.ShapeDrawing 분기 우선 routing
                    //   (RC-SHAPE-4 + D_ITER13-1 = A + UDQ_ITER13-4 = A + UDQ_ITER13-5 = B 정합)
                    //
                    // [InputMode.ShapeDrawing] 진입 시점은 PointerType 무관하게 [runShapePath] 로
                    // routing 한다 (Pre-144 UnifiedGestureLayer 정합 — ShapeDrawing 은 mode-driven
                    // path). [shapeViewModel] non-null + [inputMode] is [InputMode.ShapeDrawing]
                    // 시점에만 진입 — Preview / 테스트 호출자 (shapeViewModel = null) 는 자연
                    // fallback (기존 firstDown.type when 분기 routing).
                    //
                    // ## 우선 routing 정합 (Iter 9 Stage 1 의 firstDown.type when 분기 보존)
                    //
                    // 본 ShapeDrawing 분기는 firstDown.type when 분기 *전* 에 위치 — ShapeDrawing
                    // 모드 진입 시점은 손글씨 / cursor placement 분기 자체를 바이패스. ShapeDrawing
                    // 모드 외 (TextInput / HandwritingInput) 시점은 본 분기 진입 0 → 기존 when
                    // 분기 자연 routing (Iter 9 Stage 1 산출 변경 0).
                    //
                    // ## firstDown.consume() — 본 분기 안 즉시 호출 (defensive guard)
                    //
                    // [runShapePath] 진입 직전 firstDown.consume() 즉시 호출 (Iter 9 Stage 1 산출
                    // 의 PointerType.Stylus / Eraser / Touch+fingerAsPenEnabled 분기 패턴 정합 —
                    // UDQ_ITER8-4 = A defensive guard).
                    // ============================================================================
                    if (inputMode is InputMode.ShapeDrawing && shapeViewModel != null) {
                        firstDown.consume()
                        runShapePath(
                            firstDown = firstDown,
                            document = document,
                            cursor = cursor,
                            shapeViewModel = shapeViewModel,
                            viewportManager = viewportManager,
                            transformStateProvider = transformStateProvider,
                            transformOriginFractionXProvider = transformOriginFractionXProvider,
                            transformOriginFractionYProvider = transformOriginFractionYProvider,
                            dpi = dpi
                        )
                        return@awaitEachGesture
                    }

                    // ============================================================================
                    // DOCUNOTE-158 Iteration 9 Stage 1 — firstDown.type when 분기 통합 routing
                    //   (D_ITER9-2 = ε + UDQ_ITER9-1 = A 정합 — sub-area A2-1 Z-order 충돌 회피)
                    //
                    // 기존 InkInputLayer (Iter 6 Stage 4 산출) + TapToMoveCursorLayer (Iter 7
                    // Stage 2 산출) 의 PointerType 분기 path 를 단일 when 분기로 통합. 동일한
                    // PointerType.Touch + fingerAsPenEnabled=true 입력에 대해 두 Layer 가 동시
                    // dispatch 받던 충돌 path 제거.
                    // ============================================================================
                    when (firstDown.type) {
                        PointerType.Stylus, PointerType.Eraser -> {
                            // Stylus / Eraser → 항상 손글씨 입력 (InkInputLayer 본문 흡수).
                            //   defensive guard — firstDown.consume() 즉시 호출 (UDQ_ITER8-4 = A
                            //   정합 보존).
                            firstDown.consume()
                            runStrokePath(
                                firstDown = firstDown,
                                document = document,
                                cursor = cursor,
                                penConfig = penConfig,
                                handwritingViewModel = handwritingViewModel,
                                viewportManager = viewportManager,
                                transformStateProvider = transformStateProvider,
                                transformOriginFractionXProvider = transformOriginFractionXProvider,
                                transformOriginFractionYProvider = transformOriginFractionYProvider,
                                dpi = dpi
                            )
                        }
                        PointerType.Touch -> {
                            if (fingerAsPenEnabled) {
                                // Finger as Pen — InkInputLayer 본문 흡수 (Iter 6 Stage 4 산출).
                                //   defensive guard — firstDown.consume() 즉시 호출.
                                firstDown.consume()
                                runStrokePath(
                                    firstDown = firstDown,
                                    document = document,
                                    cursor = cursor,
                                    penConfig = penConfig,
                                    handwritingViewModel = handwritingViewModel,
                                    viewportManager = viewportManager,
                                    transformStateProvider = transformStateProvider,
                                    transformOriginFractionXProvider = transformOriginFractionXProvider,
                                    transformOriginFractionYProvider = transformOriginFractionYProvider,
                                    dpi = dpi
                                )
                            } else if (inputMode is InputMode.TextInput) {
                                // Touch + Switch OFF + InputMode.TextInput → cursor placement
                                //   (TapToMoveCursorLayer 본문 흡수, Iter 5 Stage 3 + Iter 7
                                //   Stage 2 산출 정합).
                                //   firstDown.consume() 미수행 — drag 진입 시 outer Box 의
                                //   1-finger Touch panning path 위임 (Iter 8 Stage 1 산출 정합).
                                runTapPath(
                                    firstDown = firstDown,
                                    touchSlop = touchSlop,
                                    document = document,
                                    editorViewModel = editorViewModel,
                                    viewportManager = viewportManager,
                                    transformStateProvider = transformStateProvider,
                                    transformOriginFractionXProvider = transformOriginFractionXProvider,
                                    transformOriginFractionYProvider = transformOriginFractionYProvider,
                                    dpi = dpi,
                                    onTapDispatched = onTapDispatched
                                )
                            } else {
                                // Touch + Switch OFF + InputMode != TextInput (HandwritingInput /
                                //   ShapeDrawing) → skip (consume 0 → outer Box 위임). v0.x 의
                                //   HandwritingInput InputMode 시점은 fingerAsPenEnabled 무관
                                //   Touch 입력 무처리 (Stylus / Eraser 만 본 Composable 가 흡수).
                                //   ShapeDrawing 은 후속 Iteration 영역.
                                if (BuildConfig.DEBUG) {
                                    Log.d(
                                        TAG,
                                        "skip — Touch + fingerAsPenEnabled=false + " +
                                            "inputMode=$inputMode (consume 0 → outer Box panning 위임)"
                                    )
                                }
                                return@awaitEachGesture
                            }
                        }
                        else -> {
                            // Mouse / Unknown / 등 → skip (defensive — 미정의 동작 회피).
                            if (BuildConfig.DEBUG) {
                                Log.d(
                                    TAG,
                                    "skip — pointerType=${firstDown.type} " +
                                        "(consume 0 → outer Box 위임)"
                                )
                            }
                            return@awaitEachGesture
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
 * Stylus / Eraser / Touch + fingerAsPenEnabled 입력의 손글씨 stroke 본문
 * (DOCUNOTE-158 Iteration 9 Stage 1 — InkInputLayer 본문 흡수 — Iter 4 Stage 3 + Iter 5 Stage
 * 5 + Iter 6 Stage 4 산출 정합 보존 + Iteration 11 Stage 3 — ERASER per-frame eraseStrokeElementsAt
 * 결선 영역 추가).
 *
 * # 본문 흡수 path — PEN / PRESSURE_PEN / HIGHLIGHTER (Iter 9 Stage 1 산출 보존)
 *
 * 1. **first hit** — viewportManager.contentPixelToPageLocalEMU 위임. hit miss 시 gesture 종료.
 * 2. **startLiveStroke** — first hit 의 page-local EMU + pressure 로 [HandwritingViewModel.startLiveStroke]
 *    dispatch.
 * 3. **drag / up loop** — awaitPointerEvent(Main pass) 추적:
 *    - **2-finger 진입** → [HandwritingViewModel.cancelLiveStroke] + gesture 종료 (consume 0,
 *      outer Box 의 multi-touch only path 위임 — Iter 8 Stage 1 산출 정합).
 *    - **drag** → continueLiveStroke (page-local EMU 변환 + pressure).
 *    - **up** → [resolveTargetPageId] 위임 + [HandwritingViewModel.endLiveStroke] dispatch
 *      (penConfig.penType / color / baseWidth 인자) + change.consume().
 *
 * # ERASER 분기 (Iteration 11 Stage 3 — D_ITER11-3 = A + D_ITER11-4 = A 정합)
 *
 * [PenConfig.penType] 가 [PenType.ERASER] 인 경우 firstHit 산출 직후 ERASER path 로 routing
 * 한다. ERASER path 의 본문은 PEN / PRESSURE_PEN / HIGHLIGHTER path 와 완전히 분리되며 (mutation
 * 0 정합) 다음 세 동작만 수행한다:
 *
 * 1. **first frame eraseStrokeElementsAt** — firstHit 의 page-local EMU 좌표 + radius
 *    ([CoordinateSystem.pointToEMU] 변환 — `penConfig.baseWidth * 2f` Pre-144 정합) 로
 *    [HandwritingViewModel.eraseStrokeElementsAt] 호출. targetPageId 는 [resolveTargetPageId]
 *    위임 (cursor.pageId 우선 + UDQ_ITER4-6 = A 첫 [PermanentPage] fallback).
 * 2. **drag loop** — awaitPointerEvent(Main pass) 추적 + 매 frame [HandwritingViewModel.eraseStrokeElementsAt]
 *    호출 (Pre-144 정합 — per-frame line-circle hit-test). 2-finger 진입 시점은 PEN path 와 동일
 *    하게 즉시 gesture 종료 (consume 0 → outer Box pinch zoom + pan 위임).
 * 3. **up frame** — [HandwritingViewModel.cancelLiveStroke] 호출 (UDQ_ITER11-4 = A 정합 —
 *    mutation 0). [HandwritingViewModel.endLiveStroke] / [EditorCommand.AddOverlay] dispatch
 *    0 — ERASER stroke 자체가 Document 에 추가되지 않음 (라인 지우개 의미 정합).
 *
 * **Pre-144 path 정합 — radius 산출**: `eraserRadiusEmu = CoordinateSystem.pointToEMU(penConfig.baseWidth * 2f)`.
 * baseWidth 는 typography point 단위 (PenConfig 정합) — `* 2f` 는 Pre-144 의 라인 지우개 hit-test
 * radius 정의 그대로 보존.
 *
 * **liveStrokePoints 갱신 0**: ERASER path 는 [HandwritingViewModel.startLiveStroke] /
 * [HandwritingViewModel.continueLiveStroke] / [HandwritingViewModel.endLiveStroke] 를 호출하지
 * 않으므로 [HandwritingViewModel.liveStrokePoints] state 는 ERASER stroke 동안 빈 list 보존.
 * [com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer] 의 ERASER cursor
 * 시각화 분기 (UDQ_ITER11-5 = A 정합) 가 cursor preview 만 표시.
 *
 * **R_ITER11-7 정합** — eraseStrokeElementsAt 의 좌표 인자는 page-local EMU (firstHit.point.x /
 * firstHit.point.y / hit.point.x / hit.point.y) — content pixel 사용 0. eraserRadius 도 EMU
 * 단위. [CoordinateSystem.pointToEMU] 의 typography point → EMU 변환 SSoT 활용.
 *
 * # firstDown.consume() — caller 책임
 *
 * 본 helper 는 firstDown.consume() 을 직접 호출하지 않는다 — caller (EditorInputLayer 본문 안
 * when 분기) 가 routing 결정 직후 firstDown.consume() 즉시 호출 (UDQ_ITER8-4 = A defensive
 * guard 보존). 본 helper 는 first hit 변환 + startLiveStroke / eraseStrokeElementsAt + drag/up
 * loop 만 수행.
 *
 * @param firstDown 첫 down [androidx.compose.ui.input.pointer.PointerInputChange] (caller 가
 *   awaitFirstDown 으로 획득 + consume 처리).
 * @param document 현재 [Document].
 * @param cursor 현재 [Cursor] (endLiveStroke / eraseStrokeElementsAt targetPageId 결정 source).
 * @param penConfig 현재 [PenConfig] (penType / color / baseWidth 의 source — penType=ERASER
 *   감지 후 ERASER path 분기).
 * @param handwritingViewModel [HandwritingViewModel] 인스턴스.
 * @param viewportManager [ViewportManager] 인스턴스.
 * @param transformStateProvider 현재 [TransformState] 를 제공하는 lambda (DOCUNOTE-158 Iteration
 *   15 Stage 2 — D_ITER15-1 = B + UDQ_ITER15-2 = C 정합 — Iter 14 Stage 3 의 `transformState:
 *   TransformState` snapshot 인자 폐기). [ViewportManager.contentPixelToPageLocalEMU] 의 inverse
 *   transform 결선을 매 호출 fresh read 로 보장 — closure 안 capture 된 stale snapshot 차단
 *   (RC-GESTURE-TRANSFORM-PERSIST). 본 helper 안 firstHit + drag loop 의 두 호출 site 에 lambda
 *   자체가 cascading 되며, [ViewportManager.contentPixelToPageLocalEMU] 본문 첫 줄에서
 *   `transformStateProvider()` invoke 가 fresh TransformState 를 산출.
 * @param transformOriginFractionXProvider graphicsLayer
 *   [androidx.compose.ui.graphics.TransformOrigin] X fraction (0~1) 의 fresh read lambda
 *   (DOCUNOTE-158 Iteration 17 Stage 3 — D_ITER17-2 = α + UDQ_ITER17-3 = A 정합 — Iter 15 Stage 2
 *   sibling lambda 패턴). 본 helper 안 firstHit + drag loop 의 두 호출 site 에 lambda 자체가
 *   cascading — [ViewportManager.contentPixelToPageLocalEMU] 본문 안에서 cumulative content
 *   width pixel 곱으로 screen pixel pivot 환산 → [TransformState.screenToContent] 의 inverse
 *   transform pivot 결선 (RC-ORIGIN-PIVOT-IGNORED 회복).
 * @param transformOriginFractionYProvider graphicsLayer
 *   [androidx.compose.ui.graphics.TransformOrigin] Y fraction (0~1) 의 fresh read lambda
 *   (DOCUNOTE-158 Iteration 17 Stage 3 — D_ITER17-2 = α + UDQ_ITER17-3 = A 정합 — Iter 15 Stage 2
 *   sibling lambda 패턴). 본 helper 안 firstHit + drag loop 의 두 호출 site 에 lambda 자체가
 *   cascading — [ViewportManager.contentPixelToPageLocalEMU] 본문 안에서 cumulative content
 *   height pixel 곱으로 screen pixel pivot 환산 → [TransformState.screenToContent] 의 inverse
 *   transform pivot 결선 (RC-ORIGIN-PIVOT-IGNORED 회복).
 * @param dpi content space pixel ↔ EMU 변환의 dpi.
 */
private suspend fun AwaitPointerEventScope.runStrokePath(
    firstDown: androidx.compose.ui.input.pointer.PointerInputChange,
    document: Document,
    cursor: Cursor,
    penConfig: PenConfig,
    handwritingViewModel: HandwritingViewModel,
    viewportManager: ViewportManager,
    transformStateProvider: () -> TransformState,
    transformOriginFractionXProvider: () -> Float,
    transformOriginFractionYProvider: () -> Float,
    dpi: Float
) {
    // 첫 down 시점에 이미 multi-touch 라면 (e.g., 2 finger 동시 down) 즉시 gesture 종료 —
    //   outer Box 의 multi-touch only path 위임 (Iter 8 Stage 1 산출 정합).
    val initialPressedCount = currentEvent.changes.count { it.pressed }
    if (initialPressedCount >= 2) {
        return
    }

    // first hit — content-pixel → page-local EMU 변환.
    //   DOCUNOTE-158 Iteration 15 Stage 2 — transformStateProvider lambda cascading (D_ITER15-1 = B
    //   + UDQ_ITER15-2 = C 정합 — Iter 14 Stage 3 의 transformState snapshot 인자 폐기).
    //   DOCUNOTE-158 Iteration 17 Stage 3 — transformOriginFraction lambda cascading (D_ITER17-2 = α
    //   + UDQ_ITER17-3 = A 정합 — Iter 15 Stage 2 sibling lambda 패턴 — RC-ORIGIN-PIVOT-IGNORED 회복).
    //   outer Box pointerInput 좌표 = screen space (zoomed) → ViewportManager.contentPixelToPageLocalEMU
    //   의 본문 첫 줄 `transformStateProvider()` invoke 가 fresh TransformState 산출 +
    //   `transformOriginFractionXProvider()` / `transformOriginFractionYProvider()` invoke 가 fresh
    //   pivot fraction 산출 → screenToContent inverse 정확 적용 (closure stale capture 차단).
    val firstHit: PageLocalHit = viewportManager.contentPixelToPageLocalEMU(
        document = document,
        contentX = firstDown.position.x,
        contentY = firstDown.position.y,
        dpi = dpi,
        transformStateProvider = transformStateProvider,
        transformOriginFractionXProvider = transformOriginFractionXProvider,
        transformOriginFractionYProvider = transformOriginFractionYProvider
    ) ?: run {
        // 어느 page 에도 hit 안 함 (cumulative content 영역 밖) — gesture 종료.
        if (BuildConfig.DEBUG) {
            Log.d(
                TAG,
                "runStrokePath: firstHit miss at content " +
                    "(${firstDown.position.x}, ${firstDown.position.y}) — gesture 종료"
            )
        }
        return
    }

    // ============================================================================
    // DOCUNOTE-158 Iteration 11 Stage 3 — PenType.ERASER 분기 (D_ITER11-3 = A +
    //   D_ITER11-4 = A + UDQ_ITER11-3 = A + UDQ_ITER11-4 = A 정합 — Pre-144 라인 지우개
    //   per-frame eraseStrokeElementsAt + cancelLiveStroke 결선)
    //
    // ERASER path 는 startLiveStroke / continueLiveStroke / endLiveStroke / AddOverlay
    // dispatch 0 (mutation 0 정합) — 매 frame eraseStrokeElementsAt 호출 + up 시점
    // cancelLiveStroke 만 수행. liveStrokePoints state 는 빈 list 보존.
    // ============================================================================
    if (penConfig.penType == PenType.ERASER) {
        runEraserPath(
            firstDown = firstDown,
            firstHit = firstHit,
            document = document,
            cursor = cursor,
            penConfig = penConfig,
            handwritingViewModel = handwritingViewModel,
            viewportManager = viewportManager,
            transformStateProvider = transformStateProvider,
            transformOriginFractionXProvider = transformOriginFractionXProvider,
            transformOriginFractionYProvider = transformOriginFractionYProvider,
            dpi = dpi
        )
        return
    }

    // 기존 path — PEN / PRESSURE_PEN / HIGHLIGHTER (Iter 4 Stage 3 + Iter 5 Stage 5 + Iter 6
    //   Stage 4 산출 보존).
    // PointEMU.x/y (Long EMU, DOCUNOTE-163 Phase 1 Stage 4 정합) → StrokePoint(x: Long, y: Long, ...)
    // (DOCUNOTE-164 Phase 1 Stage 1 정합) 직접 정합 — narrow conversion 0.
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
            "runStrokePath startLiveStroke: pageId=${firstHit.pageId.raw}, " +
                "pageLocalEMU=(${firstHit.point.x}, ${firstHit.point.y})"
        )
    }

    // drag / up loop.
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Main)
        val pressedCount = event.changes.count { it.pressed }

        // 2-finger 진입 → live stroke cancel + gesture 종료 (consume 0 → outer Box pinch zoom +
        //   pan 위임).
        if (pressedCount >= 2) {
            handwritingViewModel.cancelLiveStroke()
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "runStrokePath cancelLiveStroke: 2-finger detected mid-stroke")
            }
            return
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
                        "runStrokePath endLiveStroke: targetPageId=${targetPageId.raw}, " +
                            "penType=${penConfig.penType}"
                    )
                }
            } else {
                // defensive — document.pages 가 빈 list (이론상 도달 불가, R1 정합).
                handwritingViewModel.cancelLiveStroke()
                Log.w(
                    TAG,
                    "runStrokePath endLiveStroke skipped: no resolvable target PageId " +
                        "(cursor.pageId=${cursor.pageId.raw}, document.pages.empty)"
                )
            }
            change.consume()
            return
        } else {
            // drag — continueLiveStroke (page-local EMU 변환).
            //   DOCUNOTE-158 Iteration 15 Stage 2 — transformStateProvider lambda cascading
            //   (D_ITER15-1 = B + UDQ_ITER15-2 = C 정합 — Iter 14 Stage 3 의 transformState
            //   snapshot 인자 폐기).
            //   DOCUNOTE-158 Iteration 17 Stage 3 — transformOriginFraction lambda cascading
            //   (D_ITER17-2 = α + UDQ_ITER17-3 = A 정합 — Iter 15 Stage 2 sibling — RC-ORIGIN-PIVOT-IGNORED
            //   회복). drag move 좌표 = screen space (zoomed) → 본문 첫 줄 `transformStateProvider()` /
            //   `transformOriginFractionXProvider()` / `transformOriginFractionYProvider()` invoke fresh
            //   read → inverse transform pivot 정확 적용 (gesture 진행 중 zoom anchor 변화 시점에도
            //   closure stale capture 차단).
            val hit = viewportManager.contentPixelToPageLocalEMU(
                document = document,
                contentX = change.position.x,
                contentY = change.position.y,
                dpi = dpi,
                transformStateProvider = transformStateProvider,
                transformOriginFractionXProvider = transformOriginFractionXProvider,
                transformOriginFractionYProvider = transformOriginFractionYProvider
            )
            if (hit != null) {
                // PointEMU.x/y (Long EMU, DOCUNOTE-163 Phase 1 Stage 4 정합) → StrokePoint(x: Long, y: Long, ...)
                // (DOCUNOTE-164 Phase 1 Stage 1 정합) 직접 정합 — narrow conversion 0.
                handwritingViewModel.continueLiveStroke(
                    StrokePoint(
                        x = hit.point.x,
                        y = hit.point.y,
                        pressure = change.pressure.coerceIn(0.0f, 1.0f)
                    )
                )
            }
            // hit == null (cumulative content 영역 밖) 인 경우 누적 skip — stroke 의 마지막
            //   hit 점을 그대로 보존 (사용자가 viewport 밖으로 stylus 를 끌고 나갔다 다시 들어올
            //   때 자연스러운 path 재개).
            change.consume()
        }
    }
}

/**
 * [PenType.ERASER] 입력의 per-frame line-eraser 본문 (DOCUNOTE-158 Iteration 11 Stage 3 —
 * D_ITER11-3 = A + D_ITER11-4 = A + UDQ_ITER11-3 = A + UDQ_ITER11-4 = A 정합).
 *
 * # 책임
 *
 * Pre-144 의 라인 지우개 (per-frame `eraseStrokeElementsAt` 호출) 를 결선한다. ERASER path 는
 * [HandwritingViewModel.startLiveStroke] / [HandwritingViewModel.continueLiveStroke] /
 * [HandwritingViewModel.endLiveStroke] / [EditorCommand.AddOverlay] dispatch 를 수행하지 않는다
 * (mutation 0 정합) — Document 에 ERASER stroke 가 추가되지 않으며, [HandwritingViewModel.liveStrokePoints]
 * state 도 빈 list 로 보존된다. [com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer]
 * 의 ERASER cursor 시각화 분기 (UDQ_ITER11-5 = A 정합) 가 별도 SSoT 으로 cursor preview 를
 * 표시한다.
 *
 * # 본문
 *
 * 1. **targetPageId 결정** — [resolveTargetPageId] 위임 (D_ITER4-6 = B + UDQ_ITER4-6 = A 정합 —
 *    cursor.pageId 우선 + 첫 [PermanentPage] fallback). 결정 실패 시 [Log.w] 로 silent failure
 *    가시성 보강 후 즉시 return (Document 에 PermanentPage 가 단 하나도 없는 이론상 도달 불가
 *    path).
 * 2. **eraserRadiusEmu 산출** — `CoordinateSystem.pointToEMU(penConfig.baseWidth * 2f)`
 *    (Pre-144 정합 — radius 가 baseWidth 의 2배인 라인 지우개 의미 보존).
 * 3. **first frame eraseStrokeElementsAt** — firstHit 의 page-local EMU 좌표 + eraserRadiusEmu
 *    로 [HandwritingViewModel.eraseStrokeElementsAt] 호출.
 * 4. **drag / up loop** — awaitPointerEvent(Main pass) 추적:
 *    - **2-finger 진입** → [HandwritingViewModel.cancelLiveStroke] + gesture 종료 (consume 0,
 *      outer Box 의 multi-touch only path 위임 — Iter 8 Stage 1 산출 정합).
 *    - **drag** → contentPixelToPageLocalEMU 변환 + 매 frame [HandwritingViewModel.eraseStrokeElementsAt]
 *      호출 (Pre-144 per-frame hit-test 의미 정합). hit == null (영역 밖) 인 경우 frame skip.
 *    - **up** → [HandwritingViewModel.cancelLiveStroke] 호출 (UDQ_ITER11-4 = A 정합 —
 *      mutation 0) + change.consume() + return.
 *
 * @param firstDown 첫 down [androidx.compose.ui.input.pointer.PointerInputChange] (caller 가
 *   consume 처리).
 * @param firstHit 첫 down 시점의 [PageLocalHit] (caller 가 산출).
 * @param document 현재 [Document].
 * @param cursor 현재 [Cursor].
 * @param penConfig 현재 [PenConfig] (penType=ERASER 가정 — caller 가 분기 보장).
 * @param handwritingViewModel [HandwritingViewModel] 인스턴스 — eraseStrokeElementsAt /
 *   cancelLiveStroke dispatch 진입점.
 * @param viewportManager [ViewportManager] 인스턴스.
 * @param transformStateProvider 현재 [TransformState] 를 제공하는 lambda (DOCUNOTE-158 Iteration
 *   15 Stage 2 — D_ITER15-1 = B + UDQ_ITER15-2 = C 정합 — Iter 14 Stage 3 의 `transformState:
 *   TransformState` snapshot 인자 폐기). [ViewportManager.contentPixelToPageLocalEMU] 의 inverse
 *   transform 결선을 매 호출 fresh read 로 보장 — 본 helper 안 drag loop 의 호출 site 에 lambda
 *   자체가 cascading. firstHit 산출 시점은 caller ([runStrokePath]) 가 자체 cascading 적용.
 *   gesture 진행 중 zoom / pan 변화 시점에도 closure stale capture 차단 (RC-GESTURE-TRANSFORM-PERSIST).
 * @param transformOriginFractionXProvider graphicsLayer
 *   [androidx.compose.ui.graphics.TransformOrigin] X fraction (0~1) 의 fresh read lambda
 *   (DOCUNOTE-158 Iteration 17 Stage 3 — D_ITER17-2 = α + UDQ_ITER17-3 = A 정합 — Iter 15 Stage 2
 *   sibling lambda 패턴). 본 helper 안 drag loop 의 호출 site 에 lambda 자체가 cascading —
 *   [ViewportManager.contentPixelToPageLocalEMU] 본문 안에서 cumulative content width pixel 곱으로
 *   screen pixel pivot 환산 → [TransformState.screenToContent] 의 inverse transform pivot 결선
 *   (RC-ORIGIN-PIVOT-IGNORED 회복).
 * @param transformOriginFractionYProvider graphicsLayer
 *   [androidx.compose.ui.graphics.TransformOrigin] Y fraction (0~1) 의 fresh read lambda
 *   (DOCUNOTE-158 Iteration 17 Stage 3 — D_ITER17-2 = α + UDQ_ITER17-3 = A 정합 — Iter 15 Stage 2
 *   sibling lambda 패턴). 본 helper 안 drag loop 의 호출 site 에 lambda 자체가 cascading —
 *   [ViewportManager.contentPixelToPageLocalEMU] 본문 안에서 cumulative content height pixel 곱으로
 *   screen pixel pivot 환산 → [TransformState.screenToContent] 의 inverse transform pivot 결선
 *   (RC-ORIGIN-PIVOT-IGNORED 회복).
 * @param dpi content space pixel ↔ EMU 변환의 dpi.
 *
 * @see HandwritingViewModel.eraseStrokeElementsAt
 * @see HandwritingViewModel.cancelLiveStroke
 * @see CoordinateSystem.pointToEMU
 */
private suspend fun AwaitPointerEventScope.runEraserPath(
    firstDown: androidx.compose.ui.input.pointer.PointerInputChange,
    firstHit: PageLocalHit,
    document: Document,
    cursor: Cursor,
    penConfig: PenConfig,
    handwritingViewModel: HandwritingViewModel,
    viewportManager: ViewportManager,
    transformStateProvider: () -> TransformState,
    transformOriginFractionXProvider: () -> Float,
    transformOriginFractionYProvider: () -> Float,
    dpi: Float
) {
    // 1. targetPageId 결정 — resolveTargetPageId 위임 (D_ITER4-6 = B + UDQ_ITER4-6 = A 정합).
    val targetPageId = resolveTargetPageId(document, cursor)
    if (targetPageId == null) {
        Log.w(
            TAG,
            "runEraserPath skipped: no resolvable target PageId " +
                "(cursor.pageId=${cursor.pageId.raw}, document.pages.empty)"
        )
        return
    }

    // 2. eraserRadiusEmu 산출 — Pre-144 정합 (radius = baseWidth * 2 typography point → EMU).
    //    baseWidth 는 PenConfig 의 typography point 단위 (CoordinateSystem.pointToEMU SSoT).
    val eraserRadiusEmu = CoordinateSystem.pointToEMU(penConfig.baseWidth * 2f)

    // 3. first frame eraseStrokeElementsAt — firstHit 의 page-local EMU 좌표 사용.
    // PointEMU.x/y (Long EMU, DOCUNOTE-163 Phase 1 Stage 4 정합) / pointToEMU (Long EMU 반환, DOCUNOTE-163
    // Phase 1 Stage 2 정합) → eraseStrokeElementsAt(eraserCenterX: Long, eraserCenterY: Long, eraserRadius: Long)
    // (DOCUNOTE-164 Phase 2 Stage 6 정합) 직접 정합 — narrow conversion 0.
    handwritingViewModel.eraseStrokeElementsAt(
        pageId = targetPageId,
        eraserCenterX = firstHit.point.x,
        eraserCenterY = firstHit.point.y,
        eraserRadius = eraserRadiusEmu
    )

    if (BuildConfig.DEBUG) {
        Log.d(
            TAG,
            "runEraserPath first frame: targetPageId=${targetPageId.raw}, " +
                "pageLocalEMU=(${firstHit.point.x}, ${firstHit.point.y}), " +
                "radiusEmu=$eraserRadiusEmu"
        )
    }

    // 4. drag / up loop — per-frame eraseStrokeElementsAt + up 시점 cancelLiveStroke.
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Main)
        val pressedCount = event.changes.count { it.pressed }

        // 2-finger 진입 → cancelLiveStroke + gesture 종료 (consume 0 → outer Box pinch zoom +
        //   pan 위임). ERASER path 는 liveStrokePoints 갱신 0 이나 cancelLiveStroke 호출은
        //   defensive guard 정합 (PEN path 의 cancelLiveStroke 호출 패턴 보존 — InkPreviewLayer
        //   상태 reset 안전성).
        if (pressedCount >= 2) {
            handwritingViewModel.cancelLiveStroke()
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "runEraserPath cancelLiveStroke: 2-finger detected mid-stroke")
            }
            return
        }

        // 1-finger 만 — change 추적.
        val change = event.changes.first()

        if (change.changedToUp()) {
            // up — cancelLiveStroke (UDQ_ITER11-4 = A 정합 — mutation 0). endLiveStroke /
            //   AddOverlay dispatch 0 — ERASER stroke 자체는 Document 에 추가 안 됨.
            handwritingViewModel.cancelLiveStroke()
            if (BuildConfig.DEBUG) {
                Log.d(
                    TAG,
                    "runEraserPath up — cancelLiveStroke (UDQ_ITER11-4 = A — mutation 0): " +
                        "targetPageId=${targetPageId.raw}"
                )
            }
            change.consume()
            return
        } else {
            // drag — per-frame eraseStrokeElementsAt (Pre-144 per-frame hit-test 정합).
            //   DOCUNOTE-158 Iteration 15 Stage 2 — transformStateProvider lambda cascading
            //   (D_ITER15-1 = B + UDQ_ITER15-2 = C 정합 — Iter 14 Stage 3 의 transformState
            //   snapshot 인자 폐기).
            //   DOCUNOTE-158 Iteration 17 Stage 3 — transformOriginFraction lambda cascading
            //   (D_ITER17-2 = α + UDQ_ITER17-3 = A 정합 — Iter 15 Stage 2 sibling — RC-ORIGIN-PIVOT-IGNORED
            //   회복). drag move 좌표 = screen space (zoomed) → 본문 첫 줄 `transformStateProvider()` /
            //   `transformOriginFractionXProvider()` / `transformOriginFractionYProvider()` invoke fresh
            //   read → inverse transform pivot 정확 적용 (gesture 진행 중 zoom anchor 변화 시점에도
            //   closure stale capture 차단).
            val hit = viewportManager.contentPixelToPageLocalEMU(
                document = document,
                contentX = change.position.x,
                contentY = change.position.y,
                dpi = dpi,
                transformStateProvider = transformStateProvider,
                transformOriginFractionXProvider = transformOriginFractionXProvider,
                transformOriginFractionYProvider = transformOriginFractionYProvider
            )
            if (hit != null) {
                // PointEMU.x/y (Long EMU, DOCUNOTE-163 Phase 1 Stage 4 정합) / pointToEMU (Long EMU 반환,
                // DOCUNOTE-163 Phase 1 Stage 2 정합) → eraseStrokeElementsAt(eraserCenterX: Long, eraserCenterY: Long,
                // eraserRadius: Long) (DOCUNOTE-164 Phase 2 Stage 6 정합) 직접 정합 — narrow conversion 0.
                handwritingViewModel.eraseStrokeElementsAt(
                    pageId = targetPageId,
                    eraserCenterX = hit.point.x,
                    eraserCenterY = hit.point.y,
                    eraserRadius = eraserRadiusEmu
                )
            }
            // hit == null (cumulative content 영역 밖) 인 경우 frame skip — 사용자가 viewport
            //   밖으로 ERASER 를 끌고 나갔다 다시 들어올 때 자연스러운 path 재개.
            change.consume()
        }
    }
}

/**
 * Touch + Switch OFF + InputMode.TextInput 입력의 cursor placement tap 본문
 * (DOCUNOTE-158 Iteration 9 Stage 1 — TapToMoveCursorLayer 본문 흡수 — Iter 5 Stage 3 +
 * Iter 6 Stage 3 + Iter 7 Stage 2 산출 정합 보존).
 *
 * # 본문 흡수 path
 *
 * 1. **multi-touch detection** — 매 frame `pressedCount >= 2` 검증 시 tap cancel + 즉시 return
 *    (consume 0 → outer Box 의 pinch zoom + pan path 위임 — Iter 6 Stage 5 산출 정합).
 *    DOCUNOTE-158 Iteration 19 Stage 4 — D_ITER19-4 = B (RC-TWO-FINGER-PAN fix) 영역 보강 —
 *    runStrokePath / runEraserPath / runShapePath sibling 본문 패턴 정합 (DRY). 본 path 는
 *    mid-tap live state 0 이므로 cancel target 부재 (state mutation 0).
 * 2. **drag detection** — touchSlop 초과 movement 시 tap cancel + 즉시 return (consume 0 →
 *    outer Box 의 1-finger Touch panning 위임 — Iter 8 Stage 1 산출 정합).
 * 3. **up detection** — drag 미발생 + change.changedToUp() 진입 시:
 *    - viewportManager.contentPixelToPageLocalEMU → [PageLocalHit] non-null 분기 안:
 *      - [EditorCommand.MoveCursor] + [CursorTarget.Coordinate] dispatch.
 *      - [onTapDispatched] callback 호출.
 *      - change.consume() (defensive — drag 가 outer Box 로 새지 않도록 보호).
 *    - [PageLocalHit] null (빈 영역 tap) → dispatch 0 + callback 호출 0 (UDQ_ITER5-13 = A 정합).
 *
 * # firstDown.consume() — 미수행
 *
 * 본 helper 는 firstDown.consume() 을 호출하지 않는다 (caller 의 when 분기에서도 호출 0). drag
 * 진입 시 outer Box 의 1-finger Touch panning path 위임이 가능해야 함 (Iter 8 Stage 1 산출
 * 정합).
 *
 * @param firstDown 첫 down [androidx.compose.ui.input.pointer.PointerInputChange] (caller 가
 *   awaitFirstDown 으로 획득).
 * @param touchSlop drag detection threshold (caller 의 viewConfiguration.touchSlop).
 * @param document 현재 [Document].
 * @param editorViewModel [EditorViewModel] 인스턴스.
 * @param viewportManager [ViewportManager] 인스턴스.
 * @param transformStateProvider 현재 [TransformState] 를 제공하는 lambda (DOCUNOTE-158 Iteration
 *   15 Stage 2 — D_ITER15-1 = B + UDQ_ITER15-2 = C 정합 — Iter 14 Stage 3 의 `transformState:
 *   TransformState` snapshot 인자 폐기). [dispatchTapAtContentPixel] 호출 site 로 lambda 자체가
 *   cascading — tap 의 content pixel 좌표 (screen space, zoomed) → page-local EMU 환산 시점에
 *   `transformStateProvider()` invoke fresh read → inverse transform 적용 (closure stale capture
 *   차단).
 * @param transformOriginFractionXProvider graphicsLayer
 *   [androidx.compose.ui.graphics.TransformOrigin] X fraction (0~1) 의 fresh read lambda
 *   (DOCUNOTE-158 Iteration 17 Stage 3 — D_ITER17-2 = α + UDQ_ITER17-3 = A 정합 — Iter 15 Stage 2
 *   sibling lambda 패턴). [dispatchTapAtContentPixel] 호출 site 로 lambda 자체가 cascading —
 *   tap up 시점의 inverse transform pivot 결선 (RC-ORIGIN-PIVOT-IGNORED 회복).
 * @param transformOriginFractionYProvider graphicsLayer
 *   [androidx.compose.ui.graphics.TransformOrigin] Y fraction (0~1) 의 fresh read lambda
 *   (DOCUNOTE-158 Iteration 17 Stage 3 — D_ITER17-2 = α + UDQ_ITER17-3 = A 정합 — Iter 15 Stage 2
 *   sibling lambda 패턴). [dispatchTapAtContentPixel] 호출 site 로 lambda 자체가 cascading —
 *   tap up 시점의 inverse transform pivot 결선 (RC-ORIGIN-PIVOT-IGNORED 회복).
 * @param dpi content space pixel ↔ EMU 변환의 dpi.
 * @param onTapDispatched [EditorCommand.MoveCursor] dispatch 직후 호출되는 callback.
 */
private suspend fun AwaitPointerEventScope.runTapPath(
    firstDown: androidx.compose.ui.input.pointer.PointerInputChange,
    touchSlop: Float,
    document: Document,
    editorViewModel: EditorViewModel,
    viewportManager: ViewportManager,
    transformStateProvider: () -> TransformState,
    transformOriginFractionXProvider: () -> Float,
    transformOriginFractionYProvider: () -> Float,
    dpi: Float,
    onTapDispatched: () -> Unit
) {
    // tap detection — drag threshold 단일 검증 (KISS 정합).
    val initialPosition = firstDown.position
    var hasMoved = false

    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Main)
        val pressedCount = event.changes.count { it.pressed }

        // 2-finger 진입 → tap cancel + gesture 종료 (consume 0 → outer Box pinch zoom + pan
        //   위임 — Iter 8 Stage 1 산출 정합). DOCUNOTE-158 Iteration 19 Stage 4 — D_ITER19-4 = B
        //   (RC-TWO-FINGER-PAN fix) 영역. runStrokePath / runEraserPath / runShapePath sibling
        //   본문 패턴 정합 (DRY) — 본 path 는 mid-tap live state 0 이므로 cancel target 부재
        //   (state mutation 0).
        if (pressedCount >= 2) {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "runTapPath cancelled — 2-finger detected mid-tap")
            }
            return
        }

        val change = event.changes.first()

        // drag 검증 — touchSlop 초과 movement 시 tap cancel (consume 0 → outer Box panning
        //   위임).
        val deltaX = change.position.x - initialPosition.x
        val deltaY = change.position.y - initialPosition.y
        if (!hasMoved && (abs(deltaX) > touchSlop || abs(deltaY) > touchSlop)) {
            hasMoved = true
            if (BuildConfig.DEBUG) {
                Log.d(
                    TAG,
                    "runTapPath cancelled — drag detected (delta=($deltaX, $deltaY), " +
                        "touchSlop=$touchSlop)"
                )
            }
            return
        }

        if (change.changedToUp()) {
            // up — drag 미발생 시점에 tap dispatch (cursor placement).
            if (!hasMoved) {
                dispatchTapAtContentPixel(
                    document = document,
                    editorViewModel = editorViewModel,
                    viewportManager = viewportManager,
                    transformStateProvider = transformStateProvider,
                    transformOriginFractionXProvider = transformOriginFractionXProvider,
                    transformOriginFractionYProvider = transformOriginFractionYProvider,
                    dpi = dpi,
                    contentX = change.position.x,
                    contentY = change.position.y,
                    onTapDispatched = onTapDispatched
                )
                change.consume()
            }
            return
        }
    }
}

/**
 * Touch tap 의 content pixel 좌표를 page-local EMU 로 변환하고
 * [EditorCommand.MoveCursor] dispatch + [onTapDispatched] callback 호출의 본문을 분리한다
 * (DOCUNOTE-158 Iteration 9 Stage 1 — TapToMoveCursorLayer.dispatchTapAtContentPixel 본문 흡수 —
 * Iter 5 Stage 3 + Iter 6 Stage 3 산출 정합 보존).
 *
 * @param document 현재 [Document].
 * @param editorViewModel [EditorViewModel] 인스턴스.
 * @param viewportManager [ViewportManager] 인스턴스.
 * @param transformStateProvider 현재 [TransformState] 를 제공하는 lambda (DOCUNOTE-158 Iteration
 *   15 Stage 2 — D_ITER15-1 = B + UDQ_ITER15-2 = C 정합 — Iter 14 Stage 3 의 `transformState:
 *   TransformState` snapshot 인자 폐기). [ViewportManager.contentPixelToPageLocalEMU] 의 inverse
 *   transform 결선을 매 호출 fresh read 로 보장 — tap 의 [contentX] / [contentY] (screen space,
 *   zoomed) → content space (unzoomed) 환산 시점에 `transformStateProvider()` invoke 가 fresh
 *   TransformState 산출 (closure stale capture 차단).
 * @param transformOriginFractionXProvider graphicsLayer
 *   [androidx.compose.ui.graphics.TransformOrigin] X fraction (0~1) 의 fresh read lambda
 *   (DOCUNOTE-158 Iteration 17 Stage 3 — D_ITER17-2 = α + UDQ_ITER17-3 = A 정합 — Iter 15 Stage 2
 *   sibling lambda 패턴). [ViewportManager.contentPixelToPageLocalEMU] 안에서 cumulative content
 *   width pixel 곱으로 screen pixel pivot 환산 → [TransformState.screenToContent] 의 inverse
 *   transform pivot 결선 (RC-ORIGIN-PIVOT-IGNORED 회복).
 * @param transformOriginFractionYProvider graphicsLayer
 *   [androidx.compose.ui.graphics.TransformOrigin] Y fraction (0~1) 의 fresh read lambda
 *   (DOCUNOTE-158 Iteration 17 Stage 3 — D_ITER17-2 = α + UDQ_ITER17-3 = A 정합 — Iter 15 Stage 2
 *   sibling lambda 패턴). [ViewportManager.contentPixelToPageLocalEMU] 안에서 cumulative content
 *   height pixel 곱으로 screen pixel pivot 환산 → [TransformState.screenToContent] 의 inverse
 *   transform pivot 결선 (RC-ORIGIN-PIVOT-IGNORED 회복).
 * @param dpi content space pixel ↔ EMU 변환의 dpi.
 * @param contentX tap 의 content space x (px). Iter 14 Stage 3 이후 outer Box (graphicsLayer
 *   외부) 의 screen space (zoomed) 좌표 — Iter 15 Stage 2 이후 본 함수가
 *   [viewportManager.contentPixelToPageLocalEMU] 에 [transformStateProvider] lambda cascading 으로
 *   inverse transform 위임 (fresh read 정합).
 * @param contentY tap 의 content space y (px). Iter 14 Stage 3 이후 outer Box (graphicsLayer
 *   외부) 의 screen space (zoomed) 좌표 — Iter 15 Stage 2 이후 본 함수가
 *   [viewportManager.contentPixelToPageLocalEMU] 에 [transformStateProvider] lambda cascading 으로
 *   inverse transform 위임 (fresh read 정합).
 * @param onTapDispatched [EditorCommand.MoveCursor] dispatch 직후 호출되는 callback.
 */
private fun dispatchTapAtContentPixel(
    document: Document,
    editorViewModel: EditorViewModel,
    viewportManager: ViewportManager,
    transformStateProvider: () -> TransformState,
    transformOriginFractionXProvider: () -> Float,
    transformOriginFractionYProvider: () -> Float,
    dpi: Float,
    contentX: Float,
    contentY: Float,
    onTapDispatched: () -> Unit
) {
    val hit: PageLocalHit? = viewportManager.contentPixelToPageLocalEMU(
        document = document,
        contentX = contentX,
        contentY = contentY,
        dpi = dpi,
        transformStateProvider = transformStateProvider,
        transformOriginFractionXProvider = transformOriginFractionXProvider,
        transformOriginFractionYProvider = transformOriginFractionYProvider
    )

    // UDQ_ITER5-13 = A 정합 — 빈 영역 tap (hit == null) 은 dispatch 0.
    if (hit == null) {
        if (BuildConfig.DEBUG) {
            Log.d(
                TAG,
                "tap ignored: no PageLocalHit at content ($contentX, $contentY)"
            )
        }
        return
    }

    // EditorCommand.MoveCursor dispatch.
    editorViewModel.dispatch(
        EditorCommand.MoveCursor(
            target = CursorTarget.Coordinate(
                pageId = hit.pageId,
                pointPageLocal = hit.point
            )
        )
    )

    if (BuildConfig.DEBUG) {
        Log.d(
            TAG,
            "MoveCursor dispatched: PointerType=Touch, pageId=${hit.pageId.raw}, " +
                "pageLocalEMU=(${hit.point.x}, ${hit.point.y})"
        )
    }

    // onTapDispatched callback 호출 (Iter 6 Stage 3 산출 정합 보존).
    onTapDispatched()
}

/**
 * [Cursor.pageId] 를 우선 사용하여 endLiveStroke targetPageId 를 결정한다
 * (DOCUNOTE-158 Iteration 9 Stage 1 — InkInputLayer.resolveTargetPageId 본문 흡수 —
 * D_ITER4-6 = B + UDQ_ITER4-6 = A + D_ITER5-3 = A 정합 보존).
 *
 * # 결정 정책
 *
 * 1. **D_ITER4-6 = B**: [Cursor.pageId] 가 [Document.pages] 안에 존재하면 그대로 사용.
 * 2. **UDQ_ITER4-6 = A fallback**: cursor.pageId 가 [Document.pages] 안에 존재하지 않는 경우
 *    첫 [PermanentPage] 를 fallback 으로 사용. **D_ITER5-3 = A** — fallback 진입 시점에
 *    [Log.w] 로 명시 로깅 (silent failure 가시성 정합).
 * 3. **fallback 도 실패** (document.pages 가 모두 EphemeralPage 이거나 빈 list — 이론상 도달
 *    불가) → `null` 반환. 호출자 ([runStrokePath]) 가 별도 [Log.w] + cancelLiveStroke 처리.
 *
 * @param document 현재 [Document].
 * @param cursor 현재 [Cursor].
 * @return endLiveStroke 의 targetPageId. 결정 불가 시 `null`.
 */
private fun resolveTargetPageId(
    document: Document,
    cursor: Cursor
): PageId? {
    // 1. cursor.pageId 가 document.pages 안에 존재하면 그대로 사용 (D_ITER4-6 = B).
    val cursorPage = document.pages.firstOrNull { it.id == cursor.pageId }
    if (cursorPage != null) {
        return cursorPage.id
    }

    // 2. UDQ_ITER4-6 = A fallback — 첫 PermanentPage. D_ITER5-3 = A silent failure 로깅 보강.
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

/**
 * [InputMode.ShapeDrawing] 입력의 도형 그리기 stroke 본문 (DOCUNOTE-158 Iteration 13 Stage 3 —
 * RC-SHAPE-4 + D_ITER13-1 = A + UDQ_ITER13-4 = A + UDQ_ITER13-5 = B 정합).
 *
 * # 책임
 *
 * Pre-144 UnifiedGestureLayer 의 도형 그리기 path 를 결선한다. ShapeDrawing path 는 PointerType
 * 무관 (Stylus / Eraser / Touch / Mouse 모두 받음 — caller 의 ShapeDrawing 분기가 mode-driven
 * routing 결정) 으로 (1) drag start [ShapeViewModel.startDrawing] (2) drag move
 * [ShapeViewModel.updateDrawing] (3) drag up [ShapeViewModel.commitShape] path 를 수행한다.
 *
 * [ShapeViewModel.commitShape] 본문은 최소 도형 크기 검증 ([ShapeViewModel] 의 `MIN_SHAPE_SIZE_EMU`
 * — 91440 EMU ≈ 1mm) + [EditorCommand.AddOverlay] dispatch 를 자체 수행 — 본 helper 는 별도
 * dispatch path 부재 (책임 분리 — ShapeViewModel = 도형 산출 + dispatch SSoT).
 *
 * # 본문
 *
 * 1. **first hit** — [ViewportManager.contentPixelToPageLocalEMU] 위임. hit miss 시 gesture 종료
 *    (cumulative content 영역 밖 — 도형 그리기 시작 0).
 * 2. **targetPageId 결정** — [resolveTargetPageId] 위임 (D_ITER4-6 = B + UDQ_ITER4-6 = A 정합 —
 *    cursor.pageId 우선 + 첫 [PermanentPage] fallback). 결정 실패 시 [Log.w] 로 silent failure
 *    가시성 보강 후 즉시 return (Document 에 PermanentPage 가 단 하나도 없는 이론상 도달 불가
 *    path).
 * 3. **startDrawing** — first hit 의 page-local [com.starpiece.docunote.domain.layout.model.PointEMU]
 *    로 [ShapeViewModel.startDrawing] dispatch — [ShapeViewModel.liveShapeState] StateFlow 활성화
 *    (UDQ_ITER13-5 = B SSoT — ShapeLayer 의 collectAsState 결선 자연 시각화).
 * 4. **drag / up loop** — awaitPointerEvent(Main pass) 추적:
 *    - **2-finger 진입** → [ShapeViewModel.cancelDrawing] + gesture 종료 (consume 0, outer Box
 *      의 multi-touch only path 위임 — Iter 8 Stage 1 산출 정합).
 *    - **drag** → [ViewportManager.contentPixelToPageLocalEMU] 변환 + [ShapeViewModel.updateDrawing]
 *      dispatch (page-local PointEMU). hit == null (cumulative content 영역 밖) 인 경우 frame
 *      skip — 사용자가 viewport 밖으로 끌고 나갔다 다시 들어올 때 자연스러운 path 재개 (도형
 *      end 좌표는 마지막 hit 좌표 보존).
 *    - **up** → [ShapeViewModel.commitShape] dispatch (targetPageId 인자) + change.consume() +
 *      return. ShapeViewModel 본문이 최소 도형 크기 검증 + AddOverlay dispatch 자체 수행.
 *
 * # firstDown.consume() — caller 책임
 *
 * 본 helper 는 firstDown.consume() 을 직접 호출하지 않는다 — caller (EditorInputLayer 본문 안
 * ShapeDrawing 분기) 가 routing 결정 직후 firstDown.consume() 즉시 호출 (Iter 9 Stage 1 의
 * PointerType.Stylus / Eraser / Touch+fingerAsPenEnabled 분기 패턴 정합).
 *
 * # PointerType 무관 routing (UDQ_ITER13-4 = A 정합)
 *
 * 본 helper 는 firstDown.type 별 분기 0 — caller 의 ShapeDrawing 분기가 PointerType 무관 모든
 * 입력을 본 helper 로 routing. Pre-144 UnifiedGestureLayer 의 mode-driven path 정합 (도형 그리기
 * 시점에 사용자가 손가락 / 스타일러스 / 마우스 모두 사용 가능).
 *
 * @param firstDown 첫 down [androidx.compose.ui.input.pointer.PointerInputChange] (caller 가
 *   awaitFirstDown 으로 획득 + consume 처리).
 * @param document 현재 [Document].
 * @param cursor 현재 [Cursor] (commitShape targetPageId 결정 source — D_ITER4-6 = B 정합).
 * @param shapeViewModel [ShapeViewModel] 인스턴스 — startDrawing / updateDrawing / commitShape /
 *   cancelDrawing dispatch 진입점.
 * @param viewportManager [ViewportManager] 인스턴스.
 * @param transformStateProvider 현재 [TransformState] 를 제공하는 lambda (DOCUNOTE-158 Iteration
 *   15 Stage 2 — D_ITER15-1 = B + UDQ_ITER15-2 = C 정합 — Iter 14 Stage 3 의 `transformState:
 *   TransformState` snapshot 인자 폐기). [ViewportManager.contentPixelToPageLocalEMU] 의 inverse
 *   transform 결선을 매 호출 fresh read 로 보장 — 본 helper 안 firstHit + drag loop 의 두 호출
 *   site 에 lambda 자체가 cascading. gesture 진행 중 zoom / pan 변화 시점에도 closure stale
 *   capture 차단 (RC-GESTURE-TRANSFORM-PERSIST).
 * @param transformOriginFractionXProvider graphicsLayer
 *   [androidx.compose.ui.graphics.TransformOrigin] X fraction (0~1) 의 fresh read lambda
 *   (DOCUNOTE-158 Iteration 17 Stage 3 — D_ITER17-2 = α + UDQ_ITER17-3 = A 정합 — Iter 15 Stage 2
 *   sibling lambda 패턴). 본 helper 안 firstHit + drag loop 의 두 호출 site 에 lambda 자체가
 *   cascading — [ViewportManager.contentPixelToPageLocalEMU] 본문 안에서 cumulative content
 *   width pixel 곱으로 screen pixel pivot 환산 → [TransformState.screenToContent] 의 inverse
 *   transform pivot 결선 (RC-ORIGIN-PIVOT-IGNORED 회복).
 * @param transformOriginFractionYProvider graphicsLayer
 *   [androidx.compose.ui.graphics.TransformOrigin] Y fraction (0~1) 의 fresh read lambda
 *   (DOCUNOTE-158 Iteration 17 Stage 3 — D_ITER17-2 = α + UDQ_ITER17-3 = A 정합 — Iter 15 Stage 2
 *   sibling lambda 패턴). 본 helper 안 firstHit + drag loop 의 두 호출 site 에 lambda 자체가
 *   cascading — [ViewportManager.contentPixelToPageLocalEMU] 본문 안에서 cumulative content
 *   height pixel 곱으로 screen pixel pivot 환산 → [TransformState.screenToContent] 의 inverse
 *   transform pivot 결선 (RC-ORIGIN-PIVOT-IGNORED 회복).
 * @param dpi content space pixel ↔ EMU 변환의 dpi.
 *
 * @see ShapeViewModel.startDrawing
 * @see ShapeViewModel.updateDrawing
 * @see ShapeViewModel.commitShape
 * @see ShapeViewModel.cancelDrawing
 * @see InputMode.ShapeDrawing
 */
private suspend fun AwaitPointerEventScope.runShapePath(
    firstDown: androidx.compose.ui.input.pointer.PointerInputChange,
    document: Document,
    cursor: Cursor,
    shapeViewModel: ShapeViewModel,
    viewportManager: ViewportManager,
    transformStateProvider: () -> TransformState,
    transformOriginFractionXProvider: () -> Float,
    transformOriginFractionYProvider: () -> Float,
    dpi: Float
) {
    // 첫 down 시점에 이미 multi-touch 라면 (e.g., 2 finger 동시 down) 즉시 gesture 종료 —
    //   outer Box 의 multi-touch only path 위임 (Iter 8 Stage 1 산출 정합 — runStrokePath
    //   sibling pattern).
    val initialPressedCount = currentEvent.changes.count { it.pressed }
    if (initialPressedCount >= 2) {
        return
    }

    // 1. first hit — content-pixel → page-local EMU 변환.
    //   DOCUNOTE-158 Iteration 15 Stage 2 — transformStateProvider lambda cascading (D_ITER15-1 = B
    //   + UDQ_ITER15-2 = C 정합 — Iter 14 Stage 3 의 transformState snapshot 인자 폐기).
    //   DOCUNOTE-158 Iteration 17 Stage 3 — transformOriginFraction lambda cascading (D_ITER17-2 = α
    //   + UDQ_ITER17-3 = A 정합 — Iter 15 Stage 2 sibling lambda 패턴 — RC-ORIGIN-PIVOT-IGNORED 회복).
    //   outer Box pointerInput 좌표 = screen space (zoomed) → ViewportManager.contentPixelToPageLocalEMU
    //   의 본문 첫 줄 `transformStateProvider()` invoke 가 fresh TransformState 산출 +
    //   `transformOriginFractionXProvider()` / `transformOriginFractionYProvider()` invoke 가 fresh
    //   pivot fraction 산출 → screenToContent inverse 정확 적용 (closure stale capture 차단).
    val firstHit: PageLocalHit = viewportManager.contentPixelToPageLocalEMU(
        document = document,
        contentX = firstDown.position.x,
        contentY = firstDown.position.y,
        dpi = dpi,
        transformStateProvider = transformStateProvider,
        transformOriginFractionXProvider = transformOriginFractionXProvider,
        transformOriginFractionYProvider = transformOriginFractionYProvider
    ) ?: run {
        // 어느 page 에도 hit 안 함 (cumulative content 영역 밖) — gesture 종료.
        if (BuildConfig.DEBUG) {
            Log.d(
                TAG,
                "runShapePath: firstHit miss at content " +
                    "(${firstDown.position.x}, ${firstDown.position.y}) — gesture 종료"
            )
        }
        return
    }

    // 2. targetPageId 결정 — resolveTargetPageId 위임 (D_ITER4-6 = B + UDQ_ITER4-6 = A 정합).
    //    Pre-144 의 도형 그리기 path 는 cursor.pageId 우선 (사용자가 cursor 가 위치한 page 안에
    //    도형 그릴 가능성 높음) + 첫 PermanentPage fallback (이론상 도달 불가 path).
    //
    //    R_NEW: firstHit.pageId 사용 vs resolveTargetPageId — runStrokePath 와 sibling 정합으로
    //    resolveTargetPageId 위임. 사용자가 ShapeDrawing 모드 진입 + drag 시점에 cursor.pageId
    //    와 firstHit.pageId 가 동일하면 변경 0; 불일치 시 cursor.pageId 우선 (Pre-144 정합).
    val targetPageId = resolveTargetPageId(document, cursor)
    if (targetPageId == null) {
        Log.w(
            TAG,
            "runShapePath skipped: no resolvable target PageId " +
                "(cursor.pageId=${cursor.pageId.raw}, document.pages.empty)"
        )
        return
    }

    // 3. startDrawing — first hit 의 page-local PointEMU 로 ShapeViewModel.liveShapeState 활성화.
    //    PointEMU 는 firstHit.point 직접 활용 (PageLocalHit.point: PointEMU 정합).
    shapeViewModel.startDrawing(firstHit.point)

    if (BuildConfig.DEBUG) {
        Log.d(
            TAG,
            "runShapePath startDrawing: targetPageId=${targetPageId.raw}, " +
                "pageLocalEMU=(${firstHit.point.x}, ${firstHit.point.y})"
        )
    }

    // 4. drag / up loop.
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Main)
        val pressedCount = event.changes.count { it.pressed }

        // 2-finger 진입 → cancelDrawing + gesture 종료 (consume 0 → outer Box pinch zoom + pan
        //   위임 — Iter 8 Stage 1 산출 정합).
        if (pressedCount >= 2) {
            shapeViewModel.cancelDrawing()
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "runShapePath cancelDrawing: 2-finger detected mid-drawing")
            }
            return
        }

        // 1-finger 만 — change 추적.
        val change = event.changes.first()

        if (change.changedToUp()) {
            // up — commitShape (ShapeViewModel 본문이 최소 도형 크기 검증 + AddOverlay dispatch
            //   자체 수행 — 본 helper 는 dispatch path 부재).
            shapeViewModel.commitShape(targetPageId)
            if (BuildConfig.DEBUG) {
                Log.d(
                    TAG,
                    "runShapePath commitShape: targetPageId=${targetPageId.raw}"
                )
            }
            change.consume()
            return
        } else {
            // drag — updateDrawing (page-local PointEMU 변환 → ShapeViewModel.liveShapeState 갱신
            //   → ShapeLayer 의 collectAsState 자연 시각화 — UDQ_ITER13-5 = B SSoT 정합).
            //   DOCUNOTE-158 Iteration 15 Stage 2 — transformStateProvider lambda cascading
            //   (D_ITER15-1 = B + UDQ_ITER15-2 = C 정합 — Iter 14 Stage 3 의 transformState
            //   snapshot 인자 폐기).
            //   DOCUNOTE-158 Iteration 17 Stage 3 — transformOriginFraction lambda cascading
            //   (D_ITER17-2 = α + UDQ_ITER17-3 = A 정합 — Iter 15 Stage 2 sibling — RC-ORIGIN-PIVOT-IGNORED
            //   회복). drag move 좌표 = screen space (zoomed) → 본문 첫 줄 `transformStateProvider()` /
            //   `transformOriginFractionXProvider()` / `transformOriginFractionYProvider()` invoke fresh
            //   read → inverse transform pivot 정확 적용 (gesture 진행 중 zoom anchor 변화 시점에도
            //   closure stale capture 차단).
            val hit = viewportManager.contentPixelToPageLocalEMU(
                document = document,
                contentX = change.position.x,
                contentY = change.position.y,
                dpi = dpi,
                transformStateProvider = transformStateProvider,
                transformOriginFractionXProvider = transformOriginFractionXProvider,
                transformOriginFractionYProvider = transformOriginFractionYProvider
            )
            if (hit != null) {
                shapeViewModel.updateDrawing(hit.point)
            }
            // hit == null (cumulative content 영역 밖) 인 경우 frame skip — 도형 end 좌표는
            //   마지막 hit 좌표 보존 (사용자가 viewport 밖으로 끌고 나갔다 다시 들어올 때
            //   자연스러운 path 재개).
            change.consume()
        }
    }
}
