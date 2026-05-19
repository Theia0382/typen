package com.starpiece.docunote.presentation.library.thumbnail

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.util.Log
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.library.thumbnail.ThumbnailGenerator
// DOCUNOTE-157 Stage 7: v2 [RenderingPipeline] 진입점 — RenderMediaContext 로 매체 차이 표현.
//   기존 v1 의 `pipeline.renderDocumentOnly(canvas, document, getParagraphBounds)` 는
//   Stage 6 폐기 — `pipeline.renderViewport(canvas, document, viewportPages, mediaContext)` 로 격상.
//   썸네일은 첫 페이지만 그리므로 `viewportPages = document.pages.take(1)` (P9 정합).
// DOCUNOTE-158 Iteration 2 Stage 1 (UDQ_ITER2-5 = D 사전 적용 / Renderer spec v0.2):
//   `viewportPages: List<Page>` → `viewportPages: List<PageViewport>` 시그니처 격상.
//   썸네일은 첫 페이지 전체 (clip 미적용) — pageLocalClip = null 단순 wrap.
// DOCUNOTE-158 Iteration 3 Stage 1 (D_ITER3-2 = A / Renderer spec v0.3):
//   PageViewport 에 pageTopContentPx: Float 신규 필드 추가 (필수 인자). 썸네일은 첫 페이지만
//   렌더링 (P9) 이므로 pageTopContentPx = 0f (cumulative content space 의 origin = 첫 페이지 좌상단).
import com.starpiece.docunote.presentation.rendering.ColorSpaceHint
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Android Canvas 기반 [ThumbnailGenerator] 구현 (DOCUNOTE-135 Stage 1 Step 3)
 *
 * # 책임
 *
 * 격리된 [ThumbnailRenderingStack] 으로 [Document] 의 첫 페이지를
 * `Bitmap` 에 렌더링한 뒤 WEBP_LOSSY 로 압축하여 저장한다.
 *
 * # 결정 (Planning P1, P3, P9)
 *
 * - **해상도**: [width] × [height] (기본 400×560, 5:7 비율) (P1)
 * - **포맷**: [Bitmap.CompressFormat.WEBP_LOSSY] q=[webpQuality] (기본 85) (P3)
 *   - PNG 대비 ~30% 디스크 절감, API 30+ 보장 (Docunote minSdk=31)
 * - **첫 페이지만**: 다중 페이지 문서는 첫 페이지만 렌더링 (P9)
 *
 * # 메모리 안전성
 *
 * - `Bitmap` 은 `finally` 블록에서 [Bitmap.recycle] 호출 → OOM 방지
 * - 호출당 격리 인스턴스 그래프는 GC 가 자동 회수
 *
 * # 실패 처리 (P4)
 *
 * 모든 예외 ([Throwable]) 를 catch 하여 `false` 반환 + 로그.
 * 호출자는 boolean 만 분기 (lazy fallback, P7).
 *
 * # Threading
 *
 * `withContext(dispatcher)` 로 컨텍스트 전환 (기본 [Dispatchers.Default]).
 * 호출자는 임의의 코루틴 컨텍스트에서 호출 가능.
 *
 * @property stackFactory 격리된 렌더링 스택 팩토리
 * @property width 출력 비트맵 너비 (px, 기본 400)
 * @property height 출력 비트맵 높이 (px, 기본 560)
 * @property webpQuality WEBP 압축 품질 (0~100, 기본 85)
 * @property dispatcher 코루틴 디스패처 (기본 [Dispatchers.Default])
 */
class CanvasThumbnailGenerator(
    private val stackFactory: ThumbnailRenderingStackFactory,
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

    override suspend fun generate(document: Document, outputFile: File): Boolean = withContext(dispatcher) {
        var bitmap: Bitmap? = null
        try {
            // 1. 격리된 렌더링 스택 생성 (P6)
            val stack = stackFactory.create(document, width, height)

            // 2. 레이아웃 계산 (페이지 분할 등) — Layout v2 캐시 사전 계산.
            stack.layoutEngine.calculateLayout(document)

            // 3. 비트맵 + 캔버스 준비 (배경 흰색)
            bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap).apply { drawColor(Color.WHITE) }

            // 4. 첫 페이지만 렌더링 (P9 정합) — DOCUNOTE-157 Stage 7 v2 진입점 마이그레이션.
            //    v2 [RenderingPipeline.renderViewport] 는 viewportPages list 를 인자로 받아
            //    각 페이지를 page-local origin 으로 그린다 (DefaultPageRenderer 가 합성 결정론).
            //    canvas 는 page-local origin (0, 0) 으로 시작 — 첫 페이지의 좌상단이 canvas 좌상단.
            val firstPage: Page? = document.pages.firstOrNull()
            if (firstPage != null) {
                val mediaContext = RenderMediaContext(
                    target = RenderTarget.Thumbnail,
                    dpi = stack.positionCalculator.getDPI(),
                    reservedColor = ColorSpaceHint.SRGB,
                    dirtyRect = null,
                    clipBounds = null
                )
                stack.pipeline.renderViewport(
                    canvas = canvas,
                    document = document,
                    viewportPages = listOf(
                        PageViewport(
                            page = firstPage,
                            pageLocalClip = null,
                            pageTopContentPx = 0f
                        )
                    ),
                    mediaContext = mediaContext
                )
            }

            // 6. 출력 디렉토리 자동 생성 + WEBP 압축 저장
            outputFile.parentFile?.mkdirs()
            FileOutputStream(outputFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, webpQuality, out)
            }

            Log.d(TAG, "Thumbnail generated: ${outputFile.absolutePath} (${outputFile.length()} bytes)")
            true
        } catch (e: Throwable) {
            // P4: 모든 예외 흡수 → false + 로그
            Log.w(TAG, "Thumbnail generation failed for ${outputFile.absolutePath}", e)
            false
        } finally {
            // 메모리 누수 방지 — Bitmap 즉시 회수
            bitmap?.recycle()
        }
    }

    companion object {
        private const val TAG = "ThumbGen"

        /** 기본 너비 400px (Planning P1, 5:7 비율) */
        const val DEFAULT_WIDTH: Int = 400

        /** 기본 높이 560px (Planning P1, 5:7 비율) */
        const val DEFAULT_HEIGHT: Int = 560

        /** 기본 WEBP 품질 85 (Planning P3, 시각 품질 vs 디스크 균형) */
        const val DEFAULT_WEBP_QUALITY: Int = 85
    }
}
