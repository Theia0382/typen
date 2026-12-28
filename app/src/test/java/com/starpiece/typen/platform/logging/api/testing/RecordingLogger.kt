package com.starpiece.typen.platform.logging.api.testing

import com.starpiece.typen.platform.logging.api.Logger

/**
 * [Logger] 채록 fake — 단위 테스트가 로그로만 드러나는 동작(폴백 발동 · 무변동 등)을 검증할 때 사용하는 저장소 전역
 * 단일 위치.
 *
 * # 책임 범위
 *
 * `warning` / `debug` 호출만 채록한다 — 소비 경로가 이 둘뿐이고, 다른 레벨(`verbose`/`info`/
 * `error`)은 소비자가 없어 no-op 으로 둔다(YAGNI). 새 소비자가 다른 레벨을 관측해야 하면 그
 * 레벨의 채록을 여기 추가한다 — 파일별 중복 fake 신설 금지.
 */
class RecordingLogger : Logger {

    /**
     * `warning` 호출 1건 — 단위 테스트가 tag / message 를 검증할 때 사용.
     */
    data class WarningCall(val tag: String, val message: String)

    /**
     * `debug` 호출 1건 — 단위 테스트가 tag / message 를 검증할 때 사용.
     */
    data class DebugCall(val tag: String, val message: String)

    /**
     * `warning` 호출 기록 — 단위 테스트가 verify 시 사용.
     */
    val warnings: MutableList<WarningCall> = mutableListOf()

    /**
     * `debug` 호출 기록 — 단위 테스트가 verify 시 사용.
     */
    val debugs: MutableList<DebugCall> = mutableListOf()

    override fun verbose(tag: String, message: String) {}

    override fun debug(tag: String, message: String, throwable: Throwable?) {
        debugs += DebugCall(tag, message)
    }

    override fun info(tag: String, message: String) {}

    override fun warning(tag: String, message: String, throwable: Throwable?) {
        warnings += WarningCall(tag, message)
    }

    override fun error(tag: String, message: String, throwable: Throwable?) {}
}
