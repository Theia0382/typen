package com.starpiece.docunote.ui.editor.layers

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.model.CursorPosition
import com.starpiece.docunote.domain.editor.model.EditorState
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.test.TestFixtures
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * TextLayer Composable Recomposition 테스트 (DOCUNOTE-86 Stage 6)
 *
 * 테스트 목표:
 * - EditorState 변경 시 Recomposition 검증
 * - Document 변경 시 Recomposition 검증
 * - StateFlow collectAsState 패턴 검증
 *
 * 완료 기준:
 * - 단일 setContent + mutableStateOf 패턴 사용
 * - Recomposition 추적 테스트 통과
 * - ./gradlew :app:connectedAndroidTest --tests TextLayerTest 통과
 *
 * Note: 이 테스트는 Recomposition 동작만 검증합니다.
 * 실제 렌더링 결과는 별도 통합 테스트(EditorCanvasTest)에서 검증합니다.
 */
@RunWith(AndroidJUnit4::class)
class TextLayerTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun createTestDocument(): Document {
        val section = Section()
        val paragraph = Paragraph()
        val run = Run(
            text = "Hello World",
            format = TextFormat(
                fontFamily = FontFamily.SANS_SERIF,
                fontSize = 28, // 14pt * 2
                bold = false,
                italic = false,
                underline = false
            )
        )
        paragraph.addElement(run)
        section.addParagraph(paragraph)

        return Document().apply {
            addSection(section)
        }
    }

    private fun createTestEditorState(document: Document): EditorState {
        val section = document.sections.first()
        val paragraph = section.paragraphs.first()

        return EditorState(
            cursorPosition = CursorPosition(
                section = section,
                paragraph = paragraph,
                offset = 0
            ),
            selection = null,
            currentFormat = SimpleTextFormat()
        )
    }

    /**
     * Task 3.1: EditorState 변경 시 Recomposition
     *
     * 패턴: 단일 setContent + mutableStateOf
     *
     * Stage 6: TestFixtures를 사용하여 RenderingViewModel 생성
     */
    @Test
    fun textLayer_recomposesOnStateChange() {
        // Given: mutableStateOf로 관리되는 editorState
        val document = createTestDocument()
        var editorState by mutableStateOf(createTestEditorState(document))

        val getParagraphBounds: (Paragraph) -> RectEMU = {
            RectEMU(0, 0, 5000000, 500000)
        }

        // Stage 6: TestFixtures로 RenderingViewModel 생성
        val renderingViewModel = TestFixtures.createRenderingViewModel(document)

        // When: 단일 setContent (mutableStateOf 패턴)
        composeTestRule.setContent {
            TextLayer(
                editorState = editorState,
                document = document,
                getParagraphBounds = getParagraphBounds,
                renderingViewModel = renderingViewModel
            )
        }

        composeTestRule.waitForIdle()

        // Then: editorState 변경 → Recomposition 트리거
        val paragraph = document.sections.first().paragraphs.first()
        editorState = editorState.copy(
            cursorPosition = CursorPosition(
                section = document.sections.first(),
                paragraph = paragraph,
                offset = 5 // 커서 이동
            )
        )

        composeTestRule.waitForIdle()

        // Verify: 크래시 없이 재구성 완료
        composeTestRule.onRoot().assertExists()
    }

    /**
     * Task 3.1: Document 변경 시 Recomposition
     *
     * 패턴: 단일 setContent + mutableStateOf
     *
     * Stage 6: TestFixtures를 사용하여 RenderingViewModel 생성
     */
    @Test
    fun textLayer_recomposesOnDocumentChange() {
        // Given: mutableStateOf로 관리되는 document
        var document by mutableStateOf(createTestDocument())
        val editorState = createTestEditorState(document)

        val getParagraphBounds: (Paragraph) -> RectEMU = {
            RectEMU(0, 0, 5000000, 500000)
        }

        // Stage 6: TestFixtures로 RenderingViewModel 생성
        var renderingViewModel = TestFixtures.createRenderingViewModel(document)

        // When: 단일 setContent (mutableStateOf 패턴)
        composeTestRule.setContent {
            TextLayer(
                editorState = editorState,
                document = document,
                getParagraphBounds = getParagraphBounds,
                renderingViewModel = renderingViewModel
            )
        }

        composeTestRule.waitForIdle()

        // Then: Document 변경 → Recomposition 트리거
        val newDocument = createTestDocument()
        val newParagraph = newDocument.sections.first().paragraphs.first()
        val newRun = Run(
            text = "Updated Text",
            format = TextFormat(
                fontFamily = FontFamily.SERIF,
                fontSize = 32,
                bold = true
            )
        )
        newParagraph.addElement(newRun)

        document = newDocument
        renderingViewModel = TestFixtures.createRenderingViewModel(newDocument)

        composeTestRule.waitForIdle()

        // Verify: 크래시 없이 재구성 완료
        composeTestRule.onRoot().assertExists()
    }

    /**
     * Task 3.1: StateFlow collectAsState 패턴 검증
     *
     * Note: TextLayer는 직접 StateFlow를 사용하지 않고,
     * EditorCanvas에서 collectAsState로 변환된 값을 받습니다.
     *
     * 이 테스트는 파라미터 변경 시 Recomposition이 정상 동작하는지 검증합니다.
     * (StateFlow → collectAsState → TextLayer 파라미터 전달 패턴 간접 검증)
     *
     * Stage 6: TestFixtures를 사용하여 RenderingViewModel 생성
     */
    @Test
    fun textLayer_usesCorrectStateFlowPattern() {
        // Given: mutableStateOf 패턴 (StateFlow collectAsState 시뮬레이션)
        val document = createTestDocument()
        var editorState by mutableStateOf(createTestEditorState(document))

        val getParagraphBounds: (Paragraph) -> RectEMU = {
            RectEMU(0, 0, 5000000, 500000)
        }

        // Stage 6: TestFixtures로 RenderingViewModel 생성
        val renderingViewModel = TestFixtures.createRenderingViewModel(document)

        // When: 단일 setContent (collectAsState 패턴 시뮬레이션)
        composeTestRule.setContent {
            // EditorCanvas에서 실제로 사용하는 패턴:
            // val editorViewState by editorViewModel.viewState.collectAsState()
            // TextLayer(editorState = editorViewState.editorState, ...)
            //
            // 테스트에서는 mutableStateOf로 동일한 동작 시뮬레이션
            TextLayer(
                editorState = editorState,
                document = document,
                getParagraphBounds = getParagraphBounds,
                renderingViewModel = renderingViewModel
            )
        }

        composeTestRule.waitForIdle()

        // Then: 상태 변경 시 Recomposition (collectAsState 패턴과 동일)
        val paragraph = document.sections.first().paragraphs.first()
        editorState = editorState.copy(
            cursorPosition = CursorPosition(
                section = document.sections.first(),
                paragraph = paragraph,
                offset = 10
            )
        )

        composeTestRule.waitForIdle()

        // Verify: StateFlow collectAsState 패턴 정상 동작 (크래시 없음)
        composeTestRule.onRoot().assertExists()
    }
}
