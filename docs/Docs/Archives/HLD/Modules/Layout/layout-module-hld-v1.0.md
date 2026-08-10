# Layout Module - High-Level Design (HLD)

## 1. 문서 정보

| 항목 | 내용 |
|------|------|
| **모듈명** | Layout Module |
| **버전** | v1.0 |
| **작성일** | 2025-11-22 |
| **작성자** | Claude (design-architect) |
| **Phase** | MVP Phase 1.5+ |

### 변경 이력

| 버전 | 날짜 | 변경 내용 |
|------|------|----------|
| v1.0 | 2025-11-22 | 초기 버전 - 코드베이스 역설계 기반 작성 |

---

## 2. 모듈 개요

### 2.1 목적 및 책임

Layout Module은 **문서 요소의 화면 배치와 좌표 변환**을 담당합니다.

**핵심 책임**:
1. **좌표계 변환**: EMU (English Metric Unit) ↔ Pixel 상호 변환
2. **레이아웃 계산**: Document 구조의 화면 배치 계산 (Paragraph bounds)
3. **Hit Test**: 화면 터치 좌표 → 문서 구조 (Section, Paragraph, Run) 매핑
4. **위치 계산**: 커서, 선택 영역의 화면 좌표 계산

**Clean Architecture 준수**:
- Domain Layer에 위치
- Android Framework 의존성 제거 (ITextMeasurement 인터페이스 사용)
- 플랫폼 독립적 데이터 타입 사용 (Point2D, Rectangle2D)

### 2.2 범위

**포함**:
- EMU/Pixel/Point/cm 단위 변환
- Paragraph bounds 계산 및 캐싱
- Hit test (화면 좌표 → 문서 위치)
- Viewport 상태 관리
- 좌표 검증 (CoordinateValidator)
- 문서 높이 계산

**제외**:
- 텍스트 렌더링 (Rendering Module 담당)
- 텍스트 편집 로직 (Text Editor Module 담당)
- 파일 I/O (Document Management Module 담당)
- 손글씨 처리 (Handwriting Module 담당)

---

## 3. 아키텍처

### 3.1 컴포넌트 구조

```mermaid
graph TB
    subgraph "Layout Module"
        subgraph "Core Components"
            CS[CoordinateSystem]
            PC[PositionCalculator]
            LE[LayoutEngine]
            CV[CoordinateValidator]
        end

        subgraph "Data Models"
            DP[DocumentPosition]
            DC[DocumentCoordinate]
            SC[ScreenCoordinate]
            RE[RectEMU]
            P2D[Point2D]
            R2D[Rectangle2D]
            VS[ViewportState]
            HTR[HitTestResult]
        end

        subgraph "Interfaces"
            ITM[ITextMeasurement]
            LEI[LayoutEngine Interface]
        end

        subgraph "Constants"
            LC[LayoutConstants]
        end
    end

    PC --> CS
    PC --> CV
    PC --> ITM
    LE --> CS
    LE --> LC
    PC --> LC

    PC --> DP
    PC --> DC
    PC --> SC
    PC --> RE
    PC --> P2D
    PC --> R2D
    PC --> VS
    PC --> HTR

    LE --> RE
```

### 3.2 핵심 클래스/인터페이스

| 클래스/인터페이스 | 유형 | 책임 |
|------------------|------|------|
| **CoordinateSystem** | Object | EMU ↔ Pixel/Point/cm 단위 변환 |
| **PositionCalculator** | Interface | 좌표 변환 및 Hit Test 인터페이스 |
| **PositionCalculatorImpl** | Class | PositionCalculator 구현체 |
| **LayoutEngine** | Interface | 레이아웃 계산 인터페이스 |
| **LayoutEngineImpl** | Class | LayoutEngine 구현체 |
| **CoordinateValidator** | Object | 좌표 검증 유틸리티 |
| **ITextMeasurement** | Interface | 텍스트 측정 추상화 (Clean Architecture) |
| **HitTestResult** | Sealed Class | Hit Test 결과 타입 |
| **LayoutConstants** | Object | 레이아웃 관련 상수 |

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
        +hitTest(screenX: Float, screenY: Float, viewportState: ViewportState): HitTestResult
        +getParagraphScreenPosition(paragraphBounds: RectEMU, viewportState: ViewportState): Point2D
        +documentToScreenRect(rect: RectEMU): Rectangle2D
        +calculateRect(position: DocumentPosition): Rectangle2D
        +calculateCursorRect(position: DocumentPosition): Rectangle2D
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
    }

    class LayoutEngine {
        <<interface>>
        +calculateLayout(document: Document)
        +invalidate(paragraph: Paragraph)
        +getParagraphBounds(paragraph: Paragraph): RectEMU
        +isLayoutValid(): Boolean
        +getDocumentHeight(): Int
        +getSelectionBounds(paragraph: Paragraph, startOffset: Int, endOffset: Int): RectEMU?
    }

    class LayoutEngineImpl {
        -textRenderer: TextRenderer?
        -defaultDpi: Float
        -layoutCache: MutableMap~String, RectEMU~
        -layoutValid: Boolean
        -estimateParagraphHeight(paragraph: Paragraph): Int
        -pixelsToEMU(pixels: Float): Int
        -getDPI(): Float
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
        +capturedAt: Long
    }
```

---

## 4. 좌표계 시스템

### 4.1 좌표계 종류

| 좌표계 | 단위 | 원점 | 용도 |
|--------|------|------|------|
| **EMU (English Metric Unit)** | Int | 문서 좌측 상단 | 문서 내부 좌표, .docx 표준 |
| **Screen Pixel** | Float | 화면 좌측 상단 | 화면 렌더링, 터치 이벤트 |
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
    end

    EMU -->|"emuToPixel()"| PX
    PX -->|"pixelToEMU()"| EMU

    EMU -->|"emuToPoint()"| PT
    PT -->|"pointToEMU()"| EMU

    EMU -->|"emuToCm()"| CM
    CM -->|"cmToEMU()"| EMU

    PT -->|"pointsToPixels()"| PX
```

**변환 공식**:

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

### 4.4 ISO/IEC 29500 매핑

| Docunote 타입 | .docx 표준 | 설명 |
|---------------|-----------|------|
| `RectEMU` | DrawingML Extent | 요소 경계 영역 |
| `DocumentCoordinate` | DrawingML Position | 절대 위치 |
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

    Client->>LE: calculateLayout(document)
    LE->>Cache: clear()

    loop Each Section
        loop Each Paragraph
            LE->>CS: pointToEMU(fontSize)
            CS-->>LE: heightEMU
            LE->>LE: estimateParagraphHeight()
            LE->>LE: Calculate RectEMU bounds
            LE->>Cache: store(paragraph.id, bounds)
        end
    end

    LE-->>Client: Layout complete (layoutValid = true)

    Note over Client,Cache: 이후 getParagraphBounds() 호출 시 캐시에서 조회
```

### 5.2 Hit Test 흐름

```mermaid
sequenceDiagram
    participant UI as UI Layer
    participant PC as PositionCalculator
    participant CV as CoordinateValidator
    participant CS as CoordinateSystem
    participant TM as ITextMeasurement

    UI->>PC: hitTest(screenX, screenY, viewportState)

    PC->>CV: requireValidScreenCoordinate(screenX)
    PC->>CV: requireValidScreenCoordinate(screenY)

    PC->>PC: screenToContentCoordinates()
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

### 5.3 좌표 변환 흐름

```mermaid
graph TB
    subgraph "Input"
        Touch[Touch Event<br/>screenX, screenY]
        DocPos[Document Position<br/>paragraph, run, offset]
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

    Touch --> S2D --> DocCoord
    Touch --> HT --> HTResult
    DocPos --> D2S --> ScreenCoord
    DocPos --> CR --> Rect
    DocPos --> PSP --> Rect
```

---

## 6. 핵심 인터페이스

### 6.1 PositionCalculator 주요 메서드

| 메서드 | 입력 | 출력 | 용도 |
|--------|------|------|------|
| `screenToDocumentEMU` | screenX, screenY | DocumentCoordinate | 손글씨 입력 좌표 변환 |
| `documentToScreenPixel` | emuX, emuY | ScreenCoordinate | 렌더링 좌표 변환 |
| `hitTest` | screenX, screenY, viewportState | HitTestResult | 터치 → 문서 위치 |
| `getParagraphScreenPosition` | paragraphBounds, viewportState | Point2D | Paragraph 화면 위치 |
| `documentToScreenRect` | RectEMU | Rectangle2D | 영역 좌표 변환 |
| `calculateRect` | DocumentPosition | Rectangle2D | 선택 영역 계산 |
| `calculateCursorRect` | DocumentPosition | Rectangle2D | 커서 위치 계산 |

### 6.2 LayoutEngine 주요 메서드

| 메서드 | 입력 | 출력 | 용도 |
|--------|------|------|------|
| `calculateLayout` | Document | void | 전체 레이아웃 계산 |
| `invalidate` | Paragraph | void | 레이아웃 무효화 |
| `getParagraphBounds` | Paragraph | RectEMU | Paragraph 경계 조회 |
| `isLayoutValid` | - | Boolean | 레이아웃 유효성 확인 |
| `getDocumentHeight` | - | Int | 문서 전체 높이 (EMU) |
| `getSelectionBounds` | paragraph, start, end | RectEMU? | 선택 영역 bounds |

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

**RectEMU** - EMU 좌표계 사각형:
```kotlin
data class RectEMU(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
)
```

**ViewportState** - Viewport 상태 스냅샷:
```kotlin
data class ViewportState(
    val viewport: Rectangle2D,
    val dpi: Float,
    val capturedAt: Long
)
```

---

## 7. 의존성

### 7.1 내부 의존성

```mermaid
graph TB
    subgraph "Layout Module"
        PC[PositionCalculatorImpl]
        LE[LayoutEngineImpl]
        CS[CoordinateSystem]
        CV[CoordinateValidator]
        LC[LayoutConstants]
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

    LE --> Doc
    LE --> Para
    LE --> Run

    PC --> CS
    PC --> CV
    PC --> LC
    LE --> CS
    LE --> LC
```

### 7.2 외부 의존성

| 의존성 | 레이어 | 용도 |
|--------|--------|------|
| `Document` | Domain | 문서 구조 참조 |
| `Section` | Domain | 페이지 설정 참조 |
| `Paragraph` | Domain | 단락 정보 참조 |
| `Run` | Domain | 텍스트 조각 참조 |
| `TextFormat` | Domain | 서식 정보 참조 |
| `Logger` | Domain Common | 로깅 |
| `TextRenderer` | Presentation | 텍스트 폭 측정 (LayoutEngineImpl) |
| `ITextMeasurement` | Interface | 텍스트 측정 추상화 |

### 7.3 의존성 주입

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

## 8. 설계 결정

### 8.1 주요 결정 및 근거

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

---

## 9. 현재 상태 및 제약사항

### 9.1 구현 현황 (MVP Phase 1.5+)

| 기능 | 상태 | 비고 |
|------|------|------|
| EMU ↔ Pixel 변환 | **완료** | CoordinateValidator 통합 |
| Paragraph bounds 계산 | **완료** | 캐싱 지원 |
| Hit test (Run 레벨) | **완료** | 정밀 offset 계산 |
| 커서/선택 영역 계산 | **완료** | calculateRect, calculateCursorRect |
| Selection bounds | **완료** | TextRenderer 통합 |
| Zoom 지원 | **미구현** | zoomLevel 고정 (1.0) |
| 공간 인덱싱 | **미구현** | 순차 탐색만 지원 |

### 9.2 MVP 제약사항

1. **줌 레벨 고정**: zoomLevel = 1.0 (Phase 3에서 가변 지원 예정)
2. **순차 탐색**: Section/Paragraph 검색 시 O(n) 복잡도
3. **줄 바꿈 미지원**: 항상 1줄로 가정
4. **DrawingElement 높이 무시**: 텍스트 Run만 높이 계산

### 9.3 검증 상수

```kotlin
// CoordinateValidator.kt
const val MAX_SCREEN_DIMENSION: Float = 10_000f      // 화면 좌표 최대값
const val MAX_EMU_COORDINATE: Int = 100_000_000     // EMU 좌표 최대값
const val MIN_DPI: Float = 100f                     // DPI 최소값
const val MAX_DPI: Float = 800f                     // DPI 최대값
```

### 9.4 레이아웃 상수

```kotlin
// LayoutConstants.kt
const val FIRST_PARAGRAPH_OFFSET_PT = 30f           // 첫 Paragraph 오프셋
const val DEFAULT_LINE_HEIGHT_PT = 14.0f            // 기본 줄 높이
const val DEFAULT_FONT_SIZE_PT = 14.0f              // 기본 폰트 크기
```

---

## 10. 관련 문서

### 10.1 상위 문서
- [Master HLD v1.0](/Docs/HLD/Master/docunote-master-hld-v1.0): 전체 시스템 아키텍처

### 10.2 관련 Module HLD

| 문서 | 링크 | 설명 |
|------|------|------|
| Text Editor Module HLD | [text-editor-module-hld-v1.0](/Docs/HLD/Modules/Text_Editor/text-editor-module-hld-v1.0) | 텍스트 편집 모듈 설계 |
| Rendering Module HLD | [rendering-module-hld-v1.0](/Docs/HLD/Modules/Rendering/rendering-module-hld-v1.0) | 렌더링 파이프라인 |
| Handwriting Module HLD | [handwriting-module-hld-v1.0](/Docs/HLD/Modules/Handwriting/handwriting-module-hld-v1.0) | 손글씨 입력 |
| Document Management Module HLD | [document-management-module-hld-v1.0](/Docs/HLD/Modules/Document_Management/document-management-module-hld-v1.0) | 파일 I/O, 직렬화 |
| UI Module HLD | [ui-module-hld-v1.0](/Docs/HLD/Modules/UI/ui-module-hld-v1.0) | 사용자 인터페이스 |

### 10.3 외부 참조

| 참조 | URL | 설명 |
|------|-----|------|
| ISO/IEC 29500 EMU | [MS Docs](https://docs.microsoft.com/en-us/openspecs/office_standards/ms-oe376/9bb0c011-38a4-4dbb-9a00-f52e5f6c9ae0) | Office Open XML EMU 표준 |
| DrawingML | [ECMA-376](https://www.ecma-international.org/publications-and-standards/standards/ecma-376/) | .docx Drawing 표준 |

### 10.4 소스 코드 위치

```
/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/domain/layout/
├── CoordinateSystem.kt
├── CoordinateValidator.kt
├── HitTestResult.kt
├── ITextMeasurement.kt
├── LayoutConstants.kt
├── LayoutEngine.kt
├── LayoutEngineImpl.kt
├── PositionCalculator.kt
├── ViewportState.kt
└── model/
    ├── DocumentPosition.kt
    ├── Point2D.kt
    └── Rectangle2D.kt
```

---

## 부록: 사용 예제

### A. Hit Test 사용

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

### B. 좌표 변환 사용

```kotlin
// 손글씨 입력 시: Screen → EMU
val coord = positionCalculator.screenToDocumentEMU(touchX, touchY)
handwritingEngine.addStrokePoint(coord.x_EMU, coord.y_EMU)

// 렌더링 시: EMU → Screen
val screenCoord = positionCalculator.documentToScreenPixel(emu_x, emu_y)
canvas.drawText(text, screenCoord.x, screenCoord.y, paint)
```

### C. 레이아웃 계산 사용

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

### D. 커서 위치 계산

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
