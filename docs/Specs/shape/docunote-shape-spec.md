# Docunote Shape Spec

## 메타데이터

| 항목 | 내용 |
|------|------|
| Date | 2026-09-02 |
| Status | Draft |
| Scope | 도형(Shape) 모듈 — 6종 도형 생성 · 선택/이동/크기조절/회전 · 스타일(선/채우기) · 렌더링(완성 도형 · 실시간 프리뷰 · 편집 핸들) |
| Bounded Context | 도형의 생성 · 변형 · 렌더 담당 (`domain/shape`, `presentation/shape`) |
| Related | [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) |

---

## 0. 표기 규약

- 본 문서의 의사코드·타입 표기는 추상 표기이며, 실제 Kotlin 시그니처·문법을 전제하지 않는다. 실 시그니처의 정본은 각 절의 코드 대응 앵커가 가리키는 코드다.
- 모든 절 제목에는 등급을 표기한다. 무표기 절은 금지된다.
  - **[계약]** — 코드와의 일치가 실측 검증된 규범. 코드 대응 앵커 필수. 문서-코드 게이트의 강제 검사 대상이며, 구현·재구현의 근거로 인용할 수 있다.
  - **[목표 설계]** — 설계 의도. 코드와 일치하지 않을 수 있으며, 구현 근거로 인용해서는 안 된다.
  - **[위임]** — 정본을 타 문서로 넘기거나 참조 목록만 담는 절. 자체 규범을 갖지 않는다.
- 절 번호는 개정 간 안정 유지한다. 재배열·번호 재사용 금지, 신설 절은 말미 추가. (코드 KDoc 의 무버전 인용 "Shape Spec §N" 이 성립하기 위한 전제)
- `PageElement` 공통 invariant(I-PE1)는 [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) 이 정의하며 본 문서는 인용만 한다. Shape 자체 invariant 는 I-SE1(§2.1) 이다. ID 의 의미가 바뀌면 재정의하지 않고 새 ID 를 부여한다.
- 타 모듈의 책임을 서술하지 않는다. 책임 분배의 정본은 [Overview](../../Overview.md) §4.2 모듈 표이며, 본 문서는 자기 모듈의 의존 관계를 §3.4 Outbound 로만 표현한다.
- 코드 대응 앵커는 심볼 기반 (`{경로.kt:심볼}`) 으로 적고 라인 번호는 적지 않는다. 경로는 코드 저장소 루트 기준이다 (`app/src/main/java/com/starpiece/docunote/…`).

---

## 1. Overview [목표 설계]

### 1.1 Module 책임 [목표 설계]

Shape Module은 도형의 생성, 편집, 렌더링을 담당합니다.

**핵심 책임**:

- 사용자의 드래그 입력으로부터 `ShapeElement` (PageElement sealed 자식) 산출
- 6가지 도형 타입 지원: LINE / RECTANGLE / ELLIPSE / ARROW / POLYGON / TEXT_BOX
- 도형 선택, 이동, 크기 조절, 회전, 삭제, 순서 조정(겹침 층 안 앞뒤) (immutable copy-on-write 패턴)
- 실시간 live preview 렌더링 및 완성된 도형 렌더링
- 선택된 도형의 편집 핸들 (resize + rotation) 렌더링
- bounds-geometry 정합 invariant (I-SE1) 보장

타 모듈에 대한 의존 관계는 본 절이 재서술하지 않는다 — 정본은 §3.4 Outbound 다.

### 1.2 아키텍처 개요 [목표 설계]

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
        ShapeController["viewmodel/element/ElementTransformController.kt<br/>공통 조작 controller"]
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
    ShapeViewModel -->|owns| ShapeController
    ShapeViewModel -->|dispatches, 그리기 확정 전용| EditorCommand["EditorCommand.AddOverlay"]
    ShapeController -->|dispatches| TransformCommand["EditorCommand.ReplaceOverlay<br/>EditorCommand.RelocateOverlay<br/>EditorCommand.RemoveOverlay<br/>EditorCommand.ReorderOverlay"]

    ShapeRendererImplClass -->|implements| ShapeRendererInterface
    ShapeRendererImplClass -->|uses| HandleRendererUtil
    ShapeRendererImplClass -->|uses| CanvasTransformHelperUtil

    ShapeLayerComposable -->|calls| ShapeRendererInterface
```

### 1.3 데이터 흐름 [목표 설계]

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
        ShapeLayer->>Renderer: renderLiveShape(canvas, type, start, end, style, mediaContext)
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

## 2. Domain Model [목표 설계]

### 2.1 ShapeElement [목표 설계]

**파일**: `app/src/main/java/com/starpiece/docunote/domain/document/model/ShapeElement.kt`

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
- **`zOrder: Int`** -- 도형·이미지 겹침 층 값(0). 같은 층 안의 앞뒤는 `Page.overlays` 리스트 순서가 정하며, 도형은 항상 손글씨(층 1) 아래에 그려진다 ([Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §3.9).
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

**withZOrder(zOrder: Int)**: 겹침 층 값만 바꾼 인스턴스를 반환합니다 — 값이 현재와 같으면 같은 인스턴스, 다르면 `zOrder` 외 전 필드(`geometry` / `style` / `transform` 포함)를 보존한 새 인스턴스. `.dnote` reader 의 겹침 층 로드 정규화 전용입니다 (Domain Model Spec §3.9).

**translated(deltaX: Long, deltaY: Long)**: 이동량을 `transform` 의 offset 에 더한 새 인스턴스를 반환합니다 — `bounds` · `geometry` 는 그대로이고(이동은 변환에 누적된다) 나머지 필드도 보존합니다. 기하 자체가 아니라 이동의 표현이며, 조작 중 이동(`ShapeElementRebuilder.rebuildMoved` 가 위임)과 페이지 안 평행 이동(`translatedIntoPage` — 용지 변경 · 도형 그리기 확정, Domain Model Spec §5.2 I-P6)이 함께 쓰는 단일 산출점입니다.

**inkOutsetEmu()**: 외곽선 잉크가 표시 rect 밖으로 나가는 축 방향 최대 돌출량(EMU)을 반환합니다 — 잉크 경계(`inkBoundsEmu`, Domain Model Spec §3.9)의 확장 폭입니다. 산식은 `LineInkExtent.shapeOutsetEmu`(§2.8)에 위임하며, 종류 · base 정점(`geometry.vertices`) · `style.lineStyle` · 레거시 배율(`max(|scaleX|, |scaleY|)`)을 넘깁니다.

**baseAxisDegrees()**: 회전을 얹기 전 도형 고유 축의 화면상 각도(도, 시계 방향)를 반환합니다 — 화면상 기울기 = 이 값 + `transform.rotation`. 선(LINE) · 화살표(ARROW)는 base 정점 0 → 1 방향이며(그린 방향 그대로 정점에 담기므로 `rotation` 이 0 이어도 기울어 있다) `transform` 의 scale 을 반영합니다(Scale 뒤 Rotate — 비균일 scale 이 남은 선은 정점 방향과 화면 방향이 다르다). 길이 0 선과 정점이 둘 미만인 선, 그 밖의 종류(사각형 · 타원 · 텍스트 상자는 `rotation` 이 곧 화면상 기울기, 다각형은 고유 축이 없음)는 0 입니다. 범위는 [−180, 180] 입니다(`atan2` — 음수 scaleY 의 수평선은 −180 이 나올 수 있다). 회전 스냅이 선 · 화살표를 화면상 방향으로 붙이는 데 씁니다([Editor Spec](../editor/docunote-editor-spec.md) §34).

### 2.2 ShapeGeometry [목표 설계]

**파일**: `app/src/main/java/com/starpiece/docunote/domain/shape/model/ShapeGeometry.kt`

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

**도형별 꼭짓점 해석**:

| ShapeType | vertices 해석 |
|-----------|---------------|
| LINE / ARROW | `[0]` = 시작점, `[1]` = 끝점 |
| RECTANGLE / ELLIPSE / TEXT_BOX | `[0]` = 좌상단, `[1]` = 우하단 |
| POLYGON | `[0..N-1]` = 순서대로 연결되는 꼭짓점 |

**calculateBounds() 알고리즘**: 모든 꼭짓점의 min/max X/Y를 산출합니다. 내부 산술은 `Long` 타입으로 수행되며 (`RectEMU` Long cascade 정합), 꼭짓점이 없으면 `RectEMU.empty()` 반환.

### 2.3 ShapeStyle / LineStyle / FillStyle [목표 설계]

**파일**: `app/src/main/java/com/starpiece/docunote/domain/shape/model/ShapeStyle.kt`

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

### 2.4 Enum 타입 [목표 설계]

**LineDash**: `SOLID` / `DASH` / `DOT` / `DASH_DOT`

**LineCap**: `BUTT` / `ROUND` / `SQUARE`

**LineJoin**: `MITER` / `ROUND` / `BEVEL`

**FillType**: `NONE` / `SOLID`

모든 enum은 `@Serializable`이며 `@SerialName` discriminator로 직렬화됩니다.

### 2.5 ShapeType [목표 설계]

**파일**: `app/src/main/java/com/starpiece/docunote/domain/shape/model/ShapeType.kt`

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

### 2.6 ElementTransform [목표 설계]

**파일**: `app/src/main/java/com/starpiece/docunote/domain/layout/model/ElementTransform.kt`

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
| `transformedCorners(bounds)` | `bounds` 네 꼭짓점에 변환을 적용한 점을 **둘레 순서**(좌상 → 우상 → 우하 → 좌하)로 반환. pivot 은 `bounds` 중심 (`apply` 와 같은 규약 — 렌더의 Canvas 변환 pivot 과도 같다). 꼭짓점 변환의 단일 소유 지점이며, 둘레 순서라 그 점들을 이은 경로가 자기 교차하지 않는다 |
| `transformedAabb(bounds)` | `transformedCorners(bounds)` 4 점의 축 정렬 외접 사각형(min/max) — 변환이 반영된 표시 외접 사각형의 재료. 두 번째 산식이 아니라 `transformedCorners` 의 파생값이며, min/max 구성이라 좌표 순서 불변식이 구조적으로 성립한다 |

**`IDENTITY`**: 항등 변환 상수 (모든 값 기본값).

**표시 기하의 단일 산식**: 이동·회전·스케일은 `bounds` 를 바꾸지 않고 `transform` 에 누적되므로, 화면에 보이는 꼭짓점·외접 사각형이 필요한 소비자(선택 메뉴 anchor · 되돌림 노출의 착지 사각형과 이미지 강조 — [Renderer Spec](../renderer/docunote-renderer-spec.md) §23)는 모두 위 두 메서드로 얻으며 꼭짓점 변환을 다시 구현하지 않는다. element 종류별 분기(변환이 없는 `StrokeElement` 는 `bounds` 그대로)는 `PageElement.displayBoundsEmu()` 가 소유한다 ([Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §3.9).

### 2.7 RectEMU.ensurePositive() [목표 설계]

**파일**: `app/src/main/java/com/starpiece/docunote/domain/layout/model/RectEMU.kt`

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

`ensurePositive()`는 `RectEMU`의 public 메서드로 추출되어 `ShapeEngineImpl`, `ShapeElementRebuilder`, `StrokeElement`, `ImageElement` 등에서 DRY 재사용됩니다.

### 2.8 선 잉크 돌출량 — LineInkExtent [계약]

선(도형 외곽선 · 이미지 테두리)은 기하(선 중심)에 걸쳐 그려지므로 잉크가 표시 rect 밖으로 나갑니다. `LineInkExtent`(`domain/shape/model`, 순수 object)가 그 **축 방향 최대 돌출량**의 산식을 단일 소유합니다 — 도형·이미지를 페이지 안에 두는 배치 판정의 입력(잉크 경계 — Domain Model Spec §3.9 `inkBoundsEmu`, §5.2 I-P6)과 도형 그리기의 끝점 clamp(§4.4)가 이 산식 하나를 씁니다.

돌출량은 실제 렌더 잉크가 넘지 않는 **보수적 상한**입니다 — `ceil(선 폭 pt × 12,700 / 2 × max(cap 배수, join 배수) × 레거시 배율)`.

- **cap** — SQUARE cap 은 끝점에 반폭 정사각형을 덧대 모서리가 (w/2)·√2 떨어지므로 배수 √2 입니다. 끝점이 있는 경로(열린 경로 LINE · ARROW 몸통, 점선의 각 dash)에서만 그려집니다. ROUND · BUTT 는 1 입니다.
- **join** — MITER join 의 첨점은 꼭짓점에서 이등분선 방향으로 (w/2)/sin(θ/2) 떨어지므로(θ = 두 변이 이루는 각) 배수는 모서리 비율 1/sin(θ/2) 입니다. 이 비율이 miter 한도 `MITER_LIMIT`(4)를 넘는 모서리는 렌더러가 BEVEL 로 그려 배수 1 입니다. ROUND · BEVEL 은 1 입니다.
- **모서리 비율** — RECTANGLE · TEXT_BOX · 이미지 창은 직각이라 √2, ELLIPSE 는 모서리 없음(1), LINE · ARROW 는 한 구간이라 join 없음(1), POLYGON 은 정점별 비율 중 한도 이하인 값의 최댓값입니다(`polygonMiterRatio` — 이웃 중복 정점은 건너뛰고, 서로 다른 정점이 3개 미만이면 1). 모서리 각은 **base(로컬) 정점**으로 잽니다 — 렌더러가 로컬 경로를 `canvas.scale` 안에서 그려 모서리 판정이 로컬 경로에서 정해진 뒤 배율로 늘어나기 때문입니다.
- **레거시 배율** — `max(|scaleX|, |scaleY|)` — 선 폭도 배율로 함께 커집니다.
- 두께가 0 이하 · NaN 이면 돌출 0 입니다.

기본 스타일(ROUND cap · ROUND join)에서는 정확히 선 폭 절반이고(2pt → 12,700 EMU), 비기본 스타일에서는 실제 잉크보다 조금 클 수 있습니다(예: 회전하지 않은 사각형 MITER 는 실제 w/2, 상한 (w/2)·√2 — 벽과 작은 틈이 남는 대신 선은 잘리지 않습니다). **화살표 머리 날개는 돌출에 넣지 않습니다** — 끝점 근처 국소 기하라 벽과 나란히 끝점을 놓을 때 잘릴 수 있습니다.

**miter 한도 SSoT**: `MITER_LIMIT` 은 이 object 가 정의하고, 렌더러의 선 Paint 구성(`LinePaintConfigurator`, [Renderer Spec](../renderer/docunote-renderer-spec.md) §5.6)이 같은 상수를 `Paint.strokeMiter` 에 명시 설정합니다(값은 Android 기본과 같은 4 라 렌더 결과는 바뀌지 않습니다).

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/shape/model/LineInkExtent.kt:LineInkExtent` · `:outsetEmu` · `:shapeOutsetEmu` · `:polygonMiterRatio` · `:MITER_LIMIT` · `app/src/main/java/com/starpiece/docunote/domain/document/model/ShapeElement.kt:inkOutsetEmu`

---

## 3. ShapeEngine Interface + Impl [목표 설계]

### 3.1 ShapeEngine interface [계약]

**파일**: `app/src/main/java/com/starpiece/docunote/domain/shape/ShapeEngine.kt`

```kotlin
interface ShapeEngine {
    fun buildShape(
        type: ShapeType,
        startEMU: PointEMU,
        endEMU: PointEMU,
        style: ShapeStyle = ShapeStyle.DEFAULT
    ): ShapeElement
}
```

**책임 범위**: **builder-only**. 사용자 도형 그리기 입력(시작점 + 끝점 + 도형 타입 + 스타일)을 받아 immutable `ShapeElement`를 산출합니다. Document mutation(Page.overlays 추가)은 호출자(`ShapeViewModel`)가 `EditorCommand.AddOverlay`로 dispatch합니다.

`buildShape` 는 4-step 으로 동작합니다: ① `ShapeType.createGeometry(start, end)` 로 geometry 산출 ② `geometry.calculateBounds()` 로 bounds 산출 ③ `RectEMU.ensurePositive()` 로 I-PE1 보장 ④ `ElementId.generate()` 로 새 식별자를 발급하고 도형·이미지 겹침 층 값을 배정해 immutable `ShapeElement` 반환 (구현 상세는 §3.2).

**겹침 층 배정**: `zOrder` 는 builder 가 `StackingTier.GRAPHICS` 값(0)으로 고정 배정하며, 호출자가 `zOrder` 를 지정하는 인자는 없습니다 — 층을 깨는 값을 넣을 통로를 두지 않습니다. 층 값의 권위와 합성 순서 규칙은 [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §3.9 가 소유합니다. 새 도형은 `AddOverlay` 가 리스트 끝에 붙이므로 도형·이미지 층의 맨 위(손글씨 아래)에 놓입니다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/shape/ShapeEngine.kt:ShapeEngine`.

### 3.2 ShapeEngineImpl [목표 설계]

**파일**: `app/src/main/java/com/starpiece/docunote/domain/shape/ShapeEngineImpl.kt`

```kotlin
class ShapeEngineImpl : ShapeEngine {
    override fun buildShape(
        type: ShapeType,
        startEMU: PointEMU,
        endEMU: PointEMU,
        style: ShapeStyle
    ): ShapeElement {
        // 1. Geometry 산출
        val geometry = type.createGeometry(startEMU, endEMU)
        // 2. bounds 산출
        val rawBounds = geometry.calculateBounds()
        // 3. I-PE1 invariant 보장
        val bounds = rawBounds.ensurePositive()
        // 4. immutable ShapeElement 산출 (ElementId 신규 발급, 도형·이미지 겹침 층 배정)
        return ShapeElement(
            id = ElementId.generate(),
            bounds = bounds,
            zOrder = StackingTier.GRAPHICS.zOrder,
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
4. **ShapeElement 산출**: `ElementId.generate()`로 새 UUID 발급, `zOrder` 는 `StackingTier.GRAPHICS` 값(0). immutable `ShapeElement` 인스턴스 반환.

**무상태 (stateless)**: `ShapeEngineImpl`은 어떤 상태도 보유하지 않습니다. Document 의존성 없이 순수 builder 역할만 수행합니다.

### 3.3 Inbound — 제공하는 API [계약]

Shape Module 이 제공하는 공개 API는 builder 메서드(§3.1)와 선 잉크 돌출량 산식(§2.8), 도형 고유 축(§2.1 `baseAxisDegrees`)입니다.

| API | 계약 요약 | 코드 대응 |
|---|---|---|
| `LineInkExtent.outsetEmu(line, cornerMiterRatio, open, scale)` · `.shapeOutsetEmu(shapeType, vertices, line, scale)` · `.polygonMiterRatio(vertices)` · `MITER_LIMIT` | 선 잉크의 축 방향 최대 돌출량(보수적 상한, §2.8). 소비자: `ShapeElement` · `ImageElement` 의 `inkOutsetEmu`(잉크 경계), `ShapeViewModel.updateDrawing`(그리기 끝점 clamp), `LinePaintConfigurator`(miter 한도) | `app/src/main/java/com/starpiece/docunote/domain/shape/model/LineInkExtent.kt:LineInkExtent` |
| `ShapeElement.baseAxisDegrees()` | 회전을 얹기 전 도형 고유 축의 화면상 각도(도) — 선 · 화살표는 그린 방향(scale 반영), 그 밖과 길이 0 선은 0 (§2.1). 소비자: `ShapeElementRebuilder.baseAxisDegrees`(회전 스냅의 화면상 각도) | `app/src/main/java/com/starpiece/docunote/domain/document/model/ShapeElement.kt:baseAxisDegrees` |
| `buildShape(type, startEMU, endEMU, style)` | 시작점 · 끝점 · 도형 타입 · 스타일로부터 immutable `ShapeElement` 산출. geometry → bounds 파생 후 `ensurePositive()` 로 I-PE1 보장, 새 `ElementId` 발급, `zOrder` 는 도형·이미지 겹침 층 값(0) 고정 — 호출자 지정 인자 없음(§3.1). Document mutation(Page.overlays 추가)은 호출자(`ShapeViewModel.commitShape`, §4.4)가 `EditorCommand.AddOverlay` 로 dispatch 한다 | `app/src/main/java/com/starpiece/docunote/domain/shape/ShapeEngine.kt:buildShape` |

### 3.4 Outbound — 의존하는 타 모듈 API [계약]

Shape Module 이 의존하는 타 모듈 API입니다. §1.1 이 열거하던 "책임 외 영역"의 현재 계약 표현입니다.

| 의존 API | 소유 | 코드 대응 |
|---|---|---|
| `CoordinateSystem.emuToPixel` / `pointToPixel` (EMU ↔ pixel 변환) | [Layout Engine Spec](../layout-engine/docunote-layout-engine-spec.md) | `app/src/main/java/com/starpiece/docunote/domain/layout/CoordinateSystem.kt:CoordinateSystem` |
| `DnoteDocumentSerializer` (.dnote 직렬화 / 영속화) | [.dnote 형식 Spec](../dnote/dnote-format-spec.md) | `app/src/main/java/com/starpiece/docunote/data/serializer/dnote/DnoteDocumentSerializer.kt:DnoteDocumentSerializer` |
| `DefaultPageRenderer` (텍스트 / 손글씨 / 이미지 sub-renderer 합성) | [Renderer Spec](../renderer/docunote-renderer-spec.md) | `app/src/main/java/com/starpiece/docunote/presentation/rendering/DefaultPageRenderer.kt:DefaultPageRenderer` |
| `EditorInputLayer` (포인터 입력 어댑터 — 도형 그리기 입력을 `ShapeViewModel.startDrawing` / `updateDrawing` / `commitShape` / `cancelDrawing` 으로 넘긴다. 호출 방향은 어댑터 → 도형이며 도형 모듈 코드는 어댑터에 의존하지 않는다) | 판정 — [Gesture Spec](../gesture/docunote-gesture-spec.md) §11.1 (진입 라우팅의 도형 그리기 경로) · §9.2 (그리기 경로의 두 번째 손가락 핸드오프), 배치 — [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §14 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:EditorInputLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:runShapePath` |
| `EditorEngine` / `EditorCommand` (Document mutation — Page.overlays 추가 / 교체 / 제거 / 순서 조정) | [Editor Spec](../editor/docunote-editor-spec.md) | `app/src/main/java/com/starpiece/docunote/domain/editor/EditorEngine.kt:EditorEngine` |
| `LayoutEngine.hitTestOverlay(document, pageId, pointPageLocal, isCandidate)` (첫 선택 hit — 합성 순서의 역순에서 후보 술어를 만족하는 첫 element. 후보 술어는 기본값 없는 필수 인자, §4.6) | [Layout Engine Spec](../layout-engine/docunote-layout-engine-spec.md) §11.2 | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:hitTestOverlay` |
| `StackingTier` (도형이 배정받는 겹침 층 값의 단일 권위) · `OverlayReorder` (순서 연산 종류) | [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §3.9 | `app/src/main/java/com/starpiece/docunote/domain/document/model/StackingTier.kt:StackingTier` · `app/src/main/java/com/starpiece/docunote/domain/document/OverlayReorder.kt:OverlayReorder` |
| `ElementPagePlacement.drawingEndpoint(pointer, page, outsetAt)` (그리기 끝점의 owner 사각형 · 돌출량 안쪽 두 단계 clamp 와 막힌 변 — §4.4) | [Layout Engine Spec](../layout-engine/docunote-layout-engine-spec.md) §19.9 | `app/src/main/java/com/starpiece/docunote/domain/layout/ElementPagePlacement.kt:drawingEndpoint` |
| `PageElement.translatedIntoPage(page)` (그리기 확정이 잉크 경계가 owner 페이지 밖인 도형을 페이지 안으로 평행 이동 — §4.4) | [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §5.2 I-P6 · §10.1 | `app/src/main/java/com/starpiece/docunote/domain/document/model/PageElement.kt:translatedIntoPage` |
| 로깅 포트 `Logger` — 도형 ViewModel 이 생성자로 받는다(기본값 무동작 구현, DI 결선이 실 구현을 넘긴다) | [Foundation Spec](../foundation/docunote-foundation-spec.md) §5.3 · §3 FND-INV7 | `app/src/main/java/com/starpiece/docunote/domain/common/logging/Logger.kt:Logger` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/ShapeViewModel.kt:ShapeViewModel` |

Shape Module 이 제공하는 API(Inbound)는 §3.3 입니다.

---

## 4. ShapeViewModel [목표 설계]

### 4.1 책임 [계약]

**파일**: `app/src/main/java/com/starpiece/docunote/application/viewmodel/ShapeViewModel.kt`

`ShapeViewModel` 은 도형 모듈의 Application Layer 컴포넌트입니다. 선택 / 이동 / 크기 조절 / 회전 / 삭제 / 순서 조정 등 element 공통 조작은 멤버로 보유하는 `ElementTransformController<ShapeElement>` 가 단일 소유(SSoT)하며, 본 ViewModel 은 그 표면을 read-only forward 합니다. ViewModel 잔존 책임은 도형 *고유* 영역입니다:

- **도형 타입 / 스타일 선택** (`setShapeType` / `setStyle`)
- **도형 그리기 (생성)** — draw-drag 라이프사이클 (`startDrawing` → `updateDrawing` → `commitShape` / `cancelDrawing`, §4.4) + 실시간 프리뷰(`liveShapeState`) + `ShapeEngine.buildShape` builder 호출 + `EditorCommand.AddOverlay` dispatch
- **선택 / 해제 wrap** (`selectShape` / `deselectShape`) — controller 의 선택/해제를 도형 고유 스타일 백업/복원으로 감쌉니다
- **선택 element 스타일 변경** (`updateSelectedStyle`) — 도형 고유 액션, 내용-동일 dirty-guard 포함 (§4.5)

히트 테스트는 본 ViewModel 이 소유하지 않습니다 — Outbound 의존 `LayoutEngine.hitTestOverlay`(§3.4)를 `ElementControllerSet.resolve` 가 소비합니다 (§4.6). 삭제 / 순서 조정은 controller 표면(§4.5)을 그대로 forward 하며 도형 고유 로직을 추가하지 않고, 이동 / 크기 조절 / 회전은 ViewModel 을 거치지 않고 입력 레이어가 controller 를 직접 구동합니다(§4.5).

**생성자 의존성**:

```kotlin
class ShapeViewModel(
    private val shapeEngine: ShapeEngine,         // DIP -- interface 의존
    private val editorViewModel: EditorViewModel  // Document SSoT + EditorCommand dispatch
) : ViewModel()
```

Koin 이 주입하는 것은 위 2개 의존성뿐입니다 — `ShapeViewModel` 은 생성자 본문에서 `ElementTransformController(editorViewModel, ShapeElementRebuilder(), ShapeElement::class, viewModelScope)` 를 VM-local 로 구성해 보유합니다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/application/viewmodel/ShapeViewModel.kt:ShapeViewModel`.

### 4.2 상태 머신 [계약]

도형 조작(선택 + 공통 이동/크기조절/회전)과 도형 생성(draw-drag)은 서로 다른 두 상태 머신으로 분리되어 있습니다.

**생성 상태 — `ShapeDrawingMode`** (`ShapeViewModel` VM-local 소유):

| 값 | 설명 |
|----|------|
| `IDLE` | 그리기 없음 |
| `DRAWING` | 도형 그리기 중 (Touch Down → Move → Up) |

전이: `startDrawing()` 이 IDLE → DRAWING, `commitShape()` / `cancelDrawing()` 이 DRAWING → IDLE.

**완결 횟수 — `completedDrawings`**: 도형 그리기 **완결**(손을 떼어 그리기를 마침 — 확정 성공 · 너무 작음 폐기 · 확정 실패 복귀)마다 1 늘고, 취소(`cancelDrawing()` — 두 번째 손가락(손가락으로 그리는 중이면 시작 창 안일 때만)으로 viewport 조작에 양보 · 시스템 터치 취소 · 입력 코루틴 취소)는 늘리지 않는다. 도형 도구의 1회성 무장은 이 증가로만 풀린다([ADR-0210](../../Decisions/ADR-0210-도형도구1회성무장의그리기완결소비와취소유지.md) — 해제 판정 [Gesture Spec](../gesture/docunote-gesture-spec.md) §11.1 · 결선 [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §12.4). `ShapeDrawingMode` 의 DRAWING → IDLE 전이는 완결과 취소 모두에서 일어나 둘을 가르지 못하므로 해제 계기가 아니다.

**조작 상태 — `ElementTransformMode`** (`ElementTransformController` 소유, `shapeMode: StateFlow<ElementTransformMode>` 로 forward — §4.3):

| 값 | 설명 |
|----|------|
| `IDLE` | 선택 없음 |
| `SELECTED` | 도형 선택됨 (핸들 표시) |
| `MOVING` | 선택 도형 이동 중 |
| `RESIZING` | 선택 도형 크기 조절 중 |
| `ROTATING` | 선택 도형 회전 중 |

`ElementTransformMode` 는 Shape / Image 공통 계약이며 `CROPPING` variant 도 갖지만, Shape 는 crop 기능이 없어 그 variant 로 전이하지 않습니다(Image 전용). 전이는 `ElementTransformController` 의 `select` / `deselect` / `delete` / `move` / `resize` / `rotate` / `finishTransform` / `cancelTransform` 이 구동합니다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/application/viewmodel/ShapeViewModel.kt:ShapeDrawingMode`, `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementTransformMode.kt:ElementTransformMode`.

### 4.3 StateFlow 정의 [계약]

| StateFlow | 타입 | 초기값 | 소유 | 설명 |
|-----------|------|--------|------|------|
| `drawingMode` | `ShapeDrawingMode` | `IDLE` | VM-local | 도형 *생성* 상태 (§4.2) |
| `completedDrawings` | `Long` | `0` | VM-local | 도형 그리기 완결 횟수 — 완결에서만 증가, 취소는 불변 (§4.2) |
| `selectedShapeType` | `ShapeType` | `RECTANGLE` | VM-local | 선택된 도형 타입 (그리기용) |
| `currentStyle` | `ShapeStyle` | `ShapeStyle.DEFAULT` | VM-local | 현재 적용 스타일 |
| `liveShapeState` | `LiveShapeState?` | `null` | VM-local | 실시간 프리뷰 상태 |
| `selectedShapeId` | `ElementId?` | `null` | controller (`selectedId` forward) | 선택된 도형 ID |
| `selectedShapeElement` | `ShapeElement?` | `null` | controller (`selectedElement` forward) | 선택된 도형 전체 데이터 (핸들 SSoT) |
| `shapeMode` | `ElementTransformMode` | `IDLE` | controller (`mode` forward) | 공통 조작 상태 머신 (§4.2) |
| `shapeEnabledReorders` | `Set<OverlayReorder>?` | `null` | controller (`enabledReorders` forward) | 선택 도형이 겹침 층 안에서 지금 받을 수 있는 순서 연산 집합 — 선택 없음 `null`, 조작 중(이동 · 크기 조절 · 회전) 빈 집합, 그 밖은 `Document.enabledReorders` 결과. 순서 조정 진입점의 표시 · 활성 판정 source (§4.5) |
| `shapeEphemeralOwnerPageId` | `PageId?` | `null` | controller (`ephemeralOwnerPageId` forward) | 선택 도형의 ephemeral owner page (cross-page 재귀속) — 이동 중 **포인터**가 놓인 주축 band(페이지가 이어지는 축의 위치로 고른 page — 이웃 페이지 사이 간격이면 간격 중간점 기준 가까운 page)가 바뀌는 순간 그 page 로 바뀐다. 두 page 원점의 차(가로 · 세로 — `InputCoordinateResolver.pageOriginDeltaEmu`)를 변형 오프셋에 누적해 좌표계를 옮긴 뒤 도형을 새 page 사각형 안으로 들인다(전환 순간 한 번 움직인다 — [Editor Spec](../editor/docunote-editor-spec.md) §30.2). 놓은 뒤에는 튀지 않는다 |
| `contextMenuRequest` | `ContextMenuRequest?` | `null` | controller (`contextMenuRequest` forward) | longpress context menu 신호 |
| `shapeBoundaryBlock` | `BoundaryBlock?` | `null` | controller (`boundaryBlock` forward) | 선택 도형 조작(이동 · 리사이즈)이 owner 페이지 벽에 막힌 동안의 막힘 상태 — 막은 페이지 · 막힌 변 · 접촉 경계. 막히지 않으면 null([Editor Spec](../editor/docunote-editor-spec.md) §39.2) |
| `drawingBoundaryBlock` | `BoundaryBlock?` | `null` | VM-local | 도형 그리기 끝점이 owner 페이지 벽에 막힌 동안의 막힘 상태(§4.4 2 · [Editor Spec](../editor/docunote-editor-spec.md) §39.2) |

`shapeEnabledReorders` 는 controller 가 `editorViewModel.document` · 선택 id · 조작 mode 세 흐름을 결합해 파생하고, `SharingStarted.Eagerly` + `stateIn` 으로 구독합니다. 활성 판정 자체는 순서 명령의 무동작 조건과 같은 domain 술어(`Document.enabledReorders` — [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §3.9)에 위임합니다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/application/viewmodel/ShapeViewModel.kt:ShapeViewModel`, `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementTransformController.kt:enabledReorders`.

### 4.4 도형 그리기 (Drawing) [목표 설계]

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

1. **`startDrawing(ownerPageId, startEMU)`**: mode = DRAWING, `LiveShapeState` 생성 (start == end == startEMU, `ownerPageId` 1회 각인). 시작은 페이지 사각형 안 down 만 — 밖 down(문서 주축 범위 밖 · 교차축 회색 · 이웃 페이지 사이 간격)은 [Editor Spec](../editor/docunote-editor-spec.md) §24.5 여백 tap ① 처분이며 `startDrawing` 이 호출되지 않는다
2. **`updateDrawing(currentEMU)`**: `liveShapeState.end` 갱신 (도형 레이어가 그리기 단계에서 읽어 다시 그린다 — 편집 화면은 이 값으로 다시 구성되지 않는다, [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) UI-INV9. `ownerPageId` 는 보존). `end` 는 `ownerPageId` 기준 page-local 이며 owner 페이지 사각형에서 **선 잉크 돌출량만큼 안쪽** 사각형으로 축별 clamp 된다(이탈 축만 경계 고정, 다른 축은 포인터 추종 — 안쪽 사각형 안은 항등) — 그리는 도형의 선이 페이지 변에서 잘리지 않는다. 호출자(입력 어댑터)는 owner 기준으로 무clamp 사상한 점을 그대로 넘기고, `updateDrawing` 이 배치 산식 `ElementPagePlacement.drawingEndpoint`([LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md) §19.9)로 두 단계 clamp 를 한다 — owner 사각형으로 축별 clamp 한 뒤, 그 점으로 잰 live 도형의 돌출량(`LineInkExtent.shapeOutsetEmu` — 종류 · 그리는 기하 · 스타일, §2.8)만큼 안쪽으로 한 번 더 clamp 한다(owner 페이지를 찾지 못하면 받은 값 그대로). 다각형의 모서리 각은 page clamp 뒤 · 돌출 clamp 전 끝점의 기하로 재므로 clamp 로 각이 바뀌어 남는 몇 EMU 초과는 확정의 평행 이동이 들인다. 문서 밖(문서 주축 범위 밖 — 상하 배열은 문서 위 · 아래, 좌우 배열은 문서 왼쪽 · 오른쪽) 프레임도 같은 owner 사상 · 축별 clamp 를 거친다 — 벗어난 축만 경계에 머물고 다른 축은 포인터를 따른다. clamp 전 끝점이 돌출량 안쪽 사각형 밖이면 그 변에 막힌 것이고, `drawingBoundaryBlock`(§4.3)이 막힌 변과 접촉 경계(확정과 같은 element 의 잉크 경계 — 막힌 프레임에서만 만든다)를 낸다([Editor Spec](../editor/docunote-editor-spec.md) §39). 시작 · 확정 · 폐기 · 취소에서 null 이다. 건너뛰는 프레임은 owner page 가 문서에서 조회되지 않는 방어 경로뿐이다(그 동안 `end` 는 마지막 점에 머물고 같은 live 상태에 이어진다)
3. **`commitShape()`**:
   - 최소 크기 검증 (`start.distanceTo(end) < MIN_SHAPE_SIZE_EMU` → 91440 EMU, 약 1mm)
   - `shapeEngine.buildShape()` 호출 — 만든 도형의 잉크 경계가 owner 페이지 밖이면(시작점이 벽에서 돌출량 거리 안에서 시작) 페이지 안으로 평행 이동한다(`translatedIntoPage`, 이미 안이면 같은 인스턴스). 페이지 폭 전체에 걸친 두꺼운 도형은 잉크가 페이지보다 커 덮기 규칙이 적용되어 한쪽 선 바깥이 잘릴 수 있다
   - `editorViewModel.dispatch(EditorCommand.AddOverlay(EditorCommand.AddOverlay.Target.Page(live.ownerPageId), element))` 실행 — dispatch target 은 `LiveShapeState.ownerPageId`(그리기 시작 시점 각인값) 하나만 소비한다(호출자가 산출 책임을 지는 공급형, editor Spec §5.2)
   - mode = IDLE, liveShapeState = null, 완결 횟수 +1
   - 너무 작음 폐기 · 확정 중 예외 복귀도 liveShapeState = null · mode = IDLE · 완결 횟수 +1 — 손을 떼어 그리기를 마친 것이다

**cancelDrawing()**: liveShapeState = null, mode = IDLE, 완결 횟수 불변 — 그리지 않은 것이라 도형 도구 무장을 소비하지 않는다. 두 번째 손가락(손가락으로 그리는 중이면 시작 창 안일 때만 — [Gesture Spec](../gesture/docunote-gesture-spec.md) §9.2, 제스처 엔진이 낸 도형 취소를 입력 어댑터가 실행. 창이 닫힌 뒤 손가락과 스타일러스로 그리는 동안의 손가락은 도형을 취소하지 않는다) · 시스템 터치 취소 · 입력 코루틴 취소에서 불린다.

### 4.5 도형 선택/편집 [목표 설계]

이동 / 크기 조절 / 회전은 `ShapeViewModel` 메서드가 아닙니다 — 입력 레이어가 `transformController` 를 grab 에서 `beginTransform`, 프레임마다 `move` · `resize` · `rotate`(ephemeral 갱신, dispatch 0), release 에서 `finishTransform` 으로 구동하고, 변환이 있었으면 단일 `EditorCommand.ReplaceOverlay`(조작 중 owner 페이지가 바뀐 이동은 `EditorCommand.RelocateOverlay`)로 커밋합니다(변환 0 이면 dispatch 0). 삭제는 `deleteSelectedShape` → `RemoveOverlay` 입니다. dispatch 규범 자체는 [Overview](../../Overview.md) §5.4 · [Editor Spec](../editor/docunote-editor-spec.md) §11 이 소유하며 본 절은 재선언하지 않습니다. `setDocument()` 직접 호출로 Document 를 치환하는 우회는 SSoT 위반으로 금지됩니다 (Undo / Redo / snapshot / Auto-save 통합 손실).

**스타일 변경** (`updateSelectedStyle`, 도형 고유 액션): 선택 도형의 style만 교체한 새 `ShapeElement` 를 산출해 `controller.replace()` 로 교체합니다. 현재 style 과 내용 동일이면 dispatch 를 생략합니다(내용-동일 dirty-guard). `replace` 는 커밋 직전 새 스타일의 잉크 경계를 owner 페이지 안으로 평행 이동합니다 — 두께 · cap · join 변경으로 선이 벽 밖이 되면 안으로 옮겨지고, 잉크가 이미 밖이던 도형은 색만 바꿔도 들어옵니다([Editor Spec](../editor/docunote-editor-spec.md) §30.6).

**이동 / 크기 조절 / 회전**: geometry 산술은 `ShapeElementRebuilder`(`rebuildMoved` / `rebuildResized` / `rebuildRotated`) 가 전담합니다 — `ShapeViewModel` 은 산식을 갖지 않습니다. `rebuildMoved` 는 domain `ShapeElement.translated`(§2.1)에 위임합니다. `rebuildRotated` 는 회전을 받은 값으로 둡니다(결합이 아니라 값 지정 — 결과 회전은 controller 가 grab 시점 element 에서 다시 계산해 넘긴다). 회전 스냅에 쓰는 저장 회전 읽기 `rotationDegrees` 와 고유 축 `baseAxisDegrees`(`ShapeElement.baseAxisDegrees` 위임)도 이 rebuilder 가 제공합니다 — 회전 산출 · 스냅 · 커밋 생략의 규칙은 [Editor Spec](../editor/docunote-editor-spec.md) §34 가 소유합니다. `rebuildResized` 는 `HandlePosition` 기반으로 geometry 를 재계산하고(POLYGON 전용 비례 리사이즈 — 끄는 변이 맞은편 변을 넘으면 폭 · 높이가 음수가 되어 정점이 거울상으로 뒤집히고, 사각형 · 타원처럼 뒤집힌 모양으로 이어 갑니다. 폭이나 높이가 정확히 0 인 프레임은 정점이 한 줄로 납작해지며 bounds 는 아래 `ensurePositive` 가 1 EMU 로 폅니다), `newGeometry.calculateBounds().ensurePositive()` 로 새 bounds 를 산출하며, 회전된 도형은 `ElementTransform.compensatedForCenterShift` 로 시각적 밀림을 보정합니다(Image resize/crop 과 공유하는 산식 — SSoT).

**페이지 경계**: 판정은 잉크 경계(외곽선 잉크 돌출량을 더한 경계, §2.8)로 합니다 — 벽에 닿은 선이 잘리지 않습니다. 이동은 잉크가 owner 페이지 변에 닿은 축에서 멈추고, 리사이즈 핸들은 변에 닿으면 벽 쪽으로 미는 손가락 성분만 멈추고 다른 성분은 손가락을 따르며(회전 없는 도형 · 선·화살표 끝점은 닿은 축만 멈춤, 회전 도형은 벽을 따라 미끄러지고 뒤집힘 구간도 그대로 통과 — 두 곳에 막히면 모서리에서 멈춤), 회전은 놓는 순간 페이지 안으로 평행 이동합니다. 규칙과 집행의 정본은 [Editor Spec](../editor/docunote-editor-spec.md) §30 이며 판정 산식은 `ElementPagePlacement`([LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md) §19)입니다. 그리기의 끝점 clamp(§4.4)와 같은 잉크 경계입니다.

**선택 / 해제**: `selectShape` / `deselectShape` 가 controller 의 선택/해제를 도형 고유 스타일 백업/복원으로 wrap 합니다 (§4.1).

**삭제** (`deleteSelectedShape`): `controller.delete()` 위임 — 단일 `RemoveOverlay` dispatch + deselect.

**순서 조정** (`reorderSelectedShape(reorder)`): `controller.reorder()` 위임 — 선택이 없거나 조작 중이면 no-op, 그 밖에는 선택 도형의 owner page 를 해상해 단일 `EditorCommand.ReorderOverlay` 를 dispatch 한다. 도형은 도형·이미지 겹침 층 안에서만 움직이며(손글씨 위로 올라가지 않는다), 선택은 id 로 유지된다. 명령의 연산 정의 · 무동작 조건 · Undo 입도와 진입 표면(INSERT 탭 순서 섹션 · 컨텍스트 메뉴)의 계약은 [Editor Spec](../editor/docunote-editor-spec.md) §28 이 소유한다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ShapeElementRebuilder.kt:ShapeElementRebuilder` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementTransformController.kt:finishTransform` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/ShapeViewModel.kt:reorderSelectedShape`.

### 4.6 히트 테스트 [계약]

`ShapeViewModel` 은 히트 테스트를 자체 구현하지 않습니다 — 과거 보유했던 bounds 비교 기반 자체 구현은 폐기되었습니다. 현재 계약:

1. Outbound 의존 `LayoutEngine.hitTestOverlay(document, pageId, pointPageLocal, isCandidate)`(§3.4)가 Page-local 좌표에서 합성 순서([Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §3.9)의 **역순**으로 훑어, 후보 술어 `isCandidate` 를 만족하는 첫 `PageElement` 1개를 반환한다 — 렌더와 같은 순서를 쓰므로 같은 겹침 층에서 겹친 지점은 시각상 위(나중에 그려진) element 가 잡힌다.
2. `ElementControllerSet.resolve(pageId, point)` 가 이 콜백을 **단 1회** 호출하며, 후보 술어로 "조작 controller 를 가진 종류(도형 · 이미지)이면서 그 controller 가 지금 선택 중이 아닌 element" 를 넘긴다 — 선택 중인 element 의 hit 는 입력 레이어의 라이브 기하(핸들 · 본체) 판정이 먼저 정하므로 결과는 같다. 손글씨는 후보가 아니므로 위 층에 있어도 그 아래 도형 · 이미지의 첫 선택을 가리지 않는다. 반환된 element 의 타입(`ShapeElement` / `ImageElement`)으로 담당 controller 를 선택한다 — controller 별 narrowing hit test 를 두면 합성 순서 정합이 깨지므로(예: Image 가 Shape 위에 겹친 지점에서 ShapeController 가 hit 을 가로챔), 판정은 이 set 1곳에 캡슐화된다. 후보 술어에는 기본값이 없어 누락은 컴파일 오류다.
3. 선택된 controller 의 선택 콜백(Shape 는 `ShapeViewModel.selectShape` wrap, §4.1)이 호출된다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:hitTestOverlay`, `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementControllerSet.kt:resolve`.

---

## 5. Rendering [목표 설계]

### 5.1 ShapeRenderer interface [계약]

**파일**: `app/src/main/java/com/starpiece/docunote/presentation/rendering/ShapeRenderer.kt`

```kotlin
interface ShapeRenderer {
    fun render(canvas: Canvas, element: ShapeElement, mediaContext: RenderMediaContext, strokeWidthMarginPt: Float = 0f)
    fun renderLiveShape(canvas: Canvas, type: ShapeType, start: PointEMU, end: PointEMU, style: ShapeStyle, mediaContext: RenderMediaContext)
    fun renderHandles(canvas: Canvas, element: ShapeElement, chrome: ResolvedHandleChrome, mediaContext: RenderMediaContext)
    fun invalidatePath(id: ElementId)
}
```

| 메서드 | 호출자 | 설명 |
|--------|--------|------|
| `render` | `DefaultPageRenderer` (RenderingPipeline) · `ShapeLayer` Composable (선택 도형) · 되돌림 강조 Layer (강조 스타일 사본 + 선 폭 여유 — [Renderer Spec](../renderer/docunote-renderer-spec.md) §23.4) | 완성된 도형 렌더링 (Path 캐시 사용). `strokeWidthMarginPt` 는 선 폭 여유 (아래 선 폭 여유 계약) — 앞의 두 호출자는 넘기지 않는다 (기본값 0) |
| `renderLiveShape` | `ShapeLayer` Composable | 그리기 중 실시간 프리뷰 (캐시 미사용, 채우기 50% 투명) |
| `renderHandles` | `ShapeLayer` Composable | 선택 도형의 편집 핸들 (8 resize + 1 rotation). 크기 규격 (핸들 반지름 · 핸들 테두리 두께 · 선택 bounding box 테두리 두께 · 회전 핸들 오프셋) 은 호출자가 넘기는 `chrome` 이 전부 정한다 — 렌더러는 자기 크기 상수를 보유하지 않는다 |
| `invalidatePath` | 현재 production callsite 0 (API 표면) | 지정 `ElementId` 의 Path 캐시 항목을 능동 무효화(멱등). geometry 변화는 합성 key 불일치로 이미 구조적 auto-miss 이므로, 그와 무관하게 능동 무효화가 필요한 경우를 위한 표면 |

**좌표 계약**: element의 모든 vertex/control point는 **page-local EMU** 기준. 호출자가 상위 multi-page 변환 담당. pixel 변환은 `RenderMediaContext.dpi`를 통해 구현체 내부에서 수행.

**매체 시각 동등성**: Editor / Thumbnail / PDF 모두 동일 `ShapeElement` 입력에 대해 시각 동등 결과 보장.

**선 폭 여유 계약**: `render` 의 `strokeWidthMarginPt`(pt, 기본값 0)는 선 — 외곽선과 화살표 머리 — 의 **두께에만** 더하는 총 폭 가산이다(편측은 그 절반). 경로 · 화살표 머리 길이 · 날개각 · dash 간격 · cap/join · 채움은 `element.style` 원본으로 산출하므로 선 폭에 종속된 기하는 여유의 영향을 받지 않는다(§5.2). 음수는 거부한다. 두께만 넓히려는 호출자는 스타일의 선 폭을 바꾸지 않고 이 입력을 쓴다 — 선 폭을 바꾼 스타일은 화살표 머리 길이까지 바꾼다. 모든 구현체는 이 입력을 존중해야 한다.

**chrome 주입 계약**: `renderHandles` 의 `chrome` 은 화면 dp 규격을 표시 시점 viewport 배율로 이미 나눈 값이다 — 길이 3 종 (핸들 반지름 · 핸들 테두리 두께 · 선택 테두리 두께) 은 content px 이고 회전 핸들 오프셋은 page-local EMU 다. 따라서 이 메서드는 배율을 인자로 받지 않으며, 그려진 chrome 은 배율이 몇이든 화면에서 같은 크기다. 규격의 단일 원천과 배율 역보정 산식은 [Editor Spec](../editor/docunote-editor-spec.md) §27 이 소유한다. 이 메서드의 호출자는 편집 화면 레이어뿐이며 PDF · 썸네일 렌더 경로는 호출하지 않는다 — 선택 chrome 은 매체 출력물에 나타나지 않는다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/rendering/ShapeRenderer.kt:ShapeRenderer` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ElementChrome.kt:ResolvedHandleChrome`.

### 5.2 ShapeRendererImpl [계약]

**파일**: `app/src/main/java/com/starpiece/docunote/presentation/shape/rendering/ShapeRendererImpl.kt`

```kotlin
class ShapeRendererImpl : ShapeRenderer
```

dpi 는 생성 인자가 아니라 세 진입점(`render` · `renderLiveShape` · `renderHandles`)이 받는 매체 문맥의 `dpi` 다 — 아래 환산의 `dpi` 는 모두 그 값이다.

**성능 최적화**:

| 기법 | 구현 | 효과 |
|------|------|------|
| **Path 캐시** | `id` + geometry 서명 + dpi 합성 key 의 LRU 캐시(상한 100). 값은 약한 참조로 보관해 메모리 압박 시 GC 회수를 허용(`getOrCreatePath`) | 동일 geometry Path 재생성 방지 — geometry 나 dpi 가 바뀌면(리사이즈 · 다른 dpi 매체 문맥) key 가 달라져 구조적 auto-miss. 같은 도형 항목은 하나라 dpi 가 번갈아 오면 서로 밀어낸다 |
| **Paint 풀링** | `linePaint` / `fillPaint` 재사용 | GC 압력 제거 |

**렌더링 순서** (renderShapeElement):

1. 선 폭 여유 음수 거부 후 Geometry 유효성 검증 (`geometry.validate(shapeType)`)
2. Path 캐시 조회 또는 생성 (`getOrCreatePath(element, dpi)`)
3. `CanvasTransformHelper.withElementTransform()` 적용 (pivot = bounds 중심)
4. 채우기 렌더링 (닫힌 도형 + SOLID 채우기인 경우)
5. 선 렌더링 — 원본 `lineStyle` 로 선 Paint 를 구성한 뒤 두께에만 선 폭 여유를 더한다
6. 화살표 머리 (ARROW 타입만) — 두께는 5 와 같다

**Path 생성**:

| 도형 | Path API |
|------|----------|
| LINE / ARROW | `moveTo(sx,sy)` -> `lineTo(ex,ey)` |
| RECTANGLE / TEXT_BOX | `addRect(left, top, right, bottom)` |
| ELLIPSE | `addOval(left, top, right, bottom)` |
| POLYGON (2-vertex preview) | `moveTo` -> `lineTo` -> `lineTo` -> `close()` |
| POLYGON (N-vertex) | `moveTo(v0)` -> `lineTo(v1)` -> ... -> `lineTo(vN-1)` -> `close()` |

**EMU -> Pixel 변환**: 모든 좌표 변환은 `CoordinateSystem.emuToPixel(emu, dpi)` 사용. 선 두께는 `CoordinateSystem.pointToPixel(pt, dpi)` 사용 (Points -> Pixel) — 선 폭 여유도 같은 환산으로 두께에 더한다.

**LineStyle → Paint 변환**: `LinePaintConfigurator.configure` 에 위임합니다(Image 테두리와 공유하는 SSoT). dash 간격 산식(`LineDash` → 간격 배열)의 정본은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §5.6 이며 본 문서는 재서술하지 않습니다. 선 폭 여유는 이 위임이 원본 선 폭으로 Paint 를 구성한 **뒤** 두께에만 더해지므로 dash 간격에 들지 않습니다 — 외곽선과 화살표 머리가 이 한 지점을 거칩니다.

**화살표 머리 렌더링** (ARROW 타입):
- `atan2`로 시작점 -> 끝점 방향 각도 산출
- 화살표 머리 길이 = 원본 `lineStyle.width * 4` (Points -> Pixel 변환) — 선 폭 여유의 영향을 받지 않는다
- 화살표 머리 두께 = 선 두께 (원본 선 폭 + 선 폭 여유)
- 각도 +/- 30도 (PI/6 라디안) 방향으로 V자 형태
- dash 패턴 미적용 (항상 실선)

**renderLiveShape**: 캐시 미사용, 채우기 alpha 50% 감소 (`alpha * 0.5`).

**renderHandles**: `HandleRenderer.renderHandles(canvas, bounds, transform, dpi, chrome, includeEdgeMidpoints = true)` 위임(도형은 변 중점을 늘 그린다 — 변 중점을 빼는 것은 기운 crop 의 이미지뿐) — 받은 `chrome` 을 그대로 통과시키고 자체 가공하지 않는다. 핸들 좌표는 `HandlePosition.boundsHandlePositions(bounds, chrome.rotationHandleOffsetEmu, includeEdgeMidpoints = true)` 에서 EMU 로 계산하며, 회전 핸들 오프셋도 `chrome` 이 실어 온다 (렌더가 그리는 회전 핸들 자리와 hit 판정이 읽는 자리가 같은 값을 공유한다).

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/shape/rendering/ShapeRendererImpl.kt:ShapeRendererImpl`.

### 5.3 ShapeLayer Composable [목표 설계]

**파일**: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/ShapeLayer.kt`

```kotlin
@Composable
fun ShapeLayer(
    liveShapeState: () -> LiveShapeState?,
    liveShapeOwnerPageOriginContentPx: PointPx?,
    selectedShapeElement: () -> ShapeElement?,
    shapeEphemeralActive: Boolean,
    ownerPageOriginContentPx: PointPx?,
    mediaContext: RenderMediaContext,
    shapeRenderer: ShapeRenderer,
    scaleProvider: () -> Float,
    modifier: Modifier = Modifier
)
```

`liveShapeOwnerPageOriginContentPx` / `ownerPageOriginContentPx` 는 각각 진행 중 프리뷰 / 선택 핸들의 owner 페이지 원점(content pixel, 가로 · 세로 2 차원 — 주축은 앞 page 주축 길이와 그 사이 페이지 간격의 누적, 교차축은 문서 최대 교차축 길이 중심축 정렬. 상하 배열이면 가로는 문서 최대 폭 중심축 정렬, 세로는 앞 page 높이와 간격의 누적)이며, 각 블록은 그 값을 `translate(origin.x, origin.y)` 단일 항으로 주입한다. owner 귀속 판정 · null(owner 미해결) 처리(원점 fallback 금지) · 재정합 규약의 정본은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §18 이다. `shapeEphemeralActive` 는 조작 중(이동 · 리사이즈 · 회전 — 선택 controller mode 의 `isTransforming`) 한정으로 선택 도형 본체를 ephemeral 소스로 함께 그릴지를 게이팅한다. `liveShapeState` · `selectedShapeElement` 는 드래그 점마다 새 값이 되므로 provider 로 받아 Canvas draw 블록에서 부른다 — 값이 바뀌면 이 Layer 와 부모가 다시 구성되지 않고 이 Canvas 만 다시 그린다([UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) UI-INV9).

**Z-Order**: `zIndex(2.5f)` -- InkLayer(Z=2) 위, ImageLayer(Z=2.7) · SelectionLayer(Z=2.8) · CursorLayer(Z=3) 아래.

**렌더링 대상** (SRP 준수):

| 대상 | 조건 | 호출 메서드 |
|------|------|------------|
| 실시간 프리뷰 | `liveShapeState() != null` **&&** `liveShapeOwnerPageOriginContentPx != null` | `shapeRenderer.renderLiveShape()` |
| 편집 핸들 | `selectedShapeElement() != null` **&&** `ownerPageOriginContentPx != null` | `shapeRenderer.renderHandles()` — chrome 은 draw 시점에 해상 |

**렌더링하지 않는 대상**: 완성된 도형 (RenderingPipeline -> DefaultPageRenderer 경로에서 처리).

**`scaleProvider` 의 역할**: 표시 시점 viewport 배율을 **draw 시점에** 읽는 lambda 이며 기본값을 두지 않는다. Canvas draw 블록은 `Density` 를 함께 갖고 있으므로 그 자리에서 화면 dp 규격을 배율 역보정해 핸들 chrome 으로 해상한다 — 배율을 Composable 인자로 직접 읽으면 zoom 프레임마다 recomposition 이 발생하므로 read 지점을 draw 로 미룬다. 이 Layer 는 뷰포트 변환을 받지 않는다 — 콘텐츠 캔버스의 변환 layer 안에서 content px 로 그리므로 줌 · 패닝은 상위 변환 layer 가 단독 전담하고, 배율값은 오직 chrome 크기 역보정에만 쓰인다. 기본값을 두면 배선 누락이 컴파일을 통과해 핸들이 다시 배율에 비례해 확대되므로 필수 인자다. 규격 정본은 [Editor Spec](../editor/docunote-editor-spec.md) §27.

**Canvas Transform**: 레이어 Canvas 는 content px 좌표계다 — 뷰포트 변환(content px → screen px)은 콘텐츠 캔버스의 변환 layer 가 적용하고, 레이어는 owner 원점 translate 와 element transform(`CanvasTransformHelper.withElementTransform`)만 적용한다.

**Compose 최적화**: 각 블록은 자기 상태(`liveShapeState()` / `selectedShapeElement()` — draw 시점 값)가 null 이거나 자기 owner 원점 항이 null 이면 그리기를 스킵한다 — 두 조건이 결합(conjunctive) 진입 조건이며, 정본은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §18 이다.

**패턴**: `InkPreviewLayer` 패턴 참조 (Canvas.nativeCanvas + Box + fillMaxSize).

### 5.4 RenderingPipeline 통합 [목표 설계]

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

## 6. Coordinate System [목표 설계]

### 6.1 좌표계 [목표 설계]

Shape Module의 모든 좌표는 **Page-local EMU** (English Metric Unit) 기준입니다.

- **Page-local**: Page 좌상단 = (0, 0)
- **EMU**: 1 inch = 914,400 EMU (ISO/IEC 29500)
- **좌표 타입**: `Long` -- multi-page 누적 좌표 + extreme zoom 안전 보장

### 6.2 bounds <-> geometry 정합 [목표 설계]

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
- **크기 조절 시**: `ShapeElementRebuilder.rebuildResized()`(§4.5)가 `calculateResizedGeometry()`로 newGeometry 산출 후 `newGeometry.calculateBounds().ensurePositive()`로 newBounds 산출
- **회전 시**: `ElementTransform.rotation`으로 처리 (geometry/bounds 불변)

### 6.3 EMU -> Pixel 변환 [목표 설계]

렌더링 시 `CoordinateSystem.emuToPixel(emu: Long, dpi: Float): Float` 사용.

선 두께(Points 단위) 변환 시 `CoordinateSystem.pointToPixel(pt: Float, dpi: Float): Float` 사용.

---

## 7. DI Configuration [목표 설계]

**파일**: `app/src/main/java/com/starpiece/docunote/di/ViewModelModule.kt`, `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorDependencies.kt`, `app/src/main/java/com/starpiece/docunote/presentation/rendering/assembly/RenderStackAssembler.kt`

```mermaid
graph TB
    subgraph "편집 스코프 (편집 콘텐츠 composition 수명)"
        EditorDeps["EditorDependencies"]
    end

    subgraph "viewModel (백 스택 항목 수명)"
        ShapeVM["ShapeViewModel"]
        EditorVM["EditorViewModel"]
    end

    subgraph "Factory (매번 새 인스턴스)"
        ShapeEngineFactory["ShapeEngine<br/>factory { ShapeEngineImpl() }"]
    end

    subgraph "렌더 스택 조립 (스택마다 새 인스턴스)"
        ShapeRendererFactory["ShapeRendererImpl<br/>RenderStackAssembler.assemble 이 생성"]
    end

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
    ShapeLayerUI -->|provider · 캔버스가 State 로 수집| ShapeVM
```

**DI 등록 상세**:

| 컴포넌트 | Scope | 등록 | 의존성 |
|----------|-------|------|--------|
| `ShapeEngine` | `factory` | `factory<ShapeEngine> { ShapeEngineImpl() }` | 없음 (stateless) |
| `ShapeRendererImpl` | DI 정의 없음 | 렌더 스택 조립 함수(`RenderStackAssembler`)가 스택마다 만든다 — 편집 화면 · PDF · 썸네일 공통 | 없음 — dpi 는 렌더 시점의 매체 문맥에서 읽는다 |
| `ShapeViewModel` | viewModel (백 스택 항목 — 편집 스코프 밖) | `viewModel { (editorViewModel) -> ShapeViewModel(…) }` — 편집 세션 부품 조립이 `koinViewModel` 로 얻는다 | `ShapeEngine`, `EditorViewModel`, `Logger` |
| `DefaultPageRenderer` | DI 정의 없음 | 렌더 스택 조립 함수가 이름 인자로 만든다(`shapeRenderer = shapeRenderer`) | `ShapeRenderer` |

**EditorDependencies** (Presentation Layer 의존성 묶음):

```kotlin
class EditorDependencies(
    // ...
    val shapeRenderer: ShapeRenderer,
    // ...
)
```

`shapeRenderer` 는 렌더 스택 조립 산출(`RenderStack.shapeRenderer`)을 그대로 담는다 — 파이프라인 안의 도형 렌더러와 같은 인스턴스라 미리보기 · 핸들 · 되돌림 강조가 영구 렌더와 같은 렌더러로 그려진다. `ShapeEngine` 은 묶음에 없다 — `ShapeViewModel` 이 DI 에서 따로 받는다.

---

## 8. Related Specs [위임]

| Spec | 관계 |
|------|------|
| [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) | ShapeElement / PageElement sealed 계층, I-PE1 / I-SE1 invariant, 겹침 층 · 합성 순서 · 순서 연산 (§3.9) |
| [Renderer Spec](../renderer/docunote-renderer-spec.md) | ShapeRenderer interface, DefaultPageRenderer 통합, RenderMediaContext |
| [Editor Spec](../editor/docunote-editor-spec.md) | EditorCommand.AddOverlay / RemoveOverlay / ReplaceOverlay / RelocateOverlay / ReorderOverlay, EditorEngine 4-step atomic, element 순서 조정 (§28) |
| [Layout Engine Spec](../layout-engine/docunote-layout-engine-spec.md) | CoordinateSystem, PointEMU / RectEMU, hitTestOverlay |
| [Handwriting Spec](../handwriting/docunote-handwriting-spec.md) | 동일 PageElement 패턴 (StrokeElement), HandwritingViewModel copy-on-write 패턴 |

---

## 9. 모듈 용어 [계약]

| 용어 | 정의 (이 컨텍스트에서의 의미) | 코드 대응 |
|------|------|------|
| `ShapeGeometry` | 도형의 SSoT — 꼭짓점(`vertices`)과 제어점(`controlPoints`)을 보유하며 `ShapeElement.bounds` 는 이로부터 파생되는 캐시 값이다 (§2.2, I-SE1) | `app/src/main/java/com/starpiece/docunote/domain/shape/model/ShapeGeometry.kt:ShapeGeometry` |
| builder-only | `ShapeEngine` 이 element 산출만 담당하고 Document mutation(overlay 추가/교체/제거)은 하지 않는다는 책임 경계 — mutation 은 호출자가 `EditorCommand` 로 dispatch 한다 (§3.1) | `app/src/main/java/com/starpiece/docunote/domain/shape/ShapeEngine.kt:ShapeEngine` |
| 고유 축 (base axis) | 회전을 얹기 전 도형 자체의 화면상 방향 — 선 · 화살표는 그린 방향, 그 밖은 0. 화면상 기울기 = 고유 축 + 저장 회전이며 회전 스냅이 이 화면상 각도를 목표에 붙인다 (§2.1) | `app/src/main/java/com/starpiece/docunote/domain/document/model/ShapeElement.kt:baseAxisDegrees` |
| 잉크 돌출량 (ink outset) | 선이 기하(선 중심)에 걸쳐 그려져 표시 rect 밖으로 나가는 잉크의 축 방향 최대 폭 — 선 폭 절반에 cap · join 배수와 레거시 배율을 곱한 보수적 상한(§2.8). 표시 rect 를 이만큼 넓힌 것이 잉크 경계다 | `app/src/main/java/com/starpiece/docunote/domain/shape/model/LineInkExtent.kt:LineInkExtent` |
| liveShape | 그리기(draw-drag) 진행 중 상태 전체를 원자 결합한 프리뷰 payload — `LiveShapeState`. 시작 owner page(`ownerPageId`)를 1회 각인해 진행 중 프리뷰 owner 해석과 커밋 dispatch target 이 같은 값을 소비하게 한다 (§4.4) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/ShapeViewModel.kt:LiveShapeState` |
| `ensurePositive()` | 단일 점/정지 도형처럼 폭 또는 높이가 0인 `RectEMU` 에 `EPSILON`(1 EMU) padding 을 적용해 I-PE1(`width > 0 && height > 0`) 을 보장하는 `RectEMU` public 메서드 — `ShapeEngineImpl`·`ShapeElementRebuilder`·`StrokeElement`·`ImageElement` 가 공유(DRY) (§2.7) | `app/src/main/java/com/starpiece/docunote/domain/layout/model/RectEMU.kt:ensurePositive` |

---

## 10. 관련 ADR [위임]

| ADR | 제목 | 본 문서와의 관계 |
|---|---|---|
| [ADR-0009](../../Decisions/ADR-0009-EMU정수좌표단위채택.md) | EMU 정수 좌표 단위 채택 (ISO/IEC 29500) | §2.1·§6.1 의 EMU 좌표(`bounds`/`geometry` 의 `PointEMU`/`RectEMU`) 채택의 직접 근거 |
| [ADR-0010](../../Decisions/ADR-0010-element좌표owner페이지로컬EMU.md) | element geometry = owner page-local 절대 EMU | `ShapeElement` 가 `PageElement` 를 구현해 element 귀속 계약을 경유해 따르는 근거 — 본 문서는 이 계약을 직접 규정하지 않고 상속만 한다 |
| [ADR-0012](../../Decisions/ADR-0012-명령dispatchSSoT.md) | 명령 dispatch SSoT (keystone ②) | `ShapeViewModel`/controller 가 `EditorCommand` dispatch 를 소비하는 근거 — 본 문서는 `ShapeViewModel` 의 dispatch 소비 경유로만 관계한다 (§4.4·§4.5) |
| [ADR-0070](../../Decisions/ADR-0070-선택하이라이트렌더의전용레이어귀속과화면엔진세대결속.md) | 선택 하이라이트 렌더의 전용 레이어 귀속과 화면 엔진 세대 결속 | 간접 — 텍스트 선택 하이라이트 레이어에 배정된 Z 슬롯(`SelectionLayer` Z=2.8)이 §5.3 ShapeLayer 의 Z-Order 행에 반영되는 근거. `ShapeLayer` 자체의 Z 값(2.5f)·렌더 대상·좌표 계약은 이 결정으로 바뀌지 않는다 |
| [ADR-0121](../../Decisions/ADR-0121-그리기지우기drag경로의ownerband구속과이탈프레임skip.md) | 그리기·지우기 drag 경로의 owner band 구속 — 첫 hit band 를 벗어난 프레임은 좌표 소비·지우기·커서 갱신을 모두 건너뛴다 | 본 문서의 절을 직접 규정하지 않는다 — 도형 그리기 drag(§4.4)는 ADR-0127 이 규정하고, 이 ADR 의 유효 항(지우개 이탈 프레임 처분)은 [Handwriting Spec](../handwriting/docunote-handwriting-spec.md) §4.3 소유다. 처분은 입력 어댑터가 지고 `updateDrawing` 시그니처는 band 를 모른다는 구조 전제는 ADR-0127 과 공유한다 |
| [ADR-0127](../../Decisions/ADR-0127-그리기drag의owner기준연속사상과페이지사각형시작게이트.md) | 그리기 drag 의 owner 기준 연속 사상 — 손글씨는 page 밖으로 연장하고 표시만 자르며, 도형은 owner 사각형으로 축별 clamp 하고, 시작은 페이지 사각형 안에서만 | §4.4 의 `LiveShapeState.end` 가 `ownerPageId` 기준 page-local 이며 owner 페이지 사각형으로 축별 clamp 된다는 전제와 시작 정의역(페이지 사각형 안 down 만 — 여백 tap ① 처분)의 결정 근거. 그 clamp 를 입력 어댑터가 한다는 자리 조항은 [ADR-0309](../../Decisions/ADR-0309-도형그리기끝점clamp는배치산식한함수가하고사각형clamphelper는domain에둔다.md) 가 부분 대체한다(두 단계 clamp 는 `drawingEndpoint`) |
| [ADR-0128](../../Decisions/ADR-0128-element선택chrome의화면dp고정과핸들겹침최근접판정.md) | element 선택 chrome 의 화면 dp 고정과 핸들 겹침 최근접 판정 — hit 24 dp · 회전 오프셋 40 dp · 메뉴 gap 비대칭 · 고배율 hit 하한 폐기 | §5.1 `renderHandles` 의 `chrome` 인자와 §5.2 위임 서술의 `rotationHandleOffsetEmu` 소비, §5.3 `scaleProvider` 필수 인자의 결정 근거 — 도형 선택 chrome 의 크기 규격이 content px · EMU 상수에서 화면 dp 원천으로 옮겨졌다. 규격 정본은 [Editor Spec](../editor/docunote-editor-spec.md) §27 이며 [ADR-0114](../../Decisions/ADR-0114-텍스트선택핸들드래그확장모델과드래그중메뉴프레임게이트.md) 의 **부분 확장** (대체 아님) 이다. `ShapeElement` 모델 · 좌표 계약 · 렌더 순서는 이 결정으로 바뀌지 않는다 |
| [ADR-0132](../../Decisions/ADR-0132-overlay겹침순서의겹침층모델과구문서reader관용정규화.md) | overlay 겹침 순서의 겹침 층 모델 — zOrder = 층 값(도형·이미지 0 · 손글씨 1) + 층 안 리스트 순서, 구 문서의 reader 관용 정규화 | §2.1 의 `zOrder`(도형·이미지 겹침 층 값)와 `withZOrder`, §3.1 · §3.3 의 `buildShape` 가 층 값을 고정 배정하고 `zOrder` 인자를 두지 않는 근거, §4.5 의 순서 조정이 도형을 도형·이미지 층 안에서만 옮기는 근거 — 도형은 손글씨 위로 올라가지 않는다. 조작 중인 선택 도형 본체와 그리기 중 실시간 프리뷰는 §5.3 `ShapeLayer` 가 합성 캔버스 위 layer 에 그리므로 그동안만 손글씨 위로 보이고 조작 종료 · 확정 시 손글씨 아래로 들어가는데, 합성 분할을 두지 않고 이 표시를 받아들인 것도 이 결정의 귀결이다. `ShapeElement` 의 필드 · geometry · 렌더 경로 · wire 형상은 이 결정으로 바뀌지 않는다 |
| [ADR-0133](../../Decisions/ADR-0133-첫선택hit의합성역순과선택가능후보한정.md) | 첫 선택 hit 의 합성 역순과 선택 가능 후보 한정 — 손글씨는 가림막이 아니다 | §4.6 의 hit 계약 — `hitTestOverlay` 가 합성 순서의 역순으로 훑고, `ElementControllerSet.resolve` 가 "조작 controller 를 가진 종류이면서 선택 중이 아닌 element" 를 기본값 없는 후보 술어로 넘겨 손글씨 아래 도형의 첫 선택을 막지 않는다는 규정의 결정 근거. 이미 선택된 element 의 재-grab 우선([ADR-0122](../../Decisions/ADR-0122-선택element의pageagnostic조작도달성과첫선택의페이지사각형한정.md))은 이 결정으로 바뀌지 않는다 |
| [ADR-0139](../../Decisions/ADR-0139-되돌림강조형상의element종류별정책과표시기하합성층소유.md) | 되돌림 강조 형상의 element 종류별 정책과 표시 기하의 합성층 소유 | §2.6 의 `transformedCorners` / `transformedAabb` 가 변환 꼭짓점 · 외접 사각형 산식의 단일 소유 지점인 근거와, 되돌림 강조가 §5.1 `render` 에 강조 스타일 사본을 넘겨 도형의 자기 윤곽을 그리는 재사용의 근거 — 경로 산출을 복제하지 않으며, 원본과 같은 요소 식별자 · 기하를 넘기므로 §5.2 의 Path 캐시를 공유한다. Decision Outcome 3항 도형 항의 "renderer 인터페이스를 넓히지 않고" 부분은 [ADR-0141](../../Decisions/ADR-0141-도형renderer의선폭여유입력과강조의원본기하유지.md) 이 부분 대체한다(강조 스타일 사본 · 경로 산출 비복제 · 경로 캐시 공유는 무역전). 강조 형상 정책의 정본은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §23.4 이며, `ShapeElement` 모델 · 렌더 순서 · wire 형상은 이 결정으로 바뀌지 않는다 |
| [ADR-0141](../../Decisions/ADR-0141-도형renderer의선폭여유입력과강조의원본기하유지.md) | 도형 renderer 의 선 폭 여유 입력 — 되돌림 강조는 원본 기하에 두께만 더한다 | §5.1 `render` 의 `strokeWidthMarginPt` 입력 · 선 폭 여유 계약 · 호출자 표의 되돌림 강조 Layer 행, §5.2 의 두께 가산 지점(원본 선 스타일로 Paint 를 구성한 뒤)과 화살표 머리 길이의 원본 선 폭 기준의 결정 근거 — 선 폭에 종속된 기하(화살표 머리 길이 · dash 간격)의 권위를 도형 renderer 에 둔 채, 두께만 넓히는 통로를 렌더 호출의 선택 입력으로 연 결정이다. [ADR-0139](../../Decisions/ADR-0139-되돌림강조형상의element종류별정책과표시기하합성층소유.md) 의 3항 도형 항 중 "renderer 인터페이스를 넓히지 않고" 부분을 부분 대체한다. 기존 호출(`DefaultPageRenderer` · `ShapeLayer`)은 여유를 넘기지 않아 매체 출력과 선택 도형 렌더는 이 결정의 영향을 받지 않으며, `ShapeElement` 모델 · Path 캐시 key · wire 형상도 바뀌지 않는다 |
| [ADR-0145](../../Decisions/ADR-0145-폭이다른페이지의가로중심축정렬과페이지원점2D단일권위.md) | 폭이 다른 페이지의 가로 중심축 정렬과 페이지 원점 2D 단일 권위 | §5.3 `ShapeLayer` 의 두 owner 원점 인자(`liveShapeOwnerPageOriginContentPx` · `ownerPageOriginContentPx`)가 가로 · 세로 2 차원 값이고 각 블록이 단일 `translate` 로 주입하는 근거와, §4.3 `shapeEphemeralOwnerPageId` 의 cross-page 재귀속이 두 page 원점의 가로 · 세로 차를 함께 누적해 좌표계를 옮기는 근거(재귀속의 판정 기준과 전환 뒤 절대 위치 보존은 [ADR-0162](../../Decisions/ADR-0162-도형이미지배치경계의owner페이지사각형한정과포인터기준페이지전환.md) 가 부분 대체) — 폭이 다른 page 는 Editor 화면에서 문서 최대 폭 중심축에 가로 중앙 정렬되므로 원점의 가로 성분이 0 이 아닐 수 있다. 이 결정은 상하 배열의 규칙이고, 좌우 배열은 그 거울(최대 높이 중심축 세로 정렬)이라 두 성분을 함께 쓰는 위 두 근거가 배열과 무관하게 성립한다([ADR-0200](../../Decisions/ADR-0200-페이지배열축의선택과영속과전환.md)). 원점의 산출 규약과 배치 기하의 정본은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §18 · §21 이다. `ShapeElement` 의 owner page-local 절대 EMU 좌표계 · `renderLiveShape` 시그니처 · 렌더 순서 · 매체(PDF · 썸네일) 출력 · wire 형상은 이 결정으로 바뀌지 않는다 |
| [ADR-0162](../../Decisions/ADR-0162-도형이미지배치경계의owner페이지사각형한정과포인터기준페이지전환.md) | 도형·이미지 배치 경계의 owner 페이지 사각형 한정과 포인터 기준 페이지 전환 | §4.5 "페이지 경계" 항과 §4.3 `shapeEphemeralOwnerPageId` 의 포인터 기준 재귀속 · 새 page 안 clamp 의 근거 — 규칙의 정본은 [Editor Spec](../editor/docunote-editor-spec.md) §30 |
| [ADR-0163](../../Decisions/ADR-0163-용지변경시도형이미지페이지안밀어넣기와손글씨로드무보정.md) | 용지 변경 시 도형·이미지 페이지 안 밀어 넣기와 손글씨·로드 무보정 | §2.1 `translated` 가 용지 변경의 페이지 안 밀어 넣기와 조작 중 이동의 공통 산출점인 근거 |
| [ADR-0169](../../Decisions/ADR-0169-리사이즈crop벽따라미끄러짐의축기준1D풀이와튐없음보장.md) | 리사이즈·crop 의 벽 따라 미끄러짐 — 벽 쪽으로 미는 성분만 멈추는 축 기준 1D 풀이와 튐 없음 보장 | §4.5 "페이지 경계" 항의 리사이즈 핸들 규칙(벽 쪽으로 미는 성분만 멈춤 · 뒤집힘 통과 · 모서리 정지)의 근거 — 규칙의 정본은 [Editor Spec](../editor/docunote-editor-spec.md) §30.3 ([ADR-0167](../../Decisions/ADR-0167-리사이즈crop벽따라미끄러짐과허용영역2D투영.md) 을 대체) |
| [ADR-0170](../../Decisions/ADR-0170-다각형리사이즈의거울상뒤집힘.md) | 다각형 리사이즈의 거울상 뒤집힘 | §4.5 "이동 / 크기 조절 / 회전" 항의 POLYGON 비례 리사이즈가 맞은편 변을 넘으면 거울상으로 뒤집히는 근거 — 원래 모양으로 되돌아가는 방어 동작을 걷었다 |
| [ADR-0172](../../Decisions/ADR-0172-문서위아래밖포인터의연속좌표와선택핸들도달성.md) | 문서 위·아래 밖 포인터의 연속 좌표와 선택 핸들 도달성 | §4.4 `updateDrawing` 항의 문서 밖 프레임(축별 clamp 로 벗어나지 않은 축 추종) — [ADR-0127](../../Decisions/ADR-0127-그리기drag의owner기준연속사상과페이지사각형시작게이트.md) 1항 부분 대체 |
| [ADR-0168](../../Decisions/ADR-0168-배치판정입력의잉크경계와선폭반영.md) | 배치 판정 입력의 잉크 경계와 선 폭 반영 | §2.8 `LineInkExtent`(돌출량 보수적 상한 · miter 한도 SSoT · 화살표 머리 제외), §4.4 그리기의 잉크 안쪽 clamp · 확정 평행 이동, §4.5 스타일 변경 커밋의 근거 — ADR-0127 3항(끝점 page clamp)을 부분 대체한다 |
| [ADR-0200](../../Decisions/ADR-0200-페이지배열축의선택과영속과전환.md) | 페이지 배열 축(상하 · 좌우)의 선택 · 영속 · 전환 | §4.3 `shapeEphemeralOwnerPageId` 의 포인터 band 가 주축 기준이고 §4.4 `updateDrawing` 의 문서 밖이 문서 주축 범위 밖인 근거 — 좌우 배열은 상하 배열의 거울이다. 도형 모델 · 렌더 · 축별 clamp 산식은 축과 무관하다 |
| [ADR-0208](../../Decisions/ADR-0208-그리기경로와조기종결뒤남은포인터의엔진승격양보.md) | 그리기 경로와 조기 종결 뒤 남은 포인터의 엔진 승격 양보 | §4.4 `cancelDrawing` 의 두 번째 손가락 계기 — 손가락으로 그리는 중이면 시작 창 안의 두 번째 손가락에서 제스처 엔진이 낸 도형 취소, 같은 gesture 가 viewport 조작으로 이어진다(창이 닫힌 뒤 손가락은 무시) |
| [ADR-0210](../../Decisions/ADR-0210-도형도구1회성무장의그리기완결소비와취소유지.md) | 도형 도구 1회성 무장의 그리기 완결 소비와 취소 유지 | §4.2 완결 횟수 `completedDrawings` · §4.3 StateFlow · §4.4 완결 / 취소의 구별 |
| [ADR-0255](../../Decisions/ADR-0255-렌더경로의dpi는매체문맥하나에서읽고렌더러는dpi를생성인자로받지않는다.md) | 렌더 경로의 dpi 는 매체 문맥 하나에서 읽고 렌더러는 dpi 를 생성 인자로 받지 않는다 | §5.1 `renderLiveShape` · `renderHandles` 의 매체 문맥 인자, §5.2 생성 인자 없는 `ShapeRendererImpl` 과 Path 캐시 key 의 dpi, §7 DI 등록 |
| [ADR-0272](../../Decisions/ADR-0272-로그는로깅포트와Android구현객체하나로내고비디버그빌드는info이상을낸다.md) | 로그는 로깅 포트와 Android 구현 객체 하나로 내고 비디버그 빌드는 info 이상을 낸다 | 도형 ViewModel 이 로깅 포트를 생성자로 받는 근거(§3.4 · §7) |
| [ADR-0274](../../Decisions/ADR-0274-도형이미지회전은화면상각도를90도배수에자석형으로붙이고Shift와설정으로끈다.md) | 도형 · 이미지 회전은 화면상 각도를 90° 배수에 자석형으로 붙이고 Shift 와 설정으로 끈다 | §2.1 `baseAxisDegrees`(선 · 화살표의 화면상 방향 기준)와 §4.5 `rebuildRotated` 의 값 지정 계약의 근거 — 규칙의 정본은 [Editor Spec](../editor/docunote-editor-spec.md) §34 |
| [ADR-0308](../../Decisions/ADR-0308-element조작이페이지벽에막히면막힌변의접촉구간을파랑네온으로잠깐밝힌다.md) | element 조작이 페이지 벽에 막히면 막힌 변의 접촉 구간을 파랑 네온으로 잠깐 밝힌다 | §4.3 `shapeBoundaryBlock` · `drawingBoundaryBlock` 과 §4.4 2 의 그리기 끝점 막힘 상태 — 표시 규칙의 정본은 [Editor Spec](../editor/docunote-editor-spec.md) §39 |
| [ADR-0309](../../Decisions/ADR-0309-도형그리기끝점clamp는배치산식한함수가하고사각형clamphelper는domain에둔다.md) | 도형 그리기 끝점 clamp 는 배치 산식 한 함수가 하고 사각형 clamp helper 는 domain 에 둔다 | §4.4 2 — 입력 어댑터는 무clamp 점을 넘기고 두 단계 clamp 는 `drawingEndpoint` 가 한다(ADR-0127 · ADR-0168 의 어댑터 clamp 조항 부분 대체) · §3.4 `drawingEndpoint` 행 |
| [ADR-0310](../../Decisions/ADR-0310-편집화면의이웃페이지사이에간격을두고간격안포인터는가까운페이지의사각형밖으로처분한다.md) | 편집 화면의 이웃 페이지 사이에 간격을 두고, 간격 안 포인터는 가까운 페이지의 사각형 밖으로 처분한다 | §4.4 1 시작의 페이지 간격(사각형 밖) · §4.3 `shapeEphemeralOwnerPageId` 의 band(간격 중간점 기준 가까운 page) · 조작 중 표시의 owner 페이지 원점의 간격 누적 |

그리기 drag 의 owner 기준 clamp 와 시작 정의역은 ADR-0127 이(clamp 자리는 ADR-0309 가), 선택 chrome 의 화면 dp 규격은 ADR-0128 이, 도형의 겹침 층 배정과 층 안 순서 조정은 ADR-0132 가, 첫 선택 hit 의 합성 역순과 후보 한정은 ADR-0133 이, 변환 꼭짓점 산식의 단일 소유와 되돌림 강조의 도형 renderer 재사용은 ADR-0139 가, `render` 의 선 폭 여유 입력은 ADR-0141 이, 조작 중 표시의 owner 페이지 원점 2 차원 주입과 재귀속의 원점 차(가로 · 세로) 누적은 ADR-0145 가, 도형의 페이지 경계(이동 · 놓는 순간 평행 이동 · 포인터 기준 페이지 전환)는 ADR-0162 가, 리사이즈 핸들의 벽 따라 미끄러짐은 ADR-0169 가, 다각형 리사이즈의 거울상 뒤집힘은 ADR-0170 이, 판정 입력의 잉크 경계 · 돌출량 산식 · 그리기와 스타일 변경 커밋의 잉크 집행은 ADR-0168 이, 용지 변경의 밀어 넣기와 `translated` 는 ADR-0163 이 규정한다. 문서 밖 그리기 끝점의 축별 clamp 는 ADR-0172 가, 포인터 band 와 문서 밖이 페이지 배열 축의 주축 기준이라는 점은 ADR-0200 이, 손가락으로 그리는 중이면 시작 창 안의 두 번째 손가락이 진행 도형을 거두고 viewport 조작으로 잇는 것은 ADR-0208 이, 도형 도구의 1회성 무장이 그리기 완결에서만 풀리는 것은 ADR-0210 이, 회전 스냅(선 · 화살표의 화면상 방향 기준 · 회전의 값 지정)은 ADR-0274 가 규정한다. 그 밖에 Shape 모듈을 직접 규정하는 ADR 은 없다.

---

## 11. 관련 코드 위치 [계약]

| 목적 | 경로 |
|------|------|
| ShapeEngine 인터페이스 | `app/src/main/java/com/starpiece/docunote/domain/shape/ShapeEngine.kt` |
| ShapeEngineImpl 구현체 | `app/src/main/java/com/starpiece/docunote/domain/shape/ShapeEngineImpl.kt` |
| ShapeType / ShapeGeometry / ShapeStyle 모델 | `app/src/main/java/com/starpiece/docunote/domain/shape/model/` |
| ShapeElement (PageElement 자식) | `app/src/main/java/com/starpiece/docunote/domain/document/model/ShapeElement.kt` |
| ShapeViewModel | `app/src/main/java/com/starpiece/docunote/application/viewmodel/ShapeViewModel.kt` |
| ElementTransformController / ElementTransformMode / ElementControllerSet (공통 조작 controller) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/` |
| ShapeElementRebuilder (변형 산술) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ShapeElementRebuilder.kt` |
| ShapeRenderer 인터페이스 | `app/src/main/java/com/starpiece/docunote/presentation/rendering/ShapeRenderer.kt` |
| ShapeRendererImpl 구현체 | `app/src/main/java/com/starpiece/docunote/presentation/shape/rendering/ShapeRendererImpl.kt` |
| LinePaintConfigurator (LineStyle → Paint 변환 SSoT) | `app/src/main/java/com/starpiece/docunote/presentation/rendering/util/LinePaintConfigurator.kt` |
| LineInkExtent (선 잉크 돌출량 산식 · miter 한도 SSoT) | `app/src/main/java/com/starpiece/docunote/domain/shape/model/LineInkExtent.kt` |
| ShapeLayer Composable | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/ShapeLayer.kt` |
