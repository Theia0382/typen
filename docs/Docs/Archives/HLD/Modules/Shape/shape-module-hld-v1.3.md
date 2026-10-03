# Shape Module - High-Level Design (HLD)

## 1. 문서 정보

| 항목 | 내용 |
|------|------|
| **문서 버전** | v1.3 |
| **작성일** | 2026-03-19 |
| **작성자** | Claude (design-architect) |
| **Jira Issue** | [DOCUNOTE-21](https://starpiecenet.atlassian.net/browse/DOCUNOTE-21) |
| **상태** | 초안 |

### 변경 이력

| 버전 | 날짜 | 작성자 | 변경 내용 |
|------|------|--------|----------|
| v1.0 | 2026-03-05 | Claude (design-architect) | 초기 작성 - Investigation 기반, Option B (새로운 ShapeElement) 채택 |
| v1.1 | 2026-03-06 | Claude (design-architect) | Presentation Layer 심층 분석 반영 - "Compose Shell + Legacy Pipeline Bridge" 구조 반영, Legacy Layer 시스템(Dead Code) 제거, 하이브리드 렌더링 전략 명확화, 입력 처리 단일화 |
| v1.2 | 2026-03-12 | Claude (design-architect) | DOCUNOTE-110 Dead Code 완전 삭제 반영 - `layerManager`/`compositeRenderer` 파라미터 제거 반영, Legacy Bridge 개념 삭제, 아키텍처 제약 해소 항목 업데이트, 문서 전반 표기 정리 |
| v1.3 | 2026-03-19 | Claude (design-architect) | `PointEMU` 위치 변경: `domain/shape/model/` → `domain/layout/model/` (DDD Shared Kernel 원칙). Layout Module이 좌표 타입의 단일 소유자. DOCUNOTE-111 Layout Module 파일 조직 정돈 반영 (RectEMU.kt 독립 파일). Layout Module HLD 참조 v1.1로 업데이트. |

---

## 2. 모듈 개요

### 2.1 목적 및 책임

Shape Module은 Docunote의 도형 생성, 편집 및 렌더링을 담당하는 모듈입니다.

**핵심 책임**:
- 기본 도형 생성 (직선, 사각형, 타원, 화살표, 다각형, 텍스트 박스)
- 도형 변환 (이동, 크기 조절, 회전)
- 도형 스타일링 (선 색상/두께, 채우기 색상/패턴)
- Canvas 기반 벡터 렌더링
- Document 구조 통합 (`ShapeElement`로 Paragraph에 저장)
- EMU 좌표계 기반 저장 (.docx 호환성)
- 도형 히트 테스트 (선택, 편집 핸들)

### 2.2 범위

**포함 (In Scope)**:
- 도형 도메인 모델 (ShapeElement, ShapeType, ShapeGeometry, ShapeStyle, ShapeTransform)
- 도형 관리 엔진 (ShapeEngine)
- 도형 렌더링 (ShapeRenderer - 하이브리드 렌더링)
- Compose ShapeLayer (liveShape 실시간 렌더링)
- RenderingPipeline 확장 (완성된 도형 렌더링)
- 도형 입력 처리 (UnifiedGestureLayer 확장)
- JSON 직렬화/역직렬화 (Kotlinx Serialization)
- 도형 히트 테스트 및 선택

**제외 (Out of Scope)**:
- .docx DrawingML 변환 (Phase 3+ docx 모듈 구현 시 추가)
- Undo/Redo 스택 관리
- 도형 그룹화/언그룹화
- Bezier Curve 기반 자유 곡선
- 도형 내 텍스트 편집 (텍스트 박스의 풍부한 편집)
- 도형 복제/클립보드 통합
- 도형 스냅/정렬 가이드
- 그라데이션/패턴 채우기

### 2.3 설계 결정: Option B (새로운 ShapeElement)

도형 도메인 모델의 핵심 설계 결정으로 **Option B: 새로운 ShapeElement**를 채택합니다.

**결정**: `ParagraphElement` sealed interface의 새로운 구현체로 `ShapeElement`를 생성합니다. 기존 `DrawingElement`(손글씨 전용)와 완전 독립적으로 운영됩니다.

**선택 근거**:

| 원칙 | 적용 |
|------|------|
| **SRP** | ShapeElement는 도형만, DrawingElement는 손글씨만 담당 |
| **OCP** | 기존 DrawingElement 코드 수정 불필요 |
| **DIP** | ShapeRenderer는 ShapeElement 인터페이스에만 의존 |
| **LSP** | 모든 ParagraphElement 구현체는 Paragraph에서 동일하게 처리 |

**대안 비교**:

| 방안 | 장점 | 단점 | 결론 |
|------|------|------|------|
| **A. DrawingElement 확장** | .docx 구조 유사 | SRP 위반, OCP 위반, 레이어 분리 어려움 | 부적합 |
| **B. 새로운 ShapeElement** | SOLID 준수, 역호환성, 패턴 일관성 | .docx 매핑 레이어 필요 | **채택** |
| **C. DrawingElement sealed class화** | 타입 시스템 활용 | 대규모 리팩토링, 역호환성 문제 | 부적합 |

**역호환성**: 기존 JSON 파일 100% 호환. DrawingElement 코드 변경 없음.

**.docx 호환성**: Phase 3+ docx 직렬화 구현 시 `ShapeElement` -> DrawingML `wsp` 요소로 매핑하는 별도 직렬화 레이어에서 해결. 도메인 모델과 직렬화 포맷의 분리 (SRP).

---

## 3. 아키텍처

### 3.1 Clean Architecture 내 위치

Shape Module은 Handwriting Module과 동일한 아키텍처 패턴을 따르며, 4개 레이어에 걸쳐 구성됩니다.

**렌더링 아키텍처**: Docunote의 렌더링은 **Compose UI + RenderingPipeline 순차 렌더링** 구조입니다. DOCUNOTE-110에서 Legacy Layer 시스템(LayerManager, CompositeRenderer, RenderingPipelineFactory 등)이 완전히 삭제되어, RenderingPipeline은 순차 렌더링 경로만 존재합니다.

**현재 아키텍처 요약**:
- RenderingPipeline은 단일 인스턴스로 Koin(EditorDependencies)에서 생성됨
- Document를 순회하며 ParagraphElement 타입별로 직접 렌더링 (Run -> TextRenderer, DrawingElement -> HandwritingRenderer)
- Shape Module 통합 시 ShapeElement -> ShapeRenderer 위임 경로를 동일 패턴으로 추가

```mermaid
graph TB
    subgraph "Application Layer"
        SVM[ShapeViewModel]
    end

    subgraph "Presentation Layer"
        subgraph "Compose UI"
            CSL["ShapeLayer (Composable)<br/>liveShape 실시간 렌더링"]
        end
        subgraph "Rendering"
            SR[ShapeRenderer]
            RP["RenderingPipeline<br/>(순차 렌더링)"]
        end
    end

    subgraph "Domain Layer"
        subgraph "Model"
            SE_M[ShapeElement]
            ST[ShapeType]
            SG[ShapeGeometry]
            SS[ShapeStyle]
            STR[ShapeTransform]
        end
        SEng[ShapeEngine]
        SEI[ShapeEngineImpl]
    end

    subgraph "Data Layer"
        SER[Kotlinx Serialization<br/>다형적 직렬화]
    end

    subgraph "External Dependencies"
        DOC[Document / Paragraph]
        CS[CoordinateSystem]
        PC[PositionCalculator]
        PEMU["PointEMU / RectEMU<br/>(Layout Module)"]
    end

    %% Application -> Presentation
    SVM --> CSL
    SVM --> DOC

    %% Compose ShapeLayer 렌더링 경로
    CSL -->|"liveShape 직접 렌더링"| SR

    %% 완성된 도형: TextLayer -> RenderingPipeline -> ShapeRenderer
    RP -->|"ShapeElement 순회 시"| SR

    %% Presentation -> Domain
    SR --> SE_M
    SR --> SG
    SR --> SS
    SR --> STR

    %% Domain 내부
    SEI .-> SEng
    SEI --> SE_M
    SE_M --> ST
    SE_M --> SG
    SE_M --> SS
    SE_M --> STR

    %% Domain -> External
    SE_M --> DOC
    SG --> PEMU
    SE_M --> PEMU
    SR --> CS
    SR --> PC

    %% Data
    SER --> SE_M
```

### 3.2 렌더링 경로

Handwriting Module(InkLayer)의 검증된 하이브리드 렌더링 패턴을 그대로 적용합니다:

| 콘텐츠 상태 | 렌더링 경로 | 패턴 대응 |
|------------|-----------|----------|
| **실시간 도형 (liveShape)** | Compose ShapeLayer -> `Canvas.nativeCanvas` -> ShapeRenderer.renderLiveShape() | InkLayer -> `CanvasStrokeRenderer.draw()` |
| **완성된 도형** | Compose TextLayer -> `nativeCanvas` -> RenderingPipeline.renderDocumentOnlyWithTransform() -> ShapeRenderer.renderShapeElement() | TextLayer -> RenderingPipeline -> HandwritingRenderer.renderDrawingElement() |

**핵심**: 완성된 도형은 Document에 저장된 후 RenderingPipeline의 렌더링 순회에서 `ShapeElement`를 감지하여 ShapeRenderer에 위임합니다. 이는 기존 `DrawingElement` -> `HandwritingRenderer` 위임과 동일한 패턴입니다.

### 3.3 핵심 클래스/인터페이스

| 계층 | 클래스/인터페이스 | 책임 |
|------|-----------------|------|
| Application | `ShapeViewModel` | 도형 StateFlow 관리, Document 저장, UI 상태 관리 |
| Presentation | `ShapeRenderer` | Canvas API 기반 도형 렌더링 (liveShape + 완성된 도형) |
| Presentation | `ShapeLayer` (Compose) | Compose 렌더링 레이어 - liveShape 실시간 렌더링 |
| Domain | `ShapeEngine` | 도형 CRUD 인터페이스 |
| Domain | `ShapeEngineImpl` | ShapeEngine 구현체 |
| Domain | `ShapeElement` | ParagraphElement 구현체 (도형 도메인 모델) |
| Domain | `ShapeType` | 도형 타입 열거형 |
| Domain | `ShapeGeometry` | 꼭짓점/제어점 (EMU 좌표) |
| Domain | `ShapeStyle` | 선 스타일, 채우기 스타일 |
| Domain | `ShapeTransform` | 이동, 회전, 크기 조절 변환 |
| Domain (Layout) | `PointEMU` | EMU 좌표 점 - Layout Module 소속, Shape Module에서 **사용** |
| Domain (Layout) | `RectEMU` | EMU 좌표 사각형 - Layout Module 소속, Shape Module에서 **사용** |
| Data | Kotlinx Serialization | ParagraphElement 다형적 직렬화 자동 지원 |

### 3.4 클래스 다이어그램

```mermaid
classDiagram
    %% Domain Layer - Models
    class ParagraphElement {
        <<sealed interface>>
        +String id
        +validate(): Boolean
    }

    class ShapeElement {
        +String id
        +ShapeType shapeType
        +ShapeGeometry geometry
        +ShapeStyle style
        +ShapeTransform transform
        +RectEMU bounds
        +Paragraph? parentParagraph
        +validate(): Boolean
        +updateBounds()
        +containsPoint(x: Int, y: Int): Boolean
        +getHandleAt(x: Int, y: Int): HandlePosition?
    }

    class ShapeType {
        <<enumeration>>
        LINE
        RECTANGLE
        ELLIPSE
        ARROW
        POLYGON
        TEXT_BOX
        +getDefaultGeometry(): ShapeGeometry
        +isClosedShape(): Boolean
        +supportsTextContent(): Boolean
    }

    class ShapeGeometry {
        +List~PointEMU~ vertices
        +List~PointEMU~ controlPoints
        +getVertexCount(): Int
        +validate(): Boolean
    }

    class PointEMU {
        <<Layout Module>>
        +Int x
        +Int y
    }

    class ShapeStyle {
        +LineStyle lineStyle
        +FillStyle fillStyle
        +withLineColor(color: Int): ShapeStyle
        +withLineWidth(width: Float): ShapeStyle
        +withFillColor(color: Int): ShapeStyle
    }

    class LineStyle {
        +Int color
        +Float width
        +LineDash dashPattern
        +LineCap capStyle
        +LineJoin joinStyle
    }

    class FillStyle {
        +FillType type
        +Int color
        +Int alpha
    }

    class FillType {
        <<enumeration>>
        NONE
        SOLID
    }

    class LineDash {
        <<enumeration>>
        SOLID
        DASH
        DOT
        DASH_DOT
    }

    class ShapeTransform {
        +Int offsetX
        +Int offsetY
        +Float rotation
        +Float scaleX
        +Float scaleY
        +isIdentity(): Boolean
        +apply(point: PointEMU): PointEMU
        +combine(other: ShapeTransform): ShapeTransform
    }

    class HandlePosition {
        <<enumeration>>
        TOP_LEFT
        TOP_CENTER
        TOP_RIGHT
        MIDDLE_LEFT
        MIDDLE_RIGHT
        BOTTOM_LEFT
        BOTTOM_CENTER
        BOTTOM_RIGHT
        ROTATION
        LINE_START
        LINE_END
    }

    %% Domain Layer - Engine
    class ShapeEngine {
        <<interface>>
        +createShape(type: ShapeType, startEMU: PointEMU, endEMU: PointEMU, targetParagraph: Paragraph): ShapeElement
        +updateShape(shapeId: String, geometry: ShapeGeometry)
        +updateStyle(shapeId: String, style: ShapeStyle)
        +applyTransform(shapeId: String, transform: ShapeTransform)
        +deleteShape(shapeId: String): Boolean
        +getShape(shapeId: String): ShapeElement?
        +getShapesInParagraph(paragraph: Paragraph): List~ShapeElement~
    }

    class ShapeEngineImpl {
        -Document document
    }

    %% Presentation Layer
    class ShapeRenderer {
        -Float dpi
        -Paint linePaint
        -Paint fillPaint
        -Map~ShapeType, Path~ pathCache
        +renderShapeElement(canvas: NativeCanvas, element: ShapeElement)
        +renderLiveShape(canvas: NativeCanvas, type: ShapeType, start: PointEMU, end: PointEMU, style: ShapeStyle)
        +renderHandles(canvas: NativeCanvas, element: ShapeElement)
        +invalidateCache(shapeId: String)
        +clearCache()
    }

    class ShapeViewModel {
        -ShapeEngine shapeEngine
        -MutableStateFlow~ShapeMode~ _shapeMode
        -MutableStateFlow~ShapeType~ _selectedShapeType
        -MutableStateFlow~ShapeStyle~ _currentStyle
        -MutableStateFlow~String?~ _selectedShapeId
        +StateFlow shapeMode
        +StateFlow selectedShapeType
        +StateFlow currentStyle
        +StateFlow selectedShapeId
        +startDrawing(type: ShapeType)
        +commitShape(startEMU: PointEMU, endEMU: PointEMU, paragraph: Paragraph)
        +selectShape(shapeId: String)
        +deselectShape()
        +deleteSelectedShape()
        +updateSelectedStyle(style: ShapeStyle)
        +moveSelectedShape(deltaX: Int, deltaY: Int)
        +resizeSelectedShape(handle: HandlePosition, deltaX: Int, deltaY: Int)
        +rotateSelectedShape(angleDelta: Float)
    }

    class ShapeMode {
        <<enumeration>>
        IDLE
        DRAWING
        SELECTED
        MOVING
        RESIZING
        ROTATING
    }

    %% Relationships
    ParagraphElement <|.. ShapeElement : implements
    ShapeElement --> ShapeType : uses
    ShapeElement --> ShapeGeometry : contains
    ShapeElement --> ShapeStyle : contains
    ShapeElement --> ShapeTransform : contains
    ShapeGeometry --> PointEMU : contains
    ShapeStyle --> LineStyle : contains
    ShapeStyle --> FillStyle : contains
    FillStyle --> FillType : uses
    LineStyle --> LineDash : uses
    ShapeEngineImpl ..|> ShapeEngine : implements
    ShapeEngineImpl --> ShapeElement : creates
    ShapeRenderer --> ShapeElement : renders
    ShapeViewModel --> ShapeEngine : uses
    ShapeViewModel --> ShapeMode : manages
```

---

## 4. 도메인 모델

### 4.1 ShapeElement (ParagraphElement 구현체)

`ShapeElement`는 `ParagraphElement` sealed interface의 새로운 구현체입니다. `DrawingElement`(손글씨)와 동일한 계층 위치에서 독립적으로 운영됩니다.

**ParagraphElement 계층 구조**:
```
ParagraphElement (sealed interface)
├── Run (텍스트 조각) - Phase 1
├── DrawingElement (손글씨) - Phase 2
├── ShapeElement (도형) - Phase 3 <-- 신규
├── ImageElement (이미지) - Phase 3+ 예정
└── MathElement (수식) - Phase 3+ 예정
```

| 프로퍼티 | 타입 | 설명 |
|---------|------|------|
| `id` | String | 요소 고유 ID (UUID) |
| `shapeType` | ShapeType | 도형 타입 |
| `geometry` | ShapeGeometry | 꼭짓점/제어점 (EMU 좌표) |
| `style` | ShapeStyle | 선 스타일 + 채우기 스타일 |
| `transform` | ShapeTransform | 변환 정보 (이동, 회전, 스케일) |
| `bounds` | RectEMU | 바운딩 박스 (EMU 좌표) |
| `parentParagraph` | Paragraph? | 소속 Paragraph 참조 (@Transient) |

**validate() 규칙**:
- `geometry.vertices`가 도형 타입의 최소 요구 꼭짓점 수를 충족해야 함
- `style`이 유효해야 함 (선 폭 > 0, 색상 유효)
- `bounds`가 비어있지 않아야 함

### 4.2 ShapeType (도형 타입 열거형)

| 타입 | 최소 꼭짓점 | 닫힌 도형 | 텍스트 지원 | 설명 |
|------|-----------|----------|-----------|------|
| `LINE` | 2 | X | X | 직선 (두 끝점) |
| `RECTANGLE` | 2 | O | X | 사각형 (대각선 두 꼭짓점) |
| `ELLIPSE` | 2 | O | X | 타원 (바운딩 박스 두 꼭짓점) |
| `ARROW` | 2 | X | X | 화살표 (시작점 + 끝점) |
| `POLYGON` | 3+ | O | X | 다각형 (N개 꼭짓점) |
| `TEXT_BOX` | 2 | O | O | 텍스트 박스 (사각형 + 텍스트) |

### 4.3 ShapeGeometry (도형 기하 정보)

도형의 형태를 정의하는 꼭짓점 및 제어점 집합입니다.

| 프로퍼티 | 타입 | 설명 |
|---------|------|------|
| `vertices` | List\<PointEMU\> | 꼭짓점 리스트 (EMU 좌표) |
| `controlPoints` | List\<PointEMU\> | 베지어 제어점 (향후 확장, 초기에는 빈 리스트) |

**PointEMU**: EMU 좌표계의 점을 나타내는 불변 데이터 클래스입니다. **Layout Module(`domain/layout/model/PointEMU.kt`)에서 정의**되며, Shape Module은 이를 사용합니다. DDD(Domain Driven Design) 원칙에 따라 Layout Module이 좌표 타입의 **Shared Kernel** 역할을 합니다. `RectEMU`, `Point2D`, `Rectangle2D` 등 기존 좌표 타입과 동일한 패키지에 위치합니다.

| 프로퍼티 | 타입 | 설명 |
|---------|------|------|
| `x` | Int | EMU X 좌표 |
| `y` | Int | EMU Y 좌표 |

**도형별 꼭짓점 해석**:
- **LINE/ARROW**: `vertices[0]` = 시작점, `vertices[1]` = 끝점
- **RECTANGLE/ELLIPSE/TEXT_BOX**: `vertices[0]` = 좌상단, `vertices[1]` = 우하단
- **POLYGON**: `vertices[0..N-1]` = 순서대로 연결되는 꼭짓점

### 4.4 ShapeStyle (도형 스타일)

도형의 시각적 속성을 정의합니다. 불변 패턴 (Immutable)으로 설계하여 스레드 안전성을 보장합니다.

**LineStyle** (선 스타일):

| 프로퍼티 | 타입 | 기본값 | 설명 |
|---------|------|-------|------|
| `color` | Int | Color.BLACK | 선 색상 (ARGB) |
| `width` | Float | 2.0f | 선 두께 (Points) |
| `dashPattern` | LineDash | SOLID | 선 패턴 |
| `capStyle` | LineCap | ROUND | 선 끝 모양 |
| `joinStyle` | LineJoin | ROUND | 선 연결 모양 |

**FillStyle** (채우기 스타일):

| 프로퍼티 | 타입 | 기본값 | 설명 |
|---------|------|-------|------|
| `type` | FillType | NONE | 채우기 타입 (NONE, SOLID) |
| `color` | Int | Color.WHITE | 채우기 색상 (ARGB) |
| `alpha` | Int | 255 | 채우기 투명도 (0-255) |

### 4.5 ShapeTransform (도형 변환)

도형에 적용되는 아핀 변환을 나타냅니다.

| 프로퍼티 | 타입 | 기본값 | 설명 |
|---------|------|-------|------|
| `offsetX` | Int | 0 | X 이동량 (EMU) |
| `offsetY` | Int | 0 | Y 이동량 (EMU) |
| `rotation` | Float | 0f | 회전 각도 (도 단위, 시계 방향) |
| `scaleX` | Float | 1f | X 스케일 |
| `scaleY` | Float | 1f | Y 스케일 |

**IDENTITY**: 변환 없음 (`offsetX=0, offsetY=0, rotation=0, scaleX=1, scaleY=1`)

### 4.6 좌표계

모든 도형 좌표는 EMU (English Metric Unit)로 저장됩니다.

| 좌표계 | 단위 | 용도 |
|--------|------|------|
| **EMU** | Int | 도메인 모델 저장, .docx 표준 호환 |
| **Screen Pixel** | Float | 렌더링, 입력 이벤트 처리 |

**좌표 타입 소유권**: EMU 좌표 관련 타입(`PointEMU`, `RectEMU`)은 Layout Module(`domain/layout/model/`)에서 정의합니다. Shape Module은 이들을 import하여 사용하며, 자체적으로 좌표 타입을 정의하지 않습니다.

**좌표 변환**: 반드시 `CoordinateSystem` 및 `PositionCalculator`를 통해서만 수행합니다.
- 입력 시: `CoordinateSystem.pixelToEMU(pixel, dpi)` (Screen -> EMU)
- 렌더링 시: `CoordinateSystem.emuToPixel(emu, dpi)` (EMU -> Screen)

---

## 5. 모듈 구조

### 5.1 패키지 구조

Legacy Layer 시스템(LayerManager, CompositeRenderer 등)은 DOCUNOTE-110에서 완전 삭제되었으므로, `presentation/rendering/layer/` 경로 자체가 코드베이스에 존재하지 않습니다. Shape Module은 Compose 경로와 RenderingPipeline 순차 렌더링 경로만 사용합니다.

```
com.starpiece.docunote/
├── domain/
│   ├── layout/
│   │   └── model/
│   │       ├── PointEMU.kt               # EMU 좌표 점 (Layout Module 소속, Shape Module에서 사용)
│   │       ├── RectEMU.kt                # EMU 좌표 사각형 (독립 파일, DOCUNOTE-111)
│   │       ├── DocumentPosition.kt       # 문서 위치
│   │       ├── Point2D.kt                # 플랫폼 독립 2D 점
│   │       ├── Rectangle2D.kt            # 플랫폼 독립 2D 사각형
│   │       └── ...                       # 기타 Layout Module 모델
│   └── shape/
│       ├── model/
│       │   ├── ShapeElement.kt           # ParagraphElement 구현체
│       │   ├── ShapeType.kt              # 도형 타입 열거형
│       │   ├── ShapeGeometry.kt          # 꼭짓점/제어점 (PointEMU 사용)
│       │   ├── ShapeStyle.kt             # 선 스타일 + 채우기 스타일
│       │   ├── ShapeTransform.kt         # 변환 정보
│       │   └── HandlePosition.kt         # 편집 핸들 위치
│       ├── ShapeEngine.kt               # 도형 CRUD 인터페이스
│       └── ShapeEngineImpl.kt           # ShapeEngine 구현체
├── application/
│   └── viewmodel/
│       └── ShapeViewModel.kt            # 도형 상태 관리
├── presentation/
│   ├── shape/
│   │   └── rendering/
│   │       └── ShapeRenderer.kt         # Canvas 기반 도형 렌더링
│   └── compose/
│       └── editor/
│           └── layers/
│               └── ShapeLayer.kt        # Compose 렌더링 레이어 (liveShape)
└── di/
    └── EditorDependencies.kt            # ShapeEngine, ShapeRenderer 추가
```

**v1.3 변경 사항**: `PointEMU.kt`는 `domain/shape/model/`이 아닌 `domain/layout/model/`에 배치됩니다. DDD 원칙에 따라 Layout Module이 좌표 타입(PointEMU, RectEMU, Point2D, Rectangle2D 등)의 Shared Kernel 역할을 하며, Shape Module은 이를 import하여 사용합니다. DOCUNOTE-111에서 Layout Module 파일 조직이 정돈되어 `RectEMU.kt`가 `DocumentPosition.kt`에서 분리된 독립 파일로 존재하며, `PointEMU.kt`도 동일한 패턴으로 독립 파일로 추가됩니다.

**참고**: v1.0에서 계획했던 `presentation/rendering/layer/ShapeLayer.kt`(Legacy Layer 구현)는 대상 시스템(LayerManager/CompositeRenderer)이 DOCUNOTE-110에서 삭제되어 해당 없음.

### 5.2 Handwriting Module과의 구조 병렬성

| Handwriting Module | Shape Module | 역할 |
|-------------------|-------------|------|
| `domain/handwriting/model/Stroke.kt` | `domain/shape/model/ShapeElement.kt` | 도메인 모델 |
| `domain/handwriting/model/PenType.kt` | `domain/shape/model/ShapeType.kt` | 타입 열거형 |
| `domain/handwriting/model/PenConfig.kt` | `domain/shape/model/ShapeStyle.kt` | 스타일 설정 |
| `domain/handwriting/StrokeEngine.kt` | `domain/shape/ShapeEngine.kt` | 엔진 인터페이스 |
| `domain/handwriting/StrokeEngineImpl.kt` | `domain/shape/ShapeEngineImpl.kt` | 엔진 구현 |
| `presentation/handwriting/rendering/HandwritingRenderer.kt` | `presentation/shape/rendering/ShapeRenderer.kt` | 렌더러 |
| `presentation/compose/editor/layers/InkLayer.kt` | `presentation/compose/editor/layers/ShapeLayer.kt` | Compose 레이어 |
| *(삭제됨: Legacy HandwritingLayer)* | *해당 없음* | *Legacy Layer 시스템 - DOCUNOTE-110에서 삭제* |
| `application/viewmodel/HandwritingViewModel.kt` | `application/viewmodel/ShapeViewModel.kt` | ViewModel |

---

## 6. 인터페이스 설계

### 6.1 ShapeEngine 인터페이스

도형의 생성, 조회, 수정, 삭제를 담당하는 도메인 레이어 인터페이스입니다.

```kotlin
interface ShapeEngine {
    // 생성
    fun createShape(
        type: ShapeType,
        startEMU: PointEMU,
        endEMU: PointEMU,
        targetParagraph: Paragraph
    ): ShapeElement

    // 조회
    fun getShape(shapeId: String): ShapeElement?
    fun getShapesInParagraph(paragraph: Paragraph): List<ShapeElement>

    // 수정
    fun updateGeometry(shapeId: String, geometry: ShapeGeometry)
    fun updateStyle(shapeId: String, style: ShapeStyle)
    fun applyTransform(shapeId: String, transform: ShapeTransform)

    // 삭제
    fun deleteShape(shapeId: String): Boolean
}
```

**책임 범위**:
- Document 구조와의 통합 (Paragraph.addElement/removeElement)
- 도형 유효성 검증
- 바운딩 박스 자동 계산

**의존성**: `Document` (도메인 엔티티)

### 6.2 ShapeRenderer

Canvas API를 사용하여 도형을 렌더링하는 Presentation 레이어 클래스입니다.

두 가지 렌더링 경로를 명확히 구분합니다.

```kotlin
class ShapeRenderer(private val dpi: Float) {
    /**
     * 완성된 도형 렌더링 (RenderingPipeline에서 호출)
     *
     * RenderingPipeline.renderDocumentOnlyWithTransform() 내부에서
     * ShapeElement를 순회하며 호출합니다.
     * Canvas는 android.graphics.Canvas (nativeCanvas)입니다.
     * TransformState는 RenderingPipeline이 이미 적용한 상태입니다.
     */
    fun renderShapeElement(canvas: Canvas, element: ShapeElement)

    /**
     * 드로잉 중인 임시 도형 렌더링 (Compose ShapeLayer에서 직접 호출)
     *
     * Compose Canvas.drawIntoCanvas { nativeCanvas } 내에서 호출됩니다.
     * TransformState는 ShapeLayer에서 Canvas Transform으로 적용합니다.
     */
    fun renderLiveShape(
        canvas: Canvas,
        type: ShapeType,
        start: PointEMU,
        end: PointEMU,
        style: ShapeStyle
    )

    /**
     * 선택된 도형의 편집 핸들 렌더링 (Compose ShapeLayer에서 직접 호출)
     */
    fun renderHandles(canvas: Canvas, element: ShapeElement)

    // 캐시 관리
    fun invalidateCache(shapeId: String)
    fun clearCache()
}
```

**렌더링 전략**:
- **Paint 풀링**: LineStyle/FillStyle 별 Paint 객체 재사용
- **Path 캐싱**: 도형별 Path 객체를 LRU 캐시에 보관
- **DPI 기반 변환**: EMU -> Pixel 변환 후 Canvas에 렌더링
- **TransformState**:
  - 완성된 도형: RenderingPipeline이 Canvas Transform 적용 후 호출 (ShapeRenderer는 Transform 무관)
  - liveShape: Compose ShapeLayer가 Canvas Transform 적용 후 호출

### 6.3 ShapeViewModel

Application 레이어에서 UI와 도메인 로직을 연결하는 ViewModel입니다.

```kotlin
class ShapeViewModel(
    private val shapeEngine: ShapeEngine
) : ViewModel() {
    // 상태 (StateFlow)
    val shapeMode: StateFlow<ShapeMode>
    val selectedShapeType: StateFlow<ShapeType>
    val currentStyle: StateFlow<ShapeStyle>
    val selectedShapeId: StateFlow<String?>

    // 도형 그리기
    fun startDrawing(type: ShapeType)
    fun commitShape(startEMU: PointEMU, endEMU: PointEMU, paragraph: Paragraph)
    fun cancelDrawing()

    // 도형 선택/편집
    fun selectShape(shapeId: String)
    fun deselectShape()
    fun deleteSelectedShape()
    fun updateSelectedStyle(style: ShapeStyle)

    // 도형 변환
    fun moveSelectedShape(deltaX: Int, deltaY: Int)
    fun resizeSelectedShape(handle: HandlePosition, deltaX: Int, deltaY: Int)
    fun rotateSelectedShape(angleDelta: Float)
}
```

**ShapeMode 상태 머신**:

```mermaid
stateDiagram-v2
    [*] --> IDLE

    IDLE --> DRAWING: startDrawing()
    DRAWING --> IDLE: cancelDrawing()
    DRAWING --> IDLE: commitShape()

    IDLE --> SELECTED: selectShape()
    SELECTED --> IDLE: deselectShape()
    SELECTED --> IDLE: deleteSelectedShape()
    SELECTED --> MOVING: moveSelectedShape()
    SELECTED --> RESIZING: resizeSelectedShape()
    SELECTED --> ROTATING: rotateSelectedShape()

    MOVING --> SELECTED: 이동 완료
    RESIZING --> SELECTED: 크기 조절 완료
    ROTATING --> SELECTED: 회전 완료
```

---

## 7. 레이어 통합

### 7.1 렌더링 아키텍처 구조

**v1.3 현재 상태**: DOCUNOTE-110에서 Legacy Layer 시스템이 완전 삭제되어, 현재 Docunote의 렌더링 아키텍처는 단일 경로만 존재합니다.

**렌더링 아키텍처 구성**:

1. **RenderingPipeline 단일 인스턴스**
   - `EditorDependencies` factory에서 생성되는 단일 RenderingPipeline만 존재
   - 생성자: `RenderingPipeline(positionCalculator, textRenderer, cursorRenderer, handwritingRenderer, viewportManager, renderCache, paintPool, backgroundRenderer)`
   - `renderDocumentOnlyWithTransform()` 메서드가 Document를 순회하며 ParagraphElement 타입별로 직접 렌더링

2. **Compose UI 레이어**
   - EditorCanvas 내 Box 구조에서 zIndex 기반 레이어 배치
   - TextLayer(Z=0)가 `drawIntoCanvas { nativeCanvas }` 패턴으로 RenderingPipeline 호출
   - 각 Compose 레이어(InkLayer, ShapeLayer 등)가 실시간 콘텐츠를 독립적으로 렌더링

3. **Legacy 시스템 부재**
   - `LayerManager`, `CompositeRenderer`, `RenderingPipelineFactory`, `Layer` 인터페이스 등은 DOCUNOTE-110에서 삭제됨
   - `InputHandlerManager`, `ShapeDrawingHandler` 등 Legacy 입력 시스템도 삭제됨
   - 코드베이스에 더 이상 존재하지 않으므로, Shape Module은 이들에 대한 고려가 불필요

**Shape Module은 Compose 경로와 RenderingPipeline 순차 렌더링 경로만 구현**합니다.

### 7.2 EditorCanvas 레이어 스택 (Compose)

| zIndex | 레이어 | 상태 | 렌더링 대상 |
|--------|--------|------|------------|
| -1f | BasicTextField | 구현 완료 | off-screen, IME only |
| 0f | TextLayer | 구현 완료 | 텍스트 + 완성된 손글씨 + **완성된 도형** (RenderingPipeline 경유) |
| 1f | SelectionLayer | 구현 완료 | 선택 영역 하이라이트 |
| 2f | InkLayer | 구현 완료 | liveStroke (실시간 손글씨) |
| **2.5f** | **ShapeLayer** | **신규** | **liveShape (실시간 도형 프리뷰) + 선택 핸들** |
| 3f | CursorLayer | 구현 완료 | 커서 |
| 5f | UnifiedGestureLayer | 구현 완료 | 모든 입력 제스처 처리 |

**Z-Order 근거**: 도형은 손글씨(InkLayer, Z=2f) 위에, 커서(CursorLayer, Z=3f) 아래에 렌더링됩니다.
- 도형은 구조화된 요소이므로 자유로운 손글씨보다 상위에 표시
- 커서는 항상 최상위에 있어야 사용자가 편집 위치를 인식
- UnifiedGestureLayer(Z=5f)는 모든 입력을 가로채므로 최상위 유지

### 7.3 하이브리드 렌더링 전략 (InkLayer 패턴 적용)

Shape Module은 InkLayer/HandwritingRenderer의 검증된 하이브리드 렌더링 패턴을 그대로 적용합니다.

**패턴 비교**:

```
[손글씨 패턴 - 검증 완료]
실시간(liveStroke): EditorCanvas state -> InkLayer(Z=2) -> CanvasStrokeRenderer.draw()
완성된 스트로크:    Document -> Compose TextLayer(Z=0) -> nativeCanvas
                   -> RenderingPipeline.renderDocumentOnlyWithTransform()
                   -> renderHandwritingLayer() -> HandwritingRenderer.renderDrawingElement()

[도형 패턴 - 신규, 동일 구조]
실시간(liveShape):  EditorCanvas state -> ShapeLayer(Z=2.5) -> ShapeRenderer.renderLiveShape()
완성된 도형:        Document -> Compose TextLayer(Z=0) -> nativeCanvas
                   -> RenderingPipeline.renderDocumentOnlyWithTransform()
                   -> renderShapeLayer() -> ShapeRenderer.renderShapeElement()
```

**완성된 도형이 TextLayer를 통해 렌더링되는 이유**:
- Compose TextLayer는 `drawIntoCanvas { nativeCanvas }` 패턴으로 `RenderingPipeline.renderDocumentOnlyWithTransform()` 호출
- 이 메서드가 Document를 순회하며 모든 ParagraphElement를 타입별로 분기 렌더링 (Run -> TextRenderer, DrawingElement -> HandwritingRenderer, ShapeElement -> ShapeRenderer)
- 따라서 도형 전용 Compose Layer를 따로 만들어 완성된 도형을 렌더링할 필요 없음

### 7.4 Compose ShapeLayer (Composable)

```kotlin
@Composable
fun ShapeLayer(
    liveShapeState: LiveShapeState?,
    selectedShapeElement: ShapeElement?,
    shapeRenderer: ShapeRenderer,
    transformState: TransformState,
    modifier: Modifier = Modifier
)
```

**책임 (SRP)**:
- liveShape 실시간 프리뷰 렌더링 (도형 그리기 중)
- 선택된 도형의 편집 핸들 렌더링
- TransformState 기반 Canvas Transform 적용 (Content -> Screen 변환)

**렌더링하지 않는 것**:
- 완성된 도형 (RenderingPipeline 경로에서 처리)

**EditorCanvas 통합 위치**: InkLayer(Z=2f)와 CursorLayer(Z=3f) 사이.

```
// EditorCanvas.kt 내 Box
TextLayer(...)          // zIndex(0f)  - 텍스트 + 완성된 손글씨 + 완성된 도형 (RenderingPipeline 경유)
SelectionLayer(...)     // zIndex(1f)
InkLayer(...)           // zIndex(2f)  - liveStroke만
ShapeLayer(...)         // zIndex(2.5f) - liveShape + 선택 핸들 <-- 신규
CursorLayer(...)        // zIndex(3f)
UnifiedGestureLayer(...)// zIndex(5f)
```

---

## 8. 입력 처리

### 8.1 UnifiedGestureLayer 확장 (단일 입력 경로)

Legacy 입력 시스템(`InputHandlerManager`, `ShapeDrawingHandler` 등)은 DOCUNOTE-110에서 완전히 삭제되었습니다. 도형 입력은 `UnifiedGestureLayer`만 확장하여 처리합니다.

현재 `InputMode.ShapeDrawing`이 이미 정의되어 있습니다. `UnifiedGestureLayer`를 확장하여 `ShapeDrawing` 모드의 제스처를 처리합니다.

```mermaid
flowchart TD
    UGL[UnifiedGestureLayer]

    UGL --> |"inputMode == TextInput"| TG[텍스트 제스처<br/>Tap/LongPress/Drag]
    UGL --> |"inputMode == HandwritingInput"| HG[손글씨 제스처<br/>Touch Down/Move/Up]
    UGL --> |"inputMode == ShapeDrawing"| SG[도형 제스처<br/>Touch Down/Move/Up]
    UGL --> |"stylus 항상"| HW[손글씨 입력]
    UGL --> |"eraser 항상"| ER[지우개]

    SG --> |"ShapeMode == IDLE"| SD[도형 그리기 시작]
    SG --> |"ShapeMode == SELECTED"| SM[도형 선택/이동/크기조절]
```

### 8.2 UnifiedGestureLayer 확장

`UnifiedGestureLayer`에 다음 콜백 파라미터가 추가됩니다:

| 콜백 | 시점 | 데이터 |
|------|------|--------|
| `onShapeDrawStart` | 터치 다운 (ShapeDrawing 모드) | PointEMU (EMU 좌표) |
| `onShapeDrawMove` | 터치 이동 (ShapeDrawing 모드) | PointEMU (EMU 좌표) |
| `onShapeDrawEnd` | 터치 업 (ShapeDrawing 모드) | - |
| `onShapeTap` | 탭 (ShapeDrawing 모드) | Offset (Screen 좌표) |

**좌표 변환**: UnifiedGestureLayer 내부에서 Screen -> Content 좌표 변환(`transformState.screenToContent()`) 후, Content -> EMU 변환(`CoordinateSystem.pixelToEMU()`)하여 콜백에 전달합니다. 이는 손글씨 입력(onHandwritingStart/Move/End)과 동일한 패턴입니다.

### 8.3 도형 그리기 입력 시퀀스

```mermaid
sequenceDiagram
    participant User
    participant UGL as UnifiedGestureLayer
    participant EC as EditorCanvas
    participant SVM as ShapeViewModel
    participant SEng as ShapeEngine
    participant Doc as Document

    User->>UGL: Touch Down (ShapeDrawing 모드)
    UGL->>UGL: Screen -> Content -> EMU 변환
    UGL->>EC: onShapeDrawStart(startEMU)
    EC->>SVM: 시작점 저장, liveShape 생성

    loop Touch Move
        User->>UGL: Touch Move
        UGL->>UGL: Screen -> Content -> EMU 변환
        UGL->>EC: onShapeDrawMove(currentEMU)
        EC->>EC: liveShape 업데이트 (실시간 프리뷰)
    end

    User->>UGL: Touch Up
    UGL->>EC: onShapeDrawEnd()
    EC->>SVM: commitShape(startEMU, endEMU, paragraph)
    SVM->>SEng: createShape(type, start, end, paragraph)
    SEng->>Doc: paragraph.addElement(shapeElement)
    SVM->>SVM: updateState()
```

### 8.4 도형 선택/편집 입력 시퀀스

```mermaid
sequenceDiagram
    participant User
    participant UGL as UnifiedGestureLayer
    participant EC as EditorCanvas
    participant SVM as ShapeViewModel
    participant SR as ShapeRenderer

    User->>UGL: Tap (ShapeDrawing 모드)
    UGL->>EC: onShapeTap(screenOffset)
    EC->>EC: 도형 히트 테스트
    alt 도형 내부 탭
        EC->>SVM: selectShape(shapeId)
        SVM->>SVM: shapeMode = SELECTED
        EC->>SR: renderHandles(canvas, element)
    else 빈 영역 탭
        EC->>SVM: deselectShape()
        SVM->>SVM: shapeMode = IDLE
    end

    Note over User, SR: 도형 선택 후 드래그

    User->>UGL: Drag Start (on handle)
    alt 핸들 위 드래그
        EC->>SVM: resizeSelectedShape(handle, deltaX, deltaY)
        SVM->>SVM: shapeMode = RESIZING
    else 도형 내부 드래그
        EC->>SVM: moveSelectedShape(deltaX, deltaY)
        SVM->>SVM: shapeMode = MOVING
    end

    User->>UGL: Drag End
    SVM->>SVM: shapeMode = SELECTED
```

---

## 9. 직렬화

### 9.1 Kotlinx Serialization 다형적 직렬화

`ParagraphElement`는 `@Serializable sealed interface`이므로, 새로운 `ShapeElement` 구현체를 추가하면 Kotlinx Serialization이 자동으로 다형적 직렬화를 처리합니다.

```kotlin
@Serializable
@SerialName("ShapeElement")
data class ShapeElement(
    override val id: String = UUID.randomUUID().toString(),
    val shapeType: ShapeType,
    val geometry: ShapeGeometry,
    val style: ShapeStyle,
    val transform: ShapeTransform = ShapeTransform.IDENTITY,
    var bounds: RectEMU = RectEMU.empty()
) : ParagraphElement
```

**`@SerialName` 사용**: `"ShapeElement"` 식별자로 JSON에서 타입을 구분합니다. 기존 `Run`과 `DrawingElement`의 식별자와 충돌하지 않습니다.

### 9.2 JSON 직렬화 형태 (예시)

```json
{
  "type": "ShapeElement",
  "id": "uuid-shape-001",
  "shapeType": "RECTANGLE",
  "geometry": {
    "vertices": [
      { "x": 914400, "y": 914400 },
      { "x": 2743200, "y": 1828800 }
    ],
    "controlPoints": []
  },
  "style": {
    "lineStyle": {
      "color": -16777216,
      "width": 2.0,
      "dashPattern": "SOLID",
      "capStyle": "ROUND",
      "joinStyle": "ROUND"
    },
    "fillStyle": {
      "type": "NONE",
      "color": -1,
      "alpha": 255
    }
  },
  "transform": {
    "offsetX": 0,
    "offsetY": 0,
    "rotation": 0.0,
    "scaleX": 1.0,
    "scaleY": 1.0
  },
  "bounds": {
    "left": 914400,
    "top": 914400,
    "right": 2743200,
    "bottom": 1828800
  }
}
```

### 9.3 역호환성

- 기존 JSON 파일(ShapeElement가 없는 문서)은 100% 호환됩니다.
- `ParagraphElement`가 sealed interface이므로, 이전 버전 JSON에서 `ShapeElement` 타입이 없어도 역직렬화에 문제 없습니다.
- 새 버전에서 저장한 JSON을 이전 버전에서 열면 `ShapeElement`가 unknown 타입으로 처리되므로, 버전 체크가 필요합니다.

---

## 10. 다른 모듈과의 의존 관계

### 10.1 모듈 의존성 다이어그램

```mermaid
flowchart TD
    subgraph "Shape Module"
        SVM[ShapeViewModel]
        SEng[ShapeEngine]
        SR[ShapeRenderer]
        CSL[ShapeLayer Compose]
    end

    subgraph "Layout Module"
        CS[CoordinateSystem]
        PC[PositionCalculator]
        LE[LayoutEngine]
        PEMU["PointEMU / RectEMU<br/>(domain/layout/model/)"]
    end

    subgraph "Rendering Module"
        RP["RenderingPipeline<br/>(순차 렌더링)"]
    end

    subgraph "Text Editor Module"
        Doc[Document]
        Para[Paragraph]
        PE[ParagraphElement]
    end

    subgraph "UI Module"
        EC[EditorCanvas]
        TL["TextLayer (Compose)"]
        UGL[UnifiedGestureLayer]
        TP[ToolbarPanel]
    end

    subgraph "DI"
        ED[EditorDependencies]
    end

    %% Shape -> Layout
    SR --> CS
    SR --> PC
    SEng --> LE
    SEng --> PEMU
    SR --> PEMU

    %% Shape -> Text Editor (Domain Entities)
    SEng --> Doc
    SEng --> Para

    %% 완성된 도형 렌더링 경로
    TL -->|"nativeCanvas"| RP
    RP -->|"ShapeElement 순회 시"| SR

    %% 실시간 도형 렌더링 경로
    CSL -->|"liveShape 직접 렌더링"| SR

    %% UI -> Shape
    EC --> CSL
    UGL -.-> SVM
    TP -.-> SVM

    %% DI
    ED --> SEng
    ED --> SR
```

### 10.2 의존성 방향 상세

| 의존 소스 | 의존 대상 | 인터페이스 | 용도 |
|----------|----------|-----------|------|
| ShapeEngine | Document, Paragraph | 도메인 엔티티 | 도형을 Paragraph에 추가/제거 |
| ShapeEngine | LayoutEngine | 인터페이스 | 도형 추가 시 레이아웃 무효화 |
| ShapeElement, ShapeGeometry | PointEMU (Layout Module) | 데이터 타입 | 도형 꼭짓점/제어점 좌표 표현 |
| ShapeElement | RectEMU (Layout Module) | 데이터 타입 | 도형 바운딩 박스 표현 |
| ShapeRenderer | CoordinateSystem | 유틸리티 | EMU -> Pixel 변환 |
| ShapeRenderer | PositionCalculator | 인터페이스 | 도형 위치 계산 |
| ShapeLayer (Compose) | ShapeRenderer | 클래스 | liveShape 렌더링 위임 |
| RenderingPipeline | ShapeRenderer | 클래스 | 완성된 도형 렌더링 위임 |
| ShapeViewModel | ShapeEngine | 인터페이스 | 도형 CRUD 위임 |
| EditorCanvas | ShapeLayer (Compose) | Composable | 레이어 배치 |
| UnifiedGestureLayer | ShapeViewModel | ViewModel | 도형 입력 콜백 |
| EditorDependencies | ShapeEngine, ShapeRenderer | 인터페이스/클래스 | DI 주입 |

**참고**: v1.0에서 계획했던 Legacy 의존성(ShapeLayer(Legacy) -> LayerManager, RenderingPipelineFactory -> ShapeLayer(Legacy))은 대상 시스템이 DOCUNOTE-110에서 삭제되어 해당 없음.

### 10.3 기존 모듈 변경 영향

| 모듈/클래스 | 변경 유형 | 설명 |
|------------|----------|------|
| `domain/layout/model/PointEMU.kt` | **신규 파일** | Layout Module에 PointEMU 데이터 클래스 추가 (좌표 Shared Kernel) |
| `ParagraphElement.kt` | 변경 없음 | sealed interface에 구현체 추가 (자동) |
| `Paragraph.kt` | 변경 없음 | `addElement()` 이미 다형적 |
| `EditorDependencies.kt` | 프로퍼티 추가 | `shapeEngine`, `shapeRenderer` 추가 |
| `ViewModelModule.kt` | ViewModel 등록 | `ShapeViewModel` 등록 |
| `DomainModule.kt` | 엔진 등록 | `ShapeEngine` 등록 |
| `RenderingPipeline.kt` | 렌더링 메서드 추가 | `renderShapeLayer()` 메서드 추가 (DrawingElement 패턴 동일) |
| `EditorCanvas.kt` | Composable 추가 | ShapeLayer 배치 (zIndex 2.5f) |
| `UnifiedGestureLayer.kt` | 콜백 추가 | 도형 제스처 콜백 파라미터 추가 |
| `DefaultGestureManager.kt` | 상태 머신 확장 | ShapeDrawing 모드 제스처 처리 추가 |
| `ToolbarPanel.kt` | UI 추가 | 도형 도구 탭/패널 추가 |
| `InputMode.kt` | 변경 없음 | `ShapeDrawing` 이미 정의됨 |

**참고**: v1.0에서 변경 대상이던 `RenderingPipelineFactory.kt`, `LayerManager.kt`, `CompositeRenderer.kt`는 DOCUNOTE-110에서 삭제되어 해당 없음.

---

## 11. 데이터 흐름

### 11.1 도형 생성 흐름

```mermaid
flowchart LR
    subgraph "입력"
        TD[Touch Down<br/>Screen 좌표]
        TM[Touch Move<br/>Screen 좌표]
        TU[Touch Up<br/>Screen 좌표]
    end

    subgraph "좌표 변환"
        SC[Screen -> Content<br/>TransformState]
        CE[Content -> EMU<br/>CoordinateSystem]
    end

    subgraph "처리"
        SVM[ShapeViewModel<br/>commitShape]
        SEng[ShapeEngine<br/>createShape]
    end

    subgraph "저장"
        SE[ShapeElement<br/>도메인 모델]
        Para[Paragraph<br/>addElement]
        Doc[Document]
    end

    subgraph "렌더링 (하이브리드)"
        SF[StateFlow 갱신]
        CSL["ShapeLayer (Z=2.5)<br/>liveShape 제거"]
        TL["TextLayer (Z=0)<br/>RenderingPipeline 경유"]
        SR[ShapeRenderer]
        Canvas[Canvas]
    end

    TD --> SC --> CE --> SVM
    TM --> SC
    TU --> SC --> CE --> SVM
    SVM --> SEng --> SE --> Para --> Doc
    Doc --> SF --> TL --> SR --> Canvas
    SF --> CSL
```

### 11.2 도형 로드 -> 렌더링 흐름

1. **Document 로드**: `DocumentRepository.load()`
2. **ShapeElement 존재**: `Paragraph.elements` 내에 ShapeElement 포함
3. **렌더링 트리거**: `RenderingViewModel.triggerRender()` -> Compose TextLayer recomposition
4. **TextLayer 렌더링**: `RenderingPipeline.renderDocumentOnlyWithTransform()` 호출
5. **ShapeElement 분기**: 순회 중 `element is ShapeElement` 감지 -> `ShapeRenderer.renderShapeElement()` 위임
6. **Canvas 출력**: EMU -> Pixel 변환 후 `Canvas.drawPath()` / `Canvas.drawRect()` 등

### 11.3 도형 편집 흐름

```mermaid
flowchart TD
    subgraph "선택"
        Tap[Tap 이벤트]
        HT[히트 테스트<br/>ShapeElement.containsPoint]
        Select[ShapeViewModel.selectShape]
    end

    subgraph "편집"
        Drag[Drag 이벤트]
        Handle[HandlePosition 판단]
        Move[moveSelectedShape]
        Resize[resizeSelectedShape]
        Rotate[rotateSelectedShape]
    end

    subgraph "반영"
        Update[ShapeEngine.applyTransform]
        Bounds[updateBounds]
        Render[렌더링 갱신]
    end

    Tap --> HT --> Select
    Select --> Drag
    Drag --> Handle
    Handle --> |도형 내부| Move
    Handle --> |핸들 위| Resize
    Handle --> |회전 핸들| Rotate
    Move --> Update --> Bounds --> Render
    Resize --> Update
    Rotate --> Update
```

---

## 12. .docx 호환성 고려

### 12.1 ISO/IEC 29500 DrawingML 매핑 전략

Shape Module의 도메인 모델은 ISO/IEC 29500 표준의 DrawingML 구조와 다음과 같이 매핑됩니다. 이 매핑은 Phase 3+ .docx 직렬화 구현 시 별도의 직렬화 레이어에서 처리됩니다.

**XML 구조** (.docx 내부):
```
w:r -> w:drawing -> wp:inline (or wp:anchor) -> a:graphic -> a:graphicData -> wps:wsp
```

### 12.2 도메인 모델 -> DrawingML 요소 매핑

| Docunote 도메인 모델 | DrawingML 요소 | 설명 |
|---------------------|---------------|------|
| `ShapeElement` | `wps:wsp` (CT_WordprocessingShape) | 도형 최상위 요소 |
| `ShapeElement` (Paragraph 내) | `w:drawing` + `wp:inline` or `wp:anchor` | WordprocessingML Drawing 래퍼 |
| `ShapeGeometry.vertices` | `a:custGeom` / `a:prstGeom` | 사전 정의 도형 또는 커스텀 기하 |
| `ShapeStyle.lineStyle` | `a:ln` (CT_LineProperties) | 선 속성 |
| `ShapeStyle.fillStyle` | `a:solidFill` / `a:noFill` | 채우기 속성 |
| `ShapeTransform` | `a:xfrm` (CT_Transform2D) | 아핀 변환 (offset, extent, rotation) |
| `ShapeElement.bounds` | `a:ext` (CT_PositiveSize2D) | 크기 (EMU) |
| `PointEMU` | `a:off` (CT_Point2D) | 위치 (EMU) |

### 12.3 ShapeType -> DrawingML prstGeom 매핑

| ShapeType | DrawingML prstGeom | 비고 |
|-----------|--------------------|------|
| `LINE` | `a:prstGeom prst="line"` | - |
| `RECTANGLE` | `a:prstGeom prst="rect"` | - |
| `ELLIPSE` | `a:prstGeom prst="ellipse"` | - |
| `ARROW` | `a:prstGeom prst="rightArrow"` | 방향별 변형 존재 |
| `POLYGON` | `a:custGeom` | 커스텀 기하로 표현 |
| `TEXT_BOX` | `wps:txbx` + `a:prstGeom prst="rect"` | 텍스트 박스 추가 |

### 12.4 매핑 방향

도메인 모델과 .docx 직렬화 포맷을 분리하는 것이 핵심 설계 원칙입니다 (SRP).

- **저장 시**: `ShapeElement` -> 직렬화 매핑 레이어 -> DrawingML XML
- **로드 시**: DrawingML XML -> 직렬화 매핑 레이어 -> `ShapeElement`

이 매핑 레이어는 Document Management Module의 .docx 직렬화 구현 시 추가됩니다.

---

## 13. 설계 결정

### 13.1 주요 결정 및 근거

| 결정 | 근거 | Trade-offs |
|------|------|------------|
| **Option B (새로운 ShapeElement)** | SOLID 원칙 최적 준수, Handwriting 패턴 일관성 | .docx 매핑 레이어 추가 필요 |
| **EMU 좌표계 저장** | .docx 표준 호환성, 해상도 독립적 | Pixel 변환 오버헤드 |
| **불변 ShapeStyle** | 스레드 안전성, 예측 가능성 | 새 인스턴스 생성 비용 |
| **Paint 풀링** | Paint 생성 비용 감소, GC 압박 제거 | 상태 공유 주의 |
| **Path 캐싱** | 도형 Path 재계산 방지 | 메모리 사용량 |
| **Compose 경로만 구현** | Legacy Layer 시스템이 DOCUNOTE-110에서 완전 삭제되어 유일한 경로 | 없음 (Legacy 시스템 자체가 부재) |
| **하이브리드 렌더링 (InkLayer 패턴)** | 검증된 패턴 재사용, liveShape/완성 도형의 렌더링 경로 분리 | RenderingPipeline 변경 필요 |
| **UnifiedGestureLayer만 확장** | 실제 사용되는 유일한 입력 처리 경로 | UnifiedGestureLayer 복잡도 증가 |
| **ShapeMode 상태 머신** | 도형 편집 상태의 명확한 전이 관리 | 상태 관리 복잡도 |
| **PointEMU를 Layout Module에 배치** (v1.3) | DDD Shared Kernel 원칙, RectEMU/Point2D 등 기존 좌표 타입과 일관된 패키지, Layout Module이 좌표 타입의 단일 소유자 | Shape Module이 Layout Module에 타입 의존성 추가 |

### 13.2 도형 히트 테스트 전략

**결정**: ShapeElement 자체에 `containsPoint()` 및 `getHandleAt()` 메서드를 제공합니다.

**근거**:
- 도형 타입별로 히트 테스트 로직이 다름 (직선의 근접 판정 vs 사각형의 내부 판정)
- PositionCalculator를 확장하지 않고 도형 자체가 히트 테스트를 담당 (SRP)
- 핸들 위치 판정도 도형 기하 정보에 의존하므로 도형 모델에 위치

**히트 테스트 유형**:
- **도형 내부 판정**: 닫힌 도형(RECTANGLE, ELLIPSE, POLYGON)에 대해 점이 내부에 있는지 판단
- **선 근접 판정**: 선형 도형(LINE, ARROW)에 대해 점과 선 사이 거리가 임계값 이내인지 판단
- **핸들 판정**: 선택된 도형의 크기 조절/회전 핸들 영역에 점이 있는지 판단

### 13.3 Legacy Layer 시스템 삭제 이력

**DOCUNOTE-110 (2026-03-10~12)에서 Legacy Layer 시스템이 완전 삭제되었습니다.**

v1.1 작성 시(2026-03-06) Dead Code로 식별된 다음 항목들이 코드베이스에서 제거되었습니다:

1. **Legacy Layer 시스템**: `LayerManager`, `CompositeRenderer`, `Layer` 인터페이스, Legacy `TextLayer`, Legacy `HandwritingLayer`
2. **RenderingPipelineFactory**: `RenderingPipelineFactory`, `RenderingPipelineFactoryImpl` 및 관련 파라미터(`layerManager`, `compositeRenderer`)
3. **Legacy Input 시스템**: `InputHandlerManager`, `HandwritingInputHandler`, `InputSourceFilter`, `ShapeDrawingHandler`
4. **RenderingPipeline 정리**: `layerManager`/`compositeRenderer` 생성자 파라미터 제거, `if (layerManager != null)` 분기 제거, 순차 렌더링 경로만 유지

**결과**: RenderingPipeline이 단일 인스턴스로 단순화되어, Shape Module 통합 시 "어느 인스턴스에 추가할 것인가"라는 고민이 불필요해졌습니다. `shapeRenderer` 파라미터를 RenderingPipeline 생성자에 추가하고, `renderShapeLayer()` 메서드를 `renderHandwritingLayer()` 패턴으로 구현하면 됩니다.

---

## 14. 현재 상태 및 제약사항

### 14.1 코드베이스 준비 상태

Shape Module 추가를 위한 확장 포인트가 이미 준비되어 있습니다:

- [x] `ParagraphElement` sealed interface - 새 타입 추가 가능
- [x] `InputMode.ShapeDrawing` - 이미 정의됨
- [x] EditorCanvas Box 구조 - 새 Compose 레이어 추가 가능 (zIndex 사용)
- [x] UnifiedGestureLayer - 콜백 파라미터 확장 가능
- [x] RenderingPipeline - `renderHandwritingLayer()` 패턴으로 `renderShapeLayer()` 추가 가능
- [x] Koin DI (ViewModelModule) - ViewModel/Engine/Renderer 등록 가능
- [x] DefaultGestureManager - ShapeDrawing 모드 상태 머신 확장 가능

**v1.2 참고**: v1.0에서 확장 포인트로 기재했던 `Layer` 인터페이스, `LayerManager`, `CompositeRenderer`, `ShapeDrawingHandler` 등은 DOCUNOTE-110에서 삭제되어 더 이상 존재하지 않습니다. Shape Module은 위 목록의 확장 포인트만 사용합니다.

**v1.3 참고**: `PointEMU` 클래스는 Layout Module(`domain/layout/model/PointEMU.kt`)에 새 파일로 추가됩니다. DOCUNOTE-111에서 Layout Module 파일 조직이 정돈되어 `RectEMU.kt`가 독립 파일로 존재하므로, `PointEMU.kt`도 동일한 패턴으로 추가됩니다.

### 14.2 알려진 제약사항

**기능 제약**:
- 텍스트 박스 내부의 풍부한 텍스트 편집: Out of Scope (단순 텍스트만 지원)
- 도형 그룹화/언그룹화: Out of Scope
- Bezier Curve 자유 곡선: Out of Scope
- 그라데이션/패턴 채우기: Out of Scope (단색 채우기만)

**플랫폼 제약**:
- Android Tablet 전용 (최소 10인치, 가로 방향)
- 스타일러스 펜 권장

**성능 제약**:
- 120Hz 렌더링 목표 (8.3ms 프레임 시간)
- 도형 수 증가 시 렌더링 성능 확인 필요

**아키텍처 제약**:
- PaintPool 인스턴스 2개 문제: EditorDependencies.paintPool과 EditorCanvas에서 `remember`로 별도 생성. 향후 SSoT로 통합 필요
- ~~RenderingPipeline 인스턴스 2개 문제~~ -- **해소됨** (DOCUNOTE-110): Factory 인스턴스가 삭제되어 Koin 단일 인스턴스만 존재
- ~~Legacy Layer 시스템 Dead Code~~ -- **해소됨** (DOCUNOTE-110): LayerManager, CompositeRenderer, Legacy TextLayer/HandwritingLayer 모두 삭제됨

---

## 15. 관련 문서

### 상위 문서
- [Master HLD v1.0](/Docs/HLD/Master/docunote-master-hld-v1.0): 전체 시스템 아키텍처

### 관련 Module HLD
- [Handwriting Module HLD v1.0](/Docs/HLD/Modules/Handwriting/handwriting-module-hld-v1.0): 손글씨 입력 (가장 유사한 모듈)
- [Rendering Module HLD v1.0](/Docs/HLD/Modules/Rendering/rendering-module-hld-v1.0): 렌더링 파이프라인, 레이어 시스템
- [Layout Module HLD v1.1](/Docs/HLD/Modules/Layout/layout-module-hld-v1.1): 좌표 시스템, PointEMU/RectEMU 타입 소유
- [Text Editor Module HLD v1.0](/Docs/HLD/Modules/Text_Editor/text-editor-module-hld-v1.0): 문서 구조 (Document, Paragraph)
- [Document Management Module HLD v1.0](/Docs/HLD/Modules/Document_Management/document-management-module-hld-v1.0): 파일 I/O, 직렬화
- [UI Module HLD v1.0](/Docs/HLD/Modules/UI/ui-module-hld-v1.0): 사용자 인터페이스

### 참조 표준
- ISO/IEC 29500 (Office Open XML) - DrawingML Shape 구조
- [DrawingML Shapes in WordprocessingML](https://learn.microsoft.com/en-us/openspecs/office_standards/ms-odrawxml/1ba79d37-c640-41dc-ba4e-9180ed31651e)
- Material Design 3 Guidelines

### Investigation Worklog
- [DOCUNOTE-21 Investigation](/Worklogs/Archive/202603/05/103353-DOCUNOTE-21-design-architect-도형모듈-Investigation)
- [DOCUNOTE-21 추가 Investigation (DOCUNOTE-110 반영)](/Worklogs/Archive/202603/12/093828-DOCUNOTE-21-design-architect-Shape-Module-추가Investigation)
- [DOCUNOTE-21 좌표 관련 클래스 전수 조사 (PointEMU 배치 근거)](/Worklogs/Archive/202603/12/104736-DOCUNOTE-21-design-architect-좌표관련클래스전수조사)

### 관련 Jira 이슈
- [DOCUNOTE-21](https://starpiecenet.atlassian.net/browse/DOCUNOTE-21): 도형 모듈 구현
- [DOCUNOTE-111](https://starpiecenet.atlassian.net/browse/DOCUNOTE-111): Layout Module 파일 조직 정돈 (RectEMU 독립 파일 분리)

---

**문서 끝**
