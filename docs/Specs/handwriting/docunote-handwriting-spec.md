# Docunote Handwriting Spec

## 메타데이터

| 항목 | 내용 |
|------|------|
| Date | 2026-09-02 |
| Status | Draft |
| Scope | 손글씨 입력 처리 / 결정론적 Brush 렌더링 (Domain Model · DeterministicBrush 알고리즘 · HandwritingViewModel · Rendering) |
| Bounded Context | 손글씨 스트로크 입력과 결정론적 렌더링을 담당하는 경계 (`domain/handwriting` · `presentation/handwriting`) |
| Related | [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) |

---

## 0. 표기 규약

- 본 문서의 의사코드·타입 표기는 추상 표기이며, 실제 Kotlin 시그니처·문법을 전제하지 않는다. 실 시그니처의 정본은 각 절의 코드 대응 앵커가 가리키는 코드다.
- 모든 절 제목에는 등급을 표기한다. 무표기 절은 금지된다.
  - **[계약]** — 코드와의 일치가 실측 검증된 규범. 코드 대응 앵커 필수. 문서-코드 게이트의 강제 검사 대상이며, 구현·재구현의 근거로 인용할 수 있다.
  - **[목표 설계]** — 설계 의도. 코드와 일치하지 않을 수 있으며, 구현 근거로 인용해서는 안 된다.
  - **[위임]** — 정본을 타 문서로 넘기거나 참조 목록만 담는 절. 자체 규범을 갖지 않는다.
- 절 번호는 개정 간 안정 유지한다. 재배열·번호 재사용 금지, 신설 절은 말미 추가. (코드 KDoc 의 무버전 인용 "Handwriting Spec §N" 이 성립하기 위한 전제)
- 모델 계층의 invariant ID (`I-PE1` 등 `I-…`) 는 [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) 이 정의하며 본 문서는 인용만 한다. Handwriting Module 자체 invariant ID 는 없다.
- 타 모듈의 책임을 서술하지 않는다. 책임 분배의 정본은 [Overview](../../Overview.md) 의 모듈 지도이며, 본 문서는 자기 모듈의 의존 관계를 §2.9 Outbound 로만 표현한다.
- 코드 대응 앵커는 심볼 기반 (`{경로.kt:심볼}`) 으로 적고 라인 번호는 적지 않는다. 경로는 코드 저장소 루트 기준이다 (`app/src/main/java/com/starpiece/docunote/…`).

---

## 1. Overview [목표 설계]

### 1.1 Module 책임 [목표 설계]

Handwriting Module은 손글씨 입력 처리, 벡터 기반 결정론적 Brush 렌더링, 실시간 프리뷰를 담당합니다.

**핵심 책임**:

- 사용자의 터치/스타일러스 입력을 `StrokePoint` 시퀀스로 수집
- `StrokeElement` (PageElement sealed 자식) 산출 및 Document 통합
- 결정론적 Brush 알고리즘으로 동일 입력에 대해 항상 동일한 시각 결과 보장
- 실시간 live preview와 영구 stroke 렌더링의 시각 동등성 보장
- 지우개 (ERASER) 기능: 지우개 원이 획의 보이는 잉크(중심선 ± 잉크 반폭)에 닿으면 그 StrokeElement 삭제 — 크기는 사용자가 조절하고, 필압 반영은 선택
- 획 잉크 반폭 산식(`StrokeInkExtent`)을 지우개 · 올가미 판정과 획 잉크 경계에 공급한다. 획의 선택 · 이동 · 복사는 탭이 아니라 올가미로만 한다 — 그 계약은 [Editor Spec](../editor/docunote-editor-spec.md) §38 이 소유한다

다른 모듈이 담당하는 영역과 본 모듈이 소비하는 그 API 는 §2.9 Outbound 참고.

### 1.2 아키텍처 개요 [목표 설계]

```mermaid
graph TB
    subgraph Domain["Domain Layer"]
        DeterministicBrush["brush/DeterministicBrush.kt<br/>결정론적 굵기 산출"]
        StrokeInkExtent["brush/StrokeInkExtent.kt<br/>획 잉크 반폭"]
        BrushProfile["model/BrushProfile.kt"]
        PenType["model/PenType.kt"]
        PenConfig["model/PenConfig.kt"]
        PenColors["model/PenColors.kt"]
        EraserSize["model/EraserSize.kt<br/>지우개 크기 산식"]
        StrokePoint["model/StrokePoint.kt"]
        StrokeElement["document/model/StrokeElement.kt<br/>PageElement 자식"]
        PageElement["document/model/PageElement.kt<br/>sealed super type"]
    end

    subgraph Application["Application Layer"]
        HandwritingVM["viewmodel/HandwritingViewModel.kt<br/>스트로크 수집 + 지우개"]
    end

    subgraph Presentation["Presentation Layer"]
        HandwritingRenderer["handwriting/rendering/HandwritingRenderer.kt<br/>영구 stroke 렌더러"]
        StrokeRenderer["rendering/StrokeRenderer.kt<br/>sub-renderer interface"]
        StrokePathGenerator["rendering/StrokePathGenerator.kt<br/>Path 생성기"]
        BrushPathBuilder["handwriting/rendering/BrushPathBuilder.kt<br/>Path/Paint 산출 SSoT"]
        InkPreviewLayer["compose/screens/layers/InkPreviewLayer.kt<br/>실시간 preview + ERASER 커서"]
        EraserCursorDefaults["compose/screens/layers/EraserCursorDefaults.kt<br/>ERASER 커서 스타일 상수"]
    end

    Domain --> Application
    Application --> Presentation
    HandwritingRenderer -.->|implements| StrokeRenderer
```

### 1.3 데이터 흐름 요약 [목표 설계]

```mermaid
flowchart TD
    UserInput["사용자 입력"] --> InputLayer["EditorInputLayer<br/>pointer event 추적"]
    InputLayer -->|"startLiveStroke(ownerPageId, point) / continueLiveStroke / endLiveStroke"| VM["HandwritingViewModel<br/>(Application Layer)"]

    VM -->|liveStroke StateFlow| Preview["InkPreviewLayer<br/>(실시간 preview)"]
    Preview --> BPB1["BrushPathBuilder → StrokePathGenerator"]
    BPB1 --> Draw1["Canvas.drawPath<br/>(Compose Canvas)"]

    VM -->|endLiveStroke| Factory["StrokeElement.create() → NewStroke(element, 원본)"]
    Factory --> Pin["원본을 편집 화면 본문 저장소에 고정"]
    Pin --> Dispatch["EditorCommand.AddOverlay dispatch"]
    Dispatch --> Overlays["Page.overlays<br/>(영구 저장)"]
    Overlays --> HR["HandwritingRenderer.render<br/>(영구 렌더링)"]
    HR -->|"원본(없으면 화면만 LOD) 점 열"| BPB2["BrushPathBuilder → StrokePathGenerator"]
    BPB2 --> Draw2["Canvas.drawPath"]
```

---

## 2. Domain Model [목표 설계]

### 2.1 StrokeElement [목표 설계]

`StrokeElement`는 `PageElement` sealed interface의 자식으로, 손글씨 스트로크를 나타냅니다.

**패키지**: `app/src/main/java/com/starpiece/docunote/domain/document/model/`

```kotlin
class StrokeElement(
    override val id: ElementId,
    override val bounds: RectEMU,
    override val zOrder: Int,
    val penType: PenType,
    val color: Int,          // ARGB
    val baseWidth: Float,    // Points 단위
    val body: StrokeBodyKey, // 원본 키 — 점 목록(StrokeBody)은 본문 저장소가 쥔다
    val lod: StrokeLod       // LOD — 원본이 메모리에 없을 때 화면 · 지우개가 쓴다
) : PageElement {
    val origin: PointEMU     // bounds 좌상단 — 원본 · LOD 점은 이 원점 기준 상대 EMU
}
```

element 형태(머리 · 원본 키 · LOD)의 정본은 [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §3.9.1 · §12 다. kotlinx 직렬화 어노테이션이 없다 — wire 3.0 컨테이너(쓰기 4.1 · 읽기 3.x · 4.x — 점은 원본 그대로 페이지 레코드 항목에 이진 부호로, `document.json` 에는 원본 항목 이름 `body`)는 Data 의 overlay 직렬화기 · 3.0 컨테이너 writer 가 쓰고 읽으며, 2.x(점은 page-local 절대 EMU 인라인)는 읽기만 한다([Storage Spec](../storage/docunote-storage-spec.md) §8.1 · [.dnote 형식 Spec](../dnote/dnote-format-spec.md) §6.6.2 · §17).

**invariant**:

| ID | 조건 | 검증 시점 |
|----|------|-----------|
| I-PE1 | `bounds.width > 0 && bounds.height > 0` | `init` 블록 |

**companion factory**:

```kotlin
StrokeElement.create(
    points: List<StrokePoint>,   // page-local 절대 EMU
    penType: PenType,
    color: Int,
    baseWidth: Float
): NewStroke                     // (element, 원본) — 호출자가 원본을 element.body 키로 고정한 뒤 문서에 넣는다
```

- `ElementId.generate()`로 신규 ID 발급
- `zOrder` = 손글씨 겹침 층 값(`StackingTier.HANDWRITING`, 1) — 호출자가 지정하는 인자는 없다. 손글씨는 항상 도형·이미지(겹침 층 0) 위에 그려진다 ([Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §3.9)
- bounds 산출: 포인트의 min/max + 단일 점/정지 stroke 시 `RectEMU.EPSILON` padding 적용
- 원본 = 점 − bounds 좌상단(`StrokeBody.fromAbsolute`), 원본 키 = `BodyKeys.newStroke()`, LOD = `LodFactory.strokeLod(원본)` — 원본이 생기는 순간 LOD 를 만든다([ADR-0220](../../Decisions/ADR-0220-LOD는원본이생기는순간만든다.md))

**withZOrder(zOrder: Int)**: 겹침 층 값만 바꾼 인스턴스 반환 — 값이 현재와 같으면 같은 인스턴스, 다르면 원본 키 · LOD 참조를 그대로 옮긴 새 인스턴스. `.dnote` reader 의 겹침 층 로드 정규화 전용이다 (Domain Model Spec §3.9).

### 2.2 StrokePoint [목표 설계]

터치/스타일러스 이벤트에서 하나의 포인트를 나타냅니다.

**패키지**: `app/src/main/java/com/starpiece/docunote/domain/handwriting/model/`

```kotlin
@Serializable
data class StrokePoint(
    val x: Long,         // EMU — 좌표 공간은 담는 쪽이 정한다
    val y: Long,         // EMU
    val pressure: Float, // 0.0 ~ 1.0
    val timestamp: Long = System.currentTimeMillis()
)
```

- 좌표: Long EMU — 공간은 담는 쪽이 정한다: 진행 중 획 · wire 는 page-local 절대, 획 원본(`StrokeBody`)은 그 획 element 원점(`bounds` 좌상단) 기준 상대 ([Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §3.13.3)
- 필압: `0.0f` ~ `1.0f`
- `validate()`: pressure 범위 검증

### 2.3 PenType [목표 설계]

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
| `supportsVariableWidth()` | false | true | false | false |
| `isEraser()` | false | false | false | true |

ERASER 의 기본 굵기 15.0f 는 **지우개 크기 값**이다 — 획을 그리지 않으므로 선 굵기가 아니라, 지우개 원의 반경 · 지름을 내는 입력이다(반경 = 크기 값 × 2 → 30pt, 지름 60pt — 산식은 §2.10).

### 2.4 PenConfig [목표 설계]

사용자가 선택한 펜 설정을 나타내는 immutable data class.

```kotlin
data class PenConfig(
    val penType: PenType = PenType.PEN,
    val color: Int = 0xFF000000.toInt(),
    val baseWidth: Float = 2.0f,
    val minWidth: Float = 1.0f,
    val maxWidth: Float = 4.0f,
    val eraserPressureEnabled: Boolean = false
)
```

- 지우개를 고른 동안 `baseWidth` 는 지우개 크기 값이다(§2.3). 반경 · 지름은 §2.10 이 이 값에서 낸다.
- `eraserPressureEnabled` 는 지우개 반경에 필압을 반영하는지다(기본 꺼짐). 켜면 반경이 프레임마다 그 순간의 필압으로 정해진다(§2.10). `withPenType` · `withColor` · `withWidth` 가 `copy` 라 도구를 바꿔도 값이 유지되며, 지우개가 아닌 도구에는 효과가 없다.

PenConfig 는 alpha 를 갖지 않는다 — 획 불투명도는 사용자 설정이 아니라 PenType 에서 결정론적으로
도출되는 렌더 특성이며, 값 정의는 §2.5 표다.
반투명이 필요한 색(형광펜)은 색상 값 자체의 ARGB alpha 로 표현한다.

**팩토리 메서드**: `default()`, `highlighter(color)`, `pressurePen(color)`, `eraser()` - 모두 PenType SSoT 값 참조.

**유틸리티**: `validate()`, `withColor()`, `withPenType()`, `withWidth()`.

### 2.5 BrushProfile [계약]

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

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/handwriting/model/BrushProfile.kt:BrushProfile` · `app/src/main/java/com/starpiece/docunote/domain/handwriting/brush/DeterministicBrush.kt:DeterministicBrush`

### 2.6 PenColors / HighlighterColors [목표 설계]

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

### 2.7 지우개 삭제 단위 [목표 설계]

지우개는 **획 단위**로 지운다 — 지우개 원이 획의 잉크에 닿으면 그 `StrokeElement` 를 통째로 제거한다(판정은 §4.5). 삭제 단위를 고르는 모드 값은 없다.

획의 일부만 지우는 **부분 지우개**(지우개 경로와 획 경로의 교차 감지 · 획 분할)는 목표 방향이며 구현되지 않았다.

### 2.8 Inbound — 제공하는 API [계약]

§2 가 정의하는 Domain Model 공개 타입과 그 factory / SSoT 메서드입니다 — Application·Presentation 계층 및 타 모듈이 직접 소비합니다.

| 타입 / 메서드 | 시그니처 | 역할 |
|---|---|---|
| `StrokeElement.create` | `fun create(points: List<StrokePoint>, penType: PenType, color: Int, baseWidth: Float): NewStroke` | 절대 point 리스트로부터 immutable `StrokeElement` 와 그 원본 산출 — bounds 자동 계산 + I-PE1 invariant 보장 + 손글씨 겹침 층 값(1) 배정 + 원본 키 발급 · LOD 생성 (§2.1) |
| `StrokeElement.withZOrder` | `fun withZOrder(zOrder: Int): StrokeElement` | 겹침 층 값만 바꾼 인스턴스 반환 — 같은 값이면 같은 인스턴스, 원본 키 · LOD 참조 공유 (`PageElement` 공통 계약 override, §2.1) |
| `PenType` (enum) | `getDefaultWidth()` / `getDefaultMinWidth()` / `getDefaultMaxWidth()` / `supportsVariableWidth()` / `isEraser()` | 펜 타입별 기본값 SSoT — `PenConfig` factory 등이 참조 (§2.3) |
| `PenConfig` companion | `default()` / `highlighter(color)` / `pressurePen(color)` / `eraser()` | 펜 설정 프리셋 팩토리 (§2.4) |
| `PenConfig.eraserPressureEnabled` | `val eraserPressureEnabled: Boolean`(기본 `false`) | 지우개 반경에 필압을 반영하는지 — 입력 어댑터가 읽어 `EraserSize.radiusEmu` 에 필압을 넘길지 정하고, DRAW 탭 스위치가 바꾼다. `withPenType` · `withColor` · `withWidth` 가 `copy` 라 도구를 바꿔도 유지된다 (§2.4 · §2.10) |
| `BrushProfile` | `data class BrushProfile(minWidthFactor, maxWidthFactor, widthMultiplier, alpha, usePressure)` | PenType별 결정론적 렌더링 파라미터 값 타입 (§2.5) |
| `EraserSize` (object) | `radiusPt(size)` / `diameterPt(size)` / `radiusEmu(size, pressure?)` | 지우개 크기 값 → 반경 · 지름 · 필압 반경 산식 SSoT — 입력 어댑터(지우기 히트 · 시각 커서에 같은 값)와 DRAW 탭 크기 라벨이 소비 (§2.10) |
| `StrokeInkExtent` (object) | `halfWidthEmu(penType, baseWidth, pressure)` / `maxHalfWidthEmu(penType, baseWidth)` | 획 잉크 반폭(EMU) — `DeterministicBrush` 굵기 산식 위임, 지우개 · 올가미 히트 판정과 획 잉크 경계(`PageElement.inkBoundsEmu` — 상한)가 소비 (§4.5) |
| `StrokeCurveGeometry` (object) | `TENSION` / `CAP_CONTROL_RATIO` / `MIN_SEGMENT_DISTANCE_PX` / `HALF_WIDTH_DISTANCE_RATIO` | 획 렌더 곡선 매개변수(Catmull-Rom 장력 · 필압 펜 끝 캡 비율 · 점 걸러내기 거리) SSoT — 렌더(`StrokePathGenerator`)와 획 잉크 경계(`PageElement.inkBoundsEmu`)가 소비 (§5.3) |
| `HandwritingViewModel.strokeReleases` · `eraserReleases` | `StateFlow<Long>` | 획 놓음 · 지우개 커서 소멸 횟수 — Editor 화면이 증가를 관찰해 IME 세션을 끈다([Editor Spec](../editor/docunote-editor-spec.md) §18.8). 거둠은 세지 않는다 (§4.3) |
| `HandwritingViewModel.withdrawLiveStroke` · `withdrawEraserCursor` | `fun withdrawLiveStroke()` / `fun withdrawEraserCursor()` | 판정이 그리기가 아니라고 정한 진행 획 · 지우개 커서를 문서에 남기지 않고 비운다 — 놓음 · 소멸 횟수를 늘리지 않는다. 입력 어댑터의 손가락 펜 판정(tap · long-press)만 부른다 ([Gesture Spec](../gesture/docunote-gesture-spec.md) §17, §4.3) |
| `HandwritingViewModel.eraseStrokeElementsAt` · `endErasing` | `fun eraseStrokeElementsAt(pageId, eraserCenterX, eraserCenterY, eraserRadius)` / `fun endErasing()` | 지우기 한 프레임 · 지우개 문지르기 끝. 지우기는 호출 스레드에서 바로 실행되어 돌아오기 전에 끝나고, 닿은 획이 있을 때만 첫 dispatch 직전 지우개 group 을 연다(이미 열려 있으면 그대로). 끝은 입력 어댑터가 지우개 경로의 모든 끝에서 한 번 부르며, 이 문지르기에서 지운 획 전체를 되돌리기 1 단위로 확정한다(지운 획이 없으면 무동작 — [Editor Spec](../editor/docunote-editor-spec.md) §10.7, §4.5) |

코드 대응: `app/src/main/java/com/starpiece/docunote/application/viewmodel/HandwritingViewModel.kt:strokeReleases` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/HandwritingViewModel.kt:eraserReleases` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/HandwritingViewModel.kt:withdrawLiveStroke` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/HandwritingViewModel.kt:withdrawEraserCursor` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/HandwritingViewModel.kt:eraseStrokeElementsAt` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/HandwritingViewModel.kt:endErasing` · `app/src/main/java/com/starpiece/docunote/domain/document/model/StrokeElement.kt:StrokeElement` · `app/src/main/java/com/starpiece/docunote/domain/handwriting/model/PenType.kt:PenType` · `app/src/main/java/com/starpiece/docunote/domain/handwriting/model/PenConfig.kt:PenConfig` · `app/src/main/java/com/starpiece/docunote/domain/handwriting/model/BrushProfile.kt:BrushProfile` · `app/src/main/java/com/starpiece/docunote/domain/handwriting/model/EraserSize.kt:EraserSize` · `app/src/main/java/com/starpiece/docunote/domain/handwriting/brush/StrokeInkExtent.kt:StrokeInkExtent`

### 2.9 Outbound — 의존하는 타 모듈 API [계약]

§2 가 정의하는 타입이 자기 모듈 밖에서 가져오는 의존과, Application/Presentation 계층이 손글씨 입력·렌더링을 위해 호출하는 타 모듈 API 입니다 (§1.1 의 구 "책임 외 영역" 서술의 대체).

| 의존 대상 | 소유 모듈 | 관계 |
|---|---|---|
| `PageElement`(sealed interface) / `ElementId` | Domain Model (`domain/document/model`) | `StrokeElement` 가 구현하는 sealed 부모 계약 + 식별자 타입 (§2.1) |
| `StackingTier` | Domain Model (`domain/document/model`) | `StrokeElement.create` 가 배정하는 손글씨 겹침 층 값의 단일 권위 (§2.1) |
| `StrokeBodyKey` · `BodyKeys.newStroke` · `StrokeBody` · `StrokeLod` · `LodFactory` · `StrokePoints` / `StrokePointSource` · `BodyLookup` / `BodyPinning` | Domain Model (`domain/document/body` — [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §12) | 획 원본 키 · 원본 · LOD · 그릴 점 열 · 원본 조회 / 고정 — 획 확정(고정) · 렌더 · 지우개(조회)가 소비 (§2.1 · §4.3 · §4.5 · §5) |
| `RectEMU` | Layout (`domain/layout/model`) | `StrokeElement.bounds` 타입 — `EPSILON` padding 상수 소비 (§2.1) |
| `CoordinateSystem.emuToPixel` / `pointToPixel` | Layout (`domain/layout`) | EMU → pixel / pt → pixel 변환 SSoT — `StrokePathGenerator`·`BrushPathBuilder` 가 소비 (§5.3·§5.4) |
| `CoordinateSystem.pointToEMU` | Layout (`domain/layout`) | pt → EMU 변환 SSoT — `EraserSize`(지우개 반경)·`StrokeInkExtent`(잉크 반폭)가 소비 (§2.10·§4.5) |
| 위치 합성 `pageLocalToContentPx` | Layout (`presentation/layout`) | ERASER 커서 중심을 owner 페이지 원점 위 content px 로 (§5.5) |
| `InputCoordinateResolver.pageOriginContentPx` | Rendering (`presentation/rendering`) | owner page 의 페이지 원점(content px 2 차원 값 — 주축은 앞 page 주축 길이와 그 사이 페이지 간격의 누적, 교차축은 문서 최대 교차축 길이 중심축 정렬. 상하 배열이면 세로 누적 · 가로 최대 폭 중심축 정렬) 해석 — 계약 정본은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §18.1 (§5.5) |
| `EditorViewModel.dispatch` + `EditorCommand.AddOverlay` / `RemoveOverlay` | Editor (`application/viewmodel`, `domain/editor`) | live stroke commit / 지우개 삭제의 유일 dispatch 진입점 (§4.2·§4.3·§4.5) |
| `EditorViewModel.beginEraseGroup` · `commitEraseGroup` | Editor (`application/viewmodel` — [Editor Spec](../editor/docunote-editor-spec.md) §10.7) | 지우개 문지르기 group 의 열기(첫 실제 지움 직전) · 확정(`endErasing`) (§4.5) |
| 로깅 포트 `Logger` — 손글씨 ViewModel 이 생성자로 받는다(기본값 무동작 구현, DI 결선이 실 구현을 넘긴다) | [Foundation Spec](../foundation/docunote-foundation-spec.md) §5.3 · §3 FND-INV7 | `app/src/main/java/com/starpiece/docunote/domain/common/logging/Logger.kt:Logger` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/HandwritingViewModel.kt:HandwritingViewModel` |

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/document/model/PageElement.kt:PageElement` · `app/src/main/java/com/starpiece/docunote/domain/document/model/Identifiers.kt:ElementId` · `app/src/main/java/com/starpiece/docunote/domain/document/model/StackingTier.kt:StackingTier` · `app/src/main/java/com/starpiece/docunote/domain/layout/model/RectEMU.kt:RectEMU` · `app/src/main/java/com/starpiece/docunote/domain/layout/CoordinateSystem.kt:CoordinateSystem` · `app/src/main/java/com/starpiece/docunote/presentation/layout/PageLocalContentConversions.kt:pageLocalToContentPx` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:pageOriginContentPx` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/HandwritingViewModel.kt:HandwritingViewModel`

### 2.10 EraserSize — 지우개 크기 산식 [계약]

지우개 크기 값(pt — 지우개를 고른 동안의 `PenConfig.baseWidth`)에서 반경 · 지름 · 필압 반경을 내는 산식의 단일 소유자다. 지우기 히트 반경과 시각 커서 반경(입력 어댑터가 프레임마다 한 번 계산해 둘에 같은 값을 넘긴다), DRAW 탭 크기 라벨(원의 지름)이 모두 이 객체를 부른다 — 소비처마다 산식을 다시 쓰면 커서 원 · 지워지는 범위 · 라벨 숫자가 어긋날 수 있다.

| 항목 | 값 |
|---|---|
| 반경(pt) | 크기 값 × `RADIUS_PER_SIZE`(2) — 기본 15 → 30pt |
| 지름(pt) | 반경 × 2 — 기본 60pt, DRAW 탭 눈금 1~20 → 4~80pt(4pt 간격) |
| 필압 반경 | 반경 × (`MIN_PRESSURE_FACTOR`(0.2) + 0.8 × 필압) — 필압은 0..1 로 잘라 쓴다, 필압 미반영(`null`)이면 계수 1 |
| EMU 환산 | `CoordinateSystem.pointToEMU` |

필압 계수 하한 0.2 는 압력 펜 굵기 프로필(§2.5)과 같은 수지만 지우개 고유 상수다 — 펜 프로필을 바꿔도 지우개는 따라 바뀌지 않는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/handwriting/model/EraserSize.kt:EraserSize`

---

## 3. DeterministicBrush Algorithm [목표 설계]

### 3.1 설계 목표 [목표 설계]

- 동일 입력 (baseWidth, pressure, PenType)에 대해 항상 동일한 선 굵기 출력
- IEEE 754 기본 산술 (+, -, \*) 만 사용하여 크로스 플랫폼 결정론성 보장
- Float 정밀도로 충분 (Double 불필요)

### 3.2 DeterministicBrush object [계약]

**패키지**: `app/src/main/java/com/starpiece/docunote/domain/handwriting/brush/`

`DeterministicBrush`는 Kotlin `object` (싱글톤)로, PenType별 BrushProfile 캐시를 유지하고 결정론적 선 굵기를 계산합니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/handwriting/brush/DeterministicBrush.kt:DeterministicBrush`

### 3.3 핵심 수식 [목표 설계]

```
effectiveWidth(baseWidth, pressure, profile) =
    baseWidth * widthFactor(pressure, profile) * profile.widthMultiplier

widthFactor(pressure, profile) =
    if (profile.usePressure)
        profile.minWidthFactor + (profile.maxWidthFactor - profile.minWidthFactor) * pressure
    else
        1.0
```

### 3.4 API [목표 설계]

| 메서드 | 설명 | 입력 | 출력 |
|--------|------|------|------|
| `getProfile(penType)` | PenType에 대응하는 BrushProfile 조회 (캐시) | PenType | BrushProfile |
| `calculateWidth(profile, baseWidth, pressure)` | 결정론적 선 굵기 계산 | BrushProfile, Float, Float | Float (pt) |
| `calculateStrokeWidth(profile, baseWidth, averagePressure)` | 스트로크 대표 선 굵기 (균일 굵기 렌더링용) | BrushProfile, Float, Float | Float (pt) |
| `calculateMaxWidth(profile, baseWidth)` | 바운딩 박스용 최대 선 굵기 (pressure=1.0) | BrushProfile, Float | Float (pt) |

**입력 검증**:
- `baseWidth >= 0f` (IllegalArgumentException)
- `pressure in 0.0f..1.0f` (IllegalArgumentException)

### 3.5 PenType별 동작 예시 [목표 설계]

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

## 4. HandwritingViewModel [목표 설계]

### 4.1 책임 [목표 설계]

**패키지**: `app/src/main/java/com/starpiece/docunote/application/viewmodel/`

| 책임 | 설명 |
|------|------|
| 실시간 stroke point 누적 | `liveStroke: StateFlow<LiveStrokeState?>` (owner page + point list 원자 결합) |
| StrokeElement 산출 | `StrokeElement.create()` factory 위임 |
| Document commit | `EditorCommand.AddOverlay` dispatch (EditorViewModel 위임) |
| 지우개 처리 | 지우개 원이 획의 보이는 잉크에 닿으면 그 StrokeElement 삭제 (§4.5) |
| ERASER 시각 커서 상태 | `eraserCursor: StateFlow<EraserCursorState?>` (owner page + 중심 + **지우개 반경** 원자 결합 — 지우기 호출이 받는 바로 그 값) — `liveStroke` 와 수명 독립 |

### 4.2 의존성 [목표 설계]

```kotlin
class HandwritingViewModel(
    private val editorViewModel: EditorViewModel
) : ViewModel()
```

- `EditorViewModel`만 의존 (단일 dispatch 진입점)
- LayoutEngine, DocumentRepository 등에 직접 의존하지 않음

### 4.3 Live Stroke 생명주기 [목표 설계]

**LiveStrokeState**: `ownerPageId`(그리기 시작 시점 first-hit band — 1회 각인) 와 `points`(page-local EMU 좌표 누적 리스트) 를 원자 결합한 상태. `points` 는 전부 `ownerPageId` 기준 연속 사상이며 페이지 사각형 밖(음수 포함) 좌표를 허용한다 — 첫 점은 페이지 사각형 안이고(시작 게이트), 표시는 owner page 사각형으로 잘린다(committed·프리뷰 동일). 호출자(입력 어댑터)는 첫 hit band 를 벗어난 프레임도 owner 기준으로 무clamp 사상해 그대로 넘기므로 획은 page 경계를 가로질러 이어지고, 재진입 점이 경계점에 곧장 붙는 납작한 구간은 생기지 않는다. 문서 밖(문서 주축 범위 밖 — 상하 배열은 문서 위 · 아래, 좌우 배열은 문서 왼쪽 · 오른쪽) 프레임도 owner 기준으로 사상해 점을 누적한다(보이지 않는 구간 — 밖으로 나갔다 들어온 획 모양이 남는다). 건너뛰는 프레임은 owner page 가 문서에서 조회되지 않는 방어 경로뿐이며 그때도 live 상태와 마지막 점은 보존되므로 이탈은 취소가 아니다.

시작 정의역: 페이지 사각형 안 down 만 — 밖 down(문서 주축 범위 밖 · 교차축 회색 · 이웃 페이지 사이 간격)은 [Editor Spec](../editor/docunote-editor-spec.md) §24.5 여백 tap ① 처분이며 live stroke 는 시작되지 않는다. 같은 시작 게이트를 쓰는 올가미 경로의 손가락은 그 처분을 시작 창 동안 미룬다 — 손글씨 · 지우개 경로의 처분(IME 끄기)은 곧바로다([Gesture Spec](../gesture/docunote-gesture-spec.md) §9.2, [ADR-0305](../../Decisions/ADR-0305-올가미경로의시작창은시간만으로닫고손가락의페이지밖시작은시작창동안처분을미룬다.md)).

거둠 정의역: 손가락 펜 켬의 손가락 판정이 tap · long-press 로 나면 입력 어댑터가 `withdrawLiveStroke` 로 진행 획을 거둔다(놓음이 아니다 — 아래 "놓음과 거둠", 판정 정본 [Gesture Spec](../gesture/docunote-gesture-spec.md) §17). 판정이 점이면 손 뗌 위치를 마지막 점으로 더한 뒤 확정한다.

취소 정의역: 두 번째 손가락(손가락으로 그리는 중 시작 창 안에 닿은 두 번째 손가락 — 제스처 엔진의 승격이 낸 획 취소, 시작 창의 정의와 승격은 [Gesture Spec](../gesture/docunote-gesture-spec.md) §9.2. 창이 닫힌 뒤 닿은 손가락과 스타일러스 · 지우개 입력으로 그리는 동안 닿은 손가락은 획을 취소하지 않는다) · 시스템 터치 취소(§4.3) · 입력 코루틴 취소(그리던 중 입력 어댑터의 포인터 입력이 다시 시작됨 — 어댑터가 `finally` 에서 `cancelLiveStroke` 를 부른다)는 모두 `cancelLiveStroke` 로 진행 획을 버린다.

지우개 진입: ERASER drag 는 현재 펜 설정이 ERASER 일 때와, **지우개 입력**(스타일러스 지우개 끝, 또는 접촉 시작에 측면 버튼을 누른 스타일러스)으로 시작할 때 일어난다. 지우개 입력은 현재 펜 설정 · 입력 모드와 무관하게 **지우개 끝 설정** — 지금 지우개를 고르면 적용될 설정(크기는 펜 종류별 두께 기억의 지우개 크기, 필압 반영은 `eraserPressureEnabled`) — 으로 지운다([ADR-0209](../../Decisions/ADR-0209-스타일러스지우개끝의입력모드우선과지우개도구설정.md) · 라우팅 정본 [Gesture Spec](../gesture/docunote-gesture-spec.md) §11.1).

```kotlin
data class LiveStrokeState(
    val ownerPageId: PageId,
    val points: List<StrokePoint>
)
```

```
startLiveStroke(ownerPageId, point) → _liveStroke = LiveStrokeState(ownerPageId, [point])
continueLiveStroke(point)           → _liveStroke = _liveStroke?.copy(points = points + point) (start 없으면 no-op — points 는 LiveStrokePoints, 아래)
endLiveStroke(...)                  → StrokeElement.create(points 의 정확한 크기 복사본) → 원본을 editorViewModel.bodyPinning 에 고정 → AddOverlay dispatch + reset(_liveStroke = null) + strokeReleases += 1
                                      (점이 2 미만이면 dispatch 없이 reset + strokeReleases += 1)
cancelLiveStroke()                  → 진행 획이 있었으면 strokeReleases += 1, _liveStroke = null
withdrawLiveStroke()                → _liveStroke = null (strokeReleases 불변 — 거둠)
```

**놓음과 거둠** — 놓음(확정 · 취소)은 사용자가 그리기를 끝냈다는 사건이라 `strokeReleases` 를 1 늘리고, Editor 화면은 그 증가를 IME 세션 비활성 계기로 쓴다([Editor Spec](../editor/docunote-editor-spec.md) §18.8). 거둠은 입력 어댑터의 손가락 펜 판정이 "그리기가 아니라 tap · long-press 였다" 고 정해 이미 그리던 점을 지우는 것이다 — 문서에 아무것도 남기지 않고 횟수도 늘리지 않는다([Gesture Spec](../gesture/docunote-gesture-spec.md) §17). 횟수는 진행 중 상태가 있었을 때만 는다 — 이미 비어 있는 상태의 취소는 놓음이 아니다.

`continueLiveStroke` 는 `_liveStroke` 가 `null`(진행 중 stroke 없음)이면 no-op 이다 — `startLiveStroke` 없는 point 축적이 구조적으로 불가능하다.

**점 누적** — `points` 의 값은 덧붙이기 전용 목록 `LiveStrokePoints` 다. 점을 더할 때 목록 전체를 복사하지 않고 공유 저장소 배열의 다음 칸에 쓰며, 각 상태는 "앞 n 개" 를 보는 읽기 전용 목록을 싣는다 — 이미 내보낸 목록은 바뀌지 않고, 점 하나를 더하는 비용은 분할 상환 상수다(프레임마다 목록 전체를 복사하면 점 n 개짜리 획에 누적 n(n+1)/2 번 복사). 같음은 `List` 계약 그대로라 점이 늘면 크기가 달라 `StateFlow` 가 새 상태를 내보낸다. 확정 때는 정확한 크기의 새 목록으로 복사해 문서에 넣는다 — 진행 중 목록의 저장소(여분 용량)를 문서가 쥐지 않게 한다.

**endLiveStroke 시그니처**:

```kotlin
fun endLiveStroke(
    penType: PenType,
    color: Int,
    baseWidth: Float
): StrokeElement?
```

- dispatch target 은 `LiveStrokeState.ownerPageId`(그리기 시작 시점 각인값) 하나만 소비한다 — 호출자가 별도 `targetPageId` 를 전달하지 않으므로 각인된 상태와 어긋나는 제3의 owner 표면이 타입 수준에서 성립하지 않는다.
- 최소 유효 point 개수: **2** (`MIN_VALID_POINT_COUNT`)
- 2 미만이면 null 반환 + dispatch 안 함 (탭/매우 짧은 stroke 폐기)
- 산출된 StrokeElement는 `EditorCommand.AddOverlay(EditorCommand.AddOverlay.Target.Page(ownerPageId), element)`로 dispatch (호출자가 산출 책임을 지는 공급형, editor Spec §5.2)

**EraserCursorState (병행 상태)**: ERASER drag 진행 중 시각 커서. `liveStroke` 와 **수명이 독립**이다 — ERASER path 는 `liveStroke` 를 갱신하지 않는 별도 조작이므로 두 상태가 병행하며, 프리뷰 레이어는 각 항을 독립 구독·독립 skip 한다.

```kotlin
data class EraserCursorState(
    val ownerPageId: PageId,
    val center: PointEMU,   // owner page-local 절대 EMU
    val radiusEmu: Long     // eraseStrokeElementsAt 에 전달되는 바로 그 값 — 지우개 원 자체의 반경
)
```

```
updateEraserCursor(ownerPageId, center, radiusEmu) → _eraserCursor = EraserCursorState(...)
clearEraserCursor()                                → 커서가 있었으면 eraserReleases += 1, _eraserCursor = null
withdrawEraserCursor()                             → _eraserCursor = null (eraserReleases 불변 — 거둠)
```

- `radiusEmu` 는 `eraseStrokeElementsAt` 에 넘어가는 값을 **그대로** 운반한다 — 시각 원과 실제 지워지는 범위가 산식 공유가 아니라 **동일 값 소비**로 일치한다 (SSoT — 산식 이중화 0). 값의 산출원은 `EraserSize.radiusEmu`(§2.10)이며 입력 어댑터가 프레임마다 한 번 계산해 지우기와 커서에 함께 넘긴다 — 필압 반영이 꺼져 있으면 제스처 내내 같은 값이고, 켜져 있으면 그 프레임의 필압으로 정해진다. 획마다의 잉크 반폭 여유는 지우기 판정 안에서 더해지며(§4.5) 이 값에 들어가지 않는다 — 커서는 지우개 원 자체를 그린다.
- `ownerPageId` 는 ERASER drag 를 시작한 first-hit band 로 고정된다(시작은 손글씨와 같은 게이트 — 페이지 사각형 안 down 만). band 는 입력 역변환의 소속 띠라 이웃 페이지 사이 간격의 앞 절반은 앞 page, 뒤 절반은 뒤 page 의 band 이고, band 안이지만 간격 위인 프레임은 그 page 변으로 접힌 점에서 지운다(교차축 회색과 같은 성질 — [Renderer Spec](../renderer/docunote-renderer-spec.md) §11.9.2). drag 가 그 band 를 벗어난 프레임에서는 지우기와 커서 갱신을 모두 건너뛰고 `clearEraserCursor()` 로 **숨긴다** — 다른 page 의 page-local 좌표를 이 owner 의 페이지 원점 위에 얹으면 owner page-local 절대 EMU 계약이 깨져 커서가 이전 page 상단으로 튀기 때문이며, 정지한 잔상보다 즉시 숨김이 정직하다. 지우기 대상 page 는 첫 hit band 로 고정되며 그 band 안의 프레임에만 적용된다 — 실제 지우기는 시각 커서가 갱신된 프레임의 같은 값으로만 일어나고(손가락 지우개는 손가락 펜 판정이 잉크 · 점으로 날 때까지 지우기를 미뤘다가 입력 순서대로 재생하므로 그동안은 커서가 지우기보다 먼저이고, 미룬 지우기를 버리는 경우 — tap · long-press 판정 · 두 번째 손가락 · 취소 — 에는 커서가 지나간 자리도 지우지 않는다 — [Gesture Spec](../gesture/docunote-gesture-spec.md) §9.2 · §17), 다른 page 의 stroke 를 지우려면 펜을 떼고 그 page 에서 다시 시작한다.
- clear 는 drag 종료(up) / 두 번째 손가락(입력 어댑터가 진행 상태를 제스처 엔진에 넘기고 엔진이 낸 획 취소를 실행할 때 — [Gesture Spec](../gesture/docunote-gesture-spec.md) §9.2) / band 이탈 프레임에서 일어나며, 시스템 터치 취소로 끝난 경로([Gesture Spec](../gesture/docunote-gesture-spec.md) §4.3 — 진행 중 지우기만 끝내고 이미 지운 stroke 는 남는다. 손가락 지우개가 판정 대기 동안 미뤄 둔 지우기는 버린다)와 gesture coroutine 이 중도 취소되는 경로에서는 호출자가 `finally` 로 clear 를 보장한다 (커서 잔상 차단). 손가락 펜 판정이 tap · long-press 로 나면 clear 가 아니라 `withdrawEraserCursor` 로 거둔다(소멸 아님). 커서를 정리하는 그 `finally` 가 이어서 `endErasing()` 을 불러, 어느 끝이든 이 문지르기에서 지운 획을 되돌리기 1 단위로 확정한다(§4.5 · [Editor Spec](../editor/docunote-editor-spec.md) §10.7).

### 4.4 문서 전체 획 집계 (폐지) [위임]

문서 전체 획 집계 흐름은 폐지됐다 — 구독자가 없었고, 획은 렌더 파이프라인이 문서 값의 페이지 overlay 에서 직접 읽는다(§5).

### 4.5 지우개 알고리즘 [목표 설계]

**`eraseStrokeElementsAt(pageId, eraserCenterX, eraserCenterY, eraserRadius)`**

지우개 원이 획의 **보이는 잉크**에 닿으면 그 획을 지운다 — 기준은 중심선이 아니라 잉크 가장자리다. `eraserRadius` 는 지우개 원 자체의 반경(§4.3 `EraserCursorState.radiusEmu` 와 같은 값)이고, 잉크 반폭 여유는 이 함수가 획마다 더한다. 잉크 반폭은 렌더와 같은 굵기 산식에서 온다(`StrokeInkExtent` — `DeterministicBrush.calculateWidth(profile, baseWidth, pressure) / 2`, 필압은 0..1 로 잘라 쓴다).

2-단계 교차 감지:

1. **Bounding Box 빠른 필터링**: StrokeElement 의 `bounds` 는 점 좌표 범위라 잉크 두께가 없으므로, 지우개 영역(정사각형 AABB)을 `eraserRadius + 그 획의 잉크 반폭 상한`(`StrokeInkExtent.maxHalfWidthEmu` — 필압 1.0 기준)만큼 잡아 bounds 와 교차하는지 확인
2. **선분-원 정밀 검사**: 각 stroke 의 점 열(원본이 편집 화면 본문 저장소에 있으면 원본, 없으면 그 획의 LOD — [ADR-0216](../../Decisions/ADR-0216-획LOD의element별벡터형태.md) · [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §12.3 — 점 열은 page-local 절대 EMU) 의 연속 점 쌍을 선분으로 간주하고, 판정 반경 = `eraserRadius + 그 선분 양끝 점의 잉크 반폭 중 큰 값` 인 원과의 교차를 이차방정식으로 판별 — 굵기가 점마다 다른 압력 펜 획에서 선분 안쪽 반폭은 양끝 사이 값이므로 큰 쪽을 쓰면 잉크보다 넓게 잡는 쪽이다

선분은 점 사이 직선이고 렌더는 Catmull-Rom 곡선이며, 획 끝 캡은 반폭보다 조금 더 나간다 — 판정은 이 근사 안에서 보이는 잉크를 따른다.

교차하는 각 StrokeElement 에 대해 `EditorCommand.RemoveOverlay` 를 dispatch 한다 — 지운 획은 화면에서 바로 사라진다. 되돌리기 기록은 지우개 문지르기 하나가 한 단위다: 닿은 획이 있을 때만 첫 dispatch 직전 `EditorViewModel.beginEraseGroup()` 으로 지우개 group 을 열고(이미 열려 있으면 그대로), 문지르기 끝에 입력 어댑터가 `endErasing()` 으로 확정한다([Editor Spec](../editor/docunote-editor-spec.md) §10.7). 본문은 코루틴 없이 호출 스레드에서 바로 실행된다 — 열기 · 지우기 · 끝 확정이 호출 순서대로 일어난다.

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

## 5. Rendering [목표 설계]

### 5.1 StrokeRenderer Interface [목표 설계]

**패키지**: `app/src/main/java/com/starpiece/docunote/presentation/rendering/`

```kotlin
interface StrokeRenderer {
    fun render(canvas: Canvas, element: StrokeElement, mediaContext: RenderMediaContext)
}
```

- Page-local 좌표계 안에서 단일 StrokeElement를 렌더링하는 sub-renderer interface
- 호출자(DefaultPageRenderer)가 canvas를 page-local 좌표계로 정렬한 상태에서 호출
- 매체(Editor/Thumbnail/PDF) 시각 동등성 보장: `RenderMediaContext`의 target/dpi/colorSpaceHint 차이는 구현체가 흡수
- 점은 `RenderMediaContext.bodies`(원본 조회)에서 element 의 원본 키로 찾는다 — 없으면 화면만 LOD, PDF · 썸네일은 실패([Renderer Spec](../renderer/docunote-renderer-spec.md) §26)

### 5.2 HandwritingRenderer [목표 설계]

**패키지**: `app/src/main/java/com/starpiece/docunote/presentation/handwriting/rendering/`

`StrokeRenderer` interface의 표준 구현체.

```kotlin
class HandwritingRenderer : StrokeRenderer
```

**렌더링 파이프라인** (render 메서드):

1. `strokePointsToDraw(element, mediaContext.bodies, mediaContext.target.allowsLod)` — 그릴 점 열(원본 · LOD). 점 0 개면 그리지 않는다
2. `BrushPathBuilder.buildPath(points, element.penType, element.baseWidth, strokePathGenerator, reusablePath)` — 생성기는 `mediaContext.dpi` 의 것 — PenType 분기 Path 산출
3. StrokeElement → `PenConfig` 변환
4. `BrushPathBuilder.configureLivePaint(paint, penConfig, mediaContext.dpi)` — Paint 설정
5. `canvas.drawPath(path, paint)`

**성능 최적화**:

| 기법 | 설명 |
|------|------|
| Paint 풀 | PenType별 reusable Paint 인스턴스 (GC 압력 0) |
| Path 재사용 | `reusablePath` in-place reset (매 frame Path 인스턴스 생성 0) |
| StrokePathGenerator 인스턴스 공유 | 마지막 매체 문맥 dpi 의 생성기를 보유하고 dpi 가 바뀔 때만 다시 만든다(프레임마다 할당 없음) |

### 5.3 StrokePathGenerator [목표 설계]

**패키지**: `app/src/main/java/com/starpiece/docunote/presentation/rendering/`

StrokePoint 리스트를 Android Path로 변환합니다. 두 가지 Path 생성 경로를 제공합니다.

```kotlin
class StrokePathGenerator(private val dpi: Float)
```

입력은 그릴 점 열(`StrokePointSource` — 원본 · LOD · 진행 중 획 어느 것이든 page-local 절대 EMU 를 낸다) + `penType` + `baseWidth` 다 — element 를 받지 않는다. 점 열의 절대 EMU 는 원점과 상대 좌표를 `Long` 으로 한 번 더한 값이고, 생성기는 그 값에 `emuToPixel` 을 한 번 부른다([Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §12.2 I-SP2 — 화면 강조 글로우만 원점 0 의 점 열을 받는다).

#### 5.3.1 Center Path (`generateCenterPath`) [목표 설계]

PEN, HIGHLIGHTER 등 균일 굵기 PenType용. `Paint.Style.STROKE` + `strokeWidth`로 렌더링.

알고리즘:
1. EMU → Pixel 좌표 변환 (`CoordinateSystem.emuToPixel`)
2. 중복 포인트 필터링
3. 3+ 포인트: Catmull-Rom 스플라인으로 cubicTo 곡선 생성

#### 5.3.2 Outline Path (`generateOutlinePath`) [목표 설계]

PRESSURE_PEN용 가변 굵기 외곽선 Path. `Paint.Style.FILL`로 렌더링.

**알고리즘 개요** (6단계):

1. **전처리**: EMU → Pixel 변환 + 포인트별 halfWidth 계산
   - 위치: `CoordinateSystem.emuToPixel(Long, dpi)` (SSoT)
   - 굵기: `DeterministicBrush.calculateWidth(profile, baseWidth, pressure)` → `CoordinateSystem.pointToPixel(widthPt, dpi)` → `/2`

2. **중복 필터링**: 연속 근접 포인트 제거
   - 기준: 유클리드 거리 < 동적 최소 거리
   - 동적 최소 거리 = `max(MIN_SEGMENT_DISTANCE, maxHalfWidth * HALF_WIDTH_DISTANCE_RATIO)`
   - `MIN_SEGMENT_DISTANCE` = 0.5px, `HALF_WIDTH_DISTANCE_RATIO` = 0.5 — 값의 정본은 domain `StrokeCurveGeometry`(`MIN_SEGMENT_DISTANCE_PX` · `HALF_WIDTH_DISTANCE_RATIO`)이고, 획 잉크 경계 산출이 같은 값을 쓴다([ADR-0306](../../Decisions/ADR-0306-획잉크경계는LOD렌더곡선의제어점상한으로element만으로산출한다.md))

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

#### 5.3.3 Catmull-Rom → Cubic Bezier 변환 [목표 설계]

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

#### 5.3.4 Tangent-Continuous Cap [목표 설계]

외곽선 끝에서의 접선 방향을 따라가는 cubicTo 캡. G1 연속(접선 연속)을 보장합니다.

```
k = distance(from, to) * 0.75
CP1 = from + normalize(from - fromPrev) * k
CP2 = to - normalize(toNext - to) * k
cubicTo(CP1, CP2, to)
```

`k = 0.75`는 반원에 가까운 둥근 캡을 생성합니다. 장력 `tau`(§5.3.3)와 이 비율의 정본은 domain `StrokeCurveGeometry`(`TENSION` · `CAP_CONTROL_RATIO`)다 — 렌더와 획 잉크 경계 산출([Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §3.9 `inkBoundsEmu`)이 같은 값을 쓰므로, 걸러내기 · 곡선 · 캡 규칙을 바꾸면 경계 산식도 함께 고친다([ADR-0306](../../Decisions/ADR-0306-획잉크경계는LOD렌더곡선의제어점상한으로element만으로산출한다.md)).

**성능 목표**: 1000 포인트 < 5ms.

### 5.4 BrushPathBuilder [목표 설계]

**패키지**: `app/src/main/java/com/starpiece/docunote/presentation/handwriting/rendering/` — 영구 렌더러(`HandwritingRenderer`) 옆. 화면 레이어(InkPreviewLayer · 되돌림 강조)가 이 패키지를 import 하는 방향이며, 렌더 경로는 화면 레이어 패키지를 참조하지 않는다.

실시간 preview (InkPreviewLayer)와 영구 stroke (HandwritingRenderer)의 Path/Paint 산출 **단일 SSoT**. 되돌림 강조 · 올가미 묶음 선택 강조의 획 글로우([Renderer Spec](../renderer/docunote-renderer-spec.md) §23.4)도 `buildPath` 의 Path 를 그대로 재사용하며, 글로우 폭 · 끝단은 강조 쪽이 그 Path 를 기하 산출 때 면 경로로 펼치면서 정하고 색은 그릴 때 정합니다([ADR-0303](../../Decisions/ADR-0303-획강조글로우는기하산출때최대화면배율정밀도의면경로로펼쳐두고그리기는채우기만한다.md)).

```kotlin
internal object BrushPathBuilder
```

#### 5.4.1 buildLiveStrokeElement (폐지) [위임]

진행 중 획을 임시 `StrokeElement` 로 만드는 함수는 폐지됐다 — 진행 중 획은 element · 원본 키 · LOD 를 만들지 않고 절대 점 그대로의 점 열(`StrokePoints.ofAbsolute`)로 `buildPath` 에 넘긴다(§5.5).

#### 5.4.2 buildPath [목표 설계]

점 열 + `penType` + `baseWidth` → `Path` 산출 (PenType 분기):

| PenType | Path 생성기 | Paint Style |
|---------|------------|-------------|
| PEN | `StrokePathGenerator.generateCenterPath` | STROKE |
| HIGHLIGHTER | `StrokePathGenerator.generateCenterPath` | STROKE |
| PRESSURE_PEN | `StrokePathGenerator.generateOutlinePath` | FILL |
| ERASER | null (Path 산출 없음) | - |

#### 5.4.3 configureLivePaint [계약]

`Paint` in-place 설정 (GC 압력 최소화):

| PenType | Style | Cap/Join | Width | Alpha |
|---------|-------|----------|-------|-------|
| PEN | STROKE | ROUND/ROUND | `calculateWidth(pressure=0f)` → `pointToPixel` | 255 |
| PRESSURE_PEN | FILL | (불필요) | (path 안 인코딩) | 255 |
| HIGHLIGHTER | STROKE | ROUND/ROUND | `calculateWidth(pressure=0f)` → `pointToPixel` (3.0 배는 `calculateWidth` 안 `widthMultiplier` 에 이미 포함 — §2.5 표·§3.3) | 128 |
| ERASER | (false return) | - | - | - |

alpha 값 정의: §2.5 표.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/handwriting/rendering/BrushPathBuilder.kt:configureLivePaint`

### 5.5 InkPreviewLayer [목표 설계]

**패키지**: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/`

Compose `@Composable` 함수로, 사용자 펜 입력 중 실시간 stroke preview를 시각화합니다.

```kotlin
@Composable
fun InkPreviewLayer(
    handwritingViewModel: HandwritingViewModel,
    document: Document,
    inputCoordinateResolver: InputCoordinateResolver,
    dpi: Float,
    penConfig: PenConfig,
    modifier: Modifier = Modifier
)
```

**동작 흐름**:

1. `liveStroke` / `eraserCursor` StateFlow 독립 구독 (`collectAsStateWithLifecycle`) — 두 상태는 수명이 독립이다(ERASER 는 `liveStroke` 를 갱신하지 않는다).
2. 각 상태의 `ownerPageId` 를 `inputCoordinateResolver.pageOriginContentPx` 로 owner 페이지 원점(content px, 가로·세로 2 차원)에 해석해 미해결 시 그 프레임을 skip 한다 — 계약 정본은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §18.1(본 레이어는 그 소비자다). 폭이 다른 page 는 Editor 화면에서 문서 최대 폭 중심축에 가로 중앙 정렬되므로 원점의 가로 성분이 0 이 아닐 수 있고, 아래 두 시각화는 원점의 두 성분을 함께 적용한다.
3. PenType 분기 시각화:
   - **PEN / PRESSURE_PEN / HIGHLIGHTER**: `StrokePoints.ofAbsolute(liveStroke.points)` → `buildPath` → `configureLivePaint` → `drawIntoCanvas` → `save` → `translate(origin.x, origin.y)`(owner 페이지 원점 — `ownerPageOriginContentPx`) → `clipRect(owner page 사각형)` → `nativeCanvas.drawPath` → `restore`. clip rect 는 owner page 의 `PageSize.toRectEMU()` 를 `RectEMU.toMediaRectF(dpi)` 로 환산한 값이며 stroke 당 1회 산출한다 — owner page 를 문서에서 찾지 못하면 그 프레임을 skip 한다(기본 사각형 fallback 없음). `points` 가 페이지 사각형 밖으로 나가도(§4.3) 프리뷰는 committed stroke 와 같은 사각형으로 잘린다.
   - **ERASER 커서**: 위치 합성 함수 `pageLocalToContentPx(center, ownerPageOriginContentPx, dpi)` 로 중심을, `CoordinateSystem.emuToPixel(radiusEmu, dpi)` 로 지우개 반경(지우기 호출이 받는 바로 그 값)을 그대로 환산해 `drawCircle` (EraserCursorDefaults SSoT — 시각 원과 지우기 호출의 반경이 동일 값 소비로 일치, 획마다의 잉크 반폭 여유는 §4.5 판정 안)

**좌표 변환 경로**:

| 좌표 | 변환 경로 | SSoT |
|------|-----------|------|
| Page-local EMU → Page-local pixel | StrokePathGenerator 안 `CoordinateSystem.emuToPixel` | CoordinateSystem |
| Page-local pixel → Content space pixel | `nativeCanvas.translate(ownerPageOriginContentPx.x, ownerPageOriginContentPx.y)` | `InputCoordinateResolver.pageOriginContentPx` |
| owner page 사각형 clip rect (page-local EMU → pixel) | `PageSize.toRectEMU()` → `RectEMU.toMediaRectF(dpi)` (translate 뒤 `clipRect`) | committed clip 과 공유 — `DefaultPageRenderer` 의 page bounds clip 과 같은 산출점·같은 `dpi` |
| ERASER 커서 중심(EMU) → Content space pixel | `pageLocalToContentPx(center, ownerPageOriginContentPx, dpi)` — 원점 가산과 환산을 한 번에 | 위치 합성 함수 + `InputCoordinateResolver.pageOriginContentPx` |
| ERASER 커서 반경(EMU) → pixel | `CoordinateSystem.emuToPixel(radiusEmu, dpi)` | CoordinateSystem, 중심과 같은 레이어 `dpi` |

**GC 최적화**:

| 객체 | 전략 |
|------|------|
| Path | `remember { Path() }` + in-place reset |
| Paint | `remember { Paint() }` + in-place reset |
| StrokePathGenerator | `remember(dpi) { StrokePathGenerator(dpi) }` |
| clip rect | `remember(ownerId, document, dpi)` — stroke 당 1회 산출, point 갱신마다 재산출하지 않음 |

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/InkPreviewLayer.kt:drawInkPreviewContent` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/InkPreviewLayer.kt:resolveOwnerPageClipPx` · `app/src/main/java/com/starpiece/docunote/presentation/layout/AndroidGeometryConversions.kt:toMediaRectF`(clip rect 단일 산출점 — committed clip `app/src/main/java/com/starpiece/docunote/presentation/rendering/DefaultPageRenderer.kt:render` 과 공유)

### 5.6 EraserCursorDefaults [목표 설계]

ERASER cursor **스타일** 정책 SSoT.

| 상수 | 값 | 설명 |
|------|----|------|
| `COLOR` | `Color.Gray` | 커서 색상 |
| `ALPHA` | `0.5f` | 커서 투명도 |
| `OUTLINE_STROKE_WIDTH_PX` | `2f` | 커서 외곽선 굵기 |

커서의 **반경은 이 상수군이 소유하지 않는다** — 반경은 `EraserCursorState.radiusEmu`(= `eraseStrokeElementsAt` 에 넘어가는 지우개 반경, 산출원 `EraserSize`)를 `CoordinateSystem.emuToPixel` 로 환산한 값이다. 스타일과 크기의 소유를 분리해 두어야 "커서 원 = 실제 지워지는 범위" 정합이 스타일 상수 변경과 무관하게 유지된다.

### 5.7 영구-실시간 시각 동등성 보장 [목표 설계]

`BrushPathBuilder`가 Path 산출과 Paint 설정의 단일 SSoT 역할을 수행하여, 영구 stroke (HandwritingRenderer)와 실시간 preview (InkPreviewLayer)의 시각 동등성이 자동으로 보장됩니다.

| 측면 | 실시간 | 영구 | 동등성 |
|------|--------|------|--------|
| Path 산출 | BrushPathBuilder.buildPath(절대 점 열) | BrushPathBuilder.buildPath(원본 점 열 — 원점 + 상대) | 동등 (같은 절대 EMU) |
| Paint Style | BrushPathBuilder.configureLivePaint | BrushPathBuilder.configureLivePaint | 동등 |
| strokeCap/Join | ROUND/ROUND | ROUND/ROUND | 동등 |
| strokeWidth | calculateWidth(pressure=0f) → pointToPixel | 동일 | 동등 |
| color | element.color | element.color | 동등 |
| alpha | profile.alpha | profile.alpha | 동등 |
| 표시 범위 | owner page 사각형 clip(`toMediaRectF`) | 동일 | 동등 |

---

## 6. Coordinate System [목표 설계]

### 6.1 좌표 단위 [목표 설계]

| 단위 | 용도 | 영역 |
|------|------|------|
| Page-local EMU (Long) | 진행 중 획 / 직렬화(wire) / 그릴 점 열 | `LiveStrokeState.points` 의 StrokePoint, wire 의 점, `StrokePointSource.xEmu` · `yEmu` |
| element-local 상대 EMU (Long) | 획 원본 · LOD 저장 — 원점(`bounds` 좌상단) 기준 | `StrokeBody.points` 의 StrokePoint, `StrokeLod` 좌표(`Int`) |
| Points (Float) | 펜 굵기 | PenConfig.baseWidth, DeterministicBrush 출력 |
| Pixel (Float) | 화면 렌더링 | StrokePathGenerator 내부 |

### 6.2 변환 경로 [목표 설계]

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

### 6.3 상수 (CoordinateSystem SSoT) [목표 설계]

| 상수 | 값 | 설명 |
|------|----|------|
| `EMU_PER_INCH` | 914,400 | ISO/IEC 29500 |
| `EMU_PER_PT` | 12,700 | 타이포그래피 |
| `POINTS_PER_INCH` | 72f | Adobe/DTP 표준 |
| `DEFAULT_DPI` | 160f | Android mdpi 기준 |

### 6.4 좌표 변환 주체별 경로 [목표 설계]

| 변환 path | 주체 | 비고 |
|-----------|------|------|
| 원본 · LOD 상대 EMU → page-local 절대 EMU | `StrokePoints`(점 열) | 원점 + 상대를 `Long` 한 번 더하기 (I-SP2) |
| 점 열 절대 EMU → Path pixel (PEN/HIGHLIGHTER/PRESSURE_PEN) | StrokePathGenerator | CoordinateSystem.emuToPixel SSoT 활용 |
| 커서 중심 EMU → Content pixel (ERASER cursor) | 위치 합성 함수 `pageLocalToContentPx` (owner 페이지 원점 `pageOriginContentPx` · 레이어 `dpi`) | 내부적으로 CoordinateSystem.emuToPixel 호출 |
| 커서 반경 EMU → pixel (ERASER cursor) | CoordinateSystem.emuToPixel with 레이어 `dpi` | 중심과 **같은 dpi** 를 소비해야 커서 원 = 실제 지워지는 범위가 성립 |
| baseWidth Points → pixel (선 굵기) | BrushPathBuilder.configureLivePaint | CoordinateSystem.pointToPixel SSoT 활용 |
| 사용자 입력 화면 px → Page-local EMU | 입력 어댑터 EditorInputLayer (호출자) — [Renderer Spec](../renderer/docunote-renderer-spec.md) §11.9.2 의 역변환에 위임: 첫 점과 지우개 점은 `screenPixelToPageLocalEMU`(그 점의 hit page 기준), 펜 스트로크의 이후 점은 `screenPixelToOwnerPageLocalEMU`(첫 점 page 기준, clamp 없음 — §4.3) | 역변환 안에서 `TransformState.screenToContent` 뒤 `CoordinateSystem.pixelToEMU` 를 합성한다 — 손글씨 · 지우개 경로에서 어댑터는 `pixelToEMU` 를 직접 부르지 않는다. 어댑터의 입력 판정은 [Gesture Spec](../gesture/docunote-gesture-spec.md) §11.1 · §9.1, 배치는 [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §14 |

---

## 7. DI Configuration [목표 설계]

### 7.1 ViewModelModule 등록 [목표 설계]

**HandwritingRenderer**: DI 정의가 없다. 렌더 스택 조립 함수(`RenderStackAssembler` — [Renderer Spec](../renderer/docunote-renderer-spec.md) §11.10)가 스택마다 `HandwritingRenderer()` 를 만들어 페이지 렌더러의 `strokeRenderer` 로 넘긴다 — 편집 화면 · PDF · 썸네일 공통. dpi 는 생성 인자가 아니라 렌더 시점의 매체 문맥에서 읽는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/rendering/assembly/RenderStackAssembler.kt:assemble`

**HandwritingViewModel viewModel 등록**:

```kotlin
viewModel { (editorViewModel: EditorViewModel) ->
    HandwritingViewModel(
        editorViewModel = editorViewModel,
        logger = get(),
    )
}
```

EditorScreen에서 `koinViewModel<HandwritingViewModel>(parameters = { parametersOf(editorViewModel) })`로 산출됩니다.

### 7.2 렌더 스택 조립 안의 결선 [목표 설계]

```kotlin
// RenderStackAssembler.assemble 안에서 (재-layout 뒤):
val handwritingRenderer = HandwritingRenderer()

val pageRenderer = DefaultPageRenderer(
    layoutEngine = layoutEngine,
    textRenderer = textRenderer,
    strokeRenderer = handwritingRenderer,
    shapeRenderer = shapeRenderer,
    imageRenderer = imageRenderer,
    backgroundRenderer = backgroundRenderer,
)
```

편집 스코프의 공유 의존 묶음(`EditorDependencies`)은 손글씨 렌더러를 담지 않는다 — 손글씨는 파이프라인 안에서만 그려지고, 실시간 preview 는 같은 `BrushPathBuilder` 로 따로 그린다(§5.5).

**DPI 정합**: 렌더 시점 매체 문맥의 `dpi` 하나 → HandwritingRenderer 가 그 dpi 의 StrokePathGenerator 로 경로를, BrushPathBuilder 가 같은 dpi 로 Paint 를 만든다. 화면 매체의 dpi 는 콘텐츠 캔버스가 `DpiConstants.densityToDpi` 로 산출한다.

### 7.3 의존성 그래프 요약 [목표 설계]

```mermaid
graph TD
    ES["EditorScreen"] --> EVM["EditorViewModel<br/>(viewModel scope)"]
    EVM --> EE["EditorEngine<br/>(dispatch 진입점)"]

    ES --> HVM["HandwritingViewModel<br/>(viewModel scope)"]
    HVM -->|parametersOf 주입| EVM

    ES --> ED["EditorDependencies<br/>(Editor scope)"]
    ED --> RSA["RenderStackAssembler.assemble<br/>(렌더 스택 조립)"]
    RSA --> PR["PageRenderer<br/>(DefaultPageRenderer)"]
    PR -->|strokeRenderer| HR["HandwritingRenderer<br/>(조립마다 생성)"]
    HR --> SPG["StrokePathGenerator<br/>(매체 문맥 dpi 로 내부 생성)"]
```

---

## 8. Related Specs [위임]

| Spec | 관련 내용 |
|------|-----------|
| [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §3.9.1·§3.9·§3.13.3 | StrokeElement, PageElement(겹침 층 · 합성 순서 포함), StrokePoint |
| [.dnote 형식 Spec](../dnote/dnote-format-spec.md) §6.6 | StrokeElement wire format (갈래 이름 `"stroke"` — overlay 직렬화기가 쓰고 읽는다, 점은 page-local 절대 EMU) |
| [Renderer Spec](../renderer/docunote-renderer-spec.md) §11.3 | StrokeRenderer interface, sub-renderer 계약 |
| [Editor Spec](../editor/docunote-editor-spec.md) §11.1 | `EditorCommand.AddOverlay` / `RemoveOverlay` dispatch 정책 |

---

## 9. 모듈 용어 [계약]

| 용어 | 정의 |
|---|---|
| live stroke | 진행 중(커밋 전) 손글씨 스트로크 — `HandwritingViewModel.liveStroke`(`StateFlow<LiveStrokeState?>`)가 보유하며, `endLiveStroke` 로 `StrokeElement` 로 확정되기 전까지 실시간 preview 전용이다 (§4.3) |
| `BrushProfile` | PenType 별 결정론적 렌더링 파라미터 값 타입(`minWidthFactor`/`maxWidthFactor`/`widthMultiplier`/`alpha`/`usePressure`) — `DeterministicBrush` 가 캐시하는 SSoT (§2.5·§3) |
| tangent-continuous cap | 외곽선 끝에서 접선 방향을 따라가는 `cubicTo` 캡(`k = distance * 0.75`) — variable-width outline path 양 끝의 G1 연속(접선 연속)을 보장한다 (§5.3.4) |
| 지우개 크기 | 지우개를 고른 동안의 `PenConfig.baseWidth` 값(pt). 반경 = 크기 값 × 2, 지름 = 반경 × 2 — 기본 15 → 반경 30pt · 지름 60pt. DRAW 탭 라벨은 지름을 보인다 (§2.3·§2.10) |
| 획 원본 · 획 LOD | 획의 점 목록(`StrokeBody` — 원점 기준 상대 EMU, 본문 저장소가 원본 키로 쥔다)과 그로부터 만든 솎은 정수 점 열(`StrokeLod` — element 가 가진다). 정본은 [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §12 (§2.1) |
| 잉크 반폭 | 획 중심선에서 보이는 잉크 가장자리까지의 거리 — 렌더 굵기 산식(`DeterministicBrush.calculateWidth`)의 절반, 점마다 필압으로 다르다(압력 펜) (§4.5). 지우개 · 올가미 판정이 같은 값을 쓴다 |
| 지우개 문지르기 | 지우개를 댄 때부터 지우개 경로가 끝날 때까지(손 뗌 · 시스템 터치 취소 · 두 번째 손가락 양보 · 손가락 펜 tap · long-press · 입력 코루틴 취소) 한 번. 그동안 지운 획 전체가 되돌리기 1 단위다 — 지운 획이 없으면 이력에 남지 않는다 ([Editor Spec](../editor/docunote-editor-spec.md) §10.7, §4.5) |

컨텍스트 횡단 용어(결정론적 브러시 등)의 정의는 [Overview](../../Overview.md) §5.6 이 소유하며 여기서 중복 정의하지 않는다 — 본 표는 모듈 고유 용어만 싣는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/application/viewmodel/HandwritingViewModel.kt:LiveStrokeState` · `app/src/main/java/com/starpiece/docunote/domain/handwriting/model/BrushProfile.kt:BrushProfile` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/StrokePathGenerator.kt:StrokePathGenerator` · `app/src/main/java/com/starpiece/docunote/domain/handwriting/brush/DeterministicBrush.kt:DeterministicBrush` · `app/src/main/java/com/starpiece/docunote/domain/handwriting/model/EraserSize.kt:EraserSize` · `app/src/main/java/com/starpiece/docunote/domain/handwriting/brush/StrokeInkExtent.kt:StrokeInkExtent`

---

## 10. 관련 ADR [위임]

| ADR | 제목 | 본 문서와의 관계 |
|---|---|---|
| [ADR-0005](../../Decisions/ADR-0005-자체벡터브러시엔진채택.md) | 자체 벡터 브러시 엔진 채택 (Android Ink API 폐기) | §3 이 규정하는 `DeterministicBrush` 결정론적 알고리즘과 §5.3 Catmull-Rom outline path 채택의 결정 근거 |
| [ADR-0010](../../Decisions/ADR-0010-element좌표owner페이지로컬EMU.md) | element geometry = owner page-local 절대 EMU | §2.1·§2.2 가 규정하는 `StrokeElement.bounds` / `StrokePoint.x,y` 의 owner page-local 절대 EMU 좌표계 채택 근거 |
| [ADR-0121](../../Decisions/ADR-0121-그리기지우기drag경로의ownerband구속과이탈프레임skip.md) | 그리기·지우기 drag 경로의 owner band 구속 — 첫 hit band 를 벗어난 프레임은 좌표 소비·지우기·커서 갱신을 모두 건너뛴다 | 지우개 항만 유효 — §4.3 의 `EraserCursorState` 이탈 프레임 처분(지우기·커서 갱신 skip + 숨김, 지우기 대상 page 의 첫 hit band 고정)의 결정 근거. 그리기(`LiveStrokeState.points`) 항은 ADR-0127 이 대체한다 — 처분은 입력 어댑터가 지고 `continueLiveStroke` · `eraseStrokeElementsAt` 시그니처는 band 를 모른다 |
| [ADR-0127](../../Decisions/ADR-0127-그리기drag의owner기준연속사상과페이지사각형시작게이트.md) | 그리기 drag 의 owner 기준 연속 사상 — 손글씨는 page 밖으로 연장하고 표시만 자르며, 도형은 owner 사각형으로 축별 clamp 하고, 시작은 페이지 사각형 안에서만 | §4.3 의 `LiveStrokeState.points` 가 `ownerPageId` 기준 연속 사상이며 페이지 사각형 밖 좌표를 허용한다는 전제, 시작 정의역(페이지 사각형 안 down 만 — 여백 tap ① 처분), §5.5 프리뷰 clip 의 rect 산출점을 committed clip 과 공유한다는 규칙(`toMediaRectF`)의 결정 근거 |
| [ADR-0132](../../Decisions/ADR-0132-overlay겹침순서의겹침층모델과구문서reader관용정규화.md) | overlay 겹침 순서의 겹침 층 모델 — zOrder = 층 값(도형·이미지 0 · 손글씨 1) + 층 안 리스트 순서, 구 문서의 reader 관용 정규화 | §2.1 의 `StrokeElement.create` 가 손글씨를 도형·이미지 위 겹침 층(`zOrder` 1)에 배정하고 호출자가 지정할 인자를 두지 않는 근거, `withZOrder` 가 로드 정규화 전용으로 `points` 참조를 공유하는 근거 — 손글씨는 선택 기능이 없어 순서 조정 대상이 아니며 항상 도형·이미지 위에 그려진다. 브러시 알고리즘 · 렌더 경로 · `StrokeElement` 의 필드와 wire 형상은 이 결정으로 바뀌지 않는다 |
| [ADR-0139](../../Decisions/ADR-0139-되돌림강조형상의element종류별정책과표시기하합성층소유.md) | 되돌림 강조 형상의 element 종류별 정책과 표시 기하의 합성층 소유 | §5.4 `buildPath` 가 되돌림 강조의 획 글로우 경로로 재사용되는 근거 — 강조가 획 경로(스플라인 · 가변 폭 outline)를 다시 구현하지 않고 잉크와 같은 산출을 쓰도록 한 결정이다. `buildPath` · `configureLivePaint` 의 시그니처와 PenType 분기, `StrokeElement` 모델은 이 결정으로 바뀌지 않으며, 강조 형상 정책의 정본은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §23.4 다 |
| [ADR-0145](../../Decisions/ADR-0145-폭이다른페이지의가로중심축정렬과페이지원점2D단일권위.md) | 폭이 다른 페이지의 가로 중심축 정렬과 페이지 원점 2D 단일 권위 | §5.5 의 진행 중 stroke 프리뷰와 ERASER 커서가 owner 페이지 원점을 가로·세로 2 차원 값 하나(`InputCoordinateResolver.pageOriginContentPx`)로 받아 두 성분을 함께 적용하는 근거 — 폭이 다른 page 는 Editor 화면에서 문서 최대 폭 중심축에 가로 중앙 정렬되므로 원점의 가로 성분이 0 이 아닐 수 있고, 세로 성분만 더하면 좁은 page 위의 프리뷰와 커서가 실제 입력 위치에서 옆으로 어긋난다. 이 결정은 상하 배열에 그대로 유효하고 좌우 배열은 그 거울(최대 높이 중심축 세로 정렬 — [ADR-0200](../../Decisions/ADR-0200-페이지배열축의선택과영속과전환.md))이라, 두 성분을 함께 적용하는 이 규칙이 배열과 무관하게 성립한다. 같은 결정 6항의 커서 추종 · 되돌림 노출 가로 위치 보존 부분은 [ADR-0202](../../Decisions/ADR-0202-커서추종과되돌림노출의양축최소이동.md) 가 대체했으며 본 문서와 무관하다. 원점의 산출 규약과 배치 기하의 정본은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §18.1 · §21 이다. `StrokeElement` 의 owner page-local 절대 EMU 좌표계 · 브러시 알고리즘 · owner page 사각형 clip 산출 · wire 형상은 이 결정으로 바뀌지 않는다 |
| [ADR-0172](../../Decisions/ADR-0172-문서위아래밖포인터의연속좌표와선택핸들도달성.md) | 문서 위·아래 밖 포인터의 연속 좌표와 선택 핸들 도달성 | §4.3 LiveStrokeState 의 문서 밖 프레임 누적 — [ADR-0127](../../Decisions/ADR-0127-그리기drag의owner기준연속사상과페이지사각형시작게이트.md) 1항 부분 대체 |
| [ADR-0200](../../Decisions/ADR-0200-페이지배열축의선택과영속과전환.md) | 페이지 배열 축(상하 · 좌우)의 선택 · 영속 · 전환 | §4.3 의 문서 밖이 문서 주축 범위 밖이고, §5.5 의 owner 페이지 원점이 배열마다 주축 누적 · 교차축 중심축 정렬로 산출되는 근거 — 좌우 배열은 상하 배열의 거울이다. 브러시 · `StrokeElement` · 시작 게이트 · band 구속은 축과 무관하다 |
| [ADR-0177](../../Decisions/ADR-0177-지우개크기조절의지름라벨필압스위치와잉크가장자리히트.md) | 지우개 크기 조절 — 펜 두께와 같은 눈금 · 원 지름 라벨 · 필압 반영 스위치(기본 끔) · 잉크 가장자리 히트 | §2.3 · §2.4 의 지우개 크기 값 · `eraserPressureEnabled`, §2.10 `EraserSize` 산식, §4.3 커서 반경 산출원, §4.5 잉크 가장자리 판정(`StrokeInkExtent`)의 결정 근거 |
| [ADR-0208](../../Decisions/ADR-0208-그리기경로와조기종결뒤남은포인터의엔진승격양보.md) | 그리기 경로와 조기 종결 뒤 남은 포인터의 엔진 승격 양보 | §4.3 의 두 번째 손가락 처분 — 진행 획 · 지우개 커서는 제스처 엔진이 낸 취소로 버리고 같은 gesture 가 viewport 조작으로 이어진다 — 두 번째 손가락은 손가락으로 그리는 중 시작 창 안에서만 획을 취소하고, 창이 닫힌 뒤에는 무시된다 — 손가락 지우개는 지우기를 미뤄 창 안 두 번째 손가락이면 아무것도 지우지 않는다(미룬 지우기의 재생 시점 — 창 닫힘이 아니라 손가락 펜 판정 — 은 [ADR-0214](../../Decisions/ADR-0214-손가락펜손가락의시간거리의도판정.md) 로 부분 대체) |
| [ADR-0209](../../Decisions/ADR-0209-스타일러스지우개끝의입력모드우선과지우개도구설정.md) | 스타일러스 지우개 끝의 입력 모드 우선과 지우개 도구 설정 | §4.3 지우개 진입 — 지우개 끝은 펜 설정 · 입력 모드와 무관하게 지우개 끝 설정(§2.4 `eraserPressureEnabled` · 지우개 크기 기억)으로 지운다 — 접촉 시작에 측면 버튼을 누른 스타일러스도 지우개 입력이다 |
| [ADR-0214](../../Decisions/ADR-0214-손가락펜손가락의시간거리의도판정.md) | 손가락 펜 손가락의 시간 · 거리 의도 판정 | §4.3 의 거둠 정의역 · 놓음과 거둠(놓음 횟수 · 소멸 횟수와 거둠 API) · 손가락 지우개 지우기 지연의 끝(판정) · 점 확정의 손 뗌 점 추가, §2.8 Inbound — 판정 규칙 정본 [Gesture Spec](../gesture/docunote-gesture-spec.md) §17 |
| [ADR-0215](../../Decisions/ADR-0215-문서원본의문서값밖보유와페이지단위컨테이너형식30.md) | 문서 원본의 문서 값 밖 보유와 페이지 단위 컨테이너 형식 3.0 | §2.1 `StrokeElement` 가 점 대신 원본 키 · LOD 를 갖고 점(원본)은 본문 저장소가 쥐는 형태의 근거 |
| [ADR-0216](../../Decisions/ADR-0216-획LOD의element별벡터형태.md) | 획 LOD 의 element 별 벡터 형태 | §2.1 · §4.5 · §5 의 획 LOD(솎은 정수 상대 점 · 필압 단계)가 지우개 판정 · 화면 렌더의 대체 점 열이 되는 근거 |
| [ADR-0220](../../Decisions/ADR-0220-LOD는원본이생기는순간만든다.md) | LOD 는 원본이 생기는 순간 만든다 | §2.1 `StrokeElement.create`(획 확정)가 LOD 를 함께 만드는 근거 |
| [ADR-0221](../../Decisions/ADR-0221-원본조회는렌더매체문맥이운반한다.md) | 원본 조회는 렌더 매체 문맥이 운반한다 | §5.1 · §5.2 렌더러가 점을 `RenderMediaContext.bodies` 에서 찾는 근거 |
| [ADR-0222](../../Decisions/ADR-0222-획본문LOD의이진부호와무압축항목.md) | 획 본문 · LOD 의 이진 부호와 무압축 항목 | §1 직렬화 — 3.0 이 획 원본 · LOD 를 페이지 레코드 항목에 이진 부호로 담는 근거 |
| [ADR-0254](../../Decisions/ADR-0254-pagelocal좌표를content픽셀에놓는위치계산은공개위치합성함수하나가맡는다.md) | page-local 좌표를 content 픽셀에 놓는 위치 계산은 공개 위치 합성 함수 하나가 맡는다 | §5.5 ERASER 커서 중심이 위치 합성 함수로 놓이고 반경이 같은 레이어 dpi 로 환산되는 근거 |
| [ADR-0255](../../Decisions/ADR-0255-렌더경로의dpi는매체문맥하나에서읽고렌더러는dpi를생성인자로받지않는다.md) | 렌더 경로의 dpi 는 매체 문맥 하나에서 읽고 렌더러는 dpi 를 생성 인자로 받지 않는다 | §5.2 `HandwritingRenderer` 가 생성 인자 없이 매체 문맥 dpi 로 경로를 만들고 생성기를 dpi 가 바뀔 때만 교체하는 근거, §7 DI 등록 |
| [ADR-0272](../../Decisions/ADR-0272-로그는로깅포트와Android구현객체하나로내고비디버그빌드는info이상을낸다.md) | 로그는 로깅 포트와 Android 구현 객체 하나로 내고 비디버그 빌드는 info 이상을 낸다 | 손글씨 ViewModel 이 로깅 포트를 생성자로 받는 근거(§2.9 · §7.1) |
| [ADR-0297](../../Decisions/ADR-0297-지우개한번의문지르기를되돌리기한단위로묶는다.md) | 지우개 한 번의 문지르기를 되돌리기 한 단위로 묶는다 | §4.5 지우기의 되돌리기 단위(첫 지움 직전 group 열기 · 동기 실행) · §4.3 끝 경로의 끝 확정 · §2.8 `endErasing` |
| [ADR-0299](../../Decisions/ADR-0299-올가미는보이는잉크에일부라도걸친element를고르고종류필터는후보술어로만작동한다.md) | 올가미는 보이는 잉크에 일부라도 걸친 element 를 고르고 종류 필터는 후보 술어로만 작동한다 | 올가미의 획 판정이 지우개와 같은 잉크 반폭(`StrokeInkExtent`) · 판정 점(원본 상주면 원본, 아니면 LOD)을 쓰는 근거 |
| [ADR-0300](../../Decisions/ADR-0300-묶음선택은한페이지소유이며이동은비악화벽과포인터기준페이지전환을따르고변경은다건원자명령하나다.md) | 묶음 선택은 한 페이지 소유이며 이동은 비악화 벽과 포인터 기준 페이지 전환을 따르고 변경은 다건 원자 명령 하나다 | 획이 올가미로 선택 · 이동되고(원본 키 · LOD 그대로 옮긴다) 획 잉크 경계가 묶음 이동 · 붙여넣기 배치 판정의 입력이 되는 근거(경계 산식은 ADR-0306) |
| [ADR-0303](../../Decisions/ADR-0303-획강조글로우는기하산출때최대화면배율정밀도의면경로로펼쳐두고그리기는채우기만한다.md) | 획 강조 글로우는 기하 산출 때 최대 화면 배율 정밀도의 면 경로로 펼쳐 두고 그리기는 채우기만 한다 | §5.4 강조 글로우가 `buildPath` 경로를 면으로 펼쳐 쓰는 자리 |
| [ADR-0304](../../Decisions/ADR-0304-획강조글로우면경로는획원점기준좌표로펼쳐같은모양이면재사용하고위치는그릴때옮긴다.md) | 획 강조 글로우 면 경로는 획 원점 기준 좌표로 펼쳐 같은 모양이면 재사용하고 위치는 그릴 때 옮긴다 | §5.3 · §5.4 · §6.4 화면 강조 글로우만 원점 0 의 점 열을 받는 예외 |
| [ADR-0305](../../Decisions/ADR-0305-올가미경로의시작창은시간만으로닫고손가락의페이지밖시작은시작창동안처분을미룬다.md) | 올가미 경로의 시작 창은 시간만으로 닫고, 손가락의 페이지 밖 시작은 시작 창 동안 처분을 미룬다 | §4.3 시작 정의역 — 같은 시작 게이트를 쓰는 올가미 손가락의 처분 시점 |
| [ADR-0306](../../Decisions/ADR-0306-획잉크경계는LOD렌더곡선의제어점상한으로element만으로산출한다.md) | 획 잉크 경계는 LOD 렌더 곡선의 제어점 상한으로 element 만으로 산출한다 | §5.3 렌더 곡선 매개변수(`StrokeCurveGeometry`)를 경계 산출과 공유 |
| [ADR-0310](../../Decisions/ADR-0310-편집화면의이웃페이지사이에간격을두고간격안포인터는가까운페이지의사각형밖으로처분한다.md) | 편집 화면의 이웃 페이지 사이에 간격을 두고, 간격 안 포인터는 가까운 페이지의 사각형 밖으로 처분한다 | §4.3 시작 정의역의 페이지 간격(사각형 밖) · 지우개 band 의 간격 앞 · 뒤 절반, §5.5 owner 페이지 원점의 간격 누적 |

---

## 11. 관련 코드 위치 [계약]

| 코드 위치 | 역할 |
|---|---|
| `app/src/main/java/com/starpiece/docunote/domain/document/model/StrokeElement.kt` | `PageElement` sealed 자식 — 손글씨 스트로크 element (§2.1) |
| `app/src/main/java/com/starpiece/docunote/domain/handwriting/model/StrokePoint.kt` | 필압 포함 스트로크 점 (§2.2) |
| `app/src/main/java/com/starpiece/docunote/domain/document/body/` | 획 원본 키 · 원본 · LOD · 그릴 점 열 · 원본 조회 / 고정 포트 (정본 [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §12) |
| `app/src/main/java/com/starpiece/docunote/presentation/rendering/BodyResolution.kt` | 그릴 점 열 해석(원본 → LOD) — 렌더러 · 되돌림 강조 공유 (§5.2) |
| `app/src/main/java/com/starpiece/docunote/domain/handwriting/model/PenType.kt` | 펜 타입 enum + 기본값 SSoT 메서드 (§2.3) |
| `app/src/main/java/com/starpiece/docunote/domain/handwriting/model/PenConfig.kt` | 사용자 펜 설정 (§2.4) |
| `app/src/main/java/com/starpiece/docunote/domain/handwriting/model/BrushProfile.kt` | PenType별 결정론적 렌더링 파라미터 (§2.5) |
| `app/src/main/java/com/starpiece/docunote/domain/handwriting/model/PenColors.kt` | 펜 / 형광펜 색상 팔레트 (§2.6) |
| `app/src/main/java/com/starpiece/docunote/domain/handwriting/brush/DeterministicBrush.kt` | 결정론적 선 굵기 산출 알고리즘 (§3) |
| `app/src/main/java/com/starpiece/docunote/domain/handwriting/model/EraserSize.kt` | 지우개 크기 값 → 반경 · 지름 · 필압 반경 산식 (§2.10) |
| `app/src/main/java/com/starpiece/docunote/domain/handwriting/brush/StrokeInkExtent.kt` | 획 잉크 반폭(EMU) — 지우개 · 올가미 잉크 가장자리 판정과 획 잉크 경계의 입력 (§4.5) |
| `app/src/main/java/com/starpiece/docunote/domain/handwriting/brush/StrokeCurveGeometry.kt` | 획 렌더 곡선 매개변수 — 렌더와 획 잉크 경계 산출의 공통 상수 (§5.3) |
| `app/src/main/java/com/starpiece/docunote/application/viewmodel/HandwritingViewModel.kt` | 실시간 stroke 수집 + 지우개 처리 (§4) |
| `app/src/main/java/com/starpiece/docunote/application/viewmodel/LiveStrokePoints.kt` | 진행 중 획의 덧붙이기 전용 점 목록 (§4.3) |
| `app/src/main/java/com/starpiece/docunote/presentation/rendering/StrokeRenderer.kt` | 손글씨 sub-renderer interface (§5.1) |
| `app/src/main/java/com/starpiece/docunote/presentation/handwriting/rendering/HandwritingRenderer.kt` | `StrokeRenderer` 표준 구현체 (§5.2) |
| `app/src/main/java/com/starpiece/docunote/presentation/rendering/StrokePathGenerator.kt` | Catmull-Rom + variable-width outline Path 생성 (§5.3) |
| `app/src/main/java/com/starpiece/docunote/presentation/handwriting/rendering/BrushPathBuilder.kt` | Path/Paint 산출 단일 SSoT (§5.4) |
| `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/InkPreviewLayer.kt` | 실시간 preview + ERASER 커서 (§5.5) |
| `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EraserCursorDefaults.kt` | ERASER 커서 스타일 상수 (§5.6) |
| `app/src/main/java/com/starpiece/docunote/di/ViewModelModule.kt` | HandwritingViewModel DI 등록 (§7) |
| `app/src/main/java/com/starpiece/docunote/presentation/rendering/assembly/RenderStackAssembler.kt` | HandwritingRenderer 를 만드는 렌더 스택 조립 (§7) |
