package com.starpiece.docunote.presentation.compose.screens.editor

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.application.viewmodel.EditorViewModel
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
 * - `ON_PAUSE`: [applicationScope] 에 `launch(NonCancellable)` 로 flush.
 * - `onDispose` (popBackStack / 화면 전환): `runBlocking(NonCancellable)` 로 flush — 화면이
 *   사라지는 시점이라 코루틴을 새로 띄울 수 없어 호출 스레드를 블로킹한다.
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
                    Log.d(TAG, "ON_PAUSE flush")
                }
                applicationScope.launch(NonCancellable) {
                    editorViewModel.autoSave.flushNow()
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
                Log.d(TAG, "onDispose flush")
            }
            runBlocking(NonCancellable) {
                editorViewModel.autoSave.flushNow()
            }
        }
    }
}
