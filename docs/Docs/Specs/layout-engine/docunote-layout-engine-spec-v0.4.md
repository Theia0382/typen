# Docunote LayoutEngine Specification v0.4

## 메타데이터

| 항목 | 내용 |
|------|------|
| Version | 0.4 |
| Date | 2026-05-27 |
| Status | Stable |
| Editor | android-developer (Claude) |
| Scope | LayoutEngine 동적 알고리즘 (Layout 계산 / EphemeralPage 자동 생성·소멸 / Reflow / 격상 atomicity / 페이지 나누기·합치기 / Hit Test / 캐싱) |
| Related Specs | [Domain Model v0.6](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.6) |

## Change Log

| Version | Date | Change |
|---------|------|--------|
| 0.4 | 2026-05-27 | **DOCUNOTE-165 Stage 2 Spec 정정**: (1) **DEF-17**: `RectEMU` 프로퍼티 정정 — `.x`/`.y` → `.left`/`.top`, `RectEMU(x=, y=, width=, height=)` → `RectEMU(left=, top=, right=, bottom=)`. (2) **DEF-27(c)**: ParagraphFormat 필드명 정정 — `firstLineIndent` → `firstLineIndent`, `lineSpacingEmu` → `lineSpacing` (배수 모델로 정정, UDQ-2=A), `spaceBeforeEmu`/`spaceAfterEmu` → `spaceBefore`/`spaceAfter`. (3) Related Specs 버전 갱신. |
| 0.3 | 2026-05-03 | 초기 버전 (Page-First Domain Model 기반 LayoutEngine 명세). |

---

## 1. Overview

### 1.1 목적

Docunote 의 **LayoutEngine 동적 알고리즘**을 정의합니다. 본 명세는 [Domain Model v0.6](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.6) 의 정적 구조 위에서 LayoutEngine 이 책임지는 동작 — Layout 계산, EphemeralPage 자동 생성·소멸, Reflow, 격상 (Promotion) atomicity, Hit Test, 캐싱 정책 — 을 다룹니다.

본 명세는 LayoutEngine 의 알고리즘과 인터페이스 시그니처에 한정합니다. 다음은 별도 명세 영역입니다 (§15 참조).

- Domain Model 정적 구조 (클래스 / invariant) — [Domain Model v0.6](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.6)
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
| **F. 페이지 나누기 (Split) atomicity** | PermanentPage 를 두 PermanentPage 로 분할하는 atomic transaction |
| **G. 페이지 합치기 (Merge) atomicity** | 인접 두 PermanentPage 를 하나로 결합하는 atomic transaction |
| **H. Hit Test** | (PageId, PointEMU) → (paragraph, run, charOffset) 또는 (PageElement) 매핑 |
| **I. cursor / selection 위치 query** | Editor 가 (paragraphId, charOffset) 으로 실 좌표 조회 |
| **J. PermanentPage 사이의 흐름 격리** | 한 PermanentPage 의 reflow 가 다른 PermanentPage 의 layout 호출 안 함 |
| **K. 캐싱** | Paragraph.bounds / Run baseline / Page boundary metric 캐시 + 무효화 |

### 1.3 핵심 설계 원칙

- **Domain Layer 순수성**: LayoutEngine 인터페이스 + 구현체 모두 Domain Layer 위치. `android.graphics.*` 등 플랫폼 타입에 의존하지 않음. 자체 `RectEMU` / `PointEMU` 만 사용.
- **텍스트 측정 추상화**: 텍스트 폭 / 높이 / line-break 위치 측정은 `ITextMeasurement` 인터페이스로 위임. Presentation Layer 가 Android Paint 기반으로 구현.
- **EMU 단위**: 모든 좌표 / 기하 / 측정 값은 EMU. 변환 상수 SSoT 는 `domain/layout/CoordinateSystem`.
- **PermanentPage 별 격리**: 한 PermanentPage 의 reflow 는 자기 흐름과 자식 EphemeralPage 들로만 cascading. 다른 PermanentPage 에 영향 0.
- **연쇄 (cascading) 알고리즘**: 자동 생성 / 자동 소멸 / reflow 모두 boundary 수렴 시까지 자기 자식 chain 안에서 반복.
- **격상 atomicity**: 6-step 격상은 단일 트랜잭션. 부분 적용 시 invariant 위반 → 실패 처리.
- **인스턴스 교체 (immutable replace)**: 모델 객체는 immutable 로 가정. LayoutEngine 의 mutation 결과는 새 인스턴스로 표현되어 Document 의 새 인스턴스로 교체.

### 1.4 좌표계 / 단위

[Domain Model v0.6 §1.4](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.4) 와 일치합니다.

| 항목 | 단위 | 비고 |
|------|------|------|
| Page-local 좌표 원점 | EMU | Page 좌상단 = `(0, 0)` |
| TextBlock-local 좌표 원점 | EMU | PermanentPage 의 contentArea 좌상단 = `(0, 0)` |
| `contentArea` | RectEMU | `RectEMU(left=margins.left, top=margins.top, right=pageSize.widthEmu-margins.right, bottom=pageSize.heightEmu-margins.bottom)` |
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

LayoutEngine 은 [Domain Model v0.6](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.6) 의 다음 클래스를 입력으로 받습니다.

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

LayoutEngine 의 **출력**은 새 `Document` 인스턴스 (Page 추가 / 제거 / 격상 / 페이지 나누기 / 페이지 합치기 결과) + `LayoutResult` 캐시 (Paragraph.bounds / Run baseline / Page boundary metric, §12) 입니다.

---

## 3. Layout 계산 (TextFlow → Page Layout)

### 3.1 contentArea 산출

각 PermanentPage `P` 의 텍스트 콘텐츠가 들어갈 `contentArea` 는 `pageSettings` 로부터 다음과 같이 산출합니다.

```
contentArea.left    = pageSettings.margins.left
contentArea.top     = pageSettings.margins.top
contentArea.right   = pageSettings.pageSize.widthEmu  - pageSettings.margins.right
contentArea.bottom  = pageSettings.pageSize.heightEmu - pageSettings.margins.bottom
// 파생 속성: contentArea.width = right - left, contentArea.height = bottom - top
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
    var firstLineIndent = paragraph.format.firstLineIndent

    for (run in paragraph.runs)
        var pos = 0
        while pos < run.text.length
            val effectiveMaxWidth = contentWidthEmu - currentLineWidthEmu
                                    - (if currentSegments.isEmpty()) firstLineIndent else 0
            val takenChars = textMeasurement.breakText(
                run.format, run.text, pos, run.text.length, effectiveMaxWidth)

            if takenChars == 0 and currentSegments.isNotEmpty()
                // 현재 line 에 더 들어갈 공간 없음 → flush
                lines.add(buildLineInfo(currentSegments, lines.size))
                currentSegments.clear()
                currentLineWidthEmu = 0
                firstLineIndent = 0  // 첫 줄 이후 indent 0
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
                firstLineIndent = 0

    if currentSegments.isNotEmpty()
        lines.add(buildLineInfo(currentSegments, lines.size))

    val totalHeight = lines.sumOf { it.lineHeight }
    return ParagraphLineLayout(paragraph.id, lines, totalHeight)
```

`buildLineInfo` 는 segment 들의 max(`getTextHeight(format)`) 에 `paragraph.format.lineSpacing` 배수를 적용해 `lineHeight` 산출, max(`getBaselineOffset(format)`) 으로 `baselineOffset` 산출, segment 폭 합계로 `width` 산출, 마지막 segment 의 누적 char offset 으로 `endCharOffset` 산출.

`LineInfo` 의 시그니처는 다음과 같습니다.

```kotlin
data class LineInfo(
    val lineIndex: Int,
    val segments: List<LineSegment>,
    val widthEmu: Long,
    val lineHeight: Long,
    val baselineOffset: Long,
    val endCharOffset: Int   // line 의 마지막 char 의 paragraph 안 절대 offset (boundary 검출 §3.4 에서 사용)
)
```

빈 paragraph (`runs.isEmpty() || runs.all { it.text.isEmpty() }`) 는 단일 line 으로 표현되며, lineHeight 는 paragraph.format 의 default font 의 텍스트 높이 + lineSpacing 으로 산출합니다.

#### 3.2.2 Alignment / lineSpacing / indent 적용

- **alignment**: line 의 `width` 와 contentArea.width 의 차이를 기준으로 line 의 시작 X 를 산출합니다.
  - `LEFT`: `x = 0`
  - `CENTER`: `x = (contentArea.width - line.width) / 2`
  - `RIGHT`: `x = contentArea.width - line.width`
  - `JUSTIFY`: line 의 segment 사이 word-spacing 을 균등 분배 (마지막 line 은 `LEFT` 처리)
- **lineSpacing**: `paragraph.format.lineSpacing` 배수를 lineHeight 에 적용. `lineHeight = baseHeight * lineSpacing` (배수 모델, 1.0 = 100%, 1.5 = 150%).
- **firstLineIndent**: 첫 line 의 시작 X 에 `paragraph.format.firstLineIndent` 만큼 우측 이동.
- **paragraph spacing**: `paragraph.format.spaceBefore` 와 `spaceAfter` (EMU) 를 paragraph.bounds 의 top / bottom 에 가산.

#### 3.2.3 Run baseline / glyph bounds 계산

각 line 의 baseline = line.top + line.baselineOffset (TextBlock-local EMU). Run 의 glyph bounds 는 segment 단위로 (line.x + segment 누적 width, line.top, segWidthEmu, lineHeight) 형태로 캐시합니다 (§12.2).

cursor 좌표 query 시 (§10) baseline 은 caret rendering 의 anchor 점이 됩니다.

### 3.3 Paragraph.bounds 산출 (TextBlock-local EMU)

paragraph 의 bounds 는 모든 line 을 포함하는 직사각형으로 산출합니다.

```
bounds.left   = 0
bounds.top    = paragraphTopOffsetEmu  // 이전 paragraph 들의 totalHeight + spaceBefore 합산
bounds.right  = contentArea.width
bounds.bottom = paragraphTopOffsetEmu + paragraph.format.spaceBefore + lineLayout.totalHeight + paragraph.format.spaceAfter
```

`paragraphTopOffsetEmu` 는 PermanentPage 의 첫 paragraph 부터 누적 합산한 값이며, contentArea.top 에 의존하지 않는 TextBlock-local 좌표입니다 (Page-local 좌표는 `contentArea.top + bounds.top` 으로 산출).

### 3.4 boundary 초과 검출

PermanentPage `P` 의 contentArea.height 안에 들어가는 영역의 끝 char-level 위치를 `(lastFitParaIndex, lastFitCharInPara)` 라 합니다. boundary 검출은 **줄 단위 분할 (line break boundary)** 로 수행됩니다 — 한 paragraph 가 단일 페이지 안에 들어가지 않을 때 paragraph 안의 줄 분할 위치 char offset 까지를 fit 영역으로 산출합니다.

```
fun computeFitRange(P: PermanentPage): Pair<Int, Int>
    // returns (lastFitParaIndex, lastFitCharInPara) — 다음 char 부터 자식 EphemeralPage 로 이동
    val contentArea = computeContentArea(P.pageSettings)
    var accumulatedHeight = 0L
    for (i in P.flow.paragraphs.indices)
        val paragraph = P.flow.paragraphs[i]
        val paragraphLineLayout = getOrComputeLineLayout(paragraph, contentArea.width)
        val paraHeightTotal = paragraph.format.spaceBefore +
                              paragraphLineLayout.totalHeight +
                              paragraph.format.spaceAfter

        if accumulatedHeight + paraHeightTotal <= contentArea.height
            // paragraph 통째 fit
            accumulatedHeight += paraHeightTotal
            continue

        // paragraph 일부 또는 전체가 boundary 초과
        // 줄 단위 분할 (line break boundary) — 들어가는 line 의 마지막 까지를 fit 영역으로
        val availableHeight = contentArea.height - accumulatedHeight - paragraph.format.spaceBefore
        if availableHeight <= 0
            // paragraph 자체가 시작도 못 함 — 통째로 다음 자식으로
            return Pair(i, 0)

        var lineHeightAcc = 0L
        var lastFitLineIndex = -1
        for ((lineIdx, line) in paragraphLineLayout.lines.withIndex())
            if lineHeightAcc + line.lineHeight > availableHeight
                break
            lineHeightAcc += line.lineHeight
            lastFitLineIndex = lineIdx

        if lastFitLineIndex < 0
            // 첫 줄도 못 들어감 — paragraph 통째로 다음 자식으로
            return Pair(i, 0)

        // 들어가는 마지막 line 의 끝 char offset = paragraph 안 줄 분할 위치
        val lastFitCharInPara = paragraphLineLayout.lines[lastFitLineIndex].endCharOffset
        return Pair(i, lastFitCharInPara)

    return Pair(P.flow.paragraphs.size, 0)  // 모두 fit
```

`paragraphLineLayout.lines[lineIdx].endCharOffset` 은 해당 line 의 마지막 char 의 paragraph 안 절대 offset (line 의 마지막 segment.endInRun 들의 paragraph 누적 char offset) 입니다.

**정상 케이스 (paragraph 가 단일 페이지 안)**: `(lastFitParaIndex, 0)` 형태로 paragraph 경계로 자연 정렬된 결과 반환.

**paragraph 한 페이지 초과 케이스**: `(lastFitParaIndex, lastFitCharInPara)` 의 `lastFitCharInPara > 0` 형태로 paragraph 안의 줄 분할 위치 char offset 반환. `lastFitCharInPara > 0` 인 fit range 가 자식 EphemeralPage 의 `flowRange.endCharInPara` (또는 다음 자식의 `startCharInPara`) 로 사용되어, paragraph 의 일부 char range 만 viewport 로 노출하는 EphemeralPage 가 자동 생성됩니다.

`(lastFitParaIndex, lastFitCharInPara) < (P.flow.paragraphs.size, 0)` (사전적 비교) 이면 boundary 초과 — §4 의 자동 생성 트리거.

---

## 4. EphemeralPage 자동 생성 (Auto-Creation)

### 4.1 트리거 조건

PermanentPage `P` 의 `flow.paragraphs` 가 contentArea.height 를 초과하면 (`computeFitRange(P) < P.flow.paragraphs.size`) 자동 생성 알고리즘 발동.

발동 시점: §6 의 Reflow 안에서 호출됩니다. 직접 호출 진입점은 `LayoutEngine.applyTextFlowChange()` (§13.1).

### 4.2 알고리즘 (단계별)

자동 생성 알고리즘은 char-level FlowRange 를 인자로 다룹니다 — `FlowRange(startParaIndex, startCharInPara, endParaIndex, endCharInPara)` 의 4 필드 모두를 분배 산출에 사용합니다. 빈 paragraph (Run 0 개) 의 char range 는 `(i, 0) → (i+1, 0)` 으로 표현됩니다 (paragraph 자체의 boundary 는 paragraph 인덱스 +1, char offset 0).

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
        return document  // boundary 만족, 자식 Ephemeral 변동도 없음 (§5 별도 처리)

    // 1. 자식 chain 처리: 부모 P 의 char range [pBoundaryEnd, flowEnd) 를 자식 Ephemeral 들에 분배
    var (remainingStartPara, remainingStartChar) = pBoundaryEnd
    val (remainingEndPara, remainingEndChar)     = flowEnd
    val childIds = P.ephemeralPageIds.toMutableList()
    val updatedDocument = document.toBuilder()

    var i = 0
    while Pair(remainingStartPara, remainingStartChar) < Pair(remainingEndPara, remainingEndChar)
        val child: EphemeralPage = if i < childIds.size
            updatedDocument.getPage(childIds[i]) as EphemeralPage
        else
            // 새 EphemeralPage 생성
            val newId = PageId.generate()
            val newE = EphemeralPage(
                id = newId,
                pageSettings = P.pageSettings,         // 부모 사본 (I-EP2)
                overlays = emptyList(),                 // I-EP1
                flowRange = FlowRange(
                    startParaIndex   = remainingStartPara,
                    startCharInPara  = remainingStartChar,
                    endParaIndex     = remainingStartPara,
                    endCharInPara    = remainingStartChar)  // placeholder (빈 범위)
            )
            childIds.add(newId)
            updatedDocument.insertPageAfter(P.id, newE, atIndex = i)
            newE

        // 자식 boundary 안에 들어가는 char range 산출 (§3.4 동일 공식을 viewport 범위에 한정 적용)
        val childContentArea = computeContentArea(child.pageSettings)
        val (childEndPara, childEndChar) = computeFitRangeForViewport(
            P.flow.paragraphs,
            remainingStartPara, remainingStartChar,
            remainingEndPara,   remainingEndChar,
            childContentArea)

        val newFlowRange = FlowRange(
            startParaIndex   = remainingStartPara,
            startCharInPara  = remainingStartChar,
            endParaIndex     = childEndPara,
            endCharInPara    = childEndChar)
        if child.flowRange != newFlowRange
            updatedDocument.replacePage(child.id, child.copy(flowRange = newFlowRange))

        // I-LE1 단조 증가 검증: 다음 자식의 flowRange.start 가 이전 단계 자식의 flowRange.end 보다
        // 사전적으로 작아지면 무한 루프 — invariant 위반으로 즉시 throw.
        if Pair(childEndPara, childEndChar) < Pair(remainingStartPara, remainingStartChar)
            throw DomainInvariantViolation(
                "EphemeralPage cascading flowRange not monotonic: " +
                "($remainingStartPara, $remainingStartChar) → ($childEndPara, $childEndChar)",
                "I-LE1")

        remainingStartPara = childEndPara
        remainingStartChar = childEndChar
        i += 1

    // 2. 잉여 자식 Ephemeral 제거 (§5 자동 소멸 호출)
    while i < childIds.size
        val orphanId = childIds.removeAt(i)
        updatedDocument.removePage(orphanId)

    // 3. P 의 ephemeralPageIds 갱신
    updatedDocument.replacePage(P.id, P.copy(ephemeralPageIds = childIds))

    return updatedDocument.build()
```

`computeFitRangeForViewport(paragraphs, startPara, startChar, endPara, endChar, contentArea)` 는 §3.4 의 줄 단위 분할 공식을 char-level viewport 범위에 한정 적용하여 `(endPara, endChar)` 의 char-level 결과를 반환합니다.

### 4.3 cascading 생성 (boundary 초과 해소까지)

§4.2 의 while 루프가 cascading 을 자연 표현합니다. 각 iteration 에서 자식 EphemeralPage 의 contentArea 안에 들어가지 않는 char range 가 있으면 다음 자식 EphemeralPage 로 이동, 그 자식도 초과하면 그 다음 자식 — 모든 char range 가 분배될 때까지 자식 chain 이 확장됩니다.

cascading 은 PermanentPage `P` 의 자식 chain 안에서만 발생합니다. 다른 PermanentPage 에 영향 0 (I-FP5 강제, §6.4).

### 4.4 Invariant 보장

자동 생성 알고리즘 종료 후 다음 invariant 가 모두 성립합니다.

| Invariant | 보장 방식 |
|-----------|----------|
| **I-D2** (`pages.first()` PermanentPage) | `insertPageAfter(P.id, ...)` 만 사용. PermanentPage 앞에 EphemeralPage 삽입 안 함 |
| **I-D3** (orphan 금지) | 새 EphemeralPage 는 즉시 `P.ephemeralPageIds` 에 추가 |
| **I-D4** (sequence 일치) | `insertPageAfter(P.id, atIndex = i)` 가 자식 sequence 인덱스와 `Document.pages` 위치를 같이 갱신 |
| **I-PP4** (자식 flowRange 정렬, 겹침/gap 없음) | `(remainingStartPara, remainingStartChar)` → `(childEndPara, childEndChar)` 의 사전적 단조 증가 + `newFlowRange` 의 인접 결합 (인접 자식의 `(endParaIndex, endCharInPara)` == 다음 자식의 `(startParaIndex, startCharInPara)`) |
| **I-EP1** (EphemeralPage overlays empty) | 새 EphemeralPage 는 `overlays = emptyList()` 로 생성 |
| **I-EP2** (pageSettings 부모 사본) | `pageSettings = P.pageSettings` 로 생성 |
| **I-EP3** (`(start) <= (end)` 사전적) | `(remainingStartPara, remainingStartChar) <= (childEndPara, childEndChar)` 로 산출 |
| **I-EP4** (char range 가 부모 흐름 안 유효) | `(childEndPara, childEndChar) <= (remainingEndPara, remainingEndChar) <= (P.flow.paragraphs.size, 0)` 로 보장 |
| **I-LE1** (자식 chain flowRange 단조 증가) | while 루프 안에서 `(childEndPara, childEndChar) >= (remainingStartPara, remainingStartChar)` 사전적 비교 검증, 위반 시 `DomainInvariantViolation("...", "I-LE1")` throw — cascading 무한 루프 방지 (LayoutEngine 자체 invariant) |

---

## 5. EphemeralPage 자동 소멸 (Auto-Disposal)

### 5.1 트리거 조건

EphemeralPage `E` 의 `flowRange` 가 빈 char range (`(startParaIndex, startCharInPara) == (endParaIndex, endCharInPara)`, 사전적 동등) 가 되면 자동 제거 트리거 발동 (D10).

발동 시점: §6 의 Reflow 안에서 텍스트가 줄어들어 자식들의 flowRange 가 부모 / 이전 자식들로 흡수된 결과 마지막 자식들이 빈 char range 로 수렴할 때.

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

### 5.3 cascading 소멸

§4.2 의 자동 생성 알고리즘 안에서 잉여 자식 (분배할 paragraph 가 더 이상 없는 자식) 을 명시적으로 제거하는 단계가 cascading 소멸의 일부입니다. §5.2 는 그 후 cleanup 단계로, reflow 진행 중 빈 범위로 수렴한 자식이 §4.2 의 잉여 정리 단계에서 누락되지 않도록 하는 안전망입니다.

### 5.4 Invariant 보장

자동 소멸 종료 후 다음 invariant 가 성립합니다.

| Invariant | 보장 방식 |
|-----------|----------|
| **I-D3** (orphan 금지) | 자식 제거 시 `P.ephemeralPageIds` 에서 동시에 제거 |
| **I-D4** (sequence 일치) | `Document.pages` 에서도 동시에 제거 |
| **I-PP3** (char range cover) | 빈 char range 자식 제거는 cover 합집합에 영향 0 (빈 char range 는 cover 0) |
| **I-PP4** (gap 없음, char-level) | reflow 가 인접 자식들의 flowRange 를 char-level 인접 결합으로 수렴시킨 후 호출하는 것이 전제. autoDispose 자체는 인접성 검증을 별도 수행하지 않음 |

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

    // 4. P 와 자식 Ephemeral 들의 boundary metric 캐시 갱신 (§12.3)
    refreshBoundaryMetricCache(updatedDocument, P.id)

    return updatedDocument
```

**Step 1** 은 변경된 paragraph 의 line layout (line break / line height) 만 다시 계산하도록 캐시를 무효화합니다 (§12.1). 변경되지 않은 paragraph 의 line layout 은 재사용됩니다.

**Step 2** 는 §4.2 의 자동 생성 / 재분배 알고리즘을 char 단위로 호출합니다. paragraph 변경 (텍스트 입력 / 삭제 / 서식 변경) 시 영향받은 char range 가 재계산되어, boundary 초과 시 자식 EphemeralPage 가 새로 생성되거나 기존 자식의 `flowRange` (char-level) 가 확장 / 축소됩니다. char 단위 cascading 으로 paragraph 안의 줄 분할 위치가 변하더라도 정확한 char offset 으로 자식 chain 이 갱신됩니다.

**Step 3** 은 빈 char range 로 수렴한 자식을 제거합니다.

**Step 4** 는 §12.3 의 boundary metric 캐시를 갱신합니다.

### 6.3 Cascading reflow (PermanentPage + 자식 Ephemeral 들)

§4.2 의 while 루프가 자식 chain 을 순회하면서 `(remainingStartPara, remainingStartChar)` 의 사전적 단조 증가로 char range 분배를 자연 cascading 합니다. 텍스트 추가 시 마지막 자식이 boundary 초과하면 새 자식 생성, 텍스트 삭제 시 앞쪽 자식이 char range 흡수하면 뒤쪽 자식의 flowRange 축소 → cascading 소멸.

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

[Domain Model v0.6 §4.2](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.4) 의 6-step 모델 의미를 다음과 같이 atomic 으로 실행합니다. `E.flowRange` 가 paragraph 경계로 정렬되지 않은 char range (paragraph 한 페이지 초과 케이스) 인 경우 Step 1 에서 paragraph split 이 함께 수행되며, split 결과 paragraph 에는 새 ParagraphId 가 발급됩니다 (I-D7 유일성 만족).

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
        // Step 1: char range 추출 + paragraph split
        // E.flowRange 의 char-level 범위가 가리키는 paragraph 부분을 추출.
        // paragraph A 의 일부 char range 가 추출 영역에 포함되면, A 를 두 paragraph 로 split:
        //   - 앞 부분 A1 (P 잔존, 새 ParagraphId 발급)
        //   - 뒤 부분 A2 (E' 로 이동, 새 ParagraphId 발급)
        // 두 split 이 동일 paragraph 에 발생하면 (paragraph 중간의 한 char range 추출) paragraph 가 세 부분으로 split:
        //   - 앞 (P 잔존, 새 Id) + 가운데 (E' 로 이동, 새 Id) + 뒤 (P 잔존, 새 Id)
        // flowRange 가 paragraph 경계로 자연 정렬된 정상 케이스 (startCharInPara == 0, endCharInPara == 0) 에서는 split 생략.
        val (extractedParas, paragraphsForP, splitParaIndexEndInP) =
            extractCharRangeWithParagraphSplit(P.flow.paragraphs, E.flowRange)
        // extractedParas: E' 의 flow 에 들어갈 paragraph list
        // paragraphsForP: P 가 잔존시킬 paragraph list (split 의 앞/뒤 부분 포함)
        // splitParaIndexEndInP: paragraph split 결과 P 가 잔존시키는 paragraph 의 끝 인덱스 (exclusive)

        // Step 2: 자식 식별 + flowRange 평행 이동 변환
        // E.flowRange.startParaIndex 의 paragraph index 차이를 평행 이동량으로 사용.
        // 자식의 char offset 부분 (startCharInPara / endCharInPara) 은 paragraph 인스턴스 자체가
        // 보존되는 한 그대로 유지됨 — 자식들이 E 다음 위치의 paragraph 들을 가리키므로 split 영향 없음.
        val eIndexInP = P.ephemeralPageIds.indexOf(E.id)
        val followingChildIds = P.ephemeralPageIds.subList(
            eIndexInP + 1, P.ephemeralPageIds.size).toList()
        val deltaParaIndex = E.flowRange.startParaIndex
        val translatedChildren = followingChildIds.map { childId ->
            val child = document.getPage(childId) as EphemeralPage
            val newRange = FlowRange(
                startParaIndex   = child.flowRange.startParaIndex - deltaParaIndex,
                startCharInPara  = child.flowRange.startCharInPara,
                endParaIndex     = child.flowRange.endParaIndex   - deltaParaIndex,
                endCharInPara    = child.flowRange.endCharInPara)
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
        // paragraph split 결과 P.flow.paragraphs 가 split 된 paragraph 의 첫 부분만 보유 (paragraphsForP).
        // E 와 그 이후 자식 EphemeralPage 들 제거.
        val updatedP = P.copy(
            flow = TextFlow(paragraphsForP),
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

`extractCharRangeWithParagraphSplit(paragraphs, flowRange)` 는 paragraph split 헬퍼로, 다음 결과를 반환합니다.

- **정상 케이스** (`startCharInPara == 0`, `endCharInPara == 0`): split 생략. `extractedParas = paragraphs.subList(startParaIndex, endParaIndex)`, `paragraphsForP = paragraphs.subList(0, startParaIndex) + paragraphs.subList(endParaIndex, paragraphs.size)`.
- **paragraph 한 페이지 초과 케이스**: 시작 / 끝 paragraph 의 split 수행. split 결과 paragraph 에는 새 ParagraphId (`ParagraphId.generate()`) 가 발급되며, `runs` 는 char offset 기준으로 분할됩니다 (Run 자체도 char offset 기준 split — 새 RunId 발급으로 I-D8 유지).

**6-step 의미 매핑**:

| Step | 모델 의미 ([Domain Model v0.6 §4.2](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.4)) | 본 알고리즘 |
|------|---------|------------|
| 1. char range 추출 + paragraph split | `E.flowRange` 의 char-level 범위가 가리키는 paragraph 의 부분을 추출, 필요 시 paragraph split (새 ParagraphId 발급) | Step 1 |
| 2. 자식 식별 + flowRange 평행 이동 | `E` 다음 자식들의 flowRange paragraph 인덱스를 `E.flowRange.startParaIndex` 만큼 차감 (char offset 부분은 그대로 유지) | Step 2 |
| 3. 새 PermanentPage `E'` 생성 (PageId 승계) | `id = E.id`, `flow = TextFlow(추출 paragraphs)`, `pageSettings = E.pageSettings` 사본 | Step 3 |
| 4. 자식 이동 | translated child 들을 `E'` 의 `ephemeralPageIds` 로 이동 + flowRange 갱신 | Step 4 (replace) |
| 5. 부모 `P` 갱신 | paragraph split 결과 P 가 보유해야 할 paragraph 들 (split 의 앞 부분 + 추출 영역 이전 paragraph 들) 만 잔존, `E` 와 그 이후 자식 제거 | Step 5 |
| 6. Document 갱신 | `Document.pages` 에서 `E` 인스턴스 → `E'` 인스턴스 교체 | Step 6 |

### 7.3 격상 후 cascading reflow

Step 7 (post-promotion) 에서 `reflowPermanentPage(committedDocument, E')` 를 호출합니다. `E'` 가 새 PermanentPage 로서 자기 contentArea 와 paragraph 들을 검증하며, 필요 시 새 자식 EphemeralPage 를 생성합니다 (§4). 이 cascading 은 `E'` 의 자식 chain 안에서만 발생하며, `P` 또는 다른 PermanentPage 에 영향 0.

### 7.4 실패 / 부분 적용 처리

격상은 atomic transaction 입니다. Step 1 ~ 6 중 어느 단계라도 invariant 위반 또는 예외 발생 시 `transaction.rollback()` 으로 모든 stage 변경이 폐기되고 `PromotionFailureException` 이 throw 됩니다.

**검증 항목** (Step 6 후 commit 전):

| 검증 | 실패 조건 |
|------|----------|
| I-FP1 (paragraph 인스턴스 분리) | 추출된 paragraph 가 `updatedP.flow.paragraphs` 에 잔존 (객체 동일성 / IdentityHashMap) |
| I-TF4 (paragraph 단일 owner) | 동일 paragraph 인스턴스가 두 TextFlow 의 paragraphs 에 동시 등장 |
| I-D7 (Document ParagraphId 유일) | paragraph split 결과 발급된 새 ParagraphId 가 Document 안 기존 ParagraphId 와 충돌 |
| I-D8 (Document RunId 유일) | run split 결과 발급된 새 RunId 가 Document 안 기존 RunId 와 충돌 |
| I-FP3 (PageId 승계) | `ePrime.id != E.id` |
| I-PP4 (자식 flowRange char-level 정렬) | translated child 들의 flowRange 가 char-level 인접 결합 미달성 또는 음수 인덱스 |
| I-EP4 (char range 부모 흐름 안 유효) | translated child 의 `(endParaIndex, endCharInPara)` 가 `extractedParas` 의 char range 범위 초과 |
| I-D4 (sequence 일치) | `Document.pages` 안 자식 위치가 `E'.ephemeralPageIds` 순서와 어긋남 |

위반 시 `validatePromotionInvariants` 가 예외를 throw 하여 catch → rollback.

`PromotionFailureException` 의 처리 정책 (Editor 가 사용자에게 표시 / 재시도 등) 은 Editor spec 영역.

---

## 8. 페이지 나누기 (Page Split)

### 8.1 트리거 (Editor 호출)

사용자가 명시 액션 (메뉴 / 단축키 / 툴바 버튼) 으로 페이지 나누기를 호출하면 Editor 가 `LayoutEngine.split(document, permanentPageId, splitParaIndex, splitOriginPageId, cursorCharOffset)` 를 호출합니다.

**입력 파라미터**:

| 파라미터 | 의미 |
|---------|------|
| `permanentPageId` | 분할 대상 PermanentPage `P` 의 PageId. cursor 가 EphemeralPage 에 있었더라도 Editor 는 부모 PermanentPage 로 resolve 후 호출 |
| `splitParaIndex` | 분할 위치의 paragraph 인덱스 (P.flow.paragraphs 안 0-based). `[0 .. splitParaIndex - 1]` 이 P 에 잔존, `[splitParaIndex .. end]` 가 새 P' 로 이동 |
| `splitOriginPageId` | cursor 가 위치한 페이지의 PageId (P 자체 또는 P 의 자식 EphemeralPage). overlay 분배의 분할선 Y 좌표 산출 anchor |
| `cursorCharOffset` | cursor 의 charOffset. 분할선 Y 산출에 사용 |

LayoutEngine 은 분할을 atomic transaction 으로 실행합니다. 분할 후 P 와 새 PermanentPage P' 가 각각 자기 흐름 / 자식 EphemeralPage chain / overlay 를 보유하며, [Domain Model invariant I-FP5](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.4) (PermanentPage 사이의 흐름 격리) 가 만족됩니다.

### 8.2 사전 조건 / paragraph 경계 정렬

분할은 **paragraph 경계에서만** 실행됩니다. 즉 `splitParaIndex` 위치에서 P.flow.paragraphs 가 두 부분으로 정확히 나뉩니다. 분할 위치가 paragraph 중간 (charOffset 이 paragraph 끝도 아니고 시작도 아닌) 인 경우, Editor 가 `LayoutEngine.split` 호출 전에 paragraph 자체를 두 paragraph 로 split (새 ParagraphId 발급) 하여 분할 인덱스가 paragraph 경계에 정렬되도록 보장합니다 (Editor §8.4.1). LayoutEngine 은 호출 시점에 이미 paragraph 경계에서의 분할을 가정합니다.

이 paragraph 경계 정렬 정책은 분할 알고리즘을 단순화하는 핵심 invariant 입니다 — 자식 EphemeralPage 의 `flowRange` 가 char-level 정의를 가지더라도 (I-EP3, I-EP4), paragraph 경계 분할은 자식 EphemeralPage 의 char range 도 paragraph 경계로 자연 정렬되도록 합니다 (자식의 flowRange 가 분할 paragraph 의 char 중간을 가로지르지 않음).

### 8.3 atomic 알고리즘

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
        // Step 1: 분할선 Y 좌표 산출 (Page-local EMU, splitOriginPageId 좌표계)
        val splitLineY: Long = computeCursorPageLocalY(
            document, splitOriginPageId, cursorParagraphIndex(document, splitOriginPageId, P, splitParaIndex),
            cursorCharOffset)
        // 분할선 Y 는 cursor 가 표시되는 페이지 (P 또는 P 의 자식 EphemeralPage) 의 Page-local 좌표계 안 값.
        // 다음 Step 의 overlay 분배 비교 시 같은 페이지의 overlay 만 비교 (overlay 도 그 페이지의 Page-local 좌표).

        // Step 2: paragraph 분할
        val paragraphsForP   = P.flow.paragraphs.subList(0, splitParaIndex).toList()
        val paragraphsForPP  = P.flow.paragraphs.subList(splitParaIndex, P.flow.paragraphs.size).toList()

        // Step 3: 자식 EphemeralPage 분배 (paragraph 경계 기준 — paragraph 중간 분할 없음, I-EP3 자연 만족)
        val childrenForP   = mutableListOf<EphemeralPage>()
        val childrenForPP  = mutableListOf<EphemeralPage>()
        for (childId in P.ephemeralPageIds)
            val child = document.getPage(childId) as EphemeralPage
            // child.flowRange 가 paragraphs[0..splitParaIndex] 또는 paragraphs[splitParaIndex..end] 중 어디에 속하는지 판정.
            // paragraph 경계 정렬 (§8.2) 가정: child 의 flowRange 가 splitParaIndex 를 char-level 로 가로지르지 않음.
            if child.flowRange.endParaIndex <= splitParaIndex
                // 전반부 — P 에 잔존 (flowRange 그대로)
                childrenForP.add(child)
            elif child.flowRange.startParaIndex >= splitParaIndex
                // 후반부 — P' 로 이동 (flowRange paragraph index 평행 이동: index -= splitParaIndex, char offset 유지)
                val translated = child.copy(flowRange = FlowRange(
                    startParaIndex   = child.flowRange.startParaIndex - splitParaIndex,
                    startCharInPara  = child.flowRange.startCharInPara,
                    endParaIndex     = child.flowRange.endParaIndex   - splitParaIndex,
                    endCharInPara    = child.flowRange.endCharInPara))
                childrenForPP.add(translated)
            else
                // 분할 인덱스가 child 의 flowRange 안 — paragraph 경계 정렬 (§8.2) 가정 위반
                throw SplitFailureException(
                    "Child EphemeralPage $childId straddles split boundary (boundary alignment violated)")

        // Step 4: overlay 분배 (분할선 Y 기준)
        // P 와 P' 의 overlays 모두 splitOriginPageId 의 좌표계가 아니라 각 페이지 자기 좌표계
        // 본 단순화에서는 P 의 overlays 를 분할선 Y 와 비교하여 P / P' 로 분배
        // (P' 의 overlays 는 새 페이지로 이동하므로 Y 좌표 평행 이동 필요)
        val overlaysForP   = mutableListOf<PageElement>()
        val overlaysForPP  = mutableListOf<PageElement>()
        for (overlay in P.overlays)
            val centerY = overlay.bounds.top + overlay.bounds.height / 2
            when
                overlay.bounds.bottom <= splitLineY ->
                    overlaysForP.add(overlay)        // 분할선 위 — P 잔존
                overlay.bounds.top >= splitLineY ->
                    overlaysForPP.add(overlay.translatedY(-splitLineY))  // 분할선 아래 — P' 이동
                centerY < splitLineY ->
                    overlaysForP.add(overlay)        // 교차 + center 위 — P 잔존 (기본 정책)
                else ->
                    overlaysForPP.add(overlay.translatedY(-splitLineY))  // 교차 + center 아래 — P' 이동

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

        // Step 7: 자식 EphemeralPage 인스턴스 갱신 (P 자식들은 유지, P' 자식들은 평행 이동된 flowRange 로 replace)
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

### 8.4 분할선 Y 좌표 산출

분할선 Y 는 cursor 가 표시되는 페이지 (`splitOriginPageId`) 의 Page-local 좌표계 안에서 cursor 의 Y 위치입니다. 본 좌표는 §10.1 의 `resolveCaretPosition` 알고리즘으로 산출 가능하지만, 페이지 나누기 전용 query `queryCursorPageLocalPosition` 으로 wrap 하여 Editor 가 호출합니다.

```
fun queryCursorPageLocalPosition(
    document: Document,
    pageId: PageId,
    paragraphId: ParagraphId,
    charOffset: Int
): PointEMU?
    //  resolveCaretPosition 으로 cursor 의 (PageId, RectEMU, baseline) 산출
    val caret = resolveCaretPosition(document, paragraphId, charOffset) ?: return null
    require(caret.pageId == pageId)  // displayPage 일치 검증
    return PointEMU(caret.rect.x, caret.rect.y)
```

분할선 Y 는 `caret.rect.y` 를 사용합니다 — line 의 top 을 분할선으로 삼아 cursor 가 위치한 line 이 P' 로 이동하도록 합니다. cursor 자체는 P' 의 첫 paragraph 의 charOffset 0 으로 이동되므로 (Editor §8.4.3), cursor 의 line 자체는 P' 안 첫 line 으로 사상되어 시각적 일관성 유지.

### 8.5 overlay 분배 정책

§8.3 Step 4 의 overlay 분배는 다음 정책을 따릅니다.

| 위치 관계 | 분배 |
|----------|------|
| `bounds.bottom <= splitLineY` | P 에 잔존 (좌표 변경 없음) |
| `bounds.top >= splitLineY` | P' 로 이동 (Y 좌표 평행 이동: `bounds.top -= splitLineY`) |
| 분할선과 교차 + `bounds.center.y < splitLineY` | P 에 잔존 (기본 정책) |
| 분할선과 교차 + `bounds.center.y >= splitLineY` | P' 로 이동 (Y 좌표 평행 이동) |

분할선 교차 케이스의 정밀 옵션 (예: 큰 도형 / 손글씨 stroke 의 사용자 선택) 은 향후 보강 영역입니다. 본 spec 은 center.y 기반 기본 정책만 정의합니다.

### 8.6 cascading reflow

§8.3 Step 8 에서 `reflowPermanentPage(P_new)` 와 `reflowPermanentPage(P')` 를 차례로 호출합니다.

- **`reflowPermanentPage(P_new)`**: 분할 후 P 의 paragraph 가 줄어들었으므로 P 의 자식 EphemeralPage 들이 빈 범위로 수렴할 가능성이 있습니다 (§5 의 자동 소멸 트리거).
- **`reflowPermanentPage(P')`**: P' 가 새 PermanentPage 로서 자기 contentArea 와 paragraph 들을 검증하며, 필요 시 새 자식 EphemeralPage 를 생성합니다 (§4 의 자동 생성 트리거).

이 cascading 은 P_new 와 P' 의 자식 chain 안에서만 발생하며, 다른 PermanentPage 에 영향 0 (§6.4 의 PermanentPage 사이의 흐름 격리).

### 8.7 atomicity / 실패 처리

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

## 9. 페이지 합치기 (Page Merge)

### 9.1 트리거 (Editor 호출)

사용자가 명시 액션 (페이지 사이 "합치기" 버튼) 으로 페이지 합치기를 호출하면 Editor 가 `LayoutEngine.merge(document, anchorPermanentPageId, mergedPermanentPageId)` 를 호출합니다.

**입력 파라미터**:

| 파라미터 | 의미 |
|---------|------|
| `anchorPermanentPageId` | 결합 대상 anchor PermanentPage (앞) 의 PageId — pageSettings 와 정체성 보존 |
| `mergedPermanentPageId` | 결합 대상 merged PermanentPage (뒤) 의 PageId — anchor 에 흡수되어 제거 |

LayoutEngine 은 합치기를 atomic transaction 으로 실행합니다. 합치기 후 anchor 의 흐름이 `anchor.flow ++ merged.flow` 로 결합되며, merged 인스턴스는 `Document.pages` 에서 제거됩니다.

### 9.2 사전 조건

| 조건 | 검증 |
|------|------|
| anchor, merged 모두 PermanentPage | `is PermanentPage` 검증 |
| anchor 와 merged 가 인접 | `Document.pages` 안에서 anchor 의 자식 chain 직후에 merged 가 위치 (즉 anchor 다음 페이지 = anchor 의 첫 자식 EphemeralPage 또는 anchor 자식이 없으면 merged 자체) |
| merged 가 anchor 의 자식이 아님 | merged 는 PermanentPage 이므로 자명 만족 |

조건 위반 시 `MergeFailureException` throw.

### 9.3 atomic 알고리즘

**의사코드**:

```
fun merge(
    document: Document,
    anchorPermanentPageId: PageId,
    mergedPermanentPageId: PageId
): Document  // throws MergeFailureException
    //  Pre-condition 검증
    val anchorPermanentPage = document.getPage(anchorPermanentPageId) as? PermanentPage
        ?: throw MergeFailureException("Page $anchorPermanentPageId is not PermanentPage")
    val mergedPermanentPage = document.getPage(mergedPermanentPageId) as? PermanentPage
        ?: throw MergeFailureException("Page $mergedPermanentPageId is not PermanentPage")
    require(isAdjacent(document, anchorPermanentPage, mergedPermanentPage)) {
        "Pages $anchorPermanentPageId and $mergedPermanentPageId are not adjacent" }

    val transaction = document.beginTransaction()
    try
        // Step 1: overlay 평행 이동 거리 산출
        // merged 의 overlays 가 합쳐진 anchor 좌표계 안에서 위치해야 하는 Y 거리 산출
        // = anchor.contentArea 의 가시 높이 + anchor 의 자식 EphemeralPage 들의 누적 contentArea 높이
        // 즉 anchor 의 paragraphs 가 차지하는 전체 vertical extent (anchor 자체 + 자식 chain)
        val deltaY: Long = computeCumulativeContentHeight(document, anchorPermanentPage)
        // computeCumulativeContentHeight 는 anchor.contentArea.top +
        //    sum(anchor.flow.paragraphs.height) + sum(자식 EphemeralPage 의 contentArea.top + 자식의 paragraph 높이)
        // 단순화: cascading reflow 후 boundary 안에 정확히 분배되므로,
        //   합쳐진 paragraph sequence 의 마지막 paragraph 가 차지하는 Y 위치가 곧 deltaY
        // 정확한 산출은 LayoutEngine 의 cumulative height query 가 수행 (§9.4)

        // Step 2: paragraph 결합
        val mergedParagraphs = anchorPermanentPage.flow.paragraphs + mergedPermanentPage.flow.paragraphs

        // Step 3: ephemeralPageIds 결합 (merged 의 자식들이 anchor 자식 chain 끝에 append)
        val mergedEphemeralPageIds = anchorPermanentPage.ephemeralPageIds + mergedPermanentPage.ephemeralPageIds

        // Step 4: overlays 결합 (merged 의 overlays 를 anchor 좌표계로 평행 이동)
        val translatedMergedOverlays = mergedPermanentPage.overlays.map { it.translatedY(deltaY) }
        val combinedOverlays = anchorPermanentPage.overlays + translatedMergedOverlays

        // Step 5: 새 anchor 인스턴스 (merged 의 PageSettings 는 무시 — anchor.pageSettings 우선, §9.5)
        val combinedAnchor = anchorPermanentPage.copy(
            flow = TextFlow(mergedParagraphs),
            ephemeralPageIds = mergedEphemeralPageIds,
            overlays = combinedOverlays)
        transaction.replacePage(anchorPermanentPage.id, combinedAnchor)

        // Step 6: merged 인스턴스 제거
        // merged 의 자식 EphemeralPage 들은 Document.pages 안에서 그대로 잔존하지만,
        //   이제 combined anchor 의 자식 chain 의 일부로 sequence 위치는 merged 가 있던 자리에 그대로 (I-D4 만족)
        transaction.removePage(mergedPermanentPage.id)

        // Pre-commit invariant 검증
        val staged = transaction.preview()
        validateMergeInvariants(staged, combinedAnchor)

        transaction.commit()
    catch (e: Exception)
        transaction.rollback()
        throw MergeFailureException("Atomic merge failed", e)

    // Step 7 (post-merge): cascading reflow on combined anchor
    // anchor 의 paragraph 가 늘어났으므로 자식 EphemeralPage 들의 boundary 검증 / 추가 자식 생성 필요 가능
    val committed = transaction.committedSnapshot()
    return reflowPermanentPage(committed, committed.getPage(anchorPermanentPage.id) as PermanentPage)
```

`mergedPermanentPage.overlays.map { it.translatedY(deltaY) }` 는 merged 좌표계에서 anchor 좌표계로의 평행 이동입니다 — merged 의 overlay 가 merged 의 (0, 0) 기준이었다면 anchor 좌표계에서는 (0, deltaY) 부근에 위치합니다.

`removePage(mergedPermanentPage.id)` 는 merged 인스턴스만 제거하며, merged 의 자식 EphemeralPage 들은 Document.pages 에 그대로 잔존합니다 — 이들은 이미 Step 3 에서 combinedAnchor.ephemeralPageIds 에 등록되었으므로 combinedAnchor 의 자식 chain 의 일부로 자연 합류합니다.

### 9.4 cumulative content height query

§9.3 Step 1 의 `deltaY` 산출은 다음 공식을 사용합니다:

```
fun computeCumulativeContentHeight(
    document: Document, P: PermanentPage
): Long
    //  anchor 자체의 contentArea 안 paragraph 분배 결과 마지막 paragraph 의 bottom Y
    val pBoundary = boundaryMetricCache.getOrCompute(P.id)
    val lastParaInPBottom: Long = pBoundary.lastFitParagraphBottomEmu
    // 즉 P 의 contentArea 안에 fit 되는 마지막 paragraph 의 contentArea-relative bottom

    //  + 자식 EphemeralPage 들의 누적 contentArea 높이 (각 자식의 contentArea.height)
    var sum = lastParaInPBottom + (P.pageSettings.pageSize.heightEmu - pBoundary.contentAreaBottom)
    // 위 식은 P 의 contentArea 끝부터 P 의 페이지 끝까지의 여백 + 다음 페이지 시작점 보정 단순화
    for (childId in P.ephemeralPageIds)
        val child = document.getPage(childId) as EphemeralPage
        val childContentArea = computeContentArea(child.pageSettings)
        sum += childContentArea.height
    return sum
```

본 단순화 공식은 페이지 합치기 직전 시점에 anchor 의 boundary metric 캐시 (§12.3) 가 최신 상태임을 가정합니다. cascading reflow 직후 (각 사용자 액션 종료 시점) 이 가정이 만족되므로, 합치기 호출 시점의 deltaY 는 정확합니다.

### 9.5 PageSettings 충돌 정책

anchor 와 merged 의 PageSettings 가 다를 경우 **anchor 의 PageSettings 가 우선**되며 merged 의 PageSettings 는 합치기 결과에서 유실됩니다. 이는 사용자 의도가 "anchor 에 merged 의 흐름을 합친다" 이므로, 합쳐진 페이지가 anchor 의 시각 정체성을 유지하는 것이 자연스러운 해석입니다.

PageSettings 차이로 인해 merged 의 paragraph 가 anchor 의 contentArea 안에 다른 방식으로 분배될 수 있습니다 (예: anchor 가 A4, merged 가 A5 였다면 합쳐진 anchor 의 A4 contentArea 에 모든 paragraph 가 다시 분배). cascading reflow (§9.3 Step 7) 가 이 재분배를 자동 처리합니다.

### 9.6 cascading reflow

§9.3 Step 7 에서 `reflowPermanentPage(combinedAnchor)` 를 호출합니다. anchor 의 paragraph 가 늘어났으므로:

- anchor 자체의 contentArea 안에 fit 되지 않는 paragraph 는 자식 EphemeralPage 로 이동 (§4 자동 생성).
- 기존 merged 의 자식 EphemeralPage 들은 combinedAnchor 의 자식 chain 의 일부로서 boundary 검증을 받음. 일부 자식이 합쳐진 분배에서 빈 범위로 수렴하면 §5 자동 소멸.
- 필요 시 새 자식 EphemeralPage 가 추가 생성될 수 있음.

이 cascading 은 combinedAnchor 의 자식 chain 안에서만 발생하며, 다른 PermanentPage 에 영향 0.

### 9.7 atomicity / 실패 처리

페이지 합치기는 atomic transaction 입니다. Step 1 ~ 6 중 어느 단계라도 invariant 위반 또는 예외 발생 시 `transaction.rollback()` 으로 모든 stage 변경이 폐기되고 `MergeFailureException` 이 throw 됩니다.

**검증 항목** (Step 6 후 commit 전):

| 검증 | 실패 조건 |
|------|----------|
| I-D2 (`pages.first()` PermanentPage) | anchor 가 그대로 PermanentPage 잔존, merged 만 제거 |
| I-D3 (모든 EphemeralPage 1 개의 부모) | merged 의 자식들이 combinedAnchor 의 자식으로 정확히 합류 |
| I-D4 (`Document.pages` 순서 = `ephemeralPageIds` 순서) | combinedAnchor 직후 anchor 의 자식 chain + merged 의 자식 chain (순서 보존) |
| I-PP3 / I-PP4 (자식 viewport coverage / 정렬) | combinedAnchor.flow.paragraphs 가 combinedAnchor 자체 + 자식 chain 의 viewport 들과 정확 일치, 자식 flowRange 정렬 |
| I-FP5 (PermanentPage 흐름 격리) | 다른 PermanentPage 들과의 격리는 그대로 보존 (combinedAnchor 안에서만 paragraph 결합) |

위반 시 `validateMergeInvariants` 가 예외를 throw 하여 catch → rollback.

`MergeFailureException` 의 처리 정책은 Editor spec 영역.

### 9.8 보조 데이터 타입

```kotlin
/** 페이지 나누기 실패 시 throw. atomic transaction 의 모든 stage 변경이 폐기됨. */
class SplitFailureException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/** 페이지 합치기 실패 시 throw. atomic transaction 의 모든 stage 변경이 폐기됨. */
class MergeFailureException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
```

---

## 10. cursor / selection 위치 보존

### 10.1 paragraph 위치 query (Editor → LayoutEngine)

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
        left = contentArea.left + xOffsetEmu,
        top = contentArea.top + paragraphTopInDisplayPage + lineTopOffset,
        width = CARET_WIDTH_EMU,
        height = lineLayout.lines[lineIndex].lineHeight)

    return CaretPosition(displayPage.id, caretRect, baseline)
```

`findChildEphemeralForParaIndex` 는 `P.ephemeralPageIds` 를 순회하면서 `child.flowRange.startParaIndex <= paraIndex < child.flowRange.endParaIndex` 인 자식 EphemeralPage 를 반환합니다 (I-PP4 가 인접 결합 보장이므로 정확히 1개 매칭).

`locateOffsetInLineLayout` 은 `ParagraphLineLayout.findLineIndexForOffset(charOffset)` 으로 line 인덱스 산출 후, line 안의 segment 들을 순회하면서 segment 의 누적 폭 + segment 안의 부분 폭 (`textMeasurement.measureTextWidth(format, text, segStart, charOffsetInSeg)`) 으로 X 좌표 산출.

### 10.2 reflow 시 cursor 의 (paragraphId, charOffset) 보존 정책

cursor 의 식별은 (paragraphId, charOffset) 으로 표현되며, paragraph 가 다른 EphemeralPage 로 이동하거나 부모 PermanentPage 와 자식 EphemeralPage 사이를 이동해도 (paragraphId, charOffset) 자체는 불변입니다 (paragraphId 는 ParagraphId 기반 — Reflow 가 paragraph 인스턴스 식별을 변경하지 않음).

reflow 후 caret 의 화면 좌표가 필요한 경우 Editor 가 `resolveCaretPosition` 을 다시 호출하여 갱신된 (PageId, RectEMU) 를 얻습니다. LayoutEngine 은 cursor 자체를 보유하지 않으며, query API 만 제공합니다.

selection 영역은 (startParagraphId, startCharOffset, endParagraphId, endCharOffset) 으로 표현되며, LayoutEngine 은 `resolveSelectionBounds` 로 한 selection 이 걸치는 모든 PageId × RectEMU 의 list 를 반환합니다 (selection 이 PermanentPage / EphemeralPage 경계를 가로지르는 경우 여러 PageId 에 걸친 다중 RectEMU 반환).

---

## 11. Hit Test

### 11.1 (PageId, PointEMU) → (paragraph, run, charOffset)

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
        x = pointPageLocal.x - contentArea.left,
        y = pointPageLocal.y - contentArea.top)

    var accumulatedY = 0L
    for ((i, paragraph) in paragraphs.withIndex())
        val lineLayout = getOrComputeLineLayout(paragraph, contentArea.width)
        val paraHeight = paragraph.format.spaceBefore +
                         lineLayout.totalHeight +
                         paragraph.format.spaceAfter
        if pointInContent.y < accumulatedY + paraHeight
            //  이 paragraph 안에 hit
            val yInPara = pointInContent.y - accumulatedY - paragraph.format.spaceBefore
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

### 11.2 (PageId, PointEMU) → PageElement (overlays, zOrder 역순)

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

### 11.3 통합 hit test 우선순위

Editor 의 일반적인 호출 패턴 (참고용):

1. `hitTestOverlay()` — overlays 우선 (UI element 가 텍스트 위에 있는 경우)
2. `hitTestText()` — 없으면 텍스트 hit test

이 우선순위 자체는 Editor spec 영역. LayoutEngine 은 두 API 를 독립적으로 제공.

---

## 12. 캐싱 정책

### 12.1 Paragraph.bounds / lineLayout 캐시

**키**: `ParagraphId` × `contentWidthEmu` (paragraph format / runs 변경 시 contentWidthEmu 가 같아도 무효화 필요 → 키에 paragraph 의 immutable hash 포함 권장).

**값**: `ParagraphLineLayout` (line break 결과 + totalHeight + 각 line 의 baseline / segments).

**무효화 트리거**:

| 트리거 | 무효화 대상 |
|--------|------------|
| `paragraph.runs` 변경 (텍스트 입력 / 삭제) | 해당 paragraphId 캐시 |
| `paragraph.format` 변경 (alignment / lineSpacing / indent / fontSize 등) | 해당 paragraphId 캐시 |
| `pageSettings` 변경 (margins / pageSize) → contentWidthEmu 변경 | 해당 PermanentPage 의 모든 paragraph 캐시 |
| `ITextMeasurement` 구현 변경 (DPI / 폰트 변경) | 전체 캐시 |

### 12.2 Run baseline 캐시

**책임 위임**: Run baseline / 텍스트 높이 캐시는 LayoutEngine 자체가 보유하지 않습니다. `ITextMeasurement` 구현체 (Presentation Layer 의 `AndroidTextMeasurement`) 가 PaintPool / FontMetrics 단위로 자체 캐시를 관리하며, LayoutEngine 은 매 호출마다 `ITextMeasurement.getBaselineOffset(format)` / `getTextHeight(format)` 을 그대로 위임 호출합니다 (DIP — 측정 비용 최적화는 측정 abstraction 의 책임).

**키 (ITextMeasurement 측 권장)**: `TextFormat` hash.

**값 (ITextMeasurement 측 권장)**: `getBaselineOffset(format)` / `getTextHeight(format)` 결과 (Android Paint.getFontMetrics() 비용 회피).

**무효화 트리거**: `ITextMeasurement` 구현체 자체의 정책 — 폰트 / DPI 변경 시. LayoutEngine 측은 별도 무효화 액션 불필요.

### 12.3 Page boundary metric 캐시

**키**: `PageId`.

**값**: `contentArea: RectEMU`, `computeFitRange` 결과 인덱스, paragraph 누적 Y 오프셋 list.

**무효화 트리거**:

| 트리거 | 무효화 대상 |
|--------|------------|
| `pageSettings` 변경 | 해당 PageId + (PermanentPage 인 경우) 모든 자식 EphemeralPage |
| `flow.paragraphs` 변경 (PermanentPage) | 해당 PermanentPage + 모든 자식 EphemeralPage |
| `flowRange` 변경 (EphemeralPage) | 해당 EphemeralPage |

### 12.4 무효화 트리거 정리

| 변경 | §12.1 | §12.2 | §12.3 |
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

## 13. 인터페이스 (Kotlin 시그니처)

### 13.1 LayoutEngine interface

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
     * 6-step (§7.2) 을 atomic 으로 실행 — E.flowRange 가 paragraph 경계로 정렬되지 않은 char range 인 경우
     * Step 1 에서 char range 단위 paragraph split (paragraph A → A1 + A2, 새 ParagraphId 발급) 을 함께 수행.
     * 후속 cascading reflow 까지 수행한 Document 반환.
     */
    @Throws(PromotionFailureException::class)
    fun promote(
        document: Document,
        ephemeralPageId: PageId,
        newOverlay: PageElement
    ): Document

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
    val charOffset: Int          // paragraph 안 charOffset (run 경계 무관)
)
```

### 13.2 LayoutEngineImpl (Domain Layer 위치)

LayoutEngine 의 표준 구현체. Domain Layer 에 위치하며, `android.graphics.*` 등 플랫폼 타입에 의존하지 않습니다.

```kotlin
class LayoutEngineImpl(
    private val textMeasurement: ITextMeasurement,
    private val lineBreaker: ILineBreaker,
    private val cacheConfig: LayoutCacheConfig = LayoutCacheConfig.default()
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

### 13.3 ITextMeasurement interface (Presentation Layer 구현)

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

### 13.4 ILineBreaker interface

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

## 14. 책임 분배 (모델 / LayoutEngine / Editor / Renderer)

본 명세는 LayoutEngine 의 동적 알고리즘만 다룹니다. 모델 / Editor / Renderer 의 책임 경계는 다음과 같습니다.

| 책임 | 모델 | LayoutEngine | Editor | Renderer |
|------|:----:|:------------:|:------:|:--------:|
| 정적 클래스 구조 / invariant | O | - | - | - |
| layout 계산 (line break / baseline / bounds) | - | O | - | - |
| EphemeralPage 자동 생성 / 소멸 | - | O | - | - |
| Reflow (paragraph 변경 시 cascading) | - | O | - | - |
| 격상 (Promotion) atomic transaction | - | O | - | - |
| 페이지 나누기 (Split) atomic transaction | - | O | - | - |
| 페이지 합치기 (Merge) atomic transaction | - | O | - | - |
| 격상 트리거 detection (overlays 추가 시점 감지) | - | - | O | - |
| 페이지 나누기 / 합치기 사용자 액션 dispatch (paragraph 경계 정렬 포함) | - | - | O | - |
| cursor / selection 상태 보유 | - | - | O | - |
| cursor / selection 의 좌표 query | - | O (API 제공) | O (호출) | - |
| Hit test 1차 매핑 (좌표 → paragraph / overlay) | - | O | - | - |
| Hit test 2차 (element 안 정밀 hit) | - | - | - | (각 element 모듈) |
| EMU → pixel 변환 (DPI 적용) | - | - | - | O |
| paragraph + overlays 화면 합성 (zOrder) | - | - | - | O |
| ITextMeasurement 플랫폼 구현 | - | - | - | O (Presentation Layer) |
| `.dnote` 직렬화 / 역직렬화 | - | - | - | (Data Layer / Serializer) |

---

## 15. 본 명세의 범위

본 문서는 **LayoutEngine 의 동적 알고리즘과 인터페이스 시그니처**만 명세합니다. 다음은 별도 명세 영역입니다.

- **Domain Model 정적 구조**: 클래스 / 식별자 / 좌표 타입 / invariant — [Domain Model v0.6](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.6)
- **Editor 호출 패턴 명세**: 격상 트리거 detection 시점 / 인스턴스 교체 프로토콜 / cursor 상태 보유 / Backspace 영향 범위 강제
- **RenderingPipeline 합성 알고리즘 명세**: PermanentPage.flow + EphemeralPage.flowRange 결합 렌더링 / overlays zOrder 합성 / EMU → pixel 변환
- **`.dnote` schema 직렬화 형식 명세**: sealed class discriminator / 식별자 raw 값 형식 / forward compatibility
- **테스트 전략 명세**: invariant 정적 검증 / 격상·페이지 나누기·페이지 합치기 알고리즘 단위 테스트 / cascading reflow 테스트 / 시각 회귀
- **line 단위 page split 정책**: paragraph 가 page boundary 를 넘는 경우 (현재 paragraph 단위 분할만 지원)
- **페이지 나누기 시 overlay 분할선 교차 케이스 정밀 옵션**: 큰 도형 / 손글씨 stroke 의 사용자 선택 (§8.5 의 center.y 기반 기본 정책 외)
- **Hyphenation / word-wrap 정책의 다양화**: 다국어 line break 규칙 (ICU 활용 등)

---

## 16. 참고

### 16.1 관련 코드 위치

| 모듈 | 절대 경로 |
|------|-----------|
| LayoutEngine 인터페이스 | `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt` |
| LayoutEngineImpl 구현체 | `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngineImpl.kt` |
| ITextMeasurement | `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/domain/layout/ITextMeasurement.kt` |
| ILineBreaker | `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/domain/layout/ILineBreaker.kt` |
| 좌표 변환 SSoT | `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/domain/layout/CoordinateSystem.kt` |
| ParagraphLineLayout 모델 | `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/domain/layout/model/ParagraphLineLayout.kt` |

본 명세의 인터페이스 시그니처는 Page-First 도메인 모델 도입 시점의 목표 설계입니다.

### 16.2 관련 명세

- [Domain Model Specification v0.4](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.4) — Page / PermanentPage / EphemeralPage / TextFlow / FlowRange / Paragraph / Run / PageElement 정적 구조 및 invariant

---

**문서 종료**
