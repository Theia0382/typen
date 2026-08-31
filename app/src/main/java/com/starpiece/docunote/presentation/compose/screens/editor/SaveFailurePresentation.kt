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
 * dismiss 억제 해제 identity — 확정 실패의 편집 단위 판별자([SavingState.Error.failedVersion]).
 *
 * 확정([SavingState.Error.settled] = true) 실패에서만 값을 갖는다 — [SavingState.Idle] /
 * [SavingState.Saving] / 미확정 [SavingState.Error] 는 `null`. 표출 정체성
 * ([projectSaveFailurePresentation] → [SaveFailurePresentation.Show] 동등성)과 분리된 별도
 * 축이며, [SaveFailureSnackbarEffect] 의 표출 세션 루프는 [SavingState] 필드를 직접 해석하지
 * 않고 이 함수만 소비한다.
 *
 * `null` 의 의미는 "억제 대상 없음"이 아니라 "이 시점에는 확정 판별자가 없음"이다. 소비자는
 * `null` 을 억제 면제로 읽어서는 안 된다 — dismiss 억제 기준선은 마지막으로 관측된 확정
 * 판별자를 유지해야 하며, 이 함수의 `takeIf { it.settled }` 절을 제거하면 1차 전이에서 조기
 * 재무장이 일어난다.
 */
internal fun saveFailureSuppressionIdentity(state: SavingState): Long? =
    (state as? SavingState.Error)?.takeIf { it.settled }?.failedVersion

/**
 * AppBar Error 팝업 "지금 저장" 의 활성 조건 — Snackbar action 부착 조건과 **같은 규칙**이다
 * ([projectSaveFailurePresentation] 의 `actionable`). 규칙을 재작성하지 않고 투영 결과를 읽는다.
 */
internal fun isManualSaveEnabled(state: SavingState): Boolean =
    (projectSaveFailurePresentation(state) as? SaveFailurePresentation.Show)?.actionable == true

/**
 * 투영 체인 SSoT — seam(`snapshotFlow`)과 Turbine 오라클이 같은 체인을 소비한다.
 *
 * [projectSaveFailurePresentation] 으로 접은 뒤 `distinctUntilChanged` 로 같은 확정값(표출
 * 정체성 — [SaveFailurePresentation.Show] 값 동등)이 연속 재방출되는 것을 걸러 "재표출하지
 * 않는다"는 보증을 구현한다. 이 동등 판정은 `Show` 값(message·actionable)만 보므로 편집분이
 * 달라도(예: v1 → v2) 값이 같으면 접힌다 — 그래서 dismiss 이후의 재표출 억제 해제는 이 접기가
 * 아니라 별도 축인 [saveFailureSuppressionIdentity](편집 단위 —
 * [SavingState.Error.failedVersion])가 [SaveFailureSnackbarEffect] 의 표출 세션 루프 안에서
 * 소유한다 — 두 축은 서로 다른 값이 서로 다른 소비자에서 판정되며, 이 함수는 표출 정체성 축만
 * 접는다.
 */
internal fun Flow<SavingState>.toSaveFailurePresentations(): Flow<SaveFailurePresentation> =
    mapNotNull(::projectSaveFailurePresentation).distinctUntilChanged()
