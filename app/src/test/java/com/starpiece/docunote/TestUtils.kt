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
 * # DOCUNOTE-150 Stage 9 — Page-First Domain Model v2 갱신
 *
 * 본 파일은 v2 도메인 모델 (Document → Page → TextFlow → Paragraph → Run, Section 폐기)
 * 시그니처에 맞추어 helper 함수가 갱신되었습니다.
 *
 * ## v1 → v2 변경 요약
 *
 * | helper | v1 시그니처 | v2 시그니처 |
 * |--------|-------------|-------------|
 * | `createParagraph(vararg runs)` | `Paragraph().addElement(*)` (mutable) | `Paragraph(id, ParagraphFormat(), runs.toList())` (immutable) |
 * | `createSection(text)` | Section + Paragraph + Run (Section 보유) | **폐기** — [createPermanentPage] 로 대체 (Section 자체 폐기) |
 * | `createPermanentPage(text)` | (없음) | PermanentPage + TextFlow + Paragraph + Run (v2 신설) |
 * | `createSimpleDocument(text)` | Document → Section → Paragraph → Run | Document → PermanentPage → TextFlow → Paragraph → Run |
 * | `createDocumentWithParagraphs(...)` | Document → Section (다중 paragraph 보유) | Document → PermanentPage → TextFlow (다중 paragraph 보유) |
 * | `setCursorToEnd(paragraph)` | `parentSection` 기반 | **폐기** — DocumentPosition v2 시그니처가 144-D / 144-F 에서 재정의되므로 `parentSection` 폐기 (R6) |
 *
 * ## 자동 흡수 정책 (Planning §Stage 9, R7)
 *
 * - 본 파일의 helper 호출 위주 테스트는 자동 흡수 영역 — v2 시그니처에 자연 정합.
 * - `Run("text")` 와 같은 v1 단축 생성자에 의존하는 호출처는 자식 이슈 (144-F) 가 흡수.
 * - `setCursorToEnd` 호출처는 자식 이슈 (144-D / 144-F) 가 흡수 — 본 Stage 시점 break 허용.
 *
 * ## ITextMeasurement Mock + Float Assertion (DOCUNOTE-67 Phase 0 Stage 2 인계)
 *
 * 모델 비종속 helper 는 그대로 보존 — [createMockTextMeasurement], [assertWithinTolerance],
 * [FloatAssertion], [pointToEMU], [emuToPixel].
 *
 * 작성일: 2026-05-02 (Stage 9)
 * 이슈: DOCUNOTE-150 Stage 9 (Implementation 마지막 Stage)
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
// Domain Model v2 (Page-First) 테스트 헬퍼 — DOCUNOTE-150 Stage 9
// ============================================================================

/**
 * 단일 Run 들로 Paragraph 생성 (v2 immutable).
 *
 * v2 [Paragraph] 시그니처 `(id, format, runs)` 에 맞게 [vararg] [Run] 을 immutable list 로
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
 * @return v2 [Paragraph] 인스턴스
 */
fun createParagraph(vararg runs: Run): Paragraph =
    Paragraph(
        id = ParagraphId.generate(),
        format = ParagraphFormat(),
        runs = runs.toList()
    )

/**
 * 단일 Paragraph + 단일 Run 으로 [PermanentPage] 생성 (v2 신설).
 *
 * v1 [createSection] 의 v2 대체 helper 입니다. v2 에서는 Section 이 폐기되었고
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
 * @return v2 [PermanentPage] 인스턴스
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
 * 단일 PermanentPage 문서 생성 (v2 갱신).
 *
 * v2 시그니처: [Document] → [PermanentPage] → [TextFlow] → [Paragraph] → [Run].
 * v1 의 Section 단계를 PermanentPage 로 대체합니다.
 *
 * 사용 예:
 * ```kotlin
 * val document = createSimpleDocument("Hello World")
 * ```
 *
 * @param text 문서의 텍스트 내용
 * @return v2 [Document] 인스턴스 (PermanentPage 1 + Paragraph 1 + Run 1)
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
 * 다수의 Paragraph 를 가진 단일 PermanentPage 문서 생성 (v2 갱신).
 *
 * v2 시그니처: 단일 PermanentPage 의 [TextFlow.paragraphs] 에 여러 Paragraph 를 보유합니다.
 * v1 에서는 단일 Section 안에 여러 Paragraph 를 보유했지만, Section 이 폐기되었으므로
 * 동등한 구조는 단일 PermanentPage 의 TextFlow 안 다중 Paragraph 입니다.
 *
 * 사용 예:
 * ```kotlin
 * val document = createDocumentWithParagraphs("First", "Second", "Third")
 * ```
 *
 * @param texts 각 Paragraph 의 Run 텍스트 내용
 * @return v2 [Document] (PermanentPage 1 + Paragraph N + Run N)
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
// 폐기된 helper (v1) — 호출처 break 는 후속 이슈가 흡수
// ============================================================================
//
// `createSection(text: String)` (v1) — Section 자체 폐기 (Stage 8). 대체: [createPermanentPage].
//
// `TextEditorEngine.setCursorToEnd(paragraph: Paragraph)` (v1) — `parentSection` 양방향
// 참조에 의존했으나 v2 에서는 양방향 참조가 폐기되었습니다 (D5 / Stage 4). v2 [DocumentPosition]
// 시그니처는 자식 이슈 144-D / 144-F 가 재정의하므로, 본 Stage 시점에는 helper 자체를 폐기
// 하고 호출처 break 를 허용합니다 (R6).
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
    // DOCUNOTE-163 Phase 1 Stage 2 (D5=A) — CoordinateSystem.pointToEMU(Long) 격상 후 test util Int 시그니처 보존을 위한 .toInt() 임시 변환.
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
    // DOCUNOTE-163 Phase 1 Stage 2 (D5=A) — CoordinateSystem.emuToPixel(Long) 격상 후 .toLong() 임시 변환.
    return com.starpiece.docunote.domain.layout.CoordinateSystem.emuToPixel(emu.toLong(), 160f)
}
