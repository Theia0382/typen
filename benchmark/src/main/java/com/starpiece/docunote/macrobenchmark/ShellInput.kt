package com.starpiece.docunote.macrobenchmark

import android.graphics.Point
import androidx.benchmark.macro.MacrobenchmarkScope

// adb `input` 셸 명령 조작 — 측정 블록 안에서 UiAutomation 셸로 실행한다. 실기기 검증이 adb 로 하는 조작과 같은 경로라
// 도구 종류(손가락 · 스타일러스)와 이벤트 간격이 실기기 검증 기록과 같다.

/** 손가락 끌기 — [durationMs] 동안 직선으로 옮긴다. */
internal fun MacrobenchmarkScope.swipe(from: Point, to: Point, durationMs: Long) {
    shell("input swipe ${from.x} ${from.y} ${to.x} ${to.y} $durationMs")
}

/** 스타일러스 끌기 — 도구 종류가 스타일러스로 보고된다(앱은 hit 와 무관하게 손글씨로 받는다). */
internal fun MacrobenchmarkScope.stylusSwipe(from: Point, to: Point, durationMs: Long) {
    shell("input stylus swipe ${from.x} ${from.y} ${to.x} ${to.y} $durationMs")
}

/** 단일 포인터 이벤트 하나 — [action] 은 `DOWN` · `MOVE` · `UP`. */
internal fun MacrobenchmarkScope.motion(action: String, at: Point) {
    require(action == "DOWN" || action == "MOVE" || action == "UP") { "알 수 없는 action: $action" }
    shell("input motionevent $action ${at.x} ${at.y}")
}

/** 손가락 탭. */
internal fun MacrobenchmarkScope.tap(at: Point) {
    shell("input tap ${at.x} ${at.y}")
}

/** 키 이벤트로 ASCII 문자열 입력 — 영숫자와 공백만 받는다(공백은 `%s` 로 넘긴다). */
internal fun MacrobenchmarkScope.text(ascii: String) {
    require(ascii.all { it.isLetterOrDigit() && it.code < 128 || it == ' ' }) { "영숫자 · 공백만: $ascii" }
    shell("input text ${ascii.replace(" ", "%s")}")
}

private fun MacrobenchmarkScope.shell(command: String) {
    device.executeShellCommand(command)
}
