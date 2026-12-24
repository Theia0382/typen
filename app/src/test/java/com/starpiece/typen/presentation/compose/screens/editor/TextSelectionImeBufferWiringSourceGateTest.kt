package com.starpiece.typen.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.sourcegate.kotlinCodeOnly
import org.junit.Test
import java.io.File

/**
 * IME buffer 불변식(`EditorInputLayer` → `EditorCanvas` → `EditorScreen`)의 **결선 물리 보증**
 * 소스 드리프트 게이트다.
 *
 * # 왜 소스 텍스트 게이트인가
 *
 * `EditorScreen` 은 `TextLongPress`(`SelectWordAt` dispatch) 직전 `onTextSelectionDispatching`
 * 에서 진행 중인 IME composing 을 finalize 하고, 직후 `onTextSelectionDispatched` 에서
 * `ImeInputCoordinator` buffer 를 reset 한다 — 비-collapsed selection 이 살아 있는 동안 IME
 * buffer 가 항상 빈 값이라는 불변식(선택 위 diff 는 `InsertText`/`NoChange` 뿐, `Replace` 과잉
 * 삭제 불성립)의 물리적 보증책이다. 지점 선택(long-press · 다중 tap)은 모두 [TextInputHandler][com.starpiece.typen.presentation.compose.screens.input.TextInputHandler]
 * 를 지나므로, 입력 레이어가 받은 두 훅을 그 처리기에 그대로 넘기는지와 처리기가 두 훅을 제 순서로 부르는지를 본다. 훅의 호출 ·
 * 순서는 `TextLongPressExecuteGuardTest` 가 실 `EditorInputLayer` 로 행위도 관측한다. 다중 tap 의 결선은 이 소스 검사가 닫는다.
 *
 * # 오라클 성격
 *
 * denylist 가 아니라 **개수 · 존재 형태의 구조적 family** 다. 주석 · 문자열을 뺀 코드만 본다. 훅을 다른 변수 · 리터럴로 바꾸거나 훅
 * 없이 지점 선택을 부르면 개수나 형태가 어긋난다.
 */
class TextSelectionImeBufferWiringSourceGateTest {

    private val inputSource: String by lazy {
        File(INPUT_SOURCE_DIRECTORY).walkTopDown().filter { it.isFile && it.extension == "kt" }.sortedBy { it.path }
            .joinToString("\n") { kotlinCodeOnly(it.readText()) }
    }
    private val editorScreenSource: String by lazy { File(EDITOR_SCREEN_SOURCE_PATH).readText() }
    private val editorCanvasSource: String by lazy { File(EDITOR_CANVAS_SOURCE_PATH).readText() }

    /**
     * ⓐ 입력 폴더와 `EditorCanvas.kt` 에 리터럴 `onTextSelectionDispatch(ing|ed) = {}`
     * 가 0 건이다. `EditorCanvas.kt` 도 스캔 대상에 포함한다 — 그 파일이 `EditorInputLayer` 로
     * 하향 전달하는 한 홉(ⓓ)에서 `= {}` 리터럴로 되돌아가도 이 리터럴 부재 검사가 아니면 어떤
     * 게이트도 잡지 못한다.
     */
    @Test
    fun editorInputLayerCarriesNoLiteralEmptyTextSelectionHooks() {
        val literalHits = EMPTY_HOOK_LITERAL_REGEX.findAll(inputSource).toList() +
            EMPTY_HOOK_LITERAL_REGEX.findAll(editorCanvasSource).toList()
        assertWithMessage(
            "입력 폴더 · EditorCanvas.kt 에서 onTextSelectionDispatch(ing|ed) = {} 리터럴이 " +
                "${literalHits.size}건 발견됐다(0건이어야 한다) — 발견 위치: " +
                literalHits.joinToString { it.value } +
                " — 처리기로 넘기는 콜백 묶음 또는 EditorCanvas 하향 전달이 IME buffer 불변식 훅을" +
                " 실제로 전달하지 않고 no-op 을 넘기면, TextLongPress 산출 지점이 옮겨질 때" +
                " finalize·reset 이 조용히 빠진다"
        ).that(literalHits).isEmpty()
    }

    /** ⓑ-1 입력 레이어가 받은 두 훅을 그대로 텍스트 처리기의 콜백 묶음에 넘긴다 — 묶음을 만드는 곳은 하나다. */
    @Test
    fun inputLayerPassesTheRealHooksToTheTextHandler() {
        assertWithMessage("입력 폴더에서 콜백 묶음을 만드는 곳(callbacks = TextInputCallbacks()의 수")
            .that(CALLBACKS_CREATION_REGEX.findAll(inputSource).count()).isEqualTo(1)
        listOf("onTextSelectionDispatching", "onTextSelectionDispatched").forEach { hook ->
            assertWithMessage("입력 폴더에서 $hook = $hook 결선이 정확히 1건이어야 한다")
                .that(Regex("""\b$hook\s*=\s*$hook\b""").findAll(inputSource).count()).isEqualTo(1)
        }
    }

    /**
     * ⓑ-2 지점 선택(`selectText(`)을 부르는 두 조작 — 다중 tap · long-press — 이 모두 바로 앞에서 조합 확정 훅을 부르고, 선택 명령
     * 뒤의 버퍼 훅은 명령을 보내는 한 곳에서 부른다.
     */
    @Test
    fun everyTextSelectionRunsBetweenTheTwoHooks() {
        assertWithMessage("지점 선택을 부르는 곳의 수 — 다중 tap · long-press")
            .that(SELECT_TEXT_CALL_REGEX.findAll(inputSource).count()).isEqualTo(2)
        assertWithMessage("조합 확정 훅 바로 뒤의 지점 선택 수")
            .that(FINALIZE_THEN_SELECT_REGEX.findAll(inputSource).count()).isEqualTo(2)
        assertWithMessage("선택 명령 뒤 callbacks.onTextSelectionDispatched() 를 부르고 결과를 돌려주는 곳의 수")
            .that(DISPATCHED_THEN_OUTCOME_REGEX.findAll(inputSource).count()).isEqualTo(1)
    }

    /** ⓒ `EditorScreen.kt` 가 `imeCoordinator.finalizeComposingIfActive()` · `imeCoordinator.resetBuffer()` 를 두 훅에 결선한다. */
    @Test
    fun editorScreenWiresTheHooksToTheImeCoordinator() {
        assertWithMessage(
            "EditorScreen.kt 소스에서 onTextSelectionDispatching = { imeCoordinator." +
                "finalizeComposingIfActive() } 실 호출부를 찾지 못했다 — TextLongPress dispatch" +
                " 직전 composing finalize 결선이 제거됐거나 다른 대상으로 치환됐다. 이는 결선" +
                " 드리프트 신호이지 오탐이 아니다"
        )
            .that(editorScreenSource)
            .containsMatch(
                """onTextSelectionDispatching\s*=\s*\{\s*imeCoordinator\.finalizeComposingIfActive\(\)\s*\}"""
            )

        val dispatchedBlock = TEXT_SELECTION_DISPATCHED_BLOCK_REGEX.find(editorScreenSource)?.groupValues?.get(1)
        assertWithMessage(
            "EditorScreen.kt 소스에서 onTextSelectionDispatched = { … } 블록을 찾지 못했다 —" +
                " TextLongPress dispatch 직후 buffer reset·세션 활성 결선이 제거됐거나 다른" +
                " 형태로 치환됐다. 이는 결선 드리프트 신호이지 오탐이 아니다"
        ).that(dispatchedBlock).isNotNull()

        assertWithMessage(
            "EditorScreen.kt 소스의 onTextSelectionDispatched 블록에서 imeCoordinator.resetBuffer()" +
                " 가 첫 문장이 아니다(블록=$dispatchedBlock) — TextLongPress dispatch 직후 buffer" +
                " reset 이 IME 세션 활성화보다 먼저 실행돼야 한다(editor Spec §18.8 순서 규율)"
        ).that(dispatchedBlock!!.trim()).startsWith("imeCoordinator.resetBuffer()")

        assertWithMessage(
            "EditorScreen.kt 소스의 onTextSelectionDispatched 블록에서" +
                " imeSession.activate(ImeSessionTrigger.LONG_PRESS) 후행 호출을 찾지 못했다" +
                "(블록=$dispatchedBlock) — long-press 로 단어가 선택/배치될 때 IME 세션을" +
                " 활성화하는 long-press 세션 활성 결선(editor Spec §18.8)이 제거됐거나" +
                " 다른 대상으로 치환됐다. 이는 결선 드리프트" +
                " 신호이지 오탐이 아니다"
        ).that(dispatchedBlock).contains("imeSession.activate(ImeSessionTrigger.LONG_PRESS)")
    }

    /**
     * ⓓ `EditorCanvas.kt` 가 long-press 배치 마크 래핑(`onTextSelectionDispatchedWithFollowMark`)과
     * `onTextSelectionDispatching` 을 함께 `EditorInputLayer` 에 하향 결선한다. `onTextSelectionDispatching`
     * 은 [EditorCanvas] 의 `EditorInputLayer` 호출부 1곳이 유일한 프로덕션 결선이라, 이 대칭
     * 단정이 없으면 그 한 줄이 삭제되거나 `= {}` 로 되돌아가도 컴파일·다른 게이트 전부 GREEN 인
     * 채로 `TextLongPress` 직전 composing finalize 만 조용히 소멸한다.
     */
    @Test
    fun editorCanvasWiresTheFollowMarkWrapperDownToTheInputLayer() {
        assertWithMessage(
            "EditorCanvas.kt 소스에서 onTextSelectionDispatched = onTextSelectionDispatchedWithFollowMark, 실" +
                " 호출부를 찾지 못했다 — long-press 배치 마크 래핑이 EditorInputLayer 로 하향 결선되지" +
                " 않으면 그 배치의 커서 추종 억제·재개 판정이 원 신호를 잃는다. 이는 결선 드리프트" +
                " 신호이지 오탐이 아니다"
        )
            .that(editorCanvasSource)
            .containsMatch("""onTextSelectionDispatched\s*=\s*onTextSelectionDispatchedWithFollowMark,""")

        assertWithMessage(
            "EditorCanvas.kt 소스에서 onTextSelectionDispatching = onTextSelectionDispatching, 실" +
                " 호출부를 찾지 못했다 — TextLongPress dispatch 직전 composing finalize 훅이" +
                " EditorInputLayer 로 하향 결선되지 않으면 그 훅이 조용히 소멸한다. 이는 결선" +
                " 드리프트 신호이지 오탐이 아니다"
        )
            .that(editorCanvasSource)
            .containsMatch("""onTextSelectionDispatching\s*=\s*onTextSelectionDispatching,""")
    }

    private companion object {
        private const val INPUT_SOURCE_DIRECTORY = "src/main/java/com/starpiece/typen/presentation/compose/screens/input"
        private const val EDITOR_SCREEN_SOURCE_PATH =
            "src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorScreen.kt"
        private const val EDITOR_CANVAS_SOURCE_PATH =
            "src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt"

        // 공백 삽입(`= { }`) 회피를 막기 위해 중괄호 사이에도 \s* 를 둔다(선례
        // EditorPauseCollapseWiringSourceGateTest.kt 의 인자 공백 회피와 동형).
        private val EMPTY_HOOK_LITERAL_REGEX =
            Regex("""onTextSelectionDispatch(?:ing|ed)\s*=\s*\{\s*\}""")

        private val CALLBACKS_CREATION_REGEX = Regex("""=\s*TextInputCallbacks\(""")
        private val SELECT_TEXT_CALL_REGEX = Regex("""=\s*selectText\(""")
        private val FINALIZE_THEN_SELECT_REGEX =
            Regex("""callbacks\.onTextSelectionDispatching\(\)\s*val outcome\s*=\s*selectText\(""")
        private val DISPATCHED_THEN_OUTCOME_REGEX =
            Regex("""callbacks\.onTextSelectionDispatched\(\)\s*return editing\.lastOutcome\.value""")

        // onTextSelectionDispatched 블록 추출(editor Spec §18.8) — 여는 중괄호부터 200자
        // 안의 첫 닫는 중괄호까지. `imeCoordinator.resetBuffer()` 가 첫 문장이고
        // `imeSession.activate(ImeSessionTrigger.LONG_PRESS)` 가 그 뒤에 있는지를 두 단언으로
        // 편다 — exact-match 가 아니라 포함 형태라 다른 문장이 더 있어도 실 결선이면 통과한다.
        private val TEXT_SELECTION_DISPATCHED_BLOCK_REGEX =
            Regex("""onTextSelectionDispatched\s*=\s*\{([\s\S]{0,200}?)\}""")
    }
}
