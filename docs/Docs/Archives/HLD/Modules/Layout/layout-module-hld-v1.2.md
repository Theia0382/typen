# Layout Module - High-Level Design (HLD)

## 1. 문서 정보

| 항목 | 내용 |
|------|------|
| **모듈명** | Layout Module |
| **버전** | v1.2 |
| **작성일** | 2026-03-19 |
| **작성자** | Claude (design-architect) |
| **Phase** | MVP Phase 2.5+ |

### 변경 이력

| 버전 | 날짜 | 변경 내용 |
|------|------|----------|
| v1.0 | 2025-11-22 | 초기 버전 - 코드베이스 역설계 기반 작성 |
| v1.1 | 2025-12-22 | DOCUNOTE-101: 줌/패닝, 페이지 경계 처리 추가 |
| v1.2 | 2026-03-19 | DOCUNOTE-111: 파일 조직 정돈 반영, PointEMU 타입 추가 예정 반영, 좌표 타입 매트릭스 정의 |

---

## 2. 모듈 개요

### 2.1 목적 및 책임

Layout Module은 **문서 요소의 화면 배치, 좌표 변환, 줌/패닝 Transform**을 담당합니다.

**핵심 책임**:
1. **좌표계 변환**: EMU (English Metric Unit) <-> Pixel 상호 변환
2. **레이아웃 계산**: Document 구조의 화면 배치 계산 (Paragraph bounds)
3. **Hit Test**: 화면 터치 좌표 -> 문서 구조 (Section, Paragraph, Run) 매핑
4. **위치 계산**: 커서, 선택 영역의 화면 좌표 계산
5. **Transform 관리** (v1.1): 줌/패닝 상태 관리 및 좌표 변환 적용
6. **페이지 모델** (v1.1): 다중 페이지 레이아웃 및 페이지 경계 처리
7. **좌표 타입 Shared Kernel** (v1.2 신규): 모든 모듈이 공유하는 좌표 타입의 단일 정의처 (DDD Shared Kernel)

**Clean Architecture 준수**:
- Domain Layer에 위치
- Android Framework 의존성 제거 (ITextMeasurement 인터페이스 사용)
- 플랫폼 독립적 데이터 타입 사용 (Point2D, Rectangle2D)

### 2.2 범위

**포함**:
- EMU/Pixel/Point/cm 단위 변환
- Paragraph bounds 계산 및 캐싱
- Hit test (화면 좌표 -> 문서 위치)
- Viewport 상태 관리
- 좌표 검증 (CoordinateValidator)
- 문서 높이 계산
- **줌/패닝 Transform 관리** (v1.1)
- **페이지 정보 관리** (v1.1)
- **다중 페이지 레이아웃** (v1.1)
- **좌표 타입 정의 및 공유** (v1.2 신규): PointEMU, RectEMU, Point2D, Rectangle2D 등 좌표 타입의 Shared Kernel

**제외**:
- 텍스트 렌더링 (Rendering Module 담당)
- 텍스트 편집 로직 (Text Editor Module 담당)
- 파일 I/O (Document Management Module 담당)
- 손글씨 처리 (Handwriting Module 담당)
- 제스처 인식 (Presentation Layer 담당)

---

## 3. 아키텍처

### 3.1 컴포넌트 구조 (v1.2 업데이트)

```mermaid
graph TB
    subgraph "Layout Module"
        subgraph "Core Components"
            CS[CoordinateSystem]
            PC[PositionCalculator - Interface]
            PCI[PositionCalculatorImpl]
            LE[LayoutEngine - Interface]
            LEI2[LayoutEngineImpl]
            CV[CoordinateValidator]
        end

        subgraph "Transform Components"
            TS[TransformState]
        end

        subgraph "Data Models - Shared Kernel (v1.2)"
            subgraph "EMU 좌표계 (Int)"
                PE[PointEMU - v1.2 신규]
                RE[RectEMU]
            end
            subgraph "Pixel 좌표계 (Float)"
                P2D[Point2D]
                R2D[Rectangle2D]
            end
            subgraph "Document Position"
                DP[DocumentPosition]
                DC[DocumentCoordinate]
                SC[ScreenCoordinate]
            end
            VS[ViewportState]
            HTR[HitTestResult]
            PI[PageInfo]
            PIP[ParagraphInPage]
        end

        subgraph "Interfaces"
            ITM[ITextMeasurement]
        end

        subgraph "Constants"
            LC[LayoutConstants]
        end
    end

    PC <|.. PCI
    LE <|.. LEI2
    PCI --> CS
    PCI --> CV
    PCI --> ITM
    PCI --> TS
    LEI2 --> CS
    LEI2 --> LC

    PCI --> DP
    PCI --> DC
    PCI --> SC
    PCI --> RE
    PCI --> P2D
    PCI --> R2D
    PCI --> VS
    PCI --> HTR

    LEI2 --> RE
    LEI2 --> PI
    LEI2 --> PIP
```

### 3.2 핵심 클래스/인터페이스 (v1.2 업데이트)

| 클래스/인터페이스 | 유형 | 파일 | 책임 | 상태 |
|------------------|------|------|------|------|
| **CoordinateSystem** | Object | `CoordinateSystem.kt` | EMU <-> Pixel/Point/cm 단위 변환 | 기존 |
| **PositionCalculator** | Interface | `PositionCalculator.kt` | 좌표 변환 및 Hit Test 인터페이스 | 확장 |
| **PositionCalculatorImpl** | Class | `PositionCalculatorImpl.kt` | PositionCalculator 구현체 (Transform 지원) | **v1.2 파일 분리** |
| **LayoutEngine** | Interface | `LayoutEngine.kt` | 레이아웃 계산 인터페이스 (페이지 모델 추가) | 확장 |
| **LayoutEngineImpl** | Class | `LayoutEngineImpl.kt` | LayoutEngine 구현체 | 확장 |
| **CoordinateValidator** | Object | `CoordinateValidator.kt` | 좌표 검증 유틸리티 | 기존 |
| **ITextMeasurement** | Interface | `ITextMeasurement.kt` | 텍스트 측정 추상화 (Clean Architecture) | 기존 |
| **HitTestResult** | Sealed Class | `HitTestResult.kt` | Hit Test 결과 타입 | 기존 |
| **LayoutConstants** | Object | `LayoutConstants.kt` | 레이아웃 관련 상수 | 기존 |
| **TransformState** | Data Class | `TransformState.kt` | 줌/패닝 상태 (Immutable) | v1.1 |
| **DocumentPosition** | Data Class | `model/DocumentPosition.kt` | 문서 내 논리적 위치 | **v1.2 파일 분리** |
| **DocumentCoordinate** | Data Class | `model/DocumentCoordinate.kt` | EMU 좌표계 문서 좌표 | **v1.2 파일 분리** |
| **ScreenCoordinate** | Data Class | `model/ScreenCoordinate.kt` | 화면 픽셀 좌표 | **v1.2 파일 분리** |
| **RectEMU** | Data Class | `model/RectEMU.kt` | EMU 좌표계 사각형 영역 | **v1.2 파일 분리** |
| **PointEMU** | Data Class | `model/PointEMU.kt` | EMU 좌표계 점 | **v1.2 신규 (예정)** |
| **Point2D** | Data Class | `model/Point2D.kt` | 플랫폼 독립적 픽셀 좌표 점 | 기존 |
| **Rectangle2D** | Data Class | `model/Rectangle2D.kt` | 플랫폼 독립적 픽셀 좌표 사각형 | 기존 |
| **PageInfo** | Data Class | `model/PageInfo.kt` | 페이지 메타데이터 | v1.1 |
| **ParagraphInPage** | Data Class | `model/PageInfo.kt` (동일 파일) | 페이지 내 Paragraph 정보 | v1.1 |

### 3.3 클래스 다이어그램

```mermaid
classDiagram
    class CoordinateSystem {
        <<object>>
        +EMU_PER_INCH: Int
        +EMU_PER_CM: Int
        +EMU_PER_PT: Int
        +POINTS_PER_INCH: Float
        +DEFAULT_DPI: Float
        +pixelToEMU(pixel: Float, dpi: Float): Int
        +emuToPixel(emu: Int, dpi: Float): Float
        +pointToEMU(point: Float): Int
        +emuToPoint(emu: Int): Float
        +cmToEMU(cm: Float): Int
        +emuToCm(emu: Int): Float
        +pointsToPixels(points: Float, dpi: Float): Float
    }

    class PositionCalculator {
        <<interface>>
        +screenToDocumentEMU(screenX: Float, screenY: Float): DocumentCoordinate
        +documentToScreenPixel(emuX: Int, emuY: Int): ScreenCoordinate
        +hitTest(screenX: Float, screenY: Float, viewportState: ViewportState, isContentCoordinate: Boolean): HitTestResult
        +getParagraphScreenPosition(paragraphBounds: RectEMU, viewportState: ViewportState): Point2D
        +documentToScreenRect(rect: RectEMU): Rectangle2D
        +calculateRect(position: DocumentPosition): Rectangle2D
        +calculateCursorRect(position: DocumentPosition): Rectangle2D
        +screenToContentWithTransform(screenX: Float, screenY: Float, transformState: TransformState): Point2D
        +contentToScreenWithTransform(contentX: Float, contentY: Float, transformState: TransformState): Point2D
        +documentToScreenPixelWithTransform(emuX: Int, emuY: Int, transformState: TransformState): ScreenCoordinate
        +screenToDocumentEMUWithTransform(screenX: Float, screenY: Float, transformState: TransformState): DocumentCoordinate
    }

    class PositionCalculatorImpl {
        -document: Document
        -screenDensity: Float
        -textMeasurement: ITextMeasurement
        -logger: Logger
        -zoomLevel: Float
        -screenWidth: Float
        -screenHeight: Float
        +setScreenSize(width: Float, height: Float)
        +getDPI(): Float
        -findSectionAt(emuY: Int): Section?
        -findParagraphAt(section: Section, globalEmuY: Int): Paragraph?
        -findRunAt(paragraph: Paragraph, screenX: Float, viewportState: ViewportState): Pair~Run, Float~?
        -getOffsetInRun(run: Run, screenX: Float, runStartX: Float): Int
        -getParagraphBoundsDirectly(paragraph: Paragraph): RectEMU
        -measureRunWidth(run: Run): Float
        -screenToContentCoordinatesStateless(screenX: Float, screenY: Float, viewportState: ViewportState): Pair~Float, Float~
    }

    class LayoutEngine {
        <<interface>>
        +calculateLayout(document: Document)
        +invalidate(paragraph: Paragraph)
        +getParagraphBounds(paragraph: Paragraph): RectEMU
        +isLayoutValid(): Boolean
        +getDocumentHeight(): Int
        +getSelectionBounds(paragraph: Paragraph, startOffset: Int, endOffset: Int): RectEMU?
        +getPageCount(): Int
        +getPageInfo(pageNumber: Int): PageInfo?
        +getPageNumberAt(documentY: Int): Int
        +getVisiblePages(viewportState: ViewportState): List~Int~
    }

    class LayoutEngineImpl {
        -textRenderer: TextRenderer?
        -defaultDpi: Float
        -layoutCache: MutableMap~String, RectEMU~
        -layoutValid: Boolean
        -pageInfoCache: MutableList~PageInfo~
        -estimateParagraphHeight(paragraph: Paragraph): Int
        -pixelsToEMU(pixels: Float): Int
        -getDPI(): Float
        -calculatePageLayout(document: Document)
    }

    class TransformState {
        <<data class>>
        +scale: Float
        +offsetX: Float
        +offsetY: Float
        +pivotX: Float
        +pivotY: Float
        +IDENTITY: TransformState$
        +MIN_SCALE: Float$
        +MAX_SCALE: Float$
        +DEFAULT_SCALE: Float$
        +zoom(factor: Float, pivotX: Float, pivotY: Float): TransformState
        +pan(deltaX: Float, deltaY: Float): TransformState
        +reset(): TransformState
    }

    class CoordinateValidator {
        <<object>>
        +MAX_SCREEN_DIMENSION: Float
        +MAX_EMU_COORDINATE: Int
        +MIN_DPI: Float
        +MAX_DPI: Float
        +requireValidScreenCoordinate(value: Float, name: String)
        +requireValidEMU(value: Int, name: String)
        +requireValidDPI(dpi: Float, name: String): Float
    }

    class ITextMeasurement {
        <<interface>>
        +measureTextWidth(format: TextFormat, text: String): Float
        +getTextHeight(format: TextFormat): Float
        +measureTextWidth(format: TextFormat, text: String, start: Int, end: Int): Float
    }

    class HitTestResult {
        <<sealed>>
        +isSuccess(): Boolean
        +toDocumentPositionOrNull(): DocumentPosition?
    }

    class Success {
        +section: Section
        +paragraph: Paragraph
        +run: Run?
        +localOffset: Int
    }

    class OutOfBounds {
        +clickedPoint: Point2D
    }

    class NoParagraphFound {
        +section: Section?
    }

    class NoRunFound {
        +paragraph: Paragraph
    }

    PositionCalculator <|.. PositionCalculatorImpl
    LayoutEngine <|.. LayoutEngineImpl
    HitTestResult <|-- Success
    HitTestResult <|-- OutOfBounds
    HitTestResult <|-- NoParagraphFound
    HitTestResult <|-- NoRunFound

    PositionCalculatorImpl --> CoordinateSystem
    PositionCalculatorImpl --> CoordinateValidator
    PositionCalculatorImpl --> ITextMeasurement
    PositionCalculatorImpl --> TransformState
    LayoutEngineImpl --> CoordinateSystem
```

### 3.4 데이터 모델 클래스 다이어그램

```mermaid
classDiagram
    class DocumentPosition {
        +section: Section
        +paragraph: Paragraph
        +run: Run?
        +offset: Int
        +isValid(): Boolean
        +isAtParagraphStart(): Boolean
        +empty(section: Section, paragraph: Paragraph): DocumentPosition$
    }

    class DocumentCoordinate {
        +section: Section
        +paragraph: Paragraph
        +x_EMU: Int
        +y_EMU: Int
        +distanceTo(other: DocumentCoordinate): Float
    }

    class ScreenCoordinate {
        +x: Float
        +y: Float
        +distanceTo(other: ScreenCoordinate): Float
        +isWithinBounds(width: Float, height: Float): Boolean
    }

    class PointEMU {
        <<data class>>
        +x: Int
        +y: Int
        +distanceTo(other: PointEMU): Float
        +offset(dx: Int, dy: Int): PointEMU
        +ORIGIN: PointEMU$
    }

    class RectEMU {
        +left: Int
        +top: Int
        +right: Int
        +bottom: Int
        +width: Int
        +height: Int
        +centerX: Int
        +centerY: Int
        +contains(x: Int, y: Int): Boolean
        +intersects(other: RectEMU): Boolean
        +isEmpty(): Boolean
        +validate()
        +isValid(): Boolean
        +expand(delta: Int): RectEMU
        +intersect(other: RectEMU): RectEMU
        +empty(): RectEMU$
        +fromDimensions(left: Int, top: Int, width: Int, height: Int): RectEMU$
    }

    class Point2D {
        +x: Float
        +y: Float
        +ORIGIN: Point2D$
        +from(point: PointF): Point2D$
        +toAndroidPointF(): PointF
        +distanceTo(other: Point2D): Float
        +offset(dx: Float, dy: Float): Point2D
    }

    class Rectangle2D {
        +left: Float
        +top: Float
        +right: Float
        +bottom: Float
        +width: Float
        +height: Float
        +centerX: Float
        +centerY: Float
        +center: Point2D
        +EMPTY: Rectangle2D$
        +from(rect: RectF): Rectangle2D$
        +isEmpty(): Boolean
        +contains(x: Float, y: Float): Boolean
        +toAndroidRectF(): RectF
        +offset(dx: Float, dy: Float): Rectangle2D
        +inset(dx: Float, dy: Float): Rectangle2D
    }

    class ViewportState {
        +viewport: Rectangle2D
        +dpi: Float
        +scale: Float
        +offsetX: Float
        +offsetY: Float
        +capturedAt: Long
        +getContentViewport(): Rectangle2D
    }

    class PageInfo {
        +pageNumber: Int
        +pageOffsetY: Int
        +pageHeight: Int
        +contentStartY: Int
        +contentEndY: Int
        +paragraphs: List~ParagraphInPage~
        +contentHeight: Int
        +pageBottomY: Int
        +containsY(documentY: Int): Boolean
        +containsContentY(documentY: Int): Boolean
        +toPageRelativeY(documentY: Int): Int
        +toDocumentY(pageRelativeY: Int): Int
        +getRemainingContentHeight(currentContentY: Int): Int
        +hasParagraphs: Boolean
        +firstParagraph: Paragraph?
        +lastParagraph: Paragraph?
    }

    class ParagraphInPage {
        +paragraph: Paragraph
        +startLine: Int
        +endLine: Int
        +boundsInPage: RectEMU
        +lineCount: Int
        +isFirstLine: Boolean
        +isCompleteParagraph: Boolean
    }

    note for PointEMU "v1.2 신규 (추가 예정)\nRectEMU의 점 대응 타입\nEMU 좌표계 완성"
    PointEMU .. RectEMU : EMU 좌표계 (Int)
    Point2D .. Rectangle2D : Pixel 좌표계 (Float)
```

### 3.5 좌표 타입 매트릭스 (v1.2 신규)

Layout Module은 좌표 타입의 **Shared Kernel** (DDD) 역할을 수행합니다. 모든 모듈이 공유하는 좌표 타입은 이 모듈에서 단일 정의됩니다.

| 좌표계 | 점 (Point) | 사각형 (Rect) | 기본 타입 | 용도 |
|--------|-----------|--------------|----------|------|
| **EMU** (문서 좌표) | `PointEMU` **(v1.2 신규)** | `RectEMU` | `Int` | .docx 표준, 디바이스 독립적 저장, 레이아웃 |
| **Pixel** (화면 좌표) | `Point2D` | `Rectangle2D` | `Float` | 화면 렌더링, 터치 이벤트, UI |

**Shared Kernel 원칙**:
- 좌표 타입은 `domain/layout/model/` 패키지에서만 정의
- 다른 모듈 (Handwriting, Rendering, Text Editor 등)은 이 타입을 참조만 함
- 좌표 타입 변경 시 모든 의존 모듈에 영향 -- 신중한 변경 필요
- `CoordinateSystem` 오브젝트가 EMU <-> Pixel 간 변환 공식 제공

**PointEMU 도입 근거**:
- RectEMU의 점 대응 타입 부재로 좌표 타입 체계 불완전
- 손글씨 스트로크 점, 도형 꼭짓점 등에서 EMU 단일 점 표현 필요
- `DocumentCoordinate`는 Section/Paragraph 컨텍스트를 포함하는 상위 개념이므로 순수 좌표 점과 역할 분리

### 3.6 좌표 공간 정의 (v1.1)



```
┌─────────────────────────────────────────────────────────────────┐
│                      좌표 공간 계층                               │
├─────────────────────────────────────────────────────────────────┤
│                                                                  │
│  Screen Space (화면 좌표)                                        │
│  ├── 원점: 화면 왼쪽 상단                                        │
│  ├── 단위: 픽셀 (Float)                                          │
│  ├── 용도: 터치 이벤트, Canvas 렌더링                            │
│  └── 예시: (100px, 200px)                                        │
│           │                                                      │
│           │ Transform 적용 (scale, offset)                       │
│           ↓                                                      │
│  Content Space (콘텐츠 좌표)                                     │
│  ├── 원점: 문서 첫 페이지 왼쪽 상단                              │
│  ├── 단위: 픽셀 (Float)                                          │
│  ├── 용도: 줌/패닝 후 실제 위치                                  │
│  └── 예시: scale=2, offset=(50, 100)                             │
│            Screen(100, 200) -> Content(100, 200)                 │
│           │                                                      │
│           │ DPI 변환                                             │
│           ↓                                                      │
│  Document Space (EMU 좌표)                                       │
│  ├── 원점: 문서 시작점                                           │
│  ├── 단위: EMU (Int, 1 inch = 914,400 EMU)                       │
│  ├── 용도: .docx 표준, 디바이스 독립적 저장                      │
│  └── 예시: (914400, 1828800) = (1 inch, 2 inches)                │
│                                                                  │
└─────────────────────────────────────────────────────────────────┘
```

---

## 4. 좌표계 시스템

### 4.1 좌표계 종류

| 좌표계 | 단위 | 원점 | 용도 |
|--------|------|------|------|
| **EMU (English Metric Unit)** | Int | 문서 좌측 상단 | 문서 내부 좌표, .docx 표준 |
| **Screen Pixel** | Float | 화면 좌측 상단 | 화면 렌더링, 터치 이벤트 |
| **Content Pixel** (v1.1) | Float | 문서 좌측 상단 | 줌/패닝 후 콘텐츠 위치 |
| **Point (pt)** | Float | - | 폰트 크기, 줄 간격 |
| **Centimeter (cm)** | Float | - | 페이지 여백, 크기 |

### 4.2 EMU 표준 상수 (ISO/IEC 29500)

```kotlin
// CoordinateSystem.kt
const val EMU_PER_INCH: Int = 914_400   // 1 inch = 914,400 EMU
const val EMU_PER_CM: Int = 360_000     // 1 cm = 360,000 EMU
const val EMU_PER_PT: Int = 12_700      // 1 point = 12,700 EMU
const val POINTS_PER_INCH = 72f         // 1 inch = 72 points (Adobe/DTP 표준)
const val DEFAULT_DPI: Float = 160f     // Android 기본 DPI
```

### 4.3 좌표 변환 로직

```mermaid
graph LR
    subgraph "Document Space"
        EMU[EMU 좌표]
    end

    subgraph "Intermediate"
        PT[Points]
        CM[Centimeters]
    end

    subgraph "Screen Space"
        PX[Pixels]
        CONTENT[Content Pixels]
    end

    EMU -->|"emuToPixel()"| CONTENT
    CONTENT -->|"pixelToEMU()"| EMU

    EMU -->|"emuToPoint()"| PT
    PT -->|"pointToEMU()"| EMU

    EMU -->|"emuToCm()"| CM
    CM -->|"cmToEMU()"| EMU

    PT -->|"pointsToPixels()"| CONTENT

    CONTENT -->|"applyTransform()"| PX
    PX -->|"reverseTransform()"| CONTENT
```

**기본 변환 공식**:

1. **Pixel → EMU**:
   ```
   EMU = pixel × (EMU_PER_INCH / DPI)
   ```

2. **EMU → Pixel**:
   ```
   pixel = EMU × (DPI / EMU_PER_INCH)
   ```

3. **Point → EMU**:
   ```
   EMU = point × EMU_PER_PT
   ```

4. **Point → Pixel**:
   ```
   pixel = point × (DPI / POINTS_PER_INCH)
   ```

**v1.1 Transform 적용 공식**:

5. **Content → Screen (Transform 적용)**:
   ```
   screenX = (contentX - offsetX) × scale
   screenY = (contentY - offsetY) × scale
   ```

6. **Screen → Content (역Transform)**:
   ```
   contentX = screenX / scale + offsetX
   contentY = screenY / scale + offsetY
   ```

### 4.4 ISO/IEC 29500 매핑 (v1.2 업데이트)

| Docunote 타입 | .docx 표준 | 설명 |
|---------------|-----------|------|
| `PointEMU` **(v1.2)** | DrawingML Point (a:off, a:chOff) | EMU 단위 점 좌표 |
| `RectEMU` | DrawingML Extent (a:ext, a:chExt) | 요소 경계 영역 |
| `DocumentCoordinate` | DrawingML Position + 문서 컨텍스트 | 절대 위치 + Section/Paragraph |
| `Point` | Measurement | 타이포그래피 단위 |

---

## 5. 데이터 흐름

### 5.1 레이아웃 계산 흐름

```mermaid
sequenceDiagram
    participant Client
    participant LE as LayoutEngine
    participant Cache as layoutCache
    participant CS as CoordinateSystem
    participant PI as PageInfo Cache

    Client->>LE: calculateLayout(document)
    LE->>Cache: clear()
    LE->>PI: clear()

    loop Each Section
        LE->>LE: initPage(section)
        loop Each Paragraph
            LE->>CS: pointToEMU(fontSize)
            CS-->>LE: heightEMU
            LE->>LE: estimateParagraphHeight()

            alt Paragraph exceeds page boundary
                LE->>PI: saveCurrentPage()
                LE->>LE: startNewPage()
            end

            LE->>LE: Calculate RectEMU bounds
            LE->>Cache: store(paragraph.id, bounds)
            LE->>PI: addParagraphToPage()
        end
        LE->>PI: saveLastPage()
    end

    LE-->>Client: Layout complete (layoutValid = true)

    Note over Client,Cache: 이후 getParagraphBounds() 호출 시 캐시에서 조회
```

### 5.2 Hit Test 흐름 (v1.1 업데이트)

```mermaid
sequenceDiagram
    participant UI as UI Layer
    participant PC as PositionCalculator
    participant TS as TransformState
    participant CV as CoordinateValidator
    participant CS as CoordinateSystem
    participant TM as ITextMeasurement

    UI->>PC: hitTest(screenX, screenY, viewportState)

    PC->>CV: requireValidScreenCoordinate(screenX)
    PC->>CV: requireValidScreenCoordinate(screenY)

    PC->>TS: reverseTransform(screenX, screenY)
    TS-->>PC: contentX, contentY

    PC->>CS: pixelToEMU(contentX, dpi)
    PC->>CS: pixelToEMU(contentY, dpi)

    PC->>PC: findSectionAt(emuY)
    alt Section not found
        PC-->>UI: HitTestResult.NoParagraphFound
    end

    PC->>PC: findParagraphAt(section, emuY)
    alt Paragraph not found
        PC-->>UI: HitTestResult.NoParagraphFound
    end

    PC->>PC: findRunAt(paragraph, screenX)
    PC->>TM: measureTextWidth(run.format, text)

    alt Run not found
        PC-->>UI: HitTestResult.NoRunFound
    end

    PC->>PC: getOffsetInRun(run, screenX)
    PC->>TM: measureTextWidth(format, text, 0, i)

    PC-->>UI: HitTestResult.Success(section, paragraph, run, offset)
```

### 5.3 좌표 변환 흐름 (v1.1 업데이트)

```mermaid
graph TB
    subgraph "Input"
        Touch[Touch Event<br/>screenX, screenY]
        DocPos[Document Position<br/>paragraph, run, offset]
    end

    subgraph "Transform Layer - v1.1"
        RT[reverseTransform]
        AT[applyTransform]
    end

    subgraph "PositionCalculator"
        S2D[screenToDocumentEMU]
        D2S[documentToScreenPixel]
        HT[hitTest]
        CR[calculateCursorRect]
        PSP[getParagraphScreenPosition]
    end

    subgraph "Output"
        DocCoord[DocumentCoordinate<br/>x_EMU, y_EMU]
        ScreenCoord[ScreenCoordinate<br/>x, y]
        HTResult[HitTestResult]
        Rect[Rectangle2D]
    end

    Touch --> RT --> S2D --> DocCoord
    Touch --> RT --> HT --> HTResult
    DocPos --> D2S --> AT --> ScreenCoord
    DocPos --> CR --> AT --> Rect
    DocPos --> PSP --> AT --> Rect
```

---

## 6. 핵심 인터페이스

### 6.1 PositionCalculator 주요 메서드 (v1.2 업데이트)

| 메서드 | 입력 | 출력 | 용도 | 상태 |
|--------|------|------|------|------|
| `screenToDocumentEMU` | screenX, screenY | DocumentCoordinate | 손글씨 입력 좌표 변환 | 기존 |
| `documentToScreenPixel` | emuX, emuY | ScreenCoordinate | 렌더링 좌표 변환 | 기존 |
| `hitTest` | screenX, screenY, viewportState, isContentCoordinate | HitTestResult | 터치 → 문서 위치 | 확장 |
| `getParagraphScreenPosition` | paragraphBounds, viewportState | Point2D | Paragraph 화면 위치 | 기존 |
| `documentToScreenRect` | RectEMU | Rectangle2D | 영역 좌표 변환 | 기존 |
| `calculateRect` | DocumentPosition | Rectangle2D | 선택 영역 계산 | 기존 |
| `calculateCursorRect` | DocumentPosition | Rectangle2D | 커서 위치 계산 | 기존 |
| `screenToContentWithTransform` | screenX, screenY, transformState | Point2D | Screen→Content 변환 | v1.1 |
| `contentToScreenWithTransform` | contentX, contentY, transformState | Point2D | Content→Screen 변환 | v1.1 |
| `documentToScreenPixelWithTransform` | emuX, emuY, transformState | ScreenCoordinate | EMU→Screen (Transform 적용) | v1.1 |
| `screenToDocumentEMUWithTransform` | screenX, screenY, transformState | DocumentCoordinate | Screen→EMU (Transform 적용) | v1.1 |

> **v1.2 참고**: v1.1에서 `documentToScreenPixel(emuX, emuY, transformState)` 오버로드로 설계되었으나, 실제 구현에서는 메서드명 충돌 방지를 위해 `WithTransform` 접미사가 붙은 별도 메서드명으로 구현됨.

### 6.2 LayoutEngine 주요 메서드

| 메서드 | 입력 | 출력 | 용도 | 상태 |
|--------|------|------|------|------|
| `calculateLayout` | Document | void | 전체 레이아웃 계산 | 기존 |
| `invalidate` | Paragraph | void | 레이아웃 무효화 | 기존 |
| `getParagraphBounds` | Paragraph | RectEMU | Paragraph 경계 조회 | 기존 |
| `isLayoutValid` | - | Boolean | 레이아웃 유효성 확인 | 기존 |
| `getDocumentHeight` | - | Int | 문서 전체 높이 (EMU) | 기존 |
| `getSelectionBounds` | paragraph, start, end | RectEMU? | 선택 영역 bounds | 기존 |
| `getPageCount` | - | Int | 전체 페이지 수 | **v1.1** |
| `getPageInfo` | pageNumber | PageInfo? | 페이지 정보 조회 | **v1.1** |
| `getPageNumberAt` | documentY | Int | Y좌표의 페이지 번호 | **v1.1** |
| `getVisiblePages` | viewportState | List<Int> | 가시 페이지 목록 | **v1.1** |

### 6.3 데이터 클래스

**DocumentPosition** - 문서 내 논리적 위치:
```kotlin
data class DocumentPosition(
    val section: Section,
    val paragraph: Paragraph,
    val run: Run?,
    val offset: Int
)
```

**DocumentCoordinate** - EMU 좌표:
```kotlin
data class DocumentCoordinate(
    val section: Section,
    val paragraph: Paragraph,
    val x_EMU: Int,
    val y_EMU: Int
)
```

**ScreenCoordinate** - 화면 픽셀 좌표:
```kotlin
data class ScreenCoordinate(
    val x: Float,
    val y: Float
)
```

**PointEMU** - EMU 좌표계 점 (v1.2 신규, 추가 예정):
```kotlin
data class PointEMU(
    val x: Int,    // X 좌표 (EMU)
    val y: Int     // Y 좌표 (EMU)
) {
    companion object {
        val ORIGIN = PointEMU(0, 0)
    }

    fun distanceTo(other: PointEMU): Float
    fun offset(dx: Int, dy: Int): PointEMU
}
```

**RectEMU** - EMU 좌표계 사각형:
```kotlin
@kotlinx.serialization.Serializable
data class RectEMU(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
)
```

**ViewportState** - Viewport 상태 스냅샷 (v1.1 확장):
```kotlin
data class ViewportState(
    val viewport: Rectangle2D,
    val dpi: Float,
    val scale: Float = 1.0f,           // v1.1 추가
    val offsetX: Float = 0f,           // v1.1 추가
    val offsetY: Float = 0f,           // v1.1 추가
    val capturedAt: Long
)
```

**TransformState** - 줌/패닝 상태 (v1.1 신규):
```kotlin
data class TransformState(
    val scale: Float = 1.0f,           // 줌 레벨 (0.25 ~ 4.0)
    val offsetX: Float = 0f,           // Content offset X (pixel)
    val offsetY: Float = 0f,           // Content offset Y (pixel)
    val pivotX: Float = 0f,            // 줌 중심점 X
    val pivotY: Float = 0f             // 줌 중심점 Y
) {
    companion object {
        val IDENTITY = TransformState()
        const val MIN_SCALE = 0.25f
        const val MAX_SCALE = 4.0f
        const val DEFAULT_SCALE = 1.0f
    }

    fun zoom(factor: Float, pivotX: Float, pivotY: Float): TransformState
    fun pan(deltaX: Float, deltaY: Float): TransformState
    fun reset(): TransformState
}
```

**PageInfo** - 페이지 정보 (v1.1 신규):
```kotlin
data class PageInfo(
    val pageNumber: Int,                    // 1-based 페이지 번호
    val pageOffsetY: Int,                   // 페이지 시작 Y (EMU)
    val pageHeight: Int,                    // 페이지 높이 (EMU)
    val contentStartY: Int,                 // 콘텐츠 시작 Y (marginTop 이후)
    val contentEndY: Int,                   // 콘텐츠 종료 Y (marginBottom 이전)
    val paragraphs: List<ParagraphInPage>   // 이 페이지에 포함된 Paragraph
)
```

**ParagraphInPage** - 페이지 내 Paragraph 정보 (v1.1 신규):
```kotlin
data class ParagraphInPage(
    val paragraph: Paragraph,
    val startLine: Int,
    val endLine: Int,
    val boundsInPage: RectEMU
)
```

---

## 7. 페이지 모델 (v1.1 신규)

### 7.1 페이지 레이아웃 계산

```
┌─────────────────────────────────────────────────────────────────┐
│                      페이지 레이아웃                              │
├─────────────────────────────────────────────────────────────────┤
│                                                                  │
│  ┌─────────────────────────────────────┐                        │
│  │           Page 1                     │ pageOffsetY = 0       │
│  │  ┌─────────────────────────────┐    │                        │
│  │  │       marginTop             │    │                        │
│  │  ├─────────────────────────────┤    │ contentStartY          │
│  │  │       Paragraph 1           │    │                        │
│  │  │       Paragraph 2           │    │                        │
│  │  │       Paragraph 3           │    │                        │
│  │  ├─────────────────────────────┤    │ contentEndY            │
│  │  │       marginBottom          │    │                        │
│  │  └─────────────────────────────┘    │                        │
│  └─────────────────────────────────────┘                        │
│                    │                                             │
│            (페이지 경계선)                                        │
│                    │                                             │
│  ┌─────────────────────────────────────┐                        │
│  │           Page 2                     │ pageOffsetY = pageH   │
│  │  ┌─────────────────────────────┐    │                        │
│  │  │       marginTop             │    │                        │
│  │  ├─────────────────────────────┤    │                        │
│  │  │       Paragraph 4           │    │                        │
│  │  │       ...                   │    │                        │
│  │  └─────────────────────────────┘    │                        │
│  └─────────────────────────────────────┘                        │
│                                                                  │
└─────────────────────────────────────────────────────────────────┘
```

### 7.2 페이지 경계 처리 알고리즘

```
1. Section 순회 시작
2. 각 Paragraph에 대해:
   a. Paragraph 높이 계산
   b. 현재 Y + 높이 > contentBottom 이면:
      - 현재 페이지 정보 저장
      - 새 페이지 시작 (pageNumber++)
      - sectionY = marginTop으로 리셋
   c. Paragraph bounds 계산 및 캐싱
   d. 페이지 내 Paragraph 정보 추가
3. 마지막 페이지 정보 저장
```

---

## 8. 의존성

### 8.1 내부 의존성

```mermaid
graph TB
    subgraph "Layout Module"
        PC[PositionCalculatorImpl]
        LE[LayoutEngineImpl]
        CS[CoordinateSystem]
        CV[CoordinateValidator]
        LC[LayoutConstants]
        TS[TransformState]
    end

    subgraph "Domain - Document"
        Doc[Document]
        Sec[Section]
        Para[Paragraph]
        Run[Run]
        TF[TextFormat]
    end

    subgraph "Domain - Common"
        Logger[Logger]
    end

    PC --> Doc
    PC --> Sec
    PC --> Para
    PC --> Run
    PC --> TF
    PC --> Logger
    PC --> TS

    LE --> Doc
    LE --> Para
    LE --> Run

    PC --> CS
    PC --> CV
    PC --> LC
    LE --> CS
    LE --> LC
```

### 8.2 외부 의존성

| 의존성 | 레이어 | 용도 | 변경 (v1.1) |
|--------|--------|------|-------------|
| `Document` | Domain | 문서 구조 참조 | 기존 |
| `Section` | Domain | 페이지 설정 참조 | 기존 |
| `Paragraph` | Domain | 단락 정보 참조 | 기존 |
| `Run` | Domain | 텍스트 조각 참조 | 기존 |
| `TextFormat` | Domain | 서식 정보 참조 | 기존 |
| `Logger` | Domain Common | 로깅 | 기존 |
| `TextRenderer` | Presentation | 텍스트 폭 측정 (LayoutEngineImpl) | 기존 |
| `ITextMeasurement` | Interface | 텍스트 측정 추상화 | 기존 |
| `ViewportManager` | Presentation | Transform 상태 관리 | **확장** |

### 8.3 의존성 주입

**PositionCalculatorImpl**:
```kotlin
class PositionCalculatorImpl(
    private val document: Document,
    val screenDensity: Float,
    private val textMeasurement: ITextMeasurement,
    private val logger: Logger
) : PositionCalculator
```

**LayoutEngineImpl**:
```kotlin
class LayoutEngineImpl(
    private val textRenderer: TextRenderer? = null,
    private val defaultDpi: Float = 160f
) : LayoutEngine
```

---

## 9. 설계 결정

### 9.1 기존 결정 (v1.0)

#### 결정 1: EMU를 내부 좌표계로 사용

**근거**:
- ISO/IEC 29500 (.docx) 표준 준수
- 디바이스 독립적 좌표계 (DPI 차이 해결)
- 정밀한 좌표 계산 (Int 타입으로 정확한 값 유지)

**Trade-off**:
- 변환 오버헤드 발생
- Float → Int 변환 시 정밀도 손실 가능

#### 결정 2: Stateless PositionCalculator 설계

**근거**:
- Thread-safety 보장 (Pure Functions)
- 테스트 용이성 (상태 없음)
- 호출 시점의 정확한 상태 보장 (ViewportState 파라미터)

**Trade-off**:
- 매 호출 시 ViewportState 전달 필요
- 일부 계산 중복 가능성

#### 결정 3: HitTestResult sealed class 사용

**근거**:
- 성공/실패 케이스 명시적 구분
- 컴파일 타임 when 표현식 강제
- 실패 원인 구체화 (NoParagraphFound, NoRunFound 등)

**Trade-off**:
- 클래스 수 증가
- 결과 처리 코드 복잡도 증가

#### 결정 4: ITextMeasurement 인터페이스 추상화

**근거**:
- Clean Architecture 원칙 준수 (Domain Layer 플랫폼 독립)
- Android Paint 의존성 제거
- 테스트 시 Mock 구현 주입 가능

**Trade-off**:
- 인터페이스 구현 필요 (Presentation Layer)
- 간접 호출 오버헤드

#### 결정 5: Platform-independent 데이터 타입

**근거**:
- Point2D, Rectangle2D로 android.graphics.PointF, RectF 대체
- Domain Layer의 Android 의존성 제거
- 변환 메서드로 Presentation Layer 호환

**Trade-off**:
- 타입 변환 코드 필요
- 두 종류의 유사 타입 관리

#### 결정 6: FontFamily enum (vs String)

**근거**:
- 타입 안전성: 컴파일 타임 오류 방지
- IDE 지원: 자동완성, 리팩토링, 문서화
- Android 표준 준수: 시스템 폰트 패밀리만 사용

**Trade-off**:
- 유연성 감소: 커스텀 폰트 추가 시 enum 수정 필요

### 9.2 신규 결정 (v1.1)

#### 결정 7: TransformState 별도 클래스 도입

**근거**:
- **관심사 분리**: ViewportState와 Transform 상태 분리
- **불변성**: 상태 변경 시 새 인스턴스 생성으로 예측 가능성 향상
- **테스트 용이성**: 순수 함수로 Transform 로직 검증 가능
- **재사용성**: Presentation Layer에서 제스처 처리 시 직접 사용 가능

**Trade-off**:
- 객체 생성 오버헤드 (메모리 압력)
- 두 상태 객체 간 동기화 필요

**완화 전략**:
- 자주 생성되는 경우 Object Pool 고려
- ViewportState.captureViewportState()로 스냅샷 생성

#### 결정 8: 페이지 모델 도입 (Option B 선택)

**근거**:
- **사용자 요구**: "레이아웃 모델의 완성도를 높이면서 줌/패닝 추가"
- **확장성**: 향후 머리글/바닥글, 페이지 번호 기능 용이
- **표준 준수**: .docx 표준의 페이지 개념과 일치
- **인쇄/PDF**: 정확한 페이지 분할로 내보내기 정확도 향상

**Trade-off**:
- 구현 복잡도 증가
- 기존 레이아웃 로직 수정 필요
- Phase 2.5 일정 영향 가능

**완화 전략**:
- Stage별 점진적 구현
- 기존 API 역호환성 유지
- 페이지 모델 선택적 활성화 (feature flag)

#### 결정 9: 역호환성 우선

**근거**:
- **점진적 마이그레이션**: 기존 코드 즉시 동작 보장
- **리스크 최소화**: 새 기능 문제 시 기존 경로 유지
- **테스트 용이성**: 기존 테스트 케이스 통과 보장

**구현 방식**:
- ViewportState 새 필드에 기본값 제공 (scale=1.0, offset=0)
- LayoutEngine 새 메서드에 기본 구현 제공
- PositionCalculator 새 오버로드 메서드 추가 (기존 메서드 유지)

### 9.3 신규 결정 (v1.2)

#### 결정 10: 파일 조직 정돈 - SRP 기반 파일 분리 (DOCUNOTE-111)

**근거**:
- **SRP 원칙 강화**: 하나의 파일에 하나의 클래스/인터페이스만 정의
- **가독성 향상**: 파일명으로 클래스 역할 즉시 파악 가능
- **Git 이력 추적**: 클래스별 독립적 변경 이력 관리
- **IDE 네비게이션**: 파일명 기반 검색 효율 향상

**분리 내역**:
1. `PositionCalculator.kt` (인터페이스 + 구현체 혼재) → `PositionCalculator.kt` (인터페이스) + `PositionCalculatorImpl.kt` (구현체)
2. `DocumentPosition.kt` (4개 data class 혼재) → `DocumentPosition.kt`, `DocumentCoordinate.kt`, `ScreenCoordinate.kt`, `RectEMU.kt` (각각 별도 파일)

**Trade-off**:
- 파일 수 증가 (2개 → 6개)
- import 문 변경 필요 (패키지는 동일하므로 최소화)

**완화 전략**:
- 동일 패키지 유지 (`domain.layout.model`)로 import 영향 최소화
- IDE 리팩토링 도구 활용

#### 결정 11: PointEMU 타입 도입 (좌표 타입 매트릭스 완성)

**근거**:
- **타입 체계 완성**: EMU 좌표계에 RectEMU만 있고 점 타입이 부재
- **대칭성**: Pixel 좌표계의 Point2D/Rectangle2D 쌍에 대응하는 PointEMU/RectEMU 쌍 완성
- **용도 명확화**: `DocumentCoordinate`는 Section/Paragraph 컨텍스트를 포함하는 상위 개념이므로, 순수 EMU 좌표 점과 역할 분리 필요
- **ISO/IEC 29500 매핑**: DrawingML의 `a:off` (offset point) 요소와 직접 대응

**Trade-off**:
- 클래스 수 증가
- `DocumentCoordinate`와의 역할 경계 명확화 필요

**역할 구분**:
- `PointEMU`: 순수 좌표 점 (x, y만 포함, 문서 컨텍스트 없음)
- `DocumentCoordinate`: 문서 위치 좌표 (Section, Paragraph 컨텍스트 포함)

#### 결정 12: Layout Module의 Shared Kernel 역할 (DDD)

**근거**:
- **DDD Shared Kernel 패턴**: 여러 모듈이 공유하는 핵심 타입을 단일 모듈에서 관리
- **SSoT (Single Source of Truth)**: 좌표 타입 정의가 분산되면 불일치 위험 증가
- **변경 전파 제어**: 좌표 타입 변경 시 영향 범위를 명확히 파악 가능

**적용 범위**: Layout Module의 `domain/layout/model/` 패키지가 Shared Kernel 역할
- `PointEMU`, `RectEMU`: EMU 좌표 타입
- `Point2D`, `Rectangle2D`: Pixel 좌표 타입
- `DocumentPosition`, `DocumentCoordinate`, `ScreenCoordinate`: 위치/좌표 타입

**Trade-off**:
- Layout Module에 대한 의존성 증가 (모든 모듈이 의존)
- Shared Kernel 변경 시 영향 범위 넓음

**완화 전략**:
- 좌표 타입은 변경 빈도가 매우 낮음 (안정적 인터페이스)
- data class 불변성으로 부작용 방지

---

## 10. 현재 상태 및 제약사항

### 10.1 구현 현황 (v1.2 업데이트)

| 기능 | Phase 1 | Phase 2.5 (v1.1) | Phase 2.5 (v1.2) | 비고 |
|------|---------|------------------|------------------|------|
| EMU <-> Pixel 변환 | **완료** | 유지 | 유지 | CoordinateValidator 통합 |
| Paragraph bounds 계산 | **완료** | 유지 | 유지 | 캐싱 지원 |
| Hit test (Run 레벨) | **완료** | **확장** | 유지 | Transform 적용, isContentCoordinate 추가 |
| 커서/선택 영역 계산 | **완료** | **확장** | 유지 | Transform 적용 |
| Selection bounds | **완료** | 유지 | 유지 | TextRenderer 통합 |
| Zoom 지원 | 미구현 | **신규** | 유지 | TransformState 기반 |
| 패닝 지원 | 미구현 | **신규** | 유지 | TransformState 기반 |
| 페이지 모델 | 미구현 | **신규** | 유지 | PageInfo, LayoutEngine 확장 |
| 파일 조직 정돈 | - | - | **완료** | DOCUNOTE-111, SRP 기반 분리 |
| PointEMU 타입 | - | - | **예정** | 좌표 타입 매트릭스 완성 |
| 공간 인덱싱 | 미구현 | Phase 3 | Phase 3 | 순차 탐색만 지원 |

### 10.2 MVP 제약사항

1. **줌 범위**: 0.25x ~ 4.0x (극단적 줌 레벨 제한)
2. **순차 탐색**: Section/Paragraph 검색 시 O(n) 복잡도
3. **줄 바꿈 미지원**: 항상 1줄로 가정
4. **DrawingElement 높이 무시**: 텍스트 Run만 높이 계산
5. **페이지 분할 미지원**: Paragraph가 페이지 경계를 넘으면 다음 페이지로 이동 (분할 렌더링 없음)
6. **동적 페이지 크기 미지원**: Section별 고정 PageSettings 사용

### 10.3 검증 상수

```kotlin
// CoordinateValidator.kt
const val MAX_SCREEN_DIMENSION: Float = 10_000f      // 화면 좌표 최대값
const val MAX_EMU_COORDINATE: Int = 100_000_000     // EMU 좌표 최대값
const val MIN_DPI: Float = 100f                     // DPI 최소값
const val MAX_DPI: Float = 800f                     // DPI 최대값
```

### 10.4 레이아웃 상수

```kotlin
// LayoutConstants.kt
const val FIRST_PARAGRAPH_OFFSET_PT = 30f           // 첫 Paragraph 오프셋
const val DEFAULT_LINE_HEIGHT_PT = 14.0f            // 기본 줄 높이
const val DEFAULT_FONT_SIZE_PT = 14.0f              // 기본 폰트 크기
```

### 10.5 성능 요구사항

| 요구사항 | Phase 2.5 목표 | Phase 3 목표 |
|---------|---------------|--------------|
| **렌더링 FPS** | 60Hz (120Hz 검증) | 120Hz |
| **프레임 시간** | <16ms | <8.3ms |
| **Transform 계산** | <1ms | <0.5ms |
| **페이지 조회** | O(log n) | O(1) 캐싱 |
| **메모리 사용량** | <200MB | <200MB |

---

## 11. 관련 문서

### 11.1 상위 문서
- [Master HLD v1.0](/Docs/HLD/Master/docunote-master-hld-v1.0): 전체 시스템 아키텍처

### 11.2 관련 Module HLD

| 문서 | 링크 | 설명 |
|------|------|------|
| Text Editor Module HLD | [text-editor-module-hld-v1.0](/Docs/HLD/Modules/Text_Editor/text-editor-module-hld-v1.0) | 텍스트 편집 모듈 설계 |
| Rendering Module HLD | [rendering-module-hld-v1.0](/Docs/HLD/Modules/Rendering/rendering-module-hld-v1.0) | 렌더링 파이프라인 |
| Handwriting Module HLD | [handwriting-module-hld-v1.0](/Docs/HLD/Modules/Handwriting/handwriting-module-hld-v1.0) | 손글씨 입력 |
| Document Management Module HLD | [document-management-module-hld-v1.0](/Docs/HLD/Modules/Document_Management/document-management-module-hld-v1.0) | 파일 I/O, 직렬화 |
| UI Module HLD | [ui-module-hld-v1.0](/Docs/HLD/Modules/UI/ui-module-hld-v1.0) | 사용자 인터페이스 |

### 11.3 관련 Worklogs

| 문서 | 설명 |
|------|------|
| [Investigation Worklog](/Worklogs/Archive/202512/22/190021-DOCUNOTE-101-investigator-레이아웃모듈조사) | 코드베이스 분석 및 솔루션 도출 |

### 11.4 외부 참조

| 참조 | URL | 설명 |
|------|-----|------|
| ISO/IEC 29500 EMU | [MS Docs](https://docs.microsoft.com/en-us/openspecs/office_standards/ms-oe376/9bb0c011-38a4-4dbb-9a00-f52e5f6c9ae0) | Office Open XML EMU 표준 |
| DrawingML | [ECMA-376](https://www.ecma-international.org/publications-and-standards/standards/ecma-376/) | .docx Drawing 표준 |
| Jetpack Compose Gestures | [Android Developers](https://developer.android.com/jetpack/compose/gestures) | Compose 제스처 처리 |

### 11.5 소스 코드 위치 (v1.2 업데이트)

```
/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/
├── domain/layout/                           # Domain Layer
│   ├── CoordinateSystem.kt                  # EMU <-> Pixel 변환 (object)
│   ├── CoordinateValidator.kt               # 좌표 검증 유틸리티 (object)
│   ├── HitTestResult.kt                     # Hit Test 결과 (sealed class)
│   ├── ITextMeasurement.kt                  # 텍스트 측정 추상화 (interface)
│   ├── LayoutConstants.kt                   # 레이아웃 상수 (object)
│   ├── LayoutEngine.kt                      # 레이아웃 계산 인터페이스
│   ├── LayoutEngineImpl.kt                  # LayoutEngine 구현체
│   ├── PositionCalculator.kt                # 좌표 변환/Hit Test 인터페이스
│   ├── PositionCalculatorImpl.kt            # PositionCalculator 구현체 (v1.2 파일 분리)
│   ├── TransformState.kt                    # 줌/패닝 상태 (v1.1)
│   ├── ViewportState.kt                     # Viewport 상태 스냅샷 (v1.1)
│   └── model/                               # 데이터 모델 (Shared Kernel)
│       ├── DocumentPosition.kt              # 문서 내 논리적 위치 (v1.2 파일 분리)
│       ├── DocumentCoordinate.kt            # EMU 좌표 + 문서 컨텍스트 (v1.2 파일 분리)
│       ├── ScreenCoordinate.kt              # 화면 픽셀 좌표 (v1.2 파일 분리)
│       ├── RectEMU.kt                       # EMU 좌표계 사각형 (v1.2 파일 분리)
│       ├── PointEMU.kt                      # EMU 좌표계 점 (v1.2 신규, 추가 예정)
│       ├── Point2D.kt                       # 플랫폼 독립적 픽셀 좌표 점
│       ├── Rectangle2D.kt                   # 플랫폼 독립적 픽셀 좌표 사각형
│       └── PageInfo.kt                      # PageInfo + ParagraphInPage (v1.1)
│
└── presentation/layout/                     # Presentation Layer
    ├── AndroidTextMeasurement.kt            # ITextMeasurement Android 구현
    └── PaintPool.kt                         # Paint 풀링
```

> **v1.2 파일 구조 변경 사항 (DOCUNOTE-111)**:
> - `PositionCalculator.kt` → 인터페이스만 유지, 구현체는 `PositionCalculatorImpl.kt`로 분리
> - `DocumentPosition.kt` (단일 파일) → `DocumentPosition.kt`, `DocumentCoordinate.kt`, `ScreenCoordinate.kt`, `RectEMU.kt` (4개 파일로 분리)
> - `ParagraphInPage` 클래스는 `PageInfo.kt` 내에 함께 정의 (SRP 예외: 밀접한 관련성)
> - `PointEMU.kt`는 `model/` 하위에 추가 예정

---

## 부록: 사용 예제

### A. Hit Test 사용 (기존)

```kotlin
fun onTouchEvent(event: MotionEvent) {
    val screenX = event.x
    val screenY = event.y

    when (val result = positionCalculator.hitTest(screenX, screenY, viewportState)) {
        is HitTestResult.Success -> {
            textEditor.setCursor(result.paragraph, result.run, result.localOffset)
        }
        is HitTestResult.NoParagraphFound -> {
            Log.w(TAG, "Clicked empty area")
        }
        is HitTestResult.NoRunFound -> {
            textEditor.setCursor(result.paragraph, null, 0)
        }
        is HitTestResult.OutOfBounds -> {
            Log.w(TAG, "Clicked outside document")
        }
    }
}
```

### B. 좌표 변환 사용 (기존)

```kotlin
// 손글씨 입력 시: Screen → EMU
val coord = positionCalculator.screenToDocumentEMU(touchX, touchY)
handwritingEngine.addStrokePoint(coord.x_EMU, coord.y_EMU)

// 렌더링 시: EMU → Screen
val screenCoord = positionCalculator.documentToScreenPixel(emu_x, emu_y)
canvas.drawText(text, screenCoord.x, screenCoord.y, paint)
```

### C. 레이아웃 계산 사용 (기존)

```kotlin
// 전체 레이아웃 계산
layoutEngine.calculateLayout(document)

// Paragraph bounds 조회
val bounds = layoutEngine.getParagraphBounds(paragraph)
canvas.drawRect(bounds.toRectF(), paint)

// 문서 높이 조회 (스크롤 계산용)
val documentHeight = layoutEngine.getDocumentHeight()
val maxScrollY = documentHeight - viewportHeight
```

### D. 커서 위치 계산 (기존)

```kotlin
// 커서 사각형 계산
val cursorRect = positionCalculator.calculateCursorRect(cursorPosition)
drawLine(
    color = Color.Black,
    start = Offset(cursorRect.left, cursorRect.top),
    end = Offset(cursorRect.left, cursorRect.bottom),
    strokeWidth = 2.dp.toPx()
)
```

### E. 줌 적용 (v1.1, v1.2 메서드명 수정)

```kotlin
// 줌 상태 생성
val transformState = TransformState(scale = 2.0f, offsetX = 100f, offsetY = 200f)

// 문서 좌표 -> 화면 좌표 변환 (줌 적용)
val screenCoord = positionCalculator.documentToScreenPixelWithTransform(
    emuX = 914400,  // 1 inch
    emuY = 1828800, // 2 inches
    transformState = transformState
)
// screenCoord = (화면 픽셀 좌표, 줌 및 오프셋 적용됨)
```

### F. 패닝 처리 (v1.1 신규)

```kotlin
// 제스처 핸들러에서
fun onPan(deltaX: Float, deltaY: Float) {
    viewportManager.pan(deltaX, deltaY)
    invalidateView()  // 재렌더링 요청
}

// 현재 Transform 상태 획득
val currentTransform = viewportManager.transformState
```

### G. 페이지 정보 조회 (v1.1 신규)

```kotlin
// 전체 페이지 수
val pageCount = layoutEngine.getPageCount()

// 특정 페이지 정보
val page1 = layoutEngine.getPageInfo(1)
println("Page 1: ${page1?.paragraphs?.size} paragraphs")

// Y 좌표가 속한 페이지
val pageNumber = layoutEngine.getPageNumberAt(documentY = 2000000) // EMU

// 가시 페이지 목록
val visiblePages = layoutEngine.getVisiblePages(viewportState)
```

### H. Transform 적용 렌더링 (v1.1 신규)

```kotlin
override fun onDraw(canvas: Canvas) {
    val transformState = viewportManager.transformState

    // Canvas에 Transform 적용
    canvas.save()
    canvas.scale(transformState.scale, transformState.scale)
    canvas.translate(-transformState.offsetX, -transformState.offsetY)

    // 문서 렌더링 (Content 좌표계)
    renderingPipeline.renderDocumentOnly(canvas, document, layoutEngine::getParagraphBounds)

    canvas.restore()
}
```
