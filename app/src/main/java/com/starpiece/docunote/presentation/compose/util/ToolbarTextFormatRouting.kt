package com.starpiece.docunote.presentation.compose.util

import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.TextFormatPatch

/**
 * 툴바 텍스트 서식 변경(서식 토글 · 글자 크기 · 글자 색)의 단일 라우팅 지점.
 *
 * 편집 화면의 툴바 서식 콜백(명령 허브 `EditorCommandHub`)은 서식 명령을 직접 만들지 않고 이 함수를 부른다 — 툴바 서식
 * 변경이 어느 명령으로 문서에 닿는지는 이 함수 한 곳이 정한다.
 *
 * - **조합 중**(IME 가 아직 확정하지 않은 글자가 있음): [ImeInputCoordinator.applyFormatToComposition] 이
 *   조합 중인 글자에 [patch] 를 곧바로 입힌다 — 조합 중인 글자를 선택된 텍스트처럼 다룬다
 *   (editor Spec §4.3.3.5). 서식 토글 · 글자 크기 · 인라인 프리셋 글자 색이 이 갈래로 간다.
 * - **조합 중이 아님**: [patch] 를 [EditorCommand.ApplyTextFormat] 으로 [dispatch] 한다 — 선택 범위가
 *   있으면 그 범위에, 선택이 없으면 대기 서식(다음 입력에 적용할 서식)에 적용된다
 *   (참고: editor Spec §4.3.3). 팔레트 창에서 고른 글자 색은 창이 열릴 때 조합이 먼저 확정되므로
 *   언제나 이 갈래다.
 *
 * [patch] 는 바꾼 필드 하나만 채운 패치다(ADR-0187).
 *
 * @param patch 적용할 서식 패치 — 바꾼 필드 하나만 채운다.
 * @param coordinator 문서 IME 통로의 [ImeInputCoordinator] — 조합 중 여부와 조합 구간을 판정한다.
 * @param dispatch 명령 dispatch 단일 관문(`EditorViewModel.dispatch`).
 */
internal fun applyToolbarTextFormat(
    patch: TextFormatPatch,
    coordinator: ImeInputCoordinator,
    dispatch: (EditorCommand) -> Unit,
) {
    if (coordinator.applyFormatToComposition(patch)) return
    dispatch(EditorCommand.ApplyTextFormat(patch))
}
