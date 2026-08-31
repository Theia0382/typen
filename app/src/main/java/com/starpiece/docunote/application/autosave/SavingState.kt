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
 *
 * # [Error.snapshotPreserved] — 복구 스냅샷 보존 축 (2단 전이)
 *
 * 실패는 관측 즉시성을 위해 두 단계로 전이한다 — 실패 즉시 `snapshotPreserved = null` 로
 * 전이해 [Error] 표출을 지연 없이 확정하고, 복구 스냅샷 기록이 끝나면 `true`/`false` 로
 * 재전이한다. 값의 의미:
 *
 * - `true` — 이번 실패의 편집 스냅샷이 복구용으로 보존됐다.
 * - `false` — 보존을 시도했으나 실패했다(디스크 풀 등으로 사이드카 write 자체가 동반
 *   실패했거나, 원 저장 실패가 직렬화 단계 자체에 있어 스냅샷 기록의 직렬화도 동일하게
 *   실패한 경우).
 * - `null` — 보존 시도 이전(기록 진행 중, 관측 즉시성을 위한 1단 전이 값) 또는 대상 항목이
 *   삭제되어 보존이 원리상 무의미한 경로(저장 대상 부재) — 두 경우 모두 보존 성공 여부를
 *   문면으로 단정하지 않는다.
 *
 * # [Error.settled] — 확정 축
 *
 * `snapshotPreserved == null` 은 위처럼 두 의미(1단 전이 값 / `TARGET_ABSENT` 확정값)를
 * 겸하므로, 문면만으로는 표출 층이 둘을 구분할 수 없다. [settled] 는 생산자가 "이 값이 이번
 * 실패의 최종 표출값인가"를 명시 선언하는 축이다.
 *
 * - `true` — 최종값(확정 재전이, 또는 확정 재전이를 건너뛰는 `TARGET_ABSENT` 의 1단 전이).
 * - `false` — 1단 전이 값 — 통상 실패는 곧 확정 재전이가 뒤따른다(프로세스 강제 종료 제외).
 *
 * 표출 투영만 이 축을 읽는다 — 문면 함수(`composeSaveFailureMessage`)와 AppBar 표시는 값과
 * 무관하게 [Error] 이면 즉시 반응한다.
 *
 * 기본값을 두지 않는다 — 유일한 생산자([AutoSaveController])가 매 전이마다 이 축을 명시
 * 선언하게 하기 위함이다.
 */
sealed class SavingState {
    object Idle : SavingState()
    object Saving : SavingState()
    data class Error(val message: String, val snapshotPreserved: Boolean?, val settled: Boolean) : SavingState()
}
