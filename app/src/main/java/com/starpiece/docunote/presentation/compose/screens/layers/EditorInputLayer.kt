package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.HandwritingViewModel
import com.starpiece.docunote.application.viewmodel.ShapeViewModel
import com.starpiece.docunote.application.viewmodel.element.ElementControllerSet
import com.starpiece.docunote.application.viewmodel.element.ElementTransformController
import com.starpiece.docunote.application.viewmodel.element.ElementTransformMode
import com.starpiece.docunote.domain.common.input.PointerKind
import com.starpiece.docunote.domain.document.findPage
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.editor.FormulaTarget
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.LayoutBasis
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.SelectionEdge
import com.starpiece.docunote.domain.editor.TextSelectionUnit
import com.starpiece.docunote.domain.handwriting.model.EraserSize
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.compose.screens.model.ElementHandleMetrics
import com.starpiece.docunote.presentation.compose.screens.model.SelectionHandleAnchors
import com.starpiece.docunote.presentation.compose.screens.model.SelectionHandleMetrics
import com.starpiece.docunote.presentation.compose.screens.model.selectionHandleCircleCenter
import com.starpiece.docunote.presentation.compose.util.isSystemPointerCancel
import com.starpiece.docunote.presentation.gesture.DefaultGestureEngine
import com.starpiece.docunote.presentation.gesture.DrawingYieldWindow
import com.starpiece.docunote.presentation.gesture.FingerPenTouch
import com.starpiece.docunote.presentation.gesture.GestureAction
import com.starpiece.docunote.presentation.gesture.GestureContext
import com.starpiece.docunote.presentation.gesture.GestureEngine
import com.starpiece.docunote.presentation.gesture.GestureEvent
import com.starpiece.docunote.presentation.gesture.GestureState
import com.starpiece.docunote.presentation.gesture.GrabBase
import com.starpiece.docunote.presentation.gesture.HitTarget
import com.starpiece.docunote.presentation.gesture.PumpPhase
import com.starpiece.docunote.presentation.gesture.movedBeyondSlop
import com.starpiece.docunote.presentation.gesture.shouldExitPump
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.layout.ViewportPivot
import com.starpiece.docunote.presentation.layout.screenLengthToPageLocalEmu
import com.starpiece.docunote.presentation.logging.AndroidLogger
import com.starpiece.docunote.presentation.rendering.InputCoordinateResolver
import com.starpiece.docunote.presentation.rendering.PageLocalHit
import com.starpiece.docunote.presentation.rendering.ViewportCalculator
import com.starpiece.docunote.presentation.rendering.clampTo
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.atan2
import com.starpiece.docunote.application.viewmodel.element.LassoSelectionController
import com.starpiece.docunote.application.viewmodel.element.LassoKind
import com.starpiece.docunote.application.viewmodel.element.LassoPathState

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
 * # 진입 라우팅 (엔진 진입 전이가 경로를 정한다)
 *
 * gesture 의 첫 down 은 컨텍스트를 굳힌 뒤([GestureContext] — hit 는 배치 모드가 아닌 손가락 down 에서만 [resolveHit] 으로
 * 해상) 엔진 `Idle` + `PointerDown` 전이에 넣고, 엔진이 낸 상태로 경로를 고른다. 진입 판정(순서 · 조건)은 엔진
 * `DefaultGestureEngine.fromIdle` 하나가 내린다 — 어댑터는 판정하지 않고 상태별로 실행한다.
 *
 * - [GestureState.Handwriting] → [runStrokePath] — 지우개 입력(Eraser — 스타일러스 지우개 끝, 또는 접촉 시작에 측면 버튼을
 *   누른 스타일러스)이면 지우개 도구 설정([eraserTipConfig] — 입력 모드 · 펜 설정과 무관), 그 밖은 현재 펜 설정. 손가락(이 상태에
 *   오는 손가락은 손가락 펜 켬의 손가락뿐이다)이면 판정 추적기를 붙인다 — 잉크는 down 에서 바로 그리고, 시간 · 이동으로 tap ·
 *   long-press 가 나면 그리던 것을 거두고([DrawPathEnd.Tap] · [DrawPathEnd.LongPress]) 같은 gesture 를 엔진의 의도 미확정
 *   대기([GestureState.SingleTouch])에서 손 뗌 · 타임아웃으로 잇는다(판정 규칙은 [FingerPenTouch]). 지우개 끝 설정 · 판정
 *   추적기는 포인터 종류로 고르는 **실행 인자**이지 경로 판정이 아니다.
 * - [GestureState.ShapeDrawing] → [runShapePath].
 * - [GestureState.Lassoing] (올가미 모드의 스타일러스, 또는 현재 선택 밖에 내려온 손가락) → [runLassoPath] — 손가락이면 판정
 *   추적기를 붙인다(tap · 점 = 선택 해제, 정지 long-press = 붙여넣기 메뉴 요청).
 * - [GestureState.SingleTouch] · [GestureState.ImagePlacing] → 엔진 펌프(아래).
 * - [GestureState.Idle] (Mouse / Unknown) → 처리하지 않는다(소비하지 않음) — 포인터가 남아 있으면 잔여 대기.
 *
 * 첫 프레임에 이미 두 손가락(세는 Touch 포인터 2개 이상 — `PointerTally.kt` `countedTouchCount`)이면 진입 라우팅보다 먼저
 * 엔진 펌프로 간다. 그리기 path 는 진행 중 두 번째 손가락이 닿으면 — 손가락으로 그리는 중이면 시작 창([DrawingYieldWindow])
 * 안일 때만, 스타일러스 · 지우개 입력으로 그리는 중이면 손가락을 세지 않아 양보하지 않는다 — 그리기를 스스로 취소하지 않고 그
 * 프레임([DrawPathEnd.YieldToViewport])을 돌려준다 — 본문이 진입 판정이 낸 그리기 상태와 그 프레임으로 엔진 펌프를 열어, 엔진의
 * 2-finger 승격이 그리기 취소와 viewport 변형을 함께 낸다. 그리기 진행(이동 · 손 뗌 · 확정)은 그리기 path 가 소유하고 엔진은
 * 그리기 상태에서 승격 · 취소만 받는다. 그리기 path 가 시작 게이트 미통과 · hit miss 로 일찍 끝났거나 Mouse / Unknown 포인터를
 * 무시했는데 이 gesture 의 포인터가 남아 있으면, 본문이 잔여 대기([GestureState.Lingering])로 엔진 펌프를 열어 두 번째 손가락을
 * viewport 조작으로 받는다(한 손가락 잔여 이동은 흡수 — 스타일러스 · 지우개 입력이 눌린 동안 닿은 손가락은 세지 않는다).
 *
 * 엔진이 의도를 판정하는 down([GestureState.SingleTouch] 로 들어가는 입력)은 **Touch & !fingerAsPenEnabled**, 손가락 펜 켬
 * Touch 의 직행 hit, 그리고 손가락 펜 판정이 tap · long-press 로 넘긴 gesture 뿐이다. 즉 element 조작(tap-select /
 * body-drag / handle-resize / handle-rotate / contextmenu / deselect)과 cursor 배치(tap) / long-press 단어 선택
 * (`TextLongPress` → [EditorCommand.SelectWordAt]) / 1-finger pan 판정만 엔진 펌프가 맡는다(손가락 펜 켬에서는 이동이 잉크라
 * 1-finger 이동을 pan 으로 판정하지 않는다 — long-press 가 아무것도 남기지 않은 뒤 손가락이 남아 있을 때의 잔여 이동만 엔진
 * 규칙대로 pan 이다). element 위에 Stylus 가 내려와도 엔진 진입 판정이 손글씨로 보내므로 element 조작은 Touch 전용이다.
 *
 * # 엔진 펌프 (Touch & !fingerAsPenEnabled · 손가락 펜 직행 · 판정 뒤 넘기기)
 *
 * `awaitFirstDown` → down 시점 1회 baking([GestureContext] 구성) → 진입 전이(`PointerDown`) 의 액션 실행 →
 * ([GestureState.SingleTouch] 진입 시) long-press 절대 deadline 경합(SingleTouch 잔류 구간 한정)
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
 *   consume 한다. 첫 프레임에 이미 두 손가락(세는 Touch 포인터 2개 이상)이면 진입 라우팅보다 먼저 그 프레임을 엔진
 *   [GestureState.Idle] 에 넣어 [GestureState.ZoomPan] 으로 승격시킨다(도형 도구 · 손가락-펜 · 배치 모드 무관).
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
 * 좌표 inverse transform 은 [InputCoordinateResolver.screenPixelToPageLocalEMU] 의 transformState /
 * transformOriginScreen pivot lambda cascading 으로 매 호출 fresh read 한다([pointerInput] key 미포함 —
 * key 에 추가하면 gesture 진행 중 awaitEachGesture coroutine 이 self-cancel 된다). [transformStateProvider] /
 * [viewportSizeProvider] 도 같은 이유로 lambda fresh read 만 사용하고 key 에 포함하지 않는다.
 * [documentProvider] 도 동일한 이유로 key 에 포함하지 않는다 — 대신 leaf 호출식(각 하위 함수의
 * `documentProvider()` invoke 위치)마다 fresh read 해 최신 [Document] 를 반영한다([pumpLoop] 등
 * long-running 펌프에 값으로 스냅샷을 넘기지 않는다).
 *
 * @param documentProvider 현재 [Document] 를 제공하는 lambda(target page 결정 + cumulative content
 *   좌표 변환의 source). backing 은 Compose State/StateFlow 역참조여야 한다(단순 `{ document }`
 *   lambda 래핑은 최초 composition 값을 캡처해 stale 재생산 — 금지). 호출측은 이 lambda 참조를 하위
 *   함수(hop)로 그대로 전달하고, 실제 역참조(`documentProvider()` 호출)는 leaf 인자 위치에서만
 *   수행한다 — 함수 본문에서 지역 변수로 고정해 재사용하지 않는다(지역 고정은 값을 그 프레임에
 *   동결해 drag 전체에서 최신 [Document] 를 반영하지 못하게 한다). **예외**: 끌기에 걸치지 않는 한 번의 텍스트
 *   조작(tap · element 해제 tap · long-press · 다중 tap)은 편집형 칸 확정 훅 [onSelectionChanging] 을 부르는 그 자리
 *   바로 앞 — 실행 갈래 첫머리, 손가락 펜 켬의 손가락은 잉크 경로 첫머리(그리기 경로의 판정이 tap · long-press 면 그 실행
 *   갈래가 이 문서를 쓴다) — 에서 문서를 한 번 잡아 화면 → 페이지 사상 · 페이지 밖 판정 · 명령의 해석 기준([LayoutBasis])에
 *   함께 쓴다 — 조작 하나의 해석을 사용자가 본 문서 하나로 하고, 칸 확정이 엔진 문서의 레이아웃을 바꿔도 누른 글자에
 *   커서 · 선택이 가게 한다. 다중 tap 은 새로 잡지 않고 사슬 첫 tap 이 잡은 문서([TapChain.basis])를 잇는다 — 첫 tap 이
 *   칸을 확정했으면 두 tap 사이에 화면이 확정 뒤 문서로 바뀌지만, 사용자가 겨눈 글자는 첫 tap 때 본 화면의 글자다.
 * @param inputMode 현재 [InputMode] — 엔진 진입 판정의 컨텍스트. [InputMode.ShapeDrawing] 모드의 down(지우개 입력 외)은
 *   진입 판정이 [runShapePath] 로 보내고, 그 외 모드의 Touch 입력이 엔진 펌프에 도달한다(손가락 펜 켬이면 직행 hit · 판정 뒤
 *   넘기기만).
 * @param fingerAsPenEnabled 손가락을 펜으로 사용하는 설정. `true` 면 Touch 도 진입 판정이 손글씨로 보내되, 텍스트 선택 핸들 ·
 *   선택된 element 위 down 은 엔진 경로로 가고, 그리기 경로의 판정이 tap · long-press 면 엔진에 넘긴다([FingerPenTouch]).
 * @param penConfig 현재 [PenConfig] (penType / color / baseWidth) — 손글씨 / 지우개 dispatch 의 source.
 *   [pointerInput] key 에 포함되어 변경 시 awaitEachGesture coroutine 이 재진입해 stale capture 를 차단한다.
 * @param eraserTipConfig 지우개 입력(스타일러스 지우개 끝 · 측면 버튼을 누른 스타일러스)의 지우개 설정(`penType` = ERASER
 *   — 지금 지우개를 고르면 적용될 크기 · 필압 반영). 지우개 입력은 [penConfig] · [inputMode] 와 무관하게 이 설정으로
 *   지운다(배치 모드는 예외 — 배치). [pointerInput] key 가 아니며 down 시점마다 최신값을 읽는다. 기본값이 없다 —
 *   배선 누락이 컴파일에서 드러나게 하기 위해서다.
 * @param rotationSnapEnabled 회전 스냅 설정(앱 바 더보기 메뉴의 켬 · 끔). 켬이면 회전 핸들 drag 의 결과 각도를 목표에
 *   붙이고, 그 프레임 포인터 이벤트에서 Shift 를 누르고 있으면 그 프레임만 붙이지 않는다([rotationSnapActive]).
 *   [pointerInput] key 가 아니며(바꿔도 진행 중 제스처를 다시 시작하지 않는다) 프레임마다 최신값을 읽는다. 기본값이 없다
 *   — 배선 누락이 컴파일에서 드러나게 하기 위해서다.
 * @param handwritingViewModel [HandwritingViewModel] 인스턴스 — [runStrokePath] / [runEraserPath] 의
 *   startLiveStroke / continueLiveStroke / endLiveStroke / cancelLiveStroke / eraseStrokeElementsAt /
 *   updateEraserCursor / clearEraserCursor / withdrawEraserCursor / endErasing 진입점.
 * @param editorViewModel [EditorViewModel] 인스턴스 — `TextTap` 의 [EditorCommand.MoveCursor] dispatch
 *   진입점, `TextLongPress` 의 [EditorCommand.SelectWordAt] dispatch 진입점, 잉크 스트로크 시작(손글씨 ·
 *   지우개 경로)·여백 tap 의 `EditorViewModel.collapseSelectionIfActive` 진입점.
 * @param inputCoordinateResolver [InputCoordinateResolver] 인스턴스 — screen-pixel → page-local EMU
 *   변환의 SSoT 단일 위치 ([resolveHit] / 각 path 가 위임).
 * @param transformStateProvider 현재 [TransformState] 를 제공하는 lambda. outer Box (graphicsLayer
 *   외부) 좌표가 screen space (zoomed) 이므로, [InputCoordinateResolver.screenPixelToPageLocalEMU] 가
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
 * @param transformOriginScreenXProvider 화면 변환 layer pivot X in screen pixels
 *   (Px = viewportWidth / 2) 의 fresh read lambda — [TransformState.screenToContent] inverse 에
 *   직접 공급. default `{ 0f }` (pivot top-left). [pointerInput] key 미포함.
 * @param transformOriginScreenYProvider 화면 변환 layer pivot Y in screen pixels
 *   (Py = viewportHeight / 2) 의 fresh read lambda — [TransformState.screenToContent] inverse 에
 *   직접 공급. default `{ 0f }` (pivot top-left). [pointerInput] key 미포함.
 * @param dpi content space pixel ↔ EMU 변환의 dpi (Editor 매체 — `DpiConstants.densityToDpi(LocalDensity.current.density)`).
 * @param tickClock 가장자리 자동 스크롤 tick 프레임의 시각 소스 — 정지 손가락의 tick 은 새 포인터
 *   이벤트가 없으므로 이 시계를 읽어 `Δt` 를 적분한다(renderer Spec §22 "Δt 적분"). 반환값은
 *   [PointerInputChange.uptimeMillis] 와 **같은 시각축**이어야 한다(축 계약은 [LocalUptimeClock]
 *   KDoc) — 호출자 EditorCanvas 는 [LocalUptimeClock] 의 현재값을 그대로 내려보낸다. 기본값이
 *   없는 이유: 배선 누락이 조용한 축 불일치(첫 tick Δt 임의값)로 남지 않고 컴파일에서 드러나게
 *   하기 위해서다.
 * @param onTapDispatched `TextTap` 의 [EditorCommand.MoveCursor] dispatch 직후 호출되는 callback
 *   (호출자가 세션 활성 · IME 표시 폴백 · buffer reset 수행 — focus 요청은 호스트의 세션 활성
 *   전이 결선이 맡는다). default `{}` (세션 활성화 0).
 * @param formulaAt 지점 아래 수식 질의 — (page, page-local 점, 해석 문서) 아래 글자가 수식이면 그 자리. 호출자 EditorCanvas 가
 *   [EditorViewModel.formulaAt] 을 넘긴다. default 는 언제나 null(수식 tap 분기 없음).
 * @param onFormulaTapped `TextTap` 의 지점 아래 글자가 수식이면 커서 배치 대신 호출되는 callback — 그 수식의 자리를 싣는다
 *   (호출자가 수식 편집 패널을 연다 — ADR-0290). 그 tap 은 커서를 옮기지 않고 세션을 켜지 않으며 tap 사슬을 남기지 않는다.
 *   default `{}`.
 * @param onSelectionChanging 문서 조작이 커서 · 텍스트 선택을 바꾸기 **직전** 호출되는 callback — 텍스트 tap ·
 *   element 해제 tap(`Deselect`) · long-press · 다중 tap 선택 · element 잡기 · tap · 컨텍스트 메뉴 · 잉크 획 시작이
 *   부른다(호출자가 focus 를 쥔 편집형 칸의 편집을 그 자리에서 확정 — 칸에 친 값은 편집을 시작할 때의 선택에
 *   적용된다). pan · 확대 · element 끌기 진행 · 선택 핸들 잡기 · 끌기는 부르지 않는다 — 편집형 칸이 focus 를 쥔 동안은
 *   문서 IME 세션이 꺼져 있어 핸들 끌기가 첫 진행 프레임에서 접히므로 선택을 바꾸지 못하고, 칸 편집이 그대로 이어진다.
 *   한 조작에서 여러 번 불려도 무해해야 한다. default `{}`.
 * @param onTextSelectionDispatching `TextLongPress` 의 [EditorCommand.SelectWordAt] dispatch **직전**
 *   호출되는 callback(호출자가 IME composing 확정 수행 — focus 요청·키보드 show/hide 는 하지 않는다).
 *   default `{}`.
 * @param onTextSelectionDispatched `TextLongPress` 의 [EditorCommand.SelectWordAt] dispatch **직후**
 *   호출되는 callback(호출자가 IME buffer reset 수행 — 다음 IME diff 가 stale `oldText` 를 기준으로
 *   산출되는 손상을 막는다). hit miss(`PageLocalHit` null, 방어적 guard — 실 경로에서는 도달하지
 *   않는다) 시에는 dispatch 자체가 없으므로 호출되지 않는다. default `{}`.
 * @param onTapOutsidePage 페이지 사각형 밖(문서 주축 범위 밖, 또는 주축으로는 페이지 안이나 교차축 회색) tap
 *   시 호출되는 callback(호출자가 IME 세션 비활성화 수행) — [onTapDispatched] 와 상호배타(같은 tap
 *   에서 둘 다 호출되지 않는다). 그리기·지우기 도구의 첫 down 이 페이지 사각형 밖이면(시작 게이트)
 *   그 down 도 아무 것도 시작하지 않고 이 callback 으로 통지된다 — 여백 tap 과 같은 처분. 올가미의 손가락은
 *   이 통지를 시작 창 동안 미루고, 창 안에 두 번째 손가락이 닿으면 부르지 않는다(확대 · 이동). default `{}`.
 * @param imeSessionActiveProvider 현재 IME 세션 활성 축의 fresh read lambda. `TextTap` /
 *   `Deselect` 의 [EditorCommand.MoveCursor] dispatch 가 이 값의 부정을 `resumesEditing` 에
 *   싣는다 — 세션이 없는 상태(false)의 tap 은 이동이 아니라 배치이므로 `resumesEditing` 이
 *   true 가 되어 서식 의도(pendingFormat)를 보존한다(참고: editor Spec §4.3.3.3). default `{ true }`
 *   = "이미 Active" = 통상 이동 — 호스트가 세션 축을 갖지 않으면 오늘과 동일하게 거동한다.
 * @param selectionHandleAnchorsProvider 현재 텍스트 선택 핸들의 시각 anchor·grab 오프셋
 *   기준점을 제공하는 fresh-read lambda(TextInput 한정 — 그 밖의 모드는 `null`). [resolveHit]
 *   의 핸들 hit 판정과 [beginSelectionDrag] 의 grab 오프셋 계산이 이 provider 를 공유한다.
 *   default `{ null }` = 핸들 판정 0(호출측 미배선).
 * @param onSelectionDragActiveChanged 선택 핸들 grab ~ release/취소 구간(long-press 유지
 *   드래그 포함) 진입·이탈을 알리는 콜백 — 호출자가 이 신호로 드래그 진행 프레임 동안 텍스트
 *   컨텍스트 메뉴를 숨긴다(editor Spec §24.4 8항). default `{}`.
 * @param shapeViewModel [ShapeViewModel] 인스턴스 — 도형 그리기 경로([runShapePath])의
 *   startDrawing / updateDrawing / commitShape / cancelDrawing 진입점. nullable + default null —
 *   인자 생략 시 컨텍스트의 `shapeAvailable` 이 false 라 진입 판정이 도형 그리기로 보내지 않는다(defensive guard).
 * @param placementActiveProvider 이미지 배치 모드 여부의 fresh read lambda — down 시점 1회 읽어
 *   [GestureContext.placementActive] 로 baking 한다. true 면 진입 판정이 지우개 입력 · 손글씨 · 무시 갈래보다 먼저 배치
 *   고스트 끌기([GestureState.ImagePlacing])를 연다(포인터 종류 무관 — 도형 도구 무장이 먼저다). default `{ false }` =
 *   배치 입력 0.
 * @param onPlacementGhost 배치 고스트 갱신 콜백 — (고스트 페이지, 그 페이지 기준 page-local 중심점).
 *   누르기가 페이지 사각형 안에서 시작한 gesture 에서만 호출된다(밖 누르기는 그 gesture 전체 무시).
 *   끌기 중 포인터가 문서 주축 범위 밖이면 가까운 끝 페이지와 그 페이지 기준 무절단 점(음수 좌표 등)을
 *   넘긴다. default 무동작.
 * @param onPlacementGhostClear 배치 고스트만 거두는 콜백(배치 모드 유지) — 두 번째 손가락 승격·입력
 *   취소·펌프 코루틴 취소 시. default `{}`.
 * @param onPlacementCommit 배치 확정 콜백 — 떼는 순간의 (고스트 페이지, 중심점). default 무동작.
 * @param elementControllers [ElementControllerSet] 인스턴스 — element 조작의 hit 위임(resolve) +
 *   선택 / 조작 라이프사이클 진입점. nullable + default null — 인자 생략 시 element 조작 0 (cursor 배치 /
 *   pan 만, defensive guard).
 * @param modifier Compose [Modifier]. default `Modifier` — 본 함수 내부의 [Modifier.fillMaxSize]
 *   가 그대로 적용되면 outer Box(viewport) 전체를 hit-test 한다 (호출자 EditorCanvas 는 별도
 *   치수 modifier 를 넘기지 않는다).
 *
 * @see GestureEngine
 * @see HandwritingViewModel
 * @see ShapeViewModel
 * @see EditorCommand.MoveCursor
 * @see EditorCommand.SelectWordAt
 * @see InputCoordinateResolver.screenPixelToPageLocalEMU
 * @see com.starpiece.docunote.presentation.compose.screens.EditorCanvas
 */
@Composable
fun EditorInputLayer(
    documentProvider: () -> Document,
    inputMode: InputMode,
    fingerAsPenEnabled: Boolean,
    penConfig: PenConfig,
    eraserTipConfig: PenConfig,
    rotationSnapEnabled: Boolean,
    handwritingViewModel: HandwritingViewModel,
    editorViewModel: EditorViewModel,
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginScreenXProvider: () -> Float = { 0f },
    transformOriginScreenYProvider: () -> Float = { 0f },
    dpi: Float,
    tickClock: () -> Long,
    onTapDispatched: () -> Unit = {},
    onTextSelectionDispatching: () -> Unit = {},
    onTextSelectionDispatched: () -> Unit = {},
    formulaAt: (PageId, PointEMU, LayoutBasis?) -> FormulaTarget? = { _, _, _ -> null },
    onFormulaTapped: (FormulaTarget) -> Unit = {},
    onSelectionChanging: () -> Unit = {},
    onViewportTransform: (TransformState) -> Unit = {},
    onTapOutsidePage: () -> Unit = {},
    imeSessionActiveProvider: () -> Boolean = { true },
    viewportCalculator: ViewportCalculator? = null,
    viewportSizeProvider: () -> IntSize = { IntSize.Zero },
    selectionHandleAnchorsProvider: () -> SelectionHandleAnchors? = { null },
    onSelectionDragActiveChanged: (Boolean) -> Unit = {},
    shapeViewModel: ShapeViewModel? = null,
    elementControllers: ElementControllerSet? = null,
    lassoController: LassoSelectionController? = null,
    lassoKindsProvider: () -> Set<LassoKind> = { LassoKind.entries.toSet() },
    onLassoLongPress: (PageId, PointEMU) -> Unit = { _, _ -> },
    placementActiveProvider: () -> Boolean = { false },
    onPlacementGhost: (PageId, PointEMU) -> Unit = { _, _ -> },
    onPlacementGhostClear: () -> Unit = {},
    onPlacementCommit: (PageId, PointEMU) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    // 순수 제스처 엔진 주입 — stateless 순수 함수이므로 remember 로만 보유(DI 불요, 인스턴스 공유 안전).
    val engine: GestureEngine = remember { DefaultGestureEngine() }
    // 지우개 끝 설정 — pointerInput key 가 아니다(바뀔 때 입력 코루틴을 다시 시작하지 않는다). down 시점에 최신값을 읽는다.
    val currentEraserTipConfig by rememberUpdatedState(eraserTipConfig)
    // 회전 스냅 설정 — pointerInput key 가 아니다. 회전 프레임마다 최신값을 읽는다.
    val currentRotationSnapEnabled by rememberUpdatedState(rotationSnapEnabled)

    Layout(
        modifier = modifier
            .fillMaxSize()
            // key 불변식 — transformState / transformOriginScreen pivot 은 fresh read lambda 로만 접근(key 미포함).
            // key 에 추가하면 gesture 진행 중 awaitEachGesture coroutine 이 self-cancel 된다.
            // 페이지 배열 축은 key 다 — 축이 바뀌면 산출점 인스턴스(inputCoordinateResolver · viewportCalculator)가
            //   바뀌므로 입력 세션을 새 인스턴스로 재시작한다(진행 중 제스처는 inputMode 변경과 같은 처분).
            .pointerInput(fingerAsPenEnabled, inputMode, penConfig, elementControllers, lassoController, inputCoordinateResolver.axis) {
                // touchSlop SSoT — PointerInputScope 가 노출하는 ViewConfiguration.
                val touchSlop = viewConfiguration.touchSlop
                val longPressTimeoutMillis = viewConfiguration.longPressTimeoutMillis
                // 선택 핸들 dp → px 1회 환산 — dp 단위 SSoT 는 SelectionHandleMetrics.
                val selectionHandleSizePx = SelectionHandleMetrics.HANDLE_SIZE_DP.dp.toPx()
                val selectionHandleHitRadiusPx = SelectionHandleMetrics.HIT_RADIUS_DP.dp.toPx()
                // element 핸들 hit 반경·회전 오프셋 dp → px 1회 환산 — dp 단위 SSoT 는 ElementHandleMetrics.
                val elementHandleHitRadiusPx = ElementHandleMetrics.HIT_RADIUS_DP.dp.toPx()
                val elementRotationHandleOffsetPx = ElementHandleMetrics.ROTATION_HANDLE_OFFSET_DP.dp.toPx()
                // 더블탭 escalation 거리 판정 dp → px 1회 환산.
                val doubleTapSlopPx = DOUBLE_TAP_SLOP_DP.dp.toPx()
                // 가장자리 자동 스크롤 밴드 폭 dp → px 1회 환산 — dp 단위 SSoT 는 TextSelectionEdgeScroll.
                val edgeBandPx = TextSelectionEdgeScroll.EDGE_BAND_DP.dp.toPx()
                // 가장자리 자동 스크롤 속도(dp/s → px/s) 환산의 density — PointerInputScope 는 Density.
                val edgeScrollDensity = density
                // 더블탭·트리플탭 escalation 의 탭 사슬 — pointerInput 스코프 생존(gesture 간
                //   공유), key 변경 시 이 코루틴 자체가 재시작되어 자동으로 리셋된다.
                var tapChain: TapChain? = null
                // 그리기 취소 실행처 — 그리기 경로가 두 번째 손가락에서 엔진에 넘긴 진행 상태에 엔진이 낸 StrokeCancel ·
                //   ShapeDrawCancel 을 실제 취소로 잇는다(지우개 커서 포함, 둘 다 멱등).
                val drawingCancel = DrawingCancelHooks(
                    onStrokeCancel = {
                        handwritingViewModel.cancelLiveStroke()
                        handwritingViewModel.clearEraserCursor()
                    },
                    onShapeCancel = { shapeViewModel?.cancelDrawing() },
                    onLassoCancel = { lassoController?.updateLassoPath(null) }
                )

                awaitEachGesture {
                    // 텍스트 선택 드래그(핸들 grab·long-press 유지) 실행 캐시 — gesture 당 1개.
                    // 어댑터는 GestureState.SelectionDragging 의 상태 타입만 판독하고, 잡은 끝은
                    // 액션의 hit.edge 와 이 세션에서 얻는다 — 본 세션이 grab 오프셋·외부 소거 관측
                    // 기준값·드래그 진행 신호 콜백의 원천이다(ElementManipulationSession 과 동형 역할).
                    val textSession = TextSelectionGestureSession(
                        anchorsProvider = selectionHandleAnchorsProvider,
                        onDragActiveChanged = onSelectionDragActiveChanged,
                        imeSessionActiveProvider = imeSessionActiveProvider,
                        tickClock = tickClock
                    )
                    // 이미지 배치 고스트 끌기 실행 캐시 — gesture 당 1개(시작 판정 결과 · 마지막 점).
                    val placementSession = PlacementGestureSession(
                        onGhost = onPlacementGhost,
                        onGhostClear = onPlacementGhostClear,
                        onCommit = onPlacementCommit
                    )
                    // element 조작 실행 상태 (drag-loop 가드 holder) — gesture 당 1개. 이 gesture 의 모든 펌프가 공유하고,
                    //   gesture 정리 구간이 진행 중 변형을 원복할 때 읽는다.
                    val elementSession = ElementManipulationSession()
                    // 첫 down — default Main pass.
                    val firstDown = awaitFirstDown(requireUnconsumed = false)
                    // gesture 정리 구간 — 정상 종료든 입력 코루틴 취소(pointerInput key 변경 · composition 이탈)든 이 gesture 의
                    //   진행 조작이 남지 않게 한다. 셋 다 비활성 세션에서는 무동작이라 정상 종료에서 돌아도 거동이 같다.
                    try {
                        // 이미지 배치 모드 — down 시점 1회 판독해 진입 판정 컨텍스트에 굳힌다(켜져 있으면 포인터 종류와 무관하게
                        //   배치 — 도형 도구 무장이 먼저다).
                        val placementActive = placementActiveProvider()
                        // grab 오프셋 기준점 — Timeout 유지 진입과 slop 초과 즉시 이동 진입이 같은
                        //   의미(down 위치)를 갖도록 gesture 당 1회 고정한다([beginSelectionDrag] 참조).
                        textSession.downPx = firstDown.position.toPointPx()
                        // 사슬을 즉시 소비한다(ADR-0116) — 의도 미확정 대기 · 배치를 거치지 않는 경로(첫 프레임 두 손가락 · 지우개
                        //   입력 · 도형 · 손글씨 · 무시한 포인터)는 tap 사슬이 자연 종료되는 지점(finishGesture)을 거치지 않으므로,
                        //   tapChain 을 그대로 두면 이 gesture 가 무엇이었든 다음 tap 이 stale chain 을 잇는다. 이 down
                        //   이 실제로 tapCount 판정에 쓰일지는 priorChain 을 nextTapCount 에 넘겨
                        //   판정한다 — 두 손가락·stroke·도형 등 tap 아닌 종결은 모두 사슬을 끊는다. 손가락 펜 판정이
                        //   tap · long-press 로 엔진에 넘긴 gesture 는 손글씨 경로 안에서도 엔진 경로와 같은 마무리
                        //   (finishGesture)로 사슬을 갱신한다.
                        val priorChain = tapChain
                        tapChain = null

                        // 펌프 실행 — 이 gesture 의 공통 인자를 묶는다. 첫 프레임 동시 두 손가락 · 그리기 경로 핸드오프 ·
                        //   long-press 첫 펌프 · 둘째 펌프 · 잔여 펌프가 모두 이 함수로 pumpLoop 를 돈다.
                        suspend fun AwaitPointerEventScope.runPump(
                            initial: GestureState,
                            ctx: GestureContext,
                            phase: PumpPhase = PumpPhase.SecondUnbounded,
                            firstEvent: PointerEvent? = null
                        ): GestureState = pumpLoop(
                            initial = initial,
                            engine = engine,
                            ctx = ctx,
                            documentProvider = documentProvider,
                            elementControllers = elementControllers,
                            editorViewModel = editorViewModel,
                            inputCoordinateResolver = inputCoordinateResolver,
                            transformStateProvider = transformStateProvider,
                            transformOriginScreenXProvider = transformOriginScreenXProvider,
                            transformOriginScreenYProvider = transformOriginScreenYProvider,
                            dpi = dpi,
                            onTapDispatched = onTapDispatched,
                            onTextSelectionDispatching = onTextSelectionDispatching,
                            onTextSelectionDispatched = onTextSelectionDispatched,
                            formulaAt = formulaAt,
                            onFormulaTapped = onFormulaTapped,
                            onSelectionChanging = onSelectionChanging,
                            onViewportTransform = onViewportTransform,
                            onTapOutsidePage = onTapOutsidePage,
                            imeSessionActiveProvider = imeSessionActiveProvider,
                            rotationSnapEnabledProvider = { currentRotationSnapEnabled },
                            viewportCalculator = viewportCalculator,
                            viewportSizeProvider = viewportSizeProvider,
                            edgeBandPx = edgeBandPx,
                            density = edgeScrollDensity,
                            session = elementSession,
                            textSession = textSession,
                            placementSession = placementSession,
                            phase = phase,
                            trackedId = firstDown.id,
                            firstEvent = firstEvent,
                            drawingCancel = drawingCancel,
                            lassoController = lassoController
                        )

                        // 잔여 펌프 — 조기 종결 뒤 이 gesture 의 포인터가 남아 있으면(눌린 Touch 포인터, 또는 Touch 가 아닌 추적
                        //   포인터가 눌려 있음) 잔여 대기([GestureState.Lingering])로 펌프를 이어, 두 번째 손가락(세는 Touch)을 viewport 조작으로
                        //   받고 [panEligible] 이면 한 손가락 잔여 이동도 pan 으로 잇는다. 남은 포인터가 없으면 열지 않는다 — 빈
                        //   펌프는 다음 gesture 의 down 을 삼킨다.
                        suspend fun AwaitPointerEventScope.lingerIfPointersRemain(
                            anchor: PointPx,
                            panEligible: Boolean,
                            ctx: GestureContext
                        ) {
                            if (currentEvent.remainingPointerCount(firstDown.id) >= 1) {
                                runPump(GestureState.Lingering(anchor, panEligible), ctx)
                            }
                        }

                        // 첫 down 의 포인터 종류 — 측면 버튼을 누른 채 닿은 스타일러스는 지우개 입력(Eraser)이다.
                        val pointerKind = resolveInputPointerKind(firstDown.type, currentEvent.buttons)
                        // hit 없이 펌프를 여는 경로(첫 프레임 동시 두 손가락 · 그리기 경로 핸드오프 · 그리기 경로와 무시한
                        //   포인터 뒤의 잔여 펌프)의 컨텍스트.
                        val bareCtx = GestureContext(
                            inputMode = inputMode,
                            fingerAsPenEnabled = fingerAsPenEnabled,
                            shapeAvailable = shapeViewModel != null,
                            hitTarget = HitTarget.Empty,
                            touchSlop = touchSlop,
                            placementActive = placementActive
                        )

                        // ── (1) 첫 프레임 동시 두 손가락 — 진입 라우팅보다 먼저(도형 도구 · 손가락-펜 · 배치 모드 무관) ──
                        // 세는 Touch 포인터(`PointerTally.kt` `countedTouchCount`)가 이미 둘 이상이면 이 down 프레임을
                        //   엔진 Idle 에 MultiFingerMove 로 넣는다 — 엔진이 ZoomPan 으로 승격하고 viewport 변형을 낸다. 획 · 도형 · element 의 첫 프레임 부작용이 없다.
                        if (currentEvent.countedTouchCount(firstDown.id) >= 2) {
                            runPump(GestureState.Idle, bareCtx, firstEvent = currentEvent)
                            return@awaitEachGesture
                        }

                        val downPos = firstDown.position.toPointPx()

                        // 첫 down 을 change 로 삼는 액션 실행 — 진입 전이(의도 미확정 대기 · 배치)와 long-press 발화(타임아웃 · 유지 arm
                        //   미성립의 취소)가 함께 쓴다. 펌프 프레임의 실행은 [pumpLoop] 가 그 프레임의 change 로 한다.
                        fun executeOnFirstDown(actions: List<GestureAction>, ctx: GestureContext) {
                            executeActions(
                                actions = actions,
                                change = firstDown,
                                ctx = ctx,
                                documentProvider = documentProvider,
                                elementControllers = elementControllers,
                                editorViewModel = editorViewModel,
                                inputCoordinateResolver = inputCoordinateResolver,
                                transformStateProvider = transformStateProvider,
                                transformOriginScreenXProvider = transformOriginScreenXProvider,
                                transformOriginScreenYProvider = transformOriginScreenYProvider,
                                dpi = dpi,
                                onTapDispatched = onTapDispatched,
                                onTextSelectionDispatching = onTextSelectionDispatching,
                                onTextSelectionDispatched = onTextSelectionDispatched,
                                formulaAt = formulaAt,
                                onFormulaTapped = onFormulaTapped,
                                onSelectionChanging = onSelectionChanging,
                                onViewportTransform = onViewportTransform,
                                onTapOutsidePage = onTapOutsidePage,
                                imeSessionActiveProvider = imeSessionActiveProvider,
                                rotationSnapEnabled = currentRotationSnapEnabled,
                                viewportCalculator = viewportCalculator,
                                viewportSizeProvider = viewportSizeProvider,
                                edgeBandPx = edgeBandPx,
                                density = edgeScrollDensity,
                                session = elementSession,
                                textSession = textSession,
                                placementSession = placementSession,
                                drawingCancel = drawingCancel,
                                trackedId = firstDown.id,
                                lassoController = lassoController
                            )
                        }

                        // long-press 발화 — 의도 미확정 대기([current])에 타임아웃을 넣고 액션을 실행한 뒤의 상태와, long-press 유지
                        //   arm 이 성립하지 않아 Cancel 로 내렸는지를 돌려준다. 엔진 경로의 deadline 경과와 손가락 펜 판정의 long-press 가
                        //   함께 쓴다.
                        //
                        //   손을 떼지 않고 이어지는 드래그 게이트 — long-press 유지 드래그로 Timeout 이 SelectionDragging 을 낼 수
                        //   있다(Text/TextWithElementSelected 공통). `beginSelectionDrag` 가 실제로 성립(dragActive=true)했을 때만
                        //   arm 이 이어지고, 미성립(`WordSelected` 아님 · anchor provider null)은 어댑터가 `GestureEvent.Cancel` 을
                        //   주입해 엔진을 Idle 로 내린다(엔진 상태를 직접 override 하지 않는다 — 상태 writer 는 이벤트 주입뿐이다).
                        //   그 취소 전이의 액션(`SelectionDragEnd`)도 실행한다 — 드래그가 성립하지 않았으므로 `endSelectionDrag` 는
                        //   무동작이지만, 엔진이 낸 액션을 버리지 않는다.
                        fun fireLongPress(current: GestureState.SingleTouch, ctx: GestureContext): Pair<GestureState, Boolean> {
                            val timeoutTransition = engine.process(current, GestureEvent.Timeout, ctx)
                            executeOnFirstDown(timeoutTransition.actions, ctx)
                            val afterTimeout = timeoutTransition.newState
                            return if (afterTimeout is GestureState.SelectionDragging && !textSession.dragActive) {
                                val cancelTransition = engine.process(afterTimeout, GestureEvent.Cancel, ctx)
                                executeOnFirstDown(cancelTransition.actions, ctx)
                                cancelTransition.newState to true
                            } else {
                                afterTimeout to false
                            }
                        }

                        // gesture 마무리 — [state] 가 Idle 이면 tap 사슬을 갱신하고(arm 이 Cancel 로 내렸는데 손가락이 남아 있으면
                        //   [anchor] 기준 잔여 대기 — long-press 가 아무것도 남기지 않았으므로 잔여 이동은 pan, 두 번째 손가락은 pinch),
                        //   아니면 drag / 종료 펌프로 이어 Idle 까지 진행한다.
                        //
                        //   drag / 종료 펌프(long-press 경합을 벗어난 후) — [GestureState.ZoomPan] 도 본 단일 레이어가 직접 흡수하므로
                        //   (viewport 단일 합류) 펌프를 계속한다 — 종료는 펌프 안에서 [GestureState.Idle] 도달 시. 코루틴 취소 정리는
                        //   gesture 정리 구간(본문 끝 finally)이 맡는다. 둘째 펌프가 손 뗌 없이 Idle 로 끝났는데(선택 드래그 외부 소거)
                        //   손가락이 남아 있으면 잔여 펌프 — 남은 한 손가락 이동은 흡수하고 두 번째 손가락은 pinch 로 잇는다.
                        //
                        //   더블탭·트리플탭 escalation — 이 gesture 가 tap 으로 끝났으면(tapNote non-null) 사슬을 잇고, 아니면
                        //   (long-press 유지 arm 이 Cancel 로 정리된 경우 · drag/pan/zoom/handle grab 등 tap 아닌 종결) 사슬을
                        //   끊는다(드래그 뒤 다음 tap 은 항상 새 사슬).
                        suspend fun AwaitPointerEventScope.finishGesture(
                            state: GestureState,
                            ctx: GestureContext,
                            armCancelled: Boolean,
                            anchor: PointPx
                        ) {
                            if (state is GestureState.Idle) {
                                tapChain = textSession.tapNote?.let {
                                    TapChain(ctx.tapCount, it.uptimeMillis, it.pos, it.basis)
                                }
                                if (armCancelled) {
                                    lingerIfPointersRemain(anchor, panEligible = true, ctx = ctx)
                                }
                                return
                            }
                            runPump(initial = state, ctx = ctx)
                            lingerIfPointersRemain(
                                currentEvent.trackedChange(firstDown.id).position.toPointPx(),
                                panEligible = false,
                                ctx = ctx
                            )
                            tapChain = textSession.tapNote?.let {
                                TapChain(ctx.tapCount, it.uptimeMillis, it.pos, it.basis)
                            }
                        }

                        // ── (2) 그리기 경로의 마무리 ─────────────────────────────────────────────
                        // 그리기 경로가 두 번째 손가락으로 끝나면([DrawPathEnd.YieldToViewport]) 진입 판정이 낸 그리기 상태([seed])와 그
                        //   프레임을 엔진에 넘겨 같은 gesture 를 viewport 조작으로 잇는다 — 엔진이 그리기 취소 액션과 ViewportTransform 을
                        //   낸다. 손가락 펜 판정이 tap · long-press 로 났으면([DrawPathEnd.Tap] · [DrawPathEnd.LongPress]) 그리던 것은
                        //   그리기 경로가 이미 거뒀다 — 같은 gesture 를 엔진의 의도 미확정 대기에서 손 뗌 프레임 · 타임아웃으로 이어
                        //   손가락 규칙이 결과를 낸다([fingerCtx] — down 에서 해상한 hit · 다중 tap 횟수). 일찍 끝났는데(시작 게이트
                        //   미통과 · hit miss) 손가락이 남아 있으면 잔여 펌프로 잇는다.
                        suspend fun AwaitPointerEventScope.continueAfterDrawing(
                            end: DrawPathEnd,
                            seed: GestureState,
                            fingerCtx: GestureContext? = null
                        ) {
                            when (end) {
                                is DrawPathEnd.YieldToViewport -> runPump(seed, bareCtx, firstEvent = end.event)
                                is DrawPathEnd.Tap -> {
                                    val ctx = checkNotNull(fingerCtx) { "손가락 펜 판정 없이 tap 으로 끝난 그리기 경로" }
                                    val singleTouch = GestureState.SingleTouch(downPos)
                                    val after = runPump(singleTouch, ctx, firstEvent = end.event)
                                    finishGesture(after, ctx, armCancelled = false, anchor = downPos)
                                }
                                DrawPathEnd.LongPress -> {
                                    val ctx = checkNotNull(fingerCtx) { "손가락 펜 판정 없이 long-press 로 끝난 그리기 경로" }
                                    val singleTouch = GestureState.SingleTouch(downPos)
                                    val (after, armCancelled) = fireLongPress(singleTouch, ctx)
                                    finishGesture(after, ctx, armCancelled, anchor = downPos)
                                }
                                DrawPathEnd.Finished ->
                                    lingerIfPointersRemain(downPos, panEligible = false, ctx = bareCtx)
                            }
                        }

                        // 잉크 경로 — 선택을 접고(잉크 스트로크 시작) [inkConfig] 로 손글씨 path 를 돈다. [inkConfig] 의 펜 종류가
                        //   지우개면 지우개 path 다. [fingerCtx] 가 있으면(손가락 펜 켬의 손가락) 그리기 경로가 tap · long-press ·
                        //   잉크 · 점을 판정하고, tap · long-press 면 이 컨텍스트로 엔진에 넘긴다.
                        suspend fun AwaitPointerEventScope.runInk(
                            inkConfig: PenConfig,
                            seed: GestureState,
                            fingerCtx: GestureContext?
                        ) {
                            if (BuildConfig.DEBUG) {
                                AndroidLogger.debug(
                                    TAG,
                                    "selLifecycle trigger=stroke inputMode=${inputMode.displayName()} pointerKind=$pointerKind " +
                                        "sideButton=${pointerKind == PointerKind.Eraser && firstDown.type == PointerType.Stylus} " +
                                        "penType=${inkConfig.penType} collapsedBefore=${editorViewModel.selection.value.isCollapsed}"
                                )
                            }
                            // 확정 훅 앞에서 화면에 그려진 문서를 잡는다 — 손가락 펜 켬의 손가락은 판정(tap · long-press)이 훅 뒤
                            //   프레임에 나므로, 그때 실행 갈래가 이 문서로 누른 위치를 해석한다(documentProvider KDoc 예외)
                            textSession.inkStartBasis = documentProvider()
                            // 획 시작이 선택을 접기 전에 편집형 칸의 편집을 그 선택에 확정한다
                            onSelectionChanging()
                            editorViewModel.collapseSelectionIfActive()
                            firstDown.consume()
                            val end = runStrokePath(
                                firstDown = firstDown,
                                documentProvider = documentProvider,
                                penConfig = inkConfig,
                                handwritingViewModel = handwritingViewModel,
                                inputCoordinateResolver = inputCoordinateResolver,
                                transformStateProvider = transformStateProvider,
                                transformOriginScreenXProvider = transformOriginScreenXProvider,
                                transformOriginScreenYProvider = transformOriginScreenYProvider,
                                dpi = dpi,
                                touchSlop = touchSlop,
                                onTapOutsidePage = onTapOutsidePage,
                                fingerPenJudge = fingerCtx?.let {
                                    FingerPenJudge(firstDown, touchSlop, longPressTimeoutMillis)
                                }
                            )
                            continueAfterDrawing(end, seed, fingerCtx)
                        }

                        // ── (3) down 시점 1회 baking — GestureContext 구성 (select 부작용 0) ──────
                        //   hit 는 배치 모드가 아닌 손가락 down 에서만 해상한다 — 엔진 진입 판정이 hit 를 읽는 곳은 손가락 펜 손가락의
                        //   직행 판정과 의도 미확정 대기의 손가락 규칙뿐이다. 스타일러스 · 지우개 입력 · 마우스와 배치 모드의 누르기는
                        //   element · 텍스트 hit 과 무관하다.
                        //   올가미 모드의 손가락은 현재 선택(묶음 경계 · 선택된 element)만 본다 — 그 밖은 올가미라 텍스트 · 첫 선택 hit 가
                        //   필요 없다([resolveLassoModeHit]).
                        val generalHit = {
                            resolveHit(
                                documentProvider = documentProvider,
                                downPosition = downPos,
                                elementControllers = elementControllers,
                                inputCoordinateResolver = inputCoordinateResolver,
                                transformStateProvider = transformStateProvider,
                                transformOriginScreenXProvider = transformOriginScreenXProvider,
                                transformOriginScreenYProvider = transformOriginScreenYProvider,
                                dpi = dpi,
                                elementHandleHitRadiusPx = elementHandleHitRadiusPx,
                                elementRotationHandleOffsetPx = elementRotationHandleOffsetPx,
                                anchorsProvider = selectionHandleAnchorsProvider,
                                selectionHandleSizePx = selectionHandleSizePx,
                                selectionHandleHitRadiusPx = selectionHandleHitRadiusPx
                            )
                        }
                        val hitTarget = if (placementActive || pointerKind != PointerKind.Touch) {
                            HitTarget.Empty
                        } else if (inputMode is InputMode.Lasso) {
                            resolveLassoModeHit(
                                lassoController = lassoController,
                                documentProvider = documentProvider,
                                downPosition = downPos,
                                inputCoordinateResolver = inputCoordinateResolver,
                                transformStateProvider = transformStateProvider,
                                transformOriginScreenXProvider = transformOriginScreenXProvider,
                                transformOriginScreenYProvider = transformOriginScreenYProvider,
                                dpi = dpi,
                                bundleHitRadiusPx = elementHandleHitRadiusPx,
                                generalHit = generalHit
                            ).also {
                                if (BuildConfig.DEBUG) {
                                    AndroidLogger.debug(TAG, "downHit lasso target=$it")
                                }
                            }
                        } else {
                            generalHit().also {
                                if (BuildConfig.DEBUG) {
                                    AndroidLogger.debug(TAG, "downHit target=$it")
                                }
                            }
                        }
                        // 더블탭·트리플탭 escalation — 이 down 이 직전 tap 사슬을 잇는지 1회 판정.
                        val tapCount = nextTapCount(
                            chain = priorChain,
                            downUptimeMillis = firstDown.uptimeMillis,
                            downPos = downPos,
                            minIntervalMillis = viewConfiguration.doubleTapMinTimeMillis,
                            maxIntervalMillis = viewConfiguration.doubleTapTimeoutMillis,
                            slopPx = doubleTapSlopPx
                        )
                        // 다중 tap 은 사슬 첫 tap 이 해석한 문서로 위치를 해석한다(사슬을 잇지 않은 down 은 null).
                        textSession.chainBasis = if (tapCount >= 2) priorChain?.basis else null
                        val ctx = GestureContext(
                            inputMode = inputMode,
                            fingerAsPenEnabled = fingerAsPenEnabled,
                            shapeAvailable = shapeViewModel != null,
                            hitTarget = hitTarget,
                            touchSlop = touchSlop,
                            tapCount = tapCount,
                            placementActive = placementActive,
                            // 자르기 세션 — 자르는 이미지의 long-press 가 메뉴 대신 의도 미확정 대기를 잇는다(down 시점 1회 baking).
                            cropSessionActive =
                                elementControllers?.imageController?.mode?.value == ElementTransformMode.CROPPING
                        )

                        // ── (4) 진입 라우팅 — 엔진의 진입 전이가 이 down 의 경로를 정한다 ─────────────
                        //   그리기 상태는 그리기 경로로, 의도 미확정 대기 · 배치는 엔진 펌프로, Idle(마우스 · Unknown)은 무시로 간다.
                        //   어댑터는 판정하지 않는다 — 포인터 종류는 실행 인자(지우개 끝 설정 · 손가락 판정 추적기)를 고를 때만 본다.
                        val entry = engine.process(
                            GestureState.Idle,
                            GestureEvent.PointerDown(pos = downPos, pointerKind = pointerKind),
                            ctx
                        )
                        when (val routed = entry.newState) {
                            GestureState.Handwriting -> {
                                // 실행 인자 선택(판정 아님) — 지우개 입력은 지우개 끝 설정(down 시점의 최신값)으로 지우고, 손가락(이
                                //   상태에 오는 손가락은 손가락 펜 켬의 손가락뿐이다)은 판정 추적기를 붙인다.
                                val inkConfig = if (pointerKind == PointerKind.Eraser) currentEraserTipConfig else penConfig
                                runInk(inkConfig, seed = routed, fingerCtx = ctx.takeIf { pointerKind == PointerKind.Touch })
                            }

                            GestureState.ShapeDrawing -> {
                                firstDown.consume()
                                val end = runShapePath(
                                    firstDown = firstDown,
                                    documentProvider = documentProvider,
                                    shapeViewModel = checkNotNull(shapeViewModel) { "도형 ViewModel 없이 도형 그리기로 진입" },
                                    inputCoordinateResolver = inputCoordinateResolver,
                                    transformStateProvider = transformStateProvider,
                                    transformOriginScreenXProvider = transformOriginScreenXProvider,
                                    transformOriginScreenYProvider = transformOriginScreenYProvider,
                                    dpi = dpi,
                                    touchSlop = touchSlop,
                                    onTapOutsidePage = onTapOutsidePage
                                )
                                continueAfterDrawing(end, seed = routed)
                            }

                            GestureState.Lassoing -> {
                                // 올가미 — 스타일러스, 또는 현재 선택 밖에 내려온 손가락. 손가락은 판정 추적기를 붙인다(tap · 점 = 선택
                                //   해제, 정지 long-press = 붙여넣기 메뉴 요청, 이동 = 올가미).
                                onSelectionChanging()
                                editorViewModel.collapseSelectionIfActive()
                                firstDown.consume()
                                val end = runLassoPath(
                                    firstDown = firstDown,
                                    documentProvider = documentProvider,
                                    lassoController = checkNotNull(lassoController) { "올가미 controller 없이 올가미로 진입" },
                                    lassoKindsProvider = lassoKindsProvider,
                                    inputCoordinateResolver = inputCoordinateResolver,
                                    transformStateProvider = transformStateProvider,
                                    transformOriginScreenXProvider = transformOriginScreenXProvider,
                                    transformOriginScreenYProvider = transformOriginScreenYProvider,
                                    dpi = dpi,
                                    touchSlop = touchSlop,
                                    onTapOutsidePage = onTapOutsidePage,
                                    fingerPenJudge = if (pointerKind == PointerKind.Touch) {
                                        FingerPenJudge(firstDown, touchSlop, longPressTimeoutMillis)
                                    } else {
                                        null
                                    },
                                    onLongPress = onLassoLongPress
                                )
                                continueAfterDrawing(end, seed = routed)
                            }

                            GestureState.Idle -> {
                                // 무시한 포인터(마우스 · Unknown) — 소비하지 않는다. 눌린 채 두 번째 손가락이 닿으면 viewport 조작으로
                                //   받는다(잔여 펌프).
                                if (BuildConfig.DEBUG) {
                                    AndroidLogger.debug(TAG, "skip — pointerKind=$pointerKind (무시, 처리기 없음)")
                                }
                                lingerIfPointersRemain(downPos, panEligible = false, ctx = bareCtx)
                            }

                            is GestureState.SingleTouch, GestureState.ImagePlacing -> {
                                executeOnFirstDown(entry.actions, ctx)

                                // ── (5) SingleTouch — long-press 절대 deadline 경합 (SingleTouch 잔류 구간 한정) ──
                                // gesture 시작 시 1회 건 절대 deadline — 정지 hold 중 sub-slop jitter 가 타이머를
                                // 재시작시키지 않도록 단일 withTimeoutOrNull 이 감싼다. 단, deadline 은 SingleTouch
                                // *잔류* 구간에만 적용한다(phase=FirstDeadlineBounded) — drag → pan / element
                                // 조작 / pinch zoom 으로 SingleTouch 를 이탈하면 첫 펌프가 즉시 반환하고, 후속 drag
                                // 펌프(step 6)는 deadline 밖에서 진행한다. 이로써 deadline 을 넘기는 drag / pan / zoom
                                // 이 강제 취소 + stale long-press 발화로 이어지지 않는다.
                                //
                                // 펌프 제어흐름은 어댑터에 있고 종료 술어만 순수 함수다([shouldExitPump]) — Compose
                                // `AwaitPointerEventScope.awaitPointerEvent` 호출이 `@RestrictsSuspension` 수신자에 묶여 androidx-free
                                // suspend 콜백 경계로 분리할 수 없다. 두 단계 펌프의 인계는 실 입력 계층 테스트가 잰다.
                                if (routed is GestureState.SingleTouch) {
                                    val resolvedState = withTimeoutOrNull(longPressTimeoutMillis) {
                                        runPump(
                                            initial = routed,
                                            ctx = ctx,
                                            phase = PumpPhase.FirstDeadlineBounded
                                        )
                                    }
                                    if (resolvedState == null) {
                                        // deadline 경과 = long-press. 첫 펌프가 SingleTouch 이탈 즉시 반환하므로,
                                        // null(타임아웃)은 펌프가 SingleTouch 에 머문 채 deadline 을 넘긴 경우로만 도달한다.
                                        val (afterLongPress, armCancelled) = fireLongPress(routed, ctx)
                                        finishGesture(afterLongPress, ctx, armCancelled, anchor = routed.downPos)
                                    } else {
                                        finishGesture(resolvedState, ctx, armCancelled = false, anchor = routed.downPos)
                                    }
                                } else {
                                    // ── (6) SingleTouch 를 거치지 않은 down(배치) — drag / 종료 펌프 ──────────
                                    finishGesture(routed, ctx, armCancelled = false, anchor = downPos)
                                }
                            }

                            is GestureState.Panning, GestureState.ZoomPan, GestureState.ElementManipulating,
                            GestureState.SelectionDragging, is GestureState.Lingering ->
                                error("엔진 진입 전이가 낼 수 없는 상태: $routed")
                        }
                    } finally {
                        // 선택 드래그 진행 신호를 내린다 — 텍스트 컨텍스트 메뉴 게이트가 닫힌 채 남지 않는다.
                        endSelectionDrag(textSession)
                        // 엔진은 코루틴 취소에서 PlacementCancel 을 내지 않는다 — 손가락 없는 배치 고스트를 거둔다.
                        if (placementSession.cancel()) {
                            placementSession.onGhostClear()
                        }
                        // 진행 중 element 변형(이동 · 크기 · 회전 · crop 핸들)을 끌기 전으로 되돌린다. 손을 떼어 확정했거나
                        //   이미 취소된 변형은 잡기 기준이 비어 있어 무동작이다.
                        elementSession.activeController?.cancelTransform()
                        // 진행 중 묶음 이동도 끌기 전으로 되돌린다(문서는 놓을 때만 바뀌므로 미리보기만 거둔다).
                        elementSession.bundle?.cancelMove()
                    }
                }
            }
    ) { _, constraints ->
        // 자체 자식 0 — placement 만 담당 (gesture 만 처리하는 invisible Layer).
        layout(constraints.maxWidth, constraints.maxHeight) { /* no children */ }
    }
}

/**
 * 이미지 배치 고스트 끌기의 점 — 고스트 페이지와 그 페이지 기준 page-local 중심점.
 *
 * [point] 는 페이지 밖일 수 있다(교차축 회색 · 문서 주축 범위 밖의 끌기 — 음수 포함). 페이지 안으로 붙이는
 * 것은 배치 산식(`ImagePlacement.place`)의 몫이다.
 *
 * @property pageId 고스트 페이지.
 * @property point [pageId] 기준 page-local EMU 중심점 (무절단).
 */
internal data class PlacementPoint(
    val pageId: PageId,
    val point: PointEMU
)

/**
 * 이미지 배치 고스트 끌기 실행 상태 holder — gesture 1회 수명의 어댑터-local 캐시.
 *
 * 순수 엔진은 배치 액션(`PlacementStart` / `PlacementMove` / `PlacementEnd` / `PlacementCancel`)만
 * 산출하고, 누르기가 페이지 안에서 시작했는지(활성)와 마지막 점은 이 holder 가 보유한다. 전이는 순수
 * 메서드이며 콜백 호출은 액션 실행부가 반환값을 보고 한다.
 *
 * - [start] — 시작 점이 있으면(페이지 안 누르기) 활성 + 그 점을 돌려준다. 없으면 비활성 — 이 gesture 의
 *   이후 이동·종료는 아무것도 내지 않는다(밖에서 눌러 안으로 끌어 들어와도 고스트를 만들지 않는다).
 * - [move] — 활성이고 점이 있으면 마지막 점을 갱신하고 돌려준다. 점이 없으면(빈 문서 · owner 미발견)
 *   그 프레임을 건너뛴다(마지막 점 유지).
 * - [end] — 활성이면 비활성으로 바꾸고 마지막 점(확정 인자)을 돌려준다.
 * - [cancel] — 활성이었는지를 돌려주고 비활성으로 바꾼다(호출자가 true 일 때 고스트를 거둔다).
 *
 * @property onGhost 고스트 갱신 콜백 (호출자 제공 — 액션 실행부가 부른다).
 * @property onGhostClear 고스트만 거두는 콜백.
 * @property onCommit 배치 확정 콜백.
 */
internal class PlacementGestureSession(
    val onGhost: (PageId, PointEMU) -> Unit = { _, _ -> },
    val onGhostClear: () -> Unit = {},
    val onCommit: (PageId, PointEMU) -> Unit = { _, _ -> }
) {
    /** 누르기가 페이지 안에서 시작해 아직 끝나지 않았는지. */
    var active: Boolean = false
        private set

    /** 마지막 고스트 점 (비활성이면 의미 없음). */
    var last: PlacementPoint? = null
        private set

    fun start(point: PlacementPoint?): PlacementPoint? {
        active = point != null
        last = point
        return point
    }

    fun move(point: PlacementPoint?): PlacementPoint? {
        if (!active || point == null) return null
        last = point
        return point
    }

    fun end(): PlacementPoint? {
        if (!active) return null
        active = false
        return last
    }

    fun cancel(): Boolean {
        val wasActive = active
        active = false
        return wasActive
    }
}

/**
 * 그리기 경로([runStrokePath] · [runEraserPath] · [runShapePath] · [runLassoPath])가 끝난 사유.
 *
 * - [Finished] — 손 뗌 · 시스템 터치 취소 · 시작 게이트 미통과 · hit miss. 그리기 경로가 할 일을 마쳤다.
 * - [YieldToViewport] — 세는 Touch 포인터(`PointerTally.kt` `countedTouchCount`)가 2개 이상인 프레임 — 손가락으로
 *   그리는 중이면 시작 창([DrawingYieldWindow]) 안일 때만(올가미는 시작 게이트를 통과하지 못한 손가락의 처분 대기 중에도 —
 *   [awaitOutsideStartOrSettle]). 그리기 경로는 진행 중 그리기를 스스로 취소하지 않고
 *   아직 처리하지 않은 그 프레임([YieldToViewport.event])을 돌려준다. 호출자는 이 down 의 진입 판정이 낸 그리기 상태와
 *   이 프레임으로 엔진 펌프를 연다 — 엔진의 2-finger 승격이 `[StrokeCancel · ShapeDrawCancel · LassoCancel 가운데 하나,
 *   ViewportTransform]` 을 내고 같은 gesture 가 viewport 조작으로 이어진다.
 * - [Tap] · [LongPress] — 손가락 펜 켬의 손가락 판정([FingerPenTouch])이 tap · long-press 로 났다. 그리기 경로는 그리던
 *   획 · 지우개 커서를 거두고(놓음이 아니다 — [HandwritingViewModel.withdrawLiveStroke] ·
 *   [HandwritingViewModel.withdrawEraserCursor]) 미룬 지우기를 버린 뒤 돌려준다. 호출자는 같은 gesture 를 엔진의 의도 미확정
 *   대기([GestureState.SingleTouch])에서 손 뗌 · 타임아웃으로 이어 손가락 규칙(caret · 다중 tap · element 선택 / 단어 선택 ·
 *   메뉴)이 결과를 낸다.
 */
internal sealed interface DrawPathEnd {
    data object Finished : DrawPathEnd

    /**
     * @property event 두 번째 손가락이 처음 보인 프레임. 호출자의 펌프가 기다리지 않고 이 프레임부터 분류한다 — 엔진에 넘길
     *   진행 상태는 이 down 의 진입 판정이 낸 그리기 상태다(호출자가 갖고 있다).
     */
    data class YieldToViewport(val event: PointerEvent) : DrawPathEnd

    /**
     * @property event 손을 뗀 프레임 — 소비하지 않은 채 넘긴다(소비된 떨어짐은 펌프가 시스템 터치 취소로 분류한다). 호출자의 펌프가
     *   기다리지 않고 이 프레임을 손 뗌으로 분류한다.
     */
    data class Tap(val event: PointerEvent) : DrawPathEnd

    data object LongPress : DrawPathEnd
}

/**
 * 그리기 경로의 시작 창 latch — 손가락으로 그릴 때([applies]) 프레임마다 [DrawingYieldWindow.isOpen](올가미는
 * [DrawingYieldWindow.isOpenForLasso])을 누적 논리곱으로 붙들어, 한 번 닫히면 그 gesture 에서 다시 열리지 않게 한다. 추적 포인터가
 * Touch 가 아니면(스타일러스 · 지우개 입력 · 마우스 · Unknown) 열린 채다(스타일러스 · 지우개 입력은 두 손가락 판정이 손가락을 세지
 * 않고, 도형 경로의 마우스 · Unknown 은 두 손가락에서 시점과 무관하게 양보한다). 손가락 지우개의 지우기 지연은 이 창이 아니라 손가락
 * 판정([FingerPenJudge])이 끝낸다([runEraserPath]).
 *
 * @param firstDown 그리기를 시작한 첫 down — 경과 시간 · 이동의 기준이고, 그 포인터 종류가 [applies] 를 정한다
 * @param touchSlop touch slop(화면 px)
 * @param slopCloses slop 을 넘은 이동도 창을 닫는지 — 잉크를 남기는 경로는 `true`, 올가미는 `false`(시간만 — 잉크가 없어 그리던
 *   올가미를 거둬도 잃는 것이 없다)
 */
private class DrawingStartWindow(
    private val firstDown: PointerInputChange,
    private val touchSlop: Float,
    private val slopCloses: Boolean = true
) {
    /** 창을 적용하는지 — 추적 포인터(첫 down)가 손가락(Touch)일 때. 창 적용 판정은 이 술어 하나다. */
    val applies: Boolean = firstDown.type == PointerType.Touch

    private val downPos = firstDown.position.toPointPx()
    private var open = true
    private var ignoredLogged = false
    private var elapsedMillis = 0L
    private var movedPx = 0f

    /** [tracked](추적 포인터의 이 프레임 change)로 창을 갱신하고 열려 있는지 돌려준다. 두 손가락 판정보다 먼저 부른다. */
    fun observe(tracked: PointerInputChange): Boolean {
        val pos = tracked.position.toPointPx()
        elapsedMillis = tracked.uptimeMillis - firstDown.uptimeMillis
        movedPx = pos.distanceTo(downPos)
        if (applies) {
            open = open && if (slopCloses) {
                DrawingYieldWindow.isOpen(elapsedMillis, downPos, pos, touchSlop)
            } else {
                DrawingYieldWindow.isOpenForLasso(elapsedMillis)
            }
        }
        return open
    }

    /** 디버그 로그용 — 마지막 [observe] 프레임의 경과 시간 · 첫 down 위치 대비 거리. */
    fun describe(): String = "elapsed=$elapsedMillis moved=$movedPx"

    /** 창이 닫혀 두 번째 손가락을 무시한 첫 프레임에 한 번 로그를 남긴다. */
    fun noteIgnored(path: String) {
        if (!ignoredLogged) {
            ignoredLogged = true
            if (BuildConfig.DEBUG) {
                AndroidLogger.debug(TAG, "$path 2-finger ignored: start window closed ${describe()}")
            }
        }
    }
}

/**
 * 손가락 펜 켬의 손가락 판정 추적기 — 그리기 경로가 프레임마다 [observe] 로 첫 down 기준 경과 · 이동 누적 · 손 뗌을
 * [FingerPenTouch.classify] 에 넘겨, 판정이 [FingerPenTouch.Verdict.PENDING] 이 아니게 되면 그 결과를 붙든다(한 번 나면 끝).
 *
 * long-press 는 첫 down 기준 절대 deadline 이다 — 그리기 경로는 판정 대기 동안 [remainingMillis] 만큼만 다음 프레임을 기다리고,
 * 그 안에 프레임이 오지 않으면 [onDeadline] 으로 long-press 를 낸다. 남은 시간은 마지막으로 본 프레임의 경과로 줄어들 뿐
 * 다시 늘지 않아, 정지 hold 중 slop 이내 떨림이 deadline 을 재시작하지 않는다.
 *
 * @param firstDown 그리기를 시작한 첫 down — 경과 시간 · 이동의 기준
 * @param touchSlop touch slop(화면 px) — 이동 누적의 거리 한도([movedBeyondSlop])
 * @param longPressMillis 기기 long-press 시간(ms)
 */
private class FingerPenJudge(
    private val firstDown: PointerInputChange,
    private val touchSlop: Float,
    private val longPressMillis: Long
) {
    private val downPos = firstDown.position.toPointPx()
    private var moved = false
    private var elapsedMillis = 0L

    /** 지금까지의 판정 — 처음은 [FingerPenTouch.Verdict.PENDING]. */
    var verdict: FingerPenTouch.Verdict = FingerPenTouch.Verdict.PENDING
        private set

    /** 판정 대기 중인지. */
    val pending: Boolean get() = verdict == FingerPenTouch.Verdict.PENDING

    /** [tracked](추적 포인터의 이 프레임 change)로 판정을 갱신하고 돌려준다. 판정이 이미 났으면 그대로 돌려준다. */
    fun observe(tracked: PointerInputChange): FingerPenTouch.Verdict {
        if (!pending) return verdict
        elapsedMillis = tracked.uptimeMillis - firstDown.uptimeMillis
        moved = moved || movedBeyondSlop(tracked.position.toPointPx(), downPos, touchSlop)
        verdict = FingerPenTouch.classify(elapsedMillis, moved, tracked.changedToUp(), longPressMillis)
        return verdict
    }

    /** long-press deadline 까지 남은 시간(ms) — 마지막으로 본 프레임의 경과 기준, 0 이상. */
    fun remainingMillis(): Long = (longPressMillis - elapsedMillis).coerceAtLeast(0L)

    /** deadline 까지 프레임이 오지 않았다 — 정지 hold 의 long-press. */
    fun onDeadline(): FingerPenTouch.Verdict {
        verdict = FingerPenTouch.classify(longPressMillis, moved, released = false, longPressMillis = longPressMillis)
        return verdict
    }

    /** 디버그 로그용 — 판정 · 마지막 프레임의 경과 · 이동 누적. */
    fun describe(): String = "verdict=$verdict elapsed=$elapsedMillis moved=$moved"
}

/**
 * 엔진이 낸 그리기 취소 액션의 실행처 — `StrokeCancel` 은 [onStrokeCancel], `ShapeDrawCancel` 은 [onShapeCancel], `LassoCancel` 은
 * [onLassoCancel].
 *
 * 그리기 경로 핸드오프에서만 산출된다. 입력 계층이 입력 코루틴 수명에 하나 만들어 모든 펌프와 액션 실행에 넘긴다 —
 * 기본값이 없어 배선을 빠뜨린 호출부는 컴파일되지 않는다.
 *
 * @property onStrokeCancel 진행 획과 지우개 커서를 거둔다.
 * @property onShapeCancel 진행 도형을 거둔다.
 * @property onLassoCancel 진행 올가미 경로를 거둔다(아무것도 고르지 않는다).
 */
internal class DrawingCancelHooks(
    val onStrokeCancel: () -> Unit,
    val onShapeCancel: () -> Unit,
    val onLassoCancel: () -> Unit
)

/**
 * element 조작 실행 상태 holder — 어댑터-local drag-loop 가드.
 *
 * 순수 엔진은 grab 신호([GestureAction.ElementGrab] / [GestureAction.ElementDragTo] /
 * [GestureAction.ElementRelease] / [GestureAction.ElementCancel])만 산출하고, element 의 move /
 * resize / rotate 산식은 [ElementTransformController] 가 담당한다. 그 산식이 필요로 하는 실행 캐시
 * (활성 controller / grab base / 직전 hit / 회전 중심 / 잡은 핸들)를 본 holder 가 보유한다 — 어댑터는
 * [GestureState.ElementManipulating] 의 상태 타입만 판독하고, grab base 등 payload 는 본 holder 가
 * 원천이다.
 *
 * @property activeController 조작 라이프사이클을 구동할 controller (ElementGrab 시 resolve 로 획득).
 * @property grabbedHandle null = body grab(move), non-null = handle grab(resize / rotate).
 * @property grabHit grab 시점 content-global unzoomed EMU 좌표 (resize total-delta · crop · rotate sweep base).
 * @property previousHit 직전 프레임 content-global unzoomed EMU 좌표 (move frame-증분 base).
 * @property rotationCenter 회전 중심 content-global unzoomed EMU (handle-rotate 의 grab 이후 sweep 각도
 *   산출용, grab 시점 1회 캐시). owner pageId 기준으로 승격한다.
 * @property pointerBandPageId 직전 프레임 포인터가 놓였던 band(주축 누적으로 고른 page) — 이동
 *   중 페이지 전환을 "포인터 band 가 바뀌는 순간" 으로 판정하는 기준. grab 시점의 grab 지점 band 로
 *   seed 한다([reattributeOwnerToPointerBand]).
 * @property bundle 올가미 묶음을 끄는 중이면 그 controller(묶음 grab 이 seed) — 진행 · 놓기 · 취소 액션이 단일 element 대신 묶음으로
 *   간다. 단일 element 조작이면 null.
 */
internal class ElementManipulationSession {
    var activeController: ElementTransformController<*>? = null
    var grabbedHandle: HandlePosition? = null
    var grabHit: PointEMU? = null
    var previousHit: PointEMU? = null
    var rotationCenter: PointEMU? = null
    var pointerBandPageId: PageId? = null
    var bundle: LassoSelectionController? = null
}

/**
 * 텍스트 선택 드래그(핸들 grab · long-press 유지) 실행 상태 holder — 어댑터-local 실행 캐시.
 *
 * 순수 엔진은 arm([GestureState.SelectionDragging])·hit([HitTarget.SelectionHandle])·액션
 * (grab/dragTo/end)만 산출하고, grab 오프셋 계산·외부 소거 관측·가장자리 자동 스크롤 armed
 * 상태·드래그 진행 신호 콜백은 이 holder 가 보유한다 — 어댑터는 엔진 상태의 타입만 판독하고,
 * 잡은 끝·오프셋 등 payload 는 본 holder 가 원천이다([ElementManipulationSession] 과 동형 역할).
 *
 * @property anchorsProvider 현재 선택 핸들 anchor·grab 오프셋 기준점 provider(gesture 당
 *   고정 — [beginSelectionDrag] 가 grab 시점에 재질의한다).
 * @property onDragActiveChanged [dragActive] 전이를 알리는 콜백(호출자가 텍스트 컨텍스트
 *   메뉴 표출을 게이트한다).
 * @property imeSessionActiveProvider IME 세션 활성 축 provider(읽기 전용).
 * @property tickClock 가장자리 자동 스크롤 tick 프레임(합성 재주입 — 새 포인터 이벤트가 없다)의
 *   시각 소스. [PointerInputChange.uptimeMillis] 와 같은 시각축이어야 하며(축 계약은
 *   [LocalUptimeClock]), 실 이동 프레임의 `uptimeMillis` 와 함께 [lastEdgeStepUptimeMs] 한 타이머에
 *   적분된다 — 두 축이 같으므로 "이동 이벤트의 실 시각과 tick 의 명목 시각이 섞이는" 일이 없다.
 * @property downPx 이 gesture 의 첫 down 화면 px 위치(`awaitFirstDown` 직후 1회 기록, gesture
 *   당 불변) — 핸들 직접 grab 진입의 두 트리거(핸들 위 Timeout 유지 · slop 초과 즉시 이동 —
 *   gesture Spec §8.3)에서 [beginSelectionDrag] 의 grab 오프셋 기준점이 항상 down 위치이게
 *   한다(editor Spec §24.9). long-press 유지 드래그 진입은 이 값 대신 액션이 싣는 down 위치를
 *   넘긴다.
 * @property edge 잡은 선택 끝. grab 이 성립하지 않았으면 `null`.
 * @property grabOffsetPx grab 시점 `downPx − screenPx(focusRef)` — 매 프레임 `target = pointerPx
 *   − grabOffsetPx` 산출의 기준(무점프 보증).
 * @property lastPointerPx 직전 프레임의 화면 px 포인터 위치(가장자리 자동 스크롤 tick 재주입의
 *   재질의 좌표 — [shouldTick] 의 tick 재주입이 소비한다).
 * @property lastChange 직전 처리 프레임의 [PointerInputChange](pumpLoop 의 abort 합성 이벤트
 *   실행에 재사용 — 합성 이벤트에는 새 포인터 change 가 없다).
 * @property lastSelfSelection 직전 자기 dispatch 직후의 selection 값 — 외부 소거 관측의 값
 *   비교 기준.
 * @property edgeArmed 가장자리 자동 스크롤 armed-by-exit 상태 — grab 뒤 포인터가 밴드 밖에
 *   한 번이라도 있었는지. `true` 인 동안만 [shouldTick] 이 tick 을 재주입하고
 *   [executeSelectionDragFrame] 이 스텝을 적용한다 — 잡은 지점이 이미 밴드 안이면(예: 가장자리
 *   여백에서 grab) 영영 서지 않아 정지한 손가락에서도 스크롤이 시작되지 않는다.
 * @property lastEdgeStepUptimeMs 마지막 가장자리 스텝을 적용한 시각(ms, 경과 시간 적분 기준 —
 *   실 이동 프레임은 이벤트 `uptimeMillis`, tick 프레임은 [tickClock] 의 값) — 밴드 진입 첫
 *   프레임에 기동되고(스텝 0), 밴드를 벗어나면 `null` 로 되돌아간다.
 * @property aborted 외부 소거가 관측돼 다음 pumpLoop 반복이 `GestureEvent.Cancel` 을 주입해야
 *   함을 나타내는 플래그. 소비 즉시(pumpLoop 상단) false 로 되돌린다.
 * @property dragActive grab 이 실제로 성립해 arm 이 진행 중인지 — [SelectionHandleGrab] 이
 *   provider null 등으로 미성립이면 false 로 남는다.
 * @property tapNote 이 gesture 가 tap 으로 끝났을 때(`TextTap`/`Deselect` 가 실제로 dispatch 했거나,
 *   `TextMultiTap` 이 지점 기반 선택을 실제로 성립시켰을 때)만 기록되는 up 시각·위치 — gesture
 *   종료 후 다음 tap 사슬([TapChain])의 기준점이 된다. tap 이 아닌 종료(드래그·long-press 유지
 *   진입·미발생 다중 tap 의 단일 tap 낙하 등)는 `null` 로 남아 사슬을 끊는다.
 */
internal class TextSelectionGestureSession(
    val anchorsProvider: () -> SelectionHandleAnchors?,
    val onDragActiveChanged: (Boolean) -> Unit,
    val imeSessionActiveProvider: () -> Boolean,
    val tickClock: () -> Long
) {
    var downPx: PointPx? = null
    var edge: SelectionEdge? = null
    var grabOffsetPx: PointPx? = null
    var lastPointerPx: PointPx? = null
    var lastChange: PointerInputChange? = null
    var lastSelfSelection: Selection? = null
    var edgeArmed: Boolean = false
    var lastEdgeStepUptimeMs: Long? = null
    var aborted: Boolean = false
    var dragActive: Boolean = false
    var tapNote: TapNote? = null
    /**
     * 이 gesture 가 직전 tap 사슬을 이었을 때(다중 tap) 사슬 첫 tap 이 잡은 해석 기준 문서([TapChain.basis]) — down 에서
     * 사슬 판정과 함께 정해지고, 다중 tap 실행 갈래가 새로 잡는 대신 이 문서로 위치를 해석한다. 사슬을 잇지 않은 gesture 는 `null`.
     */
    var chainBasis: Document? = null
    /**
     * 잉크 경로 첫머리가 편집형 칸 확정 훅 바로 앞에서 잡은 화면 문서 — 손가락 펜 판정이 이 gesture 를 tap · long-press 로
     * 엔진에 넘기면 텍스트 실행 갈래가 이 문서로 위치를 해석한다(훅이 down 에서 불려 판정 때 화면은 이미 확정 뒤 문서다).
     * 잉크 경로를 지나지 않은 gesture 는 `null`.
     */
    var inkStartBasis: Document? = null
    /** grab 시점 gesture 의 `GestureContext.tapCount` — 실기기 로그 앵커 `tapCount=` 값의 원천. */
    var tapCount: Int = 1
}

/**
 * tap 사슬([TapChain]) 산출의 기준이 되는 한 tap 의 up 시각·위치.
 *
 * @property uptimeMillis 이 tap 의 up 이벤트 가상 시각(ms).
 * @property pos 이 tap 의 up 화면 px 위치 — 다음 down 과의 거리(slop) 판정 기준점.
 * @property basis 이 tap 이 위치를 해석한 문서 — 사슬의 다음 tap 이 같은 문서로 위치를 해석하도록 [TapChain] 에 넘긴다.
 */
internal data class TapNote(val uptimeMillis: Long, val pos: PointPx, val basis: Document? = null)

/**
 * 완결된 tap 사슬 — 다음 down 이 이 사슬을 잇는지(더블탭·트리플탭 escalation) 판정하는
 * [nextTapCount] 의 입력. 사슬 상태 기계·절단 조건은 gesture Spec §10 · ADR-0116 이 규정한다.
 *
 * @property count 이 사슬이 지금까지 누적한 탭 횟수([MAX_TAP_COUNT] 상한).
 * @property upUptimeMillis 사슬의 마지막 tap 의 up 가상 시각(ms).
 * @property upPos 사슬의 마지막 tap 의 up 화면 px 위치.
 * @property basis 사슬 첫 tap 이 위치를 해석한 문서 — 다중 tap 은 이 문서로 위치를 해석한다(첫 tap 이 편집형 칸을 확정해
 *   두 tap 사이에 레이아웃이 바뀌어도 사슬 전체가 첫 tap 때 화면에 그려진 글자를 가리킨다). `null` 이면 다중 tap 이 그 시점
 *   문서를 잡는다.
 */
internal data class TapChain(val count: Int, val upUptimeMillis: Long, val upPos: PointPx, val basis: Document? = null)

/** 더블탭·트리플탭 escalation 이 인정하는 탭 사슬의 최대 누적 횟수 — 4번째 이후는 문단 유지. */
internal const val MAX_TAP_COUNT = 3

/**
 * 더블탭 escalation 의 거리 판정 상수(dp) — Compose `ViewConfiguration` 에 대응 API 가 없어
 * 본 어댑터가 고유 상수로 둔다(Android View `ViewConfiguration.getDoubleTapSlop()` 관례 값,
 * gesture Spec §10 · ADR-0116). 어댑터가 `pointerInput` 스코프의 `Density` 로 1회 px 환산해
 * [nextTapCount] 에 공급한다.
 */
internal const val DOUBLE_TAP_SLOP_DP = 100f

/**
 * 다음 down 이 [chain] 을 잇는지(더블탭·트리플탭 escalation) 판정하는 순수 함수(gesture Spec §10
 * · ADR-0116).
 *
 * 창 `[minIntervalMillis, maxIntervalMillis]`(직전 tap 의 up 부터 이 down 까지) 안이고, 거리가
 * [slopPx] 이내(둘째 tap 지점 기준 — [chain] 이 매 tap 마다 갱신되므로 자연히 "직전 tap 대비"가
 * 된다)면 사슬을 이어 `min(chain.count + 1, `[MAX_TAP_COUNT]`)`, 그 밖(사슬 없음·창 밖·slop 밖)이면
 * `1`(새 사슬 시작)을 반환한다.
 *
 * `internal` — [TextMultiTapPolicyTest] 가 직접 호출해 순수 판정을 검증한다.
 *
 * @param chain 직전 tap 이 남긴 사슬. `null` 이면 이 down 은 무조건 새 사슬(`1`)이다.
 * @param downUptimeMillis 이 down 의 가상 시각(ms).
 * @param downPos 이 down 의 화면 px 위치.
 * @param minIntervalMillis 사슬을 잇는 최소 간격(ms) — `ViewConfiguration.doubleTapMinTimeMillis`.
 * @param maxIntervalMillis 사슬을 잇는 최대 간격(ms) — `ViewConfiguration.doubleTapTimeoutMillis`.
 * @param slopPx 사슬을 잇는 최대 거리(화면 px, 어댑터가 [DOUBLE_TAP_SLOP_DP] 를 dp→px 로 환산).
 * @return 이 down 이 속하는 사슬의 누적 탭 횟수.
 */
internal fun nextTapCount(
    chain: TapChain?,
    downUptimeMillis: Long,
    downPos: PointPx,
    minIntervalMillis: Long,
    maxIntervalMillis: Long,
    slopPx: Float
): Int {
    if (chain == null) return 1
    val elapsed = downUptimeMillis - chain.upUptimeMillis
    if (elapsed < minIntervalMillis || elapsed > maxIntervalMillis) return 1
    if (downPos.distanceTo(chain.upPos) > slopPx) return 1
    return minOf(chain.count + 1, MAX_TAP_COUNT)
}

/**
 * 탭 횟수 → 지점 기반 선택 범위 단위 사상의 단일 위치(editor Spec §24.10 · ADR-0116) — 2 번째
 * 탭은 문장, 3 번째(이상) 탭은 문단. [MAX_TAP_COUNT] 가 누적을 3 에서 상한하므로 4 번째 이후
 * 탭도 자연히 문단을 유지한다.
 *
 * `count == 1`(단일 tap)은 이 함수의 대상이 아니다 — 어댑터는 `tapCount ≥ 2` 인 down/up 에서만
 * [GestureAction.TextMultiTap] 을 산출하므로 이 함수는 그 분기에서만 호출된다.
 */
internal fun textMultiTapUnit(count: Int): TextSelectionUnit = when (count) {
    2 -> TextSelectionUnit.Sentence
    else -> TextSelectionUnit.Paragraph
}

/**
 * down 시점 1회 호출되는 hit 판정 — 부작용(select 람다) 없이 [HitTarget] 을 산출한다.
 *
 * 현 element 조작 path 의 handle-우선 → body-resolve → miss 순서를 select 부작용 없이 재현한다.
 * controller 선택과 `select()` 실행은 `ElementGrab` / `ElementTap` 실행 시점에 한다(여기서 미수행).
 *
 * 1. page-agnostic 핸들 판정 — screen-pixel → page-local EMU 변환(step2) **앞**에서, 선택된 element 의
 *    owner page 기준 unclamped 좌표([resolveSelfHandle])로 [ElementTransformController.findHandleAt]
 *    를 호출한다. owner page 밖(cross-band — owner 의 주축 앞 · 뒤 page · 문서 주축 범위 밖 / 교차축
 *    page-out)으로 돌출한 핸들도 포착한다. 핸들이 잡히면 [HitTarget.Element] (grabbedHandle non-null).
 *    shape → image 순서 무영향(전역 단일 선택).
 * 2. screen-pixel → page-local EMU 변환. miss(어느 page 도 hit X — 문서 주축 범위 밖) → [HitTarget.Empty].
 * 3. self-body 판정 — 선택된 element 의 재-grab body([resolveSelfBody], handle 과 동일한 owner-local
 *    unclamped 사상). hit → [HitTarget.Element] (grabbedHandle null). page 를 넘어선 돌출부(세로·
 *    수평)도 실 기하 안이면 재-grab 된다. 단 문서 주축 범위 밖 down 은 step2 에서 이미 Empty 라 본체는
 *    잡히지 않는다 — 문서 밖으로 돌출한 선택 element 는 핸들(step1)만 잡힌다.
 * 4. first-select body 판정 — 미선택 element 첫 tap. [ElementControllerSet.resolve] 의 hit
 *    (단, select 람다 미실행)을 먼저 구하고, hit 을 찾은 경우에 한해 페이지 사각형 안
 *    (`isTapOutsidePageRect` false)일 때 [HitTarget.Element] (grabbedHandle null) — 사각형 밖
 *    down 은 미선택 element 의 첫 선택을 일으키지 않는다.
 * 5. element miss + 선택 존재 — page hit 성공. element 해제 의도 + 텍스트 처분 대상이므로
 *    [HitTarget.TextWithElementSelected].
 * 6. element miss + 선택 없음 — cursor 배치 가능 영역이므로 [HitTarget.Text].
 *
 * 핸들 판정(step1)을 page-local 변환(step2) 앞으로 둔 이유는, page-local 변환이 page clamp 로 page 밖
 * 좌표를 owner band 안으로 절단해 owner page 밖(상하 배열이면 위 · 좌 · 우)으로 돌출한 핸들을 miss 시키기
 * 때문이다. owner-page-local unclamped 좌표는 절단 없이 핸들 geometry 와 직접 비교한다. in-page 핸들은
 * owner-local 이 page-local 과 동치(교차축은 정확, 주축은 절삭 순서 차로 수 EMU 이내)이므로 page-local
 * 판정과 (좌표 허용오차 내) 동일하다.
 *
 * [elementControllers] 가 null(element 조작 미배선)이면 element 판정을 건너뛰고 page hit 여부로만
 * [HitTarget.Text] / [HitTarget.Empty] 를 산출한다.
 *
 * 1.5. **텍스트 선택 핸들 판정** — element 핸들(step1) 뒤, page-local 변환(step2) 앞. [anchorsProvider]
 * 가 제공하는 두 핸들의 시각 anchor 를 [InputCoordinateResolver.pageLocalEmuToScreenPx] 로 화면
 * px 정변환한 뒤 [selectionHandleCircleCenter] 로 원 중심을 구하고, [downPosition] 과의 화면 px
 * 거리가 [selectionHandleHitRadiusPx] 이내인 핸들을 잡는다(zoom 무관 화면 dp 고정 — 어댑터가
 * dp→px 로 1회 환산해 넘긴다). 둘 다 반경 안이면 더 가까운 쪽, 동률이면 End 를 택한다(End 는
 * Document 순서 끝이자 흔히 focus 라 [EditorCommand.AlignSelectionFocus] 가 NoOp 로 그친다).
 * tap 횟수에 따른 판정 skip 은 없다 — 트리플탭 보호는 이 함수가 아니라 엔진의 PointerUp 판정이
 * 맡는다.
 *
 * `internal` 가시성 — Compose scope 비의존 순수 변환이라 모듈 내 단위 테스트로 select 부작용 0 을 검증한다.
 *
 * @param elementHandleHitRadiusPx element(도형·이미지) 선택 핸들 hit 판정 반경의 화면 px 입력(어댑터가
 *   dp→px 로 1회 환산, 24 dp 상당). 기본값을 두지 않는다 — 배선을 잊으면 반경이 조용히 사라지는
 *   회귀를 컴파일로 차단한다.
 * @param elementRotationHandleOffsetPx element 회전 핸들이 bounds 상단에서 떨어지는 화면 px 입력(어댑터가
 *   dp→px 로 1회 환산, 40 dp 상당). 기본값을 두지 않는다(사유는 위와 동일).
 * @param anchorsProvider 현재 텍스트 선택 핸들의 시각 anchor·grab 오프셋 기준점 provider(fresh-read).
 *   `null` 이면(TextInput 이 아니거나 선택이 collapsed) 핸들 판정을 건너뛴다. default `{ null }`.
 * @param selectionHandleSizePx 핸들 원의 시각 지름(화면 px, 어댑터가 dp→px 로 1회 환산). default `0f`.
 * @param selectionHandleHitRadiusPx 핸들 hit 판정 반경(화면 px). default `0f`.
 * @return down 시점 [HitTarget].
 */
internal fun resolveHit(
    documentProvider: () -> Document,
    downPosition: PointPx,
    elementControllers: ElementControllerSet?,
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float,
    dpi: Float,
    elementHandleHitRadiusPx: Float,
    elementRotationHandleOffsetPx: Float,
    anchorsProvider: () -> SelectionHandleAnchors? = { null },
    selectionHandleSizePx: Float = 0f,
    selectionHandleHitRadiusPx: Float = 0f
): HitTarget {
    // 1. page-agnostic 핸들 grab — firstHit null-guard 앞. 선택 element 존재 시 crop/resize/rotation
    //    핸들을 owner-page-local unclamped 좌표로 판정하므로, owner page 밖(cross-band · 문서 주축 범위
    //    밖 / 교차축 page-out)으로 돌출한 핸들도 포착한다(band-search + clamp 를 우회). shape→image 순서는
    //    cross-type 단일 선택 불변(전역 최대 1개 선택)으로 결과에 무영향. 핸들 미명중이면 각 controller 가
    //    null 을 반환해 이하 body/first-select/deselect 라우팅으로 정상 fall-through 한다.
    if (elementControllers != null) {
        // 화면 상수 hit 반경·회전 오프셋 — 24 dp·40 dp 화면 규격을 표시 시점 배율(scale)로 EMU
        // 역보정한다(screenLengthToPageLocalEmu = px/scale 를 EMU 화). 저배율(scale<1)에서 EMU
        // 반경이 커지고 고배율(scale>1)에서 작아져, 화면에서는 항상 같은 크기로 보이고 잡힌다.
        // 고배율에서의 하한(coerceAtLeast)은 두지 않는다 — 화면 상수 계약상 고배율일수록 화면
        // 크기를 유지하려면 EMU 반경이 작아지는 것이 옳다. scale 단일 출처는
        // transformStateProvider(SSoT). 좌표계 무관 — page-agnostic 확장에도 불변.
        val scale = transformStateProvider().scale
        val handleRadiusEmu = screenLengthToPageLocalEmu(elementHandleHitRadiusPx, scale, dpi).toInt()
        val rotationHandleOffsetEmu = screenLengthToPageLocalEmu(elementRotationHandleOffsetPx, scale, dpi)
        resolveSelfHandle(
            controller = elementControllers.shapeController,
            documentProvider = documentProvider,
            downPosition = downPosition,
            inputCoordinateResolver = inputCoordinateResolver,
            handleRadiusEmu = handleRadiusEmu,
            rotationHandleOffsetEmu = rotationHandleOffsetEmu,
            transformStateProvider = transformStateProvider,
            transformOriginScreenXProvider = transformOriginScreenXProvider,
            transformOriginScreenYProvider = transformOriginScreenYProvider,
            dpi = dpi
        )?.let { return it }
        resolveSelfHandle(
            controller = elementControllers.imageController,
            documentProvider = documentProvider,
            downPosition = downPosition,
            inputCoordinateResolver = inputCoordinateResolver,
            handleRadiusEmu = handleRadiusEmu,
            rotationHandleOffsetEmu = rotationHandleOffsetEmu,
            transformStateProvider = transformStateProvider,
            transformOriginScreenXProvider = transformOriginScreenXProvider,
            transformOriginScreenYProvider = transformOriginScreenYProvider,
            dpi = dpi
        )?.let { return it }
    }

    // 1.5. 텍스트 선택 핸들 판정 — element 핸들(위) 뒤, body(아래) 앞. 정변환 + 원 중심 + 화면 px
    //    거리로 잡는다. 동률은 End 를 tie-break 로 택한다.
    resolveSelectionHandle(
        anchorsProvider = anchorsProvider,
        downPosition = downPosition,
        documentProvider = documentProvider,
        inputCoordinateResolver = inputCoordinateResolver,
        transformStateProvider = transformStateProvider,
        transformOriginScreenXProvider = transformOriginScreenXProvider,
        transformOriginScreenYProvider = transformOriginScreenYProvider,
        dpi = dpi,
        sizePx = selectionHandleSizePx,
        hitRadiusPx = selectionHandleHitRadiusPx
    )?.let { return it }

    // 2. firstHit — page-local(band-search + page clamp + band-null). 핸들은 위에서 처리됐으므로
    //    이하 body/first-select 전용. page hit 자체가 miss(null) 면 배치할 대상이 없어 Empty.
    val firstHit = inputCoordinateResolver.screenPixelToPageLocalEMU(
        document = documentProvider(),
        screenX = downPosition.x,
        screenY = downPosition.y,
        dpi = dpi,
        transformStateProvider = transformStateProvider,
        transformOriginScreenXProvider = transformOriginScreenXProvider,
        transformOriginScreenYProvider = transformOriginScreenYProvider
    ) ?: return HitTarget.Empty

    if (elementControllers != null) {
        // 3. self-body — 이미 선택된 element 의 재-grab 한정 page-agnostic body 판정.
        //    handle 과 동일 소스(resolveSelfOwnerLocal 의 owner-local unclamped 사상 +
        //    selectedElement 라이브 geometry)로 판정하므로 page-keyed lookup 을 수행하지 않고,
        //    band 와 owner 가 달라도 실 기하 안이면 hit 한다. grabBase 는 owner 쌍(ownerPageId,
        //    ownerLocal) — 핸들 grab 과 동일한 clean 쌍이라 grab seed 좌표계가 항상 정합한다.
        //    page-keyed resolve(step4)보다 우선.
        resolveSelfBody(
            elementControllers.shapeController,
            documentProvider,
            downPosition,
            inputCoordinateResolver,
            transformStateProvider,
            transformOriginScreenXProvider,
            transformOriginScreenYProvider,
            dpi
        )?.let { return it }
        resolveSelfBody(
            elementControllers.imageController,
            documentProvider,
            downPosition,
            inputCoordinateResolver,
            transformStateProvider,
            transformOriginScreenXProvider,
            transformOriginScreenYProvider,
            dpi
        )?.let { return it }

        // 4. first-select body 판정 — 미선택 element 첫 tap. resolve 의 hit element(select 람다
        //    미실행)을 먼저 구하고, hit 을 찾은 경우에 한해 페이지 사각형 안(`isTapOutsidePageRect`
        //    false)으로 게이트한다 — 사각형 밖 down 은 미선택 element 의 첫 선택을 일으키지 않는다.
        //    게이트를 resolve 뒤에 두어, 선택 없는 텍스트 tap 에는 owner-local 사상 호출이 추가되지
        //    않는다(TC-NoSelection 이 이 순서를 봉인).
        val resolution = elementControllers.resolve(firstHit.pageId, firstHit.point)
        if (resolution != null &&
            !isTapOutsidePageRect(
                documentProvider,
                inputCoordinateResolver,
                firstHit.pageId,
                downPosition.x,
                downPosition.y,
                dpi,
                transformStateProvider,
                transformOriginScreenXProvider,
                transformOriginScreenYProvider
            )
        ) {
            return HitTarget.Element(resolution.element.id, null, firstHit.toGrabBase())
        }

        // 5. element miss — page hit 성공. 선택된 element 가 존재하면 element 해제 + 텍스트
        //    처분(단어 선택/caret 배치) 둘 다 필요하므로 TextWithElementSelected 로 산출한다
        //    (엔진이 Timeout 에서 [ElementDeselect, TextLongPress] 2액션, PointerUp 에서
        //    Deselect 로 전이). 부작용 0 유지 — 실제 deselect/텍스트 처분 합성은 executeActions
        //    시점. 선택 존재 판정은 selectedElement.value 로 한다(step1 resolveSelfHandle 은
        //    selectedId.value 로 guard — 둘 다 동일 선택 상태의 다른 view, 추가 의존 0).
        val hasSelection = elementControllers.shapeController.selectedElement.value != null ||
            elementControllers.imageController.selectedElement.value != null
        if (hasSelection) {
            return HitTarget.TextWithElementSelected
        }
    }

    // 6. element miss + 선택 없음(또는 controllers 부재) — 텍스트(cursor 배치 가능) 영역.
    return HitTarget.Text
}

/**
 * [resolveHit] step1.5 본문 — 텍스트 선택 핸들(잡은 끝) hit 판정, 부작용 0.
 *
 * [anchorsProvider] 가 `null` 이면(핸들 미표시 상태 — TextInput 이 아니거나 선택이 collapsed)
 * 즉시 `null`. 두 핸들([SelectionEdge.End] 를 먼저 검사) 각각의 시각 anchor 를
 * [InputCoordinateResolver.pageLocalEmuToScreenPx] 로 화면 px 정변환(owner page 미발견이면 그
 * 핸들은 skip) 하고 [selectionHandleCircleCenter] 로 원 중심을 구해 [downPosition] 과의 유클리드
 * 거리를 잰다. [hitRadiusPx] 이내인 후보 중 더 가까운 쪽을 채택하고, 거리가 같으면(동률) 먼저
 * 검사한 [SelectionEdge.End] 가 tie-break 로 남는다.
 *
 * @return 잡힌 핸들의 [HitTarget.SelectionHandle], 반경 안 후보가 없으면 null.
 */
private fun resolveSelectionHandle(
    anchorsProvider: () -> SelectionHandleAnchors?,
    downPosition: PointPx,
    documentProvider: () -> Document,
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float,
    dpi: Float,
    sizePx: Float,
    hitRadiusPx: Float
): HitTarget.SelectionHandle? {
    val anchors = anchorsProvider() ?: return null
    val downScreenPx = Offset(downPosition.x, downPosition.y)

    var bestEdge: SelectionEdge? = null
    var bestDistance = Float.MAX_VALUE
    for (edge in listOf(SelectionEdge.End, SelectionEdge.Start)) {
        val anchorPoint = if (edge == SelectionEdge.Start) anchors.start else anchors.end
        val anchorScreenPx = inputCoordinateResolver.pageLocalEmuToScreenPx(
            document = documentProvider(),
            pageId = anchorPoint.pageId,
            anchor = anchorPoint.point,
            dpi = dpi,
            transformStateProvider = transformStateProvider,
            transformOriginScreenXProvider = transformOriginScreenXProvider,
            transformOriginScreenYProvider = transformOriginScreenYProvider
        ) ?: continue
        val center = selectionHandleCircleCenter(anchorScreenPx, edge, sizePx)
        val distance = (downScreenPx - center).getDistance()
        if (distance <= hitRadiusPx && distance < bestDistance) {
            bestDistance = distance
            bestEdge = edge
        }
    }
    return bestEdge?.let { HitTarget.SelectionHandle(it) }
}

/**
 * 선택 element 의 owner page 기준 unclamped down 좌표 — 핸들·본체 self-hit 판정이 공유하는 clean
 * owner 쌍 산출.
 *
 * owner pageId 는 [ElementTransformController.ephemeralOwnerPageId](render 와 동일 라이브 SSoT
 * 인스턴스)로 식별하고, 좌표는 [InputCoordinateResolver.screenPixelToOwnerPageLocalEMU](clamp
 * 없음)로 그 owner page 기준 unclamped 로 사상한다. 반환값 자체가 이미 `(pageId, point)` 가 같은
 * 좌표계를 공유하는 clean 쌍이므로, 호출부가 이를 그대로 [GrabBase] 로 소비하면 하류 grab
 * seed([InputCoordinateResolver.pageLocalToContentGlobalEMU])가 pageId 의 페이지 원점을 가산할 때
 * 오차 0 로 정합한다.
 *
 * 선택 element 가 없거나([selectedId] null) owner page 미발견(사상 null)이면 null 을 반환한다. down 이
 * 문서 주축 범위 밖이어도 owner 기준 좌표를 낸다.
 *
 * @param controller owner 식별원([ephemeralOwnerPageId])을 제공하는 선택 SSoT controller (shape 또는 image).
 * @param documentProvider 좌표 사상 대상을 제공하는 lambda. 호출 시점 평가 — leaf 인자
 *   위치([InputCoordinateResolver.screenPixelToOwnerPageLocalEMU] 호출식)에서만 `documentProvider()`
 *   로 역참조하고 지역 고정하지 않는다.
 * @param downPosition down screen-pixel 좌표.
 * @param inputCoordinateResolver owner-page-local unclamped 좌표 사상.
 * @return clean owner 쌍 [GrabBase], owner 미발견이면 null.
 */
private fun resolveSelfOwnerLocal(
    controller: ElementTransformController<*>,
    documentProvider: () -> Document,
    downPosition: PointPx,
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float,
    dpi: Float
): GrabBase? {
    val ownerPageId = controller.ephemeralOwnerPageId.value ?: return null
    val ownerLocal = inputCoordinateResolver.screenPixelToOwnerPageLocalEMU(
        document = documentProvider(),
        screenX = downPosition.x,
        screenY = downPosition.y,
        ownerPageId = ownerPageId,
        dpi = dpi,
        transformStateProvider = transformStateProvider,
        transformOriginScreenXProvider = transformOriginScreenXProvider,
        transformOriginScreenYProvider = transformOriginScreenYProvider
    ) ?: return null
    return GrabBase(ownerPageId, ownerLocal)
}

/**
 * 선택 element 재-grab 의 page-agnostic 핸들 grab 산출 — 부작용 0 ([HitTarget] 만 산출).
 *
 * [resolveHit] 의 step1(page-local 변환 앞)에서 호출되어, owner page 밖(cross-band = owner page 의 주축
 * 앞 · 뒤 page · 문서 주축 범위 밖 / 교차축 page-out)으로 돌출한 핸들도 포착한다 — 상하 배열에서 첫 page
 * 윗변에 붙은 element 의 회전 핸들처럼 문서 주축 시작 앞(content Y<0)으로 돌출한 핸들도 잡힌다(보이는
 * 선택 chrome 은 조작 가능). owner pageId 는 [ElementTransformController.ephemeralOwnerPageId](render 와
 * 동일 라이브 SSoT 인스턴스)로 식별한다 — 좌표 **사상 대상**([documentProvider])과 **owner 식별원**(controller 라이브
 * 소스)이 분리돼 있으며, 이 분리는 provider 승격(ADR-0024) 이후에도 유지된다. 선택 element 의 owner
 * page 기준 [InputCoordinateResolver.screenPixelToOwnerPageLocalEMU](clamp 없음)로 down 을 사상해
 * [ElementTransformController.findHandleAt] 에 넘긴다. `findHandleAt` 이 mode 로 crop / resize /
 * rotation 핸들을 이미 택일하므로 세 핸들 family 를 1지점에서 공통 커버한다.
 *
 * grabBase 는 `(ownerPageId, ownerLocalPoint)` clean owner 쌍이다 — grab seed
 * ([InputCoordinateResolver.pageLocalToContentGlobalEMU], [executeElementGrab])가 pageId 의 page
 * 원점(X·Y)을 가산할 때 pageId 와 point 가 같은 owner 기준이라야 grab pointer 의 참
 * content-global 을 오차 0 로 낳는다. in-page 핸들은 owner-local 이 band-local 과 동치(교차축은 정확,
 * 주축은 절삭 순서 차로 수 EMU 이내)이므로 기존 band 쌍 grab 과 (좌표 허용오차 내) 동일하고,
 * page-out 에서만 확장된다.
 *
 * 선택 element 가 없거나([selectedId] null) owner page 미발견(사상 null) / 핸들 미명중이면 null 을
 * 반환해 [resolveHit] 가 이하 body / first-select / deselect 라우팅으로
 * 정상 fall-through 하게 한다(body / 빈영역 / text tap 을 삼키지 않음).
 *
 * @param controller 핸들 grab 대상 controller (shape 또는 image). [selectedId] / [ephemeralOwnerPageId](라이브 owner 식별) / [findHandleAt] SSoT.
 * @param documentProvider owner-page-local 좌표 사상 대상을 제공하는 lambda(owner 식별은 controller
 *   라이브 소스가 담당). 호출 시점 평가 — leaf 인자 위치([InputCoordinateResolver.screenPixelToOwnerPageLocalEMU]
 *   호출식)에서만 `documentProvider()` 로 역참조하고 지역 고정하지 않는다.
 * @param downPosition down screen-pixel 좌표.
 * @param inputCoordinateResolver owner-page-local unclamped 좌표 사상.
 * @param handleRadiusEmu 핸들 판정 반경(EMU) — 호출부가 24 dp 화면 상수를 표시 시점 배율로
 *   역보정([screenLengthToPageLocalEmu])해 넘긴다. 저배율에서 커지고 고배율에서 작아져
 *   화면에서는 배율과 무관하게 같은 크기로 잡힌다(고배율 하한 없음).
 * @param rotationHandleOffsetEmu 회전 핸들이 bounds 상단에서 떨어지는 오프셋(EMU) —
 *   [ElementTransformController.findHandleAt] 로 그대로 전달한다.
 * @return 핸들 grab [HitTarget.Element] (grabbedHandle non-null), 미발화 시 null.
 */
private fun resolveSelfHandle(
    controller: ElementTransformController<*>,
    documentProvider: () -> Document,
    downPosition: PointPx,
    inputCoordinateResolver: InputCoordinateResolver,
    handleRadiusEmu: Int,
    rotationHandleOffsetEmu: Long,
    transformStateProvider: () -> TransformState,
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float,
    dpi: Float
): HitTarget.Element? {
    val selectedId = controller.selectedId.value ?: return null
    val base = resolveSelfOwnerLocal(
        controller = controller,
        documentProvider = documentProvider,
        downPosition = downPosition,
        inputCoordinateResolver = inputCoordinateResolver,
        transformStateProvider = transformStateProvider,
        transformOriginScreenXProvider = transformOriginScreenXProvider,
        transformOriginScreenYProvider = transformOriginScreenYProvider,
        dpi = dpi
    ) ?: return null
    val handle = controller.findHandleAt(base.point, handleRadiusEmu, rotationHandleOffsetEmu) ?: return null
    return HitTarget.Element(selectedId, handle, base)
}

/**
 * 선택 element 재-grab 의 page-agnostic body self-hit 산출 — 부작용 0 ([HitTarget] 만 산출).
 *
 * [resolveHit] 의 step3(page-local 변환 뒤·step4 page-keyed body resolve 앞)에서 호출되어, 이미 선택된
 * element 의 본체 down 을 page-keyed [ElementControllerSet.resolve] 경로로 보내지 않고 별도로
 * 판정한다. [resolveSelfHandle] 과 동일한 소스([resolveSelfOwnerLocal] 의 owner-local unclamped
 * 사상)로 down 을 [controller] 의 owner page 기준 좌표로 사상한 뒤
 * [ElementTransformController.containsBody] 로 판정하므로, 판정 좌표와 element bounds(owner
 * page-local 절대 EMU — [ElementTransformController.containsBody] 전제)가 항상 같은 원점을
 * 공유한다 — page-keyed lookup 은 수행하지 않는다.
 *
 * **정의역**: 선택 element 가 owner page 의 주축 방향으로 돌출한 부분(문서 안의 다른 band 에서도 발화 —
 * 상하 모드는 위 · 아래. 문서 주축 범위 밖 부분은 [resolveHit] step2 가 먼저 Empty 라 닿지 않는다)뿐 아니라,
 * owner page 의 교차축 방향으로 돌출한 부분(같은 band 라도 발화 — 상하 모드는 좌우. page-local 변환의 교차축 clamp 로 band-local
 * 판정은 그 구간에서 절단되지만 owner-local 은 절단되지 않는다)까지 실
 * 기하 안이면 hit 한다. **선택된 element 에 한정**한다 — 미선택 element 의 첫 body-tap
 * 선택(first-select)은 이 함수를 경유하지 않고 [resolveHit] step4 의 page-keyed
 * [ElementControllerSet.resolve] 로 처리된다.
 *
 * [resolveSelfOwnerLocal] 이 null(owner page 미발견)이면 즉시 null 을 반환한다 — production 에서는
 * 도달 불가한 방어 분기다. 본체 판정은 [resolveHit] step2(페이지 hit) 뒤에 있으므로 문서 주축 범위 밖
 * down 은 여기에 닿지 않는다(step2 가 Empty) — 문서 밖으로 돌출한 선택 element 는 핸들만 잡히고 본체는
 * 잡히지 않는다.
 *
 * [containsBody] true 이면 baked [ElementTransformController.selectedId] 와
 * [resolveSelfOwnerLocal] 이 산출한 clean owner 쌍으로 [HitTarget.Element] (grabbedHandle=null,
 * body grab)을 산출한다. owner 쌍은 [resolveSelfHandle] 의 handle grab 과 동일한 좌표계이므로,
 * 하류 grab seed([executeElementGrab] 의 `pageLocalToContentGlobalEMU`)가 pageId 의 페이지 원점을
 * 가산할 때 grab pointer 의 참 content-global 과 오차 0 로 정합한다.
 *
 * 선택 element 가 없거나([selectedId] null) [containsBody] false 이면 null 을 반환해 self-hit
 * 미발화 → [resolveHit] 가 step4(page-keyed resolve)로 진행한다(미선택 element 의 첫 body-tap 선택
 * 경로 보존).
 *
 * @param controller body self-hit 판정 대상 controller (shape 또는 image). shape→image 두 번
 *   호출되며, cross-type 단일 선택 불변(전역 최대 1개 선택)으로 동시 hit 후보는 없다.
 * @param documentProvider owner-page-local 좌표 사상 대상을 제공하는 lambda. 호출 시점 평가 — leaf
 *   인자 위치에서만 `documentProvider()` 로 역참조하고 지역 고정하지 않는다.
 * @param downPosition down screen-pixel 좌표.
 * @param inputCoordinateResolver owner-page-local unclamped 좌표 사상.
 * @return self-hit [HitTarget.Element] (`selected = true` — 이미 선택된 element 의 본체), 미발화 시 null.
 */
private fun resolveSelfBody(
    controller: ElementTransformController<*>,
    documentProvider: () -> Document,
    downPosition: PointPx,
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float,
    dpi: Float
): HitTarget.Element? {
    val selectedId = controller.selectedId.value ?: return null
    val base = resolveSelfOwnerLocal(
        controller = controller,
        documentProvider = documentProvider,
        downPosition = downPosition,
        inputCoordinateResolver = inputCoordinateResolver,
        transformStateProvider = transformStateProvider,
        transformOriginScreenXProvider = transformOriginScreenXProvider,
        transformOriginScreenYProvider = transformOriginScreenYProvider,
        dpi = dpi
    ) ?: return null
    if (!controller.containsBody(base.point)) return null
    return HitTarget.Element(selectedId, null, base, selected = true)
}

/**
 * 이 프레임에서 가장자리 자동 스크롤 tick 을 실 포인터 이벤트와 race 시켜야 하는지 판정하는
 * 순수 함수 — [state] 가 [GestureState.SelectionDragging] 이고, [TextSelectionGestureSession.edgeArmed]
 * 가 서 있고([beginSelectionDrag] 이후 armed-by-exit 로 세워진다), 직전 포인터 위치가 현재도
 * 가장자리 밴드 안([edgeVector] non-null)이며, 직전 처리 프레임의 [PointerInputChange] 가
 * 존재할 때만 `true`다.
 *
 * armed 는 grab 뒤 포인터가 밴드 **밖**에 한 번이라도 있었을 때만 서므로(armed-by-exit), 잡은
 * 지점이 이미 밴드 안이면(예: 가장자리 여백에서 grab) tick 이 영영 발화하지 않는다 — 손가락이
 * 정지한 채여도 스크롤이 시작되지 않는다는 뜻이다.
 */
internal fun shouldTick(
    state: GestureState,
    textSession: TextSelectionGestureSession,
    viewportSize: IntSize,
    edgeBandPx: Float
): Boolean {
    if (state !is GestureState.SelectionDragging) return false
    if (!textSession.edgeArmed) return false
    if (textSession.lastChange == null) return false
    val lastPointerPx = textSession.lastPointerPx ?: return false
    return edgeVector(Offset(lastPointerPx.x, lastPointerPx.y), viewportSize, edgeBandPx) != null
}

/**
 * 실 포인터 이벤트를 [GestureEvent] 로 분류하는 공용 산식 — 정상 펌프 프레임과 가장자리 tick
 * race 중 실 이벤트가 도착한 프레임이 이 함수 하나를 공유한다(DRY, 두 경로가 같은 규칙으로
 * 분류돼야 한다).
 *
 * 시스템 터치 취소([isSystemPointerCancel] — 모든 포인터가 떨어졌고 그 떨어짐이 이미 소비됨)는 손 뗌보다
 * 먼저 [GestureEvent.Cancel] 로 분류한다 — 엔진의 취소 전이가 진행 중 조작을 확정 대신 끝낸다(배치 끌기는
 * 고스트만 거둠, element 변형은 원복, tap 대기는 무동작). 손 뗌으로 분류하면 시스템이 끊은 조작이 그
 * 자리에서 확정된다. 이 노드는 hit 경로의 맨 아래(자식 없음)이고 상위 노드에 pointer input 이 없으며 Main
 * pass 에서 받으므로, 실제 손 뗌의 떨어짐을 이 판정보다 먼저 소비하는 노드가 없다 — 그래서 소비 표지로
 * 취소를 가를 수 있다.
 *
 * 그 밖은 다중 포인터 셈법(`PointerTally.kt`)으로 가른다 — 세는 Touch 포인터([countedTouchCount] — 추적 포인터가
 * 스타일러스 · 지우개 입력으로 눌린 동안은 0)가 2개 이상이면
 * [GestureEvent.MultiFingerMove](배율 · 이동 · 중심은 Touch 포인터만으로), 남은 포인터가 0 이면(눌린 Touch 포인터도,
 * 눌린 추적 포인터도 없다) [GestureEvent.PointerUp], 그 밖은 [GestureEvent.PointerMove]. 위치는 추적 포인터
 * [trackedId] 에서 읽고, 돌려주는 change 도 추적 포인터의 것이다. 손가락 조작 중 닿은 스타일러스는 Touch 가 아니라 세지
 * 않고, 스타일러스 · 지우개 입력이 추적이면 그것이 눌린 동안 닿은 손가락도 세지 않는다(배치 모드 스타일러스 끌기 · 그리기 시작
 * 게이트를 못 넘은 스타일러스의 잔여 대기 포함 — 마우스 추적 중 손가락은 센다). 배치 모드의 스타일러스 · 마우스 끌기는 그
 * 포인터가 눌려 있는 동안 손 뗌이 아니다.
 */
internal fun classifyGestureEvent(
    awaited: PointerEvent,
    trackedId: PointerId
): Pair<PointerInputChange, GestureEvent> {
    val change = awaited.trackedChange(trackedId)
    val gestureEvent = when {
        awaited.isSystemPointerCancel() -> GestureEvent.Cancel
        awaited.countedTouchCount(trackedId) >= 2 -> {
            val touches = awaited.touchPointersOnly()
            GestureEvent.MultiFingerMove(
                centroid = touches.calculateCentroid(useCurrent = true).toPointPx(),
                zoomChange = touches.calculateZoom(),
                panChange = touches.calculatePan().toPointPx()
            )
        }
        awaited.remainingPointerCount(trackedId) == 0 -> GestureEvent.PointerUp(change.position.toPointPx())
        else -> GestureEvent.PointerMove(change.position.toPointPx())
    }
    return change to gestureEvent
}

/**
 * 단일 입력 펌프 — `awaitPointerEvent` → [GestureEvent] 생성 → [GestureEngine.process] →
 * [executeActions] → 상태 갱신. [GestureState.Idle] 도달 시 종료.
 *
 * 좌표 변환(Compose `Offset` → [PointPx])과 손가락 개수 분기(다중 포인터 셈법 `PointerTally.kt`)는 어댑터
 * 디테일이다. 입력 어휘 [GestureEvent.MultiFingerMove] 자체는 손가락 수로 명명되지만, 엔진이 산출하는
 * `ViewportTransform` 은 배율·이동·중심만 담아 몇 손가락에서 왔는지를 싣지 않는다 — 출력에서만
 * 입력-소스 중립이 성립한다. 세는 Touch 포인터가 2개 이상인 프레임은 Touch 포인터만으로
 * [calculateZoom] / [calculatePan] / [calculateCentroid] 를 불러 배율·이동·중심을 산출해
 * [GestureEvent.MultiFingerMove] 로 주입한다 — 엔진의 [GestureState.ZoomPan] 전이가 합성
 * `ViewportTransform` 을 산출하고, [executeActions] 가 cascade + 콜백 + consume 으로 실행한다(viewport
 * 변형 단일 합류). [GestureState.ZoomPan] 에서 조기 종료하지 않는다 — 세는 Touch 포인터가 1개 이하로 줄면
 * [classifyGestureEvent] 가 [GestureEvent.PointerMove] 로 분류해 무시되고, 남은 포인터가 0 이 되어야(눌린 Touch
 * 포인터도, 눌린 추적 포인터도 없다) [GestureEvent.PointerUp] 이 들어와 엔진이 [GestureState.Idle] 로 종료한다.
 *
 * # long-press deadline 생명주기 — [phase]
 *
 * long-press 절대 deadline([withTimeoutOrNull])은 [GestureState.SingleTouch] *잔류* 구간에만 적용되어야
 * 한다. SingleTouch 를 떠난 뒤(drag → pan / element 조작 / pinch zoom)의 펌프는 deadline 밖에서
 * 진행해야 하며, 그렇지 않으면 deadline(Android 기본 ~400ms)을 넘기는 일상적 drag / pan / zoom 이
 * deadline 으로 강제 취소되고 stale long-press 가 발화한다.
 *
 * [phase] 가 [PumpPhase.FirstDeadlineBounded] 이면 펌프는 상태가 [GestureState.SingleTouch] 가 아니게
 * 되는 즉시(또는 [GestureState.Idle] 도달 시) 반환한다 — 이 펌프만 deadline 으로 감싸고, 반환된 비-Idle
 * 상태는 호출자가 deadline 밖 둘째 펌프([PumpPhase.SecondUnbounded])로 이어 종료([GestureState.Idle])
 * 시킨다. [PumpPhase.SecondUnbounded] 이면 [GestureState.Idle] 도달 시에만 반환한다(drag / pan / zoom
 * 전담). 종료조건 자체는 [shouldExitPump] 가 SSoT 로 판정한다.
 *
 * # 가장자리 자동 스크롤 tick
 *
 * 루프 상단은 — 이미 받은 프레임([firstEvent])이 있으면 첫 반복이 기다리지 않고 그것을 ⓒ 와 같이 분류한 뒤 —
 * 세 갈래다 — ⓐ [TextSelectionGestureSession.aborted] 관측(합성 [GestureEvent.Cancel]
 * 주입) ⓑ [shouldTick] 성립 시 [TextSelectionEdgeScroll.TICK_MS] 로 실 이벤트를 race 시켜, 그
 * 시간 안에 오면 ⓒ 와 동일 분류([classifyGestureEvent]), 오지 않으면(tick) 직전 포인터 위치로
 * 합성한 [GestureEvent.PointerMove] 를 재주입한다(엔진이 [GestureAction.SelectionDragTo] 를
 * 산출 — 어댑터는 이벤트만 주입하고 액션을 합성하지 않는다) ⓒ 그 외 정상 대기. 이미 받은 프레임과 세 갈래 모두
 * 같은 [executeActions] 호출 1곳으로 합류한다. [TextSelectionEdgeScroll.TICK_MS] 는 **웨이크업
 * 상한**일 뿐 tick 프레임의 Δt 가 아니다 — Δt 는 [TextSelectionGestureSession.tickClock] 이 준
 * 실 시각과 직전 스텝 시각의 차(실 경과)이며, 타임아웃 만료 뒤 메인 스레드 재개가 늦어진 만큼도
 * 그 경과에 포함된다(상한 [TextSelectionEdgeScroll.MAX_STEP_DT_MS]).
 *
 * @param edgeBandPx 가장자리 자동 스크롤 밴드 폭(화면 px) — [shouldTick] 과 [executeSelectionDragFrame]
 *   가 공유하는 값(어댑터가 [TextSelectionEdgeScroll.EDGE_BAND_DP] 를 1회 dp→px 환산).
 * @param density 가장자리 자동 스크롤 속도(dp/s → px/s) 환산에 [executeSelectionDragFrame] 이 사용하는
 *   density.
 * @param phase [PumpPhase.FirstDeadlineBounded] 면 SingleTouch 이탈 즉시 반환(deadline 으로 감쌀 첫 펌프),
 *   [PumpPhase.SecondUnbounded] 면 [GestureState.Idle] 까지 진행(deadline 밖 둘째 펌프).
 * @param trackedId 이 gesture 의 추적 포인터(첫 down) — 분류가 위치 · 필압 · 손 뗌을 이 포인터에서 읽는다.
 * @param firstEvent 이미 받은 프레임(그리기 경로 핸드오프 · 첫 프레임 동시 두 손가락). 첫 반복이 새 이벤트를 기다리지
 *   않고 이 프레임부터 분류한다. null 이면 기다린다.
 * @param drawingCancel 엔진이 낸 그리기 취소 액션의 실행처([executeActions] 에 넘긴다).
 * @param rotationSnapEnabledProvider 회전 스냅 설정의 fresh read — 프레임마다 읽어 [executeActions] 에 넘긴다.
 * @return 종료 시점 상태. [phase] 가 [PumpPhase.FirstDeadlineBounded] 인 첫 펌프가 SingleTouch 에 머문 채
 *   타임아웃되면 호출자([withTimeoutOrNull])가 null 을 받고 long-press 를 발화한다. SingleTouch 이탈로
 *   반환되면 비-Idle 상태이며, 그 외 정상 종료는 [GestureState.Idle] 이다.
 */
private suspend fun AwaitPointerEventScope.pumpLoop(
    initial: GestureState,
    engine: GestureEngine,
    ctx: GestureContext,
    documentProvider: () -> Document,
    elementControllers: ElementControllerSet?,
    editorViewModel: EditorViewModel,
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float,
    dpi: Float,
    onTapDispatched: () -> Unit,
    onTextSelectionDispatching: () -> Unit,
    onTextSelectionDispatched: () -> Unit,
    onSelectionChanging: () -> Unit,
    onViewportTransform: (TransformState) -> Unit,
    onTapOutsidePage: () -> Unit,
    formulaAt: (PageId, PointEMU, LayoutBasis?) -> FormulaTarget?,
    onFormulaTapped: (FormulaTarget) -> Unit,
    imeSessionActiveProvider: () -> Boolean,
    rotationSnapEnabledProvider: () -> Boolean,
    viewportCalculator: ViewportCalculator?,
    viewportSizeProvider: () -> IntSize,
    edgeBandPx: Float,
    density: Float,
    session: ElementManipulationSession,
    textSession: TextSelectionGestureSession,
    placementSession: PlacementGestureSession,
    phase: PumpPhase = PumpPhase.SecondUnbounded,
    trackedId: PointerId,
    firstEvent: PointerEvent? = null,
    drawingCancel: DrawingCancelHooks,
    lassoController: LassoSelectionController? = null
): GestureState {
    var state = initial
    // 이미 받은 프레임 — 그리기 경로 핸드오프 · 첫 프레임 동시 두 손가락이 넘긴다. 첫 반복이 기다리지 않고 분류한다.
    var pending = firstEvent
    while (true) {
        // ⓐ 외부 소거 관측(값 비교 ∧ collapsed, 또는 세션 비활성) — 직전 프레임의
        //   [executeSelectionDragFrame] 가 이 플래그를 세웠다면, 새 포인터 이벤트를 기다리지
        //   않고 이 루프 상단에서 `GestureEvent.Cancel` 을 주입한다(이 검사가 그 유일한 주입처다).
        //   [textSession.lastChange] 는 그 마지막 프레임의 change 를 그대로 재사용한다(합성
        //   이벤트에는 새 포인터 change 가 없다) — null 이면(도달 불가, abort 이전에 반드시
        //   한 프레임 이상 처리됐어야 한다) 이 반복을 건너뛴다.
        //
        // ⓑ 가장자리 자동 스크롤 tick — [shouldTick] 이 성립하면(드래그 진행 중 ∧ armed ∧
        //   직전 포인터가 밴드 안) 실 이벤트를 [TextSelectionEdgeScroll.TICK_MS] 로 race 시킨다.
        //   그 시간 안에 실 이벤트가 오면 ⓒ 와 동일하게 분류하고, 오지 않으면(tick) 직전 포인터
        //   위치로 합성한 [GestureEvent.PointerMove] 를 엔진에 재주입한다 — 엔진이 그 결과로
        //   [GestureState.SelectionDragging] 을 유지하며 [GestureAction.SelectionDragTo] 를
        //   산출하므로, 정지한 손가락에서도 매 tick 마다 같은 액션 실행 경로([executeActions] →
        //   [executeSelectionDragFrame])가 돈다(어댑터가 액션을 직접 합성하지 않는다).
        val change: PointerInputChange
        val event: PointerEvent?
        val gestureEvent: GestureEvent
        val pendingEvent = pending
        if (pendingEvent != null) {
            pending = null
            val classified = classifyGestureEvent(pendingEvent, trackedId)
            change = classified.first
            event = pendingEvent
            gestureEvent = classified.second
        } else if (textSession.aborted) {
            val lastChange = textSession.lastChange
            if (lastChange == null) {
                textSession.aborted = false
                continue
            }
            change = lastChange
            event = null
            gestureEvent = GestureEvent.Cancel
            textSession.aborted = false
        } else if (shouldTick(state, textSession, viewportSizeProvider(), edgeBandPx)) {
            val tickPointerPx = requireNotNull(textSession.lastPointerPx)
            val tickLastChange = requireNotNull(textSession.lastChange)
            val awaited = withTimeoutOrNull(TextSelectionEdgeScroll.TICK_MS) {
                awaitPointerEvent(PointerEventPass.Main)
            }
            if (awaited == null) {
                change = tickLastChange
                event = null
                gestureEvent = GestureEvent.PointerMove(tickPointerPx)
            } else {
                val classified = classifyGestureEvent(awaited, trackedId)
                change = classified.first
                event = awaited
                gestureEvent = classified.second
            }
        } else {
            val awaited = awaitPointerEvent(PointerEventPass.Main)
            val classified = classifyGestureEvent(awaited, trackedId)
            change = classified.first
            event = awaited
            gestureEvent = classified.second
        }

        if (BuildConfig.DEBUG && event != null && gestureEvent is GestureEvent.Cancel) {
            // 실 이벤트가 취소로 분류된 프레임 = 시스템 터치 취소(선택 드래그 abort 의 합성 Cancel 은 event == null).
            AndroidLogger.debug(TAG, "classify system cancel state=${state::class.simpleName}")
        }
        val transition = engine.process(state, gestureEvent, ctx)
        executeActions(
            actions = transition.actions,
            change = change,
            ctx = ctx,
            documentProvider = documentProvider,
            elementControllers = elementControllers,
            editorViewModel = editorViewModel,
            inputCoordinateResolver = inputCoordinateResolver,
            transformStateProvider = transformStateProvider,
            transformOriginScreenXProvider = transformOriginScreenXProvider,
            transformOriginScreenYProvider = transformOriginScreenYProvider,
            dpi = dpi,
            onTapDispatched = onTapDispatched,
            onTextSelectionDispatching = onTextSelectionDispatching,
            onTextSelectionDispatched = onTextSelectionDispatched,
            formulaAt = formulaAt,
            onFormulaTapped = onFormulaTapped,
            onSelectionChanging = onSelectionChanging,
            onViewportTransform = onViewportTransform,
            onTapOutsidePage = onTapOutsidePage,
            imeSessionActiveProvider = imeSessionActiveProvider,
            rotationSnapEnabled = rotationSnapEnabledProvider(),
            viewportCalculator = viewportCalculator,
            viewportSizeProvider = viewportSizeProvider,
            edgeBandPx = edgeBandPx,
            density = density,
            session = session,
            textSession = textSession,
            placementSession = placementSession,
            drawingCancel = drawingCancel,
            trackedId = trackedId,
            lassoController = lassoController,
            event = event
        )
        state = transition.newState

        // 종료조건 SSoT — Idle 도달은 무조건 종료, 첫 펌프(FirstDeadlineBounded)는 SingleTouch
        // 이탈 즉시 반환(drag / pan / zoom 은 deadline 밖 둘째 펌프가 이어 처리한다 — long-press
        // deadline 이 drag 를 time-box 하지 않도록).
        if (shouldExitPump(state, phase)) {
            return state
        }
    }
}

/**
 * Stylus / Eraser / Touch + fingerAsPenEnabled 입력의 손글씨 stroke 본문.
 *
 * EditorInputLayer(stroke 경로) 가 손글씨 stroke 본문을 흡수하며, ERASER 는 per-frame
 * eraseStrokeElementsAt 로 결선한다. 지우개 입력(스타일러스 지우개 끝 · 측면 버튼을 누른 스타일러스)은 호출자가 지우개 끝
 * 설정을 [penConfig] 로 넘겨 ERASER 분기로 온다.
 *
 * # 본문 흡수 path — PEN / PRESSURE_PEN / HIGHLIGHTER
 *
 * 1. **first hit + 시작 게이트** — inputCoordinateResolver.screenPixelToPageLocalEMU 위임. hit
 *    miss 시 gesture 종료. hit 이 성립해도 그 지점이 [isTapOutsidePageRect] 로 페이지 사각형
 *    밖이면 [onTapOutsidePage] 를 호출하고 gesture 를 종료한다 — 그리기·지우기 시작은 페이지
 *    사각형 안 down 에서만 일어난다. 이 게이트는 ERASER 분기 진입 **앞** 이라 지우개도 함께
 *    덮는다.
 * 2. **startLiveStroke** — firstHit.pageId(그린 band) 를 owner 로 각인 + first hit 의 page-local
 *    EMU + pressure 로 [HandwritingViewModel.startLiveStroke] dispatch (owner=band 각인).
 * 3. **drag / up loop** — awaitPointerEvent(Main pass) 추적:
 *    - **두 번째 손가락**(세는 Touch 포인터 2개 이상) — 손가락으로 그리는 중이면 시작 창([DrawingYieldWindow]) 안일 때만
 *      그리던 획을 여기서 취소하지 않고 [DrawPathEnd.YieldToViewport] 로 진행 상태([GestureState.Handwriting])와 그
 *      프레임을 돌려준다. 호출자의 엔진 펌프가 2-finger 승격의 `StrokeCancel` 로 획을 거두고 같은 gesture 를 viewport
 *      조작(pinch · pan)으로 잇는다. 창이 닫혔으면 그 손가락을 무시하고 획을 이어 그린다. 스타일러스 · 지우개 입력으로
 *      그리는 중에는 손가락을 세지 않는다(손바닥 · 손가락 둘 모두).
 *    - **시스템 터치 취소**([isSystemPointerCancel] — 손 뗌 판정보다 먼저 본다) →
 *      [HandwritingViewModel.cancelLiveStroke] + gesture 종료. 그리던 획을 버리고, 다음 터치는 새
 *      gesture 로 시작한다.
 *    - **손가락 펜 판정**([fingerPenJudge] non-null — 손가락 펜 켬의 손가락) — 시스템 취소 다음, 손 뗌 · drag 처리 앞에서
 *      프레임마다 판정을 갱신한다. 판정 대기 동안에는 다음 프레임을 long-press deadline 까지만 기다리고, 그 안에 오지 않으면
 *      long-press 다. tap · long-press 면 그리던 획을 거두고([HandwritingViewModel.withdrawLiveStroke] — 놓음이 아니다)
 *      [DrawPathEnd.Tap](손 뗌 프레임, 소비하지 않음) · [DrawPathEnd.LongPress] 를 돌려준다. 점이면 손 뗌 위치를 마지막 점으로
 *      더해 확정한다(정지 중 프레임이 없어 점이 하나뿐이면 [HandwritingViewModel.endLiveStroke] 가 버리므로). 잉크면 판정을
 *      끝내고 아래 처리를 잇는다. 잉크는 판정과 무관하게 down 에서 바로 그린다.
 *    - **입력 코루틴 취소**(pointerInput key 변경 · composition 이탈 — 위 어느 종료에도 닿지 않고 루프를 벗어남) →
 *      `finally` 의 [HandwritingViewModel.cancelLiveStroke] 로 그리던 획을 거둔다.
 *    - **drag** → [InputCoordinateResolver.screenPixelToOwnerPageLocalEMU](owner=firstHit.pageId)
 *      로 매 프레임 owner-local 로 사상해 절단 없이 continueLiveStroke 한다 — page 밖(음수 포함)
 *      좌표도 그대로 누적된다 — 문서 주축 범위 밖 프레임도 같다(보이지 않는 구간의 점도 누적해 밖으로
 *      나갔다 들어온 획 모양이 남는다). null(owner page 미발견)인 프레임만 건너뛴다. 표시(렌더
 *      clip)는 committed·프리뷰 모두 owner page 사각형으로 잘린다([InkPreviewLayer] clip).
 *    - **up** → [HandwritingViewModel.endLiveStroke] dispatch (penConfig.penType / color /
 *      baseWidth 인자 — target page 는 startLiveStroke 각인값만을 소비) + change.consume().
 *
 * # ERASER 분기
 *
 * [PenConfig.penType] 가 [PenType.ERASER] 인 경우 firstHit + 시작 게이트 통과 직후 ERASER path
 * 로 routing 한다. ERASER path 의 본문은 PEN / PRESSURE_PEN / HIGHLIGHTER path 와 완전히 분리되며
 * ([HandwritingViewModel.liveStroke] mutation 0 정합) 다음 동작을 수행한다:
 *
 * 1. **first frame 지우기 + updateEraserCursor** — firstHit 의 page-local EMU 좌표 + 반경([EraserSize.radiusEmu] —
 *    아래 "반경 산출") 을 **같은 입력 프레임의 인자**로 [HandwritingViewModel.eraseStrokeElementsAt] 과
 *    [HandwritingViewModel.updateEraserCursor] 에 넘겨 시각 커서를 실제 지우기와 완전 동치로 각인한다. 손가락 지우개(손가락
 *    펜 켬 — [fingerPenJudge] non-null)는 판정이 잉크 · 점으로 날 때까지 지우기를 쌓아 두고 커서만 갱신한다 — 잉크면 그
 *    프레임에, 점이면 손 뗌에서 입력 순서대로 지우고, tap · long-press · 창 안 두 번째 손가락 · 시스템 터치 취소 · 입력 코루틴
 *    취소에서는 버린다(tap · long-press 는 커서도 거두고 [DrawPathEnd.Tap] · [DrawPathEnd.LongPress] 로 넘긴다). 스타일러스 ·
 *    지우개 입력은 즉시 지운다. targetPageId 는 firstHit.pageId(지운 지점의 band) — eraser 좌표와 동일 page 를 겨냥한다.
 * 2. **drag loop** — awaitPointerEvent(Main pass) 추적. hit 이 targetPageId 와 같은 page 인
 *    프레임에만 [HandwritingViewModel.eraseStrokeElementsAt](per-frame line-circle hit-test — 손가락 지우개의 판정
 *    대기 동안은 쌓기)과 [HandwritingViewModel.updateEraserCursor] 를 같은 입력 프레임의 인자로 짝지어 호출한다.
 *    다른 page 면(owner band 이탈 프레임) 지우기·커서 갱신을 모두 건너뛰고(`hit == null` 과 동형
 *    skip) [HandwritingViewModel.clearEraserCursor] 로 커서만 숨긴다(직전 위치 잔상 대신 즉시
 *    숨김 — owner page-local 절대 EMU 계약 준수, 다른 page 의 page-local 좌표를 이 owner 의
 *    원점 위에 얹어 지우거나 그리는 결함 차단). 두 번째 손가락은 PEN path 와 같이 엔진에 넘긴다 —
 *    호출자의 펌프가 실행하는 `StrokeCancel` 이 라이브 상태와 지우개 커서를 거둔다.
 * 3. **up frame** — [HandwritingViewModel.cancelLiveStroke] + [HandwritingViewModel.clearEraserCursor]
 *    호출. [HandwritingViewModel.endLiveStroke] / [EditorCommand.AddOverlay] dispatch 0 — ERASER
 *    stroke 자체가 Document 에 추가되지 않음 (라인 지우개 의미 정합).
 * 4. **시스템 터치 취소 프레임**([isSystemPointerCancel]) — [HandwritingViewModel.cancelLiveStroke] 후
 *    gesture 종료. 커서는 ERASER 분기를 감싼 `finally` 의 [HandwritingViewModel.clearEraserCursor] 가
 *    내린다. 쌓아 둔 지우기는 버리고, 이미 지운 획(스타일러스 · 지우개 입력의 즉시 지우기, 손가락 지우개는 판정이 잉크로 난
 *    뒤의 지우기)은 되살리지 않는다 — 아래 "문지르기 끝 확정" 으로 이 문지르기의 한 단위로 남는다.
 * 5. **문지르기 끝 확정** — ERASER 분기를 감싼 `finally` 가 커서 정리 뒤 [HandwritingViewModel.endErasing] 을 부른다. 손 뗌 ·
 *    시스템 터치 취소 · 두 번째 손가락 양보 · 손가락 펜 tap · long-press · 입력 코루틴 취소 모두 이 `finally` 를 지나므로, 어느
 *    경로로 끝나든 이 문지르기에서 지운 획 전체가 Undo 1 단위로 확정된다(ADR-0297). 지운 획이 없으면 아무 일도 없다.
 *
 * **반경 산출**: [EraserSize.radiusEmu]`(penConfig.baseWidth, 필압?)` — 지우개 크기 값(pt)에서 반경을 내는
 * 산식은 [EraserSize] 하나다. 필압 반영([PenConfig.eraserPressureEnabled])이 꺼져 있으면 필압을 넘기지 않아
 * 제스처 내내 같은 값이고, 켜져 있으면 프레임마다 그 프레임의 필압으로 한 번 계산한다. 어느 쪽이든 한 프레임에서
 * 계산한 값을 지우기와 시각 커서([com.starpiece.docunote.application.viewmodel.EraserCursorState.radiusEmu])
 * 둘 다에 넘긴다(시각=히트 동일 값). 획 잉크 두께만큼의 판정 여유는 지우기 함수 안에서 더한다.
 *
 * **liveStroke 갱신 0, eraserCursor 는 갱신됨**: ERASER path 는 [HandwritingViewModel.startLiveStroke] /
 * [HandwritingViewModel.continueLiveStroke] / [HandwritingViewModel.endLiveStroke] 를 호출하지
 * 않으므로 [HandwritingViewModel.liveStroke] state 는 ERASER stroke 동안 `null` 보존(진행 중
 * stroke 없음)이나, [HandwritingViewModel.eraserCursor] state 는 drag 진행 중 시각 피드백을 위해
 * 위 1~4 의 흐름으로 갱신된다.
 *
 * **정합** — eraseStrokeElementsAt / updateEraserCursor 의 좌표 인자는 page-local EMU
 * (firstHit.point.x / firstHit.point.y / hit.point.x / hit.point.y) — screen · content pixel 사용 0.
 * eraserRadius 도 EMU 단위([EraserSize.radiusEmu] 가 pt → EMU 를 맡는다).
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
 * @param documentProvider 현재 [Document] 를 제공하는 lambda. 호출 시점 평가 — leaf 인자 위치에서만
 *   `documentProvider()` 로 역참조하고 지역 고정하지 않는다.
 * @param penConfig 현재 [PenConfig] (penType / color / baseWidth 의 source — penType=ERASER
 *   감지 후 ERASER path 분기).
 * @param handwritingViewModel [HandwritingViewModel] 인스턴스.
 * @param inputCoordinateResolver [InputCoordinateResolver] 인스턴스.
 * @param transformStateProvider 현재 [TransformState] 를 제공하는 lambda (snapshot
 *   `transformState: TransformState` 인자 대신 매 호출 fresh read 를 보장). [InputCoordinateResolver.screenPixelToPageLocalEMU] 의 inverse
 *   transform 결선을 매 호출 fresh read 로 보장 — closure 안 capture 된 stale snapshot 차단.
 *   본 helper 안 firstHit + drag loop 의 두 호출 site 에 lambda
 *   자체가 cascading 되며, [InputCoordinateResolver.screenPixelToPageLocalEMU] 본문 첫 줄에서
 *   `transformStateProvider()` invoke 가 fresh TransformState 를 산출.
 * @param transformOriginScreenXProvider 화면 변환 layer pivot X in screen pixels
 *   (Px = viewportWidth / 2) 의 fresh read lambda. 본 helper 안 firstHit + drag loop 의 두 호출
 *   site 에 lambda 자체가 cascading — [InputCoordinateResolver.screenPixelToPageLocalEMU] 가
 *   [TransformState.screenToContent] inverse pivot 에 직접 공급.
 * @param transformOriginScreenYProvider 화면 변환 layer pivot Y in screen pixels
 *   (Py = viewportHeight / 2) 의 fresh read lambda. 본 helper 안 firstHit + drag loop 의 두 호출
 *   site 에 lambda 자체가 cascading — [InputCoordinateResolver.screenPixelToPageLocalEMU] 가
 *   [TransformState.screenToContent] inverse pivot 에 직접 공급.
 * @param dpi content space pixel ↔ EMU 변환의 dpi.
 * @param onTapOutsidePage first hit 이 페이지 사각형 밖(시작 게이트)일 때 호출되는 callback — 호출자가
 *   IME 세션 비활성화를 수행한다(editor Spec §24.5 여백 tap ① 과 같은 처분). ERASER 를 포함한
 *   모든 penType 이 이 게이트를 공유한다.
 * @param touchSlop touch slop(화면 px) — 손가락으로 그릴 때 시작 창([DrawingYieldWindow])의 이동 한도.
 * @param fingerPenJudge 손가락 펜 켬의 손가락이면 그 판정 추적기, 그 밖(스타일러스 · 지우개 입력)은 null — null 이면 판정 없이
 *   그린다.
 * @return 끝난 사유 — 시작 창 안에 닿은 두 번째 손가락(세는 Touch 포인터 2개 이상)이면 [DrawPathEnd.YieldToViewport],
 *   손가락 펜 판정이 tap · long-press 면 [DrawPathEnd.Tap] · [DrawPathEnd.LongPress], 그 밖은 [DrawPathEnd.Finished].
 */
private suspend fun AwaitPointerEventScope.runStrokePath(
    firstDown: androidx.compose.ui.input.pointer.PointerInputChange,
    documentProvider: () -> Document,
    penConfig: PenConfig,
    handwritingViewModel: HandwritingViewModel,
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float,
    dpi: Float,
    touchSlop: Float,
    onTapOutsidePage: () -> Unit,
    fingerPenJudge: FingerPenJudge?
): DrawPathEnd {
    // first hit + 시작 게이트 — 그리기 시작점의 공통 해상([resolveDrawingStart]). 페이지 사각형 밖 down 은 그리기 · 지우기를
    //   시작하지 않는다(ERASER 분기 진입 앞이므로 지우개도 함께 덮인다 — 여백 tap ① 과 같은 처분).
    val firstHit: PageLocalHit = resolveDrawingStart(
        firstDown = firstDown,
        documentProvider = documentProvider,
        inputCoordinateResolver = inputCoordinateResolver,
        transformStateProvider = transformStateProvider,
        transformOriginScreenXProvider = transformOriginScreenXProvider,
        transformOriginScreenYProvider = transformOriginScreenYProvider,
        dpi = dpi,
        onTapOutsidePage = onTapOutsidePage,
        logLabel = "runStrokePath penType=${penConfig.penType}"
    ) ?: return DrawPathEnd.Finished

    // ============================================================================
    // PenType.ERASER 분기 — 라인 지우개
    //   per-frame eraseStrokeElementsAt + updateEraserCursor/clearEraserCursor 결선
    //
    // ERASER path 는 startLiveStroke / continueLiveStroke / endLiveStroke / AddOverlay
    // dispatch 0 (mutation 0 정합) — 같은 owner band 프레임마다 eraseStrokeElementsAt(손가락 지우개의 판정 대기 동안은
    // 쌓았다가 판정이 잉크 · 점이면 재생) + updateEraserCursor 쌍 / 이탈 프레임·up·2-finger 는 clearEraserCursor 만 수행(이탈 프레임은
    // 지우기도 건너뛴다). liveStroke state 는 `null` 보존(진행 중 stroke 없음), eraserCursor
    // state 는 시각 피드백을 위해 갱신된다.
    // ============================================================================
    if (penConfig.penType == PenType.ERASER) {
        // 취소 안전 clear — `pointerInput` key(fingerAsPenEnabled / inputMode / penConfig /
        //   elementControllers / 페이지 배열 축) 가 drag 중 바뀌면 awaitEachGesture coroutine 이 self-cancel 되며
        //   본문의 up / 두 번째 손가락 / 밴드 이탈 clear 지점에 도달하지 못한다. [InkPreviewLayer] 는
        //   always-on placement 라 그 상태가 그대로 계속 그려지므로(커서 원 잔상), 정상 종료·취소
        //   무관하게 finally 로 커서를 내린다. clearEraserCursor 는 StateFlow 대입뿐이라 취소된
        //   coroutine 안에서도 안전하며, 정상 경로의 중복 호출도 무해하다(idempotent).
        //   같은 finally 가 문지르기 끝을 알린다(endErasing — ADR-0297) — 손 뗌 · 시스템 취소 · 양보 · tap · long-press ·
        //   코루틴 취소 어느 끝이든 이 문지르기에서 지운 획을 Undo 1 단위로 확정한다(되살리지 않는다). 동기 엔진 호출이라 취소된
        //   coroutine 안에서도 안전하다.
        return try {
            runEraserPath(
                firstDown = firstDown,
                firstHit = firstHit,
                documentProvider = documentProvider,
                penConfig = penConfig,
                handwritingViewModel = handwritingViewModel,
                inputCoordinateResolver = inputCoordinateResolver,
                transformStateProvider = transformStateProvider,
                transformOriginScreenXProvider = transformOriginScreenXProvider,
                transformOriginScreenYProvider = transformOriginScreenYProvider,
                dpi = dpi,
                touchSlop = touchSlop,
                fingerPenJudge = fingerPenJudge
            )
        } finally {
            handwritingViewModel.clearEraserCursor()
            handwritingViewModel.endErasing()
        }
    }

    // PEN / PRESSURE_PEN / HIGHLIGHTER path.
    // owner=band 각인 — stroke 를 그린 page(firstHit.pageId)가 곧 owner (geometry 를 표현한 band 와
    //   owner 일치). PointEMU.x/y (Long EMU) → StrokePoint(x: Long, y: Long, ...) 직접 정합 —
    //   narrow conversion 0.
    handwritingViewModel.startLiveStroke(
        ownerPageId = firstHit.pageId,
        point = StrokePoint(
            x = firstHit.point.x,
            y = firstHit.point.y,
            pressure = firstDown.pressure.coerceIn(0.0f, 1.0f)
        )
    )

    if (BuildConfig.DEBUG) {
        AndroidLogger.debug(
            TAG,
            "runStrokePath startLiveStroke: pageId=${firstHit.pageId.raw}, " +
                "pageLocalEMU=(${firstHit.point.x}, ${firstHit.point.y})"
        )
    }

    // drag / up loop.
    // 손 뗌 · 시스템 터치 취소 · 두 번째 손가락 핸드오프 어느 것으로도 끝나지 않고 루프를 벗어나면(입력 코루틴 취소 —
    //   pointerInput key 변경 · composition 이탈) 그리던 획을 거둔다.
    var settled = false
    val startWindow = DrawingStartWindow(firstDown, touchSlop)
    // 마지막으로 더한 점의 필압 — 손가락 펜 판정이 점이면 손 뗌 위치를 이 필압으로 더한다(손 뗌 프레임의 필압은 0 일 수 있다).
    var lastPressure = firstDown.pressure.coerceIn(0.0f, 1.0f)

    // [change] 위치를 owner(firstHit.pageId) 기준 page-local EMU 로 매 프레임 무clamp 연장 —
    //   band 재해석 없음(ADR-0010). page 밖(음수 포함) 좌표도 절단 없이 그대로 누적되며,
    //   표시만 owner page 사각형으로 잘린다(committed clip / 프리뷰 clip).
    //   drag move 좌표 = screen space (zoomed) → 본문 첫 줄 `transformStateProvider()` /
    //   `transformOriginScreenXProvider()` / `transformOriginScreenYProvider()` invoke fresh
    //   read → screen-px pivot (Px/Py) 로 inverse transform 정확 적용 (gesture 진행 중 zoom
    //   anchor 변화 시점에도 closure stale capture 차단).
    fun appendPoint(change: PointerInputChange, pressure: Float) {
        val ownerLocal = inputCoordinateResolver.screenPixelToOwnerPageLocalEMU(
            document = documentProvider(),
            screenX = change.position.x,
            screenY = change.position.y,
            ownerPageId = firstHit.pageId,
            dpi = dpi,
            transformStateProvider = transformStateProvider,
            transformOriginScreenXProvider = transformOriginScreenXProvider,
            transformOriginScreenYProvider = transformOriginScreenYProvider
        )
        if (ownerLocal != null) {
            // PointEMU.x/y (Long EMU) → StrokePoint(x: Long, y: Long, ...) 직접 정합 — narrow conversion 0.
            handwritingViewModel.continueLiveStroke(StrokePoint(x = ownerLocal.x, y = ownerLocal.y, pressure = pressure))
        }
        // null (owner page 미발견) 인 프레임만 누적 skip — 문서 주축 범위 밖 프레임도 owner 기준 좌표로
        //   누적된다(보이지 않는 구간도 획 모양을 잃지 않는다).
    }

    try {
        while (true) {
            // 손가락 펜 판정 대기 중이면 다음 프레임을 long-press deadline 까지만 기다린다 — 오지 않으면 정지 hold 의 long-press:
            //   그리던 획을 거두고(놓음이 아니다) 엔진의 타임아웃으로 넘긴다.
            val event = if (fingerPenJudge != null && fingerPenJudge.pending) {
                withTimeoutOrNull(fingerPenJudge.remainingMillis()) { awaitPointerEvent(PointerEventPass.Main) }
            } else {
                awaitPointerEvent(PointerEventPass.Main)
            }
            if (event == null) {
                fingerPenJudge?.onDeadline()
                handwritingViewModel.withdrawLiveStroke()
                if (BuildConfig.DEBUG) {
                    AndroidLogger.debug(TAG, "runStrokePath fingerPen long-press: withdraw ${fingerPenJudge?.describe()}")
                }
                settled = true
                return DrawPathEnd.LongPress
            }
            val windowOpen = startWindow.observe(event.trackedChange(firstDown.id))
            val pressedCount = event.countedTouchCount(firstDown.id)

            // 두 번째 손가락(세는 Touch 포인터 2개 이상 — 스타일러스 · 지우개 입력 추적이면 0) → 시작 창 안이면 그리던 획과
            //   이 프레임을 엔진에 넘긴다. 획은 여기서 취소하지 않는다 — 엔진의 2-finger 승격이 낸 StrokeCancel 을 호출자의
            //   펌프가 실행하고, 같은 gesture 가 viewport 조작(pinch · pan)으로 이어진다. 창이 닫혔으면 그 손가락을 무시하고
            //   이 프레임을 그리기 프레임으로 처리한다 — 그리던 획을 빼앗지 않는다.
            if (pressedCount >= 2 && !windowOpen) {
                startWindow.noteIgnored("runStrokePath")
            }
            if (pressedCount >= 2 && windowOpen) {
                if (BuildConfig.DEBUG) {
                    AndroidLogger.debug(TAG, "runStrokePath yield: 2-finger detected mid-stroke ${startWindow.describe()}")
                }
                settled = true
                return DrawPathEnd.YieldToViewport(event)
            }

            // 시스템 터치 취소 → 그리던 획을 버리고 gesture 종료. 손 뗌 판정(changedToUp — 미소비 떨어짐만 본다)
            //   보다 먼저 본다 — 그러지 않으면 이 프레임이 이동으로 처리되어 획이 끝나지 않은 채 남고, 다음 터치가
            //   그 획에 이어 붙는다.
            if (event.isSystemPointerCancel()) {
                handwritingViewModel.cancelLiveStroke()
                if (BuildConfig.DEBUG) {
                    AndroidLogger.debug(TAG, "runStrokePath cancelLiveStroke: system pointer cancel")
                }
                settled = true
                return DrawPathEnd.Finished
            }

            // 추적 포인터(첫 down) — 함께 눌린 다른 포인터(손바닥 등)의 위치가 섞이지 않는다.
            val change = event.trackedChange(firstDown.id)

            // 손가락 펜 판정 — 판정 대기 중일 때만 갱신한다. tap · long-press 면 그리던 획을 거두고 넘긴다(tap 은 손 뗌 프레임을
            //   소비하지 않은 채 — 소비된 떨어짐은 호출자 펌프가 시스템 취소로 분류한다). 점은 아래 손 뗌 처리에서 확정한다.
            val verdict = fingerPenJudge?.let { if (it.pending) it.observe(change) else it.verdict }
            if (verdict == FingerPenTouch.Verdict.TAP || verdict == FingerPenTouch.Verdict.LONG_PRESS) {
                handwritingViewModel.withdrawLiveStroke()
                if (BuildConfig.DEBUG) {
                    AndroidLogger.debug(TAG, "runStrokePath fingerPen $verdict: withdraw ${fingerPenJudge?.describe()}")
                }
                settled = true
                return if (verdict == FingerPenTouch.Verdict.TAP) DrawPathEnd.Tap(event) else DrawPathEnd.LongPress
            }

            if (change.changedToUp()) {
                // 손가락 펜 점 — 정지 중 프레임이 없었으면 점이 하나뿐이라 확정에서 버려진다. 손 뗌 위치를 마지막 점으로 더한다.
                if (verdict == FingerPenTouch.Verdict.DOT) {
                    appendPoint(change, lastPressure)
                }
                // up — endLiveStroke. target page 는 startLiveStroke 각인값(owner)만을 소비한다 —
                //   호출자가 별도 pageId 를 전달하지 않으므로 각인된 상태와 어긋나는 제3의 owner 표면이
                //   타입 수준에서 성립하지 않는다.
                handwritingViewModel.endLiveStroke(
                    penType = penConfig.penType,
                    color = penConfig.color,
                    baseWidth = penConfig.baseWidth
                )
                if (BuildConfig.DEBUG) {
                    AndroidLogger.debug(
                        TAG,
                        "runStrokePath endLiveStroke: ownerPageId=${firstHit.pageId.raw}, " +
                            "penType=${penConfig.penType}"
                    )
                }
                change.consume()
                settled = true
                return DrawPathEnd.Finished
            } else {
                // drag — owner 기준 page-local EMU 로 연장([appendPoint]).
                lastPressure = change.pressure.coerceIn(0.0f, 1.0f)
                appendPoint(change, lastPressure)
                change.consume()
            }
        }
    } finally {
        if (!settled) {
            handwritingViewModel.cancelLiveStroke()
        }
    }
}

/**
 * 그리기 시작점 해상 — 첫 down 을 page-local EMU 로 옮기고(어느 페이지에도 닿지 않으면 null), 그 점이 페이지 사각형 밖(교차축
 * 회색)이면 [onTapOutsidePage] 를 부르고 null 이다(여백 tap ① 과 같은 처분). 손글씨 · 지우개 · 올가미 경로가 함께 쓰는 시작
 * 게이트다 — 그 지점의 페이지가 그 그리기의 소유 페이지가 된다. 올가미 경로는 [onTapOutsidePage] 로 회색 여부만 기록하고 처분은
 * 두 번째 손가락이 올 수 있는 동안 미룬다([awaitOutsideStartOrSettle]).
 *
 * 변환은 [InputCoordinateResolver.screenPixelToPageLocalEMU] 가 호출 시점의 변환 상태 · pivot 을 fresh read 해 한다(closure 의
 * stale capture 없음).
 *
 * @param logLabel DEBUG 로그의 경로 이름.
 * @return 시작점(소유 페이지 + page-local EMU), 시작하지 않으면 null.
 */
private fun resolveDrawingStart(
    firstDown: PointerInputChange,
    documentProvider: () -> Document,
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float,
    dpi: Float,
    onTapOutsidePage: () -> Unit,
    logLabel: String
): PageLocalHit? {
    val firstHit = inputCoordinateResolver.screenPixelToPageLocalEMU(
        document = documentProvider(),
        screenX = firstDown.position.x,
        screenY = firstDown.position.y,
        dpi = dpi,
        transformStateProvider = transformStateProvider,
        transformOriginScreenXProvider = transformOriginScreenXProvider,
        transformOriginScreenYProvider = transformOriginScreenYProvider
    )
    if (firstHit == null) {
        // 어느 page 에도 hit 안 함 (cumulative content 영역 밖) — gesture 종료.
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(
                TAG,
                "$logLabel: firstHit miss at content (${firstDown.position.x}, ${firstDown.position.y}) — gesture 종료"
            )
        }
        return null
    }
    if (isTapOutsidePageRect(documentProvider, inputCoordinateResolver, firstHit.pageId, firstDown.position.x, firstDown.position.y, dpi, transformStateProvider, transformOriginScreenXProvider, transformOriginScreenYProvider)) {
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(
                TAG,
                "$logLabel: start gated (outside page rect) at content " +
                    "(${firstDown.position.x}, ${firstDown.position.y}) — 여백 tap ① 처분"
            )
        }
        onTapOutsidePage()
        return null
    }
    return firstHit
}

/**
 * 올가미 경로 — 첫 down 의 페이지를 소유 페이지로 삼아 경로 점을 그 페이지 기준 page-local EMU 로 매 프레임 무clamp 누적하고(페이지
 * 밖으로 이어 그릴 수 있다 — 손글씨 경로와 같은 사상), 진행 중 경로를 [LassoSelectionController.updateLassoPath] 로 미리보기에
 * 낸다. 손을 떼면 [LassoSelectionController.selectByLasso] 로 고른다.
 *
 * - 시작: [resolveDrawingStart] — 페이지 밖(회색) · 문서 밖에서 시작하면 선택을 모두 풀고(아무것도 고르지 않은 올가미) 회색이면 IME 도
 *   끈다. 손가락이면 그 처분을 시작 창 동안 미룬다([awaitOutsideStartOrSettle]) — 창 안에 두 번째 손가락이 오면 처분 없이 viewport 로.
 * - 작은 올가미: 손 뗄 때 화면 px 경로 길이가 touch slop 이하이면 고르지 않고 선택을 모두 푼다(탭과 같다).
 * - 손가락([fingerPenJudge] 있음): 판정이 tap · 점이면 작은 올가미와 같고, 정지 long-press 면 경로를 거두고 [onLongPress](소유 페이지 ·
 *   첫 점)를 부른 뒤 손 뗄 때까지 이 gesture 의 나머지 이벤트를 흡수한다. 스타일러스는 판정이 없다(길게 눌러도 메뉴 없음).
 * - 두 번째 손가락: 시작 창 안이면 [DrawPathEnd.YieldToViewport] — 엔진의 2-finger 승격이 낸 `LassoCancel` 이 경로를 거둔다.
 *   올가미의 시작 창은 시간만 본다([DrawingYieldWindow.isOpenForLasso]) — 첫 손가락이 slop 을 넘어 그리기 시작했어도 창 안이면 넘긴다.
 * - 시스템 터치 취소 · 입력 코루틴 취소: 경로를 거두고 고르지 않는다.
 *
 * @param lassoKindsProvider 손 뗄 때 읽는 종류 필터.
 * @param onLongPress 손가락 정지 long-press — 소유 페이지와 첫 점(page-local EMU).
 * @return [DrawPathEnd.YieldToViewport] 또는 [DrawPathEnd.Finished].
 */
private suspend fun AwaitPointerEventScope.runLassoPath(
    firstDown: PointerInputChange,
    documentProvider: () -> Document,
    lassoController: LassoSelectionController,
    lassoKindsProvider: () -> Set<LassoKind>,
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float,
    dpi: Float,
    touchSlop: Float,
    onTapOutsidePage: () -> Unit,
    fingerPenJudge: FingerPenJudge?,
    onLongPress: (PageId, PointEMU) -> Unit
): DrawPathEnd {
    var outsidePage = false
    val firstHit = resolveDrawingStart(
        firstDown = firstDown,
        documentProvider = documentProvider,
        inputCoordinateResolver = inputCoordinateResolver,
        transformStateProvider = transformStateProvider,
        transformOriginScreenXProvider = transformOriginScreenXProvider,
        transformOriginScreenYProvider = transformOriginScreenYProvider,
        dpi = dpi,
        // 게이트는 처분하지 않고 회색 여부만 기록한다 — 처분은 두 번째 손가락이 올 수 있는 동안 미룬다.
        onTapOutsidePage = { outsidePage = true },
        logLabel = "runLassoPath"
    ) ?: return awaitOutsideStartOrSettle(firstDown, touchSlop) {
        if (outsidePage) onTapOutsidePage()
        lassoController.selectNothing()
    }
    val owner = firstHit.pageId
    val points = ArrayList<PointEMU>().apply { add(firstHit.point) }
    var screenLength = 0f
    var lastScreen = firstDown.position
    lassoController.updateLassoPath(LassoPathState(owner, points.toList()))

    var settled = false
    val startWindow = DrawingStartWindow(firstDown, touchSlop, slopCloses = false)

    fun withdraw() {
        lassoController.updateLassoPath(null)
    }

    try {
        while (true) {
            // 손가락 판정 대기 중이면 다음 프레임을 long-press deadline 까지만 기다린다 — 오지 않으면 정지 hold 의 long-press.
            val event = if (fingerPenJudge != null && fingerPenJudge.pending) {
                withTimeoutOrNull(fingerPenJudge.remainingMillis()) { awaitPointerEvent(PointerEventPass.Main) }
            } else {
                awaitPointerEvent(PointerEventPass.Main)
            }
            if (event == null) {
                fingerPenJudge?.onDeadline()
                withdraw()
                settled = true
                if (BuildConfig.DEBUG) {
                    AndroidLogger.debug(TAG, "runLassoPath long-press: owner=${owner.raw} point=${firstHit.point}")
                }
                onLongPress(owner, firstHit.point)
                absorbUntilUp(firstDown)
                return DrawPathEnd.Finished
            }
            val windowOpen = startWindow.observe(event.trackedChange(firstDown.id))
            val pressedCount = event.countedTouchCount(firstDown.id)
            if (pressedCount >= 2 && !windowOpen) {
                startWindow.noteIgnored("runLassoPath")
            }
            if (pressedCount >= 2 && windowOpen) {
                settled = true
                return DrawPathEnd.YieldToViewport(event)
            }
            if (event.isSystemPointerCancel()) {
                withdraw()
                settled = true
                return DrawPathEnd.Finished
            }

            val change = event.trackedChange(firstDown.id)
            val verdict = fingerPenJudge?.let { if (it.pending) it.observe(change) else it.verdict }
            if (verdict == FingerPenTouch.Verdict.LONG_PRESS) {
                withdraw()
                settled = true
                onLongPress(owner, firstHit.point)
                absorbUntilUp(firstDown)
                return DrawPathEnd.Finished
            }

            if (change.changedToUp()) {
                withdraw()
                val small = verdict == FingerPenTouch.Verdict.TAP || verdict == FingerPenTouch.Verdict.DOT ||
                    screenLength <= touchSlop
                if (small) {
                    lassoController.selectNothing()
                } else {
                    val outcome = lassoController.selectByLasso(owner, points, lassoKindsProvider())
                    if (BuildConfig.DEBUG) {
                        AndroidLogger.debug(
                            TAG,
                            "runLassoPath select: owner=${owner.raw} points=${points.size} lengthPx=$screenLength outcome=$outcome"
                        )
                    }
                }
                change.consume()
                settled = true
                return DrawPathEnd.Finished
            }

            val ownerLocal = inputCoordinateResolver.screenPixelToOwnerPageLocalEMU(
                document = documentProvider(),
                screenX = change.position.x,
                screenY = change.position.y,
                ownerPageId = owner,
                dpi = dpi,
                transformStateProvider = transformStateProvider,
                transformOriginScreenXProvider = transformOriginScreenXProvider,
                transformOriginScreenYProvider = transformOriginScreenYProvider
            )
            if (ownerLocal != null) {
                points += ownerLocal
                lassoController.updateLassoPath(LassoPathState(owner, points.toList()))
            }
            screenLength += (change.position - lastScreen).getDistance()
            lastScreen = change.position
            change.consume()
        }
    } finally {
        if (!settled) withdraw()
    }
}

/**
 * 올가미의 시작 게이트를 통과하지 못한 down(페이지 밖 회색 · 문서 밖)의 처분 [settle] — 손가락이면 올가미 시작 창
 * ([DrawingYieldWindow.isOpenForLasso]) 동안 미룬다. 첫 down 프레임에는 포인터가 하나라 두 손가락 확대 · 이동인지 아직 알 수 없다 —
 * 곧바로 처분하면 회색에서 시작한 두 손가락 조작이 선택을 잃는다.
 *
 * - 창 안에 세는 Touch 가 둘 이상: [DrawPathEnd.YieldToViewport] — 처분하지 않는다(엔진 승격이 viewport 조작으로 잇는다).
 * - 추적 포인터 손 뗌(tap): [settle] 뒤 [DrawPathEnd.Finished].
 * - 창이 닫힘(시간 — 입력 프레임으로 잰다): [settle] 뒤 [DrawPathEnd.Finished]. 이 프레임은 소비하지 않는다 — 남은 포인터는 다음
 *   프레임부터 잔여 대기가 받는다.
 * - 시스템 터치 취소: 처분 없이 [DrawPathEnd.Finished](취소는 처분하지 않는다).
 * - 스타일러스 · 그 밖 포인터: 두 손가락 판정이 없으므로 곧바로 [settle].
 *
 * 회색 · 문서 밖에서는 올가미 점을 쌓지 않는다.
 */
private suspend fun AwaitPointerEventScope.awaitOutsideStartOrSettle(
    firstDown: PointerInputChange,
    touchSlop: Float,
    settle: () -> Unit
): DrawPathEnd {
    val window = DrawingStartWindow(firstDown, touchSlop, slopCloses = false)
    if (!window.applies) {
        logOutsideStart("settle(reason=nonTouch)")
        settle()
        return DrawPathEnd.Finished
    }
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Main)
        val open = window.observe(event.trackedChange(firstDown.id))
        if (event.countedTouchCount(firstDown.id) >= 2 && open) {
            logOutsideStart("yield")
            return DrawPathEnd.YieldToViewport(event)
        }
        if (event.isSystemPointerCancel()) {
            logOutsideStart("cancel")
            return DrawPathEnd.Finished
        }
        val change = event.trackedChange(firstDown.id)
        if (change.changedToUp()) {
            logOutsideStart("settle(reason=up)")
            settle()
            change.consume()
            return DrawPathEnd.Finished
        }
        if (!open) {
            logOutsideStart("settle(reason=window)")
            settle()
            return DrawPathEnd.Finished
        }
        change.consume()
    }
}

private fun logOutsideStart(outcome: String) {
    if (BuildConfig.DEBUG) {
        AndroidLogger.debug(TAG, "runLassoPath outside start: $outcome")
    }
}

/** 추적 포인터를 뗄 때까지 이 gesture 의 이벤트를 흡수한다(소비) — 올가미의 long-press 뒤 남은 끌기가 아무것도 하지 않게. */
private suspend fun AwaitPointerEventScope.absorbUntilUp(firstDown: PointerInputChange) {
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Main)
        val change = event.trackedChange(firstDown.id)
        event.changes.forEach { it.consume() }
        if (change.changedToUp() || event.isSystemPointerCancel() || event.changes.none { it.pressed }) return
    }
}

/**
 * [PenType.ERASER] 입력의 per-frame line-eraser 본문.
 *
 * caller([runStrokePath])가 first hit 직후 페이지 사각형 밖 down 을 시작 게이트로 걸러낸
 * 뒤에만 진입한다 — 본 함수 자체는 그 판정을 반복하지 않는다.
 *
 * # 책임
 *
 * 라인 지우개 (per-frame `eraseStrokeElementsAt` 호출) + 시각 커서(per-frame
 * `updateEraserCursor` / `clearEraserCursor` 호출) 를 결선한다. ERASER path 는
 * [HandwritingViewModel.startLiveStroke] / [HandwritingViewModel.continueLiveStroke] /
 * [HandwritingViewModel.endLiveStroke] / [EditorCommand.AddOverlay] dispatch 를 수행하지 않는다
 * (mutation 0 정합) — Document 에 ERASER stroke 가 추가되지 않으며, [HandwritingViewModel.liveStroke]
 * state 도 `null`(진행 중 stroke 없음)로 보존된다. [HandwritingViewModel.eraserCursor] state 는
 * 시각 피드백을 위해 이 함수가 직접 갱신한다.
 *
 * # 본문
 *
 * 1. **targetPageId 결정** — firstHit.pageId(지운 지점의 band, drag 내내 고정). eraser
 *    좌표(firstHit.point)와 동일 page 를 겨냥해 owner≠band 시 잘못된 page 의 stroke 를 지우는
 *    결함을 소거한다.
 * 2. **반경 산출** — 지역 함수 `radiusFor(pressure)` = [EraserSize.radiusEmu]`(penConfig.baseWidth,
 *    필압 반영이 켜져 있으면 pressure, 아니면 null)`. 프레임마다 한 번 부르고 그 값을 지우기·커서 둘 다에 넘긴다.
 * 3. **first frame 지우기 + updateEraserCursor** — firstHit 의 page-local EMU 좌표 + `radiusFor(firstDown.pressure)` 를
 *    같은 입력 프레임의 인자로 지우기와 커서에 넘긴다(targetPageId 는 firstHit.pageId 와 항상 같으므로 첫 프레임은 이탈
 *    판정이 없다). **손가락 지우개의 지연** — 손가락 펜 켬의 손가락이면([fingerPenJudge] non-null) 판정이 나기 전까지
 *    (중심 · 반경)을 입력 순서대로 쌓기만 하고 커서는 갱신한다. 판정이 잉크(slop 을 넘음)로 난 프레임(이 프레임의 hit 와
 *    무관) · 점(조금 길게 누른 뒤 손 뗌)으로 난 손 뗌에서 쌓인 순서대로 지운다(재생). tap · long-press 판정이면 버리고
 *    커서를 거둔다(놓음이 아니다 — [HandwritingViewModel.withdrawEraserCursor]). 시작 창 안 두 번째 손가락 · 시스템 터치
 *    취소(재생보다 먼저 본다) · 입력 코루틴 취소에서도 버린다 — 두 손가락을 함께 대면 아무것도 지우지 않는다. 시작 창이
 *    닫히는 것만으로는 재생하지 않는다. 스타일러스 · 지우개 입력은 첫 프레임부터 즉시 지운다.
 * 4. **drag / up loop** — awaitPointerEvent(Main pass) 추적:
 *    - **판정 대기 중 프레임 대기** — long-press deadline 까지만 기다리고, 오지 않으면 쌓아 둔 지우기를 버리고 커서를 거둔 뒤
 *      [DrawPathEnd.LongPress] 를 돌려준다.
 *    - **두 번째 손가락**(세는 Touch 포인터 2개 이상 — 손가락으로 지우는 중이면 시작 창 안일 때만) → 쌓아 둔 지우기를
 *      버리고 [DrawPathEnd.YieldToViewport] 로 진행 상태와 그 프레임을 돌려준다. 창이 닫혔으면 그 손가락을 무시하고 계속
 *      지운다. 호출자의 엔진 펌프가 `StrokeCancel`([HandwritingViewModel.cancelLiveStroke] +
 *      [HandwritingViewModel.clearEraserCursor])을 실행하고 같은 gesture 를 viewport 조작으로 잇는다.
 *    - **시스템 터치 취소**([isSystemPointerCancel] — 손 뗌 판정보다 먼저 본다) →
 *      쌓아 둔 지우기를 버리고 [HandwritingViewModel.cancelLiveStroke] + gesture 종료. 커서는 호출부([runStrokePath]
 *      ERASER 분기)의 `finally` 가 내리고, 이미 지운 획(손가락 지우개는 판정이 잉크로 난 뒤의 지우기)은 되살리지 않는다 — 같은
 *      `finally` 의 끝 확정([HandwritingViewModel.endErasing])으로 이 문지르기의 한 단위로 남는다.
 *    - **손가락 펜 판정** — 잉크면 쌓아 둔 지우기를 입력 순서대로 재생(이 프레임의 hit 와 무관)하고 이후 즉시 지운다. tap ·
 *      long-press 면 버리고 커서를 거둔 뒤 [DrawPathEnd.Tap](손 뗌 프레임, 소비하지 않음) · [DrawPathEnd.LongPress].
 *    - **drag, hit.pageId == targetPageId** → 매 frame `radiusFor(change.pressure)` 를 한 번 계산해 같은 입력 프레임의
 *      인자로 [HandwritingViewModel.eraseStrokeElementsAt](손가락 지우개의 판정 대기 동안은 쌓기)과
 *      [HandwritingViewModel.updateEraserCursor] 호출.
 *    - **drag, hit.pageId != targetPageId** (owner band 이탈 프레임) → 지우기·커서 갱신을 모두
 *      건너뛴다(`hit == null` 과 동형 skip — 대상 page 고정 정책은 in-band 프레임에만 적용).
 *      시각 커서만 [HandwritingViewModel.clearEraserCursor] 로 즉시 숨긴다 — 다른 page 의
 *      page-local 좌표를 이 owner 의 원점 위에 얹어 그리면(owner page-local 절대 EMU 계약
 *      위반) 커서가 펜에서 떨어져 이전 page 상단으로 튀므로, 직전 유효 위치 보존이 아니라 즉시
 *      숨김을 택한다.
 *    - **hit == null** (영역 밖) 인 경우 frame skip(지우기·커서 모두 갱신 없음, 직전 상태 보존
 *      — viewport 밖으로 나갔다 다시 들어올 때 자연스러운 path 재개).
 *    - **up** → (판정이 점이면 쌓아 둔 지우기 재생 뒤) [HandwritingViewModel.cancelLiveStroke] +
 *      [HandwritingViewModel.clearEraserCursor] 호출 + change.consume() + return.
 *
 * @param firstDown 첫 down [androidx.compose.ui.input.pointer.PointerInputChange] (caller 가
 *   consume 처리).
 * @param firstHit 첫 down 시점의 [PageLocalHit] (caller 가 산출).
 * @param documentProvider 현재 [Document] 를 제공하는 lambda. 호출 시점 평가 — leaf 인자 위치에서만
 *   `documentProvider()` 로 역참조하고 지역 고정하지 않는다.
 * @param penConfig 현재 [PenConfig] (penType=ERASER 가정 — caller 가 분기 보장).
 * @param handwritingViewModel [HandwritingViewModel] 인스턴스 — eraseStrokeElementsAt /
 *   cancelLiveStroke / updateEraserCursor / clearEraserCursor / withdrawEraserCursor dispatch 진입점. 문지르기 끝
 *   확정([HandwritingViewModel.endErasing])은 이 경로를 감싼 호출부([runStrokePath])의 `finally` 가 부른다.
 * @param inputCoordinateResolver [InputCoordinateResolver] 인스턴스.
 * @param transformStateProvider 현재 [TransformState] 를 제공하는 lambda (snapshot
 *   `transformState: TransformState` 인자 대신 매 호출 fresh read 를 보장). [InputCoordinateResolver.screenPixelToPageLocalEMU] 의 inverse
 *   transform 결선을 매 호출 fresh read 로 보장 — 본 helper 안 drag loop 의 호출 site 에 lambda
 *   자체가 cascading. firstHit 산출 시점은 caller ([runStrokePath]) 가 자체 cascading 적용.
 *   gesture 진행 중 zoom / pan 변화 시점에도 closure stale capture 를 차단한다.
 * @param transformOriginScreenXProvider 화면 변환 layer pivot X in screen pixels
 *   (Px = viewportWidth / 2) 의 fresh read lambda. 본 helper 안 drag loop 의 호출 site 에 lambda
 *   자체가 cascading — [InputCoordinateResolver.screenPixelToPageLocalEMU] 가
 *   [TransformState.screenToContent] inverse pivot 에 직접 공급.
 * @param transformOriginScreenYProvider 화면 변환 layer pivot Y in screen pixels
 *   (Py = viewportHeight / 2) 의 fresh read lambda. 본 helper 안 drag loop 의 호출 site 에 lambda
 *   자체가 cascading — [InputCoordinateResolver.screenPixelToPageLocalEMU] 가
 *   [TransformState.screenToContent] inverse pivot 에 직접 공급.
 * @param dpi content space pixel ↔ EMU 변환의 dpi.
 * @param touchSlop touch slop(화면 px) — 손가락으로 그릴 때 시작 창([DrawingYieldWindow])의 이동 한도.
 * @param fingerPenJudge 손가락 펜 켬의 손가락이면 그 판정 추적기(지우기를 판정까지 미룬다), 그 밖은 null(즉시 지운다).
 * @return 끝난 사유 — 시작 창 안에 닿은 두 번째 손가락(세는 Touch 포인터 2개 이상)이면 [DrawPathEnd.YieldToViewport],
 *   손가락 펜 판정이 tap · long-press 면 [DrawPathEnd.Tap] · [DrawPathEnd.LongPress], 그 밖은 [DrawPathEnd.Finished].
 *
 * @see HandwritingViewModel.eraseStrokeElementsAt
 * @see HandwritingViewModel.cancelLiveStroke
 * @see HandwritingViewModel.updateEraserCursor
 * @see HandwritingViewModel.clearEraserCursor
 * @see EraserSize.radiusEmu
 */
private suspend fun AwaitPointerEventScope.runEraserPath(
    firstDown: androidx.compose.ui.input.pointer.PointerInputChange,
    firstHit: PageLocalHit,
    documentProvider: () -> Document,
    penConfig: PenConfig,
    handwritingViewModel: HandwritingViewModel,
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float,
    dpi: Float,
    touchSlop: Float,
    fingerPenJudge: FingerPenJudge?
): DrawPathEnd {
    // 1. targetPageId 결정 — firstHit.pageId(지운 stroke 가 놓인 band). eraser 좌표(firstHit.point)
    //    와 동일 page 를 겨냥해 owner≠band 시 잘못된 page 의 stroke 를 지우는 결함을 소거한다.
    val targetPageId = firstHit.pageId

    // 2. 반경 산출 — 크기 값(pt) → 반경(EMU) 산식은 EraserSize 하나. 필압 반영이 꺼져 있으면 필압을
    //    넘기지 않아 제스처 내내 같은 값이다. 한 프레임에서 한 번 계산해 지우기·커서 둘 다에 넘긴다.
    fun radiusFor(pressure: Float): Long =
        EraserSize.radiusEmu(penConfig.baseWidth, pressure.takeIf { penConfig.eraserPressureEnabled })
    val firstRadiusEmu = radiusFor(firstDown.pressure)

    // 손가락 지우개(손가락 펜 판정 있음)는 판정이 나기 전까지 지우지 않고 (중심 · 반경)을 입력 순서대로 쌓는다. 판정이 잉크로
    //   난 프레임 · 점으로 난 손 뗌에서 쌓인 순서대로 지우고(재생), tap · long-press · 시작 창 안 두 번째 손가락 · 시스템 터치
    //   취소에서는 버린다. 입력 코루틴 취소에서는 지역 버퍼라 함께 사라진다(지우지 않음). 스타일러스 · 지우개 입력은 즉시 지운다.
    val startWindow = DrawingStartWindow(firstDown, touchSlop)
    var deferring = fingerPenJudge != null
    val deferred = mutableListOf<Pair<PointEMU, Long>>()

    fun eraseAt(center: PointEMU, radiusEmu: Long) {
        // PointEMU.x/y (Long EMU) / EraserSize.radiusEmu (Long EMU) → eraseStrokeElementsAt 직접 정합 — narrow conversion 0.
        handwritingViewModel.eraseStrokeElementsAt(
            pageId = targetPageId,
            eraserCenterX = center.x,
            eraserCenterY = center.y,
            eraserRadius = radiusEmu
        )
    }

    fun flushDeferred(reason: String) {
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(TAG, "runEraserPath deferred flush n=${deferred.size} ($reason) ${startWindow.describe()}")
        }
        deferred.forEach { (center, radiusEmu) -> eraseAt(center, radiusEmu) }
        deferred.clear()
        deferring = false
    }

    fun discardDeferred(reason: String) {
        if (deferring && BuildConfig.DEBUG) {
            AndroidLogger.debug(TAG, "runEraserPath deferred discarded n=${deferred.size} ($reason)")
        }
        deferred.clear()
        deferring = false
    }

    // 3. first frame — firstHit 의 page-local EMU 좌표. 손가락 지우개는 쌓고, 그 밖은 즉시 지운다. 시각 커서는 둘 다 같은
    //   입력 프레임의 인자(targetPageId/firstHit.point/firstRadiusEmu)로 각인한다 — 시각=히트 동일 값 소비.
    if (deferring) {
        deferred += firstHit.point to firstRadiusEmu
    } else {
        eraseAt(firstHit.point, firstRadiusEmu)
    }
    handwritingViewModel.updateEraserCursor(
        ownerPageId = targetPageId,
        center = firstHit.point,
        radiusEmu = firstRadiusEmu
    )

    if (BuildConfig.DEBUG) {
        AndroidLogger.debug(
            TAG,
            "runEraserPath first frame: targetPageId=${targetPageId.raw}, " +
                "pageLocalEMU=(${firstHit.point.x}, ${firstHit.point.y}), " +
                "radiusEmu=$firstRadiusEmu, pressure=${firstDown.pressure}, " +
                "pressureEnabled=${penConfig.eraserPressureEnabled}, deferred=$deferring"
        )
    }

    // 4. drag / up loop — per-frame 지우기(판정 대기 동안은 쌓기) + up 시점 cancelLiveStroke.
    while (true) {
        // 손가락 펜 판정 대기 중이면 다음 프레임을 long-press deadline 까지만 기다린다 — 오지 않으면 정지 hold 의 long-press:
        //   쌓아 둔 지우기를 버리고 커서를 거둔 뒤(소멸이 아니다) 엔진의 타임아웃으로 넘긴다.
        val event = if (fingerPenJudge != null && fingerPenJudge.pending) {
            withTimeoutOrNull(fingerPenJudge.remainingMillis()) { awaitPointerEvent(PointerEventPass.Main) }
        } else {
            awaitPointerEvent(PointerEventPass.Main)
        }
        if (event == null) {
            fingerPenJudge?.onDeadline()
            discardDeferred("long-press")
            handwritingViewModel.withdrawEraserCursor()
            if (BuildConfig.DEBUG) {
                AndroidLogger.debug(TAG, "runEraserPath fingerPen long-press: withdraw ${fingerPenJudge?.describe()}")
            }
            return DrawPathEnd.LongPress
        }
        val windowOpen = startWindow.observe(event.trackedChange(firstDown.id))
        val pressedCount = event.countedTouchCount(firstDown.id)

        // 두 번째 손가락(세는 Touch 포인터 2개 이상) → 시작 창 안이면 쌓아 둔 지우기를 버리고 이 프레임을 엔진에 넘긴다(펜
        //   경로와 같다) — 손가락 지우개는 아무것도 지우지 않았다. 엔진의 2-finger 승격이 낸 StrokeCancel 을 호출자의 펌프가
        //   실행해 라이브 상태와 지우개 커서를 거두고, 같은 gesture 가 viewport 조작으로 이어진다. 창이 닫혔으면 그 손가락을
        //   무시하고 이 프레임을 지우기 프레임으로 처리한다(판정 대기 중이면 계속 쌓는다).
        if (pressedCount >= 2 && !windowOpen) {
            startWindow.noteIgnored("runEraserPath")
        }
        if (pressedCount >= 2 && windowOpen) {
            discardDeferred("yield")
            if (BuildConfig.DEBUG) {
                AndroidLogger.debug(TAG, "runEraserPath yield: 2-finger detected mid-stroke ${startWindow.describe()}")
            }
            return DrawPathEnd.YieldToViewport(event)
        }

        // 시스템 터치 취소 → 쌓아 둔 지우기를 버리고(진행 조작 비확정) 라이브 상태를 정리한 뒤 gesture 종료. 재생보다 먼저
        //   본다 — 취소 프레임이 판정을 잉크로 낼 만큼 움직였어도 버린다. 지우개 커서는 이 경로를 감싼 호출부의 finally 가
        //   내린다. 이미 지운 획(손가락 지우개는 판정이 잉크로 난 뒤의 지우기)은 되살리지 않고, 같은 finally 의 끝 확정으로 이
        //   문지르기의 한 단위로 남는다.
        if (event.isSystemPointerCancel()) {
            discardDeferred("system cancel")
            handwritingViewModel.cancelLiveStroke()
            if (BuildConfig.DEBUG) {
                AndroidLogger.debug(TAG, "runEraserPath cancelLiveStroke: system pointer cancel")
            }
            return DrawPathEnd.Finished
        }

        // 추적 포인터(첫 down) — 함께 눌린 다른 포인터(손바닥 등)의 위치가 섞이지 않는다.
        val change = event.trackedChange(firstDown.id)

        // 손가락 펜 판정 — 판정 대기 중일 때만 갱신한다. 잉크면 쌓아 둔 지우기를 입력 순서대로 재생하고(이 프레임의 hit 와
        //   무관) 이후는 즉시 지운다. tap · long-press 면 버리고 커서를 거둔 뒤 넘긴다(tap 은 손 뗌 프레임을 소비하지 않은 채).
        //   점은 아래 손 뗌 처리에서 재생한다.
        val verdict = fingerPenJudge?.let { if (it.pending) it.observe(change) else it.verdict }
        if (verdict == FingerPenTouch.Verdict.TAP || verdict == FingerPenTouch.Verdict.LONG_PRESS) {
            discardDeferred(verdict.name)
            handwritingViewModel.withdrawEraserCursor()
            if (BuildConfig.DEBUG) {
                AndroidLogger.debug(TAG, "runEraserPath fingerPen $verdict: withdraw ${fingerPenJudge?.describe()}")
            }
            return if (verdict == FingerPenTouch.Verdict.TAP) DrawPathEnd.Tap(event) else DrawPathEnd.LongPress
        }
        if (deferring && verdict == FingerPenTouch.Verdict.INK) {
            flushDeferred("ink")
        }

        if (change.changedToUp()) {
            // 점(조금 길게 누른 뒤 손 뗌 — 콕 찍어 지우기) — 쌓아 둔 지우기를 재생한다.
            if (deferring) {
                flushDeferred("up")
            }
            // up — cancelLiveStroke (정합 — mutation 0) + clearEraserCursor. endLiveStroke /
            //   AddOverlay dispatch 0 — ERASER stroke 자체는 Document 에 추가 안 됨.
            handwritingViewModel.cancelLiveStroke()
            handwritingViewModel.clearEraserCursor()
            if (BuildConfig.DEBUG) {
                AndroidLogger.debug(
                    TAG,
                    "runEraserPath up — cancelLiveStroke: " +
                        "targetPageId=${targetPageId.raw}"
                )
            }
            change.consume()
            return DrawPathEnd.Finished
        } else {
            // drag — per-frame eraseStrokeElementsAt + updateEraserCursor/clearEraserCursor.
            //   drag move 좌표 = screen space (zoomed) → 본문 첫 줄 `transformStateProvider()` /
            //   `transformOriginScreenXProvider()` / `transformOriginScreenYProvider()` invoke fresh
            //   read → screen-px pivot (Px/Py) 로 inverse transform 정확 적용 (gesture 진행 중 zoom
            //   anchor 변화 시점에도 closure stale capture 차단).
            val hit = inputCoordinateResolver.screenPixelToPageLocalEMU(
                document = documentProvider(),
                screenX = change.position.x,
                screenY = change.position.y,
                dpi = dpi,
                transformStateProvider = transformStateProvider,
                transformOriginScreenXProvider = transformOriginScreenXProvider,
                transformOriginScreenYProvider = transformOriginScreenYProvider
            )
            if (hit != null) {
                if (hit.pageId == targetPageId) {
                    val frameRadiusEmu = radiusFor(change.pressure)
                    // 지운 지점과 owner band 가 같은 프레임 — 손가락 지우개의 판정 대기 동안은 쌓고, 그 밖은 즉시 지운다.
                    //   커서는 같은 입력 프레임의 인자로 갱신(시각=히트 동일 값 소비).
                    if (deferring) {
                        deferred += hit.point to frameRadiusEmu
                    } else {
                        eraseAt(hit.point, frameRadiusEmu)
                    }
                    handwritingViewModel.updateEraserCursor(
                        ownerPageId = targetPageId,
                        center = hit.point,
                        radiusEmu = frameRadiusEmu
                    )
                } else {
                    // owner band 이탈 프레임 — hit.point 는 다른 page 의 page-local EMU 이므로
                    //   targetPageId 의 원점 위에 얹어 지우면(owner page-local 절대 EMU 계약
                    //   위반) 엉뚱한 page 의 stroke 를 지운다. 지우기·커서 갱신을 모두 건너뛰고
                    //   (frame skip — hit == null 과 동형), 커서는 즉시 숨긴다 — 정지한 잔상이
                    //   시각=히트 정합 주장을 오히려 훼손한다.
                    handwritingViewModel.clearEraserCursor()
                }
            }
            // hit == null (cumulative content 영역 밖) 인 경우도 지우기·커서 갱신은 동일하게
            //   frame skip 이나, 커서는 숨기지 않고 직전 상태를 보존한다 — 사용자가 viewport 밖으로
            //   ERASER 를 끌고 나갔다 다시 들어올 때 자연스러운 path 재개.
            change.consume()
        }
    }
}

/**
 * 화면 px 지점 아래 수식 — 지점을 page-local 로 역변환해 [formulaAt] 에 묻는다(역변환은 텍스트 tap 과 같은
 * [InputCoordinateResolver.screenPixelToPageLocalEMU]). 문서 주축 범위 밖 · 수식이 아닌 글자 · 글자 밖이면 null.
 *
 * `internal` — 테스트가 직접 호출한다.
 *
 * @param layoutBasis 좌표를 해석할 문서 — 조작 때 화면에 그려져 있던 문서
 */
internal fun formulaAtScreenPixel(
    documentProvider: () -> Document,
    formulaAt: (PageId, PointEMU, LayoutBasis?) -> FormulaTarget?,
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float,
    dpi: Float,
    screenX: Float,
    screenY: Float,
    layoutBasis: LayoutBasis?
): FormulaTarget? {
    val hit = inputCoordinateResolver.screenPixelToPageLocalEMU(
        document = documentProvider(),
        screenX = screenX,
        screenY = screenY,
        dpi = dpi,
        transformStateProvider = transformStateProvider,
        transformOriginScreenXProvider = transformOriginScreenXProvider,
        transformOriginScreenYProvider = transformOriginScreenYProvider
    ) ?: return null
    return formulaAt(hit.pageId, hit.point, layoutBasis)
}

/**
 * Touch tap 의 screen pixel 좌표를 page-local EMU 로 변환하고
 * [EditorCommand.MoveCursor] dispatch + [onTapDispatched] callback 호출의 본문을 분리한다.
 * EditorInputLayer(tap 경로) 가 흡수한다. 페이지 밖 tap — 문서 주축 범위 밖(hit == null) 이거나
 * hit 은 성립하되 페이지 사각형 교차축 밖(editor Spec §18.8·§24.5, [isTapOutsidePageRect]) — 은 [EditorCommand.MoveCursor]
 * 를 dispatch 하지 않는 대신 [EditorViewModel.collapseSelectionIfActive] 를 호출해 비-collapsed
 * 선택과 텍스트 컨텍스트 메뉴 신호를 함께 소거하고 [onTapOutsidePage] 로 통지한다(여백 tap = 소거
 * 트리거). 히트가 성립하고 페이지 사각형 안이나 텍스트로는 해상되지 않는 tap(페이지 안 여백 띠)은
 * [EditorCommand.MoveCursor] 가 dispatch 되고 엔진이 활성 selection 을 시작점으로 접으며, 콜백은
 * 결과 무관 호출된다(editor Spec §24.5).
 *
 * `internal` — [dispatchSelectTextAtScreenPixel] 과 같은 이유로 테스트가 직접 호출한다.
 *
 * @param documentProvider 현재 [Document] 를 제공하는 lambda. 호출 시점 평가 — leaf 인자 위치에서만
 *   `documentProvider()` 로 역참조하고 지역 고정하지 않는다.
 * @param editorViewModel [EditorViewModel] 인스턴스.
 * @param inputCoordinateResolver [InputCoordinateResolver] 인스턴스.
 * @param transformStateProvider 현재 [TransformState] 를 제공하는 lambda (snapshot
 *   `transformState: TransformState` 인자 대신 매 호출 fresh read 를 보장). [InputCoordinateResolver.screenPixelToPageLocalEMU] 의 inverse
 *   transform 결선을 매 호출 fresh read 로 보장 — tap 의 [screenX] / [screenY] (screen space,
 *   zoomed) → content space (unzoomed) 환산 시점에 `transformStateProvider()` invoke 가 fresh
 *   TransformState 산출 (closure stale capture 차단).
 * @param transformOriginScreenXProvider 화면 변환 layer pivot X in screen pixels
 *   (Px = viewportWidth / 2) 의 fresh read lambda — [InputCoordinateResolver.screenPixelToPageLocalEMU]
 *   가 [TransformState.screenToContent] inverse pivot 에 직접 공급.
 * @param transformOriginScreenYProvider 화면 변환 layer pivot Y in screen pixels
 *   (Py = viewportHeight / 2) 의 fresh read lambda — [InputCoordinateResolver.screenPixelToPageLocalEMU]
 *   가 [TransformState.screenToContent] inverse pivot 에 직접 공급.
 * @param dpi content space pixel ↔ EMU 변환의 dpi.
 * @param screenX tap 의 screen space x (px). outer Box (graphicsLayer
 *   외부) 의 screen space (zoomed) 좌표를 본 함수가
 *   [inputCoordinateResolver.screenPixelToPageLocalEMU] 에 [transformStateProvider] lambda cascading 으로
 *   inverse transform 위임 (fresh read 정합).
 * @param screenY tap 의 screen space y (px). outer Box (graphicsLayer
 *   외부) 의 screen space (zoomed) 좌표를 본 함수가
 *   [inputCoordinateResolver.screenPixelToPageLocalEMU] 에 [transformStateProvider] lambda cascading 으로
 *   inverse transform 위임 (fresh read 정합).
 * @param pointerType 호출부의 `PointerInputChange.type` — 실제 tap 을 발생시킨 포인터 종류
 *   (Touch / Stylus / Eraser 등). debug 로그에만 소비되며 dispatch 되는 [EditorCommand.MoveCursor]
 *   자체는 포인터 종류를 구분하지 않는다.
 * @param onTapDispatched [EditorCommand.MoveCursor] dispatch 직후 호출되는 callback. hit miss
 *   (`PageLocalHit` null) 시에는 [EditorCommand.MoveCursor] dispatch 자체가 없으므로 호출되지 않는다.
 * @param onTapOutsidePage 페이지 사각형 밖(문서 주축 범위 밖 — hit miss, 또는 hit 은 성립하되
 *   교차축 회색 — [isTapOutsidePageRect] true) tap 에서 호출되는 callback(호출자가 IME 세션
 *   비활성화 수행). [onTapDispatched] 와 상호배타.
 * @param resumesEditing dispatch 되는 [EditorCommand.MoveCursor] 에 그대로 실리는 의도 값 —
 *   caret 이 없는 상태(세션 Inactive)에서의 tap 은 이동이 아니라 배치이므로 true, 통상 이동은
 *   false. 호출자가 세션 활성 축의 부정(`!imeSessionActiveProvider()`)으로 판정해 싣는다.
 * @return [EditorCommand.MoveCursor] 를 실제로 dispatch 했으면 `true`(tap 사슬 연결 판정에
 *   쓰인다), 미발생(hit null · 페이지 사각형 밖) 이면 `false`.
 * @param layoutBasis 좌표를 해석할 문서 — 조작 때 화면에 그려져 있던 문서. 커서 이동 명령의 해석 기준으로 싣는다(`null` 이면
 *   엔진이 지금 문서로 해석). 실행 갈래는 [documentProvider] 와 같은 문서를 넘긴다.
 */
internal fun dispatchTapAtScreenPixel(
    documentProvider: () -> Document,
    editorViewModel: EditorViewModel,
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float,
    dpi: Float,
    screenX: Float,
    screenY: Float,
    pointerType: PointerType,
    onTapDispatched: () -> Unit,
    onTapOutsidePage: () -> Unit,
    resumesEditing: Boolean,
    layoutBasis: LayoutBasis? = null
): Boolean {
    val hit: PageLocalHit? = inputCoordinateResolver.screenPixelToPageLocalEMU(
        document = documentProvider(),
        screenX = screenX,
        screenY = screenY,
        dpi = dpi,
        transformStateProvider = transformStateProvider,
        transformOriginScreenXProvider = transformOriginScreenXProvider,
        transformOriginScreenYProvider = transformOriginScreenYProvider
    )

    // 정합 — 빈 영역 tap (hit == null, 문서 주축 범위 밖) 은 MoveCursor dispatch 0, 대신
    // 비-collapsed 선택·텍스트 컨텍스트 메뉴 신호를 조건 없이 소거하고 페이지 밖 통지를 알린다
    // (여백 tap 을 소거 트리거로 결선 — editor Spec §18.8).
    if (hit == null) {
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(
                TAG,
                "tap ignored: no PageLocalHit at screen ($screenX, $screenY) — selLifecycle trigger=marginTap collapseIfActive"
            )
        }
        editorViewModel.collapseSelectionIfActive()
        onTapOutsidePage()
        return false
    }

    // 페이지 사각형 밖(editor Spec §24.5 ①) — hit 은 성립(문서 주축 범위 안)하되 교차축 회색인 tap. 주축은
    // hit 성립으로 이미 안이므로 교차축만 판정한다.
    if (isTapOutsidePageRect(documentProvider, inputCoordinateResolver, hit.pageId, screenX, screenY, dpi, transformStateProvider, transformOriginScreenXProvider, transformOriginScreenYProvider)) {
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(
                TAG,
                "tap ignored: outside page rect at screen ($screenX, $screenY) — selLifecycle trigger=marginTap collapseIfActive"
            )
        }
        editorViewModel.collapseSelectionIfActive()
        onTapOutsidePage()
        return false
    }

    // EditorCommand.MoveCursor dispatch.
    editorViewModel.dispatch(
        EditorCommand.MoveCursor(
            target = CursorTarget.Coordinate(pageId = hit.pageId, pointPageLocal = hit.point, basis = layoutBasis),
            resumesEditing = resumesEditing
        )
    )

    if (BuildConfig.DEBUG) {
        AndroidLogger.debug(
            TAG,
            "MoveCursor dispatched: PointerType=$pointerType, pageId=${hit.pageId.raw}, " +
                "pageLocalEMU=(${hit.point.x}, ${hit.point.y}), resumesEditing=$resumesEditing"
        )
    }

    // onTapDispatched callback 호출.
    onTapDispatched()
    return true
}

/**
 * 이미지 배치 누르기의 시작 점 — 누른 곳이 페이지 사각형 안이면 그 페이지와 page-local 점, 밖이면
 * null(그 gesture 는 배치하지 않는다 — 페이지 밖 누르기 무시).
 *
 * "문서 밖인가" 는 band 판정 [InputCoordinateResolver.screenPixelToPageLocalEMU] 의 null 이, 교차축
 * 회색은 [isTapOutsidePageRect] 가 가린다 — 도형 그리기 시작 게이트와 같은 판정이다.
 */
internal fun resolvePlacementStart(
    documentProvider: () -> Document,
    resolver: InputCoordinateResolver,
    screenX: Float,
    screenY: Float,
    dpi: Float,
    transformStateProvider: () -> TransformState,
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float
): PlacementPoint? {
    val hit = resolver.screenPixelToPageLocalEMU(
        document = documentProvider(),
        screenX = screenX,
        screenY = screenY,
        dpi = dpi,
        transformStateProvider = transformStateProvider,
        transformOriginScreenXProvider = transformOriginScreenXProvider,
        transformOriginScreenYProvider = transformOriginScreenYProvider
    ) ?: return null
    val outside = isTapOutsidePageRect(
        documentProvider = documentProvider,
        resolver = resolver,
        pageId = hit.pageId,
        screenX = screenX,
        screenY = screenY,
        dpi = dpi,
        transformStateProvider = transformStateProvider,
        transformOriginScreenXProvider = transformOriginScreenXProvider,
        transformOriginScreenYProvider = transformOriginScreenYProvider
    )
    return if (outside) null else PlacementPoint(hit.pageId, hit.point)
}

/**
 * 이미지 배치 끌기의 점 — 포인터가 놓인 주축 band 의 페이지(문서 주축 범위 밖이면 가까운 끝 페이지)와 그
 * 페이지 기준 무절단 page-local 점. 빈 문서거나 그 페이지를 찾지 못하면 null(그 프레임을 건너뛴다).
 *
 * 페이지는 element 이동이 쓰는 [pointerBandOf] 로 고른다 — "문서 밖 포인터는 가까운 끝 페이지" 규칙
 * (ADR-0172)을 두 곳에 두지 않는다. 점은 [InputCoordinateResolver.screenPixelToOwnerPageLocalEMU] 로
 * 자르지 않고 낸다 — 교차축 회색이나 문서 밖에서도 벗어난 축만 배치 산식이 페이지 변에 붙이고 다른 축은
 * 포인터를 따른다.
 */
internal fun resolvePlacementMove(
    documentProvider: () -> Document,
    resolver: InputCoordinateResolver,
    screenX: Float,
    screenY: Float,
    dpi: Float,
    transformStateProvider: () -> TransformState,
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float
): PlacementPoint? {
    val pointerGlobal = resolver.screenPixelToContentGlobalEMU(
        document = documentProvider(),
        screenX = screenX,
        screenY = screenY,
        dpi = dpi,
        transformStateProvider = transformStateProvider,
        transformOriginScreenXProvider = transformOriginScreenXProvider,
        transformOriginScreenYProvider = transformOriginScreenYProvider
    ) ?: return null
    val pageId = pointerBandOf(pointerGlobal, documentProvider, resolver, dpi) ?: return null
    val point = resolver.screenPixelToOwnerPageLocalEMU(
        document = documentProvider(),
        screenX = screenX,
        screenY = screenY,
        ownerPageId = pageId,
        dpi = dpi,
        transformStateProvider = transformStateProvider,
        transformOriginScreenXProvider = transformOriginScreenXProvider,
        transformOriginScreenYProvider = transformOriginScreenYProvider
    ) ?: return null
    return PlacementPoint(pageId, point)
}

/**
 * hit 이 성립한 지점이 그 페이지 사각형의 **교차축** 밖인지 — [InputCoordinateResolver.screenPixelToOwnerPageLocalEMU]
 * (clamp 없음)의 교차축 성분([InputCoordinateResolver.axis] — 상하 = X, 좌우 = Y)을 그 페이지의 교차축
 * 길이와 비교한다. 주축은 hit 성립(소속 판정)으로 이미 안이다 — 주축 성분까지 비교하면 owner 역변환과
 * 소속 판정의 환산 순서 차로 page 경계에서 수 EMU 어긋나 경계 탭 판정이 바뀐다. [Document.findPage] 가
 * null 이면(production 도달 불가 — [pageId] 는 같은 문서에서 나온 hit 의 소속 page 다) false 를 반환한다.
 * [InputCoordinateResolver.screenPixelToOwnerPageLocalEMU] 가 null(빈 pages · owner 미발견)이어도
 * false 를 반환한다 — 호출부는 hit == null 선반환 뒤라 production 에서는 도달하지 않는다.
 *
 * @see isPageLocalOutsideSpan
 */
private fun isTapOutsidePageRect(
    documentProvider: () -> Document,
    resolver: InputCoordinateResolver,
    pageId: PageId,
    screenX: Float,
    screenY: Float,
    dpi: Float,
    transformStateProvider: () -> TransformState,
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float
): Boolean {
    val local = resolver.screenPixelToOwnerPageLocalEMU(
        document = documentProvider(),
        screenX = screenX,
        screenY = screenY,
        ownerPageId = pageId,
        dpi = dpi,
        transformStateProvider = transformStateProvider,
        transformOriginScreenXProvider = transformOriginScreenXProvider,
        transformOriginScreenYProvider = transformOriginScreenYProvider
    ) ?: return false
    val axis = resolver.axis
    return isPageLocalOutsideSpan(
        localEmu = axis.cross(local.x, local.y),
        spanEmu = documentProvider().findPage(pageId)?.pageSettings?.pageSize
            ?.let { axis.cross(it.widthEmu, it.heightEmu) } ?: return false
    )
}

/**
 * 텍스트 영역 지점 기반 선택(long-press 단어 · 더블탭 문장 · 트리플탭 문단)의 screen pixel
 * 좌표를 page-local EMU 로 변환하고 [unit] 에 맞는 도메인 명령 dispatch + [onDispatched] callback
 * 호출의 본문을 분리한다. `internal` — [executeElementContextMenu] 와 같은 이유로 테스트가
 * 직접 호출한다.
 *
 * [unit] 이 [TextSelectionUnit.Word] 이면 [EditorCommand.SelectWordAt](long-press 어휘 유지 —
 * main/test 호출부 개명을 피한다), 그 밖(Sentence/Paragraph)이면 [EditorCommand.SelectTextUnitAt]
 * 을 dispatch 한다. [dispatchTapAtScreenPixel] 과 미발생 두 술어(hit null · 페이지 사각형 밖)가
 * 동일하다 — 미발생 다중 tap 을 단일 tap 처분으로 낙하시키는 호출부가 이 대칭에 기댄다.
 *
 * [dispatchTapAtScreenPixel] 과 동형이나, 커서 이동이 아닌 선택 명령을 dispatch 하고
 * `onTapDispatched` 를 호출하지 않는다 — long-press·다중 tap 은 키보드 show/hide 를 하지 않는다
 * (포인터 종류 무관). focus 는 tap 과 같이 호스트의 세션 활성 전이 결선이 요청한다.
 *
 * @param documentProvider 현재 [Document] 를 제공하는 lambda. 호출 시점 평가 — leaf 인자 위치에서만
 *   `documentProvider()` 로 역참조하고 지역 고정하지 않는다.
 * @param editorViewModel [EditorViewModel] 인스턴스.
 * @param inputCoordinateResolver [InputCoordinateResolver] 인스턴스.
 * @param transformStateProvider 현재 [TransformState] 를 제공하는 lambda (fresh read 로
 *   closure stale capture 를 차단).
 * @param transformOriginScreenXProvider 화면 변환 layer pivot X in screen pixels 의
 *   fresh read lambda.
 * @param transformOriginScreenYProvider 화면 변환 layer pivot Y in screen pixels 의
 *   fresh read lambda.
 * @param dpi content space pixel ↔ EMU 변환의 dpi.
 * @param screenX 지점 기반 선택의 screen space x (px).
 * @param screenY 지점 기반 선택의 screen space y (px).
 * @param pointerType 호출부의 `PointerInputChange.type`. debug 로그에만 소비된다.
 * @param unit 산출할 선택 범위 단위.
 * @param onDispatched 도메인 명령 dispatch 직후 호출되는 callback. hit miss
 *   (`PageLocalHit` null, 방어적 guard — 실 경로에서는 도달하지 않는다) 또는 페이지 사각형 밖
 *   (editor Spec §18.8 — [isTapOutsidePageRect] true) 시에는 dispatch 자체가 없으므로 호출되지 않는다.
 * @return dispatch 직후의 [EditorViewModel.lastOutcome] 값, 미발생(hit null · 페이지 사각형
 *   밖) 이면 `null`(dispatch 는 suspend 지점 0 으로 Main.immediate 완주하므로 이 반환값은 이
 *   dispatch 하나의 결과다).
 * @param layoutBasis 지점을 해석할 문서 — 조작 때 화면에 그려져 있던 문서. 지점 선택 명령의 해석 기준으로 싣는다(`null` 이면
 *   엔진이 지금 문서로 해석). 실행 갈래는 [documentProvider] 와 같은 문서를 넘긴다.
 */
internal fun dispatchSelectTextAtScreenPixel(
    documentProvider: () -> Document,
    editorViewModel: EditorViewModel,
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float,
    dpi: Float,
    screenX: Float,
    screenY: Float,
    pointerType: PointerType,
    unit: TextSelectionUnit,
    onDispatched: () -> Unit,
    layoutBasis: LayoutBasis? = null
): ExecutionOutcome? {
    val hit: PageLocalHit? = inputCoordinateResolver.screenPixelToPageLocalEMU(
        document = documentProvider(),
        screenX = screenX,
        screenY = screenY,
        dpi = dpi,
        transformStateProvider = transformStateProvider,
        transformOriginScreenXProvider = transformOriginScreenXProvider,
        transformOriginScreenYProvider = transformOriginScreenYProvider
    )

    // 방어적 guard — 실 경로에서는 down 시점 resolveHit 이 hit 성립을 이미 보장하므로(page 밖은
    // HitTarget.Empty 로 산출되어 TextLongPress 자체가 발화하지 않는다) 이 분기에 도달하지 않는다.
    // down 시점과 timeout 시점 사이의 이론적 불일치에 대비한 방어적 분기.
    if (hit == null) {
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(
                TAG,
                "text unit selection ignored: no PageLocalHit at screen ($screenX, $screenY) unit=$unit"
            )
        }
        return null
    }

    // 페이지 사각형 밖 지점 기반 선택은 무시한다(editor Spec §18.8, ADR-0105) — 같은 회색 지점에서
    // tap 은 세션을 종료하는데 지점 기반 선택이 성립해 세션을 활성화하면 가시 모순이 된다.
    // 세션·선택 모두 무변경(collapse 도 호출하지 않는다 — 종료 의도의 표현이 아니다).
    if (isTapOutsidePageRect(documentProvider, inputCoordinateResolver, hit.pageId, screenX, screenY, dpi, transformStateProvider, transformOriginScreenXProvider, transformOriginScreenYProvider)) {
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(
                TAG,
                "text unit selection ignored: outside page rect at screen ($screenX, $screenY) unit=$unit"
            )
        }
        return null
    }

    // unit 에 맞는 도메인 명령 dispatch — Word 는 long-press 어휘(SelectWordAt) 유지, 그 밖은
    // SelectTextUnitAt 로 일반화한다.
    val command = if (unit == TextSelectionUnit.Word) {
        EditorCommand.SelectWordAt(pageId = hit.pageId, pointPageLocal = hit.point, basis = layoutBasis)
    } else {
        EditorCommand.SelectTextUnitAt(pageId = hit.pageId, pointPageLocal = hit.point, unit = unit, basis = layoutBasis)
    }
    editorViewModel.dispatch(command)

    if (BuildConfig.DEBUG) {
        AndroidLogger.debug(
            TAG,
            "$command dispatched: PointerType=$pointerType, pageId=${hit.pageId.raw}, " +
                "pageLocalEMU=(${hit.point.x}, ${hit.point.y})"
        )
    }

    // onDispatched callback 호출.
    onDispatched()
    return editorViewModel.lastOutcome.value
}

/**
 * 페이지 사각형 한 축 술어 — page-local 한 축 성분이 `[0, spanEmu]`(그 축의 페이지 길이) 밖이면 true.
 * 경계값(`0`·`spanEmu` 자신)은 안. 페이지 원점 차감은 [InputCoordinateResolver.screenPixelToOwnerPageLocalEMU]
 * 가 소유한다 — 이 술어는 그 결과를 길이와 비교만 한다.
 */
internal fun isPageLocalOutsideSpan(localEmu: Long, spanEmu: Long): Boolean =
    localEmu < 0L || localEmu > spanEmu

/**
 * [InputMode.ShapeDrawing] 입력의 도형 그리기 stroke 본문.
 *
 * # 책임
 *
 * 도형 그리기 path 를 결선한다. ShapeDrawing path 는 PointerType
 * 무관 (Stylus / Touch / Mouse 를 받는다 — 배치 모드가 아닌 지우개 입력(지우개 끝 · 측면 버튼을 누른 스타일러스)은
 * caller 가 먼저 지우개 path 로 보낸다. caller 의 ShapeDrawing 분기가 mode-driven
 * routing 결정) 으로 (1) drag start [ShapeViewModel.startDrawing] (2) drag move
 * [ShapeViewModel.updateDrawing] (3) drag up [ShapeViewModel.commitShape] path 를 수행한다.
 *
 * [ShapeViewModel.commitShape] 본문은 최소 도형 크기 검증 ([ShapeViewModel] 의 `MIN_SHAPE_SIZE_EMU`
 * — 91,440 EMU = 0.1 inch ≈ 2.54mm) + [EditorCommand.AddOverlay] dispatch 를 자체 수행 — 본 helper 는 별도
 * dispatch path 부재 (책임 분리 — ShapeViewModel = 도형 산출 + dispatch SSoT). dispatch target 은
 * [ShapeViewModel.startDrawing] 이 각인한 [com.starpiece.docunote.application.viewmodel.LiveShapeState.ownerPageId]
 * 만을 소비하며, 본 helper 는 [ShapeViewModel.commitShape] 에 별도 pageId 를 전달하지 않는다.
 *
 * # 본문
 *
 * 1. **first hit + 시작 게이트** — [InputCoordinateResolver.screenPixelToPageLocalEMU] 위임. hit
 *    miss 시 gesture 종료(cumulative content 영역 밖 — 도형 그리기 시작 0). hit 이 성립해도 그
 *    지점이 [isTapOutsidePageRect] 로 페이지 사각형 밖이면 [onTapOutsidePage] 를 호출하고
 *    gesture 를 종료한다 — 그리기 시작은 페이지 사각형 안 down 에서만 일어난다.
 * 2. **owner=band 각인** — firstHit.pageId(도형을 그린 band). geometry 를 표현한 band 가 곧
 *    owner 이며, [ShapeViewModel.startDrawing] 이 이 값을
 *    [com.starpiece.docunote.application.viewmodel.LiveShapeState.ownerPageId] 로 1회 각인한다
 *    (본 helper 에 dispatch target 지역 변수 없음 — 인자 이중화 제거).
 * 3. **startDrawing** — firstHit.pageId(owner=band) + first hit 의 page-local
 *    [com.starpiece.docunote.domain.layout.model.PointEMU] 로 [ShapeViewModel.startDrawing] dispatch
 *    — owner 를 [com.starpiece.docunote.application.viewmodel.LiveShapeState.ownerPageId] 로 1회
 *    각인하고 [ShapeViewModel.liveShapeState] StateFlow 를 활성화한다(SSoT — ShapeLayer 의
 *    collectAsState 결선 자연 시각화).
 * 4. **drag / up loop** — awaitPointerEvent(Main pass) 추적:
 *    - **두 번째 손가락**(세는 Touch 포인터 2개 이상 — 손가락으로 그리는 중이면 시작 창 안일 때만, 창이 닫혔으면 무시하고
 *      계속 그린다) → 그리던 도형을 여기서 취소하지 않고
 *      [DrawPathEnd.YieldToViewport] 로 진행 상태([GestureState.ShapeDrawing])와 그 프레임을 돌려준다. 호출자의 엔진
 *      펌프가 `ShapeDrawCancel`([ShapeViewModel.cancelDrawing])을 실행하고 같은 gesture 를 viewport 조작으로 잇는다.
 *    - **시스템 터치 취소**([isSystemPointerCancel] — 손 뗌 판정보다 먼저 본다) →
 *      [ShapeViewModel.cancelDrawing] + gesture 종료. 그리던 도형을 버리고, 다음 터치는 새 gesture 로
 *      시작한다.
 *    - **입력 코루틴 취소**(pointerInput key 변경 · composition 이탈 — 위 어느 종료에도 닿지 않고 루프를 벗어남) →
 *      `finally` 의 [ShapeViewModel.cancelDrawing] 으로 그리던 도형을 거둔다(취소 — 도형 도구 무장 유지).
 *    - **drag** → [InputCoordinateResolver.screenPixelToOwnerPageLocalEMU](owner=firstHit.pageId)
 *      로 owner-local 무clamp 사상 뒤 owner page 사각형(`ownerPageRectEmu`)으로 축별
 *      `clampTo` — 이탈한 축만 경계에 고정되고 다른 축은 포인터를 그대로 따른다(in-band 는
 *      항등). [ShapeViewModel.updateDrawing] dispatch. 문서 주축 범위 밖 프레임도 같은 축별 clamp —
 *      벗어난 축만 경계에 고정되고 다른 축은 따른다. null(owner page 미발견)인 프레임만 frame skip.
 *    - **up** → [ShapeViewModel.commitShape] dispatch (인자 없음 — target 은 각인된
 *      ownerPageId 만을 소비) + change.consume() + return. ShapeViewModel 본문이 최소 도형 크기
 *      검증 + AddOverlay dispatch 자체 수행.
 *
 * # firstDown.consume() — caller 책임
 *
 * 본 helper 는 firstDown.consume() 을 직접 호출하지 않는다 — caller (EditorInputLayer 본문의 진입 라우팅
 * `ShapeDrawing` 갈래) 가 routing 결정 직후 firstDown.consume() 즉시 호출한다(잉크 경로와 같은 패턴).
 *
 * # PointerType 무관 routing (정합)
 *
 * 본 helper 의 firstDown.type 분기는 시작 창 적용 여부 하나다(Touch 추적만 — 마우스 · Unknown 추적은 두 번째 손가락에서
 * 시점과 무관하게 양보, 스타일러스 추적은 손가락을 세지 않는다). 엔진 진입 판정이 도형 모드의 down 을 포인터 종류 무관(지우개
 * 입력 외)으로 `ShapeDrawing` 에 보내고, caller 의 진입 라우팅이 그 상태를 본 helper 로 routing (mode-driven path — 도형 그리기
 * 시점에 사용자가 손가락 / 스타일러스 / 마우스 모두 사용 가능).
 *
 * @param firstDown 첫 down [androidx.compose.ui.input.pointer.PointerInputChange] (caller 가
 *   awaitFirstDown 으로 획득 + consume 처리).
 * @param documentProvider 현재 [Document] 를 제공하는 lambda. 호출 시점 평가 — leaf 인자 위치에서만
 *   `documentProvider()` 로 역참조하고 지역 고정하지 않는다.
 * @param shapeViewModel [ShapeViewModel] 인스턴스 — startDrawing / updateDrawing / commitShape /
 *   cancelDrawing dispatch 진입점.
 * @param inputCoordinateResolver [InputCoordinateResolver] 인스턴스.
 * @param transformStateProvider 현재 [TransformState] 를 제공하는 lambda (snapshot
 *   `transformState: TransformState` 인자 대신 매 호출 fresh read 를 보장). [InputCoordinateResolver.screenPixelToPageLocalEMU] 의 inverse
 *   transform 결선을 매 호출 fresh read 로 보장 — 본 helper 안 firstHit + drag loop 의 두 호출
 *   site 에 lambda 자체가 cascading. gesture 진행 중 zoom / pan 변화 시점에도 closure stale
 *   capture 를 차단한다.
 * @param transformOriginScreenXProvider 화면 변환 layer pivot X in screen pixels
 *   (Px = viewportWidth / 2) 의 fresh read lambda. 본 helper 안 firstHit + drag loop 의 두 호출
 *   site 에 lambda 자체가 cascading — [InputCoordinateResolver.screenPixelToPageLocalEMU] 가
 *   [TransformState.screenToContent] inverse pivot 에 직접 공급.
 * @param transformOriginScreenYProvider 화면 변환 layer pivot Y in screen pixels
 *   (Py = viewportHeight / 2) 의 fresh read lambda. 본 helper 안 firstHit + drag loop 의 두 호출
 *   site 에 lambda 자체가 cascading — [InputCoordinateResolver.screenPixelToPageLocalEMU] 가
 *   [TransformState.screenToContent] inverse pivot 에 직접 공급.
 * @param dpi content space pixel ↔ EMU 변환의 dpi.
 * @param onTapOutsidePage first hit 이 페이지 사각형 밖(시작 게이트)일 때 호출되는 callback — 호출자가
 *   IME 세션 비활성화를 수행한다(editor Spec §24.5 여백 tap ① 과 같은 처분).
 * @param touchSlop touch slop(화면 px) — 손가락으로 그릴 때 시작 창([DrawingYieldWindow])의 이동 한도.
 * @return 끝난 사유 — 시작 창 안에 닿은 두 번째 손가락(세는 Touch 포인터 2개 이상)이면 [DrawPathEnd.YieldToViewport],
 *   그 밖은 [DrawPathEnd.Finished].
 *
 * @see ShapeViewModel.startDrawing
 * @see ShapeViewModel.updateDrawing
 * @see ShapeViewModel.commitShape
 * @see ShapeViewModel.cancelDrawing
 * @see InputMode.ShapeDrawing
 */
private suspend fun AwaitPointerEventScope.runShapePath(
    firstDown: androidx.compose.ui.input.pointer.PointerInputChange,
    documentProvider: () -> Document,
    shapeViewModel: ShapeViewModel,
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float,
    dpi: Float,
    touchSlop: Float,
    onTapOutsidePage: () -> Unit
): DrawPathEnd {
    // 1. first hit — screen-pixel → page-local EMU 변환.
    //   outer pointerInput Layer(이 EditorInputLayer — outer Box 직접 자식) 좌표 = screen space (zoomed)
    //   → InputCoordinateResolver.screenPixelToPageLocalEMU
    //   의 본문 첫 줄 `transformStateProvider()` invoke 가 fresh TransformState 산출 +
    //   `transformOriginScreenXProvider()` / `transformOriginScreenYProvider()` invoke 가 fresh
    //   screen-px pivot (Px/Py) 산출 → screenToContent inverse 정확 적용 (closure stale capture 차단).
    val firstHit: PageLocalHit = inputCoordinateResolver.screenPixelToPageLocalEMU(
        document = documentProvider(),
        screenX = firstDown.position.x,
        screenY = firstDown.position.y,
        dpi = dpi,
        transformStateProvider = transformStateProvider,
        transformOriginScreenXProvider = transformOriginScreenXProvider,
        transformOriginScreenYProvider = transformOriginScreenYProvider
    ) ?: run {
        // 어느 page 에도 hit 안 함 (cumulative content 영역 밖) — gesture 종료.
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(
                TAG,
                "runShapePath: firstHit miss at content " +
                    "(${firstDown.position.x}, ${firstDown.position.y}) — gesture 종료"
            )
        }
        return DrawPathEnd.Finished
    }

    // 1.5. 시작 게이트 — first hit 이 성립해도 그 지점이 페이지 사각형 밖(교차축 회색)이면
    //    도형 그리기를 시작하지 않는다(여백 tap ① 과 같은 처분으로 정렬, onTapOutsidePage
    //    로 IME 세션 종료 통지).
    if (isTapOutsidePageRect(documentProvider, inputCoordinateResolver, firstHit.pageId, firstDown.position.x, firstDown.position.y, dpi, transformStateProvider, transformOriginScreenXProvider, transformOriginScreenYProvider)) {
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(
                TAG,
                "runShapePath: start gated (outside page rect) at content " +
                    "(${firstDown.position.x}, ${firstDown.position.y}) — 여백 tap ① 처분"
            )
        }
        onTapOutsidePage()
        return DrawPathEnd.Finished
    }

    // 2. owner=band 각인 — firstHit.pageId(도형을 그린 band). geometry 를 표현한 band 가 곧
    //    owner (runStrokePath 와 sibling 정합). dispatch target 은 ShapeViewModel.startDrawing 이
    //    LiveShapeState.ownerPageId 로 각인한 값뿐이며 commitShape 이 그것만 소비한다 — 본 helper
    //    에 별도 target 지역 변수를 두지 않는다(인자 이중화 제거).

    // 3. startDrawing — firstHit.pageId 를 owner 로 각인 + first hit 의 page-local PointEMU 로
    //    ShapeViewModel.liveShapeState 활성화. PointEMU 는 firstHit.point 직접 활용
    //    (PageLocalHit.point: PointEMU 정합).
    shapeViewModel.startDrawing(firstHit.pageId, firstHit.point)

    if (BuildConfig.DEBUG) {
        AndroidLogger.debug(
            TAG,
            "runShapePath startDrawing: ownerPageId=${firstHit.pageId.raw}, " +
                "pageLocalEMU=(${firstHit.point.x}, ${firstHit.point.y})"
        )
    }

    // 4. drag / up loop.
    // 손 뗌 · 시스템 터치 취소 · 두 번째 손가락 핸드오프 어느 것으로도 끝나지 않고 루프를 벗어나면(입력 코루틴 취소 —
    //   pointerInput key 변경 · composition 이탈) 그리던 도형을 거둔다(취소 — 도형 도구 무장 유지).
    var settled = false
    val startWindow = DrawingStartWindow(firstDown, touchSlop)
    try {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Main)
            val windowOpen = startWindow.observe(event.trackedChange(firstDown.id))
            val pressedCount = event.countedTouchCount(firstDown.id)

            // 두 번째 손가락(세는 Touch 포인터 2개 이상) → 시작 창 안이면 그리던 도형과 이 프레임을 엔진에 넘긴다. 도형은
            //   여기서 취소하지 않는다 — 엔진의 2-finger 승격이 낸 ShapeDrawCancel 을 호출자의 펌프가 실행하고, 같은 gesture 가
            //   viewport 조작으로 이어진다. 창이 닫혔으면 그 손가락을 무시하고 계속 그린다(손가락이 추적일 때만 창이 닫힌다 —
            //   마우스 · Unknown 추적은 지금처럼 양보).
            if (pressedCount >= 2 && !windowOpen) {
                startWindow.noteIgnored("runShapePath")
            }
            if (pressedCount >= 2 && windowOpen) {
                if (BuildConfig.DEBUG) {
                    AndroidLogger.debug(TAG, "runShapePath yield: 2-finger detected mid-drawing ${startWindow.describe()}")
                }
                settled = true
                return DrawPathEnd.YieldToViewport(event)
            }

            // 시스템 터치 취소 → 그리던 도형을 버리고 gesture 종료(손 뗌 판정보다 먼저 — runStrokePath 와 같은 이유).
            if (event.isSystemPointerCancel()) {
                shapeViewModel.cancelDrawing()
                if (BuildConfig.DEBUG) {
                    AndroidLogger.debug(TAG, "runShapePath cancelDrawing: system pointer cancel")
                }
                settled = true
                return DrawPathEnd.Finished
            }

            // 추적 포인터(첫 down) — 함께 눌린 다른 포인터(손바닥 등)의 위치가 섞이지 않는다.
            val change = event.trackedChange(firstDown.id)

            if (change.changedToUp()) {
                // up — commitShape (ShapeViewModel 본문이 최소 도형 크기 검증 + owner 각인값 기준
                //   AddOverlay dispatch 자체 수행 — 본 helper 는 dispatch path 부재, 인자 전달 0).
                shapeViewModel.commitShape()
                if (BuildConfig.DEBUG) {
                    AndroidLogger.debug(
                        TAG,
                        "runShapePath commitShape: ownerPageId=${firstHit.pageId.raw}"
                    )
                }
                change.consume()
                settled = true
                return DrawPathEnd.Finished
            } else {
                // drag — owner(firstHit.pageId) 기준 page-local EMU 로 무clamp 사상한 뒤 owner page
                //   사각형으로 축별 clampTo — 이탈한 축만 경계에 고정되고 다른 축은 포인터를
                //   그대로 따른다(in-band 는 항등). ShapeViewModel.liveShapeState 갱신 → ShapeLayer 의
                //   collectAsState 자연 시각화(SSoT 정합).
                //   drag move 좌표 = screen space (zoomed) → 본문 첫 줄 `transformStateProvider()` /
                //   `transformOriginScreenXProvider()` / `transformOriginScreenYProvider()` invoke fresh
                //   read → screen-px pivot (Px/Py) 로 inverse transform 정확 적용 (gesture 진행 중 zoom
                //   anchor 변화 시점에도 closure stale capture 차단).
                val ownerLocal = inputCoordinateResolver.screenPixelToOwnerPageLocalEMU(
                    document = documentProvider(),
                    screenX = change.position.x,
                    screenY = change.position.y,
                    ownerPageId = firstHit.pageId,
                    dpi = dpi,
                    transformStateProvider = transformStateProvider,
                    transformOriginScreenXProvider = transformOriginScreenXProvider,
                    transformOriginScreenYProvider = transformOriginScreenYProvider
                )
                val ownerRect = ownerPageRectEmu(documentProvider, firstHit.pageId)
                if (ownerLocal != null && ownerRect != null) {
                    shapeViewModel.updateDrawing(ownerLocal.clampTo(ownerRect))
                }
                // null (owner page 미발견) 인 프레임만 frame skip. 문서 주축 범위 밖 프레임도 위 축별 clamp 를
                //   거친다 — 벗어난 축만 경계에 머물고 다른 축은 포인터를 따른다.
                change.consume()
            }
        }
    } finally {
        if (!settled) {
            shapeViewModel.cancelDrawing()
        }
    }
}

/**
 * owner page 사각형(page-local EMU `[0,W]×[0,H]`) — [documentProvider] 를 leaf 인자 위치에서
 * 역참조한다. 어댑터가 `documentProvider()` 의 파생·체이닝 결과를 지역 변수에 고정하면 stale
 * 문서가 되살아나므로(`ProviderFreshnessUnitGuardTest` leg B 의 구조 정규식이 그 형태를 검출한다)
 * 호출부는 `ownerPageRectEmu(documentProvider, …)` 로 받는다 — [isTapOutsidePageRect] 의 명명 인자
 * 역참조와 같은 합법형이다. [pageId] 가 [Document.pages] 에 없으면 null(production 도달 불가 —
 * [pageId] 는 같은 문서에서 나온 [PageLocalHit] 의 소속 page 다).
 */
private fun ownerPageRectEmu(documentProvider: () -> Document, pageId: PageId): RectEMU? =
    documentProvider().findPage(pageId)?.pageSettings?.pageSize?.toRectEMU()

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
 * - `ElementCancel` → cancelTransform(원복). consume 0 — 2-finger 승격이면 직후 같은 프레임에서 합성되는
 *   `ViewportTransform` 이 입력을 consume 하고(2-finger 흡수), 시스템 터치 취소([GestureEvent.Cancel])면
 *   떨어짐이 이미 소비된 채 도착한다.
 * - `Deselect` → deselectAll + `dispatchTapAtScreenPixel`(해제 + 커서이동) → consume
 *   (`TextTap` 과 동일하게 실효 커서 배치를 확정).
 * - `ElementContextMenu` / `TextLongPress` / `ElementDeselect` → 실행(신호 emit / `SelectWordAt`
 *   dispatch / 해제) 후 consume 0.
 * - `ElementTap` / `None` → consume 0 (선택 신호 / 종료 신호).
 *
 * # 좌표 비대칭 (진행 좌표 = raw px / grab base = EMU)
 *
 * `ElementDragTo.pos` 는 raw screen px 이며, EMU 변환은 본 함수가 실행 시점에 fresh read 한다
 * (drag 중 외부 zoom 변경에도 정확). element drag 는 `screenPixelToContentGlobalEMU`(per-page
 * clamp 없는 content-global unzoomed EMU 단일 연속 공간)로, 텍스트 액션은 `screenPixelToPageLocalEMU`(per-page
 * band-local)로 변환한다. 배치 액션의 변환은 [resolvePlacementStart] · [resolvePlacementMove] 가 한다. grab base 만 down 시점
 * 1회 baking 한다.
 *
 * @param event 현재 프레임의 [PointerEvent] (2-finger `ViewportTransform` consume 시 모든 change 를
 *   consume 하는 source). down 주입 / long-press timeout 경로처럼 단일 프레임이 없을 때는 null —
 *   이 경우 `ViewportTransform` consume 은 [change] 단일로 처리한다. default null.
 * @param trackedId 이 gesture 의 추적 포인터(첫 down) — `ViewportTransform` consume 의 두 손가락 판정
 *   (`countedTouchCount`)이 그 종류를 본다. [change] 의 id 로 대신하지 않는다(프레임에 추적 포인터가 없으면 첫 change 다).
 * @param rotationSnapEnabled 회전 스냅 설정 — `ElementDragTo` 의 회전이 [event] 의 Shift 와 함께 [rotationSnapActive] 로
 *   이 프레임의 스냅 여부를 정한다.
 */
private fun executeActions(
    actions: List<GestureAction>,
    change: PointerInputChange,
    ctx: GestureContext,
    documentProvider: () -> Document,
    elementControllers: ElementControllerSet?,
    editorViewModel: EditorViewModel,
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float,
    dpi: Float,
    onTapDispatched: () -> Unit,
    onTextSelectionDispatching: () -> Unit,
    onTextSelectionDispatched: () -> Unit,
    onSelectionChanging: () -> Unit,
    onViewportTransform: (TransformState) -> Unit,
    onTapOutsidePage: () -> Unit,
    formulaAt: (PageId, PointEMU, LayoutBasis?) -> FormulaTarget?,
    onFormulaTapped: (FormulaTarget) -> Unit,
    imeSessionActiveProvider: () -> Boolean,
    rotationSnapEnabled: Boolean,
    viewportCalculator: ViewportCalculator?,
    viewportSizeProvider: () -> IntSize,
    edgeBandPx: Float,
    density: Float,
    session: ElementManipulationSession,
    textSession: TextSelectionGestureSession,
    placementSession: PlacementGestureSession,
    drawingCancel: DrawingCancelHooks,
    trackedId: PointerId,
    lassoController: LassoSelectionController? = null,
    event: PointerEvent? = null
) {
    for (action in actions) {
        when (action) {
            // ── Element grab / drag / release / cancel / tap / contextmenu ──────────
            is GestureAction.ElementGrab -> {
                if (elementControllers != null) {
                    // element 선택은 텍스트 선택을 접는다 — 그 전에 편집형 칸의 편집을 확정한다
                    onSelectionChanging()
                    executeElementGrab(
                        action.hit,
                        elementControllers,
                        session,
                        documentProvider,
                        inputCoordinateResolver,
                        dpi
                    )
                    change.consume()
                }
            }

            is GestureAction.BundleGrab -> {
                if (lassoController != null) {
                    onSelectionChanging()
                    executeBundleGrab(action.hit, lassoController, session, documentProvider, inputCoordinateResolver, dpi)
                    change.consume()
                }
            }

            GestureAction.BundleContextMenu -> {
                // 묶음 위 손가락의 손 뗌 · long-press — 메뉴를 (다시) 띄운다. consume 0 — Timeout 경로의 change 는 이미 받은 down 이다.
                lassoController?.requestMenu()
            }

            is GestureAction.ElementDragTo -> {
                val bundle = session.bundle
                if (bundle != null) {
                    executeBundleDrag(
                        bundle = bundle,
                        documentProvider = documentProvider,
                        pos = action.pos,
                        session = session,
                        inputCoordinateResolver = inputCoordinateResolver,
                        transformStateProvider = transformStateProvider,
                        transformOriginScreenXProvider = transformOriginScreenXProvider,
                        transformOriginScreenYProvider = transformOriginScreenYProvider,
                        dpi = dpi
                    )
                    change.consume()
                    continue
                }
                executeElementDrag(
                    documentProvider = documentProvider,
                    pos = action.pos,
                    session = session,
                    inputCoordinateResolver = inputCoordinateResolver,
                    transformStateProvider = transformStateProvider,
                    transformOriginScreenXProvider = transformOriginScreenXProvider,
                    transformOriginScreenYProvider = transformOriginScreenYProvider,
                    dpi = dpi,
                    rotationSnap = rotationSnapActive(rotationSnapEnabled, event?.keyboardModifiers)
                )
                change.consume()
            }

            is GestureAction.ElementRelease -> {
                val bundle = session.bundle
                if (bundle != null) {
                    session.bundle = null
                    bundle.finishMove()
                } else {
                    session.activeController?.finishTransform()
                }
                change.consume()
            }

            is GestureAction.ElementCancel -> {
                // 2-finger 승격 · 시스템 터치 취소 — 원복. consume 0 — 2-finger 승격이면 같은 프레임 합성
                //   ViewportTransform 이 consume, 시스템 취소면 떨어짐이 이미 소비된 채 도착한다.
                val bundle = session.bundle
                if (bundle != null) {
                    session.bundle = null
                    bundle.cancelMove()
                } else {
                    session.activeController?.cancelTransform()
                }
            }

            is GestureAction.ElementTap -> {
                // 현 라이프사이클 보존 — select + beginTransform → finishTransform(dirty-guard
                // dispatch 0). 이동 0 이므로 dirty-guard 가 ReplaceOverlay 를 생략한다.
                if (elementControllers != null) {
                    onSelectionChanging()
                    executeElementGrab(
                        action.hit,
                        elementControllers,
                        session,
                        documentProvider,
                        inputCoordinateResolver,
                        dpi
                    )
                    session.activeController?.finishTransform()
                }
            }

            is GestureAction.ElementContextMenu -> {
                if (elementControllers != null) {
                    onSelectionChanging()
                    executeElementContextMenu(action.hit, elementControllers)
                }
            }

            is GestureAction.ElementDeselect -> {
                // long-press 보조 액션 — 해제만. 커서 이동은 동반하지 않는다(Deselect 와 구분).
                // VM hook 경유(deselectAll) — raw controller.deselect() 직접 호출 금지(crop 커밋·스타일 복원 누락).
                elementControllers?.deselectAll()
                // consume 0 — Timeout 경로의 change 는 이미 받은 down 이다(TextLongPress·ElementContextMenu 와 동형).
            }

            is GestureAction.Deselect -> {
                // 해제 + 커서이동 — 이 액션은 두 생산자에서 온다: Empty(page 밖·2-finger 프레임
                // baking, PointerUp) + TextWithElementSelected(page 안·element 선택, long-press
                // 로 번지기 전 손을 뗀 tap, PointerUp). 두 갈래 모두 선택을 해제하고 동시에 그
                // 위치로 텍스트 커서를 이동한다. Deselect(GestureAction.kt) 는 좌표 미보유 data
                // object 이므로 up 위치 (change.position, PointerUp 의 screen-pixel) 를 좌표원으로
                // 사용한다. 이 up-position 은 엔진이 TextTap 에 baking 하는 event.pos 와 동일하므로
                // TextTap 경로와 좌표원 정합.
                // dispatchTapAtScreenPixel 은 page 밖(hit==null) 시 MoveCursor dispatch 는 0 이지만
                // 조건 없이 collapseSelectionIfActive() 를 호출하므로, page 밖 Empty 는
                // 해제(element) + 텍스트 선택·메뉴 소거(collapse) 가 한 탭에 함께 성립한다.
                // 조작 하나의 해석 문서 — 칸 확정 훅 앞에서 화면에 그려진 문서를 잡는다. 잉크 경로가 넘긴 tap 이면 훅은
                //   이미 잉크 경로 첫머리에서 불렸으므로 그때 잡은 문서를 쓴다(documentProvider KDoc 예외)
                val basis = textSession.inkStartBasis ?: documentProvider()
                onSelectionChanging()
                elementControllers?.deselectAll()
                val deselectDispatched = dispatchTapAtScreenPixel(
                    documentProvider = { basis },
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = inputCoordinateResolver,
                    transformStateProvider = transformStateProvider,
                    transformOriginScreenXProvider = transformOriginScreenXProvider,
                    transformOriginScreenYProvider = transformOriginScreenYProvider,
                    dpi = dpi,
                    screenX = change.position.x,
                    screenY = change.position.y,
                    pointerType = change.type,
                    onTapDispatched = onTapDispatched,
                    onTapOutsidePage = onTapOutsidePage,
                    resumesEditing = !imeSessionActiveProvider(),
                    layoutBasis = LayoutBasis(basis)
                )
                // 더블탭·트리플탭 escalation — 실제 MoveCursor dispatch 로 끝난 tap 만 사슬을 잇는다.
                if (deselectDispatched) {
                    textSession.tapNote = TapNote(change.uptimeMillis, change.position.toPointPx(), basis)
                }
                change.consume()
            }

            // ── Text ────────────────────────────────────────────────────────────────
            is GestureAction.TextTap -> {
                // 조작 하나의 해석 문서 — 칸 확정 훅 앞에서 화면에 그려진 문서를 잡는다. 잉크 경로가 넘긴 tap 이면 훅은
                //   이미 잉크 경로 첫머리에서 불렸으므로 그때 잡은 문서를 쓴다(documentProvider KDoc 예외)
                val basis = textSession.inkStartBasis ?: documentProvider()
                // 커서 이동(여백 tap 이면 선택 접기)보다 먼저 — 편집형 칸의 편집을 지금 선택에 확정한다
                onSelectionChanging()
                // 지점 아래 글자가 수식이면 커서를 놓지 않고 그 수식의 편집 패널을 연다(ADR-0290) — 세션 활성 · tap 사슬 없음
                val formula = formulaAtScreenPixel(
                    documentProvider = { basis },
                    formulaAt = formulaAt,
                    inputCoordinateResolver = inputCoordinateResolver,
                    transformStateProvider = transformStateProvider,
                    transformOriginScreenXProvider = transformOriginScreenXProvider,
                    transformOriginScreenYProvider = transformOriginScreenYProvider,
                    dpi = dpi,
                    screenX = action.pos.x,
                    screenY = action.pos.y,
                    layoutBasis = LayoutBasis(basis)
                )
                if (formula != null) {
                    onFormulaTapped(formula)
                    change.consume()
                    continue
                }
                val tapDispatched = dispatchTapAtScreenPixel(
                    documentProvider = { basis },
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = inputCoordinateResolver,
                    transformStateProvider = transformStateProvider,
                    transformOriginScreenXProvider = transformOriginScreenXProvider,
                    transformOriginScreenYProvider = transformOriginScreenYProvider,
                    dpi = dpi,
                    screenX = action.pos.x,
                    screenY = action.pos.y,
                    pointerType = change.type,
                    onTapDispatched = onTapDispatched,
                    onTapOutsidePage = onTapOutsidePage,
                    resumesEditing = !imeSessionActiveProvider(),
                    layoutBasis = LayoutBasis(basis)
                )
                // 더블탭·트리플탭 escalation — 실제 MoveCursor dispatch 로 끝난 tap 만 사슬을 잇는다.
                if (tapDispatched) {
                    textSession.tapNote = TapNote(change.uptimeMillis, change.position.toPointPx(), basis)
                }
                change.consume()
            }

            is GestureAction.TextLongPress -> {
                // 잉크 경로가 넘긴 long-press 면 잉크 경로 첫머리가 훅 앞에서 잡은 문서를 쓴다(TextTap 과 같다)
                val basis = textSession.inkStartBasis ?: documentProvider()
                onSelectionChanging()
                onTextSelectionDispatching()
                val outcome = dispatchSelectTextAtScreenPixel(
                    documentProvider = { basis },
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = inputCoordinateResolver,
                    transformStateProvider = transformStateProvider,
                    transformOriginScreenXProvider = transformOriginScreenXProvider,
                    transformOriginScreenYProvider = transformOriginScreenYProvider,
                    dpi = dpi,
                    screenX = action.pos.x,
                    screenY = action.pos.y,
                    pointerType = change.type,
                    unit = TextSelectionUnit.Word,
                    onDispatched = onTextSelectionDispatched,
                    layoutBasis = LayoutBasis(basis)
                )
                // 단어가 실제로 선택됐을 때만(WordSelected) 손을 떼지 않고 이어지는 드래그
                //   arm 에 진입한다. 그 밖(WordAbsentCaretPlaced·NoOp·미발생 null)은 dragActive
                //   가 false 로 남아 호출자(long-press deadline 경과 직후의 유지 드래그 게이트)가
                //   Cancel 을 주입해 arm 을 내린다 — 여기서 엔진 상태를 직접 판단·override 하지
                //   않는다.
                if (outcome is ExecutionOutcome.WordSelected) {
                    beginSelectionDrag(
                        edge = SelectionEdge.End,
                        downPx = action.pos,
                        tapCount = ctx.tapCount,
                        textSession = textSession,
                        editorViewModel = editorViewModel,
                        documentProvider = documentProvider,
                        inputCoordinateResolver = inputCoordinateResolver,
                        transformStateProvider = transformStateProvider,
                        transformOriginScreenXProvider = transformOriginScreenXProvider,
                        transformOriginScreenYProvider = transformOriginScreenYProvider,
                        dpi = dpi
                    )
                }
                // down consume — arm 이 이어지면(SelectionDragging) 물론이고, 미성립이라도
                //   호출자가 곧 Cancel 을 주입해 제스처가 그 경로로 종료되므로, 이 down 을
                //   소비하지 않은 채로 남기지 않는다(손을 떼지 않고 이어지는 드래그로 arm 이
                //   남을 수 있어 이 함수가 down 소비를 소유한다).
                change.consume()
            }

            // ── Viewport — 단일 레이어 합류 (1-finger pan + 2-finger zoom + pan) ─────────
            is GestureAction.ViewportTransform -> {
                executeViewportTransform(
                    action = action,
                    change = change,
                    event = event,
                    trackedId = trackedId,
                    documentProvider = documentProvider,
                    transformStateProvider = transformStateProvider,
                    onViewportTransform = onViewportTransform,
                    viewportCalculator = viewportCalculator,
                    viewportSizeProvider = viewportSizeProvider,
                    dpi = dpi
                )
            }

            // ── Stroke / Shape 취소 — 그리기 경로 핸드오프(두 번째 손가락)에서 엔진이 낸다 ──────────
            // 그리기 경로는 두 번째 손가락 프레임에서 스스로 취소하지 않고 진행 상태와 그 프레임을 엔진에 넘긴다. 엔진의
            //   2-finger 승격이 [취소, ViewportTransform] 을 내고, 여기서 진행 획 · 지우개 커서 · 라이브 도형을 거둔다.
            //   consume 0 — 같은 프레임의 ViewportTransform 이 입력을 consume 한다.
            GestureAction.StrokeCancel -> drawingCancel.onStrokeCancel()
            GestureAction.ShapeDrawCancel -> drawingCancel.onShapeCancel()
            GestureAction.LassoCancel -> drawingCancel.onLassoCancel()

            // ── Image placement (배치 모드 고스트 끌기) ─────────────────────────────────
            is GestureAction.PlacementStart -> {
                // 누르기 — 페이지 사각형 안이면 세션 활성 + 고스트, 밖(문서 밖 · 교차축 회색)이면 이 gesture
                //   전체 비활성(이후 끌어 들어와도 고스트를 만들지 않는다). down 은 어느 쪽이든 소비한다.
                val start = resolvePlacementStart(
                    documentProvider = documentProvider,
                    resolver = inputCoordinateResolver,
                    screenX = action.pos.x,
                    screenY = action.pos.y,
                    dpi = dpi,
                    transformStateProvider = transformStateProvider,
                    transformOriginScreenXProvider = transformOriginScreenXProvider,
                    transformOriginScreenYProvider = transformOriginScreenYProvider
                )
                placementSession.start(start)?.let { placementSession.onGhost(it.pageId, it.point) }
                change.consume()
            }
            is GestureAction.PlacementMove -> {
                val point = if (placementSession.active) {
                    resolvePlacementMove(
                        documentProvider = documentProvider,
                        resolver = inputCoordinateResolver,
                        screenX = action.pos.x,
                        screenY = action.pos.y,
                        dpi = dpi,
                        transformStateProvider = transformStateProvider,
                        transformOriginScreenXProvider = transformOriginScreenXProvider,
                        transformOriginScreenYProvider = transformOriginScreenYProvider
                    )
                } else {
                    null
                }
                placementSession.move(point)?.let { placementSession.onGhost(it.pageId, it.point) }
                change.consume()
            }
            GestureAction.PlacementEnd -> {
                placementSession.end()?.let { placementSession.onCommit(it.pageId, it.point) }
                change.consume()
            }
            GestureAction.PlacementCancel -> {
                // 고스트만 거둔다(배치 모드 유지). consume 0 — 2-finger 승격이면 같은 프레임의
                //   ViewportTransform 이 입력을 consume 하고, 시스템 터치 취소면 떨어짐이 이미 소비된 채
                //   도착한다(ElementCancel 과 같은 처분).
                if (placementSession.cancel()) {
                    placementSession.onGhostClear()
                }
            }

            // ── Selection drag(핸들 grab·long-press 유지) ────────────────────────────
            is GestureAction.SelectionHandleGrab -> {
                // 역할 정렬 1회 — 잡은 끝(Document 순서)이 focus 가 아니면 anchor/focus 를
                //   교환한다(Undo 비기록·Document 무변동). 이어 grab 오프셋을 계산한다 —
                //   downPx 는 이 gesture 의 down 위치([TextSelectionGestureSession.downPx],
                //   Timeout 유지·slop 초과 즉시 이동 두 트리거에서 동일 의미)다.
                editorViewModel.dispatch(EditorCommand.AlignSelectionFocus(action.hit.edge))
                beginSelectionDrag(
                    edge = action.hit.edge,
                    downPx = textSession.downPx ?: change.position.toPointPx(),
                    tapCount = ctx.tapCount,
                    textSession = textSession,
                    editorViewModel = editorViewModel,
                    documentProvider = documentProvider,
                    inputCoordinateResolver = inputCoordinateResolver,
                    transformStateProvider = transformStateProvider,
                    transformOriginScreenXProvider = transformOriginScreenXProvider,
                    transformOriginScreenYProvider = transformOriginScreenYProvider,
                    dpi = dpi
                )
                change.consume()
            }

            is GestureAction.SelectionDragTo -> {
                // nowMs — move 는 실 change 의 uptimeMillis, tick(합성 재주입, event==null)은 주입
                //   시계(tickClock)의 실 시각. 두 값이 같은 시각축이라(축 계약은 LocalUptimeClock)
                //   한 타이머에 이어 적분되며, tick 이 명목(TICK_MS)보다 늦게 깨어나도 그 실 경과가
                //   그대로 스텝에 실린다(상한은 executeSelectionDragFrame 의 MAX_STEP_DT_MS).
                val nowMs = if (event == null) textSession.tickClock() else change.uptimeMillis
                executeSelectionDragFrame(
                    pointerPx = action.pos,
                    change = change,
                    nowMs = nowMs,
                    textSession = textSession,
                    editorViewModel = editorViewModel,
                    documentProvider = documentProvider,
                    inputCoordinateResolver = inputCoordinateResolver,
                    transformStateProvider = transformStateProvider,
                    transformOriginScreenXProvider = transformOriginScreenXProvider,
                    transformOriginScreenYProvider = transformOriginScreenYProvider,
                    viewportSizeProvider = viewportSizeProvider,
                    dpi = dpi,
                    edgeBandPx = edgeBandPx,
                    density = density,
                    onViewportTransform = onViewportTransform,
                    viewportCalculator = viewportCalculator
                )
                change.consume()
            }

            GestureAction.SelectionDragEnd -> {
                // release / 2-finger 승격 / 취소 신호 공용(원복 없음) — consume 0(release
                //   경로의 change 는 이미 PointerUp 판정에서 소비될 필요가 없는 종료 신호).
                endSelectionDrag(textSession)
            }

            // ── 더블탭·트리플탭 escalation (gesture Spec §10 · ADR-0116) ──────────────
            is GestureAction.TextMultiTap -> {
                val unit = textMultiTapUnit(action.count)
                // 사슬 첫 tap 이 해석한 문서를 잇는다 — 첫 tap 이 칸을 확정했으면 지금 화면은 확정 뒤 문서지만 사용자가 겨눈 글자는
                //   첫 tap 때 본 글자다. 첫 tap 이 손가락 펜 켬의 손가락이었으면 그 tap 이 잉크 경로 첫머리에서 잡은 문서가
                //   사슬에 남는다. 사슬 기준이 없으면 칸 확정 훅 앞에서 화면에 그려진 문서를 잡는다(documentProvider KDoc 예외)
                val basis = textSession.chainBasis ?: documentProvider()
                onSelectionChanging()
                onTextSelectionDispatching()
                val outcome = dispatchSelectTextAtScreenPixel(
                    documentProvider = { basis },
                    editorViewModel = editorViewModel,
                    inputCoordinateResolver = inputCoordinateResolver,
                    transformStateProvider = transformStateProvider,
                    transformOriginScreenXProvider = transformOriginScreenXProvider,
                    transformOriginScreenYProvider = transformOriginScreenYProvider,
                    dpi = dpi,
                    screenX = action.pos.x,
                    screenY = action.pos.y,
                    pointerType = change.type,
                    unit = unit,
                    onDispatched = onTextSelectionDispatched,
                    layoutBasis = LayoutBasis(basis)
                )
                if (outcome != null) {
                    // 성립 — 더블탭·트리플탭 사슬은 계속된다(같은 해석 문서로).
                    textSession.tapNote = TapNote(change.uptimeMillis, change.position.toPointPx(), basis)
                    if (BuildConfig.DEBUG) {
                        AndroidLogger.debug(TAG, "TextMultiTap count=${action.count} unit=$unit")
                    }
                } else {
                    // 미발생(hit null · 페이지 사각형 밖) — dispatchTapAtScreenPixel 과 같은 두
                    //   술어라 단일 tap 처분(collapseSelectionIfActive + onTapOutsidePage)으로
                    //   낙하한다. 이 낙하는 tap 사슬을 잇지 않는다(같은 두 술어에서 이 함수도
                    //   항상 false 를 반환한다).
                    dispatchTapAtScreenPixel(
                        documentProvider = { basis },
                        editorViewModel = editorViewModel,
                        inputCoordinateResolver = inputCoordinateResolver,
                        transformStateProvider = transformStateProvider,
                        transformOriginScreenXProvider = transformOriginScreenXProvider,
                        transformOriginScreenYProvider = transformOriginScreenYProvider,
                        dpi = dpi,
                        screenX = action.pos.x,
                        screenY = action.pos.y,
                        pointerType = change.type,
                        onTapDispatched = onTapDispatched,
                        onTapOutsidePage = onTapOutsidePage,
                        resumesEditing = !imeSessionActiveProvider(),
                        layoutBasis = LayoutBasis(basis)
                    )
                }
                change.consume()
            }

            GestureAction.None -> {
                // no-op.
            }
        }
    }
}

/**
 * 선택 핸들 grab — 잡은 끝의 grab 오프셋을 계산하고 [TextSelectionGestureSession] 을
 * 드래그 진행 상태로 전이시킨다.
 *
 * [anchorsProvider]([TextSelectionGestureSession.anchorsProvider], 같은 세대 `layoutEngine`
 * 직접 질의 provider)가 `null` 을 반환하면(핸들이 이미 사라졌거나 provider 미배선)
 * [TextSelectionGestureSession.dragActive] 를 false 로 남긴다 — Timeout 으로 진입한 경우는
 * long-press deadline 경과 직후의 유지 드래그 게이트가, slop 초과 이동으로 진입한 경우는 같은
 * 전이의 `SelectionDragTo` 실행([executeSelectionDragFrame] 의 grab 미성립 방어 → 다음 pumpLoop
 * 반복의 `Cancel` 주입)이 그 미성립을 관측해 arm 을 정리한다(어댑터가 엔진 상태를 직접
 * override 하지 않는다).
 *
 * grab 오프셋 기준점은 시각 anchor(좌하/우하)가 아니라 [SelectionHandleAnchors.startFocusRef] /
 * [SelectionHandleAnchors.endFocusRef](rect 안쪽 x · 세로 중앙)다 — 시각 anchor 를 그대로 쓰면
 * `hitTestText` 가 다음 줄에 붙어버리는 오차가 생기기 때문이다.
 *
 * @param edge 잡은 선택 끝.
 * @param downPx 이 gesture 의 down 위치([TextSelectionGestureSession.downPx]) — 핸들 직접
 *   grab·long-press 유지 드래그 두 진입점(gesture Spec §8.3) 모두 같은 down 위치를 가리킨다
 *   (editor Spec §24.9).
 * @param tapCount 이 gesture 의 `GestureContext.tapCount` — 세션에 실어 로그 앵커에 찍는다(판정 무관).
 */
internal fun beginSelectionDrag(
    edge: SelectionEdge,
    downPx: PointPx,
    tapCount: Int,
    textSession: TextSelectionGestureSession,
    editorViewModel: EditorViewModel,
    documentProvider: () -> Document,
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float,
    dpi: Float
) {
    val anchors = textSession.anchorsProvider() ?: return
    val focusRef = if (edge == SelectionEdge.Start) anchors.startFocusRef else anchors.endFocusRef
    val focusRefScreenPx = inputCoordinateResolver.pageLocalEmuToScreenPx(
        document = documentProvider(),
        pageId = focusRef.pageId,
        anchor = focusRef.point,
        dpi = dpi,
        transformStateProvider = transformStateProvider,
        transformOriginScreenXProvider = transformOriginScreenXProvider,
        transformOriginScreenYProvider = transformOriginScreenYProvider
    ) ?: return

    textSession.edge = edge
    textSession.grabOffsetPx = PointPx(downPx.x - focusRefScreenPx.x, downPx.y - focusRefScreenPx.y)
    textSession.lastSelfSelection = editorViewModel.selection.value
    textSession.tapCount = tapCount
    textSession.dragActive = true
    textSession.onDragActiveChanged(true)
    if (BuildConfig.DEBUG) {
        AndroidLogger.debug(TAG, "selLifecycle trigger=handleDrag phase=grab edge=$edge tapCount=${textSession.tapCount}")
    }
}

/**
 * 선택 드래그 진행 프레임 — [TextSelectionGestureSession.lastChange] 선기록 → grab 미성립 방어 →
 * 외부 소거 관측 → 가장자리 자동 스크롤 → grab 오프셋 보상 → [EditorCommand.ExtendSelection]
 * dispatch.
 *
 * 진입 즉시 [change] 를 [TextSelectionGestureSession.lastChange] 에 기록한다 — 아래 어떤 조기
 * 반환(grab 미성립·① 외부 소거)이 오더라도 pumpLoop 의 abort 재주입이 재사용할 change 가 이미
 * 있어야 한다. `edge`/`grabOffsetPx` 가 아직 없으면(grab 미성립) [TextSelectionGestureSession
 * .aborted] 를 세우고 반환한다.
 *
 * ① 외부 소거 관측 — `(직전 자기 dispatch 직후의 selection 값 ≠ 현재 값) ∧ collapsed` 이거나
 * `!imeSessionActiveProvider()` 이면 [TextSelectionGestureSession.aborted] 를 세우고 dispatch 를
 * 생략한다(검사는 dispatch **앞**).
 *
 * ② 가장자리 자동 스크롤(armed-by-exit, renderer Spec §22 · ADR-0117 — editor Spec §24.9 위임) —
 * [edgeVector] 가 `null`(밴드 밖)이면
 * [TextSelectionGestureSession.edgeArmed] 를 세우고 스텝 타이머를 리셋한다. armed 상태에서 밴드
 * 안이면: 밴드 진입 첫 프레임(`lastEdgeStepUptimeMs == null`)은 타이머만 기동하고(스텝 0), 그
 * 뒤로는 `Δt = clamp(nowMs − lastEdgeStepUptimeMs, 0, MAX_STEP_DT_MS)` 를 [speedPxPerSec]
 * (침투 깊이 → dp/s 선형보간 → [density] 로 px/s 환산)에 적분한 [edgeStepPx] 만큼
 * [applyViewportAction] 으로 pan 한다(`skipIfUnchanged = true` — 문서 끝 등 무변화 write 를
 * 억제해 래치·recomposition 을 만들지 않는다). 이 write 는 [TextSelectionGestureSession] 이 아닌
 * [applyViewportAction] 의 [viewportCascade] → `constrainTransform` 을 거치므로 뒤이은 ③ 의
 * 좌표 역변환이 pan 뒤 transform 을 그대로(fresh read) 반영한다.
 *
 * ③ `target = pointerPx − grabOffsetPx` 를 (② 의 pan 을 반영한 fresh) page-local EMU 로
 * 역변환해 성립하면 [EditorCommand.ExtendSelection] 을 dispatch 한다 — 정지한 손가락이 가장자리
 * tick 만으로 스크롤 중이어도, 화면이 흐르는 동안 목표점의 문서 좌표가 함께 바뀌므로 매 프레임
 * (또는 tick)마다 재dispatch 해야 하이라이트가 스크롤을 따라간다.
 *
 * ④ 다음 프레임의 외부 소거 판정 기준으로 [TextSelectionGestureSession.lastSelfSelection] /
 * [TextSelectionGestureSession.lastPointerPx] / [TextSelectionGestureSession.lastChange] 를 갱신한다.
 *
 * @param nowMs 이 프레임의 시각(ms) — move 는 실 이벤트의 `uptimeMillis`, tick(합성 재주입)은
 *   [TextSelectionGestureSession.tickClock] 의 실 시각(호출부 계산). 두 값은 같은 시각축이라
 *   (축 계약은 [LocalUptimeClock]) 한 타이머에 이어 적분되고, 가상 시계(compose-ui-test) 에서는
 *   이벤트 시각과 `mainClock` 이 같은 축이라 리터럴이 결정론적이다.
 * @param edgeBandPx 가장자리 밴드 폭(화면 px, 어댑터가 dp→px 1회 환산).
 * @param density 가장자리 자동 스크롤 속도(dp/s → px/s) 환산의 density.
 * @param onViewportTransform ② 의 pan write 가 실제로 일어났을 때 호출자에게 전달하는 콜백
 *   ([applyViewportAction] 로 위임).
 * @param viewportCalculator ② 의 pan 이 거치는 [ViewportCalculator.constrainTransform] 소스.
 *   `null` 이면 pan 을 적용하지 않는다([applyViewportAction] 가드).
 */
internal fun executeSelectionDragFrame(
    pointerPx: PointPx,
    change: PointerInputChange,
    nowMs: Long,
    textSession: TextSelectionGestureSession,
    editorViewModel: EditorViewModel,
    documentProvider: () -> Document,
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float,
    viewportSizeProvider: () -> IntSize,
    dpi: Float,
    edgeBandPx: Float,
    density: Float,
    onViewportTransform: (TransformState) -> Unit,
    viewportCalculator: ViewportCalculator?
) {
    // pumpLoop 의 abort 재주입(⑴)이 재사용할 마지막 change — ①(외부 소거)이 곧바로 return 하는
    //   첫 프레임에도 값이 있어야 하므로 어떤 조기 반환보다 먼저 기록한다.
    textSession.lastChange = change
    val edge = textSession.edge
    val grabOffset = textSession.grabOffsetPx
    if (edge == null || grabOffset == null) {
        // SelectionHandleGrab 미성립(provider null 등) — dragActive 는 여전히 false 라 이
        //   프레임이 실행돼선 안 된다. abort 를 세워 pumpLoop 가 다음 반복에서 Cancel 을
        //   주입하게 한다 — 세우지 않으면 엔진이 SelectionDragging 에 머물며 포인터를
        //   release 까지 계속 삼킨다.
        textSession.aborted = true
        return
    }

    // ① 외부 소거 관측 — 값 비교(자기 산물이 아닌 collapse) 또는 세션 비활성.
    val currentSelection = editorViewModel.selection.value
    val selfSelectionChanged = textSession.lastSelfSelection != null &&
        currentSelection != textSession.lastSelfSelection &&
        currentSelection.isCollapsed
    if (selfSelectionChanged || !textSession.imeSessionActiveProvider()) {
        textSession.aborted = true
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(TAG, "selLifecycle trigger=handleDrag phase=abort edge=$edge tapCount=${textSession.tapCount}")
        }
        return
    }

    // ② 가장자리 자동 스크롤(armed-by-exit) — raw 손가락 px 기준(그랩 오프셋 보정 전).
    val viewportSize = viewportSizeProvider()
    if (viewportSize.width > 0 && viewportSize.height > 0) {
        val vector = edgeVector(
            pointerPx = Offset(pointerPx.x, pointerPx.y),
            viewportSize = viewportSize,
            bandPx = edgeBandPx
        )
        if (vector == null) {
            textSession.edgeArmed = true
            textSession.lastEdgeStepUptimeMs = null
        } else if (textSession.edgeArmed) {
            val lastStepUptimeMs = textSession.lastEdgeStepUptimeMs
            if (lastStepUptimeMs == null) {
                // 밴드 진입 첫 프레임 — 타이머만 기동, 스텝 0(경과 시간이 아직 없다).
                textSession.lastEdgeStepUptimeMs = nowMs
            } else {
                val dtMillis = (nowMs - lastStepUptimeMs)
                    .coerceIn(0L, TextSelectionEdgeScroll.MAX_STEP_DT_MS)
                textSession.lastEdgeStepUptimeMs = nowMs
                val speed = speedPxPerSec(
                    penetration = vector.penetration,
                    minSpeed = TextSelectionEdgeScroll.MIN_SPEED_DP_PER_SEC * density,
                    maxSpeed = TextSelectionEdgeScroll.MAX_SPEED_DP_PER_SEC * density
                )
                val stepPx = edgeStepPx(speed, dtMillis)
                if (stepPx > 0f) {
                    val panDelta = edgePanDelta(vector.ex to vector.ey, stepPx)
                    val written = applyViewportAction(
                        action = GestureAction.ViewportTransform(
                            centroid = pointerPx,
                            factor = 1f,
                            panDelta = panDelta
                        ),
                        documentProvider = documentProvider,
                        transformStateProvider = transformStateProvider,
                        onViewportTransform = onViewportTransform,
                        viewportCalculator = viewportCalculator,
                        viewportSizeProvider = viewportSizeProvider,
                        dpi = dpi,
                        skipIfUnchanged = true
                    )
                    if (BuildConfig.DEBUG) {
                        // write=true|false — 문서 끝 clamp 로 transform 이 불변이면(skipIfUnchanged)
                        //   false. 실기기 '문서 끝 정지' 판정은 이 값의 연속 false 를 읽는다.
                        AndroidLogger.debug(TAG, "edgeScroll dt=$dtMillis stepPx=$stepPx pan=$panDelta write=${written != null}")
                    }
                }
            }
        }
    }

    // ③ grab 오프셋 보상 → ExtendSelection (② 의 pan 이 있었다면 그 뒤 transform 을 fresh read).
    val target = PointPx(pointerPx.x - grabOffset.x, pointerPx.y - grabOffset.y)
    val hit = inputCoordinateResolver.screenPixelToPageLocalEMU(
        document = documentProvider(),
        screenX = target.x,
        screenY = target.y,
        dpi = dpi,
        transformStateProvider = transformStateProvider,
        transformOriginScreenXProvider = transformOriginScreenXProvider,
        transformOriginScreenYProvider = transformOriginScreenYProvider
    )
    if (hit != null) {
        editorViewModel.dispatch(
            EditorCommand.ExtendSelection(CursorTarget.Coordinate(pageId = hit.pageId, pointPageLocal = hit.point))
        )
    }

    // ④ 다음 프레임 외부 소거 판정 기준 갱신.
    textSession.lastSelfSelection = editorViewModel.selection.value
    textSession.lastPointerPx = pointerPx
    textSession.lastChange = change
}

/**
 * 선택 드래그 종료 — release / 2-finger 승격 / 취소 신호 공용(원복 없음). [dragActive] 가
 * 이미 false 면 no-op(grab 미성립·중복 호출 방어).
 */
internal fun endSelectionDrag(textSession: TextSelectionGestureSession) {
    if (!textSession.dragActive) return
    textSession.dragActive = false
    textSession.onDragActiveChanged(false)
    if (BuildConfig.DEBUG) {
        AndroidLogger.debug(TAG, "selLifecycle trigger=handleDrag phase=end edge=${textSession.edge} tapCount=${textSession.tapCount}")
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
    documentProvider: () -> Document,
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
        document = documentProvider(),
        transformState = panned,
        viewportSize = viewportSize,
        dpi = dpi
    )
}

/**
 * `ViewportTransform` write helper — 가드(계산기 미배선·viewport 미측정) + [viewportCascade] +
 * (선택) 무변화 write 억제 + [onViewportTransform] 콜백. `viewportCascade(` 직접 호출은 이
 * 함수 하나로 수렴한다 — [executeViewportTransform](1-finger pan · 2-finger pinch)과 가장자리
 * 자동 스크롤(pumpLoop 의 tick 합성 이벤트 경로)이 이 helper 를 공유한다.
 *
 * base [TransformState] 는 [transformStateProvider] 가 매 프레임 fresh read 한다(drag 진행 중 외부
 * 변경 정합). [viewportCalculator] 가 null 이거나 viewport pixel 크기가 아직 측정되지 않았으면
 * ([IntSize.Zero]) cascade 를 적용하지 않고 `null` 을 반환한다(viewport 미배선 / 미측정 첫 프레임
 * defensive guard — [ViewportCalculator.constrainTransform] 이 측정 전이면 pan boundary clamp 를
 * 건너뛰고 transform 을 그대로 반환하므로, 측정 전 입력을 흡수하면 unclamped pan 이 발생할 수
 * 있다).
 *
 * @param skipIfUnchanged `true` 면 cascade 결과가 base 와 동일할 때 [onViewportTransform] 을
 *   호출하지 않고 `null` 을 반환한다(문서 끝 정지 등 no-op write 억제 — 래치·recomposition 0).
 *   1-finger pan / 2-finger pinch 경로는 `false`.
 * @param dpi 매체 dpi ([viewportCascade] 로 전파 — constrainTransform pan boundary clamp 정합 source).
 * @return write 를 실제로 수행했으면 그 [TransformState], 가드 실패 또는 무변화 억제로 write 하지
 *   않았으면 `null`.
 */
internal fun applyViewportAction(
    action: GestureAction.ViewportTransform,
    documentProvider: () -> Document,
    transformStateProvider: () -> TransformState,
    onViewportTransform: (TransformState) -> Unit,
    viewportCalculator: ViewportCalculator?,
    viewportSizeProvider: () -> IntSize,
    dpi: Float,
    skipIfUnchanged: Boolean
): TransformState? {
    if (viewportCalculator == null) {
        AndroidLogger.warning(TAG, "ViewportTransform 미실행 — viewportCalculator 미배선")
        return null
    }

    val viewportSize = viewportSizeProvider()
    if (viewportSize == IntSize.Zero) {
        // viewport 미측정 첫 프레임 — clamp 불가 → unclamped pan 차단을 위해 cascade / write 0.
        AndroidLogger.warning(TAG, "ViewportTransform 미실행 — viewportSize 미측정(IntSize.Zero)")
        return null
    }

    val base = transformStateProvider()
    val constrained = viewportCascade(
        base = base,
        action = action,
        documentProvider = documentProvider,
        viewportSize = viewportSize,
        viewportCalculator = viewportCalculator,
        dpi = dpi
    )
    if (skipIfUnchanged && constrained == base) {
        return null
    }
    onViewportTransform(constrained)
    return constrained
}

/**
 * `ViewportTransform` 실행 — [applyViewportAction] 결과를 입력 consume 정책과 결합한다.
 *
 * 2-finger 프레임은 [event] 의 모든 change 를, 1-finger 는 [change] 를 consume 한다(단일 레이어
 * 흡수) — [applyViewportAction] 이 `null`(가드 실패)을 반환하면 consume 도 생략한다.
 *
 * @param dpi 매체 dpi ([applyViewportAction] 로 전파).
 */
private fun executeViewportTransform(
    action: GestureAction.ViewportTransform,
    change: PointerInputChange,
    event: PointerEvent?,
    trackedId: PointerId,
    documentProvider: () -> Document,
    transformStateProvider: () -> TransformState,
    onViewportTransform: (TransformState) -> Unit,
    viewportCalculator: ViewportCalculator?,
    viewportSizeProvider: () -> IntSize,
    dpi: Float
) {
    applyViewportAction(
        action = action,
        documentProvider = documentProvider,
        transformStateProvider = transformStateProvider,
        onViewportTransform = onViewportTransform,
        viewportCalculator = viewportCalculator,
        viewportSizeProvider = viewportSizeProvider,
        dpi = dpi,
        skipIfUnchanged = false
    ) ?: return

    // consume — 2-finger 프레임은 모든 change 를, 1-finger 는 단일 change 를 consume(단일 레이어 흡수).
    if (event != null && event.countedTouchCount(trackedId) >= 2) {
        event.changes.forEach { it.consume() }
    } else {
        change.consume()
    }
}

/**
 * 올가미 모드의 손가락 down hit — 현재 선택만 본다(올가미 모드에는 탭 첫 선택 · 텍스트 처분이 없다).
 *
 * 1. 묶음 선택이 있고 down 이 묶음 경계(합집합 잉크 경계)를 화면 hit 반경([bundleHitRadiusPx] — element 핸들 hit 반경과 같은 화면
 *    dp 고정)만큼 넓힌 사각형 안이면 [HitTarget.Bundle](소유 페이지 기준 점). 가로 한 획만 고른 묶음도 손가락으로 잡을 수 있게 넓힌다.
 * 2. 아니면 [generalHit](편집 모드의 down hit 해상)의 결과 중 선택된 element(핸들 · 본체 — 올가미가 넘긴 단일 선택)만 그대로, 그 밖은
 *    [HitTarget.Empty].
 */
private fun resolveLassoModeHit(
    lassoController: LassoSelectionController?,
    documentProvider: () -> Document,
    downPosition: PointPx,
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float,
    dpi: Float,
    bundleHitRadiusPx: Float,
    generalHit: () -> HitTarget
): HitTarget {
    val owner = lassoController?.selection?.value?.ownerPageId
    if (lassoController != null && owner != null) {
        val ownerLocal = inputCoordinateResolver.screenPixelToOwnerPageLocalEMU(
            document = documentProvider(),
            screenX = downPosition.x,
            screenY = downPosition.y,
            ownerPageId = owner,
            dpi = dpi,
            transformStateProvider = transformStateProvider,
            transformOriginScreenXProvider = transformOriginScreenXProvider,
            transformOriginScreenYProvider = transformOriginScreenYProvider
        )
        val marginEmu = screenLengthToPageLocalEmu(bundleHitRadiusPx, transformStateProvider().scale, dpi)
        if (ownerLocal != null && lassoController.contains(ownerLocal, marginEmu)) {
            return HitTarget.Bundle(GrabBase(owner, ownerLocal))
        }
    }
    val hit = generalHit()
    return if (hit is HitTarget.Element && hit.selected) hit else HitTarget.Empty
}

/**
 * 묶음 grab — 조작 세션에 묶음을 seed 하고 이동을 시작한다. grab 앵커는 단일 element grab 과 같은 content-global EMU 이고, 페이지
 * 전환 판정 기준은 grab 지점의 band 다([executeElementGrab] 과 같은 규칙).
 */
private fun executeBundleGrab(
    hit: HitTarget.Bundle,
    lassoController: LassoSelectionController,
    session: ElementManipulationSession,
    documentProvider: () -> Document,
    inputCoordinateResolver: InputCoordinateResolver,
    dpi: Float
) {
    val grabGlobal = inputCoordinateResolver.pageLocalToContentGlobalEMU(
        document = documentProvider(),
        pageId = hit.grabBase.pageId,
        localPoint = hit.grabBase.point,
        dpi = dpi
    )
    session.bundle = lassoController
    session.grabHit = grabGlobal
    session.previousHit = grabGlobal
    session.pointerBandPageId = pointerBandOf(grabGlobal, documentProvider, inputCoordinateResolver, dpi)
    lassoController.beginMove()
}

/**
 * 묶음 끌기 한 프레임 — grab 앵커 대비 누적 content-global 변위로 [LassoSelectionController.moveBy] 를 부르고, 포인터 band 가 바뀌는
 * 순간 그 band 가 묶음 소유 페이지와 다르면 원점 차로 [LassoSelectionController.rebaseOwner](단일 element 이동과 같은 판정 —
 * [pointerBandSwitch]).
 */
private fun executeBundleDrag(
    bundle: LassoSelectionController,
    documentProvider: () -> Document,
    pos: PointPx,
    session: ElementManipulationSession,
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float,
    dpi: Float
) {
    val grabHit = session.grabHit ?: return
    val curHit = inputCoordinateResolver.screenPixelToContentGlobalEMU(
        document = documentProvider(),
        screenX = pos.x,
        screenY = pos.y,
        dpi = dpi,
        transformStateProvider = transformStateProvider,
        transformOriginScreenXProvider = transformOriginScreenXProvider,
        transformOriginScreenYProvider = transformOriginScreenYProvider
    ) ?: return
    bundle.moveBy(curHit.x - grabHit.x, curHit.y - grabHit.y)
    session.previousHit = curHit

    val (newBand, delta) = pointerBandSwitch(
        session, curHit, bundle.movePreview.value?.ownerPageId, documentProvider, inputCoordinateResolver, dpi
    ) ?: return
    bundle.rebaseOwner(newBand, delta.x, delta.y)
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
internal fun executeElementGrab(
    hit: HitTarget.Element,
    elementControllers: ElementControllerSet,
    session: ElementManipulationSession,
    documentProvider: () -> Document,
    inputCoordinateResolver: InputCoordinateResolver,
    dpi: Float
) {
    val grabBase = hit.grabBase
    val controller = resolveGrabController(hit, elementControllers)

    if (controller == null) {
        AndroidLogger.warning(TAG, "executeElementGrab: controller 미식별 — ${hit.elementId.raw}")
        return
    }

    session.activeController = controller
    session.grabbedHandle = hit.grabbedHandle
    // grab POINT (grabBase.pageId page-local 실좌표) → content-global : grabBase.pageId 기준 seed.
    // 핸들 grab·body self re-grab 은 owner 쌍, first-select 는 band 쌍(사각형 안이라 clamp 항등) —
    // 어느 경로든 grabBase.pageId 가 point 의 좌표계와 일치하는 clean 쌍이라 seed 오차가 없다.
    val grabGlobal = inputCoordinateResolver.pageLocalToContentGlobalEMU(
        document = documentProvider(),
        pageId = grabBase.pageId,
        localPoint = grabBase.point,
        dpi = dpi
    )
    session.grabHit = grabGlobal
    session.previousHit = grabGlobal
    // 페이지 전환 판정 기준 seed — grab 지점이 놓인 band. owner 밖 band 에서 다시 잡은 선택
    // element(돌출부 재-grab)는 owner 가 아니라 이 band 가 기준이라, 포인터가 경계를 넘기 전에는
    // 페이지가 바뀌지 않는다. 문서 주축 범위 밖으로 돌출한 핸들을 잡았으면 가까운 끝 페이지가 seed 다.
    session.pointerBandPageId = pointerBandOf(grabGlobal, documentProvider, inputCoordinateResolver, dpi)
    controller.beginTransform()
    // rotation center (owner-local anchor) → content-global : grab base 의 라이브 owner pageId 재사용.
    // 핸들 grab·body self re-grab 의 grabBase.pageId 는 element owner 이므로 owner offset 이 정확히
    // 가산된다. first-select 의 grabBase.pageId(band)도 사각형 안이라 owner 와 동일해 각도 산식이
    // 정합한다.
    val rawRotationCenter = controller.rotationCenter()
    session.rotationCenter = rawRotationCenter?.let {
        inputCoordinateResolver.pageLocalToContentGlobalEMU(
            document = documentProvider(),
            pageId = grabBase.pageId,
            localPoint = it,
            dpi = dpi
        )
    }
}

/**
 * `ElementGrab` 의 controller 획득 로직 — handle grab / body self re-grab 직접 매핑,
 * body first-select 은 [ElementControllerSet.resolve] 경유(select 선행).
 *
 * handle grab 과 body self re-grab(baked `elementId == selectedId`)은 이미 선택된 element 의 재-grab
 * 이므로 page-keyed resolve 를 건너뛰고 controller 를 직접 매핑한다 — grabBase 가 owner 쌍이라
 * page-keyed resolve 자체가 불필요하고 select 재실행도 없다. 미선택 element 의 첫 body-tap 만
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
 * element 의 long-press 에도 contextmenu 가 발화한다. controller 식별과 select 부작용 동형성은
 * [resolveGrabController] 에 위임한다 — handle / self re-grab 은 직접 매핑(select 0회), 미선택 body
 * 첫 long-press 만 first-select(select 1회). 신호는 대상 element id 만 전달하며, 메뉴 배치 기하는
 * 소비측이 선택 element SSoT 의 bounds + transform 에서 산출한다(`hit.grabBase` 는 select 발화의
 * 좌표 근거로만 쓰이고 메뉴 anchor 로는 쓰이지 않는다).
 */
internal fun executeElementContextMenu(
    hit: HitTarget.Element,
    elementControllers: ElementControllerSet
) {
    resolveGrabController(hit, elementControllers)
        ?.requestContextMenu(hit.elementId)
    if (BuildConfig.DEBUG) {
        AndroidLogger.debug(TAG, "ElementContextMenu: ${hit.elementId.raw}")
    }
}

/**
 * 이 프레임 회전에 스냅을 적용하는가 — 회전 스냅 설정이 켜져 있고 그 프레임 포인터 이벤트에서 Shift 를 누르고 있지
 * 않을 때만 참이다. 설정을 끈 동안에는 Shift 와 무관하게 거짓이다. 포인터 이벤트가 없는 프레임([modifiers] null — 첫 down 의
 * 액션 실행)은 Shift 를 누르지 않은 것으로 본다.
 *
 * Shift 는 키 이벤트가 아니라 회전 프레임과 같은 포인터 이벤트의 키보드 modifier 로 읽는다 — 키 이벤트는 포커스 노드로
 * 가므로 회전 프레임과 시점이 어긋날 수 있다.
 *
 * @param snapEnabled 회전 스냅 설정(켬 · 끔).
 * @param modifiers 이 프레임 포인터 이벤트의 키보드 modifier(없으면 null).
 */
internal fun rotationSnapActive(snapEnabled: Boolean, modifiers: PointerKeyboardModifiers?): Boolean =
    snapEnabled && modifiers?.isShiftPressed != true

/**
 * `ElementDragTo` 실행 — raw screen px 를 실행 시점 fresh 변환한 뒤, 잡은 핸들에 따라
 * move / crop / resize / rotate 산식을 [ElementTransformController] 에 위임한다.
 *
 * - **move** (body grab) — 직전 hit 대비 frame-증분(additive 누적 = total 동치).
 * - **crop** (CROP_\* handle) — content-global 두 hit 점(grab·cur)을 그대로 controller 에 전달하고,
 *   두 점의 좌표 정합·선형 역변환(`S⁻¹R⁻¹`)은 application(controller.crop)이 전담한다(resize 는 raw
 *   total-delta 전달의 비대칭). CROP_\* 도 `grabbedHandle != null` 이라 resize 분기 **앞**에 두어
 *   resize 로의 오라우팅을 원천 차단한다.
 * - **resize** (edge / corner handle) — grab 시점 대비 누적 total-delta 를 element rebuilder 에 위임한다.
 *   edge 는 1축 가법(직교 축 불변, 종횡비 비강제), corner 는 원본 종횡비 lock(드래그 성장량을
 *   대각선에 투영한 균일 스케일 — 이미지 전용, 도형 corner 는 2축 자유)이다. 두 semantics 의 SSoT 는
 *   각 rebuilder(ImageElementRebuilder / ShapeElementRebuilder)가 소유한다.
 * - **rotate** (rotation handle) — grab 이후 sweep(grab 지점과 현재 포인터가 grab 시점 회전 중심에서 이루는 각도 차)을
 *   [rotationSnap] 과 함께 넘긴다. 결과 회전은 controller 가 grab 시점 element 에서 다시 계산한다(스냅 · 정규화 포함).
 *   자르기 모드(CROPPING)면 controller 가 crop rect 를 돌리고 이미지 내용은 화면에 고정한다 — 이 분기는 mode 를
 *   보지 않고 같은 진입점을 부른다.
 *
 * CROPPING 중 본체 drag(`grabbedHandle == null` — crop rect 안 grab)는 move 분기 앞에서 crop rect 이동
 * ([ElementTransformController.translateCrop])으로 보낸다 — move 로 새면 mode 가 CROPPING→MOVING 으로 뒤집혀 crop
 * 세션이 오염되므로 move 분기에 닿지 않게 한다. crop rect 이동은 페이지 전환(재귀속)을 부르지 않는다.
 *
 * 포인터가 문서 주축 범위 밖이어도 연속 좌표를 산식에 넘긴다 — 페이지 변의 벽은 산식이 적용해 닿은 축만
 * 멈추고 다른 축은 손가락을 따른다(교차축 벽과 같은 규칙). 변환 결과가 null(빈 pages)이면 조기 종료한다.
 *
 * @param rotationSnap 이 프레임 회전에 스냅을 적용하는가([rotationSnapActive] 의 결과). 회전 핸들이 아니면 쓰지 않는다.
 */
internal fun executeElementDrag(
    documentProvider: () -> Document,
    pos: PointPx,
    session: ElementManipulationSession,
    inputCoordinateResolver: InputCoordinateResolver,
    transformStateProvider: () -> TransformState,
    transformOriginScreenXProvider: () -> Float,
    transformOriginScreenYProvider: () -> Float,
    dpi: Float,
    rotationSnap: Boolean
) {
    val controller = session.activeController ?: return
    val previousHit = session.previousHit ?: return
    val grabHit = session.grabHit ?: return

    val curHit = inputCoordinateResolver.screenPixelToContentGlobalEMU(
        document = documentProvider(),
        screenX = pos.x,
        screenY = pos.y,
        dpi = dpi,
        transformStateProvider = transformStateProvider,
        transformOriginScreenXProvider = transformOriginScreenXProvider,
        transformOriginScreenYProvider = transformOriginScreenYProvider
    ) ?: return

    val grabbedHandle = session.grabbedHandle
    when {
        grabbedHandle == HandlePosition.ROTATION -> {
            val rotationCenter = session.rotationCenter
            if (rotationCenter != null) {
                // grab 이후 sweep — grab 지점과 현재 포인터의 회전 중심 기준 각도 차. atan2 의 ±180° 경계를 넘으면 차가
                // 약 ±360° 로 꺾이지만 회전은 360° 주기라 결과 각도는 같다(controller 가 [0, 360) 으로 접는다).
                val grabAngle = atan2(
                    (grabHit.y - rotationCenter.y).toDouble(),
                    (grabHit.x - rotationCenter.x).toDouble()
                )
                val curAngle = atan2(
                    (curHit.y - rotationCenter.y).toDouble(),
                    (curHit.x - rotationCenter.x).toDouble()
                )
                val sweepDeg = Math.toDegrees(curAngle - grabAngle)
                val rotation = controller.rotate(sweepDeg, rotationSnap)
                if (BuildConfig.DEBUG) {
                    if (controller.mode.value == ElementTransformMode.CROPPING) {
                        val bounds = controller.selectedElement.value?.bounds
                        AndroidLogger.debug(
                            TAG,
                            "CropRectRotate sweep=$sweepDeg snap=$rotationSnap rotation=$rotation " +
                                "cropW=${bounds?.width} cropH=${bounds?.height}"
                        )
                    } else {
                        AndroidLogger.debug(TAG, "ElementRotate sweep=$sweepDeg snap=$rotationSnap rotation=$rotation")
                    }
                }
            }
            session.previousHit = curHit
        }
        grabbedHandle != null && grabbedHandle.isCropHandle() -> {
            // crop 편집 — content-global 두 hit 점(grab·cur)을 그대로 controller 에 전달한다(grab-base).
            // crop 분기는 resize 분기 **앞**에 둔다: CROP_* 도 grabbedHandle != null 이라 뒤에 두면
            // resize 로 오라우팅된다. crop 은 move 전용 cross-page 재귀속(reattributeOwnerToPointerBand)을
            // 호출하지 않아 항상 same-page — commitCrop 이 단일 ReplaceOverlay 로 커밋한다. 두 점의 좌표
            // 정합·선형 역변환(S⁻¹R⁻¹)은 application(controller.crop) 이 전담한다 — resize 의 raw delta
            // 전달과 비대칭이다.
            controller.crop(grabbedHandle, grabHit, curHit)
            session.previousHit = curHit
        }
        grabbedHandle != null -> {
            // 크기 조절 — grab 시점 대비 누적 total-delta (grab-base, 증분 누적 아님).
            val totalDeltaX = curHit.x - grabHit.x
            val totalDeltaY = curHit.y - grabHit.y
            controller.resize(grabbedHandle, totalDeltaX, totalDeltaY)
            session.previousHit = curHit
        }
        controller.mode.value == ElementTransformMode.CROPPING -> {
            // CROPPING 중 본체 drag(grabbedHandle == null — crop rect 안 grab) = crop rect 이동. move 분기 앞에
            // 둔다 — move 로 새면 mode 가 CROPPING→MOVING 으로 뒤집혀 (a) finishTransform CROPPING defer 무력화
            // (의도치 않은 이동 커밋), (b) cross-page 재귀속('crop always same-page' 파손), (c) 프리뷰 게이트
            // (cropPreviewActive = mode.isCropping) mid-gesture false 전환이 생긴다. 두 hit 점(grab·cur)을 그대로
            // 넘기고 선형 역변환은 controller 가 한다(crop 마크와 같음).
            controller.translateCrop(grabHit, curHit)
            session.previousHit = curHit
        }
        else -> {
            // 이동 — frame-증분 (직전 hit 대비, additive 누적).
            val frameDeltaX = curHit.x - previousHit.x
            val frameDeltaY = curHit.y - previousHit.y
            controller.move(frameDeltaX, frameDeltaY)
            session.previousHit = curHit
            // cross-page 동적 재귀속 (move 분기 한정) — move 직후 · 렌더 전 원자 평가.
            reattributeOwnerToPointerBand(controller, session, curHit, documentProvider, inputCoordinateResolver, dpi)
        }
    }
}

/**
 * `ElementDragTo` **move** 분기의 cross-page 동적 재귀속 — **포인터**가 놓인 band(주축 누적으로 고른
 * page)가 직전 프레임과 달라지는 순간, 그 band 가 현 ephemeral owner 와 다르면
 * [ElementTransformController.rebaseOwner] 로 owner 를 그 band 로 옮긴다. controller 는 effective 위치를
 * 새 owner page-local 로 재기준(transform.offset 누적, base geometry 불변)한 뒤 새 owner 페이지 사각형
 * 안으로 들인다 — element 는 포인터가 넘어간 페이지 안에 놓인다(dispatch 0 — release 시 relocate
 * commit).
 *
 * **판정 기준이 element 중심이 아니라 포인터인 이유**: 이동은 owner 페이지 사각형 안으로 clamp 되므로
 * 페이지보다 작은 element 의 중심은 페이지 경계를 넘을 수 없다 — 중심 기준이면 페이지 전환이 일어나지
 * 않는다.
 *
 * **"바뀌는 순간" 인 이유**: 포인터 band 와 owner 를 매 프레임 비교하지 않는다. 선택 element 는 owner 밖
 * band 에서 다시 잡힐 수 있고(페이지 밖으로 돌출한 부분 — page-agnostic self-hit), 그 비교는 포인터가
 * 아무 경계도 넘지 않았는데 첫 프레임에 페이지를 옮긴다. band 기준은 [ElementManipulationSession.pointerBandPageId]
 * (grab 시점 grab 지점 band 로 seed)이며 매 프레임 갱신한다.
 *
 * Δ원점은 [InputCoordinateResolver.pageOriginDeltaEmu] 가 낸다 — 다른 원점 소비 경로
 * ([InputCoordinateResolver.screenPixelToOwnerPageLocalEMU] / [InputCoordinateResolver.pageLocalToContentGlobalEMU])와
 * 같은 역할 기준 환산 순서(교차축은 각 원점을 EMU 화한 뒤 감산, 주축은 px 차를 먼저 구한 뒤 EMU 화)라
 * 입력 계층에 좌표 환산 순서가 없다. session anchor
 * ([ElementManipulationSession.grabHit] / [ElementManipulationSession.previousHit] /
 * [ElementManipulationSession.rotationCenter])는 모두 content-global 이라 owner 재귀속에 불변이다.
 *
 * **move 분기 한정 근거**: cross-page resize / rotate 는 지원 capability 범위 밖이므로 편입하지
 * 않는다 — resize·rotate 는 owner page-local geometry 로 남는다. 리사이즈·crop 은 controller 가 조작
 * 중에 owner 페이지 변에서 멈추고([ElementTransformController.resize] · [ElementTransformController.crop]),
 * 회전은 조작 중(ephemeral) 레이어가 clip 을 적용하지 않는 계약이라 page 밖 부분까지 보이다가 놓는 순간
 * controller 가 page 안으로 평행 이동한다([ElementTransformController.finishTransform]).
 */
private fun reattributeOwnerToPointerBand(
    controller: ElementTransformController<*>,
    session: ElementManipulationSession,
    pointerGlobal: PointEMU,
    documentProvider: () -> Document,
    inputCoordinateResolver: InputCoordinateResolver,
    dpi: Float
) {
    val (newBand, delta) = pointerBandSwitch(
        session, pointerGlobal, controller.ephemeralOwnerPageId.value, documentProvider, inputCoordinateResolver, dpi
    ) ?: return
    controller.rebaseOwner(newBand, delta.x, delta.y)
}

/**
 * 포인터 band 전환 판정 — 단일 element 이동([reattributeOwnerToPointerBand])과 올가미 묶음 이동([executeBundleDrag])이 함께 쓴다.
 * [pointerGlobal] 의 band 로 [ElementManipulationSession.pointerBandPageId] 를 갱신하고, band 가 직전 프레임과 달라진 순간 그 band 가
 * [currentOwner] 와 다르면 새 band 와 Δ원점(`origin(currentOwner) − origin(newBand)` — [InputCoordinateResolver.pageOriginDeltaEmu])을
 * 돌려준다. 그 밖(band 그대로 · 첫 관측 · owner 와 같은 band · 원점 미해상)은 null.
 */
private fun pointerBandSwitch(
    session: ElementManipulationSession,
    pointerGlobal: PointEMU,
    currentOwner: PageId?,
    documentProvider: () -> Document,
    inputCoordinateResolver: InputCoordinateResolver,
    dpi: Float
): Pair<PageId, PointEMU>? {
    val newBand = pointerBandOf(pointerGlobal, documentProvider, inputCoordinateResolver, dpi) ?: return null
    val previousBand = session.pointerBandPageId
    session.pointerBandPageId = newBand
    if (previousBand == null || newBand == previousBand) return null

    val oldOwner = currentOwner ?: return null
    if (newBand == oldOwner) return null
    val delta = inputCoordinateResolver.pageOriginDeltaEmu(documentProvider(), oldOwner, newBand, dpi) ?: return null
    return newBand to delta
}

/**
 * content-global EMU 점이 놓인 band(주축 누적으로 고른 page) — [InputCoordinateResolver.screenPixelToNearestPageLocalEMU]
 * 를 IDENTITY transform 으로 불러(content pixel 이 곧 content-global) 그 `pageId` 를 돌려준다. band 는
 * 주축 위치로만 정해지므로 교차축이 크기가 작은 페이지 옆 회색이어도 그 줄의 페이지다. 점이 문서 주축 범위
 * 밖이면 가까운 끝 페이지(주축 시작 앞 → 첫 page, 끝 뒤 → 마지막 page)다 — 이동 중 포인터가 한 프레임에
 * 첫 page band 를 건너뛰어 문서 밖으로 나가도 포인터가 있는 쪽 페이지로 옮겨 간다. 끝 page 귀속 규칙은
 * 최근접 해상 한 곳에 있다(뷰포트 이탈 캡처와 공유). 빈 문서면 null.
 */
private fun pointerBandOf(
    pointGlobal: PointEMU,
    documentProvider: () -> Document,
    inputCoordinateResolver: InputCoordinateResolver,
    dpi: Float
): PageId? =
    inputCoordinateResolver.screenPixelToNearestPageLocalEMU(
        document = documentProvider(),
        screenX = CoordinateSystem.emuToPixel(pointGlobal.x, dpi),
        screenY = CoordinateSystem.emuToPixel(pointGlobal.y, dpi),
        dpi = dpi,
        transformStateProvider = { TransformState.IDENTITY },
        transformOriginScreenXProvider = { 0f },
        transformOriginScreenYProvider = { 0f }
    )?.pageId

