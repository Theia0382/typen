package com.starpiece.docunote.ui.editor.layers

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.starpiece.docunote.data.file.LocalFileManager
import com.starpiece.docunote.data.repository.LocalDocumentRepository
import com.starpiece.docunote.data.serializer.JsonDocumentSerializer
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.viewmodel.EditorViewModel
import com.starpiece.docunote.presentation.viewmodel.EditorViewModelFactory
import com.starpiece.docunote.presentation.viewmodel.HandwritingViewModel
import com.starpiece.docunote.test.TestFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * InkLayer Box 크기 검증 테스트 (DOCUNOTE-88 Stage 26 Step 2 - Simplified)
 *
 * 테스트 목표:
 * - InkLayer의 Box가 실제로 크기 0인지 확인 (근본 원인 검증)
 * - fillMaxSize() 누락으로 인한 크기 문제 입증
 *
 * 예상 결과:
 * - ❌ FAIL: Box 크기가 0x0 (fillMaxSize() 누락으로 인한 근본 원인)
 * - 수정 후: Box 크기가 parent 크기와 동일
 *
 * 완료 기준:
 * - ./gradlew :app:connectedDebugAndroidTest --tests "*.InkLayerSizeTest" 실행 가능
 * - 테스트 결과가 근본 원인을 명확히 드러냄
 */
@RunWith(AndroidJUnit4::class)
class InkLayerSizeTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var handwritingViewModel: HandwritingViewModel

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext

        // Create test document
        val testDocument = Document()
        val section = Section()
        val paragraph = Paragraph()
        section.addParagraph(paragraph)
        testDocument.addSection(section)

        // Initialize ViewModels
        val fileManager = LocalFileManager(context)
        val serializer = JsonDocumentSerializer()
        val documentRepository = LocalDocumentRepository(fileManager, serializer)
        val mockEditorView = android.view.View(context)
        val factory = EditorViewModelFactory(context, documentRepository, mockEditorView)
        editorViewModel = factory.create(EditorViewModel::class.java)

        // Create HandwritingViewModel
        handwritingViewModel = HandwritingViewModel(editorViewModel)

        // Set initial document
        val renderingViewModel = TestFixtures.createRenderingViewModel(testDocument)
        editorViewModel.setRenderingViewModel(renderingViewModel)
    }

    /**
     * Test: InkLayer Box 크기가 0인지 확인 (근본 원인 검증)
     *
     * 검증:
     * - HandwritingInput 모드에서 InkLayer 렌더링
     * - onSizeChanged로 실제 Box 크기 측정
     * - 예상: width=0, height=0 (fillMaxSize() 누락)
     *
     * 이 테스트가 FAIL하면 root cause 확인:
     * - Box에 fillMaxSize() 없음 → 크기 0 → 터치 이벤트 못 받음
     */
    @Test
    fun inkLayerBox_withoutFillMaxSize_hasZeroSize() {
        // Given: HandwritingInput mode and size tracker
        var inputMode by mutableStateOf(InputMode.HandwritingInput)
        var measuredSize: IntSize? = null

        // When: Render InkLayer in 400x600dp parent
        composeTestRule.setContent {
            Box(
                modifier = Modifier
                    .size(400.dp, 600.dp)
                    .testTag("parent")
            ) {
                // Wrap InkLayer with size measurement
                Box(
                    modifier = Modifier
                        .onSizeChanged { size ->
                            measuredSize = size
                        }
                ) {
                    InkLayer(
                        inputMode = inputMode,
                        handwritingViewModel = handwritingViewModel,
                        enableTapGesture = false
                    )
                }
            }
        }

        composeTestRule.waitForIdle()

        // Then: Box size should be 0 (proving root cause)
        // Expected: FAIL due to missing fillMaxSize()
        assertTrue(
            "InkLayer Box should have zero size without fillMaxSize() " +
                    "(actual: width=${measuredSize?.width ?: "null"}, height=${measuredSize?.height ?: "null"})",
            measuredSize != null && measuredSize!!.width == 0 && measuredSize!!.height == 0
        )
    }

    /**
     * Test: Parent Box 크기 확인 (테스트 환경 검증)
     *
     * 검증:
     * - Parent Box가 정상적으로 400x600dp 크기를 가지는지 확인
     * - 테스트 환경이 올바르게 설정되었는지 검증
     */
    @Test
    fun parentBox_hasProperSize() {
        // Given: Parent box with explicit size
        var parentSize: IntSize? = null

        // When: Render parent box
        composeTestRule.setContent {
            Box(
                modifier = Modifier
                    .size(400.dp, 600.dp)
                    .onSizeChanged { size ->
                        parentSize = size
                    }
                    .testTag("parent")
            )
        }

        composeTestRule.waitForIdle()

        // Then: Parent should have non-zero size
        assertTrue(
            "Parent Box should have non-zero size (actual: ${parentSize})",
            parentSize != null && parentSize!!.width > 0 && parentSize!!.height > 0
        )
    }
}
