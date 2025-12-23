package com.starpiece.docunote.domain.layout.model

import com.starpiece.docunote.domain.document.model.Paragraph

/**
 * Page Information
 *
 * Contains metadata about a single page in the document layout.
 * Used by LayoutEngine for multi-page document handling.
 *
 * Page Layout Structure:
 * ```
 * +-----------------------------------+
 * |          Page N                   | <- pageOffsetY (document Y)
 * | +-------------------------------+ |
 * | |        marginTop              | |
 * | +-------------------------------+ | <- contentStartY
 * | |        Paragraph 1            | |
 * | |        Paragraph 2            | |
 * | |        Paragraph 3            | |
 * | +-------------------------------+ | <- contentEndY
 * | |        marginBottom           | |
 * | +-------------------------------+ |
 * +-----------------------------------+ <- pageOffsetY + pageHeight
 * ```
 *
 * Design Principles:
 * - Immutable: All properties are read-only
 * - 1-based page numbering (matches user expectations)
 * - EMU coordinates for consistency with document model
 *
 * @property pageNumber Page number (1-based, matches user-visible page numbers)
 * @property pageOffsetY Y coordinate of page start in document space (EMU)
 * @property pageHeight Total page height including margins (EMU)
 * @property contentStartY Y coordinate where content area begins (after top margin, EMU)
 * @property contentEndY Y coordinate where content area ends (before bottom margin, EMU)
 * @property paragraphs List of paragraphs contained in this page
 *
 * @see ParagraphInPage
 * @see com.starpiece.docunote.domain.layout.LayoutEngine
 */
data class PageInfo(
    val pageNumber: Int,
    val pageOffsetY: Int,
    val pageHeight: Int,
    val contentStartY: Int,
    val contentEndY: Int,
    val paragraphs: List<ParagraphInPage> = emptyList()
) {
    init {
        require(pageNumber > 0) {
            "Page number must be positive (1-based): $pageNumber"
        }
        require(pageOffsetY >= 0) {
            "Page offset Y must be non-negative: $pageOffsetY"
        }
        require(pageHeight > 0) {
            "Page height must be positive: $pageHeight"
        }
        require(contentStartY >= pageOffsetY) {
            "Content start Y ($contentStartY) must be >= page offset Y ($pageOffsetY)"
        }
        require(contentEndY > contentStartY) {
            "Content end Y ($contentEndY) must be > content start Y ($contentStartY)"
        }
        require(contentEndY <= pageOffsetY + pageHeight) {
            "Content end Y ($contentEndY) must be <= page bottom (${pageOffsetY + pageHeight})"
        }
    }

    /**
     * Content area height (excluding margins)
     *
     * This is the usable area for paragraph content.
     */
    val contentHeight: Int
        get() = contentEndY - contentStartY

    /**
     * Page bottom Y coordinate (document space, EMU)
     */
    val pageBottomY: Int
        get() = pageOffsetY + pageHeight

    /**
     * Check if a document Y coordinate falls within this page
     *
     * @param documentY Y coordinate in document space (EMU)
     * @return true if the coordinate is within this page bounds
     */
    fun containsY(documentY: Int): Boolean {
        return documentY >= pageOffsetY && documentY < pageBottomY
    }

    /**
     * Check if a document Y coordinate falls within the content area
     *
     * @param documentY Y coordinate in document space (EMU)
     * @return true if the coordinate is within the content area
     */
    fun containsContentY(documentY: Int): Boolean {
        return documentY >= contentStartY && documentY < contentEndY
    }

    /**
     * Convert document Y coordinate to page-relative Y coordinate
     *
     * @param documentY Y coordinate in document space (EMU)
     * @return Y coordinate relative to page top (EMU)
     */
    fun toPageRelativeY(documentY: Int): Int {
        return documentY - pageOffsetY
    }

    /**
     * Convert page-relative Y coordinate to document Y coordinate
     *
     * @param pageRelativeY Y coordinate relative to page top (EMU)
     * @return Y coordinate in document space (EMU)
     */
    fun toDocumentY(pageRelativeY: Int): Int {
        return pageRelativeY + pageOffsetY
    }

    /**
     * Get remaining content height available on this page
     *
     * @param currentContentY Current Y position within content area (EMU)
     * @return Remaining height in content area (EMU)
     */
    fun getRemainingContentHeight(currentContentY: Int): Int {
        return if (currentContentY >= contentEndY) {
            0
        } else {
            contentEndY - maxOf(contentStartY, currentContentY)
        }
    }

    /**
     * Check if this page has any paragraphs
     */
    val hasParagraphs: Boolean
        get() = paragraphs.isNotEmpty()

    /**
     * Get the first paragraph on this page, if any
     */
    val firstParagraph: Paragraph?
        get() = paragraphs.firstOrNull()?.paragraph

    /**
     * Get the last paragraph on this page, if any
     */
    val lastParagraph: Paragraph?
        get() = paragraphs.lastOrNull()?.paragraph
}

/**
 * Paragraph Information within a Page
 *
 * Represents a paragraph's position and extent within a specific page.
 * A paragraph may span multiple pages, in which case it will have
 * a ParagraphInPage entry for each page it occupies.
 *
 * MVP Limitation:
 * - Currently assumes paragraphs don't split across pages
 * - startLine and endLine are placeholder values (0, 1)
 * - Future: Support paragraph splitting at page boundaries
 *
 * @property paragraph Reference to the paragraph
 * @property startLine First line of paragraph on this page (0-based)
 * @property endLine Last line of paragraph on this page (exclusive)
 * @property boundsInPage Paragraph bounds relative to page content area (EMU)
 *
 * @see PageInfo
 */
data class ParagraphInPage(
    val paragraph: Paragraph,
    val startLine: Int = 0,
    val endLine: Int = 1,
    val boundsInPage: RectEMU
) {
    init {
        require(startLine >= 0) {
            "Start line must be non-negative: $startLine"
        }
        require(endLine > startLine) {
            "End line ($endLine) must be > start line ($startLine)"
        }
    }

    /**
     * Number of lines of this paragraph on this page
     */
    val lineCount: Int
        get() = endLine - startLine

    /**
     * Check if this is the first line of the paragraph
     */
    val isFirstLine: Boolean
        get() = startLine == 0

    /**
     * Check if this contains the complete paragraph
     *
     * Note: This assumes single-line paragraphs in MVP.
     * When multi-line support is added, this will need to compare
     * against total line count.
     */
    val isCompleteParagraph: Boolean
        get() = startLine == 0 // MVP: assume single line per paragraph
}
