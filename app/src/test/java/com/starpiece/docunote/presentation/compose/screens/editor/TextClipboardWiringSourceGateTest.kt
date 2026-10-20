package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 텍스트 클립보드 결선(잘라내기 · 복사 · 붙여넣기 · 전체 선택 · 삭제) **결선 좌표** 소스 드리프트
 * 게이트 —
 * `EditorScreen` 의 필수 인자화 · 메뉴 액션 hub(명령 허브 `EditorCommandHub.onTextContextMenuAction`) ·
 * `EditorCanvas` 로의 하향 전달 · `EditorScreenHost` 의 host seam 결선이 실제로 소스에 존재하는지를 자동 증거로 닫는다(선례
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
    private val commandHubSource: String by lazy { File(COMMAND_HUB_SOURCE_PATH).readText() }

    /** 명령 허브의 `fun onTextContextMenuAction(` 본문(4칸 들여쓰기 닫는 중괄호까지) — 메뉴 액션 hub. */
    private val hubTextMenuMethod: String? by lazy {
        val idx = commandHubSource.indexOf("fun onTextContextMenuAction(")
        val end = if (idx < 0) -1 else commandHubSource.indexOf("\n    }", idx)
        if (idx < 0 || end < 0) null else commandHubSource.substring(idx, end)
    }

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
     * 축 ② — 텍스트 context menu 액션 hub(명령 허브 `onTextContextMenuAction`)의 4 arm(`Cut`/`Copy`/`Paste`/`Delete`)이
     * 클립보드 동작 묶음의 각 동작을 호출하고, `EditorScreen` 이 그 묶음을 클립보드 콜백 4 인자로 채운다. arm 이 no-op 으로
     * 치환되거나 묶음이 다른 콜백으로 채워지면 메뉴 tap 이 host 에 도달하지 못하는 축퇴가 컴파일 에러 없이 통과한다.
     */
    @Test
    fun editorScreenMenuHubDispatchesAllFourActionsToTheirHostCallbacks() {
        assertWithMessage(
            "EditorCommandHub 소스에서 fun onTextContextMenuAction( 본문을 찾지 못했다 — 메뉴 액션 hub 가 제거됐거나" +
                " 형태가 이탈했다"
        ).that(hubTextMenuMethod).isNotNull()
        val requiredArms = listOf(
            "TextContextMenuAction.Cut -> actions.cut()",
            "TextContextMenuAction.Copy -> actions.copy()",
            "TextContextMenuAction.Paste -> actions.paste()",
            "TextContextMenuAction.Delete -> actions.delete()"
        )
        for (arm in requiredArms) {
            assertWithMessage(
                "메뉴 액션 hub 에서 '$arm' arm(본문 들여쓰기 공백 12칸)을 찾지 못했다 — 항목 tap 이 host" +
                    " 콜백으로 위임되지 않는 no-op 으로 치환됐다. 이는 결선 드리프트 신호이지 오탐이 아니다." +
                    " 실제 본문=$hubTextMenuMethod"
            )
                .that(hubTextMenuMethod)
                .containsMatch("(?m)^ {12}" + Regex.escape(arm) + "$")
        }
        assertWithMessage(
            "EditorScreen 이 클립보드 동작 묶음을 클립보드 콜백 4 인자(cut = onCutAction, copy = onCopyAction," +
                " paste = onPasteAction, delete = onDeleteAction)로 채우지 않는다 — 이는 결선 드리프트 신호이지" +
                " 오탐이 아니다"
        )
            .that(editorScreenSource)
            .contains(
                "EditorClipboardActions(cut = onCutAction, copy = onCopyAction, paste = onPasteAction, delete = onDeleteAction)"
            )
    }

    /**
     * 축 ③ — `EditorScreen` → `EditorCanvas` 하향 전달 family. 캔버스 호출의 `selection = selection,` · `textMenu = canvasTextMenu,`
     * 와, 텍스트 메뉴 묶음(`TextMenuBinding(`)의 `request = renderedTextContextMenuRequest,` / `actions = textContextMenuActions,` /
     * `isActionEnabled = textContextMenuActionEnabled,` / `onDismiss = onTextContextMenuDismiss,` 4행과 명령 허브에 결선된
     * `onAction = onTextContextMenuAction,` 전달 + 허브 메서드의 `imeCoordinator.resetBuffer()`(복사 제외 조건)를 검사한다.
     * 묶음 필드는 기본값이 없어 누락은 컴파일이 잡지만, 다른 값(리터럴 `{ true }` 등)으로 치환되는 축퇴는 이 축이 잡는다.
     */
    @Test
    fun editorScreenPassesTextContextMenuStateAndCallbacksDownToEditorCanvas() {
        for (line in listOf("selection = selection,", "textMenu = canvasTextMenu,")) {
            assertWithMessage(
                "EditorScreen 소스에서 EditorCanvas 하향 전달 '$line'(본문 들여쓰기 공백 16칸)을 찾지 못했다 — 이는 결선" +
                    " 드리프트 신호이지 오탐이 아니다"
            )
                .that(editorScreenSource)
                .containsMatch("(?m)^ {16}" + Regex.escape(line) + "$")
        }
        val textMenuBlock = Regex("""TextMenuBinding\(([\s\S]*?)\n {16}\)""").find(editorScreenSource)?.groupValues?.get(1)
        assertWithMessage("EditorScreen 소스에서 텍스트 메뉴 묶음 TextMenuBinding( 블록(닫는 괄호 16칸)을 찾지 못했다")
            .that(textMenuBlock).isNotNull()
        val requiredLines = listOf(
            "request = renderedTextContextMenuRequest,",
            "actions = textContextMenuActions,",
            "isActionEnabled = textContextMenuActionEnabled,",
            "onDismiss = onTextContextMenuDismiss,"
        )
        for (line in requiredLines) {
            assertWithMessage(
                "텍스트 메뉴 묶음에서 '$line'(본문 들여쓰기 공백 20칸)을 찾지 못했다 — 텍스트 context menu 인자 전달이" +
                    " 다른 값으로 축퇴됐다. 이는 결선 드리프트 신호이지 오탐이 아니다. 실제 블록=$textMenuBlock"
            )
                .that(textMenuBlock)
                .containsMatch("(?m)^ {20}" + Regex.escape(line) + "$")
        }

        assertWithMessage(
            "텍스트 메뉴 묶음의 'onAction = onTextContextMenuAction,'(본문 들여쓰기 공백 20칸)과 그 값의 명령 허브 결선" +
                "('val onTextContextMenuAction: (TextContextMenuAction) -> Unit = commandHub::onTextContextMenuAction')을" +
                " 찾지 못했다 — 허브를 거치지 않는 값이 전달되면 IME buffer 초기화 결선이 소멸한다. 이는 결선 드리프트 신호이지" +
                " 오탐이 아니다"
        ).that(
            Regex("(?m)^ {20}" + Regex.escape("onAction = onTextContextMenuAction,") + "$")
                .containsMatchIn(textMenuBlock.orEmpty()) &&
                editorScreenSource.contains(
                    "val onTextContextMenuAction: (TextContextMenuAction) -> Unit = commandHub::onTextContextMenuAction"
                )
        ).isTrue()

        assertWithMessage(
            "메뉴 액션 hub 가 'action != TextContextMenuAction.Copy' 조건으로 imeCoordinator.resetBuffer() 를 부르지" +
                " 않는다 — 잘라내기·붙여넣기·삭제가 IME buffer 를 초기화하지 못하거나, 조건이 삭제돼 복사에서도" +
                " 초기화되는 드리프트다. 실제 본문=$hubTextMenuMethod"
        ).that(hubTextMenuMethod)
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
                " 들여쓰기 공백 20칸)를 찾지 못했다 — 키 결선이 제거되거나 다른 형태로 치환됐다." +
                " 이는 결선 드리프트 신호이지 오탐이 아니다"
        )
            .that(editorScreenSource)
            .containsMatch("(?m)^ {20}" + blockHeader + "$")

        val requiredArms = listOf(
            "ClipboardAction.Cut -> onCutAction()",
            "ClipboardAction.Copy -> onCopyAction()",
            "ClipboardAction.Paste -> onPasteAction()"
        )
        for (arm in requiredArms) {
            assertWithMessage(
                "EditorScreen 소스에서 키 결선 onClipboardAction 블록의 '$arm' arm(본문 들여쓰기" +
                    " 공백 28칸)을 찾지 못했다 — Ctrl+X/C/V · Key.Cut/Copy/Paste 전용 키가 host" +
                    " 콜백으로 위임되지 않는 no-op 으로 치환됐다. 이는 결선 드리프트 신호이지" +
                    " 오탐이 아니다"
            )
                .that(editorScreenSource)
                .containsMatch("(?m)^ {28}" + Regex.escape(arm) + "$")
        }
    }

    /**
     * 축 ⑥ — 전체 선택 메뉴 hub 결선(editor Spec §24.4) 3요소. (a) 텍스트 context menu 액션 hub(명령 허브
     * `onTextContextMenuAction`)의 `SelectAll` arm 이 `editorViewModel.dispatch(EditorCommand.SelectPageText)` 를
     * 직접 호출한다(host 콜백 경유가 아니다 — 전체 선택은 클립보드와 무관). (b) hub 말미의 소거
     * 호출이 `SelectAll` 을 예외로 두는 조건문(editor Spec §24.5 의 유일한 예외)이 존재한다. (c) hub 본문이
     * `imeCoordinator.finalizeComposingIfActive()`(SelectAll 조건) → `SelectAll` arm dispatch → 소거 예외 →
     * `imeCoordinator.resetBuffer()`(Copy 제외 조건)를 **이 순서로** 포함한다(I-EE7 생산자 규율, 축 ⑦ 과 동형인
     * indexOf + isInOrder 판정). 하나라도 사라지거나 순서가 흐트러지면 전체 선택 후 방금 세운 선택이 즉시
     * 소거되거나 진행 중이던 조합이 유실되는 축퇴가 컴파일 에러 없이 통과한다.
     */
    @Test
    fun editorScreenSelectAllHubDispatchesSelectPageTextAndSkipsCollapse() {
        assertWithMessage(
            "EditorCommandHub 소스에서 fun onTextContextMenuAction( 본문을 찾지 못했다 — 메뉴 액션 hub 가 제거됐거나" +
                " 형태가 이탈했다"
        ).that(hubTextMenuMethod).isNotNull()
        val hub = hubTextMenuMethod!!

        assertWithMessage(
            "메뉴 액션 hub 에서 SelectAll arm" +
                " 'TextContextMenuAction.SelectAll -> editorViewModel.dispatch(EditorCommand.SelectPageText)'" +
                "(본문 들여쓰기 공백 12칸)을 찾지 못했다 — 전체 선택 항목 tap 이 SelectPageText 를" +
                " dispatch 하지 않는 no-op 으로 치환됐다. 이는 결선 드리프트 신호이지 오탐이 아니다"
        )
            .that(hub)
            .containsMatch(
                "(?m)^ {12}TextContextMenuAction\\.SelectAll -> " +
                    "editorViewModel\\.dispatch\\(EditorCommand\\.SelectPageText\\)$"
            )

        assertWithMessage(
            "메뉴 액션 hub 말미의 'if (action != TextContextMenuAction.SelectAll)" +
                " editorViewModel.collapseSelectionIfActive()' 소거 예외(본문 들여쓰기 공백 8칸)를" +
                " 찾지 못했다 — 전체 선택 직후 방금 세운 선택이 무조건 소거로 즉시 접히는 축퇴다." +
                " 이는 결선 드리프트 신호이지 오탐이 아니다"
        )
            .that(hub)
            .containsMatch(
                "(?m)^ {8}if \\(action != TextContextMenuAction\\.SelectAll\\) " +
                    "editorViewModel\\.collapseSelectionIfActive\\(\\)$"
            )

        val requiredLines = listOf(
            "if (action == TextContextMenuAction.SelectAll) imeCoordinator.finalizeComposingIfActive()",
            "TextContextMenuAction.SelectAll -> editorViewModel.dispatch(EditorCommand.SelectPageText)",
            "if (action != TextContextMenuAction.SelectAll) editorViewModel.collapseSelectionIfActive()",
            "if (action != TextContextMenuAction.Copy) imeCoordinator.resetBuffer()"
        )
        val indices = requiredLines.map { line ->
            val index = hub.indexOf(line)
            assertWithMessage(
                "메뉴 액션 hub 에서 '$line' 을 찾지 못했다 — 전체 선택이 진행 중이던 IME 조합을 확정하지 못하거나" +
                    " dispatch·소거 예외·buffer 리셋이 소멸하는 드리프트다. 실제 본문=$hub"
            ).that(index).isAtLeast(0)
            index
        }
        assertWithMessage(
            "메뉴 액션 hub 의 4행이 finalizeComposingIfActive → SelectAll dispatch → 소거 예외 → resetBuffer 순서가" +
                " 아니다 — 실제 본문=$hub"
        ).that(indices).isInOrder()
    }

    /**
     * 축 ⑦ — 키 결선 본문(`EditorKeyRouting.kt` 의 `handleEditorPreviewKey`)의 `CtrlShortcutAction.SelectAll` arm 이
     * `onFinalizeComposing()` · `onCommand(EditorCommand.SelectPageText)` · `onResetBuffer()`
     * 3행을 **이 순서**로 포함한다(Undo/Redo arm 과 동형인 선택 생산자 규율, I-EE7). arm 이
     * no-op 으로 치환되거나 호출 순서가 흐트러지면 Ctrl+A 가 host 에 도달하지 못하거나 조합·buffer
     * 규율이 깨지는 축퇴가 컴파일 에러 없이 통과한다.
     */
    @Test
    fun keyRoutingCtrlShortcutSelectAllArmFinalizesDispatchesAndResetsInOrder() {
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
        private const val COMMAND_HUB_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorCommandHub.kt"
        private const val KEY_ROUTING_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorKeyRouting.kt"
    }
}
