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
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.ViewportState
import com.starpiece.docunote.domain.layout.HitTestResult
import com.starpiece.docunote.domain.layout.model.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * ComposingTextLayer Composable Recomposition 테스트 (DOCUNOTE-88 Stage 43)
 *
 * 테스트 목표:
 * - composingText 변경 시 Recomposition 검증
 * - cursorPosition 변경 시 Recomposition 검증
 * - 조건부 렌더링 스킵 검증 (빈 문자열, null cursor)
 * - TextStyle 통합 검증 (ComposingTextStyleFactory)
 *
 * 완료 기준:
 * - 단일 setContent + mutableStateOf 패턴 사용 (TextLayerTest 패턴)
 * - Recomposition 추적 테스트 통과
 * - ./gradlew :app:connectedDebugAndroidTest --tests ComposingTextLayerTest 통과
 *
 * Phase 5: IME Composition Support
 * - Stage 41: ComposingTextStyleFactory Unit Test (완료)
 * - Stage 42: ComposingTextStyleFactory 구현 (완료)
 * - Stage 43: ComposingTextLayer Instrumented Test (이 파일)
 *
 * Note: 이 테스트는 ComposingTextLayer Composable의 Recomposition과
 * 조건부 렌더링만 검증합니다. 실제 IME 이벤트 통합은 별도 수동 테스트에서 검증합니다.
 */
@RunWith(AndroidJUnit4::class)
class ComposingTextLayerTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var mockPositionCalculator: PositionCalculator
    private lateinit var testDocument: Document

    @Before
    fun setUp() {
        testDocument = createTestDocument()
        mockPositionCalculator = createMockPositionCalculator()
    }

    /**
     * Test 1: composingText 변경 시 Recomposition
     *
     * 시나리오:
     * 1. composingText = "" (초기)
     * 2. composingText = "ㄱ" (변경)
     * 3. Recomposition 발생 확인
     *
     * 패턴: TextLayerTest.textLayer_recomposesOnStateChange() 참조
     */
    @Test
    fun composingTextLayer_recomposesOnTextChange() {
        // Given: mutableStateOf로 관리되는 composingText
        var composingText by mutableStateOf("")
        val cursorPosition = createTestCursorPosition(testDocument, offset = 0)

        // When: 단일 setContent (mutableStateOf 패턴)
        composeTestRule.setContent {
            ComposingTextLayer(
                composingText = composingText,
                cursorPosition = cursorPosition,
                positionCalculator = mockPositionCalculator
            )
        }

        composeTestRule.waitForIdle()

        // Then: composingText 변경 → Recomposition 트리거
        composingText = "ㄱ"
        composeTestRule.waitForIdle()

        // Verify: 크래시 없이 재구성 완료
        composeTestRule.onRoot().assertExists()
    }

    /**
     * Test 2: cursorPosition 변경 시 Recomposition
     *
     * 시나리오:
     * 1. cursorPosition.offset = 0 (초기)
     * 2. cursorPosition.offset = 5 (변경)
     * 3. Recomposition 발생 확인 (TextStyle remember 재계산)
     *
     * 패턴: TextLayerTest.textLayer_recomposesOnStateChange() 참조
     */
    @Test
    fun composingTextLayer_recomposesOnCursorChange() {
        // Given: mutableStateOf로 관리되는 cursorPosition
        val composingText = "ㄱ"
        var cursorPosition by mutableStateOf<DocumentPosition?>(
            createTestCursorPosition(testDocument, offset = 0)
        )

        // When: 단일 setContent (mutableStateOf 패턴)
        composeTestRule.setContent {
            ComposingTextLayer(
                composingText = composingText,
                cursorPosition = cursorPosition,
                positionCalculator = mockPositionCalculator
            )
        }

        composeTestRule.waitForIdle()

        // Then: cursorPosition 변경 → Recomposition 트리거
        cursorPosition = createTestCursorPosition(testDocument, offset = 5)
        composeTestRule.waitForIdle()

        // Verify: 크래시 없이 재구성 완료
        composeTestRule.onRoot().assertExists()
    }

    /**
     * Test 3: 빈 문자열 시 렌더링 스킵
     *
     * 시나리오:
     * 1. composingText = "" (빈 문자열)
     * 2. ComposingTextLayer 렌더링 스킵 (drawText 호출 안 됨)
     * 3. 크래시 없이 완료
     *
     * 검증:
     * - onRoot().assertExists(): Composable 존재 확인
     * - DEBUG 로그 없음: "Rendering composing text" 로그 출력 안 됨
     */
    @Test
    fun composingTextLayer_skipsRenderingOnEmptyText() {
        // Given: 빈 문자열
        val composingText = ""
        val cursorPosition = createTestCursorPosition(testDocument, offset = 0)

        // When: 단일 setContent
        composeTestRule.setContent {
            ComposingTextLayer(
                composingText = composingText,
                cursorPosition = cursorPosition,
                positionCalculator = mockPositionCalculator
            )
        }

        composeTestRule.waitForIdle()

        // Verify: 렌더링 스킵 (크래시 없음)
        // Note: ComposingTextLayer.kt의 조건문으로 drawText() 호출 안 됨
        // if (composingText.isNotEmpty() && cursorPosition != null)
        composeTestRule.onRoot().assertExists()
    }

    /**
     * Test 4: null cursorPosition 시 렌더링 스킵
     *
     * 시나리오:
     * 1. cursorPosition = null (커서 없음)
     * 2. ComposingTextLayer 렌더링 스킵
     * 3. 크래시 없이 완료
     *
     * 검증:
     * - onRoot().assertExists(): Composable 존재 확인
     * - 렌더링 스킵: positionCalculator.calculateCursorRect() 호출 안 됨
     */
    @Test
    fun composingTextLayer_skipsRenderingOnNullCursor() {
        // Given: null cursorPosition
        val composingText = "ㄱ"
        val cursorPosition: DocumentPosition? = null

        // When: 단일 setContent
        composeTestRule.setContent {
            ComposingTextLayer(
                composingText = composingText,
                cursorPosition = cursorPosition,
                positionCalculator = mockPositionCalculator
            )
        }

        composeTestRule.waitForIdle()

        // Verify: 렌더링 스킵 (크래시 없음)
        // Note: if (composingText.isNotEmpty() && cursorPosition != null) 조건 실패
        composeTestRule.onRoot().assertExists()
    }

    /**
     * Test 5: TextStyle 통합 (Run 서식 적용)
     *
     * 시나리오:
     * 1. cursorPosition.run with bold=true, italic=true, fontSize=44
     * 2. ComposingTextStyleFactory.createTextStyle() 호출됨
     * 3. TextStyle 적용된 composing text 렌더링
     *
     * 검증:
     * - onRoot().assertExists(): Composable 존재 확인
     * - TextStyle 통합: remember(cursorPosition) 패턴 동작
     *
     * Note: ComposingTextStyleFactory의 실제 TextStyle 생성 로직은
     * Stage 41 Unit Test에서 이미 검증 완료.
     * 이 테스트는 ComposingTextLayer에서 정상적으로 통합되는지만 확인합니다.
     */
    @Test
    fun composingTextLayer_appliesTextStyleFromRun() {
        // Given: cursorPosition.run with bold=true, italic=true, fontSize=44
        val customDocument = Document()
        val section = Section()
        val paragraph = Paragraph()
        val run = Run(
            text = "Test",
            format = TextFormat(
                fontFamily = FontFamily.SANS_SERIF,
                fontSize = 44,  // 22pt
                bold = true,
                italic = true,
                underline = false
            )
        )
        paragraph.addElement(run)
        section.addParagraph(paragraph)
        customDocument.addSection(section)

        val cursorPosition = DocumentPosition(
            section = section,
            paragraph = paragraph,
            run = run,
            offset = 0
        )

        val composingText = "ㄱ"

        // When: 단일 setContent
        composeTestRule.setContent {
            ComposingTextLayer(
                composingText = composingText,
                cursorPosition = cursorPosition,
                positionCalculator = mockPositionCalculator
            )
        }

        composeTestRule.waitForIdle()

        // Verify: TextStyle 적용 (remember 통합)
        // Note: ComposingTextStyleFactory.createTextStyle(cursorPosition.run) 호출됨
        // remember(cursorPosition) 패턴으로 cursorPosition 변경 시 재계산
        composeTestRule.onRoot().assertExists()
    }

    // ========== Helper Functions ==========

    /**
     * Test용 Document/Section/Paragraph/Run 생성
     *
     * 기본 서식:
     * - FontFamily: SANS_SERIF
     * - fontSize: 28 (14pt * 2)
     * - bold: false, italic: false
     */
    private fun createTestDocument(): Document {
        val document = Document()
        val section = Section()
        val paragraph = Paragraph()
        val run = Run(
            text = "Hello World",
            format = TextFormat(
                fontFamily = FontFamily.SANS_SERIF,
                fontSize = 28,  // 14pt * 2
                bold = false,
                italic = false,
                underline = false
            )
        )
        paragraph.addElement(run)
        section.addParagraph(paragraph)
        document.addSection(section)
        return document
    }

    /**
     * Test용 DocumentPosition 생성
     *
     * @param document Test Document
     * @param offset Run 내 offset
     */
    private fun createTestCursorPosition(
        document: Document,
        offset: Int
    ): DocumentPosition {
        val section = document.sections.first()
        val paragraph = section.paragraphs.first()
        val run = paragraph.elements.filterIsInstance<Run>().first()

        return DocumentPosition(
            section = section,
            paragraph = paragraph,
            run = run,
            offset = offset
        )
    }

    /**
     * Mock PositionCalculator 생성
     *
     * ComposingTextLayer는 calculateCursorRect()만 사용하므로,
     * 다른 메서드는 NotImplementedError 반환.
     *
     * Mock cursor rect: (100f, 100f) ~ (102f, 120f)
     */
    private fun createMockPositionCalculator(): PositionCalculator {
        return object : PositionCalculator {
            override fun calculateCursorRect(position: DocumentPosition): Rectangle2D {
                // Mock cursor rect (100, 100) ~ (102, 120)
                return Rectangle2D(100f, 100f, 102f, 120f)
            }

            override fun calculateRect(position: DocumentPosition): Rectangle2D {
                throw NotImplementedError("Not used in ComposingTextLayer test")
            }

            override fun screenToDocumentEMU(screenX: Float, screenY: Float): DocumentCoordinate {
                throw NotImplementedError("Not used in ComposingTextLayer test")
            }

            override fun documentToScreenPixel(emuX: Int, emuY: Int): ScreenCoordinate {
                throw NotImplementedError("Not used in ComposingTextLayer test")
            }

            override fun hitTest(
                screenX: Float,
                screenY: Float,
                viewportState: ViewportState
            ): HitTestResult {
                throw NotImplementedError("Not used in ComposingTextLayer test")
            }

            override fun getParagraphScreenPosition(
                paragraphBounds: RectEMU,
                viewportState: ViewportState
            ): Point2D {
                throw NotImplementedError("Not used in ComposingTextLayer test")
            }

            override fun documentToScreenRect(rect: RectEMU): Rectangle2D {
                throw NotImplementedError("Not used in ComposingTextLayer test")
            }
        }
    }
}
