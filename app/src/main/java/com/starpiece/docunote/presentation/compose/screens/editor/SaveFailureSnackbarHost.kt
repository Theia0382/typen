package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** X 의 contentDescription — 테스트가 X 노드를 구조 선택할 때 같은 상수를 참조한다(리터럴 복제 금지). */
internal const val SAVE_FAILURE_SNACKBAR_DISMISS_CD = "닫기"

/**
 * 저장이 실패했을 때 상주 표출되는 Snackbar 의 공유 host content — 표출 명령을 소비하는
 * [SaveFailureSnackbarEffect] 와 달리 이 파일은 **렌더**만 소유한다.
 *
 * 공유 [hostState] 위에는 이 파일이 소유하는 [SaveFailureSnackbarVisuals] 표출과, 재진입 마커
 * 등 타 채널이 [androidx.compose.material3.SnackbarHostState.showSnackbar](String, ...) 로
 * 만드는 기본 [androidx.compose.material3.SnackbarVisuals] 표출이 함께 올라온다 —
 * `when (data.visuals)` 2분기로 라우팅해
 * 후자는 material3 기본 [Snackbar] 렌더를 그대로 쓴다.
 *
 * [manualSaveEnabled] 는 [EditorScreenHost] 가 `isManualSaveEnabled(savingState)` 로 산출한
 * 값을 1 회 하향한 것이다 — 이 파일은 [com.starpiece.docunote.application.autosave.SavingState]
 * 를 인자로도 import 로도 참조하지 않는다(상태 해석은 host 소관).
 */
@Composable
internal fun SaveFailureSnackbarHost(
    hostState: SnackbarHostState,
    manualSaveEnabled: Boolean,
    onManualSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SnackbarHost(hostState = hostState, modifier = modifier) { data ->
        when (val visuals = data.visuals) {
            is SaveFailureSnackbarVisuals -> SaveFailureSnackbar(data, visuals, manualSaveEnabled, onManualSave)
            else -> Snackbar(data) // 재진입 마커 등 타 채널 — material3 기본 렌더 무접촉
        }
    }
}

/**
 * [SaveFailureSnackbarVisuals] 전용 렌더 — material3 기본 content(`Snackbar-sDKtq54`)와 같은
 * 바깥 padding·action 색·아이콘·문면을 재현해 시각 동등성을 유지한다. [onManualSave] 는
 * [EditorScreenHost] 가 hoist 한 위임을 이 content 가 직접 호출한다 — [data] 의 액션 실행
 * 메서드는 부르지 않으며, 그 위임이 반환하는 `Job` 도 이 파일에서 소비하지 않는다.
 */
@Composable
private fun SaveFailureSnackbar(
    data: SnackbarData,
    visuals: SaveFailureSnackbarVisuals,
    manualSaveEnabled: Boolean,
    onManualSave: () -> Unit,
) {
    Snackbar(
        modifier = Modifier.padding(12.dp),
        action = visuals.actionLabel?.let { label ->
            {
                TextButton(
                    onClick = onManualSave,
                    enabled = manualSaveEnabled,
                    colors = ButtonDefaults.textButtonColors(contentColor = SnackbarDefaults.actionColor),
                ) { Text(label) }
            }
        },
        dismissAction = if (visuals.withDismissAction) {
            {
                IconButton(onClick = data::dismiss) {
                    Icon(Icons.Filled.Close, contentDescription = SAVE_FAILURE_SNACKBAR_DISMISS_CD)
                }
            }
        } else {
            null
        },
    ) { Text(visuals.message) }
}
