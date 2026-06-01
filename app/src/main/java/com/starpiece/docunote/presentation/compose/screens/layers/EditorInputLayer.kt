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
import com.starpiece.docunote.application.viewmodel.element.ElementControllerSet
import com.starpiece.docunote.application.viewmodel.element.ElementTransformController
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
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.InputCoordinateResolver
import com.starpiece.docunote.presentation.rendering.PageLocalHit
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.atan2

private const val TAG = "EditorInputLayer"

/**
 * 통합 입력 Layer Composable (  — +
 * + + + + +
 * 정합).
 *
 * # 책임 ( — ~8 산출 흡수 + firstDown.type when 분기 통합 routing)
 *
 * 본 Composable 은 기존 [InkInputLayer] ( +  +  +
 *  + ) + [TapToMoveCursorLayer] ( +  +
 * ) 두 Layer 의 본문을 흡수하여 단일 [pointerInput] modifier + 단일
 * [awaitEachGesture] body 안에서 [firstDown.type] when 분기로 routing 결정한다
 * A 정합 — sub-area A2-1 Z-order 충돌 회피).
 *
 * ## Product Semantics (Reworked Investigation 정합 +  ShapeDrawing 분기)
 *
 * | 입력 | InputMode | fingerAsPenEnabled | 처리 path |
 * |------|:---------:|:------------------:|-----------|
 * | 모든 PointerType (Stylus/Eraser/Touch/Mouse) | ShapeDrawing | 무관 | [runShapePath] (도형 그리기 — ) |
 * | [PointerType.Stylus] / [PointerType.Eraser] | TextInput / HandwritingInput | 무관 | [runStrokePath] (손글씨 입력) |
 * | [PointerType.Touch] | TextInput / HandwritingInput | true | [runStrokePath] (Finger as Pen fallback) |
 * | [PointerType.Touch] | TextInput | false | [runTapPath] (cursor placement) |
 * | [PointerType.Touch] | HandwritingInput | false | skip (consume 0 → outer Box 위임) |
 * | [PointerType.Mouse] / Unknown | TextInput / HandwritingInput | 무관 | skip (defensive — consume 0) |
 *
 * skip 동작은 firstDown.consume() 미수행 + `return@awaitEachGesture` 로 구현된다. 부모 (outer
 * Box) 의 [androidx.compose.foundation.gestures.awaitEachGesture] path ( 산출 —
 * 1-finger Touch panning + multi-touch pinch zoom + pan) 가 자연 dispatch 받는다.
 *
 * ** — InputMode.ShapeDrawing 분기 우선 routing**: [InputMode.ShapeDrawing]
 * 진입 시점은 PointerType 무관하게 [runShapePath] 로 routing 된다. 사용자가 ShapeDrawing 모드
 * 토글 후 발생하는 모든 pointer 입력은 도형 그리기 path 로 흡수
 * (ShapeDrawing 은 mode-driven path). [shapeViewModel] 인자가 null 인 경우 (Preview /
 * 테스트 호출자) ShapeDrawing 분기 진입 0 → 기존 firstDown.type when 분기로 fallback.
 *
 * # — 통합 Composable 신설 (sub-area A2-1 Z-order 충돌 회피)
 *
 * 기존 두 Layer (InkInputLayer + TapToMoveCursorLayer) 는 outer Box 의 sibling 으로 placement
 * 되어 동일한 PointerType.Touch + fingerAsPenEnabled=true 입력에 대해 두 Layer 가 동시 dispatch
 * 받는 sub-area A2-1 Z-order 충돌이 존재했다 ( 의 trade-off 영역). 본 Stage
 * 1 영역에서 두 Layer 의 본문을 단일 Composable 에 흡수하여 awaitEachGesture body 안 firstDown.type
 * when 분기로 routing 결정 — 충돌 path 제거.
 *
 * # — 기존 두 Layer 폐기 ( 영역)
 *
 * 본  영역에서는 [EditorInputLayer] 만 신설된다. 기존 [InkInputLayer] +
 * [TapToMoveCursorLayer] 의 폐기는  영역으로 분리 —  의 EditorCanvas 호출 site
 * 정합 +  의 Verification 후  에서 폐기 안전 확정.
 *
 * # — when (inputMode) 분기 폐기 ( 영역)
 *
 * 본 Composable 의 caller 인 [com.starpiece.docunote.presentation.compose.screens.EditorCanvas]
 * 의 `when (inputMode)` 분기 path ( 산출 — TextInput / HandwritingInput /
 * ShapeDrawing 별 Layer Composable instantiation) 는 본 Composable 에 [inputMode] 인자 cascading
 * 만 수행하고 분기 path 자체는 본  영역 외 ( 영역). 본 Composable 은 항상 mount
 * 되고 awaitEachGesture body 의 when (firstDown.type) + when (inputMode) inner 분기로 routing.
 *
 * # — touchSlop / drag detection (runTapPath helper 안 직접)
 *
 * [runTapPath] 본문 안에서 [PointerInputScope.viewConfiguration].touchSlop 사용 + drag detection
 * (cumulative position - initialPosition 거리 비교) 를 직접 수행 ( 산출 정합 보존).
 *
 * # pointerInput key — (fingerAsPenEnabled, inputMode, penConfig) —  갱신
 *
 * `pointerInput(fingerAsPenEnabled, inputMode, penConfig)` key 명시 — Switch toggle / InputMode
 * 전환 / **PenConfig 변경** 시점에 awaitEachGesture coroutine 이 cancel + 재진입한다. 진행 중
 * stroke 가 있는 경우 [HandwritingViewModel.cancelLiveStroke] 가 호출되지 않으나, `pointerInput`
 * 의 key 변경은 coroutine cancel 만 수행 (HandwritingViewModel 의 liveStrokePoints state 는 다음
 * toggle 또는 다음 stroke 의 startLiveStroke 시점에 자연 reset). KISS 정합 — toggle 빈도 낮음.
 *
 * ##  — 정합 ( root cause 차단)
 *
 *  산출 시점의 key 는 `pointerInput(fingerAsPenEnabled, inputMode)` 였다 —
 * PenConfig 인자는 외부에서 closure 로 capture 되며, key 에 미포함. PenConfig 가 변경 (DrawTab
 * Section 의 pen color / penType / baseWidth toggle) 되어도 awaitEachGesture coroutine 은
 * restart 되지 않으므로, awaitEachGesture body 의 [runStrokePath] 호출 site 가 capture 한
 * **stale PenConfig** 인스턴스가 다음 stroke 의 endLiveStroke 까지 그대로 사용된다 ( —
 *  Investigation 식별). 이로 인해 사용자가 PenConfig 를 toggle 한 직후의 stroke 가
 * 직전 PenConfig 으로 dispatch 되는 결함 path 가 존재했다.
 *
 *  영역에서 `penConfig` 를 pointerInput key 에 추가하여 PenConfig 변경 시점에 coroutine
 * 이 cancel + 재진입 → awaitEachGesture body 가 fresh PenConfig 인스턴스를 closure capture 한다.
 * Switch toggle 의존 path 자체를 차단 (사용자가 pen 종류 / 색 toggle 직후 곧바로 stroke 시작해도
 * 정상 dispatch).
 *
 * **정합** — pointerInput key 변경 시 coroutine restart 로 진행 중 stroke 가 cancel
 * 되나, PenConfig 변경 시점은 사용자 toggle (DrawTab 클릭) 으로 drag 진행 중 발생 빈도 0 →
 * 무해.  산출의 fingerAsPenEnabled key 와 동일 패턴.
 *
 * #  —  per-frame eraseStrokeElementsAt 결선
 *
 *  시점 [runStrokePath] 본문은 [com.starpiece.docunote.domain.handwriting.model.PenType]
 * 분기 0 — [com.starpiece.docunote.domain.handwriting.model.PenType.ERASER] 도 일반 stroke path
 * (startLiveStroke + endLiveStroke + AddOverlay) 로 dispatch 되어 Document 에 ERASER stroke 가
 * 추가되는 의미 위반이 존재했다 ( —  Investigation 식별, 사용자 정정 —
 * "라인 지우개 — 브러시에 닿은 라인을 제거"). 라인 지우개 path 는 (1) drag 시점에 매 frame
 * [HandwritingViewModel.eraseStrokeElementsAt] 호출 (선분-원 hit-test, radius =
 * `penConfig.baseWidth * 2` typography point) (2) up 시점에 [HandwritingViewModel.cancelLiveStroke]
 * (mutation 0 — Document 오염 회피) 였다.
 *
 *  영역에서 [runStrokePath] 본문 안 [com.starpiece.docunote.domain.handwriting.model.PenType.ERASER]
 * 분기를 신설 + 별도 [runEraserPath] helper 로 분리. ERASER path 는 startLiveStroke /
 * continueLiveStroke / endLiveStroke / [com.starpiece.docunote.domain.editor.EditorCommand.AddOverlay]
 * dispatch 0 (mutation 0 정합) — 매 frame eraseStrokeElementsAt + up 시점 cancelLiveStroke 만
 * 수행. PEN / PRESSURE_PEN / HIGHLIGHTER path 는 보존.
 *
 * **정합 — per-frame eraseStrokeElementsAt**: drag 시점 매 frame
 * [HandwritingViewModel.eraseStrokeElementsAt] 호출 (per-frame line-circle hit-test).
 * frame 단위 호출 빈도는 inputCoordinateResolver + HandwritingViewModel 의 immutable copy-on-write
 * 패턴이 흡수.
 *
 * **정합 — 기존 intersectsWithEraser legacy 알고리즘 보존**: radius 산출 공식 =
 * `CoordinateSystem.pointToEMU(penConfig.baseWidth * 2f)`. [HandwritingViewModel.eraseStrokeElementsAt]
 * 본문은 변경 0 — bounding box 빠른 필터 + 선분-원 정밀 검사 ( 알고리즘 보존).
 *
 * **정합 — cancelLiveStroke (mutation 0)**: ERASER up 시점에
 * [HandwritingViewModel.cancelLiveStroke] 만 호출 — endLiveStroke / AddOverlay dispatch 0 —
 * Document 에 ERASER stroke 자체가 추가되지 않음.
 *
 * **정합 — InkPreviewLayer ERASER cursor 시각화 보존**: 본 Stage 영역은
 * EditorInputLayer 만 변경 — [com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer]
 * 본문은 변경 0 ( Stage X 산출 ERASER cursor 시각화 분기 그대로 보존). ERASER path 는
 * liveStrokePoints state 갱신 0 이므로 InkPreviewLayer 의 cursor preview 분기가 자연 routing.
 *
 * #  — InputMode.ShapeDrawing 분기 + runShapePath sibling helper ()
 *
 *  산출 시점의 awaitEachGesture body 는 [InputMode.ShapeDrawing] 진입 시점의
 * [PointerType.Touch] 입력을 단순 skip path 로 처리했다 (consume 0 → outer Box 위임). 이로 인해
 * 도형 그리기 path 가 결선 0 — 사용자가 ShapeDrawing 모드
 * 진입 + drag 해도 도형 산출 0 ( —  Investigation 식별).
 *
 * 본  영역에서 awaitEachGesture body 안 [InputMode.ShapeDrawing] 분기 우선 routing
 * 신설 — [shapeViewModel] non-null + [inputMode] is [InputMode.ShapeDrawing] 시점에 PointerType
 * 무관하게 [runShapePath] 로 routing. [runShapePath] 본문은 [runStrokePath] / [runEraserPath]
 * sibling 패턴 정합 (— runStrokePath sibling pattern 정합) — drag start
 * ([ShapeViewModel.startDrawing]) → drag move ([ShapeViewModel.updateDrawing]) → drag up
 * ([ShapeViewModel.commitShape]) path. [ShapeViewModel.liveShapeState] StateFlow 가 SSoT
 * 으로 도형 preview 활성 (— Shape drag preview SSoT — ShapeLayer 의
 * collectAsState 결선 정합).
 *
 * ShapeDrawing 분기 부재로 인한 도형 그리기 결선 결손은  root cause.
 * 본 분기 결선으로 도형 그리기 path 가 자연 회복.
 *
 * **정합 — runShapePath sibling helper**: [runStrokePath] / [runEraserPath]
 * sibling 패턴 (private suspend AwaitPointerEventScope 확장 함수) 정합으로 본 helper 신설.
 * EditorInputLayer 본문 안 awaitEachGesture body 는 firstDown.consume() + [runShapePath] 호출
 * 만 수행 — 본 helper 가 first hit 변환 + startDrawing + drag/up loop + commitShape 를 캡슐화.
 *
 * **정합 — Shape drag preview SSoT**: [runShapePath] 본문 안 drag 매 frame
 * 마다 [ShapeViewModel.updateDrawing] 호출 — [ShapeViewModel.liveShapeState] StateFlow 갱신.
 * [com.starpiece.docunote.presentation.compose.editor.layers.ShapeLayer] 의 [collectAsState]
 * (EditorCanvas  결선) 가 자연 시각화 — 별도 preview path 부재 (SSoT 정합).
 *
 * [ShapeViewModel.commitShape] 본문은
 * 최소 도형 크기 검증 (`MIN_SHAPE_SIZE_EMU = 91440 EMU` ≈ 1mm) + [EditorCommand.AddOverlay]
 * dispatch 를 자체 수행 — EditorInputLayer 의 [runShapePath] 는 commitShape 호출 후 별도
 * dispatch path 부재 (책임 분리 — ShapeViewModel = 도형 산출 + dispatch SSoT, EditorInputLayer
 * = 입력 routing).
 *
 * # placement 정합 (R5 —  +  산출 정합 보존)
 *
 * 본 Composable 은 [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 의 outer
 * Box 직접 자식으로 placement 된다 — graphicsLayer 외부 → pointer event 좌표가 screen space
 * (zoomed) 다 ( +  산출 — graphicsLayer 가 inner Box 에 적용).
 * 본 Layer 의 size 는 [Modifier.fillMaxSize] (caller 가 cumulativeContentWidthPx /
 * cumulativeContentHeightPx 의 layerWidthHeightModifier 적용) 로 cumulative content 영역 전체
 * 흡수.
 *
 * #  — transformState 인자 cascading (+ 정합)
 *
 *  ~  산출 시점의 [InputCoordinateResolver.contentPixelToPageLocalEMU]
 * 호출은 transformState 인자 없는 시그니처를 사용했다 ( 산출 보존). 그러나
 *  +  의 graphicsLayer 결선 이후 outer pointerInput Layer 의 좌표
 * 가 screen space (zoomed) 가 되었으므로, transformState 인자 부재 → default
 * [TransformState.IDENTITY] 적용 → zoom 활성 시점에 inverse transform 미적용 → cursor placement /
 * 손글씨 / ShapeDrawing 좌표 mismatch 의 결함 path (H_GESTURE_1 —  Investigation 식별)
 * 가 존재했다.
 *
 * 본  영역에서 [EditorInputLayer] 시그니처에 [transformState] 인자가 추가되고, 4 helper
 * ([runTapPath] / [runStrokePath] / [runEraserPath] / [runShapePath]) + [dispatchTapAtContentPixel]
 * 시그니처에도 동일 cascading 된다 (— 각 helper 시그니처 추가, KISS + DRY 정합).
 * 6 호출 site 의 [InputCoordinateResolver.contentPixelToPageLocalEMU] 호출이 transformState 인자를 명시
 * 결선하여 inverse transform 이 매 호출마다 정확히 적용된다 — H_GESTURE_1 PASS 정합 회복.
 *
 * #  — transformStateProvider lambda 전환 (+ 정합)
 *
 *  산출 시점의 [transformState] 인자는 매 recomposition 시점에 evaluate 된 snapshot
 * 이었다. Compose recomposition 정책상 caller (EditorCanvas) 의 graphicsLayer scaleX / scaleY 가
 * `Modifier.graphicsLayer(scaleY = transformState.scale)` 로 binding 되어 있어 transform 이
 * 변하면 recomposition 이 trigger 된다. 그러나 현재 [pointerInput] key 는 (fingerAsPenEnabled,
 * inputMode, penConfig) 만 포함 — transformState 가 변경되어도 awaitEachGesture coroutine 은
 * restart 되지 않는다. 그 결과 awaitEachGesture body 의 closure 가 capture 한 **stale TransformState**
 * 인스턴스가 다음 stroke 의 endLiveStroke 까지 그대로 사용되어, gesture 시작 후 zoom / pan 이
 * 변경되어도 inverse transform 이 stale 값으로 적용되는 결함 path ( —
 *  Investigation 식별) 가 존재했다.
 *
 * 본  영역에서 [transformState] 인자가 `transformStateProvider: () -> TransformState`
 * lambda 로 전환된다 (정합). lambda 자체는 closure 안에서 capture 되나, 각 helper
 * 본문의 [InputCoordinateResolver.contentPixelToPageLocalEMU] 호출 시점마다 `transformStateProvider()`
 * invoke 가 fresh read 를 보장 — gesture 진행 중 transform 변화에 정확히 적용된다.
 *
 * **— pointerInput key 미포함 정합**: lambda 자체는 매 recomposition 시점에
 * 재생성되지 않으므로 (caller EditorCanvas 가 안정적 lambda reference 를 cascading), pointerInput
 * key 에 transformStateProvider 를 추가하면 awaitEachGesture coroutine 이 self-cancel 된다 —
 * gesture 진행 중 transform 변화 시 stroke 가 끊기는 결함이 발생. 본  영역에서
 * pointerInput key 변경 0 — `(fingerAsPenEnabled, inputMode, penConfig)` 보존. 매 호출 fresh read
 * 의 정합은 lambda invoke 자체가 흡수.
 *
 * #  — transformOriginFraction lambda cascading (+ 정합)
 *
 *  의 graphicsLayer 결선에서 [androidx.compose.ui.graphics.TransformOrigin]
 * fraction (0~1, X / Y 두 축) 이 pinch zoom 의 anchor pivot 으로 활성화되었다.
 * 그러나  ~  산출 시점의 [TransformState.screenToContent] 본문은
 * `transformOriginX` / `transformOriginY` (screen pixel pivot) 인자 부재 — pivot 0 (top-left)
 * 가정으로 inverse transform 이 적용되어 zoom anchor 가 center 인 경우 hit 좌표가 mismatch 되는
 * 결함 path ( —  Investigation P1 실현) 가 존재했다.
 *
 * 본  영역에서 [EditorInputLayer] 시그니처에 [transformOriginFractionXProvider] /
 * [transformOriginFractionYProvider] (`() -> Float` lambda) 인자 2 가 추가되고, 4 helper
 * ([runTapPath] / [runStrokePath] / [runEraserPath] / [runShapePath]) + [dispatchTapAtContentPixel]
 * 시그니처에도 동일 cascading 된다 (—  sibling lambda 패턴 정합).
 * 6 호출 site 의 [InputCoordinateResolver.contentPixelToPageLocalEMU] 호출이 transformOriginFraction lambda
 * 인자를 명시 결선하여 pinch zoom anchor 변경 시점에도 fresh fraction read → screen pixel pivot 환산
 * → inverse transform 정확 적용 —  PASS 정합 회복.
 *
 * **정합 — pointerInput key 미포함**: lambda 자체는 매 recomposition 시점에 재생성되지
 * 않으므로 (caller EditorCanvas 가 안정적 lambda reference 를 cascading), pointerInput key 에
 * transformOriginFractionProvider 를 추가하면 awaitEachGesture coroutine 이 self-cancel 된다 —
 * gesture 진행 중 anchor 변화 시 stroke 가 끊기는 결함이 발생. 본  영역에서 pointerInput
 * key 변경 0 — `(fingerAsPenEnabled, inputMode, penConfig)` 보존 ( sibling 정합).
 * 매 호출 fresh read 의 정합은 lambda invoke 자체가 흡수 (closure stale capture 차단).
 *
 * # 도메인 명명 — `EditorInputLayer` (정합)
 *
 * 약식 식별자 (`InputLayer`, `EIL`) 사용 금지. 본 Composable 의 책임 (Editor 의 통합 입력 Layer —
 * 손글씨 + cursor placement) 을 명시. 기존 sibling Layer 명명 (`InkInputLayer` /
 * `TapToMoveCursorLayer`) 와 명확히 구분 ( 영역에서 두 Layer 폐기 후 본 Layer 가 단일
 * SSoT 결선).
 *
 * @param document 현재 [Document] (target page 결정 + cumulative content 좌표 변환의 source).
 * @param cursor 현재 [Cursor] (정합 — endLiveStroke targetPageId 는 cursor.pageId).
 *   nullable — 호출자 (EditorCanvas) 의 defensive guard path (cursor null 시 본 Composable
 *   진입 0 — caller 가 wrap if 분기). 본 Composable 안에서는 non-null 가정 (시그니처 정합) +
 *   resolveTargetPageId 의 fallback path 가 cursor.pageId null 시점에 첫 PermanentPage 사용.
 * @param inputMode 현재 [InputMode] (정합 — caller 의 `when (inputMode)` 분기
 *   path 폐기, 본 Composable 안 inner 분기 전환). [InputMode.TextInput] 시점에서만 [PointerType.Touch] +
 *   fingerAsPenEnabled=false 의 [runTapPath] 진입 — 다른 InputMode (HandwritingInput /
 *   ShapeDrawing) 시점은 skip (consume 0 → outer Box 위임).
 * @param fingerAsPenEnabled DrawTab Section 0 Switch 의 toggle state ( 산출 정합
 *   보존). [PointerType.Touch] 입력 처리 path 결정 — `true` 시 [runStrokePath] (Finger as Pen),
 *   `false` 시 [InputMode.TextInput] 만 [runTapPath] 진입, 그 외 InputMode 는 skip.
 * @param penConfig 현재 [PenConfig] ( 산출 정합 보존 — F8 P1 회귀 복구).
 *   [HandwritingViewModel.startLiveStroke] / [HandwritingViewModel.endLiveStroke] dispatch 시
 *   사용되는 PEN type / color / baseWidth 의 source.
 * @param handwritingViewModel [HandwritingViewModel] 인스턴스 ( 의 DI 등록 + EditorScreen
 *   의 koinViewModel 결선 결과). [runStrokePath] 의 startLiveStroke / continueLiveStroke /
 *   endLiveStroke / cancelLiveStroke dispatch 진입점.
 * @param editorViewModel [EditorViewModel] 인스턴스. [runTapPath] 의 [EditorCommand.MoveCursor]
 *   dispatch 진입점.
 * @param inputCoordinateResolver [InputCoordinateResolver] 인스턴스 (정합 — content-pixel →
 *   page-local EMU 변환의 SSoT 단일 위치).
 * @param transformStateProvider 현재 [TransformState] 를 제공하는 lambda ( Iteration
 *   15  — + 정합 —  의 `transformState:
 *   TransformState` snapshot 인자 폐기). [InputCoordinateResolver.contentPixelToPageLocalEMU] 의 inverse
 *   transform 결선을 매 호출 fresh read 로 보장 — closure 안 capture 된 stale snapshot 차단
 *   (). caller (EditorCanvas) 의 transformState state 를 capture 한
 *   lambda 가 cascading 된다. 본 인자는 [pointerInput] key 에 미포함 (— lambda
 *   자체가 매 호출 fresh read 정합 → pointerInput key 추가 시 self-cancel 결함 회피).
 * @param transformOriginFractionXProvider graphicsLayer 의
 *   [androidx.compose.ui.graphics.TransformOrigin] X fraction (0~1) 을 제공하는 lambda (
 *    — + 정합 —  sibling
 *   lambda 패턴). pinch zoom anchor 의 X 축 pivot fraction (centroid X / cumulativeContentWidthPx)
 *   의 fresh read source — [InputCoordinateResolver.contentPixelToPageLocalEMU] 본문에서 cumulative content
 *   width pixel 곱으로 screen pixel pivot 환산 → [TransformState.screenToContent] 의 inverse
 *   transform pivot 결선. caller (EditorCanvas) 의 transformOriginFraction state 를 capture 한 lambda
 *   가 cascading. default `{ 0f }` — 호출자 인자 생략 시 pivot top-left.
 *   본 인자는 [pointerInput] key 에 미포함 (lambda 자체가 매 호출 fresh read →
 *   pointerInput key 추가 시 self-cancel 결함 회피).
 * @param transformOriginFractionYProvider graphicsLayer 의
 *   [androidx.compose.ui.graphics.TransformOrigin] Y fraction (0~1) 을 제공하는 lambda (
 *   ). pinch zoom anchor 의 Y 축 pivot fraction (centroid Y /
 *   cumulativeContentHeightPx) 의 fresh read source — [InputCoordinateResolver.contentPixelToPageLocalEMU]
 *   본문에서 cumulative content height pixel 곱으로 screen pixel pivot 환산 →
 *   [TransformState.screenToContent] 의 inverse transform pivot 결선. caller (EditorCanvas) 의
 *   transformOriginFraction state 를 capture 한 lambda 가 cascading. default `{ 0f }` — 호출자
 *   인자 생략 시 pivot top-left. 본 인자는 [pointerInput] key 에 미포함.
 * @param dpi content space pixel ↔ EMU 변환의 dpi (Editor 매체 — `LocalDensity.current.density
 *   * 160f`).
 * @param onTapDispatched [EditorCommand.MoveCursor] dispatch 직후 호출되는 callback (
 *    +  산출 정합 보존). 호출자 (EditorScreen) 가 closure 본문 안에서
 *   invisible BasicTextField 의 imeFocusRequester.requestFocus() +
 *   LocalSoftwareKeyboardController.show() + imeTextFieldValue reset 을 수행. default `{}` —
 *   호출자 인자 생략 시 IME 활성화 0 (defensive).
 * @param shapeViewModel [ShapeViewModel] 인스턴스 (  —
 *   + + 정합). [InputMode.ShapeDrawing] 진입 시점에 [runShapePath]
 *   path 의 [ShapeViewModel.startDrawing] / [ShapeViewModel.updateDrawing] /
 *   [ShapeViewModel.commitShape] / [ShapeViewModel.cancelDrawing] dispatch 진입점. nullable +
 *   default null — Preview / 테스트 호출자가 인자 생략 시 ShapeDrawing 분기 진입 0 (defensive
 *   guard, 다른 ViewModel 인자와 동일 정책 — handwritingViewModel / editorViewModel 정합).
 * @param elementControllers [ElementControllerSet] 인스턴스 — [InputMode.ElementSelect] 진입 시점
 *   [runElementPath] 의 hit 위임(resolve) + 선택/조작 라이프사이클 진입점. VM-당-파라미터 비대칭
 *   (shapeViewModel / imageViewModel 따로) 대신 set 1개를 받아 한쪽 누락을 구조적으로 차단.
 *   nullable + default null — Preview / 테스트 호출자 인자 생략 시 ElementSelect 분기 진입 0
 *   (defensive guard).
 * @param modifier Compose [Modifier] (호출자 EditorCanvas 가 layerWidthHeightModifier 등으로
 *   layout 결정).
 *
 * @see InkInputLayer
 * @see TapToMoveCursorLayer
 * @see HandwritingViewModel
 * @see ShapeViewModel
 * @see EditorCommand.MoveCursor
 * @see InputCoordinateResolver.contentPixelToPageLocalEMU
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
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginFractionXProvider: () -> Float = { 0f },
    transformOriginFractionYProvider: () -> Float = { 0f },
    dpi: Float,
    onTapDispatched: () -> Unit = {},
    shapeViewModel: ShapeViewModel? = null,
    elementControllers: ElementControllerSet? = null,
    modifier: Modifier = Modifier
) {
    Layout(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(fingerAsPenEnabled, inputMode, penConfig, elementControllers) {
                // ============================================================================
                //   — touchSlop SSoT (정합)
                //
                // PointerInputScope 안 viewConfiguration property 는 Compose Foundation 의
                // PointerInputScope interface 가 자체 노출하는 ViewConfiguration. runTapPath 의
                // drag detection 본문 안에서 awaitPointerEventScope 단계의 viewConfiguration
                // 직접 사용 (정합 — touchSlop 보존).
                // ============================================================================
                val touchSlop = viewConfiguration.touchSlop

                awaitEachGesture {
                    // 1) 첫 down — default Main pass 사용 ( 산출 정합 보존).
                    val firstDown = awaitFirstDown(requireUnconsumed = false)

                    // ============================================================================
                    //   — InputMode.ShapeDrawing 분기 우선 routing
                    //   ( + + + 정합)
                    //
                    // [InputMode.ShapeDrawing] 진입 시점은 PointerType 무관하게 [runShapePath] 로
                    // routing 한다 (ShapeDrawing 은 mode-driven path).
                    // [shapeViewModel] non-null + [inputMode] is [InputMode.ShapeDrawing]
                    // 시점에만 진입 — Preview / 테스트 호출자 (shapeViewModel = null) 는 자연
                    // fallback (기존 firstDown.type when 분기 routing).
                    //
                    // ## 우선 routing 정합 ( 의 firstDown.type when 분기 보존)
                    //
                    // 본 ShapeDrawing 분기는 firstDown.type when 분기 *전* 에 위치 — ShapeDrawing
                    // 모드 진입 시점은 손글씨 / cursor placement 분기 자체를 바이패스. ShapeDrawing
                    // 모드 외 (TextInput / HandwritingInput) 시점은 본 분기 진입 0 → 기존 when
                    // 분기 자연 routing ( 산출 변경 0).
                    //
                    // ## firstDown.consume() — 본 분기 안 즉시 호출 (defensive guard)
                    //
                    // [runShapePath] 진입 직전 firstDown.consume() 즉시 호출 ( 산출
                    // 의 PointerType.Stylus / Eraser / Touch+fingerAsPenEnabled 분기 패턴 정합 —
                    // defensive guard).
                    // ============================================================================
                    if (inputMode is InputMode.ShapeDrawing && shapeViewModel != null) {
                        firstDown.consume()
                        runShapePath(
                            firstDown = firstDown,
                            document = document,
                            cursor = cursor,
                            shapeViewModel = shapeViewModel,
                            inputCoordinateResolver = inputCoordinateResolver,
                            transformStateProvider = transformStateProvider,
                            transformOriginFractionXProvider = transformOriginFractionXProvider,
                            transformOriginFractionYProvider = transformOriginFractionYProvider,
                            dpi = dpi
                        )
                        return@awaitEachGesture
                    }

                    // ============================================================================
                    // InputMode.ElementSelect 분기 우선 routing (ShapeDrawing sibling)
                    //
                    // [InputMode.ElementSelect] 진입 시점은 PointerType 무관하게 [runElementPath] 로
                    // routing 한다 (ShapeDrawing 과 동형 — element 조작은 mode-driven path).
                    // [elementControllers] non-null + [inputMode] is [InputMode.ElementSelect]
                    // 시점에만 진입 — Preview / 테스트 호출자 (elementControllers = null) 는 자연
                    // fallback (기존 firstDown.type when 분기 routing).
                    //
                    // 본 분기는 firstDown.type when 분기 *전* 에 위치 — ElementSelect 모드 진입
                    // 시점은 손글씨 / cursor placement 분기 자체를 바이패스 (mode 분기 선행 우선).
                    // firstDown.consume() 은 본 분기에서 호출하지 않는다 — [runElementPath] 가 grab/
                    // body hit 진입 시에만 consume 하여, miss(빈영역 down + drag) 시 consume 0 으로
                    // outer Box panning 위임을 보존한다 (runTapPath 의 consume 보류 패턴 정합).
                    // ============================================================================
                    if (inputMode is InputMode.ElementSelect && elementControllers != null) {
                        runElementPath(
                            firstDown = firstDown,
                            elementControllers = elementControllers,
                            document = document,
                            touchSlop = touchSlop,
                            longPressTimeoutMillis = viewConfiguration.longPressTimeoutMillis,
                            inputCoordinateResolver = inputCoordinateResolver,
                            transformStateProvider = transformStateProvider,
                            transformOriginFractionXProvider = transformOriginFractionXProvider,
                            transformOriginFractionYProvider = transformOriginFractionYProvider,
                            dpi = dpi
                        )
                        return@awaitEachGesture
                    }

                    // ============================================================================
                    //   — firstDown.type when 분기 통합 routing
                    //   (+ 정합 — sub-area A2-1 Z-order 충돌 회피)
                    //
                    // 기존 InkInputLayer ( 산출) + TapToMoveCursorLayer (
                    //  산출) 의 PointerType 분기 path 를 단일 when 분기로 통합. 동일한
                    // PointerType.Touch + fingerAsPenEnabled=true 입력에 대해 두 Layer 가 동시
                    // dispatch 받던 충돌 path 제거.
                    // ============================================================================
                    when (firstDown.type) {
                        PointerType.Stylus, PointerType.Eraser -> {
                            // Stylus / Eraser → 항상 손글씨 입력 (InkInputLayer 본문 흡수).
                            //   defensive guard — firstDown.consume() 즉시 호출 (
                            //   정합 보존).
                            firstDown.consume()
                            runStrokePath(
                                firstDown = firstDown,
                                document = document,
                                cursor = cursor,
                                penConfig = penConfig,
                                handwritingViewModel = handwritingViewModel,
                                inputCoordinateResolver = inputCoordinateResolver,
                                transformStateProvider = transformStateProvider,
                                transformOriginFractionXProvider = transformOriginFractionXProvider,
                                transformOriginFractionYProvider = transformOriginFractionYProvider,
                                dpi = dpi
                            )
                        }
                        PointerType.Touch -> {
                            if (fingerAsPenEnabled) {
                                // Finger as Pen — InkInputLayer 본문 흡수 ( 산출).
                                //   defensive guard — firstDown.consume() 즉시 호출.
                                firstDown.consume()
                                runStrokePath(
                                    firstDown = firstDown,
                                    document = document,
                                    cursor = cursor,
                                    penConfig = penConfig,
                                    handwritingViewModel = handwritingViewModel,
                                    inputCoordinateResolver = inputCoordinateResolver,
                                    transformStateProvider = transformStateProvider,
                                    transformOriginFractionXProvider = transformOriginFractionXProvider,
                                    transformOriginFractionYProvider = transformOriginFractionYProvider,
                                    dpi = dpi
                                )
                            } else if (inputMode is InputMode.TextInput) {
                                // Touch + Switch OFF + InputMode.TextInput → cursor placement
                                //   (TapToMoveCursorLayer 본문 흡수,  +
                                //    산출 정합).
                                //   firstDown.consume() 미수행 — drag 진입 시 outer Box 의
                                //   1-finger Touch panning path 위임 ( 산출 정합).
                                runTapPath(
                                    firstDown = firstDown,
                                    touchSlop = touchSlop,
                                    document = document,
                                    editorViewModel = editorViewModel,
                                    inputCoordinateResolver = inputCoordinateResolver,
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
 * (  — InkInputLayer 본문 흡수 —  +  Stage
 * 5 +  산출 정합 보존 +  — ERASER per-frame eraseStrokeElementsAt
 * 결선 영역 추가).
 *
 * # 본문 흡수 path — PEN / PRESSURE_PEN / HIGHLIGHTER ( 산출 보존)
 *
 * 1. **first hit** — inputCoordinateResolver.contentPixelToPageLocalEMU 위임. hit miss 시 gesture 종료.
 * 2. **startLiveStroke** — first hit 의 page-local EMU + pressure 로 [HandwritingViewModel.startLiveStroke]
 *    dispatch.
 * 3. **drag / up loop** — awaitPointerEvent(Main pass) 추적:
 *    - **2-finger 진입** → [HandwritingViewModel.cancelLiveStroke] + gesture 종료 (consume 0,
 *      outer Box 의 multi-touch only path 위임 —  산출 정합).
 *    - **drag** → continueLiveStroke (page-local EMU 변환 + pressure).
 *    - **up** → [resolveTargetPageId] 위임 + [HandwritingViewModel.endLiveStroke] dispatch
 *      (penConfig.penType / color / baseWidth 인자) + change.consume().
 *
 * # ERASER 분기 ( — + 정합)
 *
 * [PenConfig.penType] 가 [PenType.ERASER] 인 경우 firstHit 산출 직후 ERASER path 로 routing
 * 한다. ERASER path 의 본문은 PEN / PRESSURE_PEN / HIGHLIGHTER path 와 완전히 분리되며 (mutation
 * 0 정합) 다음 세 동작만 수행한다:
 *
 * 1. **first frame eraseStrokeElementsAt** — firstHit 의 page-local EMU 좌표 + radius
 *    ([CoordinateSystem.pointToEMU] 변환 — `penConfig.baseWidth * 2f`) 로
 *    [HandwritingViewModel.eraseStrokeElementsAt] 호출. targetPageId 는 [resolveTargetPageId]
 *    위임 (cursor.pageId 우선 + 첫 [PermanentPage] fallback).
 * 2. **drag loop** — awaitPointerEvent(Main pass) 추적 + 매 frame [HandwritingViewModel.eraseStrokeElementsAt]
 *    호출 (per-frame line-circle hit-test). 2-finger 진입 시점은 PEN path 와 동일
 *    하게 즉시 gesture 종료 (consume 0 → outer Box pinch zoom + pan 위임).
 * 3. **up frame** — [HandwritingViewModel.cancelLiveStroke] 호출 (정합 —
 *    mutation 0). [HandwritingViewModel.endLiveStroke] / [EditorCommand.AddOverlay] dispatch
 *    0 — ERASER stroke 자체가 Document 에 추가되지 않음 (라인 지우개 의미 정합).
 *
 * **radius 산출**: `eraserRadiusEmu = CoordinateSystem.pointToEMU(penConfig.baseWidth * 2f)`.
 * baseWidth 는 typography point 단위 (PenConfig) — `* 2f` 는 라인 지우개 hit-test
 * radius 정의.
 *
 * **liveStrokePoints 갱신 0**: ERASER path 는 [HandwritingViewModel.startLiveStroke] /
 * [HandwritingViewModel.continueLiveStroke] / [HandwritingViewModel.endLiveStroke] 를 호출하지
 * 않으므로 [HandwritingViewModel.liveStrokePoints] state 는 ERASER stroke 동안 빈 list 보존.
 * [com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer] 의 ERASER cursor
 * 시각화 분기 (정합) 가 cursor preview 만 표시.
 *
 * **정합** — eraseStrokeElementsAt 의 좌표 인자는 page-local EMU (firstHit.point.x /
 * firstHit.point.y / hit.point.x / hit.point.y) — content pixel 사용 0. eraserRadius 도 EMU
 * 단위. [CoordinateSystem.pointToEMU] 의 typography point → EMU 변환 SSoT 활용.
 *
 * # firstDown.consume() — caller 책임
 *
 * 본 helper 는 firstDown.consume() 을 직접 호출하지 않는다 — caller (EditorInputLayer 본문 안
 * when 분기) 가 routing 결정 직후 firstDown.consume() 즉시 호출 (defensive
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
 * @param inputCoordinateResolver [InputCoordinateResolver] 인스턴스.
 * @param transformStateProvider 현재 [TransformState] 를 제공하는 lambda ( Iteration
 *   15  — + 정합 —  의 `transformState:
 *   TransformState` snapshot 인자 폐기). [InputCoordinateResolver.contentPixelToPageLocalEMU] 의 inverse
 *   transform 결선을 매 호출 fresh read 로 보장 — closure 안 capture 된 stale snapshot 차단
 *   (). 본 helper 안 firstHit + drag loop 의 두 호출 site 에 lambda
 *   자체가 cascading 되며, [InputCoordinateResolver.contentPixelToPageLocalEMU] 본문 첫 줄에서
 *   `transformStateProvider()` invoke 가 fresh TransformState 를 산출.
 * @param transformOriginFractionXProvider graphicsLayer
 *   [androidx.compose.ui.graphics.TransformOrigin] X fraction (0~1) 의 fresh read lambda
 *   (  — + 정합 —
 *   sibling lambda 패턴). 본 helper 안 firstHit + drag loop 의 두 호출 site 에 lambda 자체가
 *   cascading — [InputCoordinateResolver.contentPixelToPageLocalEMU] 본문 안에서 cumulative content
 *   width pixel 곱으로 screen pixel pivot 환산 → [TransformState.screenToContent] 의 inverse
 *   transform pivot 결선 ( 회복).
 * @param transformOriginFractionYProvider graphicsLayer
 *   [androidx.compose.ui.graphics.TransformOrigin] Y fraction (0~1) 의 fresh read lambda
 *   (  — + 정합 —
 *   sibling lambda 패턴). 본 helper 안 firstHit + drag loop 의 두 호출 site 에 lambda 자체가
 *   cascading — [InputCoordinateResolver.contentPixelToPageLocalEMU] 본문 안에서 cumulative content
 *   height pixel 곱으로 screen pixel pivot 환산 → [TransformState.screenToContent] 의 inverse
 *   transform pivot 결선 ( 회복).
 * @param dpi content space pixel ↔ EMU 변환의 dpi.
 */
private suspend fun AwaitPointerEventScope.runStrokePath(
    firstDown: androidx.compose.ui.input.pointer.PointerInputChange,
    document: Document,
    cursor: Cursor,
    penConfig: PenConfig,
    handwritingViewModel: HandwritingViewModel,
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginFractionXProvider: () -> Float,
    transformOriginFractionYProvider: () -> Float,
    dpi: Float
) {
    // 첫 down 시점에 이미 multi-touch 라면 (e.g., 2 finger 동시 down) 즉시 gesture 종료 —
    //   outer Box 의 multi-touch only path 위임 ( 산출 정합).
    val initialPressedCount = currentEvent.changes.count { it.pressed }
    if (initialPressedCount >= 2) {
        return
    }

    // first hit — content-pixel → page-local EMU 변환.
    //     — transformStateProvider lambda cascading (
    //   + 정합 —  의 transformState snapshot 인자 폐기).
    //     — transformOriginFraction lambda cascading (
    //   + 정합 —  sibling lambda 패턴 —  회복).
    //   outer Box pointerInput 좌표 = screen space (zoomed) → InputCoordinateResolver.contentPixelToPageLocalEMU
    //   의 본문 첫 줄 `transformStateProvider()` invoke 가 fresh TransformState 산출 +
    //   `transformOriginFractionXProvider()` / `transformOriginFractionYProvider()` invoke 가 fresh
    //   pivot fraction 산출 → screenToContent inverse 정확 적용 (closure stale capture 차단).
    val firstHit: PageLocalHit = inputCoordinateResolver.contentPixelToPageLocalEMU(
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
    //   — PenType.ERASER 분기 (+
    //   + + 정합 — 라인 지우개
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
            inputCoordinateResolver = inputCoordinateResolver,
            transformStateProvider = transformStateProvider,
            transformOriginFractionXProvider = transformOriginFractionXProvider,
            transformOriginFractionYProvider = transformOriginFractionYProvider,
            dpi = dpi
        )
        return
    }

    // 기존 path — PEN / PRESSURE_PEN / HIGHLIGHTER ( +  +
    //    산출 보존).
    // PointEMU.x/y (Long EMU,    정합) → StrokePoint(x: Long, y: Long, ...)
    // (   정합) 직접 정합 — narrow conversion 0.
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
            // up — endLiveStroke (+ ).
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
            //     — transformStateProvider lambda cascading
            //   (+ 정합 —  의 transformState
            //   snapshot 인자 폐기).
            //     — transformOriginFraction lambda cascading
            //   (+ 정합 —  sibling —
            //   회복). drag move 좌표 = screen space (zoomed) → 본문 첫 줄 `transformStateProvider()` /
            //   `transformOriginFractionXProvider()` / `transformOriginFractionYProvider()` invoke fresh
            //   read → inverse transform pivot 정확 적용 (gesture 진행 중 zoom anchor 변화 시점에도
            //   closure stale capture 차단).
            val hit = inputCoordinateResolver.contentPixelToPageLocalEMU(
                document = document,
                contentX = change.position.x,
                contentY = change.position.y,
                dpi = dpi,
                transformStateProvider = transformStateProvider,
                transformOriginFractionXProvider = transformOriginFractionXProvider,
                transformOriginFractionYProvider = transformOriginFractionYProvider
            )
            if (hit != null) {
                // PointEMU.x/y (Long EMU,    정합) → StrokePoint(x: Long, y: Long, ...)
                // (   정합) 직접 정합 — narrow conversion 0.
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
 * [PenType.ERASER] 입력의 per-frame line-eraser 본문 (  —
 * + + + 정합).
 *
 * # 책임
 *
 * 라인 지우개 (per-frame `eraseStrokeElementsAt` 호출) 를 결선한다. ERASER path 는
 * [HandwritingViewModel.startLiveStroke] / [HandwritingViewModel.continueLiveStroke] /
 * [HandwritingViewModel.endLiveStroke] / [EditorCommand.AddOverlay] dispatch 를 수행하지 않는다
 * (mutation 0 정합) — Document 에 ERASER stroke 가 추가되지 않으며, [HandwritingViewModel.liveStrokePoints]
 * state 도 빈 list 로 보존된다. [com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer]
 * 의 ERASER cursor 시각화 분기 (정합) 가 별도 SSoT 으로 cursor preview 를
 * 표시한다.
 *
 * # 본문
 *
 * 1. **targetPageId 결정** — [resolveTargetPageId] 위임 (+ 정합 —
 *    cursor.pageId 우선 + 첫 [PermanentPage] fallback). 결정 실패 시 [Log.w] 로 silent failure
 *    가시성 보강 후 즉시 return (Document 에 PermanentPage 가 단 하나도 없는 이론상 도달 불가
 *    path).
 * 2. **eraserRadiusEmu 산출** — `CoordinateSystem.pointToEMU(penConfig.baseWidth * 2f)`
 *    (radius 가 baseWidth 의 2배인 라인 지우개 의미 보존).
 * 3. **first frame eraseStrokeElementsAt** — firstHit 의 page-local EMU 좌표 + eraserRadiusEmu
 *    로 [HandwritingViewModel.eraseStrokeElementsAt] 호출.
 * 4. **drag / up loop** — awaitPointerEvent(Main pass) 추적:
 *    - **2-finger 진입** → [HandwritingViewModel.cancelLiveStroke] + gesture 종료 (consume 0,
 *      outer Box 의 multi-touch only path 위임 —  산출 정합).
 *    - **drag** → contentPixelToPageLocalEMU 변환 + 매 frame [HandwritingViewModel.eraseStrokeElementsAt]
 *      호출 (per-frame hit-test). hit == null (영역 밖) 인 경우 frame skip.
 *    - **up** → [HandwritingViewModel.cancelLiveStroke] 호출 (정합 —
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
 * @param inputCoordinateResolver [InputCoordinateResolver] 인스턴스.
 * @param transformStateProvider 현재 [TransformState] 를 제공하는 lambda ( Iteration
 *   15  — + 정합 —  의 `transformState:
 *   TransformState` snapshot 인자 폐기). [InputCoordinateResolver.contentPixelToPageLocalEMU] 의 inverse
 *   transform 결선을 매 호출 fresh read 로 보장 — 본 helper 안 drag loop 의 호출 site 에 lambda
 *   자체가 cascading. firstHit 산출 시점은 caller ([runStrokePath]) 가 자체 cascading 적용.
 *   gesture 진행 중 zoom / pan 변화 시점에도 closure stale capture 차단 ().
 * @param transformOriginFractionXProvider graphicsLayer
 *   [androidx.compose.ui.graphics.TransformOrigin] X fraction (0~1) 의 fresh read lambda
 *   (  — + 정합 —
 *   sibling lambda 패턴). 본 helper 안 drag loop 의 호출 site 에 lambda 자체가 cascading —
 *   [InputCoordinateResolver.contentPixelToPageLocalEMU] 본문 안에서 cumulative content width pixel 곱으로
 *   screen pixel pivot 환산 → [TransformState.screenToContent] 의 inverse transform pivot 결선
 *   ( 회복).
 * @param transformOriginFractionYProvider graphicsLayer
 *   [androidx.compose.ui.graphics.TransformOrigin] Y fraction (0~1) 의 fresh read lambda
 *   (  — + 정합 —
 *   sibling lambda 패턴). 본 helper 안 drag loop 의 호출 site 에 lambda 자체가 cascading —
 *   [InputCoordinateResolver.contentPixelToPageLocalEMU] 본문 안에서 cumulative content height pixel 곱으로
 *   screen pixel pivot 환산 → [TransformState.screenToContent] 의 inverse transform pivot 결선
 *   ( 회복).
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
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginFractionXProvider: () -> Float,
    transformOriginFractionYProvider: () -> Float,
    dpi: Float
) {
    // 1. targetPageId 결정 — resolveTargetPageId 위임 (+ 정합).
    val targetPageId = resolveTargetPageId(document, cursor)
    if (targetPageId == null) {
        Log.w(
            TAG,
            "runEraserPath skipped: no resolvable target PageId " +
                "(cursor.pageId=${cursor.pageId.raw}, document.pages.empty)"
        )
        return
    }

    // 2. eraserRadiusEmu 산출 (radius = baseWidth * 2 typography point → EMU).
    //    baseWidth 는 PenConfig 의 typography point 단위 (CoordinateSystem.pointToEMU SSoT).
    val eraserRadiusEmu = CoordinateSystem.pointToEMU(penConfig.baseWidth * 2f)

    // 3. first frame eraseStrokeElementsAt — firstHit 의 page-local EMU 좌표 사용.
    // PointEMU.x/y (Long EMU,    정합) / pointToEMU (Long EMU 반환,
    //   정합) → eraseStrokeElementsAt(eraserCenterX: Long, eraserCenterY: Long, eraserRadius: Long)
    // (   정합) 직접 정합 — narrow conversion 0.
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
            // up — cancelLiveStroke (정합 — mutation 0). endLiveStroke /
            //   AddOverlay dispatch 0 — ERASER stroke 자체는 Document 에 추가 안 됨.
            handwritingViewModel.cancelLiveStroke()
            if (BuildConfig.DEBUG) {
                Log.d(
                    TAG,
                    "runEraserPath up — cancelLiveStroke: " +
                        "targetPageId=${targetPageId.raw}"
                )
            }
            change.consume()
            return
        } else {
            // drag — per-frame eraseStrokeElementsAt.
            //     — transformStateProvider lambda cascading
            //   (+ 정합 —  의 transformState
            //   snapshot 인자 폐기).
            //     — transformOriginFraction lambda cascading
            //   (+ 정합 —  sibling —
            //   회복). drag move 좌표 = screen space (zoomed) → 본문 첫 줄 `transformStateProvider()` /
            //   `transformOriginFractionXProvider()` / `transformOriginFractionYProvider()` invoke fresh
            //   read → inverse transform pivot 정확 적용 (gesture 진행 중 zoom anchor 변화 시점에도
            //   closure stale capture 차단).
            val hit = inputCoordinateResolver.contentPixelToPageLocalEMU(
                document = document,
                contentX = change.position.x,
                contentY = change.position.y,
                dpi = dpi,
                transformStateProvider = transformStateProvider,
                transformOriginFractionXProvider = transformOriginFractionXProvider,
                transformOriginFractionYProvider = transformOriginFractionYProvider
            )
            if (hit != null) {
                // PointEMU.x/y (Long EMU,    정합) / pointToEMU (Long EMU 반환,
                //    정합) → eraseStrokeElementsAt(eraserCenterX: Long, eraserCenterY: Long,
                // eraserRadius: Long) (   정합) 직접 정합 — narrow conversion 0.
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
 * (  — TapToMoveCursorLayer 본문 흡수 —  +
 *  +  산출 정합 보존).
 *
 * # 본문 흡수 path
 *
 * 1. **multi-touch detection** — 매 frame `pressedCount >= 2` 검증 시 tap cancel + 즉시 return
 *    (consume 0 → outer Box 의 pinch zoom + pan path 위임 —  산출 정합).
 *      — ( fix) 영역 보강 —
 *    runStrokePath / runEraserPath / runShapePath sibling 본문 패턴 정합 (DRY). 본 path 는
 *    mid-tap live state 0 이므로 cancel target 부재 (state mutation 0).
 * 2. **drag detection** — touchSlop 초과 movement 시 tap cancel + 즉시 return (consume 0 →
 *    outer Box 의 1-finger Touch panning 위임 —  산출 정합).
 * 3. **up detection** — drag 미발생 + change.changedToUp() 진입 시:
 *    - inputCoordinateResolver.contentPixelToPageLocalEMU → [PageLocalHit] non-null 분기 안:
 *      - [EditorCommand.MoveCursor] + [CursorTarget.Coordinate] dispatch.
 *      - [onTapDispatched] callback 호출.
 *      - change.consume() (defensive — drag 가 outer Box 로 새지 않도록 보호).
 *    - [PageLocalHit] null (빈 영역 tap) → dispatch 0 + callback 호출 0 (정합).
 *
 * # firstDown.consume() — 미수행
 *
 * 본 helper 는 firstDown.consume() 을 호출하지 않는다 (caller 의 when 분기에서도 호출 0). drag
 * 진입 시 outer Box 의 1-finger Touch panning path 위임이 가능해야 함 ( 산출
 * 정합).
 *
 * @param firstDown 첫 down [androidx.compose.ui.input.pointer.PointerInputChange] (caller 가
 *   awaitFirstDown 으로 획득).
 * @param touchSlop drag detection threshold (caller 의 viewConfiguration.touchSlop).
 * @param document 현재 [Document].
 * @param editorViewModel [EditorViewModel] 인스턴스.
 * @param inputCoordinateResolver [InputCoordinateResolver] 인스턴스.
 * @param transformStateProvider 현재 [TransformState] 를 제공하는 lambda ( Iteration
 *   15  — + 정합 —  의 `transformState:
 *   TransformState` snapshot 인자 폐기). [dispatchTapAtContentPixel] 호출 site 로 lambda 자체가
 *   cascading — tap 의 content pixel 좌표 (screen space, zoomed) → page-local EMU 환산 시점에
 *   `transformStateProvider()` invoke fresh read → inverse transform 적용 (closure stale capture
 *   차단).
 * @param transformOriginFractionXProvider graphicsLayer
 *   [androidx.compose.ui.graphics.TransformOrigin] X fraction (0~1) 의 fresh read lambda
 *   (  — + 정합 —
 *   sibling lambda 패턴). [dispatchTapAtContentPixel] 호출 site 로 lambda 자체가 cascading —
 *   tap up 시점의 inverse transform pivot 결선 ( 회복).
 * @param transformOriginFractionYProvider graphicsLayer
 *   [androidx.compose.ui.graphics.TransformOrigin] Y fraction (0~1) 의 fresh read lambda
 *   (  — + 정합 —
 *   sibling lambda 패턴). [dispatchTapAtContentPixel] 호출 site 로 lambda 자체가 cascading —
 *   tap up 시점의 inverse transform pivot 결선 ( 회복).
 * @param dpi content space pixel ↔ EMU 변환의 dpi.
 * @param onTapDispatched [EditorCommand.MoveCursor] dispatch 직후 호출되는 callback.
 */
private suspend fun AwaitPointerEventScope.runTapPath(
    firstDown: androidx.compose.ui.input.pointer.PointerInputChange,
    touchSlop: Float,
    document: Document,
    editorViewModel: EditorViewModel,
    inputCoordinateResolver: InputCoordinateResolver,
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
        //   위임 —  산출 정합).   —
        //   ( fix) 영역. runStrokePath / runEraserPath / runShapePath sibling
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
                    inputCoordinateResolver = inputCoordinateResolver,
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
 * (  — TapToMoveCursorLayer.dispatchTapAtContentPixel 본문 흡수 —
 *  +  산출 정합 보존).
 *
 * @param document 현재 [Document].
 * @param editorViewModel [EditorViewModel] 인스턴스.
 * @param inputCoordinateResolver [InputCoordinateResolver] 인스턴스.
 * @param transformStateProvider 현재 [TransformState] 를 제공하는 lambda ( Iteration
 *   15  — + 정합 —  의 `transformState:
 *   TransformState` snapshot 인자 폐기). [InputCoordinateResolver.contentPixelToPageLocalEMU] 의 inverse
 *   transform 결선을 매 호출 fresh read 로 보장 — tap 의 [contentX] / [contentY] (screen space,
 *   zoomed) → content space (unzoomed) 환산 시점에 `transformStateProvider()` invoke 가 fresh
 *   TransformState 산출 (closure stale capture 차단).
 * @param transformOriginFractionXProvider graphicsLayer
 *   [androidx.compose.ui.graphics.TransformOrigin] X fraction (0~1) 의 fresh read lambda
 *   (  — + 정합 —
 *   sibling lambda 패턴). [InputCoordinateResolver.contentPixelToPageLocalEMU] 안에서 cumulative content
 *   width pixel 곱으로 screen pixel pivot 환산 → [TransformState.screenToContent] 의 inverse
 *   transform pivot 결선 ( 회복).
 * @param transformOriginFractionYProvider graphicsLayer
 *   [androidx.compose.ui.graphics.TransformOrigin] Y fraction (0~1) 의 fresh read lambda
 *   (  — + 정합 —
 *   sibling lambda 패턴). [InputCoordinateResolver.contentPixelToPageLocalEMU] 안에서 cumulative content
 *   height pixel 곱으로 screen pixel pivot 환산 → [TransformState.screenToContent] 의 inverse
 *   transform pivot 결선 ( 회복).
 * @param dpi content space pixel ↔ EMU 변환의 dpi.
 * @param contentX tap 의 content space x (px).  이후 outer Box (graphicsLayer
 *   외부) 의 screen space (zoomed) 좌표 —  이후 본 함수가
 *   [inputCoordinateResolver.contentPixelToPageLocalEMU] 에 [transformStateProvider] lambda cascading 으로
 *   inverse transform 위임 (fresh read 정합).
 * @param contentY tap 의 content space y (px).  이후 outer Box (graphicsLayer
 *   외부) 의 screen space (zoomed) 좌표 —  이후 본 함수가
 *   [inputCoordinateResolver.contentPixelToPageLocalEMU] 에 [transformStateProvider] lambda cascading 으로
 *   inverse transform 위임 (fresh read 정합).
 * @param onTapDispatched [EditorCommand.MoveCursor] dispatch 직후 호출되는 callback.
 */
private fun dispatchTapAtContentPixel(
    document: Document,
    editorViewModel: EditorViewModel,
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginFractionXProvider: () -> Float,
    transformOriginFractionYProvider: () -> Float,
    dpi: Float,
    contentX: Float,
    contentY: Float,
    onTapDispatched: () -> Unit
) {
    val hit: PageLocalHit? = inputCoordinateResolver.contentPixelToPageLocalEMU(
        document = document,
        contentX = contentX,
        contentY = contentY,
        dpi = dpi,
        transformStateProvider = transformStateProvider,
        transformOriginFractionXProvider = transformOriginFractionXProvider,
        transformOriginFractionYProvider = transformOriginFractionYProvider
    )

    // 정합 — 빈 영역 tap (hit == null) 은 dispatch 0.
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

    // onTapDispatched callback 호출 ( 산출 정합 보존).
    onTapDispatched()
}

/**
 * [Cursor.pageId] 를 우선 사용하여 endLiveStroke targetPageId 를 결정한다
 * (  — InkInputLayer.resolveTargetPageId 본문 흡수 —
 * + + 정합 보존).
 *
 * # 결정 정책
 *
 * 1. ****: [Cursor.pageId] 가 [Document.pages] 안에 존재하면 그대로 사용.
 * 2. **fallback**: cursor.pageId 가 [Document.pages] 안에 존재하지 않는 경우
 *    첫 [PermanentPage] 를 fallback 으로 사용. **** — fallback 진입 시점에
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
    // 1. cursor.pageId 가 document.pages 안에 존재하면 그대로 사용 ().
    val cursorPage = document.pages.firstOrNull { it.id == cursor.pageId }
    if (cursorPage != null) {
        return cursorPage.id
    }

    // 2. fallback — 첫 PermanentPage. silent failure 로깅 보강.
    val firstPermanent = document.pages.firstOrNull { it is PermanentPage }
    if (firstPermanent != null) {
        Log.w(
            TAG,
            "endLiveStroke fallback to first PermanentPage (cursor.pageId=${cursor.pageId.raw} " +
                "not found in document.pages — fallback). " +
                "fallbackPageId=${firstPermanent.id.raw}"
        )
        return firstPermanent.id
    }
    return null
}

/**
 * [InputMode.ShapeDrawing] 입력의 도형 그리기 stroke 본문 (  —
 *  + + + 정합).
 *
 * # 책임
 *
 * 도형 그리기 path 를 결선한다. ShapeDrawing path 는 PointerType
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
 * 1. **first hit** — [InputCoordinateResolver.contentPixelToPageLocalEMU] 위임. hit miss 시 gesture 종료
 *    (cumulative content 영역 밖 — 도형 그리기 시작 0).
 * 2. **targetPageId 결정** — [resolveTargetPageId] 위임 (+ 정합 —
 *    cursor.pageId 우선 + 첫 [PermanentPage] fallback). 결정 실패 시 [Log.w] 로 silent failure
 *    가시성 보강 후 즉시 return (Document 에 PermanentPage 가 단 하나도 없는 이론상 도달 불가
 *    path).
 * 3. **startDrawing** — first hit 의 page-local [com.starpiece.docunote.domain.layout.model.PointEMU]
 *    로 [ShapeViewModel.startDrawing] dispatch — [ShapeViewModel.liveShapeState] StateFlow 활성화
 *    (SSoT — ShapeLayer 의 collectAsState 결선 자연 시각화).
 * 4. **drag / up loop** — awaitPointerEvent(Main pass) 추적:
 *    - **2-finger 진입** → [ShapeViewModel.cancelDrawing] + gesture 종료 (consume 0, outer Box
 *      의 multi-touch only path 위임 —  산출 정합).
 *    - **drag** → [InputCoordinateResolver.contentPixelToPageLocalEMU] 변환 + [ShapeViewModel.updateDrawing]
 *      dispatch (page-local PointEMU). hit == null (cumulative content 영역 밖) 인 경우 frame
 *      skip — 사용자가 viewport 밖으로 끌고 나갔다 다시 들어올 때 자연스러운 path 재개 (도형
 *      end 좌표는 마지막 hit 좌표 보존).
 *    - **up** → [ShapeViewModel.commitShape] dispatch (targetPageId 인자) + change.consume() +
 *      return. ShapeViewModel 본문이 최소 도형 크기 검증 + AddOverlay dispatch 자체 수행.
 *
 * # firstDown.consume() — caller 책임
 *
 * 본 helper 는 firstDown.consume() 을 직접 호출하지 않는다 — caller (EditorInputLayer 본문 안
 * ShapeDrawing 분기) 가 routing 결정 직후 firstDown.consume() 즉시 호출 ( 의
 * PointerType.Stylus / Eraser / Touch+fingerAsPenEnabled 분기 패턴 정합).
 *
 * # PointerType 무관 routing (정합)
 *
 * 본 helper 는 firstDown.type 별 분기 0 — caller 의 ShapeDrawing 분기가 PointerType 무관 모든
 * 입력을 본 helper 로 routing (mode-driven path — 도형 그리기
 * 시점에 사용자가 손가락 / 스타일러스 / 마우스 모두 사용 가능).
 *
 * @param firstDown 첫 down [androidx.compose.ui.input.pointer.PointerInputChange] (caller 가
 *   awaitFirstDown 으로 획득 + consume 처리).
 * @param document 현재 [Document].
 * @param cursor 현재 [Cursor] (commitShape targetPageId 결정 source — 정합).
 * @param shapeViewModel [ShapeViewModel] 인스턴스 — startDrawing / updateDrawing / commitShape /
 *   cancelDrawing dispatch 진입점.
 * @param inputCoordinateResolver [InputCoordinateResolver] 인스턴스.
 * @param transformStateProvider 현재 [TransformState] 를 제공하는 lambda ( Iteration
 *   15  — + 정합 —  의 `transformState:
 *   TransformState` snapshot 인자 폐기). [InputCoordinateResolver.contentPixelToPageLocalEMU] 의 inverse
 *   transform 결선을 매 호출 fresh read 로 보장 — 본 helper 안 firstHit + drag loop 의 두 호출
 *   site 에 lambda 자체가 cascading. gesture 진행 중 zoom / pan 변화 시점에도 closure stale
 *   capture 차단 ().
 * @param transformOriginFractionXProvider graphicsLayer
 *   [androidx.compose.ui.graphics.TransformOrigin] X fraction (0~1) 의 fresh read lambda
 *   (  — + 정합 —
 *   sibling lambda 패턴). 본 helper 안 firstHit + drag loop 의 두 호출 site 에 lambda 자체가
 *   cascading — [InputCoordinateResolver.contentPixelToPageLocalEMU] 본문 안에서 cumulative content
 *   width pixel 곱으로 screen pixel pivot 환산 → [TransformState.screenToContent] 의 inverse
 *   transform pivot 결선 ( 회복).
 * @param transformOriginFractionYProvider graphicsLayer
 *   [androidx.compose.ui.graphics.TransformOrigin] Y fraction (0~1) 의 fresh read lambda
 *   (  — + 정합 —
 *   sibling lambda 패턴). 본 helper 안 firstHit + drag loop 의 두 호출 site 에 lambda 자체가
 *   cascading — [InputCoordinateResolver.contentPixelToPageLocalEMU] 본문 안에서 cumulative content
 *   height pixel 곱으로 screen pixel pivot 환산 → [TransformState.screenToContent] 의 inverse
 *   transform pivot 결선 ( 회복).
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
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginFractionXProvider: () -> Float,
    transformOriginFractionYProvider: () -> Float,
    dpi: Float
) {
    // 첫 down 시점에 이미 multi-touch 라면 (e.g., 2 finger 동시 down) 즉시 gesture 종료 —
    //   outer Box 의 multi-touch only path 위임 ( 산출 정합 — runStrokePath
    //   sibling pattern).
    val initialPressedCount = currentEvent.changes.count { it.pressed }
    if (initialPressedCount >= 2) {
        return
    }

    // 1. first hit — content-pixel → page-local EMU 변환.
    //     — transformStateProvider lambda cascading (
    //   + 정합 —  의 transformState snapshot 인자 폐기).
    //     — transformOriginFraction lambda cascading (
    //   + 정합 —  sibling lambda 패턴 —  회복).
    //   outer Box pointerInput 좌표 = screen space (zoomed) → InputCoordinateResolver.contentPixelToPageLocalEMU
    //   의 본문 첫 줄 `transformStateProvider()` invoke 가 fresh TransformState 산출 +
    //   `transformOriginFractionXProvider()` / `transformOriginFractionYProvider()` invoke 가 fresh
    //   pivot fraction 산출 → screenToContent inverse 정확 적용 (closure stale capture 차단).
    val firstHit: PageLocalHit = inputCoordinateResolver.contentPixelToPageLocalEMU(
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

    // 2. targetPageId 결정 — resolveTargetPageId 위임 (+ 정합).
    //    도형 그리기 path 는 cursor.pageId 우선 (사용자가 cursor 가 위치한 page 안에
    //    도형 그릴 가능성 높음) + 첫 PermanentPage fallback (이론상 도달 불가 path).
    //
    //    firstHit.pageId 사용 vs resolveTargetPageId — runStrokePath 와 sibling 정합으로
    //    resolveTargetPageId 위임. 사용자가 ShapeDrawing 모드 진입 + drag 시점에 cursor.pageId
    //    와 firstHit.pageId 가 동일하면 변경 0; 불일치 시 cursor.pageId 우선.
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
        //   위임 —  산출 정합).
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
            //   → ShapeLayer 의 collectAsState 자연 시각화 — SSoT 정합).
            //     — transformStateProvider lambda cascading
            //   (+ 정합 —  의 transformState
            //   snapshot 인자 폐기).
            //     — transformOriginFraction lambda cascading
            //   (+ 정합 —  sibling —
            //   회복). drag move 좌표 = screen space (zoomed) → 본문 첫 줄 `transformStateProvider()` /
            //   `transformOriginFractionXProvider()` / `transformOriginFractionYProvider()` invoke fresh
            //   read → inverse transform pivot 정확 적용 (gesture 진행 중 zoom anchor 변화 시점에도
            //   closure stale capture 차단).
            val hit = inputCoordinateResolver.contentPixelToPageLocalEMU(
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

/**
 * [InputMode.ElementSelect] 입력의 element(도형/이미지) 선택·조작 stroke 본문 ([runShapePath]
 * sibling).
 *
 * # 책임
 *
 * element 조작 path 를 결선한다. PointerType 무관(caller 의 ElementSelect 분기가 mode-driven
 * routing 결정)으로 단일 pointer 흐름 안에서 (1) grab 판정 (2) drag 라이프사이클 (3) longpress
 * context menu 신호를 수행한다. hit 판정은 [ElementControllerSet.resolve] (단일 `hitTestOverlay`
 * 호출 + type-dispatch) 가 단일 권위 — per-type narrowing 없이 zOrder 최상위 1개가 정확히 hit.
 *
 * # grab 판정 우선순위
 *
 * 1. **handle grab** — 선택된 element 가 있으면 [ElementTransformController.findHandleAt] 로 핸들
 *    grab 판정. 핸들이 잡히면 [HandlePosition.ROTATION] → 회전, 그 외 → 크기 조절 모드 진입.
 * 2. **body hit** — [ElementControllerSet.resolve] 로 zOrder 최상위 element hit. hit 시
 *    [ElementControllerSet.Resolution.select] (VM 고유 select hook 경유 — Shape 스타일 백업) 후
 *    이동 모드 진입.
 * 3. **miss** — [ElementControllerSet.deselectAll] (빈영역 deselect). firstDown 미consume —
 *    뒤따르는 drag 가 outer Box panning 으로 위임된다.
 *
 * # drag 라이프사이클 (drag 종료 단일 dispatch)
 *
 * | 이벤트 | controller 호출 | dispatch |
 * |---|---|---|
 * | onDragStart (grab/body 진입) | [ElementTransformController.beginTransform] | 0 |
 * | onDrag (frame) | move / resize / rotate (ephemeral 미리보기) | 0 |
 * | onDragEnd (up) | [ElementTransformController.finishTransform] | ReplaceOverlay 1회 |
 * | onDragCancel (2-finger) | [ElementTransformController.cancelTransform] | 0 (원복) |
 *
 * # delta 모델 (move/rotate 증분 / resize grab-base total)
 *
 * - **move** — frame-증분(직전 hit 대비)을 [ElementTransformController.move] 에 전달. additive
 *   누적이 total 동치.
 * - **rotate** — rotation handle drag 의 frame-증분 각도(중심 기준 pointer 각도 변화)를
 *   [ElementTransformController.rotate] 에 전달. additive 누적이 total 동치.
 * - **resize** — grab 시점(grabHit) 대비 누적 total-delta 를 [ElementTransformController.resize]
 *   에 전달(증분 누적 아님) — Image scale 곱산의 frame-증분 누적 drift 차단.
 *
 * # null / page 경계 frame skip
 *
 * [InputCoordinateResolver.contentPixelToPageLocalEMU] 가 null(viewport 밖) 또는 직전/현재
 * `pageId` 불일치 시 frame skip — page-local 좌표계 불일치 차분 방지([runShapePath] frame skip
 * 패턴 정합).
 *
 * # longpress context menu 신호
 *
 * grab/body 진입 후 touchSlop 초과 이동이 없는 채 [longPressTimeoutMillis] 가 경과하면
 * [ElementTransformController.requestContextMenu] 로 신호를 출력하고 gesture 를 종료한다 (메뉴
 * UI / 액션 dispatch 는 E4 영역). drag-slop 초과가 먼저 발생하면 move/resize/rotate 로 분기되어
 * longpress 는 취소된다 (동일 pointer 흐름 한 자리에서 race — consume 충돌 회피).
 *
 * @param firstDown 첫 down [PointerInputChange] (caller 가 awaitFirstDown 으로 획득).
 * @param elementControllers [ElementControllerSet] — hit resolve + 선택/조작 진입점.
 * @param document 현재 [Document].
 * @param touchSlop drag 판정 임계 거리 (pixel) — longpress vs drag race.
 * @param longPressTimeoutMillis longpress 검출 타이머 (ms) — 시스템 [androidx.compose.ui.platform.ViewConfiguration].
 * @param inputCoordinateResolver content-pixel ↔ page-local EMU 변환기.
 * @param transformStateProvider 현재 [TransformState] 의 fresh read lambda (sibling 동형 cascade).
 * @param transformOriginFractionXProvider graphicsLayer X pivot fraction 의 fresh read lambda.
 * @param transformOriginFractionYProvider graphicsLayer Y pivot fraction 의 fresh read lambda.
 * @param dpi content space pixel ↔ EMU 변환의 dpi.
 *
 * @see ElementControllerSet.resolve
 * @see ElementTransformController.beginTransform
 * @see ElementTransformController.finishTransform
 * @see ElementTransformController.cancelTransform
 * @see InputMode.ElementSelect
 */
private suspend fun AwaitPointerEventScope.runElementPath(
    firstDown: androidx.compose.ui.input.pointer.PointerInputChange,
    elementControllers: ElementControllerSet,
    document: Document,
    touchSlop: Float,
    longPressTimeoutMillis: Long,
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginFractionXProvider: () -> Float,
    transformOriginFractionYProvider: () -> Float,
    dpi: Float
) {
    // 첫 down 시점에 이미 multi-touch 라면 즉시 종료 — outer Box 의 multi-touch only path 위임
    //   (runShapePath sibling pattern).
    val initialPressedCount = currentEvent.changes.count { it.pressed }
    if (initialPressedCount >= 2) {
        return
    }

    // 1. first hit — content-pixel → page-local EMU 변환 (sibling 동형 cascade).
    val firstHit: PageLocalHit = inputCoordinateResolver.contentPixelToPageLocalEMU(
        document = document,
        contentX = firstDown.position.x,
        contentY = firstDown.position.y,
        dpi = dpi,
        transformStateProvider = transformStateProvider,
        transformOriginFractionXProvider = transformOriginFractionXProvider,
        transformOriginFractionYProvider = transformOriginFractionYProvider
    ) ?: run {
        // 어느 page 에도 hit 안 함 (cumulative content 영역 밖) — 빈영역 deselect 후 종료.
        //   firstDown 미consume → outer Box panning 위임.
        elementControllers.deselectAll()
        if (BuildConfig.DEBUG) {
            Log.d(
                TAG,
                "runElementPath: firstHit miss at content " +
                    "(${firstDown.position.x}, ${firstDown.position.y}) — deselectAll + 종료"
            )
        }
        return
    }

    // 2. grab 판정 우선순위 — handle → body → miss.
    //    activeController = 조작 라이프사이클을 구동할 controller (선택된 element 의 controller).
    //    선택된 element 의 controller 를 찾기 위해, 먼저 handle grab 을 두 controller 모두에서
    //    시도한다 — 단, 핸들은 *선택된* element 에서만 렌더되므로 selectedElement non-null 인
    //    controller 만 findHandleAt 이 의미를 갖는다.
    val shapeController = elementControllers.shapeController
    val imageController = elementControllers.imageController

    // a. handle grab — 선택 element 가 있는 controller 에서 핸들 판정.
    var activeController: ElementTransformController<*>? = null
    var grabbedHandle: HandlePosition? = null
    val shapeHandle = if (shapeController.selectedElement.value != null) {
        shapeController.findHandleAt(firstHit.point)
    } else null
    if (shapeHandle != null) {
        activeController = shapeController
        grabbedHandle = shapeHandle
    } else {
        val imageHandle = if (imageController.selectedElement.value != null) {
            imageController.findHandleAt(firstHit.point)
        } else null
        if (imageHandle != null) {
            activeController = imageController
            grabbedHandle = imageHandle
        }
    }

    // b. body hit — handle miss 시 zOrder 최상위 element resolve + 선택 진입.
    if (activeController == null) {
        val resolution = elementControllers.resolve(firstHit.pageId, firstHit.point)
        if (resolution != null) {
            resolution.select()
            activeController = resolution.controller
        }
    }

    // c. miss — handle / body 모두 miss → 빈영역 deselect + 종료 (firstDown 미consume).
    if (activeController == null) {
        elementControllers.deselectAll()
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "runElementPath: handle/body miss — deselectAll + 종료")
        }
        return
    }

    // grab/body 진입 확정 — firstDown consume + beginTransform (grab 스냅샷 + 누적 totalΔ=0).
    firstDown.consume()
    activeController.beginTransform()

    // 회전 중심 (rotation handle drag 의 frame-증분 각도 산출용). grab 시점 1회 산출.
    val rotationCenter: PointEMU? = activeController.rotationCenter()

    // drag loop 상태:
    //   previousHit — move/rotate base (프레임 간 추적).
    //   grabHit     — resize base (grab 고정).
    var previousHit: PageLocalHit = firstHit
    val grabHit: PageLocalHit = firstHit

    // 3. longpress vs drag race (pre-drag 단계) — touchSlop 초과 전까지 단일 절대 데드라인 타이머.
    //
    // longpress 타이머는 gesture 시작 시점 1회만 건 절대 deadline (Compose 의 canonical
    // awaitLongPressOrCancellation 패턴 정합 — 단일 withTimeout 이 awaitPointerEvent loop 전체를
    // 감싼다). 매 event 마다 타이머를 재시작하면(per-event idle timeout), 정지 hold 중에도
    // 디지타이저가 방출하는 sub-touchSlop jitter move event 가 타이머를 끝없이 재시작시켜 longpress
    // 가 영영 발화하지 않는 결함이 생긴다. 절대 deadline 으로 두어 jitter 와 무관하게 발화한다.
    //
    // slop 미초과 구간은 어떤 변환도 적용하지 않고 previousHit 도 갱신하지 않는다 — slop 초과 첫
    // frame 의 delta 가 firstHit(=grab 시점) 기준 total 로 산출되도록 base 를 고정(첫 실효 변환의
    // 점프/누락 방지). slop 미초과 tap-select 가 mode 를 MOVING 등으로 전이시켜 finishTransform 의
    // dirty-guard(이동 0 = dispatch 0)를 무력화하는 것도 차단(runTapPath !hasMoved 게이트 sibling).
    //
    // withTimeoutOrNull 의 반환:
    //   - non-null PointerInputChange — slop 초과 확정(drag 단계 loop 의 첫 frame).
    //   - null — pre-drag 단계 안에서 종료(up / 2-finger 처리 후 dragTerminated=true) 또는 타이머 경과.
    var dragTerminated = false
    val slopExceededChange: androidx.compose.ui.input.pointer.PointerInputChange? =
        withTimeoutOrNull(longPressTimeoutMillis) {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                val pressedCount = event.changes.count { it.pressed }

                // 2-finger 진입 → cancelTransform (원복) + 종료 (consume 0 → outer Box pinch/pan 위임).
                if (pressedCount >= 2) {
                    activeController.cancelTransform()
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "runElementPath: 2-finger detected pre-drag — cancelTransform")
                    }
                    dragTerminated = true
                    return@withTimeoutOrNull null
                }

                val change = event.changes.first()

                if (change.changedToUp()) {
                    // up (미이동) → finishTransform (변환 0 = dispatch 0, dirty-guard 보존).
                    activeController.finishTransform()
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "runElementPath: up (pre-drag) → finishTransform (moved=false)")
                    }
                    change.consume()
                    dragTerminated = true
                    return@withTimeoutOrNull null
                }

                // touchSlop 초과 판정 — firstDown 기준 누적 거리.
                val dx = (change.position.x - firstDown.position.x)
                val dy = (change.position.y - firstDown.position.y)
                if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                    // slop 초과 — drag 단계 loop 로 전환 (이 change 가 첫 drag frame).
                    return@withTimeoutOrNull change
                }

                // slop 미초과 — 변환 0 + previousHit 갱신 0 (base 고정). consume 으로 panning 회피.
                change.consume()
            }
            @Suppress("UNREACHABLE_CODE")
            null
        }

    if (dragTerminated) {
        // pre-drag 단계 안에서 up / 2-finger 로 이미 종료 처리됨.
        return
    }

    if (slopExceededChange == null) {
        // 타이머 경과 (미이동 상태로 longPressTimeoutMillis 도달) → longpress context menu 신호.
        //   변환은 slop 게이트로 적용된 적이 없으나, 방어적으로 cancelTransform 으로 grab 시점 상태로
        //   복귀시켜 ephemeral 미리보기 / mode / grabSnapshot 을 확실히 정리한다(SSoT desync 차단).
        activeController.cancelTransform()
        val selectedId = activeController.selectedId.value
        if (selectedId != null) {
            activeController.requestContextMenu(selectedId, grabHit.point)
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "runElementPath: longpress → requestContextMenu(${selectedId.raw})")
            }
        }
        return
    }

    // 4. drag 단계 — drag loop (slop 초과 확정). 첫 frame = slopExceededChange.
    var pendingChange: androidx.compose.ui.input.pointer.PointerInputChange? = slopExceededChange
    while (true) {
        val change: androidx.compose.ui.input.pointer.PointerInputChange
        if (pendingChange != null) {
            change = pendingChange
            pendingChange = null
        } else {
            val event = awaitPointerEvent(PointerEventPass.Main)
            val pressedCount = event.changes.count { it.pressed }

            // 2-finger 진입 → cancelTransform (원복) + 종료.
            if (pressedCount >= 2) {
                activeController.cancelTransform()
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "runElementPath: 2-finger detected mid-drag — cancelTransform")
                }
                return
            }
            change = event.changes.first()
        }

        if (change.changedToUp()) {
            // up → finishTransform (변환 발생 시 ReplaceOverlay 단일 dispatch).
            activeController.finishTransform()
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "runElementPath: up → finishTransform (moved=true)")
            }
            change.consume()
            return
        }

        // drag — page-local EMU 변환.
        val curHit = inputCoordinateResolver.contentPixelToPageLocalEMU(
            document = document,
            contentX = change.position.x,
            contentY = change.position.y,
            dpi = dpi,
            transformStateProvider = transformStateProvider,
            transformOriginFractionXProvider = transformOriginFractionXProvider,
            transformOriginFractionYProvider = transformOriginFractionYProvider
        )
        if (curHit == null) {
            // viewport 밖 — frame skip (previousHit 갱신 보류).
            change.consume()
            continue
        }
        if (curHit.pageId != previousHit.pageId) {
            // page-local 좌표계 불일치 — frame skip (page 경계 넘는 차분 방지).
            change.consume()
            continue
        }

        when {
            grabbedHandle == HandlePosition.ROTATION -> {
                // 회전 — 중심 기준 pointer 각도의 frame-증분.
                if (rotationCenter != null) {
                    val prevAngle = atan2(
                        (previousHit.point.y - rotationCenter.y).toDouble(),
                        (previousHit.point.x - rotationCenter.x).toDouble()
                    )
                    val curAngle = atan2(
                        (curHit.point.y - rotationCenter.y).toDouble(),
                        (curHit.point.x - rotationCenter.x).toDouble()
                    )
                    val deltaDeg = Math.toDegrees(curAngle - prevAngle).toFloat()
                    activeController.rotate(deltaDeg)
                }
                previousHit = curHit
            }
            grabbedHandle != null -> {
                // 크기 조절 — grab 시점 대비 누적 total-delta (grab-base, 증분 누적 아님).
                val totalDeltaX = curHit.point.x - grabHit.point.x
                val totalDeltaY = curHit.point.y - grabHit.point.y
                activeController.resize(grabbedHandle, totalDeltaX, totalDeltaY)
                // previousHit 갱신 불필요 (resize 는 grabHit 고정 base) 이나 page 경계 추적용 유지.
                previousHit = curHit
            }
            else -> {
                // 이동 — frame-증분 (직전 hit 대비, additive 누적).
                val frameDeltaX = curHit.point.x - previousHit.point.x
                val frameDeltaY = curHit.point.y - previousHit.point.y
                activeController.move(frameDeltaX, frameDeltaY)
                previousHit = curHit
            }
        }
        change.consume()
    }
}
