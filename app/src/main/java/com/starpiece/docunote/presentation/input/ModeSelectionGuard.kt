package com.starpiece.docunote.presentation.input

/**
 * 입력 모드 전환 시 element(도형/이미지) 선택 누수를 막는 순수 정책.
 *
 * ## 배경
 *
 * 선택된 element 의 편집 핸들/테두리는 시각 Layer(ShapeLayer / ImageLayer)가
 * `selectedShapeElement` / `selectedImageElement` StateFlow 의 non-null 여부로
 * **[InputMode] 와 무관하게 always-on 렌더링**한다. element 선택은 [InputMode.TextInput]
 * 모드의 hit 우선(hit-first) 판정과 [InputMode.Lasso] 모드의 올가미 결과로만 일어난다. 다른 모드로
 * 진입하면 그 전 모드에서 만든 선택은 그 모드의 조작 경로와 맞지 않는 **stale 선택**이 되고 핸들만
 * 화면에 잔존한다 — 올가미 모드 진입도 TextInput 에서 고른 선택을 푼다(올가미 모드의 선택은 올가미로
 * 새로 만든다). 올가미 모드를 떠날 때 그 모드에서 만든 선택을 푸는 것은 선택 수명 정책이 직전 모드로
 * 판정한다.
 *
 * ## 정책
 *
 * 진입한 모드가 element 선택을 의미 있게 다루는 모드가 아니면(= [InputMode.TextInput] 외)
 * 선택을 해제해야 한다. 본 정책은 그 판단만 담당하는 부작용 없는 순수 함수다 — 실제
 * 해제(`ElementControllerSet.deselectAll()`)는 호출처(편집 화면 선택 수명 정책의 입력 모드 관측 —
 * `SelectionLifecyclePolicy.onInputMode`)가
 * 수행한다(SRP).
 *
 * ## SSoT
 *
 * 모드 전환 site 는 여러 곳(`onShapeTypeChanged` 진입/토글 해제, 자동 TextInput 복귀 등)에
 * 흩어져 있으므로, 호출처는 개별 site 마다 해제를 흩뿌리지 않고 `inputMode` state 변화 자체를 키로 본 정책을
 * 단일 적용한다. 따라서 어느 site 가 모드를 바꾸든 동일한 가드가 적용된다.
 *
 * 텍스트 selection 은 element 선택과 달리 TextInput 이 아닌 모드에서도 성립할 수 있어 본
 * 정책의 판정 대상이 아니며, 그 소거 규칙은 같은 입력 모드 관측(`SelectionLifecyclePolicy.onInputMode`)
 * 의 텍스트 선택 접기(`EditorViewModel.collapseSelectionIfActive()`, 전환 방향 불문)가 별도로 담당한다.
 */
object ModeSelectionGuard {

    /**
     * 진입한 [mode] 가 element 선택을 보존하지 않는 모드인지 — 즉 선택을 해제해야 하는지 판단한다.
     *
     * TextInput 이 아닌 모드([InputMode.ShapeDrawing] · [InputMode.Lasso])로 진입하면 기존 선택은 stale 이며 해제
     * 대상이다(올가미 모드의 선택은 진입 뒤 올가미로 새로 만든다).
     *
     * @param mode 새로 진입한 입력 모드
     * @return TextInput 이 아니면 `true`(해제 필요), TextInput 이면 `false`(선택 보존)
     */
    fun shouldDeselectOnEnter(mode: InputMode): Boolean = mode !is InputMode.TextInput
}
