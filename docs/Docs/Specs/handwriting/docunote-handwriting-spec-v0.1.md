# Docunote Handwriting Module Spec v0.1

## 목차

1. [Overview](#1-overview)
2. [Domain Model](#2-domain-model)
3. [DeterministicBrush Algorithm](#3-deterministicbrush-algorithm)
4. [HandwritingViewModel](#4-handwritingviewmodel)
5. [Rendering](#5-rendering)
6. [Coordinate System](#6-coordinate-system)
7. [DI Configuration](#7-di-configuration)
8. [Related Specs](#8-related-specs)

---

## 1. Overview

### 1.1 Module 책임

Handwriting Module은 손글씨 입력 처리, 벡터 기반 결정론적 Brush 렌더링, 실시간 프리뷰를 담당합니다.

**핵심 책임**:

- 사용자의 터치/스타일러스 입력을 `StrokePoint` 시퀀스로 수집
- `StrokeElement` (PageElement sealed 자식) 산출 및 Document 통합
- 결정론적 Brush 알고리즘으로 동일 입력에 대해 항상 동일한 시각 결과 보장
- 실시간 live preview와 영구 stroke 렌더링의 시각 동등성 보장
- 지우개 (ERASER) 기능: 선분-원 교차 감지 기반 StrokeElement 삭제

**책임 외 영역** (다른 모듈이 담당):

| 영역 | 담당 모듈 |
|------|-----------|
| 좌표 변환 (EMU ↔ pixel) | Layout Module (`CoordinateSystem`) |
| 직렬화 / .dnote 영속화 | Document Management Module (`DnoteDocumentSerializer`) |
| 텍스트 / 도형 / 이미지 렌더링 | Rendering Module (개별 sub-renderer) |
| 사용자 pointer event 추적 | UI Module (`EditorInputLayer`) |

### 1.2 아키텍처 개요

```
┌─────────────────────────────────────────────────────────────┐
│  Domain Layer                                               │
│  domain/handwriting/                                        │
│    ├── brush/DeterministicBrush.kt     결정론적 굵기 산출    │
│    └── model/                                               │
│        ├── BrushProfile.kt             펜 프로파일           │
│        ├── PenType.kt                  펜 타입 enum          │
│        ├── PenConfig.kt                펜 설정               │
│        ├── PenColors.kt                일반 펜 색상 팔레트   │
│        ├── EraserMode.kt               지우개 모드 enum      │
│        └── StrokePoint.kt              스트로크 좌표 + 필압  │
│  domain/document/model/                                     │
│    ├── StrokeElement.kt                PageElement 자식      │
│    └── PageElement.kt                  sealed super type     │
└─────────────────────────────────────────────────────────────┘
               ↓ (의존)
┌─────────────────────────────────────────────────────────────┐
│  Application Layer                                          │
│  application/viewmodel/                                     │
│    └── HandwritingViewModel.kt         스트로크 수집 + 지우개│
└─────────────────────────────────────────────────────────────┘
               ↓ (의존)
┌─────────────────────────────────────────────────────────────┐
│  Presentation Layer                                         │
│  presentation/                                              │
│    ├── handwriting/rendering/                                │
│    │   └── HandwritingRenderer.kt      영구 stroke 렌더러   │
│    ├── rendering/                                           │
│    │   ├── StrokeRenderer.kt           sub-renderer 인터페이스│
│    │   └── StrokePathGenerator.kt      Path 생성기           │
│    └── compose/screens/layers/                              │
│        ├── BrushPathBuilder.kt         Path/Paint 산출 SSoT │
│        ├── InkPreviewLayer.kt          실시간 preview Layer  │
│        └── EraserCursorDefaults.kt     ERASER 커서 상수      │
└─────────────────────────────────────────────────────────────┘
```

### 1.3 데이터 흐름 요약

```
[사용자 입력]
    │
    ▼
EditorInputLayer (pointer event 추적)
    │ startLiveStroke / continueLiveStroke / endLiveStroke
    ▼
HandwritingViewModel (Application Layer)
    │
    ├─ liveStrokePoints StateFlow → InkPreviewLayer (실시간 preview)
    │                                    │
    │                                    ▼
    │                              BrushPathBuilder → StrokePathGenerator
    │                                    │
    │                                    ▼
    │                              Canvas.drawPath (Compose Canvas)
    │
    └─ endLiveStroke → StrokeElement.create()
                           │
                           ▼
                     EditorCommand.AddOverlay dispatch
                           │
                           ▼
                     Page.overlays (영구 저장)
                           │
                           ▼
                     HandwritingRenderer.render (영구 렌더링)
                           │
                           ▼
                     BrushPathBuilder → StrokePathGenerator → Canvas.drawPath
```

---

## 2. Domain Model

### 2.1 StrokeElement

`StrokeElement`는 `PageElement` sealed interface의 자식으로, 손글씨 스트로크를 나타냅니다.

**패키지**: `com.starpiece.docunote.domain.document.model`

```kotlin
@Serializable
@SerialName("stroke")
class StrokeElement(
    override val id: ElementId,
    override val bounds: RectEMU,
    override val zOrder: Int,
    val penType: PenType,
    val color: Int,          // ARGB
    val baseWidth: Float,    // Points 단위
    val points: List<StrokePoint>
) : PageElement
```

**invariant**:

| ID | 조건 | 검증 시점 |
|----|------|-----------|
| I-PE1 | `bounds.width > 0 && bounds.height > 0` | `init` 블록 |

**companion factory**:

```kotlin
StrokeElement.create(
    points: List<StrokePoint>,
    penType: PenType,
    color: Int,
    baseWidth: Float
): StrokeElement
```

- `ElementId.generate()`로 신규 ID 발급
- `DEFAULT_Z_ORDER = 0`
- bounds 산출: 포인트의 min/max + 단일 점/정지 stroke 시 `RectEMU.EPSILON` padding 적용

**translatedY(deltaY: Long)**: Page 분할(Split)/결합(Merge) 시 Y 좌표 평행 이동. bounds의 top/bottom과 모든 StrokePoint의 y를 deltaY만큼 이동한 새 인스턴스 반환.

### 2.2 StrokePoint

터치/스타일러스 이벤트에서 하나의 포인트를 나타냅니다.

**패키지**: `com.starpiece.docunote.domain.handwriting.model`

```kotlin
@Serializable
data class StrokePoint(
    val x: Long,         // Page-local EMU
    val y: Long,         // Page-local EMU
    val pressure: Float, // 0.0 ~ 1.0
    val timestamp: Long = System.currentTimeMillis()
)
```

- 좌표: Page-local EMU (Long)
- 필압: `0.0f` ~ `1.0f`
- `validate()`: pressure 범위 검증

### 2.3 PenType

```kotlin
@Serializable
enum class PenType {
    PEN,           // 균일 굵기, alpha 255
    PRESSURE_PEN,  // 필압 반응 가변 굵기, alpha 255
    HIGHLIGHTER,   // 넓은 굵기 (10pt), 반투명 (alpha 128)
    ERASER         // 획 단위 삭제, alpha 255
}
```

**SSoT 메서드** (PenConfig factory 등에서 기본값 참조용):

| 메서드 | PEN | PRESSURE_PEN | HIGHLIGHTER | ERASER |
|--------|-----|--------------|-------------|--------|
| `getDefaultWidth()` | 2.0f pt | 2.0f pt | 10.0f pt | 15.0f pt |
| `getDefaultMinWidth()` | 1.0f pt | 1.0f pt | 10.0f pt | 15.0f pt |
| `getDefaultMaxWidth()` | 4.0f pt | 4.0f pt | 10.0f pt | 15.0f pt |
| `getAlpha()` | 255 | 255 | 128 | 255 |
| `supportsVariableWidth()` | false | true | false | false |
| `isEraser()` | false | false | false | true |

### 2.4 PenConfig

사용자가 선택한 펜 설정을 나타내는 immutable data class.

```kotlin
data class PenConfig(
    val penType: PenType = PenType.PEN,
    val color: Int = 0xFF000000.toInt(),
    val baseWidth: Float = 2.0f,
    val minWidth: Float = 1.0f,
    val maxWidth: Float = 4.0f,
    val alpha: Int = 255
)
```

**팩토리 메서드**: `default()`, `highlighter(color)`, `pressurePen(color)`, `eraser()` - 모두 PenType SSoT 값 참조.

**유틸리티**: `validate()`, `withColor()`, `withPenType()`, `withWidth()`, `withAlpha()`, `alphaFloat()`.

**`ALPHA_MAX`** = 255f (8-bit ARGB 표준, Domain Layer SSoT).

### 2.5 BrushProfile

PenType별 결정론적 렌더링 파라미터. 직렬화 불필요 (PenType에서 결정론적으로 도출 가능).

```kotlin
data class BrushProfile(
    val minWidthFactor: Float,   // > 0
    val maxWidthFactor: Float,   // >= minWidthFactor
    val widthMultiplier: Float,  // > 0
    val alpha: Int,              // 0 ~ 255
    val usePressure: Boolean
)
```

**PenType별 BrushProfile 값**:

| PenType | minWidthFactor | maxWidthFactor | widthMultiplier | alpha | usePressure |
|---------|----------------|----------------|-----------------|-------|-------------|
| PEN | 1.0 | 1.0 | 1.0 | 255 | false |
| PRESSURE_PEN | 0.2 | 1.0 | 1.0 | 255 | true |
| HIGHLIGHTER | 1.0 | 1.0 | 3.0 | 128 | false |
| ERASER | 1.0 | 1.0 | 1.0 | 255 | false |

### 2.6 PenColors / HighlighterColors

**PenColors** (일반 펜 색상 팔레트):

| 이름 | ARGB | 용도 |
|------|------|------|
| BLACK | `0xFF000000` | 기본 필기 |
| BLUE | `0xFF0066CC` | 강조, 주석 |
| RED | `0xFFCC0000` | 중요 표시 |
| GREEN | `0xFF009900` | 확인, 추가 정보 |
| PURPLE | `0xFF6633CC` | 참고, 메모 |

**HighlighterColors** (형광펜 색상 팔레트, 반투명 alpha=0x80):

YELLOW / GREEN / PINK / ORANGE / BLUE / PURPLE - 모두 alpha 0x80 (128).

두 object 모두 `ALL: List<Int>` 프로퍼티로 전체 색상 리스트를 제공하며, DrawTab UI에서 색상 선택 버튼을 렌더링할 때 사용됩니다.

### 2.7 EraserMode

```kotlin
@Serializable
enum class EraserMode {
    STROKE_GROUP,  // 획(DrawingElement) 단위 삭제 (구현됨)
    PARTIAL        // 개별 Stroke 단위 정밀 삭제 (미구현, 향후 예정)
}
```

---

## 3. DeterministicBrush Algorithm

### 3.1 설계 목표

- 동일 입력 (baseWidth, pressure, PenType)에 대해 항상 동일한 선 굵기 출력
- IEEE 754 기본 산술 (+, -, \*) 만 사용하여 크로스 플랫폼 결정론성 보장
- Float 정밀도로 충분 (Double 불필요)

### 3.2 DeterministicBrush object

**패키지**: `com.starpiece.docunote.domain.handwriting.brush`

`DeterministicBrush`는 Kotlin `object` (싱글톤)로, PenType별 BrushProfile 캐시를 유지하고 결정론적 선 굵기를 계산합니다.

### 3.3 핵심 수식

```
effectiveWidth(baseWidth, pressure, profile) =
    baseWidth * widthFactor(pressure, profile) * profile.widthMultiplier

widthFactor(pressure, profile) =
    if (profile.usePressure)
        profile.minWidthFactor + (profile.maxWidthFactor - profile.minWidthFactor) * pressure
    else
        1.0
```

### 3.4 API

| 메서드 | 설명 | 입력 | 출력 |
|--------|------|------|------|
| `getProfile(penType)` | PenType에 대응하는 BrushProfile 조회 (캐시) | PenType | BrushProfile |
| `calculateWidth(profile, baseWidth, pressure)` | 결정론적 선 굵기 계산 | BrushProfile, Float, Float | Float (pt) |
| `calculateStrokeWidth(profile, baseWidth, averagePressure)` | 스트로크 대표 선 굵기 (균일 굵기 렌더링용) | BrushProfile, Float, Float | Float (pt) |
| `calculateMaxWidth(profile, baseWidth)` | 바운딩 박스용 최대 선 굵기 (pressure=1.0) | BrushProfile, Float | Float (pt) |

**입력 검증**:
- `baseWidth >= 0f` (IllegalArgumentException)
- `pressure in 0.0f..1.0f` (IllegalArgumentException)

### 3.5 PenType별 동작 예시

**PEN** (baseWidth=2.0, pressure 무관):
```
widthFactor = 1.0 (usePressure=false)
effectiveWidth = 2.0 * 1.0 * 1.0 = 2.0 pt
```

**PRESSURE_PEN** (baseWidth=2.0, pressure=0.7):
```
widthFactor = 0.2 + (1.0 - 0.2) * 0.7 = 0.2 + 0.56 = 0.76
effectiveWidth = 2.0 * 0.76 * 1.0 = 1.52 pt
```

**HIGHLIGHTER** (baseWidth=10.0, pressure 무관):
```
widthFactor = 1.0 (usePressure=false)
effectiveWidth = 10.0 * 1.0 * 3.0 = 30.0 pt
```

---

## 4. HandwritingViewModel

### 4.1 책임

**패키지**: `com.starpiece.docunote.application.viewmodel`

| 책임 | 설명 |
|------|------|
| 실시간 stroke point 누적 | `liveStrokePoints: StateFlow<List<StrokePoint>>` |
| StrokeElement 산출 | `StrokeElement.create()` factory 위임 |
| Document commit | `EditorCommand.AddOverlay` dispatch (EditorViewModel 위임) |
| 전체 StrokeElement 집계 | `allStrokeElements: StateFlow<List<StrokeElement>>` |
| 지우개 처리 | 선분-원 교차 감지 기반 StrokeElement 삭제 |

### 4.2 의존성

```kotlin
class HandwritingViewModel(
    private val editorViewModel: EditorViewModel
) : ViewModel()
```

- `EditorViewModel`만 의존 (단일 dispatch 진입점)
- LayoutEngine, DocumentRepository 등에 직접 의존하지 않음

### 4.3 Live Stroke 생명주기

```
startLiveStroke(point)   → _liveStrokePoints = [point]
continueLiveStroke(point) → _liveStrokePoints += point (immutable 누적)
endLiveStroke(...)        → StrokeElement.create() + AddOverlay dispatch + reset
cancelLiveStroke()        → _liveStrokePoints = emptyList()
```

**endLiveStroke 시그니처**:

```kotlin
fun endLiveStroke(
    targetPageId: PageId,
    penType: PenType,
    color: Int,
    baseWidth: Float
): StrokeElement?
```

- 최소 유효 point 개수: **2** (`MIN_VALID_POINT_COUNT`)
- 2 미만이면 null 반환 + dispatch 안 함 (탭/매우 짧은 stroke 폐기)
- 산출된 StrokeElement는 `EditorCommand.AddOverlay(targetPageId, element)`로 dispatch

### 4.4 allStrokeElements 집계

```kotlin
val allStrokeElements: StateFlow<List<StrokeElement>> = editorViewModel.document
    .map { document -> collectAllStrokeElements(document) }
    .stateIn(scope = viewModelScope, started = SharingStarted.Eagerly, ...)
```

Document의 모든 `Page.overlays`를 traversal하여 `StrokeElement`만 추출합니다. Document 인스턴스 변경 시 자동 재계산됩니다.

### 4.5 지우개 알고리즘

**`eraseStrokeElementsAt(pageId, eraserCenterX, eraserCenterY, eraserRadius)`**

2-단계 교차 감지:

1. **Bounding Box 빠른 필터링**: 지우개 영역(정사각형 AABB)과 StrokeElement의 bounds가 교차하는지 확인
2. **선분-원 정밀 검사**: 각 stroke의 연속 StrokePoint 쌍을 선분으로 간주하고, 지우개 원과의 교차를 이차방정식으로 판별

교차하는 각 StrokeElement에 대해 `EditorCommand.RemoveOverlay`를 개별 dispatch합니다 (fine-grained undo 보장).

**선분-원 교차 알고리즘** (`segmentIntersectsCircle`):

좌표 영역이 EMU Long이므로 `dx * fx` 등의 연산에서 Long overflow 위험이 있습니다. 이를 방지하기 위해 전체 산술 경로를 Double로 격상합니다.

```
a = dx^2 + dy^2
b = 2 * (dx * fx + dy * fy)
c = fx^2 + fy^2 - r^2
discriminant = b^2 - 4ac

교차 조건: discriminant >= 0 이고
  t1 = (-b - sqrt(discriminant)) / (2a)
  t2 = (-b + sqrt(discriminant)) / (2a)
  (t1 in [0,1]) or (t2 in [0,1]) or (t1 < 0 and t2 > 1)
```

---

## 5. Rendering

### 5.1 StrokeRenderer Interface

**패키지**: `com.starpiece.docunote.presentation.rendering`

```kotlin
interface StrokeRenderer {
    fun render(canvas: Canvas, element: StrokeElement, mediaContext: RenderMediaContext)
}
```

- Page-local 좌표계 안에서 단일 StrokeElement를 렌더링하는 sub-renderer interface
- 호출자(DefaultPageRenderer)가 canvas를 page-local 좌표계로 정렬한 상태에서 호출
- 매체(Editor/Thumbnail/PDF) 시각 동등성 보장: `RenderMediaContext`의 target/dpi/colorSpaceHint 차이는 구현체가 흡수

### 5.2 HandwritingRenderer

**패키지**: `com.starpiece.docunote.presentation.handwriting.rendering`

`StrokeRenderer` interface의 표준 구현체.

```kotlin
class HandwritingRenderer(private val dpi: Float) : StrokeRenderer
```

**렌더링 파이프라인** (render 메서드):

1. `BrushPathBuilder.buildPath(element, strokePathGenerator, reusablePath)` — PenType 분기 Path 산출
2. StrokeElement → `PenConfig` 변환
3. `BrushPathBuilder.configureLivePaint(paint, penConfig, mediaContext.dpi)` — Paint 설정
4. `canvas.drawPath(path, paint)`

**성능 최적화**:

| 기법 | 설명 |
|------|------|
| Paint 풀 | PenType별 reusable Paint 인스턴스 (GC 압력 0) |
| Path 재사용 | `reusablePath` in-place reset (매 frame Path 인스턴스 생성 0) |
| StrokePathGenerator 인스턴스 공유 | 생성자 주입 dpi 기반 1회 생성 |

### 5.3 StrokePathGenerator

**패키지**: `com.starpiece.docunote.presentation.rendering`

StrokePoint 리스트를 Android Path로 변환합니다. 두 가지 Path 생성 경로를 제공합니다.

```kotlin
class StrokePathGenerator(private val dpi: Float)
```

#### 5.3.1 Center Path (`generateCenterPath`)

PEN, HIGHLIGHTER 등 균일 굵기 PenType용. `Paint.Style.STROKE` + `strokeWidth`로 렌더링.

알고리즘:
1. EMU → Pixel 좌표 변환 (`CoordinateSystem.emuToPixel`)
2. 중복 포인트 필터링
3. 3+ 포인트: Catmull-Rom 스플라인으로 cubicTo 곡선 생성

#### 5.3.2 Outline Path (`generateOutlinePath`)

PRESSURE_PEN용 가변 굵기 외곽선 Path. `Paint.Style.FILL`로 렌더링.

**알고리즘 개요** (6단계):

1. **전처리**: EMU → Pixel 변환 + 포인트별 halfWidth 계산
   - 위치: `CoordinateSystem.emuToPixel(Long, dpi)` (SSoT)
   - 굵기: `DeterministicBrush.calculateWidth(profile, baseWidth, pressure)` → `CoordinateSystem.pointToPixel(widthPt, dpi)` → `/2`

2. **중복 필터링**: 연속 근접 포인트 제거
   - 기준: 유클리드 거리 < 동적 최소 거리
   - 동적 최소 거리 = `max(MIN_SEGMENT_DISTANCE, maxHalfWidth * HALF_WIDTH_DISTANCE_RATIO)`
   - `MIN_SEGMENT_DISTANCE` = 0.5px, `HALF_WIDTH_DISTANCE_RATIO` = 0.5

3. **경계 케이스 처리**: 단일 포인트 또는 정지 스트로크 → 원으로 렌더링

4. **법선(Normal) 벡터 계산**: 중앙 차분 (내부), 단방향 차분 (끝점), 영벡터 방어

5. **외곽선 포인트 생성**: 좌측 `P + N * halfWidth`, 우측 `P - N * halfWidth`

6. **Path 조립**:
   ```
   moveTo(left[0])
   → Catmull-Rom(left 정방향)
   → tangent-continuous cap (left 끝 → right 끝)
   → Catmull-Rom(right 역방향)
   → tangent-continuous cap (right 시작 → left 시작)
   → close()
   ```

#### 5.3.3 Catmull-Rom → Cubic Bezier 변환

**수식**:

```
tau = 0.5 (Centripetal Catmull-Rom)
t = tau / 3.0 = 1/6

4개 연속 포인트 P0, P1, P2, P3에서 P1-P2 구간:
  CP1 = P1 + (P2 - P0) * t
  CP2 = P2 - (P3 - P1) * t
  cubicTo(CP1, CP2, P2)
```

경계 처리: 첫 세그먼트는 P0 = P1로, 마지막 세그먼트는 P3 = P2로 복제.

#### 5.3.4 Tangent-Continuous Cap

외곽선 끝에서의 접선 방향을 따라가는 cubicTo 캡. G1 연속(접선 연속)을 보장합니다.

```
k = distance(from, to) * 0.75
CP1 = from + normalize(from - fromPrev) * k
CP2 = to - normalize(toNext - to) * k
cubicTo(CP1, CP2, to)
```

`k = 0.75`는 반원에 가까운 둥근 캡을 생성합니다.

**성능 목표**: 1000 포인트 < 5ms.

### 5.4 BrushPathBuilder

**패키지**: `com.starpiece.docunote.presentation.compose.screens.layers`

실시간 preview (InkPreviewLayer)와 영구 stroke (HandwritingRenderer)의 Path/Paint 산출 **단일 SSoT**.

```kotlin
internal object BrushPathBuilder
```

#### 5.4.1 buildLiveStrokeElement

`List<StrokePoint>` + PenConfig → 임시 `StrokeElement` 산출 (시각화 전용). `StrokeElement.create()` factory에 위임합니다. 매 frame 신규 산출 (캐시 없음, KISS).

#### 5.4.2 buildPath

`StrokeElement` → `Path` 산출 (PenType 분기):

| PenType | Path 생성기 | Paint Style |
|---------|------------|-------------|
| PEN | `StrokePathGenerator.generateCenterPath` | STROKE |
| HIGHLIGHTER | `StrokePathGenerator.generateCenterPath` | STROKE |
| PRESSURE_PEN | `StrokePathGenerator.generateOutlinePath` | FILL |
| ERASER | null (Path 산출 없음) | - |

#### 5.4.3 configureLivePaint

`Paint` in-place 설정 (GC 압력 최소화):

| PenType | Style | Cap/Join | Width | Alpha |
|---------|-------|----------|-------|-------|
| PEN | STROKE | ROUND/ROUND | `calculateWidth(pressure=0f)` → `pointToPixel` | 255 |
| PRESSURE_PEN | FILL | (불필요) | (path 안 인코딩) | 255 |
| HIGHLIGHTER | STROKE | ROUND/ROUND | `calculateWidth(pressure=0f)` × 3.0x → `pointToPixel` | 128 |
| ERASER | (false return) | - | - | - |

alpha SSoT: `DeterministicBrush.getProfile(penType).alpha`.

### 5.5 InkPreviewLayer

**패키지**: `com.starpiece.docunote.presentation.compose.screens.layers`

Compose `@Composable` 함수로, 사용자 펜 입력 중 실시간 stroke preview를 시각화합니다.

```kotlin
@Composable
fun InkPreviewLayer(
    handwritingViewModel: HandwritingViewModel,
    pageViewports: List<PageViewport>,
    targetPageId: PageId?,
    dpi: Float,
    penConfig: PenConfig,
    positionCalculator: PositionCalculator,
    modifier: Modifier = Modifier
)
```

**동작 흐름**:

1. `liveStrokePoints` StateFlow 구독 (`collectAsStateWithLifecycle`)
2. 진입 가드 (빈 리스트, null pageId, viewport 외 page)
3. PenType 분기 시각화:
   - **PEN / PRESSURE_PEN / HIGHLIGHTER**: `BrushPathBuilder.buildLiveStrokeElement` → `buildPath` → `configureLivePaint` → `drawIntoCanvas` → `nativeCanvas.drawPath`
   - **ERASER**: `positionCalculator.documentToScreenPixel` → `drawCircle` (EraserCursorDefaults SSoT)

**좌표 변환 경로**:

| 좌표 | 변환 경로 | SSoT |
|------|-----------|------|
| Page-local EMU → Page-local pixel | StrokePathGenerator 안 `CoordinateSystem.emuToPixel` | CoordinateSystem |
| Page-local pixel → Content space pixel | `nativeCanvas.translate(0f, pageTopContentPx)` | PageViewport |
| ERASER last point EMU → Content space pixel | `positionCalculator.documentToScreenPixel` + `pageTopContentPx` | PositionCalculator |

**GC 최적화**:

| 객체 | 전략 |
|------|------|
| Path | `remember { Path() }` + in-place reset |
| Paint | `remember { Paint() }` + in-place reset |
| StrokePathGenerator | `remember(dpi) { StrokePathGenerator(dpi) }` |

### 5.6 EraserCursorDefaults

ERASER cursor 시각 정책 SSoT.

| 상수 | 값 | 설명 |
|------|----|------|
| `COLOR` | `Color.Gray` | 커서 색상 |
| `ALPHA` | `0.5f` | 커서 투명도 |
| `OUTLINE_STROKE_WIDTH_PX` | `2f` | 커서 외곽선 굵기 |

### 5.7 영구-실시간 시각 동등성 보장

`BrushPathBuilder`가 Path 산출과 Paint 설정의 단일 SSoT 역할을 수행하여, 영구 stroke (HandwritingRenderer)와 실시간 preview (InkPreviewLayer)의 시각 동등성이 자동으로 보장됩니다.

| 측면 | 실시간 | 영구 | 동등성 |
|------|--------|------|--------|
| Path 산출 | BrushPathBuilder.buildPath | BrushPathBuilder.buildPath | 동등 |
| Paint Style | BrushPathBuilder.configureLivePaint | BrushPathBuilder.configureLivePaint | 동등 |
| strokeCap/Join | ROUND/ROUND | ROUND/ROUND | 동등 |
| strokeWidth | calculateWidth(pressure=0f) → pointToPixel | 동일 | 동등 |
| color | element.color | element.color | 동등 |
| alpha | profile.alpha | profile.alpha | 동등 |

---

## 6. Coordinate System

### 6.1 좌표 단위

| 단위 | 용도 | 영역 |
|------|------|------|
| Page-local EMU (Long) | 도메인 모델 저장 / 직렬화 | StrokePoint.x, StrokePoint.y |
| Points (Float) | 펜 굵기 | PenConfig.baseWidth, DeterministicBrush 출력 |
| Pixel (Float) | 화면 렌더링 | StrokePathGenerator 내부 |

### 6.2 변환 경로

**EMU → Pixel** (렌더링 시):
```
pixel = CoordinateSystem.emuToPixel(emu: Long, dpi: Float)
      = emu * (dpi / EMU_PER_INCH)
```

**Points → Pixel** (선 굵기 변환):
```
pixel = CoordinateSystem.pointToPixel(points: Float, dpi: Float)
      = points * dpi / POINTS_PER_INCH
```

**Pixel → EMU** (입력 좌표 저장):
```
emu = CoordinateSystem.pixelToEMU(pixel: Float, dpi: Float)
    = pixel * (EMU_PER_INCH / dpi)
```

### 6.3 상수 (CoordinateSystem SSoT)

| 상수 | 값 | 설명 |
|------|----|------|
| `EMU_PER_INCH` | 914,400 | ISO/IEC 29500 |
| `EMU_PER_PT` | 12,700 | 타이포그래피 |
| `POINTS_PER_INCH` | 72f | Adobe/DTP 표준 |
| `DEFAULT_DPI` | 160f | Android mdpi 기준 |

### 6.4 좌표 변환 주체별 경로

| 변환 path | 주체 | 비고 |
|-----------|------|------|
| StrokePoint EMU → Path pixel (PEN/HIGHLIGHTER/PRESSURE_PEN) | StrokePathGenerator | CoordinateSystem.emuToPixel SSoT 활용 |
| StrokePoint EMU → Content pixel (ERASER cursor) | PositionCalculator.documentToScreenPixel | 내부적으로 CoordinateSystem.emuToPixel 호출 |
| baseWidth Points → pixel (선 굵기) | BrushPathBuilder.configureLivePaint | CoordinateSystem.pointToPixel SSoT 활용 |
| 사용자 pixel 입력 → Page-local EMU | EditorInputLayer (호출자) | CoordinateSystem.pixelToEMU 활용 |

---

## 7. DI Configuration

### 7.1 ViewModelModule 등록

**HandwritingRenderer Factory**:

```kotlin
factory { (dpi: Float) ->
    HandwritingRenderer(dpi)
}
```

EditorDependencies scope 안에서 `get { parametersOf(dpi) }`로 생성되며, `StrokeRenderer` interface로 cast되어 PageRenderer에 주입됩니다.

**HandwritingViewModel viewModel 등록**:

```kotlin
viewModel { (editorViewModel: EditorViewModel) ->
    HandwritingViewModel(editorViewModel = editorViewModel)
}
```

EditorScreen에서 `koinViewModel<HandwritingViewModel>(parameters = { parametersOf(editorViewModel) })`로 산출됩니다.

### 7.2 EditorDependencies 내부 wiring

```kotlin
// EditorDependencies scoped 안에서:
val handwritingRenderer: HandwritingRenderer = get { parametersOf(dpi) }

// PageRenderer 조립:
val pageRenderer: PageRenderer = get {
    parametersOf(
        layoutEngine,
        textRenderer,
        handwritingRenderer as V2StrokeRenderer,  // interface cast
        shapeRendererInstance as ShapeRenderer,
        imageRendererInstance as ImageRenderer,
        backgroundRenderer
    )
}
```

**DPI 정합**: `DpiConstants.densityToDpi(screenDensity)` SSoT → HandwritingRenderer / StrokePathGenerator / BrushPathBuilder 모두 동일 dpi 사용.

### 7.3 의존성 그래프 요약

```
EditorScreen
├── EditorViewModel (viewModel scope)
│   └── EditorEngine (dispatch 진입점)
│
├── HandwritingViewModel (viewModel scope)
│   └── EditorViewModel (parametersOf 주입)
│
└── EditorDependencies (Editor scope)
    ├── HandwritingRenderer (factory, dpi 주입)
    │   └── StrokePathGenerator (내부 생성, dpi 전달)
    │
    └── PageRenderer (DefaultPageRenderer)
        └── StrokeRenderer = HandwritingRenderer (interface cast)
```

---

## 8. Related Specs

| Spec | 관련 내용 |
|------|-----------|
| Domain Model Spec v0.7 | §3.9.1 StrokeElement, §3.9 PageElement, §6.6 StrokePoint |
| dnote-format-spec v2.6 | §6.6 StrokeElement wire format (`@SerialName("stroke")` discriminator) |
| Renderer Spec v0.7 | §11.3 StrokeRenderer interface, sub-renderer 계약 |
| Editor Spec v0.10 | §5.4 EditorCommand.AddOverlay / RemoveOverlay dispatch 정책 |
| Layout Engine Spec v0.4 | §8.3 Split / §9.3 Merge 시 PageElement.translatedY 사용 |
