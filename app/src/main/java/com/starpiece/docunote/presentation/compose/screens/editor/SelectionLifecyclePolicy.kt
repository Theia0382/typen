package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.application.viewmodel.element.ContextMenuRequest
import com.starpiece.docunote.application.viewmodel.text.TextContextMenuRequest
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.input.ModeSelectionGuard
import com.starpiece.docunote.presentation.input.ShapeToolRelease
import com.starpiece.docunote.presentation.logging.AndroidLogger

/**
 * 텍스트 선택 · element 선택의 상호 배제와 접기 시점 — UI 조립 Spec §12.4 표 가운데 화면 효과 · 툴바 탭 행의 단일 소재
 * (back 행은 텍스트 메뉴 명령, 앱 전환 행은 편집 진입 호스트 소관).
 *
 * 선택 접기([collapseTextSelection])와 element 선택 해제([deselectElements])는 각각 이미 접혔거나 선택이 없으면 무동작이라
 * 몇 번을 불러도 안전하다. 효과의 키 관측은 [SelectionLifecycleEffects] 와 화면의 도형 완결 효과가 이 클래스로 전한다.
 *
 * @param collapseTextSelection 활성 텍스트 선택을 접는다(메뉴 dismiss 포함).
 * @param deselectElements 도형 · 이미지 선택을 해제한다(editor dispatch 를 내지 않는다).
 * @param clearLassoSelection 올가미 묶음 선택 · 메뉴를 지운다(editor dispatch 를 내지 않는다).
 * @param switchToTextInput 입력 모드를 텍스트 입력으로 돌린다.
 * @param diagnostics DEBUG 로그의 "inputMode=… collapsedBefore=…" 문면 공급.
 * @param initialCompletedDrawings 첫 구성의 도형 그리기 완결 횟수 — 기준점이라 발화하지 않는다.
 */
internal class SelectionLifecyclePolicy(
    private val collapseTextSelection: () -> Unit,
    private val deselectElements: () -> Unit,
    private val clearLassoSelection: () -> Unit,
    private val switchToTextInput: () -> Unit,
    private val diagnostics: () -> String,
    initialCompletedDrawings: Long,
) {
    private var lastCompletedDrawings = initialCompletedDrawings

    /** 직전에 관측한 입력 모드 — 올가미 모드를 떠나는 전이를 가른다(첫 관측 전에는 null). */
    private var lastInputMode: InputMode? = null

    /**
     * 도형 그리기 완결 — 완결 횟수가 늘었고 도형 도구가 무장 중이면 텍스트 입력으로 돌린다([ShapeToolRelease.shouldRelease]).
     * 완결 시점에 이미 다른 모드로 빠져나갔으면 모드를 덮어쓰지 않는다. 텍스트 입력으로 돌아와도 [onInputMode] 의
     * [ModeSelectionGuard] 는 element 선택을 풀지 않으므로 방금 그린 도형 선택이 남는다.
     */
    fun onCompletedDrawings(count: Long, mode: InputMode) {
        if (ShapeToolRelease.shouldRelease(lastCompletedDrawings, count, mode)) switchToTextInput()
        lastCompletedDrawings = count
    }

    /** element 선택 성립 — 도형 · 이미지 id 중 하나라도 있으면 남은 텍스트 선택 · 메뉴를 접는다. */
    fun onElementSelection(selectedShapeId: ElementId?, selectedImageId: ElementId?) {
        if (selectedShapeId != null || selectedImageId != null) {
            log("elementSelect")
            collapseTextSelection()
        }
    }

    /** 비-collapsed 텍스트 선택 성립 — element 선택을 대칭 해제한다(불변식 벨트, ADR-0115). */
    fun onTextSelectionCollapsed(collapsed: Boolean) {
        if (!collapsed) {
            log("textSelect")
            deselectElements()
        }
    }

    /** element 컨텍스트 메뉴 신호 성립 — 이미 선택된 element 의 메뉴만 새로 열린 경로의 텍스트 선택 · 메뉴를 접는다. */
    fun onContextMenus(elementMenuOpen: Boolean) {
        if (elementMenuOpen) {
            log("elementMenu")
            collapseTextSelection()
        }
    }

    /**
     * 입력 모드 전환 — [ModeSelectionGuard] 가 그 모드 진입 때 element 선택을 풀어야 한다고 판정하면 풀고(조작할 수 없는
     * 선택이 핸들만 남는 누수 차단), 방향과 무관하게 텍스트 선택을 접는다. 올가미 모드를 떠나면(다른 모드로) 그 모드에서
     * 만든 선택 — 묶음 선택과 올가미가 넘긴 단일 선택 — 을 함께 푼다(올가미 모드의 선택은 그 모드 안에서만 산다).
     */
    fun onInputMode(mode: InputMode) {
        if (lastInputMode is InputMode.Lasso && mode !is InputMode.Lasso) {
            clearLassoSelection()
            deselectElements()
        }
        lastInputMode = mode
        if (ModeSelectionGuard.shouldDeselectOnEnter(mode)) deselectElements()
        log("inputMode")
        collapseTextSelection()
    }

    /**
     * 이미지 배치 모드 진입(false → true) — element 선택을 풀고 텍스트 선택을 접으며, 텍스트 입력이 아니면 되돌린다. 배치
     * 모드가 끝날 때는 아무것도 하지 않는다(확정이 막 선택한 새 이미지를 지우지 않는다).
     */
    fun onPlacementActive(active: Boolean, currentMode: InputMode) {
        if (active) {
            deselectElements()
            collapseTextSelection()
            if (currentMode !is InputMode.TextInput) switchToTextInput()
        }
    }

    /** 툴바 탭 전환 — 텍스트 선택을 접는다. */
    fun onToolbarTabSelected() {
        log("tab")
        collapseTextSelection()
    }

    private fun log(trigger: String) = logSelectionLifecycleTrigger(trigger, diagnostics)
}

/**
 * 선택 수명 트리거의 DEBUG 로그 — 문면 `selLifecycle trigger=<트리거> <진단>` 의 단일 소재다. 선택 수명 정책과 명령 허브(메뉴 닫기 ·
 * back)가 함께 쓰며, 실기기 검증이 이 접두를 로그 앵커로 센다.
 *
 * @param trigger 트리거 이름(tab · back · inputMode · elementSelect · textSelect · elementMenu · dismiss 등).
 * @param diagnostics "inputMode=… collapsedBefore=…" 진단 문면 공급 — DEBUG 빌드에서만 부른다.
 */
internal fun logSelectionLifecycleTrigger(trigger: String, diagnostics: () -> String) {
    if (BuildConfig.DEBUG) {
        AndroidLogger.debug(EDITOR_SCREEN_LOG_TAG, "selLifecycle trigger=$trigger ${diagnostics()}")
    }
}

/**
 * 선택 수명 효과 열 — element 선택 · 텍스트 선택 · 컨텍스트 메뉴 · 입력 모드 · 이미지 배치 모드의 관측을 이 순서로 선언한다.
 * 효과 순서가 같은 프레임의 접기 순서를 정하므로 바꾸지 않는다. 화면은 루트 본문의 한 자리에서 부르고 키는 루트가 읽은 값으로
 * 넘긴다 — 하위 composable 로 옮기면 그 뒤에 선언된 루트 효과(IME 세션)보다 늦게 실행돼 "선택 접기 → 조합 확정" 순서가
 * 뒤집힌다.
 *
 * @param policy 선택 수명 정책.
 * @param selectedShapeId 선택 도형 id.
 * @param selectedImageId 선택 이미지 id.
 * @param selectionCollapsed 텍스트 선택이 접혀 있는가 — 루트가 선택 범위를 읽는 선택 수명 쪽 유일한 자리.
 * @param elementMenuRequest 선택 element 컨텍스트 메뉴 신호.
 * @param textMenuRequest 텍스트 컨텍스트 메뉴 신호 — 메뉴 효과의 키에만 쓴다(판정은 element 메뉴 신호만).
 * @param inputMode 입력 모드.
 * @param placementActive 이미지 배치 모드인가.
 * @param onInputModeApplied 정책이 입력 모드 전환을 반영한 직후(같은 효과 안) — 모드를 바꾸며 미뤄 둔 선택(붙여넣기 결과)을 이
 *   시점에 적용하면 정책의 모드 진입 처분에 풀리지 않는다.
 */
@Composable
internal fun SelectionLifecycleEffects(
    policy: SelectionLifecyclePolicy,
    selectedShapeId: ElementId?,
    selectedImageId: ElementId?,
    selectionCollapsed: Boolean,
    elementMenuRequest: ContextMenuRequest?,
    textMenuRequest: TextContextMenuRequest?,
    inputMode: InputMode,
    placementActive: Boolean,
    onInputModeApplied: (InputMode) -> Unit = {},
) {
    // ============================================================================
    // element 선택 전이 시 텍스트 selection·메뉴 소거.
    //
    // `ElementTap` 은 텍스트 selection 을 건드리지 않으므로, element 선택이 성립하는 순간
    // (selectedShapeId / selectedImageId 가 non-null 로 전이) 이전 텍스트 selection·메뉴가
    // 잔존할 수 있다. 두 id 를 함께 effect key 로 삼아 어느 쪽이 성립해도 감지한다.
    // [EditorViewModel.collapseSelectionIfActive] 가 메뉴 dismiss + 조건부 collapse dispatch
    // 를 담당하므로(이미 collapsed 면 dispatch 0), 첫 composition(둘 다 null)에서는 호출 자체가
    // no-op 수준(메뉴 dismiss 는 멱등, dispatch 는 조건부로 걸러진다).
    // ============================================================================
    LaunchedEffect(selectedShapeId, selectedImageId) {
        policy.onElementSelection(selectedShapeId, selectedImageId)
    }

    // ============================================================================
    // 비-collapsed 텍스트 selection 성립 시 element 선택 대칭 해제(불변식 벨트, ADR-0115) —
    //   바로 위 effect(element 선택 전이 시 텍스트 selection·메뉴 소거)의 반대 방향 거울이다.
    //   `elementControllers.deselectAll()` 은 editor dispatch 를 내지 않으므로 왕복 루프가
    //   없다: 이 effect 는 `selection.isCollapsed` 변화에만 반응하고, 위 effect 는
    //   `selectedShapeId`/`selectedImageId` 변화에만 반응한다 — 서로 다른 key 를 관찰하는 두
    //   effect 가 상대의 write 를 되먹임하지 않는다.
    //
    //   비활성 세션 아래에서는 도달 경로가 사실상 없다 — 비활성 IME 세션은 Shift+방향키·
    //   Ctrl+A 를 삼키고(resolveInactiveSessionKeyDisposition), element 선택 중 본문
    //   long-press 는 ElementDeselect 로 element 선택을 먼저 끄고서야 텍스트 선택이 선다.
    //   그래도 세션이 활성인 동안 element 를 다시 선택할 수 있는 한(예: element 선택 중 활성
    //   세션에서의 키보드 선택 확장 경로) 이 effect 가 불변식을 지킨다 — 벨트 자체는 단위
    //   테스트로만 검증한다.
    // ============================================================================
    LaunchedEffect(selectionCollapsed) {
        policy.onTextSelectionCollapsed(selectionCollapsed)
    }

    // ============================================================================
    // element 메뉴 신호 성립 시 텍스트 selection·메뉴 소거.
    //
    // element 선택 전이 소거 effect 는 `selectedShapeId`/`selectedImageId` 를 key 로 하므로,
    // element 가 **이미** 선택된 상태에서 element 컨텍스트 메뉴만 새로 여는 경로(선택 id
    // 불변)에서는 발화하지 않는다 —
    // 이 effect 가 [elementMenuRequest] 를 key 에 넣어 그 경로를 담당한다.
    // element 메뉴가 **먼저** 표출된 뒤 본문(page 안·element 밖)을 long-press 하는 역순은 이
    // effect 의 처분 대상이 아니다 — 제스처 엔진이 `ElementDeselect`·`TextLongPress` 를 그
    // 순서로 산출하고 해제가 element 메뉴 신호를 함께 지우므로, 텍스트 신호가 서는
    // 프레임에는 [elementMenuRequest] 가 이미 null 이라 두 신호가 함께 서는 프레임 자체가
    // 생기지 않는다(라우팅 전제 — element 선택 중 본문 long-press).
    // ============================================================================
    LaunchedEffect(elementMenuRequest, textMenuRequest) {
        policy.onContextMenus(elementMenuOpen = elementMenuRequest != null)
    }

    // ============================================================================
    // 모드 전환 시 stale element 선택 누수 차단.
    //
    // 선택된 도형/이미지의 핸들은 [EditorCanvas] 의 ShapeLayer / ImageLayer 가 selectedXElement
    // StateFlow non-null 여부로 InputMode 무관 always-on 렌더링한다. element 선택은 TextInput
    // 모드의 hit-first 판정에서만 일어나므로, TextInput 이 아닌 모드로 전환하면 그 선택은 조작
    // 불가능한 stale 선택이 되고 핸들만 화면에 잔존한다.
    //
    // [inputMode] state 변화를 키로 단일 effect 에서 [ModeSelectionGuard] 정책을 적용해, 모드를
    // 바꾸는 site (onShapeTypeChanged 진입/토글 해제, 자동 TextInput 복귀 등)가 여럿이어도 동일
    // 가드가 보장되도록 한다 (해제 호출 분산 방지, SSoT).
    //
    // element 와 달리 텍스트 selection 은 TextInput 이 아닌 모드에서도 성립할 수 있으므로
    // 전환 방향 불문 [EditorViewModel.collapseSelectionIfActive] 를 호출한다. TextInput 으로
    // **돌아올 때도** 소거해, 다른 모드에서 만들어진 보이지 않는 선택이 복귀 시 메뉴와 함께 튀어
    // 나오는 상태를 막는다(첫 composition 은 collapsed·null 이라 dispatch 0).
    // ============================================================================
    LaunchedEffect(inputMode) {
        policy.onInputMode(inputMode)
        onInputModeApplied(inputMode)
    }

    // ============================================================================
    // 이미지 배치 모드 진입 정리.
    //
    // 배치 모드에 들어가면(false → true) element 선택을 해제하고 텍스트 선택을 접으며, 도형 그리기
    // 모드였으면 TextInput 으로 되돌린다 — 입력 진입 판정은 도형 모드를 배치 모드보다 먼저 보므로
    // 두 모드가 함께 켜진 채로 두지 않는다. 배치 모드가 끝날 때(true → false)는 아무것도 하지 않는다 —
    // 확정이 막 선택한 새 이미지를 지우지 않기 위해서다.
    // ============================================================================
    LaunchedEffect(placementActive) {
        policy.onPlacementActive(placementActive, inputMode)
    }
}
