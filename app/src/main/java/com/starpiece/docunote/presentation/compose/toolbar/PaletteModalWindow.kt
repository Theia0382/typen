package com.starpiece.docunote.presentation.compose.toolbar

import android.util.Log
import android.view.Window
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import com.starpiece.docunote.presentation.compose.util.EditableFocusClaimHold
import kotlin.math.roundToInt

/**
 * 색상 팔레트의 두 팝업(스와치 그리드·커스텀 색 편집기)이 공유하는 창 골격.
 *
 * # 창 성질
 *
 * 전체 화면 [Dialog] 하나로 구현한다 — `DialogProperties(usePlatformDefaultWidth = false,
 * decorFitsSystemWindows = false, dismissOnClickOutside = false)`(이 파일의 이 한 곳)가 유일한
 * 창 속성 지정점이다. 창 생성 시 한 곳([configurePaletteModalWindow], `DisposableEffect(window)`
 * 안)에서 플랫폼 dim 해제(`FLAG_DIM_BEHIND` 클리어) · 창 전이 0(`windowAnimations`) ·
 * `SOFT_INPUT_ADJUST_NOTHING` · `fitInsetsTypes = 0`(창 frame 이 화면 전체가 되어 상태바
 * 영역도 창 콘텐츠 안에 든다) 네 속성을 `Window` · `LayoutParams` 공개 API 로 1회 건다 — 이
 * 창은 매 재구성마다 걸지 않는다(재구성마다 걸면 창 관리자를 불필요하게 다시 두드린다).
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
 * 창이 실제로 부모 창과 같은 화면 위치에 놓인다는 보장이 없으므로(하위 패널 창 배치는
 * 플랫폼이 결정), 앵커 좌표는 이 컴포저블이 호출된 자리(트리거를 감싸는 부모 `Box`)의 화면
 * 절대 좌표를 크기 0 [Layout] 의 [androidx.compose.ui.layout.LayoutCoordinates.parentLayoutCoordinates]
 * 로 재고, 카드는 팝업 콘텐츠 루트의 화면 좌표를 뺀 차로 배치한다([placePaletteCard]) — 창
 * 원점이 어긋나도 카드가 앵커에 그대로 붙는다. 두 화면 좌표가 모두 산출되기 전에는 카드를
 * 배치하지 않는다(보이지 않는다) — 임의 자리에 한 프레임이라도 뜨지 않게 하기 위해서다.
 *
 * # 입력 차단·닫기 수단
 *
 * 창 콘텐츠 루트는 열리면 자동으로 focus 를 갖는다(텍스트 필드가 아니라 `Esc` 수신용). 카드
 * 안 필드가 focus 를 비우면(예: 색상 코드 필드의 `Done`) 창 안에 focus 를 받을 노드가 없어
 * `Esc` 가 죽으므로, 루트가 자기와 하위를 합친 focus 가 비었음을 관찰해 효과에서 다시
 * 요청한다. 닫기 수단은 X(카드 자체) · 바깥 탭(포인터 하나 · 카드 밖에서 시작 · 슬롭 안에서
 * 뗌 — 루트 `pointerInput` 이 raw 포인터를 관찰만 하고 소비하지 않아 카드 안 제스처와 경쟁하지
 * 않는다) · `Back`(이 창 자신의 `OnBackPressedDispatcher` 가 받는다 — 활동의 디스패처를
 * 거치지 않는다) · `Esc` · 부모(호출부) 생명주기의 `ON_PAUSE` 다. scrim 은 실 터치와 별개로
 * TalkBack 용 의미 동작 `onClick`(라벨 "닫기")도 낸다. 수명이 긴 관찰자(생명주기 관찰자 · 포인터
 * 판정 루프)도 닫힘 요청 콜백을 최신 참조로 부른다 — 호출부가 열린 동안 콜백을 바꿔도 첫
 * 컴포지션의 콜백에 묶이지 않는다. 다섯 수단 각각은 디버그 빌드에서 닫힘 사유 1줄을 남긴다
 * ([logPaletteModalDismiss] — `back` · `escape` · `outside` · `pause` · `scrim-semantics`).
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
 * @param onDismissRequest 위 닫기 수단 전부가 호출하는 닫힘 요청 콜백
 * @param onFocusClaimChanged 컴포지션 수명 동안의 양보 신호
 * @param content 창 안에 뜰 카드 콘텐츠(스와치 그리드 또는 커스텀 색 편집기)
 */
@Composable
internal fun PaletteModalWindow(
    onDismissRequest: () -> Unit,
    onFocusClaimChanged: (Boolean) -> Unit,
    content: @Composable () -> Unit,
) {
    EditableFocusClaimHold(onFocusClaimChanged)

    val currentOnDismissRequest by rememberUpdatedState(onDismissRequest)

    val parentLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(parentLifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                logPaletteModalDismiss("pause")
                currentOnDismissRequest()
            }
        }
        parentLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { parentLifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var anchorScreenRect by remember { mutableStateOf<IntRect?>(null) }
    Layout(
        content = {},
        modifier = Modifier.onGloballyPositioned { coordinates ->
            val parent = coordinates.parentLayoutCoordinates ?: return@onGloballyPositioned
            val topLeft = parent.positionOnScreen()
            if (topLeft.isSpecified) {
                val size = parent.size
                anchorScreenRect = IntRect(
                    left = topLeft.x.roundToInt(),
                    top = topLeft.y.roundToInt(),
                    right = topLeft.x.roundToInt() + size.width,
                    bottom = topLeft.y.roundToInt() + size.height,
                )
            }
        },
    ) { _, _ -> layout(0, 0) {} }

    Dialog(
        onDismissRequest = {
            logPaletteModalDismiss("back")
            currentOnDismissRequest()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false,
        ),
    ) {
        val window = (LocalView.current.parent as DialogWindowProvider).window
        DisposableEffect(window) {
            configurePaletteModalWindow(window)
            onDispose {}
        }

        val density = LocalDensity.current
        val imeBottomPx = WindowInsets.ime.getBottom(density)
        val verticalMarginPx = with(density) { PaletteModalVerticalMarginDp.dp.roundToPx() }

        var contentOriginScreen by remember { mutableStateOf(Offset.Unspecified) }
        var cardWindowRect by remember { mutableStateOf<IntRect?>(null) }
        val focusRequester = remember { FocusRequester() }
        var rootHasFocus by remember { mutableStateOf(false) }

        LaunchedEffect(rootHasFocus) {
            if (!rootHasFocus) focusRequester.requestFocus()
        }

        val anchor = anchorScreenRect
        val anchorInContent: IntRect? = if (anchor != null && contentOriginScreen.isSpecified) {
            val originX = contentOriginScreen.x.roundToInt()
            val originY = contentOriginScreen.y.roundToInt()
            IntRect(
                left = anchor.left - originX,
                top = anchor.top - originY,
                right = anchor.right - originX,
                bottom = anchor.bottom - originY,
            )
        } else {
            null
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { coordinates -> contentOriginScreen = coordinates.positionOnScreen() }
                // 관찰자를 focus 대상(focusable) 앞에 둔다 — 뒤에 두면 루트 자신이 아니라 하위
                // 대상의 focus 만 관찰한다.
                .onFocusChanged { state -> rootHasFocus = state.hasFocus }
                .focusRequester(focusRequester)
                .focusable()
                .onKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                        logPaletteModalDismiss("escape")
                        currentOnDismissRequest()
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
                        var singlePointer = true
                        var released: PointerInputChange? = null
                        while (released == null) {
                            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                            if (event.changes.count { it.pressed } > 1) singlePointer = false
                            val stillDown = event.changes.any { it.id == downId && it.pressed }
                            if (!stillDown) {
                                released = event.changes.firstOrNull { it.id == downId }
                                    ?: event.changes.firstOrNull()
                            }
                        }
                        val upPosition = released?.position ?: downPosition
                        val distance = (upPosition - downPosition).getDistance()
                        val insideCard = cardWindowRect?.contains(downPosition.round()) == true
                        if (singlePointer && !insideCard && distance <= viewConfiguration.touchSlop) {
                            logPaletteModalDismiss("outside")
                            currentOnDismissRequest()
                        }
                    }
                }
                .testTag("paletteModal-root"),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // 창 frame 이 fitInsetsTypes = 0 으로 화면 전체가 되어 상태바 영역도 창
                    // 콘텐츠에 든다 — scrim 만 상태바 인셋 패딩을 둬 그 영역을 비 dim 으로
                    // 남긴다. 루트는 패딩하지 않는다(좌표계가 창 좌표와 같게 유지된다).
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = PaletteModalScrimAlpha))
                    .semantics {
                        onClick(label = "닫기") {
                            logPaletteModalDismiss("scrim-semantics")
                            currentOnDismissRequest()
                            true
                        }
                    }
                    .testTag("paletteModal-scrim"),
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
                            .testTag("paletteModal-card")
                            .onGloballyPositioned { coordinates ->
                                cardWindowRect = IntRect(
                                    offset = coordinates.positionInWindow().round(),
                                    size = coordinates.size,
                                )
                            },
                    ) {
                        Column(modifier = Modifier.padding(vertical = PaletteModalCardVerticalPadding)) {
                            content()
                        }
                    }
                },
            ) { measurables, constraints ->
                val placeable = measurables.single().measure(Constraints())
                layout(constraints.maxWidth, constraints.maxHeight) {
                    val anchorRect = anchorInContent ?: return@layout
                    val cardSize = IntSize(placeable.width, placeable.height)
                    val container = IntSize(
                        width = constraints.maxWidth,
                        height = (constraints.maxHeight - imeBottomPx).coerceAtLeast(0),
                    )
                    val offset = placePaletteCard(
                        anchor = anchorRect,
                        card = cardSize,
                        container = container,
                        bottomMarginPx = verticalMarginPx,
                        imeBottomPx = 0,
                        keyboardGapPx = 0,
                    )
                    placeable.placeRelative(offset.x, offset.y)
                }
            }
        }
    }
}

/**
 * [PaletteModalWindow] 의 창 속성 넷을 공개 `Window` · `LayoutParams` API 로 건다 — 창 생성 시
 * 한 번만 부른다(재구성마다 다시 걸지 않는다).
 *
 * - `FLAG_DIM_BEHIND` 해제 — 플랫폼 dim 을 끈다(scrim 은 이 컴포저블 자신이 그린다).
 * - 창 전이 0(`setWindowAnimations(0)`) — 열림·닫힘에 플랫폼 전이 애니메이션을 쓰지 않는다.
 * - `SOFT_INPUT_ADJUST_NOTHING` — 화면 키보드가 떠도 창을 줄이거나 올리지 않는다(카드 배치는
 *   이 컴포저블이 IME 인셋 값으로 직접 계산한다).
 * - `fitInsetsTypes = 0`(`Window.setAttributes` 로 전달 — `LayoutParams` 제자리 수정은 창
 *   관리자에 닿지 않는다) — 창 frame 을 화면 전체로 넓혀 콘텐츠 측정 크기와 맞춘다.
 */
private fun configurePaletteModalWindow(window: Window) {
    window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
    window.setWindowAnimations(0)
    window.setSoftInputMode(
        WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING or
            WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED
    )
    window.attributes = window.attributes.apply { fitInsetsTypes = 0 }
}

/** 디버그 빌드에서만 [PaletteModalWindow] 의 닫힘 요청 사유 1줄을 남긴다. */
private fun logPaletteModalDismiss(reason: String) {
    if (BuildConfig.DEBUG) {
        Log.d("PaletteModal", "dismiss reason=$reason")
    }
}

/** scrim 알파 — material3 `ScrimTokens` 기본 스크림과 같은 값. */
private const val PaletteModalScrimAlpha = 0.32f

/** 카드 세로 안쪽 여백 — `DropdownMenuVerticalPadding` 과 같은 값. */
private val PaletteModalCardVerticalPadding = 8.dp

/** [placePaletteCard] 세로 여백(dp) — `MenuVerticalMargin` 과 같은 값. px 환산은 호출부(창 자신의 density)가 한다. */
private const val PaletteModalVerticalMarginDp = 48

/**
 * 카드(스와치 그리드·커스텀 색 편집기)를 앵커에 붙여 배치할 오프셋을 구하는 순수 함수.
 *
 * x 는 앵커 시작 정렬 → 끝 정렬 → 컨테이너 안 clamp 사다리, y 는 앵커 아래 → 앵커 위 →
 * 컨테이너 하단 여백 clamp 사다리다(현행 `DropdownMenu` 후보 순서를 가운데 정렬 생략으로
 * 단순화). 채택 조건은 x: `0 ≤ x ∧ x + w ≤ W`, y: `m ≤ y ∧ y + h ≤ H − m` 이며, 두 후보 모두
 * 불성립하면 각 축을 유효 범위로 강제 clamp 한다. `imeBottomPx` · `keyboardGapPx` 는 아직
 * 반영하지 않는다(y 는 `container` 의 세로 크기만으로 정해진다).
 *
 * @param anchor 앵커 사각형(콘텐츠 좌표, px)
 * @param card 카드 크기(px)
 * @param container 배치 가능 영역 크기(px)
 * @param bottomMarginPx 세로 여백(px)
 * @param imeBottomPx 키보드 가림 반영 대상 IME 하단 인셋(px) — 이 함수에서는 쓰지 않는다
 * @param keyboardGapPx IME 윗변과 카드 아랫변 사이 간격(px) — 이 함수에서는 쓰지 않는다
 */
internal fun placePaletteCard(
    anchor: IntRect,
    card: IntSize,
    container: IntSize,
    bottomMarginPx: Int,
    imeBottomPx: Int,
    keyboardGapPx: Int,
): IntOffset {
    val w = card.width
    val h = card.height
    val containerWidth = container.width
    val containerHeight = container.height
    val m = bottomMarginPx

    val xStartRange = 0..(containerWidth - w)
    val xStart = anchor.left
    val xEnd = anchor.right - w
    val x = when {
        xStart in xStartRange -> xStart
        xEnd in xStartRange -> xEnd
        else -> (containerWidth - w).coerceAtLeast(0)
    }

    val yRange = m..(containerHeight - m - h)
    val yBelow = anchor.bottom
    val yAbove = anchor.top - h
    val y = when {
        yBelow in yRange -> yBelow
        yAbove in yRange -> yAbove
        else -> (containerHeight - m - h).coerceAtLeast(0)
    }

    return IntOffset(x, y)
}
