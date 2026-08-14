package com.starpiece.docunote.application.autosave

/**
 * 문서 자동 저장 상태 — 세션 내 지속 표면화(AppBar 표시 / Snackbar)의 SSoT.
 *
 * [AutoSaveController] 가 유일한 생산자다.
 *
 * # 상태 전이
 *
 * - [Saving] — `saveOnce` 진입 시.
 * - [Idle] — 저장 성공 시, 또는 dirty 가 없어 저장이 필요 없는 평시.
 * - [Error] — 비취소 저장 실패 시. 다음 저장 성공 시에만 [Idle] 로 자동 해소된다 (재시도는
 *   도입하지 않는다 — 잔존 실패는 dirty 유지에 의한 자연 재시도와 flush 경로가 담당).
 */
sealed class SavingState {
    object Idle : SavingState()
    object Saving : SavingState()
    data class Error(val message: String) : SavingState()
}
