package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.presentation.compose.util.EditableFocusClaimState
import com.starpiece.docunote.presentation.compose.util.ImeInputCoordinator
import com.starpiece.docunote.presentation.logging.AndroidLogger
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * IME 세션 활성 축의 상태기계(editor Spec §18.8 · UI 조립 Spec §13.3) — 트리거별 전이 규칙의 단일 소재.
 *
 * 세션 활성은 invisible 문서 입력 필드의 readOnly 를 켜고 끈다(ADR-0105) — focus 결선과는 독립된 축이다. 쓰기 경로는
 * [activate] · [deactivate] 둘뿐이며 둘 다 멱등이라 가드 없이 불러도 안전하고, 로그는 실제 전이 때만 찍힌다.
 * 비텍스트 트리거(element 놓음 · 획 놓음 · 지우개 놓음 · 소프트 키보드 하강 · 편집형 양보 · 앱 이탈)와 수식 편집 패널 재개
 * 조건(활동 창 focus)의 관측은 [ImeSessionEffects] 가 Compose 사실을 이 클래스의 `on…` 메서드로 전하고, 패널 닫힘 신호는
 * 화면이 [onFormulaPanelClosed] 로 전한다. 화면 진입 · 재생성마다 비활성으로 시작한다(저장하지 않는다).
 *
 * @param finalizeComposing 열린 조합을 text 보존 commit 한다(조합 중 커서 · 선택 변화로 버퍼와 모델이 어긋나지 않게).
 * @param collapseSelection 활성 텍스트 선택을 접는다.
 * @param initialStrokeReleases 첫 구성의 획 놓음 횟수 — 기준점이라 발화하지 않는다.
 * @param initialEraserReleases 첫 구성의 지우개 놓음 횟수 — 기준점이라 발화하지 않는다.
 */
internal class ImeSessionController(
    private val finalizeComposing: () -> Unit,
    private val collapseSelection: () -> Unit,
    initialStrokeReleases: Long,
    initialEraserReleases: Long,
) {
    /** 세션 활성 여부 — 문서 입력 필드의 readOnly 와 캔버스의 caret · 재개 tap 판정이 읽는다. */
    var active: Boolean by mutableStateOf(false)
        private set

    /**
     * 수식 편집 패널 닫힘 뒤 세션 재개 대기 — 재개를 요청한 닫힘 신호([onFormulaPanelClosed])가 세우고, 재개 · 일시정지 ·
     * 어느 트리거의 활성 · 재개를 요청하지 않은 닫힘 신호가 내린다(ADR-0291).
     */
    var formulaPanelResumePending: Boolean by mutableStateOf(false)
        private set

    private var lastStrokeReleases = initialStrokeReleases
    private var lastEraserReleases = initialEraserReleases

    /** 마지막으로 관측한 활동 창 소프트 키보드 가시성(imeAnimationTarget bottom > 0) — 첫 관측 전 false. */
    private var lastImeVisible = false

    /** 마지막으로 관측한 활동 창 focus — 첫 관측 전 false. */
    private var lastWindowFocused = false

    /** 마지막으로 처분한 편집형 양보 카운터([onEditableFocusClaims]) — 첫 관측 전 0. */
    private var lastHandledClaims = 0

    /**
     * 세션을 켠다(tap · long-press · 수식 편집 패널의 앱 안 닫힘 — 열 때 켜져 있었을 때). 어느 트리거든 남은 패널 재개 대기를
     * 내린다 — 사용자가 직접 켠 세션 뒤의 키보드 하강이 재개를 부르지 않게 한다.
     */
    fun activate(trigger: ImeSessionTrigger) {
        formulaPanelResumePending = false
        if (!active) {
            active = true
            if (BuildConfig.DEBUG) {
                AndroidLogger.debug(EDITOR_SCREEN_LOG_TAG, "imeSession transition=Inactive→Active trigger=$trigger")
            }
        }
    }

    /**
     * 세션을 끈다 — 조합 강제 commit → 선택 접기(비활성 ∧ 양보 0 ⇒ collapsed 불변식) → 상태 쓰기 순서를 지킨다. 선택 접기는
     * [ImeSessionTrigger.EDITABLE_FIELD_CLAIM] 에서 생략한다 — 양보 중 선택은 서식 표면의 적용 대상으로 남고 양보 해제
     * 관측([onEditableFocusClaims])이 접는다(editor Spec §18.9).
     */
    fun deactivate(trigger: ImeSessionTrigger) {
        finalizeComposing()
        if (trigger != ImeSessionTrigger.EDITABLE_FIELD_CLAIM) collapseSelection()
        if (active) {
            active = false
            if (BuildConfig.DEBUG) {
                AndroidLogger.debug(EDITOR_SCREEN_LOG_TAG, "imeSession transition=Active→Inactive trigger=$trigger")
            }
        }
    }

    /**
     * element 놓음 — 선택된 element 가 있고 조작 중이 아니면(첫 선택 tap 이나 조작 놓음) 끈다. ElementGrab · ElementTap 은
     * 같은 동기 패스에서 선택과 조작을 완주하므로 (선택됨, 조작 아님) 으로 안정되는 프레임이 곧 놓음이다.
     */
    fun onElementSelection(elementSelected: Boolean, transformActive: Boolean) {
        if (elementSelected && !transformActive) deactivate(ImeSessionTrigger.ELEMENT_RELEASE)
    }

    /** 획 놓음 — 놓음 횟수가 직전 관찰값보다 늘면 끈다(같은 값 · 감소는 무반응). */
    fun onStrokeReleases(count: Long) {
        if (count > lastStrokeReleases) deactivate(ImeSessionTrigger.STROKE_RELEASE)
        lastStrokeReleases = count
    }

    /** 지우개 놓음 — 놓음 횟수가 직전 관찰값보다 늘면 끈다(같은 값 · 감소는 무반응). */
    fun onEraserReleases(count: Long) {
        if (count > lastEraserReleases) deactivate(ImeSessionTrigger.ERASER_RELEASE)
        lastEraserReleases = count
    }

    /**
     * 소프트 키보드 가시성 관측 — 하강 시작 에지에서 활성 세션이면 즉시 끈다. 양보가 걸린 동안의 하강은 선택을 보존하는
     * 트리거를 고른다([keyboardDismissEdgePreservesSelection]). 하강 처리 뒤 가시성을 기록하고 패널 재개를 판정한다 — 패널
     * 창 제거가 일으키는 키보드 숨김의 하강은 언제나 재개보다 먼저 이 호출에서 처리된다.
     *
     * @return 이 호출에서 패널 재개로 세션을 켰으면 true — 호출 자리가 키보드 표출 · 입력 버퍼 초기화를 한다
     */
    fun onImeVisibility(visible: Boolean, editableFocusClaims: Int): Boolean {
        if (!visible && active) {
            deactivate(
                if (keyboardDismissEdgePreservesSelection(editableFocusClaims)) {
                    ImeSessionTrigger.EDITABLE_FIELD_CLAIM
                } else {
                    ImeSessionTrigger.KEYBOARD_DISMISSED
                }
            )
        }
        lastImeVisible = visible
        return resumeFormulaPanelIfReady(editableFocusClaims)
    }

    /**
     * 편집형 양보 카운터 관측 — 양보가 걸리고 세션이 활성이면 선택을 접지 않고 끈다. 양보가 모두 풀리고 세션이 비활성이면
     * 선택을 접는다(레벨형 술어 — 첫 구성에서 불려도 이미 collapsed 라 dispatch 없음). 그 처분 뒤 패널 재개를 판정한다 —
     * 양보 해제의 선택 접기가 세션 비활성 상태에서 먼저 끝난다(ADR-0291).
     *
     * @return 이 호출에서 패널 재개로 세션을 켰으면 true
     */
    fun onEditableFocusClaims(claims: Int): Boolean {
        if (claims > 0 && active) {
            deactivate(ImeSessionTrigger.EDITABLE_FIELD_CLAIM)
        } else if (claims == 0 && !active) {
            collapseSelection()
        }
        lastHandledClaims = claims
        return resumeFormulaPanelIfReady(claims)
    }

    /**
     * 활동 창 focus 관측 — 기록 뒤 패널 재개를 판정한다(패널 창이 사라진 뒤 활동 창이 focus 를 되찾기 전에는 켜지 않는다).
     *
     * @return 이 호출에서 패널 재개로 세션을 켰으면 true
     */
    fun onWindowFocus(focused: Boolean, editableFocusClaims: Int): Boolean {
        lastWindowFocused = focused
        return resumeFormulaPanelIfReady(editableFocusClaims)
    }

    /**
     * 수식 편집 패널 닫힘 신호 — 재개 요청이면 대기를 세우고, 아니면(열 때 세션 비활성 · 일시정지 닫힘) 남은 대기를 내린다.
     * 대기를 세우기만 하고 켜지는 않는다 — 켜는 것은 양보 · 키보드 가시성 · 활동 창 focus 관측이다.
     */
    fun onFormulaPanelClosed(resumeImeSession: Boolean) {
        formulaPanelResumePending = resumeImeSession
    }

    /** 앱 이탈(ON_PAUSE) — 활성 세션이면 끈다. 복귀 시 복원하지 않는다 — 패널 재개 대기도 세션 상태와 무관하게 내린다. */
    fun onAppPause() {
        formulaPanelResumePending = false
        if (active) deactivate(ImeSessionTrigger.APP_PAUSE)
    }

    /**
     * 패널 재개 판정 — 양보는 지금 값과 마지막으로 처분한 값이 둘 다 0 이어야 한다. 패널 창 제거로 카운터가 0 이 된 뒤 양보
     * 관측 효과가 돌기 전에 활동 창 focus · 키보드 관측이 먼저 와도, 양보 해제의 선택 접기보다 앞서 켜지 않는다(ADR-0291).
     */
    private fun resumeFormulaPanelIfReady(editableFocusClaims: Int): Boolean {
        val claims = maxOf(editableFocusClaims, lastHandledClaims)
        if (!shouldResumeImeAfterFormulaPanel(formulaPanelResumePending, claims, lastWindowFocused, lastImeVisible)) {
            return false
        }
        activate(ImeSessionTrigger.FORMULA_PANEL_CLOSED)
        return true
    }
}

/**
 * IME 결선 효과 열 — 조합 확정 · focus 획득과 재획득 · 세션 활성 focus 요청 · 비텍스트 트리거 관측을 이 순서로 선언한다.
 * 효과 순서가 같은 프레임의 전이 순서를 정하므로 바꾸지 않는다. 화면은 이 함수를 루트 본문의 한 자리에서 부른다.
 *
 * 관측 효과의 키는 값 인자로 받는다 — 화면 루트가 읽어 넘기므로 구독 범위가 루트에 머문다. 소프트 키보드 하강은 인셋 값을
 * composition 에서 읽지 않고 snapshotFlow 안에서 읽어 인셋 프레임마다 재구성을 만들지 않는다.
 *
 * @param controller 세션 상태기계.
 * @param sessionActive 세션 활성(루트가 [ImeSessionController.active] 를 읽은 값) — focus 요청 효과의 키.
 * @param imeCoordinator 조합 버퍼 소유자 — composition 이탈 시 열린 조합을 종결한다.
 * @param imeHasFocus 문서 입력 필드의 focus 보유 여부.
 * @param imeFocusRequester 문서 입력 필드 전용 focus 요청자(IME 기본 focus 소유자).
 * @param editableFocusClaimState 편집형 양보 카운터 — 키보드 하강 수집 본문이 수집 시점에 읽는다.
 * @param editableFocusClaims 편집형 양보 카운터 값(루트가 읽은 값) — 재획득 · 양보 관측 효과의 키.
 * @param elementSelected 도형 · 이미지 중 선택된 것이 있는가.
 * @param anyElementTransformActive 도형 · 이미지 조작 중인가.
 * @param strokeReleases 획 놓음 횟수.
 * @param eraserReleases 지우개 놓음 횟수.
 * @param density 인셋 px 판독용 density.
 * @param onFormulaPanelResumed 수식 편집 패널 닫힘 뒤 세션을 다시 켠 직후 — 키보드 표출 요청 · 입력 버퍼 초기화(tap 활성과 같은 둘).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ImeSessionEffects(
    controller: ImeSessionController,
    sessionActive: Boolean,
    imeCoordinator: ImeInputCoordinator,
    imeHasFocus: Boolean,
    imeFocusRequester: FocusRequester,
    editableFocusClaimState: EditableFocusClaimState,
    editableFocusClaims: Int,
    elementSelected: Boolean,
    anyElementTransformActive: Boolean,
    strokeReleases: Long,
    eraserReleases: Long,
    density: Density,
    onFormulaPanelResumed: () -> Unit,
) {
    val currentOnFormulaPanelResumed by rememberUpdatedState(onFormulaPanelResumed)

    // composition 이탈 시 열린 composing Undo group 종결 — 판정·종결은 ImeInputCoordinator 가 소유.
    ComposingFinalizeOnDisposeEffect(imeCoordinator)

    // first composition focus — IME 필드가 기본 focus 소유자가 된다.
    LaunchedEffect(Unit) {
        imeFocusRequester.requestFocus()
    }

    // 자동 재획득(reclaim) — 판정은 [ImeFocusReclaimEffect] 내부의 [shouldReclaimImeFocus] 가 단독 소유한다.
    ImeFocusReclaimEffect(
        imeHasFocus = imeHasFocus,
        editableFocusClaims = editableFocusClaims,
        imeFocusRequester = imeFocusRequester,
    )

    // 세션 활성 전이 → IME 기본 focus 소유자 focus 요청(editor Spec §18.3) — 활성이 composition 에 반영된 뒤 실행되어야
    //   문서 BasicTextField 의 focus 콜백이 writeable(readOnly=false) 람다를 본다. 편집형 필드가 focus 를 쥔 채 전이하면 그
    //   필드의 입력 세션 종료와 문서 입력 세션 시작이 한 프레임 배치로 접혀 하강이 없다. 트리거(tap · long-press)를 가리지 않는다.
    LaunchedEffect(sessionActive) {
        if (sessionActive) {
            imeFocusRequester.requestFocus()
        }
    }

    // 비텍스트 트리거 관측 — element 놓음 · 획 놓음 · 지우개 놓음은 놓음 시점 관측이 필요하고, 키보드 하강 · 양보 · 앱 이탈은
    //   인셋 · 카운터 · 생명주기라는 외부 신호원을 구독해야 해서 효과로 둔다. 도형 도구 · 페이지 밖 tap 은 콜백에서 즉시 처리한다.
    LaunchedEffect(elementSelected, anyElementTransformActive) {
        controller.onElementSelection(elementSelected, anyElementTransformActive)
    }
    LaunchedEffect(strokeReleases) {
        controller.onStrokeReleases(strokeReleases)
    }
    LaunchedEffect(eraserReleases) {
        controller.onEraserReleases(eraserReleases)
    }

    // 소프트 키보드 하강 시작 에지(editor Spec §18.8) — 채널은 `imeAnimationTarget`(하강 **시작** 에지 — `isImeVisible` 의
    //   애니메이션 종료 대비 지연이 없다). HW 키보드만 연결돼 소프트 키보드 전이가 없으면 에지 자체가 없다.
    val imeAnimationTargetInsets = WindowInsets.imeAnimationTarget
    LaunchedEffect(Unit) {
        snapshotFlow { imeAnimationTargetInsets.getBottom(density) > 0 }
            .distinctUntilChanged()
            .collect { visible ->
                if (controller.onImeVisibility(visible, editableFocusClaimState.claims)) currentOnFormulaPanelResumed()
            }
    }

    // 편집형 양보(claim) 획득 · 해제 — 여백 · 용지 mm 필드, HOME 탭 줄 간격 칸과 두 모달 창(색상 팔레트 · 수식 편집 패널)이 같은
    // 카운터에 합류한다.
    LaunchedEffect(editableFocusClaims) {
        if (controller.onEditableFocusClaims(editableFocusClaims)) currentOnFormulaPanelResumed()
    }

    // 활동 창 focus — 수식 편집 패널 창이 사라진 뒤 활동 창이 focus 를 되찾는 순간이 패널 재개의 조건 하나다(ADR-0291). 인셋과
    //   같이 snapshotFlow 안에서 읽어 재구성을 만들지 않는다.
    val windowInfo = LocalWindowInfo.current
    LaunchedEffect(Unit) {
        snapshotFlow { windowInfo.isWindowFocused }
            .collect { focused ->
                if (controller.onWindowFocus(focused, editableFocusClaimState.claims)) currentOnFormulaPanelResumed()
            }
    }

    // 앱 이탈(editor Spec §18.8) — SAF · 홈 · 화면 off 등으로 ON_PAUSE 에 도달하면 끈다.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) controller.onAppPause()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}

/**
 * IME 세션 전이 로그 앵커(editor Spec §18.8) — [ImeSessionController.activate] /
 * [ImeSessionController.deactivate] 가 실제 전이 시에만 찍는 DEBUG 로그의 trigger 라벨이자, 비활성화의 선택 접기
 * 분기 입력이다. 진입은 초기값이 이미 비활성이라 전이가
 * 없으므로 `ENTRY` 값을 두지 않는다. `EDITABLE_FIELD_CLAIM` 은 선택을 접지 않는 유일한
 * 트리거다 — 그 선택은 claim 해제 관측이 대신 접는다. 소프트 키보드 하강 시작 에지도
 * [keyboardDismissEdgePreservesSelection] 이 양보(claim)가 걸려 있다고 판정하면 이 트리거를
 * 골라 선택을 보존한다(하강 자체는 claim 유무와 무관하게 언제나 세션을 끝낸다).
 */
internal enum class ImeSessionTrigger {
    TAP,
    LONG_PRESS,
    FORMULA_PANEL_CLOSED,
    SHAPE_TOOL,
    LASSO_TOOL,
    STROKE_RELEASE,
    ERASER_RELEASE,
    ELEMENT_RELEASE,
    TAP_OUTSIDE_PAGE,
    KEYBOARD_DISMISSED,
    APP_PAUSE,
    EDITABLE_FIELD_CLAIM,
}

/**
 * 수식 편집 패널이 닫힌 뒤 문서 입력 세션을 지금 다시 켤 것인가 — 재개 대기 중이고, 양보(claim)가 0 으로 돌아왔고, 활동 창이
 * focus 를 되찾았고, 활동 창의 소프트 키보드가 내려가 있을 때만 참.
 *
 * - 양보 0: 패널 창은 컴포지션에 있는 동안 양보 1 을 쥔다. 양보 0 복귀를 관측한 뒤에 켜야 편집형 claim 해제의 선택 접기(editor
 *   Spec §24.5)가 세션 비활성 상태에서 먼저 끝난다(ADR-0291).
 * - 키보드 내려감: 패널 창이 사라지면 시스템이 패널 소스 칸의 키보드를 숨기고, 활동 창은 그 하강을 수십 ms 뒤에 관측한다. 그 전에
 *   켜면 하강 에지가 방금 켠 세션을 끈다. 하드웨어 키보드만이면 키보드가 처음부터 내려가 있다.
 * - 활동 창 focus: focus 를 되찾기 전의 키보드 표출 요청은 시스템이 받지 않는다.
 *
 * @param pendingResume 패널 닫힘 신호가 재개를 요청했고 아직 켜지 않았다
 * @param editableFocusClaims 편집형 양보 카운터
 * @param windowFocused 활동 창 focus
 * @param imeVisible 활동 창 소프트 키보드 가시성(imeAnimationTarget bottom > 0)
 */
internal fun shouldResumeImeAfterFormulaPanel(
    pendingResume: Boolean,
    editableFocusClaims: Int,
    windowFocused: Boolean,
    imeVisible: Boolean,
): Boolean = pendingResume && editableFocusClaims == 0 && windowFocused && !imeVisible

/**
 * IME 기본 focus 소유자(invisible BasicTextField)가 focus 를 재획득(reclaim)해야 하는가.
 *
 * 편집형 필드(양보 claim 보유자)가 focus 를 쥐고 있는 동안은 재요청을 억제한다 —
 * `editableFocusClaims == 0` 이 아니면 편집형 보유자가 있다는 뜻이므로 재요청하지 않는다.
 * 앵커는 focus 를 얻지 않는다(editor Spec §18.9); IconButton·Tab traversal 등 그 밖의
 * 비편집 위젯은 claim 을 걸지 않으므로 즉시 회수된다(억제는 편집형 claim 보유 구간에 한정된다).
 *
 * @param imeHasFocus IME 기본 focus 소유자의 현재 focus 보유 여부.
 * @param editableFocusClaims 편집형 필드의 양보 claim 카운터. 0 이 아니면 재요청을 억제한다.
 */
internal fun shouldReclaimImeFocus(imeHasFocus: Boolean, editableFocusClaims: Int): Boolean =
    !imeHasFocus && editableFocusClaims == 0

/**
 * 키를 편집형 보유자(양보 claim 을 쥔 필드)에게 통과시켜야 하는가.
 *
 * IME 기본 focus 소유자가 focus 를 쥐면 claim 잔존과 무관하게 false 다 — claim 이 stale 로
 * 남은 채 IME 필드가 focus 를 되찾은 조합에서 전 키가 invisible BasicTextField 의
 * InputConnection·내장 KeyMapping 으로 새는 것을 방지한다.
 *
 * @param editableFocusClaims 편집형 필드의 양보 claim 카운터.
 * @param imeHasFocus IME 기본 focus 소유자의 현재 focus 보유 여부.
 */
internal fun isEditableFieldFocused(editableFocusClaims: Int, imeHasFocus: Boolean): Boolean =
    editableFocusClaims > 0 && !imeHasFocus

/**
 * IME 기본 focus 소유자(invisible BasicTextField)의 조건부 재획득(reclaim) 결선.
 *
 * 판정은 [shouldReclaimImeFocus] 가 단독 소유한다 — 본 결선은 원시 입력만 받아 위임하므로
 * 하네스가 판정식을 대신 공급할 수 없다. 합성된 단일 상태([shouldReclaim])로
 * [LaunchedEffect] 를 재기동해, 두 원천 상태([imeHasFocus]·[editableFocusClaims])가 같은
 * 프레임 안에서 함께 바뀌어도 과도 상태에 발화하는 race 를 구조적으로 배제한다.
 *
 * @param imeHasFocus IME 기본 focus 소유자의 현재 focus 보유 여부.
 * @param editableFocusClaims 편집형 필드의 양보 claim 카운터.
 * @param imeFocusRequester IME 기본 focus 소유자 전용 [FocusRequester].
 */
@Composable
internal fun ImeFocusReclaimEffect(
    imeHasFocus: Boolean,
    editableFocusClaims: Int,
    imeFocusRequester: FocusRequester,
) {
    val shouldReclaim = shouldReclaimImeFocus(imeHasFocus, editableFocusClaims)
    LaunchedEffect(shouldReclaim) {
        if (shouldReclaim) imeFocusRequester.requestFocus()
    }
}

/**
 * IME composing 중 composition 이탈 시 열린 Undo group 을 종결하는 결선.
 *
 * composition 이탈(popBackStack · 매니페스트 `configChanges` 미선언 구성 변경으로 인한 Activity
 * 재생성)은 Compose IME 세션을 닫지만 [ImeInputCoordinator] 에는 마지막 composition 상태가 남고,
 * 생존한 ViewModel 의 Undo group 은 열린 채 잔존해 이후 편집이 undo 항목 없이 흡수된다. 본 결선은
 * dispose 시 [ImeInputCoordinator.finalizeComposingIfActive] 만 호출한다 — composition 이 없으면
 * no-op 이고, 있으면 text 를 보존한 채 composition 을 닫아 `notifyComposing(false)` 를 발화시킨다.
 * dispatch·buffer reset 은 하지 않는다(dispose 시 추가 mutation 0).
 *
 * key 는 [imeCoordinator] 다 — 인스턴스가 교체되면 구 인스턴스를 먼저 종결한다.
 */
@Composable
internal fun ComposingFinalizeOnDisposeEffect(imeCoordinator: ImeInputCoordinator) {
    DisposableEffect(imeCoordinator) {
        onDispose { imeCoordinator.finalizeComposingIfActive() }
    }
}

/**
 * 소프트 키보드 하강 시작 에지가 선택을 접지 않아야 하는지 판정한다(editor Spec §18.8) —
 * 양보(claim)가 하나 이상 걸려 있는 동안(편집 화면 양보 카운터 `editableFocusClaimState.claims`
 * 가 1 이상)의 하강은 세션은 끝내되 선택은 보존해야 한다(그 뒤 claim 해제 관측이 그 선택을
 * 대신 접는다). [ImeSessionController.onImeVisibility] 가 이 판정으로 [ImeSessionTrigger.EDITABLE_FIELD_CLAIM] /
 * [ImeSessionTrigger.KEYBOARD_DISMISSED] 중 고른다.
 */
internal fun keyboardDismissEdgePreservesSelection(editableFocusClaims: Int): Boolean =
    editableFocusClaims > 0
