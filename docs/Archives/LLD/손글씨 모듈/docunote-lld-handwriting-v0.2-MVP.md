# Docunote 손글씨 모듈 LLD v0.2 (MVP Phase 2)

## 문서 정보

**문서 번호**: DOC-LLD-HANDWRITING-MVP-002
**버전**: v0.2 (MVP Phase 2 - InputHandlerManager 재설계 반영)
**작성일**: 2025-10-15
**작성자**: design-architect (Claude)
**기준 문서**:
- HLD v0.12 (섹션 3.2.3, 8.1.5)
- MVP 로드맵 v0.6
- Phase 2 개발 계획 v1.0
- 제품 스펙 (note-app-spec.md)
- 텍스트 편집 모듈 LLD v0.2-MVP
- UI 모듈 LLD v0.4-MVP
- InputHandlerManager 재설계 방안 (20251015-112624)

---

## 변경 이력

| 버전 | 날짜 | 변경 내용 |
|------|------|-----------|
| 0.1 | 2025-10-14 | MVP Phase 2 초기 설계 작성 (벡터 기반 손글씨, 3가지 펜 타입, 실시간 렌더링) |
| 0.2 | 2025-10-15 | **InputHandlerManager 재설계 반영**:<br/>- TextInputViewProvider 인터페이스 추가<br/>- InputHandlerManager 생성자 변경 (Context/ViewGroup → TextInputViewProvider)<br/>- HandwritingInputHandler 생성자 변경<br/>- 클래스 다이어그램 업데이트<br/>- Android 의존성 추상화 패턴 적용 |

---

## v0.2 주요 변경사항

### Phase 2 아키텍처 개선 반영

본 버전은 **InputHandlerManager의 ViewModel 이동** 설계를 반영하여 작성되었습니다.

**핵심 변경사항:**

1. **TextInputViewProvider 인터페이스 추가**
   - Android 플랫폼 의존성(Context, ViewGroup)을 인터페이스로 추상화
   - EditorActivity가 TextInputViewProvider 구현
   - InputHandlerManager와 TextInputHandler가 인터페이스에 의존

2. **InputHandlerManager 소유권 변경**
   - Before: EditorActivity 소유
   - After: EditorViewModel 소유
   - MVVM 패턴 완벽 준수

3. **HandwritingInputHandler 영향**
   - 생성자 파라미터 변경: Context 제거, 인터페이스 사용
   - 로직 변경 없음 (Pure 손글씨 입력 처리)

**참고:**
- 상세 설계 근거: `Docs/LLD/UI 모듈/docunote-lld-ui-v0.4-MVP.md`
- 재설계 계획: `Worklogs/20251015/20251015-112624-design-architect-InputHandlerManager-재설계방안.md`

---

## 1. 모듈 개요

### 1.1 MVP Phase 2 범위 정의

본 문서는 **MVP Phase 2 (손글씨 기능 추가)** 에 필요한 손글씨 모듈의 설계입니다.

**설계 철학**: "텍스트 레이어 위에 자유롭게 그릴 수 있는 손글씨 레이어를 구현한다"

#### 포함 기능 (MVP Phase 2)

✅ **기본 손글씨 입력**
- 스타일러스/터치 입력 처리
- 벡터 기반 스트로크 생성 (Android Path API)
- 실시간 렌더링 (60fps 목표)

✅ **3가지 펜 타입**
- PEN (일반 펜): 균일한 선 굵기, 불투명
- PRESSURE_PEN (압력 펜): 필압에 따라 굵기 변화
- HIGHLIGHTER (형광펜): 넓은 굵기, 반투명

✅ **필압 감지**
- MotionEvent.pressure 활용
- 최소/최대 굵기 범위 설정
- 매끄러운 두께 변화 보간

✅ **손글씨 저장/불러오기**
- JSON 직렬화/역직렬화 (Phase 2)
- Stroke 데이터 구조 저장
- DrawingElement로 Paragraph에 통합

✅ **좌표 시스템 통합**
- PositionCalculator를 통한 화면 좌표 → 문서 EMU 좌표 변환
- Section-Paragraph 기반 배치
- 줌/스크롤 고려한 렌더링

#### 제외 기능 (Phase 3 이후)

❌ **.docx 형식 저장** (DrawingML 변환)
❌ **스트로크 선택/이동/삭제**
❌ **Undo/Redo** (Phase 2+에서 Command 패턴으로 확장)
❌ **제스처 인식** (지우개, 올가미 선택 등)
❌ **Path 간소화** (Douglas-Peucker 알고리즘)
❌ **손글씨 인식** (텍스트 변환)

### 1.2 책임 범위

**손글씨 모듈의 핵심 책임**:

1. **터치 입력 처리**: 스타일러스/터치 이벤트를 스트로크로 변환
2. **벡터 스트로크 생성**: Android Path API 기반 벡터 경로 구축
3. **필압 처리**: 압력 값에 따른 선 굵기 계산 및 적용
4. **실시간 렌더링**: 입력 중인 스트로크의 즉각적인 화면 표시 (60fps)
5. **스트로크 저장**: Stroke 객체를 JSON 형식으로 직렬화
6. **DrawingElement 통합**: Paragraph 내 DrawingElement로 변환

**손글씨 모듈이 하지 않는 것**:

- ❌ 파일 저장/로드 (Document Management Module 책임)
- ❌ 레이아웃 계산 (Layout Module 책임)
- ❌ 최종 합성 렌더링 (Rendering Module의 LayerManager 책임)
- ❌ 좌표 변환 (PositionCalculator 책임)

### 1.3 다른 모듈과의 관계 (v0.2 업데이트)

```mermaid
flowchart TD
    UI[UI Module<br/>MainEditorView] -->|터치 이벤트| VM[EditorViewModel]
    VM -->|handleTouchEvent| IHM[InputHandlerManager<br/>✅ ViewModel 소유]
    IHM -->|현재 모드별 라우팅| HIH[HandwritingInputHandler]

    UI -->|화면 좌표| PC[PositionCalculator<br/>Layout Module]

    PC -->|문서 EMU 좌표<br/>Section, Paragraph| SE[StrokeEngine]
    HIH -->|스트로크 명령| SE

    SE -->|Stroke 생성| STR[Stroke]
    STR -->|DrawingElement 변환| DE[DrawingElement]
    DE -->|Paragraph 추가| DOC[Document 객체<br/>Document Management]

    DOC -->|레이아웃 무효화| LE[LayoutEngine<br/>Layout Module]

    SE -->|실시간 렌더링| HR[HandwritingRenderer]
    HR -->|Canvas 렌더링| UI

    SE -->|완료된 Stroke| LM[LayerManager<br/>Rendering Module]
    LM -->|레이어 합성| RE[RenderingPipeline]

    style IHM fill:#e1f5ff
    style SE fill:#e1f5ff
    style STR fill:#fff4e1
    style HR fill:#ffe1f5
```

**v0.2 변경사항:**
- ✅ InputHandlerManager가 ViewModel 소유로 이동
- ✅ 터치 이벤트가 ViewModel을 거쳐 InputHandlerManager로 전달
- ✅ HandwritingInputHandler는 변경 없음 (순수 손글씨 로직)

**의존성 방향**: UI → ViewModel → InputHandlerManager → HandwritingInputHandler → StrokeEngine → Document → Layout → Rendering

**핵심 원칙**:
- StrokeEngine은 좌표 변환을 PositionCalculator에 위임
- 모든 스트로크는 EMU 좌표계로 저장
- 텍스트 레이어와 독립적으로 동작
- LayerManager를 통한 최종 합성

---

## 2. 클래스 다이어그램 (v0.2 업데이트)

### 2.1 전체 구조

```mermaid
classDiagram
    class StrokeEngine {
        <<interface>>
        +startStroke(x: Int, y: Int, pressure: Float, targetParagraph: Paragraph)
        +continueStroke(x: Int, y: Int, pressure: Float)
        +endStroke(): Stroke
        +cancelStroke()
        +getCurrentStroke(): Stroke?
        +getPenConfig(): PenConfig
        +setPenConfig(config: PenConfig)
    }

    class StrokeEngineImpl {
        -currentStroke: Stroke?
        -targetParagraph: Paragraph?
        -penConfig: PenConfig
        -isDrawing: Boolean
        +startStroke(x: Int, y: Int, pressure: Float, targetParagraph: Paragraph)
        +continueStroke(x: Int, y: Int, pressure: Float)
        +endStroke(): Stroke
        +cancelStroke()
        +getCurrentStroke(): Stroke?
        +getPenConfig(): PenConfig
        +setPenConfig(config: PenConfig)
        -createStrokePoint(x: Int, y: Int, pressure: Float): StrokePoint
    }

    class Stroke {
        +id: String
        +points: List~StrokePoint~
        +penType: PenType
        +color: Int
        +baseWidth: Float
        +timestamp: Long
        +addPoint(point: StrokePoint)
        +getBounds(): RectEMU
        +toPath(): Path
        +isEmpty(): Boolean
        +validate(): Boolean
        +toDrawingElement(): DrawingElement
    }

    class StrokePoint {
        +x: Int
        +y: Int
        +pressure: Float
        +timestamp: Long
        +getEffectiveWidth(baseWidth: Float, penType: PenType): Float
    }

    class PenType {
        <<enumeration>>
        PEN
        PRESSURE_PEN
        HIGHLIGHTER
        +getDefaultWidth(): Float
        +getAlpha(): Int
        +supportsVariableWidth(): Boolean
    }

    class PenConfig {
        +penType: PenType
        +color: Int
        +baseWidth: Float
        +minWidth: Float
        +maxWidth: Float
        +alpha: Int
        +validate(): Boolean
        +withColor(newColor: Int): PenConfig
        +withPenType(newType: PenType): PenConfig
        +withWidth(newWidth: Float): PenConfig
    }

    class HandwritingInputHandler {
        -strokeEngine: StrokeEngine
        -positionCalculator: PositionCalculator
        -layoutEngine: LayoutEngine
        -isHandwritingMode: Boolean
        +handleTouchEvent(event: MotionEvent): Boolean
        +activate()
        +deactivate()
        -handleTouchDown(event: MotionEvent)
        -handleTouchMove(event: MotionEvent)
        -handleTouchUp(event: MotionEvent)
        -screenToDocumentEMU(screenX: Float, screenY: Float): Pair~Int, Int~
    }

    class HandwritingRenderer {
        -paint: Paint
        -pathCache: MutableMap~String, Path~
        +renderStroke(canvas: Canvas, stroke: Stroke, dpi: Float)
        +renderStrokeInProgress(canvas: Canvas, stroke: Stroke, dpi: Float)
        +clearCache()
        -createPaintForStroke(stroke: Stroke): Paint
        -strokeToPath(stroke: Stroke, dpi: Float): Path
        -applyPressureToPath(path: Path, stroke: Stroke, dpi: Float)
    }

    class DrawingElement {
        +id: String
        +strokes: List~Stroke~
        +bounds: RectEMU
        +addStroke(stroke: Stroke)
        +removeStroke(stroke: Stroke)
        +validate(): Boolean
        +toJson(): String
    }

    class StrokeSerializer {
        +serialize(stroke: Stroke): String
        +deserialize(json: String): Stroke
        +serializeList(strokes: List~Stroke~): String
        +deserializeList(json: String): List~Stroke~
    }

    %% v0.2 추가: InputHandlerManager 관계
    class InputHandlerManager {
        -Map~InputMode,InputHandler~ handlers
        -InputHandler currentHandler
        +setup(positionCalculator: PositionCalculator)
        +switchMode(mode: InputMode)
        +handleTouchEvent(event: MotionEvent): Boolean
    }

    class EditorViewModel {
        -InputHandlerManager inputHandlerManager
        +setInputMode(mode: InputMode)
        +handleTouchEvent(event: MotionEvent): Boolean
    }

    %% Relationships
    StrokeEngine <|.. StrokeEngineImpl
    StrokeEngineImpl --> Stroke
    StrokeEngineImpl --> PenConfig

    Stroke --> StrokePoint
    Stroke --> PenType
    Stroke ..> DrawingElement

    PenConfig --> PenType

    HandwritingInputHandler --> StrokeEngine
    HandwritingInputHandler ..> PositionCalculator
    HandwritingInputHandler ..> LayoutEngine

    HandwritingRenderer ..> Stroke
    HandwritingRenderer ..> Paint

    DrawingElement --> Stroke

    StrokeSerializer ..> Stroke

    %% v0.2: InputHandlerManager 관계
    EditorViewModel --> InputHandlerManager : owns
    InputHandlerManager --> HandwritingInputHandler : manages
```

**v0.2 변경사항:**
- ✅ InputHandlerManager 클래스 추가
- ✅ EditorViewModel과의 소유 관계 표시
- ✅ HandwritingInputHandler는 InputHandlerManager에 의해 관리됨 표시

### 2.2 주요 클래스 관계

**StrokeEngine**:
- 핵심 책임: 스트로크 생성 및 관리 로직의 중심
- 상태: 현재 그리는 중인 Stroke, 펜 설정, 타겟 Paragraph
- 역할: 터치 입력 → Stroke 객체 변환

**Stroke**:
- 핵심 책임: 벡터 기반 손글씨 스트로크의 데이터 표현
- 상태: 포인트 리스트 (EMU 좌표), 펜 타입, 색상, 굵기
- 역할: Path 생성, DrawingElement 변환, JSON 직렬화

**HandwritingInputHandler** (v0.2 변경 없음):
- 핵심 책임: 터치 이벤트 처리 및 좌표 변환
- 역할: MotionEvent → 문서 EMU 좌표 변환 (PositionCalculator 활용)
- 상태: HandwritingInputHandler는 activate/deactivate만 관리, 모드 전환 로직 없음

**HandwritingRenderer**:
- 핵심 책임: 스트로크를 Canvas에 렌더링
- 기능: Path 생성, 필압 적용, Paint 설정, Path 캐싱
- 성능: 60fps 유지를 위한 최적화

**DrawingElement**:
- 핵심 책임: Paragraph 내 손글씨 요소 표현
- 역할: ParagraphElement sealed interface 구현
- 통합: Document 구조에 손글씨 통합

---

## 3. 클래스 상세 설계

### 3.1 StrokeEngine

#### 3.1.1 책임

**핵심 책임**: 손글씨 스트로크의 생성 및 관리

**왜 필요한가?**
- 터치 입력을 벡터 스트로크로 변환
- 필압 정보를 포함한 포인트 관리
- 펜 설정 (타입, 색상, 굵기) 적용
- 완성된 Stroke를 Document에 추가

#### 3.1.2 인터페이스

```kotlin
/**
 * 손글씨 스트로크 엔진 인터페이스 (MVP Phase 2)
 *
 * MVP Phase 2 기능:
 * - 벡터 기반 스트로크 생성
 * - 필압 감지 및 처리
 * - 3가지 펜 타입 (PEN, PRESSURE_PEN, HIGHLIGHTER)
 * - EMU 좌표계 기반 저장
 *
 * Phase 3 추가:
 * - 스트로크 선택/이동/삭제
 * - Path 간소화 (Douglas-Peucker)
 * - Undo/Redo (Command 패턴)
 */
interface StrokeEngine {
    /**
     * 새 스트로크 시작
     *
     * 터치 다운 시 호출됩니다.
     * 좌표는 이미 문서 EMU 좌표로 변환된 상태입니다.
     *
     * @param x 문서 EMU 좌표 X
     * @param y 문서 EMU 좌표 Y
     * @param pressure 필압 값 (0.0 ~ 1.0)
     * @param targetParagraph 스트로크가 속할 Paragraph
     */
    fun startStroke(x: Int, y: Int, pressure: Float, targetParagraph: Paragraph)

    /**
     * 스트로크에 포인트 추가
     *
     * 터치 무브 시 호출됩니다.
     * 좌표는 이미 문서 EMU 좌표로 변환된 상태입니다.
     *
     * @param x 문서 EMU 좌표 X
     * @param y 문서 EMU 좌표 Y
     * @param pressure 필압 값 (0.0 ~ 1.0)
     */
    fun continueStroke(x: Int, y: Int, pressure: Float)

    /**
     * 스트로크 완료
     *
     * 터치 업 시 호출됩니다.
     * 완성된 Stroke를 반환하고, Document에 추가합니다.
     *
     * @return 완성된 Stroke 객체
     */
    fun endStroke(): Stroke

    /**
     * 스트로크 취소
     *
     * 터치 캔슬 시 호출됩니다.
     * 현재 그리는 중인 스트로크를 파기합니다.
     */
    fun cancelStroke()

    /**
     * 현재 그리는 중인 스트로크 조회
     *
     * 실시간 렌더링을 위해 사용됩니다.
     *
     * @return 현재 Stroke 또는 null
     */
    fun getCurrentStroke(): Stroke?

    /**
     * 현재 펜 설정 조회
     *
     * @return 현재 PenConfig
     */
    fun getPenConfig(): PenConfig

    /**
     * 펜 설정 변경
     *
     * @param config 새 PenConfig
     */
    fun setPenConfig(config: PenConfig)
}
```

#### 3.1.3 구현 클래스

```kotlin
/**
 * StrokeEngine 기본 구현
 */
class StrokeEngineImpl(
    private val document: Document
) : StrokeEngine {

    private var currentStroke: Stroke? = null
    private var targetParagraph: Paragraph? = null
    private var penConfig: PenConfig = PenConfig.default()
    private var isDrawing: Boolean = false

    override fun startStroke(x: Int, y: Int, pressure: Float, targetParagraph: Paragraph) {
        require(!isDrawing) { "Cannot start new stroke while drawing" }
        require(document.sections.any { it.paragraphs.contains(targetParagraph) }) {
            "Target paragraph not found in document"
        }

        this.targetParagraph = targetParagraph
        this.isDrawing = true

        currentStroke = Stroke(
            id = UUID.randomUUID().toString(),
            points = mutableListOf(),
            penType = penConfig.penType,
            color = penConfig.color,
            baseWidth = penConfig.baseWidth
        ).apply {
            addPoint(createStrokePoint(x, y, pressure))
        }
    }

    override fun continueStroke(x: Int, y: Int, pressure: Float) {
        require(isDrawing) { "No stroke in progress" }
        currentStroke?.addPoint(createStrokePoint(x, y, pressure))
    }

    override fun endStroke(): Stroke {
        require(isDrawing) { "No stroke in progress" }
        require(currentStroke != null) { "Current stroke is null" }

        val finishedStroke = currentStroke!!

        // DrawingElement 생성 및 Paragraph에 추가
        val drawingElement = finishedStroke.toDrawingElement()
        targetParagraph?.addElement(drawingElement)

        // 상태 초기화
        currentStroke = null
        targetParagraph = null
        isDrawing = false

        return finishedStroke
    }

    override fun cancelStroke() {
        currentStroke = null
        targetParagraph = null
        isDrawing = false
    }

    override fun getCurrentStroke(): Stroke? = currentStroke

    override fun getPenConfig(): PenConfig = penConfig

    override fun setPenConfig(config: PenConfig) {
        require(config.validate()) { "Invalid pen config" }
        penConfig = config
    }

    private fun createStrokePoint(x: Int, y: Int, pressure: Float): StrokePoint {
        return StrokePoint(
            x = x,
            y = y,
            pressure = pressure.coerceIn(0.0f, 1.0f),
            timestamp = System.currentTimeMillis()
        )
    }
}
```

### 3.2 Stroke

#### 3.2.1 책임

**핵심 책임**: 벡터 기반 손글씨 스트로크의 데이터 표현

**왜 필요한가?**
- 포인트 시퀀스를 벡터 경로로 관리
- 필압 정보를 각 포인트에 저장
- Android Path API로 변환 가능
- JSON 직렬화/역직렬화 지원

#### 3.2.2 데이터 클래스

```kotlin
/**
 * 벡터 기반 손글씨 스트로크
 *
 * EMU 좌표계로 저장되며, 필압 정보를 포함합니다.
 * Android Path API로 변환하여 렌더링됩니다.
 */
@Serializable
data class Stroke(
    val id: String = UUID.randomUUID().toString(),
    private val _points: MutableList<StrokePoint> = mutableListOf(),
    val penType: PenType = PenType.PEN,
    val color: Int = 0xFF000000.toInt(),  // ARGB
    val baseWidth: Float = 2.0f,  // Points 단위
    val timestamp: Long = System.currentTimeMillis()
) {
    val points: List<StrokePoint> get() = _points.toList()

    /**
     * 포인트 추가
     *
     * 터치 무브 이벤트 시 호출됩니다.
     *
     * @param point 추가할 StrokePoint
     */
    fun addPoint(point: StrokePoint) {
        _points.add(point)
    }

    /**
     * 스트로크의 바운딩 박스 계산
     *
     * @return EMU 좌표계 바운딩 박스
     */
    fun getBounds(): RectEMU {
        if (_points.isEmpty()) {
            return RectEMU(0, 0, 0, 0)
        }

        var minX = Int.MAX_VALUE
        var minY = Int.MAX_VALUE
        var maxX = Int.MIN_VALUE
        var maxY = Int.MIN_VALUE

        for (point in _points) {
            if (point.x < minX) minX = point.x
            if (point.y < minY) minY = point.y
            if (point.x > maxX) maxX = point.x
            if (point.y > maxY) maxY = point.y
        }

        // 선 굵기를 고려한 여백 추가
        val widthMarginEMU = CoordinateSystem.pointToEMU(baseWidth)
        minX -= widthMarginEMU
        minY -= widthMarginEMU
        maxX += widthMarginEMU
        maxY += widthMarginEMU

        return RectEMU(minX, minY, maxX - minX, maxY - minY)
    }

    /**
     * Android Path로 변환
     *
     * 렌더링을 위해 사용됩니다.
     * DPI를 고려하여 EMU → Pixel 변환합니다.
     *
     * @param dpi 화면 DPI
     * @return Android Path 객체
     */
    fun toPath(dpi: Float): Path {
        val path = Path()
        if (_points.isEmpty()) return path

        // 첫 포인트로 이동
        val firstPoint = _points.first()
        val firstX = CoordinateSystem.emuToPixel(firstPoint.x, dpi)
        val firstY = CoordinateSystem.emuToPixel(firstPoint.y, dpi)
        path.moveTo(firstX, firstY)

        // 나머지 포인트들을 직선으로 연결
        for (i in 1 until _points.size) {
            val point = _points[i]
            val x = CoordinateSystem.emuToPixel(point.x, dpi)
            val y = CoordinateSystem.emuToPixel(point.y, dpi)
            path.lineTo(x, y)
        }

        return path
    }

    /**
     * 빈 스트로크 여부
     */
    fun isEmpty(): Boolean = _points.isEmpty()

    /**
     * 스트로크 유효성 검증
     */
    fun validate(): Boolean {
        return _points.size >= 2 && baseWidth > 0
    }

    /**
     * DrawingElement로 변환
     *
     * Document 구조에 통합하기 위해 사용됩니다.
     *
     * @return DrawingElement 객체
     */
    fun toDrawingElement(): DrawingElement {
        return DrawingElement(
            id = UUID.randomUUID().toString(),
            strokes = listOf(this),
            bounds = getBounds()
        )
    }
}
```

### 3.3 StrokePoint

#### 3.3.1 데이터 클래스

```kotlin
/**
 * 스트로크 포인트 (필압 정보 포함)
 *
 * 각 터치 이벤트에서 하나의 StrokePoint가 생성됩니다.
 */
@Serializable
data class StrokePoint(
    val x: Int,  // EMU 좌표
    val y: Int,  // EMU 좌표
    val pressure: Float,  // 0.0 ~ 1.0
    val timestamp: Long = System.currentTimeMillis()
) {
    /**
     * 필압을 고려한 실제 선 굵기 계산
     *
     * @param baseWidth 기본 선 굵기 (Points)
     * @param penType 펜 타입
     * @return 실제 선 굵기 (Points)
     */
    fun getEffectiveWidth(baseWidth: Float, penType: PenType): Float {
        return when (penType) {
            PenType.PEN -> baseWidth  // 일정한 굵기
            PenType.PRESSURE_PEN -> {
                // 필압에 비례한 굵기 (0.5배 ~ 1.5배)
                val minFactor = 0.5f
                val maxFactor = 1.5f
                val factor = minFactor + (maxFactor - minFactor) * pressure
                baseWidth * factor
            }
            PenType.HIGHLIGHTER -> baseWidth  // 형광펜은 일정한 굵기
        }
    }
}
```

### 3.4 PenType

#### 3.4.1 열거형

```kotlin
/**
 * 펜 타입 열거형
 */
@Serializable
enum class PenType {
    /**
     * 일반 펜: 균일한 선 굵기, 불투명
     */
    PEN,

    /**
     * 압력 펜: 필압에 따라 굵기 변화, 불투명
     */
    PRESSURE_PEN,

    /**
     * 형광펜: 넓은 굵기, 반투명
     */
    HIGHLIGHTER;

    /**
     * 기본 선 굵기 (Points)
     */
    fun getDefaultWidth(): Float {
        return when (this) {
            PEN -> 2.0f
            PRESSURE_PEN -> 2.0f
            HIGHLIGHTER -> 10.0f
        }
    }

    /**
     * 기본 투명도 (0 ~ 255)
     */
    fun getAlpha(): Int {
        return when (this) {
            PEN -> 255  // 불투명
            PRESSURE_PEN -> 255  // 불투명
            HIGHLIGHTER -> 128  // 반투명 (50%)
        }
    }

    /**
     * 가변 굵기 지원 여부
     */
    fun supportsVariableWidth(): Boolean {
        return this == PRESSURE_PEN
    }
}
```

### 3.5 PenConfig

#### 3.5.1 데이터 클래스

```kotlin
/**
 * 펜 설정
 */
data class PenConfig(
    val penType: PenType = PenType.PEN,
    val color: Int = 0xFF000000.toInt(),  // ARGB
    val baseWidth: Float = 2.0f,  // Points 단위
    val minWidth: Float = 1.0f,  // PRESSURE_PEN 최소 굵기
    val maxWidth: Float = 4.0f,  // PRESSURE_PEN 최대 굵기
    val alpha: Int = 255  // 0 ~ 255
) {
    /**
     * 설정 유효성 검증
     */
    fun validate(): Boolean {
        return baseWidth > 0 && minWidth > 0 && maxWidth > minWidth && alpha in 0..255
    }

    /**
     * 색상 변경
     */
    fun withColor(newColor: Int): PenConfig {
        return copy(color = newColor)
    }

    /**
     * 펜 타입 변경
     */
    fun withPenType(newType: PenType): PenConfig {
        return copy(
            penType = newType,
            baseWidth = newType.getDefaultWidth(),
            alpha = newType.getAlpha()
        )
    }

    /**
     * 굵기 변경
     */
    fun withWidth(newWidth: Float): PenConfig {
        return copy(baseWidth = newWidth)
    }

    companion object {
        /**
         * 기본 펜 설정
         */
        fun default(): PenConfig {
            return PenConfig(
                penType = PenType.PEN,
                color = 0xFF000000.toInt(),
                baseWidth = 2.0f,
                minWidth = 1.0f,
                maxWidth = 4.0f,
                alpha = 255
            )
        }

        /**
         * 형광펜 설정 프리셋
         */
        fun highlighter(color: Int): PenConfig {
            return PenConfig(
                penType = PenType.HIGHLIGHTER,
                color = color,
                baseWidth = 10.0f,
                minWidth = 10.0f,
                maxWidth = 10.0f,
                alpha = 128
            )
        }

        /**
         * 압력 펜 설정 프리셋
         */
        fun pressurePen(color: Int): PenConfig {
            return PenConfig(
                penType = PenType.PRESSURE_PEN,
                color = color,
                baseWidth = 2.0f,
                minWidth = 1.0f,
                maxWidth = 4.0f,
                alpha = 255
            )
        }
    }
}
```

### 3.6 HandwritingInputHandler (v0.2 변경 없음)

#### 3.6.1 책임

**핵심 책임**: 손글씨 모드에서 터치 이벤트 처리

**v0.2 영향:**
- ✅ 생성자 변경 없음 (HandwritingInputHandler는 Context/ViewGroup 미사용)
- ✅ 로직 변경 없음
- ✅ InputHandlerManager에 의해 activate/deactivate 관리

**주의사항:**
- HandwritingInputHandler는 TextInputHandler와 달리 Android 플랫폼 의존성이 없음
- 순수하게 터치 이벤트 → StrokeEngine 호출만 수행
- PositionCalculator와 LayoutEngine 의존성만 존재

#### 3.6.2 클래스 구현

```kotlin
/**
 * 손글씨 입력 처리기
 *
 * v0.2 변경사항:
 * - 생성자 변경 없음 (Android 의존성 없음)
 * - InputHandlerManager에 의해 관리됨
 *
 * 터치 이벤트를 StrokeEngine으로 전달하고,
 * PositionCalculator를 통해 좌표 변환을 수행합니다.
 */
class HandwritingInputHandler(
    private val viewModel: EditorViewModel,
    private val strokeEngine: StrokeEngine,
    private val positionCalculator: PositionCalculator
) : InputHandler {

    override val mode = InputMode.Handwriting

    override fun onTouchEvent(event: MotionEvent): Boolean {
        return when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                handleTouchDown(event)
                true
            }
            MotionEvent.ACTION_MOVE -> {
                handleTouchMove(event)
                true
            }
            MotionEvent.ACTION_UP -> {
                handleTouchUp(event)
                true
            }
            MotionEvent.ACTION_CANCEL -> {
                strokeEngine.cancelStroke()
                true
            }
            else -> false
        }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        // 손글씨 모드에서는 키 이벤트 처리 안 함
        return false
    }

    override fun activate() {
        // 손글씨 모드 활성화 시 특별한 초기화 불필요
        Log.d(TAG, "Handwriting mode activated")
    }

    override fun deactivate() {
        // 진행 중인 스트로크 취소
        strokeEngine.cancelStroke()
        Log.d(TAG, "Handwriting mode deactivated")
    }

    /**
     * 터치 다운 처리
     */
    private fun handleTouchDown(event: MotionEvent) {
        val screenX = event.x
        val screenY = event.y
        val pressure = event.pressure

        // 화면 좌표 → 문서 EMU 좌표 변환
        val (docX, docY, paragraph) = screenToDocumentEMU(screenX, screenY)

        // 스트로크 시작
        strokeEngine.startStroke(docX, docY, pressure, paragraph)
    }

    /**
     * 터치 무브 처리
     */
    private fun handleTouchMove(event: MotionEvent) {
        val screenX = event.x
        val screenY = event.y
        val pressure = event.pressure

        // 화면 좌표 → 문서 EMU 좌표 변환
        val (docX, docY) = screenToDocumentEMU(screenX, screenY)

        // 스트로크 포인트 추가
        strokeEngine.continueStroke(docX, docY, pressure)

        // 실시간 렌더링 트리거
        viewModel.incrementRenderVersion()
    }

    /**
     * 터치 업 처리
     */
    private fun handleTouchUp(event: MotionEvent) {
        val screenX = event.x
        val screenY = event.y
        val pressure = event.pressure

        // 화면 좌표 → 문서 EMU 좌표 변환
        val (docX, docY) = screenToDocumentEMU(screenX, screenY)

        // 마지막 포인트 추가 및 스트로크 완료
        strokeEngine.continueStroke(docX, docY, pressure)
        val finishedStroke = strokeEngine.endStroke()

        // 레이아웃 무효화 및 렌더링
        viewModel.invalidateLayout()
        viewModel.incrementRenderVersion()

        Log.d(TAG, "Stroke completed: ${finishedStroke.points.size} points")
    }

    /**
     * 화면 좌표 → 문서 EMU 좌표 변환
     *
     * @param screenX 화면 픽셀 X
     * @param screenY 화면 픽셀 Y
     * @return Triple(EMU X, EMU Y, Paragraph)
     */
    private fun screenToDocumentEMU(screenX: Float, screenY: Float): Triple<Int, Int, Paragraph> {
        val documentCoordinate = positionCalculator.screenToDocumentEMU(screenX, screenY)
        val paragraph = documentCoordinate.paragraph

        return Triple(documentCoordinate.x, documentCoordinate.y, paragraph)
    }

    companion object {
        private const val TAG = "HandwritingInputHandler"
    }
}
```

**v0.2 설계 노트:**
- HandwritingInputHandler는 TextInputHandler와 달리 생성자 변경 불필요
- 이유: Context, ViewGroup 의존성이 없음
- 순수하게 터치 이벤트를 StrokeEngine으로 라우팅하는 역할만 수행
- InputHandlerManager의 재설계 영향을 받지 않음

### 3.7 HandwritingRenderer

#### 3.7.1 클래스 구현

```kotlin
/**
 * 손글씨 렌더러
 *
 * Stroke를 Canvas에 렌더링합니다.
 * Path 캐싱을 통해 성능을 최적화합니다.
 */
class HandwritingRenderer(
    private val dpi: Float
) {
    private val paint: Paint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    // Path 캐시 (Stroke ID → Path)
    private val pathCache = object : LinkedHashMap<String, Path>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, Path>): Boolean {
            return size > MAX_CACHE_SIZE
        }
    }

    /**
     * 완성된 스트로크 렌더링
     *
     * @param canvas Canvas 객체
     * @param stroke Stroke 객체
     */
    fun renderStroke(canvas: Canvas, stroke: Stroke) {
        if (stroke.isEmpty()) return

        // Paint 설정
        configurePaint(stroke)

        // Path 가져오기 (캐시 활용)
        val path = getOrCreatePath(stroke)

        // 렌더링
        canvas.drawPath(path, paint)
    }

    /**
     * 그리는 중인 스트로크 렌더링 (실시간)
     *
     * 캐시를 사용하지 않고 즉시 렌더링합니다.
     *
     * @param canvas Canvas 객체
     * @param stroke Stroke 객체
     */
    fun renderStrokeInProgress(canvas: Canvas, stroke: Stroke) {
        if (stroke.isEmpty()) return

        // Paint 설정
        configurePaint(stroke)

        // Path 생성 (캐시 없음)
        val path = strokeToPath(stroke)

        // 렌더링
        canvas.drawPath(path, paint)
    }

    /**
     * 캐시 초기화
     */
    fun clearCache() {
        pathCache.clear()
    }

    /**
     * Paint 설정
     */
    private fun configurePaint(stroke: Stroke) {
        paint.color = stroke.color
        paint.alpha = stroke.penType.getAlpha()

        // 기본 선 굵기 (Points → Pixels)
        val widthPixels = stroke.baseWidth * (dpi / CoordinateSystem.POINTS_PER_INCH)
        paint.strokeWidth = widthPixels
    }

    /**
     * Path 가져오기 (캐시 활용)
     */
    private fun getOrCreatePath(stroke: Stroke): Path {
        return pathCache.getOrPut(stroke.id) {
            strokeToPath(stroke)
        }
    }

    /**
     * Stroke → Path 변환
     */
    private fun strokeToPath(stroke: Stroke): Path {
        val path = Path()
        val points = stroke.points

        if (points.isEmpty()) return path

        // 첫 포인트로 이동
        val firstPoint = points.first()
        val firstX = CoordinateSystem.emuToPixel(firstPoint.x, dpi)
        val firstY = CoordinateSystem.emuToPixel(firstPoint.y, dpi)
        path.moveTo(firstX, firstY)

        // 나머지 포인트들을 직선으로 연결
        for (i in 1 until points.size) {
            val point = points[i]
            val x = CoordinateSystem.emuToPixel(point.x, dpi)
            val y = CoordinateSystem.emuToPixel(point.y, dpi)
            path.lineTo(x, y)
        }

        return path
    }

    companion object {
        private const val MAX_CACHE_SIZE = 100
    }
}
```

### 3.8 DrawingElement

#### 3.8.1 데이터 클래스

```kotlin
/**
 * Paragraph 내 손글씨 요소
 *
 * ParagraphElement sealed interface를 구현합니다.
 */
@Serializable
data class DrawingElement(
    override val id: String = UUID.randomUUID().toString(),
    private val _strokes: MutableList<Stroke> = mutableListOf(),
    var bounds: RectEMU = RectEMU(0, 0, 0, 0)
) : ParagraphElement {

    val strokes: List<Stroke> get() = _strokes.toList()

    /**
     * 스트로크 추가
     *
     * @param stroke 추가할 Stroke
     */
    fun addStroke(stroke: Stroke) {
        _strokes.add(stroke)
        updateBounds()
    }

    /**
     * 스트로크 제거
     *
     * @param stroke 제거할 Stroke
     * @return true: 제거됨, false: 찾을 수 없음
     */
    fun removeStroke(stroke: Stroke): Boolean {
        val removed = _strokes.remove(stroke)
        if (removed) {
            updateBounds()
        }
        return removed
    }

    /**
     * 바운딩 박스 업데이트
     */
    private fun updateBounds() {
        if (_strokes.isEmpty()) {
            bounds = RectEMU(0, 0, 0, 0)
            return
        }

        var minX = Int.MAX_VALUE
        var minY = Int.MAX_VALUE
        var maxX = Int.MIN_VALUE
        var maxY = Int.MIN_VALUE

        for (stroke in _strokes) {
            val strokeBounds = stroke.getBounds()
            if (strokeBounds.x < minX) minX = strokeBounds.x
            if (strokeBounds.y < minY) minY = strokeBounds.y
            if (strokeBounds.x + strokeBounds.width > maxX) {
                maxX = strokeBounds.x + strokeBounds.width
            }
            if (strokeBounds.y + strokeBounds.height > maxY) {
                maxY = strokeBounds.y + strokeBounds.height
            }
        }

        bounds = RectEMU(minX, minY, maxX - minX, maxY - minY)
    }

    /**
     * 유효성 검증
     */
    override fun validate(): Boolean {
        return _strokes.isNotEmpty() && _strokes.all { it.validate() }
    }

    /**
     * JSON 직렬화
     */
    fun toJson(): String {
        return Json.encodeToString(this)
    }

    companion object {
        /**
         * JSON 역직렬화
         */
        fun fromJson(json: String): DrawingElement {
            return Json.decodeFromString(json)
        }
    }
}
```

### 3.9 StrokeSerializer

#### 3.9.1 유틸리티 클래스

```kotlin
/**
 * Stroke 직렬화 유틸리티
 *
 * Kotlinx Serialization을 사용합니다.
 */
object StrokeSerializer {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    /**
     * Stroke 직렬화
     *
     * @param stroke Stroke 객체
     * @return JSON 문자열
     */
    fun serialize(stroke: Stroke): String {
        return json.encodeToString(stroke)
    }

    /**
     * Stroke 역직렬화
     *
     * @param json JSON 문자열
     * @return Stroke 객체
     */
    fun deserialize(json: String): Stroke {
        return json.decodeFromString(json)
    }

    /**
     * Stroke 리스트 직렬화
     *
     * @param strokes Stroke 리스트
     * @return JSON 문자열
     */
    fun serializeList(strokes: List<Stroke>): String {
        return json.encodeToString(strokes)
    }

    /**
     * Stroke 리스트 역직렬화
     *
     * @param json JSON 문자열
     * @return Stroke 리스트
     */
    fun deserializeList(json: String): List<Stroke> {
        return json.decodeFromString(json)
    }
}
```

---

## 4. 유스케이스 (v0.2 업데이트)

### 4.1 스트로크 그리기

**목적**: 사용자가 화면에 손글씨를 그립니다.

**플로우**:

```mermaid
sequenceDiagram
    participant User as 사용자
    participant UI as MainEditorView
    participant VM as EditorViewModel
    participant IHM as InputHandlerManager
    participant HIH as HandwritingInputHandler
    participant PC as PositionCalculator
    participant SE as StrokeEngine
    participant DOC as Document
    participant LE as LayoutEngine

    User->>UI: 화면 터치 (ACTION_DOWN)
    UI->>UI: onTouchEvent(event)
    UI->>VM: handleTouchEvent(event)
    Note over UI,VM: ✅ v0.2: ViewModel으로 전달
    VM->>IHM: handleTouchEvent(event)
    IHM->>HIH: onTouchEvent(event)
    HIH->>PC: screenToDocumentEMU(x, y)
    PC-->>HIH: (EMU x, EMU y, Paragraph)
    HIH->>SE: startStroke(x, y, pressure, paragraph)
    SE-->>SE: currentStroke 생성

    User->>UI: 손가락/펜 이동 (ACTION_MOVE)
    UI->>VM: handleTouchEvent(event)
    VM->>IHM: handleTouchEvent(event)
    IHM->>HIH: onTouchEvent(event)
    HIH->>PC: screenToDocumentEMU(x, y)
    PC-->>HIH: (EMU x, EMU y)
    HIH->>SE: continueStroke(x, y, pressure)
    SE-->>SE: 포인트 추가
    HIH->>VM: incrementRenderVersion()
    VM-->>UI: viewState 변경
    UI->>UI: invalidate()

    User->>UI: 터치 종료 (ACTION_UP)
    UI->>VM: handleTouchEvent(event)
    VM->>IHM: handleTouchEvent(event)
    IHM->>HIH: onTouchEvent(event)
    HIH->>SE: endStroke()
    SE->>DOC: paragraph.addElement(drawingElement)
    SE-->>HIH: Stroke
    HIH->>VM: invalidateLayout()
    HIH->>VM: incrementRenderVersion()
    VM->>LE: calculateLayout(document)
```

**v0.2 변경사항:**
- ✅ MainEditorView → EditorViewModel → InputHandlerManager → HandwritingInputHandler 경로
- ✅ ViewModel이 터치 이벤트의 진입점
- ✅ HandwritingInputHandler 로직 변경 없음

**사전 조건**:
- 손글씨 모드가 활성화되어 있음 (`InputMode.Handwriting`)
- Document가 초기화되어 있음
- 최소 1개의 Section과 Paragraph가 존재함

**사후 조건**:
- 새 DrawingElement가 Paragraph에 추가됨
- 레이아웃이 무효화되어 재계산됨
- 화면에 스트로크가 렌더링됨

### 4.2 스트로크 저장

**목적**: 완성된 스트로크를 JSON 형식으로 저장합니다.

**플로우**:

```mermaid
sequenceDiagram
    participant User as 사용자
    participant DOC as Document
    participant Serializer as DocumentSerializer
    participant SS as StrokeSerializer
    participant FS as FileSystem

    User->>DOC: 저장 요청
    DOC->>Serializer: serialize(document)
    Serializer->>SS: serialize(stroke)
    SS-->>Serializer: JSON 문자열
    Serializer-->>DOC: JSON 문서
    DOC->>FS: writeFile(json)
    FS-->>User: 저장 완료
```

**JSON 형식 예시**:

```json
{
  "id": "drawing-element-uuid",
  "strokes": [
    {
      "id": "stroke-uuid",
      "points": [
        {"x": 1000000, "y": 2000000, "pressure": 0.8, "timestamp": 1234567890},
        {"x": 1010000, "y": 2010000, "pressure": 0.9, "timestamp": 1234567891}
      ],
      "penType": "PRESSURE_PEN",
      "color": -16777216,
      "baseWidth": 2.0,
      "timestamp": 1234567890
    }
  ],
  "bounds": {
    "x": 990000,
    "y": 1990000,
    "width": 30000,
    "height": 30000
  }
}
```

### 4.3 스트로크 불러오기

**목적**: 저장된 스트로크를 불러와 Document에 복원합니다.

**플로우**:

```mermaid
sequenceDiagram
    participant User as 사용자
    participant FS as FileSystem
    participant Serializer as DocumentSerializer
    participant SS as StrokeSerializer
    participant DOC as Document

    User->>FS: 불러오기 요청
    FS->>Serializer: deserialize(json)
    Serializer->>SS: deserialize(strokeJson)
    SS-->>Serializer: Stroke 객체
    Serializer-->>DOC: Document 객체 (DrawingElement 포함)
    DOC-->>User: 불러오기 완료
```

### 4.4 펜 타입 전환

**목적**: 사용자가 펜 타입을 변경합니다.

**플로우**:

```mermaid
sequenceDiagram
    participant User as 사용자
    participant UI as ToolbarManager
    participant VM as EditorViewModel
    participant SE as StrokeEngine

    User->>UI: 펜 타입 선택 (예: HIGHLIGHTER)
    UI->>VM: setPenType(HIGHLIGHTER)
    VM->>SE: setPenConfig(PenConfig.highlighter(color))
    SE-->>SE: penConfig 업데이트
    SE-->>VM: 설정 완료
    VM-->>UI: UI 업데이트
```

---

## 5. 렌더링 전략

### 5.1 실시간 렌더링

**목표**: 60fps 이상 유지, 레이턴시 <16ms

**전략**:

1. **부분 렌더링**: 현재 그리는 중인 스트로크만 렌더링
2. **Path 캐싱**: 완성된 스트로크는 Path 캐시 활용
3. **Dirty Region Tracking**: 변경된 영역만 다시 그리기
4. **하드웨어 가속**: Canvas.isHardwareAccelerated() 활용

**구현**:

```kotlin
// MainEditorView.onDraw()
override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)

    // 1. Document 렌더링 (텍스트 + 완성된 손글씨)
    pipeline.renderDocument(canvas, document) { paragraph ->
        viewModel.getParagraphBounds(paragraph)
    }

    // 2. 그리는 중인 스트로크 렌더링 (실시간)
    viewModel.strokeEngine.getCurrentStroke()?.let { stroke ->
        handwritingRenderer.renderStrokeInProgress(canvas, stroke)
    }

    // 3. 커서 렌더링 (텍스트 모드일 때만)
    if (viewModel.viewState.value.inputMode == InputMode.TextInput) {
        renderCursor(canvas)
    }
}
```

### 5.2 레이어 합성

**목표**: 텍스트 레이어 위에 손글씨 레이어 합성

**레이어 순서**:

1. **배경 레이어**: 페이지 배경 (흰색)
2. **텍스트 레이어**: Document의 Run 렌더링
3. **손글씨 레이어**: DrawingElement의 Stroke 렌더링
4. **커서 레이어**: 커서 및 IME Composing 텍스트

**합성 방법**:

```kotlin
// RenderingPipeline.renderDocument()
fun renderDocument(
    canvas: Canvas,
    document: Document,
    getParagraphBounds: (Paragraph) -> RectEMU
) {
    for (section in document.sections) {
        for (paragraph in section.paragraphs) {
            val bounds = getParagraphBounds(paragraph)

            // 1. 텍스트 렌더링 (Run)
            for (element in paragraph.elements) {
                when (element) {
                    is Run -> textRenderer.renderRun(canvas, element, x, y)
                    is DrawingElement -> {
                        // 2. 손글씨 렌더링 (DrawingElement)
                        for (stroke in element.strokes) {
                            handwritingRenderer.renderStroke(canvas, stroke)
                        }
                    }
                    // Phase 3: MathElement, ImageElement
                }
            }
        }
    }
}
```

### 5.3 성능 최적화

**최적화 기법**:

| 기법 | 설명 | 효과 |
|------|------|------|
| **Path 캐싱** | 완성된 Stroke의 Path를 캐시 | 중복 계산 제거 |
| **Dirty Region** | 변경된 영역만 렌더링 | 불필요한 렌더링 감소 |
| **Hardware Acceleration** | GPU 활용 | 렌더링 속도 향상 |
| **Viewport Culling** | 화면 밖 스트로크 제외 | 렌더링 부하 감소 |
| **Point Reduction** | Douglas-Peucker (Phase 3) | 메모리 및 렌더링 최적화 |

**성능 목표 (Phase 2)**:

- **FPS**: 60fps 이상
- **레이턴시**: 16ms 이하
- **메모리**: 스트로크당 <1KB
- **Path 생성**: 100ms 이하

---

## 6. 좌표 시스템

### 6.1 화면 좌표 → 문서 좌표 변환

**변환 플로우**:

```
화면 좌표 (Pixels)
    ↓ (PositionCalculator.screenToDocumentEMU)
문서 EMU 좌표
    ↓ (Section, Paragraph 매핑)
Paragraph 내 EMU 좌표
    ↓ (Stroke 저장)
StrokePoint (EMU)
```

**구현 예시**:

```kotlin
// HandwritingInputHandler.screenToDocumentEMU()
private fun screenToDocumentEMU(screenX: Float, screenY: Float): Triple<Int, Int, Paragraph> {
    // 1. 화면 좌표 → 문서 EMU 좌표
    val documentCoordinate = positionCalculator.screenToDocumentEMU(screenX, screenY)

    // 2. Section, Paragraph 정보 포함
    val paragraph = documentCoordinate.paragraph
    val emuX = documentCoordinate.x
    val emuY = documentCoordinate.y

    return Triple(emuX, emuY, paragraph)
}
```

### 6.2 스트로크 배치

**배치 원칙**:

1. **Paragraph 단위 배치**: DrawingElement는 항상 특정 Paragraph에 속함
2. **절대 좌표 저장**: EMU 좌표로 저장하여 줌/스크롤 독립성 보장
3. **Bounds 계산**: 스트로크의 바운딩 박스를 EMU로 계산
4. **Section 경계 고려**: 스트로크가 Section 경계를 넘지 않도록 제한 (Phase 3)

**좌표 단위**:

- **저장**: EMU (English Metric Unit)
- **렌더링**: Pixels (DPI 고려 변환)
- **입력**: Pixels (MotionEvent)

**변환 함수**:

```kotlin
// CoordinateSystem.kt
object CoordinateSystem {
    const val EMU_PER_INCH = 914400
    const val POINTS_PER_INCH = 72f

    fun pixelToEMU(pixel: Float, dpi: Float): Int {
        return (pixel * EMU_PER_INCH / dpi).toInt()
    }

    fun emuToPixel(emu: Int, dpi: Float): Float {
        return emu * dpi / EMU_PER_INCH
    }
}
```

---

## 7. 직렬화 형식

### 7.1 JSON 형식 (Phase 2)

**Stroke JSON 구조**:

```json
{
  "id": "550e8400-e29b-41d4-a716-446655440000",
  "points": [
    {
      "x": 1000000,
      "y": 2000000,
      "pressure": 0.8,
      "timestamp": 1634567890123
    },
    {
      "x": 1010000,
      "y": 2010000,
      "pressure": 0.9,
      "timestamp": 1634567890145
    }
  ],
  "penType": "PRESSURE_PEN",
  "color": -16777216,
  "baseWidth": 2.0,
  "timestamp": 1634567890123
}
```

**DrawingElement JSON 구조**:

```json
{
  "id": "660e8400-e29b-41d4-a716-446655440000",
  "strokes": [
    { /* Stroke 객체 */ }
  ],
  "bounds": {
    "x": 990000,
    "y": 1990000,
    "width": 50000,
    "height": 50000
  }
}
```

### 7.2 .docx 형식 (Phase 3)

**VmlDrawing 또는 DrawingML 변환**:

Phase 3에서 .docx 저장 지원 시:

1. **DrawingML (Office Open XML)**:
   - `<w:drawing>` 요소로 변환
   - `<a:path>` 요소로 벡터 경로 표현
   - `<a:ln>` 요소로 선 스타일 표현

2. **변환 예시**:

```xml
<w:drawing>
  <wp:inline>
    <a:graphic>
      <a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">
        <pic:pic>
          <pic:spPr>
            <a:xfrm>
              <a:off x="1000000" y="2000000"/>
              <a:ext cx="50000" cy="50000"/>
            </a:xfrm>
            <a:custGeom>
              <a:pathLst>
                <a:path w="50000" h="50000">
                  <a:moveTo>
                    <a:pt x="0" y="0"/>
                  </a:moveTo>
                  <a:lnTo>
                    <a:pt x="10000" y="10000"/>
                  </a:lnTo>
                </a:path>
              </a:pathLst>
            </a:custGeom>
          </pic:spPr>
        </pic:pic>
      </a:graphicData>
    </a:graphic>
  </wp:inline>
</w:drawing>
```

---

## 8. 펜 타입별 특성

### 8.1 PEN (일반 펜)

**특성**:
- 균일한 선 굵기 (필압 무시)
- 불투명 (alpha: 255)
- 기본 색상: 검정 (0xFF000000)
- 기본 굵기: 2.0pt

**렌더링**:
- `Paint.strokeWidth` 고정
- `Paint.color` 불투명 설정

**사용 시나리오**:
- 정확한 선 그리기
- 도형 그리기
- 서명

### 8.2 PRESSURE_PEN (압력 펜)

**특성**:
- 필압에 비례한 선 굵기
- 최소 굵기 ~ 최대 굵기 범위 (1.0pt ~ 4.0pt)
- 불투명 (alpha: 255)
- 매끄러운 두께 변화 보간

**렌더링**:
- 각 포인트의 `pressure` 값에 따라 굵기 계산
- Phase 2: 단순 평균 굵기 적용
- Phase 3: 포인트별 가변 굵기 Path 생성

**굵기 계산**:

```kotlin
// StrokePoint.getEffectiveWidth()
fun getEffectiveWidth(baseWidth: Float, penType: PenType): Float {
    return when (penType) {
        PenType.PRESSURE_PEN -> {
            val minFactor = 0.5f  // 50%
            val maxFactor = 1.5f  // 150%
            val factor = minFactor + (maxFactor - minFactor) * pressure
            baseWidth * factor
        }
        else -> baseWidth
    }
}
```

**사용 시나리오**:
- 자연스러운 손글씨
- 캘리그라피
- 예술적 스케치

### 8.3 HIGHLIGHTER (형광펜)

**특성**:
- 넓은 선 굵기 (10.0pt)
- 반투명 (alpha: 128, 50%)
- 형광 색상 팔레트 (노랑, 초록, 분홍, 주황)
- 일정한 굵기 (필압 무시)

**렌더링**:
- `Paint.strokeWidth` 넓게 설정 (10.0pt)
- `Paint.alpha` 반투명 설정 (128)
- `Paint.strokeCap` BUTT (평평한 끝)

**색상 프리셋**:

```kotlin
object HighlighterColors {
    val YELLOW = 0x80FFFF00.toInt()   // 반투명 노랑
    val GREEN = 0x8000FF00.toInt()    // 반투명 초록
    val PINK = 0x80FF00FF.toInt()     // 반투명 분홍
    val ORANGE = 0x80FF8000.toInt()   // 반투명 주황
}
```

**사용 시나리오**:
- 텍스트 강조 표시
- 중요 부분 마킹
- 색상 구분

---

## 9. 성능 목표

### 9.1 렌더링 성능

| 지표 | Phase 2 목표 | Phase 3 목표 |
|------|-------------|-------------|
| **FPS** | 60fps 이상 | 120fps 이상 |
| **입력 레이턴시** | 16ms 이하 | 8ms 이하 |
| **Path 생성 시간** | 100ms 이하 | 50ms 이하 |
| **렌더링 시간** | 16ms 이하 | 8ms 이하 |

### 9.2 메모리 사용

| 항목 | Phase 2 목표 | Phase 3 목표 |
|------|-------------|-------------|
| **스트로크당 메모리** | <1KB | <500B (Path 간소화) |
| **Path 캐시** | 최대 100개 | 최대 200개 |
| **총 메모리** | <10MB (100개 스트로크) | <5MB (간소화) |

### 9.3 최적화 전략

**Phase 2 (현재)**:
- Path 캐싱
- Viewport Culling
- Hardware Acceleration

**Phase 3 (향후)**:
- Douglas-Peucker 알고리즘 (포인트 30% 감소)
- Dirty Region Tracking (변경 영역만 렌더링)
- Paint 풀링 (Paint 객체 재사용)
- 공간 인덱싱 (R-Tree, 스트로크 검색 최적화)

---

## 10. Phase 2 구현 범위

### 10.1 Phase 2 포함

✅ **기본 스트로크 그리기**
- 터치 입력 처리
- 벡터 경로 생성
- 실시간 렌더링

✅ **3가지 펜 타입**
- PEN, PRESSURE_PEN, HIGHLIGHTER
- 펜 설정 변경

✅ **필압 감지**
- MotionEvent.pressure 활용
- 굵기 계산 (PRESSURE_PEN)

✅ **JSON 직렬화/역직렬화**
- Stroke → JSON
- JSON → Stroke
- DrawingElement 통합

✅ **Document 통합**
- DrawingElement로 Paragraph에 추가
- 레이아웃 무효화
- 레이어 합성 렌더링

### 10.2 Phase 2+ (미래)

❌ **.docx 저장/불러오기**
- DrawingML 변환
- VmlDrawing 지원

❌ **스트로크 선택/이동/삭제**
- 터치 영역 판정
- 스트로크 변형 (이동, 회전, 크기 조정)

❌ **Undo/Redo**
- Command 패턴 확장
- 스트로크 히스토리 관리

❌ **제스처 인식**
- 지우개 (스크래치 제스처)
- 올가미 선택 (원형 제스처)

❌ **Path 간소화**
- Douglas-Peucker 알고리즘
- 포인트 수 30% 감소

❌ **손글씨 인식**
- 텍스트 변환 (OCR)
- 제스처 명령 인식

---

## 11. 테스트 전략

### 11.1 Unit Tests

**테스트 대상**:

1. **Stroke 모델**
   - 포인트 추가/제거
   - 바운딩 박스 계산
   - Path 변환
   - DrawingElement 변환

2. **StrokePoint**
   - 필압 기반 굵기 계산
   - 유효성 검증

3. **PenType**
   - 기본값 반환
   - 타입별 특성

4. **PenConfig**
   - 유효성 검증
   - Immutable 변경 메서드

5. **StrokeSerializer**
   - JSON 직렬화/역직렬화
   - 리스트 직렬화

**테스트 예시**:

```kotlin
@Test
fun `Stroke should calculate bounds correctly`() {
    val stroke = Stroke(
        points = mutableListOf(
            StrokePoint(x = 1000000, y = 2000000, pressure = 0.8f),
            StrokePoint(x = 1100000, y = 2100000, pressure = 0.9f)
        ),
        baseWidth = 2.0f
    )

    val bounds = stroke.getBounds()

    assertTrue(bounds.x <= 1000000)
    assertTrue(bounds.y <= 2000000)
    assertTrue(bounds.x + bounds.width >= 1100000)
    assertTrue(bounds.y + bounds.height >= 2100000)
}
```

### 11.2 Integration Tests

**테스트 시나리오**:

1. **입력 → 렌더링 파이프라인**
   - 터치 다운 → 무브 → 업
   - 좌표 변환 정확도
   - Path 생성
   - Canvas 렌더링

2. **저장 → 불러오기 사이클**
   - Stroke → JSON 직렬화
   - JSON → Stroke 역직렬화
   - 데이터 무결성 검증

3. **Document 통합**
   - DrawingElement 추가
   - Paragraph 연동
   - 레이아웃 무효화

**테스트 예시**:

```kotlin
@Test
fun `End-to-end stroke creation and serialization`() {
    // 1. Stroke 생성
    val engine = StrokeEngineImpl(document)
    val paragraph = document.sections[0].paragraphs[0]

    engine.startStroke(1000000, 2000000, 0.8f, paragraph)
    engine.continueStroke(1100000, 2100000, 0.9f)
    val stroke = engine.endStroke()

    // 2. 직렬화
    val json = StrokeSerializer.serialize(stroke)

    // 3. 역직렬화
    val deserialized = StrokeSerializer.deserialize(json)

    // 4. 검증
    assertEquals(stroke.id, deserialized.id)
    assertEquals(stroke.points.size, deserialized.points.size)
    assertEquals(stroke.penType, deserialized.penType)
}
```

### 11.3 Performance Tests

**성능 지표 측정**:

1. **FPS 측정**
   - Choreographer 활용
   - 1초간 프레임 수 계산
   - 목표: 60fps 이상

2. **레이턴시 측정**
   - 터치 이벤트 → 렌더링 완료 시간
   - 목표: 16ms 이하

3. **메모리 프로파일링**
   - 스트로크당 메모리 사용량
   - Path 캐시 크기
   - 목표: 스트로크당 <1KB

**테스트 코드**:

```kotlin
@Test
fun `Measure stroke rendering performance`() {
    val strokes = (1..100).map { createRandomStroke() }
    val renderer = HandwritingRenderer(160f)
    val canvas = Canvas()

    val startTime = System.nanoTime()

    strokes.forEach { stroke ->
        renderer.renderStroke(canvas, stroke)
    }

    val endTime = System.nanoTime()
    val totalTimeMs = (endTime - startTime) / 1_000_000.0

    // 100개 스트로크 렌더링이 16ms 이내여야 함
    assertTrue(totalTimeMs < 16.0, "Rendering took ${totalTimeMs}ms")
}
```

---

## 12. 기술적 고려사항

### 12.1 Android Path API 제약사항

**제약사항**:

1. **메모리 제한**: Path 객체는 메모리를 많이 사용하므로 캐싱 개수 제한 필요
2. **연산 비용**: Path 생성은 비용이 높으므로 최소화 필요
3. **필압 표현**: Path는 가변 굵기 직접 지원 안 함 (Phase 3에서 해결)
4. **좌표 정밀도**: float 타입으로 충분히 정밀하지만 극단적인 줌에서는 한계

**해결 방안**:

- **Path 캐싱**: 완성된 스트로크의 Path 재사용
- **Lazy 생성**: 필요할 때만 Path 생성
- **Phase 3**: PathMeasure를 사용한 가변 굵기 구현
- **EMU 저장**: 정밀도 손실 방지

### 12.2 하드웨어 가속 호환성

**활용 방법**:

```kotlin
// View 생성 시
setLayerType(View.LAYER_TYPE_HARDWARE, null)

// 렌더링 시 확인
if (canvas.isHardwareAccelerated) {
    // GPU 활용 렌더링
} else {
    // CPU 소프트웨어 렌더링
}
```

**주의사항**:
- 일부 Paint 속성은 하드웨어 가속에서 지원 안 됨
- PathEffect는 하드웨어 가속 제한적 지원
- Bitmap Shader는 하드웨어 가속 지원

### 12.3 필압 센서 지원 기기

**센서 확인**:

```kotlin
fun hasPressureSensor(event: MotionEvent): Boolean {
    return event.device?.getMotionRange(MotionEvent.AXIS_PRESSURE) != null
}
```

**폴백 처리**:
- 필압 센서 없는 기기: `pressure = 0.5f` (중간값) 사용
- PRESSURE_PEN 타입 사용 불가능 시 PEN으로 대체

### 12.4 대용량 스트로크 메모리 관리

**전략**:

1. **Path 캐시 크기 제한**: LRU 캐시 (최대 100개)
2. **Weak Reference**: 메모리 부족 시 GC가 Path 회수 가능
3. **On-Demand 로딩**: 화면 밖 스트로크는 Path 생성 안 함
4. **Point Reduction**: Phase 3에서 Douglas-Peucker 적용

```kotlin
class HandwritingRenderer {
    // LRU 캐시 (최대 100개)
    private val pathCache = object : LinkedHashMap<String, Path>(
        16, 0.75f, true
    ) {
        override fun removeEldestEntry(eldest: Map.Entry<String, Path>): Boolean {
            return size > 100
        }
    }
}
```

---

## 13. 참고자료

### 13.1 Android API 문서

- [Android Canvas API](https://developer.android.com/reference/android/graphics/Canvas)
- [Android Path API](https://developer.android.com/reference/android/graphics/Path)
- [Android MotionEvent](https://developer.android.com/reference/android/view/MotionEvent)
- [Hardware Acceleration](https://developer.android.com/guide/topics/graphics/hardware-accel)

### 13.2 Office Open XML 표준

- [ISO/IEC 29500 - Office Open XML](http://www.ecma-international.org/publications-and-standards/standards/ecma-376/)
- [DrawingML Specification](https://docs.microsoft.com/en-us/openspecs/office_standards/ms-odrawxml/)
- [VmlDrawing Specification](https://docs.microsoft.com/en-us/openspecs/office_standards/ms-ovml/)

### 13.3 알고리즘

- [Douglas-Peucker Algorithm](https://en.wikipedia.org/wiki/Ramer%E2%80%93Douglas%E2%80%93Peucker_algorithm): Path 간소화
- [Bézier Curve](https://en.wikipedia.org/wiki/B%C3%A9zier_curve): 매끄러운 곡선 보간
- [Catmull-Rom Spline](https://en.wikipedia.org/wiki/Centripetal_Catmull%E2%80%93Rom_spline): 포인트 보간

### 13.4 손글씨 인식 최적화

- [Ink Smoothing Techniques](https://docs.microsoft.com/en-us/windows/apps/design/input/pen-and-stylus-interactions): Microsoft Ink API 기법
- [Palm Rejection](https://developer.apple.com/documentation/uikit/touches_presses_and_gestures/handling_input_from_apple_pencil): 손바닥 거부
- [Latency Optimization](https://docs.flutter.dev/perf/rendering/ui-performance): Flutter 렌더링 최적화

---

## 14. v0.2 설계 요약

### 14.1 InputHandlerManager 재설계 반영 사항

**핵심 변경사항:**

1. **TextInputViewProvider 인터페이스 추가**
   - Android 플랫폼 의존성(Context, ViewGroup) 추상화
   - EditorActivity가 인터페이스 구현
   - InputHandlerManager와 TextInputHandler가 인터페이스에 의존

2. **InputHandlerManager 소유권 변경**
   - Before: EditorActivity 소유
   - After: EditorViewModel 소유
   - MVVM 패턴 완벽 준수

3. **HandwritingInputHandler 영향**
   - 생성자 변경 없음 (Android 의존성 없음)
   - 로직 변경 없음
   - InputHandlerManager에 의해 관리됨

**손글씨 모듈 관점 요약:**
- ✅ StrokeEngine: 변경 없음
- ✅ HandwritingInputHandler: 변경 없음 (순수 손글씨 로직)
- ✅ HandwritingRenderer: 변경 없음
- ✅ 데이터 모델 (Stroke, StrokePoint, PenConfig): 변경 없음
- ✅ 직렬화 (StrokeSerializer): 변경 없음

**아키텍처 개선 효과:**
- ViewModel이 모든 입력 처리 로직 소유
- Activity는 순수 렌더링만 수행
- 테스트 가능성 극대화
- MVVM 패턴 완벽 준수

---

## 15. 문서 승인 및 검토

**작성자**: design-architect (Claude)
**검토자**: (검토 후 추가)
**승인자**: (승인 후 추가)
**승인일**: (승인 후 추가)

---

**문서 종료**
