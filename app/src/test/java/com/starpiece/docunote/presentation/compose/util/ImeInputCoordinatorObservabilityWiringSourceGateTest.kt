package com.starpiece.docunote.presentation.compose.util

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * `ImeInputCoordinator` IME 계측 4좌석(I1 `onImeValueChange` 진입 · I2 `updateBuffer`
 * composition 전이 · I3 `finalizeComposingIfActive`/`resetBuffer` 호출 시점 · I4
 * `applyFormatToComposition` 조합 구간 서식 적용 판정) + 기대 에코 상태
 * (`closedComposingText`/`expectedEcho`) 결선의 **결선** 소스 드리프트 게이트다.
 *
 * # 왜 소스 텍스트 게이트인가
 *
 * 네 좌석 모두 `AndroidLogger.debug` + `BuildConfig.DEBUG` 조합이라 [KeyPathObservabilityWiringSourceGateTest]
 * 선례와 같은 이유로 JVM 단위 테스트가 값을 직접 재지 못한다(Android 프레임워크 의존).
 * `ShadowLog` 로 값을 재는 안은 결선 replica 에 가까워 채택하지 않았다 — 값 판정은 실기기
 * 로그가 소유한다. 이 게이트는 네 좌석이 실존하고 각 로그 문장이 `BuildConfig.DEBUG` 게이트
 * 안에 있으며, 원래 상태 변이 호출(`updateBuffer`/`notifyComposing`/조합 구간 서식 명령 `dispatch`)과
 * 기대 에코 상태 대입, 에코 불일치 · 값 거부 두 경고가
 * 그 게이트 **밖**에 남아 있는가만 잰다 — denylist 가 아니라 구조적 형태 매칭이므로 **약한
 * 증거**다.
 *
 * # 오라클 성격
 *
 * "좌석이 실존하고 DEBUG 게이트·태그·필드를 갖췄으며, 원래 상태 변이 호출과 기대 에코 상태
 * 대입 · 두 경고가 게이트 밖에 남아 있는가" 만 재고 값·동작은 재지 않는다.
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
     * `AndroidLogger.debug(TAG, "onImeValueChange:` 채록이 있고, 실 `updateBuffer(newValue)`/
     * `resyncBufferToModel(` 호출은 함수 안의 **모든** `BuildConfig.DEBUG` 게이트(단순 ·
     * 복합 조건 모두) 밖에 남아 있다 — "첫 게이트 뒤" 만 보면 그 뒤의 다른 게이트 안으로 상태 변이가
     * 들어가는 회귀를 놓친다.
     */
    @Test
    fun onImeValueChangeSeatLogsWithinDebugGateAndUpdateBufferStaysOutside() {
        assertWithMessage(
            "ImeInputCoordinator 소스에서 onImeValueChange 안 BuildConfig.DEBUG 게이트 + " +
                "AndroidLogger.debug(TAG, \"onImeValueChange: ...) 채록에 oldLen/newLen/oldComposition/" +
                "newComposition/oldSelection/selection/diff/diffLen/verdict 필드가 모두 실려" +
                " 있는 형태를 찾지 못했다 — IME 값 변경 진입 계측 좌석(I1)이 결선되지 않았다"
        )
            .that(source)
            .containsMatch(
                """fun onImeValueChange\(newValue: TextFieldValue\)[\s\S]{0,400}?""" +
                    """if\s*\(\s*BuildConfig\.DEBUG\s*\)\s*\{[\s\S]{0,200}?""" +
                    """AndroidLogger\.debug\(\s*TAG,\s*"onImeValueChange:[\s\S]{0,100}?oldLen=""" +
                    """[\s\S]{0,200}?newLen=[\s\S]{0,200}?oldComposition=""" +
                    """[\s\S]{0,200}?newComposition=[\s\S]{0,200}?oldSelection=""" +
                    """[\s\S]{0,200}?selection=[\s\S]{0,200}?diff=""" +
                    """[\s\S]{0,200}?diffLen=[\s\S]{0,300}?verdict="""
            )

        val fnStart = source.indexOf("fun onImeValueChange(newValue: TextFieldValue)")
        assertWithMessage("ImeInputCoordinator 소스에서 onImeValueChange 정의를 찾지 못했다")
            .that(fnStart).isAtLeast(0)

        val fnEnd = source.indexOf("fun finalizeComposingIfActive()", fnStart)
        assertWithMessage(
            "ImeInputCoordinator 소스에서 onImeValueChange 다음 함수(finalizeComposingIfActive)" +
                " 경계를 찾지 못했다 — 함수 범위를 한정할 수 없다"
        ).that(fnEnd).isAtLeast(fnStart)

        val gateSpansInFn = allDebugGateSpans(source).filter { (start, _) -> start in fnStart until fnEnd }
        assertWithMessage(
            "ImeInputCoordinator 소스의 onImeValueChange 안에서 BuildConfig.DEBUG 게이트를" +
                " 하나도 찾지 못했다"
        ).that(gateSpansInFn).isNotEmpty()

        val updateBufferIndex = source.indexOf("updateBuffer(newValue)", fnStart)
        assertWithMessage(
            "ImeInputCoordinator 소스의 onImeValueChange 에서 updateBuffer(newValue) 호출을" +
                " 찾지 못했다"
        ).that(updateBufferIndex).isAtLeast(fnStart)
        val updateBufferInsideGate = gateSpansInFn.any { (start, end) -> updateBufferIndex in start..end }
        assertWithMessage(
            "ImeInputCoordinator 소스의 onImeValueChange 에서 updateBuffer(newValue) 호출" +
                "(index=$updateBufferIndex)이 BuildConfig.DEBUG 게이트 안에 있다 — 실 버퍼 대입이" +
                " DEBUG 게이트 안으로 들어가면 release 빌드에서 IME 입력 전체가 죽는다"
        ).that(updateBufferInsideGate).isFalse()

        val resyncCallIndices = Regex("""resyncBufferToModel\(""").findAll(source)
            .map { it.range.first }
            .filter { it in fnStart until fnEnd }
            .toList()
        assertWithMessage(
            "ImeInputCoordinator 소스의 onImeValueChange 에서 resyncBufferToModel( 호출을 찾지" +
                " 못했다"
        ).that(resyncCallIndices).isNotEmpty()
        for (index in resyncCallIndices) {
            val insideGate = gateSpansInFn.any { (start, end) -> index in start..end }
            assertWithMessage(
                "ImeInputCoordinator 소스의 onImeValueChange 에서 resyncBufferToModel( 호출" +
                    "(index=$index)이 BuildConfig.DEBUG 게이트 안에 있다 — release 빌드에서 모델" +
                    " 관측 재동기가 죽는다"
            ).that(insideGate).isFalse()
        }
    }

    /**
     * I2 — `updateBuffer` composition 전이에서 `BuildConfig.DEBUG` 게이트 안에 전이 방향 ·
     * 통지 발화 여부를 싣는 `AndroidLogger.debug(TAG, "updateBuffer:` 채록이 있고, 실 `notifyComposing(...)`
     * 호출은 게이트 **밖**에 남아 있다.
     */
    @Test
    fun updateBufferSeatLogsWithinDebugGateAndNotifyComposingStaysOutside() {
        assertWithMessage(
            "ImeInputCoordinator 소스에서 updateBuffer 안 BuildConfig.DEBUG 게이트 + " +
                "AndroidLogger.debug(TAG, \"updateBuffer: ...) 채록에 transition/notifies 필드가 실려 있는" +
                " 형태를 찾지 못했다 — composition 전이 계측 좌석(I2)이 결선되지 않았다"
        )
            .that(source)
            .containsMatch(
                """fun updateBuffer\(newValue: TextFieldValue\)[\s\S]{0,400}?""" +
                    """if\s*\(\s*BuildConfig\.DEBUG\s*\)\s*\{[\s\S]{0,200}?""" +
                    """AndroidLogger\.debug\(\s*TAG,\s*"updateBuffer:[\s\S]{0,100}?transition=""" +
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
     * `AndroidLogger.debug(TAG, "finalizeComposingIfActive:` / `AndroidLogger.debug(TAG, "resetBuffer:` 채록이 있고, 실
     * `updateBuffer(` 대입은 각 게이트 **밖**에 남아 있다.
     */
    @Test
    fun finalizeAndResetSeatsLogWithinDebugGateAndUpdateBufferStaysOutside() {
        assertWithMessage(
            "ImeInputCoordinator 소스에서 finalizeComposingIfActive 안 BuildConfig.DEBUG 게이트 " +
                "+ AndroidLogger.debug(TAG, \"finalizeComposingIfActive: ...) 채록에 bufferLen/composing/staged" +
                " 필드가 실려 있는 형태를 찾지 못했다 — 재시작 조건 계측 좌석(I3 전반)이" +
                " 결선되지 않았다"
        )
            .that(source)
            .containsMatch(
                """fun finalizeComposingIfActive\(\)[\s\S]{0,400}?""" +
                    """if\s*\(\s*BuildConfig\.DEBUG\s*\)\s*\{[\s\S]{0,200}?""" +
                    """AndroidLogger\.debug\(\s*TAG,\s*"finalizeComposingIfActive:[\s\S]{0,100}?bufferLen=""" +
                    """[\s\S]{0,200}?composing=[\s\S]{0,200}?staged="""
            )

        assertWithMessage(
            "ImeInputCoordinator 소스에서 resetBuffer 안 BuildConfig.DEBUG 게이트 + " +
                "AndroidLogger.debug(TAG, \"resetBuffer: ...) 채록에 bufferLen/composing/clears/arms 필드가" +
                " 실려 있는 형태를 찾지 못했다 — 재시작 조건 계측 좌석(I3 후반)이 결선되지 않았다"
        )
            .that(source)
            .containsMatch(
                """fun resetBuffer\(\)[\s\S]{0,400}?""" +
                    """if\s*\(\s*BuildConfig\.DEBUG\s*\)\s*\{[\s\S]{0,200}?""" +
                    """AndroidLogger\.debug\(\s*TAG,\s*"resetBuffer:[\s\S]{0,100}?bufferLen=""" +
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
     * 기대 에코 상태(`closedComposingText`/`expectedEcho`)와 모델 관측 재기준선(`expectedModel`)
     * 대입은 release 빌드에서도 항상 갱신돼야 하는 실 상태 변이다 — 소스 어디에서도
     * `BuildConfig.DEBUG` 게이트(단순 · 복합 조건 모두) 안에 놓이면 release 빌드에서 억제
     * 로직·관측 재동기가 죽는다. 파일 전체를 스캔해 세 필드의 대입 위치가 어느 DEBUG 게이트
     * 구간(깊이 계수로 산출, [DEBUG_GATE_MARKER] 로 복합 조건 게이트까지 포함)에도 속하지
     * 않음을 단언한다.
     */
    @Test
    fun echoTokenStateLivesOutsideDebugGate() {
        val gateSpans = allDebugGateSpans(source)
        assertWithMessage(
            "ImeInputCoordinator 소스에서 BuildConfig.DEBUG 게이트를 하나도 찾지 못했다"
        ).that(gateSpans).isNotEmpty()

        val assignmentPattern = Regex("""(closedComposingText|expectedEcho|expectedModel)\s*=[^=]""")
        val assignments = assignmentPattern.findAll(source).toList()
        assertWithMessage(
            "ImeInputCoordinator 소스에서 closedComposingText/expectedEcho/expectedModel 대입을" +
                " 찾지 못했다 — 기대 에코 상태 또는 모델 관측 재기준선이 결선되지 않았다"
        ).that(assignments).isNotEmpty()

        for (assignment in assignments) {
            val index = assignment.range.first
            val insideGate = gateSpans.any { (start, end) -> index in start..end }
            assertWithMessage(
                "ImeInputCoordinator 소스의 \"${assignment.value.trim()}\" 대입(index=$index)이" +
                    " BuildConfig.DEBUG 게이트 안에 있다 — release 빌드에서 기대 에코 상태 또는" +
                    " 모델 관측 재기준선 갱신이 죽는다"
            ).that(insideGate).isFalse()
        }
    }

    /**
     * I4 — `applyFormatToComposition` 에서 `BuildConfig.DEBUG` 게이트 안에 적용 여부 · 구간 길이 ·
     * 불성립 사유를 가르는 입력(composition 구간 · buffer 길이 · 기대 상태 어긋남 · 버퍼 tail 불일치)을
     * 싣는 `AndroidLogger.debug(TAG, "applyFormatToComposition:` 채록이 있고, 실 조합 구간 서식 명령
     * `dispatch(EditorCommand.ApplyTextFormatToPrecedingText(` 호출은 함수 안의 모든 게이트 **밖**에
     * 남아 있다 — 게이트 안으로 들어가면 release 빌드에서 조합 중 서식 변경이 조합 구간에 닿지 않는다
     * (재기준선 `expectedModel` 대입은 [echoTokenStateLivesOutsideDebugGate] 가 파일 전체로 잰다).
     */
    @Test
    fun applyFormatToCompositionSeatLogsWithinDebugGateAndDispatchStaysOutside() {
        assertWithMessage(
            "ImeInputCoordinator 소스에서 applyFormatToComposition 안 BuildConfig.DEBUG 게이트 + " +
                "AndroidLogger.debug(TAG, \"applyFormatToComposition: ...) 채록에 applies/length/composition/bufferLen/" +
                "stale/tailMismatch 필드가 모두 실려 있는 형태를 찾지 못했다 — 조합 구간 서식 적용 계측" +
                " 좌석(I4)이 결선되지 않았다"
        )
            .that(source)
            .containsMatch(
                """fun applyFormatToComposition\(patch: TextFormatPatch\): Boolean[\s\S]{0,400}?""" +
                    """if\s*\(\s*BuildConfig\.DEBUG\s*\)\s*\{[\s\S]{0,200}?""" +
                    """AndroidLogger\.debug\(\s*TAG,\s*"applyFormatToComposition:[\s\S]{0,100}?applies=""" +
                    """[\s\S]{0,200}?length=[\s\S]{0,200}?composition=[\s\S]{0,200}?bufferLen=""" +
                    """[\s\S]{0,200}?stale=[\s\S]{0,200}?tailMismatch="""
            )

        val fnStart = source.indexOf("fun applyFormatToComposition(patch: TextFormatPatch): Boolean")
        assertWithMessage("ImeInputCoordinator 소스에서 applyFormatToComposition 정의를 찾지 못했다")
            .that(fnStart).isAtLeast(0)
        val fnEnd = source.indexOf("fun ", fnStart + 1)
        assertWithMessage(
            "ImeInputCoordinator 소스에서 applyFormatToComposition 다음 함수 경계를 찾지 못했다 —" +
                " 함수 범위를 한정할 수 없다"
        ).that(fnEnd).isGreaterThan(fnStart)

        val gateSpansInFn = allDebugGateSpans(source).filter { (start, _) -> start in fnStart until fnEnd }
        assertWithMessage(
            "ImeInputCoordinator 소스의 applyFormatToComposition 안에서 BuildConfig.DEBUG 게이트를" +
                " 하나도 찾지 못했다"
        ).that(gateSpansInFn).isNotEmpty()

        val dispatchIndex = source.indexOf("dispatch(EditorCommand.ApplyTextFormatToPrecedingText(", fnStart)
        assertWithMessage(
            "ImeInputCoordinator 소스의 applyFormatToComposition 에서" +
                " dispatch(EditorCommand.ApplyTextFormatToPrecedingText( 호출을 찾지 못했다"
        ).that(dispatchIndex).isAtLeast(fnStart)
        assertWithMessage(
            "ImeInputCoordinator 소스에서 dispatch(EditorCommand.ApplyTextFormatToPrecedingText( 호출" +
                "(index=$dispatchIndex)이 applyFormatToComposition 범위(끝=$fnEnd) 밖에 있다"
        ).that(dispatchIndex).isLessThan(fnEnd)
        val dispatchInsideGate = gateSpansInFn.any { (start, end) -> dispatchIndex in start..end }
        assertWithMessage(
            "ImeInputCoordinator 소스의 applyFormatToComposition 에서 조합 구간 서식 명령 dispatch" +
                "(index=$dispatchIndex)가 BuildConfig.DEBUG 게이트 안에 있다 — release 빌드에서 조합 중" +
                " 서식 변경이 조합 구간에 닿지 않는다"
        ).that(dispatchInsideGate).isFalse()
    }

    /**
     * OG-6 — `Reject` 분기의 `IME value rejected:` 경고와 토큰 무장 상태 에코 불일치 분기의
     * `Expected echo mismatch:` 경고 두 `AndroidLogger.warning` 이 실제로 결선돼 있고, 어느 `BuildConfig.DEBUG` 게이트
     * 안에도 없어 비디버그 빌드에서도 나간다. 두 warning 은 재발 방지의 유일한 관측 채널이며 회귀 시 조용히 사라지므로 소스 게이트가 필요하다(§2.8 (vi)).
     */
    @Test
    fun warningsAreWiredForRejectAndEchoMismatch() {
        assertWithMessage(
            "ImeInputCoordinator 소스에서 AndroidLogger.warning(TAG, \"IME value rejected: 경고를 찾지 못했다 —" +
                " Reject 분기의 유일한 관측 채널이 사라졌다"
        )
            .that(source)
            .containsMatch(
                """AndroidLogger\.warning\(\s*TAG,\s*"IME value rejected:[\s\S]{0,50}?reason="""
            )

        assertWithMessage(
            "ImeInputCoordinator 소스에서 AndroidLogger.warning(TAG, \"Expected echo mismatch: 경고를 찾지 못했다" +
                " — 토큰 무장 상태 에코 불일치 분기의 유일한 관측 채널이 사라졌다"
        )
            .that(source)
            .containsMatch(
                """AndroidLogger\.warning\(\s*TAG,\s*"Expected echo mismatch:[\s\S]{0,50}?expectedLen="""
            )

        val gateSpans = allDebugGateSpans(source)
        val gatedWarnings = listOf("IME value rejected:", "Expected echo mismatch:").filter { message ->
            val index = source.indexOf("\"$message")
            val insideBlockGate = gateSpans.any { (start, end) -> index in start..end }
            val braceLessGate = Regex(
                """if\s*\(\s*BuildConfig\.DEBUG\b[^)]*\)\s*AndroidLogger\.warning\(\s*TAG,\s*"${Regex.escape(message)}"""
            ).containsMatchIn(source)
            insideBlockGate || braceLessGate
        }
        assertWithMessage(
            "ImeInputCoordinator 소스에서 BuildConfig.DEBUG 게이트(블록 · 중괄호 없는 한 문장) 안에 있는 경고 —" +
                " 경고는 출력 판정이 수준으로 정하므로 비디버그 빌드에서도 나가야 한다"
        ).that(gatedWarnings).isEmpty()
    }

    /**
     * [source] 안의 모든 `if (BuildConfig.DEBUG) {` / `if (BuildConfig.DEBUG && <조건>) {` 형
     * 게이트 구간을 (시작 인덱스, 깊이 계수로 찾은 닫는 `}` 인덱스) 쌍으로 수집한다.
     * `BuildConfig.DEBUG` 뒤에 `&&` 로 이어지는 추가 조건이 있어도 같은 게이트로 인식한다 —
     * [DEBUG_GATE_MARKER] 가 조건절 전체(`)` 까지)를 느슨하게 매칭한다.
     */
    private fun allDebugGateSpans(text: String): List<Pair<Int, Int>> =
        DEBUG_GATE_MARKER.findAll(text).map { match ->
            val start = match.range.first
            start to closingBraceIndex(text, start)
        }.toList()

    /**
     * 게이트 본문(`AndroidLogger.debug` 호출 1개, 문자열 템플릿 `${…}` 포함)에는 `if (BuildConfig.DEBUG) {`
     * 자신 말고도 `{`/`}` 가 더 나오므로, 첫 `}` 를 게이트 끝으로 보면 템플릿 자신의 닫는 `}` 에서
     * 조기 종결된다 — 깊이를 계수해 실제로 게이트를 닫는 `}` 를 찾는다. 문자열 리터럴 안의 `"..."`
     * 구간(이스케이프 포함)은 깊이 계수에서 건너뛴다 — 로그 문면에 홀로 선 `{`/`}` 가 섞여도
     * 오탐(조기 종결·미종결)이 나지 않는다. [gateStart] 는 게이트를 여는 `{` 앞 어느 지점이든
     * 받는다 — 첫 `{` 를 [String.indexOf] 로 찾아 본문 시작으로 삼는다.
     */
    private fun closingBraceIndex(text: String, gateStart: Int): Int {
        var bodyStart = text.indexOf('{', gateStart)
        assertWithMessage(
            "ImeInputCoordinator 소스에서 index=$gateStart 이후 게이트를 여는 { 를 찾지 못했다"
        ).that(bodyStart).isAtLeast(0)
        bodyStart += 1
        var depth = 1
        var i = bodyStart
        var inString = false
        while (i < text.length && depth > 0) {
            val c = text[i]
            if (inString) {
                when (c) {
                    '\\' -> i++ // 이스케이프 — 다음 문자도 리터럴 안이므로 함께 건너뛴다.
                    '"' -> inString = false
                }
            } else {
                when (c) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> depth--
                }
            }
            i++
        }
        return i - 1
    }

    private companion object {
        private const val IME_INPUT_COORDINATOR_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/util/ImeInputCoordinator.kt"

        /**
         * `if (BuildConfig.DEBUG) { ... }` 뿐 아니라 `if (BuildConfig.DEBUG && <조건>) { ... }`
         * 형 복합 게이트도 잡는 게이트 시작 매처 — `BuildConfig.DEBUG` 뒤 `)` 까지의 조건절
         * 내용은 구분하지 않는다(단어 경계로 `DEBUG` 뒤 우연한 다른 식별자 접두 매칭만 막는다).
         */
        private val DEBUG_GATE_MARKER = Regex("""if\s*\(\s*BuildConfig\.DEBUG\b[^)]*\)\s*\{""")
    }
}
