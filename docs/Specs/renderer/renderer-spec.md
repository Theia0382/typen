# Renderer Spec

## 메타데이터

| 항목 | 내용 |
|------|------|
| Date | 2026-08-09 |
| Status | Draft |
| Scope | Renderer 시각화 동작 (단일 `renderPage` entry point / 합성 순서 / sub-renderer 분배 / 매체별 처리 / 좌표 공간 체인 / 가역 Viewport 변환 / 캐싱 / 순차 2블록 clip (텍스트·element 모두 page bounds) / page-by-page translate / 콘텐츠 캔버스 노드 extent 예산 / 페이지 배열 축(상하 · 좌우)과 전환 / 문서 렌더와 화면 표시 효과의 경계) |
| Bounded Context | `core/rendering` |
| Related | [Domain Model Spec](../domain-model/domain-model-spec.md), [LayoutEngine Spec](../layout-engine/layout-engine-spec.md), [Editor Spec](../editor/editor-spec.md), [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md), [Export Spec](../export/export-spec.md), [Library Spec](../library/library-spec.md) |

---

## 0. 표기 규약

본 명세의 의사코드와 산식 표기 규약입니다.

- **의사코드는 추상 표기**: 본 명세의 의사코드는 알고리즘 흐름을 추상적으로 표현하며, 실제 Kotlin 타입·문법을 전제하지 않습니다. `.copy()` / `subList()` / 산술 연산자 등은 의도를 드러내는 추상 표기이며, 실 구현의 타입 서명·null 처리·정밀도는 별도 영역입니다.
- **좌표 산식**: 변환 산식의 `scale` / `offset` / `dpi` 등은 실수(부동소수) 스칼라이며, EMU 좌표는 정수입니다. 코드에서 길이 · 좌표는 단위마다 값 타입 `Emu`(정수 EMU) · `Px`(매체 픽셀) · `Pt`(포인트)로 담기며([Domain Model Spec](../domain-model/domain-model-spec.md) §3.13.6), 산식의 `emu` · `px` 는 그 값의 수입니다. 산식에서 단위(EMU / px / point)는 각 식의 좌우 항목에 맞춰 해석합니다.
- **섹션 참조**: 같은 문서 안 섹션 참조는 `§N` plain 표기를 사용합니다. 외부 명세 참조만 링크를 사용합니다.
- **Kotlin 시그니처 블록**: `kotlin` 으로 표기된 블록은 인터페이스 계약(시그니처 + 의미)을 정의합니다. 본문 알고리즘 블록(언어 미표기)은 추상 의사코드입니다.
- **절 등급 표기**: 절 제목에 붙는 대괄호 표기는 그 절의 인용 자격을 가릅니다.
  - **[계약]** — 코드와의 일치가 실측 검증된 규범. 코드 대응 앵커를 병기하며, 구현·재구현의 근거로 인용 가능합니다.
  - **[목표 설계]** — 설계 의도. 코드와 일치하지 않을 수 있으며, 구현 근거로 인용해서는 안 됩니다.
  - **[위임]** — 정본을 타 문서로 넘기거나 참조 목록만 담는 절. 자체 규범을 갖지 않으므로 코드 대응 앵커를 두지 않습니다.

  무표기 절은 금지되며 예외는 문서 머리의 메타데이터 표와 본 절뿐입니다.
- **절 번호 안정**: 절 번호는 개정 간 안정 유지합니다. 재배열·번호 재사용을 금지하며 신설 절은 말미에 추가합니다 (코드 KDoc 의 무버전 인용 "Renderer Spec §N" 이 성립하기 위한 전제입니다).
- **불변식 ID 전역 유일**: 본 명세 자체 invariant ID 는 `INV-A`~`INV-F`(§8.6.2)·`JUMP-MAIN`(§16.1 — 상하 모드 사례 `JUMP-Y`)·`FOLLOW-2D`(§20.3 — 세로 성분 `FOLLOW-Y′`) 입니다. 모델 계층의 invariant ID(`I-*`)는 [Domain Model Spec](../domain-model/domain-model-spec.md) 이 정의하며 본 명세는 인용만 합니다.
- **타 모듈 책임 금지**: 타 모듈의 책임을 서술하지 않습니다. 책임 분배의 정본은 [Overview](../../Overview.md) 의 모듈 지도이며, 본 명세는 자기 모듈의 의존 관계를 §2.4 Outbound 로만 표현합니다.
- **코드 대응 앵커**: 심볼 기반(`{경로.kt:심볼}`)으로 적습니다. 라인 번호는 적지 않습니다. 경로는 코드 저장소 루트 기준입니다.

---

## 1. Overview [목표 설계]

### 1.1 목적 [목표 설계]

Typen 의 **Renderer 시각화 동작**을 정의합니다. 본 명세는 [Domain Model Spec](../domain-model/domain-model-spec.md) 의 정적 구조와 [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) 의 layout 결과 위에서 Renderer 가 책임지는 동작 — 매체 무관 단일 `renderPage` entry point, Page 단위 합성 순서, sub-renderer 분배 (Text / Stroke / Shape / Image / Background), 매체별 처리 (Screen / PDF / Thumbnail), EMU ↔ pixel/point 변환, 좌표 공간 체인과 가역 Viewport 변환, 캐싱, page-by-page translate (Canvas content 좌표계 안 page 별 좌표계 분리) — 을 다룹니다.

본 명세는 Renderer 의 시그니처 / 합성 알고리즘 / 좌표·변환 계약에 한정합니다. 다음은 별도 명세 영역입니다 (§14 참조).

- Domain Model 정적 구조 (클래스 / invariant) — [Domain Model Spec](../domain-model/domain-model-spec.md)
- LayoutEngine 동적 알고리즘 (Layout / Reflow / Promotion atomicity / Hit Test / 캐싱) — [LayoutEngine Spec](../layout-engine/layout-engine-spec.md)
- Editor 사용자 입력 → 모델 변경 — [Editor Spec](../editor/editor-spec.md)
- `.typen` 직렬화 형식 — [.typen 형식 Spec](../file-format/file-format-spec.md)
- Library 모듈 (인덱스 · 썸네일의 생성 시점 · 캐시 · 무효화) — [Library Spec](../library/library-spec.md)
- PDF 출력 (PDF 문서 생성 시퀀스 · 페이지 박스 · 스레드와 실패 처분) — [Export Spec](../export/export-spec.md) (Renderer 와의 협력만 §12.2 에 명시)
- 테스트 전략 (렌더 기준 비교 등) — [테스트 전략](../../QA/테스트전략.md)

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

코드 대응: `app/src/main/java/com/starpiece/typen/core/rendering/DefaultPageRenderer.kt:DefaultPageRenderer`

### 1.3 핵심 설계 원칙 [목표 설계]

- **단일 entry point (`renderPage`)**: 매체 무관 동일 함수. 매체별 차이는 `RenderMediaContext` (래스터 DPI / dirtyRect / target) 으로만 표현 — 텍스트 측정 격자는 매체 무관 정준 DPI([Overview](../../Overview.md) §5.2)라 `RenderMediaContext` 의 인자가 아님. 획 · 이미지 원본은 같은 문맥이 운반하는 원본 조회(`bodies`)에서 읽는다(§26). 매체별 캔버스 변환 트릭 (canvas pre-translate 등) 사용 안 함.
- **Input only consumer**: Renderer 는 Domain Model + LayoutEngine 결과 + 매체 컨텍스트의 함수. Renderer 는 모델을 변경하거나 LayoutEngine 알고리즘을 수행하지 않음. line break / 문단 블록 오프셋 / line-local baseline (`PageTextSlice.topYInContent` · `ParagraphLineLayout.baselineOffset`) 은 LayoutEngine 의 cache 결과를 그대로 사용.
- **Page 가 영속 모델의 1차 시민**: PermanentPage / EphemeralPage 모두 Document.pages 의 평탄 sequence. Renderer 는 sequence 를 순회하며 각 Page 에 동일 `renderPage` 를 호출. EphemeralPage 의 `flowRange` viewport 도출은 부모 PermanentPage lookup 으로만 표현 (캔버스 변환 0).
- **합성 순서 결정론**: Background → TextFlow → overlays. overlays 는 합성 순서 — `zOrder`(겹침 층 값: 도형·이미지 0 · 손글씨 1) 오름차순, 같은 층 안은 `overlays` 리스트 순서(stable) — 로 그리므로 전체 겹침은 텍스트 < 도형·이미지 < 손글씨다. 합성 순서의 유일 권위는 domain 합성 함수 `inCompositionOrder` 이며([Overview](../../Overview.md) §5.2) Renderer 는 정렬 규칙을 따로 두지 않는다 (§4.3). 매체 무관 동일.
- **EMU 입력 / 매체별 출력**: Renderer 의 input 좌표는 EMU. 매체별 단위 (screen px / PDF point / thumbnail px) 래스터 변환은 `RenderMediaContext.dpi`(래스터 DPI) 만으로 결정. 입력 EMU 를 만든 텍스트 측정은 정준 DPI 에서 수행되어 LayoutEngine 결과로 들어오므로, 래스터 DPI 는 line 격자를 바꾸지 않음.
- **좌표 변환 단일 권위**: page-local EMU ↔ 매체 px 의 스칼라 변환 권위는 길이 값 타입 `Emu` · `Px` 의 환산 멤버 `Emu.toPx(dpi)` · `Px.toEmu(dpi)` (§8.4), page-local px 을 content px 공간의 제자리로 옮기는 **페이지 원점 병진**(주축 누적 · 교차축 문서 최대 길이 중심축 정렬 — 페이지 배열 축 §25)의 산출 권위는 `ViewportManagerImpl` (§3.4·§11.9.4 — 기존 구현체 안의 단일 순회, 캐시 없음), content px ↔ screen px 의 zoom/pan 변환 권위는 `TransformState` (§8.6). 이 권위들 외 신규 변환 layer 를 도입하지 않음 (§8.6 INV-F).
- **Sub-renderer SRP**: Text / Stroke / Shape / Image / Background 각각 독립 인터페이스. 새 element 종류는 sub-renderer 인터페이스·구현 추가와 함께 분배 갈래 · `DefaultPageRenderer` 생성자 인자 · 렌더 스택 조립 함수(Editor · PDF · 썸네일 공통 — §11.10)를 고친다 — 분배는 포괄 갈래 없는 분기라 누락이 컴파일 오류로 드러난다. 전체 지점은 [element 종류 추가 가이드](../../Guidelines/element종류추가가이드.md).
- **문서 모델과 레이아웃의 순수성**: Renderer 인터페이스는 Android 를 쓰는 `core/rendering` 에 있다 (`app/src/main/java/com/starpiece/typen/core/rendering/`). Renderer 자체는 Android Canvas / Paint / Path API 를 사용한다. `document` 와 `viewport` (Document / Page / TextFlow / Paragraph / 길이 값 타입 `Emu` · `Px` · `Pt` / `TransformState`) 은 플랫폼 의존 0.
- **PDF 시각 동등성**: Screen / PDF / Thumbnail 모두 동일 entry point + 동일 LayoutEngine cache + 동일 폰트 + 동일 결정론적 Brush 사용. 매체별 차이는 래스터 DPI 만 — 측정은 정준 DPI 라 line 격자 · 쪽수까지 매체 공통.

### 1.4 관련 명세 [위임]

본 명세는 다음 세 spec 의 정의를 1차 참조합니다. 본 명세 안에서 세 spec 의 정의를 재명세하지 않으며, 시그니처와 결과 cache 만 사용합니다.

- [Domain Model Spec](../domain-model/domain-model-spec.md) — `Document`, `Page` (sealed: `PermanentPage` / `EphemeralPage`), `TextFlow`, `FlowRange`, `Paragraph`, `Run`, `PageElement` (sealed: `StrokeElement` / `ShapeElement` / `ImageElement`), `PageSettings`, `RectEMU`, `PointEMU` 정의. 길이 값 타입 `Emu` · `Px` · `Pt` (단위 상수 · 스칼라 환산 — §3.13.6) 의 계약, `TransformState` (zoom/pan 가역 변환) 의 플랫폼 무관 위치
- [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) — `LayoutEngine.computeContentArea`, `LayoutEngine.getLineLayout`, `ParagraphLineLayout`, `TextMeasurement` 시그니처 및 캐시 의미. page-local EMU / TextBlock-local EMU 좌표 공간 정의 (변환은 호출자 위임)
- [Editor Spec](../editor/editor-spec.md) — cursor / selection 의 Domain 식별자 표현. cursor / selection / 조합 구간 시각화 레이어(`CursorLayer`·`SelectionLayer`·`ComposingUnderlineLayer`, `app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/`)의 draw 는 본 명세 밖이다 — 본 명세는 그 레이어들의 합성 위치와 좌표 공간(§6.1.1)만 규정하며, 식별자 → RectEMU 매핑은 LayoutEngine `resolveCaretPosition` / `resolveSelectionBounds` 로 위임된다 (§18.1). §5.5 element 좌표 산술 책임 경계 (Domain 은 좌표 미해석 — §8.6 과 직교 분담)

### 1.5 좌표계 / 단위 (좌표 공간 6단계 체인) [계약]

Renderer 의 좌표는 6 단계 공간 체인으로 정의됩니다. 인접 공간 사이의 각 변환은 단 하나의 권위(SSoT)를 가지며, 어떤 모듈도 인접 변환을 손으로 재구현하지 않습니다. 체인의 형식 정의는 §8.5, 가역 Viewport 변환 계약은 §8.6 입니다.

| 공간 | 단위 | → 다음 공간 변환 | 변환 권위 (SSoT) | 가역성 |
|------|------|------------------|------------------|--------|
| **Domain EMU** | EMU (Document 절대) | 문단 배치로 TextBlock-local EMU 산출 | LayoutEngine ([LayoutEngine Spec](../layout-engine/layout-engine-spec.md)) — 변환이 아니라 배치 | (도메인) |
| **TextBlock-local EMU** | EMU (정의: [Overview](../../Overview.md) §5.6, 가산 규칙 정본: [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §1.4) | contentArea.top 가산 → page-local EMU | `LayoutEngine.computePageTextSlice` (배치 Y 생산) + `LayoutEngine.computeContentArea` (원점 생산) | 정/역 (감산) |
| **page-local EMU** | EMU (page 좌상단 = `(0, 0)`) | `Emu.toPx(dpi)` + 페이지 원점 병진 → content px | `Emu.toPx` (§8.4) 스칼라 + 페이지 원점 `ViewportManagerImpl` 산출 (§3.4). 화면 레이어가 page-local 점 · 사각형을 content px 에 놓을 때는 위치 합성 함수 `PointPx.fromPageLocal` · `RectPx.fromPageLocal` (원점 가산과 환산을 한 번에 — §8.5.1) | 정/역 (원점 감산 + `Px.toEmu(dpi)`) |
| **content px** | px (dpi 기준, zoom 무관) | `× TransformState.contentToScreen` → screen px | `TransformState.contentToScreen` / `screenToContent` (§8.6) | **정/역 가역 — §8.6 INV-E** |
| **screen px** | px (viewport 좌표) | Compose graphicsLayer / pointerInput 좌표 | Compose framework (graphicsLayer — §6.1) | (framework) |
| **Compose Offset** | px (pointerInput event) | 입력 진입 (역변환 시작점) | — | (입력 진입) |

| 매체 출력 단위 | 공식 | 비고 |
|----------------|------|------|
| Screen 출력 단위 (px) | `px = emu / 914400 * dpi` | `dpi` 는 디바이스 density |
| PDF 출력 단위 (PDF point) | `point = emu / 12700` | 1pt = 1/72 inch, 12,700 EMU = 1 PDF point |
| Thumbnail 출력 단위 (px) | `px = emu / 914400 * dpi` | 매체 DPI 는 [Overview](../../Overview.md) §5.2 SSoT 표 (PDF·썸네일 72f 고정, 화면 density×160) — 정의 위치 §8.2 |
| 변환 상수 SSoT | `app/src/main/java/com/starpiece/typen/document/Length.kt:Emu` (동반 객체) | `Emu.PER_INCH = 914,400`, `Emu.PER_PT = 12,700`, `Emu.PER_CM = 360,000` |

손글씨 획의 원본 · LOD 점은 element 원점(`bounds` 좌상단) 기준 상대 EMU 다 — 점 열(`StrokePointSource`)이 원점과 상대 좌표를 정수 EMU(`Emu`)로 한 번 더해 page-local EMU 를 내고, 그 값이 위 체인의 page-local EMU 단계로 들어간다([Domain Model Spec](../domain-model/domain-model-spec.md) §12.2 I-SP2). 렌더러는 원점 · 상대 좌표를 따로 변환해 더하지 않는다 — 예외는 화면 전용 강조 글로우 하나다(§23.4).

Renderer 는 래스터 DPI 를 보유하지 않고 렌더 호출마다 매체 문맥(`RenderMediaContext.dpi`)에서 읽습니다 — 한 프레임의 dpi 출처는 매체 문맥 하나입니다(§8.2). EMU 환산은 `document` 루트의 길이 값 타입 멤버(`Emu.toPx` · `Pt.toPx` 등)를 그대로 부릅니다 (DRY / SSoT). 페이지 원점은 Renderer 가 산출하지 않고 `PageViewport` 로 전달받아 적용만 합니다 (§3.4) — PDF 는 page 마다 전용 표면이라 원점 병진이 없고, Thumbnail 은 첫 page 단독 표면이라 원점이 `(0, 0)` 입니다. content px ↔ screen px 의 zoom/pan 변환은 `viewport` 모듈의 `TransformState` (Android 타입 의존 0) 가 유일 권위이며, Screen 매체에서만 적용됩니다 (PDF / Thumbnail 은 content px = 매체 px 로 zoom/pan 무관).

코드 대응: `app/src/main/java/com/starpiece/typen/document/Length.kt:Emu` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportManager.kt:ViewportManagerImpl` · `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:TransformState`

---

## 2. 의존 인터페이스 [목표 설계]

### 2.1 Domain Model 입력 [목표 설계]

Renderer 는 [Domain Model Spec](../domain-model/domain-model-spec.md) 의 다음 클래스를 입력으로 받습니다.

- `Document` — `renderPage` · `renderViewport` 가 페이지와 함께 받는 문서(표시 슬라이스 산출의 입력)
- `Page` (sealed: `PermanentPage` / `EphemeralPage`) — `renderPage` 의 입력
- `PermanentPage.flow.paragraphs` — TextFlow 합성 입력
- `PermanentPage.ephemeralPageIds` — Document.pages 의 평탄 sequence 와 일관된 자식 chain (Renderer 는 sequence 만 순회)
- `EphemeralPage.flowRange` — 부모 `flow.paragraphs[startParaIndex, endParaIndex)` viewport
- `Page.pageSettings` — Background 산출 / contentArea 산출 / DPI 기반 좌표 변환 입력
- `Page.overlays` — overlay 합성 입력 (합성 순서는 §4.3)
- `Run.format`, `Paragraph.format` — TextRenderer 의 Paint 산출 입력

Renderer 는 모델을 변경하지 않습니다. 모든 입력은 immutable 로 가정합니다.

### 2.2 LayoutEngine 결과 (Layout cache) [계약]

Renderer 는 [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) 의 다음 API / cache 를 호출합니다.

| API / cache | 호출 시점 |
|-------------|----------|
| `computeContentArea(pageSettings)` | Page 의 contentArea (margins 적용 후 텍스트 영역) 산출 |
| `getLineLayout(document, paragraphId, contentWidthEmu)` | Paragraph 의 line layout (line break + line height + baseline + 줄 가로 배치 — 줄 시작 X · 양쪽 정렬 간격 · 분배 단위) 조회 — 캐시 hit 우선 |
| `computePageTextSlice(document, pageId)` | Page 가 표시하는 문단별 line 범위·배치 Y·부분 높이(`PageTextSlice.entries`) 조회 — 렌더 / hit-test / caret·selection 이 공유하는 표시 슬라이스의 단일 생산자 (§3.3·§4.2) |
| `ParagraphLineLayout` 결과 | 각 line 의 `segments` / `lineHeight` / `baselineOffset` / `width` 와 줄 가로 배치 `startX` / `justifyGap` / `justifyUnitStarts` / `visualWidth` (§5.1) |

Renderer 는 LayoutEngine 의 `applyTextFlowChange` / `promote` 등 모델 변경 API 는 호출하지 않습니다. 조회 전용 query API 3종 (`computeContentArea` / `getLineLayout` / `computePageTextSlice`) 만 사용합니다.

코드 대응: `app/src/main/java/com/starpiece/typen/core/rendering/DefaultPageRenderer.kt:render`

### 2.3 Android Canvas / Paint / Path [목표 설계]

Renderer 는 Android `Canvas`, `Paint`, `Path`, `Matrix`, `Typeface` API 를 직접 사용합니다. Sub-renderer 별 사용 API:

| Sub-renderer | 주요 API |
|--------------|---------|
| TextRenderer | `Canvas.drawText`, `Paint`, `Typeface.CustomFallbackBuilder`, `Paint.getFontMetrics` |
| StrokeRenderer | `Canvas.drawPath`, `Path`, `Paint` (FILL / STROKE) |
| ShapeRenderer | `Canvas.drawPath`, `Canvas.drawRect`, `Canvas.drawOval`, `Path`, `Paint` |
| ImageRenderer | `Canvas.drawBitmap`, `Bitmap`, `Matrix` |
| BackgroundRenderer | `Canvas.drawColor`, `Canvas.drawLine`, `Paint` |

PDF 매체에서는 `Canvas` 가 `PdfDocument.Page.getCanvas()` 로 반환된 Canvas 인스턴스이며, 동일 API 호출이 PDF stream 으로 기록됩니다. Thumbnail 매체에서는 Bitmap-backed Canvas 를 사용합니다.

Screen 매체에서는 추가로 편집 캔버스의 변환 layer(Compose 명시 GraphicsLayer)가 content px ↔ screen px 의 zoom/pan 변환을 GPU layer 수준에서 합성합니다 (§6.1 / §8.6). 변환 layer 는 Canvas drawCall 의 page-local 변환과 직교하며 (§8.5 의 2단계 분리), Renderer 의 `renderViewport` / `renderPage` 시그니처에는 노출되지 않습니다 (매체 무관 단일 진입점 보존).

### 2.4 Outbound — 의존하는 타 모듈 API [계약]

아래 `LayoutEngine.*` 행은 역할 타입으로 받는다 — 페이지 렌더(`DefaultPageRenderer`)는 표시 슬라이스 · contentArea · line layout 만 쓰므로 `PageTextLayout`, caret · 선택 · 측정 질의 소비자(되돌림 강조 기하 · 뷰포트 앵커 해상)는 `TextGeometryQuery` 를 받는다. 두 역할은 같은 `LayoutEngine` 인스턴스가 구현한다([ADR-0256](../../Decisions/ADR-0256-LayoutEngine은역할인터페이스의합성으로두고소비자는쓰는역할타입만받는다.md)).

| 의존 API | 소유 | 코드 대응 |
|---|---|---|
| `LayoutEngine.computePageTextSlice(document, pageId)` | [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) | `app/src/main/java/com/starpiece/typen/document/LayoutEngine.kt:computePageTextSlice` |
| `LayoutEngine.computeContentArea(pageSettings)` | [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) | `app/src/main/java/com/starpiece/typen/document/LayoutEngine.kt:computeContentArea` |
| `LayoutEngine.getLineLayout(document, paragraphId, contentWidthEmu)` | [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) | `app/src/main/java/com/starpiece/typen/document/LayoutEngine.kt:getLineLayout` |
| `LayoutEngine.resolveCaretPosition(document, paragraphId, charOffset, affinity)` | [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) | `app/src/main/java/com/starpiece/typen/document/LayoutEngine.kt:resolveCaretPosition` |
| `LayoutEngine.resolveSelectionBounds(document, start…, end…)` | [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) | `app/src/main/java/com/starpiece/typen/document/LayoutEngine.kt:resolveSelectionBounds` |
| `LayoutEngine.measureRunsWidth(runs)` (§23.5 — 문자 0 개로 접힌 텍스트 되돌림 대상의 밴드 폭 = 사라진 조각의 측정 폭) | [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) | `app/src/main/java/com/starpiece/typen/document/LayoutEngine.kt:measureRunsWidth` |
| `Document` / `Page` / `PermanentPage` / `EphemeralPage` / `TextFlow` / `Paragraph` / `Run` / `PageElement` / `RectEMU` / `PointEMU` · `PageElement.displayBoundsEmu()` (변환이 반영된 표시 rect — §23.2 착지 사각형의 재료, 정의는 [Domain Model Spec](../domain-model/domain-model-spec.md) §3.9) | [Domain Model Spec](../domain-model/domain-model-spec.md) | `app/src/main/java/com/starpiece/typen/document/model/Document.kt:Document` · `app/src/main/java/com/starpiece/typen/document/model/PageElement.kt:displayBoundsEmu` |
| `PageElement.inCompositionOrder(elements)` (§4.3 — overlay 합성 순서의 유일 권위. overlay hit-test · 순서 조정 · §23.2 되돌림 대조가 같은 함수를 공유한다) | [Domain Model Spec](../domain-model/domain-model-spec.md) §3.9 | `app/src/main/java/com/starpiece/typen/document/model/PageElement.kt:inCompositionOrder` |
| 길이 값 타입 `Emu` · `Px` · `Pt` 와 그 환산 멤버 `Emu.toPx(dpi)` · `Px.toEmu(dpi)` · `Pt.toPx(dpi)` (EMU ↔ 매체 단위 스칼라 변환 — 렌더러의 입력 좌표 · 길이는 `Emu`, 그리는 길이는 `Px`, 선 두께는 `Pt`) | [Domain Model Spec](../domain-model/domain-model-spec.md) §3.13.6 | `app/src/main/java/com/starpiece/typen/document/Length.kt:Emu` · `app/src/main/java/com/starpiece/typen/document/Length.kt:Px` · `app/src/main/java/com/starpiece/typen/document/Length.kt:Pt` |
| `TransformState` (content px ↔ screen px 가역 변환 — 계약 소유는 본 명세 §8.6) | 본 명세 | `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:TransformState` |
| `ViewportAnchor` (뷰포트 앵커 값 타입 — 페이지 id · 평탄 순번 · page-local EMU 점. `TransformState` 와 같은 `viewport` 모듈이며 계약 소유는 본 명세 §24) | 본 명세 | `app/src/main/java/com/starpiece/typen/viewport/ViewportAnchor.kt:ViewportAnchor` |
| `TextViewportAnchor` · `ViewportHoldAnchor` (페이지 명령 뒤 화면 유지의 앵커 값 타입 — 내용 기준 앵커(문단 · offset · affinity · caret 사각형 왼쪽 위에서의 page-local 차이)와, page 앵커 + 내용 앵커의 쌍. `ViewportAnchor` 와 같은 `viewport` 모듈이며 계약 소유는 본 명세 §24.8) | 본 명세 | `app/src/main/java/com/starpiece/typen/viewport/ViewportHoldAnchor.kt:TextViewportAnchor` · `app/src/main/java/com/starpiece/typen/viewport/ViewportHoldAnchor.kt:ViewportHoldAnchor` |
| `ScreenDensity` (density ↔ DPI 등식) | [Overview](../../Overview.md) §5.2 SSoT 표 | `app/src/main/java/com/starpiece/typen/viewport/ScreenDensity.kt:ScreenDensity` |
| `BrushProfile.calculateWidth` (Brush 종류별 굵기 산출 정책) | [handwriting Spec](../handwriting/handwriting-spec.md) | `app/src/main/java/com/starpiece/typen/document/BrushProfile.kt:calculateWidth` |
| `BrushPathBuilder.buildPath(points, penType, baseWidth, strokePathGenerator, reusablePath)` (§23.4 — 획 글로우가 잉크와 같은 경로를 재사용) | [handwriting Spec](../handwriting/handwriting-spec.md) §5.4 | `app/src/main/java/com/starpiece/typen/core/rendering/handwriting/rendering/BrushPathBuilder.kt:buildPath` |
| `ShapeType` / `ShapeStyle` | [shape Spec](../shape/shape-spec.md) | `app/src/main/java/com/starpiece/typen/document/ShapeType.kt:ShapeType` |
| `LineStyle.MITER_LIMIT` (§5.6 — 선 Paint 의 `strokeMiter`. 배치 판정의 선 잉크 돌출 산식과 같은 miter 한도) | [shape Spec](../shape/shape-spec.md) §2.8 | `app/src/main/java/com/starpiece/typen/document/ShapeStyle.kt:MITER_LIMIT` |
| `ElementTransform.transformedCorners(bounds)` (§23.4 — 이미지 강조의 회전 사각형 꼭짓점, 둘레 순서) | [shape Spec](../shape/shape-spec.md) §2.6 | `app/src/main/java/com/starpiece/typen/document/ElementTransform.kt:transformedCorners` |
| `ImageBitmapCache` (원본 · LOD 비트맵 — PDF · 썸네일은 동기 `get`, 화면은 기다리지 않는 `screenOriginal`) · `ScreenOriginal` | [image Spec](../image/image-spec.md) §5.3 · §13 | `app/src/main/java/com/starpiece/typen/core/rendering/image/cache/ImageBitmapCache.kt:ImageBitmapCache` |
| `BodyLookup` (원본 조회 — `peek` · `require`) · `StrokePointSource` (그릴 점 열) · `StrokeLod` / `ImageLod` · `BodyUnavailableException` (§26) | [Domain Model Spec](../domain-model/domain-model-spec.md) §12 | `app/src/main/java/com/starpiece/typen/document/BodyLookup.kt:BodyLookup` · `app/src/main/java/com/starpiece/typen/document/StrokePointSource.kt:ofAbsolute` |
| `LinePaintConfigurator` (본 명세 자체 소유 — §5.6) | 본 명세 | `app/src/main/java/com/starpiece/typen/core/rendering/util/LinePaintConfigurator.kt:LinePaintConfigurator` |
| `EditorViewModel.lastOutcome` / `ExecutionOutcome.isMoveCursorCoordinateUnresolvable()` (§20.1 제외 경로 판별 — 탭 dispatch 가 커서를 찍은 지점에 놓았는지) | [Editor Spec](../editor/editor-spec.md) §13.5·§24.5 | `app/src/main/java/com/starpiece/typen/domain/editor/ExecutionOutcomeReasons.kt:isMoveCursorCoordinateUnresolvable` |
| `RevealTarget` / `RevealArea` (되돌림 대상 — §23.2 가 소비하는 산출값) · `EditorViewModel.revealRequest` / `:onRevealHandled` (§23.1 단발 요청 채널의 생산·소진 표면) | [Editor Spec](../editor/editor-spec.md) §10.4·§13.5 | `app/src/main/java/com/starpiece/typen/domain/editor/RevealTarget.kt:RevealTarget` · `app/src/main/java/com/starpiece/typen/application/viewmodel/EditorViewModel.kt:revealRequest` |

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
 * 매체별 렌더링 파라미터 — 매체 차이와 그 렌더가 읽는 원본 출처. 동일 renderPage 가 매체에 따라 다르게 동작하는 유일한 입력.
 *
 * @property target 매체 종류 (Screen / Pdf / Thumbnail)
 * @property dpi 매체의 래스터 dot-per-inch. EMU → 매체 단위 래스터 변환의 유일한 스칼라 — 텍스트 측정 격자는 정준 DPI 이며 이 값과 무관하다.
 * @property bodies 렌더하는 문서의 원본 조회 — 그 문서와 한 쌍인 본문 저장소. 기본값이 없다 (§26).
 * @property dirtyRect 변경된 Page-local 영역 (EMU). null 이면 전체 재렌더. 부분 재렌더 시 sub-renderer 가 자기 bounds ∩ dirtyRect 만 그림.
 * @property reservedColor PDF / Thumbnail 등 색공간 hint (sRGB 가정 시 default).
 */
data class RenderMediaContext(
    val target: RenderTarget,
    val dpi: Float,
    val bodies: BodyLookup,
    val dirtyRect: RectEMU? = null,
    val reservedColor: ColorSpaceHint = ColorSpaceHint.SRGB
)

enum class RenderTarget { Screen, Pdf, Thumbnail }

enum class ColorSpaceHint { SRGB }
```

`bodies` 는 매체 차이가 아니라 원본 출처다 — 렌더러는 원본 출처를 생성 때 주입받지 않고 이 문맥에서 읽는다(§26, [ADR-0221](../../Decisions/ADR-0221-원본조회는렌더매체문맥이운반한다.md)). 편집 화면은 문서 값 보유자(편집 ViewModel)의 위임 조회를 넣고, PDF · 썸네일은 내보내는 문서와 한 쌍인 저장소를 넣는다.

`RenderMediaContext` 는 zoom/pan 정보(`TransformState`)를 포함하지 않습니다. content px ↔ screen px 의 zoom/pan 변환은 Screen 매체의 Compose graphicsLayer 가 Renderer 외부에서 합성하므로 (§6.1 / §8.6), Renderer 의 입력은 항상 content px 좌표계 안에서 작동합니다 (매체 무관 단일 진입점 보존).

### 3.3 매체 무관 합성 알고리즘 — 순차 2블록 clip [계약]

`renderPage` 는 텍스트와 element(overlay) 를 **분리된 두 블록**으로 순차 그리되, 두 블록 모두 페이지 전체 extent(**page bounds**, `PageSize.toRectEMU()`) 로 clip 합니다. 여백(`margins`)은 텍스트 배치(contentArea)의 입력이지 clip 경계가 아닙니다 — contentArea 가 강제 1줄·1문자를 담지 못하는 퇴화 구성에서도 넘친 텍스트는 페이지 경계까지 그대로 보입니다(강제 배치의 거동 자체는 [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §3.4 소유). 두 블록은 완전히 분리된 `save`/`clipRect`/`restore` 쌍입니다(교집합 유지 목적의 중첩 clip 없음) — element 블록에 진입할 때는 텍스트 블록의 clip 이 이미 `restore` 로 벗겨진 뒤이므로, element 의 실효 clip 은 항상 page bounds 그 자체입니다. 두 블록이 같은 extent 를 소비하므로 "element 의 실효 clip 이 텍스트 clip 안에 중첩되지 않는다" 는 구조 불변식은 clip 범위로는 관측되지 않으며, `save`/`clipRect`/`restore` 쌍이 정확히 **2회씩 비중첩 순서**로 일어난다는 사실(개수·순서)로만 관측됩니다 — 두 블록을 하나로 접는 구현은 범위 관측을 통과하므로 개수·순서가 유일한 판별자입니다. Background(흰 용지 — 텍스트 · element 아래 깔리는 문서 바탕이고 page bounds 와 같은 extent, §4.1)는 두 clip 블록보다 **먼저** 그리며 **Renderer 가 분배하는 두 clip 블록** 밖에 있습니다(합성층 viewport clip 은 별개 — 소유자는 Editor 합성층, §6.1.1). 페이지를 캔버스 배경과 구분하는 테두리는 렌더 파이프라인이 그리지 않습니다 — 화면 전용 표시라 편집 화면의 페이지 chrome 레이어가 그립니다(§27).

```
// 매체 무관 합성 본문 — PageRenderer.render (§11.2) 가 소유한다
fun renderPage(canvas: Canvas, document: Document, page: Page, mediaContext: RenderMediaContext,
               skipElementIds: Set<ElementId> = emptySet())
    // 1. Background(용지) 합성 — 두 clip 블록보다 선행 (viewport clip 은 별개, 소유자는 Editor 합성층).
    //    페이지 테두리는 그리지 않는다 — 화면 전용 표시 (§27)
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

`skipElementIds` 는 기본값 `emptySet()` 이며, 기본값에서는 모든 overlay 를 합성합니다 — 파이프라인 진입점 `renderPage` (§11.1) 는 이 인자를 노출하지 않고 기본값으로 위임하므로 PDF / Thumbnail 매체는 항상 전량 합성입니다. Screen 매체의 `renderViewport` 만, 조작 중 element 를 Editor 가 ephemeral 소스로 직접 그리는 동안 committed 본체의 이중 렌더를 막기 위해 전달합니다.

`PageSize.toRectEMU()` 는 Domain Model 의 `PageSize` (`PageSettings.pageSize`) 가 보유한 **실효 치수** `(0, 0, widthEmu, heightEmu)` 그대로입니다 — 페이지 방향은 별도 필드가 아니라 치수의 대소(`PageSize.isWide`)에서 파생되므로, 배경(§4.1)·텍스트 clip·element clip·PDF 페이지 박스(§6.2)·적중 게이트의 페이지 경계 항([LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §11.1)은 전부 이 실효 치수 산식 하나를 그대로 소비합니다 — 렌더 clip 과 적중 게이트가 page bounds 산식을 공유하므로 "보이는 글자 위에 커서가 놓이지 않는" 비대칭이 생기지 않습니다. contentArea(같은 실효 치수에서 `margins` 를 뺀 값)는 텍스트 배치의 입력일 뿐 어느 clip 의 extent 도 아닙니다. 가로 페이지는 width > height 인 실효 치수로 저장돼 있을 뿐 별도 규약이 없습니다. 페이지마다 이 치수가 다를 수 있으며, 그 배치 규약은 §21 이 규정합니다.

EMU → 매체 단위 변환은 각 sub-renderer 가 SSoT 스칼라 환산 `Emu.toPx(dpi)` 를 개별 호출하여 수행합니다 (§8). `renderOverlays` 는 §4.3 의 sub-renderer 분배를 수행합니다.

슬라이스의 `ownerPermanentPageId` 로부터 문단 원본을 소유한 PermanentPage 를 재해석하는 책임은 Renderer 가 집니다 (`document.pages` 선형 탐색) — `Document.findParentPermanentPage` 호출은 `computePageTextSlice` 내부(LayoutEngine)로 이동했고, Renderer 는 이 API 를 더 이상 직접 호출하지 않습니다. 걸침 문단이 있어도 두 clip 블록의 순서·구조(본 절)는 변경되지 않습니다 — 텍스트 블록의 page bounds clip 은 슬라이스가 이미 그 페이지 몫만 절단해 넘기므로 정상 구성에서는 defense-in-depth 로 남고, viewport 경계 clip 의 소유가 Editor 합성층 단독이라는 계약(본 명세는 분배하지 않음)은 [ADR-0026](../../Decisions/ADR-0026-캔버스콘텐츠의viewport경계클리핑소유.md) 그대로입니다.

**잔여 대역 — 페이지 경계 절단.** clip 이 page bounds 이므로 텍스트 블록의 clip 이 실제로 무언가를 잘라내는 구성은 텍스트가 **페이지 밖**으로 나가는 것뿐입니다 — 세로는 강제 1줄의 줄 높이가 상 여백 아래 남은 높이를 넘을 때(`margins.top + lineHeight > pageSize.height`), 가로는 강제 1문자의 advance 가 좌 여백 오른쪽 남은 폭을 넘을 때(`margins.left + advance > pageSize.width`)이며, 그 구간의 구체 대역(폰트 metric 파생)은 [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §3.4 가 소유합니다. 이 대역에서 페이지 종류·구성에 따른 분기는 없습니다 — 줄 간격·문단 전후 간격이 퇴화한 구성도 같은 규칙("페이지 안이면 보인다")을 따릅니다. 페이지 밖으로 나간 부분은 텍스트 블록의 page bounds clip 이 매체 무관하게 잘라냅니다. 매체별 귀결: Screen 은 이웃 page 사이에 간격(§3.4)이 있어 page 가 주축 끝 쪽(상하 모드는 하단, 좌우 모드는 오른쪽 — §25)으로 흘린 텍스트도 그 page 변에서 잘린 채 간격 앞에서 끝나며, 교차축 쪽 · 마지막 page 뒤도 같습니다. PDF 는 page 마다 새 페이지 Canvas(§6.2 — 페이지 박스 = 같은 실효 치수)라 페이지 박스 밖으로 나가지 않고, Thumbnail 은 page 표면 전체를 contain-fit(§6.3)하므로 page bounds 까지의 텍스트가 표면 안에 듭니다.

코드 대응: `app/src/main/java/com/starpiece/typen/core/rendering/DefaultPageRenderer.kt:render`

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

`PageViewport.pageOriginContentPx` 는 content 좌표계 (px, dpi 기준, zoom 무관 — §8.5 의 content px 공간) 안 page 좌상단이며, 두 성분이 페이지 배열 축(§25)의 **역할**에 따라 정해집니다. **주축**은 page 가 이어지는 축(상하 모드 = Y, 좌우 모드 = X), **교차축**은 그에 직교하는 축(상하 모드 = X, 좌우 모드 = Y)입니다.

- **주축 — 누적** — 앞선 page 들의 주축 길이와 그 사이 **페이지 간격**의 누적입니다. content 안에서 page 들이 이웃한 page 사이에만 간격을 두고 주축으로 누적 배치됩니다(상하 모드는 위에서 아래로, 좌우 모드는 왼쪽에서 오른쪽으로 — 첫 page 앞 · 마지막 page 뒤에는 간격이 없습니다). 간격은 문서 길이 1.5 mm(54,000 EMU)이고 page 치수와 같은 dpi 로 content px 로 환산합니다(`PageGap.contentPx(dpi)`) — 기기 밀도와 무관하게 용지 대비 같은 비율이며, 화면에서는 graphicsLayer 의 배율을 따릅니다. 간격 값과 소속 띠 경계 산식(§11.9.2)의 출처는 `PageGap` 하나입니다.
- **가산 순서** — 원점 순회는 page 마다 주축 길이를 더한 뒤 간격을 따로 더하고, 주축 누적 길이(§11.9.1)도 같은 순서로 더합니다. 그래서 마지막 page 의 주축 끝(원점 + 주축 길이)과 주축 누적 길이가 비트 단위로 같습니다.
- **교차축 — 문서 교차축 최대 길이 중심축 정렬** — `(L − l) / 2` 입니다. L 은 전 page 의 교차축 최대 길이(상하 모드는 max 폭 = content 좌표 공간의 폭 §11.9.1 `computeCumulativeContentWidthPx`, 좌우 모드는 max 높이 = content 좌표 공간의 높이 `computeCumulativeContentHeightPx`), l 은 그 page 의 교차축 길이입니다. 교차축 최대 page 의 원점 교차축 성분은 0 이고, 그보다 작은 page 는 양쪽에 같은 크기의 빈 여백을 남기며 콘텐츠 띠의 가운데에 놓입니다. 차를 먼저 구해 반으로 나누므로 교차축 길이가 모두 같은 문서는 전 page 의 원점 교차축 성분이 **정확히 `0`** 이며, 그 문서에서는 page-local 교차축 좌표와 content-global 교차축 좌표가 비트 단위로 같습니다.

content 좌표 공간의 크기는 상하 모드가 (max 폭, 높이 합 + 간격 × (n − 1)), 좌우 모드가 (폭 합 + 간격 × (n − 1), max 높이)입니다(n = page 수). 상하 모드에서 원점은 X = `(W − w) / 2`(W = max 폭, w = 그 page 폭) · Y = 앞 page 높이와 간격의 누적이고, 좌우 모드는 그 거울로 X = 앞 page 폭과 간격의 누적 · Y = `(H − h) / 2` 입니다.

원점은 문서(각 page 의 치수와 순서)와 dpi 만의 함수인 page 별 평행 이동이며 zoom·pan 과 무관합니다 — content px ↔ screen px 가역 변환(§8.6)·center-pivot·노드 extent 예산(§21 ⑧)은 원점을 모르며 영향을 받지 않습니다. content-global 좌표 = page-local 좌표 + 페이지 원점이며, 입력 역변환·hit-test·element 이동·재귀속(§11.9.2)이 같은 원점을 공유합니다. 원점의 산출점은 그 축에 묶인 `ViewportManagerImpl` 인스턴스(축은 생성 인자 — §25) 안의 **단일 순회** 하나입니다 — 가시 page 의 `PageViewport` 가 운반하는 원점과 `InputCoordinateResolver.pageOriginContentPx` 가 노출하는 원점이 같은 순회·같은 가산 순서에서 나오므로 두 값은 구조적으로 같습니다 (캐시 없음). 원점의 소비자는 원점을 손으로 누적하지 않고 이 값을 받아 적용만 합니다.

이 배치는 **Screen 매체 한정**입니다 — PDF 는 page 마다 전용 표면(§6.2)이라 원점 병진 · 페이지 간격이 없고, Thumbnail 은 첫 page 단독 표면(§6.3)이라 원점이 `(0, 0)` 입니다. 페이지별 폭 상이의 배치 규약 전체는 §21 이 규정합니다.

`renderViewport` 가 입력받는 좌표는 모두 content px 공간이며, content px ↔ screen px 의 zoom/pan 변환은 Renderer 외부의 Compose graphicsLayer 가 합성합니다 (§6.1 / §8.6). 즉 `renderViewport` 본문은 zoom/pan 을 모릅니다 (§8.5 의 2단계 분리 — page-local 그리기는 Renderer, viewport 합성은 graphicsLayer). 화면 매체의 `renderViewport` 소비자는 둘입니다 — 콘텐츠 캔버스(graphicsLayer 합성)와 색상 팔레트 스포이드 스냅샷(같은 정변환을 오프스크린 캔버스 변환으로 건다 — §12.4). 어느 쪽이든 zoom/pan 은 Renderer 밖에서 합성됩니다.

코드 대응: `app/src/main/java/com/starpiece/typen/core/rendering/RenderingPipelineImpl.kt:renderViewport` · `app/src/main/java/com/starpiece/typen/core/rendering/PageViewport.kt:PageViewport` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportManager.kt:forEachPageOrigin` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportManager.kt:pageOriginContentPx` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportManager.kt:pageLocalToContentGlobalEMU` · `app/src/main/java/com/starpiece/typen/core/rendering/PageGap.kt:PageGap`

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

배경 합성은 용지 면 하나이며 page bounds 를 넘지 않습니다. 페이지를 캔버스 배경과 구분하는 **테두리**는 문서가 아니라 화면 표시 효과라 Background 에 들지 않습니다 — 편집 화면의 페이지 chrome 레이어(§6.1.1)가 렌더 파이프라인 밖에서 그리므로 PDF · 썸네일 · 스포이드 그림에는 나타나지 않습니다(§27).

코드 대응: `app/src/main/java/com/starpiece/typen/core/rendering/BackgroundRendererImpl.kt:BackgroundRendererImpl`

### 4.2 TextFlow [목표 설계]

#### 4.2.1 표시 슬라이스 소비 — PermanentPage 는 fit 경계까지 [계약]

PermanentPage 는 자기 `flow.paragraphs` 전체가 아니라, `LayoutEngine.computePageTextSlice` (§2.2) 가 산출하는 표시 슬라이스의 `entries` 가 가리키는 **fit 경계까지만** 표시합니다(배치 원점은 자기 contentArea, 잘라내는 범위는 §3.3 의 page bounds). 걸침 문단은 슬라이스의 `visibleLines` 가 fit 되는 앞부분 line 범위만 담아, 나머지 line 은 자식 EphemeralPage (§4.2.2) 의 몫으로 남습니다 — 부모·자식 어느 쪽도 상대의 line 범위를 그리지 않으므로 이중 렌더가 발생하지 않습니다.

이 무결성은 `entries` 가 **자기정합 line 격자**에서 산출됐다는 전제에 의존합니다 — 서로 다른 엔진이 만든 `flowRange` chain 을 검증 없이 그대로 소비하면 이중 렌더·결락이 생길 수 있습니다. LayoutEngine 은 매체 export·화면 로드 진입점의 재-layout 채택([LayoutEngine Spec §3.4.1](../layout-engine/layout-engine-spec.md) — ADR-0038)과 슬라이스 builder 의 경계 스냅으로 이 전제를 보장하며, Renderer 는 그 결과인 `entries` 를 그대로 소비할 뿐 자기 검증을 추가하지 않습니다. 스냅으로 절단된 문단이 이 격자에서 표시할 line 을 하나도 갖지 못하면 해당 entry 의 `visibleLines` 는 `IntRange.EMPTY` 이고 — `renderTextFlow` 는 그 entry 를 그대로 `textRenderer.renderParagraph` 에 넘기며, EMPTY 는 정당 입력으로 즉시 return 됩니다(§5.1) — Renderer 층에 EMPTY 전용 분기를 추가하지 않습니다.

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

`ownerParagraphs`(슬라이스 `ownerPermanentPageId` 가 가리키는 PermanentPage 의 `flow.paragraphs`)는 부모·자식 호출 모두 **같은 리스트**이며, `entry.paraIndex` 는 그 안의 절대 index 입니다. `entry.topYInContent` 는 이 문단의 `spaceBefore` 를 이미 가산한 TextBlock-local EMU 좌표이며, page-local EMU 로의 가산 규칙 정본은 [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §1.4 (LayoutEngine Spec §3.4.1 재적용 규약 — 페이지 진입 시 재소비), `entry.visibleLines` 는 `ParagraphLineLayout.lines` 안에서 이 페이지가 표시할 range 입니다. Renderer 는 `accumulatedY` 누적, `spaceBefore`/`spaceAfter` 가산, `totalHeight` advance 어느 것도 직접 수행하지 않습니다 — Y 배치·line 범위 산출은 전부 `computePageTextSlice` 가 이미 확정해 `entry` 에 실어 넘긴 값입니다.

코드 대응: `app/src/main/java/com/starpiece/typen/core/rendering/DefaultPageRenderer.kt:renderTextFlow`

#### 4.2.2 EphemeralPage 의 flowRange viewport [계약]

EphemeralPage 는 부모 PermanentPage 의 `flow.paragraphs[flowRange.startParaIndex, flowRange.endParaIndex)` 구간 중, 자기 슬라이스(`computePageTextSlice` 가 반환하는 `entries`)가 가리키는 line 범위만 표시합니다 — `flowRange` 의 char 경계는 문단 안에서 line 을 가로지를 수 있으므로(걸침 문단), 표시 대상의 단위는 문단이 아니라 **entry(line 범위)** 입니다. **`flowRange` 자체는 표시 경계의 정본이 아닙니다** — Renderer 가 실제로 그리는 것은 언제나 `entries` 이며, `flowRange` 를 이 격자의 line 경계로 스냅해 `entries` 를 산출하는 것은 LayoutEngine 의 책임입니다([LayoutEngine Spec §13.5](../layout-engine/layout-engine-spec.md) — ADR-0038). 스냅 결과 이 페이지가 표시할 line 이 하나도 없는 경우(교차 엔진 발산 또는 legacy 퇴화 `flowRange`) 슬라이스의 해당 entry 는 `visibleLines = IntRange.EMPTY` 이고, `renderTextFlow` 는 §4.2.1 과 동일하게 그 entry 도 그대로 `textRenderer.renderParagraph` 에 넘기며, EMPTY 는 §5.1 의 계약대로 `renderParagraph` 진입 즉시 return 됩니다 — Renderer 층에 EMPTY 전용 분기를 두지 않습니다. Renderer 는 `flowRange` 를 직접 참조하지 않으므로 이 판정 자체를 알지 못합니다. EphemeralPage 의 contentArea 좌표 원점은 자기 자신의 좌상단 (0, 0) 이며, 부모 PermanentPage 의 좌표와 무관합니다.

LayoutEngine 의 `getLineLayout` 은 paragraph 단위 cache (paragraphId × contentWidthEmu key, [LayoutEngine Spec](../layout-engine/layout-engine-spec.md)) 이므로, EphemeralPage 의 `pageSettings` 가 부모 PermanentPage 의 사본 (Domain Model 의 I-EP2) 인 한 동일 cache key 로 hit 합니다. 결과 layout 은 EphemeralPage 의 contentArea 안에 그대로 적용됩니다.

알고리즘은 §4.2.1 의 `renderTextFlow` 와 **완전히 동일한 함수**입니다. 차이는 오직 호출 시점에 주입되는 `slice`(§3.3 의 `computePageTextSlice(document, page.id)` 결과)뿐이며, `ownerParagraphs` 인자는 두 경우 모두 owner PermanentPage 의 `flow.paragraphs` — 같은 리스트를 그대로 받습니다. 좌표 변환 트릭은 사용하지 않습니다 — `entry.topYInContent`(LayoutEngine 이 산출)를 EphemeralPage 의 contentArea 상단에 그대로 더해 배치합니다.

**중요**: EphemeralPage 좌표 처리는 [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) 의 정의에 따릅니다. TextBlock-local Y 오프셋의 reset 기준은 **paragraph 가 아니라 line** 입니다 — 슬라이스의 첫 entry 가 걸침 문단의 뒷부분(line 중간)을 가리키면, 0 으로 reset 되는 것은 그 문단의 첫 표시 line(`entry.visibleLines.first`)이지 문단 자체의 line 0 이 아닙니다. 이 line 입도 규정은 §5.1 의 `paragraphTopPageLocal`("첫 가시 line 의 좌상단") 재정의와 함께 적용됩니다 — 자식 페이지는 부모가 이미 그린 line 을 다시 그리지 않습니다. Renderer 는 이 정의를 그대로 사용하며, 자기 산출을 추가하지 않습니다.

코드 대응: `app/src/main/java/com/starpiece/typen/core/rendering/DefaultPageRenderer.kt:renderTextFlow`

#### 4.2.3 paragraph 의 line / segment 그리기 [목표 설계]

`textRenderer.renderParagraph` 의 의사코드는 §5.1 참조.

### 4.3 Overlays (합성 순서) [목표 설계]

Page 의 overlays 를 합성 순서(`inCompositionOrder` — 겹침 층 값 `zOrder` 오름차순, 같은 층 안은 `overlays` 리스트 순서)로 정렬한 후 순회하며 각 element type 에 맞는 sub-renderer 를 호출합니다. §3.3 이 규정하는 element 블록(page bounds clip — 텍스트 블록과 같은 extent) 안에서 호출되며, 여백(contentArea)은 overlay 의 배치에도 clip 에도 관여하지 않습니다 — 이미지 / 손글씨 / 도형은 텍스트와 마찬가지로 페이지 경계까지 온전히 표시됩니다. element 블록은 overlays 가 빈 리스트여도 무조건 열립니다(page 종류 무관 균일 계약). `skipElementIds` 에 담긴 element 는 dirtyRect 판정보다 먼저 skip 합니다 (Screen 매체의 이중 렌더 방지 — §11.1).

```
fun renderOverlays(canvas, overlays, mediaContext, skipElementIds = emptySet())
    val sortedOverlays = PageElement.inCompositionOrder(overlays)   // 합성 순서의 유일 권위 — hit-test 는 이 역순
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

- `zOrder` 는 **겹침 층 값**입니다 — 도형·이미지 층 0, 손글씨 층 1 이며, element 종류 → 층 값 배정의 권위는 `StackingTier` 하나입니다(정의 정본: [Domain Model Spec](../domain-model/domain-model-spec.md) §3.9 · §11). 작은 값 = 아래, 큰 값 = 위(오름차순 정렬 후 앞쪽이 먼저 그려져 아래에 위치)이므로 손글씨는 항상 도형·이미지 위에 그려지고, 텍스트는 element 블록보다 먼저 그려지므로(§3.3) 전체 겹침은 텍스트 < 도형·이미지 < 손글씨입니다
- 같은 층 안의 앞뒤는 `overlays` 리스트 순서입니다 (Kotlin `sortedBy` 가 stable sort). 사용자의 순서 조정은 이 리스트 순서만 바꾸며 층 값을 바꾸지 않습니다 ([Editor Spec](../editor/editor-spec.md) §28)
- 합성 순서의 유일 권위는 domain 합성 함수 `inCompositionOrder` 입니다 — overlay hit-test([LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §11.2)는 그 역순을, 되돌림 대상 산출(§23.2)은 그 순서를 쓰므로 렌더와 hit 가 같은 층 동률에서 갈리지 않습니다. Renderer 는 정렬 규칙을 자기 쪽에 두지 않습니다
- Renderer 는 입력 `zOrder` 를 그대로 정렬 키로 씁니다 — 층 규칙을 어긴 값을 가진 구 문서의 전이는 `.typen` 로드 시 관용 정규화가 맡습니다 ([.typen 형식 Spec](../file-format/file-format-spec.md) §8.2)
- 조작 중(이동 · 리사이즈 · 회전 · crop 세션)인 element 와 그리기 중인 도형 미리보기는 이 합성 밖에서 그려집니다 — committed 본체는 `skipElementIds`(§11.1)로 빠지고, 편집 화면 합성층의 레이어(§6.1.1 · §18.1)가 합성 캔버스 전체 위에 그리므로 그동안만 손글씨 위로 보입니다. 확정되면 합성 순서의 자리로 돌아가며, PDF · 썸네일은 이 레이어를 거치지 않습니다
- EphemeralPage 의 overlays 는 항상 emptyList (Domain Model 의 I-EP1) 이므로 EphemeralPage 의 overlay 합성 결과는 항상 empty

overlay element 의 `bounds` 는 page-local EMU 좌표입니다. element 좌표 자체(이동 offset / 리사이즈 / 회전 / Shape geometry 정점)는 Presentation·Application Layer 가 산출하여 완성된 element 로 Editor 에 전달하며, Editor (Domain Layer) 는 element 좌표를 해석하지 않습니다 ([Editor Spec](../editor/editor-spec.md) §5.5). Renderer 는 그 완성 element 의 page-local EMU 좌표를 §8.5 체인을 따라 매체 px / screen px 로 변환·합성합니다 (§8.6 과의 직교 분담은 §8.6 말미 참조).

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

    var lineTopInPara = 0L  // visibleLines.first line 기준 0 (paragraph 의 line 0 기준이 아님)
    for (lineIndex in visibleLines.first..visibleLines.last)
        val line = lineLayout.lines[lineIndex]
        // 줄 시작 X — 정렬 · 첫 줄 들여쓰기는 LayoutEngine 의 줄 가로 배치가 line.startX 에 실어 둔다
        val lineStartPx = emuToMedia(paragraphTopPageLocal.x + line.startX, mediaContext)
        val baselinePx = emuToMedia(paragraphTopPageLocal.y + lineTopInPara + line.baselineOffset, mediaContext)

        if line.justifyGap == 0L
            var segXOffsetEmu = 0L
            for (segment in line.segments)
                // underline / strikethrough / fake italic / color / typeface 는 전부 §9.1 이 담당
                val paint = paintPool.acquirePaint(segment.format)  // §9.1
                canvas.drawText(segment.text, lineStartPx + emuToMedia(segXOffsetEmu), baselinePx, paint)
                segXOffsetEmu += segment.widthEMU
        else
            // 양쪽 정렬 줄 — 분배 단위마다 그리고, 밑줄 · 취소선은 segment 시각 구간에 한 번 긋는다
            val gapPx = emuToMedia(line.justifyGap)
            for (segment in line.segments)   // segment 시작 X = lineStartPx + 앞 segment widthEMU 합(px) + gapPx × (그 시작 이하 단위 수)
                val paint = paintPool.acquireGlyphPaint(segment.format)       // §9.1 — 장식 플래그 off, segment 마다 1회
                for (unit in segment 안 분배 단위)
                    canvas.drawText(segment.runText, unit.from, unit.to,
                        segmentX + (segment 시작 → 단위 시작 글자 advance 합) + gapPx × (segment 안 앞 단위 경계 수),
                        baselinePx, paint)
                for (line in paintPool.decorationLines(segment.format))        // §9.1 — 장식 치수
                    canvas.drawRect(segmentX, baselinePx + line.offsetFromBaselinePx,
                        다음 segment 시작 X (마지막 segment 는 lineStartPx + emuToMedia(line.visualWidth)),
                        baselinePx + line.offsetFromBaselinePx + line.thicknessPx, fill(line.color))

        lineTopInPara += line.lineHeight
```

`visibleLines` 는 명시 인자입니다(default 없음) — 전체 line 을 그리려면 `0..lineLayout.lines.lastIndex` 를 호출자가 명시합니다. `paragraphTopPageLocal` 은 **`visibleLines.first` line 의 좌상단** page-local EMU 좌표입니다(paragraph 의 line 0 좌상단이 아닙니다) — 자식 걸침 문단의 첫 가시 line 이 정확히 이 좌표에 그려집니다. **정렬은 렌더러가 계산하지 않습니다** — 줄 시작 X(정렬 기준 폭 = 본문 폭 · 첫 줄 들여쓰기)와 양쪽 정렬 간격 · 분배 단위는 LayoutEngine 의 줄 가로 배치([LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §3.2.2)가 `LineInfo` 에 실어 두며, caret · 선택 · hit test 가 같은 값을 씁니다([ADR-0264](../../Decisions/ADR-0264-줄가로배치는도메인단일산식이정하고렌더와레이아웃질의가같은값을소비한다.md)). 줄마다 자기 `startX` 를 쓰므로 부모/자식 페이지에 걸친 문단의 줄도 같은 X 에 그려집니다.

**양쪽 정렬 단위 위치의 래스터 advance**: 위 의사코드의 "글자 advance" 는 segment 하나를 한 번 셰이핑한 글자별 래스터 advance(`Paint.getTextRunAdvances` — 셰이핑 컨텍스트는 segment 전체, 정수 px 올림 없음)입니다. `Paint.measureText` 는 Java 층에서 폭을 정수 px 로 올리므로([ADR-0124](../../Decisions/ADR-0124-텍스트측정래스터Paint의선형advance채택.md)) 단위마다 따로 재 누적하면 올림이 쌓여 줄 끝이 본문 끝을 넘습니다 — 단위 위치에 쓰지 않습니다. segment 시작은 측정 EMU 누적, segment 안은 래스터 advance 라는 구조와 그 잔차 상한은 [ADR-0125](../../Decisions/ADR-0125-측정래스터드리프트의세그먼트drawText유지와상한봉인.md)와 같습니다.

**첫 줄 들여쓰기**: `renderParagraph` 는 `ParagraphFormat.firstLineIndent` 를 참조하지 않습니다 — 첫 줄 들여쓰기는 줄 가로 배치가 첫 줄의 `startX` 에 이미 더해 두었고(줄바꿈기는 첫 줄 가용 폭을 그만큼 줄인다), 렌더러가 다시 적용하면 이중 들여쓰기가 됩니다.

**서식 적용의 단일 소재**: underline / strikethrough / fake italic / color / typeface 와 장식 치수(여부 · 위치 · 두께 · 색)는 전부 §9.1 의 `PaintPool` 이 단일 책임으로 정합니다. 간격이 없는 줄은 `acquirePaint(format)` 의 Paint 플래그 장식을 그대로 쓰고 렌더러는 밑줄 · 취소선을 긋지 않습니다. **양쪽 정렬 줄에서만** 글자를 분배 단위마다 따로 그리므로 플래그 장식이 단위마다 끊기는 것을 막으려고, 렌더러가 장식 플래그를 끈 `acquireGlyphPaint` 로 글자를 그리고 `decorationLines` 가 낸 치수로 segment 시각 구간(첫 단위 X ~ 다음 segment 시작 X, 마지막 segment 는 줄 시각 끝)에 사각형 하나를 긋습니다 — 간격 위로 장식이 이어집니다([ADR-0264](../../Decisions/ADR-0264-줄가로배치는도메인단일산식이정하고렌더와레이아웃질의가같은값을소비한다.md)). 단위 위치는 segment 시작(측정 EMU) + segment 안 래스터 advance 라 세그먼트 그리기와 같은 오차 구조를 따릅니다([ADR-0125](../../Decisions/ADR-0125-측정래스터드리프트의세그먼트drawText유지와상한봉인.md) 보존). `emuToMedia(emu, mediaContext)` 는 §8 의 변환 함수입니다.

**수식 segment**(`segment.formula` 가 있는 segment — 인라인 수식 · 블록 수식 문단 공통 — [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §22): 두 경로 모두 그 segment 의 글자를 `drawText` 하지 않고 segment 시작 X · 줄 baseline 을 원점으로 수식을 그린 뒤 `widthEMU` 만큼 전진한다 — 유효 결과가 있으면 수식 렌더러(§5.7)에 결과 · 원점 · 그 segment 의 글자 색(`segment.format`) · 매체 문맥을 넘기고, 없으면 자리 표지 문자열(`segment.formulaPiece` 에서 만든다)을 자리 표지 서식(글자 크기만 이은 기본 서식)에 오류 색 `0xFFC62828` · 밑줄을 얹은 Paint 로 그린다. 양쪽 정렬 줄의 수식 segment 는 단위 분배 · 래스터 advance 를 거치지 않고, 밑줄 · 취소선 장식 사각형도 긋지 않는다(수식에 쓰는 문자 서식은 글자 크기 · 색뿐). 텍스트 Run 안의 U+FFFC 는 수식이 아니라 글자로 그린다. 텍스트 renderer 는 줄 조각의 값(서식 · Run 텍스트 참조 · 범위 · 수식 상자 · 수식 조각)만 읽고 `Run` 엔티티를 받지 않는다([LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §3.2.1).

**Italic 처리**(§9.1 위임): `TextFormat.italic = true` 이고 폰트가 native italic 미보유 시 `paint.textSkewX = -0.25f` (fake italic). 본 정책은 Domain Model 의 폰트 SSoT 정의에 따릅니다.

**Color 처리**(§9.1 위임): `TextFormat.color` 를 `paint.color` 에 적용. 색공간은 sRGB.

코드 대응: `app/src/main/java/com/starpiece/typen/core/rendering/TextRendererImpl.kt:renderParagraph` · `app/src/main/java/com/starpiece/typen/core/rendering/TextRendererImpl.kt:drawJustifiedLine` · `app/src/main/java/com/starpiece/typen/core/rendering/TextRendererImpl.kt:drawFormula` · `app/src/main/java/com/starpiece/typen/core/rendering/TextRendererImpl.kt:FORMULA_ERROR_COLOR` · `app/src/main/java/com/starpiece/typen/typography/adapter/android/PaintPool.kt:acquireGlyphPaint` · `app/src/main/java/com/starpiece/typen/typography/adapter/android/PaintPool.kt:decorationLines`

### 5.2 StrokeRenderer (BrushProfile) [목표 설계]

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
    // 그릴 점 열: 원본이 있으면 원본, 없으면 화면만 LOD, PDF · 썸네일은 실패 (§26)
    val points = strokePointsToDraw(element, mediaContext.bodies, mediaContext.target.allowsLod)
    if (points.size == 0) return
    // StrokePathGenerator 가 pixel-first 알고리즘으로 outline path 를 산출한다:
    // 1. EMU → pixel 변환 (점 열의 절대 EMU 에 Emu.toPx(dpi) 개별 호출)
    // 2. pixel 공간에서 Catmull-Rom 보간 + variable-width outline + tangent-continuous caps
    // 결과 path 는 이미 pixel 좌표계이므로 추가 변환 불필요.
    val outlinePath = brushPathBuilder.buildPath(points, element.penType, element.baseWidth, strokePathGenerator, reusablePath)
    val paint = paintPool.getStrokePaint(element.brush, element.color, mediaContext)
    canvas.drawPath(outlinePath, paint)
```

경로 생성기는 다음 단계로 outline path 를 산출합니다.

1. **EMU → pixel 변환**: 점 열(`StrokePointSource`)의 각 점의 page-local 절대 EMU(`xEmu(i)` · `yEmu(i)` — 원점(`bounds` 좌상단)과 상대 좌표를 정수 EMU(`Emu`)로 한 번 더한 값, [Domain Model Spec](../domain-model/domain-model-spec.md) §12.2 I-SP2)를 `Emu.toPx(dpi)` 로 개별 변환 — 원점과 상대 좌표를 따로 변환해 더하지 않는다
2. **Catmull-Rom Spline 보간**: 변환된 pixel 좌표를 입력으로 매끄러운 곡선 generation
3. **Variable-width outline path**: 각 sample point 의 (필압 → width) 적용한 양쪽 offset path 산출 (pixel 공간에서 수행)
4. **Tangent-continuous caps (k=0.75)**: 시작/끝 cap 의 tangent 연속성 보장 (k=0.75 는 결정론적 시각 일관성 정책)

본 알고리즘은 결정론적 (deterministic) 입니다 — 동일 점 열 + 동일 `dpi` 입력에 대해 동일 outline path 출력. 멀티 디바이스 시각 일관성을 보장합니다. 모든 기하학 연산 (법선 벡터 정규화, halfWidth offset, Catmull-Rom cubicTo 제어점) 이 pixel 공간에서 수행되므로 단위 혼재가 발생하지 않습니다.

### 5.3 ShapeRenderer [계약]

**코드 대응**: `app/src/main/java/com/starpiece/typen/core/rendering/shape/rendering/ShapeRendererImpl.kt:ShapeRendererImpl`

`ShapeElement` 의 시각화. Paint 는 풀을 경유하지 않고 **자체 보유 `linePaint`/`fillPaint` 필드를 매 호출 재설정**합니다 — `PaintPool` 이 텍스트 렌더링 전용이기 때문입니다 (§9.1). Path 는 id + geometry 서명 + dpi 합성 key 로 LRU 캐시(`PATH_CACHE_SIZE` = 100)됩니다 — dpi 는 렌더 시점 매체 문맥의 값이라, 같은 도형을 다른 dpi 로 그리면 그 dpi 의 경로를 새로 만듭니다.

```
fun renderShapeElement(canvas: Canvas, element: ShapeElement, dpi: Float, strokeWidthMarginPt: Pt = Pt(0f))
    // dpi = render 가 넘기는 mediaContext.dpi
    require(strokeWidthMarginPt.value >= 0f)
    val path = getOrCreatePath(element, dpi)  // id+geometry 서명+dpi key LRU 캐시
    withElementTransform(canvas, element.transform, element.bounds, dpi) {
        if (element.shapeType.isClosed && element.style.fillStyle.type == FillType.SOLID)
            configureFillPaint(element.style.fillStyle); canvas.drawPath(path, fillPaint)
        configureLinePaint(element.style.lineStyle, strokeWidthMarginPt); canvas.drawPath(path, linePaint)
        if (element.shapeType == ShapeType.ARROW)
            renderArrowHead(canvas, element, dpi, strokeWidthMarginPt)  // 머리 길이 = (원본 lineStyle.width × 4).toPx(dpi)
    }

fun configureLinePaint(lineStyle: LineStyle, dpi: Float, strokeWidthMarginPt: Pt)
    LinePaintConfigurator.configure(linePaint, lineStyle, dpi)          // 두께 · cap/join · dash 간격 — 원본 선 폭 기준
    linePaint.strokeWidth += strokeWidthMarginPt.toPx(dpi).value       // 여유는 두께에만
```

**선 폭 여유**: `render` 의 넷째 입력 `strokeWidthMarginPt`(pt, 기본값 0)는 선(외곽선과 화살촉)의 **두께에만** 더해지는 총 폭 가산입니다(편측은 그 절반). 경로 · 화살촉 길이(원본 `lineStyle.width × 4`) · 날개각 · dash 간격 · cap/join · 채움은 요소 스타일 원본으로 산출하므로, 선 폭에 종속된 기하의 지식은 이 renderer 한 곳에만 있습니다 — 두께만 넓히려는 호출자는 스타일의 선 폭을 바꾸지 않고 이 입력을 씁니다(선 폭을 바꾼 스타일은 화살촉 길이까지 바꿉니다). 음수는 거부합니다. 문서 렌더(§3 의 페이지 합성)와 선택 도형 레이어는 여유를 넘기지 않으므로 화면 · PDF · 썸네일의 도형 출력은 여유 0 이며, 여유를 넘기는 호출자는 되돌림 강조의 도형 항뿐입니다(§23.4).

도형 종류 6종 (`ShapeType.LINE` / `RECTANGLE` / `ELLIPSE` / `ARROW` / `POLYGON` / `TEXT_BOX`) 의 정의는 [shape Spec](../shape/shape-spec.md) 영역. 실시간 프리뷰(드로잉 중 임시 도형)는 `renderLiveShape` 가 별도 담당 — 매체 문맥을 함께 받아 그 dpi 로 환산하며, 캐시를 쓰지 않고 채우기 alpha 를 50% 감소해 그립니다.

선택 편집 chrome (핸들 · 선택 테두리) 을 그리는 `renderHandles` 는 매체 문맥을 함께 받아 그 dpi 로 위치를 환산하며, 크기 규격을 상수로 갖지 않고 **호출자가 배율 역보정해 넘긴 chrome 인자**로 받습니다 — 화면 축 길이라 §8.6 의 표시 배율을 나눈 뒤 넘어오며, 그 결과 단위는 두 갈래입니다: 그려지는 길이 3 종 (핸들 반지름 · 핸들 테두리 두께 · 선택 테두리 두께) 은 content px 이고, 회전 핸들 오프셋은 그 content px 에 §8.4 스칼라 변환을 적용한 page-local EMU 입니다 (§8.4 말미의 화면 축 길이 환산 문단과 같은 경로). 편집 화면 레이어만 이 메서드를 호출합니다 (PDF · 썸네일 경로는 호출하지 않아 chrome 이 매체 출력물에 나타나지 않습니다). 규격 정본은 [editor Spec](../editor/editor-spec.md) §27 입니다.

### 5.4 ImageRenderer [목표 설계]

`ImageElement` 의 시각화. 원본 바이트(문맥의 원본 조회에서 element 의 원본 키로 찾는다 — [Image Spec](../image/image-spec.md) §13) 또는 화면에서 원본이 없거나 원본 비트맵이 준비되기 전에 LOD 를 디코딩한 Bitmap 을 그리고(§26), `style.border` 가 설정된 경우 테두리를 함께 그립니다.

```
fun render(canvas: Canvas, element: ImageElement, mediaContext: RenderMediaContext)
    dstRect.set(   // 풀링 RectF 재사용 — §8.4 스칼라 변환 4회 (Emu.toPx, dpi = mediaContext.dpi)
        element.bounds.left.toPx(dpi).value, element.bounds.top.toPx(dpi).value,
        element.bounds.right.toPx(dpi).value, element.bounds.bottom.toPx(dpi).value)
    val bitmap = resolveBitmap(element, mediaContext)  // §26 — 화면 원본 → screenOriginal(Ready → 원본 · Pending → LOD · Undecodable → null),
                                                       //   PDF · 썸네일 원본 → get, 화면 원본 없음 → getLod, LOD Undecodable → null, PDF · 썸네일 원본 없음 → 실패,
                                                       //   그 자리 디코드 메모리 부족 → 화면 null · PDF · 썸네일 실패
    withElementTransform(canvas, element.transform, element.bounds, dpi) {
        if (bitmap != null) {
            canvas.drawBitmap(bitmap, null, dstRect, bitmapPaint)
            // 테두리 — drawBitmap 직후, withElementTransform 블록 내부
            element.style.border?.let { border ->
                LinePaintConfigurator.configure(borderPaint, border, dpi)   // §5.6
                canvas.drawRect(dstRect, borderPaint)
            }
        } else {
            renderPlaceholder(canvas, dstRect)   // 디코딩 불가 원본의 대체 표시 — 문서 렌더(모든 매체, §27), 스타일 미적용
        }
    }
```

**테두리 시각화 규약**:

- **적용 지점**: `withElementTransform` 블록 내부, `drawBitmap` 직후 — 회전된 이미지의 테두리가 자동 회전 정합됩니다. 적용은 bitmap non-null 분기 한정입니다.
- **LineStyle → Paint 변환**: `LinePaintConfigurator` (§5.6) 가 SSoT 입니다. 테두리 두께는 Points 단위(`Pt`)이며 `Pt.toPx` (렌더 시점 매체 문맥의 `dpi`) 로 매체 px 변환됩니다 — px 리터럴 진입 지점 없음.
- **풀링 `borderPaint` per-call 재설정**: `borderPaint` 는 `STROKE` + antiAlias 고정 초기화 풀링 인스턴스이며, 가변 속성 (color / strokeWidth / cap / join / pathEffect) 은 `LinePaintConfigurator.configure` 가 매 호출 전부 재설정합니다 — element 간 속성 누수 없음.
- **stroke 정렬**: `STROKE` `drawRect` 는 stroke 중심 정렬입니다 (Shape 외곽선 / 핸들 렌더와 동일 거동).
- **placeholder 미적용**: 테두리 drawRect 가 bitmap non-null 분기 내부에만 존재하므로 placeholder (회색 박스 + X 오류 진단 시각) 에는 스타일이 결합하지 않습니다.
- **매체 동등성**: Editor / PDF / Thumbnail / ephemeral 매체가 동일 본문을 공유하며 래스터 DPI 만 매체 문맥마다 다릅니다 (§8.2 래스터 DPI SSoT) — 테두리도 본문 단일성으로 매체 시각 동등이 보장됩니다.

비트맵 해석(`ImageBitmapCache.get` · `getLod` · `screenOriginal` — `app/src/main/java/com/starpiece/typen/core/rendering/image/cache/ImageBitmapCache.kt:ImageBitmapCache`)은 §9.3 의 정책을 따릅니다. committed 렌더와 crop 미리보기가 같은 해석 함수를 씁니다. 디코드 · 축소가 실패하면(손상 · 미지원 형식) 비트맵은 null 이고 placeholder 를 그립니다. 그리는 자리에서 한 디코드 · 축소 중 메모리가 모자라면 캐시가 `ImageDecodeOutOfMemoryException` 으로 알리고, 렌더러가 매체에 따라 처분합니다(§26) — 화면(LOD 디코드)은 placeholder(다음 그리기에서 다시 디코딩), 원본으로만 그리는 PDF · 썸네일은 예외를 그대로 던져 그 출력을 실패로 돌립니다([ADR-0239](../../Decisions/ADR-0239-원본으로만그리는매체의이미지디코드메모리부족은출력실패다.md)). 화면 원본 디코드는 그리기 밖 작업자가 하므로 그 메모리 부족은 렌더러에 오지 않고 화면은 LOD 를 계속 그립니다([ADR-0247](../../Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md)). 참조 키(원본 키의 `raw`)의 의미와 `.typen` `media/` 디렉터리 구조는 [.typen 형식 Spec](../file-format/file-format-spec.md) 영역.

`ImageStyle.crop` 은 crop rect clip · source 배치 행렬 · 바깥 반올림 부분 비트맵의 한 경로로 렌더에 적용됩니다(축 정렬 · 기운 crop 공통 — 세 매체 같은 코드) — 계약 정본은 [Image Spec](../image/image-spec.md) §2.4 · §5.1 · §5.2.1.

선택 편집 chrome 을 그리는 `renderHandles` 와 crop 미리보기를 그리는 `renderCropPreview` 는 매체 문맥을 함께 받아 그 dpi 로 위치를 환산하며, 크기 규격을 상수로 갖지 않고 **호출자가 배율 역보정해 넘긴 chrome 인자**로 받습니다 (ShapeRenderer §5.3 과 동형) — 화면 축 길이라 §8.6 의 표시 배율을 나눈 뒤 넘어오고, 그려지는 길이(핸들 반지름 · 선 두께 · crop 마크 길이 · 두께 · 뒤 원 반지름)는 content px, 회전 핸들 오프셋만 §8.4 스칼라 변환을 거친 page-local EMU 입니다. `renderCropPreview` 는 회전 핸들 규격(`handleChrome`)과 두 단계 dim 입력(호출 Canvas 좌표 바깥 사각형 · 해상된 두 색), 회전 핸들 끌기 표시 입력도 받습니다([Image Spec](../image/image-spec.md) §5.1). 편집 화면 레이어만 두 메서드를 호출합니다. 규격 정본은 [editor Spec](../editor/editor-spec.md) §27 입니다.

### 5.5 BackgroundRenderer [목표 설계]

§4.1 참조. PageSettings 의 배경 종류에 따른 분기 그리기. 페이지 테두리는 그리지 않습니다(§27).

```
fun render(canvas: Canvas, pageSettings: PageSettings, mediaContext: RenderMediaContext)
    val pageBoundsPageLocal = RectEMU(
        left = Emu.ZERO, top = Emu.ZERO,
        right = pageSettings.pageSize.widthEmu,
        bottom = pageSettings.pageSize.heightEmu)
    val mediaBounds = RectF(   // §8.4 스칼라 변환 4회 — 자기 산식 없음
        pageBoundsPageLocal.left.toPx(mediaContext.dpi).value, pageBoundsPageLocal.top.toPx(mediaContext.dpi).value,
        pageBoundsPageLocal.right.toPx(mediaContext.dpi).value, pageBoundsPageLocal.bottom.toPx(mediaContext.dpi).value)

    when (pageSettings.background) is
        Plain  -> canvas.drawRect(mediaBounds, paintPool.getFillPaint(background.color, mediaContext))
        Grid   -> drawGrid(canvas, mediaBounds, background.spacing, mediaContext)
        Lined  -> drawHorizontalLines(canvas, mediaBounds, background.spacing, mediaContext)
        Dotted -> drawDots(canvas, mediaBounds, background.spacing, mediaContext)
```

### 5.6 공유 Paint 구성 유틸 (LinePaintConfigurator) [목표 설계]

`LineStyle` → `Paint` 변환 SSoT (`app/src/main/java/com/starpiece/typen/core/rendering/util/` — `CanvasTransformHelper` / `HandleRenderer` 와 동일 공유 유틸 패키지). Shape 외곽선과 Image 테두리가 동일 `LineStyle` 입력에 대해 동일 Paint 구성을 얻습니다.

```kotlin
object LinePaintConfigurator {
    fun configure(paint: Paint, lineStyle: LineStyle, dpi: Float)
    fun paintCap(cap: LineCap): Paint.Cap
    fun paintJoin(join: LineJoin): Paint.Join
    fun dashIntervals(dashPattern: LineDash, strokeWidthPx: Px): FloatArray?
}
```

**`configure` 변환 규약**:

| Paint 속성 | 변환 |
|------|------|
| `color` | `lineStyle.color` (ARGB Int) 그대로 |
| `strokeWidth` | Points → Pixel (`lineStyle.width.toPx(dpi)` — `lineStyle.width` 는 `Pt`) — 단일 변환 지점 |
| `strokeCap` / `strokeJoin` | `LineCap` / `LineJoin` enum 매핑 (Android 의존 변환을 Domain enum 에서 분리하여 본 유틸이 처리) — 대응 표는 `paintCap` · `paintJoin` 두 함수 하나씩이고 `configure` 와 수식 렌더러(§5.7)가 함께 쓴다 |
| `strokeMiter` | `LineStyle.MITER_LIMIT`(4 — Android 기본값과 같다) 명시 설정 — 배치 판정의 선 잉크 돌출량 산식([Shape Spec](../shape/shape-spec.md) §2.8)과 같은 miter 한도를 쓰게 하는 SSoT 결선. 값이 기본과 같아 화면 · PDF · 썸네일 결과는 바뀌지 않는다 |
| `pathEffect` | `dashIntervals` 산식 (strokeWidth 배수 — DASH `[4sw, 2sw]` / DOT `[sw, 2sw]` / DASH_DOT `[4sw, 2sw, sw, 2sw]`) 으로 `DashPathEffect` 생성. SOLID 는 `null` 해제 |

`paint.style` / `paint.isAntiAlias` 는 설정하지 않습니다 — 호출측 소유 (Shape `linePaint` / Image `borderPaint` 모두 `STROKE` + antiAlias 고정 초기화). 이 계약 덕분에 풀링 Paint 를 per-call 재구성해도 style 재설정이 불필요합니다.

**소비자**:

- **ShapeRenderer**: `ShapeRendererImpl` 의 선 Paint 구성이 본 유틸로 위임됩니다 (thin wrapper — 호출처 거동 동일). 화살표 head 의 `pathEffect = null` 후처리는 ShapeRenderer 측 후속 처리입니다.
- **ImageRenderer**: `style.border` 테두리 Paint 구성 (§5.4).
- **FormulaRenderer**: 수식 선의 선 끝 · 연결만 `paintCap` · `paintJoin` 으로 (§5.7) — 선 두께 · 점선은 수식 조판 결과의 값이다.

### 5.7 FormulaRenderer [계약]

**코드 대응**: `app/src/main/java/com/starpiece/typen/core/rendering/FormulaRenderer.kt:FormulaRenderer` · `app/src/main/java/com/starpiece/typen/formula/adapter/canvas/FormulaRendererImpl.kt:FormulaRendererImpl`

수식 조판 결과 하나를 Canvas 에 그리는 sub-renderer 다. 원점(수식 왼쪽 baseline 점)은 호출자가 그 Canvas 의 좌표(매체 px)로 주고, 수식 안 EMU 는 매체 문맥의 dpi 로 px 가 된다 — 화면 · PDF · 썸네일 공통이고 상태가 없다. 그리기 규칙(글리프 `drawGlyphs` · 선과 곡선 `drawPath` · 그룹 변환 · clip · 칠)의 정본은 [수식 Spec](../formula/formula-spec.md) §7 이다. **소비자는 텍스트 renderer 하나다** — 텍스트 renderer 가 유효 결과가 있는 수식 segment 를 넘긴다(§5.1). 렌더러는 상태가 없어 DI 가 앱 수명 single 로 만들고(글리프 폰트 대응과 함께), 렌더 스택 조립 함수(§11.10)는 생성자로 받은 그 인스턴스를 텍스트 renderer 에 넘긴다 — 렌더 부품 생성의 "조립 함수 파일 하나" 규칙은 렌더 인터페이스 일곱(텍스트 · 손글씨 · 도형 · 이미지 · 배경 · 페이지 · 파이프라인)에 대한 것이고, 이 결선은 조립기 소스 게이트가 따로 고정한다.

---

## 6. 매체별 처리 [목표 설계]

### 6.1 Screen Rendering [목표 설계]

| 항목 | 정책 |
|------|------|
| target | `RenderTarget.Screen` |
| dpi | 디바이스 density (xhdpi / xxhdpi / xxxhdpi 등) |
| clip | §3.3 의 순차 2블록(텍스트·element 모두 page bounds) — 전 매체 공통, Renderer 가 분배하는 Screen 전용 clip 없음 (viewport clip 은 별개 — 소유자는 Editor 합성층, §6.1.1) |
| dirtyRect | 변경 영역 — Compose recomposition / Editor mutation 결과 |
| 목표 frame time | §10.1 |

**Viewport 기반 렌더링**: ViewportCalculator 가 가시 영역과 교차하는 페이지를 `List<PageViewport>` (page + content px 공간의 페이지 원점, §3.4) 로 산출한 후, RenderingPipeline 의 `renderViewport` 진입점에 전달합니다. clip 은 §3.3 의 순차 2블록이 전 매체 공통 적용됩니다.

#### 6.1.1 Compose 레이어 합성 모델 [목표 설계]

화면 측 Compose 레이어는 **outer Box (viewport) → inner Box (변환 layer) → {page chrome layer + content Canvas + content-anchored sub-Box}** 구조로 합성됩니다. content px ↔ screen px 의 zoom/pan 변환은 inner Box 의 명시 변환 layer 가 GPU layer 수준에서 단독 전담하며, page chrome layer / content Canvas / sub-Box 본문은 zoom/pan 을 모르는 content px 공간에서 그립니다 (§8.5 의 2단계 분리). 가역 Viewport 변환의 형식 계약은 §8.6 입니다.

| 레이어 | 책임 | 좌표계 |
|--------|------|--------|
| **outer Box (viewport)** | viewport pixel size 측정 (`onSizeChanged`), viewport clip (`clipToBounds()` — 콘텐츠는 viewport rect 를 넘지 않는다). content px ↔ screen px 변환을 모르는 screen space | screen px (viewport 좌표) |
| **inner Box (변환 layer)** | padded 고정 크기 layout 블록(padded = 문서 누적 크기 + 2 × 여백, 여백 = `ceil(viewport / MIN_SCALE)` — 배율 무관 · 노드 extent 예산 절사값, §21 ⑧ — `requiredSize` 와 같은 dp 경유 정수 px · 고정 constraints) + 같은 블록의 배치 단계가 명시 `GraphicsLayer`(`rememberGraphicsLayer`)에 배율 · 이동 · pivot 을 쓰고(`applyContentTransform` — 쓰기 지점 하나) `placeWithLayer` 로 놓는다 — content px → screen px zoom/pan 변환 GPU 합성. 변환은 composition 이 아니라 배치 단계가 읽어 pan · pinch 프레임에 캔버스가 다시 구성되지 않고([ADR-0246](../../Decisions/ADR-0246-편집화면의프레임단위상태는그리는단계에서읽고뷰포트변환은composition밖에서읽는다.md)), 같은 layer · 같은 위치의 재배치라 레이아웃 변화 통지가 없으며([ADR-0248](../../Decisions/ADR-0248-편집화면뷰포트변환은명시GraphicsLayer속성으로배치단계에서반영한다.md)), padded 치수가 배율과 무관해 pinch 에도 다시 측정하지 않는다([ADR-0250](../../Decisions/ADR-0250-편집화면변환노드의여백은viewport를최소배율로나눈값으로배율과무관하게둔다.md)). pivot 은 layer-local px `(Px, Py) = (viewport.w/2, viewport.h/2)` (center-pivot, §8.6 — 변환 노드가 viewport 좌상단에 놓인다) | content px → screen px |
| **page chrome layer** | 페이지 테두리 — 페이지를 캔버스 배경과 구분하는 화면 전용 표시(§27). 그림자는 없습니다. inner Box 의 첫 자식이라 content Canvas 아래에 합성됩니다. 가시 페이지 사각형(`visiblePageRectsContentPx` — 배치 dim 과 같은 산출)마다 용지 바로 바깥의 띠 네 개(위 · 아래 띠가 좌우로 띠 두께만큼 넓어 모서리를 덮는다)를 안티에일리어싱 없는 채우기로 그립니다. 띠 두께는 화면 1 px 를 표시 배율로 나눈 content px(`screenLengthToContentPx` — §8.4 화면 축 길이 환산)라, 화면에서 띠는 길이 정확히 1 px 의 반열린 구간이 되어 화소 중심을 하나 품고 그 중심은 용지 바깥입니다 — 배율 · pan 위치와 무관하게 늘 화면 1 px 이고 용지 채우기(비 AA)가 덮지 않으며 용지 위 콘텐츠도 덮지 않습니다. 시각 값(화면 px 두께 · 색 `#DDDDDD`)의 출처는 `PageChromeStyle` 하나입니다. content Canvas 와 **같은 content origin 배치**라 원점 이동 없이 그리고, 테두리 바깥 띠는 노드 범위 밖에 그려집니다(§21 ⑧ — 노드 치수는 래스터 절단면이 아님). 배율은 변환에서 배율만 파생한 상태(`pageChromeScaleState`)를 그리기 단계에서 읽습니다 — 배율이 바뀐 프레임(pinch)에만 다시 기록하고 pan 프레임에는 다시 기록하지 않습니다(content Canvas 의 재기록 계기는 그대로). content Canvas 와 같은 `drawInvalidationIsolation()` 격리 layer 를 가집니다 | content px (두께만 표시 배율 역보정) |
| **content Canvas** | 문서 출력 (`renderViewport` — 용지 · 텍스트 · 손글씨 · 도형 · 이미지). page chrome layer 다음 자식이라 그 위에 합성됩니다. content-anchored sub-Box 와 **같은 content origin 배치**(배치 = 정수 px 여백 `(contentOriginX, contentOriginY)` — layout 블록의 배치 람다가 `placeRelative`(배치 layer 없음)로 놓는다 · `size(노드 extent 예산 절사값)`, §21 ⑧)라 노드 원점이 content origin 이고, 그리기 본문은 원점을 옮기지 않습니다. 노드 크기 · 배치와 그리기 입력이 배율 · pan 위치와 무관하므로, 가시 페이지가 그대로인 zoom · pan 은 inner Box 의 변환만 바꾸고 본문을 다시 기록하지 않습니다(재기록 계기는 §10.2, [ADR-0240](../../Decisions/ADR-0240-콘텐츠Canvas재기록은가시페이지집합과문서변경으로한정한다.md)). `drawInvalidationIsolation()` 로 draw 무효화 격리 layer 보유 (transform-neutral compositing 전용 — 기하 identity, 정변환 인자 0) | content px (zoom 무관) |
| **content-anchored sub-Box** | Cursor / Selection / Selection handle / Composing underline / InkPreview / Shape handle / Image handle / Image placement dim · ghost / Reveal highlight Layer. 배치 `(contentOriginX, contentOriginY)`(정수 px 여백) · `size(노드 extent 예산 절사값)` 로 content origin 정합 — 원값(cumW·cumH)은 좌표·pan·입력·컬링이 소비합니다 (§21 ⑧). handle Layer 가 그리는 선택 chrome 의 시각 크기는 이 content px 공간에 놓이되 **배율 역보정된 화면 상수**입니다 — 배율을 draw 시점에 읽어 dp 규격을 나눠 넣으므로 상위 변환 layer 가 zoom 을 다시 곱해도 화면 크기가 일정합니다 ([editor Spec](../editor/editor-spec.md) §27). Cursor Layer 의 blink draw 무효화는 inner Box 공유 layer 로 버블하되, 점멸이 이산 토글이라 반주기당 1회(초당 2회)로 한정됩니다 — content Canvas 는 자체 격리 layer 로 이 버블에서 재기록되지 않습니다 | content px (zoom 무관) |
| **input Layer (EditorInputLayer)** | pointer 좌표 → page-local EMU 역변환 (변환 layer **외부**, outer Box 직접 자식). 역변환은 §11.9 InputCoordinateResolver 가 담당 | screen px → page-local EMU |

```kotlin
val mediaContext = RenderMediaContext(target = RenderTarget.Screen, dpi = dpi, bodies = editorViewModel.bodies)
// viewportCalculator = viewportCalculatorFor(appliedAxis) — 적용 축의 산출점 (§25)
// 같은 page · 같은 원점 · 같은 순서면 직전 목록 인스턴스를 그대로 쓴다 — 목록 인스턴스가 content Canvas 그리기의
//   재기록 키 가운데 하나라, 가시 페이지가 그대로인 zoom · pan 프레임에 목록 때문에 본문을 다시 기록하지 않는다 (ADR-0240)
// 산출은 파생 상태다 — composition 은 결과 목록만 읽어, 같은 인스턴스면 다시 구성되지 않는다 (ADR-0246).
//   목록은 `.value` 로 한 번 읽어 지역 값으로 둔다(그리기 람다가 목록 값을 캡처해야 재기록 키가 유지된다)
val viewportPagesState = remember(document, dpi, appliedAxis, viewportCalculator) {
    derivedStateOf {
        viewportPagesReuse.reuseIfSame(
            viewportCalculator.getPageViewports(
                document = document,
                transformState = transformState,   // 주축 offset · 배율의 source
                viewportSize = viewportSize,
                dpi = dpi
            )
        )
    }
}
val viewportPages: List<PageViewport> = viewportPagesState.value

// outer Box (viewport) — screen space, viewport clip + viewport size 측정
Box(
    modifier = modifier
        .clipToBounds()  // viewport clip 면 — 콘텐츠는 viewport rect 를 넘지 않는다
        .onSizeChanged { viewportSize = it }
) {
    // 변환 layer 인자는 TransformState 가 도출 (§8.6 INV-B) — EditorCanvas 가 산식 재구현하지 않음.
    // 파생 상태다 — composition 은 이 값을 읽지 않고 layout 블록(측정 · 배치)만 읽는다 (ADR-0246, ADR-0248)
    val gfxState = remember(cumulativeContentWidthPx, cumulativeContentHeightPx) {
        derivedStateOf {
            transformState.graphicsLayerSpec(
                viewportWidthPx = Px(viewportSize.width.toFloat()),
                viewportHeightPx = Px(viewportSize.height.toFloat()),
                cumulativeContentWidthPx = cumulativeContentWidthPx,
                cumulativeContentHeightPx = cumulativeContentHeightPx,
                maxNodeExtentPx = Px(ContentCanvasNodeExtentBudget.MAX_NODE_EXTENT_PX)  // 노드 extent 예산 (§21 ⑧)
            )  // {scale, translationX/Y, paddedWidth/Height, contentOriginX/Y, originScreenX/Y}
        }
    }
    // padded 치수 · content origin 은 viewport 크기 · 문서 치수만의 함수 — pan · pinch 프레임에 값이 같다 (ADR-0250)
    val paddedSizeState = remember(gfxState) { derivedStateOf { SizePx(gfxState.value.paddedWidth, gfxState.value.paddedHeight) } }
    val contentOriginState = remember(gfxState) { derivedStateOf { gfxState.value.contentOriginX.value.roundToInt() to gfxState.value.contentOriginY.value.roundToInt() } }
    val contentTransformLayer = rememberGraphicsLayer()   // 변환 전용 명시 layer — 속성은 applyContentTransform 하나만 쓴다

    // inner Box (변환 layer) — content px → screen px 변환 GPU 합성
    Box(
        modifier = Modifier
            .wrapContentSize(align = Alignment.TopStart, unbounded = true)  // 부모 outer Box 의 좁은
            //   constraints 가 padded 를 하향 coerce 하지 않도록 override
            .layout { measurable, _ ->   // requiredSize(padded) 와 같은 동작 — padded 치수만 읽어 pan · pinch 프레임에 다시 재지 않는다
                val (w, h) = paddedSizeState.value
                val placeable = measurable.measure(Constraints.fixed(w.value.toDp().roundToPx(), h.value.toDp().roundToPx()))
                layout(placeable.width, placeable.height) {
                    // 배치 단계 — 변환 산출을 명시 layer 에 쓰고 그 layer 로 놓는다. pan · pinch 프레임은 이 배치만 다시 돈다
                    //   (같은 layer · 같은 위치 — 레이아웃 변화 통지 없음, ADR-0248)
                    contentTransformLayer.applyContentTransform(gfxState.value)  // scale · translation · pivotOffset = (Px, Py) — §8.6 INV-D
                    placeable.placeWithLayer(0, 0, contentTransformLayer)
                }
            }
    ) {
        // content origin 배치 — page chrome layer · content Canvas · content-anchored sub-Box 가 같은 값을 쓴다.
        //   크기는 노드 바인딩 전용 파생값 = ContentCanvasNodeExtentBudget.clampNodeExtentPx(cumulative…)
        //   — 원값은 좌표·pan·입력이 소비 (§21 ⑧). 배치는 정수 px 여백(contentOriginX/Y)이라 배율과 무관하다 — pan · pinch
        //   프레임에 이 노드는 다시 측정 · 배치되지 않는다 (ADR-0250). 배치 블록은 placeRelative 만 한다(배치 layer 없음)
        val contentOriginPlacement = Modifier
            .layout { measurable, constraints ->
                val (originX, originY) = contentOriginState.value
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) {
                    placeable.placeRelative(originX, originY)
                }
            }
            .size(nodeContentWidthPx.toDp(), nodeContentHeightPx.toDp())
        // page chrome layer — 페이지 테두리 (화면 전용, §27). 첫 자식이라 content Canvas 아래에 합성
        PageChromeLayer(
            pageRects = visiblePageRectsContentPx(viewportPages, dpi),   // 배치 dim 과 같은 산출
            scale = chromeScaleState,   // remember { pageChromeScaleState(transformState) } — 배율만 파생, 그리기 단계에서 읽는다
            modifier = contentOriginPlacement.drawInvalidationIsolation()
        )
        // content Canvas — content px 공간 (zoom 무관). 노드 원점 = content origin 이라 원점 이동 없이 그린다.
        //   drawInvalidationIsolation() 이 draw 무효화 격리 layer 를 부여 (transform-neutral, 정변환 인자 0)
        Canvas(modifier = contentOriginPlacement.drawInvalidationIsolation()) {
            drawIntoCanvas { canvas ->
                renderingPipeline.renderViewport(
                    canvas = canvas.nativeCanvas,
                    document = document,
                    viewportPages = viewportPages,
                    mediaContext = mediaContext
                )
            }
        }
        // content-anchored sub-Box (Cursor / Selection / Composing underline / InkPreview / handle Layer) — content origin 정합
        Box(modifier = contentOriginPlacement) {
            // 자식 Layer (Cursor 등) 의 draw 무효화는 최근접 조상 layer (inner Box 변환 layer)
            //   까지 버블한다 — blink 은 이산 토글이라 반주기당 1회(초당 2회)로 한정된다.
            //   content Canvas 는 자체 drawInvalidationIsolation() 격리 layer 를 보유해
            //   이 버블로는 재기록되지 않는다
        }
    }
}
```

위 의사코드의 `graphicsLayerSpec(...)` 는 §8.6 INV-B 가 요구하는 "변환 layer 인자를 `TransformState` 가 도출" 계약을 표현합니다 — `scale` / `translationX` / `translationY` / `paddedWidth` / `paddedHeight` / `contentOriginX(Y)` / `originScreenX(Y)` 가 모두 `TransformState` 한 곳에서 산출됩니다. EditorCanvas 는 산식을 재구현하지 않습니다. 변환 layer 인자 산출은 `TransformState` 의 메서드 (`graphicsLayerSpec`) 가 전담하여 (기존 클래스 확장, INV-F 준수) 분산 산출을 단일 산출점으로 수렴시키며, 그 산출 함수는 배율 `Float` 와 px 길이 `Px` 만 반환합니다 (Android `Offset` 미반환 — 플랫폼 무관, §8.6.2 INV-B). Compose `Offset` wrapping (`originScreenX/Y` → 명시 layer 의 `pivotOffset`) 과 `IntSize` → `Px` 변환은 presentation 호출부 (EditorCanvas 의 `applyContentTransform`) 에 잔류합니다. center-pivot 산출 식의 형식 정의는 §8.6 입니다.

무효화 격리용 transform-neutral (기하 identity) compositing layer (`drawInvalidationIsolation()`) 는 INV-B (정변환 산출 권위)·INV-F (converter 금지선)·ADR-0011 (가역 Viewport 변환 계약) 의 규제 대상이 아닙니다 — 이 layer 는 어떤 정변환 인자도 인코딩하지 않으며 좌표 변환을 수행하지 않습니다. 정변환 권위는 inner Box 의 명시 변환 layer 단일점(쓰기 지점 `applyContentTransform` 하나)에 그대로 남습니다.

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/util/DrawInvalidationIsolation.kt:drawInvalidationIsolation` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/PageChromeLayer.kt:PageChromeLayer` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/VisiblePageRects.kt:visiblePageRectsContentPx`

##### 6.1.1.1 center-pivot 합성 모델 [목표 설계]

변환 layer 의 pivot 은 viewport 중앙 screen point `(Px, Py) = (viewport.w/2, viewport.h/2)` 를 layer-local px 로 그대로 준 값입니다 — 변환 노드가 viewport 좌상단 (0, 0) 에 놓이므로 layer-local pivot 이 곧 viewport 중앙 화면점입니다. 이 center-pivot 은 점변환 `contentToScreen` (§8.6.1) 의 forward 모델 `screen = (content - offset)*scale + Px*(1-scale)` 의 scale-불변 중앙 고정을 layer transform 으로 인코딩하며, GPU layer 합성 결과가 점변환 산식과 동일 forward 변환임을 보장합니다 (§8.6.2 INV-B).

`graphicsLayerSpec` 가 산출하는 스칼라 산식:

```
marginW / marginH   = ceil(viewport.w / MIN_SCALE), ceil(viewport.h / MIN_SCALE)   // 배율 무관 여백 — 정수 px (INV-C)
paddedWidth         = min(cumulativeContentWidthPx  + 2 * marginW, maxNodeExtentPx)   // 노드 extent 예산 절사 (§21 ⑧)
paddedHeight        = min(cumulativeContentHeightPx + 2 * marginH, maxNodeExtentPx)
contentOriginX      = marginW                   // content origin 배치 (노드 안)
contentOriginY      = marginH
scale               = scale
translationX        = (-offsetX - marginW) * scale
translationY        = (-offsetY - marginH) * scale
originScreenX       = viewport.w / 2 = Px      // center-pivot screen-px = layer-local pivot px
originScreenY       = viewport.h / 2 = Py
```

여백은 최소 배율의 가시 치수(`viewport / MIN_SCALE`) 이상이라 어느 배율 · 어느 방향으로 밀어도 viewport 안이 노드 범위로 덮이고, 배율과 무관해 pinch 에 노드 크기 · content origin 배치가 바뀌지 않습니다([ADR-0250](../../Decisions/ADR-0250-편집화면변환노드의여백은viewport를최소배율로나눈값으로배율과무관하게둔다.md)). `paddedWidth/Height` 는 §21 ⑧ 의 노드 extent 예산으로 절사된 값이지만, pivot 은 layer-local px 이고 `translationX/Y` · `contentOriginX/Y` 는 padded 무의존이라 절사가 정변환 모델에 닿지 않습니다.

`GraphicsLayerSpec` 필드 계약명 (`scale` / `translationX/Y` / `paddedWidth/Height` / `contentOriginX/Y` / `originScreenX/Y`) 은 산출 함수가 반환하는 `viewport` 모듈 data class(`GraphicsLayerSpec` — 배율 `Float` 와 `Px` 길이)의 필드명과 1:1 대응합니다 (`originScreenX/Y` 는 screen-px 이자 layer-local px pivot). content Canvas / sub-Box 의 content origin 정합은 `contentOriginX/Y`(content px 공간, layer scale 미적용, 정수)를 참조하며, 변환 layer `translationX/Y` 의 `-margin * scale` (screen px 공간) 과 content origin 에서 상쇄됩니다 (§8.6.2 INV-C 의 2단계 분리).

**content 좌표 공간 extent 의 단일 진실 공급원**: Document.pages 의 cumulative content 높이/너비 (px, dpi 기준, zoom 무관) 의 **원값**이 content 좌표 공간의 extent 이며, `ViewportCalculator.computeCumulativeContentHeightPx(document, dpi)` / `computeCumulativeContentWidthPx(document, dpi)` 가 그 SSoT 입니다 (§11.9). 노드 치수는 그 원값을 §21 ⑧ 의 예산으로 절사한 파생값이며, 두 값의 소비처는 갈립니다 — 원값은 좌표 변환·pan 경계·hit-test·컬링이, 절사값은 노드 크기 바인딩만 소비합니다. page 별 원점(`PageViewport.pageOriginContentPx` — 주축은 page 주축 길이와 페이지 간격의 누적, 교차축은 교차축 원값(상하 모드는 너비, 좌우 모드는 높이)을 중심축 길이로 삼는 정렬, §3.4)도 같은 cumulative 산출 위에 작동하므로 extent 와 원점이 일관됩니다.

**Dirty rect 추적**: Editor 가 변경된 영역을 dirty rect 로 propagate 하면 sub-renderer 가 자기 bounds ∩ dirtyRect 만 그립니다. 변경 외 영역은 이전 frame buffer 가 유지 (Compose Canvas / GraphicsLayer 활용).

### 6.2 PDF Export [목표 설계]

| 항목 | 정책 |
|------|------|
| target | `RenderTarget.Pdf` |
| dpi | PDF 표준 (1pt = 1/72 inch, 12,700 EMU = 1 PDF point). EMU → point 변환은 `point = emu / 12700`. 정의 위치 §8.2 |
| clip | §3.3 의 순차 2블록 — 전 매체 공통. 텍스트·element clip extent(page bounds)가 PDF 페이지 boundary(PageSettings.pageSize)와 자연 일치 — 둘 다 실효 치수 원값이며 배경(§4.1)도 같은 값을 쓴다 (가로 A4 는 842 × 595 pt 박스 — 실효 치수의 정수 반올림, [Export Spec](../export/export-spec.md) INV-EX7). Renderer 가 분배하는 PDF 전용 clip 없음 (합성층 viewport clip 도 경유하지 않는다 — PdfDocument 페이지 Canvas 직결) |
| dirtyRect | null (전체 페이지 그리기) |
| API | `android.graphics.pdf.PdfDocument` |

PDF 매체는 zoom/pan 이 없으므로 content px = 매체 point 로, `TransformState` 변환을 적용하지 않습니다 (§8.5 의 content px 공간이 곧 PDF point 공간).

**PDF 문서 생성 시퀀스**: PDF 문서를 만들고, 페이지마다 박스를 산출해 페이지를 열고(`startPage`) 닫으며(`finishPage`), 끝에 출력 스트림에 한 번 기록하고(`writeTo`) 닫는(`close`) 시퀀스와 페이지 박스의 산출은 [Export Spec](../export/export-spec.md) §3 · §4 가 정합니다 — 박스가 실효 치수를 정수 point 로 반올림한 값이라 렌더 좌표의 페이지 extent 와 한 변에서 0.5 pt 이하로 어긋난다는 사실(소수부 0.5 미만인 변은 박스 밖으로 잘리고 0.5 이상인 변은 칠하지 않는 띠가 남는다)도 그 문서의 INV-EX7 이 소유합니다. Renderer 는 그 시퀀스 안에서 페이지마다 받은 Canvas 에 합성만 합니다 (§12.2).

**벡터 그래픽 보장**:

- TextRenderer 의 `Canvas.drawText` 는 PDF 에서 vector text 로 기록됨 (Android PdfDocument API 정책).
- StrokeRenderer / ShapeRenderer 의 `Canvas.drawPath` 는 PDF 에서 vector path 로 기록됨.
- ImageRenderer 만 raster (Bitmap → PDF image stream).
- FormulaRenderer(§5.7)의 글리프는 `Canvas.drawGlyphs`, 선 · 곡선은 `drawPath` 로 기록된다 — 글리프는 임베딩된 서브셋 Type 3 폰트로 기록되고 이미지가 없다(수식 Spec §7.2).

**폰트 임베딩**: 앱 내장 폰트 (Noto Sans KR / Noto Serif KR / Noto Sans Mono) 를 PDF 에 임베딩. Android PdfDocument API 가 자동 처리 (Typeface.CustomFallbackBuilder 결과의 글리프만 임베딩).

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
| 출력 | Bitmap(페이지 밖 투명) → WEBP_LOSSY q=85(알파 보존) → 디스크 cacheDir |

Thumbnail 매체도 zoom/pan 이 없으므로 content px = 매체 px 로, `TransformState` 변환을 적용하지 않습니다. 진입점 `renderViewport`(내부에서 `renderPage` 로 위임) 자체는 page-local EMU → page-local px(72f 고정) 변환만 수행하며, 그 page-local px 표면을 400×560 출력 Bitmap 에 맞추는 표면-정합 fit(첫 page 의 실효 치수를 contain-fit)은 호출자(`CanvasThumbnailGenerator`)가 별도 `canvas.translate` / `canvas.scale` 로 수행합니다 — Renderer 본문은 이 fit 변환을 모릅니다(§8.4 의 스칼라 변환 계약과 §1.3 "이 거부는 호출자 층위 변환까지 금지하는 것은 아니다" 원칙 그대로).

**알고리즘 (의사코드)**:

```
fun generateThumbnail(document: Document, bodies: BodyLookup, sizePx: IntSize): Bitmap?
    val firstPage = document.pages.firstOrNull()
        ?: return null

    val bitmap = Bitmap.createBitmap(sizePx.width, sizePx.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(TRANSPARENT, CLEAR)   // 페이지 밖 투명 — 페이지 영역만 용지가 칠하고, 페이지 모양은 카드 바탕이 드러낸다 (§27)

    val mediaContext = RenderMediaContext(
        target = RenderTarget.Thumbnail,
        dpi = THUMBNAIL_DPI,  // 72f 고정
        bodies = firstPageBodies, // 첫 page 의 원본만 확보해 쥔 페이지 단위 조회 — pageScopedBodies (§26)
        dirtyRect = null)

    // 표면-정합 fit — 첫 page 의 실효 치수를 표면 안에 uniform 배율로 포함(contain-fit)
    val pageSize = firstPage.pageSettings.pageSize
    val pageWidthPx = pageSize.widthEmu.toPx(THUMBNAIL_DPI)
    val pageHeightPx = pageSize.heightEmu.toPx(THUMBNAIL_DPI)
    val placement = ContainPlacement.of(
        surfaceWidthPx = Px(sizePx.width.toFloat()), surfaceHeightPx = Px(sizePx.height.toFloat()),
        pageWidthPx = pageWidthPx, pageHeightPx = pageHeightPx, marginFactor = 1f)

    canvas.save()
    canvas.translate(placement.offsetXpx.value, placement.offsetYpx.value)
    canvas.scale(placement.scale, placement.scale)
    renderViewport(canvas, document, listOf(PageViewport(page = firstPage, pageOriginContentPx = PointPx.ORIGIN)), mediaContext)
    canvas.restore()
    return bitmap
```

썸네일 표면은 첫 page 단독이므로 `PageViewport` 의 원점은 `PointPx.ORIGIN` `(0, 0)` 고정입니다 — 문서에 교차축이 더 큰 page 가 있어도 Screen 매체의 교차축 중심축 정렬(§3.4)은 썸네일에 적용되지 않습니다 — 썸네일은 페이지 배열 축(§25)과 무관합니다. `renderViewport` 는 원점을 문서에서 스스로 산출하지 않고 전달받은 값만 적용하므로(§3.4), 이 고정값이 그대로 표면 원점이 됩니다.

생성된 Bitmap 은 WEBP_LOSSY q=85 로 부호화되어 Library 모듈의 디스크 캐시(cacheDir) 파일이 됩니다. 썸네일의 수명 — 생성 시점 · 디스크 캐시와 메모리 캐시 · 무효화, 그리고 이 절의 매체 정책 · 호출 알고리즘이 바뀔 때 올리는 렌더 규약 버전 — 은 [Library Spec](../library/library-spec.md) §6 이 정합니다. fit 배치 산식(`ContainPlacement.of`)의 정의는 `app/src/main/java/com/starpiece/typen/viewport/ContainPlacement.kt:ContainPlacement` 이며, 그 입력 extent 는 §3.3 의 텍스트·element clip extent 와 같은 실효 치수입니다.

---

## 7. PDF Export 시각 동등성 [목표 설계]

### 7.1 동등성 보장 메커니즘 [목표 설계]

Screen / PDF / Thumbnail 의 시각 동등성은 다음 4 가지 메커니즘으로 보장됩니다.

| 메커니즘 | 효과 |
|----------|------|
| **동일 `renderPage` entry point** | 매체별 분기 코드 0. 합성 순서 / sub-renderer 호출 동일 |
| **동일 LayoutEngine cache** | line break / 문단 블록 오프셋 / line-local baseline 모두 매체 무관 동일 (측정 격자가 매체 무관 정준 DPI 이고 LayoutEngine 의 cache 가 paragraphId × contentWidthEmu key — 매체별 차이 없음) |
| **동일 폰트 (앱 내장 임베딩)** | Noto Sans KR / Noto Serif KR / Noto Sans Mono 모두 앱 내장 → 디바이스/매체 무관 동일 글리프 |
| **동일 결정론적 Brush** | BrushProfile 굵기와 StrokePathGenerator 의 Catmull-Rom + variable-width outline + tangent-continuous caps (k=0.75) 가 deterministic — 동일 input 동일 output |

매체별 차이는 **래스터 DPI 만**. content px 좌표는 매체 무관 동일하며, 매체 단위 (px / point) 래스터 변환은 `RenderMediaContext.dpi` 의 단일 스칼라로 결정됩니다. Screen 매체에만 추가로 content px ↔ screen px 의 zoom/pan 변환 (§8.6) 이 적용되며, 이는 사용자 viewport 조작이지 시각 동등성 대상이 아닙니다 (PDF / Thumbnail 은 zoom/pan 무관 — content px = 매체 px).

### 7.2 자동 시각 동등성 검증 [목표 설계]

검증은 두 층으로 자연 분리됩니다. 1층은 렌더 기준 비교가 맡습니다 — 기준 문서를 PDF · 썸네일 · 화면 매체로 그려 저장소의 기준 그림과 화소마다 비교하고, 허용 오차가 없습니다. 비교 범위와 갱신 절차의 정본은 [테스트 전략](../../QA/테스트전략.md) §13 입니다.

| 층 | 대상 | 잠그는 불변식 |
|----|------|---------------|
| **1층 — page-local 출력** | `renderPage` 의 Bitmap 산출 (매체 무관 entry) | sub-renderer 5종 + 합성 순서 + §8.4 EMU → pixel 결정론. 결정론적 Brush + 앱 내장 폰트라 같은 환경에서 저장한 그림과 화소까지 비교할 수 있다 |
| **2층 — viewport 합성 (zoom/pan)** | content px ↔ screen px 가역 변환 (§8.6) | §8.6 의 round-trip 가역성 (INV-E). 변환 함수 수준 property + graphicsLayer 합성 instrumented |

가역 Viewport 변환 (§8.6) 의 round-trip 가역성 (INV-E) 은 §8.6 의 **계약 불변식**으로 박혀 있으며, 이를 강제하는 property test 인프라 도입은 본 명세 범위 외의 별개 검증 트랙입니다 (계약 명문화가 우선). graphicsLayer 합성은 GPU layer 이므로 unit Bitmap 캡처가 어렵고, 가역성은 변환 함수 (`TransformState.contentToScreen` / `screenToContent` + 변환 layer 인자 산출) 수준에서 property 로, 최종 화면 정합은 instrumented 로 검증하는 2층 전략이 자연스럽습니다.

PSNR / SSIM 같은 전체 유사도 지표는 쓰지 않습니다 — 획 몇 개만 달라진 회귀는 전체 유사도에 거의 나타나지 않습니다. 정변환 단일 권위 (§8.6.2 INV-B) 의 oracle 범위는 점변환 `contentToScreen` (center-pivot) 과 변환 layer 인자 산출 (`graphicsLayerSpec`) 입니다 — 두 경로가 모두 동일 center-pivot forward 모델 `screen = (content - offset)*scale + Px*(1-scale)` 을 인코딩함을 동치 property 로 봉인합니다.

---

## 8. 좌표 변환 (EMU ↔ pixel / point, content ↔ screen) [목표 설계]

### 8.1 변환 공식 (EMU ↔ 매체 단위) [계약]

매체별 단위 변환의 SSoT 는 `document` 루트의 길이 값 타입 `Emu` · `Px` · `Pt` 와 그 환산 멤버입니다 — `app/src/main/java/com/starpiece/typen/document/Length.kt:Emu` (계약 · 환산 멤버의 입력 정의역은 [Domain Model Spec](../domain-model/domain-model-spec.md) §3.13.6). Renderer 는 변환 상수를 직접 정의하지 않고 그 멤버(`Emu.toPx` · `Pt.toPx`)를 부릅니다.

| 변환 | 공식 | 비고 |
|------|------|------|
| EMU → inch | `inch = emu / 914400` | `Emu.PER_INCH = 914,400` |
| EMU → cm | `cm = emu / 360000` | `Emu.PER_CM = 360,000` |
| EMU → PDF point | `point = emu / 12700` | `Emu.PER_PT = 12,700` (1pt = 1/72 inch) |
| EMU → 매체 px | `px = emu / 914400 * dpi` | 매체 DPI 는 **래스터** DPI — [Overview](../../Overview.md) §5.2 SSoT 표 (PDF·썸네일 72f 고정, 화면 density×160), 정의 위치 §8.2. 텍스트 측정 격자의 정준 DPI 는 이 식의 입력이 아니다 |

### 8.2 래스터 DPI SSoT (매체별 정의 위치) [계약]

값의 SSoT 는 [Overview](../../Overview.md) §5.2 표이며, 본 표는 매체별 **래스터 DPI 의 정의 위치(권위 심볼)** 를 지정합니다.

| 매체 | DPI 정의 위치 (권위 심볼) | 값 |
|------|---------------|-----|
| Screen | `ScreenDensity(LocalDensity.density).dpi` — `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` | 디바이스별 (density × 160) |
| PDF | `PdfFormat.RASTER_DPI` — `app/src/main/java/com/starpiece/typen/presentation/export/PdfFormat.kt:RASTER_DPI` | 72f (PDF 표준) |
| Thumbnail | `CanvasThumbnailGenerator.THUMBNAIL_DPI` — `app/src/main/java/com/starpiece/typen/presentation/library/thumbnail/CanvasThumbnailGenerator.kt:THUMBNAIL_DPI` | 72f (PDF 와 독립 소유, 값 동일) |

각 매체 진입점 (Screen 의 EditorCanvas / PDF 의 PdfExporter / Thumbnail 의 CanvasThumbnailGenerator) 이 본 표의 권위 심볼을 호출하여 `RenderMediaContext.dpi` 에 전달합니다. Renderer 는 `mediaContext.dpi` 만 읽으며, 직접 DPI 를 산출하거나 생성 인자로 받지 않습니다 — 텍스트 renderer 의 래스터 Paint 풀도 그 dpi 로 만듭니다(§9.1). 매체 비교를 위한 값 병기의 본 명세 안 기준 표기는 이 표이며, 다른 절·의사코드의 값 표기는 이 표(및 그 상위 SSoT 인 [Overview](../../Overview.md) §5.2)를 지목하는 파생 표기입니다 — 값이 바뀌면 SSoT 표와 이 표를 먼저 고칩니다. 측정 격자의 DPI 는 이 표의 매체 값이 아니라 [Overview](../../Overview.md) §5.2 의 측정 정준 DPI 이며 `AndroidTextMeasurement` 가 측정 풀에서 읽습니다(§9.1) — 매체 진입점은 측정 DPI 를 전달하지 않습니다.

### 8.3 변환 함수 시그니처 [목표 설계]

```kotlin
/**
 * Page-local EMU 좌표를 매체 단위 (px / point) 로 변환.
 * mediaContext.dpi 가 매체별 단위 결정의 유일한 입력.
 */
fun emuToMedia(emu: Emu, mediaContext: RenderMediaContext): Px =
    when (mediaContext.target) {
        RenderTarget.Screen, RenderTarget.Thumbnail ->
            Px((emu.value.toFloat() / Emu.PER_INCH) * mediaContext.dpi)
        RenderTarget.Pdf ->
            Px(emu.value.toFloat() / Emu.PER_PT)
    }

/**
 * Page-local RectEMU 를 매체 단위 RectF 로 변환 — 4 변을 스칼라 변환에 위임하는 조립뿐 자기 산식 없음.
 * core/rendering 소재. committed page bounds clip(§3.3)과 진행 중 손글씨 프리뷰 clip 이
 * 같은 dpi 로 이 함수 하나를 공유한다(프리뷰 clip 규칙은 Handwriting Spec §5.5 소유).
 */
fun RectEMU.toMediaRectF(dpi: Float): RectF
```

`Emu.PER_INCH` / `Emu.PER_PT` 는 `document` 루트 `Emu` 동반 객체의 단일 정의를 사용합니다 (DRY / SSoT).

### 8.4 Sub-renderer 스칼라 변환 계약 (page-local EMU ↔ content px) [목표 설계]

각 sub-renderer 는 입력 좌표를 EMU (page-local) 로 받으며, 내부에서 `emu.toPx(mediaContext.dpi)`(`Emu.toPx`) 를 호출하여 매체별 단위 (px / point) 로 변환한 후 Canvas drawCall 을 수행한다. Paint 속성 (`textSize`, `strokeWidth` 등) 도 동일한 래스터 DPI 기반 pixel 변환을 적용한다 (텍스트의 래스터 Paint 는 §9.1 의 래스터 풀이 공급한다). 본 계약은 §8.5 체인의 **page-local EMU ↔ content px** 변환 (1단계) 에 한정되며, content px ↔ screen px 의 zoom/pan 변환 (2단계) 은 §8.6 이 다룬다. sub-renderer 는 page-local px 로만 그리며 페이지 원점을 모른다 — page 를 content px 공간의 제자리에 놓는 원점 병진은 `renderViewport` 의 page 별 translate (§3.4) 가 담당한다.

Matrix 기반 일괄 변환은 채택하지 않는다 — Android Canvas API 의 Paint 속성이 matrix 변환 대상이 아니므로, 스칼라 변환 단일 체계로 통일한다.

이 계약의 근거:

1. **Paint 속성 비대칭**: `Canvas.concat(matrix)` 는 draw 좌표만 변환하고 `Paint.textSize`, `Paint.strokeWidth`, `DashPathEffect` interval 은 변환하지 않는다. Matrix 적용 시 Paint 속성의 별도 pixel 변환이 강제되어 이중 변환 경로가 발생한다.
2. **StrokePathGenerator pixel-first 알고리즘**: EMU → pixel 변환 후 Catmull-Rom 보간 + variable-width outline 을 pixel 공간에서 수행한다. halfWidth (pixel) 와 좌표 (EMU) 가 혼재하면 법선 벡터 정규화가 왜곡되므로 Matrix 기반 접근과 호환되지 않는다.
3. **DRY / SSoT**: `Emu.toPx` 단일 멤버가 모든 sub-renderer 의 EMU → 매체 단위 변환을 담당한다. 변환 경로가 단일화되어 DRY 를 보장한다.
4. **Clean Architecture**: 길이 값 타입 `Emu` · `Px` · `Pt` 는 Android 를 쓰지 않는 `document` 루트에 있어 모든 모듈이 쓸 수 있다. `android.graphics.Matrix` 는 Android 타입이라 이 패키지에 둘 수 없다(구조 검사의 `layer-direction`).

매체별 분기 (`Screen/Thumbnail` vs `Pdf`) 는 래스터 `dpi` 값 차이로 자연 흡수된다. PDF 매체에서 `dpi = 72f` 를 전달하면 Screen 공식 (`emu * dpi / Emu.PER_INCH`) 이 PDF 공식 (`emu / Emu.PER_PT`) 과 동일한 결과를 산출한다 (`72 / 914400 = 1 / 12700`).

화면 축(2단계) 길이의 환산도 자기 산식을 두지 않는다 — 화면 dp 로 규정된 길이(선택 chrome 크기 · 핸들 hit 반경 · 메뉴 gap)는 소비자의 `Density` 로 화면 px 화한 뒤(페이지 chrome 테두리 두께는 처음부터 화면 px 상수다) §8.6 의 표시 배율을 나누고, 그 결과에 위와 같은 스칼라 변환을 적용해 content px 또는 page-local EMU 를 얻는다 (권위는 [Overview](../../Overview.md) §5.2 의 화면 길이 → page-local EMU 환산 행, 규격 정본은 [editor Spec](../editor/editor-spec.md) §27).

본 계약은 **래스터 축**이다 — 입력 EMU 를 산출한 텍스트 측정은 정준 DPI 격자(§9.1 측정 풀)이며, 텍스트 sub-renderer 가 세그먼트 안에서 래스터 Paint 로 그리는 글리프 advance 와 측정 EMU 의 px 환산 사이의 잔차는 [ADR-0125](../../Decisions/ADR-0125-측정래스터드리프트의세그먼트drawText유지와상한봉인.md) 가 상한을 봉인한다(PDF 는 측정 · 래스터 DPI 가 같아 잔차 0).

### 8.5 좌표 공간 정의 체인 [계약]

좌표 변환은 §1.5 의 6 공간 체인으로 정의되며, 각 인접 변환의 권위(SSoT)는 단 하나다. 어떤 모듈도 인접 변환을 손으로 재구현하지 않는다 (INV-A).

| 인접 변환 | 권위 (SSoT) | 정변환 | 역변환 | 적용 매체 |
|-----------|-------------|--------|--------|-----------|
| Domain EMU → TextBlock-local EMU | LayoutEngine | 문단 배치(변환이 아님) | — | 전 매체 |
| TextBlock-local EMU → page-local EMU | `LayoutEngine.computePageTextSlice` + `computeContentArea` | contentArea.top 가산 (규칙 정본 [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §1.4) | 감산 (`hitTestText` 내부) | 전 매체 |
| page-local EMU ↔ content px | `Emu.toPx` · `Px.toEmu` (§8.4) 스칼라 + 페이지 원점 병진 `ViewportManagerImpl` (§3.4). 화면 레이어의 점 · 사각형 놓기는 위치 합성 함수 (§8.5.1) | `emu.toPx(dpi)` + 원점 | 원점 감산 + `px.toEmu(dpi)` (교차축 원점은 EMU 화 뒤 EMU 값으로 감산, 주축 원점은 px 공간에서 감산 — §11.9.2) | 전 매체 (원점 병진은 Screen 만 — PDF 는 page 별 전용 표면, Thumbnail 은 원점 `(0, 0)`) |
| content px ↔ screen px | `TransformState` (§8.6) | `contentToScreen` | `screenToContent` | **Screen 만** |
| screen px ↔ Compose Offset | Compose framework | graphicsLayer | pointerInput | Screen 만 |

코드 대응: `app/src/main/java/com/starpiece/typen/document/Length.kt:toPx` · `app/src/main/java/com/starpiece/typen/document/Length.kt:toEmu` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportManager.kt:pageOriginContentPx` · `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:TransformState` · `app/src/main/java/com/starpiece/typen/document/LayoutEngine.kt:computePageTextSlice` · `app/src/main/java/com/starpiece/typen/document/LayoutEngine.kt:computeContentArea`

#### 8.5.1 정변환 / 역변환의 비대칭 합성 [계약]

좌표 변환은 정변환과 역변환의 **합성 방식이 다르다** — 정변환은 2단계 분리, 역변환은 단일 함수 합성이다.

- **정변환 (그리기 방향, page-local EMU → screen px)**: **2단계 분리 합성**.
  - 1단계 (page-local EMU → content px): 각 sub-renderer 가 매체 문맥의 dpi 로 `Emu.toPx` 를 개별 호출 (§8.4) 해 page-local px 로 그리고, `renderViewport` 의 page 별 `canvas.translate(o.x, o.y)` (페이지 원점, §3.4) 가 그 page 를 content px 공간의 제자리에 놓는다. Canvas drawCall 좌표가 content px.
  - 2단계 (content px → screen px): Compose `graphicsLayer` 가 GPU layer 수준에서 합성 (§6.1 / §8.6). Renderer 본문은 2단계를 모른다 (zoom/pan 무관).
- **역변환 (입력 방향, screen px → page-local EMU)**: **단일 함수 합성**. `InputCoordinateResolver.screenPixelToPageLocalEMU` (§11.9) 가 `TransformState.screenToContent` (screen px → content px) + 페이지 원점 감산 + `Px.toEmu` (content px → page-local EMU) 를 한 함수 안에서 순차 합성한다 (주축 · 교차축의 감산 순서는 §11.9.2).

이 비대칭은 의도적이다 — 정변환 2단계는 GPU 합성으로 120Hz 성능을 확보하고 (page-local 그리기와 zoom/pan 합성을 직교 분리), 역변환 단일 함수는 입력 좌표 매핑의 단일 진입점 (SSoT) 을 보장한다. 두 방향이 같은 `TransformState` 인스턴스의 정/역을 사용하므로 round-trip 가역성 (§8.6 INV-E) 이 성립한다.

화면 레이어(caret · 선택 하이라이트 · 조합 밑줄 · 선택 핸들 · 지우개 커서 · 되돌림 강조 사각형 · 이미지 배치 dim · 페이지 chrome · 원본 보존 판정)가 page-local EMU 점 · 사각형을 content px 에 놓을 때는 page 원점 가산과 EMU → px 환산을 손으로 조립하지 않고 **위치 합성 함수** `PointPx.fromPageLocal` · `RectPx.fromPageLocal` 를 한 번 부릅니다 — 원점이 `PageViewport` 로 이미 있으므로 함수는 원점 · dpi 를 인자로 받는 순수 함수이며, 음수 page-local 좌표(owner page 밖 돌출)를 거부하지 않습니다. 캔버스 안에서 page-local px 로 그린 뒤 원점만큼 평행 이동하는 경로(sub-renderer · 획 · 이미지 꼭짓점)의 스칼라 · 길이 환산은 길이 값 타입의 환산 멤버(`Emu.toPx` 등)를 직접 씁니다 ([ADR-0254](../../Decisions/ADR-0254-pagelocal좌표를content픽셀에놓는위치계산은공개위치합성함수하나가맡는다.md)).

조작 중(커밋 전) ephemeral/프리뷰 렌더는 committed 의 per-page translate 를 타지 않고 **owner 페이지 원점을 별도 주입**받아 같은 content px 공간에 도달한다 (§18).

코드 대응: `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:screenPixelToPageLocalEMU` · `app/src/main/java/com/starpiece/typen/viewport/PointPx.kt:fromPageLocal` · `app/src/main/java/com/starpiece/typen/viewport/RectPx.kt:fromPageLocal`

#### 8.5.2 layout-engine-spec 과의 경계 [위임]

page-local EMU / TextBlock-local EMU **공간의 정의 본가는 [Overview](../../Overview.md) §5.6**(횡단 용어)이고, **두 공간 사이의 가산 규칙**은 [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §1.4 소유다. 슬라이스-local(`lineTopInPara`)·line-local(`baselineOffset`) 하위 공간도 같은 문서 §1.4·§3.2.3 소관이며 본 명세는 §5.1 소비 관점에서만 언급한다. 본 명세가 소유하는 것은 §1.5·§8.5 표의 **인접 변환 권위 지정**과 §8.4 / §8.6 의 EMU↔pixel·content↔screen 변환 계약뿐이다 (두 명세 간 정의 중복 0).

### 8.6 가역 Viewport 변환 계약 (content px ↔ screen px) [목표 설계]

Screen 매체의 content px ↔ screen px zoom/pan 변환은 `TransformState` (`viewport` 모듈, Android 타입 의존 0) 가 유일 권위다. 본 변환은 `scale`, `offset` 두 상태 파라미터에 더해 공유 pivot `(Px, Py)` (center-pivot screen point) 를 인자로 받는 가역 쌍이며, forward 와 inverse 가 **동일 pivot `(Px, Py)` 를 공유**하므로 대수적으로 닫힌다. pivot 은 viewport 중앙 screen point `(Px, Py) = (viewport.w/2, viewport.h/2)` 로 산출되며, scale 변동 시에도 화면 중앙에 놓인 content 점이 화면 중앙에 고정된다 (center-pivot — scale-불변 중앙).

#### 8.6.1 가역 변환 쌍 (공유 pivot center-pivot) [목표 설계]

```kotlin
// 정변환 (content px → screen px) — center-pivot. pivot (Px, Py) 는 screen px (default Px(0f)).
fun contentToScreen(
    contentX: Px, contentY: Px,
    transformOriginX: Px = Px(0f), transformOriginY: Px = Px(0f)
): PointPx {
    val screenX = (contentX - offsetX) * scale + transformOriginX * (1 - scale)
    val screenY = (contentY - offsetY) * scale + transformOriginY * (1 - scale)
    return PointPx(screenX, screenY)
}

// 역변환 (screen px → content px) — 동일 pivot (Px, Py) 공유.
fun screenToContent(
    screenX: Px, screenY: Px,
    transformOriginX: Px = Px(0f), transformOriginY: Px = Px(0f)
): PointPx {
    val contentX = (screenX - transformOriginX * (1 - scale)) / scale + offsetX
    val contentY = (screenY - transformOriginY * (1 - scale)) / scale + offsetY
    return PointPx(contentX, contentY)
}
```

변환의 상태 파라미터는 `scale` (∈ [`MIN_SCALE`, `MAX_SCALE`] — 경계 상수 정의는 `TransformState` 영역) 과 `offset` (content px) 두 개이며(pivot · offset · 입출력 좌표의 타입은 길이 값 타입 `Px` 이고 배율만 `Float` 다 — 산식의 `Px` · `Py` 는 타입이 아니라 pivot 의 두 성분 이름이다), 여기에 공유 pivot `(Px, Py)` (center-pivot screen point) 가 인자로 더해진다. `(Px, Py) = (viewport.w/2, viewport.h/2)` 는 viewport size 를 변환식에 도입하나, forward 와 inverse 가 **동일 pivot 을 공유**하므로 round-trip 항등이 유지된다 — 가역성의 토대는 "변환식이 viewport size 를 모른다" 가 아니라 "forward/inverse 가 동일 pivot `(Px, Py)` 를 고정 공유한다" 이다 (이 공유 고정이 INV-C / INV-E 의 토대). pivot default `0f` 는 origin=0 (pivot-naive) forward 와 동치이며, 화면 측 라이브 합성은 항상 center-pivot `(Px, Py)` 를 공급한다. padding 보조량 (여백 — `ceil(viewport / MIN_SCALE)`, 배율 무관) 은 여전히 변환식 밖의 합성 배선 세부다 (INV-C).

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

**INV-A — 좌표 공간 정의 + 변환 SSoT**: 좌표 변환은 §1.5 / §8.5 의 6 공간 체인으로 정의되며, 각 인접 변환의 권위는 표의 SSoT 단 하나다. page-local EMU ↔ content px = 길이 값 타입의 환산 멤버 `Emu.toPx` · `Px.toEmu` (§8.4) 스칼라 + 페이지 원점 병진 `ViewportManagerImpl` 산출 (§3.4), content px ↔ screen px = `TransformState` (본 절). 어떤 모듈도 인접 변환을 손으로 재구현하지 않는다 — 페이지 원점도 소비자가 page 높이·폭으로 스스로 누적하지 않고 산출점(`PageViewport` 운반값 또는 `InputCoordinateResolver.pageOriginContentPx`)의 값을 받아 적용한다.

**INV-B — 정변환 단일 권위**: Screen 매체의 content px → screen px 정변환은 `TransformState` 가 유일 권위다. content px → screen px 정변환의 두 표현 — (1) 점변환 `contentToScreen` (center-pivot), (2) 변환 layer 인자 산출 `graphicsLayerSpec`(Compose 명시 `GraphicsLayer` 에 쓰는 값) — 이 모두 동일 forward 모델 `screen = (content - offset) * scale + Px * (1 - scale)` (`Px = viewport.w/2`, center-pivot) 을 인코딩한다. 변환 layer 인자 (`scale`, `translationX/Y`, `paddedWidth/Height`, `contentOriginX/Y`, `originScreenX/Y`) 는 `TransformState.graphicsLayerSpec` 한 곳에서만 산출되며, EditorCanvas 는 변환 산식을 재구현하지 않고 그 값을 명시 layer 에 쓰는 함수(`applyContentTransform`) 하나로 반영한다. 변환 layer 는 점 변환이 아니라 layer transform 이므로 `contentToScreen(point)` 를 직접 호출할 수 없고, `TransformState` 가 변환 layer 인자 산출 함수 (`graphicsLayerSpec`) 를 제공한다 (신규 변환 클래스가 아니라 기존 `TransformState` 의 메서드 — INV-F 준수). 이 산출 함수는 (`scale`, `offset`) + viewport size + cumulative content size + **노드 extent 예산** (`Px` 길이) 입력의 함수이며 Android 타입을 반환하지 않는다 (`GraphicsLayerSpec` 은 배율 `Float` 와 `Px` 길이만 담는다 — Compose `Offset` 미반환) — `viewport` 모듈의 플랫폼 무관성 (§1.3) 과 INV-F 가 양립한다. 예산 스칼라의 귀결로 `paddedWidth/Height` 만 예산으로 절사된 값이고, `translationX/Y` · `contentOriginX/Y` · pivot `originScreenX/Y` 는 예산에 무의존하다 (§21 ⑧). `GraphicsLayerSpec` 의 필드 계약명은 `scale` / `translationX/Y` / `paddedWidth/Height` / `contentOriginX/Y` (노드 안 content origin 배치 — 정수 px 여백) / `originScreenX/Y` (center-pivot screen-px 이자 layer-local pivot px) 이며, §6.1.1 의사코드 필드명과 1:1 대응한다. 변환 layer 합성의 GPU 결과 (pivot = `(originScreenX, originScreenY)` layer-local px, scale = `scale`, translation = `translationX/Y`) 는 점변환 `contentToScreen(c, Px, Py)` (center-pivot, transformOrigin pivot = `(Px, Py)` 공급) 산식과 동일 변환임을 계약으로 강제한다. 화면 측 라이브 합성(변환 layer 안의 레이어들)은 변환을 다시 적용하지 않고 content px 로 그리므로, 화면 측 라이브 합성 전체가 center-pivot 단일 forward 모델을 공유한다.

**INV-C — paddedSize 일원화**: content px → screen px 정변환은 §8.6.1 의 `(content - offset) * scale + Px * (1 - scale)` 로 수렴한다 — viewport-padding 개념이 변환 식에 존재하지 않는다. 변환 식에 등장하는 pivot 항 `Px * (1 - scale)` 은 **padding 이 아니라 변환의 정의 일부**다 (center-pivot 의 scale-불변 중앙 인코딩). padding 보조량 — 변환 노드의 여백 (`margin = ceil(viewport / MIN_SCALE)`, 배율 무관 정수 px) — 은 변환 layer 합성이 content origin 을 정렬하는 데 쓰이는 별개 양이며, 단일 산출점 (`TransformState.graphicsLayerSpec` 의 `contentOriginX/Y`) 에서만 산출된다. 변환 layer translation 과 content Canvas / sub-Box origin offset 이 그 단일값을 참조하여 정확히 상쇄된다. 두 항은 **서로 다른 좌표 공간**에서 작동한다 — content Canvas / sub-Box origin offset 의 `+margin` 은 content px 공간 (layer scale 미적용), 변환 layer translation 의 `-margin` 은 같은 보조량에 layer scale 이 곱해진 screen px 공간 (`(-offset - margin) * scale`) — 이 둘이 content origin 에서 정확히 상쇄되어 `(content - offset) * scale + Px * (1 - scale)` 로 수렴한다 (§8.5.1 의 2단계 분리 — 여백 값과 무관하게 성립한다). padding 보조량은 변환 식 밖의 합성 배선 세부이며, 좌표 변환 자체는 padding 을 모른다 (pivot 항은 변환의 정의 — padding 부재 진술과 충돌하지 않는다). 분산 재계산은 금지한다. offset clamp 한계 산출 (§11.9.1 `constrainTransform`) · viewport culling · 배치 dim 의 viewport 덮개 사각형이 쓰는 가시 여유는 여백이 아니라 가시 치수 (`visibleW/H = viewport / scale`) 이며, 그 보조량도 `TransformState.visibleSize` 단일 산출점을 참조하며 자체 재계산하지 않는다 — 여백은 최소 배율의 가시 치수 이상이라 모든 배율의 가시 치수를 덮는다. 여기의 padded 치수는 §21 ⑧ 의 예산으로 절사된 **노드 치수**이며, 여백 · 가시 치수와 cumulative content size 원값 자체는 절사되지 않는다.

> 변환 식에 padding 보조량이 없으므로 panning 시 viewport 가장자리에 그려지지 않은 빈 영역 (underdraw) 이 노출될 수 있으며, 그 처리는 "배경을 viewport 전체로 칠하기" 또는 "offset clamp 여유 조정" 으로 수행한다 (좌표 변환 식을 오염시키지 않는다). underdraw 무발생의 시각 검증은 구현 단계 게이트 영역이며, 본 계약은 처리 방식만 박는다.

**INV-D — center-pivot 모델**: Screen zoom/pan 합성의 변환 layer pivot 은 viewport 중앙 screen point `(Px, Py) = (viewport.w/2, viewport.h/2)` 를 layer-local px 로 그대로 준 값으로 고정한다 (center-pivot — 변환 노드가 viewport 좌상단에 놓이므로 layer-local 과 화면이 같은 점). pinch zoom 의 centroid 보정은 `TransformState.zoom` 의 newOffset 산식이 offset 으로 흡수하나 (centroid → offset 전환), scale 변동 시 화면 중앙에 놓인 content 점을 화면 중앙에 고정하는 scale-불변 중앙 기준점 `(Px, Py)` 는 변환 layer pivot 으로 인코딩된다. 정변환 (변환 layer / `contentToScreen`) 과 역변환 (`screenToContent`) 이 동일 pivot `(Px, Py)` 를 공유한다 — forward `screen = (content - offset)*scale + Px*(1-scale)`, inverse `content = (screen - Px*(1-scale))/scale + offset` (§8.6.1). 화면 중앙 고정점 `c* = offset + Px` 가 모든 scale 에서 화면 `Px` 에 불변이며, pivot 항을 누락한 origin=0 모델 (`TransformOrigin(0,0)`) 은 zoom-out 시 content 중심을 화면 좌상단으로 collapse 시키므로 채택하지 않는다. center-pivot screen point `(Px, Py)` 의 SSoT 는 presentation 측 `ViewportPivot.center(viewportSize) = (w/2, h/2)` 이며 (역변환 provider / zoom centroid / culling / clamp 공유), forward Domain 측은 `graphicsLayerSpec.originScreenX/Y` 가 동일 `w/2` 를 산출한다 — 두 산출이 동일 산식을 인코딩하되 동치 property 가 분열을 차단한다. center-pivot pivot 을 공급하는 origin provider 는 활성 유지가 필수다 (폐기하면 origin=0 collapse 회귀). pivot 은 layer-local px 라 §21 ⑧ 의 예산 절사(노드 치수)와 무관하다.

**INV-E — round-trip 가역성**: `content → screen → content == content` 및 `screen → content → screen == screen` 항등이 부동소수 오차 한계 안에서 성립한다 (§8.6.1 증명). 가역성의 토대는 forward 와 inverse 가 **동일 pivot `(Px, Py)` 를 고정 공유**한다는 점이다 — pivot 항 `Px * (1 - scale)` 이 forward 에서 더해지고 inverse 에서 정확히 같은 양으로 빼지므로 round-trip 에서 소거된다. viewport size 는 pivot `(Px, Py) = (viewport.w/2, viewport.h/2)` 를 통해 변환식에 등장하나, forward/inverse 가 동일 pivot 을 공유하는 한 가역성은 viewport size / padding 보조량 / page 수와 **무관하게** 유지된다 (INV-C 의 padding 식 부재 + 공유 pivot 고정이 가역성을 구조적으로 보장). 가역성은 주석이 아니라 property 로 강제하며, scale ∈ [`MIN_SCALE`, `MAX_SCALE`] 전 범위 / offset 임의 / 공유 pivot `(Px, Py)` 그리드에서 검증한다 (property test 인프라 도입은 별개 검증 트랙 — §7.2).

**INV-F — converter 금지선**: 좌표 변환 SSoT 는 길이 값 타입 `Emu` · `Px` · `Pt` 의 환산 멤버 (EMU ↔ 단위) 와 `TransformState` (content ↔ screen zoom/pan) 두 곳이며, 페이지 원점 병진(page-local ↔ content 의 page 별 평행 이동)은 기존 구현체 `ViewportManagerImpl` 안의 단일 순회가 산출한다 (§3.4 — 원점을 적용하는 공용 변환 helper 도 두지 않고 소비자가 산출값을 그대로 가산한다. 텍스트 선택·caret 의 rect 변환 함수(§18.1)도 그런 소비자의 하나다). 좌표 변환을 전담하는 신규 layer / 클래스를 도입하지 않는다. 변환의 격상이 필요하면 기존 두 권위(길이 값 타입 · `TransformState`)의 멤버를 확장한다 (§8.4 의 'Matrix 일괄 변환 기각' 4 근거와 동형의 금지선). 이 금지선은 좌표 SSoT 의 분열 (변환이 여러 클래스에 흩어져 정/역 일관성을 잃는 것) 을 차단한다.

#### 8.6.3 입력 역변환과의 일관성 [목표 설계]

§11.9 의 `InputCoordinateResolver.screenPixelToPageLocalEMU` 가 수행하는 입력 역변환은 본 절의 정변환과 **동일 `TransformState` 인스턴스의 정/역** 이다. 역변환의 진입점은 §8.5 6 공간 체인의 6번째 공간 (Compose Offset, `pointerInput` event) 이다. EditorInputLayer 가 `pointerInput` 좌표를 변환 layer **외부** (outer Box 직접 자식, §6.1.1) 에서 받으므로, 그 Compose Offset 은 screen px (viewport 좌표) 와 동일 좌표계다 (체인 5↔6 는 항등 — 변환 layer 를 거치지 않은 raw viewport 좌표). 따라서 역변환은 screen px 진입점에서 시작한다. 역변환은 `transformState.screenToContent` (center-pivot pivot `(Px, Py)` 공급 — INV-D) 로 screen px → content px 환산 후 `Px.toEmu` 로 page-local EMU 환산한다 (§8.5.1 의 단일 함수 합성). 정변환 (변환 layer) 과 역변환이 동일 pivot `(Px, Py) = ViewportPivot.center` 와 동일 `TransformState` 의 `scale` / `offset` 을 공유하므로 round-trip (INV-E) 이 성립한다. zoom centroid 보정은 `TransformState` 단일 인스턴스가 offset 으로 흡수하고 scale-불변 중앙 기준점은 공유 pivot `(Px, Py)` 가 담당하므로, 정·역 양측이 모두 "offset 결과 + 공유 pivot" 만 소비한다 (centroid 를 직접 보지 않음).

#### 8.6.4 editor-spec §5.5 와의 직교 분담 [목표 설계]

[Editor Spec](../editor/editor-spec.md) §5.5 는 "element 좌표 산술 (이동 offset / 리사이즈 종횡비 / 회전 역보정 / Shape geometry 정점 / style 교체) 은 Presentation·Application Layer 책임이며, Editor (Domain Layer) 는 element 좌표를 해석하지 않는다" 를 규정한다. 본 명세 §8.4 / §8.5 / §8.6 은 "그 완성된 element 의 page-local EMU 좌표를 누가 (Presentation) 어떻게 (길이 값 타입의 환산 멤버 / `TransformState`) 매체 px / screen px 로 변환·합성하나" 를 규정한다. 두 계약은 **직교 분담** 이다 (모순 0):

- editor-spec §5.5 = **"Domain 은 좌표를 해석하지 않는다"** (Editor 는 완성 EMU element 를 id 매칭 swap).
- renderer-spec §8.x = **"그 EMU 좌표를 Presentation 이 6 공간 체인 (§8.5) 으로 변환·합성한다"**.

ReplaceOverlay (editor-spec §5.5) 가 다루는 element 의 EMU 좌표는 §8.5 체인의 page-local EMU 공간이며, 그 EMU 를 산출하는 입력 역변환은 §11.9 `InputCoordinateResolver` (screen px → page-local EMU) 다. editor-spec §5.5 가 위임하는 "Presentation 측 좌표 산술" 의 변환 권위가 본 명세의 길이 값 타입 환산 멤버 + `TransformState` (INV-F converter 금지) 임이 두 spec 의 접점이다.

---

## 9. 캐싱 정책 [계약]

렌더 파이프라인 전역의 캐시 무효화 진입점은 없습니다 — 항목은 각 캐시가 정한 경로(상한 LRU, 비트맵 캐시는 같은 키 다른 원본의 교체와 편집 세션 해제 `release` 도 — [Image Spec](../image/image-spec.md) §5.3)로만 바뀌고, 매체 파라미터 변경도 캐시 무효화가 아닙니다 — 래스터 DPI 는 렌더마다 매체 문맥에서 읽으므로 텍스트 renderer 가 그 dpi 의 래스터 풀로 바꾸고(§9.1) 도형 경로 캐시는 key 의 dpi 로 가르며(§5.3), 폰트 자산 · 측정 정준 DPI 변경은 스택 재조립 사건입니다. Paint 풀(§9.1 · §9.2)의 캐시 수명은 풀 인스턴스(래스터 풀은 텍스트 renderer 가 보유한 그 dpi 의 풀, 측정 풀은 측정 스택)의 수명이고, 비트맵 캐시(§9.3)는 편집 스택에서 앱 수명 단일 인스턴스, PDF · 썸네일 스택에서 호출마다 새 인스턴스입니다(수명 배치의 정본은 [Foundation Spec](../foundation/foundation-spec.md) §4.1). §9.4 baseline 캐시는 LayoutEngine 소유입니다. 렌더 파이프라인은 캐시를 보유하지 않습니다([ADR-0204](../../Decisions/ADR-0204-렌더파이프라인전역캐시무효화진입점의폐지.md)).

### 9.1 Paint Pool [계약]

**코드 대응**: `app/src/main/java/com/starpiece/typen/typography/adapter/android/PaintPool.kt:PaintPool`

`PaintPool` 은 **텍스트 전용**입니다. `TextFormat` 이 적용된 `Paint` 를 공급하는 단일 소재이며, 인스턴스는 역할(`PaintPoolRole`)별로 둘로 나뉩니다 — **래스터 풀** ↔ `TextRenderer` (`app/src/main/java/com/starpiece/typen/core/rendering/TextRendererImpl.kt:TextRendererImpl`), **측정 풀** ↔ baseline/텍스트 폭 측정의 `AndroidTextMeasurement` (`app/src/main/java/com/starpiece/typen/typography/adapter/android/AndroidTextMeasurement.kt:AndroidTextMeasurement`). 두 소비자는 서로의 풀을 쓰지 않으며 생성 시 역할을 검사합니다. 역할은 텍스트 플래그 조합의 SSoT 이기도 합니다(아래 "역할별 텍스트 플래그").

**적용 범위**:

| Sub-renderer | Paint 조달 |
|--------------|-----------|
| TextRenderer | `PaintPool.acquirePaint(format)` — 본 절. 양쪽 정렬 줄은 `acquireGlyphPaint(format)` + `decorationLines(format)` |
| StrokeRenderer | 자체 보유 상수 `Paint` 필드 (brush 종류별) — 풀 미경유 |
| ShapeRenderer | 자체 보유 `Paint` 필드 (line / fill) 를 style 별로 재설정 — 풀 미경유 |
| ImageRenderer | 자체 보유 `Paint` 필드 (bitmap / border / crop) — 풀 미경유 |
| FormulaRenderer | 렌더 호출 안의 지역 `Paint` 하나 — 풀 미경유. 글리프 Paint 의 텍스트 플래그는 래스터 역할 값(`PaintPoolRole.RASTER` — 선형 advance + 서브픽셀 위치)을 그대로 쓴다 |

Stroke / Shape / Image 는 서식 조합의 카디널리티가 낮아 인스턴스 수명 동안 유지되는 소수의 `Paint` 필드로 충분합니다. 풀링은 line 마다 서식이 갈리는 텍스트 축에만 필요합니다.

**풀링 방식 — 링 버퍼 (키 없음)**:

`PaintPool` 은 캐시가 아니라 **고정 크기 링 버퍼**입니다. 생성 시 `maxPoolSize` (기본 10) 개의 `Paint` 를 미리 만들고, `acquirePaint` 는 다음 인덱스의 인스턴스를 꺼내 `format` 으로 재설정해 돌려줍니다. 조회 키가 없으므로 같은 `TextFormat` 이라도 **매 호출이 새 슬롯**을 소비합니다 — 재사용되는 것은 `Paint` 할당이지 설정 결과가 아닙니다. 설정 비용의 실제 절감은 §9.2 의 Typeface / FontMetric 캐시가 담당합니다.

**호출자 계약 (수명)**: 반환된 `Paint` 는 **이후 `maxPoolSize` 회의 `acquirePaint` 까지만** 유효합니다. 그 뒤에는 같은 슬롯이 다른 서식으로 덮어써집니다. 반환값을 보관하지 말고 즉시 소비해야 합니다. `releasePaint` 는 API 대칭을 위한 no-op 이며 호출 의무가 없습니다.

**DPI 와 역할은 키가 아니라 인스턴스 축**: `dpi` 는 생성자 인자이고 `paint.textSize = fontSizeInPoints.toTextSizePx(dpi).value`(글자 크기 전용 환산 `Pt.toTextSizePx` — 연산 순서가 `Pt.toPx` 와 달라 래스터 풀에서 1 ulp 다를 수 있어 따로 둔 계약, [Domain Model Spec](../domain-model/domain-model-spec.md) §3.13.6) 산출에만 쓰입니다. 역할도 인스턴스 축입니다 — **래스터 풀**은 매체 래스터 DPI(렌더 시점 매체 문맥의 `dpi` — 화면 = density × 160 / PDF·썸네일 = 72, §8.2)로 만든 별도 인스턴스이고, **측정 풀**은 매체 무관하게 측정 정준 DPI(`CanonicalLayoutDpi.DPI`, [Overview](../../Overview.md) §5.2)로 만들며 생성 시 그 값이 고정됩니다(정준값이 아니면 생성이 거부됩니다). 두 풀의 생성 경로는 역할별 팩토리(측정 / 래스터) 하나씩입니다. 측정 풀은 렌더 스택 조립 함수(화면 · PDF · 썸네일 공통 — §11.10)가 만들어 레이아웃 측정에 넘기고, 래스터 풀은 **텍스트 renderer 가 매체 문맥의 dpi 로 만들어 소유**합니다(조립 함수는 래스터 풀을 만드는 공급 함수만 넘깁니다) — `app/src/main/java/com/starpiece/typen/core/rendering/TextRendererImpl.kt:TextRendererImpl` · `app/src/main/java/com/starpiece/typen/core/rendering/assembly/RenderStackAssembler.kt:assemble` ([ADR-0255](../../Decisions/ADR-0255-렌더경로의dpi는매체문맥하나에서읽고렌더러는dpi를생성인자로받지않는다.md)). 따라서 래스터 DPI 변경은 캐시 무효화 사건이 아니라 텍스트 renderer 가 그 dpi 의 **래스터 풀 인스턴스로 바꾸는** 사건(dpi 가 바뀔 때만 교체)이고, 측정 정준 DPI 는 상수라 변경 사건 자체가 없습니다(상수 또는 폰트 자산이 바뀌면 전 문서의 줄바꿈이 바뀌는 스택 재구성 사건입니다).

**역할별 텍스트 플래그**: 역할이 Paint 의 텍스트 플래그 조합을 정합니다 — **측정 풀 = 선형 advance(`isLinearText = true`)**, **래스터 풀 = 선형 advance + 서브픽셀 위치(`isLinearText = true ∧ isSubpixelText = true`)**. 선형 advance 는 글리프 advance 를 정수 ppem 절사 · 힌팅 반올림에서 떼어내 em 에 선형으로 두므로 측정 격자가 DPI 무관해지고, 같은 산식의 advance 를 래스터 풀도 쓰므로 세그먼트 단위 `drawText`(§5.1)가 유지됩니다. 서브픽셀 위치는 측정에 무영향이라 측정 풀에는 켜지 않고, 래스터 풀에서만 글리프 위치의 정수 px 스냅을 막습니다. `hinting` 은 기본값 유지입니다(선형 advance 아래에서 advance 에 무영향). 플래그는 풀 Paint 생성 시 base 로 설정되고 `acquirePaint` 의 서식 적용에서 재보장됩니다(`textSkewX` 와 같은 이유 — 풀 순환 재사용 누수 방지). 근거는 [ADR-0124](../../Decisions/ADR-0124-텍스트측정래스터Paint의선형advance채택.md), 측정↔래스터 잔차의 상한은 [ADR-0125](../../Decisions/ADR-0125-측정래스터드리프트의세그먼트drawText유지와상한봉인.md).

**서식 적용의 단일 소재**: `acquirePaint` 가 typeface / textSize / color / underline / strikethrough / fake italic / 역할별 텍스트 플래그를 모두 설정합니다. fake italic 은 `paint.textSkewX = ITALIC_SKEW_X` (`-0.25f`) 이며, 앱 내장 폰트가 italic 자산을 동봉하지 않으므로 모든 italic 표현이 이 경로를 탑니다. 양쪽 정렬 줄 전용으로 두 멤버를 더 둡니다 — `acquireGlyphPaint(format)` 은 `acquirePaint` 와 같되 밑줄 · 취소선 플래그를 끈 Paint(같은 링 버퍼 슬롯 · 같은 수명 계약 — 렌더러는 segment 마다 한 번 받아 그 segment 의 단위 전부에 쓴다)이고, `decorationLines(format): List<TextDecorationLine>` 은 밑줄 → 취소선 순서의 선 치수(`offsetFromBaselinePx` — Android `underlinePosition` · `strikeThruPosition` 의미 그대로 선 윗변과 baseline 의 거리, 아래가 양수 · `thicknessPx` · `color` = 글자 색)이며 장식이 없으면 빈 목록입니다(장식이 있으면 치수를 읽으려고 링 버퍼 슬롯 하나를 소비한다). 장식 여부 · 치수 · 색은 이 풀이 정하고, 렌더러는 그 치수로 양쪽 정렬 줄의 segment 구간을 긋기만 합니다 (§5.1).

**통계**: `getStatistics()` 가 획득 횟수와 두 캐시의 hit / miss / 생성 횟수를 `PaintPoolStatistics` 로 노출합니다.

**Thread-safety**: 단일 스레드 전제입니다 — 링 인덱스와 통계 카운터에 동기화가 없습니다.

### 9.2 Typeface / FontMetric LRU 캐시 [계약]

**코드 대응**: `app/src/main/java/com/starpiece/typen/typography/adapter/android/PaintPool.kt:PaintPool` · `app/src/main/java/com/starpiece/typen/typography/adapter/android/FontResolver.kt:FontResolver`

두 캐시 모두 `PaintPool` 내부에 있습니다 — 별도 클래스가 아닙니다. §9.1 의 링 버퍼가 설정 결과를 보존하지 않으므로, 반복 설정 비용을 실제로 걷어내는 것은 이 두 캐시입니다.

`FontResolver` 의 자산 경로 상수에는 수식 폰트 `ASSET_FORMULA_MATH`(New Computer Modern Math Book)도 있다 — 수식 엔진에 등록하는 폰트 바이트와 수식 렌더러의 글리프 폰트가 함께 읽는 유일한 경로이고, 문자 서식의 `FontFamily` 해석에는 쓰지 않는다(`app/src/main/java/com/starpiece/typen/typography/adapter/android/FontResolver.kt:ASSET_FORMULA_MATH`, 수식 Spec §3 FML-INV12).

| 캐시 | 키 | 크기 | 값 |
|---|---|---|---|
| Typeface | `(fontFamily, isBold, isItalic)` | 20 | `Typeface` |
| FontMetric | `(fontFamily, isBold, isItalic, fontSize)` | 50 | `CachedFontMetrics` |

**Typeface 캐시**: 로딩 비용 (`Typeface.CustomFallbackBuilder` + AssetManager 폰트 로딩) 을 최소화합니다. miss 시 `FontResolver.resolve(fontFamily, bold)` 로 위임합니다 — `FontResolver` 가 앱 내장 폰트 family 를 lazy 로 빌드하고 fallback chain 을 붙이는 폰트 SSoT 입니다. MONOSPACE 는 `addCustomFallback` 으로 한글 fallback 을 얹어 **NotoSansMono → NotoSansKR → system** chain 을 만듭니다 (API 29+). 목표 hit rate 95%+ 는 성능 목표이며 자동 측정 게이트가 아닙니다.

**FontMetric 캐시**: `getFontMetrics(format)` 이 baseline 산출에 쓰이는 `Paint.FontMetrics` 를 캐시합니다. 키에 `fontSize` 가 추가로 들어가는 것은 metric 이 크기 의존이기 때문입니다.

**수명**: 두 캐시를 비우는 공개 API 는 없습니다 — 항목은 각 LRU 상한으로만 밀려납니다. 두 캐시는 풀 인스턴스마다 있어 수명이 그 풀과 같습니다: 래스터 풀의 캐시는 텍스트 renderer 가 보유한 그 dpi 의 풀, **측정 풀의 캐시는 측정 스택(LayoutEngine 세대)** 의 수명입니다. 래스터 DPI 변경은 §9.1 의 래스터 풀 교체를 따르고, 측정 정준 DPI 상수 또는 폰트 자산 변경은 무효화가 아니라 스택 재구성 사건입니다(§9 머리).

`FontFamily` 의 정의는 [Domain Model Spec](../domain-model/domain-model-spec.md) 영역입니다.

### 9.3 Bitmap 캐시 (Image) [계약]

**코드 대응**: `app/src/main/java/com/starpiece/typen/core/rendering/image/cache/ImageBitmapCache.kt:ImageBitmapCache`

이미지 원본 키로 디코딩된 원본 · LOD Bitmap 을 캐시하는 `ImageBitmapCache` (생성 인자는 화면 원본 디코드 작업자 디스패처 하나 — 기본값이 한 번에 하나만 도는 작업자라 PDF · 썸네일 스택은 인자 없이 만든다). 원본 바이트를 디코딩하는 비용을 element 그릴 때마다 반복 발생하지 않도록 합니다. 렌더러는 PDF · 썸네일에서 `get(element.body, 원본)`(그 자리에서 디코드), 화면에서 `screenOriginal(element.body, 원본, 문맥의 원본 조회)`(기다리지 않는다 — 준비 전이면 작업자에 디코드를 요청하고 `Pending`. 문맥의 원본 조회가 요청의 세션 표지다), 그리고 `getLod(element.body, lod)` 로 비트맵을 얻고(§5.4 · §26), 실패하면 null 을 받습니다. hit 는 원본 키 인스턴스 정체성으로 판정합니다. 편집 화면은 같은 인스턴스를 `ScreenOriginalBitmaps`(준비 신호 `readyEpoch` · 보존 범위 `retain` · 준비 대기 `awaitDecoded`)로도 씁니다(§26 · [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §22, [ADR-0247](../../Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md)).

**정본**: 공개 표면 · 바이트 예산 LRU(상한 50MB, 크기 기준 `allocationByteCount`) · 보존 범위 저장(LRU 상한 밖) · `get` · `getLod` · `screenOriginal` 알고리즘 · 디코드 작업자(합치기 · 버림 · 세대 · 실패 기억) · 원본 키 정체성 확인 · 항목이 밀려나고 교체되는 경로는 [Image Spec](../image/image-spec.md) §5.3 이 정본입니다. 이 절은 렌더 캐시로서의 자리만 적습니다.

**디스크 cache**: 본 cache 는 메모리 LRU 만. 디스크 cache 는 .typen `media/` 자체 (디스크 cache 별도 운용 안 함).

**수명**: 편집 스택 인스턴스는 편집 ViewModel 이 만들어질 때 그 원본 조회로 세션을 시작(`begin`)하고 해제될 때 끝냅니다(`release`) — 지금 세션의 해제는 비트맵을 모두 비우고 그 전에 낸 화면 디코드 요청의 결과를 넣지 않으며, 다음 세션이 시작한 뒤 온 앞 세션의 해제는 그 세션 요청과 LRU 만 놓습니다([ADR-0249](../../Decisions/ADR-0249-편집이미지비트맵캐시는지금편집세션의해제에서만전부비운다.md)). 호출자는 그 해제 하나입니다([Image Spec](../image/image-spec.md) §5.3 · [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §22). 인스턴스 수명은 §9 머리가 적습니다.

### 9.4 Baseline 캐시 (LayoutEngine 위임) [계약]

Renderer 는 baseline 캐시를 별도 보유하지 않습니다. LayoutEngine 의 `ParagraphLineLayout` cache ([LayoutEngine Spec](../layout-engine/layout-engine-spec.md)) 의 `line.baselineOffset` / `line.lineHeight` 를 그대로 사용합니다 (DRY / SSoT).

LayoutEngine cache miss 시에는 Renderer 가 `getLineLayout` 호출로 강제 산출을 트리거하지 않으며, 호출 측 (Editor / ViewModel) 이 `applyTextFlowChange` / `layoutDocument` 를 통해 caching 을 보장한 후 Renderer 를 호출하는 것을 전제로 합니다.

코드 대응: `app/src/main/java/com/starpiece/typen/document/LayoutEngine.kt:getLineLayout` · `app/src/main/java/com/starpiece/typen/document/LayoutEngine.kt:applyTextFlowChange` · `app/src/main/java/com/starpiece/typen/document/LayoutEngine.kt:layoutDocument`

---

## 10. 성능 목표 [목표 설계]

### 10.1 Frame time / Memory / PDF / Thumbnail 목표 [목표 설계]

| 항목 | 목표 |
|------|------|
| Screen frame time | 120Hz (프레임 예산 8.3 ms) — 판정 정의(시나리오별 `frameOverrunMs` P95 ≤ 0, 측정 중 120Hz 유지 전제) · 측정 조건 · 현행 기준선은 [프레임 성능 측정](../../QA/프레임성능측정.md)이 소유한다 |
| 메모리 사용량 | 같은 회차 Library 유휴 대비 증분 PSS(GC 직후) 512 MiB 이하 — 판정 정의 · 측정 조건 · 누수 판정 · 현행 기준선은 [메모리 측정](../../QA/메모리측정.md)이 소유한다 |
| PDF Export | 10 페이지 < 3 초 |
| Thumbnail 생성 | < 100 ms (첫 PermanentPage) |

### 10.2 최적화 기법 [목표 설계]

| 기법 | 적용 위치 |
|------|----------|
| **Viewport 기반 렌더링** | Screen 매체 — `ViewportCalculator.getPageViewports` 가 viewport 와 교차하는(membership) 페이지만 `List<PageViewport>` 로 산출해 `RenderingPipeline.renderViewport` 에 전달 |
| **Dirty rect culling** | Sub-renderer 가 자기 bounds ∩ dirtyRect 만 그림. dirtyRect 미교차 element / paragraph 는 skip |
| **graphicsLayer zoom/pan 합성** | Screen 매체 — content px → screen px 변환을 GPU layer 단독 합성 (§6.1 / §8.6). page-local 그리기 (Canvas)와 직교 → zoom/pan 시 Canvas 본문 재그리기 회피. content Canvas 의 노드 크기 · 그리기 입력은 배율 · pan 위치와 무관하고(§6.1.1) 가시 페이지 목록은 같은 page · 같은 원점이면 같은 인스턴스라, 본문 재기록 계기는 가시 페이지 집합 · 원점 변경, 문서 인스턴스 변경, 원본 상주 신호 · 원본 비트맵 준비 신호(둘 다 그리기 단계의 State 읽기 — 준비 신호는 [ADR-0247](../../Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md)), 합성 제외 집합 · 매체 문맥 변경, 노드 크기 변경(문서 extent) 뿐입니다 ([ADR-0240](../../Decisions/ADR-0240-콘텐츠Canvas재기록은가시페이지집합과문서변경으로한정한다.md)) |
| **Paint pool** | §9.1 — 동일 format 의 Paint 재사용 |
| **Typeface LRU** | §9.2 — Typeface 로딩 비용 최소화 (95%+ hit rate) |
| **Bitmap cache** | §9.3 — 이미지 디코딩 비용 최소화 |
| **LayoutEngine baseline cache** | §9.4 — line break / baseline 재계산 회피 |
| **EphemeralPage 좌표 직접 산출** | LayoutEngine 의 paragraph cache 를 그대로 EphemeralPage contentArea 의 (0, 0) 부터 누적 — 매체별 변환 트릭 0 |
| **무효화 격리 layer** | Screen 매체 — `drawInvalidationIsolation()` (§6.1.1) 이 content Canvas 와 page chrome layer 에 compositing 전용 layer 를 부여해, caret·오버레이의 draw 무효화가 공유 layer 에 도달하더라도 두 노드의 재기록으로는 이어지지 않음. 두 노드의 크기 · 배치는 배율 · pan 위치와 무관해 zoom · pan 프레임에는 inner Box 변환 layer 의 속성만 바뀌고 이 layer 는 옮겨지지 않는다. content Canvas 는 다시 기록되지도 않고, page chrome layer 는 테두리 두께가 표시 배율의 함수라 배율이 바뀐 프레임(pinch)에만 다시 기록된다 — pan 프레임에는 다시 기록되지 않는다([ADR-0240](../../Decisions/ADR-0240-콘텐츠Canvas재기록은가시페이지집합과문서변경으로한정한다.md) — 재기록 횟수의 1차 근거는 실기기 프레임 측정의 `Typen:renderViewport` 구간 횟수). graphicsLayer zoom/pan 합성 항의 "Canvas 본문 재그리기 회피" 를 유휴 상태에서도 실효화 |

본 명세는 최적화 기법의 적용 위치만 명시합니다. 구체 구현 (Compose `GraphicsLayer` / Bitmap reuse 등) 은 별도 영역.

---

## 11. 인터페이스 (Kotlin 시그니처) [목표 설계]

### 11.1 RenderingPipeline interface [목표 설계]

Renderer 의 public API. ViewModel / PdfExporter / CanvasThumbnailGenerator 가 호출하는 진입점. 여러 페이지를 내는 매체(PDF)는 호출자가 페이지 루프를 돌며 페이지마다 `renderPage` 를 부른다 — 페이지마다 그 페이지 원본만 쥔 매체 문맥을 넘기기 위해서다(§26).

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
     * 가시 영역 (viewport) 안 페이지만 그린다. Screen 매체 최적화 진입점.
     *
     * viewportPages 의 각 PageViewport (§11.8) 는 Page 와 그 page 의 원점 (content px 공간 안
     * page 좌상단 — 주축 누적 · 교차축 문서 최대 길이 중심축 정렬, §3.4) 을 결합한다.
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
     * renderPage (PDF / Thumbnail) 경로는 미전달(default emptySet)로 매체
     * 무관성을 보존한다.
     */
    fun renderViewport(
        canvas: Canvas,
        document: Document,
        viewportPages: List<PageViewport>,
        mediaContext: RenderMediaContext,
        skipElementIds: Set<ElementId> = emptySet()
    )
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

각 sub-renderer 는 SRP 단위 인터페이스다. 새 element 종류는 인터페이스 추가만으로 끝나지 않는다 — `DefaultPageRenderer` 의 분배 갈래 · 생성자 인자 · 렌더 스택 조립 함수(§11.10)가 함께 바뀌며(§1.3), 분배는 포괄 갈래 없는 분기라 누락이 컴파일 오류로 드러난다. 전체 지점은 [element 종류 추가 가이드](../../Guidelines/element종류추가가이드.md).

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
    /** StrokeElement 를 매체에 그린다. 문맥의 원본 조회로 점 열(화면은 원본이 없으면 LOD)을 얻어 Brush 별 결정론적 outline path 적용 (§26). */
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
        strokeWidthMarginPt: Pt = Pt(0f)
    )
}

interface ImageRenderer {
    /** ImageElement 를 매체에 그린다. 문맥의 원본 조회로 원본(화면은 없으면 LOD)을 찾아 ImageBitmapCache 조회 (§26). */
    fun render(canvas: Canvas, element: ImageElement, mediaContext: RenderMediaContext)
}

interface BackgroundRenderer {
    /** Page 배경(용지)을 그린다. PageSettings.background 종류별 분기. 페이지 테두리는 그리지 않는다 (§27). */
    fun render(canvas: Canvas, pageSettings: PageSettings, mediaContext: RenderMediaContext)
}
```

코드 대응: `app/src/main/java/com/starpiece/typen/core/rendering/TextRenderer.kt:TextRenderer` · `app/src/main/java/com/starpiece/typen/core/rendering/StrokeRenderer.kt:StrokeRenderer` · `app/src/main/java/com/starpiece/typen/core/rendering/ShapeRenderer.kt:ShapeRenderer` · `app/src/main/java/com/starpiece/typen/core/rendering/ImageRenderer.kt:ImageRenderer` · `app/src/main/java/com/starpiece/typen/core/rendering/BackgroundRenderer.kt:BackgroundRenderer` · `app/src/main/java/com/starpiece/typen/core/rendering/DefaultPageRenderer.kt:dispatchOverlayElement`

수식 sub-renderer interface 도 이 패키지에 있다 — 페이지 렌더러가 직접 쓰지 않고 텍스트 renderer 가 수식 segment 를 넘긴다(§5.1 · §5.7).

```kotlin
interface FormulaRenderer {
    /** 수식 조판 결과를 원점(그 Canvas 의 px — 왼쪽 baseline 점)에 그린다. 칠이 "색을 정하지 않음" 인 글리프 · 선 · 채움은 runColor. */
    fun render(canvas: Canvas, layout: FormulaLayout, originX: Px, baselineY: Px, runColor: Int, mediaContext: RenderMediaContext)
}
```

코드 대응: `app/src/main/java/com/starpiece/typen/core/rendering/FormulaRenderer.kt:FormulaRenderer`

### 11.4 RenderMediaContext data class [목표 설계]

§3.2 참조.

```kotlin
data class RenderMediaContext(
    val target: RenderTarget,
    val dpi: Float,
    val bodies: BodyLookup,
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
// data class PointEMU(val x: Emu, val y: Emu) — document 루트 정의

/** EMU 단위 사각형. Domain Model Spec §3.13.1 정의. */
// data class RectEMU(val left: Emu, val top: Emu, val right: Emu, val bottom: Emu) — document 루트 정의
```

### 11.8 PageViewport (data class) [목표 설계]

`renderViewport` 의 입력 — Page 와 그 page 의 원점 (content px 공간 안 page 좌상단, §3.4) 을 결합.

```kotlin
/**
 * 가시 영역 안 한 Page 의 렌더 명세.
 *
 * @property page 그릴 Page (PermanentPage / EphemeralPage)
 * @property pageOriginContentPx content 좌표계 (px, content 공간 — §8.5) 안 page 좌상단 (PointPx).
 *   주축 성분 = 앞선 page 들의 주축 길이와 그 사이 페이지 간격의 누적, 교차축 성분 = 문서 교차축 최대 길이
 *   중심축 정렬 ((L − l) / 2) — 상하 모드는 x = (W − w) / 2 · y = 높이와 간격의 누적, 좌우 모드는 그 거울 (§3.4 · §25).
 *   RenderingPipeline 이 page 별 `canvas.translate(o.x, o.y)` 를 통해 page 좌표계 분리.
 *   단위는 dpi 기준 content px (zoom 무관 — content px → screen px 변환은 graphicsLayer §8.6 후속 합성).
 *   기본값이 없다 — 생성자마다 원점을 명시한다.
 */
data class PageViewport(
    val page: Page,
    val pageOriginContentPx: PointPx
)
```

PageViewport 의 산출 책임은 외부 (ViewportCalculator — `ViewportManagerImpl` 의 원점 단일 순회) 이며, Renderer 는 결과를 적용만 합니다. 원점 타입 `PointPx` 는 Domain Layer 의 px 좌표 값 타입([Domain Model Spec](../domain-model/domain-model-spec.md) §3.13)으로, `PageViewport` 는 Compose 타입에 의존하지 않습니다 — 매체 무관 파이프라인 인터페이스(§11.1)의 입력이라 Screen 밖의 Thumbnail 스택도 같은 데이터를 구성하며, 그 원점은 `PointPx.ORIGIN` 입니다 (§6.3).

### 11.9 ViewportCalculator / InputCoordinateResolver interface (ISP 분리) [계약]

화면 측 viewport 산출과 입력 좌표 변환은 **소비자 주 책임 기준**으로 두 interface 로 분리됩니다 (ISP — Interface Segregation Principle). 단일 구현체 `ViewportManagerImpl` 이 두 interface 를 모두 구현합니다.

**축별 인스턴스** — 두 interface 는 각자 `val axis: PageFlowAxis` 를 노출하며, 모든 산출은 그 축의 주축 · 교차축 역할(§25)로 계산됩니다. 축은 메서드 인자가 아니라 구현체의 생성 인자(`ViewportManagerImpl(axis)` — 기본값 없음)이고, 편집 스코프의 공유 의존 묶음이 축마다 불변 인스턴스 하나를 만들어 인터페이스 타입 접근자 `viewportCalculatorFor(axis)` · `inputCoordinateResolverFor(axis)` 로 내줍니다. 메서드 시그니처는 축과 무관하며, 화면은 적용 축(§25)의 인스턴스를 골라 씁니다 — 방향 전환 writer 만 전환 전 축과 전환 뒤 축의 인스턴스를 함께 씁니다.

**ISP 분리 근거 — 소비자 매트릭스 (실측)**:

| 소비자 | ViewportCalculator | InputCoordinateResolver |
|--------|:------------------:|:-----------------------:|
| EditorCanvas — 캔버스 본문과 캔버스가 쥔 뷰포트 중재기 (렌더링 viewport 산출 + content size — 본문 / 초기/점프/추종/되돌림/방향 전환/화면 유지 배치 + 재-clamp — 중재기, 주 책임) | O (주 — 12 메서드 전부) | O (부 — `pageOriginContentPx`, 도형 liveShape 프리뷰 owner 원점 주입 + 선택 도형/이미지 ephemeral 렌더 레이어 owner 원점 주입 + 이미지 배치 고스트 원점 + 커서 추종 트리거 키의 원점 주축 성분 / `pageLocalEmuToScreenPx`, element · 텍스트 컨텍스트 메뉴 anchor 정변환 + 스포이드 그림 provider 의 고를 영역 — §12.4 / `captureViewportAnchor`, 뷰포트 이탈 시점의 앵커 캡처 — §24.3 — 와 방향 전환 직전 화면 중앙 캡처 — §25 / `captureViewportAnchorOn`, 페이지 명령 직전 화면 중앙 캡처 — §24.8) |
| EditorInputLayer (터치 좌표 변환 — 주 책임) | O (부 — `constrainTransform` 단독, pan/pinch cascade 매 step) | O (주 — 역·정변환 + element 재귀속의 원점 차 `pageOriginDeltaEmu` + 조작 중 element band 의 최근접 해상 `screenPixelToNearestPageLocalEMU` + `axis` — 페이지 사각형 밖 게이트의 교차축 비교 · 입력 세션 재시작 키) |
| InkPreviewLayer (진행 중 손글씨 stroke / ERASER 커서 프리뷰 — §18.1) | — | O (주 — `pageOriginContentPx` 직접 호출, 레이어 내부 해석. owner 원점 캐시의 키에 `axis`) |

두 주 소비자 모두 자신의 주 책임 interface 외에 상대 interface 도 일부 사용합니다. EditorInputLayer 는 `constrainTransform` 하나만을 목적으로 `ViewportCalculator` 에 의존하며 (12 메서드 중 다른 메서드는 쓰지 않음), EditorCanvas 는 owner 원점 주입 · 배치 고스트 원점 · 커서 추종 트리거 키의 주축 성분 산출에 `InputCoordinateResolver.pageOriginContentPx` 를, 컨텍스트 메뉴 anchor 배치와 스포이드 그림 provider 의 고를 영역 산출에 `pageLocalEmuToScreenPx` 를, 뷰포트 이탈 시점의 앵커 캡처와 방향 전환 직전의 화면 중앙 캡처에 `captureViewportAnchor` 를 사용합니다. **InkPreviewLayer 는 예외로 resolver 를 생성 인자로 직접 주입받아 레이어 안에서 owner 원점을 해석합니다** — 진행 중 stroke 의 per-point 갱신이 EditorCanvas 재구성을 유발하지 않게 하기 위한 배치이며, 산출원은 EditorCanvas 경로와 동일한 `pageOriginContentPx` 하나입니다 (SSoT 는 하나). 이 교차 의존은 ISP 순도를 완전히 만족시키지 않는 **수용된 긴장**입니다 — 구현체가 `ViewportManagerImpl` 단일이라 인터페이스 추가 분할의 LSP 대체 후보가 없고, 분할 시 DI 등록·양쪽 배선·테스트 fake 가 3중화되는 비용이 ISP 순도보다 크다고 판단해 분할하지 않습니다.

코드 대응: `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:pageOriginContentPx` · `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:pageLocalEmuToScreenPx` · `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:captureViewportAnchor` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorDependencies.kt:viewportCalculatorFor` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorDependencies.kt:inputCoordinateResolverFor`

#### 11.9.1 ViewportCalculator [계약]

EditorCanvas 가 주로 의존하는 viewport 산출 + cumulative content size · fit 상자 산출 + 초기/점프/추종·되돌림/방향 전환·화면 유지 배치 transform 산출 + transform clamp (`constrainTransform` · `constrainTransformKeepingCenterAxis`) interface (12 메서드 + `axis`). `constrainTransform` 의 직접 호출자는 **둘**, 직접 호출 사이트는 **셋**입니다. **입력 어댑터**(`viewportCascade`)는 pan/pinch 제스처와 선택 드래그 가장자리 자동 스크롤 매 step 의 `TransformState.zoom`/`pan` cascade 직후 1 곳에서 호출합니다. **뷰포트 중재기**(편집 캔버스가 캔버스 수명으로 쥔다 — [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §15) 안의 직접 호출 사이트는 **2 곳**입니다.

1. **재-clamp writer** — 문서·viewport 기하가 바뀌었을 때 이미 보유한 `transformState` 를 재-clamp 합니다. 발화 키는 (누적 콘텐츠 높이, 누적 콘텐츠 폭, viewport 크기, 적용 축) — clamp 밴드 산출 입력의 4-키 전집합이고, 중재기는 처리 입력에서 이 부분집합이 바뀌었을 때만 이 writer 를 실행합니다. `transformState` 자신은 키가 아닙니다 — 제스처·center·pageJump write 로 재발화하지 않습니다. 주축 clamp 밴드는 주축 누적 길이에서, 교차축 clamp 는 교차축 최대 길이에서만 파생하므로 fit 상자는 이 키 집합에 들지 않습니다. 적용 축이 키인 이유: page 가 한 장이면 두 축의 누적 치수가 같아(상하 (최대 폭, 높이 합) = 좌우 (폭 합, 최대 높이)) 방향 전환이 누적 치수로는 재발화를 일으키지 않으므로, 아래 직전 기준이 옛 축 스냅숏으로 남아 다음 교차축 크기 변화의 중심축 보정이 한 번 빠지는 것을 막습니다. 문서 축소나 viewport 리사이즈로 기존 transform 이 새 clamp 밴드 밖으로 벗어난 stale 상태를, 사용자의 다음 제스처 없이도 그 프레임 안에서 정정합니다. 방향 전환 직후의 재발화는 전환 writer 결과(이미 clamp 를 지남)에 대해 항등입니다.

   **중심축 보존 보정** — 문서 교차축 최대 길이 L(상하 모드는 최대 폭, 좌우 모드는 최대 높이)이 바뀌면 다른 page 들의 원점 교차축 성분도 함께 움직입니다(§3.4). 그래서 이 writer 는 발화마다 직전 발화의 `(문서 식별자, dpi, 적용 축, 교차축 최대 길이)` 기준을 문서별 뷰포트 상태에 보관해 두고, 다음 다섯 조건이 **모두** 참일 때만 `constrainTransformKeepingCenterAxis` 로 교차축 offset 에 부호 있는 반-차 `(L′ − L) / 2` 를 더한 뒤 clamp 합니다 — 그 밖의 발화는 `constrainTransform` 을 그대로 직접 호출합니다.

   - 사용자 변형 래치가 서 있음 (pan·pinch·페이지 점프·커서 추종·되돌림 노출·방향 전환·화면 유지가 뷰포트를 옮긴 뒤)
   - 직전 기준과 같은 문서
   - 직전 기준과 같은 dpi
   - 직전 기준과 같은 적용 축 (방향 전환 프레임은 "같은 배치의 교차축 크기 변화" 가 아니다 — 전환 writer 가 이미 맞춘 변환에 보정이 이중으로 얹히지 않는다)
   - 교차축 최대 길이가 직전 기준과 다름

   보정량은 원점 교차축 성분과 같은 반-차 식(§3.4)이라 편집하지 않은 page 들이 화면에서 교차축으로 움직이지 않으며, Undo·Redo 로 길이가 되돌아가면 같은 규칙이 반대 부호로 적용됩니다. 보정을 clamp **이전**에 더하므로, 문서가 끝단 여유까지 화면 교차축 안에 들어 clamp 가 교차축 중앙으로 수렴시키는 구간과 길이가 줄어 새 clamp 범위가 교차축 offset 을 묶는 구간에서는 clamp 결과가 보정값을 흡수합니다.

   래치가 서지 않은 구간은 초기 center write(아래 2 항)가 새 기하 기준 초기 배치(fit 배율과 목표점)를 절대값으로 다시 쓰므로 보정하지 않습니다 — 두 writer 의 발화 조건이 서로소라, 어느 writer 가 먼저 실행되든 보정은 한 번만 적용됩니다. 문서가 바뀌면 기준을 새 문서의 현재 축 · 현재 길이로 다시 채우므로, 문서 전환 프레임은 보정하지 않고 그 문서 안의 첫 길이 변화부터 보정합니다. 뷰포트 중재기의 처리 순서는 문서 전환 래치 초기화 → 방향 전환(§25) → 재-clamp(이 writer) → 페이지 점프 → 커서 추종 → 되돌림 노출 → 화면 유지(§24.8)입니다 — writer 열거의 선언 순서 하나가 이 순서이고, 한 처리에서는 키가 바뀐 writer 만 이 순서로 돕니다([ADR-0257](../../Decisions/ADR-0257-편집화면뷰포트writer는중재기하나가코드에적힌순서로처리한다.md)). 화면 유지는 산출이 이미 clamp 를 지나 같은 처리의 마지막 write 이고, 그 앞의 세 writer 는 같은 처리 안에서 앞 writer 가 쓴 `transformState` 를 실시간으로 읽어 그 위에서 산출하므로(점프는 교차축을 보존하고, 추종 · 되돌림은 여백 밴드 밖인 축만 옮긴다), 먼저 반영된 교차축 보정을 출발값으로 이어받습니다. 보정의 정확성은 이 처리 순서를 전제합니다. 앞 writer 의 결과가 뒤 writer 의 키를 바꾸면 그 writer 는 같은 처리가 아니라 다음 composition 의 처리에서 실행됩니다. 초기 center write 는 composition 밖 상태(초기 배치 기준 크기 · 래치 등)를 관측하는 장수명 수집이 부르는 writer 로 이 순서 밖이며, 발화 조건이 보정과 서로소라 순서가 결과를 가르지 않습니다.
2. **초기 center write** (§12.1) — `computeInitialTransform` 에 **ime inset 이전 측정 높이**(basis)와 진입 뷰포트 앵커(§24 — 없으면 null)를 넘겨 배율·목표점 offset 을 산출한 뒤, 그 결과를 **유효 viewport**(ime 축소가 반영된 높이)로 `constrainTransform` 에 1 회 통과시켜 내부 clamp 밴드까지 유효 높이에 맞춥니다 (아래 `computeInitialTransform` 의 "두 공간 규칙"). 두 높이가 같은 프레임(ime 축소량 0)에서 이 합성은 항등 연산입니다. 발화 트리거는 (기준 크기, 교차축 최대 길이, 적용 축, 사용자 변형 래치, 문서 id) 이며 — 교차축 최대 길이는 빈 문서 판정의 입력이다 — 적용 축이 트리거에 있으므로 축이 바뀐 뒤의 기준값 분기(§16 · §20 · §23)가 옛 축의 commit 을 "지금과 같은 트리거" 로 오판하지 않습니다.

그 밖의 경로 — 페이지 점프·커서 추종·되돌림 노출·방향 전환·화면 유지(§16·§20·§23·§25·§24.8) — 는 `computePageJumpTransform` / `computeBringIntoViewTransform` / `computeAnchorCenteredTransform` 을 통해 `constrainTransform` 을 간접 경유합니다.

viewport 리사이즈의 원천에는 분할 화면 진입·회전뿐 아니라 **소프트 키보드 표출로 인한 캔버스 축소**도 포함됩니다 — 호스트 조립층이 ime inset 을 소비해 캔버스 측정 높이 자체가 줄어들며(§20.1), 그 프레임의 재-clamp 는 `viewportSize` 변화로 발화합니다. **초기 center 의 배율·중앙 offset 산식은 이 리사이즈에 반응하지 않습니다** — 그 basis 높이가 ime inset 이전 측정 높이로 고정되어 있어(위 2 항), 재-clamp 만 이 리사이즈에 반응합니다. 별도 ViewModel 이 transform 을 보유하지 않습니다.

**pan 경계 (`constrainTransform`)** — 배율을 `[MIN_SCALE, MAX_SCALE]` 로 자른 뒤 offset 을 축 역할마다 다른 규칙으로 clamp 합니다. center-pivot forward(§8.6)에서 화면 중앙(pivot)은 배율 불변 고정점이며 그 content 좌표가 `offset + P` 라는 사실이 두 규칙의 토대입니다. 아래 `P` 는 그 축의 viewport pivot(viewport 길이의 절반), `V` 는 그 축의 viewport 길이, `s` 는 배율입니다.

```
주축:   C = 문서 주축 누적 길이
        offset' = clamp(offset, −P, C − P)                   // 화면 중앙의 content 좌표가 [0, C] 안
교차축: W = 문서 교차축 최대 길이,  m = CROSS_AXIS_EDGE_MARGIN_FACTOR · V   // 여유 (화면 px)
        s·W + 2m ≤ V  →  offset' = (W − V) / 2               // 중앙 수렴 (segmentCenterOffset(0, W, V))
        그 밖         →  offset' = clamp(offset, P(1 − s)/s − m/s,  W − (V − P(1 − s))/s + m/s)
```

- **주축** — 화면 중앙이 가리키는 문서 주축 좌표가 `[0, C]` 안에 머뭅니다. 경계가 배율과 무관하고 밴드가 비지 않으므로(C > 0) 주축에는 중앙 수렴 갈래가 없습니다 — 짧은 문서도 주축으로 움직이며, 주축 끝까지 밀면 첫 · 끝 page 의 가장자리가 화면 중앙까지 옵니다(화면 절반 여유).
- **교차축** — 문서가 양쪽 여유 `m` 까지 화면 교차축 안에 들면 문서 교차축 가운데에 고정하고, 아니면 문서 양 끝 변과 화면 변 사이에 화면 px `m` 만큼 회색이 보이는 자리까지 pan 합니다. pan 밴드의 중점이 수렴값과 같아 두 갈래는 경계에서 연속이며, 경계 근방 float 오차로 하한이 상한을 넘으면 수렴값을 씁니다. 여유 비율 `CROSS_AXIS_EDGE_MARGIN_FACTOR` 는 0.12 인 독립 상수입니다 — 펜으로 페이지 가장자리를 쓰기 편한 자리로 끌어올 수 있게 맞춤 여백(`MARGIN_FACTOR` 의 한쪽 4%)보다 넓게 둡니다. 그래서 맞춤 배율(§21 ⑤)에서도 문서 교차축이 화면 교차축의 `1 − 2 · 0.12`(76%)를 넘으면 수렴하지 않고 pan 밴드에 듭니다 — 좌우 배열의 세로 용지처럼 교차축이 맞춤을 정하는 화면에서는 맞춤 상태에서도 교차축으로 화면의 ±8% 까지 움직입니다. 커서 추종 여백 비율(`FOLLOW_EDGE_INSET_FACTOR`, §20.6)과는 공유하지 않으며, 여유가 그 여백 이상이라 추종 정렬값은 교차축 pan 밴드 안에 듭니다(§20.3).
- 값이 바뀌지 않으면 입력 `TransformState` 인스턴스를 그대로 돌려줍니다(멱등 — 재-clamp 무write). 산식의 SSoT 는 domain 순수 함수 `TransformState.clampMainAxisOffset` · `TransformState.clampCrossAxisOffset` 이며 `constrainTransform` 은 축 역할로 성분을 골라 두 함수에 넘기고 다시 조립할 뿐입니다. 근거는 [ADR-0201](../../Decisions/ADR-0201-pan경계의주축화면중앙과교차축여유중앙수렴.md) 입니다.

```kotlin
interface ViewportCalculator {

    /** 이 산출점이 묶인 페이지 배열 축 — 주축 · 교차축 역할의 기준 (§25). */
    val axis: PageFlowAxis

    /**
     * 가시 영역 안 page 들의 PageViewport list.
     * 각 PageViewport 에 페이지 원점 pageOriginContentPx (content px 공간 안 page 좌상단 —
     * 주축 누적 · 교차축 문서 최대 길이 중심축 정렬, §3.4) 포함. 가시 판정은 주축 구간 교차만
     * 쓴다 — viewport 주축 content 구간은 transformState 의 주축 offset 과 배율로 정한다
     * (시작 = offset − P·(1 − s)/s, 길이 = 가시 주축 길이).
     *
     * @param document 렌더링 대상 Document.
     * @param transformState 현재 transform 상태 — 주축 offset · 배율의 source.
     * @param viewportSize viewport 의 pixel 크기 — 0 이면 빈 list 반환.
     * @param dpi 매체 dpi (page dimension pixel 환산 + culling 정합 source).
     * @return 가시 영역 안 PageViewport list.
     */
    fun getPageViewports(
        document: Document,
        transformState: TransformState,
        viewportSize: IntSize,
        dpi: Float
    ): List<PageViewport>

    /**
     * 화면이 덮는 주축 구간 (content px — 닫힌 구간 RangePx) — getPageViewports 의 culling 구간(위 시작 · 길이 산식).
     * viewport 가 비면 null. 편집 화면의 원본 비트맵 보존 띠의 기준이다(§26).
     */
    fun visibleMainRangeContentPx(
        transformState: TransformState,
        viewportSize: IntSize
    ): RangePx?

    /**
     * 주축 구간 range 와 겹치는(교차 길이 > 0) page 와 그 원점 — 원점 규칙은 getPageViewports 와 같다.
     * getPageViewports = getPageViewportsInMainRange(visibleMainRangeContentPx(…)).
     */
    fun getPageViewportsInMainRange(
        document: Document,
        range: RangePx,
        dpi: Float
    ): List<PageViewport>

    /**
     * Document / viewportSize / transform 변경 시 transform 의 한계 (zoom 최소·최대 / pan 경계) 적용.
     * pan 경계는 위 "pan 경계" 규칙 — 주축은 화면 중앙이 문서 주축 범위 안, 교차축은 여유 중앙
     * 수렴 또는 여유 pan 밴드.
     * 화면 측 transform 은 본 메서드의 결과만 신뢰한다 (clamp 단일 진실 공급원).
     * offset clamp 는 content space (§8.5) 에서 작동하며, 가역 변환 (§8.6) 과 동일 content 공간 위에 있다.
     * 직접 호출자는 둘, 직접 호출 사이트는 셋이다 — 입력 어댑터 (pan/pinch cascade
     * 직후 1 곳) 와 뷰포트 중재기 (2 곳). 중재기의 두 사이트는 재-clamp writer
     * (문서·viewport 기하 · 적용 축 4-키 트리거, `transformState` 는 키가 아니다 — 중심축 보존
     * 보정 조건이 참인 발화는 constrainTransformKeepingCenterAxis 를 대신 경유한다) 와 초기
     * center write (computeInitialTransform 결과를 유효 viewport 로 1 회 통과시키는 clamp
     * 합성) 이다. 페이지 점프·커서 추종·되돌림 노출·방향 전환·화면 유지·중심축 보존 보정은
     * computePageJumpTransform / computeBringIntoViewTransform / computeAnchorCenteredTransform /
     * constrainTransformKeepingCenterAxis 를 통해 간접 경유한다.
     *
     * @param document 렌더링 대상 Document.
     * @param transformState clamp 대상 TransformState.
     * @param viewportSize viewport 의 pixel 크기 — 0 이면 transformState 그대로 반환.
     * @param dpi 매체 dpi.
     * @return clamp 후의 TransformState (값이 같으면 입력 인스턴스 그대로).
     */
    fun constrainTransform(
        document: Document,
        transformState: TransformState,
        viewportSize: IntSize,
        dpi: Float
    ): TransformState

    /**
     * content 공간의 세로 크기 (px, dpi 기준, zoom 무관) — 상하 모드는 전 page 높이와 이웃한 page 사이
     * 간격의 합(주축 누적), 좌우 모드는 전 page 높이의 최대(교차축 최대 길이 — 원점 Y 의 중심축 길이 H).
     * 반환값은 원값이며 content 좌표 공간 extent 의 정본이다. 노드 치수는 이 값을
     * §21 ⑧ 의 예산으로 절사한 파생값이다 (§6.1).
     *
     * @param document 누적 산출 대상 Document.
     * @param dpi 매체 dpi.
     * @return content 세로 크기 (px). 빈 pages 는 Px(0f).
     */
    fun computeCumulativeContentHeightPx(document: Document, dpi: Float): Px

    /**
     * content 공간의 가로 크기 (px) — 상하 모드는 전 page 폭의 최대(교차축 최대 길이 — 원점 X 의
     * 중심축 길이 W, 원점 X = (W − w) / 2, §3.4), 좌우 모드는 전 page 폭과 이웃한 page 사이 간격의 합(주축
     * 누적).
     * page 마다 pageSize 가 다를 수 있음을 전제한 정책이다 — 교차축은 첫 page 가 아니라 전
     * page 의 max 다. 반환값은 원값 — 노드 치수 예산 절사는 소비측 파생이다 (§21 ⑧).
     *
     * @param document 누적 산출 대상 Document.
     * @param dpi 매체 dpi.
     * @return content 가로 크기 (px). 빈 pages 는 Px(0f).
     */
    fun computeCumulativeContentWidthPx(document: Document, dpi: Float): Px

    /**
     * 초기 fit 의 대상 상자 (폭, 높이) (px) — 주축은 첫 (단일) page 의 주축 길이, 교차축은 문서
     * 교차축 최대 길이다 (상하 모드: 최대 폭 × 첫 page 높이, 좌우 모드: 첫 page 폭 × 최대 높이).
     * fit-whole 초기 scale + 첫 페이지 anchor 배치의 대상이며, 누적 크기와 의미상 구분되는
     * 1급 개념이다 (fit 과 첫 페이지 anchor 는 fit 상자를, pan/padding/culling 과 clamp 는
     * 누적 크기를 사용 — 주축 누적 전체로 fit 하면 긴 문서가 과축소된다). 상자의 중심이 곧 첫
     * page 의 중심이다 (교차축은 중심축 정렬). 반환값은 원값 — 노드 치수 예산 절사는 소비측
     * 파생이다 (§21 ⑧).
     *
     * @param document 산출 대상 Document.
     * @param dpi 매체 dpi.
     * @return fit 상자 (폭 px, 높이 px — SizePx). 빈 pages 는 폭 · 높이 Px(0f).
     */
    fun computeFitBoxPx(document: Document, dpi: Float): SizePx

    /**
     * fit-whole 배율 초기 배치 TransformState 산출 — 목표점은 뷰포트 앵커 지점, 앵커가 없으면
     * 첫 페이지 중앙이다 (얇은 위임 — fit 상자로 TransformState.computeFitScale 과
     * TransformState.centered 양축 중앙 배치를 산출하고, anchor 가 있으면 그 목표점만 앵커 지점으로
     * 바꾼 뒤 constrainTransform 으로 clamp).
     * viewportSize width/height <= 0 이거나 fit 상자 폭 <= 0 이면 TransformState.IDENTITY 반환.
     *
     * 목표점 규칙: 배율은 anchor 유무와 무관하게 항상 fit-whole(TransformState.computeFitScale)
     * 이다. anchor 가 null 이면 목표점은 첫 페이지 중앙(fit 상자 중앙 — TransformState.centered).
     * anchor 가 있으면 해상된 페이지의 anchor.point(페이지 사각형 밖이면 그 사각형으로 clamp, 주축
     * 성분은 그 page 주축 끝에서 content 1 px 안쪽까지 — §24.4) — 두 축 모두
     * TransformState.segmentCenterOffset(segmentStartPx = 앵커의 그 축 content 좌표, segmentLengthPx
     * = 0f, 그 축 viewport 길이) 로 목표점 = pivot 원리를 앵커 지점에 적용한다. 페이지 해상 순서는
     * ① anchor.pageId ② 없으면 anchor.pageIndex 를 [0, pages.lastIndex] 로 clamp 한 순번이며,
     * 페이지가 하나라도 있는 문서에서 앵커는 언제나 어떤 페이지로 해상된다 — 손상되었거나 다른
     * 문서에서 온 anchor 에도 예외를 던지지 않는다 (§24.4).
     *
     * 두 공간 규칙: 본 메서드에 전달되는 [viewportSize] 세로 성분은 **ime inset 이전 측정
     * 높이**입니다 — 소프트 키보드 표출로 캔버스가 축소돼도 배율·초기 배치는 재산출되지
     * 않습니다. 나머지 모든 소비처(재-clamp·컬링·현재 page 파생·추종 여백 분모·방향 전환)는 축소된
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
     * 대상 page 를 viewport **주축** 중앙에 배치하는 TransformState 산출 (얇은 위임 —
     * TransformState.segmentCenterOffset(대상 page 원점의 주축 성분, 대상 page 주축 길이,
     * viewport 주축 길이) 로 주축 offset 산출 후 constrainTransform 으로 clamp, §16.1).
     * 원점의 교차축 성분은 쓰지 않는다 — 교차축 offset · scale 은 currentTransform 값을 보존한다
     * (교차축 크기가 다른 page 로의 점프도 교차축 위치를 옮기지 않는다). viewportSize 퇴화 또는
     * targetPageId 미발견은 currentTransform 그대로 반환한다 (no-op).
     *
     * @param document 대상 Document.
     * @param targetPageId 점프 대상 PageId.
     * @param currentTransform 점프 전 TransformState (교차축 offset · scale 보존 대상).
     * @param viewportSize viewport pixel 크기 — 0 이면 currentTransform 그대로 반환.
     * @param dpi 매체 dpi.
     * @return 대상 page 주축 중앙 배치 + clamp 통과한 TransformState.
     */
    fun computePageJumpTransform(
        document: Document,
        targetPageId: PageId,
        currentTransform: TransformState,
        viewportSize: IntSize,
        dpi: Float
    ): TransformState

    /**
     * page-local EMU 사각형 (caret · 되돌림 대상 등) 을 여백 밴드 (§20.2·§20.6 — 각 축 양 끝을
     * 들여놓은 가시 영역) 안으로 **축별** 최소 이동으로 들여오는 TransformState 산출 (얇은 위임 —
     * 사각형을 page 원점 2D 로 content px 화해 TransformState.bringRectIntoViewOffset 에 넘겨
     * 축별 offset 을 얻고, 이탈한 축의 offset 만 바꾼 뒤 constrainTransform 으로 clamp, §20.3).
     * 두 페이지 배열 축 모두 가로 · 세로 양축으로 움직이며 scale 은 보존한다. no-op 은 3갈래다 —
     * viewportSize 퇴화 / pageId 미발견 / 두 축 모두 이미 여백 밴드 안 (§20.3). 정렬 산식은
     * scale 의존이며 주축 중앙 배치(§16.1)와 원리가 다르다.
     *
     * @param document 대상 Document.
     * @param pageId 사각형이 속한 PageId.
     * @param rectPageLocal 사각형 (owner page-local EMU — 네 변 모두 사용).
     * @param currentTransform 이동 전 TransformState (scale 보존 대상, 여백 밴드 안인 축의 offset 도 보존).
     * @param viewportSize viewport 의 pixel 크기 — 0 이면 currentTransform 그대로 반환.
     * @param dpi 매체 dpi (사각형 EMU → pixel 환산 + clamp boundary 정합 source).
     * @return 축별 최소 이동 배치 + clamp 통과한 TransformState.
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
     * 앵커 중앙 배치 — anchor 지점을 **이 산출점의 축** 배치에서 화면 중앙에 두고 배율은 scale
     * 그대로 쓴다. 호출자는 둘이다 — 방향 전환(§25 — 전환 전 축의 산출점으로 캡처한 앵커
     * InputCoordinateResolver.captureViewportAnchor 를 전환 뒤 축의 산출점에 넘긴다)과 페이지 명령 뒤
     * 화면 유지(§24.8 — 명령 직전 캡처한 앵커를 같은 축의 산출점에 명령 뒤 문서와 함께 넘긴다). 앵커
     * 해상과 목표점 산식은 computeInitialTransform 의 앵커 갈래와 같은
     * 함수다 (pageId → pageIndex 폴백 → page 사각형 clamp → 주축 끝 1 px 안쪽 → content px,
     * 목표점 = pivot) — 다른 점은 배율이 fit-whole 이 아니라 호출 직전 배율이라는 것뿐이다. 결과는
     * constrainTransform 을 지난다 — 앵커 지점이 문서 교차축 끝 가까이면 교차축 clamp 가 그 점을
     * 중앙에서 비켜 놓을 수 있다.
     *
     * @param document 대상 Document.
     * @param anchor 화면 중앙에 둘 ViewportAnchor.
     * @param scale 유지할 배율 ([MIN_SCALE, MAX_SCALE] 로 자른다).
     * @param viewportSize viewport pixel 크기 (유효 크기 — 소프트 키보드 반영). width 또는
     *   height <= 0 이면 TransformState.IDENTITY.
     * @param dpi 매체 dpi.
     * @return 앵커 지점 중앙 + 배율 유지 + clamp 통과한 TransformState. 빈 pages 이면 IDENTITY.
     */
    fun computeAnchorCenteredTransform(
        document: Document,
        anchor: ViewportAnchor,
        scale: Float,
        viewportSize: IntSize,
        dpi: Float
    ): TransformState

    /**
     * 문서 교차축 최대 길이가 바뀐 확대 상태에서 교차축 중심축을 고정한 채 clamp 를 재적용한다
     * (얇은 위임 — 상하 모드는 최대 폭 · 가로 중심축, 좌우 모드는 최대 높이 · 세로 중심축).
     * 교차축 offset 에 부호 있는 반-차 (새 교차축 최대 길이 − previousCrossExtentPx) / 2 — 원점
     * 교차축 성분과 같은 식 (§3.4) — 를 더한 뒤 constrainTransform 을 그대로 통과시킨다. 새
     * 교차축 최대 길이는 본 메서드가 스스로 산출한다 (길이의 권위는 누적 크기 산출 하나).
     * 호출 여부 (사용자 변형 래치 · 같은 문서 · 같은 dpi · 같은 축 · 길이 변화) 는 호출자
     * (뷰포트 중재기의 재-clamp writer, 위 1 항) 가 정하며 본 메서드 자신은 무조건 보정한다.
     *
     * @param document 렌더링 대상 Document (새 교차축 최대 길이 산출 source).
     * @param transformState 보정 + clamp 대상 TransformState.
     * @param previousCrossExtentPx 길이 변화 직전의 문서 교차축 최대 길이 (px).
     * @param viewportSize viewport 의 pixel 크기 — 0 이면 transformState 그대로 반환 (constrainTransform 과 동형).
     * @param dpi 매체 dpi.
     * @return 중심축 보정 + clamp 통과한 TransformState.
     */
    fun constrainTransformKeepingCenterAxis(
        document: Document,
        transformState: TransformState,
        previousCrossExtentPx: Px,
        viewportSize: IntSize,
        dpi: Float
    ): TransformState
}
```

`getPageViewports` 가 운반하는 원점과 `InputCoordinateResolver.pageOriginContentPx` (§11.9.2) 는 같은 인스턴스의 같은 원점 순회에서 같은 가산 순서로 나오므로 비트 단위로 같습니다 (구조 보장 — §20.5). 주축 누적 크기(상하 모드 `computeCumulativeContentHeightPx`, 좌우 모드 `computeCumulativeContentWidthPx`)는 원점이 아니라 총 길이이며, 같은 순차 가산이라 마지막 page 원점의 주축 성분에 그 page 주축 길이를 더한 값과 일치합니다 (DRY / SSoT).

코드 대응: `app/src/main/java/com/starpiece/typen/core/rendering/ViewportCalculator.kt:ViewportCalculator` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportCalculator.kt:computeFitBoxPx` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportCalculator.kt:computeInitialTransform` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportCalculator.kt:computeAnchorCenteredTransform` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportCalculator.kt:constrainTransformKeepingCenterAxis` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportManager.kt:constrainTransform` · `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:clampMainAxisOffset` · `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:clampCrossAxisOffset` · `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:CROSS_AXIS_EDGE_MARGIN_FACTOR` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorViewportArbiter.kt:ContentWidthReclampDecision` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorViewportArbiter.kt:CenterTrigger`

#### 11.9.2 InputCoordinateResolver (9 이름 · 10 선언) [목표 설계]

EditorInputLayer 가 의존하는 screen px -> page-local EMU 역변환 interface. 본 역변환은 §8.6 가역 변환의 역방향 (`TransformState.screenToContent`) + `Px.toEmu` 의 단일 함수 합성이다 (§8.5.1). 아래 "주축" · "교차축" 은 인스턴스의 `axis`(§25) 가 정하는 역할이다 — 상하 모드는 주축 = Y · 교차축 = X, 좌우 모드는 그 거울이다.

```kotlin
interface InputCoordinateResolver {

    /** 이 산출점이 묶인 페이지 배열 축 — "어느 page 인가" 는 주축 소속 띠로, "page 사각형 밖인가" 는
     *  주축이면 소속 판정이 함께 내는 간격 표지(PageLocalHit.inPageGap)로, 교차축이면 소비자가 교차축
     *  성분으로 판정한다. */
    val axis: PageFlowAxis

    /**
     * Compose Canvas screen-space pixel 좌표를 PageLocalHit (대상 PageId + page-local PointEMU) 로 변환한다.
     *
     * 변환 흐름 (§8.5.1 단일 함수 합성 — §8.6 가역 변환의 역방향):
     * 1. transformStateProvider invoke -> TransformState.screenToContent (center-pivot pivot
     *    (Px, Py) 공급, §8.6 INV-D) 로 screen px -> content px 환산.
     * 2. 페이지 원점 단일 순회로 hit page 검색 (content 공간 — 주축 소속 띠만 판정. 띠는 page 주축
     *    구간을 이웃 page 와의 간격 중간점까지 넓힌 반열린 구간이다 — 아래 "소속 띠". page 는 교차축으로
     *    자기 원점 교차축 성분부터 자기 교차축 길이만큼 놓이므로 교차축 좌표는 page 판정에 쓰지 않는다).
     * 3. Page-local 주축 좌표 산출 — 원점 주축 성분을 px 공간에서 감산 (subtract-then-convert). 간격 안
     *    포인터는 음수 또는 page 주축 길이 이상이 되고, 5 의 clamp 가 page 변으로 접는다.
     * 4. Px.toEmu 로 page-local pixel -> EMU 환산 (§8.4 역방향). 교차축은 EMU 화
     *    뒤 원점 교차축 성분의 EMU 값을 감산한다: (unzoomed 교차축).toEmu(dpi) − (origin 교차축).toEmu(dpi).
     * 5. Page width/height 안으로 clamp (교차축이 작은 page 옆 교차축 회색의 점은 그 page 의 교차축
     *    경계로, 페이지 사이 간격의 점은 그 page 의 주축 경계로 접힌다). 띠 안이지만 page 주축 구간
     *    밖이었으면 결과의 inPageGap 이 true 다.
     *
     * @param document 대상 Document.
     * @param screenX pointer event X 좌표 (px, screen space).
     * @param screenY pointer event Y 좌표 (px, screen space).
     * @param dpi 매체 dpi.
     * @param transformStateProvider TransformState 를 제공하는 lambda. 매 호출 fresh read 보장.
     * @param transformOriginScreenXProvider center-pivot screen point Px (= viewport.w/2) provider.
     *        screenToContent 의 pivot 으로 전달 (default ScreenPxProvider { Px(0f) } = origin=0 역변환과 동치 — 테스트/IDENTITY).
     * @param transformOriginScreenYProvider center-pivot screen point Py (= viewport.h/2) provider.
     * @return PageLocalHit or null (문서 주축 범위 [0, 주축 누적 길이) 밖 — 페이지 사이 간격은 범위 안).
     */
    fun screenPixelToPageLocalEMU(
        document: Document,
        screenX: Px,
        screenY: Px,
        dpi: Float,
        transformStateProvider: () -> TransformState = { TransformState.IDENTITY },
        transformOriginScreenXProvider: ScreenPxProvider = ScreenPxProvider { Px(0f) },
        transformOriginScreenYProvider: ScreenPxProvider = ScreenPxProvider { Px(0f) }
    ): PageLocalHit?
}
```

`screenToContent` 는 center-pivot pivot `(Px, Py)` 를 forward 와 공유하므로 (§8.6 INV-D), 정변환과 동일 `TransformState` 인스턴스의 정/역이며 round-trip 가역성 (INV-E) 이 성립합니다. 위 시그니처의 단일 함수 합성은 transformStateProvider 에서 읽은 `scale` / `offset` 과 center-pivot screen point `(Px, Py)` 를 정·역이 동일하게 소비합니다.

**소속 띠** — page 의 주축 구간 `[page 시작, page 끝)` 을 이웃 page 와의 **페이지 간격**(§3.4) 중간점까지 넓힌 반열린 구간입니다. 첫 page 띠는 `0` 에서, 그 밖 page 띠는 `PageGap.bandStartMainPx(원점 주축 성분, dpi)`(원점 − 간격 절반)에서 시작하고, 마지막 page 띠는 주축 누적 길이에서, 그 밖 page 띠는 다음 page 띠 시작에서 끝납니다 — 끝 경계를 다음 page 원점과 같은 float 연산(`page 끝 + 간격`)에 같은 경계 함수를 걸어 내므로 이웃 띠는 비트 단위로 맞닿아 틈 · 겹침이 없고, 중간점 자신은 뒤 page 소속입니다. 띠 안이지만 page 주축 구간 밖인 포인터(간격 안)는 그 page 변으로 접힌 점과 간격 표지 `PageLocalHit.inPageGap = true` 를 함께 받습니다. 띠 경계 함수는 현재 페이지 파생(§16.2)과 하나를 공유합니다.

선언 전량은 `axis` 속성과 아홉 이름 열 선언이다 — 역변환 `screenPixelToPageLocalEMU` / `screenPixelToNearestPageLocalEMU` / `screenPixelToContentGlobalEMU` / `screenPixelToOwnerPageLocalEMU`, 정변환 `pageLocalToContentGlobalEMU` / `pageLocalEmuToScreenPx`(`elementId` 키 · `pageId` 키 두 overload), 페이지 원점 `pageOriginContentPx` 와 원점 차 `pageOriginDeltaEmu`, 그리고 뷰포트 앵커 캡처 `captureViewportAnchor`. 위 코드 블록은 그중 대표 역변환 하나만 발췌한 것이다.

**최근접 page 해상** — `screenPixelToNearestPageLocalEMU(document, screenX, screenY, dpi, …): PageLocalHit?` 는 포인터를 **가장 가까운 page** 에 귀속합니다. 문서 주축 범위 안(페이지 사이 간격 포함)이면 `screenPixelToPageLocalEMU` 와 같은 결과(같은 산출 · 같은 clamp · 같은 간격 표지)이고, 문서 주축 범위 밖이면 content 좌표의 주축 성분 부호로 첫 page(주축 좌표 < 0) 또는 마지막 page(그 밖 — 문서 주축 끝값 자체 포함)를 고른 뒤, 그 page 기준 owner page-local 좌표(`screenPixelToOwnerPageLocalEMU`)를 그 page 사각형으로 clamp 한 점을 냅니다(문서 밖은 간격이 아니므로 `inPageGap` 은 false). null 은 빈 문서뿐입니다. "포인터가 문서 밖인가" 를 묻는 소비자는 `screenPixelToPageLocalEMU` 의 null 을 쓰고, 문서 밖이어도 어느 page 에 붙여야 하는 소비자 — 뷰포트 이탈 캡처(아래 · §24.2)와 조작 중 element 의 band 판정(입력 계층) — 는 이 해상을 씁니다. 끝 page 귀속 규칙이 산출점 한 곳에 있습니다([ADR-0201](../../Decisions/ADR-0201-pan경계의주축화면중앙과교차축여유중앙수렴.md) 4항).

**뷰포트 앵커 캡처** — `captureViewportAnchor(document, transformState, viewportSize, dpi): ViewportAnchor?` 는 viewport 중앙이 가리키는 문서 지점을 뷰포트 앵커(§24)로 캡처합니다. 새 역변환 산식이 아니라 최근접 해상 `screenPixelToNearestPageLocalEMU` 를 화면 중앙 pivot(`ViewportPivot.center(viewportSize)`)으로 호출하는 얇은 합성이며 — pivot 좌표를 pointer 좌표로도, 아래 center-pivot provider 로도 그대로 넘깁니다 — 그래서 캡처 점도 그 해상의 page 사각형 clamp 를 그대로 받습니다. 결과 계약(null 갈래 · 순번 산출)은 §24.2 가 규정합니다.

**페이지 원점 조회** — `pageOriginContentPx(document, pageId, dpi): PointPx?` 는 대상 page 의 원점(§3.4 — 주축 성분은 앞 page 주축 길이와 그 사이 페이지 간격의 누적, 교차축 성분은 문서 교차축 최대 길이 중심축 정렬)을 반환하며, page 미발견이면 `null` 입니다. 전체 `Document.pages` 순회 기반이라 **비가시 page 에도 유효**합니다 — 가시 page 한정인 `PageViewport` 와 다르며, 비가시 owner 를 해결해야 하는 소비자(진행 중 프리뷰 owner 원점 §18.1 · 커서 추종 목표 사각형 §20.5)는 이 조회를 씁니다. 페이지 점프(§16.1)와 커서 추종 트리거 키(§20.1)는 주축 성분만 취하고, 커서 추종 · 되돌림 노출의 목표 사각형(§20.3 · §23.3)은 2D 원점을 그대로 씁니다.

**원점 차** — `pageOriginDeltaEmu(document, fromPageId, toPageId, dpi): PointEMU?` 는 두 page 원점의 차 `origin(from) − origin(to)` 를 EMU 로 냅니다 — 조작 중 element 를 다른 page 소유로 옮길 때 절대 위치를 보존하는 변형 오프셋 보정량입니다. 환산 순서는 아래 가감 규약과 같은 역할 기준(교차축 = 각 원점을 EMU 화한 뒤 차, 주축 = px 차를 구한 뒤 EMU 화)이며, 입력 계층은 이 값을 받아 쓰기만 하고 환산 순서를 스스로 두지 않습니다. 어느 한쪽 page 미발견이면 null.

**원점 항의 가감 규약** — 각 축은 자기 절삭 순서를 유지하고 원점 항만 더하거나 뺍니다. 교차축 원점 항은 EMU 공간에서는 `(origin 교차축).toEmu(dpi)` 한 값, px 공간에서는 `origin 교차축` 입니다. 아래 표의 `a.toEmu` 는 `Px.toEmu(dpi)`(버림), `a.toPx` 는 `Emu.toPx(dpi)` 입니다. 상하 모드는 교차축 = X(`origin.x`) · 주축 = Y(`origin.y`)이고, 좌우 모드는 교차축 = Y · 주축 = X 의 거울입니다.

| 변환 | 교차축 | 주축 |
|---|---|---|
| `screenPixelToPageLocalEMU` (역) | `(unzoomed 교차축).toEmu − (origin 교차축).toEmu` 뒤 page 교차축 clamp | `(unzoomed 주축 − origin 주축).toEmu` 뒤 page 주축 clamp |
| `pageLocalEmuToScreenPx` (정) | `(교차축).toPx + origin 교차축` → `contentToScreen` | `(주축).toPx + origin 주축` → `contentToScreen` |
| `screenPixelToOwnerPageLocalEMU` (역, owner 기준 · clamp 없음) | `global 교차축 − (origin 교차축).toEmu` | `global 주축 − (origin 주축).toEmu` |
| `pageLocalToContentGlobalEMU` (정) | `교차축 + (origin 교차축).toEmu` | `((주축).toPx + origin 주축).toEmu` |
| `pageOriginDeltaEmu` (원점 차) | `(from 교차축).toEmu − (to 교차축).toEmu` | `(from 주축 − to 주축).toEmu` |

귀결: ① 교차축 길이가 모두 같은 문서는 원점 교차축 성분이 0, `Px(0f).toEmu(dpi) = Emu.ZERO` 라 다섯 변환의 교차축 원점 항이 정확히 소거되고, page-local 교차축 좌표와 content-global 교차축 좌표가 비트 단위로 같습니다. ② `screenPixelToPageLocalEMU` 와 `screenPixelToOwnerPageLocalEMU` 는 pointer 가 owner page 안일 때 **교차축 성분이 정확히 같습니다**(같은 convert-then-subtract 순서). 주축 성분은 두 변환의 절삭 순서가 달라(subtract-then-convert 대 convert-then-subtract) 정확 등호가 아니며, float32 정밀도상 page 주축 원점이 클수록 차가 커져 수 EMU 에 이릅니다 — hit 판정 반경에 비해 무시할 크기라 판정에는 무해하나, 같은 이유로 "page 사각형 밖인가" 의 판정은 주축 성분을 owner 역변환으로 다시 환산해 비교하지 않습니다 — 주축은 소속 판정이 함께 낸 간격 표지(`inPageGap`)로, 교차축은 교차축 성분 비교로 판정합니다(입력 계층의 페이지 사각형 밖 술어 · §25.6). ③ `pageLocalToContentGlobalEMU` 의 교차축은 `screenPixelToOwnerPageLocalEMU` 교차축의 정확한 역입니다 — 교차축을 주축과 같은 px 왕복 형태로 쓰면 `x.toPx(dpi).toEmu(dpi)` 절삭 왕복이 끼어 ① 이 깨지므로 EMU 가산 한 단계로 둡니다. ④ 상하 모드에서 다섯 산식은 X = 교차축 · Y = 주축으로 고정한 산식과 같은 연산 순서이므로, 축을 역할로 읽는 구조가 상하 모드의 좌표 결과를 바꾸지 않습니다.

코드 대응: `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:pageOriginContentPx` · `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:captureViewportAnchor` · `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:screenPixelToNearestPageLocalEMU` · `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:pageOriginDeltaEmu` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportManager.kt:screenPixelToPageLocalEMU` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportManager.kt:screenPixelToOwnerPageLocalEMU` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportManager.kt:pageLocalToContentGlobalEMU` · `app/src/main/java/com/starpiece/typen/core/rendering/PageGap.kt:bandStartMainPx`

**null 계약의 분리** — 역변환 네 개의 null 은 뜻이 다르다. `screenPixelToPageLocalEMU` 는 소속 띠 판정이라 문서 주축 범위 `[0, 주축 누적 길이)` 밖(상하 모드는 첫 page 위 · 마지막 page 아래, 좌우 모드는 첫 page 왼쪽 · 마지막 page 오른쪽)이면 null 이고 — 페이지 사이 간격은 범위 안이라 null 이 아니라 가까운 page 의 간격 표지 hit 이다 — 이 null 이 "포인터가 문서 밖인가" 의 판정원이다(hit 해상의 페이지 hit · 페이지 밖 tap · 첫 선택 · 그리기 시작 게이트 · 지우개). `screenPixelToNearestPageLocalEMU` 는 같은 band 판정 위에서 문서 밖을 가까운 끝 page 로 귀속해 빈 문서만 null 이다(뷰포트 이탈 캡처 · 이동 중 페이지 전환의 band). 연속 역변환 `screenPixelToContentGlobalEMU` · `screenPixelToOwnerPageLocalEMU` 는 문서 밖에서도 좌표(주축 음수 · 주축 누적 길이 이상)를 내며, null 은 빈 문서와(owner 기준 변환은) owner page 미발견뿐이다 — element 조작 · 그리기 · 선택 핸들 판정이 문서 밖에서도 이어지게 하는 계약이다([Editor Spec](../editor/editor-spec.md) §30 · [ADR-0172](../../Decisions/ADR-0172-문서위아래밖포인터의연속좌표와선택핸들도달성.md)).

page-local 사상 5단계의 사각형 clamp 산출점은 인터페이스 선언이 아닌 domain 점 타입의 멤버(`app/src/main/java/com/starpiece/typen/document/PointEMU.kt:clampTo` — `PointEMU.clampTo(RectEMU)`, 축별 닫힌 구간 clamp) 하나이며, 도형 그리기 끝점의 두 단계 clamp(배치 산식 `ElementPagePlacement.drawingEndpoint` — [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §19.9)가 같은 helper 를 소비한다 — 산식 복제 금지. 입력 어댑터는 그리기 끝점을 clamp 하지 않고 무clamp 점을 넘긴다([ADR-0309](../../Decisions/ADR-0309-도형그리기끝점clamp는배치산식한함수가하고사각형clamphelper는domain에둔다.md)).

**center-pivot screen point provider**: `transformOriginScreenXProvider` / `transformOriginScreenYProvider` 는 `ViewportPivot.center(viewportSize) = (w/2, h/2)` (presentation SSoT) 를 `screenToContent` 의 pivot `(Px, Py)` 로 전달합니다. default `ScreenPxProvider { Px(0f) }` 는 origin=0 (pivot-naive) 역변환과 동치입니다 (테스트 / IDENTITY 경로). center-pivot 모델 (INV-D) 에서 provider 는 forward graphicsLayer 가 인코딩하는 center-pivot `(Px, Py)` 와 동일 값을 공급하므로 **활성 유지가 필수**입니다 — 폐기하면 forward (center-pivot) 와 inverse (origin=0) 의 pivot 불일치로 round-trip 이 깨지고 collapse 회귀가 발생하므로, provider 시그니처는 동결합니다. provider 는 함수형 인터페이스 `ScreenPxProvider`(부를 때마다 화면 px 값 하나 `Px` 를 다시 읽는다)이며, 입력 이벤트마다 부르는 역변환에서 반환값을 객체로 감싸지 않습니다.

#### 11.9.3 PageLocalHit (data class) [목표 설계]

`InputCoordinateResolver.screenPixelToPageLocalEMU` 의 반환 타입. `InputCoordinateResolver` 와 동반 정의됩니다.

```kotlin
/**
 * screen px -> page-local EMU 변환 결과.
 *
 * @property pageId hit page 의 PageId.
 * @property point page-local PointEMU 좌표 (page 좌상단 = (0, 0) 기준, 성분은 0 이상의 Emu).
 * @property inPageGap 포인터가 이웃한 두 page 사이 간격 안이었는지. true 면 pageId 는 간격 중간점 기준
 *   가까운 page 이고 point 는 그 page 의 주축 변으로 clamp 한 점이다 — "페이지 사각형 밖(주축)" 판정을
 *   소속 판정과 같은 자리에서 낸 값이라, 소비자는 주축을 다시 환산해 비교하지 않는다.
 */
data class PageLocalHit(
    val pageId: PageId,
    val point: PointEMU,
    val inPageGap: Boolean = false
)
```

#### 11.9.4 ViewportManagerImpl (구현체) [목표 설계]

단일 구현체가 `ViewportCalculator` 와 `InputCoordinateResolver` 를 모두 구현합니다. 페이지 배열 축은 **생성 인자**이며 기본값이 없습니다 — 조립층이 축 인자를 빠뜨리면 컴파일이 잡습니다. 인스턴스는 축 값 외의 상태가 없는 불변 · 무상태 산출점이라 축마다 하나를 편집 스코프의 공유 의존 묶음이 그 스코프 동안 보유합니다(§25). 페이지 원점의 **유일한 누적 순회** 하나를 내부에 두어 가시 page 산출(`getPageViewports`)·입력 역변환의 page 판정(`screenPixelToPageLocalEMU`)·원점 조회(`pageOriginContentPx`)가 공유하고, 나머지 원점 소비 경로(정변환 두 종 · owner 기준 역변환 · 원점 차 · 페이지 점프 · 커서 추종 · 초기 배치 · 방향 전환 · 페이지 명령 뒤 화면 유지의 뷰포트 앵커 해상)는 원점 조회를 경유하고, 최근접 해상과 뷰포트 앵커 캡처는 입력 역변환을 경유합니다 — 원점을 누적하는 다른 루프는 없으며 캐시도 두지 않습니다 (DRY / SSoT). 앵커 해상과 정변환 `pageLocalEmuToScreenPx`(`pageId` 키)는 page-local EMU → content px 산출(스칼라 변환 뒤 원점 가산)을 구현체 안의 단일 private 산출점으로 공유해 같은 연산 순서를 냅니다. 문서 교차축 최대 길이는 순회 밖에서 호출당 1 회 산출하고, 원점 교차축 성분과 교차축 최대 길이 변화 시 중심축 이동량(§11.9.1 1 항)은 같은 부호 있는 반-차 식 하나를 공유합니다.

```kotlin
class ViewportManagerImpl(override val axis: PageFlowAxis) : ViewportCalculator, InputCoordinateResolver {
    // ViewportCalculator 12 메서드 + InputCoordinateResolver 10 선언(9 이름) 구현 — 축은 생성 인자 (기본값 없음)
}
```

코드 대응: `app/src/main/java/com/starpiece/typen/core/rendering/ViewportManager.kt:ViewportManagerImpl`

---

### 11.10 Inbound — 제공하는 API [계약]

§11.1~§11.3·§11.9 의 public API 를 계약 요약으로 정리합니다.

| API | 계약 요약 | 코드 대응 |
|---|---|---|
| `RenderingPipeline.renderPage(canvas, document, page, mediaContext)` | 매체 무관 단일 Page 렌더 진입점 (§3) | `app/src/main/java/com/starpiece/typen/core/rendering/RenderingPipeline.kt:renderPage` |
| `RenderingPipeline.renderViewport(canvas, document, viewportPages, mediaContext, skipElementIds)` | 가시 영역 페이지만 렌더 (Screen 매체 최적화, §3.4) | `app/src/main/java/com/starpiece/typen/core/rendering/RenderingPipeline.kt:renderViewport` |
| `PageRenderer.render(canvas, document, page, mediaContext, skipElementIds)` | 한 Page 의 합성 (Background → TextFlow → overlays, 내부 위임 인터페이스, §3.3) | `app/src/main/java/com/starpiece/typen/core/rendering/PageRenderer.kt:render` |
| `TextRenderer.renderParagraph(...)` | Paragraph 의 visibleLines 구간 렌더 (§5.1) | `app/src/main/java/com/starpiece/typen/core/rendering/TextRenderer.kt:renderParagraph` |
| `StrokeRenderer.render(canvas, element, mediaContext)` | StrokeElement 렌더 (§5.2) | `app/src/main/java/com/starpiece/typen/core/rendering/StrokeRenderer.kt:render` |
| `ShapeRenderer.render(canvas, element, mediaContext, strokeWidthMarginPt = Pt(0f))` | ShapeElement 렌더 (§5.3) — 선 폭 여유는 선 두께에만 더하고 경로 · 화살촉 길이 · dash 간격은 원본 선 폭으로 산출 (§5.3 · §23.4) | `app/src/main/java/com/starpiece/typen/core/rendering/ShapeRenderer.kt:render` |
| `ImageRenderer.render(canvas, element, mediaContext)` | ImageElement 렌더 (§5.4) | `app/src/main/java/com/starpiece/typen/core/rendering/ImageRenderer.kt:render` |
| `BackgroundRenderer.render(canvas, pageSettings, mediaContext)` | Page 배경 렌더 (§5.5) | `app/src/main/java/com/starpiece/typen/core/rendering/BackgroundRenderer.kt:render` |
| `FormulaRenderer.render(canvas, layout, originX, baselineY, runColor, mediaContext)` | 수식 조판 결과 렌더 (§5.7) — 원점 `originX` · `baselineY` 는 그 Canvas 의 `Px` — 소비자는 텍스트 renderer(§5.1) | `app/src/main/java/com/starpiece/typen/core/rendering/FormulaRenderer.kt:render` |
| `RenderStackAssembler.assemble(document, imageBitmapCache)` · `assembleIsolated(document)` → `RenderStack` | 렌더 스택 조립의 유일한 자리 — 생성자로 폰트 해석 · 로거 · 수식 폰트 정체 · 수식 렌더러를 받는다(DI). 측정 Paint 풀(정준 DPI) → 텍스트 측정(수식 폰트 정체 — 수식 결과의 유효 판정) → 줄바꿈 → LayoutEngine(DI 의 로거) → 입력 문서 재-layout → sub-renderer 5종(텍스트 renderer 에 수식 렌더러) → `DefaultPageRenderer` → `RenderingPipelineImpl` 을 호출마다 새로 엮는다. 재-layout 은 렌더러 생성보다 먼저이고 그 산출이 스택의 유일한 렌더 대상(`RenderStack.document`)이다. 편집 화면은 앱 수명 이미지 비트맵 캐시를 넘기고(`assemble` — 산출의 획 · 도형 · 이미지 렌더러를 파이프라인 밖에서도 쓴다 — 획 렌더러는 올가미 묶음 이동 미리보기), PDF · 썸네일은 호출마다 새 캐시로 조립한다(`assembleIsolated`). dpi 는 받지 않는다 — 렌더 시점 매체 문맥이 운반한다. 렌더 부품을 생성하는 생산 파일은 이 조립 함수 파일 하나다([ADR-0262](../../Decisions/ADR-0262-렌더스택조립은Rendering모듈의조립함수하나가맡고매체차이는이미지비트맵캐시인자로만표현한다.md)) | `app/src/main/java/com/starpiece/typen/core/rendering/assembly/RenderStackAssembler.kt:assemble` · `app/src/main/java/com/starpiece/typen/core/rendering/assembly/RenderStackAssembler.kt:assembleIsolated` · `app/src/main/java/com/starpiece/typen/core/rendering/assembly/RenderStackAssembler.kt:RenderStack` · `source-gate/src/test/kotlin/com/starpiece/typen/sourcegate/RenderStackAssemblySourceGateTest.kt:RenderStackAssemblySourceGateTest` |
| `ViewportCalculator.axis` + 12 메서드 (`getPageViewports` / `visibleMainRangeContentPx` / `getPageViewportsInMainRange` / `constrainTransform` / `computeCumulativeContentHeightPx` / `computeCumulativeContentWidthPx` / `computeFitBoxPx` / `computeInitialTransform` / `computePageJumpTransform` / `computeBringIntoViewTransform` / `computeAnchorCenteredTransform` / `constrainTransformKeepingCenterAxis`) | 페이지 배열 축(§25)에 묶인 viewport 산출(가시 page 와 그 페이지 원점) + transform clamp(pan 경계 — 주축 화면 중앙 · 교차축 여유 중앙 수렴, 교차축 최대 길이 변화 시 중심축 보존 보정 포함) + fit 상자 + 배치 transform 산출 (초기·점프·추종/되돌림·방향 전환·화면 유지, §11.9.1·§16.1·§20.3·§25·§24.8 — 초기 배치 · 방향 전환 · 화면 유지는 뷰포트 앵커를 목표점 입력으로 받는다, §24.4). px 길이는 `Px` — 누적 크기는 `Px`, fit 상자는 `SizePx`, 가시 주축 구간은 `RangePx` 다 | `app/src/main/java/com/starpiece/typen/core/rendering/ViewportCalculator.kt:ViewportCalculator` |
| `InputCoordinateResolver.screenPixelToPageLocalEMU(...)` | screen px(`Px`) → page-local EMU 입력 역변환 — 변환 원점은 `ScreenPxProvider` 로 부를 때마다 다시 읽는다. 주축 소속 띠로 page 를 정하고 페이지 사이 간격 안이면 가까운 page 변으로 접은 점과 간격 표지(`PageLocalHit.inPageGap`)를 낸다, 문서 주축 범위 밖만 `null` (§11.9.2) | `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:screenPixelToPageLocalEMU` |
| `InputCoordinateResolver.pageLocalEmuToScreenPx(document, pageId, anchor, dpi, …)` — `elementId` 키 overload 포함 2 선언 | page-local EMU anchor → viewport-local px 정변환 — element 핸들·컨텍스트 메뉴 anchor 배치의 유일 산출원 (§11.9.2) | `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:pageLocalEmuToScreenPx` |
| `InputCoordinateResolver.captureViewportAnchor(document, transformState, viewportSize, dpi)` | viewport 중앙이 가리키는 문서 지점을 `ViewportAnchor` 로 캡처(최근접 page 해상 — 화면 중앙이 문서 주축 범위 밖이면 가까운 끝 page. 측정 전 · 빈 문서만 `null`) — 재열기 뷰포트 복원의 저장 단위이자 방향 전환의 기준점 산출원 (§11.9.2·§24.2·§25) | `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:captureViewportAnchor` |
| `InputCoordinateResolver.captureViewportAnchorOn(document, pageId, transformState, viewportSize, dpi)` | viewport 중앙을 **지정 페이지**의 page-local 점으로 캡처한 `ViewportAnchor` — 점은 자르지 않는다(배치가 clamp). 측정 전 · 페이지 미존재면 `null`. 페이지 명령 뒤 화면 유지의 page 앵커 산출원(§24.8) | `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:captureViewportAnchorOn` |
| `captureTextViewportAnchor(document, layoutEngine, page)` / `resolveTextViewportAnchor(document, layoutEngine, text)` | 페이지 명령 뒤 화면 유지의 내용 기준 앵커 캡처 · 재해상 — 텍스트 hit 과 caret 질의만 쓰고 새 좌표 산식이 없다(§24.8) | `app/src/main/java/com/starpiece/typen/core/rendering/TextViewportAnchorResolution.kt:captureTextViewportAnchor` · `app/src/main/java/com/starpiece/typen/core/rendering/TextViewportAnchorResolution.kt:resolveTextViewportAnchor` |
| `InputCoordinateResolver.pageOriginContentPx(document, pageId, dpi)` | page 의 페이지 원점(content px `PointPx` — 주축은 page 주축 길이와 페이지 간격의 누적 · 교차축 문서 최대 길이 중심축 정렬, 비가시 page 포함, 미발견 `null`) 산출 — 진행 중 프리뷰 owner 원점의 유일 산출원이자 커서 추종 목표 사각형의 원점(2D) · 트리거 키의 주축 성분 산출원 (§11.9.2·§18.1·§20.5) | `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:pageOriginContentPx` |
| `InputCoordinateResolver.screenPixelToNearestPageLocalEMU(...)` | 포인터를 가장 가까운 page 에 귀속하는 해상 — 문서 주축 범위 밖이면 주축 부호로 첫/끝 page, 점은 그 page 사각형으로 clamp, 빈 문서만 `null` (§11.9.2) | `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:screenPixelToNearestPageLocalEMU` |
| `InputCoordinateResolver.pageOriginDeltaEmu(document, fromPageId, toPageId, dpi)` | 두 page 원점의 차(EMU, 역할 기준 환산 순서) — element 재귀속의 오프셋 보정량 (§11.9.2) | `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:pageOriginDeltaEmu` |
| `InputCoordinateResolver.axis` | 이 산출점의 페이지 배열 축 — 입력 계층의 페이지 사각형 밖 게이트(교차축 비교) · 입력 세션 재시작 키 (§25) | `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:InputCoordinateResolver` |
| `PageGap.EMU` · `PageGap.contentPx(dpi)` · `PageGap.bandStartMainPx(originMainPx, dpi)` | 편집 화면 페이지 간격(문서 길이 1.5 mm = 54,000 EMU, `Emu`)과 그 content px 환산(`Px` — page 치수와 같은 `Emu.toPx`), 첫 page 가 아닌 page 의 소속 띠 주축 시작(원점 − 간격 절반) — 원점 순회 · 주축 누적 길이 · 소속 판정이 쓰고, 현재 페이지 파생(§16.2)이 같은 띠 경계를 쓴다 (§3.4 · §11.9.2) | `app/src/main/java/com/starpiece/typen/core/rendering/PageGap.kt:PageGap` |
| `TransformState` 의 변환 · 환산 — `contentToScreen(contentX, contentY, transformOriginX, transformOriginY)` · `screenToContent(...)` → `PointPx`, `screenLengthToContentPx(screenLength, scale)` → `Px` · `screenLengthToPageLocalEmu(screenPx, scale, dpi)` → `Emu`, `visibleSize(...)` → `SizePx`, `bringRectIntoViewOffset(...)` → `BringIntoViewOffset`, `graphicsLayerSpec(...)` → `GraphicsLayerSpec` | 가역 뷰포트 변환의 유일 권위(§8.6) — offset · pivot · 입출력 좌표와 길이는 `Px`, 배율만 `Float` 다. 화면 길이 환산은 점의 역변환이 아니라 길이의 환산이라 offset · pivot 항이 들어가지 않는다([Overview](../../Overview.md) §5.2). 변환 layer 인자(`GraphicsLayerSpec`)는 배율과 `Px` 길이만 담는다(§8.6.2 INV-B) | `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:TransformState` · `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:screenLengthToContentPx` · `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:screenLengthToPageLocalEmu` · `app/src/main/java/com/starpiece/typen/viewport/GraphicsLayerSpec.kt:GraphicsLayerSpec` |
| `SizePx` · `RangePx` · `BringIntoViewOffset` · `ScreenPxProvider` · `ContainPlacement` | viewport 의 px 값 — 두 축 길이 쌍 · 한 축 닫힌 구간 · 축별 정렬 결과(§20.3) · 부를 때마다 다시 읽는 화면 px 공급자(입력 역변환의 변환 원점 — §11.9.2) · 표면 contain 배치(배율과 `Px` offset — §6.3). 성분 · 반환이 `Px` 라 제네릭 쌍 · 범위 · 함수 타입과 달리 값을 객체로 감싸지 않는다 | `app/src/main/java/com/starpiece/typen/viewport/SizePx.kt:SizePx` · `app/src/main/java/com/starpiece/typen/viewport/RangePx.kt:RangePx` · `app/src/main/java/com/starpiece/typen/viewport/BringIntoViewOffset.kt:BringIntoViewOffset` · `app/src/main/java/com/starpiece/typen/viewport/ScreenPxProvider.kt:ScreenPxProvider` · `app/src/main/java/com/starpiece/typen/viewport/ContainPlacement.kt:ContainPlacement` |
| `PageFlowAxis.main` · `cross` · `xOf` · `yOf` (`Px` 판 · `Emu` 판) | 페이지 배열 축이 2D 좌표를 역할(주축 · 교차축)로 읽고 조립하는 성분 선택 (§25) | `app/src/main/java/com/starpiece/typen/viewport/PageFlowAxis.kt:main` · `app/src/main/java/com/starpiece/typen/viewport/PageFlowAxis.kt:xOf` |

`InputCoordinateResolver` 의 나머지 메서드는 §11.9.2 를 참조합니다.

Renderer 가 의존하는 API (Outbound) 는 §2.4 입니다.

---

## 12. 외부 컴포넌트 협력 [목표 설계]

### 12.1 ViewModel / Compose [계약]

ViewModel 은 도메인 state (`StateFlow<Document>` 등) 를 보유합니다. `TransformState` (scroll / zoom / pan) 는 ViewModel 이 보유하지 않고 **EditorCanvas 가 캔버스 수명으로 쥔 뷰포트 중재기(`EditorViewportArbiter`)가 State 로 보유하는 UI-only state** 입니다 (State Hoisting — UI 모드 상태가 Domain 에 침투하지 않음). 변환을 쓰는 writer 의 실행 · 순서 · 래치도 중재기가 소유합니다([UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §15). EditorCanvas 는 ViewModel 의 도메인 state 를 collect 하고 중재기가 보유한 `TransformState` 를 결합하여 ViewportCalculator + RenderingPipeline 을 호출합니다. 코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvasBindings.kt:EditorCanvasSession` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorViewportArbiter.kt:EditorViewportArbiter`

**호출 패턴 (의사코드)**: §6.1 의 합성 모델 (outer Box → inner Box 변환 layer → page chrome layer + content Canvas + sub-Box) 참조.

```kotlin
@Composable
internal fun EditorCanvas(
    session: EditorCanvasSession,           // 편집 세션 협력자 — 편집 · 손글씨 · 도형 · 이미지 ViewModel, element 조작 묶음, 렌더 · 산출 협력자
                                            //   (renderingPipeline · layoutEngine · strokeRenderer · shapeRenderer · imageRenderer · screenOriginalBitmaps ·
                                            //    viewportCalculatorFor · inputCoordinateResolverFor — 축 → 산출점 접근자, §11.9 · §25)
    document: Document,                     // ViewModel 의 StateFlow<Document> 를 호출 측에서 collect 후 전달
    cursor: Cursor,
    selection: Selection,
    composingRange: Selection?,             // 하향 — 조합 중인 글자의 모델 범위 (null = 조합 없음 — 의미 값, [Editor Spec](../editor/editor-spec.md) §32)
    inputMode: InputMode,
    imeSessionActive: Boolean,              // 하향 — IME 세션 활성 축, caret 게이트 입력 ([Editor Spec](../editor/editor-spec.md) §18.8)
    pageFlowAxis: PageFlowAxis,             // 하향 — 호스트가 정한 유효 페이지 배열 축, 바뀌면 전환 프로토콜 (§25)
    rotationSnapEnabled: Boolean,           // 하향 — 회전 스냅 설정, 입력 어댑터로 그대로 중계 ([Editor Spec](../editor/editor-spec.md) §34)
    pen: CanvasPenState,                    // 손가락 펜 · 펜 설정 · 지우개 끝 설정
    elementMenu: ElementMenuBinding,        // element 메뉴 신호 · 항목 · 활성 판정 · 동작 콜백
    textMenu: TextMenuBinding,              // 텍스트 메뉴 신호 · 항목 · 활성 판정 · 동작 콜백
    input: CanvasInputCallbacks,            // 상향 — tap · 페이지 밖 tap · 텍스트 선택 dispatch 직전 · 직후 · 커서 · 선택이 바뀌기 직전
    viewportRequests: ViewportRequests,     // 하향 — pageJump (§16.3) · reveal (§23) · hold (§24.8) · restoreAnchor (§24)
    viewportCallbacks: ViewportCallbacks,   // 상향 — 요청 소진 3종 · 화면 유지 앵커 provider · 현재 페이지 · 이탈 캡처 · 스포이드 provider, 하향 IME 축소량
    modifier: Modifier = Modifier,
) {
    // TransformState 는 캔버스가 캔버스 수명으로 쥔 뷰포트 중재기가 보유하는 UI-only state (State Hoisting, §12.1).
    val arbiter = remember { EditorViewportArbiter(observer) }
    val dpi = ScreenDensity(LocalDensity.current.density).dpi  // §8.2
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    // 문서별 뷰포트 상태 — 적용 축(렌더 · 입력 · 파생이 모두 이 축의 인스턴스를 쓴다, 전환 writer 가 변환과 함께 갱신, §25) ·
    //   추종 arming · 초기 배치 commit 기록 · 재-clamp 기준
    val documentState = remember(document.id) { ViewportDocumentState(pageFlowAxis) }
    val viewportCalculator = session.collaborators.viewportCalculatorFor(documentState.appliedAxis)

    // 목록 정체성 유지(같은 page · 같은 원점 · 같은 순서면 직전 인스턴스)와 파생 상태 산출은 §6.1.1 의사코드 —
    //   composition 은 결과 목록만 읽는다
    val viewportPages: List<PageViewport> = viewportPagesState.value   // derivedStateOf { getPageViewports(document, arbiter.transformState, viewportSize, dpi) }

    // writer 효과 — 초기 배치 수집 + 처리 효과 하나가 중재기를 부른다 (§11.9.1, UI 조립 Spec §15.2)
    EditorViewportWriterEffects(arbiter, documentState, writerContext, writerInputs, callbacks, centerTrigger)
    // outer Box (viewport size 측정 + viewport clip) → 콘텐츠 레이어 EditorContentLayers (inner Box 명시 변환 layer →
    //   page chrome layer + content Canvas + sub-Box). 변환 layer 인자는 TransformState.graphicsLayerSpec 가 도출 (§8.6 INV-B),
    //   pivot = (originScreenX, originScreenY) layer-local px center-pivot (INV-D). 변환은 inner Box layout 블록의 배치 단계가 읽어
    //   명시 layer 에 쓴다 (composition 밖 — ADR-0246, ADR-0248). 합성 구조 상세는 §6.1.1.
}
```

**인자 묶음**: 인자는 16개이고 기본값은 `modifier` 하나입니다 — 협력자 · 요청 · 콜백 어느 것도 생략할 수 없으므로 협력자가 빠진 조립으로 레이어나 결선이 조용히 빠지는 경로가 없습니다. 묶음은 equals 를 정의하지 않는 클래스(참조 동일성)이고, 호출자(편집 화면)가 묶음마다 그것이 담는 composition 값 전부를 키로 기억해 만듭니다([UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §14.2). 아래는 묶음 필드 가운데 뷰포트 · IME 결선의 계약입니다.

**페이지 점프 · 현재 페이지** (`viewportRequests.pageJump` / `viewportCallbacks.onPageJumpHandled` / `viewportCallbacks.onCurrentPageChanged`): 사이드바 등 외부 컴포넌트가 페이지 전환을 요청하고 EditorCanvas 내부 파생값을 통지받는 계약입니다. `pageJump` 가 non-null 이면 대상 `PageId` 로의 단발 점프 요청이며, EditorCanvas 는 요청을 소비한 직후 `onPageJumpHandled` 로 통지합니다 — clear (요청 state 를 다시 null 로 되돌리는 일) 는 요청측의 책임입니다. `onCurrentPageChanged` 는 뷰포트 중앙점이 든 소속 띠의 page (§16.2 — 주축 판정) 가 바뀔 때만 발화합니다. 이 채널을 통해서도 transform 소유는 불변입니다 — 점프는 캔버스의 뷰포트 중재기가 보유한 `TransformState` 를 직접 갱신할 뿐, 외부가 transform 을 대신 보유하지 않습니다. 채널 프로토콜·JUMP-Y 산식·currentPage 파생 정의의 상세 계약은 §16 이 규정합니다.

**IME 세션** (`imeSessionActive` / `input.onTapOutsidePage`): IME 세션 활성 축의 결선입니다. `imeSessionActive` 는 caret 게이트의 입력입니다 — false 면 caret 을 그리는 Layer 가 미마운트되고, 선택 하이라이트는 이 축과 무관하게 그대로 렌더됩니다. `onTapOutsidePage` 는 페이지 사각형 밖(문서 주축 extent 밖, 또는 page 의 소속 띠 안이나 이웃 페이지 사이 간격 · 교차축 회색) tap 을 상향 통지하는 콜백으로, 커서를 옮기지 않으므로 §20 커서 추종 스크롤의 대상이 아닙니다. 소유·계약 상세는 [Editor Spec](../editor/editor-spec.md) §18.8 이 규정합니다.

**조합 구간** (`composingRange`): IME 조합 구간 표지의 결선입니다 — `null` 은 조합 없음(표지 없음)이라는 의미 값입니다. 값은 조합 중인 글자의 모델 범위이고, EditorCanvas 는 선택 하이라이트와 같은 화면 `LayoutEngine` 질의로 그 줄 사각형을 hoist 해 조합 구간 표지 Layer(§6.1.1 · §18.1)에 넘깁니다 — 렌더 파이프라인 진입점에는 전달하지 않습니다. 범위의 판정 · 도출 · 표지 모양의 상세 계약은 [Editor Spec](../editor/editor-spec.md) §32 가 규정합니다.

**재열기 뷰포트 복원** (`viewportRequests.restoreAnchor` / `viewportCallbacks.onViewportAnchorCaptured`): `restoreAnchor` 는 초기 배치의 목표점 입력입니다(`null` 은 앵커 없는 진입 — 첫 페이지 중앙 초기 배치) — 초기 center write 와 페이지 점프 · 커서 추종 · 되돌림 노출 세 기준값 분기의 재산출 갈래가 같은 값을 `computeInitialTransform` 에 넘기며(§11.9.1 · §16.3 3항), 앵커 유무를 호출부가 분기하지 않습니다. `onViewportAnchorCaptured` 는 뷰포트 이탈(`ON_PAUSE` · composition 이탈) 시점의 캡처 판정 결과를 상향 통지합니다 — non-null 은 기록, `null` 은 저장된 앵커의 지움이며, 유지 판정은 호출하지 않습니다. 이 결선으로도 transform 소유는 불변입니다 — 영속되는 것은 앵커 하나이고 `TransformState` 는 여전히 캔버스 뷰포트 중재기의 상태이며, 앵커는 초기 배치의 입력으로만 들어옵니다. 캡처 · 해상 · 적용의 상세 계약은 §24 가 규정합니다.

**스포이드 그림** (`viewportCallbacks.onDocumentColorSnapshotProviderChanged`): 색상 팔레트 스포이드의 결선입니다. EditorCanvas 는 합성 진입 시 provider 를, 이탈 시 `null` 을 한 번씩 통지합니다. provider 는 부를 때마다 그 순간의 문서 · 가시 페이지 · `TransformState` · viewport 크기 · viewport 화면 원점으로 효과 없는 문서 그림을 새로 만듭니다(§12.4). 이 결선으로도 transform 소유는 불변입니다 — provider 는 `TransformState` 를 읽기만 합니다.

**화면 유지** (`viewportRequests.hold` / `viewportCallbacks.onViewportHoldHandled` / `viewportCallbacks.onViewportAnchorProviderChanged`): 페이지 명령(삭제 · LAYOUT 적용) 뒤 화면 유지의 결선입니다. `hold` 는 ViewModel 이 명령 성공 직후 내린 단발 요청이고, EditorCanvas 는 그 프레임의 커서 추종을 건너뛰고(§20.4 8 항 ⑩) 앵커를 화면 중앙에 둔 뒤 `onViewportHoldHandled` 로 소진을 통지합니다. `onViewportAnchorProviderChanged` 는 합성 진입 시 provider 를, 이탈 시 `null` 을 한 번씩 통지합니다 — 호출자(편집 화면)가 페이지 명령 dispatch 직전에 provider 를 불러 그 순간의 화면 중앙 앵커를 명령에 싣습니다. 이 결선으로도 transform 소유는 불변입니다. 상세 계약은 §24.8 이 규정합니다([ADR-0234](../../Decisions/ADR-0234-페이지명령뒤커서보존과적용전화면중앙자리유지.md)).

**레이어 분리의 효과**:

| 레이어 | 책임 | 좌표계 |
|--------|------|--------|
| **outer Box (viewport)** | viewport size 측정 / viewport clip (`clipToBounds()`) | screen px (viewport 좌표) |
| **inner Box (변환 layer)** | content px → screen px zoom/pan 변환 GPU 합성 (TransformState 도출 인자, §8.6) | content px → screen px |
| **page chrome layer** | 페이지 테두리 — 화면 전용 표시(§27), 그림자 없음. 용지 바로 바깥 띠, 두께는 화면 1 px(배율 역보정 content px). content Canvas 아래에 합성. draw 무효화 격리 layer 보유 (§6.1.1) | content px (두께만 배율 역보정 — §8.5) |
| **content Canvas** | Document content 출력. RenderingPipeline 이 page 별 `canvas.translate(o.x, o.y)` (페이지 원점, §3.4) 로 좌표계 분리. draw 무효화 격리 layer 보유 (§6.1.1) | content px (zoom 무관 — §8.5) |

위 표는 §6.1.1 레이어 표의 축약 파생입니다 — 레이어 책임의 정본은 §6.1.1 이며, 레이어 구성이 바뀌면 두 표를 함께 갱신합니다.

`viewportCalculator.getPageViewports` 는 ViewportCalculator 영역 — Renderer 는 `List<PageViewport>` 를 입력으로 받기만 합니다. 각 PageViewport 의 `pageOriginContentPx` 산출 (content px 공간 안 page 좌상단 — 주축은 page 주축 길이와 페이지 간격의 누적 · 교차축 문서 최대 길이 중심축 정렬, §3.4) 은 외부 책임입니다.

**Compose recomposition 과 dirty rect**: `Document` 가 바뀌면 Compose recomposition 으로 content Canvas 가 다시 그려지고, 그때마다 `renderViewport` 가 가시 page 전체를 그립니다 (전체 재렌더). 화면 경로의 `RenderMediaContext` 는 `dirtyRect` 를 지정하지 않아 기본값 null 이고 PDF · 썸네일 진입점도 null 을 넘기므로, non-null `dirtyRect` 를 만드는 호출자가 없습니다. `DefaultPageRenderer` 의 dirtyRect culling (§4.2.1 · §4.3) 은 non-null 입력에서만 동작하므로 현행에는 발현하지 않으며, 변경 영역만 다시 그리는 부분 재렌더는 §6.1 · §10.2 의 목표 설계입니다. 코드 대응: `app/src/main/java/com/starpiece/typen/core/rendering/RenderMediaContext.kt:dirtyRect` · `app/src/main/java/com/starpiece/typen/core/rendering/DefaultPageRenderer.kt:renderTextFlow`

### 12.2 PDF Export (격리 렌더 스택) [계약]

Export 모듈의 PDF 출력 포트 `PdfExporter` (Presentation Layer 의 구현 `PdfExporterImpl`) 가 페이지 루프(`renderPagesScoped` — §26)를 돌며 페이지마다 `RenderingPipeline.renderPage` 를 호출합니다. Renderer 자체는 `android.graphics.pdf.PdfDocument` API 통합을 알지 못합니다 (SRP) — 페이지 경계의 준비와 마무리는 포트 구현이 맡고, Renderer 는 포트 구현이 연 페이지 Canvas 에 그 page 를 합성합니다. PDF 문서 생성 · 페이지 박스 산출 · 페이지 열고 닫기(`startPage` / `finishPage`) · 기록(`writeTo`) · 닫기(`close`) 의 시퀀스와 격리 스택 조립은 [Export Spec](../export/export-spec.md) §3 · §4 가 정합니다. 포트 구현이 넘기는 매체 파라미터는 target `Pdf` · dpi `PdfFormat.RASTER_DPI` (72f, §8.2 SSoT 표) · dirtyRect null 이며, 그 의미는 §3.2 · §6.2 입니다.

**렌더 대상은 호출 인자 `document` 가 아니라 `stack.document`**입니다 ([Export Spec](../export/export-spec.md) §3 INV-EX2) — 렌더 스택 조립 함수의 격리 조립(`assembleIsolated`, §11.10)이 이미 자기 엔진으로 `document` 를 재-layout 하고 그 laid-out 산출을 `stack.document` 에 실어 반환합니다([LayoutEngine Spec §13.5](../layout-engine/layout-engine-spec.md) 소비 전제 — ADR-0038). 페이지 루프는 그 laid-out 산출의 페이지만 돌므로, 표시 슬라이스가 소비하는 `flowRange` chain 은 언제나 이 PDF 엔진 자신이 만든 것입니다.

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/export/PdfExporterImpl.kt:export` · `app/src/main/java/com/starpiece/typen/core/rendering/BodyResolution.kt:renderPagesScoped` · `app/src/main/java/com/starpiece/typen/core/rendering/RenderingPipeline.kt:renderPage` · `app/src/main/java/com/starpiece/typen/core/rendering/assembly/RenderStackAssembler.kt:document`

페이지 박스(EMU → 정수 point 반올림)는 `PdfFormat.pageBoxPoint` (`app/src/main/java/com/starpiece/typen/presentation/export/PdfFormat.kt:pageBoxPoint` — [Export Spec](../export/export-spec.md) INV-EX7), DPI 는 `PdfFormat.RASTER_DPI` (§8.2) — 둘은 서로 다른 권위다. Renderer 는 `mediaContext.dpi` 만 읽습니다. PDF 매체는 zoom/pan 이 없으므로 `TransformState` 를 적용하지 않습니다 (§8.6 은 Screen 매체 한정).

**쪽수 귀결**: `stack.document` 는 PDF 엔진 자신이 재-layout 한 chain 이지만, 그 측정 격자는 화면 엔진과 같은 측정 정준 DPI 이므로 정준 앱이 산출한 문서에서는 **PDF 쪽수 = 편집기 쪽수**입니다([LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §3.4.2 규칙 5 — 본 명세는 그 규칙을 소비할 뿐 소유하지 않습니다). 구 앱이 저장한 chain 은 재-layout 이 대체하므로 파일의 저장값과는 다를 수 있습니다. 근거는 [ADR-0123](../../Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리.md).

### 12.3 Library Thumbnail (CanvasThumbnailGenerator) [계약]

Library 모듈의 `CanvasThumbnailGenerator` (`app/src/main/java/com/starpiece/typen/presentation/library/thumbnail/CanvasThumbnailGenerator.kt:CanvasThumbnailGenerator`) 가 첫 Page 를 Bitmap-backed Canvas 에 그립니다. 매체 정책과 호출 알고리즘(고정 `THUMBNAIL_DPI` 72f, 실효 치수 contain-fit(`ContainPlacement.of`), `renderViewport` 진입점)의 정의는 §6.3 이 소유합니다 — 본 절은 호출 층위의 책임 경계만 기술합니다.

Renderer 는 받은 Canvas 에 그리기만 합니다 — Bitmap 생성과 WEBP_LOSSY q=85 부호화는 생성기가 하고, 부호화된 파일의 디스크 캐시(cacheDir) · 메모리 LRU 캐시 · 생성 시점 · 무효화 같은 썸네일 수명은 [Library Spec](../library/library-spec.md) §6 이 정합니다. 표면-정합 fit 변환도 Renderer 밖(호출자 층위)이므로 `renderPage` / `renderViewport` 본문은 출력 표면 치수를 모릅니다. 호출자가 구성하는 `PageViewport` 의 원점은 `PointPx.ORIGIN` 이며, 첫 page 단독 표면이라 Screen 매체의 교차축 중심축 정렬(§3.4) · 페이지 배열 축(§25)과 무관합니다 (§6.3).

### 12.4 색상 팔레트 스포이드 스냅샷 (captureDocumentColorSnapshot) [계약]

색상 팔레트 스포이드([Editor Spec](../editor/editor-spec.md) §18.9 스포이드 카드)가 색을 고르는 원천은 **효과 없는 문서 그림**입니다 — 진입 순간의 편집 캔버스 viewport(배율 · 위치)로 렌더 파이프라인이 문서만 다시 그린 그림 한 장입니다. 페이지 테두리 · 선택 하이라이트 · 선택 핸들 · caret · 조합 구간 표지 · 되돌림 강조 · 배치 dim · 고스트 같은 화면 효과는 콘텐츠 캔버스의 형제 레이어라(§6.1.1) 이 그림에 들어가지 않습니다 — 렌더 파이프라인이 그리는 것이 곧 "문서" 입니다. 결정 근거는 [ADR-0173](../../Decisions/ADR-0173-색상팔레트스포이드의효과없는문서색과팔레트창안카드.md) 입니다.

- **호출** — 편집 캔버스가 등록한 provider(§12.1)가 `captureDocumentColorSnapshot` 을 부릅니다. viewport 크기의 ARGB_8888 Bitmap 에 content 원점의 화면 사상값(`transformState.contentToScreen(0, 0, pivot.x, pivot.y)`, pivot = `ViewportPivot.center(viewportSize)`)으로 `canvas.translate` · `canvas.scale(scale, scale)` 을 건 뒤 `renderViewport(canvas, document, viewportPages, mediaContext)` 를 한 번 부릅니다 — 콘텐츠 캔버스 graphicsLayer 와 같은 정변환입니다(§8.6). 배율은 캔버스 변환으로만 주고 `mediaContext.dpi` 는 화면 래스터 DPI(§8.2) 그대로 둡니다 — 가시 페이지의 content 원점(`viewportPages`)은 편집 캔버스 dpi 로 산출된 값이라, `mediaContext.dpi` 로 배율을 주면 페이지 안 그림은 배율을 따르고 페이지 원점은 따르지 않아 둘이 어긋납니다.
- **매체 문맥** — 편집 캔버스의 `RenderMediaContext` 를 그대로 씁니다(target `Screen` · `dirtyRect` null — culling 없음). `renderViewport` 의 `skipElementIds` 는 기본값(빈 집합)으로 두어 committed 문서를 그립니다. 화면 매체 문맥이지만 렌더 파이프라인은 매체에 따라 그리는 것을 가르지 않으므로(§27) 이 그림은 PDF · 썸네일과 같은 문서 그림입니다 — 페이지 테두리는 page chrome layer(§6.1.1)가 그리므로 들지 않고, 스포이드는 페이지 가장자리에서 테두리 색을 집지 않습니다([ADR-0238](../../Decisions/ADR-0238-렌더파이프라인은문서만그리고화면표시효과는형제레이어가그린다.md)).
- **고를 영역** — 가시 페이지마다 page-local `(0, 0)` · `(폭, 높이)` 를 `InputCoordinateResolver.pageLocalEmuToScreenPx` 로 viewport px 로 바꿔 안쪽으로 정수화(left · top 올림, right · bottom 내림)하고 viewport 와 교집합합니다. 배경 렌더러(§5.5)의 용지 채우기 Paint 는 안티에일리어싱을 쓰지 않아(`app/src/main/java/com/starpiece/typen/core/rendering/BackgroundRendererImpl.kt:BackgroundRendererImpl`) 화소 중심이 용지 안인 화소만 칠해지므로, 안쪽 정수화한 영역의 화소는 모두 불투명입니다.
- **그림을 만들지 않는 조건** — viewport 미측정 · 가시 페이지 없음 · 고를 영역 없음 · 렌더 예외면 null 을 돌려줍니다(디버그 빌드는 원인 1줄 — 태그 `Eyedropper`, 메시지 접두 `capture skipped:` · `capture failed:`. 성공하면 `capture ms=… size=…`).
- **스레드 · 수명** — main 스레드의 입력 처리에서 동기로 불립니다(Paint 풀 단일 스레드 가정 — 하위 렌더러의 재사용 Paint · Path 는 그리기 호출마다 값을 새로 써 draw 단계와 순차 호출이면 섞이지 않습니다). 매 호출 새 Bitmap 을 만들고, 해제(`recycle`)는 소비자(팔레트)가 합니다.

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/DocumentColorSnapshotCapture.kt:captureDocumentColorSnapshot` · `app/src/main/java/com/starpiece/typen/presentation/compose/toolbar/DocumentColorSnapshot.kt:DocumentColorSnapshot` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt:EditorCanvas`

---

## 13. 책임 분배 (모델 / LayoutEngine / Editor / Renderer) [위임]

모듈 사이의 책임 분배는 본 명세가 정의하지 않습니다. 정본은 [Overview](../../Overview.md) 의 모듈 지도입니다.

본 명세는 자기 모듈이 **의존하는** API 를 §2.4 Outbound 로, **제공하는** API 를 §11.10 Inbound 로만 표현합니다.

---

## 14. 본 명세의 범위 [위임]

본 문서는 **Renderer 의 시각화 동작, 좌표·변환 계약, 인터페이스 시그니처**를 명세합니다. 다음은 별도 명세 영역입니다.

- **Domain Model 정적 구조**: 클래스 / 식별자 / 좌표 타입 / invariant — [Domain Model Spec](../domain-model/domain-model-spec.md)
- **LayoutEngine 동적 알고리즘**: Layout / Reflow / Promotion atomicity / Hit Test / 캐싱 + page-local EMU 좌표 공간 정의 (좌표 변환은 본 명세 §8.4 / §8.6 에 위임) — [LayoutEngine Spec](../layout-engine/layout-engine-spec.md)
- **Editor 사용자 입력 처리**: 격상 트리거 detection / Backspace 영향 범위 / IME / Undo·Redo / ViewModel 통합 / element 좌표 산술 책임 경계 (§8.6.4 와 직교 분담) — [Editor Spec](../editor/editor-spec.md)
- **UI 조립 모듈**: EditorCanvas 가 ViewportCalculator · RenderingPipeline · graphicsLayer · EditorInputLayer 를 조립하는 노드 구조 · 레이어 마운트 조건 · 뷰포트 변환의 소비와 writer 중재 — [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §14 · §15. 레이어 합성 모델(§6.1.1)과 좌표·변환 계약 본문 (§8.5 / §8.6) 은 본 명세 소유다.
- **`.typen` schema 직렬화 형식 명세**: ZIP container / manifest.json / document.json / media/ — [.typen 형식 Spec](../file-format/file-format-spec.md)
- **Library 모듈**: 인덱스 / 썸네일의 생성 시점 · 캐시 · 무효화 / 문서 CRUD / 항목별 뷰포트 앵커의 영속 · 수명 — [Library Spec](../library/library-spec.md) (Renderer 와의 협력만 §12.3 · §24 에 명시)
- **PDF 출력**: PDF 문서 생성 · `PdfDocument.startPage` / `finishPage` 시퀀스 · 페이지 박스 · 스레드와 실패 처분 — [Export Spec](../export/export-spec.md) (Renderer 와의 협력만 §12.2 에 명시). 저장 위치 선택과 출력 스트림 개폐는 두 진입점의 몫이다 — [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §9.5 · [Library Spec](../library/library-spec.md) §11.4
- **테스트 전략**: 렌더 기준 비교의 범위 · 갱신 절차 ([테스트 전략](../../QA/테스트전략.md) §13 — 층 구분은 §7.2) + 가역성 property test 인프라 (§8.6 INV-E 의 계약은 본 명세, 인프라는 별개 트랙)
- **화면 매체 파라미터의 구성과 content Canvas 의 draw 무효화 격리**: [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §14.1 · §16.3 — 화면 경로는 `dirtyRect` 를 만들지 않는다 (§12.1). Renderer 는 `dirtyRect` 입력만 받는다

---

## 15. 참고 [위임]

### 15.1 관련 코드 위치 [계약]

| 모듈 | 절대 경로 |
|------|-----------|
| RenderingPipeline 인터페이스 / 구현 | `app/src/main/java/com/starpiece/typen/core/rendering/RenderingPipeline.kt` |
| 렌더 스택 조립 함수 · 조립 산출 (화면 · PDF · 썸네일 공통) | `app/src/main/java/com/starpiece/typen/core/rendering/assembly/RenderStackAssembler.kt` |
| PageViewport (data class — `page` / `pageOriginContentPx` 필드) | `app/src/main/java/com/starpiece/typen/core/rendering/PageViewport.kt` |
| ViewportCalculator 인터페이스 (`axis` + `getPageViewports` / `constrainTransform` / `computeCumulativeContentHeightPx` / `computeCumulativeContentWidthPx` / `computeFitBoxPx` / `computeInitialTransform` / `computePageJumpTransform` / `computeBringIntoViewTransform` / `computeAnchorCenteredTransform` / `constrainTransformKeepingCenterAxis`) | `app/src/main/java/com/starpiece/typen/core/rendering/ViewportCalculator.kt` |
| InputCoordinateResolver 인터페이스 (`axis` · `screenPixelToPageLocalEMU` · `screenPixelToNearestPageLocalEMU` · `pageOriginContentPx` · `pageOriginDeltaEmu` 외) + PageLocalHit | `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt` |
| ViewportManagerImpl (ViewportCalculator + InputCoordinateResolver 구현체 — 축 생성 인자 · 페이지 원점 단일 순회) | `app/src/main/java/com/starpiece/typen/core/rendering/ViewportManager.kt` |
| 페이지 간격 · 소속 띠 경계 (`PageGap`, §3.4 · §11.9.2) | `app/src/main/java/com/starpiece/typen/core/rendering/PageGap.kt` |
| TextRenderer | `app/src/main/java/com/starpiece/typen/core/rendering/TextRenderer.kt` |
| BackgroundRenderer | `app/src/main/java/com/starpiece/typen/core/rendering/BackgroundRenderer.kt` |
| Stroke path 산출 | `app/src/main/java/com/starpiece/typen/core/rendering/StrokePathGenerator.kt` |
| Canvas 변환 helper | `app/src/main/java/com/starpiece/typen/core/rendering/util/CanvasTransformHelper.kt` |
| LineStyle → Paint 변환 SSoT | `app/src/main/java/com/starpiece/typen/core/rendering/util/LinePaintConfigurator.kt` |
| 좌표 변환 SSoT — EMU ↔ 단위 (길이 값 타입 `Emu` · `Px` · `Pt`, `document` 루트) | `app/src/main/java/com/starpiece/typen/document/Length.kt` |
| 좌표 변환 SSoT — content ↔ screen 가역 변환 (Domain) | `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt` |
| 뷰포트 앵커 값 타입 — 재열기 뷰포트 복원 단위 (Domain, §24) | `app/src/main/java/com/starpiece/typen/viewport/ViewportAnchor.kt` |
| 화면 합성 (graphicsLayer / page chrome layer / content Canvas / sub-Box) | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt` |
| 페이지 chrome — 화면 전용 테두리 · 배율 파생 상태 (§27) | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/PageChromeLayer.kt` |
| 가시 페이지 사각형 산출 (page chrome · 배치 dim 공유) | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/VisiblePageRects.kt` |
| PDF 매체 상수 SSoT | `app/src/main/java/com/starpiece/typen/presentation/export/PdfFormat.kt` |

본 명세의 인터페이스 시그니처는 Page-First 도메인 모델 위 목표 설계입니다.

### 15.2 관련 명세 [위임]

- [Domain Model Spec](../domain-model/domain-model-spec.md) — Page / PermanentPage / EphemeralPage / TextFlow / FlowRange / Paragraph / Run / PageElement 정적 구조 및 invariant. 길이 값 타입 `Emu` · `Px` · `Pt` 의 계약(§3.13.6)
- [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) — Layout 계산 / EphemeralPage 자동 생성·소멸 / Reflow / 격상 atomicity / Hit Test / 캐싱 + page-local EMU 좌표 공간 정의
- [Editor Specification](../editor/editor-spec.md) — 사용자 입력 → 모델 변경 / 격상 트리거 / cursor·selection 보존 / IME / Undo·Redo / ViewModel 통합 / element 좌표 산술 책임 경계 (§5.5, 본 명세 §8.6.4 와 직교 분담)
- [.typen 형식 Spec](../file-format/file-format-spec.md) — ZIP container / manifest.json / document.json / media/

---

## 16. 사이드바 페이지 전환 계약 [계약]

본 절은 사이드바(페이지 썸네일 패널) 등 외부 컴포넌트가 §12.1 의 페이지 점프 · 현재 페이지 결선(`viewportRequests.pageJump` / `viewportCallbacks.onPageJumpHandled` / `viewportCallbacks.onCurrentPageChanged`)으로 EditorCanvas 에 페이지 전환을 요청·통지받는 계약을 규정합니다.

코드 대응: `app/src/main/java/com/starpiece/typen/core/rendering/ViewportCalculator.kt:computePageJumpTransform` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt:EditorCanvas`

### 16.1 페이지 점프 산식 (JUMP-MAIN) [계약]

대상 page 를 viewport **주축** 중앙에 배치하는 주축 offset 산식의 SSoT 는 domain 계층의 `TransformState.segmentCenterOffset` 입니다. 식은 축 중립이며 — 가로 축에 쓰면 offsetX, 세로 축에 쓰면 offsetY 다 — 점프는 페이지 배열 축(§25)의 주축에 씁니다.

```
mainOffset = segmentStartPx + (segmentLengthPx − viewportLengthPx) / 2      // JUMP-MAIN
  segmentStartPx   = 대상 page 원점(§3.4)의 주축 성분
  segmentLengthPx  = 대상 page 의 주축 길이
  viewportLengthPx = viewport 의 주축 길이
```

상하 모드에서 이 식은 `offsetY = pageTopPx + (pageHeightPx − viewportHeightPx) / 2` (**JUMP-Y** — JUMP-MAIN 의 상하 모드 사례)이고, 좌우 모드에서는 `offsetX = pageLeftPx + (pageWidthPx − viewportWidthPx) / 2` 입니다.

pivot 항은 forward/inverse 양변에서 약분되어 결과에 나타나지 않습니다 (center-pivot 모델의 귀결, §8.6) — 산식은 **scale 무관**이며, 확대 상태를 포함해 항상 순수 주축 중앙을 산출합니다 (분기 없음. 대상 page 가 viewport 보다 큰 확대 상태에서도 페이지 중앙부가 보이는 것이 "중앙 배치"의 자연 귀결입니다). 위임 소비자는 세 범주입니다 — ① 초기 배치 (§11.9.1 `computeInitialTransform`): `TransformState.centered` 양축 중앙 배치의 각 축 항 (`segmentStartPx = 0f` · fit 상자의 그 축 길이 — 첫 페이지 중앙) 과 뷰포트 앵커 · 방향 전환 목표점의 두 축 항 (`segmentStartPx` = 그 지점의 그 축 content 좌표 · `segmentLengthPx = 0f` — 지점 자체가 목표라 구간 길이가 없다, §24.4 · §25) ② `computePageJumpTransform` (대상 page) ③ pan 경계의 교차축 중앙 수렴 (`segmentStartPx = 0f` · 문서 교차축 최대 길이, §11.9.1). 세 범주 모두 목표점이 pivot 인 중앙 배치를 공유하므로 이 동일 함수에 위임하여 사본을 두지 않습니다 (DRY).

코드 대응: `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:segmentCenterOffset` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportCalculator.kt:computePageJumpTransform`

산출 지점은 `ViewportCalculator.computePageJumpTransform` (§11.9.1) 이며, 교차축 offset · `scale` 은 호출 시점 `currentTransform` 값을 보존합니다. 대상 page 원점의 **교차축 성분은 쓰지 않습니다** — 교차축 크기가 다른 page 로 점프해도 교차축 위치는 그대로이며, 확대 상태에서 교차축이 작은 page 가 교차축으로 화면 밖에 있으면 사용자가 교차축 pan 으로 찾습니다 ([ADR-0145](../../Decisions/ADR-0145-폭이다른페이지의가로중심축정렬과페이지원점2D단일권위.md) · [ADR-0200](../../Decisions/ADR-0200-페이지배열축의선택과영속과전환.md) 7항). 최종 결과는 항상 `constrainTransform` (§11.9.1) 을 경유합니다 — **clamp 경유는 불변식**입니다. 주축 pan 경계는 화면 중앙의 content 좌표가 문서 주축 범위 `[0, C]` 안이기만 하면 되므로, 대상 page 의 중앙(언제나 문서 안)은 주축 clamp 에 걸리지 않습니다 — **첫 · 마지막 page 를 포함해 모든 대상 page 가 정확히 주축 가운데에 놓이고**, 주축 도착 offset 은 clamp 뒤에도 배율과 무관합니다. 보존한 교차축 offset 은 같은 배율 · 같은 문서에서 이미 clamp 를 지난 값이라 통상 그대로 남습니다.

본 산식은 **목표점이 pivot 인 중앙 배치 전용**입니다 — 페이지 점프 · 초기 배치(첫 페이지 중앙 · 뷰포트 앵커 지점) · 방향 전환 목표점 · 교차축 중앙 수렴이 그 소비자입니다. 커서 추종(§20)과 되돌림 노출(§23)은 목표점이 여백 밴드(§20.6)의 가장자리라 pivot 항이 약분되지 않는 scale 의존 산식(`FOLLOW-2D`, §20.3)이며, 중앙이 아니라 이탈 방향의 가장자리로 축마다 최소 이동합니다 — 두 배치는 재사용 관계가 아니라 원리가 다른 별개 산식입니다 ([ADR-0072](../../Decisions/ADR-0072-커서추종의edge정렬채택과페이지점프세로중앙의원리분리.md) · [ADR-0075](../../Decisions/ADR-0075-커서추종의비율여백밴드채택과edge정렬여백항도입.md) · [ADR-0202](../../Decisions/ADR-0202-커서추종과되돌림노출의양축최소이동.md)).

### 16.2 currentPage 파생 [계약]

currentPage 는 **뷰포트 중앙점이 든 소속 띠(§11.9.2)의 page** 로 정의됩니다. 파생 위치는 EditorCanvas 내부 단일 지점이며(가시 `PageViewport` list 산출 직후), 다른 위치에서의 재유도는 금지됩니다 (SSoT 이중화 방지). 판정은 **주축 성분**으로, 입력 역변환과 같은 **소속 띠**(§11.9.2)로 합니다 — 가시 `PageViewport` 의 소속 띠 시작 `PageGap.bandStartMainPx(원점 주축 성분, dpi)` 가 화면 중앙점 content 좌표(`TransformState.screenToContent` 로 산출, §8.6 재사용 — 재유도 없음)의 주축 성분 **이하인 마지막 가시 page** 입니다(상하 모드 = Y, 좌우 모드 = X). 화면 중앙이 페이지 간격의 뒤쪽 절반이면 뒤 page 이고, 이것은 뷰포트 앵커 캡처(최근접 해상 — §24.2)가 같은 화면 중앙에 대해 고르는 page 와 같습니다. 문서 첫 page 의 띠 시작은 `0` 이지만 이 식은 원점 `0` 에서 간격 절반을 뺀 값을 쓰며, 문서 안 중앙점(≥ 0)에 대해 결과가 같습니다. 교차축 성분은 판정에 쓰지 않습니다 — 교차축이 작은 page 옆 교차축 회색에 놓인 중앙점도 그 page 소속입니다. 중앙점이 첫 가시 page 의 띠 시작보다 앞인 경우는 첫 가시 page 로 귀속하며, 이 갈래는 **방어 갈래**입니다 — 주축 pan 경계가 화면 중앙을 언제나 문서 주축 범위 `[0, C]` 안에 두므로(§11.9.1), 이 귀속이 필요한 것은 재-clamp 가 아직 적용되지 않은 stale transform 프레임뿐입니다. 여기서 viewport 는 캔버스 **측정 크기**이며, 소프트 키보드 표출로 축소된 높이를 그대로 포함합니다(§20.1). 가시 page 의 소속 띠는 주축으로 연속이고 중앙점은 viewport 안이므로, 이 판정에 page 주축 길이는 불필요합니다. 판정의 축은 적용 축(§25)이며, 파생은 적용 축이 바뀌면 다시 평가됩니다.

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `app/src/main/java/com/starpiece/typen/core/rendering/PageGap.kt:bandStartMainPx`

파생값 변화는 `onCurrentPageChanged` (§12.1) 로 page 경계 교차 시에만 상향 발화하며, pan 프레임마다 발화하지 않습니다 (§10.2 성능 목표 보존). §16.1 주축 중앙 배치와의 자기정합으로, 점프 직후 파생 currentPage 는 탭한 대상 page 와 일치합니다 — 주축 pan 경계가 대상 page 중앙을 옮기지 않으므로 첫 · 마지막 page 도 예외가 아니며, 이 일치가 키보드 페이지 이동의 연속 전진 · 후진이 같은 page 에서 멈추거나 page 를 건너뛰지 않는 전제입니다. 방향 전환(§25)도 currentPage 를 바꾸지 않습니다 — 전환은 화면 중앙이 가리키던 page 위 지점을 새 배치의 화면 중앙에 두고, 그 점이 문서 안이라 주축 clamp 가 옮기지 않으며(교차축 clamp 는 이 판정에 쓰이지 않는다), 주축 끝 변의 점은 1 px 안쪽 규칙(§24.4)이 같은 page 에 남기기 때문입니다.

### 16.3 채널 프로토콜 (요청-소비-clear) [계약]

§12.1 의 페이지 점프 결선은 **요청 State 하향 + 처리/해제 콜백 상향** 프로토콜을 따릅니다.

1. 요청측(사이드바 등)이 `pageJumpRequest` 를 대상 `PageId` 로 설정합니다.
2. EditorCanvas 는 `viewportSize` 측정 완료 (`width > 0 && height > 0`) 를 조건으로 요청을 소비합니다 — 미측정 프레임은 **보류이며 clear 하지 않습니다**. 측정이 완료되면 `viewportSize` State 변화가 재발화를 유발하므로 별도 폴링이 불필요합니다.
3. 소비 시점의 기준 transform 은 조건 분기로 결정됩니다 — 사용자 변형 래치가 섰거나, 초기 배치 writer 가 이 문서에서 마지막으로 commit 한 발화 입력(초기 배치 트리거 — 초기 배치 기준 폭 · 높이, 문서 교차축 최대 길이, 적용 축, 문서 id)이 지금의 입력과 같으면 현재 `TransformState` 를, 아니면 `computeInitialTransform` 결과(진입 뷰포트 앵커 포함, §24.4)를 먼저 산출해 기준으로 삼습니다. 판정 술어는 `InitialPlacementBaseDecision.usesCurrentTransform(래치, 마지막 commit 트리거, 지금 트리거)` 하나이며 페이지 점프 · 커서 추종(§20.4 1항) · 되돌림 노출(§23.3) 세 writer 가 공유합니다. commit 기록은 문서마다 새로 만드는 비-State 보관소이고 첫 commit 전에는 비어 있습니다 ([ADR-0156](../../Decisions/ADR-0156-래치거짓구간기준변환의초기배치반영판정.md)).
   - **현재 변환 갈래** — 초기 배치가 지금의 입력으로 이미 화면에 반영됐으면, 그 뒤 화면 변환을 바꾼 것은 재-clamp 뿐이므로(사용자 조작 · 점프 · 추종 · 되돌림 · 화면 유지는 래치를 세웁니다) 지금 화면에 보이는 변환이 곧 기준입니다 — "초기 배치 = 기준" 의 멱등이 재산출 값과 현재 값의 우연한 일치가 아니라 정의로 성립합니다. 발화 입력은 문서 구조(페이지 수 · 주축 길이)를 담지 않으므로, commit 뒤 앵커 페이지 앞의 페이지 구성이 바뀌어도(보이는 앞 페이지 입력의 넘침 · 새 페이지 삽입 · 앞 페이지 삭제 — 편집 명령 자체는 래치를 세우지 않습니다. 페이지 삭제 · LAYOUT 적용은 화면 유지 앵커가 있으면 그 배치 write(§24.8)가 래치를 세웁니다) 이 갈래에 남습니다. 그때 재산출하면 앵커가 새 문서 위의 다른 위치로 해상되어 화면에 보이지 않는 기준이 되기 때문입니다.
   - **재산출 갈래** — 초기 배치가 아직 commit 되지 않은 첫 프레임이거나, commit 뒤 초기 배치 기준 크기 · 문서 교차축 최대 길이 · 적용 축이 바뀌어 writer 가 곧 다시 commit 할 창입니다(문서가 바뀌면 기록도 새로 시작합니다). 재산출 값은 writer 가 곧 commit 할 값과 같으며, 초기 교차축 중앙 배치가 점프로 소실되지 않게 합니다. 적용 축이 트리거에 있으므로 방향을 바꾼 뒤 옛 축의 commit 이 "지금과 같은 트리거" 로 오판되지 않습니다(교차축 크기가 우연히 같은 경우 포함) — 다만 방향 전환 writer 가 래치를 세우므로 전환 뒤의 세 writer 는 통상 현재 변환 갈래로 갑니다. 이 갈래가 넘기는 `viewportSize` 는 초기 center write 와 같은 ime inset 이전 측정 높이(§11.9.1)이므로, 이 일치는 소프트 키보드가 표출된 상태에서도 그대로 성립합니다 — 두 지점의 기준 높이가 애초에 같기 때문입니다.
   - 앵커 없는 문서의 귀결: 래치가 거짓인 채 첫 page 의 **주축 길이만** 바뀐 뒤에도 기준은 현재 변환이라, 점프 · 추종 · 되돌림이 새 맞춤 배율로 튀지 않고 보이는 배율을 유지합니다 — 발화 입력에 첫 page 주축 길이(fit 상자의 주축 성분)가 없어 초기 배치 writer 도 다시 맞추지 않는 것과 일치합니다.
4. `computePageJumpTransform` (§16.1) 결과를 캔버스의 뷰포트 중재기가 보유한 `TransformState` 에 직접 반영합니다 — transform 소유는 계속 중재기이며(§12.1), 이 write 는 pan/pinch 제스처 경로(`onViewportTransform`)를 경유하지 않습니다.
5. 소비 시점에 EditorCanvas 는 초기 배치 재적용 가드를 사용자 변형과 동급으로 set 합니다 — 점프 이후의 pan/zoom 이 초기 배치로 되돌아가지 않습니다(이 set 이 빠지면 점프 직후 첫 pan 이 진입 배치로 되돌아가는 회귀가 됩니다).
6. EditorCanvas 는 `onPageJumpHandled` 로 소비를 통지하고, 요청측은 이 통지에서 `pageJumpRequest` 를 `null` 로 되돌립니다 (clear). 동일 대상으로의 재요청(같은 page 재탭 포함)은 `null → PageId` 전이로 재발화합니다.
7. 대상 `PageId` 가 문서에 없으면(page 삭제 등) `computePageJumpTransform` 은 no-op 으로 `currentTransform` 을 그대로 반환하고, 그래도 `onPageJumpHandled` 는 호출되어 요청은 정상 clear 됩니다 (고착 없음).

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorViewportArbiter.kt:InitialPlacementBaseDecision` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorViewportArbiter.kt:InitialPlacementCommitHolder`

### 16.4 모듈 용어 [위임]

→ §19.

### 16.5 텍스트 입력 중 계약 보충과 식별자 소실 표시 정책 [계약]

**입력 중에도 §16.2 정의를 그대로 따릅니다**: currentPage 는 텍스트 입력·서식 변경 등 편집 명령 진행 중에도 §16.2(뷰포트 중앙점이 든 소속 띠의 page — 주축 판정)의 정의를 그대로 따릅니다. 입력 위치나 커서 위치는 파생의 입력이 아닙니다 — 편집 명령이 reflow 를 유발해 가시 page 구성이 바뀔 때만 파생값이 재평가됩니다. 커서를 따라 뷰포트가 이동하는 동작은 §20 이 규정하며, 그 이동으로 파생값이 바뀌는 것은 §16.2 정의의 귀결입니다 (추종은 뷰포트를 옮길 뿐 파생 규칙을 바꾸지 않습니다).

**식별자 미해소 시 표시 정책**: `currentPageId` 가 문서 안 어느 page 도 가리키지 못하는 두 상황을 구분합니다.

- **미상향** (`currentPageId == null`, 최초 진입): 1페이지로 취급합니다 (정당 초기값).
- **미발견** (`currentPageId` 가 non-null 이나 문서 안에 없음 — 정당 소실. 페이지 삭제·병합 등): 직전에 유효했던 인덱스를 그대로 유지합니다 (`1..페이지 수` 로 clamp). 보유 값이 없는 상태(최초 진입·문서 전환 직후)나 페이지가 하나도 없는 퇴화 문서에서의 미발견은 미상향과 동일하게 1페이지로 떨어집니다. 이 보유 값은 **표시 캐시**일 뿐이며, currentPage 의 채널 권위는 여전히 `currentPageId` 단일 값입니다 — 다음 상향 통지가 도착하면 자연 정정됩니다.

**명령 대상은 표시값을 따른다**: 페이지 단위 명령(삭제 · LAYOUT · 새 페이지 삽입)의 대상은 사이드바가 **실제로 하이라이트하는** 인덱스의 `PageId` 입니다 — 채널 원값 `currentPageId` 가 아니라 위 표시 캐시를 포함한 1-based 사상의 결과이며, 편집 화면이 그 값을 ViewModel 에 통지합니다([ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) · [Editor Spec](../editor/editor-spec.md) §8.7.1). 그래서 소실 · 최초 진입 창에도 명령 대상이 하이라이트와 같고, ViewModel 은 하이라이트를 커서 등 다른 값으로 대신하는 폴백을 두지 않습니다 — 통지 전에는 문서 첫 페이지이고, 통지된 페이지가 문서에서 사라진 전이 창에는 대상 판정을 보류하며 다음 통지가 정정합니다([Editor Spec](../editor/editor-spec.md) §8.7.7 · §11.2). 표시 캐시가 채널 권위가 아니라는 위 서술은 뷰포트 채널(EditorCanvas ↔ 사이드바)에 대한 것이며, 명령 대상은 사용자에게 하이라이트된 것을 정의로 삼습니다.

문서를 전환하면 보유 값도 함께 리셋됩니다. 키보드 페이지 네비게이션의 기준 인덱스도 이 정책을 승계합니다 — 식별자 소실 직후의 전진/후진은 1페이지가 아니라 직전 위치 근방에서 재개됩니다.

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/CurrentPageIndexMapping.kt:CurrentPageIndexCache` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorScreen.kt:EditorScreen`

## 17. 관련 ADR [위임]

| ADR | 제목 | 본 문서와의 관계 |
|---|---|---|
| [ADR-0010](../../Decisions/ADR-0010-element좌표owner페이지로컬EMU.md) | element geometry = owner page-local 절대 EMU | §18 이 규정하는 진행 중 프리뷰 렌더의 owner 페이지 원점 별도 주입 계약의 규범 원천 — element geometry 를 owner page-local 절대 EMU 로 유지하는 이 결정의 Consequences 가 committed 렌더와 조작 중 ephemeral 렌더의 비대칭(committed 는 page 별 translate 로 owner 의 위치를 얻고, ephemeral 은 owner 의 위치를 별도로 주입받는다)을 명시했고, §18.1 은 그 비대칭의 렌더 측 계약을 규정한다. 주입되는 owner 의 위치가 가로·세로 2D 페이지 원점인 것은 [ADR-0145](../../Decisions/ADR-0145-폭이다른페이지의가로중심축정렬과페이지원점2D단일권위.md) 의 귀결이다 |
| [ADR-0024](../../Decisions/ADR-0024-gesture경로document신선도의provider승격.md) | gesture 경로 document 신선도의 provider 승격 | §11.9 소비자 매트릭스가 기술하는 EditorInputLayer → ViewportCalculator / InputCoordinateResolver 호출이 매 호출마다 최신 `Document` 인스턴스를 인자로 받는 신선도 규약의 근거 — 값 전달이 아닌 provider 역참조를 계층 전체에 강제한 결정이며, 렌더/입력 계층의 인터페이스 시그니처 자체(`document: Document` 값 파라미터)는 이 결정으로 변경되지 않는다. 예외로 끌기에 걸치지 않는 한 번의 텍스트 조작(tap · 해제 tap · long-press · 다중 tap)은 그 조작이 편집형 칸 확정 훅을 부르기 바로 앞에 잡은 화면 문서(다중 tap 은 tap 사슬 첫 tap 이 잡은 문서)를 그 조작의 호출에 넘긴다([ADR-0273](../../Decisions/ADR-0273-칸확정뒤텍스트좌표조작은화면에그려진확정전레이아웃으로위치를해석한다.md)) |
| [ADR-0025](../../Decisions/ADR-0025-오버플로자식EphemeralPage식별자의reflow간안정성.md) | 오버플로 자식 EphemeralPage 식별자의 reflow 간 안정성 (순번 재사용) | §16.2 "경계 교차 시에만 발화" 가 텍스트 입력 중에도 실보장되는 도메인 측 근거 — 오버플로 자식 `PageId` 가 reflow 를 가로질러 안정되어 있어야 §16.2 파생값(currentPage)이 편집 무관하게 불변을 유지하고, 그 위에서 §16.5 의 소실 표시 정책이 "정당 소실"만을 다루게 된다 |
| [ADR-0026](../../Decisions/ADR-0026-캔버스콘텐츠의viewport경계클리핑소유.md) | viewport 경계 clip 의 Editor 합성층 소유 | §3.4·§6.1 의 "renderViewport 는 viewport clip 을 분배하지 않는다" 계약이 왜 유지되는지의 근거 — viewport 경계 clip 의 소유자는 Editor 합성층(§6.1.1 의 outer Box)이고, Renderer 가 거는 clip 은 §3.3 의 page-local 순차 2블록에 한정된다. 두 clip 은 좌표 공간과 소유 계층이 달라 직교하며, §3.3 이 그 2블록 기준으로 기술하는 배경 렌더 순서는 합성층 clip 과 무관하게 그대로 유지된다 |
| [ADR-0027](../../Decisions/ADR-0027-caret점멸이산토글구동채택.md) | caret 점멸의 이산 토글 구동 채택 (연속 크로스페이드 폐기) | §6.1.1 의 content-anchored sub-Box 가 호스팅하는 Cursor Layer 의 점멸이 왜 프레임률 draw 무효화를 만들지 않는지의 근거 — caret 가시성은 연속 알파 보간이 아니라 반주기(500ms) 이산 토글로 구동되고 그 상태의 유일한 read 가 draw 람다 안이므로, 점멸이 만드는 무효화는 초당 2회로 한정되고 유휴 중 프레임 콜백을 소비하지 않는다. §10.2 의 graphicsLayer 합성 항이 노리는 "Canvas 본문 재그리기 회피" 가 유휴 상태에서도 성립하기 위한 원천 측 조건이며, §6.1.1 의 레이어 구조·좌표계 규정과 §8.6 의 변환 계약은 이 결정의 영향을 받지 않는다 (가시성 상태는 정변환 인자가 아니다) |
| [ADR-0028](../../Decisions/ADR-0028-caret무효화격리철회및소비측단독격리.md) | caret 무효화 격리 철회 — draw 무효화 격리는 소비측 단독 배치 | §6.1.1 의 content-anchored sub-Box 행·의사코드 주석과 §10.2 무효화 격리 layer 행이 왜 Cursor Layer 를 격리 소비처로 열거하지 않는지의 근거 — 무효화 격리는 소비측(content Canvas · page chrome layer)에만 배치하고, 저빈도 무효화 원인측(caret blink)에는 격리를 부여하지 않은 채 ADR-0027 의 이산 토글로만 빈도를 절감한다. Cursor Layer 의 draw 무효화는 inner Box 공유 layer 로 버블하되 초당 2회로 한정되며, 그 버블이 content Canvas 의 재기록으로 이어지지 않는 것은 격리 layer 가 여전히 content Canvas 에 있기 때문이다 — ADR-0027 의 이산 토글 결정 자체와 §8.6 의 변환 계약은 이 결정의 영향을 받지 않는다 |
| [ADR-0036](../../Decisions/ADR-0036-페이지표시슬라이스단일생산자계약.md) | 페이지 표시 슬라이스 단일 생산자 계약 | §2.2·§3.3·§4.2.1·§4.2.2·§5.1·§11.3 이 규정하는 `LayoutEngine.computePageTextSlice` 소비 계약의 근거 — 페이지가 어느 문단의 어느 line 을 어느 Y 에 표시하는지의 산출을 LayoutEngine 단일 생산자로 접고, Renderer 는 `PageTextSlice.entries` 를 그대로 그리는 소비자로 한정한다(Y 누적·line 산출 코드를 Renderer 가 보유하지 않는다). PermanentPage 는 fit 경계까지, EphemeralPage 는 자기 슬라이스 구간까지만 표시하는 §1.2-C·§4.2 의 분기 서술이 이 결정의 직접 귀결이다 |
| [ADR-0038](../../Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅.md) | 표시 경계의 자기정합 — 매체·로드 진입점의 재-layout 채택과 소비측 경계 스냅 | §4.2.1·§4.2.2 가 명시하는 "entries 는 자기정합 line 격자에서 산출됐다는 전제" 와 EMPTY entry 즉시 skip(§5.1), §12.2 의 `stack.document` 렌더 대상 결선의 결정 근거 — 매체 진입점이 재-layout 산출을 폐기하지 않고 그대로 렌더 대상으로 채택하는 ①(본 명세 밖, 스택 조립 소관)과, 저장된 `flowRange` 가 다른 격자에서 온 경우 소비측이 line 경계로 스냅하는 ②([LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §3.4.1 소관)가 함께 ADR-0036 이 요구하던 "같은 격자" 전제를 성립시킨다 |
| [ADR-0039](../../Decisions/ADR-0039-레이아웃측정정준DPI의별도이슈분리.md) | 레이아웃 측정 정준 DPI 의 별도 이슈 분리 (기기·매체 무관 줄바꿈 결정론의 이연) — Superseded by [ADR-0123](../../Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리.md) | §8.2 · §9.1 이 현행 형태로 채택한 방향("측정은 고정 기준 DPI 의 Paint 로, 매체 DPI 는 래스터화에만")을 확인하되 착수를 별도 이슈로 이연한 결정 — 이연의 종료는 [ADR-0123](../../Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리.md) 이며, §12.2 의 쪽수 귀결은 그 종료 결정을 근거로 한다. 이연 중 §8.1/§8.2 의 매체별 DPI 가 line 격자 발산을 만들었다는 사실은 0123 의 Context 가 보존한다 |
| [ADR-0059](../../Decisions/ADR-0059-좌표공간체인TextBlocklocal편입과가산규칙소유.md) | 좌표 공간 체인의 TextBlock-local 편입과 가산 규칙 소유 | §1.5·§8.5 의 6 공간 체인에 TextBlock-local EMU 행을 편입한 근거 — 가산 규칙의 정본을 [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §1.4 로 지정하고, 본 명세 §1.5·§8.5 는 그 권위를 인접 변환 표에서 지정만 한다 |
| [ADR-0070](../../Decisions/ADR-0070-선택하이라이트렌더의전용레이어귀속과화면엔진세대결속.md) | 선택 하이라이트 렌더의 전용 레이어 귀속과 화면 엔진 세대 결속 | §1.4 의 위임 문구·§6.1.1 content-anchored sub-Box 행의 Selection Layer 편입·§18.1 의 selection 비적용 문장이 왜 그 형태인지의 근거 — 선택 하이라이트를 렌더 파이프라인에 편입하지 않고 content-anchored sub-Box 의 전용 레이어로 귀속시킨 결정이다. 그 직접 귀결로 `renderViewport` / `renderPage` 진입점의 시그니처는 선택 상태를 받지 않으며(§3.1·§3.4·§11.1), 매체 공통 경로가 무접촉이므로 PDF·썸네일 출력에 선택이 나타나지 않는다(§12). 기하 공급원을 **화면 합성층이 조립한 `LayoutEngine` 인스턴스**로 고정한 항은 §18.1 이 caret 과 함께 규정하며, §8.5·§8.6 의 좌표 변환 계약은 이 결정의 영향을 받지 않는다 (선택은 정변환 인자가 아니다) |
| [ADR-0071](../../Decisions/ADR-0071-커서추종스크롤의트리거범위와포인터배치제외.md) | 커서 추종 스크롤의 트리거 범위와 포인터 배치 제외 | §20.1 트리거 정의의 근거 — 추종의 계기를 caret 의 content-space rect 변화 전체로 잡되 포인터 배치(탭·long-press)를 제외하고, 문서당 첫 관측을 초기 배치에 양보한 결정이다. §20.4 6항의 "사용자 변형 뒤에도 첫 입력이 즉시 추종하며 억제 창을 두지 않는다" 도 이 결정의 두 번째 축이며, §16.3 의 페이지 점프 채널 프로토콜과 §16.2 파생 규칙은 이 결정의 영향을 받지 않는다 (추종은 뷰포트만 옮긴다). 제외 신호의 정의역("포인터로 놓은 커서")은 [ADR-0100](../../Decisions/ADR-0100-미해상tap접기착지의추종마크제외와포인터배치정의역한정.md) 이 정밀화한다. 제외 신호에 "페이지 명령의 화면 유지 요청"(§20.4 8 항 ⑩ · §24.8)을 더한 부분은 [ADR-0234](../../Decisions/ADR-0234-페이지명령뒤커서보존과적용전화면중앙자리유지.md) 가 부분 대체한다 |
| [ADR-0072](../../Decisions/ADR-0072-커서추종의edge정렬채택과페이지점프세로중앙의원리분리.md) | 커서 추종의 edge 정렬 채택과 페이지 점프 세로 중앙의 원리 분리 | §20.3 `FOLLOW-2D` 정렬 산식(세로 성분 `FOLLOW-Y′`)의 edge 정렬 채택 근거 — 매 입력마다 판정되는 추종에 중앙 배치(§16.1)를 재사용하지 않고 이탈 방향 가장자리로 최소 이동하기로 한 결정이다. 그 직접 귀결로 추종 산식에는 pivot 항이 남아 **scale 의존**이 되며(§20.3), §16.1 의 scale 무관 성질은 목표점이 pivot 인 배치로 한정된다. §20.2 의 술어와 §20.3 정렬 목표점의 기준선은 [ADR-0075](../../Decisions/ADR-0075-커서추종의비율여백밴드채택과edge정렬여백항도입.md) 가 여백 밴드로 대체했고, edge 정렬 채택·두 배치의 원리 분리·세 배율 오라클 항은 그대로 유효하다. §8.6 의 가역 변환 계약 자체는 이 결정의 영향을 받지 않는다 (두 산식 모두 같은 변환 위에서 목표점만 다르다) |
| [ADR-0075](../../Decisions/ADR-0075-커서추종의비율여백밴드채택과edge정렬여백항도입.md) | 커서 추종의 비율 여백 밴드 채택과 edge 정렬 여백 항 도입 | §20.2 의 여백 밴드 술어·§20.3 `FOLLOW-Y′` 의 여백 항·§20.6 의 여백 비율 상수의 근거 — 추종의 "밖" 판정과 정렬 목표점을 모두 가시 영역이 아니라 viewport 길이의 비율만큼 안쪽으로 들여놓은 여백 밴드로 옮긴 결정이다. 그 직접 귀결로 소프트 키보드로 가려지는 영역은 여백이 아니라 viewport 축소로 다룬다(§20.1·§20.6 분모). 같은 여백 비율이 두 축에 적용되는 것은 [ADR-0202](../../Decisions/ADR-0202-커서추종과되돌림노출의양축최소이동.md) 의 귀결이다. §20.1 의 트리거 정의와 §20.4 의 write 프로토콜은 이 결정의 영향을 받지 않는다 (밴드의 경계만 바뀐다) |
| [ADR-0076](../../Decisions/ADR-0076-축소퇴화밴드의문서전체세로중앙수렴.md) | 축소 퇴화 구간의 문서 전체 세로 중앙 수렴 — [ADR-0201](../../Decisions/ADR-0201-pan경계의주축화면중앙과교차축여유중앙수렴.md) 로 대체됨 | 현행 계약의 근거가 아니다 — 주축 pan 경계(§11.9.1, 화면 중앙이 문서 주축 범위 안)는 배율과 무관하게 밴드가 비지 않아 이 결정이 다루던 퇴화 구간이 존재하지 않는다. 이 결정이 지킨 "갈래 경계에서의 연속" 성질은 교차축 중앙 수렴 갈래(§11.9.1)가 이어받는다 |
| [ADR-0079](../../Decisions/ADR-0079-초기배치기준높이의IME인셋이전측정높이채택.md) | 초기 배치 기준 높이의 IME 인셋 이전 측정 높이 채택 | §11.9.1 `computeInitialTransform` 의 "두 공간 규칙"·직접 호출 사이트 2 항, §20.1 비-키 표 `viewportSize` 행, §16.3 3항·§20.4 1항 base 분기의 멱등 근거 — 소프트 키보드 표출로 캔버스가 축소돼도 맞춤 배율·초기 중앙 배치를 재산출하지 않기로 하고, 그 기준 높이만 ime inset 이전 측정 높이로 분리한 결정이다. 그 직접 귀결로 화면 세로 치수가 **기준 높이(초기 배치 산식 전용)** 와 **유효 높이(그 밖의 모든 소비처 — 재-clamp·컬링·현재 page 파생·추종 여백 분모·pivot)** 로 갈리고, 초기 center write 가 산출 결과를 유효 높이로 한 번 더 `constrainTransform` 에 통과시키면서 §11.9.1 의 직접 호출 사이트가 둘에서 셋으로 늘었다. §20.1 의 트리거 정의(리사이즈는 계기가 아니다)와 §8.6 의 가역 변환 계약은 이 결정의 영향을 받지 않는다 |
| [ADR-0089](../../Decisions/ADR-0089-페이지방향의실효치수저장모델채택.md) | 페이지 방향의 실효 치수 저장 모델 채택 — 방향 필드 폐지와 파생 술어 강등 | §3.3 의 텍스트·element clip extent·§4.1 의 배경 extent·§6.2 의 PDF 페이지 박스·§6.3 의 표면-정합 fit 입력·§12.3 이 모두 하나의 실효 치수로 수렴하는 근거 — 페이지 방향을 별도 필드가 아니라 저장된 치수 자체로 표현하기로 한 결정이다. 그 직접 귀결로 배경만 방향을 반영하고 element clip 은 저장 원값을 쓰던 매체 간 extent 불일치가 소멸하고, 방향 반영 치수를 산출하던 파생 함수가 폐기돼 §6.3 의 fit 입력이 `PageSettings.pageSize` 원값이 된다. §3.3 의 순차 2블록 clip 구조와 §8.5·§8.6 의 좌표 변환 계약은 이 결정의 영향을 받지 않는다 (소비하는 extent 값만 바뀐다) |
| [ADR-0090](../../Decisions/ADR-0090-페이지별상이레이아웃공식화와좌측정렬X원점공유.md) | 페이지별 상이 레이아웃의 공식 승인과 좌측 정렬·X 원점 공유 규약 — 가로 배치 문장은 [ADR-0145](../../Decisions/ADR-0145-폭이다른페이지의가로중심축정렬과페이지원점2D단일권위.md) 로 부분 대체 | §21 ②·③·⑤·⑥ 과 §3.4 의 주축 누적 문단·§11.9.1 누적 크기 산출의 max 정책 서술의 근거 — 한 문서 안에서 page 마다 용지·여백이 다른 상태를 공식 기능으로 승인하고, page 를 세로로 누적 배치하는 결정이다(상하 모드 — 좌우 모드의 거울 배치는 [ADR-0200](../../Decisions/ADR-0200-페이지배열축의선택과영속과전환.md) 7항). 그 직접 귀결로 상하 모드의 content Canvas 폭이 전 page 의 max 폭이 되고 초기 fit 이 (max 폭, 첫 page 높이) 의 문서 전역 단일 배율을 유지하며, 실노드 측정 앵커의 폭이 max 폭이다. 폭이 다른 page 의 가로 배치(§3.4 가로 문단·§21 ④)의 근거는 ADR-0145 가 소유한다. 페이지 설정의 승계와 페이지 패널 표시 규약은 [Editor Spec](../editor/editor-spec.md) §26 이 소유하며, §3.3 의 합성 구조는 이 결정의 영향을 받지 않는다 |
| [ADR-0099](../../Decisions/ADR-0099-콘텐츠캔버스노드extent예산절사채택.md) | 콘텐츠 캔버스 노드 extent 의 플랫폼 예산 절사 채택 — 원값·노드 바인딩 파생값 분리 | §21 ⑧·§6.1.1.1·§8.6.2 INV-B 의 예산 절사 입력이 왜 그 형태인지의 근거 — 콘텐츠 캔버스 노드에 바인딩하는 px 치수만 플랫폼 예산으로 절사하고, 좌표 공간의 extent 원값은 그대로 두기로 한 결정이다. ADR-0090 이 소유하는 좌표 규약(§21 ③④ 의 주축 누적 원점·교차축 max — 상하 모드는 세로 누적 · max 폭)과 달리 이 결정은 **노드 치수**만 다루며 좌표 공간은 절사하지 않는다 — 두 행의 경계다. 페이지 수 상한을 두지 않는 [ADR-0096](../../Decisions/ADR-0096-퇴화구성의강제1줄진행채택.md) 의 계약은 유지된다 |
| [ADR-0100](../../Decisions/ADR-0100-미해상tap접기착지의추종마크제외와포인터배치정의역한정.md) | 미해상 tap 접기 착지의 추종 마크 제외 — 포인터 배치 정의역의 "찍은 지점에 놓은 커서" 한정 | §20.1 제외 경로 판별의 근거 — 포인터 배치를 "찍은 지점에 커서를 놓은 경로" 로 한정해, 텍스트 미해상 tap 이 활성 선택을 시작점으로 접는 부수 착지([Editor Spec](../editor/editor-spec.md) §24.5)를 추종 마크 대상에서 제외한다. 판별 신호원(미해상 `NoOp` 술어)은 Editor 모듈이 소유하며(§2.4 Outbound), 추종 분류 자체는 본 명세가 소유한다 |
| [ADR-0102](../../Decisions/ADR-0102-강제1줄1문자의페이지경계가시성과적중게이트확장.md) | 강제 1줄·1문자의 페이지 경계 가시성 — 텍스트 clip 의 page bounds 확장과 적중 게이트의 텍스트 extent 확장 | §3.3 의 텍스트 블록 clip 이 contentArea 가 아니라 page bounds 인 이유와 §4.3·§19 의 "두 블록 같은 extent" 문면의 근거 — 본문 영역이 한 줄·한 글자를 담지 못하는 퇴화 구성에서 강제 배치된 텍스트가 여백에서 잘리지 않고 페이지 경계까지 보이도록, 렌더러의 텍스트 블록 한 지점을 분기 없이 page bounds 로 넓히고 적중 게이트를 `contentArea ∪ (텍스트 extent ∩ page bounds)` 로 함께 넓힌 결정이다. 그 직접 귀결로 두 clip 블록이 같은 extent 를 공유해 순차 2블록 구조의 판별자가 개수·순서 단언으로만 남고(§3.3), 여백은 clip 경계가 아니라 배치 입력이 되며, 잔여 절단은 텍스트가 페이지 밖으로 나가는 구성뿐이다(§3.3 잔여 대역). 배치·슬라이스는 불변이라 §4.2 의 표시 슬라이스 소비와 §8.5·§8.6 의 좌표 변환 계약은 이 결정의 영향을 받지 않는다(잘라내는 범위만 넓어진다). 적중 게이트 축의 계약은 [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §3.4·§11.1 이 소유하며, 렌더 clip 과 게이트의 페이지 경계 항이 `PageSize.toRectEMU()` 하나를 공유한다는 점만 본 명세 §3.3 이 규정한다 |
| [ADR-0114](../../Decisions/ADR-0114-텍스트선택핸들드래그확장모델과드래그중메뉴프레임게이트.md) | 텍스트 선택 핸들 드래그 확장 모델과 드래그 중 컨텍스트 메뉴의 프레임 게이트 | §6.1.1 sub-Box 행의 Selection handle Layer 편입의 근거 — 핸들 표시·기하·명령 모델의 정본은 [Editor Spec](../editor/editor-spec.md) §24.9 이며, 본 명세는 그 레이어가 sub-Box 를 이루는 형제 Layer 집합의 한 자리를 차지한다는 합성 사실만 반영한다 |
| [ADR-0117](../../Decisions/ADR-0117-텍스트선택드래그의뷰포트가장자리자동스크롤과커서추종정의역분리.md) | 텍스트 선택 드래그의 뷰포트 가장자리 자동 스크롤 — 어댑터 tick 연속 write, 48 dp 밴드의 침투 비례 램프, armed-by-exit, 커서 추종과의 정의역 분리 | §22 전체(write 경로·밴드·속도·tick·armed-by-exit·무write 판정·양축·스코프·재dispatch)와 §20.4 8 항 ⑧(선택 드래그 진행 프레임의 추종 제외)의 근거 — 판정 엔진의 의도 산출 밖에서 어댑터가 직접 여는 유일한 뷰포트 write 경로를 커서 추종(§20)과 정의역 분리한 결정이다. §20.1~§20.3 의 트리거·술어·정렬 산식과 §8.6 의 가역 변환 계약은 이 결정의 영향을 받지 않는다(추종의 정의 자체는 무변경이며, 그 정의 밖에 새 write 경로가 하나 생긴다) |
| [ADR-0120](../../Decisions/ADR-0120-가장자리자동스크롤tick의시각을주입시계의실경과로.md) | 가장자리 자동 스크롤 tick 의 Δt 시각을 주입 시계의 실 경과로 — 웨이크업 상한과 적분 시각의 분리 | §22 "Δt 적분" 의 tick 프레임 시각(주입 시계의 실 시각 · 포인터 이벤트와 같은 시각축 · 기본값 없는 인자 주입)과 "tick 연속" 의 웨이크업 상한/Δt 분리 문면의 근거 — ADR-0117 의 적분 항 중 tick 시각 문장만 대체하며, §22 의 나머지(write 경로·밴드·속도·armed-by-exit·무write 판정·양축·스코프·재dispatch·정의역 분리)는 ADR-0117 소유 그대로다 |
| [ADR-0123](../../Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리.md) | 레이아웃 측정 정준 DPI 72f 채택과 측정·래스터 PaintPool 역할 분리 | §1.3 "매체별 차이는 래스터 DPI 만" · §3.2 `dpi` 의 래스터 한정 · §8.1/§8.2 의 래스터 DPI 표 · §9.1 의 측정 풀 / 래스터 풀 인스턴스 분리 · §12.2 쪽수 귀결의 근거 — 텍스트 측정 격자를 매체 무관 정준 DPI(72f)에 고정하고 Paint 풀을 역할별 두 인스턴스로 나눈 결정이다. 그 직접 귀결로 매체 차이는 래스터 DPI 스칼라 하나로만 남고 line 격자 · 쪽수는 매체 공통이 되며, §8.4 의 스칼라 변환 계약은 래스터 축으로 한정된다. 정준값의 SSoT 는 [Overview](../../Overview.md) §5.2, 격자 정준성 규칙은 [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §3.4.2 가 소유하며, 본 명세의 `renderPage` 진입점 · 합성 순서 · §8.5 · §8.6 의 좌표 변환 계약은 이 결정의 영향을 받지 않는다(래스터 DPI 의 소비 형태는 그대로다). [ADR-0039](../../Decisions/ADR-0039-레이아웃측정정준DPI의별도이슈분리.md) 를 대체한다 |
| [ADR-0124](../../Decisions/ADR-0124-텍스트측정래스터Paint의선형advance채택.md) | 텍스트 측정·래스터 Paint 의 선형 advance 채택 — 측정 풀 LINEAR · 래스터 풀 LINEAR+SUBPIXEL · getRunAdvance | §9.1 "역할별 텍스트 플래그" 문단의 근거 — 측정 풀과 래스터 풀 모두 선형 advance 를 쓰고 서브픽셀 위치는 래스터 풀에만 켜며 `hinting` 은 기본값을 유지하기로 한 결정이다. 그 직접 귀결로 §5.1 텍스트 sub-renderer 의 세그먼트 단위 `drawText` 가 측정 EMU 와 같은 산식의 advance 위에서 유지되고, 프레임 경로의 변경은 래스터 Paint 의 플래그뿐이다. 양쪽 정렬 줄의 단위 위치도 같은 근거로 정수 px 올림이 있는 `measureText` 대신 올림 없는 셰이핑 advance(`getTextRunAdvances`)를 쓴다(§5.1). 실기기 120Hz 회귀 시 첫 처분은 래스터 풀의 서브픽셀 위치 제거이며, 그래도 회귀면 본 결정과 [ADR-0125](../../Decisions/ADR-0125-측정래스터드리프트의세그먼트drawText유지와상한봉인.md) 만 대체된다(측정 정준 DPI 자체는 유지). §8.5 · §8.6 의 좌표 변환 계약은 이 결정의 영향을 받지 않는다 |
| [ADR-0125](../../Decisions/ADR-0125-측정래스터드리프트의세그먼트drawText유지와상한봉인.md) | 측정↔래스터 드리프트의 세그먼트 drawText 유지와 상한 봉인 | §5.1 · §4.2.3 의 세그먼트 단위 `drawText` 가 측정 정준화 뒤에도 유지되는 근거이자 §8.4 래스터 축 문단이 지목하는 잔차 상한의 소유자 — 화면 매체에서 측정 Paint(정준 DPI)와 래스터 Paint(매체 DPI)의 크기가 달라 생기는 세그먼트 끝 잔차를 글리프 단위 배치나 캔버스 `scale` 로 없애지 않고, 세그먼트 단위 `drawText` 를 유지한 채 잔차 상한(단독 글리프 문단 줄당 ≤ 0.5px@280dpi · 임의 글리프 ≈ 0.03px/글리프 · PDF 는 0)을 자동 가드로 봉인한 결정이다. §1.3 "매체별 캔버스 변환 트릭 사용 안 함" 과 [ADR-0099](../../Decisions/ADR-0099-콘텐츠캔버스노드extent예산절사채택.md) 옵션 C 기각 사유가 그대로 보존되며, 텍스트 sub-renderer 의 프레임 경로는 코드 무변경이다 |
| [ADR-0128](../../Decisions/ADR-0128-element선택chrome의화면dp고정과핸들겹침최근접판정.md) | element 선택 chrome 의 화면 dp 고정과 핸들 겹침 최근접 판정 | §5.3 · §5.4 의 chrome 인자 축, §6.1.1 sub-Box 행의 배율 역보정 문면, §8.4 화면 축 길이 환산 문단의 근거 — 선택 편집 chrome 의 크기 규격을 content px · EMU 상수에서 화면 dp 원천으로 옮기고, 그 환산을 §8.6 배율 나눗셈 + 스칼라 변환 합성으로 고정한 결정이다. 규격 정본은 [editor Spec](../editor/editor-spec.md) §27 이 소유한다. `renderPage` 진입점 · §3.3 합성 알고리즘 · §8.5 · §8.6 의 좌표 변환 계약 · 래스터 DPI 체계는 이 결정의 영향을 받지 않는다 — chrome 은 생성자가 아니라 메서드 인자로만 들어오므로 PDF · 썸네일 스택의 조립도 바뀌지 않는다 |
| [ADR-0129](../../Decisions/ADR-0129-되돌림지점의산출권위를복원전후문서identitydiff로.md) | 되돌림 지점의 산출 권위를 복원 전후 문서 identity diff 로 | §23.2 대상 산출 권위 전항(재계산 전 문서 대조 · owner PermanentPage 축 · 좁히기 우선순위 · 래퍼만 다른 재계산 세대의 흡수 · 영역 미정의 시 페이지 전체 · 다중 변경의 문서 순서 첫 대상 · 공집합 no-op)의 근거 — 되돌림 이력 entry 의 종류를 읽지 않고 복원 전후 문서 인스턴스의 대조로 대상을 정한 결정이다. 그 직접 귀결로 §23.3 이 소비하는 밴드의 page 식별자가 언제나 PermanentPage 축에 놓여, 대상 page 가 복원 후 문서에서 해상되지 않아 §20.3 no-op ②(대상 `PageId` 미발견)로 조용히 흡수되는 경로가 닫힌다. Decision Outcome 의 다중 변경 문장(문서 순서의 첫 대상 하나)은 PermanentPage 신설·삭제가 없는 항목에서 요소 변경과 텍스트 변경이 섞일 때에 한해 [ADR-0142](../../Decisions/ADR-0142-되돌림대상의문서전역식별과비구조항목의요소우선.md) 가 부분 대체한다(산출 권위 · 재계산 전 `after` 인자 · 소유 PermanentPage 축 · 영역 미정의 항목의 본문 전체 · 공집합 no-op 은 무역전). 조합 취소(IME composing cancel) 복원의 제외는 [Editor Spec](../editor/editor-spec.md) §10.4 가 소유하며, §20.1 의 트리거 정의와 §8.6 의 가역 변환 계약은 이 결정의 영향을 받지 않는다 |
| [ADR-0130](../../Decisions/ADR-0130-UndoRedo프레임의뷰포트배치소유를커서추종에서되돌림노출로이전.md) | Undo·Redo 프레임의 뷰포트 배치 소유를 커서 추종에서 되돌림 노출로 이전 — 가로 위치 보존 부분은 [ADR-0202](../../Decisions/ADR-0202-커서추종과되돌림노출의양축최소이동.md) 로 부분 대체 | §20.1 비발화 목록의 Undo·Redo 문면 · §20.4 8 항 ⑨ · §23.1 · §23.3 · §23.6 의 근거 — 되돌림 프레임의 배치 권위를 커서 추종에서 되돌림 노출로 옮기고, 그 배치를 §20.2 술어 · §20.3 정렬 산식의 **재사용**(배율 불변의 최소 이동)으로 채운 결정이다. 이 결정이 함께 정한 가로 offset 보존은 ADR-0202 가 양축 최소 이동으로 대체했다. 그 직접 귀결로 §20.4 8 항의 무동작 규칙이 여덟에서 아홉으로 늘고 ①~⑧ 의 선후는 재배열되지 않으며, 되돌림 프레임에서는 복원된 caret 의 좌표 변화가 추종의 계기가 되지 않는다. [ADR-0071](../../Decisions/ADR-0071-커서추종스크롤의트리거범위와포인터배치제외.md) 의 트리거 정의는 대체되지 않는다 — 추종의 정의 자체는 무변경이고 한 프레임 집합의 소유만 옮긴다. §20.3 의 정렬 산식과 §8.6 의 가역 변환 계약도 이 결정의 영향을 받지 않는다 |
| [ADR-0131](../../Decisions/ADR-0131-되돌림강조의채움페이드형상과시간축Layer소유.md) | 되돌림 강조의 채움·페이드 형상과 시간 축 Layer 소유 | §23.4 강조 렌더 전항(전용 Layer 귀속 · z 자리 · 채움 형상 · 색 역할 · hold 후 선형 페이드 · 시간 축의 Layer 소유 · 알파의 draw 람다 read · 격리 layer 미부여 · 매체 무오염 · 조정 규약)과 §23.5 「산출 결과가 base 와 동일해도 강조는 발화」의 근거 — 강조를 렌더 파이프라인이 아니라 편집 화면 합성층의 전용 Layer 에 귀속시키고, 그 Layer 가 시간 축을 소유하게 한 결정이다. 그 직접 귀결로 `renderPage` / `renderViewport` 진입점의 시그니처가 강조 상태를 받지 않아 PDF · 썸네일 출력에 강조가 나타나지 않는다(§12). 격리 layer 를 부여하지 않는 항은 [ADR-0028](../../Decisions/ADR-0028-caret무효화격리철회및소비측단독격리.md) 의 처분과 같은 방향이며, 구체 수치(지속 · 피크 알파)는 이 결정이 고정하지 않고 코드 상수가 소유한다. §8.5 · §8.6 의 좌표 변환 계약은 이 결정의 영향을 받지 않는다 |
| [ADR-0132](../../Decisions/ADR-0132-overlay겹침순서의겹침층모델과구문서reader관용정규화.md) | overlay 겹침 순서의 겹침 층 모델 — zOrder = 층 값(도형·이미지 0 · 손글씨 1) + 층 안 리스트 순서, 구 문서의 reader 관용 정규화 | §1.3 합성 순서 결정론 항목과 §4.3 합성 순서 정책(겹침 층 값의 의미 · 층 안 리스트 순서 · 합성 함수 단일 권위 · 조작 중과 그리기 미리보기가 합성 밖 레이어에서 손글씨 위로 보이는 귀결)의 근거이자, §23.2 좁히기 우선순위의 합성 순서 갈래(순서만 바뀐 되돌림을 이동 집합으로 좁힘)의 근거 — 후자는 ADR-0129 대조 항목의 확장이며 대체가 아니다. 렌더 정렬 식(`zOrder` 오름차순 stable)은 이 결정의 영향을 받지 않으므로 `renderPage` 진입점 · §3.3 순차 2블록 clip · 매체별 처리는 영향을 받지 않는다 |
| [ADR-0138](../../Decisions/ADR-0138-0자되돌림대상의측정폭caret줄밴드와미해상침묵.md) | 0 자 텍스트 되돌림 대상의 기하 해상 — 사라진 텍스트의 측정 폭 × 현재 caret 줄, 끝내 모르면 침묵과 채록 | §23.5 「문자 범위가 문자 0 개로 접힘」 행(caret 줄 × 사라진 텍스트의 측정 폭 밴드 · 사라진 텍스트가 없으면 본문 폭 · 퇴화 방지)과 「기하 미해상」 행(무이동 · 무강조 · 채록 · 소진), §23.2 의 flow 대상이 사라진 텍스트를 함께 운반한다는 항, §2.4 의 `measureRunsWidth` 의존의 근거 — 텍스트 되돌림 대상이 0 자일 때 밴드의 폭과 자리를 서로 다른 출처(운반된 텍스트를 현재 측정 엔진으로 잰 폭 · 현재 레이아웃의 caret 줄)에서 가져와 좌표 세대를 섞지 않고, 끝내 자리를 모르면 다른 자리를 가리키지 않기로 한 결정이다. 0 자 퇴화 갈래의 폭 값은 이 결정이 고정하지 않으며 §23.5 가 현행 값을 규정한다. [ADR-0129](../../Decisions/ADR-0129-되돌림지점의산출권위를복원전후문서identitydiff로.md) 의 산출 권위(복원 전후 문서 identity diff)는 그대로이며 이 결정은 그 운반값의 범위만 정한다. 이 폴백의 정의역(문자 0 개로 접히는 모든 문자 범위)과 운반값(그 범위에서 사라진 조각)은 [ADR-0140](../../Decisions/ADR-0140-텍스트되돌림대상의실제로바뀐문자범위하나와사라진조각.md) 이 정한다. §23.3 의 배치 산식과 §8.6 의 가역 변환 계약은 이 결정의 영향을 받지 않는다 |
| [ADR-0139](../../Decisions/ADR-0139-되돌림강조형상의element종류별정책과표시기하합성층소유.md) | 되돌림 강조 형상의 element 종류별 정책과 표시 기하의 합성층 소유 | §23.2 의 overlay 대상이 변경 요소 자체를 운반하고 좌표를 고르지 않는다는 항, §23.4 의 종류별 형상(획 글로우 · 도형 자기 윤곽 · 이미지 회전 사각형 · 텍스트 줄 사각형) · 표시 외접 사각형 폴백 · 기하 1회 산출과 프레임별 그리기 · 경로별 좌표 변환 권위 · 도형 renderer 재사용의 매체 격리 판정, §2.4 의 `displayBoundsEmu` · `transformedCorners` · `BrushPathBuilder.buildPath` 의존의 근거 — "무엇이 바뀌었는가" 는 도메인이, "어떻게 보이는가" 는 합성층이 소유하도록 층위를 가른 결정이다. Decision Outcome 3항 도형 항의 "renderer 인터페이스를 넓히지 않고" 부분은 [ADR-0141](../../Decisions/ADR-0141-도형renderer의선폭여유입력과강조의원본기하유지.md) 이 부분 대체한다(강조 스타일 사본 · 경로 산출 비복제 · 경로 캐시 공유는 무역전). [ADR-0131](../../Decisions/ADR-0131-되돌림강조의채움페이드형상과시간축Layer소유.md) 은 대체되지 않는다 — 글로우와 도형 윤곽도 경로를 채운 결과이며, 이 결정은 그 "되돌려진 면적" 근거를 이행한다. 글로우 여유의 구체 값은 이 결정이 고정하지 않고 코드 상수가 소유한다. §23.3 의 배치 산식은 사각형 하나를 받으며 이 결정의 영향을 받지 않는다 |
| [ADR-0140](../../Decisions/ADR-0140-텍스트되돌림대상의실제로바뀐문자범위하나와사라진조각.md) | 텍스트 되돌림 대상의 입도 — 실제로 바뀐 문자 범위 하나와 그 범위에서 사라진 조각 | §23.2 의 문자 범위 항 전항(같은 문단 정렬 · 구분자 포함 한 열의 (문자, 서식) 공통 앞·뒤 제거 · 단락 서식의 문단 단위 합집합 · 문단째 없애는 되돌림의 삭제 지점 · 떨어진 편집의 덮는 범위 · 내용 동치 무대상 · 사라진 조각의 run 경계 절단)과 좁히기 우선순위 항의 flow 산출, §23.5 「문자 범위가 문자 0 개로 접힘」 행의 정의역과 자리(범위 시작 — 삭제 지점)의 근거 — 텍스트 강조를 변경 문단 전체가 아니라 실제로 바뀐 문자 범위 하나로 좁힌 결정이다. 글자가 바뀌지 않는 문단 분할·병합의 범위 처리는 이 결정이 고정하지 않으며 §23.2 가 현행 규칙(분할·병합 지점 한 점)을 규정한다. [ADR-0138](../../Decisions/ADR-0138-0자되돌림대상의측정폭caret줄밴드와미해상침묵.md) 의 폭 · 자리 출처 분리와 미해상 침묵은 그대로이며 이 결정은 그 폴백의 정의역을 넓힌다. §23.3 의 배치 산식 · §23.4 의 형상 · §8.6 의 가역 변환 계약은 이 결정의 영향을 받지 않는다 |
| [ADR-0141](../../Decisions/ADR-0141-도형renderer의선폭여유입력과강조의원본기하유지.md) | 도형 renderer 의 선 폭 여유 입력 — 되돌림 강조는 원본 기하에 두께만 더한다 | §5.3 의 선 폭 여유 문단 · §11.3 `ShapeRenderer.render` 의 넷째 입력 · §11.10 해당 행 · §23.4 도형 행(스타일 사본의 선 폭 · 기하는 원본, 글로우 여유는 renderer 입력)의 근거 — 선 폭에 종속된 기하(화살촉 길이 · dash 간격)의 권위를 도형 renderer 에 둔 채, 두께만 넓히는 통로를 렌더 호출의 선택 입력으로 연 결정이다. [ADR-0139](../../Decisions/ADR-0139-되돌림강조형상의element종류별정책과표시기하합성층소유.md) 의 3항 도형 항 중 "renderer 인터페이스를 넓히지 않고" 부분을 부분 대체하며, 강조 스타일 사본 · 경로 산출 비복제 · 경로 캐시 공유는 그대로다. 기존 호출(페이지 합성 · 선택 도형 레이어)은 여유를 넘기지 않아 화면 · PDF · 썸네일의 도형 출력과 §3 의 합성 알고리즘은 이 결정의 영향을 받지 않는다 |
| [ADR-0142](../../Decisions/ADR-0142-되돌림대상의문서전역식별과비구조항목의요소우선.md) | 되돌림 대상 선택의 문서 전역 식별과 비구조 항목의 요소 우선 — 오버플로 자식 순번 운반 | §23.2 의 대상 축 항(오버플로 자식 순번) · 문서 전역 식별 항 · page 신설·삭제가 없는 항목의 요소 우선 항 · 대상은 하나 항, §23.4 좌표 변환 문단의 밴드 page, §23.5 기하 미해상 행의 순번 미해상 갈래의 근거 — 요소와 문단을 문서 전역 식별자로 대조하고, PermanentPage 신설·삭제가 없는 항목에서는 요소 변경을 텍스트 변경보다 먼저 대상으로 삼으며(페이지 설정이 값으로 바뀐 항목은 그보다 먼저 페이지 전체 — [ADR-0164](../../Decisions/ADR-0164-페이지설정변경항목의되돌림대상페이지전체우선.md) 가 이 항을 그 국면에 한해 부분 대체), 격상의 되돌림으로 사라진 요소의 표시 자리를 식별자가 아닌 소유 PermanentPage 안 순번으로 운반한 결정이다. [ADR-0129](../../Decisions/ADR-0129-되돌림지점의산출권위를복원전후문서identitydiff로.md) 의 다중 변경 문장을 그 국면에 한해 부분 대체하며, 산출 권위 · 재계산 전 `after` 인자 · 소유 PermanentPage 축은 그대로다. page 신설·삭제 되돌림의 본문 전체 강조 · §23.3 의 배치 산식 · §8.6 의 가역 변환 계약은 이 결정의 영향을 받지 않는다 |
| [ADR-0143](../../Decisions/ADR-0143-명령dispatch본문의동기완주계약과비동기전환여지폐기.md) | 명령 dispatch 본문의 동기 완주 계약 — 비동기 전환 여지 폐기와 조작 layer 게이트의 mode 단독 복귀 | §20.1 포인터 배치 마크가 기대는 dispatch 동기 완주 전제의 결정 근거 — 탭의 커서 이동 dispatch 가 콜백보다 먼저 끝나므로 콜백이 그 dispatch 의 미해상 결과 술어를 읽어 마크 여부를 판별한다. 규칙의 정본은 [editor Spec](../editor/editor-spec.md) §11.6(`I-EE9`)이며, [ADR-0100](../../Decisions/ADR-0100-미해상tap접기착지의추종마크제외와포인터배치정의역한정.md) 은 대체하지 않는다 |
| [ADR-0145](../../Decisions/ADR-0145-폭이다른페이지의가로중심축정렬과페이지원점2D단일권위.md) | 폭이 다른 페이지의 가로 중심축 정렬과 페이지 원점 2D 단일 권위 — 6항의 커서 추종 · 되돌림 노출 가로 위치 보존 부분은 [ADR-0202](../../Decisions/ADR-0202-커서추종과되돌림노출의양축최소이동.md) 로 부분 대체 | §3.4 의 페이지 원점 계약(상하 모드의 가로 문서 최대 폭 중심축 정렬 · 세로 누적 — 좌우 모드의 거울은 [ADR-0200](../../Decisions/ADR-0200-페이지배열축의선택과영속과전환.md) · 원점 산출의 단일 순회 · Renderer 는 전달받은 원점만 적용)·§21 ④ 교차축 배치·§1.3·§1.5·§8.5·§8.6.2 INV-A·INV-F 의 원점 병진 권위·§11.9.2 원점 항 가감 규약·§11.9.1 재-clamp 의 중심축 보존 보정·§16.1 · §20.1 의 주축 성분 전용 소비·§18.1 의 owner 원점 2D 주입·§6.3·§12.3 의 썸네일 원점 `(0, 0)` 의 근거 — 폭이 다른 page 를 문서 최대 폭 중심축에 가로 중앙 정렬하고(원점 X = (W − w) / 2), 페이지 원점을 content px 2D 값 하나로 두어 렌더·입력 정·역변환·프리뷰·재귀속이 같은 산출점을 소비하게 한 결정이다. 그 직접 귀결로 폭이 같은 문서는 원점 X 가 정확히 0 이고, 가시 page 의 원점과 원점 조회 API 의 등가가 구조로 보장된다. 사용자 확정 적용 형태 둘 — 확대 상태에서 최대 폭이 바뀌면 가로 중심축을 고정한다 · 페이지 점프는 가로 위치를 보존한다 — 이 §11.9.1 1 항과 §16.1 로 반영된다(같은 항의 커서 추종 · 되돌림 노출 가로 위치 보존은 ADR-0202 가 대체). [ADR-0090](../../Decisions/ADR-0090-페이지별상이레이아웃공식화와좌측정렬X원점공유.md) 의 가로 배치 문장을 부분 대체하며, §8.6 의 가역 변환 계약·center-pivot·§21 ⑧ 노드 extent 예산·PDF 합성은 이 결정의 영향을 받지 않는다 |
| [ADR-0154](../../Decisions/ADR-0154-마지막뷰포트위치의앱로컬항목별사이드카영속과위치전용복원.md) | 마지막 뷰포트 위치의 앱 로컬 항목별 사이드카 영속과 위치 전용 복원 | §24 전체(뷰포트 앵커 단위 · 캡처 · 캡처 판정 3갈래 · 해상 순서 · 목표점)와 §2.4 · §11.9.1 · §11.9.2 · §11.10 · §12.1 의 앵커 입출력 · §16.1 ① 의 앵커 목표점 소비 · §19 뷰포트 앵커 용어의 근거 — 화면 중앙이 가리키던 페이지 지점을 (페이지 id, 평탄 순번, page-local EMU 점) 으로 기록하고 배율은 기록하지 않으며, 복원을 초기 배치의 목표점 입력으로 넣어 진입 맞춤 배율은 그대로 두는 결정이다. 그 직접 귀결로 복원 배치는 초기 배치가 적용되는 바로 그 프레임에 적용되고, 화면 밀도 · 화면 크기 · 크기가 다른 페이지의 원점 교차축 성분이 달라도 같은 지점이 중앙에 온다. 앵커의 영속 · 수명(항목별 사이드카 · 앱 수명 보유자)은 [Library Spec](../library/library-spec.md) 이 소유하며, §8.6 의 가역 변환 계약 · center-pivot · `constrainTransform` clamp 는 이 결정의 영향을 받지 않는다(목표점만 바뀐다) |
| [ADR-0155](../../Decisions/ADR-0155-잔여재생성경로뷰포트위치의재열기영속경로복원.md) | 잔여 재생성 경로에서 뷰포트 위치를 재열기와 같은 영속 경로로 복원 | §24 도입부 · §24.3 의 캡처 시점(`ON_PAUSE` · composition 이탈)과 §12.1 의 "transform 소유 불변 — 영속되는 것은 앵커 하나" 문장의 근거 — 구성 변경 재생성 · 프로세스 사망에서도 뷰포트 위치를 재열기와 같은 앵커 경로로 초기 배치에서 되살리고, 뷰포트 변환 상태 자체에는 저장 · 복원 경로를 두지 않는 결정이다. [ADR-0055](../../Decisions/ADR-0055-Activity구성변경처리정책과잔여재생성경로보장범위.md) 가 잔여 재생성 경로의 수용된 성질로 열거한 뷰포트 상태 중 위치 항만 부분 대체하며, 배율은 여전히 진입 맞춤으로 리셋된다 |
| [ADR-0156](../../Decisions/ADR-0156-래치거짓구간기준변환의초기배치반영판정.md) | 사용자 변형 래치가 거짓인 구간의 기준 변환은 초기 배치 반영 여부로 가른다 | §16.3 3항 · §20.4 1항 · §23.3 base 분기의 근거 — 초기 배치 writer 가 commit 마다 그 발화 입력을 기록하고, 세 writer 의 기준 변환을 `래치 ∨ (기록된 입력 = 지금의 입력)` 이면 현재 변환, 아니면 초기 배치 재산출로 가른 결정이다. 그 직접 귀결로 "초기 배치 = 기준" 의 멱등이 정의로 성립해, 복원 직후 앵커 앞 페이지 구성이 바뀌어도 추종 · 되돌림이 화면에 보이는 변환에서 최소 이동한다. 첫 commit 전 요청의 초기 가로 중앙 보존과 초기 배치 writer 의 발화 조건은 이 결정의 영향을 받지 않으며, §20.2 · §20.3 의 술어 · 정렬 산식과 §8.6 의 가역 변환 계약도 그대로다 |
| [ADR-0157](../../Decisions/ADR-0157-PageElement종류분기의포괄갈래금지와종류집합트립와이어.md) | PageElement 종류 분기의 포괄 갈래 금지와 종류 집합 트립와이어 | §1.3 · §11.3 의 새 element 종류 서술 — 분배는 포괄 갈래 없는 분기로 누락을 컴파일 오류로 드러내며, sub-renderer 를 더하는 것만으로 새 종류가 지원되는 확장 구조를 택하지 않은 근거 |
| [ADR-0164](../../Decisions/ADR-0164-페이지설정변경항목의되돌림대상페이지전체우선.md) | 페이지 설정 변경 항목의 되돌림 대상 — 페이지 전체 우선 | §23.2 의 "페이지 설정 변경 → 요소 변경" 순서 항과 "대상은 하나" 항의 순서의 근거 — 용지·방향·여백 변경이 도형·이미지를 페이지 안으로 옮긴 항목을 되돌려도 옮겨진 요소가 아니라 페이지 전체를 강조한다. [ADR-0142](../../Decisions/ADR-0142-되돌림대상의문서전역식별과비구조항목의요소우선.md) 결정 3항을 그 국면에 한해 부분 대체한다 |
| [ADR-0168](../../Decisions/ADR-0168-배치판정입력의잉크경계와선폭반영.md) | 배치 판정 입력의 잉크 경계와 선 폭 반영 | §5.6 `LinePaintConfigurator` 가 `strokeMiter` 를 도메인 상수(`LineStyle.MITER_LIMIT`)로 명시 설정하는 근거 — miter 한도를 배치 판정의 잉크 돌출 산식과 한 곳에서 정한다(값은 기본과 같아 렌더 결과 불변) |
| [ADR-0172](../../Decisions/ADR-0172-문서위아래밖포인터의연속좌표와선택핸들도달성.md) | 문서 위·아래 밖 포인터의 연속 좌표와 선택 핸들 도달성 | §11.9.2 "null 계약의 분리" 의 근거 — 연속 역변환 두 개는 문서 밖(상하 모드는 위·아래, 좌우 모드는 왼쪽·오른쪽)에서도 좌표를 내고, band 판정 역변환만 문서 밖 null 이다. 문서 밖 포인터를 가까운 끝 page 에 귀속하는 규칙(3항)은 최근접 해상 `screenPixelToNearestPageLocalEMU` 한 곳에 있다 |
| [ADR-0173](../../Decisions/ADR-0173-색상팔레트스포이드의효과없는문서색과팔레트창안카드.md) | 색상 팔레트 스포이드 — 효과 없는 문서 색 · 팔레트 창 안 세 번째 카드 · 페이지만 · 끌기와 돋보기 · 고른 뒤 격자 복귀 · 최근 색 기록 | §12.4 전체(효과 없는 문서 그림의 정의 · 캔버스 변환 호출 · 화면 매체 문맥 · 고를 영역 · null 조건)와 §3.4 의 화면 매체 `renderViewport` 소비자 둘, §12.1 의 provider 등록 파라미터, §11.9 소비자 매트릭스의 고를 영역 정변환, §19 "효과 없는 문서 그림" 용어의 근거 — 스포이드가 집는 색을 렌더 파이프라인이 그리는 문서로 정해, 형제 레이어의 화면 효과는 그림에 들지 않는다(페이지 chrome 도 형제 레이어로 옮겨져 들지 않는다 — [ADR-0238](../../Decisions/ADR-0238-렌더파이프라인은문서만그리고화면표시효과는형제레이어가그린다.md)) |
| [ADR-0193](../../Decisions/ADR-0193-IME조합구간표지의화면전용레이어와caret동형밑줄.md) | IME 조합 구간 표지의 화면 전용 레이어와 caret 동형 밑줄 | §1.4 의 위임 문구 · §6.1.1 content-anchored sub-Box 레이어 목록에 조합 구간 표지 레이어가 드는 근거, §12.1 의 조합 구간 결선(`composingRange`), §18.1 의 세 번째 소비자(같은 화면 엔진 · 같은 변환 함수), §12.4 · §19 "효과 없는 문서 그림" 의 화면 효과 목록 — 표지는 렌더 파이프라인 진입점을 거치지 않으므로 매체(PDF · 썸네일)에 나타나지 않는다 |
| [ADR-0200](../../Decisions/ADR-0200-페이지배열축의선택과영속과전환.md) | 페이지 배열 축(상하 / 좌우)의 선택 · 영속 · 전환 | §25 전체(축 값 · 축별 인스턴스 · 역할 사상 · 전환 writer 프로토콜 · 파생 캐시 축 키 · 입력 세션 재시작)와 §3.4 의 주축 · 교차축 원점 규칙 · §11.9 의 축 생성 인자와 `axis` · `computeFitBoxPx` · `computeAnchorCenteredTransform` · §16.1 의 주축 점프 · §16.2 의 주축 currentPage 판정 · §21 의 좌우 모드 배치의 근거 — 축은 문서 내용이 아니라 보는 방식이라 `.typen` 밖(앱 기본값 + 문서별 사이드카)에 두고, 바꾸는 순간 화면 중앙 지점과 배율을 유지하며, 좌우 배치를 상하 배치의 거울(주축 누적 · 교차축 중심축 정렬)로 둔 결정이다. 영속 · 메뉴 · 진입 해상은 [Library Spec](../library/library-spec.md) · [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) 이 소유하며, PDF · 썸네일 · §8.6 의 가역 변환 계약은 이 결정의 영향을 받지 않는다 |
| [ADR-0201](../../Decisions/ADR-0201-pan경계의주축화면중앙과교차축여유중앙수렴.md) | pan 경계의 주축 화면 중앙 한계와 교차축 여유 중앙 수렴 | §11.9.1 "pan 경계" 규칙(주축 `[−P, C − P]` · 교차축 `s·W + 2m ≤ V` 수렴 또는 여유 pan 밴드 · `CROSS_AXIS_EDGE_MARGIN_FACTOR`)·§11.9.2 최근접 page 해상 · §16.1 의 "모든 page 가 정확히 주축 가운데" · §16.2 의 방어 갈래 · §20.3 · §24.2 · §24.4 의 clamp 관계의 근거 — 주축은 page 가장자리가 화면 중앙까지 오게 하고 교차축은 화면 교차축의 12% 여유로 중앙 수렴 · pan 하며, 화면 중앙이 문서 주축 끝값에 놓여도 이탈 캡처가 비지 않도록 가까운 끝 page 해상을 산출점에 둔 결정이다. [ADR-0076](../../Decisions/ADR-0076-축소퇴화밴드의문서전체세로중앙수렴.md) 을 대체한다. §8.6 의 가역 변환 계약과 center-pivot 은 이 결정의 영향을 받지 않는다 |
| [ADR-0202](../../Decisions/ADR-0202-커서추종과되돌림노출의양축최소이동.md) | 커서 추종 · 되돌림 노출의 양축 최소 이동 | §20 전체의 2D 산식(`FOLLOW-2D` · `bringRectIntoViewOffset`)·§20.1 트리거 키의 주축 원점 성분 · §20.6 여백의 축별 분모 · §23.3 의 2D 배치의 근거 — 두 페이지 배열 축 모두에서 대상 사각형을 축마다 같은 여백 밴드 규칙으로 최소 이동시키고(둘 다 이탈하면 시작 변 우선), 페이지 점프만 교차축을 보존하기로 한 결정이다. 세로 성분의 산식은 `FOLLOW-Y′` 그대로다. [ADR-0145](../../Decisions/ADR-0145-폭이다른페이지의가로중심축정렬과페이지원점2D단일권위.md) 6항과 [ADR-0130](../../Decisions/ADR-0130-UndoRedo프레임의뷰포트배치소유를커서추종에서되돌림노출로이전.md) 의 가로 위치 보존 부분을 대체한다 |
| [ADR-0203](../../Decisions/ADR-0203-이미지원본바이트의문서값운반과도달성회수.md) | 이미지 원본 바이트의 문서 값 운반과 도달성 회수 | (부분 대체 — ADR-0215) §9.3 캐시가 원본을 약한 참조로만 기억해 붙들지 않는 원칙의 근거 |
| [ADR-0215](../../Decisions/ADR-0215-문서원본의문서값밖보유와페이지단위컨테이너형식30.md) | 문서 원본의 문서 값 밖 보유와 페이지 단위 컨테이너 형식 3.0 | §26 렌더가 획 점 · 이미지 원본을 element 가 아니라 원본 조회에서 원본 키로 찾고, §9.3 캐시 hit 의 정체성 단위가 원본 키라는 근거 |
| [ADR-0217](../../Decisions/ADR-0217-원본상주범위와LOD표시.md) | 원본 상주 범위와 LOD 표시 | §26 원본이 없을 때 화면만 LOD 를 그리고 PDF · 썸네일은 원본으로만 그리는 매체별 처분의 근거 — 화면 이미지의 "원본이 없을 때만 LOD" 문면은 ADR-0247 이 부분 대체(원본 비트맵 준비 전에도 LOD) |
| [ADR-0221](../../Decisions/ADR-0221-원본조회는렌더매체문맥이운반한다.md) | 원본 조회는 렌더 매체 문맥이 운반한다 | §3.2 `RenderMediaContext.bodies` 와 §26 — 렌더러가 원본 출처를 주입받지 않고 문맥에서 읽으며, 편집 화면은 ViewModel 의 위임 조회를 넣는 결선의 근거 |
| [ADR-0204](../../Decisions/ADR-0204-렌더파이프라인전역캐시무효화진입점의폐지.md) | 렌더 파이프라인 전역 캐시 무효화 진입점의 폐지 | (적용 형태 2항 부분 대체 — ADR-0230) §9 머리 · §9.2 · §9.3 · §11.1 · §11.10 에 렌더 파이프라인 전역의 캐시 무효화 진입점과 Paint 풀을 비우는 공개 API 가 없는 근거 — 매체 파라미터 변경은 무효화가 아니라 래스터 풀 교체 · 경로 캐시 key 의 dpi · 스택 재조립으로 흡수되고(§9 머리), 캐시 항목은 각 캐시가 정한 경로로만 바뀐다 |
| [ADR-0230](../../Decisions/ADR-0230-편집비트맵캐시는편집세션해제때비운다.md) | 편집 비트맵 캐시는 편집 세션 해제 때 비운다 | §9 머리 · §9.3 비트맵 캐시가 비는 경로에 편집 세션 해제가 드는 근거 — 호출자는 편집 ViewModel 해제 하나이고 Activity 재생성 · PDF · 썸네일 스택은 무관하다(적용 형태 1 · 2항 부분 대체 — ADR-0249) |
| [ADR-0249](../../Decisions/ADR-0249-편집이미지비트맵캐시는지금편집세션의해제에서만전부비운다.md) | 편집 이미지 비트맵 캐시는 지금 편집 세션의 해제에서만 전부 비운다 | §9 머리 · §9.3 수명 · §26 이미지 비트맵 항의 편집 세션 시작 · 해제와 화면 요청의 세션 표지 — 다음 세션이 시작한 뒤 온 앞 세션의 해제는 그 세션 요청과 LRU 만 놓는 근거 |
| [ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) | 페이지 단위 명령의 대상은 사이드바 하이라이트 페이지 | §16.5 "명령 대상은 표시값을 따른다" 의 근거 — 하이라이트 판정(§16.2)은 그대로이고, 사이드바가 그리는 1-based 사상값이 페이지 삭제 · LAYOUT · 새 페이지 삽입의 대상으로 ViewModel 에 통지된다 |
| [ADR-0234](../../Decisions/ADR-0234-페이지명령뒤커서보존과적용전화면중앙자리유지.md) | 페이지 명령 뒤 커서 보존과 적용 전 화면 중앙 자리 유지 | §24.8 전체(앵커 · 채널 · 배치 writer)와 §20.1 제외 경로 · §20.4 8 항 ⑩ · §12.1 화면 유지 결선 · §11.9.1 처리 순서의 끝(화면 유지)의 근거 |
| [ADR-0235](../../Decisions/ADR-0235-프레임시간측정은Macrobenchmark와비디버그profileable측정빌드로한다.md) | 프레임 시간 측정은 Macrobenchmark 와 비디버그 · profileable 측정 빌드로 한다 | §10.1 Screen frame time 행이 지목하는 측정의 수단 — 화면 프레임 수치는 release 와 같은 코드(R8 없음)의 비디버그 측정 빌드에서 잰 것만 판정에 쓴다. 측정은 편집 화면 콘텐츠 Canvas 의 `renderViewport` 호출 횟수를 trace 구간으로 세지만, 그 구간은 Renderer 밖(호출부)에 있어 §3.4 의 진입점 계약 · 매체 무관성은 이 결정의 영향을 받지 않는다 |
| [ADR-0236](../../Decisions/ADR-0236-120Hz목표판정은시나리오별frameOverrunMsP95와측정중120Hz유지다.md) | 120Hz 목표의 판정은 시나리오별 frameOverrunMs P95 ≤ 0 이고, 측정 중 120Hz 유지가 전제다 | §10.1 Screen frame time 행의 판정 정의 — "프레임 예산 8.3 ms" 를 프레임 CPU 시간이 아니라 표시 데드라인 초과량의 시나리오별 P95 로 읽는다. §6.1 표의 목표 frame time 행은 §10.1 을 지목만 한다 |
| [ADR-0237](../../Decisions/ADR-0237-프레임측정은게이트가아니고기준선과성능이슈AC와요청시에만잰다.md) | 프레임 측정은 게이트가 아니고 기준선과 성능 이슈 AC 와 요청 시에만 잰다 | §10 의 목표가 렌더 변경의 완료 조건이 아님의 근거 — §10.2 최적화 기법의 적용 여부는 측정 기준선이 아니라 각 성능 이슈가 정한다 |
| [ADR-0238](../../Decisions/ADR-0238-렌더파이프라인은문서만그리고화면표시효과는형제레이어가그린다.md) | 렌더 파이프라인은 문서만 그리고 화면 표시 효과는 형제 레이어가 그린다 | §27 전체(경계 규칙 · 판정 목록 · 파이프라인 안 매체 입력의 분류)와 §3.3 · §4.1 · §5.5 · §11.3 의 "용지만", §6.1.1 page chrome layer 행 · 의사코드, §6.3 페이지 밖 투명, §10.2 격리 layer 두 소비처, §12.4 매체 문맥, §19 용어의 근거 |
| [ADR-0239](../../Decisions/ADR-0239-원본으로만그리는매체의이미지디코드메모리부족은출력실패다.md) | 원본으로만 그리는 매체의 이미지 디코드 메모리 부족은 출력 실패다 | §5.4 · §26 의 매체별 메모리 부족 처분(`drawsPlaceholderOnOutOfMemory`)과 §27 의 실패 처리 분기 분류의 근거 — ADR-0219 적용 형태 4항을 PDF · 썸네일 매체에 한해 부분 대체. 적용 형태 2항의 편집 화면 원본 디코드 몫은 ADR-0247 이 부분 대체(LOD 유지) |
| [ADR-0240](../../Decisions/ADR-0240-콘텐츠Canvas재기록은가시페이지집합과문서변경으로한정한다.md) | 콘텐츠 Canvas 재기록은 가시 페이지 집합 · 문서 변경으로 한정한다 | §6.1.1 content Canvas 행 · 의사코드(content origin 배치 공유 · 가시 페이지 목록 정체성)·§10.2 graphicsLayer zoom/pan 합성 행의 재기록 계기 · 무효화 격리 layer 행의 zoom · pan 재기록 없음 · §21 ⑧ 예산 바인딩 노드 목록 · §26 화면 디코드 실패의 다시 디코딩 시점의 근거 — 정변환 산식 · center-pivot · 노드 예산 · viewport clip 소유 · 격리 배치는 이 결정의 영향을 받지 않는다 |
| [ADR-0246](../../Decisions/ADR-0246-편집화면의프레임단위상태는그리는단계에서읽고뷰포트변환은composition밖에서읽는다.md) | 편집 화면의 프레임 단위 상태는 그리는 단계에서 읽고 뷰포트 변환은 composition 밖에서 읽는다 | §6.1.1 inner Box · content origin 배치 · 가시 페이지 목록 산출의 읽기 단계(composition 밖 · 파생 상태). 3항의 블록형 graphicsLayer 와 가시 크기 배치 · 5항은 ADR-0248 · ADR-0250 으로 부분 대체 |
| [ADR-0247](../../Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md) | 편집 화면 원본 이미지 비트맵은 그리기 밖에서 디코드하고 준비 전에는 LOD 를 그린다 | §26 화면 이미지의 원본 · LOD 선택(원본 비트맵 준비 여부) · 원본 디코드 자리(`decodesOriginalOffDraw`) · 화면 원본 디코드 메모리 부족은 LOD 유지 · 손상 원본 기억 · 원본 비트맵 보존 범위, §9.3 화면 조회 · 준비 신호, §10.2 재기록 계기의 준비 신호, §11.9.1 주축 구간 메서드 2 개, §27 디코드 자리 분기 분류의 근거 — ADR-0217 LOD 표시 문면 · ADR-0219 4항 · ADR-0239 2항의 편집 화면 몫을 부분 대체 |
| [ADR-0248](../../Decisions/ADR-0248-편집화면뷰포트변환은명시GraphicsLayer속성으로배치단계에서반영한다.md) | 편집 화면의 뷰포트 변환은 명시 GraphicsLayer 속성으로 배치 단계에서 반영한다 | §6.1.1 inner Box 행 · 의사코드(배치 단계의 `applyContentTransform` · `placeWithLayer`) · §6.1.1.1 pivot px · §8.6.2 INV-B 필드 계약 · INV-D 의 layer-local pivot · §12.1 합성 구조 주석의 근거 — 산출 권위 · 화면 변환식 · viewport clip 소유는 그대로다 |
| [ADR-0250](../../Decisions/ADR-0250-편집화면변환노드의여백은viewport를최소배율로나눈값으로배율과무관하게둔다.md) | 편집 화면 변환 노드의 여백은 viewport 를 최소 배율로 나눈 값으로 배율과 무관하게 둔다 | §6.1.1 inner Box · content Canvas · sub-Box 행 · 의사코드(content origin 배치) · §6.1.1.1 여백 산식 · §8.6.2 INV-C 의 여백과 가시 치수 분리 · §21 ⑨ ⒝ 절사 발동 조건의 근거 — ADR-0240 2항의 배치 값 부분 대체 |
| [ADR-0251](../../Decisions/ADR-0251-메모리품질목표의지표는Library유휴대비증분PSS이고수치는기준선뒤에정한다.md) | 메모리 품질 목표의 지표는 Library 유휴 대비 증분 PSS 이고 수치는 기준선 뒤에 정한다 | §10.1 메모리 사용량 행의 지표 — 전체 앱 PSS 절대값이 아니라 증분이고, 상한 수치를 기준선 뒤에 정한 근거 |
| [ADR-0252](../../Decisions/ADR-0252-메모리측정은dumpsysmeminfo와반복전후힙덤프의호스트비교로한다.md) | 메모리 측정은 dumpsys meminfo 와 반복 전후 힙 덤프의 호스트 비교로 한다 | §10.1 메모리 사용량 행의 측정 수단 — 측정이 게이트가 아니어서 §10 의 메모리 목표도 렌더 변경의 완료 조건이 아니다 |
| [ADR-0254](../../Decisions/ADR-0254-pagelocal좌표를content픽셀에놓는위치계산은공개위치합성함수하나가맡는다.md) | page-local 좌표를 content 픽셀에 놓는 위치 계산은 공개 위치 합성 함수 하나가 맡는다 | §1.5 page-local 행 · §8.5 권위 칸 · §8.5.1 화면 레이어의 위치 합성 · §23.4 사각형 항의 근거 — 화면 레이어가 page 원점 가산과 EMU → px 환산을 손으로 조립하지 않고 원점 · dpi 를 인자로 받는 순수 함수 한 번으로 놓는다 |
| [ADR-0257](../../Decisions/ADR-0257-편집화면뷰포트writer는중재기하나가코드에적힌순서로처리한다.md) | 편집 화면 뷰포트 writer 는 중재기 하나가 코드에 적힌 순서로 처리한다 | §11.9.1 1 항의 처리 순서 · 재-clamp writer 발화 키, §12.1 변환 보유자, §24.8 배치 writer · §25.4 처리 순서 |
| [ADR-0255](../../Decisions/ADR-0255-렌더경로의dpi는매체문맥하나에서읽고렌더러는dpi를생성인자로받지않는다.md) | 렌더 경로의 dpi 는 매체 문맥 하나에서 읽고 렌더러는 dpi 를 생성 인자로 받지 않는다 | §1.5 · §8.2 의 dpi 출처 · §5.3 경로 캐시 key 의 dpi · §5.3 · §5.4 chrome 진입점의 매체 문맥 · §9.1 래스터 풀 소유(텍스트 renderer 가 매체 문맥 dpi 로 — 인스턴스 축 유지) · §23.4 단일 dpi 의 근거 |
| [ADR-0262](../../Decisions/ADR-0262-렌더스택조립은Rendering모듈의조립함수하나가맡고매체차이는이미지비트맵캐시인자로만표현한다.md) | 렌더 스택 조립은 Rendering 모듈의 조립 함수 하나가 맡고 매체 차이는 이미지 비트맵 캐시 인자로만 표현한다 | §11.10 조립 함수 행 · §1.3 · §11.3 의 새 element 종류 조립 지점 · §9.1 측정 풀을 만드는 자리 · §12.2 격리 조립의 근거 |
| [ADR-0263](../../Decisions/ADR-0263-PDF페이지박스는실효치수를정수반올림한pt다.md) | PDF 페이지 박스는 실효 치수를 정수 반올림한 pt 다 | §6.2 의 박스 표기(가로 A4 842 × 595)와 박스 · 렌더 extent 어긋남 서술의 근거 — 규칙의 정본은 Export Spec INV-EX7 |
| [ADR-0264](../../Decisions/ADR-0264-줄가로배치는도메인단일산식이정하고렌더와레이아웃질의가같은값을소비한다.md) | 줄 가로 배치는 도메인 단일 산식이 정하고 렌더와 레이아웃 질의가 같은 값을 소비한다 | §5.1 의 렌더러가 정렬 산식을 갖지 않고 `LineInfo.startX` 로 그리는 근거와, 양쪽 정렬 줄의 분배 단위별 그리기 · 장식 구간 긋기(§5.1 · §9.1 `acquireGlyphPaint` · `decorationLines`) — [ADR-0125](../../Decisions/ADR-0125-측정래스터드리프트의세그먼트drawText유지와상한봉인.md) 의 세그먼트 그리기를 양쪽 정렬 줄에 한해 단위 그리기로 넓히되 오차 구조 · 상한 봉인은 보존 |
| [ADR-0266](../../Decisions/ADR-0266-줄간격으로늘어난공간은글자위에두고caret은글자높이선택은줄박스를쓴다.md) | 줄 간격으로 늘어난 공간은 글자 위에 두고 caret 은 글자 높이, 선택은 줄 박스를 쓴다 | §5.1 의 baseline 이 `line.baselineOffset`(줄 간격으로 늘어난 공간 포함)이라 줄 간격 > 1.0 에서 글자가 줄 박스 아래쪽에 그려지는 근거 |
| [ADR-0279](../../Decisions/ADR-0279-수식은고정버전typst공식엔진을네이티브로내장해조판하고Frame을앱렌더러가그린다.md) | 수식은 고정 버전 typst 공식 엔진을 네이티브로 내장해 조판하고 Frame 을 앱 렌더러가 그린다 | §5.7 수식 sub-renderer · §6.2 수식 글리프 기록 · §9.2 수식 폰트 자산 경로 |
| [ADR-0284](../../Decisions/ADR-0284-수식소스가정한색은그색으로그리고색을정하지않은부분만글자색을따른다.md) | 수식 소스가 정한 색은 그 색으로 그리고 색을 정하지 않은 부분만 글자 색을 따른다 | §5.7 · §11.3 의 `runColor` 인자 의미 |
| [ADR-0287](../../Decisions/ADR-0287-결과가없거나무효인수식은편집화면열기에서만채우고다음편집저장에싣는다.md) | 결과가 없거나 무효인 수식은 편집 화면 열기에서만 채우고 다음 편집 저장에 싣는다 | §5.1 수식 segment — 결과 없는 수식의 자리 표지(오류 색 · 밑줄)가 화면 · PDF · 썸네일에 같은 모양으로 그려진다 |
| [ADR-0289](../../Decisions/ADR-0289-수식편집패널은성공한조판마다문서에반영하고패널세션을되돌리기한단위로묶는다.md) | 수식 편집 패널은 성공한 조판마다 문서에 반영하고 패널 세션을 되돌리기 한 단위로 묶는다 | §20.1 수식 편집 패널 항(열린 동안 추종 정지 · 닫힘 전이 재평가) · §20.4 8 항 ⑪ |
| [ADR-0292](../../Decisions/ADR-0292-수식편집패널이열린동안편집화면크기를연순간그대로고정해키보드로줄지않게한다.md) | 수식 편집 패널이 열린 동안 편집 화면 크기를 연 순간 그대로 고정해 키보드로 줄지 않게 한다 | §20.1 수식 편집 패널 항(열린 동안 viewport 크기 불변 — 닫힘 전이 평가는 고정 크기로) |
| [ADR-0300](../../Decisions/ADR-0300-묶음선택은한페이지소유이며이동은비악화벽과포인터기준페이지전환을따르고변경은다건원자명령하나다.md) | 묶음 선택은 한 페이지 소유이며 이동은 비악화 벽과 포인터 기준 페이지 전환을 따르고 변경은 다건 원자 명령 하나다 | §23.4 선택 강조의 재사용(되돌림 강조 형상 · 색, 피크 알파 고정) · 렌더 스택이 획 렌더러를 편집 화면에 내주는 것(묶음 이동 미리보기 — 문서 커밋 렌더와 같은 소유 페이지 clip) |
| [ADR-0302](../../Decisions/ADR-0302-묶음이동미리보기는grab시점기하를한번기록하고레이어이동으로옮기며비용은같은문서단일element끌기대비로판정한다.md) | 묶음 이동 미리보기는 grab 시점 기하를 한 번 기록하고 레이어 이동으로 옮기며 비용은 같은 문서 단일 element 끌기 대비로 판정한다 | §23.4 선택 강조의 재사용 — 묶음 선택 레이어의 기하 한 번 · 끄는 동안 레이어 이동 |
| [ADR-0303](../../Decisions/ADR-0303-획강조글로우는기하산출때최대화면배율정밀도의면경로로펼쳐두고그리기는채우기만한다.md) | 획 강조 글로우는 기하 산출 때 최대 화면 배율 정밀도의 면 경로로 펼쳐 두고 그리기는 채우기만 한다 | §23.4 획 글로우의 면 경로 미리 펼침 · 정밀도(최대 화면 배율) · 그리기는 채우기만 |
| [ADR-0304](../../Decisions/ADR-0304-획강조글로우면경로는획원점기준좌표로펼쳐같은모양이면재사용하고위치는그릴때옮긴다.md) | 획 강조 글로우 면 경로는 획 원점 기준 좌표로 펼쳐 같은 모양이면 재사용하고 위치는 그릴 때 옮긴다 | §23.4 획 글로우 면 경로의 획 원점 기준 좌표 · 재사용 · 그릴 때 옮김 · 첫 펼침 main |
| [ADR-0307](../../Decisions/ADR-0307-고른획의페이지밖몫은묶음선택층이같은잉크로그린다.md) | 고른 획의 페이지 밖 몫은 묶음 선택 층이 같은 잉크로 그린다 | §23.4 "선택 강조의 재사용" 의 본체 노드(끄는 동안 자르지 않음 · 멈춤의 페이지 밖 몫 clip-out — ADR-0302 결정 3 부분 대체) |
| [ADR-0308](../../Decisions/ADR-0308-element조작이페이지벽에막히면막힌변의접촉구간을파랑네온으로잠깐밝힌다.md) | element 조작이 페이지 벽에 막히면 막힌 변의 접촉 구간을 파랑 네온으로 잠깐 밝힌다 | §27 판정 목록의 경계 막힘 하이라이트(편집 상태 — 형제 레이어) |
| [ADR-0309](../../Decisions/ADR-0309-도형그리기끝점clamp는배치산식한함수가하고사각형clamphelper는domain에둔다.md) | 도형 그리기 끝점 clamp 는 배치 산식 한 함수가 하고 사각형 clamp helper 는 domain 에 둔다 | §11.9.2 사각형 clamp 산출점의 거처(domain `PointEMU.clampTo`)와 소비자(그리기 끝점의 배치 산식) |
| [ADR-0310](../../Decisions/ADR-0310-편집화면의이웃페이지사이에간격을두고간격안포인터는가까운페이지의사각형밖으로처분한다.md) | 편집 화면의 이웃 페이지 사이에 간격을 두고, 간격 안 포인터는 가까운 페이지의 사각형 밖으로 처분한다 | §3.4 원점의 주축 누적 · 페이지 간격 · 가산 순서 · content 공간 크기, §3.3 잔여 대역의 Screen 귀결, §11.9.2 소속 띠 · null 계약 · 간격 표지, §11.9.3 `inPageGap`, §16.2 현재 페이지의 띠 경계, §21 ③ · ⑧, §24.4 1 px 안쪽 근거, §25.3 원점 · 크기 행, §25.6 사각형 밖 술어의 주축 |
| [ADR-0311](../../Decisions/ADR-0311-편집화면페이지chrome은그림자없이용지바로바깥화면1px테두리만그린다.md) | 편집 화면 페이지 chrome 은 그림자 없이 용지 바로 바깥의 화면 1 px 테두리만 그린다 | §6.1.1 page chrome layer 행 · 의사코드(용지 바로 바깥 띠 · 화면 1 px 두께 · 배율 파생 상태 · pinch 프레임에만 재기록), §10.2 무효화 격리 layer 행, §12.1 표 행, §27 판정 목록의 페이지 chrome 행 |
| [ADR-0314](../../Decisions/ADR-0314-렌더회귀의호스트화소비교와무허용오차.md) | 렌더 회귀는 호스트에서 기준 그림과 화소 단위로 비교하고 허용 오차를 두지 않는다 | §7.2 1층 검증의 방식 — 화소 완전 일치와 전체 유사도 지표를 쓰지 않는 이유 |
| [ADR-0328](../../Decisions/ADR-0328-줄바꿈은문서레이아웃에화면기하는viewport모듈에파일연산은files모듈에둔다.md) | 줄바꿈은 문서 레이아웃에, 화면 기하는 viewport 모듈에, 파일 연산은 files 모듈에 둔다 | 텍스트 renderer 가 줄 조각의 값만 읽고 `Run` 엔티티를 받지 않는 근거(§5.1), 뷰포트 변환 · 앵커 · 페이지 배열 축 · 화면 px 좌표 값 타입이 `viewport` 모듈에 있는 근거(§2.2 · §8.6 · §24 · §25) — 렌더링에 남은 viewport 구현(페이지 원점 · 입력 좌표 해석)의 자리는 렌더링이 표시용 데이터를 받게 된 뒤에 정한다 |
| [ADR-0329](../../Decisions/ADR-0329-길이는단위마다값타입으로나타내고환산은그타입의멤버가맡는다.md) | 길이는 단위마다 값 타입으로 나타내고 환산은 그 타입의 멤버가 맡는다 | §1.5 · §8.1 · §8.4 · §8.5 의 page-local EMU ↔ content px 스칼라 환산 권위가 길이 값 타입 `Emu` · `Px` 의 환산 멤버(`Emu.toPx` · `Px.toEmu`)이고 선 두께가 `Pt.toPx` 인 근거, §8.6.2 INV-F 의 두 변환 권위, §9.1 래스터 풀 글자 크기의 전용 환산 `Pt.toTextSizePx`, §11.9.2 원점 가감 규약의 환산 표기, 뷰포트 변환 · 입력 역변환 · 뷰포트 산출의 길이 API 가 `Px` · `Emu` 와 감싸지 않는 값(`SizePx` · `RangePx` · `BringIntoViewOffset` · `ScreenPxProvider`)인 근거(§8.6.1 · §11.9.1 · §11.9.2 · §11.10 · §20.3 · §25) |

---

## 18. 진행 중 프리뷰 렌더의 owner 귀속과 원점 주입 [계약]

본 절은 두 항으로 분리한다 — 렌더 계약만 renderer 가 소유하고, Application 상태의 수명 규범은 소유 Spec 으로 위임한다. 근거: renderer Spec 자신이 §8.6.4·§13 에서 "element 좌표 산술은 Presentation·Application 책임, 본 명세는 완성 좌표의 변환·합성만" 이라는 직교 분담을 규정하므로, owner 각인 수명까지 renderer 가 단독 소유하면 이후 ViewModel 계약 변경의 갱신 트리거가 renderer Spec 으로만 향한다.

코드 대응: `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:pageOriginContentPx`

### 18.1 프리뷰 렌더 좌표 계약 [계약]

진행 중(커밋 전) 프리뷰 2종(손글씨 live stroke / 도형 liveShape), ERASER 시각 커서, 그리고 element 선택 핸들·crop 미리보기(`app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/ImageLayer.kt:drawImageLayerContent` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/ShapeLayer.kt:drawShapeLayerContent`)의 geometry 는 **owner page-local 절대 EMU** — element 저장 공간(ADR-0010)과 동일하다.

프리뷰 draw 는 owner 페이지 원점(content px 2D `PointPx` — 주축 누적 · 교차축 문서 최대 길이 중심축 정렬, §3.4)을 별도 주입받아 두 성분을 함께 적용한다 (`canvas.translate(o.x, o.y)` 또는 좌표에 `o.x` · `o.y` 가산) — 산출원은 `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:pageOriginContentPx` 하나다 (비가시 owner 해결. 가시 한정 `PageViewport` 조회 금지). 주입 항은 한 축 스칼라가 아니라 2D 원점 하나이므로, 소비 지점은 다른 축 성분을 따로 조회하지 않는다. 원점은 적용 축(§25)의 인스턴스가 내며, 원점을 캐시하는 소비 지점은 그 캐시의 키에 축을 둔다 — 방향 전환 뒤 옛 축의 원점이 남지 않는다(§25). 그 산출원을 **누가 호출하는가**는 레이어별로 다르다 — 도형 liveShape 은 `EditorCanvas` 가 해석해 인자로 하향하고, 손글씨/ERASER 커서는 `InkPreviewLayer` 가 resolver 를 직접 주입받아 레이어 안에서 해석하며, 선택 핸들·crop 미리보기는 `EditorCanvas` 가 effective owner 를 해석해 `ImageLayer`/`ShapeLayer` 로 하향한다 (§11.9 소비자 매트릭스). 산출원이 하나이므로 두 배치는 좌표 계약상 동등하다.

owner 원점 미해결 시 그 프레임의 프리뷰를 그리지 않는다 — **대체값 fallback 금지**(원점 `(0, 0)` 대입 포함 — 오위치 조용 재생산 차단). 미해결은 주입 항의 nullable 타입으로 표현하며 draw 본체의 블록 진입 조건이 된다.

caret·selection 은 cursor / selection 소속이므로 본 계약 비적용이다 — `CursorLayer` 는 `resolveCaretPosition` 권위 산출(`CaretPosition.pageId`), `SelectionLayer` 는 `resolveSelectionBounds` 권위 산출(`SelectionFragment.pageId`) 기준이다. 두 경로의 기하 공급원은 **화면 합성층이 조립한 같은 `LayoutEngine` 인스턴스**이며, 편집 엔진이 보유한 인스턴스는 이 렌더 경로의 공급원이 아니다 (ADR-0070). 공급원을 소비하는 **배치**는 레이어별로 다르다 — caret 은 합성층(`EditorCanvas`)이 그 인스턴스에 질의해 hoist 한 `CaretPosition` 을 `CursorLayer` 로 하향하고(레이어는 엔진을 인자로 받지 않는다 — 같은 질의를 추종 트리거(§20.5)와 공유하기 위한 단일 산출점), selection 은 `SelectionFragment` 를 산출하는 같은 인스턴스가 공급원이다. 산출원이 하나이므로 두 배치는 좌표 계약상 동등하다. 두 레이어의 page-local rect → content rect 변환은 가시 `PageViewport` 가 운반한 원점(§3.4)을 사각형 네 변에 가산하는 단일 함수(`app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/PageLocalContentRects.kt:computePageLocalContentRects`)를 공유한다 — caret 도 선택 하이라이트와 같은 변환을 거치며, 표시 page 가 가시 목록에 없으면 그리지 않는다. 조합 구간 표지(`ComposingUnderlineLayer` — [Editor Spec](../editor/editor-spec.md) §32)는 같은 화면 엔진 인스턴스의 `resolveSelectionBounds` 로 조합 범위의 줄 사각형을 얻어 선택 하이라이트와 같은 변환 함수를 거치는 세 번째 소비자이며, 기하 공급원 · 변환 · 미가시 페이지 처분이 selection 과 같다.

ERASER 시각 커서는 지우개 반경(EMU — 지우기 호출이 받는 바로 그 값, 획마다의 잉크 반폭 여유는 지우기 판정 안에서 더한다)을 상태로 운반받아 동일 값을 시각화하며, 중심·반경이 동일 dpi 권위를 소비한다 — 시각=히트 SSoT. 커서 중심은 page-local px 에 owner 원점의 두 성분을 더한 content px 이다.

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/InkPreviewLayer.kt:drawInkPreviewContent`, `app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/InkPreviewLayer.kt:drawEraserCursorContent`, `app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/ShapeLayer.kt:drawShapeLayerContent`, `app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/ImageLayer.kt:drawImageLayerContent`, `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:pageOriginContentPx`

### 18.2 owner 각인 규범 [위임]

owner 는 **입력 시작 시점의 first-hit band 가 1회 각인**되고 진행 중 재산출되지 않는다(120Hz 계약). 그 상태의 형태·수명 정본은 [handwriting Spec](../handwriting/handwriting-spec.md)(`LiveStrokeState`)과 [shape Spec](../shape/shape-spec.md)(`LiveShapeState`)이 소유한다 — 본 명세는 그 각인 값을 **소비**하는 렌더 측 계약만 규정한다.

---

## 19. 모듈 용어 [계약]

| 용어 | 정의 | 코드 대응 |
|---|---|---|
| content px | dpi 기준, zoom 무관 Canvas content 좌표계의 px 단위 — §1.5·§8.5 6 공간 체인의 4번째 공간. 값은 길이 값 타입 `Px` 로 담고, 그 DPI 는 담지 않는다 | `app/src/main/java/com/starpiece/typen/document/Length.kt:Px` |
| `SizePx` | 위치 없는 px 폭 · 높이 한 쌍 — 가시 영역 치수(`TransformState.visibleSize`) · fit 상자(`computeFitBoxPx`)처럼 두 축 길이를 함께 내는 자리의 값 (§8.6 · §11.9.1) | `app/src/main/java/com/starpiece/typen/viewport/SizePx.kt:SizePx` |
| `RangePx` | 한 축 위의 닫힌 px 구간 `[start, endInclusive]` — 화면이 덮는 주축 content px 구간(`visibleMainRangeContentPx`)의 값. 양 끝 순서를 검사하지 않고, 포함 판정은 성분의 수로 한다 (§11.9.1 · §26) | `app/src/main/java/com/starpiece/typen/viewport/RangePx.kt:RangePx` |
| `BringIntoViewOffset` | 사각형을 여백 밴드 안으로 들여오는 축별 정렬 결과 — 축마다 옮기는지(`movesX` · `movesY`)와 정렬한 offset. 옮기지 않는 축의 offset 은 지금 값 그대로다 (§20.3) | `app/src/main/java/com/starpiece/typen/viewport/BringIntoViewOffset.kt:BringIntoViewOffset` |
| page-local EMU | page 좌상단을 `(0, 0)` 으로 하는 EMU 좌표 — 정의 정본은 [Overview](../../Overview.md) §5.6 | — |
| 페이지 원점 | page-local `(0, 0)` 이 content px 공간에서 갖는 위치(`PointPx`) — 주축 성분은 앞 page 주축 길이와 그 사이 페이지 간격의 누적, 교차축 성분은 문서 교차축 최대 길이 중심축 정렬 `(L − l) / 2` 이며(상하 모드: X = `(W − w) / 2` · Y = 높이와 간격의 누적), Screen 매체 한정이다 (§3.4). 정의 정본은 [Overview](../../Overview.md) §5.6 | `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:pageOriginContentPx` |
| 페이지 간격 | 편집 화면에서 이웃한 두 page 사이에만 두는 주축 간격 — 문서 길이 1.5 mm(54,000 EMU)를 page 치수와 같은 dpi 로 content px 환산한 값이다(첫 page 앞 · 마지막 page 뒤 없음, 교차축 배치 무관). 문서 주축 범위 안이며 "페이지 사각형 밖" 의 한 형상이다. Screen 매체 한정 — PDF · 썸네일에는 없다 (§3.4). 정의 정본은 [Overview](../../Overview.md) §5.6 | `app/src/main/java/com/starpiece/typen/core/rendering/PageGap.kt:PageGap` |
| 소속 띠 | 입력 역변환이 포인터를 page 에 귀속하는 주축 반열린 구간 — page 주축 구간을 이웃 page 와의 페이지 간격 중간점까지 넓힌 것이다(첫 page 띠 시작 `0`, 마지막 page 띠 끝 = 주축 누적 길이, 중간점 자신은 뒤 page). 간격 안 포인터는 가까운 page 변으로 접히고 간격 표지 `inPageGap` 을 받는다. currentPage 파생도 같은 띠 경계를 쓴다 (§11.9.2 · §16.2) | `app/src/main/java/com/starpiece/typen/core/rendering/PageGap.kt:bandStartMainPx` |
| owner 페이지 원점 | 진행 중(커밋 전) 프리뷰 렌더가 committed per-page translate 대신 별도 주입받는 owner page 의 페이지 원점 — 가로·세로 두 성분을 함께 적용한다 (§18.1) | `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:pageOriginContentPx` |
| 순차 2블록 clip | 텍스트 블록과 element 블록을 — 둘 다 page bounds 로 — 완전히 분리된 save/clipRect/restore 쌍으로 순차 적용하는 합성 규약. 두 블록의 extent 가 같으므로 규약의 판별자는 clip 범위가 아니라 쌍의 개수(2)와 비중첩 순서다 (§3.3) | `app/src/main/java/com/starpiece/typen/core/rendering/DefaultPageRenderer.kt:render` |
| 표시 슬라이스 소비 | `LayoutEngine.computePageTextSlice` 가 산출하는 `entries` 를 그대로 그리는 소비자 역할 — Renderer 는 Y 누적·line 범위 산출을 직접 수행하지 않는다 (§4.2) | `app/src/main/java/com/starpiece/typen/document/LayoutEngine.kt:computePageTextSlice` |
| currentPage (파생) | 뷰포트 중앙점이 든 소속 띠의 page — 주축 성분으로 판정한다(상하 모드 = Y, 좌우 모드 = X). §16.2 의 판정으로 EditorCanvas 내부 단일 지점에서 산출되는 값 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` |
| 페이지 점프 | 사이드바 등 외부 요청으로 대상 page 를 viewport 주축 중앙에 배치하는(교차축 위치 · 배율 보존) 단발 뷰포트 전환 — 문서 모델을 변경하지 않는다 (§16.1) | `app/src/main/java/com/starpiece/typen/core/rendering/ViewportCalculator.kt:computePageJumpTransform` |
| 표시 캐시 | 1-based 인덱스 사상 지점이 보유하는 직전 유효 인덱스 — 식별자 미발견 시 표시 연속성을 위해 유지하는 지역 값이며 채널 권위가 아니다 (§16.5) | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/CurrentPageIndexMapping.kt:CurrentPageIndexCache` |
| 커서 추종 | 텍스트 입력으로 caret 사각형이 여백 밴드(§20.6) 밖으로 나갔을 때 그 사각형을 여백 밴드 안으로 축마다 최소 이동으로 되돌리는 뷰포트 전용 이동 — 문서 모델을 변경하지 않으며 편집 명령 진입점을 경유하지 않는다 (§20) | `app/src/main/java/com/starpiece/typen/core/rendering/ViewportCalculator.kt:computeBringIntoViewTransform` |
| edge 정렬 | 한 축에서, 가시 구간을 가장자리 여백만큼 안쪽으로 들여놓은 **여백 밴드**(§20.6)의 가장자리에 대상 구간을 붙이는 최소 이동 배치 — 시작 쪽(위 · 왼쪽)으로 이탈이면 구간 시작을 여백 밴드 시작에, 끝 쪽(아래 · 오른쪽)으로 이탈이면 구간 끝을 여백 밴드 끝에 맞추고, 둘 다 이탈이면 시작 쪽이 우선이다. 가로 · 세로 두 축에 같은 규칙을 따로 적용한다. 중앙 배치(§16.1)와 목표점이 달라 pivot 항이 약분되지 않는다 (§20.3) | `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:bringRectIntoViewOffset` |
| 가장자리 여백 | 가시 영역의 각 축 양 가장자리를 대칭으로 들여놓아 여백 밴드를 만드는 양 — 그 축 viewport 길이에 대한 **비율**이라 content 축에서는 `factor × 그 축 viewport 길이 / scale`, screen 축에서는 배율 무관 상수 길이다 (§20.6) | `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:FOLLOW_EDGE_INSET_FACTOR` |
| 포인터 배치 | 화면을 직접 찍어(탭·long-press) **그 지점에** 커서를 놓는 경로 — 찍은 지점이 이미 화면 안이므로 추종 트리거 집합에서 제외된다. 찍은 지점에 커서가 놓이지 않은 tap(텍스트 미해상 tap 이 활성 선택을 시작점으로 접는 경우)은 포인터 배치가 아니다 (§20.1) | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` |
| 노드 extent 예산 | 콘텐츠 캔버스 노드 한 축의 px 상한(32,766) — Compose `Constraints` 의 비트 패킹 한계에서 유도한 플랫폼 상수다. 노드 치수 바인딩에만 쓰이며 좌표 공간의 extent 가 아니다 (§21 ⑧) | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/ContentCanvasNodeExtentBudget.kt:MAX_NODE_EXTENT_PX` |
| 측정 정준 DPI | 텍스트 측정 풀(§9.1)의 Paint 격자 DPI (72) — 기기 · 매체와 무관하게 고정되며 `RenderMediaContext.dpi` 와 역할이 다르다. 정의 정본은 [Overview](../../Overview.md) §5.6 | `app/src/main/java/com/starpiece/typen/typography/adapter/android/CanonicalLayoutDpi.kt:CanonicalLayoutDpi` |
| 원본 조회 (bodies) | 렌더 문맥이 운반하는 렌더 문서의 원본 조회(`BodyLookup`) — 획 점 열 · 이미지 원본을 원본 키로 찾는다. 매체 차이가 아니라 원본 출처다(§3.2 · §26) | `app/src/main/java/com/starpiece/typen/core/rendering/RenderMediaContext.kt:RenderMediaContext` |
| LOD 허용 매체 | 원본이 메모리에 없거나 원본 비트맵이 준비되기 전에 LOD 를 그려도 되는 매체 — 화면만. PDF · 썸네일은 원본으로만 그린다(§26) | `app/src/main/java/com/starpiece/typen/core/rendering/BodyResolution.kt:allowsLod` |
| 원본 비트맵 보존 범위 | 편집 화면의 이미지 비트맵 캐시가 LRU 상한 밖에 쥐는 원본 비트맵의 범위 — 가시 페이지의 이미지 전부 · 화면 주축 구간을 양쪽으로 화면 1 개만큼 넓힌 띠에 표시 범위가 걸친 이미지 · 이미지 배치 고스트(§26) | `app/src/main/java/com/starpiece/typen/core/rendering/OriginalBitmapRetention.kt:originalBitmapRetentionKeys` |
| 래스터 DPI | `RenderMediaContext.dpi` — EMU → 매체 단위 래스터 변환의 유일한 스칼라이며 래스터 풀(§9.1)의 `textSize` 산출에 쓰인다. 매체별 값의 정의 위치는 §8.2, 정의 정본은 [Overview](../../Overview.md) §5.6 | `app/src/main/java/com/starpiece/typen/core/rendering/RenderMediaContext.kt:RenderMediaContext` |
| 되돌림 지점 노출 (reveal) | Undo·Redo 가 복원한 변경 지점을 뷰포트 안으로 들여오고 그 영역을 일시 강조하는 단발 동작 — 문서 모델을 변경하지 않으며 편집 명령 진입점을 경유하지 않는다 (§23) | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/RevealGeometryResolver.kt:resolveRevealGeometry` |
| 되돌림 대상 | 되돌림이 문서의 어디를 바꿨는지를 owner PermanentPage 와 영역(변경 요소 자체 — 표시 자리가 오버플로 자식이면 그 오버플로 자식 순번과 함께 · 실제로 바뀐 문자 범위와 그 범위에서 사라진 조각 · 페이지 본문 영역 전체)으로 기술하는 값 — 요소와 문단은 문서 전역 식별자로 대조되어, 다른 page 로 옮겨진 요소는 도착 page 의 변경이다. 표시 좌표·형상을 골라 싣지 않으며(요소는 자기 기하를 가진 채 그대로 실립니다), 착지 사각형과 강조의 표시 기하는 재계산 후 문서에 대한 해상(§23.2·§23.4)이 정한다. 정의 정본은 [Editor Spec](../editor/editor-spec.md) §10.4 이며 본 명세는 소비 계약(§23.2·§23.3)만 규정한다 | `app/src/main/java/com/starpiece/typen/domain/editor/RevealTarget.kt:RevealTarget` |
| 강조 밴드 | 되돌림 영역을 한 page 단위로 묶은 **표시 기하** 목록 — 표시 기하는 대상이 화면에 보이는 형상이며, 대상 종류에 따라 텍스트 줄·본문 영역 사각형, 획 경로, 도형, 이미지 회전 사각형(네 꼭짓점) 중 하나다(§23.4). 좌표는 page-local EMU 이고, 강조 Layer 가 §23.4 의 경로별 변환으로 화면 px 로 옮겨 채운다 | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/RevealHighlightLayer.kt:RevealHighlightBand` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/RevealBandGeometry.kt:RevealBandShape` |
| 뷰포트 앵커 | 뷰포트 중앙이 가리키던 문서 지점 — 그 페이지의 식별자 · 평탄 순번(식별자 미발견 시 폴백) · page-local EMU 점의 세 값이며 배율은 담지 않는다. 재열기 · 재생성 뷰포트 복원의 저장 단위이자 초기 배치의 목표점 입력이고, 방향 전환과 페이지 명령 뒤 화면 유지의 배치 입력이다. 정의 정본은 §24 | `app/src/main/java/com/starpiece/typen/viewport/ViewportAnchor.kt:ViewportAnchor` |
| 화면 유지 요청 | 페이지 삭제 · LAYOUT 적용이 성공한 직후 한 번, 편집 캔버스가 커서 추종 대신 명령 직전 화면 중앙 앵커(page 앵커 + 내용 앵커)를 다시 화면 중앙에 두게 하는 단발 요청 — 정의 정본은 §24.8 ([ADR-0234](../../Decisions/ADR-0234-페이지명령뒤커서보존과적용전화면중앙자리유지.md)) | `app/src/main/java/com/starpiece/typen/application/viewmodel/ViewportHoldRequest.kt:ViewportHoldRequest` |
| 내용 기준 앵커 | 화면 중앙이 가리키던 글자(문단 · offset · affinity)와 그 caret 사각형 왼쪽 위에서 화면 중앙까지의 page-local 차이 — 문서가 다시 나뉜 뒤 같은 글자의 caret 으로 재해상해 보던 글을 화면 중앙에 둔다(§24.8) | `app/src/main/java/com/starpiece/typen/viewport/ViewportHoldAnchor.kt:TextViewportAnchor` |
| 효과 없는 문서 그림 | 편집 캔버스의 지금 viewport(배율 · 위치)로 렌더 파이프라인이 다시 그린 그림 — 렌더 파이프라인이 그리는 것(용지 · 텍스트 · 손글씨 · 도형 · 이미지 · 디코딩 불가 이미지의 대체 표시)만 담고, 콘텐츠 캔버스의 형제 레이어가 그리는 화면 효과(페이지 테두리 · 선택 하이라이트 · 선택 핸들 · caret · 조합 구간 표지 · 되돌림 강조 · 배치 dim · 고스트)는 담지 않는다. 색상 팔레트 스포이드가 색을 고르는 원천이다 (§12.4) | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/DocumentColorSnapshotCapture.kt:captureDocumentColorSnapshot` |
| 문서 렌더 | 렌더 파이프라인(`renderPage` · `renderViewport`)이 그리는 것 — 문서 상태만으로 정해지는 그림이며 모든 매체(화면 · PDF · 썸네일 · 스포이드 그림)가 공유한다 (§27) | `app/src/main/java/com/starpiece/typen/core/rendering/DefaultPageRenderer.kt:DefaultPageRenderer` |
| 화면 표시 효과 | 편집 상태 · 뷰 상태가 정하는 표시 — 편집 캔버스의 형제 레이어가 렌더 파이프라인 밖에서 그리며 화면에만 나타난다 (§27) | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` |
| 페이지 chrome | 페이지를 캔버스 배경과 구분하는 테두리 — 용지 바로 바깥의 화면 1 px 띠(색 `#DDDDDD`, 그림자 없음). 화면 표시 효과이며 page chrome layer(§6.1.1)가 content Canvas 아래에 그린다 (§27) | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/PageChromeLayer.kt:PageChromeLayer` |
| 페이지 배열 축 | 편집 화면에서 page 가 이어지는 축 — 상하(`VERTICAL` — page 가 위에서 아래로)와 좌우(`HORIZONTAL` — 왼쪽에서 오른쪽으로) 둘이며, 사용자가 고르는 스크롤 방향이다. 화면 배치에만 쓰이고 page-local 좌표 · 문서 모델 · PDF · 썸네일과 무관하다 (§25). 정의 정본은 [Overview](../../Overview.md) §5.6 | `app/src/main/java/com/starpiece/typen/viewport/PageFlowAxis.kt:PageFlowAxis` |
| 주축 | 페이지 배열 축에서 page 가 누적되는 축 — 상하 모드는 Y, 좌우 모드는 X. 원점 누적 · 페이지 간격 · 컬링 · 소속 띠 판정 · 페이지 점프 · currentPage 판정이 이 축으로 이뤄진다 (§3.4 · §25). 정의 정본은 [Overview](../../Overview.md) §5.6 | `app/src/main/java/com/starpiece/typen/viewport/PageFlowAxis.kt:main` |
| 교차축 | 주축에 직교하는 축 — 상하 모드는 X, 좌우 모드는 Y. 크기가 다른 page 가 문서 교차축 최대 길이의 중심축에 가운데 정렬되고, pan 경계가 여유 중앙 수렴 규칙을 쓴다 (§3.4 · §11.9.1). 정의 정본은 [Overview](../../Overview.md) §5.6 | `app/src/main/java/com/starpiece/typen/viewport/PageFlowAxis.kt:cross` |
| 적용 축 | 편집 캔버스가 지금 렌더 · 입력 · 파생에 쓰는 축 — 호스트가 내린 유효 축과 달라지는 구간은 방향 전환 writer 가 적용 축과 변환을 함께 바꾸기 전까지뿐이다 (§25) | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` |
| 유효 축 | 문서를 여는 데 쓰는 축 — 그 문서의 문서별 값이 있으면 그것, 없으면 앱 기본값이다. 편집 진입 경로가 캔버스 합성 전에 정해 캔버스에 내린다 (정의 · 영속 정본은 [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) · [Library Spec](../library/library-spec.md), 근거 [ADR-0200](../../Decisions/ADR-0200-페이지배열축의선택과영속과전환.md)) | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` |
| fit 상자 | 초기 fit 배율 · 첫 페이지 중앙 배치의 대상 사각형 — 주축은 첫 page 의 주축 길이, 교차축은 문서 교차축 최대 길이(상하 모드: 최대 폭 × 첫 page 높이, 좌우 모드: 첫 page 폭 × 최대 높이). 누적 크기와 구분되는 1급 개념이다 (§11.9.1 · §21 ⑤) | `app/src/main/java/com/starpiece/typen/core/rendering/ViewportCalculator.kt:computeFitBoxPx` |
| pan 경계 | `constrainTransform` 이 offset 에 거는 축별 한계 — 주축은 화면 중앙의 content 좌표가 문서 주축 범위 `[0, C]` 안(`offset ∈ [−P, C − P]`), 교차축은 `s·W + 2m ≤ V` 이면 `(W − V) / 2` 수렴, 아니면 여유 `m` 만큼 넓힌 pan 밴드다 (§11.9.1) | `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:clampMainAxisOffset` · `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:clampCrossAxisOffset` |
| 교차축 여유 | pan 경계 교차축 끝단에서 문서 변과 화면 변 사이에 보이는 회색의 화면 폭 — `CROSS_AXIS_EDGE_MARGIN_FACTOR × 화면 교차축 길이`, 비율은 독립 상수 0.12 다 (§11.9.1) | `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:CROSS_AXIS_EDGE_MARGIN_FACTOR` |
| 최근접 해상 | 포인터를 가장 가까운 page 에 귀속하는 좌표 해상 — 문서 주축 범위 안(페이지 간격 포함)이면 소속 띠의 page, 밖이면 주축 부호로 첫 · 마지막 page 에 붙이고 점은 그 page 사각형으로 clamp 한다. 뷰포트 이탈 캡처와 조작 중 element 의 band 판정이 쓴다 (§11.9.2) | `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:screenPixelToNearestPageLocalEMU` |
| 방향 전환 | 유효 축이 바뀔 때 화면 중앙이 가리키던 page 위 지점을 새 배치의 화면 중앙에 두고 배율을 유지하는 단발 뷰포트 전환 — 문서 편집이 아니며 사용자 변형 래치를 세운다 (§25) | `app/src/main/java/com/starpiece/typen/core/rendering/ViewportCalculator.kt:computeAnchorCenteredTransform` |
| 추종 억제 표지 | 방향 전환 writer 가 새 축에서의 커서 추종 키를 남겨 두는 일회성 표지 — 추종 writer 가 같은 키를 관측하면 소비하고 write 하지 않는다. 전환만으로 키가 바뀌어 추종이 전환 결과를 덮는 것을 막는다 (§20.4 · §25) | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorViewportArbiter.kt:CaretFollowKey` |

---

## 20. 커서 추종 스크롤 [계약]

본 절은 텍스트 입력으로 caret 이 뷰포트 밖으로 나갔을 때 뷰포트를 **최소 이동**으로 되돌리는 계약을 규정합니다. §16 의 페이지 점프가 외부 요청 1회로 대상 page 를 주축 중앙에 놓는 단발 전환인 것과 달리, 본 계약은 caret 의 content-space 좌표 변화를 계기로 **가로 · 세로 축마다** 이탈 방향의 가장자리 정렬을 산출합니다 — 그 가장자리의 기준선은 가시 영역이 아니라 §20.6 의 여백 밴드입니다. 규칙은 두 페이지 배열 축(§25)에서 같습니다 — 상하 모드와 좌우 모드 모두 양축으로 움직입니다([ADR-0202](../../Decisions/ADR-0202-커서추종과되돌림노출의양축최소이동.md)). 두 배치의 원리 차이는 §20.3 이 규정합니다.

추종은 **뷰포트 전용 write** 입니다. 편집 명령을 신설하지 않고 dispatch 를 경유하지 않으며(§20.4), caret 기하와 목표 사각형의 좌표는 이미 존재하는 산출원을 그대로 소비합니다(§20.5).

코드 대응: `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:bringRectIntoViewOffset` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportCalculator.kt:computeBringIntoViewTransform` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt:EditorCanvas`

### 20.1 트리거 [계약]

**트리거 키**는 caret 의 page-local rect 와 content-space 위치를 결정하는 최소 3 성분입니다 — 표시 page 의 `PageId`, caret 의 page-local `RectEMU` **전체**, 그 page 원점의 **주축 성분**(content px — 상하 모드는 원점 Y, 좌우 모드는 원점 X). 키가 바뀐 프레임에만 추종이 평가되며, 키가 같은 프레임에는 평가 자체가 일어나지 않습니다. 키는 적용 축(§25)의 산출점으로 해상합니다.

- `RectEMU` 는 `left` 를 포함한 전체입니다. 같은 줄에서 글자를 이어 치면 가로 성분만 바뀌지만 그 입력도 추종의 계기입니다 — 사용자가 뷰포트를 옮긴 뒤 **첫 입력**이 즉시 추종하려면 이 변화가 관측되어야 하므로, 세로 성분만으로 키를 줄이지 않습니다.
- 원점 주축 성분은 커서 page 보다 주축으로 앞선 page 의 설정 변경처럼 page-local rect 를 바꾸지 않고 content-space rect 만 옮기는 경로를 포착합니다.

**키에 포함하지 않는 것**과 그 이유:

| 비-키 | 이유 |
|---|---|
| `TransformState` | 추종 write 자신이 재평가를 유발하는 자기 루프가 됩니다. pan / zoom / 페이지 점프 프레임이 비발화인 것도 이 배제의 귀결입니다 |
| `viewportSize` | 포함하면 리사이즈가 재평가를 일으킵니다. 측정 여부는 키가 아니라 평가 본문의 진입 조건입니다. **소프트 키보드 표출로 캔버스가 줄어드는 것도 이 리사이즈의 한 원천이며 계기가 아닙니다** — 표출 프레임은 정렬하지 않고, 다음 입력이 축소된 viewport 기준으로 정정합니다. 소프트 키보드 표출로 인한 축소는 `viewportSize` 를 줄이지만 **초기 center(fit) 의 기준 높이는 ime inset 이전 측정 높이**이므로 배율과 초기 배치는 재산출되지 않습니다 — 그 프레임에서 반응하는 것은 재-clamp 뿐이며, 사용자 변형 래치 여부와 무관하게 같습니다 ([ADR-0079](../../Decisions/ADR-0079-초기배치기준높이의IME인셋이전측정높이채택.md)) |
| `Document` 인스턴스 | 손글씨 stroke 커밋 등 caret 과 무관한 편집마다 평가가 돌아, caret 이 화면 밖일 때 캔버스가 스스로 움직입니다. 문서는 원점 산출 인자로만 소비됩니다 |
| 페이지 원점의 교차축 성분 | 교차축 성분을 키에 넣으면 다른 page 의 교차축 크기 변화(문서 교차축 최대 길이 변화)만으로 caret page 원점의 교차축 성분이 바뀌어 평가가 다시 돌고, caret 이 화면 밖이면 그 편집과 무관한 이동이 생깁니다. 그 경우의 화면은 재-clamp 의 교차축 중심축 보존(§11.9.1)이 고정합니다 ([ADR-0202](../../Decisions/ADR-0202-커서추종과되돌림노출의양축최소이동.md) 4항) |

**방향 전환 프레임 — 추종 억제 표지**: caret 이 첫 page 가 아니면 원점의 주축 성분은 축마다 다르므로(상하 모드의 원점 Y ≠ 좌우 모드의 원점 X), 방향 전환(§25)만으로 키가 바뀝니다. 그대로 두면 `InputMode.TextInput` 에서 전환 직후 추종이 발화해 caret 쪽으로 뷰포트를 옮기고, 전환의 "화면 중앙 지점 유지" 를 깨뜨립니다. 그래서 방향 전환 writer 는 새 축에서의 키를 **일회성 억제 표지**로 남기고, 추종 평가는 같은 키를 관측하면 표지를 소비하고 write 하지 않습니다. 전환으로 키가 바뀌지 않으면(caret 이 첫 page) 표지는 그 자리에서 소비되지 않고, 다음 키 변화에서 비교가 어긋나 지워지므로 다음 정당한 추종을 삼키지 않습니다. 표지의 소진 자리는 포인터 배치 마크와 같습니다(§20.4 8 항).

**제외 경로 — 포인터 배치**: 화면을 직접 찍어(탭·long-press) 커서를 놓는 경로는 추종 집합에서 제외됩니다. 찍은 지점은 이미 화면 안이고, 경계에 반쯤 걸친 줄을 찍었을 때 화면이 따라 움직이면 사용자가 찍지 않은 곳으로 화면이 튑니다 ([ADR-0071](../../Decisions/ADR-0071-커서추종스크롤의트리거범위와포인터배치제외.md)). 포인터 배치 마크는 두 배치 경로(탭의 커서 이동 dispatch · long-press 의 단어 선택 dispatch) 직후 각각 세워지고 **키가 non-null 로 관측된 프레임에서 소진**됩니다 — 소진을 그보다 앞당기면 중간 프레임의 미해상이 마크를 조용히 삼켜 포인터 배치가 뒤늦게 추종으로 새고, 뒤로 미루면 잔류 마크가 같은 커서의 정당한 후속 rect 변화(reflow·page 삽입)까지 영구 억제합니다. 탭의 마크는 그 dispatch 가 커서를 **찍은 지점에** 놓았을 때만 세워집니다 — 텍스트 미해상 tap 이 활성 선택을 Document 순서 시작점으로 접은 경우([Editor Spec](../editor/editor-spec.md) §24.5)는 착지가 찍은 지점이 아니므로 마크하지 않으며, 접기 착지가 여백 밴드 밖이면 다른 소거 조작과 같이 추종합니다. 판별은 그 dispatch 의 미해상 결과 술어를 읽습니다(dispatch 는 콜백 이전에 동기 완주합니다 — [Editor Spec](../editor/editor-spec.md) §11.6 `I-EE9`) ([ADR-0100](../../Decisions/ADR-0100-미해상tap접기착지의추종마크제외와포인터배치정의역한정.md)).

**제외 경로 — 페이지 명령 화면 유지**: 페이지 삭제 · LAYOUT 적용이 성공한 프레임의 배치는 화면 유지(§24.8)가 전담합니다 — 커서 장보다 앞선 장의 삭제 · 용지 변경이 커서 장 원점을 옮겨 키가 바뀌어도, 그 프레임은 화면 유지 요청이 미소진이라 추종이 write 하지 않습니다(§20.4 8 항 ⑩). 명령의 대상이 커서가 아니라 사이드바 하이라이트 페이지이므로([ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md)), 추종이 그 프레임을 덮으면 화면과 하이라이트(곧 다음 명령의 대상)가 커서 장으로 끌려갑니다([ADR-0234](../../Decisions/ADR-0234-페이지명령뒤커서보존과적용전화면중앙자리유지.md)). 앵커가 없는 명령(측정 전 등)은 이 제외에 들지 않고 키 변화대로 추종합니다.

**수식 편집 패널 — 열린 동안 정지 · 닫힘 전이 재평가**: 수식 편집 패널([Editor Spec](../editor/editor-spec.md) §35.7)이 열린 동안의 반영(수식 넣기 · 교체 · 전환)은 커서를 옮겨 키를 바꾸지만 추종은 write 하지 않습니다(§20.4 8 항 ⑪). 패널 카드는 열 때의 편집 위치에 고정되므로(패널이 열린 동안 편집 화면 크기도 연 순간 그대로다 — [ADR-0292](../../Decisions/ADR-0292-수식편집패널이열린동안편집화면크기를연순간그대로고정해키보드로줄지않게한다.md)), 추종이 dim 아래 문서를 스크롤하면 카드와 수식이 떨어집니다. 그래서 패널 열림 여부도 추종의 계기입니다 — 열림 → 닫힘 전이는 키가 그대로여도 평가를 한 번 돌려, 그때의 커서(새 수식 · 전환은 수식 뒤)가 viewport 밖이면 정렬합니다. 그 평가는 그 순간의 viewport 로 합니다 — 편집 화면 크기 고정이 아직 풀리지 않았으면 고정 크기라, 열 때 키보드가 없던 아래쪽 줄의 caret 은 뒤이어 뜨는 재개 키보드 뒤에 남을 수 있고 다음 입력이 줄어든 viewport 기준으로 정정합니다(§20.4 `viewportSize` 행 — 키보드 축소는 계기가 아닙니다). 닫힘 → 열림 전이의 평가는 ⑪ 이 write 없이 끝냅니다([ADR-0289](../../Decisions/ADR-0289-수식편집패널은성공한조판마다문서에반영하고패널세션을되돌리기한단위로묶는다.md)).

**억제 프레임**: 문서당 **첫 non-null 키 관측**은 평가하지 않고 다음 관측부터 활성화합니다. 로드·복구 주입·재생성(새 composition)·문서 전환 프레임의 배치 권위는 초기 배치(§16.3 3항)에 있으며, 추종이 그 프레임을 덮으면 진입 배치가 소실됩니다. **null 관측은 활성화를 소진하지 않습니다** — 문서 교체 직후의 (신문서, 구커서) 전이창이 내는 null 이 활성화를 삼키면 실제 초기 프레임이 추종 대상이 됩니다.

**모드 한정과 비대칭**: 발화는 `InputMode.TextInput` 에 한정합니다 — caret 이 그려지지 않는 비-`InputMode.TextInput`(도형 그리기 · 올가미) 모드에서 뷰포트가 움직이면 사용자에게 인과가 없는 이동이며, 그 모드에서 그리던 도형 · 올가미도 망칩니다. 반면 **caret 해상 자체는 모드와 무관하게 상시** 수행됩니다. 이 비대칭은 의도된 것입니다 — 해상을 모드로 가르면 키가 모드에 따라 `null` ↔ non-null 로 오가며 **모드 복귀 프레임 자체가 발화**하게 되어 "모드 전환은 발화 계기가 아니다" 가 깨집니다. 모드 한정의 대가(비-`InputMode.TextInput` 모드에서 커서가 화면 밖에 남는 것)는 복귀 후 첫 타건이 정정합니다.

**비발화 목록** (키가 변하지 않아 평가 자체가 없음): pan / zoom, 사이드바 페이지 점프, 커서를 옮기지 않는 페이지 네비게이션, 손글씨·도형·이미지 편집 — 이들의 **되돌림·다시 실행** 프레임에서는 §23 이 뷰포트를 배치합니다. IME 세션 **전이**([Editor Spec](../editor/editor-spec.md) §18.8)는 caret rect 를 바꾸지 않으므로 키가 변하지 않아 비발화입니다. 방향 전환은 키를 바꿀 수 있으나 위 억제 표지가 그 평가를 write 없이 끝냅니다. 페이지 삭제 · LAYOUT 적용도 키를 바꿀 수 있으나 위 화면 유지 제외가 그 프레임을 write 없이 끝냅니다. **Undo·Redo 프레임은 본 절의 대상이 아닙니다** — 그 프레임의 뷰포트 배치는 §23 의 되돌림 지점 노출이 전담하며, 복원된 caret 의 이동은 추종의 계기가 되지 않습니다(§20.4 8 항 ⑨). 세션 활성 여부는 여전히 추종의 억제 조건이 아닙니다 — caret 이 그려지지 않는 것은 렌더 게이트일 뿐이며, 세션 비활성 중의 다른 caret 이동 경로는 그대로 발화합니다.

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorViewportArbiter.kt:CaretFollowKey`

### 20.2 여백 밴드 술어 [계약]

사각형이 "안" 인지의 판정은 **축마다 여백 밴드 완전 포함**입니다 — 판정 대상은 가시 영역 자체가 아니라 그 축의 양 가장자리를 여백 `p` (§20.6) 만큼 대칭으로 들여놓은 **여백 밴드**이며, 사각형의 그 축 구간의 시작 · 끝이 **모두** 여백 밴드 안이면 그 축은 "안" 이고 한쪽이라도 벗어나면 "밖" 입니다. 가로 · 세로 두 축을 따로 판정합니다. 경계 접촉(구간 시작이 여백 밴드 시작과 정확히 같은 경우)은 "안" 입니다. caret 은 얇은 사각형이라 부분 가시로 머무는 구간이 실질적으로 없고, 가장자리에 밀착한 caret 을 "안" 으로 보면 사용자가 화면 끝에 붙은 커서로 계속 쓰게 됩니다 ([ADR-0075](../../Decisions/ADR-0075-커서추종의비율여백밴드채택과edge정렬여백항도입.md)).

가시 영역의 content 좌표는 §8.6 의 역변환 산출로만 얻으며 재유도하지 않습니다. 한 축에 대해(가로 · 세로 각각):

```
visibleStart  = screenToContent(0, 0, pivot) 의 그 축 성분
visibleLen    = visibleSize(viewportWidthPx, viewportHeightPx) 의 그 축 성분   (= 그 축 viewport 길이 / scale)
p             = factor * visibleLen                                             (= factor * 그 축 viewport 길이 / scale)
insetStart    = visibleStart + p
insetEnd      = visibleStart + visibleLen - p

그 축 안  ⇔  rectStart ≥ insetStart  ∧  rectEnd ≤ insetEnd
```

가시 구간 자신은 §8.6 역변환의 두 산출점(`screenToContent` · `visibleSize`)만으로 얻고, 여백은 그 구간을 대칭 축소하는 항으로만 들어갑니다 — `visibleStart` 산출점을 옮기지 않으므로 가시 중심은 이동하지 않습니다. 이 content 축 부등식은 구간을 정변환해 `[factor * V, (1 - factor) * V]`(V = 그 축 viewport 길이)와 비교하는 screen 축 형태와 `scale > 0` 에서 대수적으로 동일합니다 — 여백이 비율이라 screen 축에서는 배율 무관 상수 길이입니다(§20.6). 역변환 형태를 채택하는 이유는 §8.6 의 단일 산출점을 재사용해 가시 구간 산출을 두 곳에 두지 않기 위해서입니다.

술어와 산식은 **한 함수**가 함께 소유합니다 — 그 축이 "안" 이면 그 성분이 `null` 이며, 두 성분이 모두 `null` 이면 그것이 곧 "이동 불요" 신호입니다 (§20.3 no-op 3갈래의 ③).

코드 대응: `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:bringRectIntoViewOffset`

### 20.3 정렬 산식 (FOLLOW-2D) [계약]

사각형을 여백 밴드(§20.2) 안으로 들여오는 축별 offset 산식의 SSoT 는 `viewport` 모듈의 `TransformState.bringRectIntoViewOffset` 입니다. 사각형(page-local EMU)은 owner page 원점의 2D 값으로 content px 사각형이 된 뒤(§20.5) 이 함수에 들어가며, 함수는 가로 · 세로 두 축에 같은 규칙을 따로 적용해 `BringIntoViewOffset` 을 냅니다 — 축마다 옮기는지(`movesX` · `movesY`)와 정렬한 offset(`offsetX` · `offsetY`, `Px`)이며, 옮기지 않는 축의 offset 은 지금 값 그대로입니다. 한 축에 대해 `P` 는 center-pivot 모델(§8.6)의 그 축 pivot (viewport 의 그 축 중앙), `V` 는 그 축 viewport 길이, `p` 는 §20.2 의 여백 (`factor * V / scale`, §20.6) 입니다.

```
시작 쪽 이탈 (rectStart < insetStart)                       : offset = rectStart - p + P * (1 - scale) / scale
끝 쪽 이탈   (rectEnd > insetEnd)                           : offset = rectEnd + p - V / scale + P * (1 - scale) / scale
둘 다 이탈   (rectStart < insetStart 이면서 rectEnd > insetEnd) : 시작 쪽 정렬 우선
그 축 안                                                      : 옮기지 않음 (moves = false, 그 축 offset 보존)
```

시작 쪽은 위 · 왼쪽, 끝 쪽은 아래 · 오른쪽입니다. 세로 축의 사례가 `FOLLOW-Y′` 입니다 — `offsetY = bandTop - p + Py * (1 - scale) / scale`(위로 이탈) · `offsetY = bandBottom + p - viewportHeightPx / scale + Py * (1 - scale) / scale`(아래로 이탈). 식은 여백 없는 가장자리 정렬(`p = 0`)에서 `p` 만큼 안쪽으로 물러난 값이며, 구간 축소만 표현하고 `visibleStart` 산출점은 건드리지 않습니다. 「둘 다 이탈」은 구간 길이가 `(1 - 2 * factor) * visibleLen` 를 넘을 때만 성립할 수 있습니다 — 이 길이 조건은 필요조건일 뿐이며, 구간이 그보다 커도 한쪽으로만 벗어나 있으면 그쪽 갈래입니다. 이 임계는 여백만큼 좁아지지만 caret 사각형은 허용 배율 범위에서 이 임계에 닿지 않습니다.

**§16.1 과의 원리 분리**: `JUMP-MAIN` (§16.1) 은 목표점이 pivot 과 같아 pivot 항이 양변에서 약분되어 **scale 무관**입니다. `FOLLOW-2D` 의 목표점은 **여백 밴드**(§20.6)의 **가장자리**라 pivot 항이 약분되지 않습니다 — 산식은 **scale 의존**이며 (여백 `p` 자신도 `/ scale` 로 content 축에 환산됩니다), `scale = 1` 에서만 `rectStart - p` / `rectEnd + p - V` 로 단순해집니다. 두 배치는 재사용 관계가 아니라 목표점이 다른 별개 산식입니다. `scale = 1` 단독 오라클은 pivot 항을 누락한 구현도 통과시키므로, 산식의 순수 단위 검증은 배율 1·확대·축소 세 값을 함께 고정합니다 ([ADR-0072](../../Decisions/ADR-0072-커서추종의edge정렬채택과페이지점프세로중앙의원리분리.md)).

**출발점 무관성**: 정렬값에 출발 offset 이 남지 않습니다 (술어에만 쓰입니다). 같은 프레임에 다른 뷰포트 write (재-clamp·페이지 점프) 가 함께 일어나도 최종값이 writer 처리 순서와 무관하게 수렴하는 근거입니다.

**clamp 경유 불변식**: 산출 결과는 예외 없이 `constrainTransform` (§11.9.1) 을 경유합니다.

**clamp 와의 관계** (출발 transform 이 clamp 적법하고 사각형이 문서 안일 때):

- **주축** — 정렬값은 pan 경계 안에 들어 clamp 가 항등입니다. 시작 쪽 정렬 뒤의 화면 중앙은 `rectStart − p + visibleLen/2 > rectStart ≥ 0`, 끝 쪽 정렬 뒤의 화면 중앙은 `rectEnd + p − visibleLen/2 < rectEnd ≤ C` 이고(p < visibleLen/2), 출발 중앙보다 그 끝 쪽으로만 움직이므로 화면 중앙이 문서 주축 범위 `[0, C]` 를 벗어나지 않습니다. 그래서 문서 첫/끝 줄에서도 여백이 흡수되지 않고, 짧은 문서에서도 정렬값이 그대로 착지합니다.
- **교차축** — 문서가 끝단 여유까지 화면 교차축 안에 드는 배율(교차축 clamp 가 중앙 수렴 상수인 구간)에서는 문서 교차축 전체가 여백 밴드 안이라 교차축은 옮기지 않습니다(그 축 `moves` 가 false) — 정렬값을 수렴 상수가 덮는 사각지대가 없습니다. 그보다 확대하면 정렬값이 교차축 pan 밴드 안에 듭니다 — 교차축 끝단 여유(`CROSS_AXIS_EDGE_MARGIN_FACTOR`, 12%)가 여백(`FOLLOW_EDGE_INSET_FACTOR`, 4%) 이상의 화면 비율이라 문서 교차축 끝의 사각형도 여백을 남긴 채 정렬됩니다.

**단서**: 위 관계는 출발 transform 이 clamp 적법하다는 전제 위에 있습니다. 문서 축소·viewport 리사이즈 직후의 전이 프레임에서는 보유 transform 이 새 경계 밖에 있을 수 있고, 그 위의 정렬에도 clamp 가 실제로 개입합니다.

**no-op 3갈래**: ① 퇴화 viewport (미측정) ② 대상 `PageId` 미발견 (원점 산출 불가) ③ 두 축 모두 술어 "안" (§20.2). 세 갈래 모두 write 자체가 없어 clamp 경유 불변식과 무모순입니다. §16.1 의 점프는 ①② 2갈래뿐입니다 — 그쪽에는 "이미 중앙이면 건너뛴다" 갈래가 없어 no-op 이 아닌 전 경로가 예외 없이 clamp 를 지납니다. 갈래 수가 다르므로 두 산출은 대칭이 아닙니다.

**보존**: `scale` 은 출발 transform 값을 보존하고, 여백 밴드 안인 축의 offset 도 보존합니다 — 추종은 이탈한 축만 움직입니다. caret 이 교차축 크기가 다른 page 로 넘어가 교차축으로 여백 밴드를 벗어나면 교차축으로도 최소 이동합니다 — 교차축을 보존하는 페이지 점프(§16.1)와 다른 규칙입니다 ([ADR-0202](../../Decisions/ADR-0202-커서추종과되돌림노출의양축최소이동.md)).

코드 대응: `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:bringRectIntoViewOffset` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportCalculator.kt:computeBringIntoViewTransform` · `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:clampMainAxisOffset` · `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:clampCrossAxisOffset`

### 20.4 write 프로토콜 [계약]

1. **base 분기** — §16.3 3항과 같은 판정 술어(`InitialPlacementBaseDecision`)로 기준을 고릅니다 — 사용자 변형이 있었거나 초기 배치가 지금의 발화 입력으로 이미 commit 됐으면 현재 `TransformState` 를, 아니면 `computeInitialTransform` 결과(진입 뷰포트 앵커 포함)를 기준으로 삼습니다. 재산출 갈래는 초기 중앙 배치가 추종으로 소실되지 않게 하고, 현재 변환 갈래는 복원 직후 앵커 앞 페이지 구성이 바뀌어도 추종이 화면에 보이는 변환에서 최소 이동하게 합니다 ([ADR-0156](../../Decisions/ADR-0156-래치거짓구간기준변환의초기배치반영판정.md)). 재산출 갈래가 넘기는 `viewportSize` 도 §16.3 3항과 같은 ime inset 이전 측정 높이(§11.9.1)이므로, 소프트 키보드 표출 중에도 재산출 값이 초기 center write 가 commit 할 값과 같습니다.
2. **같은 base** — 여백 밴드 술어(§20.2)와 write 는 같은 base 위에서 이뤄집니다.
3. **직접 반영** — 산출 결과는 캔버스의 뷰포트 중재기가 보유한 `TransformState` 에 직접 반영되며 pan/pinch 제스처 경로를 경유하지 않습니다 (transform 소유는 계속 중재기, §12.1).
4. **즉시 대입** — 단일 프레임 즉시 대입이며 애니메이션·보간 상태를 두지 않습니다.
5. **동일값 무write·무래치** — 산출 결과가 base 와 같으면 (두 축 모두 여백 밴드 안 · pan 경계가 정렬 목표를 현재 값으로 되돌림 — 예: 교차축 중앙 수렴) write 도 래치도 하지 않습니다. 무동작 프레임에 사용자 변형 의미를 부여하면 이후 재측정 (분할 화면 진입 등) 의 초기 배치가 영구 소진됩니다.
6. **래치** — write 가 실제로 일어난 프레임에서만 초기 배치 재적용 가드를 사용자 변형과 동급으로 set 합니다 (§16.3 5항과 동형). 사용자가 뷰포트를 옮긴 뒤에도 **첫 입력이 즉시 추종**하며, 억제 상태나 억제 창을 두지 않습니다 ([ADR-0071](../../Decisions/ADR-0071-커서추종스크롤의트리거범위와포인터배치제외.md)) — 방향 전환의 억제 표지(§20.1)는 전환 프레임 한 번의 키 변화에만 걸리는 일회성 값이며 억제 창이 아닙니다.
7. **dispatch 비관여** — 추종은 `EditorCommand` 를 신설하지 않고 편집 명령 진입점을 경유하지 않습니다. 문서 모델·Undo 이력·문서 버전·자동 저장 dirty 어디에도 영향이 없습니다.
8. **무동작 규칙의 순서** — 평가 본문은 다음 11 규칙을 이 순서로 통과할 때만 write 에 도달합니다. ① 키 미해상(caret 미해상 — §20.1) ② 문서당 첫 non-null 키 관측(arming — 그 프레임의 배치 권위는 초기 배치, §20.1) ③ 포인터 배치 커서(§20.1 제외 경로) — 같은 자리에서 방향 전환 억제 표지(§20.1)가 지금 키와 같으면 write 하지 않습니다 ④ 비 `InputMode.TextInput` 모드(§20.1 모드 한정) ⑤ viewport 미측정(§20.3 no-op ①) ⑥ 산출 결과가 base 와 동일(위 5항) ⑦ 선택 활성 — 비-collapsed 선택의 `SelectionFragment` 가 비어 있지 않음(§18.1 의 `SelectionLayer` 공급원과 **같은 값**). 두 선후는 **규범**이며 재배열은 계약 위반입니다. **포인터 배치 마크와 방향 전환 억제 표지의 소진은 ① 통과 직후**입니다(둘의 관측은 ① 앞에서 함께 읽습니다) — §20.1 이 규정한 두 실패(앞당기면 중간 프레임의 미해상이 마크를 삼켜 포인터 배치가 뒤늦게 추종으로 새고, 미루면 잔류 마크가 같은 커서의 정당한 후속 rect 변화를 영구 억제)가 각각 그 앞뒤에 있습니다. **arming(②)은 ③④⑤ 세 게이트보다 앞**입니다 — 뒤로 옮기면 포인터 배치·비 `InputMode.TextInput`·미측정 프레임이 arming 을 소진하지 않아, 그 뒤에 오는 **정당한 첫 입력 프레임**이 arming 을 대신 소진하며 조용히 억제됩니다. **⑦ 은 열거의 말미**입니다 — ①~⑥ 의 선후가 규범이므로 그 사이에 끼우지 않으며, ⑥ 이 순수 산출(write 0)이라 뒤에 두어도 write 도달 여부가 달라지지 않습니다. 선택이 활성인 프레임은 caret 이 그려지지 않아 추종의 시각 목표가 없고, 그 프레임에서 정렬하면 **보이지 않는 밴드**를 향해 화면이 움직입니다. 술어는 caret 비표시 판정과 **같은 값**(선택 fragment)에서 파생합니다 — 상관이 아니라 동일이므로 한쪽만 바뀌어 어긋나지 않습니다. **⑧ 선택 드래그 진행** — 텍스트 선택 핸들 grab 또는 long-press 유지 드래그가 진행 중인 프레임([Editor Spec](../editor/editor-spec.md) §24.9)에도 write 를 건너뜁니다. 술어는 ⑦ 이 참조하는 선택 fragment 신호가 아니라 그 진행 자체를 EditorCanvas 가 hoist 한 별도 신호이며(추가 상태는 그 하나뿐, 새 판정 산식은 없습니다), 선택 양 끝이 교차해 통과하는 순간의 영-길이 selection 프레임에서 caret 이 잠깐 다시 그려지는 틈이 생겨도 그 틈을 계기로 화면이 움직이지 않도록 봉쇄합니다. **선택 드래그 중 뷰포트 이동은 본 절의 추종이 아니라 §22 의 write 입니다** — 정의역이 분리되며, 그 write 는 이 11 규칙의 어느 것도 거치지 않습니다. **⑨ Undo·Redo 프레임** — 되돌림 지점 노출 요청(§23)이 미소진인 프레임에는 write 를 건너뜁니다. 그 프레임의 배치 권위는 §23 에 있으며, 복원된 caret 밴드와 되돌림 영역 밴드가 다를 때(예: 여러 문단 범위의 되돌림) 두 경로가 같은 프레임에 서로 다른 목표로 write 하는 것을 막습니다. 두 경로가 같은 프레임에 순차로 쓰면 §20.3 출발점 무관성 때문에 **착지값은 대개 같아지지만**, 추종의 write 는 래치(위 6항)를 동반하므로 이 절의 "동일값 무write·무래치"(5항)가 §23 의 무이동 프레임에서 깨집니다 — ⑨ 는 그 깨짐을 막습니다. ⑧ 과 같은 **말미 추가**이며 ①~⑧ 의 선후는 재배열하지 않습니다. **⑩ 페이지 명령 화면 유지 프레임** — 화면 유지 요청(§24.8)이 미소진인 프레임에는 write 를 건너뜁니다. 그 프레임의 배치 권위는 화면 유지 writer 에 있으며, 명령이 커서를 옮기지 않았는데도(대상은 하이라이트 페이지) 커서 장 원점 이동으로 바뀐 키가 화면을 커서 장으로 끌고 가는 것을 막습니다([ADR-0234](../../Decisions/ADR-0234-페이지명령뒤커서보존과적용전화면중앙자리유지.md)). ⑨ 와 같은 형태(같은 처리 안 요청 읽기 · 무동작 사유 기록)의 **말미 추가**이며 ①~⑨ 의 선후는 재배열하지 않습니다. **⑪ 수식 편집 패널 열림** — 패널이 열린 프레임에는 write 를 건너뜁니다(§20.1 수식 편집 패널 항). ⑩ 과 같은 **말미 추가**이며 ①~⑩ 의 선후는 재배열하지 않습니다 — ⑥ 뒤 건너뜀은 모두 순수 산출 뒤라 자리에 따라 write 도달 여부가 달라지지 않고 기록되는 무동작 사유만 다릅니다.

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorViewportArbiter.kt:InitialPlacementBaseDecision`(1 항 판정 술어) · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/EditorInputLayer.kt:EditorInputLayer`(⑧ 신호원 — `onSelectionDragActiveChanged`)

### 20.5 좌표 원천 [계약]

| 항 | 산출원 | 규약 |
|---|---|---|
| caret 사각형 (owner page-local EMU) | `LayoutEngine.resolveCaretPosition` | 화면 합성층이 조립한 `LayoutEngine` 인스턴스가 공급원입니다 — §18.1 의 caret 렌더와 **같은 산출원**이며, 편집 엔진이 보유한 인스턴스는 이 경로의 공급원이 아닙니다 |
| 목표 사각형의 원점 (content px 2D) | 적용 축 산출점의 `InputCoordinateResolver.pageOriginContentPx` | 비가시 page 에도 유효한 누적 산출입니다 — 가시 한정 `PageViewport` 조회 금지 (§18.1 과 동일 규약). 사각형의 네 변에 원점의 두 성분을 더합니다. 트리거 키(§20.1)에는 주축 성분만 싣습니다 |
| EMU → pixel 환산 | 호출 인자 `dpi` 단일 권위 | 사각형 환산과 page 치수 환산이 같은 인자 하나에서 파생합니다 |

**등가의 구조 보장**: 추종 목표의 원점 (`InputCoordinateResolver.pageOriginContentPx`) 과 caret 표시의 원점 (`PageViewport.pageOriginContentPx`) 은 같은 축 인스턴스의 `ViewportManagerImpl` 안 **같은 원점 순회**가 같은 가산 순서로 산출한 값입니다 (§3.4·§11.9.4) — 두 값의 등가는 규약이 아니라 구조로 성립하며, 등가 가드는 이 공유 구조를 정확 등식으로 봉인합니다. 원점을 누적하는 루프가 둘로 갈리면 등가가 깨지고, 추종은 caret 이 실제로 그려지는 위치와 다른 사각형을 화면 안으로 들여옵니다.

코드 대응: `app/src/main/java/com/starpiece/typen/document/LayoutEngine.kt:resolveCaretPosition` · `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:pageOriginContentPx` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportManager.kt:getPageViewports`

### 20.6 가장자리 여백 [계약]

여백 밴드(§20.2)를 만드는 들여놓기 양 `p` 의 SSoT 는 domain 계층의 상수 `TransformState.FOLLOW_EDGE_INSET_FACTOR` 하나입니다. 값은 `0.04` 이며 각 축의 양 끝 **대칭 단일값**이자 두 축 공통입니다 — 방향별·축별 값을 두지 않습니다. 비율의 **분모는 그 축의 viewport 길이**입니다 — 가로 여백은 viewport 폭의, 세로 여백은 viewport 높이의 비율이므로, viewport 가 정사각이 아니면 두 여백의 화면 px 폭은 다릅니다.

```
p_content = factor * (그 축 viewport 길이) / scale      (content 축 — 술어·정렬이 쓰는 값)
p_screen  = factor * (그 축 viewport 길이)              (screen 축 — scale 무관)
```

여백을 **비율**로 두는 귀결이 이 두 식의 일치입니다 — "viewport 길이의 4%" 와 "가시 content 길이의 4%" 가 같은 양을 가리켜 단위 모호성이 없고, 확대·축소해도 화면에서 보이는 여백 폭이 같습니다 ([ADR-0075](../../Decisions/ADR-0075-커서추종의비율여백밴드채택과edge정렬여백항도입.md)).

**유효 범위**: `0 ≤ factor < 0.5` 입니다. 범위를 벗어나면(음수이거나 `0.5` 이상) 산출 함수가 인자 계약으로 거부합니다 — `0.5` 이상은 여백 밴드가 공집합이 되고, 음수는 밴드를 가시 영역 밖으로 넓힙니다. `0f` 은 여백 없는 가장자리 정렬이며, 그때 술어·정렬의 경계는 가시 영역 자체가 됩니다.

**조정 규약**: 값 조정은 코드 상수 1곳에서 이뤄지며, 본 절의 값 서술은 그 상수의 현행 값을 미러합니다 — 조정 시 함께 갱신합니다. 소비자는 `TransformState.bringRectIntoViewOffset` 의 기본 인자로 상수를 받으며 사본을 두지 않습니다 — 호출측(§11.9.1 `computeBringIntoViewTransform`)은 여백 값을 알지도, 전달하지도 않습니다. 값이 같은 pan 경계 교차축 여유 비율(`CROSS_AXIS_EDGE_MARGIN_FACTOR`, §11.9.1)과는 개념이 달라(inset 대 끝단 회색) 상수를 공유하지 않습니다.

**분모의 소프트 키보드 반영**: 세로 비율의 분모는 캔버스 **측정 높이**이며, 소프트 키보드 표출로 축소된 높이가 그대로 들어갑니다(§20.1). 여백과 가림은 별개 개념입니다 — 가려지는 영역은 viewport 축소로 다루고(캔버스 자체가 그만큼 작아집니다), 여백은 그 축소된 viewport 안에서 다시 비율로 잡습니다.

**clamp 와의 관계**: 여백은 pan 경계를 넓히지 않습니다. 주축 pan 경계는 화면 중앙까지의 여유를 가지므로 문서 첫/끝 줄에서도 여백이 흡수되지 않고, 교차축 끝단 여유는 여백 이상의 화면 비율이라 문서 교차축 끝의 사각형도 여백을 남깁니다(§20.3 "clamp 와의 관계").

코드 대응: `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:FOLLOW_EDGE_INSET_FACTOR` · `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:bringRectIntoViewOffset`

---

## 21. 페이지 extent 와 페이지별 레이아웃 [계약]

본 절은 page 표면 extent 의 정의와, page 마다 용지·여백이 다른 문서의 배치 규약을 규정합니다. 배치 규약은 페이지 배열 축(§25)의 주축 · 교차축 역할로 서술합니다 — 상하 모드는 주축 = 세로 · 교차축 = 가로, 좌우 모드는 그 거울입니다.

**① extent 단일 정의** — page 표면의 extent 는 `PageSettings.pageSize` 가 보유한 **실효 치수** 하나입니다. Screen·PDF·Thumbnail 전 매체가 같은 값을 소비하며(§3.3·§6.2·§6.3), 방향은 모델이 보유하는 개념이 아니라 치수의 대소에서 파생되는 술어(`PageSize.isWide`)입니다 — 정사각(width == height)은 wide 가 아닙니다. 용지 방향(가로 · 세로 용지)은 page 의 치수이고, 페이지 배열 축(상하 · 좌우)은 화면에서 page 를 잇는 방향이라 서로 무관합니다.

**② 페이지별 상이 설정** — `pageSize` 와 `margins` 는 page 마다 다를 수 있습니다. 설정 보유의 단위는 PermanentPage 이며, 오버플로 자식 EphemeralPage 는 부모 설정의 사본을 갖습니다 (Domain Model 의 I-EP2). 따라서 한 문서 안에 폭·높이가 다른 page 가 혼재할 수 있고, 렌더·PDF·좌표 변환은 언제나 **그 page 자신의** `pageSettings` 를 읽습니다.

**③ 주축 배치** — page 는 content px 공간에서 각자 주축 길이만큼 순차 누적되고, 이웃한 page 사이에는 페이지 간격(§3.4 — 문서 길이 1.5 mm 의 content px 환산)이 들어갑니다 (§3.4 의 페이지 원점 주축 성분). 상하 모드는 높이를 세로로, 좌우 모드는 폭을 가로로 누적하며, 총 길이(주축 누적 길이 = page 주축 길이 합 + 간격 × (page 수 − 1))는 상하 모드 `computeCumulativeContentHeightPx` · 좌우 모드 `computeCumulativeContentWidthPx` 입니다 (§11.9.1).

**④ 교차축 배치** — page 는 문서 교차축 최대 길이의 중심축에 중앙 정렬됩니다 (§3.4). content 좌표 공간의 교차축 크기(원값)는 전 page 의 **교차축 max** L 이며 (상하 모드 = max 폭 W, `computeCumulativeContentWidthPx` · 좌우 모드 = max 높이 H, `computeCumulativeContentHeightPx`), 원점 교차축 성분은 `(L − l) / 2` 입니다 — max page 는 `0`, 그보다 작은 page 는 양쪽에 같은 크기의 빈 여백을 남깁니다. 교차축 길이가 모두 같은 문서는 전 page 의 원점 교차축 성분이 정확히 `0` 입니다. 이 교차축 원점은 Screen 매체의 배치이며, PDF·Thumbnail 은 page 별 표면이라 원점 항이 없습니다 (§6.2·§6.3). 편집(용지·방향 변경 · page 삭제 · Undo/Redo)으로 L 이 바뀌면 다른 page 들의 원점 교차축 성분도 함께 움직이며, 사용자가 확대·이동한 화면의 교차축 고정은 §11.9.1 재-clamp 의 중심축 보존 보정이 맡습니다. 페이지 점프는 교차축 크기가 다른 page 로 옮겨 가도 교차축 위치를 보존하고(§16.1), 커서 추종 · 되돌림 노출은 대상이 교차축으로 여백 밴드를 벗어날 때만 교차축으로도 최소 이동합니다 (§20.3 · §23.3).

**⑤ 초기 fit** — 문서를 여는 시점의 초기 배치는 fit 상자(§11.9.1 `computeFitBoxPx`)를 씁니다 — 교차축 입력에 전 page 의 교차축 max 를, 주축 입력에 첫 page 의 주축 길이를 씁니다(상하 모드: 폭 = max 폭 · 높이 = 첫 page 높이, 좌우 모드: 폭 = 첫 page 폭 · 높이 = max 높이). 배율은 문서 전역 단일값이며 page 별 재-fit 은 없습니다 — 교차축 입력이 max 라 가장 큰 page 도 교차축으로는 viewport 안에 들어오지만, 주축 입력이 첫 page 라 주축으로 더 긴 뒤쪽 page 는 초기 배치에서 주축으로 다 보이지 않습니다. 교차축이 잘리는 경우는 `TransformState.MIN_SCALE` (0.25) 하한에 걸려 fit 배율을 더 낮추지 못하는 극단 문서뿐입니다. 목표점은 fit 상자 중앙(= 첫 page 중앙)이며, 주축 pan 경계는 화면 중앙이 문서 안이면 옮기지 않으므로 첫 page 가 주축으로도 화면 가운데에 놓입니다.

**⑥ 실노드 측정 앵커** — content-anchored 노드(content origin 앵커)의 치수는 누적 크기 원값(상하 모드: max 폭 × (높이 합 + 간격 합), 좌우 모드: (폭 합 + 간격 합) × max 높이 — 간격 합 = 간격 × (page 수 − 1))을 **⑧ 의 예산으로 절사한 값**입니다 — 예산 미만이면 원값 그대로이고, 그 치수가 적용 페이지 배열 축을 드러냅니다. 그 안의 **fit 상자 앵커**(`EditorCanvasTestTags.FIRST_PAGE_ANCHOR`)는 content origin 에서 fit 상자(⑤)를 잽니다. 두 앵커의 좌상단(content origin)은 **콘텐츠 띠의 좌상단** — 첫 page 의 주축 시작 · 교차축 max page 의 교차축 시작 — 입니다. 첫 page 가 교차축 max page 이면 fit 상자 앵커의 좌상단이 곧 첫 page 의 화면 좌상단이지만, 첫 page 가 교차축으로 더 작으면 그 page 자신의 교차축 시작은 앵커에서 원점 교차축 성분만큼 안쪽입니다 — 이 앵커는 첫 page 의 교차축 위치가 아니라 콘텐츠 띠의 좌상단과 fit 상자를 잽니다. fit 상자 앵커의 치수도 같은 절사를 받으므로, 예산 발동 구간에서 그 의미는 축마다 `min(fit 상자 길이, 예산)` 입니다.

**⑦ 위임** — 페이지 설정의 승계(새 page 삽입)와 Editor 페이지 패널의 표시 규약은 [Editor Spec](../editor/editor-spec.md) §26 이 소유합니다. 본 절은 렌더·뷰포트 측 귀결만 규정합니다. 좌측 페이지 패널은 페이지 배열 축과 무관하게 세로 목록입니다.

**⑧ 노드 extent 예산** — 콘텐츠 캔버스 노드(padded inner Box · page chrome layer · content Canvas · content-anchored sub-Box · fit 상자 앵커)에 바인딩하는 px 치수는 축쌍 무관 균일 예산 **32,766 px** 로 절사합니다. 예산은 Compose `Constraints` 의 비트 패킹 한계(두 축 비트 합 ≤ 31, 15 + 15)에서 유도한 플랫폼 상수이며 presentation 이 소유하고, `TransformState.graphicsLayerSpec` 에는 인자로 주입됩니다 — 변환 layer pivot 은 layer-local px 라 절사와 무관하므로 정변환 모델(§8.6)은 불변입니다. 절사는 **노드 치수에만** 적용됩니다: ③ 의 주축 누적·④ 의 교차축 max 원값은 좌표 변환·pan 경계·hit-test·컬링이 그대로 소비하며, 예산을 넘는 구간의 page 도 그려지고 입력이 닿습니다(래스터 가시성의 실측 근거는 [ADR-0099](../../Decisions/ADR-0099-콘텐츠캔버스노드extent예산절사채택.md) Consequences 가 소유합니다) — 합성층의 viewport clip 소유자는 §3.4 와 [ADR-0026](../../Decisions/ADR-0026-캔버스콘텐츠의viewport경계클리핑소유.md) 이 규정하는 outer Box `clipToBounds()` 하나뿐이고 노드 치수는 래스터 절단면이 아니기 때문입니다(합성 구조는 §6.1.1 참조). page 수에 따라 주축 누적이 예산을 넘는 축은 상하 모드에서는 세로, 좌우 모드에서는 가로입니다(주축 누적은 페이지 간격 × (page 수 − 1) 만큼 page 길이 합보다 깁니다) — 좌우 모드에서는 노드 **폭**이 절사되는 구간이 생기며, 절사가 노드 치수에만 걸리고 원값은 그대로라는 규칙은 축과 무관하게 같습니다. 페이지 수에 상한을 두지 않는 [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §3.4 의 규정과도 양립합니다 — 절사는 노드 치수만 다루므로 페이지 수에도, page 표면 extent(①)에도 상한을 두지 않습니다.

**⑨ 화면 입력 상한과 예산의 접점** — 페이지 설정 화면의 용지 치수 입력 범위(100mm ~ 1,500mm, 소유는 [Editor Spec](../editor/editor-spec.md) §26.4)의 상한 1,500mm 는 화면 조작만으로 **⑧ 절사가 발동하는 구성**을 만듭니다. 발동 조건은 두 축으로 갈립니다. ⒜ **원 px 축은 원칙적으로 무발동**입니다 — 한 변 1,500mm 의 content px 는 `54,000,000 / 914,400 × dpi ≈ 59.06 × dpi` 이며(예: 280dpi 에서 약 16,535 px), 이 원값이 예산 32,766 px 를 넘는 것은 `dpi ≥ 554.9`(density ≥ 3.468) 기기뿐입니다. ⒝ **발동은 padded 축에서 배율과 무관하게 일어납니다** — `TransformState.graphicsLayerSpec` 의 padded 치수는 `cumulative + 2 × 여백`(여백 = `ceil(viewport / MIN_SCALE)` — viewport 의 4배, 배율 무관)이라 원 px 가 예산 아래여도 합이 예산을 넘습니다(세로 viewport 1,683 px 면 누적 높이 약 19,300 px 부터). viewport 폭이 높이보다 크면 가로 축이 더 이르게 발동합니다 — 폭 2,330 px 면 가로 누적 약 14,100 px 부터이고, 가로 누적은 좌우 넘김이면 폭의 합 · 상하 넘김이면 최대 폭이라 폭 넓은 용지 한 장으로도 넘습니다(이 viewport 폭에서 폭 1,500 mm 용지는 화면 밀도 약 240 dpi 이상 기기면 한 장으로 넘는다). 절사의 성질은 ⑧ 그대로입니다 — 노드 치수만 절사되고 좌표 변환·pan 경계·hit-test·컬링은 원값을 소비하며, 변환 layer pivot 이 layer-local px 라 정변환 모델(§8.6)은 불변입니다. 여백을 배율과 무관하게 두는 대가로 이 발동 조건을 수용합니다([ADR-0250](../../Decisions/ADR-0250-편집화면변환노드의여백은viewport를최소배율로나눈값으로배율과무관하게둔다.md)). 화면 입력 범위는 화면 강제일 뿐 모델·로드 경로는 강제하지 않으므로(범위 밖 치수의 문서는 보정 없이 열린다) ⑧ 의 "page 표면 extent 에 상한을 두지 않는다" 는 그대로이며, 범위 수치와 화면 강제 / 모델 무강제 비대칭의 근거는 [ADR-0103](../../Decisions/ADR-0103-용지치수범위재설정과프리셋적용값사전고지.md) 이 소유합니다.

코드 대응: `app/src/main/java/com/starpiece/typen/core/rendering/ViewportManager.kt:computeCumulativeContentWidthPx` · `:computeCumulativeContentHeightPx` · `:computeFitBoxPx` · `:computeInitialTransform` · `:pageOriginContentPx` · `app/src/main/java/com/starpiece/typen/core/rendering/PageGap.kt:contentPx` · `app/src/main/java/com/starpiece/typen/core/rendering/RenderingPipelineImpl.kt:renderViewport` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt:EditorCanvasTestTags` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/ContentCanvasNodeExtentBudget.kt:ContentCanvasNodeExtentBudget` · `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:graphicsLayerSpec`

---

## 22. 텍스트 선택 드래그의 가장자리 자동 스크롤 [계약]

본 절은 텍스트 선택 핸들 드래그·long-press 유지 드래그([Editor Spec](../editor/editor-spec.md) §24.9) 진행 중 포인터가 뷰포트 가장자리에 다가가면, 정지한 손가락에서도 뷰포트를 계속 흐르게 하는 write 를 규정합니다. §20 의 커서 추종과는 트리거·목적이 다른 별개의 write 경로입니다 — 두 절은 정의역이 분리되며 서로를 대체하지 않습니다.

**write 경로 — 제스처 경로의 공용 helper 재사용**: 입력 어댑터의 텍스트 처리기가 산출한 pan 을 `InputViewportWriter.apply`(내부적으로 `viewportCascade` → `ViewportCalculator.constrainTransform` → `onViewportTransform`)에 실어 적용합니다 — pan/pinch 사용자 제스처와 같은 write 경로를 공유하며, 별도 write 채널을 신설하지 않습니다. `TransformState` 를 이 경로가 직접 대입하는 지점은 없습니다.

**밴드·속도**: 가장자리 밴드 폭은 48 dp — 뷰포트 각 가장자리로부터 이 폭 안으로 포인터가 들어오면 자동 스크롤이 무장합니다. 속도는 **dp/s** 로 정의되며, 밴드 진입 직후(침투 깊이 0)의 300 dp/s 에서 뷰포트 경계에 닿았을 때(침투 깊이 1)의 1,500 dp/s 까지 선형 보간합니다. 침투 깊이는 두 축을 각각 판정해 더 깊이 침투한 축의 값을 취합니다(모서리에서는 더 깊은 쪽이 이깁니다).

**Δt 적분**: 한 스텝의 이동 거리는 `speed(px/s) × clamp(Δt, 0, 32ms) / 1000` 입니다. `Δt` 는 이번 프레임의 시각과 직전 스텝 시각의 차이며, 프레임의 시각은 실 포인터 이동 프레임에서는 이벤트의 `uptimeMillis`, tick 프레임에서는 **어댑터에 주입된 시계의 실 시각**입니다. 두 시각은 같은 시각축(포인터 이벤트 시각축)이어야 하며 — 프로덕션은 `SystemClock.uptimeMillis`(`MotionEvent.eventTime` 의 축), Compose 테스트 하네스는 `mainClock.currentTime` 을 provide 합니다 — 한 타이머에 이어 적분되므로 실 이동 이벤트의 시각과 tick 의 시각이 다른 축으로 섞이지 않습니다. 트리거(실 이동인지 tick 인지)와 무관하게 경과 시간으로 적분하므로 초당 이동량이 트리거 빈도(터치 샘플링 주기·tick 발화 주기)에 의존하지 않고, tick 이 타임아웃보다 늦게 깨어나면 그 실 경과가 그대로 스텝에 실립니다. 상한 32 ms 클램프는 긴 정지·GC 뒤의 늦은 tick·이벤트가 한 스텝에 큰 점프를 만드는 것을 막으며, 상한을 넘은 경과는 다음 스텝으로 이월하지 않습니다. 시계는 입력 어댑터가 기본값 없는 인자로 받습니다 — 배선 누락이 조용한 축 불일치로 남지 않고 컴파일에서 드러납니다.

**tick 연속 — 정지 손가락에서도 진행**: 어댑터는 펌프 루프 상단에서 실 포인터 이벤트를 8 ms 타임아웃으로 race 시키고, 그 시간 안에 오지 않으면 직전 포인터 위치로 합성한 이동 이벤트를 판정 엔진에 재주입합니다 — 엔진은 이 합성 이벤트도 실 이벤트와 똑같이 분류해 선택 확장 액션을 산출합니다. 이 8 ms 는 **웨이크업 상한**이지 tick 프레임의 Δt 가 아닙니다(Δt 는 위 "Δt 적분" 의 주입 시계 실 경과). 타임아웃은 한 프레임(120 Hz 8.3 ms) 이하로 둡니다. 실 발화 주기는 타임아웃 값에 코루틴 재개 지연(프레임 작업 뒤로 밀리는 시간)이 더해져 명목보다 길지만, Δt 가 실 경과이므로 그 지연은 초당 이동량을 깎지 않고 한 스텝의 크기(상한 32 ms 분)에만 반영됩니다. 실 주기가 프레임 주기보다 길어 프레임당 선택 확장 명령은 하나이며, 타임아웃 값을 키우는 것은 프레임 비용을 줄이지 않고 화면 갱신 빈도만 낮춥니다. 판정 엔진 자신은 시간도 tick 도 모릅니다(순수 함수 경계 유지) — tick 합성과 시간 계측은 전부 어댑터의 책임입니다.

**armed-by-exit**: 포인터가 밴드 밖으로 나가면 armed 플래그를 세우고 스텝 타이머를 리셋합니다. armed 상태에서 밴드 안으로 다시 들어온 첫 프레임은 타이머만 기동할 뿐 스텝은 0 입니다 — 그 다음 프레임(또는 tick)부터 Δt 적분이 시작됩니다. 밴드 안에서 곧바로 grab 이 성립한 경우(진입 exit 를 겪지 않고 이미 밴드 안)는 자동 스크롤을 시작하지 않습니다 — 핸들을 가장자리 가까이에 두고 조용히 잡는 조작이 뜻하지 않은 스크롤을 일으키지 않습니다.

**무write 판정**: 산출된 pan 을 적용한 결과가 clamp 를 거친 뒤에도 출발 transform 과 같으면(문서 끝에 닿아 더 나아가지 못하는 경우 등) write 도 콜백 호출도 생략합니다 — 래치·recomposition 을 만들지 않습니다.

**양축**: 가로·세로 모두 밴드 판정 대상입니다. fit 배율에서는 교차축(상하 모드는 가로, 좌우 모드는 세로) pan 이 `constrainTransform` 의 교차축 중앙 수렴 상수(§11.9.1)에 흡수되어 자연히 무동작이 될 수 있으나, 이는 clamp 의 귀결일 뿐 이 절이 한 축을 별도로 억제하는 규칙을 두지는 않습니다.

**스코프**: 텍스트 선택 드래그 진행 상태 한정입니다 — element 드래그·손글씨 스트로크·1-finger pan/2-finger pinch 제스처에는 이 자동 스크롤이 적용되지 않습니다.

**tick 마다 선택 재dispatch**: 가장자리 스크롤이 화면을 흘리는 동안에도 선택 확장 목표 좌표(잡기 오프셋 보상 후 page-local EMU 로 역변환한 값)는 매 프레임(또는 tick)마다 다시 계산해 재dispatch 합니다 — 정지한 손가락이 tick 만으로 스크롤 중이어도 화면이 흐르는 동안 목표점의 문서 좌표가 함께 바뀌므로, 재dispatch 없이는 하이라이트가 스크롤을 따라가지 못합니다.

**조정 규약**: 밴드 폭·속도·tick 웨이크업 상한·Δt 상한의 값 조정은 코드 상수 하나에서 이뤄지며, 본 절의 수치 서술은 그 상수의 현행 값을 미러합니다(§20.6 여백 상수와 같은 조정 규약) — 조정 시 함께 갱신합니다.

**§20 과의 정의역 분리**: [Editor Spec](../editor/editor-spec.md) §24.4 표출 게이트 8 항과 본 문서 §20.4 8 항이 규정하듯, 선택 드래그 진행 프레임은 §20 커서 추종의 write 후보에서 제외됩니다. 그 역도 성립합니다 — **포인터 체류를 계기로 제스처 경로가 쓰는 본 절의 write 는 §20 의 추종이 아닙니다.** 커서 추종 결정군([ADR-0071](../../Decisions/ADR-0071-커서추종스크롤의트리거범위와포인터배치제외.md)·[ADR-0072](../../Decisions/ADR-0072-커서추종의edge정렬채택과페이지점프세로중앙의원리분리.md)·[ADR-0075](../../Decisions/ADR-0075-커서추종의비율여백밴드채택과edge정렬여백항도입.md))는 caret 좌표 변화를 트리거로 삼는 정의와 직교하는 축이라 이 write 경로를 대체하지 않으며, 판정 엔진의 의도 산출 밖에서 어댑터가 직접 여는 유일한 뷰포트 write 경로라는 점에서, 판정 엔진을 시간·Android 비의존 순수 함수로 유지하는 원칙([ADR-0014](../../Decisions/ADR-0014-제스처엔진presentation귀속.md))의 명시된 예외입니다.

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/TextSelectionEdgeScroll.kt:TextSelectionEdgeScroll` · `:edgeVector` · `:speedPxPerSec` · `:edgeStepPx` · `:edgePanDelta` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/UptimeClock.kt:LocalUptimeClock` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/GesturePump.kt:edgeTickPointer` · `:pumpLoop` · `:classifyGestureEvent` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/TextInputHandler.kt:dragTo` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/InputViewportWriter.kt:InputViewportWriter` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportCalculator.kt:constrainTransform`

관련 ADR: [ADR-0117](../../Decisions/ADR-0117-텍스트선택드래그의뷰포트가장자리자동스크롤과커서추종정의역분리.md)(주 소유) · [ADR-0120](../../Decisions/ADR-0120-가장자리자동스크롤tick의시각을주입시계의실경과로.md)(tick 프레임의 Δt 시각 — 주입 시계의 실 경과) · [ADR-0071](../../Decisions/ADR-0071-커서추종스크롤의트리거범위와포인터배치제외.md) · [ADR-0072](../../Decisions/ADR-0072-커서추종의edge정렬채택과페이지점프세로중앙의원리분리.md) · [ADR-0075](../../Decisions/ADR-0075-커서추종의비율여백밴드채택과edge정렬여백항도입.md)(관련, 무대체)(§17).

---

## 23. 되돌림 지점 노출 (Undo/Redo) [계약]

본 절은 Undo·Redo 가 복원한 지점을 뷰포트 안으로 들여오고 그 변경 영역을 일시 강조하는 계약을 규정합니다. §20 의 커서 추종·§22 의 선택 드래그 가장자리 자동 스크롤에 이은 **셋째 뷰포트 write 경로**이며, 세 경로는 정의역이 분리됩니다(§23.6).

노출은 **뷰포트 전용 write 와 합성층 오버레이 렌더**로 이뤄집니다 — 편집 명령을 신설하지 않고 dispatch 를 경유하지 않으며(§20.4 7항과 같은 성질), 배치 술어·산식은 §20.2·§20.3 을 그대로 재사용합니다(§23.3).

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/RevealGeometryResolver.kt:resolveRevealGeometry` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportCalculator.kt:computeBringIntoViewTransform`

관련 ADR: [ADR-0129](../../Decisions/ADR-0129-되돌림지점의산출권위를복원전후문서identitydiff로.md)(대상 산출 권위 — 주 소유) · [ADR-0130](../../Decisions/ADR-0130-UndoRedo프레임의뷰포트배치소유를커서추종에서되돌림노출로이전.md)(Undo·Redo 프레임의 배치 소유 이전과 산식 재사용) · [ADR-0131](../../Decisions/ADR-0131-되돌림강조의채움페이드형상과시간축Layer소유.md)(강조의 채움 형상·색 역할·시간 축 소유) · [ADR-0132](../../Decisions/ADR-0132-overlay겹침순서의겹침층모델과구문서reader관용정규화.md)(합성 순서 갈래 — 대조 항목 확장) · [ADR-0138](../../Decisions/ADR-0138-0자되돌림대상의측정폭caret줄밴드와미해상침묵.md)(0 자 텍스트 대상의 밴드 폭·자리와 미해상 침묵) · [ADR-0139](../../Decisions/ADR-0139-되돌림강조형상의element종류별정책과표시기하합성층소유.md)(강조 형상의 종류별 정책과 표시 기하의 합성층 소유) · [ADR-0140](../../Decisions/ADR-0140-텍스트되돌림대상의실제로바뀐문자범위하나와사라진조각.md)(텍스트 대상의 입도 — 실제로 바뀐 문자 범위 하나와 사라진 조각) · [ADR-0141](../../Decisions/ADR-0141-도형renderer의선폭여유입력과강조의원본기하유지.md)(도형 강조의 선 폭 여유 입력) · [ADR-0142](../../Decisions/ADR-0142-되돌림대상의문서전역식별과비구조항목의요소우선.md)(대상 선택의 문서 전역 식별과 page 신설·삭제가 없는 항목의 요소 우선) · [ADR-0164](../../Decisions/ADR-0164-페이지설정변경항목의되돌림대상페이지전체우선.md)(페이지 설정 변경 항목의 페이지 전체 우선)(§17).

### 23.1 트리거·채널 [계약]

**계기는 Undo·Redo dispatch 의 결과**입니다 — 포인터·키 이벤트 자체가 아니며, caret 좌표의 변화도 아닙니다(§20 의 트리거와 다른 축입니다). 되돌림을 일으킨 표면(하드웨어 Ctrl+Z·AppBar 버튼)은 계기를 가르지 않습니다. 복원이 문서를 실제로 바꾸지 않았으면 계기가 서지 않습니다(§23.2 공집합).

**채널은 단발 요청**이며 §16.3 페이지 점프 채널과 같은 요청–소비–clear 프로토콜을 씁니다 — 소비 지점이 배치·강조를 마치면 요청을 즉시 clear 하고, clear 되지 않은 요청은 다음 프레임에 재평가됩니다(§23.5).

**요청에는 연속 번호가 실립니다.** 대상 기술만으로는 같은 값의 연속 요청이 구별되지 않아, 값 동치로 conflate 하는 채널·effect 키가 둘째 요청을 삼킵니다 — 같은 도형을 두 번 옮긴 것을 두 번 되돌리면 대상 rect 가 같습니다. 연속 번호는 그 삼킴을 막아 **매 되돌림이 다시 발화**하게 하며, §23.4 취소·교체 규약의 전제입니다.

문서를 전환하면 미소진 요청은 폐기됩니다 — 구 문서의 대상이 새 문서의 좌표로 새지 않습니다.

코드 대응: `app/src/main/java/com/starpiece/typen/application/viewmodel/RevealRequest.kt:RevealRequest` · `app/src/main/java/com/starpiece/typen/application/viewmodel/EditorViewModel.kt:revealRequest` · `:onRevealHandled`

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
- **대상은 좌표를 고르지 않습니다** — 요소의 `bounds` 는 변환 이전 기준 사각형이며(이동·회전·스케일은 `bounds` 를 바꾸지 않고 요소의 변환에 누적됩니다) 화면에 보이는 자리가 아닙니다. 대상은 무엇이 바뀌었는지(요소 · 오버플로 자식 순번 · 문자 범위 · 사라진 조각)만 운반하고, 자리와 형상은 재계산 후 문서에 대한 해상이 정합니다. 착지(§23.3)는 사각형 하나를 받습니다 — overlay 대상은 요소마다의 **표시 외접 사각형**(`bounds` 네 꼭짓점에 변환을 적용한 점들의 축 정렬 외접 사각형, [Domain Model Spec](../domain-model/domain-model-spec.md) §3.9)의 합집합, 문자 범위는 첫 표시 page 의 줄 사각형 합집합(문자 0 개로 접히면 §23.5 의 caret 줄 밴드), 페이지 전체는 본문 영역입니다. 강조(§23.4)는 대상 종류별 표시 형상을 씁니다.
- **래퍼만 다르면 건너뜁니다** — page 인스턴스가 새 것이어도 overlay·flow·pageSettings 가 모두 같으면 대상이 아닙니다. 복원 경로의 전체 재계산과 일반 편집의 국소 reflow 가 서로 다른 재계산 세대를 남기므로, 이 규칙이 없으면 바뀌지 않은 page 가 거짓 대상이 됩니다.
- **영역이 정의되지 않는 대상은 대상 page 의 본문 영역 전체**입니다 — page 신설·삭제와 페이지 설정 변경, 그리고 흐름이 바뀐 page 에서 다른 page 로부터 옮겨 온 문단을 빼면 복원 후 문단이 하나도 남지 않는 경우가 이 갈래입니다.
- **대상은 하나**입니다 — 화면은 하나이므로 한 항목이 여러 page 를 바꿔도 하나만 냅니다. page 신설·삭제가 없는 항목에서는 페이지 설정 변경 → 요소 변경 → 텍스트 변경 순으로 먼저 대상이 되고(오버플로 page 위 첫 요소가 부모 page 의 흐름을 잘라 격상하는 항목처럼, 앞 page 에 텍스트 변경이 남아 있어도 뒤 page 의 요소가 대상일 수 있습니다), 그 밖에는 문서 순서 첫 대상입니다. 문자 범위는 한 page 의 흐름 안에서만 좁히므로, 여러 PermanentPage 의 흐름을 함께 바꾼 항목은 문서 순서 첫 page 의 범위만 강조됩니다.
- **공집합은 no-op** 입니다 — 문서가 실제로 달라지지 않은 복원(격상 실패 entry 등)과, 다른 변경 없이 내용이 같은 텍스트만 되돌린 복원은 요청을 만들지 않습니다.

**조합 취소(IME composing cancel)의 복원은 본 절의 계기가 아닙니다** — 같은 복원 형태(snapshot 복원 + 전체 재계산 + 성공 반환)를 쓰지만 다른 사건이며, 그 정의역 한정은 [Editor Spec](../editor/editor-spec.md) §10.4 가 소유합니다.

코드 대응: `app/src/main/java/com/starpiece/typen/domain/editor/RevealTargetScanner.kt:computeRevealTarget` · `:movedByCompositionOrder` · `app/src/main/java/com/starpiece/typen/domain/editor/RevealTextChangeRange.kt:changedTextRange` · `app/src/main/java/com/starpiece/typen/domain/editor/RevealTarget.kt:RevealTarget` · `:RevealArea` · `app/src/main/java/com/starpiece/typen/document/model/PageElement.kt:displayBoundsEmu`

### 23.3 배치 산식 [위임]

배치는 §20.2 여백 밴드 술어와 §20.3 정렬 산식(`FOLLOW-2D`)을 **그대로 재사용**합니다 — 본 절은 새 술어도 새 산식도 두지 않습니다. 대상 영역을 owner page-local 사각형(네 변)으로 환산해 §20.3 이 규정하는 같은 산출(`computeBringIntoViewTransform`)에 넘기며, 축별 최소 이동(가로 · 세로 양축, 두 페이지 배열 축 공통)·`scale` 보존·여백 밴드 안인 축의 offset 보존·clamp 경유 불변식·§20.3 의 clamp 와의 관계를 모두 승계합니다 ([ADR-0202](../../Decisions/ADR-0202-커서추종과되돌림노출의양축최소이동.md)).

산출 결과가 base 와 같으면 write 가 없습니다 — 대상이 이미 두 축 모두 여백 밴드 안이면 화면은 움직이지 않습니다(§23.5). 대상 영역이 한 축에서 여백 밴드 길이보다 크면 그 축은 한쪽 끝만 맞출 수 있습니다 — 영역의 시작 쪽(위 · 왼쪽)이 여백 밴드 시작 밖으로 벗어나 있으면 시작 쪽을, 그렇지 않으면 끝 쪽(아래 · 오른쪽)을 맞추며(§20.3 의 갈래 순서 — 시작 쪽 이탈을 먼저 판정합니다) 반대쪽 끝은 여백 밴드 밖에 남습니다(넘친 길이가 여백보다 크면 화면 밖). 최소 이동 배치의 귀결입니다.

base 분기는 §20.4 1항과 같습니다 — 사용자 변형이 있었거나 초기 배치가 지금의 발화 입력으로 이미 commit 됐으면 현재 `TransformState`, 아니면 초기 배치 산출(진입 뷰포트 앵커 포함)이 기준이며(§16.3 3항 · [ADR-0156](../../Decisions/ADR-0156-래치거짓구간기준변환의초기배치반영판정.md)), write 가 실제로 일어난 프레임에서만 래치가 섭니다(§20.4 6항).

### 23.4 강조 렌더 [계약]

강조는 편집 화면 합성층의 **전용 Compose Layer** 가 그립니다 — content-anchored sub-Box(§6.1.1)의 형제 레이어로 z = 2.75 에 놓여 element 핸들(2.7)보다 위, 선택 하이라이트(2.8)·선택 핸들(2.9)·caret(3)보다 아래입니다. 배치는 `InputMode` 분기 **밖**의 always-on sibling 이므로 도형 도구·손글씨 도구가 무장한 상태에서도 같은 강조가 발화합니다.

**형상은 채움이며, 무엇을 채우는가는 대상 종류가 정합니다** — 테두리가 아니라 면을 칠하고, 되돌려진 면적을 가리키도록 대상의 표시 기하를 따릅니다.

| 대상 | 형상 |
|---|---|
| 텍스트 (문자 범위) | 해상된 줄 사각형 — 문자 0 개로 접힌 범위는 §23.5 의 caret 줄 밴드 |
| 페이지 전체 | 본문 영역 사각형 |
| 손글씨 획 | 획 경로의 **글로우** — 잉크 경로 산출을 그대로 쓰고(점 열은 원본, 원본이 없으면 LOD — 강조는 화면이다, §26), 펜 종류별 잉크 폭에 글로우 여유를 더한 폭으로 그 경로를 칠합니다. 필압 펜은 이미 폭이 인코딩된 outline 폐곡선을 채우면서 같은 편측 여유만큼 바깥으로 부풀립니다. 끝단·꺾임은 잉크와 같은 둥근 형태라 잉크의 둥근 끝이 글로우 밖으로 나오지 않습니다. 이 선 스타일 글로우는 **기하 산출 때 면 경로로 미리 펼쳐 둡니다** — 화면 최대 배율(4)의 해상도로 펼쳐 확대해도 곡선 근사가 거칠어지지 않고, 그리기는 펼친 경로를 채우기만 합니다(그리는 쪽이 프레임마다 선을 면으로 바꾸지 않습니다 — [ADR-0303](../../Decisions/ADR-0303-획강조글로우는기하산출때최대화면배율정밀도의면경로로펼쳐두고그리기는채우기만한다.md)). 펼친 경로는 **획 원점(`bounds` 좌상단) 기준 좌표**라 위치와 무관합니다 — 그린 점 원천(원본 · LOD 인스턴스) · 펜 종류 · 굵기 · dpi 가 같으면 직전 산출의 경로를 다시 쓰고, 획 원점의 화면 위치는 그릴 때 옮깁니다(원점 · 상대를 따로 변환해 더하는 유일한 자리 — [Domain Model Spec](../domain-model/domain-model-spec.md) §12.2 I-SP2, [ADR-0304](../../Decisions/ADR-0304-획강조글로우면경로는획원점기준좌표로펼쳐같은모양이면재사용하고위치는그릴때옮긴다.md)) |
| 도형 6종 | **자기 윤곽** — 도형 renderer 의 공개 렌더 호출에 강조 스타일 사본을 넘기고, 글로우 여유를 그 호출의 선 폭 여유 입력(§5.3)으로 함께 넘겨 그립니다. 사본은 선 색을 강조 색으로, 선 패턴을 실선으로, 채움을 강조 색의 단색 채움으로(원본에 채움이 없어도) 바꾸고 선 폭·cap·join 은 원본을 유지하며, 요소 식별자·기하·변환도 원본 그대로라 경로 캐시를 공유합니다. 여유는 선 두께에만 더해지고 화살촉 길이처럼 선 폭에 종속된 기하는 원본 선 폭으로 산출되므로, 강조 화살촉은 원본 촉을 여유만큼 두껍게 감싼 형상입니다. 도형 종류별 분기를 강조 쪽에 두지 않습니다 — 열린 도형(선·화살표)은 선 두께가, 닫힌 도형은 채움과 선이 형상이 됩니다 |
| 이미지 | **회전 사각형** — `bounds` 네 꼭짓점에 변환을 적용한 둘레 순서 4 점을 잇는 면 |

글로우 여유의 현행 값은 **총 폭 가산 6 pt**(편측 3 pt)입니다. 닫힌 도형은 채움과 선이 별개 그리기라 선 폭 안쪽 절반이 채움 위에 한 번 더 합성되어 윤곽 띠가 내부보다 진하게 보이며, 윤곽 강조로서 정상입니다.

**표시 형상을 만들지 못하면 그 요소의 표시 외접 사각형을 채웁니다** — 무발화가 아닙니다. 도형 기하가 그 종류의 최소 꼭짓점 수를 못 채우는 경우(렌더 호출은 그때 아무것도 그리지 않으므로 호출 전에 선판정합니다)와 경로를 내지 않는 펜 종류(지우개)가 이 갈래이며(도형 renderer 는 편집 캔버스가 늘 넘긴다), 폴백 사각형은 기하 산출 시점에 함께 만들어 두어 그리기 시점에 산식을 돌리지 않습니다. 대상 요소가 여럿이면 각 요소를 같은 규칙으로 그립니다.

**기하는 한 번, 그리기는 프레임마다** — 경로·꼭짓점·폴백 사각형(획 글로우는 면으로 펼친 경로까지)은 강조 대상·가시 page 목록·좌표 변환 입력이 바뀔 때만 산출하고(그때도 직전 산출과 모양을 정하는 값이 같은 획 글로우는 다시 펼치지 않습니다 — 첫 펼침은 main 스레드에서 산출과 함께 합니다), 프레임마다 도는 것은 알파를 곱한 그리기뿐입니다. 알파는 사각형·획·이미지 항에서는 재사용 페인트에, 도형 항에서는 스타일 사본(선 색 · 채움 색과 채움 알파)에 곱하며, 오프스크린 레이어를 잡지 않습니다.

**좌표 변환의 dpi 는 하나입니다** — page-local EMU 를 content px 로 옮길 때 사각형 항은 위치 합성 함수(`RectPx.fromPageLocal`, §8.5.1)로 밴드 page 원점 위에 놓고, 이미지 꼭짓점 · 획 경로 · 글로우 폭은 캔버스 안 page-local px 로 `Emu.toPx` 가 환산하며, 도형은 도형 renderer 가 그릴 때 매체 문맥의 dpi 로 환산합니다. 셋 모두 콘텐츠 캔버스가 넘긴 같은 dpi 입니다. 모든 항의 기준은 **밴드 page** — 그 밴드가 표시되는 page — 입니다. 요소 항(폴백 사각형 포함)은 보통 owner page 이고, 격상의 되돌림으로 사라진 요소는 그 요소가 표시되던 오버플로 자식입니다(§23.2 대상 축 — 요소 좌표는 격상됐던 page 의 page-local EMU 이며, 격상은 오버플로 자식의 용지 설정을 그대로 이어받으므로 같은 자리의 오버플로 자식에 그대로 놓입니다). 본문 영역은 대상 page, 텍스트 줄은 그 줄이 표시되는 page(오버플로 자식일 수 있습니다)입니다. 사각형 항은 밴드 page 의 원점(§3.4 — 가시 `PageViewport` 가 운반한 가로·세로 두 성분)을 네 변에 가산한 content px 로 두고, 획·도형·이미지 항은 page-local px 로 두어 그리기 시점에 밴드 page 원점만큼 평행 이동합니다(`canvas.translate(o.x, o.y)`). 밴드 page 가 가시 page 목록에 없으면 그 page 의 항은 만들지 않습니다(culling). 요소는 owner page 왼쪽·위로 돌출할 수 있으므로(음수 page-local EMU — 손글씨는 페이지 밖으로 이어 그려지고, 도형·이미지는 조작 커밋이 잉크 경계를 페이지 안에 두지만 페이지보다 큰 축에서 페이지를 덮거나 기존 문서에서 페이지 밖 좌표로 열린다, [Editor Spec](../editor/editor-spec.md) §30) 변환은 그 값을 절단·거부 없이 받습니다 — 위치 합성 함수도 음수 page-local 을 거부하지 않습니다. 강조는 요소 본체와 달리 owner page 사각형으로 잘리지 않습니다(선택 chrome 과 같은 규약).

색은 선택 하이라이트·element 선택 chrome 어느 것과도 역할이 겹치지 않는 별도 색 역할(`tertiary`)을 피크 알파와 함께 쓰며, 되돌림 강조는 조작 대상이 아니라 일시 통지라는 성격이 그 분리의 이유입니다.

**시간 축은 Layer 자신이 소유**합니다 — 요청은 시작 시각을 싣지 않고 대상만 기술합니다. 알파 계수는 피크 유지(hold) 구간 뒤 **선형** 감소(fade) 구간을 지나 0 이 되는 순수 곡선 함수 하나가 소유하고, 프레임 클록 루프가 그 함수를 구동합니다. 현행 값은 hold 400 ms · fade 400 ms(총 800 ms) · 피크 알파 0.30 입니다.

**취소·교체 규약**: 새 요청이 오면 강조 상태가 통째로 교체되고 진행 중이던 시간 축은 취소된 뒤 **알파 피크에서 다시 시작**합니다 — 잔여 알파를 이어받지 않으므로 연타의 매 회가 같은 밝기로 보입니다. 취소된 축은 종료 통지에 도달하지 않으며(도달하면 직전 대상이 새 대상을 지우는 경합이 됩니다), 자연 종료한 축만 강조 상태를 비웁니다.

**무효화 범위**: 알파 계수는 draw 람다 안에서만 read 되므로 재합성 없이 draw 만 다시 돕니다 — caret 가시성의 read 위치(§6.1.1)와 같은 형태입니다. 강조 Canvas 에는 **draw 무효화 격리 layer 를 부여하지 않습니다**(§10.2 의 격리 소비처에 이 Layer 가 없는 이유) — 가시 영역 이탈 후 복귀에서 다시 그려지지 않는 회귀가 같은 구조에서 재현될 수 있고, 본문 Canvas 의 재기록은 그쪽 자신의 격리가 이미 막습니다.

**선택 강조의 재사용**: 올가미 묶음 선택 레이어([Editor Spec](../editor/editor-spec.md) §38.7 — 층 배치는 [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §14.2)는 고른 element 마다 이 절의 형상 분류 · 기하 산출 · 그리기 함수를 그대로 쓰되 시간 축 없이 **피크 알파 고정**으로 그립니다 — 같은 형상 · 색이고, 되돌림 강조와 상태 · 인스턴스를 공유하지 않아 연타 교체 규약에 섞이지 않습니다. 묶음 선택 레이어도 **기하는 한 번**입니다 — 강조 기하는 묶음 선택(과 그 element) · 기준 페이지 · 가시 page 목록 · dpi · 원본 준비 신호가 바뀔 때만 산출하고, 묶음을 끄는 동안에는 잡은 element 로 원천 페이지 자리에 그려 둔 강조를 레이어 이동 값으로만 옮겨 변위를 따릅니다 — 끄는 프레임마다 기하를 다시 산출하거나 표시 목록을 다시 기록하지 않습니다. 끌기 시작 · 놓기 · 원본 상주 신호로 기하를 다시 산출할 때도 획 글로우 면 경로는 묶음 표시가 있는 동안 쥔 재사용 저장소에서 꺼내므로, 위치만 바뀐 획은 다시 펼치지 않습니다([ADR-0300](../../Decisions/ADR-0300-묶음선택은한페이지소유이며이동은비악화벽과포인터기준페이지전환을따르고변경은다건원자명령하나다.md) · [ADR-0302](../../Decisions/ADR-0302-묶음이동미리보기는grab시점기하를한번기록하고레이어이동으로옮기며비용은같은문서단일element끌기대비로판정한다.md)). 강조는 owner page 사각형으로 잘리지 않습니다. 같은 레이어의 **본체 노드**는 자르지 않습니다 — 끄는 동안이면 잡은 element 전부를, 멈춰 있으면 고른 획 가운데 잉크 경계가 기준 페이지 밖에 걸친 획을 그 페이지 사각형 **밖으로만** clip 해(`clipOutRect` — 페이지 안 몫은 문서 렌더가 page bounds clip(§3.3) 안에 이미 그리므로 두 번 그리지 않아 반투명 잉크가 진해지지 않습니다) 같은 잉크로 그립니다. 그래서 고른 획은 멈춤 · 끌기 · 놓은 뒤 모두 페이지 밖 몫까지 보입니다. 문서 렌더 · PDF · 썸네일 · 진행 중 획의 페이지 clip 은 그대로라 페이지 밖 잉크는 선택하지 않으면 보이지 않고 출력되지 않습니다([ADR-0307](../../Decisions/ADR-0307-고른획의페이지밖몫은묶음선택층이같은잉크로그린다.md)).

**매체 무오염**: 강조는 `RenderingPipeline` 밖의 합성층 레이어이므로 `renderPage` / `renderViewport` 만 경유하는 PDF·썸네일 출력에는 구조적으로 나타나지 않습니다(§12). 도형 강조의 renderer 호출은 편집 화면 전용 renderer 인스턴스에 대한 읽기 위임이지 파이프라인 진입점 호출이 아닙니다 — PDF·썸네일은 각자 renderer 인스턴스를 새로 만들어 쓰므로 경로 캐시도 공유하지 않습니다.

**조정 규약**: 지속 시간 두 값(hold·fade — 총 지속은 둘의 합이며 별도 상수를 두지 않습니다)과 피크 알파 한 값, 글로우 여유 한 값의 조정은 코드 상수에서 이뤄지며, 본 절의 수치 서술은 그 상수의 현행 값을 미러합니다(§20.6 여백 상수·§22 밴드 상수와 같은 조정 규약) — 조정 시 함께 갱신합니다.

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/RevealHighlightLayer.kt:RevealHighlightLayer` · `:revealFadeFactor` · `:REVEAL_HOLD_MS` · `:REVEAL_FADE_MS` · `:RevealHighlightColors` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/RevealBandGeometry.kt:RevealBandShape` · `:revealBandShapes` · `:buildRevealDrawItems` · `:drawRevealHighlightContent` · `:revealHighlightShapeStyle` · `:REVEAL_GLOW_MARGIN_PT` · `:revealGlowFillPath` · `:REVEAL_GLOW_FILL_PRECISION` · `:RevealGlowPathCache` · `:RevealGlowKey` · `app/src/main/java/com/starpiece/typen/core/rendering/ShapeRenderer.kt:render`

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

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/RevealGeometryResolver.kt:resolveRevealGeometry` · `:RevealResolution` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt:EditorCanvas`

### 23.6 §20 과의 정의역 분리 [계약]

Undo·Redo 프레임의 뷰포트 배치 권위는 **본 절에 있습니다** — §20 은 §20.4 8 항 ⑨ 로 그 프레임의 write 를 비우고, 복원된 caret 의 좌표 변화는 추종의 계기가 되지 않습니다(§20.1). 복원 범위가 여러 문단이면 되돌림 영역 밴드와 복원 caret 밴드가 서로 다른 목표를 내므로, 두 경로가 같은 프레임에 순차로 쓰는 것을 구조적으로 막습니다.

본 절은 §20 의 **모드 게이트와 arming 을 복제하지 않습니다** — §20.1 의 모드 한정(§20.4 8 항 ④)과 문서당 첫 관측 억제(같은 항 ②)는 caret 추종의 성질입니다. 되돌림은 사용자가 명시적으로 일으킨 단발 사건이므로 모드와 무관하게 발화하고, 문서 진입 직후의 첫 되돌림에서도 발화합니다.

§22 의 선택 드래그 가장자리 자동 스크롤과도 정의역이 분리됩니다 — 그쪽은 포인터 체류를 계기로 제스처 경로가 여는 write 이며, 트리거·목적·write 경로가 모두 다릅니다.

### 23.7 모듈 용어 [위임]

→ §19.

---

## 24. 재열기 뷰포트 복원 [계약]

본 절은 문서를 다시 열 때(Library 재진입 · 앱 재실행 뒤 재열기 · 프로세스 사망 복귀)와 구성 변경 재생성에서 마지막으로 보던 지점을 화면 중앙에 두고 시작하는 계약을 규정합니다. 복원되는 것은 **위치뿐**이며 배율은 저장값 없는 진입과 같은 fit-whole 입니다.

뷰포트 변환은 여전히 편집 캔버스 뷰포트 중재기의 상태입니다(§12.1) — 영속되는 것은 **뷰포트 앵커**(§24.1) 하나이고, 앵커는 초기 배치의 목표점 입력으로만 들어옵니다(§24.4). 재열기와 재생성은 한 경로로 복원됩니다 — 이탈 캡처(§24.3) → 앱 수명 보유자 · 항목별 사이드카 → 새 composition 의 로드 경로 읽기 → 초기 배치 입력(§24.5). 앵커의 영속 · 수명은 [Library Spec](../library/library-spec.md) §15, 로드 경로의 읽기와 캡처 통지의 기록 결선은 [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §9 가 소유하며, 본 절은 앵커의 산출(캡처)과 소비(해상 · 배치)를 규정합니다. 같은 앵커 단위는 영속 없이 페이지 명령 뒤 화면 유지의 배치 입력으로도 쓰이며, 그 계약은 §24.8 이 규정합니다.

관련 ADR: [ADR-0154](../../Decisions/ADR-0154-마지막뷰포트위치의앱로컬항목별사이드카영속과위치전용복원.md)(앵커 단위 · 위치 전용 복원 · 캡처 판정 — 주 소유) · [ADR-0155](../../Decisions/ADR-0155-잔여재생성경로뷰포트위치의재열기영속경로복원.md)(재생성 경로의 같은 경로 복원) · [ADR-0156](../../Decisions/ADR-0156-래치거짓구간기준변환의초기배치반영판정.md)(래치 거짓 구간의 기준 변환) · [ADR-0201](../../Decisions/ADR-0201-pan경계의주축화면중앙과교차축여유중앙수렴.md)(주축 끝단 캡처의 최근접 해상 · 문서 경계에 붙지 않는 착지) · [ADR-0200](../../Decisions/ADR-0200-페이지배열축의선택과영속과전환.md)(같은 앵커를 방향 전환의 기준점으로) · [ADR-0234](../../Decisions/ADR-0234-페이지명령뒤커서보존과적용전화면중앙자리유지.md)(같은 앵커 단위를 페이지 명령 뒤 화면 유지의 배치 입력으로 — §24.8)(§17).

코드 대응: `app/src/main/java/com/starpiece/typen/viewport/ViewportAnchor.kt:ViewportAnchor` · `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:captureViewportAnchor` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportCalculator.kt:computeInitialTransform` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt:EditorCanvas`

### 24.1 앵커 단위 [계약]

뷰포트 앵커는 세 값입니다.

| 필드 | 의미 |
|---|---|
| `pageId` | 뷰포트 중앙이 가리키던 페이지의 식별자 — 1차 해상 키 |
| `pageIndex` | 그 페이지의 `Document.pages` 평탄 순번(0 이상) — 식별자가 대상 문서에서 발견되지 않을 때의 폴백 키. 음수는 값 생성에서 거부됩니다 |
| `point` | 그 페이지의 page-local EMU 점 — 페이지 사각형 밖일 수 있으며 소비자가 clamp 합니다(§24.4) |

**배율을 담지 않습니다.** 화면 중앙은 center-pivot(§8.6 INV-D)에서 배율 불변 고정점이라 복원 offset 이 `목표 content 좌표 − 화면 중앙` 한 식으로 닫히고, page-local EMU 는 화면 밀도 · viewport 크기 · 페이지 원점(§3.4) · 페이지 배열 축(§25)과 무관합니다 — 밀도가 바뀐 재생성 · 분할 화면 · 다른 viewport 크기에서도, 방향을 바꾼 뒤에도 같은 문서 지점을 가리킵니다. 그래서 같은 값이 방향 전환의 기준점(§25)으로도 쓰입니다. 값 타입은 `TransformState` 와 같은 domain 패키지에 있으며 Android 와 저장 형식을 알지 않습니다.

코드 대응: `app/src/main/java/com/starpiece/typen/viewport/ViewportAnchor.kt:ViewportAnchor`

### 24.2 캡처 산식 [계약]

`InputCoordinateResolver.captureViewportAnchor(document, transformState, viewportSize, dpi)` 가 앵커의 유일한 산출원입니다(§11.9.2). 이탈 캡처(§24.3)와 방향 전환의 기준점(§25 — 전환 전 축의 산출점으로 캡처)이 같은 함수를 씁니다.

- pivot 은 `ViewportPivot.center(viewportSize)` 입니다 — 렌더 forward 와 같은 pivot(§8.6 INV-D). 이 좌표를 최근접 page 해상 `screenPixelToNearestPageLocalEMU` 에 pointer 좌표로도, center-pivot provider 로도 그대로 넘깁니다 — 화면 중앙 자체를 해상하는 호출이며 새 역변환 산식이 없습니다(입력 역변환 단일 권위).
- 그래서 캡처 점은 그 해상의 page 사각형 clamp 를 그대로 받습니다 — 화면 중앙이 교차축이 작은 페이지 옆 교차축 회색 여백에 있으면 교차축 성분은 그 페이지의 교차축 경계로 접히고, 페이지 사이 간격에 있으면 소속 띠(§11.9.2)의 page — 간격 중간점 기준 가까운 page, currentPage(§16.2)와 같은 page — 의 주축 변으로 접힙니다. 재열기에서 이 손실은 수용됩니다 — 복원 배율은 fit-whole 이라 맞춤 교차축 점유가 76% 이하인 화면에서는 교차축이 clamp 의 중앙 수렴에 흡수되고(§24.4), 드러나는 것은 맞춤 배율에서도 교차축 pan 밴드(가운데 ±8% 이내)가 남는 화면과 배율이 하한에 걸려 교차축 pan 이 생기는 대형 용지입니다. 방향 전환에서 접힌 점이 새 축의 주축 끝 변이 되는 경우는 §24.4 의 1 px 안쪽 규칙이 같은 page 에 남깁니다.
- 화면 중앙이 문서 주축 범위의 끝값(주축 끝까지 민 상태 — page 가장자리가 화면 중앙이고, 반열린 소속 판정의 밖)이거나 float 오차로 범위 밖이면, 최근접 해상이 주축 부호로 첫 · 마지막 page 에 귀속하고 점을 그 page 사각형으로 clamp 합니다 — 주축 pan 경계의 끝에서도 마지막 위치가 기록됩니다([ADR-0201](../../Decisions/ADR-0201-pan경계의주축화면중앙과교차축여유중앙수렴.md) 4항).
- `pageIndex` 는 hit page 의 `Document.pages` 안 순번입니다 — hit 이 그 순회에서 나오므로 항상 발견됩니다.
- `null` 갈래는 둘입니다 — viewport 미측정(폭 또는 높이 ≤ 0)과 빈 `Document.pages`.
- 넘기는 `viewportSize` 는 유효 viewport(소프트 키보드 축소 반영 — §11.9.1 "두 공간 규칙" 의 나머지 소비처)입니다. 캡처 순간 보이던 영역의 중앙이 앵커가 되고, 복원은 그 지점을 새 viewport 의 중앙에 둡니다.

코드 대응: `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:captureViewportAnchor` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportManager.kt:captureViewportAnchor` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportManager.kt:screenPixelToNearestPageLocalEMU`

### 24.3 캡처 시점과 판정 [계약]

EditorCanvas 는 두 시점에 앵커를 **pull 캡처**합니다 — 합성 자리의 수명 주기 소유자가 내는 `ON_PAUSE`(편집 destination 백 스택 항목의 수명 — 앱 전환 · Library 로 이동 · 구성 변경 재생성 · 시스템 문서 선택기 진입에서 선행합니다)와 composition 이탈(뒤로 가기 · 재생성). 한 효과가 `ON_PAUSE` 관찰자와 이탈 처리기에서 같은 캡처 함수를 부르며, 캡처는 그 시점의 변환 · viewport 크기 · 사용자 변형 래치 · 문서 · dpi 를 fresh read 할 뿐 변환을 쓰지 않습니다 — 뷰포트 writer 가 아닙니다. 프레임마다의 비용은 없습니다.

판정은 순수 술어 `ViewportAnchorCaptureDecision.decide(userHasTransformed, hasRestoreAnchor, captured)` 이며 결과는 3갈래(`ViewportAnchorCaptureOutcome`)입니다. 효과는 그 결과만 집행합니다.

| 사용자 변형 래치 | 진입 앵커 | 캡처 결과 | 판정 | `onViewportAnchorCaptured` 통지 |
|---|---|---|---|---|
| 참 | 무관 | 앵커 | `Record` — 기록 | 그 앵커 |
| 참 | 무관 | `null` (방어 — 측정 전 · 빈 문서) | `Retain` — 유지 | 없음 |
| 거짓 | 있음 | — | `Retain` — 유지 | 없음 |
| 거짓 | 없음 | — | `Clear` — 지움 | `null` |

- 사용자 변형 래치는 제스처와 페이지 점프(요청을 소비할 때마다), 커서 추종과 되돌림 노출(뷰포트를 실제로 옮겼을 때만), 방향 전환(§25 — 캡처가 해상될 때)이 세우는 값입니다(§16.3 5항 · §20.4 6항 · [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §15.2). 래치가 거짓이면 이번 캡처는 진입 배치를 되읽은 것일 뿐 새 정보가 아닙니다.
- 진입 앵커가 있는 무조작 세션은 그 앵커를 재캡처로 덮지 않습니다 — clamp 를 거친 지점이 원 앵커를 덮으면, 사용자가 움직이지 않은 세션을 거칠 때마다 뷰포트가 표류합니다.
- 진입 앵커도 없는 무조작 세션(순수 fit-whole)은 지움을 통지합니다 — 손상돼 읽기에서 `null` 로 강등된 저장값도 여기서 정리됩니다.

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorViewportArbiter.kt:ViewportAnchorCaptureDecision` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorViewportArbiter.kt:ViewportAnchorCaptureOutcome`

### 24.4 해상과 목표점 [계약]

`ViewportCalculator.computeInitialTransform(document, viewportSize, dpi, anchor)` 가 재열기 앵커를 소비하는 유일한 산출점입니다(§11.9.1). 앵커 유무를 호출부가 분기하지 않습니다 — "초기 배치" 는 한 함수입니다. 방향 전환의 `computeAnchorCenteredTransform`(§25)은 같은 해상 · 목표점 함수를 공유하고 배율만 전환 직전 배율을 씁니다.

```
(fw, fh) = computeFitBoxPx(document, dpi)                 // fit 상자 (§11.9.1 · §21 ⑤)
s       = TransformState.computeFitScale(vw, vh, fw, fh)  // 앵커와 무관 — 진입 fit-whole
base    = IDENTITY.centered(vw, vh, fw, fh, s)            // 목표점 = fit 상자 중앙 = 첫 페이지 중앙
c       = 앵커 해상(document, anchor, dpi)                 // 아래 해상 순서 → content px (앵커 없음 · 빈 문서면 없음)
target  = c 없음 ? base
                 : base.copy(offsetX = segmentCenterOffset(c.x, 0f, vw),
                             offsetY = segmentCenterOffset(c.y, 0f, vh))
result  = constrainTransform(document, target, viewportSize, dpi)
```

**해상 순서** — ① `pageId` 로 문서 안에서 찾습니다 ② 없으면 `pageIndex` 를 `[0, pages.lastIndex]` 로 clamp 한 순번의 페이지를 씁니다 ③ 그 페이지 위에서 `point` 를 페이지 사각형으로 clamp 합니다(`PointEMU.clampTo` — 역변환 5단계와 같은 산출점, §11.9.2) ④ **주축 성분만** 그 page 주축 길이에서 content 1 px 안쪽까지로 다시 자릅니다(`[0, 주축 길이 − δ]`, δ = content px 1 의 EMU 환산 — dpi 254 에서 3,600 EMU) ⑤ page-local EMU 를 content px 로 옮깁니다(스칼라 변환 뒤 페이지 원점 가산 — §11.9.4 의 공유 산출점). 페이지가 하나라도 있으면 앵커는 언제나 어떤 페이지로 해상되며, 손상되었거나 다른 문서 구조에서 온 앵커에도 예외가 없습니다. 빈 `Document.pages` 는 측정 게이트가 `TransformState.IDENTITY` 로 먼저 끝냅니다. 앵커가 `null` 이면 결과는 앵커 없는 초기 배치 그대로입니다.

**주축 끝 1 px 안쪽** (④) — 주축 끝 변의 점은 그 page 소속 띠(§11.9.2)의 반열린 끝(마지막 page 면 문서 주축 끝, 아니면 다음 page 와의 간격 중간점)에 가까운 content 좌표라, 그 점을 화면 중앙에 둔 배치에서 float 반올림이 띠 경계를 넘기면 currentPage 판정(§16.2 — 띠 시작 ≤ 중앙)과 이탈 캡처가 그 page 가 아닌 쪽을 고릅니다. 안쪽 1 px 는 그 경계와의 거리를 반올림 오차보다 크게 남깁니다. 이탈 캡처가 교차축 회색 위의 중앙을 page 변으로 접은 점이 방향 전환 뒤 이 주축 끝 변이 되는 경로가 대표입니다. 여유가 1 EMU 가 아니라 content 1 px 인 이유는 float32 content 좌표 해상도입니다 — dpi 254 에서 1 EMU 는 약 0.000278 px 인데 content 4,096 px 이상에서 float32 간격이 0.000488 px 이상이라 원점 가산에서 반올림으로 사라지고, 1 px 는 content 약 100만 px 까지 남습니다. 교차축 성분과 끝 변이 아닌 점은 그대로입니다.

**목표점** — 두 축 모두 §16.1 산식에 `segmentStartPx` = 그 축의 `c` 성분 · `segmentLengthPx = 0f` · 그 축 viewport 길이를 넣은 값입니다 — 첫 페이지 중앙과 같은 원리(목표점 = pivot)를 앵커 지점에 적용하며, 새 산식 함수는 없습니다. 결과는 예외 없이 `constrainTransform` 을 지납니다.

귀결:

- 배율은 앵커와 무관합니다 — 확대 상태에서 캡처한 지점도 fit-whole 배율로 그 지점을 중앙에 두고 돌아옵니다.
- **주축** — pan 경계(§11.9.1)는 화면 중앙의 content 좌표가 문서 주축 범위 안이면 옮기지 않으므로, 첫 페이지 중앙 목표도 앵커 목표도 clamp 에 걸리지 않고 그대로 착지합니다. 저장값 없는 진입은 첫 page 가 화면 주축 가운데에 놓이고, 첫 페이지 앞머리 · 마지막 페이지 끝 근처 앵커도 그 지점이 정확히 화면 중앙에 옵니다(그 바깥 회색이 화면 절반까지 보일 수 있습니다). 문서 경계(첫 page 앞 · 마지막 page 끝)를 화면 가장자리에 붙이는 배치는 없습니다.
- **교차축** — fit-whole 배율에서 문서 교차축 최대 길이가 끝단 여유까지 화면 교차축 안에 들면(`s · W + 2m ≤ V`, 곧 `s · W ≤ 0.76 · V`) 교차축이 clamp 의 중앙 수렴에 흡수됩니다. 교차축이 맞춤을 정하는 화면(좌우 배열의 세로 용지 · 상하 배열의 가로 용지 등 — 맞춤 교차축 점유가 76% 를 넘는 경우)에서는 맞춤 배율에서도 pan 밴드라, 앵커의 교차축 성분이 밴드(가운데 ±8% 이내) 안에서 살아남습니다. 배율이 하한(`TransformState.MIN_SCALE` = 0.25)에 걸리는 대형 용지도 같습니다.

코드 대응: `app/src/main/java/com/starpiece/typen/core/rendering/ViewportCalculator.kt:computeInitialTransform` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportManager.kt:computeInitialTransform` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportManager.kt:anchorContentPointPx` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportManager.kt:ANCHOR_MAIN_AXIS_END_INSET_PX` · `app/src/main/java/com/starpiece/typen/document/PointEMU.kt:clampTo` · `app/src/main/java/com/starpiece/typen/viewport/TransformState.kt:segmentCenterOffset`

### 24.5 적용 — 초기 배치와 기준값 [계약]

- EditorCanvas 는 `restoreAnchor`(§12.1)를 초기 center write 의 `computeInitialTransform` 에 넘깁니다. 앵커가 있으면 **이 commit 이 곧 복원 배치**입니다 — fit-whole 배치를 먼저 commit 한 뒤 옮겨 가는 경로가 없으므로, 복원 배치는 초기 배치가 적용되는 바로 그 프레임에 적용됩니다. 초기 배치이므로 사용자 변형 래치를 세우지 않습니다.
- 앵커는 초기 배치 트리거(§16.3 3항의 발화 입력)에 들지 않습니다 — 캔버스가 합성되기 전에 확정된 불변 입력이기 때문입니다(편집 진입 호스트는 앵커를 문서 로드와 같은 경로에서 읽고, 결과가 나온 뒤에야 캔버스를 합성합니다 — [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §9.1).
- 래치가 거짓인 동안 초기 배치 writer 가 다시 발화하면(초기 배치 기준 크기 · 문서 교차축 최대 길이 · 적용 축 변화 — 분할 화면 진입 · 재측정) **진입 앵커**로 다시 배치합니다. 새 viewport 의 중앙에 같은 지점이 옵니다. 그 사이 앵커 앞 페이지 구성이 바뀌었으면 앵커 페이지로 이동합니다 — 앵커 없는 재발화가 첫 페이지로 돌아가는 것과 같은 부류이며 수용됩니다.
- 페이지 점프 · 커서 추종 · 되돌림 노출의 재산출 갈래도 같은 앵커로 산출합니다(§16.3 3항) — 재산출 값이 writer 가 곧 commit 할 값과 같아야 하기 때문입니다. 초기 배치가 지금의 발화 입력으로 이미 commit 된 뒤의 기준은 현재 변환입니다 — 앵커 재해상이 화면에 보이지 않는 기준을 만들지 않습니다.
- 진입 커서(문서 처음)의 caret 관측은 §20.1 억제 프레임(문서당 첫 non-null 키 관측 — arming)이 소진하므로, 커서 추종이 복원 위치를 첫 페이지로 끌어가지 않습니다.
- 사용자 변형 래치가 선 뒤로는 앵커가 배치에 관여하지 않습니다 — 초기 배치 writer 는 쓰지 않고, 세 writer 의 기준은 현재 변환입니다.

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorViewportArbiter.kt:CenterTriggerDecision` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorViewportArbiter.kt:InitialPlacementBaseDecision`

### 24.6 관측 [계약]

DEBUG 빌드에서 `EditorCanvas` 태그로 두 로그를 남깁니다 — 실기기 판정의 근거입니다.

- **복원 배치 commit** — `restore anchor page#=<저장 순번 + 1> id=<페이지 id 앞 8자> axis=<VERTICAL|HORIZONTAL> x=<point.x EMU> y=<point.y EMU> fit=<배율> offsetX=<offsetX> offsetY=<offsetY>`. `axis` 는 그 commit 의 적용 축이며, 두 축 성분을 다 싣는 것은 좌우 배치의 주축이 X 라 세로 성분만으로는 복원을 판정할 수 없기 때문입니다. 앵커가 있을 때 초기 배치 writer 의 commit 마다 `center basis=` 로그와 짝으로 남습니다. `page#` 는 앵커에 저장된 순번 그대로이며, 로그를 위해 해상 사본을 만들지 않습니다(해상은 §24.4 한 곳).
- **이탈 캡처 판정** — `anchor capture decision=<Record|Retain|Clear> trigger=<pause|dispose> page#=<순번 + 1 | ->`. `Record` 는 캡처된 앵커의 순번, `Retain` 은 진입 앵커의 순번(없으면 `-`), `Clear` 는 `-` 입니다.

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt:EditorCanvas`

### 24.7 모듈 용어 [위임]

→ §19.

### 24.8 페이지 명령 뒤 화면 유지 [계약]

페이지 삭제 · LAYOUT 적용([Editor Spec](../editor/editor-spec.md) §8.6 · §8.7)이 성공한 직후 한 번, 편집 캔버스는 커서 추종 대신 **명령 직전 화면 중앙이 가리키던 자리**를 다시 화면 중앙에 둡니다([ADR-0234](../../Decisions/ADR-0234-페이지명령뒤커서보존과적용전화면중앙자리유지.md)). 두 명령은 사이드바 하이라이트 페이지(§16.2 · §16.5)를 대상으로 하므로 커서는 다른 장에 있을 수 있고, 커서 장보다 주축으로 앞선 장의 삭제 · 용지 변경은 커서 장 원점을 옮겨 추종 키(§20.1)를 바꿉니다 — 그대로 두면 화면과 하이라이트(곧 다음 명령의 대상)가 커서 장으로 끌려갑니다.

**앵커** (`ViewportHoldAnchor`):

| 성분 | 산출 | 쓰임 |
|---|---|---|
| page 앵커 (`ViewportAnchor`) | `captureViewportAnchorOn(문서, 하이라이트 원천 페이지, 변환, viewport 크기, dpi)` — 화면 중앙을 **지정 페이지**(뷰포트 중앙 페이지, §16.2) 기준 page-local 점으로. 점은 자르지 않는다 | 내용 앵커가 없거나 재해상되지 않을 때. 페이지가 사라졌으면 평탄 순번 폴백(§24.4)이 그 슬롯의 페이지를 가리킨다 |
| 내용 앵커 (`TextViewportAnchor`) | page 앵커 점을 `LayoutEngine.hitTestText` 로 글자 위치(문단 · offset · affinity)에 대응시키고, 그 caret 사각형 왼쪽 위에서 page 앵커 점까지의 page-local 차이를 함께 담는다. 텍스트 적중 게이트 밖(여백) · caret 이 다른 장으로 해상(경계 offset) · 화면 `LayoutEngine` 없음이면 없음 | 명령 뒤 문서에서 같은 글자의 caret 을 다시 해상해 `caret 사각형 왼쪽 위 + 차이` 를 page 앵커로 만든다 — 용지 · 여백 변경으로 글이 다른 장으로 흘러가도 보던 글이 화면 중앙에 온다 |

- **삭제는 page 앵커만** — 삭제의 화면 자리는 "삭제한 슬롯" 이고, 화면 중앙의 글자는 바로 그 삭제로 사라지거나 접합으로 옮겨진다. 호출자는 내용 앵커를 버린다.
- **LAYOUT 은 내용 앵커 우선** — LAYOUT 은 문단을 다른 흐름으로 옮기지 않으므로(I-FP5) 재해상된 글자의 장은 언제나 같은 소유 흐름 안이다 — 하이라이트가 그 장으로 옮겨져도 다음 LAYOUT 대상 owner 는 같다. page 앵커만으로는, 하이라이트가 EphemeralPage 일 때 같은 순번 식별자 아래 다른 글이 오거나 chain 이 줄어 순번 폴백이 다른 흐름의 장에 떨어진다.
- **캡처 시점** — 호출자(편집 화면)가 명령 dispatch 직전에 provider(§12.1)를 부른다. 버튼 tap 시점에만 불리므로 프레임 경로 밖이다.

**채널** — 앵커는 명령 진입점(`deletePage` · `applyPageSettingsToCurrentPage`)에 실리고, ViewModel 은 결과가 `Success` 일 때만 연속 번호를 붙인 `ViewportHoldRequest` 로 방출한다 — 문서 · 커서와 같은 dispatch 안이라 커서 좌표가 바뀐 프레임에 요청이 이미 보인다. 다음 dispatch 진입과 문서 설치(`setDocument`)가 미소진 요청을 지운다. 소진 · 연속 번호 · 문서 전환 폐기는 되돌림 노출 채널(§23.1)과 같은 형태다.

**배치 writer** — 발화 키는 (화면 유지 요청, viewport 크기)이고, 처리 순서는 되돌림 노출 writer 뒤(§11.9.1 처리 순서의 끝 — 같은 처리의 마지막 write):

1. 요청이 없으면 무동작, viewport 미측정이면 보류(소진하지 않는다 — 측정 뒤 재발화).
2. 내용 앵커가 있으면 지금 문서 · 화면 `LayoutEngine` 으로 재해상한다. 실패 · 없음이면 page 앵커.
3. 적용 축의 산출점으로 `computeAnchorCenteredTransform(문서, 앵커, 현재 배율, viewport 크기, dpi)` 를 부른다(§11.9.1 — §24.4 · §25.4 와 같은 함수).
4. 변환을 직접 쓰고 사용자 변형 래치를 세운 뒤 소진을 통지한다.

같은 프레임의 커서 추종은 §20.4 8 항 ⑩ 이 건너뛴다.

**관측** — DEBUG 빌드에서 `EditorCanvas` 태그로 `hold anchor=<text|page> page#=<앵커 순번 + 1> point=<page-local EMU> offset (<x>,<y>)→(<x′>,<y′>)` 를 남긴다. `page#` 는 배치에 쓴 앵커의 순번이며, 순번 폴백으로 다른 장에 놓인 경우의 실제 장은 사이드바 하이라이트로 판정한다.

**귀결**:
- 화면 중앙이 지정 페이지 옆 교차축 회색이나 그 페이지와 이웃 페이지 사이 간격이면 page 앵커 점이 페이지 밖이고, 배치의 page 사각형 clamp 가 그 점을 페이지 변으로 옮긴다(§25.4 귀결 ① 과 같은 성질).
- 명령 성공 직후 같은 프레임에 다른 dispatch 가 끼면(예: IME 회신) 그 진입이 미소진 요청을 지워 그 프레임은 커서를 따라간다.
- 하이라이트 장이 곧 커서 장이고 그 장이 커지면 caret 이 화면 밖에 남을 수 있다 — 다음 입력이 추종으로 정정한다.

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `app/src/main/java/com/starpiece/typen/core/rendering/TextViewportAnchorResolution.kt:captureTextViewportAnchor` · `app/src/main/java/com/starpiece/typen/core/rendering/TextViewportAnchorResolution.kt:resolveTextViewportAnchor` · `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:captureViewportAnchorOn` · `app/src/main/java/com/starpiece/typen/application/viewmodel/EditorViewModel.kt:viewportHoldRequest`

## 25. 페이지 배열 축과 전환 [계약]

본 절은 편집 화면에서 page 가 이어지는 축 — **페이지 배열 축** — 의 렌더 · 뷰포트 측 계약을 규정합니다. 축은 문서 내용이 아니라 보는 방식입니다 — 문서 모델 · page-local 좌표 · `.typen` · PDF(§6.2) · 썸네일(§6.3) · 좌측 페이지 패널(세로 목록)은 축과 무관하고, 축은 Screen 매체의 배치와 그 배치를 소비하는 입력 · 뷰포트 writer 에만 쓰입니다. 축 값의 영속(앱 기본값 · 문서별 값), 편집 진입 경로의 유효 축 해상, 바꾸는 메뉴는 [Preferences Spec](../preferences/preferences-spec.md) · [Library Spec](../library/library-spec.md) · [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) 이 소유하며, 본 절은 캔버스가 받은 축으로 무엇을 산출하고 축이 바뀔 때 화면을 어떻게 옮기는지를 다룹니다.

관련 ADR: [ADR-0200](../../Decisions/ADR-0200-페이지배열축의선택과영속과전환.md)(축의 선택 · 영속 · 전환 — 주 소유) · [ADR-0201](../../Decisions/ADR-0201-pan경계의주축화면중앙과교차축여유중앙수렴.md)(pan 경계 · 최근접 해상) · [ADR-0202](../../Decisions/ADR-0202-커서추종과되돌림노출의양축최소이동.md)(추종 · 되돌림의 양축 이동)(§17).

코드 대응: `app/src/main/java/com/starpiece/typen/viewport/PageFlowAxis.kt:PageFlowAxis` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportManager.kt:ViewportManagerImpl` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt:EditorCanvas`

### 25.1 축 값 [계약]

축은 domain 값 `PageFlowAxis` 의 두 값입니다.

| 값 | 화면 | 주축 (page 누적) | 교차축 (중심축 정렬) |
|---|---|---|---|
| `VERTICAL` (상하) | page 가 위에서 아래로 이어진다 | Y | X |
| `HORIZONTAL` (좌우) | page 가 왼쪽에서 오른쪽으로 이어진다 | X | Y |

같은 값이 2D 좌표를 역할로 읽는 성분 선택 함수를 가집니다 — `main(x, y)` · `cross(x, y)` 는 주축 · 교차축 성분을, `xOf(main, cross)` · `yOf(main, cross)` 는 그 역(조립)을 냅니다(`Px` · `Emu` 전용 — 120Hz pan 경로의 원점 순회가 부르므로 제네릭 박싱을 두지 않습니다). 축 분기는 포괄 갈래 없는 `when` 이라 축이 늘면 빠진 갈래가 컴파일 오류가 됩니다. Android 를 쓰지 않습니다.

용지 방향(가로 · 세로 용지 — page 의 실효 치수, §21 ①)과 페이지 배열 축은 서로 무관합니다 — 가로 용지를 상하로 이을 수도, 세로 용지를 좌우로 이을 수도 있습니다.

코드 대응: `app/src/main/java/com/starpiece/typen/viewport/PageFlowAxis.kt:PageFlowAxis` · `app/src/main/java/com/starpiece/typen/viewport/PageFlowAxis.kt:main` · `app/src/main/java/com/starpiece/typen/viewport/PageFlowAxis.kt:cross`

### 25.2 축별 인스턴스 [계약]

축은 메서드 인자가 아니라 산출점 구현체의 **생성 인자**입니다 — `ViewportManagerImpl(axis)` 이며 기본값이 없어, 조립층이 축을 빠뜨리면 컴파일이 잡습니다. 인스턴스는 축 값 외의 상태가 없는 불변 · 무상태 산출점이라, 편집 스코프의 공유 의존 묶음(`EditorDependencies`)이 축마다 하나를 만들어 그 스코프 동안 보유하고 인터페이스 타입 접근자 `viewportCalculatorFor(axis): ViewportCalculator` · `inputCoordinateResolverFor(axis): InputCoordinateResolver` 로 내줍니다 — 구체 타입을 내주지 않아 소비자별 ISP 분리(§11.9)가 그대로입니다. 두 interface 는 `val axis` 로 자기 축을 노출하고, 메서드 시그니처는 축과 무관합니다.

편집 캔버스는 두 접근자와 호스트가 정한 **유효 축**(`pageFlowAxis`)을 받고, 자신이 소유한 **적용 축** 상태로 두 지역 산출점을 얻어 렌더 · 입력 · 파생에 씁니다. 적용 축은 문서마다 유효 축으로 시작하며(`remember(document.id)`), 유효 축과 다를 수 있는 구간은 전환 writer(§25.4)가 축과 변환을 함께 바꾸기 전까지뿐입니다. 하위 레이어(입력 레이어 · 손글씨 프리뷰 레이어 · 스포이드 그림)는 적용 축의 인스턴스를 그대로 받으며 시그니처가 축을 모릅니다.

코드 대응: `app/src/main/java/com/starpiece/typen/core/rendering/ViewportManager.kt:ViewportManagerImpl` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportCalculator.kt:axis` · `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:axis` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorDependencies.kt:viewportCalculatorFor` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorDependencies.kt:inputCoordinateResolverFor`

### 25.3 역할 사상 [계약]

모든 산출은 축을 역할로 읽습니다 — 좌우 모드는 상하 모드의 거울입니다.

| 산출 | 상하 (`VERTICAL`) | 좌우 (`HORIZONTAL`) | 절 |
|---|---|---|---|
| 페이지 원점 | X = `(maxW − w)/2`, Y = 앞 page 높이와 페이지 간격의 누적 | X = 앞 page 폭과 페이지 간격의 누적, Y = `(maxH − h)/2` | §3.4 |
| content 공간 크기 | (max 폭, 높이 합 + 간격 × (n − 1)) | (폭 합 + 간격 × (n − 1), max 높이) | §11.9.1 |
| fit 상자 | (max 폭, 첫 page 높이) | (첫 page 폭, max 높이) | §11.9.1 · §21 ⑤ |
| 컬링 · 소속 띠 판정 | Y 구간 · X 는 page clamp | X 구간 · Y 는 page clamp | §11.9.1 · §11.9.2 |
| pan 경계 | Y 화면 중앙 한계 · X 여유 중앙 수렴 | X 화면 중앙 한계 · Y 여유 중앙 수렴 | §11.9.1 |
| 페이지 점프 | offsetY 중앙 · offsetX 보존 | offsetX 중앙 · offsetY 보존 | §16.1 |
| currentPage | 중앙점 Y 의 소속 띠 판정 | 중앙점 X 의 소속 띠 판정 | §16.2 |
| 커서 추종 · 되돌림 노출 | 양축 최소 이동 | 양축 최소 이동 | §20 · §23 |
| 추종 트리거 키의 원점 성분 | 원점 Y | 원점 X | §20.1 |
| 중심축 보존 재-clamp | 최대 폭 · offsetX | 최대 높이 · offsetY | §11.9.1 |
| 환산 순서 | 교차축 X = EMU 공간 가감 · 주축 Y = px 공간 누적 뒤 EMU 화 | 교차축 Y = EMU 공간 가감 · 주축 X = px 공간 누적 뒤 EMU 화 | §11.9.2 |

환산 순서까지 역할로 옮기므로 상하 모드의 산식은 X = 교차축 · Y = 주축으로 고정한 산식과 비트 단위로 같습니다 — 축을 역할로 읽는 구조가 상하 모드의 좌표 결과를 바꾸지 않습니다. 초기 배치와 방향 전환의 목표점 산식(두 축 모두 `segmentCenterOffset(c 의 그 축 성분, 0, 그 축 viewport 길이)` — §24.4)은 목표점 = pivot 이라 두 축이 같은 식이므로 역할 분기가 없습니다.

코드 대응: `app/src/main/java/com/starpiece/typen/core/rendering/ViewportManager.kt:forEachPageOrigin` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportManager.kt:computeFitBoxPx` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportManager.kt:constrainTransform` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportManager.kt:pageLocalToContentGlobalEMU`

### 25.4 전환 writer 프로토콜 [계약]

유효 축이 바뀌면 화면 중앙이 가리키던 page 위 지점을 새 배치에서도 화면 중앙에 두고 배율을 유지합니다([ADR-0200](../../Decisions/ADR-0200-페이지배열축의선택과영속과전환.md) 5항). 편집 캔버스의 **방향 전환 writer** 가 이를 수행하며, 키는 (유효 축, 문서 id) 입니다.

1. 유효 축이 적용 축과 같으면 무동작입니다.
2. **옛 축으로 캡처** — 적용 축(전환 전 축)의 산출점으로 `captureViewportAnchor(문서, 현재 변환, viewport 크기, dpi)` 를 부릅니다 — 화면 중앙의 page-local 지점(축과 무관한 값, §24.1)이며, 최근접 해상이라 화면 중앙이 주축 끝값이어도 비지 않습니다(§24.2).
3. 캡처가 `null`(측정 전 · 빈 문서)이면 **적용 축만** 바꾸고 끝냅니다 — 그 상태의 배치는 초기 배치 writer 와 재-clamp 가 새 축으로 맡으며, 래치를 세우지 않습니다.
4. **새 축으로 산출** — 유효 축(전환 뒤 축)의 산출점으로 `computeAnchorCenteredTransform(문서, 앵커, 현재 배율, viewport 크기, dpi)` 를 부릅니다(§11.9.1 — 앵커 해상 · 주축 끝 1 px 안쪽 · 목표점 = pivot · clamp, §24.4 와 같은 함수).
5. **한 번에 쓰기** — 새 축에서의 추종 키를 추종 억제 표지(§20.1)로 남기고, 적용 축 = 새 축, 변환 = 4 의 결과, 사용자 변형 래치 = 참을 연속으로 씁니다. 한 writer 실행 안의 연속 쓰기라 다음 재구성은 네 값을 함께 봅니다 — **"새 축 + 옛 변환" 프레임이 없습니다**.

- **viewport 크기** — 유효 viewport(소프트 키보드 축소 반영)를 씁니다. 전환은 페이지 점프와 같은 사용자 행동 writer 이며, ime inset 이전 기준 높이(§11.9.1 "두 공간 규칙")는 초기 배치 전용입니다.
- **처리 순서** — 전환 writer 는 재-clamp writer 앞에서 처리됩니다(§11.9.1 1 항의 처리 순서). 적용 축 키로 재발화하는 재-clamp 는 전환 결과를 입력으로 받고, 그 결과는 이미 clamp 를 지나 항등입니다. 같은 프레임의 중심축 보존 보정은 적용 축이 바뀐 프레임이라 걸리지 않습니다(§11.9.1 1 항 다섯 조건).
- **문서 전환과 겹침** — 적용 축은 문서마다 다시 시작하므로(문서별 뷰포트 상태를 문서 id 를 키로 새로 만든다) 문서 전환 프레임에서는 적용 축이 이미 유효 축이라 writer 가 무동작이고, 새 문서의 초기 배치가 그 축으로 돕니다.
- **귀결** — 배율과 화면 중앙의 page 위 지점이 유지되고 currentPage 가 바뀌지 않습니다(§16.2). 지점이 그대로 화면 중앙에 오지 않는 경우는 두 가지이며 둘 다 캡처 · clamp 규칙의 귀결입니다 — ① 전환 전 화면 중앙이 page 밖 회색(교차축 회색 · 이웃 페이지 사이 간격 · 주축 끝)에 있으면 캡처가 가장 가까운 page 변의 점이 되어, 전환 뒤에는 그 점이 화면 중앙에 오므로 화면이 그 거리만큼 움직입니다 ② 앵커 지점이 새 배치의 문서 교차축 끝 가까이면 교차축 clamp(여유 `m`)가 그 점을 중앙에서 비켜 놓습니다.
- **편집이 아님** — 방향 전환은 문서를 바꾸지 않습니다 — 편집 명령 · Undo 이력 · 자동 저장과 무관하며, 문서별 값의 기록은 호스트가 맡습니다([UI 조립 Spec](../ui-assembly/ui-assembly-spec.md)).
- **관측** — DEBUG 빌드에서 `EditorCanvas` 태그로 `axis switch <옛 축>→<새 축> anchor page#=<순번 + 1> point=<page-local EMU> scale=<전>→<후> offset (<x>,<y>)→(<x′>,<y′>)` 를 남깁니다.

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportCalculator.kt:computeAnchorCenteredTransform` · `app/src/main/java/com/starpiece/typen/core/rendering/ViewportManager.kt:computeAnchorCenteredTransform` · `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:captureViewportAnchor`

### 25.5 파생 캐시의 축 키 [계약]

산출점의 결과를 캐시하는 파생값은 파생일 뿐이라 축이 바뀌면 다시 산출되어야 합니다. 그래서 산출점을 부르는 캐시(`remember`)는 **적용 축을 키에 둡니다** — 키에 축이 없으면 `remember(document, dpi)` 같은 캐시가 전환 뒤에도 옛 축의 값을 냅니다.

- 편집 캔버스 — 누적 크기 둘 · fit 상자 · 커서 추종 키 · 선택 도형 / 이미지 ephemeral 렌더의 owner 원점 · 이미지 배치 고스트 원점 · 그리기 중 도형의 owner 원점 · 가시 `PageViewport` 목록 · currentPage 파생. 가시 목록과 currentPage 는 전환 write 로 바뀐 변환에도 재평가되지만 같은 이유로 축을 키에 둡니다.
- 손글씨 프리뷰 레이어 — 진행 중 획 · 지우개 커서의 owner 원점 캐시는 받은 산출점의 `axis` 를 키에 둡니다.
- 재-clamp writer — 발화 키에 적용 축을 둡니다(§11.9.1 1 항 — page 가 한 장이면 두 축의 누적 크기가 같아 누적 크기 키로는 재발화하지 않는다).
- 초기 배치 트리거와 중심축 보존 기준 — 초기 배치 트리거는 (기준 크기, 교차축 최대 길이, 적용 축, 래치, 문서 id), 재-clamp 의 직전 기준은 (문서 id, dpi, 적용 축, 교차축 최대 길이) 입니다 — 축이 바뀐 프레임은 "같은 배치의 교차축 크기 변화" 가 아니므로 중심축 보정이 걸리지 않고, 기준값 분기(§16.3 3항)가 옛 축의 commit 을 지금 트리거로 오판하지 않습니다.

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorViewportArbiter.kt:CenterTrigger` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorViewportArbiter.kt:ContentWidthBasis` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/InkPreviewLayer.kt:InkPreviewLayer`

### 25.6 입력 세션 재시작과 입력 계층의 축 [계약]

입력 레이어는 받은 산출점의 축을 세 곳에서 씁니다.

- **입력 세션 재시작** — 포인터 입력 세션의 키에 산출점의 `axis` 를 둡니다. 축이 바뀌면 입력 세션이 재시작되며, 진행 중 제스처는 그 세션과 함께 끝납니다 — 입력 모드 · 펜 설정 변경이 이미 일으키는 재시작과 같은 처분입니다. 전환은 앱 바 메뉴에서만 일어나므로 메뉴를 여는 동안 캔버스 제스처는 통상 없습니다.
- **페이지 사각형 밖 게이트** — hit 이 성립한 지점이 page 사각형 밖인지는 두 축을 서로 다른 출처로 판정합니다. 주축(이웃 page 사이 페이지 간격)은 소속 판정이 함께 낸 간격 표지 `PageLocalHit.inPageGap` 으로, 교차축(교차축이 작은 page 옆 교차축 회색)은 owner 기준 역변환(clamp 없음)의 **교차축 성분**을 그 page 의 교차축 길이와 비교하는 한 축 술어로 판정합니다. 주축 성분은 owner 역변환으로 다시 환산해 비교하지 않습니다 — 두 역변환의 주축 절삭 순서 차(§11.9.2 귀결 ②)로 page 경계에서 수 EMU 어긋나 경계 탭 판정이 바뀌기 때문입니다.
- **band 폴백과 재귀속** — 조작 중 element 의 band(포인터가 놓인 page — 페이지 간격 안이면 간격 중간점 기준 가까운 page)는 최근접 해상(§11.9.2)으로 고르고, element 를 다른 page 소유로 옮길 때의 오프셋 보정량은 원점 차 `pageOriginDeltaEmu`(§11.9.2)로 받습니다 — 입력 계층은 끝 page 귀속 규칙도, 원점 환산 순서도 스스로 두지 않습니다.

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/EditorInputLayer.kt:EditorInputLayer` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/ScreenPageMapping.kt:isOutsidePageRect` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/ScreenPageMapping.kt:isPageLocalOutsideSpan` · `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:screenPixelToNearestPageLocalEMU` · `app/src/main/java/com/starpiece/typen/core/rendering/InputCoordinateResolver.kt:pageOriginDeltaEmu`

### 25.7 모듈 용어 [위임]

→ §19.

---

## 26. 원본 해석 — 원본 · LOD [계약]

획 · 이미지 element 는 원본 대신 원본 키와 LOD 를 갖는다([Domain Model Spec](../domain-model/domain-model-spec.md) §12). 렌더는 문맥의 원본 조회(`RenderMediaContext.bodies`)에서 원본을 찾고, 없으면 매체에 따라 LOD 를 그리거나 실패한다. 화면의 이미지는 원본이 있어도 원본 비트맵이 준비되기 전이면 LOD 를 그린다 — 원본 디코드를 그리기 밖 작업자가 하기 때문이다([ADR-0247](../../Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md)).

| 매체 | 원본이 있을 때 | 원본이 없을 때 |
|---|---|---|
| Screen (편집 화면 · 되돌림 강조) | 획 = 원본 점 열. 이미지 = 원본 비트맵이 준비됐으면 원본, 준비 전이면 LOD 비트맵(작업자에 디코드를 요청한다), 손상 · 미지원 형식으로 확정됐으면 placeholder | 획 = LOD 점 열, 이미지 = LOD 비트맵(`Undecodable` 이면 placeholder) |
| Pdf · Thumbnail | 원본 | `BodyUnavailableException` — 그 페이지를 그리기 전에 원본을 확보하므로 정상 경로에서는 나오지 않는다 |

- **LOD 허용 판정** `RenderTarget.allowsLod` — 매체 종류 전체 분기(포괄 갈래 없음)라 새 매체는 처분을 정해야 컴파일된다.
- **획 점 열** `strokePointsToDraw(element, bodies, lodAllowed)` — 원본 `peek` → 있으면 원본 점 열, 없고 허용이면 LOD 점 열, 아니면 `BodyUnavailableException`. 점 열의 `size` 가 0 이면 그리지 않는다(점 0 개 획). 획 렌더러와 되돌림 강조 기하(§23.4)가 같은 함수를 쓴다.
- **원본 디코드 자리 판정** `RenderTarget.decodesOriginalOffDraw` — 화면(true)은 원본 이미지 비트맵을 그리기 밖 작업자가 디코드하고, PDF · 썸네일(false)은 그리는 자리(매체 스레드)에서 동기로 디코드한다. 매체 종류 전체 분기(포괄 갈래 없음)다.
- **이미지 비트맵** — 원본 `peek` → 있고 화면이면 `ImageBitmapCache.screenOriginal(key, 원본, 문맥의 원본 조회)`(기다리지 않는다 — 문맥의 원본 조회가 요청의 세션 표지라 그 편집 세션이 해제되면 캐시가 요청을 버린다 — `Ready` 면 원본 비트맵, `Pending` 이면 LOD(`Encoded` → `getLod`, `Undecodable` → null → placeholder), `Undecodable` 이면 null → placeholder), 있고 PDF · 썸네일이면 `ImageBitmapCache.get(key, 원본)`(그 자리에서 디코드), 없고 화면이면 LOD, 아니면 `BodyUnavailableException`. LOD 는 어느 경우나 그 자리에서 디코드한다(긴 변 `ImageLod.MAX_DIMENSION` 이하). 디코더 · 디코드 산식은 매체와 무관하게 같다 — 정지 화면의 원본 비트맵과 PDF 의 비트맵이 같다. committed 렌더와 crop 미리보기가 같은 해석 함수를 쓴다(선택 이미지 레이어 · 배치 고스트 · 스포이드 그림도).
- **이미지 디코드 메모리 부족** `RenderTarget.drawsPlaceholderOnOutOfMemory` — 그리는 자리에서 한 디코드 · 축소가 메모리 부족이면 `ImageDecodeOutOfMemoryException` 이 나고, 화면(true — 그 자리에서 디코드하는 것은 LOD 뿐이다)은 placeholder 를 그린 뒤 다음 재기록에서 다시 디코딩하며 PDF · 썸네일(false)은 예외를 그대로 던져 그 출력을 실패로 돌린다 — PDF 는 내보내기 결과 실패, 썸네일은 생성 실패. 매체 종류 전체 분기(포괄 갈래 없음)다. 화면 원본의 디코드 메모리 부족은 작업자가 받아 렌더러에 오지 않는다 — 화면은 LOD 를 계속 그리고, 캐시가 실패를 기억하지 않으므로 다음 재기록의 조회가 다시 요청한다([ADR-0247](../../Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md) 4항). 손상 · 미지원 형식은 메모리 부족이 아니라 어느 매체에서나 placeholder 다 ([ADR-0239](../../Decisions/ADR-0239-원본으로만그리는매체의이미지디코드메모리부족은출력실패다.md)).
- **화면 디코드 실패의 다시 디코딩** — 화면 원본이 손상 · 미지원 형식이면 캐시가 그 원본 키 인스턴스를 기억해 같은 편집 세션에서 다시 디코드하지 않는다(placeholder 로 고정 — 원본이 바뀌지 않으므로 결과가 같다). 화면 원본 디코드 메모리 부족과 화면 LOD 디코드 실패는 기억하지 않아 다음 재기록에서 다시 시도한다. content Canvas 는 §10.2 의 재기록 계기에서만 다시 기록되므로, 가시 페이지가 그대로인 pan · 확대 중에는 다시 시도하지 않고 페이지 넘김 · 편집 · 원본 상주 신호 · 원본 비트맵 준비 신호에서 다시 시도한다 ([ADR-0240](../../Decisions/ADR-0240-콘텐츠Canvas재기록은가시페이지집합과문서변경으로한정한다.md)). PDF · 썸네일은 호출마다 새 캐시라 매번 디코드를 시도한다.
- **원본만 쓰는 매체의 페이지 단위 확보** `pageScopedBodies(bodies, page)` — 그 page 의 획 · 이미지 원본을 `require` 해 쥔 조회를 만든다. 그 조회는 그 page 의 원본만 `peek` 으로 돌려주고(밖의 키는 null) `require` 는 원래 조회에 넘긴다. 얻을 수 없으면 그 page 를 그리기 전에 실패한다. PDF 는 페이지 루프 `renderPagesScoped(pages, bodies, renderPage)` 로 페이지마다 조회를 만들어 넘기고 다음 페이지로 가면 놓는다 — `require` 는 읽은 원본을 저장소에 남기지 않으므로(편집 세션 저장소도 — [Domain Model Spec](../domain-model/domain-model-spec.md) I-BK5) PDF 가 더 쥐는 원본 메모리가 한 페이지분이다(편집 세션 저장소에 이미 상주한 원본은 그대로 남는다). 썸네일은 첫 page 의 조회 하나만 만든다(둘째 page 이후의 본문 항목을 읽지 않는다).
- **진행 중 획** — element 가 아니므로 원본 조회를 거치지 않는다. 절대 점 그대로의 점 열(`StrokePointSource.ofAbsolute`)로 그린다(§18).
- **편집 화면의 원본 조회** — 문맥은 편집 ViewModel 의 위임 조회(`EditorViewModel.bodies` — 지금 설치된 저장소로 위임하는 고정 인스턴스)를 넣는다. 화면 쪽 의존 묶음이 다시 만들어져도 지금 문서의 원본을 본다.
- **원본이 올라온 뒤 · 원본 비트맵이 준비된 뒤의 다시 그리기** — 편집 화면에서 어느 원본이 메모리에 있을지는 원본 상주 관리자가 정한다([Editor Spec](../editor/editor-spec.md) §33). 원본이 올라오면 편집 캔버스가 상주 신호를, 원본 비트맵이 준비되면 캐시의 준비 신호를 그리기 단계에서 읽어 다시 그린다([UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §22) — 렌더러는 그리는 순간의 `peek` 과 캐시 조회 결과만 따르고 신호를 모른다. 정지 화면은 보이는 페이지가 언제나 원본이고 그 원본 비트맵이 결국 준비되므로 원본으로 그려진다([ADR-0217](../../Decisions/ADR-0217-원본상주범위와LOD표시.md) · [ADR-0247](../../Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md)). 원본이 내려간 이미지는 캐시에 원본 비트맵이 남아 있어도 LOD 를 그린다. 화면의 원본 · LOD 선택이 원본 비트맵 준비 여부에 기대므로 "캐시는 파생 데이터라 비워도 화면이 같아야 한다" 는 정지 화면 단위로 읽는다 — 캐시를 비우면 다시 디코드될 때까지의 프레임이 LOD 이고, 정지 화면은 같다.
- **화면 원본 비트맵 보존 범위** — 편집 화면은 가시 페이지의 이미지 전부 · 화면 주축 구간을 양쪽으로 화면 주축 길이 1 개만큼 넓힌 띠에 표시 범위(회전 반영)가 걸친 이미지 · 이미지 배치 고스트를 보존 범위로 캐시에 넘기고, 캐시는 그 원본 비트맵을 LRU 상한 밖에 쥔다(§9.3). 산출은 `originalBitmapRetentionKeys` · `retentionBand` 이고 띠의 기준 구간은 가시 페이지 culling 과 같은 `ViewportCalculator.visibleMainRangeContentPx`(§11.9.1)다.

코드 대응: `app/src/main/java/com/starpiece/typen/core/rendering/BodyResolution.kt:allowsLod` · `app/src/main/java/com/starpiece/typen/core/rendering/BodyResolution.kt:decodesOriginalOffDraw` · `app/src/main/java/com/starpiece/typen/core/rendering/image/cache/ImageBitmapCache.kt:screenOriginal` · `app/src/main/java/com/starpiece/typen/core/rendering/OriginalBitmapRetention.kt:originalBitmapRetentionKeys` · `app/src/test/java/com/starpiece/typen/core/rendering/image/rendering/ImageRendererImplScreenOriginalTest.kt` · `app/src/main/java/com/starpiece/typen/core/rendering/RenderTarget.kt:drawsPlaceholderOnOutOfMemory` · `app/src/main/java/com/starpiece/typen/core/rendering/image/cache/ImageDecodeOutOfMemoryException.kt:ImageDecodeOutOfMemoryException` · `app/src/main/java/com/starpiece/typen/core/rendering/BodyResolution.kt:strokePointsToDraw` · `app/src/main/java/com/starpiece/typen/core/rendering/BodyResolution.kt:pageScopedBodies` · `app/src/main/java/com/starpiece/typen/core/rendering/BodyResolution.kt:renderPagesScoped` · `app/src/test/java/com/starpiece/typen/integration/PageScopedBodiesTest.kt` · `app/src/main/java/com/starpiece/typen/core/rendering/handwriting/rendering/HandwritingRenderer.kt:HandwritingRenderer` · `app/src/main/java/com/starpiece/typen/core/rendering/image/rendering/ImageRendererImpl.kt:ImageRendererImpl` · `app/src/main/java/com/starpiece/typen/presentation/export/PdfExporterImpl.kt:PdfExporterImpl` · `app/src/main/java/com/starpiece/typen/presentation/library/thumbnail/CanvasThumbnailGenerator.kt:CanvasThumbnailGenerator` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt:EditorCanvas`

---

## 27. 문서 렌더와 화면 표시 효과의 경계 [계약]

**규칙**: 렌더 파이프라인(`renderPage` · `renderViewport`)은 **문서 상태만으로 정해지는 그림**을 그리고, 모든 매체(편집 화면 · PDF · 썸네일 · 스포이드 그림)가 그 그림을 공유합니다. **편집 상태 · 뷰 상태가 정하는 표시**는 편집 캔버스의 형제 레이어(§6.1.1)가 렌더 파이프라인 밖에서 그리며 화면에만 나타납니다. 렌더 파이프라인은 매체에 따라 **무엇을 그릴지** 가르지 않습니다 ([ADR-0238](../../Decisions/ADR-0238-렌더파이프라인은문서만그리고화면표시효과는형제레이어가그린다.md)).

**판정 목록**:

| 그림 | 결정 요인 | 자리 |
|---|---|---|
| 용지(흰 페이지 면) · 텍스트 · 손글씨 · 도형 · 이미지 | 문서 상태 | 렌더 파이프라인 — 모든 매체 |
| 디코딩 불가 이미지의 대체 표시(placeholder) | 문서 상태(그 원본이 디코딩되지 않는다) | 렌더 파이프라인 — 모든 매체. 출력물에서 그 자리에 이미지가 있다는 사실을 숨기지 않는다 |
| 페이지 테두리(페이지 chrome — 그림자 없음) | 뷰 상태(캔버스 배경 위에서 페이지를 구분) | page chrome layer — 화면 전용. PDF 는 페이지 박스가, 썸네일은 투명한 페이지 밖과 Library 카드 바탕이 페이지 경계를 드러낸다 |
| 이웃 페이지 사이 간격 | 뷰 상태(화면에서 page 를 잇는 배치) | 그리지 않는 배치 — 페이지 원점 순회(§3.4)가 `renderViewport` 에 넘기는 원점에 든다. 화면 전용이며 PDF · 썸네일은 page 별 표면이라 없다 |
| 선택 하이라이트 · 선택 핸들 · caret · 조합 구간 표지 · 조작 중 프리뷰 · 배치 dim · 배치 고스트 · 되돌림 강조 · 경계 막힘 하이라이트([Editor Spec](../editor/editor-spec.md) §39) | 편집 상태 | 형제 레이어 — 화면 전용 |

**파이프라인 안에 남는 매체 입력의 분류** — 다음은 "무엇을 그릴지" 를 가르지 않으므로 이 규칙을 어기지 않습니다:

- `RenderTarget.allowsLod`(§26) — **원본 선택**. 같은 문서 그림을 원본으로 그릴지 LOD 로 그릴지를 정합니다.
- `RenderTarget.decodesOriginalOffDraw`(§26) — **디코드 자리**. 같은 문서 그림의 원본 비트맵을 그리기 밖에서 준비할지 그 자리에서 디코드할지를 정합니다. 준비 전 화면 프레임은 원본 선택과 같이 LOD 로 그려집니다.
- `RenderTarget.drawsPlaceholderOnOutOfMemory`(§26) — **실패 처리**. 그리는 자리에서 한 디코드의 메모리 부족은 문서 상태가 아니라 기기 상태라, 화면(LOD 디코드)은 placeholder 로 넘겨 다시 그리고 원본으로만 그리는 PDF · 썸네일은 그 출력을 실패로 돌립니다 — 출력물의 대체 표시가 문서 상태만 나타내게 합니다 ([ADR-0239](../../Decisions/ADR-0239-원본으로만그리는매체의이미지디코드메모리부족은출력실패다.md)). 화면 원본 디코드의 메모리 부족은 그리기 밖 작업자가 받아 이 분기에 오지 않습니다(화면은 LOD 유지 — [ADR-0247](../../Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md)).
- `skipElementIds`(§3.3) — **그리기 위임**. 조작 중인 element 를 형제 레이어가 대신 그리는 동안 committed 그림에서 뺍니다(편집 화면 호출만 넘김).
- `RenderMediaContext.dpi` 등 매체 파라미터(§3.2) — **래스터 변환**.

새 화면 표시가 필요하면 형제 레이어로 두며, 렌더 파이프라인에 매체 · 화면 전용 표시 분기를 더하지 않습니다.

코드 대응: `app/src/main/java/com/starpiece/typen/core/rendering/BackgroundRendererImpl.kt:BackgroundRendererImpl` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/PageChromeLayer.kt:PageChromeLayer` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/PageChromeLayer.kt:PageChromeStyle` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/PageChromeLayer.kt:pageChromeScaleState` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `app/src/main/java/com/starpiece/typen/presentation/library/thumbnail/CanvasThumbnailGenerator.kt:CanvasThumbnailGenerator` · `app/src/main/java/com/starpiece/typen/core/rendering/RenderTarget.kt:drawsPlaceholderOnOutOfMemory` · `app/src/test/java/com/starpiece/typen/presentation/export/PdfMediaPageEdgeTest.kt` · `app/src/test/java/com/starpiece/typen/presentation/compose/screens/EditorCanvasPageChromeWiringTest.kt`

---

**문서 종료**
