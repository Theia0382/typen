package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.starpiece.docunote.application.autosave.SavingState

/**
 * 저장 실패 Snackbar 표출 seam.
 *
 * [savingState] 가 [SavingState.Error] 일 때 [snackbarHostState] 에 재시도 action 이 달린
 * Snackbar 를 표출한다. Snackbar 표시 수명은 이 effect(`LaunchedEffect(savingState)`)가
 * 소유하며, 상태가 바뀔 때마다 effect 가 재시작돼 진행 중이던 Snackbar 를 자동으로 소거한다.
 * [onManualSave] 는 action 선택 시 실행되는 저장 재시도로, 이 effect 코루틴 안에서 직접
 * suspend 호출된다.
 *
 * @param savingState 최신 저장 상태 — [EditorScreenHost] 가 `AutoSaveController.savingState`
 *   에서 하향한 값.
 * @param snackbarHostState 표출 대상 host state.
 * @param onManualSave "지금 저장" action 선택 시 실행할 저장 재시도.
 */
@Composable
internal fun SaveFailureSnackbarEffect(
    savingState: SavingState,
    snackbarHostState: SnackbarHostState,
    onManualSave: suspend () -> Unit,
) {
    LaunchedEffect(savingState) {
        val state = savingState
        if (state is SavingState.Error) {
            val result = snackbarHostState.showSnackbar(
                message = composeSaveFailureMessage(state),
                actionLabel = if (state.snapshotPreserved != null) "지금 저장" else null,
                withDismissAction = true,
                duration = SnackbarDuration.Indefinite,
            )
            if (result == SnackbarResult.ActionPerformed) {
                onManualSave()
            }
        }
    }
}
