package com.starpiece.docunote.presentation.export

import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.util.Log
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.export.PdfExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStream

/**
 * [PdfExporter] 의 Android `PdfDocument` 기반 구현 (DOCUNOTE-99 Stage 2, D1 → DOCUNOTE-147 D7).
 *
 * # OutputStream 추상화 (DOCUNOTE-147 D7)
 *
 * 본 구현체는 호출자가 제공한 [OutputStream] 을 직접 수신합니다. SAF [android.net.Uri]
 * 해석과 `ContentResolver.openOutputStream(uri)` 호출은 호출자 (Presentation Layer SAF
 * launcher) 의 책임입니다 — Domain Layer 의 Android Framework 의존을 제거하고 SRP 정합성을
 * 강화합니다.
 *
 * DOCUNOTE-149 Stage 5 (D1) 적용으로
 * [com.starpiece.docunote.data.library.LocalLibraryRepository.exportToPdfStream] 도
 * [OutputStream] 만 수신하도록 정제되어, ContentResolver 호출 사이트는 LibraryScreen 의
 * `pdfExportLauncher` 콜백으로 단일화되었습니다.
 *
 * ## Context 의존성 제거 (DOCUNOTE-147 UDQ-2 Option A)
 *
 * D7 적용 후 `context.contentResolver.openOutputStream(uri)` 호출이 사라지면서
 * `Context` 의존이 본 구현체에서 사용되지 않게 되었습니다. 따라서 ctor 에서 `context`
 * 파라미터를 제거하여 KISS / SRP 정합을 강화했습니다 — DI 모듈도 1개 인자만큼 단순화됩니다.
 *
 * 향후 메타데이터 주입 / 폰트 등 Context 가 필요한 확장이 추가되면 그때 다시 추가하면
 * 됩니다 (YAGNI).
 *
 * # 격리 보장 (D4)
 *
 * 호출 시마다 [pdfRenderingStackFactory] 가 격리된 `RenderingPipeline` 그래프를
 * 생성합니다. Editor 의 활성 RenderingPipeline 인스턴스는 절대 재사용하지 않으며,
 * viewport / scale 상태 오염을 회피합니다 (DOCUNOTE-135 §1.2 패턴 준용).
 *
 * # 페이지 크기 (D8)
 *
 * 첫 Section 의 PageSettings (EMU) → PDF point 변환 ([PdfFormat.emuToPoint]).
 * 1 point = 12,700 EMU ([com.starpiece.docunote.domain.layout.CoordinateSystem.EMU_PER_PT]).
 *
 * # 페이지 분리 (D3 + DOCUNOTE-99 Stage 7)
 *
 * `LayoutEngineImpl.getPages()` 가 Section PageSettings + 줄 단위 자동 분할을
 * 처리합니다. 본 구현은 페이지별 startPage/finishPage + 페이지 단위 진입점
 * [com.starpiece.docunote.presentation.rendering.RenderingPipeline.renderPage] 호출만 담당.
 *
 * ## Stage 7 버그 fix (D1 B + D4)
 *
 * Stage 2 ~ 6 까지 사용된 `renderDocumentOnly` 직접 호출은 multi-page document 를
 * 절대 EMU 좌표로 매 PDF page 캔버스에 그려, page 0 콘텐츠만 PDF 영역 안에
 * 들어가는 버그가 있었다. Stage 7 에서 `renderPage` 신규 진입점 호출로 교체하여
 * 정확성 회복 — `canvas.translate + clipRect` 자동 적용.
 *
 * # FontResolver (DOCUNOTE-142, R1 자연 해소)
 *
 * [pdfRenderingStackFactory] 가 [com.starpiece.docunote.presentation.layout.FontResolver]
 * 를 PaintPool 에 자동 주입. `Canvas.drawText` → PDF text object 변환 시 앱 내장 폰트
 * 글리프가 임베딩됩니다.
 *
 * # 손글씨 (D11)
 *
 * 화면과 동일한 strokeWidth + Path 변환. RenderingPipeline.HandwritingRenderer 가
 * Catmull-Rom 보간된 Path 를 그대로 PDF Canvas 에 출력 → PDF path operator 로 변환.
 *
 * # 도형 / 이미지 / 수식 (D13)
 *
 * - **도형**: ShapeRenderer 자동 통합 (PDF 출력)
 * - **이미지**: ImageRenderer 자동 통합 (PDF 출력)
 * - **수식**: Phase 3+ 도입 예정 (현재 미지원)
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
 */
class PdfExporterImpl(
    private val pdfRenderingStackFactory: PdfRenderingStackFactory,
) : PdfExporter {

    companion object {
        private const val TAG = "PdfExporter"
    }

    /**
     * Document 를 PDF 로 출력합니다 (DOCUNOTE-147 D7).
     *
     * # 동작
     *
     * 1. 첫 Section 기준 페이지 크기 (EMU → point)
     * 2. 격리된 [PdfRenderingStack] 생성 (DPI=72f, FontResolver 자동 주입)
     * 3. `layoutEngine.calculateLayout(document)` → `getPages()` 페이지 분리 SSoT
     * 4. 페이지 단위 렌더링 (RenderingPipeline.renderPage 단일 진입점)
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
     * 주요 예외 케이스:
     * - Document 에 Section 이 없음 → IllegalArgumentException
     * - PdfDocument.writeTo IOException → 자연 전파 (Result.failure)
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
                // 1. 첫 Section 기준 페이지 크기 (D8: EMU → point)
                val firstSection = requireNotNull(document.sections.firstOrNull()) {
                    "Document has no sections"
                }
                val pageSettings = firstSection.pageSettings
                val pageWidthPt = PdfFormat.emuToPoint(pageSettings.pageWidth)
                val pageHeightPt = PdfFormat.emuToPoint(pageSettings.pageHeight)

                // 2. 격리된 PDF 렌더링 스택 생성 (DPI=72f, FontResolver 자동 주입)
                val stack = pdfRenderingStackFactory.create(
                    document = document,
                    pageWidthPt = pageWidthPt,
                    pageHeightPt = pageHeightPt,
                )

                // 3. 레이아웃 계산 (페이지 분리 SSoT — D3)
                stack.layoutEngine.calculateLayout(document)
                val pages = stack.layoutEngine.getPages()
                if (pages.isEmpty()) {
                    Log.w(TAG, "No pages to export, document is empty")
                }

                // 4. 페이지 단위 렌더링 (D11: 손글씨 화면과 동일)
                //
                // DOCUNOTE-99 Stage 7 (버그 fix, D1 Option B + D4):
                //   기존 `renderDocumentOnly` 직접 호출은 multi-page document 를 절대 EMU 좌표로
                //   매 PDF page 캔버스에 그려, page 0 의 콘텐츠만 PDF 영역 (0..pageHeightPt) 안에
                //   들어가고 page 1+ 의 콘텐츠는 영역 밖으로 잘려 사라지는 버그가 있었다.
                //   `RenderingPipeline.renderPage` 가 페이지 단위 진입점 — `canvas.translate` +
                //   `clipRect` 자동 적용으로 페이지별 콘텐츠를 정확히 분리한다.
                pages.forEachIndexed { index, pageInfo ->
                    val info = PdfDocument.PageInfo.Builder(
                        pageWidthPt,
                        pageHeightPt,
                        pageInfo.pageNumber,
                    ).create()
                    val page = pdfDocument.startPage(info)
                    try {
                        // viewport = 페이지 전체 (point 단위) — 본 viewport 는 RenderingPipeline 의
                        // ViewportManager 가 fallback (LayoutEngine.getPages() 가 비어있을 때) 으로만
                        // 사용한다. PDF 경로는 항상 layoutEngine 이 채워져 있으므로 fallback 미사용이지만,
                        // 일관성 유지를 위해 호출 보존.
                        stack.pipeline.updateViewport(Rect(0, 0, pageWidthPt, pageHeightPt))
                        // RenderingPipeline.renderPage — 페이지 단위 진입점 (D1 B / D4).
                        // `canvas.translate(0, -pageOffsetYPx)` + `clipRect` 자동 적용 → 페이지별
                        // 콘텐츠 분리. selection / composingText 는 출력 전용이므로 미전달.
                        stack.pipeline.renderPage(
                            canvas = page.canvas,
                            document = document,
                            pageIndex = index,
                            pageInfo = pageInfo,
                            getParagraphBounds = stack.layoutEngine::getParagraphBounds,
                        )
                    } finally {
                        pdfDocument.finishPage(page)
                    }
                }

                // 5. 호출자 제공 OutputStream 으로 작성 (DOCUNOTE-147 D7)
                //   - stream close 책임은 호출자 (use block 패턴)
                //   - 본 메서드는 writeTo 만 수행하여 double-close 회피
                pdfDocument.writeTo(output)

                Log.d(TAG, "PDF exported: pages=${pages.size}")
                Unit
            } finally {
                pdfDocument.close()
            }
        }
    }
}
