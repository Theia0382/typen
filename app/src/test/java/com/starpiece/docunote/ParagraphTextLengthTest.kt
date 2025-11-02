package com.starpiece.docunote.domain.document.model

import org.junit.Test
import com.starpiece.docunote.BaseTest
import org.junit.Assert.*

/**
 * Paragraph getTextLength() 단위 테스트
 *
 * Phase 2.5 Stage 3: ParagraphMappingTest 분할 (1/3)
 * 7개 테스트
 *
 * 테스트 범위:
 * - 빈 Paragraph
 * - 단일/복수 Run
 * - 빈 Run 포함
 * - 복잡한 포맷팅
 * - 긴 텍스트 성능
 */
class ParagraphTextLengthTest : BaseTest() {

    @Test
    fun `getTextLength - empty paragraph`() {
        val paragraph = Paragraph()
        assertEquals(0, paragraph.getTextLength())
    }

    @Test
    fun `getTextLength - single run`() {
        val paragraph = Paragraph().apply {
            addElement(Run(text = "Hello"))
        }
        assertEquals(5, paragraph.getTextLength())
    }

    @Test
    fun `getTextLength - multiple runs`() {
        val paragraph = Paragraph().apply {
            addElement(Run(text = "Hello "))  // 6
            addElement(Run(text = "World"))   // 5
        }
        assertEquals(11, paragraph.getTextLength())
    }

    @Test
    fun `getTextLength - with empty run`() {
        val paragraph = Paragraph().apply {
            addElement(Run(text = "Hello"))
            addElement(Run(text = ""))        // empty run
            addElement(Run(text = "World"))
        }
        assertEquals(10, paragraph.getTextLength())
    }

    @Test
    fun `getTextLength - three runs with complex formatting`() {
        val paragraph = Paragraph().apply {
            addElement(Run(text = "Hello ", format = TextFormat()))       // 6
            addElement(Run(text = "Beautiful ", format = TextFormat(bold = true)))  // 10
            addElement(Run(text = "World", format = TextFormat(italic = true)))     // 5
        }
        assertEquals(21, paragraph.getTextLength())
    }

    @Test
    fun `getTextLength - all runs with empty text`() {
        val paragraph = Paragraph().apply {
            addElement(Run(text = ""))
            addElement(Run(text = ""))
            addElement(Run(text = ""))
        }
        assertEquals(0, paragraph.getTextLength())
    }

    @Test
    fun `getTextLength - long text`() {
        val longText = "A".repeat(1000)
        val paragraph = Paragraph().apply {
            addElement(Run(text = longText))
        }
        assertEquals(1000, paragraph.getTextLength())
    }
}
