package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 키 경로 계측 3좌석(⑴ 키 dispatch · ⑷ re-layout 채택 · ⑸ caret 렌더)의 **결선** 소스 드리프트
 * 게이트다.
 *
 * # 왜 소스 텍스트 게이트인가
 *
 * 세 좌석 모두 `Log.d` + `BuildConfig.DEBUG` 조합으로 실제 값을 재는 도메인 채록(`logger.debug`
 * 경유, `EditorEngineImplKeyMoveObservabilityTest`·`LayoutEngineImplVerticalNeighborObservabilityTest`
 * 가 봉인)과 달리 Compose 결선 지점(콜백 lambda·`DisposableEffect`·`remember` 블록)이라 Android
 * 프레임워크 의존 없이는 JVM 단위 테스트로 직접 기동해 **값**을 재지 못한다. `ShadowLog` 로
 * 값을 재는 안은 결선 replica 에 가까워 채택하지 않았다 — 값 판정은 실기기 로그가 소유한다.
 * 이 게이트는 세 좌석이 실존하고, 각 로그 문장이 `BuildConfig.DEBUG` 게이트 안에 있으며,
 * 세대 식별 `identityHex(` 를 싣는 좌석(⑷·⑸)이 실제로 그것을 소비하는가만 잰다 — denylist 가
 * 아니라 구조적 형태 매칭이므로 **약한 증거**다.
 *
 * # 오라클 성격
 *
 * "좌석이 실존하고 DEBUG 게이트·태그·세대 식별자를 갖췄는가" 만 재고 값·동작은 재지 않는다.
 */
class KeyPathObservabilityWiringSourceGateTest {

    private val editorScreenSource: String by lazy { File(EDITOR_SCREEN_SOURCE_PATH).readText() }
    private val editorScreenHostSource: String by lazy { File(EDITOR_SCREEN_HOST_SOURCE_PATH).readText() }
    private val cursorLayerSource: String by lazy { File(CURSOR_LAYER_SOURCE_PATH).readText() }

    /** ⑴ `EditorScreen.kt` — `onCommand` 결선 lambda 안에 `BuildConfig.DEBUG` 게이트로 감싼 `Log.d("EditorScreen", "Key dispatched: …")` 채록. */
    @Test
    fun keyDispatchSeatLogsWithinOnCommandLambda() {
        assertWithMessage(
            "EditorScreen 소스에서 onCommand 결선 lambda 안 BuildConfig.DEBUG 게이트 + " +
                "Log.d(\"EditorScreen\", \"Key dispatched: …\") 채록 뒤 원래 dispatch 결선" +
                "(editorViewModel.dispatch(command))이 보존된 형태를 찾지 못했다 — 키 dispatch " +
                "계측 좌석(⑴)이 결선되지 않았거나 DEBUG 게이트 밖으로 벗어났거나, 채록만 남고 실제" +
                " dispatch 호출을 잃었다"
        )
            .that(editorScreenSource)
            .containsMatch(
                """onCommand\s*=\s*\{\s*command\s*->\s*if\s*\(\s*BuildConfig\.DEBUG\s*\)\s*\{""" +
                    """\s*Log\.d\(\s*"EditorScreen",\s*"Key dispatched""" +
                    """[\s\S]{0,400}?editorViewModel\.dispatch\(\s*command\s*\)"""
            )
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
                """if\s*\(\s*BuildConfig\.DEBUG\s*\)\s*\{\s*Log\.d\(TAG,\s*"adoptRelayout:""" +
                    """[^\n]*identityHex\("""
            )

        assertWithMessage(
            "EditorScreenHost 소스의 identityHex( 출현 수가 1건이 아니다 — 폭 제한 매칭이" +
                " 우연한 다른 identityHex( 호출에 걸릴 여지를 배제하기 위한 보강 단언이다"
        )
            .that(Regex(Regex.escape("identityHex(")).findAll(editorScreenHostSource).count())
            .isEqualTo(1)
    }

    /** ⑸ `CursorLayer.kt` — caret 렌더 `.also` 채록이 `BuildConfig.DEBUG` 게이트 안에서 `Log.d("CursorLayer", …)` 와 `identityHex(` 를 함께 싣는다. */
    @Test
    fun caretRenderSeatLogsGenerationIdentity() {
        assertWithMessage(
            "CursorLayer 소스에서 BuildConfig.DEBUG 게이트 안 Log.d(\"CursorLayer\", …) 채록이 " +
                "identityHex( 를 싣는 결선을 찾지 못했다 — caret 렌더 계측 좌석(⑸)이 세대 식별자를" +
                " 남기지 않는다"
        )
            .that(cursorLayerSource)
            .containsMatch(
                """if\s*\(\s*BuildConfig\.DEBUG\s*\)\s*\{\s*Log\.d\(\s*"CursorLayer",""" +
                    """(?:[^\n]*\n){0,4}[^\n]*identityHex\("""
            )

        assertWithMessage(
            "CursorLayer 소스의 identityHex( 출현 수가 1건이 아니다 — 폭 제한 매칭이 우연한" +
                " 다른 identityHex( 호출에 걸릴 여지를 배제하기 위한 보강 단언이다"
        )
            .that(Regex(Regex.escape("identityHex(")).findAll(cursorLayerSource).count())
            .isEqualTo(1)
    }

    private companion object {
        private const val EDITOR_SCREEN_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorScreen.kt"
        private const val EDITOR_SCREEN_HOST_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt"
        private const val CURSOR_LAYER_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/CursorLayer.kt"
    }
}
