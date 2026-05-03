package com.starpiece.docunote.presentation.export

import android.graphics.pdf.PdfDocument
import android.util.Log
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.export.PdfExporter
import com.starpiece.docunote.presentation.rendering.ColorSpaceHint
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStream

/**
 * [PdfExporter] 의 Android `PdfDocument` 기반 구현 (DOCUNOTE-99 Stage 2 + DOCUNOTE-157 Stage 7 v2 마이그레이션).
 *
 * # OutputStream 추상화 (DOCUNOTE-147 D7)
 *
 * 본 구현체는 호출자가 제공한 [OutputStream] 을 직접 수신합니다. SAF [android.net.Uri]
 * 해석과 `ContentResolver.openOutputStream(uri)` 호출은 호출자 (Presentation Layer SAF
 * launcher) 의 책임입니다 — Domain Layer 의 Android Framework 의존을 제거하고 SRP 정합성을
 * 강화합니다.
 *
 * # DOCUNOTE-157 Stage 7 — v2 [RenderingPipeline.renderDocument] 진입점 격상
 *
 * Stage 6 의 LegacyRenderingPipeline 폐기에 따라, 본 구현체는 Stage 7 에서 v2
 * [com.starpiece.docunote.presentation.rendering.RenderingPipeline.renderDocument] 진입점을
 * 사용하도록 마이그레이션되었습니다.
 *
 * ## 변경 요약 (v1 → v2)
 *
 * - **v1 진입점 (Stage 6 폐기)**: `pipeline.renderPage(canvas, document, pageIndex, pageInfo, getParagraphBounds)`
 *   — Layout v1 의 PageInfo 기반 multi-page 좌표 변환.
 * - **v2 진입점 (Stage 7 격상)**: `pipeline.renderDocument(document, mediaContext, onPageBegin, onPageEnd)`
 *   — 매체 무관 페이지 sequence 순회. `onPageBegin` 콜백이 매 페이지 [PdfDocument.startPage]
 *   를 호출하여 새 [Canvas] 를 반환하고, `onPageEnd` 콜백이 [PdfDocument.finishPage] 호출.
 *
 * ## 매체 차이 — [RenderMediaContext]
 *
 * Editor / Thumbnail / PDF 매체 차이는 [RenderMediaContext] 만으로 표현됩니다:
 * - `target = `[RenderTarget.PDF]` — PDF 매체 식별
 * - `dpi = 72f` — PDF 표준 (1 point = 1/72 inch)
 * - `colorSpaceHint = `[ColorSpaceHint.SRGB] — Stage 7 단일
 * - `dirtyRect = null` — PDF Export 는 전체 페이지 출력
 * - `clipBounds = null` — DefaultPageRenderer 가 dirtyRect culling 으로 흡수
 *
 * # 격리 보장 (D4)
 *
 * 호출 시마다 [pdfRenderingStackFactory] 가 격리된 v2 [RenderingPipeline] 그래프를
 * 생성합니다. Editor 의 활성 RenderingPipeline 인스턴스는 절대 재사용하지 않으며,
 * viewport / scale 상태 오염을 회피합니다.
 *
 * # 페이지 크기 (D8)
 *
 * 첫 Section 의 PageSettings (EMU) → PDF point 변환 ([PdfFormat.emuToPoint]).
 * 1 point = 12,700 EMU.
 *
 * # 페이지 분리 (D3)
 *
 * v2 [Document.pages] 는 `PermanentPage + EphemeralPage` 의 평탄 sequence —
 * [com.starpiece.docunote.presentation.rendering.RenderingPipeline.renderDocument] 가 본
 * sequence 를 그대로 순회합니다. `LayoutEngine.calculateLayout(document)` 는 Layout v2 캐시
 * (Tier 1 paragraph line layout, Tier 3 page measurement 등) 를 사전 계산합니다.
 *
 * # FontResolver (DOCUNOTE-142, R1 자연 해소)
 *
 * [pdfRenderingStackFactory] 가 [com.starpiece.docunote.presentation.layout.FontResolver]
 * 를 PaintPool 에 자동 주입. `Canvas.drawText` → PDF text object 변환 시 앱 내장 폰트
 * 글리프가 임베딩됩니다.
 *
 * # 메타데이터 (D7 / D14)
 *
 * Android `PdfDocument` API 한계로 PDF 메타데이터 (Title, Author 등) 미주입.
 * 시스템 기본 (Producer = "Android PdfDocument") 만 적용됨.
 *
 * # 스레드
 *
 * `Dispatchers.IO` 에서 실행 (큰 문서 메모리 부담 R3 완화 + I/O 차단 회피).
 *
 * @property pdfRenderingStackFactory PDF 격리 렌더링 스택 팩토리
 *
 * @see PdfExporter
 * @see PdfRenderingStackFactory
 * @see com.starpiece.docunote.presentation.rendering.RenderingPipeline
 */
class PdfExporterImpl(
    private val pdfRenderingStackFactory: PdfRenderingStackFactory,
) : PdfExporter {

    companion object {
        private const val TAG = "PdfExporter"
    }

    /**
     * Document 를 PDF 로 출력합니다 (DOCUNOTE-147 D7 + DOCUNOTE-157 Stage 7 v2 진입점).
     *
     * # 동작
     *
     * 1. 첫 Section 기준 페이지 크기 (EMU → point)
     * 2. 격리된 [PdfRenderingStack] 생성 (DPI=72f, FontResolver 자동 주입)
     * 3. `layoutEngine.calculateLayout(document)` — Layout v2 캐시 사전 계산
     * 4. v2 진입점 [com.starpiece.docunote.presentation.rendering.RenderingPipeline.renderDocument]
     *    — onPageBegin / onPageEnd 콜백으로 [PdfDocument.startPage] / [PdfDocument.finishPage] 위임.
     * 5. `pdfDocument.writeTo(output)` 으로 호출자 제공 [OutputStream] 에 작성
     *
     * # OutputStream 생명주기
     *
     * 호출자가 stream 을 획득하고 close 합니다. 본 메서드는 `writeTo(output)` 만
     * 호출하며 stream 을 직접 close 하지 않습니다.
     *
     * # 예외 정책
     *
     * 본 메서드는 예외를 전파하지 않고 [Result.failure] 로 래핑합니다 (KDoc 인터페이스
     * 참조). 호출자 (Repository / UI) 가 Toast 등으로 안내합니다.
     *
     * # 리소스 안전성
     *
     * `try-finally` 로 [PdfDocument.close] 보장. writeTo 실패 시에도 리소스 누수 없음.
     *
     * @param document 출력 대상 (이미 로드된 Document 도메인 모델)
     * @param output 호출자가 미리 획득한 [OutputStream] (사용 후 호출자가 close 책임)
     * @return Result.success(Unit) 성공, Result.failure(throwable) 실패
     */
    override suspend fun export(
        document: Document,
        output: OutputStream,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val pdfDocument = PdfDocument()
            try {
                // 1. 첫 페이지 기준 페이지 크기 (D8: EMU → point)
                //    DOCUNOTE-157 Stage 7 v2 마이그레이션: v2 [Document] 는 sections 가 폐기되었고
                //    [Document.pages] 의 평탄 sequence 만 보유합니다. 첫 페이지의 [PageSettings] 를 PDF
                //    페이지 크기 산출에 사용합니다 (UDQ-2=A 정합 — 모든 페이지가 동일 PageSettings 를
                //    공유하는 정상 케이스를 가정. 페이지별 크기 차이는 향후 spec 확장 영역).
                val firstPage = requireNotNull(document.pages.firstOrNull()) {
                    "Document has no pages"
                }
                val pageSettings = firstPage.pageSettings
                // pageSize.widthEmu / heightEmu 는 Long (v2 spec §3.10) — Int narrow conversion.
                val pageWidthPt = PdfFormat.emuToPoint(pageSettings.pageSize.widthEmu.toInt())
                val pageHeightPt = PdfFormat.emuToPoint(pageSettings.pageSize.heightEmu.toInt())

                // 2. 격리된 PDF 렌더링 스택 생성 (DPI=72f, FontResolver 자동 주입)
                val stack = pdfRenderingStackFactory.create(
                    document = document,
                    pageWidthPt = pageWidthPt,
                    pageHeightPt = pageHeightPt,
                )

                // 3. Layout v2 캐시 사전 계산 (D3 — Tier 1 paragraph line layout 등).
                stack.layoutEngine.calculateLayout(document)

                // 4. v2 진입점 — RenderMediaContext 로 매체 차이 표현
                val mediaContext = RenderMediaContext(
                    target = RenderTarget.Pdf,
                    dpi = PdfRenderingStackFactory.PDF_DPI,
                    reservedColor = ColorSpaceHint.SRGB,
                    dirtyRect = null,
                    clipBounds = null
                )

                // 매 페이지 [PdfDocument.startPage] 를 호출하여 새 [Canvas] 반환.
                // page-local origin 은 PdfDocument.startPage 의 캔버스가 자연 (0, 0) 좌상단
                // 으로 설정되어 있다 — DefaultPageRenderer 의 좌표 계약 충족.
                //
                // PdfDocument.finishPage 가 마지막 startPage 의 [PdfDocument.Page] 인스턴스를
                // 인자로 요구하므로, onPageBegin / onPageEnd 람다 사이에서 closure 변수로 보존.
                var currentPdfPage: PdfDocument.Page? = null

                stack.pipeline.renderDocument(
                    document = document,
                    mediaContext = mediaContext,
                    onPageBegin = { _, pageIndex ->
                        val info = PdfDocument.PageInfo.Builder(
                            pageWidthPt,
                            pageHeightPt,
                            pageIndex + 1,
                        ).create()
                        val pdfPage = pdfDocument.startPage(info)
                        currentPdfPage = pdfPage
                        pdfPage.canvas
                    },
                    onPageEnd = { _, _ ->
                        currentPdfPage?.let { pdfDocument.finishPage(it) }
                        currentPdfPage = null
                    }
                )

                // 5. 호출자 제공 OutputStream 으로 작성 (DOCUNOTE-147 D7)
                pdfDocument.writeTo(output)

                Log.d(TAG, "PDF exported (v2 pipeline): pages=${document.pages.size}")
                Unit
            } finally {
                pdfDocument.close()
            }
        }
    }
}
