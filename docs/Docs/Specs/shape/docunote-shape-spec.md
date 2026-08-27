# Docunote Shape Module Spec v0.2

## 목차

1. [Overview](#1-overview)
2. [Domain Model](#2-domain-model)
3. [ShapeEngine Interface + Impl](#3-shapeengine-interface--impl)
4. [ShapeViewModel](#4-shapeviewmodel)
5. [Rendering](#5-rendering)
6. [Coordinate System](#6-coordinate-system)
7. [DI Configuration](#7-di-configuration)
8. [Related Specs](#8-related-specs)

---

## 1. Overview

### 1.1 Module 책임

Shape Module은 도형의 생성, 편집, 렌더링을 담당합니다.

**핵심 책임**:

- 사용자의 드래그 입력으로부터 `ShapeElement` (PageElement sealed 자식) 산출
- 6가지 도형 타입 지원: LINE / RECTANGLE / ELLIPSE / ARROW / POLYGON / TEXT_BOX
- 도형 선택, 이동, 크기 조절, 회전, 삭제 (immutable copy-on-write 패턴)
- 실시간 live preview 렌더링 및 완성된 도형 렌더링
- 선택된 도형의 편집 핸들 (resize + rotation) 렌더링
- bounds-geometry 정합 invariant (I-SE1) 보장

**책임 외 영역** (다른 모듈이 담당):

| 영역 | 담당 모듈 |
|------|-----------|
| 좌표 변환 (EMU <-> pixel) | Layout Module (`CoordinateSystem`) |
| 직렬화 / .dnote 영속화 | Document Management Module (`DnoteDocumentSerializer`) |
| 텍스트 / 손글씨 / 이미지 렌더링 | Rendering Module (개별 sub-renderer) |
| 사용자 pointer event 추적 | UI Module (`EditorInputLayer`) |
| Document mutation (Page.overlays 추가/제거) | Editor Module (`EditorEngine`, `EditorCommand`) |
| 페이지 간 좌표계 변환 (Split/Merge) | Layout Module (`LayoutEngine`) |

### 1.2 아키텍처 개요

```mermaid
graph TB
    subgraph Domain["Domain Layer"]
        ShapeEngine["shape/ShapeEngine.kt<br/>builder 인터페이스"]
        ShapeEngineImpl["shape/ShapeEngineImpl.kt<br/>builder 구현"]
        ShapeType["shape/model/ShapeType.kt<br/>도형 타입 enum"]
        ShapeGeometry["shape/model/ShapeGeometry.kt<br/>꼭짓점 + 제어점"]
        ShapeStyle["shape/model/ShapeStyle.kt<br/>선 + 채우기 스타일"]
        LineStyle["shape/model/ShapeStyle.kt<br/>LineStyle"]
        FillStyle["shape/model/ShapeStyle.kt<br/>FillStyle"]
        LineDash["shape/model/ShapeStyle.kt<br/>LineDash enum"]
        LineCap["shape/model/ShapeStyle.kt<br/>LineCap enum"]
        LineJoin["shape/model/ShapeStyle.kt<br/>LineJoin enum"]
        FillType["shape/model/ShapeStyle.kt<br/>FillType enum"]
        ShapeElement["document/model/ShapeElement.kt<br/>PageElement 자식"]
        PageElement["document/model/PageElement.kt<br/>sealed super type"]
        ElementTransform["layout/model/ElementTransform.kt<br/>공유 아핀 변환"]
        RectEMU["layout/model/RectEMU.kt<br/>바운딩 박스"]
        PointEMU["layout/model/PointEMU.kt<br/>EMU 좌표 점"]
        HandlePosition["layout/model/HandlePosition.kt<br/>핸들 위치 enum"]
    end

    subgraph Application["Application Layer"]
        ShapeViewModel["viewmodel/ShapeViewModel.kt<br/>상태 머신 + 도형 편집"]
    end

    subgraph Presentation["Presentation Layer"]
        ShapeRendererInterface["rendering/ShapeRenderer.kt<br/>sub-renderer 인터페이스"]
        ShapeRendererImplClass["shape/rendering/ShapeRendererImpl.kt<br/>Canvas 기반 구현"]
        ShapeLayerComposable["compose/screens/layers/ShapeLayer.kt<br/>Compose 레이어"]
        HandleRendererUtil["rendering/util/HandleRenderer.kt<br/>핸들 렌더 유틸"]
        CanvasTransformHelperUtil["rendering/util/CanvasTransformHelper.kt<br/>Canvas Transform 유틸"]
    end

    ShapeEngineImpl -->|implements| ShapeEngine
    ShapeEngineImpl -->|uses| ShapeType
    ShapeEngineImpl -->|creates| ShapeElement
    ShapeType -->|creates| ShapeGeometry
    ShapeElement -->|implements| PageElement
    ShapeElement -->|has| ShapeGeometry
    ShapeElement -->|has| ShapeStyle
    ShapeElement -->|has| ElementTransform
    ShapeElement -->|has| RectEMU
    ShapeStyle -->|has| LineStyle
    ShapeStyle -->|has| FillStyle
    ShapeGeometry -->|has| PointEMU

    ShapeViewModel -->|uses| ShapeEngine
    ShapeViewModel -->|dispatches| EditorCommand["EditorCommand.AddOverlay<br/>EditorCommand.RemoveOverlay"]

    ShapeRendererImplClass -->|implements| ShapeRendererInterface
    ShapeRendererImplClass -->|uses| HandleRendererUtil
    ShapeRendererImplClass -->|uses| CanvasTransformHelperUtil

    ShapeLayerComposable -->|calls| ShapeRendererInterface
```

### 1.3 데이터 흐름

```mermaid
sequenceDiagram
    participant User as 사용자
    participant InputLayer as EditorInputLayer
    participant ShapeVM as ShapeViewModel
    participant Engine as ShapeEngine
    participant EditorVM as EditorViewModel
    participant EditorEngine as EditorEngine
    participant Doc as Document
    participant Pipeline as RenderingPipeline
    participant Renderer as ShapeRendererImpl
    participant ShapeLayer as ShapeLayer

    Note over User, ShapeLayer: 도형 그리기 흐름

    User->>InputLayer: Touch Down (드래그 시작)
    InputLayer->>ShapeVM: startDrawing(ownerPageId, startEMU)
    ShapeVM->>ShapeVM: mode = DRAWING, liveShapeState 생성

    loop Touch Move
        User->>InputLayer: Touch Move
        InputLayer->>ShapeVM: updateDrawing(currentEMU)
        ShapeVM->>ShapeVM: liveShapeState.end 갱신
        ShapeLayer->>Renderer: renderLiveShape(canvas, type, start, end, style)
        Note right of Renderer: 실시간 프리뷰<br/>(캐시 미사용)
    end

    User->>InputLayer: Touch Up (드래그 종료)
    InputLayer->>ShapeVM: commitShape()
    ShapeVM->>Engine: buildShape(type, start, end, style)
    Engine->>Engine: geometry = type.createGeometry(start, end)
    Engine->>Engine: bounds = geometry.calculateBounds().ensurePositive()
    Engine-->>ShapeVM: ShapeElement (immutable)
    ShapeVM->>EditorVM: dispatch(AddOverlay(Target.Page(pageId), element))
    EditorVM->>EditorEngine: execute(AddOverlay) [4-step atomic]
    EditorEngine->>Doc: Page.overlays에 element 추가
    Doc-->>Pipeline: document 갱신
    Pipeline->>Renderer: render(canvas, element, mediaContext)
    Note right of Renderer: 완성 도형 렌더링<br/>(Path 캐시 사용)
```

---

## 2. Domain Model

### 2.1 ShapeElement

**파일**: `domain/document/model/ShapeElement.kt`

`ShapeElement`는 `PageElement` sealed interface의 자식 (3종 중 2번째: StrokeElement / **ShapeElement** / ImageElement)이며, `Page.overlays` 리스트에 보관됩니다.

```kotlin
@Serializable
@SerialName("shape")
class ShapeElement(
    override val id: ElementId,
    override val bounds: RectEMU,
    override val zOrder: Int,
    val shapeType: ShapeType,
    val geometry: ShapeGeometry,
    val style: ShapeStyle = ShapeStyle.DEFAULT,
    val transform: ElementTransform = ElementTransform.IDENTITY
) : PageElement
```

**설계 원칙**:

- **Immutable class** (not `data class`) -- `PageElement` sealed 자식. 변경 시 copy-on-write로 새 인스턴스 산출.
- **`id: ElementId`** -- `value class ElementId(val raw: String)`, UUID 기반 고유 식별자. Document 안 유일 (I-D6).
- **`bounds: RectEMU`** -- Page-local EMU 바운딩 박스. `geometry`에서 파생된 캐시 값.
- **`geometry: ShapeGeometry`** -- 도형의 **SSoT** (Single Source of Truth). 꼭짓점과 제어점 보유.
- **`style: ShapeStyle`** -- 선 스타일 + 채우기 스타일.
- **`transform: ElementTransform`** -- 이동/회전/스케일 아핀 변환. 기본값 `IDENTITY`.

**Invariants**:

| ID | 조건 | 검증 시점 | 위반 시 |
|----|------|-----------|---------|
| **I-PE1** | `bounds.width > 0 && bounds.height > 0` | `init` 블록 | `DomainInvariantViolation` throw |
| **I-SE1** | `bounds` 각 값이 `geometry.calculateBounds()` 대응 값과 `RectEMU.EPSILON` (1 EMU) 이내 | `init` 블록 | `DomainInvariantViolation` throw |

**I-SE1 상세**: `geometry`가 도형의 SSoT이므로, `bounds`는 반드시 `geometry.calculateBounds()` 결과와 정합해야 합니다. 이를 `init` 블록에서 4-field epsilon 비교로 검증합니다.

```kotlin
init {
    // I-PE1
    if (bounds.width <= 0 || bounds.height <= 0) {
        throw DomainInvariantViolation(invariantId = "I-PE1", ...)
    }
    // I-SE1
    val geometryBounds = geometry.calculateBounds()
    val epsilon = RectEMU.EPSILON  // 1L
    if (!(withinEpsilon(bounds.left, geometryBounds.left, epsilon) &&
          withinEpsilon(bounds.top, geometryBounds.top, epsilon) &&
          withinEpsilon(bounds.right, geometryBounds.right, epsilon) &&
          withinEpsilon(bounds.bottom, geometryBounds.bottom, epsilon))) {
        throw DomainInvariantViolation(invariantId = "I-SE1", ...)
    }
}
```

**translatedY(deltaY: Long)**: LayoutEngine의 Split/Merge 시 overlay 좌표계 변환에 사용됩니다. `bounds`의 top/bottom과 `geometry`의 모든 점을 동일 deltaY로 병행 이동하여 I-SE1을 자동 보존합니다.

### 2.2 ShapeGeometry

**파일**: `domain/shape/model/ShapeGeometry.kt`

```kotlin
@Serializable
data class ShapeGeometry(
    val vertices: List<PointEMU>,
    val controlPoints: List<PointEMU> = emptyList()
)
```

**프로퍼티 / 메서드**:

| 이름 | 타입 | 설명 |
|------|------|------|
| `vertices` | `List<PointEMU>` | 꼭짓점 리스트 (EMU 좌표). 도형 타입별 해석 상이 |
| `controlPoints` | `List<PointEMU>` | 베지어 제어점 (향후 확장, 현재 빈 리스트) |
| `vertexCount` | `Int` (computed) | `vertices.size` |
| `validate(shapeType)` | `Boolean` | 꼭짓점 수가 `shapeType.minVertices` 이상인지 검증 |
| `calculateBounds()` | `RectEMU` | 모든 꼭짓점을 포함하는 최소 바운딩 박스 산출 |
| `normalizedVertices()` | `List<PointEMU>` | 2-vertex 도형의 경우 vertices[0]=좌상단, vertices[1]=우하단으로 정규화 |
| `translatedY(deltaY)` | `ShapeGeometry` | Y축 평행 이동 (vertices + controlPoints 모든 점) |

**도형별 꼭짓점 해석**:

| ShapeType | vertices 해석 |
|-----------|---------------|
| LINE / ARROW | `[0]` = 시작점, `[1]` = 끝점 |
| RECTANGLE / ELLIPSE / TEXT_BOX | `[0]` = 좌상단, `[1]` = 우하단 |
| POLYGON | `[0..N-1]` = 순서대로 연결되는 꼭짓점 |

**calculateBounds() 알고리즘**: 모든 꼭짓점의 min/max X/Y를 산출합니다. 내부 산술은 `Long` 타입으로 수행되며 (`RectEMU` Long cascade 정합), 꼭짓점이 없으면 `RectEMU.empty()` 반환.

### 2.3 ShapeStyle / LineStyle / FillStyle

**파일**: `domain/shape/model/ShapeStyle.kt`

```kotlin
@Serializable
data class ShapeStyle(
    val lineStyle: LineStyle = LineStyle(),
    val fillStyle: FillStyle = FillStyle()
)

@Serializable
data class LineStyle(
    val color: Int = DEFAULT_BLACK,      // ARGB (0xFF000000)
    val width: Float = 2.0f,             // Points 단위
    val dashPattern: LineDash = LineDash.SOLID,
    val capStyle: LineCap = LineCap.ROUND,
    val joinStyle: LineJoin = LineJoin.ROUND
)

@Serializable
data class FillStyle(
    val type: FillType = FillType.NONE,
    val color: Int = DEFAULT_WHITE,      // ARGB (0xFFFFFFFF)
    val alpha: Int = 255                 // 0-255
)
```

**ShapeStyle `with*` 메서드** (immutable builder pattern):

| 메서드 | 설명 |
|--------|------|
| `withLineColor(color)` | 선 색상 변경 |
| `withLineWidth(width)` | 선 두께 변경 |
| `withFillColor(color)` | 채우기 색상 변경 (FillType.SOLID 자동 전환) |
| `withFillType(type)` | 채우기 타입 변경 |
| `withDashPattern(pattern)` | 선 패턴 변경 |

**기본 스타일**: `ShapeStyle.DEFAULT` = 검정 2pt 실선, 채우기 없음.

**Android Framework 독립성**: `LineStyle.DEFAULT_BLACK` / `FillStyle.DEFAULT_WHITE` 상수를 Domain Layer 내에서 정의하여 `android.graphics.Color` 의존을 제거.

### 2.4 Enum 타입

**LineDash**: `SOLID` / `DASH` / `DOT` / `DASH_DOT`

**LineCap**: `BUTT` / `ROUND` / `SQUARE`

**LineJoin**: `MITER` / `ROUND` / `BEVEL`

**FillType**: `NONE` / `SOLID`

모든 enum은 `@Serializable`이며 `@SerialName` discriminator로 직렬화됩니다.

### 2.5 ShapeType

**파일**: `domain/shape/model/ShapeType.kt`

```kotlin
@Serializable
enum class ShapeType(
    val minVertices: Int,
    val isClosed: Boolean,
    val supportsText: Boolean
)
```

| 값 | minVertices | isClosed | supportsText | 설명 |
|----|-------------|----------|--------------|------|
| `LINE` | 2 | false | false | 직선 |
| `RECTANGLE` | 2 | true | false | 사각형 |
| `ELLIPSE` | 2 | true | false | 타원 |
| `ARROW` | 2 | false | false | 화살표 |
| `POLYGON` | 3 | true | false | 다각형 |
| `TEXT_BOX` | 2 | true | true | 텍스트 박스 |

**createGeometry(start, end)**: 시작점과 끝점으로 기본 `ShapeGeometry`를 생성합니다.
- 2-vertex 도형 (LINE / RECTANGLE / ELLIPSE / ARROW / TEXT_BOX): `vertices = [start, end]`
- POLYGON: `vertices = [start, end, PointEMU(start.x, end.y)]` (기본 삼각형)

### 2.6 ElementTransform

**파일**: `domain/layout/model/ElementTransform.kt`

Shape / Image 등 다양한 요소 타입에서 공통으로 사용하는 아핀 변환 데이터 클래스입니다. Shape Module 전용이 아닌 **Layout Module 공유 인프라**입니다.

```kotlin
@Serializable
data class ElementTransform(
    val offsetX: Long = 0L,     // X 이동량 (EMU)
    val offsetY: Long = 0L,     // Y 이동량 (EMU)
    val rotation: Float = 0f,   // 회전 각도 (도, 시계 방향)
    val scaleX: Float = 1f,     // X 스케일
    val scaleY: Float = 1f      // Y 스케일
)
```

**변환 순서**: Scale -> Rotate -> Translate

**주요 메서드**:

| 메서드 | 설명 |
|--------|------|
| `isIdentity()` | 항등 변환 여부 확인 |
| `apply(point, pivotX, pivotY)` | 점에 변환 적용 (Scale -> Rotate -> Translate) |
| `inverseApply(point, pivotX, pivotY)` | 점에 역변환 적용 (히트 테스트용) |
| `inverseApplyWithBounds(point, bounds)` | bounds 중심을 pivot으로 사용하는 편의 역변환 |
| `combine(other)` | 두 변환 결합 (offset 합산, rotation 합산, scale 곱산) |

**`IDENTITY`**: 항등 변환 상수 (모든 값 기본값).

### 2.7 RectEMU.ensurePositive()

**파일**: `domain/layout/model/RectEMU.kt`

단일 점 도형이나 동일 좌표 시작점/끝점의 경우 `calculateBounds()`가 `width = 0` 또는 `height = 0`인 `RectEMU`를 산출할 수 있습니다. `ensurePositive()`는 I-PE1 invariant (`bounds.width > 0 && bounds.height > 0`)를 보장하기 위해 `RectEMU.EPSILON` (1 EMU = 1/914400 inch, 시각적 영향 0) padding을 적용합니다.

```kotlin
fun ensurePositive(): RectEMU {
    val needsRightPadding = right <= left
    val needsBottomPadding = bottom <= top
    if (!needsRightPadding && !needsBottomPadding) return this  // 불필요한 인스턴스 생성 방지
    return RectEMU(
        left = left, top = top,
        right = if (needsRightPadding) left + EPSILON else right,
        bottom = if (needsBottomPadding) top + EPSILON else bottom
    )
}
```

`ensurePositive()`는 `RectEMU`의 public 메서드로 추출되어 `ShapeEngineImpl`, `ShapeViewModel.resizeSelectedShape`, `StrokeElement`, `ImageElement` 등에서 DRY 재사용됩니다.

---

## 3. ShapeEngine Interface + Impl

### 3.1 ShapeEngine interface

**파일**: `domain/shape/ShapeEngine.kt`

```kotlin
interface ShapeEngine {
    fun buildShape(
        type: ShapeType,
        startEMU: PointEMU,
        endEMU: PointEMU,
        style: ShapeStyle = ShapeStyle.DEFAULT,
        zOrder: Int = 0
    ): ShapeElement
}
```

**책임 범위**: **builder-only**. 사용자 도형 그리기 입력(시작점 + 끝점 + 도형 타입 + 스타일)을 받아 immutable `ShapeElement`를 산출합니다. Document mutation(Page.overlays 추가)은 호출자(`ShapeViewModel`)가 `EditorCommand.AddOverlay`로 dispatch합니다.

**builder-only 정책 (legacy 폐기)**:

| Legacy 책임 | 현재 | 담당 |
|-------------|------|------|
| `Paragraph.addElement` 직접 호출 | 폐기 | `EditorEngine` 4-step atomic transaction |
| `getShape` / `getAllShapes` / `getShapesInParagraph` | 폐기 | `Document.pages` traversal (ViewModel 직접) |
| `updateGeometry` / `updateStyle` / `applyTransform` | 폐기 | ViewModel 내 immutable copy-on-write |
| `deleteShape` | 폐기 | `EditorCommand.RemoveOverlay` dispatch |
| `findShapeAt` | 폐기 | `ShapeViewModel.hitTest` (bounds 기반) |

### 3.2 ShapeEngineImpl

**파일**: `domain/shape/ShapeEngineImpl.kt`

```kotlin
class ShapeEngineImpl : ShapeEngine {
    override fun buildShape(
        type: ShapeType,
        startEMU: PointEMU,
        endEMU: PointEMU,
        style: ShapeStyle,
        zOrder: Int
    ): ShapeElement {
        // 1. Geometry 산출
        val geometry = type.createGeometry(startEMU, endEMU)
        // 2. bounds 산출
        val rawBounds = geometry.calculateBounds()
        // 3. I-PE1 invariant 보장
        val bounds = rawBounds.ensurePositive()
        // 4. immutable ShapeElement 산출 (ElementId 신규 발급)
        return ShapeElement(
            id = ElementId.generate(),
            bounds = bounds,
            zOrder = zOrder,
            shapeType = type,
            geometry = geometry,
            style = style
        )
    }
}
```

**buildShape 알고리즘** (4-step):

1. **Geometry 산출**: `ShapeType.createGeometry(start, end)` 호출. 도형 타입별 꼭짓점 생성.
2. **bounds 산출**: `geometry.calculateBounds()` 호출. 모든 꼭짓점의 min/max로 바운딩 박스 산출.
3. **I-PE1 invariant 보장**: `rawBounds.ensurePositive()` 호출. 단일 점/정지 도형에 EPSILON padding.
4. **ShapeElement 산출**: `ElementId.generate()`로 새 UUID 발급. immutable `ShapeElement` 인스턴스 반환.

**무상태 (stateless)**: `ShapeEngineImpl`은 어떤 상태도 보유하지 않습니다. Document 의존성 없이 순수 builder 역할만 수행합니다.

---

## 4. ShapeViewModel

### 4.1 책임

**파일**: `application/viewmodel/ShapeViewModel.kt`

`ShapeViewModel`은 도형 모듈의 Application Layer 컴포넌트로, 다음을 담당합니다:

- **상태 머신** (`ShapeMode`) 관리
- **도형 그리기** (startDrawing -> updateDrawing -> commitShape)
- **도형 선택/해제** (selectShape / deselectShape)
- **도형 편집** (moveSelectedShape / resizeSelectedShape / rotateSelectedShape / updateSelectedStyle)
- **도형 삭제** (deleteSelectedShape)
- **히트 테스트** (hitTest -- bounds 기반)
- **실시간 프리뷰 상태** (`LiveShapeState`) 관리

**생성자 의존성**:

```kotlin
class ShapeViewModel(
    private val shapeEngine: ShapeEngine,         // DIP -- interface 의존
    private val editorViewModel: EditorViewModel  // Document SSoT + EditorCommand dispatch
) : ViewModel()
```

### 4.2 상태 머신

```mermaid
stateDiagram-v2
    [*] --> IDLE
    IDLE --> DRAWING : startDrawing()
    DRAWING --> IDLE : commitShape() / cancelDrawing()
    IDLE --> SELECTED : selectShape()
    SELECTED --> IDLE : deselectShape() / deleteSelectedShape()
    SELECTED --> MOVING : moveSelectedShape() 시작
    SELECTED --> RESIZING : resizeSelectedShape() 시작
    SELECTED --> ROTATING : rotateSelectedShape() 시작
    MOVING --> SELECTED : 이동 완료
    RESIZING --> SELECTED : 크기 조절 완료
    ROTATING --> SELECTED : 회전 완료
```

**ShapeMode enum**:

| 값 | 설명 |
|----|------|
| `IDLE` | 초기 상태, 도형 조작 없음 |
| `DRAWING` | 도형 그리기 중 (Touch Down -> Move -> Up) |
| `SELECTED` | 도형 선택됨 (핸들 표시) |
| `MOVING` | 선택된 도형 이동 중 |
| `RESIZING` | 선택된 도형 크기 조절 중 |
| `ROTATING` | 선택된 도형 회전 중 |

### 4.3 StateFlow 정의

| StateFlow | 타입 | 초기값 | 설명 |
|-----------|------|--------|------|
| `shapeMode` | `ShapeMode` | `IDLE` | 현재 도형 모드 |
| `selectedShapeType` | `ShapeType` | `RECTANGLE` | 선택된 도형 타입 (그리기용) |
| `currentStyle` | `ShapeStyle` | `ShapeStyle.DEFAULT` | 현재 적용 스타일 |
| `selectedShapeId` | `ElementId?` | `null` | 선택된 도형 ID |
| `liveShapeState` | `LiveShapeState?` | `null` | 실시간 프리뷰 상태 |
| `selectedShapeElement` | `ShapeElement?` | `null` | 선택된 도형 전체 데이터 |
| `allShapeElements` | `List<ShapeElement>` | `[]` | Document 전체 ShapeElement 집계 |

`allShapeElements`는 `editorViewModel.document`에서 `map { collectAllShapeElements(it) }`로 파생되며, `SharingStarted.Eagerly` + `stateIn`으로 구독됩니다.

### 4.4 도형 그리기 (Drawing)

**LiveShapeState**: `ownerPageId`(그리기 시작 시점 first-hit band — 1회 각인) 를 포함해 도형 그리기 진행 중 상태 전체를 원자 결합한다.

```kotlin
data class LiveShapeState(
    val shapeType: ShapeType,
    val start: PointEMU,
    val end: PointEMU,
    val style: ShapeStyle,
    val ownerPageId: PageId
)
```

**흐름**:

1. **`startDrawing(ownerPageId, startEMU)`**: mode = DRAWING, `LiveShapeState` 생성 (start == end == startEMU, `ownerPageId` 1회 각인)
2. **`updateDrawing(currentEMU)`**: `liveShapeState.end` 갱신 (Compose recomposition 트리거, `ownerPageId` 는 보존)
3. **`commitShape()`**:
   - 최소 크기 검증 (`start.distanceTo(end) < MIN_SHAPE_SIZE_EMU` → 91440 EMU, 약 1mm)
   - `shapeEngine.buildShape()` 호출
   - `editorViewModel.dispatch(EditorCommand.AddOverlay(EditorCommand.AddOverlay.Target.Page(live.ownerPageId), element))` 실행 — dispatch target 은 `LiveShapeState.ownerPageId`(그리기 시작 시점 각인값) 하나만 소비한다(호출자가 산출 책임을 지는 공급형, editor Spec §5.2)
   - mode = IDLE, liveShapeState = null

**cancelDrawing()**: liveShapeState = null, mode = IDLE (예외 발생 시 안전 복귀).

### 4.5 도형 선택/편집

**Document mutation 패턴**: 도형 편집 (이동 / 크기 조절 / 회전 / 스타일 변경) 은 immutable copy-on-write 로 완성된 `ShapeElement` 를 산출한 후 `editorViewModel.dispatch(EditorCommand.ReplaceOverlay(ownerPageId, updatedElement))` 단일 경로로 교체하고, 삭제는 `editorViewModel.dispatch(EditorCommand.RemoveOverlay(pageId, elementId))` 로 제거합니다. `setDocument()` 직접 호출로 Document 를 치환하는 우회는 SSoT 위반으로 금지됩니다 (Undo / Redo / snapshot / Auto-save 통합 손실).

**스타일 변경** (`updateSelectedStyle`): 선택된 도형의 style만 교체한 새 `ShapeElement` 생성.

**이동** (`moveSelectedShape`): `ElementTransform(offsetX, offsetY)` 결합 (`combine`).

**크기 조절** (`resizeSelectedShape`):
- `HandlePosition` 기반 geometry 재계산 (`calculateResizedGeometry`)
- POLYGON 전용 비례 리사이즈 (`resizePolygonGeometry`)
- 회전된 도형: delta를 local 좌표계로 역회전 변환 후 적용
- 회전 보정: `geometry 중심 이동 * (R(theta) - I)` 계산으로 시각적 밀림 방지
- `newBounds = newGeometry.calculateBounds().ensurePositive()` (I-PE1 보장)

**회전** (`rotateSelectedShape`): `ElementTransform(rotation = angleDelta)` 결합.

**삭제** (`deleteSelectedShape`): owner `PageId`를 traversal로 식별 후 `EditorCommand.RemoveOverlay(pageId, elementId)` dispatch.

### 4.6 히트 테스트

```kotlin
fun hitTest(x: Long, y: Long): ElementId?
```

- Document의 모든 `Page.overlays`를 **역순 traversal** (Z-order 상위 우선)
- `ShapeElement` 타입만 필터링
- `bounds.left..bounds.right`, `bounds.top..bounds.bottom` 범위 포함 검사
- bounds 단위 hit test만 보장 (transform/geometry 정밀 hit는 미구현)

---

## 5. Rendering

### 5.1 ShapeRenderer interface

**파일**: `presentation/rendering/ShapeRenderer.kt`

```kotlin
interface ShapeRenderer {
    fun render(canvas: Canvas, element: ShapeElement, mediaContext: RenderMediaContext)
    fun renderLiveShape(canvas: Canvas, type: ShapeType, start: PointEMU, end: PointEMU, style: ShapeStyle)
    fun renderHandles(canvas: Canvas, element: ShapeElement)
}
```

| 메서드 | 호출자 | 설명 |
|--------|--------|------|
| `render` | `DefaultPageRenderer` (RenderingPipeline) | 완성된 도형 렌더링 (Path 캐시 사용) |
| `renderLiveShape` | `ShapeLayer` Composable | 그리기 중 실시간 프리뷰 (캐시 미사용, 채우기 50% 투명) |
| `renderHandles` | `ShapeLayer` Composable | 선택 도형의 편집 핸들 (8 resize + 1 rotation) |

**좌표 계약**: element의 모든 vertex/control point는 **page-local EMU** 기준. 호출자가 상위 multi-page 변환 담당. pixel 변환은 `RenderMediaContext.dpi`를 통해 구현체 내부에서 수행.

**매체 시각 동등성**: Editor / Thumbnail / PDF 모두 동일 `ShapeElement` 입력에 대해 시각 동등 결과 보장.

### 5.2 ShapeRendererImpl

**파일**: `presentation/shape/rendering/ShapeRendererImpl.kt`

```kotlin
class ShapeRendererImpl(private val dpi: Float) : ShapeRenderer
```

**성능 최적화**:

| 기법 | 구현 | 효과 |
|------|------|------|
| **Path LRU 캐시** | `LruCache<String, WeakReference<Path>>(100)` | 동일 도형 Path 재생성 방지 |
| **Paint 풀링** | `linePaint` / `fillPaint` 재사용 | GC 압력 제거 |
| **WeakReference** | Path 캐시 값 | 메모리 압박 시 GC 회수 허용 |

**렌더링 순서** (renderShapeElement):

1. Geometry 유효성 검증 (`geometry.validate(shapeType)`)
2. Path 캐시 조회 또는 생성 (`getOrCreatePath`)
3. `CanvasTransformHelper.withElementTransform()` 적용 (pivot = bounds 중심)
4. 채우기 렌더링 (닫힌 도형 + SOLID 채우기인 경우)
5. 선 렌더링
6. 화살표 머리 (ARROW 타입만)

**Path 생성**:

| 도형 | Path API |
|------|----------|
| LINE / ARROW | `moveTo(sx,sy)` -> `lineTo(ex,ey)` |
| RECTANGLE / TEXT_BOX | `addRect(left, top, right, bottom)` |
| ELLIPSE | `addOval(left, top, right, bottom)` |
| POLYGON (2-vertex preview) | `moveTo` -> `lineTo` -> `lineTo` -> `close()` |
| POLYGON (N-vertex) | `moveTo(v0)` -> `lineTo(v1)` -> ... -> `lineTo(vN-1)` -> `close()` |

**EMU -> Pixel 변환**: 모든 좌표 변환은 `CoordinateSystem.emuToPixel(emu, dpi)` 사용. 선 두께는 `CoordinateSystem.pointToPixel(pt, dpi)` 사용 (Points -> Pixel).

**LineDash -> DashPathEffect 변환**: Presentation Layer 내부에서 처리 (Domain Layer `LineDash` enum은 Android 의존성 없음).

| LineDash | DashPathEffect intervals |
|----------|--------------------------|
| SOLID | `null` (pathEffect 해제) |
| DASH | `[sw*4, sw*2]` |
| DOT | `[sw, sw*2]` |
| DASH_DOT | `[sw*4, sw*2, sw, sw*2]` |

(`sw` = `linePaint.strokeWidth`, pixel 단위)

**화살표 머리 렌더링** (ARROW 타입):
- `atan2`로 시작점 -> 끝점 방향 각도 산출
- 화살표 머리 길이 = `lineStyle.width * 4` (Points -> Pixel 변환)
- 각도 +/- 30도 (PI/6 라디안) 방향으로 V자 형태
- DashPathEffect 미적용 (항상 실선)

**renderLiveShape**: 캐시 미사용, 채우기 alpha 50% 감소 (`alpha * 0.5`).

**renderHandles**: `HandleRenderer.renderHandles(canvas, bounds, transform, dpi)` 위임. 핸들 좌표는 `HandlePosition.boundsHandlePositions`에서 EMU로 계산.

### 5.3 ShapeLayer Composable

**파일**: `presentation/compose/screens/layers/ShapeLayer.kt`

```kotlin
@Composable
fun ShapeLayer(
    liveShapeState: LiveShapeState?,
    liveShapeOwnerPageTopContentPx: Float?,
    selectedShapeElement: ShapeElement?,
    shapeEphemeralActive: Boolean,
    ownerPageTopContentPx: Float?,
    mediaContext: RenderMediaContext,
    shapeRenderer: ShapeRenderer,
    transformState: TransformState = TransformState.IDENTITY,
    modifier: Modifier = Modifier
)
```

`liveShapeOwnerPageTopContentPx` 는 `liveShapeState.ownerPageId` 의 owner pageTop(content pixel) 이고, `ownerPageTopContentPx` 는 선택 도형 owner page 의 pageTop 이다 — 두 owner 는 서로 다를 수 있어(선택 도형을 유지한 채 다른 band 에 새 도형을 그리는 경우) 항을 분리한다. 둘 다 `Float?` 이며 `null`(owner 미해결) 이면 그 항이 속한 블록만 그 프레임 그려지지 않는다(`0f` fallback 금지). `shapeEphemeralActive` 는 조작 중(release-commit 반영 전) 한정으로 선택 도형 본체를 ephemeral 소스로 함께 그릴지를 게이팅한다.

**Z-Order**: `zIndex(2.5f)` -- InkLayer(Z=2) 위, CursorLayer(Z=3) 아래.

**렌더링 대상** (SRP 준수):

| 대상 | 조건 | 호출 메서드 |
|------|------|------------|
| 실시간 프리뷰 | `liveShapeState != null` **&&** `liveShapeOwnerPageTopContentPx != null` | `shapeRenderer.renderLiveShape()` |
| 편집 핸들 | `selectedShapeElement != null` **&&** `ownerPageTopContentPx != null` | `shapeRenderer.renderHandles()` |

**렌더링하지 않는 대상**: 완성된 도형 (RenderingPipeline -> DefaultPageRenderer 경로에서 처리).

**Canvas Transform**: `CanvasTransformHelper.withViewportTransform(canvas, transformState)` 사용. Content EMU -> Screen Pixel 좌표 변환.

**Compose 최적화**: 각 블록은 자기 상태(`liveShapeState` / `selectedShapeElement`)가 null 이거나 자기 owner pageTop 항이 null 이면 그리기 연산을 스킵한다 — 두 조건이 결합(conjunctive) 진입 조건이며, owner 미해결을 `0f` 로 대체하는 경로는 존재하지 않는다.

**패턴**: `InkPreviewLayer` 패턴 참조 (Canvas.nativeCanvas + TransformState + Box + fillMaxSize).

### 5.4 RenderingPipeline 통합

완성된 `ShapeElement`는 `DefaultPageRenderer.renderOverlay()`에서 `ShapeRenderer.render()` 호출로 렌더링됩니다.

```
RenderingPipelineImpl
  -> DefaultPageRenderer.render(canvas, page, ...)
    -> renderOverlays(canvas, page.overlays, mediaContext)
      -> overlay가 ShapeElement인 경우:
        shapeRenderer.render(canvas, element, mediaContext)
```

`DefaultPageRenderer`는 sub-renderer 5종 (TextRenderer / StrokeRenderer / **ShapeRenderer** / ImageRenderer / BackgroundRenderer)을 조합합니다.

---

## 6. Coordinate System

### 6.1 좌표계

Shape Module의 모든 좌표는 **Page-local EMU** (English Metric Unit) 기준입니다.

- **Page-local**: Page 좌상단 = (0, 0)
- **EMU**: 1 inch = 914,400 EMU (ISO/IEC 29500)
- **좌표 타입**: `Long` -- multi-page 누적 좌표 + extreme zoom 안전 보장

### 6.2 bounds <-> geometry 정합

`ShapeElement`의 `bounds`는 `geometry`에서 파생된 캐시 값입니다.

```
geometry (SSoT)
  ├── vertices: List<PointEMU>      -- 도형의 단일 진실 공급원
  └── controlPoints: List<PointEMU> -- 베지어 제어점 (향후)
       │
       ▼
  geometry.calculateBounds()         -- min/max X/Y 산출
       │
       ▼
  bounds = calculateBounds().ensurePositive()  -- I-PE1 padding
       │
       ▼
  init { I-SE1 검증 }               -- bounds ≈ geometry.calculateBounds() (epsilon 1 EMU)
```

**I-SE1 보존 전략**:
- **생성 시**: `ShapeEngineImpl.buildShape()`가 `geometry.calculateBounds().ensurePositive()`로 bounds 산출
- **이동 시**: `ElementTransform.offsetX/Y`로 처리 (geometry/bounds 불변)
- **Y 평행 이동 시**: `translatedY()`가 bounds와 geometry 모두 동일 deltaY 적용 (자동 보존)
- **크기 조절 시**: `ShapeViewModel.resizeSelectedShape()`가 newGeometry 산출 후 `newGeometry.calculateBounds().ensurePositive()`로 newBounds 산출
- **회전 시**: `ElementTransform.rotation`으로 처리 (geometry/bounds 불변)

### 6.3 EMU -> Pixel 변환

렌더링 시 `CoordinateSystem.emuToPixel(emu: Long, dpi: Float): Float` 사용.

선 두께(Points 단위) 변환 시 `CoordinateSystem.pointToPixel(pt: Float, dpi: Float): Float` 사용.

---

## 7. DI Configuration

**파일**: `di/ViewModelModule.kt`, `di/EditorDependencies.kt`

```mermaid
graph TB
    subgraph "EditorScope (NavBackStackEntry-scoped)"
        EditorDeps["EditorDependencies"]
        ShapeVM["ShapeViewModel"]
        EditorVM["EditorViewModel"]
    end

    subgraph "Factory (매번 새 인스턴스)"
        ShapeEngineFactory["ShapeEngine<br/>factory { ShapeEngineImpl() }"]
        ShapeRendererFactory["ShapeRendererImpl<br/>factory { (dpi) -> ShapeRendererImpl(dpi) }"]
    end

    EditorDeps -->|property| ShapeEngineFactory
    EditorDeps -->|property| ShapeRendererFactory

    ShapeVM -->|constructor| ShapeEngineFactory
    ShapeVM -->|constructor| EditorVM

    subgraph "DefaultPageRenderer"
        PageRenderer["DefaultPageRenderer<br/>shapeRenderer: ShapeRenderer"]
    end

    PageRenderer -->|constructor| ShapeRendererFactory

    subgraph "Compose Layer"
        ShapeLayerUI["ShapeLayer Composable"]
    end

    ShapeLayerUI -->|param| ShapeRendererFactory
    ShapeLayerUI -->|collectAsState| ShapeVM
```

**DI 등록 상세**:

| 컴포넌트 | Scope | 등록 | 의존성 |
|----------|-------|------|--------|
| `ShapeEngine` | `factory` | `factory<ShapeEngine> { ShapeEngineImpl() }` | 없음 (stateless) |
| `ShapeRendererImpl` | `factory` | `factory { (dpi: Float) -> ShapeRendererImpl(dpi) }` | `dpi` (매체별 주입) |
| `ShapeViewModel` | EditorScope | `scoped` viewModel | `ShapeEngine`, `EditorViewModel` |
| `DefaultPageRenderer` | EditorScope | `factory { parametersOf(...) }` | `ShapeRenderer` (ShapeRendererImpl as) |

**EditorDependencies** (Presentation Layer 의존성 묶음):

```kotlin
class EditorDependencies(
    // ...
    val shapeEngine: ShapeEngine,
    val shapeRenderer: ShapeRenderer,
    // ...
)
```

`shapeRenderer`는 `ShapeRendererImpl`을 `ShapeRenderer` interface로 upcast하여 주입합니다.

---

## 8. Related Specs

| Spec | 관계 |
|------|------|
| [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.2) | ShapeElement / PageElement sealed 계층, I-PE1 / I-SE1 invariant |
| [Renderer Spec](/Docs/Specs/renderer/docunote-renderer-spec-v0.7) | ShapeRenderer interface, DefaultPageRenderer 통합, RenderMediaContext |
| [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) | EditorCommand.AddOverlay / RemoveOverlay, EditorEngine 4-step atomic |
| [Layout Engine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec-v0.3) | translatedY (Split/Merge), CoordinateSystem, PointEMU / RectEMU |
| [Handwriting Spec](/Docs/Specs/handwriting/docunote-handwriting-spec) | 동일 PageElement 패턴 (StrokeElement), HandwritingViewModel copy-on-write 패턴 |
