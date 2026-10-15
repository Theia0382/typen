package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertWithMessage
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
 * 삭제 불성립)의 물리적 보증책이다. `EditorInputLayer` 의 `executeActions(` 호출부(첫 down 을 change 로
 * 삼는 실행 — 진입 전이 · long-press 타임아웃 · 유지 arm 취소가 함께 쓴다 — 와 `pumpLoop` 내부)가 리터럴 `{}` 를
 * 넘기면 이 보증이 조용히 빠진다 — 지금은 `TextLongPress` 가 타임아웃에서만 산출되지만, 엔진 변경으로 다른
 * 단계에서 산출되는 순간 그 훅은 아무 것도 하지 않게 된다. 타임아웃 경로 훅의 호출·순서는
 * `TextLongPressExecuteGuardTest` 가 실 `EditorInputLayer` 노드를 host 해 행위로 관측한다.
 * 그 밖의 경로는 현재 엔진이 `TextLongPress` 를 산출하지 않아 행위 관측이 성립하지 않으므로,
 * 결선 자체를 이 소스 텍스트의 구조적 정규식으로 닫는다.
 *
 * # 오라클 성격
 *
 * denylist 가 아니라 **계수 동등·존재 형태의 구조적 family** 다 — `executeActions(` 호출부
 * 앵커(들여쓰기 후 단독 개행, 선언부 `private fun executeActions(` 는 별도 형태라 자연히
 * 제외)를 모두 잡고(1건 이상 — 0건이면 형태 이탈), 파일의 모든 `executeActions(` 출현이 앵커 호출부나
 * 선언부인지(앵커 형태를 벗어난 호출이 검사를 비켜 가지 않게), 앵커 수만큼 호출 블록(닫는 괄호까지 백레퍼런스로
 * 앵커)이 추출되는지와 그 각 블록 안에 실 훅 전달이 있는지를 **호출부에 결속해** 검사한다. 호출부
 * 수 자체는 고정하지 않는다 — 엔진이 낸 액션을 실행하는 자리가 늘어도 각 자리가 실 훅을 넘기면
 * 보증은 그대로다. 파일 전체의 리터럴 총계가 아니라 앵커에 결속한 이유는 `pumpLoop` 등 하위
 * 함수가 같은 이름으로 두 훅을 전달받아 다시 넘기는 것이 정상 구조이고, 그 파생 전달까지 file-wide
 * 리터럴 계수에 합산하면 "훅이 실 배선인가" 라는 원 질문과 무관한 자리 수 변화(`pumpLoop` 내부
 * 리팩터링)에도 게이트가 흔들린다. 표현을 바꾼
 * 결선 누락(다른 변수·리터럴 재도입)은 이 앵커-결속 매칭 실패로 여전히 드러난다.
 */
class TextSelectionImeBufferWiringSourceGateTest {

    private val editorInputLayerSource: String by lazy { File(EDITOR_INPUT_LAYER_SOURCE_PATH).readText() }
    private val editorScreenSource: String by lazy { File(EDITOR_SCREEN_SOURCE_PATH).readText() }
    private val editorCanvasSource: String by lazy { File(EDITOR_CANVAS_SOURCE_PATH).readText() }

    /**
     * ⓐ `EditorInputLayer.kt` 와 `EditorCanvas.kt` 에 리터럴 `onTextSelectionDispatch(ing|ed) = {}`
     * 가 0 건이다. `EditorCanvas.kt` 도 스캔 대상에 포함한다 — 그 파일이 `EditorInputLayer` 로
     * 하향 전달하는 한 홉(ⓓ)에서 `= {}` 리터럴로 되돌아가도 이 리터럴 부재 검사가 아니면 어떤
     * 게이트도 잡지 못한다.
     */
    @Test
    fun editorInputLayerCarriesNoLiteralEmptyTextSelectionHooks() {
        val literalHits = EMPTY_HOOK_LITERAL_REGEX.findAll(editorInputLayerSource).toList() +
            EMPTY_HOOK_LITERAL_REGEX.findAll(editorCanvasSource).toList()
        assertWithMessage(
            "EditorInputLayer.kt/EditorCanvas.kt 에서 onTextSelectionDispatch(ing|ed) = {} 리터럴이 " +
                "${literalHits.size}건 발견됐다(0건이어야 한다) — 발견 위치: " +
                literalHits.joinToString { it.value } +
                " — executeActions 호출부 또는 EditorCanvas 하향 전달이 IME buffer 불변식 훅을" +
                " 실제로 전달하지 않고 no-op 을 넘기면, TextLongPress 산출 지점이 옮겨질 때" +
                " finalize·reset 이 조용히 빠진다"
        ).that(literalHits).isEmpty()
    }

    /**
     * ⓑ-1 `executeActions(` 호출부(들여쓰기 후 단독 개행) 앵커가 1건 이상이고, 선언부는 별도로 1건이며, 파일의
     * `executeActions(` 출현은 그 둘뿐이다 — 한 줄로 쓴 호출처럼 앵커 형태를 벗어난 호출은 ⓑ-2 의 훅 배선 검사를 비켜 간다.
     */
    @Test
    fun executeActionsCallSitesAreAnchoredAndOneDeclaration() {
        val callSiteCount = EXECUTE_ACTIONS_CALL_SITE_ANCHOR_REGEX.findAll(editorInputLayerSource).count()
        assertWithMessage(
            "EditorInputLayer.kt 에서 executeActions( 호출부 앵커(들여쓰기 후 단독 개행)를" +
                " 찾지 못했다 — 호출부 형태(여는 괄호 뒤 개행)가 이탈하면 아래 ⓑ-2 훅 배선 검사가" +
                " 아무 호출도 재지 않고 통과한다"
        ).that(callSiteCount).isAtLeast(1)

        val declarationCount = EXECUTE_ACTIONS_DECLARATION_ANCHOR_REGEX.findAll(editorInputLayerSource).count()
        assertWithMessage(
            "EditorInputLayer.kt 에서 private fun executeActions( 선언부 수가 $declarationCount" +
                " 건이다(1건이어야 한다)"
        ).that(declarationCount).isEqualTo(1)

        val occurrenceCount = EXECUTE_ACTIONS_OCCURRENCE_REGEX.findAll(editorInputLayerSource).count()
        assertWithMessage(
            "EditorInputLayer.kt 의 executeActions( 출현 $occurrenceCount 건이 호출부 앵커 $callSiteCount 건 +" +
                " 선언부 $declarationCount 건과 다르다 — 앵커 형태(들여쓰기 뒤 여는 괄호에서 줄이 끝남)를 벗어난 호출" +
                "(한 줄 호출 등)은 ⓑ-2 의 훅 배선 검사를 비켜 간다. 호출을 앵커 형태로 쓴다"
        ).that(occurrenceCount).isEqualTo(callSiteCount + declarationCount)
    }

    /**
     * ⓑ-2 `executeActions(` 호출부 앵커 수만큼 호출 블록이 추출되고, 그 전부가 인자 목록 안에서 실 훅
     * (`onTextSelectionDispatching = onTextSelectionDispatching,` ·
     * `onTextSelectionDispatched = onTextSelectionDispatched,`)을 전달한다.
     *
     * 호출 블록은 호출부 들여쓰기를 백레퍼런스로 삼아 여는 괄호부터 같은 들여쓰기의 닫는 괄호
     * 까지로 앵커한다(선례 `EditorComposingFinalizeWiringSourceGateTest` 의 생성자 블록 추출과
     * 동형) — 인자 순서·다른 인자의 증감에 무관하게 "이 호출이 실제로 두 훅을 전달하는가" 만
     * 잰다.
     */
    @Test
    fun everyExecuteActionsCallSiteForwardsTheRealTextSelectionHooks() {
        val callSiteCount = EXECUTE_ACTIONS_CALL_SITE_ANCHOR_REGEX.findAll(editorInputLayerSource).count()
        val blocks = EXECUTE_ACTIONS_CALL_BLOCK_REGEX.findAll(editorInputLayerSource).toList()
        assertWithMessage(
            "EditorInputLayer.kt 에서 executeActions( 호출 블록(여는 괄호~같은 들여쓰기 닫는" +
                " 괄호)을 ${blocks.size}건 추출했다(호출부 앵커 $callSiteCount 건과 같아야 한다) —" +
                " 호출부 형태(들여쓰기 · 닫는 괄호 정렬)가 이탈해 훅 배선 검사를 벗어난 호출이 있다"
        ).that(blocks).hasSize(callSiteCount)

        blocks.forEachIndexed { index, block ->
            val body = block.groupValues[2]
            assertWithMessage(
                "EditorInputLayer.kt 의 executeActions 호출 블록 #${index + 1} 인자 목록에서" +
                    " onTextSelectionDispatching = onTextSelectionDispatching, 를 찾지 못했다 —" +
                    " 이 호출부가 실 훅 대신 리터럴·다른 변수를 넘기면 그 경로에서 finalize 훅이" +
                    " 빠진다. 블록=$body"
            ).that(body).contains("onTextSelectionDispatching = onTextSelectionDispatching,")

            assertWithMessage(
                "EditorInputLayer.kt 의 executeActions 호출 블록 #${index + 1} 인자 목록에서" +
                    " onTextSelectionDispatched = onTextSelectionDispatched, 를 찾지 못했다 —" +
                    " 이 호출부가 실 훅 대신 리터럴·다른 변수를 넘기면 그 경로에서 reset 훅이 빠진다." +
                    " 블록=$body"
            ).that(body).contains("onTextSelectionDispatched = onTextSelectionDispatched,")
        }
    }

    /**
     * `TextMultiTap` 분기(더블탭·트리플탭 escalation)가 `TextLongPress` 와 같은 두 훅
     * (`onTextSelectionDispatching()` 호출 · `onDispatched = onTextSelectionDispatched` 실 전달)을
     * 포함한다 — 이 분기가 다른 변수·리터럴 `{}` 로 훅을 대체하면 더블탭·트리플탭 지점 기반
     * 선택에서 IME buffer finalize·reset 이 조용히 빠진다.
     */
    @Test
    fun textMultiTapBranchCarriesTheRealTextSelectionHooks() {
        val block = TEXT_MULTI_TAP_BRANCH_BLOCK_REGEX.find(editorInputLayerSource)?.value
        assertWithMessage(
            "EditorInputLayer.kt 에서 is GestureAction.TextMultiTap -> { … } 분기 블록을 찾지 못했다"
        ).that(block).isNotNull()

        assertWithMessage(
            "EditorInputLayer.kt 의 TextMultiTap 분기에서 onTextSelectionDispatching() 호출을" +
                " 찾지 못했다 — 블록=$block"
        ).that(block!!).contains("onTextSelectionDispatching()")

        assertWithMessage(
            "EditorInputLayer.kt 의 TextMultiTap 분기에서 onDispatched = onTextSelectionDispatched" +
                " 실 전달을 찾지 못했다 — 블록=$block"
        ).that(block).contains("onDispatched = onTextSelectionDispatched")
    }

    /** `pumpLoop` 선언이 `onTextSelectionDispatching`·`onTextSelectionDispatched` 2 인자를 갖는다. */
    @Test
    fun pumpLoopDeclaresTheTwoTextSelectionHookParameters() {
        val declarationBlock = PUMP_LOOP_DECLARATION_REGEX.find(editorInputLayerSource)?.value
        assertWithMessage(
            "EditorInputLayer.kt 에서 pumpLoop 의 파라미터 목록(private suspend fun" +
                " AwaitPointerEventScope.pumpLoop( 부터 onTapDispatched 인자까지)을 찾지 못했다"
        ).that(declarationBlock).isNotNull()

        assertWithMessage(
            "EditorInputLayer.kt 의 pumpLoop 선언에 onTextSelectionDispatching: () -> Unit, ·" +
                " onTextSelectionDispatched: () -> Unit, 2 인자가 onTapDispatched 직후에 없다 —" +
                " editor Spec §24.7 이 요구하는 pumpLoop 2 인자 확장이 빠지면 pumpLoop 내부 executeActions 호출이" +
                " 실 훅을 받을 방법이 없다. 실제 블록=$declarationBlock"
        ).that(declarationBlock!!)
            .contains(
                "onTapDispatched: () -> Unit,\n" +
                    "    onTextSelectionDispatching: () -> Unit,\n" +
                    "    onTextSelectionDispatched: () -> Unit,\n"
            )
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
        private const val EDITOR_INPUT_LAYER_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt"
        private const val EDITOR_SCREEN_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt"
        private const val EDITOR_CANVAS_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt"

        // 공백 삽입(`= { }`) 회피를 막기 위해 중괄호 사이에도 \s* 를 둔다(선례
        // EditorPauseCollapseWiringSourceGateTest.kt 의 인자 공백 회피와 동형).
        private val EMPTY_HOOK_LITERAL_REGEX =
            Regex("""onTextSelectionDispatch(?:ing|ed)\s*=\s*\{\s*\}""")

        // 호출부 전용 앵커 — 들여쓰기 뒤 `executeActions(` 만 있고 그 줄이 끝난다(선언부
        // `private fun executeActions(` 는 앞에 `private fun ` 이 붙어 이 패턴에 매치하지 않는다).
        private val EXECUTE_ACTIONS_CALL_SITE_ANCHOR_REGEX = Regex("""(?m)^[ \t]+executeActions\($""")
        private val EXECUTE_ACTIONS_DECLARATION_ANCHOR_REGEX = Regex("""(?m)^private fun executeActions\($""")

        // 형태를 가리지 않은 모든 출현 — KDoc 링크 `[executeActions]` 는 여는 괄호가 없어 세지 않는다.
        private val EXECUTE_ACTIONS_OCCURRENCE_REGEX = Regex("""\bexecuteActions\(""")

        // 호출 블록 추출 — 여는 괄호부터 "같은 들여쓰기의 닫는 괄호" 까지 백레퍼런스로 앵커한다.
        private val EXECUTE_ACTIONS_CALL_BLOCK_REGEX =
            Regex("""(?m)^([ \t]+)executeActions\(\n((?:.*\n)+?)\1\)""")

        // onTextSelectionDispatched 블록 추출(editor Spec §18.8) — 여는 중괄호부터 200자
        // 안의 첫 닫는 중괄호까지. `imeCoordinator.resetBuffer()` 가 첫 문장이고
        // `imeSession.activate(ImeSessionTrigger.LONG_PRESS)` 가 그 뒤에 있는지를 두 단언으로
        // 편다 — exact-match 가 아니라 포함 형태라 다른 문장이 더 있어도 실 결선이면 통과한다.
        private val TEXT_SELECTION_DISPATCHED_BLOCK_REGEX =
            Regex("""onTextSelectionDispatched\s*=\s*\{([\s\S]{0,200}?)\}""")

        // TextMultiTap 분기 블록 추출 — 여는 지점부터 다음 GestureAction.None 분기 직전까지
        // (같은 들여쓰기의 구조적 이웃 앵커, 선례 EXECUTE_ACTIONS_CALL_BLOCK_REGEX 의 앵커-결속
        // 사상과 동형).
        private val TEXT_MULTI_TAP_BRANCH_BLOCK_REGEX =
            Regex("""(?s)is GestureAction\.TextMultiTap -> \{.*?(?=\n\s+GestureAction\.None ->)""")

        private val PUMP_LOOP_DECLARATION_REGEX = Regex(
            """private suspend fun AwaitPointerEventScope\.pumpLoop\(""" +
                """[\s\S]{0,600}?onTapDispatched: \(\) -> Unit,\n""" +
                """[\s\S]{0,200}?onViewportTransform"""
        )
    }
}
