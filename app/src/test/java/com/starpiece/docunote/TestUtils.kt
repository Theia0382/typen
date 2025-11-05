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
