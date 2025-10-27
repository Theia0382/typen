package com.starpiece.docunote.domain.document.model

import org.junit.Test
import org.junit.Assert.*

/**
 * Paragraph 매핑 함수 단위 테스트
 *
 * Phase 1.5 Day 1: 39개 테스트 케이스
 *
 * 테스트 그룹:
 * - getTextLength(): 7개 테스트
 * - mapToRun(): 16개 테스트
 * - mapFromRun(): 16개 테스트
 *
 * 참조: /workspaces/Docunote/Worklogs/20251012/20251012-225130-design-architect-커서시스템구현상세보고서.md
 * Section 3.1.2
 */
class ParagraphMappingTest {

    // ========================================
    // Test Group 1: getTextLength() - 7 tests
    // ========================================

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

    // ========================================
    // Test Group 2: mapToRun() - 16 tests
    // ========================================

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

    // ========================================
    // Test Group 3: mapFromRun() - 16 tests
    // ========================================

    @Test
    fun `mapFromRun - single run start`() {
        val run1 = Run(text = "Hello")
        val paragraph = Paragraph().apply {
            addElement(run1)
        }
        assertEquals(0, paragraph.mapFromRun(run1, 0))
    }

    @Test
    fun `mapFromRun - single run middle`() {
        val run1 = Run(text = "Hello")
        val paragraph = Paragraph().apply {
            addElement(run1)
        }
        assertEquals(3, paragraph.mapFromRun(run1, 3))
    }

    @Test
    fun `mapFromRun - single run end`() {
        val run1 = Run(text = "Hello")
        val paragraph = Paragraph().apply {
            addElement(run1)
        }
        assertEquals(5, paragraph.mapFromRun(run1, 5))
    }

    @Test
    fun `mapFromRun - multiple runs first run`() {
        val run1 = Run(text = "Hello ")
        val run2 = Run(text = "World")
        val paragraph = Paragraph().apply {
            addElement(run1)
            addElement(run2)
        }

        assertEquals(0, paragraph.mapFromRun(run1, 0))
        assertEquals(3, paragraph.mapFromRun(run1, 3))
        assertEquals(6, paragraph.mapFromRun(run1, 6))
    }

    @Test
    fun `mapFromRun - multiple runs second run`() {
        val run1 = Run(text = "Hello ")
        val run2 = Run(text = "World")
        val paragraph = Paragraph().apply {
            addElement(run1)
            addElement(run2)
        }

        assertEquals(6, paragraph.mapFromRun(run2, 0))
        assertEquals(8, paragraph.mapFromRun(run2, 2))
        assertEquals(11, paragraph.mapFromRun(run2, 5))
    }

    @Test
    fun `mapFromRun - three runs complex scenario`() {
        val run1 = Run(text = "Hello ")
        val run2 = Run(text = "Beautiful ")
        val run3 = Run(text = "World")
        val paragraph = Paragraph().apply {
            addElement(run1)
            addElement(run2)
            addElement(run3)
        }

        assertEquals(0, paragraph.mapFromRun(run1, 0))
        assertEquals(6, paragraph.mapFromRun(run2, 0))
        assertEquals(10, paragraph.mapFromRun(run2, 4))
        assertEquals(16, paragraph.mapFromRun(run3, 0))
        assertEquals(21, paragraph.mapFromRun(run3, 5))
    }

    @Test
    fun `mapFromRun - runOffset out of range (safe correction)`() {
        val run = Run(text = "Hello")
        val paragraph = Paragraph().apply {
            addElement(run)
        }

        // runOffset exceeds text length → safe correction
        assertEquals(5, paragraph.mapFromRun(run, 10))
        assertEquals(5, paragraph.mapFromRun(run, 100))
    }

    @Test
    fun `mapFromRun - runOffset negative (safe correction)`() {
        val run = Run(text = "Hello")
        val paragraph = Paragraph().apply {
            addElement(run)
        }

        // runOffset is negative → correct to 0
        assertEquals(0, paragraph.mapFromRun(run, -1))
        assertEquals(0, paragraph.mapFromRun(run, -100))
    }

    @Test
    fun `mapFromRun - non-existent run (safe handling)`() {
        val run1 = Run(text = "Hello")
        val run2 = Run(text = "World")  // not added
        val paragraph = Paragraph().apply {
            addElement(run1)
        }

        // non-existent run → to end of paragraph
        assertEquals(5, paragraph.mapFromRun(run2, 0))
        assertEquals(5, paragraph.mapFromRun(run2, 3))
    }

    @Test
    fun `mapFromRun - empty paragraph`() {
        val run = Run(text = "Hello")
        val paragraph = Paragraph()

        // non-existent run in empty paragraph → return 0
        assertEquals(0, paragraph.mapFromRun(run, 0))
    }

    @Test
    fun `mapFromRun - with empty run`() {
        val run1 = Run(text = "Hello")
        val run2 = Run(text = "")  // empty run
        val run3 = Run(text = "World")
        val paragraph = Paragraph().apply {
            addElement(run1)
            addElement(run2)
            addElement(run3)
        }

        assertEquals(5, paragraph.mapFromRun(run2, 0))
        assertEquals(5, paragraph.mapFromRun(run3, 0))
    }

    @Test
    fun `mapFromRun - all runs with empty text`() {
        val run1 = Run(text = "")
        val run2 = Run(text = "")
        val run3 = Run(text = "")
        val paragraph = Paragraph().apply {
            addElement(run1)
            addElement(run2)
            addElement(run3)
        }

        assertEquals(0, paragraph.mapFromRun(run1, 0))
        assertEquals(0, paragraph.mapFromRun(run2, 0))
        assertEquals(0, paragraph.mapFromRun(run3, 0))
    }

    @Test
    fun `mapFromRun - single character runs`() {
        val run1 = Run(text = "A")
        val run2 = Run(text = "B")
        val run3 = Run(text = "C")
        val paragraph = Paragraph().apply {
            addElement(run1)
            addElement(run2)
            addElement(run3)
        }

        assertEquals(0, paragraph.mapFromRun(run1, 0))
        assertEquals(1, paragraph.mapFromRun(run1, 1))
        assertEquals(1, paragraph.mapFromRun(run2, 0))
        assertEquals(2, paragraph.mapFromRun(run3, 0))
    }

    @Test
    fun `mapFromRun - long text performance test`() {
        val runs = mutableListOf<Run>()
        val paragraph = Paragraph().apply {
            repeat(10) { i ->
                val run = Run(text = "A".repeat(100))
                runs.add(run)
                addElement(run)
            }
        }

        // 5th run middle (offset 50)
        val targetRun = runs[5]
        val paragraphOffset = paragraph.mapFromRun(targetRun, 50)
        assertEquals(500 + 50, paragraphOffset)  // 5*100 + 50 = 550
    }

    @Test
    fun `mapFromRun - run from different paragraph`() {
        val run1 = Run(text = "Hello")
        val run2 = Run(text = "World")

        val paragraph1 = Paragraph().apply {
            addElement(run1)
        }

        val paragraph2 = Paragraph().apply {
            addElement(run2)
        }

        // run2 not in paragraph1 → to end of paragraph1
        assertEquals(5, paragraph1.mapFromRun(run2, 0))
    }

    @Test
    fun `bidirectional mapping consistency verification`() {
        val paragraph = Paragraph().apply {
            addElement(Run(text = "Hello "))
            addElement(Run(text = "World"))
        }

        // Paragraph offset → Run → Paragraph offset (round-trip consistency)
        for (offset in 0..paragraph.getTextLength()) {
            val (run, runOffset) = paragraph.mapToRun(offset)
            if (run != null) {
                val mappedBack = paragraph.mapFromRun(run, runOffset)
                assertEquals("Offset $offset: bidirectional mapping mismatch", offset, mappedBack)
            }
        }
    }
}
