package com.starpiece.docunote.ui.editor.layers

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.TextFormat
import org.junit.Before
import org.junit.Test

/**
 * ComposingTextLayer 단위 테스트 (DOCUNOTE-88 Stage 41)
 *
 * 목적: ComposingTextLayer의 TextFormat 적용 로직 검증
 *
 * 검증 항목:
 * 1. TextFormat.fontSize (half-points) → TextStyle.fontSize (sp) 변환
 * 2. FontFamily 매핑 (SANS_SERIF, SERIF, MONOSPACE)
 * 3. Bold 서식 → FontWeight.Bold 적용
 * 4. Italic 서식 → FontStyle.Italic 적용
 * 5. 복합 서식 (bold + italic + fontSize + fontFamily) 동시 적용
 * 6. 기본값 처리 (Run에 서식 없을 때)
 * 7. Underline + alpha 0.7 적용 (시각적 구분)
 *
 * TDD 접근:
 * - Stage 41: 테스트 프레임워크 생성 (이 파일) - 초기 실패 예상
 * - Stage 42: ComposingTextStyleFactory 구현 및 리팩토링 - 테스트 통과
 *
 * Design Document:
 * /workspaces/Docunote/Docunote.wiki/Worklogs/202511/13/163700-DOCUNOTE-88-design-architect-ComposingText-위치크기오류분석.md
 *
 * Root Cause (Stage 41 목적):
 * - ComposingTextLayer가 Run.format을 무시하고 하드코딩된 TextStyle 사용
 * - fontSize: TextUnit.Unspecified (WRONG)
 * - fontFamily, bold, italic 미적용 (WRONG)
 * - 이 테스트는 올바른 동작을 정의함
 */
class ComposingTextLayerTest : BaseTest() {

    // Test Data
    private lateinit var testDocument: Document
    private lateinit var testSection: Section
    private lateinit var testParagraph: Paragraph

    @Before
    fun setUp() {
        // Create test document structure
        testDocument = Document(id = "doc-test")
        testSection = Section(id = "s1")
        testDocument.addSection(testSection)
        testParagraph = Paragraph(id = "p1")
        testSection.addParagraph(testParagraph)
    }

    /**
     * Helper: Run 생성
     */
    private fun createRun(format: TextFormat): Run {
        return Run(id = "r1", text = "Test", format = format)
    }

    // =============================================================================
    // Test 1: fontSize 변환 (half-points → sp)
    // =============================================================================

    @Test
    fun `fontSize from Run format is applied correctly`() {
        // Given: Run with fontSize = 22 (11pt)
        val run = createRun(TextFormat(fontSize = 22))

        // When: Create TextStyle from Run format
        val textStyle = ComposingTextStyleFactory.createTextStyle(run)

        // Then: fontSize should be 11.sp (half-points / 2)
        assertThat(textStyle.fontSize).isEqualTo(11.sp)
    }

    @Test
    fun `different fontSize values convert correctly`() {
        // Test multiple fontSize values
        val testCases = listOf(
            16 to 8.sp,   // 8pt
            22 to 11.sp,  // 11pt (default)
            44 to 22.sp,  // 22pt (large)
            72 to 36.sp   // 36pt (very large)
        )

        testCases.forEach { (halfPoints, expectedSp) ->
            // Given
            val run = createRun(TextFormat(fontSize = halfPoints))

            // When
            val textStyle = ComposingTextStyleFactory.createTextStyle(run)

            // Then
            assertThat(textStyle.fontSize).isEqualTo(expectedSp)
        }
    }

    // =============================================================================
    // Test 2: fontFamily 매핑
    // =============================================================================

    @Test
    fun `fontFamily SANS_SERIF is applied`() {
        // Given: Run with SANS_SERIF
        val run = createRun(TextFormat(fontFamily = FontFamily.SANS_SERIF))

        // When
        val textStyle = ComposingTextStyleFactory.createTextStyle(run)

        // Then: FontFamily.SansSerif applied
        assertThat(textStyle.fontFamily).isEqualTo(androidx.compose.ui.text.font.FontFamily.SansSerif)
    }

    @Test
    fun `fontFamily SERIF is applied`() {
        // Given: Run with SERIF
        val run = createRun(TextFormat(fontFamily = FontFamily.SERIF))

        // When
        val textStyle = ComposingTextStyleFactory.createTextStyle(run)

        // Then: FontFamily.Serif applied
        assertThat(textStyle.fontFamily).isEqualTo(androidx.compose.ui.text.font.FontFamily.Serif)
    }

    @Test
    fun `fontFamily MONOSPACE is applied`() {
        // Given: Run with MONOSPACE
        val run = createRun(TextFormat(fontFamily = FontFamily.MONOSPACE))

        // When
        val textStyle = ComposingTextStyleFactory.createTextStyle(run)

        // Then: FontFamily.Monospace applied
        assertThat(textStyle.fontFamily).isEqualTo(androidx.compose.ui.text.font.FontFamily.Monospace)
    }

    // =============================================================================
    // Test 3: bold 서식
    // =============================================================================

    @Test
    fun `bold format applies FontWeight Bold`() {
        // Given: Run with bold = true
        val run = createRun(TextFormat(bold = true))

        // When
        val textStyle = ComposingTextStyleFactory.createTextStyle(run)

        // Then: FontWeight.Bold applied
        assertThat(textStyle.fontWeight).isEqualTo(FontWeight.Bold)
    }

    @Test
    fun `non-bold format applies FontWeight Normal`() {
        // Given: Run with bold = false
        val run = createRun(TextFormat(bold = false))

        // When
        val textStyle = ComposingTextStyleFactory.createTextStyle(run)

        // Then: FontWeight.Normal applied
        assertThat(textStyle.fontWeight).isEqualTo(FontWeight.Normal)
    }

    // =============================================================================
    // Test 4: italic 서식
    // =============================================================================

    @Test
    fun `italic format applies FontStyle Italic`() {
        // Given: Run with italic = true
        val run = createRun(TextFormat(italic = true))

        // When
        val textStyle = ComposingTextStyleFactory.createTextStyle(run)

        // Then: FontStyle.Italic applied
        assertThat(textStyle.fontStyle).isEqualTo(FontStyle.Italic)
    }

    @Test
    fun `non-italic format applies FontStyle Normal`() {
        // Given: Run with italic = false
        val run = createRun(TextFormat(italic = false))

        // When
        val textStyle = ComposingTextStyleFactory.createTextStyle(run)

        // Then: FontStyle.Normal applied
        assertThat(textStyle.fontStyle).isEqualTo(FontStyle.Normal)
    }

    // =============================================================================
    // Test 5: 복합 서식
    // =============================================================================

    @Test
    fun `combined formats apply all properties`() {
        // Given: Run with multiple formats
        val run = createRun(
            TextFormat(
                fontSize = 44,  // 22pt
                fontFamily = FontFamily.SERIF,
                bold = true,
                italic = true
            )
        )

        // When
        val textStyle = ComposingTextStyleFactory.createTextStyle(run)

        // Then: All properties applied
        assertThat(textStyle.fontSize).isEqualTo(22.sp)
        assertThat(textStyle.fontFamily).isEqualTo(androidx.compose.ui.text.font.FontFamily.Serif)
        assertThat(textStyle.fontWeight).isEqualTo(FontWeight.Bold)
        assertThat(textStyle.fontStyle).isEqualTo(FontStyle.Italic)
        // Underline and alpha always applied (Stage 46: alpha 1.0)
        assertThat(textStyle.textDecoration).isEqualTo(TextDecoration.Underline)
        assertThat(textStyle.color).isEqualTo(Color.Black.copy(alpha = 1.0f))
    }

    // =============================================================================
    // Test 6: 기본값 처리
    // =============================================================================

    @Test
    fun `default TextStyle when Run has no format`() {
        // Given: Run with default TextFormat()
        val run = createRun(TextFormat())

        // When
        val textStyle = ComposingTextStyleFactory.createTextStyle(run)

        // Then: Default values applied
        assertThat(textStyle.fontSize).isEqualTo(11.sp)  // 22 half-points / 2
        assertThat(textStyle.fontFamily).isEqualTo(androidx.compose.ui.text.font.FontFamily.SansSerif)
        assertThat(textStyle.fontWeight).isEqualTo(FontWeight.Normal)
        assertThat(textStyle.fontStyle).isEqualTo(FontStyle.Normal)
        // Underline and alpha always applied (Stage 46: alpha 1.0)
        assertThat(textStyle.textDecoration).isEqualTo(TextDecoration.Underline)
        assertThat(textStyle.color).isEqualTo(Color.Black.copy(alpha = 1.0f))
    }

    // =============================================================================
    // Test 7: underline + alpha (시각적 구분용, 항상 적용)
    // =============================================================================

    @Test
    fun `underline and alpha 1_0 are always applied`() {
        // Given: Run with various formats
        val testCases = listOf(
            TextFormat(),  // default
            TextFormat(bold = true),
            TextFormat(italic = true),
            TextFormat(fontSize = 44, fontFamily = FontFamily.MONOSPACE)
        )

        testCases.forEach { format ->
            // When
            val run = createRun(format)
            val textStyle = ComposingTextStyleFactory.createTextStyle(run)

            // Then: Underline and alpha always applied (Stage 46: alpha 1.0, underline only for visual distinction)
            assertThat(textStyle.textDecoration).isEqualTo(TextDecoration.Underline)
            assertThat(textStyle.color.alpha).isEqualTo(1.0f)  // Stage 46: Changed from 0.7f to 1.0f
            assertThat(textStyle.color.red).isWithin(0.01f).of(Color.Black.red)
            assertThat(textStyle.color.green).isWithin(0.01f).of(Color.Black.green)
            assertThat(textStyle.color.blue).isWithin(0.01f).of(Color.Black.blue)
        }
    }

    // =============================================================================
    // Edge Cases
    // =============================================================================

    @Test
    fun `edge case - very small fontSize`() {
        // Given: Run with very small fontSize (8 half-points = 4pt)
        val run = createRun(TextFormat(fontSize = 8))

        // When
        val textStyle = ComposingTextStyleFactory.createTextStyle(run)

        // Then: Correctly converted to 4.sp
        assertThat(textStyle.fontSize).isEqualTo(4.sp)
    }

    @Test
    fun `edge case - very large fontSize`() {
        // Given: Run with very large fontSize (144 half-points = 72pt)
        val run = createRun(TextFormat(fontSize = 144))

        // When
        val textStyle = ComposingTextStyleFactory.createTextStyle(run)

        // Then: Correctly converted to 72.sp
        assertThat(textStyle.fontSize).isEqualTo(72.sp)
    }

    @Test
    fun `edge case - bold and italic together`() {
        // Given: Run with both bold and italic
        val run = createRun(TextFormat(bold = true, italic = true))

        // When
        val textStyle = ComposingTextStyleFactory.createTextStyle(run)

        // Then: Both properties applied
        assertThat(textStyle.fontWeight).isEqualTo(FontWeight.Bold)
        assertThat(textStyle.fontStyle).isEqualTo(FontStyle.Italic)
    }
}
