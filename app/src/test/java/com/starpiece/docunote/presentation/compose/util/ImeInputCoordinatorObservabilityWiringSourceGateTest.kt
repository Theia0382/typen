package com.starpiece.docunote.presentation.compose.util

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * `ImeInputCoordinator` IME 계측 3좌석(I1 `onImeValueChange` 진입 · I2 `updateBuffer`
 * composition 전이 · I3 `finalizeComposingIfActive`/`resetBuffer` 호출 시점) + 기대 에코 상태
 * (`closedComposingText`/`expectedEcho`) 결선의 **결선** 소스 드리프트 게이트다.
 *
 * # 왜 소스 텍스트 게이트인가
 *
 * 세 좌석 모두 `Log.d`/`Log.w` + `BuildConfig.DEBUG` 조합이라 [KeyPathObservabilityWiringSourceGateTest]
 * 선례와 같은 이유로 JVM 단위 테스트가 값을 직접 재지 못한다(Android 프레임워크 의존).
 * `ShadowLog` 로 값을 재는 안은 결선 replica 에 가까워 채택하지 않았다 — 값 판정은 실기기
 * 로그가 소유한다. 이 게이트는 세 좌석이 실존하고 각 로그 문장이 `BuildConfig.DEBUG` 게이트
 * 안에 있으며, 원래 상태 변이 호출(`updateBuffer`/`notifyComposing`)과 기대 에코 상태 대입이
 * 그 게이트 **밖**에 남아 있는가만 잰다 — denylist 가 아니라 구조적 형태 매칭이므로 **약한
 * 증거**다.
 *
 * # 오라클 성격
 *
 * "좌석이 실존하고 DEBUG 게이트·태그·필드를 갖췄으며, 원래 상태 변이 호출과 기대 에코 상태
 * 대입이 게이트 밖에 남아 있는가" 만 재고 값·동작은 재지 않는다.
 *
 * # 게이트 종료 판정 — 중괄호 깊이 계수
 *
 * 게이트 본문의 로그 문장은 `${…}` 템플릿을 포함하므로, 게이트 시작 뒤 첫 `}` 문자를 게이트
 * 끝으로 보면 그 템플릿 자신의 닫는 `}` 에서 조기 종결된다(그 뒤에 오는 실 상태 변이 호출이
 * 항상 "게이트 밖" 으로 판정되는 항진 오라클이 된다). [closingBraceIndex] 는 `{`/`}` 깊이를
 * 계수해 게이트를 정확히 닫는 지점을 찾는다.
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
     * composition · old/new selection · diff 종류·길이 · 판정 결과 필드를 싣는
     * `Log.d(TAG, "onImeValueChange:` 채록이 있고, 실 `updateBuffer(newValue)` 호출은 게이트
     * **밖**에 남아 있다.
     */
    @Test
    fun onImeValueChangeSeatLogsWithinDebugGateAndUpdateBufferStaysOutside() {
        assertWithMessage(
            "ImeInputCoordinator 소스에서 onImeValueChange 안 BuildConfig.DEBUG 게이트 + " +
                "Log.d(TAG, \"onImeValueChange: ...) 채록에 oldLen/newLen/oldComposition/" +
                "newComposition/oldSelection/selection/diff/diffLen/verdict 필드가 모두 실려" +
                " 있는 형태를 찾지 못했다 — IME 값 변경 진입 계측 좌석(I1)이 결선되지 않았다"
        )
            .that(source)
            .containsMatch(
                """fun onImeValueChange\(newValue: TextFieldValue\)[\s\S]{0,400}?""" +
                    """if\s*\(\s*BuildConfig\.DEBUG\s*\)\s*\{[\s\S]{0,200}?""" +
                    """Log\.d\(\s*TAG,\s*"onImeValueChange:[\s\S]{0,100}?oldLen=""" +
                    """[\s\S]{0,200}?newLen=[\s\S]{0,200}?oldComposition=""" +
                    """[\s\S]{0,200}?newComposition=[\s\S]{0,200}?oldSelection=""" +
                    """[\s\S]{0,200}?selection=[\s\S]{0,200}?diff=""" +
                    """[\s\S]{0,200}?diffLen=[\s\S]{0,300}?verdict="""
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
     * 안에 buffer 길이·composing 여부(+ staging/무장 판정 결과)를 싣는
     * `Log.d(TAG, "finalizeComposingIfActive:` / `Log.d(TAG, "resetBuffer:` 채록이 있고, 실
     * `updateBuffer(` 대입은 각 게이트 **밖**에 남아 있다.
     */
    @Test
    fun finalizeAndResetSeatsLogWithinDebugGateAndUpdateBufferStaysOutside() {
        assertWithMessage(
            "ImeInputCoordinator 소스에서 finalizeComposingIfActive 안 BuildConfig.DEBUG 게이트 " +
                "+ Log.d(TAG, \"finalizeComposingIfActive: ...) 채록에 bufferLen/composing/staged" +
                " 필드가 실려 있는 형태를 찾지 못했다 — 재시작 조건 계측 좌석(I3 전반)이" +
                " 결선되지 않았다"
        )
            .that(source)
            .containsMatch(
                """fun finalizeComposingIfActive\(\)[\s\S]{0,400}?""" +
                    """if\s*\(\s*BuildConfig\.DEBUG\s*\)\s*\{[\s\S]{0,200}?""" +
                    """Log\.d\(\s*TAG,\s*"finalizeComposingIfActive:[\s\S]{0,100}?bufferLen=""" +
                    """[\s\S]{0,200}?composing=[\s\S]{0,200}?staged="""
            )

        assertWithMessage(
            "ImeInputCoordinator 소스에서 resetBuffer 안 BuildConfig.DEBUG 게이트 + " +
                "Log.d(TAG, \"resetBuffer: ...) 채록에 bufferLen/composing/clears/arms 필드가" +
                " 실려 있는 형태를 찾지 못했다 — 재시작 조건 계측 좌석(I3 후반)이 결선되지 않았다"
        )
            .that(source)
            .containsMatch(
                """fun resetBuffer\(\)[\s\S]{0,400}?""" +
                    """if\s*\(\s*BuildConfig\.DEBUG\s*\)\s*\{[\s\S]{0,200}?""" +
                    """Log\.d\(\s*TAG,\s*"resetBuffer:[\s\S]{0,100}?bufferLen=""" +
                    """[\s\S]{0,200}?composing=[\s\S]{0,200}?clears=[\s\S]{0,200}?arms="""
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
     * 기대 에코 상태(`closedComposingText`/`expectedEcho`) 대입은 release 빌드에서도 항상
     * 갱신돼야 하는 실 상태 변이다 — 소스 어디에서도 `BuildConfig.DEBUG` 게이트 안에 놓이면
     * release 빌드에서 억제 로직 자체가 죽는다. 파일 전체를 스캔해 두 필드의 대입 위치가 어느
     * DEBUG 게이트 구간(깊이 계수로 산출)에도 속하지 않음을 단언한다.
     */
    @Test
    fun echoTokenStateLivesOutsideDebugGate() {
        val gateSpans = allDebugGateSpans(source)
        assertWithMessage(
            "ImeInputCoordinator 소스에서 BuildConfig.DEBUG 게이트를 하나도 찾지 못했다"
        ).that(gateSpans).isNotEmpty()

        val assignmentPattern = Regex("""(closedComposingText|expectedEcho)\s*=[^=]""")
        val assignments = assignmentPattern.findAll(source).toList()
        assertWithMessage(
            "ImeInputCoordinator 소스에서 closedComposingText/expectedEcho 대입을 찾지 못했다 —" +
                " 기대 에코 상태 자체가 결선되지 않았다"
        ).that(assignments).isNotEmpty()

        for (assignment in assignments) {
            val index = assignment.range.first
            val insideGate = gateSpans.any { (start, end) -> index in start..end }
            assertWithMessage(
                "ImeInputCoordinator 소스의 \"${assignment.value.trim()}\" 대입(index=$index)이" +
                    " BuildConfig.DEBUG 게이트 안에 있다 — release 빌드에서 기대 에코 상태 갱신이" +
                    " 죽는다"
            ).that(insideGate).isFalse()
        }
    }

    /**
     * OG-6 — `Reject` 분기의 `IME value rejected:` 경고와 토큰 무장 상태 에코 불일치 분기의
     * `Expected echo mismatch:` 경고 두 `Log.w` 가 실제로 결선돼 있다. 두 warning 은 재발 방지의
     * 유일한 관측 채널이며 회귀 시 조용히 사라지므로 소스 게이트가 필요하다(§2.8 (vi)).
     */
    @Test
    fun warningsAreWiredForRejectAndEchoMismatch() {
        assertWithMessage(
            "ImeInputCoordinator 소스에서 Log.w(TAG, \"IME value rejected: 경고를 찾지 못했다 —" +
                " Reject 분기의 유일한 관측 채널이 사라졌다"
        )
            .that(source)
            .containsMatch(
                """Log\.w\(\s*TAG,\s*"IME value rejected:[\s\S]{0,50}?reason="""
            )

        assertWithMessage(
            "ImeInputCoordinator 소스에서 Log.w(TAG, \"Expected echo mismatch: 경고를 찾지 못했다" +
                " — 토큰 무장 상태 에코 불일치 분기의 유일한 관측 채널이 사라졌다"
        )
            .that(source)
            .containsMatch(
                """Log\.w\(\s*TAG,\s*"Expected echo mismatch:[\s\S]{0,50}?expectedLen="""
            )
    }

    /**
     * [source] 안의 모든 `if (BuildConfig.DEBUG) {` 게이트 구간을 (시작 인덱스, 깊이 계수로
     * 찾은 닫는 `}` 인덱스) 쌍으로 수집한다.
     */
    private fun allDebugGateSpans(text: String): List<Pair<Int, Int>> {
        val marker = "if (BuildConfig.DEBUG) {"
        val spans = mutableListOf<Pair<Int, Int>>()
        var searchFrom = 0
        while (true) {
            val start = text.indexOf(marker, searchFrom)
            if (start < 0) break
            val end = closingBraceIndex(text, start)
            spans += start to end
            searchFrom = end + 1
        }
        return spans
    }

    /**
     * 게이트 본문(`Log.d`/`Log.w` 호출 1개, 문자열 템플릿 `${…}` 포함)에는 `if (BuildConfig.DEBUG) {`
     * 자신 말고도 `{`/`}` 가 더 나오므로, 첫 `}` 를 게이트 끝으로 보면 템플릿 자신의 닫는 `}` 에서
     * 조기 종결된다 — 깊이를 계수해 실제로 게이트를 닫는 `}` 를 찾는다.
     */
    private fun closingBraceIndex(text: String, gateStart: Int): Int {
        val bodyStart = gateStart + "if (BuildConfig.DEBUG) {".length
        var depth = 1
        var i = bodyStart
        while (i < text.length && depth > 0) {
            when (text[i]) {
                '{' -> depth++
                '}' -> depth--
            }
            i++
        }
        return i - 1
    }

    private companion object {
        private const val IME_INPUT_COORDINATOR_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/util/ImeInputCoordinator.kt"
    }
}
