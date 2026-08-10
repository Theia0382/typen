# Docunote LayoutEngine Specification v0.1

## 메타데이터

| 항목 | 내용 |
|------|------|
| Version | 0.1 |
| Date | 2026-05-02 |
| Status | Draft (Page-First 채택, DOCUNOTE-144) |
| Editor | design-architect (Claude) |
| Scope | LayoutEngine 동적 알고리즘 (Layout 계산 / EphemeralPage 자동 생성·소멸 / Reflow / 격상 atomicity / Hit Test / 캐싱) |
| Related Issues | DOCUNOTE-144 |
| Related Specs | [Domain Model v0.1](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.1) |

---

## 1. Overview

### 1.1 목적

Docunote 의 **LayoutEngine 동적 알고리즘**을 정의합니다. 본 명세는 [Domain Model v0.1](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.1) 의 정적 구조 위에서 LayoutEngine 이 책임지는 동작 — Layout 계산, EphemeralPage 자동 생성·소멸, Reflow, 격상 (Promotion) atomicity, Hit Test, 캐싱 정책 — 을 다룹니다.

본 명세는 LayoutEngine 의 알고리즘과 인터페이스 시그니처에 한정합니다. 다음은 별도 명세 영역입니다 (§13 참조).

- Domain Model 정적 구조 (클래스 / invariant) — [Domain Model v0.1](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.1)
- Editor 호출 패턴 (격상 트리거 detection 시점, cursor / selection 보존 호출 흐름)
- RenderingPipeline 합성 알고리즘
- `.dnote` 직렬화 형식
- 테스트 전략

### 1.2 책임 범위

LayoutEngine 은 Domain Model 의 정적 구조 위에서 다음 동적 동작을 책임집니다.

| 책임 | 설명 |
|------|------|
| **A. Layout 계산** | TextFlow 의 paragraph / run 단위 line layout, baseline, bounds 산출 |
| **B. 자동 생성 (Auto-Creation)** | PermanentPage boundary 초과 시 EphemeralPage 연쇄 생성 |
| **C. 자동 소멸 (Auto-Disposal)** | EphemeralPage 의 `flowRange` 가 빈 범위로 수렴 시 자동 제거 |
| **D. Reflow** | TextFlow.paragraphs 변경 시 PermanentPage 와 자식 EphemeralPage 들의 layout / `flowRange` 갱신 |
| **E. 격상 (Promotion) atomicity** | EphemeralPage → PermanentPage 6-step transaction 실행 |
| **F. Hit Test** | (PageId, PointEMU) → (paragraph, run, charOffset) 또는 (PageElement) 매핑 |
| **G. cursor / selection 위치 query** | Editor 가 (paragraphId, charOffset) 으로 실 좌표 조회 |
| **H. PermanentPage 사이의 흐름 격리** | 한 PermanentPage 의 reflow 가 다른 PermanentPage 의 layout 호출 안 함 |
| **I. 캐싱** | Paragraph.bounds / Run baseline / Page boundary metric 캐시 + 무효화 |

### 1.3 핵심 설계 원칙

- **Domain Layer 순수성**: LayoutEngine 인터페이스 + 구현체 모두 Domain Layer 위치. `android.graphics.*` 등 플랫폼 타입에 의존하지 않음. 자체 `RectEMU` / `PointEMU` 만 사용.
- **텍스트 측정 추상화**: 텍스트 폭 / 높이 / line-break 위치 측정은 `ITextMeasurement` 인터페이스로 위임. Presentation Layer 가 Android Paint 기반으로 구현.
- **EMU 단위**: 모든 좌표 / 기하 / 측정 값은 EMU. 변환 상수 SSoT 는 `domain/layout/CoordinateSystem`.
- **PermanentPage 별 격리**: 한 PermanentPage 의 reflow 는 자기 흐름과 자식 EphemeralPage 들로만 cascading. 다른 PermanentPage 에 영향 0.
- **연쇄 (cascading) 알고리즘**: 자동 생성 / 자동 소멸 / reflow 모두 boundary 수렴 시까지 자기 자식 chain 안에서 반복.
- **격상 atomicity**: 6-step 격상은 단일 트랜잭션. 부분 적용 시 invariant 위반 → 실패 처리.
- **인스턴스 교체 (immutable replace)**: 모델 객체는 immutable 로 가정. LayoutEngine 의 mutation 결과는 새 인스턴스로 표현되어 Document 의 새 인스턴스로 교체.

### 1.4 좌표계 / 단위

[Domain Model v0.1 §1.4](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.1) 와 일치합니다.

| 항목 | 단위 | 비고 |
|------|------|------|
| Page-local 좌표 원점 | EMU | Page 좌상단 = `(0, 0)` |
| TextBlock-local 좌표 원점 | EMU | PermanentPage 의 contentArea 좌상단 = `(0, 0)` |
| `contentArea` | RectEMU | `(margins.left, margins.top, pageSize.width - margins.right, pageSize.height - margins.bottom)` |
| `Paragraph.bounds` (cached) | EMU (TextBlock-local) | LayoutEngine 캐시 영역 |
| `Run` baseline (cached) | EMU (TextBlock-local) | LayoutEngine 캐시 영역 |
| 변환 상수 SSoT | `domain/layout/CoordinateSystem` | `EMU_PER_INCH = 914,400`, `EMU_PER_PT = 12,700`, `EMU_PER_CM = 360,000` |

LayoutEngine 자체는 EMU 만 다룹니다. 픽셀 변환 (DPI 적용) 은 Renderer 호출 측 책임이며, LayoutEngine 은 EMU 결과만 제공합니다.

---

## 2. 의존 인터페이스

### 2.1 ITextMeasurement (텍스트 측정 abstraction)

LayoutEngine 은 텍스트 폭 / 높이 / line-break 위치 측정을 `ITextMeasurement` 인터페이스로 위임합니다. Presentation Layer 가 Android Paint 기반으로 구현 (`AndroidTextMeasurement`), 테스트 시 Mock 구현 사용.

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

### 2.2 Domain Model 입력

LayoutEngine 은 [Domain Model v0.1](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.1) 의 다음 클래스를 입력으로 받습니다.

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

LayoutEngine 의 **출력**은 새 `Document` 인스턴스 (Page 추가 / 제거 / 격상 결과) + `LayoutResult` 캐시 (Paragraph.bounds / Run baseline / Page boundary metric, §10) 입니다.

---

## 3. Layout 계산 (TextFlow → Page Layout)

### 3.1 contentArea 산출

각 PermanentPage `P` 의 텍스트 콘텐츠가 들어갈 `contentArea` 는 `pageSettings` 로부터 다음과 같이 산출합니다.

```
contentArea.x       = pageSettings.margins.left
contentArea.y       = pageSettings.margins.top
contentArea.width   = pageSettings.pageSize.widthEmu  - margins.left - margins.right
contentArea.height  = pageSettings.pageSize.heightEmu - margins.top  - margins.bottom
```

EphemeralPage `E` 의 contentArea 는 `E.pageSettings` 가 부모 PermanentPage 의 사본 (I-EP2) 이므로 동일 산출 공식을 사용합니다. EphemeralPage 의 contentArea 는 부모 흐름의 viewport 가 차지하는 boundary 이며 (§4 참조), 자기 흐름은 보유하지 않습니다.

### 3.2 Paragraph layout 알고리즘

`P.flow.paragraphs` 의 각 paragraph 를 contentArea 안에 순차 배치합니다.

#### 3.2.1 Line break

paragraph 의 `runs: List<Run>` 를 왼쪽 → 오른쪽으로 순회하며 contentArea.width 를 초과하지 않는 line 단위로 분할합니다.

**의사코드**:

```
fun calculateLineLayout(paragraph: Paragraph, contentWidthEmu: Long): ParagraphLineLayout
    val lines = mutableListOf<LineInfo>()
    var currentSegments = mutableListOf<LineSegment>()
    var currentLineWidthEmu = 0L
    var firstLineIndentEmu = paragraph.format.firstLineIndentEmu

    for (run in paragraph.runs)
        var pos = 0
        while pos < run.text.length
            val effectiveMaxWidth = contentWidthEmu - currentLineWidthEmu
                                    - (if currentSegments.isEmpty()) firstLineIndentEmu else 0
            val takenChars = textMeasurement.breakText(
                run.format, run.text, pos, run.text.length, effectiveMaxWidth)

            if takenChars == 0 and currentSegments.isNotEmpty()
                // 현재 line 에 더 들어갈 공간 없음 → flush
                lines.add(buildLineInfo(currentSegments, lines.size))
                currentSegments.clear()
                currentLineWidthEmu = 0
                firstLineIndentEmu = 0  // 첫 줄 이후 indent 0
                continue  // 같은 pos 다시 시도

            val segWidthEmu = textMeasurement.measureTextWidth(
                run.format, run.text, pos, pos + takenChars)
            currentSegments.add(LineSegment(run, pos, pos + takenChars, segWidthEmu))
            currentLineWidthEmu += segWidthEmu
            pos += takenChars

            if takenChars < run.text.length - pos + takenChars
                // run 도중 line break → 현 line flush
                lines.add(buildLineInfo(currentSegments, lines.size))
                currentSegments.clear()
                currentLineWidthEmu = 0
                firstLineIndentEmu = 0

    if currentSegments.isNotEmpty()
        lines.add(buildLineInfo(currentSegments, lines.size))

    val totalHeight = lines.sumOf { it.lineHeight }
    return ParagraphLineLayout(paragraph.id, lines, totalHeight)
```

`buildLineInfo` 는 segment 들의 max(`getTextHeight(format)`) + `paragraph.format.lineSpacingEmu` 를 적용해 `lineHeight` 산출, max(`getBaselineOffset(format)`) 으로 `baselineOffset` 산출, segment 폭 합계로 `width` 산출.

빈 paragraph (`runs.isEmpty() || runs.all { it.text.isEmpty() }`) 는 단일 line 으로 표현되며, lineHeight 는 paragraph.format 의 default font 의 텍스트 높이 + lineSpacing 으로 산출합니다.

#### 3.2.2 Alignment / lineSpacing / indent 적용

- **alignment**: line 의 `width` 와 contentArea.width 의 차이를 기준으로 line 의 시작 X 를 산출합니다.
  - `LEFT`: `x = 0`
  - `CENTER`: `x = (contentArea.width - line.width) / 2`
  - `RIGHT`: `x = contentArea.width - line.width`
  - `JUSTIFY`: line 의 segment 사이 word-spacing 을 균등 분배 (마지막 line 은 `LEFT` 처리)
- **lineSpacing**: `paragraph.format.lineSpacingEmu` 를 lineHeight 에 가산. `lineHeight = baseHeight + lineSpacingEmu` (단순 가산 모델).
- **firstLineIndent**: 첫 line 의 시작 X 에 `paragraph.format.firstLineIndentEmu` 만큼 우측 이동.
- **paragraph spacing**: `paragraph.format.spaceBeforeEmu` 와 `spaceAfterEmu` 를 paragraph.bounds 의 top / bottom 에 가산.

#### 3.2.3 Run baseline / glyph bounds 계산

각 line 의 baseline = line.top + line.baselineOffset (TextBlock-local EMU). Run 의 glyph bounds 는 segment 단위로 (line.x + segment 누적 width, line.top, segWidthEmu, lineHeight) 형태로 캐시합니다 (§10.2).

cursor 좌표 query 시 (§8) baseline 은 caret rendering 의 anchor 점이 됩니다.

### 3.3 Paragraph.bounds 산출 (TextBlock-local EMU)

paragraph 의 bounds 는 모든 line 을 포함하는 직사각형으로 산출합니다.

```
bounds.x      = 0
bounds.y      = paragraphTopOffsetEmu  // 이전 paragraph 들의 totalHeight + spaceBeforeEmu 합산
bounds.width  = contentArea.width
bounds.height = paragraph.format.spaceBeforeEmu + lineLayout.totalHeight + paragraph.format.spaceAfterEmu
```

`paragraphTopOffsetEmu` 는 PermanentPage 의 첫 paragraph 부터 누적 합산한 값이며, contentArea.y 에 의존하지 않는 TextBlock-local 좌표입니다 (Page-local 좌표는 `contentArea.y + bounds.y` 로 산출).

### 3.4 boundary 초과 검출

PermanentPage `P` 의 contentArea.height 안에 들어가는 paragraph 의 마지막 인덱스를 `lastFitParaIndex` 라 하면:

```
fun computeFitRange(P: PermanentPage): Int  // returns lastFitParaIndex (exclusive)
    val contentArea = computeContentArea(P.pageSettings)
    var accumulatedHeight = 0L
    for (i in P.flow.paragraphs.indices)
        val paragraphLineLayout = getOrComputeLineLayout(
            P.flow.paragraphs[i], contentArea.width)
        val paraHeight = P.flow.paragraphs[i].format.spaceBeforeEmu +
                         paragraphLineLayout.totalHeight +
                         P.flow.paragraphs[i].format.spaceAfterEmu
        if accumulatedHeight + paraHeight > contentArea.height
            return i  // 첫 초과 paragraph 인덱스 = exclusive boundary
        accumulatedHeight += paraHeight
    return P.flow.paragraphs.size  // 모두 fit
```

`lastFitParaIndex < P.flow.paragraphs.size` 이면 boundary 초과 — §4 의 자동 생성 트리거.

**v0.1 정책**: paragraph 단위 분할만 고려합니다 (line 단위 page split 미지원 — paragraph 가 통째로 다음 page 로 이동). line 단위 page split 은 Phase 3 이후 별도 명세 영역.

---

## 4. EphemeralPage 자동 생성 (Auto-Creation)

### 4.1 트리거 조건

PermanentPage `P` 의 `flow.paragraphs` 가 contentArea.height 를 초과하면 (`computeFitRange(P) < P.flow.paragraphs.size`) 자동 생성 알고리즘 발동.

발동 시점: §6 의 Reflow 안에서 호출됩니다. 직접 호출 진입점은 `LayoutEngine.applyTextFlowChange()` (§11.1).

### 4.2 알고리즘 (단계별)

**의사코드**:

```
fun autoCreateForPermanentPage(
    document: Document, P: PermanentPage
): Document
    val contentArea = computeContentArea(P.pageSettings)
    val lastFit = computeFitRange(P)

    if lastFit == P.flow.paragraphs.size
        return document  // boundary 만족, 자식 Ephemeral 변동도 없음 (§5 별도 처리)

    // 1. 자식 chain 처리: 부모 P 의 paragraph [lastFit, end) 를 자식 Ephemeral 들에 분배
    var remainingStart = lastFit
    val remainingEnd = P.flow.paragraphs.size
    val childIds = P.ephemeralPageIds.toMutableList()
    val updatedDocument = document.toBuilder()

    var i = 0
    while remainingStart < remainingEnd
        val child: EphemeralPage = if i < childIds.size
            updatedDocument.getPage(childIds[i]) as EphemeralPage
        else
            // 새 EphemeralPage 생성
            val newId = PageId.generate()
            val newE = EphemeralPage(
                id = newId,
                pageSettings = P.pageSettings,         // 부모 사본 (I-EP2)
                overlays = emptyList(),                 // I-EP1
                flowRange = FlowRange(remainingStart, remainingStart)  // placeholder
            )
            childIds.add(newId)
            updatedDocument.insertPageAfter(P.id, newE, atIndex = i)
            newE

        // 자식 boundary 안에 들어가는 paragraph 범위 산출
        val childContentArea = computeContentArea(child.pageSettings)
        val childLastFit = computeFitRangeForViewport(
            P.flow.paragraphs, remainingStart, remainingEnd, childContentArea)

        val newFlowRange = FlowRange(remainingStart, childLastFit)
        if child.flowRange != newFlowRange
            updatedDocument.replacePage(child.id, child.copy(flowRange = newFlowRange))

        remainingStart = childLastFit
        i += 1

    // 2. 잉여 자식 Ephemeral 제거 (§5 자동 소멸 호출)
    while i < childIds.size
        val orphanId = childIds.removeAt(i)
        updatedDocument.removePage(orphanId)

    // 3. P 의 ephemeralPageIds 갱신
    updatedDocument.replacePage(P.id, P.copy(ephemeralPageIds = childIds))

    return updatedDocument.build()
```

`computeFitRangeForViewport(paragraphs, start, end, contentArea)` 는 §3.4 와 동일 공식을 viewport 범위에 한정 적용합니다.

### 4.3 cascading 생성 (boundary 초과 해소까지)

§4.2 의 while 루프가 cascading 을 자연 표현합니다. 각 iteration 에서 자식 EphemeralPage 의 contentArea 안에 들어가지 않는 paragraph 가 있으면 다음 자식 EphemeralPage 로 이동, 그 자식도 초과하면 그 다음 자식 — 모든 paragraph 가 분배될 때까지 자식 chain 이 확장됩니다.

cascading 은 PermanentPage `P` 의 자식 chain 안에서만 발생합니다. 다른 PermanentPage 에 영향 0 (I-FP5 강제, §6.4).

### 4.4 Invariant 보장

자동 생성 알고리즘 종료 후 다음 invariant 가 모두 성립합니다.

| Invariant | 보장 방식 |
|-----------|----------|
| **I-D2** (`pages.first()` PermanentPage) | `insertPageAfter(P.id, ...)` 만 사용. PermanentPage 앞에 EphemeralPage 삽입 안 함 |
| **I-D3** (orphan 금지) | 새 EphemeralPage 는 즉시 `P.ephemeralPageIds` 에 추가 |
| **I-D4** (sequence 일치) | `insertPageAfter(P.id, atIndex = i)` 가 자식 sequence 인덱스와 `Document.pages` 위치를 같이 갱신 |
| **I-PP4** (자식 flowRange 정렬, 겹침/gap 없음) | `remainingStart` → `childLastFit` 의 단조 증가 + `newFlowRange = (remainingStart, childLastFit)` 의 인접 결합 |
| **I-EP1** (EphemeralPage overlays empty) | 새 EphemeralPage 는 `overlays = emptyList()` 로 생성 |
| **I-EP2** (pageSettings 부모 사본) | `pageSettings = P.pageSettings` 로 생성 |
| **I-EP3** (`startParaIndex <= endParaIndex`) | `remainingStart <= childLastFit` 로 산출 |
| **I-EP4** (`endParaIndex <= P.flow.paragraphs.size`) | `childLastFit <= remainingEnd <= P.flow.paragraphs.size` 로 보장 |

---

## 5. EphemeralPage 자동 소멸 (Auto-Disposal)

### 5.1 트리거 조건

EphemeralPage `E` 의 `flowRange.startParaIndex == flowRange.endParaIndex` (빈 범위) 가 되면 자동 제거 트리거 발동.

발동 시점: §6 의 Reflow 안에서 텍스트가 줄어들어 자식들의 flowRange 가 부모 / 이전 자식들로 흡수된 결과 마지막 자식들이 빈 범위로 수렴할 때.

### 5.2 알고리즘 (단계별)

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
        if child.flowRange.startParaIndex == child.flowRange.endParaIndex
            updatedDocument.removePage(childId)
            iter.remove()

    if updatedChildIds != P.ephemeralPageIds
        updatedDocument.replacePage(P.id, P.copy(ephemeralPageIds = updatedChildIds))

    return updatedDocument.build()
```

**v0.1 정책**: 자동 소멸은 **trailing empty 만 제거**하지 않고, **모든 위치의 빈 EphemeralPage 를 제거**합니다 (I-PP4 의 gap 없음 invariant 와 결합되어, 빈 자식이 중간에 존재하는 상태는 reflow 중간 단계에서만 발생할 수 있는 일시적 상태이며, autoDispose 호출 시점에는 이미 자식들의 flowRange 가 인접 상태로 수렴되어 있어야 함).

### 5.3 cascading 소멸

§4.2 의 자동 생성 알고리즘 안에서 잉여 자식 (분배할 paragraph 가 더 이상 없는 자식) 을 명시적으로 제거하는 단계가 cascading 소멸의 일부입니다. §5.2 는 그 후 cleanup 단계로, reflow 진행 중 빈 범위로 수렴한 자식이 §4.2 의 잉여 정리 단계에서 누락되지 않도록 하는 안전망입니다.

### 5.4 Invariant 보장

자동 소멸 종료 후 다음 invariant 가 성립합니다.

| Invariant | 보장 방식 |
|-----------|----------|
| **I-D3** (orphan 금지) | 자식 제거 시 `P.ephemeralPageIds` 에서 동시에 제거 |
| **I-D4** (sequence 일치) | `Document.pages` 에서도 동시에 제거 |
| **I-PP3** (paragraph cover) | 빈 범위 자식 제거는 cover 합집합에 영향 0 (빈 범위는 cover 0) |
| **I-PP4** (gap 없음) | reflow 가 인접 자식들의 flowRange 를 인접 결합으로 수렴시킨 후 호출하는 것이 전제. autoDispose 자체는 인접성 검증을 별도 수행하지 않음 |

---

## 6. Reflow

### 6.1 입력 (TextFlow 변경 이벤트)

Editor 가 다음 변경 발생 시 LayoutEngine 에 reflow 요청:

| 변경 | 의미 |
|------|------|
| **Paragraph 추가** | `P.flow.paragraphs` 에 새 paragraph 삽입 (특정 인덱스) |
| **Paragraph 삭제** | `P.flow.paragraphs` 에서 paragraph 제거 |
| **Paragraph 수정** | paragraph 의 `runs` / `format` 변경 (텍스트 입력 / 서식 변경) |
| **PageSettings 변경** | `P.pageSettings` 변경 (페이지 크기 / 여백 변경) |

### 6.2 알고리즘 (paragraph 추가 / 삭제 / 수정)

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

    // 4. P 와 자식 Ephemeral 들의 boundary metric 캐시 갱신 (§10.3)
    refreshBoundaryMetricCache(updatedDocument, P.id)

    return updatedDocument
```

**Step 1** 은 변경된 paragraph 의 line layout (line break / line height) 만 다시 계산하도록 캐시를 무효화합니다 (§10.1). 변경되지 않은 paragraph 의 line layout 은 재사용됩니다.

**Step 2** 는 §4.2 의 자동 생성 / 재분배 알고리즘을 호출합니다. paragraph 추가로 boundary 초과 시 자식 EphemeralPage 가 새로 생성되거나 기존 자식의 `flowRange` 가 확장됩니다. paragraph 삭제로 boundary 여유 발생 시 다음 자식의 paragraph 가 흡수되어 자식의 `flowRange` 가 축소되거나 빈 범위로 수렴합니다.

**Step 3** 은 빈 범위로 수렴한 자식을 제거합니다.

**Step 4** 는 §10.3 의 boundary metric 캐시를 갱신합니다.

### 6.3 Cascading reflow (PermanentPage + 자식 Ephemeral 들)

§4.2 의 while 루프가 자식 chain 을 순회하면서 `remainingStart` 의 단조 증가로 paragraph 분배를 자연 cascading 합니다. 텍스트 추가 시 마지막 자식이 boundary 초과하면 새 자식 생성, 텍스트 삭제 시 앞쪽 자식이 paragraph 흡수하면 뒤쪽 자식의 flowRange 축소 → cascading 소멸.

### 6.4 PermanentPage 사이의 흐름 격리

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

`reflowPermanentPage` 는 호출된 `P` 의 자기 흐름과 자식 chain 만 처리합니다. 다른 PermanentPage 의 페이지 상수 (`Document.pages` 안에서의 절대 위치) 는 변동되지 않습니다 (§4.2 의 `insertPageAfter(P.id, ...)` 가 `P` 직후 영역 안에서만 동작).

---

## 7. 격상 (Promotion)

### 7.1 트리거 (Editor 호출)

EphemeralPage `E` 의 `overlays` 에 비텍스트 PageElement (`StrokeElement` / `ShapeElement` / `ImageElement` / `TextBoxElement` / `MathFormulaElement`) 가 추가되려는 시점에 Editor 가 `LayoutEngine.promote(documentId, E.id, newOverlay)` 호출.

LayoutEngine 은 격상을 atomic transaction 으로 실행합니다. 격상 전 `E.overlays.isEmpty()` (I-EP1) 이며, 격상 후 새 PermanentPage `E'` 의 `overlays` 에 `newOverlay` 가 포함됩니다.

### 7.2 atomic 알고리즘 (6-step)

[Domain Model v0.1 §4.2](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.1) 의 6-step 모델 의미를 다음과 같이 atomic 으로 실행합니다.

**의사코드**:

```
fun promote(
    document: Document, ephemeralId: PageId, newOverlay: PageElement
): Document  // throws PromotionFailureException
    //  Pre-condition 검증
    val E = document.getPage(ephemeralId) as? EphemeralPage
        ?: throw PromotionFailureException("Page $ephemeralId is not EphemeralPage")
    require(E.overlays.isEmpty()) { "I-EP1 violation pre-promotion" }
    val P = document.findParentPermanentPage(ephemeralId)
        ?: throw PromotionFailureException("Orphan EphemeralPage $ephemeralId")

    val transaction = document.beginTransaction()
    try
        // Step 1: paragraph 추출
        val extractedParas = P.flow.paragraphs.subList(
            E.flowRange.startParaIndex, E.flowRange.endParaIndex).toList()

        // Step 2: 자식 식별 + flowRange 평행 이동 변환
        val eIndexInP = P.ephemeralPageIds.indexOf(E.id)
        val followingChildIds = P.ephemeralPageIds.subList(
            eIndexInP + 1, P.ephemeralPageIds.size).toList()
        val translatedChildren = followingChildIds.map { childId ->
            val child = document.getPage(childId) as EphemeralPage
            val newRange = FlowRange(
                child.flowRange.startParaIndex - E.flowRange.startParaIndex,
                child.flowRange.endParaIndex   - E.flowRange.startParaIndex)
            childId to newRange
        }

        // Step 3: 새 PermanentPage E' 생성
        val ePrime = PermanentPage(
            id = E.id,                                   // I-FP3 PageId 승계
            pageSettings = E.pageSettings,               // I-FP4 snapshot
            flow = TextFlow(extractedParas),
            ephemeralPageIds = followingChildIds,
            overlays = E.overlays + newOverlay)          // 격상 트리거 element 포함

        // Step 4: 자식 이동 (E' 의 자식으로 flowRange 갱신)
        for ((childId, newRange) in translatedChildren)
            val child = document.getPage(childId) as EphemeralPage
            transaction.replacePage(childId, child.copy(flowRange = newRange))

        // Step 5: 부모 P 갱신
        val updatedP = P.copy(
            flow = TextFlow(P.flow.paragraphs.subList(0, E.flowRange.startParaIndex).toList()),
            ephemeralPageIds = P.ephemeralPageIds.subList(0, eIndexInP).toList())
        transaction.replacePage(P.id, updatedP)

        // Step 6: Document 갱신 (E 인스턴스 → E' 인스턴스 교체)
        transaction.replacePage(E.id, ePrime)

        // Pre-commit invariant 검증
        val staged = transaction.preview()
        validatePromotionInvariants(staged, ePrime, updatedP, translatedChildren)

        transaction.commit()
    catch (e: Exception)
        transaction.rollback()
        throw PromotionFailureException("Atomic promotion failed", e)

    // Step 7 (post-promotion): cascading reflow (E' 가 새 PermanentPage 로서 자기 boundary 검증)
    val committedDocument = transaction.committedSnapshot()
    return reflowPermanentPage(committedDocument, committedDocument.getPage(E.id) as PermanentPage)
```

**6-step 의미 매핑**:

| Step | 모델 의미 ([Domain Model v0.1 §4.2](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.1)) | 본 알고리즘 |
|------|---------|------------|
| 1. paragraph 추출 | `P.flow.paragraphs[E.flowRange.startParaIndex .. endParaIndex - 1]` | Step 1 |
| 2. 자식 식별 + flowRange 평행 이동 | `E` 다음 자식들의 flowRange 를 `E.flowRange.startParaIndex` 만큼 차감 | Step 2 |
| 3. 새 PermanentPage `E'` 생성 (PageId 승계) | `id = E.id`, `flow = TextFlow(추출 paragraphs)`, `pageSettings = E.pageSettings` 사본 | Step 3 |
| 4. 자식 이동 | translated child 들을 `E'` 의 `ephemeralPageIds` 로 이동 + flowRange 갱신 | Step 4 (replace) |
| 5. 부모 `P` 갱신 | `P.ephemeralPageIds` 와 `P.flow.paragraphs` 에서 `E` 와 그 이후 자식 제거 | Step 5 |
| 6. Document 갱신 | `Document.pages` 에서 `E` 인스턴스 → `E'` 인스턴스 교체 | Step 6 |

### 7.3 격상 후 cascading reflow

Step 7 (post-promotion) 에서 `reflowPermanentPage(committedDocument, E')` 를 호출합니다. `E'` 가 새 PermanentPage 로서 자기 contentArea 와 paragraph 들을 검증하며, 필요 시 새 자식 EphemeralPage 를 생성합니다 (§4). 이 cascading 은 `E'` 의 자식 chain 안에서만 발생하며, `P` 또는 다른 PermanentPage 에 영향 0.

### 7.4 실패 / 부분 적용 처리

격상은 atomic transaction 입니다. Step 1 ~ 6 중 어느 단계라도 invariant 위반 또는 예외 발생 시 `transaction.rollback()` 으로 모든 stage 변경이 폐기되고 `PromotionFailureException` 이 throw 됩니다.

**검증 항목** (Step 6 후 commit 전):

| 검증 | 실패 조건 |
|------|----------|
| I-FP1 (paragraph 인스턴스 분리) | 추출된 paragraph 가 `updatedP.flow.paragraphs` 에 잔존 |
| I-FP3 (PageId 승계) | `ePrime.id != E.id` |
| I-PP4 (자식 flowRange 정렬) | translated child 들의 flowRange 가 인접 결합 미달성 또는 음수 인덱스 |
| I-EP4 (`endParaIndex <= 부모.flow.size`) | translated child 의 endParaIndex 가 `extractedParas.size` 초과 |
| I-D4 (sequence 일치) | `Document.pages` 안 자식 위치가 `E'.ephemeralPageIds` 순서와 어긋남 |

위반 시 `validatePromotionInvariants` 가 예외를 throw 하여 catch → rollback.

`PromotionFailureException` 의 처리 정책 (Editor 가 사용자에게 표시 / 재시도 등) 은 Editor spec 영역.

---

## 8. cursor / selection 위치 보존

### 8.1 paragraph 위치 query (Editor → LayoutEngine)

LayoutEngine 은 (paragraphId, charOffset) → (PageId, RectEMU) 매핑을 expose 합니다. Editor 는 cursor 위치 변경 시 또는 reflow 직후 이 query 로 caret 의 실 화면 좌표를 갱신합니다.

**의사코드**:

```
fun resolveCaretPosition(
    document: Document, paragraphId: ParagraphId, charOffset: Int
): CaretPosition?
    //  paragraphId 가 속한 PermanentPage 찾기
    val (P, paraIndex) = document.findParagraphLocation(paragraphId)
        ?: return null
    val paragraph = P.flow.paragraphs[paraIndex]

    //  paraIndex 가 부모 P 직접 표시 영역인지, 자식 EphemeralPage viewport 인지 판정
    val displayPage: Page = if (paraIndex < computeFitRange(P)) P
                           else findChildEphemeralForParaIndex(P, paraIndex)

    //  displayPage 안에서 paragraph 의 line / column 위치 산출
    val lineLayout = getOrComputeLineLayout(paragraph, computeContentArea(displayPage.pageSettings).width)
    val (lineIndex, xOffsetEmu) = locateOffsetInLineLayout(lineLayout, charOffset)

    //  Page-local EMU rect 산출
    val contentArea = computeContentArea(displayPage.pageSettings)
    val paragraphTopInDisplayPage = computeParagraphTopOffset(displayPage, paraIndex)
    val lineTopOffset = lineLayout.getLineTopOffset(lineIndex)
    val baseline = lineLayout.lines[lineIndex].baselineOffset
    val caretRect = RectEMU(
        x = contentArea.x + xOffsetEmu,
        y = contentArea.y + paragraphTopInDisplayPage + lineTopOffset,
        width = CARET_WIDTH_EMU,
        height = lineLayout.lines[lineIndex].lineHeight)

    return CaretPosition(displayPage.id, caretRect, baseline)
```

`findChildEphemeralForParaIndex` 는 `P.ephemeralPageIds` 를 순회하면서 `child.flowRange.startParaIndex <= paraIndex < child.flowRange.endParaIndex` 인 자식 EphemeralPage 를 반환합니다 (I-PP4 가 인접 결합 보장이므로 정확히 1개 매칭).

`locateOffsetInLineLayout` 은 `ParagraphLineLayout.findLineIndexForOffset(charOffset)` 으로 line 인덱스 산출 후, line 안의 segment 들을 순회하면서 segment 의 누적 폭 + segment 안의 부분 폭 (`textMeasurement.measureTextWidth(format, text, segStart, charOffsetInSeg)`) 으로 X 좌표 산출.

### 8.2 reflow 시 cursor 의 (paragraphId, charOffset) 보존 정책

cursor 의 식별은 (paragraphId, charOffset) 으로 표현되며, paragraph 가 다른 EphemeralPage 로 이동하거나 부모 PermanentPage 와 자식 EphemeralPage 사이를 이동해도 (paragraphId, charOffset) 자체는 불변입니다 (paragraphId 는 ParagraphId 기반 — Reflow 가 paragraph 인스턴스 식별을 변경하지 않음).

reflow 후 caret 의 화면 좌표가 필요한 경우 Editor 가 `resolveCaretPosition` 을 다시 호출하여 갱신된 (PageId, RectEMU) 를 얻습니다. LayoutEngine 은 cursor 자체를 보유하지 않으며, query API 만 제공합니다.

selection 영역은 (startParagraphId, startCharOffset, endParagraphId, endCharOffset) 으로 표현되며, LayoutEngine 은 `resolveSelectionBounds` 로 한 selection 이 걸치는 모든 PageId × RectEMU 의 list 를 반환합니다 (selection 이 PermanentPage / EphemeralPage 경계를 가로지르는 경우 여러 PageId 에 걸친 다중 RectEMU 반환).

---

## 9. Hit Test

### 9.1 (PageId, PointEMU) → (paragraph, run, charOffset)

사용자 펜 / 터치 좌표가 텍스트 영역에 hit 했을 때 LayoutEngine 이 paragraph / run / char offset 매핑을 반환합니다.

**의사코드**:

```
fun hitTestText(
    document: Document, pageId: PageId, pointPageLocal: PointEMU
): TextHitResult?
    val page = document.getPage(pageId)
    val contentArea = computeContentArea(page.pageSettings)
    if not contentArea.contains(pointPageLocal)
        return null

    //  page 가 표시하는 paragraph viewport 산출
    val paragraphs: List<Paragraph>
    val paraIndexBase: Int
    if page is PermanentPage
        val lastFit = computeFitRange(page)
        paragraphs = page.flow.paragraphs.subList(0, lastFit)
        paraIndexBase = 0
    else  // EphemeralPage
        val parent = document.findParentPermanentPage(page.id)!!
        val range = (page as EphemeralPage).flowRange
        paragraphs = parent.flow.paragraphs.subList(range.startParaIndex, range.endParaIndex)
        paraIndexBase = range.startParaIndex

    //  paragraph 순회하며 Y hit 검출
    val pointInContent = PointEMU(
        x = pointPageLocal.x - contentArea.x,
        y = pointPageLocal.y - contentArea.y)

    var accumulatedY = 0L
    for ((i, paragraph) in paragraphs.withIndex())
        val lineLayout = getOrComputeLineLayout(paragraph, contentArea.width)
        val paraHeight = paragraph.format.spaceBeforeEmu +
                         lineLayout.totalHeight +
                         paragraph.format.spaceAfterEmu
        if pointInContent.y < accumulatedY + paraHeight
            //  이 paragraph 안에 hit
            val yInPara = pointInContent.y - accumulatedY - paragraph.format.spaceBeforeEmu
            val (lineIdx, segIdx, charOffset) = hitTestInLineLayout(
                lineLayout, pointInContent.x, yInPara, paragraph)
            return TextHitResult(
                paragraphId = paragraph.id,
                paragraphIndex = paraIndexBase + i,
                lineIndex = lineIdx,
                segmentIndex = segIdx,
                charOffset = charOffset)
        accumulatedY += paraHeight

    return null  // contentArea 안이지만 paragraph 영역 밖
```

`hitTestInLineLayout` 은 line 의 baselineOffset 을 기준으로 Y hit line 산출 후 line.segments 를 순회하면서 segment 의 누적 폭 안에 X 가 들어가는 segment 식별, 그 segment 안에서 `textMeasurement.breakText(...)` 로 charOffset 산출.

### 9.2 (PageId, PointEMU) → PageElement (overlays, zOrder 역순)

사용자 좌표가 자유 배치 element (`overlays`) 에 hit 했는지 검사합니다.

**의사코드**:

```
fun hitTestOverlay(
    document: Document, pageId: PageId, pointPageLocal: PointEMU
): PageElement?
    val page = document.getPage(pageId)
    val sortedOverlays = page.overlays.sortedByDescending { it.zOrder }
    for (element in sortedOverlays)
        if element.bounds.contains(pointPageLocal)
            return element
    return null
```

zOrder **역순** 정렬 (큰 zOrder = 위 = 먼저 hit) 로 가장 위에 있는 element 를 반환합니다.

LayoutEngine 의 hit test 는 element 의 단순 bounds 검사만 수행합니다. element 자체의 정밀 hit test (예: Stroke 의 path 안 hit) 는 element 별 모듈 책임 (Handwriting / Shape / Image 모듈 등). LayoutEngine 은 1차 후보 element 만 반환합니다.

EphemeralPage 의 overlays 는 항상 emptyList (I-EP1) 이므로 EphemeralPage 의 hit test 는 항상 null 반환.

### 9.3 통합 hit test 우선순위

Editor 의 일반적인 호출 패턴 (참고용):

1. `hitTestOverlay()` — overlays 우선 (UI element 가 텍스트 위에 있는 경우)
2. `hitTestText()` — 없으면 텍스트 hit test

이 우선순위 자체는 Editor spec 영역. LayoutEngine 은 두 API 를 독립적으로 제공.

---

## 10. 캐싱 정책

### 10.1 Paragraph.bounds / lineLayout 캐시

**키**: `ParagraphId` × `contentWidthEmu` (paragraph format / runs 변경 시 contentWidthEmu 가 같아도 무효화 필요 → 키에 paragraph 의 immutable hash 포함 권장).

**값**: `ParagraphLineLayout` (line break 결과 + totalHeight + 각 line 의 baseline / segments).

**무효화 트리거**:

| 트리거 | 무효화 대상 |
|--------|------------|
| `paragraph.runs` 변경 (텍스트 입력 / 삭제) | 해당 paragraphId 캐시 |
| `paragraph.format` 변경 (alignment / lineSpacing / indent / fontSize 등) | 해당 paragraphId 캐시 |
| `pageSettings` 변경 (margins / pageSize) → contentWidthEmu 변경 | 해당 PermanentPage 의 모든 paragraph 캐시 |
| `ITextMeasurement` 구현 변경 (DPI / 폰트 변경) | 전체 캐시 |

### 10.2 Run baseline 캐시

**키**: `RunId` × `TextFormat` hash.

**값**: `getBaselineOffset(format)` / `getTextHeight(format)` 결과.

`ITextMeasurement` 호출 비용 (Android Paint.getFontMetrics()) 이 line 마다 반복 발생하지 않도록 format hash 단위로 캐시.

**무효화 트리거**: `ITextMeasurement` 구현 변경 시 전체 무효화.

### 10.3 Page boundary metric 캐시

**키**: `PageId`.

**값**: `contentArea: RectEMU`, `computeFitRange` 결과 인덱스, paragraph 누적 Y 오프셋 list.

**무효화 트리거**:

| 트리거 | 무효화 대상 |
|--------|------------|
| `pageSettings` 변경 | 해당 PageId + (PermanentPage 인 경우) 모든 자식 EphemeralPage |
| `flow.paragraphs` 변경 (PermanentPage) | 해당 PermanentPage + 모든 자식 EphemeralPage |
| `flowRange` 변경 (EphemeralPage) | 해당 EphemeralPage |

### 10.4 무효화 트리거 정리

| 변경 | §10.1 | §10.2 | §10.3 |
|------|:-----:|:-----:|:-----:|
| paragraph.runs 변경 | O (해당) | - | O (PermanentPage + 자식) |
| paragraph.format 변경 | O (해당) | - | O (PermanentPage + 자식) |
| run.format 변경 | O (해당 paragraph) | O (해당 RunId) | O (PermanentPage + 자식) |
| pageSettings 변경 | O (해당 PermanentPage 의 모든 paragraph) | - | O (해당 PageId + 자식) |
| flowRange 변경 (EphemeralPage) | - | - | O (해당 EphemeralPage) |
| 격상 (Promotion) | O (이동된 paragraph 의 cache key 변경) | - | O (P + E' + E' 의 자식) |
| ITextMeasurement 변경 | O (전체) | O (전체) | O (전체) |

캐시 무효화는 보수적으로 적용합니다. 잘못된 stale 사용은 시각적 결함 / hit test 오작동의 직접 원인이 됩니다.

---

## 11. 인터페이스 (Kotlin 시그니처)

### 11.1 LayoutEngine interface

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
     * EphemeralPage E 의 overlays 에 비텍스트 PageElement 추가 시 Editor 가 호출.
     * 6-step (§7.2) 을 atomic 으로 실행하고, 후속 cascading reflow 까지 수행한 Document 반환.
     */
    @Throws(PromotionFailureException::class)
    fun promote(
        document: Document,
        ephemeralPageId: PageId,
        newOverlay: PageElement
    ): Document

    /**
     * cursor / caret 의 화면 좌표 query.
     * Editor 가 cursor 위치 변경 / reflow 직후 호출.
     */
    fun resolveCaretPosition(
        document: Document,
        paragraphId: ParagraphId,
        charOffset: Int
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
     */
    fun hitTestText(
        document: Document,
        pageId: PageId,
        pointPageLocal: PointEMU
    ): TextHitResult?

    /**
     * overlay (자유 배치 element) hit test. Page-local 좌표 → 가장 위 element (zOrder 역순).
     */
    fun hitTestOverlay(
        document: Document,
        pageId: PageId,
        pointPageLocal: PointEMU
    ): PageElement?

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

    /** 캐시 전체 무효화. ITextMeasurement 구현 변경 / 폰트 변경 시 호출. */
    fun invalidateAllCaches()
}
```

**보조 데이터 타입**:

```kotlin
/** 격상 실패 시 throw. atomic transaction 의 모든 stage 변경이 폐기됨. */
class PromotionFailureException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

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
    val charOffset: Int          // paragraph 안 charOffset (run 경계 무관)
)
```

### 11.2 LayoutEngineImpl (Domain Layer 위치)

LayoutEngine 의 표준 구현체. Domain Layer 에 위치하며, `android.graphics.*` 등 플랫폼 타입에 의존하지 않습니다.

```kotlin
class LayoutEngineImpl(
    private val textMeasurement: ITextMeasurement,
    private val lineBreaker: ILineBreaker,
    private val cacheConfig: LayoutCacheConfig = LayoutCacheConfig.default()
) : LayoutEngine {
    // 알고리즘 §3 ~ §10 의 구현
    // 모든 Document mutation 결과는 새 Document 인스턴스로 반환 (immutable 패턴)
    // 캐시는 (paragraphId, contentWidthEmu) / RunId / PageId 키로 LRU 관리
}

/** LRU 캐시 크기 / 무효화 정책 설정. */
data class LayoutCacheConfig(
    val maxLineLayoutEntries: Int,
    val maxBaselineEntries: Int,
    val maxBoundaryMetricEntries: Int
) {
    companion object {
        fun default(): LayoutCacheConfig = LayoutCacheConfig(
            maxLineLayoutEntries     = 2_000,
            maxBaselineEntries       = 200,
            maxBoundaryMetricEntries = 500)
    }
}
```

### 11.3 ITextMeasurement interface (Presentation Layer 구현)

§2.1 의 시그니처와 동일. Domain Layer 에 정의, Presentation Layer 가 `AndroidTextMeasurement` 로 구현.

```kotlin
interface ITextMeasurement {
    fun measureTextWidth(format: TextFormat, text: String): Long
    fun measureTextWidth(format: TextFormat, text: String, start: Int, end: Int): Long
    fun getTextHeight(format: TextFormat): Long
    fun getBaselineOffset(format: TextFormat): Long
    fun breakText(format: TextFormat, text: String, start: Int, end: Int, maxWidthEmu: Long): Int
}
```

### 11.4 ILineBreaker interface

paragraph 단위 line break 책임. LayoutEngineImpl 이 위임 호출.

```kotlin
interface ILineBreaker {
    /**
     * paragraph 의 line break 계산.
     * @return ParagraphLineLayout (각 line 의 segments / lineHeight / baselineOffset / width)
     */
    fun calculateLineLayout(
        paragraph: Paragraph,
        contentWidthEmu: Long
    ): ParagraphLineLayout
}
```

기본 구현 `DefaultLineBreaker` 는 `ITextMeasurement.breakText` 만 사용해 Domain Layer 안에서 line break 산출. Presentation Layer 가 별도 line break 정책 (예: hyphenation, word-wrap 정책 차이) 을 적용할 경우 다른 구현체로 교체 가능.

---

## 12. 책임 분배 (모델 / LayoutEngine / Editor / Renderer)

본 명세는 LayoutEngine 의 동적 알고리즘만 다룹니다. 모델 / Editor / Renderer 의 책임 경계는 다음과 같습니다.

| 책임 | 모델 | LayoutEngine | Editor | Renderer |
|------|:----:|:------------:|:------:|:--------:|
| 정적 클래스 구조 / invariant | O | - | - | - |
| layout 계산 (line break / baseline / bounds) | - | O | - | - |
| EphemeralPage 자동 생성 / 소멸 | - | O | - | - |
| Reflow (paragraph 변경 시 cascading) | - | O | - | - |
| 격상 (Promotion) atomic transaction | - | O | - | - |
| 격상 트리거 detection (overlays 추가 시점 감지) | - | - | O | - |
| cursor / selection 상태 보유 | - | - | O | - |
| cursor / selection 의 좌표 query | - | O (API 제공) | O (호출) | - |
| Hit test 1차 매핑 (좌표 → paragraph / overlay) | - | O | - | - |
| Hit test 2차 (element 안 정밀 hit) | - | - | - | (각 element 모듈) |
| EMU → pixel 변환 (DPI 적용) | - | - | - | O |
| paragraph + overlays 화면 합성 (zOrder) | - | - | - | O |
| ITextMeasurement 플랫폼 구현 | - | - | - | O (Presentation Layer) |
| `.dnote` 직렬화 / 역직렬화 | - | - | - | (Data Layer / Serializer) |

---

## 13. 본 명세의 범위

본 문서는 **LayoutEngine 의 동적 알고리즘과 인터페이스 시그니처**만 명세합니다. 다음은 별도 명세 영역입니다.

- **Domain Model 정적 구조**: 클래스 / 식별자 / 좌표 타입 / invariant — [Domain Model v0.1](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.1)
- **Editor 호출 패턴 명세**: 격상 트리거 detection 시점 / 인스턴스 교체 프로토콜 / cursor 상태 보유 / Backspace 영향 범위 강제
- **RenderingPipeline 합성 알고리즘 명세**: PermanentPage.flow + EphemeralPage.flowRange 결합 렌더링 / overlays zOrder 합성 / EMU → pixel 변환
- **`.dnote` schema 직렬화 형식 명세**: sealed class discriminator / 식별자 raw 값 형식 / forward compatibility
- **테스트 전략 명세**: invariant 정적 검증 / 격상 알고리즘 단위 테스트 / cascading reflow 테스트 / 시각 회귀
- **line 단위 page split 정책**: paragraph 가 page boundary 를 넘는 경우 (현재 v0.1 은 paragraph 단위 분할만 지원)
- **Hyphenation / word-wrap 정책의 다양화**: 다국어 line break 규칙 (ICU 활용 등)

---

## 14. 참고

### 14.1 관련 코드 위치

| 모듈 | 절대 경로 |
|------|-----------|
| LayoutEngine 인터페이스 | `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt` |
| LayoutEngineImpl 구현체 | `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt` |
| ITextMeasurement | `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/domain/layout/ITextMeasurement.kt` |
| ILineBreaker | `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/domain/layout/ILineBreaker.kt` |
| 좌표 변환 SSoT | `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/domain/layout/CoordinateSystem.kt` |
| ParagraphLineLayout 모델 | `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/domain/layout/model/ParagraphLineLayout.kt` |

본 명세의 인터페이스 시그니처는 Page-First 도메인 모델 도입 시점의 목표 설계입니다.

### 14.2 관련 명세

- [Domain Model Specification v0.1](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.1) — Page / PermanentPage / EphemeralPage / TextFlow / FlowRange / Paragraph / Run / PageElement 정적 구조 및 invariant

---

**문서 종료**
