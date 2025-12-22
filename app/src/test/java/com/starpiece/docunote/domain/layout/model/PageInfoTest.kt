package com.starpiece.docunote.domain.layout.model

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Paragraph
import io.mockk.mockk
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * PageInfo and ParagraphInPage Unit Tests
 *
 * Tests page information data model for multi-page document layout.
 */
@RunWith(RobolectricTestRunner::class)
class PageInfoTest : BaseTest() {

    // Helper constants (EMU values)
    companion object {
        private const val PAGE_HEIGHT = 16_838_000  // A4 height in EMU
        private const val MARGIN_TOP = 1_440_000    // 1 inch margin
        private const val MARGIN_BOTTOM = 1_440_000
        private const val CONTENT_HEIGHT = PAGE_HEIGHT - MARGIN_TOP - MARGIN_BOTTOM
    }

    // ========================================================================
    // PageInfo Creation and Validation Tests
    // ========================================================================

    @Test
    fun `valid PageInfo creation`() {
        // Given
        val pageNumber = 1
        val pageOffsetY = 0
        val pageHeight = PAGE_HEIGHT
        val contentStartY = MARGIN_TOP
        val contentEndY = PAGE_HEIGHT - MARGIN_BOTTOM

        // When
        val pageInfo = PageInfo(
            pageNumber = pageNumber,
            pageOffsetY = pageOffsetY,
            pageHeight = pageHeight,
            contentStartY = contentStartY,
            contentEndY = contentEndY
        )

        // Then
        assertEquals(pageNumber, pageInfo.pageNumber)
        assertEquals(pageOffsetY, pageInfo.pageOffsetY)
        assertEquals(pageHeight, pageInfo.pageHeight)
        assertEquals(contentStartY, pageInfo.contentStartY)
        assertEquals(contentEndY, pageInfo.contentEndY)
        assertTrue(pageInfo.paragraphs.isEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun `page number zero throws exception`() {
        PageInfo(
            pageNumber = 0,
            pageOffsetY = 0,
            pageHeight = PAGE_HEIGHT,
            contentStartY = MARGIN_TOP,
            contentEndY = PAGE_HEIGHT - MARGIN_BOTTOM
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `negative page number throws exception`() {
        PageInfo(
            pageNumber = -1,
            pageOffsetY = 0,
            pageHeight = PAGE_HEIGHT,
            contentStartY = MARGIN_TOP,
            contentEndY = PAGE_HEIGHT - MARGIN_BOTTOM
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `negative page offset throws exception`() {
        PageInfo(
            pageNumber = 1,
            pageOffsetY = -1,
            pageHeight = PAGE_HEIGHT,
            contentStartY = MARGIN_TOP,
            contentEndY = PAGE_HEIGHT - MARGIN_BOTTOM
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `zero page height throws exception`() {
        PageInfo(
            pageNumber = 1,
            pageOffsetY = 0,
            pageHeight = 0,
            contentStartY = 0,
            contentEndY = 0
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `contentStartY less than pageOffsetY throws exception`() {
        PageInfo(
            pageNumber = 1,
            pageOffsetY = 1000,
            pageHeight = PAGE_HEIGHT,
            contentStartY = 500,  // Less than pageOffsetY
            contentEndY = PAGE_HEIGHT
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `contentEndY equal to contentStartY throws exception`() {
        PageInfo(
            pageNumber = 1,
            pageOffsetY = 0,
            pageHeight = PAGE_HEIGHT,
            contentStartY = MARGIN_TOP,
            contentEndY = MARGIN_TOP  // Same as contentStartY
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `contentEndY exceeds page bottom throws exception`() {
        PageInfo(
            pageNumber = 1,
            pageOffsetY = 0,
            pageHeight = PAGE_HEIGHT,
            contentStartY = MARGIN_TOP,
            contentEndY = PAGE_HEIGHT + 1  // Exceeds page bottom
        )
    }

    // ========================================================================
    // PageInfo Computed Properties Tests
    // ========================================================================

    @Test
    fun `contentHeight is calculated correctly`() {
        // Given
        val pageInfo = PageInfo(
            pageNumber = 1,
            pageOffsetY = 0,
            pageHeight = PAGE_HEIGHT,
            contentStartY = MARGIN_TOP,
            contentEndY = PAGE_HEIGHT - MARGIN_BOTTOM
        )

        // Then
        assertEquals(CONTENT_HEIGHT, pageInfo.contentHeight)
    }

    @Test
    fun `pageBottomY is calculated correctly`() {
        // Given - page 2 starts after page 1
        val pageInfo = PageInfo(
            pageNumber = 2,
            pageOffsetY = PAGE_HEIGHT,
            pageHeight = PAGE_HEIGHT,
            contentStartY = PAGE_HEIGHT + MARGIN_TOP,
            contentEndY = 2 * PAGE_HEIGHT - MARGIN_BOTTOM
        )

        // Then
        assertEquals(2 * PAGE_HEIGHT, pageInfo.pageBottomY)
    }

    @Test
    fun `hasParagraphs is false for empty page`() {
        // Given
        val pageInfo = PageInfo(
            pageNumber = 1,
            pageOffsetY = 0,
            pageHeight = PAGE_HEIGHT,
            contentStartY = MARGIN_TOP,
            contentEndY = PAGE_HEIGHT - MARGIN_BOTTOM,
            paragraphs = emptyList()
        )

        // Then
        assertFalse(pageInfo.hasParagraphs)
        assertNull(pageInfo.firstParagraph)
        assertNull(pageInfo.lastParagraph)
    }

    @Test
    fun `hasParagraphs is true when paragraphs exist`() {
        // Given
        val mockParagraph = mockk<Paragraph>(relaxed = true)
        val paragraphInPage = ParagraphInPage(
            paragraph = mockParagraph,
            boundsInPage = RectEMU(0, MARGIN_TOP, 1_000_000, MARGIN_TOP + 500_000)
        )

        val pageInfo = PageInfo(
            pageNumber = 1,
            pageOffsetY = 0,
            pageHeight = PAGE_HEIGHT,
            contentStartY = MARGIN_TOP,
            contentEndY = PAGE_HEIGHT - MARGIN_BOTTOM,
            paragraphs = listOf(paragraphInPage)
        )

        // Then
        assertTrue(pageInfo.hasParagraphs)
        assertEquals(mockParagraph, pageInfo.firstParagraph)
        assertEquals(mockParagraph, pageInfo.lastParagraph)
    }

    // ========================================================================
    // PageInfo Coordinate Conversion Tests
    // ========================================================================

    @Test
    fun `containsY returns true for Y within page bounds`() {
        // Given
        val pageInfo = PageInfo(
            pageNumber = 1,
            pageOffsetY = 0,
            pageHeight = PAGE_HEIGHT,
            contentStartY = MARGIN_TOP,
            contentEndY = PAGE_HEIGHT - MARGIN_BOTTOM
        )

        // Then
        assertTrue(pageInfo.containsY(0))  // Top edge
        assertTrue(pageInfo.containsY(PAGE_HEIGHT / 2))  // Middle
        assertTrue(pageInfo.containsY(PAGE_HEIGHT - 1))  // Just before bottom
    }

    @Test
    fun `containsY returns false for Y outside page bounds`() {
        // Given
        val pageInfo = PageInfo(
            pageNumber = 1,
            pageOffsetY = 0,
            pageHeight = PAGE_HEIGHT,
            contentStartY = MARGIN_TOP,
            contentEndY = PAGE_HEIGHT - MARGIN_BOTTOM
        )

        // Then
        assertFalse(pageInfo.containsY(-1))  // Before page
        assertFalse(pageInfo.containsY(PAGE_HEIGHT))  // At page bottom (exclusive)
        assertFalse(pageInfo.containsY(PAGE_HEIGHT + 1))  // After page
    }

    @Test
    fun `containsContentY returns true for Y within content area`() {
        // Given
        val pageInfo = PageInfo(
            pageNumber = 1,
            pageOffsetY = 0,
            pageHeight = PAGE_HEIGHT,
            contentStartY = MARGIN_TOP,
            contentEndY = PAGE_HEIGHT - MARGIN_BOTTOM
        )

        // Then
        assertTrue(pageInfo.containsContentY(MARGIN_TOP))  // Content start
        assertTrue(pageInfo.containsContentY(PAGE_HEIGHT / 2))  // Middle
        assertTrue(pageInfo.containsContentY(PAGE_HEIGHT - MARGIN_BOTTOM - 1))  // Just before content end
    }

    @Test
    fun `containsContentY returns false for Y in margins`() {
        // Given
        val pageInfo = PageInfo(
            pageNumber = 1,
            pageOffsetY = 0,
            pageHeight = PAGE_HEIGHT,
            contentStartY = MARGIN_TOP,
            contentEndY = PAGE_HEIGHT - MARGIN_BOTTOM
        )

        // Then
        assertFalse(pageInfo.containsContentY(0))  // Top margin
        assertFalse(pageInfo.containsContentY(MARGIN_TOP - 1))  // Just before content
        assertFalse(pageInfo.containsContentY(PAGE_HEIGHT - MARGIN_BOTTOM))  // Content end (exclusive)
        assertFalse(pageInfo.containsContentY(PAGE_HEIGHT - 1))  // Bottom margin
    }

    @Test
    fun `toPageRelativeY converts document Y to page-relative Y`() {
        // Given - page 2
        val pageInfo = PageInfo(
            pageNumber = 2,
            pageOffsetY = PAGE_HEIGHT,
            pageHeight = PAGE_HEIGHT,
            contentStartY = PAGE_HEIGHT + MARGIN_TOP,
            contentEndY = 2 * PAGE_HEIGHT - MARGIN_BOTTOM
        )

        // When
        val documentY = PAGE_HEIGHT + 500_000
        val pageRelativeY = pageInfo.toPageRelativeY(documentY)

        // Then
        assertEquals(500_000, pageRelativeY)
    }

    @Test
    fun `toDocumentY converts page-relative Y to document Y`() {
        // Given - page 2
        val pageInfo = PageInfo(
            pageNumber = 2,
            pageOffsetY = PAGE_HEIGHT,
            pageHeight = PAGE_HEIGHT,
            contentStartY = PAGE_HEIGHT + MARGIN_TOP,
            contentEndY = 2 * PAGE_HEIGHT - MARGIN_BOTTOM
        )

        // When
        val pageRelativeY = 500_000
        val documentY = pageInfo.toDocumentY(pageRelativeY)

        // Then
        assertEquals(PAGE_HEIGHT + 500_000, documentY)
    }

    @Test
    fun `coordinate conversion round trip is accurate`() {
        // Given
        val pageInfo = PageInfo(
            pageNumber = 2,
            pageOffsetY = PAGE_HEIGHT,
            pageHeight = PAGE_HEIGHT,
            contentStartY = PAGE_HEIGHT + MARGIN_TOP,
            contentEndY = 2 * PAGE_HEIGHT - MARGIN_BOTTOM
        )
        val originalDocumentY = PAGE_HEIGHT + 750_000

        // When - round trip
        val pageRelativeY = pageInfo.toPageRelativeY(originalDocumentY)
        val resultDocumentY = pageInfo.toDocumentY(pageRelativeY)

        // Then
        assertEquals(originalDocumentY, resultDocumentY)
    }

    // ========================================================================
    // PageInfo Remaining Height Tests
    // ========================================================================

    @Test
    fun `getRemainingContentHeight from content start`() {
        // Given
        val pageInfo = PageInfo(
            pageNumber = 1,
            pageOffsetY = 0,
            pageHeight = PAGE_HEIGHT,
            contentStartY = MARGIN_TOP,
            contentEndY = PAGE_HEIGHT - MARGIN_BOTTOM
        )

        // When
        val remaining = pageInfo.getRemainingContentHeight(MARGIN_TOP)

        // Then
        assertEquals(CONTENT_HEIGHT, remaining)
    }

    @Test
    fun `getRemainingContentHeight from middle of content`() {
        // Given
        val pageInfo = PageInfo(
            pageNumber = 1,
            pageOffsetY = 0,
            pageHeight = PAGE_HEIGHT,
            contentStartY = MARGIN_TOP,
            contentEndY = PAGE_HEIGHT - MARGIN_BOTTOM
        )
        val currentY = MARGIN_TOP + 5_000_000  // 5M EMU into content

        // When
        val remaining = pageInfo.getRemainingContentHeight(currentY)

        // Then
        assertEquals(CONTENT_HEIGHT - 5_000_000, remaining)
    }

    @Test
    fun `getRemainingContentHeight at content end returns zero`() {
        // Given
        val pageInfo = PageInfo(
            pageNumber = 1,
            pageOffsetY = 0,
            pageHeight = PAGE_HEIGHT,
            contentStartY = MARGIN_TOP,
            contentEndY = PAGE_HEIGHT - MARGIN_BOTTOM
        )

        // When
        val remaining = pageInfo.getRemainingContentHeight(PAGE_HEIGHT - MARGIN_BOTTOM)

        // Then
        assertEquals(0, remaining)
    }

    @Test
    fun `getRemainingContentHeight past content end returns zero`() {
        // Given
        val pageInfo = PageInfo(
            pageNumber = 1,
            pageOffsetY = 0,
            pageHeight = PAGE_HEIGHT,
            contentStartY = MARGIN_TOP,
            contentEndY = PAGE_HEIGHT - MARGIN_BOTTOM
        )

        // When
        val remaining = pageInfo.getRemainingContentHeight(PAGE_HEIGHT)

        // Then
        assertEquals(0, remaining)
    }

    @Test
    fun `getRemainingContentHeight before content start uses content start`() {
        // Given
        val pageInfo = PageInfo(
            pageNumber = 1,
            pageOffsetY = 0,
            pageHeight = PAGE_HEIGHT,
            contentStartY = MARGIN_TOP,
            contentEndY = PAGE_HEIGHT - MARGIN_BOTTOM
        )

        // When - Y is in top margin
        val remaining = pageInfo.getRemainingContentHeight(0)

        // Then - should use contentStartY as minimum
        assertEquals(CONTENT_HEIGHT, remaining)
    }

    // ========================================================================
    // ParagraphInPage Tests
    // ========================================================================

    @Test
    fun `valid ParagraphInPage creation`() {
        // Given
        val mockParagraph = mockk<Paragraph>(relaxed = true)
        val bounds = RectEMU(0, MARGIN_TOP, 1_000_000, MARGIN_TOP + 500_000)

        // When
        val pip = ParagraphInPage(
            paragraph = mockParagraph,
            startLine = 0,
            endLine = 1,
            boundsInPage = bounds
        )

        // Then
        assertEquals(mockParagraph, pip.paragraph)
        assertEquals(0, pip.startLine)
        assertEquals(1, pip.endLine)
        assertEquals(bounds, pip.boundsInPage)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `negative start line throws exception`() {
        val mockParagraph = mockk<Paragraph>(relaxed = true)
        ParagraphInPage(
            paragraph = mockParagraph,
            startLine = -1,
            endLine = 1,
            boundsInPage = RectEMU(0, 0, 100, 100)
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `end line not greater than start line throws exception`() {
        val mockParagraph = mockk<Paragraph>(relaxed = true)
        ParagraphInPage(
            paragraph = mockParagraph,
            startLine = 1,
            endLine = 1,  // Equal to startLine
            boundsInPage = RectEMU(0, 0, 100, 100)
        )
    }

    @Test
    fun `lineCount is calculated correctly`() {
        // Given
        val mockParagraph = mockk<Paragraph>(relaxed = true)
        val pip = ParagraphInPage(
            paragraph = mockParagraph,
            startLine = 2,
            endLine = 5,
            boundsInPage = RectEMU(0, 0, 100, 100)
        )

        // Then
        assertEquals(3, pip.lineCount)
    }

    @Test
    fun `isFirstLine returns true when startLine is 0`() {
        // Given
        val mockParagraph = mockk<Paragraph>(relaxed = true)
        val pip = ParagraphInPage(
            paragraph = mockParagraph,
            startLine = 0,
            endLine = 1,
            boundsInPage = RectEMU(0, 0, 100, 100)
        )

        // Then
        assertTrue(pip.isFirstLine)
    }

    @Test
    fun `isFirstLine returns false when startLine is not 0`() {
        // Given
        val mockParagraph = mockk<Paragraph>(relaxed = true)
        val pip = ParagraphInPage(
            paragraph = mockParagraph,
            startLine = 1,
            endLine = 2,
            boundsInPage = RectEMU(0, 0, 100, 100)
        )

        // Then
        assertFalse(pip.isFirstLine)
    }

    @Test
    fun `isCompleteParagraph returns true when startLine is 0`() {
        // Given
        val mockParagraph = mockk<Paragraph>(relaxed = true)
        val pip = ParagraphInPage(
            paragraph = mockParagraph,
            startLine = 0,
            endLine = 1,
            boundsInPage = RectEMU(0, 0, 100, 100)
        )

        // Then - MVP assumption: single line per paragraph
        assertTrue(pip.isCompleteParagraph)
    }

    @Test
    fun `default line range is 0 to 1`() {
        // Given
        val mockParagraph = mockk<Paragraph>(relaxed = true)
        val pip = ParagraphInPage(
            paragraph = mockParagraph,
            boundsInPage = RectEMU(0, 0, 100, 100)
        )

        // Then
        assertEquals(0, pip.startLine)
        assertEquals(1, pip.endLine)
    }
}
