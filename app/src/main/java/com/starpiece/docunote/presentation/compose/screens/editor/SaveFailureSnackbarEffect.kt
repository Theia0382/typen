package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import com.starpiece.docunote.application.autosave.SavingState
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 세션 내 실패 Snackbar 의 표출 descriptor — 투영 [SaveFailurePresentation.Show] 의 순수 함수. 추가 상태를 싣지 않는다. */
internal data class SaveFailureSnackbarVisuals(
    override val message: String,
    override val actionLabel: String?,
    override val withDismissAction: Boolean,
    override val duration: SnackbarDuration,
) : SnackbarVisuals

/** [SaveFailurePresentation.Show] 를 표출 seam 이 [androidx.compose.material3.SnackbarHostState.showSnackbar] 에 넘길 descriptor 로 접는다. */
internal fun SaveFailurePresentation.Show.toSnackbarVisuals(): SaveFailureSnackbarVisuals =
    SaveFailureSnackbarVisuals(
        message = message,
        actionLabel = if (actionable) "지금 저장" else null,
        withDismissAction = true,
        duration = SnackbarDuration.Indefinite,
    )

/**
 * 저장 실패 Snackbar 상주 표출 seam — 표시 수명(이 effect)과 저장 작업 수명(호스트가 hoist 한
 * 저장 위임이 반환하는 [kotlinx.coroutines.Job], 호출자가 소유하는 장수명 scope)의 분리가
 * 본체다.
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
 * tracker 와 기준선 소비는 같은 단일 dispatcher(composition Main)에 confine 된다 — 이 effect
 * 안에 다른 dispatcher 로 이탈하는 정지점을 두면 `shownIdentity` 의 가시성 보장이 깨진다.
 *
 * dismiss 이후의 재무장 대기([saveFailureSuppressionIdentity] 스트림 위 `.first { }`)와 표출
 * 기간 동안 억제 기준선을 전진시키는 tracker([coroutineScope] 자식의 `.collect { }`)는 이
 * 재확인 대상인 신규 정지점이다 — effect key 는 여전히 `Unit` 고정이라 이 대기·수집 자체가 새
 * key 입력을 만들지 않는다. 재무장 대기는 새 확정 판별자 착지(재무장 → 다음 이터레이션) 또는
 * 상류 신규 방출([collectLatest] 취소 — 성공 소거·다른 확정값 착지)로만 종료되고, tracker 는
 * `showSnackbar` 정상 반환(dismiss)이면 `finally` 가 취소하며 상류 신규 방출이면 구조적
 * 동시성이 [coroutineScope] 블록 자체를 함께 취소한다 — 어느 경로에서도 tracker 가 고아로
 * 남지 않고, 정지점 이후에 effect 자기 key 를 바꾸는 입력이 새로 생기지 않는다.
 *
 * # 상주 표출
 *
 * [SaveFailurePresentation.Show] 는 `while` 루프로 소비한다 — 매 이터레이션마다
 * [toSnackbarVisuals] 로 만든 표출 descriptor 를 [SnackbarHostState.showSnackbar] 로 1 회
 * 표출한다. action("지금 저장")은 이 effect 가 실행하지 않는다 — 공유 host content(양측이
 * 참조하는 같은 [SnackbarHostState])가 hoist 된 저장 위임을 직접 호출하며 `showSnackbar` 의
 * continuation 을 재개하지 않는다. 따라서 재시도가 실패해도 Snackbar 는 소거·재생성되지 않고
 * 상주하며(재시도 결과 반영은 투영 스트림 — 성공은 `Hide` 로 접혀 [collectLatest] 취소가
 * 소거하고, 다른 확정값은 새 `Show` 로 교체), 이 호출은 오직 사용자 dismiss(X·접근성
 * semantics)로만 정상 반환한다 — 반환값은 소비하지 않는다.
 *
 * dismiss 로 반환하면 그 시점까지 착지한 최신 확정 편집 단위 판별자([saveFailureSuppressionIdentity])와
 * 같은 편집분의 실패에서는 다시 표출하지 않고, 그 판별자와 다른 확정 실패가 착지하면 루프가
 * 재무장해 재표출한다. 이 기준선은 표출 개시 시점의 캡처에서 출발해(sticky — 미확정 구간은
 * 직전 확정값 유지) 표출이 떠 있는 동안 tracker 가 착지하는 확정 판별자마다 전진시킨다 — X 는
 * dismiss 시점이 아니라 "그때까지 통지된 편집분 전부" 를 억제한다.
 *
 * 진행 중이던 Snackbar 의 소거는 [collectLatest] 취소가 수행한다 — `Idle → Hide` 방출이 진행
 * 중인 표출 블록을 취소하고, material3 계약상 취소된 `showSnackbar` 호출은 그 Snackbar 를
 * 제거한다. 명시 `dismiss()` 는 두지 않는다 — 이 effect 가 띄운 Snackbar 에는 언제나 무효
 * (진행 중이면 취소가 이미 제거하고, dismiss 복귀 후면 이미 제거돼 있다)이고, 실효는 공유
 * [SnackbarHostState] 위 타 채널 Snackbar 를 끊는 신규 간섭뿐이기 때문이다.
 *
 * @param savingState 최신 저장 상태 — [EditorScreenHost] 가 `AutoSaveController.savingState`
 *   에서 하향한 값. composable 값 인자로 받고 [rememberUpdatedState] 로 이 effect 안에서
 *   최신 스냅샷을 관찰한다(`LaunchedEffect(Unit)` 의 stale closure 함정 회피 — EditorCanvas
 *   정본 관용구와 동형).
 * @param snackbarHostState 표출 대상 host state.
 */
@Composable
internal fun SaveFailureSnackbarEffect(
    savingState: SavingState,
    snackbarHostState: SnackbarHostState,
) {
    val currentState = rememberUpdatedState(savingState)
    LaunchedEffect(Unit) {
        snapshotFlow { currentState.value }
            .toSaveFailurePresentations()
            .collectLatest { presentation ->
                // 억제 기준선 — 화면에 떠 있는(또는 떠 있을) Show 를 낳은 확정 실패의 편집
                // 단위(failedVersion). 미확정 구간(Saving·1차 전이)에는 확정 판별자가 없으므로
                // 직전 확정값을 유지한다 — null 을 "억제 대상 없음" 으로 읽으면 같은 편집분의
                // 확정 착지가 억제를 뚫는다. 새 표출마다(= collectLatest 재진입마다) 다시
                // 초기화된다 — Hide 분기에서는 소비되지 않는다.
                val suppressionIdentities = snapshotFlow { saveFailureSuppressionIdentity(currentState.value) }
                var shownIdentity: Long? = null
                when (presentation) {
                    // 소거는 collectLatest 취소가 수행한다 — 이 분기는 "표출 블록을 떠난다"는
                    // 의미만 갖는다. 명시 dismiss 를 두지 않는 이유는 클래스 KDoc 참조.
                    SaveFailurePresentation.Hide -> Unit
                    is SaveFailurePresentation.Show -> while (true) {
                        // 표출 개시 캡처(sticky) — 상주 중 전진은 아래 tracker 가 담당한다(D22 —
                        // 억제 기준선의 표출 기간 추적).
                        shownIdentity = saveFailureSuppressionIdentity(currentState.value) ?: shownIdentity
                        // 상주 표출 — showSnackbar 는 dismiss(X·접근성 semantics) 또는 상류 신규
                        // 방출(collectLatest 취소)로만 반환한다. action 은 공유 host content 가
                        // hoist 위임을 직접 호출한다(클래스 KDoc "상주 표출" 참조) — 반환값은
                        // 소비하지 않는다. tracker 는 표출 기간 동안 착지하는 확정 판별자마다
                        // shownIdentity 를 전진시키고(null 무시 — sticky), dismiss 로 반환하면
                        // finally 가 tracker 를 끊는다(상류 취소면 구조적 동시성이 함께 끊는다).
                        coroutineScope {
                            val tracker = launch {
                                suppressionIdentities.collect { identity -> if (identity != null) shownIdentity = identity }
                            }
                            try {
                                snackbarHostState.showSnackbar(presentation.toSnackbarVisuals())
                            } finally {
                                tracker.cancel()
                            }
                        }
                        // dismiss — 기준선 = 표출 기간 동안 착지한 최신 확정 판별자(tracker 가
                        // 전진시킨 값). 같은 편집분의 실패에서는 재표출하지 않고, 새 편집분의
                        // 확정 실패가 착지하면 재무장한다.
                        val baseline = shownIdentity ?: suppressionIdentities.first { it != null }
                        shownIdentity = suppressionIdentities.first { it != null && it != baseline }
                    }
                }
            }
    }
}
