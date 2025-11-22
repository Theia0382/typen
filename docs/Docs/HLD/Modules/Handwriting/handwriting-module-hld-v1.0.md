# Handwriting Module - High-Level Design (HLD)

## 1. 문서 정보

| 항목 | 내용 |
|------|------|
| **문서 버전** | v1.0 |
| **작성일** | 2025-11-22 |
| **작성자** | Claude (design-architect) |
| **상태** | 초안 (역설계 기반) |

### 변경 이력

| 버전 | 날짜 | 작성자 | 변경 내용 |
|------|------|--------|----------|
| v1.0 | 2025-11-22 | Claude | 초기 작성 (역설계 기반) |

---

## 2. 모듈 개요

### 2.1 목적 및 책임

Handwriting Module은 Docunote의 손글씨 입력 및 렌더링을 담당하는 핵심 모듈입니다.

**핵심 책임**:
- 터치/스타일러스 입력을 벡터 기반 스트로크로 변환
- 필압(pressure) 감지 및 가변 굵기 처리
- 3가지 펜 타입 지원 (PEN, PRESSURE_PEN, HIGHLIGHTER)
- 실시간 및 완성된 스트로크 렌더링
- Document 구조 통합 (DrawingElement로 Paragraph에 저장)
- EMU 좌표계 기반 저장 (.docx 호환성)

### 2.2 범위

**포함 (In Scope)**:
- 벡터 기반 스트로크 데이터 모델 (Stroke, StrokePoint)
- 펜 설정 관리 (PenType, PenConfig)
- Android Ink API 통합 (CanvasStrokeRenderer)
- Jetpack Compose 기반 입력 처리
- JSON 직렬화/역직렬화
- Path LRU 캐싱

**제외 (Out of Scope)**:
- .docx DrawingML 변환 (Phase 3+)
- Undo/Redo 스택 관리 (Phase 2.5+)
- 스트로크 선택/이동/삭제 (Phase 3+)
- Douglas-Peucker 포인트 간소화 (Phase 3+)
- Bezier Curve 보간 (Phase 3+)
- 지우개 기능 (Phase 3+)

---

## 3. 아키텍처

### 3.1 컴포넌트 구조

```mermaid
graph TB
    subgraph "Application Layer"
        HVM[HandwritingViewModel]
    end

    subgraph "Presentation Layer"
        subgraph "Compose"
            HC[HandwritingCanvas]
            IHC[InteractiveHandwritingCanvas]
            HIH[HandwritingInputHandler]
            BF[BrushFactory]
            ISC[InkStrokeConverter]
            ISM[InkStrokeManager]
        end
        subgraph "Rendering"
            HR[HandwritingRenderer]
            SPC[StrokePathConverter]
        end
        IL[InkLayer]
        DT[DrawTab]
    end

    subgraph "Domain Layer"
        subgraph "Model"
            ST[Stroke]
            SP[StrokePoint]
            PT[PenType]
            PC[PenConfig]
        end
        SE[StrokeEngine]
        SEI[StrokeEngineImpl]
    end

    subgraph "Data Layer"
        SSU[StrokeSerializerUtil]
    end

    subgraph "External Dependencies"
        INK[Android Ink API]
        DOC[Document/DrawingElement]
    end

    %% Application → Presentation
    HVM --> IHC
    HVM --> DOC

    %% Presentation 내부
    IL --> IHC
    DT --> PC
    IHC --> HIH
    IHC --> ISC
    IHC --> BF
    HC --> ISC
    HC --> BF
    HR --> SPC
    ISM --> ST

    %% Presentation → Domain
    HIH --> ISC
    ISC --> ST
    BF --> PT
    HR --> ST
    SPC --> ST

    %% Domain 내부
    SEI --> SE
    SEI --> ST
    ST --> SP
    ST --> PT
    PC --> PT

    %% Domain → Data
    SSU --> ST

    %% External
    IHC --> INK
    HC --> INK
    ST --> DOC
```

### 3.2 핵심 클래스/인터페이스

| 계층 | 클래스/인터페이스 | 책임 |
|------|-----------------|------|
| Application | `HandwritingViewModel` | 스트로크 StateFlow 관리, Document 저장 |
| Presentation | `InteractiveHandwritingCanvas` | 터치 입력 + 실시간 렌더링 |
| Presentation | `HandwritingInputHandler` | 터치 → InkStroke 변환 |
| Presentation | `HandwritingCanvas` | 완성된 스트로크 렌더링 |
| Presentation | `BrushFactory` | PenType → Brush 변환 |
| Presentation | `InkStrokeConverter` | Stroke ↔ InkStroke 변환 |
| Presentation | `HandwritingRenderer` | Canvas API 기반 렌더링 + 캐싱 |
| Presentation | `StrokePathConverter` | Stroke → Android Path 변환 |
| Domain | `StrokeEngine` | 스트로크 생성 인터페이스 |
| Domain | `StrokeEngineImpl` | StrokeEngine 구현체 |
| Domain | `Stroke` | 벡터 기반 스트로크 데이터 |
| Domain | `StrokePoint` | 필압 포함 포인트 |
| Domain | `PenType` | 펜 타입 열거형 |
| Domain | `PenConfig` | 펜 설정 (불변 패턴) |
| Data | `StrokeSerializerUtil` | JSON 직렬화 유틸리티 |

### 3.3 클래스 다이어그램

```mermaid
classDiagram
    %% Domain Layer
    class Stroke {
        +String id
        -MutableList~StrokePoint~ _points
        +PenType penType
        +Int color
        +Float baseWidth
        +Long timestamp
        +addPoint(point: StrokePoint)
        +getBounds(): RectEMU
        +validate(): Boolean
        +toDrawingElement(): DrawingElement
        +getPointCount(): Int
        +getAveragePressure(): Float
    }

    class StrokePoint {
        +Int x
        +Int y
        +Float pressure
        +Long timestamp
        +getEffectiveWidth(baseWidth, penType): Float
        +validate(): Boolean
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
        +PenType penType
        +Int color
        +Float baseWidth
        +Float minWidth
        +Float maxWidth
        +Int alpha
        +validate(): Boolean
        +withColor(color): PenConfig
        +withPenType(type): PenConfig
        +withWidth(width): PenConfig
    }

    class StrokeEngine {
        <<interface>>
        +startStroke(x, y, pressure, paragraph)
        +continueStroke(x, y, pressure)
        +endStroke(): Stroke
        +cancelStroke()
        +getCurrentStroke(): Stroke?
        +getPenConfig(): PenConfig
        +setPenConfig(config)
    }

    class StrokeEngineImpl {
        -Document document
        -Stroke? currentStroke
        -Paragraph? targetParagraph
        -PenConfig penConfig
        -Boolean isDrawing
    }

    %% Presentation Layer
    class HandwritingInputHandler {
        -onStrokeStart: () -> Unit
        -onStrokeUpdate: (InkStroke) -> Unit
        -onStrokeEnd: (Stroke) -> Unit
        -getCurrentBrush: () -> Brush
        -dpi: Float
        +createInputModifier(): Modifier
        -handleDragStart(x, y, pressure)
        -handleDrag(change)
        -handleDragEnd()
    }

    class HandwritingRenderer {
        -Float dpi
        -LruCache pathCache
        -Paint penPaint
        -Paint pressurePenPaint
        -Paint highlighterPaint
        +renderDrawingElement(canvas, element)
        +renderLiveStroke(canvas, stroke)
        +invalidateCache(strokeId)
        +clearCache()
        +getCacheStatistics(): Triple
    }

    class BrushFactory {
        <<object>>
        +createBrush(penType, color, width): Brush
        -createPenBrush(color, width): Brush
        -createPressurePenBrush(color, width): Brush
        -createHighlighterBrush(color, width): Brush
    }

    class InkStrokeConverter {
        <<object>>
        +toInkStroke(stroke, brush, dpi): InkStroke
        +fromInkStroke(inkStroke, dpi, id, penType, color, width): Stroke
    }

    class HandwritingViewModel {
        -TextEditorEngine textEditorEngine
        -MutableStateFlow~List~Stroke~~ _strokes
        +StateFlow strokes
        +StateFlow canUndo
        +addStroke(stroke)
        +undo()
        -updateState()
    }

    %% Relationships
    Stroke "1" *-- "*" StrokePoint : contains
    Stroke --> PenType : uses
    PenConfig --> PenType : uses
    StrokeEngineImpl ..|> StrokeEngine : implements
    StrokeEngineImpl --> Stroke : creates
    StrokeEngineImpl --> PenConfig : uses
    HandwritingInputHandler --> InkStrokeConverter : uses
    HandwritingRenderer --> Stroke : renders
    BrushFactory --> PenType : maps
    InkStrokeConverter --> Stroke : converts
    HandwritingViewModel --> Stroke : manages
```

---

## 4. 데이터 모델

### 4.1 Stroke/StrokePoint 구조

**Stroke** (벡터 기반 손글씨 스트로크):

| 프로퍼티 | 타입 | 설명 |
|---------|------|------|
| `id` | String | 스트로크 고유 ID (UUID) |
| `_points` | MutableList<StrokePoint> | 포인트 리스트 (private) |
| `penType` | PenType | 펜 타입 |
| `color` | Int | 색상 (ARGB) |
| `baseWidth` | Float | 기본 선 굵기 (Points) |
| `timestamp` | Long | 생성 시각 |

**StrokePoint** (필압 포함 포인트):

| 프로퍼티 | 타입 | 설명 |
|---------|------|------|
| `x` | Int | EMU 좌표 X |
| `y` | Int | EMU 좌표 Y |
| `pressure` | Float | 필압 값 (0.0 ~ 1.0) |
| `timestamp` | Long | 생성 시각 |

**좌표계**:
- **저장**: EMU (English Metric Units) - .docx 표준
- **렌더링**: Pixel - 화면 DPI 기반 변환
- **변환**: `CoordinateSystem.emuToPixel()`, `CoordinateSystem.pixelToEMU()`

### 4.2 PenType 및 PenConfig

**PenType** (펜 타입 열거형):

| 타입 | 기본 굵기 | 투명도 | 필압 지원 | 설명 |
|------|----------|--------|----------|------|
| `PEN` | 2.0pt | 255 | X | 일반 펜, 균일 굵기 |
| `PRESSURE_PEN` | 2.0pt | 255 | O | 필압 펜, 0.5x ~ 1.5x 굵기 |
| `HIGHLIGHTER` | 10.0pt | 128 | X | 형광펜, 3배 굵기, 반투명 |

**PenConfig** (펜 설정):
- 불변 패턴 (Immutable): `withColor()`, `withPenType()`, `withWidth()` 메서드로 새 인스턴스 생성
- 프리셋: `PenConfig.default()`, `PenConfig.highlighter()`, `PenConfig.pressurePen()`

**색상 팔레트**:
- `PenColors`: BLACK, BLUE, RED, GREEN, PURPLE (5색)
- `HighlighterColors`: YELLOW, GREEN, PINK, ORANGE, BLUE, PURPLE (6색, 반투명)

### 4.3 DrawingElement

**DrawingElement** (Paragraph 내 손글씨 요소):
- `ParagraphElement` sealed interface 구현
- 여러 Stroke를 포함 가능
- 바운딩 박스 자동 계산 (`updateBounds()`)
- JSON 직렬화 지원

| 프로퍼티 | 타입 | 설명 |
|---------|------|------|
| `id` | String | 요소 고유 ID |
| `_strokes` | MutableList<Stroke> | 스트로크 리스트 |
| `bounds` | RectEMU | 바운딩 박스 |

### 4.4 .docx DrawingML 매핑 (Phase 3+)

현재 JSON 직렬화만 지원하며, Phase 3에서 DrawingML 변환 예정:

| Domain | DrawingML (Phase 3) |
|--------|---------------------|
| DrawingElement | `<w:drawing>` |
| Stroke | `<a:path>` |
| StrokePoint | `<a:pt>` |
| PenType | `<a:ln>` 속성 |

---

## 5. 입력 처리

### 5.1 터치 이벤트 → 스트로크 변환

**입력 처리 시퀀스**:

```mermaid
sequenceDiagram
    participant User
    participant InkLayer
    participant IHC as InteractiveHandwritingCanvas
    participant HIH as HandwritingInputHandler
    participant ISC as InkStrokeConverter
    participant HVM as HandwritingViewModel
    participant Doc as Document

    User->>InkLayer: Touch Down
    InkLayer->>IHC: pointerInput event
    IHC->>HIH: awaitFirstDown()
    HIH->>HIH: handleDragStart()
    Note over HIH: MutableStrokeInputBatch 생성
    HIH-->>IHC: onStrokeUpdate(InkStroke)
    IHC->>IHC: liveStroke = InkStroke
    Note over IHC: 실시간 렌더링

    loop Touch Move
        User->>InkLayer: Touch Move
        InkLayer->>IHC: pointerInput event
        IHC->>HIH: handleDrag(change)
        Note over HIH: addOrThrow(x, y, pressure, time)
        HIH-->>IHC: onStrokeUpdate(InkStroke)
        IHC->>IHC: liveStroke 업데이트
    end

    User->>InkLayer: Touch Up
    InkLayer->>IHC: pointerInput event
    IHC->>HIH: handleDragEnd()
    HIH->>ISC: fromInkStroke()
    ISC-->>HIH: Stroke (EMU 좌표)
    HIH-->>IHC: onStrokeEnd(Stroke)
    IHC->>HVM: addStroke(stroke)
    HVM->>HVM: stroke.toDrawingElement()
    HVM->>Doc: paragraph.addElement(drawingElement)
    HVM->>HVM: updateState()
```

**Compose Modifier 기반 입력**:
- `pointerInput` + `awaitEachGesture`: 제스처별 이벤트 처리
- `awaitFirstDown()`: 터치 다운 대기
- `awaitPointerEvent()`: 이동/업 이벤트 수집
- `positionChange()`: 이동 여부 확인

### 5.2 필압 감지

**필압 수집**:
- `PointerInputChange.pressure`: 0.0 ~ 1.0 범위
- `MutableStrokeInputBatch.addOrThrow()`: pressure 파라미터 전달
- `InputToolType.STYLUS`: 스타일러스 펜 타입 지정

**필압 적용** (PRESSURE_PEN):
```kotlin
val minFactor = 0.5f
val maxFactor = 1.5f
val factor = minFactor + (maxFactor - minFactor) * pressure
val effectiveWidth = baseWidth * factor
```

### 5.3 펜 타입별 처리

| 펜 타입 | Brush Family | 필압 적용 | 특수 처리 |
|--------|--------------|----------|----------|
| PEN | `StockBrushes.markerLatest` | 무시 | - |
| PRESSURE_PEN | `StockBrushes.pressurePenLatest` | 적용 | 내장 필압 범위 |
| HIGHLIGHTER | `StockBrushes.highlighterLatest` | 무시 | 3배 굵기, 50% 투명도 |

---

## 6. 렌더링

### 6.1 두 가지 렌더링 경로

Handwriting Module은 두 가지 독립적인 렌더링 경로를 사용합니다:

**A. Compose + Android Ink API** (실시간 입력):
- `InteractiveHandwritingCanvas`: 터치 입력 + live stroke
- `HandwritingCanvas`: 완성된 스트로크 배치 렌더링
- `CanvasStrokeRenderer.draw()`: Ink API 제공 렌더러

**B. Canvas API + Path** (레거시/캐싱):
- `HandwritingRenderer`: Paint 풀링, LRU 캐싱
- `StrokePathConverter`: Stroke → Android Path 변환
- `Canvas.drawPath()`: 네이티브 렌더링

### 6.2 실시간 스트로크 렌더링

`InteractiveHandwritingCanvas`에서 담당:

```kotlin
// Live stroke만 렌더링 (SRP)
liveStroke?.let { inProgress ->
    renderer.draw(canvas, inProgress, identityTransform)
}
```

**특징**:
- 매 프레임마다 새로 렌더링 (캐싱 없음)
- `InkStroke` 직접 사용 (변환 불필요)
- `AffineTransform.IDENTITY`: 변환 없음

### 6.3 완성된 스트로크 렌더링

`HandwritingRenderer`에서 담당:

**Path LRU 캐싱**:
- 최대 100개 Path 캐시
- `WeakReference` 사용 (메모리 압박 시 GC 회수)
- 캐시 키: Stroke ID

**Paint 풀링**:
- 펜 타입별 Paint 객체 재사용
- `penPaint`, `pressurePenPaint`, `highlighterPaint`

### 6.4 렌더링 데이터 흐름

```mermaid
flowchart LR
    subgraph Input["입력 경로"]
        ST1[Stroke EMU]
        BF[BrushFactory]
        ISC[InkStrokeConverter]
        INK[InkStroke Pixel]
        CSR[CanvasStrokeRenderer]
    end

    subgraph Legacy["레거시 경로"]
        ST2[Stroke EMU]
        SPC[StrokePathConverter]
        PATH[Android Path]
        HR[HandwritingRenderer]
        PAINT[Paint]
    end

    ST1 --> BF
    BF --> ISC
    ISC --> INK
    INK --> CSR

    ST2 --> SPC
    SPC --> PATH
    PATH --> HR
    HR --> PAINT
```

---

## 7. 데이터 흐름

### 7.1 입력 → 저장 흐름

1. **터치 입력**: `InkLayer` (InputMode.HandwritingInput 시)
2. **Compose Canvas**: `InteractiveHandwritingCanvas`
3. **제스처 처리**: `HandwritingInputHandler.createInputModifier()`
4. **실시간 변환**: `MutableStrokeInputBatch` → `InkStroke`
5. **콜백 전달**: `onStrokeUpdate()` (live stroke)
6. **완료 변환**: `InkStrokeConverter.fromInkStroke()` → `Stroke` (EMU)
7. **콜백 전달**: `onStrokeEnd()` → `onStrokeAdded()`
8. **ViewModel**: `HandwritingViewModel.addStroke()`
9. **Document 저장**: `Stroke.toDrawingElement()` → `Paragraph.addElement()`
10. **상태 업데이트**: `updateState()` → StateFlow 갱신

### 7.2 로드 → 렌더링 흐름

1. **Document 로드**: `DocumentRepository.load()`
2. **DrawingElement 추출**: `Paragraph.elements` 순회
3. **스트로크 수집**: `DrawingElement.strokes`
4. **StateFlow 업데이트**: `HandwritingViewModel._strokes`
5. **렌더링 경로 분기**:
   - **Compose**: `InkStrokeConverter.toInkStroke()` → `CanvasStrokeRenderer`
   - **Canvas API**: `StrokePathConverter.toPath()` → `HandwritingRenderer`
6. **화면 출력**: Canvas/Compose Canvas

---

## 8. 핵심 인터페이스

### 8.1 StrokeEngine 인터페이스

```kotlin
interface StrokeEngine {
    fun startStroke(x: Int, y: Int, pressure: Float, targetParagraph: Paragraph)
    fun continueStroke(x: Int, y: Int, pressure: Float)
    fun endStroke(): Stroke
    fun cancelStroke()
    fun getCurrentStroke(): Stroke?
    fun getPenConfig(): PenConfig
    fun setPenConfig(config: PenConfig)
}
```

### 8.2 렌더링 API

**BrushFactory**:
```kotlin
object BrushFactory {
    fun createBrush(penType: PenType, color: Int, width: Float): Brush
}
```

**InkStrokeConverter**:
```kotlin
object InkStrokeConverter {
    fun toInkStroke(stroke: Stroke, brush: Brush, dpi: Float): InkStroke
    fun fromInkStroke(
        inkStroke: InkStroke, dpi: Float, id: String,
        penType: PenType, color: Int, baseWidth: Float
    ): Stroke
}
```

**HandwritingRenderer**:
```kotlin
class HandwritingRenderer(dpi: Float) {
    fun renderDrawingElement(canvas: Canvas, element: DrawingElement)
    fun renderLiveStroke(canvas: Canvas, stroke: Stroke)
    fun invalidateCache(strokeId: String)
    fun clearCache()
    fun getCacheStatistics(): Triple<Int, Int, Float>
}
```

**StrokePathConverter**:
```kotlin
object StrokePathConverter {
    fun toPath(stroke: Stroke, dpi: Float): Path
    fun toPaths(strokes: List<Stroke>, dpi: Float): List<Path>
}
```

---

## 9. 의존성

### 9.1 내부 의존성

| 모듈 | 의존 대상 | 용도 |
|------|----------|------|
| Domain (handwriting) | layout | CoordinateSystem, RectEMU |
| Domain (handwriting) | document | DrawingElement, Paragraph, Document |
| Presentation | domain/handwriting | Stroke, PenType, PenConfig |
| Presentation | domain/layout | CoordinateSystem |
| Application | domain/handwriting | Stroke |
| Application | domain/editor | TextEditorEngine |
| Data | domain/handwriting | Stroke, DrawingElement |

### 9.2 외부 의존성

**Android Ink API** (Alpha 1.0.0-alpha01):

| 라이브러리 | 용도 |
|-----------|------|
| `androidx.ink:ink-strokes` | InkStroke, MutableStrokeInputBatch |
| `androidx.ink:ink-brush` | Brush, StockBrushes, InputToolType |
| `androidx.ink:ink-rendering` | CanvasStrokeRenderer |
| `androidx.ink:ink-geometry` | AffineTransform |
| `androidx.ink:ink-authoring` | (미사용, 향후 확장) |

**Android Framework**:
- `android.graphics.Canvas`
- `android.graphics.Path`
- `android.graphics.Paint`
- `android.util.LruCache`

**Jetpack Compose**:
- `androidx.compose.foundation.Canvas`
- `androidx.compose.foundation.gestures`
- `androidx.compose.ui.input.pointer`

---

## 10. 설계 결정

### 10.1 주요 결정 및 근거

| 결정 | 근거 | Trade-offs |
|------|------|------------|
| **EMU 좌표계 저장** | .docx 표준 호환성, 해상도 독립적 | Pixel 변환 오버헤드 |
| **두 가지 렌더링 경로** | Compose (실시간) + Canvas API (캐싱) | 코드 복잡도 증가 |
| **Android Ink API 채택** | Google 공식 지원, 120Hz 최적화, 필압 감지 | Alpha 버전 리스크 |
| **Stroke → DrawingElement 변환** | Document 구조 통합, 단일 저장 경로 | 변환 오버헤드 |
| **State Hoisting** | SRP 복원, 이중 렌더링 방지 | 콜백 체인 복잡도 |
| **Path LRU 캐싱** | 재계산 방지, 성능 최적화 | 메모리 사용량 |
| **Paint 풀링** | Paint 생성 비용 감소 | 상태 공유 주의 |
| **불변 PenConfig** | 스레드 안전성, 예측 가능성 | 새 인스턴스 생성 비용 |

### 10.2 Android Ink API 선택 근거

**장점**:
- Google 공식 Jetpack 라이브러리
- 하드웨어 가속 필압 처리
- 120Hz 저지연 렌더링 지원
- StockBrushes로 표준 펜 타입 제공

**리스크 완화**:
- Alpha API 변경 대비 추상화 레이어 (InkStrokeConverter)
- Canvas API 기반 폴백 경로 유지 (HandwritingRenderer)

---

## 11. 현재 상태 및 제약사항

### 11.1 구현 완료 기능

- [x] 3가지 펜 타입 (PEN, PRESSURE_PEN, HIGHLIGHTER)
- [x] 필압 감지 및 가변 굵기
- [x] Android Ink API 통합 (CanvasStrokeRenderer)
- [x] Jetpack Compose 기반 입력 처리
- [x] EMU 좌표계 저장
- [x] JSON 직렬화 (Kotlinx Serialization)
- [x] Document 통합 (DrawingElement → Paragraph)
- [x] Path LRU 캐싱 (100개)
- [x] Paint 풀링 (3개 타입)
- [x] 색상 팔레트 (펜 5색, 형광펜 6색)
- [x] 두께 조절 (1pt ~ 20pt)
- [x] DrawTab UI (펜 타입, 색상, 두께, 입력 모드 전환)

### 11.2 Phase 2.5 진행 상황

- [x] Jetpack Compose 마이그레이션 (InkLayer, DrawTab)
- [x] State Hoisting 적용 (InteractiveHandwritingCanvas)
- [x] SRP 복원 (입력 레이어 vs 렌더링 레이어)
- [ ] Undo/Redo 스택 (미구현)
- [ ] 120Hz 성능 검증 (진행 중)

### 11.3 알려진 제약사항

**기능 제약**:
- Undo/Redo: StateFlow에서만 제거 (Document는 유지)
- Stylus-only 모드: UI만 있음, 기능 미구현
- 스트로크 선택/이동/삭제: 미구현

**성능 제약**:
- 포인트별 굵기 변화: 평균 필압 사용 (MVP 간소화)
- 직선 연결: Bezier Curve 미적용

**호환성 제약**:
- .docx DrawingML 변환: 미구현 (Phase 3)
- Android Ink API: Alpha 버전 의존

---

## 12. 관련 문서

### 상위 문서
- [Master HLD v1.0](/Docs/HLD/Master/docunote-master-hld-v1.0): 전체 시스템 아키텍처

### 관련 Module HLD
- [Text Editor Module HLD v1.0](/Docs/HLD/Modules/Text_Editor/text-editor-module-hld-v1.0): 텍스트 편집
- [Document Management Module HLD v1.0](/Docs/HLD/Modules/Document_Management/document-management-module-hld-v1.0): 파일 I/O
- [Layout Module HLD v1.0](/Docs/HLD/Modules/Layout/layout-module-hld-v1.0): 좌표 변환
- [Rendering Module HLD v1.0](/Docs/HLD/Modules/Rendering/rendering-module-hld-v1.0): 렌더링 파이프라인
- [UI Module HLD v1.0](/Docs/HLD/Modules/UI/ui-module-hld-v1.0): 사용자 인터페이스

### 참조 표준
- ISO/IEC 29500 (Office Open XML)
- Android Ink API Documentation

### 관련 Jira 이슈
- DOCUNOTE-86: 손글씨 입력 통합
- DOCUNOTE-87: DrawTab UI 구현
- DOCUNOTE-88: 손글씨 렌더링 최적화
