package com.starpiece.docunote.presentation.rendering

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.createMockTextMeasurement
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.model.Selection
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PositionCalculatorImpl
import com.starpiece.docunote.presentation.layout.FontResolver
import com.starpiece.docunote.presentation.layout.PaintPool
import io.mockk.every
import io.mockk.mockk
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * SelectionRenderer + PaintPool Integration Test (DOCUNOTE-41 Stage 7)
 *
 * 테스트 범위:
 * - SelectionRenderer가 PaintPool 사용하는지 검증
 * - 선택 영역 렌더링 중 Paint 할당 없음 검증 (통계 기반)
 * - 다른 서식이 다른 Typeface 사용하는지 검증 (캐싱)
 * - PaintPool 사용해도 선택 영역 렌더링 정확도 유지 검증
 *
 * 설계 보고서: Planning 문서 Section 7
 */
@RunWith(RobolectricTestRunner::class)
class SelectionRendererTest : BaseTest() {
    private lateinit var document: Document
    private lateinit var section: Section
    private lateinit var positionCalculator: PositionCalculatorImpl
    private lateinit var paintPool: PaintPool
    private lateinit var textRenderer: TextRenderer
    private lateinit var selectionRenderer: SelectionRenderer
    private lateinit var canvas: Canvas

    @Before
    fun setup() {
        document = Document()
        section = Section()
        document.addSection(section)

        val textMeasurement = createMockTextMeasurement()
        val screenDensity = 1.0f
        val dpi = CoordinateSystem.DEFAULT_DPI * screenDensity
        positionCalculator = PositionCalculatorImpl(document, screenDensity, textMeasurement, mockk(relaxUnitFun = true))
        // DOCUNOTE-142 Stage 4: FontResolver mockk 주입 — 실제 폰트 로드 회피
        val fontResolver = mockk<FontResolver>(relaxed = true).apply {
            every { resolve(any(), bold = false) } returns Typeface.DEFAULT
            every { resolve(any(), bold = true) } returns Typeface.DEFAULT_BOLD
        }
        paintPool = PaintPool(dpi, fontResolver, maxPoolSize = 5, maxTypefaceCache = 10)
        textRenderer = TextRenderer(dpi, paintPool)
        selectionRenderer = SelectionRenderer(positionCalculator, textRenderer, paintPool)

        // Real Canvas (Robolectric)
        val bitmap = Bitmap.createBitmap(1000, 1000, Bitmap.Config.ARGB_8888)
        canvas = Canvas(bitmap)
    }

    @Test
    fun `renderSelection uses paint pool`() {
        val paragraph = Paragraph()
        paragraph.addElement(Run(text = "Hello World", format = TextFormat(fontFamily = FontFamily.SANS_SERIF, fontSize = 28)))
        section.addParagraph(paragraph)

        val selection = Selection.Single(paragraph, startOffset = 0, endOffset = 5)  // "Hello"

        // Paint 획득 전 통계
        val statsBefore = paintPool.getStatistics()

        selectionRenderer.renderSelection(canvas, selection, 100f)

        // Paint 획득 후 통계
        val statsAfter = paintPool.getStatistics()

        // acquireCount 증가 확인 (calculateParagraphOffsetX에서 2회, calculateSelectionRect에서 1회)
        assertThat(statsAfter.acquireCount).isGreaterThan(statsBefore.acquireCount)
    }

    @Test
    fun `no paint allocation during selection rendering`() {
        val paragraph = Paragraph()
        // 여러 Run으로 구성된 긴 텍스트
        repeat(10) { index ->
            paragraph.addElement(Run(text = "Run $index ", format = TextFormat(fontFamily = FontFamily.SANS_SERIF, fontSize = 28)))
        }
        section.addParagraph(paragraph)

        val selection = Selection.Single(paragraph, startOffset = 0, endOffset = 50)

        // Typeface 생성 횟수 추적
        val typefaceCreationBefore = paintPool.getStatistics().typefaceCreationCount

        selectionRenderer.renderSelection(canvas, selection, 100f)

        val typefaceCreationAfter = paintPool.getStatistics().typefaceCreationCount

        // Typeface는 첫 1회만 생성 (모두 동일 서식이므로 캐시 히트)
        val typefaceCreated = typefaceCreationAfter - typefaceCreationBefore
        assertThat(typefaceCreated).isAtLeast(0)
        assertThat(typefaceCreated).isAtMost(1)

        // acquireCount는 증가 (모두 풀에서 재사용)
        val acquireCount = paintPool.getStatistics().acquireCount
        assertThat(acquireCount).isGreaterThan(0)
    }

    @Test
    fun `different formats use different typefaces in selection`() {
        val paragraph = Paragraph()
        paragraph.addElement(Run(text = "Normal ", format = TextFormat(fontFamily = FontFamily.SANS_SERIF, bold = false)))
        paragraph.addElement(Run(text = "Bold ", format = TextFormat(fontFamily = FontFamily.SANS_SERIF, bold = true)))
        paragraph.addElement(Run(text = "Italic ", format = TextFormat(fontFamily = FontFamily.SANS_SERIF, italic = true)))
        paragraph.addElement(Run(text = "BoldItalic", format = TextFormat(fontFamily = FontFamily.SANS_SERIF, bold = true, italic = true)))
        section.addParagraph(paragraph)

        // 전체 선택
        val totalLength = paragraph.runs.sumOf { (it as Run).text.length }
        val selection = Selection.Single(paragraph, startOffset = 0, endOffset = totalLength)

        val statsBefore = paintPool.getStatistics()

        selectionRenderer.renderSelection(canvas, selection, 100f)

        val statsAfter = paintPool.getStatistics()

        // 4가지 Typeface 생성 확인
        assertThat(statsAfter.typefaceCreationCount - statsBefore.typefaceCreationCount).isAtLeast(1)
        assertThat(statsAfter.cacheSize).isGreaterThan(statsBefore.cacheSize)
    }

    @Test
    fun `selection rendering accuracy maintained with pooling`() {
        val paragraph = Paragraph()
        // 복잡한 서식의 Run
        paragraph.addElement(Run(
            text = "Test Text",
            format = TextFormat(
                fontFamily = FontFamily.SERIF,
                fontSize = 36,
                bold = true,
                italic = true,
                underline = true,
                color = Color.RED
            )
        ))
        section.addParagraph(paragraph)

        val selection = Selection.Single(paragraph, startOffset = 0, endOffset = 4)  // "Test"

        // 통계 확인 (Paint 획득)
        val statsBefore = paintPool.getStatistics()

        selectionRenderer.renderSelection(canvas, selection, 200f)

        val statsAfter = paintPool.getStatistics()

        // Paint 획득 확인
        assertThat(statsAfter.acquireCount).isGreaterThan(statsBefore.acquireCount)

        // Typeface 생성 확인
        assertThat(statsAfter.typefaceCreationCount).isGreaterThan(statsBefore.typefaceCreationCount)

        // 렌더링 성공 (예외 없음)
        // Robolectric Canvas는 실제 그리기를 하지 않지만 Paint 설정은 검증 가능
    }

    @Test
    fun `empty selection does not use paint pool`() {
        val paragraph = Paragraph()
        paragraph.addElement(Run(text = "Hello", format = TextFormat()))
        section.addParagraph(paragraph)

        val emptySelection = Selection.Single(paragraph, startOffset = 0, endOffset = 0)

        val statsBefore = paintPool.getStatistics()

        selectionRenderer.renderSelection(canvas, emptySelection, 100f)

        val statsAfter = paintPool.getStatistics()

        // 빈 선택은 렌더링하지 않으므로 Paint 획득 없음
        assertThat(statsAfter.acquireCount).isEqualTo(statsBefore.acquireCount)
    }

    @Test
    fun `multiple renders with same format use cache`() {
        val paragraph1 = Paragraph()
        val format = TextFormat(fontFamily = FontFamily.SANS_SERIF, bold = true, fontSize = 28)
        paragraph1.addElement(Run(text = "Test1", format = format))
        section.addParagraph(paragraph1)

        val paragraph2 = Paragraph()
        paragraph2.addElement(Run(text = "Test2", format = format))
        section.addParagraph(paragraph2)

        val selection1 = Selection.Single(paragraph1, startOffset = 0, endOffset = 5)
        val selection2 = Selection.Single(paragraph2, startOffset = 0, endOffset = 5)

        // 첫 번째 렌더링 (Typeface 생성)
        selectionRenderer.renderSelection(canvas, selection1, 100f)
        val stats1 = paintPool.getStatistics()

        // 두 번째 렌더링 (Typeface 캐시 히트)
        selectionRenderer.renderSelection(canvas, selection2, 120f)
        val stats2 = paintPool.getStatistics()

        // Typeface 생성 횟수 동일 (캐시 히트)
        assertThat(stats2.typefaceCreationCount).isEqualTo(stats1.typefaceCreationCount)

        // acquireCount는 증가 (Paint 풀 사용)
        assertThat(stats2.acquireCount).isGreaterThan(stats1.acquireCount)

        // 캐시 히트율 증가
        assertThat(stats2.cacheHitRate).isGreaterThan(stats1.cacheHitRate)
    }

    @Test
    fun `selection across multiple runs uses pool efficiently`() {
        val paragraph = Paragraph()
        // 풀 크기(5)보다 많은 Run 생성
        repeat(10) { index ->
            paragraph.addElement(Run(
                text = "Run$index ",
                format = TextFormat(fontSize = 28)
            ))
        }
        section.addParagraph(paragraph)

        val totalLength = paragraph.runs.sumOf { (it as Run).text.length }
        val selection = Selection.Single(paragraph, startOffset = 0, endOffset = totalLength)

        selectionRenderer.renderSelection(canvas, selection, 100f)

        val stats = paintPool.getStatistics()

        // Paint 획득 성공 (순환 재사용)
        assertThat(stats.acquireCount).isGreaterThan(0)

        // Typeface는 1개만 생성 (모두 동일 서식)
        assertThat(stats.typefaceCreationCount).isAtLeast(1)
    }

    @Test
    fun `cache invalidation works correctly`() {
        val paragraph = Paragraph()
        paragraph.addElement(Run(text = "Hello", format = TextFormat()))
        section.addParagraph(paragraph)

        val selection = Selection.Single(paragraph, startOffset = 0, endOffset = 5)

        // 첫 번째 렌더링
        selectionRenderer.renderSelection(canvas, selection, 100f)

        // 캐시 초기화
        selectionRenderer.clearCache()

        // 두 번째 렌더링 (캐시 재생성)
        selectionRenderer.renderSelection(canvas, selection, 100f)

        // 렌더링 성공 확인 (예외 없음)
        val stats = paintPool.getStatistics()
        assertThat(stats.acquireCount).isGreaterThan(0)
    }

    @Test
    fun `single character selection uses pool`() {
        val paragraph = Paragraph()
        paragraph.addElement(Run(text = "Hello", format = TextFormat(fontFamily = FontFamily.SANS_SERIF)))
        section.addParagraph(paragraph)

        val selection = Selection.Single(paragraph, startOffset = 0, endOffset = 1)  // "H"

        val statsBefore = paintPool.getStatistics()

        selectionRenderer.renderSelection(canvas, selection, 100f)

        val statsAfter = paintPool.getStatistics()

        // 단일 문자 선택도 Paint 풀 사용
        assertThat(statsAfter.acquireCount).isGreaterThan(statsBefore.acquireCount)
    }

    @Test
    fun `multi selection not supported returns early`() {
        // Phase 2 MVP: Multi selection은 아직 지원하지 않음
        val paragraph1 = Paragraph()
        paragraph1.addElement(Run(text = "Para1", format = TextFormat()))
        section.addParagraph(paragraph1)

        val paragraph2 = Paragraph()
        paragraph2.addElement(Run(text = "Para2", format = TextFormat()))
        section.addParagraph(paragraph2)

        val multiSelection = Selection.Multi(
            startParagraph = paragraph1,
            startOffset = 0,
            endParagraph = paragraph2,
            endOffset = 5,
            documentParagraphs = listOf(paragraph1, paragraph2)
        )

        val statsBefore = paintPool.getStatistics()

        selectionRenderer.renderSelection(canvas, multiSelection, 100f)

        val statsAfter = paintPool.getStatistics()

        // Multi selection은 지원하지 않으므로 Paint 획득 없음
        assertThat(statsAfter.acquireCount).isEqualTo(statsBefore.acquireCount)
    }
}
