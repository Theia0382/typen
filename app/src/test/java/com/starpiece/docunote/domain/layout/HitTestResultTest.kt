package com.starpiece.docunote.domain.layout

import android.graphics.PointF
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * HitTestResult 단위 테스트
 *
 * Sealed class의 각 케이스와 변환 로직을 검증합니다.
 */
@RunWith(RobolectricTestRunner::class)
class HitTestResultTest {

    // Test fixtures
    private fun createTestSection(): Section {
        return Section()
    }

    private fun createTestParagraph(text: String = "Test paragraph"): Paragraph {
        val paragraph = Paragraph()
        if (text.isNotEmpty()) {
            paragraph.addElement(Run(text = text))
        }
        return paragraph
    }

    private fun createTestRun(text: String = "Test run"): Run {
        return Run(text = text)
    }

    @Test
    fun `Success 정상 생성 테스트`() {
        // Given
        val section = createTestSection()
        val paragraph = createTestParagraph()
        val run = createTestRun()
        val offset = 5

        // When
        val result = HitTestResult.Success(section, paragraph, run, offset)

        // Then
        assertEquals(section, result.section)
        assertEquals(paragraph, result.paragraph)
        assertEquals(run, result.run)
        assertEquals(offset, result.localOffset)
    }

    @Test
    fun `Success Run이 null인 경우 정상 생성`() {
        // Given
        val section = createTestSection()
        val paragraph = createTestParagraph()
        val offset = 0

        // When
        val result = HitTestResult.Success(section, paragraph, null, offset)

        // Then
        assertNull(result.run)
        assertEquals(0, result.localOffset)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `Success localOffset 음수 예외 테스트`() {
        // Given
        val section = createTestSection()
        val paragraph = createTestParagraph()
        val run = createTestRun()
        val offset = -1

        // When & Then - should throw
        HitTestResult.Success(section, paragraph, run, offset)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `Success localOffset 초과 예외 테스트`() {
        // Given
        val section = createTestSection()
        val paragraph = createTestParagraph()
        val run = createTestRun("Hello") // length = 5
        val offset = 6 // exceeds length

        // When & Then - should throw
        HitTestResult.Success(section, paragraph, run, offset)
    }

    @Test
    fun `Success localOffset가 Run 길이와 같은 경우 정상 생성`() {
        // Given - offset at end of run is valid
        val section = createTestSection()
        val paragraph = createTestParagraph()
        val run = createTestRun("Hello") // length = 5
        val offset = 5 // at end

        // When
        val result = HitTestResult.Success(section, paragraph, run, offset)

        // Then
        assertEquals(5, result.localOffset)
    }

    @Test
    fun `OutOfBounds 정상 생성 테스트`() {
        // Given
        val clickedPoint = PointF(1000f, 2000f)

        // When
        val result = HitTestResult.OutOfBounds(clickedPoint)

        // Then
        assertSame(clickedPoint, result.clickedPoint)
        assertEquals(1000f, result.clickedPoint.x, 0.001f)
        assertEquals(2000f, result.clickedPoint.y, 0.001f)
    }

    @Test
    fun `NoParagraphFound Section 있음 생성 테스트`() {
        // Given
        val section = createTestSection()

        // When
        val result = HitTestResult.NoParagraphFound(section)

        // Then
        assertEquals(section, result.section)
    }

    @Test
    fun `NoParagraphFound Section 없음 생성 테스트`() {
        // When
        val result = HitTestResult.NoParagraphFound(null)

        // Then
        assertNull(result.section)
    }

    @Test
    fun `NoRunFound 정상 생성 테스트`() {
        // Given
        val paragraph = createTestParagraph()

        // When
        val result = HitTestResult.NoRunFound(paragraph)

        // Then
        assertEquals(paragraph, result.paragraph)
    }

    @Test
    fun `isSuccess Success 케이스 테스트`() {
        // Given
        val section = createTestSection()
        val paragraph = createTestParagraph()
        val run = createTestRun()
        val result = HitTestResult.Success(section, paragraph, run, 0)

        // When & Then
        assertTrue(result.isSuccess())
    }

    @Test
    fun `isSuccess OutOfBounds 케이스 테스트`() {
        // Given
        val result = HitTestResult.OutOfBounds(PointF(100f, 200f))

        // When & Then
        assertFalse(result.isSuccess())
    }

    @Test
    fun `isSuccess NoParagraphFound 케이스 테스트`() {
        // Given
        val result = HitTestResult.NoParagraphFound(null)

        // When & Then
        assertFalse(result.isSuccess())
    }

    @Test
    fun `isSuccess NoRunFound 케이스 테스트`() {
        // Given
        val result = HitTestResult.NoRunFound(createTestParagraph())

        // When & Then
        assertFalse(result.isSuccess())
    }

    @Test
    fun `toDocumentPositionOrNull Success 케이스 변환 테스트`() {
        // Given
        val section = createTestSection()
        val paragraph = createTestParagraph()
        val run = createTestRun()
        val offset = 3
        val result = HitTestResult.Success(section, paragraph, run, offset)

        // When
        val position = result.toDocumentPositionOrNull()

        // Then
        assertNotNull(position)
        assertEquals(section, position?.section)
        assertEquals(paragraph, position?.paragraph)
        assertEquals(run, position?.run)
        assertEquals(offset, position?.offset)
    }

    @Test
    fun `toDocumentPositionOrNull Success Run null 케이스 변환 테스트`() {
        // Given
        val section = createTestSection()
        val paragraph = createTestParagraph()
        val result = HitTestResult.Success(section, paragraph, null, 0)

        // When
        val position = result.toDocumentPositionOrNull()

        // Then
        assertNotNull(position)
        assertNull(position?.run)
    }

    @Test
    fun `toDocumentPositionOrNull OutOfBounds 케이스 null 반환 테스트`() {
        // Given
        val result = HitTestResult.OutOfBounds(PointF(100f, 200f))

        // When
        val position = result.toDocumentPositionOrNull()

        // Then
        assertNull(position)
    }

    @Test
    fun `toDocumentPositionOrNull NoParagraphFound 케이스 null 반환 테스트`() {
        // Given
        val result = HitTestResult.NoParagraphFound(createTestSection())

        // When
        val position = result.toDocumentPositionOrNull()

        // Then
        assertNull(position)
    }

    @Test
    fun `toDocumentPositionOrNull NoRunFound 케이스 null 반환 테스트`() {
        // Given
        val result = HitTestResult.NoRunFound(createTestParagraph())

        // When
        val position = result.toDocumentPositionOrNull()

        // Then
        assertNull(position)
    }

    @Test
    fun `when 표현식 exhaustive 테스트`() {
        // Given - 모든 케이스를 처리해야 컴파일 가능
        val results: List<HitTestResult> = listOf(
            HitTestResult.Success(createTestSection(), createTestParagraph(), createTestRun(), 0),
            HitTestResult.OutOfBounds(PointF(0f, 0f)),
            HitTestResult.NoParagraphFound(null),
            HitTestResult.NoRunFound(createTestParagraph())
        )

        // When & Then - when 표현식이 모든 케이스를 처리해야 함
        results.forEach { result ->
            val message = when (result) {
                is HitTestResult.Success -> "Success"
                is HitTestResult.OutOfBounds -> "OutOfBounds"
                is HitTestResult.NoParagraphFound -> "NoParagraphFound"
                is HitTestResult.NoRunFound -> "NoRunFound"
            }
            assertNotNull(message) // 모든 케이스가 처리됨을 확인
        }
    }

    @Test
    fun `equals Success 케이스 테스트`() {
        // Given
        val section = createTestSection()
        val paragraph = createTestParagraph()
        val run = createTestRun()
        val result1 = HitTestResult.Success(section, paragraph, run, 5)
        val result2 = HitTestResult.Success(section, paragraph, run, 5)
        val result3 = HitTestResult.Success(section, paragraph, run, 3) // 다른 offset

        // Then
        assertEquals(result1, result2)
        assertNotEquals(result1, result3)
    }

    @Test
    fun `equals OutOfBounds 케이스 테스트`() {
        // Given
        val point1 = PointF(100f, 200f)
        val point2 = point1 // Same instance
        val result1 = HitTestResult.OutOfBounds(point1)
        val result2 = HitTestResult.OutOfBounds(point2)

        // Then
        assertEquals(result1, result2) // Same PointF instance

        // Different PointF instances
        val point3 = PointF(100f, 200f) // Same values as point1
        val point4 = PointF(150f, 250f) // Different values
        val result3 = HitTestResult.OutOfBounds(point3)
        val result4 = HitTestResult.OutOfBounds(point4)

        // PointF.equals() compares values in Android
        assertEquals(result1, result3) // Should be equal (same values)
        assertNotEquals(result1, result4) // Different values
    }

    @Test
    fun `hashCode 일관성 테스트`() {
        // Given
        val section = createTestSection()
        val paragraph = createTestParagraph()
        val run = createTestRun()
        val result1 = HitTestResult.Success(section, paragraph, run, 5)
        val result2 = HitTestResult.Success(section, paragraph, run, 5)

        // Then - 같은 값이면 같은 hashCode
        assertEquals(result1.hashCode(), result2.hashCode())
    }

    @Test
    fun `Sealed class hierarchy 검증 테스트`() {
        // Given
        val results: List<HitTestResult> = listOf(
            HitTestResult.Success(createTestSection(), createTestParagraph(), createTestRun(), 0),
            HitTestResult.OutOfBounds(PointF(0f, 0f)),
            HitTestResult.NoParagraphFound(null),
            HitTestResult.NoRunFound(createTestParagraph())
        )

        // When & Then - 모든 인스턴스가 HitTestResult의 하위 타입
        results.forEach { result ->
            assertTrue(result is HitTestResult)
        }
    }

    @Test
    fun `Success 다양한 offset 값 테스트`() {
        // Given
        val section = createTestSection()
        val paragraph = createTestParagraph()
        val run = createTestRun("Hello World") // length = 11
        val offsets = listOf(0, 1, 5, 10, 11)

        // When & Then - 모든 유효한 offset이 정상 생성되어야 함
        offsets.forEach { offset ->
            val result = HitTestResult.Success(section, paragraph, run, offset)
            assertEquals(offset, result.localOffset)
        }
    }

    @Test
    fun `toString 테스트 - Success`() {
        // Given
        val section = createTestSection()
        val paragraph = createTestParagraph()
        val run = createTestRun()
        val result = HitTestResult.Success(section, paragraph, run, 5)

        // When
        val string = result.toString()

        // Then - 주요 정보 포함 확인
        assertTrue(string.contains("Success"))
        assertTrue(string.contains("localOffset"))
    }

    @Test
    fun `toString 테스트 - OutOfBounds`() {
        // Given
        val result = HitTestResult.OutOfBounds(PointF(100f, 200f))

        // When
        val string = result.toString()

        // Then
        assertTrue(string.contains("OutOfBounds"))
        assertTrue(string.contains("clickedPoint"))
    }

    @Test
    fun `다양한 케이스 타입 체크 테스트`() {
        // Given
        val success = HitTestResult.Success(createTestSection(), createTestParagraph(), createTestRun(), 0)
        val outOfBounds = HitTestResult.OutOfBounds(PointF(0f, 0f))
        val noParagraph = HitTestResult.NoParagraphFound(null)
        val noRun = HitTestResult.NoRunFound(createTestParagraph())

        // Then - 타입 체크
        assertTrue(success is HitTestResult.Success)
        assertTrue(outOfBounds is HitTestResult.OutOfBounds)
        assertTrue(noParagraph is HitTestResult.NoParagraphFound)
        assertTrue(noRun is HitTestResult.NoRunFound)

        // 다른 타입이 아님을 확인
        assertFalse(success is HitTestResult.OutOfBounds)
        assertFalse(outOfBounds is HitTestResult.Success)
    }
}
