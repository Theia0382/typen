package com.starpiece.docunote.testing.compose

import android.view.KeyEvent as NativeKeyEvent
import androidx.compose.ui.input.key.KeyEvent

/**
 * Robolectric 키 주입 하네스(`performKeyPress` 실 노드 경유 / `handleEditorPreviewKey` 직접
 * 호출) 공용 [KeyEvent] 팩토리 — `ACTION_DOWN`/`ACTION_UP` 을 감싼 최소 생성자 호출이다.
 *
 * `downTime`/`eventTime`/`repeat` 는 0 고정이다 — 소비하는 하네스 어느 쪽도 이 값을
 * 관측하지 않으므로(키코드·메타 상태·액션 종류만이 판정 대상) 임의 리터럴을 두지 않는다.
 */
fun keyDown(keyCode: Int, metaState: Int = 0): KeyEvent = KeyEvent(
    NativeKeyEvent(
        /* downTime */ 0L,
        /* eventTime */ 0L,
        NativeKeyEvent.ACTION_DOWN,
        keyCode,
        /* repeat */ 0,
        metaState,
    )
)

/** [keyDown] 과 동형이되 `ACTION_UP` — 동일 타건의 KeyUp 이중 사상 부재를 확인하는 가드용. */
fun keyUp(keyCode: Int, metaState: Int = 0): KeyEvent = KeyEvent(
    NativeKeyEvent(
        /* downTime */ 0L,
        /* eventTime */ 0L,
        NativeKeyEvent.ACTION_UP,
        keyCode,
        /* repeat */ 0,
        metaState,
    )
)
