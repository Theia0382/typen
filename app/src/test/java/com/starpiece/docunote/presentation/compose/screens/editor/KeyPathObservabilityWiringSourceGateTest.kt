package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 키 경로 계측 3좌석(⑴ 키 dispatch · ⑷ re-layout 채택 · ⑸ caret 해상 hoist
 *   (EditorCanvas))의 **결선** 소스 드리프트 게이트다.
 *
 * # 왜 소스 텍스트 게이트인가
 *
 * 세 좌석 모두 `AndroidLogger.debug` + `BuildConfig.DEBUG` 조합으로 실제 값을 재는 도메인 채록(`logger.debug`
 * 경유, `EditorEngineImplKeyMoveObservabilityTest`·`LayoutEngineImplVerticalNeighborObservabilityTest`
 * 가 봉인)과 달리 Compose 결선 지점(콜백 lambda·`DisposableEffect`·`remember` 블록)이라 Android
 * 프레임워크 의존 없이는 JVM 단위 테스트로 직접 기동해 **값**을 재지 못한다. `ShadowLog` 로
 * 값을 재는 안은 결선 replica 에 가까워 채택하지 않았다 — 값 판정은 실기기 로그가 소유한다.
 * 이 게이트는 세 좌석이 실존하고, 각 로그 문장이 `BuildConfig.DEBUG` 게이트 안에 있으며,
 * 세대 식별 `identityHex(` 를 싣는 좌석(⑷·⑸)이 실제로 그것을 소비하는가만 잰다 — denylist 가
 * 아니라 구조적 형태 매칭이므로 **약한 증거**다. 좌석 ⑴ 은 추가로, 실제 `dispatch` 호출이
 * `BuildConfig.DEBUG` 게이트 **밖**에 있는가도 잰다 — 채록만 게이트 안에 남기고 원래 동작을
 * 실수로 게이트 안에 가두는(release 빌드에서 키 입력 전체가 죽는) 회귀를 값 오라클 없이
 * 소스 인덱스만으로 잡기 위함이다.
 *
 * # 오라클 성격
 *
 * "좌석이 실존하고 DEBUG 게이트·태그·세대 식별자를 갖췄는가" 만 재고 값·동작은 재지 않는다.
 */
class KeyPathObservabilityWiringSourceGateTest {

    private val editorScreenSource: String by lazy { File(EDITOR_SCREEN_SOURCE_PATH).readText() }
    private val editorScreenHostSource: String by lazy { File(EDITOR_SCREEN_HOST_SOURCE_PATH).readText() }
    private val editorCanvasSource: String by lazy { File(EDITOR_CANVAS_SOURCE_PATH).readText() }

    /**
     * ⑴ `EditorScreen.kt` — `onCommand` 결선 lambda 안에 `BuildConfig.DEBUG` 게이트로 감싼
     * `AndroidLogger.debug(EDITOR_SCREEN_LOG_TAG, "Key dispatched: …")` 채록, 그리고 그 태그 상수의 값이 로그 앵커 태그 `"EditorScreen"` 이다.
     */
    @Test
    fun keyDispatchSeatLogsWithinOnCommandLambda() {
        assertWithMessage(
            "EditorScreen 소스에서 onCommand 결선 lambda 안 BuildConfig.DEBUG 게이트 + " +
                "AndroidLogger.debug(EDITOR_SCREEN_LOG_TAG, \"Key dispatched: …\") 채록 뒤 원래 dispatch 결선" +
                "(editorViewModel.dispatch(command))이 보존된 형태를 찾지 못했다 — 키 dispatch " +
                "계측 좌석(⑴)이 결선되지 않았거나 DEBUG 게이트 밖으로 벗어났거나, 채록만 남고 실제" +
                " dispatch 호출을 잃었다"
        )
            .that(editorScreenSource)
            .containsMatch(
                """onCommand\s*=\s*\{\s*command\s*->\s*if\s*\(\s*BuildConfig\.DEBUG\s*\)\s*\{""" +
                    """\s*AndroidLogger\.debug\(\s*EDITOR_SCREEN_LOG_TAG,\s*"Key dispatched""" +
                    """[\s\S]{0,400}?editorViewModel\.dispatch\(\s*command\s*\)"""
            )

        assertWithMessage(
            "EditorScreen 소스에서 internal const val EDITOR_SCREEN_LOG_TAG = \"EditorScreen\" 선언을 찾지 못했다 —" +
                " 편집 화면 로그 태그가 실기기 검증 로그 앵커의 태그와 갈렸다"
        )
            .that(editorScreenSource)
            .containsMatch("""(?m)^internal const val EDITOR_SCREEN_LOG_TAG = "EditorScreen"$""")
    }

    /**
     * ⑴′ `EditorScreen.kt` — onCommand 결선에서 `editorViewModel.dispatch(command)` 호출이
     * `BuildConfig.DEBUG` 게이트 **밖**에 있다.
     *
     * [keyDispatchSeatLogsWithinOnCommandLambda] 는 채록과 dispatch 가 같은 lambda 안에서
     * 순서대로 나타나는가만 잰다 — 중괄호 하나만 옮겨 dispatch 호출문 자체를
     * `if (BuildConfig.DEBUG) { … }` 안으로 넣어도 그 정규식은 여전히 매치한다. 그 회귀는
     * release 빌드에서 하드웨어 키 입력 전체를 죽이면서 단위 테스트는 GREEN 을 유지한다. 이
     * 술어는 DEBUG 게이트를 닫는 `}` 의 소스 인덱스가 dispatch 호출보다 앞섬을 별도로 확인해
     * 그 회귀를 잡는다.
     */
    @Test
    fun keyDispatchCallIsOutsideDebugGate() {
        val onCommandStart = editorScreenSource.indexOf("onCommand = { command ->")
        assertWithMessage("EditorScreen 소스에서 onCommand = { command -> 결선을 찾지 못했다")
            .that(onCommandStart).isAtLeast(0)

        val debugGateStart = editorScreenSource.indexOf("if (BuildConfig.DEBUG) {", onCommandStart)
        assertWithMessage(
            "EditorScreen 소스의 onCommand 결선 안에서 if (BuildConfig.DEBUG) { 게이트를 찾지 못했다"
        ).that(debugGateStart).isAtLeast(onCommandStart)

        val debugGateBodyStart = debugGateStart + "if (BuildConfig.DEBUG) {".length
        // 게이트 본문(AndroidLogger.debug 채록)에는 중첩 "{" 가 없으므로 그 뒤 첫 "}" 가 게이트를 닫는다.
        val debugGateEnd = editorScreenSource.indexOf("}", debugGateBodyStart)
        assertWithMessage(
            "EditorScreen 소스에서 BuildConfig.DEBUG 게이트를 닫는 } 를 찾지 못했다"
        ).that(debugGateEnd).isAtLeast(debugGateBodyStart)

        val dispatchIndex = editorScreenSource.indexOf("editorViewModel.dispatch(command)", debugGateEnd)
        assertWithMessage(
            "EditorScreen 소스의 onCommand 결선에서 editorViewModel.dispatch(command) 호출을" +
                " BuildConfig.DEBUG 게이트를 닫는 } 뒤에서 찾지 못했다 — dispatch 호출이 DEBUG" +
                " 게이트 안으로 들어가면 release 빌드에서 하드웨어 키 입력 전체가 죽는다"
        ).that(dispatchIndex).isAtLeast(debugGateEnd)
    }

    /** ⑷ `EditorScreenHost.kt` — 재-layout 채택 직후 `BuildConfig.DEBUG` 게이트로 감싼 `"adoptRelayout:"` 채록이 `identityHex(` 를 싣는다. */
    @Test
    fun relayoutAdoptionSeatLogsGenerationIdentity() {
        assertWithMessage(
            "EditorScreenHost 소스에서 BuildConfig.DEBUG 게이트 안 \"adoptRelayout:\" 채록이 " +
                "identityHex( 를 싣는 결선을 찾지 못했다 — 재-layout 채택 계측 좌석(⑷)이 세대 " +
                "식별자를 남기지 않는다"
        )
            .that(editorScreenHostSource)
            .containsMatch(
                """if\s*\(\s*BuildConfig\.DEBUG\s*\)\s*\{\s*AndroidLogger\.debug\(TAG,\s*"adoptRelayout:""" +
                    """[^\n]*identityHex\("""
            )

        assertWithMessage(
            "EditorScreenHost 소스의 identityHex( 출현 수가 1건이 아니다 — 폭 제한 매칭이" +
                " 우연한 다른 identityHex( 호출에 걸릴 여지를 배제하기 위한 보강 단언이다"
        )
            .that(Regex(Regex.escape("identityHex(")).findAll(editorScreenHostSource).count())
            .isEqualTo(1)
    }

    /** ⑸ `EditorCanvas.kt` — caret 해상 hoist `.also` 채록이 `BuildConfig.DEBUG` 게이트 안에서 `AndroidLogger.debug(EDITOR_CANVAS_LOG_TAG, …)` 와 `identityHex(` 를 함께 싣는다. */
    @Test
    fun caretResolveHoistSeatLogsGenerationIdentity() {
        assertWithMessage(
            "EditorCanvas 소스에서 BuildConfig.DEBUG 게이트 안 AndroidLogger.debug(EDITOR_CANVAS_LOG_TAG, …) 채록이 " +
                "identityHex( 를 싣는 결선을 찾지 못했다 — caret 해상 hoist 계측 좌석(⑸)이 세대 식별자를" +
                " 남기지 않는다"
        )
            .that(editorCanvasSource)
            .containsMatch(
                """if\s*\(\s*BuildConfig\.DEBUG\s*\)\s*\{\s*AndroidLogger\.debug\(\s*EDITOR_CANVAS_LOG_TAG,""" +
                    """(?:[^\n]*\n){0,4}[^\n]*identityHex\("""
            )

        assertWithMessage(
            "EditorCanvas 소스의 identityHex( 출현 수가 1건이 아니다 — 폭 제한 매칭이 우연한" +
                " 다른 identityHex( 호출에 걸릴 여지를 배제하기 위한 보강 단언이다"
        )
            .that(Regex(Regex.escape("identityHex(")).findAll(editorCanvasSource).count())
            .isEqualTo(1)
    }

    private companion object {
        private const val EDITOR_SCREEN_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt"
        private const val EDITOR_SCREEN_HOST_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt"
        private const val EDITOR_CANVAS_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt"
    }
}
