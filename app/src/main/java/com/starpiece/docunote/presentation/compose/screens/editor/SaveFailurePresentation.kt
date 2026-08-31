package com.starpiece.docunote.presentation.compose.screens.editor

import com.starpiece.docunote.application.autosave.SavingState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapNotNull

/**
 * 저장 실패 Snackbar 의 표출 명령 — [SavingState] 스트림을 표출 정체성으로 접은 결과.
 */
internal sealed interface SaveFailurePresentation {
    /** 확정 실패 표출 — [message] 문면 + [actionable] 이면 "지금 저장" action 부착. */
    data class Show(val message: String, val actionable: Boolean) : SaveFailurePresentation

    /** 실패 아님 — 진행 중 Snackbar 소거. */
    data object Hide : SaveFailurePresentation
}

/**
 * [SavingState] 1건을 표출 명령으로 접는다.
 *
 * [SavingState.Saving] 과 [SavingState.Error]의 1차 전이 값([SavingState.Error.settled] 이
 * `false`)은 `null` 을 방출해 "방출하지 않음(직전 표출 유지)"을 표현한다 — 이 접기가 2단 전이
 * 깜빡임을 표출 층에서 소멸시키는 본체다. 확정 재전이([SavingState.Error.settled] `true`)만
 * [SaveFailurePresentation.Show] 로 방출한다.
 */
internal fun projectSaveFailurePresentation(state: SavingState): SaveFailurePresentation? = when (state) {
    SavingState.Idle -> SaveFailurePresentation.Hide
    SavingState.Saving -> null
    is SavingState.Error ->
        if (state.settled) {
            SaveFailurePresentation.Show(
                message = composeSaveFailureMessage(state),
                actionable = state.snapshotPreserved != null,
            )
        } else {
            null
        }
}

/**
 * 투영 체인 SSoT — seam(`snapshotFlow`)과 Turbine 오라클이 같은 체인을 소비한다.
 *
 * [projectSaveFailurePresentation] 으로 접은 뒤 `distinctUntilChanged` 로 동일 확정값의
 * 연속 재방출을 걸러 "같은 실패 상태에서 재표출하지 않는다"는 보증을 구현한다.
 */
internal fun Flow<SavingState>.toSaveFailurePresentations(): Flow<SaveFailurePresentation> =
    mapNotNull(::projectSaveFailurePresentation).distinctUntilChanged()
