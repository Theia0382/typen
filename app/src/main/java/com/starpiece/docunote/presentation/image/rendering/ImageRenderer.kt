package com.starpiece.docunote.presentation.image.rendering

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.Log
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.image.ImageByteSourceResolver
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.presentation.image.cache.ImageBitmapCache
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.util.CanvasTransformHelper
import com.starpiece.docunote.presentation.rendering.util.HandleRenderer
// DOCUNOTE-157 Stage 7 (UDQ-7=A): v2 sub-renderer interface 와의 동명 충돌 회피.
//   본 클래스는 `com.starpiece.docunote.presentation.image.rendering.ImageRenderer` 다.
//   v2 sub-renderer interface 는 `com.starpiece.docunote.presentation.rendering.ImageRenderer` —
//   import alias 로 명시 분리하여 본 클래스가 동명 interface 를 implement 한다.
import com.starpiece.docunote.presentation.rendering.ImageRenderer as V2ImageRenderer

/**
 * Canvas 기반 이미지 렌더러
 *
 * [ImageElement]를 Android Canvas에 렌더링합니다.
 * [CanvasTransformHelper.withElementTransform]를 사용하여 이동/회전/스케일 변환을 적용합니다.
 *
 * 렌더링 경로:
 * 1. [ImageBitmapCache]에서 Bitmap 조회 (Base64 -> Bitmap 디코딩 + LRU 캐시)
 * 2. EMU 좌표 -> Pixel 좌표 변환
 * 3. [CanvasTransformHelper.withElementTransform]으로 transform 적용
 * 4. [Canvas.drawBitmap]으로 렌더링
 *
 * 패턴 참조: [ShapeRenderer][com.starpiece.docunote.presentation.shape.rendering.ShapeRenderer]
 * - Paint 풀링 (GC 압력 제거)
 * - [CanvasTransformHelper] 공유 유틸리티 사용
 * - 편집 핸들 렌더링 ([HandlePosition] 기반)
 *
 * @property imageBitmapCache Bitmap 캐시 (생성자 주입)
 * @property dpi 화면 DPI (EMU -> Pixel 변환용)
 *
 * @see ImageElement
 * @see ImageBitmapCache
 * @see CanvasTransformHelper
 * @see com.starpiece.docunote.presentation.shape.rendering.ShapeRenderer
 */
class ImageRenderer(
    private val imageBitmapCache: ImageBitmapCache,
    private val dpi: Float,
    /**
     * Image byte 조회기 — DOCUNOTE-158 Iteration 13 Stage 5 (RC-IMAGE-7, UDQ_ITER13-8 = C).
     *
     * [renderImageElement] 안 [ImageBitmapCache.get] 의 `byteSource` lambda 가 본 resolver 의
     * [ImageByteSourceResolver.resolveBytes] 를 호출하여 referenceKey → raw byte → Bitmap 디코딩
     * path 를 결선합니다 (DIP 정합 — Domain interface 의존).
     *
     * default 는 [ImageByteSourceResolver.EMPTY] — 호환 fallback (placeholder 만 표시) 영역.
     * 정상 wire 시점에는 [com.starpiece.docunote.data.image.MediaBytesStore] singleton 인스턴스가
     * DI 로 주입됩니다.
     */
    private val imageByteSourceResolver: ImageByteSourceResolver = ImageByteSourceResolver.EMPTY
) : V2ImageRenderer {

    /**
     * v2 [V2ImageRenderer] interface method (DOCUNOTE-157 Stage 7 wire).
     *
     * # 책임 (Renderer spec v0.1 §11.3)
     *
     * Page-First Domain Model v2 의 [ImageElement] 를 page-local 좌표계 안에서 단일 책임으로
     * 렌더링한다. 호출자 ([com.starpiece.docunote.presentation.rendering.DefaultPageRenderer])
     * 는 본 메서드 호출 전 [Canvas] 좌표계를 page-local origin 으로 정렬해 둔다.
     *
     * # 알고리즘 — module-internal 캡슐화 보존 (UDQ-6 = C)
     *
     * 본 메서드는 기존 [renderImageElement] 의 알고리즘 (Bitmap 디코딩 + Transform 적용 +
     * placeholder fallback) 을 그대로 위임 호출한다.
     *
     * # mediaContext 흡수 (Renderer spec v0.1 §3.2 / §11.4)
     *
     * Stage 7 영역에서는 본 클래스의 `dpi` 필드 (생성자 주입) 와 [RenderMediaContext.dpi] 가
     * 동일함을 가정한다. DI Module 에서 매체별 DPI 가 정확히 주입되도록 wire 한다.
     *
     * @param canvas 렌더링 대상 [Canvas]. 호출자가 page-local 좌표계로 정렬한 상태.
     * @param element 렌더링할 [ImageElement] (media reference / anchor / size).
     * @param mediaContext 매체별 DPI / 색상 공간 / target context.
     */
    override fun render(
        canvas: Canvas,
        element: ImageElement,
        mediaContext: RenderMediaContext
    ) {
        // 기존 v1 알고리즘 (Bitmap 디코딩 + Transform + placeholder) 위임 — 알고리즘 동등.
        renderImageElement(canvas, element)
    }


    companion object {
        private const val TAG = "ImageRenderer"

        // ─────────────────────────────────────────────────────────────────────
        // 이미지 placeholder 시각 SSoT (DOCUNOTE-146 Stage 10, D10 + B8 + B9)
        //
        // ImageRenderer 가 Bitmap 디코딩 실패 시 placeholder 로 그리는 회색 박스 + X
        // 표시의 시각적 표현을 단일 진실 공급원으로 응집.
        //
        // # BackgroundRenderer.companion 과의 의미 분리
        //
        // - PLACEHOLDER_STROKE_COLOR_HEX (#CCCCCC) 는
        //   [com.starpiece.docunote.presentation.rendering.BackgroundRenderer.SHADOW_COLOR_HEX]
        //   와 hex 값이 우연히 일치하지만 의미 분류가 다르다:
        //   * BackgroundRenderer.SHADOW_COLOR_HEX = 페이지 그림자 (페이지 도메인)
        //   * ImageRenderer.PLACEHOLDER_STROKE_COLOR_HEX = 디코딩 실패 fallback (이미지 도메인)
        // - 향후 한쪽 도메인의 색상 정책이 변경되어도 다른 도메인에 영향 0
        //   (의미적 결합 차단)
        //
        // # UDQ-1 패턴 미러링 (DOCUNOTE-146 Stage 6 결정 계승)
        //
        // BackgroundRenderer.companion 에서 색상 / 치수 SSoT 를 응집한 정책을 본
        // 위치에서도 동일 패턴 적용 — 모든 Renderer 의 SSoT 위치 정책 통일.
        //
        // # 정책
        //
        // - **하드코딩 금지**: 직접 hex 리터럴 / strokeWidth magic 사용 시
        //   Code Review 차단. 본 const 를 통해서만 참조.
        // - **단일 변경점**: placeholder 시각 변경 시 본 companion 1 곳만 수정.
        // - **변경 시 영향**: ImageElement 디코딩 실패 시 화면 / 썸네일 / PDF Export
        //   모두 동일 표시.
        //
        // # 호출처
        //
        // - [ImageRenderer.placeholderFillPaint] (Paint 초기화)
        // - [ImageRenderer.placeholderStrokePaint] (Paint 초기화)
        // ─────────────────────────────────────────────────────────────────────

        /**
         * 이미지 placeholder 채우기 색상 (hex)
         *
         * Bitmap 디코딩 실패 시 placeholder 박스 내부 채우기 (밝은 회색).
         */
        const val PLACEHOLDER_FILL_COLOR_HEX = "#F0F0F0"

        /**
         * 이미지 placeholder 테두리 / X 표시 색상 (hex)
         *
         * Bitmap 디코딩 실패 시 placeholder 박스 외곽선 + 내부 X 표시 (회색).
         *
         * # 의미 분리 (DOCUNOTE-146 Stage 10)
         *
         * BackgroundRenderer.SHADOW_COLOR_HEX 와 hex 우연 일치하나 의미 분류 다름.
         * 페이지 그림자 도메인과 이미지 placeholder 도메인의 시각적 응집은 우연이며
         * 향후 한쪽이 변경되어도 다른 쪽 영향 0.
         */
        const val PLACEHOLDER_STROKE_COLOR_HEX = "#CCCCCC"

        /**
         * 이미지 placeholder 테두리 / X 표시 stroke 두께 (px)
         */
        const val PLACEHOLDER_STROKE_WIDTH_PX = 2f
    }

    // ========== Paint 풀링 (GC 압력 제거) ==========

    /**
     * 이미지 렌더링용 Paint (재사용)
     *
     * [Canvas.drawBitmap]에 사용됩니다.
     * 필터링과 안티앨리어싱을 활성화합니다.
     */
    private val bitmapPaint = Paint().apply {
        isAntiAlias = true
        isFilterBitmap = true
    }

    /**
     * 편집 핸들 렌더러 (공유 유틸리티)
     *
     * 핸들 Paint 풀링과 렌더링 로직을 HandleRenderer에 위임합니다.
     * ShapeRenderer, ImageRenderer 등 SelectableElement를 렌더링하는 모든 곳에서
     * 동일한 핸들 스타일을 보장합니다.
     *
     * @see HandleRenderer
     */
    private val handleRenderer = HandleRenderer()

    /**
     * 디코딩 실패 시 플레이스홀더 Paint
     *
     * Bitmap 디코딩에 실패한 경우 회색 배경과 X 표시를 그립니다.
     */
    private val placeholderFillPaint = Paint().apply {
        isAntiAlias = true
        // DOCUNOTE-146 Stage 10 (D10 + B8): 색상 SSoT (PLACEHOLDER_FILL_COLOR_HEX) 사용.
        color = Color.parseColor(PLACEHOLDER_FILL_COLOR_HEX)
        style = Paint.Style.FILL
    }

    private val placeholderStrokePaint = Paint().apply {
        isAntiAlias = true
        // DOCUNOTE-146 Stage 10 (D10 + B9): 색상 / strokeWidth SSoT 사용.
        color = Color.parseColor(PLACEHOLDER_STROKE_COLOR_HEX)
        style = Paint.Style.STROKE
        strokeWidth = PLACEHOLDER_STROKE_WIDTH_PX
    }

    /**
     * 재사용 가능한 RectF (GC 압력 제거)
     *
     * drawBitmap의 dst 파라미터로 사용됩니다.
     * 매 렌더링 호출마다 새 인스턴스를 생성하지 않습니다.
     */
    private val dstRect = RectF()

    // ========== 공개 API: 이미지 렌더링 ==========

    /**
     * 단일 이미지 요소 렌더링 (RenderingPipeline에서 호출)
     *
     * 호출 경로:
     *   Compose TextLayer(Z=0) -> nativeCanvas
     *   -> RenderingPipeline.renderDocumentOnlyWithTransform()
     *   -> renderImageLayer() -> 본 메서드
     *
     * Canvas Transform은 RenderingPipeline이 이미 적용한 상태입니다.
     *
     * 렌더링 순서:
     * 1. Bitmap 캐시 조회/디코딩
     * 2. EMU -> Pixel 좌표 변환
     * 3. [CanvasTransformHelper.withElementTransform]으로 transform 적용
     * 4. [Canvas.drawBitmap] 또는 플레이스홀더 렌더링
     *
     * @param canvas Android Canvas (nativeCanvas)
     * @param element 렌더링할 ImageElement
     */
    fun renderImageElement(canvas: Canvas, element: ImageElement) {
        // DOCUNOTE-158 Iteration 13 Stage 5 (RC-IMAGE-7, UDQ_ITER13-8 = C):
        //   v2 [ImageElement] 의 `referenceKey` (`.dnote` v2.1 §6.6.4 의 `media/img-{uuid}.{ext}`)
        //   를 [imageBitmapCache] 에 query — cache miss 시 byteSource lambda 가
        //   [imageByteSourceResolver] 를 통해 raw byte 를 lookup. byte null 시 placeholder
        //   fallback (호환 영역).
        //
        //   DIP 정합 — Domain Layer 의 [ImageByteSourceResolver] interface 만 의존 (구현체
        //   [com.starpiece.docunote.data.image.MediaBytesStore] 는 Data Layer SSoT singleton).

        // EMU → Pixel 좌표 변환은 v2 RectEMU 와 호환 (필드명 변경 없음).
        // NOTE: RectEMU.left/top/right/bottom(Long) → emuToPixel(Int) 호환을 위한 .toInt() 임시 변환 (Stage 2 영역에서 emuToPixel(Long) 격상 시 자연 해소).
        val left = CoordinateSystem.emuToPixel(element.bounds.left.toInt(), dpi)
        val top = CoordinateSystem.emuToPixel(element.bounds.top.toInt(), dpi)
        val right = CoordinateSystem.emuToPixel(element.bounds.right.toInt(), dpi)
        val bottom = CoordinateSystem.emuToPixel(element.bounds.bottom.toInt(), dpi)
        dstRect.set(left, top, right, bottom)

        // Stage 5 (RC-IMAGE-7) — Bitmap 캐시 조회. byteSource lambda 가 cache miss 시에만
        // resolver 를 호출 (cache hit 시 0회 호출). lambda 가 null 반환 시 cache 도 null 반환
        // → placeholder fallback.
        val bitmap = imageBitmapCache.get(element.referenceKey) {
            imageByteSourceResolver.resolveBytes(element.referenceKey)
        }

        // Transform 적용 후 Bitmap drawBitmap 또는 placeholder 렌더링.
        CanvasTransformHelper.withElementTransform(
            canvas = canvas,
            transform = element.transform,
            boundsEMU = element.bounds,
            dpi = dpi
        ) {
            if (bitmap != null) {
                canvas.drawBitmap(bitmap, null, dstRect, bitmapPaint)
            } else {
                renderPlaceholder(canvas, dstRect)
            }
        }

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "renderImageElement: id=${element.id.raw}, " +
                "bounds=(${element.bounds.left},${element.bounds.top}," +
                "${element.bounds.right},${element.bounds.bottom}), " +
                "referenceKey=${element.referenceKey}, " +
                "bitmap=${bitmap?.let { "${it.width}x${it.height}" } ?: "null (placeholder)"}")
        }
    }

    /**
     * 복수 이미지 일괄 렌더링
     *
     * 여러 ImageElement를 순회하며 렌더링합니다.
     * RenderingPipeline의 renderImageLayer()에서 호출됩니다.
     *
     * @param canvas Android Canvas (nativeCanvas)
     * @param elements 렌더링할 ImageElement 리스트
     */
    fun renderAll(canvas: Canvas, elements: List<ImageElement>) {
        if (elements.isEmpty()) return

        for (element in elements) {
            renderImageElement(canvas, element)
        }

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "renderAll: rendered ${elements.size} images")
        }
    }

    // ========== 공개 API: 편집 핸들 렌더링 ==========

    /**
     * 선택된 이미지의 편집 핸들 렌더링
     *
     * 각 핸들은 흰색 채우기 + 파란색 테두리의 원으로 표시됩니다.
     * 핸들 위치는 [com.starpiece.docunote.domain.layout.model.HandlePosition.boundsHandlePositions]
     * 에서 EMU 좌표로 계산되며, [HandleRenderer] 가 EMU → Pixel 변환 후 렌더합니다.
     *
     * # DOCUNOTE-158 Iteration 13 Stage 4 — RC-IMAGE-6 회복
     *
     * Page-First Domain Model v2 의 [ImageElement] 는 v1 [com.starpiece.docunote.domain.layout.model.SelectableElement]
     * 인터페이스 구현을 폐기 (Stage 6 commit 04aa5b4) 하였습니다. 본 Stage 4 에서
     * [HandleRenderer.renderHandles] 의 v2-호환 신규 오버로드 (`bounds + transform` 직접 path)
     * 에 위임하여 Pre-144 정합 (8 ResizeHandle + 1 RotationHandle — UDQ_ITER13-6 = A) 의
     * SSoT DRY 위임 path 를 회복합니다.
     *
     * # Shape / Image 통합 SSoT (D_ITER13-3 = α)
     *
     * 본 위임은 [com.starpiece.docunote.presentation.shape.rendering.ShapeRenderer.renderHandles]
     * 와 동일 path 를 통해 동일 핸들 시각 (흰색 채우기 + 파란색 테두리 원) 을 보장합니다.
     *
     * @param canvas Android Canvas (nativeCanvas)
     * @param element 선택된 [ImageElement]
     *
     * @see HandleRenderer.renderHandles
     * @see com.starpiece.docunote.domain.layout.model.HandlePosition.boundsHandlePositions
     */
    fun renderHandles(canvas: Canvas, element: ImageElement) {
        // Iter 13 Stage 4 (RC-IMAGE-6) — HandleRenderer 위임 (Pre-144 정합)
        handleRenderer.renderHandles(
            canvas = canvas,
            bounds = element.bounds,
            transform = element.transform,
            dpi = dpi
        )
    }

    // ========== 캐시 위임 ==========

    /**
     * 특정 이미지의 캐시 무효화
     *
     * 이미지 변경 시 호출하여 다음 렌더링에서 Bitmap을 재디코딩합니다.
     *
     * @param imageId ImageElement의 ID
     */
    fun invalidateCache(imageId: String) {
        imageBitmapCache.invalidate(imageId)
    }

    /**
     * 전체 캐시 초기화
     */
    fun clearCache() {
        imageBitmapCache.clear()
    }

    /**
     * 리소스 정리
     *
     * Renderer 사용 종료 시 호출합니다.
     * Bitmap 캐시를 해제합니다.
     */
    fun cleanup() {
        imageBitmapCache.cleanup()
        handleRenderer.cleanup()
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "cleanup: resources released")
        }
    }

    // ========== Private 헬퍼 ==========

    /**
     * 플레이스홀더 렌더링
     *
     * Bitmap 디코딩 실패 시 회색 배경에 X 표시를 그립니다.
     * 사용자에게 이미지가 로드되지 않았음을 시각적으로 알립니다.
     *
     * @param canvas Android Canvas
     * @param rect 이미지 영역 (Pixel 좌표)
     */
    private fun renderPlaceholder(canvas: Canvas, rect: RectF) {
        // 회색 배경
        canvas.drawRect(rect, placeholderFillPaint)
        // 테두리
        canvas.drawRect(rect, placeholderStrokePaint)
        // X 표시 (대각선 2개)
        canvas.drawLine(rect.left, rect.top, rect.right, rect.bottom, placeholderStrokePaint)
        canvas.drawLine(rect.right, rect.top, rect.left, rect.bottom, placeholderStrokePaint)
    }
}
