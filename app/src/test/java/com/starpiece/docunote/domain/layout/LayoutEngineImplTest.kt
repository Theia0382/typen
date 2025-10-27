package com.starpiece.docunote.domain.layout

import android.content.res.Resources
import android.graphics.Color
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.*
import com.starpiece.docunote.presentation.rendering.TextRenderer
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.*
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * LayoutEngineImpl 단위 테스트
 *
 * DOCUNOTE-58 Phase 1.5 - Phase 4: getSelectionBounds() 정밀 단위 테스트
 *
 * 검증 항목:
 * 1. TC1: 단일 Run, 전체 선택
 * 2. TC2: 단일 Run, 부분 선택
 * 3. TC3: 다중 Run, 모두 선택
 * 4. TC4: 다중 Run, 걸쳐서 선택
 * 5. TC5: 빈 선택
 * 6. TC6: 유효하지 않은 offset
 * 7. TC7: Paragraph가 layout cache에 없음
 *
 * 허용 오차:
 * - TextRenderer mock: 글자당 35px 근사
 * - EMU 변환 정확도: ±10% (픽셀 변환 오차 고려)
 *
 * 참고:
 * - Robolectric 사용 (Android SDK mock)
 * - TextRenderer mock으로 텍스트 측정 시뮬레이션
 * - 실제 DPI는 Resources.getSystem()에서 가져옴
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31]) // Android 12 (API 31)
class LayoutEngineImplTest {

    private lateinit var layoutEngine: LayoutEngineImpl
    private lateinit var mockTextRenderer: TextRenderer

    @Before
    fun setUp() {
        // TextRenderer mock 설정
        mockTextRenderer = mock()

        // measureWidthPixel() 모킹: 글자당 35px 근사
        whenever(mockTextRenderer.measureWidthPixel(any(), any())).thenAnswer { invocation ->
            val text = invocation.getArgument<String>(1)
            text.length * 35.0f  // 간단한 근사: 글자당 35px
        }

        layoutEngine = LayoutEngineImpl(mockTextRenderer)
    }

    // ========================================================================
    // TC1: 단일 Run, 전체 선택
    // ========================================================================

    @Test
    fun `TC1 - getSelectionBounds - single run, full selection`() {
        // Given: "Hello" (offset 0-5)
        val document = createDocumentWithSingleRun("Hello")
        layoutEngine.calculateLayout(document)
        val paragraph = document.sections[0].paragraphs[0]

        // When
        val bounds = layoutEngine.getSelectionBounds(paragraph, 0, 5)

        // Then
        assertThat(bounds).isNotNull()

        // 폭이 전체 페이지 폭보다 작아야 함 (더 관대한 조건)
        val paragraphBounds = layoutEngine.getParagraphBounds(paragraph)
        assertThat(paragraphBounds).isNotNull()
        assertThat(bounds!!.width).isLessThan(paragraphBounds!!.width / 2)

        // 실제 텍스트 폭과 근사해야 함 (허용 오차 10%)
        val expectedWidth = mockTextRenderer.measureWidthPixel(paragraph.runs[0], "Hello")
        val actualWidthPixels = emuToPixels(bounds.width)
        val tolerance = expectedWidth * 0.1f
        assertThat(actualWidthPixels).isWithin(tolerance).of(expectedWidth)
    }

    // ========================================================================
    // TC2: 단일 Run, 부분 선택
    // ========================================================================

    @Test
    fun `TC2 - getSelectionBounds - single run, partial selection`() {
        // Given: "Hello" → "ell" 선택 (offset 1-4)
        val document = createDocumentWithSingleRun("Hello")
        layoutEngine.calculateLayout(document)
        val paragraph = document.sections[0].paragraphs[0]

        // When
        val bounds = layoutEngine.getSelectionBounds(paragraph, 1, 4)

        // Then
        assertThat(bounds).isNotNull()

        // "ell"의 폭이어야 함
        val expectedWidth = mockTextRenderer.measureWidthPixel(paragraph.runs[0], "ell")
        val actualWidthPixels = emuToPixels(bounds!!.width)
        val tolerance = expectedWidth * 0.1f
        assertThat(actualWidthPixels).isWithin(tolerance).of(expectedWidth)

        // left offset이 "H"의 폭만큼 이동해야 함
        val paragraphBounds = layoutEngine.getParagraphBounds(paragraph)!!
        val hWidth = mockTextRenderer.measureWidthPixel(paragraph.runs[0], "H")
        val expectedLeft = paragraphBounds.left + pixelsToEMU(hWidth)
        val toleranceEMU = pixelsToEMU(hWidth * 0.1f)
        assertThat(bounds.left).isAtMost(expectedLeft + toleranceEMU)
        assertThat(bounds.left).isAtLeast(expectedLeft - toleranceEMU)
    }

    // ========================================================================
    // TC3: 다중 Run, 모두 선택
    // ========================================================================

    @Test
    fun `TC3 - getSelectionBounds - multiple runs, full selection`() {
        // Given: "Hello" (normal) + "World" (bold) → 전체 선택 (offset 0-10)
        val document = createDocumentWithMultipleRuns()
        layoutEngine.calculateLayout(document)
        val paragraph = document.sections[0].paragraphs[0]

        // When
        val bounds = layoutEngine.getSelectionBounds(paragraph, 0, 10)

        // Then
        assertThat(bounds).isNotNull()

        // 두 Run의 폭 합계와 근사해야 함
        val run1Width = mockTextRenderer.measureWidthPixel(paragraph.runs[0], "Hello")
        val run2Width = mockTextRenderer.measureWidthPixel(paragraph.runs[1], "World")
        val expectedWidth = run1Width + run2Width
        val actualWidthPixels = emuToPixels(bounds!!.width)
        val tolerance = expectedWidth * 0.1f
        assertThat(actualWidthPixels).isWithin(tolerance).of(expectedWidth)
    }

    // ========================================================================
    // TC4: 다중 Run, 걸쳐서 선택
    // ========================================================================

    @Test
    fun `TC4 - getSelectionBounds - multiple runs, spanning selection`() {
        // Given: "Hello" + "World" → "loWor" 선택 (offset 3-8)
        val document = createDocumentWithMultipleRuns()
        layoutEngine.calculateLayout(document)
        val paragraph = document.sections[0].paragraphs[0]

        // When
        val bounds = layoutEngine.getSelectionBounds(paragraph, 3, 8)

        // Then
        assertThat(bounds).isNotNull()

        // "lo" (Run1) + "Wor" (Run2)의 폭이어야 함
        val run1PartWidth = mockTextRenderer.measureWidthPixel(paragraph.runs[0], "lo")
        val run2PartWidth = mockTextRenderer.measureWidthPixel(paragraph.runs[1], "Wor")
        val expectedWidth = run1PartWidth + run2PartWidth
        val actualWidthPixels = emuToPixels(bounds!!.width)
        val tolerance = expectedWidth * 0.1f
        assertThat(actualWidthPixels).isWithin(tolerance).of(expectedWidth)
    }

    // ========================================================================
    // TC5: 빈 선택
    // ========================================================================

    @Test
    fun `TC5 - getSelectionBounds - empty selection returns zero-width rect`() {
        // Given: "Hello"
        val document = createDocumentWithSingleRun("Hello")
        layoutEngine.calculateLayout(document)
        val paragraph = document.sections[0].paragraphs[0]

        // When: startOffset == endOffset
        val bounds = layoutEngine.getSelectionBounds(paragraph, 2, 2)

        // Then: zero-width rect 반환 (빈 선택이지만 커서 위치를 나타냄)
        assertThat(bounds).isNotNull()
        assertThat(bounds!!.width).isEqualTo(0)
    }

    // ========================================================================
    // TC6: 유효하지 않은 offset
    // ========================================================================

    @Test
    fun `TC6a - getSelectionBounds - negative start offset returns null`() {
        // Given: "Hello" (length 5)
        val document = createDocumentWithSingleRun("Hello")
        layoutEngine.calculateLayout(document)
        val paragraph = document.sections[0].paragraphs[0]

        // When: negative start
        val bounds = layoutEngine.getSelectionBounds(paragraph, -1, 3)

        // Then: null 반환
        assertThat(bounds).isNull()
    }

    @Test
    fun `TC6b - getSelectionBounds - start greater than end returns null`() {
        // Given: "Hello" (length 5)
        val document = createDocumentWithSingleRun("Hello")
        layoutEngine.calculateLayout(document)
        val paragraph = document.sections[0].paragraphs[0]

        // When: start > end
        val bounds = layoutEngine.getSelectionBounds(paragraph, 3, 2)

        // Then: null 반환
        assertThat(bounds).isNull()
    }

    @Test
    fun `TC6c - getSelectionBounds - end exceeds text length clips to text length`() {
        // Given: "Hello" (length 5)
        val document = createDocumentWithSingleRun("Hello")
        layoutEngine.calculateLayout(document)
        val paragraph = document.sections[0].paragraphs[0]

        // When: end > length (offset 3-10 requested, but only 3-5 available)
        val bounds = layoutEngine.getSelectionBounds(paragraph, 3, 10)

        // Then: 유효한 범위(3-5)에 대한 bounds 반환 ("lo")
        assertThat(bounds).isNotNull()
        val expectedWidth = mockTextRenderer.measureWidthPixel(paragraph.runs[0], "lo")
        val actualWidthPixels = emuToPixels(bounds!!.width)
        val tolerance = expectedWidth * 0.1f
        assertThat(actualWidthPixels).isWithin(tolerance).of(expectedWidth)
    }

    // ========================================================================
    // TC7: Paragraph가 layout cache에 없음
    // ========================================================================

    @Test
    fun `TC7 - getSelectionBounds - paragraph not in cache returns null`() {
        // Given: Paragraph가 calculateLayout()되지 않음
        val document = createDocumentWithSingleRun("Hello")
        // calculateLayout() 호출하지 않음!
        val paragraph = document.sections[0].paragraphs[0]

        // When
        val bounds = layoutEngine.getSelectionBounds(paragraph, 0, 5)

        // Then: null 반환
        assertThat(bounds).isNull()
    }

    // ========================================================================
    // Helper Methods
    // ========================================================================

    /**
     * 단일 Run을 가진 Document 생성
     */
    private fun createDocumentWithSingleRun(text: String): Document {
        val run = Run(
            text = text,
            format = TextFormat(
                fontSize = 48,  // 24pt (half-points)
                fontFamily = FontFamily.SANS_SERIF,
                bold = false,
                italic = false,
                underline = false,
                color = Color.BLACK
            )
        )
        val paragraph = Paragraph()
        paragraph.addElement(run)

        val section = Section()
        section.addParagraph(paragraph)

        val document = Document()
        document.addSection(section)

        return document
    }

    /**
     * 다중 Run을 가진 Document 생성
     * Run 1: "Hello" (normal)
     * Run 2: "World" (bold)
     */
    private fun createDocumentWithMultipleRuns(): Document {
        val run1 = Run(
            text = "Hello",
            format = TextFormat(
                fontSize = 48,  // 24pt
                fontFamily = FontFamily.SANS_SERIF,
                bold = false,
                italic = false,
                underline = false,
                color = Color.BLACK
            )
        )

        val run2 = Run(
            text = "World",
            format = TextFormat(
                fontSize = 48,  // 24pt
                fontFamily = FontFamily.SANS_SERIF,
                bold = true,  // Bold
                italic = false,
                underline = false,
                color = Color.BLACK
            )
        )

        val paragraph = Paragraph()
        paragraph.addElement(run1)
        paragraph.addElement(run2)

        val section = Section()
        section.addParagraph(paragraph)

        val document = Document()
        document.addSection(section)

        return document
    }

    /**
     * EMU → Pixels 변환
     */
    private fun emuToPixels(emu: Int): Float {
        val dpi = Resources.getSystem().displayMetrics.densityDpi.toFloat()
        return (emu.toFloat() / 914400f * dpi)
    }

    /**
     * Pixels → EMU 변환
     */
    private fun pixelsToEMU(pixels: Float): Int {
        val dpi = Resources.getSystem().displayMetrics.densityDpi.toFloat()
        return (pixels / dpi * 914400).toInt()
    }
}
