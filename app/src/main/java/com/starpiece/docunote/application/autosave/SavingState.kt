package com.starpiece.docunote.application.autosave

import com.starpiece.docunote.domain.library.model.SaveFailureReason

/**
 * 문서 자동 저장 상태 — 세션 내 지속 표면화(AppBar 표시 / Snackbar)의 SSoT.
 *
 * [AutoSaveController] 가 유일한 생산자다.
 *
 * # 상태 전이
 *
 * - [Saving] — `saveOnce` 진입 시.
 * - [Idle] — 저장 성공 시, 또는 dirty 가 없어 저장이 필요 없는 평시.
 * - [Error] — 비취소 저장 실패 시. 다음 저장 성공 시에만 [Idle] 로 자동 해소된다 — 자동
 *   재시도 루프는 도입하지 않는다. 잔존 실패는 dirty 유지에 의한 자연 재시도와 flush 경로가
 *   담당하며, 사용자 개시 1회 수동 저장은 Snackbar action 과 AppBar Error 팝업(editor Spec
 *   §21.6 ②) 두 표면에서 트리거할 수 있다.
 *
 * # [Error.reason] — 실패 원인
 *
 * 분류와 진단 코드([SaveFailureReason])다 — 예외 메시지는 싣지 않는다. 사용자 문면은 표시 계층이 분류로
 * 만든다(ADR-0189 — Snackbar 는 분류 문면만, 상세 표면은 분류 문면 + 진단 코드). 실패 마커 · 복구
 * 사이드카에 기록되는 원인과 같은 값이다.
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
 * 표출 투영만 이 축을 읽는다 — 문면 함수(Snackbar `composeSaveFailureMessage` · AppBar 상세
 * `composeSaveFailureDetail`)와 AppBar 표시는 값과 무관하게 [Error] 이면 즉시 반응한다.
 *
 * # [Error.failedVersion] — 억제 해제 판별자 (편집 단위)
 *
 * 실패한 그 시도가 진입 시 캡처한 `documentVersion` 이다 — 편집 단위 판별자로, 같은 편집분의
 * 반복 실패(수명주기 flush 재실패·수동 재시도 재실패)는 항상 같은 값을 갖는다.
 *
 * - **생산 계약**: 1차 전이와 확정 재전이 모두 같은 시도의 `version` 을 싣는다. 판별자는 1차
 *   전이에서 이미 확정된다 — `TARGET_ABSENT` 는 확정 재전이를 건너뛰므로 1차 전이가 최종값이다.
 *   확정 재전이 시점에 `documentVersion` 을 다시 읽지 않는다 — 재독하면 확정 재전이가 처리되는
 *   동안 진행된 후속 편집이 같은 실패 시도의 판별자를 조용히 바꿔치기한다.
 * - **값 동등성 참여**: 이 필드는 [Error] 의 `equals` 에 참여한다 — 이것이 dismiss 이후 재무장이
 *   발화하는 유일한 근거다. 같은 사유·같은 보존값이라도 *새 편집분* 의 실패는 이 필드가 다르기
 *   때문에 비로소 [kotlinx.coroutines.flow.MutableStateFlow] 의 동일값 무방출과
 *   `snapshotFlow` 의 동등성 필터를 통과해 표출 층에 도달한다. 이 필드를 `equals` 참여에서
 *   제외하면(별도 프로퍼티화 등) 상태 방출 자체가 사라져 재무장이 무발화로 조용히 퇴화한다.
 * - **표출 정체성에는 불포함**: `projectSaveFailurePresentation` 은 이 필드를 읽지 않는다 —
 *   동일 문면 재방출을 접어 깜빡임을 없애는 표출 정체성(`Show`)과는 분리된 축이며, 억제 해제
 *   판별에만 쓰인다.
 * - **항등**: 이 값은 [AutoSaveController] 의 루프 재진입 경계 `lastFailedVersion` 과 항등이다 —
 *   [Error] 가 현재값인 모든 시점에 `failedVersion == lastFailedVersion`. 이 항등은 생산
 *   지점의 대입 순서(경계 대입이 1차 전이 대입보다 앞)로 성립하며, 두 문장 사이에 정지점이
 *   없어 취소 면역 구간과 무관하다.
 *
 * 기본값을 두지 않는다 — 유일한 생산자([AutoSaveController])가 매 전이마다 모든 축을 명시
 * 선언하게 하기 위함이다.
 */
sealed class SavingState {
    object Idle : SavingState()
    object Saving : SavingState()
    data class Error(
        val reason: SaveFailureReason,
        val snapshotPreserved: Boolean?,
        val settled: Boolean,
        val failedVersion: Long,
    ) : SavingState()
}
