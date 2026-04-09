package com.starpiece.docunote

import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.ITextMeasurement
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.fail

/**
 * 테스트 유틸리티 함수 모음
 *
 * Stage 2: Domain 테스트 Foundation 수정
 * - ITextMeasurement Mock 헬퍼
 * - Custom Float Assertion Helper
 *
 * 작성일: 2025-11-05
 * 이슈: DOCUNOTE-67 Phase 0 Stage 2
 */

/**
 * ITextMeasurement Mock 생성 (기본 동작 포함)
 *
 * 기본 동작:
 * - measureTextWidth(format, text): 글자당 35px
 * - measureTextWidth(format, text, start, end): 글자 개수 * 35px
 * - getTextHeight(format): format.fontSize * 1.2f
 *
 * 사용 예:
 * ```kotlin
 * val textMeasurement = createMockTextMeasurement()
 * val calculator = PositionCalculatorImpl(document, layoutEngine, textMeasurement)
 * ```
 *
 * 커스터마이징:
 * ```kotlin
 * val textMeasurement = createMockTextMeasurement().apply {
 *     every { measureTextWidth(any(), "Hello") } returns 200f
 * }
 * ```
 */
fun createMockTextMeasurement(): ITextMeasurement {
    return mockk<ITextMeasurement>().apply {
        // 기본 동작: 글자당 35px (평균적인 영문 폰트 기준)
        every { measureTextWidth(any(), any<String>()) } answers {
            val text = it.invocation.args[1] as String
            text.length * 35.0f
        }

        // 부분 텍스트 측정: 문자 개수 * 35px
        every { measureTextWidth(any(), any<String>(), any(), any()) } answers {
            val start = it.invocation.args[2] as Int
            val end = it.invocation.args[3] as Int
            (end - start) * 35.0f
        }

        // 텍스트 높이: fontSize * 1.2 (line height factor)
        every { getTextHeight(any()) } answers {
            val format = it.invocation.args[0] as TextFormat
            format.fontSize * 1.2f
        }

        // DOCUNOTE-115: breakText 기본 동작 - 글자당 35px 가정, maxWidth 내 최대 문자 수 반환
        every { breakText(any(), any(), any(), any(), any()) } answers {
            val start = it.invocation.args[2] as Int
            val end = it.invocation.args[3] as Int
            val maxWidthPixel = it.invocation.args[4] as Float
            val charWidth = 35.0f
            val availableChars = (maxWidthPixel / charWidth).toInt()
            minOf(availableChars, end - start)
        }
    }
}

/**
 * Float 값 허용 오차 검증 헬퍼
 *
 * 사용 예:
 * ```kotlin
 * assertWithinTolerance(actual = 100.5f, expected = 100.0f, tolerance = 1.0f)
 * ```
 *
 * @param actual 실제 값
 * @param expected 예상 값
 * @param tolerance 허용 오차 (절댓값)
 * @throws AssertionError 허용 오차 초과 시
 */
fun assertWithinTolerance(actual: Float, expected: Float, tolerance: Float) {
    val diff = Math.abs(actual - expected)
    if (diff > tolerance) {
        fail("Expected $expected ± $tolerance, but was $actual (diff: $diff)")
    }
}

/**
 * Float 값 허용 오차 검증 (fluent API 스타일)
 *
 * 사용 예:
 * ```kotlin
 * FloatAssertion(width).isWithin(10f).of(expectedWidth)
 * ```
 *
 * Truth 라이브러리의 isWithin() 메서드와 유사한 API 제공
 */
class FloatAssertion(private val actual: Float) {
    fun isWithin(tolerance: Float): FloatToleranceAssertion {
        return FloatToleranceAssertion(actual, tolerance)
    }
}

/**
 * Float 허용 오차 검증 - 중간 단계 (fluent API)
 */
class FloatToleranceAssertion(
    private val actual: Float,
    private val tolerance: Float
) {
    fun of(expected: Float) {
        assertWithinTolerance(actual, expected, tolerance)
    }
}

/**
 * assertThat() 스타일로 Float 검증 시작
 *
 * 사용 예:
 * ```kotlin
 * assertThat(width).isWithin(10f).of(expectedWidth)
 * ```
 *
 * 기존 테스트 코드 호환성 유지 목적
 */
fun assertThat(actual: Float): FloatAssertion {
    return FloatAssertion(actual)
}

// ============================================================================
// Phase 1 테스트 헬퍼 메서드 (DOCUNOTE-67)
// ============================================================================

/**
 * 단일 Run을 가진 Paragraph 생성
 *
 * 테스트에서 간단하게 Paragraph를 생성할 때 사용합니다.
 *
 * 사용 예:
 * ```kotlin
 * val run1 = Run("Hello")
 * val run2 = Run(" World")
 * val paragraph = createParagraph(run1, run2)
 * ```
 *
 * @param runs Paragraph에 추가할 Run들
 * @return 생성된 Paragraph
 */
fun createParagraph(vararg runs: com.starpiece.docunote.domain.document.model.Run): com.starpiece.docunote.domain.document.model.Paragraph {
    val paragraph = com.starpiece.docunote.domain.document.model.Paragraph()
    runs.forEach { paragraph.addElement(it) }
    return paragraph
}

/**
 * 단일 Paragraph를 가진 Section 생성
 *
 * 테스트에서 간단하게 Section을 생성할 때 사용합니다.
 *
 * 사용 예:
 * ```kotlin
 * val section = createSection("Hello World")
 * ```
 *
 * @param text Paragraph의 텍스트 내용
 * @return 생성된 Section
 */
fun createSection(text: String): com.starpiece.docunote.domain.document.model.Section {
    val section = com.starpiece.docunote.domain.document.model.Section()
    val paragraph = com.starpiece.docunote.domain.document.model.Paragraph()
    paragraph.addElement(com.starpiece.docunote.domain.document.model.Run(text))
    section.addParagraph(paragraph)
    return section
}

/**
 * 단일 Section, 단일 Paragraph 문서 생성
 *
 * 테스트에서 간단한 문서를 빠르게 생성할 때 사용합니다.
 *
 * 사용 예:
 * ```kotlin
 * val document = createSimpleDocument("Hello World")
 * ```
 *
 * @param text 문서의 텍스트 내용
 * @return 생성된 Document
 */
fun createSimpleDocument(text: String): com.starpiece.docunote.domain.document.model.Document {
    val document = com.starpiece.docunote.domain.document.model.Document()
    val section = createSection(text)
    document.addSection(section)
    return document
}

/**
 * 여러 Paragraph를 가진 문서 생성
 *
 * 테스트에서 여러 단락을 가진 문서를 빠르게 생성할 때 사용합니다.
 *
 * 사용 예:
 * ```kotlin
 * val document = createDocumentWithParagraphs("First", "Second", "Third")
 * ```
 *
 * @param texts 각 Paragraph의 텍스트 내용
 * @return 생성된 Document
 */
fun createDocumentWithParagraphs(vararg texts: String): com.starpiece.docunote.domain.document.model.Document {
    val document = com.starpiece.docunote.domain.document.model.Document()
    val section = com.starpiece.docunote.domain.document.model.Section()
    texts.forEach { text ->
        val paragraph = com.starpiece.docunote.domain.document.model.Paragraph()
        paragraph.addElement(com.starpiece.docunote.domain.document.model.Run(text))
        section.addParagraph(paragraph)
    }
    document.addSection(section)
    return document
}

/**
 * 커서를 Paragraph 끝으로 이동 (Extension function)
 *
 * 테스트에서 커서를 Paragraph 끝으로 이동시킬 때 사용합니다.
 *
 * 사용 예:
 * ```kotlin
 * val paragraph = document.sections[0].paragraphs[0]
 * textEditorEngine.setCursorToEnd(paragraph)
 * ```
 *
 * @receiver TextEditorEngine
 * @param paragraph 커서를 이동시킬 Paragraph
 * @throws IllegalStateException Paragraph에 parent section이 없는 경우
 */
fun com.starpiece.docunote.domain.editor.TextEditorEngine.setCursorToEnd(
    paragraph: com.starpiece.docunote.domain.document.model.Paragraph
) {
    val length = paragraph.getTextLength()
    val run = paragraph.runs.lastOrNull() as? com.starpiece.docunote.domain.document.model.Run
    val section = paragraph.parentSection
        ?: throw IllegalStateException("Paragraph has no parent section")

    this.setCursorPosition(
        com.starpiece.docunote.domain.layout.model.DocumentPosition(
            section = section,
            paragraph = paragraph,
            run = run,
            offset = length
        )
    )
}

/**
 * Point를 EMU로 변환
 *
 * 테스트에서 Point 단위를 EMU로 변환할 때 사용합니다.
 *
 * 사용 예:
 * ```kotlin
 * val fontSize_EMU = pointToEMU(14.0) // 14pt 폰트
 * ```
 *
 * @param pt Point 값
 * @return EMU 값
 */
fun pointToEMU(pt: Double): Int {
    return com.starpiece.docunote.domain.layout.CoordinateSystem.pointToEMU(pt.toFloat())
}

/**
 * EMU를 Pixel로 변환 (160 DPI 기준)
 *
 * 테스트에서 EMU 단위를 Pixel로 변환할 때 사용합니다.
 * 기본 DPI 160을 사용합니다.
 *
 * 사용 예:
 * ```kotlin
 * val width_px = emuToPixel(285750) // EMU를 픽셀로 변환
 * ```
 *
 * @param emu EMU 값
 * @return Pixel 값 (160 DPI 기준)
 */
fun emuToPixel(emu: Int): Float {
    return com.starpiece.docunote.domain.layout.CoordinateSystem.emuToPixel(emu, 160f)
}
