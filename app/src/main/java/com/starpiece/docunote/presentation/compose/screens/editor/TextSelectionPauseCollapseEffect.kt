package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.presentation.logging.AndroidLogger

private const val TAG = "TextSelectionPauseCollapseEffect"

/**
 * 앱이 백그라운드로 전환될 때 활성 텍스트 selection · Caret 신호를 소거하는 어댑터.
 *
 * # 책임
 *
 * `ON_PAUSE` Compose 생명주기 이벤트를 [EditorViewModel.collapseSelectionIfActive] 호출로
 * 옮기는 얇은 어댑터다 — 대상은 텍스트 selection·텍스트 컨텍스트 메뉴 한정이며,
 * [EditorViewModel.collapseSelectionIfActive] 자체가 element 상태를 건드리지 않으므로
 * element 선택·핸들·element 메뉴는 pause 를 넘어 유지된다.
 *
 * # 동작
 *
 * `ON_PAUSE`: [EditorViewModel.collapseSelectionIfActive] 를 동기 호출한다. `dispatch` 가
 * pause 반환 전에 착지하는 근거는 두 전제다 — (1) `viewModelScope` 의 디스패처가
 * `Dispatchers.Main.immediate` 라 이미 main 스레드인 호출은 undispatched 로 시작한다,
 * (2) `dispatch` 본문에 suspension point 가 없다. 둘 중 하나라도 깨지면 이 착지 보장이
 * 사라진다.
 *
 * @param editorViewModel [EditorViewModel.collapseSelectionIfActive] 접근 경로
 */
@Composable
fun TextSelectionPauseCollapseEffect(editorViewModel: EditorViewModel) {
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, editorViewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                if (BuildConfig.DEBUG) {
                    AndroidLogger.debug(
                        TAG,
                        "selLifecycle trigger=pause collapsedBefore=${editorViewModel.selection.value.isCollapsed}"
                    )
                }
                editorViewModel.collapseSelectionIfActive()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
}
