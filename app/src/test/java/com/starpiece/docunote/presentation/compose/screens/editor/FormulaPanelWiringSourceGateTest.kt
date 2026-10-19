package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 수식 편집 패널의 편집 화면 결선(ADR-0289 · 0290 · 0291 · 0292) — 기본값이 있는 결선 인자(`EditorCanvas(formulaPanel = …)` ·
 * `ToolbarPanel(onFormulaInsertRequested = …)` · `EditorScreen(onFormulaPanelOpenChanged = …)`)는 컴파일이 누락을 막지 못하므로
 * 소스로 고정한다. 세션 재개 판정 · 대기 해제 규칙 자체는 [ImeSessionControllerTest] 가, 콘텐츠 인셋 고정 · 해제 산식은
 * [EditorContentInsetsTest] 가 값으로 시험한다.
 */
class FormulaPanelWiringSourceGateTest {

    private val editorScreen: String by lazy { File(EDITOR_SCREEN_SOURCE_PATH).readText() }
    private val editorCanvas: String by lazy { File(EDITOR_CANVAS_SOURCE_PATH).readText() }
    private val editorScreenHost: String by lazy { File(EDITOR_SCREEN_HOST_SOURCE_PATH).readText() }

    @Test
    fun `편집 화면은 패널 결선 · 수식 tap · 수식 넣기를 모두 넘긴다`() {
        assertWithMessage("EditorCanvas( 호출에 formulaPanel = 결선이 없다 — 기본값 null 이라 패널이 조용히 뜨지 않는다")
            .that(editorScreen).containsMatch("""formulaPanel\s*=\s*canvasFormulaPanel""")
        assertWithMessage("CanvasInputCallbacks( 에 onFormulaTapped 결선이 없다")
            .that(editorScreen).containsMatch("""onFormulaTapped\s*=\s*\{[^}]*openEdit\(""")
        assertWithMessage("ToolbarPanel( 호출에 onFormulaInsertRequested 결선이 없다 — 기본값 {} 라 버튼이 조용히 무동작이다")
            .that(editorScreen).containsMatch("""onFormulaInsertRequested\s*=\s*\{""")
    }

    @Test
    fun `편집 캔버스는 입력 계층에 지점 아래 수식 질의와 수식 tap 콜백을 넘긴다`() {
        assertWithMessage("EditorInputLayer( 호출에 formulaAt = 결선이 없다 — 기본값이 언제나 null 이라 수식 tap 이 조용히 caret 배치가 된다")
            .that(editorCanvas).containsMatch("""formulaAt\s*=\s*\{[^}]*editorViewModel\.formulaAt\(""")
        assertThat(editorCanvas).containsMatch("""onFormulaTapped\s*=\s*onFormulaTapped""")
    }

    @Test
    fun `패널 닫힘 신호는 세션 상태기계에 전하고 재개 뒤 동작은 효과 열 콜백이 한다`() {
        assertWithMessage("닫힘 수집이 imeSession.onFormulaPanelClosed 로 재개 요청을 전하지 않는다 — 대기가 서지 않아 재개가 없다")
            .that(editorScreen).containsMatch("""closed\.collect\s*\{[^}]*imeSession\.onFormulaPanelClosed\(""")
        assertWithMessage("ImeSessionEffects( 에 onFormulaPanelResumed 결선이 없다 — 재개 뒤 키보드 표출 · 버퍼 초기화가 빠진다")
            .that(editorScreen).containsMatch("""onFormulaPanelResumed\s*=\s*\{[^}]*show\(\)[^}]*resetBuffer\(\)""")
        assertWithMessage("화면이 상태기계 밖에서 세션을 패널 닫힘 트리거로 켠다 — 재개 판정은 상태기계 하나가 한다")
            .that(editorScreen).doesNotContain("activate(ImeSessionTrigger.FORMULA_PANEL_CLOSED)")
    }

    @Test
    fun `호스트는 패널 열림 통지로 콘텐츠 인셋 하단을 고정하고 고정값을 Scaffold 인셋에 쓴다`() {
        assertWithMessage("EditorScreen( 호출에 onFormulaPanelOpenChanged = 결선이 없다 — 기본값 {} 라 편집 화면이 조용히 키보드로 준다")
            .that(editorScreenHost).containsMatch("""onFormulaPanelOpenChanged\s*=\s*\{""")
        assertWithMessage("콘텐츠 인셋이 editorContentInsets(…, 고정 하단) 에서 오지 않는다")
            .that(editorScreenHost).containsMatch("""contentInsets\s*=\s*editorContentInsets\(baseInsets,\s*imeInsets,\s*frozenContentBottomPx\)""")
        assertThat(editorScreenHost).containsMatch("""contentWindowInsets\s*=\s*contentInsets""")
        assertWithMessage("편집 화면이 패널 열림 여부를 호스트에 알리지 않는다")
            .that(editorScreen).containsMatch("""state\.map\s*\{\s*it\s*!=\s*null\s*\}""")
    }

    private companion object {
        const val EDITOR_SCREEN_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt"
        const val EDITOR_CANVAS_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt"
        const val EDITOR_SCREEN_HOST_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt"
    }
}
