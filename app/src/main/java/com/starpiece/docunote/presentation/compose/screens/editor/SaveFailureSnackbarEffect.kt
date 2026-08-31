package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import com.starpiece.docunote.application.autosave.SavingState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first

/**
 * 저장 실패 Snackbar 표출 seam — 표시 수명(이 effect)과 저장 작업 수명([onManualSave] 이
 * 반환하는 [Job], 호출자가 소유하는 장수명 scope)의 분리가 본체다.
 *
 * # 자기취소 금지 불변식
 *
 * `LaunchedEffect` 의 key 는 `Unit` 로 고정한다. [savingState] 의 전이(저장 진행 등)가
 * [SaveFailurePresentation] 투영([toSaveFailurePresentations])으로 접혀 이 effect 자신을
 * 재시작시키는 경로가 없다 — Saving·미확정 Error 는 `null`(직전 표출 유지)로 접히므로, 저장이
 * 자기 자신을 매단 effect 를 취소하는 경로가 구조적으로 사라진다. 새 정지점을 이 effect 안에
 * 추가할 때는 이 불변식(정지점 이후에 effect 자기 key 를 바꾸는 입력을 두지 않는다)을
 * 재확인한다.
 *
 * dismiss 이후의 재무장 대기([saveFailureSuppressionIdentity] 스트림 위 `.first { }`)는 이
 * 재확인 대상인 신규 정지점이다 — effect key 는 여전히 `Unit` 고정이라 이 대기 자체가 새 key
 * 입력을 만들지 않고, 대기는 새 확정 판별자 착지(재무장 → `continue`) 또는 상류 신규
 * 방출([collectLatest] 취소 — 성공 소거·다른 확정값 착지)로만 종료되므로 정지점 이후에 effect
 * 자기 key 를 바꾸는 입력이 새로 생기지 않는다.
 *
 * # 표출 세션 루프
 *
 * [SaveFailurePresentation.Show] 는 `while` 루프로 소비한다 — 사용자가 action("지금 저장")을
 * 탭하면 [onManualSave] 를 실행하고 그 [Job] 의 완주([Job.join])를 기다린 뒤, [withFrameNanos]
 * 로 한 프레임 경계를 지나 [projectSaveFailurePresentation] 으로 최신 상태를 다시 평가해
 * 재표출 여부를 정한다. `join` 은 저장 코루틴의 완주만 보장할 뿐 [savingState] 가 그 결과를
 * 반영하려면 StateFlow 방출 → `collectAsState` 재구성 → 이 effect 의 재구성 반영이라는 별도
 * 경로를 거쳐야 하고, `join` 의 재개(Job 완료 → 대기 코루틴 재개, 단일 홉)가 그 경로(다중 홉)
 * 보다 구조적으로 짧아 프레임 배리어 없이 곧장 재평가하면 거의 항상 stale 값을 읽는다(실행
 * 하네스로 결정론적으로 재현된 관측 — 성공 시나리오에서도 동일 문면 Snackbar 가 1회 더
 * 표출됐다가 사라지는 깜빡임이 남았다). 이 배리어가 그 재평가가 실제로 "SSoT 투영" 이 되게
 * 만드는 전제다 — 저장이 성공했으면(`Hide` 또는 다른 확정값) 과도한 재표출 없이 루프를
 * 벗어나고, 아직 미확정이거나(`null`) 같은 실패값이면 재표출해 재시도 action 을 잃지 않는다.
 * 사용자가 명시 dismiss(X)로 닫으면(`result != ActionPerformed`) 표출 개시 시점에 캡처한
 * 편집 단위 판별자([saveFailureSuppressionIdentity])와 같은 편집분의 실패에서는 다시
 * 표출하지 않고, 그 판별자와 다른 확정 실패가 착지하면 루프가 재무장해 재표출한다.
 *
 * 진행 중이던 Snackbar 의 소거는 [collectLatest] 취소가 수행한다 — `Idle → Hide` 방출이 진행
 * 중인 표출 블록을 취소하고, material3 계약상 취소된 `showSnackbar` 호출은 그 Snackbar 를
 * 제거한다. 명시 `dismiss()` 는 두지 않는다 — 이 effect 가 띄운 Snackbar 에는 언제나 무효
 * (진행 중이면 취소가 이미 제거하고, 탭 복귀 후면 이미 제거돼 있다)이고, 실효는 공유
 * [SnackbarHostState] 위 타 채널 Snackbar 를 끊는 신규 간섭뿐이기 때문이다.
 *
 * @param savingState 최신 저장 상태 — [EditorScreenHost] 가 `AutoSaveController.savingState`
 *   에서 하향한 값. composable 값 인자로 받고 [rememberUpdatedState] 로 이 effect 안에서
 *   최신 스냅샷을 관찰한다(`LaunchedEffect(Unit)` 의 stale closure 함정 회피 — EditorCanvas
 *   정본 관용구와 동형).
 * @param snackbarHostState 표출 대상 host state.
 * @param onManualSave "지금 저장" action 선택 시 실행할 저장 재시도 — 반환하는 [Job] 은
 *   호출자가 소유한 장수명 scope(applicationScope)에서 완주하며, 이 effect 자신의 취소(화면
 *   이탈 등)는 [Job.join] 대기만 끊을 뿐 그 저장 자체를 끊지 않는다.
 */
@Composable
internal fun SaveFailureSnackbarEffect(
    savingState: SavingState,
    snackbarHostState: SnackbarHostState,
    onManualSave: () -> Job,
) {
    val currentState = rememberUpdatedState(savingState)
    LaunchedEffect(Unit) {
        snapshotFlow { currentState.value }
            .toSaveFailurePresentations()
            .collectLatest { presentation ->
                // 억제 기준선 — 화면에 떠 있는(또는 떠 있을) Show 를 낳은 확정 실패의 편집
                // 단위(failedVersion). 미확정 구간(Saving·1차 전이)에는 확정 판별자가 없으므로
                // 직전 확정값을 유지한다 — null 을 "억제 대상 없음" 으로 읽으면 같은 편집분의
                // 확정 착지가 억제를 뚫는다. 새 표출 세션마다(= collectLatest 재진입마다)
                // 다시 초기화된다 — Hide 분기에서는 소비되지 않는다.
                val suppressionIdentities = snapshotFlow { saveFailureSuppressionIdentity(currentState.value) }
                var shownIdentity: Long? = null
                when (presentation) {
                    // 소거는 collectLatest 취소가 수행한다 — 이 분기는 "표출 블록을 떠난다"는
                    // 의미만 갖는다. 명시 dismiss 를 두지 않는 이유는 클래스 KDoc 참조.
                    SaveFailurePresentation.Hide -> Unit
                    is SaveFailurePresentation.Show -> while (true) {
                        // 캡처 시점 = 매 표출 개시. dismiss 복귀 후 재독하면 표출 중 착지한
                        // 새 실패를 억제 대상으로 오인해 재표출을 삼킨다.
                        shownIdentity = saveFailureSuppressionIdentity(currentState.value) ?: shownIdentity
                        val result = snackbarHostState.showSnackbar(
                            message = presentation.message,
                            actionLabel = if (presentation.actionable) "지금 저장" else null,
                            withDismissAction = true,
                            duration = SnackbarDuration.Indefinite,
                        )
                        if (result != SnackbarResult.ActionPerformed) {
                            // 사용자 dismiss — 같은 편집분(failedVersion 동일)의 실패에서는
                            // 재표출하지 않고, 새 편집분의 확정 실패가 착지하면 재무장한다.
                            // 기준선이 아직 없으면(세션 진입 직후가 미확정 구간이었던 경우)
                            // 첫 확정 착지를 기준선으로 채택한 뒤 그와 다른 확정 실패를
                            // 기다린다. 이 대기는 collectLatest 취소(성공 Hide·다른 확정값
                            // 방출)로도 종료된다.
                            val baseline = shownIdentity ?: suppressionIdentities.first { it != null }
                            shownIdentity = suppressionIdentities.first { it != null && it != baseline }
                            continue
                        }
                        onManualSave().join() // 저장 종결 대기 — 실패(동일값·무방출)면 아래 가드를 통과해 재표출
                        withFrameNanos { } // 재구성 배리어 — 클래스 KDoc "표출 세션 루프" 참조
                        // 재표출 진입 가드 — 최신 상태를 SSoT 투영으로 재평가해, 이 Show 가 더 이상
                        // 유효하지 않으면(성공 → Hide, 또는 다른 확정값) 재표출하지 않는다.
                        // null(Saving·미확정)은 "직전 표출 유지"이므로 재표출한다 — 그래야 action
                        // 재공급이 끊기지 않는다.
                        val latest = projectSaveFailurePresentation(currentState.value)
                        if (latest != null && latest != presentation) break
                    }
                }
            }
    }
}
