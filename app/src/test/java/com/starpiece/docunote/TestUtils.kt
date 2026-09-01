package com.starpiece.docunote

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.ITextMeasurement
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.fail

/**
 * 테스트 유틸리티 함수 모음
 *
 * Page-First 도메인 모델 (Document -> Page -> TextFlow -> Paragraph -> Run) 기반
 * helper 함수를 제공합니다.
 *
 * ## 제공 helper
 *
 * | helper | 설명 |
 * |--------|------|
 * | [createParagraph] | vararg Run 으로 immutable Paragraph 생성 |
 * | [createPermanentPage] | 단일 Run + Paragraph 으로 PermanentPage 생성 |
 * | [createSimpleDocument] | 단일 PermanentPage 문서 생성 |
 * | [createDocumentWithParagraphs] | 다수 Paragraph 을 가진 단일 PermanentPage 문서 생성 |
 *
 * ## 모델 비종속 helper
 *
 * [createMockTextMeasurement], [createFormatSensitiveMockTextMeasurement],
 * [assertWithinTolerance], [FloatAssertion], [pointToEMU], [emuToPixel].
 */

/**
 * ITextMeasurement Mock 생성 (기본 동작 포함)
 *
 * 기본 동작 (EMU 단위 반환):
 * - measureTextWidth(format, text): 글자당 100,000 EMU
 * - measureTextWidth(format, text, start, end): 글자 개수 * 100,000 EMU
 * - getTextHeight(format): fontSize 기반 EMU (half-points * 1.2 * EMU_PER_PT / 2)
 * - getBaselineOffset(format): 높이의 80%
 * - breakText(format, text, start, end, maxWidthEmu): maxWidth / 100,000 EMU per char
 *
 * 사용 예:
 * ```kotlin
 * val textMeasurement = createMockTextMeasurement()
 * val lineBreaker: ILineBreaker = AndroidLineBreaker(textMeasurement)
 * ```
 *
 * 커스터마이징:
 * ```kotlin
 * val textMeasurement = createMockTextMeasurement().apply {
 *     every { measureTextWidth(any(), "Hello") } returns 500_000L
 * }
 * ```
 */
fun createMockTextMeasurement(): ITextMeasurement {
    return mockk<ITextMeasurement>().apply {
        // 기본 동작: 글자당 약 100,000 EMU (35px @ 320dpi 상당)
        every { measureTextWidth(any(), any<String>()) } answers {
            val text = it.invocation.args[1] as String
            text.length * 100_000L
        }

        // 부분 텍스트 측정: 문자 개수 * 100,000 EMU
        every { measureTextWidth(any(), any<String>(), any(), any()) } answers {
            val start = it.invocation.args[2] as Int
            val end = it.invocation.args[3] as Int
            (end - start) * 100_000L
        }

        // 텍스트 높이: fontSize 기반 (half-points * 1.2 * EMU_PER_PT / 2)
        every { getTextHeight(any()) } answers {
            val format = it.invocation.args[0] as TextFormat
            (format.fontSize * 1.2f * com.starpiece.docunote.domain.layout.CoordinateSystem.EMU_PER_PT / 2).toLong()
        }

        // baseline offset: 높이의 80%
        every { getBaselineOffset(any()) } answers {
            val format = it.invocation.args[0] as TextFormat
            (format.fontSize * 1.2f * com.starpiece.docunote.domain.layout.CoordinateSystem.EMU_PER_PT / 2 * 0.8).toLong()
        }

        // breakText: EMU 기반 maxWidth / charWidthEmu
        every { breakText(any(), any(), any(), any(), any()) } answers {
            val start = it.invocation.args[2] as Int
            val end = it.invocation.args[3] as Int
            val maxWidthEmu = it.invocation.args[4] as Long
            val charWidthEmu = 100_000L
            val availableChars = (maxWidthEmu / charWidthEmu).toInt()
            minOf(availableChars, end - start)
        }
    }
}

/**
 * 폭 측정이 [TextFormat.fontSize] 에 비례하는 Mock [ITextMeasurement].
 *
 * [createMockTextMeasurement] 은 `measureTextWidth`/`breakText` 가 글자당 고정 100,000 EMU를
 * 반환해 fontSize 변경이 줄바꿈에 아무 영향을 주지 않는다 — 문단에 fontSize 를 적용해 char/line
 * 이 실제로 줄어드는(또는 늘어나는) 시나리오는 그 mock 으로 재현할 수 없다. 본 함수는
 * `measureTextWidth`/`breakText` 두 메서드만 `format.fontSize` 에 비례하도록 바꾼 변형이다 —
 * 그 외 [ITextMeasurement.getTextHeight]/[ITextMeasurement.getBaselineOffset] 은
 * [createMockTextMeasurement] 과 동일하게 fontSize 기반(변경 없음).
 *
 * 글자당 폭 = `fontSize(half-point) * 4,000L` EMU. 기본 fontSize(22, 11pt)에서 88,000
 * EMU/자 — [createMockTextMeasurement] 의 100,000 EMU/자와 비슷한 규모를 유지해 기존
 * 픽스처의 폭 감각을 벗어나지 않는다.
 *
 * 사용 예:
 * ```kotlin
 * val textMeasurement = createFormatSensitiveMockTextMeasurement()
 * val lineBreaker: ILineBreaker = AndroidLineBreaker(textMeasurement)
 * // 같은 문단이라도 fontSize 를 올리면 breakText 가 더 적은 문자만 반환한다.
 * ```
 */
fun createFormatSensitiveMockTextMeasurement(): ITextMeasurement {
    return mockk<ITextMeasurement>().apply {
        // 글자당 폭: fontSize(half-point) * 4,000L EMU.
        every { measureTextWidth(any(), any<String>()) } answers {
            val format = it.invocation.args[0] as TextFormat
            val text = it.invocation.args[1] as String
            text.length * format.fontSize.toLong() * FORMAT_SENSITIVE_CHAR_WIDTH_EMU_PER_HALF_POINT
        }

        // 부분 텍스트 측정: 문자 개수 * 글자당 폭(fontSize 비례).
        every { measureTextWidth(any(), any<String>(), any(), any()) } answers {
            val format = it.invocation.args[0] as TextFormat
            val start = it.invocation.args[2] as Int
            val end = it.invocation.args[3] as Int
            (end - start) * format.fontSize.toLong() * FORMAT_SENSITIVE_CHAR_WIDTH_EMU_PER_HALF_POINT
        }

        // 텍스트 높이: fontSize 기반 (half-points * 1.2 * EMU_PER_PT / 2) — createMockTextMeasurement 와 동일.
        every { getTextHeight(any()) } answers {
            val format = it.invocation.args[0] as TextFormat
            (format.fontSize * 1.2f * com.starpiece.docunote.domain.layout.CoordinateSystem.EMU_PER_PT / 2).toLong()
        }

        // baseline offset: 높이의 80% — createMockTextMeasurement 와 동일.
        every { getBaselineOffset(any()) } answers {
            val format = it.invocation.args[0] as TextFormat
            (format.fontSize * 1.2f * com.starpiece.docunote.domain.layout.CoordinateSystem.EMU_PER_PT / 2 * 0.8).toLong()
        }

        // breakText: EMU 기반 maxWidth / 글자당 폭(fontSize 비례).
        every { breakText(any(), any(), any(), any(), any()) } answers {
            val format = it.invocation.args[0] as TextFormat
            val start = it.invocation.args[2] as Int
            val end = it.invocation.args[3] as Int
            val maxWidthEmu = it.invocation.args[4] as Long
            val charWidthEmu = format.fontSize.toLong() * FORMAT_SENSITIVE_CHAR_WIDTH_EMU_PER_HALF_POINT
            val availableChars = (maxWidthEmu / charWidthEmu).toInt()
            minOf(availableChars, end - start)
        }
    }
}

/** [createFormatSensitiveMockTextMeasurement] 글자당 폭 산식의 비례 상수 (EMU / half-point). */
private const val FORMAT_SENSITIVE_CHAR_WIDTH_EMU_PER_HALF_POINT = 4_000L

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
// Domain Model (Page-First) 테스트 헬퍼
// ============================================================================

/**
 * 단일 Run 들로 Paragraph 생성 (immutable).
 *
 * [Paragraph] 시그니처 `(id, format, runs)` 에 맞게 [vararg] [Run] 을 immutable list 로
 * wrap 합니다. id 는 [ParagraphId.generate], format 은 [ParagraphFormat] 기본값을 사용합니다.
 *
 * 사용 예:
 * ```kotlin
 * val run1 = Run(id = RunId.generate(), text = "Hello", format = TextFormat())
 * val run2 = Run(id = RunId.generate(), text = " World", format = TextFormat())
 * val paragraph = createParagraph(run1, run2)
 * ```
 *
 * @param runs Paragraph 에 추가할 Run 들 (가변 인자, 순서대로 [Paragraph.runs] 에 할당).
 *             빈 vararg 도 허용 (빈 paragraph) — invariant I-PA2 자연 만족.
 * @return [Paragraph] 인스턴스
 */
fun createParagraph(vararg runs: Run): Paragraph =
    Paragraph(
        id = ParagraphId.generate(),
        format = ParagraphFormat(),
        runs = runs.toList()
    )

/**
 * 단일 Paragraph + 단일 Run 으로 [PermanentPage] 생성.
 *
 * legacy [createSection] 의 대체 helper 입니다. 현재는 Section 이 폐기되었고
 * [PermanentPage] 가 자기 [TextFlow] 의 owner 로서 paragraph 시퀀스를 보유합니다.
 *
 * 결과 PermanentPage 의 구조:
 * - [PermanentPage.id] = [PageId.generate]
 * - [PermanentPage.pageSettings] = [PageSettings.DEFAULT] (A4 + 40mm)
 * - [PermanentPage.flow] = [TextFlow] (paragraph 1 개, [text] 를 가진 Run 1 개)
 * - [PermanentPage.ephemeralPageIds] = `emptyList()`
 * - [PermanentPage.overlays] = `emptyList()`
 *
 * 사용 예:
 * ```kotlin
 * val page = createPermanentPage("Hello World")
 * ```
 *
 * @param text Run 의 텍스트 내용 (빈 문자열 허용 — invariant I-R1 / I-R2 자연 만족)
 * @return [PermanentPage] 인스턴스
 */
fun createPermanentPage(text: String): PermanentPage {
    val run = Run(
        id = RunId.generate(),
        text = text,
        format = TextFormat()
    )
    val paragraph = Paragraph(
        id = ParagraphId.generate(),
        format = ParagraphFormat(),
        runs = listOf(run)
    )
    val flow = TextFlow(paragraphs = listOf(paragraph))
    return PermanentPage(
        id = PageId.generate(),
        pageSettings = PageSettings.DEFAULT,
        overlays = emptyList(),
        flow = flow,
        ephemeralPageIds = emptyList()
    )
}

/**
 * 단일 PermanentPage 문서 생성.
 *
 * 시그니처: [Document] → [PermanentPage] → [TextFlow] → [Paragraph] → [Run].
 * legacy Section 단계를 PermanentPage 로 대체합니다.
 *
 * 사용 예:
 * ```kotlin
 * val document = createSimpleDocument("Hello World")
 * ```
 *
 * @param text 문서의 텍스트 내용
 * @return [Document] 인스턴스 (PermanentPage 1 + Paragraph 1 + Run 1)
 */
fun createSimpleDocument(text: String): Document {
    val page = createPermanentPage(text)
    return Document(
        id = DocumentId.generate(),
        pages = listOf(page),
        metadata = null
    )
}

/**
 * 다수의 Paragraph 를 가진 단일 PermanentPage 문서 생성.
 *
 * 시그니처: 단일 PermanentPage 의 [TextFlow.paragraphs] 에 여러 Paragraph 를 보유합니다.
 * legacy 에서는 단일 Section 안에 여러 Paragraph 를 보유했지만, Section 이 폐기되었으므로
 * 동등한 구조는 단일 PermanentPage 의 TextFlow 안 다중 Paragraph 입니다.
 *
 * 사용 예:
 * ```kotlin
 * val document = createDocumentWithParagraphs("First", "Second", "Third")
 * ```
 *
 * @param texts 각 Paragraph 의 Run 텍스트 내용
 * @return [Document] (PermanentPage 1 + Paragraph N + Run N)
 */
fun createDocumentWithParagraphs(vararg texts: String): Document {
    val paragraphs = texts.map { text ->
        val run = Run(
            id = RunId.generate(),
            text = text,
            format = TextFormat()
        )
        Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(run)
        )
    }
    val flow = TextFlow(paragraphs = paragraphs)
    val page = PermanentPage(
        id = PageId.generate(),
        pageSettings = PageSettings.DEFAULT,
        overlays = emptyList(),
        flow = flow,
        ephemeralPageIds = emptyList()
    )
    return Document(
        id = DocumentId.generate(),
        pages = listOf(page),
        metadata = null
    )
}

// ============================================================================
// 폐기된 helper
// ============================================================================
//
// `createSection(text: String)` — Section 폐기. 대체: [createPermanentPage].
//
// `TextEditorEngine.setCursorToEnd(paragraph: Paragraph)` — `parentSection` 양방향
// 참조에 의존했으나 현재 도메인 모델에서는 양방향 참조가 폐기되었습니다.
// ============================================================================

/**
 * Point 를 EMU 로 변환
 *
 * 테스트에서 Point 단위를 EMU 로 변환할 때 사용합니다.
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
    // CoordinateSystem.pointToEMU(Long) 반환값을 test util Int 시그니처에 맞추기 위한 .toInt() 변환.
    return com.starpiece.docunote.domain.layout.CoordinateSystem.pointToEMU(pt.toFloat()).toInt()
}

/**
 * EMU 를 Pixel 로 변환 (160 DPI 기준)
 *
 * 테스트에서 EMU 단위를 Pixel 로 변환할 때 사용합니다.
 * 기본 DPI 160 을 사용합니다.
 *
 * 사용 예:
 * ```kotlin
 * val width_px = emuToPixel(285750) // EMU 를 픽셀로 변환
 * ```
 *
 * @param emu EMU 값
 * @return Pixel 값 (160 DPI 기준)
 */
fun emuToPixel(emu: Int): Float {
    // CoordinateSystem.emuToPixel(Long) 에 맞추기 위한 .toLong() 변환.
    return com.starpiece.docunote.domain.layout.CoordinateSystem.emuToPixel(emu.toLong(), 160f)
}
