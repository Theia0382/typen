package com.starpiece.docunote.domain.document.model

import org.junit.Test
import com.starpiece.docunote.BaseTest
import org.junit.Assert.*

/**
 * Paragraph mapFromRun() 단위 테스트
 *
 * Phase 2.5 Stage 3: ParagraphMappingTest 분할 (3/3)
 * 16개 테스트
 *
 * 테스트 범위:
 * - (Run, runOffset) → Paragraph offset 변환
 * - 단일/복수/삼중 Run
 * - 범위 초과 안전 처리
 * - 음수 runOffset 보정
 * - 존재하지 않는 Run 처리
 * - 빈 Paragraph/Run
 * - 양방향 매핑 일관성
 */
class ParagraphMapFromRunTest : BaseTest() {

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
