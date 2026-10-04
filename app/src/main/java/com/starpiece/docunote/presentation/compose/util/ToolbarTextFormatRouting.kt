package com.starpiece.docunote.presentation.compose.util

import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.TextFormatPatch

/**
 * 툴바 텍스트 서식 변경(서식 토글 · 글자 크기 · 글자 색)의 단일 라우팅 지점.
 *
 * `EditorScreen` 의 툴바 서식 콜백은 [EditorCommand.ApplyTextFormat] 을 직접 만들지 않고 이 함수를
 * 부른다 — 툴바 서식 변경이 어느 명령으로 문서에 닿는지는 이 함수 한 곳이 정한다.
 *
 * 현재는 [patch] 를 [EditorCommand.ApplyTextFormat] 으로 [dispatch] 한다 — 선택 범위가 있으면 그
 * 범위에, 선택이 없으면 대기 서식(다음 입력에 적용할 서식)에 적용된다(editor Spec §4.3.3).
 * [patch] 는 바꾼 필드 하나만 채운 패치다(ADR-0187).
 *
 * @param patch 적용할 서식 패치 — 바꾼 필드 하나만 채운다.
 * @param coordinator 문서 IME 통로의 [ImeInputCoordinator].
 * @param dispatch 명령 dispatch 단일 관문(`EditorViewModel.dispatch`).
 */
internal fun applyToolbarTextFormat(
    patch: TextFormatPatch,
    @Suppress("UNUSED_PARAMETER") coordinator: ImeInputCoordinator,
    dispatch: (EditorCommand) -> Unit,
) {
    dispatch(EditorCommand.ApplyTextFormat(patch))
}
