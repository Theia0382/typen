# Rendering Module - High-Level Design (HLD)

## 1. 문서 정보

| 항목 | 내용 |
|------|------|
| **문서 버전** | v1.0 |
| **작성일** | 2025-11-22 |
| **작성자** | design-architect Agent |
| **작성 방법** | 역설계 (코드 기반) |
| **상태** | 초안 |

### 변경 이력

| 버전 | 날짜 | 작성자 | 변경 내용 |
|------|------|--------|----------|
| v1.0 | 2025-11-22 | design-architect | 초기 버전 - 실제 코드에서 역설계 |

---

## 2. 모듈 개요

### 2.1 목적 및 책임

Rendering Module은 Document의 시각적 표현을 화면에 렌더링하는 핵심 모듈입니다.

**핵심 책임**:
- **문서 렌더링 조정**: 전체 Document를 Canvas에 렌더링
- **레이어 합성**: 텍스트 레이어 + 손글씨 레이어 + 선택 영역 + 커서를 순서대로 합성
- **무효화 관리**: 변경된 Paragraph만 추적하여 재렌더링
- **뷰포트 기반 렌더링**: 가시 영역만 렌더링하여 성능 최적화
- **캐싱 전략**: Baseline, DPI, Paint, 선택 좌표 캐싱

**SOLID 원칙 적용**:
- **SRP**: 각 Renderer는 단일 책임 (TextRenderer → 텍스트만, CursorRenderer → 커서만)
- **OCP**: Layer 인터페이스로 새 레이어 추가 시 기존 코드 수정 최소화
- **DIP**: RenderingPipeline은 PositionCalculator 인터페이스에 의존

### 2.2 범위

**포함**:
- 텍스트 렌더링 (Run 단위)
- 손글씨 렌더링 (DrawingElement, 실시간 Stroke)
- 선택 영역 하이라이트 렌더링
- 커서 렌더링 및 깜박임 애니메이션
- 용지 배경 렌더링 (그림자, 테두리)
- Composing Text 인라인 렌더링 (IME)
- 뷰포트 관리 및 가시성 판단
- Paint 풀링/재사용
- Baseline 캐싱

**제외**:
- 레이아웃 계산 (Layout Module 책임)
- 텍스트 측정 (Layout Module의 TextMeasurement 책임)
- 좌표 변환 로직 (Layout Module의 PositionCalculator 책임)
- 문서 파싱/저장 (Document Management Module 책임)
- 도형/이미지/수식 렌더링 (Phase 3+)
- Bitmap 캐싱, 더블 버퍼링 (Phase 3+)

---

## 3. 아키텍처

### 3.1 렌더링 파이프라인 구조

```mermaid
flowchart TD
    subgraph RenderingPipeline["RenderingPipeline (진입점)"]
        direction TB
        A[renderDocumentOnly] --> B[renderPageBackground]
        B --> C[getVisibleParagraphs]
        C --> D[renderParagraph]
        D --> E[renderHandwritingLayer]
        E --> F[renderSelection]
        F --> G[Cursor 렌더링]
    end

    subgraph LayerSystem["Phase 3 레이어 시스템"]
        direction TB
        LM[LayerManager] --> TL[TextLayer<br/>Z-Order: 100]
        LM --> HL[HandwritingLayer<br/>Z-Order: 200]
        CR[CompositeRenderer] --> LM
    end

    subgraph Renderers["전문 렌더러"]
        TR[TextRenderer<br/>Run 렌더링]
        SR[SelectionRenderer<br/>선택 영역]
        CuR[CursorRenderer<br/>커서 깜박임]
        HR[HandwritingRenderer<br/>손글씨]
    end

    subgraph Support["지원 컴포넌트"]
        VM[ViewportManager<br/>가시성 판단]
        RC[RenderCache<br/>무효화 추적]
        PP[PaintPool<br/>Paint 재사용]
        SPC[StrokePathConverter<br/>Path 변환]
    end

    RenderingPipeline --> Renderers
    RenderingPipeline --> Support
    RenderingPipeline -.-> LayerSystem
```

### 3.2 핵심 클래스/인터페이스

| 클래스 | 책임 | 주요 의존성 |
|--------|------|-------------|
| **RenderingPipeline** | 전체 렌더링 조정, 레이어 합성 | PositionCalculator, TextRenderer, ViewportManager, RenderCache |
| **TextRenderer** | Run 텍스트 렌더링, Paint 생성 | PaintPool, TextMeasurement |
| **SelectionRenderer** | 선택 영역 하이라이트 | PositionCalculator, TextRenderer |
| **CursorRenderer** | 커서 렌더링, 깜박임 애니메이션 | ValueAnimator |
| **ViewportManager** | 뷰포트 관리, 가시성 판단 | - |
| **RenderCache** | Paragraph 무효화 추적 | - |
| **LayerManager** | 레이어 생명주기 관리 | Layer 인터페이스 |
| **CompositeRenderer** | Z-Order 순서로 레이어 합성 | LayerManager |
| **TextLayer** | 텍스트 콘텐츠 레이어 | TextRenderer, ViewportManager, RenderCache |
| **HandwritingLayer** | 손글씨 콘텐츠 레이어 | HandwritingRenderer |
| **StrokePathConverter** | Stroke → Android Path 변환 | - |
| **RenderingPipelineFactory** | 의존성 주입, 인스턴스 생성 | DI 컨테이너 패턴 |

### 3.3 클래스 다이어그램

```mermaid
classDiagram
    class RenderingPipeline {
        -positionCalculator: PositionCalculator
        -textRenderer: TextRenderer
        -cursorRenderer: CursorRenderer
        -handwritingRenderer: HandwritingRenderer
        -viewportManager: ViewportManager
        -renderCache: RenderCache
        -layerManager: LayerManager
        -compositeRenderer: CompositeRenderer
        -selectionRenderer: SelectionRenderer
        -baselineCache: MutableMap~Paragraph, Float~
        -actualDPI: Float
        +renderDocumentOnly(canvas, document, getParagraphBounds, selection, composingText, composingPosition)
        +renderParagraph(canvas, paragraph, bounds): Float
        +calculateBaselineY(paragraph, bounds): Float
        +getBaselineY(paragraph): Float?
        +invalidate(paragraph)
        +invalidateAll()
        +updateViewport(viewport)
        +startCursorBlink()
        +stopCursorBlink()
        +cleanup()
    }

    class TextRenderer {
        -dpi: Float
        -paintPool: PaintPool
        -textMeasurement: AndroidTextMeasurement
        +renderRun(canvas, run, x, y)
        +measureText(run, dpi): SizeEMU
        +measureHeightPixel(run): Float
        +measureWidthPixel(run, text): Float
        +renderComposingText(canvas, text, format, x, y, showUnderline)
        +getFontMetrics(format): FontMetrics
    }

    class SelectionRenderer {
        -positionCalculator: PositionCalculator
        -textRenderer: TextRenderer
        -highlightPaint: Paint
        -cachedSelection: Selection
        -cachedRect: RectF
        +renderSelection(canvas, selection, baselineY)
        +clearCache()
        -calculateSelectionRect(selection, baselineY): RectF
        -calculateParagraphOffsetX(paragraph, offset, dpi): Float
    }

    class CursorRenderer {
        -blinkAnimator: ValueAnimator
        -cursorVisible: Boolean
        -cursorColor: Int
        -cursorStrokeWidth: Float
        -blinkPeriodMs: Long
        +render(canvas, selectionState, dependencies, format)
        +startBlink()
        +stopBlink()
        +showImmediately()
        +hide()
        +isVisible(): Boolean
        +cleanup()
    }

    class ViewportManager {
        -currentViewport: Rect
        -dpi: Float
        +setViewport(viewport)
        +getViewport(): Rect
        +isVisible(bounds): Boolean
        +getVisibleParagraphs(document, getParagraphBounds): List~Paragraph~
        +reset()
    }

    class RenderCache {
        -invalidatedParagraphs: MutableSet~String~
        +invalidate(paragraph)
        +isInvalidated(paragraph): Boolean
        +invalidateAll()
        +clear()
        +reset()
        +getStatistics(): CacheStatistics
    }

    class Layer {
        <<interface>>
        +id: String
        +zOrder: Int
        +isVisible: Boolean
        +render(canvas, viewport, dpi)
        +invalidate()
        +cleanup()
    }

    class LayerManager {
        -layers: MutableList~Layer~
        +addLayer(layer)
        +removeLayer(layerId): Boolean
        +getLayer(layerId): Layer?
        +getLayers(): List~Layer~
        +getVisibleLayers(): List~Layer~
        +invalidateAll()
        +invalidateLayer(layerId): Boolean
        +cleanup()
    }

    class CompositeRenderer {
        -layerManager: LayerManager
        +render(canvas, viewport, dpi)
        +renderLayer(canvas, viewport, dpi, layerId)
    }

    class TextLayer {
        +id: String = "text_layer"
        +zOrder: Int = 100
        +isVisible: Boolean
        -document: Document
        -positionCalculator: PositionCalculator
        -textRenderer: TextRenderer
        -viewportManager: ViewportManager
        -renderCache: RenderCache
        +render(canvas, viewport, dpi)
        +invalidate()
        -renderPageBackground(canvas)
        -renderParagraph(canvas, paragraph, bounds)
    }

    class HandwritingLayer {
        +id: String = "handwriting_layer"
        +zOrder: Int = 200
        +isVisible: Boolean
        -document: Document
        -handwritingRenderer: HandwritingRenderer
        -getCurrentStroke: () -> Stroke?
        +render(canvas, viewport, dpi)
        +invalidate()
        +cleanup()
        -renderCompletedDrawings(canvas, viewport, dpi)
        -renderLiveStroke(canvas)
        -isInViewport(element, viewport, dpi): Boolean
    }

    class RenderingPipelineFactory {
        <<interface>>
        +create(): RenderingPipeline
        +cleanup()
    }

    class RenderingPipelineFactoryImpl {
        -context: Context
        -documentManager: DocumentManager
        -cursorViewModel: CursorViewModel
        -paragraphViewModel: ParagraphViewModel
        -strokeEngine: StrokeEngine
        -sharedViewportManager: ViewportManager
        -sharedRenderCache: RenderCache
        -sharedPaintPool: PaintPool
        +create(): RenderingPipeline
        +cleanup()
        -createLayerManager(): LayerManager
    }

    RenderingPipeline --> TextRenderer
    RenderingPipeline --> CursorRenderer
    RenderingPipeline --> SelectionRenderer
    RenderingPipeline --> ViewportManager
    RenderingPipeline --> RenderCache
    RenderingPipeline --> LayerManager
    RenderingPipeline --> CompositeRenderer
    TextRenderer --> PaintPool
    SelectionRenderer --> TextRenderer
    LayerManager --> Layer
    CompositeRenderer --> LayerManager
    TextLayer ..|> Layer
    HandwritingLayer ..|> Layer
    RenderingPipelineFactoryImpl ..|> RenderingPipelineFactory
    RenderingPipelineFactoryImpl --> RenderingPipeline
```

---

## 4. 렌더링 전략

### 4.1 텍스트 렌더링

**책임**: Run 단위 텍스트를 서식과 함께 Canvas에 렌더링

**구현 방식**:
1. **Paint 획득**: `paintPool.acquirePaint(run.format)`로 서식 적용된 Paint 재사용
2. **Canvas 렌더링**: `canvas.drawText(run.text, x, baselineY, paint)`
3. **너비 측정**: `textMeasurement.measureTextWidth(format, text)`로 다음 Run 위치 계산

**서식 지원**:
- FontFamily (SANS_SERIF, SERIF, MONOSPACE)
- FontSize (half-points → pixels 변환)
- Bold, Italic, Underline
- 색상 (Color)

**Composing Text 렌더링**:
- `injectComposingText()`: Paragraph에 임시 Run 주입
- 밑줄로 조합 중임을 표시 (MS Word 스타일)
- True Inline 방식으로 baseline 재사용

### 4.2 선택 영역 렌더링

**책임**: 선택 영역을 반투명 파란색 사각형으로 하이라이트

**구현 방식**:
1. **좌표 계산**: `paragraph.mapToRun(offset)`으로 Run 매핑
2. **X 좌표**: 각 Run 너비 누적하여 start/end X 계산
3. **Y 좌표**: FontMetrics의 ascent/descent로 top/bottom 계산
4. **렌더링**: `canvas.drawRect(rect, highlightPaint)`

**최적화**:
- **좌표 캐싱**: `cachedSelection`, `cachedRect`로 변경 없으면 재계산 스킵
- **Paint 재사용**: 클래스 레벨에서 `highlightPaint` 한 번만 생성

**색상**: `0x4000A0FF` (40% 투명도 파란색)

### 4.3 커서 렌더링

**책임**: 텍스트 커서 수직 라인 렌더링 및 깜박임 애니메이션

**구현 방식**:
1. **위치 조회**: TextEditorEngine을 SSoT로 사용
2. **깜박임**: `ValueAnimator`로 500ms 주기 토글
3. **렌더링**: 수직 라인 (strokeWidth: 2px, 검은색)

**상태 관리**:
- `cursorVisible`: 깜박임 상태 (volatile)
- `startBlink()`: 애니메이션 시작
- `stopBlink()`: 중지 및 visible 리셋
- `showImmediately()`: 타이핑 시 즉시 표시

**Phase 4 변경**: CursorLayer Composable로 렌더링 이동, CursorRenderer는 상태 관리만

### 4.4 레이어 합성

**Z-Order 정렬**:
| Z-Order | 레이어 | 내용 |
|---------|--------|------|
| 0 | 배경 | 용지 배경, 그림자, 테두리 |
| 100 | TextLayer | Document 텍스트 (Run) |
| 200 | HandwritingLayer | DrawingElement, 실시간 Stroke |
| 1000+ | 커서 | 최상위 (UI 레이어) |

**합성 프로세스** (CompositeRenderer):
1. `layerManager.getVisibleLayers()`로 가시 레이어 조회 (Z-Order 정렬)
2. 각 레이어 순회하며 `layer.render(canvas, viewport, dpi)`
3. Canvas 상태 보존 (`save()/restore()`)
4. 에러 격리 (한 레이어 실패 시 다른 레이어 계속)

---

## 5. 성능 최적화

### 5.1 Baseline 캐싱

**목적**: Paragraph의 baseline Y 좌표 중복 계산 방지

**구현**:
```kotlin
private val baselineCache = mutableMapOf<Paragraph, Float>()

// renderParagraph()에서 캐싱
baselineCache[paragraph] = baselineY

// getCursorScreenPosition()에서 재사용
fun getBaselineY(paragraph: Paragraph): Float? = baselineCache[paragraph]
```

**무효화 시점**:
- `invalidate(paragraph)`: 해당 Paragraph 캐시 제거
- `invalidateAll()`: 전체 캐시 초기화

**계산 방식** (FontMetrics 기반):
```kotlin
val fontMetrics = textRenderer.getFontMetrics(firstRun.format)
val baselineY = topY + abs(fontMetrics.ascent)
```

### 5.2 Paint 풀링/재사용

**목적**: GC 압박 제거, 렌더링 성능 향상 (DOCUNOTE-69)

**구현**: `PaintPool` 클래스 (presentation/layout)
```kotlin
val paint = paintPool.acquirePaint(run.format)
```

**효과**:
- GC 압박 100% 제거
- CPU 시간 90% 감소 (Paint 생성 오버헤드)

### 5.3 DPI 캐싱

**목적**: 반복적인 DPI 계산 제거

**구현**:
```kotlin
private val actualDPI: Float by lazy {
    (positionCalculator as? PositionCalculatorImpl)?.getDPI()
        ?: CoordinateSystem.DEFAULT_DPI
}
```

**사용처**: EMU ↔ Pixel 변환 시 모든 곳에서 동일한 값 사용

### 5.4 뷰포트 기반 렌더링

**목적**: 화면에 보이는 콘텐츠만 렌더링

**구현** (ViewportManager):
```kotlin
fun getVisibleParagraphs(document, getParagraphBounds): List<Paragraph> {
    return document.sections.flatMap { section ->
        section.paragraphs.filter { paragraph ->
            val bounds = getParagraphBounds(paragraph)
            !bounds.isEmpty() && isVisible(bounds)
        }
    }
}

fun isVisible(bounds: RectEMU): Boolean {
    // EMU → Pixel 변환 후 Rect.intersects() 검사
}
```

**복잡도**: O(n) 순차 탐색 (Phase 3에서 R-Tree로 O(log n) 최적화 계획)

### 5.5 선택 좌표 캐싱

**목적**: 선택 영역 좌표 중복 계산 방지

**구현** (SelectionRenderer):
```kotlin
private var cachedSelection: Selection? = null
private var cachedRect: RectF? = null

// selection == cachedSelection 이면 cachedRect 재사용
```

---

## 6. 데이터 흐름

### 6.1 렌더링 파이프라인 흐름

```mermaid
sequenceDiagram
    participant View as MainEditorView
    participant Pipeline as RenderingPipeline
    participant VM as ViewportManager
    participant TR as TextRenderer
    participant SR as SelectionRenderer
    participant HR as HandwritingRenderer

    View->>Pipeline: renderDocumentOnly(canvas, document, ...)

    Pipeline->>Pipeline: renderPageBackground(canvas)

    Pipeline->>VM: getVisibleParagraphs(document, bounds)
    VM-->>Pipeline: visibleParagraphs

    loop 각 Paragraph
        Pipeline->>Pipeline: calculateBaselineY(paragraph, bounds)
        Pipeline->>Pipeline: baselineCache[paragraph] = baselineY
        Pipeline->>TR: renderRun(canvas, run, x, baselineY)
        TR->>TR: paintPool.acquirePaint(format)
        TR->>TR: canvas.drawText(text, x, y, paint)
    end

    Pipeline->>HR: renderDrawingElement(canvas, element)

    alt 선택 영역 존재
        Pipeline->>SR: renderSelection(canvas, selection, baselineY)
        SR->>SR: calculateSelectionRect()
        SR->>SR: canvas.drawRect(rect, highlightPaint)
    end

    Pipeline->>Pipeline: renderCache.clear()
```

### 6.2 캐시 갱신 흐름

```mermaid
flowchart TD
    subgraph Triggers["무효화 트리거"]
        T1[텍스트 변경]
        T2[서식 변경]
        T3[스크롤/줌]
        T4[화면 회전]
        T5[뷰포트 변경]
    end

    subgraph Invalidation["무효화 처리"]
        I1[invalidate<br/>paragraph]
        I2[invalidateAll]
    end

    subgraph CacheUpdate["캐시 갱신"]
        C1[baselineCache.remove]
        C2[baselineCache.clear]
        C3[renderCache.invalidate]
        C4[renderCache.invalidateAll]
        C5[selectionRenderer.clearCache]
    end

    subgraph LayerInvalidation["레이어 무효화"]
        L1[layerManager.invalidateLayer]
        L2[layerManager.invalidateAll]
    end

    T1 --> I1
    T2 --> I1
    T3 --> I2
    T4 --> I2
    T5 --> I2

    I1 --> C1
    I1 --> C3
    I1 --> L1

    I2 --> C2
    I2 --> C4
    I2 --> C5
    I2 --> L2
```

---

## 7. 핵심 인터페이스

### 7.1 주요 public 메서드

**RenderingPipeline**:

| 메서드 | 설명 | 파라미터 |
|--------|------|----------|
| `renderDocumentOnly()` | Document 텍스트만 렌더링 (커서 제외) | canvas, document, getParagraphBounds, selection?, composingText, composingPosition |
| `renderParagraph()` | 단일 Paragraph 렌더링 | canvas, paragraph, bounds → Float (baselineY) |
| `calculateBaselineY()` | Baseline Y 좌표 계산 | paragraph, bounds → Float |
| `getBaselineY()` | 캐시된 Baseline 조회 | paragraph → Float? |
| `invalidate()` | 특정 Paragraph 무효화 | paragraph |
| `invalidateAll()` | 전체 무효화 | - |
| `updateViewport()` | 뷰포트 업데이트 | viewport: Rect |
| `startCursorBlink()` | 깜박임 시작 | - |
| `stopCursorBlink()` | 깜박임 중지 | - |
| `showCursorImmediately()` | 커서 즉시 표시 | - |
| `cleanup()` | 리소스 정리 | - |

**TextRenderer**:

| 메서드 | 설명 | 파라미터 |
|--------|------|----------|
| `renderRun()` | Run 텍스트 렌더링 | canvas, run, x, y |
| `measureText()` | 텍스트 크기 측정 (EMU) | run, dpi → SizeEMU |
| `measureHeightPixel()` | 높이 측정 (픽셀) | run → Float |
| `measureWidthPixel()` | 너비 측정 (픽셀) | run, text → Float |
| `renderComposingText()` | Composing 텍스트 렌더링 | canvas, text, format, x, y, showUnderline |
| `getFontMetrics()` | FontMetrics 조회 | format → FontMetrics |

**Layer 인터페이스**:

| 메서드 | 설명 |
|--------|------|
| `render()` | 레이어 콘텐츠 렌더링 |
| `invalidate()` | 레이어 무효화 |
| `cleanup()` | 리소스 정리 |

### 7.2 콜백/이벤트

**CursorBlinkListener** (Phase 2+):
```kotlin
interface CursorBlinkListener {
    fun onCursorBlink(visible: Boolean)
}
```

---

## 8. 의존성

### 8.1 내부 의존성

| 의존 대상 | 사용 목적 |
|----------|----------|
| **Layout Module** | PositionCalculator (좌표 변환), CoordinateSystem (EMU ↔ Pixel), TextMeasurement |
| **Domain Layer** | Document, Paragraph, Run, TextFormat, Selection, DrawingElement, Stroke |
| **Handwriting Module** | HandwritingRenderer, StrokeEngine |
| **Application Layer** | DocumentManager, CursorViewModel, ParagraphViewModel |
| **Presentation/Layout** | PaintPool, AndroidTextMeasurement |

### 8.2 외부 의존성 (Android Framework)

| 의존성 | 사용 목적 |
|--------|----------|
| `android.graphics.Canvas` | 2D 그래픽 렌더링 |
| `android.graphics.Paint` | 텍스트/도형 스타일링 |
| `android.graphics.Path` | 벡터 드로잉 (손글씨) |
| `android.graphics.Rect` / `RectF` | 영역 정의 및 교차 검사 |
| `android.graphics.Typeface` | 폰트 로딩 |
| `android.graphics.Color` | 색상 처리 |
| `android.animation.ValueAnimator` | 커서 깜박임 애니메이션 |
| `android.util.Log` | 로깅 |
| `android.content.Context` | DPI 조회 |

---

## 9. 설계 결정

### 9.1 주요 결정 및 근거

#### 결정 1: Baseline 캐싱 방식

**결정**: HashMap 기반 Paragraph → Float 매핑

**근거**:
- Composing Text 렌더링 시 renderParagraph()와 정확히 동일한 baseline 필요
- 커서 위치 계산과 일관성 보장
- O(1) 조회 성능

**Trade-offs**:
- 메모리 사용량 증가 (Paragraph당 Float)
- Paragraph 무효화 시 캐시 동기화 필요

#### 결정 2: PaintPool을 통한 Paint 재사용

**결정**: TextFormat 기반 Paint 풀링 (DOCUNOTE-69)

**근거**:
- Paint 생성은 비싼 연산 (GC 압박)
- 동일 서식의 Paint는 재사용 가능
- 90% CPU 시간 절감

**구현**: `paintPool.acquirePaint(format)` → 캐시된 Paint 반환 또는 생성

#### 결정 3: Layer 인터페이스 기반 확장성

**결정**: Layer 인터페이스로 레이어 추상화

**근거**:
- OCP (Open/Closed Principle) 준수
- Phase 3+에서 ShapeLayer, ImageLayer, FormulaLayer 추가 용이
- Z-Order 기반 정렬로 렌더링 순서 관리

**구현**:
- `Layer` 인터페이스: id, zOrder, isVisible, render(), invalidate(), cleanup()
- `LayerManager`: 레이어 생명주기 관리
- `CompositeRenderer`: Z-Order 순서로 합성

#### 결정 4: Factory 패턴으로 의존성 주입

**결정**: RenderingPipelineFactory로 DI 컨테이너 역할

**근거**:
- 공유 객체 (ViewportManager, RenderCache, PaintPool) 단일 인스턴스 보장
- 생명주기 관리 (create → cleanup)
- ISP 준수: 필요한 의존성만 주입

**Phase 3+**: Hilt/Koin 통합 계획

#### 결정 5: 뷰포트 기반 순차 탐색

**결정**: O(n) 순차 탐색으로 가시 Paragraph 조회

**근거**:
- MVP 단순성 우선
- 대부분의 문서 크기에서 충분한 성능
- 구현 복잡도 최소화

**Phase 3 최적화**: R-Tree 공간 인덱싱으로 O(log n)

#### 결정 6: True Inline Composing Text 방식

**결정**: Paragraph에 임시 Run 주입하여 렌더링 (DOCUNOTE-88 Stage 70)

**근거**:
- Baseline 재사용으로 정확도 100%
- Anchor 불필요 (즉시 렌더링)
- 기존 renderParagraph() 로직 재사용

---

## 10. 현재 상태 및 제약사항

### 10.1 구현 완료 기능

**Phase 1 (MVP) - 완료**:
- 기본 텍스트 렌더링 (Run 단위)
- 용지 배경 렌더링 (그림자, 테두리)
- 기본 커서 렌더링 및 깜박임
- 뷰포트 기반 부분 렌더링
- Baseline 캐싱

**Phase 2 - 완료**:
- 손글씨 레이어 렌더링 (DrawingElement)
- 선택 영역 하이라이트 렌더링
- Composing Text 인라인 렌더링
- PaintPool을 통한 Paint 재사용 (DOCUNOTE-69)

**Phase 3 부분 - 완료**:
- LayerManager, CompositeRenderer 기본 구조
- TextLayer, HandwritingLayer 구현
- RenderingPipelineFactory

### 10.2 성능 목표 달성 현황

| 지표 | Phase 1 목표 | Phase 2 목표 | Phase 2.5 목표 | 현재 상태 |
|------|-------------|-------------|---------------|----------|
| **렌더링 FPS** | 30Hz+ | 60Hz | 120Hz 검증 | 60Hz (Phase 2 달성) |
| **프레임 시간** | <33ms | <16ms | <8.3ms | <16ms |
| **GC 압박** | - | 최소화 | 제거 | 제거 (PaintPool) |

### 10.3 알려진 제약사항

**현재 제약**:
- **120Hz 미달성**: 현재 60Hz, Phase 2.5에서 검증 예정
- **순차 탐색**: O(n) 복잡도, 대용량 문서에서 성능 저하 가능
- **Bitmap 캐싱 미구현**: Phase 3에서 추가 예정
- **더블 버퍼링 미구현**: Phase 3에서 추가 예정
- **Hardware acceleration 미구현**: Phase 3에서 추가 예정

**Phase 3 계획**:
- R-Tree 공간 인덱싱
- Bitmap 캐싱 (Paragraph 단위)
- 더블 버퍼링
- Hardware acceleration (RenderScript/Vulkan)

**Out of Scope (v0.x)**:
- 도형 레이어 (ShapeLayer)
- 이미지 레이어 (ImageLayer)
- 수식 레이어 (FormulaLayer)
- GPU 텍스처 캐싱
- 디스크 캐싱

---

## 11. 관련 문서

### 상위 문서
- [Master HLD v1.0](/Docs/HLD/Master/docunote-master-hld-v1.0): 전체 시스템 아키텍처

### 관련 Module HLD
- [Text Editor Module HLD v1.0](/Docs/HLD/Modules/Text_Editor/text-editor-module-hld-v1.0): 텍스트 편집 모듈
- [Layout Module HLD v1.0](/Docs/HLD/Modules/Layout/layout-module-hld-v1.0): 레이아웃 계산
- [Handwriting Module HLD v1.0](/Docs/HLD/Modules/Handwriting/handwriting-module-hld-v1.0): 손글씨 입력
- [Document Management Module HLD v1.0](/Docs/HLD/Modules/Document_Management/document-management-module-hld-v1.0): 파일 I/O
- [UI Module HLD v1.0](/Docs/HLD/Modules/UI/ui-module-hld-v1.0): 사용자 인터페이스

### 참조 표준
- ISO/IEC 29500 (Office Open XML)
- Material Design 3 Guidelines

### 코드 경로
- `presentation/rendering/` - 렌더링 핵심 로직
- `presentation/rendering/cache/` - RenderCache
- `presentation/rendering/factory/` - RenderingPipelineFactory
- `presentation/rendering/layer/` - Layer 시스템
- `presentation/layout/PaintPool.kt` - Paint 풀링
- `presentation/handwriting/rendering/` - HandwritingRenderer
