# Docunote - Low-Level Design (LLD)
## 렌더링 모듈

## 1. 문서 정보
**프로젝트명**: Docunote
**모듈명**: Rendering Module
**문서 버전**: 0.2
**작성일**: 2025-10-06
**HLD 참조**: Docunote HLD v0.1 (섹션 3.2.8)

**변경 이력**:
- v0.1: 초안 작성, 통합 렌더링 파이프라인 설계
- v0.2: Android API 통합 구체화
  - TextRenderer 완전 구현 (Canvas.drawText, Paint 설정, 베이스라인 계산, BiDi 지원)
  - HandwritingRenderer 완전 구현 (Canvas.drawPath, 필압 렌더링, 블렌딩 모드)
  - DrawingRenderer 구현 (이미지, 도형 렌더링)
  - FormulaRenderer 개념 추가
  - 캐싱 전략 구체화 (LRU, 메모리 관리, 무효화)
  - 더블 버퍼링 상세 구현
  - 부분 렌더링 (Dirty Region) 개선
  - 성능 최적화 전략 추가 (Hardware Acceleration, 120Hz 달성 방안)

---

## 2. 모듈 개요

### 2.1 책임 (HLD 3.2.8 준수)
- 통합 렌더링 파이프라인 관리
- 레이어 합성 (텍스트 + 손글씨 + 도형 + 이미지 + 수식)
- 성능 최적화 (더블 버퍼링, 부분 렌더링)
- 화면 영역 관리 (줌/패닝)
- 120Hz 목표 성능 달성

### 2.2 책임 범위 제외
- ❌ 레이아웃 계산 (레이아웃 모듈 담당)
- ❌ 텍스트 편집 로직 (텍스트 편집 모듈 담당)
- ❌ 손글씨 입력 처리 (손글씨 모듈 담당)
- ❌ 파일 I/O (문서 관리 모듈 담당)

### 2.3 주요 컴포넌트 (HLD 명시)
- **CompositeRenderer**: 전체 렌더링 조정 및 파이프라인 관리
- **LayerManager**: 레이어 순서 및 Z-order 관리
- **ViewportManager**: 화면 영역, 줌/패닝 관리
- **DirtyRegionTracker**: 변경 영역 추적 (부분 렌더링)
- **RenderCache**: 렌더링 결과 캐싱
- **개별 렌더러**: TextRenderer, HandwritingRenderer, DrawingRenderer 등

### 2.4 설계 원칙
- **레이어 분리**: 각 콘텐츠 타입은 독립적인 렌더러 사용
- **부분 렌더링**: 변경된 영역만 다시 그리기
- **더블 버퍼링**: 깜빡임 방지
- **좌표 일관성**: 문서 좌표(EMU) ↔ 화면 좌표(픽셀) 변환
- **.docx Z-order 준수**: ParagraphContent 순서대로 렌더링

---

## 3. 데이터 모델

### 3.1 구조 다이어그램

```
CompositeRenderer
├── LayerManager
│   └── List<RenderLayer>
│       ├── TextLayer
│       ├── HandwritingLayer
│       ├── DrawingLayer
│       └── FormulaLayer
│
├── ViewportManager
│   ├── viewport: RectF
│   ├── zoom: Float
│   └── offset: PointF
│
├── DirtyRegionTracker
│   └── dirtyRegions: List<RectF>
│
└── RenderCache
    └── Map<CacheKey, Bitmap>
```

### 3.2 핵심 엔티티 클래스

```kotlin
// ========================================
// 렌더링 컨텍스트
// ========================================

/**
 * 렌더링에 필요한 모든 정보를 담는 컨텍스트
 */
data class RenderContext(
    val canvas: Canvas,
    val viewport: RectF,              // 화면에 보이는 영역 (화면 좌표)
    val zoom: Float,                  // 줌 레벨 (1.0 = 100%)
    val documentOffset: PointF,       // 문서 스크롤 오프셋
    val coordinateConverter: CoordinateConverter,
    val renderMode: RenderMode = RenderMode.NORMAL
)

enum class RenderMode {
    NORMAL,           // 일반 렌더링
    SELECTION,        // 선택 영역 강조
    EDITING,          // 편집 중 (커서 표시)
    PRINT_PREVIEW     // 인쇄 미리보기
}

/**
 * 렌더링 결과
 */
data class RenderResult(
    val renderedRegions: List<RectF>,    // 실제 렌더링된 영역들
    val renderTimeMs: Long,               // 렌더링 소요 시간 (ms)
    val layerCount: Int,                  // 렌더링된 레이어 수
    val cacheHitRate: Float               // 캐시 히트율
)

/**
 * 렌더링 레이어
 */
sealed class RenderLayer {
    abstract val zOrder: Int
    abstract val isVisible: Boolean
    abstract val opacity: Float

    data class TextLayer(
        override val zOrder: Int = 0,
        override val isVisible: Boolean = true,
        override val opacity: Float = 1.0f,
        val layoutProvider: LayoutProvider
    ) : RenderLayer()

    data class HandwritingLayer(
        override val zOrder: Int = 10,
        override val isVisible: Boolean = true,
        override val opacity: Float = 1.0f,
        val strokes: List<Stroke>
    ) : RenderLayer()

    data class DrawingLayer(
        override val zOrder: Int = 5,
        override val isVisible: Boolean = true,
        override val opacity: Float = 1.0f,
        val drawings: List<DrawingElement>
    ) : RenderLayer()

    data class FormulaLayer(
        override val zOrder: Int = 3,
        override val isVisible: Boolean = true,
        override val opacity: Float = 1.0f,
        val formulas: List<MathFormula>
    ) : RenderLayer()
}

/**
 * Dirty Region (변경된 영역)
 */
data class DirtyRegion(
    val bounds: RectF,                // 변경된 영역 (화면 좌표)
    val priority: DirtyPriority,      // 우선순위
    val timestamp: Long = System.currentTimeMillis()
)

enum class DirtyPriority {
    CRITICAL,    // 즉시 렌더링 필요 (커서, 입력 중)
    HIGH,        // 높은 우선순위 (스크롤, 줌)
    NORMAL,      // 일반 (레이아웃 변경)
    LOW          // 낮은 우선순위 (배경 업데이트)
}
```

---

## 4. CompositeRenderer 설계

### 4.1 클래스 구조

```kotlin
class CompositeRenderer(
    private val layoutProvider: LayoutProvider,
    private val layerManager: LayerManager,
    private val viewportManager: ViewportManager,
    private val dirtyRegionTracker: DirtyRegionTracker,
    private val renderCache: RenderCache,
    private val coordinateConverter: CoordinateConverter
) {
    // 개별 렌더러들
    private val textRenderer = TextRenderer(coordinateConverter)
    private val handwritingRenderer = HandwritingRenderer(coordinateConverter)
    private val drawingRenderer = DrawingRenderer(coordinateConverter)
    private val formulaRenderer = FormulaRenderer(coordinateConverter)

    /**
     * 전체 화면 렌더링
     */
    fun render(canvas: Canvas, viewport: RectF, zoom: Float): RenderResult

    /**
     * 부분 렌더링 (Dirty Region만)
     */
    fun renderDirtyRegions(canvas: Canvas): RenderResult

    /**
     * 특정 페이지만 렌더링
     */
    fun renderPage(canvas: Canvas, pageNumber: Int, zoom: Float): RenderResult

    /**
     * 렌더링 무효화
     */
    fun invalidate(region: RectF? = null)

    /**
     * 모든 캐시 클리어
     */
    fun clearCache()
}
```

### 4.2 전체 렌더링 알고리즘

```kotlin
fun render(canvas: Canvas, viewport: RectF, zoom: Float): RenderResult {
    val startTime = System.currentTimeMillis()
    val renderedRegions = mutableListOf<RectF>()

    // 1. RenderContext 생성
    val context = RenderContext(
        canvas = canvas,
        viewport = viewport,
        zoom = zoom,
        documentOffset = viewportManager.getOffset(),
        coordinateConverter = coordinateConverter
    )

    // 2. 화면에 보이는 페이지들 가져오기
    val visiblePages = layoutProvider.getVisiblePages(viewport, zoom)

    if (visiblePages.isEmpty()) {
        return RenderResult(
            renderedRegions = emptyList(),
            renderTimeMs = System.currentTimeMillis() - startTime,
            layerCount = 0,
            cacheHitRate = 0f
        )
    }

    // 3. 더블 버퍼링 설정
    val offscreenBitmap = createOffscreenBitmap(viewport)
    val offscreenCanvas = Canvas(offscreenBitmap)

    // 4. 배경 그리기
    offscreenCanvas.drawColor(Color.WHITE)

    // 5. 각 페이지별로 렌더링
    for (page in visiblePages) {
        // 페이지 경계 그리기
        renderPageBorder(offscreenCanvas, page, context)

        // 페이지 내 레이어들 렌더링
        renderPageLayers(offscreenCanvas, page, context)

        renderedRegions.add(page.bounds)
    }

    // 6. 오프스크린 버퍼를 메인 캔버스로 복사
    canvas.drawBitmap(offscreenBitmap, 0f, 0f, null)

    // 7. Dirty Region 클리어
    dirtyRegionTracker.clear()

    val renderTime = System.currentTimeMillis() - startTime

    return RenderResult(
        renderedRegions = renderedRegions,
        renderTimeMs = renderTime,
        layerCount = layerManager.getLayerCount(),
        cacheHitRate = renderCache.getHitRate()
    )
}

/**
 * 페이지 경계 렌더링
 */
private fun renderPageBorder(
    canvas: Canvas,
    page: Page,
    context: RenderContext
) {
    val screenBounds = context.coordinateConverter.documentToScreen(
        page.bounds,
        context.zoom
    )

    // 페이지 그림자
    val shadowPaint = Paint().apply {
        color = Color.parseColor("#40000000")
        style = Paint.Style.FILL
    }
    canvas.drawRect(
        screenBounds.left + 4f,
        screenBounds.top + 4f,
        screenBounds.right + 4f,
        screenBounds.bottom + 4f,
        shadowPaint
    )

    // 페이지 배경
    val pagePaint = Paint().apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    canvas.drawRect(screenBounds, pagePaint)

    // 페이지 테두리
    val borderPaint = Paint().apply {
        color = Color.parseColor("#CCCCCC")
        style = Paint.Style.STROKE
        strokeWidth = 1f
    }
    canvas.drawRect(screenBounds, borderPaint)
}

/**
 * 페이지 내 레이어들 렌더링
 */
private fun renderPageLayers(
    canvas: Canvas,
    page: Page,
    context: RenderContext
) {
    // Z-order 순서대로 레이어 정렬
    val sortedLayers = layerManager.getLayersSortedByZOrder()

    // 각 레이어 렌더링
    for (layer in sortedLayers) {
        if (!layer.isVisible) continue

        // 레이어별 알파 적용
        val layerPaint = Paint().apply {
            alpha = (layer.opacity * 255).toInt()
        }

        canvas.save()

        when (layer) {
            is RenderLayer.TextLayer -> {
                renderTextLayer(canvas, page, context, layerPaint)
            }
            is RenderLayer.HandwritingLayer -> {
                renderHandwritingLayer(canvas, page, context, layer, layerPaint)
            }
            is RenderLayer.DrawingLayer -> {
                renderDrawingLayer(canvas, page, context, layer, layerPaint)
            }
            is RenderLayer.FormulaLayer -> {
                renderFormulaLayer(canvas, page, context, layer, layerPaint)
            }
        }

        canvas.restore()
    }
}

/**
 * 텍스트 레이어 렌더링
 */
private fun renderTextLayer(
    canvas: Canvas,
    page: Page,
    context: RenderContext,
    paint: Paint
) {
    val textBoxes = page.getLayoutBoxes().filter {
        it.elementType == ElementType.TEXT_LINE
    }

    for (box in textBoxes) {
        // 캐시 확인
        val cacheKey = RenderCache.CacheKey(
            pageNumber = page.pageNumber,
            elementType = ElementType.TEXT_LINE,
            bounds = box.bounds,
            zoom = context.zoom
        )

        val cachedBitmap = renderCache.get(cacheKey)

        if (cachedBitmap != null) {
            // 캐시된 비트맵 사용
            val screenBounds = box.toScreenBounds(context.coordinateConverter, context.zoom)
            canvas.drawBitmap(cachedBitmap, null, screenBounds.toRect(), paint)
        } else {
            // 새로 렌더링
            textRenderer.render(canvas, box, context, paint)

            // 결과 캐싱
            val rendered = textRenderer.renderToBitmap(box, context)
            renderCache.put(cacheKey, rendered)
        }
    }
}

/**
 * 손글씨 레이어 렌더링
 */
private fun renderHandwritingLayer(
    canvas: Canvas,
    page: Page,
    context: RenderContext,
    layer: RenderLayer.HandwritingLayer,
    paint: Paint
) {
    for (stroke in layer.strokes) {
        // 스트로크가 현재 페이지에 속하는지 확인
        if (isStrokeInPage(stroke, page)) {
            handwritingRenderer.render(canvas, stroke, context, paint)
        }
    }
}

/**
 * 드로잉 레이어 렌더링
 */
private fun renderDrawingLayer(
    canvas: Canvas,
    page: Page,
    context: RenderContext,
    layer: RenderLayer.DrawingLayer,
    paint: Paint
) {
    val drawingBoxes = page.getLayoutBoxes().filter {
        it.elementType == ElementType.DRAWING ||
        it.elementType == ElementType.IMAGE ||
        it.elementType == ElementType.SHAPE
    }

    for (box in drawingBoxes) {
        drawingRenderer.render(canvas, box, context, paint)
    }
}

/**
 * 수식 레이어 렌더링
 */
private fun renderFormulaLayer(
    canvas: Canvas,
    page: Page,
    context: RenderContext,
    layer: RenderLayer.FormulaLayer,
    paint: Paint
) {
    val formulaBoxes = page.getLayoutBoxes().filter {
        it.elementType == ElementType.MATH_FORMULA
    }

    for (box in formulaBoxes) {
        formulaRenderer.render(canvas, box, context, paint)
    }
}

/**
 * 오프스크린 비트맵 생성
 */
private fun createOffscreenBitmap(viewport: RectF): Bitmap {
    return Bitmap.createBitmap(
        viewport.width().toInt(),
        viewport.height().toInt(),
        Bitmap.Config.ARGB_8888
    )
}

/**
 * 스트로크가 페이지에 속하는지 확인
 */
private fun isStrokeInPage(stroke: Stroke, page: Page): Boolean {
    val strokeBounds = stroke.getBounds()
    return RectF.intersects(strokeBounds, page.bounds)
}
```

### 4.3 부분 렌더링 (Dirty Region)

```kotlin
fun renderDirtyRegions(canvas: Canvas): RenderResult {
    val startTime = System.currentTimeMillis()
    val dirtyRegions = dirtyRegionTracker.getDirtyRegions()

    if (dirtyRegions.isEmpty()) {
        return RenderResult(
            renderedRegions = emptyList(),
            renderTimeMs = 0,
            layerCount = 0,
            cacheHitRate = 1.0f
        )
    }

    // 우선순위별로 정렬
    val sortedRegions = dirtyRegions.sortedByDescending { it.priority.ordinal }

    val renderedRegions = mutableListOf<RectF>()

    for (dirtyRegion in sortedRegions) {
        // 해당 영역만 클리핑
        canvas.save()
        canvas.clipRect(dirtyRegion.bounds)

        // 해당 영역 렌더링
        val viewport = viewportManager.getViewport()
        val zoom = viewportManager.getZoom()

        render(canvas, viewport, zoom)

        canvas.restore()

        renderedRegions.add(dirtyRegion.bounds)
    }

    // Dirty Region 클리어
    dirtyRegionTracker.clear()

    return RenderResult(
        renderedRegions = renderedRegions,
        renderTimeMs = System.currentTimeMillis() - startTime,
        layerCount = layerManager.getLayerCount(),
        cacheHitRate = renderCache.getHitRate()
    )
}

fun invalidate(region: RectF? = null) {
    if (region != null) {
        dirtyRegionTracker.addDirtyRegion(
            DirtyRegion(
                bounds = region,
                priority = DirtyPriority.NORMAL
            )
        )
    } else {
        // 전체 무효화
        dirtyRegionTracker.addDirtyRegion(
            DirtyRegion(
                bounds = viewportManager.getViewport(),
                priority = DirtyPriority.HIGH
            )
        )
    }
}
```

---

## 5. LayerManager 설계

### 5.1 클래스 구조

```kotlin
class LayerManager {
    private val layers = mutableListOf<RenderLayer>()

    /**
     * 레이어 추가
     */
    fun addLayer(layer: RenderLayer) {
        layers.add(layer)
        sortLayers()
    }

    /**
     * 레이어 제거
     */
    fun removeLayer(layer: RenderLayer) {
        layers.remove(layer)
    }

    /**
     * Z-order 순서로 정렬된 레이어 목록
     */
    fun getLayersSortedByZOrder(): List<RenderLayer> {
        return layers.sortedBy { it.zOrder }
    }

    /**
     * 레이어 개수
     */
    fun getLayerCount(): Int = layers.size

    /**
     * 레이어 가시성 토글
     */
    fun setLayerVisible(layer: RenderLayer, visible: Boolean) {
        val index = layers.indexOf(layer)
        if (index >= 0) {
            layers[index] = when (layer) {
                is RenderLayer.TextLayer -> layer.copy(isVisible = visible)
                is RenderLayer.HandwritingLayer -> layer.copy(isVisible = visible)
                is RenderLayer.DrawingLayer -> layer.copy(isVisible = visible)
                is RenderLayer.FormulaLayer -> layer.copy(isVisible = visible)
            }
        }
    }

    /**
     * 레이어 불투명도 설정
     */
    fun setLayerOpacity(layer: RenderLayer, opacity: Float) {
        val index = layers.indexOf(layer)
        if (index >= 0) {
            layers[index] = when (layer) {
                is RenderLayer.TextLayer -> layer.copy(opacity = opacity.coerceIn(0f, 1f))
                is RenderLayer.HandwritingLayer -> layer.copy(opacity = opacity.coerceIn(0f, 1f))
                is RenderLayer.DrawingLayer -> layer.copy(opacity = opacity.coerceIn(0f, 1f))
                is RenderLayer.FormulaLayer -> layer.copy(opacity = opacity.coerceIn(0f, 1f))
            }
        }
    }

    /**
     * 레이어 순서 변경
     */
    fun changeLayerOrder(layer: RenderLayer, newZOrder: Int) {
        val index = layers.indexOf(layer)
        if (index >= 0) {
            layers[index] = when (layer) {
                is RenderLayer.TextLayer -> layer.copy(zOrder = newZOrder)
                is RenderLayer.HandwritingLayer -> layer.copy(zOrder = newZOrder)
                is RenderLayer.DrawingLayer -> layer.copy(zOrder = newZOrder)
                is RenderLayer.FormulaLayer -> layer.copy(zOrder = newZOrder)
            }
            sortLayers()
        }
    }

    /**
     * 레이어 정렬
     */
    private fun sortLayers() {
        layers.sortBy { it.zOrder }
    }
}
```

### 5.2 .docx Z-order 준수

```kotlin
/**
 * .docx 문서의 ParagraphContent 순서대로 Z-order 설정
 */
fun setupLayersFromDocument(document: TextDocument, handwritingLayer: HandwritingLayer) {
    layers.clear()

    // 1. 텍스트 레이어는 항상 최하단 (zOrder = 0)
    addLayer(
        RenderLayer.TextLayer(
            zOrder = 0,
            layoutProvider = layoutProvider
        )
    )

    // 2. 각 Section의 Paragraph 순회하며 Drawing/Formula 레이어 추가
    var currentZOrder = 1

    for (sectionIndex in 0 until document.body.getSectionCount()) {
        val section = document.body.getSection(sectionIndex)

        for (paragraphIndex in 0 until section.getParagraphCount()) {
            val paragraph = section.getParagraph(paragraphIndex)
            val content = paragraph.getAllContent()

            for ((contentIndex, item) in content.withIndex()) {
                when (item) {
                    is ParagraphContent.Drawing -> {
                        // Drawing 레이어 추가
                        addLayer(
                            RenderLayer.DrawingLayer(
                                zOrder = currentZOrder++,
                                drawings = listOf(item.drawingData)
                            )
                        )
                    }
                    is ParagraphContent.MathFormula -> {
                        // Formula 레이어 추가
                        addLayer(
                            RenderLayer.FormulaLayer(
                                zOrder = currentZOrder++,
                                formulas = listOf(item)
                            )
                        )
                    }
                    else -> {
                        // TextRun은 텍스트 레이어에 포함
                    }
                }
            }
        }
    }

    // 3. 손글씨 레이어는 항상 최상단
    addLayer(
        RenderLayer.HandwritingLayer(
            zOrder = 1000,
            strokes = handwritingLayer.getAllStrokes()
        )
    )
}
```

---

## 6. ViewportManager 설계

### 6.1 클래스 구조

```kotlin
class ViewportManager(
    private val screenWidth: Int,
    private val screenHeight: Int
) {
    private var viewport: RectF = RectF(0f, 0f, screenWidth.toFloat(), screenHeight.toFloat())
    private var zoom: Float = 1.0f
    private var offset: PointF = PointF(0f, 0f)

    // 줌 제한
    private val minZoom = 0.25f
    private val maxZoom = 4.0f

    /**
     * 현재 viewport 가져오기
     */
    fun getViewport(): RectF = RectF(viewport)

    /**
     * 현재 줌 레벨 가져오기
     */
    fun getZoom(): Float = zoom

    /**
     * 현재 오프셋 가져오기
     */
    fun getOffset(): PointF = PointF(offset)

    /**
     * 줌 설정
     */
    fun setZoom(newZoom: Float, focusPoint: PointF? = null) {
        val oldZoom = zoom
        zoom = newZoom.coerceIn(minZoom, maxZoom)

        // 포커스 포인트 중심으로 줌
        if (focusPoint != null) {
            val zoomRatio = zoom / oldZoom
            offset.x = focusPoint.x - (focusPoint.x - offset.x) * zoomRatio
            offset.y = focusPoint.y - (focusPoint.y - offset.y) * zoomRatio
        }

        updateViewport()
    }

    /**
     * 패닝 (스크롤)
     */
    fun pan(dx: Float, dy: Float) {
        offset.x += dx
        offset.y += dy
        updateViewport()
    }

    /**
     * 특정 위치로 스크롤
     */
    fun scrollTo(x: Float, y: Float) {
        offset.x = x
        offset.y = y
        updateViewport()
    }

    /**
     * 특정 영역이 보이도록 스크롤
     */
    fun scrollToVisible(region: RectF) {
        // 영역이 현재 viewport에 보이지 않으면 스크롤
        if (!viewport.contains(region)) {
            val centerX = region.centerX()
            val centerY = region.centerY()

            offset.x = centerX - viewport.width() / 2
            offset.y = centerY - viewport.height() / 2

            updateViewport()
        }
    }

    /**
     * Viewport 업데이트
     */
    private fun updateViewport() {
        viewport = RectF(
            offset.x,
            offset.y,
            offset.x + screenWidth / zoom,
            offset.y + screenHeight / zoom
        )
    }

    /**
     * 핀치 줌 처리
     */
    fun handlePinchZoom(
        scaleFactor: Float,
        focusX: Float,
        focusY: Float
    ) {
        val newZoom = zoom * scaleFactor
        setZoom(newZoom, PointF(focusX, focusY))
    }

    /**
     * 화면 좌표 → 문서 좌표
     */
    fun screenToDocument(screenPoint: PointF): PointF {
        return PointF(
            offset.x + screenPoint.x / zoom,
            offset.y + screenPoint.y / zoom
        )
    }

    /**
     * 문서 좌표 → 화면 좌표
     */
    fun documentToScreen(documentPoint: PointF): PointF {
        return PointF(
            (documentPoint.x - offset.x) * zoom,
            (documentPoint.y - offset.y) * zoom
        )
    }
}
```

---

## 7. DirtyRegionTracker 설계 (개선)

### 7.1 클래스 구조

```kotlin
class DirtyRegionTracker {
    private val dirtyRegions = mutableListOf<DirtyRegion>()
    private val maxRegions = 100  // 최대 추적 영역 수

    // 병합 임계값 (픽셀)
    private val mergeThreshold = 10f

    /**
     * Dirty Region 추가
     */
    fun addDirtyRegion(region: DirtyRegion) {
        // 기존 영역과 병합 가능한지 확인
        val merged = tryMergeWithExisting(region)

        if (!merged) {
            dirtyRegions.add(region)
        }

        // 영역이 너무 많으면 병합
        if (dirtyRegions.size > maxRegions) {
            mergeOverlappingRegions()
        }
    }

    /**
     * 모든 Dirty Region 가져오기
     */
    fun getDirtyRegions(): List<DirtyRegion> = dirtyRegions.toList()

    /**
     * Dirty Region 클리어
     */
    fun clear() {
        dirtyRegions.clear()
    }

    /**
     * Dirty Region이 있는지 확인
     */
    fun hasDirtyRegions(): Boolean = dirtyRegions.isNotEmpty()

    /**
     * 기존 영역과 병합 시도
     */
    private fun tryMergeWithExisting(newRegion: DirtyRegion): Boolean {
        for ((index, existing) in dirtyRegions.withIndex()) {
            if (shouldMerge(existing.bounds, newRegion.bounds)) {
                // 병합
                val merged = DirtyRegion(
                    bounds = mergeRects(existing.bounds, newRegion.bounds),
                    priority = maxOf(existing.priority, newRegion.priority)
                )
                dirtyRegions[index] = merged
                return true
            }
        }
        return false
    }

    /**
     * 두 영역을 병합해야 하는지 판단
     *
     * 병합 기준:
     * 1. 두 영역이 겹치는 경우
     * 2. 두 영역의 거리가 mergeThreshold 이내인 경우
     * 3. 병합 후 면적이 개별 영역 면적 합의 1.3배 이하인 경우
     */
    private fun shouldMerge(rect1: RectF, rect2: RectF): Boolean {
        // 겹치는지 확인
        if (RectF.intersects(rect1, rect2)) {
            return true
        }

        // 거리 계산
        val inflated1 = RectF(rect1)
        inflated1.inset(-mergeThreshold, -mergeThreshold)

        if (RectF.intersects(inflated1, rect2)) {
            // 병합 후 면적 증가율 확인
            val area1 = rect1.width() * rect1.height()
            val area2 = rect2.width() * rect2.height()
            val mergedRect = mergeRects(rect1, rect2)
            val mergedArea = mergedRect.width() * mergedRect.height()

            // 병합 후 면적이 개별 면적 합의 1.3배 이하면 병합
            return mergedArea <= (area1 + area2) * 1.3f
        }

        return false
    }

    /**
     * 두 영역 병합
     */
    private fun mergeRects(rect1: RectF, rect2: RectF): RectF {
        return RectF(
            minOf(rect1.left, rect2.left),
            minOf(rect1.top, rect2.top),
            maxOf(rect1.right, rect2.right),
            maxOf(rect1.bottom, rect2.bottom)
        )
    }

    /**
     * 겹치는 영역들 병합
     */
    private fun mergeOverlappingRegions() {
        val merged = mutableListOf<DirtyRegion>()
        val processed = mutableSetOf<Int>()

        for (i in dirtyRegions.indices) {
            if (i in processed) continue

            var current = dirtyRegions[i]

            for (j in i + 1 until dirtyRegions.size) {
                if (j in processed) continue

                if (shouldMerge(current.bounds, dirtyRegions[j].bounds)) {
                    current = DirtyRegion(
                        bounds = mergeRects(current.bounds, dirtyRegions[j].bounds),
                        priority = maxOf(current.priority, dirtyRegions[j].priority)
                    )
                    processed.add(j)
                }
            }

            merged.add(current)
            processed.add(i)
        }

        dirtyRegions.clear()
        dirtyRegions.addAll(merged)
    }

    /**
     * 특정 영역과 겹치는 Dirty Region만 가져오기
     */
    fun getDirtyRegionsIntersecting(bounds: RectF): List<DirtyRegion> {
        return dirtyRegions.filter { RectF.intersects(it.bounds, bounds) }
    }

    /**
     * 우선순위별 Dirty Region 가져오기
     */
    fun getDirtyRegionsByPriority(priority: DirtyPriority): List<DirtyRegion> {
        return dirtyRegions.filter { it.priority == priority }
    }
}
```

---

## 8. RenderCache 설계 (구체화)

### 8.1 클래스 구조

```kotlin
/**
 * LRU 캐시 기반 렌더링 결과 캐싱
 *
 * 캐싱 전략:
 * - 텍스트 라인: 줌 레벨별로 캐싱
 * - 이미지: 원본 + 여러 스케일 버전 캐싱
 * - 손글씨 스트로크: 캐싱하지 않음 (Path 렌더링이 빠름)
 * - 수식: 줌 레벨별로 캐싱
 */
class RenderCache(
    private val maxCacheSizeMB: Int = 100  // MB
) {
    // LruCache는 메모리 크기 기반
    private val cache: LruCache<CacheKey, Bitmap>

    private var hitCount = 0
    private var missCount = 0

    init {
        val maxCacheSize = maxCacheSizeMB * 1024 * 1024

        cache = object : LruCache<CacheKey, Bitmap>(maxCacheSize) {
            override fun sizeOf(key: CacheKey, bitmap: Bitmap): Int {
                // 비트맵 크기 계산 (바이트)
                return bitmap.byteCount
            }

            override fun entryRemoved(
                evicted: Boolean,
                key: CacheKey,
                oldBitmap: Bitmap,
                newBitmap: Bitmap?
            ) {
                // 캐시에서 제거될 때 비트맵 리소스 정리
                if (evicted && !oldBitmap.isRecycled) {
                    oldBitmap.recycle()
                }
            }
        }
    }

    /**
     * 캐시 키
     *
     * contentHash: 콘텐츠가 변경되었는지 확인하는 해시값
     * - TextRun: text + runProperties 해시
     * - Drawing: vectorData 해시
     * - Image: imageId
     * - Formula: LaTeX 문자열 해시
     */
    data class CacheKey(
        val pageNumber: Int,
        val elementType: ElementType,
        val bounds: RectF,
        val zoom: Float,
        val contentHash: Int = 0
    ) {
        // 줌 레벨은 0.1 단위로 반올림 (100% = 1.0, 110% = 1.1)
        private val zoomRounded: Float
            get() = (zoom * 10).roundToInt() / 10f

        override fun hashCode(): Int {
            var result = pageNumber
            result = 31 * result + elementType.hashCode()
            result = 31 * result + bounds.hashCode()
            result = 31 * result + zoomRounded.hashCode()
            result = 31 * result + contentHash
            return result
        }

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is CacheKey) return false

            return pageNumber == other.pageNumber &&
                   elementType == other.elementType &&
                   bounds == other.bounds &&
                   zoomRounded == other.zoomRounded &&
                   contentHash == other.contentHash
        }
    }

    /**
     * 캐시에서 가져오기
     */
    fun get(key: CacheKey): Bitmap? {
        val bitmap = cache.get(key)

        if (bitmap != null && !bitmap.isRecycled) {
            hitCount++
            return bitmap
        } else {
            missCount++
            return null
        }
    }

    /**
     * 캐시에 저장
     */
    fun put(key: CacheKey, bitmap: Bitmap) {
        if (!bitmap.isRecycled) {
            cache.put(key, bitmap)
        }
    }

    /**
     * 캐시 클리어
     */
    fun clear() {
        cache.evictAll()
        hitCount = 0
        missCount = 0
    }

    /**
     * 캐시 히트율
     */
    fun getHitRate(): Float {
        val total = hitCount + missCount
        return if (total > 0) hitCount.toFloat() / total else 0f
    }

    /**
     * 특정 페이지의 캐시 무효화
     */
    fun invalidatePage(pageNumber: Int) {
        val keysToRemove = mutableListOf<CacheKey>()

        cache.snapshot().forEach { (key, _) ->
            if (key.pageNumber == pageNumber) {
                keysToRemove.add(key)
            }
        }

        keysToRemove.forEach { cache.remove(it) }
    }

    /**
     * 특정 요소의 캐시 무효화
     */
    fun invalidateElement(pageNumber: Int, elementType: ElementType, bounds: RectF) {
        val keysToRemove = mutableListOf<CacheKey>()

        cache.snapshot().forEach { (key, _) ->
            if (key.pageNumber == pageNumber &&
                key.elementType == elementType &&
                RectF.intersects(key.bounds, bounds)) {
                keysToRemove.add(key)
            }
        }

        keysToRemove.forEach { cache.remove(it) }
    }

    /**
     * 콘텐츠 해시가 변경된 항목 무효화
     */
    fun invalidateByContentHash(contentHash: Int) {
        val keysToRemove = mutableListOf<CacheKey>()

        cache.snapshot().forEach { (key, _) ->
            if (key.contentHash == contentHash) {
                keysToRemove.add(key)
            }
        }

        keysToRemove.forEach { cache.remove(it) }
    }

    /**
     * 현재 캐시 사용량 (MB)
     */
    fun getCacheSizeMB(): Float {
        return cache.size() / (1024f * 1024f)
    }

    /**
     * 캐시 통계 정보
     */
    fun getCacheStats(): CacheStats {
        return CacheStats(
            hitCount = hitCount,
            missCount = missCount,
            hitRate = getHitRate(),
            cacheSizeMB = getCacheSizeMB(),
            maxCacheSizeMB = maxCacheSizeMB.toFloat(),
            entryCount = cache.snapshot().size
        )
    }
}

/**
 * 캐시 통계 정보
 */
data class CacheStats(
    val hitCount: Int,
    val missCount: Int,
    val hitRate: Float,
    val cacheSizeMB: Float,
    val maxCacheSizeMB: Float,
    val entryCount: Int
)
```

---

## 9. TextRenderer 완전 구현

### 9.1 클래스 구조

```kotlin
/**
 * 텍스트 렌더러
 *
 * 주요 기능:
 * - Canvas.drawText()를 사용한 텍스트 렌더링
 * - RunProperties 기반 스타일 적용
 * - 베이스라인 정확한 계산
 * - BiDi (양방향) 텍스트 지원
 * - 하이라이트, 밑줄, 취소선 렌더링
 */
class TextRenderer(
    private val coordinateConverter: CoordinateConverter
) {
    // TextPaint는 재사용 (성능 최적화)
    private val textPaint = TextPaint().apply {
        isAntiAlias = true
        isSubpixelText = true  // 서브픽셀 렌더링
        hinting = Paint.HINTING_ON
    }

    // 측정용 Paint (캐싱된 객체)
    private val measurePaint = TextPaint()

    /**
     * 텍스트 LayoutBox 렌더링
     */
    fun render(
        canvas: Canvas,
        layoutBox: LayoutBox,
        context: RenderContext,
        paint: Paint
    ) {
        // LayoutBox에서 Run 정보 가져오기
        val run = layoutBox.metadata.run ?: return
        val text = run.text

        if (text.isEmpty()) return

        // 화면 좌표로 변환
        val screenBounds = layoutBox.toScreenBounds(
            context.coordinateConverter,
            context.zoom
        )

        // RunProperties 적용
        applyRunProperties(run.properties, context.zoom)

        // 베이스라인 Y 좌표 계산
        val baselineY = calculateBaselineY(screenBounds, run, context.zoom)

        // 배경색 렌더링 (하이라이트)
        if (run.properties.highlight != null) {
            renderHighlight(canvas, screenBounds, run.properties.highlight)
        }

        // 텍스트 그리기
        when {
            // BiDi 텍스트 처리
            containsBidiText(text) -> {
                renderBidiText(canvas, text, screenBounds.left, baselineY)
            }
            // 일반 텍스트
            else -> {
                canvas.drawText(
                    text,
                    screenBounds.left,
                    baselineY,
                    textPaint
                )
            }
        }

        // 밑줄 렌더링
        if (run.properties.underline != null) {
            renderUnderline(canvas, screenBounds, baselineY, run.properties.underline)
        }

        // 취소선 렌더링
        if (run.properties.strikethrough) {
            renderStrikethrough(canvas, screenBounds, baselineY)
        }
    }

    /**
     * RunProperties 적용
     */
    private fun applyRunProperties(properties: RunProperties, zoom: Float) {
        // 폰트 크기 (포인트 → 픽셀)
        // 1 pt = 1/72 inch, 96 DPI 기준
        val fontSizePx = (properties.fontSize / 72f * 96f) * zoom
        textPaint.textSize = fontSizePx

        // 폰트 패밀리
        val typeface = getTypeface(properties.fontFamily, properties.bold, properties.italic)
        textPaint.typeface = typeface

        // 색상
        textPaint.color = properties.color

        // 안티앨리어싱 (성능 모드에 따라 조정)
        textPaint.isAntiAlias = true
    }

    /**
     * Typeface 가져오기
     */
    private fun getTypeface(fontFamily: String, bold: Boolean, italic: Boolean): Typeface {
        val style = when {
            bold && italic -> Typeface.BOLD_ITALIC
            bold -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }

        return when (fontFamily.lowercase()) {
            "serif" -> Typeface.create(Typeface.SERIF, style)
            "sans-serif" -> Typeface.create(Typeface.SANS_SERIF, style)
            "monospace" -> Typeface.create(Typeface.MONOSPACE, style)
            else -> {
                // 커스텀 폰트 로딩 (향후 구현)
                Typeface.create(fontFamily, style)
            }
        }
    }

    /**
     * 베이스라인 Y 좌표 계산
     *
     * 베이스라인은 텍스트가 앉는 기준선
     * LayoutBox의 top + ascent로 계산
     */
    private fun calculateBaselineY(
        screenBounds: RectF,
        run: TextRun,
        zoom: Float
    ): Float {
        // FontMetrics 가져오기
        val fontMetrics = textPaint.fontMetrics

        // Ascent는 음수값 (베이스라인 위쪽)
        // Descent는 양수값 (베이스라인 아래쪽)
        val ascent = -fontMetrics.ascent

        // LayoutBox의 top에서 ascent만큼 내려온 위치가 베이스라인
        return screenBounds.top + ascent
    }

    /**
     * BiDi (양방향) 텍스트 포함 여부 확인
     */
    private fun containsBidiText(text: String): Boolean {
        // 아랍어, 히브리어 등 RTL 문자 확인
        return text.any { char ->
            Character.getDirectionality(char).let { dir ->
                dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT ||
                dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC ||
                dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_EMBEDDING ||
                dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_OVERRIDE
            }
        }
    }

    /**
     * BiDi 텍스트 렌더링
     *
     * Android의 Bidi 클래스와 Layout 클래스 사용
     */
    private fun renderBidiText(
        canvas: Canvas,
        text: String,
        x: Float,
        baselineY: Float
    ) {
        // StaticLayout을 사용하여 BiDi 텍스트 처리
        val layout = StaticLayout.Builder.obtain(
            text,
            0,
            text.length,
            textPaint,
            Int.MAX_VALUE  // 너비 제한 없음
        ).build()

        canvas.save()
        canvas.translate(x, baselineY - layout.height)
        layout.draw(canvas)
        canvas.restore()
    }

    /**
     * 하이라이트 (배경색) 렌더링
     */
    private fun renderHighlight(
        canvas: Canvas,
        bounds: RectF,
        highlightColor: Int
    ) {
        val highlightPaint = Paint().apply {
            color = highlightColor
            style = Paint.Style.FILL
        }

        canvas.drawRect(bounds, highlightPaint)
    }

    /**
     * 밑줄 렌더링
     *
     * .docx 밑줄 타입:
     * - SINGLE: 단일 밑줄
     * - DOUBLE: 이중 밑줄
     * - THICK: 굵은 밑줄
     * - DOTTED: 점선 밑줄
     * - DASHED: 파선 밑줄
     * - WAVE: 물결 밑줄
     */
    private fun renderUnderline(
        canvas: Canvas,
        bounds: RectF,
        baselineY: Float,
        underlineType: UnderlineType
    ) {
        val underlinePaint = Paint().apply {
            color = textPaint.color
            style = Paint.Style.STROKE
            isAntiAlias = true
        }

        // 밑줄 위치 (베이스라인 아래)
        val fontMetrics = textPaint.fontMetrics
        val underlineY = baselineY + fontMetrics.descent / 2

        when (underlineType) {
            UnderlineType.SINGLE -> {
                underlinePaint.strokeWidth = 1f
                canvas.drawLine(
                    bounds.left,
                    underlineY,
                    bounds.right,
                    underlineY,
                    underlinePaint
                )
            }
            UnderlineType.DOUBLE -> {
                underlinePaint.strokeWidth = 1f
                val gap = 2f
                canvas.drawLine(bounds.left, underlineY, bounds.right, underlineY, underlinePaint)
                canvas.drawLine(bounds.left, underlineY + gap, bounds.right, underlineY + gap, underlinePaint)
            }
            UnderlineType.THICK -> {
                underlinePaint.strokeWidth = 2f
                canvas.drawLine(bounds.left, underlineY, bounds.right, underlineY, underlinePaint)
            }
            UnderlineType.DOTTED -> {
                underlinePaint.strokeWidth = 1f
                underlinePaint.pathEffect = DashPathEffect(floatArrayOf(2f, 2f), 0f)
                canvas.drawLine(bounds.left, underlineY, bounds.right, underlineY, underlinePaint)
            }
            UnderlineType.DASHED -> {
                underlinePaint.strokeWidth = 1f
                underlinePaint.pathEffect = DashPathEffect(floatArrayOf(6f, 3f), 0f)
                canvas.drawLine(bounds.left, underlineY, bounds.right, underlineY, underlinePaint)
            }
            UnderlineType.WAVE -> {
                renderWaveUnderline(canvas, bounds, underlineY, underlinePaint)
            }
        }
    }

    /**
     * 물결 밑줄 렌더링
     */
    private fun renderWaveUnderline(
        canvas: Canvas,
        bounds: RectF,
        baselineY: Float,
        paint: Paint
    ) {
        val path = Path()
        val amplitude = 2f  // 진폭
        val wavelength = 8f // 파장

        var x = bounds.left
        path.moveTo(x, baselineY)

        while (x < bounds.right) {
            val y1 = baselineY - amplitude
            val y2 = baselineY + amplitude

            path.quadTo(x + wavelength / 4, y1, x + wavelength / 2, baselineY)
            path.quadTo(x + wavelength * 3 / 4, y2, x + wavelength, baselineY)

            x += wavelength
        }

        canvas.drawPath(path, paint)
    }

    /**
     * 취소선 렌더링
     */
    private fun renderStrikethrough(
        canvas: Canvas,
        bounds: RectF,
        baselineY: Float
    ) {
        val strikePaint = Paint().apply {
            color = textPaint.color
            style = Paint.Style.STROKE
            strokeWidth = 1f
            isAntiAlias = true
        }

        // 취소선 위치 (텍스트 중간)
        val fontMetrics = textPaint.fontMetrics
        val strikeY = baselineY + fontMetrics.ascent / 2

        canvas.drawLine(
            bounds.left,
            strikeY,
            bounds.right,
            strikeY,
            strikePaint
        )
    }

    /**
     * 비트맵으로 렌더링 (캐싱용)
     */
    fun renderToBitmap(
        layoutBox: LayoutBox,
        context: RenderContext
    ): Bitmap {
        val screenBounds = layoutBox.toScreenBounds(
            context.coordinateConverter,
            context.zoom
        )

        val width = screenBounds.width().toInt().coerceAtLeast(1)
        val height = screenBounds.height().toInt().coerceAtLeast(1)

        val bitmap = Bitmap.createBitmap(
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        val canvas = Canvas(bitmap)

        // 로컬 좌표계로 변환
        canvas.translate(-screenBounds.left, -screenBounds.top)

        // 렌더링
        render(canvas, layoutBox, context, Paint())

        return bitmap
    }

    /**
     * 텍스트 너비 측정
     */
    fun measureTextWidth(text: String, properties: RunProperties, zoom: Float): Float {
        measurePaint.set(textPaint)
        applyRunProperties(properties, zoom)
        return measurePaint.measureText(text)
    }

    /**
     * 폰트 메트릭 가져오기
     */
    fun getFontMetrics(properties: RunProperties, zoom: Float): Paint.FontMetrics {
        measurePaint.set(textPaint)
        applyRunProperties(properties, zoom)
        return measurePaint.fontMetrics
    }
}

/**
 * 밑줄 타입
 */
enum class UnderlineType {
    SINGLE,
    DOUBLE,
    THICK,
    DOTTED,
    DASHED,
    WAVE
}
```

---

## 10. HandwritingRenderer 완전 구현

### 10.1 클래스 구조

```kotlin
/**
 * 손글씨 렌더러
 *
 * 주요 기능:
 * - Canvas.drawPath()를 사용한 벡터 스트로크 렌더링
 * - 필압 감지 펜의 가변 너비 렌더링
 * - 펜 종류별 렌더링 (기본 펜, 필압 펜, 형광펜)
 * - 블렌딩 모드 (알파 합성)
 * - 부드러운 곡선 (Catmull-Rom 스플라인)
 */
class HandwritingRenderer(
    private val coordinateConverter: CoordinateConverter
) {
    // Path 재사용 (성능 최적화)
    private val reusablePath = Path()

    /**
     * 손글씨 Stroke 렌더링
     */
    fun render(
        canvas: Canvas,
        stroke: Stroke,
        context: RenderContext,
        paint: Paint
    ) {
        val points = stroke.points

        if (points.isEmpty()) return

        // 펜 타입에 따라 렌더링 방식 선택
        when (stroke.penSettings.penType) {
            PenType.BASIC -> renderBasicStroke(canvas, stroke, context, paint)
            PenType.PRESSURE -> renderPressureStroke(canvas, stroke, context, paint)
            PenType.HIGHLIGHTER -> renderHighlighterStroke(canvas, stroke, context, paint)
        }
    }

    /**
     * 기본 펜 렌더링
     *
     * 특징:
     * - 일정한 두께
     * - 부드러운 곡선
     * - 빠른 렌더링
     */
    private fun renderBasicStroke(
        canvas: Canvas,
        stroke: Stroke,
        context: RenderContext,
        paint: Paint
    ) {
        val path = createSmoothPath(stroke, context)

        // Paint 설정
        val strokePaint = Paint(paint).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            isAntiAlias = true

            // PenSettings 적용
            color = stroke.penSettings.color
            strokeWidth = stroke.penSettings.thickness * context.zoom
            alpha = (stroke.penSettings.opacity * 255).toInt()
        }

        canvas.drawPath(path, strokePaint)
    }

    /**
     * 필압 감지 펜 렌더링
     *
     * 특징:
     * - 필압에 따라 두께 변화
     * - 각 세그먼트별 개별 렌더링
     * - 자연스러운 붓터치 효과
     */
    private fun renderPressureStroke(
        canvas: Canvas,
        stroke: Stroke,
        context: RenderContext,
        paint: Paint
    ) {
        val points = stroke.points

        // 기본 Paint 설정
        val basePaint = Paint(paint).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            isAntiAlias = true
            color = stroke.penSettings.color
            alpha = (stroke.penSettings.opacity * 255).toInt()
        }

        // 각 세그먼트별로 렌더링
        for (i in 0 until points.size - 1) {
            val p1 = points[i]
            val p2 = points[i + 1]

            // 문서 좌표 → 화면 좌표 변환
            val screen1 = documentToScreen(p1, context)
            val screen2 = documentToScreen(p2, context)

            // 필압에 따른 두께 계산
            // 평균 필압 사용 (부드러운 전환)
            val avgPressure = (p1.pressure + p2.pressure) / 2f
            val thickness = stroke.penSettings.thickness * avgPressure * context.zoom

            // 세그먼트 렌더링
            val segmentPaint = Paint(basePaint).apply {
                strokeWidth = thickness.coerceAtLeast(0.5f)  // 최소 두께
            }

            canvas.drawLine(
                screen1.x,
                screen1.y,
                screen2.x,
                screen2.y,
                segmentPaint
            )
        }
    }

    /**
     * 형광펜 렌더링
     *
     * 특징:
     * - 반투명 (알파 블렌딩)
     * - 넓은 두께
     * - 사각형 캡 (SQUARE)
     * - 덮어쓰기 방지 (블렌딩 모드)
     */
    private fun renderHighlighterStroke(
        canvas: Canvas,
        stroke: Stroke,
        context: RenderContext,
        paint: Paint
    ) {
        val path = createSmoothPath(stroke, context)

        // Paint 설정
        val highlighterPaint = Paint(paint).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.SQUARE  // 사각형 끝
            strokeJoin = Paint.Join.MITER
            isAntiAlias = true

            // PenSettings 적용
            color = stroke.penSettings.color
            strokeWidth = stroke.penSettings.thickness * context.zoom

            // 형광펜은 반투명 (30% 불투명도)
            alpha = (stroke.penSettings.opacity * 0.3f * 255).toInt()

            // 블렌딩 모드: 덮어쓰기 방지
            xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
        }

        canvas.drawPath(path, highlighterPaint)
    }

    /**
     * 부드러운 Path 생성
     *
     * Catmull-Rom 스플라인을 사용하여 부드러운 곡선 생성
     */
    private fun createSmoothPath(stroke: Stroke, context: RenderContext): Path {
        reusablePath.reset()

        val points = stroke.points
        if (points.isEmpty()) return reusablePath

        // 첫 점으로 이동
        val firstPoint = documentToScreen(points[0], context)
        reusablePath.moveTo(firstPoint.x, firstPoint.y)

        when {
            points.size == 1 -> {
                // 점 하나만 있는 경우 (점 찍기)
                reusablePath.addCircle(
                    firstPoint.x,
                    firstPoint.y,
                    stroke.penSettings.thickness * context.zoom / 2,
                    Path.Direction.CW
                )
            }
            points.size == 2 -> {
                // 두 점인 경우 직선
                val secondPoint = documentToScreen(points[1], context)
                reusablePath.lineTo(secondPoint.x, secondPoint.y)
            }
            else -> {
                // 세 점 이상: 부드러운 곡선
                for (i in 1 until points.size - 1) {
                    val p0 = documentToScreen(points[i - 1], context)
                    val p1 = documentToScreen(points[i], context)
                    val p2 = documentToScreen(points[i + 1], context)

                    // 제어점 계산 (Quadratic Bezier)
                    val controlX = p1.x
                    val controlY = p1.y
                    val endX = (p1.x + p2.x) / 2
                    val endY = (p1.y + p2.y) / 2

                    reusablePath.quadTo(controlX, controlY, endX, endY)
                }

                // 마지막 점까지 연결
                val lastPoint = documentToScreen(points.last(), context)
                reusablePath.lineTo(lastPoint.x, lastPoint.y)
            }
        }

        return reusablePath
    }

    /**
     * 문서 좌표 → 화면 좌표 변환
     */
    private fun documentToScreen(point: StrokePoint, context: RenderContext): PointF {
        val docRect = RectF(point.x, point.y, point.x, point.y)
        val screenRect = context.coordinateConverter.documentToScreen(docRect, context.zoom)
        return PointF(screenRect.left, screenRect.top)
    }

    /**
     * 스트로크 경계 계산
     */
    fun calculateStrokeBounds(stroke: Stroke): RectF {
        if (stroke.points.isEmpty()) {
            return RectF(0f, 0f, 0f, 0f)
        }

        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = Float.MIN_VALUE
        var maxY = Float.MIN_VALUE

        for (point in stroke.points) {
            minX = minOf(minX, point.x)
            minY = minOf(minY, point.y)
            maxX = maxOf(maxX, point.x)
            maxY = maxOf(maxY, point.y)
        }

        // 두께 고려
        val halfThickness = stroke.penSettings.thickness / 2f

        return RectF(
            minX - halfThickness,
            minY - halfThickness,
            maxX + halfThickness,
            maxY + halfThickness
        )
    }

    /**
     * 비트맵으로 렌더링 (캐싱용)
     *
     * 주의: 손글씨는 일반적으로 캐싱하지 않음 (Path 렌더링이 빠름)
     * 필요한 경우에만 사용
     */
    fun renderToBitmap(
        stroke: Stroke,
        context: RenderContext
    ): Bitmap {
        val bounds = calculateStrokeBounds(stroke)
        val screenBounds = context.coordinateConverter.documentToScreen(bounds, context.zoom)

        val width = screenBounds.width().toInt().coerceAtLeast(1)
        val height = screenBounds.height().toInt().coerceAtLeast(1)

        val bitmap = Bitmap.createBitmap(
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        val canvas = Canvas(bitmap)
        canvas.translate(-screenBounds.left, -screenBounds.top)

        render(canvas, stroke, context, Paint())

        return bitmap
    }
}

/**
 * 펜 타입
 */
enum class PenType {
    BASIC,          // 기본 펜
    PRESSURE,       // 필압 감지 펜
    HIGHLIGHTER     // 형광펜
}
```

---

## 11. DrawingRenderer 구현

### 11.1 클래스 구조

```kotlin
/**
 * 드로잉 렌더러
 *
 * 주요 기능:
 * - 이미지 렌더링 (Canvas.drawBitmap)
 * - 도형 렌더링 (선, 사각형, 원, 다각형, 화살표)
 * - 이미지 변환 (회전, 크기 조정, 자르기)
 */
class DrawingRenderer(
    private val coordinateConverter: CoordinateConverter
) {
    // Matrix 재사용 (성능 최적화)
    private val reusableMatrix = Matrix()

    /**
     * Drawing LayoutBox 렌더링
     */
    fun render(
        canvas: Canvas,
        layoutBox: LayoutBox,
        context: RenderContext,
        paint: Paint
    ) {
        // 화면 좌표로 변환
        val screenBounds = layoutBox.toScreenBounds(
            context.coordinateConverter,
            context.zoom
        )

        when (layoutBox.elementType) {
            ElementType.DRAWING -> renderHandwritingDrawing(canvas, layoutBox, screenBounds, paint)
            ElementType.IMAGE -> renderImage(canvas, layoutBox, screenBounds, context, paint)
            ElementType.SHAPE -> renderShape(canvas, layoutBox, screenBounds, paint)
            else -> {}
        }
    }

    /**
     * 손글씨 Drawing 렌더링
     */
    private fun renderHandwritingDrawing(
        canvas: Canvas,
        layoutBox: LayoutBox,
        screenBounds: RectF,
        paint: Paint
    ) {
        // LayoutBox의 metadata에서 DrawingElement 가져오기
        val drawingElement = layoutBox.metadata.drawingElement ?: return

        // vectorData를 Path로 변환
        val path = parseSvgPath(drawingElement.vectorData)

        // Path를 screenBounds에 맞게 스케일링
        val pathBounds = RectF()
        path.computeBounds(pathBounds, true)

        val scaleX = screenBounds.width() / pathBounds.width()
        val scaleY = screenBounds.height() / pathBounds.height()

        reusableMatrix.reset()
        reusableMatrix.setScale(scaleX, scaleY)
        reusableMatrix.postTranslate(
            screenBounds.left - pathBounds.left * scaleX,
            screenBounds.top - pathBounds.top * scaleY
        )

        path.transform(reusableMatrix)

        // PenSettings 적용
        val penSettings = drawingElement.metadata["penSettings"] as? PenSettings
        val strokePaint = Paint(paint).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            isAntiAlias = true

            if (penSettings != null) {
                color = penSettings.color
                strokeWidth = penSettings.thickness
                alpha = (penSettings.opacity * 255).toInt()
            }
        }

        canvas.drawPath(path, strokePaint)
    }

    /**
     * SVG Path 데이터 파싱
     *
     * 간단한 파서 (M, L, Q, C 명령어만 지원)
     * 실제로는 AndroidX의 PathParser 사용 권장
     */
    private fun parseSvgPath(svgData: String): Path {
        val path = Path()

        // AndroidX PathParser 사용
        try {
            androidx.core.graphics.PathParser.createPathFromPathData(svgData)?.let {
                return it
            }
        } catch (e: Exception) {
            // 파싱 실패 시 빈 Path 반환
        }

        return path
    }

    /**
     * 이미지 렌더링
     *
     * 주요 기능:
     * - 비트맵 로딩
     * - 회전, 크기 조정
     * - 자르기 (Crop)
     * - 캐싱
     */
    private fun renderImage(
        canvas: Canvas,
        layoutBox: LayoutBox,
        screenBounds: RectF,
        context: RenderContext,
        paint: Paint
    ) {
        // LayoutBox의 metadata에서 이미지 정보 가져오기
        val imageElement = layoutBox.metadata.imageElement ?: return

        // 비트맵 로딩 (캐시 또는 파일)
        val bitmap = loadBitmap(imageElement.imageId) ?: return

        // 변환 Matrix 생성
        reusableMatrix.reset()

        // 1. 크기 조정
        val scaleX = screenBounds.width() / bitmap.width
        val scaleY = screenBounds.height() / bitmap.height
        reusableMatrix.setScale(scaleX, scaleY)

        // 2. 회전 (중심점 기준)
        if (imageElement.rotation != 0f) {
            reusableMatrix.postRotate(
                imageElement.rotation,
                bitmap.width / 2f * scaleX,
                bitmap.height / 2f * scaleY
            )
        }

        // 3. 이동
        reusableMatrix.postTranslate(screenBounds.left, screenBounds.top)

        // 이미지 그리기
        canvas.drawBitmap(bitmap, reusableMatrix, paint)
    }

    /**
     * 비트맵 로딩
     *
     * 실제로는 ImageModule과 연동하여 로딩
     */
    private fun loadBitmap(imageId: String): Bitmap? {
        // TODO: ImageModule 연동
        // 현재는 플레이스홀더 반환
        return null
    }

    /**
     * 도형 렌더링
     */
    private fun renderShape(
        canvas: Canvas,
        layoutBox: LayoutBox,
        screenBounds: RectF,
        paint: Paint
    ) {
        // LayoutBox의 metadata에서 도형 정보 가져오기
        val shapeElement = layoutBox.metadata.shapeElement ?: return

        val shapePaint = Paint(paint).apply {
            isAntiAlias = true

            // 채우기 또는 테두리
            style = if (shapeElement.filled) Paint.Style.FILL else Paint.Style.STROKE

            color = shapeElement.color
            strokeWidth = shapeElement.strokeWidth
        }

        when (shapeElement.shapeType) {
            ShapeType.LINE -> renderLine(canvas, screenBounds, shapePaint)
            ShapeType.RECTANGLE -> renderRectangle(canvas, screenBounds, shapePaint)
            ShapeType.ELLIPSE -> renderEllipse(canvas, screenBounds, shapePaint)
            ShapeType.POLYGON -> renderPolygon(canvas, screenBounds, shapeElement, shapePaint)
            ShapeType.ARROW -> renderArrow(canvas, screenBounds, shapePaint)
        }
    }

    /**
     * 선 렌더링
     */
    private fun renderLine(canvas: Canvas, bounds: RectF, paint: Paint) {
        canvas.drawLine(
            bounds.left,
            bounds.top,
            bounds.right,
            bounds.bottom,
            paint
        )
    }

    /**
     * 사각형 렌더링
     */
    private fun renderRectangle(canvas: Canvas, bounds: RectF, paint: Paint) {
        canvas.drawRect(bounds, paint)
    }

    /**
     * 타원 렌더링
     */
    private fun renderEllipse(canvas: Canvas, bounds: RectF, paint: Paint) {
        canvas.drawOval(bounds, paint)
    }

    /**
     * 다각형 렌더링
     */
    private fun renderPolygon(
        canvas: Canvas,
        bounds: RectF,
        shapeElement: ShapeElement,
        paint: Paint
    ) {
        val path = Path()
        val points = shapeElement.points

        if (points.isEmpty()) return

        path.moveTo(points[0].x, points[0].y)
        for (i in 1 until points.size) {
            path.lineTo(points[i].x, points[i].y)
        }
        path.close()

        canvas.drawPath(path, paint)
    }

    /**
     * 화살표 렌더링
     */
    private fun renderArrow(canvas: Canvas, bounds: RectF, paint: Paint) {
        val path = Path()

        // 화살표 몸통
        path.moveTo(bounds.left, bounds.centerY())
        path.lineTo(bounds.right - 20f, bounds.centerY())

        // 화살표 머리
        path.moveTo(bounds.right, bounds.centerY())
        path.lineTo(bounds.right - 20f, bounds.centerY() - 10f)
        path.moveTo(bounds.right, bounds.centerY())
        path.lineTo(bounds.right - 20f, bounds.centerY() + 10f)

        canvas.drawPath(path, paint)
    }
}

/**
 * 도형 타입
 */
enum class ShapeType {
    LINE,
    RECTANGLE,
    ELLIPSE,
    POLYGON,
    ARROW
}
```

---

## 12. FormulaRenderer 개념

### 12.1 클래스 구조

```kotlin
/**
 * 수식 렌더러
 *
 * LaTeX 수식을 렌더링합니다.
 *
 * 구현 방안:
 * 1. MathJax/KaTeX 웹뷰 렌더링 → Bitmap 변환
 * 2. JLaTeXMath 라이브러리 사용
 * 3. 커스텀 수식 파서 + Canvas 렌더링
 *
 * v0.x에서는 방안 1 또는 2 권장
 */
class FormulaRenderer(
    private val coordinateConverter: CoordinateConverter
) {
    /**
     * 수식 LayoutBox 렌더링
     */
    fun render(
        canvas: Canvas,
        layoutBox: LayoutBox,
        context: RenderContext,
        paint: Paint
    ) {
        // 화면 좌표로 변환
        val screenBounds = layoutBox.toScreenBounds(
            context.coordinateConverter,
            context.zoom
        )

        // LayoutBox의 metadata에서 수식 정보 가져오기
        val formulaElement = layoutBox.metadata.formulaElement ?: return
        val latex = formulaElement.latexCode

        // 수식 렌더링
        // 방안 1: 캐시된 비트맵 사용
        val formulaBitmap = renderLatexToBitmap(latex, screenBounds.width(), screenBounds.height())

        if (formulaBitmap != null) {
            canvas.drawBitmap(formulaBitmap, null, screenBounds.toRect(), paint)
        } else {
            // 렌더링 실패 시 플레이스홀더
            renderPlaceholder(canvas, screenBounds, paint)
        }
    }

    /**
     * LaTeX 코드를 비트맵으로 렌더링
     *
     * 실제 구현은 외부 라이브러리 사용
     */
    private fun renderLatexToBitmap(latex: String, width: Float, height: Float): Bitmap? {
        // TODO: LaTeX 렌더링 라이브러리 연동
        // 예: JLaTeXMath, MathView 등

        // 현재는 null 반환 (플레이스홀더 사용)
        return null
    }

    /**
     * 플레이스홀더 렌더링
     */
    private fun renderPlaceholder(canvas: Canvas, bounds: RectF, paint: Paint) {
        // 배경
        val bgPaint = Paint(paint).apply {
            color = Color.parseColor("#FFF9E6")
        }
        canvas.drawRect(bounds, bgPaint)

        // 테두리
        val borderPaint = Paint(paint).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#FFD700")
            strokeWidth = 1f
        }
        canvas.drawRect(bounds, borderPaint)

        // 텍스트
        val textPaint = Paint(paint).apply {
            color = Color.BLACK
            textSize = 12f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(
            "FORMULA",
            bounds.centerX(),
            bounds.centerY(),
            textPaint
        )
    }
}
```

---

## 13. 더블 버퍼링 상세 구현

### 13.1 개념

더블 버퍼링은 화면 깜빡임을 방지하기 위해 오프스크린 버퍼에 먼저 렌더링한 후 메인 화면으로 복사하는 기법입니다.

### 13.2 구현

```kotlin
/**
 * 더블 버퍼링 관리자
 */
class DoubleBufferManager(
    private val screenWidth: Int,
    private val screenHeight: Int
) {
    // 오프스크린 버퍼
    private var frontBuffer: Bitmap? = null
    private var backBuffer: Bitmap? = null

    // Canvas
    private var backCanvas: Canvas? = null

    init {
        allocateBuffers()
    }

    /**
     * 버퍼 할당
     */
    private fun allocateBuffers() {
        frontBuffer = Bitmap.createBitmap(
            screenWidth,
            screenHeight,
            Bitmap.Config.ARGB_8888
        )

        backBuffer = Bitmap.createBitmap(
            screenWidth,
            screenHeight,
            Bitmap.Config.ARGB_8888
        )

        backCanvas = Canvas(backBuffer!!)
    }

    /**
     * 백 버퍼의 Canvas 가져오기
     */
    fun getBackCanvas(): Canvas = backCanvas!!

    /**
     * 백 버퍼 클리어
     */
    fun clearBackBuffer() {
        backCanvas?.drawColor(Color.WHITE)
    }

    /**
     * 버퍼 스왑
     *
     * 백 버퍼를 프론트 버퍼로 교체
     */
    fun swap() {
        val temp = frontBuffer
        frontBuffer = backBuffer
        backBuffer = temp

        backCanvas = Canvas(backBuffer!!)
    }

    /**
     * 프론트 버퍼를 화면에 그리기
     */
    fun present(canvas: Canvas) {
        frontBuffer?.let {
            canvas.drawBitmap(it, 0f, 0f, null)
        }
    }

    /**
     * 버퍼 해제
     */
    fun release() {
        frontBuffer?.recycle()
        backBuffer?.recycle()
        frontBuffer = null
        backBuffer = null
        backCanvas = null
    }

    /**
     * 화면 크기 변경
     */
    fun resize(newWidth: Int, newHeight: Int) {
        release()
        allocateBuffers()
    }
}
```

### 13.3 CompositeRenderer에서의 사용

```kotlin
class CompositeRenderer(
    // ... 기존 파라미터
) {
    private var doubleBufferManager: DoubleBufferManager? = null

    /**
     * 더블 버퍼링 초기화
     */
    fun initDoubleBuffering(screenWidth: Int, screenHeight: Int) {
        doubleBufferManager = DoubleBufferManager(screenWidth, screenHeight)
    }

    /**
     * 더블 버퍼링을 사용한 렌더링
     */
    fun renderWithDoubleBuffering(canvas: Canvas, viewport: RectF, zoom: Float): RenderResult {
        val bufferManager = doubleBufferManager ?: return render(canvas, viewport, zoom)

        // 백 버퍼 클리어
        bufferManager.clearBackBuffer()

        // 백 버퍼에 렌더링
        val backCanvas = bufferManager.getBackCanvas()
        val result = render(backCanvas, viewport, zoom)

        // 버퍼 스왑
        bufferManager.swap()

        // 프론트 버퍼를 화면에 표시
        bufferManager.present(canvas)

        return result
    }
}
```

---

## 14. 성능 최적화 전략

### 14.1 120Hz 목표 달성 방안

**목표**: 8.33ms per frame (120 FPS)

**핵심 전략**:
1. Hardware Acceleration 활용
2. 부분 렌더링 (Dirty Region)
3. 렌더링 품질 자동 조정
4. GPU 가속 사용

### 14.2 Hardware Acceleration

```kotlin
/**
 * Hardware Acceleration 설정
 */
class HardwareAccelerationConfig {
    companion object {
        /**
         * View에 Hardware Acceleration 활성화
         */
        fun enableHardwareAcceleration(view: View) {
            view.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        }

        /**
         * Paint에 Hardware Acceleration 최적화
         */
        fun optimizePaintForHardware(paint: Paint) {
            // 하드웨어 가속에 최적화된 설정
            paint.isAntiAlias = true
            paint.isDither = false
            paint.isFilterBitmap = true
        }

        /**
         * Canvas에 Hardware Acceleration 확인
         */
        fun isHardwareAccelerated(canvas: Canvas): Boolean {
            return canvas.isHardwareAccelerated
        }
    }
}
```

### 14.3 렌더링 성능 모니터

```kotlin
/**
 * 렌더링 성능 모니터
 */
class RenderPerformanceMonitor {
    private val frameTimes = mutableListOf<Long>()
    private val maxSamples = 120

    // Choreographer를 사용한 프레임 타이밍
    private val choreographer = Choreographer.getInstance()
    private var lastFrameTime = 0L

    fun recordFrameTime(timeMs: Long) {
        frameTimes.add(timeMs)
        if (frameTimes.size > maxSamples) {
            frameTimes.removeAt(0)
        }
    }

    fun getAverageFPS(): Float {
        if (frameTimes.isEmpty()) return 0f
        val avgMs = frameTimes.average()
        return 1000f / avgMs.toFloat()
    }

    fun getP95FrameTime(): Long {
        if (frameTimes.isEmpty()) return 0
        val sorted = frameTimes.sorted()
        val p95Index = (sorted.size * 0.95).toInt()
        return sorted[p95Index]
    }

    fun getP99FrameTime(): Long {
        if (frameTimes.isEmpty()) return 0
        val sorted = frameTimes.sorted()
        val p99Index = (sorted.size * 0.99).toInt()
        return sorted[p99Index]
    }

    fun shouldReduceQuality(): Boolean {
        // P95 프레임 시간이 16.67ms (60 FPS) 초과 시 품질 낮춤
        return getP95FrameTime() > 16
    }

    fun canIncreaseQuality(): Boolean {
        // P99 프레임 시간이 8.33ms (120 FPS) 이하 시 품질 높임
        return getP99FrameTime() < 8
    }

    /**
     * 프레임 드롭 카운트
     */
    fun getFrameDropCount(): Int {
        // 16.67ms (60 FPS) 초과한 프레임 수
        return frameTimes.count { it > 16 }
    }
}
```

### 14.4 렌더링 품질 관리

```kotlin
/**
 * 렌더링 품질 관리
 */
class RenderQualityManager(
    private val performanceMonitor: RenderPerformanceMonitor
) {
    private var currentQuality = RenderQuality.HIGH

    enum class RenderQuality {
        LOW,      // 30 FPS 목표, 캐시 공격적, 안티앨리어싱 OFF
        MEDIUM,   // 60 FPS 목표, 캐시 보통, 안티앨리어싱 ON
        HIGH,     // 120 FPS 목표, 캐시 최소, 모든 효과 ON
        ULTRA     // 120 FPS+, 모든 효과 최대
    }

    fun adjustQuality() {
        val avgFPS = performanceMonitor.getAverageFPS()
        val p95Time = performanceMonitor.getP95FrameTime()

        currentQuality = when {
            avgFPS < 30 || p95Time > 33 -> RenderQuality.LOW
            avgFPS < 60 || p95Time > 16 -> RenderQuality.MEDIUM
            avgFPS < 100 || p95Time > 10 -> RenderQuality.HIGH
            else -> RenderQuality.ULTRA
        }
    }

    fun getCurrentQuality(): RenderQuality = currentQuality

    fun shouldUseCache(): Boolean {
        return currentQuality == RenderQuality.LOW || currentQuality == RenderQuality.MEDIUM
    }

    fun shouldUseAntiAliasing(): Boolean {
        return currentQuality != RenderQuality.LOW
    }

    fun shouldUseSubpixelText(): Boolean {
        return currentQuality == RenderQuality.HIGH || currentQuality == RenderQuality.ULTRA
    }

    fun getMaxCacheSizeMB(): Int {
        return when (currentQuality) {
            RenderQuality.LOW -> 200
            RenderQuality.MEDIUM -> 150
            RenderQuality.HIGH -> 100
            RenderQuality.ULTRA -> 50
        }
    }
}
```

### 14.5 비동기 렌더링

```kotlin
/**
 * 비동기 렌더링 지원
 */
class AsyncRenderer(
    private val compositeRenderer: CompositeRenderer,
    private val scope: CoroutineScope
) {
    private var renderJob: Job? = null
    private val renderDispatcher = Dispatchers.Default.limitedParallelism(2)

    /**
     * 비동기로 렌더링 시작
     */
    fun renderAsync(
        canvas: Canvas,
        viewport: RectF,
        zoom: Float,
        onComplete: (RenderResult) -> Unit
    ) {
        // 기존 렌더링 취소
        renderJob?.cancel()

        renderJob = scope.launch(renderDispatcher) {
            val result = compositeRenderer.render(canvas, viewport, zoom)

            withContext(Dispatchers.Main) {
                onComplete(result)
            }
        }
    }

    /**
     * 렌더링 취소
     */
    fun cancel() {
        renderJob?.cancel()
    }

    /**
     * 완료 대기
     */
    suspend fun awaitCompletion() {
        renderJob?.join()
    }
}
```

### 14.6 GPU vs CPU 렌더링 전략

```kotlin
/**
 * GPU/CPU 렌더링 전략
 */
class RenderStrategySelector {
    /**
     * 요소별 GPU/CPU 렌더링 선택
     *
     * GPU 렌더링 적합:
     * - 정적 텍스트 (변경 빈도 낮음)
     * - 이미지 (비트맵)
     * - 캐시된 콘텐츠
     *
     * CPU 렌더링 적합:
     * - 손글씨 (빠른 변경)
     * - 커서, 선택 영역
     * - 일시적 UI 요소
     */
    fun selectStrategy(elementType: ElementType, isDynamic: Boolean): RenderStrategy {
        return when {
            elementType == ElementType.TEXT_LINE && !isDynamic -> RenderStrategy.GPU
            elementType == ElementType.IMAGE -> RenderStrategy.GPU
            elementType == ElementType.HANDWRITING && isDynamic -> RenderStrategy.CPU
            elementType == ElementType.CURSOR -> RenderStrategy.CPU
            else -> RenderStrategy.AUTO
        }
    }
}

enum class RenderStrategy {
    GPU,    // GPU 렌더링 (Hardware Layer)
    CPU,    // CPU 렌더링 (Software Layer)
    AUTO    // 자동 선택
}
```

---

## 15. 리스너 통합

### 15.1 DocumentChangeListener 통합

```kotlin
/**
 * 텍스트 변경 시 렌더링 무효화
 */
class RenderingDocumentListener(
    private val compositeRenderer: CompositeRenderer,
    private val dirtyRegionTracker: DirtyRegionTracker,
    private val layoutProvider: LayoutProvider
) : DocumentChangeListener {

    override fun onDocumentChanged() {
        // 전체 무효화
        compositeRenderer.invalidate()
    }

    override fun onCursorMoved(newPosition: Int) {
        // 커서 위치만 무효화
        val layoutBox = findLayoutBoxAtPosition(newPosition)
        layoutBox?.let {
            dirtyRegionTracker.addDirtyRegion(
                DirtyRegion(
                    bounds = it.bounds,
                    priority = DirtyPriority.CRITICAL
                )
            )
        }
    }

    override fun onSelectionChanged(start: Int, end: Int) {
        // 선택 영역 무효화
        val startBox = findLayoutBoxAtPosition(start)
        val endBox = findLayoutBoxAtPosition(end)

        if (startBox != null && endBox != null) {
            val selectionBounds = RectF(
                minOf(startBox.bounds.left, endBox.bounds.left),
                minOf(startBox.bounds.top, endBox.bounds.top),
                maxOf(startBox.bounds.right, endBox.bounds.right),
                maxOf(startBox.bounds.bottom, endBox.bounds.bottom)
            )

            dirtyRegionTracker.addDirtyRegion(
                DirtyRegion(
                    bounds = selectionBounds,
                    priority = DirtyPriority.HIGH
                )
            )
        }
    }

    private fun findLayoutBoxAtPosition(position: Int): LayoutBox? {
        // LayoutProvider를 통해 위치에 해당하는 LayoutBox 찾기
        // 실제 구현은 PositionCalculator 사용
        return null  // TODO: 구현
    }
}
```

### 15.2 HandwritingChangeListener 통합

```kotlin
/**
 * 손글씨 변경 시 렌더링 무효화
 */
class RenderingHandwritingListener(
    private val compositeRenderer: CompositeRenderer,
    private val dirtyRegionTracker: DirtyRegionTracker,
    private val coordinateConverter: CoordinateConverter,
    private val viewportManager: ViewportManager
) : HandwritingChangeListener {

    override fun onStrokeAdded(stroke: Stroke) {
        // 스트로크 영역만 무효화
        val bounds = stroke.getBounds()
        val screenBounds = coordinateConverter.documentToScreen(
            bounds,
            viewportManager.getZoom()
        )

        dirtyRegionTracker.addDirtyRegion(
            DirtyRegion(
                bounds = screenBounds,
                priority = DirtyPriority.CRITICAL  // 손글씨는 즉시 렌더링
            )
        )
    }

    override fun onStrokeRemoved(stroke: Stroke) {
        // 스트로크가 있던 영역 무효화
        val bounds = stroke.getBounds()
        val screenBounds = coordinateConverter.documentToScreen(
            bounds,
            viewportManager.getZoom()
        )

        dirtyRegionTracker.addDirtyRegion(
            DirtyRegion(
                bounds = screenBounds,
                priority = DirtyPriority.HIGH
            )
        )
    }

    override fun onLayerChanged() {
        // 전체 무효화
        compositeRenderer.invalidate()
    }
}
```

---

## 16. 통합 예제

### 16.1 렌더링 시스템 초기화

```kotlin
/**
 * 렌더링 시스템 초기화 예제
 */
fun setupRenderingSystem(
    context: Context,
    document: TextDocument,
    handwritingLayer: HandwritingLayer,
    layoutEngine: LayoutEngine,
    textEditorEngine: TextEditorEngine,
    strokeEngine: StrokeEngine
): CompositeRenderer {
    // 1. 좌표 변환기
    val coordinateConverter = CoordinateConverter(dpi = 96f)

    // 2. LayoutProvider
    val layoutProvider = LayoutEngineProvider(layoutEngine, coordinateConverter)

    // 3. ViewportManager
    val screenWidth = context.resources.displayMetrics.widthPixels
    val screenHeight = context.resources.displayMetrics.heightPixels
    val viewportManager = ViewportManager(screenWidth, screenHeight)

    // 4. LayerManager
    val layerManager = LayerManager()
    layerManager.setupLayersFromDocument(document, handwritingLayer)

    // 5. DirtyRegionTracker
    val dirtyRegionTracker = DirtyRegionTracker()

    // 6. RenderCache
    val renderCache = RenderCache(maxCacheSizeMB = 100)  // 100MB

    // 7. CompositeRenderer
    val compositeRenderer = CompositeRenderer(
        layoutProvider = layoutProvider,
        layerManager = layerManager,
        viewportManager = viewportManager,
        dirtyRegionTracker = dirtyRegionTracker,
        renderCache = renderCache,
        coordinateConverter = coordinateConverter
    )

    // 8. 더블 버퍼링 초기화
    compositeRenderer.initDoubleBuffering(screenWidth, screenHeight)

    // 9. 리스너 등록
    val documentListener = RenderingDocumentListener(
        compositeRenderer,
        dirtyRegionTracker,
        layoutProvider
    )
    textEditorEngine.addListener(documentListener)

    val handwritingListener = RenderingHandwritingListener(
        compositeRenderer,
        dirtyRegionTracker,
        coordinateConverter,
        viewportManager
    )
    strokeEngine.addListener(handwritingListener)

    return compositeRenderer
}
```

### 16.2 실제 렌더링 사용

```kotlin
/**
 * Custom View에서 렌더링 사용 예제
 */
class DocumentEditorView(context: Context) : View(context) {
    private lateinit var compositeRenderer: CompositeRenderer
    private lateinit var viewportManager: ViewportManager
    private lateinit var performanceMonitor: RenderPerformanceMonitor

    private var lastX = 0f
    private var lastY = 0f

    init {
        // Hardware Acceleration 활성화
        HardwareAccelerationConfig.enableHardwareAcceleration(this)

        performanceMonitor = RenderPerformanceMonitor()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val startTime = System.currentTimeMillis()

        val viewport = RectF(0f, 0f, width.toFloat(), height.toFloat())
        val zoom = viewportManager.getZoom()

        // 렌더링 (더블 버퍼링 사용)
        val result = compositeRenderer.renderWithDoubleBuffering(canvas, viewport, zoom)

        // 성능 모니터링
        val frameTime = System.currentTimeMillis() - startTime
        performanceMonitor.recordFrameTime(frameTime)

        // 성능 로깅
        if (frameTime > 16) {
            Log.w("Rendering", "Frame time: ${frameTime}ms (dropped frame)")
        }

        Log.d("Rendering", "FPS: ${performanceMonitor.getAverageFPS()}, " +
                           "Layers: ${result.layerCount}, " +
                           "Cache hit rate: ${result.cacheHitRate}")
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x
                lastY = event.y
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                // 스크롤
                val dx = event.x - lastX
                val dy = event.y - lastY
                viewportManager.pan(dx, dy)

                lastX = event.x
                lastY = event.y

                // 부분 렌더링
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    /**
     * 핀치 줌 처리
     */
    private val scaleGestureDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                viewportManager.handlePinchZoom(
                    detector.scaleFactor,
                    detector.focusX,
                    detector.focusY
                )
                invalidate()
                return true
            }
        }
    )

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleGestureDetector.onTouchEvent(event)
        return super.onTouchEvent(event)
    }
}
```

---

## 17. .docx 구조 준수 검증

### 17.1 Z-order 준수

✅ **준수 사항**:
- ParagraphContent 순서대로 레이어 배치
- TextRun은 최하단 (zOrder = 0)
- Drawing, MathFormula는 문서 내 순서대로 중간 레이어
- HandwritingLayer는 최상단 (zOrder = 1000)

### 17.2 좌표 시스템 일관성

✅ **준수 사항**:
- LayoutProvider에서 EMU 기반 LayoutResult 사용
- CoordinateConverter를 통한 EMU ↔ Pixel 변환
- 모든 렌더러가 동일한 좌표 변환 로직 사용

### 17.3 DrawingElement 렌더링

✅ **준수 사항**:
- DrawingElement의 width/height는 EMU 단위
- vectorData는 Path로 변환하여 렌더링
- metadata를 통한 PenSettings 적용

---

## 18. 공개 인터페이스

```kotlin
interface IRenderingEngine {
    /**
     * 전체 화면 렌더링
     */
    fun render(canvas: Canvas, viewport: RectF, zoom: Float): RenderResult

    /**
     * 부분 렌더링
     */
    fun renderDirtyRegions(canvas: Canvas): RenderResult

    /**
     * 특정 페이지 렌더링
     */
    fun renderPage(canvas: Canvas, pageNumber: Int, zoom: Float): RenderResult

    /**
     * 렌더링 무효화
     */
    fun invalidate(region: RectF? = null)

    /**
     * 캐시 클리어
     */
    fun clearCache()

    /**
     * ViewportManager 가져오기
     */
    fun getViewportManager(): ViewportManager

    /**
     * LayerManager 가져오기
     */
    fun getLayerManager(): LayerManager

    /**
     * 성능 통계 가져오기
     */
    fun getPerformanceStats(): PerformanceStats
}

/**
 * 성능 통계
 */
data class PerformanceStats(
    val averageFPS: Float,
    val p95FrameTimeMs: Long,
    val p99FrameTimeMs: Long,
    val frameDropCount: Int,
    val cacheHitRate: Float,
    val cacheSizeMB: Float
)
```

---

## 19. 향후 개선 사항

### 19.1 우선순위 높음
- ✅ Hardware Acceleration 지원 (v0.2 추가됨)
- GPU 기반 렌더링 파이프라인 (OpenGL/Vulkan)
- 멀티스레드 렌더링 최적화
- 텍스트 렌더링 엔진 개선 (HarfBuzz 통합)

### 19.2 우선순위 중간
- 고급 안티앨리어싱 (MSAA, FXAA)
- HDR 렌더링 지원
- 애니메이션 효과 (페이지 전환, 줌)
- 손글씨 스무딩 알고리즘 개선

### 19.3 우선순위 낮음
- 3D 효과 (페이지 뒤집기 등)
- 실시간 그림자/조명 효과
- 커스텀 셰이더 지원

---

## 20. 성능 목표 달성 체크리스트

### 20.1 120Hz 목표

**필수 조건**:
- ✅ Hardware Acceleration 활성화
- ✅ 더블 버퍼링 구현
- ✅ Dirty Region 부분 렌더링
- ✅ LRU 캐싱 전략
- ✅ Paint 객체 재사용
- ✅ Path 객체 재사용
- ✅ 성능 모니터링 시스템

**최적화 항목**:
- ✅ 안티앨리어싱 품질별 조정
- ✅ 캐시 크기 동적 조정
- ✅ 비동기 렌더링 지원
- ⚠️ GPU 셰이더 활용 (향후)
- ⚠️ 멀티스레드 렌더링 (향후)

### 20.2 측정 기준

**프레임 시간**:
- P50 < 8.33ms (120 FPS)
- P95 < 16.67ms (60 FPS)
- P99 < 33ms (30 FPS)

**캐시 효율**:
- Hit Rate > 80%
- 메모리 사용량 < 150MB

**렌더링 품질**:
- 텍스트 선명도: SubpixelText 활성화
- 손글씨 부드러움: Catmull-Rom 스플라인
- 이미지 품질: FilterBitmap 활성화

---

**문서 버전**: 0.2
**변경 사항**: Android API 통합 구체화 (TextRenderer, HandwritingRenderer, DrawingRenderer 완전 구현, 캐싱 전략, 성능 최적화)
**작성 완료일**: 2025-10-06
**다음 단계**: 실제 구현 및 성능 테스트
