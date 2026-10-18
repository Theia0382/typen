package com.starpiece.docunote.presentation.shape.rendering

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.LruCache
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.shape.model.FillStyle
import com.starpiece.docunote.domain.shape.model.FillType
import com.starpiece.docunote.domain.shape.model.LineStyle
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.ResolvedHandleChrome
import com.starpiece.docunote.presentation.rendering.util.CanvasTransformHelper
import com.starpiece.docunote.presentation.rendering.util.HandleRenderer
import com.starpiece.docunote.presentation.rendering.util.LinePaintConfigurator
import java.lang.ref.WeakReference
// 동일 패키지 안 단순명 `ShapeRenderer` 는 sub-renderer interface 만 점유한다.
//   `Interface + InterfaceImpl` 패턴 (TextRendererImpl / BackgroundRendererImpl) 을 따른다.
import com.starpiece.docunote.presentation.rendering.ShapeRenderer

/**
 * Canvas 기반 도형 렌더러
 *
 * 두 가지 렌더링 경로를 제공합니다:
 * 1. [renderShapeElement]: 완성된 도형 (RenderingPipeline에서 호출)
 * 2. [renderLiveShape]: 실시간 프리뷰 (Compose ShapeLayer에서 호출)
 *
 * 공유 패턴 참조: HandwritingRenderer (presentation/handwriting/rendering/HandwritingRenderer.kt)
 * - Paint 풀링 (미리 생성된 Paint 객체 재사용, GC 압력 제거)
 *
 * Shape 고유 Path 캐시 (HandwritingRenderer 는 단일 reusablePath in-place reset 이라 미공유):
 * - LRU Path 캐시 (100개, geometry 합성 key, WeakReference로 메모리 효율 — 포맷은 [cacheKey] SSoT)
 *
 * 6가지 도형 타입 지원:
 * - [ShapeType.LINE]: 직선 (두 끝점)
 * - [ShapeType.RECTANGLE]: 사각형 (대각선 두 꼭짓점)
 * - [ShapeType.ELLIPSE]: 타원 (바운딩 박스)
 * - [ShapeType.ARROW]: 화살표 (시작점 + 끝점 + 머리)
 * - [ShapeType.POLYGON]: 다각형 (N개 꼭짓점)
 * - [ShapeType.TEXT_BOX]: 텍스트 박스 (사각형 + 텍스트)
 *
 * EMU -> Pixel 변환:
 * - 모든 좌표 변환은 [CoordinateSystem.emuToPixel] 사용 (DRY 원칙)
 * - 선 두께 변환은 [CoordinateSystem.pointToPixel] 사용 (Points -> Pixel)
 *
 * 성능 최적화:
 * - id + geometry 서명 + dpi 합성 key LRU 캐시로 동일 geometry 재생성 방지 (geometry · dpi 변경 시 key 불일치로 구조적 auto-miss)
 * - Paint 풀링으로 GC 압력 제거
 * - WeakReference로 메모리 압박 시 GC 회수 허용
 *
 * DPI 는 생성 인자로 받지 않는다 — 진입점마다 매체 문맥([RenderMediaContext.dpi])에서 읽는다(화면 · PDF ·
 * 썸네일이 같은 클래스를 쓰고, 한 프레임의 dpi 출처가 매체 문맥 하나다).
 *
 * @see com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer
 * @see com.starpiece.docunote.presentation.rendering.RenderingPipeline
 * @see ShapeElement
 * @see CoordinateSystem
 */
class ShapeRendererImpl : ShapeRenderer {

    /**
     * [ShapeRenderer] interface method.
     *
     * # 책임 (Renderer spec §11.3)
     *
     * Page-First Domain Model 의 [ShapeElement] 를 page-local 좌표계 안에서 단일 책임으로
     * 렌더링한다. 호출자 ([com.starpiece.docunote.presentation.rendering.DefaultPageRenderer])
     * 는 본 메서드 호출 전 [Canvas] 좌표계를 page-local origin 으로 정렬해 둔다.
     *
     * # 알고리즘 — module-internal 캡슐화 보존
     *
     * 본 메서드는 [renderShapeElement] 의 알고리즘 (Path 캐싱 + ShapeStyle 적용 +
     * arrow head 합성) 에 위임 호출한다. ShapeElement 의 inline 필드
     * (shapeType / geometry / style / transform) 를 그대로 사용한다.
     *
     * # mediaContext 흡수 (Renderer spec §3.2 / §11.4)
     *
     * 픽셀 환산은 [RenderMediaContext.dpi] 하나로 한다 — [renderShapeElement] 에 그 값을 넘긴다.
     *
     * @param canvas 렌더링 대상 [Canvas]. 호출자가 page-local 좌표계로 정렬한 상태.
     * @param element 렌더링할 [ShapeElement] (shapeType / geometry / style / transform).
     * @param mediaContext 매체별 DPI / 색상 공간 / target context.
     * @param strokeWidthMarginPt 선(외곽선·화살촉) 두께에만 더하는 여유(pt). 음수는 거부한다.
     */
    override fun render(
        canvas: Canvas,
        element: ShapeElement,
        mediaContext: RenderMediaContext,
        strokeWidthMarginPt: Float
    ) {
        // Path 캐싱 + ShapeStyle + arrow head 알고리즘에 위임한다 — 픽셀 환산은 매체 문맥의 dpi 하나.
        renderShapeElement(canvas, element, mediaContext.dpi, strokeWidthMarginPt)
    }


    companion object {
        /**
         * Path 캐시 최대 크기
         *
         * LRU 정책으로 최근 사용된 100개의 Path만 유지합니다.
         */
        private const val PATH_CACHE_SIZE = 100

        /**
         * 합성 cache key `"${'$'}{id.raw}${'$'}CACHE_KEY_DELIMITER${'$'}{geometrySignature}${'$'}CACHE_KEY_DELIMITER${'$'}{dpi 비트}"` 의 구분자.
         *
         * [cacheKey] 생성부와 `entryRemoved` 의 역파싱(`substringBefore`)이 **동일 출처**를 참조하도록
         * 단일 상수로 승격한다 (SSoT) — 리터럴 이중 표현 시 key 포맷 변경이 역파싱을 조용한 no-op 으로
         * 만들어 [currentKeyById] self-prune 이 무력화되는 결합을 차단한다. [ElementId.raw] 는 이 구분자를
         * 포함하지 않는다는 전제다 ([ElementId.generate] = UUID v4 라 `#` 부재; `.dnote` Import raw 는
         * 형식검증이 없어 `#` 포함 시 역파싱이 id 를 절단해 그 도형만 self-prune 이 안 되나, live-id 상한을
         * 넘지 않는 benign 누수라 fail-safe 다).
         */
        private const val CACHE_KEY_DELIMITER = '#'

        /**
         * 화살표 머리 각도 (라디안)
         *
         * 30도 = PI/6 라디안
         */
        private val ARROW_HEAD_ANGLE = Math.toRadians(30.0)

        /**
         * 화살표 머리 길이 배율
         *
         * lineStyle.width * 이 배율 = 화살표 머리 길이 (Points)
         */
        private const val ARROW_HEAD_LENGTH_MULTIPLIER = 4f

        /**
         * geometry 서명의 vertices↔controlPoints 경계 sentinel.
         *
         * [geometrySignature] 의 vertices 루프와 controlPoints 루프 **사이**에 1회 혼입하여
         * 두 리스트의 경계를 hash 에 각인한다. sentinel 이 없으면 좌표 시퀀스가 동일하고 리스트
         * 분할만 다른 두 geometry 가 같은 서명으로 aliasing 된다
         * (예: `vertices=[A,B,C]·controlPoints=[]` == `vertices=[A,B]·controlPoints=[C]`).
         * 경계에 결정적 상수를 주입해 이 aliasing 을 제거한다.
         *
         * disambiguation 은 상수가 어떤 좌표 값과 "겹치는지" 가 아니라 **고정 경계 위치**(vertices 루프와
         * controlPoints 루프 사이의 추가 ×31 단계)에서 온다 — 위치만으로 리스트 분할이 hash 에 각인된다.
         * 큰 홀수 상수를 써서 좌표 구동 우연 상쇄(경계를 사이에 둔 두 좌표열이 대수적으로 상쇄되는 경우)에
         * 대한 강건성을 높인다. 서명은 런타임 cache key 전용(비직렬화)이라 값 선택은 forward-safe 하다.
         */
        private const val GEOMETRY_BOUNDARY_SENTINEL = 0x5D_EF_1C_A7_00_00_00_01L
    }

    // ========== Path 캐시 (LRU + WeakReference) ==========

    /**
     * 도형 Path 캐시
     *
     * Key: 합성 String (포맷은 [cacheKey] SSoT — `id.raw` + [CACHE_KEY_DELIMITER] + geometrySignature +
     *   [CACHE_KEY_DELIMITER] + dpi 비트)
     * Value: WeakReference<Path> (메모리 압박 시 GC 회수 가능)
     *
     * key 에 geometry 서명과 dpi 를 포함하므로 cache HIT 의 정의가 "동일 id·동일 geometry·동일 dpi" 다.
     * 같은 id 도형의 geometry(vertices)가 바뀌면(예: 리사이즈) 또는 매체 문맥의 dpi 가 바뀌면 합성 key 가
     * 달라져 구조적으로 cache miss 가 발생, 항상 그 geometry · dpi 의 Path 가 재생성된다. 이동·회전은 geometry 가
     * 불변(transform 만 변경)이라 같은 key·같은 Path 가 유지되어 매 프레임 Canvas matrix 만 적용된다.
     *
     * `entryRemoved` 를 override 하여 엔트리가 LRU 축출/명시 제거될 때 [currentKeyById] 를 self-prune
     * 한다 — 축출된 합성 key 의 id prefix 를 파싱해 보조 맵이 아직 그 key 를 가리킬 때만 해당 id 를
     * 제거하여 [currentKeyById] 의 상한을 [pathCache] 의 live-id 집합에 묶는다.
     */
    private val pathCache = object : LruCache<String, WeakReference<Path>>(PATH_CACHE_SIZE) {
        override fun entryRemoved(
            evicted: Boolean,
            key: String,
            oldValue: WeakReference<Path>,
            newValue: WeakReference<Path>?
        ) {
            // 합성 key 가 LRU-evict 되거나 명시 remove 될 때(newValue == null) 그 key 의 id prefix 를
            // 파싱해 [currentKeyById] 를 self-prune 한다. 합성 key 가 id 를 접두로 담으므로
            // ("${id}${CACHE_KEY_DELIMITER}...") 역스캔 없이 substringBefore(CACHE_KEY_DELIMITER) 로
            // 소속 id 를 얻는다 (구분자는 cacheKey 생성부와 동일 상수 = SSoT).
            //
            // 동일 key 재적재(put 로 기존 엔트리 교체, newValue != null)는 제외한다 — GC 로 referent 가
            // 회수된 뒤 같은 key·같은 도형의 Path 를 재생성해 넣는 경우라 보조 맵을 지우면 안 된다.
            //
            // 보조 맵이 여전히 이 key 를 가리킬 때만 제거한다. [getOrCreatePath] 가 신 geometry key 를
            // put 한 직후 옛 key 를 remove 하는 경로에서는 보조 맵이 이미 신 key 를 가리키므로(옛 key ≠ 신
            // key) 방금 갱신한 매핑을 지우지 않는다.
            if (newValue == null) {
                val idRaw = key.substringBefore(CACHE_KEY_DELIMITER)
                if (currentKeyById[idRaw] == key) {
                    currentKeyById.remove(idRaw)
                }
            }
        }
    }

    /**
     * 도형 id 당 현재 유효한 합성 cache key 추적 맵.
     *
     * 합성 String key 는 id prefix-scan 이 불가하므로, 같은 id 의 이전 합성 key 를 알기 위해
     * `(ElementId.raw → 현재 합성 key)` 를 별도 유지한다. [getOrCreatePath] 의 put 직전에 같은 id 의
     * 옛 합성 key 엔트리를 [pathCache] 에서 명시 remove 하여 **도형당 1엔트리 상한**을 보장한다 —
     * 리사이즈 드래그 중 매 tick 생성되는 중간 geometry key 가 [pathCache] LRU([PATH_CACHE_SIZE])를
     * 회전시켜 무관 도형 Path 를 축출하는 오염을 차단한다.
     *
     * # 자립 수명 (self-bound)
     *
     * 본 맵은 [pathCache] 에 종속되어 스스로 상한을 유지한다. 합성 key 가 LRU 축출되거나 명시 제거될 때
     * [pathCache] 의 `entryRemoved` 훅이 축출된 key 의 id prefix 를 파싱해, 본 맵이 여전히 그 key 를
     * 가리키는 경우에 한해 해당 id 를 prune 한다. 따라서 본 맵의 크기는 [pathCache] 의 live-id 집합에
     * 묶여 [PATH_CACHE_SIZE] 를 상한으로 하며, 삭제/축출 도형의 추적 엔트리가 무제한 누적되지 않는다.
     * [invalidatePath] 호출 시에도 본 맵과 [pathCache] 를 함께 동기 제거한다.
     */
    private val currentKeyById = HashMap<String, String>()

    // ========== Paint 풀링 ==========

    /**
     * 선 렌더링용 Paint (재사용)
     *
     * [configureLinePaint]에서 ShapeStyle에 따라 매번 재설정됩니다.
     * Paint 객체 자체는 재사용하여 GC 압력을 제거합니다.
     */
    private val linePaint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
    }

    /**
     * 채우기 렌더링용 Paint (재사용)
     *
     * [configureFillPaint]에서 FillStyle에 따라 매번 재설정됩니다.
     */
    private val fillPaint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.FILL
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

    // ========== 공개 API: 완성된 도형 렌더링 ==========

    /**
     * 완성된 도형 렌더링 (RenderingPipeline에서 호출)
     *
     * 호출 경로:
     *   RenderingPipeline.renderPage() (PDF / Bitmap 매체) 또는 renderViewport() (화면 viewport)
     *   -> DefaultPageRenderer.render() -> renderOverlays()
     *   -> ShapeRenderer.render() -> 본 메서드
     *
     * Canvas Transform은 RenderingPipeline이 이미 적용한 상태입니다.
     *
     * 렌더링 순서:
     * 1. 채우기 (닫힌 도형이고 SOLID 채우기인 경우)
     * 2. 선 (모든 도형)
     * 3. 화살표 머리 (ARROW 타입만)
     *
     * @param canvas Android Canvas (nativeCanvas)
     * @param element 렌더링할 ShapeElement
     * @param dpi 매체 래스터 DPI — 경로 · 선 두께 · 변환 pivot 의 픽셀 환산에 쓴다.
     * @param strokeWidthMarginPt 선(외곽선·화살촉)의 **두께에만** 더하는 여유(pt). 경로 형상·화살촉
     *   길이·dash 간격은 [element] 의 원본 `style.lineStyle.width` 기준으로 산출되며 이 값의 영향을
     *   받지 않는다 — `configureLinePaint` 가 원본 폭으로 Paint 를 구성한 **뒤** `strokeWidth` 에만
     *   가산한다. 음수는 거부한다.
     */
    fun renderShapeElement(canvas: Canvas, element: ShapeElement, dpi: Float, strokeWidthMarginPt: Float = 0f) {
        require(strokeWidthMarginPt >= 0f) {
            "strokeWidthMarginPt must be non-negative, was $strokeWidthMarginPt"
        }
        if (!element.geometry.validate(element.shapeType)) {
            return
        }

        // 캐시에서 Path 조회 또는 생성
        val path = getOrCreatePath(element, dpi)

        // Transform 적용 후 렌더링 (DRY: CanvasTransformHelper 공유 유틸리티 사용)
        // pivot SSoT 통일 — element.bounds 사용.
        // 의 I-SE1 invariant (bounds == geometry.calculateBounds()) 보장으로 시각 변화 없음.
        CanvasTransformHelper.withElementTransform(
            canvas = canvas,
            transform = element.transform,
            boundsEMU = element.bounds,
            dpi = dpi
        ) {
            // 1. 채우기 렌더링 (닫힌 도형이고 SOLID 채우기인 경우)
            if (element.shapeType.isClosed && element.style.fillStyle.type == FillType.SOLID) {
                configureFillPaint(element.style.fillStyle)
                canvas.drawPath(path, fillPaint)
            }

            // 2. 선 렌더링 — 여유는 configure 뒤 두께에만 가산된다(dash 간격은 원본 폭 기준).
            configureLinePaint(element.style.lineStyle, dpi, strokeWidthMarginPt)
            canvas.drawPath(path, linePaint)

            // 3. 화살표 머리 (ARROW 타입)
            if (element.shapeType == ShapeType.ARROW) {
                renderArrowHead(canvas, element, dpi, strokeWidthMarginPt)
            }
        }
    }

    // ========== 공개 API: 실시간 프리뷰 렌더링 ==========

    /**
     * 드로잉 중인 임시 도형 렌더링 (Compose ShapeLayer에서 호출)
     *
     * 호출 경로:
     *   Compose ShapeLayer(Z=2.5) -> Canvas.nativeCanvas -> 본 메서드
     *
     * Canvas Transform은 ShapeLayer에서 적용한 상태입니다.
     * 캐시를 사용하지 않습니다 (실시간으로 변경되므로).
     *
     * 프리뷰 시각적 차이:
     * - 채우기 투명도가 50% 감소 (원본 alpha * 0.5)
     * - 선 스타일은 최종 결과와 동일
     *
     * @param canvas Android Canvas (nativeCanvas)
     * @param type 도형 타입
     * @param start 시작점 (EMU)
     * @param end 현재 끝점 (EMU)
     * @param style 도형 스타일
     * @param mediaContext 매체 문맥 — 픽셀 환산은 그 [RenderMediaContext.dpi].
     */
    override fun renderLiveShape(
        canvas: Canvas,
        type: ShapeType,
        start: PointEMU,
        end: PointEMU,
        style: ShapeStyle,
        mediaContext: RenderMediaContext
    ) {
        val dpi = mediaContext.dpi
        val path = createPathForType(type, start, end, dpi)

        // 1. 채우기 (반투명 프리뷰)
        if (type.isClosed && style.fillStyle.type == FillType.SOLID) {
            configureFillPaint(style.fillStyle)
            fillPaint.alpha = (style.fillStyle.alpha * 0.5f).toInt()
            canvas.drawPath(path, fillPaint)
        }

        // 2. 선
        configureLinePaint(style.lineStyle, dpi)
        canvas.drawPath(path, linePaint)

        // 3. 화살표 머리
        if (type == ShapeType.ARROW) {
            renderArrowHeadFromPoints(canvas, start, end, style.lineStyle, dpi)
        }
    }

    // ========== 공개 API: 편집 핸들 렌더링 ==========

    /**
     * 선택된 도형의 편집 핸들 렌더링 (Compose ShapeLayer에서 호출)
     *
     * 각 핸들은 흰색 채우기 + 파란색 테두리의 원으로 표시됩니다.
     * 핸들 위치는 [com.starpiece.docunote.domain.layout.model.HandlePosition.boundsHandlePositions]
     * 에서 EMU 좌표로 계산되며, [HandleRenderer] 가 EMU → Pixel 변환 후 렌더합니다.
     *
     * # 핸들 렌더링 위임
     *
     * Page-First Domain Model 의 [ShapeElement] 는 `bounds` / `transform` 필드를
     * 직접 노출하므로, 본 메서드에서
     * [HandleRenderer.renderHandles] 의 호환 신규 오버로드 (`bounds + transform` 직접 path)
     * 에 위임하여 8 ResizeHandle + 1 RotationHandle 의
     * SSoT DRY 위임 path 를 사용합니다. 도형은 변 중점을 늘 그린다(`includeEdgeMidpoints = true` — 변 중점을 빼는 것은
     * 기운 crop 의 이미지뿐이다).
     *
     * # Shape / Image 통합 SSoT
     *
     * 본 위임은 [com.starpiece.docunote.presentation.image.rendering.ImageRendererImpl.renderHandles]
     * 와 동일 path 를 통해 동일 핸들 시각 (흰색 채우기 + 파란색 테두리 원) 을 보장합니다.
     *
     * # 선 · 화살표
     *
     * 선 · 화살표도 같은 9 핸들을 그립니다 — LINE_START / LINE_END 는
     * [com.starpiece.docunote.domain.layout.model.HandlePosition.boundsHandlePositions] 집합에 없고 선택 핸들로
     * 그리지 않습니다.
     *
     * @param canvas Android Canvas (nativeCanvas)
     * @param element 선택된 [ShapeElement]
     * @param chrome 표시 시점 배율로 역보정된 핸들·테두리 시각 규격.
     * @param mediaContext 매체 문맥 — 핸들 위치의 픽셀 환산은 그 [RenderMediaContext.dpi].
     *
     * @see HandleRenderer.renderHandles
     * @see com.starpiece.docunote.domain.layout.model.HandlePosition.boundsHandlePositions
     */
    override fun renderHandles(
        canvas: Canvas,
        element: ShapeElement,
        chrome: ResolvedHandleChrome,
        mediaContext: RenderMediaContext
    ) {
        // HandleRenderer 위임
        handleRenderer.renderHandles(
            canvas = canvas,
            bounds = element.bounds,
            transform = element.transform,
            dpi = mediaContext.dpi,
            chrome = chrome,
            includeEdgeMidpoints = true
        )
    }

    override fun invalidatePath(id: ElementId) {
        // pathCache 의 String key 는 합성 key("${id.raw}#${geometrySignature}#${dpi 비트}") 이므로 id 단독으로는
        // 직접 조회할 수 없다. currentKeyById 에서 해당 id 의 현재 합성 key 를 찾아 pathCache 와
        // 보조 맵 양쪽에서 동기 제거한다. 부재 시(미적재 / 이미 제거) no-op → 멱등 (반복 / stale id 호출 안전).
        // WeakReference 기반 캐시라 명시 evict 없이는 GC 타이밍까지 stale Path 가 반환될 수 있으므로,
        // 능동 무효화가 필요한 시점에 본 메서드로 결정적 무효화한다.
        currentKeyById.remove(id.raw)?.let { key -> pathCache.remove(key) }
    }

    // ========== Private: Path 생성 및 캐싱 ==========

    /**
     * 캐시에서 Path 조회 또는 새로 생성
     *
     * LRU 캐시에서 조회하고, 없으면 새로 생성하여 캐시에 저장합니다.
     * WeakReference를 사용하여 GC가 메모리 압박 시 회수할 수 있습니다.
     *
     * @param element ShapeElement
     * @param dpi 경로를 환산할 매체 dpi — cache key 의 일부
     * @return Android Path
     */
    private fun getOrCreatePath(element: ShapeElement, dpi: Float): Path {
        // key = "${id.raw}#${geometrySignature}#${dpi 비트}". geometry · dpi 가 key 에 포함되므로 같은 id 라도
        // geometry(예: 리사이즈)나 매체 dpi 가 다르면 다른 key → 구조적 cache miss → 그 geometry · dpi 의 Path 재생성.
        val key = cacheKey(element, dpi)
        val cached = pathCache.get(key)?.get()
        if (cached != null) {
            return cached
        }

        val path = createPathForElement(element, dpi)
        // 같은 id 의 옛 합성 key 엔트리를 put 직전에 명시 remove → 도형당 1엔트리 유지(LRU 오염 차단).
        // currentKeyById 가 직전 합성 key 를 반환하면, 그 key 가 신 key 와 다를 때만 pathCache 에서 제거한다.
        currentKeyById.put(element.id.raw, key)?.let { prevKey ->
            if (prevKey != key) pathCache.remove(prevKey)
        }
        pathCache.put(key, WeakReference(path))
        return path
    }

    /**
     * 도형의 합성 cache key 산출.
     *
     * `"${id.raw}#${geometrySignature(element)}#${dpi 비트}"` 로 id · geometry 서명 · dpi 를 결합한다. cache
     * HIT 정의는 "동일 id · 동일 geometry · 동일 dpi" 다 — 경로는 dpi 로 픽셀 환산한 결과라, 같은 인스턴스에
     * 다른 dpi 의 매체 문맥이 오면 구조적 cache miss 로 다시 만든다(오염된 경로를 내지 않는다). id 는 첫
     * 구분자 앞이라 `entryRemoved` 의 역파싱은 그대로다. 도형당 1엔트리 상한([currentKeyById])도 그대로라 한
     * 인스턴스에 dpi 가 번갈아 오면 서로 밀어내지만, 인스턴스는 매체마다 따로다(화면 · PDF · 썸네일).
     *
     * @param element 대상 [ShapeElement]
     * @param dpi 경로를 환산한 매체 dpi
     * @return 합성 String cache key
     */
    private fun cacheKey(element: ShapeElement, dpi: Float): String =
        "${element.id.raw}$CACHE_KEY_DELIMITER${geometrySignature(element)}$CACHE_KEY_DELIMITER${dpi.toRawBits()}"

    /**
     * [ShapeElement.geometry] 의 결정적 순서 보존 서명(geometry 안정 hash) 산출.
     *
     * cache key 가 geometry 변화를 식별하도록 vertices·controlPoints 의 EMU 정수 좌표를 31-진수
     * polynomial rolling hash(Long, 64-bit)로 직접 산출한다. 직접 산출하는 이유:
     * - **순서 보존**: 정점 순서가 다르면 서로 다른 서명(POLYGON 정점 순서 식별).
     * - **Long 비트 폭 보존**: [PointEMU] x/y 가 Long 이므로 비트 손실 없이 누적.
     * - **결정성**: data class 기본 hashCode(JVM 결정성 의존)를 쓰지 않고 명시 산출 → cross-instance(매체) 결정성.
     *
     * 입력 좌표는 **EMU 정수**(EMU→Pixel 변환 이전)라 dpi 무관 → Screen/PDF/Thumbnail 매체 간 서명이 동일하다.
     * controlPoints(현재 빈 리스트, 향후 베지어 확장)도 포함하여 forward-safe 하다. 도메인 모델은 무변경이라
     * `.dnote` 직렬화 영향이 0이다.
     *
     * vertices 루프와 controlPoints 루프 **사이**에 [GEOMETRY_BOUNDARY_SENTINEL] 을 1회 혼입해 두
     * 리스트의 경계를 서명에 각인한다. 경계가 없으면 좌표 시퀀스는 같고 리스트 분할만 다른 geometry 가
     * 동일 서명으로 aliasing 되어 cache 오적중을 유발한다.
     *
     * @param element 대상 [ShapeElement]
     * @return geometry 서명 문자열(Long hash 의 십진 표현)
     */
    private fun geometrySignature(element: ShapeElement): String {
        val g = element.geometry
        var h = 1L
        for (p in g.vertices) {
            h = 31L * h + p.x
            h = 31L * h + p.y
        }
        // vertices↔controlPoints 경계 각인: 좌표 시퀀스 동일·리스트 분할만 다른 geometry 의 aliasing 제거
        h = 31L * h + GEOMETRY_BOUNDARY_SENTINEL
        for (p in g.controlPoints) {
            h = 31L * h + p.x
            h = 31L * h + p.y
        }
        return h.toString()
    }

    /**
     * ShapeElement로부터 Path 생성
     *
     * POLYGON의 경우 N개 꼭짓점 전체를 사용하여 Path를 생성합니다.
     * 그 외 도형(2-vertex)은 정규화된 꼭짓점으로 createPathForType()에 위임합니다.
     *
     * @param element ShapeElement
     * @return 생성된 Path
     */
    private fun createPathForElement(element: ShapeElement, dpi: Float): Path {
        // POLYGON은 N개 꼭짓점을 전부 사용해야 하므로 별도 처리
        if (element.shapeType == ShapeType.POLYGON) {
            return createPolygonPath(element.geometry.vertices, dpi)
        }

        // 2-vertex 도형: LINE/ARROW는 원본 좌표 사용 (기울기 보존), 그 외는 정규화
        val verts = when (element.shapeType) {
            ShapeType.LINE, ShapeType.ARROW -> element.geometry.vertices
            else -> element.geometry.normalizedVertices()
        }
        if (verts.size < 2) {
            return Path()
        }
        return createPathForType(element.shapeType, verts[0], verts[1], dpi)
    }

    /**
     * 도형 타입별 Path 생성 (2-vertex 도형용)
     *
     * EMU 좌표를 Pixel로 변환하여 Path를 구성합니다.
     * 좌표 변환: [CoordinateSystem.emuToPixel] 사용 (DRY 원칙)
     *
     * POLYGON은 이 메서드 대신 [createPolygonPath]를 사용합니다.
     *
     * @param type 도형 타입
     * @param start 시작점 (EMU)
     * @param end 끝점 (EMU)
     * @return 생성된 Path
     */
    private fun createPathForType(type: ShapeType, start: PointEMU, end: PointEMU, dpi: Float): Path {
        //   emuToPixel(Long) 시그니처와 PointEMU(Long) 동형 호출.
        val sx = CoordinateSystem.emuToPixel(start.x, dpi)
        val sy = CoordinateSystem.emuToPixel(start.y, dpi)
        val ex = CoordinateSystem.emuToPixel(end.x, dpi)
        val ey = CoordinateSystem.emuToPixel(end.y, dpi)

        // 닫힌 도형의 경우 좌상단/우하단으로 정규화
        val left = minOf(sx, ex)
        val top = minOf(sy, ey)
        val right = maxOf(sx, ex)
        val bottom = maxOf(sy, ey)

        return Path().apply {
            when (type) {
                ShapeType.LINE, ShapeType.ARROW -> {
                    moveTo(sx, sy)
                    lineTo(ex, ey)
                }
                ShapeType.RECTANGLE, ShapeType.TEXT_BOX -> {
                    addRect(left, top, right, bottom, Path.Direction.CW)
                }
                ShapeType.ELLIPSE -> {
                    addOval(left, top, right, bottom, Path.Direction.CW)
                }
                ShapeType.POLYGON -> {
                    // 실시간 프리뷰에서 호출 시 기본 삼각형(3점)으로 폴백
                    // start와 end에서 세 번째 점(start.x, end.y)을 생성
                    moveTo(sx, sy)
                    lineTo(ex, ey)
                    lineTo(
                        CoordinateSystem.emuToPixel(start.x, dpi),
                        ey
                    )
                    close()
                }
            }
        }
    }

    /**
     * 다각형(POLYGON) Path 생성 (N개 꼭짓점)
     *
     * 모든 꼭짓점을 순서대로 연결하고 닫는 Path를 생성합니다.
     * POLYGON은 3개 이상의 꼭짓점을 가지므로 별도 메서드로 분리합니다.
     *
     * @param vertices 꼭짓점 리스트 (EMU 좌표, 최소 3개)
     * @return 닫힌 다각형 Path
     */
    private fun createPolygonPath(vertices: List<PointEMU>, dpi: Float): Path {
        if (vertices.size < 3) {
            return Path()
        }

        return Path().apply {
            //   emuToPixel(Long) 시그니처와 PointEMU(Long) 동형 호출.
            val firstX = CoordinateSystem.emuToPixel(vertices[0].x, dpi)
            val firstY = CoordinateSystem.emuToPixel(vertices[0].y, dpi)
            moveTo(firstX, firstY)

            for (i in 1 until vertices.size) {
                val px = CoordinateSystem.emuToPixel(vertices[i].x, dpi)
                val py = CoordinateSystem.emuToPixel(vertices[i].y, dpi)
                lineTo(px, py)
            }

            close()
        }
    }

    // ========== Private: Paint 설정 ==========

    /**
     * 선 Paint 설정
     *
     * [LineStyle] -> [Paint] 변환 SSoT 인 [LinePaintConfigurator.configure] 에 위임하여
     * [lineStyle] 의 속성(color / strokeWidth pt->px / cap / join / dash pathEffect)을
     * [linePaint] 에 적용합니다. Image 테두리
     * ([com.starpiece.docunote.presentation.image.rendering.ImageRendererImpl])와 동일
     * 변환 로직을 공유합니다 (DRY).
     *
     * `linePaint.style` (STROKE) / `isAntiAlias` 는 필드 초기화 고정이며
     * [LinePaintConfigurator.configure] 가 건드리지 않습니다 (호출측 소유 계약).
     *
     * [strokeWidthMarginPt] 는 configure **뒤** `strokeWidth` 에만 더합니다 — dash 간격은 configure
     * 안에서 원본 폭 기준으로 이미 산출됐으므로 여유의 영향을 받지 않습니다. 외곽선과 화살촉 두 획이
     * 모두 이 한 지점을 거칩니다.
     *
     * @param lineStyle 적용할 선 스타일
     * @param strokeWidthMarginPt 두께에만 더하는 여유(pt, 0 이상 — 음수 거부는 [renderShapeElement]).
     */
    private fun configureLinePaint(lineStyle: LineStyle, dpi: Float, strokeWidthMarginPt: Float = 0f) {
        LinePaintConfigurator.configure(linePaint, lineStyle, dpi)
        if (strokeWidthMarginPt > 0f) {
            linePaint.strokeWidth += CoordinateSystem.pointToPixel(strokeWidthMarginPt, dpi)
        }
    }

    /**
     * 채우기 Paint 설정
     *
     * FillStyle의 색상과 투명도를 fillPaint에 적용합니다.
     *
     * @param fillStyle 적용할 채우기 스타일
     */
    private fun configureFillPaint(fillStyle: FillStyle) {
        fillPaint.color = fillStyle.color
        fillPaint.alpha = fillStyle.alpha
    }

    // ========== Private: 화살표 렌더링 ==========

    /**
     * 완성된 ARROW 도형의 화살표 머리 렌더링
     *
     * ShapeElement의 geometry.vertices에서 시작점/끝점을 추출하여
     * [renderArrowHeadFromPoints]에 위임합니다.
     *
     * @param canvas Android Canvas
     * @param element ARROW 타입 ShapeElement
     * @param strokeWidthMarginPt 머리 두께에만 더하는 여유(pt). 길이 산식은 원본 폭 기준 무영향.
     */
    private fun renderArrowHead(canvas: Canvas, element: ShapeElement, dpi: Float, strokeWidthMarginPt: Float) {
        val vertices = element.geometry.vertices
        if (vertices.size < 2) return
        renderArrowHeadFromPoints(
            canvas, vertices[0], vertices[1], element.style.lineStyle, dpi, strokeWidthMarginPt
        )
    }

    /**
     * 화살표 머리 렌더링 (두 점 기준)
     *
     * 끝점(end)에 화살표 머리를 렌더링합니다.
     * 화살표 머리의 크기는 lineStyle.width * [ARROW_HEAD_LENGTH_MULTIPLIER]이며,
     * 각도는 [ARROW_HEAD_ANGLE] (30도)입니다.
     *
     * 알고리즘:
     * 1. 시작점->끝점 방향의 각도 계산 (atan2)
     * 2. 끝점에서 화살표 머리 양쪽으로 선분 생성 (각도 +/- 30도)
     *
     * @param canvas Android Canvas
     * @param start 화살표 시작점 (EMU)
     * @param end 화살표 끝점 (EMU, 머리 위치)
     * @param lineStyle 선 스타일 (색상, 두께) — 머리 길이 산식은 이 원본 폭만 쓴다.
     * @param strokeWidthMarginPt 머리 두께에만 더하는 여유(pt). 길이 산식은 무영향.
     */
    private fun renderArrowHeadFromPoints(
        canvas: Canvas,
        start: PointEMU,
        end: PointEMU,
        lineStyle: LineStyle,
        dpi: Float,
        strokeWidthMarginPt: Float = 0f
    ) {
        //   emuToPixel(Long) 시그니처와 PointEMU(Long) 동형 호출.
        val ex = CoordinateSystem.emuToPixel(end.x, dpi)
        val ey = CoordinateSystem.emuToPixel(end.y, dpi)
        val sx = CoordinateSystem.emuToPixel(start.x, dpi)
        val sy = CoordinateSystem.emuToPixel(start.y, dpi)

        // 시작점->끝점 방향의 각도 (라디안)
        val angle = kotlin.math.atan2(
            (ey - sy).toDouble(),
            (ex - sx).toDouble()
        )

        // 화살표 머리 길이 (Points -> Pixel)
        val arrowLength = CoordinateSystem.pointToPixel(
            lineStyle.width * ARROW_HEAD_LENGTH_MULTIPLIER,
            dpi
        )

        // 화살표 머리 Path (V자 모양)
        val arrowPath = Path().apply {
            moveTo(ex, ey)
            lineTo(
                (ex - arrowLength * kotlin.math.cos(angle - ARROW_HEAD_ANGLE)).toFloat(),
                (ey - arrowLength * kotlin.math.sin(angle - ARROW_HEAD_ANGLE)).toFloat()
            )
            moveTo(ex, ey)
            lineTo(
                (ex - arrowLength * kotlin.math.cos(angle + ARROW_HEAD_ANGLE)).toFloat(),
                (ey - arrowLength * kotlin.math.sin(angle + ARROW_HEAD_ANGLE)).toFloat()
            )
        }

        // 화살표 머리에는 DashPathEffect를 적용하지 않음 (항상 실선)
        configureLinePaint(lineStyle, dpi, strokeWidthMarginPt)
        linePaint.pathEffect = null
        canvas.drawPath(arrowPath, linePaint)
    }
}
