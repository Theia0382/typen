package com.starpiece.docunote.presentation.image.rendering

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.util.Log
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.image.ImageByteSourceResolver
import com.starpiece.docunote.domain.image.model.ImageCrop
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.presentation.image.cache.ImageBitmapCache
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.util.CanvasTransformHelper
import com.starpiece.docunote.presentation.rendering.util.HandleRenderer
import com.starpiece.docunote.presentation.rendering.util.LinePaintConfigurator
// 동일 패키지 안 단순명 `ImageRenderer` 는 sub-renderer interface 만 점유한다.
//   `Interface + InterfaceImpl` 패턴 (TextRendererImpl / BackgroundRendererImpl) 을 따른다.
import com.starpiece.docunote.presentation.rendering.ImageRenderer
import kotlin.math.roundToInt

/**
 * Canvas 기반 이미지 렌더러
 *
 * [ImageElement]를 Android Canvas에 렌더링합니다.
 * [CanvasTransformHelper.withElementTransform]를 사용하여 이동/회전/스케일 변환을 적용합니다.
 *
 * 렌더링 경로:
 * 1. [ImageBitmapCache]에서 Bitmap 조회 (referenceKey -> raw byte -> Bitmap 디코딩 + LRU 캐시)
 * 2. EMU 좌표 -> Pixel 좌표 변환
 * 3. [CanvasTransformHelper.withElementTransform]으로 transform 적용
 * 4. [Canvas.drawBitmap]으로 렌더링 ([com.starpiece.docunote.domain.image.model.ImageStyle.crop]
 *    non-null 시 소스 픽셀 src [Rect] 로 부분영역만 clip — null 이면 전체 소스)
 * 5. 사용자 테두리 렌더링 ([com.starpiece.docunote.domain.image.model.ImageStyle.border]
 *    non-null 시 — [LinePaintConfigurator] 로 Paint 구성 후 [Canvas.drawRect])
 *
 * 패턴 참조: [ShapeRendererImpl][com.starpiece.docunote.presentation.shape.rendering.ShapeRendererImpl]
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
 * @see com.starpiece.docunote.presentation.shape.rendering.ShapeRendererImpl
 */
class ImageRendererImpl(
    private val imageBitmapCache: ImageBitmapCache,
    private val dpi: Float,
    /**
     * Image byte 조회기.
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
) : ImageRenderer {

    /**
     * [ImageRenderer] interface method.
     *
     * # 책임 (Renderer spec v0.1 §11.3)
     *
     * Page-First Domain Model 의 [ImageElement] 를 page-local 좌표계 안에서 단일 책임으로
     * 렌더링한다. 호출자 ([com.starpiece.docunote.presentation.rendering.DefaultPageRenderer])
     * 는 본 메서드 호출 전 [Canvas] 좌표계를 page-local origin 으로 정렬해 둔다.
     *
     * # 알고리즘 — module-internal 캡슐화 보존
     *
     * 본 메서드는 기존 [renderImageElement] 의 알고리즘 (Bitmap 디코딩 + Transform 적용 +
     * placeholder fallback) 을 그대로 위임 호출한다.
     *
     * # mediaContext 흡수 (Renderer spec v0.1 §3.2 / §11.4)
     *
     * 본 클래스의 `dpi` 필드 (생성자 주입) 와 [RenderMediaContext.dpi] 가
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
        // Bitmap 디코딩 + Transform + placeholder 알고리즘에 위임한다.
        renderImageElement(canvas, element)
    }


    companion object {
        private const val TAG = "ImageRendererImpl"

        // ─────────────────────────────────────────────────────────────────────
        // 이미지 placeholder 시각 SSoT
        //
        // ImageRendererImpl 가 Bitmap 디코딩 실패 시 placeholder 로 그리는 회색 박스 + X
        // 표시의 시각적 표현을 단일 진실 공급원으로 응집.
        //
        // # BackgroundRenderer.companion 과의 의미 분리
        //
        // - PLACEHOLDER_STROKE_COLOR_HEX (#CCCCCC) 는
        //   [com.starpiece.docunote.presentation.rendering.BackgroundRenderer.SHADOW_COLOR_HEX]
        //   와 hex 값이 우연히 일치하지만 의미 분류가 다르다:
        //   * BackgroundRenderer.SHADOW_COLOR_HEX = 페이지 그림자 (페이지 도메인)
        //   * ImageRendererImpl.PLACEHOLDER_STROKE_COLOR_HEX = 디코딩 실패 fallback (이미지 도메인)
        // - 향후 한쪽 도메인의 색상 정책이 변경되어도 다른 도메인에 영향 0
        //   (의미적 결합 차단)
        //
        // # 패턴 미러링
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
        // - [ImageRendererImpl.placeholderFillPaint] (Paint 초기화)
        // - [ImageRendererImpl.placeholderStrokePaint] (Paint 초기화)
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
         * # 의미 분리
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
     * ShapeRendererImpl, ImageRendererImpl 등 선택/변환 가능한 요소를 렌더링하는 모든 곳에서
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
        // 색상 SSoT (PLACEHOLDER_FILL_COLOR_HEX) 사용.
        color = Color.parseColor(PLACEHOLDER_FILL_COLOR_HEX)
        style = Paint.Style.FILL
    }

    private val placeholderStrokePaint = Paint().apply {
        isAntiAlias = true
        // 색상 / strokeWidth SSoT 사용.
        color = Color.parseColor(PLACEHOLDER_STROKE_COLOR_HEX)
        style = Paint.Style.STROKE
        strokeWidth = PLACEHOLDER_STROKE_WIDTH_PX
    }

    /**
     * 영구 테두리 Paint (재사용)
     *
     * [com.starpiece.docunote.domain.image.model.ImageStyle.border] 가 non-null 인
     * 이미지의 사용자 테두리 렌더링에 사용됩니다. per-element 속성
     * (color / strokeWidth / cap / join / pathEffect)은 매 호출
     * [LinePaintConfigurator.configure] 가 전부 재설정하므로 element 간 속성 누수가
     * 구조적으로 차단됩니다. `style` (STROKE) / `isAntiAlias` 는 본 초기화 고정이며
     * configure 가 건드리지 않습니다 (호출측 소유 계약).
     */
    private val borderPaint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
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
     *   RenderingPipeline.renderPage() (PDF / Bitmap 매체) 또는 renderViewport() (화면 viewport)
     *   -> DefaultPageRenderer.render() -> renderOverlays()
     *   -> ImageRenderer.render() -> 본 메서드
     *
     * Canvas Transform은 RenderingPipeline이 이미 적용한 상태입니다.
     *
     * 렌더링 순서:
     * 1. Bitmap 캐시 조회/디코딩
     * 2. EMU -> Pixel 좌표 변환
     * 3. [CanvasTransformHelper.withElementTransform]으로 transform 적용
     * 4. [Canvas.drawBitmap] 또는 플레이스홀더 렌더링
     * 5. 사용자 테두리 ([com.starpiece.docunote.domain.image.model.ImageStyle.border]
     *    non-null 시) — drawBitmap 직후 [borderPaint] 로 [Canvas.drawRect].
     *    플레이스홀더 경로에는 적용하지 않음 (오류 진단 시각과 스타일 비결합).
     *
     * @param canvas Android Canvas (nativeCanvas)
     * @param element 렌더링할 ImageElement
     */
    private fun renderImageElement(canvas: Canvas, element: ImageElement) {
        // [ImageElement] 의 `referenceKey` (`.dnote` v2.7 §6.6.4 의 `media/img-{uuid}.{ext}`)
        //   를 [imageBitmapCache] 에 query — cache miss 시 byteSource lambda 가
        //   [imageByteSourceResolver] 를 통해 raw byte 를 lookup. byte null 시 placeholder
        //   fallback (호환 영역).
        //
        //   DIP 정합 — Domain Layer 의 [ImageByteSourceResolver] interface 만 의존 (구현체
        //   [com.starpiece.docunote.data.image.MediaBytesStore] 는 Data Layer SSoT singleton).

        // EMU → Pixel 좌표 변환은 RectEMU 와 호환 (필드명 변경 없음).
        //   emuToPixel(Long) 시그니처와 RectEMU(Long) 동형 호출.
        val left = CoordinateSystem.emuToPixel(element.bounds.left, dpi)
        val top = CoordinateSystem.emuToPixel(element.bounds.top, dpi)
        val right = CoordinateSystem.emuToPixel(element.bounds.right, dpi)
        val bottom = CoordinateSystem.emuToPixel(element.bounds.bottom, dpi)
        dstRect.set(left, top, right, bottom)

        // Bitmap 캐시 조회. byteSource lambda 가 cache miss 시에만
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
                // crop 단일 clip 지점 (SSoT). crop == null 이면 src == null fast path 로
                // 전체 소스를 그린다 (무-crop 무회귀). crop != null 이면 정규화 분율을
                // 소스 픽셀 src Rect 로 사상해 부분영역만 dstRect 에 그린다. 이 유일한
                // drawBitmap 지점을 Editor / PDF / Thumbnail 3 committed 인스턴스가
                // 동일 클래스 코드로 공유하므로 crop 시각 결과가 3 경로에 자동 전파된다.
                val src: Rect? = element.style.crop?.let {
                    cropToSrcRect(it, bitmap.width, bitmap.height)
                }
                canvas.drawBitmap(bitmap, src, dstRect, bitmapPaint)
                // 사용자 테두리 — drawBitmap 직후 이미지 위에 그린다 (테두리 의미 정합).
                // withElementTransform 블록 내부라 회전된 이미지의 테두리가 자동 회전 정합.
                // STROKE drawRect 는 stroke 중심 정렬 (Shape 외곽선 / HandleRenderer 와 동일 거동).
                // 두께는 pt -> pointToPixel(생성자 주입 dpi) — LinePaintConfigurator 가 단일
                // 변환 지점 (매체 DPI 동등성: Editor / PDF / Thumbnail / ephemeral 공유 본문).
                element.style.border?.let { border ->
                    LinePaintConfigurator.configure(borderPaint, border, dpi)
                    canvas.drawRect(dstRect, borderPaint)
                }
            } else {
                // placeholder (디코딩 실패 진단 시각)에는 스타일을 적용하지 않는다.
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

    // ========== 공개 API: 편집 핸들 렌더링 ==========

    /**
     * 선택된 이미지의 편집 핸들 렌더링
     *
     * 각 핸들은 흰색 채우기 + 파란색 테두리의 원으로 표시됩니다.
     * 핸들 위치는 [com.starpiece.docunote.domain.layout.model.HandlePosition.boundsHandlePositions]
     * 에서 EMU 좌표로 계산되며, [HandleRenderer] 가 EMU → Pixel 변환 후 렌더합니다.
     *
     * # 핸들 렌더링 위임
     *
     * Page-First Domain Model 의 [ImageElement] 는 `bounds` / `transform` 필드를
     * 직접 노출하므로, 본 메서드에서
     * [HandleRenderer.renderHandles] 의 호환 신규 오버로드 (`bounds + transform` 직접 path)
     * 에 위임하여 8 ResizeHandle + 1 RotationHandle 의
     * SSoT DRY 위임 path 를 사용합니다.
     *
     * # Shape / Image 통합 SSoT
     *
     * 본 위임은 [com.starpiece.docunote.presentation.shape.rendering.ShapeRendererImpl.renderHandles]
     * 와 동일 path 를 통해 동일 핸들 시각 (흰색 채우기 + 파란색 테두리 원) 을 보장합니다.
     *
     * @param canvas Android Canvas (nativeCanvas)
     * @param element 선택된 [ImageElement]
     *
     * @see HandleRenderer.renderHandles
     * @see com.starpiece.docunote.domain.layout.model.HandlePosition.boundsHandlePositions
     */
    override fun renderHandles(canvas: Canvas, element: ImageElement) {
        // HandleRenderer 위임
        handleRenderer.renderHandles(
            canvas = canvas,
            bounds = element.bounds,
            transform = element.transform,
            dpi = dpi
        )
    }

    // ========== Private 헬퍼 ==========

    /**
     * crop 정규화 분율 → 소스 비트맵 픽셀 src [Rect] (렌더 단일 clip 산식).
     *
     * [com.starpiece.docunote.domain.image.model.ImageStyle.crop] 의 정규화 분율(0..1,
     * 소스-bitmap-local)을 소스 비트맵 픽셀 좌표 Rect 로 사상한다. presentation 유일의 crop
     * 산식이며 [renderImageElement] 의 단일 [Canvas.drawBitmap] 지점에서만 호출된다.
     *
     * # 사상 정책
     * - **반올림**: `round(분율 × dim)` — 각 경계를 최근접 정수 픽셀로.
     * - **clamp**: `left ∈ [0, w-1]`, `top ∈ [0, h-1]`, `right ∈ [left+1, w]`,
     *   `bottom ∈ [top+1, h]` — 소스 범위 밖 malformed 분율(생산자 clamp 이전 값 / 구버전
     *   .dnote)이 들어와도 유효 픽셀 Rect 를 보장.
     * - **최소 1px**: `right > left && bottom > top` 을 clamp 로 강제 — [Canvas.drawBitmap]
     *   src 는 degenerate(폭/높이 0) Rect 를 허용하지 않으므로 최소 1px window 를 확보.
     *
     * @param crop 정규화 분율 crop 영역.
     * @param bitmapWidth 소스 비트맵 픽셀 폭 (>0).
     * @param bitmapHeight 소스 비트맵 픽셀 높이 (>0).
     * @return 소스 픽셀 좌표 src [Rect] (right > left, bottom > top 보장).
     */
    private fun cropToSrcRect(crop: ImageCrop, bitmapWidth: Int, bitmapHeight: Int): Rect {
        val left = (crop.left * bitmapWidth).roundToInt().coerceIn(0, bitmapWidth - 1)
        val top = (crop.top * bitmapHeight).roundToInt().coerceIn(0, bitmapHeight - 1)
        val right = (crop.right * bitmapWidth).roundToInt().coerceIn(left + 1, bitmapWidth)
        val bottom = (crop.bottom * bitmapHeight).roundToInt().coerceIn(top + 1, bitmapHeight)
        return Rect(left, top, right, bottom)
    }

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
