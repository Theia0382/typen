package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 텍스트 클립보드 결선(잘라내기 · 복사 · 붙여넣기 · 전체 선택 · 삭제) **결선 좌표** 소스 드리프트
 * 게이트 —
 * `EditorScreen` 의 필수 인자화 · 메뉴 액션 hub · `EditorCanvas` 로의 하향 전달 · `EditorScreenHost`
 * 의 host seam 결선이 실제로 소스에 존재하는지를 자동 증거로 닫는다(선례
 * `EditorPauseCollapseWiringSourceGateTest` 의 3요소 — 구조적 정규식 · 본문 들여쓰기 앵커 ·
 * "드리프트 신호이지 오탐이 아니다" 메시지).
 *
 * # 왜 소스 텍스트 게이트인가
 *
 * 각 결선 지점은 값·동작 자체를 재는 행위 테스트(`TextContextMenuActionsResolveTest` 등)를
 * 이미 갖지만, 그 테스트들은 함수를 직접 호출하므로 `EditorScreen`/`EditorScreenHost` 본문 안에서
 * 실제로 그 함수가 그 위치에 결선돼 있는지는 어느 오라클도 덮지 않는다. 결선이 삭제되거나
 * 기본값으로 되돌아가거나 no-op 으로 치환돼도 자동 테스트는 전건 GREEN 일 수 있다. 실 host 기동은
 * device instrumented 영역이라 DevContainer 에서 실행할 수 없으므로, 그 공백을 소스 텍스트의
 * 구조적 정규식으로 메운다.
 *
 * # 오라클 성격 — denylist 가 아니라 구조적 형태 매칭
 *
 * 각 축은 "결선이 SSoT 심볼을 넘기는가" 만 재고 값·동작은 재지 않는다. 표현을 리터럴·상수·별도
 * 사본으로 바꾸는 변경은 매칭 실패로 드러난다.
 *
 * 축 ①②③④ 는 메뉴 항목 확장(잘라내기·복사·붙여넣기·삭제)의 결선을 봉인하고, 축 ⑤ 는
 * Ctrl/전용키 경로의 클립보드 결선을, 축 ⑥⑦ 은 전체 선택 hub·Ctrl+A 결선을 봉인한다.
 *
 * # 축별 가드 성격 — 신규 flip 대 기존 seam 동결
 *
 * 축 ①②③ 은 메뉴 항목 확장 결선이 실제로 flip 시키는 가드다 — 그 결선 이전 커밋에서는
 * 매칭되지 않는다. 축 ④(EditorScreenHost 라우팅)는 그 이전 커밋에서도 이미 매칭되는
 * **기존 seam 동결**이라 신규 결선을 검출하지 않는다(부모 커밋에서 실측 확인). 축
 * ⑤(Ctrl/전용키 결선)와 축 ⑥⑦(전체 선택 hub·Ctrl+A 결선)은 각각 그 결선이 신규로 flip
 * 시키는 가드다.
 */
class TextClipboardWiringSourceGateTest {

    private val editorScreenSource: String by lazy { File(EDITOR_SCREEN_SOURCE_PATH).readText() }
    private val editorScreenHostSource: String by lazy { File(EDITOR_SCREEN_HOST_SOURCE_PATH).readText() }
    private val keyRoutingSource: String by lazy { File(KEY_ROUTING_SOURCE_PATH).readText() }

    /**
     * 축 ① — `EditorScreen` 시그니처의 클립보드 콜백 5 인자가 기본값 없이(= 없이) 필수 인자로
     * 선언돼 있다. 기본값이 재도입되면 프로덕션 결선 누락이 컴파일 에러 없이 통과한다(축퇴).
     */
    @Test
    fun editorScreenSignatureRequiresAllFiveClipboardArgumentsWithoutDefaults() {
        val requiredParams = listOf(
            "onCutAction: () -> Unit,",
            "onCopyAction: () -> Unit,",
            "onPasteAction: () -> Unit,",
            "onDeleteAction: () -> Unit,",
            "canPasteFromHost: () -> Boolean,"
        )
        for (param in requiredParams) {
            assertWithMessage(
                "EditorScreen 시그니처에서 기본값 없는 '$param' 선언(본문 최상위 들여쓰기 공백" +
                    " 4칸)을 찾지 못했다 — 클립보드 콜백 인자에 기본값이 재도입됐거나 시그니처가" +
                    " 변형됐다. 이는 결선 드리프트 신호이지 오탐이 아니다"
            )
                .that(editorScreenSource)
                .containsMatch("(?m)^ {4}" + Regex.escape(param) + "$")
        }
    }

    /**
     * 축 ② — `EditorScreen` 텍스트 context menu 액션 hub 의 4 arm(`Cut`/`Copy`/`Paste`/`Delete`)이
     * 각각의 host 결선 콜백을 호출한다. arm 이 no-op 으로 치환되면 메뉴 tap 이 host 에 도달하지
     * 못하는 축퇴가 컴파일 에러 없이 통과한다.
     */
    @Test
    fun editorScreenMenuHubDispatchesAllFourActionsToTheirHostCallbacks() {
        val requiredArms = listOf(
            "TextContextMenuAction.Cut -> onCutAction()",
            "TextContextMenuAction.Copy -> onCopyAction()",
            "TextContextMenuAction.Paste -> onPasteAction()",
            "TextContextMenuAction.Delete -> onDeleteAction()"
        )
        for (arm in requiredArms) {
            assertWithMessage(
                "EditorScreen 소스에서 메뉴 액션 hub 의 '$arm' arm(본문 들여쓰기 공백 12칸)을" +
                    " 찾지 못했다 — 항목 tap 이 host 콜백으로 위임되지 않는 no-op 으로 치환됐다." +
                    " 이는 결선 드리프트 신호이지 오탐이 아니다"
            )
                .that(editorScreenSource)
                .containsMatch("(?m)^ {12}" + Regex.escape(arm) + "$")
        }
    }

    /**
     * 축 ③ — `EditorScreen` → `EditorCanvas` 하향 전달 6행 family. `selection`/`textContextMenuRequest`
     * /`textContextMenuActions`/`isTextContextMenuActionEnabled`/`onTextContextMenuDismiss` 5개
     * 단독 행과, wrapper(`onTextContextMenuAction = { action ->` 블록 안에
     * `onTextContextMenuAction(action)` 과 `imeCoordinator.resetBuffer()` 를 함께 포함)를 검사한다.
     * `isTextContextMenuActionEnabled` 누락은 "붙여넣기 비활성" 축을 `EditorCanvas` 기본값 `{ true }`
     * 로 조용히 소멸시키고 컴파일은 통과하는 둘째 홉 축퇴다.
     */
    @Test
    fun editorScreenPassesTextContextMenuStateAndCallbacksDownToEditorCanvas() {
        val requiredLines = listOf(
            "selection = selection,",
            "textContextMenuRequest = renderedTextContextMenuRequest,",
            "textContextMenuActions = textContextMenuActions,",
            "isTextContextMenuActionEnabled = textContextMenuActionEnabled,",
            "onTextContextMenuDismiss = onTextContextMenuDismiss,"
        )
        for (line in requiredLines) {
            assertWithMessage(
                "EditorScreen 소스에서 EditorCanvas 하향 전달 '$line'(본문 들여쓰기 공백 20칸)을" +
                    " 찾지 못했다 — 텍스트 selection/context menu 인자 전달이 누락되거나" +
                    " EditorCanvas 의 기본값으로 조용히 축퇴됐다. 이는 결선 드리프트 신호이지" +
                    " 오탐이 아니다"
            )
                .that(editorScreenSource)
                .containsMatch("(?m)^ {20}" + Regex.escape(line) + "$")
        }

        val wrapperBlock = Regex(
            """onTextContextMenuAction = \{ action ->([\s\S]{0,400}?)\n {20}\},"""
        ).find(editorScreenSource)?.groupValues?.get(1)
        assertWithMessage(
            "EditorScreen 소스에서 EditorCanvas 로 전달되는 onTextContextMenuAction wrapper 블록" +
                "(닫는 괄호 들여쓰기 20칸)을 찾지 못했다 — wrapper 가 제거되고 원 hub 값이 그대로" +
                " 전달되면 imeCoordinator.resetBuffer() 결선이 소멸한다. 이는 결선 드리프트" +
                " 신호이지 오탐이 아니다"
        ).that(wrapperBlock).isNotNull()

        assertWithMessage(
            "onTextContextMenuAction wrapper 블록이 원 hub(onTextContextMenuAction(action))를" +
                " 호출하지 않는다 — 실제 블록=$wrapperBlock"
        ).that(wrapperBlock).containsMatch("""onTextContextMenuAction\(action\)""")

        assertWithMessage(
            "onTextContextMenuAction wrapper 블록이 imeCoordinator.resetBuffer() 를 호출하지" +
                " 않는다 — 잘라내기·붙여넣기·삭제가 IME buffer 를 초기화하지 못하는 드리프트다." +
                " 실제 블록=$wrapperBlock"
        ).that(wrapperBlock).containsMatch("""imeCoordinator\.resetBuffer\(\)""")

        assertWithMessage(
            "onTextContextMenuAction wrapper 블록이 'action != TextContextMenuAction.Copy' 조건으로" +
                " resetBuffer() 를 감싸지 않는다 — 조건이 삭제되면 복사에서도 IME buffer 가" +
                " 초기화되는 드리프트이며 자동 테스트는 여전히 GREEN 일 수 있다. 실제 블록=" +
                "$wrapperBlock"
        ).that(wrapperBlock)
            .containsMatch("""if \(action != TextContextMenuAction\.Copy\) imeCoordinator\.resetBuffer\(\)""")
    }

    /**
     * 축 ④ — `EditorScreenHost` 가 `EditorScreen` 의 클립보드 콜백 5 인자를
     * `LocalTextClipboardHost`(`clipboardHost`) 로 전부 라우팅한다. 한 인자라도 누락되면
     * `EditorScreen` 이 요구하는 필수 인자(축 ①)가 없어 컴파일이 깨지므로, 이 축은 그 대신
     * "다른 seam(리터럴 no-op 등)으로 치환"되는 조용한 축퇴를 잡는다.
     */
    @Test
    fun editorScreenHostRoutesAllFiveClipboardArgumentsToTheClipboardHost() {
        val requiredRoutings = listOf(
            "onCutAction = { clipboardHost.cut(editorViewModel) },",
            "onCopyAction = { clipboardHost.copy(editorViewModel) },",
            "onPasteAction = { clipboardHost.paste(editorViewModel) },",
            "onDeleteAction = { clipboardHost.delete(editorViewModel) },",
            "canPasteFromHost = { clipboardHost.canPaste() },"
        )
        for (routing in requiredRoutings) {
            assertWithMessage(
                "EditorScreenHost 소스에서 '$routing'(본문 들여쓰기 공백 12칸)을 찾지 못했다 —" +
                    " EditorScreen 호출부의 클립보드 인자 라우팅이 다른 seam 으로 치환됐다. 이는" +
                    " 결선 드리프트 신호이지 오탐이 아니다"
            )
                .that(editorScreenHostSource)
                .containsMatch("(?m)^ {12}" + Regex.escape(routing) + "$")
        }
    }

    /**
     * 축 ⑤ — `EditorScreen` 키 결선의 `onClipboardAction` 블록이 3 arm(`Cut`/`Copy`/`Paste`) 모두
     * 각각의 host 결선 콜백을 호출한다. arm 이 no-op 으로 치환되거나 블록 자체가 사라지면 Ctrl+X/C/V
     * · `Key.Cut`/`Key.Copy`/`Key.Paste` 전용 키가 host 에 도달하지 못하는 축퇴가 컴파일 에러 없이
     * 통과한다.
     */
    @Test
    fun editorScreenClipboardActionBlockDispatchesAllThreeActionsToTheirHostCallbacks() {
        val blockHeader = "onClipboardAction = \\{ action ->"
        assertWithMessage(
            "EditorScreen 소스에서 키 결선 'onClipboardAction = { action ->' 블록 헤더(본문" +
                " 들여쓰기 공백 24칸)를 찾지 못했다 — 키 결선이 제거되거나 다른 형태로 치환됐다." +
                " 이는 결선 드리프트 신호이지 오탐이 아니다"
        )
            .that(editorScreenSource)
            .containsMatch("(?m)^ {24}" + blockHeader + "$")

        val requiredArms = listOf(
            "ClipboardAction.Cut -> onCutAction()",
            "ClipboardAction.Copy -> onCopyAction()",
            "ClipboardAction.Paste -> onPasteAction()"
        )
        for (arm in requiredArms) {
            assertWithMessage(
                "EditorScreen 소스에서 키 결선 onClipboardAction 블록의 '$arm' arm(본문 들여쓰기" +
                    " 공백 32칸)을 찾지 못했다 — Ctrl+X/C/V · Key.Cut/Copy/Paste 전용 키가 host" +
                    " 콜백으로 위임되지 않는 no-op 으로 치환됐다. 이는 결선 드리프트 신호이지" +
                    " 오탐이 아니다"
            )
                .that(editorScreenSource)
                .containsMatch("(?m)^ {32}" + Regex.escape(arm) + "$")
        }
    }

    /**
     * 축 ⑥ — 전체 선택 메뉴 hub 결선(editor Spec §24.4) 3요소. (a) `EditorScreen` 텍스트 context menu 액션
     * hub 의 `SelectAll` arm 이 `editorViewModel.dispatch(EditorCommand.SelectPageText)` 를
     * 직접 호출한다(host 콜백 경유가 아니다 — 전체 선택은 클립보드와 무관). (b) hub 말미의 소거
     * 호출이 `SelectAll` 을 예외로 두는 조건문(editor Spec §24.5 의 유일한 예외)이 존재한다. (c) `EditorCanvas`
     * 로 전달되는 wrapper 블록이 `imeCoordinator.finalizeComposingIfActive()`(SelectAll
     * 조건) → `onTextContextMenuAction(action)`(hub 호출) → `imeCoordinator.resetBuffer()`(Copy
     * 제외 조건) 3행을 **이 순서로** 포함한다(I-EE7 생산자 규율, 축 ⑦ 과 동형인 indexOf +
     * isInOrder 판정). 세 요소 중 하나라도 사라지거나 순서가 흐트러지면 전체 선택 후 방금 세운
     * 선택이 즉시 소거되거나 진행 중이던 조합이 유실되는 축퇴가 컴파일 에러 없이 통과한다.
     */
    @Test
    fun editorScreenSelectAllHubDispatchesSelectPageTextAndSkipsCollapse() {
        assertWithMessage(
            "EditorScreen 소스에서 메뉴 액션 hub 의 SelectAll arm" +
                " 'TextContextMenuAction.SelectAll -> editorViewModel.dispatch(EditorCommand.SelectPageText)'" +
                "(본문 들여쓰기 공백 12칸)을 찾지 못했다 — 전체 선택 항목 tap 이 SelectPageText 를" +
                " dispatch 하지 않는 no-op 으로 치환됐다. 이는 결선 드리프트 신호이지 오탐이 아니다"
        )
            .that(editorScreenSource)
            .containsMatch(
                "(?m)^ {12}TextContextMenuAction\\.SelectAll -> " +
                    "editorViewModel\\.dispatch\\(EditorCommand\\.SelectPageText\\)$"
            )

        assertWithMessage(
            "EditorScreen 소스에서 hub 말미의 'if (action != TextContextMenuAction.SelectAll)" +
                " editorViewModel.collapseSelectionIfActive()' 소거 예외(본문 들여쓰기 공백 8칸)를" +
                " 찾지 못했다 — 전체 선택 직후 방금 세운 선택이 무조건 소거로 즉시 접히는 축퇴다." +
                " 이는 결선 드리프트 신호이지 오탐이 아니다"
        )
            .that(editorScreenSource)
            .containsMatch(
                "(?m)^ {8}if \\(action != TextContextMenuAction\\.SelectAll\\) " +
                    "editorViewModel\\.collapseSelectionIfActive\\(\\)$"
            )

        val wrapperBlock = Regex(
            """onTextContextMenuAction = \{ action ->([\s\S]{0,400}?)\n {20}\},"""
        ).find(editorScreenSource)?.groupValues?.get(1)
        assertWithMessage(
            "EditorScreen 소스에서 EditorCanvas 로 전달되는 onTextContextMenuAction wrapper 블록을" +
                " 찾지 못했다(축 ③ 전제 재확인)"
        ).that(wrapperBlock).isNotNull()

        val requiredWrapperLines = listOf(
            "if (action == TextContextMenuAction.SelectAll) imeCoordinator.finalizeComposingIfActive()",
            "onTextContextMenuAction(action)",
            "if (action != TextContextMenuAction.Copy) imeCoordinator.resetBuffer()"
        )
        val wrapperIndices = requiredWrapperLines.map { line ->
            val index = wrapperBlock!!.indexOf(line)
            assertWithMessage(
                "onTextContextMenuAction wrapper 블록에서 '$line' 을 찾지 못했다 — 전체 선택이" +
                    " 진행 중이던 IME 조합을 확정하지 못하거나 hub 호출·buffer 리셋이 소멸하는" +
                    " 드리프트다. 실제 블록=$wrapperBlock"
            ).that(index).isAtLeast(0)
            index
        }
        assertWithMessage(
            "onTextContextMenuAction wrapper 블록의 3행이 finalizeComposingIfActive →" +
                " onTextContextMenuAction → resetBuffer 순서가 아니다 — 실제 블록=$wrapperBlock"
        ).that(wrapperIndices).isInOrder()
    }

    /**
     * 축 ⑦ — 키 결선 본문(`EditorKeyRouting.kt` 의 `handleEditorPreviewKey`)의 `CtrlShortcutAction.SelectAll` arm 이
     * `onFinalizeComposing()` · `onCommand(EditorCommand.SelectPageText)` · `onResetBuffer()`
     * 3행을 **이 순서**로 포함한다(Undo/Redo arm 과 동형인 선택 생산자 규율, I-EE7). arm 이
     * no-op 으로 치환되거나 호출 순서가 흐트러지면 Ctrl+A 가 host 에 도달하지 못하거나 조합·buffer
     * 규율이 깨지는 축퇴가 컴파일 에러 없이 통과한다.
     */
    @Test
    fun editorScreenCtrlShortcutSelectAllArmFinalizesDispatchesAndResetsInOrder() {
        val armBlock = Regex(
            """CtrlShortcutAction\.SelectAll -> \{([\s\S]{0,400}?)\n {12}\}"""
        ).find(keyRoutingSource)?.groupValues?.get(1)
        assertWithMessage(
            "EditorKeyRouting 소스에서 키 결선 'CtrlShortcutAction.SelectAll -> {' 블록을 찾지 못했다 —" +
                " Ctrl+A 결선이 제거되거나 다른 형태로 치환됐다. 이는 결선 드리프트 신호이지 오탐이" +
                " 아니다"
        ).that(armBlock).isNotNull()

        val requiredLines = listOf("onFinalizeComposing()", "onCommand(EditorCommand.SelectPageText)", "onResetBuffer()")
        val indices = requiredLines.map { line ->
            val index = armBlock!!.indexOf(line)
            assertWithMessage(
                "EditorKeyRouting 소스에서 CtrlShortcutAction.SelectAll 블록의 '$line' 을 찾지 못했다 —" +
                    " Ctrl+A 가 host 에 도달하지 못하거나 조합·buffer 규율이 깨지는 no-op 으로" +
                    " 치환됐다. 실제 블록=$armBlock"
            ).that(index).isAtLeast(0)
            index
        }
        assertWithMessage(
            "CtrlShortcutAction.SelectAll 블록의 3행이 onFinalizeComposing → onCommand → onResetBuffer" +
                " 순서가 아니다 — 실제 블록=$armBlock"
        ).that(indices).isInOrder()
    }

    private companion object {
        private const val EDITOR_SCREEN_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt"
        private const val EDITOR_SCREEN_HOST_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt"
        private const val KEY_ROUTING_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorKeyRouting.kt"
    }
}
