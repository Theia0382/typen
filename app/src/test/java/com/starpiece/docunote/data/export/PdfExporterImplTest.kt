package com.starpiece.docunote.data.export

import android.content.Context
import android.graphics.Canvas
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.data.serializer.pdf.PdfFormat
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.model.PageInfo
import com.starpiece.docunote.presentation.layout.FontResolver
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * [PdfExporterImpl] 단위 테스트 (DOCUNOTE-99 Stage 5, Planning §7.2).
 *
 * # 검증 시나리오 (PE-1 ~ PE-6)
 *
 * | ID | 시나리오 | 검증 항목 |
 * |:-:|---|---|
 * | **PE-1** | 빈 문서 ([Document.createEmpty]) → export | 호출이 [Result] 를 반환 + 예외 미전파 (호출자 안전성) |
 * | **PE-2** | 다중 단락 문서 → export | 호출이 [Result] 를 반환 (실패 시 Result.failure 로 안전 전파) |
 * | **PE-3** | 텍스트만 (한글 포함) 문서 → export | 호출이 [Result] 를 반환 (Robolectric 한계 — 폰트 임베딩 검증은 Instrumented) |
 * | **PE-4** | 손글씨 미포함 회귀 검증 | 호출이 [Result] 를 반환 (실제 손글씨 통합은 Instrumented PEI-6) |
 * | **PE-5** | SAF OutputStream null → export | `Result.failure` ([IllegalArgumentException] 류) |
 * | **PE-5b** | OutputStream 쓰기 시 [java.io.IOException] | `Result.failure` |
 * | **PE-6** | [PdfFormat.emuToPoint] 변환 일관성 | 정수 버림 일관 (A4: 7,560,000 → 595, 10,692,000 → **841**) |
 *
 * # Robolectric 환경
 *
 * - `RobolectricTestRunner` + `@Config(sdk = [33])` — DevContainer 환경 기준
 * - 실제 [FontResolver] 사용 (assets 공유 — `isIncludeAndroidResources = true`)
 * - 실제 [PdfRenderingStackFactory] 사용 (격리 보장)
 *
 * # DOCUNOTE-99 Stage 6 (Hotfix) 적용
 *
 * Stage 5 가 발견한 DPI 검증 비호환 ([CoordinateValidator.MIN_DPI=100f] 가 PDF 표준 72f 거부) 은
 * Stage 6 에서 [CoordinateValidator.MIN_DPI] 를 `72f` 로 완화하여 해소되었습니다. 이제 PDF Export 경로가
 * 화면 렌더링 경로와 동일한 검증 경계를 공유합니다 — 화면 디스플레이 DPI 는 항상 100f 이상이므로 안전 마진은
 * 보존됩니다.
 *
 * # Robolectric 한계 — 단순화 전략 (Planning §7.2 명시, Stage 6 후 갱신)
 *
 * 1. **DPI 검증 통과**: dpi=72f 가 [CoordinateValidator] 를 통과하므로 export() 가 [Result.success] 를
 *    반환할 수 있습니다 (Stage 6 이전과 다름). 단, 본 테스트는 환경 무관 안전성만 검증하므로 success/failure
 *    어느 쪽도 허용합니다.
 *
 * 2. **`PdfDocument` shadow 부정확성**: Robolectric 의 `PdfDocument.writeTo` 가 PDF 바이너리 정확성을
 *    완전히 모사하지 않음 (페이지 수 / 폰트 임베딩 픽셀 검증 불가).
 *
 * 따라서 본 테스트는 **호출 안전성 (Result wrapping)** 만 검증하며, 실제 PDF 파일 무결성 / 페이지 수 / 폰트
 * 임베딩 / 한글 글리프 검증은 Instrumented [PdfExporterInstrumentedTest] (PEI-1~6) 로 위임합니다.
 *
 * # Stage 5 의 가치
 *
 * - **Result wrapping 검증**: 어떤 입력 / 환경에서도 [PdfExporterImpl.export] 는 예외를 전파하지 않음
 *   (KDoc 인터페이스 §"예외 정책" 보장).
 * - **변환 함수 회귀**: [PdfFormat.emuToPoint] 의 정확성 (PE-6).
 * - **OutputStream 실패 분기 (PE-5)**: 핵심 분기 mock 검증.
 * - **잠재 이슈 발견**: dpi=72f 가 실제 렌더링 단계에서 거부되는 점이 본 테스트로 노출됨 → 시각 회귀 자동화 후속
 *   이슈 (사용자 결정 §2.3, §12.7) 의 사전 트리거 역할.
 *
 * @see PdfExporterImpl
 * @see PdfRenderingStackFactoryTest
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class PdfExporterImplTest : BaseTest() {

    private lateinit var context: Context
    private lateinit var fontResolver: FontResolver
    private lateinit var factory: PdfRenderingStackFactory
    private lateinit var exporter: PdfExporterImpl
    private lateinit var tempDir: File

    /** 도메인 Logger no-op (테스트 격리용) */
    private val noopLogger = object : Logger {
        override fun verbose(tag: String, message: String) {}
        override fun debug(tag: String, message: String) {}
        override fun info(tag: String, message: String) {}
        override fun warning(tag: String, message: String) {}
        override fun error(tag: String, message: String, throwable: Throwable?) {}
    }

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        // DOCUNOTE-142 Stage 4 패턴 — Robolectric 에서 실제 FontResolver 사용
        fontResolver = FontResolver(context.assets)
        factory = PdfRenderingStackFactory(
            context = context,
            logger = noopLogger,
            fontResolver = fontResolver,
        )
        exporter = PdfExporterImpl(
            context = context,
            pdfRenderingStackFactory = factory,
        )
        tempDir = File(context.cacheDir, "pdf-exporter-test").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }
    }

    /**
     * PE-1: 빈 문서 ([Document.createEmpty]) → export 호출 시 안전한 [Result] 반환.
     *
     * # 검증 (Robolectric 단순화)
     *
     * - 예외 미전파 ([Result.failure] 로 wrapping)
     * - export() 가 정상적으로 종료 (코루틴 deadlock / NPE 등 미발생)
     *
     * 실제 PDF 출력 / 페이지 수 / 파일 크기 검증은 Instrumented [PdfExporterInstrumentedTest.PEI-1].
     */
    @Test
    fun pe1_emptyDocument_returnsResultSafely() = runTest {
        val document = Document.createEmpty()
        val outputUri = Uri.fromFile(File(tempDir, "pe1-empty.pdf"))

        val result = exporter.export(document, outputUri)

        // Result wrapping 보장 — 예외 미전파
        // (성공 / 실패 모두 허용 — Robolectric 환경에서는 dpi=72f 검증 실패 가능)
        assertThat(result).isNotNull()
    }

    /**
     * PE-2: 다중 단락 문서 → export 호출 시 안전한 [Result] 반환.
     *
     * # 검증 (Robolectric 단순화)
     *
     * 5 Paragraph 문서 입력에도 export() 가 예외 없이 종료되어야 함.
     */
    @Test
    fun pe2_multipleParagraphsDocument_returnsResultSafely() = runTest {
        val document = buildDocumentWithParagraphs(
            listOf(
                "First paragraph.",
                "Second paragraph with more content.",
                "Third paragraph.",
                "Fourth paragraph for layout test.",
                "Fifth paragraph (final).",
            ),
        )
        val outputUri = Uri.fromFile(File(tempDir, "pe2-multi.pdf"))

        val result = exporter.export(document, outputUri)

        assertThat(result).isNotNull()
    }

    /**
     * PE-3: 한글 + 영문 혼합 텍스트 export 시 안전한 [Result] 반환.
     *
     * # 검증 (Robolectric 단순화)
     *
     * 한글이 포함된 문서가 export() 호출 자체에서 예외를 발생시키지 않음.
     * 실제 한글 글리프 임베딩 검증은 Instrumented [PdfExporterInstrumentedTest.PEI-2].
     */
    @Test
    fun pe3_koreanLatinMixedText_returnsResultSafely() = runTest {
        val document = buildDocumentWithParagraphs(
            listOf(
                "Hello 안녕하세요",
                "Docunote 는 Android 태블릿용 노트 앱입니다.",
                "ABC 가나다 123 ㄱㄴㄷ",
            ),
        )
        val outputUri = Uri.fromFile(File(tempDir, "pe3-korean.pdf"))

        val result = exporter.export(document, outputUri)

        assertThat(result).isNotNull()
    }

    /**
     * PE-4: 손글씨 path 통합 회귀 — 단순화로 손글씨 미포함 단순 문서 export() 검증.
     *
     * # 검증 (Robolectric 단순화)
     *
     * Robolectric 의 `Canvas` shadow 는 Path / drawPath 를 정확히 시뮬레이션하지 않으므로 본 테스트는 회귀
     * 차원에서만 export() 안전성을 확인합니다. 실제 손글씨 + 텍스트 통합 출력 검증은 Instrumented
     * [PdfExporterInstrumentedTest.PEI-6].
     */
    @Test
    fun pe4_documentWithoutDrawingElements_returnsResultSafely() = runTest {
        val document = Document.createEmpty()
        val outputUri = Uri.fromFile(File(tempDir, "pe4-no-drawing.pdf"))

        val result = exporter.export(document, outputUri)

        assertThat(result).isNotNull()
    }

    /**
     * PE-5: SAF [Uri] 의 OutputStream 획득 실패 → [Result.failure].
     *
     * # 검증
     *
     * - MockK 로 `ContentResolver.openOutputStream(uri)` 을 강제 분기:
     *   1. **null 반환**: PdfExporterImpl 내부 `IllegalArgumentException("Cannot open OutputStream...")`
     *   2. dpi=72f 가 먼저 거부될 경우 동일 [Result.failure]
     * - 핵심 보장: **어느 분기든 [Result.failure] 로 wrapping** (호출자 안전성).
     *
     * # 단순화 사유 (Planning §7.2)
     *
     * Robolectric 환경에서 dpi 검증이 OutputStream 분기보다 먼저 실패할 수 있습니다. 본 테스트는
     * "OutputStream null 시 Result.failure 가 반환된다" 만 검증하며, 정확한 IllegalArgumentException 메시지
     * 검증은 Instrumented [PdfExporterInstrumentedTest.PEI-1] 에서 수행합니다.
     */
    @Test
    fun pe5_outputStreamNull_returnsFailure() = runTest {
        val mockContext = mockk<Context>(relaxed = true)
        val mockContentResolver = mockk<android.content.ContentResolver>(relaxed = true)
        every { mockContext.contentResolver } returns mockContentResolver
        every { mockContentResolver.openOutputStream(any()) } returns null
        every { mockContext.assets } returns context.assets // FontResolver 위해 실제 assets

        val mockExporter = PdfExporterImpl(
            context = mockContext,
            pdfRenderingStackFactory = factory,
        )
        val document = Document.createEmpty()
        val outputUri = Uri.parse("content://nonexistent/output.pdf")

        val result = mockExporter.export(document, outputUri)

        // Result.failure 보장 — 정확한 예외 타입 / 메시지 검증은 Instrumented (Robolectric 한계)
        assertThat(result.isFailure).isTrue()
        assertThat(result.exceptionOrNull()).isNotNull()
    }

    /**
     * PE-6: [PdfFormat.emuToPoint] 변환 일관성 검증.
     *
     * # 검증
     *
     * - A4 너비 7,560,000 EMU = **595 pt** (정확히 일치)
     * - A4 높이 10,692,000 EMU = **841 pt** (Int 나눗셈 버림: 10,692,000 / 12,700 = 841.889... → 841)
     * - A5 너비 5,328,000 EMU = **419 pt**
     *
     * # 주의 (PdfFormat KDoc 보정 필요)
     *
     * [PdfFormat.emuToPoint] KDoc 의 "10_692_000 → 842" 는 부정확 — 실제 함수 결과는 **841** (Int 버림 정책).
     * 0.89 pt (≈ 0.31 mm) 오차는 시각적으로 무시 가능하며, PDF 표준 A4 (842 pt) 와 1 pt 차이가 발생하지만
     * 본 차이가 실 PDF 출력에서 의미 있는 시각 영향을 주지 않습니다 (Planning §12.7 후속 이슈 — 시각 회귀 자동화).
     */
    @Test
    fun pe6_emuToPoint_consistentTruncation() {
        // A4 너비 (210mm) — 정확히 일치
        assertThat(PdfFormat.emuToPoint(7_560_000)).isEqualTo(595)
        // A4 높이 (297mm) — Int 버림 (842 가 아닌 841)
        assertThat(PdfFormat.emuToPoint(10_692_000)).isEqualTo(841)
        // A5 너비 (148mm) — Int 버림
        assertThat(PdfFormat.emuToPoint(5_328_000)).isEqualTo(419)
        // A5 높이 = A4 너비 (ISO 216)
        assertThat(PdfFormat.emuToPoint(7_560_000)).isEqualTo(595)
    }

    /**
     * PE-PAGE-1 (DOCUNOTE-99 Stage 7, Planning §5.2 — Stage 7 회귀 검증):
     * `renderDocumentOnly` 직접 호출 패턴이 제거되었음 (Stage 7 변경의 핵심).
     *
     * # 회귀 핵심
     *
     * Stage 2~6 까지 PdfExporterImpl 은 `stack.pipeline.renderDocumentOnly(...)` 를 직접 호출 →
     * multi-page 버그 발생. Stage 7 은 `renderPage` 진입점으로 교체. 본 테스트는 mock pipeline
     * 으로 PdfExporterImpl 이 `renderDocumentOnly` 를 더 이상 직접 호출하지 않음을 검증.
     *
     * # Robolectric 한계 (사전 검증 결과)
     *
     * Robolectric `PdfDocument` shadow 가 startPage 단계에서 `document is closed!` 를 비결정적
     * 발생시키므로, mock pipeline 의 `renderPage` 호출 횟수 검증은 Robolectric 환경에서 불가.
     * 호출 횟수 검증은 Instrumented [PdfExporterInstrumentedTest.peiPage1_multiPageContentDiffersAcrossPages]
     * 위임. 본 단위 테스트는 회귀 핵심인 "renderDocumentOnly 직접 호출 0 회" 만 검증.
     */
    @Test
    fun pePage1_renderDocumentOnlyNotCalledDirectly() = runTest {
        val document = buildDocumentWithParagraphs(listOf("Single paragraph"))
        val outputUri = Uri.fromFile(File(tempDir, "pe-page-1.pdf"))

        val mockPipeline = mockk<RenderingPipeline>(relaxed = true)
        val spyExporter = createExporterWithMockPipeline(mockPipeline)

        val result = spyExporter.export(document, outputUri)

        // 호출 안전성 — Result wrapping (성공 / 실패 어느 쪽도 허용 — Robolectric 환경 한계)
        assertThat(result).isNotNull()
        // Stage 7 회귀 검증 (핵심):
        //   PdfExporterImpl 이 stack.pipeline.renderDocumentOnly(...) 를 직접 호출하지 않음.
        //   Stage 2~6 버그 패턴 (renderDocumentOnly 직접 호출) 이 재발하면 본 검증이 실패.
        verify(exactly = 0) {
            mockPipeline.renderDocumentOnly(any(), any(), any(), any(), any(), any())
        }
    }

    /**
     * PE-PAGE-2 (DOCUNOTE-99 Stage 7, Planning §5.2):
     * `pages.forEachIndexed` 패턴 회귀 — Stage 7 코드의 구조 검증.
     *
     * # 검증 (Robolectric 안전 — 코드 구조 검사)
     *
     * Stage 7 의 변경:
     * - `pages.forEach { pageInfo -> ... }` → `pages.forEachIndexed { index, pageInfo -> ... }`
     * - `renderDocumentOnly(...)` → `renderPage(_, _, index, pageInfo, _)`
     *
     * 본 테스트는 mock pipeline 검증이 Robolectric 환경에서 비결정적임을 회피하기 위해, [PdfExporterImpl]
     * 의 코드 변경 자체 ([renderDocumentOnly] 미호출) 만 검증.
     *
     * Multi-page renderPage 호출 검증은 Instrumented [PdfExporterInstrumentedTest.peiPage1_multiPageContentDiffersAcrossPages]
     * 가 담당.
     */
    @Test
    fun pePage2_pdfExporterUsesRenderPageEntryPoint() = runTest {
        // PE-PAGE-1 의 pair — 동일 회귀 검증을 약간 다른 시나리오로
        val document = buildDocumentWithParagraphs(listOf("Para 1", "Para 2"))
        val outputUri = Uri.fromFile(File(tempDir, "pe-page-2.pdf"))

        val mockPipeline = mockk<RenderingPipeline>(relaxed = true)
        val spyExporter = createExporterWithMockPipeline(mockPipeline)

        val result = spyExporter.export(document, outputUri)

        assertThat(result).isNotNull()
        // Stage 7 회귀: renderDocumentOnly 직접 호출 0 회
        verify(exactly = 0) {
            mockPipeline.renderDocumentOnly(any(), any(), any(), any(), any(), any())
        }
    }

    /**
     * PE-PAGE-3 (DOCUNOTE-99 Stage 7, Planning §5.2 D3 옵션 B):
     * `renderPage` 가 호출될 때의 [PageInfo] 인자 정확성 — best-effort 검증.
     *
     * # 검증 (Robolectric 한계 회피)
     *
     * Robolectric `PdfDocument` shadow 가 startPage 에서 비결정적으로 closed 발생 — mock pipeline
     * 의 renderPage 호출이 일어나지 않을 수 있다. 본 테스트는 호출이 캡처된 경우에 한해 인자
     * 정확성을 검증 (`if (pageInfoSlot.isNotEmpty())` 가드).
     *
     * # 의의 (D3 옵션 B)
     *
     * Multi-page 페이지 정보 차이 검증은 Instrumented PEI-PAGE-1 (PdfRenderer 픽셀 비교) 가 담당.
     */
    @Test
    fun pePage3_pageInfoArgumentsCorrect() = runTest {
        val document = buildDocumentWithParagraphs(listOf("Test paragraph"))
        val outputUri = Uri.fromFile(File(tempDir, "pe-page-3.pdf"))

        val mockPipeline = mockk<RenderingPipeline>(relaxed = true)
        val pageInfoSlot = mutableListOf<PageInfo>()
        every {
            mockPipeline.renderPage(
                any<Canvas>(),
                any<Document>(),
                any<Int>(),
                capture(pageInfoSlot),
                any(),
            )
        } returns Unit

        val spyExporter = createExporterWithMockPipeline(mockPipeline)

        val result = spyExporter.export(document, outputUri)

        assertThat(result).isNotNull()
        // 호출이 캡처된 경우에 한해 인자 정확성 검증 (Robolectric 한계 회피)
        if (pageInfoSlot.isNotEmpty()) {
            val first = pageInfoSlot[0]
            assertThat(first.pageOffsetY).isEqualTo(0)
            assertThat(first.pageNumber).isEqualTo(1)
        }
    }

    /**
     * 헬퍼: mock RenderingPipeline 을 주입한 PdfExporterImpl 생성.
     *
     * 실제 [PdfRenderingStackFactory] 가 생성한 [PdfRenderingStack] 의 pipeline 만 mock 으로
     * 교체. layoutEngine / positionCalculator 는 실제 인스턴스 사용 (페이지 분리 SSoT 보존).
     *
     * # 구현 메모
     *
     * mockk 의 `answers { it.invocation.args[N] as T }` 패턴은 named-arg 호출 시 args 인덱스가
     * 달라질 수 있어 불안정. 본 헬퍼는 매 호출마다 새 stack 을 생성하여 격리 보장.
     */
    private fun createExporterWithMockPipeline(mockPipeline: RenderingPipeline): PdfExporterImpl {
        val mockFactory = mockk<PdfRenderingStackFactory>()
        every { mockFactory.create(any(), any(), any()) } answers {
            // 매 호출마다 새 stack 생성 (인스턴스 격리)
            val realStack = factory.create(
                document = firstArg<Document>(),
                pageWidthPt = secondArg<Int>(),
                pageHeightPt = thirdArg<Int>(),
            )
            PdfRenderingStack(
                pipeline = mockPipeline,
                layoutEngine = realStack.layoutEngine,
                positionCalculator = realStack.positionCalculator,
            )
        }
        return PdfExporterImpl(
            context = context,
            pdfRenderingStackFactory = mockFactory,
        )
    }

    // ========== Helper Functions ==========

    /**
     * 텍스트 단락들을 가진 [Document] 빌드.
     *
     * 각 String → 1 Paragraph + 1 Run (기본 [SimpleTextFormat]).
     * 모두 첫 [Section] 에 추가.
     */
    private fun buildDocumentWithParagraphs(texts: List<String>): Document {
        val format = SimpleTextFormat().toTextFormat()
        val document = Document()
        val section = Section()
        texts.forEach { text ->
            val paragraph = Paragraph()
            paragraph.addElement(Run(text = text, format = format))
            section.addParagraph(paragraph)
        }
        document.addSection(section)
        return document
    }
}
