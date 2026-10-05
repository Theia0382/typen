# Docunote Renderer Spec

## 메타데이터

| 항목 | 내용 |
|------|------|
| Date | 2026-08-09 |
| Status | Draft |
| Scope | Renderer 시각화 동작 (단일 `renderPage` entry point / 합성 순서 / sub-renderer 분배 / 매체별 처리 / 좌표 공간 체인 / 가역 Viewport 변환 / 캐싱 / 순차 2블록 clip (텍스트·element 모두 page bounds) / page-by-page translate / 콘텐츠 캔버스 노드 extent 예산) |
| Bounded Context | `presentation/rendering` |
| Related | [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec), [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec), [Editor Spec](/Docs/Specs/editor/docunote-editor-spec), [UI 조립 Spec](/Docs/Specs/ui-assembly/docunote-ui-assembly-spec), [Export Spec](/Docs/Specs/export/docunote-export-spec), [Library Spec](/Docs/Specs/library/docunote-library-spec) |

---

## 0. 표기 규약

본 명세의 의사코드와 산식 표기 규약입니다.

- **의사코드는 추상 표기**: 본 명세의 의사코드는 알고리즘 흐름을 추상적으로 표현하며, 실제 Kotlin 타입·문법을 전제하지 않습니다. `.copy()` / `subList()` / 산술 연산자 등은 의도를 드러내는 추상 표기이며, 실 구현의 타입 서명·null 처리·정밀도는 별도 영역입니다.
- **좌표 산식**: 변환 산식의 `scale` / `offset` / `dpi` 등은 실수(부동소수) 스칼라이며, EMU 좌표는 정수(Long)입니다. 산식에서 단위(EMU / px / point)는 각 식의 좌우 항목에 맞춰 해석합니다.
- **섹션 참조**: 같은 문서 안 섹션 참조는 `§N` plain 표기를 사용합니다. 외부 명세 참조만 링크를 사용합니다.
- **Kotlin 시그니처 블록**: `kotlin` 으로 표기된 블록은 인터페이스 계약(시그니처 + 의미)을 정의합니다. 본문 알고리즘 블록(언어 미표기)은 추상 의사코드입니다.
- **절 등급 표기**: 절 제목에 붙는 대괄호 표기는 그 절의 인용 자격을 가릅니다.
  - **[계약]** — 코드와의 일치가 실측 검증된 규범. 코드 대응 앵커를 병기하며, 구현·재구현의 근거로 인용 가능합니다.
  - **[목표 설계]** — 설계 의도. 코드와 일치하지 않을 수 있으며, 구현 근거로 인용해서는 안 됩니다.
  - **[위임]** — 정본을 타 문서로 넘기거나 참조 목록만 담는 절. 자체 규범을 갖지 않으므로 코드 대응 앵커를 두지 않습니다.

  무표기 절은 금지되며 예외는 문서 머리의 메타데이터 표와 본 절뿐입니다.
- **절 번호 안정**: 절 번호는 개정 간 안정 유지합니다. 재배열·번호 재사용을 금지하며 신설 절은 말미에 추가합니다 (코드 KDoc 의 무버전 인용 "Renderer Spec §N" 이 성립하기 위한 전제입니다).
- **불변식 ID 전역 유일**: 본 명세 자체 invariant ID 는 `INV-A`~`INV-F`(§8.6.2)·`JUMP-Y`(§16.1)·`FOLLOW-Y′`(§20.3) 입니다. 모델 계층의 invariant ID(`I-*`)는 [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) 이 정의하며 본 명세는 인용만 합니다.
- **타 모듈 책임 금지**: 타 모듈의 책임을 서술하지 않습니다. 책임 분배의 정본은 [Overview](/Docs/Overview) 의 모듈 지도이며, 본 명세는 자기 모듈의 의존 관계를 §2.4 Outbound 로만 표현합니다.
- **코드 대응 앵커**: 심볼 기반(`{경로.kt:심볼}`)으로 적습니다. 라인 번호는 적지 않습니다. 경로는 코드 저장소 루트 기준입니다 (`app/src/main/java/com/starpiece/docunote/…`).

---

## 1. Overview [목표 설계]

### 1.1 목적 [목표 설계]

Docunote 의 **Renderer 시각화 동작**을 정의합니다. 본 명세는 [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) 의 정적 구조와 [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec) 의 layout 결과 위에서 Renderer 가 책임지는 동작 — 매체 무관 단일 `renderPage` entry point, Page 단위 합성 순서, sub-renderer 분배 (Text / Stroke / Shape / Image / Background), 매체별 처리 (Screen / PDF / Thumbnail), EMU ↔ pixel/point 변환, 좌표 공간 체인과 가역 Viewport 변환, 캐싱, page-by-page translate (Canvas content 좌표계 안 page 별 좌표계 분리) — 을 다룹니다.

본 명세는 Renderer 의 시그니처 / 합성 알고리즘 / 좌표·변환 계약에 한정합니다. 다음은 별도 명세 영역입니다 (§14 참조).

- Domain Model 정적 구조 (클래스 / invariant) — [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec)
- LayoutEngine 동적 알고리즘 (Layout / Reflow / Promotion atomicity / Hit Test / 캐싱) — [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec)
- Editor 사용자 입력 → 모델 변경 — [Editor Spec](/Docs/Specs/editor/docunote-editor-spec)
- `.dnote` 직렬화 형식 — [.dnote 형식 Spec](/Docs/Specs/dnote/dnote-format-spec)
- Library 모듈 (인덱스 · 썸네일의 생성 시점 · 캐시 · 무효화) — [Library Spec](/Docs/Specs/library/docunote-library-spec)
- PDF 출력 (PDF 문서 생성 시퀀스 · 페이지 박스 · 스레드와 실패 처분) — [Export Spec](/Docs/Specs/export/docunote-export-spec) (Renderer 와의 협력만 §12.2 에 명시)
- 테스트 전략 (시각 회귀 PSNR / SSIM 등) — [테스트 전략](/Docs/QA/테스트전략)

### 1.2 책임 범위 [계약]

Renderer 는 Domain Model + LayoutEngine 의 결과 위에서 다음 시각화 동작을 책임집니다.

| 책임 | 설명 |
|------|------|
| **A. 단일 `renderPage` entry point** | 화면 / PDF / 썸네일 모두 동일 entry point. 매체 차이는 `RenderMediaContext` 만으로 표현 |
| **B. Page 단위 합성 순서** | Background → TextFlow → overlays (합성 순서 — 겹침 층 → 층 안 리스트 순서, §4.3) 의 결정론적 순서 |
| **C. PermanentPage / EphemeralPage 분기** | 둘 다 `LayoutEngine.computePageTextSlice` (§2.2) 가 반환하는 표시 슬라이스를 그대로 소비한다 — PermanentPage 는 자기 `flow.paragraphs` 중 fit 경계까지, EphemeralPage 는 owner PermanentPage 의 `flow.paragraphs` 중 자기 슬라이스가 가리키는 line 범위까지 (§4.2) |
| **D. Sub-renderer 분배** | Text / Stroke / Shape / Image / Background 각각 SRP 단위 위임 |
| **E. 매체별 처리** | Screen (120Hz / Viewport), PDF (PdfDocument API / 벡터 / 폰트 임베딩), Thumbnail (첫 PermanentPage / WEBP). dirtyRect culling 은 매체 공통 입력이며 현행 생산자는 없다 (§12.1) |
| **F. 좌표 공간 변환** | page-local EMU → 매체 단위 (pixel / point) 스칼라 변환 + content px ↔ screen px 가역 Viewport 변환 |
| **G. 캐싱** | Paint Pool / Typeface LRU / Bitmap 캐시. Baseline 캐시는 LayoutEngine 위임 |
| **H. PDF 시각 동등성 보장** | 동일 entry point + 동일 LayoutEngine 결과 + 동일 폰트 + 동일 결정론적 Brush |

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/rendering/DefaultPageRenderer.kt:DefaultPageRenderer`

### 1.3 핵심 설계 원칙 [목표 설계]

- **단일 entry point (`renderPage`)**: 매체 무관 동일 함수. 매체별 차이는 `RenderMediaContext` (래스터 DPI / dirtyRect / target) 으로만 표현 — 텍스트 측정 격자는 매체 무관 정준 DPI([Overview](/Docs/Overview) §5.2)라 `RenderMediaContext` 의 인자가 아님. 매체별 캔버스 변환 트릭 (canvas pre-translate 등) 사용 안 함.
- **Input only consumer**: Renderer 는 Domain Model + LayoutEngine 결과 + 매체 컨텍스트의 함수. Renderer 는 모델을 변경하거나 LayoutEngine 알고리즘을 수행하지 않음. line break / 문단 블록 오프셋 / line-local baseline (`PageTextSlice.topYInContent` · `ParagraphLineLayout.baselineOffset`) 은 LayoutEngine 의 cache 결과를 그대로 사용.
- **Page 가 영속 모델의 1차 시민**: PermanentPage / EphemeralPage 모두 Document.pages 의 평탄 sequence. Renderer 는 sequence 를 순회하며 각 Page 에 동일 `renderPage` 를 호출. EphemeralPage 의 `flowRange` viewport 도출은 부모 PermanentPage lookup 으로만 표현 (캔버스 변환 0).
- **합성 순서 결정론**: Background → TextFlow → overlays. overlays 는 합성 순서 — `zOrder`(겹침 층 값: 도형·이미지 0 · 손글씨 1) 오름차순, 같은 층 안은 `overlays` 리스트 순서(stable) — 로 그리므로 전체 겹침은 텍스트 < 도형·이미지 < 손글씨다. 합성 순서의 유일 권위는 domain 합성 함수 `inCompositionOrder` 이며([Overview](/Docs/Overview) §5.2) Renderer 는 정렬 규칙을 따로 두지 않는다 (§4.3). 매체 무관 동일.
- **EMU 입력 / 매체별 출력**: Renderer 의 input 좌표는 EMU. 매체별 단위 (screen px / PDF point / thumbnail px) 래스터 변환은 `RenderMediaContext.dpi`(래스터 DPI) 만으로 결정. 입력 EMU 를 만든 텍스트 측정은 정준 DPI 에서 수행되어 LayoutEngine 결과로 들어오므로, 래스터 DPI 는 line 격자를 바꾸지 않음.
- **좌표 변환 단일 권위**: page-local EMU ↔ 매체 px 의 스칼라 변환 권위는 `CoordinateSystem` (§8.4), page-local px 을 content px 공간의 제자리로 옮기는 **페이지 원점 병진**(가로 문서 최대 폭 중심축 정렬 · 세로 누적)의 산출 권위는 `ViewportManagerImpl` (§3.4·§11.9.4 — 기존 구현체 안의 단일 순회, 캐시 없음), content px ↔ screen px 의 zoom/pan 변환 권위는 `TransformState` (§8.6). 이 권위들 외 신규 변환 layer 를 도입하지 않음 (§8.6 INV-F).
- **Sub-renderer SRP**: Text / Stroke / Shape / Image / Background 각각 독립 인터페이스. 새 element 종류는 sub-renderer 인터페이스·구현 추가와 함께 분배 갈래 · `DefaultPageRenderer` 생성자 인자 · 세 렌더 스택(Editor · PDF · 썸네일) 조립을 고친다 — 분배는 포괄 갈래 없는 분기라 누락이 컴파일 오류로 드러난다. 전체 지점은 [element 종류 추가 가이드](/Docs/Guidelines/element종류추가가이드).
- **Domain Layer 순수성**: Renderer 인터페이스는 Presentation Layer 위치 (`app/src/main/java/com/starpiece/docunote/presentation/rendering/`). Renderer 자체는 Android Canvas / Paint / Path API 를 사용 (Presentation 영역 정당). Domain Layer (Document / Page / TextFlow / Paragraph / `CoordinateSystem` / `TransformState`) 는 플랫폼 의존 0.
- **PDF 시각 동등성**: Screen / PDF / Thumbnail 모두 동일 entry point + 동일 LayoutEngine cache + 동일 폰트 + 동일 결정론적 Brush 사용. 매체별 차이는 래스터 DPI 만 — 측정은 정준 DPI 라 line 격자 · 쪽수까지 매체 공통.

### 1.4 관련 명세 [위임]

본 명세는 다음 세 spec 의 정의를 1차 참조합니다. 본 명세 안에서 세 spec 의 정의를 재명세하지 않으며, 시그니처와 결과 cache 만 사용합니다.

- [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) — `Document`, `Page` (sealed: `PermanentPage` / `EphemeralPage`), `TextFlow`, `FlowRange`, `Paragraph`, `Run`, `PageElement` (sealed: `StrokeElement` / `ShapeElement` / `ImageElement`), `PageSettings`, `RectEMU`, `PointEMU` 정의. `CoordinateSystem` (EMU 상수·스칼라 변환), `TransformState` (zoom/pan 가역 변환) 의 Domain Layer 위치
- [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec) — `LayoutEngine.computeContentArea`, `LayoutEngine.getLineLayout`, `ParagraphLineLayout`, `ITextMeasurement` 시그니처 및 캐시 의미. page-local EMU / TextBlock-local EMU 좌표 공간 정의 (변환은 호출자 위임)
- [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) — cursor / selection 의 Domain 식별자 표현. cursor / selection / 조합 구간 시각화 레이어(`CursorLayer`·`SelectionLayer`·`ComposingUnderlineLayer`, `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/`)의 draw 는 본 명세 밖이다 — 본 명세는 그 레이어들의 합성 위치와 좌표 공간(§6.1.1)만 규정하며, 식별자 → RectEMU 매핑은 LayoutEngine `resolveCaretPosition` / `resolveSelectionBounds` 로 위임된다 (§18.1). §5.5 element 좌표 산술 책임 경계 (Domain 은 좌표 미해석 — §8.6 과 직교 분담)

### 1.5 좌표계 / 단위 (좌표 공간 6단계 체인) [계약]

Renderer 의 좌표는 6 단계 공간 체인으로 정의됩니다. 인접 공간 사이의 각 변환은 단 하나의 권위(SSoT)를 가지며, 어떤 모듈도 인접 변환을 손으로 재구현하지 않습니다. 체인의 형식 정의는 §8.5, 가역 Viewport 변환 계약은 §8.6 입니다.

| 공간 | 단위 | → 다음 공간 변환 | 변환 권위 (SSoT) | 가역성 |
|------|------|------------------|------------------|--------|
| **Domain EMU** | EMU (Document 절대) | 문단 배치로 TextBlock-local EMU 산출 | LayoutEngine ([LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec)) — 변환이 아니라 배치 | (도메인) |
| **TextBlock-local EMU** | EMU (정의: [Overview](/Docs/Overview) §5.6, 가산 규칙 정본: [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec) §1.4) | contentArea.top 가산 → page-local EMU | `LayoutEngine.computePageTextSlice` (배치 Y 생산) + `LayoutEngine.computeContentArea` (원점 생산) | 정/역 (감산) |
| **page-local EMU** | EMU (page 좌상단 = `(0, 0)`) | `× emuToPixel(dpi)` + 페이지 원점 병진 → content px | `CoordinateSystem.emuToPixel` (§8.4) 스칼라 + 페이지 원점 `ViewportManagerImpl` 산출 (§3.4) | 정/역 (원점 감산 + `pixelToEMU`) |
| **content px** | px (dpi 기준, zoom 무관) | `× TransformState.contentToScreen` → screen px | `TransformState.contentToScreen` / `screenToContent` (§8.6) | **정/역 가역 — §8.6 INV-E** |
| **screen px** | px (viewport 좌표) | Compose graphicsLayer / pointerInput 좌표 | Compose framework (graphicsLayer — §6.1) | (framework) |
| **Compose Offset** | px (pointerInput event) | 입력 진입 (역변환 시작점) | — | (입력 진입) |

| 매체 출력 단위 | 공식 | 비고 |
|----------------|------|------|
| Screen 출력 단위 (px) | `px = emu / 914400 * dpi` | `dpi` 는 디바이스 density |
| PDF 출력 단위 (PDF point) | `point = emu / 12700` | 1pt = 1/72 inch, 12,700 EMU = 1 PDF point |
| Thumbnail 출력 단위 (px) | `px = emu / 914400 * dpi` | 매체 DPI 는 [Overview](/Docs/Overview) §5.2 SSoT 표 (PDF·썸네일 72f 고정, 화면 density×160) — 정의 위치 §8.2 |
| 변환 상수 SSoT | `app/src/main/java/com/starpiece/docunote/domain/layout/CoordinateSystem.kt:CoordinateSystem` | `EMU_PER_INCH = 914,400`, `EMU_PER_PT = 12,700`, `EMU_PER_CM = 360,000` |

Renderer 자체는 매체별 래스터 DPI 만 보유합니다. EMU 변환 상수는 Domain Layer 의 `CoordinateSystem` 을 그대로 호출합니다 (DRY / SSoT). 페이지 원점은 Renderer 가 산출하지 않고 `PageViewport` 로 전달받아 적용만 합니다 (§3.4) — PDF 는 page 마다 전용 표면이라 원점 병진이 없고, Thumbnail 은 첫 page 단독 표면이라 원점이 `(0, 0)` 입니다. content px ↔ screen px 의 zoom/pan 변환은 Domain Layer 의 `TransformState` (Android 타입 의존 0) 가 유일 권위이며, Screen 매체에서만 적용됩니다 (PDF / Thumbnail 은 content px = 매체 px 로 zoom/pan 무관).

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/CoordinateSystem.kt:CoordinateSystem` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportManager.kt:ViewportManagerImpl` · `app/src/main/java/com/starpiece/docunote/domain/layout/TransformState.kt:TransformState`

---

## 2. 의존 인터페이스 [목표 설계]

### 2.1 Domain Model 입력 [목표 설계]

Renderer 는 [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) 의 다음 클래스를 입력으로 받습니다.

- `Document` — `renderDocument` 의 최상위 입력
- `Page` (sealed: `PermanentPage` / `EphemeralPage`) — `renderPage` 의 입력
- `PermanentPage.flow.paragraphs` — TextFlow 합성 입력
- `PermanentPage.ephemeralPageIds` — Document.pages 의 평탄 sequence 와 일관된 자식 chain (Renderer 는 sequence 만 순회)
- `EphemeralPage.flowRange` — 부모 `flow.paragraphs[startParaIndex, endParaIndex)` viewport
- `Page.pageSettings` — Background 산출 / contentArea 산출 / DPI 기반 좌표 변환 입력
- `Page.overlays` — overlay 합성 입력 (합성 순서는 §4.3)
- `Run.format`, `Paragraph.format` — TextRenderer 의 Paint 산출 입력

Renderer 는 모델을 변경하지 않습니다. 모든 입력은 immutable 로 가정합니다.

### 2.2 LayoutEngine 결과 (Layout cache) [계약]

Renderer 는 [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec) 의 다음 API / cache 를 호출합니다.

| API / cache | 호출 시점 |
|-------------|----------|
| `computeContentArea(pageSettings)` | Page 의 contentArea (margins 적용 후 텍스트 영역) 산출 |
| `getLineLayout(document, paragraphId, contentWidthEmu)` | Paragraph 의 line layout (line break + line height + baseline) 조회 — 캐시 hit 우선 |
| `computePageTextSlice(document, pageId)` | Page 가 표시하는 문단별 line 범위·배치 Y·부분 높이(`PageTextSlice.entries`) 조회 — 렌더 / hit-test / caret·selection 이 공유하는 표시 슬라이스의 단일 생산자 (§3.3·§4.2) |
| `ParagraphLineLayout` 결과 | 각 line 의 `segments` / `lineHeight` / `baselineOffset` / `width` |

Renderer 는 LayoutEngine 의 `applyTextFlowChange` / `promote` 등 모델 변경 API 는 호출하지 않습니다. 조회 전용 query API 3종 (`computeContentArea` / `getLineLayout` / `computePageTextSlice`) 만 사용합니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/rendering/DefaultPageRenderer.kt:render`

### 2.3 Android Canvas / Paint / Path [목표 설계]

Renderer 는 Android `Canvas`, `Paint`, `Path`, `Matrix`, `Typeface` API 를 직접 사용합니다 (Presentation Layer 영역 정당). Sub-renderer 별 사용 API:

| Sub-renderer | 주요 API |
|--------------|---------|
| TextRenderer | `Canvas.drawText`, `Paint`, `Typeface.CustomFallbackBuilder`, `Paint.getFontMetrics` |
| StrokeRenderer | `Canvas.drawPath`, `Path`, `Paint` (FILL / STROKE) |
| ShapeRenderer | `Canvas.drawPath`, `Canvas.drawRect`, `Canvas.drawOval`, `Path`, `Paint` |
| ImageRenderer | `Canvas.drawBitmap`, `Bitmap`, `Matrix` |
| BackgroundRenderer | `Canvas.drawColor`, `Canvas.drawLine`, `Paint` |

PDF 매체에서는 `Canvas` 가 `PdfDocument.Page.getCanvas()` 로 반환된 Canvas 인스턴스이며, 동일 API 호출이 PDF stream 으로 기록됩니다. Thumbnail 매체에서는 Bitmap-backed Canvas 를 사용합니다.

Screen 매체에서는 추가로 Compose `Modifier.graphicsLayer` 가 content px ↔ screen px 의 zoom/pan 변환을 GPU layer 수준에서 합성합니다 (§6.1 / §8.6). graphicsLayer 는 Canvas drawCall 의 page-local 변환과 직교하며 (§8.5 의 2단계 분리), Renderer 의 `renderViewport` / `renderPage` 시그니처에는 노출되지 않습니다 (매체 무관 단일 진입점 보존).

### 2.4 Outbound — 의존하는 타 모듈 API [계약]

| 의존 API | 소유 | 코드 대응 |
|---|---|---|
| `LayoutEngine.computePageTextSlice(document, pageId)` | [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:computePageTextSlice` |
| `LayoutEngine.computeContentArea(pageSettings)` | [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:computeContentArea` |
| `LayoutEngine.getLineLayout(document, paragraphId, contentWidthEmu)` | [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:getLineLayout` |
| `LayoutEngine.resolveCaretPosition(document, paragraphId, charOffset, affinity)` | [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:resolveCaretPosition` |
| `LayoutEngine.resolveSelectionBounds(document, start…, end…)` | [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:resolveSelectionBounds` |
| `LayoutEngine.measureRunsWidth(runs)` (§23.5 — 문자 0 개로 접힌 텍스트 되돌림 대상의 밴드 폭 = 사라진 조각의 측정 폭) | [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:measureRunsWidth` |
| `Document` / `Page` / `PermanentPage` / `EphemeralPage` / `TextFlow` / `Paragraph` / `Run` / `PageElement` / `RectEMU` / `PointEMU` · `PageElement.displayBoundsEmu()` (변환이 반영된 표시 rect — §23.2 착지 사각형의 재료, 정의는 [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) §3.9) | [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) | `app/src/main/java/com/starpiece/docunote/domain/document/model/Document.kt:Document` · `app/src/main/java/com/starpiece/docunote/domain/document/model/PageElement.kt:displayBoundsEmu` |
| `List<PageElement>.inCompositionOrder()` (§4.3 — overlay 합성 순서의 유일 권위. overlay hit-test · 순서 조정 · §23.2 되돌림 대조가 같은 함수를 공유한다) | [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) §3.9 | `app/src/main/java/com/starpiece/docunote/domain/document/OverlayComposition.kt:inCompositionOrder` |
| `CoordinateSystem` (EMU ↔ 매체 단위 스칼라 변환) | [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) §3.13.6 | `app/src/main/java/com/starpiece/docunote/domain/layout/CoordinateSystem.kt:CoordinateSystem` |
| `TransformState` (content px ↔ screen px 가역 변환 — 계약 소유는 본 명세 §8.6) | 본 명세 | `app/src/main/java/com/starpiece/docunote/domain/layout/TransformState.kt:TransformState` |
| `ViewportAnchor` (뷰포트 앵커 값 타입 — 페이지 id · 평탄 순번 · page-local EMU 점. `TransformState` 와 같은 domain 패키지이며 계약 소유는 본 명세 §24) | 본 명세 | `app/src/main/java/com/starpiece/docunote/domain/layout/ViewportAnchor.kt:ViewportAnchor` |
| `DpiConstants` (density ↔ DPI 등식) | [Overview](/Docs/Overview) §5.2 SSoT 표 | `app/src/main/java/com/starpiece/docunote/domain/layout/DpiConstants.kt:DpiConstants` |
| `DeterministicBrush` (Brush 종류별 outline 산출 정책) | [handwriting Spec](/Docs/Specs/handwriting/docunote-handwriting-spec) | `app/src/main/java/com/starpiece/docunote/domain/handwriting/brush/DeterministicBrush.kt:DeterministicBrush` |
| `BrushPathBuilder.buildPath(element, strokePathGenerator, reusablePath)` (§23.4 — 획 글로우가 잉크와 같은 경로를 재사용) | [handwriting Spec](/Docs/Specs/handwriting/docunote-handwriting-spec) §5.4 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/BrushPathBuilder.kt:buildPath` |
| `ShapeType` / `ShapeStyle` | [shape Spec](/Docs/Specs/shape/docunote-shape-spec) | `app/src/main/java/com/starpiece/docunote/domain/shape/model/ShapeType.kt:ShapeType` |
| `LineInkExtent.MITER_LIMIT` (§5.6 — 선 Paint 의 `strokeMiter`. 배치 판정의 선 잉크 돌출 산식과 같은 miter 한도) | [shape Spec](/Docs/Specs/shape/docunote-shape-spec) §2.8 | `app/src/main/java/com/starpiece/docunote/domain/shape/model/LineInkExtent.kt:MITER_LIMIT` |
| `ElementTransform.transformedCorners(bounds)` (§23.4 — 이미지 강조의 회전 사각형 꼭짓점, 둘레 순서) | [shape Spec](/Docs/Specs/shape/docunote-shape-spec) §2.6 | `app/src/main/java/com/starpiece/docunote/domain/layout/model/ElementTransform.kt:transformedCorners` |
| `ImageBitmapCache` / `ImageByteSourceResolver` | [image Spec](/Docs/Specs/image/docunote-image-spec) | `app/src/main/java/com/starpiece/docunote/presentation/image/cache/ImageBitmapCache.kt:ImageBitmapCache` |
| `LinePaintConfigurator` (본 명세 자체 소유 — §5.6) | 본 명세 | `app/src/main/java/com/starpiece/docunote/presentation/rendering/util/LinePaintConfigurator.kt:LinePaintConfigurator` |
| `EditorViewModel.lastOutcome` / `ExecutionOutcome.isMoveCursorCoordinateUnresolvable()` (§20.1 제외 경로 판별 — 탭 dispatch 가 커서를 찍은 지점에 놓았는지) | [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §13.5·§24.5 | `app/src/main/java/com/starpiece/docunote/domain/editor/EditorEngineImpl.kt:isMoveCursorCoordinateUnresolvable` |
| `RevealTarget` / `RevealArea` (되돌림 대상 — §23.2 가 소비하는 산출값) · `EditorViewModel.revealRequest` / `:onRevealHandled` (§23.1 단발 요청 채널의 생산·소진 표면) | [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §10.4·§13.5 | `app/src/main/java/com/starpiece/docunote/domain/editor/RevealTarget.kt:RevealTarget` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:revealRequest` |

Renderer 가 제공하는 API (Inbound) 는 §11.10 입니다.

---

## 3. `renderPage` 단일 entry point [목표 설계]

### 3.1 시그니처 [목표 설계]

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
 * @param mediaContext 매체별 파라미터 (DPI / dirtyRect / target)
 */
fun renderPage(
    canvas: Canvas,
    document: Document,
    page: Page,
    mediaContext: RenderMediaContext
)
```

### 3.2 `RenderMediaContext` (매체별 파라미터) [목표 설계]

매체 차이는 본 데이터 클래스로만 표현됩니다 — 텍스트 측정 격자(정준 DPI)는 매체 차이가 아니므로 여기 실리지 않습니다.

```kotlin
/**
 * 매체별 렌더링 파라미터. 동일 renderPage 가 매체에 따라 다르게 동작하는 유일한 입력.
 *
 * @property target 매체 종류 (Screen / Pdf / Thumbnail)
 * @property dpi 매체의 래스터 dot-per-inch. EMU → 매체 단위 래스터 변환의 유일한 스칼라 — 텍스트 측정 격자는 정준 DPI 이며 이 값과 무관하다.
 * @property dirtyRect 변경된 Page-local 영역 (EMU). null 이면 전체 재렌더. 부분 재렌더 시 sub-renderer 가 자기 bounds ∩ dirtyRect 만 그림.
 * @property reservedColor PDF / Thumbnail 등 색공간 hint (sRGB 가정 시 default).
 */
data class RenderMediaContext(
    val target: RenderTarget,
    val dpi: Float,
    val dirtyRect: RectEMU? = null,
    val reservedColor: ColorSpaceHint = ColorSpaceHint.SRGB
)

enum class RenderTarget { Screen, Pdf, Thumbnail }

enum class ColorSpaceHint { SRGB }
```

`RenderMediaContext` 는 zoom/pan 정보(`TransformState`)를 포함하지 않습니다. content px ↔ screen px 의 zoom/pan 변환은 Screen 매체의 Compose graphicsLayer 가 Renderer 외부에서 합성하므로 (§6.1 / §8.6), Renderer 의 입력은 항상 content px 좌표계 안에서 작동합니다 (매체 무관 단일 진입점 보존).

### 3.3 매체 무관 합성 알고리즘 — 순차 2블록 clip [계약]

`renderPage` 는 텍스트와 element(overlay) 를 **분리된 두 블록**으로 순차 그리되, 두 블록 모두 페이지 전체 extent(**page bounds**, `PageSize.toRectEMU()`) 로 clip 합니다. 여백(`margins`)은 텍스트 배치(contentArea)의 입력이지 clip 경계가 아닙니다 — contentArea 가 강제 1줄·1문자를 담지 못하는 퇴화 구성에서도 넘친 텍스트는 페이지 경계까지 그대로 보입니다(강제 배치의 거동 자체는 [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec) §3.4 소유). 두 블록은 완전히 분리된 `save`/`clipRect`/`restore` 쌍입니다(교집합 유지 목적의 중첩 clip 없음) — element 블록에 진입할 때는 텍스트 블록의 clip 이 이미 `restore` 로 벗겨진 뒤이므로, element 의 실효 clip 은 항상 page bounds 그 자체입니다. 두 블록이 같은 extent 를 소비하므로 "element 의 실효 clip 이 텍스트 clip 안에 중첩되지 않는다" 는 구조 불변식은 clip 범위로는 관측되지 않으며, `save`/`clipRect`/`restore` 쌍이 정확히 **2회씩 비중첩 순서**로 일어난다는 사실(개수·순서)로만 관측됩니다 — 두 블록을 하나로 접는 구현은 범위 관측을 통과하므로 개수·순서가 유일한 판별자입니다. Background 는 두 clip 블록보다 **먼저** 그려 **Renderer 가 분배하는 두 clip 블록**의 영향을 받지 않습니다(합성층 viewport clip 은 별개 — 소유자는 Editor 합성층, §6.1.1) — 그림자와 테두리(§4.1 — page bounds 밖까지 확장되는 배경 합성 요소)가 이 두 clip 블록에 잘리지 않습니다.

```
// 매체 무관 합성 본문 — PageRenderer.render (§11.2) 가 소유한다
fun renderPage(canvas: Canvas, document: Document, page: Page, mediaContext: RenderMediaContext,
               skipElementIds: Set<ElementId> = emptySet())
    // 1. Background 합성 — 두 clip 블록보다 선행 (그림자·테두리가 Renderer 의 두 clip 블록 밖까지
    //    그려짐 — viewport clip 은 별개, 소유자는 Editor 합성층)
    backgroundRenderer.render(canvas, page.pageSettings, mediaContext)

    // 텍스트·element 두 블록이 같은 rect 를 소비한다 — 여백은 renderTextFlow 의 배치 입력이지 clip 이 아니다
    val pageBoundsClip = page.pageSettings.pageSize.toRectEMU().toMediaRectF(mediaContext.dpi)  // §8.3 — 프리뷰 clip 과 공유하는 단일 산출점

    // 표시 슬라이스 질의 — PermanentPage 는 fit 경계까지, EphemeralPage 는 자기 flowRange
    // 구간까지의 분기 산출을 LayoutEngine.computePageTextSlice (§2.2) 가 전담한다. null 은
    // page 미발견 / orphan EphemeralPage (정상 상태에서 발생하지 않음) — fail-loud.
    val slice = layoutEngine.computePageTextSlice(document, page.id)
        ?: throw RenderingException("No PageTextSlice for page ${page.id}")
    // 슬라이스가 가리키는 문단 원본의 소유 PermanentPage 재해석 (page 와 document 인자
    // 불일치도 동일하게 fail-loud)
    val owner = document.pages.firstOrNull { it.id == slice.ownerPermanentPageId } as? PermanentPage
        ?: throw RenderingException("Slice owner PermanentPage not found")

    // 2. 텍스트 블록 — page bounds clip (강제 1줄·1문자는 페이지 경계까지 보인다)
    canvas.save()
    canvas.clipRect(pageBoundsClip)
    try
        renderTextFlow(canvas, document, owner.flow.paragraphs, slice,
            page.pageSettings, mediaContext)  // §4.2.1 — 본문 정의
    finally
        canvas.restore()  // 텍스트 블록의 clip 을 완전히 벗음 — element 블록과 중첩되지 않음

    // 3. element 블록 — page bounds clip (텍스트 블록과 같은 rect 로 재-clip, 무조건 실행 — overlays 0 이어도 clip)
    canvas.save()
    canvas.clipRect(pageBoundsClip)
    try
        renderOverlays(canvas, page.overlays, mediaContext, skipElementIds)  // §4.3 — 합성 순서 (inCompositionOrder)
    finally
        canvas.restore()
```

`skipElementIds` 는 기본값 `emptySet()` 이며, 기본값에서는 모든 overlay 를 합성합니다 — 파이프라인 진입점 `renderPage` / `renderDocument` (§11.1) 는 이 인자를 노출하지 않고 기본값으로 위임하므로 PDF / Thumbnail 매체는 항상 전량 합성입니다. Screen 매체의 `renderViewport` 만, 조작 중 element 를 Editor 가 ephemeral 소스로 직접 그리는 동안 committed 본체의 이중 렌더를 막기 위해 전달합니다.

`PageSize.toRectEMU()` 는 Domain Model 의 `PageSize` (`PageSettings.pageSize`) 가 보유한 **실효 치수** `(0, 0, widthEmu, heightEmu)` 그대로입니다 — 페이지 방향은 별도 필드가 아니라 치수의 대소(`PageSize.isWide`)에서 파생되므로, 배경(§4.1)·텍스트 clip·element clip·PDF 페이지 박스(§6.2)·적중 게이트의 페이지 경계 항([LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec) §11.1)은 전부 이 실효 치수 산식 하나를 그대로 소비합니다 — 렌더 clip 과 적중 게이트가 page bounds 산식을 공유하므로 "보이는 글자 위에 커서가 놓이지 않는" 비대칭이 생기지 않습니다. contentArea(같은 실효 치수에서 `margins` 를 뺀 값)는 텍스트 배치의 입력일 뿐 어느 clip 의 extent 도 아닙니다. 가로 페이지는 width > height 인 실효 치수로 저장돼 있을 뿐 별도 규약이 없습니다. 페이지마다 이 치수가 다를 수 있으며, 그 배치 규약은 §21 이 규정합니다.

EMU → 매체 단위 변환은 각 sub-renderer 가 `CoordinateSystem.emuToPixel` SSoT 스칼라 함수를 개별 호출하여 수행합니다 (§8). `renderOverlays` 는 §4.3 의 sub-renderer 분배를 수행합니다.

슬라이스의 `ownerPermanentPageId` 로부터 문단 원본을 소유한 PermanentPage 를 재해석하는 책임은 Renderer 가 집니다 (`document.pages` 선형 탐색) — `Document.findParentPermanentPage` 호출은 `computePageTextSlice` 내부(LayoutEngine)로 이동했고, Renderer 는 이 API 를 더 이상 직접 호출하지 않습니다. 걸침 문단이 있어도 두 clip 블록의 순서·구조(본 절)는 변경되지 않습니다 — 텍스트 블록의 page bounds clip 은 슬라이스가 이미 그 페이지 몫만 절단해 넘기므로 정상 구성에서는 defense-in-depth 로 남고, viewport 경계 clip 의 소유가 Editor 합성층 단독이라는 계약(본 명세는 분배하지 않음)은 [ADR-0026](/Docs/Decisions/ADR-0026-캔버스콘텐츠의viewport경계클리핑소유) 그대로입니다.

**잔여 대역 — 페이지 경계 절단.** clip 이 page bounds 이므로 텍스트 블록의 clip 이 실제로 무언가를 잘라내는 구성은 텍스트가 **페이지 밖**으로 나가는 것뿐입니다 — 세로는 강제 1줄의 줄 높이가 상 여백 아래 남은 높이를 넘을 때(`margins.top + lineHeight > pageSize.height`), 가로는 강제 1문자의 advance 가 좌 여백 오른쪽 남은 폭을 넘을 때(`margins.left + advance > pageSize.width`)이며, 그 구간의 구체 대역(폰트 metric 파생)은 [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec) §3.4 가 소유합니다. 이 대역에서 페이지 종류·구성에 따른 분기는 없습니다 — 줄 간격·문단 전후 간격이 퇴화한 구성도 같은 규칙("페이지 안이면 보인다")을 따릅니다. 매체별 귀결: Screen 은 페이지 간 gap 이 0 이라(§3.4·§21 ③) page N 이 하단으로 흘린 텍스트를 뒤이어 그리는 page N+1 의 Background(본 절 1 — clip 블록보다 먼저)가 덮으므로 화면상 "페이지 경계에서 잘린 것" 과 같아 보이나 기제가 다르고, 마지막 page 에는 덮는 배경이 없습니다. PDF 는 page 마다 새 페이지 Canvas(§6.2 — 페이지 박스 = 같은 실효 치수)라 페이지 박스 밖으로 나가지 않고, Thumbnail 은 page 표면 전체를 contain-fit(§6.3)하므로 page bounds 까지의 텍스트가 표면 안에 듭니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/rendering/DefaultPageRenderer.kt:render`

### 3.4 viewport 합성 (renderViewport) [계약]

`renderViewport` 는 가시 영역 안 Page 만 그리는 Screen 매체 최적화 진입점입니다. 입력은 `List<PageViewport>` (§11.8) — 각 항목이 Page 와 그 page 의 **페이지 원점**(page-local `(0, 0)` 이 content px 공간에서 갖는 위치, `PointPx`)을 결합합니다. RenderingPipeline 은 page 별 `canvas.save()` / `canvas.translate(o.x, o.y)` / `canvas.restore()` 로 page 좌표계를 분리한 후 PageRenderer 로 위임합니다 (좌표 변환 책임의 분배 — 페이지 원점 산출은 ViewportCalculator(`ViewportManagerImpl`) 책임, page-by-page translate 본문은 Renderer 책임. Renderer 는 원점을 문서에서 스스로 산출하지 않고 전달받은 값만 적용합니다). clip 은 §3.3 이 규정하는 순차 2블록(텍스트·element 모두 page bounds) 이 매체 무관 공통으로 적용되며, `renderViewport` 는 viewport clip 을 분배하지 않습니다 (viewport clip 의 소유자는 Editor 합성층 — outer Box `clipToBounds()`, §6.1.1).

```
fun renderViewport(canvas: Canvas, document: Document, viewportPages: List<PageViewport>, mediaContext: RenderMediaContext)
    viewportPages.forEach { viewport ->
        val o = viewport.pageOriginContentPx
        canvas.save()
        canvas.translate(o.x, o.y)  // page-by-page translate (페이지 원점)
        pageRenderer.render(canvas, document, viewport.page, mediaContext)
        canvas.restore()
    }
```

`PageViewport.pageOriginContentPx` 는 content 좌표계 (px, dpi 기준, zoom 무관 — §8.5 의 content px 공간) 안 page 좌상단이며, 두 성분이 각자의 규칙으로 정해집니다.

- **세로 (Y)** — 앞선 page 들의 높이 누적입니다. content 안에서 page 들이 페이지 간 간격 없이 세로로 누적 배치됩니다.
- **가로 (X) — 문서 최대 폭 중심축 정렬** — `(W − w) / 2` 입니다. W 는 전 page 의 max 폭(content 좌표 공간의 폭, §11.9.1 `computeCumulativeContentWidthPx`), w 는 그 page 의 폭입니다. 최대 폭 page 의 원점 X 는 0 이고, 그보다 좁은 page 는 좌·우에 같은 폭의 빈 여백을 남기며 콘텐츠 열의 가운데에 놓입니다. 차를 먼저 구해 반으로 나누므로 폭이 모두 같은 문서는 전 page 의 원점 X 가 **정확히 `0`** 이며, 그 문서에서는 page-local X 와 content-global X 가 비트 단위로 같습니다.

원점은 문서(각 page 의 치수와 순서)와 dpi 만의 함수인 page 별 평행 이동이며 zoom·pan 과 무관합니다 — content px ↔ screen px 가역 변환(§8.6)·center-pivot·노드 extent 예산(§21 ⑧)은 원점을 모르며 영향을 받지 않습니다. content-global 좌표 = page-local 좌표 + 페이지 원점이며, 입력 역변환·hit-test·element 이동·재귀속(§11.9.2)이 같은 원점을 공유합니다. 원점의 산출점은 `ViewportManagerImpl` 안의 **단일 순회** 하나입니다 — 가시 page 의 `PageViewport` 가 운반하는 원점과 `InputCoordinateResolver.pageOriginContentPx` 가 노출하는 원점이 같은 순회·같은 가산 순서에서 나오므로 두 값은 구조적으로 같습니다 (캐시 없음). 원점의 소비자는 원점을 손으로 누적하지 않고 이 값을 받아 적용만 합니다.

이 배치는 **Screen 매체 한정**입니다 — PDF 는 page 마다 전용 표면(§6.2)이라 원점 병진이 없고, Thumbnail 은 첫 page 단독 표면(§6.3)이라 원점이 `(0, 0)` 입니다. 페이지별 폭 상이의 배치 규약 전체는 §21 이 규정합니다.

`renderViewport` 가 입력받는 좌표는 모두 content px 공간이며, content px ↔ screen px 의 zoom/pan 변환은 Renderer 외부의 Compose graphicsLayer 가 합성합니다 (§6.1 / §8.6). 즉 `renderViewport` 본문은 zoom/pan 을 모릅니다 (§8.5 의 2단계 분리 — page-local 그리기는 Renderer, viewport 합성은 graphicsLayer). 화면 매체의 `renderViewport` 소비자는 둘입니다 — 콘텐츠 캔버스(graphicsLayer 합성)와 색상 팔레트 스포이드 스냅샷(같은 정변환을 오프스크린 캔버스 변환으로 건다 — §12.4). 어느 쪽이든 zoom/pan 은 Renderer 밖에서 합성됩니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/rendering/RenderingPipelineImpl.kt:renderViewport` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/PageViewport.kt:PageViewport` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportManager.kt:pageOriginContentPx` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportManager.kt:pageLocalToContentGlobalEMU`

---

## 4. 합성 순서 (Composition Order) [목표 설계]

### 4.1 Background [목표 설계]

`BackgroundRenderer` 가 `pageSettings` 를 입력으로 Page 전체에 배경을 그립니다. 종류:

| 배경 종류 | 의미 |
|-----------|------|
| `Plain` | 단색 (default 흰색) |
| `Grid` | 격자 (모눈) |
| `Lined` | 가로줄 (편지지) |
| `Dotted` | 점 격자 |

배경은 항상 Page 의 (0, 0) ~ (pageSize.width, pageSize.height) 전체에 그립니다 (margins 무시 — 배경은 페이지 끝까지). 여기서 `pageSize` 는 실효 치수이며 §3.3 의 텍스트·element clip extent 와 같은 값입니다 — 가로 페이지에서도 두 값이 갈리지 않습니다. `dirtyRect` 가 있는 경우 배경 ∩ dirtyRect 만 그립니다.

배경 합성에는 용지 면 외에 **그림자와 테두리**가 포함됩니다. 그림자는 용지 면을 우·하로 일정 offset 만큼 밀어 채우므로 **page bounds 를 그 offset 만큼 넘어서 그려지고**, 테두리는 page 가장자리에 stroke 로 얹힙니다. offset·stroke 두께·색상 값은 코드가 단일 SSoT 이며 본 명세는 값을 중복 기재하지 않습니다. 이 "page 밖 확장" 이 §3.3 에서 Background 를 두 clip 블록보다 먼저 그리는 이유입니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/rendering/BackgroundRendererImpl.kt:BackgroundRendererImpl`

### 4.2 TextFlow [목표 설계]

#### 4.2.1 표시 슬라이스 소비 — PermanentPage 는 fit 경계까지 [계약]

PermanentPage 는 자기 `flow.paragraphs` 전체가 아니라, `LayoutEngine.computePageTextSlice` (§2.2) 가 산출하는 표시 슬라이스의 `entries` 가 가리키는 **fit 경계까지만** 표시합니다(배치 원점은 자기 contentArea, 잘라내는 범위는 §3.3 의 page bounds). 걸침 문단은 슬라이스의 `visibleLines` 가 fit 되는 앞부분 line 범위만 담아, 나머지 line 은 자식 EphemeralPage (§4.2.2) 의 몫으로 남습니다 — 부모·자식 어느 쪽도 상대의 line 범위를 그리지 않으므로 이중 렌더가 발생하지 않습니다.

이 무결성은 `entries` 가 **자기정합 line 격자**에서 산출됐다는 전제에 의존합니다 — 서로 다른 엔진이 만든 `flowRange` chain 을 검증 없이 그대로 소비하면 이중 렌더·결락이 생길 수 있습니다. LayoutEngine 은 매체 export·화면 로드 진입점의 재-layout 채택([LayoutEngine Spec §3.4.1](/Docs/Specs/layout-engine/docunote-layout-engine-spec) — ADR-0038)과 슬라이스 builder 의 경계 스냅으로 이 전제를 보장하며, Renderer 는 그 결과인 `entries` 를 그대로 소비할 뿐 자기 검증을 추가하지 않습니다. 스냅으로 절단된 문단이 이 격자에서 표시할 line 을 하나도 갖지 못하면 해당 entry 의 `visibleLines` 는 `IntRange.EMPTY` 이고 — `renderTextFlow` 는 그 entry 를 그대로 `textRenderer.renderParagraph` 에 넘기며, EMPTY 는 정당 입력으로 즉시 return 됩니다(§5.1) — Renderer 층에 EMPTY 전용 분기를 추가하지 않습니다.

`renderTextFlow` 는 PermanentPage / EphemeralPage 어느 쪽이 호출하든 **동일한 함수**입니다 — Renderer 층에는 page 종류를 가르는 별도 분기가 없습니다 (§3.3 이 owner 재해석을 마친 뒤 호출).

```
fun renderTextFlow(
    canvas, document,
    ownerParagraphs: List<Paragraph>,
    slice: PageTextSlice,
    pageSettings: PageSettings,
    mediaContext: RenderMediaContext
)
    val contentArea = layoutEngine.computeContentArea(pageSettings)

    for (entry in slice.entries)
        val paragraph = ownerParagraphs[entry.paraIndex]
        val lineLayout = layoutEngine.getLineLayout(
            document, paragraph.id, contentArea.width)
            ?: continue  // paragraph 미발견 skip — 호출자(layout 단계) 책임, 강제 산출 안 함

        val topYPageLocal = contentArea.top + entry.topYInContent  // TextBlock-local → page-local 가산 (규칙 정본: LayoutEngine Spec §1.4)

        // dirtyRect culling — entry 가 이미 절대 Y 를 실어 순수 skip (누적 부기 불요).
        // 상자는 contentArea 폭·부분 높이 기준이라 §3.3 의 텍스트 clip(page bounds)보다 좁다 —
        // 현행 호출부는 전건 dirtyRect = null 이며, 부분 재렌더를 도입하면 이 상자도 함께 넓혀야 한다
        val paraBoundsPageLocal = RectEMU(
            left = contentArea.left,
            top = topYPageLocal,
            right = contentArea.left + contentArea.width,
            bottom = topYPageLocal + entry.partialHeight)
        if mediaContext.dirtyRect != null
            && !paraBoundsPageLocal.intersects(mediaContext.dirtyRect)
            continue

        textRenderer.renderParagraph(
            canvas, paragraph, lineLayout, entry.visibleLines,
            PointEMU(x = contentArea.left, y = topYPageLocal), mediaContext)
```

`ownerParagraphs`(슬라이스 `ownerPermanentPageId` 가 가리키는 PermanentPage 의 `flow.paragraphs`)는 부모·자식 호출 모두 **같은 리스트**이며, `entry.paraIndex` 는 그 안의 절대 index 입니다. `entry.topYInContent` 는 이 문단의 `spaceBefore` 를 이미 가산한 TextBlock-local EMU 좌표이며, page-local EMU 로의 가산 규칙 정본은 [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec) §1.4 (LayoutEngine Spec §3.4.1 재적용 규약 — 페이지 진입 시 재소비), `entry.visibleLines` 는 `ParagraphLineLayout.lines` 안에서 이 페이지가 표시할 range 입니다. Renderer 는 `accumulatedY` 누적, `spaceBefore`/`spaceAfter` 가산, `totalHeight` advance 어느 것도 직접 수행하지 않습니다 — Y 배치·line 범위 산출은 전부 `computePageTextSlice` 가 이미 확정해 `entry` 에 실어 넘긴 값입니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/rendering/DefaultPageRenderer.kt:renderTextFlow`

#### 4.2.2 EphemeralPage 의 flowRange viewport [계약]

EphemeralPage 는 부모 PermanentPage 의 `flow.paragraphs[flowRange.startParaIndex, flowRange.endParaIndex)` 구간 중, 자기 슬라이스(`computePageTextSlice` 가 반환하는 `entries`)가 가리키는 line 범위만 표시합니다 — `flowRange` 의 char 경계는 문단 안에서 line 을 가로지를 수 있으므로(걸침 문단), 표시 대상의 단위는 문단이 아니라 **entry(line 범위)** 입니다. **`flowRange` 자체는 표시 경계의 정본이 아닙니다** — Renderer 가 실제로 그리는 것은 언제나 `entries` 이며, `flowRange` 를 이 격자의 line 경계로 스냅해 `entries` 를 산출하는 것은 LayoutEngine 의 책임입니다([LayoutEngine Spec §13.5](/Docs/Specs/layout-engine/docunote-layout-engine-spec) — ADR-0038). 스냅 결과 이 페이지가 표시할 line 이 하나도 없는 경우(교차 엔진 발산 또는 legacy 퇴화 `flowRange`) 슬라이스의 해당 entry 는 `visibleLines = IntRange.EMPTY` 이고, `renderTextFlow` 는 §4.2.1 과 동일하게 그 entry 도 그대로 `textRenderer.renderParagraph` 에 넘기며, EMPTY 는 §5.1 의 계약대로 `renderParagraph` 진입 즉시 return 됩니다 — Renderer 층에 EMPTY 전용 분기를 두지 않습니다. Renderer 는 `flowRange` 를 직접 참조하지 않으므로 이 판정 자체를 알지 못합니다. EphemeralPage 의 contentArea 좌표 원점은 자기 자신의 좌상단 (0, 0) 이며, 부모 PermanentPage 의 좌표와 무관합니다.

LayoutEngine 의 `getLineLayout` 은 paragraph 단위 cache (paragraphId × contentWidthEmu key, [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec)) 이므로, EphemeralPage 의 `pageSettings` 가 부모 PermanentPage 의 사본 (Domain Model 의 I-EP2) 인 한 동일 cache key 로 hit 합니다. 결과 layout 은 EphemeralPage 의 contentArea 안에 그대로 적용됩니다.

알고리즘은 §4.2.1 의 `renderTextFlow` 와 **완전히 동일한 함수**입니다. 차이는 오직 호출 시점에 주입되는 `slice`(§3.3 의 `computePageTextSlice(document, page.id)` 결과)뿐이며, `ownerParagraphs` 인자는 두 경우 모두 owner PermanentPage 의 `flow.paragraphs` — 같은 리스트를 그대로 받습니다. 좌표 변환 트릭은 사용하지 않습니다 — `entry.topYInContent`(LayoutEngine 이 산출)를 EphemeralPage 의 contentArea 상단에 그대로 더해 배치합니다.

**중요**: EphemeralPage 좌표 처리는 [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec) 의 정의에 따릅니다. TextBlock-local Y 오프셋의 reset 기준은 **paragraph 가 아니라 line** 입니다 — 슬라이스의 첫 entry 가 걸침 문단의 뒷부분(line 중간)을 가리키면, 0 으로 reset 되는 것은 그 문단의 첫 표시 line(`entry.visibleLines.first`)이지 문단 자체의 line 0 이 아닙니다. 이 line 입도 규정은 §5.1 의 `paragraphTopPageLocal`("첫 가시 line 의 좌상단") 재정의와 함께 적용됩니다 — 자식 페이지는 부모가 이미 그린 line 을 다시 그리지 않습니다. Renderer 는 이 정의를 그대로 사용하며, 자기 산출을 추가하지 않습니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/rendering/DefaultPageRenderer.kt:renderTextFlow`

#### 4.2.3 paragraph 의 line / segment 그리기 [목표 설계]

`textRenderer.renderParagraph` 의 의사코드는 §5.1 참조.

### 4.3 Overlays (합성 순서) [목표 설계]

Page 의 overlays 를 합성 순서(`inCompositionOrder` — 겹침 층 값 `zOrder` 오름차순, 같은 층 안은 `overlays` 리스트 순서)로 정렬한 후 순회하며 각 element type 에 맞는 sub-renderer 를 호출합니다. §3.3 이 규정하는 element 블록(page bounds clip — 텍스트 블록과 같은 extent) 안에서 호출되며, 여백(contentArea)은 overlay 의 배치에도 clip 에도 관여하지 않습니다 — 이미지 / 손글씨 / 도형은 텍스트와 마찬가지로 페이지 경계까지 온전히 표시됩니다. element 블록은 overlays 가 빈 리스트여도 무조건 열립니다(page 종류 무관 균일 계약). `skipElementIds` 에 담긴 element 는 dirtyRect 판정보다 먼저 skip 합니다 (Screen 매체의 이중 렌더 방지 — §11.1).

```
fun renderOverlays(canvas, overlays, mediaContext, skipElementIds = emptySet())
    val sortedOverlays = overlays.inCompositionOrder()   // 합성 순서의 유일 권위 — hit-test 는 이 역순
    for (element in sortedOverlays)
        if element.id in skipElementIds
            continue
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

**합성 순서 정책 (겹침 층)**:

- `zOrder` 는 **겹침 층 값**입니다 — 도형·이미지 층 0, 손글씨 층 1 이며, element 종류 → 층 값 배정의 권위는 `StackingTier` 하나입니다(정의 정본: [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) §3.9 · §11). 작은 값 = 아래, 큰 값 = 위(오름차순 정렬 후 앞쪽이 먼저 그려져 아래에 위치)이므로 손글씨는 항상 도형·이미지 위에 그려지고, 텍스트는 element 블록보다 먼저 그려지므로(§3.3) 전체 겹침은 텍스트 < 도형·이미지 < 손글씨입니다
- 같은 층 안의 앞뒤는 `overlays` 리스트 순서입니다 (Kotlin `sortedBy` 가 stable sort). 사용자의 순서 조정은 이 리스트 순서만 바꾸며 층 값을 바꾸지 않습니다 ([Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §28)
- 합성 순서의 유일 권위는 domain 합성 함수 `inCompositionOrder` 입니다 — overlay hit-test([LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec) §11.2)는 그 역순을, 되돌림 대상 산출(§23.2)은 그 순서를 쓰므로 렌더와 hit 가 같은 층 동률에서 갈리지 않습니다. Renderer 는 정렬 규칙을 자기 쪽에 두지 않습니다
- Renderer 는 입력 `zOrder` 를 그대로 정렬 키로 씁니다 — 층 규칙을 어긴 값을 가진 구 문서의 전이는 `.dnote` 로드 시 관용 정규화가 맡습니다 ([.dnote 형식 Spec](/Docs/Specs/dnote/dnote-format-spec) §8.2)
- 조작 중(이동 · 리사이즈 · 회전 · crop 세션)인 element 와 그리기 중인 도형 미리보기는 이 합성 밖에서 그려집니다 — committed 본체는 `skipElementIds`(§11.1)로 빠지고, 편집 화면 합성층의 레이어(§6.1.1 · §18.1)가 합성 캔버스 전체 위에 그리므로 그동안만 손글씨 위로 보입니다. 확정되면 합성 순서의 자리로 돌아가며, PDF · 썸네일은 이 레이어를 거치지 않습니다
- EphemeralPage 의 overlays 는 항상 emptyList (Domain Model 의 I-EP1) 이므로 EphemeralPage 의 overlay 합성 결과는 항상 empty

overlay element 의 `bounds` 는 page-local EMU 좌표입니다. element 좌표 자체(이동 offset / 리사이즈 / 회전 / Shape geometry 정점)는 Presentation·Application Layer 가 산출하여 완성된 element 로 Editor 에 전달하며, Editor (Domain Layer) 는 element 좌표를 해석하지 않습니다 ([Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §5.5). Renderer 는 그 완성 element 의 page-local EMU 좌표를 §8.5 체인을 따라 매체 px / screen px 로 변환·합성합니다 (§8.6 과의 직교 분담은 §8.6 말미 참조).

---

## 5. Sub-Renderer [목표 설계]

### 5.1 TextRenderer [계약]

Paragraph + Run 의 시각화. LayoutEngine 의 `ParagraphLineLayout` cache 를 입력으로 받아, `visibleLines` 구간의 line 만 segment 단위로 그립니다 — 페이지 경계에 걸친 paragraph 는 부모 page 가 fit 되는 앞부분 line 범위만, 자식 page 가 나머지 뒷부분 line 범위만 각자 호출되므로 (§4.2) 문단 전체를 그리지 않습니다.

**알고리즘 (의사코드)**:

```
fun renderParagraph(
    canvas: Canvas,
    paragraph: Paragraph,
    lineLayout: ParagraphLineLayout,
    visibleLines: IntRange,
    paragraphTopPageLocal: PointEMU,
    mediaContext: RenderMediaContext
)
    if lineLayout.lines.isEmpty() || visibleLines.isEmpty()
        return  // 그릴 line 없음 (defensive)

    val align = paragraph.format.alignment
    // 정렬 기준 폭은 visibleLines 부분 집합이 아니라 전체 lines 기준을 유지한다 — 아래 참조.
    val contentWidthEmu = lineLayout.lines.maxOf { it.width }

    var lineTopInPara = 0L  // visibleLines.first line 기준 0 (paragraph 의 line 0 기준이 아님)
    for (lineIndex in visibleLines.first..visibleLines.last)
        val line = lineLayout.lines[lineIndex]
        // 정렬 — line 시작 X 를 인라인 산출 (별도 helper 없음)
        val lineXOffsetEmu = when (align)
            LEFT    -> 0L
            CENTER  -> (contentWidthEmu - line.width) / 2
            RIGHT   -> contentWidthEmu - line.width
            JUSTIFY -> 0L                              // LEFT fallback (§5.1 말미)
        val baselineYEmu = paragraphTopPageLocal.y + lineTopInPara + line.baselineOffset

        var segXOffsetEmu = lineXOffsetEmu
        for (segment in line.segments)
            val segPxX = emuToMedia(paragraphTopPageLocal.x + segXOffsetEmu, mediaContext)
            val segPxY = emuToMedia(baselineYEmu, mediaContext)
            // underline / strikethrough / fake italic / color / typeface 는 전부 §9.1 이 담당
            val paint = paintPool.acquirePaint(segment.run.format)  // §9.1
            canvas.drawText(segment.text, segPxX, segPxY, paint)    // segment.text = run.text[startOffset, endOffset)

            segXOffsetEmu += segment.widthEMU

        lineTopInPara += line.lineHeight
```

`visibleLines` 는 명시 인자입니다(default 없음) — 전체 line 을 그리려면 `0..lineLayout.lines.lastIndex` 를 호출자가 명시합니다. `paragraphTopPageLocal` 은 **`visibleLines.first` line 의 좌상단** page-local EMU 좌표입니다(paragraph 의 line 0 좌상단이 아닙니다) — 자식 걸침 문단의 첫 가시 line 이 정확히 이 좌표에 그려집니다. `contentWidthEmu`(정렬 기준 폭)는 `visibleLines` 부분 집합이 아니라 **`lineLayout.lines` 전체** 기준을 유지합니다 — 가시 subset 기준으로 좁히면 같은 문단의 line 이 부모/자식 페이지에서 서로 다른 X 로 정렬되는 결함이 생기기 때문입니다.

**첫 줄 들여쓰기**: `renderParagraph` 는 `ParagraphFormat.firstLineIndent` 를 참조하지 않습니다 — 첫 줄 들여쓰기는 layout 단계(`ILineBreaker`)가 line 분할 시점에 이미 반영해 `LineInfo.width` 에 실어 보냅니다. 렌더러가 다시 적용하면 이중 들여쓰기가 됩니다.

**서식 적용의 단일 소재**: underline / strikethrough / fake italic / color / typeface 는 전부 §9.1 의 `PaintPool.acquirePaint(format)` 이 단일 책임으로 처리합니다 — 렌더러는 밑줄·취소선을 직접 그리지 않습니다(SRP). `emuToMedia(emu, mediaContext)` 는 §8 의 변환 함수입니다.

**Italic 처리**(§9.1 위임): `TextFormat.italic = true` 이고 폰트가 native italic 미보유 시 `paint.textSkewX = -0.25f` (fake italic). 본 정책은 Domain Model 의 폰트 SSoT 정의에 따릅니다.

**Color 처리**(§9.1 위임): `TextFormat.color` 를 `paint.color` 에 적용. 색공간은 sRGB.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/rendering/TextRendererImpl.kt:renderParagraph`

### 5.2 StrokeRenderer (DeterministicBrush) [목표 설계]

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

### 5.3 ShapeRenderer [계약]

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/shape/rendering/ShapeRendererImpl.kt:ShapeRendererImpl`

`ShapeElement` 의 시각화. Paint 는 풀을 경유하지 않고 **자체 보유 `linePaint`/`fillPaint` 필드를 매 호출 재설정**합니다 — `PaintPool` 이 텍스트 렌더링 전용이기 때문입니다 (§9.1). Path 는 id + geometry 서명 합성 key 로 LRU 캐시(`PATH_CACHE_SIZE` = 100)됩니다.

```
fun renderShapeElement(canvas: Canvas, element: ShapeElement, strokeWidthMarginPt: Float = 0f)
    require(strokeWidthMarginPt >= 0f)
    val path = getOrCreatePath(element)  // id+geometry 서명 key LRU 캐시
    withElementTransform(canvas, element.transform, element.bounds, dpi) {
        if (element.shapeType.isClosed && element.style.fillStyle.type == FillType.SOLID)
            configureFillPaint(element.style.fillStyle); canvas.drawPath(path, fillPaint)
        configureLinePaint(element.style.lineStyle, strokeWidthMarginPt); canvas.drawPath(path, linePaint)
        if (element.shapeType == ShapeType.ARROW)
            renderArrowHead(canvas, element, strokeWidthMarginPt)  // 머리 길이 = pointToPixel(원본 lineStyle.width × 4)
    }

fun configureLinePaint(lineStyle: LineStyle, strokeWidthMarginPt: Float)
    LinePaintConfigurator.configure(linePaint, lineStyle, dpi)          // 두께 · cap/join · dash 간격 — 원본 선 폭 기준
    linePaint.strokeWidth += pointToPixel(strokeWidthMarginPt, dpi)     // 여유는 두께에만
```

**선 폭 여유**: `render` 의 넷째 입력 `strokeWidthMarginPt`(pt, 기본값 0)는 선(외곽선과 화살촉)의 **두께에만** 더해지는 총 폭 가산입니다(편측은 그 절반). 경로 · 화살촉 길이(원본 `lineStyle.width × 4`) · 날개각 · dash 간격 · cap/join · 채움은 요소 스타일 원본으로 산출하므로, 선 폭에 종속된 기하의 지식은 이 renderer 한 곳에만 있습니다 — 두께만 넓히려는 호출자는 스타일의 선 폭을 바꾸지 않고 이 입력을 씁니다(선 폭을 바꾼 스타일은 화살촉 길이까지 바꿉니다). 음수는 거부합니다. 문서 렌더(§3 의 페이지 합성)와 선택 도형 레이어는 여유를 넘기지 않으므로 화면 · PDF · 썸네일의 도형 출력은 여유 0 이며, 여유를 넘기는 호출자는 되돌림 강조의 도형 항뿐입니다(§23.4).

도형 종류 6종 (`ShapeType.LINE` / `RECTANGLE` / `ELLIPSE` / `ARROW` / `POLYGON` / `TEXT_BOX`) 의 정의는 [shape Spec](/Docs/Specs/shape/docunote-shape-spec) 영역. 실시간 프리뷰(드로잉 중 임시 도형)는 `renderLiveShape` 가 별도 담당 — 캐시를 쓰지 않고 채우기 alpha 를 50% 감소해 그립니다.

선택 편집 chrome (핸들 · 선택 테두리) 을 그리는 `renderHandles` 는 크기 규격을 상수로 갖지 않고 **호출자가 배율 역보정해 넘긴 chrome 인자**로 받습니다 — 화면 축 길이라 §8.6 의 표시 배율을 나눈 뒤 넘어오며, 그 결과 단위는 두 갈래입니다: 그려지는 길이 3 종 (핸들 반지름 · 핸들 테두리 두께 · 선택 테두리 두께) 은 content px 이고, 회전 핸들 오프셋은 그 content px 에 §8.4 스칼라 변환을 적용한 page-local EMU 입니다 (§8.4 말미의 화면 축 길이 환산 문단과 같은 경로). 편집 화면 레이어만 이 메서드를 호출합니다 (PDF · 썸네일 경로는 호출하지 않아 chrome 이 매체 출력물에 나타나지 않습니다). 규격 정본은 [editor Spec](/Docs/Specs/editor/docunote-editor-spec) §27 입니다.

### 5.4 ImageRenderer [목표 설계]

`ImageElement` 의 시각화. `referenceKey` 로 `.dnote` `media/` 의 이미지 데이터를 조회한 후 디코딩된 Bitmap 을 그리고, `style.border` 가 설정된 경우 테두리를 함께 그립니다.

```
fun render(canvas: Canvas, element: ImageElement, mediaContext: RenderMediaContext)
    dstRect.set(   // 풀링 RectF 재사용 — §8.4 스칼라 변환 4회 (CoordinateSystem.emuToPixel, dpi = mediaContext.dpi)
        emuToPixel(element.bounds.left, dpi), emuToPixel(element.bounds.top, dpi),
        emuToPixel(element.bounds.right, dpi), emuToPixel(element.bounds.bottom, dpi))
    val bitmap = imageBitmapCache.get(element.referenceKey, byteSource)  // ImageBitmapCache, §9.3 — 실패 시 null
    withElementTransform(canvas, element.transform, element.bounds, dpi) {
        if (bitmap != null) {
            canvas.drawBitmap(bitmap, null, dstRect, bitmapPaint)
            // 테두리 — drawBitmap 직후, withElementTransform 블록 내부
            element.style.border?.let { border ->
                LinePaintConfigurator.configure(borderPaint, border, dpi)   // §5.6
                canvas.drawRect(dstRect, borderPaint)
            }
        } else {
            renderPlaceholder(canvas, dstRect)   // 디코딩 실패 진단 시각 — 스타일 미적용
        }
    }
```

**테두리 시각화 규약**:

- **적용 지점**: `withElementTransform` 블록 내부, `drawBitmap` 직후 — 회전된 이미지의 테두리가 자동 회전 정합됩니다. 적용은 bitmap non-null 분기 한정입니다.
- **LineStyle → Paint 변환**: `LinePaintConfigurator` (§5.6) 가 SSoT 입니다. 테두리 두께는 Points 단위이며 `CoordinateSystem.pointToPixel` (생성자 주입 `dpi`) 로 매체 px 변환됩니다 — px 리터럴 진입 지점 없음.
- **풀링 `borderPaint` per-call 재설정**: `borderPaint` 는 `STROKE` + antiAlias 고정 초기화 풀링 인스턴스이며, 가변 속성 (color / strokeWidth / cap / join / pathEffect) 은 `LinePaintConfigurator.configure` 가 매 호출 전부 재설정합니다 — element 간 속성 누수 없음.
- **stroke 정렬**: `STROKE` `drawRect` 는 stroke 중심 정렬입니다 (Shape 외곽선 / 핸들 렌더와 동일 거동).
- **placeholder 미적용**: 테두리 drawRect 가 bitmap non-null 분기 내부에만 존재하므로 placeholder (회색 박스 + X 오류 진단 시각) 에는 스타일이 결합하지 않습니다.
- **매체 동등성**: Editor / PDF / Thumbnail / ephemeral 매체가 동일 본문을 공유하며 래스터 DPI 만 매체별 주입됩니다 (§8.2 래스터 DPI SSoT) — 테두리도 본문 단일성으로 매체 시각 동등이 보장됩니다.

`imageBitmapCache.get(referenceKey, byteSource)` (`ImageBitmapCache.get` — `app/src/main/java/com/starpiece/docunote/presentation/image/cache/ImageBitmapCache.kt:ImageBitmapCache`) 는 §9.3 의 정책을 따릅니다. `referenceKey` 의 의미와 `.dnote` `media/` 디렉터리 구조는 [.dnote 형식 Spec](/Docs/Specs/dnote/dnote-format-spec) 영역.

`ImageStyle.crop` 은 `src` Rect 부분영역 클립으로 렌더에 적용됩니다 — 계약 정본은 [Image Spec](/Docs/Specs/image/docunote-image-spec) §2.4·§5.1.

선택 편집 chrome 을 그리는 `renderHandles` 와 crop 편집 프리뷰를 그리는 `renderCropPreview` 는 크기 규격을 상수로 갖지 않고 **호출자가 배율 역보정해 넘긴 chrome 인자**로 받습니다 (ShapeRenderer §5.3 과 동형) — 화면 축 길이라 §8.6 의 표시 배율을 나눈 뒤 넘어오고, 그려지는 길이(핸들 반지름 · 선 두께 · crop 마커 길이·두께)는 content px, 회전 핸들 오프셋만 §8.4 스칼라 변환을 거친 page-local EMU 입니다. 편집 화면 레이어만 두 메서드를 호출합니다. 규격 정본은 [editor Spec](/Docs/Specs/editor/docunote-editor-spec) §27 입니다.

### 5.5 BackgroundRenderer [목표 설계]

§4.1 참조. PageSettings 의 배경 종류에 따른 분기 그리기.

```
fun render(canvas: Canvas, pageSettings: PageSettings, mediaContext: RenderMediaContext)
    val pageBoundsPageLocal = RectEMU(
        left = 0, top = 0,
        right = pageSettings.pageSize.widthEmu,
        bottom = pageSettings.pageSize.heightEmu)
    val mediaBounds = RectF(   // §8.4 스칼라 변환 4회 — 자기 산식 없음
        emuToPixel(pageBoundsPageLocal.left, mediaContext.dpi), emuToPixel(pageBoundsPageLocal.top, mediaContext.dpi),
        emuToPixel(pageBoundsPageLocal.right, mediaContext.dpi), emuToPixel(pageBoundsPageLocal.bottom, mediaContext.dpi))

    when (pageSettings.background) is
        Plain  -> canvas.drawRect(mediaBounds, paintPool.getFillPaint(background.color, mediaContext))
        Grid   -> drawGrid(canvas, mediaBounds, background.spacing, mediaContext)
        Lined  -> drawHorizontalLines(canvas, mediaBounds, background.spacing, mediaContext)
        Dotted -> drawDots(canvas, mediaBounds, background.spacing, mediaContext)
```

### 5.6 공유 Paint 구성 유틸 (LinePaintConfigurator) [목표 설계]

`LineStyle` → `Paint` 변환 SSoT (`app/src/main/java/com/starpiece/docunote/presentation/rendering/util/` — `CanvasTransformHelper` / `HandleRenderer` 와 동일 공유 유틸 패키지). Shape 외곽선과 Image 테두리가 동일 `LineStyle` 입력에 대해 동일 Paint 구성을 얻습니다.

```kotlin
object LinePaintConfigurator {
    fun configure(paint: Paint, lineStyle: LineStyle, dpi: Float)
    fun dashIntervals(dashPattern: LineDash, strokeWidthPx: Float): FloatArray?
}
```

**`configure` 변환 규약**:

| Paint 속성 | 변환 |
|------|------|
| `color` | `lineStyle.color` (ARGB Int) 그대로 |
| `strokeWidth` | Points → Pixel (`CoordinateSystem.pointToPixel(lineStyle.width, dpi)`) — 단일 변환 지점 |
| `strokeCap` / `strokeJoin` | `LineCap` / `LineJoin` enum 매핑 (Android 의존 변환을 Domain enum 에서 분리하여 본 유틸이 처리) |
| `strokeMiter` | `LineInkExtent.MITER_LIMIT`(4 — Android 기본값과 같다) 명시 설정 — 배치 판정의 선 잉크 돌출량 산식([Shape Spec](/Docs/Specs/shape/docunote-shape-spec) §2.8)과 같은 miter 한도를 쓰게 하는 SSoT 결선. 값이 기본과 같아 화면 · PDF · 썸네일 결과는 바뀌지 않는다 |
| `pathEffect` | `dashIntervals` 산식 (strokeWidth 배수 — DASH `[4sw, 2sw]` / DOT `[sw, 2sw]` / DASH_DOT `[4sw, 2sw, sw, 2sw]`) 으로 `DashPathEffect` 생성. SOLID 는 `null` 해제 |

`paint.style` / `paint.isAntiAlias` 는 설정하지 않습니다 — 호출측 소유 (Shape `linePaint` / Image `borderPaint` 모두 `STROKE` + antiAlias 고정 초기화). 이 계약 덕분에 풀링 Paint 를 per-call 재구성해도 style 재설정이 불필요합니다.

**소비자**:

- **ShapeRenderer**: `ShapeRendererImpl` 의 선 Paint 구성이 본 유틸로 위임됩니다 (thin wrapper — 호출처 거동 동일). 화살표 head 의 `pathEffect = null` 후처리는 ShapeRenderer 측 후속 처리입니다.
- **ImageRenderer**: `style.border` 테두리 Paint 구성 (§5.4).

---

## 6. 매체별 처리 [목표 설계]

### 6.1 Screen Rendering [목표 설계]

| 항목 | 정책 |
|------|------|
| target | `RenderTarget.Screen` |
| dpi | 디바이스 density (xhdpi / xxhdpi / xxxhdpi 등) |
| clip | §3.3 의 순차 2블록(텍스트·element 모두 page bounds) — 전 매체 공통, Renderer 가 분배하는 Screen 전용 clip 없음 (viewport clip 은 별개 — 소유자는 Editor 합성층, §6.1.1) |
| dirtyRect | 변경 영역 — Compose recomposition / Editor mutation 결과 |
| 목표 frame time | < 8.3ms (120Hz) |

**Viewport 기반 렌더링**: ViewportCalculator 가 가시 영역과 교차하는 페이지를 `List<PageViewport>` (page + content px 공간의 페이지 원점, §3.4) 로 산출한 후, RenderingPipeline 의 `renderViewport` 진입점에 전달합니다. clip 은 §3.3 의 순차 2블록이 전 매체 공통 적용됩니다.

#### 6.1.1 Compose 레이어 합성 모델 [목표 설계]

화면 측 Compose 레이어는 **outer Box (viewport) → inner Box (graphicsLayer) → {content Canvas + content-anchored sub-Box}** 구조로 합성됩니다. content px ↔ screen px 의 zoom/pan 변환은 inner Box 의 `Modifier.graphicsLayer` 가 GPU layer 수준에서 단독 전담하며, content Canvas / sub-Box 본문은 zoom/pan 을 모르는 content px 공간에서 그립니다 (§8.5 의 2단계 분리). 가역 Viewport 변환의 형식 계약은 §8.6 입니다.

| 레이어 | 책임 | 좌표계 |
|--------|------|--------|
| **outer Box (viewport)** | viewport pixel size 측정 (`onSizeChanged`), viewport clip (`clipToBounds()` — 콘텐츠는 viewport rect 를 넘지 않는다). content px ↔ screen px 변환을 모르는 screen space | screen px (viewport 좌표) |
| **inner Box (graphicsLayer)** | `Modifier.requiredSize(padded — 노드 extent 예산 절사값, §21 ⑧)` + `Modifier.graphicsLayer(scale, translation, TransformOrigin(originFractionX, originFractionY))` — content px → screen px zoom/pan 변환 GPU 합성. `transformOrigin` 은 viewport 중앙 screen point `(Px, Py) = (viewport.w/2, viewport.h/2)` 를 padded layer 크기로 정규화한 fraction (center-pivot, §8.6) | content px → screen px |
| **content Canvas** | Document content 출력 (`renderViewport`). `nativeCanvas.translate(visibleW, visibleH)` 후 content origin 정합. `drawInvalidationIsolation()` 로 draw 무효화 격리 layer 보유 (transform-neutral compositing 전용 — 기하 identity, 정변환 인자 0) | content px (zoom 무관) |
| **content-anchored sub-Box** | Cursor / Selection / Selection handle / Composing underline / InkPreview / Shape handle / Image handle / Image placement dim · ghost / Reveal highlight Layer. `offset(visibleW, visibleH).size(노드 extent 예산 절사값)` 로 content origin 정합 — 원값(cumW·cumH)은 좌표·pan·입력·컬링이 소비합니다 (§21 ⑧). handle Layer 가 그리는 선택 chrome 의 시각 크기는 이 content px 공간에 놓이되 **배율 역보정된 화면 상수**입니다 — 배율을 draw 시점에 읽어 dp 규격을 나눠 넣으므로 상위 `graphicsLayer` 가 zoom 을 다시 곱해도 화면 크기가 일정합니다 ([editor Spec](/Docs/Specs/editor/docunote-editor-spec) §27). Cursor Layer 의 blink draw 무효화는 inner Box 공유 layer 로 버블하되, 점멸이 이산 토글이라 반주기당 1회(초당 2회)로 한정됩니다 — content Canvas 는 자체 격리 layer 로 이 버블에서 재기록되지 않습니다 | content px (zoom 무관) |
| **input Layer (EditorInputLayer)** | pointer 좌표 → page-local EMU 역변환 (graphicsLayer **외부**, outer Box 직접 자식). 역변환은 §11.9 InputCoordinateResolver 가 담당 | screen px → page-local EMU |

```kotlin
val mediaContext = RenderMediaContext(target = RenderTarget.Screen, dpi = dpi)
val viewportPages: List<PageViewport> = viewportCalculator.getPageViewports(
    document = document,
    scrollOffsetY = transformState.offsetY,
    transformState = transformState,
    viewportSize = viewportSize
)

// outer Box (viewport) — screen space, viewport clip + viewport size 측정
Box(
    modifier = modifier
        .clipToBounds()  // viewport clip 면 — 콘텐츠는 viewport rect 를 넘지 않는다
        .onSizeChanged { viewportSize = it }
) {
    // graphicsLayer 인자는 TransformState 가 도출 (§8.6 INV-B) — EditorCanvas 가 산식 재구현하지 않음.
    // visibleW/H = viewport / scale 보조량은 visibleSize 단일 산출점을 경유한다 (§8.6 INV-C).
    val (visibleW, visibleH) = transformState.visibleSize(viewportSize.width.toFloat(), viewportSize.height.toFloat())
    val gfx = transformState.graphicsLayerSpec(
        viewportWidthPx = viewportSize.width.toFloat(),
        viewportHeightPx = viewportSize.height.toFloat(),
        cumulativeContentWidthPx = cumulativeContentWidthPx,
        cumulativeContentHeightPx = cumulativeContentHeightPx,
        maxNodeExtentPx = ContentCanvasNodeExtentBudget.MAX_NODE_EXTENT_PX  // 노드 extent 예산 (§21 ⑧)
    )  // {scale, translationX/Y, paddedWidth/Height, originScreenX/Y, originFractionX/Y}

    // inner Box (graphicsLayer) — content px → screen px 변환 GPU 합성
    Box(
        modifier = Modifier
            .wrapContentSize(align = Alignment.TopStart, unbounded = true)  // 부모 outer Box 의 좁은
            //   constraints 가 padded 를 하향 coerce 하지 않도록 override
            .requiredSize(gfx.paddedWidth.toDp(), gfx.paddedHeight.toDp())
            .graphicsLayer(
                scaleX = gfx.scale,
                scaleY = gfx.scale,
                translationX = gfx.translationX,
                translationY = gfx.translationY,
                transformOrigin = TransformOrigin(gfx.originFractionX, gfx.originFractionY)  // §8.6 INV-D — center-pivot (Px,Py)/padded
            )
    ) {
        // content Canvas — content px 공간 (zoom 무관). nativeCanvas.translate(visibleW, visibleH) 후 content origin 정합.
        //   drawInvalidationIsolation() 이 draw 무효화 격리 layer 를 부여 (transform-neutral, 정변환 인자 0)
        Canvas(modifier = Modifier.fillMaxSize().drawInvalidationIsolation()) {
            drawIntoCanvas { canvas ->
                val nativeCanvas = canvas.nativeCanvas
                val saveCount = nativeCanvas.save()
                nativeCanvas.translate(visibleW, visibleH)
                renderingPipeline.renderViewport(
                    canvas = nativeCanvas,
                    document = document,
                    viewportPages = viewportPages,
                    mediaContext = mediaContext
                )
                nativeCanvas.restoreToCount(saveCount)
            }
        }
        // content-anchored sub-Box (Cursor / Selection / Composing underline / InkPreview / handle Layer) — content origin 정합
        Box(modifier = Modifier.offset(visibleW.toDp(), visibleH.toDp())
                               // 노드 바인딩 전용 파생값 = ContentCanvasNodeExtentBudget
                               //   .clampNodeExtentPx(cumulative…) — 원값은 좌표·pan·입력이 소비 (§21 ⑧)
                               .size(nodeContentWidthPx.toDp(), nodeContentHeightPx.toDp())) {
            // 자식 Layer (Cursor 등) 의 draw 무효화는 최근접 조상 layer (inner Box graphicsLayer)
            //   까지 버블한다 — blink 은 이산 토글이라 반주기당 1회(초당 2회)로 한정된다.
            //   content Canvas 는 자체 drawInvalidationIsolation() 격리 layer 를 보유해
            //   이 버블로는 재기록되지 않는다
        }
    }
}
```

위 의사코드의 `graphicsLayerSpec(...)` 는 §8.6 INV-B 가 요구하는 "graphicsLayer 인자를 `TransformState` 가 도출" 계약을 표현합니다 — `scale` / `translationX` / `translationY` / `paddedWidth` / `paddedHeight` / `originScreenX(Y)` / `originFractionX(Y)` 가 모두 `TransformState` 한 곳에서 산출됩니다. EditorCanvas 는 산식을 재구현하지 않습니다. graphicsLayer 인자 산출은 `TransformState` 의 메서드 (`graphicsLayerSpec`) 가 전담하여 (기존 클래스 확장, INV-F 준수) 분산 산출을 단일 산출점으로 수렴시키며, 그 산출 함수는 Float 스칼라만 반환합니다 (Android `TransformOrigin` / `Offset` 미반환 — Domain 순수성, §8.6.2 INV-B). Compose `TransformOrigin` wrapping (`originFractionX/Y` → `TransformOrigin`) 과 `IntSize` → Float unwrap 은 presentation 호출부 (EditorCanvas) 에 잔류합니다. center-pivot 산출 식의 형식 정의는 §8.6 입니다.

무효화 격리용 transform-neutral (기하 identity) compositing layer (`drawInvalidationIsolation()`) 는 INV-B (정변환 산출 권위)·INV-F (converter 금지선)·ADR-0011 (가역 Viewport 변환 계약) 의 규제 대상이 아닙니다 — 이 layer 는 어떤 정변환 인자도 인코딩하지 않으며 좌표 변환을 수행하지 않습니다. 정변환 권위는 inner Box 의 `graphicsLayer` 단일점에 그대로 남습니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/util/DrawInvalidationIsolation.kt:drawInvalidationIsolation` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas`

##### 6.1.1.1 center-pivot 합성 모델 [목표 설계]

graphicsLayer transformOrigin 은 viewport 중앙 screen point `(Px, Py) = (viewport.w/2, viewport.h/2)` 를 padded layer 크기로 정규화한 fraction 입니다. 이 center-pivot 은 점변환 `contentToScreen` (§8.6.1) 의 forward 모델 `screen = (content - offset)*scale + Px*(1-scale)` 의 scale-불변 중앙 고정을 layer transform 으로 인코딩하며, GPU graphicsLayer 합성 결과가 점변환 산식과 동일 forward 변환임을 보장합니다 (§8.6.2 INV-B).

`graphicsLayerSpec` 가 산출하는 스칼라 산식:

```
visibleW / visibleH = viewport.w / scale, viewport.h / scale   // visibleSize 단일 산출 (INV-C)
paddedWidth         = min(cumulativeContentWidthPx  + 2 * visibleW, maxNodeExtentPx)   // 노드 extent 예산 절사 (§21 ⑧)
paddedHeight        = min(cumulativeContentHeightPx + 2 * visibleH, maxNodeExtentPx)
scale               = scale
translationX        = (-offsetX - visibleW) * scale
translationY        = (-offsetY - visibleH) * scale
originScreenX       = viewport.w / 2 = Px      // center-pivot screen-px
originScreenY       = viewport.h / 2 = Py
originFractionX     = originScreenX / paddedWidth    // transformOrigin fraction (Px/절사된 padded)
originFractionY     = originScreenY / paddedHeight
```

`paddedWidth/Height` 는 §21 ⑧ 의 노드 extent 예산으로 절사된 값이며, `originFractionX/Y` 의 분모도 같은 절사값입니다 — 절사가 padded 와 fraction 양쪽에 같은 값으로 걸리므로 `fraction × 노드 치수 = (Px, Py)` 가 보존되고 §8.6 의 정변환 모델은 불변입니다. `translationX/Y` 는 padded 무의존이라 예산의 영향을 받지 않습니다.

`GraphicsLayerSpec` 필드 계약명 (`scale` / `translationX/Y` / `paddedWidth/Height` / `originScreenX/Y` / `originFractionX/Y`) 은 산출 함수가 반환하는 Domain data class 의 필드명과 1:1 대응합니다 (center-pivot origin/fraction 쌍 — `originScreenX/Y` 는 screen-px pivot, `originFractionX/Y` 는 padded 정규화 fraction). content Canvas / sub-Box 의 content origin 정합은 `visibleSize` 보조량 `(visibleW, visibleH)` 를 직접 참조하며 (content px 공간, layer scale 미적용), graphicsLayer `translationX/Y` 의 `-visibleW/H * scale` (screen px 공간) 과 content origin 에서 상쇄됩니다 (§8.6.2 INV-C 의 2단계 분리).

**content 좌표 공간 extent 의 단일 진실 공급원**: Document.pages 의 cumulative content 높이/너비 (px, dpi 기준, zoom 무관) 의 **원값**이 content 좌표 공간의 extent 이며, `ViewportCalculator.computeCumulativeContentHeightPx(document, dpi)` / `computeCumulativeContentWidthPx(document, dpi)` 가 그 SSoT 입니다 (§11.9). 노드 치수는 그 원값을 §21 ⑧ 의 예산으로 절사한 파생값이며, 두 값의 소비처는 갈립니다 — 원값은 좌표 변환·pan 경계·hit-test·컬링이, 절사값은 노드 크기 바인딩만 소비합니다. page 별 원점(`PageViewport.pageOriginContentPx` — 세로는 page 높이 누적, 가로는 이 너비 원값을 중심축 W 로 삼는 정렬, §3.4)도 같은 cumulative 산출 위에 작동하므로 extent 와 원점이 일관됩니다.

**Dirty rect 추적**: Editor 가 변경된 영역을 dirty rect 로 propagate 하면 sub-renderer 가 자기 bounds ∩ dirtyRect 만 그립니다. 변경 외 영역은 이전 frame buffer 가 유지 (Compose Canvas / GraphicsLayer 활용).

### 6.2 PDF Export [목표 설계]

| 항목 | 정책 |
|------|------|
| target | `RenderTarget.Pdf` |
| dpi | PDF 표준 (1pt = 1/72 inch, 12,700 EMU = 1 PDF point). EMU → point 변환은 `point = emu / 12700`. 정의 위치 §8.2 |
| clip | §3.3 의 순차 2블록 — 전 매체 공통. 텍스트·element clip extent(page bounds)가 PDF 페이지 boundary(PageSettings.pageSize)와 자연 일치 — 둘 다 실효 치수 원값이며 배경(§4.1)도 같은 값을 쓴다 (가로 A4 는 841 × 595 pt 박스). Renderer 가 분배하는 PDF 전용 clip 없음 (합성층 viewport clip 도 경유하지 않는다 — PdfDocument 페이지 Canvas 직결) |
| dirtyRect | null (전체 페이지 그리기) |
| API | `android.graphics.pdf.PdfDocument` |

PDF 매체는 zoom/pan 이 없으므로 content px = 매체 point 로, `TransformState` 변환을 적용하지 않습니다 (§8.5 의 content px 공간이 곧 PDF point 공간).

**PDF 문서 생성 시퀀스**: PDF 문서를 만들고, 페이지마다 박스를 산출해 페이지를 열고(`startPage`) 닫으며(`finishPage`), 끝에 출력 스트림에 한 번 기록하고(`writeTo`) 닫는(`close`) 시퀀스와 페이지 박스의 산출은 [Export Spec](/Docs/Specs/export/docunote-export-spec) §3 · §4 가 정합니다 — 박스가 실효 치수를 point 로 정수 버림한 값이라 렌더 좌표의 페이지 extent 보다 1pt 미만 작을 수 있다는 사실도 그 문서의 INV-EX5 가 소유합니다. Renderer 는 그 시퀀스 안에서 페이지마다 받은 Canvas 에 합성만 합니다 (§12.2).

**벡터 그래픽 보장**:

- TextRenderer 의 `Canvas.drawText` 는 PDF 에서 vector text 로 기록됨 (Android PdfDocument API 정책).
- StrokeRenderer / ShapeRenderer 의 `Canvas.drawPath` 는 PDF 에서 vector path 로 기록됨.
- ImageRenderer 만 raster (Bitmap → PDF image stream).

**폰트 임베딩**: 앱 내장 폰트 (Noto Sans CJK KR / Noto Serif CJK KR / Noto Sans Mono) 를 PDF 에 임베딩. Android PdfDocument API 가 자동 처리 (Typeface.CustomFallbackBuilder 결과의 글리프만 임베딩).

**모든 페이지 순회**: PermanentPage + EphemeralPage 평탄 sequence 가 그대로 PDF page 순서. EphemeralPage 도 자기 viewport 만큼 PDF page 로 출력됩니다 (Page-First 모델의 자연 결과).

### 6.3 Thumbnail Rendering [계약]

| 항목 | 정책 |
|------|------|
| target | `RenderTarget.Thumbnail` |
| 대상 페이지 | 첫 Page (`Document.pages.first()`) |
| dpi | 고정 72f (`THUMBNAIL_DPI`) — page-local EMU → page-local px 변환의 스칼라. 표면(400×560)에 맞추는 fit 은 별도 layer(호출자 층위 translate/scale)가 담당. 정의 위치 §8.2 |
| clip | §3.3 의 순차 2블록 — 전 매체 공통. Renderer 가 분배하는 Thumbnail 전용 clip 없음 (합성층 viewport clip 도 경유하지 않는다 — Bitmap Canvas 직결) |
| dirtyRect | null (전체 그리기) |
| 목표 시간 | < 100ms |
| 출력 | Bitmap → WEBP_LOSSY q=85 → 디스크 cacheDir |

Thumbnail 매체도 zoom/pan 이 없으므로 content px = 매체 px 로, `TransformState` 변환을 적용하지 않습니다. 진입점 `renderViewport`(내부에서 `renderPage` 로 위임) 자체는 page-local EMU → page-local px(72f 고정) 변환만 수행하며, 그 page-local px 표면을 400×560 출력 Bitmap 에 맞추는 표면-정합 fit(첫 page 의 실효 치수를 contain-fit)은 호출자(`CanvasThumbnailGenerator`)가 별도 `canvas.translate` / `canvas.scale` 로 수행합니다 — Renderer 본문은 이 fit 변환을 모릅니다(§8.4 의 스칼라 변환 계약과 §1.3 "이 거부는 호출자 층위 변환까지 금지하는 것은 아니다" 원칙 그대로).

**알고리즘 (의사코드)**:

```
fun generateThumbnail(document: Document, sizePx: IntSize): Bitmap?
    val firstPage = document.pages.firstOrNull()
        ?: return null

    val bitmap = Bitmap.createBitmap(sizePx.width, sizePx.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(WHITE)

    val mediaContext = RenderMediaContext(
        target = RenderTarget.Thumbnail,
        dpi = THUMBNAIL_DPI,  // 72f 고정
        dirtyRect = null)

    // 표면-정합 fit — 첫 page 의 실효 치수를 표면 안에 uniform 배율로 포함(contain-fit)
    val pageSize = firstPage.pageSettings.pageSize
    val pageWidthPx = CoordinateSystem.emuToPixel(pageSize.widthEmu, THUMBNAIL_DPI)
    val pageHeightPx = CoordinateSystem.emuToPixel(pageSize.heightEmu, THUMBNAIL_DPI)
    val placement = PageSurfaceGeometry.computeContainPlacement(
        surfaceWidthPx = sizePx.width.toFloat(), surfaceHeightPx = sizePx.height.toFloat(),
        pageWidthPx = pageWidthPx, pageHeightPx = pageHeightPx, marginFactor = 1f)

    canvas.save()
    canvas.translate(placement.offsetXpx, placement.offsetYpx)
    canvas.scale(placement.scale, placement.scale)
    renderViewport(canvas, document, listOf(PageViewport(page = firstPage, pageOriginContentPx = PointPx.ORIGIN)), mediaContext)
    canvas.restore()
    return bitmap
```

썸네일 표면은 첫 page 단독이므로 `PageViewport` 의 원점은 `PointPx.ORIGIN` `(0, 0)` 고정입니다 — 문서에 더 넓은 page 가 있어도 Screen 매체의 문서 최대 폭 중심축 정렬(§3.4)은 썸네일에 적용되지 않습니다. `renderViewport` 는 원점을 문서에서 스스로 산출하지 않고 전달받은 값만 적용하므로(§3.4), 이 고정값이 그대로 표면 원점이 됩니다.

생성된 Bitmap 은 WEBP_LOSSY q=85 로 부호화되어 Library 모듈의 디스크 캐시(cacheDir) 파일이 됩니다. 썸네일의 수명 — 생성 시점 · 디스크 캐시와 메모리 캐시 · 무효화, 그리고 이 절의 매체 정책 · 호출 알고리즘이 바뀔 때 올리는 렌더 규약 버전 — 은 [Library Spec](/Docs/Specs/library/docunote-library-spec) §6 이 정합니다. fit 배치 산식(`computeContainPlacement`)의 정의는 `app/src/main/java/com/starpiece/docunote/domain/layout/PageSurfaceGeometry.kt:PageSurfaceGeometry` 영역이며, 그 입력 extent 는 §3.3 의 텍스트·element clip extent 와 같은 실효 치수입니다.

---

## 7. PDF Export 시각 동등성 [목표 설계]

### 7.1 동등성 보장 메커니즘 [목표 설계]

Screen / PDF / Thumbnail 의 시각 동등성은 다음 4 가지 메커니즘으로 보장됩니다.

| 메커니즘 | 효과 |
|----------|------|
| **동일 `renderPage` entry point** | 매체별 분기 코드 0. 합성 순서 / sub-renderer 호출 동일 |
| **동일 LayoutEngine cache** | line break / 문단 블록 오프셋 / line-local baseline 모두 매체 무관 동일 (측정 격자가 매체 무관 정준 DPI 이고 LayoutEngine 의 cache 가 paragraphId × contentWidthEmu key — 매체별 차이 없음) |
| **동일 폰트 (앱 내장 임베딩)** | Noto Sans CJK KR / Noto Serif CJK KR / Noto Sans Mono 모두 앱 내장 → 디바이스/매체 무관 동일 글리프 |
| **동일 결정론적 Brush** | DeterministicBrush 의 Catmull-Rom + variable-width outline + tangent-continuous caps (k=0.75) 가 deterministic — 동일 input 동일 output |

매체별 차이는 **래스터 DPI 만**. content px 좌표는 매체 무관 동일하며, 매체 단위 (px / point) 래스터 변환은 `RenderMediaContext.dpi` 의 단일 스칼라로 결정됩니다. Screen 매체에만 추가로 content px ↔ screen px 의 zoom/pan 변환 (§8.6) 이 적용되며, 이는 사용자 viewport 조작이지 시각 동등성 대상이 아닙니다 (PDF / Thumbnail 은 zoom/pan 무관 — content px = 매체 px).

### 7.2 자동 시각 동등성 검증 (Open Issue) [목표 설계]

PSNR / SSIM 기반 시각 회귀 자동화는 본 명세 범위 외이며, 별도 명세 영역입니다. 검증은 두 층으로 자연 분리됩니다.

| 층 | 대상 | 잠그는 불변식 |
|----|------|---------------|
| **1층 — page-local 출력** | `renderPage` / `renderDocument` 의 Bitmap 산출 (매체 무관 entry) | sub-renderer 5종 + 합성 순서 + §8.4 EMU → pixel 결정론. 결정론적 Brush + 앱 내장 폰트로 디바이스 무관 골든 가능 |
| **2층 — viewport 합성 (zoom/pan)** | content px ↔ screen px 가역 변환 (§8.6) | §8.6 의 round-trip 가역성 (INV-E). 변환 함수 수준 property + graphicsLayer 합성 instrumented |

가역 Viewport 변환 (§8.6) 의 round-trip 가역성 (INV-E) 은 §8.6 의 **계약 불변식**으로 박혀 있으며, 이를 강제하는 property test 인프라 도입은 본 명세 범위 외의 별개 검증 트랙입니다 (계약 명문화가 우선). graphicsLayer 합성은 GPU layer 이므로 unit Bitmap 캡처가 어렵고, 가역성은 변환 함수 (`TransformState.contentToScreen` / `screenToContent` + graphicsLayer 인자 산출) 수준에서 property 로, 최종 화면 정합은 instrumented 로 검증하는 2층 전략이 자연스럽습니다.

PSNR / SSIM 기반 픽셀 차이 정량화는 도입하지 않습니다 (1층 골든은 약한 비교 — non-white pixel 수 / first non-white Y / 위치-가중 hash — 로 sub-renderer 합성 산출물 존재와 collapse 부재만 봉인). 정변환 단일 권위 (§8.6.2 INV-B) 의 oracle 범위는 점변환 `contentToScreen` (center-pivot) 과 graphicsLayer 인자 산출 (`graphicsLayerSpec`) 에 더해 Canvas 절대-px 합성 헬퍼 (`withViewportTransform`, §8.6.2 INV-B 의 forward 산식 공유 소비처) 까지 포함합니다 — 세 경로가 모두 동일 center-pivot forward 모델 `screen = (content - offset)*scale + Px*(1-scale)` 을 인코딩함을 동치 property 로 봉인합니다.

---

## 8. 좌표 변환 (EMU ↔ pixel / point, content ↔ screen) [목표 설계]

### 8.1 변환 공식 (EMU ↔ 매체 단위) [계약]

매체별 단위 변환의 SSoT 는 `app/src/main/java/com/starpiece/docunote/domain/layout/CoordinateSystem.kt:CoordinateSystem` 입니다 (Domain Model 정의). Renderer 는 변환 상수를 직접 정의하지 않고 `CoordinateSystem` 을 호출합니다.

| 변환 | 공식 | 비고 |
|------|------|------|
| EMU → inch | `inch = emu / 914400` | `EMU_PER_INCH = 914,400` |
| EMU → cm | `cm = emu / 360000` | `EMU_PER_CM = 360,000` |
| EMU → PDF point | `point = emu / 12700` | `EMU_PER_PT = 12,700` (1pt = 1/72 inch) |
| EMU → 매체 px | `px = emu / 914400 * dpi` | 매체 DPI 는 **래스터** DPI — [Overview](/Docs/Overview) §5.2 SSoT 표 (PDF·썸네일 72f 고정, 화면 density×160), 정의 위치 §8.2. 텍스트 측정 격자의 정준 DPI 는 이 식의 입력이 아니다 |

### 8.2 래스터 DPI SSoT (매체별 정의 위치) [계약]

값의 SSoT 는 [Overview](/Docs/Overview) §5.2 표이며, 본 표는 매체별 **래스터 DPI 의 정의 위치(권위 심볼)** 를 지정합니다.

| 매체 | DPI 정의 위치 (권위 심볼) | 값 |
|------|---------------|-----|
| Screen | `DpiConstants.densityToDpi(LocalDensity.density)` — `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` | 디바이스별 (density × 160) |
| PDF | `PdfRenderingStackFactory.PDF_DPI` — `app/src/main/java/com/starpiece/docunote/presentation/export/PdfRenderingStackFactory.kt:PdfRenderingStackFactory` | 72f (PDF 표준) |
| Thumbnail | `ThumbnailRenderingStackFactory.THUMBNAIL_DPI` — `app/src/main/java/com/starpiece/docunote/presentation/library/thumbnail/ThumbnailRenderingStackFactory.kt:ThumbnailRenderingStackFactory` (`PositionCalculatorImpl(screenDensity = dpiToDensity(72f))` 경유 `getDPI()` 로 되읽는 1단 우회) | 72f (PDF 와 독립 소유, 값 동일) |

각 매체 진입점 (Screen 의 EditorCanvas / PDF 의 PdfExporter / Thumbnail 의 CanvasThumbnailGenerator) 이 본 표의 권위 심볼을 호출하여 `RenderMediaContext.dpi` 에 전달합니다. Renderer 는 `mediaContext.dpi` 만 읽으며, 직접 DPI 를 산출하지 않습니다. 매체 비교를 위한 값 병기의 본 명세 안 기준 표기는 이 표이며, 다른 절·의사코드의 값 표기는 이 표(및 그 상위 SSoT 인 [Overview](/Docs/Overview) §5.2)를 지목하는 파생 표기입니다 — 값이 바뀌면 SSoT 표와 이 표를 먼저 고칩니다. 측정 격자의 DPI 는 이 표의 매체 값이 아니라 [Overview](/Docs/Overview) §5.2 의 측정 정준 DPI 이며 `AndroidTextMeasurement` 가 측정 풀에서 읽습니다(§9.1) — 매체 진입점은 측정 DPI 를 전달하지 않습니다.

### 8.3 변환 함수 시그니처 [목표 설계]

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

/**
 * Page-local RectEMU 를 매체 단위 RectF 로 변환 — 4 변을 스칼라 변환에 위임하는 조립뿐 자기 산식 없음.
 * presentation/layout 소재. committed page bounds clip(§3.3)과 진행 중 손글씨 프리뷰 clip 이
 * 같은 dpi 로 이 함수 하나를 공유한다(프리뷰 clip 규칙은 Handwriting Spec §5.5 소유).
 */
fun RectEMU.toMediaRectF(dpi: Float): RectF
```

`CoordinateSystem.EMU_PER_INCH` / `CoordinateSystem.EMU_PER_PT` 는 Domain Layer 의 단일 정의를 사용합니다 (DRY / SSoT).

### 8.4 Sub-renderer 스칼라 변환 계약 (page-local EMU ↔ content px) [목표 설계]

각 sub-renderer 는 입력 좌표를 EMU (page-local) 로 받으며, 내부에서 `CoordinateSystem.emuToPixel(emu, mediaContext.dpi)` 를 호출하여 매체별 단위 (px / point) 로 변환한 후 Canvas drawCall 을 수행한다. Paint 속성 (`textSize`, `strokeWidth` 등) 도 동일한 래스터 DPI 기반 pixel 변환을 적용한다 (텍스트의 래스터 Paint 는 §9.1 의 래스터 풀이 공급한다). 본 계약은 §8.5 체인의 **page-local EMU ↔ content px** 변환 (1단계) 에 한정되며, content px ↔ screen px 의 zoom/pan 변환 (2단계) 은 §8.6 이 다룬다. sub-renderer 는 page-local px 로만 그리며 페이지 원점을 모른다 — page 를 content px 공간의 제자리에 놓는 원점 병진은 `renderViewport` 의 page 별 translate (§3.4) 가 담당한다.

Matrix 기반 일괄 변환은 채택하지 않는다 — Android Canvas API 의 Paint 속성이 matrix 변환 대상이 아니므로, 스칼라 변환 단일 체계로 통일한다.

이 계약의 근거:

1. **Paint 속성 비대칭**: `Canvas.concat(matrix)` 는 draw 좌표만 변환하고 `Paint.textSize`, `Paint.strokeWidth`, `DashPathEffect` interval 은 변환하지 않는다. Matrix 적용 시 Paint 속성의 별도 pixel 변환이 강제되어 이중 변환 경로가 발생한다.
2. **StrokePathGenerator pixel-first 알고리즘**: EMU → pixel 변환 후 Catmull-Rom 보간 + variable-width outline 을 pixel 공간에서 수행한다. halfWidth (pixel) 와 좌표 (EMU) 가 혼재하면 법선 벡터 정규화가 왜곡되므로 Matrix 기반 접근과 호환되지 않는다.
3. **DRY / SSoT**: `CoordinateSystem.emuToPixel` 단일 함수가 모든 sub-renderer 의 EMU → 매체 단위 변환을 담당한다. 변환 경로가 단일화되어 DRY 를 보장한다.
4. **Clean Architecture**: `CoordinateSystem` 은 Domain Layer 위치이며, 모든 레이어에서 참조 가능하다. `android.graphics.Matrix` 는 Presentation Layer 전용 타입이므로 Domain Layer 에 정의할 수 없다 (DIP 위반 회피).

매체별 분기 (`Screen/Thumbnail` vs `Pdf`) 는 래스터 `dpi` 값 차이로 자연 흡수된다. PDF 매체에서 `dpi = 72f` 를 전달하면 Screen 공식 (`emu * dpi / EMU_PER_INCH`) 이 PDF 공식 (`emu / EMU_PER_PT`) 과 동일한 결과를 산출한다 (`72 / 914400 = 1 / 12700`).

화면 축(2단계) 길이의 환산도 자기 산식을 두지 않는다 — 화면 dp 로 규정된 길이(선택 chrome 크기 · 핸들 hit 반경 · 메뉴 gap)는 소비자의 `Density` 로 화면 px 화한 뒤 §8.6 의 표시 배율을 나누고, 그 결과에 위와 같은 스칼라 변환을 적용해 content px 또는 page-local EMU 를 얻는다 (권위는 [Overview](/Docs/Overview) §5.2 의 화면 길이 → page-local EMU 환산 행, 규격 정본은 [editor Spec](/Docs/Specs/editor/docunote-editor-spec) §27).

본 계약은 **래스터 축**이다 — 입력 EMU 를 산출한 텍스트 측정은 정준 DPI 격자(§9.1 측정 풀)이며, 텍스트 sub-renderer 가 세그먼트 안에서 래스터 Paint 로 그리는 글리프 advance 와 측정 EMU 의 px 환산 사이의 잔차는 [ADR-0125](/Docs/Decisions/ADR-0125-측정래스터드리프트의세그먼트drawText유지와상한봉인) 가 상한을 봉인한다(PDF 는 측정 · 래스터 DPI 가 같아 잔차 0).

### 8.5 좌표 공간 정의 체인 [계약]

좌표 변환은 §1.5 의 6 공간 체인으로 정의되며, 각 인접 변환의 권위(SSoT)는 단 하나다. 어떤 모듈도 인접 변환을 손으로 재구현하지 않는다 (INV-A).

| 인접 변환 | 권위 (SSoT) | 정변환 | 역변환 | 적용 매체 |
|-----------|-------------|--------|--------|-----------|
| Domain EMU → TextBlock-local EMU | LayoutEngine | 문단 배치(변환이 아님) | — | 전 매체 |
| TextBlock-local EMU → page-local EMU | `LayoutEngine.computePageTextSlice` + `computeContentArea` | contentArea.top 가산 (규칙 정본 [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec) §1.4) | 감산 (`hitTestText` 내부) | 전 매체 |
| page-local EMU ↔ content px | `CoordinateSystem` (§8.4) 스칼라 + 페이지 원점 병진 `ViewportManagerImpl` (§3.4) | `emuToPixel(emu, dpi)` + 원점 | 원점 감산 + `pixelToEMU(px, dpi)` (가로 원점은 EMU 화 뒤 EMU 값으로 감산 — §11.9.2) | 전 매체 (원점 병진은 Screen 만 — PDF 는 page 별 전용 표면, Thumbnail 은 원점 `(0, 0)`) |
| content px ↔ screen px | `TransformState` (§8.6) | `contentToScreen` | `screenToContent` | **Screen 만** |
| screen px ↔ Compose Offset | Compose framework | graphicsLayer | pointerInput | Screen 만 |

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/CoordinateSystem.kt:CoordinateSystem` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportManager.kt:pageOriginContentPx` · `app/src/main/java/com/starpiece/docunote/domain/layout/TransformState.kt:TransformState` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:computePageTextSlice` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:computeContentArea`

#### 8.5.1 정변환 / 역변환의 비대칭 합성 [계약]

좌표 변환은 정변환과 역변환의 **합성 방식이 다르다** — 정변환은 2단계 분리, 역변환은 단일 함수 합성이다.

- **정변환 (그리기 방향, page-local EMU → screen px)**: **2단계 분리 합성**.
  - 1단계 (page-local EMU → content px): 각 sub-renderer 가 `CoordinateSystem.emuToPixel` 을 개별 호출 (§8.4) 해 page-local px 로 그리고, `renderViewport` 의 page 별 `canvas.translate(o.x, o.y)` (페이지 원점, §3.4) 가 그 page 를 content px 공간의 제자리에 놓는다. Canvas drawCall 좌표가 content px.
  - 2단계 (content px → screen px): Compose `graphicsLayer` 가 GPU layer 수준에서 합성 (§6.1 / §8.6). Renderer 본문은 2단계를 모른다 (zoom/pan 무관).
- **역변환 (입력 방향, screen px → page-local EMU)**: **단일 함수 합성**. `InputCoordinateResolver.contentPixelToPageLocalEMU` (§11.9) 가 `TransformState.screenToContent` (screen px → content px) + 페이지 원점 감산 + `CoordinateSystem.pixelToEMU` (content px → page-local EMU) 를 한 함수 안에서 순차 합성한다 (가로·세로의 감산 순서는 §11.9.2).

이 비대칭은 의도적이다 — 정변환 2단계는 GPU 합성으로 120Hz 성능을 확보하고 (page-local 그리기와 zoom/pan 합성을 직교 분리), 역변환 단일 함수는 입력 좌표 매핑의 단일 진입점 (SSoT) 을 보장한다. 두 방향이 같은 `TransformState` 인스턴스의 정/역을 사용하므로 round-trip 가역성 (§8.6 INV-E) 이 성립한다.

조작 중(커밋 전) ephemeral/프리뷰 렌더는 committed 의 per-page translate 를 타지 않고 **owner 페이지 원점을 별도 주입**받아 같은 content px 공간에 도달한다 (§18).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:contentPixelToPageLocalEMU`

#### 8.5.2 layout-engine-spec 과의 경계 [위임]

page-local EMU / TextBlock-local EMU **공간의 정의 본가는 [Overview](/Docs/Overview) §5.6**(횡단 용어)이고, **두 공간 사이의 가산 규칙**은 [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec) §1.4 소유다. 슬라이스-local(`lineTopInPara`)·line-local(`baselineOffset`) 하위 공간도 같은 문서 §1.4·§3.2.3 소관이며 본 명세는 §5.1 소비 관점에서만 언급한다. 본 명세가 소유하는 것은 §1.5·§8.5 표의 **인접 변환 권위 지정**과 §8.4 / §8.6 의 EMU↔pixel·content↔screen 변환 계약뿐이다 (두 명세 간 정의 중복 0).

### 8.6 가역 Viewport 변환 계약 (content px ↔ screen px) [목표 설계]

Screen 매체의 content px ↔ screen px zoom/pan 변환은 `TransformState` (Domain Layer, Android 타입 의존 0) 가 유일 권위다. 본 변환은 `scale`, `offset` 두 상태 파라미터에 더해 공유 pivot `(Px, Py)` (center-pivot screen point) 를 인자로 받는 가역 쌍이며, forward 와 inverse 가 **동일 pivot `(Px, Py)` 를 공유**하므로 대수적으로 닫힌다. pivot 은 viewport 중앙 screen point `(Px, Py) = (viewport.w/2, viewport.h/2)` 로 산출되며, scale 변동 시에도 화면 중앙에 놓인 content 점이 화면 중앙에 고정된다 (center-pivot — scale-불변 중앙).

#### 8.6.1 가역 변환 쌍 (공유 pivot center-pivot) [목표 설계]

```kotlin
// 정변환 (content px → screen px) — center-pivot. pivot (Px, Py) 는 screen px (default 0f).
fun contentToScreen(
    contentX: Float, contentY: Float,
    transformOriginX: Float = 0f, transformOriginY: Float = 0f
): Pair<Float, Float> {
    val screenX = (contentX - offsetX) * scale + transformOriginX * (1 - scale)
    val screenY = (contentY - offsetY) * scale + transformOriginY * (1 - scale)
    return screenX to screenY
}

// 역변환 (screen px → content px) — 동일 pivot (Px, Py) 공유.
fun screenToContent(
    screenX: Float, screenY: Float,
    transformOriginX: Float = 0f, transformOriginY: Float = 0f
): Pair<Float, Float> {
    val contentX = (screenX - transformOriginX * (1 - scale)) / scale + offsetX
    val contentY = (screenY - transformOriginY * (1 - scale)) / scale + offsetY
    return contentX to contentY
}
```

변환의 상태 파라미터는 `scale` (∈ [`MIN_SCALE`, `MAX_SCALE`] — 경계 상수 정의는 `TransformState` 영역) 과 `offset` (content px) 두 개이며, 여기에 공유 pivot `(Px, Py)` (center-pivot screen point) 가 인자로 더해진다. `(Px, Py) = (viewport.w/2, viewport.h/2)` 는 viewport size 를 변환식에 도입하나, forward 와 inverse 가 **동일 pivot 을 공유**하므로 round-trip 항등이 유지된다 — 가역성의 토대는 "변환식이 viewport size 를 모른다" 가 아니라 "forward/inverse 가 동일 pivot `(Px, Py)` 를 고정 공유한다" 이다 (이 공유 고정이 INV-C / INV-E 의 토대). pivot default `0f` 는 origin=0 (pivot-naive) forward 와 동치이며, 화면 측 라이브 합성은 항상 center-pivot `(Px, Py)` 를 공급한다. padding 보조량 (viewport-worth 여유) 은 여전히 변환식 밖의 합성 배선 세부다 (INV-C).

**round-trip 가역성** (산식 증명, 공유 pivot `(Px, Py)` 고정):

```
content → screen → content
  screen  = (c - offset) * scale + P * (1 - scale)
  content = (screen - P * (1 - scale)) / scale + offset
          = (((c - offset) * scale + P * (1 - scale)) - P * (1 - scale)) / scale + offset
          = ((c - offset) * scale) / scale + offset = c   ✔

screen → content → screen
  content = (s - P * (1 - scale)) / scale + offset
  screen  = (content - offset) * scale + P * (1 - scale)
          = ((s - P * (1 - scale)) / scale + offset - offset) * scale + P * (1 - scale)
          = (s - P * (1 - scale)) + P * (1 - scale) = s     ✔
```

**scale-불변 중앙 고정점**: 화면 중앙에 매핑되는 content 점 `c* = offset + P` 는 모든 scale 에서 화면 `P` 에 불변이다 (`forward(c*, P) = (offset + P - offset) * scale + P * (1 - scale) = P * scale + P - P * scale = P`). pivot 항 `P * (1 - scale)` 가 빠진 origin=0 forward (`screen = (c - offset) * scale`) 는 zoom-out (scale < 1) 시 content 중심을 화면 좌상단 쪽으로 collapse 시키므로 채택하지 않는다.

#### 8.6.2 불변식 [목표 설계]

**INV-A — 좌표 공간 정의 + 변환 SSoT**: 좌표 변환은 §1.5 / §8.5 의 6 공간 체인으로 정의되며, 각 인접 변환의 권위는 표의 SSoT 단 하나다. page-local EMU ↔ content px = `CoordinateSystem` (§8.4) 스칼라 + 페이지 원점 병진 `ViewportManagerImpl` 산출 (§3.4), content px ↔ screen px = `TransformState` (본 절). 어떤 모듈도 인접 변환을 손으로 재구현하지 않는다 — 페이지 원점도 소비자가 page 높이·폭으로 스스로 누적하지 않고 산출점(`PageViewport` 운반값 또는 `InputCoordinateResolver.pageOriginContentPx`)의 값을 받아 적용한다.

**INV-B — 정변환 단일 권위**: Screen 매체의 content px → screen px 정변환은 `TransformState` 가 유일 권위다. content px → screen px 정변환의 세 표현 — (1) 점변환 `contentToScreen` (center-pivot), (2) Compose `graphicsLayer` 인자 산출 `graphicsLayerSpec`, (3) Canvas 절대-px 합성 헬퍼 `withViewportTransform` — 이 모두 동일 forward 모델 `screen = (content - offset) * scale + Px * (1 - scale)` (`Px = viewport.w/2`, center-pivot) 을 인코딩한다. Compose `graphicsLayer` 인자 (`scale`, `translationX/Y`, `paddedWidth/Height`, `originScreenX/Y`, `originFractionX/Y`) 는 `TransformState.graphicsLayerSpec` 한 곳에서만 산출되며, EditorCanvas 는 graphicsLayer 산식을 재구현하지 않는다. graphicsLayer 는 점 변환이 아니라 layer transform 이므로 `contentToScreen(point)` 를 직접 호출할 수 없고, `TransformState` 가 graphicsLayer 인자 산출 함수 (`graphicsLayerSpec`) 를 제공한다 (신규 변환 클래스가 아니라 기존 `TransformState` 의 메서드 — INV-F 준수). 이 산출 함수는 (`scale`, `offset`) + viewport size + cumulative content size + **노드 extent 예산** (Float 스칼라) 입력의 함수이며 Android 타입을 반환하지 않는다 (`GraphicsLayerSpec` Float 스칼라만 반환 — Compose `TransformOrigin` / `Offset` 미반환) — Domain Layer 순수성 (§1.3) 과 INV-F 가 양립한다. 예산 스칼라의 귀결로 `paddedWidth/Height` 와 `originFractionX/Y` 는 같은 예산으로 절사된 값이고, `translationX/Y` 는 예산에 무의존하다 (§21 ⑧). `GraphicsLayerSpec` 의 필드 계약명은 `scale` / `translationX/Y` / `paddedWidth/Height` / `originScreenX/Y` (center-pivot screen-px pivot) / `originFractionX/Y` (padded 정규화 fraction) 이며, §6.1.1 의사코드 필드명과 1:1 대응한다. graphicsLayer 합성의 GPU 결과 (transformOrigin = `(originFractionX, originFractionY)`, scale = `scale`, translation = `translationX/Y`) 는 점변환 `contentToScreen(c, Px, Py)` (center-pivot, transformOrigin pivot = `(Px, Py)` 공급) 산식과 동일 변환임을 계약으로 강제한다. Canvas 절대-px 합성 헬퍼 `withViewportTransform` 도 동일 center-pivot forward 산식을 소비하며 (자체 origin=0 산식을 보유하지 않음), pivot `(Px, Py)` default `0f` 는 origin=0 forward 와 동치다 — 화면 측 라이브 합성 전체가 center-pivot 단일 forward 모델을 공유한다.

**INV-C — paddedSize 일원화**: content px → screen px 정변환은 §8.6.1 의 `(content - offset) * scale + Px * (1 - scale)` 로 수렴한다 — viewport-padding 개념이 변환 식에 존재하지 않는다. 변환 식에 등장하는 pivot 항 `Px * (1 - scale)` 은 **padding 이 아니라 변환의 정의 일부**다 (center-pivot 의 scale-불변 중앙 인코딩). padding 보조량 (`visibleW/H = viewport/scale`) 은 graphicsLayer 합성이 content origin 을 정렬하는 데 쓰이는 별개 양이며, 단일 산출점 (`TransformState.visibleSize`) 에서만 산출되고 `graphicsLayerSpec` 내부도 본 메서드를 경유한다. graphicsLayer translation 과 content Canvas / sub-Box origin offset 이 그 단일값을 참조하여 정확히 상쇄된다. 두 항은 **서로 다른 좌표 공간**에서 작동한다 — content Canvas / sub-Box origin offset 의 `+visibleW/H` 는 content px 공간 (layer scale 미적용), graphicsLayer translation 의 `-visibleW/H` 는 같은 보조량에 layer scale 이 곱해진 screen px 공간 (`(-offset - visibleW/H) * scale`) — 이 둘이 content origin 에서 정확히 상쇄되어 `(content - offset) * scale + Px * (1 - scale)` 로 수렴한다 (§8.5.1 의 2단계 분리). padding 보조량은 변환 식 밖의 합성 배선 세부이며, 좌표 변환 자체는 padding 을 모른다 (pivot 항은 변환의 정의 — padding 부재 진술과 충돌하지 않는다). 분산 재계산은 금지한다. offset clamp 한계 산출 (§11.9.1 `constrainTransform`) 과 viewport culling 이 같은 padding 여유 (viewport-worth) 를 소비하는 경우, 그 보조량도 `TransformState.visibleSize` 단일 산출점을 참조하며 자체 재계산하지 않는다 — padding 보조량의 소비 site (graphicsLayer 인자 산출 + clamp 여유 + culling) 가 동일 단일값을 공유한다. 여기의 padded 치수는 §21 ⑧ 의 예산으로 절사된 **노드 치수**이며, padding 보조량 `visibleW/H` 와 cumulative content size 원값 자체는 절사되지 않는다.

> 변환 식에 padding 보조량이 없으므로 panning 시 viewport 가장자리에 그려지지 않은 빈 영역 (underdraw) 이 노출될 수 있으며, 그 처리는 "배경을 viewport 전체로 칠하기" 또는 "offset clamp 여유 조정" 으로 수행한다 (좌표 변환 식을 오염시키지 않는다). underdraw 무발생의 시각 검증은 구현 단계 게이트 영역이며, 본 계약은 처리 방식만 박는다.

**INV-D — center-pivot 모델**: Screen zoom/pan 합성의 graphicsLayer `TransformOrigin` 은 viewport 중앙 screen point `(Px, Py) = (viewport.w/2, viewport.h/2)` 를 padded layer 크기로 정규화한 fraction `(Px/paddedWidth, Py/paddedHeight)` 로 고정한다 (center-pivot). pinch zoom 의 centroid 보정은 `TransformState.zoom` 의 newOffset 산식이 offset 으로 흡수하나 (centroid → offset 전환), scale 변동 시 화면 중앙에 놓인 content 점을 화면 중앙에 고정하는 scale-불변 중앙 기준점 `(Px, Py)` 는 transformOrigin pivot 으로 인코딩된다. 정변환 (graphicsLayer / `contentToScreen` / `withViewportTransform`) 과 역변환 (`screenToContent`) 이 동일 pivot `(Px, Py)` 를 공유한다 — forward `screen = (content - offset)*scale + Px*(1-scale)`, inverse `content = (screen - Px*(1-scale))/scale + offset` (§8.6.1). 화면 중앙 고정점 `c* = offset + Px` 가 모든 scale 에서 화면 `Px` 에 불변이며, pivot 항을 누락한 origin=0 모델 (`TransformOrigin(0,0)`) 은 zoom-out 시 content 중심을 화면 좌상단으로 collapse 시키므로 채택하지 않는다. center-pivot screen point `(Px, Py)` 의 SSoT 는 presentation 측 `ViewportPivot.center(viewportSize) = (w/2, h/2)` 이며 (역변환 provider / zoom centroid / culling / clamp 공유), forward Domain 측은 `graphicsLayerSpec.originScreenX/Y` 가 동일 `w/2` 를 산출한다 — 두 산출이 동일 산식을 인코딩하되 동치 property 가 분열을 차단한다. center-pivot pivot 을 공급하는 origin provider 는 활성 유지가 필수다 (폐기하면 origin=0 collapse 회귀). fraction 의 분모인 `paddedWidth/Height` 는 §21 ⑧ 의 예산으로 절사된 **노드 치수**이며, 절사가 노드 치수와 fraction 분모에 같은 값으로 걸리므로 pivot `(Px, Py) = fraction × 노드 치수` 는 예산 발동 구간에서도 보존된다.

**INV-E — round-trip 가역성**: `content → screen → content == content` 및 `screen → content → screen == screen` 항등이 부동소수 오차 한계 안에서 성립한다 (§8.6.1 증명). 가역성의 토대는 forward 와 inverse 가 **동일 pivot `(Px, Py)` 를 고정 공유**한다는 점이다 — pivot 항 `Px * (1 - scale)` 이 forward 에서 더해지고 inverse 에서 정확히 같은 양으로 빼지므로 round-trip 에서 소거된다. viewport size 는 pivot `(Px, Py) = (viewport.w/2, viewport.h/2)` 를 통해 변환식에 등장하나, forward/inverse 가 동일 pivot 을 공유하는 한 가역성은 viewport size / padding 보조량 / page 수와 **무관하게** 유지된다 (INV-C 의 padding 식 부재 + 공유 pivot 고정이 가역성을 구조적으로 보장). 가역성은 주석이 아니라 property 로 강제하며, scale ∈ [`MIN_SCALE`, `MAX_SCALE`] 전 범위 / offset 임의 / 공유 pivot `(Px, Py)` 그리드에서 검증한다 (property test 인프라 도입은 별개 검증 트랙 — §7.2).

**INV-F — converter 금지선**: 좌표 변환 SSoT 는 기존 `CoordinateSystem` (EMU ↔ 단위) 과 `TransformState` (content ↔ screen zoom/pan) 두 곳이며, 페이지 원점 병진(page-local ↔ content 의 page 별 평행 이동)은 기존 구현체 `ViewportManagerImpl` 안의 단일 순회가 산출한다 (§3.4 — 원점을 적용하는 공용 변환 helper 도 두지 않고 소비자가 산출값을 그대로 가산한다. 텍스트 선택·caret 의 rect 변환 함수(§18.1)도 그런 소비자의 하나다). 좌표 변환을 전담하는 신규 layer / 클래스를 도입하지 않는다. 변환의 격상이 필요하면 기존 두 클래스의 메서드를 확장한다 (§8.4 의 'Matrix 일괄 변환 기각' 4 근거와 동형의 금지선). 이 금지선은 좌표 SSoT 의 분열 (변환이 여러 클래스에 흩어져 정/역 일관성을 잃는 것) 을 차단한다.

#### 8.6.3 입력 역변환과의 일관성 [목표 설계]

§11.9 의 `InputCoordinateResolver.contentPixelToPageLocalEMU` 가 수행하는 입력 역변환은 본 절의 정변환과 **동일 `TransformState` 인스턴스의 정/역** 이다. 역변환의 진입점은 §8.5 6 공간 체인의 6번째 공간 (Compose Offset, `pointerInput` event) 이다. EditorInputLayer 가 `pointerInput` 좌표를 graphicsLayer **외부** (outer Box 직접 자식, §6.1.1) 에서 받으므로, 그 Compose Offset 은 screen px (viewport 좌표) 와 동일 좌표계다 (체인 5↔6 는 항등 — graphicsLayer 변환을 거치지 않은 raw viewport 좌표). 따라서 역변환은 screen px 진입점에서 시작한다. 역변환은 `transformState.screenToContent` (center-pivot pivot `(Px, Py)` 공급 — INV-D) 로 screen px → content px 환산 후 `CoordinateSystem.pixelToEMU` 로 page-local EMU 환산한다 (§8.5.1 의 단일 함수 합성). 정변환 (graphicsLayer) 과 역변환이 동일 pivot `(Px, Py) = ViewportPivot.center` 와 동일 `TransformState` 의 `scale` / `offset` 을 공유하므로 round-trip (INV-E) 이 성립한다. zoom centroid 보정은 `TransformState` 단일 인스턴스가 offset 으로 흡수하고 scale-불변 중앙 기준점은 공유 pivot `(Px, Py)` 가 담당하므로, 정·역 양측이 모두 "offset 결과 + 공유 pivot" 만 소비한다 (centroid 를 직접 보지 않음).

#### 8.6.4 editor-spec §5.5 와의 직교 분담 [목표 설계]

[Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §5.5 는 "element 좌표 산술 (이동 offset / 리사이즈 종횡비 / 회전 역보정 / Shape geometry 정점 / style 교체) 은 Presentation·Application Layer 책임이며, Editor (Domain Layer) 는 element 좌표를 해석하지 않는다" 를 규정한다. 본 명세 §8.4 / §8.5 / §8.6 은 "그 완성된 element 의 page-local EMU 좌표를 누가 (Presentation) 어떻게 (`CoordinateSystem` / `TransformState`) 매체 px / screen px 로 변환·합성하나" 를 규정한다. 두 계약은 **직교 분담** 이다 (모순 0):

- editor-spec §5.5 = **"Domain 은 좌표를 해석하지 않는다"** (Editor 는 완성 EMU element 를 id 매칭 swap).
- renderer-spec §8.x = **"그 EMU 좌표를 Presentation 이 6 공간 체인 (§8.5) 으로 변환·합성한다"**.

ReplaceOverlay (editor-spec §5.5) 가 다루는 element 의 EMU 좌표는 §8.5 체인의 page-local EMU 공간이며, 그 EMU 를 산출하는 입력 역변환은 §11.9 `InputCoordinateResolver` (screen px → page-local EMU) 다. editor-spec §5.5 가 위임하는 "Presentation 측 좌표 산술" 의 변환 권위가 본 명세의 `CoordinateSystem` + `TransformState` (INV-F converter 금지) 임이 두 spec 의 접점이다.

---

## 9. 캐싱 정책 [계약]

§9.1~§9.3 세 캐시의 전역 무효화 진입점은 `app/src/main/java/com/starpiece/docunote/presentation/rendering/RenderingPipelineImpl.kt:invalidateAllCaches` 하나이며(§9.1 · §9.2 는 파이프라인이 보유한 **래스터 풀**의 것), §9.4 baseline 캐시는 LayoutEngine 소유라, 측정 풀의 캐시(§9.2)는 측정 스택 소유라 이 진입점을 공유하지 않습니다. 캐시 인스턴스는 매체 스택마다 각자의 `RenderingPipeline` 이 보유합니다.

### 9.1 Paint Pool [계약]

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/layout/PaintPool.kt:PaintPool`

`PaintPool` 은 **텍스트 전용**입니다. `TextFormat` 이 적용된 `Paint` 를 공급하는 단일 소재이며, 인스턴스는 역할(`PaintPoolRole`)별로 둘로 나뉩니다 — **래스터 풀** ↔ `TextRenderer` (`app/src/main/java/com/starpiece/docunote/presentation/rendering/TextRendererImpl.kt:TextRendererImpl`), **측정 풀** ↔ baseline/텍스트 폭 측정의 `AndroidTextMeasurement` (`app/src/main/java/com/starpiece/docunote/presentation/layout/AndroidTextMeasurement.kt:AndroidTextMeasurement`). 두 소비자는 서로의 풀을 쓰지 않으며 생성 시 역할을 검사합니다. 역할은 텍스트 플래그 조합의 SSoT 이기도 합니다(아래 "역할별 텍스트 플래그").

**적용 범위**:

| Sub-renderer | Paint 조달 |
|--------------|-----------|
| TextRenderer | `PaintPool.acquirePaint(format)` — 본 절 |
| StrokeRenderer | 자체 보유 상수 `Paint` 필드 (brush 종류별) — 풀 미경유 |
| ShapeRenderer | 자체 보유 `Paint` 필드 (line / fill) 를 style 별로 재설정 — 풀 미경유 |
| ImageRenderer | 자체 보유 `Paint` 필드 (bitmap / border / crop) — 풀 미경유 |

Stroke / Shape / Image 는 서식 조합의 카디널리티가 낮아 인스턴스 수명 동안 유지되는 소수의 `Paint` 필드로 충분합니다. 풀링은 line 마다 서식이 갈리는 텍스트 축에만 필요합니다.

**풀링 방식 — 링 버퍼 (키 없음)**:

`PaintPool` 은 캐시가 아니라 **고정 크기 링 버퍼**입니다. 생성 시 `maxPoolSize` (기본 10) 개의 `Paint` 를 미리 만들고, `acquirePaint` 는 다음 인덱스의 인스턴스를 꺼내 `format` 으로 재설정해 돌려줍니다. 조회 키가 없으므로 같은 `TextFormat` 이라도 **매 호출이 새 슬롯**을 소비합니다 — 재사용되는 것은 `Paint` 할당이지 설정 결과가 아닙니다. 설정 비용의 실제 절감은 §9.2 의 Typeface / FontMetric 캐시가 담당합니다.

**호출자 계약 (수명)**: 반환된 `Paint` 는 **이후 `maxPoolSize` 회의 `acquirePaint` 까지만** 유효합니다. 그 뒤에는 같은 슬롯이 다른 서식으로 덮어써집니다. 반환값을 보관하지 말고 즉시 소비해야 합니다. `releasePaint` 는 API 대칭을 위한 no-op 이며 호출 의무가 없습니다.

**DPI 와 역할은 키가 아니라 인스턴스 축**: `dpi` 는 생성자 인자이고 `paint.textSize = fontSizeInPoints * (dpi / POINTS_PER_INCH)` 산출에만 쓰입니다. 역할도 인스턴스 축입니다 — **래스터 풀**은 매체마다 별도 인스턴스를 매체 래스터 DPI(화면 = 디바이스 densityDpi / PDF·썸네일 = `targetDPI`, §8.2)로 만들고, **측정 풀**은 매체 무관하게 측정 정준 DPI(`CanonicalLayoutDpi.DPI`, [Overview](/Docs/Overview) §5.2)로 만들며 생성 시 그 값이 고정됩니다(정준값이 아니면 생성이 거부됩니다). 두 풀의 생성 경로는 역할별 팩토리(측정 / 래스터) 하나씩이며, 매체 스택 3곳(화면 · PDF · 썸네일)이 동형으로 조립합니다 — `app/src/main/java/com/starpiece/docunote/presentation/export/PdfRenderingStackFactory.kt:PdfRenderingStackFactory` · `app/src/main/java/com/starpiece/docunote/presentation/library/thumbnail/ThumbnailRenderingStackFactory.kt:ThumbnailRenderingStackFactory`. 따라서 래스터 DPI 변경은 캐시 무효화 사건이 아니라 **스택 재구성** 사건이고, 측정 정준 DPI 는 상수라 변경 사건 자체가 없습니다(상수 또는 폰트 자산이 바뀌면 전 문서의 줄바꿈이 바뀌는 스택 재구성 사건입니다).

**역할별 텍스트 플래그**: 역할이 Paint 의 텍스트 플래그 조합을 정합니다 — **측정 풀 = 선형 advance(`isLinearText = true`)**, **래스터 풀 = 선형 advance + 서브픽셀 위치(`isLinearText = true ∧ isSubpixelText = true`)**. 선형 advance 는 글리프 advance 를 정수 ppem 절사 · 힌팅 반올림에서 떼어내 em 에 선형으로 두므로 측정 격자가 DPI 무관해지고, 같은 산식의 advance 를 래스터 풀도 쓰므로 세그먼트 단위 `drawText`(§5.1)가 유지됩니다. 서브픽셀 위치는 측정에 무영향이라 측정 풀에는 켜지 않고, 래스터 풀에서만 글리프 위치의 정수 px 스냅을 막습니다. `hinting` 은 기본값 유지입니다(선형 advance 아래에서 advance 에 무영향). 플래그는 풀 Paint 생성 시 base 로 설정되고 `acquirePaint` 의 서식 적용에서 재보장됩니다(`textSkewX` 와 같은 이유 — 풀 순환 재사용 누수 방지). 근거는 [ADR-0124](/Docs/Decisions/ADR-0124-텍스트측정래스터Paint의선형advance채택), 측정↔래스터 잔차의 상한은 [ADR-0125](/Docs/Decisions/ADR-0125-측정래스터드리프트의세그먼트drawText유지와상한봉인).

**서식 적용의 단일 소재**: `acquirePaint` 가 typeface / textSize / color / underline / strikethrough / fake italic / 역할별 텍스트 플래그를 모두 설정합니다. fake italic 은 `paint.textSkewX = ITALIC_SKEW_X` (`-0.25f`) 이며, 앱 내장 폰트가 italic 자산을 동봉하지 않으므로 모든 italic 표현이 이 경로를 탑니다. 렌더러는 밑줄·취소선을 직접 그리지 않습니다 (§5.1).

**통계**: `getStatistics()` 가 획득 횟수와 두 캐시의 hit / miss / 생성 횟수를 `PaintPoolStatistics` 로 노출합니다.

**Thread-safety**: 단일 스레드 전제입니다 — 링 인덱스와 통계 카운터에 동기화가 없습니다.

### 9.2 Typeface / FontMetric LRU 캐시 [계약]

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/layout/PaintPool.kt:PaintPool` · `app/src/main/java/com/starpiece/docunote/presentation/layout/FontResolver.kt:FontResolver`

두 캐시 모두 `PaintPool` 내부에 있습니다 — 별도 클래스가 아닙니다. §9.1 의 링 버퍼가 설정 결과를 보존하지 않으므로, 반복 설정 비용을 실제로 걷어내는 것은 이 두 캐시입니다.

| 캐시 | 키 | 크기 | 값 |
|---|---|---|---|
| Typeface | `(fontFamily, isBold, isItalic)` | 20 | `Typeface` |
| FontMetric | `(fontFamily, isBold, isItalic, fontSize)` | 50 | `CachedFontMetrics` |

**Typeface 캐시**: 로딩 비용 (`Typeface.CustomFallbackBuilder` + AssetManager 폰트 로딩) 을 최소화합니다. miss 시 `FontResolver.resolve(fontFamily, bold)` 로 위임합니다 — `FontResolver` 가 앱 내장 폰트 family 를 lazy 로 빌드하고 fallback chain 을 붙이는 폰트 SSoT 입니다. MONOSPACE 는 `addCustomFallback` 으로 한글 fallback 을 얹어 **NotoSansMono → NotoSansKR → system** chain 을 만듭니다 (API 29+). 목표 hit rate 95%+ 는 성능 목표이며 자동 측정 게이트가 아닙니다.

**FontMetric 캐시**: `getFontMetrics(format)` 이 baseline 산출에 쓰이는 `Paint.FontMetrics` 를 캐시합니다. 키에 `fontSize` 가 추가로 들어가는 것은 metric 이 크기 의존이기 때문입니다.

**무효화**: `clearCache()` 가 두 캐시를 함께 evict 합니다 (메모리 압박 / Document 교체 시). `cleanup()` 은 `clearCache()` + 통계 초기화이며 인스턴스 사용 종료 시 호출합니다. DPI 변경 경로는 §9.1 의 "스택 재구성" 을 따르므로 무효화 대상이 아닙니다. 두 캐시는 풀 인스턴스마다 있으므로 래스터 풀의 캐시는 렌더 파이프라인의 전역 무효화 진입점(§9 머리)이 비우고, **측정 풀의 캐시는 측정 스택(LayoutEngine 세대) 수명**과 같아 그 진입점을 공유하지 않습니다 — 측정 정준 DPI 상수 또는 폰트 자산 변경은 무효화가 아니라 스택 재구성 사건입니다.

`FontFamily` 의 정의는 [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) 영역입니다.

### 9.3 Bitmap 캐시 (Image) [계약]

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/image/cache/ImageBitmapCache.kt:ImageBitmapCache`

`ImageElement.referenceKey` 로 디코딩된 Bitmap 을 캐시하는 `ImageBitmapCache` (무인자 생성자). `.dnote` `media/` 의 raw bytes 를 디코딩하는 비용을 element 그릴 때마다 반복 발생하지 않도록 합니다.

**바이트 예산 LRU** (항목 수가 아니라 Bitmap 실제 바이트 크기 기준):

| 항목 | 값 |
|------|-----|
| 최대 크기 | `MAX_CACHE_SIZE_BYTES` = 50MB (`app/src/main/java/com/starpiece/docunote/presentation/image/cache/ImageBitmapCache.kt:MAX_CACHE_SIZE_BYTES`) |
| `sizeOf` | `bitmap.allocationByteCount` (`app/src/main/java/com/starpiece/docunote/presentation/image/cache/ImageBitmapCache.kt:sizeOf`) — 항목별 실 바이트, 고정 항목 수 아님 |
| 키 | `referenceKey: String` |
| 값 | `Bitmap` |

**byte source 는 호출자 주입**: `get(referenceKey: String, byteSource: () -> ByteArray?)` 가 캐시 hit 시 즉시 반환, miss 시 `byteSource()` 를 호출해 얻은 raw bytes 를 디코딩·저장합니다. byte 공급의 추상은 Domain Layer 의 `ImageByteSourceResolver.resolveBytes` (`app/src/main/java/com/starpiece/docunote/domain/image/ImageByteSourceResolver.kt:ImageByteSourceResolver`) 이며, 구현은 Data Layer 의 `MediaBytesStore` 입니다 (DIP).

**디스크 cache**: 본 cache 는 메모리 LRU 만. 디스크 cache 는 .dnote `media/` 자체 (디스크 cache 별도 운용 안 함).

**무효화**: `invalidate(referenceKey)` 가 개별 항목을, `clear()` 가 전체를 evict 합니다. 전역 무효화 트리거는 `RenderingPipelineImpl.invalidateAllCaches` (`app/src/main/java/com/starpiece/docunote/presentation/rendering/RenderingPipelineImpl.kt:invalidateAllCaches`) — `PaintPool.clearCache()` 와 함께 `ImageBitmapCache.clear()` 를 호출합니다 (§9.4 와 공유하는 무효화 진입점 아님, 매체 스택마다 각자의 `RenderingPipeline` 인스턴스가 소유).

```kotlin
class ImageBitmapCache {
    fun get(referenceKey: String, byteSource: () -> ByteArray?): Bitmap?
    fun invalidate(referenceKey: String)
    fun clear()
}

interface ImageByteSourceResolver {
    fun resolveBytes(referenceKey: String): ByteArray?
}
```

### 9.4 Baseline 캐시 (LayoutEngine 위임) [계약]

Renderer 는 baseline 캐시를 별도 보유하지 않습니다. LayoutEngine 의 `ParagraphLineLayout` cache ([LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec)) 의 `line.baselineOffset` / `line.lineHeight` 를 그대로 사용합니다 (DRY / SSoT).

LayoutEngine cache miss 시에는 Renderer 가 `getLineLayout` 호출로 강제 산출을 트리거하지 않으며, 호출 측 (Editor / ViewModel) 이 `applyTextFlowChange` / `layoutDocument` 를 통해 caching 을 보장한 후 Renderer 를 호출하는 것을 전제로 합니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:getLineLayout` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:applyTextFlowChange` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:layoutDocument`

---

## 10. 성능 목표 [목표 설계]

### 10.1 Frame time / Memory / PDF / Thumbnail 목표 [목표 설계]

| 항목 | 목표 |
|------|------|
| Screen frame time | < 8.3 ms (120Hz) |
| 메모리 사용량 | < 200 MB (전체 앱) |
| PDF Export | 10 페이지 < 3 초 |
| Thumbnail 생성 | < 100 ms (첫 PermanentPage) |

### 10.2 최적화 기법 [목표 설계]

| 기법 | 적용 위치 |
|------|----------|
| **Viewport 기반 렌더링** | Screen 매체 — `ViewportCalculator.getPageViewports` 가 viewport 와 교차하는(membership) 페이지만 `List<PageViewport>` 로 산출해 `RenderingPipeline.renderViewport` 에 전달 |
| **Dirty rect culling** | Sub-renderer 가 자기 bounds ∩ dirtyRect 만 그림. dirtyRect 미교차 element / paragraph 는 skip |
| **graphicsLayer zoom/pan 합성** | Screen 매체 — content px → screen px 변환을 GPU layer 단독 합성 (§6.1 / §8.6). page-local 그리기 (Canvas)와 직교 → zoom/pan 시 Canvas 본문 재그리기 회피 |
| **Paint pool** | §9.1 — 동일 format 의 Paint 재사용 |
| **Typeface LRU** | §9.2 — Typeface 로딩 비용 최소화 (95%+ hit rate) |
| **Bitmap cache** | §9.3 — 이미지 디코딩 비용 최소화 |
| **LayoutEngine baseline cache** | §9.4 — line break / baseline 재계산 회피 |
| **EphemeralPage 좌표 직접 산출** | LayoutEngine 의 paragraph cache 를 그대로 EphemeralPage contentArea 의 (0, 0) 부터 누적 — 매체별 변환 트릭 0 |
| **무효화 격리 layer** | Screen 매체 — `drawInvalidationIsolation()` (§6.1.1) 이 content Canvas 에 compositing 전용 layer 를 부여해, caret·오버레이의 draw 무효화가 공유 layer 에 도달하더라도 content Canvas 의 재기록으로는 이어지지 않음. graphicsLayer zoom/pan 합성 항의 "Canvas 본문 재그리기 회피" 를 유휴 상태에서도 실효화 |

본 명세는 최적화 기법의 적용 위치만 명시합니다. 구체 구현 (Compose `GraphicsLayer` / Bitmap reuse 등) 은 별도 영역.

---

## 11. 인터페이스 (Kotlin 시그니처) [목표 설계]

### 11.1 RenderingPipeline interface [목표 설계]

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
     * viewportPages 의 각 PageViewport (§11.8) 는 Page 와 그 page 의 원점 (content px 공간 안
     * page 좌상단 — 가로 문서 최대 폭 중심축 정렬 · 세로 누적, §3.4) 을 결합한다.
     *
     * RenderingPipeline 은 page 별 canvas.save() / canvas.translate(o.x, o.y) /
     * canvas.restore() 로 page 좌표계를 분리한 후 PageRenderer 로 위임한다. clip 은 §3.3 의 순차
     * 2블록(텍스트·element 모두 page bounds)이 매체 무관 공통 적용되며 viewport 별로
     * 분배되지 않는다 (viewport 경계 clip 의 소유자는 Editor 합성층이다 — §3.4·§6.1.1).
     * 페이지 원점 산출은 ViewportCalculator (ViewportManagerImpl) 책임, page-by-page translate
     * 본문은 Renderer 책임 — 본 함수는 원점을 문서에서 스스로 산출하지 않고 전달받은 값만 적용한다.
     *
     * 입력 좌표는 content px 공간이며, content px → screen px zoom/pan 변환은 Renderer 외부의
     * Compose graphicsLayer 가 합성한다 (§6.1 / §8.6) — 본 함수는 zoom/pan 을 모른다.
     *
     * skipElementIds 는 Screen 매체 전용이다. 조작 중인 element 를 Editor 가 ephemeral 소스로
     * 직접 그리는 동안 committed document 의 동일 element 를 이중 렌더하지 않기 위한 인자이며,
     * renderPage / renderDocument (PDF / Thumbnail) 경로는 미전달(default emptySet)로 매체
     * 무관성을 보존한다.
     */
    fun renderViewport(
        canvas: Canvas,
        document: Document,
        viewportPages: List<PageViewport>,
        mediaContext: RenderMediaContext,
        skipElementIds: Set<ElementId> = emptySet()
    )

    /** Paint pool / Typeface cache / Bitmap cache 전체 무효화. 래스터 DPI 또는 폰트 자산 변경 시 호출 (래스터 풀 한정 — §9 머리). */
    fun invalidateAllCaches()
}
```

### 11.2 PageRenderer interface (내부) [목표 설계]

`renderPage` 의 내부 위임 인터페이스. RenderingPipeline 구현체가 sub-renderer 들을 합성할 때 사용합니다.

```kotlin
interface PageRenderer {
    /**
     * 한 Page 의 합성 (Background → TextFlow → overlays) 을 실행한다.
     * RenderingPipeline.renderPage 가 본 인터페이스로 위임.
     *
     * skipElementIds 는 overlays 합성에서 제외할 element 집합이다 (기본값 emptySet — §4.3).
     */
    fun render(
        canvas: Canvas,
        document: Document,
        page: Page,
        mediaContext: RenderMediaContext,
        skipElementIds: Set<ElementId> = emptySet()
    )
}
```

### 11.3 Sub-Renderer interfaces [계약]

각 sub-renderer 는 SRP 단위 인터페이스다. 새 element 종류는 인터페이스 추가만으로 끝나지 않는다 — `DefaultPageRenderer` 의 분배 갈래 · 생성자 인자 · 세 렌더 스택 조립이 함께 바뀌며(§1.3), 분배는 포괄 갈래 없는 분기라 누락이 컴파일 오류로 드러난다. 전체 지점은 [element 종류 추가 가이드](/Docs/Guidelines/element종류추가가이드).

```kotlin
interface TextRenderer {
    /**
     * Paragraph 의 [visibleLines] 범위 line 만 [paragraphTopPageLocal](visibleLines.first line
     * 좌상단) 위치부터 그린다. lineLayout 은 LayoutEngine cache.
     */
    fun renderParagraph(
        canvas: Canvas,
        paragraph: Paragraph,
        lineLayout: ParagraphLineLayout,
        visibleLines: IntRange,
        paragraphTopPageLocal: PointEMU,
        mediaContext: RenderMediaContext
    )
}

interface StrokeRenderer {
    /** StrokeElement 를 매체에 그린다. Brush 별 결정론적 outline path 적용. */
    fun render(canvas: Canvas, element: StrokeElement, mediaContext: RenderMediaContext)
}

interface ShapeRenderer {
    /**
     * ShapeElement 를 매체에 그린다. strokeWidthMarginPt 는 선(외곽선·화살촉) 두께에만 더하는
     * 여유(pt, 총 폭 가산) — 경로 · 화살촉 길이 · dash 간격은 원본 선 폭으로 산출한다. 음수 거부.
     */
    fun render(
        canvas: Canvas,
        element: ShapeElement,
        mediaContext: RenderMediaContext,
        strokeWidthMarginPt: Float = 0f
    )
}

interface ImageRenderer {
    /** ImageElement 를 매체에 그린다. referenceKey 로 ImageBitmapCache 조회. */
    fun render(canvas: Canvas, element: ImageElement, mediaContext: RenderMediaContext)
}

interface BackgroundRenderer {
    /** Page 배경을 그린다. PageSettings.background 종류별 분기. */
    fun render(canvas: Canvas, pageSettings: PageSettings, mediaContext: RenderMediaContext)
}
```

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/rendering/TextRenderer.kt:TextRenderer` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/StrokeRenderer.kt:StrokeRenderer` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ShapeRenderer.kt:ShapeRenderer` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ImageRenderer.kt:ImageRenderer` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/BackgroundRenderer.kt:BackgroundRenderer` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/DefaultPageRenderer.kt:dispatchOverlayElement`

### 11.4 RenderMediaContext data class [목표 설계]

§3.2 참조.

```kotlin
data class RenderMediaContext(
    val target: RenderTarget,
    val dpi: Float,
    val dirtyRect: RectEMU? = null,
    val reservedColor: ColorSpaceHint = ColorSpaceHint.SRGB
)
```

### 11.5 RenderTarget enum [목표 설계]

§3.2 참조.

```kotlin
enum class RenderTarget { Screen, Pdf, Thumbnail }
```

### 11.6 RenderingException [목표 설계]

```kotlin
/**
 * Renderer 단계에서 발생하는 비복구 오류.
 * 예: orphan EphemeralPage (Domain invariant I-D3 위반 — 정상 상태에서는 발생 안 함).
 */
class RenderingException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
```

### 11.7 보조 데이터 타입 [목표 설계]

```kotlin
/** 색공간 hint. sRGB 만. */
enum class ColorSpaceHint { SRGB }

/** Page-local 좌표. EMU 단위. Domain Model Spec §3.13.2 정의. */
// data class PointEMU(val x: Long, val y: Long) — Domain Layer 정의

/** EMU 단위 사각형. Domain Model Spec §3.13.1 정의. */
// data class RectEMU(val left: Long, val top: Long, val right: Long, val bottom: Long) — Domain Layer 정의
```

### 11.8 PageViewport (data class) [목표 설계]

`renderViewport` 의 입력 — Page 와 그 page 의 원점 (content px 공간 안 page 좌상단, §3.4) 을 결합.

```kotlin
/**
 * 가시 영역 안 한 Page 의 렌더 명세.
 *
 * @property page 그릴 Page (PermanentPage / EphemeralPage)
 * @property pageOriginContentPx content 좌표계 (px, content 공간 — §8.5) 안 page 좌상단 (PointPx).
 *   x = 문서 최대 폭 중심축 정렬 ((W − w) / 2), y = 앞선 page 들의 누적 높이 (§3.4).
 *   RenderingPipeline 이 page 별 `canvas.translate(o.x, o.y)` 를 통해 page 좌표계 분리.
 *   단위는 dpi 기준 content px (zoom 무관 — content px → screen px 변환은 graphicsLayer §8.6 후속 합성).
 *   기본값이 없다 — 생성자마다 원점을 명시한다.
 */
data class PageViewport(
    val page: Page,
    val pageOriginContentPx: PointPx
)
```

PageViewport 의 산출 책임은 외부 (ViewportCalculator — `ViewportManagerImpl` 의 원점 단일 순회) 이며, Renderer 는 결과를 적용만 합니다. 원점 타입 `PointPx` 는 Domain Layer 의 px 좌표 값 타입([Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) §3.13)으로, `PageViewport` 는 Compose 타입에 의존하지 않습니다 — 매체 무관 파이프라인 인터페이스(§11.1)의 입력이라 Screen 밖의 Thumbnail 스택도 같은 데이터를 구성하며, 그 원점은 `PointPx.ORIGIN` 입니다 (§6.3).

### 11.9 ViewportCalculator / InputCoordinateResolver interface (ISP 분리) [계약]

화면 측 viewport 산출과 입력 좌표 변환은 **소비자 주 책임 기준**으로 두 interface 로 분리됩니다 (ISP — Interface Segregation Principle). 단일 구현체 `ViewportManagerImpl` 이 두 interface 를 모두 구현합니다.

**ISP 분리 근거 — 소비자 매트릭스 (실측)**:

| 소비자 | ViewportCalculator | InputCoordinateResolver |
|--------|:------------------:|:-----------------------:|
| EditorCanvas (렌더링 viewport 산출 + content size + 초기/점프 배치 + 재-clamp — 주 책임) | O (주) | O (부 — `pageOriginContentPx`, 도형 liveShape 프리뷰 owner 원점 주입 + 선택 도형/이미지 ephemeral 렌더 레이어 owner 원점 주입 + 커서 추종 트리거 키의 원점 세로 성분 / `pageLocalEmuToScreenPx`, element · 텍스트 컨텍스트 메뉴 anchor 정변환 + 스포이드 그림 provider 의 고를 영역 — §12.4 / `captureViewportAnchor`, 뷰포트 이탈 시점의 앵커 캡처 — §24.3) |
| EditorInputLayer (터치 좌표 변환 — 주 책임) | O (부 — `constrainTransform` 단독, pan/pinch cascade 매 step) | O (주 — 역·정변환 + element 재귀속의 old/new owner 원점 `pageOriginContentPx`) |
| InkPreviewLayer (진행 중 손글씨 stroke / ERASER 커서 프리뷰 — §18.1) | — | O (주 — `pageOriginContentPx` 직접 호출, 레이어 내부 해석) |

두 주 소비자 모두 자신의 주 책임 interface 외에 상대 interface 도 일부 사용합니다. EditorInputLayer 는 `constrainTransform` 하나만을 목적으로 `ViewportCalculator` 에 의존하며 (9 메서드 중 다른 메서드는 쓰지 않음), EditorCanvas 는 도형 liveShape 프리뷰와 선택 도형/이미지 ephemeral 렌더 레이어의 owner 원점 주입, 커서 추종 트리거 키의 세로 성분 산출에 `InputCoordinateResolver.pageOriginContentPx` 를, 컨텍스트 메뉴 anchor 배치와 스포이드 그림 provider 의 고를 영역 산출에 `pageLocalEmuToScreenPx` 를, 뷰포트 이탈 시점의 앵커 캡처에 `captureViewportAnchor` 를 사용합니다. **InkPreviewLayer 는 예외로 resolver 를 생성 인자로 직접 주입받아 레이어 안에서 owner 원점을 해석합니다** — 진행 중 stroke 의 per-point 갱신이 EditorCanvas 재구성을 유발하지 않게 하기 위한 배치이며, 산출원은 EditorCanvas 경로와 동일한 `pageOriginContentPx` 하나입니다 (SSoT 는 하나). 이 교차 의존은 ISP 순도를 완전히 만족시키지 않는 **수용된 긴장**입니다 — 구현체가 `ViewportManagerImpl` 단일이라 인터페이스 추가 분할의 LSP 대체 후보가 없고, 분할 시 DI 등록·양쪽 배선·테스트 fake 가 3중화되는 비용이 ISP 순도보다 크다고 판단해 분할하지 않습니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:pageOriginContentPx` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:pageLocalEmuToScreenPx` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:captureViewportAnchor`

#### 11.9.1 ViewportCalculator [계약]

EditorCanvas 가 주로 의존하는 viewport 산출 + cumulative content size 산출 + 초기/점프/추종 배치 transform 산출 + transform clamp (`constrainTransform` · `constrainTransformKeepingCenterAxis`) interface (9 메서드). `constrainTransform` 의 직접 호출자는 **둘**, 직접 호출 사이트는 **셋**입니다. **EditorInputLayer** 는 pan/pinch 제스처 매 step 의 `TransformState.zoom`/`pan` cascade 직후 1 곳에서 호출합니다. **EditorCanvas** 안의 직접 호출 사이트는 **2 곳**입니다.

1. **재-clamp write effect** — 문서·viewport 기하가 바뀌었을 때 이미 보유한 `transformState` 를 재-clamp 합니다. `LaunchedEffect(cumulativeContentHeightPx, cumulativeContentWidthPx, viewportSize)` (clamp 밴드 산출 입력 3-키 전집합, `transformState` 자신은 키가 아니다 — 제스처·center·pageJump write 재발화 차단). 세로 clamp 밴드와 그 퇴화 수렴 값은 cumulative 높이에서만 파생하므로 첫 page 높이는 이 키 집합에 들지 않습니다. 문서 축소나 viewport 리사이즈로 기존 transform 이 새 clamp 밴드 밖으로 벗어난 stale 상태를, 사용자의 다음 제스처 없이도 그 프레임 안에서 정정합니다.

   **중심축 보존 보정** — 문서 최대 폭 W 가 바뀌면 다른 page 들의 원점 X 도 함께 움직입니다(§3.4). 그래서 이 effect 는 발화마다 직전 발화의 `(문서 식별자, dpi, 최대 폭)` 기준을 보관해 두고, 다음 네 조건이 **모두** 참일 때만 `constrainTransformKeepingCenterAxis` 로 offsetX 에 부호 있는 반-차 `(W′ − W) / 2` 를 더한 뒤 clamp 합니다 — 그 밖의 발화는 `constrainTransform` 을 그대로 직접 호출합니다.

   - 사용자 변형 래치가 서 있음 (pan·pinch·페이지 점프·커서 추종·되돌림 노출이 뷰포트를 옮긴 뒤)
   - 직전 기준과 같은 문서
   - 직전 기준과 같은 dpi
   - 최대 폭이 직전 기준과 다름

   보정량은 원점 X 와 같은 반-차 식(§3.4)이라 편집하지 않은 page 들이 화면에서 가로로 움직이지 않으며, Undo·Redo 로 폭이 되돌아가면 같은 규칙이 반대 부호로 적용됩니다. 보정을 clamp **이전**에 더하므로, 새 문서 폭이 가시 폭보다 작아져 clamp 가 가로 중앙으로 수렴시키는 구간과 폭이 줄어 새 clamp 범위가 offsetX 를 묶는 구간에서는 clamp 결과가 보정값을 흡수합니다.

   래치가 서지 않은 구간은 초기 center write(아래 2 항)가 새 폭 기준 초기 배치(fit 배율과 목표점)를 절대값으로 다시 쓰므로 보정하지 않습니다 — 두 writer 의 발화 조건이 서로소라, 어느 effect 가 먼저 실행되든 보정은 한 번만 적용됩니다. 문서가 바뀌면 기준을 새 문서의 현재 폭으로 다시 채우므로, 문서 전환 프레임은 보정하지 않고 그 문서 안의 첫 폭 변화부터 보정합니다. 이 effect 는 **키 변화로 재시작하는 뷰포트 writer effect 중 첫 선언**입니다(재-clamp → 페이지 점프 → 커서 추종 → 되돌림 노출) — 뒤이어 선언된 세 effect 는 세로 성분만 쓰고 `transformState` 를 fresh read 하므로, 같은 프레임에서 먼저 반영된 보정 offsetX 를 보존합니다. 보정의 정확성은 이 선언 순서를 전제합니다. 초기 center write 는 캔버스 수명 동안 한 번 시작되어 입력 변화를 수집하는 effect 로 이보다 앞에 선언되지만 이 순서 밖이며, 발화 조건이 보정과 서로소라 순서가 결과를 가르지 않습니다.
2. **초기 center write** (§12.1) — `computeInitialTransform` 에 **ime inset 이전 측정 높이**(basis)와 진입 뷰포트 앵커(§24 — 없으면 null)를 넘겨 배율·목표점 offset 을 산출한 뒤, 그 결과를 **유효 viewport**(ime 축소가 반영된 높이)로 `constrainTransform` 에 1 회 통과시켜 내부 clamp 밴드까지 유효 높이에 맞춥니다 (아래 `computeInitialTransform` 의 "두 공간 규칙"). 두 높이가 같은 프레임(ime 축소량 0)에서 이 합성은 항등 연산입니다.

그 밖의 경로 — 페이지 점프·커서 추종(§16·§20) — 는 `computePageJumpTransform` / `computeBringIntoViewTransform` 을 통해 `constrainTransform` 을 간접 경유합니다.

viewport 리사이즈의 원천에는 분할 화면 진입·회전뿐 아니라 **소프트 키보드 표출로 인한 캔버스 축소**도 포함됩니다 — 호스트 조립층이 ime inset 을 소비해 캔버스 측정 높이 자체가 줄어들며(§20.1), 그 프레임의 재-clamp 는 `viewportSize` 변화로 발화합니다. **초기 center 의 배율·중앙 offset 산식은 이 리사이즈에 반응하지 않습니다** — 그 basis 높이가 ime inset 이전 측정 높이로 고정되어 있어(위 2 항), 재-clamp 만 이 리사이즈에 반응합니다. 별도 ViewModel 이 transform 을 보유하지 않습니다.

```kotlin
interface ViewportCalculator {

    /**
     * 가시 영역 안 page 들의 PageViewport list.
     * 각 PageViewport 에 페이지 원점 pageOriginContentPx (content px 공간 안 page 좌상단 —
     * 가로 문서 최대 폭 중심축 정렬 · 세로 누적 page top, §3.4) 포함. 가시 판정은 세로 교차만 쓴다.
     *
     * @param document 렌더링 대상 Document.
     * @param scrollOffsetY viewport 의 content space top Y (pixel). 호출자는 transformState.offsetY 전달.
     * @param transformState 현재 transform 상태.
     * @param viewportSize viewport 의 pixel 크기 — 0 이면 빈 list 반환.
     * @param dpi 매체 dpi (page dimension pixel 환산 + culling 정합 source).
     * @return 가시 영역 안 PageViewport list.
     */
    fun getPageViewports(
        document: Document,
        scrollOffsetY: Float,
        transformState: TransformState,
        viewportSize: IntSize,
        dpi: Float
    ): List<PageViewport>

    /**
     * Document / viewportSize / transform 변경 시 transform 의 한계 (zoom 최소·최대 / pan 한계) 적용.
     * 화면 측 transform 은 본 메서드의 결과만 신뢰한다 (clamp 단일 진실 공급원).
     * offset clamp 는 content space (§8.5) 에서 작동하며, 가역 변환 (§8.6) 과 동일 content 공간 위에 있다.
     * 직접 호출자는 둘, 직접 호출 사이트는 셋이다 — EditorInputLayer (pan/pinch cascade
     * 직후 1 곳) 와 EditorCanvas (2 곳). EditorCanvas 의 두 사이트는 재-clamp write effect
     * (문서·viewport 기하 변화 3-키 트리거, `transformState` 는 키가 아니다 — 중심축 보존
     * 보정 조건이 참인 발화는 constrainTransformKeepingCenterAxis 를 대신 경유한다) 와 초기
     * center write (computeInitialTransform 결과를 유효 viewport 로 1 회 통과시키는 clamp
     * 합성) 이다. 페이지 점프·커서 추종·중심축 보존 보정은 computePageJumpTransform /
     * computeBringIntoViewTransform / constrainTransformKeepingCenterAxis 를 통해 간접 경유한다.
     *
     * @param document 렌더링 대상 Document.
     * @param transformState clamp 대상 TransformState.
     * @param viewportSize viewport 의 pixel 크기 — 0 이면 transformState 그대로 반환.
     * @param dpi 매체 dpi.
     * @return clamp 후의 TransformState.
     */
    fun constrainTransform(
        document: Document,
        transformState: TransformState,
        viewportSize: IntSize,
        dpi: Float
    ): TransformState

    /**
     * Document.pages 의 cumulative content height (px, dpi 기준, content 공간 — zoom 무관).
     * 반환값은 원값이며 content 좌표 공간 extent 의 정본이다. 노드 치수는 이 값을
     * §21 ⑧ 의 예산으로 절사한 파생값이다 (§6.1).
     *
     * @param document 누적 산출 대상 Document.
     * @param dpi 매체 dpi.
     * @return cumulative content height (px). 빈 pages 는 0f.
     */
    fun computeCumulativeContentHeightPx(document: Document, dpi: Float): Float

    /**
     * Document.pages 의 max width 를 산출하여 cumulative content width (px) 를 환산한다.
     * Vertical scrolling 모델에서 가장 넓은 page 가 canvas width 를 결정한다 (max 정책).
     * page 마다 pageSize 가 다를 수 있음을 전제한 정책이다 — 첫 page 폭이 아니라 전 page 의
     * max 이며, 초기 fit (computeInitialTransform) 의 폭 입력도 이 값이고 높이 입력은 첫 page
     * 높이 (computeFirstPageContentHeightPx) 다 (§21). 이 값이 페이지 원점 X 의 중심축 폭
     * W 다 — 원점 X = (W − w) / 2 (§3.4). 반환값은 원값 — 노드 치수 예산 절사는 소비측
     * 파생이다 (§21 ⑧).
     *
     * @param document 누적 산출 대상 Document.
     * @param dpi 매체 dpi.
     * @return cumulative content width (px). 빈 pages 는 0f.
     */
    fun computeCumulativeContentWidthPx(document: Document, dpi: Float): Float

    /**
     * Document 의 첫 (단일) Page height (px). fit-whole 초기 scale + 첫 페이지 anchor 배치의
     * 대상 높이이며, cumulative 전체 높이(computeCumulativeContentHeightPx)와 의미상 구분되는
     * 1급 개념이다 (fit 과 첫 페이지 anchor 는 첫 page 높이를, pan/padding/culling 과 clamp 의
     * 세로 수렴은 cumulative 높이를 사용). 반환값은 원값 — 노드 치수 예산 절사는 소비측
     * 파생이다 (§21 ⑧).
     *
     * @param document 산출 대상 Document.
     * @param dpi 매체 dpi.
     * @return 첫 페이지 height (px). 빈 pages 는 0f.
     */
    fun computeFirstPageContentHeightPx(document: Document, dpi: Float): Float

    /**
     * fit-whole 배율 초기 배치 TransformState 산출 — 목표점은 뷰포트 앵커 지점, 앵커가 없으면
     * 첫 페이지 중앙이다 (얇은 위임 — TransformState.centered 로 양축 중앙 배치를 산출하고,
     * anchor 가 있으면 그 목표점만 앵커 지점으로 바꾼 뒤 constrainTransform 으로 clamp).
     * viewportSize width/height <= 0 이거나 contentWidthPx <= 0 이면 TransformState.IDENTITY 반환.
     *
     * 목표점 규칙: 배율은 anchor 유무와 무관하게 항상 fit-whole(TransformState.computeFitScale)
     * 이다. anchor 가 null 이면 목표점은 첫 페이지 중앙(TransformState.centered). anchor 가 있으면
     * 해상된 페이지의 anchor.point(페이지 사각형 밖이면 그 사각형으로 clamp) — 가로는
     * `앵커 content X − Px`, 세로는 TransformState.pageVerticalCenterOffsetY(pageTopPx = 앵커
     * content Y, pageHeightPx = 0f) 로 목표점 = pivot 원리를 앵커 지점에 적용한다. 페이지 해상
     * 순서는 ① anchor.pageId ② 없으면 anchor.pageIndex 를 [0, pages.lastIndex] 로 clamp 한
     * 순번이며, 페이지가 하나라도 있는 문서에서 앵커는 언제나 어떤 페이지로 해상된다 — 손상되었거나
     * 다른 문서에서 온 anchor 에도 예외를 던지지 않는다 (§24.4).
     *
     * 두 공간 규칙: 본 메서드에 전달되는 [viewportSize] 세로 성분은 **ime inset 이전 측정
     * 높이**입니다 — 소프트 키보드 표출로 캔버스가 축소돼도 배율·초기 배치는 재산출되지
     * 않습니다. 나머지 모든 소비처(재-clamp·컬링·현재 page 파생·추종 여백 분모)는 축소된
     * 유효 높이를 그대로 씁니다. 호출자(EditorCanvas 의 초기 center write — §11.9.1 도입부
     * 2 항)는 본 메서드 결과를 유효 viewport 로 한 번 더 [constrainTransform] 에 통과시켜
     * 내부 clamp 밴드도 유효 높이로 맞춥니다 — 그 합성 없이는 IME 표출 중 첫 측정 프레임에서 유효 밴드
     * 밖으로 commit 될 수 있습니다.
     *
     * @param document 초기 배치 대상 Document.
     * @param viewportSize viewport 의 pixel 크기. 세로 성분은 ime inset 이전 측정 높이(위 "두 공간 규칙").
     * @param dpi 매체 dpi.
     * @param anchor 목표점을 대신할 뷰포트 앵커 (§24). null 이면 첫 페이지 중앙.
     * @return fit-whole 배율 + (양축 중앙 또는 앵커 지점) 적용 + clamp 통과한 TransformState.
     */
    fun computeInitialTransform(
        document: Document,
        viewportSize: IntSize,
        dpi: Float,
        anchor: ViewportAnchor? = null
    ): TransformState

    /**
     * 대상 page 를 viewport 세로 중앙에 배치하는 TransformState 산출 (얇은 위임 —
     * TransformState.pageVerticalCenterOffsetY 로 offsetY 산출 후 constrainTransform 으로 clamp,
     * §16.1). pageTop 은 대상 page 원점의 세로 성분이며 가로 성분은 쓰지 않는다 —
     * offsetX·scale 은 currentTransform 값을 보존한다 (폭이 다른 page 로의 점프도 가로 위치를
     * 옮기지 않는다). viewportSize 퇴화 또는 targetPageId 미발견은 currentTransform 그대로
     * 반환한다 (no-op).
     *
     * @param document 대상 Document.
     * @param targetPageId 점프 대상 PageId.
     * @param currentTransform 점프 전 TransformState (offsetX·scale 보존 대상).
     * @param viewportSize viewport pixel 크기 — 0 이면 currentTransform 그대로 반환.
     * @param dpi 매체 dpi.
     * @return 대상 page 세로 중앙 배치 + clamp 통과한 TransformState.
     */
    fun computePageJumpTransform(
        document: Document,
        targetPageId: PageId,
        currentTransform: TransformState,
        viewportSize: IntSize,
        dpi: Float
    ): TransformState

    /**
     * page-local EMU 밴드 (caret 등) 를 viewport 세로 여백 밴드 (§20.2·§20.6) 안으로 최소
     * 이동으로 들여오는 TransformState 산출 (얇은 위임 — TransformState.bringBandIntoViewOffsetY
     * 로 offsetY 를 산출한 뒤 constrainTransform 으로 clamp, §20.3). 밴드의 content Y 는 page
     * 원점의 세로 성분으로 옮기며, offsetX·scale 은 currentTransform 값을 보존한다 (가로 위치
     * 보존). no-op 은 3갈래다 — viewportSize 퇴화 / pageId 미발견 /
     * 밴드가 이미 여백 밴드 안 (§20.3). 정렬 산식은 scale 의존이며 세로 중앙 배치(§16.1)와
     * 원리가 다르다.
     *
     * @param document 대상 Document.
     * @param pageId 밴드가 속한 PageId.
     * @param rectPageLocal 밴드 (owner page-local EMU — top·bottom 만 사용).
     * @param currentTransform 이동 전 TransformState (offsetX·scale 보존 대상).
     * @param viewportSize viewport 의 pixel 크기 — 0 이면 currentTransform 그대로 반환.
     * @param dpi 매체 dpi (밴드 EMU → pixel 환산 + clamp boundary 정합 source).
     * @return 밴드 최소 이동 배치 + clamp 통과한 TransformState.
     */
    fun computeBringIntoViewTransform(
        document: Document,
        pageId: PageId,
        rectPageLocal: RectEMU,
        currentTransform: TransformState,
        viewportSize: IntSize,
        dpi: Float
    ): TransformState

    /**
     * 문서 최대 폭이 바뀐 확대 상태에서 가로 중심축을 고정한 채 clamp 를 재적용한다 (얇은 위임).
     * offsetX 에 부호 있는 반-차 (새 최대 폭 − previousContentWidthPx) / 2 — 원점 X 와 같은 식
     * (§3.4) — 를 더한 뒤 constrainTransform 을 그대로 통과시킨다. 새 최대 폭은 본 메서드가
     * computeCumulativeContentWidthPx 로 스스로 산출한다 (폭의 권위는 그 메서드 하나).
     * 호출 여부 (사용자 변형 래치 · 같은 문서 · 같은 dpi · 폭 변화) 는 호출자 (EditorCanvas 재-clamp
     * write effect, 위 1 항) 가 정하며 본 메서드 자신은 무조건 보정한다.
     *
     * @param document 렌더링 대상 Document (새 최대 폭 산출 source).
     * @param transformState 보정 + clamp 대상 TransformState.
     * @param previousContentWidthPx 폭 변화 직전의 문서 최대 폭 (px).
     * @param viewportSize viewport 의 pixel 크기 — 0 이면 transformState 그대로 반환 (constrainTransform 과 동형).
     * @param dpi 매체 dpi.
     * @return 중심축 보정 + clamp 통과한 TransformState.
     */
    fun constrainTransformKeepingCenterAxis(
        document: Document,
        transformState: TransformState,
        previousContentWidthPx: Float,
        viewportSize: IntSize,
        dpi: Float
    ): TransformState
}
```

`getPageViewports` 가 운반하는 원점과 `InputCoordinateResolver.pageOriginContentPx` (§11.9.2) 는 `ViewportManagerImpl` 안의 같은 원점 순회에서 같은 가산 순서로 나오므로 비트 단위로 같습니다 (구조 보장 — §20.5). `computeCumulativeContentHeightPx` 는 원점이 아니라 총 높이이며, 같은 순차 가산이라 마지막 page 원점 Y 에 그 page 높이를 더한 값과 일치합니다 (DRY / SSoT).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportCalculator.kt:ViewportCalculator` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportCalculator.kt:computeInitialTransform` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportCalculator.kt:constrainTransformKeepingCenterAxis` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:ContentWidthReclampDecision`

#### 11.9.2 InputCoordinateResolver (7 이름 · 8 선언) [목표 설계]

EditorInputLayer 가 의존하는 screen px -> page-local EMU 역변환 interface. 본 역변환은 §8.6 가역 변환의 역방향 (`TransformState.screenToContent`) + `CoordinateSystem.pixelToEMU` 의 단일 함수 합성이다 (§8.5.1).

```kotlin
interface InputCoordinateResolver {

    /**
     * Compose Canvas screen-space pixel 좌표를 PageLocalHit (대상 PageId + page-local PointEMU) 로 변환한다.
     *
     * 변환 흐름 (§8.5.1 단일 함수 합성 — §8.6 가역 변환의 역방향):
     * 1. transformStateProvider invoke -> TransformState.screenToContent (center-pivot pivot
     *    (Px, Py) 공급, §8.6 INV-D) 로 screen px -> content px 환산.
     * 2. 페이지 원점 단일 순회로 hit page 검색 (content 공간 — 세로 밴드 소속만 판정. page 는
     *    가로로 자기 원점 X 부터 자기 폭만큼 놓이므로 가로 좌표는 page 판정에 쓰지 않는다).
     * 3. Page-local 좌표 산출 — 세로는 원점 Y 평행 이동 (px 공간에서 감산).
     * 4. CoordinateSystem.pixelToEMU 로 page-local pixel -> EMU 환산 (§8.4 역방향). 가로는 EMU 화
     *    뒤 원점 X 의 EMU 값을 감산한다: x = pixelToEMU(unzoomedX) − pixelToEMU(origin.x).
     * 5. Page width/height 안으로 clamp (좁은 page 좌·우 회색의 점은 그 page 의 좌·우 경계로 접힌다).
     *
     * @param document 대상 Document.
     * @param contentX pointer event X 좌표 (px, screen space).
     * @param contentY pointer event Y 좌표 (px, screen space).
     * @param dpi 매체 dpi.
     * @param transformStateProvider TransformState 를 제공하는 lambda. 매 호출 fresh read 보장.
     * @param transformOriginScreenXProvider center-pivot screen point Px (= viewport.w/2) provider.
     *        screenToContent 의 pivot 으로 전달 (default { 0f } = origin=0 역변환과 동치 — 테스트/IDENTITY).
     * @param transformOriginScreenYProvider center-pivot screen point Py (= viewport.h/2) provider.
     * @return PageLocalHit or null (cumulative content 영역 밖).
     */
    fun contentPixelToPageLocalEMU(
        document: Document,
        contentX: Float,
        contentY: Float,
        dpi: Float,
        transformStateProvider: () -> TransformState = { TransformState.IDENTITY },
        transformOriginScreenXProvider: () -> Float = { 0f },
        transformOriginScreenYProvider: () -> Float = { 0f }
    ): PageLocalHit?
}
```

`screenToContent` 는 center-pivot pivot `(Px, Py)` 를 forward 와 공유하므로 (§8.6 INV-D), 정변환과 동일 `TransformState` 인스턴스의 정/역이며 round-trip 가역성 (INV-E) 이 성립합니다. 위 시그니처의 단일 함수 합성은 transformStateProvider 에서 읽은 `scale` / `offset` 과 center-pivot screen point `(Px, Py)` 를 정·역이 동일하게 소비합니다.

선언 전량은 일곱 이름 여덟 선언이다 — 역변환 `contentPixelToPageLocalEMU` / `contentPixelToContentGlobalEMU` / `contentPixelToOwnerPageLocalEMU`, 정변환 `pageLocalToContentGlobalEMU` / `pageLocalEmuToScreenPx`(`elementId` 키 · `pageId` 키 두 overload), 페이지 원점 `pageOriginContentPx`, 그리고 뷰포트 앵커 캡처 `captureViewportAnchor`. 위 코드 블록은 그중 대표 역변환 하나만 발췌한 것이다.

**뷰포트 앵커 캡처** — `captureViewportAnchor(document, transformState, viewportSize, dpi): ViewportAnchor?` 는 viewport 중앙이 가리키는 문서 지점을 뷰포트 앵커(§24)로 캡처합니다. 새 역변환 산식이 아니라 `contentPixelToPageLocalEMU` 를 화면 중앙 pivot(`ViewportPivot.center(viewportSize)`)으로 호출하는 얇은 합성이며 — pivot 좌표를 pointer 좌표로도, 아래 center-pivot provider 로도 그대로 넘깁니다 — 그래서 캡처 점도 5단계의 page 사각형 clamp 를 그대로 받습니다. 결과 계약(null 갈래 · 순번 산출)은 §24.2 가 규정합니다.

**페이지 원점 조회** — `pageOriginContentPx(document, pageId, dpi): PointPx?` 는 대상 page 의 원점(§3.4 — x 는 문서 최대 폭 중심축 정렬, y 는 앞 page 높이 누적)을 반환하며, page 미발견이면 `null` 입니다. 전체 `Document.pages` 순회 기반이라 **비가시 page 에도 유효**합니다 — 가시 page 한정인 `PageViewport` 와 다르며, 비가시 owner 를 해결해야 하는 소비자(진행 중 프리뷰 owner 원점 §18.1 · 커서 추종 목표 밴드 §20.5 · element 재귀속)는 이 조회를 씁니다. 가로 위치를 보존하는 소비자(페이지 점프 §16.1 · 커서 추종 §20.3 · 그 트리거 키 §20.1)는 세로 성분만 취합니다.

**원점 항의 가감 규약** — 각 축은 자기 절삭 순서를 유지하고 원점 항만 더하거나 뺍니다. 가로 원점 항은 EMU 공간에서는 `pixelToEMU(origin.x)` 한 값, px 공간에서는 `origin.x` 입니다.

| 변환 | 가로 (X) | 세로 (Y) |
|---|---|---|
| `contentPixelToPageLocalEMU` (역) | `pixelToEMU(unzoomedX) − pixelToEMU(origin.x)` 뒤 page 폭 clamp | `pixelToEMU(unzoomedY − origin.y)` 뒤 page 높이 clamp |
| `pageLocalEmuToScreenPx` (정) | `emuToPixel(x) + origin.x` → `contentToScreen` | `emuToPixel(y) + origin.y` → `contentToScreen` |
| `contentPixelToOwnerPageLocalEMU` (역, owner 기준 · clamp 없음) | `global.x − pixelToEMU(origin.x)` | `global.y − pixelToEMU(origin.y)` |
| `pageLocalToContentGlobalEMU` (정) | `x + pixelToEMU(origin.x)` | `pixelToEMU(emuToPixel(y) + origin.y)` |

귀결: ① 폭이 모두 같은 문서는 `origin.x = 0`, `pixelToEMU(0) = 0` 이라 네 변환의 가로 원점 항이 정확히 소거되고, page-local X 와 content-global X 가 비트 단위로 같습니다. ② `contentPixelToPageLocalEMU` 와 `contentPixelToOwnerPageLocalEMU` 는 pointer 가 owner page 안일 때 **가로 성분이 정확히 같습니다**(같은 convert-then-subtract 순서). 세로 성분은 두 변환의 절삭 순서가 달라(subtract-then-convert 대 convert-then-subtract) 정확 등호가 아니며, float32 정밀도상 page top 이 클수록 차가 커져 수 EMU 에 이릅니다 — hit 판정 반경에 비해 무시할 크기라 판정에는 무해합니다. ③ `pageLocalToContentGlobalEMU` 의 가로는 `contentPixelToOwnerPageLocalEMU` 가로의 정확한 역입니다 — 가로를 세로와 같은 px 왕복 형태로 쓰면 `pixelToEMU(emuToPixel(x))` 절삭 왕복이 끼어 ① 이 깨지므로 EMU 가산 한 단계로 둡니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:pageOriginContentPx` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:captureViewportAnchor` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportManager.kt:contentPixelToPageLocalEMU` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportManager.kt:contentPixelToOwnerPageLocalEMU` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportManager.kt:pageLocalToContentGlobalEMU`

**null 계약의 분리** — 역변환 세 개의 null 은 뜻이 다르다. `contentPixelToPageLocalEMU` 는 band 판정이라 문서 세로 누적 범위 밖(첫 page 위 · 마지막 page 아래)이면 null 이고, 이 null 이 "포인터가 문서 밖인가" 의 판정원이다(hit 해상의 페이지 hit · 페이지 밖 tap · 첫 선택 · 그리기 시작 게이트 · 지우개 · 이동 중 페이지 전환의 band). 연속 역변환 `contentPixelToContentGlobalEMU` · `contentPixelToOwnerPageLocalEMU` 는 문서 밖에서도 좌표(음수 Y · 문서 높이 이상 Y)를 내며, null 은 빈 문서와(owner 기준 변환은) owner page 미발견뿐이다 — element 조작 · 그리기 · 선택 핸들 판정이 문서 밖에서도 이어지게 하는 계약이다([Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §30 · [ADR-0172](/Docs/Decisions/ADR-0172-문서위아래밖포인터의연속좌표와선택핸들도달성)).

page-local 사상 5단계의 사각형 clamp 산출점은 인터페이스 선언이 아닌 동반 helper(`app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:clampTo` — `PointEMU.clampTo(RectEMU)`, 축별 닫힌 구간 clamp) 하나이며, 그리기 어댑터의 owner 사각형 clamp 가 같은 helper 를 소비한다 — 어댑터의 산식 복제 금지.

**center-pivot screen point provider**: `transformOriginScreenXProvider` / `transformOriginScreenYProvider` 는 `ViewportPivot.center(viewportSize) = (w/2, h/2)` (presentation SSoT) 를 `screenToContent` 의 pivot `(Px, Py)` 로 전달합니다. default `{ 0f }` 는 origin=0 (pivot-naive) 역변환과 동치입니다 (테스트 / IDENTITY 경로). center-pivot 모델 (INV-D) 에서 provider 는 forward graphicsLayer 가 인코딩하는 center-pivot `(Px, Py)` 와 동일 값을 공급하므로 **활성 유지가 필수**입니다 — 폐기하면 forward (center-pivot) 와 inverse (origin=0) 의 pivot 불일치로 round-trip 이 깨지고 collapse 회귀가 발생하므로, provider 시그니처는 동결합니다.

#### 11.9.3 PageLocalHit (data class) [목표 설계]

`InputCoordinateResolver.contentPixelToPageLocalEMU` 의 반환 타입. `InputCoordinateResolver` 와 동반 정의됩니다.

```kotlin
/**
 * screen px -> page-local EMU 변환 결과.
 *
 * @property pageId hit page 의 PageId.
 * @property point page-local PointEMU 좌표 (page 좌상단 = (0, 0) 기준, 0 이상의 Long).
 */
data class PageLocalHit(
    val pageId: PageId,
    val point: PointEMU
)
```

#### 11.9.4 ViewportManagerImpl (구현체) [목표 설계]

단일 구현체가 `ViewportCalculator` 와 `InputCoordinateResolver` 를 모두 구현합니다. 페이지 원점의 **유일한 누적 순회** 하나를 내부에 두어 가시 page 산출(`getPageViewports`)·입력 역변환의 page 판정(`contentPixelToPageLocalEMU`)·원점 조회(`pageOriginContentPx`)가 공유하고, 나머지 원점 소비 경로(정변환 두 종 · owner 기준 역변환 · 페이지 점프 · 커서 추종 · 초기 배치의 뷰포트 앵커 해상)는 원점 조회를 경유하고, 뷰포트 앵커 캡처는 입력 역변환을 경유합니다 — 원점을 누적하는 다른 루프는 없으며 캐시도 두지 않습니다 (DRY / SSoT). 앵커 해상과 정변환 `pageLocalEmuToScreenPx`(`pageId` 키)는 page-local EMU → content px 산출(스칼라 변환 뒤 원점 가산)을 구현체 안의 단일 private 산출점으로 공유해 같은 연산 순서를 냅니다. 문서 최대 폭 W 는 순회 밖에서 호출당 1 회 산출하고, 원점 X 와 최대 폭 변화 시 중심축 이동량(§11.9.1 1 항)은 같은 부호 있는 반-차 식 하나를 공유합니다.

```kotlin
class ViewportManagerImpl : ViewportCalculator, InputCoordinateResolver {
    // ViewportCalculator 9 메서드 + InputCoordinateResolver 8 선언(7 이름) 구현
}
```

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportManager.kt:ViewportManagerImpl`

---

### 11.10 Inbound — 제공하는 API [계약]

§11.1~§11.3·§11.9 의 public API 를 계약 요약으로 정리합니다.

| API | 계약 요약 | 코드 대응 |
|---|---|---|
| `RenderingPipeline.renderPage(canvas, document, page, mediaContext)` | 매체 무관 단일 Page 렌더 진입점 (§3) | `app/src/main/java/com/starpiece/docunote/presentation/rendering/RenderingPipeline.kt:renderPage` |
| `RenderingPipeline.renderDocument(document, mediaContext, onPageBegin, onPageEnd)` | Document 전체 페이지 순회 렌더 (PDF Export 등) | `app/src/main/java/com/starpiece/docunote/presentation/rendering/RenderingPipeline.kt:renderDocument` |
| `RenderingPipeline.renderViewport(canvas, document, viewportPages, mediaContext, skipElementIds)` | 가시 영역 페이지만 렌더 (Screen 매체 최적화, §3.4) | `app/src/main/java/com/starpiece/docunote/presentation/rendering/RenderingPipeline.kt:renderViewport` |
| `RenderingPipeline.invalidateAllCaches()` | Paint pool / Typeface cache / Bitmap cache 전체 무효화 (§9) | `app/src/main/java/com/starpiece/docunote/presentation/rendering/RenderingPipeline.kt:invalidateAllCaches` |
| `PageRenderer.render(canvas, document, page, mediaContext, skipElementIds)` | 한 Page 의 합성 (Background → TextFlow → overlays, 내부 위임 인터페이스, §3.3) | `app/src/main/java/com/starpiece/docunote/presentation/rendering/PageRenderer.kt:render` |
| `TextRenderer.renderParagraph(...)` | Paragraph 의 visibleLines 구간 렌더 (§5.1) | `app/src/main/java/com/starpiece/docunote/presentation/rendering/TextRenderer.kt:renderParagraph` |
| `StrokeRenderer.render(canvas, element, mediaContext)` | StrokeElement 렌더 (§5.2) | `app/src/main/java/com/starpiece/docunote/presentation/rendering/StrokeRenderer.kt:render` |
| `ShapeRenderer.render(canvas, element, mediaContext, strokeWidthMarginPt = 0f)` | ShapeElement 렌더 (§5.3) — 선 폭 여유는 선 두께에만 더하고 경로 · 화살촉 길이 · dash 간격은 원본 선 폭으로 산출 (§5.3 · §23.4) | `app/src/main/java/com/starpiece/docunote/presentation/rendering/ShapeRenderer.kt:render` |
| `ImageRenderer.render(canvas, element, mediaContext)` | ImageElement 렌더 (§5.4) | `app/src/main/java/com/starpiece/docunote/presentation/rendering/ImageRenderer.kt:render` |
| `BackgroundRenderer.render(canvas, pageSettings, mediaContext)` | Page 배경 렌더 (§5.5) | `app/src/main/java/com/starpiece/docunote/presentation/rendering/BackgroundRenderer.kt:render` |
| `ViewportCalculator` 9 메서드 (`getPageViewports` / `constrainTransform` / `computeCumulativeContentHeightPx` / `computeCumulativeContentWidthPx` / `computeFirstPageContentHeightPx` / `computeInitialTransform` / `computePageJumpTransform` / `computeBringIntoViewTransform` / `constrainTransformKeepingCenterAxis`) | viewport 산출(가시 page 와 그 페이지 원점) + transform clamp(최대 폭 변화 시 중심축 보존 보정 포함) + 배치 transform 산출 (초기·점프·추종, §11.9.1·§16.1·§20.3 — 초기 배치는 뷰포트 앵커를 목표점 선택 입력으로 받는다, §24.4) | `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportCalculator.kt:ViewportCalculator` |
| `InputCoordinateResolver.contentPixelToPageLocalEMU(...)` | screen px → page-local EMU 입력 역변환 (§11.9.2) | `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:contentPixelToPageLocalEMU` |
| `InputCoordinateResolver.pageLocalEmuToScreenPx(document, pageId, anchor, dpi, …)` — `elementId` 키 overload 포함 2 선언 | page-local EMU anchor → viewport-local px 정변환 — element 핸들·컨텍스트 메뉴 anchor 배치의 유일 산출원 (§11.9.2) | `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:pageLocalEmuToScreenPx` |
| `InputCoordinateResolver.captureViewportAnchor(document, transformState, viewportSize, dpi)` | viewport 중앙이 가리키는 문서 지점을 `ViewportAnchor` 로 캡처(측정 전 · 빈 문서 · 누적 콘텐츠 세로 범위 밖이면 `null`) — 재열기 뷰포트 복원의 저장 단위 산출원 (§11.9.2·§24.2) | `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:captureViewportAnchor` |
| `InputCoordinateResolver.pageOriginContentPx(document, pageId, dpi)` | page 의 페이지 원점(content px `PointPx` — 가로 문서 최대 폭 중심축 정렬 · 세로 누적, 비가시 page 포함, 미발견 `null`) 산출 — 진행 중 프리뷰 owner 원점의 유일 산출원이자 커서 추종 목표 밴드의 pageTop(세로 성분) 산출원 (§11.9.2·§18.1·§20.5) | `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:pageOriginContentPx` |

`InputCoordinateResolver` 의 나머지 메서드는 §11.9.2 를 참조합니다.

Renderer 가 의존하는 API (Outbound) 는 §2.4 입니다.

---

## 12. 외부 컴포넌트 협력 [목표 설계]

### 12.1 ViewModel / Compose [계약]

ViewModel 은 도메인 state (`StateFlow<Document>` 등) 를 보유합니다. `TransformState` (scroll / zoom / pan) 는 ViewModel 이 보유하지 않고 **EditorCanvas Composable 이 `remember { mutableStateOf(TransformState.IDENTITY) }` 로 보유하는 UI-only state** 입니다 (State Hoisting — UI 모드 상태가 Domain 에 침투하지 않음). EditorCanvas 는 ViewModel 의 도메인 state 를 collect 하고 자신이 보유한 `TransformState` 를 결합하여 ViewportCalculator + RenderingPipeline 을 호출합니다. 코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas`

**호출 패턴 (의사코드)**: §6.1 의 합성 모델 (outer Box → inner Box graphicsLayer → content Canvas + sub-Box) 참조.

```kotlin
@Composable
fun EditorCanvas(
    document: Document,                       // ViewModel 의 StateFlow<Document> 를 호출 측에서 collect 후 전달
    viewportCalculator: ViewportCalculator,
    renderingPipeline: RenderingPipeline,
    modifier: Modifier = Modifier,
    pageJumpRequest: PageId? = null,           // 하향 — 페이지 전환 단발 요청 (null = 요청 없음, §16.3)
    onPageJumpHandled: () -> Unit = {},        // 상향 — 요청 소비 통지
    onCurrentPageChanged: (PageId) -> Unit = {}, // 상향 — 파생 currentPage 변화 통지 (§16.2)
    imeSessionActive: Boolean = true,          // 하향 — IME 세션 활성 축, caret 게이트 입력 ([Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §18.8)
    onTapOutsidePage: () -> Unit = {},         // 상향 — 페이지 사각형 밖 tap 통지 ([Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §18.8·§24.5)
    composingRange: Selection? = null,         // 하향 — 조합 중인 글자의 모델 범위, 조합 구간 표지 입력 (null = 표지 없음, [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §32)
    restoreAnchor: ViewportAnchor? = null,     // 하향 — 초기 배치 목표점 (재열기 뷰포트 복원, null = 첫 페이지 중앙, §24)
    onViewportAnchorCaptured: (ViewportAnchor?) -> Unit = {}, // 상향 — 이탈 캡처 판정 통지 (non-null = 기록, null = 지움, 유지는 미호출, §24.3)
    onDocumentColorSnapshotProviderChanged: ((() -> DocumentColorSnapshot?)?) -> Unit = {}, // 상향 — 스포이드 그림 provider 등록 통지 (진입 provider · 이탈 null, §12.4)
) {
    // TransformState 는 Composable 이 보유하는 UI-only state (State Hoisting, §12.1).
    var transform by remember { mutableStateOf(TransformState.IDENTITY) }
    val density = LocalDensity.current
    val dpi = density.density * 160f  // §8.2
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    val viewportPages: List<PageViewport> = viewportCalculator.getPageViewports(
        document = document,
        scrollOffsetY = transform.offsetY,
        transformState = transform,
        viewportSize = viewportSize,
        dpi = dpi,
    )

    // outer Box (viewport size 측정 + viewport clip) → inner Box (graphicsLayer) → content Canvas + sub-Box.
    // graphicsLayer 인자는 TransformState.graphicsLayerSpec 가 도출 (§8.6 INV-B),
    // TransformOrigin = (originFractionX, originFractionY) center-pivot (INV-D). 합성 구조 상세는 §6.1.1.
}
```

**Inbound 파라미터 3종** (`pageJumpRequest` / `onPageJumpHandled` / `onCurrentPageChanged`): 사이드바 등 외부 컴포넌트가 페이지 전환을 요청하고 EditorCanvas 내부 파생값을 통지받는 계약이며, 전부 기본값을 갖는 선택적 파라미터입니다 (기존 호출부 무강제). `pageJumpRequest` 가 non-null 이면 대상 `PageId` 로의 단발 점프 요청이며, EditorCanvas 는 요청을 소비한 직후 `onPageJumpHandled` 로 통지합니다 — clear (요청 state 를 다시 null 로 되돌리는 일) 는 요청측의 책임입니다. `onCurrentPageChanged` 는 뷰포트 세로 중앙점을 포함하는 page (§16.2) 가 바뀔 때만 발화합니다. 이 채널을 통해서도 transform 소유는 불변입니다 — 점프는 EditorCanvas 가 보유한 `TransformState` 를 직접 갱신할 뿐, 외부가 transform 을 대신 보유하지 않습니다. 채널 프로토콜·JUMP-Y 산식·currentPage 파생 정의의 상세 계약은 §16 이 규정합니다.

**Inbound 파라미터 2종** (`imeSessionActive` / `onTapOutsidePage`): IME 세션 활성 축의 결선이며 둘 다 기본값을 갖는 선택적 파라미터입니다 (기존 호출부 무강제, 기본값은 세션 축을 갖지 않는 단독 호스팅에서 오늘과 동일한 caret 표시를 보존). `imeSessionActive` 는 caret 게이트의 입력입니다 — false 면 caret 을 그리는 Layer 가 미마운트되고, 선택 하이라이트는 이 축과 무관하게 그대로 렌더됩니다. `onTapOutsidePage` 는 페이지 사각형 밖(문서 세로 extent 밖 또는 페이지 안이나 좌우 회색) tap 을 상향 통지하는 콜백으로, 커서를 옮기지 않으므로 §20 커서 추종 스크롤의 대상이 아닙니다. 소유·계약 상세는 [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §18.8 이 규정합니다.

**Inbound 파라미터 1종** (`composingRange`): IME 조합 구간 표지의 결선이며 기본값(`null`)을 갖는 선택적 파라미터입니다 (기존 호출부 무강제 — 기본값은 표지 없음). 값은 조합 중인 글자의 모델 범위이고, EditorCanvas 는 선택 하이라이트와 같은 화면 `LayoutEngine` 질의로 그 줄 사각형을 hoist 해 조합 구간 표지 Layer(§6.1.1 · §18.1)에 넘깁니다 — 렌더 파이프라인 진입점에는 전달하지 않습니다. 범위의 판정 · 도출 · 표지 모양의 상세 계약은 [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §32 가 규정합니다.

**Inbound 파라미터 2종** (`restoreAnchor` / `onViewportAnchorCaptured`): 재열기 뷰포트 복원의 결선이며 둘 다 기본값을 갖는 선택적 파라미터입니다 (기존 호출부 무강제 — 기본값은 앵커 없는 진입, 곧 첫 페이지 중앙 초기 배치와 무통지). `restoreAnchor` 는 초기 배치의 목표점 입력입니다 — 초기 center write 와 페이지 점프 · 커서 추종 · 되돌림 노출 세 기준값 분기의 재산출 갈래가 같은 값을 `computeInitialTransform` 에 넘기며(§11.9.1 · §16.3 3항), 앵커 유무를 호출부가 분기하지 않습니다. `onViewportAnchorCaptured` 는 뷰포트 이탈(`ON_PAUSE` · composition 이탈) 시점의 캡처 판정 결과를 상향 통지합니다 — non-null 은 기록, `null` 은 저장된 앵커의 지움이며, 유지 판정은 호출하지 않습니다. 이 결선으로도 transform 소유는 불변입니다 — 영속되는 것은 앵커 하나이고 `TransformState` 는 여전히 EditorCanvas 의 composition 상태이며, 앵커는 초기 배치의 입력으로만 들어옵니다. 캡처 · 해상 · 적용의 상세 계약은 §24 가 규정합니다.

**Inbound 파라미터 1종** (`onDocumentColorSnapshotProviderChanged`): 색상 팔레트 스포이드의 결선이며 기본값을 갖는 선택적 파라미터입니다 (기존 호출부 무강제 — 기본값은 무통지). EditorCanvas 는 합성 진입 시 provider 를, 이탈 시 `null` 을 한 번씩 통지합니다. provider 는 부를 때마다 그 순간의 문서 · 가시 페이지 · `TransformState` · viewport 크기 · viewport 화면 원점으로 효과 없는 문서 그림을 새로 만듭니다(§12.4). 이 결선으로도 transform 소유는 불변입니다 — provider 는 `TransformState` 를 읽기만 합니다.

**레이어 분리의 효과**:

| 레이어 | 책임 | 좌표계 |
|--------|------|--------|
| **outer Box (viewport)** | viewport size 측정 / viewport clip (`clipToBounds()`) | screen px (viewport 좌표) |
| **inner Box (graphicsLayer)** | content px → screen px zoom/pan 변환 GPU 합성 (TransformState 도출 인자, §8.6) | content px → screen px |
| **content Canvas** | Document content 출력. RenderingPipeline 이 page 별 `canvas.translate(o.x, o.y)` (페이지 원점, §3.4) 로 좌표계 분리. draw 무효화 격리 layer 보유 (§6.1.1) | content px (zoom 무관 — §8.5) |

위 표는 §6.1.1 레이어 표의 축약 파생입니다 — 레이어 책임의 정본은 §6.1.1 이며, 레이어 구성이 바뀌면 두 표를 함께 갱신합니다.

`viewportCalculator.getPageViewports` 는 ViewportCalculator 영역 — Renderer 는 `List<PageViewport>` 를 입력으로 받기만 합니다. 각 PageViewport 의 `pageOriginContentPx` 산출 (content px 공간 안 page 좌상단 — 가로 문서 최대 폭 중심축 정렬 · 세로 누적) 은 외부 책임입니다.

**Compose recomposition 과 dirty rect**: `Document` 가 바뀌면 Compose recomposition 으로 content Canvas 가 다시 그려지고, 그때마다 `renderViewport` 가 가시 page 전체를 그립니다 (전체 재렌더). 화면 경로의 `RenderMediaContext` 는 `dirtyRect` 를 지정하지 않아 기본값 null 이고 PDF · 썸네일 진입점도 null 을 넘기므로, non-null `dirtyRect` 를 만드는 호출자가 없습니다. `DefaultPageRenderer` 의 dirtyRect culling (§4.2.1 · §4.3) 은 non-null 입력에서만 동작하므로 현행에는 발현하지 않으며, 변경 영역만 다시 그리는 부분 재렌더는 §6.1 · §10.2 의 목표 설계입니다. 코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/rendering/RenderMediaContext.kt:dirtyRect` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/DefaultPageRenderer.kt:renderTextFlow`

### 12.2 PDF Export (PdfRenderingStack) [계약]

Export 모듈의 PDF 출력 포트 `PdfExporter` (Presentation Layer 의 구현 `PdfExporterImpl`) 가 `RenderingPipeline.renderDocument` 를 호출합니다. Renderer 자체는 `android.graphics.pdf.PdfDocument` API 통합을 알지 못합니다 (SRP) — 페이지 경계의 준비와 마무리는 포트 구현이 두 callback (`onPageBegin` / `onPageEnd`) 으로 맡고, Renderer 는 `onPageBegin` 이 돌려준 페이지 Canvas 에 그 page 를 합성합니다. PDF 문서 생성 · 페이지 박스 산출 · 페이지 열고 닫기(`startPage` / `finishPage`) · 기록(`writeTo`) · 닫기(`close`) 의 시퀀스와 격리 스택 조립은 [Export Spec](/Docs/Specs/export/docunote-export-spec) §3 · §4 가 정합니다. 포트 구현이 넘기는 매체 파라미터는 target `Pdf` · dpi `PdfRenderingStackFactory.PDF_DPI` (72f, §8.2 SSoT 표) · dirtyRect null 이며, 그 의미는 §3.2 · §6.2 입니다.

**렌더 대상은 호출 인자 `document` 가 아니라 `stack.document`**입니다 ([Export Spec](/Docs/Specs/export/docunote-export-spec) §3 INV-EX2) — 스택 생성이 이미 자기 엔진으로 `document` 를 재-layout 하고 그 laid-out 산출을 `stack.document` 에 실어 반환합니다([LayoutEngine Spec §13.5](/Docs/Specs/layout-engine/docunote-layout-engine-spec) 소비 전제 — ADR-0038). `renderDocument` 는 그 laid-out 산출만 받으므로, 표시 슬라이스가 소비하는 `flowRange` chain 은 언제나 이 PDF 엔진 자신이 만든 것입니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/export/PdfExporterImpl.kt:export` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/RenderingPipeline.kt:renderDocument` · `app/src/main/java/com/starpiece/docunote/presentation/export/PdfRenderingStack.kt:document`

EMU→point 변환은 `PdfFormat.emuToPoint` (`app/src/main/java/com/starpiece/docunote/presentation/export/PdfFormat.kt:PdfFormat`), DPI 는 `PdfRenderingStackFactory.PDF_DPI` (§8.2) — 두 상수는 서로 다른 SSoT 다. Renderer 는 `mediaContext.dpi` 만 읽습니다. PDF 매체는 zoom/pan 이 없으므로 `TransformState` 를 적용하지 않습니다 (§8.6 은 Screen 매체 한정).

**쪽수 귀결**: `stack.document` 는 PDF 엔진 자신이 재-layout 한 chain 이지만, 그 측정 격자는 화면 엔진과 같은 측정 정준 DPI 이므로 정준 앱이 산출한 문서에서는 **PDF 쪽수 = 편집기 쪽수**입니다([LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec) §3.4.2 규칙 5 — 본 명세는 그 규칙을 소비할 뿐 소유하지 않습니다). 구 앱이 저장한 chain 은 재-layout 이 대체하므로 파일의 저장값과는 다를 수 있습니다. 근거는 [ADR-0123](/Docs/Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리).

### 12.3 Library Thumbnail (CanvasThumbnailGenerator) [계약]

Library 모듈의 `CanvasThumbnailGenerator` (`app/src/main/java/com/starpiece/docunote/presentation/library/thumbnail/CanvasThumbnailGenerator.kt:CanvasThumbnailGenerator`) 가 첫 Page 를 Bitmap-backed Canvas 에 그립니다. 매체 정책과 호출 알고리즘(고정 `THUMBNAIL_DPI` 72f, 실효 치수 contain-fit(`PageSurfaceGeometry.computeContainPlacement`), `renderViewport` 진입점)의 정의는 §6.3 이 소유합니다 — 본 절은 호출 층위의 책임 경계만 기술합니다.

Renderer 는 받은 Canvas 에 그리기만 합니다 — Bitmap 생성과 WEBP_LOSSY q=85 부호화는 생성기가 하고, 부호화된 파일의 디스크 캐시(cacheDir) · 메모리 LRU 캐시 · 생성 시점 · 무효화 같은 썸네일 수명은 [Library Spec](/Docs/Specs/library/docunote-library-spec) §6 이 정합니다. 표면-정합 fit 변환도 Renderer 밖(호출자 층위)이므로 `renderPage` / `renderViewport` 본문은 출력 표면 치수를 모릅니다. 호출자가 구성하는 `PageViewport` 의 원점은 `PointPx.ORIGIN` 이며, 첫 page 단독 표면이라 Screen 매체의 문서 최대 폭 중심축 정렬(§3.4)과 무관합니다 (§6.3).

### 12.4 색상 팔레트 스포이드 스냅샷 (captureDocumentColorSnapshot) [계약]

색상 팔레트 스포이드([Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §18.9 스포이드 카드)가 색을 고르는 원천은 **효과 없는 문서 그림**입니다 — 진입 순간의 편집 캔버스 viewport(배율 · 위치)로 렌더 파이프라인이 문서만 다시 그린 그림 한 장입니다. 선택 하이라이트 · 선택 핸들 · caret · 조합 구간 표지 · 되돌림 강조 · 배치 dim · 고스트 같은 화면 효과는 콘텐츠 캔버스의 형제 레이어라(§6.1.1) 이 그림에 들어가지 않습니다 — 렌더 파이프라인이 그리는 것이 곧 "문서" 입니다. 결정 근거는 [ADR-0173](/Docs/Decisions/ADR-0173-색상팔레트스포이드의효과없는문서색과팔레트창안카드) 입니다.

- **호출** — 편집 캔버스가 등록한 provider(§12.1)가 `captureDocumentColorSnapshot` 을 부릅니다. viewport 크기의 ARGB_8888 Bitmap 에 content 원점의 화면 사상값(`transformState.contentToScreen(0, 0, pivot.x, pivot.y)`, pivot = `ViewportPivot.center(viewportSize)`)으로 `canvas.translate` · `canvas.scale(scale, scale)` 을 건 뒤 `renderViewport(canvas, document, viewportPages, mediaContext)` 를 한 번 부릅니다 — 콘텐츠 캔버스 graphicsLayer 와 같은 정변환입니다(§8.6). 손글씨 · 도형 · 이미지 렌더러는 DPI 를 생성자에서 받아 렌더 스택 조립 때 고정되므로, 배율은 캔버스 변환으로만 주고 `mediaContext.dpi` 는 화면 래스터 DPI(§8.2) 그대로 둡니다 — `mediaContext.dpi` 로 배율을 주면 그 값을 읽는 그림만 배율을 따라 나머지와 어긋납니다.
- **매체 문맥** — 편집 캔버스의 `RenderMediaContext` 를 그대로 씁니다(target `Screen` · `dirtyRect` null — culling 없음). `renderViewport` 의 `skipElementIds` 는 기본값(빈 집합)으로 두어 committed 문서를 그립니다. 화면 매체 문맥이므로, 매체에 따라 그림을 가르는 변경(예: 페이지 그림자 · 테두리를 화면 전용으로 옮기는 작업)은 이 소비자가 화면 매체로 그린다는 사실을 함께 다뤄야 합니다 — 그림자 · 테두리가 렌더 파이프라인 밖의 화면 전용 레이어로 옮겨지면 이 그림에서도 빠지고, 매체 분기로 처리되면 이 소비자의 매체 문맥을 맞춰야 합니다.
- **고를 영역** — 가시 페이지마다 page-local `(0, 0)` · `(폭, 높이)` 를 `InputCoordinateResolver.pageLocalEmuToScreenPx` 로 viewport px 로 바꿔 안쪽으로 정수화(left · top 올림, right · bottom 내림)하고 viewport 와 교집합합니다. 배경 렌더러(§5.5)의 용지 채우기 Paint 는 안티에일리어싱을 쓰지 않아(`app/src/main/java/com/starpiece/docunote/presentation/rendering/BackgroundRendererImpl.kt:BackgroundRendererImpl`) 화소 중심이 용지 안인 화소만 칠해지므로, 안쪽 정수화한 영역의 화소는 모두 불투명입니다.
- **그림을 만들지 않는 조건** — viewport 미측정 · 가시 페이지 없음 · 고를 영역 없음 · 렌더 예외면 null 을 돌려줍니다(디버그 빌드는 원인 1줄 — 태그 `Eyedropper`, 메시지 접두 `capture skipped:` · `capture failed:`. 성공하면 `capture ms=… size=…`).
- **스레드 · 수명** — main 스레드의 입력 처리에서 동기로 불립니다(Paint 풀 단일 스레드 가정 — 하위 렌더러의 재사용 Paint · Path 는 그리기 호출마다 값을 새로 써 draw 단계와 순차 호출이면 섞이지 않습니다). 매 호출 새 Bitmap 을 만들고, 해제(`recycle`)는 소비자(팔레트)가 합니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/DocumentColorSnapshotCapture.kt:captureDocumentColorSnapshot` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/DocumentColorSnapshot.kt:DocumentColorSnapshot` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas`

---

## 13. 책임 분배 (모델 / LayoutEngine / Editor / Renderer) [위임]

모듈 사이의 책임 분배는 본 명세가 정의하지 않습니다. 정본은 [Overview](/Docs/Overview) 의 모듈 지도입니다.

본 명세는 자기 모듈이 **의존하는** API 를 §2.4 Outbound 로, **제공하는** API 를 §11.10 Inbound 로만 표현합니다.

---

## 14. 본 명세의 범위 [위임]

본 문서는 **Renderer 의 시각화 동작, 좌표·변환 계약, 인터페이스 시그니처**를 명세합니다. 다음은 별도 명세 영역입니다.

- **Domain Model 정적 구조**: 클래스 / 식별자 / 좌표 타입 / invariant — [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec)
- **LayoutEngine 동적 알고리즘**: Layout / Reflow / Promotion atomicity / Hit Test / 캐싱 + page-local EMU 좌표 공간 정의 (좌표 변환은 본 명세 §8.4 / §8.6 에 위임) — [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec)
- **Editor 사용자 입력 처리**: 격상 트리거 detection / Backspace 영향 범위 / IME / Undo·Redo / ViewModel 통합 / element 좌표 산술 책임 경계 (§8.6.4 와 직교 분담) — [Editor Spec](/Docs/Specs/editor/docunote-editor-spec)
- **UI 조립 모듈**: EditorCanvas 가 ViewportCalculator · RenderingPipeline · graphicsLayer · EditorInputLayer 를 조립하는 노드 구조 · 레이어 마운트 조건 · 뷰포트 변환의 소비와 writer 중재 — [UI 조립 Spec](/Docs/Specs/ui-assembly/docunote-ui-assembly-spec) §14 · §15. 레이어 합성 모델(§6.1.1)과 좌표·변환 계약 본문 (§8.5 / §8.6) 은 본 명세 소유다.
- **`.dnote` schema 직렬화 형식 명세**: ZIP container / manifest.json / document.json / media/ — [.dnote 형식 Spec](/Docs/Specs/dnote/dnote-format-spec)
- **Library 모듈**: 인덱스 / 썸네일의 생성 시점 · 캐시 · 무효화 / 문서 CRUD / 항목별 뷰포트 앵커의 영속 · 수명 — [Library Spec](/Docs/Specs/library/docunote-library-spec) (Renderer 와의 협력만 §12.3 · §24 에 명시)
- **PDF 출력**: PDF 문서 생성 · `PdfDocument.startPage` / `finishPage` 시퀀스 · 페이지 박스 · 스레드와 실패 처분 — [Export Spec](/Docs/Specs/export/docunote-export-spec) (Renderer 와의 협력만 §12.2 에 명시). 저장 위치 선택과 출력 스트림 개폐는 두 진입점의 몫이다 — [UI 조립 Spec](/Docs/Specs/ui-assembly/docunote-ui-assembly-spec) §9.5 · [Library Spec](/Docs/Specs/library/docunote-library-spec) §11.4
- **테스트 전략**: 시각 회귀 자동화 (PSNR / SSIM 등 — §7.2 Open Issue) + 가역성 property test 인프라 (§8.6 INV-E 의 계약은 본 명세, 인프라는 별개 트랙)
- **화면 매체 파라미터의 구성과 content Canvas 의 draw 무효화 격리**: [UI 조립 Spec](/Docs/Specs/ui-assembly/docunote-ui-assembly-spec) §14.1 · §16.3 — 화면 경로는 `dirtyRect` 를 만들지 않는다 (§12.1). Renderer 는 `dirtyRect` 입력만 받는다

---

## 15. 참고 [위임]

### 15.1 관련 코드 위치 [계약]

| 모듈 | 절대 경로 |
|------|-----------|
| RenderingPipeline 인터페이스 / 구현 | `app/src/main/java/com/starpiece/docunote/presentation/rendering/RenderingPipeline.kt` |
| PageViewport (data class — `page` / `pageOriginContentPx` 필드) | `app/src/main/java/com/starpiece/docunote/presentation/rendering/PageViewport.kt` |
| ViewportCalculator 인터페이스 (`getPageViewports` / `constrainTransform` / `computeCumulativeContentHeightPx` / `computeCumulativeContentWidthPx` / `computeFirstPageContentHeightPx` / `computeInitialTransform` / `computePageJumpTransform` / `computeBringIntoViewTransform` / `constrainTransformKeepingCenterAxis`) | `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportCalculator.kt` |
| InputCoordinateResolver 인터페이스 (`contentPixelToPageLocalEMU` · `pageOriginContentPx` 외) + PageLocalHit | `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt` |
| ViewportManagerImpl (ViewportCalculator + InputCoordinateResolver 구현체 — 페이지 원점 단일 순회) | `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportManager.kt` |
| TextRenderer | `app/src/main/java/com/starpiece/docunote/presentation/rendering/TextRenderer.kt` |
| BackgroundRenderer | `app/src/main/java/com/starpiece/docunote/presentation/rendering/BackgroundRenderer.kt` |
| Stroke path 산출 | `app/src/main/java/com/starpiece/docunote/presentation/rendering/StrokePathGenerator.kt` |
| Canvas 변환 helper | `app/src/main/java/com/starpiece/docunote/presentation/rendering/util/CanvasTransformHelper.kt` |
| LineStyle → Paint 변환 SSoT | `app/src/main/java/com/starpiece/docunote/presentation/rendering/util/LinePaintConfigurator.kt` |
| 좌표 변환 SSoT — EMU ↔ 단위 (Domain) | `app/src/main/java/com/starpiece/docunote/domain/layout/CoordinateSystem.kt` |
| 좌표 변환 SSoT — content ↔ screen 가역 변환 (Domain) | `app/src/main/java/com/starpiece/docunote/domain/layout/TransformState.kt` |
| 뷰포트 앵커 값 타입 — 재열기 뷰포트 복원 단위 (Domain, §24) | `app/src/main/java/com/starpiece/docunote/domain/layout/ViewportAnchor.kt` |
| 화면 합성 (graphicsLayer / content Canvas / sub-Box) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt` |
| PDF 매체 상수 SSoT | `app/src/main/java/com/starpiece/docunote/presentation/export/PdfFormat.kt` |

본 명세의 인터페이스 시그니처는 Page-First 도메인 모델 위 목표 설계입니다.

### 15.2 관련 명세 [위임]

- [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) — Page / PermanentPage / EphemeralPage / TextFlow / FlowRange / Paragraph / Run / PageElement 정적 구조 및 invariant. `CoordinateSystem` / `TransformState` Domain Layer 위치
- [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec) — Layout 계산 / EphemeralPage 자동 생성·소멸 / Reflow / 격상 atomicity / Hit Test / 캐싱 + page-local EMU 좌표 공간 정의
- [Editor Specification](/Docs/Specs/editor/docunote-editor-spec) — 사용자 입력 → 모델 변경 / 격상 트리거 / cursor·selection 보존 / IME / Undo·Redo / ViewModel 통합 / element 좌표 산술 책임 경계 (§5.5, 본 명세 §8.6.4 와 직교 분담)
- [.dnote 형식 Spec](/Docs/Specs/dnote/dnote-format-spec) — ZIP container / manifest.json / document.json / media/

---

## 16. 사이드바 페이지 전환 계약 [계약]

본 절은 사이드바(페이지 썸네일 패널) 등 외부 컴포넌트가 §12.1 Inbound 파라미터 3종(`pageJumpRequest` / `onPageJumpHandled` / `onCurrentPageChanged`)으로 EditorCanvas 에 페이지 전환을 요청·통지받는 계약을 규정합니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportCalculator.kt:computePageJumpTransform` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas`

### 16.1 페이지 점프 산식 (JUMP-Y) [계약]

대상 **세로 구간**(단일 page 또는 문서 전체 누적 높이)을 viewport 세로 중앙에 배치하는 offsetY 산식의 SSoT 는 domain 계층의 `TransformState.pageVerticalCenterOffsetY` 입니다.

```
offsetY = pageTopPx + (pageHeightPx - viewportHeightPx) / 2
```

pivot 항은 forward/inverse 양변에서 약분되어 결과에 나타나지 않습니다 (center-pivot 모델의 귀결, §8.6) — 산식은 **scale 무관**이며, 확대 상태를 포함해 항상 순수 세로 중앙을 산출합니다 (분기 없음. 대상 page 가 viewport 보다 큰 확대 상태에서도 페이지 중앙부가 보이는 것이 "중앙 배치"의 자연 귀결입니다). 위임 소비자는 세 범주입니다 — ① 초기 배치 (§11.9.1 `computeInitialTransform`): `TransformState.centered` 양축 중앙 배치의 세로항 (`pageTopPx = 0f` · 첫 page 높이 — 첫 페이지 중앙) 과 뷰포트 앵커 목표점 (`pageTopPx` = 앵커 지점의 content Y · `pageHeightPx = 0f` — 지점 자체가 목표라 구간 높이가 없다, §24.4) ② `computePageJumpTransform` (대상 page) ③ `constrainTransform` 의 세로 퇴화 수렴 (`pageTopPx = 0f` · cumulative 전체 높이, §11.9.1). 세 범주 모두 목표점이 pivot 인 세로 중앙 배치를 공유하므로 이 동일 함수에 위임하여 사본을 두지 않습니다 (DRY).

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/TransformState.kt:pageVerticalCenterOffsetY` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportCalculator.kt:computePageJumpTransform`

산출 지점은 `ViewportCalculator.computePageJumpTransform` (§11.9.1) 이며, `offsetX` · `scale` 은 호출 시점 `currentTransform` 값을 보존합니다. 산식의 `pageTopPx` 는 대상 page 원점(§3.4)의 **세로 성분**이며 가로 성분은 쓰지 않습니다 — 폭이 다른 page 로 점프해도 가로 위치는 그대로이며, 확대 상태에서 좁은 page 가 가로로 화면 밖에 있으면 사용자가 가로 pan 으로 찾습니다 ([ADR-0145](/Docs/Decisions/ADR-0145-폭이다른페이지의가로중심축정렬과페이지원점2D단일권위)). 최종 결과는 항상 `constrainTransform` (§11.9.1) 을 경유합니다 — **clamp 경유는 불변식**이며, 이 경유로 인해 첫/마지막 page 근접 점프는 clamp 가 top-pin / bottom-pin 으로 원시 목표를 재정렬할 수 있습니다. clamp 경계 자체는 scale 의존이므로, "두 scale 에서 동일 offsetY" 라는 원시 산식의 scale 무관 성질은 **post-clamp 값에는 적용되지 않습니다** — clamp 접촉 케이스(첫/마지막 page, 저배율)의 실제 도착 offsetY 는 scale 별로 달라질 수 있습니다.

본 산식은 **목표점이 pivot 인 세로 중앙 배치 전용**입니다 — 페이지 점프·초기 배치(첫 페이지 중앙 · 뷰포트 앵커 지점)·clamp 퇴화 수렴 셋이 그 소비자입니다. 커서 추종(§20)은 목표점이 여백 밴드(§20.6)의 가장자리라 pivot 항이 약분되지 않는 scale 의존 산식(`FOLLOW-Y′`, §20.3)이며, 세로 중앙이 아니라 이탈 방향의 가장자리로 최소 이동합니다 — 두 배치는 재사용 관계가 아니라 원리가 다른 별개 산식입니다 ([ADR-0072](/Docs/Decisions/ADR-0072-커서추종의edge정렬채택과페이지점프세로중앙의원리분리) · [ADR-0075](/Docs/Decisions/ADR-0075-커서추종의비율여백밴드채택과edge정렬여백항도입) · [ADR-0076](/Docs/Decisions/ADR-0076-축소퇴화밴드의문서전체세로중앙수렴)).

### 16.2 currentPage 파생 [계약]

currentPage 는 **뷰포트 세로 중앙점을 포함하는 page** 로 정의됩니다. 파생 위치는 EditorCanvas 내부 단일 지점이며(가시 `PageViewport` list 산출 직후), 다른 위치에서의 재유도는 금지됩니다 (SSoT 이중화 방지). 판정은 가시 `PageViewport` 원점의 세로 성분(`pageOriginContentPx.y`)이 화면 중앙점의 content Y 좌표(`TransformState.screenToContent` 로 산출, §8.6 재사용 — 재유도 없음) **이하인 마지막 가시 page** 이며 (가로 성분은 판정에 쓰지 않습니다 — currentPage 는 세로 전용 파생입니다), 중앙점이 첫 가시 page 의 top 보다 위인 경우는 첫 가시 page 로 귀속합니다 — 이 갈래는 **전이 프레임 한정**입니다. 문서 누적 높이가 viewport 보다 작거나 저배율로 clamp 밴드가 공집합인 퇴화 배치(§20.3 CLAMP-FREE ③ 두 갈래)에서는 clamp 가 문서 전체를 세로 중앙에 수렴시켜(§11.9.1) 중앙점이 항상 문서 안(`cumulative / 2`)이므로, 이 귀속이 필요한 것은 재-clamp 가 아직 적용되지 않은 stale transform 프레임뿐입니다. 여기서 viewport 는 캔버스 **측정 높이**이며, 소프트 키보드 표출로 축소된 높이를 그대로 포함합니다(§20.1). 가시 page 는 연속이고 중앙점은 viewport 안이므로, 이 판정에 page 높이는 불필요합니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas`

파생값 변화는 `onCurrentPageChanged` (§12.1) 로 page 경계 교차 시에만 상향 발화하며, pan 프레임마다 발화하지 않습니다 (§10.2 성능 목표 보존). §16.1 세로 중앙 배치와의 자기정합으로, 점프 직후 파생 currentPage 는 통상 탭한 대상 page 와 일치합니다 — 단 첫/마지막 page 의 clamp 접촉(top-pin/bottom-pin, §16.1)으로 대상이 세로 중앙에 오지 못하면 파생 currentPage 가 탭한 page 와 달라질 수 있으며, 이는 "실제로 화면에 보이는 page" 를 우선하는 위 정의의 수용된 귀결입니다.

### 16.3 채널 프로토콜 (요청-소비-clear) [계약]

§12.1 Inbound 파라미터 3종은 **요청 State 하향 + 처리/해제 콜백 상향** 프로토콜을 따릅니다.

1. 요청측(사이드바 등)이 `pageJumpRequest` 를 대상 `PageId` 로 설정합니다.
2. EditorCanvas 는 `viewportSize` 측정 완료 (`width > 0 && height > 0`) 를 조건으로 요청을 소비합니다 — 미측정 프레임은 **보류이며 clear 하지 않습니다**. 측정이 완료되면 `viewportSize` State 변화가 재발화를 유발하므로 별도 폴링이 불필요합니다.
3. 소비 시점의 기준 transform 은 조건 분기로 결정됩니다 — 사용자 변형 래치가 섰거나, 초기 배치 writer 가 이 문서에서 마지막으로 commit 한 발화 입력(초기 배치 트리거 — 초기 배치 기준 폭 · 높이, 문서 최대 폭, 문서 id)이 지금의 입력과 같으면 현재 `TransformState` 를, 아니면 `computeInitialTransform` 결과(진입 뷰포트 앵커 포함, §24.4)를 먼저 산출해 기준으로 삼습니다. 판정 술어는 `InitialPlacementBaseDecision.usesCurrentTransform(래치, 마지막 commit 트리거, 지금 트리거)` 하나이며 페이지 점프 · 커서 추종(§20.4 1항) · 되돌림 노출(§23.3) 세 writer 가 공유합니다. commit 기록은 문서마다 새로 만드는 비-State 보관소이고 첫 commit 전에는 비어 있습니다 ([ADR-0156](/Docs/Decisions/ADR-0156-래치거짓구간기준변환의초기배치반영판정)).
   - **현재 변환 갈래** — 초기 배치가 지금의 입력으로 이미 화면에 반영됐으면, 그 뒤 화면 변환을 바꾼 것은 재-clamp 뿐이므로(사용자 조작 · 점프 · 추종 · 되돌림은 래치를 세웁니다) 지금 화면에 보이는 변환이 곧 기준입니다 — "초기 배치 = 기준" 의 멱등이 재산출 값과 현재 값의 우연한 일치가 아니라 정의로 성립합니다. 발화 입력은 문서 구조(페이지 수 · 높이)를 담지 않으므로, commit 뒤 앵커 페이지 앞의 페이지 구성이 바뀌어도(보이는 앞 페이지 입력의 넘침 · 새 페이지 삽입 · 앞 페이지 삭제 — 편집 명령 자체는 래치를 세우지 않습니다) 이 갈래에 남습니다. 그때 재산출하면 앵커가 새 문서 위의 다른 위치로 해상되어 화면에 보이지 않는 기준이 되기 때문입니다.
   - **재산출 갈래** — 초기 배치가 아직 commit 되지 않은 첫 프레임이거나, commit 뒤 초기 배치 기준 크기 · 문서 최대 폭이 바뀌어 writer 가 곧 다시 commit 할 창입니다(문서가 바뀌면 기록도 새로 시작합니다). 재산출 값은 writer 가 곧 commit 할 값과 같으며, 초기 가로 중앙 배치가 점프로 소실되지 않게 합니다. 이 갈래가 넘기는 `viewportSize` 는 초기 center write 와 같은 ime inset 이전 측정 높이(§11.9.1)이므로, 이 일치는 소프트 키보드가 표출된 상태에서도 그대로 성립합니다 — 두 지점의 기준 높이가 애초에 같기 때문입니다.
   - 앵커 없는 문서의 귀결: 래치가 거짓인 채 첫 page **높이만** 바뀐 뒤에도 기준은 현재 변환이라, 점프 · 추종 · 되돌림이 새 맞춤 배율로 튀지 않고 보이는 배율을 유지합니다 — 발화 입력에 첫 page 높이가 없어 초기 배치 writer 도 다시 맞추지 않는 것과 일치합니다.
4. `computePageJumpTransform` (§16.1) 결과를 EditorCanvas 가 보유한 `TransformState` 에 직접 반영합니다 — transform 소유는 계속 EditorCanvas 이며(§12.1), 이 write 는 pan/pinch 제스처 경로(`onViewportTransform`)를 경유하지 않습니다.
5. 소비 시점에 EditorCanvas 는 초기 배치 재적용 가드를 사용자 변형과 동급으로 set 합니다 — 점프 이후의 pan/zoom 이 초기 배치로 되돌아가지 않습니다(이 set 이 빠지면 점프 직후 첫 pan 이 진입 배치로 되돌아가는 회귀가 됩니다).
6. EditorCanvas 는 `onPageJumpHandled` 로 소비를 통지하고, 요청측은 이 통지에서 `pageJumpRequest` 를 `null` 로 되돌립니다 (clear). 동일 대상으로의 재요청(같은 page 재탭 포함)은 `null → PageId` 전이로 재발화합니다.
7. 대상 `PageId` 가 문서에 없으면(page 삭제 등) `computePageJumpTransform` 은 no-op 으로 `currentTransform` 을 그대로 반환하고, 그래도 `onPageJumpHandled` 는 호출되어 요청은 정상 clear 됩니다 (고착 없음).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:InitialPlacementBaseDecision` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:InitialPlacementCommitHolder`

### 16.4 모듈 용어 [위임]

→ §19.

### 16.5 텍스트 입력 중 계약 보충과 식별자 소실 표시 정책 [계약]

**입력 중에도 §16.2 정의를 그대로 따릅니다**: currentPage 는 텍스트 입력·서식 변경 등 편집 명령 진행 중에도 §16.2(뷰포트 세로 중앙점을 포함하는 page)의 정의를 그대로 따릅니다. 입력 위치나 커서 위치는 파생의 입력이 아닙니다 — 편집 명령이 reflow 를 유발해 가시 page 구성이 바뀔 때만 파생값이 재평가됩니다. 커서를 따라 뷰포트가 이동하는 동작은 §20 이 규정하며, 그 이동으로 파생값이 바뀌는 것은 §16.2 정의의 귀결입니다 (추종은 뷰포트를 옮길 뿐 파생 규칙을 바꾸지 않습니다).

**식별자 미해소 시 표시 정책**: `currentPageId` 가 문서 안 어느 page 도 가리키지 못하는 두 상황을 구분합니다.

- **미상향** (`currentPageId == null`, 최초 진입): 1페이지로 취급합니다 (정당 초기값).
- **미발견** (`currentPageId` 가 non-null 이나 문서 안에 없음 — 정당 소실. 페이지 삭제·병합 등): 직전에 유효했던 인덱스를 그대로 유지합니다 (`1..페이지 수` 로 clamp). 보유 값이 없는 상태(최초 진입·문서 전환 직후)나 페이지가 하나도 없는 퇴화 문서에서의 미발견은 미상향과 동일하게 1페이지로 떨어집니다. 이 보유 값은 **표시 캐시**일 뿐이며, currentPage 의 채널 권위는 여전히 `currentPageId` 단일 값입니다 — 다음 상향 통지가 도착하면 자연 정정됩니다.

문서를 전환하면 보유 값도 함께 리셋됩니다. 키보드 페이지 네비게이션의 기준 인덱스도 이 정책을 승계합니다 — 식별자 소실 직후의 전진/후진은 1페이지가 아니라 직전 위치 근방에서 재개됩니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/CurrentPageIndexMapping.kt:CurrentPageIndexCache` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorScreen.kt:EditorScreen`

## 17. 관련 ADR [위임]

| ADR | 제목 | 본 문서와의 관계 |
|---|---|---|
| [ADR-0010](/Docs/Decisions/ADR-0010-element좌표owner페이지로컬EMU) | element geometry = owner page-local 절대 EMU | §18 이 규정하는 진행 중 프리뷰 렌더의 owner 페이지 원점 별도 주입 계약의 규범 원천 — element geometry 를 owner page-local 절대 EMU 로 유지하는 이 결정의 Consequences 가 committed 렌더와 조작 중 ephemeral 렌더의 비대칭(committed 는 page 별 translate 로 owner 의 위치를 얻고, ephemeral 은 owner 의 위치를 별도로 주입받는다)을 명시했고, §18.1 은 그 비대칭의 렌더 측 계약을 규정한다. 주입되는 owner 의 위치가 가로·세로 2D 페이지 원점인 것은 [ADR-0145](/Docs/Decisions/ADR-0145-폭이다른페이지의가로중심축정렬과페이지원점2D단일권위) 의 귀결이다 |
| [ADR-0024](/Docs/Decisions/ADR-0024-gesture경로document신선도의provider승격) | gesture 경로 document 신선도의 provider 승격 | §11.9 소비자 매트릭스가 기술하는 EditorInputLayer → ViewportCalculator / InputCoordinateResolver 호출이 매 호출마다 최신 `Document` 인스턴스를 인자로 받는 신선도 규약의 근거 — 값 전달이 아닌 provider 역참조를 계층 전체에 강제한 결정이며, 렌더/입력 계층의 인터페이스 시그니처 자체(`document: Document` 값 파라미터)는 이 결정으로 변경되지 않는다 |
| [ADR-0025](/Docs/Decisions/ADR-0025-오버플로자식EphemeralPage식별자의reflow간안정성) | 오버플로 자식 EphemeralPage 식별자의 reflow 간 안정성 (순번 재사용) | §16.2 "경계 교차 시에만 발화" 가 텍스트 입력 중에도 실보장되는 도메인 측 근거 — 오버플로 자식 `PageId` 가 reflow 를 가로질러 안정되어 있어야 §16.2 파생값(currentPage)이 편집 무관하게 불변을 유지하고, 그 위에서 §16.5 의 소실 표시 정책이 "정당 소실"만을 다루게 된다 |
| [ADR-0026](/Docs/Decisions/ADR-0026-캔버스콘텐츠의viewport경계클리핑소유) | viewport 경계 clip 의 Editor 합성층 소유 | §3.4·§6.1 의 "renderViewport 는 viewport clip 을 분배하지 않는다" 계약이 왜 유지되는지의 근거 — viewport 경계 clip 의 소유자는 Editor 합성층(§6.1.1 의 outer Box)이고, Renderer 가 거는 clip 은 §3.3 의 page-local 순차 2블록에 한정된다. 두 clip 은 좌표 공간과 소유 계층이 달라 직교하며, §3.3 이 그 2블록 기준으로 기술하는 배경 렌더 순서는 합성층 clip 과 무관하게 그대로 유지된다 |
| [ADR-0027](/Docs/Decisions/ADR-0027-caret점멸이산토글구동채택) | caret 점멸의 이산 토글 구동 채택 (연속 크로스페이드 폐기) | §6.1.1 의 content-anchored sub-Box 가 호스팅하는 Cursor Layer 의 점멸이 왜 프레임률 draw 무효화를 만들지 않는지의 근거 — caret 가시성은 연속 알파 보간이 아니라 반주기(500ms) 이산 토글로 구동되고 그 상태의 유일한 read 가 draw 람다 안이므로, 점멸이 만드는 무효화는 초당 2회로 한정되고 유휴 중 프레임 콜백을 소비하지 않는다. §10.2 의 graphicsLayer 합성 항이 노리는 "Canvas 본문 재그리기 회피" 가 유휴 상태에서도 성립하기 위한 원천 측 조건이며, §6.1.1 의 레이어 구조·좌표계 규정과 §8.6 의 변환 계약은 이 결정의 영향을 받지 않는다 (가시성 상태는 정변환 인자가 아니다) |
| [ADR-0028](/Docs/Decisions/ADR-0028-caret무효화격리철회및소비측단독격리) | caret 무효화 격리 철회 — draw 무효화 격리는 소비측 단독 배치 | §6.1.1 의 content-anchored sub-Box 행·의사코드 주석과 §10.2 무효화 격리 layer 행이 왜 Cursor Layer 를 격리 소비처로 열거하지 않는지의 근거 — 무효화 격리는 소비측(content Canvas) 단독에 배치하고, 저빈도 무효화 원인측(caret blink)에는 격리를 부여하지 않은 채 ADR-0027 의 이산 토글로만 빈도를 절감한다. Cursor Layer 의 draw 무효화는 inner Box 공유 layer 로 버블하되 초당 2회로 한정되며, 그 버블이 content Canvas 의 재기록으로 이어지지 않는 것은 격리 layer 가 여전히 content Canvas 에 있기 때문이다 — ADR-0027 의 이산 토글 결정 자체와 §8.6 의 변환 계약은 이 결정의 영향을 받지 않는다 |
| [ADR-0036](/Docs/Decisions/ADR-0036-페이지표시슬라이스단일생산자계약) | 페이지 표시 슬라이스 단일 생산자 계약 | §2.2·§3.3·§4.2.1·§4.2.2·§5.1·§11.3 이 규정하는 `LayoutEngine.computePageTextSlice` 소비 계약의 근거 — 페이지가 어느 문단의 어느 line 을 어느 Y 에 표시하는지의 산출을 LayoutEngine 단일 생산자로 접고, Renderer 는 `PageTextSlice.entries` 를 그대로 그리는 소비자로 한정한다(Y 누적·line 산출 코드를 Renderer 가 보유하지 않는다). PermanentPage 는 fit 경계까지, EphemeralPage 는 자기 슬라이스 구간까지만 표시하는 §1.2-C·§4.2 의 분기 서술이 이 결정의 직접 귀결이다 |
| [ADR-0038](/Docs/Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅) | 표시 경계의 자기정합 — 매체·로드 진입점의 재-layout 채택과 소비측 경계 스냅 | §4.2.1·§4.2.2 가 명시하는 "entries 는 자기정합 line 격자에서 산출됐다는 전제" 와 EMPTY entry 즉시 skip(§5.1), §12.2 의 `stack.document` 렌더 대상 결선의 결정 근거 — 매체 진입점이 재-layout 산출을 폐기하지 않고 그대로 렌더 대상으로 채택하는 ①(본 명세 밖, 스택 조립 소관)과, 저장된 `flowRange` 가 다른 격자에서 온 경우 소비측이 line 경계로 스냅하는 ②([LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec) §3.4.1 소관)가 함께 ADR-0036 이 요구하던 "같은 격자" 전제를 성립시킨다 |
| [ADR-0039](/Docs/Decisions/ADR-0039-레이아웃측정정준DPI의별도이슈분리) | 레이아웃 측정 정준 DPI 의 별도 이슈 분리 (기기·매체 무관 줄바꿈 결정론의 이연) — Superseded by [ADR-0123](/Docs/Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리) | §8.2 · §9.1 이 현행 형태로 채택한 방향("측정은 고정 기준 DPI 의 Paint 로, 매체 DPI 는 래스터화에만")을 확인하되 착수를 별도 이슈로 이연한 결정 — 이연의 종료는 [ADR-0123](/Docs/Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리) 이며, §12.2 의 쪽수 귀결은 그 종료 결정을 근거로 한다. 이연 중 §8.1/§8.2 의 매체별 DPI 가 line 격자 발산을 만들었다는 사실은 0123 의 Context 가 보존한다 |
| [ADR-0059](/Docs/Decisions/ADR-0059-좌표공간체인TextBlocklocal편입과가산규칙소유) | 좌표 공간 체인의 TextBlock-local 편입과 가산 규칙 소유 | §1.5·§8.5 의 6 공간 체인에 TextBlock-local EMU 행을 편입한 근거 — 가산 규칙의 정본을 [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec) §1.4 로 지정하고, 본 명세 §1.5·§8.5 는 그 권위를 인접 변환 표에서 지정만 한다 |
| [ADR-0070](/Docs/Decisions/ADR-0070-선택하이라이트렌더의전용레이어귀속과화면엔진세대결속) | 선택 하이라이트 렌더의 전용 레이어 귀속과 화면 엔진 세대 결속 | §1.4 의 위임 문구·§6.1.1 content-anchored sub-Box 행의 Selection Layer 편입·§18.1 의 selection 비적용 문장이 왜 그 형태인지의 근거 — 선택 하이라이트를 렌더 파이프라인에 편입하지 않고 content-anchored sub-Box 의 전용 레이어로 귀속시킨 결정이다. 그 직접 귀결로 `renderViewport` / `renderPage` / `renderDocument` 세 진입점의 시그니처는 선택 상태를 받지 않으며(§3.1·§3.4·§11.1), 매체 공통 경로가 무접촉이므로 PDF·썸네일 출력에 선택이 나타나지 않는다(§12). 기하 공급원을 **화면 합성층이 조립한 `LayoutEngine` 인스턴스**로 고정한 항은 §18.1 이 caret 과 함께 규정하며, §8.5·§8.6 의 좌표 변환 계약은 이 결정의 영향을 받지 않는다 (선택은 정변환 인자가 아니다) |
| [ADR-0071](/Docs/Decisions/ADR-0071-커서추종스크롤의트리거범위와포인터배치제외) | 커서 추종 스크롤의 트리거 범위와 포인터 배치 제외 | §20.1 트리거 정의의 근거 — 추종의 계기를 caret 의 content-space rect 변화 전체로 잡되 포인터 배치(탭·long-press)를 제외하고, 문서당 첫 관측을 초기 배치에 양보한 결정이다. §20.4 6항의 "사용자 변형 뒤에도 첫 입력이 즉시 추종하며 억제 창을 두지 않는다" 도 이 결정의 두 번째 축이며, §16.3 의 페이지 점프 채널 프로토콜과 §16.2 파생 규칙은 이 결정의 영향을 받지 않는다 (추종은 뷰포트만 옮긴다). 제외 신호의 정의역("포인터로 놓은 커서")은 [ADR-0100](/Docs/Decisions/ADR-0100-미해상tap접기착지의추종마크제외와포인터배치정의역한정) 이 정밀화한다 |
| [ADR-0072](/Docs/Decisions/ADR-0072-커서추종의edge정렬채택과페이지점프세로중앙의원리분리) | 커서 추종의 edge 정렬 채택과 페이지 점프 세로 중앙의 원리 분리 | §20.3 `FOLLOW-Y′` 정렬 산식의 edge 정렬 채택 근거 — 매 입력마다 판정되는 추종에 세로 중앙(§16.1)을 재사용하지 않고 이탈 방향 가장자리로 최소 이동하기로 한 결정이다. 그 직접 귀결로 추종 산식에는 pivot 항이 남아 **scale 의존**이 되며(§20.3), §16.1 의 scale 무관 성질은 목표점이 pivot 인 배치로 한정된다. §20.2 의 술어와 §20.3 정렬 목표점의 기준선은 [ADR-0075](/Docs/Decisions/ADR-0075-커서추종의비율여백밴드채택과edge정렬여백항도입) 가 여백 밴드로 대체했고, edge 정렬 채택·두 배치의 원리 분리·세 배율 오라클 항은 그대로 유효하다. §8.6 의 가역 변환 계약 자체는 이 결정의 영향을 받지 않는다 (두 산식 모두 같은 변환 위에서 목표점만 다르다) |
| [ADR-0075](/Docs/Decisions/ADR-0075-커서추종의비율여백밴드채택과edge정렬여백항도입) | 커서 추종의 비율 여백 밴드 채택과 edge 정렬 여백 항 도입 | §20.2 의 여백 밴드 술어·§20.3 `FOLLOW-Y′` 의 여백 항·§20.6 의 여백 비율 상수의 근거 — 추종의 "밖" 판정과 정렬 목표점을 모두 가시 영역이 아니라 viewport 높이의 비율만큼 안쪽으로 들여놓은 여백 밴드로 옮긴 결정이다. 그 직접 귀결로 §20.3 의 CLAMP-FREE 가 무조건 항등에서 3갈래 조건부(항등 · 문서 경계 여백 흡수 · 퇴화 구간 상수 흡수)로 바뀌고, 소프트 키보드로 가려지는 영역은 여백이 아니라 viewport 축소로 다룬다(§20.1·§20.6 분모). §20.1 의 트리거 정의와 §20.4 의 write 프로토콜은 이 결정의 영향을 받지 않는다 (밴드의 경계만 바뀐다) |
| [ADR-0076](/Docs/Decisions/ADR-0076-축소퇴화밴드의문서전체세로중앙수렴) | 축소 퇴화 구간의 문서 전체 세로 중앙 수렴 | §11.9.1 `constrainTransform` 의 세로 퇴화 수렴 값과 §16.1 위임 소비자 ③ 의 근거 — clamp 밴드가 공집합이 되는 퇴화 구간의 수렴 값을 첫 page 세로 중앙에서 문서 전체(cumulative) 세로 중앙으로 옮긴 결정이다. 그 직접 귀결로 **이 결정이 다루는 퇴화 구간**(clamp 밴드 공집합 — `scale * cumulative < viewportHeightPx`, 정의상 축소 갈래)에서 문서가 전량 가시가 되고 비-퇴화 regime 과의 경계에서 값이 연속이며(§16.2 의 퇴화 귀속이 전이 프레임 한정이 되는 근거), §20.3 CLAMP-FREE ③ 이 대입하는 상수가 이 값이다. 퇴화 판정 조건 자체와 §8.6 의 가역 변환 계약은 이 결정의 영향을 받지 않는다 |
| [ADR-0079](/Docs/Decisions/ADR-0079-초기배치기준높이의IME인셋이전측정높이채택) | 초기 배치 기준 높이의 IME 인셋 이전 측정 높이 채택 | §11.9.1 `computeInitialTransform` 의 "두 공간 규칙"·직접 호출 사이트 2 항, §20.1 비-키 표 `viewportSize` 행, §16.3 3항·§20.4 1항 base 분기의 멱등 근거 — 소프트 키보드 표출로 캔버스가 축소돼도 맞춤 배율·초기 중앙 배치를 재산출하지 않기로 하고, 그 기준 높이만 ime inset 이전 측정 높이로 분리한 결정이다. 그 직접 귀결로 화면 세로 치수가 **기준 높이(초기 배치 산식 전용)** 와 **유효 높이(그 밖의 모든 소비처 — 재-clamp·컬링·현재 page 파생·추종 여백 분모·pivot)** 로 갈리고, 초기 center write 가 산출 결과를 유효 높이로 한 번 더 `constrainTransform` 에 통과시키면서 §11.9.1 의 직접 호출 사이트가 둘에서 셋으로 늘었다. §20.1 의 트리거 정의(리사이즈는 계기가 아니다)와 §8.6 의 가역 변환 계약은 이 결정의 영향을 받지 않는다 |
| [ADR-0089](/Docs/Decisions/ADR-0089-페이지방향의실효치수저장모델채택) | 페이지 방향의 실효 치수 저장 모델 채택 — 방향 필드 폐지와 파생 술어 강등 | §3.3 의 텍스트·element clip extent·§4.1 의 배경 extent·§6.2 의 PDF 페이지 박스·§6.3 의 표면-정합 fit 입력·§12.3 이 모두 하나의 실효 치수로 수렴하는 근거 — 페이지 방향을 별도 필드가 아니라 저장된 치수 자체로 표현하기로 한 결정이다. 그 직접 귀결로 배경만 방향을 반영하고 element clip 은 저장 원값을 쓰던 매체 간 extent 불일치가 소멸하고, 방향 반영 치수를 산출하던 파생 함수가 폐기돼 §6.3 의 fit 입력이 `PageSettings.pageSize` 원값이 된다. §3.3 의 순차 2블록 clip 구조와 §8.5·§8.6 의 좌표 변환 계약은 이 결정의 영향을 받지 않는다 (소비하는 extent 값만 바뀐다) |
| [ADR-0090](/Docs/Decisions/ADR-0090-페이지별상이레이아웃공식화와좌측정렬X원점공유) | 페이지별 상이 레이아웃의 공식 승인과 좌측 정렬·X 원점 공유 규약 — 가로 배치 문장은 [ADR-0145](/Docs/Decisions/ADR-0145-폭이다른페이지의가로중심축정렬과페이지원점2D단일권위) 로 부분 대체 | §21 ②·③·⑤·⑥ 과 §3.4 의 세로 누적 문단·§11.9.1 `computeCumulativeContentWidthPx` 의 max 정책 서술의 근거 — 한 문서 안에서 page 마다 용지·여백이 다른 상태를 공식 기능으로 승인하고, page 를 세로로 누적 배치하는 결정이다. 그 직접 귀결로 content Canvas 폭이 전 page 의 max 폭이 되고 초기 fit 이 (max 폭, 첫 page 높이) 의 문서 전역 단일 배율을 유지하며, 실노드 측정 앵커의 폭이 max 폭이다. 폭이 다른 page 의 가로 배치(§3.4 가로 문단·§21 ④)의 근거는 ADR-0145 가 소유한다. 페이지 설정의 승계와 페이지 패널 표시 규약은 [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §26 이 소유하며, §3.3 의 합성 구조는 이 결정의 영향을 받지 않는다 |
| [ADR-0099](/Docs/Decisions/ADR-0099-콘텐츠캔버스노드extent예산절사채택) | 콘텐츠 캔버스 노드 extent 의 플랫폼 예산 절사 채택 — 원값·노드 바인딩 파생값 분리 | §21 ⑧·§6.1.1.1·§8.6.2 INV-B 의 예산 절사 입력이 왜 그 형태인지의 근거 — 콘텐츠 캔버스 노드에 바인딩하는 px 치수만 플랫폼 예산으로 절사하고, 좌표 공간의 extent 원값은 그대로 두기로 한 결정이다. ADR-0090 이 소유하는 좌표 규약(§21 ③④ 의 세로 누적 원점·max 폭)과 달리 이 결정은 **노드 치수**만 다루며 좌표 공간은 절사하지 않는다 — 두 행의 경계다. 페이지 수 상한을 두지 않는 [ADR-0096](/Docs/Decisions/ADR-0096-퇴화구성의강제1줄진행채택) 의 계약은 유지된다 |
| [ADR-0100](/Docs/Decisions/ADR-0100-미해상tap접기착지의추종마크제외와포인터배치정의역한정) | 미해상 tap 접기 착지의 추종 마크 제외 — 포인터 배치 정의역의 "찍은 지점에 놓은 커서" 한정 | §20.1 제외 경로 판별의 근거 — 포인터 배치를 "찍은 지점에 커서를 놓은 경로" 로 한정해, 텍스트 미해상 tap 이 활성 선택을 시작점으로 접는 부수 착지([Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §24.5)를 추종 마크 대상에서 제외한다. 판별 신호원(미해상 `NoOp` 술어)은 Editor 모듈이 소유하며(§2.4 Outbound), 추종 분류 자체는 본 명세가 소유한다 |
| [ADR-0102](/Docs/Decisions/ADR-0102-강제1줄1문자의페이지경계가시성과적중게이트확장) | 강제 1줄·1문자의 페이지 경계 가시성 — 텍스트 clip 의 page bounds 확장과 적중 게이트의 텍스트 extent 확장 | §3.3 의 텍스트 블록 clip 이 contentArea 가 아니라 page bounds 인 이유와 §4.3·§19 의 "두 블록 같은 extent" 문면의 근거 — 본문 영역이 한 줄·한 글자를 담지 못하는 퇴화 구성에서 강제 배치된 텍스트가 여백에서 잘리지 않고 페이지 경계까지 보이도록, 렌더러의 텍스트 블록 한 지점을 분기 없이 page bounds 로 넓히고 적중 게이트를 `contentArea ∪ (텍스트 extent ∩ page bounds)` 로 함께 넓힌 결정이다. 그 직접 귀결로 두 clip 블록이 같은 extent 를 공유해 순차 2블록 구조의 판별자가 개수·순서 단언으로만 남고(§3.3), 여백은 clip 경계가 아니라 배치 입력이 되며, 잔여 절단은 텍스트가 페이지 밖으로 나가는 구성뿐이다(§3.3 잔여 대역). 배치·슬라이스는 불변이라 §4.2 의 표시 슬라이스 소비와 §8.5·§8.6 의 좌표 변환 계약은 이 결정의 영향을 받지 않는다(잘라내는 범위만 넓어진다). 적중 게이트 축의 계약은 [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec) §3.4·§11.1 이 소유하며, 렌더 clip 과 게이트의 페이지 경계 항이 `PageSize.toRectEMU()` 하나를 공유한다는 점만 본 명세 §3.3 이 규정한다 |
| [ADR-0114](/Docs/Decisions/ADR-0114-텍스트선택핸들드래그확장모델과드래그중메뉴프레임게이트) | 텍스트 선택 핸들 드래그 확장 모델과 드래그 중 컨텍스트 메뉴의 프레임 게이트 | §6.1.1 sub-Box 행의 Selection handle Layer 편입의 근거 — 핸들 표시·기하·명령 모델의 정본은 [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §24.9 이며, 본 명세는 그 레이어가 sub-Box 를 이루는 형제 Layer 집합의 한 자리를 차지한다는 합성 사실만 반영한다 |
| [ADR-0117](/Docs/Decisions/ADR-0117-텍스트선택드래그의뷰포트가장자리자동스크롤과커서추종정의역분리) | 텍스트 선택 드래그의 뷰포트 가장자리 자동 스크롤 — 어댑터 tick 연속 write, 48 dp 밴드의 침투 비례 램프, armed-by-exit, 커서 추종과의 정의역 분리 | §22 전체(write 경로·밴드·속도·tick·armed-by-exit·무write 판정·양축·스코프·재dispatch)와 §20.4 8 항 ⑧(선택 드래그 진행 프레임의 추종 제외)의 근거 — 판정 엔진의 의도 산출 밖에서 어댑터가 직접 여는 유일한 뷰포트 write 경로를 커서 추종(§20)과 정의역 분리한 결정이다. §20.1~§20.3 의 트리거·술어·정렬 산식과 §8.6 의 가역 변환 계약은 이 결정의 영향을 받지 않는다(추종의 정의 자체는 무변경이며, 그 정의 밖에 새 write 경로가 하나 생긴다) |
| [ADR-0120](/Docs/Decisions/ADR-0120-가장자리자동스크롤tick의시각을주입시계의실경과로) | 가장자리 자동 스크롤 tick 의 Δt 시각을 주입 시계의 실 경과로 — 웨이크업 상한과 적분 시각의 분리 | §22 "Δt 적분" 의 tick 프레임 시각(주입 시계의 실 시각 · 포인터 이벤트와 같은 시각축 · 기본값 없는 인자 주입)과 "tick 연속" 의 웨이크업 상한/Δt 분리 문면의 근거 — ADR-0117 의 적분 항 중 tick 시각 문장만 대체하며, §22 의 나머지(write 경로·밴드·속도·armed-by-exit·무write 판정·양축·스코프·재dispatch·정의역 분리)는 ADR-0117 소유 그대로다 |
| [ADR-0123](/Docs/Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리) | 레이아웃 측정 정준 DPI 72f 채택과 측정·래스터 PaintPool 역할 분리 | §1.3 "매체별 차이는 래스터 DPI 만" · §3.2 `dpi` 의 래스터 한정 · §8.1/§8.2 의 래스터 DPI 표 · §9.1 의 측정 풀 / 래스터 풀 인스턴스 분리 · §12.2 쪽수 귀결의 근거 — 텍스트 측정 격자를 매체 무관 정준 DPI(72f)에 고정하고 Paint 풀을 역할별 두 인스턴스로 나눈 결정이다. 그 직접 귀결로 매체 차이는 래스터 DPI 스칼라 하나로만 남고 line 격자 · 쪽수는 매체 공통이 되며, §8.4 의 스칼라 변환 계약은 래스터 축으로 한정된다. 정준값의 SSoT 는 [Overview](/Docs/Overview) §5.2, 격자 정준성 규칙은 [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec) §3.4.2 가 소유하며, 본 명세의 `renderPage` 진입점 · 합성 순서 · §8.5 · §8.6 의 좌표 변환 계약은 이 결정의 영향을 받지 않는다(래스터 DPI 의 소비 형태는 그대로다). [ADR-0039](/Docs/Decisions/ADR-0039-레이아웃측정정준DPI의별도이슈분리) 를 대체한다 |
| [ADR-0124](/Docs/Decisions/ADR-0124-텍스트측정래스터Paint의선형advance채택) | 텍스트 측정·래스터 Paint 의 선형 advance 채택 — 측정 풀 LINEAR · 래스터 풀 LINEAR+SUBPIXEL · getRunAdvance | §9.1 "역할별 텍스트 플래그" 문단의 근거 — 측정 풀과 래스터 풀 모두 선형 advance 를 쓰고 서브픽셀 위치는 래스터 풀에만 켜며 `hinting` 은 기본값을 유지하기로 한 결정이다. 그 직접 귀결로 §5.1 텍스트 sub-renderer 의 세그먼트 단위 `drawText` 가 측정 EMU 와 같은 산식의 advance 위에서 유지되고, 프레임 경로의 변경은 래스터 Paint 의 플래그뿐이다. 실기기 120Hz 회귀 시 첫 처분은 래스터 풀의 서브픽셀 위치 제거이며, 그래도 회귀면 본 결정과 [ADR-0125](/Docs/Decisions/ADR-0125-측정래스터드리프트의세그먼트drawText유지와상한봉인) 만 대체된다(측정 정준 DPI 자체는 유지). §8.5 · §8.6 의 좌표 변환 계약은 이 결정의 영향을 받지 않는다 |
| [ADR-0125](/Docs/Decisions/ADR-0125-측정래스터드리프트의세그먼트drawText유지와상한봉인) | 측정↔래스터 드리프트의 세그먼트 drawText 유지와 상한 봉인 | §5.1 · §4.2.3 의 세그먼트 단위 `drawText` 가 측정 정준화 뒤에도 유지되는 근거이자 §8.4 래스터 축 문단이 지목하는 잔차 상한의 소유자 — 화면 매체에서 측정 Paint(정준 DPI)와 래스터 Paint(매체 DPI)의 크기가 달라 생기는 세그먼트 끝 잔차를 글리프 단위 배치나 캔버스 `scale` 로 없애지 않고, 세그먼트 단위 `drawText` 를 유지한 채 잔차 상한(단독 글리프 문단 줄당 ≤ 0.5px@280dpi · 임의 글리프 ≈ 0.03px/글리프 · PDF 는 0)을 자동 가드로 봉인한 결정이다. §1.3 "매체별 캔버스 변환 트릭 사용 안 함" 과 [ADR-0099](/Docs/Decisions/ADR-0099-콘텐츠캔버스노드extent예산절사채택) 옵션 C 기각 사유가 그대로 보존되며, 텍스트 sub-renderer 의 프레임 경로는 코드 무변경이다 |
| [ADR-0128](/Docs/Decisions/ADR-0128-element선택chrome의화면dp고정과핸들겹침최근접판정) | element 선택 chrome 의 화면 dp 고정과 핸들 겹침 최근접 판정 | §5.3 · §5.4 의 chrome 인자 축, §6.1.1 sub-Box 행의 배율 역보정 문면, §8.4 화면 축 길이 환산 문단의 근거 — 선택 편집 chrome 의 크기 규격을 content px · EMU 상수에서 화면 dp 원천으로 옮기고, 그 환산을 §8.6 배율 나눗셈 + 스칼라 변환 합성으로 고정한 결정이다. 규격 정본은 [editor Spec](/Docs/Specs/editor/docunote-editor-spec) §27 이 소유한다. `renderPage` 진입점 · §3.3 합성 알고리즘 · §8.5 · §8.6 의 좌표 변환 계약 · 래스터 DPI 체계는 이 결정의 영향을 받지 않는다 — chrome 은 생성자가 아니라 메서드 인자로만 들어오므로 PDF · 썸네일 스택의 조립도 바뀌지 않는다 |
| [ADR-0129](/Docs/Decisions/ADR-0129-되돌림지점의산출권위를복원전후문서identitydiff로) | 되돌림 지점의 산출 권위를 복원 전후 문서 identity diff 로 | §23.2 대상 산출 권위 전항(재계산 전 문서 대조 · owner PermanentPage 축 · 좁히기 우선순위 · 래퍼만 다른 재계산 세대의 흡수 · 영역 미정의 시 페이지 전체 · 다중 변경의 문서 순서 첫 대상 · 공집합 no-op)의 근거 — 되돌림 이력 entry 의 종류를 읽지 않고 복원 전후 문서 인스턴스의 대조로 대상을 정한 결정이다. 그 직접 귀결로 §23.3 이 소비하는 밴드의 page 식별자가 언제나 PermanentPage 축에 놓여, 대상 page 가 복원 후 문서에서 해상되지 않아 §20.3 no-op ②(대상 `PageId` 미발견)로 조용히 흡수되는 경로가 닫힌다. Decision Outcome 의 다중 변경 문장(문서 순서의 첫 대상 하나)은 PermanentPage 신설·삭제가 없는 항목에서 요소 변경과 텍스트 변경이 섞일 때에 한해 [ADR-0142](/Docs/Decisions/ADR-0142-되돌림대상의문서전역식별과비구조항목의요소우선) 가 부분 대체한다(산출 권위 · 재계산 전 `after` 인자 · 소유 PermanentPage 축 · 영역 미정의 항목의 본문 전체 · 공집합 no-op 은 무역전). 조합 취소(IME composing cancel) 복원의 제외는 [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §10.4 가 소유하며, §20.1 의 트리거 정의와 §8.6 의 가역 변환 계약은 이 결정의 영향을 받지 않는다 |
| [ADR-0130](/Docs/Decisions/ADR-0130-UndoRedo프레임의뷰포트배치소유를커서추종에서되돌림노출로이전) | Undo·Redo 프레임의 뷰포트 배치 소유를 커서 추종에서 되돌림 노출로 이전 | §20.1 비발화 목록의 Undo·Redo 문면 · §20.4 8 항 ⑨ · §23.1 · §23.3 · §23.6 의 근거 — 되돌림 프레임의 배치 권위를 커서 추종에서 되돌림 노출로 옮기고, 그 배치를 §20.2 술어 · §20.3 정렬 산식의 **재사용**(배율 · 가로 offset 불변의 최소 이동)으로 채운 결정이다. 그 직접 귀결로 §20.4 8 항의 무동작 규칙이 여덟에서 아홉으로 늘고 ①~⑧ 의 선후는 재배열되지 않으며, 되돌림 프레임에서는 복원된 caret 의 좌표 변화가 추종의 계기가 되지 않는다. [ADR-0071](/Docs/Decisions/ADR-0071-커서추종스크롤의트리거범위와포인터배치제외) 의 트리거 정의는 대체되지 않는다 — 추종의 정의 자체는 무변경이고 한 프레임 집합의 소유만 옮긴다. §20.3 의 정렬 산식과 §8.6 의 가역 변환 계약도 이 결정의 영향을 받지 않는다 |
| [ADR-0131](/Docs/Decisions/ADR-0131-되돌림강조의채움페이드형상과시간축Layer소유) | 되돌림 강조의 채움·페이드 형상과 시간 축 Layer 소유 | §23.4 강조 렌더 전항(전용 Layer 귀속 · z 자리 · 채움 형상 · 색 역할 · hold 후 선형 페이드 · 시간 축의 Layer 소유 · 알파의 draw 람다 read · 격리 layer 미부여 · 매체 무오염 · 조정 규약)과 §23.5 「산출 결과가 base 와 동일해도 강조는 발화」의 근거 — 강조를 렌더 파이프라인이 아니라 편집 화면 합성층의 전용 Layer 에 귀속시키고, 그 Layer 가 시간 축을 소유하게 한 결정이다. 그 직접 귀결로 `renderDocument` / `renderPage` / `renderViewport` 세 진입점의 시그니처가 강조 상태를 받지 않아 PDF · 썸네일 출력에 강조가 나타나지 않는다(§12). 격리 layer 를 부여하지 않는 항은 [ADR-0028](/Docs/Decisions/ADR-0028-caret무효화격리철회및소비측단독격리) 의 처분과 같은 방향이며, 구체 수치(지속 · 피크 알파)는 이 결정이 고정하지 않고 코드 상수가 소유한다. §8.5 · §8.6 의 좌표 변환 계약은 이 결정의 영향을 받지 않는다 |
| [ADR-0132](/Docs/Decisions/ADR-0132-overlay겹침순서의겹침층모델과구문서reader관용정규화) | overlay 겹침 순서의 겹침 층 모델 — zOrder = 층 값(도형·이미지 0 · 손글씨 1) + 층 안 리스트 순서, 구 문서의 reader 관용 정규화 | §1.3 합성 순서 결정론 항목과 §4.3 합성 순서 정책(겹침 층 값의 의미 · 층 안 리스트 순서 · 합성 함수 단일 권위 · 조작 중과 그리기 미리보기가 합성 밖 레이어에서 손글씨 위로 보이는 귀결)의 근거이자, §23.2 좁히기 우선순위의 합성 순서 갈래(순서만 바뀐 되돌림을 이동 집합으로 좁힘)의 근거 — 후자는 ADR-0129 대조 항목의 확장이며 대체가 아니다. 렌더 정렬 식(`zOrder` 오름차순 stable)은 이 결정의 영향을 받지 않으므로 `renderPage` 진입점 · §3.3 순차 2블록 clip · 매체별 처리는 영향을 받지 않는다 |
| [ADR-0138](/Docs/Decisions/ADR-0138-0자되돌림대상의측정폭caret줄밴드와미해상침묵) | 0 자 텍스트 되돌림 대상의 기하 해상 — 사라진 텍스트의 측정 폭 × 현재 caret 줄, 끝내 모르면 침묵과 채록 | §23.5 「문자 범위가 문자 0 개로 접힘」 행(caret 줄 × 사라진 텍스트의 측정 폭 밴드 · 사라진 텍스트가 없으면 본문 폭 · 퇴화 방지)과 「기하 미해상」 행(무이동 · 무강조 · 채록 · 소진), §23.2 의 flow 대상이 사라진 텍스트를 함께 운반한다는 항, §2.4 의 `measureRunsWidth` 의존의 근거 — 텍스트 되돌림 대상이 0 자일 때 밴드의 폭과 자리를 서로 다른 출처(운반된 텍스트를 현재 측정 엔진으로 잰 폭 · 현재 레이아웃의 caret 줄)에서 가져와 좌표 세대를 섞지 않고, 끝내 자리를 모르면 다른 자리를 가리키지 않기로 한 결정이다. 0 자 퇴화 갈래의 폭 값은 이 결정이 고정하지 않으며 §23.5 가 현행 값을 규정한다. [ADR-0129](/Docs/Decisions/ADR-0129-되돌림지점의산출권위를복원전후문서identitydiff로) 의 산출 권위(복원 전후 문서 identity diff)는 그대로이며 이 결정은 그 운반값의 범위만 정한다. 이 폴백의 정의역(문자 0 개로 접히는 모든 문자 범위)과 운반값(그 범위에서 사라진 조각)은 [ADR-0140](/Docs/Decisions/ADR-0140-텍스트되돌림대상의실제로바뀐문자범위하나와사라진조각) 이 정한다. §23.3 의 배치 산식과 §8.6 의 가역 변환 계약은 이 결정의 영향을 받지 않는다 |
| [ADR-0139](/Docs/Decisions/ADR-0139-되돌림강조형상의element종류별정책과표시기하합성층소유) | 되돌림 강조 형상의 element 종류별 정책과 표시 기하의 합성층 소유 | §23.2 의 overlay 대상이 변경 요소 자체를 운반하고 좌표를 고르지 않는다는 항, §23.4 의 종류별 형상(획 글로우 · 도형 자기 윤곽 · 이미지 회전 사각형 · 텍스트 줄 사각형) · 표시 외접 사각형 폴백 · 기하 1회 산출과 프레임별 그리기 · 경로별 좌표 변환 권위 · 도형 renderer 재사용의 매체 격리 판정, §2.4 의 `displayBoundsEmu` · `transformedCorners` · `BrushPathBuilder.buildPath` 의존의 근거 — "무엇이 바뀌었는가" 는 도메인이, "어떻게 보이는가" 는 합성층이 소유하도록 층위를 가른 결정이다. Decision Outcome 3항 도형 항의 "renderer 인터페이스를 넓히지 않고" 부분은 [ADR-0141](/Docs/Decisions/ADR-0141-도형renderer의선폭여유입력과강조의원본기하유지) 이 부분 대체한다(강조 스타일 사본 · 경로 산출 비복제 · 경로 캐시 공유는 무역전). [ADR-0131](/Docs/Decisions/ADR-0131-되돌림강조의채움페이드형상과시간축Layer소유) 은 대체되지 않는다 — 글로우와 도형 윤곽도 경로를 채운 결과이며, 이 결정은 그 "되돌려진 면적" 근거를 이행한다. 글로우 여유의 구체 값은 이 결정이 고정하지 않고 코드 상수가 소유한다. §23.3 의 배치 산식은 사각형 하나를 받으며 이 결정의 영향을 받지 않는다 |
| [ADR-0140](/Docs/Decisions/ADR-0140-텍스트되돌림대상의실제로바뀐문자범위하나와사라진조각) | 텍스트 되돌림 대상의 입도 — 실제로 바뀐 문자 범위 하나와 그 범위에서 사라진 조각 | §23.2 의 문자 범위 항 전항(같은 문단 정렬 · 구분자 포함 한 열의 (문자, 서식) 공통 앞·뒤 제거 · 단락 서식의 문단 단위 합집합 · 문단째 없애는 되돌림의 삭제 지점 · 떨어진 편집의 덮는 범위 · 내용 동치 무대상 · 사라진 조각의 run 경계 절단)과 좁히기 우선순위 항의 flow 산출, §23.5 「문자 범위가 문자 0 개로 접힘」 행의 정의역과 자리(범위 시작 — 삭제 지점)의 근거 — 텍스트 강조를 변경 문단 전체가 아니라 실제로 바뀐 문자 범위 하나로 좁힌 결정이다. 글자가 바뀌지 않는 문단 분할·병합의 범위 처리는 이 결정이 고정하지 않으며 §23.2 가 현행 규칙(분할·병합 지점 한 점)을 규정한다. [ADR-0138](/Docs/Decisions/ADR-0138-0자되돌림대상의측정폭caret줄밴드와미해상침묵) 의 폭 · 자리 출처 분리와 미해상 침묵은 그대로이며 이 결정은 그 폴백의 정의역을 넓힌다. §23.3 의 배치 산식 · §23.4 의 형상 · §8.6 의 가역 변환 계약은 이 결정의 영향을 받지 않는다 |
| [ADR-0141](/Docs/Decisions/ADR-0141-도형renderer의선폭여유입력과강조의원본기하유지) | 도형 renderer 의 선 폭 여유 입력 — 되돌림 강조는 원본 기하에 두께만 더한다 | §5.3 의 선 폭 여유 문단 · §11.3 `ShapeRenderer.render` 의 넷째 입력 · §11.10 해당 행 · §23.4 도형 행(스타일 사본의 선 폭 · 기하는 원본, 글로우 여유는 renderer 입력)의 근거 — 선 폭에 종속된 기하(화살촉 길이 · dash 간격)의 권위를 도형 renderer 에 둔 채, 두께만 넓히는 통로를 렌더 호출의 선택 입력으로 연 결정이다. [ADR-0139](/Docs/Decisions/ADR-0139-되돌림강조형상의element종류별정책과표시기하합성층소유) 의 3항 도형 항 중 "renderer 인터페이스를 넓히지 않고" 부분을 부분 대체하며, 강조 스타일 사본 · 경로 산출 비복제 · 경로 캐시 공유는 그대로다. 기존 호출(페이지 합성 · 선택 도형 레이어)은 여유를 넘기지 않아 화면 · PDF · 썸네일의 도형 출력과 §3 의 합성 알고리즘은 이 결정의 영향을 받지 않는다 |
| [ADR-0142](/Docs/Decisions/ADR-0142-되돌림대상의문서전역식별과비구조항목의요소우선) | 되돌림 대상 선택의 문서 전역 식별과 비구조 항목의 요소 우선 — 오버플로 자식 순번 운반 | §23.2 의 대상 축 항(오버플로 자식 순번) · 문서 전역 식별 항 · page 신설·삭제가 없는 항목의 요소 우선 항 · 대상은 하나 항, §23.4 좌표 변환 문단의 밴드 page, §23.5 기하 미해상 행의 순번 미해상 갈래의 근거 — 요소와 문단을 문서 전역 식별자로 대조하고, PermanentPage 신설·삭제가 없는 항목에서는 요소 변경을 텍스트 변경보다 먼저 대상으로 삼으며(페이지 설정이 값으로 바뀐 항목은 그보다 먼저 페이지 전체 — [ADR-0164](/Docs/Decisions/ADR-0164-페이지설정변경항목의되돌림대상페이지전체우선) 가 이 항을 그 국면에 한해 부분 대체), 격상의 되돌림으로 사라진 요소의 표시 자리를 식별자가 아닌 소유 PermanentPage 안 순번으로 운반한 결정이다. [ADR-0129](/Docs/Decisions/ADR-0129-되돌림지점의산출권위를복원전후문서identitydiff로) 의 다중 변경 문장을 그 국면에 한해 부분 대체하며, 산출 권위 · 재계산 전 `after` 인자 · 소유 PermanentPage 축은 그대로다. page 신설·삭제 되돌림의 본문 전체 강조 · §23.3 의 배치 산식 · §8.6 의 가역 변환 계약은 이 결정의 영향을 받지 않는다 |
| [ADR-0143](/Docs/Decisions/ADR-0143-명령dispatch본문의동기완주계약과비동기전환여지폐기) | 명령 dispatch 본문의 동기 완주 계약 — 비동기 전환 여지 폐기와 조작 layer 게이트의 mode 단독 복귀 | §20.1 포인터 배치 마크가 기대는 dispatch 동기 완주 전제의 결정 근거 — 탭의 커서 이동 dispatch 가 콜백보다 먼저 끝나므로 콜백이 그 dispatch 의 미해상 결과 술어를 읽어 마크 여부를 판별한다. 규칙의 정본은 [editor Spec](/Docs/Specs/editor/docunote-editor-spec) §11.6(`I-EE9`)이며, [ADR-0100](/Docs/Decisions/ADR-0100-미해상tap접기착지의추종마크제외와포인터배치정의역한정) 은 대체하지 않는다 |
| [ADR-0145](/Docs/Decisions/ADR-0145-폭이다른페이지의가로중심축정렬과페이지원점2D단일권위) | 폭이 다른 페이지의 가로 중심축 정렬과 페이지 원점 2D 단일 권위 | §3.4 의 페이지 원점 계약(가로 문서 최대 폭 중심축 정렬 · 세로 누적 · 원점 산출의 단일 순회 · Renderer 는 전달받은 원점만 적용)·§21 ④ 가로 배치·§1.3·§1.5·§8.5·§8.6.2 INV-A·INV-F 의 원점 병진 권위·§11.9.2 원점 항 가감 규약·§11.9.1 재-clamp 의 중심축 보존 보정·§16.1·§20.1·§20.5 의 세로 성분 전용 소비·§18.1 의 owner 원점 2D 주입·§6.3·§12.3 의 썸네일 원점 `(0, 0)` 의 근거 — 폭이 다른 page 를 문서 최대 폭 중심축에 가로 중앙 정렬하고(원점 X = (W − w) / 2), 페이지 원점을 content px 2D 값 하나로 두어 렌더·입력 정·역변환·프리뷰·재귀속이 같은 산출점을 소비하게 한 결정이다. 그 직접 귀결로 폭이 같은 문서는 원점 X 가 정확히 0 이고, 가시 page 의 원점과 원점 조회 API 의 등가가 구조로 보장된다. 사용자 확정 적용 형태 둘 — 확대 상태에서 최대 폭이 바뀌면 가로 중심축을 고정한다 · 페이지 점프 · 커서 추종 · 되돌림 노출은 가로 위치를 보존한다 — 이 §11.9.1 1 항과 §16.1·§20.1 로 반영된다. [ADR-0090](/Docs/Decisions/ADR-0090-페이지별상이레이아웃공식화와좌측정렬X원점공유) 의 가로 배치 문장을 부분 대체하며, §8.6 의 가역 변환 계약·center-pivot·§21 ⑧ 노드 extent 예산·PDF 합성은 이 결정의 영향을 받지 않는다 |
| [ADR-0154](/Docs/Decisions/ADR-0154-마지막뷰포트위치의앱로컬항목별사이드카영속과위치전용복원) | 마지막 뷰포트 위치의 앱 로컬 항목별 사이드카 영속과 위치 전용 복원 | §24 전체(뷰포트 앵커 단위 · 캡처 · 캡처 판정 3갈래 · 해상 순서 · 목표점)와 §2.4 · §11.9.1 · §11.9.2 · §11.10 · §12.1 의 앵커 입출력 · §16.1 ① 의 앵커 목표점 소비 · §19 뷰포트 앵커 용어의 근거 — 화면 중앙이 가리키던 페이지 지점을 (페이지 id, 평탄 순번, page-local EMU 점) 으로 기록하고 배율은 기록하지 않으며, 복원을 초기 배치의 목표점 입력으로 넣어 진입 맞춤 배율은 그대로 두는 결정이다. 그 직접 귀결로 복원 배치는 초기 배치가 적용되는 바로 그 프레임에 적용되고, 화면 밀도 · 화면 크기 · 폭이 다른 페이지의 가로 원점이 달라도 같은 지점이 중앙에 온다. 앵커의 영속 · 수명(항목별 사이드카 · 앱 수명 보유자)은 [Library Spec](/Docs/Specs/library/docunote-library-spec) 이 소유하며, §8.6 의 가역 변환 계약 · center-pivot · `constrainTransform` clamp 는 이 결정의 영향을 받지 않는다(목표점만 바뀐다) |
| [ADR-0155](/Docs/Decisions/ADR-0155-잔여재생성경로뷰포트위치의재열기영속경로복원) | 잔여 재생성 경로에서 뷰포트 위치를 재열기와 같은 영속 경로로 복원 | §24 도입부 · §24.3 의 캡처 시점(`ON_PAUSE` · composition 이탈)과 §12.1 의 "transform 소유 불변 — 영속되는 것은 앵커 하나" 문장의 근거 — 구성 변경 재생성 · 프로세스 사망에서도 뷰포트 위치를 재열기와 같은 앵커 경로로 초기 배치에서 되살리고, 뷰포트 변환 상태 자체에는 저장 · 복원 경로를 두지 않는 결정이다. [ADR-0055](/Docs/Decisions/ADR-0055-Activity구성변경처리정책과잔여재생성경로보장범위) 가 잔여 재생성 경로의 수용된 성질로 열거한 뷰포트 상태 중 위치 항만 부분 대체하며, 배율은 여전히 진입 맞춤으로 리셋된다 |
| [ADR-0156](/Docs/Decisions/ADR-0156-래치거짓구간기준변환의초기배치반영판정) | 사용자 변형 래치가 거짓인 구간의 기준 변환은 초기 배치 반영 여부로 가른다 | §16.3 3항 · §20.4 1항 · §23.3 base 분기의 근거 — 초기 배치 writer 가 commit 마다 그 발화 입력을 기록하고, 세 writer 의 기준 변환을 `래치 ∨ (기록된 입력 = 지금의 입력)` 이면 현재 변환, 아니면 초기 배치 재산출로 가른 결정이다. 그 직접 귀결로 "초기 배치 = 기준" 의 멱등이 정의로 성립해, 복원 직후 앵커 앞 페이지 구성이 바뀌어도 추종 · 되돌림이 화면에 보이는 변환에서 최소 이동한다. 첫 commit 전 요청의 초기 가로 중앙 보존과 초기 배치 writer 의 발화 조건은 이 결정의 영향을 받지 않으며, §20.2 · §20.3 의 술어 · 정렬 산식과 §8.6 의 가역 변환 계약도 그대로다 |
| [ADR-0157](/Docs/Decisions/ADR-0157-PageElement종류분기의포괄갈래금지와종류집합트립와이어) | PageElement 종류 분기의 포괄 갈래 금지와 종류 집합 트립와이어 | §1.3 · §11.3 의 새 element 종류 서술 — 분배는 포괄 갈래 없는 분기로 누락을 컴파일 오류로 드러내며, sub-renderer 를 더하는 것만으로 새 종류가 지원되는 확장 구조를 택하지 않은 근거 |
| [ADR-0164](/Docs/Decisions/ADR-0164-페이지설정변경항목의되돌림대상페이지전체우선) | 페이지 설정 변경 항목의 되돌림 대상 — 페이지 전체 우선 | §23.2 의 "페이지 설정 변경 → 요소 변경" 순서 항과 "대상은 하나" 항의 순서의 근거 — 용지·방향·여백 변경이 도형·이미지를 페이지 안으로 옮긴 항목을 되돌려도 옮겨진 요소가 아니라 페이지 전체를 강조한다. [ADR-0142](/Docs/Decisions/ADR-0142-되돌림대상의문서전역식별과비구조항목의요소우선) 결정 3항을 그 국면에 한해 부분 대체한다 |
| [ADR-0168](/Docs/Decisions/ADR-0168-배치판정입력의잉크경계와선폭반영) | 배치 판정 입력의 잉크 경계와 선 폭 반영 | §5.6 `LinePaintConfigurator` 가 `strokeMiter` 를 도메인 상수(`LineInkExtent.MITER_LIMIT`)로 명시 설정하는 근거 — miter 한도를 배치 판정의 잉크 돌출 산식과 한 곳에서 정한다(값은 기본과 같아 렌더 결과 불변) |
| [ADR-0172](/Docs/Decisions/ADR-0172-문서위아래밖포인터의연속좌표와선택핸들도달성) | 문서 위·아래 밖 포인터의 연속 좌표와 선택 핸들 도달성 | §11.9.2 "null 계약의 분리" 의 근거 — 연속 역변환 두 개는 문서 밖에서도 좌표를 내고, band 판정 역변환만 문서 밖 null 이다 |
| [ADR-0173](/Docs/Decisions/ADR-0173-색상팔레트스포이드의효과없는문서색과팔레트창안카드) | 색상 팔레트 스포이드 — 효과 없는 문서 색 · 팔레트 창 안 세 번째 카드 · 페이지만 · 끌기와 돋보기 · 고른 뒤 격자 복귀 · 최근 색 기록 | §12.4 전체(효과 없는 문서 그림의 정의 · 캔버스 변환 호출 · 화면 매체 문맥 · 고를 영역 · null 조건)와 §3.4 의 화면 매체 `renderViewport` 소비자 둘, §12.1 의 provider 등록 파라미터, §11.9 소비자 매트릭스의 고를 영역 정변환, §19 "효과 없는 문서 그림" 용어의 근거 — 스포이드가 집는 색을 렌더 파이프라인이 그리는 문서로 정해, 형제 레이어의 화면 효과는 그림에 들지 않고 렌더 경로 안의 페이지 그림자 · 테두리는 든다 |
| [ADR-0193](/Docs/Decisions/ADR-0193-IME조합구간표지의화면전용레이어와caret동형밑줄) | IME 조합 구간 표지의 화면 전용 레이어와 caret 동형 밑줄 | §1.4 의 위임 문구 · §6.1.1 content-anchored sub-Box 레이어 목록에 조합 구간 표지 레이어가 드는 근거, §12.1 의 `composingRange` Inbound 파라미터, §18.1 의 세 번째 소비자(같은 화면 엔진 · 같은 변환 함수), §12.4 · §19 "효과 없는 문서 그림" 의 화면 효과 목록 — 표지는 렌더 파이프라인 진입점을 거치지 않으므로 매체(PDF · 썸네일)에 나타나지 않는다 |

---

## 18. 진행 중 프리뷰 렌더의 owner 귀속과 원점 주입 [계약]

본 절은 두 항으로 분리한다 — 렌더 계약만 renderer 가 소유하고, Application 상태의 수명 규범은 소유 Spec 으로 위임한다. 근거: renderer Spec 자신이 §8.6.4·§13 에서 "element 좌표 산술은 Presentation·Application 책임, 본 명세는 완성 좌표의 변환·합성만" 이라는 직교 분담을 규정하므로, owner 각인 수명까지 renderer 가 단독 소유하면 이후 ViewModel 계약 변경의 갱신 트리거가 renderer Spec 으로만 향한다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:pageOriginContentPx`

### 18.1 프리뷰 렌더 좌표 계약 [계약]

진행 중(커밋 전) 프리뷰 2종(손글씨 live stroke / 도형 liveShape), ERASER 시각 커서, 그리고 element 선택 핸들·crop 편집 프리뷰(`app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/ImageLayer.kt:drawImageLayerContent` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/ShapeLayer.kt:drawShapeLayerContent`)의 geometry 는 **owner page-local 절대 EMU** — element 저장 공간(ADR-0010)과 동일하다.

프리뷰 draw 는 owner 페이지 원점(content px 2D `PointPx` — 가로 문서 최대 폭 중심축 정렬 · 세로 누적, §3.4)을 별도 주입받아 두 성분을 함께 적용한다 (`canvas.translate(o.x, o.y)` 또는 좌표에 `o.x` · `o.y` 가산) — 산출원은 `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:pageOriginContentPx` 하나다 (비가시 owner 해결. 가시 한정 `PageViewport` 조회 금지). 주입 항은 세로 스칼라가 아니라 2D 원점 하나이므로, 소비 지점은 가로 원점을 따로 조회하지 않는다. 그 산출원을 **누가 호출하는가**는 레이어별로 다르다 — 도형 liveShape 은 `EditorCanvas` 가 해석해 인자로 하향하고, 손글씨/ERASER 커서는 `InkPreviewLayer` 가 resolver 를 직접 주입받아 레이어 안에서 해석하며, 선택 핸들·crop 편집 프리뷰는 `EditorCanvas` 가 effective owner 를 해석해 `ImageLayer`/`ShapeLayer` 로 하향한다 (§11.9 소비자 매트릭스). 산출원이 하나이므로 두 배치는 좌표 계약상 동등하다.

owner 원점 미해결 시 그 프레임의 프리뷰를 그리지 않는다 — **대체값 fallback 금지**(원점 `(0, 0)` 대입 포함 — 오위치 조용 재생산 차단). 미해결은 주입 항의 nullable 타입으로 표현하며 draw 본체의 블록 진입 조건이 된다.

caret·selection 은 cursor / selection 소속이므로 본 계약 비적용이다 — `CursorLayer` 는 `resolveCaretPosition` 권위 산출(`CaretPosition.pageId`), `SelectionLayer` 는 `resolveSelectionBounds` 권위 산출(`SelectionFragment.pageId`) 기준이다. 두 경로의 기하 공급원은 **화면 합성층이 조립한 같은 `LayoutEngine` 인스턴스**이며, 편집 엔진이 보유한 인스턴스는 이 렌더 경로의 공급원이 아니다 (ADR-0070). 공급원을 소비하는 **배치**는 레이어별로 다르다 — caret 은 합성층(`EditorCanvas`)이 그 인스턴스에 질의해 hoist 한 `CaretPosition` 을 `CursorLayer` 로 하향하고(레이어는 엔진을 인자로 받지 않는다 — 같은 질의를 추종 트리거(§20.5)와 공유하기 위한 단일 산출점), selection 은 `SelectionFragment` 를 산출하는 같은 인스턴스가 공급원이다. 산출원이 하나이므로 두 배치는 좌표 계약상 동등하다. 두 레이어의 page-local rect → content rect 변환은 가시 `PageViewport` 가 운반한 원점(§3.4)을 사각형 네 변에 가산하는 단일 함수(`app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/PageLocalScreenRects.kt:computePageLocalScreenRects`)를 공유한다 — caret 도 선택 하이라이트와 같은 변환을 거치며, 표시 page 가 가시 목록에 없으면 그리지 않는다. 조합 구간 표지(`ComposingUnderlineLayer` — [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §32)는 같은 화면 엔진 인스턴스의 `resolveSelectionBounds` 로 조합 범위의 줄 사각형을 얻어 선택 하이라이트와 같은 변환 함수를 거치는 세 번째 소비자이며, 기하 공급원 · 변환 · 미가시 페이지 처분이 selection 과 같다.

ERASER 시각 커서는 지우개 반경(EMU — 지우기 호출이 받는 바로 그 값, 획마다의 잉크 반폭 여유는 지우기 판정 안에서 더한다)을 상태로 운반받아 동일 값을 시각화하며, 중심·반경이 동일 dpi 권위를 소비한다 — 시각=히트 SSoT. 커서 중심은 page-local px 에 owner 원점의 두 성분을 더한 content px 이다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/InkPreviewLayer.kt:drawInkPreviewContent`, `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/InkPreviewLayer.kt:drawEraserCursorContent`, `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/ShapeLayer.kt:drawShapeLayerContent`, `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/ImageLayer.kt:drawImageLayerContent`, `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:pageOriginContentPx`

### 18.2 owner 각인 규범 [위임]

owner 는 **입력 시작 시점의 first-hit band 가 1회 각인**되고 진행 중 재산출되지 않는다(120Hz 계약). 그 상태의 형태·수명 정본은 [handwriting Spec](/Docs/Specs/handwriting/docunote-handwriting-spec)(`LiveStrokeState`)과 [shape Spec](/Docs/Specs/shape/docunote-shape-spec)(`LiveShapeState`)이 소유한다 — 본 명세는 그 각인 값을 **소비**하는 렌더 측 계약만 규정한다.

---

## 19. 모듈 용어 [계약]

| 용어 | 정의 | 코드 대응 |
|---|---|---|
| content px | dpi 기준, zoom 무관 Canvas content 좌표계의 px 단위 — §1.5·§8.5 6 공간 체인의 4번째 공간 | `app/src/main/java/com/starpiece/docunote/domain/layout/CoordinateSystem.kt:CoordinateSystem` |
| page-local EMU | page 좌상단을 `(0, 0)` 으로 하는 EMU 좌표 — 정의 정본은 [Overview](/Docs/Overview) §5.6 | — |
| 페이지 원점 | page-local `(0, 0)` 이 content px 공간에서 갖는 위치(`PointPx`) — 가로는 문서 최대 폭 중심축 정렬 `(W − w) / 2`, 세로는 앞 page 높이 누적이며 Screen 매체 한정이다 (§3.4). 정의 정본은 [Overview](/Docs/Overview) §5.6 | `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:pageOriginContentPx` |
| owner 페이지 원점 | 진행 중(커밋 전) 프리뷰 렌더가 committed per-page translate 대신 별도 주입받는 owner page 의 페이지 원점 — 가로·세로 두 성분을 함께 적용한다 (§18.1) | `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:pageOriginContentPx` |
| 순차 2블록 clip | 텍스트 블록과 element 블록을 — 둘 다 page bounds 로 — 완전히 분리된 save/clipRect/restore 쌍으로 순차 적용하는 합성 규약. 두 블록의 extent 가 같으므로 규약의 판별자는 clip 범위가 아니라 쌍의 개수(2)와 비중첩 순서다 (§3.3) | `app/src/main/java/com/starpiece/docunote/presentation/rendering/DefaultPageRenderer.kt:render` |
| 표시 슬라이스 소비 | `LayoutEngine.computePageTextSlice` 가 산출하는 `entries` 를 그대로 그리는 소비자 역할 — Renderer 는 Y 누적·line 범위 산출을 직접 수행하지 않는다 (§4.2) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:computePageTextSlice` |
| currentPage (파생) | 뷰포트 세로 중앙점을 포함하는 page — §16.2 의 판정으로 EditorCanvas 내부 단일 지점에서 산출되는 값 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` |
| 페이지 점프 | 사이드바 등 외부 요청으로 대상 page 를 viewport 세로 중앙에 배치하는 단발 뷰포트 전환 — 문서 모델을 변경하지 않는다 | `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportCalculator.kt:computePageJumpTransform` |
| 표시 캐시 | 1-based 인덱스 사상 지점이 보유하는 직전 유효 인덱스 — 식별자 미발견 시 표시 연속성을 위해 유지하는 지역 값이며 채널 권위가 아니다 (§16.5) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/CurrentPageIndexMapping.kt:CurrentPageIndexCache` |
| 커서 추종 | 텍스트 입력으로 caret 밴드가 여백 밴드(§20.6) 밖으로 나갔을 때 그 밴드를 여백 밴드 안으로 되돌리는 뷰포트 전용 이동 — 문서 모델을 변경하지 않으며 편집 명령 진입점을 경유하지 않는다 (§20) | `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportCalculator.kt:computeBringIntoViewTransform` |
| edge 정렬 | 가시 영역에서 가장자리 여백만큼 안쪽으로 들여놓은 **여백 밴드**(§20.6)의 가장자리에 밴드를 붙이는 최소 이동 배치 — 위로 이탈이면 밴드 top 을 여백 밴드 top 에, 아래로 이탈이면 밴드 bottom 을 여백 밴드 bottom 에 맞춘다. 세로 중앙 배치(§16.1)와 목표점이 달라 pivot 항이 약분되지 않는다 (§20.3) | `app/src/main/java/com/starpiece/docunote/domain/layout/TransformState.kt:bringBandIntoViewOffsetY` |
| 가장자리 여백 | 가시 영역의 상·하 가장자리를 대칭으로 들여놓아 여백 밴드를 만드는 양 — viewport 세로 높이에 대한 **비율**이라 content 축에서는 `factor × viewportHeightPx / scale`, screen 축에서는 배율 무관 상수 높이다 (§20.6) | `app/src/main/java/com/starpiece/docunote/domain/layout/TransformState.kt:FOLLOW_EDGE_INSET_FACTOR` |
| 포인터 배치 | 화면을 직접 찍어(탭·long-press) **그 지점에** 커서를 놓는 경로 — 찍은 지점이 이미 화면 안이므로 추종 트리거 집합에서 제외된다. 찍은 지점에 커서가 놓이지 않은 tap(텍스트 미해상 tap 이 활성 선택을 시작점으로 접는 경우)은 포인터 배치가 아니다 (§20.1) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` |
| 노드 extent 예산 | 콘텐츠 캔버스 노드 한 축의 px 상한(32,766) — Compose `Constraints` 의 비트 패킹 한계에서 유도한 플랫폼 상수다. 노드 치수 바인딩에만 쓰이며 좌표 공간의 extent 가 아니다 (§21 ⑧) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/ContentCanvasNodeExtentBudget.kt:MAX_NODE_EXTENT_PX` |
| 측정 정준 DPI | 텍스트 측정 풀(§9.1)의 Paint 격자 DPI (72) — 기기 · 매체와 무관하게 고정되며 `RenderMediaContext.dpi` 와 역할이 다르다. 정의 정본은 [Overview](/Docs/Overview) §5.6 | `app/src/main/java/com/starpiece/docunote/presentation/layout/CanonicalLayoutDpi.kt:CanonicalLayoutDpi` |
| 래스터 DPI | `RenderMediaContext.dpi` — EMU → 매체 단위 래스터 변환의 유일한 스칼라이며 래스터 풀(§9.1)의 `textSize` 산출에 쓰인다. 매체별 값의 정의 위치는 §8.2, 정의 정본은 [Overview](/Docs/Overview) §5.6 | `app/src/main/java/com/starpiece/docunote/presentation/rendering/RenderMediaContext.kt:RenderMediaContext` |
| 되돌림 지점 노출 (reveal) | Undo·Redo 가 복원한 변경 지점을 뷰포트 안으로 들여오고 그 영역을 일시 강조하는 단발 동작 — 문서 모델을 변경하지 않으며 편집 명령 진입점을 경유하지 않는다 (§23) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/RevealGeometryResolver.kt:resolveRevealGeometry` |
| 되돌림 대상 | 되돌림이 문서의 어디를 바꿨는지를 owner PermanentPage 와 영역(변경 요소 자체 — 표시 자리가 오버플로 자식이면 그 오버플로 자식 순번과 함께 · 실제로 바뀐 문자 범위와 그 범위에서 사라진 조각 · 페이지 본문 영역 전체)으로 기술하는 값 — 요소와 문단은 문서 전역 식별자로 대조되어, 다른 page 로 옮겨진 요소는 도착 page 의 변경이다. 표시 좌표·형상을 골라 싣지 않으며(요소는 자기 기하를 가진 채 그대로 실립니다), 착지 사각형과 강조의 표시 기하는 재계산 후 문서에 대한 해상(§23.2·§23.4)이 정한다. 정의 정본은 [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §10.4 이며 본 명세는 소비 계약(§23.2·§23.3)만 규정한다 | `app/src/main/java/com/starpiece/docunote/domain/editor/RevealTarget.kt:RevealTarget` |
| 강조 밴드 | 되돌림 영역을 한 page 단위로 묶은 **표시 기하** 목록 — 표시 기하는 대상이 화면에 보이는 형상이며, 대상 종류에 따라 텍스트 줄·본문 영역 사각형, 획 경로, 도형, 이미지 회전 사각형(네 꼭짓점) 중 하나다(§23.4). 좌표는 page-local EMU 이고, 강조 Layer 가 §23.4 의 경로별 변환으로 화면 px 로 옮겨 채운다 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/RevealHighlightLayer.kt:RevealHighlightBand` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/RevealBandGeometry.kt:RevealBandShape` |
| 뷰포트 앵커 | 뷰포트 중앙이 가리키던 문서 지점 — 그 페이지의 식별자 · 평탄 순번(식별자 미발견 시 폴백) · page-local EMU 점의 세 값이며 배율은 담지 않는다. 재열기 · 재생성 뷰포트 복원의 저장 단위이자 초기 배치의 목표점 입력이다. 정의 정본은 §24 | `app/src/main/java/com/starpiece/docunote/domain/layout/ViewportAnchor.kt:ViewportAnchor` |
| 효과 없는 문서 그림 | 편집 캔버스의 지금 viewport(배율 · 위치)로 렌더 파이프라인이 다시 그린 그림 — 렌더 파이프라인이 그리는 것(용지 · 텍스트 · 손글씨 · 도형 · 이미지, 렌더 경로 안의 페이지 그림자 · 테두리)만 담고, 콘텐츠 캔버스의 형제 레이어가 그리는 화면 효과(선택 하이라이트 · 선택 핸들 · caret · 조합 구간 표지 · 되돌림 강조 · 배치 dim · 고스트)는 담지 않는다. 색상 팔레트 스포이드가 색을 고르는 원천이다 (§12.4) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/DocumentColorSnapshotCapture.kt:captureDocumentColorSnapshot` |

---

## 20. 커서 추종 스크롤 [계약]

본 절은 텍스트 입력으로 caret 이 뷰포트 밖으로 나갔을 때 뷰포트를 **최소 이동**으로 되돌리는 계약을 규정합니다. §16 의 페이지 점프가 외부 요청 1회로 대상 page 를 세로 중앙에 놓는 단발 전환인 것과 달리, 본 계약은 caret 의 content-space 좌표 변화를 계기로 이탈 방향의 가장자리 정렬을 산출합니다 — 그 가장자리의 기준선은 가시 영역이 아니라 §20.6 의 여백 밴드입니다. 두 배치의 원리 차이는 §20.3 이 규정합니다.

추종은 **뷰포트 전용 write** 입니다. 편집 명령을 신설하지 않고 dispatch 를 경유하지 않으며(§20.4), caret 기하와 목표 밴드의 좌표는 이미 존재하는 산출원을 그대로 소비합니다(§20.5).

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/TransformState.kt:bringBandIntoViewOffsetY` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportCalculator.kt:computeBringIntoViewTransform` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas`

### 20.1 트리거 [계약]

**트리거 키**는 caret 의 page-local rect 와 content-space 세로 위치를 결정하는 최소 3 성분입니다 — 표시 page 의 `PageId`, caret 의 page-local `RectEMU` **전체**, 그 page 의 pageTop (페이지 원점의 세로 성분, content px). 키가 바뀐 프레임에만 추종이 평가되며, 키가 같은 프레임에는 평가 자체가 일어나지 않습니다.

- `RectEMU` 는 `left` 를 포함한 전체입니다. 같은 줄에서 글자를 이어 치면 가로 성분만 바뀌지만 그 입력도 추종의 계기입니다 — 사용자가 뷰포트를 옮긴 뒤 **첫 입력**이 즉시 추종하려면 이 변화가 관측되어야 하므로, 세로 성분만으로 키를 줄이지 않습니다.
- pageTop 성분은 커서 page 위쪽 page 의 설정 변경처럼 page-local rect 를 바꾸지 않고 content-space rect 만 옮기는 경로를 포착합니다.

**키에 포함하지 않는 것**과 그 이유:

| 비-키 | 이유 |
|---|---|
| `TransformState` | 추종 write 자신이 재평가를 유발하는 자기 루프가 됩니다. pan / zoom / 페이지 점프 프레임이 비발화인 것도 이 배제의 귀결입니다 |
| `viewportSize` | 포함하면 리사이즈가 재평가를 일으킵니다. 측정 여부는 키가 아니라 평가 본문의 진입 조건입니다. **소프트 키보드 표출로 캔버스가 줄어드는 것도 이 리사이즈의 한 원천이며 계기가 아닙니다** — 표출 프레임은 정렬하지 않고, 다음 입력이 축소된 viewport 기준으로 정정합니다. 소프트 키보드 표출로 인한 축소는 `viewportSize` 를 줄이지만 **초기 center(fit) 의 기준 높이는 ime inset 이전 측정 높이**이므로 배율과 초기 배치는 재산출되지 않습니다 — 그 프레임에서 반응하는 것은 재-clamp 뿐이며, 사용자 변형 래치 여부와 무관하게 같습니다 ([ADR-0079](/Docs/Decisions/ADR-0079-초기배치기준높이의IME인셋이전측정높이채택)) |
| `Document` 인스턴스 | 손글씨 stroke 커밋 등 caret 과 무관한 편집마다 평가가 돌아, caret 이 화면 밖일 때 캔버스가 스스로 움직입니다. 문서는 pageTop 산출 인자로만 소비됩니다 |
| 페이지 원점의 가로 성분 | 추종 산식(§20.3)에는 가로 항이 없고 추종은 가로 위치를 보존합니다. 가로 성분을 키에 넣으면 다른 page 의 폭 변화(문서 최대 폭 변화)만으로 caret page 의 원점 X 가 바뀌어 평가가 다시 돌고, caret 이 세로로 화면 밖이면 그 편집과 무관한 세로 이동이 생깁니다 ([ADR-0145](/Docs/Decisions/ADR-0145-폭이다른페이지의가로중심축정렬과페이지원점2D단일권위)) |

**제외 경로 — 포인터 배치**: 화면을 직접 찍어(탭·long-press) 커서를 놓는 경로는 추종 집합에서 제외됩니다. 찍은 지점은 이미 화면 안이고, 경계에 반쯤 걸친 줄을 찍었을 때 화면이 따라 움직이면 사용자가 찍지 않은 곳으로 화면이 튑니다 ([ADR-0071](/Docs/Decisions/ADR-0071-커서추종스크롤의트리거범위와포인터배치제외)). 포인터 배치 마크는 두 배치 경로(탭의 커서 이동 dispatch · long-press 의 단어 선택 dispatch) 직후 각각 세워지고 **키가 non-null 로 관측된 프레임에서 소진**됩니다 — 소진을 그보다 앞당기면 중간 프레임의 미해상이 마크를 조용히 삼켜 포인터 배치가 뒤늦게 추종으로 새고, 뒤로 미루면 잔류 마크가 같은 커서의 정당한 후속 rect 변화(reflow·page 삽입)까지 영구 억제합니다. 탭의 마크는 그 dispatch 가 커서를 **찍은 지점에** 놓았을 때만 세워집니다 — 텍스트 미해상 tap 이 활성 선택을 Document 순서 시작점으로 접은 경우([Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §24.5)는 착지가 찍은 지점이 아니므로 마크하지 않으며, 접기 착지가 여백 밴드 밖이면 다른 소거 조작과 같이 추종합니다. 판별은 그 dispatch 의 미해상 결과 술어를 읽습니다(dispatch 는 콜백 이전에 동기 완주합니다 — [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §11.6 `I-EE9`) ([ADR-0100](/Docs/Decisions/ADR-0100-미해상tap접기착지의추종마크제외와포인터배치정의역한정)).

**억제 프레임**: 문서당 **첫 non-null 키 관측**은 평가하지 않고 다음 관측부터 활성화합니다. 로드·복구 주입·재생성(새 composition)·문서 전환 프레임의 배치 권위는 초기 배치(§16.3 3항)에 있으며, 추종이 그 프레임을 덮으면 진입 배치가 소실됩니다. **null 관측은 활성화를 소진하지 않습니다** — 문서 교체 직후의 (신문서, 구커서) 전이창이 내는 null 이 활성화를 삼키면 실제 초기 프레임이 추종 대상이 됩니다.

**모드 한정과 비대칭**: 발화는 `InputMode.TextInput` 에 한정합니다 — caret 이 그려지지 않는 비-`InputMode.TextInput`(도형 그리기) 모드에서 뷰포트가 움직이면 사용자에게 인과가 없는 이동이며, 스타일러스·finger-as-pen 손글씨(InputMode 무관)의 진행 중 stroke 도 망칩니다. 반면 **caret 해상 자체는 모드와 무관하게 상시** 수행됩니다. 이 비대칭은 의도된 것입니다 — 해상을 모드로 가르면 키가 모드에 따라 `null` ↔ non-null 로 오가며 **모드 복귀 프레임 자체가 발화**하게 되어 "모드 전환은 발화 계기가 아니다" 가 깨집니다. 모드 한정의 대가(비-`InputMode.TextInput` 모드에서 커서가 화면 밖에 남는 것)는 복귀 후 첫 타건이 정정합니다.

**비발화 목록** (키가 변하지 않아 평가 자체가 없음): pan / zoom, 사이드바 페이지 점프, 커서를 옮기지 않는 페이지 네비게이션, 손글씨·도형·이미지 편집 — 이들의 **되돌림·다시 실행** 프레임에서는 §23 이 뷰포트를 배치합니다. IME 세션 **전이**([Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §18.8)는 caret rect 를 바꾸지 않으므로 키가 변하지 않아 비발화입니다. **Undo·Redo 프레임은 본 절의 대상이 아닙니다** — 그 프레임의 뷰포트 배치는 §23 의 되돌림 지점 노출이 전담하며, 복원된 caret 의 이동은 추종의 계기가 되지 않습니다(§20.4 8 항 ⑨). 세션 활성 여부는 여전히 추종의 억제 조건이 아닙니다 — caret 이 그려지지 않는 것은 렌더 게이트일 뿐이며, 세션 비활성 중의 다른 caret 이동 경로는 그대로 발화합니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas`

### 20.2 여백 밴드 술어 [계약]

밴드가 "안" 인지의 판정은 **여백 밴드 완전 포함**입니다 — 판정 대상은 가시 영역 자체가 아니라 그 상·하 가장자리를 여백 `p` (§20.6) 만큼 대칭으로 들여놓은 **여백 밴드**이며, 밴드의 top·bottom 이 **모두** 여백 밴드 안이면 "안" 이고 한쪽이라도 벗어나면 "밖" 입니다. 경계 접촉(밴드 top 이 여백 밴드 top 과 정확히 같은 경우)은 "안" 입니다. caret 은 한 줄 높이의 얇은 밴드라 부분 가시로 머무는 구간이 실질적으로 없고, 가장자리에 밀착한 줄을 "안" 으로 보면 사용자가 화면 끝에 붙은 커서로 계속 쓰게 됩니다 ([ADR-0075](/Docs/Decisions/ADR-0075-커서추종의비율여백밴드채택과edge정렬여백항도입)).

가시 영역의 content 좌표는 §8.6 의 역변환 산출로만 얻으며 재유도하지 않습니다.

```
visibleTop    = screenToContent(0, 0, pivot) 의 content Y
visibleH      = visibleSize(viewportWidthPx, viewportHeightPx) 의 세로항   (= viewportHeightPx / scale)
p             = factor * visibleH                                          (= factor * viewportHeightPx / scale)
insetTop      = visibleTop + p
insetBottom   = visibleTop + visibleH - p

안  ⇔  bandTop ≥ insetTop  ∧  bandBottom ≤ insetBottom
```

가시 밴드 자신은 §8.6 역변환의 두 산출점(`screenToContent` · `visibleSize`)만으로 얻고, 여백은 그 밴드를 대칭 축소하는 항으로만 들어갑니다 — `visibleTop` 산출점을 옮기지 않으므로 가시 중심은 이동하지 않습니다. 이 content 축 부등식은 밴드를 정변환해 `[factor * viewportHeightPx, (1 - factor) * viewportHeightPx]` 와 비교하는 screen 축 형태와 `scale > 0` 에서 대수적으로 동일합니다 — 여백이 비율이라 screen 축에서는 배율 무관 상수 높이입니다(§20.6). 역변환 형태를 채택하는 이유는 §8.6 의 단일 산출점을 재사용해 가시 밴드 산출을 두 곳에 두지 않기 위해서입니다.

술어와 산식은 **한 함수**가 함께 소유합니다 — "안" 이면 `null` 을 반환하며 그 `null` 이 곧 "이동 불요" 신호입니다 (§20.3 no-op 3갈래의 ③).

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/TransformState.kt:bringBandIntoViewOffsetY`

### 20.3 정렬 산식 (FOLLOW-Y′) [계약]

밴드를 여백 밴드(§20.2) 안으로 들여오는 offsetY 산식의 SSoT 는 domain 계층의 `TransformState.bringBandIntoViewOffsetY` 입니다. `Py` 는 center-pivot 모델(§8.6)의 세로 pivot (viewport 세로 중앙), `p` 는 §20.2 의 여백 (`factor * viewportHeightPx / scale`, §20.6) 입니다.

```
위로 이탈  (bandTop < insetTop)         : offsetY = bandTop - p + Py * (1 - scale) / scale
아래로 이탈 (bandBottom > insetBottom)   : offsetY = bandBottom + p - viewportHeightPx / scale + Py * (1 - scale) / scale
둘 다 이탈 (bandTop < insetTop 이면서 bandBottom > insetBottom) : 위 정렬 우선
```

세 식은 여백 없는 가장자리 정렬(`p = 0`)에서 `p` 만큼 안쪽으로 물러난 값이며, 밴드 축소만 표현하고 `visibleTop` 산출점은 건드리지 않습니다. 「둘 다 이탈」은 밴드 높이가 `(1 - 2 * factor) * visibleH` 를 넘을 때만 성립할 수 있습니다 — 이 높이 조건은 필요조건일 뿐이며, 밴드가 그보다 커도 한쪽으로만 벗어나 있으면 그쪽 갈래(위로 이탈 · 아래로 이탈)입니다. 이 임계는 여백만큼 좁아지지만 한 줄 높이의 caret 밴드는 허용 배율 범위에서 이 임계에 닿지 않습니다.

**§16.1 과의 원리 분리**: `JUMP-Y` (§16.1) 는 목표점이 pivot 과 같아 pivot 항이 양변에서 약분되어 **scale 무관**입니다. `FOLLOW-Y′` 의 목표점은 **여백 밴드**(§20.6)의 위·아래 **가장자리**라 pivot 항이 약분되지 않습니다 — 산식은 **scale 의존**이며 (여백 `p` 자신도 `/ scale` 로 content 축에 환산됩니다), `scale = 1` 에서만 `bandTop - p` / `bandBottom + p - viewportHeightPx` 로 퇴화합니다. 두 배치는 재사용 관계가 아니라 목표점이 다른 별개 산식입니다. `scale = 1` 단독 오라클은 pivot 항을 누락한 구현도 통과시키므로, 산식의 순수 단위 검증은 배율 1·확대·축소 세 값을 함께 고정합니다 ([ADR-0072](/Docs/Decisions/ADR-0072-커서추종의edge정렬채택과페이지점프세로중앙의원리분리)).

**출발점 무관성**: 결과에 출발 `offsetY` 가 남지 않습니다 (술어에만 쓰입니다). 같은 프레임에 다른 뷰포트 write (재-clamp·페이지 점프) 가 함께 일어나도 최종값이 선언 순서와 무관하게 수렴하는 근거입니다.

**clamp 경유 불변식**: 산출 결과는 예외 없이 `constrainTransform` (§11.9.1) 을 경유합니다.

**CLAMP-FREE 3갈래**: clamp 적법한 출발 transform 에서도 정렬 결과와 clamp 의 관계는 regime 과 밴드 위치에 따라 세 갈래로 갈립니다 (`cumulative` 는 문서 누적 content 높이이며, clamp 밴드는 `minOffsetY = Py * (1 - scale) / scale` · `maxOffsetY = cumulative - (viewportHeightPx - Py * (1 - scale)) / scale` 입니다).

| 갈래 | 조건 | 결과 |
|---|---|---|
| ① 항등 | clamp 밴드가 공집합이 아닌 regime (`scale * cumulative ≥ viewportHeightPx ∧ cumulative ≥ viewportHeightPx`) 이고 밴드가 문서 양끝 여백 안 (`bandTop ≥ p ∧ bandBottom ≤ cumulative - p`) | 정렬값이 `[minOffsetY, maxOffsetY]` 안에 들어 clamp 는 항등입니다. 위 정렬은 `bandTop - p + minOffsetY ≥ minOffsetY ⇔ bandTop ≥ p`, 아래 정렬은 `bandBottom + p - viewportHeightPx / scale + minOffsetY ≤ maxOffsetY ⇔ bandBottom ≤ cumulative - p` 이며, 반대편 한계는 술어에서 여백과 무관하게 성립합니다 |
| ② 문서 경계 여백 흡수 | 같은 regime 이나 밴드가 문서 첫/끝 줄에 가까움 (`bandTop < p` 또는 `bandBottom > cumulative - p`) | clamp 가 실제로 개입해 **여백만** 문서 경계에 흡수됩니다. 밴드 자신은 축소된 여백(또는 여백 없이) 여전히 가시이며 잘리지 않습니다 |
| ③ 퇴화 구간 상수 흡수 | 정렬값이 상수로 덮이는 regime (`scale * cumulative < viewportHeightPx` 인 clamp 밴드 공집합 갈래, 또는 `cumulative < viewportHeightPx` 인 raw 갈래 — 후자는 scale 무관) | `constrainTransform` 이 문서 전체 세로 중앙 수렴 상수를 전면 대입해 정렬값을 덮으며, 정렬은 **항상** 이 흡수를 겪습니다. `scale * cumulative ≤ viewportHeightPx` 이면 content `[0, cumulative]` 가 전량 가시라 시각 결함이 아닙니다. `cumulative < viewportHeightPx` 이면서 `scale > viewportHeightPx / cumulative` 인 구간에서는 문서 일부가 화면 밖에 남고 이동도 고정되며, 이는 [ADR-0076](/Docs/Decisions/ADR-0076-축소퇴화밴드의문서전체세로중앙수렴) 이 미해소로 기록한 별개 사안입니다 |

①의 조건은 필요조건이며, regime 구분 없이 "정렬은 clamp 밴드를 넘지 않는다" 로 일반화하면 거짓 불변식이 됩니다. **단서**: 위 세 갈래는 출발 transform 이 clamp 적법하다는 전제 위에 있습니다. 문서 축소·viewport 리사이즈 직후의 전이 프레임에서는 보유 transform 이 새 밴드 밖에 있을 수 있고, 그 위의 정렬에도 clamp 가 실제로 개입합니다.

**no-op 3갈래**: ① 퇴화 viewport (미측정) ② 대상 `PageId` 미발견 (pageTop 산출 불가) ③ 술어 "안" (§20.2). 세 갈래 모두 write 자체가 없어 clamp 경유 불변식과 무모순입니다. §16.1 의 점프는 ①② 2갈래뿐입니다 — 그쪽에는 "이미 중앙이면 건너뛴다" 갈래가 없어 no-op 이 아닌 전 경로가 예외 없이 clamp 를 지납니다. 갈래 수가 다르므로 두 산출은 대칭이 아닙니다.

**사각지대 2갈래**: 문서 누적 높이가 viewport 보다 작은 짧은 문서와, 저배율에서 clamp 하한이 상한을 넘는 퇴화 구간(위 ③)에서는 `constrainTransform` 이 **문서 전체 세로 중앙 수렴 상수**를 전면 대입해 정렬값을 덮습니다. `scale * cumulative ≤ viewportHeightPx` 인 범위에서는 문서 전체가 화면 안에 들어와 밴드가 잘리지 않으며, 대입 결과가 출발값과 같으므로 write 는 일어나지 않습니다 (§20.4 5항).

**보존**: `offsetX` · `scale` 은 출발 transform 값을 보존합니다 — 추종은 세로 축 단독 이동입니다. caret 이 폭이 다른 page 로 넘어가도 가로 위치는 그대로입니다 (§16.1 과 같은 규칙).

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/TransformState.kt:bringBandIntoViewOffsetY` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportCalculator.kt:computeBringIntoViewTransform`

### 20.4 write 프로토콜 [계약]

1. **base 분기** — §16.3 3항과 같은 판정 술어(`InitialPlacementBaseDecision`)로 기준을 고릅니다 — 사용자 변형이 있었거나 초기 배치가 지금의 발화 입력으로 이미 commit 됐으면 현재 `TransformState` 를, 아니면 `computeInitialTransform` 결과(진입 뷰포트 앵커 포함)를 기준으로 삼습니다. 재산출 갈래는 초기 가로 중앙 배치가 추종으로 소실되지 않게 하고, 현재 변환 갈래는 복원 직후 앵커 앞 페이지 구성이 바뀌어도 추종이 화면에 보이는 변환에서 최소 이동하게 합니다 ([ADR-0156](/Docs/Decisions/ADR-0156-래치거짓구간기준변환의초기배치반영판정)). 재산출 갈래가 넘기는 `viewportSize` 도 §16.3 3항과 같은 ime inset 이전 측정 높이(§11.9.1)이므로, 소프트 키보드 표출 중에도 재산출 값이 초기 center write 가 commit 할 값과 같습니다.
2. **같은 base** — 여백 밴드 술어(§20.2)와 write 는 같은 base 위에서 이뤄집니다.
3. **직접 반영** — 산출 결과는 EditorCanvas 가 보유한 `TransformState` 에 직접 반영되며 pan/pinch 제스처 경로를 경유하지 않습니다 (transform 소유는 계속 EditorCanvas, §12.1).
4. **즉시 대입** — 단일 프레임 즉시 대입이며 애니메이션·보간 상태를 두지 않습니다.
5. **동일값 무write·무래치** — 산출 결과가 base 와 같으면 (여백 밴드 안 · 퇴화 구간 상수 흡수 · 문서 경계 여백 흡수) write 도 래치도 하지 않습니다. 무동작 프레임에 사용자 변형 의미를 부여하면 이후 재측정 (분할 화면 진입 등) 의 초기 배치가 영구 소진됩니다.
6. **래치** — write 가 실제로 일어난 프레임에서만 초기 배치 재적용 가드를 사용자 변형과 동급으로 set 합니다 (§16.3 5항과 동형). 사용자가 뷰포트를 옮긴 뒤에도 **첫 입력이 즉시 추종**하며, 억제 상태나 억제 창을 두지 않습니다 ([ADR-0071](/Docs/Decisions/ADR-0071-커서추종스크롤의트리거범위와포인터배치제외)).
7. **dispatch 비관여** — 추종은 `EditorCommand` 를 신설하지 않고 편집 명령 진입점을 경유하지 않습니다. 문서 모델·Undo 이력·문서 버전·자동 저장 dirty 어디에도 영향이 없습니다.
8. **무동작 규칙의 순서** — 평가 본문은 다음 9 규칙을 이 순서로 통과할 때만 write 에 도달합니다. ① 키 미해상(caret 미해상 — §20.1) ② 문서당 첫 non-null 키 관측(arming — 그 프레임의 배치 권위는 초기 배치, §20.1) ③ 포인터 배치 커서(§20.1 제외 경로) ④ 비 `InputMode.TextInput` 모드(§20.1 모드 한정) ⑤ viewport 미측정(§20.3 no-op ①) ⑥ 산출 결과가 base 와 동일(위 5항) ⑦ 선택 활성 — 비-collapsed 선택의 `SelectionFragment` 가 비어 있지 않음(§18.1 의 `SelectionLayer` 공급원과 **같은 값**). 두 선후는 **규범**이며 재배열은 계약 위반입니다. **포인터 배치 마크의 소진은 ① 통과 직후**입니다 — §20.1 이 규정한 두 실패(앞당기면 중간 프레임의 미해상이 마크를 삼켜 포인터 배치가 뒤늦게 추종으로 새고, 미루면 잔류 마크가 같은 커서의 정당한 후속 rect 변화를 영구 억제)가 각각 그 앞뒤에 있습니다. **arming(②)은 ③④⑤ 세 게이트보다 앞**입니다 — 뒤로 옮기면 포인터 배치·비 `InputMode.TextInput`·미측정 프레임이 arming 을 소진하지 않아, 그 뒤에 오는 **정당한 첫 입력 프레임**이 arming 을 대신 소진하며 조용히 억제됩니다. **⑦ 은 열거의 말미**입니다 — ①~⑥ 의 선후가 규범이므로 그 사이에 끼우지 않으며, ⑥ 이 순수 산출(write 0)이라 뒤에 두어도 write 도달 여부가 달라지지 않습니다. 선택이 활성인 프레임은 caret 이 그려지지 않아 추종의 시각 목표가 없고, 그 프레임에서 정렬하면 **보이지 않는 밴드**를 향해 화면이 움직입니다. 술어는 caret 비표시 판정과 **같은 값**(선택 fragment)에서 파생합니다 — 상관이 아니라 동일이므로 한쪽만 바뀌어 어긋나지 않습니다. **⑧ 선택 드래그 진행** — 텍스트 선택 핸들 grab 또는 long-press 유지 드래그가 진행 중인 프레임([Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §24.9)에도 write 를 건너뜁니다. 술어는 ⑦ 이 참조하는 선택 fragment 신호가 아니라 그 진행 자체를 EditorCanvas 가 hoist 한 별도 신호이며(추가 상태는 그 하나뿐, 새 판정 산식은 없습니다), 선택 양 끝이 교차해 통과하는 순간의 영-길이 selection 프레임에서 caret 이 잠깐 다시 그려지는 틈이 생겨도 그 틈을 계기로 화면이 움직이지 않도록 봉쇄합니다. **선택 드래그 중 뷰포트 이동은 본 절의 추종이 아니라 §22 의 write 입니다** — 정의역이 분리되며, 그 write 는 이 9 규칙의 어느 것도 거치지 않습니다. **⑨ Undo·Redo 프레임** — 되돌림 지점 노출 요청(§23)이 미소진인 프레임에는 write 를 건너뜁니다. 그 프레임의 배치 권위는 §23 에 있으며, 복원된 caret 밴드와 되돌림 영역 밴드가 다를 때(예: 여러 문단 범위의 되돌림) 두 경로가 같은 프레임에 서로 다른 목표로 write 하는 것을 막습니다. 두 경로가 같은 프레임에 순차로 쓰면 §20.3 출발점 무관성 때문에 **착지값은 대개 같아지지만**, 추종의 write 는 래치(위 6항)를 동반하므로 이 절의 "동일값 무write·무래치"(5항)가 §23 의 무이동 프레임에서 깨집니다 — ⑨ 는 그 깨짐을 막습니다. ⑧ 과 같은 **말미 추가**이며 ①~⑧ 의 선후는 재배열하지 않습니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:InitialPlacementBaseDecision`(1 항 판정 술어) · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:EditorInputLayer`(⑧ 신호원 — `onSelectionDragActiveChanged`)

### 20.5 좌표 원천 [계약]

| 항 | 산출원 | 규약 |
|---|---|---|
| caret 밴드 (owner page-local EMU) | `LayoutEngine.resolveCaretPosition` | 화면 합성층이 조립한 `LayoutEngine` 인스턴스가 공급원입니다 — §18.1 의 caret 렌더와 **같은 산출원**이며, 편집 엔진이 보유한 인스턴스는 이 경로의 공급원이 아닙니다 |
| 목표 밴드의 pageTop (content px) | `InputCoordinateResolver.pageOriginContentPx` 의 세로 성분 | 비가시 page 에도 유효한 누적 산출입니다 — 가시 한정 `PageViewport` 조회 금지 (§18.1 과 동일 규약). 가로 성분은 쓰지 않습니다 (§20.3 보존) |
| EMU → pixel 환산 | 호출 인자 `dpi` 단일 권위 | 밴드 환산과 page 치수 환산이 같은 인자 하나에서 파생합니다 |

**등가의 구조 보장**: 추종 목표의 pageTop (`InputCoordinateResolver.pageOriginContentPx` 의 세로 성분) 과 caret 표시의 원점 (`PageViewport.pageOriginContentPx`) 은 `ViewportManagerImpl` 안의 **같은 원점 순회**가 같은 가산 순서로 산출한 값입니다 (§3.4·§11.9.4) — 두 값의 등가는 규약이 아니라 구조로 성립하며, 등가 가드는 이 공유 구조를 정확 등식으로 봉인합니다. 원점을 누적하는 루프가 둘로 갈리면 등가가 깨지고, 추종은 caret 이 실제로 그려지는 위치와 다른 밴드를 화면 안으로 들여옵니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:resolveCaretPosition` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:pageOriginContentPx` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportManager.kt:getPageViewports`

### 20.6 가장자리 여백 [계약]

여백 밴드(§20.2)를 만드는 상·하 들여놓기 양 `p` 의 SSoT 는 domain 계층의 상수 `TransformState.FOLLOW_EDGE_INSET_FACTOR` 하나입니다. 값은 `0.04` 이며 상·하 **대칭 단일값**입니다 — 방향별·축별 값을 두지 않습니다.

```
p_content = factor * viewportHeightPx / scale      (content 축 — 술어·정렬이 쓰는 값)
p_screen  = factor * viewportHeightPx              (screen 축 — scale 무관)
```

여백을 **비율**로 두는 귀결이 이 두 식의 일치입니다 — "viewport 높이의 4%" 와 "가시 content 높이의 4%" 가 같은 양을 가리켜 단위 모호성이 없고, 확대·축소해도 화면에서 보이는 여백 높이가 같습니다 ([ADR-0075](/Docs/Decisions/ADR-0075-커서추종의비율여백밴드채택과edge정렬여백항도입)).

**유효 범위**: `0 ≤ factor < 0.5` 입니다. 범위를 벗어나면(음수이거나 `0.5` 이상) 산출 함수가 인자 계약으로 거부합니다 — `0.5` 이상은 여백 밴드가 공집합이 되고, 음수는 밴드를 가시 영역 밖으로 넓힙니다. `0f` 은 여백 없는 가장자리 정렬로 퇴화하며, 그때 술어·정렬의 경계는 가시 영역 자체가 됩니다.

**조정 규약**: 값 조정은 코드 상수 1곳에서 이뤄지며, 본 절의 값 서술은 그 상수의 현행 값을 미러합니다 — 조정 시 함께 갱신합니다. 소비자는 `TransformState.bringBandIntoViewOffsetY` 의 기본 인자로 상수를 받으며 사본을 두지 않습니다 — 호출측(§11.9.1 `computeBringIntoViewTransform`)은 여백 값을 알지도, 전달하지도 않습니다.

**분모**: 비율의 분모는 캔버스 **측정 높이**이며, 소프트 키보드 표출로 축소된 높이가 그대로 들어갑니다(§20.1). 여백과 가림은 별개 개념입니다 — 가려지는 영역은 viewport 축소로 다루고(캔버스 자체가 그만큼 작아집니다), 여백은 그 축소된 viewport 안에서 다시 비율로 잡습니다.

**clamp 와의 관계**: 여백은 clamp 밴드를 넓히지 않습니다. 문서 첫/끝 줄 근처에서는 clamp 가 여백을 흡수하고(§20.3 CLAMP-FREE ②), 퇴화 구간에서는 수렴 상수가 정렬을 전면 대입합니다(같은 절 ③) — 문서 경계 흡수에서는 밴드 자신이 가시로 남고, 퇴화 구간에서 밴드가 가시로 남는지는 ③ 이 구분한 두 조건을 따릅니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/TransformState.kt:FOLLOW_EDGE_INSET_FACTOR` · `app/src/main/java/com/starpiece/docunote/domain/layout/TransformState.kt:bringBandIntoViewOffsetY`

---

## 21. 페이지 extent 와 페이지별 레이아웃 [계약]

본 절은 page 표면 extent 의 정의와, page 마다 용지·여백이 다른 문서의 배치 규약을 규정합니다.

**① extent 단일 정의** — page 표면의 extent 는 `PageSettings.pageSize` 가 보유한 **실효 치수** 하나입니다. Screen·PDF·Thumbnail 전 매체가 같은 값을 소비하며(§3.3·§6.2·§6.3), 방향은 모델이 보유하는 개념이 아니라 치수의 대소에서 파생되는 술어(`PageSize.isWide`)입니다 — 정사각(width == height)은 wide 가 아닙니다.

**② 페이지별 상이 설정** — `pageSize` 와 `margins` 는 page 마다 다를 수 있습니다. 설정 보유의 단위는 PermanentPage 이며, 오버플로 자식 EphemeralPage 는 부모 설정의 사본을 갖습니다 (Domain Model 의 I-EP2). 따라서 한 문서 안에 폭·높이가 다른 page 가 혼재할 수 있고, 렌더·PDF·좌표 변환은 언제나 **그 page 자신의** `pageSettings` 를 읽습니다.

**③ 세로 배치** — page 는 content px 공간에서 각자 높이만큼 순차 누적됩니다 (§3.4 의 페이지 원점 세로 성분, 총 높이 산출은 §11.9.1 `computeCumulativeContentHeightPx`).

**④ 가로 배치** — page 는 문서 최대 폭 중심축에 가로 중앙 정렬됩니다 (§3.4). content 좌표 공간의 폭(원값)은 전 page 의 **max 폭** W 이며 (§11.9.1 `computeCumulativeContentWidthPx`), page 원점 X 는 `(W − w) / 2` 입니다 — max 폭 page 는 `0`, 그보다 좁은 page 는 좌·우에 같은 폭의 빈 여백을 남깁니다. 폭이 모두 같은 문서는 전 page 의 원점 X 가 정확히 `0` 입니다. 이 가로 원점은 Screen 매체의 배치이며, PDF·Thumbnail 은 page 별 표면이라 가로 원점 항이 없습니다 (§6.2·§6.3). 편집(용지·방향 변경 · page 삭제 · Undo/Redo)으로 W 가 바뀌면 다른 page 들의 원점 X 도 함께 움직이며, 사용자가 확대·이동한 화면의 가로 고정은 §11.9.1 재-clamp 의 중심축 보존 보정이 맡습니다. 페이지 점프·커서 추종·되돌림 노출은 폭이 다른 page 로 옮겨 가도 가로 위치를 보존합니다 (§16.1·§20.3).

**⑤ 초기 fit** — 문서를 여는 시점의 초기 배치는 폭 입력에 전 page 의 max 폭을, 높이 입력에 첫 page 높이를 씁니다 (§11.9.1 `computeInitialTransform` · `computeFirstPageContentHeightPx`). 배율은 문서 전역 단일값이며 page 별 재-fit 은 없습니다 — 폭 입력이 max 폭이라 가장 넓은 page 도 가로로는 viewport 안에 들어오지만, 높이 입력이 첫 page 높이여서 그보다 높은 뒤쪽 page 는 초기 배치에서 세로로 다 보이지 않습니다. 가로가 잘리는 경우는 `TransformState.MIN_SCALE` (0.25) 하한에 걸려 fit 배율을 더 낮추지 못하는 극단 문서뿐입니다.

**⑥ 실노드 측정 앵커** — content Canvas 노드의 폭을 재는 측정은 ④ 의 max 폭을 **⑧ 의 예산으로 절사한 값**을 잽니다 — 예산 미만이면 max 폭 그대로이며, page 마다 폭이 다르면 이 측정값은 첫 page 폭이 아니라 가장 넓은 page 의 폭입니다. 앵커의 좌상단(content origin)은 **콘텐츠 열의 좌상단** — max 폭 page 의 좌단 X · 첫 page 의 top Y — 입니다. 첫 page 가 max 폭 page 이면 첫 page 세로 rect 앵커의 좌상단이 곧 첫 page 의 화면 좌상단이지만, 첫 page 가 더 좁으면 그 page 자신의 좌단은 앵커 좌단에서 원점 X 만큼 오른쪽입니다 — 이 앵커는 첫 page 의 가로 위치가 아니라 콘텐츠 열의 좌상단과 첫 page 높이를 잽니다. 첫 page 세로 rect 앵커의 높이도 같은 절사를 받으므로, 예산 발동 구간에서 그 앵커의 의미는 `min(첫 page 높이, 예산)` 입니다.

**⑦ 위임** — 페이지 설정의 승계(새 page 삽입 · 나누기 · 합치기)와 Editor 페이지 패널의 표시 규약은 [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §26 이 소유합니다. 본 절은 렌더·뷰포트 측 귀결만 규정합니다.

**⑧ 노드 extent 예산** — 콘텐츠 캔버스 노드(padded inner Box · content-anchored sub-Box · 첫 page 세로 rect 앵커)에 바인딩하는 px 치수는 축쌍 무관 균일 예산 **32,766 px** 로 절사합니다. 예산은 Compose `Constraints` 의 비트 패킹 한계(두 축 비트 합 ≤ 31, 15 + 15)에서 유도한 플랫폼 상수이며 presentation 이 소유하고, `TransformState.graphicsLayerSpec` 에는 인자로 주입됩니다 — padded 치수와 transformOrigin fraction 이 같은 절사값을 쓰므로 정변환 모델(§8.6)은 불변입니다. 절사는 **노드 치수에만** 적용됩니다: ③ 의 세로 누적·④ 의 max 폭 원값은 좌표 변환·pan 경계·hit-test·컬링이 그대로 소비하며, 예산을 넘는 구간의 page 도 그려지고 입력이 닿습니다(래스터 가시성의 실측 근거는 [ADR-0099](/Docs/Decisions/ADR-0099-콘텐츠캔버스노드extent예산절사채택) Consequences 가 소유합니다) — 합성층의 viewport clip 소유자는 §3.4 와 [ADR-0026](/Docs/Decisions/ADR-0026-캔버스콘텐츠의viewport경계클리핑소유) 이 규정하는 outer Box `clipToBounds()` 하나뿐이고 노드 치수는 래스터 절단면이 아니기 때문입니다(합성 구조는 §6.1.1 참조). 페이지 수에 상한을 두지 않는 [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec) §3.4 의 규정과도 양립합니다 — 절사는 노드 치수만 다루므로 페이지 수에도, page 표면 extent(①)에도 상한을 두지 않습니다.

**⑨ 화면 입력 상한과 예산의 접점** — 페이지 설정 화면의 용지 치수 입력 범위(100mm ~ 1,500mm, 소유는 [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §26.4)의 상한 1,500mm 는 화면 조작만으로 **⑧ 절사가 발동하는 구성**을 만듭니다. 발동 조건은 두 축으로 갈립니다. ⒜ **원 px 축은 원칙적으로 무발동**입니다 — 한 변 1,500mm 의 content px 는 `54,000,000 / 914,400 × dpi ≈ 59.06 × dpi` 이며(예: 280dpi 에서 약 16,535 px), 이 원값이 예산 32,766 px 를 넘는 것은 `dpi ≥ 554.9`(density ≥ 3.468) 기기뿐입니다. ⒝ **발동은 padded 축에서 `TransformState.MIN_SCALE`(0.25) 근방에서만 일어납니다** — `TransformState.graphicsLayerSpec` 의 padded 치수는 `cumulative + 2 × visible`(visible = viewport / scale)이라 최소 배율에서 visible 이 viewport 의 4배로 늘어나 원 px 가 예산 아래여도 합이 예산을 넘습니다. 절사의 성질은 ⑧ 그대로입니다 — 노드 치수만 절사되고 좌표 변환·pan 경계·hit-test·컬링은 원값을 소비하며, padded 치수와 transformOrigin fraction 이 같은 절사값을 쓰므로 정변환 모델(§8.6)은 불변입니다. `MIN_SCALE` 은 이 구성을 위해 낮추거나 올리지 않습니다 — 최대 줌아웃에서 padded 여유가 예산에 걸리는 것을 수용합니다. 화면 입력 범위는 화면 강제일 뿐 모델·로드 경로는 강제하지 않으므로(범위 밖 치수의 문서는 보정 없이 열린다) ⑧ 의 "page 표면 extent 에 상한을 두지 않는다" 는 그대로이며, 범위 수치와 화면 강제 / 모델 무강제 비대칭의 근거는 [ADR-0103](/Docs/Decisions/ADR-0103-용지치수범위재설정과프리셋적용값사전고지) 이 소유합니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportManager.kt:computeCumulativeContentWidthPx` · `:computeFirstPageContentHeightPx` · `:computeInitialTransform` · `:pageOriginContentPx` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/RenderingPipelineImpl.kt:renderViewport` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvasTestTags` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/ContentCanvasNodeExtentBudget.kt:ContentCanvasNodeExtentBudget` · `app/src/main/java/com/starpiece/docunote/domain/layout/TransformState.kt:graphicsLayerSpec`

---

## 22. 텍스트 선택 드래그의 가장자리 자동 스크롤 [계약]

본 절은 텍스트 선택 핸들 드래그·long-press 유지 드래그([Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §24.9) 진행 중 포인터가 뷰포트 가장자리에 다가가면, 정지한 손가락에서도 뷰포트를 계속 흐르게 하는 write 를 규정합니다. §20 의 커서 추종과는 트리거·목적이 다른 별개의 write 경로입니다 — 두 절은 정의역이 분리되며 서로를 대체하지 않습니다.

**write 경로 — 제스처 경로의 공용 helper 재사용**: 어댑터(`EditorInputLayer`)가 산출한 pan 을 `applyViewportAction`(내부적으로 `viewportCascade` → `ViewportCalculator.constrainTransform` → `onViewportTransform`)에 실어 적용합니다 — pan/pinch 사용자 제스처와 같은 write 경로를 공유하며, 별도 write 채널을 신설하지 않습니다. `TransformState` 를 이 경로가 직접 대입하는 지점은 없습니다.

**밴드·속도**: 가장자리 밴드 폭은 48 dp — 뷰포트 각 가장자리로부터 이 폭 안으로 포인터가 들어오면 자동 스크롤이 무장합니다. 속도는 **dp/s** 로 정의되며, 밴드 진입 직후(침투 깊이 0)의 300 dp/s 에서 뷰포트 경계에 닿았을 때(침투 깊이 1)의 1,500 dp/s 까지 선형 보간합니다. 침투 깊이는 두 축을 각각 판정해 더 깊이 침투한 축의 값을 취합니다(모서리에서는 더 깊은 쪽이 이깁니다).

**Δt 적분**: 한 스텝의 이동 거리는 `speed(px/s) × clamp(Δt, 0, 32ms) / 1000` 입니다. `Δt` 는 이번 프레임의 시각과 직전 스텝 시각의 차이며, 프레임의 시각은 실 포인터 이동 프레임에서는 이벤트의 `uptimeMillis`, tick 프레임에서는 **어댑터에 주입된 시계의 실 시각**입니다. 두 시각은 같은 시각축(포인터 이벤트 시각축)이어야 하며 — 프로덕션은 `SystemClock.uptimeMillis`(`MotionEvent.eventTime` 의 축), Compose 테스트 하네스는 `mainClock.currentTime` 을 provide 합니다 — 한 타이머에 이어 적분되므로 실 이동 이벤트의 시각과 tick 의 시각이 다른 축으로 섞이지 않습니다. 트리거(실 이동인지 tick 인지)와 무관하게 경과 시간으로 적분하므로 초당 이동량이 트리거 빈도(터치 샘플링 주기·tick 발화 주기)에 의존하지 않고, tick 이 타임아웃보다 늦게 깨어나면 그 실 경과가 그대로 스텝에 실립니다. 상한 32 ms 클램프는 긴 정지·GC 뒤의 늦은 tick·이벤트가 한 스텝에 큰 점프를 만드는 것을 막으며, 상한을 넘은 경과는 다음 스텝으로 이월하지 않습니다. 시계는 입력 어댑터가 기본값 없는 인자로 받습니다 — 배선 누락이 조용한 축 불일치로 남지 않고 컴파일에서 드러납니다.

**tick 연속 — 정지 손가락에서도 진행**: 어댑터는 펌프 루프 상단에서 실 포인터 이벤트를 8 ms 타임아웃으로 race 시키고, 그 시간 안에 오지 않으면 직전 포인터 위치로 합성한 이동 이벤트를 판정 엔진에 재주입합니다 — 엔진은 이 합성 이벤트도 실 이벤트와 똑같이 분류해 선택 확장 액션을 산출합니다. 이 8 ms 는 **웨이크업 상한**이지 tick 프레임의 Δt 가 아닙니다(Δt 는 위 "Δt 적분" 의 주입 시계 실 경과). 타임아웃은 한 프레임(120 Hz 8.3 ms) 이하로 둡니다. 실 발화 주기는 타임아웃 값에 코루틴 재개 지연(프레임 작업 뒤로 밀리는 시간)이 더해져 명목보다 길지만, Δt 가 실 경과이므로 그 지연은 초당 이동량을 깎지 않고 한 스텝의 크기(상한 32 ms 분)에만 반영됩니다. 실 주기가 프레임 주기보다 길어 프레임당 선택 확장 명령은 하나이며, 타임아웃 값을 키우는 것은 프레임 비용을 줄이지 않고 화면 갱신 빈도만 낮춥니다. 판정 엔진 자신은 시간도 tick 도 모릅니다(순수 함수 경계 유지) — tick 합성과 시간 계측은 전부 어댑터의 책임입니다.

**armed-by-exit**: 포인터가 밴드 밖으로 나가면 armed 플래그를 세우고 스텝 타이머를 리셋합니다. armed 상태에서 밴드 안으로 다시 들어온 첫 프레임은 타이머만 기동할 뿐 스텝은 0 입니다 — 그 다음 프레임(또는 tick)부터 Δt 적분이 시작됩니다. 밴드 안에서 곧바로 grab 이 성립한 경우(진입 exit 를 겪지 않고 이미 밴드 안)는 자동 스크롤을 시작하지 않습니다 — 핸들을 가장자리 가까이에 두고 조용히 잡는 조작이 뜻하지 않은 스크롤을 일으키지 않습니다.

**무write 판정**: 산출된 pan 을 적용한 결과가 clamp 를 거친 뒤에도 출발 transform 과 같으면(문서 끝에 닿아 더 나아가지 못하는 경우 등) write 도 콜백 호출도 생략합니다 — 래치·recomposition 을 만들지 않습니다.

**양축**: 가로·세로 모두 밴드 판정 대상입니다. fit 배율에서는 가로 pan 이 `constrainTransform` 의 가로 중앙 정렬 상수에 흡수되어 자연히 무동작이 될 수 있으나, 이는 clamp 의 귀결일 뿐 이 절이 가로 축을 별도로 억제하는 규칙을 두지는 않습니다.

**스코프**: 텍스트 선택 드래그 진행 상태 한정입니다 — element 드래그·손글씨 스트로크·1-finger pan/2-finger pinch 제스처에는 이 자동 스크롤이 적용되지 않습니다.

**tick 마다 선택 재dispatch**: 가장자리 스크롤이 화면을 흘리는 동안에도 선택 확장 목표 좌표(잡기 오프셋 보상 후 page-local EMU 로 역변환한 값)는 매 프레임(또는 tick)마다 다시 계산해 재dispatch 합니다 — 정지한 손가락이 tick 만으로 스크롤 중이어도 화면이 흐르는 동안 목표점의 문서 좌표가 함께 바뀌므로, 재dispatch 없이는 하이라이트가 스크롤을 따라가지 못합니다.

**조정 규약**: 밴드 폭·속도·tick 웨이크업 상한·Δt 상한의 값 조정은 코드 상수 하나에서 이뤄지며, 본 절의 수치 서술은 그 상수의 현행 값을 미러합니다(§20.6 여백 상수와 같은 조정 규약) — 조정 시 함께 갱신합니다.

**§20 과의 정의역 분리**: [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §24.4 표출 게이트 8 항과 본 문서 §20.4 8 항이 규정하듯, 선택 드래그 진행 프레임은 §20 커서 추종의 write 후보에서 제외됩니다. 그 역도 성립합니다 — **포인터 체류를 계기로 제스처 경로가 쓰는 본 절의 write 는 §20 의 추종이 아닙니다.** 커서 추종 결정군([ADR-0071](/Docs/Decisions/ADR-0071-커서추종스크롤의트리거범위와포인터배치제외)·[ADR-0072](/Docs/Decisions/ADR-0072-커서추종의edge정렬채택과페이지점프세로중앙의원리분리)·[ADR-0075](/Docs/Decisions/ADR-0075-커서추종의비율여백밴드채택과edge정렬여백항도입))는 caret 좌표 변화를 트리거로 삼는 정의와 직교하는 축이라 이 write 경로를 대체하지 않으며, 판정 엔진의 의도 산출 밖에서 어댑터가 직접 여는 유일한 뷰포트 write 경로라는 점에서, 판정 엔진을 시간·Android 비의존 순수 함수로 유지하는 원칙([ADR-0014](/Docs/Decisions/ADR-0014-제스처엔진presentation귀속))의 명시된 예외입니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/TextSelectionEdgeScroll.kt:TextSelectionEdgeScroll` · `:edgeVector` · `:speedPxPerSec` · `:edgeStepPx` · `:edgePanDelta` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/UptimeClock.kt:LocalUptimeClock` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:shouldTick` · `:pumpLoop` · `:executeSelectionDragFrame` · `:applyViewportAction` · `:classifyGestureEvent` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportCalculator.kt:constrainTransform`

관련 ADR: [ADR-0117](/Docs/Decisions/ADR-0117-텍스트선택드래그의뷰포트가장자리자동스크롤과커서추종정의역분리)(주 소유) · [ADR-0120](/Docs/Decisions/ADR-0120-가장자리자동스크롤tick의시각을주입시계의실경과로)(tick 프레임의 Δt 시각 — 주입 시계의 실 경과) · [ADR-0071](/Docs/Decisions/ADR-0071-커서추종스크롤의트리거범위와포인터배치제외) · [ADR-0072](/Docs/Decisions/ADR-0072-커서추종의edge정렬채택과페이지점프세로중앙의원리분리) · [ADR-0075](/Docs/Decisions/ADR-0075-커서추종의비율여백밴드채택과edge정렬여백항도입)(관련, 무대체)(§17).

---

## 23. 되돌림 지점 노출 (Undo/Redo) [계약]

본 절은 Undo·Redo 가 복원한 지점을 뷰포트 안으로 들여오고 그 변경 영역을 일시 강조하는 계약을 규정합니다. §20 의 커서 추종·§22 의 선택 드래그 가장자리 자동 스크롤에 이은 **셋째 뷰포트 write 경로**이며, 세 경로는 정의역이 분리됩니다(§23.6).

노출은 **뷰포트 전용 write 와 합성층 오버레이 렌더**로 이뤄집니다 — 편집 명령을 신설하지 않고 dispatch 를 경유하지 않으며(§20.4 7항과 같은 성질), 배치 술어·산식은 §20.2·§20.3 을 그대로 재사용합니다(§23.3).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/RevealGeometryResolver.kt:resolveRevealGeometry` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportCalculator.kt:computeBringIntoViewTransform`

관련 ADR: [ADR-0129](/Docs/Decisions/ADR-0129-되돌림지점의산출권위를복원전후문서identitydiff로)(대상 산출 권위 — 주 소유) · [ADR-0130](/Docs/Decisions/ADR-0130-UndoRedo프레임의뷰포트배치소유를커서추종에서되돌림노출로이전)(Undo·Redo 프레임의 배치 소유 이전과 산식 재사용) · [ADR-0131](/Docs/Decisions/ADR-0131-되돌림강조의채움페이드형상과시간축Layer소유)(강조의 채움 형상·색 역할·시간 축 소유) · [ADR-0132](/Docs/Decisions/ADR-0132-overlay겹침순서의겹침층모델과구문서reader관용정규화)(합성 순서 갈래 — 대조 항목 확장) · [ADR-0138](/Docs/Decisions/ADR-0138-0자되돌림대상의측정폭caret줄밴드와미해상침묵)(0 자 텍스트 대상의 밴드 폭·자리와 미해상 침묵) · [ADR-0139](/Docs/Decisions/ADR-0139-되돌림강조형상의element종류별정책과표시기하합성층소유)(강조 형상의 종류별 정책과 표시 기하의 합성층 소유) · [ADR-0140](/Docs/Decisions/ADR-0140-텍스트되돌림대상의실제로바뀐문자범위하나와사라진조각)(텍스트 대상의 입도 — 실제로 바뀐 문자 범위 하나와 사라진 조각) · [ADR-0141](/Docs/Decisions/ADR-0141-도형renderer의선폭여유입력과강조의원본기하유지)(도형 강조의 선 폭 여유 입력) · [ADR-0142](/Docs/Decisions/ADR-0142-되돌림대상의문서전역식별과비구조항목의요소우선)(대상 선택의 문서 전역 식별과 page 신설·삭제가 없는 항목의 요소 우선) · [ADR-0164](/Docs/Decisions/ADR-0164-페이지설정변경항목의되돌림대상페이지전체우선)(페이지 설정 변경 항목의 페이지 전체 우선)(§17).

### 23.1 트리거·채널 [계약]

**계기는 Undo·Redo dispatch 의 결과**입니다 — 포인터·키 이벤트 자체가 아니며, caret 좌표의 변화도 아닙니다(§20 의 트리거와 다른 축입니다). 되돌림을 일으킨 표면(하드웨어 Ctrl+Z·AppBar 버튼)은 계기를 가르지 않습니다. 복원이 문서를 실제로 바꾸지 않았으면 계기가 서지 않습니다(§23.2 공집합).

**채널은 단발 요청**이며 §16.3 페이지 점프 채널과 같은 요청–소비–clear 프로토콜을 씁니다 — 소비 지점이 배치·강조를 마치면 요청을 즉시 clear 하고, clear 되지 않은 요청은 다음 프레임에 재평가됩니다(§23.5).

**요청에는 연속 번호가 실립니다.** 대상 기술만으로는 같은 값의 연속 요청이 구별되지 않아, 값 동치로 conflate 하는 채널·effect 키가 둘째 요청을 삼킵니다 — 같은 도형을 두 번 옮긴 것을 두 번 되돌리면 대상 rect 가 같습니다. 연속 번호는 그 삼킴을 막아 **매 되돌림이 다시 발화**하게 하며, §23.4 취소·교체 규약의 전제입니다.

문서를 전환하면 미소진 요청은 폐기됩니다 — 구 문서의 대상이 새 문서의 좌표로 새지 않습니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/application/viewmodel/RevealRequest.kt:RevealRequest` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:revealRequest` · `:onRevealHandled`

### 23.2 대상 산출 권위 [계약]

대상은 **복원 전후 `Document` 의 identity diff** 로 산출합니다 — 되돌림 이력 entry 의 종류를 읽지 않고, 두 문서 인스턴스를 대조해 실제로 달라진 자리를 찾습니다. 그래서 커서를 옮기지 않는 손글씨·도형·이미지 되돌림도 같은 경로로 대상을 얻습니다.

- **`after` 는 재계산 전 문서**입니다 — 복원 대상 snapshot 의 문서이며, 전체 재-layout 산출이 아닙니다.
- **대상 축은 owner PermanentPage** 입니다 — 반환되는 page 식별자는 언제나 PermanentPage 의 것입니다. 오버플로 자식 EphemeralPage 의 식별자는 전체 재계산에서 재발급될 수 있어 대상으로 싣지 않으며, 이 한정으로 대상 page 가 복원 후 문서에서 해상되지 않아 배치가 §20.3 no-op ② 로 조용히 흡수되는 경로가 닫힙니다. 변경 요소가 표시되던 자리가 오버플로 자식이면 — 오버플로 page 위에 놓은 첫 요소가 그 page 를 PermanentPage 로 격상시킨 항목을 되돌려, 그 page 가 다시 EphemeralPage 가 되면서 요소가 사라진 경우 — 대상은 소유 PermanentPage 와 함께 그 자식의 **오버플로 자식 순번**(소유 page 의 자식 목록에서 0 기반 순번)을 싣습니다. 순번은 식별자가 아니며, 실제 표시 page 는 재계산 후 문서에서 그 순번으로 해상합니다 — 재계산은 자식 식별자를 순번 기준으로 재사용하므로 같은 내용에서 같은 자리를 가리킵니다.
- **요소와 문단은 문서 전역으로 식별합니다** — 다른 page 로 옮겨 간 요소는 떠난 page 의 변경이 아니라 도착 page 의 변경이고, page 만 옮긴 같은 문단(같은 인스턴스)은 변경이 아닙니다. 대조 색인은 두 문서에서 인스턴스가 다른 page 로만 만듭니다 — 같은 인스턴스인 page 에는 요소·문단이 드나들 수 없어 판정이 같고, 비용이 바뀐 page 수에 비례합니다.
- **page 신설·삭제가 없는 항목은 페이지 설정 변경을, 그다음 요소 변경을 먼저 찾습니다** — page 신설·삭제 항목은 한 문서의 PermanentPage 식별자가 다른 문서의 page(PermanentPage · EphemeralPage 전량) 어디에도 없는 항목입니다. 격상과 그 되돌림은 격상된 PermanentPage 가 EphemeralPage 의 식별자를 이어받아 양쪽 문서에 같은 식별자가 남으므로 이 항목이 아닙니다. 신설·삭제가 없으면 먼저 복원 전후 양쪽에 같은 식별자로 있는 PermanentPage 중 `pageSettings` 가 값으로 달라진 첫 page 를 찾아 그 **페이지 전체**를 대상으로 삼습니다 — 용지·방향·여백 변경이 같은 명령 안에서 새 치수 밖의 도형·이미지를 옮긴 항목도 사용자가 되돌린 조작은 페이지 설정이므로 옮겨진 요소가 아니라 페이지를 가리킵니다(한쪽이 EphemeralPage 인 격상·강등 항목은 이 판정에 들지 않습니다). 그런 page 가 없으면 복원 후 문서의 모든 page 를 문서 순서로 훑어 첫 요소 변경을 대상으로 삼고(두 문서가 같은 인스턴스로 공유하는 page 는 건너뜁니다), 없을 때만 아래 좁히기 우선순위를 적용합니다. 신설·삭제 항목은 이 단계 없이 좁히기 우선순위만 적용하므로, page 신설·삭제의 되돌림은 그 page 에 요소가 있어도 본문 영역 전체입니다(아래 영역 미정의 항).
- **좁히기 우선순위**는 복원 후 문서의 PermanentPage 를 문서 순서로 훑으며 overlay → flow → pageSettings 입니다. overlay 는 요소 식별자의 문서 전역 대칭차 · 인스턴스 상이 · 소유 page 상이를 합쳐 변경 요소를 모으고 **그 요소 자체**를 목록으로 싣습니다 — 복원 후에도 문서 어딘가에 있는 요소는 복원 후 인스턴스를(다른 page 로 옮겨 갔으면 도착 page 의 대상으로), 문서에서 사라진 요소(삽입의 되돌림)는 복원 전 인스턴스를 실으므로 화면이 문서에서 다시 찾지 않아도 됩니다. 세 조건이 모두 비어도 복원 전후 양쪽에 있는 요소의 합성 순서(겹침 층 → 층 안 목록 순서, §4.3)가 다르면 그 순서 대조의 이동 집합 — 한 요소의 회전이면 그 요소, 인접한 두 요소의 맞바꿈이면 두 요소, 그 밖이면 순서가 어긋난 구간 전체 — 을 변경 요소로 싣습니다(한쪽에만 있는 요소는 비교하지 않고, 다른 층 사이의 목록 위치 변화는 합성 순서가 같아 해당하지 않습니다). flow 는 **실제로 바뀐 문자 범위 하나**를 내면서 그 범위에서 사라진 (문자, 서식) 조각을 함께 싣습니다(아래 문자 범위 항). pageSettings 는 값 비교로 **페이지 전체**를 냅니다.
- **문자 범위는 바뀐 만큼입니다** — 한 page 의 복원 전후 문단 목록에서 다음 규칙으로 범위 하나를 냅니다.
  - 목록의 앞·뒤에서 **같은 문단**이 이어지는 만큼 걷어 낸 나머지가 변경 구간입니다. 같은 문단은 같은 식별자이면서, 같은 인스턴스이거나 내용 — 단락 서식과 (문자, 문자 서식) 열, 0 자 문단은 그 열 대신 서식 carrier — 이 같은 문단입니다. 식별자가 다르면 내용이 같아도 같은 문단이 아닙니다.
  - 변경 구간을 인접 문단 사이에 구분자 토큰을 둔 한 열의 (문자, 서식) 토큰으로 펼쳐 공통 앞·뒤를 걷어 냅니다 — 복원 후 쪽의 나머지가 범위이고 복원 전 쪽의 나머지가 사라진 조각입니다. 경계는 코드 포인트 경계로 맞춰 서로게이트 쌍을 가르지 않습니다. 범위 좌표는 복원 후 문서의 모델 좌표(문단 식별자 + UTF-16 오프셋)이며 레이아웃 좌표가 아닙니다 — 재계산은 문단의 텍스트와 식별자를 바꾸지 않으므로 재계산 후 문서에 그대로 질의됩니다.
  - 같은 식별자로 남은 문단 중 단락 서식이나 0 자 문단의 서식 carrier 가 다른 문단은 그 문단 전체를 범위에 합칩니다(여전히 하나의 범위) — 단락 서식은 문단 단위 속성입니다.
  - 변경 구간이 복원 후 쪽에 문단을 남기지 않으면(문단을 통째로 없애는 되돌림) 범위는 **삭제 지점** 한 점입니다 — 공통 앞 바로 다음 문단의 시작, 그런 문단이 없으면 남은 마지막 문단의 끝이며, 사라진 조각은 복원 전 구간 전체입니다.
  - 글자가 바뀌지 않는 문단 분할·병합(문단 중간의 줄바꿈 · 문단 경계에서 앞·뒤로 지워 두 문단을 잇는 편집)의 되돌림은 한 열에서 구분자 하나만 늘거나 줄어 범위가 문자 0 개로 접히며, **분할·병합 지점**의 한 줄이 강조됩니다(§23.5) — 뒤쪽 문단 조각을 통째로 칠하지 않습니다.
  - 한 항목이 떨어진 두 곳을 바꿨으면 둘을 덮는 범위 하나이며 사이의 무변경 텍스트도 범위에 듭니다. 범위의 크기에는 상한이 없습니다 — 큰 변경은 전 줄을 강조하고 첫 표시 page 의 줄로 착지합니다.
  - 내용이 같으면(인스턴스만 새것이고 문자 · 문자 서식 · 단락 서식이 같음) 텍스트 변경이 아닙니다.
  - 사라진 조각은 run 경계에서 자른 목록이며 문단 구분자는 싣지 않습니다 — run 이 통째로 사라졌으면 원 run 을, 일부만 사라졌으면 원 run 의 식별자·서식을 이은 측정 전용 run 을 싣습니다. 범위가 문자 0 개로 접힐 때의 밴드 폭 입력으로만 쓰입니다(§23.5).
- **대상은 좌표를 고르지 않습니다** — 요소의 `bounds` 는 변환 이전 기준 사각형이며(이동·회전·스케일은 `bounds` 를 바꾸지 않고 요소의 변환에 누적됩니다) 화면에 보이는 자리가 아닙니다. 대상은 무엇이 바뀌었는지(요소 · 오버플로 자식 순번 · 문자 범위 · 사라진 조각)만 운반하고, 자리와 형상은 재계산 후 문서에 대한 해상이 정합니다. 착지(§23.3)는 사각형 하나를 받습니다 — overlay 대상은 요소마다의 **표시 외접 사각형**(`bounds` 네 꼭짓점에 변환을 적용한 점들의 축 정렬 외접 사각형, [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) §3.9)의 합집합, 문자 범위는 첫 표시 page 의 줄 사각형 합집합(문자 0 개로 접히면 §23.5 의 caret 줄 밴드), 페이지 전체는 본문 영역입니다. 강조(§23.4)는 대상 종류별 표시 형상을 씁니다.
- **래퍼만 다르면 건너뜁니다** — page 인스턴스가 새 것이어도 overlay·flow·pageSettings 가 모두 같으면 대상이 아닙니다. 복원 경로의 전체 재계산과 일반 편집의 국소 reflow 가 서로 다른 재계산 세대를 남기므로, 이 규칙이 없으면 바뀌지 않은 page 가 거짓 대상이 됩니다.
- **영역이 정의되지 않는 대상은 대상 page 의 본문 영역 전체**입니다 — page 신설·삭제와 페이지 설정 변경, 그리고 흐름이 바뀐 page 에서 다른 page 로부터 옮겨 온 문단을 빼면 복원 후 문단이 하나도 남지 않는 경우가 이 갈래입니다.
- **대상은 하나**입니다 — 화면은 하나이므로 한 항목이 여러 page 를 바꿔도 하나만 냅니다. page 신설·삭제가 없는 항목에서는 페이지 설정 변경 → 요소 변경 → 텍스트 변경 순으로 먼저 대상이 되고(오버플로 page 위 첫 요소가 부모 page 의 흐름을 잘라 격상하는 항목처럼, 앞 page 에 텍스트 변경이 남아 있어도 뒤 page 의 요소가 대상일 수 있습니다), 그 밖에는 문서 순서 첫 대상입니다. 문자 범위는 한 page 의 흐름 안에서만 좁히므로, 여러 PermanentPage 의 흐름을 함께 바꾼 항목은 문서 순서 첫 page 의 범위만 강조됩니다.
- **공집합은 no-op** 입니다 — 문서가 실제로 달라지지 않은 복원(격상 실패 entry 등)과, 다른 변경 없이 내용이 같은 텍스트만 되돌린 복원은 요청을 만들지 않습니다.

**조합 취소(IME composing cancel)의 복원은 본 절의 계기가 아닙니다** — 같은 복원 형태(snapshot 복원 + 전체 재계산 + 성공 반환)를 쓰지만 다른 사건이며, 그 정의역 한정은 [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §10.4 가 소유합니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/editor/RevealTargetScanner.kt:computeRevealTarget` · `:movedByCompositionOrder` · `app/src/main/java/com/starpiece/docunote/domain/editor/RevealTextChangeRange.kt:changedTextRange` · `app/src/main/java/com/starpiece/docunote/domain/editor/RevealTarget.kt:RevealTarget` · `:RevealArea` · `app/src/main/java/com/starpiece/docunote/domain/document/model/PageElement.kt:displayBoundsEmu`

### 23.3 배치 산식 [위임]

배치는 §20.2 여백 밴드 술어와 §20.3 정렬 산식(`FOLLOW-Y′`)을 **그대로 재사용**합니다 — 본 절은 새 술어도 새 산식도 두지 않습니다. 대상 영역을 owner page-local 밴드로 환산해 §20.3 이 규정하는 같은 산출에 넘기며, `offsetX`·`scale` 보존(세로 축 단독 이동)·clamp 경유 불변식·CLAMP-FREE 3갈래·사각지대 2갈래를 모두 승계합니다.

산출 결과가 base 와 같으면 write 가 없습니다 — 대상이 이미 여백 밴드 안이면 화면은 움직이지 않습니다(§23.5). 대상 영역이 여백 밴드 높이보다 크면 한쪽 끝만 맞출 수 있습니다 — 영역 위쪽이 여백 밴드 위로 벗어나 있으면 위쪽을, 그렇지 않으면 아래쪽을 맞추며(§20.3 의 갈래 순서 — 위로 이탈을 먼저 판정합니다) 반대쪽 끝은 여백 밴드 밖에 남습니다(넘친 길이가 여백보다 크면 화면 밖). 최소 이동 배치의 귀결입니다.

base 분기는 §20.4 1항과 같습니다 — 사용자 변형이 있었거나 초기 배치가 지금의 발화 입력으로 이미 commit 됐으면 현재 `TransformState`, 아니면 초기 배치 산출(진입 뷰포트 앵커 포함)이 기준이며(§16.3 3항 · [ADR-0156](/Docs/Decisions/ADR-0156-래치거짓구간기준변환의초기배치반영판정)), write 가 실제로 일어난 프레임에서만 래치가 섭니다(§20.4 6항).

### 23.4 강조 렌더 [계약]

강조는 편집 화면 합성층의 **전용 Compose Layer** 가 그립니다 — content-anchored sub-Box(§6.1.1)의 형제 레이어로 z = 2.75 에 놓여 element 핸들(2.7)보다 위, 선택 하이라이트(2.8)·선택 핸들(2.9)·caret(3)보다 아래입니다. 배치는 `InputMode` 분기 **밖**의 always-on sibling 이므로 도형 도구·손글씨 도구가 무장한 상태에서도 같은 강조가 발화합니다.

**형상은 채움이며, 무엇을 채우는가는 대상 종류가 정합니다** — 테두리가 아니라 면을 칠하고, 되돌려진 면적을 가리키도록 대상의 표시 기하를 따릅니다.

| 대상 | 형상 |
|---|---|
| 텍스트 (문자 범위) | 해상된 줄 사각형 — 문자 0 개로 접힌 범위는 §23.5 의 caret 줄 밴드 |
| 페이지 전체 | 본문 영역 사각형 |
| 손글씨 획 | 획 경로의 **글로우** — 잉크 경로 산출을 그대로 쓰고, 펜 종류별 잉크 폭에 글로우 여유를 더한 폭으로 그 경로를 칠합니다. 필압 펜은 이미 폭이 인코딩된 outline 폐곡선을 채우면서 같은 편측 여유만큼 바깥으로 부풀립니다. 끝단·꺾임은 잉크와 같은 둥근 형태라 잉크의 둥근 끝이 글로우 밖으로 나오지 않습니다 |
| 도형 6종 | **자기 윤곽** — 도형 renderer 의 공개 렌더 호출에 강조 스타일 사본을 넘기고, 글로우 여유를 그 호출의 선 폭 여유 입력(§5.3)으로 함께 넘겨 그립니다. 사본은 선 색을 강조 색으로, 선 패턴을 실선으로, 채움을 강조 색의 단색 채움으로(원본에 채움이 없어도) 바꾸고 선 폭·cap·join 은 원본을 유지하며, 요소 식별자·기하·변환도 원본 그대로라 경로 캐시를 공유합니다. 여유는 선 두께에만 더해지고 화살촉 길이처럼 선 폭에 종속된 기하는 원본 선 폭으로 산출되므로, 강조 화살촉은 원본 촉을 여유만큼 두껍게 감싼 형상입니다. 도형 종류별 분기를 강조 쪽에 두지 않습니다 — 열린 도형(선·화살표)은 선 두께가, 닫힌 도형은 채움과 선이 형상이 됩니다 |
| 이미지 | **회전 사각형** — `bounds` 네 꼭짓점에 변환을 적용한 둘레 순서 4 점을 잇는 면 |

글로우 여유의 현행 값은 **총 폭 가산 6 pt**(편측 3 pt)입니다. 닫힌 도형은 채움과 선이 별개 그리기라 선 폭 안쪽 절반이 채움 위에 한 번 더 합성되어 윤곽 띠가 내부보다 진하게 보이며, 윤곽 강조로서 정상입니다.

**표시 형상을 만들지 못하면 그 요소의 표시 외접 사각형을 채웁니다** — 무발화가 아닙니다. 도형 기하가 그 종류의 최소 꼭짓점 수를 못 채우는 경우(렌더 호출은 그때 아무것도 그리지 않으므로 호출 전에 선판정합니다), 도형 renderer 가 없는 프레임, 경로를 내지 않는 펜 종류(지우개)가 이 갈래이며, 폴백 사각형은 기하 산출 시점에 함께 만들어 두어 그리기 시점에 산식을 돌리지 않습니다. 대상 요소가 여럿이면 각 요소를 같은 규칙으로 그립니다.

**기하는 한 번, 그리기는 프레임마다** — 경로·꼭짓점·폴백 사각형은 강조 대상·가시 page 목록·좌표 변환 입력이 바뀔 때만 산출하고, 프레임마다 도는 것은 알파를 곱한 그리기뿐입니다. 알파는 사각형·획·이미지 항에서는 재사용 페인트에, 도형 항에서는 스타일 사본(선 색 · 채움 색과 채움 알파)에 곱하며, 오프스크린 레이어를 잡지 않습니다.

**좌표 변환은 경로별 권위를 씁니다** — page-local EMU 를 content px 로 옮길 때 사각형과 이미지 꼭짓점은 위치 계산기(`PositionCalculator`)의 dpi 로, 획 경로와 글로우 폭은 Layer 가 받는 dpi 로, 도형은 도형 renderer 자신의 dpi 로 환산합니다. 앞의 두 dpi 는 같은 화면 density 에서 유래해 값이 같습니다. 모든 항의 기준은 **밴드 page** — 그 밴드가 표시되는 page — 입니다. 요소 항(폴백 사각형 포함)은 보통 owner page 이고, 격상의 되돌림으로 사라진 요소는 그 요소가 표시되던 오버플로 자식입니다(§23.2 대상 축 — 요소 좌표는 격상됐던 page 의 page-local EMU 이며, 격상은 오버플로 자식의 용지 설정을 그대로 이어받으므로 같은 자리의 오버플로 자식에 그대로 놓입니다). 본문 영역은 대상 page, 텍스트 줄은 그 줄이 표시되는 page(오버플로 자식일 수 있습니다)입니다. 사각형 항은 밴드 page 의 원점(§3.4 — 가시 `PageViewport` 가 운반한 가로·세로 두 성분)을 네 변에 가산한 content px 로 두고, 획·도형·이미지 항은 page-local px 로 두어 그리기 시점에 밴드 page 원점만큼 평행 이동합니다(`canvas.translate(o.x, o.y)`). 밴드 page 가 가시 page 목록에 없으면 그 page 의 항은 만들지 않습니다(culling). 요소는 owner page 왼쪽·위로 돌출할 수 있으므로(음수 page-local EMU — 손글씨는 페이지 밖으로 이어 그려지고, 도형·이미지는 조작 커밋이 잉크 경계를 페이지 안에 두지만 페이지보다 큰 축에서 페이지를 덮거나 기존 문서에서 페이지 밖 좌표로 열린다, [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §30) 변환은 그 값을 절단·거부 없이 받습니다 — 선택 하이라이트의 공용 변환 함수는 비음수 page-local 좌표를 전제로 하므로 강조 Layer 는 그 함수를 쓰지 않습니다. 강조는 요소 본체와 달리 owner page 사각형으로 잘리지 않습니다(선택 chrome 과 같은 규약).

색은 선택 하이라이트·element 선택 chrome 어느 것과도 역할이 겹치지 않는 별도 색 역할(`tertiary`)을 피크 알파와 함께 쓰며, 되돌림 강조는 조작 대상이 아니라 일시 통지라는 성격이 그 분리의 이유입니다.

**시간 축은 Layer 자신이 소유**합니다 — 요청은 시작 시각을 싣지 않고 대상만 기술합니다. 알파 계수는 피크 유지(hold) 구간 뒤 **선형** 감소(fade) 구간을 지나 0 이 되는 순수 곡선 함수 하나가 소유하고, 프레임 클록 루프가 그 함수를 구동합니다. 현행 값은 hold 400 ms · fade 400 ms(총 800 ms) · 피크 알파 0.30 입니다.

**취소·교체 규약**: 새 요청이 오면 강조 상태가 통째로 교체되고 진행 중이던 시간 축은 취소된 뒤 **알파 피크에서 다시 시작**합니다 — 잔여 알파를 이어받지 않으므로 연타의 매 회가 같은 밝기로 보입니다. 취소된 축은 종료 통지에 도달하지 않으며(도달하면 직전 대상이 새 대상을 지우는 경합이 됩니다), 자연 종료한 축만 강조 상태를 비웁니다.

**무효화 범위**: 알파 계수는 draw 람다 안에서만 read 되므로 재합성 없이 draw 만 다시 돕니다 — caret 가시성의 read 위치(§6.1.1)와 같은 형태입니다. 강조 Canvas 에는 **draw 무효화 격리 layer 를 부여하지 않습니다**(§10.2 의 격리 소비처에 이 Layer 가 없는 이유) — 가시 영역 이탈 후 복귀에서 다시 그려지지 않는 회귀가 같은 구조에서 재현될 수 있고, 본문 Canvas 의 재기록은 그쪽 자신의 격리가 이미 막습니다.

**매체 무오염**: 강조는 `RenderingPipeline` 밖의 합성층 레이어이므로 `renderDocument` / `renderPage` / `renderViewport` 만 경유하는 PDF·썸네일 출력에는 구조적으로 나타나지 않습니다(§12). 도형 강조의 renderer 호출은 편집 화면 전용 renderer 인스턴스에 대한 읽기 위임이지 파이프라인 진입점 호출이 아닙니다 — PDF·썸네일은 각자 renderer 인스턴스를 새로 만들어 쓰므로 경로 캐시도 공유하지 않습니다.

**조정 규약**: 지속 시간 두 값(hold·fade — 총 지속은 둘의 합이며 별도 상수를 두지 않습니다)과 피크 알파 한 값, 글로우 여유 한 값의 조정은 코드 상수에서 이뤄지며, 본 절의 수치 서술은 그 상수의 현행 값을 미러합니다(§20.6 여백 상수·§22 밴드 상수와 같은 조정 규약) — 조정 시 함께 갱신합니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/RevealHighlightLayer.kt:RevealHighlightLayer` · `:revealFadeFactor` · `:REVEAL_HOLD_MS` · `:REVEAL_FADE_MS` · `:RevealHighlightColors` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/RevealBandGeometry.kt:RevealBandShape` · `:revealBandShapes` · `:buildRevealDrawItems` · `:drawRevealHighlightContent` · `:revealHighlightShapeStyle` · `:REVEAL_GLOW_MARGIN_PT` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ShapeRenderer.kt:render`

### 23.5 무동작 규칙 [계약]

| 갈래 | 처분 |
|---|---|
| 요청 없음 | 평가 자체가 없습니다 |
| viewport 미측정 | 배치·강조 모두 건너뛰고 요청을 **소진하지 않습니다** — 측정되는 프레임에 재평가됩니다 (§20.3 no-op ① 과 같은 조건) |
| 문자 범위가 문자 0 개로 접힘 (해상되는 줄 사각형이 없음 — 글자를 없애는 되돌림(입력·붙여넣기의 Undo · 지우기의 Redo) · 문단 분할·병합의 되돌림 · 빈 문단 서식의 되돌림) | **미해상이 아닙니다** — 밴드로 해상해 배치·강조합니다. 높이·위치는 범위 시작 — 삭제 지점 · 분할·병합 지점 · 서식이 바뀐 빈 문단의 시작 — 의 caret 이 놓인 **현재 레이아웃의 줄**이며, caret 은 뒤쪽 친화(Downstream)로 질의하므로 그 지점이 soft-wrap 경계면 다음 줄의 시작이 자리입니다. 폭은 §23.2 가 운반한 **사라진 조각을 현재 측정 엔진으로 잰 값**(본문 폭 상한)이며, 밴드는 caret 에서 오른쪽으로 그 폭만큼이되 본문 오른쪽 끝을 넘지 않습니다. 사라진 조각이 없으면(문단 분할·병합의 되돌림 · 서식만 바뀐 빈 문단의 되돌림) 폭은 **본문 폭**이라 밴드는 caret 에서 본문 오른쪽 끝까지입니다. 오른쪽 끝이 왼쪽 끝 이하로 퇴화하면 그 줄의 본문 폭 전체로 대체해 폭 0 밴드를 만들지 않습니다. 밴드 page 는 caret 의 표시 page(오버플로 자식일 수 있습니다)이며, 밴드의 어느 좌표 성분도 복원 직전 레이아웃에서 오지 않습니다 — 이전 문서에서 오는 것은 텍스트와 서식뿐입니다. 측정은 줄바꿈을 고려하지 않는 단순 합이라 여러 줄 분량이 사라지면 본문 폭 상한에 걸립니다. 진단 채록은 이 갈래를 기하 미해상과 구별합니다 |
| 기하 미해상 (대상 page 가 현재 문서에 없음 · 오버플로 자식 순번이 소유 page 의 현재 자식 목록에서 해상되지 않음 · 접힌 범위의 caret 이 해상되지 않음 — 문단 식별자 소멸 포함) | 이동·강조 없이 채록한 뒤 요청을 **소진**합니다 — 고착을 만들지 않으며, 자리를 모를 때 다른 자리(페이지 전체 등)를 가리키지 않습니다 |
| 산출 결과가 base 와 동일 | 뷰포트 write 는 0 이지만 **강조는 발화**합니다 |

마지막 갈래가 강조를 발화시키는 것은 규범입니다 — "이미 화면 안이면 움직이지 않는다" 와 "무엇이 바뀌었는지 보인다" 는 별개 요구이며, 이동 없이 강조만 뜨는 것이 정확한 거동입니다.

공집합 대상(§23.2)은 요청 자체가 만들어지지 않으므로 이 표의 갈래에 들어오지 않습니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/RevealGeometryResolver.kt:resolveRevealGeometry` · `:RevealResolution` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas`

### 23.6 §20 과의 정의역 분리 [계약]

Undo·Redo 프레임의 뷰포트 배치 권위는 **본 절에 있습니다** — §20 은 §20.4 8 항 ⑨ 로 그 프레임의 write 를 비우고, 복원된 caret 의 좌표 변화는 추종의 계기가 되지 않습니다(§20.1). 복원 범위가 여러 문단이면 되돌림 영역 밴드와 복원 caret 밴드가 서로 다른 목표를 내므로, 두 경로가 같은 프레임에 순차로 쓰는 것을 구조적으로 막습니다.

본 절은 §20 의 **모드 게이트와 arming 을 복제하지 않습니다** — §20.1 의 모드 한정(§20.4 8 항 ④)과 문서당 첫 관측 억제(같은 항 ②)는 caret 추종의 성질입니다. 되돌림은 사용자가 명시적으로 일으킨 단발 사건이므로 모드와 무관하게 발화하고, 문서 진입 직후의 첫 되돌림에서도 발화합니다.

§22 의 선택 드래그 가장자리 자동 스크롤과도 정의역이 분리됩니다 — 그쪽은 포인터 체류를 계기로 제스처 경로가 여는 write 이며, 트리거·목적·write 경로가 모두 다릅니다.

### 23.7 모듈 용어 [위임]

→ §19.

---

## 24. 재열기 뷰포트 복원 [계약]

본 절은 문서를 다시 열 때(Library 재진입 · 앱 재실행 뒤 재열기 · 프로세스 사망 복귀)와 구성 변경 재생성에서 마지막으로 보던 지점을 화면 중앙에 두고 시작하는 계약을 규정합니다. 복원되는 것은 **위치뿐**이며 배율은 저장값 없는 진입과 같은 fit-whole 입니다.

뷰포트 변환은 여전히 EditorCanvas 의 composition 상태입니다(§12.1) — 영속되는 것은 **뷰포트 앵커**(§24.1) 하나이고, 앵커는 초기 배치의 목표점 입력으로만 들어옵니다(§24.4). 재열기와 재생성은 한 경로로 복원됩니다 — 이탈 캡처(§24.3) → 앱 수명 보유자 · 항목별 사이드카 → 새 composition 의 로드 경로 읽기 → 초기 배치 입력(§24.5). 앵커의 영속 · 수명은 [Library Spec](/Docs/Specs/library/docunote-library-spec) §15, 로드 경로의 읽기와 캡처 통지의 기록 결선은 [UI 조립 Spec](/Docs/Specs/ui-assembly/docunote-ui-assembly-spec) §9 가 소유하며, 본 절은 앵커의 산출(캡처)과 소비(해상 · 배치)를 규정합니다.

관련 ADR: [ADR-0154](/Docs/Decisions/ADR-0154-마지막뷰포트위치의앱로컬항목별사이드카영속과위치전용복원)(앵커 단위 · 위치 전용 복원 · 캡처 판정 — 주 소유) · [ADR-0155](/Docs/Decisions/ADR-0155-잔여재생성경로뷰포트위치의재열기영속경로복원)(재생성 경로의 같은 경로 복원) · [ADR-0156](/Docs/Decisions/ADR-0156-래치거짓구간기준변환의초기배치반영판정)(래치 거짓 구간의 기준 변환)(§17).

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/ViewportAnchor.kt:ViewportAnchor` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:captureViewportAnchor` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportCalculator.kt:computeInitialTransform` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas`

### 24.1 앵커 단위 [계약]

뷰포트 앵커는 세 값입니다.

| 필드 | 의미 |
|---|---|
| `pageId` | 뷰포트 중앙이 가리키던 페이지의 식별자 — 1차 해상 키 |
| `pageIndex` | 그 페이지의 `Document.pages` 평탄 순번(0 이상) — 식별자가 대상 문서에서 발견되지 않을 때의 폴백 키. 음수는 값 생성에서 거부됩니다 |
| `point` | 그 페이지의 page-local EMU 점 — 페이지 사각형 밖일 수 있으며 소비자가 clamp 합니다(§24.4) |

**배율을 담지 않습니다.** 화면 중앙은 center-pivot(§8.6 INV-D)에서 배율 불변 고정점이라 복원 offset 이 `목표 content 좌표 − 화면 중앙` 한 식으로 닫히고, page-local EMU 는 화면 밀도 · viewport 크기 · 페이지 가로 원점(§3.4)과 무관합니다 — 밀도가 바뀐 재생성 · 분할 화면 · 다른 viewport 크기에서도 같은 문서 지점을 가리킵니다. 값 타입은 `TransformState` 와 같은 domain 패키지에 있으며 Android 와 저장 형식을 알지 않습니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/ViewportAnchor.kt:ViewportAnchor`

### 24.2 캡처 산식 [계약]

`InputCoordinateResolver.captureViewportAnchor(document, transformState, viewportSize, dpi)` 가 앵커의 유일한 산출원입니다(§11.9.2).

- pivot 은 `ViewportPivot.center(viewportSize)` 입니다 — 렌더 forward 와 같은 pivot(§8.6 INV-D). 이 좌표를 `contentPixelToPageLocalEMU` 에 pointer 좌표로도, center-pivot provider 로도 그대로 넘깁니다 — 화면 중앙 자체를 hit-test 하는 호출이며 새 역변환 산식이 없습니다(입력 역변환 단일 권위).
- 그래서 캡처 점은 역변환 5단계의 page 사각형 clamp 를 그대로 받습니다 — 화면 중앙이 좁은 페이지 옆 회색 여백에 있으면 X 는 그 페이지의 좌 · 우 경계로 접힙니다. 이 손실은 수용됩니다 — 복원 배율은 fit-whole 이라 가로가 clamp 의 중앙 수렴에 흡수되므로(§24.4), 드러나는 것은 배율이 하한에 걸려 가로 pan 이 생기는 대형 용지뿐입니다.
- `pageIndex` 는 hit page 의 `Document.pages` 안 순번입니다 — hit 이 그 순회에서 나오므로 항상 발견됩니다.
- `null` 갈래는 셋입니다 — viewport 미측정(폭 또는 높이 ≤ 0), 빈 `Document.pages`, 화면 중앙이 누적 콘텐츠 세로 범위 밖(같은 `viewportSize` 로 `constrainTransform` 을 거친 변환에서는 생기지 않습니다).
- 넘기는 `viewportSize` 는 유효 viewport(소프트 키보드 축소 반영 — §11.9.1 "두 공간 규칙" 의 나머지 소비처)입니다. 캡처 순간 보이던 영역의 중앙이 앵커가 되고, 복원은 그 지점을 새 viewport 의 중앙에 둡니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:captureViewportAnchor` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportManager.kt:captureViewportAnchor` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportManager.kt:contentPixelToPageLocalEMU`

### 24.3 캡처 시점과 판정 [계약]

EditorCanvas 는 두 시점에 앵커를 **pull 캡처**합니다 — 합성 자리의 수명 주기 소유자가 내는 `ON_PAUSE`(편집 destination 백 스택 항목의 수명 — 앱 전환 · Library 로 이동 · 구성 변경 재생성 · 시스템 문서 선택기 진입에서 선행합니다)와 composition 이탈(뒤로 가기 · 재생성). 한 효과가 `ON_PAUSE` 관찰자와 이탈 처리기에서 같은 캡처 함수를 부르며, 캡처는 그 시점의 변환 · viewport 크기 · 사용자 변형 래치 · 문서 · dpi 를 fresh read 할 뿐 변환을 쓰지 않습니다 — 뷰포트 writer 가 아닙니다. 프레임마다의 비용은 없습니다.

판정은 순수 술어 `ViewportAnchorCaptureDecision.decide(userHasTransformed, hasRestoreAnchor, captured)` 이며 결과는 3갈래(`ViewportAnchorCaptureOutcome`)입니다. 효과는 그 결과만 집행합니다.

| 사용자 변형 래치 | 진입 앵커 | 캡처 결과 | 판정 | `onViewportAnchorCaptured` 통지 |
|---|---|---|---|---|
| 참 | 무관 | 앵커 | `Record` — 기록 | 그 앵커 |
| 참 | 무관 | `null` (방어 — 측정 전 · 빈 문서) | `Retain` — 유지 | 없음 |
| 거짓 | 있음 | — | `Retain` — 유지 | 없음 |
| 거짓 | 없음 | — | `Clear` — 지움 | `null` |

- 사용자 변형 래치는 제스처와 페이지 점프(요청을 소비할 때마다), 커서 추종과 되돌림 노출(뷰포트를 실제로 옮겼을 때만)이 세우는 값입니다(§16.3 5항 · §20.4 6항 · [UI 조립 Spec](/Docs/Specs/ui-assembly/docunote-ui-assembly-spec) §15.2). 래치가 거짓이면 이번 캡처는 진입 배치를 되읽은 것일 뿐 새 정보가 아닙니다.
- 진입 앵커가 있는 무조작 세션은 그 앵커를 재캡처로 덮지 않습니다 — clamp 를 거친 지점이 원 앵커를 덮으면, 사용자가 움직이지 않은 세션을 거칠 때마다 뷰포트가 표류합니다.
- 진입 앵커도 없는 무조작 세션(순수 fit-whole)은 지움을 통지합니다 — 손상돼 읽기에서 `null` 로 강등된 저장값도 여기서 정리됩니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:ViewportAnchorCaptureDecision` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:ViewportAnchorCaptureOutcome`

### 24.4 해상과 목표점 [계약]

`ViewportCalculator.computeInitialTransform(document, viewportSize, dpi, anchor)` 가 앵커를 소비하는 유일한 산출점입니다(§11.9.1). 앵커 유무를 호출부가 분기하지 않습니다 — "초기 배치" 는 한 함수입니다.

```
s       = TransformState.computeFitScale(vw, vh, W, H1)     // 앵커와 무관 — 진입 fit-whole
base    = IDENTITY.centered(vw, vh, W, H1, s)               // 목표점 = 첫 페이지 중앙
c       = 앵커 해상(document, anchor, dpi)                   // 아래 해상 순서 → content px (앵커 없음 · 빈 문서면 없음)
target  = c 없음 ? base
                 : base.copy(offsetX = c.x − Px,            // (Px, Py) = ViewportPivot.center(viewportSize)
                             offsetY = pageVerticalCenterOffsetY(c.y, 0f, vh))
result  = constrainTransform(document, target, viewportSize, dpi)
```

**해상 순서** — ① `pageId` 로 문서 안에서 찾습니다 ② 없으면 `pageIndex` 를 `[0, pages.lastIndex]` 로 clamp 한 순번의 페이지를 씁니다 ③ 그 페이지 위에서 `point` 를 페이지 사각형으로 clamp 합니다(`PointEMU.clampTo` — 역변환 5단계와 같은 산출점, §11.9.2) ④ page-local EMU 를 content px 로 옮깁니다(스칼라 변환 뒤 페이지 원점 가산 — §11.9.4 의 공유 산출점). 페이지가 하나라도 있으면 앵커는 언제나 어떤 페이지로 해상되며, 손상되었거나 다른 문서 구조에서 온 앵커에도 예외가 없습니다. 빈 `Document.pages` 는 측정 게이트가 `TransformState.IDENTITY` 로 먼저 끝냅니다. 앵커가 `null` 이면 결과는 앵커 없는 초기 배치 그대로입니다.

**목표점** — 가로는 `c.x − Px`, 세로는 §16.1 산식에 `pageTopPx = c.y` · `pageHeightPx = 0f` 를 넣은 값입니다 — 첫 페이지 중앙과 같은 원리(목표점 = pivot)를 앵커 지점에 적용하며, 새 산식 함수는 없습니다. 결과는 예외 없이 `constrainTransform` 을 지납니다.

귀결:

- 배율은 앵커와 무관합니다 — 확대 상태에서 캡처한 지점도 fit-whole 배율로 그 지점을 중앙에 두고 돌아옵니다.
- 여러 장 문서에서 첫 페이지 중앙 목표는 clamp 가 문서 top 을 화면 top 에 붙이는(top-pin) 값으로 수렴합니다. 앵커 목표도 같은 clamp 를 지나므로 첫 페이지 상단 근처 앵커는 같은 top-pin 으로, 마지막 페이지 하단 근처 앵커는 bottom-pin 으로 수렴합니다 — 중앙 배치가 불가하면 clamp 결과이며, 문서 앞머리에서 복원 진입과 저장값 없는 진입이 연속입니다.
- 가로 — fit-whole 배율에서는 문서 최대 폭이 가시 폭 안에 들어 가로가 clamp 의 중앙 수렴에 흡수됩니다. 앵커 X 가 결과에 살아남는 것은 배율이 하한(`TransformState.MIN_SCALE` = 0.25)에 걸려 가로 pan 이 생기는 경우, 곧 문서 최대 폭이 viewport 폭의 4배를 넘는 대형 용지뿐입니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportCalculator.kt:computeInitialTransform` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportManager.kt:computeInitialTransform` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:clampTo` · `app/src/main/java/com/starpiece/docunote/domain/layout/TransformState.kt:pageVerticalCenterOffsetY`

### 24.5 적용 — 초기 배치와 기준값 [계약]

- EditorCanvas 는 `restoreAnchor`(§12.1)를 초기 center write 의 `computeInitialTransform` 에 넘깁니다. 앵커가 있으면 **이 commit 이 곧 복원 배치**입니다 — fit-whole 배치를 먼저 commit 한 뒤 옮겨 가는 경로가 없으므로, 복원 배치는 초기 배치가 적용되는 바로 그 프레임에 적용됩니다. 초기 배치이므로 사용자 변형 래치를 세우지 않습니다.
- 앵커는 초기 배치 트리거(§16.3 3항의 발화 입력)에 들지 않습니다 — 캔버스가 합성되기 전에 확정된 불변 입력이기 때문입니다(편집 진입 호스트는 앵커를 문서 로드와 같은 경로에서 읽고, 결과가 나온 뒤에야 캔버스를 합성합니다 — [UI 조립 Spec](/Docs/Specs/ui-assembly/docunote-ui-assembly-spec) §9.1).
- 래치가 거짓인 동안 초기 배치 writer 가 다시 발화하면(초기 배치 기준 크기 · 문서 최대 폭 변화 — 분할 화면 진입 · 재측정) **진입 앵커**로 다시 배치합니다. 새 viewport 의 중앙에 같은 지점이 옵니다. 그 사이 앵커 앞 페이지 구성이 바뀌었으면 앵커 페이지로 이동합니다 — 앵커 없는 재발화가 첫 페이지로 돌아가는 것과 같은 부류이며 수용됩니다.
- 페이지 점프 · 커서 추종 · 되돌림 노출의 재산출 갈래도 같은 앵커로 산출합니다(§16.3 3항) — 재산출 값이 writer 가 곧 commit 할 값과 같아야 하기 때문입니다. 초기 배치가 지금의 발화 입력으로 이미 commit 된 뒤의 기준은 현재 변환입니다 — 앵커 재해상이 화면에 보이지 않는 기준을 만들지 않습니다.
- 진입 커서(문서 처음)의 caret 관측은 §20.1 억제 프레임(문서당 첫 non-null 키 관측 — arming)이 소진하므로, 커서 추종이 복원 위치를 첫 페이지로 끌어가지 않습니다.
- 사용자 변형 래치가 선 뒤로는 앵커가 배치에 관여하지 않습니다 — 초기 배치 writer 는 쓰지 않고, 세 writer 의 기준은 현재 변환입니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:CenterTriggerDecision` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:InitialPlacementBaseDecision`

### 24.6 관측 [계약]

DEBUG 빌드에서 `EditorCanvas` 태그로 두 로그를 남깁니다 — 실기기 판정의 근거입니다.

- **복원 배치 commit** — `restore anchor page#=<저장 순번 + 1> id=<페이지 id 앞 8자> y=<point.y EMU> fit=<배율> offsetY=<offsetY>`. 앵커가 있을 때 초기 배치 writer 의 commit 마다 `center basis=` 로그와 짝으로 남습니다. `page#` 는 앵커에 저장된 순번 그대로이며, 로그를 위해 해상 사본을 만들지 않습니다(해상은 §24.4 한 곳).
- **이탈 캡처 판정** — `anchor capture decision=<Record|Retain|Clear> trigger=<pause|dispose> page#=<순번 + 1 | ->`. `Record` 는 캡처된 앵커의 순번, `Retain` 은 진입 앵커의 순번(없으면 `-`), `Clear` 는 `-` 입니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas`

### 24.7 모듈 용어 [위임]

→ §19.

---

**문서 종료**
