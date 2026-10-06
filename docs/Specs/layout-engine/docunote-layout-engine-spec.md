# Docunote LayoutEngine Spec

## 메타데이터

| 항목 | 내용 |
|------|------|
| Date | 2026-08-10 |
| Status | Stable |
| Scope | LayoutEngine 동적 알고리즘 (Layout 계산 / EphemeralPage 자동 생성·소멸 / Reflow / 격상 atomicity / 페이지 나누기·합치기 / Hit Test / 캐싱) |
| Bounded Context | 문서 흐름을 페이지에 분배하고 EMU 좌표를 산출하는 경계 (`domain/layout`) |
| Related | [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) |

---

## 0. 표기 규약

- 본 문서의 의사코드·타입 표기는 추상 표기이며, 실제 Kotlin 시그니처·문법을 전제하지 않는다. 실 시그니처의 정본은 각 절의 코드 대응 앵커가 가리키는 코드다.
- 모든 절 제목에는 등급을 표기한다. 무표기 절은 금지된다.
  - **[계약]** — 코드와의 일치가 실측 검증된 규범. 코드 대응 앵커 필수. 문서-코드 게이트의 강제 검사 대상이며, 구현·재구현의 근거로 인용할 수 있다.
  - **[목표 설계]** — 설계 의도. 코드와 일치하지 않을 수 있으며, 구현 근거로 인용해서는 안 된다.
  - **[위임]** — 정본을 타 문서로 넘기거나 참조 목록만 담는 절. 자체 규범을 갖지 않는다.
- 절 번호는 개정 간 안정 유지한다. 재배열·번호 재사용 금지, 신설 절은 말미 추가. (코드 KDoc 의 무버전 인용 "LayoutEngine Spec §N" 이 성립하기 위한 전제)
- 모델 계층의 invariant ID (`I-D…` / `I-PP…` / `I-EP…` / `I-FP…` / `I-TF…`) 는 [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) 이 정의하며 본 문서는 인용만 한다. LayoutEngine 자체 invariant 는 `I-LE1`(§4.4)·`I-LE2`(§9.7)·`I-LE3`(§3.4.2) 이다. ID 의 의미가 바뀌면 재정의하지 않고 새 ID 를 부여한다.
- 타 모듈의 책임을 서술하지 않는다. 책임 분배의 정본은 [Overview](/Docs/Overview) 의 모듈 지도이며, 본 문서는 자기 모듈의 의존 관계를 §2.3 Outbound 로만 표현한다.
- 코드 대응 앵커는 심볼 기반 (`{경로.kt:심볼}`) 으로 적고 라인 번호는 적지 않는다. 경로는 코드 저장소 루트 기준이다 (`app/src/main/java/com/starpiece/docunote/…`).

---

## 1. Overview [계약]

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:LayoutEngine` — 본 절의 하위 절 §1.1~§1.4 가 이 인터페이스의 범위·경계·용어를 규정합니다.

### 1.1 목적 [계약]

Docunote 의 **LayoutEngine 동적 알고리즘**을 정의합니다. 본 명세는 [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) 의 정적 구조 위에서 LayoutEngine 이 책임지는 동작 — Layout 계산, EphemeralPage 자동 생성·소멸, Reflow, 격상 (Promotion) atomicity, 페이지 나누기·합치기, Hit Test, 캐싱 정책 — 을 다룹니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:LayoutEngine` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:LayoutEngineImpl`

본 명세는 LayoutEngine 의 알고리즘과 인터페이스 시그니처에 한정합니다. 다음은 별도 명세 영역입니다 (§15 참조).

- Domain Model 정적 구조 (클래스 / invariant) — [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec)
- Editor 호출 패턴 (격상 트리거 detection 시점, cursor / selection 보존 호출 흐름)
- RenderingPipeline 합성 알고리즘
- `.dnote` 직렬화 형식
- 테스트 전략 — [테스트 전략](/Docs/QA/테스트전략)

### 1.2 책임 범위 [계약]

LayoutEngine 은 Domain Model 의 정적 구조 위에서 다음 동적 동작을 책임집니다.

| 책임 | 설명 |
|------|------|
| **A. Layout 계산** | TextFlow 의 paragraph / run 단위 line layout, baseline, bounds 산출 |
| **B. 자동 생성 (Auto-Creation)** | PermanentPage boundary 초과 시 EphemeralPage 연쇄 생성 |
| **C. 자동 소멸 (Auto-Disposal)** | EphemeralPage 의 `flowRange` 가 빈 범위로 수렴 시 자동 제거 |
| **D. Reflow** | TextFlow.paragraphs 변경 시 PermanentPage 와 자식 EphemeralPage 들의 layout / `flowRange` 갱신 |
| **E. 격상 (Promotion) atomicity** | EphemeralPage → PermanentPage 격상을 staged Document commit-or-throw 로 실행 (§7.2) |
| **F. 페이지 나누기 (Split) atomicity** | PermanentPage 를 두 PermanentPage 로 분할하는 atomic transaction |
| **G. 페이지 합치기 (Merge) atomicity** | 인접 두 PermanentPage 를 하나로 결합하는 atomic transaction |
| **H. Hit Test** | (PageId, PointEMU) → (paragraph, run, charOffset) 또는 (PageElement) 매핑 |
| **I. cursor / selection 위치 query** | Editor 가 (paragraphId, charOffset) 으로 실 좌표 조회 |
| **J. PermanentPage 사이의 흐름 격리** | 한 PermanentPage 의 reflow 가 다른 PermanentPage 의 layout 호출 안 함 |
| **K. 캐싱** | 문단 lineLayout(`ParagraphLineLayout`) / Page boundary metric 캐시 + 무효화. baseline·텍스트 높이는 `ITextMeasurement` 위임(§12.2). 코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/cache/LineLayoutCache.kt:LineLayoutCache` · `app/src/main/java/com/starpiece/docunote/domain/layout/cache/PageBoundaryCache.kt:PageBoundaryCache` |

### 1.3 핵심 설계 원칙 [계약]

- **Domain Layer 위치**: `LayoutEngine` 인터페이스와 `LayoutEngineImpl` 구현체 모두 Domain Layer 에 있으며 `android.*` / `androidx.*` 에 의존하지 않습니다. 좌표는 자체 `RectEMU` / `PointEMU` 만 사용합니다. 코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:LayoutEngineImpl`.
- **측정·줄바꿈 추상화**: 텍스트 폭 / 높이 / baseline 측정은 `ITextMeasurement` 로, 줄 분할은 `ILineBreaker` 로 위임합니다. 두 인터페이스는 Domain Layer 에 정의되지만 **구현체는 Presentation Layer** 에 있습니다 (`AndroidTextMeasurement` / `AndroidLineBreaker`) — 줄 분할 알고리즘 자체가 Domain Layer 안에서 실행된다는 뜻이 아닙니다 (§13.3 / §13.4).
- **EMU 단위**: 모든 좌표 / 기하 / 측정 값은 EMU 입니다. 변환 상수의 SSoT 는 `app/src/main/java/com/starpiece/docunote/domain/layout/CoordinateSystem.kt:CoordinateSystem`.
- **PermanentPage 별 격리**: 한 PermanentPage 의 reflow 는 자기 흐름과 자식 EphemeralPage 들로만 cascading 합니다. 다른 PermanentPage 에 영향 0.
- **연쇄 (cascading) 알고리즘**: 자동 생성 / 자동 소멸 / reflow 모두 boundary 수렴 시까지 자기 자식 chain 안에서 반복합니다.
- **atomicity 는 staged Document 로 구현**: 격상 / 페이지 나누기 / 페이지 합치기는 함수 local 의 staged `Document` 를 빌드한 뒤 검증을 통과할 때만 반환합니다. 별도의 transaction 추상 (`beginTransaction` / `commit` / `rollback`) 은 존재하지 않으며, 실패 시 입력 `Document` 가 그대로 보존되는 것이 부분 적용 차단의 기제입니다 (§7.2).
- **인스턴스 교체 (immutable replace)**: 모델 객체는 immutable 이며, LayoutEngine 의 mutation 결과는 새 `Document` 인스턴스로 반환됩니다.

### 1.4 좌표계 / 단위 [계약]

좌표 타입과 원점 정의의 정본은 [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) 이며, 본 절은 LayoutEngine 이 사용하는 부분을 요약합니다.

| 항목 | 단위 | 비고 |
|------|------|------|
| Page-local 좌표 원점 | EMU | Page 좌상단 = `(0, 0)` |
| TextBlock-local 좌표 원점 | EMU | 정의 정본은 [Overview](/Docs/Overview) §5.6 — 코드 용어 contentArea-local EMU (`app/src/main/java/com/starpiece/docunote/domain/layout/model/PageTextSlice.kt:PageTextSlice`) |
| `contentArea` | RectEMU | `RectEMU(left=margins.left, top=margins.top, right=pageSize.widthEmu-margins.right, bottom=pageSize.heightEmu-margins.bottom)` — `pageSize` 는 실효 치수(가로 page 는 width > height)이며 방향 개념 없이 원값에서 뺀다 |
| 문단 배치 Y (TextBlock-local) | EMU | `PageTextSlice.topYInContent` — spaceBefore 가산 후 첫 표시 line 상단 (`app/src/main/java/com/starpiece/docunote/domain/layout/model/PageTextSlice.kt:topYInContent`) |
| line 내 baseline | EMU (line-local) | `ParagraphLineLayout.baselineOffset` — line.top 상대 (`app/src/main/java/com/starpiece/docunote/domain/layout/model/ParagraphLineLayout.kt:ParagraphLineLayout`) |
| TextBlock-local ↔ Page-local 가산 규칙 | EMU | `pageLocal.y = contentArea.top + topYInContent`(역: `topYInContent = pageLocal.y − contentArea.top`). 정변환 소비자 = 렌더(DefaultPageRenderer)·분할선·caret·selection 산출, 역변환 = `hitTestText`. 권위 = `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:computePageTextSlice` + `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:computeContentArea` — **본 행이 가산 규칙의 유일 정본** |
| 변환 상수 SSoT | `app/src/main/java/com/starpiece/docunote/domain/layout/CoordinateSystem.kt:CoordinateSystem` | `EMU_PER_INCH = 914,400`, `EMU_PER_PT = 12,700`, `EMU_PER_CM = 360,000` |

LayoutEngine 자체는 EMU 만 다룹니다. 픽셀 변환 (DPI 적용) 은 Renderer 호출 측 책임이며, LayoutEngine 은 EMU 결과만 제공합니다.

---

## 2. 의존 인터페이스 [계약]

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/ITextMeasurement.kt:ITextMeasurement` · `app/src/main/java/com/starpiece/docunote/domain/layout/ILineBreaker.kt:ILineBreaker` — 하위 절 §2.1~§2.3 이 각 abstraction 의 계약을 규정합니다.

### 2.1 ITextMeasurement (텍스트 측정 abstraction) [계약]

LayoutEngine 은 텍스트 폭 / 높이 / line-break 위치 측정을 `ITextMeasurement` 인터페이스로 위임합니다. Presentation Layer 가 Android Paint 기반으로 구현 (`AndroidTextMeasurement`), 테스트 시 Mock 구현 사용. 측정 Paint 는 매체·기기 DPI 와 무관한 **측정 정준 DPI**(§17 — 정의 정본은 [Overview](/Docs/Overview) §5.2) 격자에서 **선형 advance** 로 폭을 내며(§3.4.2 규칙 5), 픽셀 변환에 쓰이는 매체 DPI 는 이 abstraction 에 들어오지 않습니다(§1.4).

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/ITextMeasurement.kt:ITextMeasurement` · `app/src/main/java/com/starpiece/docunote/presentation/layout/AndroidTextMeasurement.kt:AndroidTextMeasurement` · `app/src/main/java/com/starpiece/docunote/presentation/layout/CanonicalLayoutDpi.kt:CanonicalLayoutDpi`

```kotlin
interface ITextMeasurement {
    /** 단일 Run 의 전체 텍스트 폭 (EMU). 동일 format 의 텍스트 측정 단위. */
    fun measureTextWidth(format: TextFormat, text: String): Long

    /** Run 의 부분 범위 [start, end) 텍스트 폭 (EMU). 줄 분할 / cursor 좌표 산출. */
    fun measureTextWidth(format: TextFormat, text: String, start: Int, end: Int): Long

    /** format 의 텍스트 높이 (descent - ascent, EMU). Run 한 줄 minimum height. */
    fun getTextHeight(format: TextFormat): Long

    /** format 의 baseline 오프셋 (line top 기준, EMU). Renderer baseline alignment. */
    fun getBaselineOffset(format: TextFormat): Long

    /**
     * 주어진 maxWidthEmu 에 들어가는 최대 문자 수 반환.
     * AndroidLineBreaker → Android Paint.breakText() 추상화.
     */
    fun breakText(format: TextFormat, text: String, start: Int, end: Int, maxWidthEmu: Long): Int
}
```

LayoutEngine 은 `ITextMeasurement` 만 의존합니다. Android Paint / Typeface 등은 직접 참조하지 않습니다.

### 2.2 Domain Model 입력 [계약]

LayoutEngine 은 [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) 의 다음 클래스를 입력으로 받습니다.

- `Document` — 최상위 입력
- `Page` (sealed: `PermanentPage` / `EphemeralPage`)
- `PermanentPage.flow: TextFlow`
- `PermanentPage.ephemeralPageIds: List<PageId>`
- `EphemeralPage.flowRange: FlowRange`
- `Page.pageSettings: PageSettings`
- `TextFlow.paragraphs: List<Paragraph>`
- `Paragraph.format: ParagraphFormat`
- `Paragraph.runs: List<Run>`
- `Run.format: TextFormat`

LayoutEngine 의 **출력**은 새 `Document` 인스턴스입니다 (Page 추가 / 제거 / 격상 / 페이지 나누기 / 페이지 합치기 결과). line layout 과 page boundary metric 은 별도의 결과 객체로 반환되지 않고 LayoutEngine 내부 캐시에 보관되며 (§12), query API (§13.5) 로 조회합니다 — `app/src/main/java/com/starpiece/docunote/domain/layout/cache/LineLayoutCache.kt:LineLayoutCache` / `app/src/main/java/com/starpiece/docunote/domain/layout/cache/PageBoundaryCache.kt:PageBoundaryCache`.

### 2.3 Outbound — 의존하는 타 모듈 API [계약]

| 의존 API | 소유 | 코드 대응 |
|---|---|---|
| `Document` / `Page` / `PermanentPage` / `EphemeralPage` / `TextFlow` / `FlowRange` / `Paragraph` / `Run` / `PageSettings` / `PageElement` | [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) | `app/src/main/java/com/starpiece/docunote/domain/document/model/Document.kt:Document` |
| `List<PageElement>.inCompositionOrder()` — overlay 합성 순서(겹침 층 → 층 안 리스트 순서). `hitTestOverlay` 가 그 역순을 훑는다 (§11.2 — 렌더와 같은 권위) | [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) §3.9 | `app/src/main/java/com/starpiece/docunote/domain/document/OverlayComposition.kt:inCompositionOrder` |
| `Document.findParentPermanentPage(pageId)` — 자식 EphemeralPage 의 부모 검색 | [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) | `app/src/main/java/com/starpiece/docunote/domain/document/DocumentLookups.kt:findParentPermanentPage` |
| `PageSize.toRectEMU()` — page bounds `(0, 0, widthEmu, heightEmu)` 산식 (적중 게이트의 `∩ page bounds` 항, §11.1 — 렌더의 텍스트 clip 과 같은 산식) | [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) | `app/src/main/java/com/starpiece/docunote/domain/document/model/PageSettings.kt:toRectEMU` |
| `DocumentValidator.validate(document)` — staged Document 의 모델 invariant 통합 검증 | [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) | `app/src/main/java/com/starpiece/docunote/domain/document/validation/DocumentValidator.kt:validate` |
| `ITextMeasurement` 구현 (텍스트 폭·높이·baseline·breakText) | Presentation Layer 구현체 — 전담 Spec 없음 | `app/src/main/java/com/starpiece/docunote/presentation/layout/AndroidTextMeasurement.kt:AndroidTextMeasurement` |
| `ILineBreaker` 구현 (줄 분할) | Presentation Layer 구현체 — 전담 Spec 없음 | `app/src/main/java/com/starpiece/docunote/presentation/layout/AndroidLineBreaker.kt:AndroidLineBreaker` |
| `Logger` (경고 채록 · 시각 라인 이웃 해상 진단 채록, 기본 `NoOpLogger`) | [Foundation Spec](/Docs/Specs/foundation/docunote-foundation-spec) §2.1 · §5.1 | `app/src/main/java/com/starpiece/docunote/domain/common/logging/Logger.kt:Logger` |

`ITextMeasurement`·`ILineBreaker`·`Logger` 는 생성자로 주입되는 추상이며, 모듈 지도([Overview](/Docs/Overview) §4.1)가 DI·로깅 기반에 화살표를 표기하지 않는 면제는 본 절에는 적용되지 않는다.

LayoutEngine 이 제공하는 API (Inbound) 는 §13.5 입니다.

---

## 3. Layout 계산 (TextFlow → Page Layout) [계약]

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:LayoutEngineImpl` — 하위 절 §3.1~§3.4 가 contentArea 산출부터 문단 간 간격까지의 배치 산식을 규정합니다.

### 3.1 contentArea 산출 [계약]

각 PermanentPage `P` 의 텍스트 콘텐츠가 들어갈 `contentArea` 는 `pageSettings` 로부터 다음과 같이 산출합니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:computeContentArea` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:computeContentArea`

```
contentArea.left    = pageSettings.margins.left
contentArea.top     = pageSettings.margins.top
contentArea.right   = pageSettings.pageSize.widthEmu  - pageSettings.margins.right
contentArea.bottom  = pageSettings.pageSize.heightEmu - pageSettings.margins.bottom
// 파생 속성: contentArea.width = right - left, contentArea.height = bottom - top
```

`pageSettings.pageSize` 는 방향이 반영된 **실효 치수** 입니다 — 가로 page 는 `widthEmu > heightEmu` 로 저장되므로 이 산출에 별도 swap 단계가 없습니다. 페이지마다 `pageSize` 와 `margins` 가 다를 수 있으므로 contentArea 도 페이지마다 다릅니다.

EphemeralPage `E` 의 contentArea 는 `E.pageSettings` 가 부모 PermanentPage 의 사본 (I-EP2) 이므로 동일 산출 공식을 사용합니다. EphemeralPage 의 contentArea 는 부모 흐름의 viewport 가 차지하는 boundary 이며 (§4 참조), 자기 흐름은 보유하지 않습니다.

### 3.2 Paragraph layout 알고리즘 [계약]

`P.flow.paragraphs` 의 각 paragraph 를 contentArea 안에 순차 배치합니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/ILineBreaker.kt:ILineBreaker` · `app/src/main/java/com/starpiece/docunote/presentation/layout/AndroidLineBreaker.kt:AndroidLineBreaker`

#### 3.2.1 Line break [계약]

paragraph 의 `runs: List<Run>` 를 왼쪽 → 오른쪽으로 순회하며 contentArea.width 를 초과하지 않는 line 단위로 분할합니다. 산출 주체는 `ILineBreaker` 구현체이며, 아래 의사코드는 현행 구현 (`AndroidLineBreaker`) 의 동작입니다.

**의사코드**:

```
fun calculateLineLayout(paragraph: Paragraph, contentWidthEmu: Long): ParagraphLineLayout
    // 방어 1 — contentWidth 하한 (MIN_CONTENT_WIDTH_EMU = 1)
    val safeWidth   = max(contentWidthEmu, MIN_CONTENT_WIDTH_EMU)
    // 방어 2 — lineSpacing 하한 (MIN_LINE_SPACING = 0.5)
    val lineSpacing = max(paragraph.format.lineSpacing, MIN_LINE_SPACING)

    // 빈 paragraph (runs 없음 또는 모든 run.text 가 빈 문자열) → 빈 line 1개 layout 반환
    if paragraph.runs.isEmpty() or paragraph.runs.all { it.text.isEmpty() }
        return createEmptyParagraphLayout(paragraph, lineSpacing)

    var available = safeWidth - paragraph.format.firstLineIndent   // 첫 줄만 indent 차감
    var currentLineWidth = 0L
    for (run in paragraph.runs)
        if run.text.isEmpty() continue                              // 빈 run skip
        var offset = 0
        while offset < run.text.length
            var remaining = available - currentLineWidth
            // 방어 3 — 남은 폭 소진 시 선제 flush (breakText 를 remaining <= 0 으로 호출하지 않음)
            if remaining <= 0
                finishLine(); available = safeWidth; currentLineWidth = 0; remaining = available

            var charCount = textMeasurement.breakText(
                run.format, run.text, offset, run.text.length, remaining)

            if charCount == 0
                if 현재 line 의 segments 가 비어 있음
                    charCount = 1        // 강제 1문자 — 무한 루프 방지 (첫 문자도 안 들어가는 폭)
                else
                    finishLine(); available = safeWidth; currentLineWidth = 0
                    continue             // 같은 offset 을 새 줄에서 재시도

            val segWidth = textMeasurement.measureTextWidth(run.format, run.text, offset, offset + charCount)
            현재 line 에 LineSegment(run, offset, offset + charCount, segWidth) 추가
            currentLineWidth += segWidth
            offset += charCount

    // 남은 segment 가 있거나 line 이 하나도 없으면 마지막 줄 마무리
    if 현재 line 의 segments 가 비어 있지 않음 or lines.isEmpty()
        finishLine()

    return ParagraphLineLayout(paragraph.id.raw, lines, lines.sumOf { it.lineHeight })
```

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/layout/AndroidLineBreaker.kt:calculateLineLayout`.

**방어 3종은 알고리즘의 일부입니다** — contentWidth 하한 / lineSpacing 하한 / `remaining <= 0` 선제 flush 와 `charCount == 0` 분기가 없으면 폭이 0 이하이거나 첫 문자조차 들어가지 않는 경우 `while` 루프가 진행하지 않아 무한 루프가 됩니다. 반대로 "run 도중 강제 flush" 분기는 존재하지 않습니다 — `breakText` 가 남은 폭에 들어가는 만큼만 반환하므로, 줄 넘김은 다음 iteration 의 선제 flush 또는 `charCount == 0` 분기가 처리합니다.

**강제 1문자 line 의 `width` 계약**: `charCount == 0` 분기가 강제로 놓은 1문자 line 의 `width` 는 그 글자의 실측 advance 그대로이며 **`contentWidthEmu` 를 넘을 수 있습니다** — `ILineBreaker` 구현체는 이 값을 `contentWidthEmu` 로 접어서는 안 됩니다. `ParagraphLineLayout.maxLineWidth`(`lines` 의 `width` 최댓값, 빈 `lines` 는 0)는 문단 정렬 기준 폭과 적중 게이트 x 성분(§11.1)의 단일 정의이며 게이트가 이 값을 그대로 소비하므로, 폭을 조용히 접는 구현은 렌더가 페이지 경계까지 그리는 강제 1문자 위의 탭을 게이트 밖으로 밀어냅니다. 정상 구성(모든 line 이 `contentWidthEmu` 안에 fit)에서는 `maxLineWidth ≤ contentWidthEmu` 입니다 — 단, 세그먼트 경계의 커닝 항만큼은 초과할 수 있습니다(세그먼트마다 ≤ \|kern\|, `breakText` 의 run 잔여 컨텍스트와 `measureTextWidth` 의 세그먼트 컨텍스트 차 — 상한은 [ADR-0125](/Docs/Decisions/ADR-0125-측정래스터드리프트의세그먼트drawText유지와상한봉인) 소유, §18). 코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/ILineBreaker.kt:calculateLineLayout` · `app/src/main/java/com/starpiece/docunote/domain/layout/model/ParagraphLineLayout.kt:maxLineWidth` · `app/src/main/java/com/starpiece/docunote/domain/layout/model/ParagraphLineLayout.kt:LineInfo`.

`finishLine` 은 line 을 확정합니다 (`app/src/main/java/com/starpiece/docunote/presentation/layout/AndroidLineBreaker.kt:finishLine`).

| 필드 | 산출 |
|---|---|
| `lineHeight` | `max(getTextHeight(format))` 에 `lineSpacing` 배수 적용. segment 가 없어 max 가 0 이면 기본 line 높이 (`LayoutConstants.DEFAULT_LINE_HEIGHT_PT` 의 EMU 환산) |
| `baselineOffset` | `max(getBaselineOffset(format))`. 0 이면 기본 높이 × `LayoutConstants.BASELINE_OFFSET_RATIO` |
| `width` | segment 폭 합계 (`segments.sumOf { it.widthEMU }`) — 강제 1문자 line 에서는 `contentWidthEmu` 를 넘을 수 있다 (위 "강제 1문자 line 의 `width` 계약") |
| `endCharOffset` | 직전 line 의 `endCharOffset` + 이 line 의 segment 문자 수 합 (paragraph 안 누적 offset, exclusive) |

`LineInfo` / `LineSegment` 의 시그니처는 다음과 같습니다.

```kotlin
data class LineInfo(
    val lineIndex: Int,
    val segments: List<LineSegment>,
    val lineHeight: Long,        // lineSpacing 적용 후 (EMU)
    val baselineOffset: Long,    // line top 기준 (EMU)
    val width: Long,             // 이 줄의 실제 텍스트 폭 (EMU) — 강제 1문자 line 은 contentWidthEmu 초과 가능
    val endCharOffset: Int       // paragraph 안 절대 char offset (exclusive) — boundary 검출 §3.4 에서 사용
)

data class LineSegment(
    val run: Run,
    val startOffset: Int,        // Run.text 안 시작 offset (inclusive)
    val endOffset: Int,          // Run.text 안 끝 offset (exclusive)
    val widthEMU: Long
)
```

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/layout/model/ParagraphLineLayout.kt:LineInfo` / `:LineSegment`. `ParagraphLineLayout.paragraphId` 는 `ParagraphId` 가 아니라 그 raw 문자열입니다 (`app/src/main/java/com/starpiece/docunote/domain/layout/model/ParagraphLineLayout.kt:ParagraphLineLayout`).

빈 paragraph 는 첫 Run(carrier)의 서식으로 측정한 높이의 빈 line 1개로 표현되며, carrier 가 없으면 `TextFormat.DOCUMENT_DEFAULT`(12pt) 기준입니다. `width = 0` / `endCharOffset = 0` 입니다 (`app/src/main/java/com/starpiece/docunote/presentation/layout/AndroidLineBreaker.kt:createEmptyParagraphLayout`). 이 측정 기준(빈 문단이 보유하는 문자 서식 carrier 와 그 승계·낙하 규칙)의 계약은 [editor Spec §20.6](/Docs/Specs/editor/docunote-editor-spec) 이 소유하며, 본 절은 그 서식으로 측정한다는 사실만 규정합니다.

#### 3.2.2 Alignment / lineSpacing / indent 적용 [목표 설계]

- **alignment**: line 의 `width` 와 contentArea.width 의 차이를 기준으로 line 의 시작 X 를 산출합니다.
  - `LEFT`: `x = 0`
  - `CENTER`: `x = (contentArea.width - line.width) / 2`
  - `RIGHT`: `x = contentArea.width - line.width`
  - `JUSTIFY`: line 의 segment 사이 word-spacing 을 균등 분배 (마지막 line 은 `LEFT` 처리)
- **lineSpacing**: `paragraph.format.lineSpacing` 배수를 lineHeight 에 적용. `lineHeight = baseHeight * lineSpacing` (배수 모델, 1.0 = 100%, 1.5 = 150%).
- **firstLineIndent**: 첫 line 의 시작 X 에 `paragraph.format.firstLineIndent` 만큼 우측 이동.
- **paragraph spacing**: `paragraph.format.spaceBefore` 와 `spaceAfter` (EMU) 를 paragraph.bounds 의 top / bottom 에 가산.

#### 3.2.3 Run baseline / glyph bounds 계산 [목표 설계]

line-local baseline = `line.top + baselineOffset` — 여기서 line.top 은 TextBlock-local 문단 블록 top(§3.3) 기준입니다. Run 의 glyph bounds 는 segment 단위로 (line.x + segment 누적 width, line.top, segWidthEmu, lineHeight) 형태로 캐시합니다 (§12.2).

cursor 좌표 query 시 (§10) baseline 은 caret rendering 의 anchor 점이 됩니다.

### 3.3 문단 블록 오프셋 산출 (TextBlock-local EMU) [목표 설계]

각 paragraph 가 차지하는 TextBlock-local 세로 구간은 이전 paragraph 들의 오프셋 누적으로 산출합니다.

```
paragraphTopOffsetEmu = 이전 paragraph 들의 paraHeightTotal 누적 합산  // 첫 paragraph 는 0
paraHeightTotal       = paragraph.format.spaceBefore + lineLayout.totalHeight + paragraph.format.spaceAfter
```

`paragraphTopOffsetEmu` 는 PermanentPage 의 첫 paragraph 부터 누적 합산한 값이며, contentArea.top 에 의존하지 않는 TextBlock-local 좌표입니다. Page-local 변환 규칙은 §1.4 다 (`topYInContent` 는 이 오프셋을 표시 슬라이스 관점으로 노출한 값).

### 3.4 boundary 초과 검출 [계약]

PermanentPage `P` 의 contentArea.height 안에 들어가는 영역의 끝 char-level 위치를 `(lastFitParaIndex, lastFitCharInPara)` 라 합니다. boundary 검출은 **줄 단위 분할 (line break boundary)** 로 수행됩니다 — 한 paragraph 가 단일 페이지 안에 들어가지 않을 때 paragraph 안의 줄 분할 위치 char offset 까지를 fit 영역으로 산출합니다.

```
fun computeFitRange(P: PermanentPage): Pair<Int, Int>
    // returns (lastFitParaIndex, lastFitCharInPara) — 다음 char 부터 자식 EphemeralPage 로 이동
    val contentArea = computeContentArea(P.pageSettings)
    var accumulatedHeight = 0L
    for (i in P.flow.paragraphs.indices)
        val paragraph = P.flow.paragraphs[i]
        val paragraphLineLayout = getOrComputeLineLayout(paragraph, contentArea.width)

        // paragraph 진입 — spaceBefore 를 줄 단위 예산에서 먼저 소비 (아래 재적용 규약)
        accumulatedHeight += paragraph.format.spaceBefore

        if paragraphLineLayout.lines.isEmpty()
            // 빈 문단 — spaceAfter 도 가산하고 다음 문단으로 전진.
            // 예산 초과 여부를 판정하지 않는다 (line 이 없어 분할 지점이 없음).
            accumulatedHeight += paragraph.format.spaceAfter
            continue

        // 시작 line — 위임 형에서는 §3.4.2 규칙 1 의 startLine, 본 특수형(startChar = 0)에서는 항상 0
        val startLine = 0

        // 줄 단위 분할 (line break boundary) — 예산 안에 들어가는 마지막 line 까지를 fit 영역으로
        var lastFitLineIndex = -1
        for (lineIdx in startLine until paragraphLineLayout.lines.size)
            val line = paragraphLineLayout.lines[lineIdx]
            if accumulatedHeight + line.lineHeight > contentArea.height
                break
            accumulatedHeight += line.lineHeight
            lastFitLineIndex = lineIdx

        if lastFitLineIndex < 0
            if (i, 0) == 시작 튜플   // 위임 형에서는 (startPara, startChar), 본 특수형에서는 i == 0
                // 퇴화 구성 — 아직 아무 line 도 놓지 않았으므로 시작 line 을 예산 초과인 채
                // 강제 배치하고 계속 진행한다 (아래 "퇴화 구성 — 강제 1줄 배치")
                lastFitLineIndex = startLine
                accumulatedHeight += paragraphLineLayout.lines[startLine].lineHeight
            else
                // 이 페이지에 이미 다른 line 이 놓임 — paragraph 통째로 다음 자식으로
                return Pair(i, 0)

        if lastFitLineIndex < paragraphLineLayout.lines.lastIndex
            // 일부 line 만 fit — 들어가는 마지막 line 의 끝 char offset 이 줄 분할 위치
            return Pair(i, paragraphLineLayout.lines[lastFitLineIndex].endCharOffset)

        // 전 line fit — spaceAfter 가산 후 다음 paragraph 로 전진
        accumulatedHeight += paragraph.format.spaceAfter

    return Pair(P.flow.paragraphs.size, 0)  // 모두 fit
```

viewport 형에서 `startChar > 0` 인 첫 문단의 시작 line 과 말미 경계 처리는 §3.4.2 참조.

`paragraphLineLayout.lines[lineIdx].endCharOffset` 은 해당 line 의 마지막 char 의 paragraph 안 절대 offset (line 의 마지막 segment.endInRun 들의 paragraph 누적 char offset) 입니다.

**정상 케이스 (paragraph 가 단일 페이지 안)**: `(lastFitParaIndex, 0)` 형태로 paragraph 경계로 자연 정렬된 결과 반환.

**paragraph 한 페이지 초과 케이스**: `(lastFitParaIndex, lastFitCharInPara)` 의 `lastFitCharInPara > 0` 형태로 paragraph 안의 줄 분할 위치 char offset 반환. `lastFitCharInPara > 0` 인 fit range 가 자식 EphemeralPage 의 `flowRange.endCharInPara` (또는 다음 자식의 `startCharInPara`) 로 사용되어, paragraph 의 일부 char range 만 viewport 로 노출하는 EphemeralPage 가 자동 생성됩니다.

`(lastFitParaIndex, lastFitCharInPara) < (P.flow.paragraphs.size, 0)` (사전적 비교) 이면 boundary 초과 — §4 의 자동 생성 트리거.

**산식 단일화 (위임)**: `computeFitRange(page, contentArea)` 는 자체 fit 루프를 보유하지 않고, `(startPara, startChar) = (0, 0)`, 상한 `(endPara, endChar) = (page.flow.paragraphs.size, 0)` 로 `computeFitRangeForViewport` (§4.2) 에 위임합니다 — PermanentPage 전체 fit 판정은 viewport fit 판정(§4.2)의 시작 offset 0 특수형입니다. 위 의사코드는 그 위임 대상의 거동을 기술한 것이며, 별도 산식 사본을 두지 않습니다 (fit 생산자 1개 — [ADR-0036](/Docs/Decisions/ADR-0036-페이지표시슬라이스단일생산자계약)). 위임 대상의 시작 line lookup·말미 경계 규약은 §3.4.2 가 소유합니다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:computeFitRange` (실 시그니처는 `(page, contentArea)` 2인자이며 contentArea 를 호출 측에서 주입합니다. 본문은 `computeFitRangeForViewport` 위임 1줄). 산출 결과는 §12.3 의 boundary metric 캐시에 저장됩니다 (`app/src/main/java/com/starpiece/docunote/domain/layout/model/PageBoundaryMetric.kt:PageBoundaryMetric`).

**퇴화 구성 — 강제 1줄 배치**: `contentArea.height` 가 **그 산출의 시작 line** 의 `lineHeight` 보다 작은 구성을 **퇴화 구성** 이라 합니다. 이 구성에서는 첫 iteration 에서 시작 line 조차 예산을 넘기지만, 위 산식은 **아직 아무 line 도 놓지 않았고 현재 위치가 시작 튜플과 같을 때 그 시작 line 을 강제로 배치** 합니다 — 폭 축에서 첫 문자조차 들어가지 않는 폭을 강제 1문자로 배치하는 규약(§3.2.1)과 대칭입니다. 따라서 `computeFitRange` 는 시작 line 을 포함한 정상 산출을 내며 부모 PermanentPage 의 fit 영역이 빈 범위가 되지 않습니다. 강제 배치된 line 은 `accumulatedHeight > contentArea.height` 상태로 표시 슬라이스에 실립니다 — 배치 Y 는 그대로이고(§1.4 가산 규칙 불변) 렌더의 텍스트 clip 은 contentArea 가 아니라 page bounds(`PageSize.toRectEMU()`)이므로, 그 line 은 contentArea 하단을 넘어 **페이지 경계까지 온전히 보이며** 페이지 밖으로 나가는 부분만 잘립니다(렌더 범위의 정본은 [renderer Spec](/Docs/Specs/renderer/docunote-renderer-spec) §3.3). 폭 축의 강제 1문자(§3.2.1)도 같습니다 — contentArea 우단이 아니라 페이지 우측 경계에서만 잘립니다. 이 절단에는 적중의 귀결이 하나 따릅니다 — 강제 1문자가 페이지 밖으로 잘린 경우 그 글자의 끝 경계(advance 끝)는 페이지 밖에 놓이고, 적중 게이트(§11.1)의 `∩ page bounds` 항이 페이지 밖의 점을 배제하는 데다 게이트 통과 뒤의 x→char offset 매핑은 advance 전체가 x 안에 든 글자만 세므로(`breakText`), 그 글자 뒤(char offset 1)에는 탭으로 도달할 수 없고 키보드 커서 이동(`MoveDirection.LineEnd` 등)으로만 도달합니다.

위 정의의 **시작 line** 은 §3.4.2 규칙 1 의 `startLine` 입니다 — 시작 문단이고 `startChar > 0` 이면 `findLineBoundaryIndex(startChar)`, 그 외에는 0 입니다. 위 의사코드는 시작 offset 0 특수형이라 `startLine` 이 항상 0(= 첫 line)이지만, 자식 EphemeralPage 가 문단 중간을 이어받는 구간(§4.2 viewport fit)에서는 이어받은 시작 line 이 강제 배치 대상이 됩니다.

퇴화 구성에서의 거동은 다음과 같습니다.

| 항목 | 거동 |
|---|---|
| `computeFitRange` | 첫 line 을 포함한 정상 산출 — 부모가 최소 한 줄을 표시한다 (빈 범위 아님) |
| 첫 자식 `EphemeralPage.flowRange.start` | `(0, 0)` 초과 — 첫 자식의 start 는 부모 fit 경계(§4.2 `pBoundaryEnd`)이고 그 경계가 항상 전진하므로, "자식을 보유한 PermanentPage 의 첫 자식 start 는 `(0, 0)` 초과" 라는 전제가 이 구성에서도 성립한다 |
| `hitTestText` (§11.1) | 슬라이스에 가시 line 이 존재하므로 clamp 대상 캡처가 있다 — 적중 게이트(`contentArea ∪ (텍스트 extent ∩ page bounds)`) 안 탭은 강제 배치된 line 에 직접 hit 하거나 그 line 으로 clamp 되어 커서를 만든다. 강제 배치된 line 이 contentArea 를 넘어 여백에 그려진 부분(세로 — 하 여백 띠 / 가로 — 강제 1문자의 우 여백 부분)도 텍스트 extent 안이라 커서가 찍히며, 그 line 의 폭 밖·아래의 여백 띠와 페이지 밖은 null 이다 |
| 오버플로 해소 | 페이지마다 한 줄씩 전진하므로 owner flow 의 남은 구간을 유한 단계에 소진한다 — §4 의 자동 생성 cascading 은 반드시 종료한다 |

**페이지 수는 본문 줄 수에 비례하며 상한이 없습니다.** 퇴화 구성에서 한 페이지가 담는 line 은 1 개이므로 EphemeralPage 수가 남은 줄 수와 같아지고, §4.2 의 cascading 루프에는 페이지 수 cap 이 없습니다. 폭 축까지 퇴화하면(§3.2.1 강제 1문자) 줄 수 자체가 문자 수만큼 늘어납니다. 진행과 종료는 보장되지만 자원 소비는 보장되지 않으며, 회복은 여백·용지를 되돌리는 편집 하나입니다.

이 구성은 **도달 가능** 하며 경로는 둘입니다. ⑴ **폰트 축** — 페이지 설정 UI 는 용지 치수의 하한을 100mm 로, 본문을 가로·세로 각각 20mm 이상으로 강제하므로 ([Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §26.4) 화면 조작만으로 만들 수 있는 본문 높이의 하한이 20mm 인데, 폰트 크기 프리셋의 상한 72pt (`app/src/main/java/com/starpiece/docunote/domain/model/FontSizePresets.kt:FontSizePresets`) 는 줄 높이 비율을 1.0 em 으로만 잡아도 25.4mm 라 그 하한을 넘습니다 — 예컨대 A5 가로(높이 148mm) + 하 여백 40mm + 상 여백 88mm(여백 편집 상한 100mm (`app/src/main/java/com/starpiece/docunote/presentation/compose/screens/LayoutTab.kt:MAX_MARGIN_EMU`) 로 입력한 값이 본문 보장으로 접힌 결과) 조합은 본문 높이가 정확히 20mm 이고, 여기에 72pt 를 얹으면 `contentArea.height < 첫 line 높이` 가 됩니다. ⑵ **로드 경로** — 구세대 wire 의 가로 문서를 로드할 때 실효 치수 정규화가 여백을 새 높이 대비 clamp 하면 ([dnote Format Spec](/Docs/Specs/dnote/dnote-format-spec) §6.7) 같은 결과에 닿고, 화면 입력 범위 밖 치수나 본문 20mm 미만 여백을 가진 문서도 보정 없이 실치수 그대로 열립니다 — 상류의 강제는 화면 발행 경계의 것이고 로드 경로는 I-P2 만 요구합니다.

**본 명세는 퇴화 구성을 계약 대상 구성으로 규정합니다.** LayoutEngine 은 I-P2 를 만족하는 어떤 치수·어떤 폰트 크기에서도 레이아웃을 종료하고 산출을 냅니다 — `computeFitRange` 는 빈 범위를 반환하지 않고, `hitTestText` 는 적중 게이트(§11.1) 안 탭에 대해 슬라이스의 가시 line 으로 clamp 합니다. 소비자는 퇴화 구성 전용 fail-safe 를 둘 필요가 없으며, 여백·폰트·용지 치수의 하한을 상류에서 강제하는 것도 계약에 포함되지 않습니다(상류 UI 가 두 축을 좁히더라도 엔진은 그 강제에 의존하지 않습니다). 페이지 경계까지 보이는 첫 줄(contentArea 를 넘어 여백에 그려지며, 페이지 밖으로 나가는 부분만 잘린다)과 줄 수에 비례하는 페이지 수는 이 계약이 수용하는 귀결입니다. §4.4 의 I-LE1 검증은 존치합니다 — 진행 없는 line(`endCharOffset` 이 시작 char 와 같은 line)을 내는 결함 `ILineBreaker` 구현에 대한 방어선이며, 정상 breaker 아래에서는 강제 배치가 매 페이지 전진을 보장하므로 그 위반 상태 자체가 만들어지지 않습니다.

#### 3.4.1 `spaceBefore` 재적용 규약 [계약]

**재적용 규약**: `spaceBefore` 는 문단이 등장하는 **페이지마다 그 페이지에서 다시 소비**됩니다. 소비 지점은 둘이며 둘 다 "문단이 그 페이지에 처음 등장하는 지점" 입니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:computeFitRangeForViewport` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:computePageTextSlice`

| 산출 | 소비 지점 | 반영 대상 |
|---|---|---|
| fit 산식 (§3.4 의사코드 / §4.2 `computeFitRangeForViewport`) | paragraph 진입 시 | `accumulatedHeight` — 그 페이지에 들어가는 line 수 판정에 반영 |
| 표시 슬라이스 (§13.5 `computePageTextSlice`) | 그 문단의 첫 표시 entry 진입 시 | `entry.topYInContent` — 렌더·캐럿·hit-test 의 배치 Y |

따라서 부모 PermanentPage 와 자식 EphemeralPage 에 걸친 문단은 **양쪽 페이지에서 각각 자기 `spaceBefore` 만큼 아래에서 시작**합니다. **이 정합은 무조건이 아니라 fit 생산(§3.4.2 규칙 1)과 표시 슬라이스가 같은 변환 `findLineBoundaryIndex` 로 스냅하고, 부모 metric 이 자기 검증(§3.4.2 규칙 3)되므로 성립합니다** — fit 산식(부모 end)과 표시 슬라이스(자식 start)가 같은 소비 엔진의 재-layout 산출을 입력으로 받는 것이 정상 경로이고([ADR-0038](/Docs/Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅) — 매체 export·화면 로드 진입점의 재-layout 채택), 저장된 `flowRange` 가 다른 격자에서 만들어진 경우에는 `computePageTextSlice`(§13.5)의 경계 스냅이 소비 격자 기준으로 이 정합을 다시 성립시킵니다 ([ADR-0036](/Docs/Decisions/ADR-0036-페이지표시슬라이스단일생산자계약)).

**경계 스냅 산식**: `ParagraphLineLayout.findLineBoundaryIndex(charOffset)` 는 "`endCharOffset ≤ charOffset` 인 line 의 개수" 를 반환합니다 — char 경계 이전(포함)에서 완결되는 line 수이자 첫 미완결 line 의 index 이며, 전 line 이 완결되면 `lines.size` 입니다. `computePageTextSlice` 는 부모의 end 를 `findLineBoundaryIndex(endCharInPara) − 1`(경계 이전에 완결된 마지막 line)로, 자식의 start 를 `findLineBoundaryIndex(startCharInPara)`(그 다음 line)로 절단합니다 — 같은 anchor(`findLineBoundaryIndex(B)`)에서 유도되므로 부모·자식 어느 쪽도 상대의 line 을 다시 그리지 않는 서로소+합집합이 구성상 성립합니다. 저장된 경계가 소비 격자 line 의 **내부**에 떨어지면(교차 엔진 발산 또는 구버전 fit 산식이 만든 퇴화 경계 — 통째 fit 을 정규화하지 않던 산출 `(P, textLength)`) 그 line 은 자식 쪽에만 온전히 실리고 부모는 그 앞에서 절단되며, 자식의 start 가 자기 `lines.size` 에 닿는 경우 자식 entry 는 `visibleLines = IntRange.EMPTY` 로 산출됩니다 — 렌더·hit-test·caret·selection 각 소비자는 이 EMPTY entry 를 정당 입력으로 처리해야 합니다(§13.5).

`spaceAfter` 는 문단의 **전 line 이 그 페이지 예산에 들어갔을 때만** 가산됩니다 — 부분 fit 문단은 그 페이지에서 `spaceAfter` 를 소비하지 않습니다.

**EMPTY entry 와 의도된 비대칭**: 표시 슬라이스가 `visibleLines` 를 빈 범위로 싣는 entry (이하 **EMPTY entry**) 는 두 원인에서 나옵니다 — ⑴ 문단의 line 이 하나도 없는 경우(`lines.isEmpty()`), ⑵ 위 경계 스냅 절단으로 이 격자에서 표시할 line 이 하나도 남지 않은 경우. 두 원인 모두 산출은 같습니다: `visibleLines = IntRange.EMPTY` · `partialHeight = 0` 이며 그 문단의 `spaceBefore` · `spaceAfter` 를 소비하지 않습니다 (§13.5 계약 요약과 같은 규약). ⑴ 에서는 fit 산식이 같은 문단의 `spaceBefore` · `spaceAfter` 를 모두 가산하므로 두 산출이 어긋나는데, 이는 의도된 비대칭입니다 — 표시 슬라이스의 `topYInContent` 는 **그릴 line 이 있는 문단의 배치 Y** 를 정의하는 값이고, 그릴 line 이 없는 문단에는 배치할 대상이 없기 때문입니다. EMPTY entry 는 결함 표지가 아니라 정당한 슬라이스 산출이며, 소비자별 처분은 §13.5 가 규정합니다.

이 규약을 인용하는 곳: §8.4(분할선 anchor 와의 차이) · §10.1(캐럿 원점 · EMPTY 도달 fail-loud) · §11.1(hit-test 의 EMPTY skip) · §13.5(`computePageTextSlice` 계약 요약) · [renderer Spec](/Docs/Specs/renderer/docunote-renderer-spec) §4.2.1·§5.1.

#### 3.4.2 fit 경계와 표시 슬라이스의 보존 규약 [계약]

fit 산식(§3.4)이 만드는 페이지 경계와 표시 슬라이스(§13.5)가 읽는 경계는 같은 char→line 변환에서 유도된다. 본 절은 그 변환과 두 산출의 관계를 규정한다.

**규칙 1 — 생산측 시작 line 과 말미 경계.** viewport fit 은 시작 문단의 시작 line 을 `findLineBoundaryIndex(startChar)` 로 구한다. 그 결과가 `lines.size` 인 경계를 **말미 경계**라 한다 — 이 격자에서 그 문단이 시작할 line 이 없는 상태다. 말미 경계에서 문단은 viewport 에 기여 0 으로 전진하며 `spaceBefore` · `spaceAfter` 어느 것도 소비하지 않는다. 이는 표시 슬라이스가 같은 문단에 `visibleLines = IntRange.EMPTY` 를 내면서 spacing 을 소비하지 않는 것과 대칭이다(§3.4.1 · §13.5). 전진 후의 경계 튜플은 직전 튜플보다 사전적으로 크다(I-LE1).

```
startLine = (문단이 viewport 의 시작 문단이고 startChar > 0) ? findLineBoundaryIndex(startChar) : 0
if (startLine == lines.size) {           // 말미 경계
    accumulatedHeight -= spaceBefore     // 진입 시 가산분 되돌림 (spaceAfter 는 미가산)
    다음 문단 선두로 전진; 이 문단은 이 viewport 에 기여하지 않는다
}
```

말미 경계의 **정규화**(말미면 다음 문단 선두)는 `findLineBoundaryIndexOrNull` 하나가 정의한다. fit arm 은 비지역 continue 제약으로 같은 판별(`startLineIdx >= lines.size`)을 인라인으로 수행한다. `endCharOffset` 을 직접 비교해 line 을 세는 코드는 이 변환 밖에 두지 않는다. 실제 line breaker 격자에서는 line 의 `endCharOffset` 이 강한 증가라 말미 경계가 시작 경계로 산출되지 않지만, `ILineBreaker` 계약(§13.4)이 강한 증가를 요구하지 않으므로 본 규칙은 계약 방어선이다.

**규칙 2 — 표시 경계 보존 (I-LE3).** 하나의 laid-out Document 상태에 대해, 질의를 받은 소비 엔진이 부모 boundary metric 을 규칙 3 으로 자기 검증하고 자식 `flowRange` 가 그 엔진과 같은 line 격자에서 해석될 때, 한 문단의 line 집합은 그 문단을 표시하는 페이지들의 `visibleLines` 의 서로소 합집합과 같다. 특히 부모 PermanentPage 슬라이스의 마지막 비-EMPTY entry 와 첫 자식 EphemeralPage 슬라이스의 첫 비-EMPTY entry 는 이음매가 연속이다 — 같은 문단이면 부모의 `visibleLines.last + 1` 이 자식의 `visibleLines.first` 이고, 다른 문단이면 부모 entry 가 그 문단의 마지막 line 까지 표시하고 자식 entry 는 다음 비-빈 문단의 line 0 에서 시작한다. 부모와 자식의 격자가 같다는 근거는 I-EP2(자식 `pageSettings` 는 부모 사본)다. 본 규칙은 매체 사이의 쪽수 동일을 주장하지 않는다.

**규칙 3 — boundary metric 의 산출 원본 자기 검증.** Tier-3 캐시 entry 는 metric 과 함께 그 metric 을 산출한 원본 `TextFlow` 참조를 보관한다. 조회는 질의된 페이지의 `flow` identity 와 `contentArea` 동등을 대조해 둘 다 일치할 때만 캐시 값을 반환하고, 불일치이거나 부재면 동기 재산출 후 새 원본으로 갱신한다. 따라서 어느 LayoutEngine 인스턴스가 어느 시점의 Document 를 질의하든 부모 PermanentPage 의 fit 경계는 그 Document 의 그 페이지에서 산출된 값이다. 캐시 정합은 호출자의 무효화 규율에 의존하지 않으며, 명시 무효화(§12.3)는 선택적인 조기 evict 다.

**규칙 4 — 관측.** 첫 자식 EphemeralPage 의 슬라이스를 산출할 때 부모의 boundary metric 이 자기 검증을 통과한 상태로 캐시에 있으면, 부모 end 와 자식 start 를 각각 line 경계로 스냅해 비교하고 불일치를 invariant ID `I-LE3` 과 함께 경고로 채록한다. 부모 metric 이 없거나 원본이 어긋나 있으면 재산출을 유발하지 않고 관측을 건너뛴다(§12.3 의 성능 계약). 채록은 같은 부모에 대해 불일치 튜플 조합이 바뀔 때만 발생한다. 기본 로거는 무동작이므로(§13.2) 관측은 로거를 주입한 조립에서만 남는다.

**규칙 5 — 측정 격자 정준성.** `ITextMeasurement` 구현은 매체·기기 DPI 와 무관한 **정준 측정 격자** — 측정 정준 DPI(§17)의 Paint 와 선형 advance — 에서 폭·경계를 산출한다. 따라서 정준 앱(정준 측정 격자로 layout 을 산출하는 앱 — 이하 같다)이 산출한 하나의 문서에 대해 매체(화면 · PDF · 썸네일)와 기기 사이의 줄바꿈 · 쪽수는 같다. 규칙 2 는 매체 사이의 쪽수 동일을 주장하지 않으며, 그 주장은 본 규칙이 정준 앱 산출 문서에 한해 한다. 구 앱 산출 문서의 저장 chain(`flowRange`)은 [ADR-0038](/Docs/Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅) 규정 1 의 진입점 재-layout 이 대체하고, 앱 내장 폰트 서브셋 밖 글리프(시스템 fallback)와 단어 분절축([ADR-0073](/Docs/Decisions/ADR-0073-단어경계산식의플랫폼BreakIterator위임재등재))은 이 규칙의 밖이다. 픽셀 변환(매체 DPI 적용)은 §1.4 대로 Renderer 호출 측 책임이며 측정 격자에는 관여하지 않는다 — 정준값의 정의 정본은 [Overview](/Docs/Overview) §5.2, 측정 Paint 의 플래그·풀 역할 계약은 [renderer Spec](/Docs/Specs/renderer/docunote-renderer-spec) §9.1 이 소유한다. 근거는 [ADR-0123](/Docs/Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리) · [ADR-0124](/Docs/Decisions/ADR-0124-텍스트측정래스터Paint의선형advance채택).

**소비자.** 렌더 · hit test · caret · selection 은 표시 슬라이스를 소비하며 본 절의 보존을 전제할 수 있다. EphemeralPage 를 대상으로 하는 페이지 삭제는 표시 슬라이스가 아니라 raw `flowRange` 를 삭제 범위로 소비한다 — 스냅이 적용되지 않으므로 둘의 일치는 정렬 입력에서만 성립하며, 말미 경계 자식은 문자 0 개와 문단 구분 1 개를 덮어 삭제 결과가 문단 병합이 된다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:computeFitRangeForViewport` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:ensurePageBoundaryMetric` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:snapToLineBoundaryTuple` · `app/src/main/java/com/starpiece/docunote/domain/layout/cache/PageBoundaryCache.kt:PageBoundaryCache` · `app/src/main/java/com/starpiece/docunote/domain/layout/model/ParagraphLineLayout.kt:findLineBoundaryIndex` · `app/src/main/java/com/starpiece/docunote/domain/layout/model/ParagraphLineLayout.kt:findLineBoundaryIndexOrNull` · (규칙 5) `app/src/main/java/com/starpiece/docunote/presentation/layout/AndroidTextMeasurement.kt:AndroidTextMeasurement` · `app/src/main/java/com/starpiece/docunote/presentation/layout/CanonicalLayoutDpi.kt:CanonicalLayoutDpi`

---

## 4. EphemeralPage 자동 생성 (Auto-Creation) [목표 설계]

### 4.1 트리거 조건 [목표 설계]

PermanentPage `P` 의 `flow.paragraphs` 가 contentArea.height 를 초과하면 (`computeFitRange(P) < P.flow.paragraphs.size`) 자동 생성 알고리즘 발동.

발동 시점: §6 의 Reflow 안에서 호출됩니다. 직접 호출 진입점은 `LayoutEngine.applyTextFlowChange()` (§13.1).

### 4.2 알고리즘 (단계별) [목표 설계]

자동 생성 알고리즘은 char-level FlowRange 를 인자로 다룹니다 — `FlowRange(startParaIndex, startCharInPara, endParaIndex, endCharInPara)` 의 4 필드 모두를 분배 산출에 사용합니다. `textLength` 가 0 인 paragraph (Run 0 개, 또는 zero-length carrier Run 1 개) 의 char range 는 `(i, 0) → (i+1, 0)` 으로 표현됩니다 (paragraph 자체의 boundary 는 paragraph 인덱스 +1, char offset 0).

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:autoCreateForPermanentPage`

**의사코드**:

```
fun autoCreateForPermanentPage(
    document: Document, P: PermanentPage
): Document
    val contentArea = computeContentArea(P.pageSettings)
    val (lastFitParaIndex, lastFitCharInPara) = computeFitRange(P)
    val pBoundaryEnd = Pair(lastFitParaIndex, lastFitCharInPara)
    val flowEnd      = Pair(P.flow.paragraphs.size, 0)

    if pBoundaryEnd == flowEnd
        if P.ephemeralPageIds.isEmpty()
            return document  // boundary 만족 + 자식 chain 도 원래 없음 — 변동 없음
        // boundary 는 만족하지만 기존 자식 chain 이 있음 — 전체 재계산 패턴으로 전량 폐기
        return replaceChain(document, P, newChildren = emptyList())

    // 1. id 재사용 pool = P 의 기존 자식 chain (순번, 결정론). 자식 **인스턴스**는 매 호출마다
    //    새로 만든다 — pool 은 id **값**에만 적용된다.
    val reusePool = P.ephemeralPageIds
    var reuseCursor = 0

    // 2. 부모 P 의 char range [pBoundaryEnd, flowEnd) 를 자식 Ephemeral 들에 분배
    var (remainingStartPara, remainingStartChar) = pBoundaryEnd
    val (remainingEndPara, remainingEndChar)     = flowEnd
    val newChildren = mutableListOf<EphemeralPage>()

    while Pair(remainingStartPara, remainingStartChar) < Pair(remainingEndPara, remainingEndChar)
        // 자식 boundary 안에 들어가는 char range 산출 (§3.4 동일 공식을 viewport 범위에 한정 적용)
        val childContentArea = computeContentArea(P.pageSettings)
        val (childEndPara, childEndChar) = computeFitRangeForViewport(
            P.flow.paragraphs,
            remainingStartPara, remainingStartChar,
            remainingEndPara,   remainingEndChar,
            childContentArea)

        // I-LE1 단조 증가 검증: 다음 자식의 flowRange.end 가 이번 단계 시작보다 사전적으로
        // 엄격히 전진하지 못하면(작아지거나 같으면) 무한 루프 — invariant 위반으로 즉시 throw.
        if Pair(childEndPara, childEndChar) <= Pair(remainingStartPara, remainingStartChar)
            throw DomainInvariantViolation(
                "EphemeralPage cascading flowRange not monotonic: " +
                "($remainingStartPara, $remainingStartChar) → ($childEndPara, $childEndChar)",
                "I-LE1")

        // 새 EphemeralPage 인스턴스 (항상 신규 생성). id 값만 pool 에 남은 순번이 있으면
        // 재사용하고, 없으면(chain 증가분) 새로 발급한다.
        val childId = if reuseCursor < reusePool.size then reusePool[reuseCursor] else PageId.generate()
        reuseCursor += 1
        newChildren.add(EphemeralPage(
            id = childId,
            pageSettings = P.pageSettings,          // 부모 사본 (I-EP2)
            overlays = emptyList(),                  // I-EP1
            flowRange = FlowRange(
                startParaIndex   = remainingStartPara,
                startCharInPara  = remainingStartChar,
                endParaIndex     = childEndPara,
                endCharInPara    = childEndChar)))

        remainingStartPara = childEndPara
        remainingStartChar = childEndChar

    // 3. P 의 ephemeralPageIds 갱신 + Document.pages 갱신 — 전체 재계산(일괄 교체)
    return replaceChain(document, P, newChildren)
```

`computeFitRangeForViewport(paragraphs, startPara, startChar, endPara, endChar, contentArea)` 는 §3.4 의 줄 단위 분할 공식을 char-level viewport 범위에 한정 적용하여 `(endPara, endChar)` 의 char-level 결과를 반환합니다. 시작 line lookup 과 말미 경계 규약은 §3.4.2 [계약] 이 소유합니다.

본 절의 `replaceChain` 은 절차를 설명하기 위한 추상 표기이며 코드에 같은 이름의 심볼은 없습니다 — 구현 대응은 `LayoutEngineImpl` 의 `replacePermanentPage`(자식 chain skipEnd 일괄 교체)와 `newPermanentPageWithChildren` 조합입니다.

`replaceChain(document, P, newChildren)` 은 `P` 의 위치를 찾아 `P` 직후의 기존 EphemeralPage 들(다음 PermanentPage 직전까지)을 전량 제거하고 `newChildren` 으로 **일괄 교체**합니다 — 개별 자식을 `insertPageAfter` / `removePage` 로 점진 갱신하지 않습니다. `newChildren` 의 각 원소가 pool 에서 재사용한 id 를 가지면 그 id 는 문서 안에서 값이 이어지고, pool 을 넘어서는(구 chain 이 더 길었던 경우의) 잉여 구 id 만 이 일괄 교체로 소멸합니다.

### 4.3 cascading 생성 (boundary 초과 해소까지) [목표 설계]

§4.2 의 while 루프가 cascading 을 자연 표현합니다. 각 iteration 에서 자식 EphemeralPage 의 contentArea 안에 들어가지 않는 char range 가 있으면 다음 자식 EphemeralPage 로 이동, 그 자식도 초과하면 그 다음 자식 — 모든 char range 가 분배될 때까지 자식 chain 이 확장됩니다.

cascading 은 PermanentPage `P` 의 자식 chain 안에서만 발생합니다. 다른 PermanentPage 에 영향 0 (I-FP5 강제, §6.4).

### 4.4 Invariant 보장 [목표 설계]

자동 생성 알고리즘 종료 후 다음 invariant 가 모두 성립합니다.

| Invariant | 보장 방식 |
|-----------|----------|
| **I-D2** (`pages.first()` PermanentPage) | `replaceChain` 이 `P` 자신의 위치는 그대로 두고 그 **직후**에만 자식들을 일괄 교체. PermanentPage 앞에 EphemeralPage 삽입 안 함 |
| **I-D3** (orphan 금지) | 새 EphemeralPage 들은 `replaceChain` 이 자식 교체와 `P.ephemeralPageIds` 갱신을 같은 호출 안에서 함께 수행 |
| **I-D4** (sequence 일치) | `replaceChain` 이 `newChildren` 리스트 순서 그대로 `P` 직후에 일괄 삽입하므로 `Document.pages` 안 등장 순서 = `newChildren` 순서 = 갱신된 `P.ephemeralPageIds` 순서 |
| **I-PP4** (자식 flowRange 정렬, 겹침/gap 없음) | `(remainingStartPara, remainingStartChar)` → `(childEndPara, childEndChar)` 의 사전적 단조 증가 + `newFlowRange` 의 인접 결합 (인접 자식의 `(endParaIndex, endCharInPara)` == 다음 자식의 `(startParaIndex, startCharInPara)`) |
| **I-EP1** (EphemeralPage overlays empty) | 새 EphemeralPage 는 `overlays = emptyList()` 로 생성 |
| **I-EP2** (pageSettings 부모 사본) | `pageSettings = P.pageSettings` 로 생성 |
| **I-EP3** (`(start) <= (end)` 사전적) | `(remainingStartPara, remainingStartChar) <= (childEndPara, childEndChar)` 로 산출 |
| **I-EP4** (char range 가 부모 흐름 안 유효) | `(childEndPara, childEndChar) <= (remainingEndPara, remainingEndChar) <= (P.flow.paragraphs.size, 0)` 로 보장 |
| **I-LE1** (자식 chain flowRange 단조 증가) | while 루프 안에서 `(childEndPara, childEndChar) > (remainingStartPara, remainingStartChar)` 사전적 엄격 비교 검증(동등도 위반) — 위반 시 `DomainInvariantViolation("...", "I-LE1")` throw — cascading 무한 루프 방지 (LayoutEngine 자체 invariant). 정상 `ILineBreaker` 아래에서는 §3.4 의 강제 1줄 배치가 매 페이지 전진을 보장하므로 이 위반에 도달하지 않는다 — 진행 없는 line 을 내는 결함 구현에 대한 방어선으로 남는다 |
| **I-PP3** (부모 표시 ∪ 자식 = 전체 cover) | 첫 자식 start = `pBoundaryEnd`(부모 fit 경계, §4.2), 이후 자식은 인접 연속, 마지막 자식 end = `(P.flow.paragraphs.size, 0)` — 분배 루프가 남은 char range 를 전량 소진할 때까지 종료하지 않음. 모델 차원 검증은 [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) §5.3 이 소유하며, 접합의 line 수준 보존은 I-LE3(§3.4.2) 이 규정하고 Tier-3 자기 검증이 세대 간에도 성립시킨다 |
| **I-LE3** (표시 경계 보존) | 첫 자식 start = `pBoundaryEnd`(§4.2) 로 자동 생성이 이음매를 세운다. 질의 시점의 성립(부모 metric 자기 검증)은 §3.4.2 규칙 3 위임 — 자동 생성의 사후 조건이 아니다 |

---

## 5. EphemeralPage 자동 소멸 (Auto-Disposal) [목표 설계]

### 5.1 트리거 조건 [목표 설계]

EphemeralPage `E` 의 `flowRange` 가 빈 char range (`(startParaIndex, startCharInPara) == (endParaIndex, endCharInPara)`, 사전적 동등) 가 되면 자동 제거 트리거 발동 (D10).

발동 시점: §6 의 Reflow 안에서 텍스트가 줄어들어 자식들의 flowRange 가 부모 / 이전 자식들로 흡수된 결과 마지막 자식들이 빈 char range 로 수렴할 때.

### 5.2 알고리즘 (단계별) [목표 설계]

**의사코드**:

```
fun autoDisposeEmptyEphemerals(
    document: Document, P: PermanentPage
): Document
    val updatedDocument = document.toBuilder()
    val updatedChildIds = P.ephemeralPageIds.toMutableList()

    val iter = updatedChildIds.listIterator()
    while iter.hasNext()
        val childId = iter.next()
        val child = updatedDocument.getPage(childId) as EphemeralPage
        // 빈 char range 트리거 (D10): (start) == (end) 사전적 동등
        if Pair(child.flowRange.startParaIndex, child.flowRange.startCharInPara) ==
           Pair(child.flowRange.endParaIndex,   child.flowRange.endCharInPara)
            updatedDocument.removePage(childId)
            iter.remove()

    if updatedChildIds != P.ephemeralPageIds
        updatedDocument.replacePage(P.id, P.copy(ephemeralPageIds = updatedChildIds))

    return updatedDocument.build()
```

자동 소멸은 **trailing empty 만 제거**하지 않고, **모든 위치의 빈 char range EphemeralPage 를 제거**합니다 (I-PP4 의 gap 없음 invariant 와 결합되어, 빈 자식이 중간에 존재하는 상태는 reflow 중간 단계에서만 발생할 수 있는 일시적 상태이며, autoDispose 호출 시점에는 이미 자식들의 flowRange 가 인접 상태로 수렴되어 있어야 함).

### 5.3 cascading 소멸 [목표 설계]

§4.2 의 자동 생성은 새 자식 chain 을 **일괄 교체**하므로, 분배할 paragraph 가 더 이상 없는 잉여 자식(재사용 pool 을 넘어서던 구 chain 말미)은 별도의 제거 단계 없이 그 교체로 소멸합니다 — 이것이 cascading 소멸의 일부입니다. §5.2 는 그 후 cleanup 단계로, reflow 진행 중 빈 범위로 수렴한 자식(일괄 교체로는 사라지지 않고 chain 안에 남는 자식)을 제거하는 안전망입니다.

### 5.4 Invariant 보장 [목표 설계]

자동 소멸 종료 후 다음 invariant 가 성립합니다.

| Invariant | 보장 방식 |
|-----------|----------|
| **I-D3** (orphan 금지) | 자식 제거 시 `P.ephemeralPageIds` 에서 동시에 제거 |
| **I-D4** (sequence 일치) | `Document.pages` 에서도 동시에 제거 |
| **I-PP3** (char range cover) | 빈 char range 자식 제거는 cover 합집합에 영향 0 (빈 char range 는 cover 0) |
| **I-PP4** (gap 없음, char-level) | reflow 가 인접 자식들의 flowRange 를 char-level 인접 결합으로 수렴시킨 후 호출하는 것이 전제. autoDispose 자체는 인접성 검증을 별도 수행하지 않음 |

---

## 6. Reflow [목표 설계]

### 6.1 입력 (TextFlow 변경 이벤트) [목표 설계]

Editor 가 다음 변경 발생 시 LayoutEngine 에 reflow 요청:

| 변경 | 의미 |
|------|------|
| **Paragraph 추가** | `P.flow.paragraphs` 에 새 paragraph 삽입 (특정 인덱스) |
| **Paragraph 삭제** | `P.flow.paragraphs` 에서 paragraph 제거 |
| **Paragraph 수정** | paragraph 의 `runs` / `format` 변경 (텍스트 입력 / 서식 변경) |
| **PageSettings 변경** | `P.pageSettings` 변경 (페이지 크기 / 여백 변경) |

### 6.2 알고리즘 (paragraph 추가 / 삭제 / 수정) [목표 설계]

본 절의 `reflowPermanentPage` / `reflowDocument` / `autoDisposeEmptyEphemerals` / `refreshBoundaryMetricCache` 는 절차를 설명하기 위한 추상 표기이며 코드에 같은 이름의 심볼은 없습니다 — 실제 진입점은 §13.5 의 `applyTextFlowChange` 입니다.

**의사코드**:

```
fun reflowPermanentPage(
    document: Document, P: PermanentPage,
    invalidatedParaIds: Set<ParagraphId> = emptySet()
): Document
    // 1. 변경된 paragraph 의 lineLayout 캐시 무효화
    for (paraId in invalidatedParaIds)
        invalidateLineLayoutCache(paraId)

    // 2. P 의 contentArea 안 boundary 검출 (§3.4)
    //    + cascading 자동 생성/재분배 (§4)
    var updatedDocument = autoCreateForPermanentPage(document, P)

    // 3. 잉여 빈 EphemeralPage 정리 (§5)
    val updatedP = updatedDocument.getPage(P.id) as PermanentPage
    updatedDocument = autoDisposeEmptyEphemerals(updatedDocument, updatedP)

    // 4. P 와 자식 Ephemeral 들의 boundary metric 캐시 갱신 (§12.3)
    refreshBoundaryMetricCache(updatedDocument, P.id)

    return updatedDocument
```

**Step 1** 은 변경된 paragraph 의 line layout (line break / line height) 만 다시 계산하도록 캐시를 무효화합니다 (§12.1). 변경되지 않은 paragraph 의 line layout 은 재사용됩니다.

**Step 2** 는 §4.2 의 자동 생성 / 재분배 알고리즘을 char 단위로 호출합니다. paragraph 변경 (텍스트 입력 / 삭제 / 서식 변경) 시 영향받은 char range 가 재계산되어, boundary 초과 시 자식 EphemeralPage 가 새로 생성되거나 기존 자식의 `flowRange` (char-level) 가 확장 / 축소됩니다. char 단위 cascading 으로 paragraph 안의 줄 분할 위치가 변하더라도 정확한 char offset 으로 자식 chain 이 갱신됩니다.

**Step 3** 은 빈 char range 로 수렴한 자식을 제거합니다.

**Step 4** 는 §12.3 의 boundary metric 캐시를 갱신합니다.

**Step 2 · Step 3 순서의 진입 경로별 비대칭**: 위 의사코드는 create(Step 2) → dispose(Step 3) 순서로 표기되어 있으며, 이는 §13.5 의 전체 재계산 진입점(`layoutDocument`)이 실제로 따르는 순서와 일치합니다. 반면 §13.5 의 증분 진입점 `applyTextFlowChange` 는 반대로 **dispose-first → create-after** 순서를 취합니다 — 직전 편집(paragraph 삭제·텍스트 흡수)으로 기존 자식의 `flowRange` 가 빈 범위로 수렴할 수 있어, 먼저 정리한 뒤 깨끗한 `P.ephemeralPageIds` 위에서 새 chain 을 산출하기 위해서입니다. 두 진입 경로의 이 순서 차이는 §4.2 의 id pool 재사용 규칙(폐기 예정 id 도 pool 에 있으면 재사용을 허용)이 자기모순 없이 성립하는 근거입니다 — 어느 순서든 재사용 pool 은 create 호출 시점의 `P.ephemeralPageIds` 이므로, dispose 가 먼저 온 경로(`applyTextFlowChange`)는 이미 정리된 뒤의 chain 이 pool 이 되고, create 가 먼저 온 경로(`layoutDocument`)는 아직 제거되지 않은 chain(폐기 예정 id 포함)이 pool 이 됩니다 — 두 경우 모두 같은 입력에 대해 같은 id 배열을 결정론적으로 산출합니다.

### 6.3 Cascading reflow (PermanentPage + 자식 Ephemeral 들) [목표 설계]

§4.2 의 while 루프가 자식 chain 을 순회하면서 `(remainingStartPara, remainingStartChar)` 의 사전적 단조 증가로 char range 분배를 자연 cascading 합니다. 텍스트 추가 시 마지막 자식이 boundary 초과하면 새 자식 생성, 텍스트 삭제 시 앞쪽 자식이 char range 흡수하면 뒤쪽 자식의 flowRange 축소 → cascading 소멸.

### 6.4 PermanentPage 사이의 흐름 격리 [목표 설계]

PermanentPage `P1` 의 reflow 는 `P1` 의 자기 흐름과 자식 EphemeralPage 들로만 cascading 합니다. 다른 PermanentPage `P2` 의 layout 호출 0 (I-FP5 강제).

**구현 정책**:

```
fun reflowDocument(
    document: Document, changedPermanentPageIds: Set<PageId>
): Document
    var updated = document
    for (pageId in changedPermanentPageIds)
        val P = updated.getPage(pageId)
        if P is PermanentPage
            updated = reflowPermanentPage(updated, P)
        // EphemeralPage 직접 변경은 발생하지 않음 (Editor 는 부모 PermanentPage 만 변경)
    return updated
```

`reflowPermanentPage` 는 호출된 `P` 의 자기 흐름과 자식 chain 만 처리합니다. 다른 PermanentPage 의 페이지 상수 (`Document.pages` 안에서의 절대 위치) 는 변동되지 않습니다 (§4.2 의 `replaceChain(document, P, ...)` 가 `P` 직후 영역 안에서만 동작).

---

## 7. 격상 (Promotion) [계약]

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:promote` — 하위 절 §7.1~§7.4 가 트리거·atomic 알고리즘·invariant 를 규정합니다.

### 7.1 트리거 (Editor 호출) [계약]

EphemeralPage `E` 의 표시 영역에 비텍스트 PageElement (`StrokeElement` / `ShapeElement` / `ImageElement` — `PageElement` sealed interface 의 전체 구현) 가 추가되려는 시점에 Editor 가 `LayoutEngine.promote(document, E.id, newOverlay)` 를 호출합니다.

`newOverlay` 는 **선택 인자** (`PageElement?`) 입니다 — overlay 추가가 트리거가 되는 위 시나리오뿐 아니라, overlay 없이 순수 구조 조작으로 EphemeralPage 를 PermanentPage 로 격상만 시키는 호출도 같은 atomic transaction 으로 처리합니다 (예: 자식을 보유한 PermanentPage 를 삭제할 때 첫 EphemeralPage 자식을 승계 격상시키는 경로 — [editor Spec §8.7](/Docs/Specs/editor/docunote-editor-spec)). 격상의 트리거는 overlay 추가만이 아니라 "구조 격상 필요" 라는 더 일반적인 사건입니다.

격상 전 `E.overlays.isEmpty()` (I-EP1) 이며, 격상 후 새 PermanentPage 의 `overlays` 에는 `newOverlay` 가 non-null 이면 포함되고 null 이면 빈 상태로 남습니다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:promote`, `app/src/main/java/com/starpiece/docunote/domain/document/model/PageElement.kt:PageElement`.

### 7.2 atomic 알고리즘 (staged Document commit-or-throw) [계약]

격상은 **함수 local 의 staged `Document` 를 빌드하고 검증을 통과할 때만 반환**하는 방식으로 atomicity 를 달성합니다. `beginTransaction` / `preview` / `commit` / `rollback` / `committedSnapshot` 같은 transaction 추상은 존재하지 않습니다 — staged 빌드가 함수 local 이므로 실패 시 입력 `Document` 는 그대로 보존되고 별도의 rollback 액션이 필요 없습니다.

`E.flowRange` 가 paragraph 경계로 정렬되지 않은 char range (paragraph 한 페이지 초과 케이스) 인 경우 Step 1 에서 paragraph split 이 함께 수행되며, split 결과 paragraph 에는 새 ParagraphId 가 발급됩니다 (I-D7 유일성 만족).

**의사코드**:

```
fun promote(
    document: Document, ephemeralPageId: PageId, newOverlay: PageElement?
): PromotionResult  // throws PromotionFailureException
    //  Pre-condition 검증 (위반 시 PromotionFailureException)
    val E = document.pages.firstOrNull { it.id == ephemeralPageId } as? EphemeralPage ?: throw ...
    require(E.overlays.isEmpty())                                   // I-EP1 사전 검증
    val P = document.findParentPermanentPage(ephemeralPageId) ?: throw ...   // orphan 차단
    val eIndexInP = P.ephemeralPageIds.indexOf(E.id)
    require(eIndexInP >= 0)                                          // 내부 정합 방어 검증

    val staged: Document = try
        // Step 1: char range 추출 + paragraph split — 추출 범위를 [E.start, P.flow 끝) 으로
        //   넓혀, 격상 대상 이후 형제(following)가 덮던 꼬리까지 함께 추출한다. split(페이지
        //   나누기)의 "꼬리 + 그 꼬리를 덮던 자식 동반 이관" 모델(§8.3 Step 3)을 promote 에도
        //   승계한 형태다. 넓힌 범위는 endCharInPara = 0 을 강제하므로 원래 E 의 end 경계에서는
        //   split 이 일어나지 않는다 (end-side split 소멸 — 아래 추출 계약 참조).
        val widenedFlowRange = FlowRange(E.flowRange.startParaIndex, E.flowRange.startCharInPara,
            P.flow.paragraphs.size, 0)
        val (extractedParagraphs, paragraphsForP, splitInfo) =
            extractCharRangeWithParagraphSplit(P.flow.paragraphs, widenedFlowRange)
        //   splitInfo: ParagraphSplitInfo(originalParagraphIds, splitMappings)
        //   경계 정렬 케이스에서는 ParagraphSplitInfo.empty()

        // Step 2: following 자식 전량을 promoted 기준 flowRange 로 번역해 동반 이관한다
        //   (translateFollowingChildrenToPromoted). id / pageSettings 사본 / overlays 는 그대로
        //   승계하고 flowRange 만 교체한다 — 부모에는 더 이상 following 자식이 남지 않는다.
        val followingChildren = P.ephemeralPageIds
            .subList(eIndexInP + 1, P.ephemeralPageIds.size)
            .map { childId -> document.pages.first { it.id == childId } as EphemeralPage }
        val promotedChildren =
            translateFollowingChildrenToPromoted(followingChildren, E.flowRange)
        //   newParaIndex  = oldParaIndex - E.startParaIndex
        //   newCharInPara = if oldParaIndex == E.startParaIndex then oldCharInPara - E.startCharInPara
        //                   else oldCharInPara

        // Step 3: 새 PermanentPage 생성 (PageId 승계 — I-FP3)
        val promoted = PermanentPage(
            id = E.id,
            pageSettings = E.pageSettings.copy(),          // deep copy (I-FP4 snapshot)
            overlays = E.overlays + listOfNotNull(newOverlay),  // I-EP1 정합 (빈 list + new, null 이면 순수 구조 격상)
            flow = TextFlow(extractedParagraphs),
            ephemeralPageIds = promotedChildren.map { it.id })   // seed — 최종 권위는 Step 7 (§7.3)

        // Step 4: 부모 P 갱신 — preceding 자식만 잔존 + flowRange 재정렬
        val precedingChildIds = P.ephemeralPageIds.subList(0, eIndexInP)
        val recalibratedPreceding = precedingChildIds.map { childId ->
            val child = document.pages.first { it.id == childId } as EphemeralPage
            child 의 사본(flowRange = recalibrateChildFlowRange(
                child.flowRange, paragraphsForP, splitInfo))
        }
        val updatedP = PermanentPage(
            id = P.id,
            pageSettings = P.pageSettings,                  // 변경 없음 — 인스턴스 보존
            overlays = P.overlays,                          // 변경 없음 — 인스턴스 보존
            flow = TextFlow(paragraphsForP),
            ephemeralPageIds = precedingChildIds)           // following 은 전량 promoted 로 이관됨

        // Step 5: staged Document.pages 재구성 (I-D4 — 부모 직후 자식 연속 배치)
        //   [ … updatedP, recalibratedPreceding…, promoted, promotedChildren…, … ]
        //   원래 E / preceding / following 위치는 skip 하고 위 순서로 일괄 삽입 — promoted 는
        //   격상 전 E 가 있던 시각 슬롯 그대로에 놓인다.
        Document(document.id, stagedPages, document.metadata)
    catch (e: Exception)
        throw PromotionFailureException("Promotion failed at staged build: …", cause = e)
        //   staged 는 함수 local — 입력 document 는 무변경

    // Step 6: staged Document 검증 (실패 시 PromotionFailureException)
    validatePromotionInvariants(staged, promotedPageId = E.id, parentPageId = P.id)

    // Step 7: cascading reflow — promoted 만 대상 (§7.3)
    val reflowed = applyTextFlowChange(staged, changedPermanentPageIds = setOf(E.id))
    return PromotionResult(document = reflowed, splitMappings = splitInfo.splitMappings)
    //   splitMappings — Step 1 의 원본 paragraphId → [좌, 우] 재발급 id. 시작 경계 정렬
    //   케이스(splitInfo = empty())에서는 빈 map. 호출자(Editor, editor Spec §6.2)는 이
    //   map 의 key 에 걸린 cursor / selection paragraphId 를 재매핑할 의무를 진다.
```

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:promote`.

**동반 이관과 슬롯 보존** — 격상 대상 직후 자식들(following)이 cover 하던 영역은 격상 후에도 부모가 아니라 **새 PermanentPage(promoted) 의 흐름**입니다. 추출 범위를 `[E.start, P.flow 끝)` 으로 넓히면 부모에는 격상 대상 이전(preceding)만 남고, 부모 흐름을 cover 하는 자식도 preceding 뿐이라 I-PP3(cover 합집합)이 그대로 성립합니다. following 자식들은 부모에 잔존하는 대신 promoted 로 함께 이동하며, 이 재귀속이 곧 시각 슬롯 보존의 근거입니다 — Step 5 의 배치 골격(`[…, updatedP, preceding…, promoted, promotedChildren…, …]`)이 무변경이므로 promoted 는 격상 전 `E` 가 있던 인덱스 그대로에 놓이고 (원 following 슬롯은 skip 되어 흡수됩니다), 이관된 following 자식들은 그 직후에 연속 배치됩니다. 결과적으로 `Document.pages` 전체의 상대 순서는 격상 전후로 바뀌지 않고, `Document.pages` 인덱스가 유일 권위인 시각 페이지 순서(화면 · PDF · 썸네일 · 페이지 번호 — [Overview §5.2](/Docs/Overview#52-ssot-지정))도 보존됩니다.

번역 산식은 following 자식의 `flowRange` 를 promoted 기준 상대 인덱스로 사상합니다 — `newParaIndex = oldParaIndex - E.startParaIndex`, `newCharInPara` 는 `oldParaIndex == E.startParaIndex` 인 문단에 한해 `oldCharInPara - E.startCharInPara` 로 char 원점을 보정하고 그 외에는 `oldCharInPara` 를 보존합니다. following 자식은 [ADR-0025](/Docs/Decisions/ADR-0025-오버플로자식EphemeralPage식별자의reflow간안정성)의 인접 연속 규약(I-PP4)으로 `oldParaIndex ≥ E.endParaIndex ≥ E.startParaIndex` 가 보장되어 산식의 정의역 안입니다. id · `pageSettings` 사본 · overlays 는 그대로 승계되고 `flowRange` 만 교체됩니다.

**Step 7 재유도가 최종 권위입니다 ([ADR-0030](/Docs/Decisions/ADR-0030-격상산출물의배치와읽기순서보존계약))** — 위 번역값은 **Step 6 검증을 통과시키는 최소 정합 산출**일 뿐, 최종 문서의 following 자식 chain(존재 여부 · 개수 · flowRange)의 권위는 §7.3 이 규정하는 Step 7 재유도입니다. promoted 의 흐름이 자기 fit 영역에 전량 들어가면 이관된 seed 자식은 재유도 과정에서 자연 병합되어 문서에서 소멸합니다 — 콘텐츠는 promoted.flow 가 전량 보유하므로 데이터 유실이 아니라 "오버플로가 실제로 사라졌으면 자식이 불필요하다" 는 모델 정합 귀결입니다. 실 오버플로 시나리오(꼬리가 실제로 fit 을 초과)에서는 재유도 chain 이 비지 않고, id 는 `promoted.ephemeralPageIds`(= seed 순서)를 pool 로 순번 승계해 안정됩니다.

**preceding 자식 flowRange 재정렬은 생략할 수 없습니다** — Step 1 의 split 으로 paragraph 인스턴스가 바뀐 영역에서는 격상 대상 직전 자식의 `endParaIndex` / `endCharInPara` 가 새 부모 paragraphs 기준으로 어긋납니다. `recalibrateChildFlowRange` (`app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:recalibrateChildFlowRange`) 가 end 측만 정규화하며 (자식의 `endCharInPara` 가 새 paragraph 의 텍스트 길이와 같으면 `(endParaIndex + 1, 0)` 으로 승격, 작으면 보존, 크면 보존한 채 Step 6 검증에 위임), start 측은 보존합니다.

**단계별 코드 대응** (모두 `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt` 안 심볼):

| Step | 내용 | 심볼 |
|------|------|------|
| 1 | char range 추출(넓힌 범위) + paragraph split | `extractCharRangeWithParagraphSplit` (셋째 반환 슬롯 = `ParagraphSplitInfo`) |
| 2 | following 자식 전량 promoted 기준 번역·동반 이관 | `translateFollowingChildrenToPromoted` (internal) |
| 3 | 새 PermanentPage 생성 (PageId 승계) | `promote` 본문 |
| 4 | 부모 갱신(preceding 단독) + preceding 자식 재정렬 | `recalibrateChildFlowRange` |
| 5 | staged `Document.pages` 재구성 | `promote` 본문 |
| 6 | staged 검증 | `validatePromotionInvariants` |
| 7 | cascading reflow (재유도 — 최종 권위) | `applyTextFlowChange` |

`extractCharRangeWithParagraphSplit(paragraphs, flowRange)` 는 `Triple(extractedParagraphs, paragraphsForP, splitInfo)` 를 반환합니다.

- **경계 정렬 케이스** (`startCharInPara == 0`, `endCharInPara == 0`): split 생략. `extractedParagraphs = paragraphs.subList(startParaIndex, endParaIndex)`, `paragraphsForP = paragraphs.subList(0, startParaIndex) + paragraphs.subList(endParaIndex, paragraphs.size)`, `splitInfo = ParagraphSplitInfo.empty()`.
- **경계 비정렬 케이스**: 경계가 paragraph 가운데인 쪽을 split 합니다. split 결과 paragraph 에는 새 ParagraphId 가 발급되고 `runs` 도 char offset 기준으로 분할되며 (새 RunId 발급으로 I-D8 유지), 원본 ParagraphId → 분할 결과 ParagraphId 매핑이 `splitInfo.splitMappings` 에 기록됩니다. surrogate pair 한가운데의 분할 위치는 한 칸 후퇴 보정됩니다 (`app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:adjustForSurrogatePair`).

promote 경로에서는 넓힌 범위가 `endCharInPara = 0` 을 강제하므로 **끝 경계 split 이 발생하지 않습니다** — 분할은 언제나 시작 경계 한쪽뿐입니다. 격상이 원래 끝 경계에서 문단을 자르지 않으므로 격상 전후로 끝 문단의 표시량이 달라지지 않습니다 ([ADR-0030](/Docs/Decisions/ADR-0030-격상산출물의배치와읽기순서보존계약)). helper 자체의 양쪽 split 분기는 promote 가 아닌 직접 호출 경로에서만 도달하며, 그 축은 `LayoutEngineImplParagraphSplitTest` 가 봉인합니다.

### 7.3 격상 후 cascading reflow [계약]

Step 7 은 `applyTextFlowChange(staged, setOf(E.id))` 를 호출합니다. PageId 가 승계되므로 (I-FP3) 이 인자는 새 PermanentPage(promoted) 자신을 가리킵니다. `promoted` 는 Step 2 가 동반 이관한 following 자식들을 `ephemeralPageIds` seed 로 이미 보유한 채 reflow 됩니다 — §4 의 Auto-Creation 은 이 seed 를 순번 재사용 pool 로 삼아 자식 chain 을 **처음부터 재유도**합니다: `flowRange` 는 fit 계산으로 새로 산출되고, 재유도 chain 이 seed 개수 이하이면 id 는 [ADR-0025](/Docs/Decisions/ADR-0025-오버플로자식EphemeralPage식별자의reflow간안정성)의 pool 순번 승계로 안정되며, 최종 반영은 기존 자식 chain 을 재유도 결과로 **전량 교체**합니다.

**자연 병합**: `promoted.flow` 가 자기 fit 영역에 전부 들어가면(전량 fit) 재유도 chain 이 비고, 동반 이관된 seed 자식은 문서에서 소멸합니다. 콘텐츠는 `promoted.flow` 가 전량 보유하므로 데이터 유실이 아니라, "오버플로가 실제로 사라졌으면 자식이 불필요하다" 는 모델 정합 귀결입니다 — §7.2 의 staged 번역값은 이 재유도가 확정하는 최종 chain 의 **최소 정합 seed** 일 뿐 최종값이 아닙니다. 이 이분기를 산문이 아니라 리터럴 값으로 봉인하는 가드는 분기별로 소유자가 다릅니다 — **생존 분기**는 `LayoutEngineImplPromoteSlotPreservationTest`(실 오버플로 문서에서 `promoted.ephemeralPageIds` 와 이관 자식의 재유도 `flowRange` 를 리터럴 대조) 와 `EditorEngineAddOverlayPromotionChainTest` 가, **자연 병합 분기**는 `LayoutEngineImplPromoteTest` 와 `PromotionAndQueryIntegrationTest`(`ephemeralPageIds` 가 비고 형제가 소멸하되 콘텐츠는 `promoted.flow` 에 전량 잔존) 가 소유합니다. §7.2 의 staged 번역 산식 자체는 재유도 이분기와 다른 축이며 `LayoutEngineImplPromotedChildTranslationTest` 가 helper 직접 호출로 봉인합니다.

부모 `P` 는 reflow 대상에 포함되지 않습니다 — 격상으로 paragraph 수가 줄어들기만 하므로 자기 fit 영역 초과가 새로 발생하지 않습니다. §5 의 Auto-Disposal 도 발동하지 않습니다 — 부모 자식 chain(`precedingChildIds` 단독)은 Step 4 가 직접 산출하며 reflow 대상이 아니므로, 부모가 자식 0 개로 전이해도(전량 following 이관 시) Auto-Disposal 트리거를 거치지 않고 I-PP3 을 자명 통과합니다. cascading 은 `promoted` 의 자식 chain 안에서만 발생하며 다른 PermanentPage 에 영향 0 입니다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:promote` (Step 7), `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:applyTextFlowChange`.

### 7.4 실패 / 부분 적용 처리 [계약]

격상은 commit-or-throw 입니다. Step 1 ~ 5 의 staged 빌드 또는 Step 6 의 검증에서 예외가 발생하면 `PromotionFailureException` 이 throw 되고, 호출자는 staged Document 를 받지 못합니다. staged 는 함수 local 이므로 입력 `Document` 인스턴스는 무변경 상태로 남습니다 (rollback 액션 불요).

**PromotionFailureException throw 조건**:

| 지점 | 조건 |
|------|------|
| Pre-condition | 대상 PageId 가 Document 안에 없음 / EphemeralPage 가 아님 / `overlays` 가 비어 있지 않음 (I-EP1 사전 위반) / 부모 PermanentPage 검색 실패 (orphan) |
| staged 빌드 | 모델 entity 의 init invariant 위반 (`DomainInvariantViolation`) 또는 내부 정합 위반 — cause 첨부 |
| staged 검증 | 아래 검증 항목 위반 — cause 첨부 |

**검증 항목** (Step 6, `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:validatePromotionInvariants`):

| 검증 | 수행 주체 |
|------|----------|
| 모델 관계 invariant 전체 (I-D2 / I-D3 / I-D4 / I-D6 / I-D7 / I-D8 / I-PP2 / I-PP3 / I-PP4 / I-EP2 등) | `DocumentValidator.validate(staged)` 단일 위임 (`app/src/main/java/com/starpiece/docunote/domain/document/validation/DocumentValidator.kt:validate`) |
| I-FP3 (PageId 승계) | 자체 검증 — staged 안 `promotedPageId` 위치의 페이지가 존재하며 `PermanentPage` 인가 |
| 자식 chain 절단 | 자체 검증 — `parentPageId` 의 `ephemeralPageIds` 가 더 이상 `promotedPageId` 를 포함하지 않는가 |

`PromotionFailureException` 의 사용자 표면화 정책 (표시 / 재시도) 은 Editor 영역입니다.

---

## 8. 페이지 나누기 (Page Split) [목표 설계]

### 8.1 트리거 (Editor 호출) [목표 설계]

Editor 가 `EditorCommand.SplitPageAtCursor` dispatch 를 받아 `LayoutEngine.split(document, permanentPageId, splitParaIndex, splitOriginPageId, cursorCharOffset)` 를 호출합니다. 이 명령에는 노출된 UI 진입점이 없습니다.

**입력 파라미터**:

| 파라미터 | 의미 |
|---------|------|
| `permanentPageId` | 분할 대상 PermanentPage `P` 의 PageId. cursor 가 EphemeralPage 에 있었더라도 Editor 는 부모 PermanentPage 로 resolve 후 호출 |
| `splitParaIndex` | 분할 위치의 paragraph 인덱스 (P.flow.paragraphs 안 0-based). `[0 .. splitParaIndex - 1]` 이 P 에 잔존, `[splitParaIndex .. end]` 가 새 P' 로 이동 |
| `splitOriginPageId` | cursor 가 위치한 페이지의 PageId (P 자체 또는 P 의 자식 EphemeralPage). Step 1 게이트(캐럿 표시 페이지 검증)의 대상이자 overlay 분배 국면(자식-origin / anchor-origin) 판별 축 — **overlay 분배의 분할선 Y 좌표 산출 anchor 는 아니다**: 자식-origin 은 분배 자체가 생략되고, anchor-origin 경계 분할은 P 자기 `paragraphTopOffsets` 를 기준으로 산출된다(§8.4, ADR-0033) |
| `cursorCharOffset` | cursor 의 charOffset. **경계 분할 정규형**: 값 0 은 anchor-origin 경계 분할(문단 시작 또는 끝)을, 그 외(> 0)는 anchor-origin mid 분할을 뜻한다 — Step 1 게이트의 line top 산출과 mid 국면의 분배 분할선 산출에 쓰인다(§8.4). `splitOriginPageId` 가 자식 EphemeralPage 일 때는 이 정규형이 적용되지 않고 실 caret offset 이 그대로 전달된다 |

LayoutEngine 은 분할을 atomic transaction 으로 실행합니다. 분할 후 P 와 새 PermanentPage P' 가 각각 자기 흐름 / 자식 EphemeralPage chain / overlay 를 보유하며, [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) 의 invariant I-FP5 (PermanentPage 사이의 흐름 격리) 가 만족됩니다.

### 8.2 사전 조건 / paragraph 경계 정렬 [목표 설계]

분할은 **paragraph 경계에서만** 실행됩니다. 즉 `splitParaIndex` 위치에서 P.flow.paragraphs 가 두 부분으로 정확히 나뉩니다. 분할 위치가 paragraph 중간 (charOffset 이 paragraph 끝도 아니고 시작도 아닌) 인 경우, Editor 가 `LayoutEngine.split` 호출 전에 paragraph 자체를 두 paragraph 로 split (새 ParagraphId 발급) 하여 분할 인덱스가 paragraph 경계에 정렬되도록 보장합니다 (Editor §8.4.1). LayoutEngine 은 호출 시점에 이미 paragraph 경계에서의 분할을 가정합니다.

이 paragraph 경계 정렬 정책이 보장하는 것은 **분할 위치** 자체가 paragraph 경계라는 사실뿐입니다 — 자식 EphemeralPage 의 `flowRange` 는 char-level 정의를 가지므로(I-EP3, I-EP4), 그 경계가 분할 paragraph 의 char 중간을 가로지르는 국면은 이 정렬로 배제되지 않습니다. 실제로 한 문단이 여러 페이지에 걸쳐 자식 EphemeralPage 가 그 문단 **내부 char range 만** 덮는 국면은 흔합니다. LayoutEngine 은 이 어긋남을 §8.3 Step 3 의 char-level 사전식 4분기로 흡수합니다 — 분할 경계를 char-level 로 걸치는 자식은 이관 문단의 head chars 커버리지를 포기하도록 end 를 경계로 절단 재정규화하고(③), paragraph 경계 자체를 (문단 중간에서 시작해 다른 문단에서 끝나는 형태로) 걸치는 자식만 정렬 위반으로 거부합니다(④).

### 8.3 atomic 알고리즘 [목표 설계]

본 절 (§8.3 ~ §8.7) 의 `transaction.*` 표기는 추상 표기입니다 — `beginTransaction` / `preview` / `commit` / `rollback` / `committedSnapshot` 이라는 API 는 코드에 존재하지 않으며, 실제 atomicity 기제는 §7.2 의 staged Document commit-or-throw 입니다. 아래 의사코드는 단계 구성의 설계 의도만 나타내며 구현 근거로 인용해서는 안 됩니다.

**의사코드**:

```
fun split(
    document: Document,
    permanentPageId: PageId,
    splitParaIndex: Int,
    splitOriginPageId: PageId,
    cursorCharOffset: Int
): Document  // throws SplitFailureException
    //  Pre-condition 검증
    val P = document.getPage(permanentPageId) as? PermanentPage
        ?: throw SplitFailureException("Page $permanentPageId is not PermanentPage")
    require(splitParaIndex in 0..P.flow.paragraphs.size) {
        "splitParaIndex out of range" }
    require(splitParaIndex > 0 && splitParaIndex < P.flow.paragraphs.size) {
        "Trivial split (head or tail of P) — Editor should reject" }

    val transaction = document.beginTransaction()
    try
        // Step 1: 게이트 통과 확인 + splitLineY 산출 (splitOriginPageId 자신의 Page-local 좌표계
        // 안 cursor 의 line top Y). 측정 프레임: 이 값은 정렬 *전*(문단 경계 정렬 이전) 레이아웃
        // 기준이다 — null 이면 SplitFailureException. splitLineY 를 그대로 overlay 분배에 쓰는
        // 것은 mid 국면뿐이다 — 자식-origin(분배 생략)과 anchor-origin 경계(P 자기
        // paragraphTopOffsets 기준 별도 산식)는 Step 4 가 따로 산출한다 (§8.4, §8.5, ADR-0033).
        val splitLineY: Long = computeCursorPageLocalY(
            document, splitOriginPageId, cursorParagraphIndex(document, splitOriginPageId, P, splitParaIndex),
            cursorCharOffset)

        // Step 2: paragraph 분할
        val paragraphsForP   = P.flow.paragraphs.subList(0, splitParaIndex).toList()
        val paragraphsForPP  = P.flow.paragraphs.subList(splitParaIndex, P.flow.paragraphs.size).toList()

        // Step 3: 자식 EphemeralPage 분배 — 분할 경계 (splitParaIndex, 0) 과의 char-level
        // 사전식 비교, ①→②→③→④ 순서가 규범 (§8.2 — Editor 의 사전 정렬은 분할 *위치* 만
        // paragraph 경계로 맞추며, 자식 flowRange 의 char-level 경계까지 정렬시키지 않는다)
        val childrenForP   = mutableListOf<EphemeralPage>()
        val childrenForPP  = mutableListOf<EphemeralPage>()
        for (childId in P.ephemeralPageIds)
            val child = document.getPage(childId) as EphemeralPage
            if child.flowRange.endParaIndex < splitParaIndex ||
               (child.flowRange.endParaIndex == splitParaIndex && child.flowRange.endCharInPara == 0)
                // ① 전체가 P 측 — end <= (splitParaIndex, 0). P 에 잔존 (flowRange 그대로)
                childrenForP.add(child)
            elif child.flowRange.startParaIndex >= splitParaIndex
                // ② 전체가 P' 측 — start >= (splitParaIndex, 0). P' 로 이동 (flowRange paragraph
                // index 평행 이동: index -= splitParaIndex, char offset 유지). 자식 전체가 이관
                // 문단 내부인 국면(startParaIndex == endParaIndex == splitParaIndex)도 여기로 온다.
                val translated = child.copy(flowRange = FlowRange(
                    startParaIndex   = child.flowRange.startParaIndex - splitParaIndex,
                    startCharInPara  = child.flowRange.startCharInPara,
                    endParaIndex     = child.flowRange.endParaIndex   - splitParaIndex,
                    endCharInPara    = child.flowRange.endCharInPara))
                childrenForPP.add(translated)
            elif child.flowRange.endParaIndex == splitParaIndex
                // ③ 경계 절단 재정규화 — 자식이 분할 경계를 char-level 로 걸침(이 지점 도달 시
                // endCharInPara > 0 함의). 이관 문단의 head chars 는 P' 가 직접 표시하므로 그
                // 커버리지를 포기하고, end 를 (splitParaIndex, 0) 으로 절단한 새 인스턴스로
                // P 측에 잔존시킨다 — cascading reflow(Step 8)가 실 레이아웃에 재정합한다.
                childrenForP.add(child.copy(flowRange = child.flowRange.copy(endCharInPara = 0)))
            else
                // ④ paragraph 경계 정렬 위반 (startParaIndex < splitParaIndex < endParaIndex)
                throw SplitFailureException(
                    "Child EphemeralPage $childId straddles split boundary (boundary alignment violated)")

        // Step 4: overlay 분배 — 국면별 분배 분할선 (ADR-0033). 분배 대상(P.overlays)은 언제나
        // P 의 Page-local 좌표계이므로, 분배 분할선도 P 의 Page-local 좌표계이거나(경계/mid),
        // 분배 자체가 없다(자식-origin). 상세 산식·표는 §8.4·§8.5
        val overlaysForP   = mutableListOf<PageElement>()
        val overlaysForPP  = mutableListOf<PageElement>()
        if splitOriginPageId 가 P 의 자식 EphemeralPage
            // 자식-origin — 분배 생략, 전량 P 잔존 (I-EP1 + anchor 가시 밴드 불변)
            overlaysForP.addAll(P.overlays)
        else
            val boundaryLineY: Long =
                if cursorCharOffset == 0
                    // anchor-origin 경계 분할(정규형) — 분할선 = 이관되는 첫 문단 블록의 top
                    P.contentArea.top + P.paragraphTopOffsets[splitParaIndex]
                else
                    // anchor-origin mid — 분할선 = Step 1 의 splitLineY 그대로
                    splitLineY
            for (overlay in P.overlays)
                val centerY = overlay.bounds.top + overlay.bounds.height / 2
                val deltaY = -(boundaryLineY - P.contentArea.top)
                when
                    overlay.bounds.bottom <= boundaryLineY ->
                        overlaysForP.add(overlay)              // 분할선 위 — P 잔존
                    overlay.bounds.top >= boundaryLineY ->
                        overlaysForPP.add(overlay.translatedY(deltaY))  // 분할선 아래 — P' 이동
                    centerY < boundaryLineY ->
                        overlaysForP.add(overlay)              // 교차 + center 위 — P 잔존 (기본 정책)
                    else ->
                        overlaysForPP.add(overlay.translatedY(deltaY))  // 교차 + center 아래 — P' 이동

        // Step 5: 갱신된 P (전반부)
        val updatedP = P.copy(
            flow = TextFlow(paragraphsForP),
            ephemeralPageIds = childrenForP.map { it.id },
            overlays = overlaysForP)
        transaction.replacePage(P.id, updatedP)

        // Step 6: 새 PermanentPage P' (후반부)
        val pPrime = PermanentPage(
            id = PageId.generate(),                  // I-D6 신규 PageId 발급
            pageSettings = P.pageSettings,           // P 의 사본 (snapshot)
            flow = TextFlow(paragraphsForPP),
            ephemeralPageIds = childrenForPP.map { it.id },
            overlays = overlaysForPP)
        transaction.insertPageAfter(updatedP.lastChildOrSelfId(), pPrime)

        // Step 7: 자식 EphemeralPage 인스턴스 갱신
        //   - P 측 자식 중 Step 3 ③ 이 절단 재정규화한 자식은 그 재정규화 인스턴스로 replace
        //     (교체를 빠뜨리면 staged Document 가 절단 전 인스턴스를 그대로 들고 있어 I-EP4 가
        //      발화한다 — validator 는 Document.pages 의 실인스턴스를 색인한다)
        //   - P' 측 자식은 평행 이동된 flowRange 인스턴스로 replace
        for (child in childrenForP)
            transaction.replacePage(child.id, child)
        for (child in childrenForPP)
            transaction.replacePage(child.id, child)
        // Document.pages 안에서 P' 의 자식 EphemeralPage 들은 P' 직후 위치로 재배치 (I-D4)
        for (child in childrenForPP)
            transaction.movePageAfter(child.id, pPrime.lastChildOrSelfId())

        // Pre-commit invariant 검증
        val staged = transaction.preview()
        validateSplitInvariants(staged, updatedP, pPrime, childrenForP, childrenForPP)

        transaction.commit()
    catch (e: Exception)
        transaction.rollback()
        throw SplitFailureException("Atomic split failed", e)

    // Step 8 (post-split): cascading reflow on P_new 와 P' (각각 자기 boundary 검증)
    val committed = transaction.committedSnapshot()
    val afterReflowP = reflowPermanentPage(committed, committed.getPage(updatedP.id) as PermanentPage)
    val afterReflowPP = reflowPermanentPage(afterReflowP, afterReflowP.getPage(pPrime.id) as PermanentPage)
    return afterReflowPP
```

`overlay.translatedY(deltaY)` 는 overlay 의 bounds 를 Y 방향으로 평행 이동한 새 인스턴스를 반환합니다 — overlay 의 자기 좌표 표현 방식 (Stroke 의 점 sequence / Image 의 bounds 등) 에 따라 element 별 translate 구현이 달라집니다. LayoutEngine 은 PageElement.translatedY 인터페이스만 호출.

`P.lastChildOrSelfId()` 는 P 가 자식 EphemeralPage 가 있으면 마지막 자식의 PageId, 없으면 P.id 를 반환 — `Document.pages` 안에서 P' 가 삽입될 anchor 를 결정합니다.

**§7.2 와의 대칭**: Step 3 의 "후반부(P') 로 이동하는 자식을 평행 이동시켜 동반 이관" 하는 모델은 격상(promote) §7.2 Step 2 가 승계한 선례입니다 — 두 알고리즘 모두 "경계 저편으로 넘어가는 콘텐츠는 그 콘텐츠를 cover 하던 자식과 함께 이관한다" 는 동일 원칙을 따릅니다. split 은 문단을 통째로 두 PermanentPage 중 하나로 이관할 뿐 문단을 쪼개지 않으므로(char-level 로 경계를 걸치는 자식은 ③ 의 end 절단 재정규화로 처리 — 재정규화도 paragraph index 원점 자체는 그대로입니다), 이동하는 자식은 순수 평행 이동(`- splitParaIndex`, char offset 보존)만으로 충분합니다. promote 는 char range 중간 절단(Case B)을 다루므로 §7.2 의 번역 산식이 char 원점 보정 항을 추가로 갖는다는 점이 유일한 차이입니다.

### 8.4 분할선 Y 좌표 산출 [목표 설계]

LayoutEngine 은 분할선을 두 단계로 다룹니다(ADR-0033) — (1) Step 1 게이트가 캐럿 표시 페이지를 검증하며 부수적으로 `splitLineY` 를 산출하고, (2) Step 4 가 국면별로 실제 **분배 분할선**을 별도 산출합니다. 두 값은 anchor-origin mid 국면에서만 같습니다.

**Step 1 게이트 — `splitLineY` (측정 프레임: 정렬 전 레이아웃)**:

`splitLineY` 는 cursor 가 표시되는 페이지 (`splitOriginPageId`) 의 Page-local 좌표계 안에서 cursor 의 Y 위치입니다. 본 좌표는 §10.1 의 `resolveCaretPosition` 알고리즘으로 산출 가능하지만, 페이지 나누기 전용 query `queryCursorPageLocalPosition` 으로 wrap 하여 **`split` 의 Step 1 이 내부 호출**합니다 (Editor 는 이 query 를 직접 호출하지 않습니다 — Editor 의 위임 표면은 `split` 하나입니다).

```
fun queryCursorPageLocalPosition(
    document: Document,
    pageId: PageId,
    paragraphId: ParagraphId,
    charOffset: Int
): PointEMU?
    //  resolveCaretPosition 으로 cursor 의 (PageId, RectEMU, baseline) 산출
    val caret = resolveCaretPosition(document, paragraphId, charOffset, CursorAffinity.Downstream)
        ?: return null
    require(caret.pageId == pageId)  // displayPage 일치 검증
    return PointEMU(caret.rect.x, caret.rect.y)
```

이 query 의 표면은 `affinity` 를 파라미터로 노출하지 않습니다 — 페이지 나누기가 쓰는 것은 분할선 Y 한 값이라, 축은 표면에 올리지 않고 위 의사코드의 자기 호출이 `CursorAffinity.Downstream` 으로 고정합니다. 표면이 축을 받지 않는 것과 호출이 축을 생략하는 것은 별개입니다 — §10.1 의 질의에는 기본값이 없어 호출부의 명시 배선을 컴파일이 강제하기 때문입니다.

`splitLineY` 는 `caret.rect.y` — cursor 가 위치한 line 의 top 입니다. 이 값은 **항상 정렬(문단 경계 정렬) 이전 레이아웃 기준**입니다 — 정렬 후 문서 위에서 같은 paragraph 를 재질의하면 rightPart 의 top(= line 높이만큼 큰 값)이 나와 값이 달라집니다. `caret.pageId` 가 요청한 `pageId` 와 다르면(즉 `require` 위반이면) null 이 반환되고, LayoutEngine 은 이를 `SplitFailureException` 으로 강등합니다.

**Step 4 분배 분할선 (국면별)**:

| 국면 | 판별 | 분배 분할선 |
|---|---|---|
| 자식-origin | `splitOriginPageId` 가 P 의 자식 EphemeralPage | 없음 — 분배 자체를 생략, 전량 P 잔존 |
| anchor-origin 경계 분할 | `cursorCharOffset == 0` (경계 분할 정규형) | `P.contentArea.top + P.paragraphTopOffsets[splitParaIndex]` — 이관되는 첫 문단 블록의 top(그 문단 자신의 `spaceBefore` 앞) |
| anchor-origin mid | `cursorCharOffset > 0` | Step 1 의 `splitLineY` 그대로 |

**분할선 anchor 와 캐럿/렌더 원점의 차이**: 경계 분할의 분배 분할선(`paragraphTopOffsets[splitParaIndex]` — 이관 문단 자신의 `spaceBefore` **앞**)과 그 문단의 캐럿/렌더 원점(표시 슬라이스 `entry.topYInContent` — 자기 `spaceBefore` **포함**, §3.4.1)은 그 문단의 `spaceBefore` 만큼 다릅니다. 분배 분할선은 잔존 콘텐츠의 끝과 이관 콘텐츠의 시작을 가르는 **간격 밴드의 시작점**이고, 캐럿/렌더 원점은 **첫 가시 line 의 좌상단**이라 정의가 다르기 때문입니다. `spaceBefore = 0` 인 문단에서만 두 값이 일치합니다.

anchor-origin 경계 분할의 분배 분할선은 `splitLineY`(Step 1) 를 그대로 쓰지 않고 위 산식을 씁니다 — 문단 끝 국면에서 정렬 후 문서 위의 `splitLineY` 를 그대로 쓰면 rightPart 의 top 이 되어 mid 국면과 엔진 수신 시점의 서명(paragraph index, charOffset)이 동형이 되기 때문입니다. **경계 분할 정규형**(`cursorCharOffset == 0`)은 이 동형 문제를 Editor 측 인코딩으로 해소하는 장치입니다 — Editor 는 anchor-origin 문단 끝 분기에서만 `cursorCharOffset` 을 0 으로 재인코딩해 전달합니다(Editor §8.4.1). 자식-origin 문단 끝은 이 재인코딩을 적용하지 않습니다 — 적용하면 Step 1 게이트가 부모/자식에 걸친 문단의 첫 char 를 질의하게 되어 자식 표시 국면이 우아한 실패로 잘못 강등될 수 있습니다.

cursor 자체는 세 국면 모두 P' 의 첫 paragraph 의 charOffset 0 으로 이동되므로 (Editor §8.4.3), cursor 의 line 자체는 P' 안 첫 line 으로 사상되어 시각적 일관성이 유지됩니다.

### 8.5 overlay 분배 정책 [목표 설계]

§8.3 Step 4 의 overlay 분배는 §8.4 가 산출한 **분배 분할선**(국면에 따라 다름)을 기준으로 다음 정책을 따릅니다. `분배 분할선` 아래 각 행은 자식-origin 을 제외한 두 국면(경계/mid) 모두에 동일하게 적용됩니다 — 국면에 따라 달라지는 것은 분할선 값(§8.4)뿐이며 판정 정책 자체는 하나입니다.

| 적용 조건 | 위치 관계 | 분배 |
|----------|----------|------|
| 자식-origin (`splitOriginPageId` 가 P 의 자식 EphemeralPage) | — (분배 판정 자체를 생략) | 전량 P 에 잔존 (좌표 변경 없음) |
| 경계 / mid (§8.4 분배 분할선 기준) | `bounds.bottom <= 분배 분할선` | P 에 잔존 (좌표 변경 없음) |
| 경계 / mid | `bounds.top >= 분배 분할선` | P' 로 이동 (Y 좌표 평행 이동: `bounds.top -= (분배 분할선 - P.contentArea.top)`) |
| 경계 / mid | 분할선과 교차 + `bounds.center.y < 분배 분할선` | P 에 잔존 (기본 정책) |
| 경계 / mid | 분할선과 교차 + `bounds.center.y >= 분배 분할선` | P' 로 이동 (Y 좌표 평행 이동) |

이동량의 `- P.contentArea.top` 보정은 P' 의 이관 콘텐츠가 P' 자신의 `contentArea.top` 에서 다시 시작하기 때문입니다 — 이 보정이 없으면 이관된 overlay 가 `P.contentArea.top` 만큼(프로덕션 기본 여백에서는 40mm 만큼) 원래보다 위로 밀립니다.

분할선 교차 케이스의 정밀 옵션 (예: 큰 도형 / 손글씨 stroke 의 사용자 선택) 은 향후 보강 영역입니다. 본 spec 은 center.y 기반 기본 정책만 정의합니다.

### 8.6 cascading reflow [목표 설계]

§8.3 Step 8 에서 `reflowPermanentPage(P_new)` 와 `reflowPermanentPage(P')` 를 차례로 호출합니다.

- **`reflowPermanentPage(P_new)`**: 분할 후 P 의 paragraph 가 줄어들었으므로 P 의 자식 EphemeralPage 들이 빈 범위로 수렴할 가능성이 있습니다 (§5 의 자동 소멸 트리거).
- **`reflowPermanentPage(P')`**: P' 가 새 PermanentPage 로서 자기 contentArea 와 paragraph 들을 검증하며, 필요 시 새 자식 EphemeralPage 를 생성합니다 (§4 의 자동 생성 트리거).

이 cascading 은 P_new 와 P' 의 자식 chain 안에서만 발생하며, 다른 PermanentPage 에 영향 0 (§6.4 의 PermanentPage 사이의 흐름 격리).

### 8.7 atomicity / 실패 처리 [목표 설계]

페이지 나누기는 atomic transaction 입니다. Step 1 ~ 7 중 어느 단계라도 invariant 위반 또는 예외 발생 시 `transaction.rollback()` 으로 모든 stage 변경이 폐기되고 `SplitFailureException` 이 throw 됩니다.

**검증 항목** (Step 7 후 commit 전):

| 검증 | 실패 조건 |
|------|----------|
| I-D2 (`pages.first()` PermanentPage) | 분할이 P 를 P_new 와 P' 로 나누므로 자명 만족 |
| I-D3 (모든 EphemeralPage 1 개의 부모) | 각 자식이 P_new 또는 P' 중 정확히 한 곳에만 등록 |
| I-D4 (`Document.pages` 순서 = `ephemeralPageIds` 순서) | P_new 의 자식 chain 다음에 P', 그 다음에 P' 의 자식 chain |
| I-D6 (PageId 유일) | P' 의 신규 PageId 가 Document 안 모든 기존 PageId 와 충돌 없음 |
| I-PP4 (자식 flowRange char-level 정렬) | P_new 의 자식들 / P' 의 자식들 각각 char-level 순서대로 정렬 + 겹침·gap 없음 |
| I-EP3, I-EP4 (`flowRange` char range 유효) | translated 자식들의 `(endParaIndex, endCharInPara) <= (paragraphsForPP.size, 0)` 사전적 비교 |
| I-FP5 (PermanentPage 흐름 격리) | P_new.flow 와 P'.flow 가 paragraph 인스턴스를 공유하지 않음 (SSoT) |

위반 시 `validateSplitInvariants` 가 예외를 throw 하여 catch → rollback.

`SplitFailureException` 의 처리 정책은 Editor spec 영역.

---

## 9. 페이지 합치기 (Page Merge) [계약]

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:merge` — 하위 절 §9.1~§9.8 이 트리거·사전 조건·atomic 알고리즘·cascading reflow 를 규정합니다.

### 9.1 트리거 (Editor 호출) [계약]

Editor 가 `EditorCommand.MergeAdjacentPages` dispatch 를 받아 `LayoutEngine.merge(document, anchorPermanentPageId, mergedPermanentPageId)` 를 호출합니다. 이 명령에는 노출된 UI 진입점이 없습니다. `merge` 의 atomic 알고리즘·사전 조건·cascading reflow 계약은 §9.2 ~ §9.7 이 정의합니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:merge`

**입력 파라미터**:

| 파라미터 | 의미 |
|---------|------|
| `anchorPermanentPageId` | 결합 대상 anchor PermanentPage (앞) 의 PageId — pageSettings 와 정체성 보존 |
| `mergedPermanentPageId` | 결합 대상 merged PermanentPage (뒤) 의 PageId — anchor 에 흡수되어 제거 |

LayoutEngine 은 합치기를 atomic transaction 으로 실행합니다. 합치기 후 anchor 의 흐름이 `anchor.flow ++ merged.flow` 로 결합되며, merged 인스턴스는 `Document.pages` 에서 제거됩니다.

### 9.2 사전 조건 [계약]

| 조건 | 검증 |
|------|------|
| anchor, merged 모두 Document 안에 존재 | `Document.pages` 검색 실패 시 `MergeFailureException` |
| anchor, merged 모두 PermanentPage | `is PermanentPage` 검증 |
| anchor 와 merged 가 서로 다른 페이지 | `anchorPermanentPageId != mergedPermanentPageId` |
| anchor 와 merged 가 인접 | `Document.pages` 안에서 anchor 의 자식 EphemeralPage chain 직후에 merged 가 위치 (자식이 없으면 anchor 직후) |

조건 위반 시 `MergeFailureException` 을 throw 합니다. 인접성 판정은 anchor 위치부터 EphemeralPage 를 건너뛴 다음 페이지가 merged 인지 확인하는 O(pages) 검사입니다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:merge` (pre-condition 구간), `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:isAdjacent`.

### 9.3 atomic 알고리즘 [계약]

합치기도 격상과 같은 staged Document commit-or-throw 패턴입니다 (§7.2). transaction 추상은 존재하지 않습니다.

**의사코드**:

```
fun merge(
    document: Document, anchorPermanentPageId: PageId, mergedPermanentPageId: PageId
): Document  // throws MergeFailureException
    //  Pre-condition 검증 (§9.2)
    val anchor = document.pages.firstOrNull { it.id == anchorPermanentPageId } as? PermanentPage ?: throw ...
    val merged = document.pages.firstOrNull { it.id == mergedPermanentPageId } as? PermanentPage ?: throw ...
    require(anchor.id != merged.id)
    require(isAdjacent(document, anchor, merged))

    val staged: Document = try
        // Step 1: overlay 평행 이동 거리 산출 (§9.4)
        val deltaY: Long = computeCumulativeContentHeight(document, anchor)

        // Step 2: paragraph 결합
        val mergedParagraphs = anchor.flow.paragraphs + merged.flow.paragraphs

        // Step 3: 자식 chain 결합 (순서 보존)
        val mergedEphemeralPageIds = anchor.ephemeralPageIds + merged.ephemeralPageIds

        // Step 4: overlay 결합 (merged 의 overlay 를 anchor 좌표계로 평행 이동)
        val combinedOverlays = anchor.overlays + merged.overlays.map { it.translatedY(deltaY) }

        // Step 5: combined anchor 인스턴스 (PageId 보존, anchor.pageSettings 우선 — §9.5)
        val combinedAnchor = PermanentPage(
            id = anchor.id,
            pageSettings = anchor.pageSettings,
            overlays = combinedOverlays,
            flow = TextFlow(mergedParagraphs),
            ephemeralPageIds = mergedEphemeralPageIds)

        // Step 6: staged Document.pages 재구성
        //   - anchor 위치 → combinedAnchor
        //   - merged 인스턴스 제거 (위치 skip)
        //   - anchor 자신의 마지막 자식 EphemeralPage (있으면) 는 flowRange.end 를 확장한다:
        //       merged 가 자식을 보유하면 그 첫 자식의 원본 flowRange.start 를 anchor 좌표계로
        //       평행 이동한 tuple 로, merged 가 무자식이면 결합 flow 끝 (I-PP3 형태) 으로.
        //       평행 이동(아래 (b))만으로는 anchor 가 이미 자식을 보유한 경우 gap 이 남는다 —
        //       anchor 자신의 자식 chain 은 이동 대상이 아니므로 그 마지막 자식의 end 는
        //       여전히 anchor 단독 flow 끝을 가리키고, 그 뒤 (merged 가 직접 표시하던 구간)
        //       를 아무 자식도 cover 하지 못한다. 이 end 확장이 그 gap 을 메워 I-PP3/I-PP4
        //       adjacency 를 만족시킨다.
        //   - merged 의 자식 EphemeralPage 는 자리를 지키되 두 가지를 교체:
        //       (a) pageSettings = anchor.pageSettings 사본 (I-EP2 정합)
        //       (b) flowRange 의 paragraph 인덱스를 anchor.flow.paragraphs.size 만큼 우측 평행 이동
        //           (combinedAnchor.paragraphs = anchor.paragraphs + merged.paragraphs 이므로)
        Document(document.id, stagedPages, document.metadata)
    catch (e: Exception)
        throw MergeFailureException("Merge failed at staged build: …", cause = e)

    // Step 7 ~ 8: staged 검증 (실패 시 MergeFailureException)
    validateMergeInvariants(staged, combinedAnchorId = anchor.id, removedMergedId = merged.id)

    // Step 9: cascading reflow — combinedAnchor 만 대상
    return applyTextFlowChange(staged, changedPermanentPageIds = setOf(anchor.id))
```

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:merge`.

`PageElement.translatedY(deltaY)` 는 element 의 기하를 Y 방향으로 평행 이동한 새 인스턴스를 반환합니다 (`app/src/main/java/com/starpiece/docunote/domain/document/model/PageElement.kt:translatedY`) — element 종류별 좌표 표현 (Stroke 의 점 sequence / Image 의 bounds 등) 차이는 각 구현이 흡수하고, LayoutEngine 은 인터페이스만 호출합니다.

merged 의 자식 EphemeralPage pageSettings 교체는 staged 검증 (I-EP2) 통과를 위한 것이며, 이어지는 cascading reflow 가 자식 chain 자체를 anchor 기준으로 재산출하므로 최종 결과에서도 자식은 anchor 의 pageSettings 사본을 갖습니다.

**anchor 마지막 자식 end 확장이 실제 adjacency 정합 수단입니다** — merged 자식의 `flowRange` 평행 이동만으로는 anchor 가 이미 자식을 보유한 경우 그 마지막 자식의 `flowRange.end` 가 여전히 anchor 단독 flow 끝을 가리켜, merged 가 직접 표시하던 구간(merged 의 fit 선두)을 아무 자식도 cover 하지 못하는 gap 이 남습니다. "평행 이동만으로 anchor 자식의 end 와 merged 자식의 start 가 맞물린다"는 것은 merged 첫 자식의 원본 `flowRange.start` 가 `(0, 0)` 일 때만 참인 서술입니다 — 일반적으로는 참이 아닙니다. Step 6 이 anchor 의 마지막 자식 `flowRange.end` 를 (merged 자식 보유 시) merged 첫 자식의 평행 이동된 start, (merged 무자식 시) 결합 flow 끝으로 확장하는 별도 arm 을 두는 이유가 이 gap 을 메우기 위함입니다. staged flowRange 는 Step 9 cascading reflow 가 전량 재계산하는 검증 통과용 중간값이므로, 이 확장은 I-PP3/I-PP4 최소 정합 산출일 뿐 최종 chain 의 권위가 아닙니다 (§7.2 의 staged 번역값과 동일한 성격 — [ADR-0023](/Docs/Decisions/ADR-0023-오버플로cover불변식합집합모델확정) 이 규정하는 cover 합집합 모델의 이행분).

### 9.4 cumulative content height query [계약]

§9.3 Step 1 의 `deltaY` 는 **페이지 단위 누적**으로 산출합니다 — merged 의 `(0, 0)` 이 anchor 좌표계에서 갖는 Y 위치는 anchor 페이지의 끝 + anchor 의 자식 EphemeralPage 들의 페이지 높이 합입니다.

```
fun computeCumulativeContentHeight(document: Document, anchor: PermanentPage): Long
    if anchor.flow.paragraphs.isEmpty()
        return 0                                   // merged 의 (0,0) == anchor 의 (0,0)

    var deltaY = anchor.pageSettings.pageSize.heightEmu       // anchor 페이지 전체 높이
    for (childId in anchor.ephemeralPageIds)
        val child = document.pages.firstOrNull { it.id == childId } as? EphemeralPage
            ?: throw IllegalStateException(...)     // 호출자 merge 가 MergeFailureException 으로 변환
        deltaY += child.pageSettings.pageSize.heightEmu       // 자식도 페이지 전체 높이
    return deltaY
```

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:computeCumulativeContentHeight`.

산출의 기준은 `contentArea` 가 아니라 **`pageSize.heightEmu` (페이지 전체 높이)** 입니다 — 페이지가 끝나는 지점이 곧 다음 페이지의 `(0, 0)` 이므로, margin 값과 무관하게 페이지 높이 합이 좌표계 이동량입니다. 자식 EphemeralPage 의 `pageSize` 는 부모 사본이므로 (I-EP2) 실질적으로 `anchor.pageSize.heightEmu × (1 + 자식 수)` 와 같습니다.

본 산출은 §12.3 의 boundary metric 캐시에 의존하지 않습니다 — 필요한 값이 `pageSettings.pageSize` 뿐이라 캐시 hit / miss 와 무관합니다.

### 9.5 PageSettings 충돌 정책 [계약]

anchor 와 merged 의 PageSettings 가 다를 경우 **anchor 의 PageSettings 가 우선**되며 merged 의 PageSettings 는 합치기 결과에서 유실됩니다. 이는 사용자 의도가 "anchor 에 merged 의 흐름을 합친다" 이므로, 합쳐진 페이지가 anchor 의 시각 정체성을 유지하는 것이 자연스러운 해석입니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:merge`

PageSettings 차이로 인해 merged 의 paragraph 가 anchor 의 contentArea 안에 다른 방식으로 분배될 수 있습니다 (예: anchor 가 A4, merged 가 A5 였다면 합쳐진 anchor 의 A4 contentArea 에 모든 paragraph 가 다시 분배). merged 의 자식 EphemeralPage 는 staged 단계에서 anchor 의 pageSettings 사본으로 교체되고 (§9.3 Step 6), 이어지는 cascading reflow (§9.3 Step 9) 가 재분배를 완료합니다.

### 9.6 cascading reflow [계약]

§9.3 Step 9 에서 `applyTextFlowChange(staged, setOf(anchor.id))` 를 호출합니다. combined anchor 의 paragraph 가 늘어났으므로:

- combined anchor 자체의 contentArea 안에 fit 되지 않는 char range 는 자식 EphemeralPage 로 분배됩니다 (§4 자동 생성).
- anchor 측 / merged 측 자식 중 빈 char range 로 수렴한 것은 제거됩니다 (§5 자동 소멸).
- 필요 시 새 자식 EphemeralPage 가 추가 생성됩니다.

reflow 대상은 combined anchor 하나뿐이며, cascading 은 그 자식 chain 안에서만 발생합니다 (I-FP5 — 다른 PermanentPage 영향 0).

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:merge` (Step 9), `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:applyTextFlowChange`.

### 9.7 atomicity / 실패 처리 [계약]

합치기는 commit-or-throw 입니다. Step 1 ~ 6 의 staged 빌드 또는 Step 7 ~ 8 의 검증에서 예외가 발생하면 `MergeFailureException` 이 throw 되고 입력 `Document` 는 무변경으로 남습니다.

**검증 항목** (`app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:validateMergeInvariants`):

| 검증 | 수행 주체 | invariantId |
|------|----------|-------------|
| 모델 관계 invariant 전체 (I-D2 / I-D3 / I-D4 / I-PP3 / I-PP4 / I-EP2 등) | `DocumentValidator.validate(staged)` 단일 위임 | 위반 항목 고유 ID |
| combined anchor 존재 (staged 안 `combinedAnchorId` 위치의 페이지가 존재) | 자체 검증 | **I-LE2** |
| combined anchor 타입 (그 페이지가 `PermanentPage`) | 자체 검증 | **I-LE2** |
| merged 인스턴스 제거 (staged 안에 `removedMergedId` 가 남아 있지 않음) | 자체 검증 | **I-LE2** |

위 3건의 자체 검증은 merge staged 트랜잭션의 사후조건이며 cover 불변식(I-PP3)과 무관하다 — Document 관계 invariant 가 아니라 LayoutEngine 자체 invariant (I-LE1 과 같은 네임스페이스) 이므로 공통 ID `I-LE2` 를 쓴다.

`MergeFailureException` 의 사용자 표면화 정책은 Editor 영역입니다.

### 9.8 보조 데이터 타입 [계약]

```kotlin
/** 페이지 나누기 실패 시 throw. staged Document 가 폐기되고 입력 Document 는 무변경. */
class SplitFailureException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/** 페이지 합치기 실패 시 throw. staged Document 가 폐기되고 입력 Document 는 무변경. */
class MergeFailureException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
```

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/layout/exception/LayoutEngineExceptions.kt:SplitFailureException` / `:MergeFailureException` (격상의 `PromotionFailureException` 도 같은 파일).

---

## 10. cursor / selection 위치 보존 [목표 설계]

### 10.1 paragraph 위치 query (Editor → LayoutEngine) [계약]

LayoutEngine 은 (paragraphId, charOffset, affinity) → (PageId, RectEMU) 매핑을 expose 합니다. Editor 는 cursor 위치 변경 시 또는 reflow 직후 이 query 로 caret 의 실 화면 좌표를 갱신합니다.

같은 논리 위치(paragraphId, charOffset)가 시각적으로 둘 이상의 위치에 대응할 수 있다면(wrap 경계·페이지 fit 경계), `affinity` 가 그 여럿 중 하나를 고른다 — VS Code `normalizePosition` 이 동일 문제를 "같은 위치로 투영되는 시각 위치 여럿 중 `affinity` 가 하나를 고른다" 로 다루는 것과 같은 형태다. `affinity` 는 힌트일 뿐이라 이 질의가 소비 시점에 유효성을 판정하며([ADR-0106](/Docs/Decisions/ADR-0106-wrap경계커서affinity축도입과소비시점정규화)), 무효한 `Upstream`(그 격자에서 경계가 아닌 offset)은 `Downstream` 과 같은 결과를 낸다.

**의사코드**:

```
fun resolveCaretPosition(
    document: Document, paragraphId: ParagraphId, charOffset: Int, affinity: CursorAffinity
): CaretPosition?
    //  paragraphId 가 속한 (owner PermanentPage, 절대 paraIndex, displayPage, effectiveAffinity) 판정.
    //  displayPage 는 P 자신(직접 표시) 또는 자식 EphemeralPage(viewport 표시) 중 정확히 1개.
    //  effectiveAffinity 는 affinity 정규화(ADR-0106 · ADR-0107) 산출값 — 페이지·라인 귀속 양쪽이 이 한 값에서
    //  파생된다(아래 findParagraphLocation 서술 참조).
    var (P, paraIndex, displayPage, effectiveAffinity) =
        findParagraphLocation(document, paragraphId, charOffset, affinity) ?: return null
    val paragraph = P.flow.paragraphs[paraIndex]

    //  displayPage 안에서 paragraph 의 line layout 조회 (렌더 격자)
    var lineLayout = getOrComputeLineLayout(paragraph, computeContentArea(displayPage.pageSettings).width)

    //  격자 불일치 방어. effectiveAffinity 가 Upstream 인데 이 렌더 격자에서 charOffset 이
    //  비말단·비공 라인의 끝이 아니면(정규화 격자와 렌더 격자가 I-EP2 전제를 어긴 문서), warn 을
    //  남기고 Downstream 으로 재질의해 페이지까지 현행에 결정론적으로 수렴시킨다. I-EP2 가
    //  성립하는 정상 문서에서는 이 조건이 참이 될 수 없다.
    if effectiveAffinity == Upstream && lineLayout.upstreamLineIndexOrNull(charOffset) == null
        logger.warn("caret grid divergence …")
        (P, paraIndex, displayPage, effectiveAffinity) =
            findParagraphLocation(document, paragraphId, charOffset, Downstream)!!
        lineLayout = getOrComputeLineLayout(paragraph, computeContentArea(displayPage.pageSettings).width)

    //  경계 offset 은 effectiveAffinity 가 앞/다음 라인을 가른다 — 단일 정의 resolveLineIndex
    val lineIndex = lineLayout.resolveLineIndex(charOffset, effectiveAffinity)

    //  표시 슬라이스 entry lookup — Y 배치·line 범위의 단일 생산자 (§13.5 computePageTextSlice)
    val slice = computePageTextSlice(document, displayPage.id)
        ?: error("computePageTextSlice null for displayPage")       // 불변식 위반 — fail-loud
    val entry = slice.entries.firstOrNull { it.paraIndex == paraIndex }
        ?: error("slice entry missing for paraIndex")               // 불변식 위반 — fail-loud
    //  EMPTY entry(경계 스냅이 이 문단을 이 격자에서 완전히 절단) 도달도 같은 등급의 불변식
    //  위반이다 — 빈 범위의 `.first` 는 예외 없이 1(IntRange.EMPTY = 1..0)을 돌려주어 caret 이
    //  조용히 오배치되므로, 아래 clamp 에 진입하기 전에 끊는다. **effectiveAffinity 정규화가
    //  참이면 이 도달은 구조적으로 불가능하다** — fit 술어·자식 chain 술어의 `inclusiveEnd` 가
    //  같은 effectiveAffinity 에서 파생되므로(아래 findParagraphLocation 서술), disambiguate 된
    //  entry 는 언제나 경계 라인을 가시 범위에 포함한다.
    if entry.visibleLines.isEmpty()
        error("slice entry has empty visibleLines")                 // 불변식 위반 — fail-loud

    //  entry.visibleLines.first 보다 앞선 line 은 이 displayPage 의 viewport 밖 — effective line 으로
    //  clamp. 정규화가 참인 정상 경로에서 이 clamp 는 구조적으로 no-op 이며, 전제가 깨진 방어
    //  arm 에서만 실제로 무는 안전망(261 계약)으로 남긴다.
    val effectiveLineIndex = max(lineIndex, entry.visibleLines.first)
    val lineTopOffsetInViewport = computeLineTopOffsetInViewport(
        lineLayout, viewportLineStart = entry.visibleLines.first, targetLineIndex = effectiveLineIndex)
    val targetLine = lineLayout.lines[effectiveLineIndex]

    //  X 입력은 effectiveLineIndex 확정 **이후**에만 그 라인 기준으로 산출한다 — X 와 Y 가 항상
    //  같은 라인에서 나오게 한다. 방어 arm(위 clamp 가 실제로 무는 형상)에서는 이 재산출이 caret
    //  을 effectiveLineIndex 줄머리로 옮기는 거동 변경이며, 그 자리에도 warn 을 남긴다.
    val (_, xOffsetEmu) = locateOffsetInLineLayout(lineLayout, effectiveLineIndex, charOffset)

    //  Page-local EMU rect 산출 — entry.topYInContent 는 이 문단의 spaceBefore 를
    //  이미 가산한 값 (§3.4.1 재적용 규약)
    val contentArea = computeContentArea(displayPage.pageSettings)
    val caretRect = RectEMU(
        left = contentArea.left + xOffsetEmu,
        top = contentArea.top + entry.topYInContent + lineTopOffsetInViewport,
        width = CARET_WIDTH_EMU,
        height = targetLine.lineHeight)

    return CaretPosition(displayPage.id, caretRect, targetLine.baselineOffset)
```

`findParagraphLocation(document, paragraphId, charOffset, affinity)` 은 LayoutEngine 구현 안의 내부 helper 이며 (Document 의 공개 API 가 아닙니다), `(containingPermanentPage, paraIndexInPermanentPage, displayPage, effectiveAffinity)` 4-tuple 을 반환합니다. `affinity` 가 `Upstream` 이면, 이 문단의 소유 `PermanentPage` 자신의 line 격자에서 `charOffset` 이 비말단·비공 라인의 끝인지 `ParagraphLineLayout.upstreamLineIndexOrNull` 로 먼저 검사해 `effectiveAffinity` 를 정한다 — `Downstream` 요청은 이 조회 없이 즉시 `Downstream` 이다(선택 경로 비용 0 — 정규화가 fit 경계까지 정의역으로 삼는 근거는 [ADR-0107](/Docs/Decisions/ADR-0107-affinity정의역의페이지fit경계포함), 소비 시점 정규화는 [ADR-0106](/Docs/Decisions/ADR-0106-wrap경계커서affinity축도입과소비시점정규화)). `effectiveAffinity` 가 `P` 의 fit 경계(`charOffset < lastFitCharInPara`, `effectiveAffinity == Upstream` 이면 `<=`)와 자식 chain 경계(`[startCharInPara, endCharInPara)`, `Upstream` 이면 끝 포함) 양쪽의 판정 기준을 함께 정해, 이 charOffset 이 `P` 의 직접 표시 영역인지 자식 EphemeralPage viewport 인지 disambiguate 한다(I-PP4 가 자식 chain 의 인접 결합을 보장하므로 자식 후보는 최대 1개, 첫 매칭 자식이 이긴다) — 표시 슬라이스 산출(Y 배치·line 범위)은 하지 않습니다, 그 책임은 아래 `computePageTextSlice` 에 있습니다. 이 정규화 격자(소유 `PermanentPage`)가 소비 시점 렌더 격자(표시 `Page`)와 같다는 전제는 I-EP2(`EphemeralPage.kt` 관계 불변식)이며, 그 전제가 깨진 문서의 방어는 위 의사코드의 P26 이 맡습니다. 자식 chain 안의 disambiguate 는 각 자식 `EphemeralPage.flowRange` 의 원본 char 값(스냅 없음)으로 그 문단 안 구간에 대한 소속 비교로 결정하며, 어느 자식 구간에도 속하지 않는 offset(문단 끝점)은 그 문단을 cover 한 마지막 자식으로 귀속합니다 — 이 raw 구간과 §13.5 의 스냅된 `visibleLines` 가 같은 line 을 가리키는 것은 그 `flowRange` 가 소비 엔진과 같은 line 격자에서 만들어졌을 때(§3.4.2 규칙 2 의 조건절)뿐입니다. 격자가 다르면 raw 귀속과 표시 귀속이 갈릴 수 있으며, 그 처분은 소비자별 계약이 규정합니다 — `resolveVerticalNeighbor` 는 산출 offset 을 그 표시 페이지의 귀속 구간(자식이면 위 raw 구간)으로 보정하고(§13.1), caret 은 점 질의라 EMPTY 도달에서 아래 fail-loud 를 유지하며 폴백을 두지 않습니다.

`computePageTextSlice` 가 반환하는 entry 는 caret 이 이미 disambiguate 한 `displayPage` 1곳을 묻는 **점 질의**입니다. 따라서 위 의사코드의 fail-loud 는 3건 — 슬라이스 null · entry 부재 · EMPTY entry 도달 — 이며, 셋 모두 정상 상태에서 발생하지 않는 불변식 위반이므로 silent fallback 대신 fail-loud 로 처리합니다. 세 번째가 앞의 둘과 같은 등급인 이유는, EMPTY entry 자체는 다른 소비자에게 정당 입력이지만(§3.4.1 · §13.5) (질의 엔진의 격자로 산출된 슬라이스에 한해) `findParagraphLocation` 이 이 문단을 이 `displayPage` 로 disambiguate 했다는 것은 그 문단의 표시 line 이 이 페이지에 있다는 뜻이라 EMPTY 도달이 곧 모순이기 때문입니다 — 빈 범위의 `.first` 는 예외 없이 1(`IntRange.EMPTY` = `1..0`)을 돌려주므로, 끊지 않으면 caret 이 조용히 오배치됩니다. **`effectiveAffinity` 정규화가 참인 경로에서는 이 EMPTY 도달이 구조적으로 불가능합니다** — fit·자식 chain 두 술어의 `inclusiveEnd` 가 같은 `effectiveAffinity` 에서 파생되므로, disambiguate 된 entry 는 경계 라인을 항상 가시 범위에 포함합니다. 격자가 갈린 경우(정규화가 거짓으로 되돌아가는 경우)의 EMPTY 도달은 모순이 아니라 발산의 증상이며, 그래도 폴백 대신 fail-loud 를 유지합니다(조용한 오배치가 더 나쁩니다). §10.2 의 selection 경로(`resolveSelectionBounds`)가 entry 부재·EMPTY 를 "해당 displayPage skip" 으로 처리하는 것과 다른 이유는, selection 은 여러 displayPage 를 순회하는 **반복 질의**라 부재가 정상 입력이기 때문입니다.

`locateOffsetInLineLayout` 은 대상 line 안의 segment 들을 순회하면서 segment 의 누적 폭 + segment 안의 부분 폭 (`textMeasurement.measureTextWidth(format, text, segStart, charOffsetInSeg)`) 으로 X 좌표 산출 — line 인덱스는 위에서 이미 확정된 `effectiveLineIndex` 를 그대로 받으며 재산출하지 않습니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:resolveCaretPosition`

### 10.2 reflow 시 cursor 의 (paragraphId, charOffset) 보존 정책 [목표 설계]

cursor 의 식별은 (paragraphId, charOffset) 으로 표현되며, paragraph 가 다른 EphemeralPage 로 이동하거나 부모 PermanentPage 와 자식 EphemeralPage 사이를 이동해도 (paragraphId, charOffset) 자체는 불변입니다 (paragraphId 는 ParagraphId 기반 — Reflow 가 paragraph 인스턴스 식별을 변경하지 않음).

reflow 후 caret 의 화면 좌표가 필요한 경우 Editor 가 `resolveCaretPosition` 을 다시 호출하여 갱신된 (PageId, RectEMU) 를 얻습니다. LayoutEngine 은 cursor 자체를 보유하지 않으며, query API 만 제공합니다.

selection 영역은 (startParagraphId, startCharOffset, endParagraphId, endCharOffset) 으로 표현되며, LayoutEngine 은 `resolveSelectionBounds` 로 한 selection 이 걸치는 모든 PageId × RectEMU 의 list 를 반환합니다 (selection 이 PermanentPage / EphemeralPage 경계를 가로지르는 경우 여러 PageId 에 걸친 다중 RectEMU 반환).

---

## 11. Hit Test [목표 설계]

### 11.1 (PageId, PointEMU) → (paragraph, run, charOffset) [계약]

사용자 펜 / 터치 좌표가 텍스트 영역에 hit 했을 때 LayoutEngine 이 paragraph / run / char offset 매핑을 반환합니다.

**의사코드**:

```
fun hitTestText(
    document: Document, pageId: PageId, pointPageLocal: PointEMU
): TextHitResult?
    val page = document.getPage(pageId) ?: return null
    val contentArea = computeContentArea(page.pageSettings)

    //  표시 슬라이스 질의 — page 가 표시하는 문단·line 범위·배치 Y 산출은
    //  computePageTextSlice (§13.5) 단일 생산자가 전담한다. PermanentPage / EphemeralPage
    //  의 fit 경계 vs flowRange 분기는 이 질의 안에서 이미 해소되며, 저장된 flowRange 가
    //  이 엔진의 line 격자와 어긋나는 경우(§3.4.1)의 경계 스냅도 이 질의 내부에서 처리된다 —
    //  hitTestText 자신은 격자 발산을 알지 못한다. 슬라이스·owner 해석은 적중 게이트보다
    //  **앞**이다 — 게이트의 텍스트 extent 항이 슬라이스에서 산출되기 때문이며, 그 귀결로
    //  게이트가 결국 null 을 내는 여백 탭도 슬라이스·owner 해석 비용을 먼저 지불한다
    //  (탭·long-press 경로 한정 — 렌더 프레임 경로에는 없다).
    val slice = computePageTextSlice(document, pageId) ?: return null
    val owner = document.pages.firstOrNull { it.id == slice.ownerPermanentPageId } as? PermanentPage
        ?: return null
    val ownerParagraphs = owner.flow.paragraphs

    //  적중 게이트 — contentArea ∪ (텍스트 extent ∩ page bounds). contentArea 밖일 때만
    //  extent 를 산출한다(OR 의 단락 평가 — 정상 페이지의 흔한 경로에서 extent 산출을 피한다).
    //  ∪ · ∩ 는 contains 술어 3회로 표현하며 RectEMU 에 집합 연산을 두지 않는다.
    if not contentArea.contains(pointPageLocal)
        val textExtent = computeTextExtentPageLocal(slice, ownerParagraphs, contentArea, contentArea.width)
        val pageBounds = page.pageSettings.pageSize.toRectEMU()   // 렌더의 텍스트 clip 과 같은 산식
        if textExtent == null
            or not textExtent.contains(pointPageLocal)
            or not pageBounds.contains(pointPageLocal)
            return null

    //  entries 순회하며 Y hit 검출 — entry 가 이미 절대 Y(topYInContent) 를 실으므로
    //  누적 부기가 불요하다 (순수 판정). 게이트 통과 뒤의 산술은 게이트 확장과 무관하게
    //  같다 — contentArea 밖에서 들어온 점도 같은 contentArea-local 좌표로 옮긴다.
    val pointInContent = PointEMU(
        x = pointPageLocal.x - contentArea.left,
        y = pointPageLocal.y - contentArea.top)

    for (entry in slice.entries)
        //  EMPTY entry(§3.4.1 — lines 0 문단 / 경계 스냅 절단) 는 그릴 line 이 없어
        //  lineRangeStart·End 가 정의되지 않는다 — 판정에서 명시적으로 건너뛴다.
        if entry.visibleLines.isEmpty()
            continue
        if pointInContent.y < entry.topYInContent + entry.partialHeight
            //  이 entry 안에 hit — entry.visibleLines 를 line 범위 상한으로 그대로 전달
            val paragraph = ownerParagraphs[entry.paraIndex]
            val lineLayout = getOrComputeLineLayout(paragraph, contentArea.width)
            return hitTestInLineLayout(
                lineLayout, pointInContent.x,
                yInParagraph = pointInContent.y - entry.topYInContent,
                paragraph, paragraphIndex = entry.paraIndex,
                lineRangeStart = entry.visibleLines.first,
                lineRangeEnd = entry.visibleLines.last)

    //  라인 아래 clamp — X 는 보존한 채 슬라이스의 **마지막 entry** 로 Y 만 상한한다 (일반
    //  워드프로세서 관례). 적중 게이트 안(위 게이트 통과 후)에서만 도달하므로 텍스트 extent
    //  밖 여백 탭 null 정책은 그대로 유지된다. clamp 에 넘기는 Y 는 hit arm 의 yInParagraph 와
    //  **같은 기준**(entry 상단)이어야 하므로 `entry.partialHeight - 1`(가시 line 범위의 부분
    //  높이 마지막 지점)을 쓴다. clamp 대상도 hit arm 과 대칭으로 EMPTY entry 를 제외한다 —
    //  그릴 line 이 없는 entry 로는 clamp 를 성립시킬 수 없다.
    val lastEntry = slice.entries.lastOrNull { !it.visibleLines.isEmpty() }
        ?: return null                                          //  비-EMPTY entry 가 없어 clamp 대상 없음
    val lastParagraph = ownerParagraphs[lastEntry.paraIndex]
    val lastLineLayout = getOrComputeLineLayout(lastParagraph, contentArea.width)
    return hitTestInLineLayout(
        lastLineLayout, pointInContent.x,
        yInParagraph = max(0, lastEntry.partialHeight - 1),
        lastParagraph, paragraphIndex = lastEntry.paraIndex,
        lineRangeStart = lastEntry.visibleLines.first,
        lineRangeEnd = lastEntry.visibleLines.last)

//  텍스트 extent — 슬라이스가 실제로 그리는 텍스트의 page-local bounding box.
fun computeTextExtentPageLocal(
    slice: PageTextSlice, ownerParagraphs: List<Paragraph>, contentArea: RectEMU, contentWidthEmu: Long
): RectEMU?
    //  비-EMPTY entry 전수 — EMPTY entry(§3.4.1) 는 그릴 line 이 없어 extent 에 기여하지 않는다.
    val visible = slice.entries.filter { !it.visibleLines.isEmpty() }
    if visible.isEmpty()
        return null                       //  게이트는 contentArea 만으로 판정
    return RectEMU(
        left   = contentArea.left,
        top    = contentArea.top  + min(visible.map { it.topYInContent }),
        right  = contentArea.left + max(visible.map {
                     getOrComputeLineLayout(ownerParagraphs[it.paraIndex], contentWidthEmu).maxLineWidth }),
        bottom = contentArea.top  + max(visible.map { it.topYInContent + it.partialHeight }))
```

**적중 게이트와 텍스트 extent**: 게이트는 `contentArea.contains(p) || (textExtent.contains(p) && pageBounds.contains(p))` 입니다. 보이는 것(렌더의 텍스트 clip = page bounds — [renderer Spec](/Docs/Specs/renderer/docunote-renderer-spec) §3.3)과 찍히는 것(이 게이트)의 차집합은 **텍스트가 없는 여백 띠**뿐이며, 그 자리는 계속 null 입니다 — 여백 탭의 거동 정의역은 [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §24.5 가 소유하고 본 명세는 그 정의역이 "텍스트 extent 밖 여백" 임을 규정할 뿐입니다. 게이트의 각 항은 다음과 같습니다.

- **`∩ page bounds`** — `PageSize.toRectEMU()`(page-local `(0, 0, W, H)`) 한 산식이며, 렌더의 텍스트 clip 이 같은 값을 소비합니다. `RectEMU.contains` 는 반열림이라 글리프 advance 박스 `[x₀, x₀ + adv)` 의 마지막 EMU 열(`x = right − 1`)은 안, `x = right` 는 밖입니다 — advance 박스와 정확히 같은 의미론입니다. 이 항은 호출측(presentation)이 x 를 페이지 폭 안으로 clamp 하는지에 의존하지 않습니다 — 도메인 계약은 page-local 좌표 자체로 판정합니다.
- **y 성분** — 슬라이스가 이미 싣는 `topYInContent` · `partialHeight` 에서만 나옵니다. `top = contentArea.top + min(topYInContent)` 인 이유는 `spaceBefore < 0` 인 문단(로드 문서에서만 도달 — `ParagraphFormat` 은 음수를 거부하지 않는다)에서 첫 entry 의 top 이 음수가 되어 텍스트가 상 여백에 그려질 때 그 자리가 찍히게 하려는 것입니다. 정상 문서는 `topYInContent ≥ 0` 이라 `top ≥ contentArea.top` 이고 관측 불변입니다.
- **x 성분 — 문단 전체 `maxLineWidth`** — extent 의 `right` 는 그 페이지에 **가시인** line 의 폭 최댓값이 아니라 비-EMPTY entry 문단들의 **전 line** 폭 최댓값(`ParagraphLineLayout.maxLineWidth`, §3.2.1)입니다. 근거는 정렬 안전입니다 — 문단 정렬 기준 폭이 이 값이라(CENTER / RIGHT 의 line 시작 X 를 이 폭 안에서 계산 — §3.2.2) 글리프 advance 박스가 `[contentArea.left, contentArea.left + maxLineWidth)` 밖으로 나가지 않는 것은 이 값일 때만 보장됩니다. RIGHT 정렬에서는 모든 line 의 우단이 `left + maxLineWidth` 로 같으므로 이 값은 보수적 상계이지 임의 확장이 아닙니다. **편차의 크기와 귀결**: 문단이 페이지를 걸치고 **그 문단의 최대 폭 line 이 다른 페이지에 있을 때만** 게이트가 이 페이지에 보이는 텍스트보다 넓어집니다 — 그만큼 이 페이지의 여백 띠가 x 축에서 잠식됩니다. 모든 line 폭이 `contentWidthEmu` 안에 드는 문서에서는 extent ⊆ contentArea 라 관측 차이가 **0** 이고, 차이가 관측되는 유일한 구성인 강제 1문자에서는 line 마다 1 글자라 편차 상한이 **한 글리프 advance 차**입니다. 대안(가시 line 마다 정렬 기준 우단 `lineStartX + line.width` 의 최댓값)은 "그 페이지" 정의역을 정확히 지키지만 정렬 오프셋 산식을 렌더 층과 도메인 층 두 곳에 복제해야 하므로 두지 않습니다. 이 성분은 extent 의 **경계**에만 관여합니다 — 게이트 통과 뒤 x 를 char offset 으로 바꾸는 in-line 매핑(segment 폭 누적)은 정렬 오프셋을 모르며, 그 성질은 게이트와 무관하게 같습니다.
- **강제 1문자 폭 계약 의존** — x 성분은 `ILineBreaker` 가 강제 1문자 line 의 `width` 를 `contentWidthEmu` 로 접지 않는다는 §3.2.1 의 계약 위에서만 페이지 경계까지 닿습니다. 그 계약이 깨지면 게이트의 x 성분은 `contentWidthEmu` 로 조용히 회귀합니다.
- **게이트 통과 뒤의 산술은 무변경** — `yInContent ≥ contentArea.height` 인 점은 강제된 줄의 entry 스캔(`y < topYInContent + partialHeight`)에 안착하고, `xInContent ≥ contentWidthEmu` 인 점은 segment 누적 폭 안에서 char offset 을 내거나 마지막 segment 끝으로 clamp 됩니다. offset 의미론은 그대로이며, 산출 `TextHitResult.affinity` 가 라인 폭 초과 arm(마지막 segment 끝으로 clamp 되는 경로)에서만 `CursorAffinity.Upstream` 을 싣습니다(그 산출 offset 이 비말단 라인의 `endCharOffset` 과 같아지기 때문 — §13.1 `hitTestText`). 이 arm 은 이 게이트 확장에 딸린 경로가 아닙니다 — `contentArea` 안에서 wrap 된 줄의 끝 여백을 탭해 X 가 그 줄 폭을 넘을 때도 같은 arm 이며, 그것이 줄 끝 탭이 그 줄에 caret 을 남기는 통로입니다.
- **산출 위치** — 텍스트 extent 는 `PageTextSlice` 의 필드가 아니라 `hitTestText` 안의 helper 가 슬라이스 + line layout 에서 산출합니다(extent 의 유일 소비처가 이 게이트다). `computePageTextSlice` 가 entry 마다 이미 Tier 1(§12.1)을 채운 직후 같은 키로 다시 읽으므로 조회는 warm hit 이 구성상 보장됩니다 — O(entries) 해시 조회이며 줄바꿈 재산출은 없습니다. 탭·long-press 경로 한정이며 매 프레임 렌더 경로에는 없습니다.

`hitTestInLineLayout` 은 line 의 baselineOffset 을 기준으로 Y hit line 산출 후 line.segments 를 순회하면서 segment 의 누적 폭 안에 X 가 들어가는 segment 식별, 그 segment 안에서 `textMeasurement.breakText(...)` 로 charOffset 산출. non-null 반환이므로 clamp arm 의 재호출도 non-null 을 낳습니다.

**clamp 의 적용 범위와 여백 정책**: clamp 는 적중 게이트를 통과한 이후에만 도달합니다 — 텍스트 extent 밖 여백 탭과 페이지 밖 탭은 그 검사에서 이미 걸러져 null 을 반환합니다. 즉 clamp 는 **게이트 전역**에 적용되며(contentArea 전역 — 빈 페이지의 유일 line 아래 포함, 텍스트 보유 paragraph 뒤 하단 여백 포함), 텍스트 extent 밖 여백에는 적용되지 않습니다. clamp arm 에 실제로 도달하는 지점은 contentArea 안이면서 모든 비-EMPTY entry 의 하단(`topYInContent + partialHeight`)보다 아래인 지점뿐입니다 — 텍스트 extent 의 `bottom` 이 바로 그 최댓값이므로, contentArea 밖에서 extent 항으로 게이트를 통과한 점은 언제나 entry 스캔 안에서 hit 합니다. `EphemeralPage` 의 clamp 결과도 그 슬라이스의 가시 line 범위 안으로 상한됩니다 — 슬라이스의 char range 로부터 산출한 가시 line 범위(`lineRangeStart..lineRangeEnd`)를 clamp 재호출에 그대로 전달하기 때문입니다(paragraph 슬라이스 경계만으로는 마지막 paragraph 가 중간에서 끊기는 일반 케이스를 상한하지 못합니다). 따라서 clamp 는 "마지막 가시 line 을 같은 X 로 직접 탭한 결과"와 정의상 동일한 결과를 내며 새 offset 의미론을 도입하지 않습니다.

**캡처 부재 (방어 분기)**: 위 의사코드 말미의 `return null` — `slice.entries` 가 비어 있거나 남은 entry 가 전부 EMPTY 라 clamp 대상이 없는 경로 — 은 슬라이스의 가시 line 이 0 일 때 도달합니다. 이 분기에는 contentArea 안의 점만 도달합니다 — 비-EMPTY entry 가 없으면 텍스트 extent 가 부재라 contentArea 밖의 점은 게이트에서 이미 null 로 걸러집니다. **정상 경로에서는 도달하지 않습니다** — §3.4 의 강제 1줄 배치가 퇴화 구성(`contentArea.height` < 첫 line 높이)에서도 부모 fit 에 최소 한 줄을 남기고 자식 슬라이스도 표시할 line 을 갖게 하므로, 게이트 안 탭은 언제나 clamp 대상을 찾습니다. 이 분기는 ⑴ §3.4 의 전진 보장이 깨진 경우(진행 없는 line 을 내는 결함 `ILineBreaker` 구현) ⑵ §3.4.2 의 격자 발산·구버전 퇴화 경계로 슬라이스 entry 가 전부 EMPTY 인 경우에 도달하는 방어 분기입니다. clamp 를 "가장 가까운 line 으로" 확장해 이 경로를 없애는 것은 본 명세의 계약에 포함되지 않습니다.

`computePageTextSlice` 가 반환하는 entry 는 렌더([Renderer Spec](/Docs/Specs/renderer/docunote-renderer-spec) §3.3·§4.2)와 §10.1 의 caret 질의가 공유하는 같은 산출물입니다 — hit-test·렌더·caret 세 소비자 사이에 절단·Y 배치가 어긋날 수 없습니다 ([ADR-0036](/Docs/Decisions/ADR-0036-페이지표시슬라이스단일생산자계약)).

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:hitTestText` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:computeTextExtentPageLocal` · `app/src/main/java/com/starpiece/docunote/domain/layout/model/ParagraphLineLayout.kt:maxLineWidth` · `app/src/main/java/com/starpiece/docunote/domain/document/model/PageSettings.kt:toRectEMU`

### 11.2 (PageId, PointEMU) → PageElement (overlays, 합성 순서 역순) [목표 설계]

사용자 좌표가 자유 배치 element (`overlays`) 에 hit 했는지 검사합니다. 후보는 호출자가 넘기는 후보 술어를 만족하는 element 로 한정됩니다.

**의사코드**:

```
fun hitTestOverlay(
    document: Document, pageId: PageId, pointPageLocal: PointEMU,
    isCandidate: (PageElement) -> Boolean          // 기본값 없음
): PageElement?
    val page = document.getPage(pageId)
    for (element in page.overlays.inCompositionOrder().asReversed())   // 합성 순서의 역순 — 위에서부터
        if !isCandidate(element)
            continue                                // 후보가 아니면 가리지 않고 건너뜀
        val testPoint = 변환을 가진 element(도형 · 이미지)면 pointPageLocal 을 그 변환의 역으로 되돌린 점,
                        아니면(손글씨) pointPageLocal 그대로
        if element.bounds.contains(testPoint)
            return element
    return null
```

합성 순서(`inCompositionOrder` — 겹침 층 값 `zOrder` 오름차순, 같은 층 안은 `overlays` 리스트 순서)의 **역순**으로 훑어 후보 중 가장 위에 그려진 element 를 반환합니다. 렌더([Renderer Spec](/Docs/Specs/renderer/docunote-renderer-spec) §4.3)와 같은 합성 함수를 공유하므로, 같은 층에서 겹친 지점도 시각상 위 element 가 먼저 잡힙니다 — hit 쪽에 별도 정렬 규칙을 두지 않습니다.

**후보 술어**: `isCandidate` 가 거짓인 element 는 가림막이 되지 않습니다 — 합성 순서상 위에 있어도 건너뛰고 그 아래 후보를 계속 찾습니다. 어떤 element 가 후보인지는 LayoutEngine 이 정하지 않고 호출자가 정합니다(첫 선택 경로의 술어와 그 귀결은 [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §28.4). 술어 인자에는 **기본값을 두지 않습니다** — "전부 후보" 가 조용히 들어가면 손글씨 층이 그 아래 모든 도형·이미지의 첫 선택을 가리므로, 호출자가 술어를 빠뜨리면 컴파일 오류가 되게 합니다.

LayoutEngine 의 hit test 는 element 의 bounds 포함 검사만 수행합니다 — 변환(이동 · 회전 · 스케일)을 가진 도형·이미지는 탭 점을 그 변환의 역으로 되돌린 뒤 `bounds` 와 비교하고, 변환이 없는 손글씨는 `bounds` 사각형 그대로 비교합니다. element 자체의 정밀 hit test (예: Stroke 의 path 안 hit) 는 element 별 모듈 책임 (Handwriting / Shape / Image 모듈 등). LayoutEngine 은 1차 후보 element 만 반환합니다.

EphemeralPage 의 overlays 는 항상 emptyList (I-EP1) 이므로 EphemeralPage 의 hit test 는 항상 null 반환.

### 11.3 통합 hit test 우선순위 [목표 설계]

Editor 의 일반적인 호출 패턴 (참고용):

1. `hitTestOverlay()` — overlays 우선 (UI element 가 텍스트 위에 있는 경우)
2. `hitTestText()` — 없으면 텍스트 hit test

이 우선순위 자체는 Editor spec 영역. LayoutEngine 은 두 API 를 독립적으로 제공.

---

## 12. 캐싱 정책 [목표 설계]

### 12.1 문단 블록 오프셋 / lineLayout 캐시 [목표 설계]

**키**: `ParagraphId` × `contentWidthEmu` (paragraph format / runs 변경 시 contentWidthEmu 가 같아도 무효화 필요 → 키에 paragraph 의 immutable hash 포함 권장).

**값**: `ParagraphLineLayout` (line break 결과 + totalHeight + 각 line 의 baseline / segments).

**무효화 트리거**:

| 트리거 | 무효화 대상 |
|--------|------------|
| `paragraph.runs` 변경 (텍스트 입력 / 삭제) | 해당 paragraphId 캐시 |
| `paragraph.format` 변경 (alignment / lineSpacing / indent / fontSize 등) | 해당 paragraphId 캐시 |
| `pageSettings` 변경 (margins / pageSize) → contentWidthEmu 변경 | 해당 PermanentPage 의 모든 paragraph 캐시 |
| 측정 정준 DPI 상수 또는 폰트 자산 변경 = 전 문서 줄바꿈 변경 (`ITextMeasurement` 스택 재구성 사건) | 전체 캐시 |

### 12.2 Run baseline 캐시 [목표 설계]

**책임 위임**: Run baseline / 텍스트 높이 캐시는 LayoutEngine 자체가 보유하지 않습니다. `ITextMeasurement` 구현체 (Presentation Layer 의 `AndroidTextMeasurement`) 가 PaintPool / FontMetrics 단위로 자체 캐시를 관리하며, LayoutEngine 은 매 호출마다 `ITextMeasurement.getBaselineOffset(format)` / `getTextHeight(format)` 을 그대로 위임 호출합니다 (DIP — 측정 비용 최적화는 측정 abstraction 의 책임).

**키 (ITextMeasurement 측 권장)**: `TextFormat` hash.

**값 (ITextMeasurement 측 권장)**: `getBaselineOffset(format)` / `getTextHeight(format)` 결과 (Android Paint.getFontMetrics() 비용 회피).

**무효화 트리거**: `ITextMeasurement` 구현체 자체의 정책 — 측정 정준 DPI 상수 또는 폰트 자산 변경은 전 문서 줄바꿈 변경이자 스택 재구성 사건이며, 측정 풀 캐시의 수명은 측정 스택의 수명과 같다. 측정 풀은 매체 DPI 를 받지 않으므로(§3.4.2 규칙 5) 매체 전환 · 기기 density 변경은 이 캐시의 무효화 사유가 아니다. LayoutEngine 측은 별도 무효화 액션 불필요.

### 12.3 Page boundary metric 캐시 [목표 설계]

**키**: `PageId`. **entry provenance**: 산출 원본 `TextFlow` 참조를 metric 과 함께 보관한다.

**값**: `PageBoundaryMetric(pageId, contentArea, lastFitParaIndex, lastFitCharInPara, paragraphTopOffsets)` — §3.4 `computeFitRange` 의 char-level 결과 2종과 paragraph 누적 Y 오프셋 list 를 함께 보관합니다 (`app/src/main/java/com/starpiece/docunote/domain/layout/model/PageBoundaryMetric.kt:PageBoundaryMetric`).

**정합 보장**: 조회 시 자기 검증(§3.4.2 규칙 3)이 정합을 보장한다 — entry 의 산출 원본 `flow` identity 와 질의 페이지의 `contentArea` 가 모두 일치할 때만 캐시 값을 반환하고, 불일치이거나 부재면 동기 재산출 후 새 원본으로 갱신한다. 이 보장은 명시 무효화(`invalidatePageBoundaryFor` 등)에 의존하지 않으며, 명시 무효화는 선택적 조기 evict 다.

**성능 계약**: 조회는 identity 비교 + `contentArea` 동등 비교만 수행하며(프레임 경로), fresh miss 일 때만 그 페이지 layout 을 1회 동기 재산출한다. 관측(§3.4.2 규칙 4)은 비강제 peek 이므로 재산출을 유발하지 않는다.

### 12.4 무효화 트리거 정리 [목표 설계]

| 변경 | §12.1 | §12.2 | §12.3 |
|------|:-----:|:-----:|:-----:|
| paragraph.runs 변경 | O (해당) | - | O (PermanentPage + 자식) |
| paragraph.format 변경 | O (해당) | - | O (PermanentPage + 자식) |
| run.format 변경 | O (해당 paragraph) | O (해당 RunId) | O (PermanentPage + 자식) |
| pageSettings 변경 | O (해당 PermanentPage 의 모든 paragraph) | - | O (해당 PageId + 자식) |
| flowRange 변경 (EphemeralPage) | - | - | - |
| 격상 (Promotion) | O (이동된 paragraph 의 cache key 변경) | - | O (P + promoted + promoted 의 자식) |
| 측정 정준 DPI 상수 또는 폰트 자산 변경 (ITextMeasurement 스택 재구성 사건) | O (전체) | O (전체) | O (전체) |

**§12.2 열은 위임처의 캐시 거동입니다** — §12.2 대로 Run baseline 캐시는 LayoutEngine 이 보유하지 않고 `ITextMeasurement` 구현이 소유하므로, 이 열의 `O` 는 LayoutEngine 이 수행하는 무효화 액션이 아니라 위임처에서 무효화되어야 하는 범위를 뜻합니다.

**§12.3 열의 `O (PermanentPage + 자식)` 은 조회 시 자기 검증(§3.4.2 규칙 3)이 대조하는 대상을 가리킵니다** — 이 열에 열거된 변경으로 entry 의 산출 원본 `flow` 가 새 인스턴스가 되면, 명시 무효화가 없어도 다음 조회의 자기 검증이 stale 을 판별해 재산출합니다.

**`flowRange 변경 (EphemeralPage)` 행에는 무효화 대상이 없습니다**: EphemeralPage 는 Tier 3 entry 를 갖지 않으므로(store 는 PermanentPage layout 산출 1개) `invalidatePageBoundaryFor(EphemeralPageId)` 호출은 실질 no-op 이며, 표시 경계 정합은 조회 시 경계 스냅(§3.4.2 규칙 1·2)이 성립시킵니다.

**`측정 정준 DPI 상수 또는 폰트 자산 변경` 행은 스택 재구성 사건입니다** — 측정 격자는 매체 DPI 와 무관하므로(§3.4.2 규칙 5) 매체 전환(화면 ↔ PDF ↔ 썸네일)·기기 density 변경은 이 행의 트리거가 아니며, 상수·자산 변경은 전 문서의 줄바꿈을 바꾸는 사건이라 세 tier 전체 evict 로 흡수합니다.

캐시 무효화는 보수적으로 적용합니다. 잘못된 stale 사용은 시각적 결함 / hit test 오작동의 직접 원인이 됩니다.

---

## 13. 인터페이스 (Kotlin 시그니처) [계약]

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:LayoutEngine` — 하위 절 §13.1~§13.5 가 공개 시그니처를 규정합니다.

### 13.1 LayoutEngine interface [계약]

LayoutEngine 의 public API. Editor / Renderer 가 호출하는 진입점.

```kotlin
interface LayoutEngine {

    /**
     * 문서 전체의 layout 을 계산하고 (필요 시) EphemeralPage 자동 생성/소멸을 수행한 결과 Document 반환.
     * 최초 문서 로딩 / 전체 재계산 시 호출.
     */
    fun layoutDocument(document: Document): Document

    /**
     * 변경된 PermanentPage 들을 reflow.
     * Editor 가 paragraph 추가/삭제/수정 후 호출.
     * 한 PermanentPage 의 reflow 는 자기 자식 EphemeralPage chain 만 cascading 처리.
     */
    fun applyTextFlowChange(
        document: Document,
        changedPermanentPageIds: Set<PageId>,
        invalidatedParagraphIds: Set<ParagraphId> = emptySet()
    ): Document

    /**
     * 격상 (Promotion) atomic transaction.
     * EphemeralPage E 의 overlays 에 비텍스트 PageElement 추가 시, 또는 overlay 없이 순수 구조
     * 격상만 필요한 시점(예: 자식 보유 PermanentPage 삭제 시 첫 자식 승계 — editor Spec §8.7)에
     * Editor 가 호출. `newOverlay` 는 선택 인자 — non-null 이면 격상 후 overlays 에 포함,
     * null 이면 overlays 는 빈 채로 순수 구조 격상만 수행.
     * §7.2 의 staged 빌드 + 검증 + cascading reflow 를 commit-or-throw 로 실행 — E.flowRange 가 paragraph 경계로 정렬되지 않은 char range 인 경우
     * Step 1 에서 char range 단위 paragraph split (paragraph A → A1 + A2, 새 ParagraphId 발급) 을 함께 수행.
     * 후속 cascading reflow 까지 수행한 [PromotionResult] 반환 — `document` 는 격상 완료 문서,
     * `splitMappings` 는 Step 1 의 split 으로 재발급된 paragraphId 사상(호출자의 cursor / selection
     * 재매핑 입력, editor Spec §6.2).
     */
    @Throws(PromotionFailureException::class)
    fun promote(
        document: Document,
        ephemeralPageId: PageId,
        newOverlay: PageElement?
    ): PromotionResult

    /**
     * 페이지 나누기 (Split) atomic transaction.
     * 사용자 명시 액션 호출 시 Editor 가 호출.
     * §8.3 의 알고리즘으로 P 를 P_new 와 새 P' 로 나누고, 후속 cascading reflow 까지 수행한 Document 반환.
     * 분할은 paragraph 경계에서만 실행됨 — Editor 가 호출 전에 paragraph 경계 정렬을 보장 (§8.2).
     * 자식 EphemeralPage 의 char-level FlowRange 는 paragraph index 만 평행 이동, char offset 부분 유지.
     */
    @Throws(SplitFailureException::class)
    fun split(
        document: Document,
        permanentPageId: PageId,
        splitParaIndex: Int,
        splitOriginPageId: PageId,
        cursorCharOffset: Int
    ): Document

    /**
     * 페이지 합치기 (Merge) atomic transaction.
     * 사용자 명시 액션 호출 시 Editor 가 호출.
     * §9.3 의 알고리즘으로 인접 두 PermanentPage (anchor + merged) 를 결합하고, 후속 cascading reflow 까지 수행한 Document 반환.
     * 자식 EphemeralPage 의 char-level FlowRange 는 paragraph index 평행 이동, char offset 부분 유지.
     */
    @Throws(MergeFailureException::class)
    fun merge(
        document: Document,
        anchorPermanentPageId: PageId,
        mergedPermanentPageId: PageId
    ): Document

    /**
     * cursor 의 Page-local 좌표 query (페이지 나누기 분할선 산출).
     * §8.4 의 분할선 Y 좌표 산출 wrap. Editor 가 자기 Cursor 타입을 (pageId, paragraphId, charOffset) 으로 풀어 호출.
     */
    fun queryCursorPageLocalPosition(
        document: Document,
        pageId: PageId,
        paragraphId: ParagraphId,
        charOffset: Int
    ): PointEMU?

    /**
     * cursor / caret 의 화면 좌표 query.
     * Editor 가 cursor 위치 변경 / reflow 직후 호출.
     *
     * @param affinity charOffset 의 시각 축 — wrap·페이지 fit 경계에서 앞/다음 라인 중 어느
     *        쪽을 겨냥하는지. 기본값 없음 — 호출부의 명시 배선을 컴파일이 강제한다.
     */
    fun resolveCaretPosition(
        document: Document,
        paragraphId: ParagraphId,
        charOffset: Int,
        affinity: CursorAffinity
    ): CaretPosition?

    /**
     * selection 영역의 화면 좌표 list query.
     * selection 이 여러 PageId 에 걸치는 경우 PageId 별로 RectEMU 분할 반환.
     */
    fun resolveSelectionBounds(
        document: Document,
        startParagraphId: ParagraphId, startCharOffset: Int,
        endParagraphId: ParagraphId,   endCharOffset: Int
    ): List<SelectionFragment>

    /**
     * 텍스트 hit test. Page-local 좌표 → (paragraphId, lineIndex, charOffset).
     * Page 를 찾은 정상 경로에서 적중 게이트(contentArea ∪ (텍스트 extent ∩ page bounds))
     * 안이면 마지막 표시 line 아래로 Y 를 clamp 해 non-null 을 반환한다 (§11.1 라인 아래
     * clamp). null 은 적중 게이트 밖(텍스트 extent 밖 여백 · 페이지 밖) · Page 미발견 ·
     * EphemeralPage orphan · 가시 line 0(방어 분기 — 무진행 line 을 내는 결함 ILineBreaker
     * 또는 격자 발산으로 슬라이스 entry 전부 EMPTY, §11.1)에 한정된다.
     */
    fun hitTestText(
        document: Document,
        pageId: PageId,
        pointPageLocal: PointEMU
    ): TextHitResult?

    /**
     * 페이지 표시 슬라이스 query — 렌더 / hit-test / caret·selection 이 공유하는 "이 Page 가
     * 어느 텍스트의 어느 line 을 어느 Y 에 표시하는가" 의 단일 생산자 (§13.5). PermanentPage 는
     * fit 경계까지, EphemeralPage 는 자기 flowRange 구간을 소비 엔진의 line 격자로 스냅한
     * 구간까지 절단한다 — flowRange 자체는 표시 경계의 정본이 아니라 파생 힌트다 (§3.4.1).
     */
    fun computePageTextSlice(
        document: Document,
        pageId: PageId
    ): PageTextSlice?

    /**
     * overlay (자유 배치 element) hit test. Page-local 좌표 → 합성 순서의 역순에서 [isCandidate] 를
     * 만족하는 첫 element (§11.2). 후보가 아닌 element 는 위에 있어도 가림막이 되지 않는다.
     * [isCandidate] 에는 기본값이 없다 — 호출자가 다룰 수 있는 element 종류를 명시한다.
     */
    fun hitTestOverlay(
        document: Document,
        pageId: PageId,
        pointPageLocal: PointEMU,
        isCandidate: (PageElement) -> Boolean
    ): PageElement?

    /**
     * run 열의 advance 폭 합 (EMU). 측정 격자는 본 엔진의 ITextMeasurement 권위(측정 정준 DPI ·
     * 선형 advance)이며, 줄바꿈·wrap 을 고려하지 않는 단순 합이다 — 여러 줄에 걸쳤을 텍스트의 실제
     * 표시 폭보다 클 수 있으므로 호출측이 본문 폭 상한으로 clamp 하는 것을 전제한다. 빈 list 는 0.
     */
    fun measureRunsWidth(runs: List<Run>): Long

    /**
     * Page 의 contentArea 산출 (margins 적용 후 텍스트 영역).
     */
    fun computeContentArea(pageSettings: PageSettings): RectEMU

    /**
     * Paragraph 의 line layout 조회 (캐시된 값 우선, 없으면 새로 계산).
     * Renderer 가 paragraph 그릴 때 호출.
     */
    fun getLineLayout(
        document: Document,
        paragraphId: ParagraphId,
        contentWidthEmu: Long
    ): ParagraphLineLayout?

    /**
     * (paragraphId, charOffset) 이 놓인 시각 라인 (wrap 라인) 의 사실 — 시작 offset · 그 라인 위
     * 마지막 caret offset · contentArea-local caret X (xInContent 좌표계 성립 전제는
     * VisualLineBounds 참조). 표시 페이지 정체는 싣지 않는다 (§10.1 이 권위). 경계 offset (비말단
     * 라인의 endCharOffset) 의 귀속은 affinity 가 정한다 — Downstream 이면
     * `ParagraphLineLayout.findLineIndexForOffset` 과 같이 다음 라인, Upstream 이고 그 경계가
     * 유효하면 그 앞 라인(`ParagraphLineLayout.upstreamLineIndexOrNull`).
     *
     * @param document 입력 Document (paragraphId 검색용)
     * @param paragraphId 조회 대상 paragraph 식별자
     * @param charOffset paragraph 안 0-based char offset
     * @param affinity charOffset 의 시각 축 — wrap 경계에서 앞 줄(Upstream) / 다음 줄(Downstream)
     *        중 어느 줄을 겨냥하는지. 기본값 없음 — 호출부의 명시 배선을 컴파일이 강제한다.
     * @return VisualLineBounds, 또는 null — 문단이 Document 안에 없거나, charOffset 이 속한 라인
     *         격자가 비어 lineIndex 가 lines 밖인 경우 (방어 경로 — 현행 ILineBreaker 는 빈 문단에도
     *         1행을 내므로 production 도달 불가)
     */
    fun locateVisualLine(
        document: Document,
        paragraphId: ParagraphId,
        charOffset: Int,
        affinity: CursorAffinity
    ): VisualLineBounds?

    /**
     * (paragraphId, charOffset) 이 놓인 시각 라인의 위/아래 인접 시각 라인을 찾아 goalXInContent 를
     * 그 라인의 charOffset 으로 역매핑한다. 후보는 표시 슬라이스 (computePageTextSlice) 의
     * non-EMPTY entry 의 visibleLines 이며, 현재 표시 페이지 안에서 찾지 못하면 Document.pages
     * 순서로 표시 페이지를 ±1 전진한다 — 부모↔자식 EphemeralPage 경계와 PermanentPage (흐름)
     * 경계를 모두 넘는다. 문서 끝까지 후보가 없을 때만 null (그 방향으로 시각 라인 없음).
     * goalXInContent 는 contentArea-local EMU 이며 페이지가 바뀌어도 그대로 적용된다. 산출
     * charOffset 은 [lineStartCharOffset, lineEndCaretOffset] 안이다 — goalXInContent 가 대상
     * 라인 width 이상이면 lineEndCaretOffset(말단·비말단을 가리지 않는 그 라인의 endCharOffset
     * 그대로 — I-EE8), 아니면 hitTestText 와 같은 X→offset 산식 (floor). 착지 커서의 affinity 는
     * 그 (line, offset) 쌍을 `ParagraphLineLayout.affinityForLine` 으로 재압축한 값이다. 산출
     * offset 이 후보 라인의 표시 페이지로 귀속되지 않으면(resolveCaretPosition 의 문단 위치 해상이
     * 다른 표시 페이지를 고르는 교차 세대 이음매 형상) 같은 라인 안에서 그 페이지의 raw 귀속
     * 구간과의 교집합 중 가장 가까운 offset 으로 보정하고 그 (line, 보정된 offset) 쌍으로 affinity
     * 를 다시 압축한다 — 착지 라인은 바뀌지 않고 X 만 이동하며, goal X 는 입력값 그대로 보존된다.
     * 입력 문단이 Document 안에 없거나, 입력 커서가
     * 놓인 표시 페이지의 슬라이스에서 그 문단 entry 가 없거나 EMPTY 이면 resolveCaretPosition 과
     * 같은 불변식 위반이므로 fail-loud (IllegalStateException) — 질의 안에서 얻은 표시 페이지
     * 식별자가 document.pages 에서 사라진 내부 모순도 같은 등급이다. 이 질의의 null 은 "문서 끝"
     * 한 가지 뜻만 가진다.
     *
     * 산출 커서는 **같은 LayoutEngine 인스턴스**(같은 line 격자)의 resolveCaretPosition 이 고르는
     * 표시 페이지와 정합한다 — 후보 라인이 발견된 표시 페이지와 산출 offset 의 귀속 페이지(§10.1
     * findParagraphLocation)가 같음을 질의 안에서 재확인하고, 어긋나면 같은 라인 안에서 그 표시
     * 페이지의 귀속 구간(자식 EphemeralPage 는 flowRange 의 원본 char 구간 §10.1, 부모
     * PermanentPage 는 fit 경계 구간 §3.4.2)과의 교집합 중 가장 가까운 offset 으로 보정한다.
     * 보장은 후보 라인의 char 구간과 그 귀속 구간이 겹치는 형상(경계 스냅이 EMPTY entry 를 만드는
     * 교차 세대 축)에서 성립하며, 한 line 이 두 페이지에 중복/결락되는 격자 발산은 범위 밖이다 —
     * 그 축에서는 역매핑값을 그대로 돌려주고 예외는 없다. 다른 인스턴스가 같은 커서를 해상할 때
     * 고르는 표시 페이지는 이 보장의 범위 밖이다. 재확인은 표시 슬라이스를 다시 조립하지 않고
     * 상수 횟수의 귀속 질의로 끝난다 (호출 횟수의 수치 상한은 이 [계약] 절이 아니라 구현
     * KDoc (reconcileCharOffsetWithDisplayPage) 과 ADR-0064 Decision Outcome 이 소유한다).
     *
     * @param affinity charOffset 의 시각 축 — 기점 라인 해상에 쓰인다. 기본값 없음 —
     *        호출부의 명시 배선을 컴파일이 강제한다.
     */
    fun resolveVerticalNeighbor(
        document: Document,
        paragraphId: ParagraphId,
        charOffset: Int,
        affinity: CursorAffinity,
        direction: VerticalDirection,
        goalXInContent: Long
    ): VisualLineNeighbor?

    /** 캐시 전체 무효화. ITextMeasurement 구현 변경 / 폰트 변경 시 호출. */
    fun invalidateAllCaches()
}
```

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:LayoutEngine` · `app/src/main/java/com/starpiece/docunote/domain/layout/model/PageTextSlice.kt:PageTextSlice` · `app/src/main/java/com/starpiece/docunote/domain/layout/model/VisualLineBounds.kt:VisualLineBounds` · `app/src/main/java/com/starpiece/docunote/domain/layout/model/VisualLineBounds.kt:VerticalDirection` · `app/src/main/java/com/starpiece/docunote/domain/layout/model/VisualLineNeighbor.kt:VisualLineNeighbor`.

**default body 정책**: 격상 / 페이지 나누기 / 페이지 합치기 / cursor·selection query / hit test / 페이지 표시 슬라이스 query / run 폭 측정 query 의 10 메서드는 인터페이스에 default body 를 갖습니다. 부분 구현체 (테스트 stub 등) 가 override 를 누락해도 `kotlin.NotImplementedError` 가 발생하지 않도록 하는 장치이며, fallback 은 반환 타입별로 다릅니다 — nullable query 는 `null`, list query 는 `emptyList()`, Long 측정 query(`measureRunsWidth`)는 `0`, 문서 mutation (`promote`(`PromotionResult`) / `split` / `merge`(`Document`)) 은 `error(...)` throw (silent no-op 오인 차단). 측정 query 의 `0` 은 빈 텍스트의 실제 측정값과 구별되지 않으므로, 호출측은 그 값만으로 "측정되지 않음" 과 "빈 텍스트" 를 가르지 않습니다. production 경로는 전부 `LayoutEngineImpl` 의 override 본문으로 진입합니다. `locateVisualLine`/`resolveVerticalNeighbor` 두 질의는 완전 본문 — default body 를 두지 않으므로 부분 구현체는 명시 override 의무를 진다 (상하 이동의 null 이 부분 구현 위에서 무음 NoOp 으로 퇴화하는 것을 막는다).

**보조 데이터 타입**:

```kotlin
/** 격상 실패 시 throw. atomic transaction 의 모든 stage 변경이 폐기됨. */
class PromotionFailureException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

//  진단 보조 `invariantIdOrNull` 은 본 모듈이 소유하지 않습니다 — 이 확장이 아는 지식은
//  DomainInvariantViolation(domain/document 소관)이고 소비자도 layout 계열에 한정되지 않으므로,
//  `Throwable.invariantIdOrNull`(domain/document/exception, cause 사슬 전체 순회)이 추출 SSoT 입니다.

/** 페이지 나누기 실패 시 throw. atomic transaction 의 모든 stage 변경이 폐기됨. */
class SplitFailureException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/** 페이지 합치기 실패 시 throw. atomic transaction 의 모든 stage 변경이 폐기됨. */
class MergeFailureException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/** caret 의 한 위치 — PageId × Page-local RectEMU + baseline 오프셋. */
data class CaretPosition(
    val pageId: PageId,
    val rect: RectEMU,           // Page-local EMU
    val baselineOffsetEmu: Long  // line top 기준 baseline 오프셋
)

/** selection 의 PageId 별 partial bounds. selection 이 여러 PageId 에 걸치는 경우 list. */
data class SelectionFragment(
    val pageId: PageId,
    val rects: List<RectEMU>     // 한 PageId 안에서 여러 line 에 걸치는 경우 line 별 RectEMU
)

/** 텍스트 hit test 결과. */
data class TextHitResult(
    val paragraphId: ParagraphId,
    val paragraphIndex: Int,     // PermanentPage.flow.paragraphs 안 절대 인덱스
    val lineIndex: Int,
    val segmentIndex: Int,
    val charOffset: Int,         // paragraph 안 charOffset (run 경계 무관)
    val affinity: CursorAffinity = CursorAffinity.Downstream  // wrap 경계 여백을 hit 했을 때만 Upstream
)

/** 수직 방향(위/아래) 시각 라인 탐색 방향 — layout-local 열거형 (domain/editor 의 MoveDirection 을 domain/layout 이 import 하지 않기 위함, 의존 방향 editor → layout 단방향 유지). */
enum class VerticalDirection { Up, Down }

/**
 * (paragraphId, charOffset) 이 놓인 시각 라인 (wrap 라인) 의 사실 — locateVisualLine 의 반환 타입.
 * 표시 페이지 식별자를 싣지 않는다 — 페이지 정체의 권위는 resolveCaretPosition 하나다.
 * xInContent 는 contentArea-local EMU 다 — 현행 렌더가 모든 문단·라인을 contentArea 왼쪽 끝에서
 * 시작하기 때문에 line 시작 기준 X 가 곧 contentArea-local X 다 (정렬(JUSTIFY 등)·첫 줄 들여쓰기가
 * X 오프셋으로 렌더되는 기능이 도입되면 이 전제와 resolveVerticalNeighbor 의 goal X 역매핑을 함께
 * 재검토해야 한다).
 */
data class VisualLineBounds(
    val paragraphId: ParagraphId,
    val lineIndex: Int,               // ParagraphLineLayout.lines 안 0-based 인덱스 (findLineIndexForOffset 결과)
    val lineStartCharOffset: Int,     // 이 라인의 시작 offset (lineStartCharOffset 결과)
    val lineEndCaretOffset: Int,      // 이 라인 위에 그려지는 마지막 caret offset (lineEndCaretOffset 결과, I-EE8)
    val xInContent: Long,             // 입력 charOffset 의 caret X — contentArea-local EMU
    val lineEndAffinity: CursorAffinity  // lineEndCaretOffset 의 시각 축 — affinityForLine(lineIndex, lineEndCaretOffset) 의 압축값: 비말단이며 0자 줄이 아니면 Upstream, 말단이거나 0자 줄이면 Downstream. End 명령의 (offset, affinity) 조립 통로. 기본값 없음
)

/**
 * 수직 이동(Up/Down)이 착지하는 시각 라인 — resolveVerticalNeighbor 의 반환 타입. 착지 X 를
 * 싣지 않는다 — goal X 는 입력값이 그대로 보존되는 것이지 착지 X 로 갱신되지 않는다. 표시 페이지
 * 식별자도 싣지 않는다 — 페이지 정체는 소비 시점에 resolveCaretPosition 이 산출한다. charOffset
 * 은 그 권위가 고르는 표시 페이지와 정합하도록 산출 시점에 보정된다.
 */
data class VisualLineNeighbor(
    val paragraphId: ParagraphId,     // 착지한 시각 라인이 속한 paragraph 식별자
    val lineIndex: Int,               // 착지한 문단 격자 안 0-based 라인 인덱스
    val charOffset: Int,              // 착지 offset — [lineStartCharOffset, lineEndCaretOffset] 안으로 clamp 됨 (I-EE8)
    val affinity: CursorAffinity      // charOffset 의 시각 축 — reconcile 후 재압축된 값. 기본값 없음
)

/** 한 Page 가 표시하는 텍스트의 문단별 line 슬라이스 — "페이지 표시 슬라이스" 의 유일 표현. */
data class PageTextSlice(
    val pageId: PageId,                     // 슬라이스의 대상 Page (Permanent / Ephemeral)
    val ownerPermanentPageId: PageId,       // 문단 원본을 소유한 PermanentPage (Permanent 면 자기 자신)
    val entries: List<ParagraphSliceEntry>  // Page 에 표시되는 문단 순서대로. 빈 list 허용 (표시 문단 0)
)

/** [PageTextSlice] 안 문단 하나의 표시 슬라이스 — line 범위 + 배치 Y + 부분 높이. */
data class ParagraphSliceEntry(
    val paraIndex: Int,          // owner PermanentPage.flow.paragraphs 안 0-based 절대 index
    val paragraphId: ParagraphId,
    // ParagraphLineLayout.lines 안 표시 line 범위 (inclusive). 빈 범위의 표현은 IntRange.EMPTY
    // 하나로 고정 — 원인은 lines.isEmpty() 문단 / 경계 스냅 절단 2종이며, 두 경우 모두
    // partialHeight = 0 이고 spaceBefore · spaceAfter 를 소비하지 않는다 (§3.4.1 / §13.5)
    val visibleLines: IntRange,
    val topYInContent: Long,     // visibleLines.first line 의 top Y (EMU, contentArea.top 기준, spaceBefore 가산 후)
    val partialHeight: Long      // visibleLines 구간 line height 합 (EMU) — spaceBefore/After 불포함
)
```

### 13.2 LayoutEngineImpl (Domain Layer 위치) [계약]

LayoutEngine 의 표준 구현체. Domain Layer 에 위치하며, `android.graphics.*` 등 플랫폼 타입에 의존하지 않습니다.

```kotlin
class LayoutEngineImpl(
    private val textMeasurement: ITextMeasurement,
    private val lineBreaker: ILineBreaker,
    private val cacheConfig: LayoutCacheConfig = LayoutCacheConfig.default(),
    private val logger: Logger = NoOpLogger
) : LayoutEngine {
    // 알고리즘 §3 ~ §12 의 구현
    // 모든 Document mutation 결과는 새 Document 인스턴스로 반환 (immutable 패턴)
    // 캐시는 (paragraphId, contentWidthEmu) / RunId / PageId 키로 LRU 관리
}

/** LRU 캐시 크기 / 무효화 정책 설정. */
data class LayoutCacheConfig(
    val maxLineLayoutEntries: Int,
    /** 정보적 (informational) 필드. LayoutEngine 자체는 baseline 캐시를 보유하지 않음 (§12.2 — `ITextMeasurement` 구현체의 책임). 운영 모니터링 용도로만 노출. */
    val maxBaselineEntries: Int,
    val maxBoundaryMetricEntries: Int
) {
    companion object {
        fun default(): LayoutCacheConfig = LayoutCacheConfig(
            maxLineLayoutEntries     = 2_000,
            maxBaselineEntries       = 200,   // 정보적 — 실 캐시는 ITextMeasurement 측 정책
            maxBoundaryMetricEntries = 500)
    }
}
```

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:LayoutEngineImpl`, `app/src/main/java/com/starpiece/docunote/domain/layout/cache/LayoutCacheConfig.kt:LayoutCacheConfig`. Tier 1 / Tier 3 캐시 구현은 `app/src/main/java/com/starpiece/docunote/domain/layout/cache/LineLayoutCache.kt:LineLayoutCache` / `app/src/main/java/com/starpiece/docunote/domain/layout/cache/PageBoundaryCache.kt:PageBoundaryCache` 입니다.

### 13.3 ITextMeasurement interface (Presentation Layer 구현) [계약]

§2.1 의 시그니처와 동일합니다. 인터페이스는 Domain Layer 에, 구현체는 Presentation Layer 에 있습니다. 구현체 `AndroidTextMeasurement` 는 측정 전용 Paint 풀 하나만 받으며(DPI 인자 없음 — DPI 는 그 풀이 보유한 측정 정준 DPI 를 읽는다), 풀의 역할이 측정용이 아니면 생성이 거부됩니다. 폭은 세그먼트 `[start, end)` 를 셰이핑 컨텍스트로 하는 선형 advance(정수 px 올림 없음)를 EMU 로 변환한 값이고, 매체 DPI(화면 density · PDF · 썸네일)는 구현체에 들어오지 않습니다(§3.4.2 규칙 5). 근거는 [ADR-0123](/Docs/Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리) · [ADR-0124](/Docs/Decisions/ADR-0124-텍스트측정래스터Paint의선형advance채택).

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/layout/ITextMeasurement.kt:ITextMeasurement`, `app/src/main/java/com/starpiece/docunote/presentation/layout/AndroidTextMeasurement.kt:AndroidTextMeasurement`, `app/src/main/java/com/starpiece/docunote/presentation/layout/CanonicalLayoutDpi.kt:CanonicalLayoutDpi`.

```kotlin
interface ITextMeasurement {
    fun measureTextWidth(format: TextFormat, text: String): Long
    fun measureTextWidth(format: TextFormat, text: String, start: Int, end: Int): Long
    fun getTextHeight(format: TextFormat): Long
    fun getBaselineOffset(format: TextFormat): Long
    fun breakText(format: TextFormat, text: String, start: Int, end: Int, maxWidthEmu: Long): Int
}
```

### 13.4 ILineBreaker interface [계약]

paragraph 단위 line break 책임. `LayoutEngineImpl` 이 Tier 1 캐시 miss 시 위임 호출합니다 (§12.1).

```kotlin
interface ILineBreaker {
    /**
     * paragraph 의 line break 계산.
     * @return ParagraphLineLayout (각 line 의 segments / lineHeight / baselineOffset / width / endCharOffset)
     */
    fun calculateLineLayout(
        paragraph: Paragraph,
        contentWidthEmu: Long
    ): ParagraphLineLayout
}
```

인터페이스는 Domain Layer 에 있으나 **유일한 production 구현체는 Presentation Layer 의 `AndroidLineBreaker`** 입니다 (알고리즘 §3.2.1). Domain Layer 안의 기본 구현체는 존재하지 않으며, Domain 단위 테스트는 mock 구현체를 주입합니다. hyphenation·word-wrap 정책의 다양화는 다른 `ILineBreaker` 구현체 주입으로 처리합니다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/layout/ILineBreaker.kt:ILineBreaker`, `app/src/main/java/com/starpiece/docunote/presentation/layout/AndroidLineBreaker.kt:AndroidLineBreaker`.

### 13.5 Inbound — 제공하는 API [계약]

§13.1 의 public API 를 계약 요약으로 정리합니다. 표의 마지막 행(`ElementPagePlacement`, §19)을 뺀 전 항목의 코드 대응은 `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt` 안 심볼입니다.

| API | 계약 요약 | 코드 대응 |
|---|---|---|
| `layoutDocument(document)` | 문서 전체 layout + 자동 생성·소멸 결과 Document 반환 | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:layoutDocument` |
| `applyTextFlowChange(document, changedPermanentPageIds, invalidatedParagraphIds)` | 지정 PermanentPage 만 reflow (자기 자식 chain 한정 cascading) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:applyTextFlowChange` |
| `promote(document, ephemeralPageId, newOverlay)` | 격상 commit-or-throw, `newOverlay` 는 선택 인자(null 이면 overlay 없는 순수 구조 격상) (§7.2) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:promote` |
| `split(document, permanentPageId, splitParaIndex, splitOriginPageId, cursorCharOffset)` | 페이지 나누기 commit-or-throw (§8.3) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:split` |
| `merge(document, anchorPermanentPageId, mergedPermanentPageId)` | 인접 두 PermanentPage 결합 commit-or-throw (§9.3) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:merge` |
| `queryCursorPageLocalPosition(document, pageId, paragraphId, charOffset)` | 분할선 산출용 cursor Page-local 좌표 (§8.4) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:queryCursorPageLocalPosition` |
| `resolveCaretPosition(document, paragraphId, charOffset, affinity)` | caret 의 (PageId, RectEMU, baseline) 산출 — `affinity` 는 wrap·페이지 fit 경계에서 앞/다음 라인 중 어느 쪽을 겨냥하는지의 힌트이며 기본값 없음 — 호출부의 명시 배선을 컴파일이 강제한다 (§10.1) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:resolveCaretPosition` |
| `resolveSelectionBounds(document, start…, end…)` | selection 의 PageId 별 RectEMU fragment list (§10.2) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:resolveSelectionBounds` |
| `hitTestText(document, pageId, pointPageLocal)` | Page-local 좌표 → paragraph / line / segment / charOffset — 적중 게이트는 `contentArea ∪ (텍스트 extent ∩ page bounds)` 이며(텍스트 extent 의 x 성분은 그 페이지 비-EMPTY entry 문단들의 `maxLineWidth` 최댓값 — 가시 line 이 아니라 문단 전체 기준), 정상 경로에서 게이트 안은 라인 아래 clamp 로 non-null. null 은 게이트 밖(텍스트 extent 밖 여백 · 페이지 밖) · Page 미발견 · orphan · 가시 line 0 · 슬라이스 owner 재해석 실패(프로그래밍 오류 — 유효 Document 에서 도달 불가). 게이트의 extent 항이 슬라이스에서 산출되므로 슬라이스·owner 해석이 게이트보다 앞이다 — 여백 탭도 그 비용을 먼저 지불한다(탭·long-press 경로 한정) (§11.1) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:hitTestText` |
| `computePageTextSlice(document, pageId)` | [PageId] 가 표시하는 문단별 `visibleLines`(line 범위)·`topYInContent`(배치 Y, `spaceBefore` 가산 후)·`partialHeight`(부분 높이)를 [PageTextSlice] 로 반환 — 렌더 / hit-test(§11.1) / caret·selection(§10.1) 이 공유하는 표시 슬라이스의 단일 생산자. `PermanentPage` 는 fit 경계(`lastFitParaIndex`/`lastFitCharInPara`)까지, `EphemeralPage` 는 자기 `flowRange` 가 가리키는 구간을 **소비 엔진의 line 격자로 스냅한** 구간까지 절단한다 — `flowRange` 는 표시 경계의 정본이 아니라 이 스냅의 입력일 뿐이다 ([ADR-0038](/Docs/Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅)). 부모 fit 경계는 자기 검증된 metric(§3.4.2 규칙 3)이며, 부모↔첫 자식 이음매의 line 수준 보존은 I-LE3(§3.4.2 규칙 2)가 규정하고, 첫 자식 산출 시 불일치는 warning 으로 채록된다(§3.4.2 규칙 4). 스냅은 `ParagraphLineLayout.findLineBoundaryIndex`(§3.4.1 — "endCharOffset ≤ charOffset 인 line 수") 를 부모 end/자식 start 양쪽에 적용해 유도하며, 저장된 `flowRange` char 경계가 소비 격자 line 의 **내부**에 떨어지는 경우(교차 엔진 발산 또는 legacy 퇴화 경계) 그 line 은 자식 쪽에만 온전히 실리고 부모는 그 앞에서 절단된다 — 이중 렌더·결락 없이 서로소+합집합이 구성상 성립한다. `spaceBefore` 는 각 문단의 첫 표시 entry 진입 시 재소비한다(§3.4.1 재적용 규약). `lines.isEmpty()` 문단이거나 스냅 절단으로 이 격자에서 표시할 line 이 하나도 남지 않는 문단은 `visibleLines = IntRange.EMPTY` / `partialHeight = 0` 이며 `spaceBefore` · `spaceAfter` 를 소비하지 않는다 — `lines.isEmpty()` 원인에서는 fit 산식(§3.4)이 같은 문단의 `spaceBefore` · `spaceAfter` 를 모두 가산하므로 두 산출이 어긋나며(§3.4.1 의 의도된 비대칭), 스냅 절단이 말미 경계로 떨어지는 원인에서는 fit 도 어느 것도 소비하지 않아 대칭이다(§3.4.2 규칙 1). 이 spacing 축은 line 배정 보존(I-LE3 — §3.4.2 규칙 2)과 별개 축이다. 소비자는 `EMPTY` entry 를 정당 입력으로 처리해야 한다 — 렌더는 `renderParagraph` 진입 즉시 return([renderer Spec](/Docs/Specs/renderer/docunote-renderer-spec) §4.2.1·§5.1 — Renderer 층에 EMPTY 전용 분기는 없다), hit-test 는 그 entry 를 명시적으로 건너뛰고(§11.1), caret 질의는 도달 시 fail-loud, selection 은 그 displayPage 를 skip 한다. null 은 default body / Page 미발견 / EphemeralPage orphan (부모 lookup 실패). PermanentPage 의 fit 경계가 metric cache miss 상태면 `ensurePageBoundaryMetric` 경유 동기 재산출을 유발할 수 있다 (§12.3) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:computePageTextSlice` |
| `hitTestOverlay(document, pageId, pointPageLocal, isCandidate)` | Page-local 좌표 → 합성 순서의 역순에서 후보 술어를 만족하는 최상위 overlay element — 후보가 아닌 element 는 건너뛰어 가림막이 되지 않으며, 술어 인자에는 기본값이 없다 (§11.2) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:hitTestOverlay` |
| `measureRunsWidth(runs)` | run 열의 advance 폭 합(EMU) — 본 엔진의 측정 권위(`ITextMeasurement` — 측정 정준 DPI · 선형 advance)에 위임하며 신규 산식이 없다. 줄바꿈·wrap 을 고려하지 않는 단순 합이라 호출측이 본문 폭 상한으로 clamp 하는 것을 전제한다. 빈 list 는 `0` 이고 default body 도 `0` 이다(§13.1) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:measureRunsWidth` |
| `computeContentArea(pageSettings)` | margins 적용 후 텍스트 영역 산출 (§3.1) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:computeContentArea` |
| `getLineLayout(document, paragraphId, contentWidthEmu)` | paragraph line layout 조회 (캐시 우선, §12.1) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:getLineLayout` |
| `locateVisualLine(document, paragraphId, charOffset, affinity)` | (paragraphId, charOffset) 이 놓인 시각 라인의 시작/끝 caret offset(`lineEndAffinity` 동반)·contentArea-local caret X 사실. `affinity` 가 경계 offset 의 귀속을 정한다 — `Downstream` 이면 다음 라인, 유효한 `Upstream` 이면 그 앞 라인(기본값 없음 — 호출부의 명시 배선을 컴파일이 강제한다). 문단 미발견은 null — 라인 격자가 비어 산출 lineIndex 가 `lines` 밖으로 떨어지는 경우도 null 이다(방어 경로 — 현행 `ILineBreaker` 는 빈 문단에도 1 행을 내므로 production 경로에서는 도달하지 않는다). 표시 페이지 정체는 싣지 않는다 (§10.1 이 권위) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:locateVisualLine` |
| `resolveVerticalNeighbor(document, paragraphId, charOffset, affinity, direction, goalXInContent)` | 시각 라인의 위/아래 인접 라인을 표시 슬라이스 순회로 찾아 goalXInContent 를 역매핑 — 부모↔자식 EphemeralPage 경계와 PermanentPage 흐름 경계를 모두 내부 횡단. `affinity` 는 기점 라인 해상에 쓰인다(기본값 없음 — 호출부의 명시 배선을 컴파일이 강제한다). 문서 끝만 null, 착지 offset 은 `[lineStartCharOffset, lineEndCaretOffset]` 로 clamp(wrap 경계 caret 상한 — 규칙 자체는 [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §23.4 `I-EE8` 이 소유하고, 본 모듈의 `ParagraphLineLayout.lineEndCaretOffset` 가 그 코드 정의처다). 착지 커서의 `affinity` 는 그 (line, offset) 쌍을 `ParagraphLineLayout.affinityForLine` 으로 재압축한 값이며, 보정이 일어나면 보정된 (line, offset) 쌍으로 다시 압축한다. 문단 미발견 / entry 부재 / EMPTY / 질의 안에서 얻은 표시 페이지 식별자가 `document.pages` 에서 사라진 내부 모순은 `resolveCaretPosition` 과 같은 불변식 위반이므로 fail-loud(`kotlin.IllegalStateException`) — 이 질의의 null 은 "문서 끝" 한 가지 뜻만 가진다. 산출 커서는 **같은 엔진 인스턴스**의 `resolveCaretPosition` 이 고르는 표시 페이지와 정합한다 — 후보 라인의 표시 페이지와 산출 offset 의 귀속(§10.1)이 어긋나면 같은 라인 안에서 그 표시 페이지의 귀속 구간과의 교집합 중 가장 가까운 offset 으로 보정한다(재확인은 귀속 불일치 전건에 발동한다 — 보장은 후보 라인의 char 구간과 귀속 구간이 겹치는 경계 스냅 EMPTY 축에서 성립하고, 격자 발산의 dup/loss 축은 역매핑값 그대로다. 다른 인스턴스가 같은 커서를 해상할 때 고르는 표시 페이지는 이 보장 밖이다). 착지 offset 의 상한 규칙(I-EE8)은 보정 뒤에도 유지된다 | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:resolveVerticalNeighbor` |
| `invalidateAllCaches()` | Tier 1 + Tier 3 캐시 전체 무효화 | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:invalidateAllCaches` |
| `ElementPagePlacement.translationInto(visible, page)` · `.overflowNotIncreased(candidate, reference, page)` · `.wallSlideDelta(dx, dy, reference, page, boundsAt, previous)` · `.solveAxisLine(target, hint, excessAt)` · `.limitMove(previous, rule, allowed)` | 도형·이미지 배치 경계(잉크 경계)의 페이지 사각형 평행 이동 · 초과량 비악화 판정 · 리사이즈·crop 의 벽 따라 미끄러짐과 그 부품(선 탐색 · 이동 한도) (§19) — `LayoutEngine` 밖의 순수 object. 결과 값 타입 `WallSlide` · `WallSlideMode` · `WallSlideAxis` 는 같은 패키지다 | `app/src/main/java/com/starpiece/docunote/domain/layout/ElementPagePlacement.kt:ElementPagePlacement` |

---

## 14. 책임 분배 [위임]

모듈 사이의 책임 분배는 본 문서가 정의하지 않습니다. 정본은 [Overview](/Docs/Overview) 의 모듈 지도입니다.

본 문서는 자기 모듈이 **의존하는** API 를 §2.3 Outbound 로, **제공하는** API 를 §13.5 Inbound 로만 표현합니다.

---

## 15. 본 명세의 범위 [위임]

본 문서는 **LayoutEngine 의 동적 알고리즘과 인터페이스 시그니처**만 명세합니다. 다음은 별도 명세 영역입니다.

- **Domain Model 정적 구조**: 클래스 / 식별자 / 좌표 타입 / invariant — [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec)
- **Editor 호출 패턴 명세**: 격상 트리거 detection 시점 / 인스턴스 교체 프로토콜 / cursor 상태 보유 / Backspace 영향 범위 강제
- **RenderingPipeline 합성 알고리즘 명세**: PermanentPage.flow + EphemeralPage.flowRange 결합 렌더링 / overlays 를 합성 순서(겹침 층 → 층 안 리스트 순서)대로 그리는 절차 / EMU → pixel 변환
- **`.dnote` schema 직렬화 형식 명세**: sealed class discriminator / 식별자 raw 값 형식 / forward compatibility
- **테스트 전략 명세**: invariant 정적 검증 / 격상·페이지 나누기·페이지 합치기 알고리즘 단위 테스트 / cascading reflow 테스트 / 시각 회귀
- **line 단위 page split 정책**: paragraph 가 page boundary 를 넘는 경우 (현재 paragraph 단위 분할만 지원)
- **페이지 나누기 시 overlay 분할선 교차 케이스 정밀 옵션**: 큰 도형 / 손글씨 stroke 의 사용자 선택 (§8.5 의 center.y 기반 기본 정책 외)
- **Hyphenation / word-wrap 정책의 다양화**: 다국어 line break 규칙 (ICU 활용 등)

---

## 16. 참고 [위임]

### 16.1 관련 코드 위치 [계약]

| 목적 | 경로 |
|------|------|
| LayoutEngine 인터페이스 | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt` |
| LayoutEngineImpl 구현체 | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt` |
| ITextMeasurement 인터페이스 | `app/src/main/java/com/starpiece/docunote/domain/layout/ITextMeasurement.kt` |
| ILineBreaker 인터페이스 | `app/src/main/java/com/starpiece/docunote/domain/layout/ILineBreaker.kt` |
| 좌표 변환 SSoT | `app/src/main/java/com/starpiece/docunote/domain/layout/CoordinateSystem.kt` |
| ParagraphLineLayout / LineInfo / LineSegment | `app/src/main/java/com/starpiece/docunote/domain/layout/model/ParagraphLineLayout.kt` |
| PromotionResult (`promote` 반환 표면) | `app/src/main/java/com/starpiece/docunote/domain/layout/model/PromotionResult.kt` |
| PageBoundaryMetric (Tier 3 캐시 값) | `app/src/main/java/com/starpiece/docunote/domain/layout/model/PageBoundaryMetric.kt` |
| Tier 1 lineLayout 캐시 | `app/src/main/java/com/starpiece/docunote/domain/layout/cache/LineLayoutCache.kt` |
| Tier 3 boundary metric 캐시 | `app/src/main/java/com/starpiece/docunote/domain/layout/cache/PageBoundaryCache.kt` |
| 캐시 설정 | `app/src/main/java/com/starpiece/docunote/domain/layout/cache/LayoutCacheConfig.kt` |
| 실패 예외 3종 | `app/src/main/java/com/starpiece/docunote/domain/layout/exception/LayoutEngineExceptions.kt` |
| ITextMeasurement 구현 (Presentation) | `app/src/main/java/com/starpiece/docunote/presentation/layout/AndroidTextMeasurement.kt` |
| ILineBreaker 구현 (Presentation) | `app/src/main/java/com/starpiece/docunote/presentation/layout/AndroidLineBreaker.kt` |
| staged Document 검증 위임 대상 | `app/src/main/java/com/starpiece/docunote/domain/document/validation/DocumentValidator.kt` |

### 16.2 관련 명세 [위임]

- [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) — Page / PermanentPage / EphemeralPage / TextFlow / FlowRange / Paragraph / Run / PageElement 의 정적 구조와 invariant

---

## 17. 모듈 용어 [계약]

| 용어 | 정의 (이 컨텍스트에서의 의미) | 코드 대응 |
|------|------|------|
| fit 영역 | PermanentPage 의 contentArea 안에 들어가는 흐름의 끝 위치 `(lastFitParaIndex, lastFitCharInPara)`. 그 다음 char 부터 자식 EphemeralPage 로 넘어간다 | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:computeFitRange` |
| boundary 초과 | fit 영역의 끝이 `(paragraphs.size, 0)` 에 미치지 못하는 상태 — 자동 생성 트리거 (§4.1) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:autoCreateForPermanentPage` |
| viewport | EphemeralPage 가 부모 흐름의 일부를 표시하는 창. EphemeralPage 는 자기 흐름을 보유하지 않고 `flowRange` 로 부모 흐름의 char range 만 가리킨다 | `app/src/main/java/com/starpiece/docunote/domain/document/model/EphemeralPage.kt:EphemeralPage` |
| cascading (연쇄) | 자동 생성 / 소멸 / reflow 가 한 PermanentPage 의 자식 chain 안에서 boundary 수렴까지 반복되는 것. 다른 PermanentPage 로 전파되지 않는다 | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:applyTextFlowChange` |
| 격상 (Promotion) | EphemeralPage 가 PermanentPage 로 전환되는 것. PageId 는 승계된다 (§7) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:promote` |
| staged Document | atomic 연산이 함수 local 에 빌드하는 후보 `Document`. 검증을 통과할 때만 반환되며, 실패 시 입력 Document 가 그대로 남는다 (§7.2) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:promote` |
| lineLayout | 한 paragraph 의 줄 분할 결과 (`lines` + `totalHeight`) 와 파생 `maxLineWidth`(`lines` 의 `width` 최댓값, 빈 `lines` 는 0) — 문단 정렬 기준 폭과 적중 게이트 x 성분(§11.1)의 단일 정의이며 강제 1문자 line 에서는 `contentWidthEmu` 를 넘을 수 있다 (§3.2.1) | `app/src/main/java/com/starpiece/docunote/domain/layout/model/ParagraphLineLayout.kt:ParagraphLineLayout` · `app/src/main/java/com/starpiece/docunote/domain/layout/model/ParagraphLineLayout.kt:maxLineWidth` |
| segment | 한 줄 안의 Run 조각. Run 이 줄 경계에서 분할될 수 있으므로 `(run, startOffset, endOffset, widthEMU)` 로 표현한다 | `app/src/main/java/com/starpiece/docunote/domain/layout/model/ParagraphLineLayout.kt:LineSegment` |
| boundary metric | PageId 별 캐시 값 — 산출 원본 flow 참조로 자기 검증 (§12.3) | `app/src/main/java/com/starpiece/docunote/domain/layout/model/PageBoundaryMetric.kt:PageBoundaryMetric` |
| 페이지 표시 슬라이스 | 한 Page 가 표시하는 텍스트의 문단별 line 범위·배치 Y·부분 높이 — 렌더 / hit-test / caret·selection 이 공유하는 단일 생산자의 반환값 (§13.5) | `app/src/main/java/com/starpiece/docunote/domain/layout/model/PageTextSlice.kt:PageTextSlice` |
| 경계 스냅 | fit 생산·슬라이스 소비 양측이 공유하는 char 경계 → line 경계 변환. 부모 end 는 그 경계 이전에 완결된 마지막 line, 자식 start 는 그 다음 line 으로 맞춰 서로소+합집합을 구성상 성립시킨다 (§3.4.1 · §3.4.2) | `app/src/main/java/com/starpiece/docunote/domain/layout/model/ParagraphLineLayout.kt:findLineBoundaryIndex` |
| EMPTY entry | `visibleLines = IntRange.EMPTY` · `partialHeight = 0` 인 정당 슬라이스 entry — 원인은 `lines.isEmpty()` 문단 / 경계 스냅 절단 2종이며 `spaceBefore` · `spaceAfter` 를 소비하지 않는다 (§3.4.1 / §13.5) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:computePageTextSlice` |
| 말미 경계 | 시작 line lookup(`findLineBoundaryIndex(startChar)`) 결과가 `lines.size` 인 경계 — 이 격자에서 그 문단이 시작할 line 이 없는 상태. viewport 에 기여 0 으로 전진하며 `spaceBefore` · `spaceAfter` 를 소비하지 않는다 (§3.4.2 규칙 1) | `app/src/main/java/com/starpiece/docunote/domain/layout/model/ParagraphLineLayout.kt:findLineBoundaryIndexOrNull` |
| I-LE2 | merge staged 트랜잭션 자체 사후조건(combined anchor 존재 + `PermanentPage` 타입 + merged 인스턴스 제거) 위반의 공통 ID — Document 관계 invariant(`DocumentValidator` 소유)가 아니라 LayoutEngine 자체 invariant (§9.7) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:validateMergeInvariants` |
| I-LE3 | 표시 경계 보존 불변식 — 부모 PermanentPage 슬라이스와 첫 자식 EphemeralPage 슬라이스의 이음매는 line 수준에서 연속이다. boundary metric 의 산출 원본 자기 검증이 같은 측정 밀도의 엔진 세대가 갈리는 구간에서도 이 보존을 성립시킨다(측정 밀도가 다른 격자 발산은 범위 밖) (§3.4.2) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:ensurePageBoundaryMetric` |
| 시각 라인 (wrap 라인) | 한 paragraph 가 줄 바꿈으로 나뉜 표시 단위 하나 — `ParagraphLineLayout.lines` 의 원소 1개. 커서 상하 이동이 다루는 이동 단위이며 텍스트 문단 그 자체와는 다른 층위다 (§13.1) | `app/src/main/java/com/starpiece/docunote/domain/layout/model/ParagraphLineLayout.kt:LineInfo` |
| 시각 라인 이웃 | `resolveVerticalNeighbor` 가 찾는, 현재 시각 라인의 위/아래에 인접한 시각 라인 — 표시 슬라이스 순회로 문단 경계·페이지 경계(부모↔자식 EphemeralPage·PermanentPage 흐름)를 모두 내부 횡단해 찾는다. 문서 끝에서만 이웃이 없다 (§13.1). 산출 offset 은 표시 페이지 정합을 위해 후보 라인 안에서 보정될 수 있다(§13.1) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:resolveVerticalNeighbor` |
| wrap 경계 caret 상한 | 시각 라인 위에 그려지는 마지막 caret offset — 말단·비말단을 가리지 않고 그 라인의 `endCharOffset` 그대로다(하한은 `lineStartCharOffset`). 비말단 라인의 그 자리는 `Cursor.affinity = Upstream` 으로 표현된다. 규칙의 정의는 [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §23.4 `I-EE8` 이 소유하며, 본 모듈은 그 코드 정의처(`ParagraphLineLayout.lineEndCaretOffset`)를 제공하고 수직 이동 착지 offset 을 이 상한으로 clamp 한다 (§13.1) | `app/src/main/java/com/starpiece/docunote/domain/layout/model/ParagraphLineLayout.kt:lineEndCaretOffset` |
| 경계 offset | 비말단 시각 라인의 `endCharOffset` — 그 라인의 끝이면서 다음 라인의 시작인 정수. `affinity` 가 이 두 시각 자리 중 어느 쪽으로 그릴지를 가른다(§13.1). 다음 문자를 하나도 담지 않는 0자 라인은 그 자체가 앞 줄이 될 수 없어 후보에서 제외되므로, 앞에 0자 라인만 있는 offset 은 경계 offset 이 아니다 | `app/src/main/java/com/starpiece/docunote/domain/layout/model/ParagraphLineLayout.kt:upstreamLineIndexOrNull` |
| 텍스트 extent (적중) | 한 Page 의 표시 슬라이스가 실제로 그리는 텍스트의 page-local bounding box — `left = contentArea.left` · `top = contentArea.top + min(topYInContent)` · `right = contentArea.left + max(문단 maxLineWidth)` · `bottom = contentArea.top + max(topYInContent + partialHeight)`, 비-EMPTY entry 전수 기준(없으면 부재). x 성분은 그 페이지 가시 line 이 아니라 문단 전체의 line 폭 최댓값이다 (§11.1) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:computeTextExtentPageLocal` |
| 적중 게이트 | `hitTestText` 가 텍스트 해상을 시도하는 정의역 — `contentArea ∪ (텍스트 extent ∩ page bounds)`. 게이트 밖(텍스트가 없는 여백 띠 · 페이지 밖)은 null 이고, 게이트 안은 entry 직접 hit 또는 라인 아래 clamp 로 non-null 이다. page bounds 는 렌더의 텍스트 clip 과 같은 산식 `PageSize.toRectEMU()` 다 (§11.1) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt:hitTestText` |
| 측정 정준 DPI | `ITextMeasurement` 구현이 폭·경계를 재는 Paint 격자의 DPI (72) — 기기 · 매체와 무관하게 고정된 값이며, 픽셀 변환에 쓰는 매체(래스터) DPI 와 역할이 다르다. 정의 정본은 [Overview](/Docs/Overview) §5.6 (§3.4.2 규칙 5) | `app/src/main/java/com/starpiece/docunote/presentation/layout/CanonicalLayoutDpi.kt:CanonicalLayoutDpi` |
| 주 제약 | 리사이즈·crop 의 벽 따라 미끄러짐에서 멈출 성분을 정하는 기준이 되는 페이지 변 — 벽에 처음 닿은 프레임에 넘친 페이지 변 가운데 초과량이 가장 큰 변으로 고르고, 접촉이 이어지는 동안 유지한다 (§19.3) | `app/src/main/java/com/starpiece/docunote/domain/layout/WallSlide.kt:WallSlide` |
| 멈출 성분 · 따라가는 성분 | 벽 따라 미끄러짐에서 포인터 변위의 두 성분 가운데 줄이는 쪽(주 제약의 초과량에 더 민감한 성분, 1% 이내 동률이면 그 변의 축)과 포인터 값을 그대로 쓰는 쪽. 멈출 성분은 접촉이 이어지는 동안 바꾸지 않는다 (§19.3) | `app/src/main/java/com/starpiece/docunote/domain/layout/WallSlide.kt:WallSlideAxis` |
| 이동 한도 | 벽 따라 미끄러짐의 한 프레임 결과 변위가 직전 결과에서 움직이는 거리의 상한 — 포인터 이동의 2배. 걸린 동안 표시 결과가 규칙 결과보다 뒤처진다 (§19.5) | `app/src/main/java/com/starpiece/docunote/domain/layout/ElementPagePlacement.kt:limitMove` |

컨텍스트 횡단 용어 (EMU, page-local 좌표, 결정론성 등) 의 정의는 [Overview](/Docs/Overview) 가 소유하며 여기서 중복 정의하지 않습니다.

---

## 18. 관련 ADR [위임]

| ADR | 제목 | 본 문서와의 관계 |
|---|---|---|
| [ADR-0001](/Docs/Decisions/ADR-0001-클린아키텍처MVVM채택) | 클린 아키텍처 + MVVM 채택 | §1.3 의 Domain Layer 위치와 측정·줄바꿈 추상화 (인터페이스는 Domain, 구현은 Presentation) 의 근거 |
| [ADR-0009](/Docs/Decisions/ADR-0009-EMU정수좌표단위채택) | EMU 정수 좌표 단위 채택 (ISO/IEC 29500) | §1.4 의 EMU 단위 규정과 변환 상수 SSoT 지정의 근거 |
| [ADR-0010](/Docs/Decisions/ADR-0010-element좌표owner페이지로컬EMU) | element geometry = owner page-local 절대 EMU | §8.5 overlay 분배와 §9.3 overlay 평행 이동이 전제하는 좌표 기준 |
| [ADR-0019](/Docs/Decisions/ADR-0019-프리셋의도채널의Presentation귀속) | 프리셋 의도 채널의 Presentation 귀속 (도메인 preset 필드 비영속) | `PageSizePreset`/`MarginPreset` 이 페이지 크기·여백의 **표시 라벨 파생**만 담당하고 도메인 `PageSettings` 에 preset 필드를 두지 않는 근거 — 프리셋 선택 의도는 Presentation 이 보유한다 |
| [ADR-0023](/Docs/Decisions/ADR-0023-오버플로cover불변식합집합모델확정) | 오버플로 페이지 cover 불변식의 합집합 모델 확정 | §4.4 I-PP3 행이 "첫 자식 start = 부모 fit 경계" 를 전제로 하는 근거 — fit 경계 자체를 도메인 모델 필드로 승격하지 않고 이 알고리즘의 런타임 보장으로 남긴 결정. §9.3 Step 6 의 anchor 마지막 자식 end 확장 arm(병합 후 I-PP3/I-PP4 adjacency 정합)도 이 합집합 모델의 이행분 |
| [ADR-0025](/Docs/Decisions/ADR-0025-오버플로자식EphemeralPage식별자의reflow간안정성) | 오버플로 자식 EphemeralPage 식별자의 reflow 간 안정성 (순번 재사용) | §4.2 의 id pool 재사용 규칙(자식 인스턴스는 매번 신규 생성하되 id 값은 `P.ephemeralPageIds` 순번을 재사용)의 근거 — 축소는 pool 말미 id 소멸, 증가분만 신규 발급 |
| [ADR-0030](/Docs/Decisions/ADR-0030-격상산출물의배치와읽기순서보존계약) | 격상 산출물의 배치·읽기 순서 보존 계약 (split 동형 동반 이관) | §7.2·§7.3 의 동반 이관 모델(추출 범위 확장 + following 자식 promoted 이관 + Step 7 재유도 권위)과 §7.2 표의 "동반 이관과 슬롯 보존" 서술의 근거 |
| [ADR-0032](/Docs/Decisions/ADR-0032-페이지삭제의파괴적명령화와자식승계의미론) | 페이지 삭제의 파괴적 명령화와 자식 승계 의미론 | §7.1/§7.2 의 `promote` `newOverlay` 선택 인자화(overlay 없는 순수 구조 격상 허용)가 지원하는 상위 결정 — 자식 보유 PermanentPage 삭제 시 첫 EphemeralPage 자식을 격상 승계시키는 editor Spec §8.7 (b) 경로의 기반 |
| [ADR-0033](/Docs/Decisions/ADR-0033-분할overlay분배의분할선과좌표계규약) | 분할 overlay 분배의 분할선과 좌표계 규약 | §8.1 의 `splitOriginPageId`·`cursorCharOffset` 의미 계약(경계 분할 정규형 인코딩), §8.4 의 분할선 정의와 측정 프레임, §8.5 의 분배 정책이 국면별로 갈리는 근거 — 분배 분할선은 언제나 anchor PermanentPage 의 page-local 좌표계에서 재고(경계 분할은 이관 문단 블록의 top), 커서가 자식 EphemeralPage 에 표시되는 국면은 분배 판정 자체를 생략한다 |
| [ADR-0034](/Docs/Decisions/ADR-0034-여백프리셋의도채널의owner전환재seed) | 여백 프리셋 의도 채널의 owner 페이지 전환 재-seed (ADR-0019 트리거 확장) | ADR-0019 가 Presentation 귀속으로 규정한 여백 프리셋 명시 의도 채널의 재-seed 트리거를 "문서 재로드 시" 에서 "커서 소유 PermanentPage 전환 시" 로 확장한다 — `PageSettings.margins`(도메인 모델) 자체는 무변경이며, 확장 대상은 그 값을 소비하는 Presentation 파생 상태의 갱신 시점뿐이다 |
| [ADR-0035](/Docs/Decisions/ADR-0035-페이지분할병합기능제외) | 페이지 분할·병합 기능 제외 (도메인 계약 존치 + 정리 예약) | §8.1/§9.1 의 트리거가 노출된 UI 진입점 없이 `EditorCommand` dispatch 로만 정의되는 이유의 결정 근거 — `split`/`merge` 의 시그니처·atomic 알고리즘·사전 조건·cascading reflow 계약(§8.2 ~ §8.7 / §9.2 ~ §9.7)은 무변경으로 존치한다 |
| [ADR-0036](/Docs/Decisions/ADR-0036-페이지표시슬라이스단일생산자계약) | 페이지 표시 슬라이스 단일 생산자 계약 | §13.5 의 `computePageTextSlice` 질의 신설과, §3.4 의 `computeFitRange` → `computeFitRangeForViewport` 위임(fit 산식 1벌화), §10.1·§11.1 이 각자의 Y·line 산식을 버리고 이 질의의 소비자로 전환한 근거 — 렌더 / hit-test / caret·selection 이 공유하던 네 벌의 산출을 도메인 단일 생산자로 접은 결정이다 |
| [ADR-0037](/Docs/Decisions/ADR-0037-커서페이지식별자소거와소비시점산출계약) | 커서에서 페이지 식별자 소거 — 2-tuple 커서와 소비 시점 산출 계약 | §7.1/§7.2 의 `promote` 반환 표면(`PromotionResult(document, splitMappings)`)과 호출자 재매핑 의무의 결정 근거 — 격상 시작 경계 분할로 소멸하는 원본 ParagraphId 를 엔진이 좌/우 사상으로 노출하고, 커서·selection 재매핑 책임은 호출자(Editor)가 진다 |
| [ADR-0038](/Docs/Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅) | 표시 경계의 자기정합 — 매체·로드 진입점의 재-layout 채택과 소비측 경계 스냅 | §3.4.1 의 경계 스냅 산식(`findLineBoundaryIndex`)·EMPTY entry 규약과, [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) §3.6 이 규정하는 `flowRange` 지위(표시 경계의 정본 → cold·로드 경로에서 재-layout 으로 대체되는 파생 힌트)의 결정 근거 — ADR-0036 이 미기재 전제로 두었던 "부모 end 와 자식 start 가 같은 line 격자" 를 진입점 재-layout 채택(① — 본 명세 밖, 매체·DI 조립 소관)과 소비측 경계 스냅(② — 본 명세 §3.4.1·§13.5 소관)이 함께 성립시킨다 |
| [ADR-0039](/Docs/Decisions/ADR-0039-레이아웃측정정준DPI의별도이슈분리) | 레이아웃 측정 정준 DPI 의 별도 이슈 분리 (기기·매체 무관 줄바꿈 결정론의 이연) — Superseded by [ADR-0123](/Docs/Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리) | §1.4 가 규정하는 "픽셀 변환(DPI 적용)은 Renderer 호출 측 책임" 과 §13.3 `ITextMeasurement` 구현체가 매체별 DPI 로 line 분할을 측정하던 형상 사이의 근본 불일치를 확인하되 착수를 별도 이슈로 이연한 결정 — 이연의 종료는 [ADR-0123](/Docs/Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리) 이며, §3.4.2 규칙 5 · §13.3 의 정준 측정 격자가 그 종료 결정의 산출이다. ADR-0038 의 스냅(§3.4.1)은 그 불일치가 만드는 이중 렌더·결락 **증상**만 구조로 소거하는 상보재로 그대로 유효하고, 이연 중 격자 자체의 기기·매체 간 불일치라는 **원인**이 본 명세의 범위 밖에 남아 있었다는 사실은 0123 의 Context 가 보존한다 |
| [ADR-0041](/Docs/Decisions/ADR-0041-빈문단문자서식carrier불변식) | 빈 문단 문자 서식 carrier Run 불변식 (엔진의 문단 생성·소거 경로 전량 승계) | §3.2.1 의 빈 paragraph 측정 기준이 고정 기본 서식이 아니라 그 문단이 보유한 carrier Run 의 서식이 되는 근거 — 승계 서식이 빈 줄의 표시 높이·baseline 에도 반영된다. carrier 자체의 시드·정리 계약은 editor Spec §20 이 소유하고 본 명세는 측정 소비측이다 |
| [ADR-0058](/Docs/Decisions/ADR-0058-표시경계보존불변식과boundarymetric자기검증) | 표시 경계 보존 불변식(I-LE3)과 boundary metric 의 산출 원본 자기 검증 (ADR-0038·0055 보완) | §3.4.2 의 규칙 1~4(생산측 시작 line 과 말미 경계 · I-LE3 표시 경계 보존 · boundary metric 산출 원본 자기 검증 · 이음매 불일치 관측)와 §2.3 의 `Logger` outbound 의존 신설의 결정 근거 — ADR-0038 규정 1(진입점 재-layout 이 담당하는 이음매)의 보장 범위를 진입 이후 같은 측정 밀도의 편집·렌더 엔진 세대가 갈리는 구간까지 보완하고(측정 밀도가 다른 격자 발산은 범위 밖), ADR-0055 가 열거한 잔여 재생성 경로 보장 목록에 신세대 렌더 엔진의 부모 boundary metric 정합을 편입한다 |
| [ADR-0059](/Docs/Decisions/ADR-0059-좌표공간체인TextBlocklocal편입과가산규칙소유) | 좌표 공간 체인의 TextBlock-local 편입과 가산 규칙 소유 (ADR-0036 보완) | §1.4 의 TextBlock-local ↔ Page-local 가산 규칙 행이 본 문서를 정본으로 확정하는 근거 — 생산자는 `LayoutEngine.computePageTextSlice`(배치 Y)·`computeContentArea`(원점), Renderer Spec §1.5·§8.5 체인 표는 이 권위를 지정만 한다 |
| [ADR-0061](/Docs/Decisions/ADR-0061-시각라인이웃해상의LayoutEngine소유) | 시각 라인 이웃 해상의 LayoutEngine 소유 | §13.1 의 `locateVisualLine`/`resolveVerticalNeighbor` 완전 본문 질의 2종 신설과, 흐름을 항상 내부 횡단하고 표시 페이지 식별자를 반환에 싣지 않는 설계(ADR-0037 정합)의 결정 근거 |
| [ADR-0062](/Docs/Decisions/ADR-0062-목표X의Application보유와도메인표면왕복) | 목표 X 의 Application 보유와 도메인 표면 왕복 | `resolveVerticalNeighbor` 의 `goalXInContent` 입력과 `VisualLineBounds.xInContent` 출력이 도메인 표면에 왕복하는 근거 — 목표 X 의 보유처 자체(Application 1-slot)는 이 문서의 권위가 아니라 editor Spec §23.2 가 소유한다 |
| [ADR-0063](/Docs/Decisions/ADR-0063-커서방향이동의PermanentPage흐름횡단) | 커서 방향 이동의 PermanentPage 흐름 횡단 | `resolveVerticalNeighbor` 가 표시 페이지를 ±1 전진해 PermanentPage 흐름 경계를 넘는 근거 — 비변이 커서 이동이 PermanentPage 경계에서 멈추지 않는다는 정책 자체는 editor Spec §23.3 이 소유한다 |
| [ADR-0064](/Docs/Decisions/ADR-0064-시각라인이웃산출커서의표시페이지정합보정) | 시각 라인 이웃 산출 커서의 표시 페이지 정합 보정 | `resolveVerticalNeighbor` 산출 offset 의 표시 페이지 정합 재확인·보정(§13.1·§13.5)과 §10.1 raw 귀속 구간 서술의 결정 근거 — ADR-0061 의 역매핑 산출 조항을 발산 형상에 한해 부분 대체한다 |
| [ADR-0066](/Docs/Decisions/ADR-0066-편집엔진LayoutEngine참조의재생성시재바인딩) | 편집 엔진 LayoutEngine 참조의 재생성 시 재바인딩 — 편집·질의·렌더 세대 통일 | §13.1 의 "같은 엔진 인스턴스" 전제(`resolveVerticalNeighbor`·`resolveCaretPosition` 정합)가 재생성 뒤에도 프로덕션에서 상시 참이 되는 근거 — 세대를 맞추는 재바인딩 자체는 편집 엔진(Text Editor 모듈)의 책임이며 본 문서는 그 전제를 소비할 뿐이다 |
| [ADR-0089](/Docs/Decisions/ADR-0089-페이지방향의실효치수저장모델채택) | 페이지 방향의 실효 치수 저장 모델 채택 — 방향 필드 폐지와 파생 술어 강등 | §1.4·§3.1 의 `contentArea` 산출이 `pageSettings.pageSize` 를 실효 치수 그대로 소비하는 근거 — 방향이 모델 필드가 아니라 치수 대소의 파생이므로 산출 앞에 swap 단계가 존재하지 않는다 |
| [ADR-0096](/Docs/Decisions/ADR-0096-퇴화구성의강제1줄진행채택) | 퇴화 구성의 강제 1줄 진행 채택 — "미지원" 규정의 계약 전환과 페이지 수 무상한 수용 | §3.4 의 강제 1줄 배치 계약과 §11.1 의 캡처 부재 방어 분기 재규정의 근거 — 빈 fit 범위와 contentArea 안 `null` 적중을 전제하던 소비자 계약이 이 결정으로 소멸하고, 페이지 수가 줄 수에 비례하며 상한이 없다는 귀결을 수용한다. 강제된 줄의 가시 범위와 적중 clamp 의 정의역(Decision Outcome 2항)은 [ADR-0102](/Docs/Decisions/ADR-0102-강제1줄1문자의페이지경계가시성과적중게이트확장) 가 부분 대체한다 |
| [ADR-0101](/Docs/Decisions/ADR-0101-용지치수와여백의제품실용범위채택) | 용지 치수와 여백의 제품 실용 범위 채택 — 본문 20 mm 양축 보장과 UI 강제 / 모델 무강제 비대칭 | §3.4 의 퇴화 구성 도달 경로가 폰트 축과 로드 경로 둘로 규정되는 근거이자, 엔진이 상류 UI 의 좁힘에 의존하지 않는다는 계약 무변경 명시의 근거 — 상류 좁힘일 뿐이므로 [ADR-0096](/Docs/Decisions/ADR-0096-퇴화구성의강제1줄진행채택) 의 강제 1줄 계약은 대체되지 않는다. 화면 입력 범위의 수치 자체(Decision Outcome 1항)는 [ADR-0103](/Docs/Decisions/ADR-0103-용지치수범위재설정과프리셋적용값사전고지) 이 재설정한다 |
| [ADR-0102](/Docs/Decisions/ADR-0102-강제1줄1문자의페이지경계가시성과적중게이트확장) | 강제 1줄·1문자의 페이지 경계 가시성 — 텍스트 clip 의 page bounds 확장과 적중 게이트의 텍스트 extent 확장 | §3.4 의 강제 배치 line 이 페이지 경계까지 보인다는 거동 문면, §11.1 의 적중 게이트 `contentArea ∪ (텍스트 extent ∩ page bounds)` · 텍스트 extent 산출 · x 성분을 가시 line 이 아닌 문단 전체 `maxLineWidth` 로 잡은 편차와 귀결, §3.2.1 의 강제 1문자 `width` 계약(게이트가 그 값을 소비하므로 구현 사실에서 계약으로 승격)의 결정 근거 — 렌더의 텍스트 clip([renderer Spec](/Docs/Specs/renderer/docunote-renderer-spec) §3.3)과 게이트의 `∩ page bounds` 항이 page bounds 산식 하나(`PageSize.toRectEMU()`)를 공유하며, 텍스트가 없는 여백 띠는 계속 미해상으로 남긴다. [ADR-0096](/Docs/Decisions/ADR-0096-퇴화구성의강제1줄진행채택) 의 Decision Outcome 2항을 부분 대체한다 |
| [ADR-0103](/Docs/Decisions/ADR-0103-용지치수범위재설정과프리셋적용값사전고지) | 용지 치수 범위 100~1,500mm 재설정 — 여백 프리셋 무접힘 고정점과 프리셋 적용값 사전 고지 | §3.4 의 퇴화 구성 도달 경로(폰트 축)가 전제하는 화면 입력 하한 100mm 의 근거 — 하한은 가장 넓은 기본 여백 프리셋을 사방에 적용해도 본문 하한이 접힘 없이 남는 고정점이며, 엔진 계약(I-P2 만 요구 · 상류 강제 무의존)은 그대로다. [ADR-0101](/Docs/Decisions/ADR-0101-용지치수와여백의제품실용범위채택) 의 Decision Outcome 1항을 부분 대체하며, 퇴화 구성에 닿는 폰트 프리셋의 임계 산정(줄 높이 배수 기준)도 이 원장이 소유한다 |
| [ADR-0106](/Docs/Decisions/ADR-0106-wrap경계커서affinity축도입과소비시점정규화) | wrap 경계 커서 affinity 축 도입 — `Cursor` 3번째 필드와 소비 시점 정규화 | §13.1 의 `locateVisualLine`/`resolveVerticalNeighbor`/`resolveCaretPosition` 3 질의가 `affinity` 를 필수 인자로 받는 근거(기본값 없음 — 호출부의 명시 배선을 컴파일이 강제한다), §17 의 `affinity`·`upstream`/`downstream` 용어의 결정 근거 — `CursorAffinity` 타입은 본 모듈(`domain/layout/model`)이 소유한다 — `domain/editor` 가 `domain/layout` 을 향하는 단방향 의존을 유지한다 |
| [ADR-0107](/Docs/Decisions/ADR-0107-affinity정의역의페이지fit경계포함) | affinity 정의역의 페이지 fit 경계 포함 — 앞 페이지 마지막 가시 줄의 끝 | §10.1 의 `findParagraphLocation` 정규화(`effectiveAffinity`)가 fit 경계·자식 chain 경계의 `inclusiveEnd` 를 함께 정하는 근거 — [ADR-0037](/Docs/Decisions/ADR-0037-커서페이지식별자소거와소비시점산출계약) 4항의 "경계 offset 은 자식 밴드로 수렴" 결과 조항을 대체하고, [ADR-0061](/Docs/Decisions/ADR-0061-시각라인이웃해상의LayoutEngine소유) 이 규정한 표시 페이지 미탑재 조항은 그대로 유지한다 |
| [ADR-0108](/Docs/Decisions/ADR-0108-시각라인caret상한의endCharOffset승격) | 시각 라인 caret 상한의 `endCharOffset` 승격 — 한 글자 깎기 폐기와 새 불변식 | §17 "wrap 경계 caret 상한" 행의 정의 갱신([Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §23.4 `I-EE8`)과 §13.5 `resolveVerticalNeighbor` 행의 착지 offset 상한 갱신의 결정 근거 — [ADR-0061](/Docs/Decisions/ADR-0061-시각라인이웃해상의LayoutEngine소유) 의 wrap 경계 caret 상한 조항과 [ADR-0064](/Docs/Decisions/ADR-0064-시각라인이웃산출커서의표시페이지정합보정) 의 상한 기준점 조항(2항·5항)을 부분 대체하며, `reconcileCharOffsetWithDisplayPage`(§13.1)의 상한 기준점만 `lineEndCaretOffset` 으로 바뀌고 재확인 ≤ 2회 등 나머지 형태는 유지한다 |
| [ADR-0112](/Docs/Decisions/ADR-0112-퇴화구성upstreamcaretX의본문폭초과수용) | 퇴화 구성 upstream caret X 의 본문 폭 초과 수용 — 좌표 정의를 늘리지 않는다 | §10.1 이 caret X 에 폭 clamp 를 두지 않고 정규화 술어가 격자 상수를 참조하지 않는 근거 — 본문 폭이 한 글자 advance 보다 좁아 강제 1문자가 배치된 줄([ADR-0096](/Docs/Decisions/ADR-0096-퇴화구성의강제1줄진행채택))에서 그 줄 끝 upstream caret 의 X 가 `contentArea` 를 넘는 것을 계약으로 수용하며, 적중 게이트의 같은 처분([ADR-0102](/Docs/Decisions/ADR-0102-강제1줄1문자의페이지경계가시성과적중게이트확장))과 같은 방향이다 |
| [ADR-0123](/Docs/Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리) | 레이아웃 측정 정준 DPI 72f 채택과 측정·래스터 PaintPool 역할 분리 | §3.4.2 규칙 5(측정 격자 정준성) · §2.1/§13.3 의 구현체 문면(측정 전용 풀 하나 · DPI 인자 없음) · §12.1/§12.2/§12.4 의 무효화 문면(측정 정준 DPI 상수 또는 폰트 자산 변경 = 스택 재구성 사건) · §17 "측정 정준 DPI" 용어의 근거 — 텍스트 측정 격자를 매체·기기 무관 정준 DPI(72f)에 고정하고 측정 Paint 풀을 래스터 풀과 분리한 결정이다. 그 직접 귀결로 정준 앱이 산출한 문서의 줄바꿈 · 쪽수가 매체·기기 공통이 되고, §1.4 의 "픽셀 변환(DPI 적용)은 Renderer 호출 측 책임" 은 측정 격자에 매체 DPI 가 관여하지 않으므로 문면 그대로 참이 된다. 규칙 2(I-LE3)는 문면 그대로이며 매체 간 쪽수 동일의 주장은 규칙 5 가 정준 앱 산출 문서에 한해 한다. 정준값의 SSoT 는 [Overview](/Docs/Overview) §5.2, 풀 역할·플래그의 계약은 [renderer Spec](/Docs/Specs/renderer/docunote-renderer-spec) §9.1 이 소유한다. [ADR-0039](/Docs/Decisions/ADR-0039-레이아웃측정정준DPI의별도이슈분리) 를 대체한다 |
| [ADR-0124](/Docs/Decisions/ADR-0124-텍스트측정래스터Paint의선형advance채택) | 텍스트 측정·래스터 Paint 의 선형 advance 채택 — 측정 풀 LINEAR · 래스터 풀 LINEAR+SUBPIXEL · getRunAdvance | §2.1 · §13.3 이 측정 Paint 의 폭 산출을 "선형 advance · 정수 px 올림 없음 · 세그먼트 셰이핑 컨텍스트" 로 규정하는 근거 — 정준 격자의 정의 자체가 "72dpi 의 hinted 정수 px" 가 아니라 "선형 advance × pt" 이므로, §3.2.1 line break 가 소비하는 `breakText` · `measureTextWidth` 산출은 FreeType 세대 · HWUI ppem 절사 · 힌팅에 무관하다. 플래그 조합의 SSoT(풀 역할)는 [renderer Spec](/Docs/Specs/renderer/docunote-renderer-spec) §9.1 이 소유하며, 본 명세는 그 산출을 EMU 로 받을 뿐이다 |
| [ADR-0125](/Docs/Decisions/ADR-0125-측정래스터드리프트의세그먼트drawText유지와상한봉인) | 측정↔래스터 드리프트의 세그먼트 drawText 유지와 상한 봉인 | 규칙 5 의 정준 측정 격자와 화면 래스터 격자의 차가 본 명세의 EMU 산출 밖(렌더 측 잔차)에 놓이는 근거 — 화면 매체에서 측정 Paint(정준 DPI)와 래스터 Paint(매체 DPI)의 advance 차는 렌더러가 세그먼트 단위 `drawText` 를 유지한 채 상한을 봉인하며, 본 명세의 line · segment · caret · hit-test EMU 는 그 잔차와 무관하게 측정 격자 하나에서 나온다. §3.2.1 의사코드에서 `breakText` 는 run 잔여를, 세그먼트 폭 `measureTextWidth` 는 세그먼트만을 셰이핑 컨텍스트로 삼아 생기는 커닝 경계 항(`line.width` 가 세그먼트마다 ≤ \|kern\| 만큼 본문 폭을 넘을 수 있음)은 측정↔래스터 잔차가 아니라 fit 판정 폭과 세그먼트 폭 합의 차이며 정준화·플래그와 무관하게 현행 그대로 남는다 — 정상 구성의 `maxLineWidth ≤ contentWidthEmu`(§3.2.1)는 이 항만큼 느슨해질 수 있고 그 상한도 이 ADR 이 봉인한다 |
| [ADR-0133](/Docs/Decisions/ADR-0133-첫선택hit의합성역순과선택가능후보한정) | 첫 선택 hit 의 합성 역순과 선택 가능 후보 한정 — 손글씨는 가림막이 아니다 | §11.2 의 `hitTestOverlay` 가 렌더와 같은 합성 함수의 역순을 훑는 근거(같은 층 동률에서 시각상 위 element 를 먼저 잡는다)이자, §11.2 · §13.1 · §13.5 의 후보 술어 인자(후보가 아닌 element 는 가림막이 아님 · 기본값 없음)의 근거 — 어떤 element 가 후보인지는 LayoutEngine 이 아니라 호출자가 정하며, bounds 포함 · 역변환의 기하 판정은 이 결정의 영향을 받지 않는다 |
| [ADR-0138](/Docs/Decisions/ADR-0138-0자되돌림대상의측정폭caret줄밴드와미해상침묵) | 0 자 텍스트 되돌림 대상의 기하 해상 — 사라진 텍스트의 측정 폭 × 현재 caret 줄, 끝내 모르면 침묵과 채록 | §13.1 · §13.5 의 `measureRunsWidth` 질의와 §13.1 default body 정책의 Long 측정 query `0` 갈래의 근거 — 0 자로 붕괴한 텍스트 되돌림 대상의 밴드 폭을 사라진 텍스트의 측정 폭으로 매기면서, 측정을 해상부가 이미 의존하는 이 엔진의 공개 질의 하나로 두어 측정 격자([ADR-0123](/Docs/Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리) · [ADR-0124](/Docs/Decisions/ADR-0124-텍스트측정래스터Paint의선형advance채택))가 본 모듈 밖으로 새지 않게 한 결정이다. 구현은 엔진 자신의 `ITextMeasurement` 위임이라 신규 산식이 없고, default body 의 `0` 은 빈 텍스트의 측정값과 구별되지 않는다. 밴드의 폭 · 자리 산식과 미해상 처분은 [renderer Spec](/Docs/Specs/renderer/docunote-renderer-spec) §23.5 가 소유하며, 본 명세의 줄바꿈 · fit · 표시 슬라이스 산식은 이 결정의 영향을 받지 않는다 |
| [ADR-0157](/Docs/Decisions/ADR-0157-PageElement종류분기의포괄갈래금지와종류집합트립와이어) | PageElement 종류 분기의 포괄 갈래 금지와 종류 집합 트립와이어 | §11.2 의 탭 점 역변환이 종류별 갈래(도형 · 이미지는 역변환, 손글씨는 그대로)로 쓰여, 새 종류가 변환 보유 여부를 정해야 컴파일되는 근거 |
| [ADR-0162](/Docs/Decisions/ADR-0162-도형이미지배치경계의owner페이지사각형한정과포인터기준페이지전환) | 도형·이미지 배치 경계의 owner 페이지 사각형 한정과 포인터 기준 페이지 전환 | §19 `ElementPagePlacement` 가 도형·이미지를 페이지에 놓는 경로(조작 · 용지 변경)가 공유하는 배치 경계 산식의 단일 소유처인 근거 — 축별 평행 이동, 페이지보다 큰 축의 "페이지를 덮는 범위", 리사이즈·crop 의 "초과량 비악화" 판정 |
| [ADR-0169](/Docs/Decisions/ADR-0169-리사이즈crop벽따라미끄러짐의축기준1D풀이와튐없음보장) | 리사이즈·crop 의 벽 따라 미끄러짐 — 벽 쪽으로 미는 성분만 멈추는 축 기준 1D 풀이와 튐 없음 보장 | §19.3 `wallSlideDelta` · §19.4 `solveAxisLine` · §19.5 `limitMove` 의 근거 — 허용 영역으로의 2D 투영([ADR-0167](/Docs/Decisions/ADR-0167-리사이즈crop벽따라미끄러짐과허용영역2D투영), 대체됨)을 한 성분만 멈추는 축 선 위 1D 풀이로 바꾸고, 접촉 동안 멈출 성분 고정 · 모서리 정지 · 직전 결과에서 이어가기 · 이동 한도로 튐 없음을 보장한 결정. 대가로 결과가 드래그 경로에 의존한다 |
| [ADR-0171](/Docs/Decisions/ADR-0171-crop벽따라미끄러짐의단일규칙적용과원본끝포화의창산식소유) | crop 벽 따라 미끄러짐의 단일 규칙 적용 — 원본 끝 포화는 crop 창 산식이 맡는다 | §19.3 의 허용 영역에 crop 전용 제약이 없고 crop 도 같은 절차로 풀리는 근거(ADR-0169 의 crop 세 갈래 부분 대체) · §19.5 뒤처짐 서술의 크기와 벽 이탈 조건 |
| [ADR-0168](/Docs/Decisions/ADR-0168-배치판정입력의잉크경계와선폭반영) | 배치 판정 입력의 잉크 경계와 선 폭 반영 | §19 의 판정 입력이 표시 rect 가 아니라 잉크 경계(`inkBoundsEmu`)인 근거 — 산식은 사각형만 받아 그대로다 |

---

## 19. element 배치 경계 산식 (`ElementPagePlacement`) [계약]

도형·이미지는 잉크 경계(회전·이동이 반영된 축 정렬 경계 상자를 선 잉크 돌출량만큼 넓힌 경계 — [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) §3.9 `inkBoundsEmu`)가 owner 페이지 사각형(`pageSettings.pageSize.toRectEMU()` — committed 렌더의 element clip 과 같은 사각형) 안에 머문다([Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) §5.2 I-P6). 그 판정·집행 산식은 `domain/layout` 의 순수 object `ElementPagePlacement` 하나가 소유한다 — 조작 · 스타일 변경 커밋(`ElementTransformController`)과 도형 그리기 확정 · 용지 변경 명령(둘 다 `translatedIntoPage` 경유) · 이미지 삽입 배치(`ImagePlacement.place` — §19.1 만 쓴다, [Image Spec](/Docs/Specs/image/docunote-image-spec) §12.2)가 이 절의 함수만 부르며, 도형·이미지를 페이지에 놓는 다른 경로도 경계 산식을 따로 두지 않고 이 함수들을 쓴다. 이 object 는 사각형(과 사각형을 내는 함수)만 받는다 — 어떤 경계를 넘길지는 호출측이 정하며 배치 경로는 모두 잉크 경계를 넘긴다(§19.1 의 파라미터 `visible` 도 이 판정 경계를 받는다). 사각형은 모두 같은 owner 페이지 기준 page-local EMU 이며, 페이지 밖 좌표(음수 포함)를 그대로 받는다.

### 19.1 `translationInto(visible, page): PointEMU` [계약]

`visible` 을 `page` 안으로 넣는 **최소 평행 이동**을 축별로 독립 산출한다. 두 축 모두 들어 있으면 `(0, 0)`(항등)이다.

- 그 축의 폭(높이)이 페이지 이하 — 왼쪽(위)으로 넘쳤으면 왼쪽(위) 변에, 오른쪽(아래)으로 넘쳤으면 오른쪽(아래) 변에 맞춘다. 넘친 축만 움직이고 다른 축은 0 이다.
- 그 축의 폭이 페이지보다 크다 — 페이지를 **덮는** 범위, 즉 `visible.left ∈ [page.right − visible.width, page.left]`(세로 동형)로 맞춘다. 가장자리 안쪽으로 빈틈이 생기는 위치로는 옮기지 않는다.

### 19.2 `overflowNotIncreased(candidate, reference, page): Boolean` [계약]

네 변 각각 "그 변 밖으로 넘어간 양"(넘지 않았으면 0)을 구해, 네 변 모두 `candidate ≤ reference` 이면 참이다. `reference` 가 페이지 안이면 "candidate 가 페이지 안" 과 같다. `reference` 가 이미 페이지 밖이면 더 넘치지만 않으면 참이다 — 이미 넘친 element 를 줄이는 리사이즈·crop 을 막지 않기 위한 판정이며, 줄인 결과가 여전히 밖이면 커밋 시점의 `translationInto` 가 들인다([Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §30).

### 19.3 `wallSlideDelta(dx, dy, reference, page, boundsAt, previous): WallSlide` [계약]

리사이즈·crop 핸들 한 프레임의 벽 따라 미끄러짐이다([Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §30.3). 포인터 누적 변위 `(dx, dy)` 로 만든 후보(`boundsAt(dx, dy)` — 변위 → 후보의 판정 경계, 원점은 grab 시점 기하)가 `overflowNotIncreased(…, reference, page)` 를 어기면, **벽 쪽으로 미는 성분만 멈추고 다른 성분은 포인터 값을 그대로 쓰는** 변위를 돌려준다. 허용 영역은 네 변 각각 "그 변이 `max(벽, grab 시점 값)`(위·왼쪽은 min)을 넘지 않는다" 이며 `overflowNotIncreased` 와 같은 집합이다 — crop 에도 추가 제약이 없다(원본 끝 포화는 `boundsAt` 이 내는 crop 창이 이미 반영한다). `previous` 는 같은 조작의 직전 프레임 결과(첫 프레임이면 null)이고, 호출측은 결과를 보관했다가 다음 프레임에 넘기며 조작이 끝나면 버린다.

- **그대로** — 포인터 변위가 허용이면 그대로 돌려준다(`FREE`).
- **주 제약 · 멈출 성분** — 주 제약은 넘친 페이지 변 가운데 초과량이 가장 큰 변이다. 멈출 성분은 주 제약의 초과량이 포인터 x · y 에 더 민감한 성분이고, 민감도가 1% 안으로 같으면 그 변의 축(좌·우 변 → x, 위·아래 변 → y)이다. 벽에 닿은 뒤 접촉이 이어지는 동안(직전 결과가 성분을 멈춘 결과이고 주 제약이 여전히 넘치거나, 직전이 모서리 · 이력을 이어받은 이어가기인 동안)은 주 제약과 멈출 성분을 바꾸지 않는다.
- **선 풀이** — x 를 멈추면 가로선 `y = dy`, y 를 멈추면 세로선 `x = dx` 위에서 포인터 성분에 가장 가까운 허용 값을 쓴다(§19.4). 따라가는 성분은 정확히 포인터 값이다. 선 끝 바로 바깥(1 EMU)에서 주 제약이 넘쳤으면 그 끝점이 결과다(`REDUCE_X` · `REDUCE_Y`) — 도형이 납작해져 뒤집힌 뒤 같은 변을 다른 꼭짓점이 결정해도 같은 제약이므로 풀이가 이어진다.
- **모서리** — 선이 비었거나 끝점이 주 제약이 아닌 페이지 변에 막혔으면, 멈춘 성분은 그대로 두고 따라가는 좌표를 직전 결과(허용일 때 — 직전이 없거나 허용이 아니면 grab 원점)에서 포인터 쪽으로 보폭을 두 배씩 늘리며 옮겨 선이 유효한 가장 가까운 전환점을 찾고, 그 앞까지 좁힌 선의 끝점을 쓴다(`CORNER`) — 끝점이 다른 페이지 변에 막혀 있었으면 두 제약에 모두 닿은 모양이고, 선이 비어 있었으면 멈춘 성분을 어떻게 줄여도 주 제약 안에 들 수 없게 되기 직전의 모양(끄는 꼭짓점 자신이 벽에 닿은 모양 등)이다. 포인터가 안쪽으로 돌아오면 다시 따라간다.
- **이어가기** — 접촉 중인데 멈출 성분이 달라졌거나 시작 좌표의 선이 유효하지 않으면, 직전 결과(허용)에서 포인터로 가는 선분 위 가장 먼 허용점을 쓴다. 직전이 없거나 허용이 아니면 grab 원점에서, 원점도 허용이 아니면 원점이다(`HOLD` — 레거시 scale 이미지 리사이즈의 첫 프레임 등, 놓는 순간의 `translationInto` 가 들인다). 직전의 주 제약 · 멈춘 성분을 이어받는다.
- **이동 한도** — 위 결과가 직전 결과에서 포인터 이동의 2배보다 멀면 §19.5 로 그 거리까지만 간다.
- 반환 변위의 후보는 허용이다(엄격 판정 — 예외는 이어가기의 원점과 §19.5 의 직전 비허용뿐). 판정에 허용 오차를 두지 않으며, 회전 산술의 절사 잡음은 멈춘 성분의 수 EMU 로만 나타난다.
- 결과는 grab 시점 기하 · 포인터 변위 · 직전 결과의 함수다 — **드래그 경로에 의존한다**. 입출력은 정수 EMU 이고, 선 탐색 · 민감도 · 이동 한도만 내부에서 부동소수를 쓴 뒤 정수 변위를 실제 경계로 판정한다.

`WallSlide(delta, mode, axis, primary, pointer)` 는 이 함수의 결과 값이다 — `delta` 쓸 변위, `mode`(`FREE` · `REDUCE_X` · `REDUCE_Y` · `CORNER` · `HOLD`), `axis` 멈춘 성분(`X` · `Y`, 접촉 경로에서만), `primary` 주 제약 변 번호(0 왼쪽 · 1 위 · 2 오른쪽 · 3 아래, `axis` 와 같은 조건), `pointer` 이 프레임의 포인터 변위(다음 프레임 이동 한도의 기준).

탐색 폭 · 모서리 보폭 · 민감도 할선 폭 등 상수는 코드 KDoc 이, 한 프레임의 경계 함수 호출 수 상한은 단위 테스트가 정본이다.

### 19.4 `solveAxisLine(target, hint, excessAt): Long?` [계약]

한 축 위의 허용 매개변수 가운데 `target` 에 가장 가까운 값이다 — §19.3 선 풀이의 원형. `excessAt` 은 매개변수 → 초과량(0 이하면 허용)이며, 허용 집합이 한 구간이고 초과량이 그 밖으로 단조라고 가정한다. 먼저 허용점 하나를 찾는다 — `hint` 가 허용이면 그것, 아니면 `target` 둘레 탐색으로 만난 첫 허용점이며, 찾지 못하면 null 이다. 허용점이 있으면 `target` 이 허용일 때 `target` 그대로, 아니면 그 허용점에서 `target` 쪽으로 1 까지 이분한 가장 먼 허용 값을 낸다.

### 19.5 `limitMove(previous, rule, allowed): WallSlide` [계약]

이동 한도다. `rule` 의 변위가 `previous` 변위에서 포인터 이동(두 결과의 `pointer` 사이 거리)의 2배보다 멀면, 직전 변위에서 그 거리만큼 떨어진 점까지의 선분 위 가장 먼 허용점(`allowed`)으로 바꾼다(직전이 허용이 아니면 그 점 그대로). 모드 · 주 제약 · 멈춘 성분은 `rule` 의 것을 둔다. `previous` 가 null 이면 그대로다.

한도가 걸린 동안 표시 결과는 규칙 결과보다 뒤처지고, 포인터가 멈추면 그 자리에 머문다. 뒤처진 동안 표시 결과는 규칙 결과 쪽으로 움직이므로, 따라가는 성분도 그 사이 손가락이 움직인 방향과 반대로 갈 수 있다. 한도는 드문 전환(벽과 거의 나란한 도형에서 접촉 도중 벽을 누르는 꼭짓점이 바뀜 · 이어가기에서 규칙 결과로 돌아옴 · 벽에 딱 붙은 변의 절사 잡음이 선 위 허용 집합을 조각냄 등)에서 걸리며, 그런 조작(무작위 조작 약 0.1~0.6%)에서 손을 떼면 최대 약 5cm 뒤처진 모양으로 확정될 수 있다. 벽 쪽으로 끄는 동안에는 뒤처진 모양도 벽에 닿아 있지만, 손가락이 안쪽으로 돌아오는 도중에 놓으면 벽에서 떨어진 채 확정될 수 있다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/layout/ElementPagePlacement.kt:translationInto` · `app/src/main/java/com/starpiece/docunote/domain/layout/ElementPagePlacement.kt:overflowNotIncreased` · `app/src/main/java/com/starpiece/docunote/domain/layout/ElementPagePlacement.kt:wallSlideDelta` · `app/src/main/java/com/starpiece/docunote/domain/layout/ElementPagePlacement.kt:solveAxisLine` · `app/src/main/java/com/starpiece/docunote/domain/layout/ElementPagePlacement.kt:limitMove` · `app/src/main/java/com/starpiece/docunote/domain/layout/WallSlide.kt:WallSlide`

관련 ADR: [ADR-0162](/Docs/Decisions/ADR-0162-도형이미지배치경계의owner페이지사각형한정과포인터기준페이지전환) · [ADR-0169](/Docs/Decisions/ADR-0169-리사이즈crop벽따라미끄러짐의축기준1D풀이와튐없음보장)(§19.3 ~ §19.5) · [ADR-0171](/Docs/Decisions/ADR-0171-crop벽따라미끄러짐의단일규칙적용과원본끝포화의창산식소유)(§19.3 허용 영역 · §19.5 뒤처짐) · [ADR-0168](/Docs/Decisions/ADR-0168-배치판정입력의잉크경계와선폭반영)(판정 입력 = 잉크 경계)(§18).

---

**문서 종료**
