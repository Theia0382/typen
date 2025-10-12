package com.starpiece.docunote.domain.model

import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.TextFormat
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
    fun `getTextLength - 빈 Paragraph`() {
        val paragraph = Paragraph()
        assertEquals(0, paragraph.getTextLength())
    }

    @Test
    fun `getTextLength - 단일 Run`() {
        val paragraph = Paragraph().apply {
            addElement(Run(text = "Hello"))
        }
        assertEquals(5, paragraph.getTextLength())
    }

    @Test
    fun `getTextLength - 복수 Run`() {
        val paragraph = Paragraph().apply {
            addElement(Run(text = "Hello "))  // 6
            addElement(Run(text = "World"))   // 5
        }
        assertEquals(11, paragraph.getTextLength())
    }

    @Test
    fun `getTextLength - 빈 Run 포함`() {
        val paragraph = Paragraph().apply {
            addElement(Run(text = "Hello"))
            addElement(Run(text = ""))        // 빈 Run
            addElement(Run(text = "World"))
        }
        assertEquals(10, paragraph.getTextLength())
    }

    @Test
    fun `getTextLength - 3개 Run 복잡한 서식`() {
        val paragraph = Paragraph().apply {
            addElement(Run(text = "Hello ", format = TextFormat()))       // 6
            addElement(Run(text = "Beautiful ", format = TextFormat(bold = true)))  // 10
            addElement(Run(text = "World", format = TextFormat(italic = true)))     // 5
        }
        assertEquals(21, paragraph.getTextLength())
    }

    @Test
    fun `getTextLength - 모든 Run이 빈 텍스트`() {
        val paragraph = Paragraph().apply {
            addElement(Run(text = ""))
            addElement(Run(text = ""))
            addElement(Run(text = ""))
        }
        assertEquals(0, paragraph.getTextLength())
    }

    @Test
    fun `getTextLength - 긴 텍스트`() {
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
    fun `mapToRun - 빈 Paragraph offset 0`() {
        val paragraph = Paragraph()
        val (run, offset) = paragraph.mapToRun(0)
        assertNull(run)
        assertEquals(0, offset)
    }

    @Test
    fun `mapToRun - 단일 Run 시작점`() {
        val run1 = Run(text = "Hello")
        val paragraph = Paragraph().apply {
            addElement(run1)
        }
        val (resultRun, offset) = paragraph.mapToRun(0)
        assertEquals(run1, resultRun)
        assertEquals(0, offset)
    }

    @Test
    fun `mapToRun - 단일 Run 중간`() {
        val run1 = Run(text = "Hello")
        val paragraph = Paragraph().apply {
            addElement(run1)
        }
        val (resultRun, offset) = paragraph.mapToRun(3)
        assertEquals(run1, resultRun)
        assertEquals(3, offset)
    }

    @Test
    fun `mapToRun - 단일 Run 끝점`() {
        val run1 = Run(text = "Hello")
        val paragraph = Paragraph().apply {
            addElement(run1)
        }
        val (resultRun, offset) = paragraph.mapToRun(5)
        assertEquals(run1, resultRun)
        assertEquals(5, offset)
    }

    @Test
    fun `mapToRun - 복수 Run 첫 Run 시작`() {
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
    fun `mapToRun - 복수 Run 첫 Run 중간`() {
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
    fun `mapToRun - 복수 Run 경계 (첫 Run 끝)`() {
        val run1 = Run(text = "Hello ")  // 0-5, 경계=6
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
    fun `mapToRun - 복수 Run 둘째 Run 중간`() {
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
    fun `mapToRun - 복수 Run 끝점`() {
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
    fun `mapToRun - 3개 Run 복잡한 시나리오`() {
        val run1 = Run(text = "Hello ")       // 0-5 (6자)
        val run2 = Run(text = "Beautiful ")   // 6-15 (10자)
        val run3 = Run(text = "World")        // 16-20 (5자)
        val paragraph = Paragraph().apply {
            addElement(run1)
            addElement(run2)
            addElement(run3)
        }

        // Run1 시작
        val (r1, o1) = paragraph.mapToRun(0)
        assertEquals(run1, r1)
        assertEquals(0, o1)

        // Run1 중간
        val (r2, o2) = paragraph.mapToRun(3)
        assertEquals(run1, r2)
        assertEquals(3, o2)

        // Run1과 Run2 경계
        val (r3, o3) = paragraph.mapToRun(6)
        assertEquals(run2, r3)
        assertEquals(0, o3)

        // Run2 중간
        val (r4, o4) = paragraph.mapToRun(10)
        assertEquals(run2, r4)
        assertEquals(4, o4)

        // Run2와 Run3 경계
        val (r5, o5) = paragraph.mapToRun(16)
        assertEquals(run3, r5)
        assertEquals(0, o5)

        // Run3 끝
        val (r6, o6) = paragraph.mapToRun(21)
        assertEquals(run3, r6)
        assertEquals(5, o6)
    }

    @Test
    fun `mapToRun - 빈 Run 포함 시나리오`() {
        val run1 = Run(text = "Hello")  // 0-4 (5자)
        val run2 = Run(text = "")  // 빈 Run (길이 0)
        val run3 = Run(text = "World")  // 5-9 (5자)
        val paragraph = Paragraph().apply {
            addElement(run1)
            addElement(run2)
            addElement(run3)
        }

        // offset 5는 run1 끝이자 run3 시작
        // 빈 run2는 길이가 0이므로 건너뛰고 run3 반환
        val (resultRun, offset) = paragraph.mapToRun(5)
        assertEquals(run3, resultRun)
        assertEquals(0, offset)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `mapToRun - 범위 초과 예외`() {
        val paragraph = Paragraph().apply {
            addElement(Run(text = "Hello"))
        }
        paragraph.mapToRun(6)  // 5를 초과
    }

    @Test(expected = IllegalArgumentException::class)
    fun `mapToRun - 음수 offset 예외`() {
        val paragraph = Paragraph().apply {
            addElement(Run(text = "Hello"))
        }
        paragraph.mapToRun(-1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `mapToRun - 빈 Paragraph 범위 초과 예외`() {
        val paragraph = Paragraph()
        paragraph.mapToRun(1)
    }

    @Test
    fun `mapToRun - 단일 문자 Run들`() {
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
    fun `mapToRun - 긴 텍스트 성능 테스트`() {
        val paragraph = Paragraph().apply {
            repeat(10) { i ->
                addElement(Run(text = "A".repeat(100)))  // 10개 Run, 각 100자
            }
        }

        // 중간 지점 (500자 위치)
        val (resultRun, offset) = paragraph.mapToRun(500)
        assertNotNull(resultRun)
        // 500자 = 5번째 Run의 시작 (0-based index 5)
        assertEquals(0, offset)
    }

    // ========================================
    // Test Group 3: mapFromRun() - 16 tests
    // ========================================

    @Test
    fun `mapFromRun - 단일 Run 시작점`() {
        val run1 = Run(text = "Hello")
        val paragraph = Paragraph().apply {
            addElement(run1)
        }
        assertEquals(0, paragraph.mapFromRun(run1, 0))
    }

    @Test
    fun `mapFromRun - 단일 Run 중간`() {
        val run1 = Run(text = "Hello")
        val paragraph = Paragraph().apply {
            addElement(run1)
        }
        assertEquals(3, paragraph.mapFromRun(run1, 3))
    }

    @Test
    fun `mapFromRun - 단일 Run 끝점`() {
        val run1 = Run(text = "Hello")
        val paragraph = Paragraph().apply {
            addElement(run1)
        }
        assertEquals(5, paragraph.mapFromRun(run1, 5))
    }

    @Test
    fun `mapFromRun - 복수 Run 첫 Run`() {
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
    fun `mapFromRun - 복수 Run 둘째 Run`() {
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
    fun `mapFromRun - 3개 Run 복잡한 시나리오`() {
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
    fun `mapFromRun - runOffset 범위 초과 (안전 보정)`() {
        val run = Run(text = "Hello")
        val paragraph = Paragraph().apply {
            addElement(run)
        }

        // runOffset이 텍스트 길이 초과 → 안전하게 보정
        assertEquals(5, paragraph.mapFromRun(run, 10))
        assertEquals(5, paragraph.mapFromRun(run, 100))
    }

    @Test
    fun `mapFromRun - runOffset 음수 (안전 보정)`() {
        val run = Run(text = "Hello")
        val paragraph = Paragraph().apply {
            addElement(run)
        }

        // runOffset이 음수 → 0으로 보정
        assertEquals(0, paragraph.mapFromRun(run, -1))
        assertEquals(0, paragraph.mapFromRun(run, -100))
    }

    @Test
    fun `mapFromRun - 존재하지 않는 Run (안전 처리)`() {
        val run1 = Run(text = "Hello")
        val run2 = Run(text = "World")  // 추가되지 않음
        val paragraph = Paragraph().apply {
            addElement(run1)
        }

        // 존재하지 않는 Run → Paragraph 끝으로
        assertEquals(5, paragraph.mapFromRun(run2, 0))
        assertEquals(5, paragraph.mapFromRun(run2, 3))
    }

    @Test
    fun `mapFromRun - 빈 Paragraph`() {
        val run = Run(text = "Hello")
        val paragraph = Paragraph()

        // 빈 Paragraph에서 존재하지 않는 Run → 0 반환
        assertEquals(0, paragraph.mapFromRun(run, 0))
    }

    @Test
    fun `mapFromRun - 빈 Run 포함`() {
        val run1 = Run(text = "Hello")
        val run2 = Run(text = "")  // 빈 Run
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
    fun `mapFromRun - 모든 Run이 빈 텍스트`() {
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
    fun `mapFromRun - 단일 문자 Run들`() {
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
    fun `mapFromRun - 긴 텍스트 성능 테스트`() {
        val runs = mutableListOf<Run>()
        val paragraph = Paragraph().apply {
            repeat(10) { i ->
                val run = Run(text = "A".repeat(100))
                runs.add(run)
                addElement(run)
            }
        }

        // 5번째 Run의 중간 (offset 50)
        val targetRun = runs[5]
        val paragraphOffset = paragraph.mapFromRun(targetRun, 50)
        assertEquals(500 + 50, paragraphOffset)  // 5*100 + 50 = 550
    }

    @Test
    fun `mapFromRun - 다른 Paragraph의 Run`() {
        val run1 = Run(text = "Hello")
        val run2 = Run(text = "World")

        val paragraph1 = Paragraph().apply {
            addElement(run1)
        }

        val paragraph2 = Paragraph().apply {
            addElement(run2)
        }

        // paragraph1에 없는 run2 → paragraph1 끝으로
        assertEquals(5, paragraph1.mapFromRun(run2, 0))
    }

    @Test
    fun `양방향 매핑 일관성 검증`() {
        val paragraph = Paragraph().apply {
            addElement(Run(text = "Hello "))
            addElement(Run(text = "World"))
        }

        // Paragraph offset → Run → Paragraph offset (왕복 일관성)
        for (offset in 0..paragraph.getTextLength()) {
            val (run, runOffset) = paragraph.mapToRun(offset)
            if (run != null) {
                val mappedBack = paragraph.mapFromRun(run, runOffset)
                assertEquals("Offset $offset: 양방향 매핑 불일치", offset, mappedBack)
            }
        }
    }
}
