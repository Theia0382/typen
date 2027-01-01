# Domain Model Spec

## 메타데이터

| 항목 | 내용 |
|------|------|
| Date | 2026-09-02 |
| Status | Stable |
| Scope | Domain Model 정적 구조 (클래스 / 시그니처 / invariant / 책임 분배) |
| Bounded Context | 문서 모델의 정적 구조·invariant 를 정의하는 경계 (`document` 루트와 하위 모듈 `document/model`) |
| Related | [.typen 형식 Spec](../file-format/file-format-spec.md) |

---

## 0. 표기 규약

- 본 문서의 의사코드·타입 표기는 추상 표기이며, 실제 Kotlin 시그니처·문법을 전제하지 않는다. 실 시그니처의 정본은 각 절의 코드 대응 앵커가 가리키는 코드다.
- 모든 절 제목에는 등급을 표기한다. 무표기 절은 금지된다.
  - **[계약]** — 코드와의 일치가 실측 검증된 규범. 코드 대응 앵커 필수. 문서-코드 게이트의 강제 검사 대상이며, 구현·재구현의 근거로 인용할 수 있다.
  - **[목표 설계]** — 설계 의도. 코드와 일치하지 않을 수 있으며, 구현 근거로 인용해서는 안 된다.
  - **[위임]** — 정본을 타 문서로 넘기거나 참조 목록만 담는 절. 자체 규범을 갖지 않는다.
- 절 번호는 개정 간 안정 유지한다. 재배열·번호 재사용 금지, 신설 절은 말미 추가. (코드 KDoc 의 무버전 인용 "Domain Model Spec §N" 이 성립하기 위한 전제)
- 본 문서가 정의하는 모델 invariant ID(`I-D…` / `I-P…` / `I-PP…` / `I-EP…` / `I-TF…` / `I-PA…` / `I-R…` / `I-PE…` / `I-FP…` / `I-BK…` / `I-SP…` / `I-LOD…`, §5)는 문서 이력 전체에서 전역 유일하다. 의미가 바뀌면 재정의하지 않고 새 ID 를 부여한다.
- 타 모듈의 책임을 서술하지 않는다. 책임 분배의 정본은 [Overview](../../Overview.md) 의 모듈 지도이며, 본 문서는 자기 모듈의 의존 관계를 §10.2 Outbound 로만 표현한다.
- 코드 대응 앵커는 심볼 기반 (`{경로.kt:심볼}`) 으로 적고 라인 번호는 적지 않는다. 경로는 코드 저장소 루트 기준이다.

---

## 1. Overview [목표 설계]

### 1.1 목적 [목표 설계]

Typen 의 **Domain Model 정적 구조**를 정의합니다. 본 명세는 Domain Layer 의 클래스 / 인터페이스 시그니처, 식별자 / 좌표 / 기하 타입, 모델 invariant, 그리고 모델이 LayoutEngine / Editor / Renderer / Serializer 에 위임하는 책임 경계를 다룹니다.

본 명세는 정적 구조에 한정합니다. 다음은 별도 명세 영역입니다 (§7 참조).

- LayoutEngine 알고리즘 (boundary 검출, 자동 EphemeralPage 생성, Reflow, 자식 재인덱싱 atomicity)
- Editor 호출 패턴 (격상 트리거 detection, 인스턴스 교체, cursor / selection 보존, Backspace 영향 범위 강제)
- RenderingPipeline 합성 알고리즘
- `.typen` 직렬화 형식 (스키마 + `@SerialName` discriminator 정책)
- 테스트 전략 — [테스트 전략](../../QA/테스트전략.md)

### 1.2 1차 시민 (First-Class Citizens) [목표 설계]

- **Page**: 문서 조직의 1차 단위. PermanentPage 와 EphemeralPage 의 sealed class 분기로 정적 분류.
- **PermanentPage**: 자기 텍스트 흐름 (`TextFlow`) 과 자유 배치 overlay 를 모두 보유하는 문서의 anchor 페이지.
- **EphemeralPage**: 자기 흐름을 보유하지 않고, 부모 PermanentPage 의 흐름의 paragraph 범위 viewport 만 가리키는 자동 생성 페이지.
- **TextFlow**: 단일 PermanentPage 에 종속되는 텍스트 흐름. PermanentPage 들 간 흐름은 격리됨 (Permanent-scoped TextFlow).

### 1.3 핵심 설계 원칙 [목표 설계]

- **Permanent-scoped TextFlow**: 텍스트 흐름은 PermanentPage 단위로 격리. PermanentPage 간 텍스트 영향 없음. EphemeralPage 는 부모 흐름의 viewport.
- **Sealed class 분기**: Page 의 분류는 `sealed class Page` + `PermanentPage` / `EphemeralPage` 로 표현. **enum 으로 분류 표현하지 않음**. 직렬화 discriminator 는 `@Serializable` + `@SerialName("permanent")` / `@SerialName("ephemeral")` 자동 생성.
- **단방향 부모→자식 참조**: Page → 자식 EphemeralPage 는 `PageId` 기반 단방향. 자식 → 부모 참조 미보유. 부모 도출이 필요하면 호출자가 컨텍스트 명시 인자로 전달.
- **Domain Layer 순수성**: Domain Layer 는 `android.graphics.*` 등 플랫폼 타입에 의존하지 않음. 자체 EMU 좌표 타입 (`RectEMU` / `PointEMU` / `StrokePoint`, §3.13.1 / §3.13.2 / §3.13.3) 과 Pixel 좌표 타입 (`RectPx` / `PointPx`, §3.13.4 / §3.13.5 — 코드 소재는 화면 기하 모듈 `viewport`) 만 사용. 길이는 단위마다 값 타입 `Emu` · `Px` · `Pt`(§3.13.6)이고, EMU ↔ Pixel 변환 책임은 Layout 모듈의 `app/src/main/java/com/starpiece/typen/document/Length.kt:Emu` · `:Px` · `:Pt` 의 환산 멤버(스칼라 · 길이 환산) · `app/src/main/java/com/starpiece/typen/viewport/PointPx.kt:fromPageLocal`(page-local 점 · 사각형을 page 원점 위 content px 로 놓는 위치 합성) 와 `app/src/main/java/com/starpiece/typen/core/rendering/AndroidGeometryConversions.kt` 에 위임.
- **EMU 단위**: 모든 좌표 / 기하 값은 ISO/IEC 29500 EMU 단위 (`914,400 EMU = 1 inch`).
- **식별자 = value class**: 모든 ID 는 `@JvmInline value class` 로 컴파일 타임 typing 강화 + 런타임 box 비용 0.

### 1.4 좌표계 / 단위 [계약]

본 표는 모델이 보유하는 좌표 값의 단위·원점만 다룹니다 — page-local ↔ TextBlock-local ↔ … 의 전체 좌표 공간 체인 정본은 [Renderer Spec](../renderer/renderer-spec.md) §1.5·§8.5 입니다.

| 항목 | 단위 | 비고 |
|------|------|------|
| Page-local 좌표 원점 | EMU (`Emu`) | Page 좌상단 = `(0, 0)` (§3.13.1 RectEMU / §3.13.2 PointEMU / §3.13.3 StrokePoint) |
| `PageElement.bounds` | EMU (Page-local, `Emu` 성분) | Page 좌상단 기준 절대 좌표 |
| TextBlock-local EMU (LayoutEngine 산출) | EMU (`Emu`) | `PageTextSlice.topYInContent` — contentArea 좌상단 원점. 정의 정본은 [Overview](../../Overview.md) §5.6, page-local 과의 가산 규칙 정본은 [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §1.4 (`app/src/main/java/com/starpiece/typen/document/PageTextSlice.kt:PageTextSlice`) |
| Screen 픽셀 좌표 (`RectPx` / `PointPx`) | Pixel (`Px` 성분) | Screen 좌상단 = `(0, 0)` — 화면 기하 모듈 `viewport` 소재, §3.13.4 / §3.13.5 가 정의 정본 |
| 길이 값 타입 · 변환 상수 SSoT | `app/src/main/java/com/starpiece/typen/document/Length.kt:Emu` · `:Px` · `:Pt` | `Emu.PER_INCH: Int = 914,400`, `Emu.PER_CM: Int = 360,000`, `Emu.PER_MM: Int = 36,000`, `Emu.PER_PT: Int = 12,700`, `Pt.PER_INCH: Float = 72` (§3.13.6) |

---

## 2. Class Diagram [목표 설계]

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

    class StrokeElement {
        +StrokeBodyKey body
        +StrokeLod lod
    }
    class ShapeElement
    class ImageElement {
        +MediaBodyKey body
        +ImageLod lod
    }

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

## 3. Class Specifications [위임]

본 절의 규범은 하위 절(§3.1~§3.13)이 소유합니다 — 컨테이너 절 자체는 자체 규범을 갖지 않으며, 하위 절의 등급이 혼재하므로 컨테이너에는 등급을 승계하지 않습니다.

### 3.1 Document [계약]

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

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/model/Document.kt:Document`

### 3.2 Page (sealed class) [계약]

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

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/model/Page.kt:Page`

### 3.3 PermanentPage [계약]

자기 `TextFlow` 와 자유 배치 overlay 를 모두 보유하는 문서의 anchor 페이지.

```kotlin
@SerialName("permanent")
class PermanentPage(
    override val id: PageId,
    override val pageSettings: PageSettings,
    override val overlays: List<PageElement>,
    val flow: TextFlow,
    val ephemeralPageIds: List<PageId> = emptyList()
) : Page()
```

| 속성 | 타입 | 의미 |
|------|------|------|
| `overlays` | `List<PageElement>` | 자유 배치 element (텍스트 흐름과 무관) |
| `flow` | `TextFlow` | 자기 텍스트 흐름. **항상 존재** (빈 흐름이라도 보유, nullable 아님) |
| `ephemeralPageIds` | `List<PageId>` | 부모→자식 단방향 PageId 참조. 흐름 sequence 순서로 정렬 |

`flow.paragraphs` 가 PermanentPage 의 boundary 를 초과하면 LayoutEngine 이 EphemeralPage 를 자동 생성하고 `ephemeralPageIds` 에 등록합니다 (§4.3).

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/model/PermanentPage.kt:PermanentPage`

### 3.4 EphemeralPage [계약]

자기 흐름을 보유하지 않고, 부모 PermanentPage 의 흐름의 paragraph 범위 viewport 만 가리키는 자동 생성 페이지.

```kotlin
@SerialName("ephemeral")
class EphemeralPage(
    override val id: PageId,
    override val pageSettings: PageSettings,
    override val overlays: List<PageElement>,
    val flowRange: FlowRange
) : Page()
```

| 속성 | 타입 | 의미 |
|------|------|------|
| `pageSettings` | `PageSettings` | 부모 PermanentPage 의 `pageSettings` 사본 (snapshot, 불변) |
| `overlays` | `List<PageElement>` | **invariant: emptyList** — 비텍스트 PageElement 가 추가되면 격상 트리거 발동 (§4.2) |
| `flowRange` | `FlowRange` | 부모 PermanentPage 의 `flow.paragraphs` 의 char-level `[(startParaIndex, startCharInPara), (endParaIndex, endCharInPara))` 범위 |

EphemeralPage 는 자기 흐름 (`TextFlow`) 을 보유하지 않습니다. `flowRange` 는 부모 PermanentPage 의 `flow.paragraphs` 안에서 이 인스턴스가 가리키는 char-level 범위를 정의하지만, **표시 시 그대로 소비되는 값이 아닙니다** — 실제로 그려지는 line 범위는 [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §13.5 의 `computePageTextSlice` 가 `flowRange` 를 소비 엔진의 line 격자로 스냅해 산출합니다 (지위는 §3.6 참조).

paragraph 가 단일 페이지 안에 들어가는 정상 케이스에서는 `flowRange` 가 paragraph 경계 (`startCharInPara == 0`, `endCharInPara == 0`, `endParaIndex` 가 paragraph 의 시작) 로 자연 정렬되어 paragraph 통째 단위 viewport 로 동작합니다. paragraph 한 페이지 초과 케이스에서는 `flowRange` 가 paragraph 안의 줄 단위 char 위치를 가리켜 paragraph 의 일부 char range 만 viewport 로 노출합니다 (paragraph split 은 §6 의 격상 시점에 LayoutEngine 이 발급).

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/model/EphemeralPage.kt:EphemeralPage`

### 3.5 TextFlow [계약]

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

EphemeralPage 는 자기 TextFlow 를 보유하지 않습니다. 부모 PermanentPage.flow 의 paragraph 안에서 char-level 범위를 `flowRange` 로 가리키는 viewport 이며, 실제 표시 line 범위는 소비 시점에 `computePageTextSlice` 가 이 격자를 소비 엔진의 line 경계로 스냅해 산출합니다 (§3.6).

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/model/TextFlow.kt:TextFlow`

### 3.6 FlowRange [계약]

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

**지위 — 표시 경계의 정본이 아니라 파생 힌트**: `flowRange` 는 그것을 만든 엔진의 line 격자를 기준으로 절단된 측정 산출물입니다. 매체 export(PDF·썸네일)와 화면 로드 진입점은 소비 시점에 자기 엔진으로 문서를 재-layout 해 그 산출을 렌더·install 대상으로 채택하며(각 진입점의 결선은 export/library/UI 조립 모듈 소관 — 본 명세 범위 밖), 저장된 `flowRange` 를 그대로 들고 있는 경로(외래 격자로 절단된 문서, 또는 재-layout 을 아직 거치지 않은 상태)에서도 실제 표시 line 범위는 [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §13.5 의 `computePageTextSlice` 가 `flowRange` 를 소비 엔진의 line 경계로 스냅해 산출합니다. 즉 `flowRange` 는 **cold 매체·로드 경로에서 재-layout 으로 대체되는 파생 힌트**이며, 표시 경계의 정본이 아닙니다 ([ADR-0038](../../Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅.md)). wire 직렬화 형식과 `(startParaIndex, startCharInPara, endParaIndex, endCharInPara)` 필드 자체는 이 지위와 독립이며, [typen Spec](../file-format/file-format-spec.md) W-7~W-9 의 wellformedness 검증(사전적 비교·부모 char range 유효성·인접 자식 간 정렬)은 저장 시점의 내부 정합만 다룹니다.

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/model/FlowRange.kt:FlowRange`

### 3.7 Paragraph [계약]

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

**블록 수식 문단** — 표시 형식이 블록인 수식 Run 하나만 담은 단락이다(I-PA4, [ADR-0281](../../Decisions/ADR-0281-수식은텍스트흐름안의원자이고인라인은대체문자1자블록은수식하나의문단이며수식끼리독립이다.md)). 텍스트 흐름 안의 독립 줄 수식이며, 다른 단락처럼 단락 서식(정렬 · 줄 간격)을 갖고 본문 흐름 · 페이지 넘김을 따른다. 판정은 `isBlockFormula()`(Run 이 블록 수식 Run 하나뿐) 한 곳이다. 그 단락을 만들고 잇는 편집 규칙(넣는 자리 · 안의 입력 · 나누기 · 병합 · 서식)은 [editor Spec](../editor/editor-spec.md) §36 · [ADR-0288](../../Decisions/ADR-0288-블록수식문단은커서자리에넣고안의입력은이웃새문단으로보내며경계병합은빈쪽만지우고서식은넣은자리서식에서가운데정렬로둔다.md) 이 소유한다.

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/model/Paragraph.kt:Paragraph` · `app/src/main/java/com/starpiece/typen/document/model/Paragraph.kt:isBlockFormula`

### 3.8 Run [계약]

단일 서식 (`TextFormat`) 으로 일관된 텍스트 조각 — 또는 수식 하나.

```kotlin
class Run(
    val id: RunId,
    val text: String,
    val format: TextFormat,
    val formula: FormulaPiece?   // 수식 Run 이면 수식 조각, 텍스트 Run 이면 null
)

data class FormulaPiece(
    val source: String,          // typst 수식 소스
    val display: FormulaDisplay, // INLINE / BLOCK
    val layout: FormulaLayout?   // 저장된 조판 결과 — 없으면 null
)
```

| 속성 | 타입 | 의미 |
|------|------|------|
| `id` | `RunId` | Run 식별자 (Document 안 유일 — I-D8) |
| `text` | `String` | 텍스트 내용 (빈 문자열 허용 — 빈 문단의 문자 서식 carrier 로 쓰이며 `.typen` 에 그대로 실린다. 문단당 최대 1개, 비어있지 않은 문단에서는 차기 삽입 시 정리된다) |
| `format` | `TextFormat` | bold / italic / underline / strikethrough / color / fontFamily / fontSize 등. 승계 원천이 없는 낙하값의 SSoT 는 `TextFormat.DOCUMENT_DEFAULT` (12pt, [Overview §5.2](../../Overview.md) 지정) 다 |
| `formula` | `FormulaPiece?` | 수식 조각 — 있으면 수식 Run 이고 `text` 는 개체 대체 문자(U+FFFC) 1 자다(I-R3). 생성자의 필수 인자라 Run 을 다시 만드는 모든 자리가 값을 정한다(텍스트 Run 만 만드는 테스트 전용 생성자는 main 에서 쓰면 컴파일 오류) |

RunId 는 Document 차원에서 유일하므로 (I-D8) 어느 paragraph 의 어느 run 인지를 식별자만으로 결정할 수 있습니다 (ParagraphId 와 동일한 Document-level 유일성 패턴, I-D7 / I-D6 와 일관).

carrier 용도(빈 문단의 문자 서식 운반체)와 그 승계·정리 규칙의 계약은 [editor Spec §20](../editor/editor-spec.md) 이 소유하며, 여기서는 `text` 필드가 그 용도를 수용한다는 사실만 명시한다.

**수식 Run** — 수식은 문단 텍스트 안의 원자 1 자다([ADR-0281](../../Decisions/ADR-0281-수식은텍스트흐름안의원자이고인라인은대체문자1자블록은수식하나의문단이며수식끼리독립이다.md)). 수식인지는 `formula` 필드만으로 정한다 — 텍스트 Run 의 `text` 에 U+FFFC 가 있어도 그 글자는 수식이 아니다. 표시 형식이 인라인이면 단락 안 글자 자리이고, 블록이면 그 Run 하나만 담은 블록 수식 문단이다(§3.7 · I-PA4). 수식 조각은 다른 수식 · 문서 설정을 참조하지 않는다. `layout` 은 수식 조판 결과의 정본이며 무효 판정 키(소스 digest · 표시 형식 · 글자 크기 · 폰트 digest)가 지금 수식 · 그 Run 의 글자 크기 · 폰트와 같을 때만 유효하다(`FormulaPiece.validLayout`, [수식 Spec](../formula/formula-spec.md) FML-INV13). Run 을 나누는 · 서식을 바꾸는 사본(`slice` · `withFormat`)은 수식 조각을 그대로 옮긴다. 결과가 없거나 무효인 수식을 문서 단위로 다시 조판하는 변환은 `FormulaLayoutFill` 이다(바뀐 수식이 없는 문단 · 페이지 · 문서는 같은 인스턴스, overlay 는 언제나 같은 인스턴스). `.typen` wire 는 Run 의 선택 키 `formula` 다([typen Format Spec](../file-format/file-format-spec.md) §6.5.2).

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/model/Run.kt:Run` · `app/src/main/java/com/starpiece/typen/document/FormulaPiece.kt:FormulaPiece` · `app/src/main/java/com/starpiece/typen/document/model/FormulaLayoutFill.kt:FormulaLayoutFill`

### 3.9 PageElement (sealed interface) [계약]

자유 배치 element 의 공통 타입. Page 의 `overlays` 에서 사용되는 element 들의 공통 super type 입니다. 현재 `StrokeElement` / `ShapeElement` / `ImageElement` 의 3 종 자식이 정의됩니다.

```kotlin
sealed interface PageElement {
    val id: ElementId
    val bounds: RectEMU      // Page-local EMU
    val zOrder: Int          // 겹침 층 값

    fun withZOrder(zOrder: Int): PageElement
}
```

| 속성 | 타입 | 의미 |
|------|------|------|
| `id` | `ElementId` | element 식별자 (Document 안 유일) |
| `bounds` | `RectEMU` | Page-local 절대 좌표 (EMU). Page 좌상단 = `(0, 0)` 기준. `transform` 을 갖는 자식(`ShapeElement` / `ImageElement`)에서는 **변환 이전 기준 사각형**이다 — 이동·회전·스케일은 `bounds` 를 바꾸지 않고 `transform` 에 누적되므로 화면에 보이는 자리가 아니다 |
| `zOrder` | `Int` | 겹침 층 값 — 같은 Page overlay 안 합성 순서의 1차 키 (작을수록 아래). 값은 element 종류가 속한 겹침 층이 정하고(I-PE3), 같은 값끼리의 앞뒤는 `overlays` 리스트 순서가 정한다(I-PE4) |

`withZOrder(zOrder: Int): PageElement` — `zOrder` 만 바꾼 인스턴스를 반환하는 공개 추상 멤버. 요청 값이 현재 값과 같으면 **같은 인스턴스**를 반환하고, 다르면 `zOrder` 외 전 필드를 보존한 새 인스턴스를 반환한다 — 획 · 이미지는 원본 키(`body`)와 LOD(`lod`) 참조를 그대로 옮긴다(원본은 복제되지 않는다 — §12). 자식 3 종이 각자 구현하며, 추상 멤버이므로 새 자식 종류는 이 멤버를 구현하기 전까지 컴파일되지 않는다. 소비자는 아래 "로드 정규화" 하나다.

`PageElement.displayBoundsEmu(): RectEMU` — element 가 화면에 실제로 보이는 **표시 rect**(축 정렬 외접 사각형, Page-local EMU)를 반환하는 공개 멤버 함수. `StrokeElement` 는 `transform` 이 없어 `bounds` 그대로이고, `ShapeElement` / `ImageElement` 는 `bounds` 네 꼭짓점에 `transform` 을 적용한 점들의 외접 사각형이다 — 꼭짓점 변환 산식은 `ElementTransform.transformedAabb` 가 단일 소유하며 ([Shape Spec](../shape/shape-spec.md) §2.6) 이 함수는 자식 종류별 분기만 담당한다. 사용자가 보는 위치가 필요한 소비자(되돌림 노출의 착지 사각형 — [Renderer Spec](../renderer/renderer-spec.md) §23.2)는 `bounds` 가 아니라 이 값을 읽는다. 분기에 포괄 갈래가 없으므로 새 자식 종류는 이 함수가 그 종류를 다루기 전까지 컴파일되지 않으며, 변환이 없는 종류의 최소 구현은 `bounds` 를 그대로 반환하는 것이다.

`PageElement.inkBoundsEmu(): RectEMU` — 표시 rect 를 선 잉크가 그 밖으로 나가는 만큼 사방으로 넓힌 **잉크 경계**(Page-local EMU)를 반환하는 공개 멤버 함수. 도형·이미지를 페이지 안에 두는 배치 판정과 올가미 묶음 이동 · 붙여넣기의 배치 판정 입력이다(I-P6 — 벽에 닿은 선이 잘리지 않게). `ShapeElement` 는 외곽선 돌출량(`ShapeElement.inkOutsetEmu()`), `ImageElement` 는 테두리 돌출량(`ImageElement.inkOutsetEmu()` — 테두리가 없으면 0)만큼 넓히고, `StrokeElement` 는 LOD 로 그린 렌더 곡선 · 끝 캡 · 반폭이 넘지 않는 상한이다(`strokeInkBoundsEmu`) — 렌더는 점을 Catmull-Rom 곡선으로 이어 점 범위 밖으로 휠 수 있고 그 전에 가까운 점을 걸러내며 필압 펜은 반폭보다 둥근 끝 캡을 그리므로([Handwriting Spec](../handwriting/handwriting-spec.md) §5.3), 렌더가 걸러낼 수 있는 앞 · 뒤 이웃이 만드는 Catmull-Rom 제어점의 축별 범위를 펜 종류별 반폭 배수(펜 · 형광펜 1 — 둥근 끝, 필압 펜 5/2 — 외곽선 · 끝 캡)와 LOD 허용 오차만큼 넓힌다. 입력은 element 의 필드뿐(점 범위 · LOD · 펜 종류 · 굵기)이라 원본 상주 여부와 무관하다(같은 element → 같은 경계). 결과는 점 범위를 반폭 상한(`BrushProfile.maxHalfWidthEmu`)만큼 넓힌 사각형을 언제나 포함한다. 원본으로 그린 곡선은 산식이 보장하지 않는다 — LOD 는 원본 점을 직선까지의 거리로 솎아 버린 점이 만드는 돌출을 모른다([ADR-0306](../../Decisions/ADR-0306-획잉크경계는LOD렌더곡선의제어점상한으로element만으로산출한다.md)). 그리기는 이 함수를 쓰지 않아 페이지 밖으로 이어 그릴 수 있고, 올가미로 고른 묶음을 옮기거나 붙일 때 획 잉크가 페이지 안에 든다([ADR-0300](../../Decisions/ADR-0300-묶음선택은한페이지소유이며이동은비악화벽과포인터기준페이지전환을따르고변경은다건원자명령하나다.md)). 올가미 판정은 이 경계로 정밀 판정 전 후보를 거르고, 올가미 묶음의 메뉴 anchor · 손가락 재-grab hit · 점선 사각형은 묶음의 합집합 잉크 경계를 쓴다. 돌출량 산식(선 폭 절반 × cap · join 배수 × 레거시 scale 의 보수적 상한)은 [Shape Spec](../shape/shape-spec.md) 의 `LineStyle` 이 소유하고, 두 `inkOutsetEmu` 는 종류별 인자(모서리 비율 · 열린 경로 여부 · 레거시 배율)만 넘긴다. 표시 rect 의 소비자(선택 메뉴 anchor · 되돌림 강조 · 뷰포트 착지 · hit)는 이 값으로 바뀌지 않는다. 분기에 포괄 갈래가 없어 새 자식 종류는 잉크를 정하기 전까지 컴파일되지 않는다.

`PageElement.unionInkBoundsEmu(elements)` · `PageElement.unionDisplayBoundsEmu(elements)` — 여러 element 의 잉크 경계 · 표시 rect 를 모두 덮는 최소 사각형(비면 null). 올가미 묶음의 이동 벽 · 점선 사각형 · 붙여넣기 페이지 안 들이기(잉크)와 붙여넣기 위치의 중심(표시)이 쓴다.

`PageElement.translatedBy(dx, dy)` — 종류별 평행 이동 사본(같은 id): 도형 · 이미지는 `translated`(변환 offset 이동), 획은 `StrokeElement.translated`(bounds 만 옮긴다 — 원본 · LOD 점은 bounds 좌상단 기준 상대 좌표라 원본 키 · LOD 인스턴스를 그대로 옮기고 저장 레코드가 바뀌지 않는다, 이동량 0 이면 같은 인스턴스). 포괄 갈래가 없다.

**단일 list + 겹침 층** 정책: `Page.overlays: List<PageElement>` 단일 리스트에 모든 element 를 보관합니다. 겹침 순서는 두 단계 키로 정해집니다 — 1차는 element 종류가 속한 **겹침 층**(`zOrder` 값), 2차는 같은 층 안의 리스트 순서입니다. 텍스트 흐름은 overlay 블록보다 먼저 그려지므로(합성 절차는 [Renderer Spec](../renderer/renderer-spec.md) 소관) 페이지 전체의 겹침은 텍스트 < 도형·이미지 층 < 손글씨 층입니다.

- **겹침 층 배정** — `StackingTier` 가 두 층과 그 `zOrder` 값의 단일 권위다: `GRAPHICS`(도형·이미지 층) = 0, `HANDWRITING`(손글씨 층) = 1. element 종류 → 층 분류는 `StackingTier.of(element)` 하나이며, 포괄 갈래 없는 분기라 새 자식 종류는 층을 정하기 전까지 컴파일되지 않는다. element 를 새로 만드는 생산자(손글씨 확정 `StrokeElement.create`, 도형 builder, 이미지 builder)는 자기 종류의 층 값을 쓰며, 호출자가 `zOrder` 를 지정하는 인자를 두지 않는다 — 층을 깨는 값을 넣을 통로를 만들지 않는다.
- **합성 순서** — `PageElement.inCompositionOrder(elements)` 가 아래 → 위 순서의 단일 정의다: `zOrder` 오름차순, 같은 값끼리는 리스트 순서를 보존한다(stable). 렌더(이 순서대로 아래부터 그림) · overlay hit-test(역순에서 첫 후보 — [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §11.2) · 순서 연산 · 로드 정규화 · 되돌림 대상 대조([Renderer Spec](../renderer/renderer-spec.md) §23.2)가 이 함수를 공유하며, 각자 정렬 규칙을 따로 두지 않는다.
- **순서 연산** — `OverlayReorder`(`TO_FRONT` 맨 앞으로 · `FORWARD` 앞으로 · `BACKWARD` 뒤로 · `TO_BACK` 맨 뒤로)는 element 하나를 **같은 겹침 층 안에서만** 옮기는 의미 연산이다. 이웃은 합성 순서(`inCompositionOrder` 결과)에서 대상과 같은 `zOrder` 를 가진 원소만 걸러 낸 부분열이며, 네 연산은 이 부분열 안에서 대상 하나를 층 맨 위(`TO_FRONT`) · 한 칸 위(`FORWARD`) · 한 칸 아래(`BACKWARD`) · 층 맨 아래(`TO_BACK`)로 옮긴다. 대상 외 원소의 상대 순서는 바뀌지 않는다 — 다른 층 원소는 리스트 인덱스만 밀릴 수 있다. `PageElement.canReorder(elements, elementId, reorder)` 는 대상이 리스트에 있고 옮길 자리가 있을 때만 참이며(위로 가는 두 연산은 대상이 부분열 끝, 아래로 가는 두 연산은 부분열 처음이면 거짓), `PageElement.reordered(elements, elementId, reorder)` 는 같은 판정이 참일 때만 새 리스트를, 거짓이면 `null` 을 반환한다. `Document.enabledReorders(elementId)` 는 대상의 owner page 안에서 지금 가능한 연산 집합이며(대상 부재 · 층 안 단독이면 빈 집합), 순서 조정 UI 의 활성 판정이 이 질의를 직접 소비한다 — 명령의 무동작 조건과 UI 활성 판정이 같은 술어다. 연산은 element 종류를 해석하지 않으며, 도형·이미지로의 한정은 선택 표면이 진다. 이 연산을 문서에 적용하는 명령(`EditorCommand.ReorderOverlay`)의 계약은 [Editor Spec](../editor/editor-spec.md) §28 이 소유한다(연산별 자리는 §28.1, 활성 집합은 §28.2).
- **로드 정규화** — `Document.normalizedStacking()` / `PermanentPage.normalizedStacking()` 은 겹침 층 값을 지키지 않은 문서(모든 element 를 `zOrder` 0 으로 쓴 구 writer 의 문서 · 층 규칙을 모르는 외래 writer 의 문서)를 겹침 층 규칙으로 옮기는 순수 함수다. 파일의 `zOrder` 로 구한 합성 순서 — 그 문서를 쓴 앱이 그리던 겹침 — 를 층별로 보존한 채 리스트를 그 순서로 다시 쓰고, 각 element 의 `zOrder` 를 자기 층 값으로 둔다(`withZOrder`). 모든 element 가 이미 층 값이면 같은 page 인스턴스를, 바뀐 page 가 없으면 같은 `Document` 인스턴스를 반환하며, 값이 바뀌지 않은 element 도 인스턴스를 유지한다. `EphemeralPage` 는 대상이 아니다(I-EP1). 적용 지점은 `.typen` reader(두 판 각각의 `document.json` 해석 직후)이고 결과를 파일에 다시 쓰지 않는다 — 적용 지점과 wire 호환 분류의 정본은 [.typen 형식 Spec](../file-format/file-format-spec.md) §8.2 · §8.3 이다.

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/model/PageElement.kt:PageElement` · `:withZOrder` · `:displayBoundsEmu` · `:inkBoundsEmu` · `:unionInkBoundsEmu` · `:unionDisplayBoundsEmu` · `:translatedBy` · `app/src/main/java/com/starpiece/typen/document/model/StrokeElement.kt:strokeInkBoundsEmu` · `app/src/main/java/com/starpiece/typen/document/model/domain/stroke/StrokeCurveGeometry.kt:StrokeCurveGeometry` · `app/src/main/java/com/starpiece/typen/document/model/StrokeElement.kt:translated` · `app/src/main/java/com/starpiece/typen/document/model/ShapeElement.kt:inkOutsetEmu` · `app/src/main/java/com/starpiece/typen/document/model/ImageElement.kt:inkOutsetEmu` · `app/src/main/java/com/starpiece/typen/document/StackingTier.kt:StackingTier` · `app/src/main/java/com/starpiece/typen/document/model/PageElement.kt:inCompositionOrder` · `app/src/main/java/com/starpiece/typen/document/OverlayReorder.kt:OverlayReorder` · `app/src/main/java/com/starpiece/typen/document/model/PageElement.kt:canReorder` · `:reordered` · `app/src/main/java/com/starpiece/typen/document/model/Document.kt:enabledReorders` · `app/src/main/java/com/starpiece/typen/document/model/Document.kt:normalizedStacking`

#### 3.9.1 StrokeElement [계약]

손글씨 스트로크 element. 머리(id · bounds · 겹침 층 · 펜 속성)와 원본 키 · LOD 만 가진다 — 점(원본)은 본문 저장소가 원본 키로 쥔다(§12).

```kotlin
class StrokeElement(
    override val id: ElementId,
    override val bounds: RectEMU,
    override val zOrder: Int,
    val penType: PenType,
    val color: Int,
    val baseWidth: Pt,
    val body: StrokeBodyKey,     // 원본 키 (기본값 없음) — 원본은 StrokeBody (§12.2)
    val lod: StrokeLod,          // 저용량 상세판 (기본값 없음) — §12.3
) : PageElement {
    val origin: PointEMU         // 계산 — originOf(bounds) = bounds 좌상단
}
```

| 속성 | 타입 | 의미 |
|------|------|------|
| `body` | `StrokeBodyKey` | 원본 키 — 이 획의 점 목록(`StrokeBody`)을 본문 저장소에서 찾는 키. 같음은 인스턴스 정체성이다(§12.1). 기본값 없음 |
| `lod` | `StrokeLod` | 원본에서 만든 저용량 상세판 — 원본이 메모리에 없을 때 화면 · 지우개가 쓴다. 원본이 생기는 순간 만든다([ADR-0220](../../Decisions/ADR-0220-LOD는원본이생기는순간만든다.md)). 기본값 없음 |
| `origin` | `PointEMU` (계산) | 원본 · LOD 점의 기준 원점 — `bounds` 좌상단(`originOf(bounds)`). 필드로 두지 않는다 — `bounds` 가 정본이라 둘이 어긋날 수 없다 |

**점의 좌표 공간**: 원본 · LOD 의 점은 `origin` 기준 상대 EMU 다. 점의 page-local 절대 위치는 `origin` 과 상대 좌표를 정수 EMU(`Emu`)로 한 번 더한 값이다(I-SP2).

**생성**: `StrokeElement.create(points, penType, color, baseWidth): NewStroke` — `points` 는 page-local 절대 EMU(비어 있으면 안 된다). `bounds` 는 점의 최소 · 최대(한 축 폭이 0 이면 `RectEMU.EPSILON` 덧댐), 원본은 `StrokeBody.fromAbsolute(points, originOf(bounds))`, 원본 키는 `BodyKey.newStroke()`, LOD 는 `ArrayStrokeLod.of(원본)` 이고, `zOrder` 는 손글씨 층 값이다. 반환값 `NewStroke(element, body)` 의 원본을 호출자가 그 element 의 키로 본문 저장소에 고정한 뒤 element 를 문서에 넣는다. 점 범위가 너무 넓어 상대 좌표가 `Long` · `Int` 를 넘으면 `IllegalArgumentException` 이다.

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/model/StrokeElement.kt:StrokeElement` · `:originOf` · `app/src/main/java/com/starpiece/typen/document/model/domain/model/NewStroke.kt:NewStroke`

#### 3.9.2 ShapeElement [계약]

기하 도형 element (선 / 사각형 / 원 / 다각형 / 화살표 등).

```kotlin
class ShapeElement(
    override val id: ElementId,
    override val bounds: RectEMU,
    override val zOrder: Int,
    val shapeType: ShapeType,                                  // LINE / ARROW / RECTANGLE / ELLIPSE / POLYGON / TEXT_BOX
    val geometry: ShapeGeometry,                               // vertices + controlPoints (PointEMU)
    val style: ShapeStyle = ShapeStyle.DEFAULT,                // lineStyle (LineStyle) + fillStyle (FillStyle)
    val transform: ElementTransform = ElementTransform.IDENTITY
) : PageElement
```

| 속성 | 타입 | 의미 |
|------|------|------|
| `shapeType` | `ShapeType` | 도형 종류 (enum — `minVertices` / `isClosed` / `supportsText` 메타 보유) |
| `geometry` | `ShapeGeometry` | 꼭짓점 / 제어점 목록 (Page-local EMU `PointEMU`) |
| `style` | `ShapeStyle` | 선 스타일 (`LineStyle` — color(ARGB Int) / width(Points) / dashPattern / capStyle / joinStyle) + 채우기 스타일 (`FillStyle`). 기본값: `ShapeStyle.DEFAULT` |
| `transform` | `ElementTransform` | 보조 affine 변환 (Scale → Rotate → Translate). 기본값: `ElementTransform.IDENTITY` |

`ShapeType` / `ShapeGeometry` / `ShapeStyle` / `LineStyle` / `FillStyle` 는 `document` 루트에 정의되며, wire 형상은 [.typen 형식 Spec §6.6.3](../file-format/file-format-spec.md) 을 따릅니다.

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/model/ShapeElement.kt:ShapeElement`

#### 3.9.3 ImageElement [계약]

이미지 element. 모델은 원본 키(`body`)와 LOD(`lod`)를 보유합니다 — 원본 바이트(`MediaBody`)는 본문 저장소가 원본 키로 쥐고, 키를 쥔 값이 모두 사라지면 풀립니다(§12, [Image Spec](../image/image-spec.md) §13). `.typen` 에서는 이미지 바이너리가 media 파트로 분리되고 element 는 참조 키 문자열(원본 키의 `raw`)만 싣습니다. 실 이미지 픽셀 크기는 바이트 디코딩 시점에 결정되며, 모델은 `bounds` (Page-local EMU 시각 크기) 만 보유합니다.

```kotlin
class ImageElement(
    override val id: ElementId,
    override val bounds: RectEMU,
    override val zOrder: Int,
    val body: MediaBodyKey,          // 원본 키 (기본값 없음) — raw = .typen media 항목 이름
    val mimeType: String,            // 새로 넣는 이미지는 "image/png" / "image/jpeg" / "image/webp" (기존 문서는 그 밖 문자열도)
    val lod: ImageLod,               // 저용량 상세판 (기본값 없음) — §12.3
    val transform: ElementTransform = ElementTransform.IDENTITY,
    val style: ImageStyle = ImageStyle.DEFAULT
) : PageElement
```

| 속성 | 타입 | 의미 |
|------|------|------|
| `body` | `MediaBodyKey` | 원본 키 — 이 이미지의 원본 바이트(`MediaBody`)를 본문 저장소에서 찾는 키. `raw` 가 `.typen` media/ 파트 entry key(예: `media/img-{uuid}.png`)다. 같음은 인스턴스 정체성이다(§12.1). 같은 원본을 공유하는 배치들은 키 하나를 공유한다. 기본값 없음 |
| `mimeType` | `String` | MIME 타입 — 새로 넣는 이미지는 `MediaFormat` 셋(`image/png` / `image/jpeg` / `image/webp`) 중 하나. 기존 문서의 element 는 그 밖 문자열도 담는다(reader 무검사 — [.typen 형식 Spec](../file-format/file-format-spec.md) §7.2) |
| `lod` | `ImageLod` | 저용량 상세판 — 긴 변을 줄여 인코딩한 이미지(`Encoded`) 또는 디코드 불가 표지(`Undecodable`). 원본이 메모리에 없거나 원본 비트맵이 준비되기 전에 화면이 쓴다. 원본이 생기는 순간 만든다([ADR-0220](../../Decisions/ADR-0220-LOD는원본이생기는순간만든다.md)). 기본값 없음 |
| `transform` | `ElementTransform` | 보조 affine 변환 (Scale → Rotate → Translate). 기본값: `ElementTransform.IDENTITY` |
| `style` | `ImageStyle` | 이미지 시각 스타일 (테두리 + crop). 기본값: `ImageStyle.DEFAULT` |

**ImageStyle / ImageCrop** (`document` 루트):

```kotlin
@Serializable
data class ImageStyle(
    val border: LineStyle? = null,   // null = 테두리 없음 (기본)
    val crop: ImageCrop? = null      // null = crop 없음
) {
    companion object {
        val DEFAULT = ImageStyle()
    }
}

@Serializable
data class ImageCrop(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f,
    val topRightDy: Float = 0f,
    val bottomLeftDx: Float = 0f
)
```

- `border` 는 도형의 `LineStyle` 을 재사용합니다 (Shape 외곽선과 동일 타입 — color(ARGB Int) / width(Points) / dashPattern / capStyle / joinStyle). `null` 이 "테두리 없음" 상태를 표현합니다.
- `crop` 은 crop 평행사변형 — crop rect(`bounds`)의 왼쪽 위 · 오른쪽 위 · 왼쪽 아래 꼭짓점이 놓인 source 분율(이미지 원본 전체를 0..1 로 정규화) 좌표이며 렌더링 · crop 편집 · 비-throw advisory 검증에 실제로 적용됩니다. 두 오프셋이 0 이면 축 정렬 사각형(전체 이미지 = `(0, 0, 1, 1)`)이고 소스 픽셀 해상도와 무관합니다 — 의미 계약(덮임)·허용 오차·강제 정책·소비 경로의 정본은 [Image Spec](../image/image-spec.md) §2.4 · §5.1 입니다.
- `ImageStyle` 은 불변 패턴이며 `withBorder` / `withBorderColor` / `withBorderWidth` / `withBorderDash` builder 로 복사본을 생성합니다 (color / width / dash builder 는 테두리 없음 상태에서 기본 `LineStyle` 로 활성 후 적용).

참조 키(원본 키의 `raw`) 형식은 [.typen 형식 Spec §7](../file-format/file-format-spec.md) 의 명명 규칙을 따릅니다. wire 형상 (`style` 키 항상 기록 + `border` / `crop` 부재의 명시적 `null` 직렬화) 은 [.typen 형식 Spec §6.6.4](../file-format/file-format-spec.md) 를 따릅니다.

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/model/ImageElement.kt:ImageElement`

### 3.10 PageSettings [계약]

Page 단위로 보유하는 페이지 레이아웃 속성.

```kotlin
data class PageSettings(
    val pageSize: PageSize = PageSize.A4,
    val margins: PageMargins = PageMargins.DEFAULT_40MM
    // 향후 추가 속성 (예: 머리글 / 바닥글 영역) 확장 여지
) {
    /** `pageSize` 를 바꾸는 유일 관문 — `margins` 를 새 치수 대비 clamp 해 (치수, 여백) 을 함께 생성한다. */
    fun withPageSize(newPageSize: PageSize): PageSettings
}

data class PageSize(
    val widthEmu: Emu,
    val heightEmu: Emu
) {
    /** 실효 방향의 유일 파생 술어 — 정사각(`widthEmu == heightEmu`)은 wide 가 아니다. */
    val isWide: Boolean
    /** 폭·높이 교환 — 정사각에서는 항등. */
    fun transposed(): PageSize
}

data class PageMargins(
    val left: Emu,
    val top: Emu,
    val right: Emu,
    val bottom: Emu
) {
    /**
     * 4면 일괄 clamp — 축별 합이 `치수 − minContentEmu` 를 넘을 때만 그 축 양면을
     * `max(0, (치수 − minContentEmu) / 2)` 로 cap 한다. 기본값 1 은 I-P2(strict less)의 최소
     * 여유이며 로드·전치·`withPageSize` 는 기본값을 쓴다 — 더 큰 본문 하한은 호출자(UI)가 주입한다.
     * 기본값보다 작은 하한은 받지 않는다 — I-P2 가 깨지는 값이면 `IllegalArgumentException`.
     */
    fun clampedTo(pageSize: PageSize, minContentEmu: Emu = I_P2_MIN_CONTENT_EMU): PageMargins

    companion object {
        val I_P2_MIN_CONTENT_EMU: Emu = Emu(1L)
    }
}
```

| 속성 | 타입 | 의미 |
|------|------|------|
| `pageSize` | `PageSize` | 페이지 너비 / 높이 (EMU) — **실효 치수** 이며 가로 page 는 `widthEmu > heightEmu` 로 저장된다. 방향은 별도 필드가 아니라 `PageSize.isWide` 파생이고 정사각(`widthEmu == heightEmu`)은 wide 가 아니다. ISO 216 (A4 / A5 / B5 등) 또는 ANSI A (Letter / Legal) 등 표준 값 또는 사용자 정의. 기본값 `PageSize.A4`(7,560,000 × 10,692,000 EMU) |
| `margins` | `PageMargins` | left / top / right / bottom 여백 (EMU). 기본값 `PageMargins.DEFAULT_40MM`(사방 1,440,000 EMU) |

**`withPageSize` 단일 관문**: `pageSize` 를 바꾸는 모든 경로는 `withPageSize` 를 경유합니다 — 이 관문이 `margins` 를 새 치수 대비 clamp 해 (치수, 여백) 을 한 번에 생성하므로 I-P2 (§5.2) 를 위반하는 인스턴스가 어느 경로에서도 만들어지지 않습니다. 임의 치수는 정사각을 포함해 모델이 허용하며, 모델은 세로를 정준으로 가정하지 않습니다.

**Page 단위 보유**: PermanentPage 와 EphemeralPage 모두 자기 `PageSettings` 를 직접 보유합니다. EphemeralPage 의 `pageSettings` 는 부모 PermanentPage 의 사본으로 불변입니다 (I-EP2). 페이지마다 `pageSize` 와 `margins` 가 다를 수 있습니다.

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/PageSettings.kt:PageSettings`

### 3.11 DocumentMetadata [계약]

선택적 (nullable) 문서 메타데이터.

```kotlin
data class DocumentMetadata(
    val displayName: String? = null,
    @Serializable(with = InstantIso8601Serializer::class)
    val createdAt: java.time.Instant? = null,
    @Serializable(with = InstantIso8601Serializer::class)
    val modifiedAt: java.time.Instant? = null
    // 향후 작성자 / 태그 등 확장 여지
)
```

`createdAt` / `modifiedAt` 은 `kotlinx.datetime.Instant` 가 아니라 `java.time.Instant` 이며, `InstantIso8601Serializer`(같은 파일 소재 custom `KSerializer`)로 ISO-8601 UTC 문자열 직렬화합니다. 현재 위 3 개 필드만 정의합니다. 모든 필드 nullable.

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/DocumentMetadata.kt:DocumentMetadata`

### 3.12 식별자 (value class) [계약]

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

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/Identifiers.kt:ParagraphId` (`DocumentId`/`PageId`/`ElementId`/`ParagraphId`/`RunId` 5종 동일 파일) · `app/src/main/java/com/starpiece/typen/document/model/domain/validation/DocumentInvariantValidator.kt:validateD7ParagraphIdUnique` · `app/src/main/java/com/starpiece/typen/document/model/domain/validation/DocumentInvariantValidator.kt:validateD8RunIdUnique`

#### 3.12.1 신규 식별자 발급 정책 — UUID v4 [계약]

신규 식별자는 **UUID v4** (`java.util.UUID.randomUUID()`) 로 발급합니다. 본 정책의 근거:

- **충돌 확률 사실상 0**: 122-bit 랜덤 공간으로 한 Document 안 모든 식별자 (Page / Element / Paragraph / Run) 가 발급 시점에 추가 검증 없이 충돌을 회피. I-D6 (PageId / ElementId 유일) 와 paragraph / run 의 scope 별 유일성을 발급 시점에 자연 보장.
- **인덱스 안정성**: 시간 기반 ID (예: snowflake / timestamp + counter) 와 달리 시간 의존이 없으므로 시계 skew / 디바이스 간 동시 발급 / 분산 환경 등에 영향 받지 않음. 외부 환경 가정을 줄여 모델의 결정성을 강화.
- **JVM 표준 zero-dependency**: `java.util.UUID` 는 JDK 표준 API. 외부 라이브러리 의존성 0.
- **직렬화 친화**: UUID 의 표준 36-char string 표현 (`xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx`) 이 `.typen` JSON 에 그대로 저장되어 사람이 읽기 쉬움.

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

`generate()` 호출 외 경로 (예: 사용자 정의 raw String) 로 식별자를 구성하는 것은 **외부 입력 (.typen / Import) 수용 시에만** 허용합니다 (§3.12.2).

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/Identifiers.kt:PageId` (`generate()` factory — 5종 value class 공통 패턴)

#### 3.12.2 외부 입력 수용 정책 [계약]

`.typen` 파일 / 외부 Import 등 외부에서 들어오는 식별자의 raw 값은 **UUID 형식 강제 없이 그대로 수용**합니다. 타 시스템 / 이전 버전 / 사용자 정의 도구가 생성한 식별자와의 호환성을 유지하기 위함입니다.

- 외부 입력 시 `PageId(rawString)`, `ParagraphId(rawString)` 등 primary constructor 로 직접 wrap
- raw 값의 형식 (UUID 인지 여부 / 길이 등) 은 검증하지 않음
- 충돌 검출은 발급 시점이 아닌 Document level invariant 검증에서 보장 (I-D6: Document 안 모든 PageId / ElementId 유일). reader 가 deserialization 후 invariant 검증 단계에서 충돌 시 reject

신규 발급 (앱 안에서 새 페이지 / 새 paragraph 추가 등) 은 항상 `generate()` 를 사용하여 UUID v4 일관성을 유지합니다.

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/Identifiers.kt:PageId` (primary constructor 직접 wrap) · `app/src/main/java/com/starpiece/typen/document/model/domain/validation/DocumentInvariantValidator.kt:validateD6IdsUnique`

### 3.13 좌표 / 기하 타입 [목표 설계]

Domain Layer 는 `android.graphics.*` 등 플랫폼 타입에 의존하지 않습니다. 자체 EMU 좌표 타입 (`RectEMU` / `PointEMU` / `StrokePoint`) 과 화면 기하 모듈 `viewport` 의 Pixel 좌표 타입 (`RectPx` / `PointPx`, §3.13.4 / §3.13.5) 만 사용하며, Pixel 좌표의 `android.graphics.*` 변환 책임은 `app/src/main/java/com/starpiece/typen/core/rendering/AndroidGeometryConversions.kt` 에 있습니다.

본 절의 sub-section 은 단위 그룹 순으로 배치됩니다 — EMU (§3.13.1~§3.13.3) → Pixel (§3.13.4~§3.13.5) → Meta (§3.13.6).

#### 3.13.1 RectEMU [목표 설계]

EMU 좌표계 기반 직사각형 영역. `PageElement.bounds` 등 모델의 모든 직사각형 영역 표현에 사용됩니다.

```kotlin
@Serializable
data class RectEMU(
    val left: Emu,
    val top: Emu,
    val right: Emu,
    val bottom: Emu
) {
    val width: Emu       // right - left
    val height: Emu      // bottom - top
    val centerX: Emu     // (left + right) / 2
    val centerY: Emu     // (top + bottom) / 2

    fun contains(x: Emu, y: Emu): Boolean    // 반열림 구간 — left <= x < right && top <= y < bottom
    fun intersects(other: RectEMU): Boolean
    fun isEmpty(): Boolean

    // 파생 연산
    fun expand(delta: Emu): RectEMU
    fun offset(dx: Emu, dy: Emu): RectEMU
    fun intersect(other: RectEMU): RectEMU

    companion object {
        fun empty(): RectEMU
    }
}
```

| 속성 | 타입 | 의미 |
|------|------|------|
| `left` | `Emu` | 좌측 경계 (EMU, Page-local 좌상단 = `(0, 0)` 기준) |
| `top` | `Emu` | 상단 경계 (EMU) |
| `right` | `Emu` | 우측 경계 (EMU) |
| `bottom` | `Emu` | 하단 경계 (EMU) |
| `width` (파생) | `Emu` | `right - left` |
| `height` (파생) | `Emu` | `bottom - top` |
| `centerX` (파생) | `Emu` | `(left + right) / 2` |
| `centerY` (파생) | `Emu` | `(top + bottom) / 2` |

**좌표계**: Page-local EMU (Page 좌상단 = `(0, 0)` 기준).

**책임**: Page-local 사각형 표현 + **hit test SSoT** (EMU 도메인의 `RectEMU.contains` 가 단일 진입점. Pixel 도메인의 `RectPx` 는 `contains` 를 제공하지 않음 — §3.13.4).

**유효성 검증**: 값 범위를 검증하지 않습니다 — element 는 owner page 왼쪽 · 위로 돌출할 수 있어(음수 page-local EMU) 음수 좌표도 그대로 담습니다. 폭 · 높이가 0 인 사각형을 양수로 보정하는 것은 `ensurePositive()` 이며, 모델 불변식(§5)의 검사는 각 모델의 `init` 블록과 `DocumentValidator` 가 맡습니다.

**기하 연산**:
- `contains(x, y)`: **반열림 구간** — `left <= x < right && top <= y < bottom` (인접 영역 hit test 중복 방지)
- `intersects(other)`: 다른 영역과의 교차 여부 (boundary inclusive)
- `isEmpty()`: `width <= 0 || height <= 0`
- `expand(delta)`: 상하좌우로 `delta` EMU 만큼 확장한 새 영역
- `offset(dx, dy)`: 네 변을 같은 양만큼 옮긴 새 영역(크기 그대로) — 사각형 평행 이동은 이 연산 하나로 한다(손으로 네 변에 더하지 않는다)
- `intersect(other)`: 두 영역의 교집합 (교차하지 않으면 `empty()` 반환)

**factory**:
- `empty()`: 네 변이 모두 `Emu.ZERO` 인 사각형

**상세 구현 위치**: `app/src/main/java/com/starpiece/typen/document/RectEMU.kt:RectEMU`.

#### 3.13.2 PointEMU [목표 설계]

EMU 좌표계의 점.

```kotlin
@Serializable
data class PointEMU(
    val x: Emu,
    val y: Emu
) {
    fun distanceTo(other: PointEMU): Double
    fun offset(dx: Emu, dy: Emu): PointEMU
    fun midpoint(other: PointEMU): PointEMU
    fun clampTo(rect: RectEMU): PointEMU

    companion object {
        val ZERO: PointEMU       // PointEMU(Emu.ZERO, Emu.ZERO)
    }
}
```

| 속성 | 타입 | 의미 |
|------|------|------|
| `x` | `Emu` | X 좌표 (EMU) |
| `y` | `Emu` | Y 좌표 (EMU) |

**좌표계**: Page-local EMU (Page 좌상단 = `(0, 0)` 기준).

**책임**: Page-local 점 표현. `RectEMU` 와 호환되는 점 단위 SSoT.

**기하 연산**:
- `distanceTo(other)`: 두 점의 유클리드 거리 (Double, EMU 단위)
- `offset(dx, dy)`: 오프셋 적용한 새 점
- `midpoint(other)`: 두 점의 중간점
- `clampTo(rect)`: 닫힌 사각형으로의 축별 clamp(경계값은 안) — 화면 역변환의 page-local 사상과 도형 그리기 끝점의 두 단계 clamp 가 공유하는 단일 산출점([Renderer Spec](../renderer/renderer-spec.md) §11.9.2 · [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §19.9)

**상호운용 확장**: `PointEMU` 는 `RectEMU` 와의 상호운용 확장을 가집니다 — `RectEMU.center`, `topLeft`, `topRight`, `bottomLeft`, `bottomRight`, `topCenter`, `bottomCenter`, `middleLeft`, `middleRight`.

**상세 구현 위치**: `app/src/main/java/com/starpiece/typen/document/PointEMU.kt:PointEMU`.

#### 3.13.3 StrokePoint [목표 설계]

손글씨 스트로크 점 (필압 정보 포함). 각 터치 이벤트에서 하나의 `StrokePoint` 가 생성됩니다. EMU 좌표(`Emu`) + `Float` 필압 + `Long` 밀리초 timestamp 로 구성됩니다. 좌표가 어느 공간인지는 이 값을 담는 쪽이 정합니다 — 진행 중 획과 `.typen` wire 는 page-local 절대 EMU, 획 원본(`StrokeBody` — §12.2)은 그 획 element 원점 기준 상대 EMU 입니다.

```kotlin
/**
 * 스트로크 포인트 (필압 정보 포함). 각 터치 이벤트에서 하나의 StrokePoint 가 생성.
 * x / y 는 EMU(Emu) — 좌표 공간은 담는 쪽이 정한다(진행 중 획 · wire = page-local 절대, 획 원본 = element 원점 기준 상대).
 */
@Serializable
data class StrokePoint(
    val x: Emu,                                       // EMU 좌표 X
    val y: Emu,                                       // EMU 좌표 Y
    val pressure: Float,                              // 0.0 ~ 1.0
    val timestamp: Long = System.currentTimeMillis()  // milliseconds
) {
    /** pressure in 0.0f..1.0f 검증. */
    fun validate(): Boolean
}
```

| 속성 | 타입 | 단위 | 의미 |
|------|------|------|------|
| `x` | `Emu` | EMU | X 좌표 (감싼 `Long` 전 범위) — 공간은 담는 쪽이 정한다 |
| `y` | `Emu` | EMU | Y 좌표 |
| `pressure` | `Float` | (0.0 ~ 1.0) | 필압 (0.0 = 압력 없음, 1.0 = 최대 압력) |
| `timestamp` | `Long` | ms | 생성 시각 (`System.currentTimeMillis()` 기본) |

**좌표계**: 진행 중 획 · wire 는 Page-local EMU 좌표계 (Page 좌상단 = `(0, 0)`), 획 원본은 element 원점 기준 상대 EMU (§3.9.1).

**책임**: 진행 중 획과 획 원본(`StrokeBody.points`)의 점 sequence 단위 SSoT — 손글씨 입력 hot path 의 단일 진입점.

**유효성 검증**: `validate()` 는 `pressure in 0.0f..1.0f` 를 검증. 좌표 자체는 별도 검증 없음 (감싼 `Long` 전 범위 허용).

**확장 여지**: 속도 (velocity) / 터치 반경 (touchRadius) / 기울기 (tilt) 추가 가능.

**상세 구현 위치**: `app/src/main/java/com/starpiece/typen/document/StrokePoint.kt:StrokePoint`.

#### 3.13.4 RectPx [계약]

픽셀 직사각형 값 타입. 코드 소재는 **화면 기하 모듈 `viewport`**(`app/src/main/java/com/starpiece/typen/viewport/RectPx.kt:RectPx`)이며 본 절이 정의 정본이다 ([LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §1.4 가 본 절을 참조한다). Hit test 는 제공하지 않음 — Hit test SSoT 는 `RectEMU.contains` (EMU 도메인) 입니다.

```kotlin
data class RectPx(
    val left: Px,
    val top: Px,
    val right: Px,
    val bottom: Px
) {
    val width: Px          // right - left
    val height: Px         // bottom - top
    val centerX: Px        // (left + right) / 2f
    val centerY: Px        // (top + bottom) / 2f
    val center: PointPx    // PointPx(centerX, centerY)

    fun isEmpty(): Boolean // width.value <= 0f || height.value <= 0f
    fun offset(dx: Px, dy: Px): RectPx
    fun inset(dx: Px, dy: Px): RectPx
    fun toPageLocal(pageOrigin: PointPx): RectPx   // content px → page 원점으로 옮긴 캔버스의 page-local px (원점 빼기만)

    // contains(Float,Float) / contains(PointPx) 폐기 — 호출처 0 (dead method).
    // Hit test SSoT 는 RectEMU.contains (EMU 도메인) — RectPx 는 Pixel 표현 전용

    companion object {
        val EMPTY = RectPx(Px(0f), Px(0f), Px(0f), Px(0f))
        fun fromPageLocal(rect: RectEMU, pageOrigin: PointPx, dpi: Float): RectPx   // 위치 합성 함수
    }
}
```

| 속성 | 타입 | 단위 | 의미 |
|------|------|------|------|
| `left` | `Px` | Pixel | 왼쪽 X 좌표 (content pixel space) |
| `top` | `Px` | Pixel | 위쪽 Y 좌표 |
| `right` | `Px` | Pixel | 오른쪽 X 좌표 |
| `bottom` | `Px` | Pixel | 아래쪽 Y 좌표 |
| `width` (파생) | `Px` | Pixel | `right - left` |
| `height` (파생) | `Px` | Pixel | `bottom - top` |
| `centerX` (파생) | `Px` | Pixel | `(left + right) / 2f` |
| `centerY` (파생) | `Px` | Pixel | `(top + bottom) / 2f` |
| `center` (파생) | `PointPx` | Pixel | `PointPx(centerX, centerY)` |

**좌표계**: content pixel space (DPI 변환 후 · 페이지 원점 가산 — 뷰포트 확대 · 이동 전의 캔버스 좌표), 또는 page 원점으로 평행 이동한 캔버스의 page-local px(`RectPx.toPageLocal` 의 반환 — 원점만 뺀 같은 단위). 픽셀 타입은 공간을 구분하지 않는다. Domain Layer 는 EMU (`RectEMU`) 가 SSoT 이며, Pixel 표현이 필요한 경계 (Renderer / Compose 등) 에서 `RectPx` 사용.

**책임**: 픽셀 사각형 표현 — 위치 합성 함수 `RectPx.fromPageLocal` 의 반환 타입(`app/src/main/java/com/starpiece/typen/viewport/RectPx.kt:fromPageLocal`)이자 그 위치 몫의 역 `RectPx.toPageLocal` 의 입력 · 반환 타입(`app/src/main/java/com/starpiece/typen/viewport/RectPx.kt:toPageLocal`). Hit test 는 **제공하지 않음** — `RectEMU.contains` (EMU 도메인) 가 hit test SSoT.

**Platform-agnostic**: `android.graphics.*` 의존 0. `android.graphics.RectF` / `Rect` 변환은 렌더링 모듈(`core/rendering`)의 extension 이 담당.

**변환 (`core/rendering` 책임)**: `app/src/main/java/com/starpiece/typen/core/rendering/AndroidGeometryConversions.kt` 의 extension —
- `RectPx.toAndroidRectF(): RectF`
- `RectF.toRectPx(): RectPx`
- `Rect.toRectPx(): RectPx`

**기하 연산**:
- `isEmpty()`: `width` · `height` 의 값이 `0f` 이하
- `offset(dx, dy)`: 이동된 사각형
- `inset(dx, dy)`: 확장/축소된 사각형

**Companion factory**: `EMPTY` 만 제공.

#### 3.13.5 PointPx [계약]

픽셀 점 값 타입. 코드 소재는 **화면 기하 모듈 `viewport`**(`app/src/main/java/com/starpiece/typen/viewport/PointPx.kt:PointPx`)이며 본 절이 정의 정본이다.

```kotlin
data class PointPx(
    val x: Px,
    val y: Px
) {
    fun distanceTo(other: PointPx): Px
    fun offset(dx: Px, dy: Px): PointPx

    // 두 점의 차분(증분 벡터) — 프레임 간 pan 증분(current - previous) 등에 사용
    operator fun minus(other: PointPx): PointPx

    companion object {
        val ORIGIN = PointPx(Px(0f), Px(0f))
        fun fromPageLocal(point: PointEMU, pageOrigin: PointPx, dpi: Float): PointPx   // 위치 합성 함수
    }
}
```

| 속성 | 타입 | 단위 | 의미 |
|------|------|------|------|
| `x` | `Px` | Pixel | X 좌표 (좌표 공간은 아래 "좌표계") |
| `y` | `Px` | Pixel | Y 좌표 |

**좌표계**: 타입이 좌표 공간을 정하지 않고 쓰는 쪽이 정한다 — 위치 합성 함수의 반환과 페이지 원점은 content pixel space(DPI 변환 후 · 페이지 원점 가산), 입력 포인터 위치(입력 어댑터가 Compose `Offset` 을 그대로 옮겨 제스처 엔진에 넘기는 값 — `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GestureBoundaryConversions.kt:toPointPx`)는 screen pixel space(viewport 좌표)다.

**책임**: 위치 합성 함수 `PointPx.fromPageLocal` 의 반환 타입(`app/src/main/java/com/starpiece/typen/viewport/PointPx.kt:fromPageLocal`) · 페이지 원점(`pageOriginContentPx`)의 값 타입. content↔screen 변환 `TransformState.contentToScreen` / `screenToContent`(`app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:TransformState`)는 `Px` 두 성분을 받아 `PointPx` 를 돌려준다. `screenToDocumentPixel` 은 없다. `RectPx.center` 반환 타입.

**Platform-agnostic**: `android.graphics.*` 의존 0. `android.graphics.PointF` 변환은 렌더링 모듈(`core/rendering`)의 extension 이 담당.

**변환 (`core/rendering` 책임)**: `app/src/main/java/com/starpiece/typen/core/rendering/AndroidGeometryConversions.kt` 의 extension —
- `PointPx.toAndroidPointF(): PointF`
- `PointF.toPointPx(): PointPx`

**기하 연산**:
- `distanceTo(other)`: 두 점 사이의 거리 (`Px`)
- `offset(dx, dy)`: 이동된 점
- `minus(other)`: 두 점의 차분(증분 벡터)

**Companion factory**: `ORIGIN` (0, 0) 만 제공.

#### 3.13.6 좌표 단위 / 범위 · 길이 값 타입 [계약]

본 절은 §3.13.1~§3.13.5 의 좌표 타입을 단위 / 범위 / 변환 / 좌표 원점 관점에서 정리하고, 그 성분이자 모든 길이 선언의 타입인 **길이 값 타입** `Emu` · `Px` · `Pt` 와 그 환산의 정의 정본이다. 길이 값 타입의 코드는 문서 모듈 루트(`app/src/main/java/com/starpiece/typen/document/Length.kt:Emu` · `:Px` · `:Pt`)에 있고, 픽셀 좌표 값 타입(§3.13.4 / §3.13.5)의 코드는 화면 기하 모듈(`app/src/main/java/com/starpiece/typen/viewport/`)에 있다 ([ADR-0329](../../Decisions/ADR-0329-길이는단위마다값타입으로나타내고환산은그타입의멤버가맡는다.md)).

**길이 값 타입** — 단위마다 하나이며 모두 `@Serializable @JvmInline value class` 다. 위치와 길이를 가리지 않는다 — 원점이 있는 좌표(page-local EMU · content px)도 그 원점에서 잰 길이이고, 원점 가산은 부르는 쪽 몫이다.

| 타입 | 담는 값 | 직렬화 | 산술 |
|------|------|------|------|
| `Emu` | 정수 EMU (`Long`) | 감싼 `Long` 그대로 | 정확한 정수 연산만 — 더하기 · 빼기 · 부호 · 정수 곱 · 정수 나눗셈(0 쪽 버림) · 비교 · 절댓값 · 범위 제한(`coerceIn` · `coerceAtLeast` · `coerceAtMost`) · `Emu.min` · `Emu.max` |
| `Px` | 매체 픽셀 (`Float`) — DPI 는 담지 않는다 | 감싼 `Float` 그대로 | 더하기 · 빼기 · 부호 · `Float` 곱 · 나눗셈 · `Px.min` · `Px.max`. 비교 연산자는 없다 — 비교는 `value` 끼리 한다 |
| `Pt` | 타이포그래피 포인트 (`Float`) — 1 pt = 1/72 inch | 감싼 `Float` 그대로 | 더하기 · `Float` 곱 · 나눗셈 |

- **단위 규칙**: 정수 EMU · px · pt 의 수를 담는 선언은 모두 이 타입이다 — 함수 인자 · 반환, 속성 · 필드(저장 필드 포함 — JSON 은 원시 필드일 때와 같다), 점 · 사각형 · 좌표 쌍의 성분, 제네릭 · nullable 자리까지. 원시 수로 남는 것은 원시 배열 버퍼(획 · LOD 의 상대 EMU 버퍼 — 버퍼에서 꺼내는 접근자는 `Emu` 를 돌려준다, §12.3)와 반올림 전의 `Double` 중간 산식뿐이다. 정수 픽셀 수(비트맵 · 이미지 크기), 단위 없는 수(분율 · 배율 · 회전각 · 필압), DPI, 반 포인트 글자 크기는 대상이 아니다
- **섞기 금지**: 단위가 다른 길이를 더하거나 대입하는 코드는 컴파일되지 않는다. 단위 사이는 아래 환산 멤버로만 오간다. `Float` · `Double` 이 끼는 식(배율 · 회전 · 필압)은 `value` 로 벗겨 계산하고 반올림을 그 식에서 정한다 — 반올림이 연산자 안에 숨지 않는다. DPI 가 다른 px 끼리 섞는 것은 이 타입이 막지 않는다
- **`Comparable` 아님**: 세 타입은 `Comparable` 을 구현하지 않는다 — 제네릭 `maxOf` · `coerceIn` 대신 위 표의 멤버를 쓴다. `Px` 에 비교 연산자가 없는 것은 `Float.compareTo` 가 `-0f` 와 NaN 에서 원시 `<` 와 다른 결과를 내기 때문이다
- **문자열**: `toString` 은 감싼 수를 원시 수와 같은 표기로 낸다
- **없을 수 있는 EMU**: 프레임 경로에서 `Emu?` 대신 `OptionalEmu`(`None` · `Some`)를 쓴다 — 갈래는 포괄 갈래 없는 `when` 으로 가르고, `Some` 은 `Emu?` 의 감싸기와 할당 수가 같아 할당을 줄이지는 않는다(`app/src/main/java/com/starpiece/typen/document/Length.kt:OptionalEmu`)

| 항목 | 값 |
|------|-----|
| 좌표 타입 (EMU) | 성분이 **`Emu`** — `RectEMU` / `PointEMU` / `StrokePoint` |
| 좌표 타입 (Pixel) | 성분이 `Px` — `RectPx` / `PointPx` |
| 좌표 범위 (EMU) | 감싼 `Long` 전 범위 (`RectEMU` · `PointEMU` · `StrokePoint` 모두 범위 검증 없음 — 음수는 owner page 밖 돌출) |
| 좌표 범위 (Pixel) | 감싼 `Float` 전 범위 — 음수 포함 (`RectPx` · `PointPx` 강제 검증 없음 — 음수는 화면 밖 포인터 · owner page 밖 돌출) |
| 변환 상수 | `Emu.PER_INCH: Int = 914,400`, `Emu.PER_CM: Int = 360,000`, `Emu.PER_MM: Int = 36,000`(= `PER_CM / 10`), `Emu.PER_PT: Int = 12,700`, `Pt.PER_INCH: Float = 72`, DPI 기준 · 하한 · 상한 `Px.DEFAULT_DPI = 160` · `Px.MIN_DPI = 72` · `Px.MAX_DPI = 800` |
| 좌표 원점 (Page-local EMU) | Page 좌상단 = `(0, 0)` — `RectEMU` / `PointEMU` / `StrokePoint` |
| 좌표 원점 (Pixel) | content px = 콘텐츠 캔버스 좌상단 `(0, 0)` — `RectPx` / `PointPx`(위치 합성 반환 · 페이지 원점), screen px = viewport 좌상단 `(0, 0)` — `PointPx`(입력 포인터 위치) |

**환산 멤버와 입력 정의역** — 환산은 그 단위 타입의 멤버이고, 아래 정의역 밖 입력을 IllegalArgumentException 으로 거부한다. 환산은 좌표 공간을 바꾸지 않는 스칼라 · 길이 비례식이라 위치와 길이 어디에나 쓰이고, 위치 좌표(page-local EMU · content px · screen px)의 부호 · 크기는 검사하지 않는다(위 "좌표 범위" 행). 거부를 매체 경계에서 어떻게 다루는지는 각 매체 계약이 정한다.

| 멤버 | 산식 · 반올림 | 입력 정의역 (밖이면 거부) | 코드 |
|------|------|------|------|
| `Emu.toPx(dpi): Px` | `value × (dpi / 914,400)` | 길이 무검사 (음수 허용) · dpi 는 아래 DPI 정의역 | `app/src/main/java/com/starpiece/typen/document/Length.kt:toPx` |
| `Px.toEmu(dpi): Emu` | `value × (914,400 / dpi)`, `Float` 곱 뒤 `Long` 버림 | 픽셀 유한 (NaN · 무한 거부, 부호 · 상한 무검사 — content px 는 화면 크기를 넘는다) · dpi 는 DPI 정의역 | `app/src/main/java/com/starpiece/typen/document/Length.kt:toEmu` |
| `Pt.toPx(dpi): Px` | `value × dpi / 72` | 포인트 무검사 · dpi 는 DPI 정의역 | `app/src/main/java/com/starpiece/typen/document/Length.kt:toPx` |
| `Pt.toEmu(): Emu` | `value × 12,700`, `Float` 곱 뒤 `Long` 버림 | 유한 · 0 이상 · 10000 이하 | `app/src/main/java/com/starpiece/typen/document/Length.kt:toEmu` |
| `Emu.fromRoundedPoints(points: Double): Emu` | 부호 있는 pt → 가장 가까운 EMU, 정확히 .5 는 0 에서 먼 쪽(대칭 — `f(-p) == -f(p)`). 수식 조판 결과처럼 baseline 기준 음수 위치를 담는 값이 쓴다 — [수식 Spec](../formula/formula-spec.md) FML-INV4 | 유한 · 절댓값 10000 이하 (음수 허용) | `app/src/main/java/com/starpiece/typen/document/Length.kt:fromRoundedPoints` |
| `Emu.toWholePoints(): Long` | 가장 가까운 정수 point, 정확히 .5 는 올림 — `(value + 6,350) / 12,700`, `Float` 를 거치지 않는 정수 산식. PDF 페이지 박스가 쓴다 — [Export Spec](../export/export-spec.md) INV-EX7 | 0 이상 | `app/src/main/java/com/starpiece/typen/document/Length.kt:toWholePoints` |
| `Pt.toTextSizePx(dpi): Px` | `value × (dpi / 72)` — Paint 의 글자 크기 픽셀. `Pt.toPx` 와 연산 순서가 달라 래스터 DPI 에서 1 ulp 다를 수 있는 별개 계약이다(측정 정준 DPI 72 에서는 반 포인트 글자 크기마다 같다) | 검사 없음 | `app/src/main/java/com/starpiece/typen/document/Length.kt:toTextSizePx` |
| `Pt.toEmuExact(): Double` | `value × 12,700` 을 반올림 없이 — 반폭 · 선 돌출량처럼 결과를 직접 올림 · 반올림하는 기하 산식의 입력 | 검사 없음 | `app/src/main/java/com/starpiece/typen/document/Length.kt:toEmuExact` |
| DPI 정의역 (dpi 를 받는 위 세 환산 공통 — `toTextSizePx` 제외) | 유한 · 72(`Px.MIN_DPI`) 이상 · 800(`Px.MAX_DPI`) 이하 (DPI 0 은 하한으로 거부). 들어오는 DPI 는 매체 래스터 DPI(화면 density × 160 · PDF · 썸네일 72 — [Renderer Spec](../renderer/renderer-spec.md) §8.2), 텍스트 측정의 정준 DPI 72, 이미지 삽입 원본 크기 DPI 96 이며 값과 권위는 [Overview](../../Overview.md) §5.2 표가 지정한다. DPI 는 길이 단위가 아니라 `Float` 그대로이고, 검증은 환산 멤버 안에서 한다 | — | `app/src/main/java/com/starpiece/typen/document/Length.kt:MIN_DPI` · `:MAX_DPI` |

**2 좌표계 요약** (본 절은 타입 관점만 다룬다 — page-local ↔ TextBlock-local ↔ … 의 전체 좌표 공간 체인 정본은 [Renderer Spec](../renderer/renderer-spec.md) §1.5):

1. **Page-local EMU** (`Emu`) — `RectEMU` / `PointEMU` / `StrokePoint` — Page 좌상단 = `(0, 0)`
2. **Pixel** (`Px`) — `RectPx` / `PointPx` — content px(콘텐츠 캔버스 좌상단 = `(0, 0)`, DPI 변환 · 페이지 원점 가산 후) 또는 screen px(viewport 좌상단 = `(0, 0)` — `PointPx` 의 입력 포인터 위치). 픽셀 타입은 공간을 구분하지 않는다

**상세 구현 위치**:

- 길이 값 타입 · 환산 · 변환 상수 SSoT: `app/src/main/java/com/starpiece/typen/document/Length.kt:Emu` · `:Px` · `:Pt`
- EMU (Page-local): `app/src/main/java/com/starpiece/typen/document/RectEMU.kt:RectEMU`, `app/src/main/java/com/starpiece/typen/document/PointEMU.kt:PointEMU`, `app/src/main/java/com/starpiece/typen/document/StrokePoint.kt:StrokePoint`
- Pixel: `app/src/main/java/com/starpiece/typen/viewport/RectPx.kt:RectPx`, `app/src/main/java/com/starpiece/typen/viewport/PointPx.kt:PointPx`
- 위치 합성: `app/src/main/java/com/starpiece/typen/viewport/PointPx.kt:fromPageLocal`
- DPI 정의역의 상수: `app/src/main/java/com/starpiece/typen/document/Length.kt:MIN_DPI` · `:MAX_DPI`
- Android 타입 변환: `app/src/main/java/com/starpiece/typen/core/rendering/AndroidGeometryConversions.kt`
- 단위를 섞은 코드가 컴파일되지 않음의 검사: `app/src/test/java/com/starpiece/typen/document/LengthUnitMixingTest.kt` (견본 `app/src/test/resources/length-samples/`), 프레임 경로의 감싸기 0 검사: `app/src/test/java/com/starpiece/typen/architecture/LengthBoxingTest.kt`

---

## 4. Permanent-scoped TextFlow [목표 설계]

### 4.1 개념 [목표 설계]

- **TextFlow 는 PermanentPage 에 종속**합니다. 각 PermanentPage 가 자기 흐름을 직접 소유합니다.
- **EphemeralPage 는 부모 PermanentPage 의 흐름의 viewport** 입니다. 자기 흐름을 보유하지 않으며, `flowRange` 로 부모 흐름의 paragraph 인덱스 범위를 가리킵니다.
- **PermanentPage 들 간 텍스트 흐름은 격리**됩니다 — 격리는 "흐름을 잇지 않는다" 입니다. 한 지점에서 일어나는 Backspace / Delete / Insert / 서식 변경 등 편집 작업의 영향 범위는 그 지점을 소유한 PermanentPage 의 `flow` 와 자식 EphemeralPage 들로 한정됩니다. 여러 흐름에 걸친 선택 범위의 편집(범위 삭제 · 서식 적용)은 흐름마다 자기 구간에만 적용되며, 문단을 흐름 너머로 합치거나 옮기지 않고 모든 PermanentPage 를 남깁니다 ([ADR-0134](../../Decisions/ADR-0134-흐름횡단텍스트선택의개방과범위편집의흐름별구간처리.md) — 흐름 구간의 정의와 소비 규칙은 [Editor Spec](../editor/editor-spec.md) §6.3).

### 4.2 격상 (Promotion) — EphemeralPage → PermanentPage [목표 설계]

EphemeralPage `E` 의 `overlays` 에 비텍스트 PageElement (StrokeElement / ShapeElement / ImageElement) 가 추가되면 격상 트리거가 발동합니다. EphemeralPage 의 `overlays.isEmpty()` invariant (I-EP1) 를 유지하기 위해 EphemeralPage 를 새 PermanentPage `E'` 로 전환합니다 (`id = E.id` — 참조 안정성, PageId 승계).

절차 알고리즘(char range 추출 + paragraph split 세부, following 자식 재귀속 산식, staged 검증·재유도 순서)은 본 명세의 소관이 아닙니다 — 알고리즘 지식의 소유 층은 [layout-engine Spec §7.2](../layout-engine/layout-engine-spec.md#72-atomic-알고리즘-staged-document-commit-or-throw-계약)·[§7.3](../layout-engine/layout-engine-spec.md#73-격상-후-cascading-reflow-계약) 하나입니다 (§1.1 자기 범위 선언 — LayoutEngine 알고리즘 배제, [ADR-0030](../../Decisions/ADR-0030-격상산출물의배치와읽기순서보존계약.md)). 본 절은 격상으로 **모델 상태가 어디로 귀속되는가**만 기술합니다.

- **흐름 분리**: `E'.flow` 는 `E.flowRange` 가 가리키던 `P.flow` 의 **가운데 + 꼬리** paragraph 들로 구성됩니다 — 격상 대상 이후 문서 끝까지가 통째로 새 흐름이 됩니다. `P.flow` 에는 **머리**(격상 대상 이전 paragraph 들)만 남습니다. 두 흐름은 paragraph 인스턴스를 공유하지 않습니다 (I-FP1, SSoT). `E.flowRange` 가 paragraph 경계에 정렬되지 않은 경우(char range 중간 절단) paragraph split 이 함께 일어나며, 분할로 새로 발급되는 ParagraphId 는 Document 차원 유일성(I-D7)을 만족합니다.
- **자식 재귀속**: `P.ephemeralPageIds` 에서 `E` **직후 이후** 위치의 자식 EphemeralPage 들(following)이 전량 `E'` 의 자식으로 이동합니다 — following 이 cover 하던 영역이 이제 `E'.flow` 의 일부이므로, cover 하는 자식도 함께 옮겨야 각 PermanentPage 의 cover 합집합 invariant(I-PP3)가 유지됩니다. `E` 이전(preceding) 자식만 `P` 에 남습니다. 이동한 자식들의 `flowRange` 는 `E'` 기준 상대 인덱스로 재사상됩니다.
- **PageSettings 승계**: `E'.pageSettings = E.pageSettings.copy()` — 이미 부모 사본이었으므로 그대로 스냅숏 승계합니다 (I-FP4).
- **overlays**: `E'.overlays = E.overlays + 격상 트리거 element` (I-EP1 정합 — 빈 list + 신규 1개).
- **배치**: `Document.pages` 에서 `E` 인스턴스가 있던 자리에 `E'` 가 놓이고, 이동한 following 자식들은 그 직후에 연속 배치됩니다(I-D4). 이 배치는 격상 전 시각 페이지 순서를 보존합니다 — 유일 권위는 [Overview §5.2](../../Overview.md#52-ssot-지정)의 `Document.pages` 인덱스입니다.
- **최종 자식 chain 의 권위**: 위 재귀속은 절차 중간의 정합 산출이며, 최종 `E'.ephemeralPageIds` 의 존재 여부 · 개수 · `flowRange` 를 결정하는 것은 격상 직후 `E'` 에 대해 수행되는 cascading reflow 입니다(§4.3, layout-engine Spec §7.3). `E'.flow` 가 자기 fit 영역에 전부 들어가면 이동했던 자식은 자연 병합되어 소멸합니다 — 콘텐츠는 `E'.flow` 가 전량 보유하므로 데이터 유실이 아닙니다.

격상 결과: `P` 와 `E'` 는 paragraph 인스턴스를 공유하지 않으며 (I-FP1), 두 PermanentPage 의 흐름은 완전히 격리됩니다(§4.1).

### 4.3 자동 생성 (Auto-Creation) — EphemeralPage 생성 [목표 설계]

PermanentPage `P` 의 `flow.paragraphs` 가 `P` 의 boundary (페이지 콘텐츠 영역) 를 초과하면, LayoutEngine 이 EphemeralPage 를 자동 생성합니다. 새 EphemeralPage `E` 는:

- `id` — `P` 의 기존 자식 chain(`P.ephemeralPageIds`) 을 순번대로 재사용하며, chain 증가분만 새 `PageId` 를 발급합니다 (감소분의 id 는 문서에서 소멸하고 재등장하지 않습니다)
- `pageSettings = P.pageSettings` 사본
- `overlays = emptyList()`
- `flowRange = ` 초과 영역의 char-level 범위 `(startParaIndex, startCharInPara, endParaIndex, endCharInPara)`

paragraph 가 단일 페이지 안에 들어가는 정상 케이스에서는 `flowRange` 가 paragraph 경계로 정렬됩니다 (`startCharInPara == 0`, `endCharInPara == 0`). paragraph 한 페이지 초과 케이스에서는 `flowRange` 가 줄 분할 위치의 char offset 을 가리킵니다.

`P.ephemeralPageIds` 에 `E.id` 가 추가되며, `Document.pages` 에 `P` 의 마지막 자식 다음 위치 (또는 `P` 의 직후 위치, 자식이 없을 때) 에 `E` 가 삽입됩니다.

LayoutEngine 의 boundary 검출 / 생성 시점 / 분할 정책은 별도 명세 영역입니다.

### 4.4 자동 소멸 (Auto-Disposal) — EphemeralPage 제거 [목표 설계]

EphemeralPage `E` 의 `flowRange` 가 빈 범위 (`(startParaIndex, startCharInPara) == (endParaIndex, endCharInPara)`) 가 되어 더 이상 char range 를 보유하지 않으면, LayoutEngine 이 `E` 를 자동 제거합니다.

- `Document.pages` 에서 `E` 제거
- 부모 `P.ephemeralPageIds` 에서 `E.id` 제거
- 후속 자식 EphemeralPage 들의 `flowRange` 는 그대로 유지 (paragraph 인덱스 / char offset 자체는 `P.flow.paragraphs` 에 변동 없음)

자동 소멸은 LayoutEngine 의 책임이며, 모델은 결과 상태만 표현합니다.

---

## 5. Invariants [계약]

본 절은 모델이 정적으로 보장해야 하는 invariant 를 정의합니다. 위반 시 모델 상태는 illegal 입니다. 강제는 두 층으로 나뉩니다 — 각 모델 클래스의 `init` 블록(생성 시점)과 관계 검증 진입점 `DocumentValidator.validate` 이며, 항목별 소재는 각 하위 절의 코드 대응이 지목합니다. 코드에 `invariantId` 문자열을 갖지 않는 항목(타입 체계·다른 불변식의 결합으로 성립하거나 타 문서에 절차를 위임한 항목)은 해당 표 행에 `(코드 ID 문자열 없음)` 으로 병기합니다.

대표 코드 대응: `app/src/main/java/com/starpiece/typen/document/model/DocumentValidator.kt:validate`

### 5.1 Document level [계약]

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

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/model/DocumentValidator.kt:validate` (진입점) · `app/src/main/java/com/starpiece/typen/document/model/domain/validation/DocumentInvariantValidator.kt:validateD6IdsUnique` (I-D6) · `app/src/main/java/com/starpiece/typen/document/model/domain/validation/DocumentInvariantValidator.kt:validateD7ParagraphIdUnique` (I-D7) · `app/src/main/java/com/starpiece/typen/document/model/domain/validation/DocumentInvariantValidator.kt:validateD8RunIdUnique` (I-D8)

### 5.2 Page level (공통) [계약]

| ID | Invariant |
|----|-----------|
| **I-P1** | `id` 유일 (코드 ID 문자열 없음) |
| **I-P2** | `pageSettings` 유효 (`margins` 의 합이 `pageSize` 안에 fit) |
| **I-P3** | `overlays` 의 element id 유일 + `zOrder` 정의됨 |
| **I-P4** | (폐기 — I-P5 가 대체) |
| **I-P5** | (폐기 — I-P6 이 대체) |
| **I-P6** | 도형·이미지의 잉크 경계(`inkBoundsEmu` — 표시 rect 를 도형 외곽선 · 이미지 테두리의 선 잉크 돌출량만큼 넓힌 경계, §3.9 · §11)는 페이지 사각형 안이다 — 페이지보다 큰 축은 페이지를 덮는다. 손글씨는 페이지와 부분 교차를 허용하며, 용지 변경으로 완전히 밖에 놓일 수 있다 — 올가미 묶음 이동은 더 넘치지 않게만 막는다([LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §19.7) (UI 발행 경계에서 집행 — 아래 비고) |

I-P1 은 코드 ID 문자열 없음 — `Document`/`PageElement` 등의 컴파일 타임 `PageId` 타입 사용과 I-D6 (PageId 유일) 조합으로 성립한다. I-P2 는 문면 그대로이며, `pageSize` 를 바꾸는 생성 경로가 `PageSettings.withPageSize` (§3.10) 로 수렴한다 (여백만 바꾸는 경로의 clamp 는 그 소유자가 따로 진다). I-P6 은 생성자·`DocumentValidator`·로드가 검증하거나 보정하는 불변식이 아니라 **UI 발행 경계에서 집행하는 규칙**이다 — 도형·이미지를 바꾸는 조작의 커밋(이동은 조작 중 페이지 변에서 멈추고 리사이즈·crop 은 변에 닿아 벽을 따라 미끄러지며, 회전을 포함한 모든 커밋은 놓는 순간 페이지 안으로 평행 이동 — [editor Spec](../editor/editor-spec.md) §30), 스타일 변경 커밋(editor Spec §30.6), 도형 그리기 확정([shape Spec](../shape/shape-spec.md) §4.4), 이미지 삽입 배치 확정(삽입 사각형을 처음부터 페이지 안에서 만든다 — [image Spec](../image/image-spec.md) §12.2), 용지 크기·방향 변경 명령(`translatedIntoPage` — [layout-engine Spec](../layout-engine/layout-engine-spec.md) §19)이 페이지 안으로 들인다. 모델과 로드 경로는 페이지 밖 좌표를 그대로 표현한다(기존 문서를 열 때 보정하지 않는다). 판정 산식은 [layout-engine Spec](../layout-engine/layout-engine-spec.md) §19 의 `ElementPagePlacement` 가 단일 소유한다.

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/model/PermanentPage.kt:PermanentPage` (I-P3 `init` 블록 + I-P6 집행 위치 명시 KDoc) · `app/src/main/java/com/starpiece/typen/document/layout/ElementPageTranslation.kt:translatedIntoPage` (I-P6 — 용지 변경) · `app/src/main/java/com/starpiece/typen/document/model/PageElement.kt:inkBoundsEmu` (I-P6 판정 입력) · `app/src/main/java/com/starpiece/typen/document/PageSettings.kt:PageSettings` (I-P2, `init` 블록)

### 5.3 PermanentPage 전용 [계약]

| ID | Invariant |
|----|-----------|
| **I-PP1** | `flow` 항상 존재 (빈 흐름이라도 보유, nullable 아님) |
| **I-PP2** | `ephemeralPageIds` 의 모든 PageId 는 `Document.pages` 안 EphemeralPage 인스턴스에 대응 |
| **I-PP3** | 자기 `flow.paragraphs` 중 부모가 직접 표시하는 선두 구간과 자식 EphemeralPage 들의 `flowRange` 가 합쳐져 `[(0,0), (paragraphs.size, 0))` 전체를 cover. 자식이 존재하면 (a) 자식 chain 은 사전순 연속 (I-PP4), (b) 마지막 자식의 `(endParaIndex, endCharInPara) == (paragraphs.size, 0)`, (c) 첫 자식의 start 는 부모가 직접 표시하는 구간의 끝(fit 경계) — fit 경계는 측정 산출물로 모델에 저장되지 않으므로 (c) 의 접합 정확성은 LayoutEngine 이 보장하며([LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §4.4), 모델 차원 검증은 (a)(b) 와 기존 불변식(I-EP3/I-EP4)의 결합으로 첫 자식 start 의 유효 구간만 강제한다 |
| **I-PP4** | 자식 EphemeralPage 들의 `flowRange` 는 char-level 순서대로 정렬, 겹침 없음, gap 없음 — 인접 EphemeralPage 의 `(endParaIndex, endCharInPara)` == 다음 EphemeralPage 의 `(startParaIndex, startCharInPara)` |

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/model/domain/validation/DocumentInvariantValidator.kt:validatePermanentPageRelations`

### 5.4 EphemeralPage 전용 [계약]

| ID | Invariant |
|----|-----------|
| **I-EP1** | `overlays.isEmpty()` — 비텍스트 PageElement 추가 시 격상 트리거 (§4.2) |
| **I-EP2** | `pageSettings` 는 부모 PermanentPage 의 `pageSettings` 사본 (snapshot, 불변) |
| **I-EP3** | `flowRange` 의 `(startParaIndex, startCharInPara) <= (endParaIndex, endCharInPara)` 사전적 비교. 빈 범위 (`==`) 허용. primary constructor 의 `init` 블록에서 검증 |
| **I-EP4** | `flowRange` 의 char range 가 부모 `PermanentPage.flow.paragraphs` 안 유효 — `endParaIndex <= flow.paragraphs.size` 이며, `endParaIndex < flow.paragraphs.size` 인 경우 `endCharInPara <= flow.paragraphs[endParaIndex].textLength`, `endParaIndex == flow.paragraphs.size` 인 경우 `endCharInPara == 0`. 동일 패턴 start (`startParaIndex < flow.paragraphs.size` 인 경우 `startCharInPara <= flow.paragraphs[startParaIndex].textLength`, `startParaIndex == flow.paragraphs.size` 인 경우 `startCharInPara == 0`) |

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/model/EphemeralPage.kt:EphemeralPage` (`init` 블록 — I-EP1 · I-P3) · `app/src/main/java/com/starpiece/typen/document/model/FlowRange.kt:FlowRange` (`init` 블록 — I-EP3) · `app/src/main/java/com/starpiece/typen/document/model/domain/validation/DocumentInvariantValidator.kt:validatePermanentPageRelations` (I-EP2 · I-EP4)

### 5.5 TextFlow 전용 [계약]

| ID | Invariant |
|----|-----------|
| **I-TF1** | 각 TextFlow 인스턴스는 정확히 하나의 PermanentPage 에만 owned (공유 금지) |
| **I-TF2** | `paragraphs` 는 비어있을 수 있다 (빈 흐름) |
| **I-TF3** | `paragraphs` 안 ParagraphId 유일 |
| **I-TF4** | 각 Paragraph 인스턴스는 정확히 하나의 TextFlow 의 `paragraphs` 안에만 등장 (객체 동일성 — IdentityHashMap 기반 검증). 동일 paragraph 인스턴스가 두 TextFlow 또는 동일 TextFlow 의 다른 위치에 동시 등장 금지 |

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/model/domain/validation/DocumentInvariantValidator.kt:validateTF1TextFlowSingleOwner` (I-TF1) · `app/src/main/java/com/starpiece/typen/document/model/TextFlow.kt:TextFlow` (`init` 블록, I-TF3) · `app/src/main/java/com/starpiece/typen/document/model/domain/validation/DocumentInvariantValidator.kt:validateTF4ParagraphSingleOwner` (I-TF4)

### 5.6 Paragraph 전용 [계약]

| ID | Invariant |
|----|-----------|
| **I-PA1** | `runs` 는 비어있을 수 있다 (코드 ID 문자열 없음) |
| **I-PA2** | `runs` 안 RunId 유일 |
| **I-PA3** | `format` 유효 (alignment 값 enum 안 등) (코드 ID 문자열 없음) |
| **I-PA4** | 표시 형식이 블록인 수식 Run 이 든 단락은 Run 이 그 하나뿐이다(빈 carrier 도 두지 않는다 — 블록 수식 문단) |

I-PA1 / I-PA3 은 코드 ID 문자열 없음 — `Paragraph` 의 `runs: List<Run>` 타입(빈 리스트 허용)과 `ParagraphFormat` 의 모델 정의로 성립한다.

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/model/Paragraph.kt:Paragraph` (I-PA2 · I-PA4, `init` 블록 — 역직렬화도 이 생성자를 거쳐 I-PA4 위반 문서는 열리지 않는다)

### 5.7 Run 전용 [계약]

| ID | Invariant |
|----|-----------|
| **I-R1** | `text` 는 빈 문자열 가능 — 빈 문단의 문자 서식 carrier 로 쓰이며 `.typen` 에 그대로 실린다(문단당 최대 1개). carrier 를 유지·시드·정리하는 절차 불변식은 [editor Spec I-EE1 (§20)](../editor/editor-spec.md) 이 소유한다 — 본 항은 값 허용 범위만 규정한다 |
| **I-R2** | `format` 유효 |
| **I-R3** | `formula` 가 있으면 `text` 는 정확히 U+FFFC 1 자다 — 위반은 생성 시점에 `DomainInvariantViolation`(불변식 ID `I-R3`)으로 거부한다(문서 열기에서는 로드 실패) |

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/model/Run.kt:Run`

### 5.8 PageElement 전용 [계약]

| ID | Invariant |
|----|-----------|
| **I-PE1** | `bounds.width > 0 && bounds.height > 0` |
| **I-PE3** | writer 는 각 element 의 `zOrder` 를 그 종류가 속한 겹침 층 값(`StackingTier.of(element).zOrder` — 도형·이미지 0 · 손글씨 1)으로 기록한다. 모델과 검증기는 이 값을 강제하지 않으며, 층 값을 어긴 문서는 `.typen` reader 가 로드 시 관용 정규화한다(§3.9 로드 정규화) (코드 ID 문자열 없음) |
| **I-PE4** | 같은 겹침 층(같은 `zOrder`) 안의 합성 순서는 `overlays` 리스트 순서다 — 앞 원소가 아래. 합성 순서 전체는 `inCompositionOrder` 가 정의한다(§3.9) (코드 ID 문자열 없음) |
| **I-BK1** | 같은 원본 키 인스턴스는 한 본문 저장소 안에서 언제나 같은 원본이다 — 원본이 바뀌면 새 키를 발급한다. 이미 다른 원본 인스턴스로 고정된 키에 고정하면 `IllegalStateException`, 같은 인스턴스면 고정 상태는 그대로(§12.4) (코드 ID 문자열 없음) |
| **I-BK2** | 한 번의 읽기(컨테이너 하나를 여는 호출) 안에서 같은 참조 키(`raw`)는 원본 키 인스턴스 하나다 — 같은 이미지의 여러 배치가 키 · 원본을 공유한다(§12.1) (코드 ID 문자열 없음) |
| **I-BK3** | 원본 키는 본문 저장소 · 캐시 밖에서 같음의 근거가 아니다 — `equals` · `hashCode` 를 재정의하지 않고(인스턴스 정체성), 생성은 `BodyKey` 의 `newStroke` · `newMedia` 만 한다(§12.1) (코드 ID 문자열 없음) |
| **I-BK4** | 본문 저장소 · 비트맵 캐시는 원본 키를 약하게 쥔다 — 키를 쥔 값(문서 값 · Undo/redo 스냅샷 · 진행 중인 작업)이 모두 사라지면 그 원본이 풀린다(§12.4) (코드 ID 문자열 없음) |
| **I-BK5** | 컨테이너 원본을 상주로 올려 두는 것은 `load` 뿐이다(고정은 `pin` · `pinRetainedOutside`) — `require` · `verify` · 저장의 출처 조회(`originOf`)는 읽은 원본을 남기지 않는다. `evictExcept` 는 올려 둔 원본만 내리고 고정 원본은 건드리지 않으며 내린 수를 돌려준다(§12.4) (코드 ID 문자열 없음) |
| **I-SP1** | (폐기 — I-SP2 가 대체) |
| **I-SP2** | 획 점의 page-local 절대 위치는 원점(`bounds` 좌상단)과 상대 좌표를 정수 EMU(`Emu`)로 한 번 더한 값이며, 잉크 · 판정 · 저장 · 매체 출력의 픽셀 변환은 그 절대 값에 한 번 한다 — 원점 · 상대를 따로 변환해 더하지 않는다. 예외는 화면 전용 강조 글로우 하나다: 위치와 무관한 경로를 다시 쓰려고 원점 0 의 상대 점 열로 펼치고 원점은 그릴 때 따로 옮긴다(차는 부동소수 반올림 수준 — [ADR-0304](../../Decisions/ADR-0304-획강조글로우면경로는획원점기준좌표로펼쳐같은모양이면재사용하고위치는그릴때옮긴다.md))(§12.2) (코드 ID 문자열 없음) |
| **I-LOD1** | 같은 원본 → 같은 획 LOD — 생성 산식은 정수 · IEEE 기본 산술(`+` · `−` · `×`) · 비교 · 반올림만 쓴다(§12.3). 이미지 LOD 는 기기 코덱에 따라 바이트가 다를 수 있다 (코드 ID 문자열 없음) |

I-BK1 ~ I-BK4 · I-SP2 · I-LOD1 은 `DocumentValidator` 가 검증하지 않는다 — 원본 키 · 저장소 · LOD 생성기의 구조와 단위 가드가 성립시킨다.

I-PE3 / I-PE4 는 코드 ID 문자열 없음 — I-PE3 은 생산자 세 곳(`StrokeElement.create` · 도형 builder · 이미지 builder)이 `StackingTier` 값을 쓰는 writer 정책이고 reader 의 관용 정규화(`normalizedStacking`)가 짝을 이루며, I-PE4 는 `inCompositionOrder` 의 stable 정렬로 성립한다. 두 항목 모두 `DocumentValidator` 가 검증하지 않는다 — 층 값을 어긴 모델 인스턴스도 생성·검증을 통과한다.

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/model/StrokeElement.kt:StrokeElement` · `app/src/main/java/com/starpiece/typen/document/model/ShapeElement.kt:ShapeElement` · `app/src/main/java/com/starpiece/typen/document/model/ImageElement.kt:ImageElement` (자식 3 종 공통 `init` 블록, I-PE1) · `app/src/main/java/com/starpiece/typen/document/StackingTier.kt:StackingTier` (I-PE3) · `app/src/main/java/com/starpiece/typen/document/model/Document.kt:normalizedStacking` (I-PE3 reader 짝) · `app/src/main/java/com/starpiece/typen/document/model/PageElement.kt:inCompositionOrder` (I-PE4)

### 5.9 Promotion / Flow Separation [계약]

| ID | Invariant |
|----|-----------|
| **I-FP1** | 격상 = 흐름 분리. 부모 `P.flow` 와 새 `E'.flow` 는 paragraph 인스턴스를 공유하지 않음 (SSoT) |
| **I-FP2** | 격상 시 격상 대상 이후 자식 EphemeralPage(following) 전량이 `E'` 로 재귀속되고 `flowRange` 가 `E'` 기준으로 재사상됨 (§4.2 모델 전이 — 절차는 [layout-engine Spec §7.2](../layout-engine/layout-engine-spec.md#72-atomic-알고리즘-staged-document-commit-or-throw-계약) 위임) (코드 ID 문자열 없음) |
| **I-FP3** | 격상 시 PageId 승계 (참조 안정성: `E.id == E'.id`) |
| **I-FP4** | 격상 시 PageSettings 사본 (snapshot, 부모와 분리 — 격상 후 부모의 PageSettings 변경이 `E'` 에 전파되지 않음) (코드 ID 문자열 없음) |
| **I-FP5** | PermanentPage 들 간 흐름 격리 (I-TF1 로 자연 보장) |

I-FP2 / I-FP4 는 코드 ID 문자열 없음 — 절차는 [layout-engine Spec §7.2](../layout-engine/layout-engine-spec.md) 위임(I-FP2), PageSettings 사본 승계는 §4.2 모델 전이 서술로 성립한다(I-FP4).

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/model/EphemeralPage.kt:EphemeralPage` (I-FP3, `init` 블록 주석)

---

## 6. 책임 분배 [위임]

모듈 사이의 책임 분배는 본 문서가 정의하지 않습니다. 정본은 [Overview](../../Overview.md) 의 모듈 지도입니다.

본 문서는 자기 모델이 **의존하는** 타 모듈 API 를 §10.2 Outbound 로, **제공하는** 타입을 §10.1 Inbound 로만 표현합니다.

---

## 7. 본 명세의 범위 [위임]

본 문서는 **Domain Model 정적 구조**만 명세합니다. 다음은 별도 명세 영역입니다.

- **LayoutEngine 알고리즘 명세**: boundary 검출 / EphemeralPage 자동 생성 정책 / Reflow 알고리즘 / 격상 시 자식 재인덱싱 atomicity 보장
- **Editor 호출 패턴 명세**: 격상 트리거 detection 시점 / 인스턴스 교체 프로토콜 / cursor 위치 보존 / Backspace 영향 범위 강제
- **RenderingPipeline 합성 알고리즘 명세**: PermanentPage.flow + EphemeralPage.flowRange 결합 렌더링 / overlays 를 합성 순서(§3.9)대로 그리는 절차
- **`.typen` schema 직렬화 형식 명세**: sealed class discriminator 정책 / 식별자 raw 값 형식 / forward compatibility 정책
- **테스트 전략 명세**: invariant 정적 검증 / 격상 알고리즘 단위 테스트 / 시각 회귀

---

## 8. 참고 [위임]

### 8.1 관련 코드 위치 [계약]

| 모듈 | 경로 |
|------|-----------|
| Domain document model | `app/src/main/java/com/starpiece/typen/document/model/` |
| EMU 좌표 · 변형 값 타입 (§3.13) | `app/src/main/java/com/starpiece/typen/document/PointEMU.kt` · `app/src/main/java/com/starpiece/typen/document/RectEMU.kt` · `app/src/main/java/com/starpiece/typen/document/ElementTransform.kt` |
| Pixel 좌표 값 타입 (§3.13.4 · §3.13.5) | `app/src/main/java/com/starpiece/typen/viewport/` |
| 길이 값 타입 · 단위 환산 SSoT (§3.13.6) | `app/src/main/java/com/starpiece/typen/document/Length.kt:Emu` · `:Px` · `:Pt` |
| 원본 키 · 원본 · LOD · 본문 저장소 (§12) | `app/src/main/java/com/starpiece/typen/document/BodyKey.kt` · `app/src/main/java/com/starpiece/typen/document/Body.kt` · `app/src/main/java/com/starpiece/typen/document/BodyLookup.kt` · `app/src/main/java/com/starpiece/typen/document/StrokeLod.kt` · `app/src/main/java/com/starpiece/typen/document/ImageLod.kt` · `app/src/main/java/com/starpiece/typen/document/model/domain/body/` |

### 8.2 관련 명세 [위임]

- [.typen 형식 Spec](../file-format/file-format-spec.md) — `referenceKey` 형식, media 파트 명명 규칙

---

## 9. 관련 ADR [위임]

| ADR | 제목 | 본 문서와의 관계 |
|---|---|---|
| [ADR-0023](../../Decisions/ADR-0023-오버플로cover불변식합집합모델확정.md) | 오버플로 페이지 cover 불변식의 합집합 모델 확정 | §5.3 I-PP3 이 "첫 자식 start == (0,0) 강제" 가 아니라 합집합 모델(부모 표시 구간 + 자식 union = 전체 cover)로 정의되는 근거 — line 수준 보존은 ADR-0058 참조 |
| [ADR-0025](../../Decisions/ADR-0025-오버플로자식EphemeralPage식별자의reflow간안정성.md) | 오버플로 자식 EphemeralPage 식별자의 reflow 간 안정성 (순번 재사용) | §4.3 의 EphemeralPage `id` 발급 규칙(신규 발급 → chain 순번 재사용)의 근거 |
| [ADR-0030](../../Decisions/ADR-0030-격상산출물의배치와읽기순서보존계약.md) | 격상 산출물의 배치·읽기 순서 보존 계약 (split 동형 동반 이관) | §4.2 의 following 자식 전량 재귀속 모델(I-FP2)과, 절차 알고리즘의 소유 층을 layout-engine Spec 하나로 좁힌 §4.2 서술 범위 축소의 근거 |
| [ADR-0036](../../Decisions/ADR-0036-페이지표시슬라이스단일생산자계약.md) | 페이지 표시 슬라이스 단일 생산자 계약 | §3.4/§3.6 이 규정하는 `flowRange` 와, 렌더 / hit-test / caret·selection 이 공유하는 단일 생산자(`LayoutEngine.computePageTextSlice`)의 관계 근거 — `flowRange` 는 그 생산자의 입력이지 표시 결과 자체가 아니다 |
| [ADR-0038](../../Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅.md) | 표시 경계의 자기정합 — 매체·로드 진입점의 재-layout 채택과 소비측 경계 스냅 | §3.6 말미가 규정하는 `flowRange` 지위 변경(표시 경계의 정본 → cold·로드 경로에서 재-layout 으로 대체되는 파생 힌트)의 결정 근거 — [ADR-0036](../../Decisions/ADR-0036-페이지표시슬라이스단일생산자계약.md) 이 미기재 전제로 두었던 "부모 end 와 자식 start 가 같은 line 격자" 를 성립시키기 위해 이 지위 강등이 필요했다 |
| [ADR-0039](../../Decisions/ADR-0039-레이아웃측정정준DPI의별도이슈분리.md) | 레이아웃 측정 정준 DPI 의 별도 이슈 분리 (기기·매체 무관 줄바꿈 결정론의 이연) | §3.6 이 규정하는 `flowRange` 의 char-level 정의 자체(매체별 측정 DPI 로 인한 격자 발산)는 본 이슈가 손대지 않고 별도 이슈로 이연했음을 명시하는 근거 |
| [ADR-0041](../../Decisions/ADR-0041-빈문단문자서식carrier불변식.md) | 빈 문단 문자 서식 carrier Run 불변식 (엔진의 문단 생성·소거 경로 전량 승계) | §3.8 `text` 행과 §5.7 I-R1 이 빈 `text` 를 빈 문단의 문자 서식 carrier 용도로 수용하고 그 형상이 `.typen` 에 그대로 실린다고 규정하는 근거 — 값 허용 범위만 본 명세가 규정하고 carrier 의 시드·정리 절차 불변식은 editor Spec §20 에 위임한 소유 경계도 이 결정에서 나온다 |
| [ADR-0058](../../Decisions/ADR-0058-표시경계보존불변식과boundarymetric자기검증.md) | 표시 경계 보존 불변식(I-LE3)과 boundary metric 의 산출 원본 자기 검증 (ADR-0038·0055 보완) | §5.3 I-PP3 (c) 가 LayoutEngine 으로 위임한 첫 자식 start 접합의 line 수준 보존을 [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §3.4.2(I-LE3)가 규정하고, boundary metric 의 산출 원본 자기 검증이 같은 측정 밀도의 엔진 세대가 갈리는 구간에서도 그 접합을 성립시키는 근거(측정 밀도가 다른 격자 발산은 범위 밖) |
| [ADR-0059](../../Decisions/ADR-0059-좌표공간체인TextBlocklocal편입과가산규칙소유.md) | 좌표 공간 체인의 TextBlock-local 편입과 가산 규칙 소유 | §1.4 의 TextBlock-local EMU 행이 정의 정본을 [Overview](../../Overview.md) §5.6 에, page-local 과의 가산 규칙 정본을 [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §1.4 에 두는 근거 — 모델에 없는 유령 필드 대신 실존 심볼(`PageTextSlice.topYInContent`)로 교체한 결정과 동일 뿌리 |
| [ADR-0089](../../Decisions/ADR-0089-페이지방향의실효치수저장모델채택.md) | 페이지 방향의 실효 치수 저장 모델 채택 — 방향 필드 폐지와 파생 술어 강등 | §3.10 이 `PageSettings` 에서 방향 필드를 두지 않고 `PageSize.isWide` 파생 술어로 방향을 표현하는 근거, 그리고 `withPageSize` 단일 관문이 §5.2 I-P2 위반 인스턴스의 생성 경로를 막는 규칙의 근거 |
| [ADR-0101](../../Decisions/ADR-0101-용지치수와여백의제품실용범위채택.md) | 용지 치수와 여백의 제품 실용 범위 채택 — 본문 20 mm 양축 보장과 UI 강제 / 모델 무강제 비대칭 | §3.10 `PageMargins.clampedTo(pageSize, minContentEmu)` 가 최소 본문 여유를 파라미터로 받고 그 기본값을 `I_P2_MIN_CONTENT_EMU` 로 두는 근거 — 절사 산식의 소유는 본 모델이고 제품 수치(본문 20 mm)의 소유는 호출자(UI)라는 경계를 고정한다. §5.2 I-P2 와 로드 경로는 이 경계의 바깥이며, 화면 입력 범위 밖 치수·본문 20 mm 미만인 문서도 모델이 그대로 수용한다([editor Spec](../editor/editor-spec.md) §26.4 가 화면 발행 경계를 규정) |
| [ADR-0132](../../Decisions/ADR-0132-overlay겹침순서의겹침층모델과구문서reader관용정규화.md) | overlay 겹침 순서의 겹침 층 모델 — zOrder = 층 값(도형·이미지 0 · 손글씨 1) + 층 안 리스트 순서, 구 문서의 reader 관용 정규화 | §3.9 의 "단일 list + 겹침 층" 정책(`zOrder` 가 렌더 순서의 자유 값이 아니라 겹침 층 값이고 층 안 앞뒤는 리스트 순서라는 규정), `StackingTier` · `inCompositionOrder` 단일 권위, 순서 연산이 같은 층 안에서만 대상 하나를 옮긴다는 규정, `normalizedStacking` 의 구 실효 순서 보존 · identity 보존 · 저장하지 않음, §5.8 I-PE3 · I-PE4 가 writer 정책이고 검증기가 강제하지 않는다는 규정의 결정 근거 — `PageElement` 의 필드 · wire 형상은 이 결정으로 바뀌지 않는다 |
| [ADR-0134](../../Decisions/ADR-0134-흐름횡단텍스트선택의개방과범위편집의흐름별구간처리.md) | 흐름 횡단 텍스트 선택의 개방과 범위 편집의 흐름별 구간 처리 — 구조 보존·비접합 | §4.1 셋째 항(흐름 격리 = 흐름을 잇지 않음)의 결정 근거 — 여러 흐름에 걸친 선택 범위의 편집이 흐름마다 자기 구간에만 적용되고 PermanentPage 를 합치거나 없애지 않으므로, I-FP5(§5.9)의 흐름 격리는 흐름 횡단 편집 아래에서도 그대로 성립한다 |
| [ADR-0139](../../Decisions/ADR-0139-되돌림강조형상의element종류별정책과표시기하합성층소유.md) | 되돌림 강조 형상의 element 종류별 정책과 표시 기하의 합성층 소유 | §3.9 의 `bounds` 의미(변환을 갖는 자식에서 변환 이전 기준 사각형)와 표시 rect(`displayBoundsEmu`)의 자식 종류 분기 소유, §11 "표시 rect" 용어의 근거 — 되돌림 대상이 변경 요소 자체를 운반하고 표시 기하는 합성층이 소유하기로 하면서, 화면에 보이는 외접 사각형의 자식 종류 분기를 모델 계층 한 곳(포괄 갈래 없음)에, 꼭짓점 변환 산식을 `ElementTransform` 한 곳에 둔 결정이다. `PageElement` 의 필드 · 불변식(§5.8) · wire 형상은 이 결정으로 바뀌지 않는다 |
| [ADR-0157](../../Decisions/ADR-0157-PageElement종류분기의포괄갈래금지와종류집합트립와이어.md) | PageElement 종류 분기의 포괄 갈래 금지와 종류 집합 트립와이어 | §3.9 의 종류 분기(`displayBoundsEmu` · `StackingTier.of` · `translatedIntoPage`)가 포괄 갈래 없이 새 자식의 처분을 컴파일로 강제하고, 자식 집합과 wire 이름을 단위 테스트가 봉인하는 근거 |
| [ADR-0162](../../Decisions/ADR-0162-도형이미지배치경계의owner페이지사각형한정과포인터기준페이지전환.md) | 도형·이미지 배치 경계의 owner 페이지 사각형 한정과 포인터 기준 페이지 전환 | §5.2 I-P5(폐기) · I-P6 의 조작 쪽 집행 — 도형·이미지의 배치 경계를 owner 페이지 사각형 안에 두는 규칙의 근거(판정 입력을 표시 rect 로 두던 적용 형태 2항은 ADR-0168 이 부분 대체) |
| [ADR-0163](../../Decisions/ADR-0163-용지변경시도형이미지페이지안밀어넣기와손글씨로드무보정.md) | 용지 변경 시 도형·이미지 페이지 안 밀어 넣기와 손글씨·로드 무보정 | §5.2 I-P6 의 용지 변경 쪽 집행(`translatedIntoPage`)과, 손글씨 제외 · 로드 무보정(모델이 페이지 밖 좌표를 그대로 표현)의 근거 — I-P4 폐기의 결정 근거 |
| [ADR-0168](../../Decisions/ADR-0168-배치판정입력의잉크경계와선폭반영.md) | 배치 판정 입력의 잉크 경계와 선 폭 반영 | §3.9 `inkBoundsEmu` 와 §5.2 I-P6(I-P5 폐기)의 근거 — 판정 입력을 표시 rect 에서 잉크 경계로 바꾸고, 표시 rect 와 그 소비자는 그대로 둔 결정 |
| [ADR-0300](../../Decisions/ADR-0300-묶음선택은한페이지소유이며이동은비악화벽과포인터기준페이지전환을따르고변경은다건원자명령하나다.md) | 묶음 선택은 한 페이지 소유이며 이동은 비악화 벽과 포인터 기준 페이지 전환을 따르고 변경은 다건 원자 명령 하나다 | §3.9 획 잉크 경계를 배치 판정 입력에 넣음(ADR-0168 결정 1항 "손글씨는 배치 대상이 아니다" 의 부분 대체 — 획 경계 산식은 ADR-0306 이 부분 대체) · 묶음 합집합 경계 · `translatedBy` · `StrokeElement.translated` |
| [ADR-0299](../../Decisions/ADR-0299-올가미는보이는잉크에일부라도걸친element를고르고종류필터는후보술어로만작동한다.md) | 올가미는 보이는 잉크에 일부라도 걸친 element 를 고르고 종류 필터는 후보 술어로만 작동한다 | §12.2 `StrokeElement.pointSource`(지우개 · 올가미 공용 판정 점) |
| [ADR-0203](../../Decisions/ADR-0203-이미지원본바이트의문서값운반과도달성회수.md) | 이미지 원본 바이트의 문서 값 운반과 도달성 회수 | (부분 대체 — [ADR-0215](../../Decisions/ADR-0215-문서원본의문서값밖보유와페이지단위컨테이너형식30.md)) 원본 해제를 앱 수명 저장소가 아니라 도달성으로 하는 원칙(§12.4 I-BK4)이 유지된 항의 근거. element 가 바이트를 직접 갖던 형태는 대체되었다 |
| [ADR-0215](../../Decisions/ADR-0215-문서원본의문서값밖보유와페이지단위컨테이너형식30.md) | 문서 원본의 문서 값 밖 보유와 페이지 단위 컨테이너 형식 3.0 | §3.9.1 · §3.9.3 · §12 의 머리 · 원본 분리 — 획 · 이미지 element 가 원본 대신 원본 키와 LOD 를 갖고, 원본은 본문 저장소가 쥐며, 정체성 단위가 원본 키 인스턴스라는 규정의 근거. §12.4 의 끌어올림 · 재결선(3항 — 교체 뒤 출처 전환 · 이력이 쥔 옛 원본 고정)과 보유 공유(`share` — 6항 컨테이너 세션)의 근거 |
| [ADR-0216](../../Decisions/ADR-0216-획LOD의element별벡터형태.md) | 획 LOD 의 element 별 벡터 형태 | §12.3 획 LOD(element 마다 솎은 점 · 정수 상대 좌표 · 필압 단계)의 근거 |
| [ADR-0217](../../Decisions/ADR-0217-원본상주범위와LOD표시.md) | 원본 상주 범위와 LOD 표시 | §12.3 LOD 를 원본이 메모리에 없을 때 화면이 쓰고 PDF · 썸네일은 원본으로만 그린다는 규정(이미지의 "원본이 없을 때만" 은 ADR-0247 이 부분 대체), §12.4 `evictExcept` 가 고정 원본을 내리지 않는다는 규정, §12.5 상주 계획(보이는 페이지 언제나 · 거리순 · 예산)의 근거 |
| [ADR-0218](../../Decisions/ADR-0218-Undo이력원본의메모리보유와Undo깊이상한.md) | Undo 이력 원본의 메모리 보유와 Undo 깊이 상한 | §12.4 I-BK4 의 "Undo/redo 스냅샷이 쥔 키의 원본은 남는다" 의 근거 |
| [ADR-0220](../../Decisions/ADR-0220-LOD는원본이생기는순간만든다.md) | LOD 는 원본이 생기는 순간 만든다 | §3.9.1 · §3.9.3 의 `lod` 가 기본값 없는 필수 값이고, 획 확정 · 이미지 고름 · 2.x 읽기에서 만든다는 §12.3 규정의 근거 |
| [ADR-0221](../../Decisions/ADR-0221-원본조회는렌더매체문맥이운반한다.md) | 원본 조회는 렌더 매체 문맥이 운반한다 | §12.4 원본 조회 포트(`BodyLookup`)를 모델 · 렌더러가 주입받지 않고 렌더 문맥 · 호출 인자로 받는 결선의 근거 |
| [ADR-0224](../../Decisions/ADR-0224-저장은메모리에있는원본을새로부호화하고메모리에없는원본만옮겨쓴다.md) | 저장은 메모리에 있는 원본을 새로 부호화하고 메모리에 없는 원본만 옮겨 쓴다 | §12.4 `BodyOrigins.originOf` 의 출처 규칙 — 메모리(고정 · 상주)에 있으면 `InMemory`, 메모리에 없는 컨테이너 출처만 `Stored` — 의 근거 |
| [ADR-0225](../../Decisions/ADR-0225-원본상주바이트예산은힙상한의16분의1.md) | 원본 상주 바이트 예산은 힙 상한의 1/16 | §12.5 상주 계획의 예산 입력 값의 근거 — 고정 원본도 예산에 센다 |
| [ADR-0226](../../Decisions/ADR-0226-편집화면진입은전본문항목을검증만하고손상이면열지않는다.md) | 편집 화면 진입은 전 본문 항목을 검증만 하고 손상이면 열지 않는다 | §12.4 `verify`(읽어 검증만 하고 남기지 않음)가 포트에 있는 근거 |
| [ADR-0231](../../Decisions/ADR-0231-상주재계획계기는원본구성변화와저장소의고정전환신호다.md) | 상주 재계획 계기는 원본 구성 변화와 저장소의 고정 전환 신호다 | §12.4 `pinTransitions`(문서 변경 없는 고정 ↔ 상주 전환 횟수)가 포트에 있는 근거 |
| [ADR-0232](../../Decisions/ADR-0232-상주계획은지연계획과저장소세대로검증하는페이지기억을쓴다.md) | 상주 계획은 지연 계획과 저장소 세대로 검증하는 페이지 기억을 쓴다 | §12.4 `residencyGeneration` · `evictExcept` 반환값, §12.5 무게 함수 · `pinnedTotal` 입력이 있는 근거 |
| [ADR-0247](../../Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md) | 편집 화면 원본 이미지 비트맵은 그리기 밖에서 디코드하고 준비 전에는 LOD 를 그린다 | §12.3 이미지 LOD 를 원본 비트맵이 준비되기 전에도 화면이 쓴다는 쓰임, §3.9.3 `ImageElement.lod` 행 · §11 LOD 용어의 쓰임 문면 |
| [ADR-0254](../../Decisions/ADR-0254-pagelocal좌표를content픽셀에놓는위치계산은공개위치합성함수하나가맡는다.md) | page-local 좌표를 content 픽셀에 놓는 위치 계산은 공개 위치 합성 함수 하나가 맡는다 | §3.13.1 `RectEMU` 에 값 범위 검증이 없고(음수 = owner page 밖 돌출) §3.13.6 에 최대 EMU 좌표가 없는 근거, §3.13.4 · §3.13.5 픽셀 타입이 위치 합성 함수의 반환 타입인 근거 |
| [ADR-0259](../../Decisions/ADR-0259-Run분할산식은공용함수하나가맡고서로게이트경계보정은호출자가경계정책인자로고른다.md) | Run 분할 산식은 공용 함수 하나가 맡고 서로게이트 경계 보정은 호출자가 경계 정책 인자로 고른다 | §10.1 의 Run 분할 행 — 산식이 모델 하위 모듈(`document/model`)에 있고 두 엔진이 경계 정책 인자만 달리해 부르는 근거 |
| [ADR-0263](../../Decisions/ADR-0263-PDF페이지박스는실효치수를정수반올림한pt다.md) | PDF 페이지 박스는 실효 치수를 정수 반올림한 pt 다 | §3.13.6 환산 멤버 `Emu.toWholePoints` — EMU → 정수 point 반올림 환산을 단위 환산의 권위가 정수 산식으로 맡는 근거(박스 정책은 [Export Spec](../export/export-spec.md) INV-EX7) |
| [ADR-0270](../../Decisions/ADR-0270-삽입이미지의원본형식은PNGJPEGWebP로닫고바이트로판별하며그밖형식은다시부호화한다.md) | 삽입 이미지의 원본 형식은 PNG · JPEG · WebP 로 닫고 바이트로 판별하며 그 밖 형식은 다시 부호화한다 | §12 `BodyKey.newMedia(format)` 가 형식(`MediaFormat`)을 받아 이름의 확장자를 정하는 근거, `ImageElement.mimeType` 의 새 이미지 값 집합 |
| [ADR-0281](../../Decisions/ADR-0281-수식은텍스트흐름안의원자이고인라인은대체문자1자블록은수식하나의문단이며수식끼리독립이다.md) | 수식은 텍스트 흐름 안의 원자이고 인라인은 대체 문자 1 자, 블록은 수식 하나의 문단이며 수식끼리 독립이다 | §3.8 수식 Run · §5.7 I-R3 · §3.7 블록 수식 문단 · §5.6 I-PA4 |
| [ADR-0286](../../Decisions/ADR-0286-수식조각은Run의선택키로싣고형식을41로올린다.md) | 수식 조각은 Run 의 선택 키로 싣고 형식을 4.1 로 올린다 | §3.8 `formula` 필드(메모리 형상은 넷째 필드 — wire 의 선택 키와 이어 주는 것은 Run 직렬화기 한 곳) |
| [ADR-0288](../../Decisions/ADR-0288-블록수식문단은커서자리에넣고안의입력은이웃새문단으로보내며경계병합은빈쪽만지우고서식은넣은자리서식에서가운데정렬로둔다.md) | 블록 수식 문단은 커서 자리에서 나눠 넣고 그 안에서 친 글자는 이웃 새 문단으로 보낸다 | §3.7 블록 수식 문단 — 그 단락을 만들고 잇는 편집 규칙의 결정(규칙의 계약은 editor Spec §36) |
| [ADR-0304](../../Decisions/ADR-0304-획강조글로우면경로는획원점기준좌표로펼쳐같은모양이면재사용하고위치는그릴때옮긴다.md) | 획 강조 글로우 면 경로는 획 원점 기준 좌표로 펼쳐 같은 모양이면 재사용하고 위치는 그릴 때 옮긴다 | §12.2 I-SP2(I-SP1 대체) — 화면 강조 글로우의 원점 따로 옮김 예외 |
| [ADR-0306](../../Decisions/ADR-0306-획잉크경계는LOD렌더곡선의제어점상한으로element만으로산출한다.md) | 획 잉크 경계는 LOD 렌더 곡선의 제어점 상한으로 element 만으로 산출한다 | §3.9 `inkBoundsEmu` 획 갈래(ADR-0300 결정 2 의 획 경계 산식 부분 대체) · 용어 표 "잉크 경계" |
| [ADR-0309](../../Decisions/ADR-0309-도형그리기끝점clamp는배치산식한함수가하고사각형clamphelper는domain에둔다.md) | 도형 그리기 끝점 clamp 는 배치 산식 한 함수가 하고 사각형 clamp helper 는 domain 에 둔다 | §3.13.2 `PointEMU.clampTo` — 사각형 축별 clamp helper 가 domain 점 타입의 멤버인 근거 |
| [ADR-0329](../../Decisions/ADR-0329-길이는단위마다값타입으로나타내고환산은그타입의멤버가맡는다.md) | 길이는 단위마다 값 타입으로 나타내고 환산은 그 타입의 멤버가 맡는다 | §3.13.6 길이 값 타입 `Emu` · `Px` · `Pt` 와 환산 멤버 · 입력 정의역, §3.13.1~§3.13.5 좌표 타입의 성분 타입, §1.4 · §3.10 의 저장 필드 타입(JSON 은 감싼 수 그대로) |
| [ADR-0321](../../Decisions/ADR-0321-앱패키지아래의폴더를모듈로삼고모듈안에서층을나눈다.md) | 앱 패키지 아래의 폴더를 모듈로 삼고 모듈 안에서 층을 나눈다 | §10 — 본 모델의 코드가 같은 모듈의 다른 하위 모듈을 쓰지 않는 하위 모듈 `document/model` 인 근거, 문서 엔티티가 문서 모듈(`document`) 밖으로 나가지 않는 규칙의 근거 |

---

## 10. 공개 인터페이스 [계약]

본 모델의 공개 표면은 `document/model` 의 모델 타입군, 그 검증 진입점, overlay 겹침 순서 함수군(`document/model` 의 `PageElement` · `Document`)입니다 — 대표 심볼은 `app/src/main/java/com/starpiece/typen/document/model/Document.kt:Document` 이며, 제공하는 타입(§10.1)과 의존하는 타 모듈 API(§10.2)로 나누어 규정합니다.

### 10.1 Inbound — 제공하는 타입 [계약]

본 모델이 타 모듈에 제공하는 공개 타입과 함수.

| 타입 | 절 | 코드 대응 |
|---|---|---|
| `Document` | §3.1 | `app/src/main/java/com/starpiece/typen/document/model/Document.kt:Document` |
| `Page` / `PermanentPage` / `EphemeralPage` | §3.2 / §3.3 / §3.4 | `app/src/main/java/com/starpiece/typen/document/model/Page.kt:Page` |
| `TextFlow` / `FlowRange` | §3.5 / §3.6 | `app/src/main/java/com/starpiece/typen/document/model/TextFlow.kt:TextFlow` |
| `Paragraph` / `Run` | §3.7 / §3.8 | `app/src/main/java/com/starpiece/typen/document/model/Paragraph.kt:Paragraph` |
| `FormulaPiece` (`validLayout` · `withLayout`) · `Run.FORMULA_CHAR` · `Run.withFormula` | §3.8 · §5.7 I-R3 | `app/src/main/java/com/starpiece/typen/document/FormulaPiece.kt:FormulaPiece` · `app/src/main/java/com/starpiece/typen/document/model/Run.kt:FORMULA_CHAR` |
| `FormulaLayoutFill` (`fillInvalid` · `retypeset` · `containsFormula` — 문서 단위 수식 결과 채움, `fillParagraph` — 문단의 Run 마다 변환을 적용하고 바뀐 것이 없으면 같은 문단) | §3.8 | `app/src/main/java/com/starpiece/typen/document/model/FormulaLayoutFill.kt:FormulaLayoutFill` |
| `PageElement` (+ `StrokeElement` / `ShapeElement` / `ImageElement`) | §3.9 | `app/src/main/java/com/starpiece/typen/document/model/PageElement.kt:PageElement` |
| `StrokeElement.create` → `NewStroke` · `StrokeElement.originOf` | §3.9.1 | `app/src/main/java/com/starpiece/typen/document/model/domain/model/NewStroke.kt:NewStroke` · `app/src/main/java/com/starpiece/typen/document/model/StrokeElement.kt:originOf` |
| `BodyKey` / `StrokeBodyKey` / `MediaBodyKey` · `BodyKey.newStroke` / `BodyKey.newMedia` · `BodyKeyInterner` (원본 키 발급) | §12.1 | `app/src/main/java/com/starpiece/typen/document/BodyKey.kt:newStroke` · `:newMedia` · `app/src/main/java/com/starpiece/typen/document/BodyKey.kt:BodyKeyInterner` |
| `Body` / `StrokeBody` (`fromAbsolute`) / `MediaBody` · `StrokePointSource` / `StrokePointSource.ofAbsolute` (원본 · 점 열) | §12.2 | `app/src/main/java/com/starpiece/typen/document/Body.kt:StrokeBody` · `app/src/main/java/com/starpiece/typen/document/StrokePointSource.kt:ofAbsolute` |
| `StrokeLod` / `ImageLod` · `StrokeLodFactory` · `ImageLodEncoder` (LOD · 생성기 · 이미지 인코더 포트) | §12.3 | `app/src/main/java/com/starpiece/typen/document/model/StrokeLodFactory.kt:StrokeLodFactory` · `app/src/main/java/com/starpiece/typen/document/ImageLod.kt:ImageLod` · `app/src/main/java/com/starpiece/typen/document/ImageLodEncoder.kt:ImageLodEncoder` |
| `BodyLookup` / `BodyPinning` / `BodyResidency` / `BodyOrigins` / `BodyStore` · `BodyWeight` · `MemoryBodyStore` · `BodyUnavailableException` · `Document.bodyKeys` · `Page.bodyKeys` · `Body.memoryWeight` · `ResidencyPlan.plan` · `PageWeight` · `ResidencyPlan` (원본 조회 · 고정 · 적재 · 검증 · 축출 · 무게 · 고정 전환 · 상주 세대 · 출처 · 보유 공유 포트 · 메모리 저장소 · 원본 키 집합 · 상주 계획) | §12.1 · §12.4 · §12.5 | `app/src/main/java/com/starpiece/typen/document/BodyLookup.kt:BodyStore` · `app/src/main/java/com/starpiece/typen/document/model/domain/body/MemoryBodyStore.kt:MemoryBodyStore` |
| `ShapeElement.translated` / `ImageElement.translated` (offset 이동 사본) | §5.2 I-P6 | `app/src/main/java/com/starpiece/typen/document/model/ShapeElement.kt:translated` · `app/src/main/java/com/starpiece/typen/document/model/ImageElement.kt:translated` |
| `unionInkBoundsEmu` · `unionDisplayBoundsEmu` (묶음 합집합 경계) · `translatedBy` · `StrokeElement.translated` (종류별 평행 이동 사본) | §3.9 | `app/src/main/java/com/starpiece/typen/document/model/PageElement.kt:unionInkBoundsEmu` · `app/src/main/java/com/starpiece/typen/document/model/PageElement.kt:translatedBy` · `app/src/main/java/com/starpiece/typen/document/model/StrokeElement.kt:translated` |
| `StrokeElement.pointSource` (획 판정 점 — 상주하면 원본, 아니면 LOD. 지우개 · 올가미 공용) | §12.2 | `app/src/main/java/com/starpiece/typen/document/model/StrokeElement.kt:pointSource` |
| `inkBoundsEmu` (잉크 경계 — 배치 판정 입력) · `ShapeElement.inkOutsetEmu` / `ImageElement.inkOutsetEmu` (선 잉크 돌출량) | §3.9 · §5.2 I-P6 | `app/src/main/java/com/starpiece/typen/document/model/PageElement.kt:inkBoundsEmu` · `app/src/main/java/com/starpiece/typen/document/model/ShapeElement.kt:inkOutsetEmu` · `app/src/main/java/com/starpiece/typen/document/model/ImageElement.kt:inkOutsetEmu` |
| `StackingTier` (겹침 층 배정) | §3.9 · §5.8 | `app/src/main/java/com/starpiece/typen/document/StackingTier.kt:StackingTier` |
| `inCompositionOrder` (합성 순서) | §3.9 · §5.8 | `app/src/main/java/com/starpiece/typen/document/model/PageElement.kt:inCompositionOrder` |
| `OverlayReorder` / `canReorder` / `reordered` / `enabledReorders` (순서 연산 · 활성 질의) | §3.9 | `app/src/main/java/com/starpiece/typen/document/OverlayReorder.kt:OverlayReorder` · `app/src/main/java/com/starpiece/typen/document/model/PageElement.kt:canReorder` · `:reordered` · `app/src/main/java/com/starpiece/typen/document/model/Document.kt:enabledReorders` |
| `normalizedStacking` (겹침 층 로드 정규화) | §3.9 · §5.8 | `app/src/main/java/com/starpiece/typen/document/model/Document.kt:normalizedStacking` |
| `splitRunsAtCharOffset` / `RunSplitBoundary` (Run 분할 산식 — 편집 엔진의 문단 분할과 레이아웃 엔진의 격상 문단 범위 추출이 함께 쓴다. 분할 위치 규칙은 호출자가 고른다: 편집 `RunSplitBoundary.CodeUnit` · 레이아웃 `RunSplitBoundary.SurrogatePairSafe`) | §3.8 | `app/src/main/java/com/starpiece/typen/document/model/Paragraph.kt:splitRunsAtCharOffset` · `app/src/main/java/com/starpiece/typen/document/model/RunSplit.kt:RunSplitBoundary` |
| `Paragraph.textLength` (문단의 char 길이) · `Paragraph.isBlockFormula` (블록 수식 문단 판정) | §3.7 | `app/src/main/java/com/starpiece/typen/document/model/Paragraph.kt:textLength` · `app/src/main/java/com/starpiece/typen/document/model/Paragraph.kt:isBlockFormula` |
| `Document.pageNumberOf` / `Page.pageNumberOf` (EphemeralPage 를 포함한 1부터의 쪽 번호 — 산식은 뒤의 것 하나) | §3.1 | `app/src/main/java/com/starpiece/typen/document/model/Document.kt:pageNumberOf` · `app/src/main/java/com/starpiece/typen/document/model/Page.kt:pageNumberOf` |
| `Document.flowSegmentsBetween` → `FlowSegment` (정렬된 두 점 사이를 흐름 구간으로 분해) | 규칙은 [Editor Spec](../editor/editor-spec.md) §24.2 | `app/src/main/java/com/starpiece/typen/document/model/Document.kt:flowSegmentsBetween` · `app/src/main/java/com/starpiece/typen/document/model/FlowSegments.kt:FlowSegment` |
| `PageSettings` / `DocumentMetadata` | §3.10 / §3.11 | `app/src/main/java/com/starpiece/typen/document/PageSettings.kt:PageSettings` |
| `DocumentId` / `PageId` / `ElementId` / `ParagraphId` / `RunId` | §3.12 | `app/src/main/java/com/starpiece/typen/document/Identifiers.kt:ParagraphId` |
| `RectEMU` / `PointEMU` | §3.13.1 / §3.13.2 | `app/src/main/java/com/starpiece/typen/document/RectEMU.kt:RectEMU` · `app/src/main/java/com/starpiece/typen/document/PointEMU.kt:PointEMU` |
| `Emu` / `Px` / `Pt` (길이 값 타입 — 환산 멤버 `Emu.toPx` · `Px.toEmu` · `Pt.toEmu` · `Pt.toPx` · `Emu.fromRoundedPoints` · `Emu.toWholePoints` · `Pt.toTextSizePx` · `Pt.toEmuExact`, 상수 `Emu.PER_INCH` · `PER_CM` · `PER_MM` · `PER_PT` · `Pt.PER_INCH` · `Px.DEFAULT_DPI` · `MIN_DPI` · `MAX_DPI`) · `OptionalEmu` (프레임 경로의 없을 수 있는 EMU) | §3.13.6 | `app/src/main/java/com/starpiece/typen/document/Length.kt:Emu` · `:Px` · `:Pt` · `:OptionalEmu` |
| `DocumentValidator` (invariant 검증 진입점) | §5 | `app/src/main/java/com/starpiece/typen/document/model/DocumentValidator.kt:validate` |

### 10.2 Outbound — 의존하는 타 모듈 API [계약]

모델 필드가 보유하지만 정의 정본이 다른 모듈의 Spec 에 있는 타입이다. 본 문서는 모델이 이 타입들을 보유한다는 사실만 적는다. 코드는 모두 문서 모듈(`document`) 안에 있고, 이 하위 모듈(`document/model`)은 같은 모듈의 다른 하위 모듈을 쓰지 않는다 — 쓰면 구조 검사의 `module-dependency` 가 실패한다(의존 표 `app/src/test/java/com/starpiece/typen/architecture/TypenModuleLayout.kt:TypenModuleLayout`). 문서 모듈 밖으로 열린 의존은 `logging` 하나이고 이 하위 모듈은 그것도 쓰지 않는다.

| 타입 | 소유 모듈 (정의 정본) | 코드 대응 |
|---|---|---|
| `PenType` / `StrokePoint` | Handwriting ([Handwriting Spec](../handwriting/handwriting-spec.md)) | `app/src/main/java/com/starpiece/typen/document/PenType.kt:PenType` · `app/src/main/java/com/starpiece/typen/document/StrokePoint.kt:StrokePoint` |
| `MediaBytes` (원본 바이트 래퍼 — `MediaBody` · `ImageLod.Encoded` 가 보유) | Image ([Image Spec](../image/image-spec.md) §13) | `app/src/main/java/com/starpiece/typen/document/MediaBytes.kt:MediaBytes` |
| `ImageStyle` / `ImageCrop` | Image ([Image Spec](../image/image-spec.md) §2.4) | `app/src/main/java/com/starpiece/typen/document/ImageStyle.kt:ImageStyle` · `app/src/main/java/com/starpiece/typen/document/ImageStyle.kt:ImageCrop` |
| `ShapeType` / `ShapeGeometry` / `ShapeStyle` | Shape ([Shape Spec](../shape/shape-spec.md)) | `app/src/main/java/com/starpiece/typen/document/ShapeType.kt:ShapeType` · `app/src/main/java/com/starpiece/typen/document/ShapeGeometry.kt:ShapeGeometry` · `app/src/main/java/com/starpiece/typen/document/ShapeStyle.kt:ShapeStyle` |
| `ElementTransform` | Shape ([Shape Spec](../shape/shape-spec.md) §2.6·§2.7) | `app/src/main/java/com/starpiece/typen/document/ElementTransform.kt:ElementTransform` |
| `LineStyle.outsetEmu` · `LineStyle.shapeOutsetEmu` (선 잉크 돌출량 산식) | Shape ([Shape Spec](../shape/shape-spec.md) §2.8) | `app/src/main/java/com/starpiece/typen/document/ShapeStyle.kt:LineStyle` |
| `FormulaDisplay` / `FormulaLayout` / `FormulaPiece.sourceDigest` (수식 조각의 필드 · 유효 판정) · `FormulaTypesetter` / `FormulaFontIdentity` (결과 채움의 조판 포트 · 폰트 정체) | 수식 ([수식 Spec](../formula/formula-spec.md) §2.1) | `app/src/main/java/com/starpiece/typen/document/FormulaLayout.kt:FormulaLayout` · `app/src/main/java/com/starpiece/typen/document/FormulaTypesetter.kt:FormulaTypesetter` · `app/src/main/java/com/starpiece/typen/document/FormulaFontIdentity.kt:FormulaFontIdentity` |

`RectPx` / `PointPx` (§3.13.4 / §3.13.5) 는 본 문서가 정의 정본이나 코드는 화면 기하 모듈(`viewport`)에 있고 모델이 쓰지 않는다. `TransformState` 도 쓰지 않으며, 위치 합성 함수의 규정은 [Overview](../../Overview.md) §5.2 · [Renderer Spec](../renderer/renderer-spec.md) §8.5.1, `TransformState` 의 규정은 [Renderer Spec](../renderer/renderer-spec.md) §8.6·§20 소관이다.

`Logger` 등 로깅 추상에 대한 의존은 없다 (`document/model` 은 로깅을 호출하지 않는다).

---

## 11. 모듈 용어 [계약]

| 용어 | 정의 (이 컨텍스트에서의 의미) | 코드 대응 |
|---|---|---|
| Permanent-scoped TextFlow | 텍스트 흐름이 PermanentPage 단위로 격리되는 설계 원칙(§1.3) — PermanentPage 간 텍스트 영향이 전파되지 않는다 | `app/src/main/java/com/starpiece/typen/document/model/TextFlow.kt:TextFlow` |
| flowRange | EphemeralPage 가 부모 PermanentPage 의 `flow.paragraphs` 안에서 가리키는 char-level 범위(§3.6) — 표시 경계의 정본이 아니라 cold·로드 경로에서 재-layout 으로 대체되는 파생 힌트다 ([ADR-0038](../../Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅.md)) | `app/src/main/java/com/starpiece/typen/document/model/FlowRange.kt:FlowRange` |
| 실효 치수 (effective page size) | `PageSettings.pageSize` 가 보유하는 페이지의 실제 너비·높이(§3.10) — 가로 page 는 `widthEmu > heightEmu` 로 저장되며 방향을 담는 별도 필드가 없다. 방향은 `PageSize.isWide` 파생이고 정사각은 wide 가 아니다 | `app/src/main/java/com/starpiece/typen/document/PageSettings.kt:PageSize` |
| carrier Run | 빈 문단의 문자 서식을 운반하는 빈 `text` Run(§3.8 · §5.7 I-R1) — 문단당 최대 1개, 시드·정리 절차는 [editor Spec §20](../editor/editor-spec.md) 소유 | `app/src/main/java/com/starpiece/typen/document/model/Run.kt:Run` |
| 수식 Run | `formula` 가 있는 Run — `text` 는 U+FFFC 1 자, 문단 텍스트 안 원자 하나(§3.8 · I-R3). 수식인지는 `formula` 필드만으로 정한다 | `app/src/main/java/com/starpiece/typen/document/model/Run.kt:Run` |
| 블록 수식 문단 | 표시 형식이 블록인 수식 Run 하나만 담은 단락(§3.7 · I-PA4 — 빈 carrier 도 두지 않는다). 텍스트 흐름 안 독립 줄의 수식이며 편집 규칙은 [editor Spec](../editor/editor-spec.md) §36 소유 | `app/src/main/java/com/starpiece/typen/document/model/Paragraph.kt:isBlockFormula` |
| invariant ID 체계 | `I-{접두}{번호}` 형식의 모델 불변식 식별자(§5) — 접두는 소속 클래스를 가리키며(`I-D` Document / `I-P` Page 공통 / `I-PP` PermanentPage / `I-EP` EphemeralPage / `I-TF` TextFlow / `I-PA` Paragraph / `I-R` Run / `I-PE` PageElement / `I-FP` Promotion / `I-BK` 원본 키 / `I-SP` 획 점 / `I-LOD` LOD), 문서 이력 전체에서 전역 유일하다(§0) | `app/src/main/java/com/starpiece/typen/document/DomainInvariantViolation.kt:DomainInvariantViolation` |
| 겹침 층 (stacking tier) | overlay element 의 합성 1차 키가 되는 두 층(§3.9) — 도형·이미지 층(`zOrder` 0)이 아래, 손글씨 층(`zOrder` 1)이 위다. 층은 element 종류가 정하고, 같은 층 안의 앞뒤는 `overlays` 리스트 순서가 정한다. 이 두 키로 정렬한 아래 → 위 순서를 **합성 순서**라 하며(`inCompositionOrder`), 텍스트는 overlay 블록 아래에 그려지므로 페이지 전체 겹침은 텍스트 < 도형·이미지 < 손글씨다 | `app/src/main/java/com/starpiece/typen/document/StackingTier.kt:StackingTier` |
| 잉크 경계 (ink bounds) | 표시 rect 를 도형 외곽선 · 이미지 테두리의 선 잉크가 그 밖으로 나가는 축 방향 최대 돌출량(보수적 상한)만큼 사방으로 넓힌 사각형(Page-local EMU, §3.9) — 도형·이미지를 페이지 안에 두는 배치 판정과 올가미 묶음 이동 · 붙여넣기의 입력이다(I-P6). 손글씨는 LOD 로 그린 렌더 곡선(보간 · 끝 캡)과 반폭이 넘지 않는 상한(element 만으로 산출 — 원본으로 그린 곡선은 보장 밖) | `app/src/main/java/com/starpiece/typen/document/model/PageElement.kt:inkBoundsEmu` · `app/src/main/java/com/starpiece/typen/document/model/StrokeElement.kt:strokeInkBoundsEmu` |
| 머리 (head) | 획 · 이미지 element 가 문서 값으로 직접 가진 필드 — id · bounds · 겹침 층 · 종류별 속성 · 원본 키 · LOD(§3.9.1 · §3.9.3). 원본은 머리에 없다 | `app/src/main/java/com/starpiece/typen/document/model/StrokeElement.kt:StrokeElement` |
| 원본 (body) | 획의 점 목록(`StrokeBody`) · 이미지의 원본 바이트(`MediaBody`) — 머리 밖, 본문 저장소가 원본 키로 쥔다(§12.2) | `app/src/main/java/com/starpiece/typen/document/Body.kt:Body` |
| 원본 키 (body key) | 원본 하나를 가리키는 키 — 같음은 인스턴스 정체성이고 `raw`(항목 이름 · 로그용)는 같음의 근거가 아니다(§12.1, I-BK3) | `app/src/main/java/com/starpiece/typen/document/BodyKey.kt:BodyKey` |
| 본문 저장소 (body store) | 원본 키 → 원본을 쥐는 문서 하나(한 열기)의 저장소 — 키를 약하게 쥐고(I-BK4), 문서 값과 열기마다 한 쌍이다(§12.4) | `app/src/main/java/com/starpiece/typen/document/BodyLookup.kt:BodyStore` |
| 고정 전환 (pin transition) | 문서 값을 바꾸지 않고 원본의 고정 ↔ 상주 구분이 바뀌는 일 — 저장의 끌어올림 · 재결선. 본문 저장소가 그 횟수를 `pinTransitions` 로 내고 상주 계획은 그 변화에 다시 계획한다(§12.4) | `app/src/main/java/com/starpiece/typen/document/BodyLookup.kt:BodyResidency` |
| 상주 세대 (residency generation) | 본문 저장소의 고정 · 상주 맵이 고정 전환(끌어올림 · 재결선) 밖에서 바뀌었을 수 있는 호출의 횟수 — 적재 · 하나 이상 내린 축출 · 고정 · 상주를 고정으로 옮긴 끌어올림이 올리고 읽기는 올리지 않는다. 상주 계획은 이 값이 자기 동작으로 기대한 값과 같을 때만 앞 계획의 페이지 기억을 다시 쓴다(§12.4) | `app/src/main/java/com/starpiece/typen/document/BodyLookup.kt:BodyResidency` |
| LOD (level of detail) | 원본에서 만든 저용량 상세판 — 획은 솎은 정수 상대 점 · 필압 단계, 이미지는 긴 변을 줄여 인코딩한 이미지 또는 디코드 불가 표지. 원본이 메모리에 없을 때(이미지는 원본 비트맵이 준비되기 전에도) 화면이 쓴다(§12.3). 횡단 용어 — [Overview](../../Overview.md) §5 | `app/src/main/java/com/starpiece/typen/document/model/StrokeLodFactory.kt:StrokeLodFactory` |
| 표시 rect (display bounds) | element 가 화면에 실제로 보이는 축 정렬 외접 사각형(Page-local EMU, §3.9) — `bounds` 네 꼭짓점에 `transform` 을 적용한 점들의 외접 사각형이며, 변환이 없는 `StrokeElement` 에서는 `bounds` 와 같다. `bounds`(변환 이전 기준 사각형)와 다른 좌표 사실이므로 사용자가 보는 위치가 필요한 소비자는 이 값을 읽는다 | `app/src/main/java/com/starpiece/typen/document/model/PageElement.kt:displayBoundsEmu` |
| 길이 값 타입 (`Emu` · `Px` · `Pt`) | 단위마다 하나인 길이 타입(§3.13.6) — `Emu` 정수 EMU · `Px` 매체 픽셀(DPI 없음) · `Pt` 타이포그래피 포인트. 정수 EMU · px · pt 의 수를 담는 선언은 모두 이 타입이고, 단위가 다른 길이는 환산 멤버로만 오간다. 횡단 용어 — [Overview](../../Overview.md) §5.6 | `app/src/main/java/com/starpiece/typen/document/Length.kt:Emu` · `:Px` · `:Pt` |
| `OptionalEmu` | 있을 수도 없을 수도 있는 `Emu`(§3.13.6) — 프레임 경로에서 `Emu?` 대신 쓰는 닫힌 두 갈래(`None` · `Some`). `Some` 은 만들 때마다 객체 하나라 `Emu?` 의 감싸기와 할당 수가 같다 | `app/src/main/java/com/starpiece/typen/document/Length.kt:OptionalEmu` |

---

## 12. 원본 키 · 원본 · LOD [계약]

획 · 이미지 element 의 원본(획 점 목록 · 이미지 원본 바이트)은 element 밖에 두고, element 는 원본 키와 LOD 를 갖는다(§3.9.1 · §3.9.3, [ADR-0215](../../Decisions/ADR-0215-문서원본의문서값밖보유와페이지단위컨테이너형식30.md)). 원본 키 · 원본 · LOD · 본문 저장소 포트는 `document` 루트에, 메모리 저장소는 `document/model/domain/body` 에 있고 Android 비의존이다. 열린 3.0 파일의 원본을 필요할 때 읽는 세션 저장소는 Data 의 구현이다([Storage Spec](../storage/storage-spec.md) §13). 무엇을 언제 메모리에 둘지는 소비자가 정한다 — 편집 화면은 진입 때 전 원본을 읽어 검증만 하고, 메모리에 둘 원본은 편집 세션의 원본 상주 관리자가 상주 계획(§12.5)으로 정한다([Editor Spec](../editor/editor-spec.md) §33).

### 12.1 원본 키 [계약]

- `BodyKey`(sealed) · `StrokeBodyKey` · `MediaBodyKey` — 원본 하나를 가리키는 키. `equals` · `hashCode` 를 재정의하지 않는다 — 같음은 인스턴스 정체성이다(I-BK3). `raw` 는 `.typen` 항목 이름 · 로그용이며 같음의 근거가 아니다.
- 발급은 `BodyKey` 의 팩토리 한 곳이다(생성자는 모듈 밖에서 부를 수 없다): `newStroke()` — `raw` = `stroke-{UUID}`(wire 에 실리지 않는다), `newMedia(format: MediaFormat)` — `raw` = `media/img-{UUID}.{ext}`(확장자는 `format.extension` — 형식별 값 표는 [.typen 형식 Spec](../file-format/file-format-spec.md) §7.2. 이름 규칙의 정의는 `BodyKey.newMedia` 와 접두 `BodyKey.MEDIA_DIRECTORY_PREFIX`, 형식 집합은 `MediaFormat` — [.typen 형식 Spec](../file-format/file-format-spec.md) §7, [ADR-0270](../../Decisions/ADR-0270-삽입이미지의원본형식은PNGJPEGWebP로닫고바이트로판별하며그밖형식은다시부호화한다.md)), `interner()` — 컨테이너를 한 번 읽는 동안 같은 `raw` 를 한 인스턴스로 모으는 읽기 지역 표(I-BK2 — 이미지는 `media(raw)`, 3.0 의 획은 `stroke(raw)`). 표를 읽기 사이에 공유하지 않는다 — 다른 열기의 원본이 같은 키로 묶인다. 표는 중복을 막지 않는다 — 3.0 에서 두 획이 같은 `raw` 를 가지면 손상으로 거부하는 것은 reader 다(앱은 획 키를 공유하지 않는다).
- 원본이 바뀌면 새 키다(I-BK1) — 편집은 원본을 고치지 않고 새 원본 · 새 키를 만든다.

- 문서의 원본 키 집합 `Document.bodyKeys()` — 모든 페이지 overlay 의 획 · 이미지 원본 키(인스턴스 정체성 기준, 같은 키는 한 번). 페이지 하나 몫은 `Page.bodyKeys()` 이고 문서 집합은 페이지마다 그것을 모은다 — 종류 분기는 `Page.bodyKeys()` 한 곳이며 포괄 갈래가 없다. 열기의 키 등록 · 편집 화면 진입 검증 · 원본 상주 계획 · 저장 전 끌어올림 · Import 선검증이 쓴다.

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/BodyKey.kt:BodyKey` · `app/src/main/java/com/starpiece/typen/document/BodyKey.kt:newStroke` · `:newMedia` · `app/src/main/java/com/starpiece/typen/document/BodyKey.kt:BodyKeyInterner` · `app/src/main/java/com/starpiece/typen/document/model/Document.kt:bodyKeys`

### 12.2 원본 · 점 열 [계약]

- `StrokeBody(points)` — 획 원본. 점은 그 획 element 의 원점(`bounds` 좌상단 — `StrokeElement.originOf`) 기준 상대 EMU 다. 빈 목록을 허용한다 — 점 없는 획을 실은 파일도 열리며, 렌더 · 지우개는 점이 모자란 획을 건너뛴다. `StrokeBody.fromAbsolute(points, origin)` 이 절대 → 상대 변환의 한 곳이다(점마다 정수 EMU 뺄셈 한 번, 넘치면 `ArithmeticException` — 호출자가 자기 문맥의 예외로 바꾼다).
- `MediaBody(bytes)` — 이미지 원본. `bytes` 는 `MediaBytes`(원본 배열을 내보내지 않는 래퍼 — [Image Spec](../image/image-spec.md) §13).
- `StrokePointSource` — 그릴 점 열(`size` · `xEmu(i)` · `yEmu(i)` · `pressure(i)`). `xEmu` · `yEmu` 는 만들 때 준 원점 + 상대 EMU 이고(원점이 그 획의 원점이면 page-local 절대 EMU), 원점 덧셈은 점 열 안에서 정수 EMU(`Emu`)로 끝난다(I-SP2). 만드는 곳은 셋이다: `StrokeBody.pointSource(origin)`(원본) · `StrokeLod.pointSource(origin)`(LOD — 둘 다 원점은 보통 그 획의 원점, 화면 강조 글로우만 0) · `StrokePointSource.ofAbsolute(points)`(진행 중 획 — 절대 점 그대로). 경로 생성 · 지우개 · 직렬화(상대 → 절대)가 같은 점 열을 쓴다.
- `StrokeElement.pointSource(bodies)` — 판정용 점 열: 원본이 이 저장소에 상주하면(`peek`) 원본, 아니면 LOD. 원본을 읽어 오지 않는다. 지우개 · 올가미 판정이 함께 쓰는 단일 규칙이다.

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/Body.kt:StrokeBody` · `app/src/main/java/com/starpiece/typen/document/Body.kt:MediaBody` · `app/src/main/java/com/starpiece/typen/document/StrokePointSource.kt:StrokePointSource` · `app/src/main/java/com/starpiece/typen/document/StrokePointSource.kt:ofAbsolute` · `app/src/main/java/com/starpiece/typen/document/model/StrokeElement.kt:pointSource`

### 12.3 LOD [계약]

- **획 LOD** `StrokeLod` — `ArrayStrokeLod.of(body)` 가 만든다(저장 계층은 `StrokeLodFactory` 로 같은 산식을 부른다). Ramer–Douglas–Peucker 점 솎기(두 끝점 보존, 허용 오차 `ArrayStrokeLod.STROKE_TOLERANCE_EMU` — 값과 선정 근거는 그 상수의 KDoc, 가장 먼 점이 같으면 앞 점, 거리 비교는 나눗셈 없이 `cross² ≤ tol² × len²`) 뒤 남은 점의 상대 좌표를 `Int` 버퍼로(꺼내는 접근자 `StrokeLod.x(i)` · `y(i)` 는 `Emu` 로 넓혀 돌려준다), 필압을 `StrokeLod.PRESSURE_STEPS` 단계(`round(clamp(p, 0, 1) × PRESSURE_STEPS)`)로 담는다. 산술은 정수 · IEEE 기본 연산(`+` · `−` · `×`) · 비교 · 반올림뿐이고 나눗셈 · 제곱근 · 초월 함수를 쓰지 않아 같은 원본 → 같은 LOD 다(I-LOD1). 상대 좌표가 `Int` 를 넘는 점이 있으면 `IllegalArgumentException` — 잘라서 모양을 바꾸지 않는다(`.typen` 읽기는 이를 손상 문서로 거부한다 — [Storage Spec](../storage/storage-spec.md)). 빈 원본 → 빈 LOD.
- **이미지 LOD** `ImageLod` — `Encoded(bytes, widthPx, heightPx)`(긴 변 `ImageLod.MAX_DIMENSION` 이하로 줄여 인코딩한 이미지 — 값과 근거는 그 상수의 KDoc) 또는 `Undecodable`(원본을 디코드할 수 없음 — 화면은 원본 디코드 실패와 같은 대체 표시를 그리고, 문서는 그대로 열린다). 만드는 포트는 `ImageLodEncoder.encode(body)` 이고 구현(디코드 · 축소 · 인코딩)은 Presentation 이 소유한다([Image Spec](../image/image-spec.md)) — 기기 코덱에 따라 바이트가 다를 수 있다.
- **생성 시점** — 원본이 생기는 순간이다: 획 확정(`StrokeElement.create`), 이미지 고름(배치 준비), `.typen` 2.x 읽기([ADR-0220](../../Decisions/ADR-0220-LOD는원본이생기는순간만든다.md)). `.typen` 3.0 은 LOD 를 파일에 담으므로 읽기가 그 LOD 를 그대로 단다. 그래서 element 의 `lod` 는 언제나 채워진 값이고 기본값이 없다.
- **쓰임** — 원본이 메모리에 없을 때 화면 렌더와 지우개 · 올가미 판정이 쓴다. 이미지는 원본이 메모리에 있어도 화면의 원본 비트맵이 그리기 밖에서 준비되기 전에는 화면 렌더가 LOD 를 쓴다([ADR-0247](../../Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md)). PDF · 썸네일은 원본으로만 그린다([ADR-0217](../../Decisions/ADR-0217-원본상주범위와LOD표시.md) — 매체별 처분은 [Renderer Spec](../renderer/renderer-spec.md) §26).

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/StrokeLod.kt:StrokeLod` · `app/src/main/java/com/starpiece/typen/document/model/StrokeLodFactory.kt:StrokeLodFactory` · `app/src/main/java/com/starpiece/typen/document/model/domain/body/ArrayStrokeLod.kt:of` · `app/src/main/java/com/starpiece/typen/document/ImageLod.kt:ImageLod` · `app/src/main/java/com/starpiece/typen/document/ImageLodEncoder.kt:ImageLodEncoder`

### 12.4 원본 조회 · 고정 · 본문 저장소 [계약]

- `BodyLookup` — 읽는 쪽 포트. `peek(key)` 는 원본이 지금 메모리에 있으면 돌려주고 없으면 `null`(IO 없음 — 렌더 프레임에서 불러도 된다), `suspend require(key)` 는 원본을 돌려주며(메모리에 없으면 읽어 오되 남기지 않는다 — I-BK5) 얻을 수 없으면 `BodyUnavailableException`.
- `BodyPinning` — 고정하는 쪽 포트. `pin(key, body)` 는 원본을 고정하고, 이미 다른 원본 인스턴스로 고정된 키면 `IllegalStateException`, 같은 인스턴스로 다시 고정하면 고정 상태는 그대로다(I-BK1 — 상주 세대는 이 호출도 센다, 아래 `BodyResidency`). `pinIfAbsent(key, body)`(이미지 원본만)는 그 키의 원본이 메모리(고정 · 상주 어느 쪽)에 없을 때만 고정하고 있으면 아무것도 하지 않는다 — 있는지 보는 것과 고정하는 것을 저장소 잠금 안에서 한 번에 하고, 상주 원본을 고정으로 끌어올리지 않는다. 이미 있는 키를 다시 쓰는 쪽(같은 문서 안 element 붙여넣기 — [Editor Spec](../editor/editor-spec.md) §38.5)이 쓴다 — `peek` 뒤 `pin` 으로 나누면 그 사이 상주 적재가 같은 키를 다른 인스턴스로 올려 `pin` 이 실패할 수 있다.
- `BodyResidency` — 올리고 내리는 쪽 포트(원본 상주 관리 · 열기 검증). `suspend load(keys)` 는 키들의 원본을 읽어 검증한다 — 상주 저장소(편집 세션)는 메모리에 올려 두고, 단발 연산 저장소는 검증만 하고 남기지 않으며, 메모리에만 있는 저장소는 원본이 있는지만 확인한다. `suspend verify(keys)` 는 어느 저장소든 읽어 검증만 하고 남기지 않는다(메모리에 있는 원본은 읽지 않고 통과). 둘 다 얻을 수 없는 원본이 있으면 `BodyUnavailableException`. `evictExcept(keep): Int` 는 올려 둔 원본 가운데 `keep` 밖을 내리고 내린 수를 돌려준다 — 고정 원본은 건드리지 않는다(내린 원본은 다시 읽을 수 있지만 고정 원본은 읽을 곳이 없다). `weightOf(key)` 는 원본을 읽지 않고 아는 메모리 무게 추정과 고정 여부 `BodyWeight(bytes, pinned)` 를(모르는 키는 `BodyWeight.NONE`), `pinnedBytes()` 는 지금 고정된 원본 전체의 무게 합을 돌려준다 — 둘 다 IO 없음. 메모리에 있는 원본의 무게는 `Body.memoryWeight()`(획 점 수 × `StrokeBody.MEMORY_BYTES_PER_POINT`, 이미지 원본 바이트 수) 한 곳이다. `pinTransitions: StateFlow<Long>` 은 문서 값을 바꾸지 않고 원본의 고정 ↔ 상주 구분이 바뀐 횟수다 — 저장의 끌어올림(`pinRetainedOutside`)이 실제로 옮긴 원본이 있을 때와 재결선(`rebindTo`)이 올리고, `load` · `evictExcept`(계획 자신의 동작) · `pin` · `pinIfAbsent` 는 올리지 않는다(편집이 고정한 원본은 그 키가 문서에 들어오는 변경 — 획 확정 · 이미지 배치 · 붙여넣기 — 이 계획에 넣는다. 배치 전 대기 중인 이미지의 고정은 그 변경까지 계획에 반영되지 않는다). 상주 계획은 이 값이 바뀌면 다시 계획한다([ADR-0231](../../Decisions/ADR-0231-상주재계획계기는원본구성변화와저장소의고정전환신호다.md)). 그런 전환이 없는 저장소(메모리 저장소 · 해제된 세션의 대체 저장소)는 추상 멤버를 빠짐없이 구현해 언제나 0 인 `BodyResidency.NO_PIN_TRANSITIONS` 를 낸다. `residencyGeneration(): Long` 은 끌어올림 · 재결선 밖에서 고정 · 상주 맵이 바뀌었을 수 있는 호출의 횟수다 — `load` 는 호출마다(남긴 것이 없어도 · 실패해도), `evictExcept` 는 하나 이상 내렸을 때, `pin` 은 호출마다, `pinIfAbsent` 는 실제로 고정했을 때, 끌어올림은 상주 원본을 고정으로 옮겼을 때 1 씩 올리고, 읽기(`peek` · `require` · `verify` · 출처 조회 · 무게)와 재결선은 올리지 않는다. 상주 계획은 자기 `load` 호출 수와 `evictExcept` 반환값으로 자기 몫을 세어, 이 값이 기대값과 같을 때만 앞 계획의 페이지 기억을 다시 쓴다([ADR-0232](../../Decisions/ADR-0232-상주계획은지연계획과저장소세대로검증하는페이지기억을쓴다.md)). 맵이 없는 저장소(해제된 세션의 대체 저장소)는 언제나 0 이다.
- `BodyOrigins` — 쓰는 쪽 포트(저장 · 복구 기록). `originOf(key)` 는 원본이 메모리에 있으면 `BodyOrigin.InMemory(원본)`, 컨테이너에만 있으면 `BodyOrigin.Stored(EncodedBody)` — 옛 컨테이너의 부호 바이트를 해석 없이 옮겨 쓸 수 있는 형태(부호 판 · 길이 · CRC-32 · `writeTo(out)`)다. `suspend pinRetainedOutside(kept)` 는 컨테이너 출처 키 가운데 `kept` 밖이지만 아직 누가 쥔 키의 원본을 메모리에 고정한다(끌어올림 — 파일을 교체하면 다시 읽을 곳이 없어진다). `rebindTo(path, saved)` 는 `saved` 를 `path` 에 썼으니 이후 읽기는 그 파일이라고 알린다(재결선). 쓰기는 이 포트만 보고 구현 형으로 하향 변환하지 않는다.
- `BodyStore` = `BodyLookup` + `BodyPinning` + `BodyResidency` + `BodyOrigins` + `AutoCloseable` — 한 열기(편집 세션 또는 Library 단발 연산)의 저장소 **보유** 하나. 닫는 책임은 받은 쪽에 있다. `share()` 는 같은 저장소의 보유를 하나 더 만든다 — 모든 보유가 닫혀야 저장소가 컨테이너를 놓는다. 닫힌 보유는 컨테이너를 더 읽지 않는다(컨테이너를 읽어야 하는 `require` · `load` · `verify` · `originOf` 는 `BodyUnavailableException`, `share` 는 IllegalStateException — 메모리에 있는 원본은 여전히 `peek` 된다). 키는 그 키를 만든 저장소에서만 찾을 수 있으므로 문서 값과 저장소는 한 쌍으로만 쓴다(열기 결과 `OpenedDocument(document, bodies)` — [Storage Spec](../storage/storage-spec.md)).
- `MemoryBodyStore` — 모든 원본을 고정하는 저장소. 맵은 `WeakHashMap`(키 비교는 인스턴스 정체성, 키는 약하게) 이고 읽기 · 쓰기를 한 잠금 안에서 한다. 원본의 수명은 키 인스턴스의 도달성이다 — 문서 값 · Undo/redo 스냅샷 · 진행 중 저장이 키를 모두 놓으면 GC 가 키를 거두고, 그 뒤 저장소를 처음 읽거나 쓸 때 항목이 정리되어 원본도 풀린다(I-BK4, [ADR-0218](../../Decisions/ADR-0218-Undo이력원본의메모리보유와Undo깊이상한.md)). 보유를 나누지 않는다 — `share` 는 자기 자신이고 `close` · `pinRetainedOutside` · `rebindTo` 는 아무것도 하지 않으며, `originOf` 는 언제나 `InMemory`(없으면 `BodyUnavailableException`)다. 모든 원본이 고정이라 `evictExcept` 는 내릴 것이 없고, `verify` 는 `load` 와 같은 확인을 하되 상주 세대를 올리지 않으며, `weightOf` 는 메모리 무게 · `pinned = true` 다.
- 원본 조회는 모델 · 렌더러에 주입하지 않는다 — 렌더 매체 문맥과 호출 인자가 운반한다([ADR-0221](../../Decisions/ADR-0221-원본조회는렌더매체문맥이운반한다.md)).

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/BodyLookup.kt:BodyLookup` · `app/src/main/java/com/starpiece/typen/document/BodyLookup.kt:BodyPinning` · `app/src/main/java/com/starpiece/typen/document/BodyLookup.kt:BodyResidency` · `app/src/main/java/com/starpiece/typen/document/BodyLookup.kt:BodyStore` · `app/src/main/java/com/starpiece/typen/document/BodyOrigins.kt:BodyOrigins` · `app/src/main/java/com/starpiece/typen/document/BodyOrigins.kt:BodyOrigin` · `app/src/main/java/com/starpiece/typen/document/BodyOrigins.kt:EncodedBody` · `app/src/main/java/com/starpiece/typen/document/BodyLookup.kt:BodyUnavailableException` · `app/src/main/java/com/starpiece/typen/document/model/domain/body/MemoryBodyStore.kt:MemoryBodyStore`

### 12.5 상주 계획 [계약]

`ResidencyPlan.plan(pages, visible, budgetBytes, pinnedTotal, weightOf): ResidencyPlan` 은 원본을 메모리에 둘 페이지 집합을 정하는 순수 함수다(편집 세션의 실행 규칙은 [Editor Spec](../editor/editor-spec.md) §33, [ADR-0217](../../Decisions/ADR-0217-원본상주범위와LOD표시.md) · [ADR-0232](../../Decisions/ADR-0232-상주계획은지연계획과저장소세대로검증하는페이지기억을쓴다.md)). 입력은 페이지 순서 · 보이는 페이지 · 예산 · 저장소에 고정된 원본 전체의 무게(`pinnedTotal` — 여러 페이지에 배치된 같은 원본도 한 번) · 페이지의 원본 무게를 묻는 함수(`weightOf: (PageId) -> PageWeight(pageId, evictableBytes, pinnedBytes)`)다. 결과 `ResidencyPlan(keep, pinnedElsewhere)` 는 남길 페이지와 예산에서 먼저 뺀 보이지 않는 곳의 고정 무게다.

- 보이는 페이지는 무게와 무관하게 언제나 넣는다.
- 보이지 않는 곳의 고정 = max(0, `pinnedTotal` − 보이는 페이지들의 `pinnedBytes` 합), 남은 예산 = max(0, 예산 − 그 값) — 고정 원본은 내릴 수 없으므로 넘친 채 둔다. 안쪽 하한은 고정 원본 하나가 보이는 페이지 둘 이상에 걸려도 남은 예산이 예산을 넘지 않게 한다.
- `weightOf` 는 보이는 페이지와 거리순으로 방문한 페이지에만, 페이지마다 한 번 불린다 — 무게 조회는 문서의 원본 키 수가 아니라 예산 창에 묶인다(방문 순서를 정하는 정렬은 페이지 수에 비례한다).
- 보이지 않는 페이지를 가장 가까운 보이는 페이지까지의 순번 거리순으로, 같은 거리면 순번이 큰 쪽 먼저 본다. `evictableBytes` 가 남은 예산 이하면 넣고 차감하고, 넘으면 거기서 멈춘다 — 결과는 언제나 "거리 d 이하 전부" 꼴의 창 하나다.
- 보이는 페이지가 `pages` 와 겹치지 않으면 빈 집합이다 — 호출자는 이때 아무것도 내리지 않는다.
- 돌려준 집합의 순회 순서는 보이는 페이지(`pages` 순서) → 넣은 순서(거리순)다.
- 배율은 입력이 아니다.

**코드 대응**: `app/src/main/java/com/starpiece/typen/document/model/ResidencyPlan.kt:plan` · `app/src/main/java/com/starpiece/typen/document/model/ResidencyPlan.kt:PageWeight` · `app/src/main/java/com/starpiece/typen/document/model/ResidencyPlan.kt:ResidencyPlan` · `app/src/test/java/com/starpiece/typen/document/model/ResidencyPlanTest.kt`

---

**문서 종료**
