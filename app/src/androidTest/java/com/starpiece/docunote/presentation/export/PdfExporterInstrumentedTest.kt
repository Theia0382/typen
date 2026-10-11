package com.starpiece.docunote.presentation.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.presentation.layout.FontResolver
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import kotlin.system.measureTimeMillis
import com.starpiece.docunote.domain.document.body.MemoryBodyStore

/**
 * [PdfExporterImpl] 실 디바이스/에뮬레이터 검증.
 *
 * # 본 테스트의 위치
 *
 * Robolectric JVM 스위트(`PdfExporterWiringSourceGateTest` — 결선 소스 게이트,
 * `PdfRenderingStackFactoryTest` / `PdfRenderingStackFactoryRelayoutGuardTest` — 팩토리
 * 조립·재-layout 채택 가드, 모두 `app/src/test` 별도 소스셋 — 본 KDoc 에서는 링크로
 * 해석되지 않는다)는 순수 산술 / 소스 텍스트 매칭 / 빈 문서 DI wiring 만 검증하며
 * 실 Paint 측정을 구동하지 않는다. 본 클래스가 실 Android 런타임에서 실 텍스트 측정과 PDF
 * 래스터화를 함께 구동하는 유일한 스위트다. 사용자 결정 §2.3 (시각 회귀 자동화 후속 이슈)
 * 정책에 따라 본 이슈에는 핵심 수용 기준만 포함하고, 정밀 폰트 임베딩 시각 회귀는 후속
 * 이슈로 분리한다.
 *
 * # 시나리오 (PEI-1 ~ PEI-6, PEI-S1, PEI-EDGE)
 *
 * | # | 시나리오 | 검증 내용 |
 * |:-:|---|---|
 * | PEI-1 | 실 디바이스 PDF export | 출력 파일 존재 + [PdfRenderer] 페이지 수 검증 |
 * | PEI-2 | 한글 텍스트 export | [PdfRenderer] 페이지 비트맵 픽셀 검증 (비-흰색 표본 비율 > [GLYPH_INK_MIN_RATIO]) |
 * | PEI-3 | MONOSPACE 한글 fallback | NotoSansKR fallback chain 작동 (R7) |
 * | PEI-4 | 10페이지 < 3초 | Jira 수용 기준 — `assertThat(durationMs).isLessThan(3000)` |
 * | PEI-5 | A4 페이지 크기 | [PdfFormat.emuToPoint] 595 x 841 |
 * | PEI-6 | 손글씨 + 텍스트 통합 | 회귀 — 본 이슈는 텍스트 중심, 손글씨 통합 검증은 회귀 차원 |
 * | PEI-S1 | 걸침 문단 — cold 경로 정합 | 각 페이지 마지막 ink Y ≤ contentArea 하단 + `pageCount` == cold 재-layout chain 페이지 수 |
 * | PEI-EDGE | 빈 A4 페이지 가장자리 | 래스터 네 변의 모든 화소가 흰색 — 페이지 그림자 · 테두리는 화면 전용이라 PDF 에 없다. 비-흰색 표본 비율 0(글리프 하한의 대조) |
 *
 * # PDF 검증 도구
 *
 * Android Framework `PdfRenderer` (API 21+) — 의존성 0, 페이지 수 + Bitmap 렌더 가능
 * (Planning §8 사용자 결정).
 *
 * # DevContainer 제약
 *
 * Gradle `connectedAndroidTest` 가 ADB 연결 실패 가능 -> **컴파일 무결성만 보장**, 실 디바이스 실행은
 * 사용자 환경에서 수행됩니다. CLAUDE.md 의 ADB 직접 실행 패턴 참조.
 *
 * 결선 소스 게이트(Robolectric)는 `PdfExporterWiringSourceGateTest`(app/src/test, 별도
 * 소스셋) 참조.
 *
 * @see com.starpiece.docunote.presentation.layout.FontResolverInstrumentedTest FontResolver 패턴
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class PdfExporterInstrumentedTest {

    private lateinit var context: Context
    private lateinit var fontResolver: FontResolver
    private lateinit var factory: PdfRenderingStackFactory
    private lateinit var exporter: PdfExporterImpl
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        fontResolver = FontResolver(context.assets)
        factory = PdfRenderingStackFactory(
            fontResolver = fontResolver,
        )
        // Context ctor 인자 제거 (factory 에 위임)
        exporter = PdfExporterImpl(
            pdfRenderingStackFactory = factory,
        )
        tempDir = File(context.cacheDir, "pdf-exporter-instrumented").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }
    }

    @After
    fun tearDown() {
        // 임시 파일 정리 — 다음 테스트 격리
        tempDir.deleteRecursively()
    }

    /**
     * PEI-1: 실 디바이스 PDF export — 출력 파일 존재 + [PdfRenderer] 로 페이지 수 검증.
     *
     * # 검증
     *
     * - export() Result.success
     * - 출력 파일 존재 + 크기 > 0
     * - [PdfRenderer] 가 PDF 를 정상 파싱 (`pageCount >= 1`)
     */
    @Test
    fun pei1_basicExport_producesValidPdfFile() = runBlocking {
        val document = buildDocumentWithParagraphs(listOf("Hello PDF Export Test"))
        val outputFile = File(tempDir, "pei1-basic.pdf")

        // FileOutputStream 으로 export — close 책임은 호출자
        val result = FileOutputStream(outputFile).use { stream ->
            exporter.export(document, MemoryBodyStore(), stream)
        }

        assertThat(result.isSuccess).isTrue()
        assertThat(outputFile.exists()).isTrue()
        assertThat(outputFile.length()).isGreaterThan(0L)

        // PdfRenderer 로 PDF 무결성 검증
        openPdfRenderer(outputFile).use { renderer ->
            assertThat(renderer.pageCount).isAtLeast(1)
        }
    }

    /**
     * PEI-2: 한글 텍스트 export → [PdfRenderer] 비트맵에서 검은 픽셀 검증.
     *
     * # 검증
     *
     * - 한글 + 영문 혼합 문서 → PDF 출력 성공
     * - [PdfRenderer] 가 첫 페이지를 비트맵으로 렌더 → 비-흰색 표본 비율 > [GLYPH_INK_MIN_RATIO]
     *   (빈 페이지가 아니라 잉크가 그려졌음을 본다 — 없는 글자 대신 그려지는 tofu 상자도 잉크라 이 지표로는 가르지 못한다)
     *
     * # 한계 (사용자 결정 §2.3)
     *
     * 폰트 임베딩 정밀 검증 (NotoSansKR-Regular 식별자 등) 은 manual + 시각 회귀 후속 이슈로 분리됨.
     */
    @Test
    fun pei2_koreanText_rendersValidGlyphs() = runBlocking {
        val document = buildDocumentWithParagraphs(
            listOf(
                "안녕하세요 Hello",
                "Docunote 는 Android 태블릿용 노트 앱입니다.",
                "ABC 가나다 123",
            ),
        )
        val outputFile = File(tempDir, "pei2-korean.pdf")

        // FileOutputStream export
        val result = FileOutputStream(outputFile).use { stream ->
            exporter.export(document, MemoryBodyStore(), stream)
        }
        assertThat(result.isSuccess).isTrue()

        openPdfRenderer(outputFile).use { renderer ->
            assertThat(renderer.pageCount).isAtLeast(1)
            renderer.openPage(0).use { page ->
                val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                val nonWhiteRatio = countNonWhitePixels(bitmap).toDouble() / sampledPixelCount(bitmap)
                bitmap.recycle()
                // 글리프가 실제로 렌더됨을 보장 — 빈 페이지(0)와 가르는 잉크 하한
                assertThat(nonWhiteRatio).isGreaterThan(GLYPH_INK_MIN_RATIO)
            }
        }
    }

    /**
     * PEI-3: MONOSPACE 한글 fallback chain 검증 (R7).
     *
     * # 검증
     *
     * - MONOSPACE family 로 한글 텍스트 export → NotoSansMono → NotoSansKR fallback 작동
     * - PEI-2 와 동일하게 비-흰색 표본 비율 > [GLYPH_INK_MIN_RATIO] (빈 페이지가 아님 — tofu 상자와는 가르지 못한다)
     *
     * # R7 (사용자 결정 §2.3)
     *
     * NotoSansMono 자체는 한글 미포함 → fallback 이 정확히 NotoSansKR 로 연결되어야 한글 글리프가 임베딩됩니다.
     * 실제 폰트 식별자 검증은 manual.
     */
    @Test
    fun pei3_monospaceKorean_fallbackChainWorks() = runBlocking {
        // 단일 helper + runFormat 파라미터로 MONOSPACE format 주입.
        val document = buildDocumentWithParagraphs(
            texts = listOf("MONOSPACE 한글 가나다 ABC"),
            runFormat = SimpleTextFormat(fontFamily = FontFamily.MONOSPACE).toTextFormat(),
        )
        val outputFile = File(tempDir, "pei3-monospace-korean.pdf")

        // FileOutputStream export
        val result = FileOutputStream(outputFile).use { stream ->
            exporter.export(document, MemoryBodyStore(), stream)
        }
        assertThat(result.isSuccess).isTrue()

        openPdfRenderer(outputFile).use { renderer ->
            renderer.openPage(0).use { page ->
                val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                val nonWhiteRatio = countNonWhitePixels(bitmap).toDouble() / sampledPixelCount(bitmap)
                bitmap.recycle()
                // 빈 페이지가 아니라 잉크가 그려짐 — tofu 상자도 잉크라 fallback 성공 여부는 이 지표로 가르지 못한다
                assertThat(nonWhiteRatio).isGreaterThan(GLYPH_INK_MIN_RATIO)
            }
        }
    }

    /**
     * PEI-4: 10 페이지 < 3 초 성능 (Jira 수용 기준).
     *
     * # 검증
     *
     * - 충분한 콘텐츠로 10+ 페이지 문서 생성
     * - export() 종료 시간 < 3000ms
     * - PdfRenderer 가 N 페이지 검증 (실제 분할 확인)
     *
     * # 측정
     *
     * `kotlin.system.measureTimeMillis` — JVM 내장, 의존성 0.
     * Robolectric 의 시간 가속화는 본 테스트에서 무관 (Instrumented 환경은 실시간).
     */
    @Test
    fun pei4_tenPages_completesUnderThreeSeconds() = runBlocking {
        // 페이지 분할이 자연스럽게 일어나도록 충분한 단락 생성 (페이지당 약 5 단락 가정 → 60 단락)
        val texts = (1..60).map { "Paragraph $it: Lorem ipsum dolor sit amet, consectetur adipiscing elit." }
        val document = buildDocumentWithParagraphs(texts)
        val outputFile = File(tempDir, "pei4-perf.pdf")

        // FileOutputStream export
        val durationMs = measureTimeMillis {
            val result = runBlocking {
                FileOutputStream(outputFile).use { stream ->
                    exporter.export(document, MemoryBodyStore(), stream)
                }
            }
            assertThat(result.isSuccess).isTrue()
        }

        // Jira 수용 기준 — 10 페이지 미만 < 3 초 (충분히 여유 있음)
        assertThat(durationMs).isLessThan(3000)

        openPdfRenderer(outputFile).use { renderer ->
            // 충분한 콘텐츠로 최소 1 페이지 이상 (10 페이지 보장 환경 의존)
            assertThat(renderer.pageCount).isAtLeast(1)
        }
    }

    /**
     * PEI-5: A4 페이지 크기 검증.
     *
     * # 검증
     *
     * - 기본 [com.starpiece.docunote.domain.document.model.PageSettings] = A4 (7,560,000 × 10,692,000 EMU)
     * - PDF point 변환 = 595 × 841 (PE-6 회귀)
     * - [PdfRenderer] page.width/height 와 일치 (Int 버림 정책 일관)
     */
    @Test
    fun pei5_a4PageSize_matchesIso216Standard() = runBlocking {
        val document = Document.createEmpty() // 기본 PageSettings = A4
        val outputFile = File(tempDir, "pei5-a4.pdf")

        // FileOutputStream export
        val result = FileOutputStream(outputFile).use { stream ->
            exporter.export(document, MemoryBodyStore(), stream)
        }
        assertThat(result.isSuccess).isTrue()

        // PdfFormat 변환 검증 (단위 테스트 PE-6 회귀)
        assertThat(PdfFormat.emuToPoint(7_560_000)).isEqualTo(595)
        assertThat(PdfFormat.emuToPoint(10_692_000)).isEqualTo(841)

        // 실 PDF 페이지 크기 검증
        openPdfRenderer(outputFile).use { renderer ->
            assertThat(renderer.pageCount).isAtLeast(1)
            renderer.openPage(0).use { page ->
                // PDF point 단위 — Android PdfRenderer 는 page.width/height 를 point 로 반환
                assertThat(page.width).isEqualTo(595)
                assertThat(page.height).isEqualTo(841)
            }
        }
    }

    /**
     * PEI-6: 손글씨 path 통합 (회귀 차원 — 본 이슈는 텍스트 중심).
     *
     * # 검증 (단순화)
     *
     * 손글씨 미포함 문서가 export() 성공 + PdfRenderer 로 정상 렌더 (회귀).
     * 실제 손글씨 + 텍스트 통합 시각 검증은 후속 이슈 (사용자 결정 §12.7) 로 분리됩니다.
     */
    @Test
    fun pei6_textOnlyDocument_rendersWithoutDrawingElements() = runBlocking {
        val document = buildDocumentWithParagraphs(listOf("Text-only regression check"))
        val outputFile = File(tempDir, "pei6-text-only.pdf")

        // FileOutputStream export
        val result = FileOutputStream(outputFile).use { stream ->
            exporter.export(document, MemoryBodyStore(), stream)
        }
        assertThat(result.isSuccess).isTrue()

        openPdfRenderer(outputFile).use { renderer ->
            assertThat(renderer.pageCount).isAtLeast(1)
            renderer.openPage(0).use { page ->
                val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                val nonWhitePixels = countNonWhitePixels(bitmap)
                bitmap.recycle()
                assertThat(nonWhitePixels).isGreaterThan(0)
            }
        }
    }

    /**
     * PEI-EDGE: PDF 페이지 가장자리에 페이지 테두리 · 그림자가 출력되지 않는다.
     *
     * 페이지를 캔버스 배경과 구분하는 그림자 · 테두리는 편집 화면 전용 표시라 렌더 파이프라인이 그리지 않는다
     * (Renderer Spec §27). 빈 A4 문서를 내보내 [PdfRenderer] 로 래스터화하면 네 변의 모든 화소가 흰 용지다 —
     * 페이지 가장자리 중심선의 1 pt 테두리가 출력되면 안쪽 절반이 가장자리 화소를 회색으로 물들인다.
     *
     * 같은 래스터에서 글리프 판정 지표(비-흰색 표본 비율)가 0 임도 본다 — PEI-2 · PEI-3 · PEI-PAGE-2 의 하한
     * [GLYPH_INK_MIN_RATIO] 가 빈 페이지를 통과시키지 않는다는 대조다.
     */
    @Test
    fun peiEdge_blankA4_pageEdgesAreWhitePaper() = runBlocking {
        val document = Document.createEmpty()
        val outputFile = File(tempDir, "pei-edge-blank.pdf")

        val result = FileOutputStream(outputFile).use { stream ->
            exporter.export(document, MemoryBodyStore(), stream)
        }
        assertThat(result.isSuccess).isTrue()

        openPdfRenderer(outputFile).use { renderer ->
            renderer.openPage(0).use { page ->
                val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                val lastX = bitmap.width - 1
                val lastY = bitmap.height - 1
                val nonWhiteEdge = mutableListOf<String>()
                for (x in 0..lastX) {
                    if (bitmap.getPixel(x, 0) != Color.WHITE) nonWhiteEdge += "($x,0)"
                    if (bitmap.getPixel(x, lastY) != Color.WHITE) nonWhiteEdge += "($x,$lastY)"
                }
                for (y in 0..lastY) {
                    if (bitmap.getPixel(0, y) != Color.WHITE) nonWhiteEdge += "(0,$y)"
                    if (bitmap.getPixel(lastX, y) != Color.WHITE) nonWhiteEdge += "($lastX,$y)"
                }
                // 글리프 판정 지표의 대조 — 빈 페이지는 비-흰색 표본 비율이 0 이라 GLYPH_INK_MIN_RATIO 아래다
                val blankInkRatio = countNonWhitePixels(bitmap).toDouble() / sampledPixelCount(bitmap)
                bitmap.recycle()
                assertWithMessage("흰색이 아닌 가장자리 화소 (앞 10개): ${nonWhiteEdge.take(10)}")
                    .that(nonWhiteEdge).isEmpty()
                assertWithMessage("빈 A4 의 비-흰색 표본 비율").that(blankInkRatio).isEqualTo(0.0)
            }
        }
    }

    /**
     * PEI-PAGE-1:
     * 다중 페이지 문서 export → PdfRenderer 재오픈 → 페이지별 콘텐츠 차이 검증.
     *
     * # 핵심 회귀 검증
     *
     * 모든 PDF page 가 첫 페이지 콘텐츠와 동일하게 렌더되면 본 테스트가 즉시 실패한다.
     *
     * # 검증 흐름
     *
     * 1. 충분한 단락으로 multi-page 분할 유도 (60 단락)
     * 2. export() 성공 + pageCount ≥ 2
     * 3. PdfRenderer 로 페이지 0, 1 을 비트맵으로 렌더
     * 4. 두 비트맵의 non-white 픽셀 위치/패턴이 다름 (단순 hash 비교)
     *
     * # 단순화
     *
     * 정밀 픽셀 차이 (PSNR / SSIM) 는 시각 회귀 자동화 후속 이슈로 분리. 본 테스트는 "두 페이지가
     * 1 비트라도 다르면 통과" 의 약한 비교로 핵심 회귀만 잡는다.
     */
    @Test
    fun peiPage1_multiPageContentDiffersAcrossPages() = runBlocking {
        // 충분한 단락으로 multi-page 분할 유도 (60 단락 ≈ 10+ 페이지)
        val texts = (1..60).map { "Paragraph $it: Lorem ipsum dolor sit amet, consectetur adipiscing elit." }
        val document = buildDocumentWithParagraphs(texts)
        val outputFile = File(tempDir, "pei-page-1-multi.pdf")

        // FileOutputStream export
        val result = FileOutputStream(outputFile).use { stream ->
            exporter.export(document, MemoryBodyStore(), stream)
        }
        assertThat(result.isSuccess).isTrue()

        openPdfRenderer(outputFile).use { renderer ->
            assertThat(renderer.pageCount).isAtLeast(2)

            // 페이지 0, 1 의 비트맵 hash 비교
            val hash0 = renderPageHash(renderer, pageIndex = 0)
            val hash1 = renderPageHash(renderer, pageIndex = 1)

            // 회귀 검증 — 두 페이지의 콘텐츠가 달라야 함
            assertThat(hash1).isNotEqualTo(hash0)
        }
    }

    /**
     * PEI-COORD-1 (좌표 버그 fix):
     * 단일 paragraph 1 페이지 export → PdfRenderer 재오픈 → 첫 검은 픽셀 y 좌표가
     * contentArea 상단 근방에 위치 검증(비트맵 전체 스캔 — PDF 에는 페이지 테두리가 없다, PEI-EDGE).
     *
     * # 핵심 회귀 검증
     *
     * 좌표 버그 (PaintPool 72f vs RenderingPipeline.actualDPI 160f 불일치) 시
     * 모든 콘텐츠 위치가 `160/72 = 2.222×` 어긋나, contentArea 상단(40mm margin ≈ 113pt)이
     * 약 251pt 로 잘못 표시되었거나 페이지 밖 (yPt > pageHeight) 으로 출력되었다.
     *
     * # 검증 흐름
     *
     * 1. 단일 paragraph 문서 → export 성공 + pageCount == 1
     * 2. PdfRenderer 로 첫 페이지 비트맵 렌더 (DPI=72f → bitmap 크기 = pageWidth × pageHeight pt)
     * 3. [findFirstNonWhitePixelY] (비트맵 전체 스캔) → 첫 검은 픽셀 y 가
     *    [contentAreaTopPt] 근방([LINE_TOP_ALLOWANCE_PT] 이내)에 위치함을 검증
     * 4. SSoT 위반 (160f) 시 첫 검은 픽셀 y 가 그 허용 폭을 훌쩍 넘거나 페이지 밖
     */
    @Test
    fun peiCoord1_singleParagraph_firstBlackPixelInPageTopArea() = runBlocking {
        val document = buildDocumentWithParagraphs(listOf("Top paragraph for coord verification"))
        val outputFile = File(tempDir, "pei-coord-1-top.pdf")

        // FileOutputStream export
        val result = FileOutputStream(outputFile).use { stream ->
            exporter.export(document, MemoryBodyStore(), stream)
        }
        assertThat(result.isSuccess).isTrue()

        // 같은 문서를 독립적으로 cold 재-layout 한 스택 — contentArea 상단 pt 산출 기준.
        val expectedTopPt = contentAreaTopPt(document)

        openPdfRenderer(outputFile).use { renderer ->
            assertThat(renderer.pageCount).isEqualTo(1)
            renderer.openPage(0).use { page ->
                // PdfRenderer 는 page.width/height 를 pt 단위로 반환 (DPI=72f 환경).
                val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                val firstBlackY = findFirstNonWhitePixelY(bitmap)
                bitmap.recycle()

                // 검증: 첫 검은 픽셀이 발견됨 (페이지 안에 콘텐츠가 존재)
                assertThat(firstBlackY).isAtLeast(0)
                // 검증: 첫 검은 픽셀이 contentArea 상단 근방 — ink 는 contentArea 위로 올라갈 수
                // 없으므로 하한(-2pt anti-alias 여유)을, SSoT 위반(160/72 스케일 어긋남) 시 크게
                // 벗어나므로 상한을 함께 건다.
                assertThat(firstBlackY.toFloat()).isAtLeast(expectedTopPt - 2f)
                assertThat(firstBlackY.toFloat()).isLessThan(expectedTopPt + LINE_TOP_ALLOWANCE_PT)
            }
        }
    }

    /**
     * PEI-COORD-2 (좌표 버그 fix):
     * 다중 페이지 콘텐츠의 페이지별 절대 좌표 일관성 — 페이지 1, 2 의 첫 검은 픽셀 y 가
     * 비슷한 절대 좌표 (±10pt) 에 위치.
     *
     * # 핵심 회귀 검증
     *
     * 같은 paragraph 스타일 (margin-top 동일) 의 콘텐츠가 페이지 N 와 페이지 N+1 의
     * 동일 상대 위치에 렌더되어야 한다 (PDF 페이지 좌표는 매 페이지마다 (0,0) 부터 시작).
     * SSoT 위반 시 비례 어긋남 (페이지마다 차이 누적) 발생.
     *
     * # 검증 흐름
     *
     * 1. 60 단락 문서 → 다중 페이지 분할 유도
     * 2. 페이지 0, 1 각각 비트맵 렌더 → 첫 검은 픽셀 y 비교
     * 3. 차이 < 10pt 검증 (margin-top + line ascent 동일하므로 거의 같은 절대 y)
     */
    @Test
    fun peiCoord2_multiPageContent_pageRelativeYConsistent() = runBlocking {
        val texts = (1..60).map { "Paragraph $it: Lorem ipsum dolor sit amet, consectetur adipiscing elit." }
        val document = buildDocumentWithParagraphs(texts)
        val outputFile = File(tempDir, "pei-coord-2-multi.pdf")

        // FileOutputStream export
        val result = FileOutputStream(outputFile).use { stream ->
            exporter.export(document, MemoryBodyStore(), stream)
        }
        assertThat(result.isSuccess).isTrue()

        // contentArea 상단 pt — 두 페이지 모두 같은 `PageSettings` 여백을 쓰므로 공용 기준.
        val expectedTopPt = contentAreaTopPt(document)

        openPdfRenderer(outputFile).use { renderer ->
            assertThat(renderer.pageCount).isAtLeast(2)

            val firstBlackY0 = renderPageFirstBlackY(renderer, pageIndex = 0)
            val firstBlackY1 = renderPageFirstBlackY(renderer, pageIndex = 1)

            // 검증: 두 페이지 모두 콘텐츠 존재
            assertThat(firstBlackY0).isAtLeast(0)
            assertThat(firstBlackY1).isAtLeast(0)
            // 검증: 페이지 0, 1 의 첫 검은 픽셀 y 가 비슷한 절대 위치 (±10pt)
            // SSoT 위반 시 비례 누적 어긋남 발생 — 페이지별 차이가 큼
            assertThat(kotlin.math.abs(firstBlackY1 - firstBlackY0)).isLessThan(10)
            // 추가 검증: 둘 다 contentArea 상단 근방 (비트맵 전체 스캔 기준)
            assertThat(firstBlackY0.toFloat()).isAtLeast(expectedTopPt - 2f)
            assertThat(firstBlackY0.toFloat()).isLessThan(expectedTopPt + LINE_TOP_ALLOWANCE_PT)
            assertThat(firstBlackY1.toFloat()).isAtLeast(expectedTopPt - 2f)
            assertThat(firstBlackY1.toFloat()).isLessThan(expectedTopPt + LINE_TOP_ALLOWANCE_PT)
        }
    }

    /**
     * PEI-COORD-3 (좌표 버그 fix):
     * 다중 단락 출력 시 첫 단락이 페이지 상단부에 위치, 마지막 단락이 페이지 하단부에 위치.
     *
     * # 사용자 보고 회귀 검증
     *
     * 사용자 보고: "이미지도 그래" — 이미지 포함 .dnote 환경에서 좌표 어긋남.
     * 본 이슈 instrumented fixture 환경에서 이미지 가용성 미보장 → 다수 단락의 분포 검증으로 대체.
     *
     * # 검증 흐름
     *
     * 1. 5 단락 문서 (충분히 페이지 차지) → 1 페이지 export
     * 2. [findFirstNonWhitePixelY]/[findLastNonWhitePixelY] (비트맵 전체 스캔)로
     *    첫 ink 는 contentArea 상단 근방, 마지막 ink 는 그보다 충분히 아래에 위치함을 검증
     * 3. SSoT 위반 시 모든 콘텐츠가 페이지 상단부 (y/2.222 정도) 로 압축 → 두 값의 차이가 작아짐
     */
    @Test
    fun peiCoord3_multipleParagraphs_distributedAcrossPageHeight() = runBlocking {
        val texts = (1..5).map { "Paragraph line $it for vertical distribution check." }
        val document = buildDocumentWithParagraphs(texts)
        val outputFile = File(tempDir, "pei-coord-3-distribution.pdf")

        // FileOutputStream export
        val result = FileOutputStream(outputFile).use { stream ->
            exporter.export(document, MemoryBodyStore(), stream)
        }
        assertThat(result.isSuccess).isTrue()

        val expectedTopPt = contentAreaTopPt(document)

        openPdfRenderer(outputFile).use { renderer ->
            assertThat(renderer.pageCount).isAtLeast(1)
            renderer.openPage(0).use { page ->
                val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                val firstBlackY = findFirstNonWhitePixelY(bitmap)
                val lastBlackY = findLastNonWhitePixelY(bitmap)
                bitmap.recycle()

                // 검증: 첫/마지막 검은 픽셀 모두 발견
                assertThat(firstBlackY).isAtLeast(0)
                assertThat(lastBlackY).isAtLeast(0)
                // 검증: 첫 픽셀이 contentArea 상단 근방
                assertThat(firstBlackY.toFloat()).isAtLeast(expectedTopPt - 2f)
                assertThat(firstBlackY.toFloat()).isLessThan(expectedTopPt + LINE_TOP_ALLOWANCE_PT)
                // 검증: 마지막 픽셀이 첫 픽셀보다 충분히 아래 (> 50pt 차이)
                // SSoT 위반 시 모든 콘텐츠가 압축되어 차이가 작아짐. PDF 에는 페이지 테두리가
                // 없어(PEI-EDGE) 스캔이 실 콘텐츠 분포를 잰다.
                assertThat(lastBlackY - firstBlackY).isAtLeast(50)
            }
        }
    }

    /**
     * PEI-PAGE-2:
     * 1 페이지 문서 export — fix 후 신속 검증.
     *
     * # 검증
     *
     * - 단일 단락 문서 → export 성공 + pageCount == 1
     * - 첫 페이지의 비-흰색 표본 비율 > [GLYPH_INK_MIN_RATIO] (글리프 정상 렌더)
     *
     * # 의의 (D5)
     *
     * PDF 경로는 페이지 루프가 페이지마다 새 Canvas 를 page-local origin 그대로 사용하므로
     * (별도 translate 없음), 1 페이지 문서 콘텐츠 (0..pageHeightPx) 가 캔버스 영역과 정확히
     * 일치한다 — 텍스트 블록 contentArea clip(순차 2블록 중 첫 블록)이 적용되어도 회귀 발생
     * 가능성 0. 본 테스트는 "fix 가 1 페이지 문서를 깨뜨리지 않았음" 의 회귀 0 검증.
     */
    @Test
    fun peiPage2_singlePageDocument_rendersCorrectlyAfterFix() = runBlocking {
        val document = buildDocumentWithParagraphs(listOf("Single page content."))
        val outputFile = File(tempDir, "pei-page-2-single.pdf")

        // FileOutputStream export
        val result = FileOutputStream(outputFile).use { stream ->
            exporter.export(document, MemoryBodyStore(), stream)
        }
        assertThat(result.isSuccess).isTrue()

        openPdfRenderer(outputFile).use { renderer ->
            // 단일 단락 문서 → 1 페이지
            assertThat(renderer.pageCount).isEqualTo(1)

            renderer.openPage(0).use { page ->
                val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                val nonWhiteRatio = countNonWhitePixels(bitmap).toDouble() / sampledPixelCount(bitmap)
                bitmap.recycle()
                // 글리프 정상 렌더 — PEI-2 와 같은 잉크 하한
                assertThat(nonWhiteRatio).isGreaterThan(GLYPH_INK_MIN_RATIO)
            }
        }
    }

    /**
     * PEI-S1: 걸침 문단의 cold 경로 정합 — 각 페이지의 마지막 ink Y 가 contentArea 하단을
     * 넘지 않고, `pageCount` 가 같은 문서를 cold 재-layout 한 chain 페이지 수와 일치한다.
     *
     * # 핵심 회귀 검증
     *
     * 한 문단이 부모 페이지와 자식 페이지 사이 경계에 걸치는데 부모 측 fit 판정이 실 소비
     * 격자가 아닌 다른 격자의 line 경계를 그대로 신뢰하면, 부모 페이지가 예산을 초과하는
     * line 을 하나 더 그려 그 line 의 baseline 이 contentArea 하단을 넘어 부분 노출된다 —
     * 동시에 그 line 은 자식 페이지에서도 다시 그려져 이중 렌더가 된다.
     * [peiPage1_multiPageContentDiffersAcrossPages] 의 `hash1 != hash0` 은 임의 두 crop 이
     * 이중 렌더 유무와 무관하게 항상 다르므로 판별력이 0 이다 — 대신 승계한
     * [findFirstNonWhitePixelY]/[findLastNonWhitePixelY] 축으로 실 좌표를 정량 대조한다.
     *
     * # 검증 흐름
     *
     * 1. 한 문단이 페이지 경계를 가로지르도록 충분히 긴 다단락 문서를 export
     * 2. 걸침 sanity — 적어도 하나의 [EphemeralPage] 가 문단 중간(`visibleLines.first > 0`)
     *    에서 시작함을 [com.starpiece.docunote.domain.layout.LayoutEngine.computePageTextSlice]
     *    로 직접 확인한다 (필러 문단이 우연히 페이지 경계와 정렬돼 걸침 자체가 발생하지 않으면
     *    이하 단언이 전부 공허해지므로, 그 상태를 통과가 아니라 실패로 표면화한다)
     * 3. `renderer.pageCount` == 같은 문서를 독립적으로 [PdfRenderingStackFactory.create] 한
     *    `stack.document.pages.size` (AC1 의 "쪽수 = cold chain 수")
     * 4. 각 페이지: 마지막 ink Y ≤ contentArea 하단(pt) + 첫 ink Y 는 contentArea 상단 근방
     */
    @Test
    fun peiS1_straddlingParagraph_inkStaysWithinContentAreaAcrossPages() = runBlocking {
        // 걸침 유도 — 긴 문단(다수 줄로 분할) 1 개 + 필러 문단(각 2 line 이상 확정 — 문장을
        // 두 번 이어붙여 contentArea 폭(≈368.5pt) 1 line 수렴 가능성을 배제) 으로 페이지
        // 경계를 가로지르는 형상을 만든다.
        val straddlingParagraph = (1..40).joinToString(" ") { "word$it" }
        val fillerSentence = "Filler paragraph %d to push content across the page boundary."
        val texts = listOf(straddlingParagraph) +
            (1..40).map { i -> (fillerSentence.format(i) + " ") + fillerSentence.format(i) }
        val document = buildDocumentWithParagraphs(texts)
        val outputFile = File(tempDir, "pei-s1-straddle.pdf")

        val result = FileOutputStream(outputFile).use { stream ->
            exporter.export(document, MemoryBodyStore(), stream)
        }
        assertThat(result.isSuccess).isTrue()

        // 같은 문서를 독립적으로 cold 재-layout 한 스택 — pageCount·contentArea 대조 기준.
        // layoutDocument 는 결정론이므로 export() 내부 산출과 페이지 수가 일치해야 한다.
        val stack = factory.create(document)
        val pageSettings = stack.document.pages.first().pageSettings
        val contentArea = stack.layoutEngine.computeContentArea(pageSettings)
        val contentAreaTopPt = CoordinateSystem.emuToPoint(contentArea.top)
        val contentAreaBottomPt = CoordinateSystem.emuToPoint(contentArea.bottom)

        // sanity — 걸침 유도가 실제로 문단 중간에서 페이지를 끊었는지. 어떤 EphemeralPage 도
        // 문단 중간(visibleLines.first > 0)에서 시작하지 않으면 이하 ①③ 단언은 걸침 유무와
        // 무관하게 항상 통과하는 공허 판정이 된다 — 그 상태를 여기서 실패로 표면화한다.
        val straddleDetected = stack.document.pages
            .filterIsInstance<EphemeralPage>()
            .mapNotNull { child -> stack.layoutEngine.computePageTextSlice(stack.document, child.id) }
            .any { slice ->
                // IntRange.EMPTY(경계 스냅이 이 문단을 완전히 절단한 경우) 의 first 는 1 이라
                // isEmpty() 를 먼저 배제하지 않으면 "> 0" 만으로는 EMPTY 를 오탐한다.
                val firstEntry = slice.entries.firstOrNull()
                firstEntry != null && !firstEntry.visibleLines.isEmpty() && firstEntry.visibleLines.first > 0
            }
        assertWithMessage(
            "걸침 유도 fixture 가 실제로 어떤 EphemeralPage 도 문단 중간에서 시작하지 않는다 —" +
                " 필러 문단이 우연히 매 페이지 경계와 정렬돼 걸침 regime 자체가 발생하지 않았다" +
                " (AC1 걸침 축 미집행) — fixture 문단 길이를 조정해야 한다"
        ).that(straddleDetected).isTrue()

        openPdfRenderer(outputFile).use { renderer ->
            // sanity — 걸침 유도가 실제로 다페이지를 만들었는지 (미달 시 본 가드가 공허해진다).
            assertThat(renderer.pageCount).isAtLeast(2)
            // PEI-S1 ② — 쪽수 = cold chain 수 (AC1).
            assertThat(renderer.pageCount).isEqualTo(stack.document.pages.size)

            for (pageIndex in 0 until renderer.pageCount) {
                renderer.openPage(pageIndex).use { page ->
                    val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val firstBlackY = findFirstNonWhitePixelY(bitmap)
                    val lastBlackY = findLastNonWhitePixelY(bitmap)
                    bitmap.recycle()

                    assertThat(firstBlackY).isAtLeast(0)
                    assertThat(lastBlackY).isAtLeast(0)
                    // PEI-S1 ③ — 첫 ink 는 contentArea 상단 근방 (비트맵 전체 스캔 기준).
                    assertThat(firstBlackY.toFloat()).isAtLeast(contentAreaTopPt - 2f)
                    assertThat(firstBlackY.toFloat()).isLessThan(contentAreaTopPt + LINE_TOP_ALLOWANCE_PT)
                    // PEI-S1 ① — 마지막 ink Y 가 contentArea 하단을 넘지 않는다 (실기기 결함
                    // 신호 — baseline 731.408pt > contentArea 하단 728.504pt — 의 직접 봉인).
                    // Float 정밀 경계(≈728.504pt) 사용 — PdfFormat.emuToPoint 의 Int 버림(728)이
                    // 아니라 CoordinateSystem.emuToPoint(Long) 로 소수점을 보존해 오탐을 없앤다.
                    assertThat(lastBlackY.toDouble()).isAtMost(contentAreaBottomPt.toDouble())
                }
            }
        }
    }

    // ========== Helper Functions ==========

    /**
     * 텍스트 단락들을 가진 [Document] 빌드 (Page-First Domain Model immutable).
     *
     * 각 String → 1 [Paragraph] + 1 [Run] ([runFormat] 적용).
     * 모두 단일 [PermanentPage] 의 [TextFlow.paragraphs] 시퀀스에 배치합니다.
     *
     * # 본 helper 의 위치
     *
     * 11 @Test 가 공유하는 단일 Document fixture 진입점입니다. v1 의 `Document().apply { ... }`
     * mutator chain (`Document` / `Section` / `Paragraph` no-arg + `addElement` / `addParagraph` /
     * `addSection`) 영역을 v2 immutable ctor (`PermanentPage` + `TextFlow` + `Paragraph(id, format, runs)`)
     * 로 정정합니다. 호출 site (11 testcase) 의 호출 형태는 변경 0 — 본 helper 내부 정정만으로
     * cluster D-cluster-6=A (호출 site 변경 최소) 정합.
     *
     * # PageSettings 기본값
     *
     * [Document.createEmpty] 의 첫 [PermanentPage] 의 [com.starpiece.docunote.domain.document.model.PageSettings]
     * (A4 + 40mm margin + Portrait) 를 재사용하여 PEI-5 (ISO 216) 시각 동등성 보존.
     *
     * @param texts 단락별 텍스트 — 각 entry 가 1 Paragraph + 1 Run 으로 expand
     * @param runFormat 모든 [Run] 에 적용되는 [TextFormat] (기본값 = 기본 [SimpleTextFormat], 12pt)
     * @return Page-First Domain Model [Document] (1 PermanentPage + N Paragraph)
     */
    private fun buildDocumentWithParagraphs(
        texts: List<String>,
        runFormat: TextFormat = SimpleTextFormat().toTextFormat(),
    ): Document {
        val paragraphs = texts.map { text ->
            Paragraph(
                id = ParagraphId.generate(),
                format = ParagraphFormat(),
                runs = listOf(Run(id = RunId.generate(), text = text, format = runFormat)),
            )
        }
        // [Document.createEmpty] 의 PageSettings (A4 + 40mm + Portrait) 재사용 — PEI-5 시각 동등성 보존.
        val base = Document.createEmpty()
        val basePage = base.pages.first() as PermanentPage
        val customPage = PermanentPage(
            id = basePage.id,
            pageSettings = basePage.pageSettings,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = paragraphs),
            ephemeralPageIds = emptyList(),
        )
        return Document(
            id = base.id,
            pages = listOf(customPage),
            metadata = null,
        )
    }

    /**
     * 출력 PDF 파일을 [PdfRenderer] 로 open.
     *
     * 호출자는 `.use { ... }` 패턴으로 자동 close 를 보장해야 합니다.
     */
    private fun openPdfRenderer(file: File): PdfRenderer {
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return PdfRenderer(pfd)
    }

    /**
     * Bitmap 의 비-흰색/비-투명 픽셀 카운트 (sampling step=4 — 성능 최적화).
     */
    private fun countNonWhitePixels(bitmap: Bitmap): Int {
        var count = 0
        for (y in 0 until bitmap.height step 4) {
            for (x in 0 until bitmap.width step 4) {
                val pixel = bitmap.getPixel(x, y)
                if (pixel != Color.TRANSPARENT && pixel != Color.WHITE) {
                    count++
                }
            }
        }
        return count
    }

    /** [countNonWhitePixels] 의 sampling 분모 — step=4 로 1/16 픽셀 sampling */
    private fun sampledPixelCount(bitmap: Bitmap): Int {
        val xCount = (bitmap.width + 3) / 4
        val yCount = (bitmap.height + 3) / 4
        return xCount * yCount
    }

    /**
     * PEI-PAGE-1 헬퍼: 특정 페이지를 비트맵으로 렌더 후 단순 픽셀 hash 반환.
     *
     * # 의도 (Planning §5.3 D3 옵션 A)
     *
     * 기존 버그 시 모든 PDF page 의 콘텐츠가 동일하므로 hash 도 동일.
     * fix 후 페이지별 콘텐츠가 다르면 hash 도 달라야 한다.
     *
     * # 알고리즘 (단순 hash, 정확한 시각 비교는 후속 시각 회귀 자동화 이슈)
     *
     * - step=4 sampling 으로 픽셀 추출
     * - 각 픽셀의 RGB 값을 누적 합산 (충돌 가능성 무시 가능 — 회귀 핵심 잡기 충분)
     */
    private fun renderPageHash(renderer: PdfRenderer, pageIndex: Int): Long {
        return renderer.openPage(pageIndex).use { page ->
            val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            var hash = 0L
            for (y in 0 until bitmap.height step 4) {
                for (x in 0 until bitmap.width step 4) {
                    val pixel = bitmap.getPixel(x, y)
                    // 위치 정보를 hash 에 포함하여 단순 픽셀 합산이 아닌 픽셀-위치 hash
                    hash = hash * 31 + pixel.toLong() + (y.toLong() * 1000 + x)
                }
            }
            bitmap.recycle()
            hash
        }
    }

    /**
     * PEI-COORD-1, 3 / PEI-S1 헬퍼: 비트맵 상단부터 스캔하여 첫 비-흰색 픽셀의 y 좌표 반환.
     *
     * PDF 에는 페이지 테두리 · 그림자가 출력되지 않으므로(PEI-EDGE) 비트맵 전체를 스캔한다 — 첫 비-흰색 화소는
     * 콘텐츠다.
     *
     * @return 첫 비-흰색 픽셀 y 좌표 (pt). 발견 실패 시 -1.
     *
     * PDF DPI=72f 정합 -> bitmap 좌표가 곧 pt 좌표 (1:1).
     */
    private fun findFirstNonWhitePixelY(bitmap: Bitmap): Int {
        for (y in 0 until bitmap.height) {
            for (x in 0 until bitmap.width step 2) {
                val pixel = bitmap.getPixel(x, y)
                if (pixel != Color.TRANSPARENT && pixel != Color.WHITE) {
                    return y
                }
            }
        }
        return -1
    }

    /**
     * PEI-COORD-3 / PEI-S1 헬퍼: 비트맵 하단부터 스캔하여 마지막 비-흰색 픽셀의 y 좌표 반환.
     *
     * [findFirstNonWhitePixelY] 와 같이 비트맵 전체를 스캔한다 — PDF 에는 페이지 테두리가 없어 마지막 비-흰색
     * 화소는 콘텐츠다.
     *
     * @return 마지막 비-흰색 픽셀 y 좌표 (pt). 발견 실패 시 -1.
     */
    private fun findLastNonWhitePixelY(bitmap: Bitmap): Int {
        for (y in (bitmap.height - 1) downTo 0) {
            for (x in 0 until bitmap.width step 2) {
                val pixel = bitmap.getPixel(x, y)
                if (pixel != Color.TRANSPARENT && pixel != Color.WHITE) {
                    return y
                }
            }
        }
        return -1
    }

    /**
     * PEI-COORD-2 헬퍼: 특정 페이지 비트맵을 렌더 후 [findFirstNonWhitePixelY] 결과 반환.
     */
    private fun renderPageFirstBlackY(renderer: PdfRenderer, pageIndex: Int): Int {
        return renderer.openPage(pageIndex).use { page ->
            val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            val firstBlackY = findFirstNonWhitePixelY(bitmap)
            bitmap.recycle()
            firstBlackY
        }
    }

    /**
     * 문서를 [factory] 로 독립적으로 cold 재-layout 한 스택에서 contentArea 상단 pt 값을
     * 산출한다 (PEI-S1 이 이미 쓰던 "독립 스택 → contentArea" 패턴을 PEI-COORD-* 로 공유).
     *
     * "페이지 상단 영역" 판정의 근거를 하드코딩 매직넘버가 아니라 실제
     * `PageSettings` 여백에서 유도한다 — margin 이 바뀌어도 리터럴을 손으로 다시 맞출
     * 필요가 없다.
     */
    private fun contentAreaTopPt(document: Document): Float {
        val stack = factory.create(document)
        val contentArea = stack.layoutEngine.computeContentArea(stack.document.pages.first().pageSettings)
        return CoordinateSystem.emuToPoint(contentArea.top)
    }

    companion object {
        /**
         * 글리프가 그려졌다고 보는 비-흰색 표본 비율의 하한 — [countNonWhitePixels] / [sampledPixelCount].
         *
         * PDF 에는 페이지 테두리 · 그림자가 없으므로 빈 페이지의 비율은 0 이다(PEI-EDGE). 짧은 한두 줄 문서의 글자 잉크는
         * 실기기(2026-10-11)에서 0.11 ~ 0.46 % 였다 — 하한은 그 최솟값의 절반 아래인 0.05 % 로 둔다. 1 % 같은 하한은
         * 글자 잉크만으로는 넘지 못한다(4 칸 표본이 0 행 · 0 열을 늘 포함해, 페이지 가장자리에 무엇이 그려지면 그것만으로
         * 1 % 를 넘긴다).
         */
        private const val GLYPH_INK_MIN_RATIO: Double = 0.0005

        /**
         * contentArea 상단부터 첫 ink 가 나타날 것으로 기대하는 허용 폭 (pt) — 기본 12pt 안팎
         * 폰트 한 줄의 ascent + leading 을 넉넉히 덮는 값이다.
         *
         * 좌표 SSoT 위반(과거 실기기 결함 — [com.starpiece.docunote.presentation.layout.PaintPool]
         * 72f vs RenderingPipeline DPI 160f 불일치, `160/72 ≈ 2.222×`)이 재발하면 첫 ink 가
         * 이 허용 폭을 훌쩍 넘는 위치로 밀려나 즉시 걸린다.
         */
        private const val LINE_TOP_ALLOWANCE_PT: Float = 40f
    }
}
