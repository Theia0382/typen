package com.starpiece.docunote.presentation.library.thumbnail

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff
import com.starpiece.docunote.domain.document.body.BodyLookup
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PageSurfaceGeometry
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.library.thumbnail.ThumbnailGenerator
import com.starpiece.docunote.presentation.logging.AndroidLogger
import com.starpiece.docunote.presentation.rendering.ColorSpaceHint
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import com.starpiece.docunote.presentation.rendering.assembly.RenderStack
import com.starpiece.docunote.presentation.rendering.assembly.RenderStackAssembler
import com.starpiece.docunote.presentation.rendering.pageScopedBodies
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Android Canvas 기반 [ThumbnailGenerator] 구현
 *
 * # 책임
 *
 * [RenderStackAssembler.assembleIsolated] 로 만든 격리 렌더 스택으로 [Document] 의 첫 페이지를
 * `Bitmap` 에 렌더링한 뒤 WEBP_LOSSY 로 압축하여 저장한다.
 *
 * # 결정
 *
 * - **해상도**: [width] × [height] (기본 400×560, 5:7 비율)
 * - **포맷**: [Bitmap.CompressFormat.WEBP_LOSSY] q=[webpQuality] (기본 85)
 *   - PNG 대비 ~30% 디스크 절감, API 30+ 보장 (Docunote minSdk=31)
 * - **첫 페이지만**: 다중 페이지 문서는 첫 페이지만 렌더링
 * - **페이지 밖 투명**: 표면을 투명으로 시작하고 페이지 영역만 흰 용지가 칠한다 — 페이지를 표면과 구분하는 그림자 ·
 *   테두리는 화면 전용 표시라 그리지 않으므로, 페이지 모양은 썸네일을 놓는 Library 카드의 바탕이 드러낸다
 *   (알파는 WEBP 가 담는다)
 *
 * # 메모리 안전성
 *
 * - `Bitmap` 은 `finally` 블록에서 [Bitmap.recycle] 호출 → OOM 방지
 * - 호출당 격리 인스턴스 그래프는 GC 가 자동 회수
 *
 * # 실패 처리
 *
 * 모든 예외 ([Throwable]) 를 catch 하여 `false` 반환 + 로그.
 * 호출자는 boolean 만 분기 (lazy fallback).
 *
 * # Threading
 *
 * `withContext(dispatcher)` 로 컨텍스트 전환 (기본 [Dispatchers.Default]).
 * 호출자는 임의의 코루틴 컨텍스트에서 호출 가능.
 *
 * @property renderStackAssembler 렌더 스택 조립 함수 — 생성마다 격리 조립한다(새 이미지 비트맵 캐시)
 * @property width 출력 비트맵 너비 (px, 기본 400)
 * @property height 출력 비트맵 높이 (px, 기본 560)
 * @property webpQuality WEBP 압축 품질 (0~100, 기본 85)
 * @property dispatcher 코루틴 디스패처 (기본 [Dispatchers.Default])
 */
class CanvasThumbnailGenerator(
    private val renderStackAssembler: RenderStackAssembler,
    private val width: Int = DEFAULT_WIDTH,
    private val height: Int = DEFAULT_HEIGHT,
    private val webpQuality: Int = DEFAULT_WEBP_QUALITY,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ThumbnailGenerator {

    init {
        require(width > 0) { "width must be positive: $width" }
        require(height > 0) { "height must be positive: $height" }
        require(webpQuality in 0..100) { "webpQuality must be in 0..100: $webpQuality" }
    }

    override suspend fun generate(document: Document, bodies: BodyLookup, outputFile: File): Boolean = withContext(dispatcher) {
        var bitmap: Bitmap? = null
        try {
            // 1. 격리된 렌더 스택 생성 — 조립 안에서 이미 재-layout 을 수행해
            //    stack.document 에 laid-out 산출(Layout 캐시 warm 포함)을 실어 반환한다.
            val stack = renderStackAssembler.assembleIsolated(document)

            // 1'. 첫 페이지의 획 · 이미지 원본만 확보해 쥔 조회 — 썸네일은 첫 페이지 원본으로 그리고, 다른 페이지의 본문은
            //     읽지 않는다. 얻을 수 없으면 비트맵을 만들기 전에 실패한다.
            //     페이지가 없는 문서는 그릴 원본이 없다(아래 렌더가 표면을 투명으로 지우기만 한다).
            val firstPageBodies = stack.document.pages.firstOrNull()?.let { pageScopedBodies(bodies, it) } ?: bodies

            // 2. 비트맵 + 캔버스 준비 + 첫 페이지 렌더링 — renderToCanvas seam 에 위임.
            //    렌더 대상은 항상 stack.document (표시 경계 자기정합).
            bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            renderToCanvas(canvas, stack.document, stack, firstPageBodies)

            // 3. 출력 디렉토리 자동 생성 + WEBP 압축 저장
            outputFile.parentFile?.mkdirs()
            FileOutputStream(outputFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, webpQuality, out)
            }

            AndroidLogger.debug(TAG, "Thumbnail generated: ${outputFile.absolutePath} (${outputFile.length()} bytes)")
            true
        } catch (e: Throwable) {
            // 모든 예외 흡수 → false + 로그
            AndroidLogger.warning(TAG, "Thumbnail generation failed for ${outputFile.absolutePath}", e)
            false
        } finally {
            // 메모리 누수 방지 — Bitmap 즉시 회수
            bitmap?.recycle()
        }
    }

    /**
     * 표면 초기화 + 표면-정합 변환 + 첫 페이지 렌더링 — 격리 스택([stack])으로 [document] 의
     * 첫 페이지를 `contain` 배치(전체 포함, 중앙 정렬)로 [canvas] 에 그린다.
     *
     * # 표면-정합 변환 (fit)
     *
     * 파이프라인([com.starpiece.docunote.presentation.rendering.RenderingPipelineImpl])은
     * page-local px 만 그리므로, [width]×[height]
     * 표면에 페이지를 맞춰 넣는 책임은 호출자인 본 seam 이 진다. 생성기 자신은 EMU→px·fit·
     * 중앙 정렬 산술을 갖지 않는다:
     *
     * 1. [com.starpiece.docunote.domain.document.model.PageSettings.pageSize] — 첫 페이지의
     *    실효 치수(EMU). 방향 개념이 없다 — 가로 문서는 이미 `widthEmu > heightEmu` 로
     *    저장돼 있다.
     * 2. [CoordinateSystem.emuToPixel] — 위 extent 를 [stack] 의 DPI 로 px 환산.
     * 3. [PageSurfaceGeometry.computeContainPlacement] — `marginFactor = 1f`(edge-to-edge)
     *    로 표면 전체에 페이지를 무-clamp contain 배치.
     * 4. `canvas.translate(offsetXpx, offsetYpx)` → `canvas.scale(scale, scale)` 순으로
     *    적용한 뒤 파이프라인을 호출 — 이 두 호출로 이후 모든 page-local draw 가 표면 좌표로
     *    사상된다. `save`/`restore` 로 변환을 격리해 호출자 Canvas 상태를 보존한다.
     *
     * contentArea(텍스트 줄바꿈 폭 등)도 같은
     * [com.starpiece.docunote.domain.document.model.PageSettings.pageSize] 실효 치수로
     * 산출되므로, fit 의 입력과 contentArea·element clip 은 같은 extent 다.
     *
     * # seam 역할
     *
     * mockk `relaxed` [Canvas] 로 구동해 draw 호출 인자(배경 `drawRect` / `clipRect` /
     * 콘텐츠 draw 좌표 / `scale`·`translate`)를 스냅샷하는 단위 테스트의 주입 지점이다.
     * mock Canvas 는 변환을 합성하지 않으므로(기록만) 기록되는 draw 좌표는 page-local px
     * 그대로이고, `scale`/`translate` 는 호출 인자 자체가 관측 대상이다.
     *
     * @param canvas 렌더링 대상. `generate` 는 [Bitmap] 위 실 [Canvas] 를 넘기고, 테스트는
     *   mock [Canvas] 를 넘긴다.
     * @param document 렌더링 대상 문서 — 첫 페이지([Document.pages] 의 첫 원소)만 그린다.
     *   호출자는 반드시 `stack.document` 를 넘긴다. 재-layout 전 원본을 넘기면 [stack] 이
     *   보유한 `layoutEngine` 의 격자로 재-layout 된 문서와 렌더 대상이 갈려 교차 엔진 경계
     *   불일치가 재발한다.
     * @param stack [RenderStackAssembler.assembleIsolated] 가 만든 격리 스택.
     * @param bodies [document] 의 원본 본문 조회 — 렌더는 원본으로만 그린다.
     */
    internal fun renderToCanvas(canvas: Canvas, document: Document, stack: RenderStack, bodies: BodyLookup) {
        // 표면은 투명으로 시작한다 — 페이지 밖(contain-fit 여백)은 투명으로 남고 페이지 영역만 흰 용지가 칠한다.
        //   [generate] 의 새 비트맵은 이미 투명이지만, 이 seam 은 바깥 Canvas 도 받으므로 명시해 지운다.
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)

        // [RenderingPipeline.renderViewport] 는 viewportPages list 를 인자로 받아
        // 각 페이지를 page-local origin 으로 그린다 (DefaultPageRenderer 가 합성 결정론).
        // canvas 는 page-local origin (0, 0) 으로 시작 — 첫 페이지의 좌상단이 canvas 좌상단.
        val firstPage: Page? = document.pages.firstOrNull()
        if (firstPage != null) {
            // 래스터(EMU→px) 변환 전용 dpi — 텍스트 줄바꿈은 stack 생성 시 정준 DPI 측정
            // 풀로 이미 재-layout 되어 있으므로 이 값과 무관하다.
            val dpi = THUMBNAIL_DPI
            val mediaContext = RenderMediaContext(
                target = RenderTarget.Thumbnail,
                dpi = dpi,
                bodies = bodies,
                reservedColor = ColorSpaceHint.SRGB,
                dirtyRect = null
            )

            val pageSize = firstPage.pageSettings.pageSize
            val pageWidthPx = CoordinateSystem.emuToPixel(pageSize.widthEmu, dpi)
            val pageHeightPx = CoordinateSystem.emuToPixel(pageSize.heightEmu, dpi)
            val placement = PageSurfaceGeometry.computeContainPlacement(
                surfaceWidthPx = width.toFloat(),
                surfaceHeightPx = height.toFloat(),
                pageWidthPx = pageWidthPx,
                pageHeightPx = pageHeightPx,
                marginFactor = 1f
            )

            canvas.save()
            try {
                canvas.translate(placement.offsetXpx, placement.offsetYpx)
                canvas.scale(placement.scale, placement.scale)
                stack.pipeline.renderViewport(
                    canvas = canvas,
                    document = document,
                    viewportPages = listOf(
                        PageViewport(
                            page = firstPage,
                            pageOriginContentPx = PointPx.ORIGIN
                        )
                    ),
                    mediaContext = mediaContext
                )
            } finally {
                canvas.restore()
            }
        }
    }

    companion object {
        private const val TAG = "ThumbGen"

        /** 기본 너비 400px (5:7 비율) */
        const val DEFAULT_WIDTH: Int = 400

        /** 기본 높이 560px (5:7 비율) */
        const val DEFAULT_HEIGHT: Int = 560

        /** 기본 WEBP 품질 85 (시각 품질 vs 디스크 균형) */
        const val DEFAULT_WEBP_QUALITY: Int = 85

        /**
         * 썸네일 래스터 DPI = 72f — 첫 페이지의 EMU 를 page-local px 로 환산하는 스칼라. 표면(400 × 560)에 맞추는 fit 은
         * 이 값과 별개로 [renderToCanvas] 의 contain-fit 배율이 맡는다.
         *
         * [com.starpiece.docunote.domain.layout.CoordinateValidator.MIN_DPI] 경계값에서 독립 도출된 썸네일 매체 고유 상수다 —
         * PDF 래스터 DPI([com.starpiece.docunote.presentation.export.PdfFormat.RASTER_DPI])와 값은 같지만 서로 다른 SSoT 이며,
         * 썸네일은 그 상수를 import 하지 않는다(Library → Export 횡단 의존 금지).
         */
        const val THUMBNAIL_DPI: Float = 72f
    }
}
