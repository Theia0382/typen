package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.presentation.logging.AndroidLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

private const val TAG = "AutoSaveEffect"

/**
 * Editor 자동 저장의 Compose 생명주기 어댑터.
 *
 * # 책임
 *
 * 트리거 구독 / debounce / 직렬화 / 저장 상태 생산은 전부
 * [EditorViewModel.autoSave] ([com.starpiece.docunote.application.autosave.AutoSaveController])
 * 가 소유한다. 본 컴포저블은 Compose 생명주기 이벤트(`ON_PAUSE` / `onDispose`)를
 * [com.starpiece.docunote.application.autosave.AutoSaveController.flushNow] 호출로 옮기는
 * 얇은 어댑터일 뿐이다.
 *
 * # 동작
 *
 * - `ON_PAUSE`: 그 자리(Main)에서 flush 를 예약해 편집 세션 저장소의 보유를 얻고
 *   ([com.starpiece.docunote.application.autosave.AutoSaveController.reserveFlush]), [applicationScope] 에
 *   `launch(NonCancellable)` 로 그 보유와 함께 flush 한 뒤 닫는다 — flush 가 ViewModel 정리(편집 화면 보유 닫기)보다 늦게
 *   시작해도 메모리에 없는 원본을 컨테이너에서 읽을 수 있다.
 * - `onDispose` (popBackStack / 화면 전환): `runBlocking(NonCancellable)` 로 flush — 화면이
 *   사라지는 시점이라 코루틴을 새로 띄울 수 없어 호출 스레드를 블로킹한다. 이 대기는 저장 잠금을
 *   먼저 쥔 쪽(루프 · ON_PAUSE flush · 수동 저장, 그 뒤의 Library 저장소 잠금 보유자)의 남은 작업으로
 *   끝난다 — 저장 사슬의 잠금 구간은 Main 을 요구하지 않는다(editor Spec §12.1). 그렇지 않으면
 *   보유자가 Main 으로 돌아오지 못해 이 대기가 영원히 끝나지 않는다.
 *
 * 두 경로 모두 `NonCancellable` 이다 — flush 는 화면 전환 크래시/ANR 을 피하기 위해 취소되지
 * 않아야 한다.
 *
 * @param editorViewModel [EditorViewModel.autoSave] 접근 경로
 * @param applicationScope `ON_PAUSE` flush 의 launch 대상 (Koin singleton)
 */
@Composable
fun AutoSaveEffect(
    editorViewModel: EditorViewModel,
    applicationScope: CoroutineScope,
) {
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, editorViewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                if (BuildConfig.DEBUG) {
                    AndroidLogger.debug(TAG, "ON_PAUSE flush")
                }
                // 예약은 지금(Main) 한다 — 늦게 시작한 flush 가 ViewModel 정리 뒤에도 편집 세션을 읽을 수 있게 보유를 미리 얻는다.
                val reserved = editorViewModel.autoSave.reserveFlush()
                applicationScope.launch(NonCancellable) {
                    try {
                        editorViewModel.autoSave.flushNow(reserved)
                    } finally {
                        reserved?.close()
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(editorViewModel) {
        onDispose {
            if (BuildConfig.DEBUG) {
                AndroidLogger.debug(TAG, "onDispose flush")
            }
            val startedAt = System.nanoTime()
            runBlocking(NonCancellable) {
                editorViewModel.autoSave.flushNow()
            }
            if (BuildConfig.DEBUG) {
                AndroidLogger.debug(TAG, "onDispose flush done blockedMs=${(System.nanoTime() - startedAt) / 1_000_000}")
            }
        }
    }
}
