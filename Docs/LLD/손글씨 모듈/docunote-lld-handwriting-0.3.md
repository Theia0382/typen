# Docunote - Low-Level Design (LLD)
## 손글씨 모듈 (.docx 호환)

## 1. 문서 정보
**프로젝트명**: Docunote
**모듈명**: Handwriting Module (DOCX Compatible)
**문서 버전**: 0.3
**작성일**: 2025-10-06
**HLD 참조**: Docunote HLD v0.1 (섹션 3.2.3)

**변경 이력 (v0.2 → v0.3)**:
- DrawingElement 구조 통일 (텍스트 편집 모듈 v0.5 metadata 필드 활용)
- createHandwritingDrawingElement() 헬퍼 함수 추가
- HandwritingChangeListener 인터페이스 추가 (레이아웃 무효화 지원)
- StrokeEngine에 리스너 관리 기능 추가

---

## 2. 모듈 개요

### 2.1 책임 (HLD 3.2.3 준수)
- 터치 입력 감지 및 처리
- 벡터 기반 드로잉 경로 생성
- 필압 감지 및 처리
- 손글씨 레이어 관리

### 2.2 책임 범위 제외
- ❌ 파일 저장/로드 (문서 관리 모듈 담당)
- ❌ DrawingML 직렬화 (문서 관리 모듈 담당)
- ❌ 파일 시스템 I/O (문서 관리 모듈 담당)

### 2.3 주요 컴포넌트 (HLD 명시)
- **StrokeEngine**: 스트로크 생성 및 관리 핵심 로직
- **HandwritingLayer**: 손글씨 레이어 엔티티
- **Stroke**: 개별 스트로크 엔티티
- **PressureSensitivityHandler**: 필압 처리
- **StrokeSimplifier**: 스트로크 최적화
- **PenToolManager**: 펜 종류별 동작

### 2.4 .docx 통합 방식
- 각 Stroke는 `DrawingElement`로 변환 가능
- `DrawingElement`는 `ParagraphContent.Drawing`으로 문서에 삽입
- 실제 DrawingML XML 직렬화는 문서 관리 모듈이 담당

---

## 3. 데이터 모델 (.docx 호환)

### 3.1 구조 다이어그램

```
HandwritingLayer
├── strokes: List<Stroke>
└── metadata: LayerMetadata

Stroke
├── points: List<StrokePoint>
├── penSettings: PenSettings
└── toDrawingElement(): DrawingElement
    → TextDocument의 ParagraphContent.Drawing으로 변환
```

### 3.2 핵심 엔티티 클래스

```kotlin
// ========================================
// 도메인 엔티티 (일반 class)
// ========================================

/**
 * 손글씨 레이어 전체
 * 텍스트 레이어와 독립적으로 관리
 */
class HandwritingLayer(
    private val strokes: MutableList<Stroke> = mutableListOf(),
    val metadata: LayerMetadata = LayerMetadata()
) {
    fun addStroke(stroke: Stroke) {
        strokes.add(stroke)
    }
    
    fun removeStroke(index: Int) {
        strokes.removeAt(index)
    }
    
    fun removeStroke(stroke: Stroke) {
        strokes.remove(stroke)
    }
    
    fun getStroke(index: Int): Stroke = strokes[index]
    
    fun getStrokeCount(): Int = strokes.size
    
    fun getAllStrokes(): List<Stroke> = strokes.toList()
    
    fun clear() {
        strokes.clear()
    }
    
    /**
     * 특정 영역과 교차하는 스트로크 찾기
     */
    fun findStrokesInBounds(bounds: RectF): List<Stroke> {
        return strokes.filter { stroke ->
            RectF.intersects(stroke.getBounds(), bounds)
        }
    }
    
    /**
     * .docx 통합: 모든 스트로크를 DrawingElement 리스트로 변환
     * 문서 관리 모듈에서 사용
     */
    fun toDrawingElements(): List<DrawingElement> {
        return strokes.map { it.toDrawingElement() }
    }
    
    fun copy(): HandwritingLayer {
        return HandwritingLayer(
            strokes = strokes.map { it.copy() }.toMutableList(),
            metadata = metadata.copy()
        )
    }
    
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is HandwritingLayer) return false
        return strokes == other.strokes && metadata == other.metadata
    }
    
    override fun hashCode(): Int {
        return 31 * strokes.hashCode() + metadata.hashCode()
    }
}

/**
 * 개별 스트로크
 * 벡터 기반 경로 + 필압 정보
 */
class Stroke(
    private val points: MutableList<StrokePoint> = mutableListOf(),
    val penSettings: PenSettings,
    private var bounds: RectF? = null
) {
    
    fun addPoint(point: StrokePoint) {
        points.add(point)
        invalidateBounds()
    }
    
    fun getPointAt(index: Int): StrokePoint = points[index]
    
    fun getPointCount(): Int = points.size
    
    fun getAllPoints(): List<StrokePoint> = points.toList()
    
    /**
     * 스트로크의 경계 사각형
     */
    fun getBounds(): RectF {
        if (bounds == null) {
            bounds = calculateBounds()
        }
        return bounds!!
    }
    
    private fun calculateBounds(): RectF {
        if (points.isEmpty()) {
            return RectF(0f, 0f, 0f, 0f)
        }
        
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = Float.MIN_VALUE
        var maxY = Float.MIN_VALUE
        
        for (point in points) {
            minX = minOf(minX, point.x)
            minY = minOf(minY, point.y)
            maxX = maxOf(maxX, point.x)
            maxY = maxOf(maxY, point.y)
        }
        
        val padding = penSettings.baseWidth / 2
        return RectF(
            minX - padding,
            minY - padding,
            maxX + padding,
            maxY + padding
        )
    }
    
    private fun invalidateBounds() {
        bounds = null
    }
    
    /**
     * Douglas-Peucker 알고리즘으로 점 간소화
     */
    fun simplify(tolerance: Float): Stroke {
        if (points.size <= 2) {
            return this
        }
        
        val simplifiedPoints = douglasPeucker(points, tolerance)
        return Stroke(
            points = simplifiedPoints.toMutableList(),
            penSettings = penSettings,
            bounds = null
        )
    }
    
    private fun douglasPeucker(
        points: List<StrokePoint>, 
        tolerance: Float
    ): List<StrokePoint> {
        if (points.size <= 2) return points
        
        var maxDistance = 0f
        var maxIndex = 0
        
        val start = points.first()
        val end = points.last()
        
        for (i in 1 until points.size - 1) {
            val distance = perpendicularDistance(points[i], start, end)
            if (distance > maxDistance) {
                maxDistance = distance
                maxIndex = i
            }
        }
        
        return if (maxDistance > tolerance) {
            val left = douglasPeucker(points.subList(0, maxIndex + 1), tolerance)
            val right = douglasPeucker(points.subList(maxIndex, points.size), tolerance)
            left.dropLast(1) + right
        } else {
            listOf(start, end)
        }
    }
    
    private fun perpendicularDistance(
        point: StrokePoint,
        lineStart: StrokePoint,
        lineEnd: StrokePoint
    ): Float {
        val dx = lineEnd.x - lineStart.x
        val dy = lineEnd.y - lineStart.y
        
        val norm = sqrt(dx * dx + dy * dy)
        if (norm == 0f) return 0f
        
        return abs(
            (point.y - lineStart.y) * dx - (point.x - lineStart.x) * dy
        ) / norm
    }
    
    /**
     * SVG Path 데이터로 변환 (d 속성)
     * 문서 관리 모듈에서 DrawingML 직렬화 시 사용
     */
    fun toSvgPathData(): String {
        if (points.isEmpty()) return ""
        
        val pathData = StringBuilder()
        val firstPoint = points[0]
        pathData.append("M ${firstPoint.x} ${firstPoint.y}")
        
        if (points.size == 2) {
            val secondPoint = points[1]
            pathData.append(" L ${secondPoint.x} ${secondPoint.y}")
        } else if (points.size > 2) {
            // Catmull-Rom 스플라인으로 부드러운 곡선
            for (i in 0 until points.size - 1) {
                val p0 = if (i > 0) points[i - 1] else points[i]
                val p1 = points[i]
                val p2 = points[i + 1]
                val p3 = if (i < points.size - 2) points[i + 2] else points[i + 1]
                
                val cp1x = p1.x + (p2.x - p0.x) / 6f
                val cp1y = p1.y + (p2.y - p0.y) / 6f
                val cp2x = p2.x - (p3.x - p1.x) / 6f
                val cp2y = p2.y - (p3.y - p1.y) / 6f
                
                pathData.append(" C $cp1x $cp1y, $cp2x $cp2y, ${p2.x} ${p2.y}")
            }
        }
        
        return pathData.toString()
    }
    
    /**
     * .docx 통합: DrawingElement로 변환
     * 문서 관리 모듈이 이를 DrawingML로 직렬화
     * 텍스트 편집 모듈 v0.5의 metadata 필드 활용
     */
    fun toDrawingElement(): DrawingElement {
        val bounds = getBounds()
        return createHandwritingDrawingElement(
            width = ((bounds.width() * EMU_PER_PIXEL).toInt()),
            height = ((bounds.height() * EMU_PER_PIXEL).toInt()),
            vectorData = toSvgPathData(),
            penSettings = penSettings,
            bounds = bounds
        )
    }
    
    fun copy(): Stroke {
        return Stroke(
            points = points.map { it.copy() }.toMutableList(),
            penSettings = penSettings.copy(),
            bounds = bounds?.let { RectF(it) }
        )
    }
    
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Stroke) return false
        return points == other.points && penSettings == other.penSettings
    }
    
    override fun hashCode(): Int {
        return 31 * points.hashCode() + penSettings.hashCode()
    }
    
    companion object {
        // EMU (English Metric Units) per pixel
        // .docx에서 사용하는 단위
        private const val EMU_PER_PIXEL = 9525f
    }
}
```

### 3.3 값 객체 (data class)

```kotlin
// ========================================
// 값 객체 (data class)
// ========================================

/**
 * 스트로크의 한 점
 */
data class StrokePoint(
    val x: Float,
    val y: Float,
    val pressure: Float = 1.0f,
    val timestamp: Long = System.currentTimeMillis(),
    val calculatedWidth: Float = 0f
) {
    fun distanceTo(other: StrokePoint): Float {
        val dx = x - other.x
        val dy = y - other.y
        return sqrt(dx * dx + dy * dy)
    }
}

/**
 * 펜 설정
 */
data class PenSettings(
    val penType: PenType = PenType.BASIC,
    val color: Color = Color.BLACK,
    val baseWidth: Float = 5f,
    val opacity: Float = 1.0f,
    val pressureSensitivity: Float = 1.0f
) {
    /**
     * 필압에 따른 실제 두께 계산
     */
    fun calculateWidth(pressure: Float): Float {
        return when (penType) {
            PenType.BASIC -> baseWidth
            PenType.PRESSURE_SENSITIVE -> {
                val minWidth = baseWidth * 0.3f
                val maxWidth = baseWidth * 1.5f
                minWidth + (maxWidth - minWidth) * pressure * pressureSensitivity
            }
            PenType.HIGHLIGHTER -> baseWidth
        }
    }
}

/**
 * 레이어 메타데이터
 */
data class LayerMetadata(
    val name: String = "Handwriting Layer",
    val visible: Boolean = true,
    val locked: Boolean = false,
    val opacity: Float = 1.0f
)

// ========================================
// 열거형
// ========================================

enum class PenType {
    BASIC,              // 기본 펜 (일정한 두께)
    PRESSURE_SENSITIVE, // 필압 감지 펜
    HIGHLIGHTER         // 형광펜 (반투명)
}

// ========================================
// .docx 통합: 텍스트 편집 모듈의 DrawingElement 사용
// ========================================

/**
 * 손글씨용 DrawingElement 확장 함수
 * 텍스트 편집 모듈 v0.5의 metadata 필드 활용
 *
 * Note: DrawingElement와 DrawingType은 텍스트 편집 모듈에 정의되어 있음
 */

/**
 * PenSettings를 metadata에서 가져오기
 */
fun DrawingElement.getPenSettings(): PenSettings? {
    return getMetadata<PenSettings>("penSettings")
}

/**
 * bounds를 metadata에서 가져오기
 */
fun DrawingElement.getBounds(): RectF? {
    return getMetadata<RectF>("bounds")
}

/**
 * 손글씨용 DrawingElement 생성 헬퍼
 */
fun createHandwritingDrawingElement(
    width: Int,
    height: Int,
    vectorData: String,
    penSettings: PenSettings,
    bounds: RectF
): DrawingElement {
    return DrawingElement(
        type = DrawingType.HANDWRITING,
        width = width,
        height = height,
        imageData = null,
        vectorData = vectorData,
        metadata = mapOf(
            "penSettings" to penSettings,
            "bounds" to bounds
        )
    )
}
```

---

## 4. StrokeEngine (편집 로직)

### 4.1 클래스 구조

```kotlin
/**
 * 손글씨 레이어 변경 리스너
 * 레이아웃 엔진 등이 구현하여 손글씨 추가 시 자동으로 레이아웃 무효화
 */
interface HandwritingChangeListener {
    fun onStrokeAdded(stroke: Stroke)
    fun onStrokeRemoved(stroke: Stroke)
    fun onLayerChanged()
}

class StrokeEngine(
    private val layer: HandwritingLayer,
    private val pressureHandler: PressureSensitivityHandler,
    private val simplifier: StrokeSimplifier,
    private val rendererCallback: HandwritingRendererCallback? = null
) {
    // 현재 작성 중인 스트로크
    private var currentStroke: Stroke? = null

    // 현재 펜 설정
    private var currentPenSettings: PenSettings = PenSettings()

    // 이전 터치 포인트
    private var lastPoint: StrokePoint? = null

    // 변경 이력
    private val undoStack = mutableListOf<StrokeAction>()
    private val redoStack = mutableListOf<StrokeAction>()

    // 레이어 변경 리스너 목록
    private val changeListeners = mutableListOf<HandwritingChangeListener>()

    /**
     * 리스너 관리
     */
    fun addChangeListener(listener: HandwritingChangeListener) {
        changeListeners.add(listener)
    }

    fun removeChangeListener(listener: HandwritingChangeListener) {
        changeListeners.remove(listener)
    }

    private fun notifyStrokeAdded(stroke: Stroke) {
        changeListeners.forEach { it.onStrokeAdded(stroke) }
    }

    private fun notifyStrokeRemoved(stroke: Stroke) {
        changeListeners.forEach { it.onStrokeRemoved(stroke) }
    }

    private fun notifyLayerChanged() {
        changeListeners.forEach { it.onLayerChanged() }
    }

    /**
     * 공개 API
     */
    fun startStroke(x: Float, y: Float, pressure: Float)
    fun continueStroke(x: Float, y: Float, pressure: Float)
    fun endStroke()
    fun cancelStroke()
    fun setPenSettings(settings: PenSettings)
    fun getLayer(): HandwritingLayer
    fun undo()
    fun redo()
}
```

### 4.2 스트로크 생성

```kotlin
fun startStroke(x: Float, y: Float, pressure: Float) {
    // 1. 새 Stroke 생성
    currentStroke = Stroke(
        points = mutableListOf(),
        penSettings = currentPenSettings
    )
    
    // 2. 필압 처리
    val processedPressure = pressureHandler.processPressure(
        pressure, 
        currentPenSettings
    )
    
    // 3. 첫 점 추가
    val width = currentPenSettings.calculateWidth(processedPressure)
    val point = StrokePoint(
        x = x,
        y = y,
        pressure = processedPressure,
        timestamp = System.currentTimeMillis(),
        calculatedWidth = width
    )
    
    currentStroke?.addPoint(point)
    lastPoint = point
    
    // 4. 렌더링 시작 알림
    rendererCallback?.onStrokeStarted(currentStroke!!)
}

fun continueStroke(x: Float, y: Float, pressure: Float) {
    val stroke = currentStroke ?: return
    val last = lastPoint ?: return
    
    val newPoint = StrokePoint(x = x, y = y, pressure = pressure)
    
    // 최소 거리 체크 (성능 최적화)
    val distance = newPoint.distanceTo(last)
    if (distance < MIN_POINT_DISTANCE) {
        return
    }
    
    // 필압 스무딩
    val smoothedPressure = pressureHandler.smoothPressure(
        lastPressure = last.pressure,
        currentPressure = pressure,
        smoothingFactor = PRESSURE_SMOOTHING_FACTOR
    )
    
    // 속도 체크 (오입력 방지)
    val timeDelta = newPoint.timestamp - last.timestamp
    if (timeDelta > 0) {
        val velocity = distance / timeDelta
        if (velocity > MAX_VELOCITY) {
            return
        }
    }
    
    // 점 추가
    val width = currentPenSettings.calculateWidth(smoothedPressure)
    val finalPoint = newPoint.copy(
        pressure = smoothedPressure,
        calculatedWidth = width
    )
    
    stroke.addPoint(finalPoint)
    lastPoint = finalPoint
    
    // 실시간 렌더링 업데이트
    rendererCallback?.onStrokeUpdated(stroke)
    
    // 메모리 관리: 점이 너무 많아지면 간소화
    if (stroke.getPointCount() > MAX_POINTS_BEFORE_SIMPLIFICATION) {
        val simplified = simplifier.simplifyIncremental(stroke)
        currentStroke = simplified
    }
}

fun endStroke() {
    val stroke = currentStroke ?: return
    
    if (stroke.getPointCount() < 2) {
        cancelStroke()
        return
    }
    
    // 최종 간소화
    val simplifiedStroke = simplifier.simplify(
        stroke, 
        tolerance = SIMPLIFICATION_TOLERANCE
    )
    
    // 레이어에 추가
    layer.addStroke(simplifiedStroke)

    // 이력 기록
    recordAction(StrokeAction.Add(simplifiedStroke))

    // 리스너 통지 (레이아웃 무효화)
    notifyStrokeAdded(simplifiedStroke)

    // 렌더링 완료 알림
    rendererCallback?.onStrokeEnded(simplifiedStroke)

    // 상태 초기화
    currentStroke = null
    lastPoint = null
}

fun cancelStroke() {
    currentStroke?.let { stroke ->
        rendererCallback?.onStrokeCancelled(stroke)
    }
    currentStroke = null
    lastPoint = null
}

companion object {
    private const val MIN_POINT_DISTANCE = 2f
    private const val MAX_VELOCITY = 5000f
    private const val PRESSURE_SMOOTHING_FACTOR = 0.3f
    private const val MAX_POINTS_BEFORE_SIMPLIFICATION = 1000
    private const val SIMPLIFICATION_TOLERANCE = 2.0f
}
```

### 4.3 텍스트 문서와의 통합

```kotlin
/**
 * 현재 레이어의 모든 스트로크를 TextDocument에 삽입
 * 
 * @param document 텍스트 문서
 * @param sectionIndex 삽입할 섹션
 * @param paragraphIndex 삽입할 단락
 */
fun insertIntoDocument(
    document: TextDocument,
    sectionIndex: Int,
    paragraphIndex: Int
) {
    val section = document.body.getSection(sectionIndex)
    val paragraph = section.getParagraph(paragraphIndex)
    
    // 각 스트로크를 DrawingElement로 변환하여 단락에 추가
    for (stroke in layer.getAllStrokes()) {
        val drawingElement = stroke.toDrawingElement()
        val drawingId = "handwriting_${stroke.hashCode()}"
        
        paragraph.addContent(
            ParagraphContent.Drawing(drawingId, drawingElement)
        )
    }
}

/**
 * TextDocument에서 손글씨 추출
 * 
 * @param document 텍스트 문서
 * @return 추출된 HandwritingLayer
 */
fun extractFromDocument(document: TextDocument): HandwritingLayer {
    val extractedLayer = HandwritingLayer()
    
    for (section in document.body.getAllSections()) {
        for (paragraph in section.getAllParagraphs()) {
            for (content in paragraph.getAllContent()) {
                if (content is ParagraphContent.Drawing && 
                    content.drawingData.type == DrawingType.HANDWRITING) {
                    
                    // DrawingElement → Stroke 복원
                    val stroke = drawingElementToStroke(content.drawingData)
                    extractedLayer.addStroke(stroke)
                }
            }
        }
    }
    
    return extractedLayer
}

/**
 * DrawingElement를 Stroke로 복원
 * 문서 관리 모듈이 파일에서 로드한 후 호출
 * 텍스트 편집 모듈 v0.5의 metadata 필드에서 정보 추출
 */
private fun drawingElementToStroke(element: DrawingElement): Stroke {
    // SVG path data를 파싱하여 points 복원
    val points = parseSvgPathData(element.vectorData ?: "")

    // metadata에서 PenSettings 추출
    val penSettings = element.getPenSettings() ?: PenSettings()

    return Stroke(
        points = points.toMutableList(),
        penSettings = penSettings
    )
}

private fun parseSvgPathData(pathData: String): List<StrokePoint> {
    // SVG path parsing 로직
    // 간소화를 위해 구현 생략
    return emptyList()
}
```

---

## 5. 터치 입력 처리

### 5.1 HandwritingInputHandler

```kotlin
class HandwritingInputHandler(
    private val strokeEngine: StrokeEngine
) {
    
    fun handleTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                return handleTouchDown(event)
            }
            MotionEvent.ACTION_MOVE -> {
                return handleTouchMove(event)
            }
            MotionEvent.ACTION_UP -> {
                return handleTouchUp(event)
            }
            MotionEvent.ACTION_CANCEL -> {
                return handleTouchCancel(event)
            }
        }
        return false
    }
    
    private fun handleTouchDown(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        val pressure = event.pressure
        
        strokeEngine.startStroke(x, y, pressure)
        return true
    }
    
    private fun handleTouchMove(event: MotionEvent): Boolean {
        // Historical points 처리
        val historySize = event.historySize
        
        for (i in 0 until historySize) {
            val x = event.getHistoricalX(i)
            val y = event.getHistoricalY(i)
            val pressure = event.getHistoricalPressure(i)
            
            strokeEngine.continueStroke(x, y, pressure)
        }
        
        // 현재 포인트
        val x = event.x
        val y = event.y
        val pressure = event.pressure
        
        strokeEngine.continueStroke(x, y, pressure)
        return true
    }
    
    private fun handleTouchUp(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        val pressure = event.pressure
        
        strokeEngine.continueStroke(x, y, pressure)
        strokeEngine.endStroke()
        return true
    }
    
    private fun handleTouchCancel(event: MotionEvent): Boolean {
        strokeEngine.cancelStroke()
        return true
    }
}
```

---

## 6. 필압 처리

### 6.1 PressureSensitivityHandler

```kotlin
class PressureSensitivityHandler {
    
    fun processPressure(rawPressure: Float, settings: PenSettings): Float {
        val normalized = rawPressure.coerceIn(0f, 1f)
        
        val sensitivity = settings.pressureSensitivity
        val adjusted = when {
            sensitivity < 1.0f -> normalized.pow(1f / sensitivity)
            sensitivity > 1.0f -> normalized.pow(sensitivity)
            else -> normalized
        }
        
        return adjusted.coerceIn(MIN_PRESSURE, MAX_PRESSURE)
    }
    
    fun smoothPressure(
        lastPressure: Float,
        currentPressure: Float,
        smoothingFactor: Float
    ): Float {
        return lastPressure * (1 - smoothingFactor) + 
               currentPressure * smoothingFactor
    }
    
    companion object {
        private const val MIN_PRESSURE = 0.1f
        private const val MAX_PRESSURE = 1.0f
    }
}
```

---

## 7. 스트로크 최적화

### 7.1 StrokeSimplifier

```kotlin
class StrokeSimplifier {
    
    fun simplify(stroke: Stroke, tolerance: Float): Stroke {
        return stroke.simplify(tolerance)
    }
    
    fun simplifyIncremental(stroke: Stroke): Stroke {
        val points = stroke.getAllPoints()
        
        if (points.size < 3) return stroke
        
        val keepCount = 100
        val toSimplify = if (points.size > keepCount) {
            points.dropLast(keepCount)
        } else {
            return stroke
        }
        
        val simplified = douglasPeucker(toSimplify, INCREMENTAL_TOLERANCE)
        val kept = points.takeLast(keepCount)
        
        return Stroke(
            points = (simplified + kept).toMutableList(),
            penSettings = stroke.penSettings
        )
    }
    
    private fun douglasPeucker(
        points: List<StrokePoint>,
        tolerance: Float
    ): List<StrokePoint> {
        if (points.size <= 2) return points
        
        var maxDistance = 0f
        var maxIndex = 0
        
        val start = points.first()
        val end = points.last()
        
        for (i in 1 until points.size - 1) {
            val distance = perpendicularDistance(points[i], start, end)
            if (distance > maxDistance) {
                maxDistance = distance
                maxIndex = i
            }
        }
        
        return if (maxDistance > tolerance) {
            val left = douglasPeucker(
                points.subList(0, maxIndex + 1), 
                tolerance
            )
            val right = douglasPeucker(
                points.subList(maxIndex, points.size), 
                tolerance
            )
            left.dropLast(1) + right
        } else {
            listOf(start, end)
        }
    }
    
    private fun perpendicularDistance(
        point: StrokePoint,
        lineStart: StrokePoint,
        lineEnd: StrokePoint
    ): Float {
        val dx = lineEnd.x - lineStart.x
        val dy = lineEnd.y - lineStart.y
        val norm = sqrt(dx * dx + dy * dy)
        
        if (norm == 0f) return 0f
        
        return abs(
            (point.y - lineStart.y) * dx - (point.x - lineStart.x) * dy
        ) / norm
    }
    
    companion object {
        private const val INCREMENTAL_TOLERANCE = 1.5f
    }
}
```

---

## 8. 펜 도구 관리

### 8.1 PenToolManager

```kotlin
class PenToolManager {
    
    fun createPenSettings(penType: PenType): PenSettings {
        return when (penType) {
            PenType.BASIC -> createBasicPen()
            PenType.PRESSURE_SENSITIVE -> createPressureSensitivePen()
            PenType.HIGHLIGHTER -> createHighlighter()
        }
    }
    
    private fun createBasicPen(): PenSettings {
        return PenSettings(
            penType = PenType.BASIC,
            color = Color.BLACK,
            baseWidth = 3f,
            opacity = 1.0f,
            pressureSensitivity = 0f
        )
    }
    
    private fun createPressureSensitivePen(): PenSettings {
        return PenSettings(
            penType = PenType.PRESSURE_SENSITIVE,
            color = Color.BLACK,
            baseWidth = 5f,
            opacity = 1.0f,
            pressureSensitivity = 1.0f
        )
    }
    
    private fun createHighlighter(): PenSettings {
        return PenSettings(
            penType = PenType.HIGHLIGHTER,
            color = Color.YELLOW,
            baseWidth = 20f,
            opacity = 0.3f,
            pressureSensitivity = 0f
        )
    }
}
```

---

## 9. 변경 이력 관리

### 9.1 StrokeAction

```kotlin
sealed class StrokeAction {
    data class Add(val stroke: Stroke) : StrokeAction()
    data class Remove(val stroke: Stroke, val index: Int) : StrokeAction()
    data class Clear(val strokes: List<Stroke>) : StrokeAction()
}

private fun recordAction(action: StrokeAction) {
    undoStack.add(action)
    redoStack.clear()
}

fun undo() {
    if (undoStack.isEmpty()) return
    
    val action = undoStack.removeAt(undoStack.size - 1)
    
    when (action) {
        is StrokeAction.Add -> {
            layer.removeStroke(action.stroke)
            notifyStrokeRemoved(action.stroke)
        }
        is StrokeAction.Remove -> {
            // 원래 위치에 복원하는 로직 필요
            layer.addStroke(action.stroke)
            notifyStrokeAdded(action.stroke)
        }
        is StrokeAction.Clear -> {
            action.strokes.forEach { layer.addStroke(it) }
            notifyLayerChanged()
        }
    }

    redoStack.add(action)
    rendererCallback?.onLayerChanged()
}

fun redo() {
    if (redoStack.isEmpty()) return

    val action = redoStack.removeAt(redoStack.size - 1)

    when (action) {
        is StrokeAction.Add -> {
            layer.addStroke(action.stroke)
            notifyStrokeAdded(action.stroke)
        }
        is StrokeAction.Remove -> {
            layer.removeStroke(action.stroke)
            notifyStrokeRemoved(action.stroke)
        }
        is StrokeAction.Clear -> {
            layer.clear()
            notifyLayerChanged()
        }
    }

    undoStack.add(action)
    rendererCallback?.onLayerChanged()
}

fun canUndo(): Boolean = undoStack.isNotEmpty()
fun canRedo(): Boolean = redoStack.isNotEmpty()
```

---

## 10. 렌더링 인터페이스

```kotlin
interface HandwritingRendererCallback {
    fun onStrokeStarted(stroke: Stroke)
    fun onStrokeUpdated(stroke: Stroke)
    fun onStrokeEnded(stroke: Stroke)
    fun onStrokeCancelled(stroke: Stroke)
    fun onLayerChanged()
}
```

---

## 11. 공개 인터페이스

```kotlin
interface IStrokeEngine {
    // 스트로크 작성
    fun startStroke(x: Float, y: Float, pressure: Float)
    fun continueStroke(x: Float, y: Float, pressure: Float)
    fun endStroke()
    fun cancelStroke()
    
    // 펜 설정
    fun setPenSettings(settings: PenSettings)
    fun getPenSettings(): PenSettings
    
    // 레이어 접근
    fun getLayer(): HandwritingLayer
    
    // 텍스트 문서 통합
    fun insertIntoDocument(
        document: TextDocument,
        sectionIndex: Int,
        paragraphIndex: Int
    )
    fun extractFromDocument(document: TextDocument): HandwritingLayer
    
    // 히스토리
    fun undo()
    fun redo()
    fun canUndo(): Boolean
    fun canRedo(): Boolean
}
```

---

## 12. .docx 통합 시나리오

### 시나리오 1: 손글씨 작성 후 저장

```
1. 사용자가 손글씨 작성
   → StrokeEngine.startStroke/continueStroke/endStroke
   → HandwritingLayer에 Stroke 추가

2. 문서 저장 시
   → StrokeEngine.insertIntoDocument()
   → 각 Stroke → DrawingElement로 변환
   → ParagraphContent.Drawing으로 TextDocument에 삽입

3. 문서 관리 모듈이 직렬화
   → TextDocument 순회
   → ParagraphContent.Drawing 발견
   → DrawingElement.vectorData (SVG)를 DrawingML로 변환
   → .docx 파일에 저장
```

### 시나리오 2: .docx 파일에서 로드

```
1. 문서 관리 모듈이 역직렬화
   → .docx 파일에서 DrawingML 파싱
   → DrawingElement 생성 (vectorData에 SVG)
   → ParagraphContent.Drawing으로 TextDocument 구성

2. 손글씨 편집 모드 진입 시
   → StrokeEngine.extractFromDocument()
   → ParagraphContent.Drawing에서 DrawingElement 추출
   → DrawingElement → Stroke 복원
   → HandwritingLayer에 추가

3. 사용자가 손글씨 수정 가능
```

---

**문서 버전**: 0.3
**변경 사항 (v0.2 → v0.3)**:
- DrawingElement 구조 통일 (텍스트 편집 모듈 v0.5의 metadata 필드 활용)
- createHandwritingDrawingElement() 헬퍼 함수 추가
- getPenSettings(), getBounds() 확장 함수 추가
- HandwritingChangeListener 인터페이스 정의
- StrokeEngine에 리스너 관리 기능 추가 (addChangeListener, removeChangeListener)
- 손글씨 추가/삭제 시 자동 리스너 통지 (레이아웃 엔진 무효화 지원)

**이전 버전 변경 이력 (v0.1 → v0.2)**:
- HLD 준수, .docx 통합, 직렬화 제외

**작성 완료일**: 2025-10-06
**다음 문서**: 문서 관리 모듈 LLD (DrawingML 직렬화 담당)