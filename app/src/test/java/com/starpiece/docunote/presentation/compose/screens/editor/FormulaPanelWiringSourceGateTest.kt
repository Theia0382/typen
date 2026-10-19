package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 수식 편집 패널의 편집 화면 결선(ADR-0289 · 0290 · 0291) — 기본값이 있는 결선 인자(`EditorCanvas(formulaPanel = …)` ·
 * `ToolbarPanel(onFormulaInsertRequested = …)`)와 효과 선언 순서는 컴파일이 누락을 막지 못하므로 소스로 고정한다. 세션 재개
 * 판정 자체는 순수 함수 [shouldResumeImeAfterFormulaPanel] 로 시험한다.
 */
class FormulaPanelWiringSourceGateTest {

    private val editorScreen: String by lazy { File(EDITOR_SCREEN_SOURCE_PATH).readText() }
    private val editorCanvas: String by lazy { File(EDITOR_CANVAS_SOURCE_PATH).readText() }

    @Test
    fun `세션 재개는 재개 대기 표지가 서 있고 양보가 0 일 때만이다`() {
        assertThat(shouldResumeImeAfterFormulaPanel(pendingResume = true, editableFocusClaims = 0)).isTrue()
        assertThat(shouldResumeImeAfterFormulaPanel(pendingResume = true, editableFocusClaims = 1)).isFalse()
        assertThat(shouldResumeImeAfterFormulaPanel(pendingResume = false, editableFocusClaims = 0)).isFalse()
    }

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
    fun `세션 재개 효과는 세션 효과 뒤에 선언되고 패널 닫힘 트리거로 켠다`() {
        val sessionEffects = editorScreen.indexOf("ImeSessionEffects(")
        val resume = editorScreen.indexOf("shouldResumeImeAfterFormulaPanel(")
        assertWithMessage("ImeSessionEffects( 호출을 찾지 못했다").that(sessionEffects).isAtLeast(0)
        assertWithMessage("shouldResumeImeAfterFormulaPanel( 호출을 찾지 못했다").that(resume).isAtLeast(0)
        assertWithMessage("세션 재개 효과가 ImeSessionEffects 보다 앞에 선언됐다 — 양보 해제의 선택 접기와 엇갈린다")
            .that(resume).isGreaterThan(sessionEffects)
        assertThat(editorScreen).contains("imeSession.activate(ImeSessionTrigger.FORMULA_PANEL_CLOSED)")
        assertWithMessage("재개 대기 표지를 ON_PAUSE 에서 내리는 관찰자가 없다 — 앱 전환 뒤 복귀에서 세션이 되살아날 수 있다")
            .that(editorScreen).containsMatch("""Lifecycle\.Event\.ON_PAUSE\)\s*formulaPanelResumePending\s*=\s*false""")
    }

    private companion object {
        const val EDITOR_SCREEN_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt"
        const val EDITOR_CANVAS_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt"
    }
}
