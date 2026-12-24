package com.starpiece.typen.presentation.compose.screens.input

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.unit.dp
import com.starpiece.typen.BuildConfig
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.HandwritingViewModel
import com.starpiece.typen.application.viewmodel.ShapeViewModel
import com.starpiece.typen.application.viewmodel.TextInteractionSession
import com.starpiece.typen.application.viewmodel.element.ElementControllerSet
import com.starpiece.typen.application.viewmodel.element.ElementTransformController
import com.starpiece.typen.application.viewmodel.element.ElementTransformMode
import com.starpiece.typen.domain.common.input.PointerKind
import com.starpiece.typen.domain.document.model.Document
import com.starpiece.typen.domain.document.model.PageId
import com.starpiece.typen.domain.editor.FormulaTarget
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.LayoutBasis
import com.starpiece.typen.domain.handwriting.model.EraserSize
import com.starpiece.typen.domain.handwriting.model.PenConfig
import com.starpiece.typen.domain.handwriting.model.PenType
import com.starpiece.typen.domain.handwriting.model.StrokePoint
import com.starpiece.typen.domain.layout.TransformState
import com.starpiece.typen.domain.layout.model.PointPx
import com.starpiece.typen.domain.layout.model.PointEMU
import com.starpiece.typen.presentation.compose.screens.model.ElementHandleMetrics
import com.starpiece.typen.presentation.compose.screens.model.SelectionHandleAnchors
import com.starpiece.typen.presentation.compose.screens.model.SelectionHandleMetrics
import com.starpiece.typen.presentation.compose.util.isSystemPointerCancel
import com.starpiece.typen.presentation.gesture.DefaultGestureEngine
import com.starpiece.typen.presentation.gesture.DrawingYieldWindow
import com.starpiece.typen.presentation.gesture.FingerPenTouch
import com.starpiece.typen.presentation.gesture.GestureAction
import com.starpiece.typen.presentation.gesture.GestureContext
import com.starpiece.typen.presentation.gesture.GestureEngine
import com.starpiece.typen.presentation.gesture.GestureEvent
import com.starpiece.typen.presentation.gesture.GestureState
import com.starpiece.typen.presentation.gesture.HitTarget
import com.starpiece.typen.presentation.gesture.PumpPhase
import com.starpiece.typen.presentation.gesture.movedBeyondSlop
import com.starpiece.typen.presentation.gesture.shouldExitPump
import com.starpiece.typen.presentation.input.InputMode
import com.starpiece.typen.presentation.logging.AndroidLogger
import com.starpiece.typen.presentation.rendering.InputCoordinateResolver
import com.starpiece.typen.presentation.rendering.PageLocalHit
import com.starpiece.typen.presentation.rendering.ViewportCalculator
import kotlinx.coroutines.withTimeoutOrNull
import com.starpiece.typen.application.viewmodel.element.LassoSelectionController
import com.starpiece.typen.application.viewmodel.element.LassoKind
import com.starpiece.typen.application.viewmodel.element.LassoPathState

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
 * dispatch / transformState 변이) (3) 액션 → 실행처 라우팅([GestureActionRouter])만 담당한다. 엔진
 * 인스턴스는 stateless 순수 함수이므로 [remember] 로만 주입한다(DI 불요).
 *
 * # 진입 라우팅 (엔진 진입 전이가 경로를 정한다)
 *
 * gesture 의 첫 down 은 컨텍스트를 굳힌 뒤([GestureContext] — hit 는 배치 모드가 아닌 손가락 down 에서만 [InputHitResolver.resolveHit] 으로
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
 * [GestureEvent] 생성 → [GestureEngine.process] → [GestureActionRouter.execute] → 상태 갱신 → [GestureState.Idle]
 * 도달 시 종료.
 *
 * - [InputHitResolver.resolveHit] 은 부작용 없이(`hitTestOverlay` 만 사용, select 람다 미호출) down 시점 [HitTarget]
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
 * 본 Composable 은 [com.starpiece.typen.presentation.compose.screens.EditorCanvas] 의 outer Box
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
 *   변환의 SSoT 단일 위치. 하위 코드는 [ScreenPageMapping] 을 거쳐 부른다.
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
 *   [PointerInputChange.uptimeMillis] 와 **같은 시각축**이어야 한다(축 계약은 [LocalUptimeClock][com.starpiece.typen.presentation.compose.screens.layers.LocalUptimeClock]
 *   KDoc) — 호출자 EditorCanvas 는 [LocalUptimeClock][com.starpiece.typen.presentation.compose.screens.layers.LocalUptimeClock] 의 현재값을 그대로 내려보낸다. 기본값이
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
 * @param onTapOutsidePage 페이지 사각형 밖(문서 주축 범위 밖, 페이지 사이 간격, 또는 교차축 회색) tap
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
 *   기준점을 제공하는 fresh-read lambda(TextInput 한정 — 그 밖의 모드는 `null`). [InputHitResolver.resolveHit]
 *   의 핸들 hit 판정과 선택 드래그의 grab 오프셋 계산이 이 provider 를 공유한다.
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
 * @see com.starpiece.typen.presentation.compose.screens.EditorCanvas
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
                // 좌표 변환 · 화면 이동 쓰기 · hit 해상 — 입력 코루틴 수명에 하나. 문서와 변환 상태는 부를 때마다 provider 로 다시 읽는다.
                val mapping = ScreenPageMapping(
                    documentProvider = documentProvider,
                    resolver = inputCoordinateResolver,
                    transformStateProvider = transformStateProvider,
                    originXProvider = transformOriginScreenXProvider,
                    originYProvider = transformOriginScreenYProvider,
                    dpi = dpi
                )
                val viewport = ViewportWriter(
                    mapping = mapping,
                    transformStateProvider = transformStateProvider,
                    viewportCalculator = viewportCalculator,
                    viewportSizeProvider = viewportSizeProvider,
                    onViewportTransform = onViewportTransform
                )
                val hitResolver = InputHitResolver(
                    mapping = mapping,
                    elementControllers = elementControllers,
                    lasso = lassoController,
                    anchorsProvider = selectionHandleAnchorsProvider,
                    metrics = HitMetricsPx(
                        elementHandleHitRadiusPx = elementHandleHitRadiusPx,
                        elementRotationHandleOffsetPx = elementRotationHandleOffsetPx,
                        selectionHandleSizePx = selectionHandleSizePx,
                        selectionHandleHitRadiusPx = selectionHandleHitRadiusPx
                    )
                )
                // 더블탭·트리플탭 escalation 의 탭 사슬 — pointerInput 스코프 생존(gesture 간
                //   공유), key 변경 시 이 코루틴 자체가 재시작되어 자동으로 리셋된다.
                var tapChain: TapChain? = null
                // 책임별 처리기 — 입력 코루틴 수명에 하나. 콜백은 이 코루틴이 시작할 때의 것을 쓴다(key 가 바뀌어야 다시 잡는다).
                val editing: TextInteractionSession = editorViewModel
                val text = TextInputHandler(
                    mapping = mapping,
                    editing = editing,
                    callbacks = TextInputCallbacks(
                        onSelectionChanging = onSelectionChanging,
                        onTapDispatched = onTapDispatched,
                        onTextSelectionDispatching = onTextSelectionDispatching,
                        onTextSelectionDispatched = onTextSelectionDispatched,
                        onTapOutsidePage = onTapOutsidePage,
                        formulaAt = formulaAt,
                        onFormulaTapped = onFormulaTapped,
                        imeSessionActive = imeSessionActiveProvider,
                        onDragActiveChanged = onSelectionDragActiveChanged
                    ),
                    anchorsProvider = selectionHandleAnchorsProvider,
                    viewport = viewport,
                    edgeBandPx = edgeBandPx,
                    density = density
                )
                val placement = PlacementInputHandler(
                    mapping = mapping,
                    onGhost = onPlacementGhost,
                    onGhostClear = onPlacementGhostClear,
                    onCommit = onPlacementCommit
                )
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
                val router = GestureActionRouter(
                    text = text,
                    element = elementControllers?.let { ElementInputHandler(mapping, it, onSelectionChanging) },
                    lasso = lassoController?.let { LassoInputHandler(mapping, it, onSelectionChanging) },
                    placement = placement,
                    viewport = viewport,
                    drawingCancel = drawingCancel,
                    rotationSnapEnabled = { currentRotationSnapEnabled },
                    tickClock = tickClock
                )

                awaitEachGesture {
                    // 첫 down — default Main pass.
                    val firstDown = awaitFirstDown(requireUnconsumed = false)
                    // 이 gesture 의 실행 상태 — 모든 펌프가 함께 쓰고, gesture 정리 구간이 진행 중 조작을 되돌릴 때 읽는다.
                    val session = GestureSession(
                        tap = TapSession(),
                        selectionDrag = text.newDrag(downPx = firstDown.position.toPointPx()),
                        placement = PlacementGestureSession()
                    )
                    // gesture 정리 구간 — 정상 종료든 입력 코루틴 취소(pointerInput key 변경 · composition 이탈)든 이 gesture 의
                    //   진행 조작이 남지 않게 한다. 셋 다 비활성 세션에서는 무동작이라 정상 종료에서 돌아도 거동이 같다.
                    try {
                        // 이미지 배치 모드 — down 시점 1회 판독해 진입 판정 컨텍스트에 굳힌다(켜져 있으면 포인터 종류와 무관하게
                        //   배치 — 도형 도구 무장이 먼저다).
                        val placementActive = placementActiveProvider()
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
                        ): GestureState = pumpLoop(initial, engine, ctx, router, session, firstDown.id, phase, firstEvent)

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
                        fun executeOnFirstDown(actions: List<GestureAction>, ctx: GestureContext) =
                            router.execute(actions, ActionFrame(firstDown, event = null, trackedId = firstDown.id), ctx, session)

                        // long-press 발화 — 의도 미확정 대기([current])에 타임아웃을 넣고 액션을 실행한 뒤의 상태와, long-press 유지
                        //   arm 이 성립하지 않아 Cancel 로 내렸는지를 돌려준다. 엔진 경로의 deadline 경과와 손가락 펜 판정의 long-press 가
                        //   함께 쓴다.
                        //
                        //   손을 떼지 않고 이어지는 드래그 게이트 — long-press 유지 드래그로 Timeout 이 SelectionDragging 을 낼 수
                        //   있다(Text/TextWithElementSelected 공통). 드래그가 실제로 성립(dragActive=true)했을 때만
                        //   arm 이 이어지고, 미성립(`WordSelected` 아님 · anchor provider null)은 어댑터가 `GestureEvent.Cancel` 을
                        //   주입해 엔진을 Idle 로 내린다(엔진 상태를 직접 override 하지 않는다 — 상태 writer 는 이벤트 주입뿐이다).
                        //   그 취소 전이의 액션(`SelectionDragEnd`)도 실행한다 — 드래그가 성립하지 않았으므로
                        //   무동작이지만, 엔진이 낸 액션을 버리지 않는다.
                        fun fireLongPress(current: GestureState.SingleTouch, ctx: GestureContext): Pair<GestureState, Boolean> {
                            val timeoutTransition = engine.process(current, GestureEvent.Timeout, ctx)
                            executeOnFirstDown(timeoutTransition.actions, ctx)
                            val afterTimeout = timeoutTransition.newState
                            return if (afterTimeout is GestureState.SelectionDragging && !session.selectionDrag.dragActive) {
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
                                tapChain = session.tap.tapNote?.let {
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
                            tapChain = session.tap.tapNote?.let {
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
                                    INPUT_LOG_TAG,
                                    "selLifecycle trigger=stroke inputMode=${inputMode.displayName()} pointerKind=$pointerKind " +
                                        "sideButton=${pointerKind == PointerKind.Eraser && firstDown.type == PointerType.Stylus} " +
                                        "penType=${inkConfig.penType} collapsedBefore=${editing.selection.value.isCollapsed}"
                                )
                            }
                            // 확정 훅 앞에서 화면에 그려진 문서를 잡는다 — 손가락 펜 켬의 손가락은 판정(tap · long-press)이 훅 뒤
                            //   프레임에 나므로, 그때 실행 갈래가 이 문서로 누른 위치를 해석한다(documentProvider KDoc 예외)
                            session.tap.inkStartBasis = documentProvider()
                            // 획 시작이 선택을 접기 전에 편집형 칸의 편집을 그 선택에 확정한다
                            onSelectionChanging()
                            editing.collapseSelectionIfActive()
                            firstDown.consume()
                            val end = runStrokePath(
                                firstDown = firstDown,
                                mapping = mapping,
                                penConfig = inkConfig,
                                handwritingViewModel = handwritingViewModel,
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
                        //   필요 없다([InputHitResolver.resolveLassoModeHit]).
                        val hitTarget = if (placementActive || pointerKind != PointerKind.Touch) {
                            HitTarget.Empty
                        } else if (inputMode is InputMode.Lasso) {
                            hitResolver.resolveLassoModeHit(downPos).also {
                                if (BuildConfig.DEBUG) {
                                    AndroidLogger.debug(INPUT_LOG_TAG, "downHit lasso target=$it")
                                }
                            }
                        } else {
                            hitResolver.resolveHit(downPos).also {
                                if (BuildConfig.DEBUG) {
                                    AndroidLogger.debug(INPUT_LOG_TAG, "downHit target=$it")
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
                        session.tap.chainBasis = if (tapCount >= 2) priorChain?.basis else null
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
                                    mapping = mapping,
                                    shapeViewModel = checkNotNull(shapeViewModel) { "도형 ViewModel 없이 도형 그리기로 진입" },
                                    touchSlop = touchSlop,
                                    onTapOutsidePage = onTapOutsidePage
                                )
                                continueAfterDrawing(end, seed = routed)
                            }

                            GestureState.Lassoing -> {
                                // 올가미 — 스타일러스, 또는 현재 선택 밖에 내려온 손가락. 손가락은 판정 추적기를 붙인다(tap · 점 = 선택
                                //   해제, 정지 long-press = 붙여넣기 메뉴 요청, 이동 = 올가미).
                                onSelectionChanging()
                                editing.collapseSelectionIfActive()
                                firstDown.consume()
                                val end = runLassoPath(
                                    firstDown = firstDown,
                                    mapping = mapping,
                                    lassoController = checkNotNull(lassoController) { "올가미 controller 없이 올가미로 진입" },
                                    lassoKindsProvider = lassoKindsProvider,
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
                                    AndroidLogger.debug(INPUT_LOG_TAG, "skip — pointerKind=$pointerKind (무시, 처리기 없음)")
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
                        text.endDrag(session.selectionDrag)
                        // 엔진은 코루틴 취소에서 PlacementCancel 을 내지 않는다 — 손가락 없는 배치 고스트를 거둔다.
                        placement.cancel(session.placement)
                        // 끌던 element · 묶음을 끌기 전으로 되돌린다. 확정했거나 이미 취소한 조작은 비어 있어 무동작이다.
                        session.takeManipulation()?.cancel()
                    }
                }
            }
    ) { _, constraints ->
        // 자체 자식 0 — placement 만 담당 (gesture 만 처리하는 invisible Layer).
        layout(constraints.maxWidth, constraints.maxHeight) { /* no children */ }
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
                AndroidLogger.debug(INPUT_LOG_TAG, "$path 2-finger ignored: start window closed ${describe()}")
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
 * Stylus / Eraser / Touch + fingerAsPenEnabled 입력의 손글씨 stroke 본문.
 *
 * EditorInputLayer(stroke 경로) 가 손글씨 stroke 본문을 흡수하며, ERASER 는 per-frame
 * eraseStrokeElementsAt 로 결선한다. 지우개 입력(스타일러스 지우개 끝 · 측면 버튼을 누른 스타일러스)은 호출자가 지우개 끝
 * 설정을 [penConfig] 로 넘겨 ERASER 분기로 온다.
 *
 * # 본문 흡수 path — PEN / PRESSURE_PEN / HIGHLIGHTER
 *
 * 1. **first hit + 시작 게이트** — [ScreenPageMapping.pageLocalAt] 위임. hit
 *    miss 시 gesture 종료. hit 이 성립해도 그 지점이 [ScreenPageMapping.isOutsidePageRect] 로 페이지 사각형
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
 *    - **drag** → [ScreenPageMapping.ownerLocalAt](owner=firstHit.pageId)
 *      로 매 프레임 owner-local 로 사상해 절단 없이 continueLiveStroke 한다 — page 밖(음수 포함)
 *      좌표도 그대로 누적된다 — 문서 주축 범위 밖 프레임도 같다(보이지 않는 구간의 점도 누적해 밖으로
 *      나갔다 들어온 획 모양이 남는다). null(owner page 미발견)인 프레임만 건너뛴다. 표시(렌더
 *      clip)는 committed·프리뷰 모두 owner page 사각형으로 잘린다([InkPreviewLayer][com.starpiece.typen.presentation.compose.screens.layers.InkPreviewLayer] clip).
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
 * 계산한 값을 지우기와 시각 커서([com.starpiece.typen.application.viewmodel.EraserCursorState.radiusEmu])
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
 * @param mapping 화면 ↔ 페이지 좌표 변환.
 * @param penConfig 현재 [PenConfig] (penType / color / baseWidth 의 source — penType=ERASER
 *   감지 후 ERASER path 분기).
 * @param handwritingViewModel [HandwritingViewModel] 인스턴스.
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
    mapping: ScreenPageMapping,
    penConfig: PenConfig,
    handwritingViewModel: HandwritingViewModel,
    touchSlop: Float,
    onTapOutsidePage: () -> Unit,
    fingerPenJudge: FingerPenJudge?
): DrawPathEnd {
    // first hit + 시작 게이트 — 그리기 시작점의 공통 해상([resolveDrawingStart]). 페이지 사각형 밖 down 은 그리기 · 지우기를
    //   시작하지 않는다(ERASER 분기 진입 앞이므로 지우개도 함께 덮인다 — 여백 tap ① 과 같은 처분).
    val firstHit: PageLocalHit = resolveDrawingStart(
        firstDown = firstDown,
        mapping = mapping,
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
        //   본문의 up / 두 번째 손가락 / 밴드 이탈 clear 지점에 도달하지 못한다. [InkPreviewLayer][com.starpiece.typen.presentation.compose.screens.layers.InkPreviewLayer] 는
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
                mapping = mapping,
                penConfig = penConfig,
                handwritingViewModel = handwritingViewModel,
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
            INPUT_LOG_TAG,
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
    //   좌표 변환은 부를 때의 배율 · pivot 으로 한다 — 끄는 도중 확대가 바뀌어도 맞는다.
    fun appendPoint(change: PointerInputChange, pressure: Float) {
        val ownerLocal = mapping.ownerLocalAt(change.position.toPointPx(), firstHit.pageId)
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
                    AndroidLogger.debug(INPUT_LOG_TAG, "runStrokePath fingerPen long-press: withdraw ${fingerPenJudge?.describe()}")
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
                    AndroidLogger.debug(INPUT_LOG_TAG, "runStrokePath yield: 2-finger detected mid-stroke ${startWindow.describe()}")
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
                    AndroidLogger.debug(INPUT_LOG_TAG, "runStrokePath cancelLiveStroke: system pointer cancel")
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
                    AndroidLogger.debug(INPUT_LOG_TAG, "runStrokePath fingerPen $verdict: withdraw ${fingerPenJudge?.describe()}")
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
                        INPUT_LOG_TAG,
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
 * 그리기 시작점 해상 — 첫 down 을 page-local EMU 로 옮기고(어느 페이지에도 닿지 않으면 null), 그 점이 페이지 사각형 밖(페이지
 * 사이 간격 · 교차축 회색)이면 [onTapOutsidePage] 를 부르고 null 이다(여백 tap ① 과 같은 처분). 손글씨 · 지우개 · 도형 · 올가미 경로가 함께 쓰는 시작
 * 게이트다 — 그 지점의 페이지가 그 그리기의 소유 페이지가 된다. 올가미 경로는 [onTapOutsidePage] 로 회색 여부만 기록하고 처분은
 * 두 번째 손가락이 올 수 있는 동안 미룬다([awaitOutsideStartOrSettle]).
 *
 * 변환은 [ScreenPageMapping.pageLocalAt] 가 호출 시점의 변환 상태 · pivot 을 fresh read 해 한다(closure 의
 * stale capture 없음).
 *
 * @param logLabel DEBUG 로그의 경로 이름.
 * @return 시작점(소유 페이지 + page-local EMU), 시작하지 않으면 null.
 */
private fun resolveDrawingStart(
    firstDown: PointerInputChange,
    mapping: ScreenPageMapping,
    onTapOutsidePage: () -> Unit,
    logLabel: String
): PageLocalHit? {
    val firstHit = mapping.pageLocalAt(firstDown.position.toPointPx())
    if (firstHit == null) {
        // 어느 page 에도 hit 안 함 (cumulative content 영역 밖) — gesture 종료.
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(
                INPUT_LOG_TAG,
                "$logLabel: firstHit miss at content (${firstDown.position.x}, ${firstDown.position.y}) — gesture 종료"
            )
        }
        return null
    }
    if (mapping.isOutsidePageRect(firstDown.position.toPointPx(), firstHit)) {
        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(
                INPUT_LOG_TAG,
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
    mapping: ScreenPageMapping,
    lassoController: LassoSelectionController,
    lassoKindsProvider: () -> Set<LassoKind>,
    touchSlop: Float,
    onTapOutsidePage: () -> Unit,
    fingerPenJudge: FingerPenJudge?,
    onLongPress: (PageId, PointEMU) -> Unit
): DrawPathEnd {
    var outsidePage = false
    val firstHit = resolveDrawingStart(
        firstDown = firstDown,
        mapping = mapping,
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
                    AndroidLogger.debug(INPUT_LOG_TAG, "runLassoPath long-press: owner=${owner.raw} point=${firstHit.point}")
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
                            INPUT_LOG_TAG,
                            "runLassoPath select: owner=${owner.raw} points=${points.size} lengthPx=$screenLength outcome=$outcome"
                        )
                    }
                }
                change.consume()
                settled = true
                return DrawPathEnd.Finished
            }

            val ownerLocal = mapping.ownerLocalAt(change.position.toPointPx(), owner)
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
        AndroidLogger.debug(INPUT_LOG_TAG, "runLassoPath outside start: $outcome")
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
 * @param mapping 화면 ↔ 페이지 좌표 변환.
 * @param penConfig 현재 [PenConfig] (penType=ERASER 가정 — caller 가 분기 보장).
 * @param handwritingViewModel [HandwritingViewModel] 인스턴스 — eraseStrokeElementsAt /
 *   cancelLiveStroke / updateEraserCursor / clearEraserCursor / withdrawEraserCursor dispatch 진입점. 문지르기 끝
 *   확정([HandwritingViewModel.endErasing])은 이 경로를 감싼 호출부([runStrokePath])의 `finally` 가 부른다.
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
    mapping: ScreenPageMapping,
    penConfig: PenConfig,
    handwritingViewModel: HandwritingViewModel,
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
            AndroidLogger.debug(INPUT_LOG_TAG, "runEraserPath deferred flush n=${deferred.size} ($reason) ${startWindow.describe()}")
        }
        deferred.forEach { (center, radiusEmu) -> eraseAt(center, radiusEmu) }
        deferred.clear()
        deferring = false
    }

    fun discardDeferred(reason: String) {
        if (deferring && BuildConfig.DEBUG) {
            AndroidLogger.debug(INPUT_LOG_TAG, "runEraserPath deferred discarded n=${deferred.size} ($reason)")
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
            INPUT_LOG_TAG,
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
                AndroidLogger.debug(INPUT_LOG_TAG, "runEraserPath fingerPen long-press: withdraw ${fingerPenJudge?.describe()}")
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
                AndroidLogger.debug(INPUT_LOG_TAG, "runEraserPath yield: 2-finger detected mid-stroke ${startWindow.describe()}")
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
                AndroidLogger.debug(INPUT_LOG_TAG, "runEraserPath cancelLiveStroke: system pointer cancel")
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
                AndroidLogger.debug(INPUT_LOG_TAG, "runEraserPath fingerPen $verdict: withdraw ${fingerPenJudge?.describe()}")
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
                    INPUT_LOG_TAG,
                    "runEraserPath up — cancelLiveStroke: " +
                        "targetPageId=${targetPageId.raw}"
                )
            }
            change.consume()
            return DrawPathEnd.Finished
        } else {
            // drag — per-frame eraseStrokeElementsAt + updateEraserCursor/clearEraserCursor.
            //   좌표 변환은 부를 때의 배율 · pivot 으로 한다 — 끄는 도중 확대가 바뀌어도 맞는다.
            val hit = mapping.pageLocalAt(change.position.toPointPx())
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
 * [ShapeViewModel.startDrawing] 이 각인한 [com.starpiece.typen.application.viewmodel.LiveShapeState.ownerPageId]
 * 만을 소비하며, 본 helper 는 [ShapeViewModel.commitShape] 에 별도 pageId 를 전달하지 않는다.
 *
 * # 본문
 *
 * 1. **first hit + 시작 게이트** — [ScreenPageMapping.pageLocalAt] 위임. hit
 *    miss 시 gesture 종료(cumulative content 영역 밖 — 도형 그리기 시작 0). hit 이 성립해도 그
 *    지점이 [ScreenPageMapping.isOutsidePageRect] 로 페이지 사각형 밖이면 [onTapOutsidePage] 를 호출하고
 *    gesture 를 종료한다 — 그리기 시작은 페이지 사각형 안 down 에서만 일어난다.
 * 2. **owner=band 각인** — firstHit.pageId(도형을 그린 band). geometry 를 표현한 band 가 곧
 *    owner 이며, [ShapeViewModel.startDrawing] 이 이 값을
 *    [com.starpiece.typen.application.viewmodel.LiveShapeState.ownerPageId] 로 1회 각인한다
 *    (본 helper 에 dispatch target 지역 변수 없음 — 인자 이중화 제거).
 * 3. **startDrawing** — firstHit.pageId(owner=band) + first hit 의 page-local
 *    [com.starpiece.typen.domain.layout.model.PointEMU] 로 [ShapeViewModel.startDrawing] dispatch
 *    — owner 를 [com.starpiece.typen.application.viewmodel.LiveShapeState.ownerPageId] 로 1회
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
 *    - **drag** → [ScreenPageMapping.ownerLocalAt](owner=firstHit.pageId)
 *      로 owner-local 무clamp 사상한 점을 그대로 [ShapeViewModel.updateDrawing] 에 dispatch 한다 — 끝점의
 *      owner page 사각형 축별 clamp 와 선 잉크 돌출량 안쪽 clamp 는 `updateDrawing`
 *      (→ `ElementPagePlacement.drawingEndpoint`)이 한다(clamp 전 포인터로 막힌 변을 재야 하므로 여기서 자르지
 *      않는다). 문서 주축 범위 밖 프레임도 같은 무clamp 사상을 넘긴다. null(owner page 미발견)인 프레임만 frame skip.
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
 * @param mapping 화면 ↔ 페이지 좌표 변환.
 * @param shapeViewModel [ShapeViewModel] 인스턴스 — startDrawing / updateDrawing / commitShape /
 *   cancelDrawing dispatch 진입점.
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
    mapping: ScreenPageMapping,
    shapeViewModel: ShapeViewModel,
    touchSlop: Float,
    onTapOutsidePage: () -> Unit
): DrawPathEnd {
    // 1. first hit + 시작 게이트 — 손글씨 · 지우개 · 올가미와 같은 해상([resolveDrawingStart]).
    val firstHit: PageLocalHit = resolveDrawingStart(
        firstDown = firstDown,
        mapping = mapping,
        onTapOutsidePage = onTapOutsidePage,
        logLabel = "runShapePath"
    ) ?: return DrawPathEnd.Finished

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
            INPUT_LOG_TAG,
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
                    AndroidLogger.debug(INPUT_LOG_TAG, "runShapePath yield: 2-finger detected mid-drawing ${startWindow.describe()}")
                }
                settled = true
                return DrawPathEnd.YieldToViewport(event)
            }

            // 시스템 터치 취소 → 그리던 도형을 버리고 gesture 종료(손 뗌 판정보다 먼저 — runStrokePath 와 같은 이유).
            if (event.isSystemPointerCancel()) {
                shapeViewModel.cancelDrawing()
                if (BuildConfig.DEBUG) {
                    AndroidLogger.debug(INPUT_LOG_TAG, "runShapePath cancelDrawing: system pointer cancel")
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
                        INPUT_LOG_TAG,
                        "runShapePath commitShape: ownerPageId=${firstHit.pageId.raw}"
                    )
                }
                change.consume()
                settled = true
                return DrawPathEnd.Finished
            } else {
                // drag — owner(firstHit.pageId) 기준 page-local EMU 로 무clamp 사상한 점을 그대로 넘긴다 — 끝점
                //   clamp(owner page 사각형 → 돌출량 안쪽)는 ShapeViewModel.updateDrawing 이 한다.
                //   ShapeViewModel.liveShapeState 갱신 → ShapeLayer 의 collectAsState 자연 시각화(SSoT 정합).
                //   좌표 변환은 부를 때의 배율 · pivot 으로 한다 — 끄는 도중 확대가 바뀌어도 맞는다.
                val ownerLocal = mapping.ownerLocalAt(change.position.toPointPx(), firstHit.pageId)
                if (ownerLocal != null) {
                    shapeViewModel.updateDrawing(ownerLocal)
                }
                // null (owner page 미발견) 인 프레임만 frame skip. 문서 주축 범위 밖 프레임도 무clamp 사상을 넘긴다.
                change.consume()
            }
        }
    } finally {
        if (!settled) {
            shapeViewModel.cancelDrawing()
        }
    }
}
