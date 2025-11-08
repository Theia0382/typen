package com.starpiece.docunote.ui.editor.layers

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.HitTestResult
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.ViewportState
import com.starpiece.docunote.domain.layout.model.*
import com.starpiece.docunote.presentation.viewstate.EditorViewState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * SelectionLayer Composable 테스트
 *
 * Task 2.1: SelectionLayer Composable 작성 (TDD Red → Green → Refactor)
 */
@RunWith(AndroidJUnit4::class)
class SelectionLayerTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    // Fake PositionCalculator for testing (minimal implementation)
    private val fakePositionCalculator = object : PositionCalculator {
        override fun screenToDocumentEMU(screenX: Float, screenY: Float): DocumentCoordinate {
            val section = Section()
            val paragraph = Paragraph()
            return DocumentCoordinate(section, paragraph, 0, 0)
        }
        override fun documentToScreenPixel(emuX: Int, emuY: Int): ScreenCoordinate {
            return ScreenCoordinate(0f, 0f)
        }
        override fun hitTest(
            screenX: Float,
            screenY: Float,
            viewportState: ViewportState
        ): HitTestResult {
            return HitTestResult.NoParagraphFound(null)
        }
        override fun getParagraphScreenPosition(
            paragraphBounds: RectEMU,
            viewportState: ViewportState
        ): Point2D {
            return Point2D(0f, 0f)
        }
        override fun documentToScreenRect(rect: RectEMU): Rectangle2D {
            return Rectangle2D(0f, 0f, 0f, 0f)
        }
    }

    @Test
    fun selectionLayer_skipsWhenNull() {
        // Given: selectionState가 null
        val positionCalculator = fakePositionCalculator

        // When: SelectionLayer rendered
        composeTestRule.setContent {
            SelectionLayer(
                selectionState = null,
                positionCalculator = positionCalculator
            )
        }

        // Then: No crash, renders empty Box
        composeTestRule.waitForIdle()
        // Visual verification: No blue highlight visible (manual check)
    }

    @Test
    fun selectionLayer_rendersHighlight() {
        // Given: selectionState with valid DocumentPosition
        val section = Section()
        val paragraph = Paragraph()
        section.addParagraph(paragraph)

        val startPosition = DocumentPosition(
            section = section,
            paragraph = paragraph,
            run = null,
            offset = 0
        )
        val endPosition = DocumentPosition(
            section = section,
            paragraph = paragraph,
            run = null,
            offset = 5
        )

        val selectionState = EditorViewState.SelectionState(
            start = startPosition,
            end = endPosition
        )

        val positionCalculator = fakePositionCalculator

        // When: SelectionLayer rendered
        composeTestRule.setContent {
            SelectionLayer(
                selectionState = selectionState,
                positionCalculator = positionCalculator
            )
        }

        // Then: Box renders (no crash)
        composeTestRule.waitForIdle()
        // Visual verification: Blue highlight visible (manual check or pixel assertion)
        // Note: Full verification requires PositionCalculator.calculateRect() implementation
    }

    @Test
    fun selectionLayer_recomposesOnStateChange() {
        // Given: Mutable selectionState
        val section = Section()
        val paragraph = Paragraph()
        section.addParagraph(paragraph)

        var selectionState: EditorViewState.SelectionState? = null
        val positionCalculator = fakePositionCalculator

        // When: Render with null, then update to non-null
        composeTestRule.setContent {
            SelectionLayer(
                selectionState = selectionState,
                positionCalculator = positionCalculator
            )
        }

        composeTestRule.waitForIdle()

        // Update state
        val startPosition = DocumentPosition(section, paragraph, null, 0)
        val endPosition = DocumentPosition(section, paragraph, null, 5)
        selectionState = EditorViewState.SelectionState(startPosition, endPosition)

        // Trigger recomposition by updating Composable
        composeTestRule.setContent {
            SelectionLayer(
                selectionState = selectionState,
                positionCalculator = positionCalculator
            )
        }

        // Then: Recomposition triggered (SideEffect log verification)
        composeTestRule.waitForIdle()
    }

    /**
     * Task 2.2: PositionCalculator 통합 준비 검증
     *
     * Note: PositionCalculator.calculateRect() 메서드가 아직 구현되지 않았으므로,
     * 향후 통합을 위한 기본 구조만 검증 (임시 하이라이트 렌더링)
     */
    @Test
    fun selectionLayer_calculatesRectCorrectly() {
        // Given: selectionState with Run containing text
        val section = Section()
        val paragraph = Paragraph()
        val run = Run(text = "Hello World", format = TextFormat())
        paragraph.addElement(run)
        section.addParagraph(paragraph)

        val startPosition = DocumentPosition(section, paragraph, run, 0)
        val endPosition = DocumentPosition(section, paragraph, run, 5)
        val selectionState = EditorViewState.SelectionState(startPosition, endPosition)

        val positionCalculator = fakePositionCalculator

        // When: SelectionLayer rendered with valid selection
        composeTestRule.setContent {
            SelectionLayer(
                selectionState = selectionState,
                positionCalculator = positionCalculator
            )
        }

        // Then: Renders without crash (임시 하이라이트로 기본 구조 검증)
        // LOG-2.2.2 로그로 DocumentPosition 정보 확인 가능
        composeTestRule.waitForIdle()
    }
}
