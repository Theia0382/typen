package com.starpiece.docunote.presentation.image.rendering

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.starpiece.docunote.application.viewmodel.element.ImageCropGeometry
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.image.model.ImageCrop
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.image.cache.ImageBitmapCache
import com.starpiece.docunote.presentation.image.cache.ImageDecodeOutOfMemoryException
import com.starpiece.docunote.presentation.image.cache.ScreenOriginal
import com.starpiece.docunote.domain.document.body.BodyUnavailableException
import com.starpiece.docunote.domain.document.body.ImageLod
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.allowsLod
import com.starpiece.docunote.presentation.rendering.decodesOriginalOffDraw
import com.starpiece.docunote.presentation.rendering.drawsPlaceholderOnOutOfMemory
import com.starpiece.docunote.presentation.rendering.ResolvedCropChrome
import com.starpiece.docunote.presentation.rendering.ResolvedHandleChrome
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
 * 1. [ImageBitmapCache]에서 Bitmap 조회 (원본 키 -> 원본 바이트 -> Bitmap 디코딩 + 캐시. 화면은 원본 비트맵을 그리기 밖
 *    작업자에서 디코드하고 준비 전이나 원본이 메모리에 없으면 LOD 를 그린다. PDF · 썸네일은 그 자리에서 원본을 디코드하고,
 *    원본이 없으면 실패한다)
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
 *
 * DPI 는 생성 인자로 받지 않는다 — 진입점마다 매체 문맥([RenderMediaContext.dpi])에서 읽는다(화면 · PDF ·
 * 썸네일이 같은 클래스를 쓰고, 한 프레임의 dpi 출처가 매체 문맥 하나다).
 *
 * @see ImageElement
 * @see ImageBitmapCache
 * @see CanvasTransformHelper
 * @see com.starpiece.docunote.presentation.shape.rendering.ShapeRendererImpl
 */
class ImageRendererImpl(
    private val imageBitmapCache: ImageBitmapCache
) : ImageRenderer {

    /**
     * [ImageRenderer] interface method.
     *
     * # 책임 (Renderer spec §11.3)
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
     * # mediaContext 흡수 (Renderer spec §3.2 / §11.4)
     *
     * 픽셀 환산 · 테두리 두께는 [RenderMediaContext.dpi] 하나로 한다.
     *
     * @param canvas 렌더링 대상 [Canvas]. 호출자가 page-local 좌표계로 정렬한 상태.
     * @param element 렌더링할 [ImageElement] (원본 키 / LOD / anchor / size).
     * @param mediaContext 매체별 DPI / 색상 공간 / target / 원본 본문 조회.
     */
    override fun render(
        canvas: Canvas,
        element: ImageElement,
        mediaContext: RenderMediaContext
    ) {
        // Bitmap 디코딩 + Transform + placeholder 알고리즘에 위임한다.
        renderImageElement(canvas, element, mediaContext)
    }


    companion object {
        // ─────────────────────────────────────────────────────────────────────
        // 이미지 placeholder 시각 SSoT
        //
        // ImageRendererImpl 가 Bitmap 디코딩 실패 시 placeholder 로 그리는 회색 박스 + X
        // 표시의 시각적 표현을 단일 진실 공급원으로 응집.
        //
        // # 페이지 그림자 색과의 의미 분리
        //
        // PLACEHOLDER_STROKE_COLOR_HEX (#CCCCCC) 는 편집 화면의 페이지 그림자 색
        // ([com.starpiece.docunote.presentation.compose.screens.layers.PageChromeStyle.SHADOW_COLOR])
        // 과 값이 같지만 의미가 다르다 — placeholder 는 문서 렌더(모든 매체)의 대체 표시이고, 페이지
        // 그림자는 화면 전용 표시 효과다. 한쪽 값을 바꿔도 다른 쪽은 따라가지 않는다.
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
         * Bitmap 디코딩 실패 시 placeholder 박스 외곽선 + 내부 X 표시 (회색). 화면 전용 페이지 그림자 색과
         * 값이 같지만 의미가 달라 서로 따라가지 않는다(위 블록 주석).
         */
        const val PLACEHOLDER_STROKE_COLOR_HEX = "#CCCCCC"

        /**
         * 이미지 placeholder 테두리 / X 표시 stroke 두께 (px)
         */
        const val PLACEHOLDER_STROKE_WIDTH_PX = 2f

        // ─────────────────────────────────────────────────────────────────────
        // crop 편집-중 프리뷰 시각 SSoT
        //
        // [renderCropPreview] 가 그리는 dim overlay / crop 창 outline / crop 조정 핸들의
        // 시각 표현을 단일 진실 공급원으로 응집한다. 편집 전용 경로이므로 committed 렌더
        // (Editor / PDF / Thumbnail) 에는 영향이 없다. outline 두께·마커 길이·두께는 화면
        // 상수(dp)라 색·형태만 여기 두고, 수치는 [ResolvedCropChrome] 이 표시 시점 배율로
        // 역보정해 매 호출 주입한다.
        // ─────────────────────────────────────────────────────────────────────

        /**
         * crop 프리뷰 dim overlay 색상 (ARGB) — crop 창 밖(full source 안) 영역을 어둡게.
         *
         * 반투명 검정(alpha ≈ 50%)으로 crop 될 영역과 유지될 영역을 시각 구분한다.
         */
        const val CROP_DIM_COLOR_ARGB = 0x80000000.toInt()

        /**
         * crop 창 outline 색상 (ARGB) — 흰색 실선. dim 위에서 crop 경계를 강조한다.
         */
        const val CROP_OUTLINE_COLOR_ARGB = 0xFFFFFFFF.toInt()

        /**
         * crop 조정 핸들 색상 (ARGB) — 검정 마커. resize 핸들(흰 채우기 + 파란 테두리 원)과
         * 시각을 구분한다 (Word 식 코너/변 마커).
         */
        const val CROP_HANDLE_COLOR_ARGB = 0xFF000000.toInt()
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

    // ========== crop 편집-중 프리뷰 Paint 풀링 (GC 압력 제거) ==========

    /**
     * crop 프리뷰 dim overlay Paint (재사용) — crop 창 밖 영역을 반투명 검정으로 덮는다.
     */
    private val cropDimPaint = Paint().apply {
        isAntiAlias = false
        color = CROP_DIM_COLOR_ARGB
        style = Paint.Style.FILL
    }

    /**
     * crop 창 outline Paint (재사용) — 흰색 실선 사각형. 두께는 화면 상수라
     * [renderCropPreview] 호출마다 주입된 `cropChrome` 값으로 재설정한다.
     */
    private val cropOutlinePaint = Paint().apply {
        isAntiAlias = true
        color = CROP_OUTLINE_COLOR_ARGB
        style = Paint.Style.STROKE
    }

    /**
     * crop 조정 핸들 Paint (재사용) — 검정 채우기 마커 (resize 핸들과 시각 구분).
     */
    private val cropHandlePaint = Paint().apply {
        isAntiAlias = true
        color = CROP_HANDLE_COLOR_ARGB
        style = Paint.Style.FILL
    }

    // ========== 공개 API: 이미지 렌더링 ==========

    /**
     * bitmap 해석 단일 지점(SSoT) — [element] 의 원본을 [RenderMediaContext.bodies] 에서 찾아 [imageBitmapCache] 를
     * 조회한다.
     *
     * - 화면([decodesOriginalOffDraw]): 원본이 있으면 기다리지 않는 조회([ImageBitmapCache.screenOriginal])다 — 원본
     *   비트맵이 준비됐으면 원본, 준비 전이면 디코드를 작업자에 요청하고 그 element 의 LOD 를 그린다(준비되면 캐시의 준비
     *   신호로 다시 그린다). 요청은 문맥의 원본 조회([RenderMediaContext.bodies] — 편집 ViewModel 의 원본 조회)를 세션 표지로
     *   싣는다 — 그 세션이 해제되면 캐시가 그 요청을 버린다. 원본이 손상 · 미지원 형식으로 확정됐으면 null(placeholder).
     *   원본이 없으면 LOD.
     * - PDF · 썸네일: 원본을 그 자리에서 디코드한다([ImageBitmapCache.get]). 원본이 없으면 [BodyUnavailableException]
     *   (그 매체는 언제나 원본).
     *
     * LOD 는 그 자리에서 디코드한다(긴 변 [ImageLod.MAX_DIMENSION] 이하라 짧다). 디코딩에 실패하거나 LOD 가
     * [ImageLod.Undecodable] 이면 null → placeholder fallback.
     *
     * 그 자리에서 한 디코드 · 축소가 메모리 부족이면([ImageDecodeOutOfMemoryException]) 매체에 따라 다르다
     * ([drawsPlaceholderOnOutOfMemory]) — 화면(LOD 디코드)은 null(placeholder, 다음 그리기에서 다시 디코딩)이고, 원본으로만
     * 그리는 PDF · 썸네일은 예외를 그대로 던져 그 출력을 실패로 돌린다(대체 표시를 담은 출력물을 내지 않는다). 화면 원본
     * 디코드의 메모리 부족은 작업자가 받아 기억하지 않으므로 여기 오지 않는다 — 화면은 LOD 를 계속 그린다.
     *
     * committed 렌더([renderImageElement])와 crop 편집 프리뷰([renderCropPreview])가 동일 캐시를
     * 공유해 중복 디코딩 0 을 보장하며, bitmap 해석 idiom 이 한 곳에만 존재하도록 한다(DRY/SSoT).
     */
    private fun resolveBitmap(element: ImageElement, mediaContext: RenderMediaContext): Bitmap? {
        val body = mediaContext.bodies.peek(element.body)
        return try {
            when {
                body != null && mediaContext.target.decodesOriginalOffDraw ->
                    when (val original = imageBitmapCache.screenOriginal(element.body, body, mediaContext.bodies)) {
                        is ScreenOriginal.Ready -> original.bitmap
                        ScreenOriginal.Pending -> lodBitmap(element)
                        ScreenOriginal.Undecodable -> null
                    }
                body != null -> imageBitmapCache.get(element.body, body)
                !mediaContext.target.allowsLod -> throw BodyUnavailableException(element.body.raw)
                else -> lodBitmap(element)
            }
        } catch (e: ImageDecodeOutOfMemoryException) {
            if (mediaContext.target.drawsPlaceholderOnOutOfMemory) null else throw e
        }
    }

    /**
     * [element] 의 LOD 비트맵 — 그 자리에서 디코드한다. LOD 가 [ImageLod.Undecodable] 이면 null. 원본은 있는데 비트맵이
     * 준비 전이고 LOD 가 [ImageLod.Undecodable] 이면 준비될 때까지 placeholder 다 — LOD 부호기가 원본을 디코드하지 못해
     * 만든 표지라 원본도 대개 손상(그러면 [ScreenOriginal.Undecodable] 로 확정)이다.
     */
    private fun lodBitmap(element: ImageElement): Bitmap? = when (val lod = element.lod) {
        is ImageLod.Encoded -> imageBitmapCache.getLod(element.body, lod)
        ImageLod.Undecodable -> null
    }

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
     * 1. Bitmap 해석 ([resolveBitmap] — 매체에 따라 원본 · LOD, 해석 실패 시 플레이스홀더)
     * 2. EMU -> Pixel 좌표 변환
     * 3. [CanvasTransformHelper.withElementTransform]으로 transform 적용
     * 4. [Canvas.drawBitmap] 또는 플레이스홀더 렌더링 — crop non-null 시 정규화 분율을 소스 픽셀
     *    src Rect 로 사상해 부분영역만 그리고 (crop null 이면 src=null 로 전체 소스), 3 committed
     *    인스턴스(Editor/PDF/Thumbnail)가 동일 코드로 공유
     * 5. 사용자 테두리 ([com.starpiece.docunote.domain.image.model.ImageStyle.border]
     *    non-null 시) — drawBitmap 직후 [borderPaint] 로 [Canvas.drawRect].
     *    플레이스홀더 경로에는 적용하지 않음 (오류 진단 시각과 스타일 비결합).
     *
     * @param canvas Android Canvas (nativeCanvas)
     * @param element 렌더링할 ImageElement
     */
    private fun renderImageElement(canvas: Canvas, element: ImageElement, mediaContext: RenderMediaContext) {
        val dpi = mediaContext.dpi
        // EMU → Pixel 좌표 변환은 RectEMU 와 호환 (필드명 변경 없음).
        //   emuToPixel(Long) 시그니처와 RectEMU(Long) 동형 호출.
        val left = CoordinateSystem.emuToPixel(element.bounds.left, dpi)
        val top = CoordinateSystem.emuToPixel(element.bounds.top, dpi)
        val right = CoordinateSystem.emuToPixel(element.bounds.right, dpi)
        val bottom = CoordinateSystem.emuToPixel(element.bounds.bottom, dpi)
        dstRect.set(left, top, right, bottom)

        // Bitmap 캐시 조회 (단일 해석 지점 SSoT — [resolveBitmap]).
        val bitmap = resolveBitmap(element, mediaContext)

        // Transform pivot 은 가시 crop-window 중심(element.bounds.center)이다. crop 이미지의
        // 회전/스케일이 가시 crop-window 중심을 돌아 편집 프리뷰([renderCropPreview])·핸들
        // ([renderHandles])·hit 판정과 정합해 커밋 순간 점프가 없다. withElementTransform 이
        // boundsEMU.center 를 pivot 으로 쓰므로 boundsEMU 에 element.bounds 를 넘긴다. crop==null 이면
        // bounds 가 곧 full frame 이라 무-crop 무회귀. draw 대상 dstRect 도 crop window(bounds)이다.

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
                // 두께는 pt -> pointToPixel(매체 문맥 dpi) — LinePaintConfigurator 가 단일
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
     * @param chrome 표시 시점 배율로 역보정된 핸들·테두리 시각 규격.
     * @param mediaContext 매체 문맥 — 핸들 위치의 픽셀 환산은 그 [RenderMediaContext.dpi].
     *
     * @see HandleRenderer.renderHandles
     * @see com.starpiece.docunote.domain.layout.model.HandlePosition.boundsHandlePositions
     */
    override fun renderHandles(
        canvas: Canvas,
        element: ImageElement,
        chrome: ResolvedHandleChrome,
        mediaContext: RenderMediaContext
    ) {
        // 핸들 위치·선택 테두리·transform pivot 모두 가시 crop-window 중심(element.bounds) 기준이다 —
        // committed 본체 렌더([renderImageElement])와 동일 pivot 이라 본체·핸들이 정합한다. crop==null
        // 이면 bounds 가 곧 full frame 이라 무-crop 무회귀.
        handleRenderer.renderHandles(
            canvas = canvas,
            bounds = element.bounds,
            transform = element.transform,
            dpi = mediaContext.dpi,
            chrome = chrome
        )
    }

    // ========== 공개 API: crop 편집-중 프리뷰 ==========

    /**
     * [ImageRenderer] interface method — crop 편집-중 프리뷰 렌더링 (편집 전용 경로).
     *
     * committed [renderImageElement] 는 잘린 부분영역만 그리지만, crop 편집 중에는 전체 소스를
     * 보여주며 crop 창을 조정해야 하므로 divergent 한 프리뷰를 그린다. committed draw 경로와
     * 시그니처는 변경하지 않는다 (SRP).
     *
     * # 렌더 구성
     * 1. full-source frame `F` 를 [ImageCropGeometry.uncrop] 로 역산 (재편집 시 committed
     *    `bounds` 는 잘린 부분영역이므로 소스 전체 프레임 복원). crop == null 이면 `bounds` == `F`.
     * 2. full bitmap (src == null) 을 `F` 에 그린다.
     * 3. `F` 안·crop 창(= `bounds`) 밖 영역을 반투명 dim overlay 로 덮는다.
     * 4. crop 창 outline + crop 조정 핸들 (resize 핸들과 시각 구분) 을 그린다.
     *
     * 모든 draw 는 committed draw 와 동일한 [CanvasTransformHelper.withElementTransform] 블록
     * 안에서 수행되어, 회전/스케일된 이미지의 crop 편집에서도 프리뷰가 committed·핸들 hit 판정
     * 공간과 정합한다.
     *
     * @param canvas 렌더링 대상 [Canvas]. 호출자가 page-local 좌표계로 정렬한 상태.
     * @param element crop 편집 중인 ephemeral [ImageElement].
     * @param mediaContext 매체 문맥 — EMU→Pixel 변환은 그 [RenderMediaContext.dpi](committed [render] 와
     *                     같은 출처).
     * @param cropChrome 표시 시점 배율로 역보정된 crop outline·조정 핸들 마커의 시각 규격.
     */
    override fun renderCropPreview(
        canvas: Canvas,
        element: ImageElement,
        mediaContext: RenderMediaContext,
        cropChrome: ResolvedCropChrome
    ) {
        val dpi = mediaContext.dpi
        // outline 두께는 화면 상수라 호출마다 주입값으로 재설정한다(색·style 은 필드 초기화 시점 고정).
        cropOutlinePaint.strokeWidth = cropChrome.outlineStrokeWidthPx

        // full-source frame F 역산 — committed bounds + crop 분율 → 소스 전체 가상 프레임.
        val frame = ImageCropGeometry.uncrop(element.bounds, element.style.crop)

        // Bitmap 캐시 조회 (committed 렌더와 동일 해석 지점 [resolveBitmap] 재사용 — 중복 디코딩 0).
        val bitmap = resolveBitmap(element, mediaContext)

        // F(pixel) — full source draw 대상.
        val fLeft = CoordinateSystem.emuToPixel(frame.left, dpi)
        val fTop = CoordinateSystem.emuToPixel(frame.top, dpi)
        val fRight = CoordinateSystem.emuToPixel(frame.right, dpi)
        val fBottom = CoordinateSystem.emuToPixel(frame.bottom, dpi)

        // crop 창(pixel) = 현 crop window (= element.bounds).
        val cLeft = CoordinateSystem.emuToPixel(element.bounds.left, dpi)
        val cTop = CoordinateSystem.emuToPixel(element.bounds.top, dpi)
        val cRight = CoordinateSystem.emuToPixel(element.bounds.right, dpi)
        val cBottom = CoordinateSystem.emuToPixel(element.bounds.bottom, dpi)

        // 편집-중 transform pivot 은 가시 crop-window 중심(element.bounds.center)이다. withElementTransform
        // 이 boundsEMU.center 를 pivot 으로 쓰므로 boundsEMU 에 element.bounds 를 넘긴다. crop 핸들 drag 로
        // crop 창 중심이 이동하면 rebuildCropped 가 그 이동분 δ 를 ephemeral offset 에 baking 하므로,
        // pivot 이동을 offset 이 정확히 상쇄해 비-항등(scale≠1 / rot≠0) transform 이미지 본체가 crop 창
        // 이동 중에도 정지한다(자기완결 ephemeral). hit 역변환(ImageElementRebuilder.inverseTransformPoint,
        // bounds 중심)·committed 렌더도 동일 bounds 중심이라 핸들 마커·본체·hit 판정이 정합한다. full
        // source 는 여전히 F(frame)에 그린다.
        CanvasTransformHelper.withElementTransform(
            canvas = canvas,
            transform = element.transform,
            boundsEMU = element.bounds,
            dpi = dpi
        ) {
            if (bitmap != null) {
                // full source (src == null) 를 F 에 그린다 — committed crop clip 미사용.
                dstRect.set(fLeft, fTop, fRight, fBottom)
                canvas.drawBitmap(bitmap, null, dstRect, bitmapPaint)
            }
            // F 안·crop 창 밖 영역 dim overlay (4 band).
            drawCropDim(canvas, fLeft, fTop, fRight, fBottom, cLeft, cTop, cRight, cBottom)
            // crop 창 outline.
            canvas.drawRect(cLeft, cTop, cRight, cBottom, cropOutlinePaint)
            // crop 조정 핸들 (Word 식 코너/변 마커).
            drawCropHandles(canvas, element.bounds, cropChrome, dpi)
        }
    }

    /**
     * crop 프리뷰 dim overlay — full-source frame `F` 안·crop 창 밖 영역을 4 band 로 덮는다.
     *
     * 각 band 는 폭/높이가 양수일 때만 그린다 (crop 창이 `F` 경계에 붙은 변은 dim 없음).
     * 좌/우 band 는 상/하 band 와 겹치지 않도록 crop 창의 세로 범위(`cTop`..`cBottom`)로 제한한다.
     */
    private fun drawCropDim(
        canvas: Canvas,
        fLeft: Float, fTop: Float, fRight: Float, fBottom: Float,
        cLeft: Float, cTop: Float, cRight: Float, cBottom: Float
    ) {
        if (cTop > fTop) canvas.drawRect(fLeft, fTop, fRight, cTop, cropDimPaint)          // top band
        if (fBottom > cBottom) canvas.drawRect(fLeft, cBottom, fRight, fBottom, cropDimPaint) // bottom band
        if (cLeft > fLeft) canvas.drawRect(fLeft, cTop, cLeft, cBottom, cropDimPaint)       // left band
        if (fRight > cRight) canvas.drawRect(cRight, cTop, fRight, cBottom, cropDimPaint)    // right band
    }

    /**
     * crop 조정 핸들 마커 — [HandlePosition.cropHandlePositions] 8방향 각 위치에 검정 마커를 그린다.
     *
     * 코너(부호 둘 다 non-zero)는 두 변 방향 안쪽으로 뻗는 L 자, 변 중앙은 해당 변에 정렬된 단일
     * bar 로 그려 resize 핸들(흰 채우기 + 파란 테두리 원)과 시각을 구분한다 (Word 식 마커).
     *
     * @param cropChrome 표시 시점 배율로 역보정된 마커 길이·두께 시각 규격.
     */
    private fun drawCropHandles(canvas: Canvas, cropRect: RectEMU, cropChrome: ResolvedCropChrome, dpi: Float) {
        val handles = HandlePosition.cropHandlePositions(cropRect)
        val half = cropChrome.markThicknessPx / 2f
        val len = cropChrome.markLengthPx
        for ((handle, point) in handles) {
            val px = CoordinateSystem.emuToPixel(point.x, dpi)
            val py = CoordinateSystem.emuToPixel(point.y, dpi)
            val sx = handle.deltaXSign
            val sy = handle.deltaYSign
            when {
                sx != 0 && sy != 0 -> {
                    // 코너 — 두 변 방향 안쪽으로 뻗는 L 자.
                    val hx2 = px - sx * len
                    canvas.drawRect(minOf(px, hx2), py - half, maxOf(px, hx2), py + half, cropHandlePaint)
                    val vy2 = py - sy * len
                    canvas.drawRect(px - half, minOf(py, vy2), px + half, maxOf(py, vy2), cropHandlePaint)
                }
                sx == 0 -> // 상/하 변 중앙 — 수평 bar.
                    canvas.drawRect(px - len / 2f, py - half, px + len / 2f, py + half, cropHandlePaint)
                else -> // 좌/우 변 중앙 (sy == 0) — 수직 bar.
                    canvas.drawRect(px - half, py - len / 2f, px + half, py + len / 2f, cropHandlePaint)
            }
        }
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
