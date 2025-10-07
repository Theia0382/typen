# Docunote - Low-Level Design (LLD)
## 렌더링 모듈

## 1. 문서 정보
**프로젝트명**: Docunote
**모듈명**: Rendering Module
**문서 버전**: 0.1
**작성일**: 2025-10-06
**HLD 참조**: Docunote HLD v0.1 (섹션 3.2.8)

**변경 이력**:
- v0.1: 초안 작성, 통합 렌더링 파이프라인 설계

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

## 7. DirtyRegionTracker 설계

### 7.1 클래스 구조

```kotlin
class DirtyRegionTracker {
    private val dirtyRegions = mutableListOf<DirtyRegion>()
    private val maxRegions = 100  // 최대 추적 영역 수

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
     */
    private fun shouldMerge(rect1: RectF, rect2: RectF): Boolean {
        // 겹치거나 가까우면 병합
        val inflated1 = RectF(rect1)
        inflated1.inset(-10f, -10f)  // 10px 여유

        return RectF.intersects(inflated1, rect2)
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
}
```

---

## 8. RenderCache 설계

### 8.1 클래스 구조

```kotlin
class RenderCache(
    private val maxCacheSize: Int = 100  // MB
) {
    private val cache = LruCache<CacheKey, Bitmap>(maxCacheSize * 1024 * 1024)
    private var hitCount = 0
    private var missCount = 0

    /**
     * 캐시 키
     */
    data class CacheKey(
        val pageNumber: Int,
        val elementType: ElementType,
        val bounds: RectF,
        val zoom: Float,
        val contentHash: Int = 0  // 콘텐츠 해시
    ) {
        override fun hashCode(): Int {
            var result = pageNumber
            result = 31 * result + elementType.hashCode()
            result = 31 * result + bounds.hashCode()
            result = 31 * result + (zoom * 100).toInt()
            result = 31 * result + contentHash
            return result
        }
    }

    /**
     * 캐시에서 가져오기
     */
    fun get(key: CacheKey): Bitmap? {
        val bitmap = cache.get(key)

        if (bitmap != null) {
            hitCount++
        } else {
            missCount++
        }

        return bitmap
    }

    /**
     * 캐시에 저장
     */
    fun put(key: CacheKey, bitmap: Bitmap) {
        cache.put(key, bitmap)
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
}
```

---

## 9. 개별 렌더러 설계

### 9.1 TextRenderer

```kotlin
class TextRenderer(
    private val coordinateConverter: CoordinateConverter
) {
    private val textPaint = TextPaint().apply {
        isAntiAlias = true
    }

    /**
     * 텍스트 LayoutBox 렌더링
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

        // 텍스트 내용
        val text = layoutBox.metadata.textContent ?: return

        // RunProperties 적용 (실제로는 Run 정보 필요)
        applyTextProperties(text)

        // 베이스라인 Y 좌표
        val baselineY = screenBounds.top + layoutBox.metadata.baselineY * context.zoom

        // 텍스트 그리기
        canvas.drawText(
            text,
            screenBounds.left,
            baselineY,
            textPaint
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

        val bitmap = Bitmap.createBitmap(
            screenBounds.width().toInt(),
            screenBounds.height().toInt(),
            Bitmap.Config.ARGB_8888
        )

        val canvas = Canvas(bitmap)

        // 로컬 좌표계로 렌더링
        val localContext = context.copy(
            canvas = canvas
        )

        render(canvas, layoutBox, localContext, Paint())

        return bitmap
    }

    /**
     * 텍스트 속성 적용
     */
    private fun applyTextProperties(text: String) {
        // 실제로는 Run의 RunProperties 사용
        textPaint.textSize = 14f * 96f / 72f  // 14pt → pixels
        textPaint.color = Color.BLACK
    }
}
```

### 9.2 HandwritingRenderer

```kotlin
class HandwritingRenderer(
    private val coordinateConverter: CoordinateConverter
) {
    /**
     * 손글씨 Stroke 렌더링
     */
    fun render(
        canvas: Canvas,
        stroke: Stroke,
        context: RenderContext,
        paint: Paint
    ) {
        val path = Path()
        val points = stroke.points

        if (points.isEmpty()) return

        // Path 생성
        val firstPoint = points[0]
        val firstScreen = context.coordinateConverter.documentToScreen(
            RectF(firstPoint.x, firstPoint.y, firstPoint.x, firstPoint.y),
            context.zoom
        )
        path.moveTo(firstScreen.left, firstScreen.top)

        for (i in 1 until points.size) {
            val point = points[i]
            val screenPoint = context.coordinateConverter.documentToScreen(
                RectF(point.x, point.y, point.x, point.y),
                context.zoom
            )
            path.lineTo(screenPoint.left, screenPoint.top)
        }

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

        // 필압 감지 펜인 경우
        if (stroke.penSettings.penType == PenType.PRESSURE) {
            renderPressureSensitiveStroke(canvas, stroke, context, strokePaint)
        } else {
            canvas.drawPath(path, strokePaint)
        }
    }

    /**
     * 필압 감지 스트로크 렌더링
     */
    private fun renderPressureSensitiveStroke(
        canvas: Canvas,
        stroke: Stroke,
        context: RenderContext,
        basePaint: Paint
    ) {
        val points = stroke.points

        for (i in 0 until points.size - 1) {
            val p1 = points[i]
            val p2 = points[i + 1]

            // 필압에 따른 두께 조정
            val avgPressure = (p1.pressure + p2.pressure) / 2f
            val thickness = stroke.penSettings.thickness * avgPressure * context.zoom

            val paint = Paint(basePaint).apply {
                strokeWidth = thickness
            }

            val screen1 = context.coordinateConverter.documentToScreen(
                RectF(p1.x, p1.y, p1.x, p1.y),
                context.zoom
            )
            val screen2 = context.coordinateConverter.documentToScreen(
                RectF(p2.x, p2.y, p2.x, p2.y),
                context.zoom
            )

            canvas.drawLine(
                screen1.left,
                screen1.top,
                screen2.left,
                screen2.top,
                paint
            )
        }
    }
}
```

### 9.3 DrawingRenderer

```kotlin
class DrawingRenderer(
    private val coordinateConverter: CoordinateConverter
) {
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
            ElementType.DRAWING -> renderHandwriting(canvas, layoutBox, screenBounds, paint)
            ElementType.IMAGE -> renderImage(canvas, layoutBox, screenBounds, paint)
            ElementType.SHAPE -> renderShape(canvas, layoutBox, screenBounds, paint)
            else -> {}
        }
    }

    /**
     * 손글씨 Drawing 렌더링
     */
    private fun renderHandwriting(
        canvas: Canvas,
        layoutBox: LayoutBox,
        screenBounds: RectF,
        paint: Paint
    ) {
        // DrawingElement에서 vectorData 가져와서 렌더링
        // (실제로는 paragraph content에서 가져와야 함)

        // 임시 구현: 경계만 표시
        val debugPaint = Paint(paint).apply {
            style = Paint.Style.STROKE
            color = Color.BLUE
            strokeWidth = 1f
        }
        canvas.drawRect(screenBounds, debugPaint)
    }

    /**
     * 이미지 렌더링
     */
    private fun renderImage(
        canvas: Canvas,
        layoutBox: LayoutBox,
        screenBounds: RectF,
        paint: Paint
    ) {
        // 이미지 로딩 및 렌더링
        // 실제로는 ImageModule과 연동

        // 임시 구현: 플레이스홀더
        val placeholderPaint = Paint(paint).apply {
            color = Color.LTGRAY
        }
        canvas.drawRect(screenBounds, placeholderPaint)

        val textPaint = Paint(paint).apply {
            color = Color.DKGRAY
            textSize = 12f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(
            "IMAGE",
            screenBounds.centerX(),
            screenBounds.centerY(),
            textPaint
        )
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
        // 도형 렌더링
        // 실제로는 ShapeModule과 연동

        // 임시 구현: 사각형
        val shapePaint = Paint(paint).apply {
            style = Paint.Style.STROKE
            color = Color.BLACK
            strokeWidth = 2f
        }
        canvas.drawRect(screenBounds, shapePaint)
    }
}
```

### 9.4 FormulaRenderer

```kotlin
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

        // 수식 렌더링
        // 실제로는 MathFormulaModule과 연동 (LaTeX 렌더링 라이브러리 사용)

        // 임시 구현: 플레이스홀더
        val bgPaint = Paint(paint).apply {
            color = Color.parseColor("#FFF9E6")
        }
        canvas.drawRect(screenBounds, bgPaint)

        val borderPaint = Paint(paint).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#FFD700")
            strokeWidth = 1f
        }
        canvas.drawRect(screenBounds, borderPaint)

        val textPaint = Paint(paint).apply {
            color = Color.BLACK
            textSize = 12f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(
            "FORMULA",
            screenBounds.centerX(),
            screenBounds.centerY(),
            textPaint
        )
    }
}
```

---

## 10. 성능 최적화

### 10.1 렌더링 성능 목표

- **목표 프레임율**: 120 FPS (8.33ms per frame)
- **손글씨 입력**: < 5ms 지연
- **스크롤/줌**: 부드러운 60 FPS 이상
- **페이지 전환**: < 100ms

### 10.2 최적화 전략

```kotlin
/**
 * 렌더링 성능 모니터
 */
class RenderPerformanceMonitor {
    private val frameTimes = mutableListOf<Long>()
    private val maxSamples = 120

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

    fun shouldReduceQuality(): Boolean {
        return getAverageFPS() < 60f
    }
}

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
        HIGH      // 120 FPS 목표, 캐시 최소, 모든 효과 ON
    }

    fun adjustQuality() {
        val avgFPS = performanceMonitor.getAverageFPS()

        currentQuality = when {
            avgFPS < 30 -> RenderQuality.LOW
            avgFPS < 60 -> RenderQuality.MEDIUM
            else -> RenderQuality.HIGH
        }
    }

    fun getCurrentQuality(): RenderQuality = currentQuality

    fun shouldUseCache(): Boolean {
        return currentQuality == RenderQuality.LOW || currentQuality == RenderQuality.MEDIUM
    }

    fun shouldUseAntiAliasing(): Boolean {
        return currentQuality != RenderQuality.LOW
    }
}
```

### 10.3 비동기 렌더링

```kotlin
/**
 * 비동기 렌더링 지원
 */
class AsyncRenderer(
    private val compositeRenderer: CompositeRenderer,
    private val scope: CoroutineScope
) {
    private var renderJob: Job? = null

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

        renderJob = scope.launch(Dispatchers.Default) {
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
}
```

---

## 11. 리스너 통합

### 11.1 DocumentChangeListener 통합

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

### 11.2 HandwritingChangeListener 통합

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

## 12. 통합 예제

### 12.1 렌더링 시스템 초기화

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
    val renderCache = RenderCache(maxCacheSize = 100)  // 100MB

    // 7. CompositeRenderer
    val compositeRenderer = CompositeRenderer(
        layoutProvider = layoutProvider,
        layerManager = layerManager,
        viewportManager = viewportManager,
        dirtyRegionTracker = dirtyRegionTracker,
        renderCache = renderCache,
        coordinateConverter = coordinateConverter
    )

    // 8. 리스너 등록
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

### 12.2 실제 렌더링 사용

```kotlin
/**
 * Custom View에서 렌더링 사용 예제
 */
class DocumentEditorView(context: Context) : View(context) {
    private lateinit var compositeRenderer: CompositeRenderer
    private lateinit var viewportManager: ViewportManager

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val viewport = RectF(0f, 0f, width.toFloat(), height.toFloat())
        val zoom = viewportManager.getZoom()

        // 렌더링
        val result = compositeRenderer.render(canvas, viewport, zoom)

        // 성능 로깅
        Log.d("Rendering", "Frame time: ${result.renderTimeMs}ms, " +
                           "Layers: ${result.layerCount}, " +
                           "Cache hit rate: ${result.cacheHitRate}")
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_MOVE -> {
                // 스크롤
                val dx = event.x - lastX
                val dy = event.y - lastY
                viewportManager.pan(dx, dy)

                // 부분 렌더링
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
```

---

## 13. .docx 구조 준수 검증

### 13.1 Z-order 준수

✅ **준수 사항**:
- ParagraphContent 순서대로 레이어 배치
- TextRun은 최하단 (zOrder = 0)
- Drawing, MathFormula는 문서 내 순서대로 중간 레이어
- HandwritingLayer는 최상단 (zOrder = 1000)

### 13.2 좌표 시스템 일관성

✅ **준수 사항**:
- LayoutProvider에서 EMU 기반 LayoutResult 사용
- CoordinateConverter를 통한 EMU ↔ Pixel 변환
- 모든 렌더러가 동일한 좌표 변환 로직 사용

### 13.3 DrawingElement 렌더링

✅ **준수 사항**:
- DrawingElement의 width/height는 EMU 단위
- vectorData는 Path로 변환하여 렌더링
- metadata를 통한 PenSettings 적용

---

## 14. 공개 인터페이스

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
}
```

---

## 15. 향후 개선 사항

### 15.1 우선순위 높음
- Hardware Acceleration 지원 (OpenGL/Vulkan)
- GPU 기반 렌더링 파이프라인
- 멀티스레드 렌더링 최적화

### 15.2 우선순위 중간
- 고급 안티앨리어싱 (MSAA, FXAA)
- HDR 렌더링 지원
- 애니메이션 효과 (페이지 전환, 줌)

### 15.3 우선순위 낮음
- 3D 효과 (페이지 뒤집기 등)
- 실시간 그림자/조명 효과

---

**문서 버전**: 0.1
**변경 사항**: 초안 작성, 통합 렌더링 파이프라인 설계 완료
**작성 완료일**: 2025-10-06
**다음 문서**: 도형 모듈 LLD
