package com.starpiece.docunote.domain.document.model

import org.junit.Test
import com.starpiece.docunote.BaseTest
import org.junit.Assert.*

/**
 * Paragraph mapToRun() 단위 테스트
 *
 * Phase 2.5 Stage 3: ParagraphMappingTest 분할 (2/3)
 * 16개 테스트
 *
 * 테스트 범위:
 * - Paragraph offset → (Run, runOffset) 변환
 * - 빈 Paragraph
 * - 단일/복수/삼중 Run
 * - 경계값 처리
 * - 빈 Run 스킵
 * - 예외 처리
 * - 성능 테스트
 */
class ParagraphMapToRunTest : BaseTest() {

    @Test
    fun `mapToRun - empty paragraph offset 0`() {
        val paragraph = Paragraph()
        val (run, offset) = paragraph.mapToRun(0)
        assertNull(run)
        assertEquals(0, offset)
    }

    @Test
    fun `mapToRun - single run start`() {
        val run1 = Run(text = "Hello")
        val paragraph = Paragraph().apply {
            addElement(run1)
        }
        val (resultRun, offset) = paragraph.mapToRun(0)
        assertEquals(run1, resultRun)
        assertEquals(0, offset)
    }

    @Test
    fun `mapToRun - single run middle`() {
        val run1 = Run(text = "Hello")
        val paragraph = Paragraph().apply {
            addElement(run1)
        }
        val (resultRun, offset) = paragraph.mapToRun(3)
        assertEquals(run1, resultRun)
        assertEquals(3, offset)
    }

    @Test
    fun `mapToRun - single run end`() {
        val run1 = Run(text = "Hello")
        val paragraph = Paragraph().apply {
            addElement(run1)
        }
        val (resultRun, offset) = paragraph.mapToRun(5)
        assertEquals(run1, resultRun)
        assertEquals(5, offset)
    }

    @Test
    fun `mapToRun - multiple runs first run start`() {
        val run1 = Run(text = "Hello ")  // 0-5
        val run2 = Run(text = "World")   // 6-10
        val paragraph = Paragraph().apply {
            addElement(run1)
            addElement(run2)
        }
        val (resultRun, offset) = paragraph.mapToRun(0)
        assertEquals(run1, resultRun)
        assertEquals(0, offset)
    }

    @Test
    fun `mapToRun - multiple runs first run middle`() {
        val run1 = Run(text = "Hello ")
        val run2 = Run(text = "World")
        val paragraph = Paragraph().apply {
            addElement(run1)
            addElement(run2)
        }
        val (resultRun, offset) = paragraph.mapToRun(3)
        assertEquals(run1, resultRun)
        assertEquals(3, offset)
    }

    @Test
    fun `mapToRun - multiple runs boundary (first run end)`() {
        val run1 = Run(text = "Hello ")  // 0-5, boundary=6
        val run2 = Run(text = "World")   // 6-10
        val paragraph = Paragraph().apply {
            addElement(run1)
            addElement(run2)
        }
        val (resultRun, offset) = paragraph.mapToRun(6)
        assertEquals(run2, resultRun)
        assertEquals(0, offset)
    }

    @Test
    fun `mapToRun - multiple runs second run middle`() {
        val run1 = Run(text = "Hello ")
        val run2 = Run(text = "World")
        val paragraph = Paragraph().apply {
            addElement(run1)
            addElement(run2)
        }
        val (resultRun, offset) = paragraph.mapToRun(8)
        assertEquals(run2, resultRun)
        assertEquals(2, offset)
    }

    @Test
    fun `mapToRun - multiple runs end point`() {
        val run1 = Run(text = "Hello ")
        val run2 = Run(text = "World")
        val paragraph = Paragraph().apply {
            addElement(run1)
            addElement(run2)
        }
        val (resultRun, offset) = paragraph.mapToRun(11)
        assertEquals(run2, resultRun)
        assertEquals(5, offset)
    }

    @Test
    fun `mapToRun - three runs complex scenario`() {
        val run1 = Run(text = "Hello ")       // 0-5 (6 chars)
        val run2 = Run(text = "Beautiful ")   // 6-15 (10 chars)
        val run3 = Run(text = "World")        // 16-20 (5 chars)
        val paragraph = Paragraph().apply {
            addElement(run1)
            addElement(run2)
            addElement(run3)
        }

        // Run1 start
        val (r1, o1) = paragraph.mapToRun(0)
        assertEquals(run1, r1)
        assertEquals(0, o1)

        // Run1 middle
        val (r2, o2) = paragraph.mapToRun(3)
        assertEquals(run1, r2)
        assertEquals(3, o2)

        // Run1 and Run2 boundary
        val (r3, o3) = paragraph.mapToRun(6)
        assertEquals(run2, r3)
        assertEquals(0, o3)

        // Run2 middle
        val (r4, o4) = paragraph.mapToRun(10)
        assertEquals(run2, r4)
        assertEquals(4, o4)

        // Run2 and Run3 boundary
        val (r5, o5) = paragraph.mapToRun(16)
        assertEquals(run3, r5)
        assertEquals(0, o5)

        // Run3 end
        val (r6, o6) = paragraph.mapToRun(21)
        assertEquals(run3, r6)
        assertEquals(5, o6)
    }

    @Test
    fun `mapToRun - scenario with empty run`() {
        val run1 = Run(text = "Hello")  // 0-4 (5 chars)
        val run2 = Run(text = "")  // empty run (length 0)
        val run3 = Run(text = "World")  // 5-9 (5 chars)
        val paragraph = Paragraph().apply {
            addElement(run1)
            addElement(run2)
            addElement(run3)
        }

        // offset 5 is run1 end and run3 start
        // empty run2 has length 0 so skip and return run3
        val (resultRun, offset) = paragraph.mapToRun(5)
        assertEquals(run3, resultRun)
        assertEquals(0, offset)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `mapToRun - out of range exception`() {
        val paragraph = Paragraph().apply {
            addElement(Run(text = "Hello"))
        }
        paragraph.mapToRun(6)  // exceeds 5
    }

    @Test(expected = IllegalArgumentException::class)
    fun `mapToRun - negative offset exception`() {
        val paragraph = Paragraph().apply {
            addElement(Run(text = "Hello"))
        }
        paragraph.mapToRun(-1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `mapToRun - empty paragraph out of range exception`() {
        val paragraph = Paragraph()
        paragraph.mapToRun(1)
    }

    @Test
    fun `mapToRun - single character runs`() {
        val run1 = Run(text = "A")
        val run2 = Run(text = "B")
        val run3 = Run(text = "C")
        val paragraph = Paragraph().apply {
            addElement(run1)
            addElement(run2)
            addElement(run3)
        }

        val (r1, o1) = paragraph.mapToRun(0)
        assertEquals(run1, r1)
        assertEquals(0, o1)

        val (r2, o2) = paragraph.mapToRun(1)
        assertEquals(run2, r2)
        assertEquals(0, o2)

        val (r3, o3) = paragraph.mapToRun(2)
        assertEquals(run3, r3)
        assertEquals(0, o3)
    }

    @Test
    fun `mapToRun - long text performance test`() {
        val paragraph = Paragraph().apply {
            repeat(10) { i ->
                addElement(Run(text = "A".repeat(100)))  // 10 runs, 100 chars each
            }
        }

        // middle point (position 500)
        val (resultRun, offset) = paragraph.mapToRun(500)
        assertNotNull(resultRun)
        // 500 chars = start of 5th run (0-based index 5)
        assertEquals(0, offset)
    }
}
