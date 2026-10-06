# UI Layer - High-Level Design (HLD)

## 1. 문서 정보

| 항목 | 내용 |
|------|------|
| 문서 버전 | v2.0 |
| 작성일 | 2026-05-31 |
| 작성자 | design-architect |
| 상태 | Draft |
| Scope | `presentation/` + `application/` 전반의 조립·통합 뷰 — 상태 흐름(UDF) / 단일 dispatch hub / 레이어 합성 / 모듈 구성 / 조작·표현 path / element ViewModel 통합 / Material 3 chrome / Navigation 진입 |
| 권위 계약 | [Editor Specification v0.11](/Docs/Specs/editor/docunote-editor-spec-v0.11), [Renderer Specification v0.8](/Docs/Specs/renderer/docunote-renderer-spec-v0.8) |

### 1.1 본 문서의 성격

본 HLD 는 **조립·통합 뷰** 입니다. 명령 dispatch 계약은 [Editor v0.11](/Docs/Specs/editor/docunote-editor-spec-v0.11) 이, 좌표·변환 계약은 [Renderer v0.8](/Docs/Specs/renderer/docunote-renderer-spec-v0.8) 이 권위(SSoT)이며, 본 문서는 두 계약의 불변식 / 알고리즘 / 의사코드를 **재명세하지 않고 인용**합니다. 본 문서가 고유하게 담는 것은 두 계약이 명시적으로 위임한 영역 — `presentation/` Composable / ViewModel 이 두 계약을 **어떤 순서로 조립·배치·구독·소비**하는지의 통합 뷰입니다.

[Renderer v0.8 §14](/Docs/Specs/renderer/docunote-renderer-spec-v0.8) 는 "EditorCanvas 가 ViewportCalculator + RenderingPipeline + graphicsLayer + EditorInputLayer 를 어떤 순서로 조립·배치하는지의 통합 뷰 = UI Layer HLD. 좌표·변환 계약 본문(§8.5 / §8.6)은 본 명세 영역이며, HLD 는 이를 재정의하지 않고 참조한다" 로 본 문서의 범위를 위임합니다. 본 문서의 cross-reference 는 단방향(HLD → 두 계약)입니다.

---

## 2. 모듈 개요

### 2.1 목적 및 책임

UI Layer 는 Docunote 의 사용자 인터페이스를 담당합니다. Jetpack Compose 기반의 선언형 UI 와 Material 3 Design System 으로 일관된 경험을 제공하며, 사용자 입력을 도메인 명령(`EditorCommand`)으로 변환하고 도메인 상태를 화면에 표현합니다.

**핵심 책임**:

- Jetpack Compose 선언형 UI + Material 3 (Color / Typography / Shape)
- 단일 `MainActivity` + Compose Navigation 호스팅 (`library` ↔ `editor/{itemId}`)
- `Intent.ACTION_VIEW` deep link 처리 (외부 `.dnote` 진입)
- 도메인 상태 구독(StateFlow `collectAsState`) → 화면 표현
- 사용자 입력 → `EditorCommand` 변환 → 단일 dispatch hub 라우팅
- 화면 측 viewport 합성(graphicsLayer 기반 zoom / pan) + 레이어 합성(Z-order)
- IME 통합(invisible BasicTextField + ImeTextDiff)
- State Hoisting 패턴(UI-only state 의 Composable 소유) 기반 단방향 데이터 흐름(UDF)

**아키텍처 원칙**:

- **Clean Architecture + MVVM**: UI Layer 는 Presentation·Application 영역 — Domain 순수성(Android 타입 비의존)을 침범하지 않습니다.
- **State Hoisting**: UI-only state(InputMode / fingerAsPenEnabled / PenConfig / IME buffer)는 ViewModel 이 아니라 Composable 이 소유합니다(§4.3). 도메인 state(Document / Cursor / Selection)는 `EditorViewModel` 이 소유합니다.
- **Unidirectional Data Flow (UDF)**: State down(StateFlow → Composable), Event up(입력 → EditorCommand → dispatch).
- **단일 명령 dispatch 진입점**: 모든 모델 mutation 은 `EditorViewModel.dispatch(EditorCommand)` 단일 경로로만 발생합니다([Editor v0.11 §1.3 / §11.2](/Docs/Specs/editor/docunote-editor-spec-v0.11) 인용).
- **Single Activity Architecture**: NavHost 기반 destination 전환.

### 2.2 범위

**포함 (In Scope)**:

- EditorScreen(dispatch hub) / EditorCanvas(viewport·레이어 합성) / EditorScreenHost(조립 어댑터)
- 4 시각 Layer(CursorLayer / InkPreviewLayer / ShapeLayer / ImageLayer) + EditorInputLayer(입력)
- ToolbarPanel / 4 Tab(Home / Draw / Insert / Layout) / EditorAppBar / PageThumbnailPanel
- `EditorViewModel`(dispatch hub) + element ViewModel 3(`HandwritingViewModel` / `ShapeViewModel` / `ImageViewModel`)
- Material 3 테마 + 공용 컴포넌트
- AppNavHost / AppRoutes / MainActivity(ACTION_VIEW)
- LibraryScreen 의 NavHost 등록(LibraryScreen 본문은 Library Module)

**제외 (Out of Scope)**:

- 명령 dispatch 계약 본문(`EditorCommand` sealed / dispatch 5-Phase / overlay add·remove·replace 알고리즘) — [Editor v0.11](/Docs/Specs/editor/docunote-editor-spec-v0.11)
- 좌표·변환 계약 본문(5 공간 체인 / 가역 Viewport 변환 INV-A~F / graphicsLayer 인자 도출) — [Renderer v0.8](/Docs/Specs/renderer/docunote-renderer-spec-v0.8)
- LayoutEngine 알고리즘 / RenderingPipeline 합성 알고리즘
- 파일 I/O / `.dnote` 직렬화 / Library 인덱스·썸네일 운용(Data Layer / Library Module)
- 도메인 entity 정적 구조 — Domain Model

### 2.3 도메인 모델 전제 (Page-First)

UI Layer 가 표현·조작하는 문서 구조는 **Page-First 모델** 입니다.

```
Document → Page (sealed: PermanentPage / EphemeralPage)
            ├─ PermanentPage: flow(TextFlow → Paragraph → Run) + overlays(PageElement)
            └─ EphemeralPage: 부모 PermanentPage 흐름의 viewport(flowRange) + overlays.isEmpty()
```

- 텍스트 흐름은 PermanentPage 의 `flow` 가 보유하고, EphemeralPage 는 부모 흐름의 viewport(`flowRange`)만 보유합니다.
- 비텍스트 `PageElement`(StrokeElement / ShapeElement / ImageElement)는 PermanentPage 의 `overlays` 에 존재하며, EphemeralPage 에 overlay 추가 시도는 격상(Promotion) transaction 으로 변환됩니다.
- UI Layer 는 이 구조를 직접 변형하지 않으며, 사용자 의도를 `EditorCommand` 로 표현하여 dispatch 합니다.

---

## 3. 아키텍처 — 모듈 구성

### 3.1 `presentation/` + `application/` 모듈 책임

| 패키지 | 책임 | 주요 의존 |
|--------|------|----------|
| `presentation/compose/screens/` (+ `editor/` `layers/` `library/` `model/`) | EditorScreen(hub) / EditorCanvas / EditorScreenHost / EditorAppBar / AutoSaveEffect / ToolbarPanel / Tab / PageThumbnailPanel / 시각 Layer / EditorInputLayer | `application` ViewModel, `rendering`, `layout`, `domain` |
| `presentation/compose/navigation/` | AppNavHost / AppRoutes — Library ↔ Editor 라우팅 + deep link | Library / Editor screen |
| `presentation/compose/components/`, `theme/` | 공용 Compose 컴포넌트 + Material 3 테마 | — |
| `presentation/compose/util/` | ImeTextDiff(suffix-stripping diff) | `domain` EditorCommand |
| `presentation/rendering/` (+ `util/`) | RenderingPipeline / PageRenderer / sub-renderer / ViewportManager(ViewportCalculator + InputCoordinateResolver) / RenderCache | `domain`(Document / CoordinateSystem / TransformState), `layout` |
| `presentation/layout/` | Presentation 측 layout 보조 | `domain` layout |
| `presentation/handwriting/` (+ `rendering/`) | 손글씨 렌더(HandwritingRenderer) | `domain` handwriting |
| `presentation/shape/`, `image/` (+ `rendering/`, `cache/`) | Shape / Image 렌더 + Bitmap cache | `domain` shape / image |
| `presentation/export/` | PdfExporterImpl / PdfRenderingStack / PdfFormat | `rendering` |
| `presentation/view/` | MainActivity(진입점, ACTION_VIEW) | `navigation` |
| `application/viewmodel/` | EditorViewModel(hub) + HandwritingViewModel / ShapeViewModel / ImageViewModel | `domain` EditorEngine |
| `application/viewstate/` | FormattingViewState / DocumentViewState / EditorViewState / TextInputViewState | `domain` |

### 3.2 의존 방향

UI Layer 내부의 의존 방향은 Clean Architecture 의 상위→하위 규칙을 따릅니다.

```
Composable (presentation/compose)
   │ 입력 → EditorCommand · 상태 collectAsState
   ▼
ViewModel (application/viewmodel)         RenderingPipeline (presentation/rendering)
   │ dispatch → execute                      │ renderViewport / renderPage
   ▼                                          ▼
EditorEngine (domain/editor)              CoordinateSystem · TransformState (domain/layout)
   │
   ▼
LayoutEngine (domain/layout) · Domain entities (domain/document)
```

- Composable 은 `EditorViewModel`(Application) 과 `RenderingPipeline`(Presentation) 에 의존하고, ViewportCalculator / InputCoordinateResolver / RenderingPipeline / LayoutEngine 등은 `EditorDependencies`(DI 공유 묶음)로 cascade 됩니다.
- `EditorViewModel` 은 `EditorEngine`(Domain) 에만 의존하며 Android `ViewModel` adapter 역할만 수행합니다 — 도메인 타입(`Document` / `Cursor` / `Selection` / `ExecutionOutcome`)을 Compose 친화적 `StateFlow` 로 노출합니다.
- 두 계약의 interface(`ViewportCalculator` / `InputCoordinateResolver` / `RenderingPipeline` / `EditorEngine`)는 추상화이며, UI Layer 는 구현체가 아니라 interface 에 의존합니다(DIP).

### 3.3 논리적 책임 모듈과 물리적 패키지

본 문서는 **논리적 책임**(dispatch hub / viewport 합성 / 입력 / 시각 Layer 등) 기준으로 구성을 기술합니다. 현재 일부 Composable 의 물리적 package 선언은 디렉터리 위치와 일치하지 않습니다 — 예: `EditorScreen` 은 `screens/` 디렉터리에 있으나 package 는 `presentation.compose.editor`, `ToolbarPanel` / `PageThumbnailPanel` 은 `compose.toolbar` / `compose.thumbnail` package, 시각 Layer 는 `screens.layers`(Cursor / InkPreview / EditorInputLayer) 와 `editor.layers`(Shape / Image) 로 분산됩니다. 이 package 정돈은 논리적 책임 경계와 무관하며, 본 문서의 모듈 책임 서술은 디렉터리·package 명칭이 아니라 책임 기준입니다.

---

## 4. 상태 흐름 (UDF)

### 4.1 단방향 순환

도메인 ↔ ViewModel ↔ Composable ↔ 입력 ↔ dispatch 의 단방향 순환입니다.

```
도메인 (EditorEngine.execute)
   │ EditorResult(document, cursor, selection, outcome)
   ▼
EditorViewModel (6 StateFlow)
   │ StateFlow.value = 새 인스턴스  +  documentVersion++ (Document 인스턴스 변경 시)
   ▼
Composable (EditorScreen collectAsState → EditorCanvas / ToolbarPanel / CursorLayer)
   │ 사용자 입력 (IME onValueChange · onPreviewKeyEvent · EditorInputLayer pointer · toolbar callback)
   ▼
EditorCommand 변환 (ImeTextDiff · key 매핑 · 역변환+hit test · UI callback)
   │ editorViewModel.dispatch(EditorCommand)
   ▼
도메인 (EditorEngine.execute) — 순환 닫힘
```

dispatch 5-Phase 의사코드와 `EditorResult` 구조는 [Editor v0.11 §11.2](/Docs/Specs/editor/docunote-editor-spec-v0.11) 가 정의합니다. 본 절은 그 dispatch 가 **어느 입력 path 에서 호출되어 어느 StateFlow 를 갱신하고 어느 Composable 을 recompose 하는지** 의 배선 통합 뷰입니다.

### 4.2 6 StateFlow 소비처 매트릭스

`EditorViewModel` 은 6 StateFlow 를 보유합니다([Editor v0.11 §11.2](/Docs/Specs/editor/docunote-editor-spec-v0.11) 의 StateFlow 정의 인용). 각 StateFlow 의 소비처는 다음과 같습니다.

| StateFlow | 의미 | 주요 소비처 (Composable) |
|-----------|------|--------------------------|
| `document` | 현재 Document(immutable copy) | EditorCanvas(renderViewport 입력) / CursorLayer / element Layer / `deriveFormattingViewState` |
| `cursor` | 현재 Cursor(PageId / ParagraphId / charOffset) | CursorLayer(caret 표현) / EditorInputLayer(targetPageId) / `deriveFormattingViewState` |
| `selection` | 현재 Selection(anchor / focus) | **현재 미소비**(EditorScreen `collectAsState` 0, selection 영역 시각화·range derive 미배선). 목표 소비처: selection 영역 시각화(renderViewport 합성 — 식별자→RectEMU 좌표 query 는 [Renderer v0.8 §13](/Docs/Specs/renderer/docunote-renderer-spec-v0.8) 의 LayoutEngine `resolveSelectionBounds` 위임, 영역 시각화 합성 자체는 renderer-spec 미명세·목표) + selection-range 서식 derive([Editor v0.11 §11.4](/Docs/Specs/editor/docunote-editor-spec-v0.11)). §11 괴리 맵 G8 |
| `documentVersion` | Document 인스턴스 변경 counter | AutoSaveEffect(저장 trigger) / recomposition 강제 신호 |
| `lastOutcome` | 직전 dispatch 의 ExecutionOutcome | EditorScreen Snackbar(`LaunchedEffect(lastOutcome)`) |
| `pendingFormat` | collapsed-selection 서식 토글 transient | `deriveFormattingViewState`(toolbar overlay) |

EditorCanvas 는 `document`(non-null) / `cursor`(Composable 파라미터 `cursor: Cursor? = null` — nullable) 를 인자로 받아 변경 시 RenderingPipeline 으로 다시 그립니다. EditorScreen 이 ViewModel 의 `document` / `cursor` 두 StateFlow 를 구독하여 EditorCanvas 에 전달하며([Editor v0.11 §11.3](/Docs/Specs/editor/docunote-editor-spec-v0.11) 인용 — 현재 document / cursor 2개 구독, selection 미구독), `selection` 의 구독·시각화는 현재 미배선이고 목표 소비처는 위 매트릭스의 selection 행(G8)과 같습니다. (ViewModel 의 `cursor` StateFlow 자체는 non-null `StateFlow<Cursor>`(§11.2)이며, EditorCanvas Composable 파라미터만 nullable 기본값을 가집니다.)

### 4.3 State Hoisting 의 SSoT 경계

**UI-only state 는 Composable 이 소유하고, 도메인 state 는 ViewModel 이 소유** 합니다. 이 경계가 Clean Architecture 의 Domain 순수성(UI 모드 상태가 Domain 에 침투하지 않음)을 보장합니다.

| State | 소유 위치 | 보존 메커니즘 |
|-------|----------|----------------|
| InputMode (TextInput / HandwritingInput / ShapeDrawing) | EditorScreen Composable | `rememberSaveable(stateSaver = InputModeSaver)` |
| fingerAsPenEnabled | EditorScreen Composable | `rememberSaveable` (Boolean 기본 Saver) |
| PenConfig | EditorScreen Composable | `rememberSaveable(stateSaver = PenConfigSaver)` |
| IME buffer (TextFieldValue) | EditorScreen Composable | `rememberSaveable(stateSaver = TextFieldValue.Saver)` |
| Document / Cursor / Selection | EditorViewModel | StateFlow(immutable copy 패턴) |

EditorScreen 이 hoist 한 UI-only state 는 ToolbarPanel / EditorCanvas / EditorInputLayer / InkPreviewLayer 로 cascade 되며, 변경 callback 이 상위(EditorScreen)로 올라옵니다(State down, Event up). process death / configuration change 시 `rememberSaveable` 이 복원합니다.

### 4.4 documentVersion 정책

`documentVersion` 은 dispatch 경로에서 `EditorResult.document` 가 직전 인스턴스와 referential equality(`!==`)를 갖지 않을 때만 1 증가합니다. immutable copy-on-write 정책상 mutation 이 발생하면 항상 새 인스턴스가 산출되므로, referential equality 비교만으로 정확히 판정됩니다. cursor / selection 만 변경된 `MoveCursor` / `ExtendSelection` dispatch 에서는 불변입니다. `setDocument`(전체 Document 치환) 경로 역시 `documentVersion` 을 referential-equality 가드 무관하게 ++ 증가시킵니다(신규 Document 인스턴스 신호 — 단 UndoStack 은 불변, §10.2 와 정합). `documentVersion` 의 단조증가는 AutoSaveEffect / RenderingPipeline 등 외부 구독자의 trigger signal 입니다([Editor v0.11 §11.2](/Docs/Specs/editor/docunote-editor-spec-v0.11) 인용).

### 4.5 derived state

toolbar 가 표시하는 현재 서식 상태는 ViewModel 보유 state 가 아니라 EditorScreen 의 derive 결과입니다.

```
formattingState = remember(document, cursor, pendingFormat) {
    deriveFormattingViewState(document, cursor, pendingFormat)
}
```

`deriveFormattingViewState` 는 cursor 위치의 Run 단위 서식을 도출하고 pendingFormat 을 overlay 하는 EditorScreen private function 입니다([Editor v0.11 §11.4](/Docs/Specs/editor/docunote-editor-spec-v0.11) 가 derive 정책의 권위 — 본 절은 derive 가 Composable recomposition 단위로 일어나는 배선 위치만 기술).

---

## 5. dispatch hub (EditorScreen)

### 5.1 단일 hub 원칙

`EditorViewModel.dispatch` 는 유일한 mutation 진입점입니다([Editor v0.11 §1.3 / §11.2](/Docs/Specs/editor/docunote-editor-spec-v0.11) 인용). 모든 사용자 입력 표면은 EditorScreen 안에서 `EditorCommand` 로 변환되어 이 단일 hub 로 dispatch 됩니다. dispatch 를 우회한 Document 직접 치환은 Undo / Redo / snapshot / Auto-save 통합을 손실시킵니다. `setDocument` 의 정당 용처는 전체 Document 신규 인스턴스 치환(`.dnote` 로드 / 새 문서 / 다른 문서 전환) 한 곳뿐입니다.

### 5.2 입력 표면 → EditorCommand 라우팅

EditorScreen 이 단일 hub 임을 보여주는 라우팅입니다. dispatch 5-Phase(pending format 해제·소비 + execute + StateFlow 갱신) 본문은 [Editor v0.11 §11.2](/Docs/Specs/editor/docunote-editor-spec-v0.11) 가 정의하며, 본 표는 "어느 입력 표면이 어느 EditorCommand 를 어디서 dispatch 하나" 의 배선입니다.

| 입력 표면 | 위치 | 변환 | dispatch 되는 EditorCommand |
|-----------|------|------|------------------------------|
| 하드웨어 키보드 | EditorScreen `onPreviewKeyEvent` | 영문/숫자/특수문자 → 문자, 제어키 → 명령 | `InsertText` / `DeleteBackward` / `DeleteForward` / `InsertParagraphBreak` / `MoveCursor` |
| IME(소프트 키보드 / 한글) | invisible BasicTextField `onValueChange` | `computeImeTextDiff` → `toEditorCommands` forEach | `InsertText` / `DeleteBackward` / `DeleteForward` (+ Replace 분해) |
| 터치/스타일러스 (캔버스) | EditorInputLayer pointer | 역변환 + hit test (§7) | `MoveCursor`(tap) / `AddOverlay`(stroke·shape — element VM 경유) |
| toolbar 서식 버튼 | ToolbarPanel callback | UI 이벤트 → 서식 patch | `ApplyTextFormat` / `ApplyParagraphFormat` |
| toolbar Insert / 페이지 액션 | Tab / dialog callback | UI 이벤트 → 명령 | `AddOverlay`(image — ImageVM 경유) / `InsertNewPageAfter` / `SplitPageAtCursor` / `MergeAdjacentPages` / `ApplyPageSettings` |
| element 조작(이동·리사이즈·회전·스타일) | (조작 path 활성화 시 — §7.4) | 완성 element 산출(element VM) | `ReplaceOverlay` *(목표 — 현 미배선, §11 G4)* |
| Undo / Redo / Snackbar 트리거 외 chrome | AppBar / shortcut | UI 이벤트 → 명령 | `Undo` / `Redo` |

표의 명령 중 `ReplaceOverlay` 는 [Editor v0.11 §11.1](/Docs/Specs/editor/docunote-editor-spec-v0.11) 의 목표 command 이며 현 `EditorCommand` sealed 에 미배선입니다(§11 G4). 그 외 행은 모두 현재 배선된 dispatch 입니다.

### 5.3 IME 통합

IME 활성화 anchor 는 EditorScreen 의 invisible BasicTextField(`Modifier.size(1.dp).alpha(0f)`)입니다. 사용자 tap 시 `imeFocusRequester.requestFocus()` + IME show 로 활성화하고, `imeTextFieldValue` 를 빈 값으로 reset 합니다. `onValueChange` 본문은 `computeImeTextDiff(old, new)` → `toEditorCommands().forEach { dispatch(cmd) }` → `imeTextFieldValue = newValue` 의 dispatch chain 입니다. composing 상태 전이(`TextFieldValue.composition` non-null ↔ null)는 `notifyComposingStateChanged(Boolean)` 로 ViewModel 에 알려 Undo group 을 묶습니다. 외장 키보드의 navigation/control 키는 `onPreviewKeyEvent` 가 composing commit guard(`composition = null` 강제)로 먼저 처리합니다. IME 아키텍처(invisible BasicTextField + ImeTextDiff + composing Undo group)의 계약 본문은 [Editor v0.11 §2.3 / §9](/Docs/Specs/editor/docunote-editor-spec-v0.11) 가 정의하며, 본 절은 그 컴포넌트가 hub 에 결선되는 배선 위치만 기술합니다.

### 5.4 ExecutionOutcome → Snackbar

EditorScreen 은 `lastOutcome` StateFlow 를 구독하여 `LaunchedEffect(lastOutcome)` 안에서 실패 outcome(`PromotionFailed` / `SplitFailed` / `MergeFailed`)만 Snackbar 로 표시하고, `Success` / `NoOp` / informational outcome 은 silent 처리합니다. Snackbar 표준 정책 매트릭스는 [Editor v0.11 §13.1.1](/Docs/Specs/editor/docunote-editor-spec-v0.11) 가 정의하며(Presentation 영역, informational), 본 절은 `lastOutcome → SnackbarHost` 결선이 EditorScreen 에 위치함을 기술합니다.

### 5.5 element ViewModel 경유 dispatch

stroke / shape / image 의 overlay 추가는 element ViewModel(`HandwritingViewModel` / `ShapeViewModel` / `ImageViewModel`)이 완성된 `PageElement` 를 산출한 뒤 내부에서 `editorViewModel.dispatch(...)` 로 dispatch 합니다(§8). element VM 도 단일 hub 를 경유하므로 dispatch SSoT 가 유지됩니다.

---

## 6. 레이어 합성 (EditorCanvas)

### 6.1 합성 구조

화면 측 Compose 레이어는 **outer Box (viewport) → inner Box (graphicsLayer) → {content Canvas + content-anchored sub-Box}** + outer Box 직접 자식 EditorInputLayer 구조로 합성됩니다([Renderer v0.8 §6.1.1](/Docs/Specs/renderer/docunote-renderer-spec-v0.8) 의 합성 모델 인용). content px ↔ screen px 의 zoom / pan 변환은 inner Box 의 `Modifier.graphicsLayer` 가 GPU layer 수준에서 단독 전담하며, content Canvas / sub-Box 본문은 zoom / pan 을 모르는 content px 공간에서 그립니다.

| 레이어 | 책임 | 좌표계 |
|--------|------|--------|
| outer Box (viewport) | viewport size 측정(`onSizeChanged`) + gesture 흡수(`awaitEachGesture` — 1-finger pan / 2-finger pinch zoom+pan) | screen px |
| inner Box (graphicsLayer) | `requiredSize(padded)` + `graphicsLayer(scale, translation, TransformOrigin(0,0))` — content px → screen px GPU 합성 | content px → screen px |
| content Canvas | Document content 출력(`renderViewport`). content origin 정합 후 그리기 | content px (zoom 무관) |
| content-anchored sub-Box | Cursor / InkPreview / Shape handle / Image handle Layer. content origin 정합 | content px (zoom 무관) |
| EditorInputLayer | pointer 좌표 → page-local EMU 역변환. graphicsLayer **외부**, outer Box 직접 자식 | screen px → page-local EMU |

좌표 공간 5 체인 / 정변환 2단계 분리 / 역변환 단일 함수 합성([Renderer v0.8 §8.5](/Docs/Specs/renderer/docunote-renderer-spec-v0.8)), 가역 Viewport 변환 INV-A~F([Renderer v0.8 §8.6](/Docs/Specs/renderer/docunote-renderer-spec-v0.8)), PageViewport / ViewportCalculator / InputCoordinateResolver([Renderer v0.8 §11.8 / §11.9](/Docs/Specs/renderer/docunote-renderer-spec-v0.8))의 계약 본문은 모두 Renderer 명세 영역이며, 본 절은 EditorCanvas 가 이를 조립하는 순서만 기술합니다.

### 6.2 조립 순서

EditorCanvas 의 조립 순서는 다음과 같습니다.

1. `viewportCalculator.getPageViewports(document, scrollOffsetY = transform.offsetY, transformState, viewportSize)` 로 `List<PageViewport>` 산출.
2. outer Box: `onSizeChanged` 로 viewport size 측정 + `awaitEachGesture` 로 gesture 흡수 → `TransformState.zoom` / `pan` 갱신 후 `viewportCalculator.constrainTransform` 으로 clamp.
3. inner Box: `requiredSize(padded)` + `graphicsLayer(scale, translation, TransformOrigin(0,0))`.
4. content Canvas: content origin 정합 후 `renderingPipeline.renderViewport(canvas, document, viewportPages, mediaContext)`.
5. content-anchored sub-Box: content origin 정합 후 시각 Layer(InputMode 분기 CursorLayer + always-on InkPreviewLayer / ShapeLayer / ImageLayer) 배치.
6. EditorInputLayer: outer Box 직접 자식(graphicsLayer 외부)으로 always-on 배치, `transformStateProvider = { transformState }` 로 매 invoke fresh read.

### 6.3 Z-order

| 레이어 | Z | 책임 |
|--------|:-:|------|
| content Canvas (Background / TextFlow / overlays) | 0~2 | RenderingPipeline.renderViewport 합성(zOrder ascending) |
| InkPreviewLayer | 2 | live stroke preview |
| ShapeLayer | 2.5 | 도형 live preview + 선택 핸들 |
| ImageLayer | 2.7 | 선택 이미지 편집 핸들 |
| CursorLayer | 3 | blinking caret(TextInput 모드) |
| EditorInputLayer | (graphicsLayer 외부) | pointer 입력(항상 활성) |

CursorLayer 가 top(Z=3) 인 것은 caret 이 도형/이미지 핸들 위에 표시되어야 하기 때문입니다. ShapeLayer / ImageLayer 는 `transformState = TransformState.IDENTITY` 로 호출됩니다 — 두 Layer 는 이미 inner Box(graphicsLayer) 의 transform 영역 안에 배치되므로, Layer 본문이 자체 Canvas Transform 을 추가 적용하면 zoom/pan 이 이중 적용됩니다. `IDENTITY` 인자가 Layer 본문의 자체 변환을 short-circuit 하여 이중 적용을 차단합니다.

### 6.4 현재 상태 vs 목표 계약 대비

[Renderer v0.8 §6.1.1 / §8.6](/Docs/Specs/renderer/docunote-renderer-spec-v0.8) 의 graphicsLayer 인자 도출(INV-B) / paddedSize 일원화(INV-C) / origin 봉인(INV-D)은 "정변환 산출을 `TransformState` 로 수렴시키는 목표 계약" 으로 명시됩니다. 현재 EditorCanvas 의 합성 구조는 목표 계약과 **구조적으로 일치**(outer/inner Box + graphicsLayer + content Canvas + sub-Box + 외부 EditorInputLayer)하나, graphicsLayer **인자 산출 위치** 가 다릅니다.

| 항목 | 현재 구조 (EditorCanvas 본문 산출) | 목표 구조 (TransformState 도출) |
|------|-----------------------------------|----------------------------------|
| graphicsLayer 인자(scale / translation / padded / origin offset) | EditorCanvas 본문이 `translationX = (-offsetX - visibleW) * scale` 등 산식을 직접 산출 | `transformState.graphicsLayerSpec(viewportSize, dpi)` 가 도출(Float 스칼라만 반환), EditorCanvas 산식 재구현 0 |
| visibleW/H · paddedInner | EditorCanvas 본문이 `visibleW = viewportW / scale` + `paddedInner = cumW + 2*visibleW` 산출 | 단일 산출점(`TransformState`)에서만 산출, 분산 재계산 금지 |
| TransformOrigin | EditorCanvas 가 `TransformOrigin(0f, 0f)` 명시 + 입력 역변환 경로의 origin provider 잔존 | origin=0 고정 계약 + origin fraction provider 폐기 |

content Canvas size 의 SSoT 는 `ViewportCalculator.computeCumulativeContentHeightPx` / `computeCumulativeContentWidthPx` 입니다([Renderer v0.8 §6.1.1 / §11.9](/Docs/Specs/renderer/docunote-renderer-spec-v0.8)). 현재·목표의 정적 대비는 §11 괴리 맵(G1~G3)에 정리합니다.

---

## 7. 조작 / 표현 path

### 7.1 두 path 의 직교 분담

[Editor v0.11 §5.5](/Docs/Specs/editor/docunote-editor-spec-v0.11) 는 "Domain 은 element 좌표를 해석하지 않는다", [Renderer v0.8 §8.6.4](/Docs/Specs/renderer/docunote-renderer-spec-v0.8) 는 "그 EMU 좌표를 Presentation 이 5 공간 체인으로 변환·합성한다" 로 두 path 의 책임을 직교 분담합니다(인용). UI Layer 는 이 두 path 의 아키텍처적 위치를 조립합니다.

### 7.2 조작 path (입력 → 모델)

```
EditorInputLayer (pointer, screen px)
   │ awaitEachGesture body: firstDown.type + inputMode 분기 routing
   ▼
InputCoordinateResolver.contentPixelToPageLocalEMU (역변환, transformStateProvider 인자)
   │ screen px → content px (TransformState.screenToContent) → page-local EMU (CoordinateSystem.pixelToEMU)
   ▼
hit test (LayoutEngine.hitTestText / hitTestOverlay  또는  element VM 의 findImageAt / hitTest)
   │
   ▼
editorViewModel.dispatch(EditorCommand)  또는  element VM 경유 dispatch
```

역변환은 `TransformState.screenToContent`(origin=0, INV-D) + `CoordinateSystem.pixelToEMU` 의 단일 함수 합성입니다([Renderer v0.8 §8.5.1 / §11.9](/Docs/Specs/renderer/docunote-renderer-spec-v0.8) 인용). EditorInputLayer 가 graphicsLayer 외부(outer Box 직접 자식)에 있으므로 pointer 좌표는 raw screen px(viewport 좌표)이며, 역변환의 진입점이 됩니다([Renderer v0.8 §8.6.3](/Docs/Specs/renderer/docunote-renderer-spec-v0.8) 인용).

EditorInputLayer 의 단일 `awaitEachGesture` body 가 `firstDown.type`(Stylus / Eraser / Touch / Mouse) + `inputMode`(TextInput / HandwritingInput / ShapeDrawing) + `fingerAsPenEnabled` 분기로 routing 을 결정하는 것이 입력 routing 의 SSoT 입니다.

### 7.3 표현 path (모델 → 화면)

```
도메인 Document
   │ EditorViewModel.document StateFlow
   ▼
EditorCanvas
   │ RenderingPipeline.renderViewport (Background → TextFlow → overlays zOrder)
   ▼
content Canvas (sub-renderer 합성)   +   content-anchored sub-Box (caret / handle Layer)
```

caret / handle 은 sub-Box 의 CursorLayer / ShapeLayer / ImageLayer 가 `LayoutEngine.resolveCaretPosition` + `PositionCalculator` 로 page-local EMU → content px 변환하여 표현합니다. renderViewport 합성 순서 / sub-renderer 분배의 계약은 [Renderer v0.8 §3 / §4 / §5](/Docs/Specs/renderer/docunote-renderer-spec-v0.8) 영역입니다.

### 7.4 조작 path 의 dispatch 시점 규약 (gesture 경계)

element 이동·리사이즈·회전 같은 드래그 조작의 dispatch 시점 규약은 **gesture 경계 단일 dispatch** 입니다 — 드래그 중에는 dispatch 0, 드래그 종료(onDragEnd) 시점에 완성 element 를 `ReplaceOverlay` 로 1회 dispatch 합니다. [Editor v0.11 §11.1](/Docs/Specs/editor/docunote-editor-spec-v0.11) 가 command 형태(`ReplaceOverlay`)와 undo 정책을 정의하고, 드래그 라이프사이클 동안 누적된 단일 조작이 1 transaction = 1 Undo entry 로 묶이는 시점 규약을 UI Layer 가 담습니다. 드래그 중간 상태는 element VM 의 live state(StateFlow)로 시각 preview 만 하고 모델은 변경하지 않습니다.

### 7.5 element 입력 · ContextMenu 의 구조적 자리

조작 path 의 element 선택/조작 입력은 EditorInputLayer 의 routing 분기에, 선택 element 의 ContextMenu 는 sub-Box / chrome 에 들어설 구조적 자리를 갖습니다. 현재 EditorInputLayer 의 routing 은 tap(MoveCursor) / stroke(AddOverlay) / shape(AddOverlay) / image insert(AddOverlay) 를 배선하고 있으며, element select / handle grab → resize·rotate / onDragEnd → ReplaceOverlay 분기와 선택 element ContextMenu 는 §11 괴리 맵(G4~G6)에 정적 대비로 정리합니다.

---

## 8. element ViewModel 통합

### 8.1 element VM 의 책임 경계

element ViewModel 3 종은 좌표 산술 + 완성 element 산출을 담당하고, `EditorViewModel` 은 dispatch SSoT 입니다([Editor v0.11 §14](/Docs/Specs/editor/docunote-editor-spec-v0.11) 책임 표 인용 — "완성 element 산출 = Presentation·Application, id 매칭 swap 실행 = Editor").

| element VM | live state | 완성 시점 | dispatch 되는 EditorCommand |
|------------|------------|-----------|------------------------------|
| `HandwritingViewModel` | `liveStrokePoints` | endLiveStroke(stroke commit) | `AddOverlay`(StrokeElement) / `RemoveOverlay`(Eraser — hit element 별 개별 dispatch) |
| `ShapeViewModel` | `liveShapeState` + `selectedShapeElement` | commitShape(drag up, 최소 크기 검증) | `AddOverlay`(ShapeElement) / `RemoveOverlay`(deleteSelectedShape) |
| `ImageViewModel` | `selectedImageElement` | insertImage(SAF picker) | `AddOverlay`(ImageElement) / `RemoveOverlay`(deleteSelectedImage) |

세 VM 모두 `RemoveOverlay` 도 dispatch 합니다(삭제·Eraser — [Editor v0.11 §5.4](/Docs/Specs/editor/docunote-editor-spec-v0.11) 인용). `ReplaceOverlay`(element 조작 종착)는 transform path 가 있는 Image / Shape 2 VM 한정이며 StrokeElement 는 제외됩니다([Editor v0.11 §5.5](/Docs/Specs/editor/docunote-editor-spec-v0.11) 인용) — 현 미배선(§11 G4).

### 8.2 결선 매트릭스

```
EditorInputLayer (stroke / shape pointer)        EditorScreenHost / Tab (image picker)
   │ startLiveStroke / continueLiveStroke /          │ insertImage
   │ endLiveStroke (HandwritingViewModel)            ▼
   │ startDrawing / drag / commitShape (ShapeVM)   ImageViewModel
   ▼                                                  │
HandwritingViewModel / ShapeViewModel               │
   │ 완성 element 산출                                │
   └──────────────┬──────────────────────────────────┘
                  ▼
        editorViewModel.dispatch(EditorCommand.AddOverlay(pageId, element))
                  ▼
        EditorEngine.execute — AddOverlay (EphemeralPage 입력 시 격상 atomic transaction 트리거)
```

- element VM 은 `EditorViewModel` 만 의존합니다(단일 dispatch 진입점). Document 를 직접 치환하지 않습니다.
- AddOverlay 는 EphemeralPage 입력 시 격상(Promotion)을 트리거할 수 있으며, 격상 atomic transaction / OverlayAddResult 는 [Editor v0.11 §5.1 / §5.2](/Docs/Specs/editor/docunote-editor-spec-v0.11) 영역입니다.
- overlay 제거(Eraser / Image delete / Shape delete)는 `RemoveOverlay`, element 조작(이동·리사이즈·회전·스타일)은 완성 element 의 `ReplaceOverlay` 로 dispatch 하는 것이 정합 정책입니다([Editor v0.11 §5.4 / §5.5](/Docs/Specs/editor/docunote-editor-spec-v0.11) 인용). overlay 본문(image bitmap / stroke path / shape geometry)의 렌더링은 RenderingPipeline.renderViewport(content Canvas)가 담당하고, element Layer 는 편집 핸들 표현만 담당합니다.

---

## 9. Material 3 테마 + chrome

### 9.1 테마

UI Layer 는 Material 3 Design System(`presentation/compose/theme`)을 적용합니다 — Color Scheme(Light / Dark) / Typography(Material 3 Type Scale) / Shape. 텍스트 렌더링용 폰트는 앱 내장 폰트(Noto Sans CJK KR / Noto Serif CJK KR / Noto Sans Mono)이며, chrome(toolbar / dialog / appbar) 의 Compose Typography 와 캔버스 텍스트 렌더의 Typeface 는 책임이 분리됩니다(캔버스 텍스트 Typeface 는 RenderingPipeline 의 FontResolver 영역).

### 9.2 chrome 구성

| chrome | 책임 |
|--------|------|
| EditorAppBar | 문서 제목 / Up navigation / PDF Export overflow |
| ToolbarPanel | 우측 도구 패널 — TabRow(Home / Draw / Insert / Layout) + 탭별 콘텐츠 |
| HomeTab | 서식(Bold / Italic / Underline / Strikethrough / Color) / 정렬 / 폰트 |
| DrawTab | PenConfig(PenType / color / width) / InputMode 전환 / fingerAsPen 토글 |
| InsertTab / LayoutTab | 이미지·도형 삽입 / 페이지 설정 |
| PageThumbnailPanel | 좌측 페이지 썸네일 + 선택 |
| SnackbarHost | `lastOutcome` 실패 outcome 안내(§5.4) |

chrome 의 입력은 callback 으로 EditorScreen 의 dispatch hub 또는 hoisted state 갱신으로 연결됩니다(State down, Event up). chrome 의 시각 디자인 정합은 별도 영역입니다.

---

## 10. Navigation / 진입

### 10.1 단일 Activity + Compose Navigation

UI Layer 는 단일 `MainActivity` + Compose Navigation 패턴을 채택합니다. `AppNavHost` 가 `NavController` + `NavHost` 를 정의하고 두 destination 을 라우팅합니다.

| Route | Destination | Argument | Scope |
|-------|-------------|----------|-------|
| `library` (start) | `LibraryScreen` | — | LibraryViewModel scope |
| `editor/{itemId}` | `EditorScreenHost` | `itemId: String` | EditorScope(EditorDependencies + EditorViewModel) |

- LibraryScreen 본문은 Library Module 의 Composable 이고, NavHost 등록·라우팅은 UI Layer 책임입니다.
- `MainActivity` 가 `Intent.ACTION_VIEW`(외부 `.dnote` 진입)를 수신하면 intent 를 `pendingViewIntent`(StateFlow)로 hoist 만 하고, `AppNavHost` 가 이를 collect 하여 `LibraryRepository.importFromStream` 으로 내부 복사 후 `editor/{itemId}` 를 library start destination 위에 push 합니다(백스택 `[library, editor]`). Up navigation 시 LibraryScreen 으로 이동합니다.
- Editor 진입마다 신규 EditorScope 가 생성되어 `EditorViewModel` 이 destination 라이프사이클에 묶이고, Up navigation 시 자동 dispose 됩니다.

### 10.2 EditorScreenHost 조립 순서

`EditorScreenHost` 는 load → 의존성 조립 → ViewModel 주입 → 상태 적용 → AutoSaveEffect → EditorScreen 조립의 어댑터입니다.

1. `produceState` 로 LibraryItem 조회(`LibraryRepository.get`) + `FileManager.readStream` → `DocumentSerializer.deserialize` 로 Document 본문 load(Document Management Module).
2. `EditorScope.get { parametersOf(document) }` 로 `EditorDependencies`(positionCalculator / layoutEngine / renderingPipeline / viewportCalculator / inputCoordinateResolver 등 14 필드) 조립.
3. `koinViewModel { parametersOf(editorDeps) }` 로 `EditorViewModel` 단일 주입.
4. `setDocument(document, initialCursor, initialSelection)` (load-only — 전체 Document 신규 인스턴스 치환 한 곳. setDocument 도 documentVersion 을 ++ 증가시키되 UndoStack / RedoStack 은 불변) + load-time 전체 layout 계산. 전체 layout 계산의 계약 API 는 [LayoutEngine v0.4](/Docs/Specs/layout-engine/docunote-layout-engine-spec-v0.4) / [Editor v0.11 §2.2](/Docs/Specs/editor/docunote-editor-spec-v0.11) 의 `layoutEngine.layoutDocument(document): Document` 입니다 (자동 EphemeralPage 생성·소멸 반영 Document 반환). 현 코드는 deprecated `layoutEngine.calculateLayout(document)`(Unit 반환, `replaceWith = layoutDocument`) wrapper 를 호출하는 잔존 상태이며, `calculateLayout` → `layoutDocument` 전환 + layout 결과 Document 의 setDocument 환류는 목표입니다.
5. `AutoSaveEffect(editorViewModel, libraryRepository, item, applicationScope)` — `documentVersion` 구독 → Channel.CONFLATED + debounce 2초 + onPause / onDispose flush. load 시점 자동 저장은 `documentVersion` StateFlow 의 초기 emission 을 무시하는 `.drop(1)` 가 회피합니다([Editor v0.11 §12](/Docs/Specs/editor/docunote-editor-spec-v0.11) 인용).
6. `Scaffold` + `EditorAppBar` + `EditorScreen` 조립.

AutoSaveEffect 의 계약(documentVersion 구독 / `.drop(1)` 초기값 무시 / debounce / flush)은 [Editor v0.11 §12](/Docs/Specs/editor/docunote-editor-spec-v0.11) 가 정의하며, 실제 atomic write / SHA-256 체크섬은 Document Management Module 영역입니다.

---

## 11. 현재 코드 ↔ 목표 계약 괴리 맵

본 절은 두 계약(목표)과 현재 코드의 정적 대비입니다. §6.4 의 합성 모델 대비를 포함하여, 두 계약이 "목표 계약" 으로 명시한 부분과 현재 구조의 차이를 한눈에 정리합니다.

| # | 항목 | 현재 구조 | 목표 구조 | 계약 근거 |
|---|------|-----------|-----------|-----------|
| G1 | graphicsLayer 인자 산출 | EditorCanvas 본문이 `translation = (-offsetX - visibleW) * scale` 등 직접 산출 | `TransformState.graphicsLayerSpec(viewportSize, dpi)` 도출 — EditorCanvas 산식 재구현 0 | [Renderer v0.8 §6.1.1 / §8.6.2 INV-B](/Docs/Specs/renderer/docunote-renderer-spec-v0.8) |
| G2 | visibleW/H · paddedSize SSoT | EditorCanvas 본문이 `visibleW = viewportW / scale` + `paddedInner = cumW + 2*visibleW` 산출 | 단일 산출점(`TransformState`)만 산출, 분산 재계산 금지 | [Renderer v0.8 §8.6.2 INV-C](/Docs/Specs/renderer/docunote-renderer-spec-v0.8) |
| G3 | origin=0 봉인 + provider | `TransformOrigin(0f, 0f)` 명시 + 입력 역변환 경로 origin provider 잔존 | origin=0 고정 계약 + origin fraction provider 폐기 | [Renderer v0.8 §8.6.2 INV-D / §11.9.2](/Docs/Specs/renderer/docunote-renderer-spec-v0.8) |
| G4 | ReplaceOverlay 종착 | element 조작의 mutation 종착(`ReplaceOverlay`) 미배선 | element 이동·리사이즈·회전·스타일 → 완성 element `ReplaceOverlay` dispatch | [Editor v0.11 §5.5 / §11.1](/Docs/Specs/editor/docunote-editor-spec-v0.11) |
| G5 | element 선택/조작 입력 배선 | EditorInputLayer routing 은 tap / stroke / shape / image insert 만 | tap → select / handle grab → resize·rotate / onDragEnd → ReplaceOverlay 1 dispatch(§7.4) | [Editor v0.11 §11.1](/Docs/Specs/editor/docunote-editor-spec-v0.11) + [Renderer v0.8 §11.9](/Docs/Specs/renderer/docunote-renderer-spec-v0.8) |
| G6 | 선택 element ContextMenu | 캔버스 ContextMenu 미배선 | 선택 element 롱프레스/우클릭 ContextMenu + chrome 조작 callback(§7.5) | (UI Layer 조립 영역) |
| G7 | 가역성 / 시각 회귀 검증 | EditorCanvas round-trip / 골든 검증 미비 | round-trip property + renderPage Bitmap 골든 + graphicsLayer 2층 검증 | [Renderer v0.8 §7.2 / §8.6.2 INV-E](/Docs/Specs/renderer/docunote-renderer-spec-v0.8) |
| G8 | selection 소비 | `selection` StateFlow 미소비(EditorScreen `collectAsState` 0, 영역 시각화·range derive 미배선) | selection 영역 시각화(renderViewport 합성) + selection-range 서식 derive | [Editor v0.11 §11.4](/Docs/Specs/editor/docunote-editor-spec-v0.11)(range derive) + [Renderer v0.8 §13](/Docs/Specs/renderer/docunote-renderer-spec-v0.8)(식별자→RectEMU 좌표 query 는 LayoutEngine `resolveSelectionBounds` 위임 — 영역 시각화 합성은 renderer-spec 미명세, 목표) |

본 표는 현재·목표 구조의 정적 대비입니다. 두 계약의 "목표 계약" 명시(정변환 SSoT 수렴 / ReplaceOverlay 신설 / 입력 배선)와 현재 코드 상태를 정직히 대비하기 위함입니다.

---

## 12. 의존성

### 12.1 내부 의존

| 의존 대상 | 용도 |
|-----------|------|
| `EditorViewModel`(Application) | dispatch hub + 6 StateFlow 구독 |
| element ViewModel(Application) | live state 시각화 + AddOverlay dispatch |
| `EditorEngine`(Domain) | EditorViewModel 의 mutation 위임 대상 |
| `RenderingPipeline`(Presentation) | renderViewport / renderPage |
| `ViewportCalculator` / `InputCoordinateResolver`(Presentation) | viewport 산출 / clamp(ViewportCalculator), 입력 역변환(InputCoordinateResolver) — ISP 분리 |
| `LayoutEngine` / `PositionCalculator` / `CoordinateSystem` / `TransformState`(Domain) | caret / hit test / 좌표 변환 |
| `EditorDependencies`(DI) | Editor 공유 의존성 묶음(14 필드) cascade |
| `LibraryRepository`(Domain) | LibraryItem 조회(load) / AutoSave notify / import(`importFromStream`) |

### 12.2 외부 의존

| 라이브러리 | 용도 |
|------------|------|
| Jetpack Compose BOM (Material 3 / Foundation / UI / Graphics) | 선언형 UI + graphicsLayer + Canvas |
| Compose Navigation | NavHost / NavController / deep link |
| Lifecycle ViewModel Compose | ViewModel 통합 |
| Koin DI | EditorScope / koinViewModel / named qualifier |

---

## 13. 책임 분배

두 계약의 책임 표([Editor v0.11 §14](/Docs/Specs/editor/docunote-editor-spec-v0.11), [Renderer v0.8 §13](/Docs/Specs/renderer/docunote-renderer-spec-v0.8))를 UI Layer 관점(Composable 행 추가)으로 통합합니다.

| 책임 | Domain(Model / LayoutEngine / Editor) | Renderer | ViewModel | Composable |
|------|:-------------------------------------:|:--------:|:---------:|:----------:|
| 정적 구조 / invariant / layout / 격상 / hit test 1차 | O | - | - | - |
| 사용자 입력 → EditorCommand 변환 | O(Editor 수신) | - | O(dispatch) | O(입력 → command) |
| 단일 dispatch hub | - | - | O(`dispatch`) | O(EditorScreen 배선) |
| cursor / selection 상태 보유 | - | - | O(StateFlow) | - |
| element 좌표 산술(이동·리사이즈·회전·스타일) | - (Domain 미해석) | - | O(element VM 산출) | O(입력 배선) |
| EMU → 매체 px 변환 / paragraph + overlays 합성 | - | O | - | - |
| content px ↔ screen px 가역 변환(소비·합성) | TransformState 수학 = Domain | O(InputCoordinateResolver / graphicsLayer 소비) | - | O(EditorCanvas 조립) |
| viewport 산출 / transform clamp | - | O(ViewportCalculator) | - | O(EditorCanvas 소비) |
| IME 통합(invisible BasicTextField + ImeTextDiff) | - | - | O(dispatch) | O(EditorScreen 배선) |
| formattingViewState derive | - | - | - | O(EditorScreen private function — remember derive) |
| ExecutionOutcome → Snackbar | Editor outcome 정의 | - | O(lastOutcome) | O(SnackbarHost 배선) |
| State Hoisting(UI-only state) | - | - | - | O(rememberSaveable) |
| Auto-save 트리거 / Compose recomposition | O(Editor 이벤트) | O | O(StateFlow / scheduler) | O(AutoSaveEffect / collectAsState) |
| Navigation / 진입(ACTION_VIEW) | - | - | - | O(MainActivity / AppNavHost) |

---

## 14. 관련 문서

### 상위 문서

- [Master HLD v1.2](/Docs/HLD/Master/docunote-master-hld-v1.2) — 전체 시스템 아키텍처. UI 모듈 내부 아키텍처는 본 v2.0 이 권위.

### 권위 계약 (인용 대상)

| 문서 | 용도 |
|------|------|
| [Editor Specification v0.11](/Docs/Specs/editor/docunote-editor-spec-v0.11) | 명령 dispatch 계약(EditorCommand / dispatch 5-Phase / overlay add·remove·replace / IME / Undo·Redo / formattingViewState derive / AutoSaveEffect / 책임 표) |
| [Renderer Specification v0.8](/Docs/Specs/renderer/docunote-renderer-spec-v0.8) | 좌표·변환 계약(5 공간 체인 / 가역 Viewport 변환 INV-A~F / graphicsLayer 합성 모델 / PageViewport / ViewportCalculator·InputCoordinateResolver ISP / renderViewport 합성 / 책임 표) |

### 관련 명세

- [Domain Model v0.7](/Docs/Specs/domain-model/docunote-domain-model-spec-v0.7) — Page-First 정적 구조 + 식별자 + invariant + CoordinateSystem / TransformState 위치
- [LayoutEngine v0.4](/Docs/Specs/layout-engine/docunote-layout-engine-spec-v0.4) — layout / reflow / 격상 atomicity / hit test / caret query

### 참조 표준

- Material Design 3 Guidelines
- ISO/IEC 29500 EMU 단위 (좌표 변환 — Renderer 계약 §8)
