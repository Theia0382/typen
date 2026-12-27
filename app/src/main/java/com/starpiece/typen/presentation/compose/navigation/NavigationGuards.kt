package com.starpiece.typen.presentation.compose.navigation

import androidx.navigation.NavController

/**
 * 외부 열기로 등재된 항목의 Editor 를 Library 위로 교체해 연다 — 결과 백 스택은 언제나 `[library, editor(itemId)]`
 * 다(ADR-0242). 보던 Editor 는 백 스택에서 빠지며, 그 편집은 화면 이탈 저장이 반영한다.
 *
 * @param itemId 열 Library 항목 id
 */
fun NavController.openEditorReplacingStack(itemId: String) {
    navigate(AppRoutes.editor(itemId)) {
        popUpTo(AppRoutes.LIBRARY)
    }
}
