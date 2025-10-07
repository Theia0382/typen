# Docunote - Low-Level Design (LLD)
## 손글씨 모듈 (.docx 호환 + Android API 통합)

## 1. 문서 정보
**프로젝트명**: Docunote
**모듈명**: Handwriting Module (DOCX Compatible with Android API Integration)
**문서 버전**: 0.4
**작성일**: 2025-10-06
**HLD 참조**: Docunote HLD v0.1 (섹션 3.2.3)

**변경 이력 (v0.3 → v0.4)**:
- **MotionEvent → StrokePoint 변환 로직 상세화**
  - MotionEvent의 모든 속성 (x, y, pressure, size, orientation, tilt) 처리
  - Historical points 일괄 처리 로직
  - 멀티터치 처리 및 포인터 ID 관리
  - 팜 리젝션(palm rejection) 로직 추가
- **Android Path 생성 구체화**
  - StrokePoint 리스트 → Android Path 객체 변환 상세 로직
  - 필압에 따른 가변 너비 Path 생성 (다각형 근사 방법)
  - Catmull-Rom spline 기반 부드러운 곡선 생성
  - Path 재사용 및 메모리 최적화
- **Canvas 렌더링 통합**
  - Path와 Paint 객체 설정 및 관리
  - 실시간 렌더링 최적화 (부분 무효화 영역 계산)
  - 120Hz 성능 목표 달성을 위한 오프스크린 버퍼링
  - Hardware acceleration 활용 전략
- **실제 구현 가능한 Kotlin 코드 예시 추가**
  - MotionEventProcessor 클래스 구현
  - PathBuilder 클래스 구현 (가변 너비 Path 생성)
  - HandwritingRenderer 클래스 구현 (Canvas 렌더링)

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
- **MotionEventProcessor** (신규): MotionEvent → StrokePoint 변환
- **PathBuilder** (신규): StrokePoint → Android Path 변환
- **HandwritingRenderer** (신규): Canvas 렌더링 통합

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
├── androidPath: Path (캐시)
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
    private var bounds: RectF? = null,
    private var cachedPath: Path? = null // Android Path 캐시
) {

    fun addPoint(point: StrokePoint) {
        points.add(point)
        invalidateCaches()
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
            val halfWidth = point.calculatedWidth / 2
            minX = minOf(minX, point.x - halfWidth)
            minY = minOf(minY, point.y - halfWidth)
            maxX = maxOf(maxX, point.x + halfWidth)
            maxY = maxOf(maxY, point.y + halfWidth)
        }

        return RectF(minX, minY, maxX, maxY)
    }

    private fun invalidateCaches() {
        bounds = null
        cachedPath = null
    }

    /**
     * Android Path 객체 반환 (캐시됨)
     * PathBuilder가 생성한 Path를 캐시
     */
    fun getAndroidPath(): Path {
        if (cachedPath == null) {
            cachedPath = Path()
            // PathBuilder가 실제로 Path를 구성함 (섹션 5.3 참조)
        }
        return cachedPath!!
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
            bounds = null,
            cachedPath = null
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
            bounds = bounds?.let { RectF(it) },
            cachedPath = cachedPath?.let { Path(it) }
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
 * v0.4: MotionEvent의 모든 관련 속성 포함
 */
data class StrokePoint(
    val x: Float,
    val y: Float,
    val pressure: Float = 1.0f,
    val timestamp: Long = System.currentTimeMillis(),
    val calculatedWidth: Float = 0f,

    // v0.4 추가: MotionEvent 추가 속성
    val size: Float = 0f,           // 터치 영역 크기 (팜 리젝션에 사용)
    val orientation: Float = 0f,    // 터치 방향 (라디안)
    val tiltX: Float = 0f,          // 스타일러스 X축 기울기 (라디안)
    val tiltY: Float = 0f           // 스타일러스 Y축 기울기 (라디안)
) {
    fun distanceTo(other: StrokePoint): Float {
        val dx = x - other.x
        val dy = y - other.y
        return sqrt(dx * dx + dy * dy)
    }

    /**
     * 팜 리젝션: 터치 크기가 너무 크면 손바닥으로 판단
     */
    fun isProbablyPalm(): Boolean {
        return size > PALM_SIZE_THRESHOLD
    }

    companion object {
        private const val PALM_SIZE_THRESHOLD = 0.5f // MotionEvent.size는 0~1 범위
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

## 5. Android API 통합 (v0.4 신규)

### 5.1 MotionEventProcessor - MotionEvent → StrokePoint 변환

```kotlin
/**
 * MotionEvent를 StrokePoint로 변환하는 프로세서
 *
 * 주요 기능:
 * - MotionEvent의 모든 관련 속성 추출
 * - Historical points 일괄 처리
 * - 멀티터치 포인터 ID 관리
 * - 팜 리젝션(palm rejection)
 */
class MotionEventProcessor(
    private val strokeEngine: StrokeEngine
) {

    // 현재 추적 중인 포인터 ID (스타일러스 펜만 추적)
    private var activePointerId: Int? = null

    /**
     * MotionEvent를 처리하여 StrokeEngine에 전달
     */
    fun processMotionEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                return handleActionDown(event, event.actionIndex)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                // 멀티터치 시작: 스타일러스가 아니면 무시
                return handleActionDown(event, event.actionIndex)
            }
            MotionEvent.ACTION_MOVE -> {
                return handleActionMove(event)
            }
            MotionEvent.ACTION_UP -> {
                return handleActionUp(event, event.actionIndex)
            }
            MotionEvent.ACTION_POINTER_UP -> {
                // 멀티터치 종료
                return handleActionUp(event, event.actionIndex)
            }
            MotionEvent.ACTION_CANCEL -> {
                return handleActionCancel(event)
            }
        }
        return false
    }

    /**
     * ACTION_DOWN 또는 ACTION_POINTER_DOWN 처리
     */
    private fun handleActionDown(event: MotionEvent, pointerIndex: Int): Boolean {
        // 이미 활성 포인터가 있으면 무시 (동시에 하나의 스트로크만)
        if (activePointerId != null) {
            return false
        }

        val pointerId = event.getPointerId(pointerIndex)
        val toolType = event.getToolType(pointerIndex)

        // 스타일러스 펜만 허용 (손가락 입력 무시)
        if (toolType != MotionEvent.TOOL_TYPE_STYLUS &&
            toolType != MotionEvent.TOOL_TYPE_ERASER) {
            return false
        }

        // MotionEvent에서 StrokePoint 추출
        val strokePoint = extractStrokePoint(event, pointerIndex)

        // 팜 리젝션: 손바닥으로 판단되면 무시
        if (strokePoint.isProbablyPalm()) {
            return false
        }

        // 활성 포인터로 설정
        activePointerId = pointerId

        // StrokeEngine에 시작 통지
        strokeEngine.startStroke(
            x = strokePoint.x,
            y = strokePoint.y,
            pressure = strokePoint.pressure
        )

        return true
    }

    /**
     * ACTION_MOVE 처리 (historical points 포함)
     */
    private fun handleActionMove(event: MotionEvent): Boolean {
        val activeId = activePointerId ?: return false

        // 현재 포인터 인덱스 찾기
        val pointerIndex = event.findPointerIndex(activeId)
        if (pointerIndex == -1) {
            // 포인터가 사라짐
            activePointerId = null
            strokeEngine.cancelStroke()
            return false
        }

        // Historical points 먼저 처리 (순서 보장)
        val historySize = event.historySize
        for (h in 0 until historySize) {
            val historicalPoint = extractHistoricalStrokePoint(event, pointerIndex, h)

            strokeEngine.continueStroke(
                x = historicalPoint.x,
                y = historicalPoint.y,
                pressure = historicalPoint.pressure
            )
        }

        // 현재 포인트 처리
        val currentPoint = extractStrokePoint(event, pointerIndex)

        strokeEngine.continueStroke(
            x = currentPoint.x,
            y = currentPoint.y,
            pressure = currentPoint.pressure
        )

        return true
    }

    /**
     * ACTION_UP 또는 ACTION_POINTER_UP 처리
     */
    private fun handleActionUp(event: MotionEvent, pointerIndex: Int): Boolean {
        val pointerId = event.getPointerId(pointerIndex)

        // 활성 포인터가 아니면 무시
        if (pointerId != activePointerId) {
            return false
        }

        // 마지막 포인트 추가
        val lastPoint = extractStrokePoint(event, pointerIndex)

        strokeEngine.continueStroke(
            x = lastPoint.x,
            y = lastPoint.y,
            pressure = lastPoint.pressure
        )

        // 스트로크 종료
        strokeEngine.endStroke()

        // 활성 포인터 해제
        activePointerId = null

        return true
    }

    /**
     * ACTION_CANCEL 처리
     */
    private fun handleActionCancel(event: MotionEvent): Boolean {
        if (activePointerId == null) {
            return false
        }

        strokeEngine.cancelStroke()
        activePointerId = null

        return true
    }

    /**
     * MotionEvent에서 현재 StrokePoint 추출
     */
    private fun extractStrokePoint(event: MotionEvent, pointerIndex: Int): StrokePoint {
        return StrokePoint(
            x = event.getX(pointerIndex),
            y = event.getY(pointerIndex),
            pressure = event.getPressure(pointerIndex),
            timestamp = event.eventTime,
            calculatedWidth = 0f, // StrokeEngine이 계산
            size = event.getSize(pointerIndex),
            orientation = event.getOrientation(pointerIndex),
            tiltX = getTiltX(event, pointerIndex),
            tiltY = getTiltY(event, pointerIndex)
        )
    }

    /**
     * MotionEvent의 historical point에서 StrokePoint 추출
     */
    private fun extractHistoricalStrokePoint(
        event: MotionEvent,
        pointerIndex: Int,
        historyIndex: Int
    ): StrokePoint {
        return StrokePoint(
            x = event.getHistoricalX(pointerIndex, historyIndex),
            y = event.getHistoricalY(pointerIndex, historyIndex),
            pressure = event.getHistoricalPressure(pointerIndex, historyIndex),
            timestamp = event.getHistoricalEventTime(historyIndex),
            calculatedWidth = 0f,
            size = event.getHistoricalSize(pointerIndex, historyIndex),
            orientation = event.getHistoricalOrientation(pointerIndex, historyIndex),
            tiltX = getHistoricalTiltX(event, pointerIndex, historyIndex),
            tiltY = getHistoricalTiltY(event, pointerIndex, historyIndex)
        )
    }

    /**
     * 스타일러스 X축 기울기 추출 (MotionEvent.AXIS_TILT)
     */
    private fun getTiltX(event: MotionEvent, pointerIndex: Int): Float {
        return event.getAxisValue(MotionEvent.AXIS_TILT, pointerIndex)
    }

    /**
     * 스타일러스 Y축 기울기 추출
     */
    private fun getTiltY(event: MotionEvent, pointerIndex: Int): Float {
        // Android는 AXIS_TILT 하나로 기울기를 제공
        // orientation과 결합하여 X/Y 분리 가능
        val tilt = event.getAxisValue(MotionEvent.AXIS_TILT, pointerIndex)
        val orientation = event.getOrientation(pointerIndex)

        // 간단한 근사 (실제로는 더 복잡한 계산 필요)
        return tilt * sin(orientation)
    }

    /**
     * Historical tilt X 추출
     */
    private fun getHistoricalTiltX(
        event: MotionEvent,
        pointerIndex: Int,
        historyIndex: Int
    ): Float {
        return event.getHistoricalAxisValue(
            MotionEvent.AXIS_TILT,
            pointerIndex,
            historyIndex
        )
    }

    /**
     * Historical tilt Y 추출
     */
    private fun getHistoricalTiltY(
        event: MotionEvent,
        pointerIndex: Int,
        historyIndex: Int
    ): Float {
        val tilt = event.getHistoricalAxisValue(
            MotionEvent.AXIS_TILT,
            pointerIndex,
            historyIndex
        )
        val orientation = event.getHistoricalOrientation(pointerIndex, historyIndex)

        return tilt * sin(orientation)
    }
}
```

### 5.2 사용 예시 (View 또는 Activity에서)

```kotlin
class HandwritingView(context: Context, attrs: AttributeSet?) : View(context, attrs) {

    private val layer = HandwritingLayer()
    private val strokeEngine = StrokeEngine(
        layer = layer,
        pressureHandler = PressureSensitivityHandler(),
        simplifier = StrokeSimplifier(),
        rendererCallback = handwritingRenderer
    )
    private val motionEventProcessor = MotionEventProcessor(strokeEngine)
    private val handwritingRenderer = HandwritingRenderer(this)

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val handled = motionEventProcessor.processMotionEvent(event)
        return handled || super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        handwritingRenderer.renderLayer(canvas, layer)
    }
}
```

---

### 5.3 PathBuilder - StrokePoint → Android Path 변환

```kotlin
/**
 * StrokePoint 리스트를 Android Path 객체로 변환
 *
 * 주요 기능:
 * - Catmull-Rom spline 기반 부드러운 곡선 생성
 * - 필압에 따른 가변 너비 Path (다각형 근사)
 * - Path 재사용 및 메모리 최적화
 */
class PathBuilder {

    // Path 객체 재사용 풀 (메모리 최적화)
    private val pathPool = mutableListOf<Path>()

    /**
     * Stroke를 Android Path로 변환
     *
     * @param stroke 변환할 스트로크
     * @param variableWidth 가변 너비 사용 여부 (필압 펜일 때 true)
     * @return Android Path 객체
     */
    fun buildPath(stroke: Stroke, variableWidth: Boolean = true): Path {
        val points = stroke.getAllPoints()

        if (points.isEmpty()) {
            return getOrCreatePath()
        }

        return if (variableWidth && stroke.penSettings.penType == PenType.PRESSURE_SENSITIVE) {
            buildVariableWidthPath(points)
        } else {
            buildUniformWidthPath(points)
        }
    }

    /**
     * 일정한 너비의 Path 생성 (기본 펜, 형광펜)
     * Catmull-Rom spline으로 부드러운 곡선
     */
    private fun buildUniformWidthPath(points: List<StrokePoint>): Path {
        val path = getOrCreatePath()
        path.reset()

        if (points.isEmpty()) return path

        if (points.size == 1) {
            // 점 하나: 작은 원
            val p = points[0]
            path.addCircle(p.x, p.y, p.calculatedWidth / 2, Path.Direction.CW)
            return path
        }

        if (points.size == 2) {
            // 점 두 개: 직선
            path.moveTo(points[0].x, points[0].y)
            path.lineTo(points[1].x, points[1].y)
            return path
        }

        // 점 세 개 이상: Catmull-Rom spline
        path.moveTo(points[0].x, points[0].y)

        for (i in 0 until points.size - 1) {
            val p0 = if (i > 0) points[i - 1] else points[i]
            val p1 = points[i]
            val p2 = points[i + 1]
            val p3 = if (i < points.size - 2) points[i + 2] else points[i + 1]

            // Catmull-Rom spline 제어점 계산
            val cp1x = p1.x + (p2.x - p0.x) / 6f
            val cp1y = p1.y + (p2.y - p0.y) / 6f
            val cp2x = p2.x - (p3.x - p1.x) / 6f
            val cp2y = p2.y - (p3.y - p1.y) / 6f

            path.cubicTo(cp1x, cp1y, cp2x, cp2y, p2.x, p2.y)
        }

        return path
    }

    /**
     * 가변 너비의 Path 생성 (필압 감지 펜)
     * 다각형 근사 방법: 중심선의 양 옆으로 너비만큼 오프셋된 점들을 연결
     */
    private fun buildVariableWidthPath(points: List<StrokePoint>): Path {
        val path = getOrCreatePath()
        path.reset()

        if (points.isEmpty()) return path

        if (points.size == 1) {
            // 점 하나: 필압에 따른 원
            val p = points[0]
            path.addCircle(p.x, p.y, p.calculatedWidth / 2, Path.Direction.CW)
            return path
        }

        // 좌측 윤곽선과 우측 윤곽선을 계산
        val leftOutline = mutableListOf<PointF>()
        val rightOutline = mutableListOf<PointF>()

        for (i in points.indices) {
            val point = points[i]
            val halfWidth = point.calculatedWidth / 2

            // 접선 벡터 계산 (이전 점과 다음 점 사이)
            val tangent = when {
                i == 0 -> {
                    // 첫 점: 다음 점과의 방향
                    val next = points[i + 1]
                    PointF(next.x - point.x, next.y - point.y)
                }
                i == points.size - 1 -> {
                    // 마지막 점: 이전 점과의 방향
                    val prev = points[i - 1]
                    PointF(point.x - prev.x, point.y - prev.y)
                }
                else -> {
                    // 중간 점: 이전 점과 다음 점의 평균 방향
                    val prev = points[i - 1]
                    val next = points[i + 1]
                    PointF(next.x - prev.x, next.y - prev.y)
                }
            }

            // 접선 정규화
            val tangentLength = sqrt(tangent.x * tangent.x + tangent.y * tangent.y)
            if (tangentLength > 0) {
                tangent.x /= tangentLength
                tangent.y /= tangentLength
            }

            // 법선 벡터 (접선에 수직)
            val normal = PointF(-tangent.y, tangent.x)

            // 좌우 윤곽선 점 계산
            leftOutline.add(PointF(
                point.x - normal.x * halfWidth,
                point.y - normal.y * halfWidth
            ))
            rightOutline.add(PointF(
                point.x + normal.x * halfWidth,
                point.y + normal.y * halfWidth
            ))
        }

        // Path 구성: 좌측 윤곽선 → 우측 윤곽선 역순
        if (leftOutline.isNotEmpty()) {
            path.moveTo(leftOutline[0].x, leftOutline[0].y)

            // 좌측 윤곽선 따라가기 (Catmull-Rom spline)
            for (i in 0 until leftOutline.size - 1) {
                val p0 = if (i > 0) leftOutline[i - 1] else leftOutline[i]
                val p1 = leftOutline[i]
                val p2 = leftOutline[i + 1]
                val p3 = if (i < leftOutline.size - 2) leftOutline[i + 2] else leftOutline[i + 1]

                val cp1x = p1.x + (p2.x - p0.x) / 6f
                val cp1y = p1.y + (p2.y - p0.y) / 6f
                val cp2x = p2.x - (p3.x - p1.x) / 6f
                val cp2y = p2.y - (p3.y - p1.y) / 6f

                path.cubicTo(cp1x, cp1y, cp2x, cp2y, p2.x, p2.y)
            }

            // 우측 윤곽선 역순으로 따라가기
            for (i in rightOutline.size - 1 downTo 1) {
                val p0 = if (i < rightOutline.size - 1) rightOutline[i + 1] else rightOutline[i]
                val p1 = rightOutline[i]
                val p2 = rightOutline[i - 1]
                val p3 = if (i > 1) rightOutline[i - 2] else rightOutline[i - 1]

                val cp1x = p1.x + (p2.x - p0.x) / 6f
                val cp1y = p1.y + (p2.y - p0.y) / 6f
                val cp2x = p2.x - (p3.x - p1.x) / 6f
                val cp2y = p2.y - (p3.y - p1.y) / 6f

                path.cubicTo(cp1x, cp1y, cp2x, cp2y, p2.x, p2.y)
            }

            // Path 닫기
            path.close()
        }

        return path
    }

    /**
     * Path 객체 재사용 풀에서 가져오거나 생성
     */
    private fun getOrCreatePath(): Path {
        return if (pathPool.isNotEmpty()) {
            pathPool.removeAt(pathPool.size - 1)
        } else {
            Path()
        }
    }

    /**
     * Path를 풀로 반환 (재사용)
     */
    fun recyclePath(path: Path) {
        path.reset()
        if (pathPool.size < MAX_POOL_SIZE) {
            pathPool.add(path)
        }
    }

    companion object {
        private const val MAX_POOL_SIZE = 20
    }
}
```

---

### 5.4 HandwritingRenderer - Canvas 렌더링 통합

```kotlin
/**
 * Canvas를 사용한 손글씨 렌더링
 *
 * 주요 기능:
 * - Path와 Paint 객체 설정 및 관리
 * - 실시간 렌더링 최적화 (부분 무효화)
 * - 120Hz 성능 목표 달성을 위한 오프스크린 버퍼링
 * - Hardware acceleration 활용
 */
class HandwritingRenderer(
    private val view: View
) : HandwritingRendererCallback {

    private val pathBuilder = PathBuilder()

    // Paint 객체 캐시 (펜 타입별)
    private val paintCache = mutableMapOf<PenSettings, Paint>()

    // 오프스크린 비트맵 캐시 (완료된 스트로크들)
    private var offscreenBitmap: Bitmap? = null
    private var offscreenCanvas: Canvas? = null

    // 무효화 영역 (부분 렌더링 최적화)
    private val dirtyRect = RectF()
    private var isDirty = false

    /**
     * 전체 레이어를 Canvas에 렌더링
     */
    fun renderLayer(canvas: Canvas, layer: HandwritingLayer) {
        if (!layer.metadata.visible) return

        // 1. 오프스크린 비트맵에 캐시된 스트로크 그리기
        offscreenBitmap?.let { bitmap ->
            canvas.drawBitmap(bitmap, 0f, 0f, null)
        }

        // 2. 현재 작성 중인 스트로크는 직접 그리기 (실시간)
        // (StrokeEngine이 onStrokeUpdated를 통해 알림)
    }

    /**
     * 개별 스트로크를 Canvas에 렌더링
     */
    fun renderStroke(canvas: Canvas, stroke: Stroke) {
        val paint = getOrCreatePaint(stroke.penSettings)

        // PathBuilder로 Path 생성
        val path = pathBuilder.buildPath(
            stroke = stroke,
            variableWidth = stroke.penSettings.penType == PenType.PRESSURE_SENSITIVE
        )

        // Canvas에 그리기
        canvas.drawPath(path, paint)

        // Path 재사용 풀로 반환
        pathBuilder.recyclePath(path)
    }

    /**
     * Paint 객체 생성 또는 캐시에서 가져오기
     */
    private fun getOrCreatePaint(penSettings: PenSettings): Paint {
        return paintCache.getOrPut(penSettings) {
            Paint().apply {
                color = penSettings.color.toArgb()
                alpha = (penSettings.opacity * 255).toInt()
                style = Paint.Style.FILL // 가변 너비는 FILL, 일정 너비는 STROKE
                strokeWidth = penSettings.baseWidth
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                isAntiAlias = true
                isDither = true

                // 형광펜인 경우 blend mode 설정
                if (penSettings.penType == PenType.HIGHLIGHTER) {
                    // 반투명 효과
                    alpha = (penSettings.opacity * 255).toInt()
                }

                // Hardware acceleration 활성화
                // (View에서 setLayerType(LAYER_TYPE_HARDWARE, null) 필요)
            }
        }
    }

    /**
     * 일정 너비 펜을 위한 Paint (STROKE 스타일)
     */
    private fun getStrokePaint(penSettings: PenSettings): Paint {
        return Paint().apply {
            color = penSettings.color.toArgb()
            alpha = (penSettings.opacity * 255).toInt()
            style = Paint.Style.STROKE // 일정 너비
            strokeWidth = penSettings.baseWidth
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            isAntiAlias = true
            isDither = true
        }
    }

    // ========================================
    // HandwritingRendererCallback 구현
    // ========================================

    override fun onStrokeStarted(stroke: Stroke) {
        // 실시간 렌더링 준비
        dirtyRect.set(stroke.getBounds())
        isDirty = true

        // 부분 무효화 (성능 최적화)
        invalidateRegion(dirtyRect)
    }

    override fun onStrokeUpdated(stroke: Stroke) {
        // 무효화 영역 확장
        dirtyRect.union(stroke.getBounds())

        // 부분 무효화
        invalidateRegion(dirtyRect)
    }

    override fun onStrokeEnded(stroke: Stroke) {
        // 완료된 스트로크를 오프스크린 비트맵에 캐시
        ensureOffscreenBitmap()

        offscreenCanvas?.let { canvas ->
            renderStroke(canvas, stroke)
        }

        // 전체 무효화
        isDirty = false
        view.invalidate()
    }

    override fun onStrokeCancelled(stroke: Stroke) {
        // 무효화 영역 리셋
        isDirty = false
        view.invalidate()
    }

    override fun onLayerChanged() {
        // 레이어 전체 변경 시 오프스크린 비트맵 재생성
        rebuildOffscreenBitmap()
        view.invalidate()
    }

    // ========================================
    // 오프스크린 버퍼링 (120Hz 성능 최적화)
    // ========================================

    /**
     * 오프스크린 비트맵 생성 또는 확인
     */
    private fun ensureOffscreenBitmap() {
        val width = view.width
        val height = view.height

        if (width <= 0 || height <= 0) return

        if (offscreenBitmap == null ||
            offscreenBitmap!!.width != width ||
            offscreenBitmap!!.height != height) {

            // 비트맵 생성
            offscreenBitmap = Bitmap.createBitmap(
                width,
                height,
                Bitmap.Config.ARGB_8888
            )
            offscreenCanvas = Canvas(offscreenBitmap!!)
        }
    }

    /**
     * 오프스크린 비트맵 재생성 (레이어 전체 변경 시)
     */
    private fun rebuildOffscreenBitmap() {
        ensureOffscreenBitmap()

        offscreenCanvas?.let { canvas ->
            // 비트맵 초기화
            canvas.drawColor(android.graphics.Color.TRANSPARENT, PorterDuff.Mode.CLEAR)

            // 모든 스트로크 다시 그리기
            // (StrokeEngine.getLayer()에서 가져와야 함)
        }
    }

    /**
     * 부분 무효화 (성능 최적화)
     */
    private fun invalidateRegion(rect: RectF) {
        // Android View의 invalidate(Rect)를 사용하여 부분 영역만 다시 그리기
        // 120Hz 달성을 위해 최소 영역만 무효화

        val left = rect.left.toInt()
        val top = rect.top.toInt()
        val right = rect.right.toInt()
        val bottom = rect.bottom.toInt()

        view.invalidate(left, top, right, bottom)
    }

    /**
     * 리소스 정리
     */
    fun release() {
        offscreenBitmap?.recycle()
        offscreenBitmap = null
        offscreenCanvas = null
        paintCache.clear()
    }
}
```

### 5.5 120Hz 성능 최적화 전략

```kotlin
/**
 * 120Hz 렌더링을 위한 최적화 전략
 *
 * 1. Hardware Acceleration 활성화
 *    - View.setLayerType(LAYER_TYPE_HARDWARE, null)
 *    - GPU를 활용한 Path 렌더링
 *
 * 2. 부분 무효화 (Partial Invalidation)
 *    - View.invalidate(Rect)로 변경된 영역만 다시 그리기
 *    - 전체 화면 렌더링 회피
 *
 * 3. 오프스크린 버퍼링
 *    - 완료된 스트로크는 Bitmap에 캐시
 *    - 현재 작성 중인 스트로크만 실시간 렌더링
 *
 * 4. Path 객체 재사용
 *    - PathBuilder의 풀로 Path 객체 재사용
 *    - GC 압박 감소
 *
 * 5. Paint 객체 캐시
 *    - 펜 설정별 Paint 객체 재사용
 *    - 객체 생성 오버헤드 제거
 *
 * 6. 점 간소화
 *    - Douglas-Peucker 알고리즘으로 불필요한 점 제거
 *    - Path 복잡도 감소
 */

/**
 * View 설정 예시
 */
class HandwritingView(context: Context, attrs: AttributeSet?) : View(context, attrs) {

    init {
        // Hardware acceleration 활성화
        setLayerType(LAYER_TYPE_HARDWARE, null)

        // 렌더링 우선순위 설정
        isDrawingCacheEnabled = false // Deprecated이므로 사용 안 함
    }

    override fun onDraw(canvas: Canvas) {
        // 성능 측정 (개발 모드에서만)
        val startTime = System.nanoTime()

        super.onDraw(canvas)
        handwritingRenderer.renderLayer(canvas, layer)

        val elapsed = System.nanoTime() - startTime
        val fps = 1_000_000_000.0 / elapsed

        // 120Hz = 8.33ms per frame
        // 목표: 각 프레임을 8ms 이내에 렌더링
        if (BuildConfig.DEBUG && elapsed > 8_000_000) {
            Log.w("HandwritingView", "Frame time: ${elapsed / 1_000_000.0}ms (FPS: $fps)")
        }
    }
}
```

---

## 6. 터치 입력 처리 (v0.3 기반, v0.4 업데이트)

### 6.1 HandwritingInputHandler

```kotlin
/**
 * v0.4: MotionEventProcessor로 대체됨
 * 이전 버전 호환성을 위해 유지
 */
class HandwritingInputHandler(
    private val motionEventProcessor: MotionEventProcessor
) {

    fun handleTouchEvent(event: MotionEvent): Boolean {
        return motionEventProcessor.processMotionEvent(event)
    }
}
```

---

## 7. 필압 처리

### 7.1 PressureSensitivityHandler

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

## 8. 스트로크 최적화

### 8.1 StrokeSimplifier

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

## 9. 펜 도구 관리

### 9.1 PenToolManager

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

## 10. 변경 이력 관리

### 10.1 StrokeAction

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

## 11. 렌더링 인터페이스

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

## 12. 공개 인터페이스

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

## 13. .docx 통합 시나리오

### 시나리오 1: 손글씨 작성 후 저장

```
1. 사용자가 손글씨 작성
   → MotionEventProcessor.processMotionEvent()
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

## 14. 구현 체크리스트 (v0.4 기준)

### 14.1 핵심 클래스 구현
- [ ] HandwritingLayer (엔티티)
- [ ] Stroke (엔티티)
- [ ] StrokePoint (값 객체)
- [ ] PenSettings (값 객체)
- [ ] StrokeEngine (편집 로직)

### 14.2 Android API 통합 (v0.4 신규)
- [ ] MotionEventProcessor 구현
  - [ ] MotionEvent → StrokePoint 변환
  - [ ] Historical points 처리
  - [ ] 멀티터치 포인터 관리
  - [ ] 팜 리젝션
- [ ] PathBuilder 구현
  - [ ] 일정 너비 Path 생성
  - [ ] 가변 너비 Path 생성 (필압)
  - [ ] Catmull-Rom spline
  - [ ] Path 재사용 풀
- [ ] HandwritingRenderer 구현
  - [ ] Canvas 렌더링
  - [ ] Paint 객체 캐시
  - [ ] 오프스크린 버퍼링
  - [ ] 부분 무효화
  - [ ] 120Hz 성능 최적화

### 14.3 지원 기능
- [ ] PressureSensitivityHandler 구현
- [ ] StrokeSimplifier 구현
- [ ] PenToolManager 구현
- [ ] Undo/Redo 지원

### 14.4 .docx 통합
- [ ] Stroke → DrawingElement 변환
- [ ] DrawingElement → Stroke 복원
- [ ] SVG path data 생성
- [ ] TextDocument 통합

### 14.5 성능 최적화
- [ ] Hardware acceleration 활성화
- [ ] 부분 무효화 (Partial Invalidation)
- [ ] 오프스크린 버퍼링
- [ ] Path 객체 재사용
- [ ] Paint 객체 캐시
- [ ] Douglas-Peucker 간소화
- [ ] 120Hz 목표 달성 확인

---

**문서 버전**: 0.4
**변경 사항 (v0.3 → v0.4)**:
- **MotionEvent 처리 상세화**: MotionEventProcessor 클래스 추가, 모든 MotionEvent 속성 처리, historical points 일괄 처리, 멀티터치 포인터 관리, 팜 리젝션
- **Android Path 생성 구체화**: PathBuilder 클래스 추가, 일정/가변 너비 Path 생성, Catmull-Rom spline 기반 부드러운 곡선, Path 재사용 풀
- **Canvas 렌더링 통합**: HandwritingRenderer 클래스 추가, Paint 객체 캐시, 오프스크린 버퍼링, 부분 무효화, 120Hz 성능 최적화 전략
- **실제 구현 가능한 Kotlin 코드 예시**: 모든 신규 클래스에 대한 완전한 구현 예시 제공
- StrokePoint에 size, orientation, tiltX, tiltY 필드 추가
- Stroke에 cachedPath 필드 추가 (Android Path 캐시)
- 구현 체크리스트 업데이트

**이전 버전 변경 이력**:
- v0.2 → v0.3: DrawingElement 구조 통일, HandwritingChangeListener 추가, 리스너 관리 기능
- v0.1 → v0.2: HLD 준수, .docx 통합, 직렬화 제외

**작성 완료일**: 2025-10-06
**다음 단계**: 구현 가능성 검증, 실제 Android 프로젝트에서 구현 및 성능 테스트
