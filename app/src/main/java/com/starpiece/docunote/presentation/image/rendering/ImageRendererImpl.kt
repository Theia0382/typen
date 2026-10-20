package com.starpiece.docunote.presentation.image.rendering

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import com.starpiece.docunote.application.viewmodel.element.CropRotationDrag
import com.starpiece.docunote.application.viewmodel.element.ImageCropGeometry
import com.starpiece.docunote.application.viewmodel.element.SourcePlacement
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.image.model.isAlignedToImageAxes
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.Vec2
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.PointEMU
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
import com.starpiece.docunote.presentation.rendering.CropDim
import com.starpiece.docunote.presentation.rendering.ResolvedCropChrome
import com.starpiece.docunote.presentation.rendering.ResolvedHandleChrome
import com.starpiece.docunote.presentation.rendering.util.CanvasTransformHelper
import com.starpiece.docunote.presentation.rendering.util.DimOverlay
import com.starpiece.docunote.presentation.rendering.util.HandleRenderer
import com.starpiece.docunote.presentation.rendering.util.LinePaintConfigurator
// 동일 패키지 안 단순명 `ImageRenderer` 는 sub-renderer interface 만 점유한다.
//   `Interface + InterfaceImpl` 패턴 (TextRendererImpl / BackgroundRendererImpl) 을 따른다.
import com.starpiece.docunote.presentation.rendering.ImageRenderer
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToLong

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
 *    non-null 시 crop rect 로 clip 하고 source rect 배치 행렬 아래 crop rect 근처 부분 비트맵만 — null 이면 전체 소스)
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
        // crop 미리보기 시각 SSoT
        //
        // [renderCropPreview] 가 그리는 crop rect 외곽선 / crop 마크 / 마크 뒤 원의 색을 응집한다. 편집 전용
        // 경로이므로 committed 렌더(Editor / PDF / Thumbnail) 에는 영향이 없다. 두께 · 길이 · 반지름은 화면
        // 상수(dp)라 색 · 형태만 여기 두고, 수치는 [ResolvedCropChrome] 이 표시 시점 배율로 역보정해 매 호출
        // 주입한다. 두 단계 dim 의 색은 화면 dim 정의(테마 — `DimLevel`)에서 호출자가 해상해 [CropDim] 으로 넘긴다.
        // ─────────────────────────────────────────────────────────────────────

        /**
         * crop rect outline 색상 (ARGB) — 흰색 실선. dim 위에서 crop 경계를 강조한다.
         */
        const val CROP_OUTLINE_COLOR_ARGB = 0xFFFFFFFF.toInt()

        /**
         * crop 마크 뒤 원 색상 (ARGB) — 흰색 alpha 0.6. 어두운 이미지 · dim 위에서 검정 마크가 묻히지 않게 한다.
         */
        const val CROP_MARK_BACKDROP_COLOR_ARGB = 0x99FFFFFF.toInt()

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

    /** crop 미리보기 두 단계 dim 그리기 (재사용). */
    private val dimOverlay = DimOverlay()

    /** 2단계 dim 바깥 사각형 경로 (재사용). */
    private val strongDimOuterPath = Path()

    /** 2단계 dim 의 구멍 — source rect 다각형, 호출 Canvas 좌표 (재사용). */
    private val sourcePolygonCanvasPath = Path()
    private val strongDimHoles = listOf(sourcePolygonCanvasPath)

    /** 1단계 dim 바깥 — source rect 다각형, element 로컬 px (재사용). */
    private val sourcePolygonLocalPath = Path()

    /** 1단계 dim 의 구멍 — crop rect 사각형 (재사용). */
    private val cropRectHolePath = Path()
    private val lightDimHoles = listOf(cropRectHolePath)

    /** crop 마크 뒤 흰 반투명 원 Paint (재사용). */
    private val cropMarkBackdropPaint = Paint().apply {
        isAntiAlias = true
        color = CROP_MARK_BACKDROP_COLOR_ARGB
        style = Paint.Style.FILL
    }

    /** 비트맵 픽셀 → element 로컬 px 행렬 (재사용) — [bitmapToLocal]. */
    private val sourceMatrix = Matrix()

    /** [sourceMatrix] 값 버퍼 (재사용). */
    private val sourceMatrixValues = FloatArray(9)

    /** element 로컬 px → 호출 Canvas 좌표 행렬 (재사용) — crop 미리보기의 source rect 밖 dim. */
    private val elementMatrix = Matrix()

    /** committed crop 렌더의 부분 비트맵 src (재사용). */
    private val cropSrcRect = Rect()

    /** [cropSrcRect] 의 Float 판 — source 배치 행렬 아래 비트맵 픽셀 좌표 그대로의 dst (재사용). */
    private val cropSrcRectF = RectF()

    /** source rect 네 꼭짓점 — element 로컬 px (`x0, y0, …`) (재사용). */
    private val sourceCornersLocal = FloatArray(8)

    /** source rect 네 꼭짓점 — 호출 Canvas 좌표 (재사용). */
    private val sourceCornersCanvas = FloatArray(8)

    /**
     * crop rect outline Paint (재사용) — 흰색 실선 사각형. 두께는 화면 상수라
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
     * 4. [Canvas.drawBitmap] 또는 플레이스홀더 렌더링 — crop non-null 시 [drawCropped](crop rect clip · source 배치
     *    행렬 · crop rect 근처 부분 비트맵), null 이면 전체 소스를 bounds 에. 3 committed 인스턴스(Editor/PDF/Thumbnail)가
     *    동일 코드로 공유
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

        // Transform pivot 은 crop rect 중심(element.bounds.center)이다. crop 이미지의 회전/스케일이 crop rect 중심을
        // 돌아 편집 미리보기([renderCropPreview])·핸들([renderHandles])·hit 판정과 정합해 커밋 순간 점프가 없다.
        // withElementTransform 이 boundsEMU.center 를 pivot 으로 쓰므로 boundsEMU 에 element.bounds 를 넘긴다. crop==null
        // 이면 bounds 가 곧 source rect 라 무-crop 무회귀. draw 대상 dstRect 도 crop rect(bounds)이다.

        // Transform 적용 후 Bitmap drawBitmap 또는 placeholder 렌더링.
        CanvasTransformHelper.withElementTransform(
            canvas = canvas,
            transform = element.transform,
            boundsEMU = element.bounds,
            dpi = dpi
        ) {
            if (bitmap != null) {
                // crop 단일 지점 (SSoT). crop == null 이면 전체 소스를 dstRect 에 그린다 (무-crop 무회귀).
                // crop != null 이면 축 정렬이든 crop rect 가 source 에 대해 돌았든 한 경로([drawCropped])다 — 0° 경계에서 경로가 바뀌어
                // 그림이 튀지 않는다. 이 지점을 Editor / PDF / Thumbnail 3 committed 인스턴스가 동일 클래스 코드로
                // 공유하므로 crop 시각 결과가 3 경로에 자동 전파된다.
                val crop = element.style.crop
                if (crop == null) {
                    canvas.drawBitmap(bitmap, null, dstRect, bitmapPaint)
                } else {
                    drawCropped(canvas, bitmap, ImageCropGeometry.sourcePlacement(element.bounds, crop), element.bounds, dpi)
                }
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
     * 에 위임하여 선택 핸들의 SSoT DRY 위임 path 를 사용합니다.
     *
     * # 기운 crop
     *
     * crop rect 가 이미지 축에 나란하지 않으면(`ImageCrop?.isAlignedToImageAxes` 거짓) 변 중점 4 핸들을 그리지 않는다 —
     * 꼭짓점 4 + 회전만. 한 축 리사이즈가 이미지를 전단하기 때문이며, 판정(`ElementTransformController.findHandleAt`)이 같은
     * 술어로 같은 집합을 고른다.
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
        // 핸들 위치·선택 테두리·transform pivot 모두 crop rect(element.bounds) 기준이다 — committed 본체 렌더
        // ([renderImageElement])와 동일 pivot 이라 본체·핸들이 정합한다. crop==null 이면 bounds 가 곧 source rect 라
        // 무-crop 무회귀.
        handleRenderer.renderHandles(
            canvas = canvas,
            bounds = element.bounds,
            transform = element.transform,
            dpi = mediaContext.dpi,
            chrome = chrome,
            includeEdgeMidpoints = element.style.crop.isAlignedToImageAxes()
        )
    }

    // ========== 공개 API: crop 미리보기 ==========

    /**
     * [ImageRenderer] interface method — crop 모드 미리보기 렌더링 (편집 화면 전용 경로).
     *
     * 그리는 순서 · 좌표 공간은 [ImageRenderer.renderCropPreview]. source rect 는
     * [ImageCropGeometry.sourcePlacement] 로 구하고, 이미지 원본은 committed 렌더와 같은 source 배치 행렬([bitmapToLocal])로
     * 그린다 — crop rect 를 놓는 순간(커밋) 본체가 움직이지 않는다.
     *
     * 2단계 dim 만 element 변환 블록 밖에서 그린다 — 바깥 사각형이 호출 Canvas 좌표라, source rect 다각형을
     * [CanvasTransformHelper.elementMatrix] 로 같은 좌표에 옮겨 구멍으로 뚫는다. 나머지는 committed 렌더와 같은
     * [CanvasTransformHelper.withElementTransform] 블록 안이다.
     *
     * @param canvas 렌더링 대상 [Canvas]. 호출자가 page-local 좌표계로 정렬한 상태.
     * @param element crop 모드의 [ImageElement].
     * @param mediaContext 매체 문맥 — EMU→Pixel 변환은 그 [RenderMediaContext.dpi](committed [render] 와 같은 출처).
     * @param cropChrome 표시 시점 배율로 역보정된 crop rect 외곽선 · crop 마크 시각 규격.
     * @param handleChrome 표시 시점 배율로 역보정된 회전 핸들 원 · 오프셋 규격.
     * @param dim 두 단계 dim 의 바깥 사각형과 색.
     * @param rotationDrag 회전 핸들을 끄는 동안의 표시 입력 — 끌지 않으면 null.
     */
    override fun renderCropPreview(
        canvas: Canvas,
        element: ImageElement,
        mediaContext: RenderMediaContext,
        cropChrome: ResolvedCropChrome,
        handleChrome: ResolvedHandleChrome,
        dim: CropDim,
        rotationDrag: CropRotationDrag?
    ) {
        val dpi = mediaContext.dpi
        // outline 두께는 화면 상수라 호출마다 주입값으로 재설정한다(색·style 은 필드 초기화 시점 고정).
        cropOutlinePaint.strokeWidth = cropChrome.outlineStrokeWidthPx

        val source = ImageCropGeometry.sourcePlacement(element.bounds, element.style.crop)
        // Bitmap 캐시 조회 (committed 렌더와 동일 해석 지점 [resolveBitmap] 재사용 — 중복 디코딩 0).
        val bitmap = resolveBitmap(element, mediaContext)

        // source rect 네 꼭짓점(TL · TR · BR · BL) — element 로컬 px, 그리고 element 변환을 거친 호출 Canvas 좌표.
        putSourceCornerLocal(0, source.map(0.0, 0.0), dpi)
        putSourceCornerLocal(1, source.map(1.0, 0.0), dpi)
        putSourceCornerLocal(2, source.map(1.0, 1.0), dpi)
        putSourceCornerLocal(3, source.map(0.0, 1.0), dpi)
        CanvasTransformHelper.elementMatrix(element.transform, element.bounds, dpi, elementMatrix)
            .mapPoints(sourceCornersCanvas, sourceCornersLocal)

        // 1. 2단계 dim — source rect 밖.
        DimOverlay.rectPath(dim.outerPx.left, dim.outerPx.top, dim.outerPx.right, dim.outerPx.bottom, strongDimOuterPath)
        DimOverlay.polygonPath(sourceCornersCanvas, sourcePolygonCanvasPath)
        dimOverlay.draw(canvas, strongDimOuterPath, strongDimHoles, dim.strongArgb)

        val cLeft = CoordinateSystem.emuToPixel(element.bounds.left, dpi)
        val cTop = CoordinateSystem.emuToPixel(element.bounds.top, dpi)
        val cRight = CoordinateSystem.emuToPixel(element.bounds.right, dpi)
        val cBottom = CoordinateSystem.emuToPixel(element.bounds.bottom, dpi)

        // 편집 중 transform pivot 은 crop rect 중심(element.bounds.center)이다. crop 마크 drag · crop rect 이동으로 crop rect
        // 중심이 움직이면 rebuildCropped 가 그 이동분을 ephemeral offset 에 담으므로, pivot 이동을 offset 이 정확히 상쇄해
        // 비-항등(scale≠1 / rot≠0) transform 이미지 본체가 crop rect 조정 중에도 정지한다. hit 역변환
        // (ImageElementRebuilder.inverseTransformPoint, bounds 중심)·committed 렌더도 동일 bounds 중심이라 마크·본체·hit
        // 판정이 정합한다.
        CanvasTransformHelper.withElementTransform(
            canvas = canvas,
            transform = element.transform,
            boundsEMU = element.bounds,
            dpi = dpi
        ) {
            // 2. 이미지 원본 전체 — source rect 에.
            if (bitmap != null) {
                canvas.save()
                canvas.concat(bitmapToLocal(source, bitmap.width, bitmap.height, dpi))
                canvas.drawBitmap(bitmap, 0f, 0f, bitmapPaint)
                canvas.restore()
            }
            // 3. 1단계 dim — source rect 안 · crop rect 밖.
            DimOverlay.polygonPath(sourceCornersLocal, sourcePolygonLocalPath)
            DimOverlay.rectPath(cLeft, cTop, cRight, cBottom, cropRectHolePath)
            dimOverlay.draw(canvas, sourcePolygonLocalPath, lightDimHoles, dim.lightArgb)
            // 4. crop rect outline · crop 마크(뒤 원 포함).
            canvas.drawRect(cLeft, cTop, cRight, cBottom, cropOutlinePaint)
            drawCropHandles(canvas, element.bounds, cropChrome, dpi)
            // 5. 회전 핸들 원.
            val rotationHandle = rotationHandlePoint(element.bounds, handleChrome.rotationHandleOffsetEmu, rotationDrag)
            handleRenderer.renderHandleCircle(
                canvas,
                CoordinateSystem.emuToPixel(rotationHandle.x, dpi),
                CoordinateSystem.emuToPixel(rotationHandle.y, dpi),
                handleChrome
            )
        }
    }

    /**
     * crop 모드 회전 핸들 자리 — 끌지 않으면 crop rect 상단 중앙 위([HandlePosition.rotationHandlePosition], 판정과 같은 점),
     * 끄는 동안은 grab 반지름 자리([HandlePosition.rotationHandleWhileDragging]). 둘 다 element 로컬 점이고 화면의 회전은
     * element 변환이 준다(자르기 모드 회전은 crop rect 를 돌려 element 회전을 바꾼다).
     */
    private fun rotationHandlePoint(cropRect: RectEMU, offsetEmu: Long, drag: CropRotationDrag?): PointEMU =
        if (drag == null) {
            HandlePosition.rotationHandlePosition(cropRect, offsetEmu)
        } else {
            HandlePosition.rotationHandleWhileDragging(
                center = PointEMU(cropRect.centerX, cropRect.centerY),
                grabHalfHeightEmu = drag.grabHalfHeightEmu,
                rotationHandleOffsetEmu = offsetEmu
            )
        }

    /**
     * crop 마크 — [HandlePosition.cropHandlePositions] 8방향 각 위치에 흰 반투명 원을 깔고 그 위에 검정 마크를 그린다.
     *
     * 코너(부호 둘 다 non-zero)는 두 변 방향 안쪽으로 뻗는 L 자, 변 중앙은 해당 변에 정렬된 단일
     * bar 로 그려 resize 핸들(흰 채우기 + 파란 테두리 원)과 시각을 구분한다 (Word 식 마커).
     *
     * @param cropChrome 표시 시점 배율로 역보정된 마크 길이·두께 · 뒤 원 반지름 시각 규격.
     */
    private fun drawCropHandles(canvas: Canvas, cropRect: RectEMU, cropChrome: ResolvedCropChrome, dpi: Float) {
        val handles = HandlePosition.cropHandlePositions(cropRect)
        val half = cropChrome.markThicknessPx / 2f
        val len = cropChrome.markLengthPx
        val edgeHalf = cropChrome.edgeMarkLengthPx / 2f
        for ((_, point) in handles) {
            canvas.drawCircle(
                CoordinateSystem.emuToPixel(point.x, dpi),
                CoordinateSystem.emuToPixel(point.y, dpi),
                cropChrome.markBackdropRadiusPx,
                cropMarkBackdropPaint
            )
        }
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
                sx == 0 -> // 상/하 변 중앙 — 수평 bar(원 지름 길이).
                    canvas.drawRect(px - edgeHalf, py - half, px + edgeHalf, py + half, cropHandlePaint)
                else -> // 좌/우 변 중앙 (sy == 0) — 수직 bar(원 지름 길이).
                    canvas.drawRect(px - half, py - edgeHalf, px + half, py + edgeHalf, cropHandlePaint)
            }
        }
    }

    // ========== Private 헬퍼 ==========

    /**
     * committed crop 그리기 — 축 정렬 crop 이든 crop rect 가 source 에 대해 돈 crop 이든 한 경로다. 호출자가 element 변환을
     * 건 블록 안에서 부른다.
     *
     * 1. crop rect([dstRect] — [bounds] 의 px)로 clip.
     * 2. source 배치 행렬([bitmapToLocal] — 비트맵 픽셀 → element 로컬 px)을 건다.
     * 3. crop rect 가 덮는 비트맵 픽셀의 축 정렬 범위([cropSourceRect])만 그 자리에 그린다 — 넘기는 부분 비트맵이 crop 범위
     *    근처로 묶여, PDF 에 실리는 이미지 데이터가 원본 전체가 아니다.
     *
     * @param canvas element 변환이 걸린 Canvas.
     * @param bitmap 그릴 비트맵(원본 또는 LOD — 행렬이 실제 크기를 쓴다).
     * @param source source rect 배치.
     * @param bounds crop rect(EMU) — [dstRect] 에 px 로 들어 있다.
     * @param dpi 매체 DPI.
     */
    private fun drawCropped(canvas: Canvas, bitmap: Bitmap, source: SourcePlacement, bounds: RectEMU, dpi: Float) {
        cropSourceRect(source, bounds, bitmap.width, bitmap.height)
        cropSrcRectF.set(cropSrcRect)
        canvas.save()
        canvas.clipRect(dstRect)
        canvas.concat(bitmapToLocal(source, bitmap.width, bitmap.height, dpi))
        canvas.drawBitmap(bitmap, cropSrcRect, cropSrcRectF, bitmapPaint)
        canvas.restore()
    }

    /**
     * 비트맵 픽셀 (u, v) → element 로컬 px 행렬 — source 분율 `(u / 폭, v / 높이)` 를 [source] 배치로 보낸 점의 px.
     *
     * 값은 재사용 행렬 [sourceMatrix] 에 담아 돌려준다(다음 호출이 덮어쓴다). EMU → px 는 [CoordinateSystem.emuToPixel] 하나로
     * 한다(배치 값을 정수 EMU 로 반올림 — 1 EMU 는 화면 px 의 1/1000 아래).
     */
    private fun bitmapToLocal(source: SourcePlacement, bitmapWidth: Int, bitmapHeight: Int, dpi: Float): Matrix {
        fun px(emu: Double): Float = CoordinateSystem.emuToPixel(emu.roundToLong(), dpi)
        sourceMatrixValues[Matrix.MSCALE_X] = px(source.xAxis.x) / bitmapWidth
        sourceMatrixValues[Matrix.MSKEW_X] = px(source.yAxis.x) / bitmapHeight
        sourceMatrixValues[Matrix.MTRANS_X] = px(source.origin.x)
        sourceMatrixValues[Matrix.MSKEW_Y] = px(source.xAxis.y) / bitmapWidth
        sourceMatrixValues[Matrix.MSCALE_Y] = px(source.yAxis.y) / bitmapHeight
        sourceMatrixValues[Matrix.MTRANS_Y] = px(source.origin.y)
        sourceMatrixValues[Matrix.MPERSP_0] = 0f
        sourceMatrixValues[Matrix.MPERSP_1] = 0f
        sourceMatrixValues[Matrix.MPERSP_2] = 1f
        sourceMatrix.setValues(sourceMatrixValues)
        return sourceMatrix
    }

    /**
     * crop rect [bounds] 가 덮는 비트맵 픽셀의 축 정렬 범위를 [cropSrcRect] 에 담는다 — crop rect 네 꼭짓점의 source 분율
     * ([SourcePlacement.inverse])에 비트맵 크기를 곱해 바깥으로 반올림한다(floor · ceil).
     *
     * `[0, 폭] × [0, 높이]` 로 clamp 하고 최소 1px 을 남긴다 — [Canvas.drawBitmap] src 는 폭 · 높이 0 을 받지 않는다. 덮임
     * 계약(꼭짓점이 `[0, 1]²` 안)을 지키는 crop 에서는 clamp 가 부동소수 잡음만 자른다.
     */
    private fun cropSourceRect(source: SourcePlacement, bounds: RectEMU, bitmapWidth: Int, bitmapHeight: Int) {
        val tl = source.inverse(Vec2(bounds.left.toDouble(), bounds.top.toDouble()))
        val tr = source.inverse(Vec2(bounds.right.toDouble(), bounds.top.toDouble()))
        val br = source.inverse(Vec2(bounds.right.toDouble(), bounds.bottom.toDouble()))
        val bl = source.inverse(Vec2(bounds.left.toDouble(), bounds.bottom.toDouble()))
        val minS = minOf(minOf(tl.x, tr.x), minOf(br.x, bl.x))
        val maxS = maxOf(maxOf(tl.x, tr.x), maxOf(br.x, bl.x))
        val minT = minOf(minOf(tl.y, tr.y), minOf(br.y, bl.y))
        val maxT = maxOf(maxOf(tl.y, tr.y), maxOf(br.y, bl.y))
        val left = floor(minS * bitmapWidth).toInt().coerceIn(0, bitmapWidth - 1)
        val top = floor(minT * bitmapHeight).toInt().coerceIn(0, bitmapHeight - 1)
        val right = ceil(maxS * bitmapWidth).toInt().coerceIn(left + 1, bitmapWidth)
        val bottom = ceil(maxT * bitmapHeight).toInt().coerceIn(top + 1, bitmapHeight)
        cropSrcRect.set(left, top, right, bottom)
    }

    /** source 꼭짓점 [index](TL · TR · BR · BL 순)를 element 로컬 px 로 [sourceCornersLocal] 에 둔다. */
    private fun putSourceCornerLocal(index: Int, corner: Vec2, dpi: Float) {
        sourceCornersLocal[2 * index] = CoordinateSystem.emuToPixel(corner.x.roundToLong(), dpi)
        sourceCornersLocal[2 * index + 1] = CoordinateSystem.emuToPixel(corner.y.roundToLong(), dpi)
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
