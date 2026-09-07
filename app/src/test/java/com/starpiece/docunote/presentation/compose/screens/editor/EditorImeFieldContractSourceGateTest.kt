package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * invisible `BasicTextField` IME 통로 필드의 **계약** 소스 드리프트 게이트다.
 *
 * # 왜 소스 텍스트 게이트인가
 *
 * 이 필드는 `keyboardOptions`/`keyboardActions`/`imeAction`/`singleLine` 인자를 두지 않음으로써
 * 기본 `EditorInfo` 계약(MULTI_LINE + NO_ENTER_ACTION + ACTION_UNSPECIFIED)을 유지한다 — 이
 * 계약이 소프트 키보드의 Enter 키를 하드웨어 키와 동일한 라우팅(조상 Box `onPreviewKeyEvent` →
 * `handleEditorPreviewKey`)으로 흘려보낸다. 누군가 `imeAction = ImeAction.Done` 류를 추가하면
 * IME 가 액션 채널로 Enter 를 가로채 텍스트 채널에 개행이 도달하지 않는 형태로 조용히
 * 회귀한다. 값 오라클로는 이 부재를 재현할 수 없다(부재는 실행 경로가 아니라 인자 목록의
 * 정적 형태이기 때문)— 소스 텍스트 게이트로만 pin 가능하다.
 *
 * `onFinalizeComposing`/`onResetBuffer` 결선(`handleEditorPreviewKey` 호출부)과 `onValueChange`
 * 의 IME coordinator 위임도 같은 이유로 여기서 pin 한다 — 이 세 결선을 값으로 검증하는
 * [HandleEditorPreviewKeyTest]/[com.starpiece.docunote.presentation.compose.util.ImeInputCoordinatorTest]
 * 는 `EditorScreen` 자신이 실제로 그 seam 을 호출하는지는 덮지 않는다(선례
 * [EditorComposingFinalizeWiringSourceGateTest]·[KeyPathObservabilityWiringSourceGateTest] — 같은
 * 공백을 같은 방식으로 메운다).
 *
 * # 오라클 성격
 *
 * "필드 인자 목록에 금지 인자가 없는가" · "결선이 SSoT 심볼을 참조하는가" 만 재고 값·동작은
 * 재지 않는다. denylist 가 아니라 **구조적 형태 매칭**이므로, 표현을 바꿔도 매칭 실패로
 * 드러난다.
 */
class EditorImeFieldContractSourceGateTest {

    private val editorScreenSource: String by lazy { File(EDITOR_SCREEN_SOURCE_PATH).readText() }

    /**
     * FG-1 — invisible `BasicTextField` 블록에 `keyboardOptions`/`keyboardActions`/`imeAction`/
     * `singleLine` 인자가 없다. 기본 `EditorInfo` 계약 유지가 소프트 Enter 를 텍스트 채널로
     * 흘려보내는 전제다.
     */
    @Test
    fun imeFieldBlockOmitsKeyboardContractOverrides() {
        val block = extractBasicTextFieldBlock()

        listOf("keyboardOptions", "keyboardActions", "imeAction", "singleLine").forEach { forbidden ->
            assertWithMessage(
                "EditorScreen 소스의 IME 통로 BasicTextField( 블록에 $forbidden 인자가 나타났다" +
                    " — 기본 EditorInfo 계약(MULTI_LINE + NO_ENTER_ACTION + ACTION_UNSPECIFIED)을" +
                    " 벗어나면 소프트 Enter 가 액션 채널로 가로채여 텍스트 채널에 개행이 도달하지" +
                    " 않는다. 실제 블록=$block"
            ).that(block).doesNotContain(forbidden)
        }
    }

    /**
     * FG-2 — `onFinalizeComposing` 이 `imeCoordinator::finalizeComposingIfActive` 에 결선돼
     * 있다.
     */
    @Test
    fun onFinalizeComposingIsWiredToTheImeCoordinator() {
        assertWithMessage(
            "EditorScreen 소스에서 onFinalizeComposing = imeCoordinator::finalizeComposingIfActive" +
                " 결선을 찾지 못했다 — handleEditorPreviewKey 라우팅 어댑터가 composing 강제" +
                " commit seam 을 잃었다"
        )
            .that(editorScreenSource)
            .contains("onFinalizeComposing = imeCoordinator::finalizeComposingIfActive")
    }

    /** FG-3 — `onResetBuffer` 가 `imeCoordinator::resetBuffer` 에 결선돼 있다. */
    @Test
    fun onResetBufferIsWiredToTheImeCoordinator() {
        assertWithMessage(
            "EditorScreen 소스에서 onResetBuffer = imeCoordinator::resetBuffer 결선을 찾지 못했다" +
                " — handleEditorPreviewKey 라우팅 어댑터가 composing buffer reset seam 을 잃었다"
        )
            .that(editorScreenSource)
            .contains("onResetBuffer = imeCoordinator::resetBuffer")
    }

    /**
     * FG-4 — invisible `BasicTextField` 의 `onValueChange` 가 `imeCoordinator.onImeValueChange(`
     * 를 호출한다. 동일 지점에 로그 채록이 끼어들 여지를 감안해 폭 제한 창을 넓게 둔다.
     */
    @Test
    fun onValueChangeCallsTheImeCoordinator() {
        val block = extractBasicTextFieldBlock()

        assertWithMessage(
            "EditorScreen 소스의 IME 통로 BasicTextField( 블록에서 onValueChange 가" +
                " imeCoordinator.onImeValueChange( 를 호출하는 형태를 찾지 못했다 — IME 편집" +
                " 통로 결선이 끊겼거나 다른 seam 으로 치환됐다. 실제 블록=$block"
        )
            .that(block)
            .containsMatch(
                """onValueChange\s*=\s*\{[\s\S]{0,600}?imeCoordinator\.onImeValueChange\("""
            )
    }

    /**
     * `value = imeCoordinator.bufferValue` 앵커에서 거슬러 올라간 `BasicTextField(` 의 여는
     * 괄호부터, 괄호 깊이가 0 으로 돌아오는 지점까지를 잘라낸다. 고정 길이 창을 쓰면 부재
     * 단언([imeFieldBlockOmitsKeyboardContractOverrides])이 창 밖 인자 추가를 조용히 통과시키는
     * 창 누수형 false-green 이 된다 — 그래서 괄호 깊이 계수로 블록 전체를 정확히 잘라낸다.
     * 추출 실패는 통과가 아니라 즉시 실패다.
     */
    private fun extractBasicTextFieldBlock(): String {
        val anchorIndex = editorScreenSource.indexOf("value = imeCoordinator.bufferValue")
        assertWithMessage(
            "EditorScreen 소스에서 value = imeCoordinator.bufferValue 앵커를 찾지 못했다 — IME" +
                " 통로 BasicTextField 결선이 제거됐거나 buffer 접근 표현이 바뀌었다"
        ).that(anchorIndex).isAtLeast(0)

        val fieldStart = editorScreenSource.lastIndexOf("BasicTextField(", anchorIndex)
        assertWithMessage(
            "EditorScreen 소스에서 value = imeCoordinator.bufferValue 앵커보다 앞선 BasicTextField(" +
                " 호출을 찾지 못했다 — 앵커가 다른 BasicTextField 로 옮겨갔거나 결선 형태가" +
                " 바뀌었다"
        ).that(fieldStart).isAtLeast(0)

        var depth = 0
        var index = fieldStart + "BasicTextField".length
        var blockEnd = -1
        while (index < editorScreenSource.length) {
            when (editorScreenSource[index]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) {
                        blockEnd = index
                    }
                }
            }
            if (blockEnd >= 0) break
            index++
        }
        assertWithMessage(
            "EditorScreen 소스에서 BasicTextField( 블록의 괄호 깊이가 0 으로 돌아오는 지점을" +
                " 찾지 못했다 — 괄호가 불균형이거나 파일 끝까지 블록이 닫히지 않았다"
        ).that(blockEnd).isAtLeast(0)

        return editorScreenSource.substring(fieldStart, blockEnd + 1)
    }

    private companion object {
        private const val EDITOR_SCREEN_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorScreen.kt"
    }
}
