package com.starpiece.docunote.presentation.compose.components

import android.view.Gravity
import android.view.Window
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.presentation.compose.theme.DimLevel
import com.starpiece.docunote.presentation.compose.theme.dimColor
import com.starpiece.docunote.presentation.compose.util.EditableFocusClaimHold
import com.starpiece.docunote.presentation.compose.util.isSystemPointerCancel
import com.starpiece.docunote.presentation.logging.AndroidLogger
import kotlin.math.roundToInt

/**
 * 편집 화면 위에 카드 하나를 띄우는 모달 창 골격 — 색상 팔레트(트리거 아래 카드 · 창 전체 스포이드 카드)와 수식 편집 패널(편집
 * 위치 카드)이 공유한다.
 *
 * # 창 성질
 *
 * 전체 화면 [Dialog] 하나로 구현한다 — `DialogProperties(usePlatformDefaultWidth = false,
 * decorFitsSystemWindows = false, dismissOnClickOutside = false)`(이 파일의 이 한 곳)가 유일한
 * 창 속성 지정점이다. 창 생성 시 한 곳([configureModalCardWindow], `DisposableEffect(window)`
 * 안)에서 플랫폼 dim 해제(`FLAG_DIM_BEHIND` 클리어) · 창 전이 0(`windowAnimations`) ·
 * `SOFT_INPUT_ADJUST_NOTHING` · `fitInsetsTypes = 0`(창 frame 이 화면 전체가 되어 상태바
 * 영역도 창 콘텐츠 안에 든다) · 창 크기 `MATCH_PARENT × MATCH_PARENT`(첫 relayout 부터 창
 * frame 을 화면 전체로 잡아, 콘텐츠 크기로 측정된 첫 relayout 이 세로 가운데 놓였다가 다음
 * relayout 에 원점으로 옮겨지는 창 이동 애니메이션을 없앤다) · gravity `TOP | START`([Dialog] 가
 * 첫 layout 뒤 창 크기를 콘텐츠 크기로 고정해도 원점을 `(0,0)` 에 붙잡아 위치 이동이 없다) ·
 * 시스템 바 배경 그리기(`FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS` — 창 관리자가 이 창을 상태바·
 * 내비게이션 바 배경 창으로 잡을 때마다 그 바를 불투명하게 바꾸는 것을 막는다) 일곱
 * 속성을 `Window` · `LayoutParams` 공개 API 로 1회 건다 — 매 재구성마다 걸지 않는다(재구성마다
 * 걸면 창 관리자를 불필요하게 다시 두드린다).
 * `usePlatformDefaultWidth = false` · `decorFitsSystemWindows = false` 는 콘텐츠 측정을 화면
 * 크기로 고정하고, `dismissOnClickOutside = false` 는 바깥 탭 dismiss 를 창 자신이 아니라
 * 루트 `pointerInput` 이 판정하게 한다(아래). `Back` 은 [Dialog] 가 자신의
 * `OnBackPressedDispatcher` 에 항상 활성인 콜백 1개를 등록해 받는다 — 활동의 디스패처를
 * 거치지 않고, 화면 키보드가 뜬 동안은 IME 콜백이 그 뒤 같은 우선순위로 등록돼 먼저 소비한다
 * (첫 `Back` = 키보드 하강, 다음 `Back` = 이 창 닫힘). 창 frame 이 상태바까지 덮으므로 scrim
 * 은 자신에게만 상태바 인셋 패딩을 둬 상태바 영역을 비 dim 으로 남긴다(루트는 무패딩 —
 * 좌표계가 창 좌표와 같게 유지된다).
 *
 * # 카드 배치 — 화면 좌표 차
 *
 * 이 창의 원점이 부모(활동) 창과 같은 화면 위치라고 가정하지 않는다(대화상자 창의 frame 은
 * 플랫폼 창 관리자가 정한다). 앵커 좌표는 이 컴포저블이 호출된 자리(부모 레이아웃)의 화면 절대
 * 좌표를 크기 0 [Layout] 의 [androidx.compose.ui.layout.LayoutCoordinates.parentLayoutCoordinates] 로
 * 재고, 카드는 창 콘텐츠 루트의 화면 좌표를 뺀 차로 배치한다 — 창 원점이 어긋나도 카드가 앵커에
 * 그대로 붙는다. 앵커는 배치 방식이 정한다([ModalCardPlacement]): 트리거 아래 카드는 부모 레이아웃
 * 사각형 자체, 편집 위치 카드는 부모 레이아웃 좌표의 사각형([ModalCardPlacement.EditAnchored.anchorInParent]).
 * 두 화면 좌표가 모두 산출되기 전에는 카드도 scrim 의 dim 도 그리지 않는다 — 첫 draw 는 투명하고,
 * 좌표가 나온 draw 에 dim 과 카드가 한 번에 뜬다(창이 처음 그려질 때 scrim 의 상태바 인셋 패딩이
 * 아직 0 이어도 상태바가 dim 되지 않는다).
 *
 * 카드 아랫변 한계는 두 배치가 같다([cardBottomLimit]) — 화면 하단 여백, 그리고 카드 안 어떤 노드가
 * focus 를 가진 동안에는 **활동 창**(이 컴포저블이 호출된 부모 컴포지션)의 IME 인셋 윗변에서 간격을
 * 뗀 값 중 더 좁은 쪽. 이 창 자신은 `SOFT_INPUT_ADJUST_NOTHING` 이라 키보드가 떠도 창 크기·위치가
 * 바뀌지 않는다. 이 창 자신의 IME 인셋은 읽지 않는다 — 그 값은 키보드 애니메이션을 프레임마다
 * 따라가고, 활동 창 인셋은 키보드가 뜨고 내릴 때 한 단계로 바뀌어 카드가 한 번에 옮겨진다. 트리거
 * 아래 카드는 넘치는 만큼만 위로 올리고 뒤집지 않으며([placeTriggerAnchoredCard]), 편집 위치 카드는
 * 앵커 아래에 넘치면 앵커 위로 뒤집는다([placeEditAnchoredCard]). 디버그 빌드는 카드의 화면
 * 사각형이 바뀔 때마다 1줄을 남긴다(`card top=… bottom=… imeBottom=… cardFocus=…` — 화면 좌표 px).
 *
 * # 입력 차단·닫기 수단
 *
 * 창 콘텐츠 루트는 열리면 자동으로 focus 를 갖는다(텍스트 필드가 아니라 `Esc` 수신용). 카드
 * 안 필드가 focus 를 비우면 창 안에 focus 를 받을 노드가 없어 `Esc` 가 죽으므로, 루트가 자기와
 * 하위를 합친 focus 가 비었음을 관찰해 효과에서 다시 요청한다. 닫기 수단은 카드 자체의 닫기 ·
 * 바깥 탭(포인터 하나 · **누른 순간**의 카드 경계 밖에서 시작 · 슬롭 안에서 뗌 — 손을 떼기 전에
 * 카드가 옮겨져도 누른 순간의 판정을 그대로 쓴다. 누르는 중 시스템이 터치를 취소하면
 * ([isSystemPointerCancel]) tap 이 아니라 닫지 않고 그 제스처만 끝낸다. 루트 `pointerInput` 이 raw
 * 포인터를 관찰만 하고 소비하지 않아 카드 안 제스처와 경쟁하지 않는다) · `Back`(이 창 자신의
 * `OnBackPressedDispatcher` 가 받는다 — 활동의 디스패처를 거치지 않는다) · `Esc` · 부모(호출부)
 * 생명주기의 `ON_PAUSE` 다. scrim 은 실 터치와 별개로 TalkBack 용 의미 동작 `onClick`(라벨 "닫기")도
 * 낸다. 수명이 긴 관찰자(생명주기 관찰자 · 포인터 판정 루프)도 닫힘 요청 콜백을 최신 참조로 부른다
 * — 호출부가 열린 동안 콜백을 바꿔도 첫 컴포지션의 콜백에 묶이지 않는다. 다섯 수단은 닫힘 사유
 * ([ModalCardDismissReason])를 싣고, 디버그 빌드에서 사유 1줄을 남긴다(`back` · `escape` ·
 * `outside` · `pause` · `scrim-semantics`).
 *
 * # 양보(claim) 수명
 *
 * 이 컴포저블이 컴포지션에 존재하는 동안 [EditableFocusClaimHold] 로 양보 1을 쥔다 — 창이
 * 열린 동안 호출부(편집 화면)가 문서 IME 세션을 끝내되 텍스트 선택을 카드 조작의 적용 대상으로
 * 보존하고, 닫혀 양보가 풀리면 그 선택을 접게 하는 신호다. 양보 획득은 [Dialog] 보다 먼저
 * 합성되어 창 추가보다 앞선다. 생명주기 관찰은 **부모 컴포지션**에서만 한다 — 창 콘텐츠
 * 안의 `LocalLifecycleOwner` 는 창이 승계하는 활동의 것이라, 호출부(편집 화면)의 일시정지
 * 관찰자와 다른 소유자를 본다.
 *
 * # 창 전체 카드
 *
 * [placement] 가 [ModalCardPlacement.FullWindow] 면 같은 창 안에서 카드 성질만 바뀐다 — scrim(과 그
 * 의미 동작 "닫기")을 그리지 않고, 카드 배치 없이 content 가 창 콘텐츠 전체를 채우며, 바깥 tap
 * 닫기가 없다. Back · Esc 는 닫힘 요청 대신 [ModalCardPlacement.FullWindow.onStepBack] 을 부른다
 * (디버그 사유 `back-step-back` · `escape-step-back`). 창 속성 · 양보 · 루트 focus · 일시정지 닫힘은
 * 그대로다 — 창이 다시 만들어지지 않으므로 배치 방식이 바뀌어도 양보가 끊기지 않는다. 배치 방식
 * 판정은 최신 참조로 읽어, 열린 뒤 카드가 바뀌어도 첫 컴포지션의 배치 방식에 묶이지 않는다.
 *
 * 창 콘텐츠 루트의 화면 좌표는 모든 배치 방식에서 [LocalModalCardWindowOriginOnScreen] 로 content
 * 에 준다 — 창 전체 카드가 자기 좌표를 따로 재면 교체 첫 프레임에 원점이 없어 dim 없는 프레임이
 * 생기므로, 골격이 이미 잰 값을 쓴다.
 *
 * @param onDismissRequest 위 닫기 수단 전부가 사유와 함께 호출하는 닫힘 요청 콜백 (창 전체 카드의 Back · Esc 제외)
 * @param onFocusClaimChanged 컴포지션 수명 동안의 양보 신호
 * @param placement 카드 배치 방식
 * @param logTag 디버그 로그 태그
 * @param testTagPrefix 루트 · scrim · 카드의 테스트 태그 머리(`{머리}-root` · `{머리}-scrim` · `{머리}-card`)
 * @param cardContentPadding 카드 Surface 안쪽 여백
 * @param content 창 안에 뜰 카드 콘텐츠
 */
@Composable
internal fun ModalCardWindow(
    onDismissRequest: (ModalCardDismissReason) -> Unit,
    onFocusClaimChanged: (Boolean) -> Unit,
    placement: ModalCardPlacement,
    logTag: String,
    testTagPrefix: String,
    cardContentPadding: PaddingValues,
    content: @Composable () -> Unit,
) {
    EditableFocusClaimHold(onFocusClaimChanged)

    val currentOnDismissRequest by rememberUpdatedState(onDismissRequest)
    // 배치 방식의 최신 참조 — 같은 창에서 카드가 바뀌어도(격자 ↔ 스포이드) Back · Esc · 바깥 tap
    // 판정이 첫 컴포지션의 배치 방식에 묶이지 않는다.
    val currentPlacement by rememberUpdatedState(placement)

    fun dismiss(reason: ModalCardDismissReason) {
        logModalCardDismiss(logTag, reason.label)
        currentOnDismissRequest(reason)
    }

    /** Back · Esc 의 처분 — 창 전체 카드는 한 단계 뒤로, 그 밖은 닫힘 요청. */
    fun stepBackOrDismiss(reason: ModalCardDismissReason) {
        when (val shown = currentPlacement) {
            is ModalCardPlacement.FullWindow -> {
                logModalCardDismiss(logTag, "${reason.label}-step-back")
                shown.onStepBack()
            }
            ModalCardPlacement.BelowTrigger, is ModalCardPlacement.EditAnchored -> dismiss(reason)
        }
    }

    val parentLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(parentLifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) dismiss(ModalCardDismissReason.PAUSE)
        }
        parentLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { parentLifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var parentScreenRect by remember { mutableStateOf<IntRect?>(null) }
    Layout(
        content = {},
        modifier = Modifier.onGloballyPositioned { coordinates ->
            val parent = coordinates.parentLayoutCoordinates ?: return@onGloballyPositioned
            val topLeft = parent.positionOnScreen()
            if (topLeft.isSpecified) {
                val size = parent.size
                parentScreenRect = IntRect(
                    left = topLeft.x.roundToInt(),
                    top = topLeft.y.roundToInt(),
                    right = topLeft.x.roundToInt() + size.width,
                    bottom = topLeft.y.roundToInt() + size.height,
                )
            }
        },
    ) { _, _ -> layout(0, 0) {} }

    // 활동 창(부모 컴포지션의 LocalView)의 IME 인셋 객체 — [Dialog] 콘텐츠 안에서 얻으면
    // Dialog 창 자신의 인셋(키보드 애니메이션을 프레임마다 따라가는 값)이 되므로 여기서 얻는다.
    // 값 읽기(getBottom)는 카드 배치 블록 한 곳에서 하므로, 인셋이 바뀌면 재구성 없이 배치만
    // 다시 돈다.
    val activityIme = WindowInsets.ime

    Dialog(
        onDismissRequest = { stepBackOrDismiss(ModalCardDismissReason.BACK) },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false,
        ),
    ) {
        val window = (LocalView.current.parent as DialogWindowProvider).window
        DisposableEffect(window) {
            configureModalCardWindow(window)
            onDispose {}
        }

        val density = LocalDensity.current
        val bottomMarginPx = with(density) { ModalCardBottomMarginDp.dp.roundToPx() }
        val keyboardGapPx = with(density) { ModalCardKeyboardGapDp.dp.roundToPx() }
        val statusBars = WindowInsets.statusBars

        var contentOriginScreen by remember { mutableStateOf(Offset.Unspecified) }
        var cardWindowRect by remember { mutableStateOf<IntRect?>(null) }
        // 디버그 로그 전용 기록 칸 — 관찰 대상 상태가 아니다(쓰기가 배치·재구성을 다시 부르지
        // 않는다). 배치 블록이 마지막으로 쓴 가림 입력, 마지막으로 남긴 카드 화면 사각형, 배치 실행 횟수와 마지막 배치 입력.
        val lastPlacedImeBottom = remember { IntArray(1) }
        val lastLoggedCardScreenRect = remember { arrayOfNulls<IntRect>(1) }
        val placeRuns = remember { IntArray(1) }
        val lastPlaceInputs = remember { arrayOfNulls<List<Any>>(1) }
        val focusRequester = remember { FocusRequester() }
        var rootHasFocus by remember { mutableStateOf(false) }
        // 루트 자신이 아니라 카드 안 어떤 노드가 focus 를 가진 동안만 참(카드 안 텍스트 필드가
        // 화면 키보드를 부르는 동안 — 키보드 가림 반응을 이 사실 하나로 한정한다).
        var cardHasFocus by remember { mutableStateOf(false) }

        LaunchedEffect(rootHasFocus) {
            if (!rootHasFocus) focusRequester.requestFocus()
        }

        val parent = parentScreenRect
        val anchorScreen: IntRect? = when (val shown = placement) {
            ModalCardPlacement.BelowTrigger -> parent
            is ModalCardPlacement.EditAnchored -> parent?.let { shown.anchorInParent.translate(it.left, it.top) }
            is ModalCardPlacement.FullWindow -> null
        }
        val anchorInContent: IntRect? = if (anchorScreen != null && contentOriginScreen.isSpecified) {
            anchorScreen.translate(-contentOriginScreen.x.roundToInt(), -contentOriginScreen.y.roundToInt())
        } else {
            null
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { coordinates -> contentOriginScreen = coordinates.positionOnScreen() }
                // 관찰자를 focus 대상(focusable) 앞에 둔다 — 뒤에 두면 루트 자신이 아니라 하위
                // 대상의 focus 만 관찰한다. hasFocus 는 루트 자신이거나 하위가 focus 면 참,
                // isFocused 는 루트 자신이 focus 일 때만 참이라 그 차(hasFocus && !isFocused)가
                // "카드 안 노드가 focus" 다.
                .onFocusChanged { state ->
                    val nextCardHasFocus = state.hasFocus && !state.isFocused
                    if (BuildConfig.DEBUG && (state.hasFocus != rootHasFocus || nextCardHasFocus != cardHasFocus)) {
                        AndroidLogger.debug(logTag, "focus root=${state.hasFocus} card=$nextCardHasFocus")
                    }
                    rootHasFocus = state.hasFocus
                    cardHasFocus = nextCardHasFocus
                }
                .focusRequester(focusRequester)
                .focusable()
                .onKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                        stepBackOrDismiss(ModalCardDismissReason.ESCAPE)
                        true
                    } else {
                        false
                    }
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(pass = PointerEventPass.Initial)
                        val downId = down.id
                        val downPosition = down.position
                        // 누른 순간의 카드 경계로 고정한다 — 손을 떼기 전에 카드가 옮겨져도(예:
                        // 앵커가 바뀌어 재배치) 이 값은 바뀌지 않는다.
                        val insideCardAtDown = cardWindowRect?.contains(downPosition.round()) == true
                        var singlePointer = true
                        var released: PointerInputChange? = null
                        while (released == null) {
                            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                            // 시스템 터치 취소는 tap 이 아니다 — 닫지 않고 이 제스처를 끝낸다. 이 노드는 창 루트의
                            //   Initial pass 관찰자라 자식보다 먼저 보며, 실제 손 뗌의 떨어짐은 미소비로 도착한다.
                            if (event.isSystemPointerCancel()) return@awaitEachGesture
                            if (event.changes.count { it.pressed } > 1) singlePointer = false
                            val stillDown = event.changes.any { it.id == downId && it.pressed }
                            if (!stillDown) {
                                released = event.changes.firstOrNull { it.id == downId }
                                    ?: event.changes.firstOrNull()
                            }
                        }
                        val upPosition = released?.position ?: downPosition
                        val distance = (upPosition - downPosition).getDistance()
                        val cardPlaced = currentPlacement !is ModalCardPlacement.FullWindow
                        if (cardPlaced && singlePointer && !insideCardAtDown && distance <= viewConfiguration.touchSlop) {
                            dismiss(ModalCardDismissReason.OUTSIDE)
                        }
                    }
                }
                .testTag("$testTagPrefix-root"),
        ) {
            CompositionLocalProvider(LocalModalCardWindowOriginOnScreen provides contentOriginScreen) {
                when (placement) {
                    ModalCardPlacement.BelowTrigger, is ModalCardPlacement.EditAnchored -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                // 창 frame 이 fitInsetsTypes = 0 으로 화면 전체가 되어 상태바 영역도 창
                                // 콘텐츠에 든다 — scrim 만 상태바 인셋 패딩을 둬 그 영역을 비 dim 으로
                                // 남긴다. 루트는 패딩하지 않는다(좌표계가 창 좌표와 같게 유지된다).
                                .windowInsetsPadding(WindowInsets.statusBars)
                                // dim 은 카드 배치와 같은 판정값(anchorInContent)에 묶는다 — 두 좌표가
                                // 나오기 전 draw 는 투명하고, 나온 draw 에 dim 과 카드가 함께 그려진다.
                                .then(
                                    if (anchorInContent != null) {
                                        Modifier.background(dimColor(DimLevel.LIGHT))
                                    } else {
                                        Modifier
                                    }
                                )
                                .semantics {
                                    onClick(label = "닫기") {
                                        dismiss(ModalCardDismissReason.SCRIM_SEMANTICS)
                                        true
                                    }
                                }
                                .testTag("$testTagPrefix-scrim"),
                        )

                        Layout(
                            modifier = Modifier.fillMaxSize(),
                            content = {
                                Surface(
                                    shape = MenuDefaults.shape,
                                    color = MenuDefaults.containerColor,
                                    tonalElevation = MenuDefaults.TonalElevation,
                                    shadowElevation = MenuDefaults.ShadowElevation,
                                    modifier = Modifier
                                        .testTag("$testTagPrefix-card")
                                        .onGloballyPositioned { coordinates ->
                                            cardWindowRect = IntRect(
                                                offset = coordinates.positionInWindow().round(),
                                                size = coordinates.size,
                                            )
                                            if (BuildConfig.DEBUG) {
                                                val screenRect = IntRect(
                                                    offset = coordinates.positionOnScreen().round(),
                                                    size = coordinates.size,
                                                )
                                                if (screenRect != lastLoggedCardScreenRect[0]) {
                                                    lastLoggedCardScreenRect[0] = screenRect
                                                    AndroidLogger.debug(
                                                        logTag,
                                                        "card top=${screenRect.top} bottom=${screenRect.bottom}" +
                                                            " imeBottom=${lastPlacedImeBottom[0]} cardFocus=$cardHasFocus",
                                                    )
                                                }
                                            }
                                        },
                                ) {
                                    Column(modifier = Modifier.padding(cardContentPadding)) {
                                        content()
                                    }
                                }
                            },
                        ) { measurables, constraints ->
                            val placeable = measurables.single().measure(Constraints())
                            layout(constraints.maxWidth, constraints.maxHeight) {
                                val anchorRect = anchorInContent ?: return@layout
                                val cardSize = IntSize(placeable.width, placeable.height)
                                // 컨테이너는 창 콘텐츠 전체 크기다 — 키보드로 줄이지 않는다(이 창은
                                // ADJUST_NOTHING). IME 가림은 imeBottomPx 인자로만 반영한다.
                                val container = IntSize(constraints.maxWidth, constraints.maxHeight)
                                val imeBottomPx = if (cardHasFocus) activityIme.getBottom(density) else 0
                                val bottomLimit = cardBottomLimit(container.height, bottomMarginPx, imeBottomPx, keyboardGapPx)
                                val offset = when (placement) {
                                    is ModalCardPlacement.EditAnchored -> placeEditAnchoredCard(
                                        anchor = anchorRect,
                                        card = cardSize,
                                        containerWidth = container.width,
                                        topLimit = statusBars.getTop(density),
                                        bottomLimit = bottomLimit,
                                    )
                                    // 창 전체 카드는 이 갈래에 오지 않는다(카드 배치 없음) — 종류를 빠짐없이 적어 새 배치 방식의 누락을 컴파일이 잡는다.
                                    ModalCardPlacement.BelowTrigger, is ModalCardPlacement.FullWindow -> placeTriggerAnchoredCard(
                                        anchor = anchorRect,
                                        card = cardSize,
                                        containerWidth = container.width,
                                        bottomLimit = bottomLimit,
                                    )
                                }
                                lastPlacedImeBottom[0] = imeBottomPx
                                if (BuildConfig.DEBUG) {
                                    // 배치 입력 진단 — 실행마다 세고, 입력이 바뀐 실행만 1줄. 원시 IME 값은 이 분기에서만 읽는다
                                    //   (디버그 빌드는 focus 가 없어도 IME 변화가 배치를 다시 부르지만 그때 imeBottomPx 는 0 이라
                                    //   배치 결과는 같다).
                                    placeRuns[0]++
                                    val inputs = listOf(cardHasFocus, activityIme.getBottom(density), imeBottomPx, bottomLimit, anchorRect, offset.y)
                                    if (inputs != lastPlaceInputs[0]) {
                                        lastPlaceInputs[0] = inputs
                                        AndroidLogger.debug(
                                            logTag,
                                            "place run=${placeRuns[0]} focus=$cardHasFocus imeRaw=${inputs[1]} ime=$imeBottomPx" +
                                                " limit=$bottomLimit anchor=$anchorRect y=${offset.y}",
                                        )
                                    }
                                }
                                placeable.placeRelative(offset.x, offset.y)
                            }
                        }
                    }
                    is ModalCardPlacement.FullWindow -> {
                        // 창 전체 카드 — scrim · 카드 배치 · 바깥 tap 닫기가 없다. content 가 창 콘텐츠
                        // 전체를 채우고 dim 은 content 가 직접 그린다.
                        Box(modifier = Modifier.fillMaxSize()) {
                            content()
                        }
                    }
                }
            }
        }
    }
}

/**
 * [ModalCardWindow] 의 창 속성 일곱을 공개 `Window` · `LayoutParams` API 로 건다 — 창 생성 시
 * 한 번만 부른다(재구성마다 다시 걸지 않는다).
 *
 * - `FLAG_DIM_BEHIND` 해제 — 플랫폼 dim 을 끈다(scrim 은 이 컴포저블 자신이 그린다).
 * - `FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS` — 이 창이 상태바·내비게이션 바 배경을 스스로 그리는
 *   것으로 창 관리자에 선언한다. 창 관리자는 화면 전체 속성(`MATCH_PARENT × MATCH_PARENT` ·
 *   원점 `(0,0)`)의 첫 relayout 창을 상태바 배경 창으로 잡고, 이후에는 내비게이션 바 배경 창으로
 *   잡는다 — 이 플래그가 없으면 그때마다 그 바를 불투명하게 바꾼다. 대화상자 floating 테마는
 *   이 플래그를 스스로 걸지 않으므로 여기서 건다. floating 창은 바 배경을 스스로 그리지
 *   않으므로, 열린 동안 내비게이션 바 띠 뒤로 scrim dim 이 비친다.
 * - 창 전이 0(`setWindowAnimations(0)`) — 열림·닫힘에 플랫폼 전이 애니메이션을 쓰지 않는다.
 * - `SOFT_INPUT_ADJUST_NOTHING` — 화면 키보드가 떠도 창을 줄이거나 올리지 않는다(카드 배치는
 *   이 컴포저블이 활동 창 IME 인셋을 카드 안 focus 동안만 읽어 직접 계산한다).
 * - `fitInsetsTypes = 0`(`Window.setAttributes` 로 전달 — `LayoutParams` 제자리 수정은 창
 *   관리자에 닿지 않는다) — 창 frame 을 화면 전체로 넓혀 콘텐츠 측정 크기와 맞춘다.
 * - 창 크기 `MATCH_PARENT × MATCH_PARENT` — 첫 relayout 부터 창 frame 을 화면 전체로 잡는다
 *   (크기를 콘텐츠에 맞추면 첫 relayout 이 "화면 − 시스템 바" 높이로 세로 가운데에 놓였다가
 *   다음 relayout 에 원점으로 옮겨지며 창 관리자의 이동 애니메이션이 돈다).
 * - gravity `TOP | START` — 첫 layout 뒤 [Dialog] 가 창 크기를 콘텐츠 크기로 고정해도 원점을
 *   `(0,0)` 에 붙잡아 위치 이동이 없다.
 */
private fun configureModalCardWindow(window: Window) {
    window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
    window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
    window.setWindowAnimations(0)
    window.setSoftInputMode(
        WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING or
            WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED
    )
    window.attributes = window.attributes.apply { fitInsetsTypes = 0 }
    window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
    window.setGravity(Gravity.TOP or Gravity.START)
}

/** [ModalCardWindow] 의 카드 배치 방식. */
internal sealed interface ModalCardPlacement {

    /** 호출 자리(트리거를 감싸는 부모 레이아웃) 아래 카드 — 넘치는 만큼만 위로, 뒤집지 않음(색상 팔레트 격자 · 커스텀 편집기). */
    data object BelowTrigger : ModalCardPlacement

    /**
     * 편집 위치 카드 — 앵커 아래가 기준이고 넘치면 앵커 위로 뒤집는다(수식 편집 패널).
     *
     * @property anchorInParent 앵커 사각형 — 호출 자리(부모 레이아웃) 좌표 px
     */
    data class EditAnchored(val anchorInParent: IntRect) : ModalCardPlacement

    /**
     * 창 콘텐츠 전체를 덮는 카드 — scrim · 카드 배치 · 바깥 tap 닫기 없음(스포이드 카드).
     *
     * @property onStepBack Back · Esc 가 부르는 한 단계 뒤로 가기 (닫힘 요청 대신)
     */
    data class FullWindow(val onStepBack: () -> Unit) : ModalCardPlacement
}

/** [ModalCardWindow] 의 닫힘 요청 사유 — [label] 은 디버그 로그의 사유 문자열이다. */
internal enum class ModalCardDismissReason(val label: String) {
    BACK("back"),
    ESCAPE("escape"),
    OUTSIDE("outside"),
    PAUSE("pause"),
    SCRIM_SEMANTICS("scrim-semantics"),
}

/**
 * [ModalCardWindow] 가 잰 창 콘텐츠 루트의 화면 좌표 — 카드 content 가 읽는다. 아직 재지 않았으면
 * [Offset.Unspecified].
 */
internal val LocalModalCardWindowOriginOnScreen = compositionLocalOf { Offset.Unspecified }

/** 디버그 빌드에서만 [ModalCardWindow] 의 닫힘 요청 사유 1줄을 남긴다. */
private fun logModalCardDismiss(logTag: String, reason: String) {
    if (BuildConfig.DEBUG) {
        AndroidLogger.debug(logTag, "dismiss reason=$reason")
    }
}

/** 카드 아랫변 한계의 화면 하단 여백(dp) — `MenuVerticalMargin` 과 같은 값. px 환산은 호출부(창 자신의 density)가 한다. */
internal const val ModalCardBottomMarginDp = 48

/** 키보드 윗변과 카드 아랫변 사이 간격(dp) — 화면 하단 여백과 별도 상수다. */
internal const val ModalCardKeyboardGapDp = 16

/**
 * 카드 아랫변이 넘지 않을 y 한계(px) — 화면 하단 여백(`containerHeight − bottomMarginPx`)이고, [imeBottomPx] 가 있으면(화면
 * 키보드가 뜬 동안 카드 안 노드가 focus 여서 가림이 반영되는 상태) 키보드 윗변에서 [keyboardGapPx] 를 뗀 값과 여백 한계 중 더
 * 좁은 쪽(작은 IME 인셋에서도 화면 하단 여백이 우선하도록). 두 배치 함수가 같은 한계를 쓴다.
 *
 * @param containerHeight 배치 가능 영역 높이(px) — 창 콘텐츠 전체, 키보드로 줄이지 않는다
 * @param bottomMarginPx 화면 하단 여백(px)
 * @param imeBottomPx 키보드 가림 반영 대상 IME 하단 인셋(px) — 반영하지 않을 때는 0
 * @param keyboardGapPx IME 윗변과 카드 아랫변 사이 간격(px)
 */
internal fun cardBottomLimit(containerHeight: Int, bottomMarginPx: Int, imeBottomPx: Int, keyboardGapPx: Int): Int {
    var limit = containerHeight - bottomMarginPx
    if (imeBottomPx > 0) {
        limit = minOf(limit, containerHeight - imeBottomPx - keyboardGapPx)
    }
    return limit
}

/**
 * 카드(스와치 그리드·커스텀 색 편집기)를 트리거 앵커에 붙여 배치할 오프셋을 구하는 순수 함수.
 *
 * x 는 앵커 시작 정렬 → 끝 정렬 → 컨테이너 안 clamp 사다리다(현행 `DropdownMenu` 후보 순서를
 * 가운데 정렬 생략으로 단순화). 채택 조건은 `0 ≤ x ∧ x + w ≤ W`, 두 후보 모두 불성립하면
 * 유효 범위로 강제 clamp 한다.
 *
 * y 는 항상 앵커 아래를 기준으로 한다 — 뒤집지 않는다. 카드가 [bottomLimit]([cardBottomLimit])을 넘치는
 * 만큼만 위로 올리고, 하한 clamp 는 두지 않는다 — 위쪽이 화면 밖으로 잘리는 것을 허용하고, 그만큼
 * 앵커를 덮을 수 있다.
 *
 * @param anchor 앵커 사각형(콘텐츠 좌표, px)
 * @param card 카드 크기(px)
 * @param containerWidth 배치 가능 영역 폭(px)
 * @param bottomLimit 카드 아랫변 한계(px)
 */
internal fun placeTriggerAnchoredCard(anchor: IntRect, card: IntSize, containerWidth: Int, bottomLimit: Int): IntOffset {
    val w = card.width
    val h = card.height

    val xStartRange = 0..(containerWidth - w)
    val xStart = anchor.left
    val xEnd = anchor.right - w
    val x = when {
        xStart in xStartRange -> xStart
        xEnd in xStartRange -> xEnd
        else -> (containerWidth - w).coerceAtLeast(0)
    }

    val y = anchor.bottom - maxOf(0, anchor.bottom + h - bottomLimit)
    return IntOffset(x, y)
}

/**
 * 카드(수식 편집 패널)를 편집 위치 앵커에 붙여 배치할 오프셋을 구하는 순수 함수.
 *
 * x 는 앵커 시작 정렬이고 컨테이너 안으로 clamp 한다(카드가 컨테이너보다 넓으면 0).
 *
 * y 는 앵커 아래(`anchor.bottom`)가 기준이다 — 카드 아랫변이 [bottomLimit]([cardBottomLimit] — 화면 하단 여백 · 키보드 윗변)을
 * 넘으면 앵커 위(`anchor.top − h`)로 뒤집고(뒤집은 아랫변 `anchor.top` 도 [bottomLimit] 안일 때 — 앵커 줄이 키보드 뒤면 뒤집지 않는다), 위에도 [topLimit](상태바 아래) 안에 들지 않으면 아랫변을 [bottomLimit] 에 맞추되
 * [topLimit] 위로는 올리지 않는다. 앵커 줄의 문서 내용은 아래 · 위 배치에서 가리지 않는다(마지막 clamp 만 가릴 수 있다).
 *
 * @param anchor 앵커 사각형(콘텐츠 좌표, px) — 편집 위치 줄의 위 · 아래
 * @param card 카드 크기(px)
 * @param containerWidth 배치 가능 영역 폭(px)
 * @param topLimit 카드 윗변이 올라갈 수 있는 y 하한(px)
 * @param bottomLimit 카드 아랫변 한계(px)
 */
internal fun placeEditAnchoredCard(anchor: IntRect, card: IntSize, containerWidth: Int, topLimit: Int, bottomLimit: Int): IntOffset {
    val x = anchor.left.coerceIn(0, (containerWidth - card.width).coerceAtLeast(0))
    val below = anchor.bottom
    val above = anchor.top - card.height
    val y = when {
        below + card.height <= bottomLimit -> below
        // 뒤집은 카드의 아랫변(= anchor.top)도 한계 안이어야 한다 — 앵커 줄이 키보드 뒤에 있으면 뒤집어도 키보드에 걸린다.
        above >= topLimit && anchor.top <= bottomLimit -> above
        else -> maxOf(topLimit, bottomLimit - card.height)
    }
    return IntOffset(x, y)
}
