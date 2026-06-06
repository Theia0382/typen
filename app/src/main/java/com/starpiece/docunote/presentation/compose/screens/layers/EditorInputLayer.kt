package com.starpiece.docunote.presentation.compose.screens.layers

import android.util.Log
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.IntSize
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.HandwritingViewModel
import com.starpiece.docunote.application.viewmodel.ShapeViewModel
import com.starpiece.docunote.application.viewmodel.element.ElementControllerSet
import com.starpiece.docunote.application.viewmodel.element.ElementTransformController
import com.starpiece.docunote.domain.common.input.PointerKind
import com.starpiece.docunote.domain.document.findOwnerPageId
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.Point2D
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.presentation.gesture.DefaultGestureEngine
import com.starpiece.docunote.presentation.gesture.GestureAction
import com.starpiece.docunote.presentation.gesture.GestureContext
import com.starpiece.docunote.presentation.gesture.GestureEngine
import com.starpiece.docunote.presentation.gesture.GestureEvent
import com.starpiece.docunote.presentation.gesture.GestureState
import com.starpiece.docunote.presentation.gesture.GrabBase
import com.starpiece.docunote.presentation.gesture.HitTarget
import com.starpiece.docunote.presentation.gesture.TimeoutKind
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.layout.ViewportPivot
import com.starpiece.docunote.presentation.rendering.InputCoordinateResolver
import com.starpiece.docunote.presentation.rendering.PageLocalHit
import com.starpiece.docunote.presentation.rendering.ViewportCalculator
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.atan2

private const val TAG = "EditorInputLayer"

/**
 * Editor 의 통합 입력 Layer Composable.
 *
 * 단일 [pointerInput] modifier + 단일 [awaitEachGesture] 펌프 안에서 모든 포인터 입력을 수신하고,
 * 순수 제스처 엔진([GestureEngine])의 판정에 따라 손글씨 / 도형 / 텍스트 / element 조작 / viewport
 * 로 routing 한다. 약식 식별자(`InputLayer`, `EIL`) 대신 책임을 명시하는 도메인 명명을 사용한다.
 *
 * # 2층 구조 — 순수 엔진 + 어댑터
 *
 * 본 Composable 은 **어댑터**다. 제스처 판정(FSM)은 부작용 없는 순수 엔진([GestureEngine.process])이
 * 전담하고, 어댑터는 (1) 경계 변환(Compose 입력 → 도메인 어휘) (2) 부작용(consume / 타이머 /
 * dispatch / transformState 변이) (3) 액션 → 실행처 라우팅([executeActions])만 담당한다. 엔진
 * 인스턴스는 stateless 순수 함수이므로 [remember] 로만 주입한다(DI 불요).
 *
 * # 어댑터 진입 pre-gate (엔진 진입 전 선차단)
 *
 * 다음 두 path 는 엔진 펌프 진입 *전* 어댑터 pre-gate 에서 분기한다 — 엔진의 `Idle` + `PointerDown`
 * 손글씨 / 도형 전이는 이 pre-gate 가 주입하는 첫 이벤트의 전이를 결정론적으로 재평가한 결과와 일치한다.
 *
 * 1. **[InputMode.ShapeDrawing] 모드 & shapeViewModel non-null** → [runShapePath] (PointerType 무관).
 * 2. **Stylus / Eraser / (Touch & fingerAsPenEnabled)** → [runStrokePath] (손글씨).
 *
 * 위 두 path 가 가로채므로, 엔진 펌프에는 **Touch & !fingerAsPenEnabled** 입력만 도달한다. 즉
 * element 조작(tap-select / body-drag / handle-resize / handle-rotate / contextmenu / deselect)과
 * cursor 배치(tap) / 1-finger pan 판정만 엔진이 담당한다. element 위에 Stylus 가 내려오면 손글씨
 * pre-gate 가 우선하므로 element 조작은 Touch 전용이다.
 *
 * # 엔진 펌프 (Touch & !fingerAsPenEnabled)
 *
 * `awaitFirstDown` → down 시점 1회 baking([resolveHit] 으로 [GestureContext] 구성) → `PointerDown`
 * 주입 → ([GestureState.SingleTouch] 진입 시) long-press 절대 deadline 경합(SingleTouch 잔류 구간 한정)
 * → SingleTouch 이탈 시 deadline 밖 drag / pan / zoom 펌프 인계 → 각 프레임 `awaitPointerEvent` →
 * [GestureEvent] 생성 → [GestureEngine.process] → [executeActions] → 상태 갱신 → [GestureState.Idle]
 * 도달 시 종료.
 *
 * - [resolveHit] 은 부작용 없이(`hitTestOverlay` 만 사용, select 람다 미호출) down 시점 [HitTarget]
 *   을 산출한다 — 핸들 / body / 텍스트 / 빈영역 판정. 실제 선택(select)은 `ElementGrab` / `ElementTap`
 *   실행 시점에 한다.
 * - long-press deadline 은 gesture 시작 시 1회 건 절대 deadline([withTimeoutOrNull]) 으로, 정지 hold
 *   중 sub-slop jitter 가 타이머를 재시작시키지 않는다. deadline 은 [GestureState.SingleTouch] *잔류*
 *   구간에만 적용된다 — slop 초과 이동으로 SingleTouch 를 이탈(pan / element 조작 / pinch zoom)하면
 *   첫 펌프가 deadline 안에서 즉시 반환하고, 후속 drag / pan / zoom 펌프는 deadline 밖에서 진행한다.
 *   따라서 deadline(Android 기본 ~400ms)을 넘기는 일상적 drag 가 강제 취소 + stale long-press 발화로
 *   이어지지 않는다.
 * - **viewport(`ViewportTransform`) 액션을 본 레이어가 직접 실행**한다 — 1-finger Touch pan(`factor=1f`)
 *   과 2-finger pinch zoom + pan 이 모두 이 단일 펌프로 합류한다(viewport 변형 단일 합류 지점). 합성
 *   액션을 [TransformState.zoom] → [TransformState.pan] → [ViewportCalculator.constrainTransform] cascade
 *   로 적용한 뒤 [onViewportTransform] 콜백으로 호출자(EditorCanvas)의 transformState 를 갱신하고 입력을
 *   consume 한다. 초기 동시 2-finger down 도 본 펌프가 직접 [GestureState.ZoomPan] 으로 흡수한다.
 *
 * # element 조작 라이프사이클
 *
 * down 시점에는 grab/select 를 하지 않고 [GestureState.SingleTouch] 로 대기한다(deferred grab).
 * slop 초과 이동이 발생하면 `ElementGrab`(미선택 시 select 선행 + beginTransform) + `ElementDragTo`
 * 로 조작을 시작한다. 이동 없이 up 하면 `ElementTap`(select + 현 라이프사이클 begin/finish dirty-guard)
 * 으로 선택만 한다. element 의 move / resize / rotate 산식은 전량 [ElementTransformController] 가
 * 담당하며, 엔진은 grab 신호만 산출한다.
 *
 * # placement
 *
 * 본 Composable 은 [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 의 outer Box
 * 직접 자식으로 placement 된다 — graphicsLayer 외부 → pointer event 좌표가 screen space(zoomed).
 * 좌표 inverse transform 은 [InputCoordinateResolver.contentPixelToPageLocalEMU] 의 transformState /
 * transformOriginScreen pivot lambda cascading 으로 매 호출 fresh read 한다([pointerInput] key 미포함 —
 * key 에 추가하면 gesture 진행 중 awaitEachGesture coroutine 이 self-cancel 된다). [transformStateProvider] /
 * [viewportSizeProvider] 도 같은 이유로 lambda fresh read 만 사용하고 key 에 포함하지 않는다.
 *
 * @param document 현재 [Document] (target page 결정 + cumulative content 좌표 변환의 source).
 * @param cursor 현재 [Cursor] (손글씨 / 도형 commit 시 targetPageId 결정 source).
 *   nullable 이 아닌 시그니처 — 호출자 (EditorCanvas) 가 cursor null 시 본 Composable 진입 0
 *   (wrap if 분기). [resolveTargetPageId] 의 fallback 이 cursor.pageId 미존재 시 첫 PermanentPage 사용.
 * @param inputMode 현재 [InputMode]. [InputMode.ShapeDrawing] 모드는 어댑터 pre-gate 가 [runShapePath]
 *   로 분기하고, 그 외 모드의 Touch & !fingerAsPenEnabled 입력만 엔진 펌프에 도달한다.
 * @param fingerAsPenEnabled 손가락을 펜으로 사용하는 설정. `true` 면 Touch 도 손글씨 pre-gate 로 분기.
 * @param penConfig 현재 [PenConfig] (penType / color / baseWidth) — 손글씨 / 지우개 dispatch 의 source.
 *   [pointerInput] key 에 포함되어 변경 시 awaitEachGesture coroutine 이 재진입해 stale capture 를 차단한다.
 * @param handwritingViewModel [HandwritingViewModel] 인스턴스 — [runStrokePath] / [runEraserPath] 의
 *   startLiveStroke / continueLiveStroke / endLiveStroke / cancelLiveStroke / eraseStrokeElementsAt 진입점.
 * @param editorViewModel [EditorViewModel] 인스턴스 — `TextTap` 의 [EditorCommand.MoveCursor] dispatch 진입점.
 * @param inputCoordinateResolver [InputCoordinateResolver] 인스턴스 — content-pixel → page-local EMU
 *   변환의 SSoT 단일 위치 ([resolveHit] / 각 path 가 위임).
 * @param transformStateProvider 현재 [TransformState] 를 제공하는 lambda. outer Box (graphicsLayer
 *   외부) 좌표가 screen space (zoomed) 이므로, [InputCoordinateResolver.contentPixelToPageLocalEMU] 가
 *   호출 시점마다 `transformStateProvider()` 로 fresh read 해 inverse transform 을 적용한다. closure
 *   stale capture 차단을 위해 [pointerInput] key 에 미포함한다(추가 시 gesture 진행 중 self-cancel).
 *   `ViewportTransform` 액션 실행 시 cascade 의 base [TransformState] source 로도 사용한다(매 프레임 fresh
 *   read — drag 진행 중 외부 변경 정합).
 * @param onViewportTransform `ViewportTransform` 액션의 cascade([TransformState.zoom] →
 *   [TransformState.pan] → [ViewportCalculator.constrainTransform]) 결과를 호출자에게 전달하는 콜백.
 *   호출자(EditorCanvas)가 본 콜백으로 자신의 transformState 를 갱신한다 — viewport 변형 단일 합류 지점.
 *   1-finger Touch pan(`factor=1f`)과 2-finger pinch zoom + pan 이 모두 이 콜백으로 합류한다.
 *   default `{}` (viewport 미배선 시 변형 적용 0).
 * @param viewportCalculator `ViewportTransform` cascade 의 [ViewportCalculator.constrainTransform]
 *   (scale clamp + pan boundary clamp) 적용 source. nullable + default null — null 시 `ViewportTransform`
 *   미실행(consume 0).
 * @param viewportSizeProvider 현재 viewport pixel [IntSize] 의 fresh read lambda —
 *   [ViewportCalculator.constrainTransform] 의 pan boundary clamp 산출 source. closure stale capture
 *   차단을 위해 [pointerInput] key 에 미포함한다. default `{ IntSize.Zero }`.
 * @param transformOriginScreenXProvider graphicsLayer transformOrigin X pivot in screen pixels
 *   (Px = viewportWidth / 2) 의 fresh read lambda — [TransformState.screenToContent] inverse 에
 *   직접 공급. default `{ 0f }` (pivot top-left). [pointerInput] key 미포함.
 * @param transformOriginScreenYProvider graphicsLayer transformOrigin Y pivot in screen pixels
 *   (Py = viewportHeight / 2) 의 fresh read lambda — [TransformState.screenToContent] inverse 에
 *   직접 공급. default `{ 0f }` (pivot top-left). [pointerInput] key 미포함.
 * @param dpi content space pixel ↔ EMU 변환의 dpi (Editor 매체 — `DpiConstants.densityToDpi(LocalDensity.current.density)`).
 * @param onTapDispatched `TextTap` 의 [EditorCommand.MoveCursor] dispatch 직후 호출되는 callback
 *   (호출자가 invisible BasicTextField 포커스 / IME 표시 수행). default `{}` (IME 활성화 0).
 * @param shapeViewModel [ShapeViewModel] 인스턴스 — [InputMode.ShapeDrawing] pre-gate 의 [runShapePath]
 *   startDrawing / updateDrawing / commitShape / cancelDrawing 진입점. nullable + default null —
 *   인자 생략 시 ShapeDrawing pre-gate 진입 0 (defensive guard).
 * @param elementControllers [ElementControllerSet] 인스턴스 — element 조작의 hit 위임(resolve) +
 *   선택 / 조작 라이프사이클 진입점. nullable + default null — 인자 생략 시 element 조작 0 (cursor 배치 /
 *   pan 만, defensive guard).
 * @param modifier Compose [Modifier] (호출자 EditorCanvas 가 layerWidthHeightModifier 등으로 layout 결정).
 *
 * @see GestureEngine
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
    transformOriginScreenXProvider: () -> Float = { 0f },
    transformOriginScreenYProvider: () -> Float = { 0f },
    dpi: Float,
    onTapDispatched: () -> Unit = {},
    onViewportTransform: (TransformState) -> Unit = {},
    viewportCalculator: ViewportCalculator? = null,
    viewportSizeProvider: () -> IntSize = { IntSize.Zero },
    shapeViewModel: ShapeViewModel? = null,
    elementControllers: ElementControllerSet? = null,
    modifier: Modifier = Modifier
) {
    // 순수 제스처 엔진 주입 — stateless 순수 함수이므로 remember 로만 보유(DI 불요, 인스턴스 공유 안전).
    val engine: GestureEngine = remember { DefaultGestureEngine() }

    Layout(
        modifier = modifier
            .fillMaxSize()
            // key 불변식 — transformState / transformOriginScreen pivot 은 fresh read lambda 로만 접근(key 미포함).
            // key 에 추가하면 gesture 진행 중 awaitEachGesture coroutine 이 self-cancel 된다.
            .pointerInput(fingerAsPenEnabled, inputMode, penConfig, elementControllers) {
                // touchSlop SSoT — PointerInputScope 가 노출하는 ViewConfiguration.
                val touchSlop = viewConfiguration.touchSlop
                val longPressTimeoutMillis = viewConfiguration.longPressTimeoutMillis

                awaitEachGesture {
                    // 첫 down — default Main pass.
                    val firstDown = awaitFirstDown(requireUnconsumed = false)

                    // ── (1) 어댑터 진입 pre-gate (엔진 진입 전 선차단) ─────────────────────
                    // ShapeDrawing 모드 → 도형 그리기 path (PointerType 무관).
                    if (inputMode is InputMode.ShapeDrawing && shapeViewModel != null) {
                        firstDown.consume()
                        runShapePath(
                            firstDown = firstDown,
                            document = document,
                            cursor = cursor,
                            shapeViewModel = shapeViewModel,
                            inputCoordinateResolver = inputCoordinateResolver,
                            transformStateProvider = transformStateProvider,
                            transformOriginScreenXProvider = transformOriginScreenXProvider,
                            transformOriginScreenYProvider = transformOriginScreenYProvider,
                            dpi = dpi
                        )
                        return@awaitEachGesture
                    }

                    // Stylus / Eraser / (Touch & fingerAsPenEnabled) → 손글씨 path.
                    val pointerKind = firstDown.type.toPointerKind()
                    val isHandwriting = pointerKind == PointerKind.Stylus ||
                        pointerKind == PointerKind.Eraser ||
                        (pointerKind == PointerKind.Touch && fingerAsPenEnabled)
                    if (isHandwriting) {
                        firstDown.consume()
                        runStrokePath(
                            firstDown = firstDown,
                            document = document,
                            cursor = cursor,
                            penConfig = penConfig,
                            handwritingViewModel = handwritingViewModel,
                            inputCoordinateResolver = inputCoordinateResolver,
                            transformStateProvider = transformStateProvider,
                            transformOriginScreenXProvider = transformOriginScreenXProvider,
                            transformOriginScreenYProvider = transformOriginScreenYProvider,
                            dpi = dpi
                        )
                        return@awaitEachGesture
                    }

                    // Mouse / Unknown → skip (defensive — consume 0 → outer Box 위임).
                    if (pointerKind != PointerKind.Touch) {
                        if (BuildConfig.DEBUG) {
                            Log.d(TAG, "skip — pointerKind=$pointerKind (consume 0 → outer Box 위임)")
                        }
                        return@awaitEachGesture
                    }

                    // ── (2) 초기 동시 2-finger 가드 (stroke/element 부작용 전 → ZoomPan 직행) ──
                    // 첫 down 시점에 이미 2 finger 이면 down baking / SingleTouch 대기를 건너뛰고
                    // ZoomPan 펌프로 직행한다 — viewport 변형이 본 단일 레이어로 합류한다.
                    if (currentEvent.changes.count { it.pressed } >= 2) {
                        pumpLoop(
                            initial = GestureState.ZoomPan(firstDown.position.toPoint2D()),
                            engine = engine,
                            ctx = GestureContext(
                                inputMode = inputMode,
                                pointerKind = pointerKind,
                                fingerAsPenEnabled = fingerAsPenEnabled,
                                shapeAvailable = shapeViewModel != null,
                                hitTarget = HitTarget.Empty,
                                touchSlop = touchSlop
                            ),
                            document = document,
                            elementControllers = elementControllers,
                            editorViewModel = editorViewModel,
                            inputCoordinateResolver = inputCoordinateResolver,
                            transformStateProvider = transformStateProvider,
                            transformOriginScreenXProvider = transformOriginScreenXProvider,
                            transformOriginScreenYProvider = transformOriginScreenYProvider,
                            dpi = dpi,
                            onTapDispatched = onTapDispatched,
                            onViewportTransform = onViewportTransform,
                            viewportCalculator = viewportCalculator,
                            viewportSizeProvider = viewportSizeProvider,
                            session = ElementManipulationSession()
                        )
                        return@awaitEachGesture
                    }

                    // ── (3) down 시점 1회 baking — GestureContext 구성 (select 부작용 0) ──────
                    val downPos = firstDown.position.toPoint2D()
                    val hitTarget = resolveHit(
                        document = document,
                        downPosition = downPos,
                        elementControllers = elementControllers,
                        inputCoordinateResolver = inputCoordinateResolver,
                        transformStateProvider = transformStateProvider,
                        transformOriginScreenXProvider = transformOriginScreenXProvider,
                        transformOriginScreenYProvider = transformOriginScreenYProvider,
                        dpi = dpi
                    )
                    val ctx = GestureContext(
                        inputMode = inputMode,
                        pointerKind = pointerKind,
                        fingerAsPenEnabled = fingerAsPenEnabled,
                        shapeAvailable = shapeViewModel != null,
                        hitTarget = hitTarget,
                        touchSlop = touchSlop
                    )

                    // element 조작 실행 상태 (drag-loop 가드 holder) — 어댑터-local.
                    val elementSession = ElementManipulationSession()

                    // ── (4) 초기 PointerDown event 주입 ───────────────────────────────────
                    var state: GestureState = GestureState.Idle
                    val downTransition = engine.process(
                        state,
                        GestureEvent.PointerDown(
                            pos = downPos,
                            pointerKind = pointerKind,
                            pointerId = firstDown.id.value,
                            pressure = firstDown.pressure
                        ),
                        ctx
                    )
                    executeActions(
                        actions = downTransition.actions,
                        change = firstDown,
                        ctx = ctx,
                        document = document,
                        elementControllers = elementControllers,
                        editorViewModel = editorViewModel,
                        inputCoordinateResolver = inputCoordinateResolver,
                        transformStateProvider = transformStateProvider,
                        transformOriginScreenXProvider = transformOriginScreenXProvider,
                        transformOriginScreenYProvider = transformOriginScreenYProvider,
                        dpi = dpi,
                        onTapDispatched = onTapDispatched,
                        onViewportTransform = onViewportTransform,
                        viewportCalculator = viewportCalculator,
                        viewportSizeProvider = viewportSizeProvider,
                        session = elementSession
                    )
                    state = downTransition.newState

                    // ── (5) SingleTouch — long-press 절대 deadline 경합 (SingleTouch 잔류 구간 한정) ──
                    // gesture 시작 시 1회 건 절대 deadline — 정지 hold 중 sub-slop jitter 가 타이머를
                    // 재시작시키지 않도록 단일 withTimeoutOrNull 이 감싼다. 단, deadline 은 SingleTouch
                    // *잔류* 구간에만 적용한다(stopWhenLeavingSingleTouch=true) — drag → pan / element
                    // 조작 / pinch zoom 으로 SingleTouch 를 이탈하면 첫 펌프가 즉시 반환하고, 후속 drag
                    // 펌프(step 6)는 deadline 밖에서 진행한다. 이로써 deadline 을 넘기는 drag / pan / zoom
                    // 이 강제 취소 + stale long-press 발화로 이어지지 않는다.
                    val current = state
                    if (current is GestureState.SingleTouch) {
                        val resolvedState = withTimeoutOrNull(longPressTimeoutMillis) {
                            pumpLoop(
                                initial = current,
                                engine = engine,
                                ctx = ctx,
                                document = document,
                                elementControllers = elementControllers,
                                editorViewModel = editorViewModel,
                                inputCoordinateResolver = inputCoordinateResolver,
                                transformStateProvider = transformStateProvider,
                                transformOriginScreenXProvider = transformOriginScreenXProvider,
                                transformOriginScreenYProvider = transformOriginScreenYProvider,
                                dpi = dpi,
                                onTapDispatched = onTapDispatched,
                                onViewportTransform = onViewportTransform,
                                viewportCalculator = viewportCalculator,
                                viewportSizeProvider = viewportSizeProvider,
                                session = elementSession,
                                stopWhenLeavingSingleTouch = true
                            )
                        }
                        if (resolvedState == null) {
                            // deadline 경과 = long-press. 첫 펌프가 SingleTouch 이탈 즉시 반환하므로,
                            // null(타임아웃)은 펌프가 SingleTouch 에 머문 채 deadline 을 넘긴 경우로만 도달한다.
                            val timeoutTransition = engine.process(
                                current,
                                GestureEvent.Timeout(TimeoutKind.LONG_PRESS, current.downPos),
                                ctx
                            )
                            executeActions(
                                actions = timeoutTransition.actions,
                                change = firstDown,
                                ctx = ctx,
                                document = document,
                                elementControllers = elementControllers,
                                editorViewModel = editorViewModel,
                                inputCoordinateResolver = inputCoordinateResolver,
                                transformStateProvider = transformStateProvider,
                                transformOriginScreenXProvider = transformOriginScreenXProvider,
                                transformOriginScreenYProvider = transformOriginScreenYProvider,
                                dpi = dpi,
                                onTapDispatched = onTapDispatched,
                                onViewportTransform = onViewportTransform,
                                viewportCalculator = viewportCalculator,
                                viewportSizeProvider = viewportSizeProvider,
                                session = elementSession
                            )
                            return@awaitEachGesture
                        }
                        state = resolvedState
                    }

                    // ── (6) drag / 종료 펌프 (long-press 경합을 벗어난 후) ─────────────────
                    // [GestureState.Idle] 이 아니면 펌프를 이어간다. [GestureState.ZoomPan] 도 본
                    // 단일 레이어가 직접 흡수하므로(viewport 단일 합류) 펌프를 계속한다 — 종료는
                    // 펌프 안에서 [GestureState.Idle] 도달 시.
                    if (state !is GestureState.Idle) {
                        pumpLoop(
                            initial = state,
                            engine = engine,
                            ctx = ctx,
                            document = document,
                            elementControllers = elementControllers,
                            editorViewModel = editorViewModel,
                            inputCoordinateResolver = inputCoordinateResolver,
                            transformStateProvider = transformStateProvider,
                            transformOriginScreenXProvider = transformOriginScreenXProvider,
                            transformOriginScreenYProvider = transformOriginScreenYProvider,
                            dpi = dpi,
                            onTapDispatched = onTapDispatched,
                            onViewportTransform = onViewportTransform,
                            viewportCalculator = viewportCalculator,
                            viewportSizeProvider = viewportSizeProvider,
                            session = elementSession
                        )
                    }
                }
            }
    ) { _, constraints ->
        // 자체 자식 0 — placement 만 담당 (gesture 만 처리하는 invisible Layer).
        layout(constraints.maxWidth, constraints.maxHeight) { /* no children */ }
    }
}

/**
 * element 조작 실행 상태 holder — 어댑터-local drag-loop 가드.
 *
 * 순수 엔진은 grab 신호([GestureAction.ElementGrab] / [GestureAction.ElementDragTo] /
 * [GestureAction.ElementRelease] / [GestureAction.ElementCancel])만 산출하고, element 의 move /
 * resize / rotate 산식은 [ElementTransformController] 가 담당한다. 그 산식이 필요로 하는 실행 캐시
 * (활성 controller / grab base / 직전 hit / 회전 중심 / 잡은 핸들)를 본 holder 가 보유한다 —
 * 엔진 상태([GestureState.ElementManipulating].hit.grabBase)가 SSoT 이고 본 holder 는 실행 캐시다.
 *
 * @property activeController 조작 라이프사이클을 구동할 controller (ElementGrab 시 resolve 로 획득).
 * @property grabbedHandle null = body grab(move), non-null = handle grab(resize / rotate).
 * @property grabHit grab 시점 page-local 좌표 (resize total-delta base).
 * @property previousHit 직전 프레임 page-local 좌표 (move / rotate frame-증분 base + page 경계 추적).
 * @property rotationCenter 회전 중심 (handle-rotate frame-증분 각도 산출용, grab 시점 1회 캐시).
 * @property grabOwnerPageId grab 시점 1회 baked 된 owner page (drag-loop frame-skip 비교 anchor).
 *   매 프레임 [previousHit] 재할당으로 drift 하는 page 추적을 대체하는 불변 anchor 다 —
 *   `previousHit.pageId` 는 첫 프레임 후 band 로 drift 하므로 안정적 비교 기준이 못 된다.
 *   self-hit 재-grab 은 `findOwnerPageId` 산출 owner 가, first-select 는 page-keyed resolve
 *   성공 전제상 band=owner 가 baked 되어 양 경로 모두 owner 를 가리킨다.
 */
private class ElementManipulationSession {
    var activeController: ElementTransformController<*>? = null
    var grabbedHandle: HandlePosition? = null
    var grabHit: PageLocalHit? = null
    var previousHit: PageLocalHit? = null
    var rotationCenter: PointEMU? = null
    var grabOwnerPageId: PageId? = null
}

/**
 * down 시점 1회 호출되는 hit 판정 — 부작용(select 람다) 없이 [HitTarget] 을 산출한다.
 *
 * 현 element 조작 path 의 handle-우선 → body-resolve → miss 순서를 select 부작용 없이 재현한다.
 * controller 선택과 `select()` 실행은 `ElementGrab` / `ElementTap` 실행 시점에 한다(여기서 미수행).
 *
 * 1. content-pixel → page-local EMU 변환. miss(어느 page 도 hit X) → [HitTarget.Empty].
 * 2. handle 판정 — 선택된 element 가 있는 controller 에서만 [ElementTransformController.findHandleAt].
 *    핸들이 잡히면 [HitTarget.Element] (grabbedHandle non-null).
 * 3. body 판정 — handle miss 시 [ElementControllerSet.resolve] 의 hit (단, select 람다 미실행).
 *    body hit → [HitTarget.Element] (grabbedHandle null).
 * 4. 둘 다 miss — page hit 자체는 성공. 선택된 element 가 존재하면 "빈 영역 탭 = 해제 의도" 로
 *    [HitTarget.Empty], 선택이 없으면 cursor 배치 가능 영역이므로 [HitTarget.Text].
 *
 * [elementControllers] 가 null(element 조작 미배선)이면 element 판정을 건너뛰고 page hit 여부로만
 * [HitTarget.Text] / [HitTarget.Empty] 를 산출한다.
 *
 * `internal` 가시성 — Compose scope 비의존 순수 변환이라 모듈 내 단위 테스트로 select 부작용 0 을 검증한다.
 *
 * @return down 시점 [HitTarget].
 */
internal fun resolveHit(
    document: Document,
    downPosition: Point2D,
    elementControllers: ElementControllerSet?,
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float,
    dpi: Float
): HitTarget {
    val firstHit = inputCoordinateResolver.contentPixelToPageLocalEMU(
        document = document,
        contentX = downPosition.x,
        contentY = downPosition.y,
        dpi = dpi,
        transformStateProvider = transformStateProvider,
        transformOriginScreenXProvider = transformOriginScreenXProvider,
        transformOriginScreenYProvider = transformOriginScreenYProvider
    ) ?: return HitTarget.Empty

    if (elementControllers != null) {
        // 2. handle 판정 — 선택된 element 가 있는 controller 에서만(findHandleAt 의 selected 전제).
        val shapeController = elementControllers.shapeController
        val imageController = elementControllers.imageController
        // zoom 보정 반경 — 저배율(scale<1)에서 화면상 일정 px 잡기 면적을 유지하도록 EMU 반경을
        // 1/scale 로 확대한다. 고배율(scale>1)에서 반경이 절대값 미만으로 축소돼 잡기 어려워지는
        // 회귀는 DEFAULT_HANDLE_RADIUS 하한으로 차단한다(저배율 확대만 적용). scale 단일 출처는
        // transformStateProvider(SSoT) — resolveHit 이 이미 보유한다.
        val scale = transformStateProvider().scale
        val handleRadius = (HandlePosition.DEFAULT_HANDLE_RADIUS / scale).toInt()
            .coerceAtLeast(HandlePosition.DEFAULT_HANDLE_RADIUS)
        val shapeHandle = if (shapeController.selectedElement.value != null) {
            shapeController.findHandleAt(firstHit.point, handleRadius)
        } else null
        if (shapeHandle != null) {
            val selectedId = shapeController.selectedId.value
            if (selectedId != null) {
                return HitTarget.Element(selectedId, shapeHandle, firstHit.toGrabBase())
            }
        }
        val imageHandle = if (imageController.selectedElement.value != null) {
            imageController.findHandleAt(firstHit.point, handleRadius)
        } else null
        if (imageHandle != null) {
            val selectedId = imageController.selectedId.value
            if (selectedId != null) {
                return HitTarget.Element(selectedId, imageHandle, firstHit.toGrabBase())
            }
        }

        // 3.5 self-hit — 이미 선택된 element 의 재-grab 한정 page-agnostic body 판정.
        //     handle 과 동일 소스(selectedElement 라이브 geometry)로 page-keyed resolve 의
        //     owner≠band miss 에 면역. grabBase.pageId 는 owner page(findOwnerPageId) — drag-loop
        //     frame-skip 비교 및 grab 직접 매핑의 좌표계 정합 전제. page-keyed resolve 보다 우선.
        val selfHit = resolveSelfBody(document, shapeController, imageController, firstHit.point)
        if (selfHit != null) {
            return selfHit
        }

        // 3. body 판정 — resolve 의 hit element(select 람다 미실행).
        val resolution = elementControllers.resolve(firstHit.pageId, firstHit.point)
        if (resolution != null) {
            return HitTarget.Element(resolution.element.id, null, firstHit.toGrabBase())
        }

        // 4. element miss — page hit 성공. 선택된 element 가 존재하면 "빈 영역 탭 = 선택 해제"
        //    의도이므로 Empty 로 산출한다(엔진이 Empty→Deselect 전이). 부작용 0 유지 — 실제
        //    deselect/커서이동 합성은 executeActions Deselect 분기 시점. 선택 존재 판정은
        //    위 handle 판정과 동일 selectedElement.value 를 재사용한다(추가 의존 0, SSoT).
        val hasSelection = shapeController.selectedElement.value != null ||
            imageController.selectedElement.value != null
        if (hasSelection) {
            return HitTarget.Empty
        }
    }

    // 5. element miss + 선택 없음(또는 controllers 부재) — 텍스트(cursor 배치 가능) 영역.
    return HitTarget.Text
}

/**
 * 선택 element 재-grab 의 page-agnostic body self-hit 산출 — 부작용 0 ([HitTarget] 만 산출).
 *
 * [resolveHit] 의 step2(handle) 직후·step3(page-keyed body resolve) 앞에서 호출되어, 이미 선택된
 * element 의 본체 down 을 page-keyed [ElementControllerSet.resolve] 의 owner≠band miss 에 면역인
 * 경로로 인식한다. handle 판정([ElementTransformController.findHandleAt])과 동일하게 선택 element
 * 의 라이브 geometry([ElementTransformController.containsBody])만으로 판정하므로 pageId 를 일절
 * 참조하지 않는다.
 *
 * cross-type 단일 선택 불변(전역에서 shape·image 중 최대 1개만 선택)으로 [containsBody] true 후보
 * controller 는 최대 1개다. 따라서 shape→image 판정 순서는 결과에 영향이 없으며(동시 후보 0),
 * [resolveHit] step2 handle 판정 순서(shape→image)와 동일하게 두어 코드 일관성을 유지한다.
 *
 * [containsBody] true 이면 baked [ElementTransformController.selectedId] 와 owner page
 * ([Document.findOwnerPageId]) 로 [GrabBase] 를 구성해 [HitTarget.Element] (grabbedHandle=null,
 * body grab)을 산출한다. `grabBase.pageId` 를 owner page 로 두는 이유는, 산출 [GrabBase] 가
 * 하류 grab session 의 frame-skip 비교 및 controller 직접 매핑의 좌표계 기준이 되기 때문이다 —
 * self-hit·grab·drag 가 단일 owner pageId 기준을 공유해야 page-keyed miss 에 일관 면역된다.
 *
 * 선택 element 가 없거나(둘 다 [containsBody] false) owner 가 미식별([findOwnerPageId] null)이면
 * null 을 반환해 self-hit 미발화 → [resolveHit] 가 step3(page-keyed resolve)로 진행한다(미선택
 * element 의 첫 body-tap 선택 경로 보존).
 *
 * @param document owner page lookup 대상.
 * @param shapeController shape 선택 SSoT.
 * @param imageController image 선택 SSoT.
 * @param point 판정 좌표 (Page-local EMU, 화면 공간).
 * @return self-hit [HitTarget.Element], 미발화 시 null.
 */
private fun resolveSelfBody(
    document: Document,
    shapeController: ElementTransformController<ShapeElement>,
    imageController: ElementTransformController<ImageElement>,
    point: PointEMU
): HitTarget.Element? {
    val (selectedId, owner) = when {
        shapeController.selectedElement.value != null && shapeController.containsBody(point) ->
            shapeController.selectedId.value to document.findOwnerPageId(
                shapeController.selectedId.value ?: return null
            )
        imageController.selectedElement.value != null && imageController.containsBody(point) ->
            imageController.selectedId.value to document.findOwnerPageId(
                imageController.selectedId.value ?: return null
            )
        else -> return null
    }
    if (selectedId == null || owner == null) return null
    return HitTarget.Element(selectedId, null, GrabBase(owner, point))
}

/**
 * 단일 입력 펌프 — `awaitPointerEvent` → [GestureEvent] 생성 → [GestureEngine.process] →
 * [executeActions] → 상태 갱신. [GestureState.Idle] 도달 시 종료.
 *
 * 좌표 변환(Compose `Offset` → [Point2D])과 손가락 개수 분기(`pressedCount`)는 어댑터 디테일이며,
 * 엔진은 viewport 의도만 알고 몇 손가락에서 왔는지 모른다(C2 OCP 경계). 2-finger 프레임은
 * [calculateZoom] / [calculatePan] / [calculateCentroid] 로 배율·이동·중심을 산출해
 * [GestureEvent.MultiFingerMove] 로 주입한다 — 엔진의 [GestureState.ZoomPan] 전이가 합성
 * `ViewportTransform` 을 산출하고, [executeActions] 가 cascade + 콜백 + consume 으로 실행한다(viewport
 * 변형 단일 합류). [GestureState.ZoomPan] 에서 조기 종료하지 않고, 포인터 수가 2 미만으로 줄어
 * [GestureEvent.PointerUp] 이 들어오면 엔진이 [GestureState.Idle] 로 종료한다.
 *
 * # long-press deadline 생명주기 — [stopWhenLeavingSingleTouch]
 *
 * long-press 절대 deadline([withTimeoutOrNull])은 [GestureState.SingleTouch] *잔류* 구간에만 적용되어야
 * 한다. SingleTouch 를 떠난 뒤(drag → pan / element 조작 / pinch zoom)의 펌프는 deadline 밖에서
 * 진행해야 하며, 그렇지 않으면 deadline(Android 기본 ~400ms)을 넘기는 일상적 drag / pan / zoom 이
 * deadline 으로 강제 취소되고 stale long-press 가 발화한다.
 *
 * [stopWhenLeavingSingleTouch] 가 `true` 이면 펌프는 상태가 [GestureState.SingleTouch] 가 아니게 되는
 * 즉시(또는 [GestureState.Idle] 도달 시) 반환한다 — 이 펌프만 deadline 으로 감싸고, 반환된 비-Idle
 * 상태는 호출자가 deadline 밖 둘째 펌프(`false`)로 이어 종료([GestureState.Idle])시킨다. `false` 이면
 * [GestureState.Idle] 도달 시에만 반환한다(drag / pan / zoom 전담).
 *
 * @param stopWhenLeavingSingleTouch `true` 면 SingleTouch 이탈 즉시 반환(deadline 으로 감쌀 첫 펌프),
 *   `false` 면 [GestureState.Idle] 까지 진행(deadline 밖 둘째 펌프).
 * @return 종료 시점 상태. [stopWhenLeavingSingleTouch] 가 `true` 인 첫 펌프가 SingleTouch 에 머문 채
 *   타임아웃되면 호출자([withTimeoutOrNull])가 null 을 받고 long-press 를 발화한다. SingleTouch 이탈로
 *   반환되면 비-Idle 상태이며, 그 외 정상 종료는 [GestureState.Idle] 이다.
 */
private suspend fun AwaitPointerEventScope.pumpLoop(
    initial: GestureState,
    engine: GestureEngine,
    ctx: GestureContext,
    document: Document,
    elementControllers: ElementControllerSet?,
    editorViewModel: EditorViewModel,
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float,
    dpi: Float,
    onTapDispatched: () -> Unit,
    onViewportTransform: (TransformState) -> Unit,
    viewportCalculator: ViewportCalculator?,
    viewportSizeProvider: () -> IntSize,
    session: ElementManipulationSession,
    stopWhenLeavingSingleTouch: Boolean = false
): GestureState {
    var state = initial
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Main)
        val change = event.changes.first()
        val pressedCount = event.changes.count { it.pressed }

        val gestureEvent: GestureEvent = when {
            pressedCount == 0 -> GestureEvent.PointerUp(change.position.toPoint2D())
            pressedCount >= 2 -> GestureEvent.MultiFingerMove(
                centroid = event.calculateCentroid(useCurrent = true).toPoint2D(),
                zoomChange = event.calculateZoom(),
                panChange = event.calculatePan().toPoint2D()
            )
            else -> GestureEvent.PointerMove(change.position.toPoint2D(), change.pressure)
        }

        val transition = engine.process(state, gestureEvent, ctx)
        executeActions(
            actions = transition.actions,
            change = change,
            ctx = ctx,
            document = document,
            elementControllers = elementControllers,
            editorViewModel = editorViewModel,
            inputCoordinateResolver = inputCoordinateResolver,
            transformStateProvider = transformStateProvider,
            transformOriginScreenXProvider = transformOriginScreenXProvider,
            transformOriginScreenYProvider = transformOriginScreenYProvider,
            dpi = dpi,
            onTapDispatched = onTapDispatched,
            onViewportTransform = onViewportTransform,
            viewportCalculator = viewportCalculator,
            viewportSizeProvider = viewportSizeProvider,
            session = session,
            event = event
        )
        state = transition.newState

        if (state is GestureState.Idle) {
            return state
        }
        // 첫 펌프(deadline 으로 감싸짐)는 SingleTouch 이탈 즉시 반환 — drag / pan / zoom 은
        // deadline 밖 둘째 펌프가 이어 처리한다(long-press deadline 이 drag 를 time-box 하지 않도록).
        if (stopWhenLeavingSingleTouch && state !is GestureState.SingleTouch) {
            return state
        }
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
 * @param transformOriginScreenXProvider graphicsLayer transformOrigin X pivot in screen pixels
 *   (Px = viewportWidth / 2) 의 fresh read lambda. 본 helper 안 firstHit + drag loop 의 두 호출
 *   site 에 lambda 자체가 cascading — [InputCoordinateResolver.contentPixelToPageLocalEMU] 가
 *   [TransformState.screenToContent] inverse pivot 에 직접 공급.
 * @param transformOriginScreenYProvider graphicsLayer transformOrigin Y pivot in screen pixels
 *   (Py = viewportHeight / 2) 의 fresh read lambda. 본 helper 안 firstHit + drag loop 의 두 호출
 *   site 에 lambda 자체가 cascading — [InputCoordinateResolver.contentPixelToPageLocalEMU] 가
 *   [TransformState.screenToContent] inverse pivot 에 직접 공급.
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
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float,
    dpi: Float
) {
    // 첫 down 시점에 이미 multi-touch 라면 (e.g., 2 finger 동시 down) 즉시 gesture 종료 —
    //   outer Box 의 multi-touch only path 위임 ( 산출 정합).
    val initialPressedCount = currentEvent.changes.count { it.pressed }
    if (initialPressedCount >= 2) {
        return
    }

    // first hit — content-pixel → page-local EMU 변환.
    //   outer Box pointerInput 좌표 = screen space (zoomed) → InputCoordinateResolver.contentPixelToPageLocalEMU
    //   의 본문 첫 줄 `transformStateProvider()` invoke 가 fresh TransformState 산출 +
    //   `transformOriginScreenXProvider()` / `transformOriginScreenYProvider()` invoke 가 fresh
    //   screen-px pivot (Px/Py) 산출 → screenToContent inverse 정확 적용 (closure stale capture 차단).
    val firstHit: PageLocalHit = inputCoordinateResolver.contentPixelToPageLocalEMU(
        document = document,
        contentX = firstDown.position.x,
        contentY = firstDown.position.y,
        dpi = dpi,
        transformStateProvider = transformStateProvider,
        transformOriginScreenXProvider = transformOriginScreenXProvider,
        transformOriginScreenYProvider = transformOriginScreenYProvider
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
            transformOriginScreenXProvider = transformOriginScreenXProvider,
            transformOriginScreenYProvider = transformOriginScreenYProvider,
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
            //   drag move 좌표 = screen space (zoomed) → 본문 첫 줄 `transformStateProvider()` /
            //   `transformOriginScreenXProvider()` / `transformOriginScreenYProvider()` invoke fresh
            //   read → screen-px pivot (Px/Py) 로 inverse transform 정확 적용 (gesture 진행 중 zoom
            //   anchor 변화 시점에도 closure stale capture 차단).
            val hit = inputCoordinateResolver.contentPixelToPageLocalEMU(
                document = document,
                contentX = change.position.x,
                contentY = change.position.y,
                dpi = dpi,
                transformStateProvider = transformStateProvider,
                transformOriginScreenXProvider = transformOriginScreenXProvider,
                transformOriginScreenYProvider = transformOriginScreenYProvider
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
 * @param transformOriginScreenXProvider graphicsLayer transformOrigin X pivot in screen pixels
 *   (Px = viewportWidth / 2) 의 fresh read lambda. 본 helper 안 drag loop 의 호출 site 에 lambda
 *   자체가 cascading — [InputCoordinateResolver.contentPixelToPageLocalEMU] 가
 *   [TransformState.screenToContent] inverse pivot 에 직접 공급.
 * @param transformOriginScreenYProvider graphicsLayer transformOrigin Y pivot in screen pixels
 *   (Py = viewportHeight / 2) 의 fresh read lambda. 본 helper 안 drag loop 의 호출 site 에 lambda
 *   자체가 cascading — [InputCoordinateResolver.contentPixelToPageLocalEMU] 가
 *   [TransformState.screenToContent] inverse pivot 에 직접 공급.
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
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float,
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
            //   drag move 좌표 = screen space (zoomed) → 본문 첫 줄 `transformStateProvider()` /
            //   `transformOriginScreenXProvider()` / `transformOriginScreenYProvider()` invoke fresh
            //   read → screen-px pivot (Px/Py) 로 inverse transform 정확 적용 (gesture 진행 중 zoom
            //   anchor 변화 시점에도 closure stale capture 차단).
            val hit = inputCoordinateResolver.contentPixelToPageLocalEMU(
                document = document,
                contentX = change.position.x,
                contentY = change.position.y,
                dpi = dpi,
                transformStateProvider = transformStateProvider,
                transformOriginScreenXProvider = transformOriginScreenXProvider,
                transformOriginScreenYProvider = transformOriginScreenYProvider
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
 * @param transformOriginScreenXProvider graphicsLayer transformOrigin X pivot in screen pixels
 *   (Px = viewportWidth / 2) 의 fresh read lambda. [dispatchTapAtContentPixel] 호출 site 로
 *   lambda 자체가 cascading — tap up 시점 [TransformState.screenToContent] inverse pivot 에 직접 공급.
 * @param transformOriginScreenYProvider graphicsLayer transformOrigin Y pivot in screen pixels
 *   (Py = viewportHeight / 2) 의 fresh read lambda. [dispatchTapAtContentPixel] 호출 site 로
 *   lambda 자체가 cascading — tap up 시점 [TransformState.screenToContent] inverse pivot 에 직접 공급.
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
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float,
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
                    transformOriginScreenXProvider = transformOriginScreenXProvider,
                    transformOriginScreenYProvider = transformOriginScreenYProvider,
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
 * @param transformOriginScreenXProvider graphicsLayer transformOrigin X pivot in screen pixels
 *   (Px = viewportWidth / 2) 의 fresh read lambda — [InputCoordinateResolver.contentPixelToPageLocalEMU]
 *   가 [TransformState.screenToContent] inverse pivot 에 직접 공급.
 * @param transformOriginScreenYProvider graphicsLayer transformOrigin Y pivot in screen pixels
 *   (Py = viewportHeight / 2) 의 fresh read lambda — [InputCoordinateResolver.contentPixelToPageLocalEMU]
 *   가 [TransformState.screenToContent] inverse pivot 에 직접 공급.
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
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float,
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
        transformOriginScreenXProvider = transformOriginScreenXProvider,
        transformOriginScreenYProvider = transformOriginScreenYProvider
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
 * @param transformOriginScreenXProvider graphicsLayer transformOrigin X pivot in screen pixels
 *   (Px = viewportWidth / 2) 의 fresh read lambda. 본 helper 안 firstHit + drag loop 의 두 호출
 *   site 에 lambda 자체가 cascading — [InputCoordinateResolver.contentPixelToPageLocalEMU] 가
 *   [TransformState.screenToContent] inverse pivot 에 직접 공급.
 * @param transformOriginScreenYProvider graphicsLayer transformOrigin Y pivot in screen pixels
 *   (Py = viewportHeight / 2) 의 fresh read lambda. 본 helper 안 firstHit + drag loop 의 두 호출
 *   site 에 lambda 자체가 cascading — [InputCoordinateResolver.contentPixelToPageLocalEMU] 가
 *   [TransformState.screenToContent] inverse pivot 에 직접 공급.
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
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float,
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
    //   outer Box pointerInput 좌표 = screen space (zoomed) → InputCoordinateResolver.contentPixelToPageLocalEMU
    //   의 본문 첫 줄 `transformStateProvider()` invoke 가 fresh TransformState 산출 +
    //   `transformOriginScreenXProvider()` / `transformOriginScreenYProvider()` invoke 가 fresh
    //   screen-px pivot (Px/Py) 산출 → screenToContent inverse 정확 적용 (closure stale capture 차단).
    val firstHit: PageLocalHit = inputCoordinateResolver.contentPixelToPageLocalEMU(
        document = document,
        contentX = firstDown.position.x,
        contentY = firstDown.position.y,
        dpi = dpi,
        transformStateProvider = transformStateProvider,
        transformOriginScreenXProvider = transformOriginScreenXProvider,
        transformOriginScreenYProvider = transformOriginScreenYProvider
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
            //   drag move 좌표 = screen space (zoomed) → 본문 첫 줄 `transformStateProvider()` /
            //   `transformOriginScreenXProvider()` / `transformOriginScreenYProvider()` invoke fresh
            //   read → screen-px pivot (Px/Py) 로 inverse transform 정확 적용 (gesture 진행 중 zoom
            //   anchor 변화 시점에도 closure stale capture 차단).
            val hit = inputCoordinateResolver.contentPixelToPageLocalEMU(
                document = document,
                contentX = change.position.x,
                contentY = change.position.y,
                dpi = dpi,
                transformStateProvider = transformStateProvider,
                transformOriginScreenXProvider = transformOriginScreenXProvider,
                transformOriginScreenYProvider = transformOriginScreenYProvider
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
 * 엔진이 산출한 [GestureAction] 리스트를 실행처로 라우팅하고 consume 을 적용한다.
 *
 * 엔진은 consume / dispatch / transformState 변이를 모르며(부작용 0), 본 어댑터가 각 액션을
 * application / domain 계층 명령으로 1:1 라우팅한다(dispatch SSoT — dispatcher 간접층 미재도입).
 *
 * # consume 정책
 *
 * - element 조작(`ElementGrab` / `ElementDragTo` / `ElementRelease`) + `TextTap` + `ViewportTransform`
 *   → consume(실효 입력 확정 — 단일 레이어가 흡수).
 * - `ViewportTransform` → cascade([TransformState.zoom] → [TransformState.pan] →
 *   [ViewportCalculator.constrainTransform]) 적용 + [onViewportTransform] 콜백 + consume. 1-finger pan
 *   (`factor=1f`)과 2-finger zoom + pan 이 모두 본 액션으로 합류한다(viewport 변형 단일 합류 지점).
 *   2-finger 프레임은 [event] 의 모든 change 를, 1-finger 는 [change] 를 consume 한다.
 * - `ElementCancel` → cancelTransform(원복). consume 0 — 직후 같은 프레임에서 합성되는
 *   `ViewportTransform` 이 입력을 consume 한다(2-finger 흡수).
 * - `Deselect` → deselectAll + `dispatchTapAtContentPixel`(해제 + 커서이동) → consume
 *   (`TextTap` 과 동일하게 실효 커서 배치를 확정).
 * - `ElementTap` / `ElementContextMenu` / `TextLongPress` / `None` → consume 0
 *   (선택 신호 / 종료 신호).
 *
 * # 좌표 비대칭 (진행 좌표 = raw px / grab base = EMU)
 *
 * `ElementDragTo.pos` 는 raw screen px 이며, EMU 변환은 본 함수가 실행 시점에 fresh read 한다
 * (`contentPixelToPageLocalEMU` — drag 중 외부 zoom 변경에도 정확). grab base 만 down 시점 1회 baking 한다.
 *
 * @param event 현재 프레임의 [PointerEvent] (2-finger `ViewportTransform` consume 시 모든 change 를
 *   consume 하는 source). down 주입 / long-press timeout 경로처럼 단일 프레임이 없을 때는 null —
 *   이 경우 `ViewportTransform` consume 은 [change] 단일로 처리한다. default null.
 */
private fun executeActions(
    actions: List<GestureAction>,
    change: PointerInputChange,
    ctx: GestureContext,
    document: Document,
    elementControllers: ElementControllerSet?,
    editorViewModel: EditorViewModel,
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float,
    dpi: Float,
    onTapDispatched: () -> Unit,
    onViewportTransform: (TransformState) -> Unit,
    viewportCalculator: ViewportCalculator?,
    viewportSizeProvider: () -> IntSize,
    session: ElementManipulationSession,
    event: PointerEvent? = null
) {
    for (action in actions) {
        when (action) {
            // ── Element grab / drag / release / cancel / tap / contextmenu ──────────
            is GestureAction.ElementGrab -> {
                if (elementControllers != null) {
                    executeElementGrab(action.hit, elementControllers, session)
                    change.consume()
                }
            }

            is GestureAction.ElementDragTo -> {
                executeElementDrag(
                    document = document,
                    pos = action.pos,
                    session = session,
                    inputCoordinateResolver = inputCoordinateResolver,
                    transformStateProvider = transformStateProvider,
                    transformOriginScreenXProvider = transformOriginScreenXProvider,
                    transformOriginScreenYProvider = transformOriginScreenYProvider,
                    dpi = dpi
                )
                change.consume()
            }

            is GestureAction.ElementRelease -> {
                session.activeController?.finishTransform()
                change.consume()
            }

            is GestureAction.ElementCancel -> {
                // 2-finger conflict 종료 — 원복. consume 0 — 같은 프레임 합성 ViewportTransform 이 consume.
                session.activeController?.cancelTransform()
            }

            is GestureAction.ElementTap -> {
                // 현 라이프사이클 보존 — select + beginTransform → finishTransform(dirty-guard
                // dispatch 0). 이동 0 이므로 dirty-guard 가 ReplaceOverlay 를 생략한다.
                if (elementControllers != null) {
                    executeElementGrab(action.hit, elementControllers, session)
                    session.activeController?.finishTransform()
                }
            }

            is GestureAction.ElementContextMenu -> {
                if (elementControllers != null) {
                    executeElementContextMenu(action.hit, elementControllers)
                }
            }

            is GestureAction.Deselect -> {
                // 해제 + 커서이동 — 빈 영역 탭 시 선택을 해제하고 동시에 그 위치로 텍스트 커서를
                // 이동한다. Deselect(GestureAction.kt) 는 좌표 미보유 data object 이므로 up 위치
                // (change.position, PointerUp 의 content-pixel) 를 좌표원으로 사용한다. 이 up-position
                // 은 엔진이 TextTap 에 baking 하는 event.pos 와 동일하므로 TextTap 경로와 좌표원 정합.
                // dispatchTapAtContentPixel 은 page 밖(hit==null) 시 dispatch 0 가드를 보유하므로
                // page 밖 Empty 는 자연히 커서이동 생략(해제만 수행).
                elementControllers?.deselectAll()
                dispatchTapAtContentPixel(
                    document = document,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = inputCoordinateResolver,
                    transformStateProvider = transformStateProvider,
                    transformOriginScreenXProvider = transformOriginScreenXProvider,
                    transformOriginScreenYProvider = transformOriginScreenYProvider,
                    dpi = dpi,
                    contentX = change.position.x,
                    contentY = change.position.y,
                    onTapDispatched = onTapDispatched
                )
                change.consume()
            }

            // ── Text ────────────────────────────────────────────────────────────────
            is GestureAction.TextTap -> {
                dispatchTapAtContentPixel(
                    document = document,
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = inputCoordinateResolver,
                    transformStateProvider = transformStateProvider,
                    transformOriginScreenXProvider = transformOriginScreenXProvider,
                    transformOriginScreenYProvider = transformOriginScreenYProvider,
                    dpi = dpi,
                    contentX = action.pos.x,
                    contentY = action.pos.y,
                    onTapDispatched = onTapDispatched
                )
                change.consume()
            }

            is GestureAction.TextLongPress -> {
                // 신호 자리 — 동작은 별도 Story (consume 0).
            }

            // ── Viewport — 단일 레이어 합류 (1-finger pan + 2-finger zoom + pan) ─────────
            is GestureAction.ViewportTransform -> {
                executeViewportTransform(
                    action = action,
                    change = change,
                    event = event,
                    document = document,
                    transformStateProvider = transformStateProvider,
                    onViewportTransform = onViewportTransform,
                    viewportCalculator = viewportCalculator,
                    viewportSizeProvider = viewportSizeProvider,
                    dpi = dpi
                )
            }

            // ── Stroke / Shape — 어댑터 pre-gate 가 전담(엔진 펌프 path 미도달, defensive) ──
            is GestureAction.StrokeStart,
            is GestureAction.StrokeMove,
            GestureAction.StrokeEnd,
            GestureAction.StrokeCancel,
            is GestureAction.ShapeDrawStart,
            is GestureAction.ShapeDrawMove,
            GestureAction.ShapeDrawEnd,
            GestureAction.ShapeDrawCancel -> {
                // 손글씨 / 도형은 어댑터 진입 pre-gate 가 별 path 로 라우팅하므로 엔진 펌프 path 에서는
                // 산출되지 않는다(Touch & !fingerAsPenEnabled 만 펌프 진입). defensive no-op.
                if (BuildConfig.DEBUG) {
                    Log.w(TAG, "executeActions: pre-gate 전담 액션이 엔진 펌프에서 산출됨 — $action")
                }
            }

            GestureAction.None -> {
                // no-op.
            }
        }
    }
}

/**
 * `ViewportTransform` 합성 액션의 [TransformState] cascade (순수 산식, Compose scope 비의존).
 *
 * 1-finger pan(`factor=1f`)과 2-finger pinch zoom + pan 이 모두 이 cascade 로 합류한다(viewport 변형
 * 단일 합류 지점):
 *
 * 1. [TransformState.zoom] — `factor` 배율을 `centroid` 를 pivot 으로 적용하되, viewport 중앙 screen
 *    pivot(`Px = viewportSize.width/2`, `Py = viewportSize.height/2`) 모델에 맞춰 화면 centroid 를
 *    중앙 기준 상대좌표(`centroid.x − Px`, `centroid.y − Py`)로 보정해 전달한다. [TransformState.zoom]
 *    본문은 origin-relative pivot 순수 계약(domain)이므로, 화면 centroid 가 zoom 전후 같은 screen 위치에
 *    고정되려면 이 중앙 보정이 양축에 필요하다(보정 없이 raw centroid 를 직접 쓰면 forward 의 `Px·(1−scale)`
 *    항이 보정되지 않아 모든 centroid 에서 일정 drift 발생).
 *    1-finger pan 은 `factor=1f` 이라 scale 불변(pivot 무영향) — pan 만 적용된다.
 * 2. [TransformState.pan] — `panDelta`(화면 px 증분)를 부호 반전(`-`)해 screen→content 변환과 함께
 *    적용. 부호 반전 = finger 이동 방향과 viewport 이동 방향 반대(finger 아래로 → content 위로).
 *    `scale` 은 zoom 갱신 후 값(`zoomed.scale`).
 * 3. [ViewportCalculator.constrainTransform] — scale clamp([TransformState.MIN_SCALE] ~
 *    [TransformState.MAX_SCALE]) + pan boundary clamp.
 *
 * `internal` 가시성 — Compose pointer scope 비의존 순수 산식이라 모듈 내 단위 테스트로 cascade 정합을 검증한다.
 *
 * @param dpi 매체 dpi (content↔EMU 변환 + [ViewportCalculator.constrainTransform] pan boundary clamp 정합 source).
 * @return cascade + constrain 적용 후의 [TransformState].
 */
internal fun viewportCascade(
    base: TransformState,
    action: GestureAction.ViewportTransform,
    document: Document,
    viewportSize: IntSize,
    viewportCalculator: ViewportCalculator,
    dpi: Float
): TransformState {
    // viewport 중앙 screen pivot 보정 — screen centroid 를 중앙(Px, Py) 기준 상대좌표로 변환해
    // origin-relative zoom 계약과 정합(화면 centroid 가 zoom 전후 같은 screen 위치에 고정).
    // (Px, Py) = ViewportPivot.center(viewportSize) (단일 SSoT).
    val pivotCenter = ViewportPivot.center(viewportSize)
    val zoomed = base.zoom(
        factor = action.factor,
        pivotX = action.centroid.x - pivotCenter.x,
        pivotY = action.centroid.y - pivotCenter.y
    )
    val panned = zoomed.pan(
        deltaScreenX = -action.panDelta.x,
        deltaScreenY = -action.panDelta.y,
        scale = zoomed.scale
    )
    return viewportCalculator.constrainTransform(
        document = document,
        transformState = panned,
        viewportSize = viewportSize,
        dpi = dpi
    )
}

/**
 * `ViewportTransform` 실행 — [viewportCascade] 결과를 호출자에게 전달하고 입력을 consume 한다.
 *
 * base [TransformState] 는 [transformStateProvider] 가 매 프레임 fresh read 한다(drag 진행 중 외부
 * 변경 정합). [viewportCalculator] 가 null 이면 cascade 를 적용하지 않고 consume 도 하지 않는다
 * (viewport 미배선 defensive guard). 마찬가지로 viewport pixel 크기가 아직 측정되지 않은
 * ([IntSize.Zero]) 첫 프레임도 cascade / consume 을 건너뛴다 — [ViewportCalculator.constrainTransform]
 * 이 측정 전이면 pan boundary clamp 를 건너뛰고 transform 을 그대로 반환하므로, 측정 전 입력을 흡수하면
 * unclamped pan 이 발생할 수 있다(outer Box 측정은 첫 composition 직후 완료되어 노출 창은 매우 좁다).
 * 적용 시 2-finger 프레임은 [event] 의 모든 change 를, 1-finger 는 [change] 를 consume 한다(단일 레이어 흡수).
 *
 * @param dpi 매체 dpi ([viewportCascade] 로 전파 — constrainTransform pan boundary clamp 정합 source).
 */
private fun executeViewportTransform(
    action: GestureAction.ViewportTransform,
    change: PointerInputChange,
    event: PointerEvent?,
    document: Document,
    transformStateProvider: () -> TransformState,
    onViewportTransform: (TransformState) -> Unit,
    viewportCalculator: ViewportCalculator?,
    viewportSizeProvider: () -> IntSize,
    dpi: Float
) {
    if (viewportCalculator == null) {
        if (BuildConfig.DEBUG) {
            Log.w(TAG, "ViewportTransform 미실행 — viewportCalculator 미배선")
        }
        return
    }

    val viewportSize = viewportSizeProvider()
    if (viewportSize == IntSize.Zero) {
        // viewport 미측정 첫 프레임 — clamp 불가 → unclamped pan 차단을 위해 cascade / consume 0.
        if (BuildConfig.DEBUG) {
            Log.w(TAG, "ViewportTransform 미실행 — viewportSize 미측정(IntSize.Zero)")
        }
        return
    }

    val constrained = viewportCascade(
        base = transformStateProvider(),
        action = action,
        document = document,
        viewportSize = viewportSize,
        viewportCalculator = viewportCalculator,
        dpi = dpi
    )
    onViewportTransform(constrained)

    // consume — 2-finger 프레임은 모든 change 를, 1-finger 는 단일 change 를 consume(단일 레이어 흡수).
    if (event != null && event.changes.count { it.pressed } >= 2) {
        event.changes.forEach { it.consume() }
    } else {
        change.consume()
    }
}

/**
 * `ElementGrab` 실행 — controller 획득 + (body grab 시) select 선행 +
 * [ElementTransformController.beginTransform] + drag-loop 가드([ElementManipulationSession]) 초기화.
 *
 * - **handle grab** ([HitTarget.Element.grabbedHandle] non-null): down 시점에 이미 선택된 element 의
 *   핸들이므로(resolveHit 의 selected 전제), 핸들 위치의 body resolve 가 다른 element 를 가리킬 수
 *   있다. 따라서 resolve 를 건너뛰고 `selectedId == hit.elementId` 인 controller 를 직접 사용한다
 *   (select 재실행 0 — 이미 선택됨).
 * - **body self re-grab** (grabbedHandle null & baked elementId 가 이미 선택된 element): self-hit 가
 *   page-agnostic 으로 산출한 재-grab 이므로 handle grab 과 동형으로 `selectedId == hit.elementId` 인
 *   controller 를 직접 매핑한다(두 번째 page-keyed resolve 의 owner≠band miss 면역, select 재실행 0).
 * - **body first-select** (grabbedHandle null & 미선택 element): [ElementControllerSet.resolve] 로
 *   controller 를 실행 시점에 획득(select 람다 조기 발화 차단)하고, miss 가 아니면
 *   [ElementControllerSet.Resolution.select] 로 선택 진입(반대 type deselect + VM 고유 select hook 경유).
 */
private fun executeElementGrab(
    hit: HitTarget.Element,
    elementControllers: ElementControllerSet,
    session: ElementManipulationSession
) {
    val grabBase = hit.grabBase
    val controller = resolveGrabController(hit, elementControllers)

    if (controller == null) {
        if (BuildConfig.DEBUG) {
            Log.w(TAG, "executeElementGrab: controller 미식별 — ${hit.elementId.raw}")
        }
        return
    }

    session.activeController = controller
    session.grabbedHandle = hit.grabbedHandle
    session.grabHit = PageLocalHit(grabBase.pageId, grabBase.point)
    session.previousHit = PageLocalHit(grabBase.pageId, grabBase.point)
    // grab 시점 1회 owner page baking — drag-loop frame-skip 비교 anchor (drift 하는 previousHit 대체).
    // self-hit 재-grab 은 grabBase.pageId = findOwnerPageId 산출 owner, first-select 은 page-keyed
    // resolve 성공 전제상 band=owner — 양 경로 모두 owner 를 가리킨다.
    session.grabOwnerPageId = grabBase.pageId
    controller.beginTransform()
    session.rotationCenter = controller.rotationCenter()
}

/**
 * `ElementGrab` 의 controller 획득 로직 — handle grab / body self re-grab 직접 매핑,
 * body first-select 은 [ElementControllerSet.resolve] 경유(select 선행).
 *
 * handle grab 과 body self re-grab(baked `elementId == selectedId`)은 이미 선택된 element 의 재-grab
 * 이므로 page-keyed resolve 를 건너뛰고 controller 를 직접 매핑한다 — self-hit(page-agnostic)이 산출한
 * grabBase 의 owner≠band miss 에 면역이고 select 재실행이 없다. 미선택 element 의 첫 body-tap 만
 * resolve 로 controller 를 얻고 [ElementControllerSet.Resolution.select] 로 선택 진입(반대 type
 * deselect + VM hook)을 선행한다. select 부작용은 first-select 분기에만 있고 직접 매핑 분기는 부작용 0.
 */
internal fun resolveGrabController(
    hit: HitTarget.Element,
    elementControllers: ElementControllerSet
): ElementTransformController<*>? {
    val selectedShapeId = elementControllers.shapeController.selectedId.value
    val selectedImageId = elementControllers.imageController.selectedId.value
    // handle grab / body self re-grab — baked elementId 가 이미 선택된 element 면 직접 매핑.
    if (hit.grabbedHandle != null || hit.elementId == selectedShapeId || hit.elementId == selectedImageId) {
        return when (hit.elementId) {
            selectedShapeId -> elementControllers.shapeController
            selectedImageId -> elementControllers.imageController
            else -> null
        }
    }
    // body first-select — 미선택 element 의 첫 body-tap: resolve 로 controller 획득 + select 선행.
    val grabBase = hit.grabBase
    val resolution = elementControllers.resolve(grabBase.pageId, grabBase.point)
    resolution?.select()
    return resolution?.controller
}

/**
 * `ElementContextMenu` 실행 — element 선택 선행 후 [ElementTransformController.requestContextMenu]
 * 신호 출력(메뉴 UI / 액션 dispatch 는 별도 영역).
 *
 * down 시점 baked [HitTarget.Element.elementId] 를 직접 사용해 선택 순서 의존을 제거한다 — 미선택
 * element 의 long-press 에도 contextmenu 가 발화한다. body hit 은 resolve 의 select 람다(반대 type
 * deselect + VM hook 경유)로 선택하고, handle hit 은 이미 선택된 element 이므로 재선택을 생략한다.
 * anchor 는 grab base 의 page-local EMU 다.
 */
private fun executeElementContextMenu(
    hit: HitTarget.Element,
    elementControllers: ElementControllerSet
) {
    val grabBase = hit.grabBase
    val controller: ElementTransformController<*>? = if (hit.grabbedHandle != null) {
        // handle hit — 이미 선택된 element 의 controller.
        when (hit.elementId) {
            elementControllers.shapeController.selectedId.value -> elementControllers.shapeController
            elementControllers.imageController.selectedId.value -> elementControllers.imageController
            else -> null
        }
    } else {
        // body hit — resolve 로 controller 획득 + select 선행.
        val resolution = elementControllers.resolve(grabBase.pageId, grabBase.point)
        resolution?.select()
        resolution?.controller
    }
    controller?.requestContextMenu(hit.elementId, grabBase.point)
    if (BuildConfig.DEBUG) {
        Log.d(TAG, "ElementContextMenu: ${hit.elementId.raw}")
    }
}

/**
 * `ElementDragTo` 실행 — raw screen px 를 실행 시점 fresh 변환한 뒤, 잡은 핸들에 따라
 * move / resize / rotate 산식을 [ElementTransformController] 에 위임한다.
 *
 * - **move** (body grab) — 직전 hit 대비 frame-증분(additive 누적 = total 동치).
 * - **resize** (corner / edge handle) — grab 시점 대비 누적 total-delta(증분 누적 drift 차단).
 * - **rotate** (rotation handle) — 회전 중심 기준 pointer 각도의 frame-증분.
 *
 * page 경계 frame skip — null(viewport 밖) 또는 grab 시점 baked owner page 와 불일치 시 산식 미적용
 * (page-local 좌표계 불일치 차분 방지). 비교 anchor 는 매 프레임 재할당으로 drift 하는 직전 hit 의
 * page 가 아니라 grab 시점 1회 baked 된 [ElementManipulationSession.grabOwnerPageId] 다.
 */
private fun executeElementDrag(
    document: Document,
    pos: Point2D,
    session: ElementManipulationSession,
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float,
    dpi: Float
) {
    val controller = session.activeController ?: return
    val previousHit = session.previousHit ?: return
    val grabHit = session.grabHit ?: return
    val grabOwnerPageId = session.grabOwnerPageId ?: return

    val curHit = inputCoordinateResolver.contentPixelToPageLocalEMU(
        document = document,
        contentX = pos.x,
        contentY = pos.y,
        dpi = dpi,
        transformStateProvider = transformStateProvider,
        transformOriginScreenXProvider = transformOriginScreenXProvider,
        transformOriginScreenYProvider = transformOriginScreenYProvider
    ) ?: return
    if (shouldFrameSkip(curHit.pageId, grabOwnerPageId)) {
        // page-local 좌표계 불일치 — frame skip (page 경계 넘는 차분 방지).
        return
    }

    val grabbedHandle = session.grabbedHandle
    when {
        grabbedHandle == HandlePosition.ROTATION -> {
            val rotationCenter = session.rotationCenter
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
                controller.rotate(deltaDeg)
            }
            session.previousHit = curHit
        }
        grabbedHandle != null -> {
            // 크기 조절 — grab 시점 대비 누적 total-delta (grab-base, 증분 누적 아님).
            val totalDeltaX = curHit.point.x - grabHit.point.x
            val totalDeltaY = curHit.point.y - grabHit.point.y
            controller.resize(grabbedHandle, totalDeltaX, totalDeltaY)
            session.previousHit = curHit
        }
        else -> {
            // 이동 — frame-증분 (직전 hit 대비, additive 누적).
            val frameDeltaX = curHit.point.x - previousHit.point.x
            val frameDeltaY = curHit.point.y - previousHit.point.y
            controller.move(frameDeltaX, frameDeltaY)
            session.previousHit = curHit
        }
    }
}

/**
 * drag-loop page 경계 frame-skip 판정 — 현 프레임 page 가 grab 시점 baked owner page 와 다르면 skip.
 *
 * 비교 anchor 가 매 프레임 `previousHit = curHit` 재할당으로 drift 하는 직전 hit 의 page 가 아니라
 * grab 시점 1회 baked 된 owner page([ElementManipulationSession.grabOwnerPageId]) 라는 점이 핵심이다 —
 * owner=band 최빈 케이스에서 `curHit.pageId == grabOwnerPageId == band` 가 매 프레임 성립해 frame-skip 이
 * 발생하지 않으므로 본체 이동이 끊김 없이 추종한다.
 *
 * @param curPageId 현 프레임 변환 결과 page (band page).
 * @param grabOwnerPageId grab 시점 baked owner page.
 * @return 두 page 가 다르면 true(산식 미적용).
 */
internal fun shouldFrameSkip(curPageId: PageId, grabOwnerPageId: PageId): Boolean =
    curPageId != grabOwnerPageId

