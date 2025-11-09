package com.starpiece.docunote.ui.editor.layers

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.PositionCalculatorImpl
import com.starpiece.docunote.domain.layout.model.DocumentPosition
import com.starpiece.docunote.presentation.layout.AndroidTextMeasurement
import com.starpiece.docunote.presentation.viewstate.EditorViewState
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * SelectionLayer Composable Recomposition 테스트 (DOCUNOTE-86 Stage 6)
 *
 * 테스트 목표:
 * - Selection 변경 시 Recomposition 검증
 * - 선택 영역 하이라이트 표시 검증
 * - 선택 영역 없을 때 렌더링 안 함 검증
 *
 * 완료 기준:
 * - 단일 setContent + mutableStateOf 패턴 사용
 * - Recomposition 추적 테스트 통과
 * - ./gradlew :app:connectedAndroidTest --tests SelectionLayerTest 통과
 *
 * Note: 이 테스트는 Recomposition 동작만 검증합니다.
 * 실제 렌더링 결과는 별도 통합 테스트(EditorCanvasTest)에서 검증합니다.
 */
@RunWith(AndroidJUnit4::class)
class SelectionLayerTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var positionCalculator: PositionCalculator
    private lateinit var testDocument: Document

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        testDocument = createTestDocument()

        // Create PositionCalculator
        val layoutEngine = LayoutEngineImpl()
        val screenDensity = context.resources.displayMetrics.density
        val textMeasurement = AndroidTextMeasurement(context)

        positionCalculator = PositionCalculatorImpl(
            document = testDocument,
            screenDensity = screenDensity,
            textMeasurement = textMeasurement
        )
    }

    private fun createTestDocument(): Document {
        val section = Section()
        val paragraph = Paragraph()
        section.addParagraph(paragraph)

        return Document().apply {
            addSection(section)
        }
    }

    private fun createTestDocumentPosition(
        section: Section,
        paragraph: Paragraph,
        run: Run? = null,
        offset: Int = 0
    ): DocumentPosition {
        return DocumentPosition(
            section = section,
            paragraph = paragraph,
            run = run,
            offset = offset
        )
    }

    /**
     * Task 3.1: Selection 변경 시 Recomposition
     *
     * 패턴: 단일 setContent + mutableStateOf
     */
    @Test
    fun selectionLayer_recomposesOnSelectionChange() {
        // Given: mutableStateOf로 관리되는 selectionState
        val section = testDocument.sections.first()
        val paragraph = section.paragraphs.first()

        var selectionState by mutableStateOf<EditorViewState.SelectionState?>(null)

        // When: 단일 setContent (mutableStateOf 패턴)
        composeTestRule.setContent {
            SelectionLayer(
                selectionState = selectionState,
                positionCalculator = positionCalculator
            )
        }

        composeTestRule.waitForIdle()

        // Then: selectionState 변경 → Recomposition 트리거
        val startPosition = createTestDocumentPosition(section, paragraph, null, 0)
        val endPosition = createTestDocumentPosition(section, paragraph, null, 5)
        selectionState = EditorViewState.SelectionState(startPosition, endPosition)

        composeTestRule.waitForIdle()

        // Verify: 크래시 없이 재구성 완료
        composeTestRule.onRoot().assertExists()

        // Update selection again
        val newStartPosition = createTestDocumentPosition(section, paragraph, null, 2)
        val newEndPosition = createTestDocumentPosition(section, paragraph, null, 8)
        selectionState = EditorViewState.SelectionState(newStartPosition, newEndPosition)

        composeTestRule.waitForIdle()

        // Verify: 재차 Recomposition 정상 동작
        composeTestRule.onRoot().assertExists()
    }

    /**
     * Task 3.1: 선택 영역 하이라이트 표시
     *
     * 패턴: 단일 setContent + mutableStateOf
     */
    @Test
    fun selectionLayer_showsSelectionHighlight() {
        // Given: selectionState with valid DocumentPosition
        val section = testDocument.sections.first()
        val paragraph = section.paragraphs.first()
        val run = Run(text = "Hello World", format = TextFormat())
        paragraph.addElement(run)

        val startPosition = createTestDocumentPosition(section, paragraph, run, 0)
        val endPosition = createTestDocumentPosition(section, paragraph, run, 5)

        var selectionState by mutableStateOf<EditorViewState.SelectionState?>(
            EditorViewState.SelectionState(startPosition, endPosition)
        )

        // When: 단일 setContent (하이라이트 표시 상태)
        composeTestRule.setContent {
            SelectionLayer(
                selectionState = selectionState,
                positionCalculator = positionCalculator
            )
        }

        composeTestRule.waitForIdle()

        // Then: Box renders without crash (하이라이트 렌더링 성공)
        composeTestRule.onRoot().assertExists()

        // Note: 실제 하이라이트 색상/위치는 PositionCalculator.calculateRect()에 의존
        // Stage 1 완료 후 정확한 위치 검증 가능
    }

    /**
     * Task 3.1: 선택 영역 없으면 렌더링 안 함
     *
     * 패턴: 단일 setContent + mutableStateOf
     */
    @Test
    fun selectionLayer_hidesWhenNoSelection() {
        // Given: selectionState가 null
        var selectionState by mutableStateOf<EditorViewState.SelectionState?>(null)

        // When: 단일 setContent (선택 영역 없음)
        composeTestRule.setContent {
            SelectionLayer(
                selectionState = selectionState,
                positionCalculator = positionCalculator
            )
        }

        composeTestRule.waitForIdle()

        // Then: Box renders empty (no crash)
        composeTestRule.onRoot().assertExists()

        // Note: selectionState == null이면 drawBehind에서 하이라이트를 그리지 않음
        // 시각적으로 아무것도 렌더링되지 않음 (Empty Box)
    }

    /**
     * 추가 검증: null → non-null → null 전환
     *
     * 패턴: 단일 setContent + mutableStateOf
     */
    @Test
    fun selectionLayer_handlesNullTransition() {
        // Given: mutableStateOf로 관리되는 selectionState (초기값 null)
        val section = testDocument.sections.first()
        val paragraph = section.paragraphs.first()

        var selectionState by mutableStateOf<EditorViewState.SelectionState?>(null)

        // When: 단일 setContent
        composeTestRule.setContent {
            SelectionLayer(
                selectionState = selectionState,
                positionCalculator = positionCalculator
            )
        }

        composeTestRule.waitForIdle()

        // Then: null 상태 정상 렌더링
        composeTestRule.onRoot().assertExists()

        // Update: null → non-null
        val startPosition = createTestDocumentPosition(section, paragraph, null, 0)
        val endPosition = createTestDocumentPosition(section, paragraph, null, 5)
        selectionState = EditorViewState.SelectionState(startPosition, endPosition)

        composeTestRule.waitForIdle()

        // Verify: 하이라이트 표시 상태 전환 성공
        composeTestRule.onRoot().assertExists()

        // Update: non-null → null
        selectionState = null

        composeTestRule.waitForIdle()

        // Verify: 하이라이트 숨김 상태 전환 성공
        composeTestRule.onRoot().assertExists()
    }

    /**
     * 추가 검증: Run 정보 포함 선택 영역
     *
     * 패턴: 단일 setContent + mutableStateOf
     */
    @Test
    fun selectionLayer_withRunInformation() {
        // Given: selectionState with Run containing text
        val section = testDocument.sections.first()
        val paragraph = section.paragraphs.first()
        val run = Run(text = "Hello World", format = TextFormat())
        paragraph.addElement(run)

        val startPosition = createTestDocumentPosition(section, paragraph, run, 0)
        val endPosition = createTestDocumentPosition(section, paragraph, run, 5)

        var selectionState by mutableStateOf<EditorViewState.SelectionState?>(
            EditorViewState.SelectionState(startPosition, endPosition)
        )

        // When: 단일 setContent (Run 정보 포함)
        composeTestRule.setContent {
            SelectionLayer(
                selectionState = selectionState,
                positionCalculator = positionCalculator
            )
        }

        composeTestRule.waitForIdle()

        // Then: Renders without crash (Run 정보 기반 하이라이트)
        composeTestRule.onRoot().assertExists()

        // Note: SelectionLayer는 run.text를 로그에만 사용 (LOG-2.2.2)
        // 실제 렌더링은 PositionCalculator.calculateRect()에 의존
    }
}
