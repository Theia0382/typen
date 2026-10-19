package com.starpiece.docunote.presentation.compose.toolbar

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.presentation.compose.components.ModalCardPlacement
import com.starpiece.docunote.presentation.compose.components.ModalCardWindow

/**
 * 색상 팔레트의 카드 셋(스와치 그리드 · 커스텀 색 편집기 — 트리거 아래 카드, 스포이드 카드 — 창 전체
 * 카드)이 공유하는 창.
 *
 * 창 골격(창 속성 · dim · 닫기 수단 · 양보 · 키보드 가림 · 창 원점)은 [ModalCardWindow] 다 — 이 함수는 팔레트의 표시
 * 방식을 골격의 배치 방식으로 옮기고 팔레트의 로그 태그 · 테스트 태그 · 카드 세로 여백을 준다. 트리거 아래 카드는
 * 앵커(트리거를 감싸는 부모 `Box`) 아래가 기준이며 화면 하단(또는 키보드 윗변)에 넘치는 만큼만 위로 올라가고 뒤집지
 * 않는다([ModalCardPlacement.BelowTrigger]). 닫기 수단(X · 바깥 탭 · Back · Esc · 부모 생명주기 `ON_PAUSE` · scrim 의미
 * 동작)은 모두 [onDismissRequest] 를 부른다 — 창 전체 카드의 Back · Esc 는
 * [PaletteModalPresentation.FullWindow.onStepBack] 이다.
 *
 * @param onDismissRequest 닫기 수단 전부가 호출하는 닫힘 요청 콜백 (창 전체 카드의 Back · Esc 제외)
 * @param onFocusClaimChanged 컴포지션 수명 동안의 양보 신호
 * @param presentation 카드 표시 방식 — 기본은 트리거 아래 카드
 * @param content 창 안에 뜰 카드 콘텐츠(스와치 그리드 · 커스텀 색 편집기 · 스포이드 카드)
 */
@Composable
internal fun PaletteModalWindow(
    onDismissRequest: () -> Unit,
    onFocusClaimChanged: (Boolean) -> Unit,
    presentation: PaletteModalPresentation = PaletteModalPresentation.AnchoredCard,
    content: @Composable () -> Unit,
) {
    ModalCardWindow(
        onDismissRequest = { onDismissRequest() },
        onFocusClaimChanged = onFocusClaimChanged,
        placement = when (presentation) {
            PaletteModalPresentation.AnchoredCard -> ModalCardPlacement.BelowTrigger
            is PaletteModalPresentation.FullWindow -> ModalCardPlacement.FullWindow(presentation.onStepBack)
        },
        logTag = "PaletteModal",
        testTagPrefix = "paletteModal",
        cardContentPadding = PaddingValues(vertical = PaletteModalCardVerticalPadding),
        content = content,
    )
}

/**
 * [PaletteModalWindow] 안 카드의 표시 방식 — 같은 창 안에서 카드 성질만 가른다.
 */
internal sealed interface PaletteModalPresentation {
    /** 트리거 아래 카드 — scrim · 카드 배치 · 바깥 tap 닫기 · Back/Esc 닫힘 (격자 · 커스텀 편집기). */
    data object AnchoredCard : PaletteModalPresentation

    /**
     * 창 콘텐츠 전체를 덮는 카드 — scrim · 카드 배치 · 바깥 tap 닫기 없음 (스포이드 카드).
     *
     * @property onStepBack Back · Esc 가 부르는 한 단계 뒤로 가기 (닫힘 요청 대신)
     */
    data class FullWindow(val onStepBack: () -> Unit) : PaletteModalPresentation
}

/** 카드 세로 안쪽 여백 — `DropdownMenuVerticalPadding` 과 같은 값. */
private val PaletteModalCardVerticalPadding = 8.dp
