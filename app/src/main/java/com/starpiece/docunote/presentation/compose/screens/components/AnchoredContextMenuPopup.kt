package com.starpiece.docunote.presentation.compose.screens.components

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

/**
 * anchor 기반 floating context menu 의 항목-불가지 골격.
 *
 * [Popup] + [AnchorPositionProvider](배치) + [Surface](Material 3 카드 표면) + [Column](항목 수직
 * 스택)을 합성한 공용 골격으로, 항목 렌더는 [content] slot 으로 호출부에 위임한다 — 선택
 * element(도형 / 이미지) context menu 와 텍스트 selection context menu 가 배치·표면 정책을
 * 중복 정의하지 않고 이 골격을 공유한다(DRY).
 *
 * 상태를 보유하지 않으며(state hoisting) anchor 위치 · dismiss 정책 · callback 만 외부에서
 * 주입받는다 — 표시 여부 / 신호 SSoT 는 호출부(controller)가 관리한다.
 *
 * "상단 중앙 배치"는 세 지점이 분할 소유하는 SSoT 의 합성 결과이며, 본 골격은 3(재기준 + 배치
 * 분기)을 [AnchorPositionProvider] 합성으로 제공한다(소유는 provider — editor Spec §24.4 표.
 * 1·2 는 호출부 SSoT — 이 위임 경계가 두 소비처의 배치·표면 정책 중복을 없앤다):
 * 1. **anchor 정의** (상·하 base 점 + zoom 비례 세로 gap, page-local EMU — 텍스트 selection 은
 *    하단 anchor 에 화면 dp 고정 핸들 여유를 더한다) — 선택 element 는 기하(bounds + transform)
 *    에서, 텍스트 selection/caret 은 `textContextMenuAnchors` 에서 호출부가 산출
 * 2. **좌표 산출** (page-local EMU → viewport-local px, forward) — 호출부(`EditorCanvas`)
 * 3. **재기준 + 배치 분기** (원점 가산 · y 정규화 · 사다리 3분기 · 가로 중앙 정렬 · 양변 clamp) —
 *    본 골격이 합성하는 [AnchorPositionProvider]
 *
 * editor Spec §24.4 — 텍스트 context menu 의 "배치 3분할 재사용" 조항이 가리키는 공용 골격.
 *
 * 별도 window 표면은 focus 를 갖지 않는다(editor Spec §18.7) — 문서 키 라우팅·IME 통로는
 * Activity window 안에서만 성립한다. 그래서 `focusable` 은 파라미터로 노출하지 않고 골격 내부에서
 * `false` 로 고정한다 — knob 을 두면 그 자체가 결함 상태(포커스·IME 탈취)로의 회귀 통로가 된다.
 * 항목([content] 가 방출하는 노드)도 키 focus 탐색 대상이 아니다 — 창이 non-focusable 이라도
 * 전역 터치 모드 이탈(하드웨어 키 입력 등)이 다음 focus 대상을 찾을 때 이 카드 안으로 들어오면
 * 항목이 강조 표시만 받고 실제 입력은 여전히 문서 window 로 간다는 불일치가 생긴다 — 카드를 focus
 * 그룹으로 묶고 그룹 진입을 취소해 이 카드 전체가 자동 focus 탐색에서 통째로 제외된다.
 *
 * @param anchorScreenPx 상단 anchor 의 viewport-local px 좌표 (캔버스 outer Box 국소 좌표).
 * @param anchorBottomScreenPx 하단 anchor 의 viewport-local px 좌표. null 이면 세로 flip 배치를
 *   적용하지 않고 상단 anchor 기준으로만 배치한다.
 * @param dismissOnClickOutside 밖 tap 이 이 popup 자체를 dismiss 시킬지 여부. 소거 권한을 앱
 *   상태(예: selection)가 전적으로 소유하는 호출부는 `false` 를 전달해 중복 소거 경로를 막는다.
 * @param onDismiss Popup 자체 dismiss 요청 시 호출 — 밖 tap 은 `dismissOnClickOutside = true` 인
 *   호출부에서만 발생하고, 골격은 non-focusable 이라 back 은 팝업에 배달되지 않는다.
 * @param modifier 카드 표면([Surface])에 적용할 [Modifier].
 * @param content 카드 내부에 수직 스택으로 렌더할 항목들([ColumnScope] 안에서 emit).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun AnchoredContextMenuPopup(
    anchorScreenPx: Offset,
    anchorBottomScreenPx: Offset?,
    dismissOnClickOutside: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val positionProvider = remember(anchorScreenPx, anchorBottomScreenPx) {
        AnchorPositionProvider(anchorScreenPx, anchorBottomScreenPx)
    }

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(
            focusable = false,
            dismissOnClickOutside = dismissOnClickOutside
        )
    ) {
        Surface(
            modifier = modifier,
            shape = MaterialTheme.shapes.medium,
            tonalElevation = 3.dp,
            shadowElevation = 6.dp,
            color = MaterialTheme.colorScheme.surface
        ) {
            // 다중 항목을 수직 스택으로 배치한다 — Column 없이 Surface 에 직접 emit 하면 항목이
            // 동일 위치에 겹쳐 히트 판정이 마지막 항목으로 쏠린다.
            // focusGroup + enter 취소 — 전역 터치 모드 이탈이 다음 focus 대상을 찾을 때 이 카드로
            // 들어오는 자동 진입을 그룹 단위로 막는다(항목별 canFocus 는 DRY 위반이라 기각).
            Column(
                modifier = Modifier
                    .focusProperties { enter = { FocusRequester.Cancel } }
                    .focusGroup(),
                content = content
            )
        }
    }
}

/**
 * [AnchoredContextMenuPopup] 골격을 공유하는 두 메뉴([SelectedElementContextMenu],
 * [TextContextMenu])가 비활성 항목에 공통으로 적용하는 Material 3 disabled content 표준 alpha
 * 값 — 항목을 제거하는 대신 흐리게 표시 + 탭 무시로 처분하는 두 메뉴의 공통 정책이 같은 시각
 * 강도를 쓰도록 값을 한 곳에 둔다(DRY).
 */
internal const val CONTEXT_MENU_DISABLED_ALPHA = 0.38f
