package com.starpiece.docunote.presentation.export

import android.graphics.pdf.PdfDocument
import android.util.Log
import com.starpiece.docunote.domain.document.body.BodyLookup
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.export.PdfExporter
import com.starpiece.docunote.presentation.rendering.ColorSpaceHint
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import com.starpiece.docunote.presentation.rendering.requireBodies
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStream

/**
 * [PdfExporter] 의 Android `PdfDocument` 기반 구현.
 *
 * # OutputStream 추상화
 *
 * 본 구현체는 호출자가 제공한 [OutputStream] 을 직접 수신합니다. SAF [android.net.Uri]
 * 해석과 출력 스트림을 여는 일은 호출자 (Presentation Layer SAF
 * launcher) 의 책임입니다 — Domain Layer 의 Android Framework 의존을 제거하고 SRP 정합성을
 * 강화합니다.
 *
 * # [com.starpiece.docunote.presentation.rendering.RenderingPipeline.renderDocument] 진입점
 *
 * 본 구현체는
 * [com.starpiece.docunote.presentation.rendering.RenderingPipeline.renderDocument] 진입점을
 * 사용합니다. `onPageBegin` 콜백이 매 페이지 [PdfDocument.startPage]
 * 를 호출하여 새 [android.graphics.Canvas] 를 반환하고, `onPageEnd` 콜백이
 * [PdfDocument.finishPage] 호출.
 *
 * ## 매체 차이 — [RenderMediaContext]
 *
 * Editor / Thumbnail / PDF 매체 차이는 [RenderMediaContext] 만으로 표현됩니다:
 * - `target = `[RenderTarget.Pdf]` — PDF 매체 식별
 * - `dpi = 72f` — PDF 표준 (1 point = 1/72 inch)
 * - `reservedColor = `[ColorSpaceHint.SRGB]
 * - `dirtyRect = null` — PDF Export 는 전체 페이지 출력
 *
 * # 격리 보장
 *
 * 호출 시마다 [pdfRenderingStackFactory] 가 격리된
 * [com.starpiece.docunote.presentation.rendering.RenderingPipeline] 그래프를
 * 생성합니다. Editor 의 활성 RenderingPipeline 인스턴스는 절대 재사용하지 않으며,
 * viewport / scale 상태 오염을 회피합니다.
 *
 * # 페이지 크기
 *
 * 페이지별 PageSettings (EMU) → PDF point 변환 ([pdfPageSizePt], [PdfFormat.emuToPoint] 경유).
 * 1 point = 12,700 EMU. `onPageBegin` 이 전달하는 [Page] 로 페이지마다 독립 산출합니다 —
 * 문서 안 페이지들이 서로 다른 PageSettings 를 가져도 각 PDF 페이지 박스가 정확히 반영됩니다.
 *
 * # 페이지 분리
 *
 * [PdfRenderingStack.document]`.pages` 는 `PermanentPage + EphemeralPage` 의 평탄 sequence
 * — [com.starpiece.docunote.presentation.rendering.RenderingPipeline.renderDocument] 가 본
 * sequence 를 그대로 순회합니다. 이 sequence 는 [PdfRenderingStackFactory.create] 가
 * `layoutEngine.layoutDocument(document)` 로 재-layout 한 산출이며, Layout 캐시 (Tier 1
 * paragraph line layout, Tier 3 page measurement 등) 도 그 호출 시점에 함께 사전 계산됩니다.
 *
 * # FontResolver
 *
 * [pdfRenderingStackFactory] 가 [com.starpiece.docunote.presentation.layout.FontResolver]
 * 를 PaintPool 에 자동 주입. `Canvas.drawText` → PDF text object 변환 시 앱 내장 폰트
 * 글리프가 임베딩됩니다.
 *
 * # 메타데이터
 *
 * Android `PdfDocument` API 한계로 PDF 메타데이터 (Title, Author 등) 미주입.
 * 시스템 기본 (Producer = "Android PdfDocument") 만 적용됨.
 *
 * # 스레드
 *
 * `Dispatchers.IO` 에서 실행 (큰 문서 메모리 부담 완화 + I/O 차단 회피).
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
     * Document 를 PDF 로 출력합니다.
     *
     * # 동작
     *
     * 1. 격리된 [PdfRenderingStack] 생성 (DPI=72f, FontResolver 자동 주입) — 스택 생성 안에서
     *    이미 재-layout 을 수행해 [PdfRenderingStack.document] 에 laid-out 산출을 실어
     *    반환한다 (Layout 캐시도 이 시점에 warm)
     * 2. 진입점 [com.starpiece.docunote.presentation.rendering.RenderingPipeline.renderDocument]
     *    — `stack.document` 를 렌더 대상으로, `onPageBegin` 이 전달하는 [Page] 로
     *    [pdfPageSizePt] 를 매 페이지 산출해 [PdfDocument.startPage] 호출, `onPageEnd` 가
     *    [PdfDocument.finishPage] 위임.
     * 3. `pdfDocument.writeTo(output)` 으로 호출자 제공 [OutputStream] 에 작성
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
     * @param bodies [document] 의 원본 본문 조회 — 렌더 전에 모든 획 · 이미지 원본을 확보하고, 렌더는 원본으로만 그린다
     * @param output 호출자가 미리 획득한 [OutputStream] (사용 후 호출자가 close 책임)
     * @return Result.success(Unit) 성공, Result.failure(throwable) 실패
     */
    override suspend fun export(
        document: Document,
        bodies: BodyLookup,
        output: OutputStream,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val pdfDocument = PdfDocument()
            try {
                // 빈 문서 fail-fast.
                require(document.pages.isNotEmpty()) { "Document has no pages" }

                // 0. 모든 획 · 이미지 원본을 렌더 전에 확보한다 — PDF 는 언제나 원본으로 그린다.
                requireBodies(bodies, document.pages)

                // 1. 격리된 PDF 렌더링 스택 생성 (DPI=72f, FontResolver 자동 주입).
                //    create() 내부에서 이미 재-layout 을 수행해 stack.document 에 laid-out
                //    산출을 실어 반환한다 — 렌더 대상은 항상 stack.document (표시 경계 자기정합).
                val stack = pdfRenderingStackFactory.create(document = document)

                // 2. 진입점 — RenderMediaContext 로 매체 차이 표현. dpi 는 래스터(EMU→pt) 변환
                //    전용 — 텍스트 줄바꿈은 위 stack 생성 시 정준 DPI 측정 풀로 이미 재-layout
                //    되어 stack.document 에 반영돼 있으므로 이 dpi 값과 무관하다.
                val mediaContext = RenderMediaContext(
                    target = RenderTarget.Pdf,
                    dpi = PdfRenderingStackFactory.PDF_DPI,
                    bodies = bodies,
                    reservedColor = ColorSpaceHint.SRGB,
                    dirtyRect = null
                )

                // 매 페이지 [PdfDocument.startPage] 를 호출하여 새 [Canvas] 반환.
                // page-local origin 은 PdfDocument.startPage 의 캔버스가 자연 (0, 0) 좌상단
                // 으로 설정되어 있다 — DefaultPageRenderer 의 좌표 계약 충족.
                //
                // PdfDocument.finishPage 가 마지막 startPage 의 [PdfDocument.Page] 인스턴스를
                // 인자로 요구하므로, onPageBegin / onPageEnd 람다 사이에서 closure 변수로 보존.
                var currentPdfPage: PdfDocument.Page? = null

                stack.pipeline.renderDocument(
                    document = stack.document,
                    mediaContext = mediaContext,
                    onPageBegin = { page, pageIndex ->
                        val (pageWidthPt, pageHeightPt) = pdfPageSizePt(page)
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

                // 3. 호출자 제공 OutputStream 으로 작성
                pdfDocument.writeTo(output)

                Log.d(TAG, "PDF exported: pages=${stack.document.pages.size}")
                Unit
            } finally {
                pdfDocument.close()
            }
        }
    }
}

/**
 * PDF 페이지 박스 크기 (pt) — 페이지별 [Page.pageSettings] 의 `pageSize` 기준.
 *
 * `widthEmu`/`heightEmu` 는 실효 치수 원값이다 — 방향은 이 값의 대소
 * ([com.starpiece.docunote.domain.document.model.PageSize.isWide]) 로 파생될 뿐 별도
 * swap 이 없다. 페이지 박스·배경([com.starpiece.docunote.presentation.rendering.BackgroundRendererImpl])·
 * element clip 이 전부 같은 `pageSize` 원값을 소비해 정합한다.
 * [com.starpiece.docunote.domain.document.model.EphemeralPage] 의 `pageSettings` 는 부모
 * [com.starpiece.docunote.domain.document.model.PermanentPage] 의 사본(I-EP2)이라 자연
 * 정합된다.
 *
 * `widthEmu`/`heightEmu` 는 `Long` 이라 [PdfFormat.emuToPoint] 호출(`emu: Int`) 시 `Int` 축소
 * 변환이 일어난다 — 용지 치수 상한(1,500 mm = 54,000,000 EMU)이 `Int` 범위 안이라 값은
 * 잘리지 않는다.
 *
 * @param page 크기 산출 대상 페이지
 * @return `(widthPt, heightPt)` — [PdfFormat.emuToPoint] 의 Int 버림 나눗셈 결과
 */
internal fun pdfPageSizePt(page: Page): Pair<Int, Int> =
    PdfFormat.emuToPoint(page.pageSettings.pageSize.widthEmu.toInt()) to
        PdfFormat.emuToPoint(page.pageSettings.pageSize.heightEmu.toInt())
