# Docunote Domain Model Specification v0.6

## 메타데이터

| 항목 | 내용 |
|------|------|
| Version | 0.6 |
| Date | 2026-05-27 |
| Status | Stable |
| Editor | android-developer (Claude) |
| Scope | Domain Model 정적 구조 (클래스 / 시그니처 / invariant / 책임 분배) |
| Related Specs | [.dnote v2.5](/Docs/Specs/dnote/dnote-format-spec-v2.5) |

## Change Log

| Version | Date | Change |
|---------|------|--------|
| 0.6 | 2026-05-27 | **DOCUNOTE-165 Stage 2 Spec 정정**: (1) §3.13.1 `RectEMU.fromDimensions` factory 제거 (코드에서 삭제됨 — DOCUNOTE-165 Stage 1). (2) `ParagraphFormat` 에 `spaceBefore`/`spaceAfter` 필드 추가 반영. (3) Related Specs 버전 갱신 (.dnote v2.4 → v2.5). |
| 0.5 | 2026-05-27 | DOCUNOTE-165 Stage 1: StrokePoint cross-ref + ParagraphFormat spaceBefore/spaceAfter KDoc 반영 (코드 정합). |

---

## 1. Overview

### 1.1 목적

Docunote 의 **Domain Model 정적 구조**를 정의합니다. 본 명세는 Domain Layer 의 클래스 / 인터페이스 시그니처, 식별자 / 좌표 / 기하 타입, 모델 invariant, 그리고 모델이 LayoutEngine / Editor / Renderer / Serializer 에 위임하는 책임 경계를 다룹니다.

본 명세는 정적 구조에 한정합니다. 다음은 별도 명세 영역입니다 (§7 참조).

- LayoutEngine 알고리즘 (boundary 검출, 자동 EphemeralPage 생성, Reflow, 자식 재인덱싱 atomicity)
- Editor 호출 패턴 (격상 트리거 detection, 인스턴스 교체, cursor / selection 보존, Backspace 영향 범위 강제)
- RenderingPipeline 합성 알고리즘
- `.dnote` 직렬화 형식 (스키마 + `@SerialName` discriminator 정책)
- 테스트 전략

### 1.2 1차 시민 (First-Class Citizens)

- **Page**: 문서 조직의 1차 단위. PermanentPage 와 EphemeralPage 의 sealed class 분기로 정적 분류.
- **PermanentPage**: 자기 텍스트 흐름 (`TextFlow`) 과 자유 배치 overlay 를 모두 보유하는 문서의 anchor 페이지.
- **EphemeralPage**: 자기 흐름을 보유하지 않고, 부모 PermanentPage 의 흐름의 paragraph 범위 viewport 만 가리키는 자동 생성 페이지.
- **TextFlow**: 단일 PermanentPage 에 종속되는 텍스트 흐름. PermanentPage 들 간 흐름은 격리됨 (Permanent-scoped TextFlow).

### 1.3 핵심 설계 원칙

- **Permanent-scoped TextFlow**: 텍스트 흐름은 PermanentPage 단위로 격리. PermanentPage 간 텍스트 영향 없음. EphemeralPage 는 부모 흐름의 viewport.
- **Sealed class 분기**: Page 의 분류는 `sealed class Page` + `PermanentPage` / `EphemeralPage` 로 표현. **enum 으로 분류 표현하지 않음**. 직렬화 discriminator 는 `@Serializable` + `@SerialName("permanent")` / `@SerialName("ephemeral")` 자동 생성.
- **단방향 부모→자식 참조**: Page → 자식 EphemeralPage 는 `PageId` 기반 단방향. 자식 → 부모 참조 미보유. 부모 도출이 필요하면 호출자가 컨텍스트 명시 인자로 전달.
- **Domain Layer 순수성**: Domain Layer 는 `android.graphics.*` 등 플랫폼 타입에 의존하지 않음. 자체 EMU 좌표 타입 (`RectEMU` / `PointEMU` / `StrokePoint` / `DocumentCoordinate`, §3.13.1 / §3.13.2 / §3.13.3 / §3.13.6) 과 Pixel 좌표 타입 (`Rectangle2D` / `Point2D`, §3.13.4 / §3.13.5) 만 사용. EMU ↔ Pixel 변환 책임은 Presentation Layer 의 `PositionCalculator` 와 `presentation/layout/AndroidGeometryConversions.kt` 에 위임.
- **EMU 단위**: 모든 좌표 / 기하 값은 ISO/IEC 29500 EMU 단위 (`914,400 EMU = 1 inch`).
- **식별자 = value class**: 모든 ID 는 `@JvmInline value class` 로 컴파일 타임 typing 강화 + 런타임 box 비용 0.

### 1.4 좌표계 / 단위

| 항목 | 단위 | 비고 |
|------|------|------|
| Page-local 좌표 원점 | EMU (`Long`) | Page 좌상단 = `(0L, 0L)` (§3.13.1 RectEMU / §3.13.2 PointEMU / §3.13.3 StrokePoint) |
| `PageElement.bounds` | EMU (Page-local, `Long`) | Page 좌상단 기준 절대 좌표 |
| `Paragraph.bounds` (TextFlow 내부) | EMU (TextBlock-local, `Long`) | LayoutEngine 캐시 영역 (모델 외부) |
| `Run` baseline | EMU (TextBlock-local, `Long`) | LayoutEngine 캐시 영역 (모델 외부) |
| Document 전체 좌표 (`DocumentCoordinate`) | EMU (`Long`) | Document 좌상단 = `(0L, 0L)` — `PositionCalculator.screenToDocumentEMU` 반환 타입 (§3.13.6) |
| Screen 픽셀 좌표 (`Rectangle2D` / `Point2D`) | Pixel (`Float`) | Screen 좌상단 = `(0f, 0f)` — Presentation Layer 변환 결과 (§3.13.4 / §3.13.5) |
| 변환 상수 SSoT | `domain/layout/CoordinateSystem` | `EMU_PER_INCH = 914,400`, `EMU_PER_CM = 360,000` (§3.13.7) |

---

## 2. Class Diagram

```mermaid
classDiagram
    class Document {
        +DocumentId id
        +List~Page~ pages
        +DocumentMetadata? metadata
    }

    class Page {
        <<sealed>>
        +PageId id
        +PageSettings pageSettings
        +List~PageElement~ overlays
    }

    class PermanentPage {
        +PageId id
        +PageSettings pageSettings
        +TextFlow flow
        +List~PageId~ ephemeralPageIds
        +List~PageElement~ overlays
    }

    class EphemeralPage {
        +PageId id
        +PageSettings pageSettings
        +List~PageElement~ overlays  // emptyList invariant
        +FlowRange flowRange
    }

    class TextFlow {
        +List~Paragraph~ paragraphs
    }

    class FlowRange {
        +Int startParaIndex
        +Int startCharInPara
        +Int endParaIndex
        +Int endCharInPara
    }

    class Paragraph {
        +ParagraphId id
        +ParagraphFormat format
        +List~Run~ runs
    }

    class Run {
        +RunId id
        +String text
        +TextFormat format
    }

    class PageElement {
        <<sealed>>
        +ElementId id
        +RectEMU bounds
        +Int zOrder
    }

    class StrokeElement
    class ShapeElement
    class ImageElement

    Document "1" *-- "*" Page : pages
    Page <|-- PermanentPage
    Page <|-- EphemeralPage
    PermanentPage "1" *-- "1" TextFlow : flow
    PermanentPage "1" o-- "*" EphemeralPage : ephemeralPageIds (PageId)
    EphemeralPage "1" *-- "1" FlowRange : flowRange
    TextFlow "1" *-- "*" Paragraph : paragraphs
    Paragraph "1" *-- "*" Run : runs
    Page "1" *-- "*" PageElement : overlays
    PageElement <|-- StrokeElement
    PageElement <|-- ShapeElement
    PageElement <|-- ImageElement
```

---

## 3. Class Specifications

### 3.1 Document

문서 최상위 객체. PermanentPage 와 EphemeralPage 가 평탄 (flat) sequence 로 나열된 `pages` 를 보유합니다.

```kotlin
class Document(
    val id: DocumentId,
    val pages: List<Page>,
    val metadata: DocumentMetadata? = null
)
```

| 속성 | 타입 | 의미 |
|------|------|------|
| `id` | `DocumentId` | 문서 식별자 |
| `pages` | `List<Page>` | PermanentPage / EphemeralPage 가 자연 순서로 평탄 배열 |
| `metadata` | `DocumentMetadata?` | 선택적 메타데이터 |

`pages` 는 PermanentPage 다음에 그 자식 EphemeralPage 들이 ephemeralPageIds 순서대로 연속 배치됩니다 (I-D4).

### 3.2 Page (sealed class)

Page 분류를 표현하는 sealed class. PermanentPage 와 EphemeralPage 의 두 자식만 존재합니다.

```kotlin
sealed class Page {
    abstract val id: PageId
    abstract val pageSettings: PageSettings
    abstract val overlays: List<PageElement>
}
```

| 속성 | 타입 | 의미 |
|------|------|------|
| `id` | `PageId` | 페이지 식별자 (Document 안 유일) |
| `pageSettings` | `PageSettings` | 페이지 크기 / 여백 / 방향 |
| `overlays` | `List<PageElement>` | 자유 배치 element (StrokeElement / ShapeElement / ImageElement) |

**분류 분기**는 `is PermanentPage` / `is EphemeralPage` 로 처리합니다. **PageKind enum 은 존재하지 않습니다**. 직렬화 discriminator 는 `@Serializable` + `@SerialName("permanent")` / `@SerialName("ephemeral")` 로 자동 생성합니다.

### 3.3 PermanentPage

자기 `TextFlow` 와 자유 배치 overlay 를 모두 보유하는 문서의 anchor 페이지.

```kotlin
@SerialName("permanent")
class PermanentPage(
    override val id: PageId,
    override val pageSettings: PageSettings,
    val flow: TextFlow,
    val ephemeralPageIds: List<PageId> = emptyList(),
    override val overlays: List<PageElement> = emptyList()
) : Page()
```

| 속성 | 타입 | 의미 |
|------|------|------|
| `flow` | `TextFlow` | 자기 텍스트 흐름. **항상 존재** (빈 흐름이라도 보유, nullable 아님) |
| `ephemeralPageIds` | `List<PageId>` | 부모→자식 단방향 PageId 참조. 흐름 sequence 순서로 정렬 |
| `overlays` | `List<PageElement>` | 자유 배치 element (텍스트 흐름과 무관) |

`flow.paragraphs` 가 PermanentPage 의 boundary 를 초과하면 LayoutEngine 이 EphemeralPage 를 자동 생성하고 `ephemeralPageIds` 에 등록합니다 (§4.3).

### 3.4 EphemeralPage

자기 흐름을 보유하지 않고, 부모 PermanentPage 의 흐름의 paragraph 범위 viewport 만 가리키는 자동 생성 페이지.

```kotlin
@SerialName("ephemeral")
class EphemeralPage(
    override val id: PageId,
    override val pageSettings: PageSettings,
    override val overlays: List<PageElement> = emptyList(),
    val flowRange: FlowRange
) : Page()
```

| 속성 | 타입 | 의미 |
|------|------|------|
| `pageSettings` | `PageSettings` | 부모 PermanentPage 의 `pageSettings` 사본 (snapshot, 불변) |
| `overlays` | `List<PageElement>` | **invariant: emptyList** — 비텍스트 PageElement 가 추가되면 격상 트리거 발동 (§4.2) |
| `flowRange` | `FlowRange` | 부모 PermanentPage 의 `flow.paragraphs` 의 char-level `[(startParaIndex, startCharInPara), (endParaIndex, endCharInPara))` 범위 |

EphemeralPage 는 자기 흐름 (`TextFlow`) 을 보유하지 않습니다. 표시 시 부모 PermanentPage 의 `flow.paragraphs` 안에서 `flowRange` 가 가리키는 char-level 범위를 viewport 로 사용합니다.

paragraph 가 단일 페이지 안에 들어가는 정상 케이스에서는 `flowRange` 가 paragraph 경계 (`startCharInPara == 0`, `endCharInPara == 0`, `endParaIndex` 가 paragraph 의 시작) 로 자연 정렬되어 paragraph 통째 단위 viewport 로 동작합니다. paragraph 한 페이지 초과 케이스에서는 `flowRange` 가 paragraph 안의 줄 단위 char 위치를 가리켜 paragraph 의 일부 char range 만 viewport 로 노출합니다 (paragraph split 은 §6 의 격상 시점에 LayoutEngine 이 발급).

### 3.5 TextFlow

PermanentPage 에 종속되는 텍스트 흐름. 각 PermanentPage 가 자기 흐름을 직접 소유합니다.

```kotlin
class TextFlow(
    val paragraphs: List<Paragraph>
)
```

| 속성 | 타입 | 의미 |
|------|------|------|
| `paragraphs` | `List<Paragraph>` | 흐름의 paragraph 순서 (빈 list 허용) |

**TextFlowId 는 존재하지 않습니다** — PermanentPage.id 가 흐름의 owner 식별자 역할을 합니다. TextFlow 인스턴스는 정확히 하나의 PermanentPage 에만 owned 되며 공유되지 않습니다 (I-TF1).

또한 TextFlow 가 보유하는 각 [Paragraph] 인스턴스 역시 정확히 하나의 TextFlow 의 `paragraphs` 안에만 등장합니다 (I-TF4). 즉 동일 paragraph 인스턴스가 두 TextFlow 또는 동일 TextFlow 의 다른 위치에 동시 등장하지 않으며, paragraph 의 객체 동일성 (instance identity) 으로 owner TextFlow 가 자연 결정됩니다. 본 invariant 는 IdentityHashMap 기반 검증으로 강제됩니다 (§5.5).

EphemeralPage 는 자기 TextFlow 를 보유하지 않습니다. 부모 PermanentPage.flow 의 paragraph 안에서 char-level 범위를 `flowRange` 로 가리키는 viewport 입니다.

### 3.6 FlowRange

부모 PermanentPage.flow.paragraphs 의 char-level `[(startParaIndex, startCharInPara), (endParaIndex, endCharInPara))` 범위.

```kotlin
data class FlowRange(
    val startParaIndex: Int,
    val startCharInPara: Int,
    val endParaIndex: Int,
    val endCharInPara: Int   // exclusive (사전적 비교 기준)
)
```

| 속성 | 타입 | 의미 |
|------|------|------|
| `startParaIndex` | `Int` | 시작 paragraph 인덱스 (inclusive, 0-based) |
| `startCharInPara` | `Int` | 시작 paragraph 안 char offset (inclusive, 0-based). paragraph 의 textLength (run 들의 text 길이 합) 안 |
| `endParaIndex` | `Int` | 종료 paragraph 인덱스 |
| `endCharInPara` | `Int` | 종료 paragraph 안 char offset (**exclusive**, 사전적 비교 기준) |

`flowRange` 는 paragraph 인덱스와 paragraph 안 char offset 의 두 차원으로 viewport 를 표현합니다. 비교는 사전적 (lexicographic) — `(startParaIndex, startCharInPara) <= (endParaIndex, endCharInPara)`.

**정상 케이스 (paragraph 가 단일 페이지 안)**: `flowRange` 가 paragraph 경계로 자연 정렬됩니다.
- `startCharInPara == 0` (시작 paragraph 의 처음부터)
- 종료는 두 가지 형태 중 하나:
  - `endParaIndex == paragraphs.size`, `endCharInPara == 0` (TextFlow 끝까지)
  - `endParaIndex == 다음 paragraph 의 시작 인덱스`, `endCharInPara == 0` (다음 paragraph 직전까지)

**paragraph 한 페이지 초과 케이스**: 한 paragraph 가 단일 페이지 안에 들어가지 않을 때, EphemeralPage 가 paragraph 의 char range 단위로 viewport 를 표시합니다. `startCharInPara` / `endCharInPara` 가 0 이 아닌 값으로 paragraph 안 줄 분할 위치를 가리킵니다. 격상 (Promotion) 시점에 LayoutEngine 이 paragraph 자체를 두 paragraph 로 split 하여 char range 가 paragraph 경계로 재정렬됩니다 (§6).

**빈 범위 허용**: `(startParaIndex, startCharInPara) == (endParaIndex, endCharInPara)` 빈 범위 허용 — 자동 소멸 트리거가 됩니다 (§4.4).

### 3.7 Paragraph

텍스트 흐름의 단락 단위. `Run` 들의 sequence 와 단락 서식을 가집니다.

```kotlin
class Paragraph(
    val id: ParagraphId,
    val format: ParagraphFormat,
    val runs: List<Run>
)
```

| 속성 | 타입 | 의미 |
|------|------|------|
| `id` | `ParagraphId` | 단락 식별자 (Document 안 유일 — I-D7) |
| `format` | `ParagraphFormat` | alignment / lineSpacing / indent 등 단락 서식 |
| `runs` | `List<Run>` | 단락의 텍스트 조각 sequence (sealed interface 미사용 — Run 만 직접 보유) |

`Paragraph` 는 `TextFlow.paragraphs` 안에서 사용되는 텍스트 흐름의 단위입니다. ParagraphId 는 Document 차원에서 유일하므로 (I-D7) 어느 PermanentPage 의 어느 paragraph 인지를 식별자만으로 결정할 수 있습니다 (PageId / ElementId 와 동일한 Document-level 유일성 패턴, I-D6 와 일관).

`runs[i].text` 의 길이 합 (`runs.sumOf { it.text.length }`) 을 paragraph 의 **textLength** 라 합니다. EphemeralPage 의 `flowRange.startCharInPara` / `endCharInPara` 가 가리킬 수 있는 char offset 의 상한은 textLength 입니다 (§5.4 I-EP4).

### 3.8 Run

단일 서식 (`TextFormat`) 으로 일관된 텍스트 조각.

```kotlin
class Run(
    val id: RunId,
    val text: String,
    val format: TextFormat
)
```

| 속성 | 타입 | 의미 |
|------|------|------|
| `id` | `RunId` | Run 식별자 (Document 안 유일 — I-D8) |
| `text` | `String` | 텍스트 내용 (빈 문자열 허용) |
| `format` | `TextFormat` | bold / italic / underline / strikethrough / color / fontFamily / fontSize 등 |

RunId 는 Document 차원에서 유일하므로 (I-D8) 어느 paragraph 의 어느 run 인지를 식별자만으로 결정할 수 있습니다 (ParagraphId 와 동일한 Document-level 유일성 패턴, I-D7 / I-D6 와 일관).

### 3.9 PageElement (sealed interface)

자유 배치 element 의 공통 타입. Page 의 `overlays` 에서 사용되는 element 들의 공통 super type 입니다. v0.x 에서는 `StrokeElement` / `ShapeElement` / `ImageElement` 의 3 종 자식이 정의됩니다.

```kotlin
sealed interface PageElement {
    val id: ElementId
    val bounds: RectEMU      // Page-local EMU
    val zOrder: Int
}
```

| 속성 | 타입 | 의미 |
|------|------|------|
| `id` | `ElementId` | element 식별자 (Document 안 유일) |
| `bounds` | `RectEMU` | Page-local 절대 좌표 (EMU). Page 좌상단 = `(0, 0)` 기준 |
| `zOrder` | `Int` | 같은 Page overlay 안 렌더 순서 (작을수록 아래) |

**단일 list + 명시 zOrder** 정책: `Page.overlays: List<PageElement>` 단일 리스트에 모든 element 를 보관하고, 렌더 순서는 `zOrder` 필드로 명시합니다.

#### 3.9.1 StrokeElement

손글씨 스트로크 element.

```kotlin
class StrokeElement(
    override val id: ElementId,
    override val bounds: RectEMU,
    override val zOrder: Int,
    val penType: PenType,
    val color: Int,
    val baseWidth: Float,
    val points: List<StrokePoint>,                    // §3.13.3 참조
) : PageElement
```

#### 3.9.2 ShapeElement

기하 도형 element (선 / 사각형 / 원 / 다각형 / 화살표 등).

```kotlin
class ShapeElement(
    override val id: ElementId,
    override val bounds: RectEMU,
    override val zOrder: Int,
    // shapeKind / strokeStyle / fillStyle 등 도형 고유 속성
) : PageElement
```

#### 3.9.3 ImageElement

이미지 element. 이미지 바이너리는 `.dnote` media 파트로 분리되며, 모델은 `referenceKey` 만 보유합니다.

```kotlin
class ImageElement(
    override val id: ElementId,
    override val bounds: RectEMU,
    override val zOrder: Int,
    val referenceKey: String,    // .dnote 안 media/ 파트의 entry 이름
    // mimeType / 회전 / crop 등 부가 속성
) : PageElement
```

`referenceKey` 형식은 `.dnote` spec 의 명명 규칙을 따릅니다 ([dnote v2.3 §7](/Docs/Specs/dnote/dnote-format-spec-v2.3)).

### 3.10 PageSettings

Page 단위로 보유하는 페이지 레이아웃 속성.

```kotlin
data class PageSettings(
    val pageSize: PageSize,
    val margins: PageMargins,
    val orientation: Orientation = Orientation.Portrait
    // 향후 추가 속성 (예: 머리글 / 바닥글 영역) 확장 여지
)

enum class Orientation { Portrait, Landscape }

data class PageSize(
    val widthEmu: Long,
    val heightEmu: Long
)

data class PageMargins(
    val top: Long,
    val right: Long,
    val bottom: Long,
    val left: Long
)
```

| 속성 | 타입 | 의미 |
|------|------|------|
| `pageSize` | `PageSize` | 페이지 너비 / 높이 (EMU). ISO 216 (A4 / A5 / B5 등) 또는 ANSI A (Letter / Legal) 등 표준 값 또는 사용자 정의 |
| `margins` | `PageMargins` | top / right / bottom / left 여백 (EMU) |
| `orientation` | `Orientation` | Portrait (기본) / Landscape |

**Page 단위 보유**: PermanentPage 와 EphemeralPage 모두 자기 `PageSettings` 를 직접 보유합니다. EphemeralPage 의 `pageSettings` 는 부모 PermanentPage 의 사본으로 불변입니다 (I-EP2).

### 3.11 DocumentMetadata

선택적 (nullable) 문서 메타데이터.

```kotlin
data class DocumentMetadata(
    val displayName: String? = null,
    val createdAt: Instant? = null,
    val modifiedAt: Instant? = null
    // 향후 작성자 / 태그 등 확장 여지
)
```

v0.x 에서는 위 3 개 필드만 정의합니다. 모든 필드 nullable.

### 3.12 식별자 (value class)

모든 식별자는 `@JvmInline value class` 로 정의합니다. 컴파일 타임 typing 강화 + 런타임 box 비용 0. 각 식별자는 직렬화 가능 (`@Serializable`) 하며, 신규 식별자 발급은 `companion object` factory method `generate()` 로 표준화됩니다.

```kotlin
@JvmInline
@Serializable
value class DocumentId(val raw: String) {
    companion object {
        fun generate(): DocumentId = DocumentId(java.util.UUID.randomUUID().toString())
    }
}

@JvmInline
@Serializable
value class PageId(val raw: String) {
    companion object {
        fun generate(): PageId = PageId(java.util.UUID.randomUUID().toString())
    }
}

@JvmInline
@Serializable
value class ElementId(val raw: String) {
    companion object {
        fun generate(): ElementId = ElementId(java.util.UUID.randomUUID().toString())
    }
}

@JvmInline
@Serializable
value class ParagraphId(val raw: String) {
    companion object {
        fun generate(): ParagraphId = ParagraphId(java.util.UUID.randomUUID().toString())
    }
}

@JvmInline
@Serializable
value class RunId(val raw: String) {
    companion object {
        fun generate(): RunId = RunId(java.util.UUID.randomUUID().toString())
    }
}
```

| 식별자 | 유일 범위 | 비고 |
|--------|----------|------|
| `DocumentId` | (앱 전역) | 라이브러리 항목 식별 |
| `PageId` | Document 안 | PermanentPage / EphemeralPage 공통 (I-D6) |
| `ElementId` | Document 안 | 모든 PageElement 공통 (I-D6) |
| `ParagraphId` | Document 안 | I-D7 |
| `RunId` | Document 안 | I-D8 |

#### 3.12.1 신규 식별자 발급 정책 — UUID v4

신규 식별자는 **UUID v4** (`java.util.UUID.randomUUID()`) 로 발급합니다. 본 정책의 근거:

- **충돌 확률 사실상 0**: 122-bit 랜덤 공간으로 한 Document 안 모든 식별자 (Page / Element / Paragraph / Run) 가 발급 시점에 추가 검증 없이 충돌을 회피. I-D6 (PageId / ElementId 유일) 와 paragraph / run 의 scope 별 유일성을 발급 시점에 자연 보장.
- **인덱스 안정성**: 시간 기반 ID (예: snowflake / timestamp + counter) 와 달리 시간 의존이 없으므로 시계 skew / 디바이스 간 동시 발급 / 분산 환경 등에 영향 받지 않음. 외부 환경 가정을 줄여 모델의 결정성을 강화.
- **JVM 표준 zero-dependency**: `java.util.UUID` 는 JDK 표준 API. 외부 라이브러리 의존성 0.
- **직렬화 친화**: UUID 의 표준 36-char string 표현 (`xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx`) 이 `.dnote` JSON 에 그대로 저장되어 사람이 읽기 쉬움.

**factory method 사용 패턴**:

```kotlin
val newPage: PermanentPage = PermanentPage(
    id = PageId.generate(),
    pageSettings = pageSettings,
    flow = TextFlow(emptyList()))

val newParagraph: Paragraph = Paragraph(
    id = ParagraphId.generate(),
    format = ParagraphFormat.default(),
    runs = emptyList())
```

`generate()` 호출 외 경로 (예: 사용자 정의 raw String) 로 식별자를 구성하는 것은 **외부 입력 (.dnote / Import) 수용 시에만** 허용합니다 (§3.12.2).

#### 3.12.2 외부 입력 수용 정책

`.dnote` 파일 / 외부 Import 등 외부에서 들어오는 식별자의 raw 값은 **UUID 형식 강제 없이 그대로 수용**합니다. 타 시스템 / 이전 버전 / 사용자 정의 도구가 생성한 식별자와의 호환성을 유지하기 위함입니다.

- 외부 입력 시 `PageId(rawString)`, `ParagraphId(rawString)` 등 primary constructor 로 직접 wrap
- raw 값의 형식 (UUID 인지 여부 / 길이 등) 은 검증하지 않음
- 충돌 검출은 발급 시점이 아닌 Document level invariant 검증에서 보장 (I-D6: Document 안 모든 PageId / ElementId 유일). reader 가 deserialization 후 invariant 검증 단계에서 충돌 시 reject

신규 발급 (앱 안에서 새 페이지 / 새 paragraph 추가 등) 은 항상 `generate()` 를 사용하여 UUID v4 일관성을 유지합니다.

### 3.13 좌표 / 기하 타입

Domain Layer 는 `android.graphics.*` 등 플랫폼 타입에 의존하지 않습니다. 자체 EMU 좌표 타입 (`RectEMU` / `PointEMU` / `StrokePoint` / `DocumentCoordinate`) 과 Pixel 좌표 타입 (`Rectangle2D` / `Point2D`) 만 사용하며, Pixel 좌표의 `android.graphics.*` 변환 책임은 Presentation Layer (`presentation/layout/AndroidGeometryConversions.kt`) 에 있습니다.

본 절의 sub-section 은 단위 그룹 순으로 배치됩니다 — EMU (§3.13.1~§3.13.3) → Pixel (§3.13.4~§3.13.5) → Hybrid (§3.13.6) → Meta (§3.13.7).

#### 3.13.1 RectEMU

EMU 좌표계 기반 직사각형 영역. `PageElement.bounds` 등 모델의 모든 직사각형 영역 표현에 사용됩니다.

```kotlin
@Serializable
data class RectEMU(
    val left: Long,
    val top: Long,
    val right: Long,
    val bottom: Long
) {
    val width: Long       // right - left
    val height: Long      // bottom - top
    val centerX: Long     // (left + right) / 2
    val centerY: Long     // (top + bottom) / 2

    fun contains(x: Long, y: Long): Boolean    // 반열림 구간 (DOCUNOTE-163 Phase 4 Stage 11)
    fun intersects(other: RectEMU): Boolean
    fun isEmpty(): Boolean

    // 유효성 검증
    fun validate()       // 위반 시 IllegalArgumentException (Fail-Fast)
    fun isValid(): Boolean

    // 파생 연산
    fun expand(delta: Long): RectEMU
    fun intersect(other: RectEMU): RectEMU

    companion object {
        fun empty(): RectEMU
    }
}
```

| 속성 | 타입 | 의미 |
|------|------|------|
| `left` | `Long` | 좌측 경계 (EMU, Page-local 좌상단 = `(0L, 0L)` 기준) |
| `top` | `Long` | 상단 경계 (EMU) |
| `right` | `Long` | 우측 경계 (EMU) |
| `bottom` | `Long` | 하단 경계 (EMU) |
| `width` (파생) | `Long` | `right - left` |
| `height` (파생) | `Long` | `bottom - top` |
| `centerX` (파생) | `Long` | `(left + right) / 2` |
| `centerY` (파생) | `Long` | `(top + bottom) / 2` |

**좌표계**: Page-local EMU (Page 좌상단 = `(0L, 0L)` 기준).

**책임**: Page-local 사각형 표현 + **hit test SSoT** (DOCUNOTE-163 Phase 4 Stage 11 — Pixel 도메인의 `Rectangle2D.contains` 는 폐기되고 EMU 도메인의 `RectEMU.contains` 가 단일 진입점).

**유효성 검증**: `validate()` 는 다음 항목을 모두 검증합니다 — 위반 시 `IllegalArgumentException` 을 throw 하는 Fail-Fast 정책. `isValid()` 는 동일 검증을 boolean 으로 반환합니다 (복구 가능 경로용).

1. 좌표 음수 금지 (`left >= 0L && top >= 0L && right >= 0L && bottom >= 0L`)
2. 좌표 순서 (`left <= right && top <= bottom`)
3. 최대값 (`<= MAX_EMU_COORDINATE`, `domain/layout/CoordinateValidator`)

**기하 연산**:
- `contains(x, y)`: **반열림 구간** — `left <= x < right && top <= y < bottom` (DOCUNOTE-163 Phase 4 Stage 11 정합 — 인접 영역 hit test 중복 방지)
- `intersects(other)`: 다른 영역과의 교차 여부 (boundary inclusive)
- `isEmpty()`: `width <= 0 || height <= 0`
- `expand(delta)`: 상하좌우로 `delta` EMU 만큼 확장한 새 영역
- `intersect(other)`: 두 영역의 교집합 (교차하지 않으면 `empty()` 반환)

**factory**:
- `empty()`: `RectEMU(0L, 0L, 0L, 0L)`

**상세 구현 위치**: `domain/layout/model/RectEMU.kt`.

**cross-ref**: DOCUNOTE-163 Phase 1 Stage 1 (Int → Long 격상 코드 정합), DOCUNOTE-163 Phase 4 Stage 11 (`contains` 반열림 통일).

#### 3.13.2 PointEMU

EMU 좌표계의 점.

```kotlin
@Serializable
data class PointEMU(
    val x: Long,
    val y: Long
) {
    fun distanceTo(other: PointEMU): Double
    fun offset(dx: Long, dy: Long): PointEMU
    fun midpoint(other: PointEMU): PointEMU

    companion object {
        val ZERO: PointEMU       // PointEMU(0L, 0L)
    }
}
```

| 속성 | 타입 | 의미 |
|------|------|------|
| `x` | `Long` | X 좌표 (EMU) |
| `y` | `Long` | Y 좌표 (EMU) |

**좌표계**: Page-local EMU (Page 좌상단 = `(0L, 0L)` 기준).

**책임**: Page-local 점 표현. `RectEMU` 와 호환되는 점 단위 SSoT.

**기하 연산**:
- `distanceTo(other)`: 두 점의 유클리드 거리 (Double, EMU 단위)
- `offset(dx, dy)`: 오프셋 적용한 새 점
- `midpoint(other)`: 두 점의 중간점

**상호운용 확장**: `PointEMU` 는 `RectEMU` 와의 상호운용 확장을 가집니다 — `RectEMU.center`, `topLeft`, `topRight`, `bottomLeft`, `bottomRight`, `topCenter`, `bottomCenter`, `middleLeft`, `middleRight`.

**상세 구현 위치**: `domain/layout/model/PointEMU.kt`.

**cross-ref**: DOCUNOTE-163 Phase 1 Stage 1 (Int → Long 격상 코드 정합) + `StrokePoint` / `RectEMU` / `CoordinateSystem` SSoT 정합.

#### 3.13.3 StrokePoint

손글씨 스트로크 점 (필압 정보 포함). 각 터치 이벤트에서 하나의 `StrokePoint` 가 생성됩니다. Page-local EMU 좌표 + Float 필압 + Long 밀리초 timestamp 로 구성됩니다.

```kotlin
/**
 * 스트로크 포인트 (필압 정보 포함). 각 터치 이벤트에서 하나의 StrokePoint 가 생성.
 * Page-local EMU 좌표계로 저장. dnote-format-spec v2.4 §6.6.2 정합 — x / y 는 Long EMU.
 */
@Serializable
data class StrokePoint(
    val x: Long,                                      // Page-local EMU 좌표 X
    val y: Long,                                      // Page-local EMU 좌표 Y
    val pressure: Float,                              // 0.0 ~ 1.0
    val timestamp: Long = System.currentTimeMillis()  // milliseconds
) {
    /** pressure in 0.0f..1.0f 검증. */
    fun validate(): Boolean
}
```

| 속성 | 타입 | 단위 | 의미 |
|------|------|------|------|
| `x` | `Long` | EMU (Page-local) | Page-local X 좌표 (`Long.MIN_VALUE` ~ `Long.MAX_VALUE`) |
| `y` | `Long` | EMU (Page-local) | Page-local Y 좌표 |
| `pressure` | `Float` | (0.0 ~ 1.0) | 필압 (0.0 = 압력 없음, 1.0 = 최대 압력) |
| `timestamp` | `Long` | ms | 생성 시각 (`System.currentTimeMillis()` 기본) |

**좌표계**: Page-local EMU 좌표계 (Page 좌상단 = `(0L, 0L)`) — `DocumentCoordinate` (Document 전체 좌표계) 와 구분.

**책임**: `StrokeElement.points: List<StrokePoint>` 의 점 sequence 단위 SSoT — 손글씨 입력 hot path 의 단일 진입점.

**유효성 검증**: `validate()` 는 `pressure in 0.0f..1.0f` 를 검증. 좌표 자체는 별도 검증 없음 (`Long.MIN_VALUE` ~ `Long.MAX_VALUE` 전 범위 허용).

**Phase 3+ 확장 여지**: 속도 (velocity) / 터치 반경 (touchRadius) / 기울기 (tilt) 추가 가능.

**상세 구현 위치**: `domain/handwriting/model/StrokePoint.kt`.

**cross-ref**:
- DOCUNOTE-164 Iteration 1 Phase 1 Stage 1 (Int → Long 격상)
- [`.dnote v2.4`](/Docs/Specs/dnote/dnote-format-spec-v2.4) §6.6.2 (Long EMU 직렬화 정합)
- §3.9.1 `StrokeElement` 의 `points: List<StrokePoint>` 사용

#### 3.13.4 Rectangle2D

2D 화면 픽셀 좌표 직사각형 (Platform-independent). Presentation/Compose Layer 의 픽셀 표현 전용. Hit test 는 제공하지 않음 — Hit test SSoT 는 `RectEMU.contains` (EMU 도메인) 입니다.

```kotlin
/**
 * 2D 사각형 (Platform-independent). Domain Layer 픽셀 사각형 SSoT.
 * 변환 책임은 Presentation Layer (presentation/layout/AndroidGeometryConversions.kt).
 */
data class Rectangle2D(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float       // right - left
    val height: Float      // bottom - top
    val centerX: Float     // (left + right) / 2f
    val centerY: Float     // (top + bottom) / 2f
    val center: Point2D    // Point2D(centerX, centerY)

    fun isEmpty(): Boolean // width <= 0f || height <= 0f
    fun offset(dx: Float, dy: Float): Rectangle2D
    fun inset(dx: Float, dy: Float): Rectangle2D

    // DOCUNOTE-163 Phase 4 Stage 11 (UDQ-163-4 = B):
    //   contains(Float, Float) / contains(Point2D) 폐기 — Hit test SSoT 는 RectEMU.contains.

    companion object {
        val EMPTY = Rectangle2D(0f, 0f, 0f, 0f)
        // DOCUNOTE-149 Stage 1 (D9): from(RectF / Rect) 폐기 — Presentation extension 이관.
    }
}
```

| 속성 | 타입 | 단위 | 의미 |
|------|------|------|------|
| `left` | `Float` | Pixel | 왼쪽 X 좌표 (Screen pixel space) |
| `top` | `Float` | Pixel | 위쪽 Y 좌표 |
| `right` | `Float` | Pixel | 오른쪽 X 좌표 |
| `bottom` | `Float` | Pixel | 아래쪽 Y 좌표 |
| `width` (파생) | `Float` | Pixel | `right - left` |
| `height` (파생) | `Float` | Pixel | `bottom - top` |
| `centerX` (파생) | `Float` | Pixel | `(left + right) / 2f` |
| `centerY` (파생) | `Float` | Pixel | `(top + bottom) / 2f` |
| `center` (파생) | `Point2D` | Pixel | `Point2D(centerX, centerY)` |

**좌표계**: Screen pixel space (DPI 변환 후). Domain Layer 는 EMU (`RectEMU`) 가 SSoT 이며, Pixel 표현이 필요한 경계 (Renderer / Compose / SelectionState 등) 에서 `Rectangle2D` 사용.

**책임**: Presentation/Compose Layer 픽셀 사각형 표현 전용. Hit test 는 **제공하지 않음** — `RectEMU.contains` (EMU 도메인) 가 hit test SSoT.

**Platform-agnostic**: Domain Layer 위치 (`android.graphics.*` 의존 0). `android.graphics.RectF` / `Rect` 변환은 Presentation Layer extension 이 담당.

**변환 (Presentation Layer 책임)**: `presentation/layout/AndroidGeometryConversions.kt` 의 extension —
- `Rectangle2D.toAndroidRectF(): RectF`
- `RectF.toRectangle2D(): Rectangle2D`
- `Rect.toRectangle2D(): Rectangle2D`

**기하 연산**:
- `isEmpty()`: `width <= 0f || height <= 0f`
- `offset(dx, dy)`: 이동된 사각형
- `inset(dx, dy)`: 확장/축소된 사각형

**Companion factory**: `EMPTY` 만 (DOCUNOTE-149 Stage 1 에서 `from(RectF / Rect)` 폐기 — Presentation extension 이관).

**상세 구현 위치**: `domain/layout/model/Rectangle2D.kt`.

**cross-ref**:
- DOCUNOTE-149 Stage 1 (D7 / D9 — Platform-independent + Companion factory 이관)
- DOCUNOTE-163 Phase 4 Stage 11 (UDQ-163-4 = B — `contains` 폐기로 Hit test SSoT 단일화)
- `PositionCalculator.documentToScreenRect` / `calculateRect` / `calculateCursorRect` 반환 타입

#### 3.13.5 Point2D

2D 화면 픽셀 좌표 점 (Platform-independent). `PositionCalculator` 의 화면 픽셀 좌표 반환 SSoT.

```kotlin
/**
 * 2D 좌표 (Platform-independent). Domain Layer 픽셀 좌표 SSoT.
 * 변환 책임은 Presentation Layer (presentation/layout/AndroidGeometryConversions.kt).
 */
data class Point2D(
    val x: Float,
    val y: Float
) {
    fun distanceTo(other: Point2D): Float
    fun offset(dx: Float, dy: Float): Point2D

    companion object {
        val ORIGIN = Point2D(0f, 0f)
        // DOCUNOTE-149 Stage 1 (D9): from(PointF) 폐기 — Presentation extension 이관.
    }
}
```

| 속성 | 타입 | 단위 | 의미 |
|------|------|------|------|
| `x` | `Float` | Pixel | X 좌표 (Screen pixel space) |
| `y` | `Float` | Pixel | Y 좌표 |

**좌표계**: Screen pixel space (DPI 변환 후).

**책임**: `PositionCalculator` 의 픽셀 좌표 반환 SSoT — `screenToContent` / `contentToScreen` / `documentToScreenPixel` / `screenToDocumentPixel` 등. `Rectangle2D.center` 반환 타입.

**Platform-agnostic**: Domain Layer 위치 (`android.graphics.*` 의존 0). `android.graphics.PointF` 변환은 Presentation Layer extension 이 담당.

**변환 (Presentation Layer 책임)**: `presentation/layout/AndroidGeometryConversions.kt` 의 extension —
- `Point2D.toAndroidPointF(): PointF`
- `PointF.toPoint2D(): Point2D`

**기하 연산**:
- `distanceTo(other)`: 두 점 사이의 거리 (Float, 픽셀)
- `offset(dx, dy)`: 이동된 점

**Companion factory**: `ORIGIN` (0, 0) 만 (DOCUNOTE-149 Stage 1 에서 `from(PointF)` 폐기 — Presentation extension 이관).

**상세 구현 위치**: `domain/layout/model/Point2D.kt`.

**cross-ref**:
- DOCUNOTE-149 Stage 1 (D9 — Platform-independent)
- DOCUNOTE-162 (`ScreenCoordinate` 폐기 후 `Point2D` 단일화)
- `PositionCalculator` 의 다수 반환 타입
- `Rectangle2D.center` 반환 타입

#### 3.13.6 DocumentCoordinate

Document 전체 좌표계 EMU 좌표 + 소속 식별자 복합 — `PositionCalculator.screenToDocumentEMU` 의 반환 타입. 터치 좌표 → 문서 좌표 매핑 결과 SSoT (손글씨 / 도형 입력 hot path).

```kotlin
/**
 * 문서 EMU 좌표 + 소속 위치 — PositionCalculator.screenToDocumentEMU 반환 타입.
 * emuX / emuY 는 Document 전체 좌표계 (Page-local 아님). pageId / paragraphId 는 nullable.
 */
data class DocumentCoordinate(
    val pageId: PageId?,
    val paragraphId: ParagraphId?,
    val emuX: Long,
    val emuY: Long
)
```

| 속성 | 타입 | 단위 / 의미 | 설명 |
|------|------|------|------|
| `pageId` | `PageId?` | 식별자 (nullable) | 좌표가 속한 Page 의 식별자 (nullable — Document 가 비어있는 경우) |
| `paragraphId` | `ParagraphId?` | 식별자 (nullable) | 좌표가 속한 paragraph 의 식별자 (nullable — Page 안 paragraph 어디에도 hit 안 함 case) |
| `emuX` | `Long` | EMU (Document 전체 좌표계, 0-based) | Document 전체 좌표계 EMU X 좌표 |
| `emuY` | `Long` | EMU (Document 전체 좌표계) | Document 전체 좌표계 EMU Y 좌표 |

**좌표계**: **Document 전체 좌표계** (Page-local 이 **아님** — Page 좌상단 = `(0L, 0L)` 와 구분). 0 = Document 좌상단. Page 컨텍스트는 `pageId` 식별자로 명시 보유.

**책임**: `PositionCalculator.screenToDocumentEMU` 반환 타입 — 손글씨 / 도형 입력 시 터치 좌표 → 문서 좌표 매핑. `HandwritingGestureHandler` 의 Touch → `DocumentCoordinate` → `StrokePoint` cascade 의 중간 표현.

**Platform-agnostic**: Domain Layer 위치 (`android.*` / `androidx.*` 의존 0). `PageId` / `ParagraphId` value class 만 의존.

**식별자 nullability 의미**:
- `pageId == null`: Document 가 비어있어 어떤 Page 에도 매핑되지 않음
- `paragraphId == null`: Page 안에 paragraph 가 있으나 좌표가 그 어떤 paragraph 영역에도 hit 하지 않음 (Page 여백 등)

**v1 → v2 변경** (DOCUNOTE-153 Stage 5 / DOCUNOTE-163 Phase 1 Stage 4):

| 항목 | v1 | v2 (현 정의) |
|------|----|----|
| `section` 보유 | `section: Section` 인스턴스 | **폐기** (v2 Section 모델 폐기, `PageId` 가 대체) |
| `paragraph` 보유 | `paragraph: Paragraph` 인스턴스 | `ParagraphId?` (nullable) |
| EMU 좌표 | `x_EMU: Int` / `y_EMU: Int` | `emuX: Long` / `emuY: Long` (Long 격상) |

**상세 구현 위치**: `domain/layout/model/DocumentCoordinate.kt`.

**cross-ref**:
- DOCUNOTE-153 Stage 5 (Page-First v2 entity 재정의)
- DOCUNOTE-163 Phase 1 Stage 4 (`emuX` / `emuY` Int → Long 격상)
- `PositionCalculator.screenToDocumentEMU` 반환 타입
- `HandwritingGestureHandler` Touch → `DocumentCoordinate` → `StrokePoint` cascade

#### 3.13.7 좌표 단위 / 범위

본 절은 §3.13.1~§3.13.6 의 좌표 타입을 단위 / 범위 / 변환 / 좌표 원점 관점에서 단일 표로 정리합니다.

| 항목 | 값 |
|------|-----|
| 좌표 타입 (EMU) | **`Long`** (DOCUNOTE-163 Phase 1 Stage 1 격상) — `RectEMU` / `PointEMU` / `StrokePoint` / `DocumentCoordinate` |
| 좌표 타입 (Pixel) | `Float` — `Rectangle2D` / `Point2D` |
| 좌표 범위 (Long) | `Long.MIN_VALUE` ~ `Long.MAX_VALUE` (StrokePoint 전 범위 허용. `RectEMU` 는 `validate()` 로 `[0, MAX_EMU_COORDINATE]` 제한) |
| 좌표 범위 (Float) | `Float.MIN_VALUE` ~ `Float.MAX_VALUE` (Screen pixel space — 비음수 권장, 강제 검증 없음) |
| 변환 상수 | `EMU_PER_INCH = 914,400`, `EMU_PER_CM = 360,000` (`domain/layout/CoordinateSystem`) |
| 변환 함수 | `CoordinateSystem.emuToPixel(emu: Long, dpi: Float): Float`, `CoordinateSystem.pixelToEMU(pixel: Float, dpi: Float): Long`, `CoordinateSystem.pointToEMU(point: Float): Long` 등 |
| 최대 좌표 (EMU) | `MAX_EMU_COORDINATE` (`domain/layout/CoordinateValidator`, Long 정합) |
| 좌표 원점 (Page-local EMU) | Page 좌상단 = `(0L, 0L)` — `RectEMU` / `PointEMU` / `StrokePoint` |
| 좌표 원점 (Document 전체 EMU) | Document 좌상단 = `(0L, 0L)` — `DocumentCoordinate` (Page-local 과 구분) |
| 좌표 원점 (Screen Pixel) | Screen 좌상단 = `(0f, 0f)` — `Rectangle2D` / `Point2D` |

**3 좌표계 요약**:

1. **Page-local EMU** (`Long`) — `RectEMU` / `PointEMU` / `StrokePoint` — Page 좌상단 = `(0L, 0L)`
2. **Document 전체 EMU** (`Long`) — `DocumentCoordinate` — Document 좌상단 = `(0L, 0L)`, Page 컨텍스트는 `pageId` 식별자로 보유
3. **Screen Pixel** (`Float`) — `Rectangle2D` / `Point2D` — Screen 좌상단 = `(0f, 0f)`, DPI 변환 후

**상세 구현 위치**:

- EMU (Page-local): `domain/layout/model/RectEMU.kt`, `domain/layout/model/PointEMU.kt`, `domain/handwriting/model/StrokePoint.kt`
- EMU (Document 전체) + 식별자 복합: `domain/layout/model/DocumentCoordinate.kt`
- Pixel: `domain/layout/model/Rectangle2D.kt`, `domain/layout/model/Point2D.kt`
- 변환 상수 SSoT: `domain/layout/CoordinateSystem`
- 검증: `domain/layout/CoordinateValidator`
- Presentation 변환: `presentation/layout/AndroidGeometryConversions.kt`

---

## 4. Permanent-scoped TextFlow

### 4.1 개념

- **TextFlow 는 PermanentPage 에 종속**합니다. 각 PermanentPage 가 자기 흐름을 직접 소유합니다.
- **EphemeralPage 는 부모 PermanentPage 의 흐름의 viewport** 입니다. 자기 흐름을 보유하지 않으며, `flowRange` 로 부모 흐름의 paragraph 인덱스 범위를 가리킵니다.
- **PermanentPage 들 간 텍스트 흐름은 격리**됩니다. 한 PermanentPage 안의 Backspace / Delete / Insert / 서식 변경 등 편집 작업의 영향 범위는 그 PermanentPage 의 `flow` 와 자식 EphemeralPage 들로 한정됩니다.

### 4.2 격상 (Promotion) — EphemeralPage → PermanentPage

EphemeralPage `E` 의 `overlays` 에 비텍스트 PageElement (StrokeElement / ShapeElement / ImageElement) 가 추가되면 격상 트리거가 발동합니다. EphemeralPage 의 `overlays.isEmpty()` invariant (I-EP1) 를 유지하기 위해 EphemeralPage 를 새 PermanentPage 로 전환합니다.

`P` 를 `E` 의 부모 PermanentPage 라고 할 때, 다음 6-step 알고리즘으로 모델 상태가 전이됩니다. `E.flowRange` 가 paragraph 경계로 정렬되지 않은 char range (paragraph 한 페이지 초과 케이스) 인 경우 Step 1 에서 paragraph split 이 함께 수행됩니다.

1. **char range 추출 + paragraph split**: `E.flowRange` 의 char-level 범위가 가리키는 paragraph 의 부분을 추출합니다.
   - `E.flowRange.startCharInPara` 가 0 이 아니면 `P.flow.paragraphs[E.flowRange.startParaIndex]` 를 두 paragraph 로 split: 앞 부분 (P 잔존, 새 ParagraphId 발급) + 뒤 부분 (`E'` 로 이동, 새 ParagraphId 발급).
   - `E.flowRange.endCharInPara` 가 0 이 아니면 `P.flow.paragraphs[E.flowRange.endParaIndex]` 를 두 paragraph 로 split: 앞 부분 (`E'` 로 이동, 새 ParagraphId 발급) + 뒤 부분 (P 잔존, 새 ParagraphId 발급).
   - 두 split 이 동일 paragraph 에 대해 발생할 수도 있으며 (paragraph 중간의 한 char range), 이 경우 paragraph 가 세 부분으로 split 됩니다 (앞 = P 잔존, 가운데 = `E'`, 뒤 = P 잔존).
   - `flowRange` 가 paragraph 경계로 자연 정렬된 정상 케이스 (`startCharInPara == 0`, `endCharInPara == 0`) 에서는 split 단계가 생략되고 paragraph 통째 추출만 수행됩니다.

2. **자식 식별 + flowRange 평행 이동 변환**: `P.ephemeralPageIds` 에서 `E` 다음 위치의 자식 EphemeralPage 들을 식별합니다. 각 자식의 `flowRange` 를 (절대 `P` 인덱스) 기준에서 (새 `E'` 기준 상대 인덱스) 로 평행 이동 변환합니다. 평행 이동량은 Step 1 의 split 결과를 반영한 paragraph 인덱스 차이입니다 (자식의 char offset 부분 `startCharInPara` / `endCharInPara` 는 paragraph 인스턴스 자체가 보존되는 한 그대로 유지).

3. **새 PermanentPage `E'` 생성**:
   - `id = E.id` (참조 안정성, PageId 승계)
   - `flow = TextFlow(Step 1 에서 추출한 paragraph 들)`
   - `pageSettings = E.pageSettings` (이미 부모 사본이었으므로 그대로 승계)
   - `overlays = E.overlays + 격상 트리거 element`
   - `ephemeralPageIds = ` (Step 4 에서 채움)

4. **자식 이동**: Step 2 에서 식별한 자식 EphemeralPage 들을 `E'` 의 자식으로 이동합니다. `E'.ephemeralPageIds` = 그 자식들의 `id` list.

5. **부모 `P` 갱신**:
   - `P.ephemeralPageIds`: `E` 와 그 이후 자식 EphemeralPage 들 제거
   - `P.flow.paragraphs`: Step 1 의 paragraph split 결과 P 가 보유해야 할 paragraph 들만 잔존 (split 의 앞 부분 + 추출 영역 이전 paragraph 들). `E` 와 그 이후 자식들이 차지하던 paragraph 들 제거.

6. **Document 갱신**: `Document.pages` 에서 `E` 인스턴스를 제거한 자리에 `E'` 인스턴스를 삽입합니다. 이동된 자식들의 위치는 그대로 유지됩니다 (I-D4 만족).

격상 결과: 부모 `P` 와 새 `E'` 는 paragraph 인스턴스를 공유하지 않으며 (I-FP1, SSoT), 두 PermanentPage 의 흐름은 완전히 격리됩니다. paragraph split 으로 새로 발급된 ParagraphId 는 Document 차원 유일성 (I-D7) 을 만족합니다.

### 4.3 자동 생성 (Auto-Creation) — EphemeralPage 생성

PermanentPage `P` 의 `flow.paragraphs` 가 `P` 의 boundary (페이지 콘텐츠 영역) 를 초과하면, LayoutEngine 이 EphemeralPage 를 자동 생성합니다. 새 EphemeralPage `E` 는:

- 새 `PageId` 발급
- `pageSettings = P.pageSettings` 사본
- `overlays = emptyList()`
- `flowRange = ` 초과 영역의 char-level 범위 `(startParaIndex, startCharInPara, endParaIndex, endCharInPara)`

paragraph 가 단일 페이지 안에 들어가는 정상 케이스에서는 `flowRange` 가 paragraph 경계로 정렬됩니다 (`startCharInPara == 0`, `endCharInPara == 0`). paragraph 한 페이지 초과 케이스에서는 `flowRange` 가 줄 분할 위치의 char offset 을 가리킵니다.

`P.ephemeralPageIds` 에 `E.id` 가 추가되며, `Document.pages` 에 `P` 의 마지막 자식 다음 위치 (또는 `P` 의 직후 위치, 자식이 없을 때) 에 `E` 가 삽입됩니다.

LayoutEngine 의 boundary 검출 / 생성 시점 / 분할 정책은 별도 명세 영역입니다.

### 4.4 자동 소멸 (Auto-Disposal) — EphemeralPage 제거

EphemeralPage `E` 의 `flowRange` 가 빈 범위 (`(startParaIndex, startCharInPara) == (endParaIndex, endCharInPara)`) 가 되어 더 이상 char range 를 보유하지 않으면, LayoutEngine 이 `E` 를 자동 제거합니다.

- `Document.pages` 에서 `E` 제거
- 부모 `P.ephemeralPageIds` 에서 `E.id` 제거
- 후속 자식 EphemeralPage 들의 `flowRange` 는 그대로 유지 (paragraph 인덱스 / char offset 자체는 `P.flow.paragraphs` 에 변동 없음)

자동 소멸은 LayoutEngine 의 책임이며, 모델은 결과 상태만 표현합니다.

---

## 5. Invariants

본 절은 모델이 정적으로 보장해야 하는 invariant 를 정의합니다. 위반 시 모델 상태는 illegal 입니다.

### 5.1 Document level

| ID | Invariant |
|----|-----------|
| **I-D1** | `pages` 는 비어있을 수 있다 (빈 문서 허용) |
| **I-D2** | `pages.first()` 는 항상 PermanentPage (EphemeralPage 단독으로 시작 금지) |
| **I-D3** | 모든 EphemeralPage 는 정확히 1 개의 PermanentPage 의 `ephemeralPageIds` 에 등록되어 있음 (orphan 금지, 단일 부모) |
| **I-D4** | PermanentPage `P` 의 `ephemeralPageIds` 순서는 `Document.pages` 순서와 일치 (`P` 직후에 자식 EphemeralPage 들이 그 순서로 연속 배치) |
| **I-D5** | PermanentPage 의 `ephemeralPageIds` 안 PageId 중복 없음 |
| **I-D6** | Document 안 모든 PageId / ElementId 유일 |
| **I-D7** | Document 안 모든 ParagraphId 유일 (어느 PermanentPage 의 어느 paragraph 인지 식별자만으로 결정) |
| **I-D8** | Document 안 모든 RunId 유일 (어느 paragraph 의 어느 run 인지 식별자만으로 결정) |

### 5.2 Page level (공통)

| ID | Invariant |
|----|-----------|
| **I-P1** | `id` 유일 |
| **I-P2** | `pageSettings` 유효 (`margins` 의 합이 `pageSize` 안에 fit) |
| **I-P3** | `overlays` 의 element id 유일 + `zOrder` 정의됨 |
| **I-P4** | `overlays` 의 `bounds` 는 페이지 boundary 와 부분 교차 또는 포함 |

### 5.3 PermanentPage 전용

| ID | Invariant |
|----|-----------|
| **I-PP1** | `flow` 항상 존재 (빈 흐름이라도 보유, nullable 아님) |
| **I-PP2** | `ephemeralPageIds` 의 모든 PageId 는 `Document.pages` 안 EphemeralPage 인스턴스에 대응 |
| **I-PP3** | 자기 `flow.paragraphs` 와 자식 EphemeralPage 들의 `flowRange` 가 가리키는 char range 들이 정확히 합쳐져, PermanentPage 가 보여주는 텍스트 + 자식 viewport 들을 모두 cover |
| **I-PP4** | 자식 EphemeralPage 들의 `flowRange` 는 char-level 순서대로 정렬, 겹침 없음, gap 없음 — 인접 EphemeralPage 의 `(endParaIndex, endCharInPara)` == 다음 EphemeralPage 의 `(startParaIndex, startCharInPara)` |

### 5.4 EphemeralPage 전용

| ID | Invariant |
|----|-----------|
| **I-EP1** | `overlays.isEmpty()` — 비텍스트 PageElement 추가 시 격상 트리거 (§4.2) |
| **I-EP2** | `pageSettings` 는 부모 PermanentPage 의 `pageSettings` 사본 (snapshot, 불변) |
| **I-EP3** | `flowRange` 의 `(startParaIndex, startCharInPara) <= (endParaIndex, endCharInPara)` 사전적 비교. 빈 범위 (`==`) 허용. primary constructor 의 `init` 블록에서 검증 |
| **I-EP4** | `flowRange` 의 char range 가 부모 `PermanentPage.flow.paragraphs` 안 유효 — `endParaIndex <= flow.paragraphs.size` 이며, `endParaIndex < flow.paragraphs.size` 인 경우 `endCharInPara <= flow.paragraphs[endParaIndex].textLength`, `endParaIndex == flow.paragraphs.size` 인 경우 `endCharInPara == 0`. 동일 패턴 start (`startParaIndex < flow.paragraphs.size` 인 경우 `startCharInPara <= flow.paragraphs[startParaIndex].textLength`, `startParaIndex == flow.paragraphs.size` 인 경우 `startCharInPara == 0`) |

### 5.5 TextFlow 전용

| ID | Invariant |
|----|-----------|
| **I-TF1** | 각 TextFlow 인스턴스는 정확히 하나의 PermanentPage 에만 owned (공유 금지) |
| **I-TF2** | `paragraphs` 는 비어있을 수 있다 (빈 흐름) |
| **I-TF3** | `paragraphs` 안 ParagraphId 유일 |
| **I-TF4** | 각 Paragraph 인스턴스는 정확히 하나의 TextFlow 의 `paragraphs` 안에만 등장 (객체 동일성 — IdentityHashMap 기반 검증). 동일 paragraph 인스턴스가 두 TextFlow 또는 동일 TextFlow 의 다른 위치에 동시 등장 금지 |

### 5.6 Paragraph 전용

| ID | Invariant |
|----|-----------|
| **I-PA1** | `runs` 는 비어있을 수 있다 |
| **I-PA2** | `runs` 안 RunId 유일 |
| **I-PA3** | `format` 유효 (alignment 값 enum 안 등) |

### 5.7 Run 전용

| ID | Invariant |
|----|-----------|
| **I-R1** | `text` 는 빈 문자열 가능 |
| **I-R2** | `format` 유효 |

### 5.8 PageElement 전용

| ID | Invariant |
|----|-----------|
| **I-PE1** | `bounds.width > 0 && bounds.height > 0` |
| **I-PE2** | `zOrder` 는 동일 Page overlay 안 unique 또는 stable tiebreaker 정책 (모델 차원에서 unique 강제는 아님 — 렌더 결정성은 Renderer 책임) |

### 5.9 Promotion / Flow Separation

| ID | Invariant |
|----|-----------|
| **I-FP1** | 격상 = 흐름 분리. 부모 `P.flow` 와 새 `E'.flow` 는 paragraph 인스턴스를 공유하지 않음 (SSoT) |
| **I-FP2** | 격상 시 자식 EphemeralPage 이동 + `flowRange` 재인덱싱 (§4.2 의 6-step 알고리즘) |
| **I-FP3** | 격상 시 PageId 승계 (참조 안정성: `E.id == E'.id`) |
| **I-FP4** | 격상 시 PageSettings 사본 (snapshot, 부모와 분리 — 격상 후 부모의 PageSettings 변경이 `E'` 에 전파되지 않음) |
| **I-FP5** | PermanentPage 들 간 흐름 격리 (I-TF1 로 자연 보장) |

---

## 6. 책임 분배

본 명세가 정의하는 모델은 정적 구조와 invariant 의미만 책임집니다. 동적 동작은 다음 모듈로 위임됩니다.

| 모듈 | 책임 | 본 명세 범위 |
|------|------|:---:|
| **모델 (Domain Model)** | 정적 클래스 구조 / 식별자 / 좌표 타입 / invariant 정적 검증 / 격상 알고리즘의 의미 명세 | O |
| **LayoutEngine** | TextFlow boundary 검출 (줄 단위) / EphemeralPage 자동 생성 (§4.3) / `flowRange` 갱신 / Reflow / 격상 시 char range 단위 paragraph split (paragraph A → A1 + A2, 새 ParagraphId 발급) / 자식 재인덱싱 atomicity | X |
| **Editor** | 격상 트리거 detection / 격상 호출 (인스턴스 교체) / Backspace 영향 범위 강제 / cursor / selection 위치 보존 | X |
| **Renderer** | PermanentPage.flow + EphemeralPage.flowRange 결합 시각화 / `overlays` 합성 (zOrder 적용) | X |
| **Serializer** | sealed class `@Serializable` 직렬화 + `@SerialName("permanent")` / `@SerialName("ephemeral")` discriminator | X |

---

## 7. 본 명세의 범위

본 문서는 **Domain Model 정적 구조**만 명세합니다. 다음은 별도 명세 영역으로, 향후 작성 예정입니다.

- **LayoutEngine 알고리즘 명세**: boundary 검출 / EphemeralPage 자동 생성 정책 / Reflow 알고리즘 / 격상 시 자식 재인덱싱 atomicity 보장
- **Editor 호출 패턴 명세**: 격상 트리거 detection 시점 / 인스턴스 교체 프로토콜 / cursor 위치 보존 / Backspace 영향 범위 강제
- **RenderingPipeline 합성 알고리즘 명세**: PermanentPage.flow + EphemeralPage.flowRange 결합 렌더링 / overlays zOrder 합성
- **`.dnote` schema 직렬화 형식 명세**: sealed class discriminator 정책 / 식별자 raw 값 형식 / forward compatibility 정책 — `.dnote` v1.x 와의 호환성은 별도 spec
- **테스트 전략 명세**: invariant 정적 검증 / 격상 알고리즘 단위 테스트 / 시각 회귀

---

## 8. 참고

### 8.1 관련 코드 위치

| 모듈 | 절대 경로 |
|------|-----------|
| Domain document model | `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/domain/document/model/` |
| Domain layout model (좌표 / PageSettings 컴포넌트) | `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/domain/layout/model/` |
| 좌표 변환 SSoT | `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/domain/layout/CoordinateSystem.kt` |

본 명세의 클래스 시그니처는 Page-First 도메인 모델 도입 시점의 목표 설계입니다. 현행 코드는 Document → Section → Paragraph → ParagraphElement 계층이며, 본 명세가 정의하는 Page-First 모델로의 마이그레이션은 별도 작업 영역입니다.

### 8.2 관련 명세

- [`.dnote` File Format Specification v2.5](/Docs/Specs/dnote/dnote-format-spec-v2.5) — `referenceKey` 형식, media 파트 명명 규칙

---

**문서 종료**
