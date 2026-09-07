package com.starpiece.docunote.presentation.compose.util

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * `ImeInputCoordinator` IME 계측 3좌석(I1 `onImeValueChange` 진입 · I2 `updateBuffer`
 * composition 전이 · I3 `finalizeComposingIfActive`/`resetBuffer` 호출 시점)의 **결선**
 * 소스 드리프트 게이트다.
 *
 * # 왜 소스 텍스트 게이트인가
 *
 * 세 좌석 모두 `Log.d` + `BuildConfig.DEBUG` 조합이라 [KeyPathObservabilityWiringSourceGateTest]
 * 선례와 같은 이유로 JVM 단위 테스트가 값을 직접 재지 못한다(Android 프레임워크 의존).
 * `ShadowLog` 로 값을 재는 안은 결선 replica 에 가까워 채택하지 않았다 — 값 판정은 실기기
 * 로그가 소유한다. 이 게이트는 세 좌석이 실존하고 각 로그 문장이 `BuildConfig.DEBUG` 게이트
 * 안에 있으며, 원래 상태 변이 호출(`updateBuffer`/`notifyComposing`)이 그 게이트 **밖**에
 * 남아 있는가만 잰다 — denylist 가 아니라 구조적 형태 매칭이므로 **약한 증거**다.
 *
 * # 오라클 성격
 *
 * "좌석이 실존하고 DEBUG 게이트·태그·필드를 갖췄으며, 원래 상태 변이 호출이 게이트 밖에
 * 남아 있는가" 만 재고 값·동작은 재지 않는다.
 */
class ImeInputCoordinatorObservabilityWiringSourceGateTest {

    private val source: String by lazy { File(IME_INPUT_COORDINATOR_SOURCE_PATH).readText() }

    /** 태그가 "ImeInputCoordinator" 로 고정돼 있다(242 의 "EditorScreen" 계측과 분리). */
    @Test
    fun tagIsFixedToImeInputCoordinator() {
        assertWithMessage(
            "ImeInputCoordinator 소스에서 private const val TAG = \"ImeInputCoordinator\" 상수를" +
                " 찾지 못했다 — 계측 태그가 고정돼 있지 않다"
        )
            .that(source)
            .containsMatch("""private const val TAG\s*=\s*"ImeInputCoordinator"""")
    }

    /**
     * I1 — `onImeValueChange` 진입에서 `BuildConfig.DEBUG` 게이트 안에 old/new 길이 ·
     * composition · selection · diff 종류·길이 · 에코 판별 필드를 싣는 `Log.d(TAG, "onImeValueChange:` 채록이
     * 있고, 실 `updateBuffer(newValue)` 호출은 게이트 **밖**에 남아 있다.
     */
    @Test
    fun onImeValueChangeSeatLogsWithinDebugGateAndUpdateBufferStaysOutside() {
        assertWithMessage(
            "ImeInputCoordinator 소스에서 onImeValueChange 안 BuildConfig.DEBUG 게이트 + " +
                "Log.d(TAG, \"onImeValueChange: ...) 채록에 oldLen/newLen/oldComposition/" +
                "newComposition/selection/diff/diffLen/echoOfLastFinalize 필드가 모두 실려 있는" +
                " 형태를 찾지 못했다 — IME 값 변경 진입 계측 좌석(I1)이 결선되지 않았다"
        )
            .that(source)
            .containsMatch(
                """fun onImeValueChange\(newValue: TextFieldValue\)[\s\S]{0,400}?""" +
                    """if\s*\(\s*BuildConfig\.DEBUG\s*\)\s*\{[\s\S]{0,200}?""" +
                    """Log\.d\(\s*TAG,\s*"onImeValueChange:[\s\S]{0,100}?oldLen=""" +
                    """[\s\S]{0,200}?newLen=[\s\S]{0,200}?oldComposition=""" +
                    """[\s\S]{0,200}?newComposition=[\s\S]{0,200}?selection=""" +
                    """[\s\S]{0,200}?diff=[\s\S]{0,200}?diffLen=""" +
                    """[\s\S]{0,300}?echoOfLastFinalize="""
            )

        val fnStart = source.indexOf("fun onImeValueChange(newValue: TextFieldValue)")
        assertWithMessage("ImeInputCoordinator 소스에서 onImeValueChange 정의를 찾지 못했다")
            .that(fnStart).isAtLeast(0)

        val gateStart = source.indexOf("if (BuildConfig.DEBUG) {", fnStart)
        assertWithMessage(
            "ImeInputCoordinator 소스의 onImeValueChange 안에서 if (BuildConfig.DEBUG) { 게이트를" +
                " 찾지 못했다"
        ).that(gateStart).isAtLeast(fnStart)

        val gateEnd = closingBraceIndex(source, gateStart)
        assertWithMessage("ImeInputCoordinator 소스에서 DEBUG 게이트를 닫는 } 를 찾지 못했다")
            .that(gateEnd).isAtLeast(gateStart)

        val updateBufferIndex = source.indexOf("updateBuffer(newValue)", gateEnd)
        assertWithMessage(
            "ImeInputCoordinator 소스의 onImeValueChange 에서 updateBuffer(newValue) 호출을" +
                " BuildConfig.DEBUG 게이트를 닫는 } 뒤에서 찾지 못했다 — 실 버퍼 대입이 DEBUG" +
                " 게이트 안으로 들어가면 release 빌드에서 IME 입력 전체가 죽는다"
        ).that(updateBufferIndex).isAtLeast(gateEnd)
    }

    /**
     * I2 — `updateBuffer` composition 전이에서 `BuildConfig.DEBUG` 게이트 안에 전이 방향 ·
     * 통지 발화 여부를 싣는 `Log.d(TAG, "updateBuffer:` 채록이 있고, 실 `notifyComposing(...)`
     * 호출은 게이트 **밖**에 남아 있다.
     */
    @Test
    fun updateBufferSeatLogsWithinDebugGateAndNotifyComposingStaysOutside() {
        assertWithMessage(
            "ImeInputCoordinator 소스에서 updateBuffer 안 BuildConfig.DEBUG 게이트 + " +
                "Log.d(TAG, \"updateBuffer: ...) 채록에 transition/notifies 필드가 실려 있는" +
                " 형태를 찾지 못했다 — composition 전이 계측 좌석(I2)이 결선되지 않았다"
        )
            .that(source)
            .containsMatch(
                """fun updateBuffer\(newValue: TextFieldValue\)[\s\S]{0,400}?""" +
                    """if\s*\(\s*BuildConfig\.DEBUG\s*\)\s*\{[\s\S]{0,200}?""" +
                    """Log\.d\(\s*TAG,\s*"updateBuffer:[\s\S]{0,100}?transition=""" +
                    """[\s\S]{0,200}?notifies="""
            )

        val fnStart = source.indexOf("private fun updateBuffer(newValue: TextFieldValue)")
        assertWithMessage("ImeInputCoordinator 소스에서 updateBuffer 정의를 찾지 못했다")
            .that(fnStart).isAtLeast(0)

        val gateStart = source.indexOf("if (BuildConfig.DEBUG) {", fnStart)
        assertWithMessage(
            "ImeInputCoordinator 소스의 updateBuffer 안에서 if (BuildConfig.DEBUG) { 게이트를" +
                " 찾지 못했다"
        ).that(gateStart).isAtLeast(fnStart)

        val gateEnd = closingBraceIndex(source, gateStart)
        assertWithMessage("ImeInputCoordinator 소스에서 DEBUG 게이트를 닫는 } 를 찾지 못했다")
            .that(gateEnd).isAtLeast(gateStart)

        val notifyIndex = source.indexOf("notifyComposing(isComposing)", gateEnd)
        assertWithMessage(
            "ImeInputCoordinator 소스의 updateBuffer 에서 notifyComposing(isComposing) 호출을" +
                " BuildConfig.DEBUG 게이트를 닫는 } 뒤에서 찾지 못했다 — 실 전이 통지가 DEBUG" +
                " 게이트 안으로 들어가면 release 빌드에서 undo group 통지가 죽는다"
        ).that(notifyIndex).isAtLeast(gateEnd)
    }

    /**
     * I3 — `finalizeComposingIfActive` / `resetBuffer` 호출 시점에 `BuildConfig.DEBUG` 게이트
     * 안에 buffer 길이·composing 여부를 싣는 `Log.d(TAG, "finalizeComposingIfActive:` /
     * `Log.d(TAG, "resetBuffer:` 채록이 있고, 실 `updateBuffer(` 대입은 각 게이트 **밖**에
     * 남아 있다.
     */
    @Test
    fun finalizeAndResetSeatsLogWithinDebugGateAndUpdateBufferStaysOutside() {
        assertWithMessage(
            "ImeInputCoordinator 소스에서 finalizeComposingIfActive 안 BuildConfig.DEBUG 게이트 " +
                "+ Log.d(TAG, \"finalizeComposingIfActive: ...) 채록에 bufferLen/composing 필드가" +
                " 실려 있는 형태를 찾지 못했다 — 재시작 조건 계측 좌석(I3 전반)이 결선되지 않았다"
        )
            .that(source)
            .containsMatch(
                """fun finalizeComposingIfActive\(\)[\s\S]{0,400}?""" +
                    """if\s*\(\s*BuildConfig\.DEBUG\s*\)\s*\{[\s\S]{0,200}?""" +
                    """Log\.d\(\s*TAG,\s*"finalizeComposingIfActive:[\s\S]{0,100}?bufferLen=""" +
                    """[\s\S]{0,200}?composing="""
            )

        assertWithMessage(
            "ImeInputCoordinator 소스에서 resetBuffer 안 BuildConfig.DEBUG 게이트 + " +
                "Log.d(TAG, \"resetBuffer: ...) 채록에 bufferLen/composing 필드가 실려 있는 형태를" +
                " 찾지 못했다 — 재시작 조건 계측 좌석(I3 후반)이 결선되지 않았다"
        )
            .that(source)
            .containsMatch(
                """fun resetBuffer\(\)[\s\S]{0,400}?""" +
                    """if\s*\(\s*BuildConfig\.DEBUG\s*\)\s*\{[\s\S]{0,200}?""" +
                    """Log\.d\(\s*TAG,\s*"resetBuffer:[\s\S]{0,100}?bufferLen=""" +
                    """[\s\S]{0,200}?composing="""
            )

        val resetFnStart = source.indexOf("fun resetBuffer()")
        assertWithMessage("ImeInputCoordinator 소스에서 resetBuffer 정의를 찾지 못했다")
            .that(resetFnStart).isAtLeast(0)

        val resetGateStart = source.indexOf("if (BuildConfig.DEBUG) {", resetFnStart)
        assertWithMessage(
            "ImeInputCoordinator 소스의 resetBuffer 안에서 if (BuildConfig.DEBUG) { 게이트를" +
                " 찾지 못했다"
        ).that(resetGateStart).isAtLeast(resetFnStart)

        val resetGateEnd = closingBraceIndex(source, resetGateStart)
        val resetUpdateBufferIndex = source.indexOf("updateBuffer(TextFieldValue(\"\"))", resetGateEnd)
        assertWithMessage(
            "ImeInputCoordinator 소스의 resetBuffer 에서 updateBuffer(TextFieldValue(\"\")) 호출을" +
                " BuildConfig.DEBUG 게이트를 닫는 } 뒤에서 찾지 못했다 — 실 buffer 리셋이 DEBUG" +
                " 게이트 안으로 들어가면 release 빌드에서 reset 자체가 죽는다"
        ).that(resetUpdateBufferIndex).isAtLeast(resetGateEnd)
    }

    /**
     * 게이트 본문(단일 Log.d 호출)에는 중첩 "{" 가 없으므로 게이트 시작 뒤 첫 "}" 가 게이트를
     * 닫는다 — [KeyPathObservabilityWiringSourceGateTest.keyDispatchCallIsOutsideDebugGate]
     * 와 같은 관용구.
     */
    private fun closingBraceIndex(text: String, gateStart: Int): Int {
        val bodyStart = gateStart + "if (BuildConfig.DEBUG) {".length
        return text.indexOf("}", bodyStart)
    }

    private companion object {
        private const val IME_INPUT_COORDINATOR_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/util/ImeInputCoordinator.kt"
    }
}
