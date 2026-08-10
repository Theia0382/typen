# Docunote Renderer Specification v0.6

## 메타데이터

| 항목 | 내용 |
|------|------|
| Version | 0.6 |
| Date | 2026-05-28 |
| Status | Stable |
| Editor | android-developer (Claude) |
| Scope | Renderer 시각화 동작 (단일 `renderPage` entry point / 합성 순서 / sub-renderer 분배 / 매체별 처리 / 좌표 변환 / 캐싱 / page-local viewport clip / page-by-page translate) |
| Related Specs | [Domain Model v0.6](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.6), [LayoutEngine v0.4](/Docs/Specs/layout-engine/docunote-layout-engine-spec-v0.4), [Editor v0.6](/Docs/Specs/editor/docunote-editor-spec-v0.6) |

---

## 1. Overview

### 1.1 목적

Docunote 의 **Renderer 시각화 동작**을 정의합니다. 본 명세는 [Domain Model v0.6](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.6) 의 정적 구조와 [LayoutEngine v0.4](/Docs/Specs/layout-engine/docunote-layout-engine-spec-v0.4) 의 layout 결과 위에서 Renderer 가 책임지는 동작 — 매체 무관 단일 `renderPage` entry point, Page 단위 합성 순서, sub-renderer 분배 (Text / Stroke / Shape / Image / Background), 매체별 처리 (Screen / PDF / Thumbnail), EMU ↔ pixel/point 변환, 캐싱, page-by-page translate (Canvas content 좌표계 안 page 별 좌표계 분리) — 을 다룹니다.

본 명세는 Renderer 의 시그니처 / 합성 알고리즘에 한정합니다. 다음은 별도 명세 영역입니다 (§14 참조).

- Domain Model 정적 구조 (클래스 / invariant) — [Domain Model v0.6](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.6)
- LayoutEngine 동적 알고리즘 (Layout / Reflow / Promotion atomicity / Hit Test / 캐싱) — [LayoutEngine v0.4](/Docs/Specs/layout-engine/docunote-layout-engine-spec-v0.4)
- Editor 사용자 입력 → 모델 변경 — [Editor v0.6](/Docs/Specs/editor/docunote-editor-spec-v0.5)
- `.dnote` 직렬화 형식
- Library 모듈 (Index / Thumbnail 캐시 자체)
- PdfExporter 구현 / SAF 통합 (Renderer 와의 협력만 명시, §12.2)
- 테스트 전략 (시각 회귀 PSNR / SSIM 등)

### 1.2 책임 범위

Renderer 는 Domain Model + LayoutEngine 의 결과 위에서 다음 시각화 동작을 책임집니다.

| 책임 | 설명 |
|------|------|
| **A. 단일 `renderPage` entry point** | 화면 / PDF / 썸네일 모두 동일 entry point. 매체 차이는 `RenderMediaContext` 만으로 표현 |
| **B. Page 단위 합성 순서** | Background → TextFlow → overlays (zOrder ascending) 의 결정론적 순서 |
| **C. PermanentPage / EphemeralPage 분기** | PermanentPage 는 자기 `flow.paragraphs` 전체, EphemeralPage 는 부모 `flow.paragraphs[flowRange]` viewport |
| **D. Sub-renderer 분배** | Text / Stroke / Shape / Image / Background 각각 SRP 단위 위임 |
| **E. 매체별 처리** | Screen (120Hz / Viewport / Dirty rect), PDF (PdfDocument API / 벡터 / 폰트 임베딩), Thumbnail (첫 PermanentPage / WEBP) |
| **F. EMU → pixel / point 변환** | DPI 매체별 적용. Domain 측 EMU 좌표를 매체별 단위로 변환 |
| **G. 캐싱** | Paint Pool / Typeface LRU / Bitmap 캐시. Baseline 캐시는 LayoutEngine 위임 |
| **H. PDF 시각 동등성 보장** | 동일 entry point + 동일 LayoutEngine 결과 + 동일 폰트 + 동일 결정론적 Brush |

### 1.3 핵심 설계 원칙

- **단일 entry point (`renderPage`)**: 매체 무관 동일 함수. 매체별 차이는 `RenderMediaContext` (DPI / clipBounds / dirtyRect / target) 으로만 표현. 매체별 캔버스 변환 트릭 (canvas pre-translate 등) 사용 안 함.
- **Input only consumer**: Renderer 는 Domain Model + LayoutEngine 결과 + 매체 컨텍스트의 함수. Renderer 는 모델을 변경하거나 LayoutEngine 알고리즘을 수행하지 않음. line break / Paragraph.bounds / Run baseline 은 LayoutEngine 의 cache 결과를 그대로 사용.
- **Page 가 영속 모델의 1차 시민**: PermanentPage / EphemeralPage 모두 Document.pages 의 평탄 sequence. Renderer 는 sequence 를 순회하며 각 Page 에 동일 `renderPage` 를 호출. EphemeralPage 의 `flowRange` viewport 도출은 부모 PermanentPage lookup 으로만 표현 (캔버스 변환 0).
- **합성 순서 결정론**: Background → TextFlow → overlays. overlays 는 `zOrder` ascending 정렬, 같은 zOrder 의 안정 tiebreaker 는 list 순서. 매체 무관 동일.
- **EMU 입력 / 매체별 출력**: Renderer 의 input 좌표는 EMU. 매체별 단위 (screen px / PDF point / thumbnail px) 변환은 `RenderMediaContext.dpi` 만으로 결정.
- **Sub-renderer SRP**: Text / Stroke / Shape / Image / Background 각각 독립 인터페이스. 새 element type 추가 시 sub-renderer 추가만 필요 (OCP).
- **Domain Layer 순수성**: Renderer 인터페이스는 Presentation Layer 위치 (`presentation/rendering/`). Renderer 자체는 Android Canvas / Paint / Path API 를 사용 (Presentation 영역 정당). Domain Layer (Document / Page / TextFlow / Paragraph) 는 플랫폼 의존 0.
- **PDF 시각 동등성**: Screen / PDF / Thumbnail 모두 동일 entry point + 동일 LayoutEngine cache + 동일 폰트 + 동일 결정론적 Brush 사용. 매체별 차이는 DPI 만.

### 1.4 관련 명세

본 명세는 다음 세 spec 의 정의를 1차 참조합니다. 본 명세 안에서 세 spec 의 정의를 재명세하지 않으며, 시그니처와 결과 cache 만 사용합니다.

- [Domain Model v0.6](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.6) — `Document`, `Page` (sealed: `PermanentPage` / `EphemeralPage`), `TextFlow`, `FlowRange`, `Paragraph`, `Run`, `PageElement` (sealed: `StrokeElement` / `ShapeElement` / `ImageElement`), `PageSettings`, `RectEMU`, `PointEMU` 정의
- [LayoutEngine v0.4](/Docs/Specs/layout-engine/docunote-layout-engine-spec-v0.4) — `LayoutEngine.computeContentArea`, `LayoutEngine.getLineLayout`, `ParagraphLineLayout`, `ITextMeasurement` 시그니처 및 캐시 의미
- [Editor v0.6](/Docs/Specs/editor/docunote-editor-spec-v0.5) — cursor / selection 의 Domain 식별자 표현 (Renderer 가 Editor 의 cursor / selection 시각화를 담당하므로 식별자 → RectEMU 매핑은 LayoutEngine `resolveCaretPosition` / `resolveSelectionBounds` 로 위임)

### 1.5 좌표계 / 단위

| 항목 | 단위 | 비고 |
|------|------|------|
| Renderer input 좌표 | EMU | LayoutEngine cache + Domain Model 의 `bounds` 모두 EMU |
| Page-local 좌표 원점 | EMU | Page 좌상단 = `(0, 0)` |
| Screen 출력 단위 | px | `px = emu / 914400 * dpi` (디바이스 density) |
| PDF 출력 단위 | PDF point | `point = emu / 12700` (1pt = 1/72 inch, 12,700 EMU = 1 PDF point) |
| Thumbnail 출력 단위 | px | thumbnail dpi (저해상도) 적용 |
| 변환 상수 SSoT | `domain/layout/CoordinateSystem` | `EMU_PER_INCH = 914,400`, `EMU_PER_PT = 12,700`, `EMU_PER_CM = 360,000` |

Renderer 자체는 매체별 DPI 만 보유합니다. EMU 변환 상수는 Domain Layer 의 `CoordinateSystem` 을 그대로 호출합니다 (DRY / SSoT).

---

## 2. 의존 인터페이스

### 2.1 Domain Model 입력

Renderer 는 [Domain Model v0.6](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.6) 의 다음 클래스를 입력으로 받습니다.

- `Document` — `renderDocument` 의 최상위 입력
- `Page` (sealed: `PermanentPage` / `EphemeralPage`) — `renderPage` 의 입력
- `PermanentPage.flow.paragraphs` — TextFlow 합성 입력
- `PermanentPage.ephemeralPageIds` — Document.pages 의 평탄 sequence 와 일관된 자식 chain (Renderer 는 sequence 만 순회)
- `EphemeralPage.flowRange` — 부모 `flow.paragraphs[startParaIndex, endParaIndex)` viewport
- `Page.pageSettings` — Background 산출 / contentArea 산출 / DPI 기반 좌표 변환 입력
- `Page.overlays` — zOrder 합성 입력
- `Run.format`, `Paragraph.format` — TextRenderer 의 Paint 산출 입력

Renderer 는 모델을 변경하지 않습니다. 모든 입력은 immutable 로 가정합니다.

### 2.2 LayoutEngine 결과 (Layout cache)

Renderer 는 [LayoutEngine v0.4](/Docs/Specs/layout-engine/docunote-layout-engine-spec-v0.4) 의 다음 API / cache 를 호출합니다.

| API / cache | 호출 시점 |
|-------------|----------|
| `computeContentArea(pageSettings)` | Page 의 contentArea (margins 적용 후 텍스트 영역) 산출 |
| `getLineLayout(document, paragraphId, contentWidthEmu)` | Paragraph 의 line layout (line break + line height + baseline) 조회 — 캐시 hit 우선 |
| `ParagraphLineLayout` 결과 | 각 line 의 `segments` / `lineHeight` / `baselineOffset` / `width` |

Renderer 는 LayoutEngine 의 `applyTextFlowChange` / `promote` 등 모델 변경 API 는 호출하지 않습니다. cache query API (`computeContentArea` / `getLineLayout`) 만 사용합니다.

### 2.3 Android Canvas / Paint / Path

Renderer 는 Android `Canvas`, `Paint`, `Path`, `Matrix`, `Typeface` API 를 직접 사용합니다 (Presentation Layer 영역 정당). Sub-renderer 별 사용 API:

| Sub-renderer | 주요 API |
|--------------|---------|
| TextRenderer | `Canvas.drawText`, `Paint`, `Typeface.CustomFallbackBuilder`, `Paint.getFontMetrics` |
| StrokeRenderer | `Canvas.drawPath`, `Path`, `Paint` (FILL / STROKE) |
| ShapeRenderer | `Canvas.drawPath`, `Canvas.drawRect`, `Canvas.drawOval`, `Path`, `Paint` |
| ImageRenderer | `Canvas.drawBitmap`, `Bitmap`, `Matrix` |
| BackgroundRenderer | `Canvas.drawColor`, `Canvas.drawLine`, `Paint` |

PDF 매체에서는 `Canvas` 가 `PdfDocument.Page.getCanvas()` 로 반환된 Canvas 인스턴스이며, 동일 API 호출이 PDF stream 으로 기록됩니다. Thumbnail 매체에서는 Bitmap-backed Canvas 를 사용합니다.

---

## 3. `renderPage` 단일 entry point

### 3.1 시그니처

매체 무관 단일 진입점. 모든 매체 (Screen / PDF / Thumbnail) 가 이 함수를 호출합니다.

```kotlin
/**
 * 단일 Page 를 매체에 시각화한다. 매체 차이는 mediaContext 만으로 표현되며,
 * 캔버스 좌표 변환 트릭은 사용하지 않는다. PermanentPage / EphemeralPage 분기는
 * 본 함수 안에서 sealed class match 로 처리된다.
 *
 * @param canvas 매체별 Canvas (Screen Canvas / PdfDocument.Page Canvas / Bitmap Canvas)
 * @param document 페이지가 속한 Document (EphemeralPage 의 부모 lookup 에 필요)
 * @param page 그릴 Page
 * @param mediaContext 매체별 파라미터 (DPI / clipBounds / dirtyRect / target)
 */
fun renderPage(
    canvas: Canvas,
    document: Document,
    page: Page,
    mediaContext: RenderMediaContext
)
```

### 3.2 `RenderMediaContext` (매체별 파라미터)

매체 차이는 본 데이터 클래스로만 표현됩니다.

```kotlin
/**
 * 매체별 렌더링 파라미터. 동일 renderPage 가 매체에 따라 다르게 동작하는 유일한 입력.
 *
 * @property target 매체 종류 (Screen / Pdf / Thumbnail)
 * @property dpi 매체의 dot-per-inch. EMU → 매체 단위 변환의 유일한 스칼라.
 * @property clipBounds Page-local viewport (EMU). null 이면 Page 전체. Page 별 clip 산출은 [PageViewport.pageLocalClip](§11.8) 으로 표현되며, `renderViewport` 가 viewport 별 clip 을 본 필드에 분배 후 PageRenderer 로 위임한다.
 * @property dirtyRect 변경된 Page-local 영역 (EMU). null 이면 전체 재렌더. 부분 재렌더 시 sub-renderer 가 자기 bounds ∩ dirtyRect 만 그림.
 * @property reservedColor PDF / Thumbnail 등 색공간 hint (sRGB 가정 시 default).
 */
data class RenderMediaContext(
    val target: RenderTarget,
    val dpi: Float,
    val clipBounds: RectEMU? = null,
    val dirtyRect: RectEMU? = null,
    val reservedColor: ColorSpaceHint = ColorSpaceHint.SRGB
)

enum class RenderTarget { Screen, Pdf, Thumbnail }

enum class ColorSpaceHint { SRGB }
```

### 3.3 매체 무관 합성 알고리즘

`renderPage` 내부 알고리즘 (의사코드).

```
fun renderPage(canvas: Canvas, document: Document, page: Page, mediaContext: RenderMediaContext)
    // 1. (선택) clipBounds 적용 — 매체별 viewport
    canvas.save()
    if mediaContext.clipBounds != null
        canvas.clipRect(toMediaRect(mediaContext.clipBounds, mediaContext))

    // 2. Background 합성
    backgroundRenderer.render(canvas, page.pageSettings, mediaContext)

    // 3. TextFlow 합성 — Page 종류별 분기 (§4.2)
    when page is
        PermanentPage:
            renderTextFlow(canvas, document, page,
                paragraphs = page.flow.paragraphs,
                paraIndexBase = 0,
                pageSettings = page.pageSettings,
                mediaContext)
        EphemeralPage:
            val parent = document.findParentPermanentPage(page.id)
                ?: throw RenderingException("Orphan EphemeralPage ${page.id}")
            val viewportParas = parent.flow.paragraphs.subList(
                page.flowRange.startParaIndex,
                page.flowRange.endParaIndex)
            renderTextFlow(canvas, document, page,
                paragraphs = viewportParas,
                paraIndexBase = page.flowRange.startParaIndex,
                pageSettings = page.pageSettings,
                mediaContext)

    // 4. Overlays 합성 (zOrder ascending) — §4.3
    val sortedOverlays = page.overlays.sortedBy { it.zOrder }
    for (element in sortedOverlays)
        if mediaContext.dirtyRect != null
            && !element.bounds.intersects(mediaContext.dirtyRect)
            continue  // dirty rect 밖 — skip
        renderPageElement(canvas, element, mediaContext)

    canvas.restore()  // clipBounds save 대칭
```

EMU → 매체 단위 변환은 각 sub-renderer 가 `CoordinateSystem.emuToPixel` SSoT 스칼라 함수를 개별 호출하여 수행합니다 (§8). `renderPageElement` 는 element type 에 따라 §5 의 sub-renderer 로 분배됩니다.

`Document.findParentPermanentPage(pageId: PageId): PermanentPage?` 는 Domain Model v0.6 의 helper API 입니다. EphemeralPage 의 부모 lookup 은 Document.pages sequence 를 거꾸로 순회하며 가장 가까운 PermanentPage 를 반환합니다.

### 3.4 viewport 합성 (renderViewport)

`renderViewport` 는 가시 영역 안 Page 만 그리는 Screen 매체 최적화 진입점입니다. 입력은 `List<PageViewport>` (§11.8) — 각 항목이 Page, 그 Page 의 page-local viewport clip rect, 그리고 Canvas content 좌표계 안 page top Y (px) 를 결합합니다. RenderingPipeline 은 page 별 `canvas.save()` / `canvas.translate(0f, pageTopContentPx)` / `canvas.restore()` 로 page 좌표계를 분리한 후, viewport 별 clip 을 `RenderMediaContext.clipBounds` 에 분배하여 PageRenderer 로 위임합니다 (좌표 변환 책임의 분배 — Canvas content 좌표계 안 page top 산출은 호출자 / ViewportCalculator 책임, page-by-page translate 본문은 Renderer 책임).

```
fun renderViewport(canvas: Canvas, document: Document, viewportPages: List<PageViewport>, mediaContext: RenderMediaContext)
    viewportPages.forEach { viewport ->
        canvas.save()
        canvas.translate(0f, viewport.pageTopContentPx)  // page-by-page translate
        val pageMediaContext = mediaContext.copy(clipBounds = viewport.pageLocalClip)
        pageRenderer.render(canvas, document, viewport.page, pageMediaContext)
        canvas.restore()
    }
```

`PageViewport.pageLocalClip` 이 null 이면 Page 전체를 그리며, non-null 이면 sub-renderer 가 자기 bounds 와 교차하지 않는 element 는 skip 합니다 (§3.3 의 dirty rect culling 정책과 동일 메커니즘). `PageViewport.pageTopContentPx` 는 Canvas content 좌표계 (px, dpi 기준) 안 page top Y 이며, page 마다 누적된 content 높이가 그대로 translate Y 로 적용됩니다 — Canvas content 안에서 page 들이 세로로 누적 배치됩니다.

---

## 4. 합성 순서 (Composition Order)

### 4.1 Background

`BackgroundRenderer` 가 `pageSettings` 를 입력으로 Page 전체에 배경을 그립니다. 종류:

| 배경 종류 | 의미 |
|-----------|------|
| `Plain` | 단색 (default 흰색) |
| `Grid` | 격자 (모눈) |
| `Lined` | 가로줄 (편지지) |
| `Dotted` | 점 격자 |

배경은 항상 Page 의 (0, 0) ~ (pageSize.width, pageSize.height) 전체에 그립니다 (margins 무시 — 배경은 페이지 끝까지). `dirtyRect` 가 있는 경우 배경 ∩ dirtyRect 만 그립니다.

### 4.2 TextFlow

#### 4.2.1 PermanentPage 의 자기 흐름 전체

PermanentPage 는 자기 `flow.paragraphs` 전체를 자기 contentArea 안에 표시합니다.

```
fun renderTextFlow(
    canvas, document, page,
    paragraphs: List<Paragraph>,
    paraIndexBase: Int,
    pageSettings: PageSettings,
    mediaContext: RenderMediaContext
)
    val contentArea = layoutEngine.computeContentArea(pageSettings)
    var accumulatedY = 0L  // TextBlock-local EMU

    for ((i, paragraph) in paragraphs.withIndex())
        val lineLayout = layoutEngine.getLineLayout(
            document, paragraph.id, contentArea.width)
            ?: continue  // cache miss → 캐시 없는 paragraph 는 LayoutEngine 이 정상 상태면 발생하지 않음

        val paraTopInBlock = accumulatedY + paragraph.format.spaceBefore
        val paragraphTopPageLocal = PointEMU(
            x = contentArea.left,
            y = contentArea.top + paraTopInBlock)

        // dirtyRect culling
        val paraHeightEmu = paragraph.format.spaceBefore +
                            lineLayout.totalHeight +
                            paragraph.format.spaceAfter
        val paraBoundsPageLocal = RectEMU(
            left = contentArea.left,
            top = contentArea.top + accumulatedY,
            right = contentArea.left + contentArea.width,
            bottom = contentArea.top + accumulatedY + paraHeightEmu)
        if mediaContext.dirtyRect != null
            && !paraBoundsPageLocal.intersects(mediaContext.dirtyRect)
            accumulatedY += paraHeightEmu
            continue

        textRenderer.renderParagraph(
            canvas, paragraph, lineLayout, paragraphTopPageLocal, mediaContext)

        accumulatedY += paraHeightEmu
```

`paragraphTopPageLocal` 은 contentArea offset (margins) 을 더한 Page-local EMU 좌표입니다. TextBlock-local 좌표 (LayoutEngine cache) 가 Page-local 로 변환되는 유일한 지점이며, EphemeralPage 의 viewport 처리와 분기 후 통일됩니다 (§4.2.2).

#### 4.2.2 EphemeralPage 의 flowRange viewport

EphemeralPage 는 부모 PermanentPage 의 `flow.paragraphs[flowRange.startParaIndex, flowRange.endParaIndex)` 만 표시합니다. EphemeralPage 의 contentArea 좌표 원점은 자기 자신의 좌상단 (0, 0) 이며, 부모 PermanentPage 의 좌표와 무관합니다.

LayoutEngine 의 `getLineLayout` 은 paragraph 단위 cache (paragraphId × contentWidthEmu key, [LayoutEngine v0.3 §10.1](/Docs/Specs/layout-engine/docunote-layout-engine-spec-v0.4)) 이므로, EphemeralPage 의 `pageSettings` 가 부모 PermanentPage 의 사본 (Domain Model v0.6 의 I-EP2) 인 한 동일 cache key 로 hit 합니다. 결과 layout 은 EphemeralPage 의 contentArea 안에 그대로 적용됩니다.

알고리즘은 §4.2.1 의 `renderTextFlow` 와 동일합니다. 차이는 `paragraphs` 인자가 `parent.flow.paragraphs.subList(flowRange.startParaIndex, flowRange.endParaIndex)` 로 전달되고, `paraIndexBase` 가 `flowRange.startParaIndex` 인 점만 다릅니다. 좌표 변환 트릭은 사용하지 않습니다 — LayoutEngine 이 산출한 paragraph 별 line layout 을 EphemeralPage 의 contentArea 상단부터 누적 배치합니다.

**중요**: EphemeralPage 좌표 처리는 [LayoutEngine v0.3 §3](/Docs/Specs/layout-engine/docunote-layout-engine-spec-v0.4) 의 정의에 따릅니다. EphemeralPage 가 부모의 paragraph subList 를 자기 contentArea 의 (0, 0) 부터 누적 배치하므로, paragraph 의 TextBlock-local Y 오프셋은 viewport 시작 paragraph 부터 0 으로 reset 됩니다. Renderer 는 이 정의를 그대로 사용하며, 자기 산출을 추가하지 않습니다.

#### 4.2.3 paragraph 의 line / segment 그리기

`textRenderer.renderParagraph` 의 의사코드는 §5.1 참조.

### 4.3 Overlays (zOrder ascending)

Page 의 overlays 를 zOrder ascending 으로 정렬한 후 순회하며 각 element type 에 맞는 sub-renderer 를 호출합니다.

```
fun renderOverlays(canvas, page, mediaContext)
    val sortedOverlays = page.overlays.sortedBy { it.zOrder }
    for (element in sortedOverlays)
        if mediaContext.dirtyRect != null
            && !element.bounds.intersects(mediaContext.dirtyRect)
            continue
        renderPageElement(canvas, element, mediaContext)

fun renderPageElement(canvas: Canvas, element: PageElement, mediaContext: RenderMediaContext)
    when (element) is
        StrokeElement -> strokeRenderer.render(canvas, element, mediaContext)
        ShapeElement  -> shapeRenderer.render(canvas, element, mediaContext)
        ImageElement  -> imageRenderer.render(canvas, element, mediaContext)
```

**zOrder 정책**:

- 작은 zOrder = 아래, 큰 zOrder = 위 (ascending sort 후 list 앞쪽이 먼저 그려져 아래에 위치)
- 같은 zOrder 의 안정 tiebreaker: list 순서 (Kotlin `sortedBy` 가 stable sort)
- EphemeralPage 의 overlays 는 항상 emptyList (Domain Model v0.6 의 I-EP1) 이므로 EphemeralPage 의 overlay 합성 결과는 항상 empty

---

## 5. Sub-Renderer

### 5.1 TextRenderer

Paragraph + Run 의 시각화. LayoutEngine 의 `ParagraphLineLayout` cache 를 입력으로 받아 line 별 segment 단위로 그립니다.

**알고리즘 (의사코드)**:

```
fun renderParagraph(
    canvas: Canvas,
    paragraph: Paragraph,
    lineLayout: ParagraphLineLayout,
    paragraphTopPageLocal: PointEMU,
    mediaContext: RenderMediaContext
)
    val align = paragraph.format.alignment
    val firstLineIndent = paragraph.format.firstLineIndent

    var lineTopInPara = 0L
    for ((lineIndex, line) in lineLayout.lines.withIndex())
        val lineXOffsetEmu = computeLineXOffset(line, align, contentWidthEmu, lineIndex, firstLineIndent)
        val baselineYEmu = paragraphTopPageLocal.y + lineTopInPara + line.baselineOffset

        var segXOffsetEmu = lineXOffsetEmu
        for (segment in line.segments)
            val segPxX = emuToMedia(paragraphTopPageLocal.x + segXOffsetEmu, mediaContext)
            val segPxY = emuToMedia(baselineYEmu, mediaContext)
            val paint = paintPool.getOrCreate(segment.run.format, mediaContext)  // §9.1
            // segment.run.text 의 [segment.runStart, segment.runEnd) 부분만 그림
            canvas.drawText(
                segment.run.text,
                segment.runStart, segment.runEnd,
                segPxX, segPxY,
                paint)

            // underline / strikethrough — segment 단위
            if segment.run.format.underline
                drawUnderline(canvas, segPxX, segPxY, segment.widthEmu, paint, mediaContext)
            if segment.run.format.strikethrough
                drawStrikethrough(canvas, segPxX, segPxY, line.lineHeight, segment.widthEmu, paint, mediaContext)

            segXOffsetEmu += segment.widthEmu

        lineTopInPara += line.lineHeight
```

`paintPool.getOrCreate(format, mediaContext)` 은 §9.1 의 Paint 풀링 정책을 따릅니다. `emuToMedia(emu, mediaContext)` 는 §8 의 변환 함수입니다.

**Italic 처리**: `TextFormat.italic = true` 이고 폰트가 native italic 미보유 시 `paint.textSkewX = -0.25f` (fake italic). 본 정책은 Domain Model v0.6 의 폰트 SSoT 정의에 따릅니다.

**Color 처리**: `TextFormat.color` 를 `paint.color` 에 적용. 색공간은 sRGB.

### 5.2 StrokeRenderer (DeterministicBrush)

`StrokeElement` 의 시각화. 결정론적 Brush (PEN / PRESSURE_PEN / HIGHLIGHTER / ERASER) 를 적용한 vector path 를 그립니다.

**Brush 종류 매핑**:

| Brush | Paint Style | 변동폭 (variable width) | Cap |
|-------|-------------|------------------------|-----|
| PEN | FILL (outline path 의 fill) | width 일정 | tangent-continuous (k=0.75) |
| PRESSURE_PEN | FILL (outline path 의 fill) | 필압 반영 | tangent-continuous (k=0.75) |
| HIGHLIGHTER | FILL + alpha 0.4 | width 일정 | round |
| ERASER | DST_OUT (xfermode) | 필압 반영 | tangent-continuous (k=0.75) |

**알고리즘 (의사코드)**:

```
fun render(canvas: Canvas, element: StrokeElement, mediaContext: RenderMediaContext)
    // StrokePathGenerator 가 pixel-first 알고리즘으로 outline path 를 산출한다:
    // 1. EMU → pixel 변환 (CoordinateSystem.emuToPixel 개별 호출)
    // 2. pixel 공간에서 Catmull-Rom 보간 + variable-width outline + tangent-continuous caps
    // 결과 path 는 이미 pixel 좌표계이므로 추가 변환 불필요.
    val outlinePath = strokePathCache.getOrCompute(element, mediaContext.dpi)
    val paint = paintPool.getStrokePaint(element.brush, element.color, mediaContext)
    canvas.drawPath(outlinePath, paint)
```

`strokePathCache.getOrCompute(element, dpi)` 는 다음 단계로 outline path 를 산출합니다.

1. **EMU → pixel 변환**: `element.points: List<StrokePoint>` 의 각 좌표를 `CoordinateSystem.emuToPixel(emu, dpi)` 로 개별 변환
2. **Catmull-Rom Spline 보간**: 변환된 pixel 좌표를 입력으로 매끄러운 곡선 generation
3. **Variable-width outline path**: 각 sample point 의 (필압 → width) 적용한 양쪽 offset path 산출 (pixel 공간에서 수행)
4. **Tangent-continuous caps (k=0.75)**: 시작/끝 cap 의 tangent 연속성 보장 (k=0.75 는 결정론적 시각 일관성 정책)

본 알고리즘은 결정론적 (deterministic) 입니다 — 동일 `element.points` + 동일 `dpi` 입력에 대해 동일 outline path 출력. 멀티 디바이스 시각 일관성을 보장합니다. 모든 기하학 연산 (법선 벡터 정규화, halfWidth offset, Catmull-Rom cubicTo 제어점) 이 pixel 공간에서 수행되므로 단위 혼재가 발생하지 않습니다.

### 5.3 ShapeRenderer

`ShapeElement` 의 시각화. 도형 종류별 분기.

```
fun render(canvas: Canvas, element: ShapeElement, mediaContext: RenderMediaContext)
    val paint = paintPool.getShapePaint(element.style, mediaContext)
    val mediaBounds = toMediaRect(element.bounds, mediaContext)
    when (element.shape) is
        ShapeKind.Line       -> canvas.drawLine(mediaBounds.left, mediaBounds.top,
                                                 mediaBounds.right, mediaBounds.bottom, paint)
        ShapeKind.Rectangle  -> canvas.drawRect(mediaBounds, paint)
        ShapeKind.Oval       -> canvas.drawOval(mediaBounds, paint)
        ShapeKind.Polygon    -> canvas.drawPath(buildPolygonPath(element.points, mediaContext), paint)
        ShapeKind.Arrow      -> drawArrow(canvas, mediaBounds, element.style, mediaContext)
```

도형 종류 (`ShapeKind`) 의 정의는 [Domain Model v0.6](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.6) 영역.

### 5.4 ImageRenderer

`ImageElement` 의 시각화. `referenceKey` 로 `.dnote` `media/` 의 이미지 데이터를 조회한 후 디코딩된 Bitmap 을 그립니다.

```
fun render(canvas: Canvas, element: ImageElement, mediaContext: RenderMediaContext)
    val bitmap = bitmapCache.getOrLoad(element.referenceKey)  // §9.3
        ?: return  // 이미지 로딩 실패 — placeholder 표시 정책은 별도 영역
    val mediaBounds = toMediaRect(element.bounds, mediaContext)
    val matrix = buildBitmapMatrix(bitmap, element.bounds, mediaContext)
    canvas.drawBitmap(bitmap, matrix, paintPool.getBitmapPaint(mediaContext))
```

`bitmapCache.getOrLoad(referenceKey)` 는 §9.3 의 정책을 따릅니다. `referenceKey` 의 의미와 `.dnote` `media/` 디렉터리 구조는 [.dnote v2.5](/Docs/Specs/dnote/dnote-format-spec-v2.5) 영역.

회전 / crop 등의 변형은 `ImageElement` 의 추가 필드 (Domain Model v0.4 정의) 를 `buildBitmapMatrix` 에서 처리합니다.

### 5.5 BackgroundRenderer

§4.1 참조. PageSettings 의 배경 종류에 따른 분기 그리기.

```
fun render(canvas: Canvas, pageSettings: PageSettings, mediaContext: RenderMediaContext)
    val pageBoundsPageLocal = RectEMU(
        left = 0, top = 0,
        right = pageSettings.pageSize.widthEmu,
        bottom = pageSettings.pageSize.heightEmu)
    val mediaBounds = toMediaRect(pageBoundsPageLocal, mediaContext)

    when (pageSettings.background) is
        Plain  -> canvas.drawRect(mediaBounds, paintPool.getFillPaint(background.color, mediaContext))
        Grid   -> drawGrid(canvas, mediaBounds, background.spacing, mediaContext)
        Lined  -> drawHorizontalLines(canvas, mediaBounds, background.spacing, mediaContext)
        Dotted -> drawDots(canvas, mediaBounds, background.spacing, mediaContext)
```

---

## 6. 매체별 처리

### 6.1 Screen Rendering

| 항목 | 정책 |
|------|------|
| target | `RenderTarget.Screen` |
| dpi | 디바이스 density (xhdpi / xxhdpi / xxxhdpi 등) |
| clipBounds | 가시 영역 (viewport) — Compose ScrollState 또는 사용자 zoom / pan 결과 |
| dirtyRect | 변경 영역 — Compose recomposition / Editor mutation 결과 |
| 목표 frame time | < 8.3ms (120Hz) |

**Viewport 기반 렌더링**: ViewportCalculator 가 가시 영역과 교차하는 페이지를 `List<PageViewport>` (page + page-local clip rect + Canvas content 좌표계 안 page top Y) 로 산출한 후, RenderingPipeline 의 `renderViewport` 진입점에 전달합니다.

**Compose 레이어 분리 (Box(viewport, scroll, gesture) + 안 Canvas(content)) **:

화면 측 Compose 레이어는 두 단계로 분리됩니다.

| 레이어 | 책임 |
|--------|------|
| **Box (viewport)** | 화면 viewport (`Modifier.verticalScroll(scrollState)`, `onSizeChanged { viewportSize = it }`, `pointerInput(Unit) { detectTransformGestures { ... } }`) — scroll / gesture / zoom transform |
| **안 Canvas (content)** | Document content (`Modifier.fillMaxWidth().height(cumulativeContentHeightPx.toDp())`) — Document.pages 의 cumulative content 높이 (px, dpi 기준) 만큼 세로로 펼쳐진 단일 캔버스. zoom 무관 (`Modifier.graphicsLayer` 가 후속 합성). |

```kotlin
val cumulativeHeightPx: Float = viewportCalculator.computeCumulativeContentHeightPx(document, dpi)

Box(
    modifier = modifier
        .verticalScroll(scrollState)
        .onSizeChanged { viewportSize = it }
        .pointerInput(Unit) { detectTransformGestures { ... } }
) {
    val viewportPages: List<PageViewport> = viewportCalculator.getPageViewports(...)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(with(density) { cumulativeHeightPx.toDp() })
    ) {
        drawIntoCanvas { canvas ->
            renderingPipeline.renderViewport(
                canvas = canvas.nativeCanvas,
                document = document,
                viewportPages = viewportPages,
                mediaContext = RenderMediaContext(target = Screen, dpi = dpi)
            )
        }
    }
}
```

ViewportCalculator 의 `computeCumulativeContentHeightPx(document, dpi)` 는 Canvas content 의 height 결정에 사용되는 단일 진실 공급원입니다 (§11.9). page 별 `pageTopContentPx` 누적값과 동일한 cumulative 산출 — Canvas content 안에서 page 들이 세로로 누적 배치되므로, Canvas height = cumulative content height 가 됩니다.

**Dirty rect 추적**: Editor 가 변경된 영역을 dirty rect 로 propagate 하면 sub-renderer 가 자기 bounds ∩ dirtyRect 만 그립니다. 변경 외 영역은 이전 frame buffer 가 유지 (Compose Canvas / GraphicsLayer 활용).

### 6.2 PDF Export

| 항목 | 정책 |
|------|------|
| target | `RenderTarget.Pdf` |
| dpi | PDF 표준 (1pt = 1/72 inch, 12,700 EMU = 1 PDF point). EMU → point 변환은 `point = emu / 12700` |
| clipBounds | PDF 페이지 boundary (PageSettings.pageSize) — 매 페이지마다 다름 |
| dirtyRect | null (전체 페이지 그리기) |
| API | `android.graphics.pdf.PdfDocument` |

**알고리즘 (의사코드)**:

```
fun exportToPdf(document: Document, outputStream: OutputStream)
    val pdfDocument = PdfDocument()
    for (page in document.pages)
        val pageInfo = PdfDocument.PageInfo.Builder(
            widthPt = (page.pageSettings.pageSize.widthEmu / 12700).toInt(),
            heightPt = (page.pageSettings.pageSize.heightEmu / 12700).toInt(),
            pageNumber = pageIndex).create()
        val pdfPage = pdfDocument.startPage(pageInfo)
        val mediaContext = RenderMediaContext(
            target = RenderTarget.Pdf,
            dpi = 72f,  // PDF 표준
            clipBounds = null,
            dirtyRect = null)
        renderPage(pdfPage.canvas, document, page, mediaContext)
        pdfDocument.finishPage(pdfPage)
    pdfDocument.writeTo(outputStream)
    pdfDocument.close()
```

**벡터 그래픽 보장**:

- TextRenderer 의 `Canvas.drawText` 는 PDF 에서 vector text 로 기록됨 (Android PdfDocument API 정책).
- StrokeRenderer / ShapeRenderer 의 `Canvas.drawPath` 는 PDF 에서 vector path 로 기록됨.
- ImageRenderer 만 raster (Bitmap → PDF image stream).

**폰트 임베딩**: 앱 내장 폰트 (Noto Sans CJK KR / Noto Serif CJK KR / Noto Sans Mono) 를 PDF 에 임베딩. Android PdfDocument API 가 자동 처리 (Typeface.CustomFallbackBuilder 결과의 글리프만 임베딩).

**모든 페이지 순회**: PermanentPage + EphemeralPage 평탄 sequence 가 그대로 PDF page 순서. EphemeralPage 도 자기 viewport 만큼 PDF page 로 출력됩니다 (Page-First 모델의 자연 결과).

### 6.3 Thumbnail Rendering

| 항목 | 정책 |
|------|------|
| target | `RenderTarget.Thumbnail` |
| 대상 페이지 | 첫 PermanentPage (또는 `Document.pages.first()`) |
| dpi | 저해상도 (예: thumbnail 크기 400×560 px 에 맞춘 derived dpi) |
| clipBounds | null (페이지 전체) |
| dirtyRect | null (전체 그리기) |
| 목표 시간 | < 100ms |
| 출력 | Bitmap → WEBP_LOSSY q=85 → 디스크 cacheDir |

**알고리즘 (의사코드)**:

```
fun generateThumbnail(document: Document, sizePx: IntSize): Bitmap?
    val firstPage = document.pages.firstOrNull() as? PermanentPage
        ?: return null

    val bitmap = Bitmap.createBitmap(sizePx.width, sizePx.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    // thumbnail dpi: page width 가 sizePx.width 에 맞도록 derived
    val derivedDpi = (sizePx.width.toFloat() * 914400f) /
                     firstPage.pageSettings.pageSize.widthEmu.toFloat()

    val mediaContext = RenderMediaContext(
        target = RenderTarget.Thumbnail,
        dpi = derivedDpi,
        clipBounds = null,
        dirtyRect = null)
    renderPage(canvas, document, firstPage, mediaContext)
    return bitmap
```

생성된 Bitmap 은 Library 모듈의 디스크 cache (cacheDir, WEBP_LOSSY q=85) 에 저장됩니다 (Library 모듈 영역).

---

## 7. PDF Export 시각 동등성

### 7.1 동등성 보장 메커니즘

Screen / PDF / Thumbnail 의 시각 동등성은 다음 4 가지 메커니즘으로 보장됩니다.

| 메커니즘 | 효과 |
|----------|------|
| **동일 `renderPage` entry point** | 매체별 분기 코드 0. 합성 순서 / sub-renderer 호출 동일 |
| **동일 LayoutEngine cache** | line break / Paragraph.bounds / Run baseline 모두 매체 무관 동일 (LayoutEngine 의 cache 가 paragraphId × contentWidthEmu key — 매체별 차이 없음) |
| **동일 폰트 (앱 내장 임베딩)** | Noto Sans CJK KR / Noto Serif CJK KR / Noto Sans Mono 모두 앱 내장 → 디바이스/매체 무관 동일 글리프 |
| **동일 결정론적 Brush** | DeterministicBrush 의 Catmull-Rom + variable-width outline + tangent-continuous caps (k=0.75) 가 deterministic — 동일 input 동일 output |

매체별 차이는 **DPI 만**. EMU 좌표는 매체 무관 동일하며, 매체 단위 (px / point) 변환은 `RenderMediaContext.dpi` 의 단일 스칼라로 결정됩니다.

### 7.2 자동 시각 동등성 검증 (Open Issue)

PSNR / SSIM 기반 시각 회귀 자동화는 본 명세 범위 외이며, 별도 명세 영역입니다.

---

## 8. 좌표 변환 (EMU ↔ pixel / point)

### 8.1 변환 공식

매체별 단위 변환의 SSoT 는 `domain/layout/CoordinateSystem` 입니다 (Domain Model v0.4 정의). Renderer 는 변환 상수를 직접 정의하지 않고 `CoordinateSystem` 을 호출합니다.

| 변환 | 공식 | 비고 |
|------|------|------|
| EMU → inch | `inch = emu / 914400` | `EMU_PER_INCH = 914,400` |
| EMU → cm | `cm = emu / 360000` | `EMU_PER_CM = 360,000` |
| EMU → PDF point | `point = emu / 12700` | `EMU_PER_PT = 12,700` (1pt = 1/72 inch) |
| EMU → screen px | `px = emu / 914400 * dpi` | `dpi` 는 디바이스 density |
| EMU → thumbnail px | `px = emu / 914400 * derivedDpi` | `derivedDpi` 는 thumbnail size 에서 derive |

### 8.2 DPI SSoT (매체별 정의 위치)

DPI 는 매체 단위 변환의 유일한 변수이며, 매체별 정의 위치는 단일화됩니다 (SSoT).

| 매체 | DPI 정의 위치 | 값 |
|------|---------------|-----|
| Screen | `Resources.getDisplayMetrics().density * 160f` (Compose / View 진입 시점) | 디바이스별 (예: 320 = xhdpi, 480 = xxhdpi) |
| PDF | `PdfFormat` 상수 | 72f (PDF 표준) |
| Thumbnail | `LibraryThumbnailConfig.thumbnailDpi(targetSize, pageWidthEmu)` | derived from thumbnail target size |

각 매체 진입점 (Screen 의 EditorScreen / PDF 의 PdfExporter / Thumbnail 의 CanvasThumbnailGenerator) 이 본 SSoT 를 호출하여 `RenderMediaContext.dpi` 에 전달합니다. Renderer 는 `mediaContext.dpi` 만 읽으며, 직접 DPI 를 산출하지 않습니다.

### 8.3 변환 함수 시그니처

```kotlin
/**
 * Page-local EMU 좌표를 매체 단위 (px / point) 로 변환.
 * mediaContext.dpi 가 매체별 단위 결정의 유일한 입력.
 */
fun emuToMedia(emu: Long, mediaContext: RenderMediaContext): Float =
    when (mediaContext.target) {
        RenderTarget.Screen, RenderTarget.Thumbnail ->
            (emu.toFloat() / CoordinateSystem.EMU_PER_INCH) * mediaContext.dpi
        RenderTarget.Pdf ->
            emu.toFloat() / CoordinateSystem.EMU_PER_PT
    }

/** Page-local RectEMU 를 매체 단위 RectF 로 변환. */
fun toMediaRect(rect: RectEMU, mediaContext: RenderMediaContext): RectF
```

`CoordinateSystem.EMU_PER_INCH` / `CoordinateSystem.EMU_PER_PT` 는 Domain Layer 의 단일 정의를 사용합니다 (DRY / SSoT).

### 8.4 Sub-renderer 스칼라 변환 계약

각 sub-renderer 는 입력 좌표를 EMU (page-local) 로 받으며, 내부에서 `CoordinateSystem.emuToPixel(emu, mediaContext.dpi)` 를 호출하여 매체별 단위 (px / point) 로 변환한 후 Canvas drawCall 을 수행한다. Paint 속성 (`textSize`, `strokeWidth` 등) 도 동일한 DPI 기반 pixel 변환을 적용한다.

Matrix 기반 일괄 변환은 채택하지 않는다 — Android Canvas API 의 Paint 속성이 matrix 변환 대상이 아니므로, 스칼라 변환 단일 체계로 통일한다.

이 계약의 근거:

1. **Paint 속성 비대칭**: `Canvas.concat(matrix)` 는 draw 좌표만 변환하고 `Paint.textSize`, `Paint.strokeWidth`, `DashPathEffect` interval 은 변환하지 않는다. Matrix 적용 시 Paint 속성의 별도 pixel 변환이 강제되어 이중 변환 경로가 발생한다.
2. **StrokePathGenerator pixel-first 알고리즘**: EMU → pixel 변환 후 Catmull-Rom 보간 + variable-width outline 을 pixel 공간에서 수행한다. halfWidth (pixel) 와 좌표 (EMU) 가 혼재하면 법선 벡터 정규화가 왜곡되므로 Matrix 기반 접근과 호환되지 않는다.
3. **DRY / SSoT**: `CoordinateSystem.emuToPixel` 단일 함수가 모든 sub-renderer 의 EMU → 매체 단위 변환을 담당한다. 변환 경로가 단일화되어 DRY 를 보장한다.
4. **Clean Architecture**: `CoordinateSystem` 은 Domain Layer 위치이며, 모든 레이어에서 참조 가능하다. `android.graphics.Matrix` 는 Presentation Layer 전용 타입이므로 Domain Layer 에 정의할 수 없다 (DIP 위반 회피).

매체별 분기 (`Screen/Thumbnail` vs `Pdf`) 는 `dpi` 값 차이로 자연 흡수된다. PDF 매체에서 `dpi = 72f` 를 전달하면 Screen 공식 (`emu * dpi / EMU_PER_INCH`) 이 PDF 공식 (`emu / EMU_PER_PT`) 과 동일한 결과를 산출한다 (`72 / 914400 = 1 / 12700`).

---

## 9. 캐싱 정책

### 9.1 Paint Pool

동일 TextFormat / 동일 Stroke style / 동일 Shape style 의 Paint 인스턴스를 재사용합니다. Paint 생성 비용 (Typeface 적용 / antialias 설정 등) 을 line / element 별 반복 발생하지 않도록 풀링.

**키**:

| Sub-renderer | 키 |
|--------------|-----|
| TextRenderer | `(TextFormat, mediaContext.dpi)` |
| StrokeRenderer | `(brush, color, mediaContext.dpi)` |
| ShapeRenderer | `(ShapeStyle, mediaContext.dpi)` |
| ImageRenderer | `(filterQuality, mediaContext.dpi)` |

**무효화 트리거**: DPI 변경 (예: 디바이스 회전 / 외부 모니터 연결), 폰트 변경 (앱 폰트 갱신).

**구현 정책**:

```kotlin
class PaintPool {
    private val textPaints  = LruCache<PaintKey, Paint>(MAX_TEXT_PAINTS)
    private val strokePaints = LruCache<PaintKey, Paint>(MAX_STROKE_PAINTS)
    // ...
    fun getOrCreate(format: TextFormat, mediaContext: RenderMediaContext): Paint
    fun invalidate()  // DPI / 폰트 변경 시
}
```

### 9.2 Typeface LRU 캐시

Typeface 로딩 비용 (`Typeface.CustomFallbackBuilder` + AssetManager 폰트 로딩) 을 최소화. LRU 20.

**키**: `(FontFamily, isBold, isItalic)` (FontFamily enum: SANS_SERIF / SERIF / MONOSPACE).

**목표 hit rate**: 95%+.

**무효화 트리거**: 앱 폰트 변경 (드물게 발생).

```kotlin
class TypefaceCache {
    private val cache = LruCache<TypefaceKey, Typeface>(MAX_TYPEFACE_ENTRIES = 20)
    fun getOrLoad(family: FontFamily, isBold: Boolean, isItalic: Boolean): Typeface
    fun invalidate()
}
```

`FontFamily` 의 정의는 [Domain Model v0.6](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.6) 영역. `Typeface.CustomFallbackBuilder` (API 29+) 로 MONOSPACE 한글 fallback chain (NotoSansMono → NotoSansCJK → system) 산출.

### 9.3 Bitmap 캐시 (Image)

`ImageElement.referenceKey` 로 디코딩된 Bitmap 을 캐시. `.dnote` `media/` 의 raw bytes 를 디코딩하는 비용을 element 그릴 때마다 반복 발생하지 않도록.

**메모리 LRU**:

| 항목 | 값 |
|------|-----|
| 최대 항목 수 | 32 (Library Module 의 thumbnail cache 와 별개) |
| 키 | `referenceKey: String` |
| 값 | `Bitmap` |

**디스크 cache**: 본 cache 는 메모리 LRU 만. 디스크 cache 는 .dnote `media/` 자체 (디스크 cache 별도 운용 안 함).

**무효화 트리거**: `.dnote` 의 `media/` 변경 (Editor 가 이미지 추가/삭제 시).

```kotlin
class BitmapCache(private val mediaProvider: IMediaProvider) {
    private val cache = LruCache<String, Bitmap>(MAX_BITMAP_ENTRIES = 32)
    fun getOrLoad(referenceKey: String): Bitmap?
    fun invalidate(referenceKey: String)
    fun clear()
}

interface IMediaProvider {
    /** referenceKey 로 .dnote media/ 의 raw bytes 조회. */
    fun loadMediaBytes(referenceKey: String): ByteArray?
}
```

### 9.4 Baseline 캐시 (LayoutEngine 위임)

Renderer 는 baseline 캐시를 별도 보유하지 않습니다. LayoutEngine 의 `ParagraphLineLayout` cache ([LayoutEngine v0.3 §10.1](/Docs/Specs/layout-engine/docunote-layout-engine-spec-v0.4)) 의 `line.baselineOffset` / `line.lineHeight` 를 그대로 사용합니다 (DRY / SSoT).

LayoutEngine cache miss 시에는 Renderer 가 `getLineLayout` 호출로 강제 산출을 트리거하지 않으며, 호출 측 (Editor / ViewModel) 이 `applyTextFlowChange` / `layoutDocument` 를 통해 caching 을 보장한 후 Renderer 를 호출하는 것을 전제로 합니다.

---

## 10. 성능 목표

### 10.1 Frame time / Memory / PDF / Thumbnail 목표

| 항목 | 목표 |
|------|------|
| Screen frame time | < 8.3 ms (120Hz) |
| 메모리 사용량 | < 200 MB (전체 앱) |
| PDF Export | 10 페이지 < 3 초 |
| Thumbnail 생성 | < 100 ms (첫 PermanentPage) |

### 10.2 최적화 기법

| 기법 | 적용 위치 |
|------|----------|
| **Viewport 기반 렌더링** | Screen 매체 — `RenderingPipeline.renderViewport` 가 `clipBounds` 와 교차하는 페이지만 `renderPage` 호출 |
| **Dirty rect culling** | Sub-renderer 가 자기 bounds ∩ dirtyRect 만 그림. dirtyRect 미교차 element / paragraph 는 skip |
| **Paint pool** | §9.1 — 동일 format 의 Paint 재사용 |
| **Typeface LRU** | §9.2 — Typeface 로딩 비용 최소화 (95%+ hit rate) |
| **Bitmap cache** | §9.3 — 이미지 디코딩 비용 최소화 |
| **LayoutEngine baseline cache** | §9.4 — line break / baseline 재계산 회피 |
| **EphemeralPage 좌표 직접 산출** | LayoutEngine 의 paragraph cache 를 그대로 EphemeralPage contentArea 의 (0, 0) 부터 누적 — 매체별 변환 트릭 0 |

본 명세는 최적화 기법의 적용 위치만 명시합니다. 구체 구현 (Compose `GraphicsLayer` / Bitmap reuse 등) 은 별도 영역.

---

## 11. 인터페이스 (Kotlin 시그니처)

### 11.1 RenderingPipeline interface

Renderer 의 public API. ViewModel / PdfExporter / CanvasThumbnailGenerator 가 호출하는 진입점.

```kotlin
interface RenderingPipeline {

    /**
     * 단일 Page 를 매체에 그린다. 모든 매체의 단일 진입점.
     * PermanentPage / EphemeralPage 는 본 함수 안에서 sealed match 로 분기되며,
     * 매체별 차이는 mediaContext 만으로 표현된다.
     */
    fun renderPage(
        canvas: Canvas,
        document: Document,
        page: Page,
        mediaContext: RenderMediaContext
    )

    /**
     * Document 의 모든 페이지를 순서대로 그린다. PDF Export 등 전체 출력 매체에서 호출.
     * pages 의 평탄 sequence (PermanentPage + EphemeralPage 순서대로) 를 그대로 순회한다.
     *
     * @param onPageBegin 매 페이지 그리기 직전 호출 (PDF 의 startPage 등 매체별 setup)
     * @param onPageEnd   매 페이지 그리기 직후 호출 (PDF 의 finishPage 등 매체별 teardown)
     */
    fun renderDocument(
        document: Document,
        mediaContext: RenderMediaContext,
        onPageBegin: (page: Page, pageIndex: Int) -> Canvas,
        onPageEnd: (page: Page, pageIndex: Int) -> Unit
    )

    /**
     * 가시 영역 (viewport) 안 페이지만 그린다. Screen 매체 최적화 진입점.
     *
     * viewportPages 의 각 [PageViewport] 는 Page, page-local viewport clip rect, 그리고
     * Canvas content 좌표계 안 page top Y (px) 를 결합한다.
     *
     * RenderingPipeline 은 page 별 canvas.save() / canvas.translate(0f, pageTopContentPx) /
     * canvas.restore() 로 page 좌표계를 분리하며, viewport 별 clip 을 RenderMediaContext.clipBounds
     * 에 분배 후 PageRenderer 로 위임한다. Canvas content 좌표계 안 page top 산출은 호출자
     * (ViewModel / Compose / ViewportCalculator) 책임, page-by-page translate 본문은 Renderer 책임.
     */
    fun renderViewport(
        canvas: Canvas,
        document: Document,
        viewportPages: List<PageViewport>,
        mediaContext: RenderMediaContext
    )

    /** Paint pool / Typeface cache / Bitmap cache 전체 무효화. DPI / 폰트 변경 시 호출. */
    fun invalidateAllCaches()
}
```

### 11.2 PageRenderer interface (내부)

`renderPage` 의 내부 위임 인터페이스. RenderingPipeline 구현체가 sub-renderer 들을 합성할 때 사용합니다.

```kotlin
interface PageRenderer {
    /**
     * 한 Page 의 합성 (Background → TextFlow → overlays) 을 실행한다.
     * RenderingPipeline.renderPage 가 본 인터페이스로 위임.
     */
    fun render(
        canvas: Canvas,
        document: Document,
        page: Page,
        mediaContext: RenderMediaContext
    )
}
```

### 11.3 Sub-Renderer interfaces

각 sub-renderer 는 SRP 단위 인터페이스. 새 element type 추가 시 sub-renderer 추가만 필요 (OCP).

```kotlin
interface TextRenderer {
    /** Paragraph 한 개를 paragraphTopPageLocal 위치에 그린다. lineLayout 은 LayoutEngine cache. */
    fun renderParagraph(
        canvas: Canvas,
        paragraph: Paragraph,
        lineLayout: ParagraphLineLayout,
        paragraphTopPageLocal: PointEMU,
        mediaContext: RenderMediaContext
    )
}

interface StrokeRenderer {
    /** StrokeElement 를 매체에 그린다. Brush 별 결정론적 outline path 적용. */
    fun render(canvas: Canvas, element: StrokeElement, mediaContext: RenderMediaContext)
}

interface ShapeRenderer {
    /** ShapeElement 를 매체에 그린다. */
    fun render(canvas: Canvas, element: ShapeElement, mediaContext: RenderMediaContext)
}

interface ImageRenderer {
    /** ImageElement 를 매체에 그린다. referenceKey 로 BitmapCache 조회. */
    fun render(canvas: Canvas, element: ImageElement, mediaContext: RenderMediaContext)
}

interface BackgroundRenderer {
    /** Page 배경을 그린다. PageSettings.background 종류별 분기. */
    fun render(canvas: Canvas, pageSettings: PageSettings, mediaContext: RenderMediaContext)
}
```

### 11.4 RenderMediaContext data class

§3.2 참조.

```kotlin
data class RenderMediaContext(
    val target: RenderTarget,
    val dpi: Float,
    val clipBounds: RectEMU? = null,
    val dirtyRect: RectEMU? = null,
    val reservedColor: ColorSpaceHint = ColorSpaceHint.SRGB
)
```

### 11.5 RenderTarget enum

§3.2 참조.

```kotlin
enum class RenderTarget { Screen, Pdf, Thumbnail }
```

### 11.6 RenderingException

```kotlin
/**
 * Renderer 단계에서 발생하는 비복구 오류.
 * 예: orphan EphemeralPage (Domain invariant I-D3 위반 — 정상 상태에서는 발생 안 함).
 */
class RenderingException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
```

### 11.7 보조 데이터 타입

```kotlin
/** 색공간 hint. sRGB 만. */
enum class ColorSpaceHint { SRGB }

/** Page-local 좌표. EMU 단위. [Domain Model v0.6](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.6) 의 정의를 그대로 사용. */
// data class PointEMU(val x: Long, val y: Long) — Domain Layer 정의

/** EMU 단위 사각형. Domain Model v0.6 의 정의를 그대로 사용. */
// data class RectEMU(val left: Long, val top: Long, val right: Long, val bottom: Long) — Domain Layer 정의
```

### 11.8 PageViewport (data class)

`renderViewport` 의 입력 — Page 와 그 Page 의 page-local viewport clip rect, 그리고 Canvas content 좌표계 안 page top Y (px) 를 결합.

```kotlin
/**
 * 가시 영역 안 한 Page 의 렌더 명세.
 *
 * @property page 그릴 Page (PermanentPage / EphemeralPage)
 * @property pageLocalClip Page 좌상단 = (0,0) 기준 EMU 좌표계의 viewport clip rect.
 *   null 이면 Page 전체 그리기 (clip 미적용). non-null 이면 sub-renderer 가 자기 bounds 와
 *   교차하지 않는 element 는 skip.
 * @property pageTopContentPx Canvas content 좌표계 (px) 안 page top Y. RenderingPipeline 이
 *   page 별 `canvas.translate(0f, pageTopContentPx)` 를 통해 page 좌표계 분리.
 *   단위는 dpi 기준 px (zoom 무관 — Modifier.graphicsLayer 가 후속 합성).
 */
data class PageViewport(
    val page: Page,
    val pageLocalClip: RectEMU?,
    val pageTopContentPx: Float
)
```

PageViewport 의 산출 책임은 외부 (ViewportCalculator) — viewport 좌표 변환 / page 별 cumulative Y 산출은 외부, Renderer 는 결과 위임.

### 11.9 ViewportCalculator / InputCoordinateResolver interface (ISP 분리)

화면 측 viewport 산출과 입력 좌표 변환은 **소비자 책임 기준**으로 두 interface 로 분리됩니다 (ISP — Interface Segregation Principle). 단일 구현체 `ViewportManagerImpl` 이 두 interface 를 모두 구현합니다.

**ISP 분리 근거 — 소비자 매트릭스**:

| 소비자 | ViewportCalculator | InputCoordinateResolver |
|--------|:------------------:|:-----------------------:|
| EditorCanvas (렌더링 viewport 산출) | O | - |
| EditorInputLayer (터치 좌표 변환) | - | O |
| RenderingViewModel (transform clamp) | O | - |

EditorCanvas 는 viewport 산출 / content size / transform clamp 만 사용하며, 터치 좌표 변환은 사용하지 않습니다. EditorInputLayer 는 터치 좌표 변환만 사용하며, viewport 산출 / content size 는 사용하지 않습니다. 소비자가 자신의 책임에 해당하는 interface 에만 의존합니다.

#### 11.9.1 ViewportCalculator (4 메서드)

EditorCanvas / RenderingViewModel 이 의존하는 viewport 산출 + transform clamp + cumulative content size 산출 interface.

```kotlin
interface ViewportCalculator {

    /**
     * 가시 영역 안 page 들의 PageViewport list.
     * 각 PageViewport 에 page-local clip + pageTopContentPx (Canvas content 좌표계 안 page top Y) 포함.
     *
     * @param document 렌더링 대상 Document.
     * @param scrollOffsetY viewport 의 content space top Y (pixel).
     * @param transformState 현재 transform 상태.
     * @param viewportSize viewport 의 pixel 크기 — 0 이면 빈 list 반환.
     * @return 가시 영역 안 PageViewport list.
     */
    fun getPageViewports(
        document: Document,
        scrollOffsetY: Float,
        transformState: TransformState,
        viewportSize: IntSize
    ): List<PageViewport>

    /**
     * Document / viewportSize / transform 변경 시 transform 의 한계 (zoom 최소·최대 / pan 한계) 적용.
     * 화면 측 transform 은 본 메서드의 결과만 신뢰한다 (clamp 단일 진실 공급원).
     *
     * @param proposedState clamp 대상 TransformState.
     * @param document 렌더링 대상 Document.
     * @param dpi 매체 dpi.
     * @return clamp 후의 TransformState.
     */
    fun constrainTransform(
        document: Document,
        transformState: TransformState,
        viewportSize: IntSize
    ): TransformState

    /**
     * Document.pages 의 cumulative content height (px, dpi 기준).
     * Canvas content size 결정 — Modifier.height(cumulativeContentHeightPx.toDp()).
     * zoom 무관 (Modifier.graphicsLayer 가 후속 합성).
     *
     * @param document 누적 산출 대상 Document.
     * @param dpi 매체 dpi.
     * @return cumulative content height (px). 빈 pages 는 0f.
     */
    fun computeCumulativeContentHeightPx(document: Document, dpi: Float): Float

    /**
     * Document.pages 의 max width 를 산출하여 cumulative content width (px) 를 환산한다.
     * Vertical scrolling 모델에서 가장 넓은 page 가 canvas width 를 결정한다 (max 정책).
     *
     * @param document 누적 산출 대상 Document.
     * @param dpi 매체 dpi.
     * @return cumulative content width (px). 빈 pages 는 0f.
     */
    fun computeCumulativeContentWidthPx(document: Document, dpi: Float): Float
}
```

`computeCumulativeContentHeightPx` 와 `getPageViewports` 의 cumulative Y 산출은 동일 정의 위에 작동합니다 (page 마다 page height 를 누적한 동일 sequence) — 두 메서드 결과가 서로 일관됩니다 (DRY / SSoT).

#### 11.9.2 InputCoordinateResolver (1 메서드)

EditorInputLayer 가 의존하는 content-pixel -> page-local EMU 변환 interface.

```kotlin
interface InputCoordinateResolver {

    /**
     * Compose Canvas content-space pixel 좌표를 PageLocalHit (대상 PageId + page-local PointEMU) 로 변환한다.
     *
     * 변환 흐름:
     * 1. transformStateProvider invoke -> TransformState.screenToContent inverse 로 screen space -> content space 환산.
     * 2. 누적 page top 산출로 hit page 검색.
     * 3. Page-local pixel 좌표 산출 (page top 평행 이동).
     * 4. CoordinateSystem.pixelToEMU 로 page-local pixel -> EMU 환산.
     * 5. Page width/height 안으로 clamp.
     *
     * @param document 대상 Document.
     * @param contentX pointer event X 좌표 (px, screen space).
     * @param contentY pointer event Y 좌표 (px, screen space).
     * @param dpi 매체 dpi.
     * @param transformStateProvider TransformState 를 제공하는 lambda. 매 호출 fresh read 보장.
     * @param transformOriginFractionXProvider graphicsLayer TransformOrigin X (0~1 fraction).
     * @param transformOriginFractionYProvider graphicsLayer TransformOrigin Y (0~1 fraction).
     * @return PageLocalHit or null (cumulative content 영역 밖).
     */
    fun contentPixelToPageLocalEMU(
        document: Document,
        contentX: Float,
        contentY: Float,
        dpi: Float,
        transformStateProvider: () -> TransformState = { TransformState.IDENTITY },
        transformOriginFractionXProvider: () -> Float = { 0f },
        transformOriginFractionYProvider: () -> Float = { 0f }
    ): PageLocalHit?
}
```

#### 11.9.3 PageLocalHit (data class)

`InputCoordinateResolver.contentPixelToPageLocalEMU` 의 반환 타입. `InputCoordinateResolver` 와 동반 정의됩니다.

```kotlin
/**
 * content-pixel -> page-local EMU 변환 결과.
 *
 * @property pageId hit page 의 PageId.
 * @property point page-local PointEMU 좌표 (page 좌상단 = (0, 0) 기준, 0 이상의 Long).
 */
data class PageLocalHit(
    val pageId: PageId,
    val point: PointEMU
)
```

#### 11.9.4 ViewportManagerImpl (구현체)

단일 구현체가 `ViewportCalculator` 와 `InputCoordinateResolver` 를 모두 구현합니다. 내부 cumulative page top 산출 로직을 공유하여 DRY / SSoT 를 보장합니다.

```kotlin
class ViewportManagerImpl : ViewportCalculator, InputCoordinateResolver {
    // ViewportCalculator 4 메서드 + InputCoordinateResolver 1 메서드 구현
}
```

---

## 12. 외부 컴포넌트 협력

### 12.1 ViewModel / Compose

ViewModel 은 `StateFlow<Document>` 와 `StateFlow<TransformState>` (scroll / zoom / pan) 를 보유하며, Compose 의 EditorCanvas Composable 이 collect 한 후 ViewportCalculator + RenderingPipeline 을 호출합니다.

**호출 패턴 (의사코드 — Box(viewport, scroll, gesture) + 안 Canvas(content) 분리)**:

```kotlin
@Composable
fun EditorCanvas(
    documentState: StateFlow<Document>,
    transformState: StateFlow<TransformState>,
    viewportCalculator: ViewportCalculator,
    renderingPipeline: RenderingPipeline,
    modifier: Modifier = Modifier,
) {
    val document by documentState.collectAsState()
    val transform by transformState.collectAsState()
    val density = LocalDensity.current
    val dpi = density.density * 160f  // §8.2
    val scrollState = rememberScrollState()
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    val cumulativeHeightPx: Float =
        viewportCalculator.computeCumulativeContentHeightPx(document, dpi)

    Box(
        modifier = modifier
            .verticalScroll(scrollState)
            .onSizeChanged { viewportSize = it }
            .pointerInput(Unit) { detectTransformGestures { /* zoom / pan */ } }
    ) {
        val viewportPages: List<PageViewport> = viewportCalculator.getPageViewports(
            document = document,
            scrollOffsetY = scrollState.value.toFloat(),
            transformState = transform,
            viewportSize = viewportSize,
        )
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(with(density) { cumulativeHeightPx.toDp() })
        ) {
            drawIntoCanvas { canvas ->
                renderingPipeline.renderViewport(
                    canvas = canvas.nativeCanvas,
                    document = document,
                    viewportPages = viewportPages,
                    mediaContext = RenderMediaContext(
                        target = RenderTarget.Screen,
                        dpi = dpi,
                    )
                )
            }
        }
    }
}
```

**레이어 분리의 효과**:

| 레이어 | 책임 | 좌표계 |
|--------|------|--------|
| **Box (viewport)** | scroll / gesture / zoom transform / viewport size 측정 | 화면 viewport 좌표 |
| **안 Canvas (content)** | Document content 출력. `Modifier.height(cumulativeContentHeightPx.toDp())` 로 Document.pages 의 cumulative content 높이 만큼 세로로 펼쳐진 단일 캔버스. RenderingPipeline 이 page 별 `canvas.translate(0f, pageTopContentPx)` 로 좌표계 분리. | Canvas content 좌표계 (px, dpi 기준 — zoom 무관) |

`viewportCalculator.getPageViewports` 는 ViewportCalculator 영역 — Renderer 는 `List<PageViewport>` 를 입력으로 받기만 합니다. 각 PageViewport 의 `pageLocalClip` 산출 (visible bounds 와 page bounds 의 교집합을 page-local 좌표계로 변환) 과 `pageTopContentPx` 산출 (Canvas content 좌표계 안 page top Y 누적) 은 외부 책임입니다.

**Compose recomposition 과 dirty rect**: `Document` 변경 시 Compose 가 recomposition 을 트리거하며, dirty rect 는 ViewModel 에 의해 propagate 됩니다. RenderingPipeline 은 dirtyRect 를 읽고 sub-renderer 에 전달하여 부분 재렌더 가능합니다.

### 12.2 PDF Export (PdfRenderingStack)

Library 모듈의 `PdfExporter` (Presentation Layer 의 `PdfExporterImpl`) 가 `RenderingPipeline.renderDocument` 를 호출합니다. Renderer 자체는 `PdfDocument` API 통합을 알지 못합니다 (SRP). PdfExporterImpl 이 callback (`onPageBegin` / `onPageEnd`) 안에서 `PdfDocument.startPage` / `finishPage` 를 호출하며, `onPageBegin` 의 반환값으로 `PdfDocument.Page.getCanvas()` 를 RenderingPipeline 에 전달합니다.

```kotlin
// PdfExporterImpl 측 호출 (참고용)
fun export(document: Document, outputStream: OutputStream) {
    val pdfDocument = PdfDocument()
    val pdfMediaContext = RenderMediaContext(
        target = RenderTarget.Pdf,
        dpi = PdfFormat.DPI)  // 72f, SSoT in PdfFormat

    renderingPipeline.renderDocument(
        document = document,
        mediaContext = pdfMediaContext,
        onPageBegin = { page, pageIndex ->
            val pageInfo = PdfDocument.PageInfo.Builder(
                widthPt  = (page.pageSettings.pageSize.widthEmu / 12700).toInt(),
                heightPt = (page.pageSettings.pageSize.heightEmu / 12700).toInt(),
                pageIndex + 1).create()
            val pdfPage = pdfDocument.startPage(pageInfo)
            pdfPage.canvas
        },
        onPageEnd = { _, _ ->
            // pdfDocument.finishPage 는 startPage 가 반환한 page 를 보유해야 하므로
            // 실제 구현은 closure 로 page 인스턴스 기억
        })

    pdfDocument.writeTo(outputStream)
    pdfDocument.close()
}
```

`PdfFormat.DPI` 등 PDF 매체 상수의 SSoT 는 `presentation/export/PdfFormat` 영역. Renderer 는 `mediaContext.dpi` 만 읽습니다.

### 12.3 Library Thumbnail (CanvasThumbnailGenerator)

Library 모듈의 `CanvasThumbnailGenerator` 가 첫 PermanentPage 를 Bitmap-backed Canvas 에 그립니다.

```kotlin
// CanvasThumbnailGenerator 측 호출 (참고용)
fun generate(document: Document, sizePx: IntSize): Bitmap? {
    val firstPage = document.pages.firstOrNull() as? PermanentPage ?: return null
    val bitmap = Bitmap.createBitmap(sizePx.width, sizePx.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val derivedDpi = (sizePx.width.toFloat() * 914400f) /
                     firstPage.pageSettings.pageSize.widthEmu.toFloat()
    val mediaContext = RenderMediaContext(
        target = RenderTarget.Thumbnail,
        dpi = derivedDpi)
    renderingPipeline.renderPage(canvas, document, firstPage, mediaContext)
    return bitmap
}
```

생성된 Bitmap 은 Library 모듈이 메모리 LRU + 디스크 cacheDir (WEBP_LOSSY q=85) 에 저장합니다. Renderer 는 Bitmap 을 반환만 하며, 캐시 운용은 Library 모듈 영역.

---

## 13. 책임 분배 (모델 / LayoutEngine / Editor / Renderer)

본 명세는 Renderer 의 시각화 동작만 다룹니다. 모델 / LayoutEngine / Editor / Renderer 의 책임 경계는 다음과 같습니다.

| 책임 | 모델 | LayoutEngine | Editor | Renderer |
|------|:----:|:------------:|:------:|:--------:|
| 정적 클래스 구조 / invariant | O | - | - | - |
| layout 계산 (line break / baseline / bounds) | - | O | - | - |
| EphemeralPage 자동 생성 / 소멸 | - | O | - | - |
| Reflow (paragraph 변경 시 cascading) | - | O | - | - |
| 격상 (Promotion) atomic transaction | - | O | - | - |
| Hit test 1차 매핑 (좌표 → paragraph / overlay) | - | O | - | - |
| 사용자 입력 → 모델 변경 명령 | - | - | O | - |
| 격상 트리거 detection | - | - | O | - |
| cursor / selection 상태 보유 | - | - | O | - |
| cursor / selection 의 좌표 query | - | O (API 제공) | O (호출) | - |
| Page 합성 순서 (Background → TextFlow → overlays) | - | - | - | O |
| `renderPage` 단일 entry point (매체 무관) | - | - | - | O |
| EMU → pixel / point 변환 (DPI 적용) | - | - | - | O |
| Sub-renderer 분배 (Text / Stroke / Shape / Image) | - | - | - | O |
| Paint pool / Typeface LRU / Bitmap cache | - | - | - | O |
| Baseline cache | - | O | - | - (위임 사용) |
| 매체별 setup / teardown (PDF startPage 등) | - | - | - | - (callback 으로 외부 위임) |
| `.dnote` 직렬화 / 역직렬화 | - | - | - | - (Data Layer / Serializer) |

---

## 14. 본 명세의 범위

본 문서는 **Renderer 의 시각화 동작과 인터페이스 시그니처**만 명세합니다. 다음은 별도 명세 영역입니다.

- **Domain Model 정적 구조**: 클래스 / 식별자 / 좌표 타입 / invariant — [Domain Model v0.6](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.6)
- **LayoutEngine 동적 알고리즘**: Layout / Reflow / Promotion atomicity / Hit Test / 캐싱 — [LayoutEngine v0.4](/Docs/Specs/layout-engine/docunote-layout-engine-spec-v0.4)
- **Editor 사용자 입력 처리**: 격상 트리거 detection / Backspace 영향 범위 / IME / Undo·Redo / ViewModel 통합 — [Editor v0.6](/Docs/Specs/editor/docunote-editor-spec-v0.5)
- **`.dnote` schema 직렬화 형식 명세**: ZIP container / manifest.json / document.json / media/ — [.dnote v2.5](/Docs/Specs/dnote/dnote-format-spec-v2.5)
- **Library 모듈**: Index / Thumbnail cache 운용 / Document CRUD (Renderer 와의 협력만 §12.3 에 명시)
- **PdfExporter 구현**: SAF 통합 / `PdfDocument.startPage` / `finishPage` 시퀀스 (Renderer 와의 협력만 §12.2 에 명시)
- **테스트 전략**: 시각 회귀 자동화 (PSNR / SSIM 등 — §7.2 Open Issue)
- **Compose / GraphicsLayer 최적화**: dirty rect propagation 의 Compose 측 구현 (Renderer 는 dirtyRect 입력만 받음)

---

## 15. 참고

### 15.1 관련 코드 위치

| 모듈 | 절대 경로 |
|------|-----------|
| RenderingPipeline 인터페이스 / 구현 | `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/presentation/rendering/RenderingPipeline.kt` |
| PageViewport (data class — `page` / `pageLocalClip` / `pageTopContentPx` 필드) | `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/presentation/rendering/PageViewport.kt` |
| ViewportCalculator 인터페이스 (`getPageViewports` / `constrainTransform` / `computeCumulativeContentHeightPx` / `computeCumulativeContentWidthPx`) | `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportCalculator.kt` |
| InputCoordinateResolver 인터페이스 (`contentPixelToPageLocalEMU`) + PageLocalHit | `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt` |
| ViewportManagerImpl (ViewportCalculator + InputCoordinateResolver 구현체) | `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportManager.kt` |
| TextRenderer | `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/presentation/rendering/TextRenderer.kt` |
| BackgroundRenderer | `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/presentation/rendering/BackgroundRenderer.kt` |
| Stroke path 산출 | `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/presentation/rendering/StrokePathGenerator.kt` |
| Stroke path 변환 | `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/presentation/rendering/StrokePathConverter.kt` |
| Cursor / Selection 시각화 | `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/presentation/rendering/CursorRenderer.kt`, `SelectionRenderer.kt` |
| Render cache (Paint Pool / Typeface LRU) | `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/presentation/rendering/cache/RenderCache.kt` |
| Canvas 변환 helper | `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/presentation/rendering/util/CanvasTransformHelper.kt` |
| 좌표 변환 SSoT (Domain) | `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/domain/layout/CoordinateSystem.kt` |
| PDF 매체 상수 SSoT | `/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/presentation/export/PdfFormat.kt` |

본 명세의 인터페이스 시그니처는 Page-First 도메인 모델 도입 시점의 목표 설계입니다.

### 15.2 관련 명세

- [Domain Model Specification v0.6](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.6) — Page / PermanentPage / EphemeralPage / TextFlow / FlowRange / Paragraph / Run / PageElement 정적 구조 및 invariant
- [LayoutEngine Specification v0.4](/Docs/Specs/layout-engine/docunote-layout-engine-spec-v0.4) — Layout 계산 / EphemeralPage 자동 생성·소멸 / Reflow / 격상 atomicity / Hit Test / 캐싱
- [Editor Specification v0.6](/Docs/Specs/editor/docunote-editor-spec-v0.5) — 사용자 입력 → 모델 변경 / 격상 트리거 / cursor·selection 보존 / IME / Undo·Redo / ViewModel 통합
- [.dnote Format Specification v2.5](/Docs/Specs/dnote/dnote-format-spec-v2.5) — ZIP container / manifest.json / document.json / media/

---

**문서 종료**
