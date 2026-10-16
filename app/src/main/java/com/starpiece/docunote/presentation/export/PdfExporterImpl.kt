package com.starpiece.docunote.presentation.export

import android.graphics.pdf.PdfDocument
import com.starpiece.docunote.domain.document.body.BodyLookup
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.export.PdfExporter
import com.starpiece.docunote.presentation.logging.AndroidLogger
import com.starpiece.docunote.presentation.rendering.ColorSpaceHint
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import com.starpiece.docunote.presentation.rendering.assembly.RenderStack
import com.starpiece.docunote.presentation.rendering.assembly.RenderStackAssembler
import com.starpiece.docunote.presentation.rendering.renderPagesScoped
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
 * # 페이지 루프 — 페이지 단위 원본 조회
 *
 * 본 구현체는 [renderPagesScoped] 로 페이지를 차례로 돌며 페이지마다 그 페이지의 획 · 이미지 원본만 쥔 조회를 만들고,
 * [PdfDocument.startPage] 의 새 [android.graphics.Canvas] 에
 * [com.starpiece.docunote.presentation.rendering.RenderingPipeline.renderPage] 로 그린 뒤 [PdfDocument.finishPage] 합니다.
 * 앞 페이지의 원본은 다음 페이지로 가면 놓으므로, 원본을 남기지 않는 단발 연산 저장소로 내보내면 원본 메모리가 한 페이지분으로
 * 묶입니다.
 *
 * ## 매체 차이 — [RenderMediaContext]
 *
 * Editor / Thumbnail / PDF 매체 차이는 [RenderMediaContext] 만으로 표현됩니다:
 * - `target = `[RenderTarget.Pdf]` — PDF 매체 식별
 * - `dpi = `[PdfFormat.RASTER_DPI]` (72f)` — PDF 표준 (1 point = 1/72 inch)
 * - `reservedColor = `[ColorSpaceHint.SRGB]
 * - `dirtyRect = null` — PDF Export 는 전체 페이지 출력
 *
 * # 격리 보장
 *
 * 호출 시마다 [RenderStackAssembler.assembleIsolated] 로 새 렌더 스택(새 이미지 비트맵 캐시 포함)을 만듭니다.
 * Editor 의 렌더 · 레이아웃 인스턴스와 비트맵 캐시는 쓰지 않으며, 호출 사이에 공유하는 것은 조립 함수가 쥔 폰트 해석기 ·
 * 로거뿐입니다.
 *
 * # 페이지 크기
 *
 * 페이지별 PageSettings (EMU) → PDF 페이지 박스의 정수 point ([pdfPageSizePt], [PdfFormat.pageBoxPoint] 경유 — 가장
 * 가까운 정수, .5 는 올림). 1 point = 12,700 EMU. 루프가 넘기는 [Page] 로 페이지마다 독립 산출합니다 —
 * 문서 안 페이지들이 서로 다른 PageSettings 를 가져도 각 PDF 페이지 박스가 정확히 반영됩니다.
 *
 * # 페이지 분리
 *
 * [RenderStack.document]`.pages` 는 `PermanentPage + EphemeralPage` 의 평탄 sequence
 * — 페이지 루프가 본 sequence 를 그대로 순회합니다. 이 sequence 는 조립 함수가
 * `layoutEngine.layoutDocument(document)` 로 재-layout 한 산출이며, Layout 캐시 (Tier 1
 * paragraph line layout, Tier 3 page measurement 등) 도 그 호출 시점에 함께 사전 계산됩니다.
 *
 * # FontResolver
 *
 * [renderStackAssembler] 가 [com.starpiece.docunote.presentation.layout.FontResolver]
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
 * @property renderStackAssembler 렌더 스택 조립 함수 — 내보내기마다 격리 조립한다
 *
 * @see PdfExporter
 * @see RenderStackAssembler
 * @see com.starpiece.docunote.presentation.rendering.RenderingPipeline
 */
class PdfExporterImpl(
    private val renderStackAssembler: RenderStackAssembler,
) : PdfExporter {

    companion object {
        private const val TAG = "PdfExporter"
    }

    /**
     * Document 를 PDF 로 출력합니다.
     *
     * # 동작
     *
     * 1. [RenderStackAssembler.assembleIsolated] 로 격리된 [RenderStack] 생성 — 조립 안에서
     *    이미 재-layout 을 수행해 [RenderStack.document] 에 laid-out 산출을 실어
     *    반환한다 (Layout 캐시도 이 시점에 warm)
     * 2. 페이지 루프 [renderPagesScoped] — `stack.document` 의 페이지마다 그 페이지 원본만 쥔 조회를 확보하고(얻을 수
     *    없으면 그 페이지를 시작하기 전에 실패), [pdfPageSizePt] 로 [PdfDocument.startPage],
     *    [com.starpiece.docunote.presentation.rendering.RenderingPipeline.renderPage], [PdfDocument.finishPage].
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
     * 참조). 호출자 (Library 저장소 · SAF 결선 컴포넌트) 가 실패를 다루고, 사용자 안내는 SAF 결선 컴포넌트가 결과 알림
     * 포트로 냅니다.
     *
     * # 리소스 안전성
     *
     * `try-finally` 로 [PdfDocument.close] 보장. writeTo 실패 시에도 리소스 누수 없음.
     *
     * @param document 출력 대상 (이미 로드된 Document 도메인 모델)
     * @param bodies [document] 의 원본 본문 조회 — 페이지마다 그 페이지의 획 · 이미지 원본을 확보해 원본으로만 그린다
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

                // 1. 격리된 렌더 스택 생성 (호출마다 새 비트맵 캐시).
                //    조립 안에서 이미 재-layout 을 수행해 stack.document 에 laid-out
                //    산출을 실어 반환한다 — 렌더 대상은 항상 stack.document (표시 경계 자기정합).
                val stack = renderStackAssembler.assembleIsolated(document)

                // 2. 진입점 — RenderMediaContext 로 매체 차이 표현. dpi 는 래스터(EMU→pt) 변환
                //    전용 — 텍스트 줄바꿈은 위 stack 생성 시 정준 DPI 측정 풀로 이미 재-layout
                //    되어 stack.document 에 반영돼 있으므로 이 dpi 값과 무관하다.
                val mediaContext = RenderMediaContext(
                    target = RenderTarget.Pdf,
                    dpi = PdfFormat.RASTER_DPI,
                    bodies = bodies,
                    reservedColor = ColorSpaceHint.SRGB,
                    dirtyRect = null
                )

                // 페이지마다 그 페이지의 획 · 이미지 원본만 확보해 쥔 조회로 그린다 — PDF 는 언제나 원본으로 그리고, 다음
                // 페이지로 가면 앞 페이지의 원본을 놓는다(메모리가 한 페이지분). 원본을 얻을 수 없으면 그 페이지를 시작하기
                // 전에 실패해 출력([output])에는 아무것도 쓰지 않는다(writeTo 는 루프 뒤).
                //
                // 매 페이지 [PdfDocument.startPage] 가 새 [Canvas] 를 준다 — 캔버스 원점이 페이지 좌상단 (0, 0) 이라
                // DefaultPageRenderer 의 page-local 좌표 계약을 충족한다.
                renderPagesScoped(stack.document.pages, bodies) { page, pageIndex, scoped ->
                    val (pageWidthPt, pageHeightPt) = pdfPageSizePt(page)
                    val info = PdfDocument.PageInfo.Builder(
                        pageWidthPt,
                        pageHeightPt,
                        pageIndex + 1,
                    ).create()
                    val pdfPage = pdfDocument.startPage(info)
                    stack.pipeline.renderPage(pdfPage.canvas, stack.document, page, mediaContext.copy(bodies = scoped))
                    pdfDocument.finishPage(pdfPage)
                }

                // 3. 호출자 제공 OutputStream 으로 작성
                pdfDocument.writeTo(output)

                AndroidLogger.debug(TAG, "PDF exported: pages=${stack.document.pages.size}")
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
 * `widthEmu`/`heightEmu` 는 `Long` 그대로 [PdfFormat.pageBoxPoint] 에 넘긴다 — 환산 전에 `Int` 로 좁히지 않으므로
 * 가져온 문서처럼 편집기 입력 상한(1,500 mm)을 넘는 치수도 값이 잘리지 않는다.
 *
 * @param page 크기 산출 대상 페이지
 * @return `(widthPt, heightPt)` — [PdfFormat.pageBoxPoint] 의 정수 반올림 결과
 */
internal fun pdfPageSizePt(page: Page): Pair<Int, Int> =
    PdfFormat.pageBoxPoint(page.pageSettings.pageSize.widthEmu) to
        PdfFormat.pageBoxPoint(page.pageSettings.pageSize.heightEmu)
