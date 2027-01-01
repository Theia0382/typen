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
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.PointerType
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
import com.starpiece.typen.viewport.TransformState
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.core.rendering.InputCoordinateResolver
import com.starpiece.typen.core.rendering.PageLocalHit
import com.starpiece.typen.core.rendering.ViewportCalculator
import com.starpiece.typen.domain.common.input.PointerKind
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.PageId
import com.starpiece.typen.domain.editor.FormulaTarget
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.LayoutBasis
import com.starpiece.typen.domain.handwriting.model.PenConfig
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.platform.logging.android.AndroidLogger
import com.starpiece.typen.presentation.compose.screens.model.ElementHandleMetrics
import com.starpiece.typen.presentation.compose.screens.model.SelectionHandleAnchors
import com.starpiece.typen.presentation.compose.screens.model.SelectionHandleMetrics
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
import com.starpiece.typen.presentation.gesture.shouldExitPump
import com.starpiece.typen.presentation.input.InputMode
import kotlinx.coroutines.withTimeoutOrNull
import com.starpiece.typen.application.viewmodel.element.LassoSelectionController
import com.starpiece.typen.application.viewmodel.element.LassoKind
import com.starpiece.typen.document.Px
import com.starpiece.typen.viewport.ScreenPxProvider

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
 * - [GestureState.Handwriting] → [PenInputHandler] · [EraserInputHandler] — 지우개 입력(Eraser — 스타일러스 지우개 끝, 또는 접촉 시작에 측면 버튼을
 *   누른 스타일러스)이면 지우개 도구 설정([eraserTipConfig] — 입력 모드 · 펜 설정과 무관), 그 밖은 현재 펜 설정. 손가락(이 상태에
 *   오는 손가락은 손가락 펜 켬의 손가락뿐이다)이면 판정 추적기를 붙인다 — 잉크는 down 에서 바로 그리고, 시간 · 이동으로 tap ·
 *   long-press 가 나면 그리던 것을 거두고([DrawPathEnd.Tap] · [DrawPathEnd.LongPress]) 같은 gesture 를 엔진의 의도 미확정
 *   대기([GestureState.SingleTouch])에서 손 뗌 · 타임아웃으로 잇는다(판정 규칙은 [FingerPenTouch]). 지우개 끝 설정 · 판정
 *   추적기는 포인터 종류로 고르는 **실행 인자**이지 경로 판정이 아니다.
 * - [GestureState.ShapeDrawing] → [ShapeInputHandler].
 * - [GestureState.Lassoing] (올가미 모드의 스타일러스, 또는 현재 선택 밖에 내려온 손가락) → [LassoInputHandler] — 손가락이면 판정
 *   추적기를 붙인다(tap · 점 = 선택 해제, 정지 long-press = 붙여넣기 메뉴 요청).
 * - [GestureState.SingleTouch] · [GestureState.ImagePlacing] → 엔진 펌프(아래).
 * - [GestureState.Idle] (Mouse / Unknown) → 처리하지 않는다(소비하지 않음) — 포인터가 남아 있으면 잔여 대기.
 *
 * 네 그리기는 루프 하나([runDrawing])를 함께 쓴다.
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
 *   진입 판정이 도형 그리기로 보내고, 그 외 모드의 Touch 입력이 엔진 펌프에 도달한다(손가락 펜 켬이면 직행 hit · 판정 뒤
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
 * @param handwritingViewModel [HandwritingViewModel] 인스턴스 — [PenInputHandler] · [EraserInputHandler] 의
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
 * @param dpi content space pixel ↔ EMU 변환의 dpi (Editor 매체 — `ScreenDensity(LocalDensity.current.density).dpi`).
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
 * @param shapeViewModel [ShapeViewModel] 인스턴스 — 도형 그리기([ShapeInputHandler])의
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
    transformOriginScreenXProvider: ScreenPxProvider = ScreenPxProvider { Px(0f) },
    transformOriginScreenYProvider: ScreenPxProvider = ScreenPxProvider { Px(0f) },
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
                val touchSlop = Px(viewConfiguration.touchSlop)
                val longPressTimeoutMillis = viewConfiguration.longPressTimeoutMillis
                // 선택 핸들 dp → px 1회 환산 — dp 단위 SSoT 는 SelectionHandleMetrics.
                val selectionHandleSizePx = SelectionHandleMetrics.HANDLE_SIZE_DP.dp.toPx()
                val selectionHandleHitRadiusPx = SelectionHandleMetrics.HIT_RADIUS_DP.dp.toPx()
                // element 핸들 hit 반경·회전 오프셋 dp → px 1회 환산 — dp 단위 SSoT 는 ElementHandleMetrics.
                val elementHandleHitRadiusPx = ElementHandleMetrics.HIT_RADIUS_DP.dp.toPx()
                val elementRotationHandleOffsetPx = ElementHandleMetrics.ROTATION_HANDLE_OFFSET_DP.dp.toPx()
                // 더블탭 escalation 거리 판정 dp → px 1회 환산.
                val doubleTapSlopPx = Px(DOUBLE_TAP_SLOP_DP.dp.toPx())
                // 가장자리 자동 스크롤 밴드 폭 dp → px 1회 환산 — dp 단위 SSoT 는 TextSelectionEdgeScroll.
                val edgeBandPx = Px(TextSelectionEdgeScroll.EDGE_BAND_DP.dp.toPx())
                // 좌표 변환 · 화면 이동 쓰기 · hit 해상 — 입력 코루틴 수명에 하나. 문서와 변환 상태는 부를 때마다 provider 로 다시 읽는다.
                val mapping = ScreenPageMapping(
                    documentProvider = documentProvider,
                    resolver = inputCoordinateResolver,
                    transformStateProvider = transformStateProvider,
                    originXProvider = transformOriginScreenXProvider,
                    originYProvider = transformOriginScreenYProvider,
                    dpi = dpi
                )
                val viewport = InputViewportWriter(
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
                val pen = PenInputHandler(mapping, handwritingViewModel, penConfig)
                val eraser = EraserInputHandler(mapping, handwritingViewModel)
                val shape = shapeViewModel?.let { ShapeInputHandler(mapping, it) }
                val lasso = lassoController?.let {
                    LassoInputHandler(mapping, it, lassoKindsProvider, touchSlop, onLassoLongPress, onSelectionChanging)
                }
                val router = GestureActionRouter(
                    text = text,
                    element = elementControllers?.let { ElementInputHandler(mapping, it, onSelectionChanging) },
                    lasso = lasso,
                    placement = placement,
                    pen = pen,
                    eraser = eraser,
                    shape = shape,
                    viewport = viewport,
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

                        // 그리기 루프 — 이 gesture 의 공통 인자를 묶는다. [judged] 면 손가락 판정(tap · long-press · 잉크 · 점)을 붙인다.
                        suspend fun AwaitPointerEventScope.draw(handler: DrawingHandler, judged: Boolean): DrawPathEnd = runDrawing(
                            firstDown = firstDown,
                            handler = handler,
                            mapping = mapping,
                            touchSlop = touchSlop,
                            judge = if (judged) FingerPenJudge(firstDown, touchSlop, longPressTimeoutMillis) else null,
                            onTapOutsidePage = onTapOutsidePage
                        )

                        // 잉크 — 선택을 접고 획을 그리거나 지운다. [inkConfig] 의 펜 종류가 지우개면 지우개다. [fingerCtx] 가 있으면
                        //   (손가락 펜 켬의 손가락) 손가락 판정을 붙이고, tap · long-press 면 이 컨텍스트로 엔진에 넘긴다.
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
                            val handler = if (inkConfig.penType == PenType.ERASER) eraser.configured(inkConfig) else pen
                            val end = draw(handler, judged = fingerCtx != null)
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
                                val end = draw(checkNotNull(shape) { "도형 ViewModel 없이 도형 그리기로 진입" }, judged = false)
                                continueAfterDrawing(end, seed = routed)
                            }

                            GestureState.Lassoing -> {
                                // 올가미 — 스타일러스, 또는 현재 선택 밖에 내려온 손가락. 손가락은 판정 추적기를 붙인다(tap · 점 = 선택
                                //   해제, 정지 long-press = 붙여넣기 메뉴 요청, 이동 = 올가미).
                                onSelectionChanging()
                                editing.collapseSelectionIfActive()
                                firstDown.consume()
                                val end = draw(
                                    handler = checkNotNull(lasso) { "올가미 controller 없이 올가미로 진입" },
                                    judged = pointerKind == PointerKind.Touch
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
