# Docunote Editor Spec

## 메타데이터

| 항목 | 내용 |
|------|------|
| Date | 2026-09-02 |
| Status | Draft |
| Scope | Editor 동적 동작 (사용자 입력 → 모델 변경 / 격상 트리거 / overlay 추가·교체·제거·순서 조정 / 페이지 설정 변경·승계 / cursor·selection 보존·상하 이동 / IME / Undo·Redo / 단일 명령 dispatch 진입점 / ViewModel 통합 / 저장 실패 스냅샷 보존과 복구 제안) / Editor 화면 focus 계약 / 툴바 탭 패널 정적 구조 계약 / 텍스트 선택 표면 (long-press 단어 선택 · 선택 하이라이트 렌더 · 텍스트 컨텍스트 메뉴 · 선택 핸들 · 다중 tap 단위 선택) / 페이지 설정 표면과 페이지 패널 / element 선택 chrome 의 화면 규격 / 색상 팔레트 최근 사용 색 (표시 · 기록 · 영속). 화면 조립과 포인터 입력 판정은 범위 밖이다(§15) |
| Bounded Context | Editor (`domain/editor`) · 명령 dispatch·화면 상태 (`application/viewmodel` · `application/viewstate` · `application/autosave`) — Editor 화면 표면(`presentation/compose`)의 행동 계약을 함께 소유한다. 표면을 화면에 붙이는 합성 · 상태 소유 · 결선은 UI 조립 모듈이, 포인터 입력의 판정은 제스처 엔진이 소유한다 |
| Related | [Domain Model Spec](../domain-model/docunote-domain-model-spec.md), [LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md), [Renderer Spec](../renderer/docunote-renderer-spec.md), [Gesture Spec](../gesture/docunote-gesture-spec.md), [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md), [Library Spec](../library/docunote-library-spec.md), [Storage Spec](../storage/docunote-storage-spec.md), [.dnote 형식 Spec](../dnote/dnote-format-spec.md), [Foundation Spec](../foundation/docunote-foundation-spec.md), [Shape Spec](../shape/docunote-shape-spec.md), [Handwriting Spec](../handwriting/docunote-handwriting-spec.md), [사용자 설정 Spec](../preferences/docunote-preferences-spec.md) |

---

## 0. 표기 규약

- 본 문서의 의사코드·타입 표기는 추상 표기이며, 실제 Kotlin 시그니처·문법을 전제하지 않는다. 실 시그니처의 정본은 각 절의 코드 대응 앵커가 가리키는 코드다.
  - **immutable copy 표기**: 의사코드의 `page.copy(...)` / `paragraph.copy(...)` 등은 "해당 필드만 바뀐 새 인스턴스" 라는 의미의 추상 표기다. `Page` (sealed: `PermanentPage` / `EphemeralPage`) 의 실제 재구성은 명시 생성자로 모든 필드를 승계·재구성하는 방식이며, Kotlin `data class.copy()` 가 존재함을 전제하지 않는다.
  - **Document mutation 표기**: 의사코드의 `document.replacePage(...)` / `document.replaceParagraphInPermanent(...)` / `document.removeParagraphFromPermanent(...)` / `document.insertParagraphAfter(...)` 등은 "변경된 부분 트리만 교체한 새 `Document` 인스턴스를 반환" 한다는 의미의 추상 표기다. 실제 구현에서는 편집 엔진 공용 단위의 재구성 helper(`domain/editor/engine/DocumentCopy.kt` — `replacingPage` · `replacingParagraph` · `copied`)가 이 역할을 담당하며, `Document` 의 public 메서드 표면을 전제하지 않는다.
- 모든 절 제목에는 등급을 표기한다. 무표기 절은 금지된다.
  - **[계약]** — 코드와의 일치가 실측 검증된 규범. 코드 대응 앵커 필수. 문서-코드 게이트의 강제 검사 대상이며, 구현·재구현의 근거로 인용할 수 있다.
  - **[목표 설계]** — 설계 의도. 코드와 일치하지 않을 수 있으며, 구현 근거로 인용해서는 안 된다.
  - **[위임]** — 정본을 타 문서로 넘기거나 참조 목록만 담는 절. 자체 규범을 갖지 않는다.
- 절 번호는 개정 간 안정 유지한다. 재배열·번호 재사용 금지, 신설 절은 말미 추가. (코드 KDoc 의 무버전 인용 "Editor Spec §N" 이 성립하기 위한 전제)
- 모델 계층의 invariant ID (`I-D…` / `I-PP…` / `I-EP…` / `I-FP…` / `I-TF…`) 는 [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) 이 정의하며 본 문서는 인용만 한다. Editor 자체 invariant 는 `I-EE1`(§20.1) · `I-EE3`(§23.2) · `I-EE4`(§25.2) · `I-EE5`(§25.3) · `I-EE6`(§25.5) · `I-EE7`(§24.7) · `I-EE8`(§23.4) · `I-EE9`(§11.6) · `I-EE10`(§12.1) · `I-EE11`(§31) · `I-EE12`(§31) · `I-EE13`(§32) · `I-EE14`(§10.5) 이다. ID 의 의미가 바뀌면 재정의하지 않고 새 ID 를 부여한다.
- 타 모듈의 책임을 서술하지 않는다. 책임 분배의 정본은 [Overview](../../Overview.md) 의 모듈 지도이며, 본 문서는 자기 모듈의 의존 관계를 §2.5 Outbound 로만 표현한다.
- 코드 대응 앵커는 심볼 기반 (`{경로.kt:심볼}`) 으로 적고 라인 번호는 적지 않는다. 경로는 코드 저장소 루트 기준이다 (`app/src/main/java/com/starpiece/docunote/…`).

---

## 1. Overview [목표 설계]

### 1.1 목적 [목표 설계]

Docunote 의 **Editor 동적 동작**을 정의합니다. 본 명세는 [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) 의 정적 구조와 [LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md) 의 알고리즘 위에서 Editor 가 책임지는 동작 — 사용자 입력 → 모델 변경 명령 변환, 격상 (Promotion) 트리거 detection, Backspace 영향 범위 강제, 페이지 설정 변경, cursor / selection 위치 보존, IME 처리, Undo / Redo, ViewModel 통합, Editor 화면 focus 계약, 툴바 탭 패널 정적 구조 계약 — 을 다룹니다.

본 명세는 Editor 의 책임 / 호출 프로토콜 / 인터페이스 시그니처와 Editor 화면 표면의 행동 계약(focus · 툴바 탭 패널 · 텍스트 선택 표면 등 — 절 목록은 §15)을 다룹니다. 화면 조립과 포인터 입력 판정은 다루지 않습니다. 다음은 별도 명세 영역입니다 (전체 목록은 §15).

- Domain Model 정적 구조 (클래스 / invariant) — [Domain Model Spec](../domain-model/docunote-domain-model-spec.md)
- LayoutEngine 동적 알고리즘 (Layout / Reflow / Promotion atomicity / Hit Test / 캐싱) — [LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md)
- RenderingPipeline 합성 알고리즘 — [Renderer Spec](../renderer/docunote-renderer-spec.md)
- `.dnote` 직렬화 형식 — [.dnote 형식 Spec](../dnote/dnote-format-spec.md)
- Library Module / Document Management Module — [Library Spec](../library/docunote-library-spec.md) · [Storage Spec](../storage/docunote-storage-spec.md)
- 화면 조립 · 포인터 입력 판정 — [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) · [Gesture Spec](../gesture/docunote-gesture-spec.md)
- 테스트 전략 — [테스트 전략](../../QA/테스트전략.md)

### 1.2 책임 범위 [목표 설계]

Editor 는 Domain Model 의 정적 구조 위에서 LayoutEngine 의 알고리즘을 호출하며 다음 동적 동작을 책임집니다.

| 책임 | 설명 |
|------|------|
| **A. 사용자 입력 → 모델 변경 명령** | Insert / Delete / Backspace / Format 등을 모델 변경으로 변환 후 LayoutEngine reflow 호출 |
| **B. 격상 (Promotion) 트리거 detection** | EphemeralPage 의 overlays 추가 이벤트를 catch 하여 LayoutEngine.promote 호출 |
| **C. Backspace 영향 범위 강제** | PermanentPage 사이의 흐름 격리 (I-FP5) 를 입력 시점에 강제 — cross-PermanentPage Backspace 차단 |
| **D. 페이지 설정 변경** | LAYOUT 탭 명시 사용자 액션으로 LayoutEngine.applyTextFlowChange 호출 (§8.6) — PermanentPage 만 적용 대상. 페이지 나누기 · 합치기는 폐지 (§8.4 · §8.5 — 라벨은 재사용하지 않는다) |
| **E. cursor / selection 위치 보존** | (ParagraphId, charOffset) 식별자 기반 추적, reflow / 격상 후 자동 갱신 — 페이지 정체는 소비 시점에 산출 |
| **F. 외부 Reference 갱신** | Document immutable copy 시 ViewModel state 갱신, PageId / ParagraphId 기반 lookup 으로 외부 참조 안정성 보장 |
| **G. IME 처리** | Presentation Layer 의 invisible BasicTextField + ImeTextDiff 가 IME 입력을 EditorCommand 로 변환. Editor 는 InsertText / DeleteBackward 등 EditorCommand 만 수신. 하드웨어 키보드 입력은 onPreviewKeyEvent 에서 EditorCommand 로 변환. |
| **H. Undo / Redo** | Document snapshot 기반 stack 관리, debounce 단위로 buffering, LayoutEngine.layoutDocument 협력 |
| **I. Auto-save 협력** | `documentVersion` 단조 증가로 dirty 상태를 노출. 트리거 판정 (dirty 비교) · debounce · flush 스케줄은 `AutoSaveController` 소관이고, 실제 I/O 는 `LibraryRepository.saveDocument` 위임 |

### 1.3 핵심 설계 원칙 [목표 설계]

- **모델 변경은 LayoutEngine 위임**: Editor 는 사용자 의도를 모델 변경으로 변환한 후 LayoutEngine 의 reflow / promote API 를 호출. line break, EphemeralPage 자동 생성·소멸, cascading reflow 등 알고리즘은 Editor 가 직접 구현하지 않음.
- **사용자 의도 표현 = EditorCommand sealed interface**: 모든 사용자 액션은 `EditorCommand` 의 변형으로 표현. ViewModel 이 Presentation 입력을 EditorCommand 로 변환하여 Editor 에게 dispatch.
- **단일 명령 dispatch 진입점**: 모든 모델 mutation 은 `EditorViewModel.dispatch(EditorCommand)` 단일 경로로만 발생합니다. ViewModel 은 Document 를 직접 치환하지 않으며 (`setDocument` 직접 호출 0), element 이동 / 리사이즈 / 회전 / 스타일 변경 같은 overlay 조작도 완성된 element 를 `EditorCommand.ReplaceOverlay` (§5.5 / §11.1) 로 dispatch 합니다. dispatch 관문 **바깥 범주**는 사용자 mutation 이 아닌 외부 install 축뿐이며, 이 축이 치환하는 것은 Document 와 — `adoptRelayout` 한정 — 그 문서를 각인한 LayoutEngine 참조입니다(편집 엔진의 협력자 재바인딩은 모델 mutation 이 아니므로 dispatch 관문의 대상이 아닙니다). 그 진입점은 `installDocument`(`.dnote` 로드 / 새 문서 생성 / 다른 문서로 전환), `installRecoveredDocument`(저장 실패 복구 스냅샷의 편집 세션 주입 — §21.4), `adoptRelayout`(신규 조립된 LayoutEngine 이 VM 의 현재 문서를 재-layout 한 산출의 채택과 편집 엔진의 LayoutEngine 참조 재바인딩 — Activity 재생성 등) 세 종류입니다. 사용자 동작 mutation 이 dispatch 를 우회하면 Undo / Redo / snapshot / Auto-save 통합이 손실됩니다 (§11.2). dispatch 가 여전히 mutation 의 유일한 진입점이고, 위 셋은 dispatch 의 예외가 아니라 그 바깥 범주인 외부 install 축입니다 — 이 단일 진입점이 명령 dispatch 의 Single Source of Truth 입니다.
- **PermanentPage 사이의 흐름 격리 강제**: cross-PermanentPage 텍스트 흐름 합치기는 미도입 (YAGNI). PermanentPage 의 첫 char 에서 Backspace 는 no-op.
- **identifier-based reference**: 외부 컴포넌트는 Page / Paragraph 인스턴스를 직접 보유하지 않고 PageId / ParagraphId 만 보유. Document.findPage(PageId) / findParagraph(ParagraphId) 로 매번 lookup. 격상 시 인스턴스 교체에도 외부 참조 무영향.
- **Domain Layer 순수성**: Editor 인터페이스 + 구현체 모두 Domain Layer 위치. `android.view.KeyEvent` / `android.view.inputmethod.InputMethodManager` 등 플랫폼 타입에 의존하지 않음. IME 통합은 Presentation Layer 의 invisible `BasicTextField` + `ImeTextDiff` helper 가 담당하며, Editor 는 `EditorCommand` (InsertText / DeleteBackward 등) 만 수신.
- **immutable Document**: 모델 변경은 새 Document 인스턴스로 표현 (Kotlin data class copy 패턴). ViewModel 이 `StateFlow<Document>` 를 새 인스턴스로 갱신 → Compose recomposition.
- **단일 사용자 액션 = 단일 transaction**: 한 EditorCommand dispatch 는 (모델 변경 + LayoutEngine 호출 + state 갱신 + Undo snapshot 기록) 의 단일 transaction. 부분 적용 발생 시 LayoutEngine 의 PromotionFailureException 처리 정책에 따름.

### 1.4 관련 명세 [위임]

본 명세는 다음 두 spec 의 정의를 1차 참조합니다. 본 명세 안에서 두 spec 의 정의를 재명세하지 않으며, 시그니처만 사용합니다.

- [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) — `Document`, `Page` (sealed: `PermanentPage` / `EphemeralPage`), `TextFlow`, `FlowRange`, `Paragraph`, `Run`, `PageElement`, 식별자 (`PageId` / `ParagraphId` / `RunId` / `ElementId`), invariant (I-D / I-P / I-PP / I-EP / I-TF / I-PA / I-R / I-PE / I-FP) 정의
- [LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md) — `LayoutEngine` 인터페이스 (`layoutDocument`, `applyTextFlowChange`, `promote`, `resolveCaretPosition`, `resolveSelectionBounds`, `hitTestText`, `computePageTextSlice`, `hitTestOverlay`, `getLineLayout`, `computeContentArea`, `locateVisualLine`, `resolveVerticalNeighbor`, `invalidateAllCaches`), `CaretPosition`, `SelectionFragment`, `TextHitResult`, `PromotionFailureException` 정의

### 1.5 표기 규약 [위임]

→ §0.

---

## 2. 의존 인터페이스 [목표 설계]

### 2.1 Domain Model 입력 [목표 설계]

Editor 는 [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) 의 다음 클래스를 입력 / 출력으로 다룹니다.

- `Document` — 모든 Editor 명령의 입력 + 출력
- `Page` (sealed: `PermanentPage` / `EphemeralPage`)
- `Paragraph` / `Run` / `ParagraphFormat` / `TextFormat`
- `PageElement` (sealed: `StrokeElement` / `ShapeElement` / `ImageElement`)
- 식별자: `PageId` / `ParagraphId` / `RunId` / `ElementId`

Editor 는 모델 mutation 결과를 새 `Document` 인스턴스로 반환합니다 (immutable copy 패턴).

### 2.2 LayoutEngine 호출 [목표 설계]

본 절은 Editor 가 [LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md) API 를 **어느 시점에** 호출하는지를 서술합니다. 의존 API 집합 자체의 정본은 §2.5 Outbound 표입니다.

| API | 호출 시점 |
|-----|----------|
| `applyTextFlowChange(document, changedPermanentPageIds, invalidatedParagraphIds)` | Insert / Delete / Format 등 paragraph 변경 후 |
| `promote(document, ephemeralPageId, newOverlay)` | EphemeralPage 에 비텍스트 overlay 추가 시점 (`newOverlay` non-null). 자식 보유 PermanentPage 삭제(§8.7 (b))에서 첫 자식을 승계 격상시킬 때도 호출 — 이때는 `newOverlay = null` (overlay 없는 순수 구조 격상) |
| `resolveCaretPosition(document, paragraphId, charOffset, affinity)` | cursor 화면 좌표 조회 (caret rendering / scroll-to-cursor). 영-길이 단어 범위에서 표출되는 컨텍스트 메뉴의 기준 rect 산출에도 호출한다 (§24.4) |
| `locateVisualLine(document, paragraphId, charOffset, affinity)` | 커서가 놓인 시각 라인(wrap 라인)의 시작/끝 caret 상한과 contentArea-local caret X 조회 — 수직 이동(Up/Down)의 목표 X 캡처 + `LineStart`/`LineEnd` 이동(§23)의 공급원 |
| `resolveVerticalNeighbor(document, paragraphId, charOffset, affinity, direction, goalXInContent)` | 시각 라인 상하 이동(Up/Down) — 목표 X(goal X) 를 보존하며 위/아래 인접 시각 라인을 탐색. `PermanentPage` 흐름 경계를 내부에서 횡단하고 문서 끝에서만 null 반환(§23) |
| `resolveSelectionBounds(document, ...)` | selection 영역 화면 좌표 조회 — long-press 단어 선택의 하이라이트 렌더(§24.3)와 컨텍스트 메뉴 anchor 산출(§24.4). 히트 지점이 실제 글자 box 안인지의 판정(§24.1)도 같은 API 의 단일 문자 범위 질의로 수행한다 |
| `hitTestText(document, pageId, pointPageLocal)` | 사용자 좌표 → (paragraphId, charOffset) 매핑 (탭 / 클릭으로 cursor 이동) |
| `hitTestOverlay(document, pageId, pointPageLocal, isCandidate)` | 사용자 좌표 → overlay element 매핑 (element 첫 선택 — 후보 술어는 선택 가능한 type 이라 손글씨는 가림막이 아니다, §28.4) |
| `layoutDocument(document)` | Undo / Redo 적용 후 전체 재계산 |
| `invalidateAllCaches()` | 폰트 자산 또는 측정 정준 DPI 상수 변경(측정 스택 재구성 사건, [LayoutEngine Spec §12.1](../layout-engine/docunote-layout-engine-spec.md)) 시 |

LayoutEngine 의 알고리즘 (line break / EphemeralPage 자동 생성·소멸 / cascading reflow / 격상 6-step atomicity) 은 본 명세에서 재명세하지 않습니다. [LayoutEngine Spec §3 ~ §10](../layout-engine/docunote-layout-engine-spec.md) 참조.

### 2.3 IME 통합 아키텍처 (Presentation Layer — invisible BasicTextField + ImeTextDiff) [목표 설계]

Editor 는 IME (Input Method Editor) 와 직접 통신하지 않습니다. IME 통합은 Presentation Layer 의 다음 3 컴포넌트로 구성됩니다.

#### 2.3.1 invisible BasicTextField (IME 활성화 anchor) [목표 설계]

`EditorScreen` 에 배치된 `BasicTextField` (`Modifier.size(1.dp).alpha(0f)`) 가 IME 의 `InputConnection` 생성 대상입니다. 화면에 표시되지 않으나 1 dp measurable bounds 가 Compose IME 활성화 정합을 보장합니다. 사용자 tap 시 IME 세션 활성화 → `keyboardController?.show()`(폴백) → buffer reset 순서로 호출하며, focus 요청은 세션 활성이 composition 에 반영된 뒤 세션 활성 전이 결선(§18.3)이 수행한다 — focus 요청이 writeable 필드에 적용되려면 재구성이 사이에 있어야 하기 때문이다(`readOnly` 는 재구성에서만 바뀐다). 세션 활성 축(§18.8)이 `readOnly` 를 거쳐 IME 세션 자체를 여는 전제이므로 활성화가 show 보다 먼저 선다.

```
[IME] ─── InputConnection ──→ [invisible BasicTextField]
                                     │
                                     ▼ onValueChange(newValue: TextFieldValue)
                             [ImeInputCoordinator.onImeValueChange(newValue)]
                                     │
              ① diff = computeImeTextDiff(bufferValue.text, newValue.text)
              ② updateBuffer(newValue)  ← composition 전이 감지 + notifyComposing + buffer 대입
              ③ diff.toEditorCommands().forEach { editorViewModel.dispatch(cmd) }
                                     │
                                     ▼
                               [EditorEngine.execute(command)]
```

#### 2.3.2 ImeTextDiff (suffix-stripping diff 알고리즘) [목표 설계]

`app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeTextDiff.kt` 는 `BasicTextField` 의 `onValueChange` 에서 oldText / newText 를 비교하여 `EditorCommand` 리스트로 매핑하는 단일 책임 helper 입니다.

```kotlin
sealed interface ImeTextDiff {
    data class InsertText(val text: String) : ImeTextDiff
    data class DeleteBackward(val count: Int) : ImeTextDiff
    data class DeleteForward(val count: Int) : ImeTextDiff
    data class Replace(val removedCount: Int, val insertedText: String) : ImeTextDiff
    data object NoChange : ImeTextDiff
}

fun computeImeTextDiff(oldText: String, newText: String): ImeTextDiff
fun ImeTextDiff.toEditorCommands(): List<EditorCommand>
```

**suffix-stripping 알고리즘**:
1. oldText / newText 의 공통 prefix 길이 산출.
2. prefix 영역을 제외한 remainder 의 공통 suffix 길이 산출.
3. 남은 영역의 길이 비교:
   - newDiff > 0 + oldDiff = 0 → `InsertText(newDiff)`.
   - oldDiff > 0 + newDiff = 0 → `DeleteBackward(oldDiff.length)`.
   - oldDiff > 0 + newDiff > 0 → `Replace(oldDiff.length, newDiff)`.
   - 둘 다 0 → `NoChange`.

**toEditorCommands() 매핑**:

| ImeTextDiff | EditorCommand |
|-------------|---------------|
| InsertText | `[EditorCommand.InsertText(text)]` |
| DeleteBackward | `List(count) { EditorCommand.DeleteBackward }` |
| DeleteForward | `List(count) { EditorCommand.DeleteForward }` |
| Replace | `ReplaceTextBeforeCursor(removedCount, insertedText, null)` 1개 — 삽입 문자열이 빈 안전망 갈래만 `List(removedCount) { EditorCommand.DeleteBackward }` |
| NoChange | `emptyList()` |

**invariant**:
- I-DIFF1: `computeImeTextDiff(s, s) == NoChange`.
- I-DIFF3: `toEditorCommands()` 는 0 ~ N 개의 `EditorCommand` 를 산출한다 — 삽입은 `InsertText` 1개, 삭제는 단일 char 삭제 × count, 대체는 커서 앞 대체 `ReplaceTextBeforeCursor` 1개(삽입 문자열이 빈 안전망 갈래만 `DeleteBackward` × removedCount). 대체를 한 명령으로 보내야 대체된 글자의 서식이 새 글자로 이어지고 대기 서식이 사용자 삭제 해제 규칙(§4.3.3.3)에 걸리지 않는다(§31, [ADR-0192](../../Decisions/ADR-0192-IME조합갱신의단일대체명령과조합중서식변경의조합구간즉시적용.md)).

#### 2.3.3 onValueChange dispatch chain (ImeInputCoordinator 경유) [계약]

`BasicTextField` 의 `onValueChange` 는 buffer 를 소유하는 `ImeInputCoordinator.onImeValueChange(newValue)` 로 위임됩니다. dispatch 는 더 이상 무조건이 아니라, 사용 시점에 동기로 읽은 모델 관측과 판정 verdict 에 조건부입니다. 그 본문:
```
fun onImeValueChange(newValue: TextFieldValue) {
    val observation = observeModel()                                // 사용 시점 동기 pull (§25.3)
    val verdict = judgeImeValue(bufferValue, newValue,
                                 expectedEcho, expectedModel, observation)
    when (verdict) {
        SuppressEcho ->
            {}                                                      // 대입·통지·dispatch 없이 흡수 (§25.2)
        is Reject -> {
            warn(verdict.reason)                                    // 관측 채록 (§25.3)
            resyncBufferToModel()                                   // 빈 값 재정합 + 재기준선 (§25.3)
        }
        is Dispatch -> {
            updateBuffer(newValue)                                  // composition 전이 감지 + notify + buffer 대입
            verdict.commands.forEach { cmd -> dispatch(cmd) }        // 통지가 후속 dispatch 에 선행
            val after = observeModel()
            if (requiresResync(after, bufferValue.text))
                resyncBufferToModel(after)                          // 버퍼↔모델 tail 정합 (§25.3)
            else expectedModel = after.toExpectation()
        }
    }
}
```

**핵심**: buffer 대입은 `Dispatch` 분기에서만 일어나며 private `updateBuffer` 단일 지점으로 봉인됩니다(§2.3.4). diff(`verdict` 내부의 `ImeEditSpan`)는 대입 이전 `bufferValue.text` 를 기준으로 선계산됩니다. Compose framework 의 `BasicTextField` 는 IME composing 도중에도 매 `onValueChange` 에서 `newValue.text` 를 전달하므로, text diff 가 composing interim 을 `InsertText` / `DeleteBackward` / `Replace` 로 자연 매핑합니다 — 단 그 매핑이 실제로 dispatch 되는 것은 판정이 `Dispatch` 를 돌려줄 때뿐입니다(§25.2 · §25.3). composing 시작 ~ commit 을 단일 Undo entry 로 묶는 group 경계는 `updateBuffer` 의 composition 전이 감지가 담당합니다(§2.3.4).

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeInputCoordinator.kt:onImeValueChange` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeBufferGuards.kt:judgeImeValue`

Editor (Domain Layer) 는 `EditorCommand` sealed interface 만 수신하며, IME / `InputConnection` / `TextFieldValue` 등 플랫폼 타입에 의존하지 않습니다.

#### 2.3.4 composing Undo group flow (composition 상태 연동) [목표 설계]

한글 IME composing 의 자모 단위 diff 가 매 `onValueChange` 마다 개별 EditorCommand 로 dispatch 되므로, composing 시작 ~ commit 사이를 단일 Undo entry 로 묶어야 합니다. 이 묶기는 composing buffer(`TextFieldValue`)를 소유하는 `ImeInputCoordinator` (`app/src/main/java/com/starpiece/docunote/presentation/compose/util/`) 의 단일 private mutator `updateBuffer(newValue)` 가 buffer 대입 자체에서 `composition` non-null / null 전이를 동기 감지하여 `EditorViewModel.notifyComposingStateChanged(Boolean)` 을 명시 호출하는 것으로 구현됩니다.

```
                          [ImeInputCoordinator.updateBuffer(newValue)]
                                          │
             wasComposing = bufferValue.composition != null
             isComposing  = newValue.composition != null
                                          │
                          wasComposing != isComposing ?
                                          │
                    ┌─────────── yes ─────┴───── no ───────────┐
                    ▼                                          ▼
        notifyComposing(isComposing)                  (통지 없이 아래로)
                    │                                          │
                    ▼                                          │
       EditorViewModel.notifyComposingStateChanged             │
                    │                                          │
       isComposing=true  → editorEngine.beginUndoGroup()       │
       isComposing=false → editorEngine.commitUndoGroup()      │
                    │                                          │
                    └──────────────────┬───────────────────────┘
                                        ▼
                          bufferValue = newValue (buffer 대입)
```

`updateBuffer` 는 buffer 를 바꾸는 모든 공개 진입점 — IME 발 텍스트 변경(`onImeValueChange`, `BasicTextField.onValueChange` 위임 대상), composing 강제 commit(`finalizeComposingIfActive`), buffer 초기화(`resetBuffer`) — 이 공통 경유하는 단일 지점입니다. 따라서 buffer 대입과 composing 상태 통지는 대입 경로와 무관하게 항상 함께 일어납니다.

**navigation/control 키 연동**: EditorScreen 의 composing commit guard (문서 편집 상태에서 방향키 / Backspace 등 입력 시 `finalizeComposingIfActive()` 호출 — 편집형 필드가 focus 를 쥔 상태에서는 발화하지 않습니다, §9.3 · §18.4)는 composition 을 null 로 하는 **프로그래밍적** buffer 대입이며, 이 대입은 `BasicTextField.onValueChange` 를 호출하지 않습니다. `commitUndoGroup()` 은 IME 가 내부적으로 `finishComposingText()` 를 호출해 `onValueChange` 를 트리거하는 경로에 의존하지 않고, `updateBuffer` 가 이 대입 자체에서 전이를 동기 감지해 `notifyComposingStateChanged(false)` 를 명시 호출함으로써 발생합니다. `Handle` 키 라우팅 dispatch 직후, Ctrl+Z(Undo) / Ctrl+Y(Redo) 처리 후, tap 발 buffer 재정합(`resetBuffer`) 도 동일하게 `updateBuffer` 를 경유하므로 composing 활성 중이었다면 전이 감지로 `commitUndoGroup()` 이 자동 발화합니다. 별도 dispatch 내 group 관리는 불필요합니다.

**composition 이탈 연동**: EditorScreen 은 자신의 composition 이 이탈할 때(내비게이션 back, 매니페스트 `configChanges` 에 선언되지 않은 구성 변경으로 인한 Activity 재생성)에도 `finalizeComposingIfActive()` 를 호출합니다. 이 경로 역시 `updateBuffer` 를 경유하는 프로그래밍적 대입이므로, composing 활성 중이었다면 전이 감지로 `notifyComposingStateChanged(false)` → `commitUndoGroup()` 이 발화해 열린 Undo group 이 종결됩니다. composing 이 아니면 no-op 이며, 이 경로에서 buffer 초기화나 EditorCommand dispatch 는 하지 않습니다.

**역방향 서술 — 프로그래밍적 대입과 IME 세션 재시작**: 위 두 경로(`finalizeComposingIfActive` / `resetBuffer`)의 buffer 대입은 `BasicTextField.onValueChange` 를 부르지 않지만, recomposition 시점에 Compose 의 `EditingBuffer` 실제 text 와 그 대입 결과가 다르면(예: 대입이 비어 있지 않던 buffer 를 비우는 경우) IME 세션 재시작(`restartInputImmediately`)을 유발합니다. `resetBuffer` 가 기대 에코를 무장하는 조건과 그 재시작 창이 사용자에게 나타나는 형태는 §25.2 · §25.5 가 규정합니다.

**group 소유자**: 이 흐름의 group 은 소유자 IME 조합이다. 수식 편집 패널이 연 group(§10.6)이 활성이면 조합 끝의 확정은 무동작이다 — 패널이 열린 동안 문서 IME 세션은 꺼져 있어 이 흐름이 돌 일은 없지만, 소유자 판정이 그 순서에 기대지 않게 막는다.

### 2.4 자동 저장 위임 (auto-save) [계약]

Editor 자신은 파일 I/O 를 수행하지 않습니다 — 저장은 `EditorViewModel.autoSave`(`AutoSaveController`, §12.1)가 소유하고, 본문 영속화는 `LibraryRepository.saveDocument(itemId, document, bodies)`(`app/src/main/java/com/starpiece/docunote/domain/library/repository/LibraryRepository.kt:saveDocument` — `bodies` 는 편집 세션 본문 저장소의 보유로, 저장 시도마다 자동 저장 컨트롤러가 하나 더 얻어 넘기고 시도가 끝나면 닫는다, §12.1)로 위임합니다. `AutoSaveController` 의 협력자 묶음은 `AutoSaveDeps`(`app/src/main/java/com/starpiece/docunote/application/autosave/AutoSaveDeps.kt:AutoSaveDeps`)로 조립되며, Editor(Domain Layer)는 이 위임 관계를 알 뿐 저장 I/O 자체 (atomic write, SHA-256 체크섬, `.dnote` 직렬화 — Document Management Module 영역) 를 수행하지 않습니다.

자동 저장의 트리거·스케줄·debounce 계약은 §12.1 이 소유하며, 본 절은 위임 대상만 지정합니다.

### 2.5 Outbound — 의존하는 타 모듈 API [계약]

| 의존 API | 소유 | 코드 대응 |
|---|---|---|
| `layoutDocument` / `applyTextFlowChange` / `promote` / `hitTestText` / `hitTestOverlay` / `resolveCaretPosition` / `resolveSelectionBounds` / `locateVisualLine` / `resolveVerticalNeighbor` | [LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:LayoutEngine` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:layoutDocument` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:applyTextFlowChange` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:promote` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:hitTestText` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:hitTestOverlay` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:resolveCaretPosition` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:resolveSelectionBounds` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:locateVisualLine` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:resolveVerticalNeighbor` |
| `CursorAffinity` — wrap·페이지 fit 경계에서 caret 이 앞 줄 끝(Upstream)/다음 줄 시작(Downstream) 중 어디를 겨냥하는지의 시각 축 enum. `Cursor.affinity`(§3.1)의 필드 타입이자 위 세 질의(`resolveCaretPosition`/`locateVisualLine`/`resolveVerticalNeighbor`)의 필수 인자 | [LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md) | `app/src/main/java/com/starpiece/docunote/domain/layout/model/CursorAffinity.kt:CursorAffinity` |
| `pageLocalRectToContentPx(rect, pageOrigin, dpi)` — 선택 하이라이트 fragment rect 를 그 page 원점 위 content px 로 놓는 위치 합성 (§24.3) | Layout — [Overview](../../Overview.md) §5.2 (위치 계산 행) | `app/src/main/java/com/starpiece/docunote/presentation/layout/PageLocalContentConversions.kt:pageLocalRectToContentPx` |
| `InputCoordinateResolver.pageLocalEmuToScreenPx(document, pageId, anchor, dpi, …)` — 메뉴 anchor 의 page-local EMU → viewport-local px 변환 (§24.4 배치 3분할 2단계) | [Renderer Spec](../renderer/docunote-renderer-spec.md) §11.9.2 | `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:pageLocalEmuToScreenPx` |
| `ElementTransform.transformedAabb(bounds)` — 선택 element 컨텍스트 메뉴 anchor 의 base 점(회전 AABB 의 상·하 중앙) 산출 (§24.4 배치 3분할 1단계) | [Shape Spec](../shape/docunote-shape-spec.md) §2.6 | `app/src/main/java/com/starpiece/docunote/domain/layout/model/ElementTransform.kt:transformedAabb` |
| `Document` / `Page` / `PermanentPage` / `EphemeralPage` / `TextFlow` / `Paragraph` / `Run` / `PageElement` / 식별자 타입 | [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) | `app/src/main/java/com/starpiece/docunote/domain/document/model/Document.kt:Document` |
| `OverlayReorder` · `List<PageElement>.reordered(elementId, reorder)` · `Document.enabledReorders(elementId)` — 겹침 층 안 순서 연산과 그 활성 집합(명령의 NoOp 조건과 같은 판정, §28.1 · §28.2) · `List<PageElement>.inCompositionOrder()` — overlay 합성 순서(되돌림 대상 산출의 합성 순서 대조, §28.7) | [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §10 | `app/src/main/java/com/starpiece/docunote/domain/document/OverlayReorder.kt:OverlayReorder` · `:reordered` · `:enabledReorders` · `app/src/main/java/com/starpiece/docunote/domain/document/OverlayComposition.kt:inCompositionOrder` |
| `DocumentValidator.validate(document)` | [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) | `app/src/main/java/com/starpiece/docunote/domain/document/validation/DocumentValidator.kt:validate` |
| `splitRunsAtCharOffset(runs, charOffset, boundary)` · `RunSplitBoundary` — 문단 분할의 Run 분할 산식(레이아웃 엔진의 격상 문단 범위 추출과 공유). 편집 쪽은 `RunSplitBoundary.CodeUnit` 으로 부른다([ADR-0259](../../Decisions/ADR-0259-Run분할산식은공용함수하나가맡고서로게이트경계보정은호출자가경계정책인자로고른다.md)) | [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §10.1 | `app/src/main/java/com/starpiece/docunote/domain/document/RunSplit.kt:splitRunsAtCharOffset` · `app/src/main/java/com/starpiece/docunote/domain/document/RunSplit.kt:RunSplitBoundary` |
| `PageElement.translatedIntoPage(page)` — 용지 변경 명령이 새 치수 밖에 놓이게 된 도형·이미지를 페이지 안으로 옮기는 데 쓴다(§8.6.1 · §26.5 · §30.5) · `PageElement.inkBoundsEmu()` — 배치 판정 입력(잉크 경계, §30) | [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §5.2 I-P6 · §10.1 | `app/src/main/java/com/starpiece/docunote/domain/document/model/PageElement.kt:translatedIntoPage` · `app/src/main/java/com/starpiece/docunote/domain/document/model/PageElement.kt:inkBoundsEmu` |
| `BodyStore`(`BodyLookup` · `BodyPinning` · `BodyResidency` · `BodyOrigins`) — 편집 세션의 설치 저장소(§11.2). 원본 상주 관리자가 `peek` · `load` · `evictExcept`(내린 수) · `weightOf` · `pinnedBytes` · `pinTransitions` · `residencyGeneration` 을 쓴다(§33.1). element 클립보드가 붙일 원본을 `pin` 으로, 같은 문서 이미지는 `pinIfAbsent` 로 고정한다(§38.5) · `ResidencyPlanner.plan` — 남길 페이지 계산(§33.1) · `Page.bodyKeys()` — 원본 구성 · 원본 대기의 페이지 원본 키(§33) | [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §12.1 · §12.4 · §12.5 | `app/src/main/java/com/starpiece/docunote/domain/document/body/BodyLookup.kt:BodyStore` · `app/src/main/java/com/starpiece/docunote/domain/document/body/ResidencyPlanner.kt:ResidencyPlanner` · `app/src/main/java/com/starpiece/docunote/domain/document/body/DocumentBodyKeys.kt:bodyKeys` |
| `ElementPagePlacement.translationInto(visible, page)` · `.overflowNotIncreased(candidate, reference, page)` · `.wallSlideDelta(dx, dy, reference, page, boundsAt, previous)` · `.translationRegion(visible, page, xAxis, yAxis)` — 선택 element 조작이 잉크 경계를 owner 페이지 안으로 들이고(이동 · 페이지 전환 · 커밋 · 스타일 변경 커밋) 리사이즈 · crop 마크를 페이지 변에 닿아 벽을 따라 미끄러지게 하며 crop rect 이동을 페이지 안 변위로 묶는 판정에 쓴다(§30.1 ~ §30.4 · §30.6) · `.blockedSides(candidate, page)` · `WallSlide.blocked` · `BundleMove.blocked` — 조작이 막힌 변(§39.1) | [LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md) §19 | `app/src/main/java/com/starpiece/docunote/domain/layout/ElementPagePlacement.kt:translationInto` · `app/src/main/java/com/starpiece/docunote/domain/layout/ElementPagePlacement.kt:overflowNotIncreased` · `app/src/main/java/com/starpiece/docunote/domain/layout/ElementPagePlacement.kt:wallSlideDelta` · `app/src/main/java/com/starpiece/docunote/domain/layout/ElementPagePlacement.kt:translationRegion` · `app/src/main/java/com/starpiece/docunote/domain/layout/ElementPagePlacement.kt:blockedSides` · `app/src/main/java/com/starpiece/docunote/domain/layout/WallSlide.kt:WallSlide` |
| `AutoSaveDeps` (자동 저장 협력자 묶음 — `LibraryRepository.saveDocument`/`RecoverySnapshotStore`/`SaveFailureStore` 포함) | [Library Spec](../library/docunote-library-spec.md) §2.1 | `app/src/main/java/com/starpiece/docunote/application/autosave/AutoSaveDeps.kt:AutoSaveDeps` |
| `LibraryRepository.saveDocument(itemId, document, bodies)` | [Library Spec](../library/docunote-library-spec.md) §2.1 · §2.3 | `app/src/main/java/com/starpiece/docunote/domain/library/repository/LibraryRepository.kt:saveDocument` |
| `RecoverySnapshotStore` (저장 실패 스냅샷 격리 보존 포트) | [Library Spec](../library/docunote-library-spec.md) §2.3 · §9.2 · §9.3 | `app/src/main/java/com/starpiece/docunote/domain/library/repository/RecoverySnapshotStore.kt:RecoverySnapshotStore` |
| `SaveFailureStore` (저장 실패 사실 영속 기록 포트) | [Library Spec](../library/docunote-library-spec.md) §2.3 · §9.1 | `app/src/main/java/com/starpiece/docunote/domain/library/repository/SaveFailureStore.kt:SaveFailureStore` |
| `SaveFailureReason` (저장 실패 원인 — 분류와 진단 코드. 저장 예외는 `from` 으로, 대상 부재는 `TARGET_ABSENT` 로 만들어 `SavingState.Error` · 마커 · 사이드카 meta 에 같은 값을 싣는다 — §12.3 · §21.3) | [Library Spec](../library/docunote-library-spec.md) §2.1 · §12 | `app/src/main/java/com/starpiece/docunote/domain/library/model/SaveFailureReason.kt:SaveFailureReason` |
| `TextClipboardHost` (클립보드 잘라내기·복사·붙여넣기·삭제·활성 술어 포트) | [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §2.1 · §4.5 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/TextClipboardHost.kt:TextClipboardHost` |
| `Logger` (진단 채록 · stale 폴백 경고, 기본 `NoOpLogger`) | [Foundation Spec](../foundation/docunote-foundation-spec.md) §2.1 · §5.1 | `app/src/main/java/com/starpiece/docunote/domain/common/logging/Logger.kt:Logger` |

Editor 가 제공하는 API (Inbound) 는 §13.5 입니다.

---

## 3. cursor / selection 모델 [목표 설계]

### 3.1 cursor 표현 (ParagraphId, charOffset) [계약]

cursor 는 **paragraph 안 charOffset** + **시각 축 1비트 힌트** 로 식별되는 논리 위치 2-tuple + 시각 축입니다. 페이지 정체는 cursor 가 보유하지 않습니다 — 문서 mutation(reflow · 편집 · Undo 복원)을 가로질러 유효성이 보장되지 않는 파생값이기 때문입니다. 페이지 정체가 필요한 소비자는 **소비 시점에** paragraphId 로 재해석합니다 — 소유 페이지는 `Document.findOwningPermanentPage`, 표시 페이지는 `LayoutEngine.resolveCaretPosition` 이 각각의 산출 권위입니다 ([ADR-0031](../../Decisions/ADR-0031-커서식별자계약과소비시점재해석.md), [ADR-0037](../../Decisions/ADR-0037-커서페이지식별자소거와소비시점산출계약.md)).

`Cursor` 는 `data class` 로 표현하며 `init` 블록에서 invariant 를 검증합니다 (`charOffset >= 0`). 비동등 paragraph 길이 검증은 모델 변경 시점에 호출자 책임.

```kotlin
data class Cursor(
    val paragraphId: ParagraphId, // 유일 SSoT 식별자 — reflow 시 보존, 격상은 시작 경계
                                  //  split 대상만 재매핑 (§6.2)
    val charOffset: Int,          // paragraph 안 char 인덱스 (0-based, run 경계 무관)
    val affinity: CursorAffinity = CursorAffinity.Downstream  // wrap·페이지 fit 경계 caret 시각 축
) {
    init {
        require(charOffset >= 0) { "charOffset must be non-negative, was $charOffset" }
    }

    /** paragraphId·charOffset 만으로 논리 위치 동등을 판정 — affinity 무감. */
    fun samePositionAs(other: Cursor): Boolean =
        paragraphId == other.paragraphId && charOffset == other.charOffset
}
```

| 필드 | 의미 | 보존 정책 |
|------|------|----------|
| `paragraphId` | 유일 SSoT 식별자 — paragraph 인스턴스 자체는 reflow / 격상에서 이동만 되고 인스턴스 동일성 유지. 격상 시작 경계에서 paragraph 가 분할되면 재매핑 (§6.2) | reflow 후에도 그대로 유효, 격상 후에는 §6.2 의 splitMappings 대상일 때만 재매핑 |
| `charOffset` | paragraph 안 0-based char 인덱스. paragraph 의 모든 Run.text 를 concat 한 문자열의 인덱스. Run 경계 무관 | reflow 영향 0 (paragraph 내부 char 자체는 reflow 가 변경하지 않음), 격상 재매핑 시 분할 경계 기준으로 조정 (§6.2) |
| `affinity` | 같은 `charOffset` 이 두 시각 자리(wrap 경계·페이지 fit 경계)를 가질 때 앞 줄 끝(Upstream)·다음 줄 시작(Downstream) 중 어느 쪽인지의 1비트 힌트. **세션 내 축** — `.dnote` 직렬화 경계 밖이며 비영속, 재열기 시 항상 `Downstream` 으로 복원된다. 유효성은 보유값이 아니라 소비 질의(`LayoutEngine`)가 판정한다 — 무효한 `Upstream` 은 `Downstream` 과 같은 결과를 낸다 | reflow·재-layout 을 가로질러 재정착 의무 없음(힌트라 새 격자에서 소비 질의가 다시 판정), 저장·재열기 왕복에서 소실 |

**핵심 보존 원칙**: ParagraphId 는 reflow 에서 보존됩니다 — paragraph 인스턴스 자체가 다른 EphemeralPage / PermanentPage 로 "이동" 되더라도 ParagraphId 동일성은 유지됩니다 ([Domain Model §3.7](../domain-model/docunote-domain-model-spec.md), [LayoutEngine §10.2](../layout-engine/docunote-layout-engine-spec.md) — 후자는 reflow 한정 서술입니다). 격상에서는 **시작 경계 split 대상이 아닐 때만** 보존되며, split 대상 paragraph 의 ParagraphId 는 소멸하고 `PromotionResult.splitMappings` 로 좌/우 두 새 ParagraphId 에 재매핑됩니다 (§6.2). Editor 는 cursor 를 ParagraphId 로 추적하면 reflow 영향을 자연스럽게 흡수하고, 격상은 이 재매핑 한 지점으로만 흡수합니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/editor/Cursor.kt:Cursor`.

### 3.2 selection 표현 (anchor + focus) [계약]

selection 은 **anchor (시작점) + focus (끝점)** 의 두 cursor 로 표현됩니다. `Selection` 은 `data class` 로 표현하며 자체 invariant 검증을 갖지 않습니다 — anchor 와 focus 는 서로 다른 PermanentPage(흐름)에 속할 수 있고(§6.3), 두 끝의 Document 순서 정렬이나 흐름별 구간 분해처럼 `Document` 를 필요로 하는 판정은 모델 생성자가 아니라 selection 을 소비하는 명령·질의가 소비 시점에 수행합니다.

```kotlin
data class Selection(
    val anchor: Cursor,
    val focus: Cursor
) {
    /** anchor.samePositionAs(focus) — 논리 위치만 비교하며 affinity 에는 무감하다 (§3.1) */
    val isCollapsed: Boolean
        get() = anchor.samePositionAs(focus)

    /** 동일 paragraph 안 charOffset 순서로 앞서는 cursor. cross-paragraph 면 anchor 반환 (호출자가 Document 기반 helper 로 정확한 정렬 결정). */
    fun start(): Cursor

    /** 동일 paragraph 안 charOffset 순서로 뒤서는 cursor. cross-paragraph 면 focus 반환 (호출자가 Document 기반 helper 로 정확한 정렬 결정). */
    fun end(): Cursor
}
```

`start()` / `end()` 는 동일 paragraph 안 charOffset 비교만 안전 수행합니다. anchor 와 focus 가 다른 paragraph 에 있을 경우 anchor / focus 를 그대로 반환하며, cross-paragraph 정렬은 호출자가 `Document` 의 paragraph 순서 정보로 결정합니다.

isCollapsed selection 은 단순 cursor 와 동치 (시각적으로 selection rectangle 0). LayoutEngine.resolveSelectionBounds 호출 시 빈 list 반환.

**흐름 횡단 selection**: anchor 와 focus 가 서로 다른 PermanentPage 에 속하는 selection 의 생산·소비 규칙은 §6.3 에서 정의.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/editor/Selection.kt:Selection`.

### 3.3 cursor 화면 좌표 query — `LayoutEngine.resolveCaretPosition` [목표 설계]

cursor 의 화면 좌표는 소비자(화면의 caret 그리기 · 되돌림 지점 가시화 · 뷰포트 앵커 등)가 편집 화면이 쥔 LayoutEngine 의 `resolveCaretPosition` 에 cursor 의 식별자를 넘겨 직접 조회합니다. 편집 엔진은 caret 질의 멤버를 두지 않으며([ADR-0258](../../Decisions/ADR-0258-편집엔진공개인터페이스는프로덕션소비자가쓰는멤버로한정하고UndoRedo는명령실행으로만들어간다.md)) paragraph → Page 매핑을 직접 구현하지 않습니다. 편집 엔진 안에서 표시 페이지가 필요한 지점(전체 선택의 기준 페이지 — §24.8)도 같은 질의를 엔진이 쥔 LayoutEngine 에 합니다.

```kotlin
val caret: CaretPosition? = layoutEngine.resolveCaretPosition(
    document, cursor.paragraphId, cursor.charOffset, cursor.affinity)
```

반환된 `CaretPosition.pageId` 는 그 질의 시점의 **표시 페이지**입니다 — cursor 자신에는 반영하지 않습니다 (페이지 정체 비보유 계약, [ADR-0037](../../Decisions/ADR-0037-커서페이지식별자소거와소비시점산출계약.md)). 페이지 정체가 필요한 매 소비 시점마다 이 질의를 다시 해 재해석합니다 (§6.1).

---

## 4. 사용자 입력 → 모델 변경 명령 [목표 설계]

### 4.1 Insert (텍스트 삽입) [목표 설계]

블록 수식 문단(수식 하나만 담은 문단) 안의 삽입은 §36.3 이 정한다 — 그 앞 · 뒤 새 문단에 들어간다.

#### 4.1.1 입력 [목표 설계]

cursor 위치 `(paragraphId, charOffset)` 와 삽입할 문자열 `text`.

#### 4.1.2 알고리즘 [목표 설계]

**개행 포함 입력의 선분기**: `text` 에 `'\n'` 이 포함되면(텍스트 채널 개행 commit — §9.4 Gboard 형 `commitText("\n")` 등), 아래 알고리즘을 그대로 타지 않고 `'\n'` 을 경계로 `text` 를 segment 로 분해해 `InsertText`(각 segment) 와 `InsertParagraphBreak`(각 개행) 를 순차 실행합니다. `overrideFormat` 은 첫 segment 또는(첫 segment 가 빈 문자열이면) 첫 break 의 seed 로만 소비됩니다. 이 분기가 도메인 개행 정규화의 2 층(Editor) 거처입니다 — 실 소유자·구현 상세는 텍스트 편집 협력 객체의 줄바꿈 포함 삽입(`TextEditing.insertTextWithLineBreaks`)이며 본 절은 계약만 서술합니다.

**의사코드** (`'\n'` 미포함 단일 segment):

```
fun insertText(
    document: Document, cursor: Cursor, text: String,
    overrideFormat: TextFormat? = null
): Pair<Document, Cursor>
    //  1. paragraphId 가 속한 PermanentPage 찾기 (parent identification)
    //   해상 실패는 crash 가 아니라 NoOp 강등이다 — 커서는 문서 mutation 을 가로질러
    //   paragraph 소멸에 노출되므로, 미해상 입력은 관측성 채록 후 무변동으로 흡수한다.
    val (parentPermanent, paraIndex) =
        document.findOwningPermanentPage(cursor.paragraphId)
            ?: return NoOp("cursor-paragraph-unresolvable(${cursor.paragraphId.raw})")

    val paragraph = parentPermanent.flow.paragraphs[paraIndex]

    //  2. paragraph 의 Run 컬렉션에 text 삽입 (charOffset 위치)
    //     overrideFormat 이 non-null 이면 해당 format 으로 새 Run 생성하여 삽입.
    //     overrideFormat 이 null 이면 cursor 위치의 기존 Run.format 을 승계.
    val updatedParagraph = insertIntoParagraph(
        paragraph, cursor.charOffset, text, overrideFormat)

    //  3. parentPermanent 의 flow.paragraphs[paraIndex] 교체
    val updatedFlow = parentPermanent.flow.copy(
        paragraphs = parentPermanent.flow.paragraphs.toMutableList()
            .apply { set(paraIndex, updatedParagraph) })
    val updatedPermanent = parentPermanent.copy(flow = updatedFlow)
    val updatedDocument = document.replacePage(parentPermanent.id, updatedPermanent)

    //  4. LayoutEngine reflow 호출 — 자동 EphemeralPage 생성 cascading
    val reflowedDocument = layoutEngine.applyTextFlowChange(
        document = updatedDocument,
        changedPermanentPageIds = setOf(parentPermanent.id),
        invalidatedParagraphIds = setOf(cursor.paragraphId))

    //  5. cursor 위치 갱신 (charOffset += text.length). 커서는 페이지 정체를 보유하지
    //   않으므로 재매핑 대상이 없다 — 표시 페이지가 필요한 소비자가 소비 시점에 산출한다 (§6.1).
    //   affinity 는 Upstream 으로 조립한다 — 줄 끝 입력 직후 caret 을 방금 친 글자 뒤에
    //   그리기 위함이며, 규칙과 무효 Upstream 의 처분은 §23.4 가 소유한다.
    val newCursor = cursor.copy(
        charOffset = cursor.charOffset + text.length,
        affinity = CursorAffinity.Upstream)

    return reflowedDocument to newCursor
```

`insertIntoParagraph`(구현 `ParagraphRunEdits.insert`) 는 paragraph 의 Run 컬렉션 안에서 charOffset 이 속한 Run 을 찾아 그 Run.text 안에 문자열을 삽입합니다. `overrideFormat` 이 null 이면 기존 Run.format 을 보존합니다. `overrideFormat` 이 non-null 이면 해당 format 으로 새 Run 을 생성하여 삽입하고, 인접 동일 format Run 을 병합합니다(실명 `ParagraphRunEdits.mergeAdjacentSameFormat`). `overrideFormat` 이 null 이면 착지 Run 은 §20.2 F 와 같은 조회(`findRunIndexAtOffset`)로 정합니다 — §20.6 착지 항 위임.

선두·단독 carrier 는 그 조회가 자연 반환하여 텍스트를 우선 수령하고, 삽입 결과에서 빈 Run 은 전량 제거됩니다 (§20.4).

#### 4.1.3 LayoutEngine 호출 [목표 설계]

`layoutEngine.applyTextFlowChange(document, {parentPermanent.id}, {cursor.paragraphId})` — 변경된 paragraph 만 line layout 재계산, parentPermanent 의 cascading reflow 수행. 다른 PermanentPage 영향 0.

### 4.1.4 선택 범위 위 삽입·개행 — 선택 대체 프롤로그 [계약]

selection 이 비-collapsed 인 상태에서 `InsertText`(text 가 빈 문자열이 아닐 때) 또는 `InsertParagraphBreak` 를 dispatch 하면, `execute` 의 dispatch 레벨 공통 프롤로그가 그 명령을 실행부로 보내기 **전에** 선택 범위를 먼저 삭제(§4.2.4 의 `DeleteSelection` 실행부를 완전 실행 — reflow 포함)하고, 그 결과 문서 위에서 본 동작을 잇는다. 단일 dispatch·단일 Undo entry 이며, 대체가 실제로 적용된 dispatch 는 직전 타이핑 entry 로 흡수되지 않는다(전방 차단). 이어지는 타이핑의 흡수 여부는 §10.2.2 가 규정한다.

같은 프롤로그가 선택 위 `DeleteBackward`/`DeleteForward` 도 가로챈다(§4.2.4) — 이 절은 삽입 계열(본 동작이 텍스트를 더하는 둘)만 다룬다. 선택 위 `InsertFormula` · `InsertFragment` 도 같은 프롤로그를 탄다(§35.1 · §37.2 — `InsertFragment` 의 텍스트 서식은 아래 삽입 base 서식과 같은 원천). 범위가 블록 수식 문단에 걸리면 접합점은 §36.6 이 정한다.

**삽입 base 서식**: 본 동작이 쓰는 서식은 `command.overrideFormat`(non-null 이면 그 값 우선) 아니면 `SelectionFormat.insertionBase(document, selection)` 이 삭제 **전** 문서에서 캡처한 값이다 — 선택 첫 문자를 포함하는 길이>0 Run(전방 경계)의 format 이며, §20.2 승계 기준 F(경계에서 직전 Run)와 적용 범위가 다르다(용어는 §22). 시작 문단에 그 offset 이후 실 문자가 없으면(빈 문단 · 문단 끝에서 시작하는 다단락 선택) F(start 문단, `start.charOffset`) 로 폴백한다(zero-length carrier 포함). 삭제 후 접합 문단에서 서식을 다시 조회하면 head 좌측 조각(선택 앞 문자)의 서식이 되어 값이 달라지므로 캡처 시점이 삭제 전으로 고정된다.

**본 동작**:

| command | 본 동작 | 서식 |
|---|---|---|
| `InsertText` | 접합점(선택 삭제의 커서 착지 지점)에 삽입 | `command.overrideFormat ?: insertionBase` |
| `InsertParagraphBreak` | 접합점에서 문단 분리 | 새 문단 첫 문자의 seed 서식 = `insertionBase` |
| `InsertFragment` | 접합점에 흐름 조각 넣기(§37.2) | 텍스트 = `command.overrideFormat ?: insertionBase`, 수식 = 조각에 실린 서식 |

**흐름 횡단 선택 위 대체**: 접합점은 언제나 정렬된 선택 시작점이다. 선택이 여러 흐름(PermanentPage)에 걸쳐 있으면 선택 삭제가 흐름마다 자기 구간만 지우고 흐름을 잇지 않으므로(§4.2.4), 본 동작은 시작 흐름의 그 지점에서 일어나고 뒤 흐름들은 각자의 잔여를 그대로 남긴다 — 끝 흐름의 텍스트가 시작 흐름으로 당겨 오지 않는다. 삽입 base 는 선택 첫 문자(시작 흐름)에서 캡처한다. 흐름 경계만 덮은 선택(지울 글자가 0)은 선택 삭제가 문서를 바꾸지 않고 성공하므로 본 동작이 시작점에서 그대로 이어진다 — 입력이 삼켜지지 않는다.

빈 `InsertText`(`text.isEmpty()`)는 대체 대상이 아니다 — 대체하면 "문서는 바뀌었는데 push 0" 구멍이 생기므로, 기존 빈 텍스트 NoOp 계약(§4.1.2)을 그대로 유지하며 프롤로그를 거치지 않는다.

**강등**: 선택 삭제 자체가 `ExecutionOutcome.NoOp` 로 강등되면(§4.2.4 의 사전 검사) 본 동작 전체가 그 결과 그대로 NoOp — 본 동작은 시도되지 않는다. 반대로 선택 삭제가 성공한 뒤 본 동작이 강등되는 경우(접합점 문단 미해상 — 구조상 도달 불가)는 document 가 이미 변경됐으므로 `ExecutionOutcome.Success` 로 승격하고 경고를 채록한다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/EditorEngineImpl.kt:execute` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/SelectionReplacer.kt:replace` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/SelectionReplacer.kt:continueAfterReplacement` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/CommandTraits.kt:traits`(선택 대체 대상 — 명령 속성의 `replacement`) · `app/src/main/java/com/starpiece/docunote/domain/editor/SelectionFormat.kt:insertionBase`

관련 ADR: [ADR-0086](../../Decisions/ADR-0086-선택대체semantics의도메인단일transaction.md) · [ADR-0134](../../Decisions/ADR-0134-흐름횡단텍스트선택의개방과범위편집의흐름별구간처리.md)(흐름 횡단 선택 위 대체)(§17).

### 4.2 Delete / Backspace [목표 설계]

블록 수식 문단의 수식 삭제와 그 경계의 문단 병합은 §36.5 가 정한다.

#### 4.2.1 영향 범위 결정 알고리즘 [목표 설계]

Backspace 의 영향 범위는 **cursor 가 속한 PermanentPage 의 흐름 (자기 + 자식 EphemeralPage 들의 viewport)** 으로 한정됩니다.

**의사코드**:

```
fun resolveBackspaceImpactRange(
    document: Document, cursor: Cursor
): BackspaceImpact
    //  1. cursor 의 paragraphId 가 속한 PermanentPage 찾기
    val (parentPermanent, paraIndex) =
        document.findOwningPermanentPage(cursor.paragraphId)
            ?: return BackspaceImpact.None

    val paragraph = parentPermanent.flow.paragraphs[paraIndex]

    //  2. cursor 가 paragraph 의 첫 char 이 아니면 paragraph 안 char 삭제 (단순 케이스)
    if cursor.charOffset > 0
        return BackspaceImpact.WithinParagraph(parentPermanent.id, cursor.paragraphId)

    //  3. cursor 가 paragraph 의 첫 char 이면 paragraph 경계 처리 분기

    //   3-a. 영향 범위 = parentPermanent 의 흐름. parentPermanent 안 직전 paragraph 식별
    if paraIndex > 0
        val prevParagraph = parentPermanent.flow.paragraphs[paraIndex - 1]
        return BackspaceImpact.MergeWithPreviousParagraph(
            parentPermanent.id, prevParagraph.id, cursor.paragraphId)

    //   3-b. cursor 가 parentPermanent 의 첫 paragraph 의 첫 char
    //         = PermanentPage 의 흐름 시작. cross-PermanentPage 차단 (I-FP5).
    return BackspaceImpact.NoOp  // PermanentPage 의 첫 char 에서 Backspace 는 no-op
```

`document.findOwningPermanentPage(paragraphId)` 는 paragraph 가 어느 PermanentPage 의 `flow.paragraphs` 에 있는지 반환합니다. cursor 가 EphemeralPage 안에 표시되더라도 paragraph 의 owner 는 항상 해당 EphemeralPage 의 부모 PermanentPage 입니다 (EphemeralPage 는 viewport, paragraph 인스턴스는 parent.flow 에 보유 — [Domain Model §3.4](../domain-model/docunote-domain-model-spec.md)).

```kotlin
sealed interface BackspaceImpact {
    /** Backspace 가 paragraph 안 char 만 삭제 (paragraph 자체는 보존). */
    data class WithinParagraph(val pageId: PageId, val paragraphId: ParagraphId) : BackspaceImpact

    /** Backspace 가 paragraph 경계 — 직전 paragraph 의 마지막 char 삭제 (paragraph 병합). */
    data class MergeWithPreviousParagraph(
        val pageId: PageId,
        val previousParagraphId: ParagraphId,
        val currentParagraphId: ParagraphId
    ) : BackspaceImpact

    /** Backspace 가 PermanentPage 의 첫 char — no-op (I-FP5 강제). */
    data object NoOp : BackspaceImpact

    /** cursor 가 유효 paragraph 에 매핑되지 않음 (illegal state). */
    data object None : BackspaceImpact
}
```

#### 4.2.2 PermanentPage 첫 char 정책 (no-op) [계약]

`BackspaceImpact.NoOp` 케이스는 cursor 가 PermanentPage 의 첫 paragraph 의 charOffset == 0 인 상태입니다. 이 위치에서 Backspace 는 모델 변경을 발생시키지 않습니다 (cursor / Document 모두 무변동).

이 정책은 [Domain Model invariant I-FP5](../domain-model/docunote-domain-model-spec.md) (PermanentPage 들 간 흐름 격리) 를 입력 시점에 강제하기 위함입니다. 두 PermanentPage 의 흐름을 합치는 명령은 없으며, **Backspace 도 흐름을 합치지 않습니다** — 두 PermanentPage 의 격리를 입력 path 에서 정적 보장합니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/editor/engine/TextEditing.kt:resolveBackspaceImpactRange`.

#### 4.2.3 cross-PermanentPage 차단 [목표 설계]

§4.2.1 의 알고리즘이 영향 범위를 cursor 의 owner PermanentPage 로 제한하므로, Backspace 의 결과 mutation 은 항상 owner PermanentPage 의 `flow.paragraphs` 에만 발생합니다. 다른 PermanentPage 의 `flow.paragraphs` 는 절대 변경되지 않습니다.

**의사코드 (Delete / Backspace 통합 처리)**:

```
fun deleteBackward(
    document: Document, cursor: Cursor
): Pair<Document, Cursor>
    val impact = resolveBackspaceImpactRange(document, cursor)

    when impact
        is BackspaceImpact.WithinParagraph ->
            //  paragraph 안 charOffset - 1 위치의 char 삭제
            val paragraph = document.findParagraph(impact.paragraphId)!!
            val updatedParagraph = removeCharAt(paragraph, cursor.charOffset - 1)
            val updatedDocument = document.replaceParagraphInPermanent(
                impact.pageId, impact.paragraphId, updatedParagraph)
            val reflowed = layoutEngine.applyTextFlowChange(
                updatedDocument,
                changedPermanentPageIds = setOf(impact.pageId),
                invalidatedParagraphIds = setOf(impact.paragraphId))
            val newCursor = cursor.copy(charOffset = cursor.charOffset - 1)
            return reflowed to newCursor

        is BackspaceImpact.MergeWithPreviousParagraph ->
            //  현 paragraph 와 직전 paragraph 병합 (직전 paragraph 끝에 현 paragraph append)
            val mergedParagraph = mergeParagraphs(
                document.findParagraph(impact.previousParagraphId)!!,
                document.findParagraph(impact.currentParagraphId)!!)
            val updatedDocument = document.replaceParagraphInPermanent(
                impact.pageId, impact.previousParagraphId, mergedParagraph
            ).removeParagraphFromPermanent(impact.pageId, impact.currentParagraphId)
            val reflowed = layoutEngine.applyTextFlowChange(
                updatedDocument,
                changedPermanentPageIds = setOf(impact.pageId),
                invalidatedParagraphIds = setOf(impact.previousParagraphId))

            //   cursor 를 병합 지점으로 이동 (이전 paragraph 끝 = 현 paragraph 시작 위치)
            val previousLength = lengthOfParagraph(
                document.findParagraph(impact.previousParagraphId)!!)
            val newCursor = Cursor(impact.previousParagraphId, previousLength)
            return reflowed to newCursor

        is BackspaceImpact.NoOp ->
            return document to cursor  // 무변동

        is BackspaceImpact.None ->
            //  paragraphId 미해상 — crash 가 아니라 NoOp 강등 + 관측성 채록 (§4.1.2 와 동일 정책)
            return NoOp("cursor-paragraph-unresolvable(${cursor.paragraphId.raw})")
```

`Delete` 키 (정방향 삭제) 는 대칭적으로 `cursor.charOffset == paragraph.length` 분기로 처리하며, 영향 범위 결정 알고리즘은 동일하게 owner PermanentPage 안으로 한정됩니다 (마지막 paragraph 의 마지막 char 에서 Delete 는 no-op).

### 4.2.4 선택 범위 삭제 — `DeleteSelection` 과 선택 위 Backspace/Delete [계약]

`EditorCommand.DeleteSelection`(무인자)은 현재 selection 범위를 삭제한다. anchor / focus 를 Document 순서로 정렬한 뒤 그 범위의 텍스트를 지우고, 커서는 범위 시작(= 접합점)에서 collapse 된다(블록 수식 문단 때문에 앞 · 뒤 잔여를 잇지 않거나 빈 앞 잔여를 지우면 접합점은 §36.6). 범위가 여러 흐름(PermanentPage)에 걸쳐 있으면 흐름마다 자기 구간만 지우고 흐름을 잇지 않는다(아래 "흐름별 구간 삭제").

**사전 검사 3갈래** — 아래 중 하나라도 성립하면 `ExecutionOutcome.NoOp(reason)` 으로 강등하고 document/cursor/selection 을 입력 그대로 보존한다.

1. `selection.isCollapsed`
2. 정렬된 시작·끝 어느 쪽이든 소유 `PermanentPage` 로 해상되지 않음(정렬 helper `orderSelectionEndpoints` 의 동일 문단 단축 갈래는 owner 해상을 하지 않고도 non-null 을 돌리므로, 실행부가 `findOwningPermanentPage` 로 양 끝점을 각각 명시 재검사한다 — non-null 을 owner 해상 보장으로 오독하지 않는다)
3. 어느 쪽 offset 이든 그 끝점 문단(시작점은 시작 흐름, 끝점은 끝 흐름의 문단)의 길이 상한을 벗어남

**흐름별 구간 삭제와 reflow**: 정렬된 범위를 `Document.flowSegmentsBetween` 으로 흐름 구간(§22)으로 나눈다 — 시작 흐름은 시작점부터 흐름 끝까지, 사이 흐름은 전부, 끝 흐름은 흐름 머리부터 끝점까지이며, 문단이 없는 흐름은 건너뛴다. 빈 구간(시작 = 끝)은 버린다. 남은 구간마다 owner-local `FlowCharSpan`(시작/끝 문단 index·char offset 4정수)으로 사상해 `deleteFlowCharRange` 코어를 호출하고 그 owner 를 결과 paragraph 리스트로 교체한다 — 코어는 정규화 없는 순수 범위 삭제이며, DeletePage 전용 선행 break 소비 정규화(`normalizeBandForDeletion`, §8.7.4)는 이 경로를 거치지 않는다(§20.3 이 소유). 흐름끼리는 잇지 않는다 — 시작 흐름은 시작점 뒤가, 끝 흐름은 끝점 앞이 지워지고, 사이 흐름에는 첫 문단 식별자를 승계한 빈 문단 하나가 남는다. PermanentPage · overlays · `pageSettings` 는 모두 존치한다. reflow 는 바뀐 흐름의 owner 전부(`changedPermanentPageIds`)와 각 접합 문단(`invalidatedParagraphIds`)을 **한 번의** `layoutEngine.applyTextFlowChange` 로 요청한다 — reflow 는 코어 호출자의 의무이며 생략하면 캐시가 삭제 전 줄 구성으로 착지한다.

**흐름 경계만 덮은 선택**: 구간이 전부 비면(앞 흐름 마지막 문단 끝 ~ 다음 흐름 첫 문단 머리처럼 지울 글자가 0) 문서는 입력 인스턴스 그대로이고 reflow 요청도 없이 `ExecutionOutcome.Success` 로 시작점에 collapse 한다 — 선택 대체 프롤로그(§4.1.4)가 본 동작을 시작점에서 잇기 위해 필요한 성공이다. 이 경로에서도 Undo entry 가 하나 쌓인다(문서 내용은 같다).

**커서 착지**: 정렬된 시작점에 collapse — 시작 흐름 구간의 접합점(`deleteFlowCharRange` 의 접합 규칙: head 잔여 문단 id · 시작 offset)과 같은 값이므로, 시작점이 흐름 끝이라 시작 흐름 구간이 비어 버려져도 같은 식으로 성립한다.

**Backspace/Delete 는 선택 삭제가 완결 동작**: §4.1.4 의 프롤로그가 선택 위 `DeleteBackward`/`DeleteForward` 도 가로채며, 이 둘의 본 동작은 항등(continuation 없음)이다 — 선택 삭제 위에 앞/뒤 1글자를 추가로 지우면 "선택 삭제 하나" 라는 사용자 의도를 벗어난다.

**Undo/buffer**: 명령 속성 `EditorCommand.traits()`(`else` 없는 전수 `when`)에서 `DeleteSelection` 은 다른 mutation 명령과 동형으로 `recordsUndo = true` 이고 실제 기록은 outcome 판정(`mutatesForUndo` — NoOp 이면 자동으로 push 0)이다. 흐름 횡단 삭제도 단일 dispatch 이므로 Undo 1단위로 전 흐름이 복원된다. `bufferable = false` — 독립 dispatch(메뉴 "삭제"·잘라내기)는 항상 별도 entry.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:DeleteSelection` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/SelectionEditing.kt:deleteSelection` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/FlowRangeDeletion.kt:deleteFlowCharRange` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/FlowRangeDeletion.kt:FlowCharSpan` · `app/src/main/java/com/starpiece/docunote/domain/editor/SelectionOrdering.kt:orderSelectionEndpoints` · `app/src/main/java/com/starpiece/docunote/domain/document/FlowSegments.kt:flowSegmentsBetween`

관련 ADR: [ADR-0086](../../Decisions/ADR-0086-선택대체semantics의도메인단일transaction.md) · [ADR-0134](../../Decisions/ADR-0134-흐름횡단텍스트선택의개방과범위편집의흐름별구간처리.md)(흐름별 구간 삭제·비접합)(§17).

### 4.3 Format (서식 적용) [목표 설계]

#### 4.3.1 Run 분할 / 병합 [목표 설계]

selection 범위에 `TextFormat` 또는 `ParagraphFormat` 을 적용합니다. selection 이 Run 경계를 가로지르면 Run 분할이 발생하며, 인접 Run 의 format 이 동일해지면 Run 병합이 발생합니다.

**의사코드**:

```
fun applyTextFormat(
    document: Document, selection: Selection, formatPatch: TextFormatPatch
): Pair<Document, Selection>
    //  1. selection 을 Document 순서로 정렬해 흐름(PermanentPage)별 구간으로 나눈다 (§6.3).
    //   어느 끝점이든 소유 PermanentPage 로 해상되지 않으면 crash 가 아니라 NoOp 강등이다.
    //   선택이 여러 흐름에 걸치면 구간이 여럿이며, 2~4 를 구간마다 그 owner 에 적용한다.
    val (start, end) = orderSelectionEndpoints(document, selection)
        ?: return NoOp("cursor-paragraph-unresolvable(${selection.anchor.paragraphId.raw})")
    val segments = document.flowSegmentsBetween(
        start.paragraphId, start.charOffset, end.paragraphId, end.charOffset)
        ?: return NoOp("cursor-paragraph-unresolvable(${start.paragraphId.raw})")

    var updatedDocument = document
    val invalidatedParagraphIds = mutableSetOf<ParagraphId>()
    for segment in segments
        val parentPermanent = segment.owner

        //  2. 구간이 걸치는 paragraph 들 식별 — owner 안 startParaIndex..endParaIndex
        val paragraphIds = parentPermanent.flow.paragraphs
            .slice(segment.startParaIndex..segment.endParaIndex).map { it.id }

        //  3. 각 paragraph 의 Run 컬렉션을 구간 범위에 맞춰 분할 + format 적용
        //   (시작 문단은 구간 시작 offset 부터, 끝 문단은 구간 끝 offset 까지, 중간 문단은 전체)
        val updatedParagraphs = paragraphIds.map { paraId ->
            val paragraph = document.findParagraph(paraId)!!
            val (segStartOffset, segEndOffset) = clipSegmentToParagraph(
                segment, paragraph, paraId)
            val splitParagraph = splitRunsAtCharOffset(paragraph, segStartOffset, segEndOffset)
            val formattedParagraph = applyFormatToRunRange(
                splitParagraph, segStartOffset, segEndOffset, formatPatch)
            mergeAdjacentSameFormatRuns(formattedParagraph)
        }

        //  4. parentPermanent 의 flow.paragraphs 에 updated paragraphs 반영 — 흐름끼리는 잇지 않는다
        val updatedFlow = replaceParagraphsInFlow(parentPermanent.flow, updatedParagraphs)
        val updatedPermanent = parentPermanent.copy(flow = updatedFlow)
        updatedDocument = updatedDocument.replacePage(parentPermanent.id, updatedPermanent)
        invalidatedParagraphIds += paragraphIds

    //  5. LayoutEngine reflow — 바뀐 흐름 전부를 한 번에 요청한다
    //   (format 변경은 line layout / page boundary 에 영향 가능)
    val reflowed = layoutEngine.applyTextFlowChange(
        updatedDocument,
        changedPermanentPageIds = segments.map { it.owner.id }.toSet(),
        invalidatedParagraphIds = invalidatedParagraphIds)

    //  6. selection 은 그대로 유효 (§6.1) — 서식 적용은 Run 경계만 바꾸고 paragraph 의
    //   concat 문자열을 바꾸지 않으므로 두 endpoint 의 charOffset 이 보존되고,
    //   커서는 페이지 정체를 보유하지 않으므로 PageId 재매핑 항 자체가 없다.
    return reflowed to selection
```

`splitRunsAtCharOffset` 는 의사코드의 단계 이름이다 — 같은 이름의 공용 Run 분할 함수(`domain/document/RunSplit.kt`, 한 지점에서 두 조각으로 가르는 문단 분할 · 격상 범위 추출용 — [ADR-0259](../../Decisions/ADR-0259-Run분할산식은공용함수하나가맡고서로게이트경계보정은호출자가경계정책인자로고른다.md))와 다르며, 서식 적용은 그 함수를 쓰지 않는다. 구현(`ParagraphRunEdits.applyTextFormat`)은 적용 범위와 겹치는 Run 을 최대 3 조각(before / target / after)으로 직접 가른다 (Run.text 와 Run.format 만 갈라짐, RunId 는 한 조각이 승계 + 새 RunId 발급). 의사코드의 `mergeAdjacentSameFormatRuns`(구현 `ParagraphRunEdits.mergeAdjacentSameFormat`)는 인접 Run 의 format 이 정확히 동일하면 텍스트 concat + 단일 Run 으로 병합.

ParagraphFormat 적용 (alignment / lineSpacing / firstLineIndent 등) 은 paragraph 단위로 paragraph.format 만 교체하며 Run 분할 / 병합은 발생하지 않습니다. 대상 문단은 selection 이 collapsed 면 커서 문단 하나이고, 비-collapsed 면 위 1 단계의 흐름 구간마다 시작 문단부터 끝 문단까지입니다(끝 offset 이 0 이어도 끝 문단을 포함) — 흐름 횡단 selection 이어도 같은 한 번의 reflow 와 Undo 1단위로 적용됩니다.

#### 4.3.2 Selection / cursor 분기 (TextFormatPatch dispatch 정합) [목표 설계]

`EditorCommand.ApplyTextFormat(patch)` 는 Selection 활성 / 비활성 양쪽 모두에서 dispatch 됩니다.

| 입력 상태 | 처리 |
|----------|------|
| **Selection 활성** (`selection.isCollapsed == false`) | selection 영역 안 paragraph 들의 Run 분할 + format 적용 (§4.3.1 의 본문 알고리즘). anchor / focus 를 Document 순서로 정렬(`orderSelectionEndpoints` → `orderSelectionByDocumentPositionOrNull`)한 뒤 흐름별 구간(`flowSegmentsBetween`)으로 나누고, 구간마다 시작 · 끝 offset 에서 Run 을 분할한다 — 선택 방향 · 흐름 횡단과 무관 |
| **cursor 단일 위치** (`selection.isCollapsed == true`) | **Pending Format 방식** — Document 모델 변경 없음. ViewModel 레벨에서 `pendingFormat: TextFormatPatch?` 로 저장하고, 후속 `InsertText` 시 `overrideFormat` 으로 소비 (§4.3.3) |

EditorEngine 은 `EditorCommand.ApplyTextFormat` dispatch 시 입력의 `selection.isCollapsed` 검사로 두 path 를 분기합니다 — 호출자 (ViewModel / UI) 는 selection 활성 여부를 EditorCommand 의 별도 변형으로 표현하지 않습니다 (단일 EditorCommand 로 통합 dispatch).

`ApplyParagraphFormat` 는 paragraph 단위 적용이다 — collapsed 면 cursor 문단 하나, 비-collapsed 면 문단 서식 대상 범위 `paragraphFormatTargets`(흐름마다 시작 문단부터 끝 문단까지, 끝 char offset 이 0 이어도 끝 문단 포함 — 흐름끼리는 잇지 않는다)의 문단들의 format 만 교체하며 Run 분할은 없다. 이 범위 함수는 툴바의 문단 서식 표시(§11.4.5)와 같은 단일 정의다.

#### 4.3.3 Pending Format (collapsed-selection 서식 적용) [목표 설계]

collapsed-selection 상태에서 사용자가 toolbar 의 Bold 등 서식을 토글하면, 실제 텍스트가 입력될 때까지 Document 모델을 변경하지 않습니다. 대신 ViewModel 레벨의 `pendingFormat` state 에 서식 patch 를 누적하고, 후속 텍스트 입력 시 해당 서식을 `overrideFormat` 으로 주입합니다.

##### 4.3.3.1 Pending Format 저장 [목표 설계]

```kotlin
// EditorViewModel 내부
private val _pendingFormat = MutableStateFlow<TextFormatPatch?>(null)
val pendingFormat: StateFlow<TextFormatPatch?> = _pendingFormat.asStateFlow()
```

`ApplyTextFormat(patch)` dispatch 시 `selection.isCollapsed == true` 이면:

```
fun handleApplyTextFormatCollapsed(patch: TextFormatPatch)
    val current = _pendingFormat.value
    if current == null
        _pendingFormat.value = patch
    else
        //  기존 pendingFormat 에 새 patch 를 merge (후행 patch 의 non-null field 가 우선)
        _pendingFormat.value = mergePendingFormat(current, patch)
    //  Document / Cursor / Selection 무변동
    //  outcome = Success (모델 변경 0 이지만 논리적 성공)
```

`mergePendingFormat(existing, incoming)` 은 EditorViewModel 의 private helper 로, `incoming` 의 non-null field 가 `existing` 의 동일 field 를 덮어씁니다. `existing` 이 null 이면 `incoming` 이 그대로 반환됩니다.

##### 4.3.3.2 Pending Format 소비 (InsertText 연동) [목표 설계]

`EditorCommand.InsertText` 에 `overrideFormat: TextFormat?` 파라미터가 존재합니다 (§11.1 참조).

ViewModel 의 dispatch 에서 InsertText 처리 시:

```
fun dispatchInsertText(text: String)
    val pending = _pendingFormat.value
    val override: TextFormat? = if pending != null
        //  삽입 base 서식(§4.1.4·§22)에 pendingFormat 을 적용한 결과 — 소유자는
        //  SelectionFormat.insertionBase(document, selection) 단일 질의(collapsed 갈래까지 흡수)
        val baseFormat = SelectionFormat.insertionBase(document, selection) ?: TextFormat.DOCUMENT_DEFAULT
        pending.applyTo(baseFormat)
    else
        null
    dispatch(EditorCommand.InsertText(text = text, overrideFormat = override))
    _pendingFormat.value = null   //  소비 후 해제
```

IME 조합 갱신의 커서 앞 대체(`EditorCommand.ReplaceTextBeforeCursor`, §31)도 같은 소비 경로다 — 대기 서식이 있고 `overrideFormat` 이 비어 있으면 ViewModel 이 base = `SelectionFormat.insertionBase(document, precedingTextSelection(cursor, removedCount))`(대체될 범위의 **첫** 글자 서식 — 엔진이 `overrideFormat` 없이 대체할 때 잇는 서식과 같은 범위 · 같은 질의) 위에 patch 를 얹어 `overrideFormat` 으로 채우고 대기 서식을 비운다. 대체 범위를 만들 수 없으면(범위가 커서 문단 밖) 명령도 대기 서식도 그대로 둔다(엔진 `NoOp`). 두 갈래 모두 `EditorViewModel.consumePendingFormatInto` 가 소유한다.

EditorEngine 의 `insertText` 알고리즘 (§4.1.2) 에서 `overrideFormat` 이 non-null 이면 cursor 위치의 Run.format 대신 `overrideFormat` 으로 삽입합니다.

```
fun insertText(
    document: Document, cursor: Cursor, text: String,
    overrideFormat: TextFormat?
): Pair<Document, Cursor>
    //  ... (§4.1.2 의 기존 알고리즘과 동일)
    //  단, insertIntoParagraph 호출 시 overrideFormat 이 non-null 이면:
    //    - cursor 위치에 새 Run(text, overrideFormat) 생성
    //    - 기존 Run 분할 후 overrideFormat Run 삽입
    //    - mergeAdjacentSameFormatRuns 적용
    val updatedParagraph = insertIntoParagraph(
        paragraph, cursor.charOffset, text, overrideFormat)
    //  이후 동일 ...
```

##### 4.3.3.3 Pending Format 해제 조건 [목표 설계]

pendingFormat 은 다음 이벤트 발생 시 자동 해제됩니다 (`_pendingFormat.value = null`):

| 이벤트 | 해제 사유 |
|--------|----------|
| `InsertText` · `ReplaceTextBeforeCursor` · `InsertFragment` dispatch (소비) | pendingFormat 이 overrideFormat 으로 소비됨(§4.3.3.2). 흐름 조각 붙여넣기는 준비 진입(`pasteFragment`) 때 소비해 비운다(§37.4) — 수식에는 쓰지 않는다 |
| `MoveCursor` dispatch | cursor 이동으로 서식 적용 의도 소멸 — 단 **편집 재개 배치**(`resumesEditing = true`: IME 세션(§18.8)이 비활성인 상태에서 편집을 시작하려고 놓는 tap)는 예외로 의도를 보존한다. 이동이 아니라 배치이므로 사용자의 서식 의도 컨텍스트가 바뀌지 않는다 |
| Selection 변경 (collapsed → range, 또는 다른 위치로 collapse) | 사용자 의도 컨텍스트 변경 |
| 사용자 삭제 `DeleteBackward` / `DeleteForward` dispatch | 삭제 동작으로 서식 적용 의도 소멸. IME 조합 갱신(자모 → 음절)은 커서 앞 대체 하나로 들어오므로(I-DIFF3) 이 행에 걸리지 않는다 |
| `DeleteSelection` dispatch | 삭제 동작으로 서식 적용 의도 소멸(삭제 계열과 동형) |
| `Undo` / `Redo` dispatch | 이전 상태로 회귀하므로 pendingFormat 무효 |

ViewModel 의 dispatch 함수에서 위 command 들에 대해 pendingFormat 을 명시적으로 null 로 초기화합니다. `SelectPageText` dispatch 는 selection 을 collapsed 가 아닌 값으로 바꾸므로 "Selection 변경 (collapsed → range …)" 행이 그대로 덮는다 — 별도 행을 두지 않는다(§24.8). 재개 배치 여부는 입력 어댑터가 IME 세션 상태(§18.8)로 판정해 명령에 싣는다 — 세션이 비활성인 상태의 페이지 안 텍스트 tap 이 재개 배치이고, long-press(`SelectWordAt`)는 위 표의 Selection 변경 행 그대로 해제한다.

조합 중 서식 변경 `ApplyTextFormatToPrecedingText`(§4.3.3.5)는 pendingFormat 을 설정하지도 해제하지도 않는다 — 조합 중인 글자에 서식을 직접 입히는 명령이다.

`InsertParagraphBreak` dispatch 는 pendingFormat 을 **보존**합니다 — paragraph 분할은 owner 페이지 전환이 아니라 같은 편집 문맥 안의 연속 동작이므로, 토글 의도는 Enter 를 넘어 새 문단의 첫 입력까지 생존합니다. 새 문단 첫 `InsertText` 의 Phase 2 소비(§20 의 carrier base 위에 pendingFormat patch 가 overlay)에서 소비되며, 그 밖의 해제 조건(`MoveCursor` / selection 변경 / 삭제 / Undo·Redo)은 그대로 적용됩니다 — 전역 sticky 가 아니라 문맥 이탈에서만 해제됩니다.

##### 4.3.3.4 Toolbar 반영 (pendingFormat overlay) [목표 설계]

HOME 툴바(ToolbarPanel → HomeTab)는 선택이 없을 때 cursor 위치의 현재 서식에 pendingFormat 을 overlay 하여 표시합니다 — 서식 토글 직후 텍스트 입력 전에도(Document 무변화) 토글 상태가 보입니다. 산출은 §11.4 의 `deriveFormattingViewState` 가 하며(§11.4.4), 선택이 있으면 pendingFormat 대신 선택 범위 서식 요약을 표시합니다(§11.4.3).

##### 4.3.3.5 조합 중 서식 변경 — 조합 구간 즉시 적용 [계약]

서식 변경은 "현재 서식을 바꾸는 동작" 이다. 조합 중이 아니면 현재 서식은 다음 글자부터 적용되고(대기 서식 — §4.3.3.1), 선택이 있으면 선택 범위에 적용된다. **조합 중(IME 가 아직 확정하지 않은 글자가 있는 상태)에는 그 조합 중인 글자를 선택된 텍스트처럼 다룬다** — 툴바 서식을 바꾸는 순간 조합 중인 글자에 서식이 입혀지고, 이후 조합 갱신(커서 앞 대체 — §31)이 그 서식을 잇는다.

| 표면 | 조합 중일 때 |
|---|---|
| 서식 토글 · 글자 크기 · 인라인 프리셋 글자 색 | 누르는 즉시 조합 중인 글자에 적용 |
| 문단 정렬 · 줄 간격(정렬 버튼 · 줄 간격 프리셋 메뉴) | 조합을 확정하지 않고 커서 문단(선택이 있으면 범위 문단)에 적용한다 — 텍스트 · 커서를 바꾸지 않는 명령이라 조합이 이어지고 조합 구간 표지도 남는다 |
| 팔레트 창(격자 · 최근 사용 색 · 사용자 지정 · 스포이드)에서 고른 글자 색 | 창이 열릴 때 조합이 먼저 확정되므로(§18.9 · [ADR-0153](../../Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회.md)) 고르는 시점에는 조합 중이 아니다 — 다음 입력부터(대기 서식) |

조합 구간은 언어 · IME 와 무관하게 IME 버퍼의 조합 구간 그대로다 — 영문을 단어 단위로 조합하는 IME(Gboard)에서 단어 도중 서식을 바꾸면 그때까지 친 단어 부분에 적용된다.

라우팅은 `applyToolbarTextFormat` 한 곳이 소유한다 — `ImeInputCoordinator.applyFormatToComposition` 이 조합 구간에 적용하면(`true`) 끝, 아니면 `ApplyTextFormat`(선택 범위 · 대기 서식)으로 보낸다. 조합 구간 판정 · 명령 · 재기준선의 규칙은 §31(I-EE12)이 소유한다. 문단 정렬 · 줄 간격(`ApplyParagraphFormat`)은 `ImeInputCoordinator.dispatchTextNeutral` 로 보낸다 — dispatch 직전 재기준선이 관측과 맞았으면 dispatch 뒤 재기준선을 다시 잡는다. 문단 서식은 텍스트 · 커서를 바꾸지 않으므로 다시 잡는 재기준선이 전진시키는 것은 자기 dispatch 의 문서 세대뿐이며, 조합 갱신과 확정된 글자의 IME 삭제처럼 제거를 동반한 다음 IME 값이 "밖에서 바뀐 모델" 로 거부되지 않는다(조합 중이 아니어도 같다). 직전 재기준선이 이미 어긋나 있었으면 재기준선을 건드리지 않는다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ToolbarTextFormatRouting.kt:applyToolbarTextFormat` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeInputCoordinator.kt:applyFormatToComposition` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeInputCoordinator.kt:dispatchTextNeutral` · `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:ApplyTextFormatToPrecedingText`

관련 ADR: [ADR-0192](../../Decisions/ADR-0192-IME조합갱신의단일대체명령과조합중서식변경의조합구간즉시적용.md)(§17).

---

## 5. 격상 (Promotion) 트리거 [목표 설계]

### 5.1 트리거 조건 (overlay 추가 이벤트) [목표 설계]

EphemeralPage `E` 의 `overlays` 에 비텍스트 `PageElement` (`StrokeElement` / `ShapeElement` / `ImageElement`) 가 추가되려는 시점에 격상 트리거가 발동합니다. Editor 가 이 이벤트를 catch 하여 LayoutEngine.promote 를 호출합니다.

[Domain Model invariant I-EP1](../domain-model/docunote-domain-model-spec.md) 은 EphemeralPage 의 `overlays.isEmpty()` 를 강제하므로, Editor 는 EphemeralPage 의 overlays 에 element 를 직접 추가할 수 없습니다. 추가 의도가 발생하면 반드시 격상 transaction 으로 변환됩니다. 여러 element 를 한 번에 넣는 다건 명령(붙여넣기 · 묶음의 페이지 전환 이동)도 같은 트리거로 한 번 격상한다 — 다건 명령의 격상 · 폴백 · 실패 처분은 §38.1 이 정한다.

### 5.2 LayoutEngine.promote 호출 [목표 설계]

**의사코드**:

```
fun addOverlay(
    document: Document, cursor: Cursor, target: AddOverlay.Target, newOverlay: PageElement
): Pair<Document, OverlayAddResult>
    //  target 의 산출 권위는 공급형 하나다 — Target.Page(pageId) 는 호출자가 이미 산출한
    //   PageId(손글씨·도형은 밴드 각인 ownerPageId, 이미지는 배치 모드에서 사용자가 누른 페이지).
    //   도메인은 대상을 커서에서 해상하지 않는다 (ADR-0165).
    val requestedPageId: PageId = when target
        is AddOverlay.Target.Page -> target.pageId

    //  requestedPageId 는 선행 명령의 mutation 으로 소멸했을(dangling) 수 있다 — crash 대신
    //   폴백 사다리로 귀속을 보존한다 (ADR-0031 규정 4).
    val page = document.findPage(requestedPageId)                // ① 유효하면 원형 사용
        ?: document.findOwningPermanentPage(cursor.paragraphId)  // ② 커서 소유 PermanentPage
        ?: document.pages.filterIsInstance<PermanentPage>().firstOrNull()  // ③ 첫 PermanentPage
        ?: return document to NoOp("add-overlay-target-unresolvable")      //  ④ PermanentPage 전무
    //  ②·③ 이 발동하면 원 target 과 폴백 대상 PageId 를 Logger 로 관측한다
    //   (폴백 발동은 항상 이례 상태이므로 무음으로 흡수하지 않는다).

    when page
        is PermanentPage ->
            //   PermanentPage 는 단순 overlay 추가 (격상 없음)
            val updatedOverlays = page.overlays + newOverlay
            val updatedPage = page.copy(overlays = updatedOverlays)
            //  귀속 대상은 폴백 결과 page 자신이다 (원 pageId 가 아니다)
            val updatedDocument = document.replacePage(page.id, updatedPage)
            //  LayoutEngine reflow 불필요 (overlays 는 흐름과 무관)
            return updatedDocument to OverlayAddResult.AddedToPermanent

        is EphemeralPage ->
            //  격상 트리거 발동 — LayoutEngine.promote 호출 (atomic)
            val promotionResult: PromotionResult = try
                layoutEngine.promote(document, page.id, newOverlay)
            catch (e: PromotionFailureException)
                return document to OverlayAddResult.PromotionFailed(e)

            //  splitMappings 로 cursor / selection 재매핑 (§6.2) — 여기서는 addOverlay 자체의
            //   결과 Document 만 표기, cursor 재매핑은 호출자(overlay 협력 객체 OverlayEditing)의 후처리(§5.3)
            return promotionResult.document to OverlayAddResult.PromotedAndAdded(promotedPageId = page.id)
```

```kotlin
sealed interface OverlayAddResult {
    /** PermanentPage 에 단순 추가 (격상 없음). */
    data object AddedToPermanent : OverlayAddResult

    /** EphemeralPage 격상 후 새 PermanentPage 에 추가. promotedPageId 는 PageId 승계로 동일. */
    data class PromotedAndAdded(val promotedPageId: PageId) : OverlayAddResult

    /** 격상 atomic transaction 실패 — Document 무변동. */
    data class PromotionFailed(val cause: PromotionFailureException) : OverlayAddResult
}
```

격상의 6-step atomic transaction 알고리즘은 [LayoutEngine Spec §7.2](../layout-engine/docunote-layout-engine-spec.md) 가 정의하며 본 명세에서 재명세하지 않습니다. Editor 는 호출 결과로 새 Document 인스턴스를 받거나 `PromotionFailureException` 을 처리합니다.

**EditorResult 와의 결합**: `EditorEngine.execute` 가 `EditorCommand.AddOverlay` 를 처리한 결과는 `EditorResult.outcome` 의 `ExecutionOutcome.OverlayAdded(result: OverlayAddResult)` 로 ViewModel 에 보고됩니다 (§13.1). ViewModel 은 이 outcome 을 통해 격상 발생 / 실패 케이스에 대한 UI side effect (예: 격상 실패 시 toast / snackbar) 를 결정합니다.

### 5.3 인스턴스 교체 후처리 (currentPageId / cursor / selection 갱신) [목표 설계]

격상 후 EphemeralPage 인스턴스 `E` 가 PermanentPage 인스턴스 `E'` 로 교체됩니다. PageId 는 승계되므로 (`E.id == E'.id`, [LayoutEngine §7.2 invariant I-FP3](../layout-engine/docunote-layout-engine-spec.md)) 외부 PageId 참조는 그대로 유효합니다.

**Editor 의 후처리 책임**:

| 항목 | 처리 |
|------|------|
| `currentPageId` (ViewModel state) | E.id 를 보유 중이면 그대로 유효 (PageId 승계). 갱신 불필요 |
| `cursor.paragraphId` | 격상 시작 경계에서 문단이 분할될 수 있음 — `PromotionResult.splitMappings` 로 재매핑 (§6.2). 분할 대상이 아니면 인스턴스 동일성 유지로 그대로 유효 |
| `cursor.charOffset` | 재매핑 대상이면 분할 경계(leftLength) 기준으로 조정 (§6.2). 아니면 그대로 유효 |
| `selection.anchor` / `selection.focus` | 각 endpoint 독립적으로 동일 재매핑 처리 |
| `Document` ViewModel state | 새 Document 인스턴스로 교체 (StateFlow.update). Compose recomposition 트리거 |

**의사코드 (격상 후 cursor 갱신)**:

```
fun postPromote(
    promotionResult: PromotionResult,
    previousCursor: Cursor,
    previousSelection: Selection
): Pair<Cursor, Selection>
    val newCursor = remapCursorAfterPromotion(
        previousCursor, promotionResult.splitMappings, promotionResult.document)
    val newSelection = Selection(
        anchor = remapCursorAfterPromotion(
            previousSelection.anchor, promotionResult.splitMappings, promotionResult.document),
        focus = remapCursorAfterPromotion(
            previousSelection.focus, promotionResult.splitMappings, promotionResult.document))
    return newCursor to newSelection
```

`remapCursorAfterPromotion` 은 §6.2 의 알고리즘으로 `splitMappings` 에 걸린 paragraphId 만 좌/우 분할 결과로 재매핑합니다 — `LayoutEngine.promote` 의 반환 표면 `PromotionResult(document, splitMappings)` 가 이 재매핑의 유일한 입력입니다.

### 5.4 RemoveOverlay — 격상 트리거 0 [목표 설계]

AddOverlay (§5.2) 와 비대칭적으로, **`EditorCommand.RemoveOverlay` 는 격상 트리거 가능성이 0** 입니다. PermanentPage 의 `overlays` 안 단일 element 를 식별자 (elementId) 로 제거만 수행하며, EphemeralPage 입력 시에는 NoOp (overlays.isEmpty 자명 만족 — invariant I-EP1).

**의사코드**:

```
fun removeOverlay(
    document: Document, pageId: PageId, elementId: ElementId
): Pair<Document, ExecutionOutcome>
    val page = document.findPage(pageId) ?: return document to NoOp("Page not found: ${pageId.raw}")

    when page
        is EphemeralPage ->
            //  I-EP1 자명 만족 — element 존재 불가 (overlays.isEmpty)
            return document to NoOp("EphemeralPage has no overlays — I-EP1")

        is PermanentPage ->
            if page.overlays.none { it.id == elementId }
                return document to NoOp("Element not found: ${elementId.raw}")

            //  invariant I-P3 자명 만족 — 제거는 중복 발생 0
            val updatedOverlays = page.overlays.filter { it.id != elementId }
            val updatedPage = page.copy(overlays = updatedOverlays)
            val updatedDocument = document.replacePage(pageId, updatedPage)

            //  LayoutEngine reflow 불필요 (overlays 는 흐름과 무관)
            return updatedDocument to Success
```

**invariant 영향 매트릭스**:

| Invariant | RemoveOverlay 영향 | 자명 만족 영역 |
|-----------|-------------------|--------------|
| I-D5 (ephemeralPageIds 중복 0) | 무관 (overlays 영역만) | ✅ 자명 |
| I-P3 (PermanentPage.overlays 안 ElementId 유일) | 단일 elementId 제거 — 중복 발생 0 | ✅ 자명 |
| I-EP1 (EphemeralPage.overlays.isEmpty) | EphemeralPage 입력 시 NoOp — overlays 변동 0 | ✅ 자명 |
| I-FP3 (격상 시 PageId 보존) | 격상 트리거 0 — 무관 | ✅ 영향 0 |

**EditorResult 와의 결합**: `EditorEngine.execute` 가 `EditorCommand.RemoveOverlay` 를 처리한 결과는 `EditorResult.outcome` 의 `ExecutionOutcome.Success` (정상 path) 또는 `ExecutionOutcome.NoOp(detail)` (NoOp 케이스 — Page not found / EphemeralPage 입력 / Element not found) 로 ViewModel 에 보고됩니다 (§13.1). AddOverlay 가 `OverlayAddResult` sealed wrapper 를 사용하는 것과 비대칭 — RemoveOverlay 는 격상 무관 + 단일 effect 로 신규 sealed wrapper 신설 0 (YAGNI).

**dispatch 정책**: Handwriting Eraser / Image delete / Shape delete 의 3 ViewModel 모두 `editorViewModel.dispatch(EditorCommand.RemoveOverlay(pageId, elementId))` 단일 path 로 정합 — `setDocument` 직접 호출 path 는 SSoT 위반 (Undo/Redo/snapshot/autoSave 통합 손실).

### 5.5 ReplaceOverlay — 격상 트리거 0 [목표 설계]

RemoveOverlay (§5.4) 와 대칭적으로, **`EditorCommand.ReplaceOverlay` 는 PermanentPage 의 `overlays` 안 단일 element 를 완성된 새 element 로 교체**합니다. element 의 `id` 로 기존 element 를 식별하여 copy-on-write swap 하며 (id 보존), 격상 트리거 가능성은 0 입니다 (기존 overlay 의 속성 변경 — PermanentPage 단방향 모델에서 자연 정합). EphemeralPage 입력 시에는 NoOp (overlays.isEmpty 자명 만족 — invariant I-EP1).

`RemoveOverlay(pageId, elementId)` 가 **식별자**로 제거하는 것과 대칭으로, `ReplaceOverlay(pageId, element)` 는 **완성 element** 로 교체합니다 (remove = 식별자, replace = 완성 element). element 좌표 산술 (이동 offset / 리사이즈 종횡비 / 회전 역보정 / Shape geometry 정점 재계산 / style 교체) 은 Presentation·Application Layer 의 책임이며, **Editor (Domain Layer) 는 element 의 좌표를 해석하지 않습니다** — 호출자가 산출한 element 를 id 매칭으로 그대로 swap 할 뿐입니다 (도메인 순수성).

**의사코드**:

```
fun replaceOverlay(
    document: Document, pageId: PageId, element: PageElement
): Pair<Document, ExecutionOutcome>
    val page = document.findPage(pageId) ?: return document to NoOp("Page not found: ${pageId.raw}")

    when page
        is EphemeralPage ->
            //  I-EP1 자명 만족 — element 존재 불가 (overlays.isEmpty)
            return document to NoOp("EphemeralPage has no overlays — I-EP1")

        is PermanentPage ->
            if page.overlays.none { it.id == element.id }
                return document to NoOp("Element not found: ${element.id.raw}")

            //  copy-on-write id swap — id 일치 element 만 새 element 로 교체.
            //  PermanentPage 재구성 시 id / flow / pageSettings / ephemeralPageIds 전부 승계,
            //  overlays 만 교체본으로 갱신 (RemoveOverlay 의 명시 5-필드 재구성과 동형).
            //  invariant I-P3 자명 만족 — 단일 id swap (중복 발생 0).
            val updatedOverlays = page.overlays.map { if it.id == element.id then element else it }
            val updatedPage = page.copy(overlays = updatedOverlays)
            val updatedDocument = document.replacePage(pageId, updatedPage)

            //  LayoutEngine reflow 불필요 (overlays 는 흐름과 무관 — cursor / selection 보존)
            return updatedDocument to Success
```

**invariant 영향 매트릭스**:

| Invariant | ReplaceOverlay 영향 | 자명 만족 영역 |
|-----------|--------------------|--------------|
| I-D5 (ephemeralPageIds 중복 0) | 무관 (overlays 영역만) | ✅ 자명 |
| I-P3 (PermanentPage.overlays 안 ElementId 유일) | 단일 id swap (id 보존) — 중복 발생 0 | ✅ 자명 |
| I-EP1 (EphemeralPage.overlays.isEmpty) | EphemeralPage 입력 시 NoOp — overlays 변동 0 | ✅ 자명 |
| I-FP3 (격상 시 PageId 보존) | 격상 트리거 0 — 무관 | ✅ 영향 0 |
| I-PE1 (element bounds width / height > 0) | element 가 이미 완성 상태로 입력 — bounds 양수는 element 생성 시점에 강제됨 | ✅ 자명 (PageElement 생성 시점 강제) |

**reflow 0**: overlays 교체는 텍스트 흐름과 무관하므로 (`StrokeElement` / `ShapeElement` / `ImageElement` 는 paragraph layout 에 영향 0) `LayoutEngine.applyTextFlowChange` 호출이 불필요하며, cursor / selection 은 그대로 보존됩니다 (RemoveOverlay 동형).

**EditorResult 와의 결합**: `EditorEngine.execute` 가 `EditorCommand.ReplaceOverlay` 를 처리한 결과는 `EditorResult.outcome` 의 `ExecutionOutcome.Success` (정상 교체) 또는 `ExecutionOutcome.NoOp(detail)` (NoOp 케이스 — Page not found / EphemeralPage 입력 / Element not found) 로 ViewModel 에 보고됩니다 (§13.1). RemoveOverlay 와 동형으로 신규 sealed wrapper 신설 0 (YAGNI).

**dispatch 정책**: Image / Shape 의 이동 / 리사이즈 / 회전 / 스타일 변경의 ViewModel 들은 완성 element 산출 후 `editorViewModel.dispatch(EditorCommand.ReplaceOverlay(ownerPageId, updatedElement))` 단일 path 로 정합 — `setDocument` 직접 호출 path 는 SSoT 위반 (Undo/Redo/snapshot/autoSave 통합 손실). drag 제스처 도중의 dispatch 시점 (제스처 경계에서 단일 dispatch) 은 입력 배선 영역이며, Editor 는 command 형태와 Undo 단위 (bufferable = false, §10.2.2) 만 명세합니다. Handwriting 의 `StrokeElement` 는 이동 / 리사이즈 / 회전 path 가 없어 ReplaceOverlay 대상에서 자연 제외됩니다 (AddOverlay 추가 / RemoveOverlay Eraser 삭제만). 따라서 RemoveOverlay 가 3 ViewModel (Handwriting Eraser / Image / Shape) 인 것과 대칭으로 ReplaceOverlay 는 2 ViewModel (Image / Shape) 입니다. 스타일 변경 (Shape / Image 공통) 의 builder base 는 **선택 element 의 현재 style** 입니다 (Shape 의 다음-그리기 기본 스타일이 아님) — 표시값과 base 는 동일 source 에서 파생됩니다. 내용-동일 style 의 재적용은 호출측 ViewModel 이 dispatch 전에 차단합니다 (내용-동일 dirty-guard — Shape 는 `ShapeStyle`, Image 는 `ImageStyle` data class 구조적 equality 기준. ReplaceOverlay 는 내용 동일에도 Success + bufferable = false 로 매 호출 1 Undo entry 가 되므로).

---

## 6. cursor / selection 위치 보존 [목표 설계]

### 6.1 Reflow 후 cursor 유지 (paragraphId 권위·표시 소비 시점 산출) [목표 설계]

reflow 는 paragraph 인스턴스 자체를 이동시키지 않습니다 — paragraph 가 표시되는 Page (PermanentPage 직접 영역 또는 자식 EphemeralPage 의 viewport) 는 바뀔 수 있지만, `cursor.paragraphId` 는 그 이동과 무관하게 그대로 유효합니다 (페이지 정체 비보유 계약, [ADR-0037](../../Decisions/ADR-0037-커서페이지식별자소거와소비시점산출계약.md)). **Editor 는 reflow 후 cursor 를 갱신하지 않습니다** — 페이지 정체가 필요한 소비자가 필요한 순간마다 아래 함수를 호출해 그 시점의 표시 페이지를 산출합니다.

```
fun queryDisplayPage(
    document: Document, cursor: Cursor
): CaretPosition?
    return layoutEngine.resolveCaretPosition(
        document, cursor.paragraphId, cursor.charOffset, cursor.affinity)
    //  null 이면 paragraph 가 모델에서 제거된 경우 (예: 빈 paragraph 가 Backspace 로 흡수) —
    //   호출자가 그 상황에 맞는 정책으로 대응 (crash 아님 — 명령 진입부의 paragraphId
    //   미해상은 도메인 내부에서 NoOp 강등 + 관측성 채록으로 처리한다)
```

`LayoutEngine.resolveCaretPosition` 이 반환하는 `CaretPosition.pageId` 는 그 호출 시점의 표시 페이지이며, cursor 자신에는 다시 쓰이지 않습니다 — 매 소비마다 재해석됩니다 (§3.3). Editor 는 그 외의 paragraph→Page 매핑 로직을 직접 구현하지 않습니다.

### 6.2 격상 후 cursor 재매핑 (splitMappings) [목표 설계]

격상은 EphemeralPage 인스턴스 `E` 를 PermanentPage 인스턴스 `E'` 로 교체하며 PageId 를 승계합니다 (`E.id == E'.id`, [LayoutEngine §7.2 invariant I-FP3](../layout-engine/docunote-layout-engine-spec.md)). paragraph 들은 대부분 인스턴스 동일성을 유지한 채 이동하지만, **격상 시작 경계에서 paragraph 가 분할될 수 있습니다** — 이 경우 원본 paragraphId 는 소멸하고 좌/우 두 새 ParagraphId 가 발급됩니다 ([LayoutEngine §7.2](../layout-engine/docunote-layout-engine-spec.md)). `LayoutEngine.promote` 는 이 분할 사상을 `PromotionResult.splitMappings`(`Map<ParagraphId, List<ParagraphId>>`, 원본 → `[좌, 우]`)로 반환하며, Editor 가 이를 근거로 cursor / selection 을 재매핑합니다.

**의사코드 (remapCursorAfterPromotion)**:

```
fun remapCursorAfterPromotion(
    cursor: Cursor, splitMappings: Map<ParagraphId, List<ParagraphId>>, document: Document
): Cursor
    val sides = splitMappings[cursor.paragraphId]
        ?: return cursor  //  분할 대상 아님 — 인스턴스 동일성 보존으로 그대로 유효
    val (leftId, rightId) = sides[0] to sides[1]
    val leftLength = document.findParagraph(leftId).textLength()

    return if cursor.charOffset < leftLength
        cursor.copy(paragraphId = leftId)
    else
        cursor.copy(paragraphId = rightId, charOffset = cursor.charOffset - leftLength)
```

**경계 규약**: `charOffset == leftLength` 는 **우측**(`rightId`, `charOffset = 0`)으로 수렴합니다 — 분할선의 왼쪽 마지막 fit 문자로 `leftLength` 가 산출되므로, 그 경계에 있던 cursor 는 새로 생긴 오른쪽 paragraph 의 시작으로 이동하는 편이 사용자 기대(계속 입력이 이어지는 위치)에 맞습니다.

`splitMappings` 에 없는 paragraphId(격상 대상 EphemeralPage 의 자식이 아니었거나 시작 경계에서 분할되지 않은 paragraph)는 재매핑 없이 그대로 유효합니다 — §6.1 과 마찬가지로 표시 페이지가 필요하면 소비 시점에 다시 산출합니다.

### 6.3 흐름 횡단 selection [목표 설계]

selection 의 anchor 와 focus 는 서로 다른 PermanentPage(흐름)에 속할 수 있습니다. 흐름 경계는 "새 페이지 삽입" 이 만든 경계와 넘친 장의 격상(§5)이 만든 경계를 가리지 않으며, 어느 쪽도 화면에서 자동 분할 경계와 구별되지 않습니다 — selection 은 이 경계에서 멈추지 않습니다 ([ADR-0134](../../Decisions/ADR-0134-흐름횡단텍스트선택의개방과범위편집의흐름별구간처리.md)).

**생산 — 경계에서 끝점을 되돌리지 않는다**:

| 생산자 | 규칙 |
|------|------|
| 키보드 Shift + 화살표 · Shift + Home/End (§9.4) | `ExtendSelection(Direction)` 의 focus 는 같은 target 의 `MoveCursor` 해상(§23.3 흐름 횡단 포함) 착지점 그대로다 — 흐름을 넘어 확장·축소·교차한다 |
| 선택 핸들 드래그 · long-press 유지 드래그 (§24.9 — 같은 `ExtendSelection(Coordinate)` dispatch) | hit 된 지점이 어느 흐름이든 그대로 focus 가 된다 |
| long-press 단어 선택 (§24.1) · 더블탭·트리플탭 텍스트 단위 선택 (§24.10) | 단어·문장·문단 범위는 단일 문단 안이라 언제나 한 흐름 안에서 성립한다 — 흐름 횡단은 그 뒤의 확장으로 생긴다 |
| 전체 선택 (Ctrl+A · 메뉴, §24.8) | 선택이 텍스트를 두 장 이상의 시각 페이지에 걸치면 걸친 장 전부로 넓힌다 — 결과는 흐름을 걸칠 수 있다 |

흐름 경계는 `ExtendSelection` 의 강등 사유가 아닙니다. `ExtendSelection` 이 `ExecutionOutcome.NoOp` 을 돌리는 갈래는 둘뿐이며 둘 다 흐름 경계와 무관합니다 — target 자체가 해상되지 않는 경우(`MoveCursor` 와 같은 `resolveCursorTarget` 미해상), 그리고 anchor 의 문단이 어느 PermanentPage 에도 속하지 않는 경우(소비 시점 재해석에 실패한 식별자의 처분, [ADR-0031](../../Decisions/ADR-0031-커서식별자계약과소비시점재해석.md))입니다.

**소비 — 흐름별 구간**: 범위 소비자는 Document 순서로 정렬한 selection 을 흐름 구간(§22)으로 나눠 처리합니다. 분해 규칙은 `Document.flowSegmentsBetween` 하나가 정의합니다 — 시작 흐름은 시작점부터 흐름 끝까지, 사이 흐름은 전부, 끝 흐름은 흐름 머리부터 끝점까지이며, 문단이 없는 흐름은 건너뜁니다. 선택 하이라이트 산출(`LayoutEngine.resolveSelectionBounds`), 편집 소비자, 툴바 서식 표시의 선택 범위 요약이 이 분해를 공유합니다.

| 소비자 | 흐름 횡단 selection 의 처분 |
|------|------|
| 선택 하이라이트 · 선택 핸들 · 텍스트 메뉴 anchor (§24.3 · §24.9 · §24.4) | 흐름 구간마다 표시 페이지별 fragment 를 산출해 잇는다 — 전 구간에 표출된다 |
| 추출 — 복사·잘라내기의 텍스트 (§24.2) | 흐름 경계는 줄바꿈 1자, 문단이 없는 흐름은 기여 0 |
| 범위 삭제 · 잘라내기 · 선택 대체 (§4.2.4 · §4.1.4) | 흐름마다 자기 구간만 지우고 흐름을 잇지 않는다 — PermanentPage · overlays · `pageSettings` 존치, 커서는 선택 시작점, reflow 1회, Undo 1단위 |
| 서식 적용 (§4.3.1) | 흐름마다 자기 구간에 적용한다 — reflow 1회, Undo 1단위 |
| 툴바 서식 표시 — 선택 범위 서식 요약 (§11.4.3) | 모든 흐름 구간의 보이는 글자를 한 요약으로 센다 — 흐름 경계와 문단이 없는 흐름은 기여 0 |
| 전체 선택 (§24.8) | 걸친 시각 페이지 판정이 흐름 구간 위에서 이뤄진다 |
| 페이지 단위 명령 (§8.1 · §8.6.4 · §8.7.1) | 선택과 무관하다 — 대상은 사이드바 하이라이트 페이지(삭제는 그 페이지 자체, LAYOUT 표시·적용과 새 페이지 삽입은 그 소유 PermanentPage)이며 흐름 횡단 selection 의 시작점 · focus 어느 쪽도 대상에 관여하지 않는다([ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md)) |

**흐름 격리와의 관계**: 흐름 격리([Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §4.1, I-FP5)는 "흐름을 잇지 않는다" 입니다 — 흐름 횡단 편집은 흐름마다 자기 구간 안에서만 일어나고 문단을 흐름 너머로 합치거나 옮기지 않습니다. PermanentPage 첫 문자에서의 collapsed Backspace 는 no-op 입니다(§4.2.2). 흐름 경계만 덮은 selection(지울 글자가 0)은 복사하면 줄바꿈 하나, 지우면 문서 무변동 성공 뒤 시작점 collapse 입니다(§4.2.4).

---

## 7. 외부 Reference 갱신 정책 [목표 설계]

### 7.1 PageId-based lookup [목표 설계]

ViewModel / 외부 컴포넌트가 Page 인스턴스를 직접 보유하면 격상 시 stale reference 문제가 발생합니다 (E 인스턴스가 E' 인스턴스로 교체됨). 이를 회피하기 위해 **외부 컴포넌트는 PageId 만 보유**하고, 매번 `Document.findPage(PageId)` 로 인스턴스를 lookup 합니다.

**DocumentLookups (top-level extension SSoT)**: Document v2 의 lookup helper 는 `app/src/main/java/com/starpiece/docunote/domain/document/DocumentLookups.kt` 에 top-level extension 으로 단일 정의됩니다. `Document` data class 의 본문에는 lookup 로직을 두지 않으며, 모든 호출자 (Editor / LayoutEngine / ViewModel / Renderer) 는 동일 SSoT 의 함수를 호출합니다.

```kotlin
// domain/document/DocumentLookups.kt — top-level extension SSoT
fun Document.findPage(pageId: PageId): Page?
fun Document.findParentPermanentPage(pageId: PageId): PermanentPage?
//  반환: pageId 가 EphemeralPage 인 경우 그 부모 PermanentPage. PermanentPage 인 경우 자기 자신
```

격상 시 PageId 가 승계되므로 (I-FP3) 외부 PageId 보유는 격상 후에도 유효합니다.

### 7.2 ParagraphId-based lookup [목표 설계]

cursor / selection 이 보유하는 ParagraphId 도 동일 원칙. reflow 에서는 paragraph 인스턴스 자체가 보존되며 (Domain Model 의 paragraph 는 동일 인스턴스로 다른 PermanentPage / EphemeralPage 에 표시), ParagraphId 는 그 인스턴스 식별의 SSoT 입니다. 격상은 시작 경계에서 paragraph 를 분할할 수 있으므로 split 대상만 예외이며, 그 재매핑은 `PromotionResult.splitMappings` 를 유일 입력으로 §6.2 가 수행합니다.

```kotlin
// domain/document/DocumentLookups.kt — top-level extension SSoT (계속)
fun Document.findParagraph(paragraphId: ParagraphId): Paragraph?
fun Document.findOwningPermanentPage(paragraphId: ParagraphId): Pair<PermanentPage, Int>?
//  반환: (paragraph 의 owner PermanentPage, paragraph 의 owner.flow.paragraphs 안 인덱스)
```

`findOwningPermanentPage` 는 cursor 의 영향 범위 결정 / paragraph 변경 시 owner page 식별에 사용됩니다 (§4 의 모든 명령에서 호출).

페이지 관리 액션(§8.7)과 커서의 `PermanentPage` 흐름 횡단(§23.3)이 소비하는 술어·조회도 같은 top-level extension SSoT 에 둡니다 — 술어 리터럴이 application/presentation 레이어로 복제되지 않도록 정의를 도메인 단일 지점에 고정하기 위함입니다.

```kotlin
// domain/document/DocumentLookups.kt — 페이지 관리 액션 · 커서 흐름 횡단용 (계속)
fun Document.findPreviousPermanentPage(pageId: PageId): PermanentPage?
//  pages 순서에서 대상 앞의 마지막 PermanentPage — 커서 Left 방향 흐름 횡단(§23.3)의 이전 페이지 조회
fun Document.findNextPermanentPage(pageId: PageId): PermanentPage?
//  pages 순서에서 대상 뒤의 첫 PermanentPage — 커서 Right 방향 흐름 횡단(§23.3)의 다음 페이지 조회
fun Document.findPreviousNonEmptyFlowPermanentPage(pageId: PageId): PermanentPage?
fun Document.findNextNonEmptyFlowPermanentPage(pageId: PageId): PermanentPage?
//  위 두 조회를 빈 flow PermanentPage 를 건너뛰며 반복 적용 — §23.3 Left/Right 흐름 횡단의
//  착지 문단 탐색
fun Document.canDeletePage(): Boolean
//  = pages.size > 1 — §8.7.2 마지막 페이지 가드의 술어 정의
fun Document.isPageContentEmpty(pageId: PageId): Boolean
//  삭제 시 파괴될 콘텐츠(표시 텍스트 또는 overlays) 유무 — §8.7.7 확인 게이트의 술어 정의
fun Document.pageNumberOf(pageId: PageId): Int?
//  pageId 의 1-based 평탄 페이지 번호(EphemeralPage 포함 pages 순서) — §8.7.7 확인 문면의
//  대상 번호 사상, 미존재 null
```

### 7.3 Document immutable copy 정책 [목표 설계]

Document 자체는 매 변경마다 새 인스턴스로 표현됩니다 (Kotlin `data class` copy 패턴 — 깊은 구조적 동치 + 변경된 부분 트리만 새 인스턴스).

**ViewModel state 갱신 패턴**:

```kotlin
class EditorViewModel(
    private val editorEngine: EditorEngine
) : ViewModel() {

    private val _document = MutableStateFlow<Document>(Document.empty())
    val document: StateFlow<Document> = _document.asStateFlow()

    fun dispatch(command: EditorCommand) {
        val current = _document.value
        val result = editorEngine.execute(current, command, currentCursor, currentSelection)
        _document.value = result.document  // 새 인스턴스 → Compose recomposition
        currentCursor = result.cursor
        currentSelection = result.selection
        // Auto-save trigger — documentVersion 증가가 dirty 판정을 성립시킨다 (§12)
    }
}
```

`StateFlow.value =` 새 인스턴스 할당이 Compose 의 `collectAsStateWithLifecycle` 로 자동 recomposition 트리거. 외부 컴포넌트가 보유한 PageId / ParagraphId 는 새 Document 인스턴스에서도 동일 lookup 결과를 반환합니다.


---

## 8. 사용자 UI 액션 [목표 설계]

### 8.1 새 페이지 추가 [목표 설계]

사용자 의도: "현재 페이지 다음에 새 빈 페이지 삽입".

**대상 (anchor)**: "현재 페이지" 는 사이드바가 하이라이트하는 페이지(§8.7.1 — 뷰포트 중앙 페이지의 표시 사상)의 소유 PermanentPage 입니다 — 하이라이트가 EphemeralPage 면 그 부모입니다. LAYOUT 탭의 대상(§8.6.4)과 같은 기준점이며, 호출자(ViewModel)가 `Document.findParentPermanentPage(highlightedPageId)` 로 해상해 `InsertNewPageAfter(anchorPageId)` 에 싣습니다. 새 PermanentPage 는 그 페이지의 자식 chain 뒤에 섭니다 — 하이라이트가 EphemeralPage 면 그 바로 뒤가 아니라 owner chain 끝 뒤입니다. 커서 · selection 은 대상에 관여하지 않습니다([ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md)). 삽입은 커서를 새 페이지 첫 문단으로 옮기므로 화면은 커서 추종으로 새 페이지를 따라갑니다(화면 유지 요청 없음).

**새 첫 문단의 문자 서식**: 새 첫 문단은 빈 문단 carrier(§20) 하나를 싣습니다. 그 서식은 선택이 있으면 선택 대체가 쓰는 삽입 base(`SelectionFormat.insertionBase` — 선택 첫 문자를 포함하는 Run 의 서식, §4.1.4), 선택이 없으면 커서 위치의 실효 서식(§20.2 승계 기준 F)이고, 어느 쪽도 해상되지 않으면 문서 기본 서식(§20.5)입니다. 서식 원천은 anchor 인자와 무관하게 selection · cursor 로 정해집니다 — production 진입점의 anchor 는 하이라이트 페이지에서 오므로, 커서 · 선택이 하이라이트와 다른 장에 있으면 원천 문단이 anchor 페이지와 다른 흐름에 있을 수 있습니다 ([ADR-0137](../../Decisions/ADR-0137-선택중새페이지첫문단서식원천은선택시작점.md)). 선택된 텍스트는 지우지 않습니다 — 이 명령은 선택 대체 명령이 아닙니다.

#### 8.1.1 알고리즘 [목표 설계]

**의사코드**:

```
fun insertNewPageAfter(
    document: Document, cursor: Cursor, selection: Selection, anchorPageId: PageId
): Pair<Document, Cursor>
    //  anchorPageId 는 명령 인자로 흘러든 파생 식별자다 — 문서에서 소멸했을 수 있으므로
    //   fail-loud 조회 대신 단일 조회 + 무음 강등으로 처리한다 (ADR-0031).
    //   anchor 의 owner PermanentPage 를 곧바로 산출한다 (anchorPageId 가 PermanentPage 면
    //   자기 자신, EphemeralPage 면 그 부모).
    val anchorOwner: PermanentPage = document.findParentPermanentPage(anchorPageId)
        ?: return NoOp("insert-new-page-anchor-unresolvable")

    //  새 페이지의 PageSettings 결정 — anchorOwner 의 PageSettings 사본 (또는 디폴트)
    val newPageSettings = anchorOwner.pageSettings

    //  새 첫 문단의 carrier 서식 — 선택이 있으면 삽입 base, 없으면 커서 위치의 실효 서식
    //   (§8.1 도입부). anchorPageId 와 무관하다.
    val inheritedFormat = (
        if selection.isCollapsed
            document.findParagraph(cursor.paragraphId)?.findRunAtOffset(cursor.charOffset)?.format
        else
            SelectionFormat.insertionBase(document, selection)
        ) ?: TextFormat.DOCUMENT_DEFAULT

    //  새 PermanentPage 생성 (빈 흐름 — carrier 1개를 실은 빈 문단)
    val firstParagraph = Paragraph(
        id = ParagraphId.generate(),
        format = ParagraphFormat.default(),
        runs = listOf(Run(RunId.generate(), "", inheritedFormat)))
    val newPermanent = PermanentPage(
        id = PageId.generate(),
        pageSettings = newPageSettings,
        flow = TextFlow(listOf(firstParagraph)),
        ephemeralPageIds = emptyList(),
        overlays = emptyList())

    //  Document.pages 에서 anchorOwner 의 자식 chain 직후 위치에 삽입
    //   (anchorPageId 가 PermanentPage 면 자기 자식 EphemeralPage 들 다음,
    //   anchorPageId 가 EphemeralPage 면 부모 PermanentPage 의 모든 자식 다음)
    val insertIndex = computeInsertIndexAfter(document, anchorOwner)
    val updatedDocument = document.insertPageAt(insertIndex, newPermanent)

    //  LayoutEngine reflow — 새 페이지는 빈 흐름이므로 자체 boundary 만족.
    //  다른 페이지는 영향 없으므로 changedPermanentPageIds 에 새 페이지만 포함
    val reflowed = layoutEngine.applyTextFlowChange(
        updatedDocument,
        changedPermanentPageIds = setOf(newPermanent.id))

    //  cursor 를 새 페이지의 첫 paragraph 의 charOffset 0 으로 이동
    val newCursor = Cursor(firstParagraph.id, charOffset = 0)
    return reflowed to newCursor
```

`computeInsertIndexAfter(document, P)` 는 `Document.pages` 안에서 P 와 P 의 모든 자식 EphemeralPage 다음 위치를 반환합니다 (I-D4: PermanentPage 직후에 자식 EphemeralPage 들이 sequence 순서로 연속 배치 — [Domain Model §3.1, I-D4](../domain-model/docunote-domain-model-spec.md)).

#### 8.1.2 cursor 이동 정책 [목표 설계]

새 페이지 추가 후 cursor 를 새 페이지의 첫 paragraph 의 charOffset 0 으로 이동하고, selection 도 그 지점으로 접습니다. 사용자가 새 페이지 추가 액션을 호출했다는 것은 즉시 새 페이지에서 입력하려는 의도로 해석합니다.

### 8.2 글쓰기 (Insert delegate) [목표 설계]

§4.1 의 insertText 와 동일. 사용자의 키 입력 / IME commit 이 §9 의 IME 처리를 거쳐 최종적으로 `EditorCommand.InsertText` 로 dispatch 됩니다.

### 8.3 그리기 / 도형 / 이미지 삽입 (격상 트리거 가능) [목표 설계]

사용자 의도: 호출자가 정한 페이지(손글씨·도형은 그려진 밴드의 페이지, 이미지는 배치 모드에서 누른 페이지 — §5.2)에 비텍스트 PageElement 추가.

#### 8.3.1 알고리즘 [목표 설계]

§5.2 의 `addOverlay` pseudocode 흐름(§0 추상 표기 — 실 구현은 overlay 협력 객체의 private `OverlayEditing.addOverlayToPermanentPage`이며 공개 API 가 아니다) 호출. EphemeralPage 면 격상 트리거 발동, PermanentPage 면 단순 추가.

#### 8.3.2 LayoutEngine reflow 호출 여부 [목표 설계]

| 케이스 | LayoutEngine 호출 |
|--------|-------------------|
| PermanentPage 에 overlay 추가 (단순 케이스) | 호출 불필요 (overlays 는 텍스트 흐름과 무관, paragraph layout 영향 0) |
| EphemeralPage 에 overlay 추가 (격상 케이스) | `LayoutEngine.promote(...)` 가 6-step transaction + 후속 cascading reflow 까지 처리 ([LayoutEngine §7.3](../layout-engine/docunote-layout-engine-spec.md)). Editor 는 별도 reflow 호출 불필요 |

격상 후 cursor / selection 갱신은 §5.3 + §6.2 로 수행합니다.

### 8.4 페이지 나누기 (Page Split) [위임]

폐지. 사용자 표면을 먼저 제거한 뒤([ADR-0035](../../Decisions/ADR-0035-페이지분할병합기능제외.md)) 편집 명령 `SplitPageAtCursor` · 실패 outcome · 엔진 계약(`LayoutEngine.split`)도 지웠다. 절 번호는 비워 둔다.

### 8.5 페이지 합치기 (Page Merge) [위임]

폐지. 같은 결정으로 편집 명령 `MergeAdjacentPages` · 실패 outcome · 엔진 계약(`LayoutEngine.merge`)을 지웠다. 두 PermanentPage 의 흐름을 합치는 명령은 없다 — Backspace 도 합치지 않는다(§4.2.2). 절 번호는 비워 둔다.

### 8.6 페이지 설정 변경 (Apply Page Settings) [목표 설계]

사용자 의도: 명시 PermanentPage 의 PageSettings (페이지 크기 / 마진) 갱신 — 방향은 별도 축이 아니라 페이지 크기의 전치로 표현됩니다 (§26.3).

트리거: 명시 사용자 액션 (LAYOUT 탭 페이지 설정 컨트롤). 모델 변경 명령 (`EditorCommand.ApplyPageSettings`) 으로 dispatch.

호출자는 dispatch 전에 두 가지를 대조합니다. 첫째, 새 설정의 조립 base 가 대상 PermanentPage 의 현재 설정과 같은지 확인합니다 — 다르면 조립 전제가 낡은 것이므로 dispatch 하지 않습니다 (사용자가 건드리지 않은 축이 낡은 값으로 덮어써지는 것을 막습니다). 둘째, 새 설정이 대상의 현재 설정과 값이 같으면 dispatch 하지 않습니다 — 본 명령은 무변동 입력에도 성공 결과와 새 Undo 엔트리를 만들므로, 값 무변동 입력의 차단은 엔진이 아니라 호출자의 의무입니다. 대상 PermanentPage 를 해상하는 규칙은 §8.6.4 가 규정합니다.

#### 8.6.1 알고리즘 [목표 설계]

**의사코드**:

```
// 의사코드 — 구현은 서식 협력 객체 Formatting.applyPageSettings
fun executeApplyPageSettings(
    document: Document, pageId: PageId, pageSettings: PageSettings
): Pair<Document, ExecutionOutcome>
    val page = document.findPage(pageId) ?: return document to NoOp("Page $pageId not found")

    //  EphemeralPage 입력 시 NoOp (PermanentPage 만 허용 — §8.6.4 정합)
    if page is EphemeralPage
        return document to NoOp("ApplyPageSettings supports PermanentPage only; got EphemeralPage $pageId")

    val permanentPage = page as PermanentPage
    //  새 치수 밖에 놓이게 된 도형·이미지를 페이지 안으로 (손글씨 · 이미 안인 element 는 같은 인스턴스,
    //  아무것도 옮기지 않으면 원래 목록 인스턴스 — §26.5 · §30.5)
    val newRect = pageSettings.pageSize.toRectEMU()
    val overlays = permanentPage.overlays.map { it.translatedIntoPage(newRect) }
        .takeUnless { placed -> placed.indices.all { placed[it] === permanentPage.overlays[it] } }
        ?: permanentPage.overlays
    val updatedPage = permanentPage.copy(pageSettings = pageSettings, overlays = overlays)
    val updatedDocument = document.replacePage(pageId, updatedPage)

    //  Reflow — 변경 PermanentPage 만 (다른 PermanentPage 영향 0 — I-FP5 흐름 격리)
    val reflowedDocument = layoutEngine.applyTextFlowChange(
        document = updatedDocument,
        changedPermanentPageIds = setOf(pageId))
    return reflowedDocument to ExecutionOutcome.Success
```

#### 8.6.2 cursor / selection 보존 정책 [목표 설계]

PageSettings 변경은 paragraph 인스턴스 / ParagraphId 보존이므로 cursor / selection 의 paragraphId / charOffset 무영향입니다.

PageSettings 의 contentArea (페이지 크기 / 마진) 변화는 paragraph 의 line layout 을 재계산하게 만들 수 있으나 (LayoutEngine 책임), paragraph 인스턴스 자체는 보존되므로 ParagraphId-based cursor 추적은 자동으로 새 line layout 의 좌표로 매핑됩니다 — §6.1 과 동일하게, 표시 페이지가 필요한 소비자는 소비 시점에 `resolveCaretPosition` 을 다시 호출합니다.

#### 8.6.3 invariant 보장 [목표 설계]

| Invariant | 보장 방식 |
|-----------|----------|
| **I-EP2** (자식 EphemeralPage 의 pageSettings 가 부모 사본) | Reflow 시 자식 EphemeralPage 의 pageSettings 는 LayoutEngine 이 부모 PermanentPage.pageSettings 의 새 값으로 자동 갱신 |
| **I-FP5** (PermanentPage 사이의 흐름 격리) | `changedPermanentPageIds = {pageId}` 만 reflow — 다른 PermanentPage 의 paragraphs / overlays / pageSettings 무변동 |
| **I-PP3 / I-PP4** (자식 viewport coverage / 정렬) | LayoutEngine cascading reflow 가 새 contentArea 안에서 자식 EphemeralPage sequence 재구성 (자동 생성·소멸 포함) |

#### 8.6.4 EphemeralPage 입력 처리 [목표 설계]

EphemeralPage 의 `pageSettings` 는 부모 PermanentPage 의 사본 (I-EP2) 으로, 직접 변경 불가 입니다. EphemeralPage.id 가 `ApplyPageSettings.pageId` 로 입력될 경우 Editor 는 모델 변경 없이 `ExecutionOutcome.NoOp(reason)` 을 반환합니다.

호출자(ViewModel)는 dispatch 전에 대상 PermanentPage 를 해상할 책임이 있습니다. 대상은 **사이드바 하이라이트 페이지의 소유 PermanentPage** 입니다 — 하이라이트(§8.7.1)가 PermanentPage 면 그 페이지, EphemeralPage 면 `Document.findParentPermanentPage` 로 1-hop 해상한 부모입니다. 하이라이트가 EphemeralPage 여도 설정은 부모 사본(I-EP2)이라 owner 에 적용되며, 따라서 owner 와 그 자식 chain 전체가 함께 바뀝니다. 커서 · selection 은 대상에 관여하지 않습니다([ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md)). 표시(`currentPageSettings`)와 적용(`applyPageSettingsToCurrentPage`)이 같은 해상을 쓰고, 적용은 `document.value` · `highlightedPageId.value` 동기 스냅숏에서 다시 해상합니다. 해상이 실패하면(하이라이트 페이지가 사라진 전이 창) 호출자는 dispatch 하지 않고 관측성 채록 후 무시합니다 — EphemeralPage.id·미발견 pageId 입력의 엔진 NoOp 은 이 호출자 의무의 2차 방어입니다. 적용이 성공하면 화면은 커서를 따라가지 않고 적용 전 화면 중앙이 가리키던 글자 자리를 다시 중앙에 둡니다(§11.2 화면 유지 요청, [ADR-0234](../../Decisions/ADR-0234-페이지명령뒤커서보존과적용전화면중앙자리유지.md)).

### 8.7 페이지 삭제 (Page Delete) [목표 설계]

사용자 의도: "사이드바가 하이라이트하는 페이지(지금 보고 있는 페이지)를 지운다" — **파괴적** 명령입니다. 삭제는 대상 페이지가 표시하던 콘텐츠 일부 또는 전부를 영구히 제거합니다 ([ADR-0032](../../Decisions/ADR-0032-페이지삭제의파괴적명령화와자식승계의미론.md)).

트리거: 명시 사용자 액션 (INSERT 탭 "페이지 삭제" 버튼). `EditorCommand.DeletePage(pageId)` 는 대상 페이지를 싣습니다 — Backspace 는 이 명령을 트리거하지 않습니다 (§4.2.2 의 PermanentPage 첫 char Backspace no-op 정책 그대로 — 승격된 PermanentPage 는 Backspace 만으로 삭제되지 않는다는 것이 설계 의도입니다).

#### 8.7.1 대상 해상 (owner 폴백 없음) [목표 설계]

대상은 명령이 실은 페이지입니다(`EditorCommand.DeletePage(pageId)`). 편집 화면은 **사이드바가 하이라이트하는 페이지**를 싣습니다([ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md)) — 하이라이트는 뷰포트 중앙점을 품은 페이지([renderer Spec](../renderer/docunote-renderer-spec.md) §16.2)를 사이드바가 그리는 1-based 인덱스로 사상한 값이며(표시 캐시 포함 — renderer Spec §16.5), 화면이 `EditorViewModel.onHighlightedPageChanged` 로 통지해 `EditorViewModel.highlightedPageId` 가 보유합니다. 커서 · selection 은 대상 해상에 쓰이지 않습니다. 화면은 "페이지 삭제" 버튼을 누른 시점의 `EditorViewModel.deletePageTarget` 스냅숏(정체 · 번호 · 빈 여부)에서 대상을 얻어, 확인 대화상자(§8.7.7)의 문면 번호와 실행 인자가 같은 값을 씁니다. 실린 `pageId` 가 dispatch 시점 문서에 없으면 `ExecutionOutcome.NoOp("DeletePage target unresolvable")` 로 즉시 종료합니다 — 파괴 연산은 대상이 불확실하면 실행하지 않습니다.

`Document.findOwningPermanentPage` 로의 **owner 정규화 폴백은 없습니다**. 대상이 EphemeralPage 면 그 밴드 자체가 삭제 대상이며, owner PermanentPage 로 대체되지 않습니다 — owner 로 대체하면 "표시 페이지가 무엇인가"라는 질문에 "owner 가 무엇인가"의 답을 대입하는 것이 되어, 파괴 대상이 (c) 의 밴드 범위에서 (b) 의 owner fit 전량 + 첫 자식 격상으로 무음 확대됩니다.

관련 ADR: [ADR-0093](../../Decisions/ADR-0093-파괴적페이지명령대상권위의선택인지표시페이지통일.md)·[ADR-0097](../../Decisions/ADR-0097-선택소거착지의Document순서시작점규약.md)·[ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md)(§17).

#### 8.7.2 마지막 페이지 가드 [목표 설계]

`Document.canDeletePage()` (`app/src/main/java/com/starpiece/docunote/domain/document/DocumentLookups.kt`, = `pages.size > 1`) 가 false 면 — 즉 Document 에 남은 page 가 정확히 하나면 — 삭제를 진행하지 않고 `ExecutionOutcome.NoOp("DeletePage last-page-guard")` 로 종료합니다. 이 술어의 정의는 `app/src/main/java/com/starpiece/docunote/domain/document/DocumentLookups.kt` 의 `Document.canDeletePage()` 단일 소유입니다 — 삭제 버튼의 enabled 파생 상태와 실행기의 도메인 가드가 모두 이 함수를 호출하며, `pages.size > 1` 을 각 레이어에 리터럴로 복제하지 않습니다(이중 방어는 유지하되 정의는 단일).

#### 8.7.3 경로 1 — 대상이 PermanentPage (자식 보유·무자식) [목표 설계]

대상이 자식 EphemeralPage 를 보유하면:

1. 첫 자식을 `LayoutEngine.promote(document, firstChildId, newOverlay = null)` 로 격상시켜 승계합니다. `promote` 는 격상 대상 자식 이후의 후행 형제 전량도 함께 이관하므로(`[E.start, flow 끝)` 추출 — [LayoutEngine §7.2](../layout-engine/docunote-layout-engine-spec.md)), 대상이 자식을 몇 개 보유했든 첫 자식 1 회 격상 호출로 대상은 자식 0 상태에 도달합니다.
2. 자식 0 이 된 대상 PermanentPage 를 `Document.pages` 에서 단일 원소 제거합니다 (I-D4 무영향 — 자식이 없으므로 부모 직후 자식 연속 배치 불변식과 무관).
3. `DocumentValidator.validate` 로 즉시 검증합니다.

대상이 무자식 PermanentPage 이면 격상 없이 곧바로 2번부터 진행합니다.

**삭제 후 reflow 불요**: `promote` 의 마지막 step 이 부모·승계 페이지 축을 이미 cascading reflow 했고, 무자식 페이지 제거는 생존 페이지의 흐름을 변경하지 않습니다(I-FP5 흐름 격리) — 별도 reflow 호출이 불필요합니다.

**사용자 심상 정합**: 첫 자식 격상 후 대상에 남는 것은 대상이 화면에 표시하던 fit 분량뿐입니다 — 소멸하는 텍스트가 "그 페이지에 보이던 것"과 정확히 일치합니다. 자식 체인의 콘텐츠·overlays 처분 문제는 원천 부재입니다 — EphemeralPage 는 overlays 를 가질 수 없습니다(I-EP1).

**첫 PermanentPage 삭제**: 승계 페이지가 대상이 있던 슬롯(부모 직후)에 놓이므로, 대상 제거 후 승계 페이지가 첫 페이지가 되어 I-D2(`pages.first()` 는 PermanentPage)가 자연 보존됩니다 — 첫 PermanentPage 를 제거하는 경로는 이것뿐입니다.

#### 8.7.4 경로 2 — 대상이 EphemeralPage (promotion 없는 삭제) [목표 설계]

"promotion 없이"는 **최종 상태에 신규 PermanentPage 를 만들지 않는다**는 결과 모델입니다. EphemeralPage 는 자체 paragraph 를 갖지 않는 owner PermanentPage flow 의 파생 표시 슬라이스이므로, "삭제"의 실현은 owner flow 에서 그 표시 범위의 콘텐츠를 삭제하고 체인 재계산을 표준 reflow(`LayoutEngine.applyTextFlowChange`)에 위임하는 것입니다.

1. `owner = Document.findParentPermanentPage(target.id)` (orphan 이면 `NoOp` fail-safe).
2. 정규화(선행 paragraph break 소비 — 아래 문단)는 삭제 실행기(`PageStructureEditing` 의 EphemeralPage 삭제 갈래 `deletePageEphemeral`)가 코어 호출 **전**에 `normalizeBandForDeletion` 으로 수행하고, 코어(`deleteFlowCharRange`)는 정규화 없는 순수 범위 삭제만 담당합니다 — 정규화된 owner-local `FlowCharSpan` 을 받아 `owner.flow.paragraphs` 에서 그 범위의 콘텐츠를 삭제하고 범위 앞뒤 잔여를 하나의 paragraph 로 접합합니다 (`ParagraphId`/format 은 앞쪽(head) 잔여가 승계 — 접합 규칙은 Backspace/DeleteForward, 그리고 선택 범위 삭제(§4.2.4)가 공유하는 기성 규칙과 동일).
3. 접합 결과로 owner flow 를 교체하고 `layoutEngine.applyTextFlowChange(owner.id 를 포함해 changedPermanentPageIds, invalidatedParagraphIds = {접합 paragraph id})` 를 호출합니다 — Insert/Delete 와 동형의 표준 mutation 경로이며, 이 표준 경로의 Auto-Disposal + Auto-Creation 이 "아래 페이지들을 기존 체인에 잇는다"는 결과를 자연히 산출합니다(수작업 잇기 없음). `LineLayoutCache.Key` 의 `contentHash` 가 콘텐츠 변경을 자동 반영해 `invalidatedParagraphIds` 명시 전달 없이도 (거의 항상) miss 로 재계산되므로, 이 명시 전달의 실질 역할은 접합 paragraph 의 stale entry 를 eager evict 하는 것(LRU 위생)입니다.
4. `DocumentValidator.validate` 로 검증합니다.

**그 범위의 텍스트는 영구 삭제됩니다** (Undo 로만 복원 가능) — `target.flowRange` 가 표시하던 콘텐츠는 owner flow 자체에서 제거되므로, EphemeralPage 를 pages 목록에서 빼는 것과 달리 되돌릴 방법이 명령 자체에는 없습니다.

**결과 flow 비지 않음**: 자식 보유 페이지의 첫 자식 start 는 `(0,0)` 초과이므로(Auto-Creation 전제), `target.flowRange.start` ≥ 첫 자식 start > `(0,0)`. 따라서 owner 의 fit 선두 구간이 항상 잔존합니다. 이 전제는 **퇴화 구성**(contentArea 높이 < 첫 line 높이)에서도 유지됩니다 — [LayoutEngine Spec §3.4](../layout-engine/docunote-layout-engine-spec.md) 의 강제 1줄 배치가 부모에 최소 한 line 을 놓으므로 부모 fit 이 빈 범위가 되지 않기 때문입니다. 전제가 깨지려면 진행 없는 line 을 내는 결함 breaker 가 있어야 하고, 그 경우는 LayoutEngine 의 `I-LE1` 검증이 차단합니다.

**선행 paragraph break 소비 (마지막 밴드 삭제)**: 삭제 범위가 paragraph 경계에서 시작하면(`startCharInPara == 0`) 범위 안의 break 는 뒤쪽 경계에서 소비되지만, 범위가 flow 끝까지 이어지면(`endParaIndex == paragraphs.size`) 소비할 뒤쪽 break 가 없습니다. 이때 순수 문자열 의미론대로 처리하면 **빈 잔여 paragraph 하나가 owner flow 말미에 남고**, 빈 paragraph 는 높이 있는 빈 줄 1 개로 레이아웃되므로 삭제 직전 정확히 포화 상태였던 owner 가 다시 넘쳐 Auto-Creation 이 EphemeralPage 를 즉시 재생성합니다 — 페이지 수가 줄지 않고, 같은 밴드를 다시 삭제해도 동일 상태로 수렴해 지울 수 없는 페이지가 됩니다.

따라서 이 조합(`endParaIndex == paragraphs.size` ∧ `startCharInPara == 0` ∧ `startParaIndex > 0`)에 한해 삭제 시작점을 **선행 paragraph 의 끝으로 정규화**해 선행 break 를 대신 소비합니다. 이때 head 잔여는 선행 paragraph 자신(내용 무변경, `ParagraphId` 보존)이고 접합점은 그 끝 offset 입니다. `startParaIndex == 0` 이면 결과 flow 가 비게 되므로 이 정규화를 적용하지 않습니다 — 위 "결과 flow 비지 않음" 전제가 성립하는 한 도달하지 않는 방어 분기입니다. 그 전제는 강제 1줄 배치([LayoutEngine Spec §3.4](../layout-engine/docunote-layout-engine-spec.md)) 아래에서 정상 breaker 인 한 페이지 치수·여백·폰트 크기와 무관하게 성립하므로, 이 폴백의 도달 조건은 진행 없는 line 을 내는 결함 breaker 하나뿐입니다. 그 경우 빈 잔여 paragraph 가 남고 Auto-Creation 이 EphemeralPage 를 재생성해 페이지 수가 줄지 않으며, 그 상태에서 페이지 수를 줄이는 것은 본 명세의 계약 범위 밖입니다.

접합 결과 문단의 문자 서식 carrier 처분(접합으로 runs 가 비는 경우의 시드, 병합 정규화)은 §20.3·§20.4 가 소유합니다.

#### 8.7.5 커서 정책 [목표 설계]

대상은 커서가 아니라 하이라이트 페이지이므로 커서는 다른 장에 있을 수 있습니다. 커서가 지워지는 범위 **밖**이면 같은 글자 앞에 남고, 범위 **안**이면 삭제 자리로 옮깁니다([ADR-0234](../../Decisions/ADR-0234-페이지명령뒤커서보존과적용전화면중앙자리유지.md)).

| 경로 | 지워지는 범위 밖의 커서 | 지워지는 범위 안의 커서 |
|---|---|---|
| (b) 자식 승계 삭제 | 그대로 — 단 격상 split 으로 문단 id 가 다시 발급된 꼬리의 커서는 재발급 문단으로 옮긴다(split 경계 정확 일치는 우측 — 격상 페이지 선두) | 슬롯을 승계한 페이지(격상된 PermanentPage)의 첫 paragraph, offset 0 |
| (무자식) PermanentPage 삭제 | 그대로 | 대상이 있던 슬롯을 승계한 페이지의 첫 paragraph, offset 0 — 그 페이지가 EphemeralPage 인 방어 케이스에서는 owner PermanentPage 로 정규화한 뒤 그 첫 paragraph offset 0. 대상이 마지막 페이지였으면 문서 끝 |
| (c) EphemeralPage 삭제 | owner flow 밖 · 범위 앞 · 범위 끝 문단 뒤의 커서는 그대로. 범위 끝 문단의 꼬리(끝 offset 뒤)는 접합 문단으로 옮겨 `접합 offset + (offset − 끝 offset)` — 같은 글자 앞. affinity 승계 | 삭제 접합점 — 접합된 paragraph 의 삭제 시작 offset. 선행 break 소비 경로(§8.7.4)에서는 선행 paragraph 의 끝 offset |

**"범위 안" 판정**: (b) · (무자식) — 격상 재사상을 거친 커서 문단이 결과 문서에 남지 않으면 범위 안입니다(경로 1 이 지우는 문단은 격상 뒤 대상에 남은 fit 문단뿐이고, 다른 PermanentPage 의 문단(I-FP5)과 격상된 꼬리는 결과 문서에 남습니다). (c) — 커서의 owner flow 위치 `(문단, offset)` 가 정규화 범위의 시작 이상 · 끝 이하(끝 경계 포함)면 범위 안입니다. 접합은 시작 문단 앞 문단과 끝 문단 뒤 문단의 id 를 바꾸지 않습니다.

모든 경로에서 selection 은 `Selection.collapsed(newCursor)` 로 축소됩니다. 삭제가 성공하면 화면은 커서를 따라가지 않고 삭제한 슬롯에 남습니다(§11.2 화면 유지 요청 · renderer Spec §20.1 · §20.4 8 항 ⑩ · §24.8).

#### 8.7.6 실패·outcome·Undo [목표 설계]

| 상황 | Outcome | Snackbar | Undo |
|---|---|---|---|
| 성공 (모든 경로) | `Success` | 무음 | 자동 push (구조 변경 계열 — 타이핑 직후 명령과 group commit 되지 않는 별도 entry) |
| 정책 거부 (마지막 페이지 / 대상 해상 불가) | `NoOp(reason)` | 무음 (버튼 비활성이 1차 방어) | push 안 함 |
| 예외 실패 (`promote` 실패 / validator 위반 / 그 밖의 내부 예외) | `DeletePageFailed(cause: DeletePageFailureException)` | "페이지 삭제 실패: …" | push 안 함 |

**atomic 보장**: 전량 local 조립이며, **모든** 예외를 catch 해 `DeletePageFailureException` 으로 감싼 뒤 `EditorResult(원본 document, 원본 cursor, 원본 selection, DeletePageFailed(...))` 를 반환합니다 — 외부 상태는 무변동입니다. 원인 예외(`promote` 의 `PromotionFailureException` / validator 의 `DomainInvariantViolation`)는 cause 사슬에 보존되어 근본 invariant ID 추출에 쓰입니다.

**Undo 복원**: Undo 는 `DocumentSnapshot` 의 document 와 cursor 를 복원(selection 은 그 cursor 에서 collapsed — §10.3)하므로 파괴적 삭제의 역연산 설계가 불필요합니다 — 삭제된 페이지의 overlays 도 snapshot 안에서 함께 복원됩니다.

#### 8.7.7 삭제 확인 게이트 (조건부) [목표 설계]

삭제는 파괴적이고 성공 시 무음이므로, `DeletePage` 를 dispatch 하기 전에 **파괴될 콘텐츠가 있는 경우에만** 확인 다이얼로그를 거칩니다 ([ADR-0032](../../Decisions/ADR-0032-페이지삭제의파괴적명령화와자식승계의미론.md)).

판정 술어는 `Document.isPageContentEmpty(pageId)` (`app/src/main/java/com/starpiece/docunote/domain/document/DocumentLookups.kt`) 단일 소유이며, 대상 페이지는 §8.7.1 의 하이라이트 페이지입니다 — 게이팅 · 문면 번호 · 실행 인자가 버튼 tap 시점의 같은 스냅숏(`deletePageTarget`)에서 나와, 확인 다이얼로그가 묻는 페이지와 실제로 삭제되는 페이지가 갈리지 않습니다. 술어 규칙:

- **빈 PermanentPage** (overlays 없음 ∧ 모든 paragraph 텍스트 길이 0) → 파괴될 콘텐츠 없음. 다이얼로그 없이 즉시 dispatch.
- **텍스트 또는 overlays 를 보유한 PermanentPage** → 확인 다이얼로그 경유.
- **EphemeralPage** → 정의상 owner flow 의 비어있지 않은 표시 슬라이스이고 그 삭제가 owner flow 를 영구 파괴하므로(§8.7.4) **항상** 확인 다이얼로그.
- **하이라이트 페이지가 문서에 없음**(삭제 직후 화면의 다음 통지 전) → `deletePageTarget` 이 null 이고 화면은 삭제를 진행하지 않습니다. 대화상자를 연 뒤 대상이 사라졌으면 확인 시 실행기가 `NoOp` 으로 종료합니다.

다이얼로그 표시 여부의 분기는 Presentation 책임이고, ViewModel 은 원자 값 `deletePageTarget: StateFlow<DeletePageTarget?>`(정체 · 1-based 평탄 번호 · 빈 여부) 하나만 노출합니다 — 번호는 하이라이트 PageId 의 사상이며 페이지 패널 순번과 같은 평탄 순번(EphemeralPage 포함)입니다. 확인 문면은 이 번호를 밝힙니다(무음 갈래는 문면이 없습니다). Presentation 은 Document 구조에 직접 접근하지 않습니다.

관련 ADR: [ADR-0098](../../Decisions/ADR-0098-페이지삭제확인문면의대상번호표기.md) · [ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md)(§17).

---

## 9. IME 처리 [목표 설계]

### 9.1 IME 처리 아키텍처 [목표 설계]

Editor 의 IME 처리는 다음 3 컴포넌트로 구성됩니다.

```
[시스템 IME] ──InputConnection──→ [invisible BasicTextField]
                                         │
                                         ▼ onValueChange(newValue: TextFieldValue)
                                   [ImeInputCoordinator.onImeValueChange(newValue)]
                                         │
                    ① diff = computeImeTextDiff(bufferValue.text, newValue.text)
                    ② updateBuffer(newValue)  ← composition 전이 감지 + notifyComposing + buffer 대입
                    ③ diff.toEditorCommands().forEach { editorViewModel.dispatch(cmd) }
                                         │
                                         ▼
                                   [EditorEngine.execute(command)]
```

| 컴포넌트 | 위치 | 책임 |
|----------|------|------|
| invisible `BasicTextField` | `EditorScreen` (`app/src/main/java/com/starpiece/docunote/presentation/compose/screens/`) | IME 의 `InputConnection` 생성 대상. `Modifier.size(1.dp).alpha(0f)` 로 화면 비표시. |
| `ImeTextDiff` + `computeImeTextDiff` | `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeTextDiff.kt` | suffix-stripping diff 알고리즘으로 oldText / newText 비교 → `EditorCommand` 리스트 매핑. |
| `ImeInputCoordinator` | `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeInputCoordinator.kt` | composing/commit buffer(`TextFieldValue`) 소유. `onValueChange` 를 위임받아 diff 선계산 → `updateBuffer`(composition 전이 감지 + notify + buffer 대입) → `dispatch`. buffer 대입 단일 지점(§2.3.4). |

Editor (Domain Layer) 는 `EditorCommand` (InsertText / DeleteBackward 등) 만 수신합니다. IME / `InputConnection` / `TextFieldValue` 등 플랫폼 타입에 의존하지 않습니다.

### 9.2 한글 composing 처리 [목표 설계]

한글 IME 는 자모 단위 composing buffer 를 보유합니다. Compose framework 의 `BasicTextField` 는 composing 도중에도 매 자모 입력마다 `onValueChange` 를 호출하며, `newValue.text` 에는 현재 composing 상태의 전체 텍스트가 포함됩니다.

조합 중인 글자는 본문에서 caret 과 같은 색 · 두께의 밑줄(조합 구간 표지)로 확정된 글자와 구분된다 — 표시 조건 · 기하 · 매체 비출력은 §32.

#### 9.2.1 composing 갱신 (text diff → 커서 앞 대체) [목표 설계]

한글 IME 의 composing 갱신은 `ImeTextDiff` 의 suffix-stripping diff 로 자연 흡수됩니다.

| 입력 단계 | oldText | newText | ImeTextDiff 결과 | EditorCommand |
|-----------|---------|---------|------------------|---------------|
| 빈 상태 → 'ㄱ' | `""` | `"ㄱ"` | `InsertText("ㄱ")` | `InsertText("ㄱ")` |
| 'ㄱ' → '가' | `"ㄱ"` | `"가"` | `Replace(1, "가")` | `ReplaceTextBeforeCursor(1, "가", null)` |
| '가' → '간' | `"가"` | `"간"` | `Replace(1, "간")` | `ReplaceTextBeforeCursor(1, "간", null)` |
| '간' → '가나' (composing 확정 + 새 composing 시작) | `"간"` | `"가나"` | `Replace(1, "가나")` | `ReplaceTextBeforeCursor(1, "가나", null)` |

**핵심**: composing 의 자모 조합 / 분해는 모두 text diff 의 `Replace` (= 커서 앞 대체 `ReplaceTextBeforeCursor` 하나 — I-DIFF3) 로 매핑됩니다. 대체는 대체된 첫 글자의 서식을 잇는다(§31 I-EE11). Editor 는 composing 상태를 직접 관리하지 않으며, 매 `onValueChange` 의 text diff 결과를 순차 dispatch 합니다. Compose framework 가 `InputConnection` 의 composing buffer 를 관리하고, `onValueChange` 의 `newValue.text` 로 최종 결과를 전달합니다.

#### 9.2.2 composing 확정 [목표 설계]

composing 확정 (사용자가 다음 char 입력 / Space / Enter / focus 이동 등) 시 `onValueChange` 의 `newValue.composition` 이 `null` 이 됩니다. text diff 관점에서는 일반 `InsertText` 또는 `Replace` 와 동일하게 매핑됩니다. 별도 commit 전용 path 가 불필요합니다.

**확정 주체의 두 갈래**: 위 서술은 IME 자신이 `onValueChange` 로 확정을 통지하는 경우(스페이스 확정, Gboard 형 자동 확정 등)를 규정한다. Enter 는 그와 다른 갈래로도 확정될 수 있다 — 앱이 `finalizeComposingIfActive()` 를 먼저 불러 프로그래밍적으로 확정한 뒤(§9.3, §2.3.4) 원래 키를 처리하는 경로다. 두 절이 같은 Enter 를 다른 확정 주체로 규정하는 것처럼 읽힐 수 있으나 모순이 아니다 — 판별자는 "이 값 도착 시점에 조합을 처음 닫는 주체가 IME 자신인가, 이미 앱 finalize 가 닫아 두었는가" 하나이며(§25.1), IME 배치 경계(begin/finish/end) 위에서 어느 쪽이 먼저 도달하느냐로 결정된다. 두 갈래 모두 §25.2 의 기대 에코 억제 규약 아래 놓인다.

#### 9.2.3 composing 취소 [목표 설계]

composing 취소 (ESC / IME dismiss 등) 시 IME 가 composing text 를 제거하고 `onValueChange` 를 호출합니다. text diff 에서 `DeleteBackward` 가 산출되어 composing text 가 모델에서 삭제됩니다. `RollbackToSnapshot` dispatch 가 아닌, char 삭제 기반의 자연 취소입니다.

### 9.3 composing commit guard (방향키 / 제어키 입력 시 강제 commit) [계약]

하드웨어 키보드의 방향키 / Backspace / Delete / Enter 등 navigation / control 키 입력 시, composing 이 활성 상태라면 composing 을 강제 commit 한 후 원래 키를 처리합니다.

이 절은 **문서 편집 상태**(편집형 입력 필드가 focus 를 쥐지 않은 상태)를 전제로 합니다. 편집형 필드가 focus 를 쥔 상태에서는 §18.4 의 부수효과 0 원칙에 따라 이 guard 가 발화하지 않습니다 — 문서 편집이 진행 중이 아니므로 문서 composing buffer 를 건드릴 이유가 없습니다.

**동기**: composing 중 `MoveCursor` 가 EditorEngine 커서를 이동시키면, 이후 IME 의 composing 갱신이 `ImeTextDiff.Replace`(커서 앞 대체)를 산출할 때 composing buffer 가 아닌 다른 char 를 대체하여 데이터 손상이 발생할 수 있습니다.

**구현** (조상 preview 키 결선 본문 `handleEditorPreviewKey` — navigation/control 키 처리 직전):

```kotlin
if (!editableFieldFocused &&
    (
        keyEvent.key in navigationOrControlKeys ||
        (!keyEvent.isCtrlPressed && keyEvent.key in bareOnlyComposingGuardKeys)
    )
) {
    onFinalizeComposing()  // 문서 편집 상태 + composing 활성 시에만 강제 commit
}
```

`navigationOrControlKeys`(방향키 4종·Backspace·Delete·Enter·NumPadEnter 8 원소)는 Ctrl 눌림 여부와 무관하게 무조건 confirm 대상이다 — 그 8 키의 Ctrl 조합(Ctrl+방향키 뷰포트 페이지 전환 등)도 기존과 동일하게 composing 을 확정한다(무변경). Home/End 는 별도 집합 `bareOnlyComposingGuardKeys`(Home/End 2 원소)로 **Ctrl 미눌림(bare) 인 경우에만** confirm 대상에 든다 — Ctrl+Home/End(뷰포트 첫/마지막 page 로 전환, §9.4)는 이 guard 밖으로 남아 조합을 건드리지 않는다.

`finalizeComposingIfActive()` 는 composition 이 활성이면 `text` 를 보존한 채 `composition` 만 null 로 하는 **프로그래밍적** buffer 대입을 수행합니다(§2.3.4). 이 대입은 `BasicTextField.onValueChange` 를 트리거하지 않습니다 — 대신 recomposition 시점에 Compose 의 `EditingBuffer` 가 이 대입을 반영하도록 재시작을 유발하며, 그 재시작 창의 IME 입력은 플랫폼이 무음 폐기합니다(known limitation, §25.5). `ImeInputCoordinator.updateBuffer` 는 대입 자체에서 composition 전이를 동기 감지해 `notifyComposingStateChanged(false)` 를 명시 호출함으로써 composing Undo group 을 확정합니다 — IME 의 `finishComposingText()` 재진입에 의존하지 않습니다. `text` 를 보존하므로 이미 모델에 반영된 composing text 소실은 발생하지 않으며, 이 대입이 세우는 staging(`closedComposingText`)이 후속 `resetBuffer` 의 기대 에코 무장 재료가 됩니다(§25.2).

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeInputCoordinator.kt:finalizeComposingIfActive` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorKeyRouting.kt:handleEditorPreviewKey`

**대상 키**:

| 키 | 처리 |
|----|------|
| 방향키 (Left / Right / Up / Down) | composing commit → `EditorCommand.MoveCursor(direction)` |
| Backspace | composing commit → `EditorCommand.DeleteBackward` |
| Delete | composing commit → `EditorCommand.DeleteForward` |
| Enter | composing commit → `EditorCommand.InsertParagraphBreak` |
| Home / End (bare — Ctrl 미눌림) | composing commit → `EditorCommand.MoveCursor(LineStart/LineEnd)` (§23.5). Ctrl+Home/End 는 대상 밖(뷰포트 전용, §9.4) |

### 9.4 하드웨어 키보드 [목표 설계]

하드웨어 키보드 (블루투스 키보드 / 키보드 커버) 의 키 이벤트는 `EditorScreen` 의 `onPreviewKeyEvent` modifier 에서 처리됩니다. `onPreviewKeyEvent` 는 Compose 의 **ancestor-first** preview pass (root 에서 focused node 로 터널링) 로 `BasicTextField` 보다 먼저 이벤트를 수신합니다 — focus 를 쥔 자손이 있는 한 조상이 먼저 받으므로, 이 절의 표는 편집형 필드가 focus 를 쥐지 않은 (문서 편집) 상태를 전제로 합니다. 편집형 필드가 focus 를 쥔 상태의 처리는 §18.4 (focus-aware 키 pass-through) 가 규정합니다.

| 키 | 처리 |
|----|------|
| 영문 / 숫자 / 특수문자 (ASCII printable) | `EditorCommand.InsertText(char)` dispatch (§4.1) |
| Backspace | `EditorCommand.DeleteBackward` dispatch (§4.2) |
| Delete | `EditorCommand.DeleteForward` dispatch (§4.2) |
| Enter (IME / NumPad) | `EditorCommand.InsertParagraphBreak` dispatch — 조합 활성 중이면 IME 가 이 키 이벤트를 소비한 뒤 `sendKeyEvent` 로 재주입한다(HW·소프트 공용, HoneyBoard 형). 재주입은 IME 배치 경계 안(§25.1)에서 일어나므로 이 키가 도착하는 시점과 조합이 실제로 닫히는 시점이 어긋날 수 있으며, 그 어긋남의 방어는 §25.2 가 규정한다. 텍스트 채널로 `commitText("\n")` 이 도착하는 경로(Gboard 형)는 이 표 밖 — §9.2 경로로 도달해 도메인 개행 SSoT(§4.1.2)로 착지한다 |
| 화살표 (Left/Right — Character, Up/Down — 시각 라인) | `EditorCommand.MoveCursor(direction)` dispatch — cursor 이동 (모델 변경 없음). Up/Down 은 목표 X(goal X) 를 보존한다(§23) |
| Home / End (bare — Ctrl 미눌림) | `EditorCommand.MoveCursor(LineStart/LineEnd)` dispatch — 현재 시각 라인의 시작/끝으로 이동(§23.5). Shift+Home/End 는 아래 행과 동형(`resolveBareKeyRoute(shift)`)으로 같은 target 을 실은 `EditorCommand.ExtendSelection` 을 dispatch 한다 |
| Shift + 화살표 | `EditorCommand.ExtendSelection(direction)` dispatch — plain `MoveCursor` 와 같은 `resolveCursorTarget` 을 공유하므로 Up/Down 포함 도메인 해상은 이미 가능했고(§23.6), 이 키 결선(`resolveBareKeyRoute` 가 `shiftPressed` 를 인자로 받아 Shift 눌림이면 `ExtendSelection`, 아니면 `MoveCursor` 로 갈리는 `directionRoute` 헬퍼)이 존재한다. anchor 보존·focus 이동은 `ExtendSelection` 실행부(도메인)의 책임이다. selection 렌더는 §24.3 이 규정하며, 그 렌더가 소비하는 selection 은 이 결선 · long-press 단어 선택(§24.1) · 전체 선택(§24.8) 이 만든다(§24 도입부). focus 는 흐름(PermanentPage) 경계에서 되돌려지지 않는다 — 새 페이지 삽입·격상으로 생긴 경계를 넘어 확장·축소·교차한다(§6.3) |
| Ctrl+X | `ClipboardAction.Cut` dispatch — `EditorScreen` 이 host 콜백(`onCutAction`)으로 위임한다(§24.4). Shift/transform/repeat 게이트는 Z/Y 와 동일 보수 정책(Consume) |
| Ctrl+C | `ClipboardAction.Copy` dispatch — `onCopyAction` 위임. 같은 보수 정책 |
| Ctrl+V | `ClipboardAction.Paste` dispatch — `onPasteAction` 위임. 같은 보수 정책 |
| `Key.Cut` / `Key.Copy` / `Key.Paste` (Android `KEYCODE_CUT`/`KEYCODE_COPY`/`KEYCODE_PASTE` 전용 키) | bare 경로에서 같은 `ClipboardAction` 으로 라우팅 — 문자 입력이 아니므로 bare `PassThrough` 의 IME 위임 원칙과 충돌하지 않는다. Ctrl+X/C/V 와 결선을 공유(`runClipboardAction`). transform(element 변형 drag) 활성 중 차단은 **Ctrl 조합 한정**이며, 이 전용 키 경로는 게이트를 두지 않는다 — bare 라우팅 판정은 transform 활성 여부를 인자로 받지 않는다 |
| Tab / Shift+Tab | indent / outdent (paragraph format 변경 — §4.3) |
| Ctrl+B / Ctrl+I / Ctrl+U | TextFormat 토글 (§4.3) |
| Ctrl+Z / Ctrl+Y | Undo / Redo (§10) |
| Ctrl+A | `EditorCommand.SelectPageText` dispatch — selection 이 텍스트를 두 장 이상의 시각 페이지에 걸쳐 있으면 걸친 장 전부, 아니면 선택 시작점(collapsed 면 커서)의 **표시 페이지**가 표시하는 텍스트 전체(§24.8). PermanentPage 흐름 전체·문서 전체가 아니다. 조합 확정·buffer reset 은 Undo/Redo 와 동형. Ctrl+Shift+A·transform 중·held repeat 는 무동작 소비 |
| Page Up / Page Down | 뷰포트 페이지 전환 — 이전/다음 page 로 이동 ([renderer Spec §16](../renderer/docunote-renderer-spec.md) 동일 배치 정책). **`EditorCommand` 를 생성하지 않는다** — 문서 모델은 불변이며 뷰포트만 이동한다. 연속 hold/연타 시 대상이 순차 전진한다 (§18.4) |
| Ctrl+Home / Ctrl+End | 뷰포트 페이지 전환 — 첫/마지막 page 로 이동 (동일 배치 정책, 동일 command 비생성) |
| Modifier 단독 (Shift / Ctrl / Alt / Meta) | `false` return → `BasicTextField` 위임 |
| 비-ASCII / 미 처리 Key | `false` return → `BasicTextField` 위임 |

한글 입력은 시스템 IME 가 capture 하여 `BasicTextField` 의 `onValueChange` path (§9.2) 로 전달합니다. `onPreviewKeyEvent` 에서 `true` return 한 키는 `BasicTextField` 의 `InputConnection` 에 도달하지 않습니다 (중복 dispatch 회피). 한글 IME composing / commit 등은 `BasicTextField` 의 `onValueChange` path 가 흡수합니다. Page Up/Down·Ctrl+Home/End 는 `true` 를 반환하되 `EditorCommand` dispatch 를 수반하지 않습니다 (뷰포트 전용) — §18.4 가 그 인자 계약과 순차 전진 계약을 규정합니다.

### 9.5 IME 활성화 (tap → IME) [목표 설계]

사용자가 문서 영역을 Touch tap 하면 (`EditorInputLayer` 의 `executeActions` `TextTap` 갈래 → `dispatchTapAtScreenPixel`) `EditorCommand.MoveCursor` dispatch 직후 `onTapDispatched` callback 이 호출됩니다. dispatch 직전에는 `onSelectionChanging` 이 먼저 불립니다 — 툴바의 편집형 칸이 focus 를 쥐고 있으면 그 칸의 편집이 이때의 선택에 확정됩니다(§18.2 문서 조작 직전 확정).

callback 본문 (`EditorScreen` 의 state hoist 영역):
0. IME 세션 활성화(§18.8) — `readOnly` 를 거쳐 IME 세션을 여는 전제이므로 아래 두 호출보다 먼저 선다.
1. `keyboardController?.show()` — 하강 에지 미관측 기기의 표출 폴백. 세션 활성 전이만으로 프레임워크가 IME 세션을 열어 키보드까지 서므로(§18.8) 정상 경로에서는 잉여다. 인셋 하강 에지가 전달되지 않는 기기에서는 키보드가 사라져도 세션이 활성인 채로 남아 재탭이 실전이가 아니게 되고 `readOnly` 가 바뀌지 않아 프레임워크 표출도 없는데, 그 자리를 이 호출이 메운다.
2. `imeCoordinator.resetBuffer()` — buffer 를 빈 `TextFieldValue` 로 재정합하여 다음 `onImeValueChange` 가 `oldText=""` / `newText="입력문자"` 로 진입, `ImeTextDiff` 의 정확한 diff 산출 보장. (composing 활성 중이었다면 전이 감지로 group 이 먼저 확정됨.) **단** 직전 키 처리의 finalize 가 text 를 보존한 채 닫은 조합이 있었다면(§25.2), `resetBuffer` 는 그 텍스트를 기대 에코로 무장하며 — 그 뒤 IME 배치 flush 가 같은 텍스트 전량을 composition 없이 첫 값으로 올려도 그것은 새 입력이 아니라 배치 잔존물이므로 §25.2 규약이 흡수한다(대입도 dispatch 도 하지 않는다).

focus 요청은 callback 본문에 없다 — 세션 활성 전이 결선(§18.3)이 활성이 composition 에 반영된 뒤 요청한다. 이미 활성인 세션의 tap 은 focus 를 요청하지 않는다(활성 상태의 focus 보유는 §18.1 재획득 규약이 담보한다).

long-press(§24.1)는 `onTapDispatched` 를 호출하지 않는다 — 키보드 show/hide 는 하지 않되 IME 세션은 활성화하며(§18.8 — `SelectWordAt` dispatch 결과 무관 세션 활성), focus 는 세션 활성 전이 결선(§18.3)이 tap 과 같은 방식으로 요청한다 — 편집형 필드가 focus 를 쥔 채 문서를 long-press 해도 focus 와 IME 타깃이 문서로 옮겨진다. dispatch 직전에는 tap 과 같이 `onSelectionChanging`(§18.2 문서 조작 직전 확정)이 먼저 불린다. IME 동기는 composing 확정과 buffer reset 만 수행한다 (cursor 를 옮기는 명령 전반의 공통 guard — 하드웨어 방향키 경로와 같은 2단 형태). 페이지 사각형 밖(§18.8) long-press 는 단어 선택을 dispatch 하지 않는다 — 같은 지점에서 tap 은 세션을 종료하는데 long-press 가 세션을 활성화하면 가시 모순이 되기 때문이다(세션·선택 모두 무변경).

### 9.6 Open Issue [목표 설계]

모델-IME desync 의 방어는 §25.3 이 규정한다(관측 재동기 + 건전성 술어) — 자체 버퍼가 모델을 보지 못한 채 편집을 이어가는 구조적 위험은 이 절이 아니라 그쪽이 다룬다. 남는 것은 두 원리적 한계뿐이다 — §25.5 의 앱 발 재시작 창(조합 중 guard 키 입력이 그 창의 IME 입력을 무음 폐기)과, §25.2 기대 에코 억제가 **동일 텍스트 에코만** 식별한다는 경계(배치 flush 값이 기대 텍스트와 한 글자라도 다르면 새 입력으로 취급되어 억제되지 않는다). 표준 IME 흐름만 명세하는 것 자체는 무변경이다.

---

## 10. Undo / Redo [목표 설계]

### 10.1 UndoStack 구조 (snapshot 기반) [목표 설계]

Editor 는 Document snapshot 을 stack 으로 보관합니다. 각 snapshot 은 (Document 인스턴스, Cursor, Selection) 의 triple.

```kotlin
data class DocumentSnapshot(
    val document: Document,
    val cursor: Cursor,
    val selection: Selection
)

interface UndoStack {
    fun push(snapshot: DocumentSnapshot, bufferable: Boolean = true, chainable: Boolean = bufferable)
    fun undo(currentSnapshot: DocumentSnapshot): DocumentSnapshot?
    fun redo(currentSnapshot: DocumentSnapshot): DocumentSnapshot?
    fun clear()
    val canUndo: Boolean
    val canRedo: Boolean

    // Composing group API — 소유자(UndoGroupOwner: IME 조합 · 수식 편집 패널 · 지우개)가 연 group 하나
    fun beginGroup(owner: UndoGroupOwner = UndoGroupOwner.COMPOSING)
    fun commitGroup(owner: UndoGroupOwner = UndoGroupOwner.COMPOSING)
    fun cancelGroup(owner: UndoGroupOwner = UndoGroupOwner.COMPOSING): DocumentSnapshot?
    val activeGroupOwner: UndoGroupOwner?
    val isGroupActive: Boolean get() = activeGroupOwner != null
}
```

`UndoStack` 의 표준 구현 (`DefaultUndoStack`) 은 LIFO (Last-In-First-Out) `ArrayDeque` 두 개 (undoStack / redoStack) + composing group 상태 + time-based debounce buffering + 항목 수 상한(§10.5 `I-EE14`).

**push 시그니처**: `push(snapshot, bufferable, chainable)`. 두 축은 독립입니다 — `bufferable` 은 **전방** 축으로, 이번 push 가 직전 entry 로 흡수될 수 있는가를 말합니다(true 면 debounce buffer window 내에서 직전 entry 가 chainable 을 남겼을 때 skip, false 면 barrier-before 로 별도 entry 를 강제). `chainable` 은 **후방** 축으로, 이번 push 가 만든(또는 유지한) entry 로 **후속** bufferable push 가 흡수될 수 있는가를 말합니다(false 면 barrier-after 로 사슬을 여기서 끊습니다). `chainable` 의 기본값은 `bufferable` 이므로, 지정하지 않으면 종전 한 축 의미와 정확히 같습니다.

**Composing group API**: IME composing (한글 자모 조합 등) 의 자모 단위 text diff (§9.2) 가 매 `onValueChange` 마다 개별 EditorCommand 로 dispatch 되므로, composing 시작 ~ commit 사이를 단일 Undo entry 로 묶기 위한 group 인프라입니다. 수식 편집 패널 세션(§10.6)과 지우개 문지르기(§10.7)도 같은 group 을 쓴다 — group 은 하나뿐이고, 연 쪽(`owner`)만 확정 · 취소한다(소유자가 다르면 `commitGroup` 은 무동작, `cancelGroup` 은 null).

- `beginGroup()`: group 시작. 이후 `push()` 의 첫 snapshot 만 group 복원 지점으로 보존하고 나머지는 폐기. 이미 활성이면 기존 group 을 `commitGroup()` 으로 암묵 확정 후 새 group 시작 (이중 begin 방어). group 활성 중에는 debounce buffering 이 무시됩니다 (group 이 debounce 보다 우선).
- `commitGroup()`: group 종료. 보존된 첫 snapshot 을 undoStack 에 단일 entry 로 push. group 이 비활성이면 no-op. group 내 push 가 한 번도 발생하지 않았으면 (빈 group) undoStack push 없이 group 만 해제. 아울러 group 종료 시 barrier-after 를 확정한다 (`lastPushChainable = false` · `lastPushTimeMs = now`) — 이후 첫 bufferable push 는 이 entry 로 흡수되지 않는다. 빈 group 이면 entry 만 만들지 않을 뿐 barrier 확정은 동일하다.
- `cancelGroup()`: group 취소. 보존된 첫 snapshot 반환 (호출자가 `RollbackToSnapshot` 으로 복원). undoStack 변동 없음. group 비활성 또는 빈 group 이면 null 반환.
- `activeGroupOwner`: 열린 group 의 소유자, 없으면 null.
- `isGroupActive`: 소유자와 무관한 group 활성 여부 query(`activeGroupOwner != null`). `beginGroup()` 호출 후 `commitGroup()` / `cancelGroup()` / `clear()` 호출 전까지 true.

**Undo / Redo 와 group 상호작용**: group 활성 중 `undo()` / `redo()` 호출 시 자동 `commitGroup()` 후 진행.

**Undo / Redo semantics**:

- **undo(currentSnapshot)**: 호출자가 주입한 `currentSnapshot` (= mutation 직후 = 현재 state) 을 **redoStack 으로 push** + undoStack 의 top 을 pop 하여 반환 (= mutation 직전 state, rollback 대상).
- **redo(currentSnapshot)**: 호출자가 주입한 `currentSnapshot` (= rollback 직후 = 현재 state) 을 **undoStack 으로 push** + redoStack 의 top 을 pop 하여 반환 (= mutation 직후 state, forward 대상).
- **push(snapshot)**: mutation 직전 snapshot 을 undoStack 으로 push + redoStack 자동 clear (분기 정책).

snapshot 은 Document 가 immutable 이므로 reference 보유만으로 충분합니다 (얕은 복제). 메모리 사용량은 변경된 부분 트리만 새 인스턴스를 보유하는 Kotlin `data class` 의 구조적 공유로 최적화됩니다.

### 10.2 Undo 단위 / debounce policy [목표 설계]

#### 10.2.1 단일 사용자 액션 단위 [목표 설계]

각 EditorCommand dispatch 가 1 개 Undo entry. 다음 명령들이 단일 entry 로 push 됩니다.

| 명령 | Undo entry 단위 | redoStack push semantics |
|------|----------------|------------------------------------|
| `InsertText(text)` (영문 / 숫자 / 특수문자 단일 char) | 단일 char 마다 별도 entry — **단, §10.2.2 의 debounce 로 buffering** | `push(previousSnapshot)` → redoStack.clear (분기 정책) |
| `InsertText(...)` (IME commit, 멀티 char) | 단일 commit = 단일 entry (composing group 으로 묶임, §10.2.3) | `commitGroup()` → 첫 snapshot 을 undoStack push, redoStack.clear |
| `DeleteBackward / DeleteForward` | 단일 char 삭제마다 별도 entry — debounce buffering | `push(previousSnapshot)` → redoStack.clear |
| `ReplaceTextBeforeCursor(...)` (IME 조합 갱신 · 자동 수정) | 조합 중이면 composing group 에 묶임(§10.2.3), 조합 밖이면 debounce buffering | `push(previousSnapshot)` → redoStack.clear |
| `ApplyTextFormatToPrecedingText(...)` (조합 중 서식 변경) | 단일 entry — 조합 중에는 composing group 안에서 실행되어 그 조합과 한 entry 가 된다(§10.2.3) | `push(previousSnapshot)` → redoStack.clear |
| `DeleteSelection` | 단일 entry(§4.2.4) | `push(previousSnapshot)` → redoStack.clear |
| `ApplyTextFormat / ApplyParagraphFormat` | 단일 entry | `push(previousSnapshot)` → redoStack.clear |
| `AddOverlay(...)` (격상 포함) | 단일 entry | `push(previousSnapshot)` → redoStack.clear |
| **`RemoveOverlay(...)`** | **단일 entry — element 1개당 단일 dispatch. 단 지우개가 한 번의 문지르기에서 낸 것은 지우개 group 으로 묶여 문지르기 전체가 한 entry(§10.7)** | `push(previousSnapshot)` → redoStack.clear (지우개 group 안이면 첫 snapshot 만 보존 → 끝 확정 때 `commitGroup(ERASER)`) |
| **`ReplaceOverlay(...)`** | **단일 entry — element 1개 조작 = 단일 dispatch** | `push(previousSnapshot)` → redoStack.clear |
| `InsertNewPageAfter(...)` | 단일 entry | `push(previousSnapshot)` → redoStack.clear |
| `InsertParagraphBreak` (Enter) | 단일 entry | `push(previousSnapshot)` → redoStack.clear |
| `InsertFragment` (흐름 조각 붙여넣기) | 단일 entry — 텍스트 · 수식 · 문단 나눔을 한 transaction 으로 | `push(previousSnapshot)` → redoStack.clear |
| `ApplyPageSettings(...)` | 단일 entry | `push(previousSnapshot)` → redoStack.clear |
| `Undo` | entry push 0 (snapshot 이동만) | `undo(currentSnapshot)` → redoStack.push(currentSnapshot) |
| `Redo` | entry push 0 (snapshot 이동만) | `redo(currentSnapshot)` → undoStack.push(currentSnapshot) |

#### 10.2.2 연속 입력 buffering (debounce) [목표 설계]

연속 텍스트 입력은 `DefaultUndoStack` 의 time-based debounce 로 단일 Undo entry 로 묶습니다.

**debounce 알고리즘** (`DefaultUndoStack.push` 내부):

```
fun push(snapshot: DocumentSnapshot, bufferable: Boolean = true, chainable: Boolean = bufferable)
    if isGroupActive:
        // group 활성 시: 첫 push 의 snapshot 만 group 복원 지점으로 보존
        if groupStartSnapshot == null:
            groupStartSnapshot = snapshot
        redoDeque.clear()
        return

    val now = timeProvider()
    val elapsed = now - lastPushTimeMs

    // debounce: 이번 push 가 bufferable 이고 직전 push 가 남긴 chainable 이 참이며 window 내 → skip
    if bufferable and lastPushChainable and elapsed < bufferWindowMs:
        redoDeque.clear()
        lastPushTimeMs = now
        return  // 이전 entry 유지 (첫 snapshot 보존) — lastPushChainable 은 갱신하지 않는다

    // 일반 push
    undoDeque.push(snapshot)
    redoDeque.clear()
    lastPushTimeMs = now
    lastPushChainable = chainable
```

**핵심 파라미터**:

| 파라미터 | 설명 | 기본값 |
|----------|------|--------|
| `bufferWindowMs` | debounce window (ms). 연속 push 사이의 시간 간격이 이 값 미만이면 skip | 800ms |
| `timeProvider` | 현재 시각 (epoch ms) 제공 함수. 테스트에서 시간을 제어하기 위해 생성자 주입 | `System.currentTimeMillis()` |
| `bufferable` | push 호출 시 debounce 적용 여부(전방 축). false 면 barrier-before 로 별도 entry 를 강제 | true |
| `chainable` | 이번 push 가 만든(유지한) entry 로 후속 bufferable push 가 흡수될 수 있는지(후방 축). false 면 barrier-after 로 사슬을 끊는다 | `bufferable` (지정하지 않으면 종전과 동일) |

**bufferable 분류**:

| 명령 | bufferable |
|------|:----------:|
| `InsertText` (단일 char, 영문 / 숫자 / 특수문자) | true |
| `DeleteBackward` / `DeleteForward` | true |
| `ReplaceTextBeforeCursor` | true — dispatch 시점 선택이 collapsed 라(사전조건) 선택 대체 barrier 를 받지 않는다 |
| `ApplyTextFormat` / `ApplyParagraphFormat` / `ApplyTextFormatToPrecedingText` | false |
| `DeleteSelection` | false — 독립 dispatch(메뉴 "삭제"·잘라내기)는 항상 별도 entry(§4.2.4) |
| `AddOverlay` / `RemoveOverlay` / `ReplaceOverlay` | false |
| `InsertParagraphBreak` | false |
| `InsertFragment` | false — 붙여넣기 한 번이 별도 entry 하나(§37.2) |
| `InsertNewPageAfter` | false |
| `ApplyPageSettings` | false |

이 분류와 §10.2.1 의 Undo 기록 여부는 명령 속성 `EditorCommand.traits()` 가 소유한다 — `else` 없는 전수 분기라 위 표에 적지 않은 명령(`RelocateOverlay` · `ReorderOverlay` · `DeletePage` 등 — 모두 false)의 값도 그 함수가 정하고, 새 명령은 그 분기에서 값을 정하지 않으면 컴파일되지 않는다([ADR-0260](../../Decisions/ADR-0260-편집명령의실행속성은편집엔진의전수분기하나가소유하고명령타입에두지않는다.md)).

`ReplaceOverlay` 의 bufferable = false 는 다음 책임 분리에 기반합니다. element drag (이동 / 리사이즈 / 회전) 는 입력 layer 가 micro-delta 다발을 방출할 수 있으나, "한 drag 제스처 = 단일 Undo entry" 보장은 제스처 경계에서 단일 dispatch 하는 입력 **시점** 책임이지 debounce 책임이 아닙니다 (상세 입력 배선은 본 명세 범위 외 — 연속 조정 UI, 예: 스타일 패널의 두께 Slider, 도 동일 원칙으로 commit 시점 단일 emit 합니다 — 끌기 중 시스템 터치 취소로 끝나면 emit 하지 않습니다, [ADR-0174](../../Decisions/ADR-0174-시스템터치취소의진행조작비확정과소비표지단일판별.md)). 따라서 Editor 는 ReplaceOverlay 를 항상 별도 entry (bufferable = false) 로 기록하며, 픽셀 단위 entry 누적은 입력 배선이 제스처 경계 단일 dispatch 로 차단하므로 발생하지 않습니다. Editor 는 "ReplaceOverlay = 항상 별도 entry" 라는 Undo 단위 계약만 명세합니다.

**group 과 debounce 의 우선순위**: group 활성 시 debounce buffering 은 무시됩니다 (group 이 debounce 보다 우선). group 은 composing 시작 ~ commit 전체를 단일 entry 로 묶는 역할을 하며, debounce 는 비-composing 연속 입력을 시간 기반으로 묶는 역할을 합니다.

**선택 대체 dispatch 의 chain 절단** (§4.1.4): 선택이 실제로 대체된 dispatch(`SelectionReplacer.replace` 의 결과 `applied` 가 true)는 원 command 가 위 표에서 `true` 여도 `bufferable = false` 로 push 된다(barrier-before) — 직전 타이핑 entry 로 흡수되지 않는다. 후방 축(`chainable`)은 본 동작에 따라 갈린다 — 본 동작이 `InsertText` 면 `chainable = true` 로 남아 이어지는 첫 타이핑이 창(800ms) 안에서 이 entry 로 흡수되고, `InsertParagraphBreak` 는 원래 non-bufferable 이라 이 축이 실효를 갖지 못한다(계약 문면과의 대칭을 위한 열거일 뿐 자동 오라클로 봉인되지는 않는다). 선택 위 `DeleteBackward`/`DeleteForward` 는 `chainable = false`(barrier-after) — 메뉴 "삭제" 와 같은 입도로, 대체 뒤 이어지는 입력이 별도 entry 가 된다. "한 번의 선택 대체 = 한 번의 되돌리기" 를 barrier-before 가 보장하고, barrier-after 는 삽입 계열에서만 풀어 "고친 뒤 이어 쓴 문장" 이 한 번에 되감기게 한다.

관련 ADR: [ADR-0094](../../Decisions/ADR-0094-선택대체뒤되돌리기사슬의후방흡수허용.md)(§17).

#### 10.2.3 IME composing 단위 [목표 설계]

§9.2 의 한글 composing 은 자모 단위 text diff 가 매 `onValueChange` 마다 개별 EditorCommand 로 dispatch 됩니다. composing 시작 ~ commit 사이를 단일 Undo entry 로 묶어 사용자가 한 글자 단위 (자모 단위가 아닌) 로 Undo 할 수 있습니다.

**구현 흐름** (§2.3.4 의 composing group flow):

1. `ImeInputCoordinator.updateBuffer` 가 buffer 대입 시 `TextFieldValue.composition` 이 null → non-null 전이를 동기 감지 → `editorViewModel.notifyComposingStateChanged(true)` 호출 → `EditorEngine.beginUndoGroup()` → `UndoStack.beginGroup()`.
2. composing 진행 중: `UndoStack.push()` 의 첫 snapshot 만 group 복원 지점으로 보존, 이후 push 는 undoStack 에 직접 push 하지 않음.
3. composing 확정 (composition non-null → null 전이 — IME 발 `onImeValueChange` 위임이든 `finalizeComposingIfActive` / `resetBuffer` / `resyncBufferToModel` 발 프로그래밍적 재정합이든) → `updateBuffer` 가 전이 감지 → `editorViewModel.notifyComposingStateChanged(false)` → `EditorEngine.commitUndoGroup()` → `UndoStack.commitGroup()` → 첫 snapshot 을 undoStack 에 단일 entry 로 push.

**결과**: 사용자가 '간' 을 입력하는 과정 (ㄱ → 가 → 간) 에서 발생하는 3 개의 EditorCommand(`InsertText("ㄱ")` · `ReplaceTextBeforeCursor(1, "가")` · `ReplaceTextBeforeCursor(1, "간")`)가 단일 Undo entry 로 기록됩니다. 조합 도중의 서식 변경(`ApplyTextFormatToPrecedingText` — §4.3.3.5)도 같은 group 안에서 실행되어 그 entry 에 포함됩니다. Undo 시 composing 시작 직전 상태 (입력 전) 로 한 번에 복원됩니다.

**소유자**: 조합 경로의 시작 · 확정 · 취소는 소유자 IME 조합(`UndoGroupOwner.COMPOSING` — 인자 기본값)으로 부른다. 수식 편집 패널이 열어 둔 group(소유자 `FORMULA_PANEL` — §10.6) · 지우개 문지르기 group(소유자 `ERASER` — §10.7) 위에서는 조합 끝의 확정 · 취소가 무동작이라 그 group 을 닫지 못한다. 지우개 group 이 열린 동안 시작한 조합은 조합 group 을 따로 열지 않는다(§10.7).

**재편입 entry 의 분리 원인**: 조합이 문단 경계를 넘어 착지한 뒤(예: Enter 로 새 문단이 갈라진 뒤 이어지는 입력) 그 자리에서 새로 시작되는 조합은 앞선 group 과 별도 entry 로 기록된다. 원인은 group 경계 자체가 아니라 `DefaultUndoStack` 의 `lastPushChainable` 이다 — `commitGroup` 이 group 종료 시(보존 snapshot 유무와 무관하게) `lastPushChainable = false` · `lastPushTimeMs = now` 로 부기를 세워 그 경계를 **barrier-after 확정**하기 때문이다(§10.2.2). 그래서 group 이 닫힌 뒤 첫 push 는 직전 push 의 `bufferable` 값이 무엇이었든 흡수될 수 없다 — "시간차" 가 아니라 이 부기가 분리의 실제 귀속 지점이다.

**조합 중 AppBar Undo/Redo 의 group 고아화**: AppBar 의 Undo/Redo 는 `EditorViewModel` 을 거쳐 `EditorEngine` 을 직접 조작하므로, 조합이 열어 둔 group 을 그 처리 도중에 자동 commit 시킬 수 있으나 `notifyComposingStateChanged(true)` 재개 트리거(널→비널 전이)는 그 시점에 발화하지 않는다 — 즉 group 이 뜻하지 않게 닫힌 채로 조합이 계속된다(고아화). §25.3 의 관측 재동기가 이 구간을 완전히 막지는 못하지만 짧아진다 — 재동기가 발생하면 그 시점의 값 1건이 거부되어 재시작이 뒤따르고, 재시작 뒤 새 조합의 첫 값이 null→set 전이로 새 group 을 정상 개시한다. 이 수용은 데이터 손상이 아니라 Undo 입도 저하다.

### 10.3 LayoutEngine.recalculateAll 협력 [목표 설계]

Undo / Redo 는 임의의 시점 snapshot 으로 jump 하는 동작입니다. 정상 reflow 의 incremental cascading 으로는 임의 jump 를 표현할 수 없으므로, Undo / Redo 적용 시에는 **전체 재계산** 을 호출합니다.

**외부 state 주입**: 호출자(Undo 이력 협력 객체 `UndoHistory`)가 매 dispatch 시점의 `currentDocument` / `currentCursor` / `currentSelection` 으로 `currentSnapshot` 을 구성하여 `undoStack.undo(currentSnapshot)` / `redo(currentSnapshot)` 호출. UndoStack 은 이 currentSnapshot 을 양방향 stack 사이 이동시켜, Redo 시 mutation 직후 snapshot 으로 정확히 forward 합니다.

```
fun applyUndo(currentDocument, currentCursor, currentSelection): EditorResult
    val currentSnapshot = DocumentSnapshot(currentDocument, currentCursor, currentSelection)
    val snapshot = undoStack.undo(currentSnapshot)
        ?: return EditorResult(currentDocument, currentCursor, currentSelection, NoOp("UndoStack empty"))
    val recalculated = layoutEngine.layoutDocument(snapshot.document)
    return EditorResult(recalculated, snapshot.cursor, Selection.collapsed(snapshot.cursor), Success)

fun applyRedo(currentDocument, currentCursor, currentSelection): EditorResult
    val currentSnapshot = DocumentSnapshot(currentDocument, currentCursor, currentSelection)
    val snapshot = undoStack.redo(currentSnapshot)
        ?: return EditorResult(currentDocument, currentCursor, currentSelection, NoOp("RedoStack empty"))
    val recalculated = layoutEngine.layoutDocument(snapshot.document)
    return EditorResult(recalculated, snapshot.cursor, Selection.collapsed(snapshot.cursor), Success)
```

**Redo 정합 검증**:

| 시점 | 동작 | undoStack | redoStack | currentSnapshot.document |
|------|------|-----------|-----------|--------------------------|
| (a) | initial state (paragraph = "X") | empty | empty | "X" |
| (b) | execute(InsertText("Y")) → push(snapshot("X")) | [X] | empty | "XY" |
| (c) | execute(Undo) → undo(snapshot("XY")) | empty | [XY] | "X" (rollback) |
| (d) | execute(Redo) → redo(snapshot("X")) | [X] | empty | **"XY"** (forward ✓) |

(c) 안에서 redoStack 으로 push 된 snapshot("XY") 가 (d) 안에서 정확히 forward 대상으로 반환됩니다. 호출자가 mutation 직후의 currentSnapshot 을 인자로 주입하므로 forward semantics 가 보존됩니다.

`LayoutEngine.layoutDocument` 는 [LayoutEngine §13.1](../layout-engine/docunote-layout-engine-spec.md) 의 정의에 따라 문서 전체를 재계산하며 캐시도 무효화 후 재구성합니다.

snapshot 의 selection 은 복원하지 않습니다 — Undo / Redo 의 결과 selection 은 언제나 `snapshot.cursor` 에서 collapsed 입니다 (`Document` 안 ParagraphId 가 보존되므로 그 cursor 는 유효). 범위 선택 위에 서식을 적용한 뒤 되돌려도 선택은 되살아나지 않습니다. `RollbackToSnapshot` 은 snapshot 전량을 복원합니다.

### 10.4 복원 뒤 되돌림 지점 노출 [계약]

Undo / Redo 의 복원 결과는 **무엇이 바뀌었는가** 를 함께 운반합니다 — `EditorResult` 의 기본값 있는 선택 필드(`revealTarget`, §13.1)이며, 화면은 이 값으로 되돌림 지점을 뷰포트 안에 들여오고 그 영역을 일시 강조합니다. 커서를 옮기지 않는 손글씨 · 도형 · 이미지의 되돌림도 같은 필드로 대상을 얻습니다.

**산출 자리와 인자**: 대상은 `EditorCommand.Undo` / `Redo` 를 실행하는 Undo 이력 협력 객체의 `UndoHistory.undo` / `redo` 본문에서 산출합니다. 복원 직전의 현재 문서와 복원 대상 snapshot 의 문서를 대조하는 identity diff 이며, 대조의 `after` 인자는 **재계산 전 문서**(snapshot 의 문서)입니다 — §10.3 의 전체 재계산 산출을 넣지 않습니다. 재계산 산출을 넣으면 전체 재계산이 자식 chain 보유 PermanentPage 를 전량 새 인스턴스로 만들어, 실제로는 바뀌지 않은 page 까지 재계산 세대 흡수 규칙에만 의존하게 됩니다. 대조 알고리즘과 좁히기 우선순위의 계약 정본은 [renderer Spec](../renderer/docunote-renderer-spec.md) §23.2 입니다.

**정의역 한정**: `RollbackToSnapshot`(§11.1)은 같은 복원 형태(snapshot 복원 + §10.3 전체 재계산 + `ExecutionOutcome.Success`)를 쓰지만 이 신호를 **싣지 않습니다**. 그 명령은 IME 조합 취소가 보존 snapshot(§10.1 `cancelGroup` 의 반환값)으로 되돌리는 단일 진입점이라 한글 조합이 취소될 때마다 dispatch 되며, 여기서 노출이 발화하면 조합 중 화면이 튀어 입력 자체가 망가집니다. 사용자 되돌림과 조합 취소는 같은 복원 형태를 쓰는 **다른 사건**이고, 이 구별은 코드 형태가 아니라 본 계약이 지킵니다.

**빈 stack**: `undoStack.undo` / `redo` 가 null 을 돌려주어 `NoOp` 으로 반환하는 갈래도 이 신호를 싣지 않습니다.

**운반값**: 대상은 소유 PermanentPage 와 영역 하나이며, 영역은 세 형태입니다 — 변경 요소 자체의 목록 · 실제로 바뀐 문자 범위 하나와 그 범위에서 사라진 (문자, 서식) 조각 · 페이지 본문 영역 전체. 요소와 문단은 문서 전역 식별자로 대조되므로, 다른 page 로 옮겨진 요소는 도착 page 의 대상으로 복원 후 인스턴스가 실리고 문서에서 사라진 요소는 복원 전 인스턴스가 실립니다. 문자 범위는 복원 후 문서의 모델 좌표(문단 식별자 + UTF-16 오프셋)이며, 글자가 남지 않는 되돌림 — 글자를 없애는 되돌림, 글자가 바뀌지 않는 문단 분할·병합의 되돌림, 빈 문단 서식의 되돌림 — 에서는 범위가 덮는 문자가 0 개로 접히며, 범위 시작이 삭제 지점(뒤에 남은 문단이 없으면 남은 마지막 문단의 끝) · 분할·병합 지점 · 서식이 바뀐 빈 문단의 시작을 가리킵니다. 사라진 조각은 그 접힌 범위의 밴드 폭 입력으로만 쓰입니다. 인스턴스만 새것이고 내용(문자 · 문자 서식 · 단락 서식)이 같은 텍스트는 변경이 아니므로, 문서에 다른 변경이 없으면 이 신호가 실리지 않습니다. 범위 산출 규칙(한 열 비교 · 단락 서식의 문단 단위 합집합 · 떨어진 편집의 덮는 범위)과 대상 선택 순서(page 신설·삭제가 없는 항목의 요소 우선)의 계약 정본은 [renderer Spec](../renderer/docunote-renderer-spec.md) §23.2, 접힌 범위의 밴드 산식은 같은 명세 §23.5 입니다.

**대상 축**: 실리는 page 식별자는 언제나 PermanentPage 의 것입니다 — 오버플로 자식 EphemeralPage 의 식별자는 전체 재계산에서 재발급될 수 있어 복원 후 문서에서 해상되지 않을 수 있습니다. 변경 요소가 표시되던 자리가 오버플로 자식이면(오버플로 page 위 첫 요소로 격상된 page 를 되돌려 그 page 가 다시 EphemeralPage 가 된 경우) 식별자가 아니라 소유 page 안의 **오버플로 자식 순번**(0 기반)이 요소 영역에 함께 실리고, 표시 page 는 화면이 재계산 후 문서에서 그 순번으로 해상합니다.

**표시 책임의 위임**: 뷰포트 배치와 강조 렌더는 본 문서의 영역이 아닙니다 — 계약 정본은 [renderer Spec](../renderer/docunote-renderer-spec.md) §23 이 소유합니다. `UndoStack` 의 push 정책 · 흡수 규칙 · 복원 순서(§10.1 · §10.2)와 §10.3 의 재계산 협력은 이 신호의 영향을 받지 않습니다 — 되돌림 대상은 복원 결과에서 파생될 뿐 이력의 자료형을 바꾸지 않습니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/editor/engine/UndoHistory.kt:undo` · `:redo` · `app/src/main/java/com/starpiece/docunote/domain/editor/RevealTargetScanner.kt:computeRevealTarget` · `app/src/main/java/com/starpiece/docunote/domain/editor/RevealTextChangeRange.kt:changedTextRange` · `app/src/main/java/com/starpiece/docunote/domain/editor/RevealTarget.kt:RevealTarget`

### 10.5 Undo 항목 수 상한 (`I-EE14`) [계약]

> **I-EE14**: undoStack 의 항목 수는 `DefaultUndoStack` 생성자 인자 `maxDepth`(1 이상, 기본값은 같은 파일의 상수 `UNDO_MAX_DEPTH`) 를 넘지 않는다 — 새 항목을 만드는 두 곳(`push` 의 일반 경로 · `commitGroup` 의 group entry)이 항목을 넣은 뒤 상한을 넘으면 가장 오래된 항목부터 버린다. `undo` · `redo` 는 한쪽에서 꺼낸 만큼 다른 쪽에 현재 snapshot 하나를 넣어 undoStack · redoStack 합을 바꾸지 않고, 넣기 두 곳 뒤에는 redoStack 이 비어 있으므로 합도 상한을 넘지 않는다 — 그래서 검사는 두 곳뿐이다. 버린 snapshot 만 쥐던 하위 인스턴스(element · 이미지 원본 바이트 · 획 점)는 도달 불가가 되어 회수 대상이 된다. 항목 단위(디바운스 · group · 명령별)는 §10.2 가 정하고, 상한은 Undo 의 범위(문서 전역) · 디바운스 · group · Redo 비우기 규칙을 바꾸지 않는다. 값의 정본은 상수 하나다([ADR-0218](../../Decisions/ADR-0218-Undo이력원본의메모리보유와Undo깊이상한.md)).

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/editor/DefaultUndoStack.kt:UNDO_MAX_DEPTH` · `app/src/main/java/com/starpiece/docunote/domain/editor/DefaultUndoStack.kt:DefaultUndoStack` · `app/src/test/java/com/starpiece/docunote/domain/editor/DefaultUndoStackTest.kt` · `app/src/test/java/com/starpiece/docunote/domain/editor/DefaultUndoStackMaxDepthArgumentTest.kt`

### 10.6 수식 편집 패널 세션 묶음 [계약]

수식 편집 패널을 연 동안의 반영(넣기 · 교체 · 전환 · 삭제)은 되돌리기 1 단위다(§35.7 · [ADR-0289](../../Decisions/ADR-0289-수식편집패널은성공한조판마다문서에반영하고패널세션을되돌리기한단위로묶는다.md)). 패널이 첫 반영 직전 소유자 `FORMULA_PANEL` 의 group 을 열고 닫힘의 마지막 처분 뒤 확정한다. group 은 하나뿐이고 소유자가 다른 확정 · 취소는 무동작이라, 패널이 열린 동안 IME 조합 끝 알림(소유자 IME 조합)이 패널 group 을 닫지 못한다. 다른 소유자의 group 위 시작은 지금처럼 그것을 먼저 확정하고, Undo · Redo 는 소유자와 무관하게 열린 group 을 먼저 확정한다. 새 수식을 넣었다가 소스를 비운 채 닫으면 패널 group 을 취소하고 그 첫 snapshot(연 시점 문서 · 커서 · 선택)으로 되돌린다 — 되돌리기 항목을 남기지 않는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/editor/UndoStack.kt:UndoGroupOwner` · `app/src/main/java/com/starpiece/docunote/domain/editor/DefaultUndoStack.kt:commitGroup` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:cancelFormulaEditGroup`

### 10.7 지우개 문지르기 묶음 [계약]

지우개 한 번의 문지르기 — 지우개를 댄 때부터 지우개 경로가 끝날 때까지 — 에서 지운 획 전체는 되돌리기 1 단위다([ADR-0297](../../Decisions/ADR-0297-지우개한번의문지르기를되돌리기한단위로묶는다.md)). 지우개 도구 · 스타일러스 지우개 끝 · 측면 버튼 지우개 입력 · 손가락 펜 켬의 손가락 지우개가 모두 같은 단위를 따른다.

- **지우기 자체는 그대로**: 지우개는 입력 프레임마다 닿은 획마다 `RemoveOverlay` 를 dispatch 해 지운 획이 화면에서 바로 사라진다. 묶음은 Undo 기록만 합친다.
- **여는 때**: 문지르기 안에서 실제로 획을 지우는 첫 순간 직전에 소유자 `ERASER` 의 group 을 연다. 이미 지우개 group 이 열려 있으면(`EditorEngine.activeUndoGroupOwner == ERASER`) 다시 열지 않는다 — 판정은 Undo 스택의 소유자 상태를 읽고, ViewModel 쪽 사본을 두지 않는다. 아무것도 지우지 않은 문지르기는 group 을 열지 않으므로 Undo 이력도, 타자 디바운스 사슬(barrier-after)도 건드리지 않는다.
- **확정**: 지우개 경로가 끝나는 모든 지점 — 손 뗌 · 시스템 터치 취소 · 두 번째 손가락 양보 · 손가락 펜 판정의 tap · long-press · 입력 코루틴 취소 — 에서 확정한다(`commitGroup(ERASER)`). 취소로 끝나도 취소(`cancelGroup`)가 아니라 확정이다 — 이미 지운 획은 되살리지 않고 그 문지르기의 한 단위로 남는다. 지우개 group 이 열려 있지 않으면 확정은 무동작이다. 지우개 경로를 도중에 끝내는 어떤 경로(예: 획 도중 입력 종류 전환)도 그 끝에서 확정한다.
- **실행 순서**: 지우기 함수는 코루틴 없이 호출 스레드에서 바로 실행되고, 지우기 명령의 반영은 dispatch 동기 완주(§11.6 `I-EE9`)로 호출이 돌아오기 전에 끝난다. 그래서 열기 → 지우기 기록 → 끝 확정이 호출 순서대로 일어난다.
- **다른 group 과의 관계**(§10.6 의 소유자 규칙 그대로): 지우개 group 시작은 열린 IME 조합 group 을 먼저 확정한다 — 조합 중 지우면 조합 글자까지와 지운 획이 각각 한 단위가 된다. 수식 편집 패널은 전체 화면 모달 창이라 그 group 과 지우개 group 은 함께 열리지 않는다. 문지르는 도중 Undo · Redo 는 열린 지우개 group 을 먼저 확정하고, 같은 문지르기에서 그 뒤 다시 지우면 새 지우개 group 이 열린다.
- **지우개 group 동안의 다른 기록 명령**: group 은 소유자를 가리지 않고 그동안의 Undo 기록을 모두 흡수한다. 지우개를 누른 채 하드웨어 키로 입력하면 그 입력도 지우개 단위에 들어가고, 그동안 IME 조합이 시작되면 조합 시작은 열린 group 이 있어(`isUndoGroupActive`) 조합 group 을 열지 않으므로 조합 입력도 지우개 group 에 흡수된다. 동시 조작이 드물어 수용한다.
- **되돌림 지점**: 묶음 Undo · Redo 의 되돌림 지점은 복원 전후 문서 diff(§10.4)로 산출되어, 그 페이지에서 지운 획 전부가 대상이 된다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/editor/UndoStack.kt:UndoGroupOwner` · `app/src/main/java/com/starpiece/docunote/domain/editor/EditorEngine.kt:activeUndoGroupOwner` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:beginEraseGroup` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:commitEraseGroup` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/HandwritingViewModel.kt:eraseStrokeElementsAt` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/HandwritingViewModel.kt:endErasing` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:runStrokePath`

---

## 11. ViewModel 통합 [목표 설계]

### 11.1 EditorCommand pattern [계약]

모든 사용자 액션은 `EditorCommand` sealed interface 의 변형으로 표현됩니다.

```kotlin
sealed interface EditorCommand {

    /**
     * 텍스트 삽입. cursor 위치에 text 삽입.
     *
     * @param text 삽입할 문자열
     * @param overrideFormat non-null 이면 cursor 위치의 기존 Run.format 대신 이 format 으로
     *   새 Run 을 생성하여 삽입. Pending Format (§4.3.3) 소비 시 ViewModel 이 주입.
     *   null 이면 cursor 위치의 기존 Run.format 을 승계 (기본 동작).
     */
    data class InsertText(
        val text: String,
        val overrideFormat: TextFormat? = null
    ) : EditorCommand

    /**
     * 커서 바로 앞 removedCount 자를 text 로 대체 — IME 조합 갱신 · 자동 수정의 단일 명령(§31 I-EE11).
     * 지우기 전 대체 범위 첫 글자 서식(overrideFormat 이 null 일 때)으로 넣는다. 사전조건 위반이면 NoOp.
     *
     * @param overrideFormat 기본값 없음 — 사상부는 null, 대기 서식 소비 시 ViewModel 이 채움(§4.3.3.2).
     */
    data class ReplaceTextBeforeCursor(
        val removedCount: Int,
        val text: String,
        val overrideFormat: TextFormat?
    ) : EditorCommand

    /** Backspace — cursor 직전 char 삭제. */
    data object DeleteBackward : EditorCommand

    /** Delete — cursor 직후 char 삭제. */
    data object DeleteForward : EditorCommand

    /** paragraph 분할 (Enter). cursor 위치에서 paragraph 둘로 나누기. */
    data object InsertParagraphBreak : EditorCommand

    /** TextFormat 적용 (selection 범위에). */
    data class ApplyTextFormat(val patch: TextFormatPatch) : EditorCommand

    /** 커서 바로 앞 length 자에 TextFormat 적용 — 커서 · 선택 불변. 조합 중 서식 변경(§4.3.3.5 · §31 I-EE12). */
    data class ApplyTextFormatToPrecedingText(val length: Int, val patch: TextFormatPatch) : EditorCommand

    /** ParagraphFormat 적용 (cursor 또는 selection 의 owner paragraph 들에). */
    data class ApplyParagraphFormat(val patch: ParagraphFormatPatch) : EditorCommand

    /**
     * cursor 이동 또는 편집 재개 배치. selection 비활성. target 미해상 시 활성 selection 은 Document 순서 시작점으로 접힌다(Coordinate).
     * resumesEditing 은 편집 세션이 없는 상태에서 편집을 시작하려고 놓는 배치(true) / 편집 중의 이동(false) 을 호출자가 판정해 싣는
     * 의도 값 — 서식 적용 의도의 해제 정책(§4.3.3.3)만 읽으며 엔진의 배치 산식은 두 경우 같다.
     */
    data class MoveCursor(val target: CursorTarget, val resumesEditing: Boolean = false) : EditorCommand

    /** selection 확장. */
    data class ExtendSelection(val target: CursorTarget) : EditorCommand

    /**
     * 지점 기반 단어 선택 (long-press) — pointPageLocal 이 가리키는 글자가 속한 단어로
     * selection 을 설정. 단어가 없으면 cursor 만 그 지점에 배치 (§24.1). basis 가 있으면
     * 위치를 그 문서로 해석한다 (§24.1 "해석 기준 문서").
     */
    data class SelectWordAt(val pageId: PageId, val pointPageLocal: PointEMU, val basis: LayoutBasis? = null) : EditorCommand

    /**
     * 지점 기반 텍스트 단위 선택 (더블탭 = 문장, 트리플탭 = 문단) — pointPageLocal 이 가리키는
     * 글자가 속한 unit 범위로 selection 을 설정. 그 범위가 없으면 cursor 만 그 지점에 배치
     * (§24.10). basis 는 SelectWordAt 과 같다.
     */
    data class SelectTextUnitAt(
        val pageId: PageId,
        val pointPageLocal: PointEMU,
        val unit: TextSelectionUnit,
        val basis: LayoutBasis? = null
    ) : EditorCommand

    /**
     * selection 의 anchor / focus 역할을 정렬 — edge 가 가리키는 Document 순서 끝을 focus 로
     * 만든다 (핸들 드래그가 "잡은 끝을 계속 움직인다"를 ExtendSelection 으로 표현하기 위한
     * 선행 명령). Document 무변동, collapsed·이미 focus 인 경우 NoOp (§24.9).
     */
    data class AlignSelectionFocus(val edge: SelectionEdge) : EditorCommand

    /** selection 을 Document 순서 시작점으로 collapse (cursor = anchor = focus = 시작점, 기준점은 PageTextSelection.anchorPoint). Document 무변동 (§24.5). */
    data object CollapseSelection : EditorCommand

    /**
     * 현재 selection 범위 삭제 — Document 갱신 + reflow (§4.2.4). collapsed selection 은 NoOp.
     * 선택이 여러 흐름(PermanentPage)에 걸쳐 있으면 흐름별 구간으로 나뉘어 각자 지워지고,
     * 흐름끼리는 잇지 않고 페이지 구조를 그대로 보존한다. 비-collapsed selection 위
     * InsertText / DeleteBackward / DeleteForward / InsertParagraphBreak dispatch 시 `execute`
     * 의 공통 프롤로그가 본 명령과 동등한 삭제를 먼저 수행한 뒤 본 동작을 잇는다(§4.1.4).
     */
    data object DeleteSelection : EditorCommand

    /**
     * 전체 선택 — 무인자(§24.8). 선택이 텍스트를 걸친 시각 페이지가 2장 이상이면 대상은 그 전
     * 구간(첫 걸친 페이지의 시작 ~ 마지막 걸친 페이지의 끝, 흐름 무관), 아니면 선택 시작점
     * (collapsed 면 커서)의 표시 페이지 텍스트 전체. 성공 시 selection 은 그 범위(문단 break 는
     * 범위 밖)로 설정되고 커서는 범위 끝(focus)에 놓인다. 선택할 텍스트가 없거나 이미 전부
     * 선택돼 있으면 NoOp.
     */
    data object SelectPageText : EditorCommand

    /**
     * overlay 추가 (격상 트리거 가능).
     *
     * 대상의 산출 권위는 `Target` 이 드러낸다 (§5.2) — `Target.Page(pageId)` 는 공급형
     * (호출자가 산출한 PageId 가 권위 — 손글씨·도형은 밴드 각인 ownerPageId, 이미지는 배치
     * 모드에서 사용자가 누른 페이지). 갈래가 하나지만 sealed 로 둔다 — 산출 방식이 다른 갈래가
     * 생기면 도메인의 대상 분기가 컴파일 오류로 처분을 요구한다.
     */
    data class AddOverlay(val target: Target, val element: PageElement) : EditorCommand {
        sealed interface Target {
            /** 공급형 — 명령 인자로 넘어온 pageId 가 권위. */
            data class Page(val pageId: PageId) : Target
        }
    }

    /**
     * overlay 제거 (격상 트리거 0 — AddOverlay 비대칭 자식).
     *
     * PermanentPage 의 overlays 안 단일 element 식별자 (elementId) 로 제거.
     * EphemeralPage 입력 시 NoOp (overlays.isEmpty 자명 만족 — invariant I-EP1).
     * Element not found 시 NoOp.
     *
     * dispatch 정책: Handwriting Eraser / Image delete / Shape delete 의 3 ViewModel
     * 모두 본 command 의 dispatch 단일 path 로 정합 — setDocument 직접 우회 path 금지.
     *
     * @see §5.4 overlay 제거.
     */
    data class RemoveOverlay(val pageId: PageId, val elementId: ElementId) : EditorCommand

    /**
     * overlay 교체 (격상 트리거 0 — RemoveOverlay 대칭 자식).
     *
     * PermanentPage 의 overlays 안 단일 element 를 완성된 새 element 로 교체.
     * element.id 로 기존 element 를 식별하여 copy-on-write swap (id 보존).
     * EphemeralPage 입력 시 NoOp (overlays.isEmpty 자명 만족 — invariant I-EP1).
     * Element not found 시 NoOp. overlays 교체는 텍스트 흐름과 무관하므로 reflow 0.
     *
     * RemoveOverlay(id) ↔ ReplaceOverlay(element) 대칭 — remove 는 식별자, replace 는 완성 element.
     * element 좌표 산술 (이동 offset / 리사이즈 종횡비 / 회전 역보정 / Shape geometry 정점 재계산 /
     * style 교체) 은 Presentation·Application Layer 책임 — Domain Layer 는 element 좌표를 해석하지 않음.
     *
     * dispatch 정책: Image / Shape 의 이동 / 리사이즈 / 회전 / 스타일 변경 ViewModel 은 완성 element
     * 산출 후 본 command 의 dispatch 단일 path 로 정합 — setDocument 직접 우회 path 금지.
     *
     * @see §5.5 overlay 교체.
     */
    data class ReplaceOverlay(val pageId: PageId, val element: PageElement) : EditorCommand

    /**
     * overlay 재귀속(relocate) — element 를 fromPageId PermanentPage 에서 toPageId Page 로 옮김
     * (단일 원자 transaction — remove + add 를 한 execute 안에서 수행해 element-부재 중간상태를
     * 노출하지 않음). cross-page element 이동을 단일 dispatch · 단일 Undo entry 로 commit.
     * toPageId 가 EphemeralPage 면 격상 트리거 발동(AddOverlay 대칭). element 좌표(effective
     * 위치 = base geometry + ElementTransform)는 이미 toPageId page-local 로 정합된 채로
     * 들어온다 — Editor(Domain Layer)는 id 매칭으로 이동만 수행하고 좌표를 해석하지 않는다.
     */
    data class RelocateOverlay(
        val fromPageId: PageId,
        val toPageId: PageId,
        val element: PageElement
    ) : EditorCommand

    /**
     * overlay 순서 조정 — pageId PermanentPage 의 overlays 안에서 elementId 를 reorder
     * (맨 앞으로 / 앞으로 / 뒤로 / 맨 뒤로) 만큼 옮김 (§28). 대상의 겹침 층은 바뀌지 않고 같은
     * 층 이웃 사이에서만 움직이며, 이웃은 execute 시점 문서에서 해상한다. Page 부재 ·
     * EphemeralPage · 그 방향으로 더 옮길 곳이 없음(대상 부재 포함)은 NoOp (입력 Document 그대로).
     * reflow 0 · 격상 0 · cursor / selection 보존. Success 1회 = Undo entry 1개 (buffer 비대상).
     */
    data class ReorderOverlay(
        val pageId: PageId,
        val elementId: ElementId,
        val reorder: OverlayReorder
    ) : EditorCommand

    /**
     * 다건 overlay 명령 4종 — 단건 명령(AddOverlay · RemoveOverlay · ReplaceOverlay · RelocateOverlay)과 같은 대상 해상 ·
     * 격상 · 순서 규칙을 여러 element 에 한 transaction · Undo entry 하나로 적용한다. 전부 아니면 무 — 조건이 하나라도
     * 어긋나면 NoOp(입력 Document 그대로). 계약은 §38.1.
     */
    data class AddOverlays(val target: AddOverlay.Target, val elements: List<PageElement>) : EditorCommand
    data class RemoveOverlays(val pageId: PageId, val elementIds: Set<ElementId>) : EditorCommand
    data class ReplaceOverlays(val pageId: PageId, val elements: List<PageElement>) : EditorCommand
    data class RelocateOverlays(
        val fromPageId: PageId,
        val toPageId: PageId,
        val elements: List<PageElement>
    ) : EditorCommand

    /** 새 페이지 추가 (anchor 페이지 다음). 첫 문단 서식 원천은 selection · cursor (§8.1). */
    data class InsertNewPageAfter(val anchorPageId: PageId) : EditorCommand

    /**
     * 페이지 삭제 — [pageId] 페이지를 파괴적으로 삭제 (§8.7).
     *
     * 대상은 호출자가 싣는다(편집 화면은 사이드바 하이라이트 페이지 — §8.7.1). 커서 · selection
     * 은 대상 해상에 쓰이지 않고, owner 정규화 폴백은 없다. [pageId] 가 문서에 없으면 `NoOp`.
     * 대상 타입(자식 보유 PermanentPage / 무자식 PermanentPage / EphemeralPage)에 따라 파괴
     * 거동이 갈리고, Document 의 유일 남은 page 를 대상으로 하면 `NoOp`
     * (`Document.canDeletePage()` 단일 정의). 지워지지 않는 커서는 같은 글자 앞에 남는다(§8.7.5).
     * 실패 시 outcome 은 `DeletePageFailed`.
     */
    data class DeletePage(val pageId: PageId) : EditorCommand

    /**
     * 페이지 설정 변경 — 명시 PermanentPage 의 PageSettings 갱신 (§8.6).
     *
     * EphemeralPage 는 부모 PermanentPage 의 PageSettings 사본 (I-EP2) — EphemeralPage.id 입력 시
     * NoOp outcome (§8.6.4 정합).
     *
     * Reflow 영향 = 변경 PermanentPage 만 (다른 PermanentPage 영향 0 — I-FP5 흐름 격리).
     */
    data class ApplyPageSettings(
        val pageId: PageId,
        val pageSettings: PageSettings
    ) : EditorCommand

    /** Undo. */
    data object Undo : EditorCommand

    /** Redo. */
    data object Redo : EditorCommand

    /**
     * 명시 snapshot 으로 rollback (Undo stack 외부 — Undo entry 추가 0).
     * IME composing cancel 등 모델을 특정 시점으로 직접 복원해야 하는 경우 사용.
     */
    data class RollbackToSnapshot(val snapshot: DocumentSnapshot) : EditorCommand
}

sealed interface CursorTarget {
    data class Coordinate(val pageId: PageId, val pointPageLocal: PointEMU, val basis: LayoutBasis? = null) : CursorTarget  // basis — §24.1 "해석 기준 문서"
    data class Direction(
        val direction: MoveDirection,
        val granularity: MoveGranularity,
        val goalXInContent: Long? = null   // 수직 이동(Up/Down + Line)의 목표 X — contentArea-local EMU.
                                            //   null 이면 엔진이 현재 caret X 를 새로 캡처한다(§23.2)
    ) : CursorTarget
}

enum class MoveDirection { Up, Down, Left, Right, LineStart, LineEnd, ParagraphStart, ParagraphEnd, DocumentStart, DocumentEnd }
enum class MoveGranularity { Character, Word, Line, Paragraph, Page }
```

`TextFormatPatch` / `ParagraphFormatPatch` 는 nullable field 들로 구성된 partial format diff (예: `bold = true, color = null, fontSize = 14` — 명시된 field 만 변경).

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:EditorCommand`.

### 11.2 StateFlow<Document> 갱신 [목표 설계]

`EditorViewModel` 이 `StateFlow<Document>` 를 보유하고 EditorCommand dispatch 결과가 새 Document 인스턴스이면 그 인스턴스로 갱신합니다. 추가로 **`documentVersion: StateFlow<Long>`** 을 별도 `MutableStateFlow<Long>` 으로 보유하여 Document 인스턴스가 바뀌는 지점에서만 1 증가시킵니다 — dispatch 결과가 직전과 다른 인스턴스일 때(cursor · selection 만 바꾼 명령에서는 불변)와 외부 설치의 공통 위임 대상 `setDocument` 호출 때입니다. 이 값은 자동 저장의 dirty 판정과 IME 관측의 기대 상태가 기준으로 삼는 단조 신호이며, Compose 재구성은 이 값이 아니라 문서 · 커서 · 선택 상태 흐름이 일으킵니다(§11.3).

**외부 install 진입점은 세 종류입니다.** 첫째는 `installDocument(sourceKey, document, bodies, cursor, selection): Boolean` — 같은 `sourceKey` 로의 재호출은 no-op 이며(멱등 가드), 상이한 `sourceKey` 일 때만 설치 저장소를 `bodies`(그 문서와 한 쌍인 본문 저장소)로 바꾸고 원본 상주 관리자를 그 저장소에 묶어(§33) `setDocument` 로 위임한 뒤 자동 저장의 dirty 를 초기화합니다. 이 가드가 없으면 Activity 재생성(시스템 글꼴 크기·언어 변경 등 매니페스트 configChanges 에 선언되지 않은 구성 변경)으로 host composition 이 재구성될 때, ViewModelStore 에서 생존한 ViewModel 의 미저장 편집분이 디스크에서 다시 읽은 구 상태로 덮어써집니다. `sourceKey` 는 이 ViewModel 이 결속된 저장 대상 `itemId` 와 동일해야 합니다 (ViewModel 은 NavBackStackEntry 당 1 문서 결속).

둘째는 `adoptRelayout(document: Document, layoutEngine: LayoutEngine)` — Activity 재생성 등으로 신규 조립된 LayoutEngine 이 **VM 의 현재 문서**(디스크가 아니라 `document.value`, 세션 편집분을 포함)를 재-layout 한 산출을 채택합니다([ADR-0038](../../Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅.md)). `setDocument` 위임에 앞서 편집 엔진의 `LayoutEngine` 참조를 그 엔진으로 재바인딩해([ADR-0066](../../Decisions/ADR-0066-편집엔진LayoutEngine참조의재생성시재바인딩.md)) 편집·질의·렌더가 한 세대를 공유하며, 설치 직후 재개되는 수집자의 caret 질의가 설치 도중 실행되더라도 신문서 × 구엔진 조합을 보지 않습니다. 디스크 재독이 아니므로 `installDocument` 의 `sourceKey` 멱등 가드를 우회하지 않고 별도 진입로로 존재하며, cursor 는 그대로 유지된 채 `setDocument` 로 위임합니다 — cursor 는 페이지 정체를 보유하지 않고(§3.1, [ADR-0037](../../Decisions/ADR-0037-커서페이지식별자소거와소비시점산출계약.md)) `layoutDocument` 가 문단·Run 을 보존하므로 `paragraphId` 는 불변입니다. selection 은 그 cursor 로 collapse 됩니다. 두 진입점 모두 `setDocument` 로 위임하는 것은 같지만, `installDocument` 는 성공 시 `markInstalled` 로 dirty 를 초기화하는 반면 `adoptRelayout` 은 `markInstalled` 를 호출하지 않아 dirty 가 유지됩니다 — 재-layout 이 정규화한 내용이 다음 저장에 자연히 영속되도록 하기 위함입니다.

셋째는 `installRecoveredDocument(sourceKey, document, bodies, cursor, selection): Boolean` — 저장 실패 복구 스냅샷(과 그 본문 저장소)을 편집 세션에 주입하는 진입로입니다(§21.4). 두 축이 각각 앞의 둘과 갈라집니다. 설치 저장소 교체와 원본 상주 관리자 묶기(§33)는 `installDocument` 와 같습니다. **멱등 가드 축은 `installDocument` 와 공유**합니다 — 같은 `installedSourceKey` 를 판별에 쓰므로, Activity 재생성으로 재호출돼도 세션 편집분이 스냅샷 당시 구 상태로 되감기지 않습니다(가드 발동 시 호출자는 `adoptRelayout` 폴백). **dirty 축은 `adoptRelayout` 과 동일**합니다 — `markInstalled` 를 호출하지 않아 `setDocument` 가 올린 `documentVersion` 증가가 그대로 dirty 로 남고, 표준 자동 저장이 복구본을 본 파일에 영속화합니다. 복구 스냅샷은 디스크 본 파일에 존재하지 않는 문서라 "로드본 = 저장된 상태" 전제가 성립하지 않기 때문입니다. cursor 는 복구본과 화면 직전 상태의 문단 집합이 다를 수 있어 호출자가 새로 산출해 전달합니다.

세 진입점의 공통 위임 대상인 `setDocument` 는 주입된 selection 에서 텍스트 컨텍스트 메뉴 신호를 재파생하고 `Caret` 1 회성 신호를 소거합니다 — 문서 교체로 stale 해진 신호가 새 문서로 넘어가지 않습니다 (파생 규칙은 §24.4, 소거 트리거 전량은 §24.5).

```kotlin
class EditorViewModel(
    private val editorEngine: EditorEngine,
    initialDocument: Document,
    initialBodies: BodyStore = MemoryBodyStore(),
    autoSaveDeps: AutoSaveDeps? = null
) : ViewModel() {

    // 현재 문서의 원본 조회 · 고정 — 지금 설치된 저장소로 위임하는 고정 인스턴스(설치 · 복구 설치가 저장소를 바꾼다).
    // 렌더 문맥 · 지우개 · 자동 저장 · Editor PDF · 획 확정 · 이미지 배치 준비 · element 붙여넣기가 이 인스턴스를 쥔다.
    val bodies: BodyLookup
    val bodyPinning: BodyPinning

    // 자동 저장 재료가 주입되지 않으면 구조적 no-op controller — 저장 호출 0 / 상태 항상 Idle
    // (§12.1). 주입되면 dirty 판정 · debounce · flush 를 이 controller 가 소유한다.
    val autoSave: AutoSaveController = autoSaveDeps?.let { AutoSaveController(it) }
        ?: AutoSaveController.noOp()

    // 텍스트 컨텍스트 메뉴 신호의 SSoT (§24.4). 파생 규칙 본체는 §24.4 / 소거 트리거는 §24.5.
    val textContextMenu: TextContextMenuController = TextContextMenuController()

    // 초기 cursor / selection 은 initialDocument 의 첫 PermanentPage 첫 Paragraph 에서 도출 — non-null.
    private val initialCursor: Cursor = run {
        val firstPermanent = initialDocument.pages.first() as PermanentPage
        Cursor(firstPermanent.flow.paragraphs.first().id, charOffset = 0)
    }
    private val initialSelection: Selection = Selection.collapsed(initialCursor)

    private val _document        = MutableStateFlow(initialDocument)
    private val _cursor          = MutableStateFlow(initialCursor)         // non-null — StateFlow<Cursor>
    private val _selection       = MutableStateFlow(initialSelection)      // non-null — StateFlow<Selection>
    private val _documentVersion = MutableStateFlow<Long>(0L)
    private val _lastOutcome     = MutableStateFlow<ExecutionOutcome>(ExecutionOutcome.Success)
    private val _pendingFormat   = MutableStateFlow<TextFormatPatch?>(null)

    // 수직 이동(Up/Down) 목표 X — pendingFormat 과 같은 transient 세션 상태. UI 소비자가 없어
    // StateFlow 로 노출하지 않는다. 유효 조건은 (document 인스턴스, cursor 값) 쌍 결합(§23.2).
    private data class VerticalGoal(val document: Document, val cursor: Cursor, val goalXInContent: Long)
    private var verticalGoal: VerticalGoal? = null

    val document:        StateFlow<Document>          = _document.asStateFlow()
    val cursor:          StateFlow<Cursor>            = _cursor.asStateFlow()
    val selection:       StateFlow<Selection>         = _selection.asStateFlow()
    val documentVersion: StateFlow<Long>              = _documentVersion.asStateFlow()
    val lastOutcome:     StateFlow<ExecutionOutcome>  = _lastOutcome.asStateFlow()
    val pendingFormat:   StateFlow<TextFormatPatch?>  = _pendingFormat.asStateFlow()

    /**
     * IME composing 상태 변경 알림 — UndoStack group 시작/확정.
     *
     * Presentation Layer (EditorScreen) 가 TextFieldValue.composition 의
     * non-null/null 전이를 감지하여 호출합니다.
     *
     * - isComposing == true: composing 진입 → editorEngine.beginUndoGroup()
     * - isComposing == false: composing 종료 → editorEngine.commitUndoGroup()
     *
     * 중복 호출 방어: 이미 group active 시 true 재호출은 no-op,
     * group inactive 시 false 호출은 no-op.
     */
    fun notifyComposingStateChanged(isComposing: Boolean) {
        if (isComposing && !editorEngine.isUndoGroupActive) {
            editorEngine.beginUndoGroup()
        } else if (!isComposing && editorEngine.isUndoGroupActive) {
            editorEngine.commitUndoGroup()
        }
    }

    fun dispatch(command: EditorCommand) {
        viewModelScope.launch {
            // Phase 1: pending format 해제 판정
            val shouldClearPending = shouldClearPendingFormat(command)

            // Phase 2: InsertText 에서 pending format 소비
            val pendingFormatApplied = if (
                command is EditorCommand.InsertText &&
                command.overrideFormat == null &&
                _pendingFormat.value != null
            ) {
                val consumedFormat = consumePendingFormat()
                EditorCommand.InsertText(text = command.text, overrideFormat = consumedFormat)
            } else command

            // Phase 2b: MoveCursor/ExtendSelection(Up/Down) 에 유효 goal X 주입 — (document, cursor)
            // 쌍 결합. 쌍이 불일치하거나 슬롯이 없으면 재작성하지 않는다 — 엔진이 현재 caret X 를
            // 새로 캡처한다. 순수 함수 injectGoalX(command, goalX) 가 명령 종류를 보존한 채 수직
            // CursorTarget.Direction 을 실은 두 명령에만 주입한다(§23.6 — 결선과 goal X 주입).
            val validGoalX: Long? = verticalGoal
                ?.takeIf { it.document === _document.value && it.cursor == _cursor.value }
                ?.goalXInContent
            val effectiveCommand = validGoalX?.let { injectGoalX(pendingFormatApplied, it) } ?: pendingFormatApplied

            // Phase 3: EditorEngine 실행
            val result: EditorResult = editorEngine.execute(
                document  = _document.value,
                cursor    = _cursor.value,
                selection = _selection.value,
                command   = effectiveCommand)

            // Phase 4: collapsed ApplyTextFormat NoOp → pending 설정
            if (
                command is EditorCommand.ApplyTextFormat &&
                result.outcome is ExecutionOutcome.NoOp &&
                _selection.value.isCollapsed
            ) {
                _pendingFormat.value = mergePendingFormat(_pendingFormat.value, command.patch)
            } else if (shouldClearPending) {
                _pendingFormat.value = null
            }

            // Phase 5: 5 StateFlow 갱신
            applyResult(result)

            // Phase 5 (계속): 수직 이동 결과의 goal X 를 슬롯에 반영 — null 인 결과(InsertText / NoOp
            // 등)는 슬롯을 건드리지 않는다(§23.2).
            result.goalXInContent?.let { goalX ->
                verticalGoal = VerticalGoal(result.document, result.cursor, goalX)
            }
        }
    }

    private fun applyResult(result: EditorResult) {
        if (result.document !== _document.value) {
            _document.value        = result.document
            _documentVersion.value = _documentVersion.value + 1
        }
        _cursor.value    = result.cursor
        _selection.value = result.selection
        _lastOutcome.value = result.outcome
    }
}
```

`viewModelScope.launch` 는 코루틴 안에서 EditorEngine 호출을 실행합니다. `viewModelScope` 는 `Dispatchers.Main.immediate` 위에 있고 본문(EditorEngine · LayoutEngine 호출 포함)에 suspend 지점이 없으므로, main 스레드에서 부른 dispatch 는 그 입력 처리(main 메시지) 안에서 결과 반영까지 끝냅니다 — 다른 즉시 실행 구간 밖에서 부르면 반환 시점에 이미 반영돼 있습니다(§11.6 `I-EE9`).

**dispatch 는 유일한 mutation 진입점입니다** (§1.3 단일 명령 dispatch 진입점 원칙). `dispatch` 가 EditorEngine.execute 를 통해 Document / Cursor / Selection 을 갱신하고, 새 Document 인스턴스를 낳으면 `documentVersion` 을 증가시키므로, 모든 Undo / Redo / snapshot / Auto-save 통합이 이 단일 path 에서 일관 발생합니다. element 조작 ViewModel (Image / Shape) 은 완성 element 를 산출한 뒤 `dispatch(EditorCommand.ReplaceOverlay(ownerPageId, updatedElement))` (§5.5 / §11.1) 로 교체하며, Document 를 직접 치환하지 않습니다. ViewModel 의 Document 직접 치환은 사용자 동작 mutation 이 아닌 **외부 문서 설치** 세 진입점(§1.3)에서만 허용됩니다 — `setDocument` 는 그 공통 위임 대상입니다. `installDocument(sourceKey, document, cursor, selection)` 은 같은 `sourceKey` 로의 재호출을 no-op 으로 만들어(멱등 가드), Activity 재생성으로 host 가 재구성될 때 생존한 ViewModel 의 미저장 편집분이 디스크 구 상태로 덮어써지는 것을 막고, 설치 성공 시 자동 저장의 dirty 를 초기화합니다. `adoptRelayout(document, layoutEngine)` 은 디스크 재독이 아니므로 이 멱등 가드 대상이 아니며, dirty 를 초기화하지 않고 유지합니다(재-layout 이 정규화한 내용의 다음 저장 영속 — [ADR-0038](../../Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅.md)). 재바인딩은 이 위임에 **앞서** 일어나도록 순서가 고정됩니다([ADR-0066](../../Decisions/ADR-0066-편집엔진LayoutEngine참조의재생성시재바인딩.md)). `installRecoveredDocument(sourceKey, document, cursor, selection)` 은 멱등 가드는 `installDocument` 와 공유하되 dirty 는 `adoptRelayout` 처럼 유지합니다(§21.4 — 복구본의 본 파일 영속화가 표준 자동 저장으로 일어나야 하므로). `setDocument` 는 세 진입점 모두에서 UndoStack / RedoStack 을 변동시키지 않으나 (외부 설정은 사용자 mutation 이 아님) `documentVersion` 은 1 증가시킵니다(새 Document 인스턴스 신호 — dispatch 결과가 새 인스턴스일 때와 같은 신호). dispatch 를 우회한 직접 치환은 `documentVersion` 증가로 Auto-save 는 트리거하더라도 UndoStack push 가 발생하지 않아 Undo / Redo 통합이 손실됩니다.

`documentVersion` 은 Compose 가 구독하지 않습니다. 이 값을 판정 기준으로 쓰는 쪽은 둘입니다 — `AutoSaveController` 는 단조 증가를 구독해 dirty 를 판정하고(§12.1), IME coordinator 는 사용 시점마다 값을 읽어 관측 기대 상태와 대조합니다(§25.3).

`lastOutcome` 은 dispatch 마다의 outcome (예: 격상 성공 / 실패 / Backspace no-op) 을 Compose UI 가 구독하여 side effect (snackbar / toast 등) 를 제어합니다.

`pendingFormat` 은 collapsed-selection 상태에서 사용자가 서식을 토글할 때 ViewModel 이 보유하는 임시 서식 patch 입니다. InsertText 소비 / 커서 이동 / 삭제 / Undo·Redo 등의 이벤트에서 자동 해제됩니다 (§4.3.3.3).

**하이라이트 페이지 입력**: `highlightedPageId: StateFlow<PageId>` 는 dispatch 결과가 아니라 화면 통지(`onHighlightedPageChanged`)로만 바뀌는 입력 상태입니다 — 사이드바 하이라이트 페이지(§8.7.1)이며 페이지 단위 명령의 대상 권위입니다([ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md)). 초기값과 `setDocument` 리셋은 문서 첫 페이지이고, 아래 두 파생(`deletePageTarget` · `currentPageSettings`)의 입력입니다.

**파생 StateFlow**: 위 base StateFlow 와 하이라이트 페이지 입력으로부터 산출되는 파생값들입니다. 복수 입력 파생은 `combine`, 단일 입력 파생은 `map` 으로 산출하며, 모두 `stateIn(Eagerly, 초기값)` 으로 초기값을 갖습니다. 계산이 초기값 산출과 변환 양쪽에 필요한 파생은 계산 본체를 private fun 으로 두어 두 경로가 동일 정의를 공유합니다 (SSoT — 초기값과 재계산 로직의 이원화를 막습니다). `canDeleteCurrentPage` 는 도메인 `canDeletePage()` 단일 정의에 위임하므로 별도 계산 본체를 두지 않습니다.

| 파생 StateFlow | 입력 | 권위 |
|---------------|------|------|
| `canDeleteCurrentPage: StateFlow<Boolean>` | document | 도메인 `canDeletePage()` 위임 |
| `deletePageTarget: StateFlow<DeletePageTarget?>` | document + highlightedPageId | 하이라이트 페이지의 정체 · 1-based 평탄 번호 · 빈 여부 원자 값 — 페이지가 문서에 없으면 null (§8.7.7) |
| `currentPageSettings: StateFlow<CurrentPageSettings>` | document + highlightedPageId | 하이라이트 페이지의 소유 PermanentPage (§8.6.4 — `Document.findParentPermanentPage`) — owner PageId 와 PageSettings 의 원자 쌍 |

`applyPageSettingsToCurrentPage(basePageSettings, newPageSettings, viewportHold)` 헬퍼는 대상 해상(§8.6.4)·조립 base 대조·값 무변동 차단(§8.6)을 dispatch 전에 수행하는 `ApplyPageSettings` 의 유일한 조립 진입점입니다. 해상은 `document.value` · `highlightedPageId.value` 동기 스냅숏에서 `currentPageSettings` 와 같은 질의(`Document.findParentPermanentPage`)로 이뤄집니다 — 해상·guard·dispatch 의 인자가 한 스냅숏에서 원자 결정돼야 하며, 파생 flow 의 재방출 지연이 끼면 판정 기준이 갈릴 수 있기 때문입니다. 새 페이지 삽입 진입점 `insertNewPageAfterCurrentPage()` 도 같은 스냅숏·같은 질의로 anchor 를 정하고(§8.1), 삭제 진입점 `deletePage(pageId, viewportHold)` 는 화면이 스냅숏한 대상을 그대로 싣습니다(§8.7.1).

**화면 유지 요청**: `deletePage` · `applyPageSettingsToCurrentPage` 가 받은 앵커(`ViewportHoldAnchor` — 명령 직전 화면 중앙의 page 앵커와 내용 기준 앵커)는 결과가 `Success` 일 때만 `viewportHoldRequest: StateFlow<ViewportHoldRequest?>`(연속 번호 + 앵커)로 방출됩니다 — 문서 · 커서와 같은 dispatch 안이라 커서 좌표가 바뀐 프레임에 요청이 이미 보입니다. 소비자(편집 캔버스)는 그 프레임의 커서 추종을 건너뛰고 앵커를 화면 중앙에 둔 뒤 `onViewportHoldHandled()` 로 소진합니다. 다음 dispatch 진입과 `setDocument` 가 미소진 요청을 지웁니다. 배치 계약의 정본은 [renderer Spec](../renderer/docunote-renderer-spec.md) §20.4 8 항 ⑩ · §24.8 ([ADR-0234](../../Decisions/ADR-0234-페이지명령뒤커서보존과적용전화면중앙자리유지.md)).

코드 대응: `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:EditorViewModel`.

### 11.3 Compose recomposition 트리거 [목표 설계]

`StateFlow.value =` 새 인스턴스 할당이 Compose 의 `collectAsStateWithLifecycle` 또는 `collectAsState` 로 자동 recomposition 트리거.

Compose Canvas (EditorCanvas) 는 `document` / `cursor` / `selection` 세 StateFlow 를 구독하며, 변경 시 RenderingPipeline 을 통해 다시 그립니다 (RenderingPipeline 의 합성 알고리즘은 본 명세 범위 외). `selection` 은 `SelectionLayer` 하이라이트로 시각화됩니다 (§24.3). Editor 화면은 같은 `selection` 을 툴바 서식 표시 derive 의 입력으로도 씁니다 — 선택이 있으면 선택 범위 서식 요약을 표시합니다 (§11.4.3).

### 11.4 formattingViewState derive (EditorScreen internal function — 선택 범위 요약 · 커서 서식) [계약]

EditorScreen 의 HOME 툴바(ToolbarPanel → HomeTab)는 선택이 있으면 선택 범위의 서식을, 없으면 cursor 위치의 서식을 표시합니다. 서식이 섞인 선택 범위(혼합)의 표시 규칙과 토글 · 크기 · 색 조작이 바꾼 필드 하나만 적용하는 규칙의 결정 근거는 [ADR-0187](../../Decisions/ADR-0187-선택범위서식의툴바표시와혼합규칙.md) 이 소유합니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:deriveFormattingViewState` · `app/src/main/java/com/starpiece/docunote/application/viewstate/FormattingViewState.kt:FormattingViewState` · `app/src/main/java/com/starpiece/docunote/domain/editor/SelectionFormat.kt:summarize`

#### 11.4.1 derive 책임 위치 — EditorScreen internal function [계약]

`formattingState` 는 ViewModel 의 보유 state 가 아니라 **EditorScreen Composable 안에서 `remember(document, cursor, selection, pendingFormat)` 로 derive** 합니다. derive 로직은 `EditorScreen.kt` 안의 `internal fun deriveFormattingViewState(document, cursor, selection, pendingFormat)` 순수 함수입니다(별도 파일 분리 없음 — `internal` 은 Compose 밖 단위 테스트가 산출을 재기 위한 가시성). ViewModel 은 `Document` / `Cursor` / `Selection` / `pendingFormat` 의 SSoT 만 보유하며, derived state 는 Composable 의 recomposition 단위로 매번 계산됩니다.

표시 상태 `FormattingViewState` 의 필드:

| 필드 | 의미 | 혼합(선택 범위에서 값이 섞임) |
|---|---|---|
| `isBold` · `isItalic` · `isUnderline` · `isStrikethrough` | 토글 버튼 켜짐 표시 | `false` — 범위 전체가 그 속성일 때만 `true` |
| `fontSize: Float?` | 글자 크기(pt) | `null` — 크기 칸 빈 칸 |
| `color: Int?` | 글자 색(ARGB) | `null` — 팔레트의 "현재 색 없음"(§18.9) |
| `customStartColor: Int` | 사용자 지정 색 편집 시작 색 | 범위 첫 보이는 글자의 색(혼합이 아니면 `color` 와 같음) |
| `currentAlignment: TextAlignment?` | 문단 정렬 — HOME 정렬 버튼 4종의 켜짐 표시 | `null` — 범위 문단의 정렬이 섞이면 정렬 버튼이 모두 꺼진다(§11.4.5) |
| `currentLineSpacing: Float?` | 문단 줄 간격(배수) — HOME 줄 간격 칸의 표시값 | `null` — 범위 문단의 줄 간격이 섞이면 칸이 빈 칸(§11.4.5) |

글꼴 패밀리는 표시 컨트롤이 없어 표시 상태에 두지 않습니다(요약에는 있다 — §11.4.3).

HOME 탭은 이 상태로 그리고, 토글은 `(TextFormatToggle, 표시의 반대 값)` 을 `onFormatToggled` 로 올려 Editor 화면 허브가 `ApplyTextFormat(toggle.patch(값))` — 그 필드 하나만 채운 패치 — 로 dispatch 합니다(UI 조립 Spec §12.2). 글자 크기 · 글자 색도 그 필드 하나만 채운 패치입니다.

#### 11.4.2 derive 단위 — cursor 서식 (선택이 없을 때) [계약]

선택이 collapsed 이거나 선택 범위 요약이 없을 때(§11.4.3 의 `null` — 끝점 미해상) `formattingState` 는 cursor 위치 서식입니다.

- base = cursor 문단에서 `findRunAtOffset(cursor.charOffset)` 의 format — Run 경계면 **직전 Run**, `charOffset == 0` 이면 첫 Run(빈 문단이면 carrier — §20). 문단 또는 Run 이 없으면(legacy 무 carrier 문단 · 문단 미해상) `TextFormat.DOCUMENT_DEFAULT`
- 표시 = base 에 pendingFormat 을 overlay 한 값(§11.4.4) — 모든 필드가 균일 값(`fontSize` · `color` non-null, `customStartColor = color`)
- 정렬 · 줄 간격 = cursor 문단의 값(문단이 없으면 `LEFT` · `LineSpacingPresets.DEFAULT` 1.0)

경계에서 직전 Run 을 고르는 것은 cursor 가 Run 사이에 있을 때 사용자가 직전 입력 서식을 이어가려는 의도와 정합합니다.

#### 11.4.3 selection 활성 시 — 선택 범위 서식 요약 [계약]

선택이 비-collapsed 이면 `SelectionFormat.summarize(document, selection)`(domain 순수 함수)의 요약을 표시합니다 — 선택 방향(정방향 · 역방향 · 핸들로 뒤집힌 선택)과 무관합니다.

**요약의 범위**: 서식 적용(§4.3.2)과 같은 정의를 씁니다. anchor / focus 를 Document 순서로 정렬(`orderSelectionByDocumentPositionOrNull`)하고 흐름별 구간(`flowSegmentsBetween` — 흐름 횡단 포함, ADR-0134)으로 나눈 뒤, 범위와 겹치는 Run 중 **길이 > 0 인 Run 만** 셉니다(겹침 = Run `[runStart, runEnd)` 와 문단 안 범위의 반열림 교차). 빈 문단 carrier 등 길이 0 Run 은 서식 적용 대상이지만(§20.4) 보이는 글자가 없어 표시 요약에는 세지 않습니다.

**요약의 값** (`TextFormatSummary`):
- 일곱 문자 서식 필드(글꼴 · 크기 · 굵게 · 기울임 · 밑줄 · 취소선 · 색) 각각 — 센 Run 들이 모두 같으면 그 값, 하나라도 다르면 `null`(혼합). 일곱 필드가 모두 혼합이 되면 남은 Run 을 더 보지 않는다
- `leading` — 범위의 첫 보이는 글자(Document 순서)의 서식. 혼합 색의 사용자 지정 편집 시작값이 쓴다. 시작 문단에 시작점 이후 글자가 없는 다단락 선택에서는 삽입 base(§4.1.4)와 원천이 갈려 값이 다를 수 있다 — 삽입 base 는 시작점이 비어 있지 않은 문단의 끝이면 선택 앞 글자, 빈 문단이면 그 문단의 carrier 이고, `leading` 은 어느 쪽이든 범위 안 첫 보이는 글자다
- 범위에 보이는 글자가 하나도 없으면(문단 경계만 덮은 선택 등) 삽입 base `SelectionFormat.insertionBase` 를 일곱 필드의 균일 값이자 `leading` 으로 쓴다 — 그 선택 위에 타이핑하면 들어갈 서식
- 끝점이 어느 PermanentPage 에도 해상되지 않으면 `null` — derive 는 cursor 서식(§11.4.2)으로 폴백한다

**표시 사상**: 토글 4종 = 요약 값이 `true` 일 때만 켜짐(혼합 · `false` 는 꺼짐), `fontSize` = 요약 크기의 pt 값(혼합이면 `null`), `color` = 요약 색(혼합이면 `null`), `customStartColor` = 요약 색 ?: `leading` 색, 정렬 · 줄 간격 = 문단 서식 요약(§11.4.5). pendingFormat 은 얹지 않는다 — 비-collapsed 선택을 만드는 명령이 pendingFormat 을 이미 해제한다(§4.3.3.3).

ViewModel 은 이 derive 에 관여하지 않는다(Composable derive 영역).

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/editor/SelectionFormat.kt:summarize` · `app/src/main/java/com/starpiece/docunote/domain/editor/SelectionFormat.kt:TextFormatSummary`

#### 11.4.4 pendingFormat overlay [계약]

collapsed-selection 상태에서 `pendingFormat` 이 non-null 이면 `deriveFormattingViewState` 는 cursor 위치의 base format(§11.4.2)에 pendingFormat 의 non-null field 를 overlay 하여 표시합니다. `TextFormatPatch.applyTo(base)` 는 base 에 patch 의 non-null field 만 적용한 새 `TextFormat` 을 반환합니다.

pendingFormat 에는 누른 필드만 쌓입니다 — 토글 · 크기 · 색 모두 그 필드 하나만 채운 패치를 보내고, `mergePendingFormat` 이 누를 때마다 그 필드를 필드 단위로 누적합니다. 그래서 대기 서식이 편집 재개 tap(§4.3.3.3)으로 다른 서식 위치까지 보존돼도, 그 위치의 base 에 누른 필드만 얹힌다.

Toolbar 는 overlay 결과를 반영하므로, 사용자가 collapsed-selection 상태에서 굵게를 토글하면 Document 모델 변경 없이 굵게 버튼이 즉시 켜짐/꺼짐으로 전환됩니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/editor/TextFormatPatch.kt:applyTo` · `app/src/main/java/com/starpiece/docunote/domain/editor/TextFormatToggle.kt:patch`

#### 11.4.5 문단 서식(정렬 · 줄 간격) 표시 [계약]

선택이 비-collapsed 이면 정렬 · 줄 간격 표시는 `SelectionFormat.summarizeParagraphs(document, selection)` 의 요약이다 — 대상 문단은 **문단 서식 적용과 같은 범위 함수** `paragraphFormatTargets`(§4.3.2 — 흐름마다 시작 문단부터 끝 문단까지, 끝 char offset 이 0 이어도 끝 문단 포함)가 정하고, 필드마다 대상 문단이 모두 같으면 그 값, 하나라도 다르면 `null`(혼합)이다. 글자가 없는 빈 문단도 문단 서식을 가지므로 센다. collapsed 이거나 끝점이 해상되지 않으면 cursor 문단의 값이다(§11.4.2). 적용과 표시가 한 함수를 쓰므로 "켜져 보이는 정렬 버튼" 과 "누르면 바뀌는 문단" 이 갈리지 않는다.

HOME 탭은 켜진 정렬 버튼 · 현재 값과 같은 줄 간격을 다시 보내지 않는다 — `ApplyParagraphFormat` 은 문서가 그대로여도 Undo 단계를 남기기 때문이다(켜짐 = 범위 문단이 모두 그 값이므로 생략이 곧 무변경). 결정 근거는 [ADR-0267](../../Decisions/ADR-0267-여러문단선택의정렬줄간격표시는모두같을때만보이고섞이면꺼짐빈칸이다.md) 가 소유한다(글자 서식 혼합 규칙 [ADR-0187](../../Decisions/ADR-0187-선택범위서식의툴바표시와혼합규칙.md) 의 원칙을 문단 서식에 넓힌 것).

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/editor/SelectionFormat.kt:summarizeParagraphs` · `app/src/main/java/com/starpiece/docunote/domain/editor/ParagraphFormatTargets.kt:paragraphFormatTargets` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:deriveFormattingViewState`

### 11.5 element 스타일 패널 표시값 derive (EditorScreen, effective style) [목표 설계]

element (Shape / Image) 스타일 패널의 표시값 (effective style) 은 §11.4.1 과 동형으로 EditorScreen 의 Composable derive 입니다 — ViewModel 은 이 derive 를 보유하지 않습니다.

**derive 산식**:

```kotlin
// 선택 element 는 State 로만 수집한다 — 루트 본문이 값을 읽으면 드래그 프레임마다 루트 전체가 다시 구성된다
val selectedShapeElementState = shapeViewModel.selectedShapeElement.collectAsState()
val selectedImageElementState = imageViewModel.selectedImageElement.collectAsState()

// Shape — 비선택 시 다음-그리기 기본값으로 fallback. 파생 상태라 값(구조 동등)이 같으면 무효화하지 않는다
val panelShapeStyle by remember(selectedShapeElementState) {
    derivedStateOf { selectedShapeElementState.value?.style ?: currentStyle }               // 비선택 시 다음-그리기 기본 스타일
}
val panelShapeType by remember(selectedShapeElementState) {
    derivedStateOf { selectedShapeElementState.value?.shapeType ?: selectedShapeType }      // 비선택 시 다음-그리기 도구 타입
}

// Image — fallback 없음 (Image 는 다음-그리기 스타일 상태가 없음). 스타일 전체(crop 포함 — builder base)를 파생한다
val panelImageStyle by remember(selectedImageElementState) {
    derivedStateOf { selectedImageElementState.value?.style }                                // null = Image 비선택
}
```

**동일-source 불변**: 패널 표시값 / 스타일 변경 builder base / 적용 대상 라우팅 판정은 모두 EditorScreen 의 동일한 collect State 하나 (Shape 는 선택 도형 State, Image 는 선택 이미지 State) 에서 파생됩니다 — 표시값은 파생 상태로, 라우팅 판정은 스타일 변경 콜백 안에서 그 State 를 그 순간 읽어. 이동 · 크기 · 회전 드래그는 스타일을 바꾸지 않아 패널 표시값이 같으므로 루트가 다시 구성되지 않는다. 이미지 crop 세션의 조작(crop 마크 · crop rect 회전 · crop rect 이동)은 스타일의 crop 을 바꿔 그 프레임마다 패널을 읽는 스코프가 다시 구성된다 — builder base 에서 crop 을 빼면 crop 편집 중의 테두리 변경이 낡은 crop 으로 스타일을 덮어쓰므로 받아들인 비용이다([UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) UI-INV9). 표시값과 base 가 서로 다른 source 에서 파생되어 생기는 base 부정합 (사용자가 보는 값과 변경 적용 기준 값의 불일치) 을 구조적으로 차단합니다.

**패널 전환 (insert 탭)**: `panelImageStyle` 의 non-null 자체가 insert 탭의 Image 스타일 섹션 전환 게이트입니다 — Image 선택 중 패널의 Shape 스타일 그룹이 Image 테두리 섹션 (토글 / 색상 / 두께 / 패턴) 으로 전환되고, 도형 grid / 삽입 버튼은 잔존합니다. Image 비선택 시 Shape 스타일 그룹이 표시됩니다. 테두리 토글의 "있음" 은 기존 테두리를 보존합니다 (`withBorder(border ?: LineStyle())` — 테두리 없음 상태에서만 검정 2pt 실선 기본 테두리 활성). "있음" 재탭은 내용-동일 emit 이 되어 ViewModel dirty-guard 가 dispatch 를 차단합니다. "없음" 은 `withBorder(null)` (테두리 해제) 입니다.

**Shape 라우팅**: `resolveShapeStyleTarget` 순수 helper 가 emit 의 적용 대상을 판정합니다 — 도형 선택 중이면 `ShapeViewModel.updateSelectedStyle` (ReplaceOverlay 단일 dispatch), 비선택이면 `ShapeViewModel.setStyle` (다음-그리기 기본 스타일, dispatch 0). Image 선택 중에는 패널이 Image 스타일 섹션으로 전환되어 Shape 스타일 emit 이 발생하지 않습니다 (비선택 NEXT_DRAW 귀결은 방어 의미).

**Image 라우팅**: `resolveImageStyleTarget` 순수 helper 가 emit 의 적용 대상을 판정합니다 — Image 선택 중이면 `ImageViewModel.updateSelectedImageStyle` (ReplaceOverlay 단일 dispatch — 선택 element 의 style 교체), 비선택이면 no-op drop 입니다. Image 는 다음-그리기 스타일 상태가 없어 Shape 의 NEXT_DRAW 등가물이 존재하지 않으며, 비선택 분기는 패널 게이트로 정상 흐름에서 도달하지 않는 방어 분기입니다 (emit↔deselect race 방어).

**Undo 입도 결합**: 선택 element 대상 스타일 변경 (Shape / Image 공통) 은 ReplaceOverlay (bufferable = false, §10.2.2) 로 매 dispatch 가 1 Undo entry 입니다. 내용-동일 재적용은 호출측 ViewModel 이 dispatch 전에 차단하며 (§5.5 내용-동일 dirty-guard — Image 는 `ImageStyle` data class 구조적 equality 기준), 연속 조정 UI (두께 Slider) 는 commit 시점 단일 emit 하고 끌기 중 시스템 터치 취소로 끝나면 emit 하지 않습니다 (§10.2.2).

### 11.6 dispatch 동기 완주 (`I-EE9`) [계약]

> **I-EE9**: main 스레드에서 부른 `EditorViewModel.dispatch` 는 호출한 main 메시지를 벗어나기 전에 결과 반영 — Document · cursor · selection · `documentVersion` · `lastOutcome` · 텍스트 컨텍스트 메뉴 신호(§24.4) — 을 끝낸다. 진행 중인 즉시 실행 구간(다른 `Main.immediate` 코루틴이 디스패처 큐를 거치지 않고 곧바로 실행되고 있는 구간) 밖에서 부르면 — 포인터 입력 처리 · 콜백 · 코루틴 밖 호출이 여기에 든다 — 반환 시점에 이미 반영돼 있다. 그 구간 안에서 중첩으로 부르면 그 구간이 끝나기 전에 반영된다. dispatch 본문(명령 조립 · `EditorEngine.execute` · 결과 반영)에는 suspend 지점을 두지 않고, 다른 스레드로 옮기지도 않는다.

**성립 근거**: dispatch 는 `viewModelScope` 에서 본문을 실행하고, 이 스코프의 디스패처는 `Dispatchers.Main.immediate` 다 — 이미 main 스레드인 호출은 큐를 거치지 않고 그 자리에서 본문을 시작한다. 즉시 실행 구간 안의 중첩 호출은 본문이 그 구간의 이벤트 루프에 들어갔다가 구간이 끝나기 전에 소진된다. `EditorEngine.execute` 는 suspend 함수가 아니고 `EditorViewModel` 에는 suspend 함수가 없으므로, 본문은 한 번 시작하면 중단 없이 끝난다.

**의존처**: 아래 계약은 모두 이 규칙에 기댄다. 각 절이 동기 완주를 서술할 때는 이 절을 정본으로 인용한다.

| # | 의존처 | 기대는 사실 | 위치 |
|---|---|---|---|
| 1 | IME 모델 관측(`I-EE5`) | 자기 dispatch 직후 동기로 읽은 모델 관측이 그 결과를 담는다 — 능동 관측 효과를 두지 않는다 | §25.3 |
| 2 | 편집 엔진의 LayoutEngine 재바인딩 | 명령 실행과 재바인딩이 서로 끼어들지 않는다 — 동기화 장치를 두지 않는 전제다 | §11.2 · [ADR-0066](../../Decisions/ADR-0066-편집엔진LayoutEngine참조의재생성시재바인딩.md) |
| 3 | 포인터 배치 추종 마크 | 탭의 커서 이동 dispatch 가 콜백보다 먼저 끝나, 콜백이 그 dispatch 의 미해상 결과 술어를 읽는다 | [renderer Spec](../renderer/docunote-renderer-spec.md) §20.1 · [ADR-0100](../../Decisions/ADR-0100-미해상tap접기착지의추종마크제외와포인터배치정의역한정.md) |
| 4 | 지점 기반 텍스트 선택의 결과 반환 | long-press 단어 선택 · 다중 tap 선택의 dispatch 직후 읽은 `lastOutcome` 이 그 dispatch 하나의 결과다 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:dispatchSelectTextAtScreenPixel` |
| 5 | 전체 선택 메뉴의 collapse 예외 | `SelectPageText` dispatch 가 반환 전에 비-collapsed selection 을 세워 둔다 | §24.5 |
| 6 | 앱 일시정지 때의 선택 접기 착지 | `ON_PAUSE` 에서 동기로 부른 선택 접기의 dispatch 가 pause 반환 전에 착지한다 — 본문이 그 자리에서 시작해 중단 없이 끝난다 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/TextSelectionPauseCollapseEffect.kt:TextSelectionPauseCollapseEffect` |
| 7 | element 조작 layer 게이트 | 놓는 순간의 커밋이 mode 전이와 같은 입력 처리 안에서 반영되므로 게이트는 조작 mode 하나다 | §28.6 |
| 8 | 지우개 문지르기 묶음 | 포인터 입력 처리에서 부른 지우기의 `RemoveOverlay` dispatch 가 반환 전에 Undo 기록까지 끝나, 경로 끝의 확정이 그 문지르기의 지움을 모두 담는다 | §10.7 |

**가드**: 실 main 루퍼에서 dispatch 반환 직후 반영을 단언하는 가드 두 벌이 이 규칙을 봉인한다. 하나는 텍스트 명령용이다 — IME 라우팅 하네스가 dispatch 반환 직후 cursor · `documentVersion` 이 이미 전진해 있음을 단언한다. 다른 하나는 element release 커밋용이다 — 같은 페이지 안 놓기 · 페이지 간 이동 · crop 커밋이 반환 직후 문서에 반영돼 있음을 단언하고, 커밋 없는 종료(취소)가 문서를 바꾸지 않음을 대조한다.

**귀결**: dispatch 본문에 suspend 지점 · 스레드 전환 · 지연 reflow 를 들이는 변경은 위 의존처 전부를 다시 설계하는 일을 동반한다.

코드 대응: `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:dispatch` · `app/src/main/java/com/starpiece/docunote/domain/editor/EditorEngine.kt:execute` · 가드 `app/src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorImeEnterRoutingHarnessTest.kt:EditorImeEnterRoutingHarnessTest` · `app/src/test/java/com/starpiece/docunote/application/viewmodel/element/ReleaseCommitSynchronyPremiseTest.kt:ReleaseCommitSynchronyPremiseTest`

관련 ADR: [ADR-0143](../../Decisions/ADR-0143-명령dispatch본문의동기완주계약과비동기전환여지폐기.md)(§17).

---

## 12. Auto-save 협력 [목표 설계]

### 12.1 AutoSaveController (Application Layer 소유) [계약]

Auto-save 오케스트레이션(트리거 구독 / debounce / flush / 직렬화 호출 / 상태 생산)은 Composable 이 아니라 **`EditorViewModel.autoSave` (`AutoSaveController`, Application Layer)** 가 단일 소유합니다. 트리거는 이벤트 스트림이 아니라 **상태 비교**입니다 — `EditorViewModel.documentVersion` 은 mutation 마다 증가하는 단조 counter 이고, controller 는 "디스크에 반영된 마지막 version" 인 `savedVersion` 을 보유해 `documentVersion > savedVersion` 을 dirty 판정으로 삼습니다. 이벤트를 채널에 실어 나르지 않으므로 소비자 취소·초기값 가정 같은 채널 특유의 유실 경로가 구조적으로 없습니다.

```kotlin
class AutoSaveController(
    private val itemId: String,
    private val documentVersion: StateFlow<Long>,
    private val currentDocument: () -> Document,
    private val bodyStore: () -> BodyStore,         // 지금 설치된 편집 세션 저장소 — 저장 시도마다 그 보유를 하나 더 얻는다
    private val libraryRepository: LibraryRepository,
    private val saveFailureStore: SaveFailureStore,
    private val recoverySnapshotStore: RecoverySnapshotStore,   // §21.2
    private val logger: Logger,
    private val lockDispatcher: CoroutineDispatcher = Dispatchers.IO,   // saveMutex 의 획득 대기 · 보유 · 해제 위치(I-EE10)
) {
    val savingState: StateFlow<SavingState>

    fun markInstalled()                       // savedVersion = documentVersion (로드 직후 dirty 초기화)
    fun start(scope: CoroutineScope): Job      // debounce + 최대 대기 상한 루프 시작
    fun reserveFlush(): BodyStore?             // 화면 이탈 flush 예약 — 부르는 순간 편집 세션 보유를 얻어 돌려준다(닫힌 저장소면 null)
    suspend fun flushNow(reserved: BodyStore? = null)  // 생명주기 flush — dirty 면 즉시 저장(예약 보유가 있으면 거기서 보유를 얻는다), 아니면 no-op
}
```

**debounce + 최대 대기 상한(단일 루프)**: dirty 진입 후 (a) 마지막 mutation 후 2 초 무변경 또는 (b) dirty 진입 후 10 초 경과(연속 입력 중에도 저장 강제) 중 먼저 성립하는 시점에 저장합니다. 두 상수(`DEBOUNCE_MS = 2_000L`, `MAX_WAIT_MS = 10_000L`)는 `AutoSaveController` companion 이 SSoT 이며, 판정은 전부 `delay`/`withTimeoutOrNull` 기반이라 벽시계를 참조하지 않습니다.

**저장 직렬화**: `saveMutex` 가 저장 경로의 4 진입점(자동 3 + 사용자 개시 1) — 위 루프의 저장, `ON_PAUSE` flush, `onDispose` flush, 사용자 개시 수동 저장("지금 저장" — §21.6 ②) — 를 직렬화합니다. 스냅샷은 `version` 을 먼저, `document` 를 그다음 캡처합니다(document 가 version 보다 신선한 것은 안전하지만 역은 저장 유실 오인이기 때문). `saveMutex` 의 획득 대기 · 보유 · 해제는 `lockDispatcher`(기본 IO) 위에서 일어나며 Main 디스패처를 요구하지 않습니다 — 네 진입점이 어느 디스패처에서 부르든 같습니다(`I-EE10`). `onDispose` flush 가 Main 을 막고 이 잠금을 기다리므로(§12.2), 이 규칙이 깨지면 화면 이탈이 교착합니다.

**실패 재진입 경계**: `saveOnce` 가 실패하면 그 실패 version 을 `lastFailedVersion` 에 기록하고, `documentVersion` 이 그 version 을 넘어서거나 `flushNow()` 가 명시 호출되기 전까지 루프는 재진입(재시도)하지 않습니다 — dirty 조건이 `documentVersion > max(savedVersion, lastFailedVersion)` 이기 때문입니다. 이 경계가 영구 실패(디스크 풀 등) 상태에서 저장·기록·Snackbar 가 2 초 주기로 폭주하는 것을 구조적으로 막습니다. `flushNow()` 는 이 경계를 우회합니다 — dispose 시점은 마지막 기회이므로 항상 재시도합니다.

**두 축의 분리 (재진입 경계 ↔ 기록 memo)**: 실패는 성질이 다른 두 상태로 기억됩니다. `lastFailedVersion` 은 위 루프 재진입 경계이며 **기록 성패와 무관하게** 항상 갱신됩니다(폭주 차단의 유일한 방벽이므로 비워둘 수 없습니다). `recordedFailureVersion` 은 `SaveFailureStore.record` 가 **성공한** version 만 기억하는 기록 memo 이며, 기록 자체가 실패한 version 은 미기록으로 남아 같은 version 의 후속 `flushNow()` 가 재기록을 시도합니다. 두 축을 하나로 합치면 기록 실패가 "처리됨" 으로 소진되어 세션 밖 표출을 영구히 잃습니다.

**ViewModel 배선**: `EditorViewModel(editorEngine, initialDocument, initialBodies, autoSaveDeps: AutoSaveDeps? = null)` — `autoSaveDeps` 가 `null` 이면 `AutoSaveController.noOp()` 로 대체되어 접근 계약이 항상 성립합니다. 자동 저장은 지금 설치된 저장소를 돌려주는 제공자(`{ installedBodies }`)를 받습니다([Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §12.4).

**저장 시도의 보유**: 저장 시도(루프 · 두 flush · 수동 저장)는 잠금 안에서 편집 세션 저장소의 보유를 하나 더 얻어(`share`) 저장과 실패 시 복구 기록에 넘기고 시도가 끝나면 닫습니다 — 시도 도중 화면이 닫혀 다른 보유가 모두 닫혀도 저장이 메모리에 없는 원본을 컨테이너에서 옮겨 쓸 수 있습니다. 저장소가 이미 닫혔으면(ViewModel 정리 뒤) 그 시도는 저장 없이 끝나고(실패 전이 없음) 경고 로그만 남깁니다 — 남은 dirty 는 화면 이탈 때 예약한 flush 가 맡습니다(§12.2). `EditorViewModel.onCleared()` 는 설치된 저장소의 ViewModel 보유를 닫고 그 참조를 원본을 쥐지 않는 닫힌 저장소로 바꿉니다(§33.3) — 마지막 보유가 닫힐 때 열린 컨테이너가 닫힙니다. 프로덕션 배선은 Koin `viewModel` factory 가 실 `AutoSaveDeps` 를 전달하고, `EditorScreenHost` 가 `koinViewModel(parameters = { parametersOf(editorDeps, item.id, opened.bodies) })` 로 조립합니다.

**저장 경로 불변식 등재** — 저장·기록 사슬의 다른 절(§12.2 / §12.3 / §21.3 / §21.5 / §21.6)과 [Library Spec](../library/docunote-library-spec.md) `LIB-INV12` 가 인용하는 세 불변식의 정의처입니다.

| 불변식 | 정의 | 정의 소유 |
|---|---|---|
| **I-3** (기록·소거의 개별 흡수) | 실패 마커(`SaveFailureStore`)와 복구 사이드카(`RecoverySnapshotStore`)는 서로 **독립** 기록이며, 각 write·clear 의 실패는 개별로 흡수됩니다 — 한쪽만 성공한 상태가 정상 계약이고, 어느 쪽의 실패도 저장 성공 판정을 뒤집거나 다른 쪽의 진행을 막지 않습니다 | 본 절 |
| **I-8** (확정 재전이 도달 보증) | 1 차 전이가 방출된 실패에는 확정 재전이가 반드시 뒤따릅니다 — 정의와 두 예외는 **§21.3 4 항이 소유**하며 본 절은 지목만 둡니다 | §21.3 4 항 |
| **I-EE10** (잠금 보유 구간의 Main 비의존) | `saveMutex` 를 기다리고 쥐고 놓는 일은 모두 `lockDispatcher` 위의 코루틴에서 일어나며 Main 디스패처를 요구하지 않습니다 — 루프가 Main 디스패처(`viewModelScope`)에서 돌아도, 잠금 해제 때 소유권을 넘겨받는 대기자도 같습니다. 잠금 본문만 다른 디스패처로 옮기는 형태는 해제와 대기자 재개가 호출자 디스패처에 남아 이 규칙을 지키지 못합니다. 저장 사슬이 이어서 지나는 Library 저장소 잠금의 짝 규칙은 [Library Spec](../library/docunote-library-spec.md) `LIB-INV12`, 저장 실패 기록이 지나는 복구 스냅샷 저장소 잠금의 짝 규칙은 같은 문서 `LIB-INV18` 입니다 | 본 절 |

코드 대응: `app/src/main/java/com/starpiece/docunote/application/autosave/AutoSaveController.kt:AutoSaveController` · `app/src/main/java/com/starpiece/docunote/application/autosave/AutoSaveController.kt:saveOnce` · `app/src/main/java/com/starpiece/docunote/application/autosave/AutoSaveController.kt:lockDispatcher` · `app/src/test/java/com/starpiece/docunote/application/autosave/AutoSaveDisposeFlushDeadlockGuardTest.kt`.

### 12.2 AutoSaveEffect — Compose 생명주기 얇은 어댑터 [목표 설계]

`@Composable fun AutoSaveEffect(editorViewModel, applicationScope)` 는 트리거/debounce/직렬화/상태 생산을 전혀 소유하지 않습니다 — Compose 생명주기 이벤트(`ON_PAUSE` / `onDispose`)를 `EditorViewModel.autoSave` 의 flush 호출로 옮기는 어댑터일 뿐입니다.

```kotlin
@Composable
fun AutoSaveEffect(
    editorViewModel: EditorViewModel,
    applicationScope: CoroutineScope,
) {
    val lifecycleOwner = LocalLifecycleOwner.current

    // ON_PAUSE — applicationScope 에서 NonCancellable flush
    DisposableEffect(lifecycleOwner, editorViewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                val reserved = editorViewModel.autoSave.reserveFlush()   // Main 에서 지금 예약
                applicationScope.launch(NonCancellable) {
                    try { editorViewModel.autoSave.flushNow(reserved) } finally { reserved?.close() }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // onDispose (popBackStack / 화면 전환) — runBlocking 즉시 flush
    DisposableEffect(editorViewModel) {
        onDispose {
            runBlocking(NonCancellable) { editorViewModel.autoSave.flushNow() }
        }
    }
}
```

두 경로 모두 `NonCancellable` 입니다 — flush 는 화면 전환 크래시/ANR 을 피하기 위해 취소되지 않아야 합니다. `onDispose` 의 대기는 저장 잠금을 먼저 쥔 쪽(루프 · `ON_PAUSE` flush · 수동 저장, 그 뒤의 Library 저장소 잠금 보유자)의 남은 작업으로 끝납니다 — 저장 사슬의 잠금 규칙은 §12.1 `I-EE10` · [Library Spec](../library/docunote-library-spec.md) `LIB-INV12` · `LIB-INV18` 이며, 그 규칙이 깨져 보유자가 Main 을 요구하면 Main 이 풀리지 않아 대기가 끝나지 않습니다. 대기 시간 자체(진행 중인 저장의 남은 부분 · 앞에 선 `ON_PAUSE` flush 의 저장 1회 · 진행 중인 Library 연산)는 Main 을 막는 시간으로 남습니다. `ON_PAUSE` 의 flush 는 앱 수명 스코프에서 늦게 시작할 수 있어, 그 자리(Main)에서 flush 를 예약해 편집 세션 저장소의 보유를 미리 얻습니다 — `ON_PAUSE` 는 같은 Main 의 ViewModel 정리보다 앞서므로, 늦게 시작한 flush 가 ViewModel 정리(설치 저장소 보유 닫기) 뒤에도 예약 보유로 원본을 읽습니다. dispose flush 는 `runBlocking` 으로 Main 을 막은 채 끝나 ViewModel 정리보다 앞서므로 예약하지 않습니다. `EditorViewModel.onCleared()` 에서는 별도 flush 를 수행하지 않습니다(Composable lifecycle 에 위임) — 설치 저장소의 보유만 닫습니다(§12.1). flush 의 구체적 atomic write / SHA-256 체크섬은 `LibraryRepository` (Library Module 하위) 의 책임이며 본 명세 범위 외입니다.

사용자 개시 수동 저장("지금 저장")은 이 두 경로와 다른 실행 컨텍스트를 씁니다 — `AutoSaveEffect` 가 아니라 `EditorScreenHost` 가 hoist 한 단일 위임(`onManualSave`)이 `applicationScope` 로 실행하며, Snackbar host content(`SaveFailureSnackbarHost`)와 AppBar Error 팝업 두 표면이 그 위임을 공유합니다(§21.6 ②).

### 12.3 저장 실패 처리 계약 [목표 설계]

자동 저장 실패는 **비전파**입니다 — `AutoSaveController.saveOnce` 는 `CancellationException` 만 rethrow 하고, 그 외에는 흡수한 뒤 아래 통지 경로로만 표면화합니다. 문서 저장소는 저장 도중 관측한 취소를 문서 예외로 바꾸지 않으므로([Storage Spec](../storage/docunote-storage-spec.md) INV-ST11 · §4.4) 저장 중 착지한 취소는 언제나 이 rethrow 갈래로 도착하며 실패로 기록되지 않습니다 — 쓰기 · 교체가 끝난 뒤 관측된 취소도 "저장하지 않았다" 이고, dirty 가 남아 다음 저장이 같은 내용을 다시 씁니다. 실패로 취급되는 트리거는 두 종류입니다 — (i) `LibraryRepository.saveDocument` 가 던진 **예외**, (ii) 예외 없는 정상 복귀 중 `SaveDocumentOutcome.TARGET_ABSENT` **반환**(저장 도중 대상 항목이 삭제된 경우). 두 트리거는 `handleSaveFailure` 라는 단일 실패 전이 진입으로 합류하되 통지 범위가 갈립니다(아래 2·3 항의 `TARGET_ABSENT` 분기). 예외를 흡수만 하고 아무 통지도 하지 않는 `runCatching` 전량 흡수 관용구는 쓰지 않습니다. `CancellationException` 을 rethrow 할 때는 `savingState` 를 저장 시도 **직전 값**으로 되돌립니다 — 취소된 시도는 저장이 아니므로 `Saving` 이 고착되면 AppBar 가 영구 "저장 중" 을 표시하게 되고, 직전이 `Error` 였다면 그 실패 표면화가 취소로 지워져서도 안 되기 때문입니다.

통지 **자체**의 실패도 흡수 대상입니다 — 기록 write I/O 실패(디스크 풀 등)가 `saveOnce` 의 흡수 분기를 탈출하면 flush 경로(`ON_PAUSE` / `onDispose`)로 전파되어 비전파 계약이 그 자리에서 깨집니다.

1. **`SavingState.Error(reason, snapshotPreserved: Boolean?, settled: Boolean, failedVersion: Long)` 전이** — `reason` 은 실패 원인(분류 · 진단 코드 — [Library Spec](../library/docunote-library-spec.md) §12 `SaveFailureReason`)이며 예외 메시지를 싣지 않습니다([ADR-0189](../../Decisions/ADR-0189-저장로드실패문면의표면별진단수준과분류운반.md)). `EditorAppBar` 가 `savingState` 를 구독해 저장 아이콘을 표시합니다(`Idle` 무표시 / `Saving` spinner / `Error` 오류 아이콘, 클릭 시 팝업 — §21.6 ②). 전이는 **2 단**입니다 — 실패 인지 즉시 `snapshotPreserved = null` 로 1 차 전이해 관측을 확정하고, 기록이 끝나면 3 치 확정값으로 재전이합니다(`TARGET_ABSENT` 는 1 차 전이의 `null` 이 최종값). 4 필드의 의미와 2 단 전이의 근거는 §21.3·§21.3.1 이 소유합니다 — dismiss 억제의 해제는 별도 identity 축(`failedVersion`, §21.3.1·§21.6 ②)이 소유합니다. Error 는 **다음 저장 성공 시에만** `Idle` 로 자동 해소되며, 그 전까지 지속 표시됩니다.
2. **`SaveFailureStore.record(itemId, SaveFailureRecord(failedAt, reason))` 호출** — 실패 **사실**(시각 + 실패 원인 — 1 항의 `reason` 과 같은 값)을 세션 경계를 넘어 영속 기록합니다. 문서 본문 스냅샷은 담지 않습니다(본문 사본은 별개 사슬인 §21 의 사이드카가 담습니다). 재기록 금지의 축은 "기록에 **성공한** version"(§12.1 `recordedFailureVersion`)이며, 기록 write 폭주는 이 축이 막습니다. 기록 자체가 실패한 version 은 미기록으로 남아 같은 version 의 후속 `flushNow()` 가 재기록을 시도합니다 — 루프 폭주는 §12.1 의 재진입 경계가 별도로 차단하므로 이 재시도가 폭주로 번지지 않습니다. 단 `TARGET_ABSENT` 트리거는 마커·스냅샷 어느 쪽도 기록하지 않고 통과합니다(§21.3 — 기록해도 즉시 orphan 인 write-only 기록이므로).
3. **`Logger.error` 진단 로그** — 예외 유래 실패는 원인 예외 전체를 로그 표면에 남깁니다. `TARGET_ABSENT` 는 예외가 존재하지 않으므로 `throwable = null` 로 실패 사실만 남깁니다. 예외 메시지(절대 경로 · 문서 식별자가 섞일 수 있음)는 이 로그에만 남고 사용자 표면 · 영속 기록에는 들어가지 않습니다.

**해소**: 다음 `saveOnce` 성공 시 마커 소거(`SaveFailureStore.clear(itemId)`)와 복구 스냅샷 소거(`clearRecoverySnapshot()` → `RecoverySnapshotStore.clear` — §21.5)를 `withContext(NonCancellable)` 정리 블록 안에서 취소에 면역으로 완주시킵니다. 두 호출 모두 저장 성공 확정(`savedVersion` 갱신 + `SavingState.Idle` 전이) **이후**의 독립 단계이며, 해소 실패는 흡수합니다 — 정리 단계의 I/O 실패가 성공한 저장을 실패로 뒤집거나(상태 `Error` 전이) 방금 성공한 저장에 대해 실패 마커를 남겨서는 안 되기 때문입니다. 마커가 남는 최악은 "다음 세션의 첫 성공 저장까지 재진입마다 낡은 실패 사실이 반복 표출됨" 이며 저장 성공 자체를 훼손하지 않습니다. 문서 삭제 시에도(`LibraryRepository.delete`) 같은 정리 블록 형태(§21.5)가 발동해 orphan 기록을 정리합니다.

**표출**:

- **세션 내** — `savingState` 의 `Error` 지속 표시(AppBar 아이콘 + 조치 팝업, 1 차 전이 즉시 반영 — §21.3.1 `settled` 축과 무관하게 `Error` 값이면 표시) + 표출 투영(§21.6 ②)이 **확정값(`settled = true`)만** Snackbar 로 표출합니다("저장 실패: {분류 사유 문구}." + §21.3.1 의 스냅샷 보존 3 치 문면 접미 — 진단 코드는 싣지 않습니다. AppBar 상세 다이얼로그는 같은 문면에 진단 코드를 붙입니다, [ADR-0189](../../Decisions/ADR-0189-저장로드실패문면의표면별진단수준과분류운반.md)) — 이 확정값 한정은 **Snackbar 채널의 계약**입니다(§21.6 ②). 1 차 전이(`settled = false`)는 이 표출을 유예합니다 — 곧 뒤따르는 확정 재전이까지 Snackbar 채널만 잠시 비고, AppBar 는 그 사이에도 즉시 아이콘 + 조치 팝업(§21.6 ②)을 보여줍니다. dismiss 억제의 해제는 표출 정체성과 분리된 별도 identity 축(`failedVersion`)이 소유합니다(§21.3.1·§21.6 ②). 이 Snackbar 는 `duration = Indefinite` 이며, `snapshotPreserved != null` 인 확정 전이에 한해 action **"지금 저장"**(`flushNow()` 재사용)을 동반합니다 — `null` 인 확정값(`TARGET_ABSENT`)에서는 action 을 부착하지 않습니다(`targetAbsent` latch 로 무반응이 되는 action 을 노출하지 않기 위함). 상세는 §21.6 ②가 소유합니다. 표출 투영(`Saving`·미확정 전이를 접고 확정값만 `distinctUntilChanged` 로 통과시키는 접기)이 같은 확정값의 **자동 재방출**을 접습니다 — StateFlow 자체의 동일값 무방출 성질에 기대는 것이 아닙니다. action 은 표출을 소거하지 않으므로 재시도 실패에 재표출이 없습니다(상주 표출 — §21.6 ②). 투영이 새 값을 방출하면(저장 성공을 경유하면 `Hide`, 실패 사유 갱신이면 새 `Show`) 구독측 `collectLatest` 가 앞선 표출 블록을 취소해 소거하므로 stale 문면이 겹치지 않습니다.
- **세션 밖** — Editor 재진입 시(`EditorContent` composition 당 1 회 — `LoadResult.Success` 진입과 `Error` 분기의 복구 채택 진입이 공유) `SaveFailureStore.get(item.id)` 조회 → 기록이 있으면 "이전 세션에서 마지막 저장이 실패했습니다" Snackbar. 단 복구 스냅샷을 채택해 진입한 세션(`recoveredEntry == true`)에서는 억제합니다 — 복구 제안 modal 이 같은 사실을 이미 전달했기 때문이며, 폐기 선택 세션과 스냅샷 손상 폴백 세션은 억제 대상이 아닙니다(§21.6 ③). 조회는 기록을 소거하지 않습니다 — 해소는 오직 다음 저장 성공 또는 `clear` 명시 호출로만 일어납니다. `get` 은 `record` / `clear` 와 반대로 협조적 취소를 제외하면 **던지지 않습니다** — 손상 payload·읽기 실패는 예외가 아니라 `null`(기록 없음)로 축약합니다. 호출자가 예외 처리 없이 조회하는 진입 경로이므로, 마커 하나의 손상이 문서 진입 자체를 막는 크래시가 되어서는 안 됩니다(실패 사실을 잃는 쪽이 문서 접근을 잃는 쪽보다 낫다는 비대칭).

**취소 면역 실행 컨텍스트**: 저장 시도가 취소에 면역인 근거는 두 경로가 서로 다릅니다. `ON_PAUSE`/`onDispose` flush(§12.2)는 `NonCancellable` 컨텍스트에서 실행됩니다 — 화면이 사라지는 마지막 기회이므로 취소되어 유실로 이어지면 안 됩니다. 사용자 개시 수동 저장("지금 저장", §21.6 ②)은 `NonCancellable` 을 붙이지 않습니다 — 대신 `applicationScope` **수명**으로 실행되어 composition·ViewModel 전이에 취소되지 않습니다([ADR-0050](../../Decisions/ADR-0050-사용자개시저장의장수명scope실행계약.md)). 두 근거(정지 시점의 취소 면역 컨텍스트 / 개시 시점의 장수명 scope)를 한 문장으로 뭉뚱그리면 실제 결선과 어긋나 host 가 hoist 한 `onManualSave = { applicationScope.launch { runCatching { flushNow() } } }` 결선을 오도합니다. 이 경로의 실패도 위 통지 단계를 트리거별로 동일하게 거칩니다.

---

## 13. 인터페이스 (Kotlin 시그니처) [목표 설계]

### 13.1 EditorEngine interface [계약]

Editor 의 public API. ViewModel 이 호출하는 진입점. 멤버는 프로덕션 소비자가 쓰는 10개로 한정한다 — caret 과 선택 영역의 화면 좌표 질의는 소비자가 LayoutEngine 에 직접 하고(§3.3 · §24.3), 좌표 → 커서 매핑은 좌표를 실은 명령(좌표 목표의 `MoveCursor` · `ExtendSelection`, 지점 기반 `SelectWordAt` · `SelectTextUnitAt`)의 실행 안에서 해상하며, Undo · Redo 는 `execute` 의 `EditorCommand.Undo` / `Redo` 로만 들어온다([ADR-0258](../../Decisions/ADR-0258-편집엔진공개인터페이스는프로덕션소비자가쓰는멤버로한정하고UndoRedo는명령실행으로만들어간다.md)).

```kotlin
interface EditorEngine {

    /**
     * EditorCommand 를 실행하여 모델 / cursor / selection 을 변경한 결과 반환.
     * 단일 사용자 액션 = 단일 transaction. Undo / Redo 도 `EditorCommand.Undo` / `Redo` 로
     * 이 진입점을 거친다 — 복원 결과에 되돌림 대상(§10.4)을 동반한다.
     */
    fun execute(
        document:  Document,
        cursor:    Cursor,
        selection: Selection,
        command:   EditorCommand
    ): EditorResult

    /**
     * selection 범위의 흐름 조각 추출 (복사 · 잘라내기의 원천). collapsed · 해상 불가면 null.
     * 문단 경계와 흐름(PermanentPage) 경계는 문단 경계 하나 (§24.2). default body 없음 — 무동작
     * fallback 은 빈 복사 결함이다.
     */
    fun extractSelectedFragment(document: Document, selection: Selection): FlowFragment?

    /**
     * `EditorCommand.SelectPageText` 활성 술어(§24.8) — UI 활성 술어 표면. 대상 범위(선택이
     * 걸친 시각 페이지가 2장 이상이면 그 전 구간, 아니면 표시 페이지 하나)가 있고 아직 전부
     * 선택돼 있지 않으면 true. default `false` 는 fake 호환(구현체 재정의 전 항상 비활성)이다.
     */
    fun canSelectPageText(document: Document, cursor: Cursor, selection: Selection): Boolean = false

    /**
     * 재-layout 채택 시 편집 엔진이 질의·reflow 에 쓰는 LayoutEngine 참조를 신규 인스턴스로
     * 교체. 히스토리·조합 그룹·정책은 그대로 승계. default body 없음 — 무동작 fallback 은
     * 구세대 참조 잔존과 같은 결함 (ADR-0061 의 default 정책과 같은 근거).
     */
    fun rebindLayoutEngine(layoutEngine: LayoutEngine)

    // Undo group 위임 API (연속 mutation 을 단일 Undo entry 로 묶음 — IME 조합 §10.2.3 · 수식 편집 패널 §10.6 · 지우개 문지르기 §10.7).
    // default 구현은 no-op / false / null — 기존 테스트 호환. owner 기본값은 IME 조합.

    /** group 시작. 이미 활성이면(소유자 무관) 기존 group 을 암묵 확정 후 새 group 시작. */
    fun beginUndoGroup(owner: UndoGroupOwner = UndoGroupOwner.COMPOSING) { /* default no-op */ }

    /** group 확정 — 보존된 첫 snapshot 을 UndoStack 에 단일 entry 로 push. 활성 group 의 소유자가 다르면 무동작. */
    fun commitUndoGroup(owner: UndoGroupOwner = UndoGroupOwner.COMPOSING) { /* default no-op */ }

    /**
     * group 취소 — 보존된 첫 snapshot 반환(호출자가 RollbackToSnapshot 으로
     * 복원), UndoStack 변동 없음. group 비활성 · 빈 group · 소유자가 다르면 null.
     */
    fun cancelUndoGroup(owner: UndoGroupOwner = UndoGroupOwner.COMPOSING): DocumentSnapshot? = null

    /** group 활성 여부 — 소유자와 무관하게 beginUndoGroup 후 commitUndoGroup/cancelUndoGroup 전까지 true. */
    val isUndoGroupActive: Boolean get() = false

    /** 열린 group 의 소유자 — group 이 없으면 null. 같은 소유자의 group 이 이미 열려 있는지 가른다(지우개 문지르기 §10.7). */
    val activeUndoGroupOwner: UndoGroupOwner? get() = null

    /** 지점 아래 수식 — 지점 아래 글자가 수식이면 그 자리, 아니면 null(§35.7). */
    fun formulaAt(document: Document, pageId: PageId, point: PointEMU, basis: LayoutBasis? = null): FormulaTarget? = null

    /** Undo 가능 여부 — UndoStack 이 비어 있지 않으면 true. */
    val canUndo: Boolean get() = false

    /** Redo 가능 여부 — RedoStack 이 비어 있지 않으면 true. */
    val canRedo: Boolean get() = false
}

/**
 * EditorEngine.execute 의 결과.
 * outcome 은 dispatch 의 부수 효과 (격상 성공 / 실패 / Backspace no-op 등) 를
 * ViewModel 에 보고하기 위한 명시적 신호.
 */
data class EditorResult(
    val document:  Document,
    val cursor:    Cursor,
    val selection: Selection,
    val outcome:   ExecutionOutcome,
    val goalXInContent: Long? = null,  // 수직 이동(Up/Down) 결과의 실효 목표 X (캡처 또는 clamp 보존값).
                                        //   그 외 명령·NoOp 은 null (§23.2) — 목표 설계, 아래 참조
    val revealTarget: RevealTarget? = null
                                        // Undo / Redo 가 복원한 변경 지점 — 화면 노출 신호 (§10.4).
                                        //   그 외 명령·NoOp·RollbackToSnapshot 은 null
)

/**
 * dispatch 결과의 부수 효과 분류. ViewModel 은 outcome 을 구독하여 UI side effect 를 제어.
 */
sealed interface ExecutionOutcome {
    /** 일반 성공 (Insert / Delete / Format / MoveCursor / ApplyPageSettings 등 — 별도 보고 사항 없음). */
    data object Success : ExecutionOutcome

    /** AddOverlay 처리 결과 — OverlayAddResult (PermanentPage 단순 추가 / 격상 후 추가 / 격상 실패). */
    data class OverlayAdded(val result: OverlayAddResult) : ExecutionOutcome
    //  RemoveOverlay / ReplaceOverlay 는 격상 무관 + 단일 effect 이므로 Success / NoOp 로 보고
    //  (신규 sealed wrapper 신설 0 — YAGNI). §5.4 / §5.5 참조.

    /** 격상 atomic transaction 실패 (Document 무변동) — UI 가 격상 실패 안내. */
    data class PromotionFailed(val cause: PromotionFailureException) : ExecutionOutcome

    /** Backspace · Delete 가 문서를 바꾸지 않음 — 흐름 경계(cross-PermanentPage 차단 §4.2.3) · 블록 수식 문단 경계(커서만 이동 §36.5). */
    data class BackspaceNoOp(val reason: String) : ExecutionOutcome

    /** 페이지 삭제 실패 (§8.7.6) — Document 무변동, UI 가 삭제 실패 안내. */
    data class DeletePageFailed(val cause: DeletePageFailureException) : ExecutionOutcome

    /**
     * 명령이 유효하지만 모델 변경이 필요 없거나 적용 대상이 아님 — Document 무변동.
     * 예: ApplyPageSettings 가 EphemeralPage.id 입력 (§8.6.4) / 존재하지 않는 pageId 입력.
     */
    data class NoOp(val reason: String) : ExecutionOutcome
}

// domain/editor/DeletePageFailureException.kt — 페이지 삭제 전용 실패 예외(단독 파일 소재).
// PromotionFailureException 은
// domain/layout/exception/LayoutEngineExceptions.kt 소재다 (동거 아님 — 소유 모듈이 다르다).
/** 페이지 삭제(§8.7) 실패 시 실행기가 원인 예외를 감싸 [DeletePageFailed] 로 보고한다. */
class DeletePageFailureException(message: String, cause: Throwable) : RuntimeException(message, cause)
```

`DeletePageFailureException` 이 이종 원인(`promote` 의 `PromotionFailureException` / validator 의 `DomainInvariantViolation` / 그 밖의 내부 예외)을 감싸므로, 상위 레이어는 `Throwable.invariantIdOrNull`(`domain/document/exception` — cause 사슬 전체 순회) 하나로 근본 invariant ID 를 추출합니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/editor/EditorEngine.kt:EditorEngine`, `app/src/main/java/com/starpiece/docunote/domain/editor/DeletePageFailureException.kt:DeletePageFailureException`.

#### 13.1.1 Snackbar 정책 (Presentation 영역, informational) [목표 설계]

`lastOutcome` 은 dispatch 마다의 outcome 을 Compose UI 가 구독하여 side effect (snackbar / toast 등) 를 제어합니다. 본 명세는 Domain Layer 책임 경계 정합을 위해 outcome 자체만 정의하며, Snackbar 표시 정책은 Presentation Layer (EditorScreen) 의 책임입니다. 표준 권장 정책 (informational):

| Outcome | Snackbar |
|---------|---------|
| `Success` | silent (사용자 피드백 0) |
| `OverlayAdded(AddedToPermanent)` / `OverlayAdded(PromotedAndAdded)` | silent (PermanentPage 단순 추가 / 격상 성공 모두 사용자 입력 흐름 안에서 자명) |
| `OverlayAdded(PromotionFailed(cause))` | 표시 (격상 실패 안내 — 손글씨 / 도형 추가가 실패했음을 알린다) |
| `PromotionFailed(cause)` | 표시 (격상 실패 안내) |
| `DeletePageFailed(cause)` | 표시 ("페이지 삭제 실패: …" — §8.7.6) |
| `BackspaceNoOp(reason)` | silent (informational — 사용자가 Backspace 가 멈춘 것을 즉각 인지. 블록 수식 문단 경계에서는 커서가 이웃 쪽 경계로 옮겨 있다 — §36.5) |
| `NoOp(reason)` | silent (informational) |

RemoveOverlay / ReplaceOverlay 의 정상 path 는 `Success` (silent), 비적용 path 는 `NoOp(reason)` (silent) 로 위 매트릭스에 자연 포함됩니다 — element 조작 / 제거는 사용자 입력 흐름 안에서 자명하므로 별도 Snackbar 가 없습니다.

이 매트릭스는 Domain Layer 의 outcome 정의 변경 없이 Presentation Layer 의 정책만으로 적용됩니다. `OverlayAdded` 를 실패 arm 과 성공 arm 으로 가르는 근거는 [ADR-0029](../../Decisions/ADR-0029-격상실패표면화및관측성정책.md) 입니다 — 사용자 조작이 아무 결과도 남기지 않은 실패는 무음일 수 없다는 정책이며, 같은 결정이 Application Layer 의 invariantId 로그 채록을 함께 규정합니다.

### 13.2 EditorCommand sealed interface [목표 설계]

§11.1 참조.

### 13.3 IME 통합 컴포넌트 [목표 설계]

§2.3 참조. Presentation Layer 의 invisible `BasicTextField` + `ImeTextDiff` helper 로 구성.

### 13.4 EditorEngineImpl (Domain Layer 위치) [목표 설계]

EditorEngine 의 표준 구현체. Domain Layer 에 위치하며 `android.*` 등 플랫폼 타입에 의존하지 않습니다.

```kotlin
class EditorEngineImpl(
    private var layoutEngine: LayoutEngine,
    private val undoStack: UndoStack = DefaultUndoStack(),
    private val logger: Logger = NoOpLogger
) : EditorEngine {
    // §4 ~ §10 의 알고리즘 구현은 domain/editor/engine 의 협력 객체가 가진다 — 파사드는
    // 진입(execute)과 Undo 기록 · 명령 분기 · Undo 그룹 위임 · 재바인딩만 한다. 협력 객체는 LayoutEngine 을
    // 호출 시점 공급자로만 읽어 재바인딩을 그대로 따른다
    // 모든 mutation 결과는 새 Document / Cursor / Selection 인스턴스로 반환
    // 가변 상태는 layoutEngine 참조 하나 — 세션 상태 0, Main 스레드 한정, 재바인딩은 adoptRelayout 에서만
}

/**
 * Undo buffering window 정책. 편집 엔진 조립부(DI)가 insertBufferWindowMs 를
 * DefaultUndoStack 의 buffering window 로 넘긴다 — EditorEngineImpl 은 이 인스턴스를
 * 직접 받지 않는다.
 */
data class CursorPolicy(
    val insertBufferWindowMs: Long
) {
    companion object {
        fun default(): CursorPolicy = CursorPolicy(insertBufferWindowMs = 800)
    }
}
```

selection 이 흐름(PermanentPage) 경계를 넘을 수 있는지는 정책 설정이 아니라 고정 규칙이다(§6.3) — 엔진·정책 어느 쪽에도 그 스위치가 없다.

### 13.5 Inbound — 제공하는 API [계약]

§13.1 의 public API 를 계약 요약으로 정리합니다.

| API | 계약 요약 | 코드 대응 |
|---|---|---|
| `EditorEngine.execute(document, cursor, selection, command)` | `EditorCommand` 실행 — 단일 사용자 액션 = 단일 transaction (§13.1). Undo / Redo 도 `EditorCommand.Undo` / `Redo` 로 이 진입점만 거친다 — 복원 결과에 되돌림 대상(`EditorResult.revealTarget`)을 동반하고, 빈 stack `NoOp` 과 `RollbackToSnapshot` 은 `null` (§10 · §10.4) | `app/src/main/java/com/starpiece/docunote/domain/editor/EditorEngine.kt:execute` |
| `EditorEngine.beginUndoGroup` / `EditorEngine.commitUndoGroup` / `EditorEngine.cancelUndoGroup` / `EditorEngine.isUndoGroupActive` / `EditorEngine.activeUndoGroupOwner` | 연속 mutation 을 단일 Undo entry 로 묶는 group 위임 API — 시작 / 확정(단일 entry push) / 취소(첫 snapshot 반환, UndoStack 무변동) / 활성 여부 / 열린 group 의 소유자. 소유자(`UndoGroupOwner` — IME 조합 · 수식 편집 패널 · 지우개, 기본 IME 조합)가 다르면 확정 · 취소는 무동작이다 (§10.2.3 · §10.6 · §10.7) | `app/src/main/java/com/starpiece/docunote/domain/editor/EditorEngine.kt:beginUndoGroup` · `app/src/main/java/com/starpiece/docunote/domain/editor/EditorEngine.kt:commitUndoGroup` · `app/src/main/java/com/starpiece/docunote/domain/editor/EditorEngine.kt:cancelUndoGroup` · `app/src/main/java/com/starpiece/docunote/domain/editor/EditorEngine.kt:isUndoGroupActive` · `app/src/main/java/com/starpiece/docunote/domain/editor/EditorEngine.kt:activeUndoGroupOwner` |
| `EditorEngine.canUndo` / `EditorEngine.canRedo` | Undo / Redo 가능 여부 — UndoStack / RedoStack 이 비어 있지 않으면 `true` (default `false`, §13.1) | `app/src/main/java/com/starpiece/docunote/domain/editor/EditorEngine.kt:canUndo` · `app/src/main/java/com/starpiece/docunote/domain/editor/EditorEngine.kt:canRedo` |
| `EditorEngine.extractSelectedFragment(document, selection)` / `FlowFragment.plainText()` | selection 범위의 흐름 조각 추출 — collapsed · 해상 불가면 `null`, 문단 경계와 흐름(PermanentPage) 경계는 문단 경계 하나, 평문은 조각에서 파생(인라인 수식 `$소스$` · 블록 `$ 소스 $`) (§24.2 · §37.1) | `app/src/main/java/com/starpiece/docunote/domain/editor/EditorEngine.kt:extractSelectedFragment` · `app/src/main/java/com/starpiece/docunote/domain/editor/fragment/FlowFragment.kt:plainText` |
| `EditorCommand.InsertFragment(fragment, overrideFormat)` | 흐름 조각 넣기 — 한 transaction · 별도 Undo entry, 선택 대체 대상, 텍스트는 한 서식 · 수식은 조각 서식, 블록 수식 문단은 혼자 한 문단, 명령 안 조판 없음 (§37.2 · §37.3) | `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:InsertFragment` |
| `EditorViewModel.pasteFragment(fragment)` / `EditorViewModel.preparedPastes` / `EditorViewModel.applyPreparedPaste(prepared)` / `PreparedPaste` | 흐름 조각 붙여넣기의 준비(진입 기록 · 작업 디스패처 결과 채움 · 진입 순서로 내보냄)와 적용(문서 판이 같으면 진입 커서 · 선택, 아니면 지금 위에서 `InsertFragment`) (§37.4) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:pasteFragment` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:preparedPastes` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:applyPreparedPaste` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/PreparedPaste.kt:PreparedPaste` |
| `EditorEngine.canSelectPageText(document, cursor, selection)` | `SelectPageText` 활성 술어 — 대상 범위(선택이 텍스트를 걸친 시각 페이지가 2장 이상이면 그 전 구간, 아니면 표시 페이지 하나)에 선택 가능 텍스트가 있고 아직 전부 선택돼 있지 않으면 `true` — 명령의 무동작 조건과 정확한 여집합(default `false`, §13.1·§24.8) | `app/src/main/java/com/starpiece/docunote/domain/editor/EditorEngine.kt:canSelectPageText` |
| `EditorCommand.DeleteSelection` | 현재 selection 범위 삭제 — Document 갱신 + reflow, Undo 1단위. 여러 흐름(PermanentPage)에 걸친 범위는 흐름마다 자기 구간만 지우고 흐름을 잇지 않는다(§4.2.4) | `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:DeleteSelection` |
| `EditorCommand.ReplaceTextBeforeCursor` | 커서 바로 앞 N자 대체 — 선택 대체 경로 재사용, 대체 범위 첫 글자 서식 승계, 연속 입력 묶음 대상, 사전조건(선택 collapsed · 범위가 커서 문단 안 · 삽입 비어 있지 않음) 위반이면 `NoOp` (§31 I-EE11) | `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:ReplaceTextBeforeCursor` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/SelectionReplacer.kt:replaceTextBeforeCursor` |
| `EditorCommand.ApplyTextFormatToPrecedingText` | 커서 바로 앞 N자에 서식 적용 — 커서 · 선택 불변, 별도 entry, 사전조건 위반이면 `NoOp` (§4.3.3.5 · §31 I-EE12) | `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:ApplyTextFormatToPrecedingText` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/Formatting.kt:applyTextFormatToPrecedingText` |
| `precedingTextSelection(cursor, length)` | 커서 문단 안 커서 앞 N자 범위 선택 — 두 명령의 실행 범위와 대기 서식 소비 base 범위의 단일 산출 지점(1 ≤ length ≤ charOffset 아니면 `null`) | `app/src/main/java/com/starpiece/docunote/domain/editor/PrecedingTextSelection.kt:precedingTextSelection` |
| `EditorEngine.rebindLayoutEngine(layoutEngine)` | 재-layout 채택 시 편집 엔진의 LayoutEngine 참조를 신규 인스턴스로 교체 — 히스토리·조합 그룹·정책 승계, default body 없음(§13.1) | `app/src/main/java/com/starpiece/docunote/domain/editor/EditorEngine.kt:rebindLayoutEngine` |
| `EditorViewModel.adoptRelayout(document, layoutEngine)` | 외부 install 축의 재-layout 채택 진입로 — 재바인딩 → setDocument 순서 고정, dirty 유지(§11.2) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:adoptRelayout` |
| `EditorCommand` sealed interface — Insert / Delete / Format / AddOverlay / RemoveOverlay / ReplaceOverlay / ReorderOverlay / 페이지 삽입·삭제·설정 변경 등 사용자 의도의 전 변형 | 모든 모델 mutation 의 유일한 입력 표면 (§1.3) | `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:EditorCommand` |
| `EditorViewModel.dispatch(command)` | 단일 명령 dispatch 진입점 — 모든 사용자 mutation 이 경유하는 SSoT (§11.2) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:dispatch` |
| `EditorCommand.ReorderOverlay(pageId, elementId, reorder)` | 겹침 층 안 순서 조정 — 대상 하나를 같은 층 이웃 사이에서 옮긴다. 더 옮길 곳이 없는 방향 · Page 부재 · EphemeralPage 는 입력 Document 그대로의 `NoOp`, reflow · 격상 0, Success 1회 = Undo 1단위(buffer 비대상) (§28.1 · §28.7) | `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:ReorderOverlay` |
| `EditorCommand.InsertFormula(piece, format)` / `EditorCommand.ReplaceFormula(paragraphId, charOffset, piece)` | 수식 넣기 · 내용 교체 — 조판이 끝난 수식 조각을 받는다(명령은 엔진을 부르지 않는다). 넣기는 인라인이면 커서 자리에 수식 Run, 블록이면 커서 자리에서 문단을 나눠 블록 수식 문단(§36.1), 둘 다 선택 대체 대상 · 커서는 수식 뒤. 교체는 그 자리가 수식 Run 이 아니면 `NoOp`, 같은 표시 형식이면 조각만 바꾸고(커서 · 선택 불변), 다르면 전환한다(지운 자리에 원 Run 서식으로 넣기 · 커서는 새 수식 뒤). 둘 다 Undo 1단위(buffer 비대상) (§35 · §36) | `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:InsertFormula` · `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:ReplaceFormula` |
| `EditorCommand.RemoveFormula(paragraphId, charOffset)` | 수식 1 자 삭제 — 그 수식 뒤 Backspace 와 같은 결과(블록이면 빈 문단 · 이웃 서식), 커서는 지운 자리, 수식이 아니면 `NoOp`, Undo 1단위(§35.1) | `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:RemoveFormula` |
| `EditorEngine.formulaAt(document, pageId, point, basis)` / `FormulaTarget` | 지점 아래 수식 — 단위 선택이 수식 하나를 고르는 판정과 같은 산식으로, 지점 아래 글자가 수식이면 그 자리(문단 id · offset), 아니면 `null`(§35.7) | `app/src/main/java/com/starpiece/docunote/domain/editor/EditorEngine.kt:formulaAt` · `app/src/main/java/com/starpiece/docunote/domain/editor/FormulaTarget.kt:FormulaTarget` |
| `EditorViewModel.dispatchFormulaEdit` · `beginFormulaEditGroup` · `commitFormulaEditGroup` · `cancelFormulaEditGroup` · `formulaInsertionFormat` · `formulaAt` · `formulaPieceAt` · `selectedFormula` | 수식 편집 패널의 진입점 — 패널 반영 명령(넣기 · 교체 · 삭제)만 받는 동기 dispatch(결과 반환), 패널 세션 group, 새 수식 서식, 수식 조회(§35.7) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:dispatchFormulaEdit` |
| `EditorViewModel.beginEraseGroup` · `commitEraseGroup` | 지우개 문지르기 group 의 여닫기 — 열기는 지우개 group 이 이미 열려 있으면 무동작(첫 실제 지움 직전에 손글씨 ViewModel 이 부른다), 확정은 지우개 group 이 없으면 무동작. 둘 다 Undo / Redo 가용 상태를 다시 읽는다(§10.7) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:beginEraseGroup` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:commitEraseGroup` |
| `EditorEngineImpl(…, formulaTypesetter)` | 글자 크기 서식의 수식 재조판 포트 — 기본값은 엔진 없는 조판기(언제나 "엔진 없음" 실패 — 크기가 바뀐 수식은 결과 없음), 앱 DI 는 typst 어댑터를 넘긴다 (§35.4) | `app/src/main/java/com/starpiece/docunote/domain/editor/EditorEngineImpl.kt:EditorEngineImpl` · `app/src/main/java/com/starpiece/docunote/di/ViewModelModule.kt:viewModelModule` |
| `ElementTransformController.enabledReorders` / `ElementTransformController.reorder(reorder)` · `ShapeViewModel.shapeEnabledReorders` / `ShapeViewModel.reorderSelectedShape(reorder)` · `ImageViewModel.imageEnabledReorders` / `ImageViewModel.reorderSelectedImage(reorder)` | 선택 element 의 순서 조정 활성 집합(선택 없음 `null` · 조작 중 빈 집합 · 그 밖 도메인 `enabledReorders` 위임)과 단일 `ReorderOverlay` dispatch 진입 — 두 ViewModel 은 controller 로의 얇은 전달이다 (§28.2) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementTransformController.kt:enabledReorders` · `:reorder` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/ShapeViewModel.kt:shapeEnabledReorders` · `:reorderSelectedShape` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/ImageViewModel.kt:imageEnabledReorders` · `:reorderSelectedImage` |
| `ElementTransformController.boundaryBlock` · `ShapeViewModel.shapeBoundaryBlock` · `ShapeViewModel.drawingBoundaryBlock` · `ImageViewModel.imageBoundaryBlock` · `LassoSelectionController.boundaryBlock` / `BoundaryBlock(pageId, sides, contactBounds)` | 조작이 페이지 벽에 막힌 동안의 막힘 상태(막히지 않으면 null) — 막은 페이지 · 막힌 변 · 접촉 경계. 도형 · 이미지 조작, 도형 그리기 끝점, 올가미 묶음 이동이 각자 낸다. 편집 화면 경계 막힘 레이어가 그리기 단계에서 읽는다 (§39.2) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/BoundaryBlock.kt:BoundaryBlock` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementTransformController.kt:boundaryBlock` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/ShapeViewModel.kt:drawingBoundaryBlock` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/ImageViewModel.kt:imageBoundaryBlock` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/LassoSelectionController.kt:boundaryBlock` |
| `ElementControllerSet.resolve(pageId, point)` | element 첫 선택의 body hit 해상 — 합성 순서의 역순에서 조작 controller 를 가진 type(도형 · 이미지)이면서 그 controller 가 지금 선택 중이 아닌 element 만 후보로 삼아 첫 element 와 그 controller 를 돌려준다. 손글씨 · 선택 중인 element 는 후보가 아니다 (§28.4) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementControllerSet.kt:resolve` |
| `ElementControllerSet.select(element)` | 단일 선택 진입 — 반대 종류 선택을 먼저 해제하고 VM 고유 select hook 을 거쳐 선택한 뒤 그 조작 controller 를 돌려준다(손글씨는 아무것도 하지 않고 `null`). `resolve` 의 선택 진입과 올가미 · 붙여넣기 결과의 단일 선택 넘김이 함께 쓴다 (§38.3) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementControllerSet.kt:select` |
| `EditorCommand.AddOverlays` · `RemoveOverlays` · `ReplaceOverlays` · `RelocateOverlays` | 다건 overlay 명령 — 단건과 같은 대상 해상 · 격상 · 리스트 위치 규칙을 여러 element 에 한 transaction 으로, 전부 아니면 무(NoOp — 입력 Document 그대로), Success 1회 = Undo 1단위. 재배치의 격상 실패는 원천 제거까지 버린다 (§38.1) | `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:AddOverlays` |
| `LassoSelectionController` — `selectByLasso` · `select` · `selectNothing` · `clear` · `contains` · `beginMove` · `moveBy` · `rebaseOwner` · `finishMove` · `cancelMove` · `delete` · `requestMenu` · `dismissMenu` · `updateLassoPath` / 상태 `selection` · `boundsEmu` · `movePreview` · `menuRequest` · `lassoPath` · `boundaryBlock`(§39) | 올가미 묶음 선택 — 결과 규칙(없음 · 도형 · 이미지 하나는 단일 선택 · 그 밖 묶음) · 묶음 이동(비악화 벽 · 포인터 band 전환) · 삭제 · 메뉴 신호 · 진행 경로. 문서 변경은 다건 명령 dispatch 로만 (§38.3 · §38.4) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/LassoSelectionController.kt:LassoSelectionController` |
| `ElementClipboardController.copy` · `paste` · `hasLatestClip` / `ElementClipboard` / `ElementClipMarker` | element 클립보드 — 원본을 쥔 복사 · 표지 쓰기, 최신 판정, 새 id · 원본 키 규칙 · 누른 점 · 최소 이동의 붙여넣기(`AddOverlays` 한 번 — 결과는 `PastedElements`, 선택은 호출자). 앱 수명 보유자와 시스템 클립보드 표지 포트 (§38.5) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementClipboardController.kt:ElementClipboardController` |
| `TextContextMenuController.caretPress` / `CaretPress` | Caret 메뉴를 세운 길게 누르기의 누른 점(페이지 · page-local EMU) — Caret 신호인 동안만 값이 있다. Caret 메뉴 붙여넣기가 element 를 그 점에 붙인다 (§24.4 · §38.6) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/text/TextContextMenuController.kt:CaretPress` |
| `EditorViewModel.highlightedPageId` / `EditorViewModel.onHighlightedPageChanged(pageId)` | 페이지 단위 명령의 대상 권위 — 화면이 사이드바 하이라이트 페이지를 통지하고 ViewModel 이 보유한다(§8.7.1 · [ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md)) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:highlightedPageId` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:onHighlightedPageChanged` |
| `EditorViewModel.deletePageTarget` / `EditorViewModel.deletePage(pageId, viewportHold)` | 페이지 삭제 — 하이라이트 페이지의 정체 · 번호 · 빈 여부 원자 값과, 화면이 tap 시점에 스냅숏한 대상을 싣는 삭제 진입점(§8.7.1 · §8.7.7) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:deletePageTarget` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:deletePage` |
| `EditorViewModel.currentPageSettings` / `EditorViewModel.applyPageSettingsToCurrentPage(basePageSettings, newPageSettings, viewportHold)` / `EditorViewModel.insertNewPageAfterCurrentPage()` | LAYOUT 탭 표시·적용과 새 페이지 삽입의 대상 — 하이라이트 페이지의 소유 PermanentPage 를 `Document.findParentPermanentPage` 로 해상한다. `currentPageSettings` 는 document · highlightedPageId 두 입력의 파생이다 (§8.1 · §8.6.4 · §11.2) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:currentPageSettings` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:applyPageSettingsToCurrentPage` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:insertNewPageAfterCurrentPage` |
| `EditorViewModel.viewportHoldRequest` / `EditorViewModel.onViewportHoldHandled()` | 페이지 명령 뒤 화면 유지 단발 요청 — 삭제 · LAYOUT 성공 직후 연속 번호를 붙여 방출하고 소비자가 배치를 마치면 소진한다(§11.2 · [ADR-0234](../../Decisions/ADR-0234-페이지명령뒤커서보존과적용전화면중앙자리유지.md)) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:viewportHoldRequest` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:onViewportHoldHandled` |
| `EditorCommand.SelectWordAt(pageId, pointPageLocal, basis)` / `EditorCommand.CollapseSelection` / `EditorCommand.SelectPageText` | 지점 기반 단어 선택 / selection collapse / 전체 선택(걸친 시각 페이지 전 구간 또는 표시 페이지 한 장) — 텍스트 선택 표면의 세 명령 어휘 (§24.1 · §24.5 · §24.8). 셋 다 Undo 비기록·buffer 비대상 | `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:SelectWordAt` · `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:CollapseSelection` · `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:SelectPageText` |
| `EditorCommand.SelectTextUnitAt(pageId, pointPageLocal, unit, basis)` / `EditorCommand.AlignSelectionFocus(edge)` | 더블탭·트리플탭 텍스트 단위 선택(`SelectWordAt` 과 같은 결과 어휘로 문장·문단을 산출) / 핸들 드래그가 잡은 끝을 focus 로 정렬하는 선행 명령 — 텍스트 선택 핸들 드래그·escalation 의 두 명령 어휘 (§24.9 · §24.10). 둘 다 Undo 비기록·buffer 비대상 | `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:SelectTextUnitAt` · `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:AlignSelectionFocus` |
| `LayoutBasis(document)` / `CursorTarget.Coordinate(pageId, pointPageLocal, basis)` | 좌표 명령(`MoveCursor` 의 좌표 목표 · `SelectWordAt` · `SelectTextUnitAt`)의 해석 기준 문서 — 입력 계층이 조작 때 화면에 그려진 문서를 싣고, 엔진은 hit test · 글자 box · 경계 판정을 그 문서로 해 결과를 지금 문서에 적용한다(§24.1 "해석 기준 문서"). 동등성은 문서 참조 동일성, 문자열 표기는 문서 내용을 담지 않는다 | `app/src/main/java/com/starpiece/docunote/domain/editor/LayoutBasis.kt:LayoutBasis` · `app/src/main/java/com/starpiece/docunote/domain/editor/CursorTarget.kt:Coordinate` |
| `EditorViewModel.textContextMenu` / `EditorViewModel.selectedFragment()` / `EditorViewModel.canSelectPageText()` / `EditorViewModel.collapseSelectionIfActive()` | 텍스트 컨텍스트 메뉴 신호 채널(dispatch 결과의 **selection·outcome** 파생·소거) / 선택 조각 질의(복사 · 잘라내기 원천) / 전체 선택 활성 질의(도메인 `canSelectPageText` 위임, 메뉴 표출 프레임 한정 pull) / `Caret` 1 회성 신호 소거 + 조건부 collapse dispatch — **명시 소거 트리거 전량**(§24.5)의 단일 진입점 (§24.4 · §24.2 · §24.5 · §24.8) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:textContextMenu` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:selectedFragment` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:canSelectPageText` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:collapseSelectionIfActive` |
| `EditorViewModel.revealRequest` / `EditorViewModel.onRevealHandled()` | 되돌림 지점 노출 신호 채널 — Undo / Redo 실행 결과의 `revealTarget`(§10.4)에 연속 번호를 붙여 단발 요청으로 방출하고, 소비자가 배치·강조를 마치면 `onRevealHandled()` 로 소진한다. 연속 번호·소진·문서 전환 폐기의 채널 계약 정본은 [renderer Spec](../renderer/docunote-renderer-spec.md) §23.1 | `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:revealRequest` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:onRevealHandled` |
| `ExecutionOutcome.isMoveCursorCoordinateUnresolvable()` | `MoveCursor(Coordinate)` 미해상 `NoOp` 판별 술어 — reason 문자열 비교의 유일 지점. §24.5 "여백 tap" ② 의 신호원이며 렌더러의 추종 제외 판별([renderer Spec](../renderer/docunote-renderer-spec.md) §20.1)이 `EditorViewModel.lastOutcome` 위에서 소비한다 | `app/src/main/java/com/starpiece/docunote/domain/editor/ExecutionOutcomeReasons.kt:isMoveCursorCoordinateUnresolvable` |
| `TextFormatToggle` · `TextFormatToggle.patch(enabled)` | 서식 토글 4종(굵게 · 기울임 · 밑줄 · 취소선)의 종류 어휘와 그 필드 하나만 `enabled` 로 채운 `TextFormatPatch`(나머지 필드 `null` — 보존). UI 조립의 HOME 탭 토글 콜백과 서식 토글 허브가 소비한다 (§11.4.1 · [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §12.2) | `app/src/main/java/com/starpiece/docunote/domain/editor/TextFormatToggle.kt:TextFormatToggle` · `app/src/main/java/com/starpiece/docunote/domain/editor/TextFormatToggle.kt:patch` |

---

## 14. 책임 분배 (모델 / LayoutEngine / Editor / Renderer / ViewModel) [위임]

모듈 사이의 책임 분배는 본 문서가 정의하지 않습니다. 정본은 [Overview](../../Overview.md) 의 모듈 지도입니다.

본 문서는 자기 모듈이 **의존하는** API 를 §2.5 Outbound 로, **제공하는** API 를 §13.5 Inbound 로만 표현합니다.

---

## 15. 본 명세의 범위 [위임]

본 문서는 **Editor 의 동적 동작과 인터페이스 시그니처**, 그리고 **Editor 화면 표면의 행동 계약**을 명세합니다 — focus(§18) · 툴바 탭 패널(§19) · 복구 제안의 재진입 게이트와 표출(§21) · 텍스트 선택 표면(§24) · IME 배치 경계(§25) · 페이지 설정 표면과 페이지 패널(§26) · element 선택 chrome(§27) · 순서 조정 표면(§28) · 색상 팔레트 최근 사용 색(§29) · 조합 구간 표지(§32). 다음은 별도 명세 영역입니다.

- **Domain Model 정적 구조**: 클래스 / 식별자 / 좌표 타입 / invariant — [Domain Model Spec](../domain-model/docunote-domain-model-spec.md)
- **LayoutEngine 동적 알고리즘**: layout 계산 / 자동 EphemeralPage 생성·소멸 / cascading reflow / 격상 atomicity / hit test / 캐싱 — [LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md)
- **RenderingPipeline 합성 알고리즘 명세**: PermanentPage.flow + EphemeralPage.flowRange 결합 렌더링 / overlays 를 합성 순서(겹침 층 → 층 안 리스트 순서)대로 그리는 절차 / EMU → pixel 변환 — [Renderer Spec](../renderer/docunote-renderer-spec.md)
- **`.dnote` schema 직렬화 형식 명세** — [.dnote 형식 Spec](../dnote/dnote-format-spec.md)
- **Document Management Module 명세**: DocumentRepository 구현 / atomic write / SHA-256 체크섬 — [Storage Spec](../storage/docunote-storage-spec.md)
- **Library Module 명세**: 다중 문서 관리 / 인덱스 / 썸네일 / 저장 실패 마커 · 복구 사이드카 저장소 — [Library Spec](../library/docunote-library-spec.md)
- **Navigation / Entry Module 명세**: ACTION_VIEW intent 처리 / Library ↔ Editor 라우팅 — [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) 앱 셸 부(§5 · §6)
- **포인터 입력 판정**: 제스처 상태 기계와 전이표 / hit 해상 순서 / 2-finger 승격 · 진행 조작 종료 · 취소 / tap 사슬 / 입력 모드와 진입 라우팅 / 엔진-어댑터 경계 계약 — [Gesture Spec](../gesture/docunote-gesture-spec.md). §24 의 판정 문장은 이 문서의 해당 절을 지목한다
- **테스트 전략 명세**: invariant 정적 검증 / EditorCommand 단위 테스트 / 격상 트리거 detection 테스트 / IME composing 시나리오 테스트
- **클립보드 / 드래그 앤 드롭** — 복사·붙여넣기는 §24.4 · §37 이 규정(수식 보존은 앱 붙여넣기 경로 한정 — 키보드 클립보드 기능은 평문), 드래그 앤 드롭은 미도입
- **비표준 IME 의 composing preview edge case 처리**
- **Editor 화면 조립**: 편집 진입 호스트 / 컴포지션 트리와 3단 레이아웃 / 상태 소유 / 명령 경로 / IME 배치 / 콘텐츠 캔버스 레이어 스택 / 뷰포트 변환 · 좌표 환산 소비 / 툴바 호스팅 / 표면 목록 — [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) Editor 화면 부(§9~§18). 조립 문서가 화면 행동 계약을 이 문서의 절로 위임하는 목록은 그 문서 §1.2 가 가진다([ADR-0148](../../Decisions/ADR-0148-UI조립Spec단일2부구성과화면행동계약의기능Spec귀속.md))

---

## 16. 참고 [위임]

### 16.1 관련 코드 위치 [계약]

| 모듈 | 경로 |
|------|------|
| Editor 인터페이스 | `app/src/main/java/com/starpiece/docunote/domain/editor/EditorEngine.kt` |
| Editor 구현체 (파사드 — 진입과 Undo 기록 · 명령 분기 · Undo 그룹 위임 · 재바인딩) | `app/src/main/java/com/starpiece/docunote/domain/editor/EditorEngineImpl.kt` |
| 편집 엔진 협력 객체 (텍스트 편집 · 선택 · 선택 대체 · 커서 이동 · 서식 · overlay · 페이지 구조 · Undo 이력) · 공용 단위(결과 조립 · 문서 복사 · 문단 Run 수술 · 흐름 범위 삭제 · 격상 커서 재사상 · 문서 가장자리 커서) · 명령 속성(`EditorCommand.traits()` — §10.2) | `app/src/main/java/com/starpiece/docunote/domain/editor/engine/` |
| EditorCommand sealed interface | `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt` |
| 블록 수식 문단 편집 (판정 · 넣는 자리 · 안의 입력 · 나누기 · 경계 병합 · 범위 접합 — §36) | `app/src/main/java/com/starpiece/docunote/domain/editor/engine/BlockFormulaParagraphs.kt` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/TextEditing.kt` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/FlowRangeDeletion.kt` · `app/src/main/java/com/starpiece/docunote/domain/document/model/Paragraph.kt` |
| 인라인 수식 편집 (넣기 · 교체 · 서식 · 크기 재조판 — §35) | `app/src/main/java/com/starpiece/docunote/domain/editor/engine/TextEditing.kt` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/ParagraphRunEdits.kt` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/Formatting.kt` · `app/src/main/java/com/starpiece/docunote/domain/editor/TextFormatPatch.kt` |
| Cursor 모델 | `app/src/main/java/com/starpiece/docunote/domain/editor/Cursor.kt` |
| Selection 모델 | `app/src/main/java/com/starpiece/docunote/domain/editor/Selection.kt` |
| EditorResult / ExecutionOutcome | `app/src/main/java/com/starpiece/docunote/domain/editor/EditorResult.kt` |
| RevealTarget / RevealArea (되돌림 대상 모델 — §10.4) | `app/src/main/java/com/starpiece/docunote/domain/editor/RevealTarget.kt` |
| RevealTargetScanner (복원 전후 identity diff — 되돌림 대상 산출) | `app/src/main/java/com/starpiece/docunote/domain/editor/RevealTargetScanner.kt` |
| RevealTextChangeRange (텍스트 되돌림 대상의 실제로 바뀐 문자 범위와 사라진 조각 산출 — §10.4) | `app/src/main/java/com/starpiece/docunote/domain/editor/RevealTextChangeRange.kt` |
| RevealRequest (되돌림 지점 노출 신호 채널 — 연속 번호 단발 요청) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/RevealRequest.kt` |
| TextFormatPatch | `app/src/main/java/com/starpiece/docunote/domain/editor/TextFormatPatch.kt` |
| TextFormatToggle (서식 토글 4종 → 단일 필드 패치 — §11.4.1) | `app/src/main/java/com/starpiece/docunote/domain/editor/TextFormatToggle.kt` |
| DocumentLookups (top-level extension SSoT) | `app/src/main/java/com/starpiece/docunote/domain/document/DocumentLookups.kt` |
| ImeTextDiff helper (suffix-stripping diff) | `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeTextDiff.kt` |
| ImeInputCoordinator (composing/commit buffer 소유, 기대 에코 억제 · 모델 관측 재동기 — §25) | `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeInputCoordinator.kt` |
| ImeBufferGuards (에코 · 건전성 판정, `judgeImeValue` 합성 — §25.2 · §25.3) | `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeBufferGuards.kt` |
| CursorPrecedingText (커서 직전 문단 지역 텍스트 질의 — §25.3) | `app/src/main/java/com/starpiece/docunote/domain/editor/CursorPrecedingText.kt` |
| EditorScreen (invisible BasicTextField + onValueChange dispatch + deriveFormattingViewState) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt` |
| UndoStack interface | `app/src/main/java/com/starpiece/docunote/domain/editor/UndoStack.kt` |
| DefaultUndoStack 구현체 · Undo 항목 수 상한 상수 | `app/src/main/java/com/starpiece/docunote/domain/editor/DefaultUndoStack.kt` · `app/src/main/java/com/starpiece/docunote/domain/editor/DefaultUndoStack.kt:UNDO_MAX_DEPTH` |
| EditorViewModel | `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt` |
| TextBoundaryResolver (단어·문장·문단 경계 산식 SSoT) | `app/src/main/java/com/starpiece/docunote/domain/editor/TextBoundaryResolver.kt` |
| SelectionFragment (선택 범위 → 흐름 조각 순수 함수) | `app/src/main/java/com/starpiece/docunote/domain/editor/SelectionFragment.kt` |
| FlowFragment · FlowFragmentCodec · FlowFragmentLayoutFill (흐름 조각 모델 · 앱 전용 표현 포트 · 붙여넣기 결과 채움) | `app/src/main/java/com/starpiece/docunote/domain/editor/fragment/` |
| SelectionOrdering (selection 문서 순서 정렬 SSoT) | `app/src/main/java/com/starpiece/docunote/domain/editor/SelectionOrdering.kt` |
| SelectionFormat (삽입 base 서식 · 선택 범위 서식 요약 산출 SSoT — §4.1.4 · §11.4.3) | `app/src/main/java/com/starpiece/docunote/domain/editor/SelectionFormat.kt` |
| PageTextSelection (전체 선택 범위 산식 · 선택 인지 기준점과 그 소유 페이지 SSoT) | `app/src/main/java/com/starpiece/docunote/domain/editor/PageTextSelection.kt` |
| FlowSegments (선택 범위의 흐름 구간 분해 SSoT — Editor·LayoutEngine 공용) | `app/src/main/java/com/starpiece/docunote/domain/document/FlowSegments.kt` |
| ClipboardTextNormalizer (클립보드 개행 정규화) | `app/src/main/java/com/starpiece/docunote/presentation/util/ClipboardTextNormalizer.kt` |
| TextContextMenuRequest / TextContextMenuController (텍스트 메뉴 신호 채널) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/text/` |
| SelectionLayer (선택 하이라이트 렌더) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/SelectionLayer.kt` |
| AnchoredContextMenuPopup (element·텍스트 메뉴 공용 Popup 골격) / AnchorPositionProvider (배치 산식) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/components/AnchoredContextMenuPopup.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/components/AnchorPositionProvider.kt` |
| TextContextMenu (텍스트 컨텍스트 메뉴 렌더) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/components/TextContextMenu.kt` |
| TextContextMenuAction (액션 모델) / TextContextMenuAnchor (anchor 산식) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/TextContextMenuAction.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/TextContextMenuAnchor.kt` |
| TextContextMenuActions (종류별 항목·활성 여부 산출) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/TextContextMenuActions.kt` |
| LassoSelectionController (올가미 묶음 선택 · 이동 · 삭제 · 진행 경로) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/LassoSelectionController.kt` |
| ElementClipboardController · ElementClipboard · ElementClipMarker (element 복사 · 붙여넣기 · 앱 수명 클립보드 · 표지 포트) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementClipboardController.kt` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementClipboard.kt` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementClipMarker.kt` |
| ElementEditActions (element 잘라내기 · 복사 · 붙여넣기 · 삭제의 화면 실행) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/ElementEditActions.kt` |
| BundleMenuAction · LassoContextMenus (묶음 메뉴 · 올가미 붙여넣기 메뉴) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/BundleMenuAction.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/components/LassoContextMenus.kt` |
| ShapeViewModel | `app/src/main/java/com/starpiece/docunote/application/viewmodel/ShapeViewModel.kt` |
| ElementTransformController | `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementTransformController.kt` |
| AutoSaveController (자동 저장 오케스트레이션 SSoT) | `app/src/main/java/com/starpiece/docunote/application/autosave/AutoSaveController.kt` |
| AutoSaveDeps (저장 재료 묶음) | `app/src/main/java/com/starpiece/docunote/application/autosave/AutoSaveDeps.kt` |
| SavingState (Idle / Saving / Error) | `app/src/main/java/com/starpiece/docunote/application/autosave/SavingState.kt` |
| SaveFailureStore (실패 사실 영속 기록 포트) | `app/src/main/java/com/starpiece/docunote/domain/library/repository/SaveFailureStore.kt` |
| MarkerFileSaveFailureStore (마커 파일 구현) | `app/src/main/java/com/starpiece/docunote/data/library/MarkerFileSaveFailureStore.kt` |
| AutoSaveEffect (Compose 생명주기 얇은 어댑터) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/AutoSaveEffect.kt` |
| SaveFailureSnackbarEffect (세션 내 실패 Snackbar seam — 표출 descriptor·억제 기준선 제어) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SaveFailureSnackbarEffect.kt` |
| SaveFailurePresentation (표출·억제 두 축의 순수 투영 함수) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SaveFailurePresentation.kt` |
| SaveFailureSnackbarHost (공유 host content — 상주 표출 렌더 소유) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SaveFailureSnackbarHost.kt` |
| FormattingViewState (HOME 툴바 서식 표시 상태 — 필드별 혼합, §11.4.1) | `app/src/main/java/com/starpiece/docunote/application/viewstate/FormattingViewState.kt` |
| RecoverySnapshotStore (복구 스냅샷 격리 보존 포트) | `app/src/main/java/com/starpiece/docunote/domain/library/repository/RecoverySnapshotStore.kt` |
| EditorViewModel.installRecoveredDocument (복구본 세션 주입 진입로) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt` |
| RecoveryProposalDialog (진입 전 필수 선택 modal) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/RecoveryProposalDialog.kt` |

### 16.2 관련 명세 [위임]

- [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) — Page / PermanentPage / EphemeralPage / TextFlow / FlowRange / Paragraph / Run / PageElement / 식별자 / invariant
- [LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md) — LayoutEngine 인터페이스 / Layout 계산 / 자동 EphemeralPage 생성·소멸 / Reflow / Promotion atomic transaction / Hit Test / 캐싱

## 17. 관련 ADR [위임]

| ADR | 제목 | 본 문서와의 관계 |
|---|---|---|
| [ADR-0019](../../Decisions/ADR-0019-프리셋의도채널의Presentation귀속.md) | 프리셋 의도 채널의 Presentation 귀속 (도메인 preset 필드 비영속) | §8.6 `ApplyPageSettings` 가 다루는 `PageSettings` 에 preset 필드가 없는 이유 — 페이지 크기/여백 프리셋 선택은 Presentation 상태로만 존재하고 도메인 명령에는 파생된 `pageSize`/`margins` 값만 실린다 |
| [ADR-0021](../../Decisions/ADR-0021-색상선택표면하이브리드형식.md) | 색상 선택 표면의 하이브리드 형식 (인라인 프리셋 + 팝업 전체 팔레트 + 임의 색 허용) | §18.9 색상 팔레트 팝업(스와치 그리드 + 임의 색 경로)의 결정 근거 — 색 표면을 트리거가 여는 팝업 팔레트로 두고 임의 색을 허용하는 형식이며, 팝업을 §29.1 최근 사용 색 행이 한 행으로 얹히는 평면 구성으로 둔다(최근 사용 색 자체의 결정 근거는 [ADR-0147](../../Decisions/ADR-0147-색상팔레트최근사용색의절닫힘기록과앱전역RGB목록.md)). 그 결정의 "팝업 안 임의 색 선택기" 는 [ADR-0109](../../Decisions/ADR-0109-소프트키보드하강의세션즉시종료와서식표면IME중립화.md) 가 부분 대체한다 |
| [ADR-0022](../../Decisions/ADR-0022-Editor기본focus재획득의편집형양보조건화.md) | Editor 기본 focus 재획득의 편집형 양보 조건화 | §18 전체(focus 계약 · 편집형 양보 claim · focus-aware 키 pass-through)의 결정 근거 — 기존 IME 기본 focus 소유자 체제(원장 미등재)를 대체가 아닌 부분 조정으로 좁힌다. 그 결정의 "양보 요청은 편집형 필드만 올린다" 에 색상 팔레트 모달 창의 컴포지션 수명 양보(§18.2)가 예외로 드는 부분은 [ADR-0153](../../Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회.md) 가, 수식 편집 패널 창의 같은 양보가 예외로 드는 부분은 [ADR-0289](../../Decisions/ADR-0289-수식편집패널은성공한조판마다문서에반영하고패널세션을되돌리기한단위로묶는다.md) 가 부분 대체한다 |
| [ADR-0024](../../Decisions/ADR-0024-gesture경로document신선도의provider승격.md) | gesture 경로 document 신선도의 provider 승격 | §9.4/§18.4 가 규정하는 페이지 전환(Page Up/Down·Ctrl+Home/End)이 `EditorCommand` dispatch 경로(§4의 명령 dispatch SSoT)를 우회하지 않고 뷰포트 전용으로 남는다는 관계의 근거 — provider 승격은 판정에 쓰이는 `Document` 의 신선도 규약일 뿐, 편집 명령 생성이나 그 단일 창구를 변경하지 않는다 |
| [ADR-0029](../../Decisions/ADR-0029-격상실패표면화및관측성정책.md) | 격상 실패의 사용자 표면화와 관측성 (Snackbar + invariantId 채록, 재시도 미도입) | 오버플로 자식 EphemeralPage 를 PermanentPage 로 격상하는 atomic 트랜잭션이 실패했을 때, 그 실패를 Editor 가 어떻게 표면화하는지의 결정 근거 — outcome 이 착지하는 단일 지점(`EditorViewModel.applyResult`)에서 근본 invariant ID 를 로그로 채록하고, Presentation 은 그 실패 하위 결과를 Snackbar 로 표시한다. 재시도 축은 도입하지 않는다 |
| [ADR-0031](../../Decisions/ADR-0031-커서식별자계약과소비시점재해석.md) | 커서 식별자 계약 — paragraphId 권위, 소비 시점 재해석 | §6.1(reflow 후 cursor 유지 — paragraphId 그대로, 표시 페이지는 소비 시점 산출)·§6.2(격상 후 splitMappings 재매핑)의 결정 근거, §5.2 overlay 귀속 폴백 사다리, §8.1.1 새 페이지 삽입 anchor 조회의 소비 정책 근거 — 페이지 정체가 필요한 소비자는 fail-loud 직접 조회 대신 paragraphId 기반 소비 시점 재해석을 경유하고 재해석 실패는 crash 가 아니라 강등 outcome 으로 처리한다. 페이지 단위 명령(§8.6.4 LAYOUT · §8.7.1 삭제)은 커서가 아니라 사이드바 하이라이트 페이지의 `PageId` 에서 대상을 얻으므로 paragraphId 재해석을 거치지 않는다([ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md)) — 대상 해상 실패를 crash 가 아니라 무시 · `NoOp` 으로 처리하는 강등 원칙은 그대로이고, 무효한 명령 인자 페이지의 재해석 · 폴백 귀속(4항) 중 파괴 명령인 삭제는 폴백하지 않는다(§8.7.1). cursor 자체에서 페이지 식별자가 완전히 소거된 필드 형태(2-tuple)는 [ADR-0037](../../Decisions/ADR-0037-커서페이지식별자소거와소비시점산출계약.md)의 보완 범위다 |
| [ADR-0032](../../Decisions/ADR-0032-페이지삭제의파괴적명령화와자식승계의미론.md) | 페이지 삭제의 파괴적 명령화와 자식 승계 의미론 | §8.7 전체(대상 해상 · D1 (a)~(d) 의미론 · 자식 승계 · 마지막 페이지 가드)와 §11.1 `EditorCommand.DeletePage`, §13.1.1 `DeletePageFailed` Snackbar 행의 결정 근거 — 신규 파괴적 `DeletePage` 명령 도입과 그 의미론(파괴 · 자식 승계 · 마지막 페이지 보호)을 규정한다. 병합과의 역할 분담 항은 [ADR-0035](../../Decisions/ADR-0035-페이지분할병합기능제외.md) 가 부분 대체했다 |
| [ADR-0033](../../Decisions/ADR-0033-분할overlay분배의분할선과좌표계규약.md) | 분할 overlay 분배의 분할선과 좌표계 규약 — Superseded by [ADR-0035](../../Decisions/ADR-0035-페이지분할병합기능제외.md) | §8.4 폐지 전 페이지 나누기가 엔진에 실어 보내던 인자의 의미 근거였다. 현행 본문에 적용 대상이 없다 |
| [ADR-0034](../../Decisions/ADR-0034-여백프리셋의도채널의owner전환재seed.md) | 여백 프리셋 의도 채널의 owner 페이지 전환 재-seed (ADR-0019 트리거 확장) | §11.2 `currentPageSettings` 가 대상 PermanentPage 를 따르게 되면서 여백 프리셋 명시 의도(`selectedMarginPreset`, Presentation 상태 — ADR-0019)가 owner 전환 시 대상 페이지 margins 로 재-seed 되는 근거 — 재-seed 트리거는 owner PageId 전환으로만 한정되고, 같은 페이지 안 값 변화(mm 편집·Undo)로는 발화하지 않는다. 트리거 기준 "커서 소유 PermanentPage" 는 선택이 있는 국면에서 [ADR-0135](../../Decisions/ADR-0135-선택중페이지단위비파괴명령의대상은선택시작점소유페이지.md) 가 부분 대체한다(기준 = 선택 시작점 소유 페이지, 구현 규칙은 유효). 트리거의 owner 출처는 [ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) 이후 사이드바 하이라이트 페이지의 소유 PermanentPage 다(부분 대체). |
| [ADR-0035](../../Decisions/ADR-0035-페이지분할병합기능제외.md) | 페이지 분할·병합 기능 제외 (도메인 계약 존치 + 정리 예약) | §8.4 · §8.5 · §26.2 를 폐지 문면으로 남긴 근거와 §11.2 파생 StateFlow 표에 `canMergeWithPreviousPage` 가 없는 이유 — 사용자 표면 제거 뒤 예약한 도메인 정리(편집 명령 · 실패 outcome · 엔진 계약 삭제)가 이행됐다. ADR-0032 Decision Outcome 5항(합치기·삭제 병존 서술)을 부분 대체한다 |
| [ADR-0036](../../Decisions/ADR-0036-페이지표시슬라이스단일생산자계약.md) | 페이지 표시 슬라이스 단일 생산자 계약 | §2.2 가 위임하는 `LayoutEngine.computePageTextSlice` 소비 계약(렌더/hit-test/caret·selection 공유 생산자)의 상위 근거 — Editor 자신은 line 산출을 직접 하지 않고 이 단일 생산자를 소비한다 |
| [ADR-0037](../../Decisions/ADR-0037-커서페이지식별자소거와소비시점산출계약.md) | 커서에서 페이지 식별자 소거 — 2-tuple 커서와 소비 시점 산출 계약 | §3.1 의 `Cursor` 2-tuple 정의, §5.2 의 `AddOverlay.Target` sealed 형식과 공급형 갈래(이 결정의 커서 표시 페이지 해상 갈래는 이미지 삽입 적용분을 [ADR-0165](../../Decisions/ADR-0165-이미지삽입의탭배치모드와누른페이지대상.md) 가 부분 대체한다 — `Target` 은 공급형 하나다), §5.3·§6.1·§6.2 의 cursor 유지/재매핑 정책의 결정 근거 — ADR-0031 을 보완(비역전)하며, 필드 제거는 ADR-0031 의 대안 A/B/C 밖의 제4안이다 |
| [ADR-0038](../../Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅.md) | 표시 경계의 자기정합 — 매체·로드 진입점의 재-layout 채택과 소비측 경계 스냅 | 본 ADR 이 규정한 범위는 외부 install 진입점 2 종화(`installDocument` + `adoptRelayout`)이며, dispatch 는 여전히 유일한 mutation 진입점이고 이 둘은 그 예외가 아니라 바깥 범주(외부 문서 설치)임을 §1.3·§11.2 가 함께 구별한다. 현행 진입점 열거는 `installRecoveredDocument` 를 포함한 3 종이며(§21.4), 그 열거의 정본은 §11.2 다 |
| [ADR-0039](../../Decisions/ADR-0039-레이아웃측정정준DPI의별도이슈분리.md) | 레이아웃 측정 정준 DPI 의 별도 이슈 분리 (기기·매체 무관 줄바꿈 결정론의 이연) — Superseded by [ADR-0123](../../Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리.md) | §11.2 가 명시하는 `adoptRelayout` 의 존재 이유(재생성 시 엔진 세대 통일 — 격자 발산 사유는 정준화로 소멸)와, 기기 간 줄바꿈 불일치를 범위 밖으로 남긴 한계의 근거 — 이연의 종료는 [ADR-0123](../../Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리.md) 이며, 정준화 뒤 재생성 재-layout 은 density 와 무관하게 같은 격자를 재산출하므로 `adoptRelayout` 은 [ADR-0038](../../Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅.md) 규정 1 의 재-layout 채택과 [ADR-0066](../../Decisions/ADR-0066-편집엔진LayoutEngine참조의재생성시재바인딩.md) 의 재바인딩이 소유하는 세대 통일 진입로로 존치한다 |
| [ADR-0041](../../Decisions/ADR-0041-빈문단문자서식carrier불변식.md) | 빈 문단 문자 서식 carrier Run 불변식 (엔진의 문단 생성·소거 경로 전량 승계) | §20 전체(carrier 불변식·승계 기준·시드 지점·정리 규칙)와 §11.4.2 의 default 낙하 재정의의 결정 근거 |
| [ADR-0042](../../Decisions/ADR-0042-서식토글의도의Enter생존.md) | 서식 토글 의도(pendingFormat)의 Enter 생존 (문맥 이탈 해제는 유지) | §4.3.3.3 해제 조건 표에서 `InsertParagraphBreak` 이 빠지고 보존 문면으로 대체된 근거 |
| [ADR-0043](../../Decisions/ADR-0043-저장실패스냅샷보존의커버경계.md) | 저장 실패 스냅샷 보존의 커버 경계 (실패 트리거 전용 기록·킬/크래시 창 수용·미저장 성공은 관측만) | §21.1 기록 트리거의 단일성과 §21.7 커버 한계 4 종의 결정 근거 |
| [ADR-0045](../../Decisions/ADR-0045-복구실행의편집세션주입의미론.md) | 복구 실행의 편집 세션 주입 의미론 (clean 마킹 우회·제시 전 세대 대조 전제) | §21.4 의 `installRecoveredDocument`(markInstalled 미호출 → dirty 유지)와 진입 전 게이트 구조의 결정 근거 |
| [ADR-0046](../../Decisions/ADR-0046-복구스냅샷수명정책.md) | 복구 스냅샷의 수명 정책 (보존 기한 없음·항목당 1 세대·진입 전 필수 선택) | §21.5 수명 규칙과 §21.4 필수 선택 modal(`dismissOnBackPress`/`dismissOnClickOutside` = false)의 결정 근거 |
| [ADR-0048](../../Decisions/ADR-0048-사용자개시1회수동저장액션도입.md) | 사용자 개시 1 회 수동 저장 액션의 도입 (자동 재시도 루프는 여전히 미도입) | §21.6 ② Snackbar action "지금 저장"(`flushNow()` 재사용)의 결정 근거 — ADR-0029 의 재시도 미도입 경계를 좁히지 않는다 |
| [ADR-0049](../../Decisions/ADR-0049-복구사이드카전용디렉토리와백업제외.md) | 복구 사이드카의 전용 디렉토리 배치와 백업 제외 (복구 스냅샷은 기기 간 이동하지 않는다) | §21.5 가 포트 구현에 위임하는 사이드카 배치·수명의 저장 위치 결정 근거 — 전용 하위 디렉토리 격리가 백업 제외 규칙의 표현 가능 여부를 가른다 |
| [ADR-0050](../../Decisions/ADR-0050-사용자개시저장의장수명scope실행계약.md) | 사용자 개시 저장의 장수명 scope 실행 계약 (사용자 의사가 확인된 저장은 시작되면 완주한다) | §21.6 ② 의 `onManualSave` 실행 컨텍스트(`applicationScope`, 표출 effect 의 취소·composition 폐기에 면역)의 결정 근거 — ADR-0048 의 보완이며 supersede 가 아니다(신규 저장 진입점을 늘리지 않고 기존 `flushNow()` 의 호출 컨텍스트만 옮긴다) |
| [ADR-0051](../../Decisions/ADR-0051-테스트가요구하는프로덕션seam허용원칙.md) | 테스트가 요구하는 프로덕션 seam 의 허용 원칙 (존재를 재는 소스 게이트는 실행 의미에 눈이 멀다) | §21.6 ② 의 표출 로직이 `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt` 내부 private composable 이 아니라 별도 파일의 internal seam(`SaveFailureSnackbarEffect`)으로 분리된 이유의 결정 근거 — 실행 하네스가 취소 재현을 위해 그 가시성을 요구했다 |
| [ADR-0052](../../Decisions/ADR-0052-저장경로의취소면역구간.md) | 저장 경로의 취소 면역 구간 (성공 소거 사슬 · 실패 기록에서 확정 재전이까지) | §21.3 3-4 항의 `withContext(NonCancellable)` 구간과 그것이 세우는 **불변식 I-8**(§12.1 등재 · §21.3 정의), §21.5 "저장 성공" 행의 소거 취소 면역, §12.3 해소 문단의 결정 근거 — 컨트롤러 전역의 `CancellationException` rethrow 정책에 이 구간을 명시 예외로 낸 이유와 그 예외 2 종의 범위를 소유한다. 그 Decision Outcome 의 "취소된 시도는 저장하지 않았다" 는 문서 저장소가 취소를 그대로 넘겨(Storage Spec INV-ST11) §12.3 의 rethrow 갈래로 성립한다 |
| [ADR-0053](../../Decisions/ADR-0053-표출정체성과억제해제정체성의분리계약.md) | 표출 정체성과 억제 해제 정체성의 분리 계약 (저장 실패 Snackbar) | §21.3.1 의 `failedVersion` 축 신설과 §21.6 ②의 dismiss 재무장(억제 해제 정체성이 표출 정체성과 분리된 별도 축임) 및 §22 "억제 해제 identity" 용어의 결정 근거 — 표출 정체성(안정 상주)과 dismiss 억제 해제(dismiss 후 재무장)가 값이 다른 별도 축이라는 계약을 세운다. Decision Outcome 3항의 캡처 시점 축은 [ADR-0057](../../Decisions/ADR-0057-억제기준선의표출기간추적.md) 가 부분 대체한다(두 정체성 축의 분리·판별자 축·재무장 기구는 무역전) |
| [ADR-0054](../../Decisions/ADR-0054-저장실패재시도표면의이중화AppBar팝업중개.md) | 저장 실패 재시도 표면의 이중화 — AppBar Error 팝업 중개 (ADR-0048 보완) | §21.6 ②의 "저장 개시 표면 — 둘"(Snackbar action + AppBar Error 팝업)과 §21.3.1·§12.3 의 AppBar 아이콘·팝업·상세 다이얼로그 서술의 결정 근거 — ADR-0048 의 "표출 위치 = Snackbar 액션" 확정 문면을 두 표면으로 확장하는 보완이며 supersede 가 아니다. 상세 다이얼로그의 문면 규정(1)은 ADR-0189 가 부분 대체했다(분류 문면 + 진단 코드) |
| [ADR-0055](../../Decisions/ADR-0055-Activity구성변경처리정책과잔여재생성경로보장범위.md) | Activity 구성 변경 처리 정책 — HW 키보드 축 자체 처리와 잔여 재생성 경로의 보장 범위 | §11.2 의 `installDocument` 멱등 가드와 `adoptRelayout` 진입로가 대응하는 "Activity 재생성" 을 어느 구성 변경 축에서 발생시킬지, 그리고 발생한 재생성에서 무엇을 보장하고 무엇을 리셋되는 성질로 수용할지를 함께 정한 결정 — 하드웨어 키보드 연결/해제 축을 Activity 자체 처리로 옮기고, 잔여 경로의 보장 범위를 ViewModel 보유 상태와 `rememberSaveable` 상태·백스택으로 한정하며, composition 이탈 시 열린 composing Undo group(§10.2.3) 의 종결을 그 보장에 포함시킨다. 뷰포트·조합 버퍼의 시각 상태 등은 그 경로에서 리셋되는 수용된 성질로 남긴다 — 이 중 뷰포트 위치 항은 [ADR-0155](../../Decisions/ADR-0155-잔여재생성경로뷰포트위치의재열기영속경로복원.md) 가 부분 대체해, 위치는 재열기와 같은 영속 뷰포트 앵커로 초기 배치에서 복원된다(배율은 진입 맞춤으로 리셋) |
| [ADR-0056](../../Decisions/ADR-0056-저장실패Snackbar의상주표출계약.md) | 저장 실패 Snackbar 의 상주 표출 계약 (action 은 continuation 을 재개하지 않는다) | §21.6 ②의 "표출 구조"·"상주 표출"·action 부착 조건과 §22 "상주 표출" 용어의 결정 근거 — 표출 descriptor(seam)·공유 host content(렌더)·투영 값 교체(재시도 결과 반영) 3자 분담으로 재시도·동일 확정값에서의 재생성을 없앤다. 문면·action 가용성이 바뀌는 교체와 dismiss 후 재무장 재표출에는 등장 창이 계약상 남는다 |
| [ADR-0057](../../Decisions/ADR-0057-억제기준선의표출기간추적.md) | 억제 기준선의 표출 기간 추적 (ADR-0053 3항 캡처 시점 부분 대체) | §21.6 ②의 dismiss 억제 기준선 서술(표출 개시 캡처 + 표출 기간 중 전진)과 §22 "억제 해제 identity" 용어 갱신의 결정 근거 — dismiss 는 그때까지 통지된 편집분 전부를 억제하고 그 뒤 새 편집분의 확정 실패에서만 재무장한다(D22) |
| [ADR-0061](../../Decisions/ADR-0061-시각라인이웃해상의LayoutEngine소유.md) | 시각 라인 이웃 해상의 LayoutEngine 소유 — 복합 질의 계약과 wrap 경계 caret 상한 | §2.2 가 호출하는 `LayoutEngine.locateVisualLine`/`resolveVerticalNeighbor` 신설과, §23 전체(시각 라인 이동·wrap 경계 caret 상한 `I-EE8`·경계 정책)가 그 질의를 소비하는 근거 — 시각 라인 식별·이웃 열거·X↔offset 역매핑은 Layout 이 소유하고 Editor 는 line/Y 를 직접 산출하지 않는다(ADR-0036 정합) |
| [ADR-0062](../../Decisions/ADR-0062-목표X의Application보유와도메인표면왕복.md) | 목표 X(goal X)의 Application 보유와 도메인 표면 왕복 | §11.1 `CursorTarget.Direction.goalXInContent` · §13.1 `EditorResult.goalXInContent` · §11.2 `EditorViewModel.verticalGoal` 슬롯과 dispatch Phase 2/5 결선의 결정 근거 — 무효화는 명령 표가 아니라 (Document 인스턴스, Cursor 값) 쌍 결합(`I-EE3`, §23.2)이다 |
| [ADR-0063](../../Decisions/ADR-0063-커서방향이동의PermanentPage흐름횡단.md) | 커서 방향 이동의 PermanentPage 흐름 횡단 — Up/Down·Left/Right 대칭 | §23.3 이 규정하는 비변이 커서 이동의 흐름 경계 횡단 정책(Up/Down 은 `resolveVerticalNeighbor` 내부 횡단, Left/Right 는 `Document.findPreviousPermanentPage`/`findNextPermanentPage` 반복 적용)의 결정 근거 — I-FP5(reflow 격리·Backspace 병합 차단)는 변이 명령 전용이며 비변이 이동을 제약하지 않는다는 해석을 확정한다. Consequences 마지막 항(변이 명령은 흐름 경계에서 멈춘다는 비대칭)은 선택 범위 편집에 한해 [ADR-0134](../../Decisions/ADR-0134-흐름횡단텍스트선택의개방과범위편집의흐름별구간처리.md) 가 부분 대체한다 |
| [ADR-0064](../../Decisions/ADR-0064-시각라인이웃산출커서의표시페이지정합보정.md) | 시각 라인 이웃 산출 커서의 표시 페이지 정합 — 후보 라인 안 귀속 구간 보정 | §23.3 의 산출 커서 정합 문단이 LayoutEngine 내부 보정에 기대는 근거 — Editor 는 표시 페이지 재확인을 하지 않는다 |
| [ADR-0066](../../Decisions/ADR-0066-편집엔진LayoutEngine참조의재생성시재바인딩.md) | 편집 엔진 LayoutEngine 참조의 재생성 시 재바인딩 — 편집·질의·렌더 세대 통일 | §13.1 `EditorEngine.rebindLayoutEngine` 신설과 §11.2 `adoptRelayout(document, layoutEngine)` 의 재바인딩 → 설치 순서 고정의 결정 근거 — 재생성 뒤 편집·질의·렌더가 같은 `LayoutEngine` 세대를 공유하도록 협력자 참조를 재바인딩하며, §1.3 의 dispatch 관문 바깥 범주(외부 install 축)가 Document 뿐 아니라 그 문서를 각인한 LayoutEngine 참조까지 아우르게 넓힌다 |
| [ADR-0068](../../Decisions/ADR-0068-텍스트선택표면의자체ComposePopup채택.md) | 텍스트 선택 표면의 자체 Compose Popup 채택 — 플랫폼 ActionMode·텍스트 툴바 배제와 메뉴 골격 공용화 | §24.4 의 메뉴 표면이 플랫폼 텍스트 툴바가 아니라 자체 Compose `Popup` 인 근거이자, 그 Popup 골격(`AnchoredContextMenuPopup`)과 배치 3분할을 선택 element 메뉴와 공유하도록 공용화한 근거 — Editor 가 글자를 직접 그려 플랫폼 선택 도구가 붙지 않는다는 구조에서 나온다 |
| [ADR-0069](../../Decisions/ADR-0069-영길이단어범위의커서배치와붙여넣기전용메뉴.md) | 영-길이 단어 범위의 커서 배치와 붙여넣기 전용 메뉴 — 빈 곳 길게 누르기의 처분 | §24.1 결과 3갈래 중 `WordAbsentCaretPlaced` 갈래와 §24.4 의 `Caret` 종류 항목 구성의 근거 — 단어가 없는 지점에서 커서만 놓고 침묵하는 대신 붙여넣기 메뉴를 띄우기로 한 선택이 명령 결과 어휘·신호 2종·anchor 공급원 2종으로 번진다. 본문 영역 안 빗나감의 가로 좌표 보존은 승계된 해상 한계다. 채택안 C 의 `Caret` 메뉴 항목 집합은 [ADR-0088](../../Decisions/ADR-0088-전체선택범위의표시페이지단위한정.md) 이 부분 대체한다(커서 배치·삽입 지점 메뉴 표출 자체는 유효) |
| [ADR-0070](../../Decisions/ADR-0070-선택하이라이트렌더의전용레이어귀속과화면엔진세대결속.md) | 선택 하이라이트 렌더의 전용 레이어 귀속과 화면 엔진 세대 결속 — 렌더 파이프라인 편입 배제 | §24.3 전체(전용 레이어 귀속 · 화면 `LayoutEngine` 인스턴스 질의 · Z 슬롯 · `TextInput` 결합)와 §24.4 의 동일 엔진 인스턴스 불변식의 근거 — 파이프라인 편입은 PDF·썸네일 매체까지 하이라이트를 번지게 하고, ViewModel 보유 엔진으로의 질의는 재생성 세션에서 글자·caret 과 다른 줄바꿈 격자를 낳는다 |
| [ADR-0073](../../Decisions/ADR-0073-단어경계산식의플랫폼BreakIterator위임재등재.md) | 단어 경계 산식의 플랫폼 BreakIterator 위임 — 직전 세그먼트 fallback 구제 경로 정정 재등재 | §24.1 의 `TextBoundaryResolver` 가 단어 경계를 자체 구현하지 않고 `java.text.BreakIterator.getWordInstance` 에 위임하는 근거이자, 4 항 직전 세그먼트 fallback 이 구제하는 상황(단어 뒤 공백·구두점 세그먼트 위 long-press — 지점→offset 역매핑이 floor 산식이므로 offset 은 그 세그먼트 시작에 놓인다)의 근거 — 제품의 결정론적 시각 일관성 규범이 렌더축만 규정하고 분절축을 규정한 적이 없다는 사실 위에서, `Locale.ROOT` 고정으로 줄이되 없애지는 못하는 구현 간 편차를 수용한다. 선택 범위는 영속 상태가 아니므로 `.dnote` 결과를 바꾸지 않는다. 문장·문단 단위(§24.10)의 확장은 [ADR-0116](../../Decisions/ADR-0116-더블탭트리플탭텍스트단위선택escalation과단일tap즉시배치재판정.md) 이 소유한다 |
| [ADR-0074](../../Decisions/ADR-0074-텍스트클립보드host결선의CompositionLocalseam채택.md) | 텍스트 클립보드 host 결선의 CompositionLocal seam 채택 — 구체 Activity 의존 제거와 미제공 시 fail-fast 기본값 | §24.4 의 액션 실동작(복사·붙여넣기)과 붙여넣기 활성 술어가 화면에서 `TextClipboardHost` 계약으로 라우팅되는 근거 — 화면 조립이 구체 Activity 타입을 알지 않고, `EditorScreenHost` 를 호스팅하는 모든 지점이 구현 provide 의무를 지며 미제공은 composition 시점에 즉시 실패한다 |
| [ADR-0077](../../Decisions/ADR-0077-텍스트컨텍스트메뉴의선택결속생명주기.md) | 텍스트 컨텍스트 메뉴의 선택 결속 생명주기 — 메뉴 없이 하이라이트만 남는 상태의 폐지 | §24.4 신호 파생 규칙(비-collapsed selection ⇒ `Selection`, 수명이 selection 수명과 같음)과 §24.5 소거 트리거 표 전체의 결정 근거 — 메뉴 수명을 선택 수명에 결속시켜 "선택 하이라이트는 보이는데 메뉴가 없는" 상태의 생산자(선택 보존 명령 · 팝업 자체 dismiss)를 트리거 단위에서 없애고, 소거 권한을 표면이 아니라 앱 상태(`collapseSelectionIfActive`)로 모은다. 선택 element 메뉴가 신호만 지우고 선택·핸들을 남기는 비대칭은 핸들이 조작 표면이라는 차이로 유지된다. [ADR-0069](../../Decisions/ADR-0069-영길이단어범위의커서배치와붙여넣기전용메뉴.md) Decision Outcome 1 항(메뉴 종류를 명령 실행 결과만으로 정한다)의 부분 대체이며, `Caret` 갈래는 정의상 collapsed 위에 서므로 파생 축에 태우지 않고 1 회성 채널로 남긴다 |
| [ADR-0078](../../Decisions/ADR-0078-컨텍스트메뉴Popup의nonfocusable전역규약.md) | 컨텍스트 메뉴 Popup 의 non-focusable 전역 규약 — 별도 window 표면은 focus 를 갖지 않는다 | §18.7 의 결정 근거이자 §24.4 Popup 속성 계약의 근거 — 공용 메뉴 골격 1 벌을 텍스트·element 양 경로에서 focus 없는 창으로 고정해 IME 타깃·키 배달 대상이 편집 화면 window 밖으로 옮겨가지 않게 하고(§18.3 불변식 보전), 호출부가 고를 수 있는 축은 밖 tap 자기 소거 여부 하나로 좁힌다. 그 결정이 앱 전역 원칙으로 적은 "별도 창은 focus 를 갖지 않는다" 에 색상 팔레트 모달 창(§18.7 · §18.9)이 명시 예외가 되는 부분은 [ADR-0153](../../Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회.md) 가, 수식 편집 패널 창(§18.7 · §35.7)이 명시 예외가 되는 부분은 [ADR-0289](../../Decisions/ADR-0289-수식편집패널은성공한조판마다문서에반영하고패널세션을되돌리기한단위로묶는다.md) 가 부분 대체한다 |
| [ADR-0080](../../Decisions/ADR-0080-텍스트선택수명의맥락이탈트리거확장.md) | 텍스트 선택 수명의 맥락 이탈 트리거 확장 — 되돌리기 collapse · 잉크 스트로크 시작 · 앱 전환 | §10.3 의 Undo / Redo 반환 selection 규칙(`snapshot.cursor` 에서 collapsed)과 §8.7.6 복원 문면, §24.4 신호 파생 문단의 되돌리기 서술, §24.5 소거 트리거 표의 잉크 스트로크 시작 · 앱 전환 두 행과 명시 트리거 열거 9 종의 결정 근거 — 선택 수명을 편집 맥락에 결속시켜, 사용자가 지우지 않은 표시물이 되돌리기로 되살아나거나 획 긋기 · 앱 복귀를 가로질러 살아남는 상태를 없앤다. 손글씨 갈래 첫 down 직후의 소거 호출이 판정을 액션 어휘로만 내리는 원칙의 명시된 예외인 근거이기도 하다. [ADR-0077](../../Decisions/ADR-0077-텍스트컨텍스트메뉴의선택결속생명주기.md) Decision Outcome 4 항(소거 트리거 열거) · 5 항(되돌리기 재표출)의 부분 대체다 |
| [ADR-0081](../../Decisions/ADR-0081-element선택중본문longpress의해제후단어선택.md) | 요소 선택 중 본문 길게 누르기의 해제 후 단어 선택 — 차단 규칙 철회와 제스처 엔진의 두 액션 방출 | §24.1 의 element 선택 중 본문 long-press 라우팅 전제(엔진이 element 선택 해제와 텍스트 처분을 이 순서로 산출하고 실행층은 재판정 없이 실행)와, §24.5 element 메뉴 신호 성립 행이 그 경로를 자기 트리거로 삼지 않는 근거 — 같은 지점의 tap 은 해제하는데 long-press 만 무동작이던 비대칭을 없애며, 판정을 순수 엔진에 두기 위해 히트 어휘와 액션 어휘를 각각 한 변이씩 늘린다. 선택이 없는 element 는 메뉴 신호를 가질 수 없다는 불변식의 소유자를 해제 지점 하나로 모은 것도 이 결정이다 |
| [ADR-0082](../../Decisions/ADR-0082-IME배치경계안의앱버퍼변이결과불신뢰.md) | IME 배치 경계 안의 앱 버퍼 변이 결과 불신뢰 — 기대 에코 억제와 Enter 라우팅 유지 | §25.1(배치 경계 기제)·§25.2(기대 에코 억제 규약, `I-EE4`)·§25.5(앱 발 재시작과 known limitation, `I-EE6`)의 결정 근거 — 조합 중 Enter 가 만드는 IME 배치 flush 잔존값을 앱 발 finalize/reset 프로그래밍적 대입과 구분해 흡수하며, Enter 는 Handle 집합에 남긴다 — 선행 라우팅 계약(하드웨어·소프트 키 직접 처리)을 역전하지 않는다 |
| [ADR-0083](../../Decisions/ADR-0083-IME버퍼정합의coordinator모델관측재동기.md) | IME 버퍼 정합의 소유 — 모델 관측형 재동기와 순수 건전성 술어, 명령 dispatch SSoT 비승격 | §25.3(버퍼↔모델 정합 — 관측 공급자·기대 상태·재기준선·건전성 술어·tail 정합 재동기, `I-EE5`)의 결정 근거 — 명령 dispatch SSoT(ADR-0012)의 경계를 명시하며 그것을 대체하지 않는다. Decision Outcome 중 "문단 경계 횡단" 1항은 [ADR-0092](../../Decisions/ADR-0092-재동기트리거의버퍼모델tail정합정밀화.md) 가 부분 대체한다(그 외 항은 유효) |
| [ADR-0084](../../Decisions/ADR-0084-IME통로필드의EditorInfo계약유지.md) | IME 통로 필드의 EditorInfo 계약 유지 — 여러 줄 + 엔터 액션 없음 + 액션 미지정, 액션 채널 비결선 | §25.4(IME 통로 필드의 EditorInfo 계약 — MULTI_LINE ∧ NO_ENTER_ACTION ∧ action UNSPECIFIED, 액션 채널 비결선)의 결정 근거 |
| [ADR-0085](../../Decisions/ADR-0085-기대상태불일치의제거동반한정거부.md) | IME 값 거부 조건의 제거 동반 한정 — 기대 상태 불일치 단독은 거부 사유가 아니다 | §25.3 의 건전성 술어 규칙 ④(`OUT_OF_BAND_REMOVAL` 은 제거 동반 시에만 성립, 순수 삽입은 기대 불일치와 무관하게 통과)의 결정 근거 — 문서 세대 표식의 텍스트 무관 전진이 정상 조작마다 첫 자모를 유실시키는 것을 막는다 |
| [ADR-0086](../../Decisions/ADR-0086-선택대체semantics의도메인단일transaction.md) | 선택 대체 semantics 의 도메인 단일 transaction — dispatch 레벨 공통 프롤로그와 IME buffer 불변식 | §4.1.4·§4.2.4(선택 대체 프롤로그와 `DeleteSelection`)·§24.7(`I-EE7`)의 결정 근거 — 대체 semantics 를 화면 어댑터의 2-dispatch 합성이 아니라 실행 관문 프롤로그(도메인 단일 transaction)에 두어 되돌리기 1단위·재귀 삽입 경로 무재발화·IME buffer 불변식을 함께 확보한다. Decision Outcome 2항 뒤 절("되돌리기 사슬이 대체 지점에서 끊긴다")의 후방 반쪽은 [ADR-0094](../../Decisions/ADR-0094-선택대체뒤되돌리기사슬의후방흡수허용.md) 가, "강등" 항의 "서로 다른 페이지 흐름에 걸쳐 있으면" 조건은 [ADR-0134](../../Decisions/ADR-0134-흐름횡단텍스트선택의개방과범위편집의흐름별구간처리.md) 가 부분 대체한다(그 외 항은 유효) |
| [ADR-0087](../../Decisions/ADR-0087-키보드선택확장결선과목표X주입대상확장.md) | 키보드 선택 확장 결선과 목표 X 주입 대상의 확장 — Shift+방향키가 만드는 두 번째 선택 생산자 | §9.4 Shift+화살표 행·§23.6(결선과 goal X 주입)의 결정 근거 — `resolveBareKeyRoute` 가 Shift 눌림을 인자로 받아 `ExtendSelection` 을 dispatch 하고, 목표 X 주입 대상을 `MoveCursor` 에서 수직 `ExtendSelection` 까지 넓힌다(슬롯 형상·무효화 조건은 무변경). "전체 선택은 범위 밖" 1항은 [ADR-0088](../../Decisions/ADR-0088-전체선택범위의표시페이지단위한정.md) 이, "clamp 된 결과에는 목표 X 를 싣지 않는다" 항은 [ADR-0134](../../Decisions/ADR-0134-흐름횡단텍스트선택의개방과범위편집의흐름별구간처리.md) 가 부분 대체한다 |
| [ADR-0088](../../Decisions/ADR-0088-전체선택범위의표시페이지단위한정.md) | 전체 선택의 범위 — 커서 표시 페이지(시각 페이지) 단위 한정과 텍스트 메뉴 편입 | §24.8(`SelectPageText`)·§9.4 Ctrl+A 행·§24.4 항목 표(전체 선택 편입)의 결정 근거 — 전체 선택의 대상을 문서 전체·흐름 전체가 아니라 **현재 시각 페이지**로 한정한다(사용자가 인지하는 유일한 단위). 대상 페이지 권위는 편집 엔진 내부의 선택 인지 표시 페이지 합성(`SelectionEditing.resolveDisplayPageId` — 해상 자체는 `LayoutEngine.resolveCaretPosition`), 인자 없는 단일 명령, 끝점은 문단 break 제외 정규형. Consequences 의 커서 소비자 수용 항("커서를 대상으로 삼는 다른 기능이 다음 장을 가리킨다")은 [ADR-0093](../../Decisions/ADR-0093-파괴적페이지명령대상권위의선택인지표시페이지통일.md) 가 부분 대체한다. 결정 C 의 "현재 시각 페이지 한 장" 범위와 2항 대상 해상 · 6항 흐름 횡단 유보 · Consequences 셋째 (−) 항 첫 문장은 선택이 텍스트를 두 장 이상에 걸친 국면에 한해 [ADR-0136](../../Decisions/ADR-0136-전체선택의걸친시각페이지전구간확장.md) 이 부분 대체한다(시각 페이지 단위라는 본지와 그 외 Decision Outcome 항은 유효) |
| [ADR-0089](../../Decisions/ADR-0089-페이지방향의실효치수저장모델채택.md) | 페이지 방향의 실효 치수 저장 모델 채택 — 방향 필드 폐지와 파생 술어 강등 | §8.6 이 갱신하는 `PageSettings` 에 방향 축이 없고 페이지 크기 하나가 실효 치수로 남는 근거이자, §26.3 의 방향 파생·전치 토글 의미론의 결정 근거 — 방향은 저장 필드가 아니라 치수 대소에서 파생되며, 크기를 바꾸는 모든 경로가 여백 clamp 를 동반한 단일 관문을 지난다 |
| [ADR-0090](../../Decisions/ADR-0090-페이지별상이레이아웃공식화와좌측정렬X원점공유.md) | 페이지별 상이 레이아웃의 공식 승인과 좌측 정렬·X 원점 공유 규약 | §26.1 의 승계 처분과 §26.6 페이지 패널 한계가 "페이지마다 설정이 다를 수 있다" 를 전제로 서술되는 근거 — 배치 규약 자체(상하 배열의 세로 누적·최대 폭 캔버스·초기 맞춤 기준 — 좌우 배열은 그 거울, [ADR-0200](../../Decisions/ADR-0200-페이지배열축의선택과영속과전환.md))의 정본은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §21 이며 본 문서는 승계 축만 소유한다. 적용 형태 3항의 가로 배치 문장은 [ADR-0145](../../Decisions/ADR-0145-폭이다른페이지의가로중심축정렬과페이지원점2D단일권위.md) 가 문서 최대 폭 중심축 정렬로 부분 대체한다. 적용 형태 1항의 대상 정의 "커서가 놓인 사용자 생성 페이지" 는 선택이 있는 국면에서 [ADR-0135](../../Decisions/ADR-0135-선택중페이지단위비파괴명령의대상은선택시작점소유페이지.md) 가 부분 대체한다(§8.6.4). 적용 형태 1항의 대상 정의("커서가 놓인 사용자 생성 페이지")는 [ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) 이 사이드바 하이라이트 페이지의 소유 PermanentPage 로 부분 대체한다. |
| [ADR-0091](../../Decisions/ADR-0091-임의페이지치수입력UI노출과용지의도채널수명.md) | 임의 페이지 치수 입력 UI 노출 — 용지 사용자 정의 항목 열거와 의도 채널 수명 분리 | §26.4 전체(사용자 정의 항목 노출 · 폭·높이 2 필드 · 명시 의도 채널의 일회성 수명 · 입력 범위의 집행 경계)와 §26.3 의 방향 컨트롤 표출 조건의 결정 근거 — 여백 프리셋 의도 채널([ADR-0019](../../Decisions/ADR-0019-프리셋의도채널의Presentation귀속.md)·[ADR-0034](../../Decisions/ADR-0034-여백프리셋의도채널의owner전환재seed.md))과 소유 위치·수명이 갈리는 이유를 소유한다. Decision Outcome 5항의 범위 유도 근거는 [ADR-0101](../../Decisions/ADR-0101-용지치수와여백의제품실용범위채택.md) 이 부분 대체한다(집행 경계 원칙은 유효). 6항의 재판정 기준 "커서가 다른 페이지로 옮겨가면" 은 선택이 있는 국면에서 [ADR-0135](../../Decisions/ADR-0135-선택중페이지단위비파괴명령의대상은선택시작점소유페이지.md) 가 부분 대체한다(기준 = LAYOUT 대상 페이지의 전환, §26.4). 6항의 재판정 기준("커서가 다른 페이지로 옮겨가면")은 [ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) 이 하이라이트 owner 전환으로 부분 대체한다. |
| [ADR-0092](../../Decisions/ADR-0092-재동기트리거의버퍼모델tail정합정밀화.md) | 재동기 트리거의 버퍼↔모델 tail 정합 정밀화 — 문단 경계 횡단 판정의 대체 | §25.2(재동기 무장 원천)·§25.3(버퍼↔모델 tail 정합 재동기, `I-EE5`)·§22(재동기 용어)의 결정 근거 — 재동기 트리거를 "자기 dispatch 가 문단 경계를 넘었는가" 에서 "자기 dispatch 뒤 모델 커서 직전 텍스트가 버퍼(창 정규화)의 접미가 아니게 됐는가" 로 전면 치환한다. 페이지 전체 대체 뒤 첫 조합이 불필요하게 끊기던 결함과 같은 문단 안 stale 이 새지 않던 결함을 한 규칙으로 함께 덮는다 |
| [ADR-0093](../../Decisions/ADR-0093-파괴적페이지명령대상권위의선택인지표시페이지통일.md) | 파괴적 페이지 명령의 대상 권위 — 선택 인지 표시 페이지로의 통일 | §8.7 도입·§8.7.1(대상 해상)·§8.7.7(삭제 확인 게이트)·§11.2(삭제 게이팅 — 현행 `deletePageTarget`)의 결정 근거 — 페이지 삭제와 그 확인 게이팅의 대상 권위를 커서에서 **선택 인지 표시 페이지**(편집 엔진 내부 합성 `SelectionEditing.resolveDisplayPageId` — collapsed 면 커서, 아니면 선택 시작점)로 통일한다. 전체 선택 뒤 페이지 삭제가 선택한 장이 아니라 커서가 놓인 다음 장을 지우던 어긋남을 없앤다. Consequences 의 접힘 뒤 경계 잔류 수용 항은 [ADR-0097](../../Decisions/ADR-0097-선택소거착지의Document순서시작점규약.md) 가 부분 대체한다. 같은 기준점을 비파괴 페이지 명령(LAYOUT·새 페이지 삽입)으로 넓히는 확장은 [ADR-0135](../../Decisions/ADR-0135-선택중페이지단위비파괴명령의대상은선택시작점소유페이지.md) 가 소유하고, 셋째 항 중 전체 선택 범위 산출이 선택 인지 표시 장 질의를 부르는 부분은 선택이 두 장 이상에 걸친 국면에서 [ADR-0136](../../Decisions/ADR-0136-전체선택의걸친시각페이지전구간확장.md) 이 부분 대체한다. 삭제 실행 · 확인 게이팅의 대상 권위와 "엔진 질의 하나가 소유" 중 삭제 · 게이팅 부분은 [ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) 이 사이드바 하이라이트 페이지로 부분 대체한다(전체 선택 부분은 유효). |
| [ADR-0094](../../Decisions/ADR-0094-선택대체뒤되돌리기사슬의후방흡수허용.md) | 선택 대체 뒤 되돌리기 사슬의 후방 흡수 허용 — 전방 차단 한정 | §4.1.4(선택 대체 chain 절단)·§10.1(`push` 두 축)·§10.2.2(debounce 알고리즘·`chainable`)·§10.2.3(group barrier-after)의 결정 근거 — 선택 대체 dispatch 의 전방 차단(barrier-before)은 유지하되 후방(barrier-after)은 본 동작이 `InsertText`/`InsertParagraphBreak` 일 때만 풀어, 대체 직후 이어 치는 타이핑이 같은 되돌리기 항목으로 흡수되게 한다 |
| [ADR-0095](../../Decisions/ADR-0095-Run경계착지정책의단일소유.md) | Run 경계 착지 정책의 단일 소유 — Run 조회 SSoT 로의 삽입 실행부 수렴 | §4.1.2(`insertText` 알고리즘)·§20.2(승계 기준 F)·§20.6(소비 — 착지)의 결정 근거 — Run 경계 착지 정책의 정의처를 `findRunIndexAtOffset` 한 곳으로 수렴시켜, 굵은 낱말을 두 글자로 바꿔 쓸 때 둘째 글자부터 평문으로 떨어지던 결함(조회 규칙과 삽입 실행부 규칙의 불일치)을 없앤다 |
| [ADR-0096](../../Decisions/ADR-0096-퇴화구성의강제1줄진행채택.md) | 퇴화 구성의 강제 1줄 진행 채택 — 미지원 규정의 계약 전환과 페이지 수 무상한 수용 | §8.7.4 의 "결과 flow 비지 않음" 전제가 퇴화 구성에서도 유지되고 선행 break 정규화 폴백의 도달 조건이 결함 breaker 하나로 좁혀지는 근거이자, §26.7 이 페이지 설정 UI 에 상류 차단을 두지 않는 근거. 강제된 줄의 가시 범위와 적중 정의역(Decision Outcome 2항)은 [ADR-0102](../../Decisions/ADR-0102-강제1줄1문자의페이지경계가시성과적중게이트확장.md) 가 부분 대체한다(§24.5 "여백 tap" ② 의 정의역 축소) |
| [ADR-0097](../../Decisions/ADR-0097-선택소거착지의Document순서시작점규약.md) | 선택 소거 착지의 Document 순서 시작점 규약 — 파괴 대상 기준점과의 통일 | §11.1(`CollapseSelection` 명령)·§24.5(소거 트리거 — collapse 착지)·§8.7.1(대상 해상)의 결정 근거 — `CollapseSelection` 의 착지를 현재 cursor 대신 selection 의 **Document 순서 시작점**(`PageTextSelection.anchorPoint` — 전체 선택과 같은 기준점)으로 전환해, 툴바 탭 전환 등 chrome 발 collapse 뒤에도 선택 인지 표시 페이지가 접기 전후로 불변임을 보장한다. ADR-0093 Consequences 의 접힘 뒤 경계 잔류 수용 항을 tap 으로 경계에 놓인 캐럿 한정으로 축소한다. 미해상 tap 의 부수 접힘(§24.5 "여백 tap" ②)도 같은 착지 규약을 따른다 |
| [ADR-0098](../../Decisions/ADR-0098-페이지삭제확인문면의대상번호표기.md) | 페이지 삭제 확인 문면의 대상 번호 표기 — 권위 통일의 보완재 | §8.7.7(삭제 확인 게이트)·§11.2(문면 번호 — 현행 `deletePageTarget.pageNumber`)·§7.2(`Document.pageNumberOf`)의 결정 근거 — 확인 다이얼로그가 대상 페이지의 1-based 평탄 번호(EphemeralPage 포함, 페이지 패널과 같은 순번)를 밝히도록 하여 ADR-0093 의 대상 권위 통일을 사용자에게도 검증 가능하게 한다. 번호의 입력(커서 · 선택) · 해상 실패 시 번호 없는 문면 낙하 · 확인 시점 재해상은 [ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) 이 부분 대체한다 — 번호는 삭제 버튼 tap 시점의 하이라이트 페이지 스냅숏에서 나오고, 대상이 문서에 없으면 대화상자를 열지 않는다(§8.7.7) |
| [ADR-0100](../../Decisions/ADR-0100-미해상tap접기착지의추종마크제외와포인터배치정의역한정.md) | 미해상 tap 접기 착지의 추종 마크 제외 — 포인터 배치 정의역의 "찍은 지점에 놓은 커서" 한정 | §24.5 "여백 tap" ② 의 착지가 포인터 배치가 아님을 판별하는 신호원(미해상 `NoOp` 술어 — §24.5 코드 대응)의 근거. 추종 분류 자체는 [renderer Spec](../renderer/docunote-renderer-spec.md) §20.1 이 소유한다 |
| [ADR-0101](../../Decisions/ADR-0101-용지치수와여백의제품실용범위채택.md) | 용지 치수와 여백의 제품 실용 범위 채택 — 본문 20 mm 양축 보장과 UI 강제 / 모델 무강제 비대칭 | §26.4 의 입력 범위 수치 · 본문 20 mm 양축 보장 · UI 강제와 모델 무강제의 비대칭, §26.3 의 항등 재클릭 발행 귀결, §26.7 의 도달 경로 축소의 결정 근거 — [ADR-0091](../../Decisions/ADR-0091-임의페이지치수입력UI노출과용지의도채널수명.md) 의 Decision Outcome 5항 중 범위 유도 근거만 부분 대체하고, [ADR-0096](../../Decisions/ADR-0096-퇴화구성의강제1줄진행채택.md) 의 강제 1줄 계약은 대체하지 않는다 (§26.7 — 도달 경로 축소). 화면 입력 범위의 수치 자체(Decision Outcome 1항)는 [ADR-0103](../../Decisions/ADR-0103-용지치수범위재설정과프리셋적용값사전고지.md) 이 재설정한다(§26.4) |
| [ADR-0102](../../Decisions/ADR-0102-강제1줄1문자의페이지경계가시성과적중게이트확장.md) | 강제 1줄·1문자의 페이지 경계 가시성 — 텍스트 clip 의 page bounds 확장과 적중 게이트의 텍스트 extent 확장 | §24.5 "여백 tap" ② 의 정의역이 "contentArea 밖" 에서 "텍스트 extent 밖 여백" 으로 좁아지는 근거 — 퇴화 구성에서 여백까지 나와 그려진 강제 배치 글자 위 tap 이 캐럿 착지("본문 텍스트 위 tap" 행)로 옮겨 가고, 그 자리를 뺀 여백의 착지 규약([ADR-0097](../../Decisions/ADR-0097-선택소거착지의Document순서시작점규약.md)·[ADR-0100](../../Decisions/ADR-0100-미해상tap접기착지의추종마크제외와포인터배치정의역한정.md))은 그대로다. 렌더의 텍스트 clip 을 page bounds 로 넓히고 적중 게이트를 `contentArea ∪ (텍스트 extent ∩ page bounds)` 로 함께 넓힌 결정이며, 본 문서는 그 귀결만 소비한다 — 렌더 clip 은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §3.3, 게이트와 텍스트 extent 는 [LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md) §3.4·§11.1 이 소유한다. §26.7 의 도달 경로는 이 결정으로 바뀌지 않는다. [ADR-0096](../../Decisions/ADR-0096-퇴화구성의강제1줄진행채택.md) 의 Decision Outcome 2항을 부분 대체한다 |
| [ADR-0103](../../Decisions/ADR-0103-용지치수범위재설정과프리셋적용값사전고지.md) | 용지 치수 범위 100~1,500mm 재설정 — 여백 프리셋 무접힘 고정점과 프리셋 적용값 사전 고지 | §26.4 의 입력 범위 수치(100 ~ 1,500 mm) · 하한이 가장 넓은 기본 여백 프리셋의 무접힘 고정점이라는 성질 · 카탈로그 수치를 규범에 두지 않는 규정 형태 · 상한의 ISO 216 위치 서술, §26.8 의 프리셋 적용값 사전 고지(두 드롭다운 · 라벨과 발행값이 다를 때만 · 예고값 = 발행값), §26.7 의 폰트 축 도달 경로(48 pt · 72 pt — 줄 높이 배수 기준 임계 산정)의 결정 근거. [ADR-0101](../../Decisions/ADR-0101-용지치수와여백의제품실용범위채택.md) 의 Decision Outcome 1항(범위 수치와 그 근거)을 부분 대체하며, 본문 20 mm 양축 보장과 UI 강제 / 모델 무강제 비대칭(2~8항)은 ADR-0101 그대로다 |
| [ADR-0104](../../Decisions/ADR-0104-Dpad클래스키보드navigation축자체처리와관측축선언경계적용.md) | D-pad 클래스 하드웨어 키보드의 navigation 축 자체 처리 — 관측 축 선언 경계의 적용 (ADR-0055 보완) | §11.2 의 `installDocument` 멱등 가드와 `adoptRelayout` 진입로가 대응하는 "Activity 재생성" 이 발생하는 구성 변경 축에서, D-pad 클래스 하드웨어 키보드의 연결·해제가 keyboard·keyboardHidden 과 함께 세우는 navigation 축을 Activity 자체 처리로 옮긴 결정 — [ADR-0055](../../Decisions/ADR-0055-Activity구성변경처리정책과잔여재생성경로보장범위.md) 가 "실제 관측이 생겼을 때 새 결정으로 다룬다" 고 예약한 경계 조항의 적용이며, 잔여 경로의 보장 범위·수용된 성질과 §2.3.4 composition 이탈 연동은 그 결정 그대로다 |
| [ADR-0105](../../Decisions/ADR-0105-IME세션활성축도입과focus유지세션토글HW무판독페이지밖tap종료.md) | IME 세션 활성 축 도입 — focus 유지 · 세션 토글, 하드웨어 키보드 무판독, 페이지 밖 tap 종료 | §18.8(IME 세션 활성 축의 정의·활성 전이 트리거·비활성 키 처분·HW 연결 무판독 — 비활성 전이 트리거 3종은 [ADR-0109](../../Decisions/ADR-0109-소프트키보드하강의세션즉시종료와서식표면IME중립화.md) 가, 색상 팔레트 모달 창 열림 경로는 [ADR-0153](../../Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회.md) 가, 수식 편집 패널 닫힘의 활성 전이는 [ADR-0291](../../Decisions/ADR-0291-수식편집패널이앱안에서닫히면연시점에켜져있던문서입력세션을다시켠다.md) 이 소유한다)와 §2.3.1(tap 시 세션 활성화 선행)·§9.5(long-press 세션 활성화·페이지 밖 long-press 무시)·§24.5 "여백 tap" ①(세션 종료 통지)의 결정 근거 — focus 는 상시 유지하고 invisible `BasicTextField` 의 `readOnly` 로 IME 세션만 토글하며, 하드웨어 키보드 연결 여부는 판독하지 않는다. [ADR-0022](../../Decisions/ADR-0022-Editor기본focus재획득의편집형양보조건화.md) 의 focus 재획득 규약은 그대로 유효하며 본 결정은 그 위에 직교하는 축을 더한다 |
| [ADR-0106](../../Decisions/ADR-0106-wrap경계커서affinity축도입과소비시점정규화.md) | wrap 경계 커서 affinity 축 도입 — `Cursor` 3번째 필드와 소비 시점 정규화 | §3.1 의 `Cursor.affinity` 필드·`samePositionAs` 명명 술어, §4.1 의 줄 끝 입력 직후 커서 조립, §22 의 `affinity`·`upstream`/`downstream` 용어, §23.4·§23.5 의 caret 생산·상한 규칙, §24.1 의 `SelectWordAt` 승계 규칙의 결정 근거 — 커서에서 페이지 정체를 소거한다는 [ADR-0037](../../Decisions/ADR-0037-커서페이지식별자소거와소비시점산출계약.md)의 골격은 그대로 두고 "`Cursor` 는 2-tuple 이다" 라는 형상 서술만 대체한다 |
| [ADR-0107](../../Decisions/ADR-0107-affinity정의역의페이지fit경계포함.md) | affinity 정의역의 페이지 fit 경계 포함 — 앞 페이지 마지막 가시 줄의 끝 | §24.1 이 승계하는 `TextHitResult.affinity` 가 wrap 경계뿐 아니라 페이지 fit 경계(부모 PermanentPage ↔ 자식 EphemeralPage, 자식 ↔ 자식 이음매)에도 같은 규칙으로 적용되는 근거 — 표시 페이지 산출 자체가 이 축의 소비자가 된다는 계약 확장이며, [ADR-0037](../../Decisions/ADR-0037-커서페이지식별자소거와소비시점산출계약.md) 4항의 "경계 offset 은 자식 밴드로 수렴" 결과 조항을 대체한다 |
| [ADR-0108](../../Decisions/ADR-0108-시각라인caret상한의endCharOffset승격.md) | 시각 라인 caret 상한의 `endCharOffset` 승격 — 한 글자 깎기 폐기와 새 불변식 | §23.4 `I-EE8`(구 `I-EE2` 폐기)·§23.5 `LineEnd` 해상의 결정 근거 — 비말단 라인의 caret 상한을 `endCharOffset - 1` 로 깎던 플랫폼 패리티 clamp 를 폐기하고 `endCharOffset` 그대로 승격한다. Shift+End 선택 끝점이 한 글자 넓어지는 귀결을 동반한다 |
| [ADR-0109](../../Decisions/ADR-0109-소프트키보드하강의세션즉시종료와서식표면IME중립화.md) | 소프트 키보드 하강의 IME 세션 즉시 종료와 서식 표면의 IME 중립화 | §18.8 Active→Inactive 표의 세 행(소프트 키보드 하강·앱 전환 `ON_PAUSE`·편집형 claim 획득)과 §18.9 의 드롭다운 IME 중립(앵커의 focus 무보유 · IME 중립 창 안 텍스트 필드 금지), §9.5 1단계의 폴백 근거, §24.5 소거 트리거 표의 소프트 키보드 하강 행의 결정 근거(편집형 claim 획득 행의 선택 처분은 [ADR-0119](../../Decisions/ADR-0119-편집형claim획득의문서선택보존과색상코드유효값의선택범위즉시적용.md) 가, 양보가 걸린 동안의 하강의 선택 보존은 [ADR-0153](../../Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회.md) 가 소유) — 키보드가 사라지는 사건을 유예·보류·타이머 없이 세션 종료로 삼고, 그 규칙이 서식 조작까지 끝내 버리는 부작용은 하강을 시간으로 가려내는 대신 서식 표면에서 하강 자체가 일어나지 않게 만들어 해소한다. 그 결정의 색상 팔레트 부분(팔레트의 focus 무보유 · 자체 back 처리 · 커스텀 피커의 인라인 절 이관)은 [ADR-0153](../../Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회.md) · [ADR-0152](../../Decisions/ADR-0152-커스텀색편집팝업과팝업닫힘시기록.md) 가 부분 대체한다. [ADR-0105](../../Decisions/ADR-0105-IME세션활성축도입과focus유지세션토글HW무판독페이지밖tap종료.md) 의 Decision Outcome "비활성 전이"·"비트리거" 2 항을 부분 대체하며(세션 축의 물리 · 활성 전이 · 하드웨어 키보드 무판독 · 비활성 키 처분 · caret 결합 · 페이지 밖 tap 정의역은 그대로 유효), [ADR-0078](../../Decisions/ADR-0078-컨텍스트메뉴Popup의nonfocusable전역규약.md) 의 non-focusable 규약이 미치는 범위를 공용 메뉴 골격 밖 표면(색상 팔레트)까지 넓힌다 |
| [ADR-0110](../../Decisions/ADR-0110-파괴적명령대상의표시페이지산출이affinity를따름.md) | 파괴적 명령 대상의 표시 페이지 산출이 affinity 를 따름 — 보이는 장이 곧 대상 장 | §8.7.1 의 페이지 삭제 대상 해상이 커서의 `affinity` 를 질의에 전달하는 근거 — [ADR-0093](../../Decisions/ADR-0093-파괴적페이지명령대상권위의선택인지표시페이지통일.md) 의 "대상은 커서의 표시 장 그대로" 규칙을 페이지 경계까지 지킨다(규칙 대체 아님). 선택이 있을 때의 기점은 Downstream 으로 정규화한다. 이 결정의 이미지 삽입 대상 적용분(Decision Outcome 1항 — `AddOverlay.Target` 의 caret 표시 페이지 해상)은 [ADR-0165](../../Decisions/ADR-0165-이미지삽입의탭배치모드와누른페이지대상.md) 가 대체한다 — §5.2 의 대상은 호출자가 공급한다. Decision Outcome 2항 · 3항 중 페이지 삭제 부분은 [ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) 로 소멸(삭제가 커서를 읽지 않는다) — 전체 선택 부분은 유효. |
| [ADR-0111](../../Decisions/ADR-0111-커서값동등확장의목표X슬롯흡수.md) | 커서 값 동등 확장의 목표 X 슬롯 흡수 — 시각 자리가 바뀌면 열을 재캡처한다 | §23.2 `I-EE3` 의 "`Cursor` 값 동등의 범위" 문면과 그 수용된 이탈 한정의 결정 근거 — [ADR-0062](../../Decisions/ADR-0062-목표X의Application보유와도메인표면왕복.md) 의 "같은 offset 재탭" 이탈 조항을 부분 대체하고 쌍 결합 무효화 구조는 유지한다 |
| [ADR-0113](../../Decisions/ADR-0113-편집형필드focus중앵커열기확정과색상코드필드유효값즉시확정.md) | 편집형 필드 focus 중 드롭다운 앵커 열기의 편집 중 값 확정과 색상 코드 필드의 유효값 즉시 확정 | §18.9 의 LAYOUT 탭 편집형 필드 focus 중 앵커 열기 확정(focus 해제 → blur 확정) · 색상 코드 필드의 유효값 즉시 확정, §26.4 의 focus 해제 원인 열거의 결정 근거 — [ADR-0109](../../Decisions/ADR-0109-소프트키보드하강의세션즉시종료와서식표면IME중립화.md) 의 서식 표면 IME 중립(문서가 focus 를 쥔 규제)과 정의역이 다른 규약을 병립시킨다(0109 의 상태 · 대체 행은 그대로다) |
| [ADR-0114](../../Decisions/ADR-0114-텍스트선택핸들드래그확장모델과드래그중메뉴프레임게이트.md) | 텍스트 선택 핸들 드래그 확장 모델과 드래그 중 컨텍스트 메뉴의 프레임 게이트 — 길게 누르기 유지 드래그 진입점 통합 · 화면 dp 고정 · 교차 허용 · 메뉴 숨김 | §24.9 전체(핸들 표시 대상·기하·hit 순서·명령 경로·두 진입점·교차 허용·2-finger/취소·외부 소거·IME 세션 무접촉)와 §24.4 표출 게이트 8 항(드래그 진행 프레임 메뉴 숨김)의 결정 근거 — long-press 유지 드래그를 핸들 arm 의 두 번째 진입점으로 통합하고, 잡은 끝을 `AlignSelectionFocus` 로 focus 에 정렬한 뒤 `ExtendSelection` 프레임을 반복 dispatch 하는 두 명령 모델을 확정하며, 진행 중에는 메뉴를 숨기고 release 로 복귀시킨다. "범위" 항의 clamp 승계 문장과 Consequences (+) 둘째 항의 clamp 부분은 [ADR-0134](../../Decisions/ADR-0134-흐름횡단텍스트선택의개방과범위편집의흐름별구간처리.md) 가 부분 대체한다(드래그는 흐름 경계에서 멈추지 않는다) |
| [ADR-0115](../../Decisions/ADR-0115-비collapsed텍스트선택성립시element선택대칭해제.md) | 비어 있지 않은 텍스트 선택이 성립하면 요소 선택을 해제하는 대칭 규칙 | §24.5 "비-collapsed 텍스트 선택 성립" 행의 결정 근거 — element 선택 전이가 텍스트 선택을 접는 기존 규칙의 반대 방향을 대칭으로 세워, 현재 IME 세션 축 아래에서 도달 경로가 소멸한 뒤에도 불변식 벨트로 유지한다 |
| [ADR-0116](../../Decisions/ADR-0116-더블탭트리플탭텍스트단위선택escalation과단일tap즉시배치재판정.md) | 더블탭·트리플탭 텍스트 단위 선택(escalation) — 문장·문단 사상, 글자 위 게이트 공유, 단일 tap 즉시 배치와 둘째 tap 재판정 | §24.10 전체(tap 사슬·단위 사상·단일 tap 즉시·글자 위 판정·문장 trim·문단 정규형·4 번째 tap 이후 처분·미발생 다중 tap 의 낙하)의 결정 근거이자, §24.1 이 승계하는 `isPointOnGlyphAt` 게이트를 문장·문단 단위까지 공유시키는 근거 — [ADR-0073](../../Decisions/ADR-0073-단어경계산식의플랫폼BreakIterator위임재등재.md) 의 단어 경계 위임을 문장 단위로 확장한다. 단일 tap 즉시 배치의 수식 box 예외(§24.10)는 [ADR-0290](../../Decisions/ADR-0290-수식box안손가락tap은caret을놓지않고그수식의편집패널을연다.md) 이 부분 대체한다 |
| [ADR-0117](../../Decisions/ADR-0117-텍스트선택드래그의뷰포트가장자리자동스크롤과커서추종정의역분리.md) | 텍스트 선택 드래그의 뷰포트 가장자리 자동 스크롤 — 어댑터 tick 연속 write, 48 dp 밴드의 침투 비례 램프, armed-by-exit, 커서 추종과의 정의역 분리 | §24.9 의 가장자리 자동 스크롤 위임 문구와 §22 "가장자리 밴드" 용어의 결정 근거 — 산식·write 경로의 정본은 [renderer Spec](../renderer/docunote-renderer-spec.md) §22 이며, 본 문서는 그 위임만 소유한다. 커서 추종 결정군([ADR-0071](../../Decisions/ADR-0071-커서추종스크롤의트리거범위와포인터배치제외.md)·[ADR-0072](../../Decisions/ADR-0072-커서추종의edge정렬채택과페이지점프세로중앙의원리분리.md)·[ADR-0075](../../Decisions/ADR-0075-커서추종의비율여백밴드채택과edge정렬여백항도입.md))과는 병립하며 대체하지 않는다 |
| [ADR-0118](../../Decisions/ADR-0118-IME세션활성전이의지연focus요청과편집재개tap의서식의도보존.md) | IME 세션 활성 전이의 지연 focus 요청과 편집 재개 tap 의 서식 의도 보존 | §18.3 의 세션 활성 ⇒ focus 보유 불변식과 전이 결선의 focus 요청 시점, §9.5 · §2.3.1 의 tap 순서, §4.3.3.3 편집 재개 배치 예외의 결정 근거 — [ADR-0022](../../Decisions/ADR-0022-Editor기본focus재획득의편집형양보조건화.md) 의 재획득 규약은 그대로이며 그 결정의 "캔버스 탭에 의한 회수" 는 활성 상태의 재획득 규약이 담당하는 해석으로 읽는다. [ADR-0109](../../Decisions/ADR-0109-소프트키보드하강의세션즉시종료와서식표면IME중립화.md) 의 원천 제거 원칙을 편집형 필드→문서 복귀에 적용 확장하고, [ADR-0113](../../Decisions/ADR-0113-편집형필드focus중앵커열기확정과색상코드필드유효값즉시확정.md) 의 색상 코드 즉시 확정이 문서 텍스트에 닿는 경로를 연다(본 결정으로는 세 결정의 상태 · 대체 행이 바뀌지 않는다 — [ADR-0109](../../Decisions/ADR-0109-소프트키보드하강의세션즉시종료와서식표면IME중립화.md) · [ADR-0113](../../Decisions/ADR-0113-편집형필드focus중앵커열기확정과색상코드필드유효값즉시확정.md) 의 부분 대체 부기는 [ADR-0119](../../Decisions/ADR-0119-편집형claim획득의문서선택보존과색상코드유효값의선택범위즉시적용.md) 소관) |
| [ADR-0119](../../Decisions/ADR-0119-편집형claim획득의문서선택보존과색상코드유효값의선택범위즉시적용.md) | 편집형 claim 획득의 문서 선택 보존과 색상 코드 유효값의 선택 범위 즉시 적용 | §18.8 claim 행과 불변식의 양보 조건, §18.9 색상 팔레트 모달 창이 열린 동안의 선택 보존과 선택 범위 적용, §24.5 편집형 claim 획득 · 해제 두 행의 결정 근거 — [ADR-0109](../../Decisions/ADR-0109-소프트키보드하강의세션즉시종료와서식표면IME중립화.md) 의 색상 코드 경로 선택 접힘과 [ADR-0113](../../Decisions/ADR-0113-편집형필드focus중앵커열기확정과색상코드필드유효값즉시확정.md) 의 문서 텍스트 색 되돌리기 부재를 부분 대체한다(두 결정의 나머지 항은 유효). [ADR-0118](../../Decisions/ADR-0118-IME세션활성전이의지연focus요청과편집재개tap의서식의도보존.md) 과는 병립한다 — 그 결정이 범위 밖으로 둔 "선택 범위 위 즉시 적용" 을 이 결정이 채택한다. 그 결정의 색상 코드 경로(양보 해제 열거의 인라인 절 접기 · 적용 범위의 색상 코드 필드 · 문서 tap 재개의 색상 코드 경로)는 [ADR-0152](../../Decisions/ADR-0152-커스텀색편집팝업과팝업닫힘시기록.md) 가 부분 대체한다 |
| [ADR-0122](../../Decisions/ADR-0122-선택element의pageagnostic조작도달성과첫선택의페이지사각형한정.md) | 선택 element 의 page-agnostic 조작 도달성 — 핸들·본체 판정은 owner page 기준 unclamped, 첫 선택은 페이지 사각형 안 page-keyed | §26.5 의 "이미 선택된 element 가 아니면 조작으로 닿을 수도 없다" 와 "그 안쪽은 본체가 보이지 않아도 핸들·본체 모두 잡힌다"(선택 테두리 안쪽) 두 문면의 결정 근거 — 이미 선택된 element 의 핸들·본체 self-hit 는 owner page 기준 unclamped 좌표로 판정하고(다른 page 위·page 좌우 밖 포함) 그 재-grab 의 grabBase 는 owner 좌표계 쌍이며, 미선택 element 의 첫 선택은 down 이 떨어진 page 의 사각형 안에서만 page-keyed 로 일어난다. 페이지 사각형 밖 down 의 처분은 §24.5 "여백 tap" ① 과 같은 술어(§22 "페이지 밖 tap")를 쓴다. [ADR-0010](../../Decisions/ADR-0010-element좌표owner페이지로컬EMU.md) 의 owner page-local 절대 EMU 계약과 [ADR-0014](../../Decisions/ADR-0014-제스처엔진presentation귀속.md) 의 어댑터 좌표 사상 책임을 준수하며, 선택 element 조작과 정의역이 다른 그리기·지우기 drag 의 band 구속은 [ADR-0121](../../Decisions/ADR-0121-그리기지우기drag경로의ownerband구속과이탈프레임skip.md)(handwriting · shape Spec 소관)이 소유한다 |
| [ADR-0123](../../Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리.md) | 레이아웃 측정 정준 DPI 72f 채택과 측정·래스터 PaintPool 역할 분리 | §2.2 가 위임하는 `layoutDocument` 산출과 §11.2 `adoptRelayout` 이 채택하는 재-layout 산출이 기기 density · 매체와 무관하게 같은 line 격자(줄바꿈 · 쪽수)에 놓이는 근거 — 텍스트 측정 격자를 매체 무관 정준 DPI(72f)에 고정하고 Paint 풀을 측정 / 래스터 두 인스턴스로 나눈 결정이다. 그 직접 귀결로 재생성 뒤의 재-layout 은 세대 통일([ADR-0066](../../Decisions/ADR-0066-편집엔진LayoutEngine참조의재생성시재바인딩.md))만 남기고 격자 발산은 만들지 않으며, §24.3 · §24.4 의 동일 화면 엔진 인스턴스 불변식([ADR-0070](../../Decisions/ADR-0070-선택하이라이트렌더의전용레이어귀속과화면엔진세대결속.md))은 격자가 아니라 인스턴스 정체를 재는 규약이라 그대로다. 본 명세의 명령 dispatch(§1.3 · §4) · 커서 · 선택 계약과 `EditorCommand` 표면은 이 결정의 영향을 받지 않는다(도메인 시그니처 무변경). 정준값의 SSoT 는 [Overview](../../Overview.md) §5.2, 격자 정준성 규칙은 [LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md) §3.4.2 가 소유한다. [ADR-0039](../../Decisions/ADR-0039-레이아웃측정정준DPI의별도이슈분리.md) 를 대체한다 |
| [ADR-0126](../../Decisions/ADR-0126-구문서의로드재레이아웃자동흡수와앱내무고지.md) | 구 문서의 로드 재-layout 자동 흡수와 앱 내 무고지 — 릴리스 노트 고지, 자동 재저장 없음 | §11.2 의 `installDocument` 가 성공 시 `markInstalled` 로 dirty 를 초기화하는 규율(§12.1)과 §21 의 "편집분만 격리 보존" 전제가 "자동 재저장 없음" 의 근거다 — 구 앱이 저장한 문서는 [ADR-0038](../../Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅.md) 규정 1 의 진입점 재-layout 이 열 때 자동 흡수하되 그 산출은 clean 으로 설치되므로 편집 없이 닫으면 파일이 바뀌지 않고, 재-layout 된 chain 은 사용자 편집 뒤 자동 저장(§12)으로만 파일에 실린다(§11.2 의 `adoptRelayout` 이 dirty 를 유지하는 규칙도 같은 원칙이다 — 재-layout 이 정규화한 내용은 이미 dirty 인 세션의 다음 저장에 실린다). 앱 안에는 고지 · 마커 · 다이얼로그를 두지 않으므로 §8 의 사용자 UI 액션과 §21.6 의 표출 규약에 신설 항목이 없다. 복구 스냅샷 주입(§21.4, [ADR-0045](../../Decisions/ADR-0045-복구실행의편집세션주입의미론.md))의 clean 마킹 우회와는 별개 축이다. [ADR-0036](../../Decisions/ADR-0036-페이지표시슬라이스단일생산자계약.md) Consequences 의 cold 엔진 fit 어긋남 서술을 "구 앱 산출 문서의 저장값 한정" 으로 좁히는 정정도 이 결정이 소유한다 |
| [ADR-0128](../../Decisions/ADR-0128-element선택chrome의화면dp고정과핸들겹침최근접판정.md) | element 선택 chrome 의 화면 dp 고정과 핸들 겹침 최근접 판정 — hit 24 dp · 회전 오프셋 40 dp · 메뉴 gap 비대칭 · 고배율 hit 하한 폐기 | §27 전체(dp 규격 · 세 소비자 단일 원천 · 환산 두 갈래 · 오프셋 불변식 · 겹침 최근접 · 메뉴 gap 비대칭 · 성립 조건)와 §24.9 hit 순서 문단의 element 핸들 최근접 문면, §24.4 배치 3분할 1 단의 element gap 비대칭 문면의 결정 근거 — 보이는 크기 · 잡히는 크기 · 회전 오프셋 세 값이 서로 다른 단위와 서로 다른 배율 결합식으로 흩어져 있던 것을 한 dp 원천으로 통합하고, 반경 안 첫 매치 반환을 최근접으로 바꾼 결정이다. [ADR-0114](../../Decisions/ADR-0114-텍스트선택핸들드래그확장모델과드래그중메뉴프레임게이트.md) 의 텍스트 선택 핸들 dp 규약을 element 축으로 **부분 확장**하며 대체하지 않는다 — §24.9 의 텍스트 핸들 규격 · 동률 End tie-break 는 그대로다. [ADR-0122](../../Decisions/ADR-0122-선택element의pageagnostic조작도달성과첫선택의페이지사각형한정.md) 의 판정 정의역(owner page 기준 unclamped self-hit · 첫 선택의 페이지 사각형 한정)도 그대로이며, 이 결정은 그 정의역 안에서 쓰이는 반경 · 오프셋의 **단위**만 바꾼다. DOCUNOTE-248 이 확정한 element 메뉴의 anchor base 점 · 배치 사다리 · Popup 골격은 바뀌지 않는다 |
| [ADR-0129](../../Decisions/ADR-0129-되돌림지점의산출권위를복원전후문서identitydiff로.md) | 되돌림 지점의 산출 권위를 복원 전후 문서 identity diff 로 | §10.4 전항(산출 자리와 `after` 인자 제약 · `RollbackToSnapshot` 정의역 한정 · 빈 stack 갈래 · 대상 축 · 표시 위임)과 §13.1 `EditorResult` 의 선택 필드 1개 확장, §22 "되돌림 대상" 용어의 결정 근거 — 되돌림이 무엇을 바꿨는지를 이력 entry 의 종류가 아니라 복원 전후 문서 인스턴스의 대조로 산출하기로 한 결정이다. 그 직접 귀결로 §10.1 의 `DocumentSnapshot` 자료형과 `UndoStack` 의 push 정책 · 흡수 규칙 · 복원 순서가 무변경으로 남고, 확장은 `EditorResult` 의 기본값 있는 선택 필드 하나로 닫힌다(`goalXInContent` 와 같은 형태 — [ADR-0062](../../Decisions/ADR-0062-목표X의Application보유와도메인표면왕복.md)). Decision Outcome 의 다중 변경 문장(문서 순서의 첫 대상 하나)은 PermanentPage 신설·삭제가 없는 항목에서 요소 변경과 텍스트 변경이 섞일 때에 한해 [ADR-0142](../../Decisions/ADR-0142-되돌림대상의문서전역식별과비구조항목의요소우선.md) 가 부분 대체한다(산출 권위 · 재계산 전 `after` 인자 · 소유 PermanentPage 축 · 조합 취소 제외는 무역전). 복원 뒤의 뷰포트 배치와 강조 렌더는 본 문서의 영역이 아니며 [renderer Spec](../renderer/docunote-renderer-spec.md) §23 이 소유한다 — 그 배치 소유의 이전은 [ADR-0130](../../Decisions/ADR-0130-UndoRedo프레임의뷰포트배치소유를커서추종에서되돌림노출로이전.md), 강조의 형상 · 시간 축은 [ADR-0131](../../Decisions/ADR-0131-되돌림강조의채움페이드형상과시간축Layer소유.md) 이 규정한다 |
| [ADR-0132](../../Decisions/ADR-0132-overlay겹침순서의겹침층모델과구문서reader관용정규화.md) | overlay 겹침 순서의 겹침 층 모델 — zOrder = 층 값(도형·이미지 0 · 손글씨 1) + 층 안 리스트 순서, 구 문서의 reader 관용 정규화 | §28 전체의 근거 — `ReorderOverlay` 가 대상 하나를 같은 겹침 층 이웃 사이에서만 옮기는 네 연산(한 칸 = 도형·이미지 한 칸, "맨 뒤로" 는 텍스트 위까지) · 끝에 닿은 방향의 `NoOp` 과 같은 술어의 UI 비활성 · 새 element 와 페이지 간 이동의 층 맨 위 자리 · 조작 중과 그리기 미리보기가 손글씨 위로 보이는 표시 귀결 · 되돌림 대조의 합성 순서 갈래(ADR-0129 의 확장이며 대체가 아님). 순서 변경이 명령 dispatch 로만 일어나는 것은 [ADR-0012](../../Decisions/ADR-0012-명령dispatchSSoT.md) 준수이며, 이 결정이 새로 정한 것이 아니다 |
| [ADR-0133](../../Decisions/ADR-0133-첫선택hit의합성역순과선택가능후보한정.md) | 첫 선택 hit 의 합성 역순과 선택 가능 후보 한정 — 손글씨는 가림막이 아니다 | §28.4 의 근거 — 첫 선택이 합성 순서의 역순에서 조작 controller 를 가진 type 만 후보로 삼아, 손글씨 아래 도형·이미지와 뒤로 보낸 element 를 첫 tap · long-press 로 잡을 수 있게 한 결정이다. 후보 술어의 소유는 선택 해상 계층이고 기본값을 두지 않는다. 선택된 element 의 재-grab 우선([ADR-0122](../../Decisions/ADR-0122-선택element의pageagnostic조작도달성과첫선택의페이지사각형한정.md))은 대체하지 않는다 |
| [ADR-0134](../../Decisions/ADR-0134-흐름횡단텍스트선택의개방과범위편집의흐름별구간처리.md) | 흐름 횡단 텍스트 선택의 개방과 범위 편집의 흐름별 구간 처리 — 구조 보존·비접합 | §6.3 전체(흐름 횡단 selection 의 생산·소비 규칙)·§4.1.4(흐름 횡단 선택 위 대체)·§4.2.4(흐름별 구간 삭제·흐름 경계만 덮은 선택)·§4.3.1(흐름별 구간 서식 적용)·§24.2(흐름 경계 = 줄바꿈)·§9.4 Shift+화살표 행·§23.6(흐름 횡단 확장의 goal X)·§24.9(드래그의 흐름 경계 무정지)의 결정 근거 — 선택 생산자는 흐름 경계에서 끝점을 되돌리지 않고, 범위 소비자는 선택을 흐름 구간으로 나눠 흐름마다 자기 구간만 처리하며 흐름을 잇지 않는다(모든 페이지 존치). 분해 규칙은 하이라이트 산출과 편집 소비자가 공유하는 정의 하나다 |
| [ADR-0135](../../Decisions/ADR-0135-선택중페이지단위비파괴명령의대상은선택시작점소유페이지.md) | 선택 중 페이지 단위 비파괴 명령의 대상 — 선택 시작점 소유 페이지 | §8.1(새 페이지 삽입 위치)·§8.6.4(LAYOUT 대상 해상)·§11.2(`currentPageSettings`·`applyPageSettingsToCurrentPage`)·§13.5 해당 행·§26.4 명시 선택의 수명 항의 결정 근거 — 선택이 있으면 LAYOUT 표시·적용과 새 페이지 삽입의 대상은 선택 시작점 소유 PermanentPage 이고(선택이 없으면 커서 소유), 여백·용지 의도 채널의 재판정 기준도 이 대상 페이지의 전환이다. 페이지 삭제의 선택 인지 기준점([ADR-0093](../../Decisions/ADR-0093-파괴적페이지명령대상권위의선택인지표시페이지통일.md))을 비파괴 명령으로 확장한다. 대상 정의(선택 시작점 소유 페이지)는 [ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) 이 사이드바 하이라이트 페이지의 소유 PermanentPage 로 부분 대체한다. |
| [ADR-0136](../../Decisions/ADR-0136-전체선택의걸친시각페이지전구간확장.md) | 전체 선택의 걸친 시각 페이지 확장 — 선택이 두 장 이상에 걸쳐 있으면 걸친 장 전부 | §24.8(두 갈래 합성·걸침 판정·재입력 고정점)·§9.4 Ctrl+A 행·§13.5 `canSelectPageText` 행의 결정 근거 — 선택이 텍스트를 두 장 이상의 시각 페이지에 걸치면 흐름과 무관하게 전체 선택이 걸친 장 전부를 잡고, 그 밖에는 선택 시작점의 표시 페이지 한 장을 잡는다. 실행과 활성 술어가 합성 지점 하나를 공유해 정확한 여집합을 이룬다 |
| [ADR-0137](../../Decisions/ADR-0137-선택중새페이지첫문단서식원천은선택시작점.md) | 선택 중 새 페이지 삽입의 첫 문단 문자 서식 원천 — 선택 시작점(삽입 base) | §8.1(새 첫 문단 서식)·§20.3 새 페이지 삽입 행·§22 "삽입 base" 행의 결정 근거 — 선택이 있으면 새 페이지 첫 문단의 carrier 서식은 선택 대체가 쓰는 삽입 base 이고, 선택이 없으면 커서 위치의 실효 서식이다. 새 페이지의 위치(anchor)는 [ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) 이 사이드바 하이라이트 페이지의 소유 PermanentPage 로 옮겼으므로, 서식 원천(이 결정 — 그대로 유효)과 위치가 같은 흐름에 모이는 것은 커서 · 선택이 하이라이트와 같은 흐름에 있을 때뿐이다(§8.1) |
| [ADR-0138](../../Decisions/ADR-0138-0자되돌림대상의측정폭caret줄밴드와미해상침묵.md) | 0 자 텍스트 되돌림 대상의 기하 해상 — 사라진 텍스트의 측정 폭 × 현재 caret 줄, 끝내 모르면 침묵과 채록 | §22 "되돌림 대상" 용어의 문자 범위가 그 범위에서 사라진 조각을 함께 운반한다는 정의의 근거 — 0 자로 붕괴한 텍스트 되돌림 대상의 밴드 폭을 사라진 텍스트의 측정 폭으로 매기기 위해, 대상이 좌표 대신 텍스트 조각을 운반하게 한 결정이다. 그 직접 귀결로 대상 모델의 동치 비교가 그 텍스트 조각 목록을 포함한다. §10.4 의 산출 자리 · `after` 인자 · 정의역 한정과 `UndoStack` 의 push 정책 · 흡수 규칙 · 복원 순서는 이 결정의 영향을 받지 않으며, 밴드의 폭 · 자리 산식과 미해상 처분은 [renderer Spec](../renderer/docunote-renderer-spec.md) §23.5 가 소유한다. 운반값을 그 범위에서 사라진 조각으로 좁히고 폴백 정의역을 문자 0 개로 접히는 모든 범위로 넓힌 것은 [ADR-0140](../../Decisions/ADR-0140-텍스트되돌림대상의실제로바뀐문자범위하나와사라진조각.md) 이 정한다 |
| [ADR-0139](../../Decisions/ADR-0139-되돌림강조형상의element종류별정책과표시기하합성층소유.md) | 되돌림 강조 형상의 element 종류별 정책과 표시 기하의 합성층 소유 | §22 "되돌림 대상" 용어의 overlay 영역 정의(변경 요소 자체를 운반하고 좌표를 고르지 않음)와 §2.5 Outbound 의 `ElementTransform.transformedAabb` 의존의 근거 — 도메인은 무엇이 바뀌었는지만 운반하고 표시 기하는 합성층이 소유하며, 변환 꼭짓점 · 외접 사각형 산식은 좌표 계산의 권위인 레이아웃 계층에 한 번만 둔다는 결정이다. 선택 메뉴 anchor(§24.4 · §27)의 base 점 산출은 그 단일 산식을 소비하며 산출값은 이 결정으로 바뀌지 않는다. 강조 형상의 종류별 정책은 [renderer Spec](../renderer/docunote-renderer-spec.md) §23.4 가 소유한다 |
| [ADR-0140](../../Decisions/ADR-0140-텍스트되돌림대상의실제로바뀐문자범위하나와사라진조각.md) | 텍스트 되돌림 대상의 입도 — 실제로 바뀐 문자 범위 하나와 그 범위에서 사라진 조각 | §10.4 운반값 문단의 문자 범위(복원 후 모델 좌표 · 글자가 남지 않는 되돌림의 접힌 한 점 · 내용 동치 무대상)와 사라진 조각, §22 "되돌림 대상" 용어의 문자 범위 정의의 근거 — 텍스트 되돌림 대상을 변경 문단 전체가 아니라 실제로 바뀐 문자 범위 하나로 좁히고, 대상이 그 범위에서 사라진 (문자, 서식) 조각을 운반하게 한 결정이다. 범위 산출 규칙과 접힌 범위의 밴드 산식은 [renderer Spec](../renderer/docunote-renderer-spec.md) §23.2 · §23.5 가 소유한다. §10.4 의 산출 자리 · `after` 인자 · 정의역 한정과 `UndoStack` 의 push 정책 · 흡수 규칙 · 복원 순서는 이 결정의 영향을 받지 않는다 |
| [ADR-0142](../../Decisions/ADR-0142-되돌림대상의문서전역식별과비구조항목의요소우선.md) | 되돌림 대상 선택의 문서 전역 식별과 비구조 항목의 요소 우선 — 오버플로 자식 순번 운반 | §10.4 운반값 문단의 문서 전역 식별(옮겨진 요소는 도착 page 의 대상)과 대상 축 문단의 오버플로 자식 순번, §22 "되돌림 대상" 용어의 요소 영역 정의의 근거 — 요소와 문단을 문서 전역 식별자로 대조하고, PermanentPage 신설·삭제가 없는 항목에서는 요소 변경을 먼저 대상으로 삼으며(페이지 설정이 값으로 바뀐 항목은 그보다 먼저 페이지 전체 — [ADR-0164](../../Decisions/ADR-0164-페이지설정변경항목의되돌림대상페이지전체우선.md) 가 이 항을 그 국면에 한해 부분 대체), 격상의 되돌림으로 사라진 요소의 표시 자리를 식별자가 아닌 소유 PermanentPage 안 순번으로 운반한 결정이다. [ADR-0129](../../Decisions/ADR-0129-되돌림지점의산출권위를복원전후문서identitydiff로.md) 의 다중 변경 문장을 그 국면에 한해 부분 대체하며, 실리는 page 식별자가 언제나 PermanentPage 의 것이라는 대상 축은 그대로다. 대상 선택 순서의 계약 정본은 [renderer Spec](../renderer/docunote-renderer-spec.md) §23.2 이며, `EditorResult` 의 필드 형태와 `UndoStack` 은 이 결정의 영향을 받지 않는다 |
| [ADR-0143](../../Decisions/ADR-0143-명령dispatch본문의동기완주계약과비동기전환여지폐기.md) | 명령 dispatch 본문의 동기 완주 계약 — 비동기 전환 여지 폐기와 조작 layer 게이트의 mode 단독 복귀 | §11.6 전체(`I-EE9` — 동기 완주 규칙 · 의존처 · 가드 · 귀결)와 §11.2 의 동기 완주 문장, §28.6 의 조작 layer 게이트 문면(놓은 뒤 선택이 유지되는 동안의 합성 순서 자리 · 놓는 순간의 page bounds clip)의 결정 근거 — dispatch 본문에 suspend 지점 · 스레드 전환 · 지연 reflow 를 두지 않고, 그 사실에 기대는 계약들이 이 규칙 하나를 정본으로 인용하게 한 결정이다. 규칙은 keystone(명령 dispatch SSoT) 조항이 아니라 이 문서의 핵심 규칙이며, 단일 관문 계약([ADR-0012](../../Decisions/ADR-0012-명령dispatchSSoT.md))은 바뀌지 않는다. §24.5 · §25.3 이 적는 동기 완주는 이 규칙의 인용이다. [ADR-0066](../../Decisions/ADR-0066-편집엔진LayoutEngine참조의재생성시재바인딩.md) 의 (−) 항이 재검토 조건으로 둔 dispatch 본문의 비동기 전환은 이 결정으로 닫히며, ADR-0066 · [ADR-0083](../../Decisions/ADR-0083-IME버퍼정합의coordinator모델관측재동기.md) · [ADR-0100](../../Decisions/ADR-0100-미해상tap접기착지의추종마크제외와포인터배치정의역한정.md) 은 대체하지 않는다 |
| [ADR-0145](../../Decisions/ADR-0145-폭이다른페이지의가로중심축정렬과페이지원점2D단일권위.md) | 폭이 다른 페이지의 가로 중심축 정렬과 페이지 원점 2D 단일 권위 — 최대 폭 변화 시 확대 화면 중심축 고정 · 뷰포트 이동 시 가로 위치 보존 | §24.3 좌표 변환 문단(선택 rect 의 네 변에 페이지 원점을 가산 — 교차축이 작은 page 는 교차축 두 변도 원점의 교차축 성분만큼 이동), §18.5 페이지 사각형 한 축 술어 행(술어는 page-local 한 축 성분을 그 축의 page 길이와 비교만 하고 원점 차감은 소유 페이지 기준 역변환이 소유), §26 도입의 배치 괄호(교차축 배치 = 문서 최대 교차축 길이 중심축 정렬)의 근거 — 폭이 다른 page 를 Editor 화면에서 문서 최대 폭 중심축에 가로 중앙 정렬하고, 페이지 원점을 가로 · 세로 2 차원 값 하나로 받아 적용하게 한 결정이다. 이 결정은 상하 배열에 그대로 유효하고, 좌우 배열은 그 거울(최대 높이 중심축 세로 정렬)이다([ADR-0200](../../Decisions/ADR-0200-페이지배열축의선택과영속과전환.md)). 그 귀결로 §18.8 · §24.5 의 페이지 밖 tap(여백 tap ①)은 작은 page 의 교차축 회색 양쪽에서 대칭으로 성립하고, §24.4 메뉴 anchor 는 `pageLocalEmuToScreenPx` 가 원점을 가산하므로 별도 처분 없이 정합한다. [ADR-0090](../../Decisions/ADR-0090-페이지별상이레이아웃공식화와좌측정렬X원점공유.md) 적용 형태 3항의 가로 배치 문장을 부분 대체하며(세로 누적 · 최대 폭 캔버스 · 초기 맞춤 기준은 ADR-0090 그대로 — 상하 배열의 규칙), 배치 규약과 원점 산출 권위의 정본은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §3.4 · §21 이다. §9.4 페이지 전환은 대상 page 를 주축 가운데에 두고 교차축 위치와 배율을 보존한다(이 결정 6항의 점프 부분 — 배치 산식 정본 [Renderer Spec](../renderer/docunote-renderer-spec.md) §16.1). 같은 6항의 커서 추종 · 되돌림 노출 가로 위치 보존 부분은 [ADR-0202](../../Decisions/ADR-0202-커서추종과되돌림노출의양축최소이동.md) 가 양축 최소 이동으로 대체했으며 본 문서는 그 부분을 인용하지 않는다. `PageSettings` 승계(§26.1) · 명령 dispatch · 커서 · 선택 모델은 이 결정의 영향을 받지 않는다 |
| [ADR-0146](../../Decisions/ADR-0146-사용자설정영속계층의typedDataStore채택과문서저장경계밖앱전역설정파일.md) | 사용자 설정 영속 계층 — typed DataStore 채택과 문서 저장 경계 밖 앱 전역 설정 파일 | §29.4 가 소비하는 목록 영속(규정은 [사용자 설정 Spec](../preferences/docunote-preferences-spec.md)) · §29.6 공급 경로의 결정 근거 — 최근 사용 색은 이 계층의 첫 소비자이며, 목록은 문서가 아니라 `.dnote` 에 실리지 않는다 |
| [ADR-0147](../../Decisions/ADR-0147-색상팔레트최근사용색의절닫힘기록과앱전역RGB목록.md) | 색상 팔레트 최근 사용 색 — 커스텀 피커 절이 닫힐 때 최종 색 1건 기록 · 앱 전역 RGB 목록 6개 | §29 의 주 소유 결정 — 기록을 한 사건에 결속하는 구조 원리, 앱 전역 RGB 목록과 표면 알파 합성, 최신 우선 6개 1행, 표시 표면 팔레트에 이미 있는 색의 표면별 제외, 프리셋 · 그리드 비기록, 기록이 편집 명령이 아니라는 경계(§29.1 · §29.3 · §29.4). 그 결정의 기록 시점(인라인 절 닫힘 · 일시정지 선기록)과 사건의 정의는 [ADR-0152](../../Decisions/ADR-0152-커스텀색편집팝업과팝업닫힘시기록.md) 가 부분 대체한다 |
| [ADR-0148](../../Decisions/ADR-0148-UI조립Spec단일2부구성과화면행동계약의기능Spec귀속.md) | UI 조립 Spec 의 단일 2부 구성과 화면 행동 계약의 기능 Spec 귀속 | 메타 Scope · Bounded Context 와 §15 가 Editor 화면 표면의 행동 계약(§18 · §19 · §21 · §24~§29)을 이 문서의 범위로, 그 표면을 화면에 붙이는 합성 · 상태 소유 · 명령 경로 · 결선을 [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) 의 범위로 가르는 근거 — 기능 화면의 행동 계약은 그 기능의 Spec 이 소유하고 조립 문서는 행동 계약을 기능 Spec 절로 위임한다. 이 문서의 화면 계약 절은 옮기지 않으며 절 번호를 보존한다 |
| [ADR-0149](../../Decisions/ADR-0149-제스처판정규칙의제스처Spec소유와어댑터상주판정공시.md) | 제스처 판정 규칙의 제스처 Spec 소유와 어댑터 상주 판정 공시 | §24.1("element 선택 중 본문 long-press" · "실행층 모드 무관") · §24.9("hit 순서" · "두 진입점" · "핸들 위 tap · long-press" · "2-finger 승격 · 취소" · "Touch 전용") · §24.10("tap 사슬" · "핸들 위 다중 tap" · "미발생 다중 tap" 의 사슬 부분)이 판정을 [Gesture Spec](../gesture/docunote-gesture-spec.md) 의 해당 절을 지목하는 한 문장으로 두는 근거 — 제스처 판정 규칙과 엔진-어댑터 경계 계약(이벤트 합성 · 진입 라우팅 · 어댑터 상주 판정 · 액션 실행 의무 · 2-펌프)은 Gesture Spec 이 소유하고, 이 문서의 텍스트 선택 절은 명령 · 표면 측 규칙(지점 선택 명령과 결과 · 핸들 표시와 기하 · 선택 정렬과 확장 명령 · 잡기 오프셋 · 외부 소거 관측 · 단위 사상 · 낙하 처분)을 계속 소유하며 절 번호를 보존한다. 코드 대응도 같은 경계로 나뉘어 이 문서에는 명령 · 실행 · 표시 측 앵커만 남는다. 엔진이 입력 모드를 판독하는 배치([ADR-0014](../../Decisions/ADR-0014-제스처엔진presentation귀속.md))는 이 결정의 영향을 받지 않는다 |
| [ADR-0151](../../Decisions/ADR-0151-최근사용색행의좁은터치슬롯과팝업폭고정.md) | 색상 팔레트 최근 사용 색 행의 좁은 터치 슬롯 — 팝업 폭 216dp 고정 · 최근 행만 슬롯 36dp · 원 28dp | §29.2 의 결정 근거 — 팝업 폭을 최근 색 개수 · 표면과 무관하게 고정하고, 최근 행에 한해 [ADR-0020](../../Decisions/ADR-0020-색상스와치접근성계약.md) 의 48dp 슬롯 계약을 부분 대체해 슬롯 36dp · 간격 0 · 원 28dp 를 쓴다(그리드 · 인라인 행은 48dp 그대로) |
| [ADR-0152](../../Decisions/ADR-0152-커스텀색편집팝업과팝업닫힘시기록.md) | 커스텀 색 편집 팝업과 닫힐 때만 기록 — 편집기만 담은 카드 · 즉시 적용 · 닫힘 1회 = 기록 1건 · 트리거 아래 배치와 키보드 가림 | §29.3 의 기록 시점(편집 팝업이 닫힐 때의 마지막 확정값 1건 · 닫힘 통로 하나 · 일시정지 = 닫힘 · 사용한 색의 정의)과 §18.9 의 커스텀 색 편집 팝업 구성 · 즉시 적용 · 바깥 tap 판정 · 배치 · 키보드 가림 · 색상 코드 칸 붙여넣기의 결정 근거 — [ADR-0109](../../Decisions/ADR-0109-소프트키보드하강의세션즉시종료와서식표면IME중립화.md) 의 인라인 절 이관, [ADR-0147](../../Decisions/ADR-0147-색상팔레트최근사용색의절닫힘기록과앱전역RGB목록.md) 의 기록 시점, [ADR-0119](../../Decisions/ADR-0119-편집형claim획득의문서선택보존과색상코드유효값의선택범위즉시적용.md) 의 색상 코드 경로를 부분 대체한다 — 2항 확정 정의의 "색 고르기 면 제스처 종료" 는 [ADR-0174](../../Decisions/ADR-0174-시스템터치취소의진행조작비확정과소비표지단일판별.md) 가 손을 떼어 끝낸 제스처로 좁힌다(부분 대체) |
| [ADR-0153](../../Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회.md) | 색상 팔레트 두 팝업의 창 모달과 팔레트 IME 중립 철회 — 대화상자 창 하나 · 창 속성 일곱 · 편집형 양보 채널의 수명형 재사용 | §18.9 의 색상 팔레트 모달 창(창 형식 · 창 속성 · dim · 입력 차단 · 세션 · 선택 · 닫기 · back 순서), §18.2 의 컴포지션 수명형 양보, §18.3 · §18.7 의 창 예외, §18.8 의 모달 창 열림 경로와 양보 중 하강의 선택 보존, §24.5 back · 하강 · claim 행의 모달 창 처분의 결정 근거 — [ADR-0109](../../Decisions/ADR-0109-소프트키보드하강의세션즉시종료와서식표면IME중립화.md) 의 팔레트 IME 중립을 부분 역전하고, [ADR-0078](../../Decisions/ADR-0078-컨텍스트메뉴Popup의nonfocusable전역규약.md) · [ADR-0022](../../Decisions/ADR-0022-Editor기본focus재획득의편집형양보조건화.md) · [ADR-0105](../../Decisions/ADR-0105-IME세션활성축도입과focus유지세션토글HW무판독페이지밖tap종료.md) 의 해당 항을 부분 대체한다 |
| [ADR-0162](../../Decisions/ADR-0162-도형이미지배치경계의owner페이지사각형한정과포인터기준페이지전환.md) | 도형·이미지 배치 경계의 owner 페이지 사각형 한정과 포인터 기준 페이지 전환 | §30 의 배치 경계 규칙 · 이동의 벽(§30.1) · 포인터 기준 페이지 전환(§30.2) · 리사이즈·crop 의 초과량 비악화 판정(§30.3) · 놓는 순간 평행 이동(§30.4)과 §28.6 조작 중 표시 문면의 결정 근거(판정 입력의 잉크 경계는 [ADR-0168](../../Decisions/ADR-0168-배치판정입력의잉크경계와선폭반영.md), 리사이즈·crop 의 벽 따라 미끄러짐은 [ADR-0169](../../Decisions/ADR-0169-리사이즈crop벽따라미끄러짐의축기준1D풀이와튐없음보장.md) · [ADR-0171](../../Decisions/ADR-0171-crop벽따라미끄러짐의단일규칙적용과원본끝포화의창산식소유.md) 이 정한다) — [ADR-0145](../../Decisions/ADR-0145-폭이다른페이지의가로중심축정렬과페이지원점2D단일권위.md) 적용 형태 4항(중심 기준 재귀속 · 절대 위치 보존)을 부분 대체한다 |
| [ADR-0169](../../Decisions/ADR-0169-리사이즈crop벽따라미끄러짐의축기준1D풀이와튐없음보장.md) | 리사이즈·crop 의 벽 따라 미끄러짐 — 벽 쪽으로 미는 성분만 멈추는 축 기준 1D 풀이와 튐 없음 보장 | §30.3 의 결정 근거 — 벽에 닿으면 벽 쪽으로 미는 성분만 멈추고 다른 성분은 손가락을 따르며(뒤집힘 통과), 두 곳에 막히면 모서리에서 멈추고, 튀는 대신 드물게 뒤처지는 규칙([ADR-0167](../../Decisions/ADR-0167-리사이즈crop벽따라미끄러짐과허용영역2D투영.md) 을 대체 — ADR-0162 적용 형태 5항 부분 대체를 이어받음) |
| [ADR-0171](../../Decisions/ADR-0171-crop벽따라미끄러짐의단일규칙적용과원본끝포화의창산식소유.md) | crop 벽 따라 미끄러짐의 단일 규칙 적용 — 원본 끝 포화는 crop 창 산식이 맡는다 | §30.3 의 crop 이 도형·이미지 리사이즈와 같은 규칙 하나로 풀리고 source 끝은 crop rect 산식이 자르는 근거 · 뒤처짐 크기와 벽 이탈 조건 |
| [ADR-0172](../../Decisions/ADR-0172-문서위아래밖포인터의연속좌표와선택핸들도달성.md) | 문서 위·아래 밖 포인터의 연속 좌표와 선택 핸들 도달성 | §30.1 · §30.2 · §30.3 의 문서 밖 포인터(닿은 축만 멈춤 · 끝 페이지 band · 핸들 문서 밖 조작), §26.5 의 문서 밖 핸들만 · 본체 제외, §24.5 ① 의 선택 핸들 예외 — [ADR-0122](../../Decisions/ADR-0122-선택element의pageagnostic조작도달성과첫선택의페이지사각형한정.md) 1 · 4항(핸들 판정) · [ADR-0127](../../Decisions/ADR-0127-그리기drag의owner기준연속사상과페이지사각형시작게이트.md) 1항 부분 대체 |
| [ADR-0168](../../Decisions/ADR-0168-배치판정입력의잉크경계와선폭반영.md) | 배치 판정 입력의 잉크 경계와 선 폭 반영 | §30 본문의 판정 입력(잉크 경계) · §30.6 스타일 변경 커밋의 결정 근거(ADR-0162 적용 형태 1 · 2 · 6 · 7항 · ADR-0163 1항 부분 대체) |
| [ADR-0165](../../Decisions/ADR-0165-이미지삽입의탭배치모드와누른페이지대상.md) | 이미지 삽입의 탭 배치 모드와 누른 페이지 대상 | §5.2 · §11.1 의 `AddOverlay.Target` 이 공급형 하나인 근거 — 이미지 삽입 대상은 사용자가 배치 모드에서 누른 페이지라, 도메인이 dispatch 시점에 커서 표시 페이지를 해상하는 갈래를 두지 않는다([ADR-0037](../../Decisions/ADR-0037-커서페이지식별자소거와소비시점산출계약.md) 2항의 그 갈래 · [ADR-0110](../../Decisions/ADR-0110-파괴적명령대상의표시페이지산출이affinity를따름.md) 1항 대체). §24.5 의 이미지 배치 모드 진입 행(진입 정리)의 근거이기도 하다. 배치 규칙의 정본은 [Image Spec](../image/docunote-image-spec.md) §12 |
| [ADR-0174](../../Decisions/ADR-0174-시스템터치취소의진행조작비확정과소비표지단일판별.md) | 시스템 터치 취소의 진행 조작 비확정과 소비 표지 단일 판별 | §18.9 바깥 tap(시스템 취소는 tap 아님) · 색상 코드 칸의 확정 규칙 문면, §29.3 확정 정의(손을 떼어 끝낸 색 고르기 면 제스처 — 시스템 취소면 끌기 전 값), §22 "커스텀 색 편집 팝업" 용어, §10.2.2 · §11.5 두께 Slider 의 커밋(시스템 취소면 emit 없음)의 결정 근거. 판별 · 캔버스 처분의 정본은 [Gesture Spec](../gesture/docunote-gesture-spec.md) §4.3 |
| [ADR-0163](../../Decisions/ADR-0163-용지변경시도형이미지페이지안밀어넣기와손글씨로드무보정.md) | 용지 변경 시 도형·이미지 페이지 안 밀어 넣기와 손글씨·로드 무보정 | §26.5 · §30.5 · §8.6.1 의 용지 변경 처분(같은 명령 안 평행 이동 · 손글씨 무보정 · Undo 1회 복원 · 로드 무보정)의 결정 근거 |
| [ADR-0164](../../Decisions/ADR-0164-페이지설정변경항목의되돌림대상페이지전체우선.md) | 페이지 설정 변경 항목의 되돌림 대상 — 페이지 전체 우선 | §30.5 의 되돌림 강조 문장의 결정 근거 — 대상 선택 순서의 계약 정본은 [renderer Spec](../renderer/docunote-renderer-spec.md) §23.2 다 |
| [ADR-0173](../../Decisions/ADR-0173-색상팔레트스포이드의효과없는문서색과팔레트창안카드.md) | 색상 팔레트 스포이드 — 효과 없는 문서 색 · 팔레트 창 안 세 번째 카드 · 페이지만 · 끌기와 돋보기 · 고른 뒤 격자 복귀 · 최근 색 기록 | §18.9 스포이드 카드 항목(원천 · 표시 · 고르기 입력 · 적용 · 복귀 · 취소)과 창 · 세 카드 문면, §24.5 편집형 claim 획득 행의 서식 표면 열거와 back 행의 스포이드 카드 처분(팝업으로 한 단계), §29.3 기록 대상 셋째 행, §29.1 의 "스포이드" 항목, §22 의 스포이드 카드 · 세 카드 용어의 결정 근거 — [ADR-0153](../../Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회.md) 1 · 2 · 3 · 9 · 10 · 11항(스포이드 카드에 한해)과 [ADR-0147](../../Decisions/ADR-0147-색상팔레트최근사용색의절닫힘기록과앱전역RGB목록.md) 5항을 부분 대체한다 — 고르기 입력의 "다른 포인터는 버린다" 는 [ADR-0175](../../Decisions/ADR-0175-스포이드고르기도중두번째포인터가닿은제스처의무효.md) 가 두 번째 포인터가 닿은 gesture 의 무효로 바꾼다(부분 대체) |
| [ADR-0175](../../Decisions/ADR-0175-스포이드고르기도중두번째포인터가닿은제스처의무효.md) | 스포이드 고르기 도중 두 번째 포인터가 닿은 제스처의 무효 | §18.9 스포이드 카드 고르기 입력의 두 번째 포인터 처분(그 gesture 는 고르기가 아니다 — 돋보기를 거두고 카드에 남으며 모든 포인터가 떨어진 뒤 다시 고른다)과 §22 스포이드 카드 용어의 결정 근거 — [ADR-0173](../../Decisions/ADR-0173-색상팔레트스포이드의효과없는문서색과팔레트창안카드.md) 5항의 "그 동안 다른 포인터는 버린다" 를 부분 대체한다 |
| [ADR-0187](../../Decisions/ADR-0187-선택범위서식의툴바표시와혼합규칙.md) | 선택 범위 서식의 툴바 표시와 혼합 규칙 — 범위 요약 · 섞이면 토글 꺼짐 · 크기 빈 칸 · 색 정해진 색 없음, 토글은 한 필드 | §11.4 툴바 서식 표시(선택 범위 요약 · 혼합 사상 · 단일 필드 토글)와 §18.9 공유 색 선택 표면의 "현재 색 없음" 상태의 결정 근거 |
| [ADR-0267](../../Decisions/ADR-0267-여러문단선택의정렬줄간격표시는모두같을때만보이고섞이면꺼짐빈칸이다.md) | 여러 문단 선택의 정렬 · 줄 간격 표시는 모두 같을 때만 보이고 섞이면 꺼짐 · 빈 칸이다 | §11.4.5 의 문단 서식 표시 규칙과, 적용(§4.3.2 `ApplyParagraphFormat`)과 표시가 같은 범위 함수 `paragraphFormatTargets` 를 쓰는 근거 |
| [ADR-0268](../../Decisions/ADR-0268-HOME탭앵커열기의줄간격칸편집중값제자리확정.md) | HOME 탭 앵커 열기는 줄 간격 칸의 편집 중 값을 focus 를 놓지 않고 그 자리에서 확정한다 | §18.9 의 HOME 탭 글꼴 크기 앵커 · 줄 간격 프리셋 버튼이 열릴 때 줄 간격 칸의 편집 중 값을 focus · 양보 · 선택을 유지한 채 확정하는 규약의 결정 근거 — [ADR-0113](../../Decisions/ADR-0113-편집형필드focus중앵커열기확정과색상코드필드유효값즉시확정.md) 의 글꼴 크기 앵커 제외 항을 HOME 탭에 한해 부분 대체 |
| [ADR-0271](../../Decisions/ADR-0271-편집형칸편집중문서조작이탈은조작이커서를옮기기전에칸의편집을확정한다.md) | 편집형 칸 편집 중 문서 조작 이탈은 조작이 커서 · 선택을 옮기기 전에 칸의 편집을 확정하고, 확정 대상은 편집을 시작할 때의 선택이다 | §18.2 문서 조작 직전 확정 · §9.5 · §18.8 tap 행 · §24 훅 표 · §26.4 blur 원인 — 입력 계층의 `onSelectionChanging` 이 텍스트 · element · 획 조작 직전에 편집형 칸을 확정하고 선택 핸들 잡기 · 끌기는 확정하지 않는 근거 |
| [ADR-0273](../../Decisions/ADR-0273-칸확정뒤텍스트좌표조작은화면에그려진확정전레이아웃으로위치를해석한다.md) | 편집형 칸 확정이 레이아웃을 바꾼 뒤의 텍스트 좌표 조작은 화면에 그려진 확정 전 레이아웃으로 위치를 해석한다 — 좌표 명령이 해석 기준 문서를 싣는다 | §24.1 "해석 기준 문서" · §24.10 사슬 첫 tap 의 해석 문서 · §18.2 문서 조작 직전 확정 · §11.1 · §13.5 좌표 명령의 `basis` — 입력 계층이 화면에 그려진 문서를 싣고 엔진이 그 문서로 hit · 글자 box · 경계를 판정하는 근거 |
| [ADR-0274](../../Decisions/ADR-0274-도형이미지회전은화면상각도를90도배수에자석형으로붙이고Shift와설정으로끈다.md) | 도형 · 이미지 회전은 화면상 각도를 90° 배수에 자석형으로 붙이고 Shift 와 설정으로 끈다 | §34 전체(목표 · 허용각 · 자석형 · 화면상 각도 기준 · 잡는 순간 · Shift · 설정 · grab 기준 재계산 · [0, 360) 정규화)의 결정 근거 — 같은 각도로 돌아와 놓은 회전의 커밋 생략(§34.4)은 "변환이 없었으면 dispatch 하지 않는다" 는 기존 규칙을 회전에서 지키는 것이다 |
| [ADR-0276](../../Decisions/ADR-0276-이미지자르기모드의회전은croprect를돌리고이미지는화면에고정하며croprect드래그는source안에서옮긴다.md) | 이미지 자르기 모드의 회전은 crop rect 를 돌리고 이미지는 화면에 고정하며, crop rect 드래그는 source 안에서 옮긴다 | §34.5 자르기 모드 crop rect 회전의 이미지 축 스냅 · 로그, §27.4 crop 핸들 집합의 회전 핸들, §30.3 crop rect 이동 · 기운 source 포화 · crop rect 회전의 조작 중 무clamp, §30.4 회전 핸들을 놓는 순간 페이지 안 평행 이동 |
| [ADR-0278](../../Decisions/ADR-0278-화면dim은테마scrim에두단계농도를씌운정의하나와구멍뚫기그리기하나로둔다.md) | 화면 dim 은 테마 scrim 에 두 단계 농도를 씌운 정의 하나와 구멍 뚫기 그리기 하나로 둔다 | §18.9 색상 팔레트 모달 창 · 스포이드 카드의 dim 이 화면 dim 1단계를 쓰는 근거, §27.1 crop 마크 뒤 원 |
| [ADR-0188](../../Decisions/ADR-0188-화면이탈동기flush유지와저장사슬잠금구간의Main비의존.md) | 화면 이탈 동기 flush 유지와 저장 사슬 잠금 구간의 Main 비의존 | §12.1 `I-EE10` · §12.2 의 결정 근거 — 화면 이탈 flush 의 `runBlocking` 동기 저장을 유지하고(비동기화 · 대기 상한은 기각), 그 대기가 반드시 끝나도록 저장 사슬의 두 잠금(자동 저장 `saveMutex` · Library 저장소 잠금)의 획득 대기 · 보유 · 해제를 잠금 소유자가 Main 밖 디스패처에서 실행한다. 저장 사슬에 새로 놓인 복구 스냅샷 저장소 잠금도 같은 규칙을 따른다([Library Spec](../library/docunote-library-spec.md) `LIB-INV18`) |
| [ADR-0189](../../Decisions/ADR-0189-저장로드실패문면의표면별진단수준과분류운반.md) | 저장 · 로드 실패 문면의 표면별 진단 수준과 분류 운반 | §12.3 · §21.3 · §21.3.1 · §21.6 ① 의 실패 원인(`SavingState.Error.reason` · 마커 · 사이드카 meta) 운반과 표면별 문면 — Snackbar 분류 문면만, 상세 다이얼로그 · 복구 제안은 진단 코드 병기 |
| [ADR-0192](../../Decisions/ADR-0192-IME조합갱신의단일대체명령과조합중서식변경의조합구간즉시적용.md) | IME 조합 갱신의 단일 대체 명령과 조합 중 서식 변경의 조합 구간 즉시 적용 | §31 전체(I-EE11 대체 서식 승계 · I-EE12 조합 구간 판정 · 재기준선), §2.3.2 I-DIFF3, §4.3.3.2 대체 명령의 대기 서식 소비, §4.3.3.3 해제 표, §4.3.3.5 조합 중 서식 변경(팔레트 창 색은 다음 입력부터), §25.3 재기준선 지점 ③ 의 결정 근거 |
| [ADR-0193](../../Decisions/ADR-0193-IME조합구간표지의화면전용레이어와caret동형밑줄.md) | IME 조합 구간 표지의 화면 전용 레이어와 caret 동형 밑줄 | §32 전체(I-EE13 표지 대상 = 조합 중 서식 적용과 같은 판정 · 같은 관측 커서 범위 · 줄 박스 아래 끝 · caret 과 같은 색 · 두께 · 화면 전용 레이어 · 매체 비출력)와 §9.2 · §22 "조합 구간 표지" 의 결정 근거 |
| [ADR-0196](../../Decisions/ADR-0196-편집창focus진입의IME기본소유자리다이렉트.md) | 편집 창 focus 진입의 IME 기본 소유자 리다이렉트 | §18.1 빈 focus 진입 배정(진입 리다이렉트) · §18.3 불변식의 키보드 모드 refocus 구간 성립 · §18.5 진입 판정 · 진입 홀더 행 · §22 "진입 리다이렉트" 의 결정 근거 — 재획득 규약(ADR-0022)을 대체하지 않고 빈 focus 진입에 같은 판정식을 동기로 적용한다 |
| [ADR-0197](../../Decisions/ADR-0197-레거시텍스트필드의상태기반예방전환과붙여넣기되울림종결.md) | 레거시 텍스트 필드의 상태 기반 예방 전환과 붙여넣기 되울림 종결 | §26.4 "붙여넣기는 되돌아가지 않는다" 의 결정 근거 — mm 필드를 상태 기반 필드로 바꿔 붙여넣기와 IME 명령이 한 상태를 편집하게 한다 |
| [ADR-0200](../../Decisions/ADR-0200-페이지배열축의선택과영속과전환.md) | 페이지 배열 축(상하 · 좌우)의 선택 · 영속 · 전환 | §18.5 페이지 사각형 한 축 술어 행 · §18.8 · §22 · §24.5 의 페이지 밖 tap(여백 tap ①)이 "문서 주축 범위 밖 · 교차축 회색" 으로, §26.5 · §30.1 · §30.2 · §30.3 의 문서 밖 포인터와 포인터 band 가 주축 기준으로 서술되는 근거 — 좌우 배열은 상하 배열의 거울이다(주축 원점은 앞 페이지 주축 길이의 누적, 교차축 원점은 문서 최대 교차축 길이의 중심축 정렬). §9.4 페이지 전환은 대상 page 를 주축 가운데에 두고 교차축 위치와 배율을 보존한다. 배열 축의 선택 · 저장 · 전환 표면은 본 문서의 영역이 아니다 — 배치 · 좌표 산출의 정본은 [Renderer Spec](../renderer/docunote-renderer-spec.md), 편집 진입의 유효 축 해상과 더보기 메뉴는 [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md), 문서별 값은 [Library Spec](../library/docunote-library-spec.md), 앱 기본값은 [Preferences Spec](../preferences/docunote-preferences-spec.md) 이 소유한다. 방향 전환은 편집 명령이 아니다 — `EditorViewModel.dispatch` · Undo · 자동 저장과 무관하다 |
| [ADR-0211](../../Decisions/ADR-0211-이름변경재기록의복구사이드카계보이월.md) | 이름 변경 재기록의 복구 사이드카 계보 이월 | §21.4 · §21.4.1 · §21.5 — Library 이름 변경이 미선택 사이드카를 지우지 않는 근거(재기록의 계보 이월)와, 복구 채택 뒤 첫 저장이 항목 표시명을 manifest 에 싣는 근거. 포트 연산의 정본은 [Library Spec](../library/docunote-library-spec.md) §9.3 이고, Editor 쪽 소비 계약(§21.2)은 바뀌지 않는다 |
| [ADR-0212](../../Decisions/ADR-0212-편집저장의저장소잠금편입과항목반영.md) | 편집 저장의 저장소 잠금 편입과 항목 반영 | §12.2 — 화면 이탈 flush 가 기다리는 Library 저장소 잠금 구간이 편집 저장 전체(항목 조회 · 본문 쓰기 · 인덱스 저장)인 근거. 잠금의 실행 위치 규칙(ADR-0188 · `I-EE10`)은 바뀌지 않는다. 편집 저장의 잠금 범위 · 항목 반영 · 취소 처분의 정본은 [Library Spec](../library/docunote-library-spec.md) LIB-INV15 · §10.2 다 |
| [ADR-0214](../../Decisions/ADR-0214-손가락펜손가락의시간거리의도판정.md) | 손가락 펜 손가락의 시간 · 거리 의도 판정 | §18.8 손글씨 · 지우개 비활성 행의 놓음 · 소멸 계기(판정으로 거둔 획 · 커서 제외 — ADR-0105 부분 대체)와 §24.5 잉크 스트로크 시작 행의 직행 예외 — 판정 규칙 정본 [Gesture Spec](../gesture/docunote-gesture-spec.md) §17 |
| [ADR-0218](../../Decisions/ADR-0218-Undo이력원본의메모리보유와Undo깊이상한.md) | Undo 이력 원본의 메모리 보유와 Undo 깊이 상한 | §10.5 깊이 상한(`I-EE14`)의 결정 근거 — 이력이 쥔 옛 원본은 메모리에 두고 항목 수에 상한을 둔다. 값의 정본은 Undo 스택 상수 하나다 |
| [ADR-0221](../../Decisions/ADR-0221-원본조회는렌더매체문맥이운반한다.md) | 원본 조회는 렌더 매체 문맥이 운반한다 | §11.2 의 `installDocument` · `installRecoveredDocument` 가 문서와 함께 본문 저장소를 받고, ViewModel 이 지금 설치된 저장소로 위임하는 고정 인스턴스(`bodies` · `bodyPinning`)를 내놓으며, §12.1 자동 저장이 지금 설치된 저장소의 보유를 얻어 원본을 찾는 근거 |
| [ADR-0224](../../Decisions/ADR-0224-저장은메모리에있는원본을새로부호화하고메모리에없는원본만옮겨쓴다.md) | 저장은 메모리에 있는 원본을 새로 부호화하고 메모리에 없는 원본만 옮겨 쓴다 | §12.1 저장 시도가 편집 세션 저장소의 보유를 하나 더 얻어 저장에 넘기고, §12.2 화면 이탈 flush 가 보유를 예약하는 근거 — 메모리에 없는 원본은 열린 컨테이너에서 옮겨 쓰므로 저장 동안 컨테이너가 열려 있어야 한다 |
| [ADR-0217](../../Decisions/ADR-0217-원본상주범위와LOD표시.md) | 원본 상주 범위와 LOD 표시 | §33 편집 세션의 원본 상주 — 보이는 페이지는 언제나 원본, 그 밖은 거리순으로 예산까지, 고정 원본은 내리지 않음, 원본이 없을 때만 LOD(화면 이미지는 원본 비트맵 준비 전에도 LOD — ADR-0247 이 부분 대체) |
| [ADR-0225](../../Decisions/ADR-0225-원본상주바이트예산은힙상한의16분의1.md) | 원본 상주 바이트 예산은 힙 상한의 1/16 | §33 예산 값의 근거 |
| [ADR-0226](../../Decisions/ADR-0226-편집화면진입은전본문항목을검증만하고손상이면열지않는다.md) | 편집 화면 진입은 전 본문 항목을 검증만 하고 손상이면 열지 않는다 | §33 진입이 원본을 메모리에 올리지 않고 검증만 하는 근거, §21 복구 진입이 다시 검증하지 않는 것과 함께 |
| [ADR-0231](../../Decisions/ADR-0231-상주재계획계기는원본구성변화와저장소의고정전환신호다.md) | 상주 재계획 계기는 원본 구성 변화와 저장소의 고정 전환 신호다 | §33.1 계기 — 텍스트 · 서식 편집은 계획하지 않고, 저장 재결선 뒤에는 입력 없이 계획한다 |
| [ADR-0232](../../Decisions/ADR-0232-상주계획은지연계획과저장소세대로검증하는페이지기억을쓴다.md) | 상주 계획은 지연 계획과 저장소 세대로 검증하는 페이지 기억을 쓴다 | §33.1 계획 · 기억 행 — 방문 페이지만 무게를 묻고, 세대가 기대값일 때만 기억을 쓰며, 내릴 것이 생길 수 있을 때만 축출 |
| [ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) | 페이지 단위 명령의 대상은 사이드바 하이라이트 페이지 | §8.1(새 페이지 삽입 anchor)·§8.6.4(LAYOUT 대상)·§8.7 도입·§8.7.1(삭제 대상)·§8.7.7(게이트 대상)·§11.2(`highlightedPageId` · `deletePageTarget` · `currentPageSettings`)·흐름 횡단 표의 "페이지 단위 명령" 행·§24.8(전체 선택은 커서 기준 유지)의 결정 근거 — 대상은 커서 · selection 이 아니라 화면이 통지하는 하이라이트 페이지이고, EphemeralPage 하이라이트에서 삭제는 그 밴드, LAYOUT · 삽입은 그 소유 PermanentPage 다 |
| [ADR-0234](../../Decisions/ADR-0234-페이지명령뒤커서보존과적용전화면중앙자리유지.md) | 페이지 명령 뒤 커서 보존과 적용 전 화면 중앙 자리 유지 | §8.7.5(지워지지 않는 커서는 같은 글자 앞에)·§8.6.4 말미 · §8.7.5 말미(화면 유지)·§11.2(`viewportHoldRequest`)의 결정 근거 — 배치 계약의 정본은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §20.4 8 항 ⑩ · §24.8 |
| [ADR-0247](../../Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md) | 편집 화면 원본 이미지 비트맵은 그리기 밖에서 디코드하고 준비 전에는 LOD 를 그린다 | §33.2 화면 렌더(원본이 오른 뒤에도 원본 비트맵 준비 전에는 LOD) · 색상 팔레트 스포이드(원본 비트맵 준비 대기) |
| [ADR-0253](../../Decisions/ADR-0253-앱매니페스트에largeHeap을선언한다.md) | 앱 매니페스트에 largeHeap 을 선언한다 | §33.1 예산 행의 입력 값 — 힙 상한(`Runtime.maxMemory()`)이 기기의 큰 힙 상한이라, 기본 상한이 더 작은 기기에서 예산이 선언 전보다 크다 |
| [ADR-0254](../../Decisions/ADR-0254-pagelocal좌표를content픽셀에놓는위치계산은공개위치합성함수하나가맡는다.md) | page-local 좌표를 content 픽셀에 놓는 위치 계산은 공개 위치 합성 함수 하나가 맡는다 | §24.3 선택 하이라이트 fragment rect 가 위치 합성 함수로 page 원점 위 content px 에 놓이는 근거와 §2.5 Outbound 의 위치 합성 행 |
| [ADR-0258](../../Decisions/ADR-0258-편집엔진공개인터페이스는프로덕션소비자가쓰는멤버로한정하고UndoRedo는명령실행으로만들어간다.md) | 편집 엔진 공개 인터페이스는 프로덕션 소비자가 쓰는 멤버로 한정하고 Undo · Redo 는 명령 실행으로만 들어간다 | §13.1 · §13.5 의 10멤버 표면, §3.3(caret 질의는 소비자가 LayoutEngine 에 직접), §24.8(선택 인지 표시 페이지는 엔진 내부 합성)의 결정 근거 |
| [ADR-0259](../../Decisions/ADR-0259-Run분할산식은공용함수하나가맡고서로게이트경계보정은호출자가경계정책인자로고른다.md) | Run 분할 산식은 공용 함수 하나가 맡고 서로게이트 경계 보정은 호출자가 경계 정책 인자로 고른다 | §2.5 Outbound 의 공용 Run 분할 행 — 문단 분할은 코드 유닛 경계(`RunSplitBoundary.CodeUnit`)로 가른다. §4.3.1 의사코드 단계 이름과의 구별 |
| [ADR-0260](../../Decisions/ADR-0260-편집명령의실행속성은편집엔진의전수분기하나가소유하고명령타입에두지않는다.md) | 편집 명령의 실행 속성은 편집 엔진의 전수 분기 하나가 소유하고 명령 타입에 두지 않는다 | §4.1.4 선택 대체 대상 · §10.2 Undo 기록과 연속 입력 묶음 · §24 선택 명령의 Undo · buffer 행이 서술하는 속성의 소유처(`EditorCommand.traits()` — `else` 없는 전수 분기라 새 명령의 속성 누락이 컴파일 오류) |
| [ADR-0281](../../Decisions/ADR-0281-수식은텍스트흐름안의원자이고인라인은대체문자1자블록은수식하나의문단이며수식끼리독립이다.md) | 수식은 텍스트 흐름 안의 원자이고 인라인은 대체 문자 1 자, 블록은 수식 하나의 문단이며 수식끼리 독립이다 | §35.1 · §35.2(수식 Run 병합 제외 · 경계 입력) · §35.3(수식에 쓰는 문자 서식은 글자 크기 · 색뿐) · §35.5(단어 선택은 수식 하나) · §36(블록 수식은 수식 하나의 문단) |
| [ADR-0282](../../Decisions/ADR-0282-수식은편집패널에서넣고고치며조판은패널미리보기단계에서끝내레이아웃과편집명령이엔진을기다리지않는다.md) | 수식은 편집 패널에서 넣고 고치며 조판은 패널 미리보기 단계에서 끝내 레이아웃과 편집 명령이 엔진을 기다리지 않는다 | §35.1(명령은 조판이 끝난 조각을 받는다) · §35.4(예외 — 글자 크기 서식의 명령 안 재조판). "확정하면 넣는다" 항은 [ADR-0289](../../Decisions/ADR-0289-수식편집패널은성공한조판마다문서에반영하고패널세션을되돌리기한단위로묶는다.md) 가 성공한 조판마다 반영으로 부분 대체한다(§35.7) · §37.2(조각 넣기도 조판하지 않는다 — 붙여넣기 준비가 명령 밖에서 채운다, §37.4) |
| [ADR-0283](../../Decisions/ADR-0283-수식이섞인선택의복사는한클립에앱전용표현과평문typst소스를함께싣는다.md) | 수식이 섞인 선택의 복사는 한 클립에 앱 전용 표현과 평문 typst 소스를 함께 싣는다 | §24.2(평문 파생) · §24.4(복사 · 붙여넣기 실동작) · §37 |
| [ADR-0287](../../Decisions/ADR-0287-결과가없거나무효인수식은편집화면열기에서만채우고다음편집저장에싣는다.md) | 결과가 없거나 무효인 수식은 편집 화면 열기에서만 채우고 다음 편집 저장에 싣는다 | §35.6(편집 화면 열기 · 복구 읽기의 채움 — 문서 값만 바꾸고 저장하지 않는다). 대상은 문서에 든 수식이다 — 문서에 들어가기 전 클립보드 조각의 채움은 §37.4 의 붙여넣기 준비다 |
| [ADR-0288](../../Decisions/ADR-0288-블록수식문단은커서자리에넣고안의입력은이웃새문단으로보내며경계병합은빈쪽만지우고서식은넣은자리서식에서가운데정렬로둔다.md) | 블록 수식 문단은 커서 자리에서 나눠 넣고 그 안에서 친 글자는 이웃 새 문단으로 보낸다 | §36 전체(넣는 자리 · 문단 서식 · 안의 입력 · 나누기 · 경계 병합 · 범위 접합) |
| [ADR-0289](../../Decisions/ADR-0289-수식편집패널은성공한조판마다문서에반영하고패널세션을되돌리기한단위로묶는다.md) | 수식 편집 패널은 성공한 조판마다 문서에 반영하고 패널 세션을 되돌리기 한 단위로 묶는다 | §35.7(편집 위치 카드 · 실시간 반영 · 취소 없음 · 닫힘 처분) · §35.1(전환) · §10.6(세션 묶음) · §18.2 · §18.7(패널 창의 양보 · focus 예외) |
| [ADR-0290](../../Decisions/ADR-0290-수식box안손가락tap은caret을놓지않고그수식의편집패널을연다.md) | 수식 box 안 손가락 tap 은 caret 을 놓지 않고 그 수식의 편집 패널을 연다 | §24.10(단일 tap 즉시 배치의 예외) · §35.7(진입) |
| [ADR-0291](../../Decisions/ADR-0291-수식편집패널이앱안에서닫히면연시점에켜져있던문서입력세션을다시켠다.md) | 수식 편집 패널이 앱 안에서 닫히면 연 시점에 켜져 있던 문서 입력 세션을 다시 켠다 | §18.8(Inactive → Active 표의 패널 닫힘 행 · 편집형 claim 획득 행의 예외) |
| [ADR-0292](../../Decisions/ADR-0292-수식편집패널이열린동안편집화면크기를연순간그대로고정해키보드로줄지않게한다.md) | 수식 편집 패널이 열린 동안 편집 화면 크기를 연 순간 그대로 고정해 키보드로 줄지 않게 한다 | §35.7(세션 · 선택 · 카드 배치 — 열린 동안 문서 · 카드 고정) |
| [ADR-0293](../../Decisions/ADR-0293-수식이섞인선택의앱전용표현은클립설명의extras에싣는다.md) | 수식이 섞인 선택의 앱 전용 표현은 클립 설명의 extras 에 싣는다 | §24.4(복사 · 붙여넣기 — extras 키 · 평문 재시도 · 같은 클립 해독 · 평문 대조) · §37.5 |
| [ADR-0294](../../Decisions/ADR-0294-붙여넣은수식은복사한수식의서식을유지하고같이붙인텍스트는넣는자리서식을따른다.md) | 붙여 넣은 수식은 복사한 수식의 서식을 유지하고 같이 붙인 텍스트는 넣는 자리 서식을 따른다 | §24.2(조각의 수식 서식) · §37.3 |
| [ADR-0295](../../Decisions/ADR-0295-수식이든조각의붙여넣기는작업스레드에서준비하고메인에서적용한다.md) | 수식이 든 조각의 붙여넣기는 작업 스레드에서 준비하고 메인에서 적용한다 | §37.4(준비 · 적용 · 진입 기준 · IME 규율) |
| [ADR-0296](../../Decisions/ADR-0296-붙여넣기표현의조판결과는해독때구조를검사하고어긋난결과만버려다시조판한다.md) | 붙여넣기 표현의 조판 결과는 해독 때 구조를 검사하고 어긋난 결과만 버려 다시 조판한다 | §37.5 |
| [ADR-0297](../../Decisions/ADR-0297-지우개한번의문지르기를되돌리기한단위로묶는다.md) | 지우개 한 번의 문지르기를 되돌리기 한 단위로 묶는다 | §10.7(지우개 group — 여는 때 · 모든 끝에서 확정 · 소유자 판정) · §10.2.1(`RemoveOverlay` 행) · §10.1(소유자 질의) |
| [ADR-0298](../../Decisions/ADR-0298-올가미는입력모드이고올가미모드에서스타일러스는언제나올가미를그리며선택조작은손가락이한다.md) | 올가미는 입력 모드이고 올가미 모드에서 스타일러스는 언제나 올가미를 그리며 선택 조작은 손가락이 한다 | §38.2 · §18.8(올가미 도구 선택 행) |
| [ADR-0299](../../Decisions/ADR-0299-올가미는보이는잉크에일부라도걸친element를고르고종류필터는후보술어로만작동한다.md) | 올가미는 보이는 잉크에 일부라도 걸친 element 를 고르고 종류 필터는 후보 술어로만 작동한다 | §38.3 |
| [ADR-0300](../../Decisions/ADR-0300-묶음선택은한페이지소유이며이동은비악화벽과포인터기준페이지전환을따르고변경은다건원자명령하나다.md) | 묶음 선택은 한 페이지 소유이며 이동은 비악화 벽과 포인터 기준 페이지 전환을 따르고 변경은 다건 원자 명령 하나다 | §38.1 · §38.4 · §30(손글씨 묶음 이동 문면) |
| [ADR-0301](../../Decisions/ADR-0301-element클립보드는앱안문서간이고시스템클립보드표지로최신클립을가른다.md) | element 클립보드는 앱 안 문서 간이고 시스템 클립보드 표지로 최신 클립을 가른다 | §38.5 · §38.6 · §24.4(Caret 붙여넣기 · 표지 클립 처분) · §18.8(element 경로 키) · §28.3(단일 메뉴 잘라내기 · 복사) |
| [ADR-0302](../../Decisions/ADR-0302-묶음이동미리보기는grab시점기하를한번기록하고레이어이동으로옮기며비용은같은문서단일element끌기대비로판정한다.md) | 묶음 이동 미리보기는 grab 시점 기하를 한 번 기록하고 레이어 이동으로 옮기며 비용은 같은 문서 단일 element 끌기 대비로 판정한다 | §38.4 미리보기 값(잡은 element + 변위) · §38.7 이동 중 표시(원천 자리 한 번 그리기 · 레이어 이동) |
| [ADR-0305](../../Decisions/ADR-0305-올가미경로의시작창은시간만으로닫고손가락의페이지밖시작은시작창동안처분을미룬다.md) | 올가미 경로의 시작 창은 시간만으로 닫고, 손가락의 페이지 밖 시작은 시작 창 동안 처분을 미룬다 | §38 올가미 모드의 두 손가락 확대 · 이동이 선택을 지키는 조건(판정 규칙 정본은 Gesture Spec §9.2) |
| [ADR-0306](../../Decisions/ADR-0306-획잉크경계는LOD렌더곡선의제어점상한으로element만으로산출한다.md) | 획 잉크 경계는 LOD 렌더 곡선의 제어점 상한으로 element 만으로 산출한다 | §38 묶음 경계(합집합 잉크 경계)의 획 몫 |
| [ADR-0307](../../Decisions/ADR-0307-고른획의페이지밖몫은묶음선택층이같은잉크로그린다.md) | 고른 획의 페이지 밖 몫은 묶음 선택 층이 같은 잉크로 그린다 | §38.7 표시 — 이동 중 본체 무clip · 멈춘 묶음의 페이지 밖 몫 |
| [ADR-0308](../../Decisions/ADR-0308-element조작이페이지벽에막히면막힌변의접촉구간을파랑네온으로잠깐밝힌다.md) | element 조작이 페이지 벽에 막히면 막힌 변의 접촉 구간을 파랑 네온으로 잠깐 밝힌다 | §39 전체(막힌 변 · 막힘 상태 · 표시) · §30 머리 · §38.4 막힘 표시 문장 |
| [ADR-0309](../../Decisions/ADR-0309-도형그리기끝점clamp는배치산식한함수가하고사각형clamphelper는domain에둔다.md) | 도형 그리기 끝점 clamp 는 배치 산식 한 함수가 하고 사각형 clamp helper 는 domain 에 둔다 | §30 머리의 그리기 끝점 clamp 소유 문장 · §39.1 그리기 끝점의 막힌 변 |
| [ADR-0310](../../Decisions/ADR-0310-편집화면의이웃페이지사이에간격을두고간격안포인터는가까운페이지의사각형밖으로처분한다.md) | 편집 화면의 이웃 페이지 사이에 간격을 두고, 간격 안 포인터는 가까운 페이지의 사각형 밖으로 처분한다 | §18.5 페이지 사각형 한 축 술어 행의 주축 간격 표지 · §18.8 · §22 · §24.5 의 페이지 밖 tap(여백 tap ①)의 세 번째 형상 페이지 간격, §24.10 · §35.7 수식 tap 의 사각형 밖 선판정, §30.1 · §30.2 의 간격 안 끌기와 band, §39.3 이웃 페이지를 마주한 변의 빛 |

---

## 18. Focus 계약 [계약]

Editor 화면은 화면에 보이지 않는 1dp 크기 텍스트 필드(§9.1 이 IME 통로로 규정하는 invisible BasicTextField)를 **IME 기본 focus 소유자**로 둔다. 이 절은 그 소유자가 focus 를 잃었다가 되찾는 조건(§18.1)과, 그 조건을 편집형 입력 필드가 규정하는 방식(§18.2), 문서 키 라우팅의 불변식 일반화(§18.3), 키 이벤트 처리와의 결합(§18.4)을 규정한다. 결정 근거는 [ADR-0022](../../Decisions/ADR-0022-Editor기본focus재획득의편집형양보조건화.md) 가, focus 가 빈 순간의 첫 진입 배정(§18.1)은 [ADR-0196](../../Decisions/ADR-0196-편집창focus진입의IME기본소유자리다이렉트.md) 가 소유하며, 본 절은 계약 서술만 담는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:EditorScreen`.

### 18.1 IME 기본 focus 소유자와 조건부 재획득 (reclaim) [계약]

invisible BasicTextField(§9.1 이 IME 통로로 규정하는 필드)는 화면 진입 시 최초로 focus 를 점유하고, 이후 focus 를 잃으면 조건부로 되찾는다 — 이 되찾음을 **재획득 (reclaim)** 이라 부른다. 재획득은 무조건이 아니라, 편집 화면 안에 **편집형 양보 (claim) 신호**를 올리고 있는 필드가 하나도 없을 때만 발화한다. 판정식은 `shouldReclaimImeFocus(imeHasFocus: Boolean, editableFocusClaims: Int): Boolean = !imeHasFocus && editableFocusClaims == 0` 이며, 이 함수 1개가 재획득 여부의 유일한 정의처다 (§18.5 SSoT 표).

재획득의 조건화 대상은 이 자동 재요청 1경로뿐이다. 다음 두 경로는 조건화 대상이 아니며 무조건 동작을 유지한다.

- 화면 진입 시 최초 점유
- 캔버스(문서 편집 영역) tap 에 의한 정당한 회수 — 비편집 위젯이 focus 를 쥔 상태에서 사용자가 문서를 다시 편집하려는 명시 의도이므로 즉시 회수한다

재획득이 발화하면 IME 기본 focus 소유자가 focus 를 되찾고, 이후의 키 이벤트는 문서 편집 라우팅(§9.4, §18.4)으로 돌아간다.

**빈 focus 진입의 동기 배정 (진입 리다이렉트)** — 재획득은 focus 를 잃은 뒤 다음 프레임에 도는 효과다. 그 사이 Compose focus 가 빈 상태에서 Android 가 새 focus 를 배정하면 — 하드웨어 키가 창을 터치 모드에서 끌어낸 뒤 편집형 필드가 focus 를 비우면, View 의 focus 해제가 루트에 새 배정을 요청한다 — 초기 focus 탐색이 화면 좌상단의 앱 바 버튼 같은 clickable 을 고르고, 같은 키의 KeyUp 이 그것을 누를 수 있다. 그래서 앱 바와 Editor 화면을 함께 감싸는 편집 진입 호스트의 focus 그룹이 **focus 가 빈 상태의 첫 진입**을 재획득과 같은 판정식(`shouldReclaimImeFocus` — 진입은 정의상 focus 가 빈 상태라 `imeHasFocus = false`)으로 배정한다.

- 양보가 없으면 IME 기본 focus 소유자에게 **그 자리에서** 배정한다 — 다음 프레임을 기다리지 않는다.
- 양보가 있으면 진입을 취소해 focus 를 빈 채로 두고, 양보가 풀리면 재획득이 되돌린다. 기본 탐색에 맡기지 않는다 — 맡기면 앱 바 버튼 같은 clickable 이 focus 를 받는다.
- 진입은 그룹 안에 focus 를 쥔 노드가 없을 때만 평가된다 — focus 가 그룹 안에 있는 동안의 이동(필드 tap 등)은 영향을 받지 않는다. 빈 focus 상태에서는 그룹 안 노드에 대한 명시 요청(최초 점유 · 재획득 · 세션 활성 전이 · 그 순간의 필드 tap)도 진입이라 같은 배정을 따른다. 최초 점유 · 재획득 · 세션 활성 전이는 요청 대상이 IME 기본 소유자 자신이라 거동이 같고, 위 두 무조건 경로의 거동은 도달 가능한 모든 상태에서 그대로다(진입이 취소되는 빈 focus ∧ 양보 상태는 모달 창 — 색상 팔레트 모달 창 · 수식 편집 패널 창 — 이 열려 Activity window 입력이 막힌 동안뿐이다, §18.9 · §35.7).
- 진입 배정이 쓰는 IME 기본 소유자 요청자와 양보 카운터는 편집 진입 호스트가 만든 **진입 홀더** 한 벌이며, Editor 화면이 같은 홀더를 받아 IME 통로 필드 결선 · 재획득 · 양보 집계에 쓴다. 그룹과 IME 통로 필드는 같은 편집 콘텐츠 안에서 함께 생기고 사라진다 — 그룹이 IME 통로 필드 없이 남으면 진입 배정처가 어느 노드에도 붙지 않는다.

결정 근거는 [ADR-0196](../../Decisions/ADR-0196-편집창focus진입의IME기본소유자리다이렉트.md) 가 소유한다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorImeSession.kt:shouldReclaimImeFocus` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorFocusEntry.kt:editorFocusEntryTarget` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorFocusEntry.kt:editorFocusEntryRedirect` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorFocusEntry.kt:EditorFocusEntry`.

### 18.2 편집형 양보 (claim) 신호 계약 [계약]

**편집형 입력 필드**(사용자가 텍스트를 편집할 수 있는 필드 — LAYOUT 탭의 여백 · 용지 mm 칸, HOME 탭의 줄 간격 칸)는 focus 획득·상실 시점마다 **양보(claim) 신호**를 발화해 §18.1 의 재획득을 억제·해제한다. 편집형 필드가 아닌 양보 생산자는 **색상 팔레트 모달 창**(§18.9)과 **수식 편집 패널 창**(§35.7) 둘이다 — 두 창은 같은 창 골격을 쓰고 컴포지션에 있는 동안 내내 양보 1 을 쥔다(컴포지션 수명형).

- **집계**: 양보 상태는 Boolean 이 아니라 정수 카운터(`EditableFocusClaimState.claims`)로 집계한다. 필드 A 에서 B 로 곧장 이동할 때 두 필드의 상실·획득 통지 순서가 보장되지 않으므로, 참/거짓 단일 값으로는 순서에 따라 카운터가 0 으로 떨어져 재획득이 새 필드의 focus 를 도로 빼앗을 수 있다. 증감(`applyEditableFocusClaimDelta`)은 순서 무관 net 보존이다.
- **write 는 단일 경로**: 카운터에 대한 유일한 쓰기 경로는 `EditableFocusClaimState.onClaimChanged(focused: Boolean)` 이며, 편집형 필드는 자기 focus 상태의 실제 전이(true↔false)에서만, 두 모달 창(색상 팔레트 · 수식 편집 패널)은 컴포지션 진입과 이탈에서 한 번씩만 호출한다 (중복 발화 방지).
- **발화 관용구 두 가지**: 편집형 필드의 **focus 실전이형**은 신호 토글 · 컴포지션 이탈 시 강제 해제 · focus 상실 후처리(mm 필드 · 줄 간격 칸의 값 커밋)를 하나의 modifier 로 공유한다 — 신호 토글과 상실 후처리를 **한 focus 이벤트 노드**에 담는 것이 계약이다. 노드를 둘로 쪼개면 claim 해제와 값 커밋의 선후가 focus 이벤트 전파 순서에 맡겨지고, 그 선후가 곧 "세션 종료 뒤 커밋" 과 "커밋 뒤 세션 종료" 의 차이가 된다. 두 모달 창(색상 팔레트 · 수식 편집 패널)의 **컴포지션 수명형**은 진입 시 획득 · 이탈 시 해제만 한다 — 그 창은 활동 창의 focus 트리 밖이라 활동 창의 focus 실전이로는 열림 · 닫힘을 알릴 수 없다.
- **배선**: 편집형 필드는 자신의 `onFocusChanged` 에서 전이가 발생할 때만 양보 신호를 콜백으로 올린다. 이 콜백은 필드(또는 모달 창) → 상위 컴포저블 → … → `EditorScreen` 까지 필요한 만큼 hoist 되며, 중간 계층은 신호를 걸러내거나 바꾸지 않고 그대로 전달한다. 자기 하위 편집형 필드의 양보 상태를 **함께 집계(관측)** 해 자기 표면의 판단(§18.9 앵커 열기)에 쓰는 것은 허용된다 — 집계는 같은 카운터 클래스의 별도 인스턴스이며 상향 신호를 대체하지 않는다.
- **공개 파라미터 계약**: 중간 계층이 공개 컴포저블이면 이 콜백은 그 컴포저블의 **필수 파라미터**(기본값 없음)로 노출된다 — 현재 `ToolbarPanel`·`LayoutTab`·`HomeTab`·`DrawTab`·`InsertTab` 다섯이 이에 해당하며(HOME 은 줄 간격 칸과 색상 팔레트 모달 창의 신호를, DRAW · INSERT 는 색상 팔레트 모달 창의 신호를, LAYOUT 은 mm 필드의 신호를 올린다), 이 컴포저블들의 공개 시그니처는 양보 신호 파라미터를 포함한다. 기본값(no-op 람다)을 두면 호출부가 배선을 누락해도 컴파일이 통과해 신호가 조용히 끊기므로(침묵 단선), 기본값 부여를 금지한다.
- **release 보증**: focus 를 쥔 채로 필드가 컴포지션에서 이탈(예: 다른 툴바 탭으로 전환)하면 DisposableEffect 의 `onDispose` 가 양보 신호를 강제 해제한다. 이 보증이 없으면 이탈 후에도 카운터가 남아 재획득이 영구히 억제된다. 두 모달 창은 컴포지션 이탈 자체가 해제다.
- **문서 조작 직전 확정**: 편집형 필드가 focus 를 쥔 채 문서를 조작하면, 조작이 커서나 텍스트 선택을 바꾸기 **전에** 그 필드의 편집을 확정한다 — 확정 대상은 필드가 양보를 거는 동안 보존된, 편집을 시작할 때의 선택이다. 확정 뒤 조작이 원래대로 커서 · 선택을 바꾼다 — 확정이 줄 간격 · 여백 · 용지 크기를 바꿔 텍스트가 밀려도, 텍스트 tap · 해제 tap · long-press · 다중 tap 의 위치는 화면에 그려진 확정 전 레이아웃으로 해석한다(§24.1 "해석 기준 문서" · [ADR-0273](../../Decisions/ADR-0273-칸확정뒤텍스트좌표조작은화면에그려진확정전레이아웃으로위치를해석한다.md)). 조작은 텍스트 tap(여백 tap 포함) · element 해제 tap · long-press · 다중 tap · element 잡기 · tap · 컨텍스트 메뉴 · 잉크 획 시작이며, pan · 확대 · element 끌기 진행 · 선택 핸들 잡기 · 끌기는 아니다 — 필드가 focus 를 쥔 동안은 문서 IME 세션이 꺼져 있어 핸들 끌기가 첫 진행 프레임의 외부 소거 관측(§24.9 ⓑ)에서 접혀 선택을 바꾸지 못하므로, 핸들을 잡아도 필드의 편집이 그대로 이어지고 완료 · blur 확정이 편집을 시작할 때의 선택에 간다. 입력 계층이 이 조작들의 실행 직전에 `onSelectionChanging` 을 부르고(손가락 펜 켬의 손가락은 잉크 획 시작이 먼저 불러, 그리기 경로가 tap · long-press 로 판정해 넘긴 조작 때는 칸이 이미 확정돼 있다), 편집 화면이 필드가 focus 를 쥐고 있을 때(`isEditableFieldFocused`) focus 를 해제해 위 상실 후처리(값 커밋)를 그 자리에서 실행한다 — 커밋은 같은 focus 이벤트 안에서 dispatch 되고 양보 해제의 선택 접기(§24.5)는 다음 프레임 효과라, 커밋 시점의 선택은 편집을 시작할 때의 선택 그대로다. 필드가 focus 를 쥐지 않았으면 아무것도 하지 않는다. 앵커 열기의 확정(§18.9)은 그대로다. 결정 근거는 [ADR-0271](../../Decisions/ADR-0271-편집형칸편집중문서조작이탈은조작이커서를옮기기전에칸의편집을확정한다.md) 이 소유한다.
- **적용 대상은 편집형 필드와 두 모달 창(색상 팔레트 · 수식 편집 패널)뿐이다**: 드롭다운 앵커·아이콘 버튼처럼 편집 세션을 열지 않는 위젯은 양보 신호를 올리지 않는다. 그중 툴바의 드롭다운 앵커는 §18.9 에 따라 focus 자체를 얻지 않으며, 그 밖의 비편집 위젯은 focus 를 얻어도 §18.1 의 재획득이 즉시 회수한다. 색상 팔레트 모달 창은 편집형 필드가 아니지만 focus 를 갖는 별도 창이며, 열린 동안 문서 키 라우팅과 IME 입력이 그 창으로 옮겨 가는 것이 설계 의도라 양보를 쥔다 — 비편집 표면이 이 관용구를 쓰는 예외는 이 창과 같은 창 골격의 수식 편집 패널 창 둘이다. 그 창들 안의 칸(색상 코드 칸 · 수식 소스 칸)은 스스로 양보를 올리지 않는다(§18.9 · §35.7).
- **신설 의무**: 편집 화면에 새 편집형 입력 필드를 추가할 때는 이 양보 신호 배선이 의무다. 배선을 누락한 필드는 §18.1 재획득에 의해 focus 를 즉시 빼앗기는 동일 결함을 재현한다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/util/EditableFocusClaimState.kt:EditableFocusClaimState` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/EditableFocusClaimModifier.kt:editableFocusClaim` · `:EditableFocusClaimHold` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvasBindings.kt:CanvasInputCallbacks`(`onSelectionChanging`) · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:EditorInputLayer`.

### 18.3 focus 보유 불변식의 일반화 [계약]

문서 키 라우팅(§9.4, §18.4)은 "편집 화면 안에는 항상 누군가 focus 를 쥐고 있다"는 불변식 위에 서 있다 — focus 무보유 구간이 생기면 조상 `onPreviewKeyEvent` 자체가 키를 받을 대상이 없어 라우팅이 통째로 정지한다. §18.1·§18.2 의 조건화는 이 불변식을 폐지하지 않고 다음으로 일반화한다: **"IME 기본 focus 소유자 또는 양보 요청 중인 편집형 필드가 항상 focus 를 쥔다."** 양보 요청이 사라지면(§18.2 release) 자동으로 기본 소유자에게 focus 가 돌아오므로(§18.1), 이 불변식은 구조적으로 재개방되지 않는다(재요청자 간 순환 ping-pong 없음). **IME 세션(§18.8)이 활성이면 IME 기본 focus 소유자가 focus 를 쥔다** — 세션의 비활성→활성 전이는 그 소유자에 대한 focus 요청을 동반하며(전이 트리거 — 페이지 안 텍스트 tap · long-press — 를 가리지 않는다), 요청 시점은 세션 활성이 composition 에 반영된 뒤다. 편집형 필드가 focus 를 쥔 채 문서를 tap · long-press 하면 조작 직전 확정(§18.2)이 필드의 focus 를 먼저 놓아 양보 요청이 해제된 뒤 세션이 활성된다 — 필드의 입력 세션 종료와 문서 필드의 입력 세션 시작이 한 프레임 배치로 접혀 소프트 키보드 하강 · 재상승이 없는지는 단위 계층이 관측하지 못한다(§18.8 프레임워크 의존). 활성 상태의 focus 보유는 §18.1 재획득 규약이 담보한다. 결정 근거는 [ADR-0118](../../Decisions/ADR-0118-IME세션활성전이의지연focus요청과편집재개tap의서식의도보존.md) 이 소유한다. focus 가 빈 순간의 첫 배정은 §18.1 의 진입 리다이렉트가 같은 판정식으로 그 자리에서 정하므로, 하드웨어 키로 터치 모드를 벗어난 뒤 편집형 필드가 focus 를 비우는 구간에도 이 불변식은 다음 프레임을 기다리지 않고 성립한다(양보 중의 빈 focus 는 재획득과 같은 예외). 이 구간 성립의 결정 근거는 [ADR-0196](../../Decisions/ADR-0196-편집창focus진입의IME기본소유자리다이렉트.md) 가 소유한다.

이 불변식은 편집 화면 Activity window 안의 focus 에 대한 것이다. 모달 창(색상 팔레트 §18.9 · 수식 편집 패널 §35.7)이 열린 동안에는 키 · IME 를 그 창이 받고, Activity window 의 재획득은 그 창이 쥔 양보(§18.2)로 억제된다 — 그동안 문서 키 라우팅이 멈추는 것이 설계 의도다. 창이 닫혀 양보가 풀리면 §18.1 이 기본 소유자에게 focus 를 되돌린다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorImeSession.kt:isEditableFieldFocused` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorImeSession.kt:ImeSessionEffects`(세션 활성 전이의 focus 요청 결선).

### 18.4 focus-aware 키 pass-through [계약]

조상 `Modifier.onPreviewKeyEvent`(§9.4) 의 본문은 순수 함수 `handleEditorPreviewKey` 로 위임된다. 이 함수는 편집형 필드의 focus 여부를 `editableFieldFocused: Boolean` 인자로 받으며, 판정은 `isEditableFieldFocused(editableFocusClaims: Int, imeHasFocus: Boolean): Boolean = editableFocusClaims > 0 && !imeHasFocus` 가 산출한다. 이 인자는 키 이벤트가 도달한 **그 시점에** 판정 함수를 호출해 얻는다(composition 시점에 미리 계산해 붙잡아 두지 않는다) — 키 처리는 항상 최신 focus·양보 상태를 본다 — §18.1 의 재획득 판정과 **같은 카운터**(`editableFocusClaims`)를 원천으로 공유한다(§18.5 SSoT 표). 이 공유가 없으면 "focus 는 편집형 필드가 쥐었는데 키는 문서로 간다"는 반쪽 상태가 구조적으로 가능해진다.

**`onPageNavigate: (PageNavRequest) -> Unit` 인자** (기본값 없는 필수 인자): §9.4 의 Page Up/Down·Ctrl+Home/End 라우팅 결과를 전달받는 콜백이다. 다른 처리 인자(`onCommand`/`onFinalizeComposing`/`onResetBuffer`)와 달리 no-op 기본값을 두지 않는다 — 기본값을 두면 호출부가 배선을 누락해도 컴파일이 통과해 결선이 조용히 끊기며, 그 침묵은 컴파일러로 검출할 수 없다. `editableFieldFocused == false` 상태에서 `resolveBareKeyRoute`/`resolveCtrlShortcut` 이 페이지 전환으로 판정하면 `onPageNavigate` 만 호출되고, `onCommand`·`onFinalizeComposing`·`onResetBuffer` 는 호출되지 않는다 — 페이지 전환은 뷰포트 전용이며 문서 모델·composing 상태를 건드리지 않기 때문이다.

**순차 전진 계약** (§9.4 Page Up/Down 행의 근거): 상대 이동(이전/다음)의 기준 인덱스는 **아직 소비되지 않은 점프 요청이 있으면 그 요청 대상**이고, 없으면 현재 페이지다. 이 pending 인식이 없으면 통지 왕복(요청 → 소비 → currentPage 상향)이 끝나기 전에 도착한 다음 키가 같은 기준을 다시 써서 대상이 제자리에 머문다. in-flight 요청 대상이 문서에서 사라진 경우(페이지 삭제 등)에는 현재 페이지 기준으로 폴백한다. 또한 bare Page Up/Down 판정에는 key-repeat 게이트를 두지 않는다 — 키를 누르고 있는 동안의 연속 전진이 의도된 동작이기 때문이다(Ctrl 조합 단축키는 반대로 repeat 를 소비만 하고 재발화하지 않는다).

- **`editableFieldFocused == true`** (편집형 필드가 양보 요청 중): resolver `resolveBareKeyRoute`·`resolveCtrlShortcut` 모두 무조건 `PassThrough` 를 반환한다 — bare 키(문자·Backspace·Delete·방향키 등)와 Ctrl 조합(Ctrl+Z/Y 포함 전 조합) 을 예외 없이 그 필드로 통과시킨다. 이때 `onCommand`(dispatch)·`onFinalizeComposing`(composing 강제 확정)·`onResetBuffer`(입력 버퍼 초기화) 는 **호출 0회** — 문서 쪽 부수효과를 전혀 일으키지 않는다. 필드 편집 중의 Ctrl+Z 를 문서 Undo 로 해석하면 사용자가 보고 있지 않은 문서를 조용히 되돌리는 결과가 되므로, 문서 Undo/Redo 는 focus 가 문서로 돌아온 뒤에만 동작한다.
- **`editableFieldFocused == false`** (문서 편집 상태): §9.4 표 · §10 이 규정하는 기존 라우팅이 그대로 적용된다(무회귀).
- **양보 요청이 유실 없이 참인 동안에도 IME 기본 focus 소유자가 실제로 focus 를 쥐고 있으면 pass-through 하지 않는다** — `isEditableFieldFocused` 가 `!imeHasFocus` 를 함께 요구하는 이유다. 이 조합이 없으면 화면에서 아무것도 편집하지 않는데 키 입력이 보이지 않는 IME 통로 필드로 새어 들 수 있다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorKeyRouting.kt:handleEditorPreviewKey`.

### 18.5 SSoT 표 [계약]

| 지식 | 정의처 | 소비자 |
|------|--------|--------|
| 편집형 양보 카운터 (상태) | `EditableFocusClaimState.claims` (write 는 `onClaimChanged` 단 1경로) | §18.1 재획득 판정 · §18.1 빈 focus 진입 배정 판정 · §18.4 pass-through 판정 |
| 양보 카운터 증감 규칙 | `applyEditableFocusClaimDelta` | `EditableFocusClaimState` |
| §18.1 재획득 판정 | `shouldReclaimImeFocus` | `ImeFocusReclaimEffect` 결선 · `editorFocusEntryTarget`(빈 focus 진입 배정) |
| §18.1 빈 focus 진입 배정 판정 | `editorFocusEntryTarget` (판정식은 `shouldReclaimImeFocus` 를 그대로 쓴다) | `editorFocusEntryRedirect` 결선(편집 진입 호스트 Scaffold) |
| IME 기본 focus 소유자 요청자 · 양보 카운터 인스턴스 | `EditorFocusEntry` (편집 진입 호스트가 만든다) | Editor 화면(IME 통로 필드 결선 · 재획득 · 양보 집계) · 진입 리다이렉트 |
| §18.4 pass-through 판정 | `isEditableFieldFocused` | `EditorScreen` 조상 `onPreviewKeyEvent` 결선 |
| 재획득 결선 semantics | `ImeFocusReclaimEffect` (Composable) | `EditorScreen` |
| 키 이벤트 결선 semantics (`onPageNavigate` 페이지 전환 콜백 포함) | `handleEditorPreviewKey` | `EditorScreen` 조상 `onPreviewKeyEvent` |
| IME 세션 활성 상태 (`ImeSessionController.active`, write 는 `activate` / `deactivate` 2경로) | `EditorScreen` 이 기억하는 IME 세션 상태기계 | §18.8 caret 게이트 · invisible `BasicTextField` `readOnly` · 조상 `onPreviewKeyEvent` 비활성 키 처분 |
| 비활성 키 처분 판정 | `resolveInactiveSessionKeyDisposition` | `EditorScreen` 조상 `onPreviewKeyEvent` 선행 블록(§18.8) |
| 페이지 사각형 한 축 술어 (page-local 한 축 성분과 그 축의 page 길이의 **비교만**. 페이지 밖 tap 판정은 이 술어를 **교차축**(상하 배열 = X 와 폭, 좌우 배열 = Y 와 높이 — 축은 `InputCoordinateResolver.axis`)에만 쓴다 — 주축(이웃 페이지 사이 간격)은 소속 판정이 hit 에 함께 싣는 간격 표지 `PageLocalHit.inPageGap` 이 맡고, 주축 성분을 다시 환산해 비교하지 않는다. 교차축 중심축 정렬([ADR-0145](../../Decisions/ADR-0145-폭이다른페이지의가로중심축정렬과페이지원점2D단일권위.md), 좌우 배열은 그 거울 — [ADR-0200](../../Decisions/ADR-0200-페이지배열축의선택과영속과전환.md))의 페이지 원점 차감은 소유 페이지 기준 역변환 `InputCoordinateResolver.screenPixelToOwnerPageLocalEMU` 가 소유) | `isPageLocalOutsideSpan` | `EditorInputLayer.kt:isTapOutsidePageRect`(§18.8) |
| 세션 종료 트리거 관측 (소프트 키보드 하강 에지 · 편집형 claim 획득 · 앱 전환 `ON_PAUSE`) | `EditorScreen` 의 트리거 관측 블록 | §18.8 Active→Inactive 전이 |

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:EditorScreen` (표의 심볼 소재 — 양보 카운터 두 행의 정의처만 `app/src/main/java/com/starpiece/docunote/presentation/compose/util/EditableFocusClaimState.kt:EditableFocusClaimState` 에, 진입 배정 판정 · 진입 홀더 두 행의 정의처는 `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorFocusEntry.kt:editorFocusEntryTarget` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorFocusEntry.kt:EditorFocusEntry` 에, 페이지 사각형 한 축 술어 행의 정의처는 `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:isPageLocalOutsideSpan` 에, 그 행이 인용하는 원점 차감 역변환은 `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:screenPixelToOwnerPageLocalEMU` 에 있다).

### 18.6 모듈 용어 [위임]

→ §22.

### 18.7 별도 window 표면의 focus 무보유 [계약]

컨텍스트 메뉴 공용 계층(`AnchoredContextMenuPopup`)이 여는 **별도 window 표면**은 focus 를 갖지 않는다. IME 기본 focus 소유자(§18.1)와 문서 키 라우팅(§18.4)은 Activity window **안에서만** 성립하므로, focus 를 갖는 sub-window 는 IME 타깃과 키 배달 대상을 그 window 밖으로 옮겨 §18.3 의 불변식을 우회 불가능하게 깨뜨린다 — §18.1·§18.2 의 재획득·양보 장치는 화면 안 요소 사이의 focus 만 보므로 window 간 이전을 구제하지 못한다. 이 규칙은 계층을 공유하는 텍스트·element 두 호출부를 가리지 않고 골격 1 벌 전체에 적용된다. 골격은 창뿐 아니라 메뉴 항목도 키 focus 탐색 대상에서 뺀다 — 창이 focus 를 갖지 않아도 하드웨어 키 입력 등으로 전역 터치 모드를 벗어날 때 다음 focus 대상 탐색이 카드 안으로 들어오면, 항목이 강조 표시만 받고 실제 입력은 여전히 문서 window 로 가는 불일치가 생긴다. 그래서 골격이 항목들을 한 focus 그룹으로 묶고 그 그룹으로의 진입을 취소한다.

본 절의 적용 대상은 그 공용 계층이 여는 표면에 한정된다. 편집 화면이 여는 그 밖의 별도 window 표면(AppBar 드롭다운 등)은 본 절의 대상이 아니다 — 그 표면이 focus 를 가져가는 구간은 §18.1 이 관할하며, 표면이 닫혀 focus 를 놓으면 양보 신호가 0 인 조건에서 IME 기본 focus 소유자가 재획득으로 focus 를 되찾는다. 색상 팔레트 모달 창(§18.9)은 이 규범의 **명시 예외**다 — 공용 계층을 쓰지 않는 focus 를 갖는 창이며, 열린 동안 IME 타깃과 키 배달 대상이 그 창으로 옮겨 가는 것이 설계 의도다. 같은 창 골격의 수식 편집 패널 창(§35.7)도 명시 예외다 — 열린 동안 소스 칸이 IME 타깃이다. 그 구간의 재획득 억제는 창이 쥔 양보(§18.2)가 맡는다.

표면이 focus 를 갖지 않으므로 back 키도 표면에 배달되지 않는다 — back 은 Activity 로 흘러 편집 화면의 back 처리가 소비한다. 따라서 표면의 **소거 권한은 표면 자신이 아니라 앱 상태가 소유한다**(§24.5); 표면이 밖 tap 으로 자기 자신을 닫을지 여부만 호출부가 명시하는 축으로 남는다(§24.4 Popup 속성 계약).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/components/AnchoredContextMenuPopup.kt:AnchoredContextMenuPopup`.

### 18.8 IME 세션 활성 축 [계약]

IME 기본 focus 소유자(§18.1)의 focus 보유와 독립된 **IME 세션 활성 축**(`imeSessionActive`)을 둔다. focus 는 §18.1 이 규정하는 대로 상시 유지되고, 이 축은 invisible `BasicTextField`(§9.1)의 `readOnly` 를 켜고 꺼 IME 세션(caret·소프트 키보드·문자 입력)만 토글한다 — "focus 보유 = IME 세션 활성" 이라는 종전 등식을 분리한 것이다. 결정 근거는 [ADR-0105](../../Decisions/ADR-0105-IME세션활성축도입과focus유지세션토글HW무판독페이지밖tap종료.md) 와 [ADR-0109](../../Decisions/ADR-0109-소프트키보드하강의세션즉시종료와서식표면IME중립화.md)(하강·앱 전환·편집형 claim 세 트리거와 서식 표면의 IME 중립), [ADR-0118](../../Decisions/ADR-0118-IME세션활성전이의지연focus요청과편집재개tap의서식의도보존.md)(활성 전이의 focus 요청 시점), [ADR-0119](../../Decisions/ADR-0119-편집형claim획득의문서선택보존과색상코드유효값의선택범위즉시적용.md)(편집형 claim 획득 행의 선택 보존과 불변식의 양보 조건), [ADR-0153](../../Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회.md)(색상 팔레트 모달 창 열림의 편집형 claim 획득 경로와 양보가 걸린 동안의 하강의 선택 보존), [ADR-0291](../../Decisions/ADR-0291-수식편집패널이앱안에서닫히면연시점에켜져있던문서입력세션을다시켠다.md)(수식 편집 패널 닫힘의 세션 재개)가 소유하며 본 절은 계약 서술만 담는다.

**초기값**: 화면 진입·재생성(새 composition) 시 항상 비활성으로 시작한다 — `rememberSaveable` 대상이 아니다.

**Inactive → Active 전이**:

| 트리거 | 조건 |
|---|---|
| 페이지 안 텍스트 tap | `onTapDispatched` — §2.3.1·§9.5 callback 0단계. focus 요청은 §18.3 전이 결선. 편집형 칸이 focus 를 쥐고 있으면 dispatch 직전 `onSelectionChanging` 이 그 칸의 편집을 확정한다(§18.2) |
| long-press (단어 선택) — **더블탭·트리플탭 단위 선택(§24.10)도 같은 콜백** | `SelectWordAt`/`SelectTextUnitAt` dispatch 결과 무관(단어·문장·문단 선택 성립·범위 부재 캐럿 배치 모두) 세션 활성 — §9.5·§24.1·§24.10. focus 요청은 §18.3 전이 결선 |
| 수식 편집 패널 닫힘 | 패널을 열 때 세션이 켜져 있었고 앱 안에서 닫혔을 때(닫기 버튼 · Enter · IME 완료 · 바깥 tap · back · Esc) — 닫힘 신호가 재개 대기를 세우고, 세 조건이 모두 갖춰지는 관측에서 켠다: ① 패널 창이 컴포지션에서 빠져 양보(§18.2)가 0 으로 돌아왔고 그 해제의 처분(편집형 claim 해제의 선택 접기)이 끝났다 ② 활동 창이 focus 를 되찾았다 ③ 활동 창의 소프트 키보드가 내려가 있다 — 패널 창이 사라지면 시스템이 패널 소스 칸의 키보드를 숨기고 활동 창은 그 하강을 수십 ms 뒤에 관측하므로, 그 하강을 세션이 꺼진 채 지나보낸 뒤에 켠다(하드웨어 키보드만이면 처음부터 내려가 있다). tap 활성과 같이 IME 표출 폴백 · buffer reset 을 동반한다. 재개 대기는 켬 · 일시정지(`ON_PAUSE`) · 다른 트리거의 활성(tap · long-press) · 재개를 요청하지 않은 패널 닫힘에서 내린다 — 일시정지(`ON_PAUSE`)로 닫혔거나, 닫힘 처분 중 · 재개 대기 중에 일시정지가 왔으면 켜지 않는다(앱 전환은 세션을 되살리지 않는다 — §35.7) |

**Active → Inactive 전이**:

| 트리거 | 시점 |
|---|---|
| 도형 도구 선택 | `InputMode.ShapeDrawing` 진입 갈래 — 즉시 |
| 올가미 도구 선택 | `InputMode.Lasso` 진입 갈래 — 즉시(올가미 모드의 한 손가락은 올가미라 커서를 놓을 수 없다, §38.2) |
| element 선택·조작 | 선택(도형 · 이미지 단일 선택, 또는 올가미 묶음 선택 — §38.3)은 성립하고 변형(묶음 이동 포함)은 비활성인 프레임(release, 또는 조작 없이 끝난 첫 선택 tap). 재-grab·resize·rotate 도 변형 활성 왕복으로 release 에 재발화(멱등) |
| 손글씨 스트로크 | 획 **놓음** — 진행 중 stroke 의 확정(점이 모자라 버려져도)·취소. 손글씨 모듈이 세는 놓음 횟수가 늘면 끈다 — 한 프레임 안에 시작·확정된 획(펜 점 하나)도 놓치지 않는다. 손가락 펜 켬의 손가락 판정이 tap·long-press 로 나 **거둔** 획은 놓음이 아니어서 끄지 않는다(같은 gesture 의 tap·long-press 가 켠 세션과 만든 선택이 남는다 — [Gesture Spec](../gesture/docunote-gesture-spec.md) §17) |
| 지우개 | 지우개 커서 **소멸** — release·cancel **또는 owner band 이탈 프레임**. 손글씨 모듈이 세는 소멸 횟수가 늘면 끈다. band 복귀 뒤 재소멸 시 재전이는 멱등. 손가락 지우개 판정이 tap·long-press 로 나 거둔 커서는 소멸이 아니다 |
| 페이지 밖 tap | 페이지 사각형 밖(문서 주축 범위 밖 — hit miss, 또는 hit 성립하되 페이지 사이 간격 · 교차축 회색) — §24.5 "여백 tap" ① |
| 소프트 키보드 하강 | 소프트 키보드가 표출에서 비표출로 넘어가는 **하강 시작 에지** — 즉시. 유예·보류·타이머를 두지 않으며, 세션이 이미 비활성이면 무발화다(멱등). 사용자가 어느 수단으로 내렸는지(시스템 back · IME 자신의 내리기 버튼 · focus 를 갖는 별도 window 의 표출 · 하드웨어 키보드 연결에 따른 시스템 회수)는 가리지 않는다. 전이가 없으면 트리거도 없다 — 소프트 키보드가 처음부터 뜨지 않는 상태에서는 이 행이 발화하지 않는다. 양보 신호(§18.2)가 걸린 동안의 하강도 세션을 끝내지만 선택을 접지 않는다 — 그 선택은 양보가 0 으로 돌아올 때 §24.5 편집형 claim 해제 행이 접는다. 그래서 양보 획득과 하강 에지의 도착 순서가 어떻든(예: 색상 팔레트 모달 창이 열리며 문서 키보드가 내려가는 경우, mm 필드 편집 중 문서 tap 재개의 과도 구간에 하강이 오는 경우) 결과는 "세션 비활성 · 선택 보존" 이다 |
| 앱 전환 | 편집 화면 생명주기의 `ON_PAUSE` — 다른 앱 전환·홈·화면 끔·시스템 파일 선택 표출을 아우른다. 복귀 시 세션을 복원하지 않는다(caret 도 소프트 키보드도 없다) |
| 편집형 claim 획득 | 편집형 입력 필드(여백 mm · 용지 사용자 정의 치수 · HOME 줄 간격)가 focus 를 얻거나 색상 팔레트 모달 창(§18.9) · 수식 편집 패널 창(§35.7)이 열려 양보 신호(§18.2)가 0 에서 올라서는 순간. 필드 사이 이동과 편집 완료 뒤 해제는 재발화하지 않으며, 완료 뒤 세션이 스스로 되살아나지도 않는다(예외: 수식 편집 패널 닫힘 — 위 Inactive → Active 표). 이 트리거는 선택을 접지 않는다 — 양보가 걸린 동안 문서 선택과 텍스트 메뉴는 유지되어 서식 표면의 적용 대상이 되고(모달 창이 열린 동안의 텍스트 메뉴는 dim 아래라 닿지 않는다), 양보가 0 으로 돌아오면 §24.5 편집형 claim 해제 행이 접는다 |

페이지 밖 long-press 는 트리거가 아니다 — `dispatchSelectTextAtScreenPixel` 이 페이지 사각형 밖에서는 `SelectWordAt` 을 dispatch 하지 않으므로 세션·선택 모두 무변경이다(같은 지점에서 tap 은 세션을 종료하는데 long-press 가 세션을 활성화하면 가시 모순이 되기 때문).

편집형 필드 진입과 모달 창(색상 팔레트 · 수식 편집 패널) 열림은 위 표의 트리거다. **문서가 focus 를 쥔 상태에서는** 그 밖의 서식 조작 — 툴바 서식 토글, 드롭다운 열기와 항목 선택 — 은 §18.9 의 IME 중립 표면이라 하강 자체가 없어 세션·caret·선택이 모두 그대로 유지된다. 색상 팔레트는 IME 중립이 아니다 — 트리거로 팝업을 여는 순간 세션이 끝나고 소프트 키보드가 내려가며, 선택은 팝업이 닫힐 때까지 남는다(§18.9). 편집형 필드가 focus 를 쥔 동안의 용지 · 여백 드롭다운 열기는 그 필드의 focus 를 해제하므로(§18.9) 그 필드의 소프트 키보드가 내려가지만, 세션은 필드 진입 시 이미 비활성이라 이 하강 에지는 무발화(멱등)다.

**caret 결합**: `imeSessionActive` 가 false 면 caret 은 그려지지 않는다([Renderer Spec](../renderer/docunote-renderer-spec.md) §12.1) — 선택 하이라이트는 이 축과 무관해 세션 비활성 중에도 진행 중인 선택은 그대로 보인다.

**비활성 키 처분**: 세션 비활성 · 편집형 필드 미focus · KeyDown 조건에서만 조상 `onPreviewKeyEvent` 선행 블록이 `resolveInactiveSessionKeyDisposition` 으로 판정한다. 그보다 먼저 element 경로 키(element 선택 중 잘라내기 · 복사 · Delete · Backspace, 최신 element 클립의 붙여넣기 — §38.6)를 가르고, 해당하면 element 동작으로 소비한다 — 그래서 element 선택 중 그 키들은 아래 "삼킴" 이 아니다. 두 판정은 같은 Ctrl · bare 라우팅 산출을 함께 쓴다.

| 처분 | 대상 | 처리 |
|---|---|---|
| 위임 | 커서 비의존 5종 — Undo·Redo·PageNavigate(PageUp/Down)·JumpFirstPage·JumpLastPage(Ctrl+Home/End) | `handleEditorPreviewKey` 로 그대로 흘러 오늘과 동일하게 처리 |
| 삼킴 | 커서 의존 키 — Handle(화살표·Home/End 등) · Clipboard(Ctrl+X/C/V·전용 키) · SelectAll(Ctrl+A) | 그 자리서 소비 — dispatch 0 |
| 미판정 | Consume · PassThrough(Tab 포함) | 선행 블록이 관여하지 않고 `handleEditorPreviewKey` 로 그대로 흘러간다 |

문자 키(ASCII printable)는 이 판정 대상이 아니다 — invisible `BasicTextField` 가 세션 비활성(`readOnly`) 중 문자·Tab 입력을 자체 폐기하므로 앱이 따로 판정하지 않는다. 폐기된 Tab 은 루트 focus 탐색으로 흐르고, 기존 재획득 규약(§18.1)이 focus 를 되찾는다.

**불변식**: **세션 비활성 ∧ 양보 신호(§18.2) 0 이면 selection 은 항상 collapsed 다** — Active→Inactive 전이는 편집형 claim 획득과 양보가 걸린 동안의 소프트 키보드 하강을 제외하고 selection 접기를 동반하며, 그 둘로 비활성이 된 세션의 선택은 양보 신호가 0 으로 돌아오는 순간 접힌다(전이 시점 규약이며, 양보 신호의 0 복귀와 그 관측 사이의 1 프레임 과도는 제외한다). 양보 조건의 결정 근거는 [ADR-0119](../../Decisions/ADR-0119-편집형claim획득의문서선택보존과색상코드유효값의선택범위즉시적용.md) 가, 양보 중 하강의 예외는 [ADR-0153](../../Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회.md) 이 소유한다.

**HW 연결 무판독**: 하드웨어 키보드 연결 여부는 어떤 API 로도 읽지 않는다(구성 축·입력 디바이스 목록 0건). 블루투스 키보드 슬립 시 시스템이 소프트 키보드로 폴백하는 잔존 비용은 페이지 밖 tap(위 표)으로 회수한다.

**composing 종결·buffer reset 동반**: Active→Inactive 전이는 composing 강제 commit → selection 접기 → state write 순서로 수행한다 — 편집형 claim 획득 전이와 양보가 걸린 동안의 하강 전이만 selection 접기를 건너뛰며(그 선택은 양보 신호가 0 으로 돌아올 때 접힌다), composing 종결과 state write 순서는 같다. Inactive→Active 전이(페이지 안 텍스트 tap·long-press 모두)는 §9.5 가 규정하는 buffer reset 을 동반한다.

**프레임워크 의존**: 이 축의 물리는 Compose foundation 텍스트 필드 구현이 `readOnly` 변화를 관측해 IME 세션 자체를 스스로 열고 닫는 성질에 의존한다 — 앱은 IMM 의 show/hide 를 직접 제어하지 않는다. 하강 에지의 관측도 같은 성질 위에 선다: 앱은 원시 인셋 리스너나 IMM 을 잡지 않고 Compose foundation-layout 이 단일 슬롯으로 관리하는 인셋 애니메이션 목표값(`imeAnimationTarget` — 하강이 **시작**되는 프레임에 0 이 된다)만 읽는다. 하강 완료(애니메이션 종료) 기준을 쓰지 않는 것은 caret 이 사라지기까지의 체감 지연을 없애기 위해서다. `keyboardController?.show()`(§9.5)는 페이지 안 텍스트 tap 경로에서만 호출되며, 그 용도는 인셋 하강 에지가 전달되지 않는 기기의 표출 폴백이다 — 에지가 관측되는 기기에서는 세션 활성 전이만으로 프레임워크가 세션을 연다. 텍스트 필드 사이의 입력 세션 교체는 프레임 단위 배치로 접히며, focus 를 받는 필드가 그 순간 writeable 이어야 접힌다 — 그래서 세션 활성 전이의 focus 요청은 composition 반영 뒤에 둔다(§18.3).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:EditorScreen` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorKeyRouting.kt:resolveInactiveSessionKeyDisposition` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorImeSession.kt:keyboardDismissEdgePreservesSelection` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:dispatchTapAtScreenPixel` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:dispatchSelectTextAtScreenPixel` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:isPageLocalOutsideSpan`

### 18.9 편집 표면의 IME 중립과 색상 팔레트 모달 창 [계약]

서식을 고르는 툴바 드롭다운(글꼴 크기 · 줄 간격 프리셋 · 용지 · 여백)은 **IME 중립**이다 — 문서가 focus 를 쥔 상태에서 열고 닫고 고르는 동안 소프트 키보드 · IME 세션 · caret · 선택이 모두 그대로 유지된다(같은 탭의 편집형 필드가 focus 를 쥔 동안의 앵커 열기만 아래 확정 규약을 따른다). §18.8 이 소프트 키보드 하강을 세션 종료 트리거로 삼으므로, 이 표면들이 키보드를 잠깐이라도 내리면 선택이 접혀 서식을 적용할 대상 자체가 사라진다. 중립성은 하강을 사후에 가려내는 방식이 아니라 **하강이 일어나지 않는 구조**로 확보한다 — 가려낼 대상이 없으면 가려내는 규칙도 필요 없다. 편집형 필드에서 문서로의 복귀(필드가 focus 를 쥔 채 문서를 tap · long-press)는 조작 직전에 필드가 focus 를 놓아 편집을 확정한 뒤(§18.2 문서 조작 직전 확정) 문서 입력 세션이 시작된다. 결정 근거는 [ADR-0109](../../Decisions/ADR-0109-소프트키보드하강의세션즉시종료와서식표면IME중립화.md) 가 소유하며 본 절은 계약 서술만 담는다.

**색상 팔레트는 IME 중립이 아니다.** 색상 팔레트의 세 카드 — 트리거가 여는 **색상 팔레트 팝업**(스와치 그리드 · 최근 사용 색 행(§29) · "사용자 지정…" · "스포이드"), 그 "사용자 지정…" 이 여는 **커스텀 색 편집 팝업**, "스포이드" 가 여는 **스포이드 카드** — 는 아래 **색상 팔레트 모달 창**으로 뜨며, 열리는 순간 문서 IME 세션을 끝낸다(선택은 보존). 창 모달의 결정 근거는 [ADR-0153](../../Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회.md) 이, 편집 팝업의 구성 · 배치 · 키보드 가림 · 기록 시점의 결정 근거는 [ADR-0152](../../Decisions/ADR-0152-커스텀색편집팝업과팝업닫힘시기록.md) 가, 스포이드 카드의 결정 근거는 [ADR-0173](../../Decisions/ADR-0173-색상팔레트스포이드의효과없는문서색과팔레트창안카드.md) 가, 고르는 도중 두 번째 포인터가 닿은 gesture 의 처분은 [ADR-0175](../../Decisions/ADR-0175-스포이드고르기도중두번째포인터가닿은제스처의무효.md) 가 소유한다.

**드롭다운 앵커는 focus 를 갖지 않는다**. 드롭다운 골격은 펼침 시점에 앵커 필드에 focus 를 요청하는데, 그 요청이 성립하면 IME 기본 focus 소유자(§18.1)가 focus 를 잃어 프레임워크가 입력 세션을 닫는다 — 곧 하강이다. 툴바의 네 앵커(용지 · 여백 프리셋 · 글꼴 크기 · 줄 간격 칸 끝 자리의 프리셋 버튼)는 `focusProperties { canFocus = false }` 로 focus 를 수용하지 않아 그 요청이 무위로 끝난다. 앵커는 편집형 필드가 아니므로 양보 신호(§18.2)도 올리지 않으며, 표시값 · 펼침 동작 · 항목 선택 경로는 그대로다.

**편집형 필드가 focus 를 쥔 동안의 앵커 열기는 편집 중 값을 확정한다.** LAYOUT 탭의 용지 · 여백 앵커는 열리는 시점에 같은 탭의 mm 필드(여백 4면 · 용지 폭 · 높이)가 focus 를 쥐고 있으면 그 focus 를 먼저 해제한다 — 이는 완료 액션과 같은 blur 원인이며, 확정은 §26.4 의 blur 단독 commit 규약이 한다(앵커가 직접 commit 하지 않는다). 탭은 자기 하위 필드의 양보 상태를 집계(§18.2)해 판단하며, 문서가 focus 를 쥔 상태(집계 0)에서는 아무것도 하지 않는다. 닫힘(밖 tap · 항목 선택 · 시스템 back)은 어느 경우에도 focus 를 건드리지 않는다. **HOME 탭**의 글꼴 크기 앵커 · 줄 간격 프리셋 버튼은 열리는 시점에 같은 탭의 줄 간격 칸이 focus 를 쥐고 있으면 그 칸의 편집 중 값을 **focus 를 놓지 않고 그 자리에서** 확정한다(칸의 확정 처리를 직접 부른다 — 확정 규칙은 blur 확정과 같고, 이어지는 blur 는 같은 글자라 다시 확정하지 않는다). LAYOUT 탭과 달리 focus 를 해제하지 않는 것은 HOME 탭의 서식 대상이 텍스트 선택이기 때문이다 — focus 를 놓으면 양보가 풀려 §24.5 편집형 claim 해제 행이 선택을 접고, 메뉴에서 고른 값이 선택한 문단들에 닿지 못한다. 칸 · 양보 · 선택은 그대로 남는다. 탭은 자기 하위 칸의 양보 상태를 집계해 판단하며, 칸이 focus 를 쥐지 않았으면 아무것도 하지 않는다. 색상 코드 칸은 색상 팔레트 모달 창 안에 있어, 그 칸이 focus 를 쥔 동안 앵커는 창 아래라 닿지 않는다. LAYOUT 탭의 확정 규약과 색상 코드 칸의 확정 시점(아래)의 결정 근거는 [ADR-0113](../../Decisions/ADR-0113-편집형필드focus중앵커열기확정과색상코드필드유효값즉시확정.md) 이, HOME 탭의 제자리 확정의 결정 근거는 [ADR-0268](../../Decisions/ADR-0268-HOME탭앵커열기의줄간격칸편집중값제자리확정.md) 이 소유한다.

**줄 간격 프리셋 메뉴 팝업도 focus 를 갖지 않는다**. 앵커가 focus 를 받지 않아도 메뉴 팝업 창이 focus 를 가져가면 IME 기본 focus 소유자가 focus 를 잃어 하강이 일어난다 — 줄 간격 프리셋 메뉴는 focus 를 갖지 않는 팝업(편집 화면 문서 위 메뉴 골격과 같은 속성)으로 띄운다. focus 를 갖지 않는 팝업은 뒤로 가기를 받지 않으므로, 메뉴가 열린 동안 뒤로 가기는 메뉴만 닫는다(편집 화면 이탈로 새지 않는다). 하드웨어 키보드로 메뉴 항목을 옮겨 고르는 경로는 없다.

**IME 중립 창은 텍스트 필드를 담지 않는다**. focus 없는 창 안의 텍스트 필드는 focus 표시를 얻고도 IME 타깃이 되지 못해, 사용자가 친 글자가 뒤의 문서 본문으로 들어간다 — 보이는 것과 실제가 어긋나는 상태이며 창 속성으로는 구제되지 않는다. 이 규범은 focus 를 갖지 않는 창(드롭다운 · §18.7 의 컨텍스트 메뉴)에 적용된다. 색상 코드 칸은 focus 를 갖는 색상 팔레트 모달 창 안에만 있다.

**현재 색 없음(혼합)** — 색 선택 표면(인라인 프리셋 + 트리거 + 팝업 — 글자 색 · 펜 색 · 선 색 · 채우기 색 · 이미지 테두리 색 공통 컴포넌트)은 표시할 현재 색이 하나로 정해지지 않은 상태를 갖는다. HOME 글자 색이 선택 범위의 색이 섞였을 때(§11.4.3) 이 상태를 넘기며, 펜 · 도형 · 이미지 표면은 언제나 단일 색을 넘겨 이 상태가 되지 않는다. 이 상태에서 트리거는 색 원 대신 **정해진 색 없음 시각**(표면색 원 + outline + 좌하→우상 대각선 — 크기는 색 원과 같다)을 그리고 접근성 상태 설명 "여러 색" 을 단다(색이 있으면 상태 설명이 없다). 인라인 프리셋 · 팝업 격자 · 최근 행(§29.1) 어느 스와치도 선택으로 표시되지 않는다. 사용자 지정 색 편집(커스텀 색 편집 팝업)은 현재 색 대신 호출부가 주는 시작 색에서 시작한다 — HOME 은 선택 범위의 첫 보이는 글자 색, 다른 표면은 현재 색 그대로. 색을 고르면 범위 전체가 그 색이 되어 혼합이 끝난다. 결정 근거는 [ADR-0187](../../Decisions/ADR-0187-선택범위서식의툴바표시와혼합규칙.md) 이 소유한다(트리거 = 현재 색 칩이라는 [ADR-0021](../../Decisions/ADR-0021-색상선택표면하이브리드형식.md) 형식에 이 상태를 더한 확장).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ColorPaletteSelector.kt:ColorPaletteSelector` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ColorPaletteSelector.kt:MIXED_COLOR_STATE_DESCRIPTION` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ColorButton.kt:MixedSwatchVisual`

**색상 팔레트 모달 창**

- **창** — focus 를 갖는 전체 화면 대화상자 창 하나에 카드 하나를 띄운다. 트리거는 창이 닫혀 있을 때만 색상 팔레트 팝업을 연다. "사용자 지정…" 은 창을 그대로 둔 채 카드를 커스텀 색 편집 팝업(헤더의 라벨과 닫기 버튼 · 미리보기 칩 · 색 고르기 면 · 색상 코드 칸)으로 교체하고, "스포이드" 는 스포이드 카드(아래 별도 항목)로 교체한다 — dim 과 양보(§18.2)가 교체 사이에 끊기지 않는다. 편집 팝업에는 프리셋 · 그리드 · 최근 행이 없다. 아래 dim · 닫기 · 배치 · 키보드 가림 항목은 트리거 아래에 뜨는 두 팝업의 규칙이고, 스포이드 카드의 차이는 그 항목이 적는다.
- **창 속성** — 창 생성 시 한 번 일곱 속성을 건다: 플랫폼 dim 끔 · 창 전이 0 · `SOFT_INPUT_ADJUST_NOTHING` · `fitInsetsTypes = 0`(창 frame 을 화면 전체로 넓혀 콘텐츠 측정 크기와 맞춘다) · 창 크기 `MATCH_PARENT × MATCH_PARENT` 와 gravity `TOP | START`(첫 relayout 부터 원점 `(0,0)` 의 화면 전체라 창이 옮겨지지 않는다) · `FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS`(열고 닫을 때 상태바 · 내비게이션 바가 불투명으로 바뀌지 않는다). 창 속성의 지정처는 창 골격 한 곳이다. 창 밖 탭으로 창이 스스로 닫히는 동작은 끄고, 아래 바깥 tap 판정이 대신한다.
- **dim · 입력 차단** — 창 밖 전체를 화면 dim 1단계(테마 scrim × 0.2 — 정의 정본 [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §7.4) 한 겹으로 dim 한다. 상태바 영역은 dim 하지 않고, 화면 맨 아래 내비게이션 바 띠는 dim 된다. dim 은 카드 배치 준비(트리거와 창 콘텐츠 원점의 화면 좌표가 둘 다 산출됨)와 같은 판정에 묶인다 — 그 전 draw 는 투명하고, dim 과 카드가 한 draw 에 함께 뜬다. 열림 · 교체 · 닫힘에 전이 애니메이션이 없다. 창이 열린 동안 문서 · 툴바 · AppBar · 페이지 패널 · 컨텍스트 메뉴 · 하드웨어 키 어느 입력도 창 아래에 닿지 않는다.
- **세션 · 선택** — 창은 컴포지션에 있는 동안 내내 양보 1 을 쥔다(§18.2 컴포지션 수명형). 열리는 순간이 §18.8 편집형 claim 획득 트리거라 문서 세션이 끝나고 소프트 키보드가 내려가되 선택은 남는다. 양보 획득과 하강 에지 중 어느 쪽이 먼저 도착해도 선택은 접히지 않는다(§18.8 소프트 키보드 하강 행). 스와치 · 최근 행 tap 과 편집 팝업의 확정은 그 선택 범위에 즉시 적용되고(§11.1 `ApplyTextFormat` — 조작 1회 = 되돌리기 1항목), 선택이 없으면 고른 색은 다음 입력의 서식 의도로 남아 문서를 tap 해 편집을 재개해도 소멸하지 않고 재개 뒤 첫 입력에 적용된다(§4.3.3.3 편집 재개 배치). 창이 닫혀 양보가 0 으로 돌아오면 §24.5 편집형 claim 해제 행이 선택을 접는다. 선택 보존 · 선택 범위 적용의 결정 근거는 [ADR-0119](../../Decisions/ADR-0119-편집형claim획득의문서선택보존과색상코드유효값의선택범위즉시적용.md) 가 소유한다.
- **닫기** — 편집 팝업의 닫기 버튼 · 바깥 tap · back · Esc · 편집 화면 생명주기의 `ON_PAUSE` 가 창을 닫고, 색상 팔레트 팝업의 스와치 · 최근 행 tap 도 커밋 뒤 창을 닫는다. 바깥 tap 은 포인터 하나로 **누른 순간의 카드 경계 밖**에서 시작해 터치 슬롭 안에서 뗀 제스처뿐이며(시스템 터치 취소로 끝난 제스처는 tap 이 아니다 — 닫지 않는다, [ADR-0174](../../Decisions/ADR-0174-시스템터치취소의진행조작비확정과소비표지단일판별.md)), 그 tap 은 창 아래에 닿지 않는다 — 드래그 · 둘째 포인터는 닫지 않고, 누른 뒤 카드가 옮겨져도 누른 순간의 판정을 쓴다. scrim 은 접근성 의미 동작 "닫기" 를 낸다. back 은 창 자신이 받는다 — 소프트 키보드가 떠 있으면 첫 back 은 키보드만 내리고 창은 그대로이며, 다음 back 이 창을 닫는다(가장자리 스와이프 back 도 같다. 소비 순서의 정본은 §24.5 back 행). 창 루트는 열릴 때 focus 를 받아 Esc 를 수신하고(색상 코드 칸은 자동 focus 되지 않는다), 창 안 focus 가 비면(색상 코드 칸의 완료 등) 다시 쥔다. 닫힘의 최근 사용 색 기록은 §29.3 이 규정한다.
- **배치** — 두 팝업은 같은 배치 규칙을 쓴다. 카드 위치는 트리거의 화면 좌표에서 창 콘텐츠 원점의 화면 좌표를 뺀 자리라, 창 원점이 어디에 놓이든 카드는 트리거에 붙는다. 가로는 트리거 시작 정렬 → 끝 정렬 → 화면 안 clamp, 세로는 **항상 트리거 아래가 기준**이며 화면 하단 여백 48 dp 를 넘치는 만큼만 위로 올린다 — 뒤집지 않고, 위쪽이 화면 밖으로 잘리는 것을 허용하며, 그만큼 트리거를 덮을 수 있다(덮인 트리거 자리의 tap 은 카드 안 조작이다).
- **키보드 가림** — 카드 안 노드가 focus 를 쥔 동안에만, 편집 화면 Activity window 의 IME 인셋이 카드를 가리면 카드 아랫변이 키보드 윗변에서 16 dp 떨어질 만큼만 위로 올린다(위쪽 잘림 허용 — 하단 여백과 별개의 간격). 키보드가 내려가면 제자리로 돌아온다. 창은 `ADJUST_NOTHING` 이라 키보드로 줄거나 밀리지 않으며, 창 자신의 IME 인셋은 읽지 않는다. 카드 밖 요인의 키보드(문서 키보드가 뜬 채 팝업을 여는 경우 등)는 배치에 반영하지 않는다.
- **스포이드 카드** — 색상 팔레트 팝업의 "스포이드" 항목(편집 화면이 문서 그림 공급자를 내려 줄 때만 뜬다 — 다섯 색 표면 공통, 선행 아이콘 스포이드)이 같은 창 안에서 카드를 바꾼다.
  - **원천 — 효과 없는 문서 색** — 항목을 누르면 편집 화면이 지금 보이는 페이지의 원본이 메모리에 오를 때까지 기다린 뒤(§33 — 원본으로 그려야 색이 맞다. 기다리는 동안 팝업 그대로이고 다시 누른 것은 무시하며, 그림이 왔을 때 팝업을 이미 떠났으면 그 그림을 쓰지 않는다. 원본을 읽지 못하면 팝업에 머문다) 지금의 viewport(배율 · 위치)로 문서만 다시 그린 그림 한 장과 고를 영역(가시 페이지 사각형을 안쪽으로 정수화해 viewport 와 교집합한 영역 — 용지 위 화소만)을 넘긴다. 그림은 렌더 파이프라인이 그리는 것만 담는다 — 선택 하이라이트 · 선택 핸들 · caret · 조합 구간 표지(§32) · 되돌림 강조 · 배치 dim/고스트 같은 화면 효과는 들어가지 않는다. 그림을 만들지 못하면(가시 페이지 없음 등) 팝업에 머문다. 모드 동안 문서 제스처가 모두 막혀 viewport 가 움직이지 않으므로 이 한 장을 모드 내내 쓴다.
  - **표시** — 창 콘텐츠 전체를 쓴다. 고를 영역에는 그 그림을 아래 편집 화면과 같은 자리에 덮고(두 창의 화면 좌표 차로 정합 — 창 원점은 창 골격이 이미 잰 값이라 교체 첫 프레임부터 그린다), 그 밖은 팔레트와 같은 1단계 dim(상태바 영역 제외 — 고를 영역을 뚫는 그리기는 화면 dim 그리기 하나, [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §7.4)으로 덮는다. scrim · 카드 배치 · 바깥 tap 닫기 · scrim 의 "닫기" 의미 동작은 없다. 상단 중앙에 안내 배너("색을 가져올 곳을 누르세요" · 취소)를 띄운다.
  - **고르기 입력** — 포인터 종류와 무관하다(손가락 · 스타일러스 · 마우스). 첫 포인터의 누르기 · 끌기 · 떼기 한 번이 고르기다. 고를 영역 밖에서 누른 gesture 는 통째로 무시하고, 안에서 눌러 밖에서 떼면 고르지 않으며(카드에 남는다), 첫 포인터를 누르는 동안 두 번째 포인터가 닿으면(두 손가락 이동 · 확대 포함, 안내 배너를 누른 포인터 포함) 그 gesture 는 고르기가 아니다 — 돋보기를 거두고 카드에 남으며, 모든 포인터가 떨어진 뒤 다음 누르기부터 다시 고른다. 안내 배너가 소비한 누르기는 고르기가 아니고, 첫 포인터가 시스템 터치 취소(손바닥 거부 · 시스템 제스처 가로채기)로 끝나면 떼기가 아니라 고르지 않는다. 누르는 동안 돋보기(그림의 누른 점 주변 15 × 15 화소를 보간 없이 키운 120 dp 원 — 가운데 화소 십자 · 현재 색 칩, 고를 수 없는 곳이면 가운데 칸 X)가 포인터 위(위 가장자리에서는 아래)에 뜬다.
  - **적용 · 복귀** — 고른 화소의 RGB 를 그 표면의 알파로 합성해(형광펜은 반투명) 스와치 tap 과 같은 커밋 경로로 적용하고(선택 범위 글자색 · 선택된 도형/이미지는 되돌리기 1 항목, 펜 · 다음 그리기 · 선택 없는 글자색은 설정 · 서식 의도), 최근 사용 색에 기록한 뒤(§29.3) 색상 팔레트 팝업으로 돌아온다. 창이 닫히지 않으므로 양보와 선택이 이어진다 — 돌아온 팝업에서 이어 고른 색도 같은 선택 범위에 적용된다.
  - **취소 · 닫힘** — 안내 배너의 취소 · back · Esc 는 적용 · 기록 없이 색상 팔레트 팝업으로 돌아온다. 편집 화면 생명주기의 `ON_PAUSE` 는 창 전체를 닫는다. 그림은 스포이드 카드가 컴포지션에서 빠지는 순간 해제된다.

**색상 코드 칸** — 커스텀 색 편집 팝업의 색상 코드 칸은 편집형 양보 채널(§18.2)에 스스로 합류하지 않는다 — 칸을 담은 창이 이미 양보를 쥐고 있고, 창이 달라 IME 기본 focus 소유자와 경쟁하지 않는다. 칸의 값 확정 시점은 **유효 6자리가 되는 순간**이다 — 여백 mm 필드가 blur 로 확정하는 것과 달리 확정 키가 없으며, 색 고르기 면이 손을 떼어 끝낸 제스처마다 확정하는 것과 같은 규칙(조작 단위 종료 = 확정 1회)이다 — 색 고르기 면 · hue 끌기가 시스템 터치 취소로 끝나면 확정이 아니며 끌기 전 값으로 돌아온다([ADR-0174](../../Decisions/ADR-0174-시스템터치취소의진행조작비확정과소비표지단일판별.md)). 완료 액션은 부분 입력의 오류 표시와 focus 해제만 하고, 6자를 넘는 편집은 거부되며(8자리 붙여넣기도 통째로 거부된다), 같은 값의 재확정은 일어나지 않는다. 길게 누르기 · 커서 핸들 tap 으로 뜨는 시스템 텍스트 메뉴(잘라내기 · 복사 · 붙여넣기 · 전체 선택)와 하드웨어 Ctrl+V 로 붙여넣을 수 있고, 붙여넣어 유효 6자리가 된 값은 즉시 확정되며 되돌아가지 않는다. 외부에서 색이 바뀌면(팝업 재열기 등) 칸 텍스트는 그 색으로 재동기되되 칸 자신의 확정으로 바뀐 색에는 재동기하지 않는다(편집 중 텍스트 보존).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/PaletteModalWindow.kt:PaletteModalWindow` · `:PaletteModalPresentation` · `app/src/main/java/com/starpiece/docunote/presentation/compose/components/ModalCardWindow.kt:ModalCardWindow` · `:placeTriggerAnchoredCard` · `:cardBottomLimit` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/EyedropperCard.kt:EyedropperCard` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/EyedropperGeometry.kt:placeLoupe` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/DocumentColorSnapshotCapture.kt:captureDocumentColorSnapshot` · `app/src/main/java/com/starpiece/docunote/presentation/compose/components/ModeHintBanner.kt:ModeHintBanner` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ColorPaletteSelector.kt:ColorPaletteSelector` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ColorPalettePopup.kt:ColorPalettePopup` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/CustomColorPickerPopup.kt:CustomColorPickerPopup` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/RecentColorRow.kt:RecentColorRow` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/HsvColorField.kt:HexColorField` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/EditableFocusClaimModifier.kt:EditableFocusClaimHold` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorImeSession.kt:keyboardDismissEdgePreservesSelection` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt:PageSizeDropdown` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt:MarginPresetDropdown` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/HomeTab.kt:FontSizeDropdown` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/HomeTab.kt:LineSpacingField`

---

## 19. 툴바 탭 패널 스크롤 계약 [계약]

코드 대응(대표 앵커 — 4탭을 호스팅하는 패널): `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ToolbarPanel.kt:ToolbarPanel`.

### 19.1 계약 [계약]

4탭(HOME/DRAW/INSERT/LAYOUT) 콘텐츠 루트 `Column` 은 `verticalScroll` 조상을 보유한다. 콘텐츠 패딩은 스크롤 뷰포트 **밖** 고정 프레임이다 — modifier 체인 순서가 `padding` → `verticalScroll` 이며, 그 역순(패딩이 스크롤 뷰포트 안)은 계약 위반이다. 신설 탭의 기본값도 이 보유를 따른다.

코드 대응(§19.4 SSoT 표의 생산 소스 4탭 전건): `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/HomeTab.kt:HomeTab` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/DrawTab.kt:DrawTab` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/InsertTab.kt:InsertTab` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt:LayoutTab`.

### 19.2 호스트 책임 분리 [계약]

호스트 체인(`EditorScreen` → `ToolbarPanel`)은 폭·높이 제약만 전달하고 스크롤을 소유하지 않는다 — 스크롤 소유자는 각 탭 콘텐츠 루트다. 호스트가 스크롤을 중복 소유하면 이중 스크롤 조상 문제(제스처 소비 충돌·측정 예산 이중 계상)가 발생한다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ToolbarPanel.kt:ToolbarPanel`.

### 19.3 유한 높이 전제 [계약]

`verticalScroll` 은 무한 `maxHeight` 측정에서 예외를 던진다 — 탭/패널을 호스팅하는 프리뷰·테스트 fixture 는 유계 높이를 부여해야 한다. 이 항의 집행 가드는 프리뷰 sweep 게이트의 유계 높이 축(`app/src/test/java/com/starpiece/docunote/presentation/compose/toolbar/ToolbarTabVerticalScrollGateTest.kt`)이며, 그 검사 우주는 4탭 소스 파일과 그 호스트 파일 안의 프리뷰다 — 계약만 적고 가드를 두지 않으면 프리뷰 신설 시 누락이 조용히 남아 Studio 렌더에서만 hard-throw 한다. 자동 집행 범위 밖에 남는 몫은 §19.5 가 공시한다.

### 19.4 SSoT [계약]

계약의 정본은 생산 소스 4탭 루트이며, 판정 술어와 집행 가드는 test 소스셋에 놓인다 — 테스트 심볼을 계약 정본으로 올리지 않는다.

| 대상 | 소재 |
|------|------|
| 치수 값 정의처 (dp 리터럴 재기재 금지 — DRY) | `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ToolbarDimens.kt` |
| 계약의 정본 — 생산 소스 4탭 루트 | `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/HomeTab.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/DrawTab.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/InsertTab.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt` |
| "스크롤 보유 탭" 술어의 단일 정의처 (test 소스셋) | `app/src/test/java/com/starpiece/docunote/presentation/compose/toolbar/ToolbarTabScrollContract.kt` |
| 집행 가드 — 루트 귀속 semantics | `app/src/test/java/com/starpiece/docunote/presentation/compose/toolbar/HomeTabScrollStructureTest.kt` · `app/src/test/java/com/starpiece/docunote/presentation/compose/toolbar/DrawTabScrollStructureTest.kt` |
| 집행 가드 — 소스 sweep (우주 폐쇄 · 전수 스크롤 · 프리뷰 유계 높이) | `app/src/test/java/com/starpiece/docunote/presentation/compose/toolbar/ToolbarTabVerticalScrollGateTest.kt` |

### 19.5 잔여 공백 공시 [계약]

루트 `Column` 스크롤 보유의 semantics 실증은 HOME·DRAW 2탭에만 있고, INSERT·LAYOUT 은 소스 텍스트 존재 축(sweep 게이트)에 머문다 — 계약은 4탭 대칭이나 집행 강도는 비대칭이다.

§19.3 유계 높이 의무의 자동 집행도 4탭 소스 파일과 그 호스트 파일 안의 프리뷰에 한정된다 — 테스트 fixture 와 다른 파일에서 탭/패널을 호스팅하는 프리뷰는 수동 준수에 의존한다.

코드 대응 — 본 절이 공시하는 공백의 경계는 자동 집행 게이트의 검사 우주가 정의한다(본 절의 앵커가 `app/src/test` 소스셋인 이유이며, 그 우주 밖 몫이 여기서 공시하는 수동 준수분이다): `app/src/test/java/com/starpiece/docunote/presentation/compose/toolbar/ToolbarTabVerticalScrollGateTest.kt:ToolbarTabVerticalScrollGateTest`.

### 19.6 모듈 용어 [위임]

→ §22.

---

## 20. 빈 문단 문자 서식 carrier 불변식 [계약]

문자 서식이 영속되는 자리는 `Run.format` 뿐이다([Domain Model §3.8](../domain-model/docunote-domain-model-spec.md)) — `Paragraph` 에는 문자 서식을 담을 필드가 없다. 문단의 `runs` 가 빈 리스트가 되는 순간 그 문단의 문자 서식은 구조적으로 소실된다. 본 절은 `EditorEngine` 이 이 소실을 막기 위해 유지하는 불변식과, 그 불변식이 기대는 승계 산식·정리 규칙을 규정한다. 결정 근거는 [ADR-0041](../../Decisions/ADR-0041-빈문단문자서식carrier불변식.md) 이 소유하며 본 절은 계약 서술만 담는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/document/model/Run.kt:format` (문자 서식이 영속되는 유일한 자리) · `app/src/main/java/com/starpiece/docunote/domain/editor/EditorEngineImpl.kt:EditorEngineImpl` (carrier 규범 주체).

### 20.1 불변식 (I-EE1) [계약]

> **I-EE1**: `EditorEngine` 이 생성하거나 비우는 문단은 문자 서식 **carrier**(`text = ""` 인 `Run`)를 유지한다. carrier 의 `format` 은 §20.2 의 승계 기준 F 를 따른다 — 단 시드 대상 문단에 이미 carrier 가 잔존하는 경우 그 carrier 가 우선한다(재발급 금지). 승계 원천이 없는 경우(legacy 무 carrier 문단의 파생)만 예외로 carrier 없이 남을 수 있다.

carrier 는 [Domain Model I-R1](../domain-model/docunote-domain-model-spec.md)(`text` 는 빈 문자열 가능)의 특별 타입이 아니다 — Run 이 이미 허용하는 형상을 특정 용도(문서 서식의 운반체)로 쓰는 것뿐이며, `.dnote` 에 별도 스키마 필드 없이 그대로 실린다.

**규범 주체는 `EditorEngine` 으로 한정된다.** 빈 `runs` 의 paragraph 를 만드는 코드는 `LayoutEngine` 의 재분할 helper 에도 있으나, 그 산출은 편집 명령이 아니라 레이아웃 재분할의 결과이므로 이 불변식의 시드 대상이 아니다(§20.3 범위 밖 항목).

carrier 는 **문서 서식의 운반체**이지 서식 토글 의도의 보관소가 아니다 — 토글 의도는 §4.3.3 의 `pendingFormat`(Application transient)에 남는다. 이 분리가 [ADR-0019](../../Decisions/ADR-0019-프리셋의도채널의Presentation귀속.md) 와 정합한다: 0019 는 프리셋 **의도** 채널의 도메인 필드화를 기각했고, carrier 는 의도 채널이 아니라 이미 확정된 문서 상태의 운반체다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/editor/EditorEngineImpl.kt:EditorEngineImpl` (I-EE1 의 규범 주체 — 시드 지점 목록은 §20.3).

### 20.2 승계 기준 F [계약]

carrier 의 format 은 새 산식이 아니라 커서 위치 실효 서식 조회의 기존 SSoT 를 분리 지점에 적용한 값이다.

> **F(paragraph, charOffset) ≔ `paragraph.findRunAtOffset(charOffset)?.format`**

`findRunAtOffset` 은 `charOffset` 이 정확히 Run 경계일 때 **직전 Run** 을, `charOffset == 0` 일 때 **첫 Run** 을 반환한다(§11.4.2 — Run/Paragraph 값 계약 자체는 [Domain Model §3.7·§3.8](../domain-model/docunote-domain-model-spec.md)). 이 경계 규칙(`charOffset == runEnd` 에서 직전 Run)의 정의처는 **`findRunIndexAtOffset`** 이며 `findRunAtOffset` 은 그 파생(index 조회 뒤 Run 을 얻는 wrapper)이다 — §20.6 소비·§22 모듈 용어가 같은 관계를 인용한다. 케이스별 귀결:

| 케이스 | F 의 값 |
|--------|---------|
| 문단 끝 분할(빈 rightPart) | 직전(마지막) Run 의 format |
| 문단 시작 분할(빈 leftPart) | 우측 첫 Run 의 format |
| Run 경계 중간 분할 | 직전 Run 의 format |
| Run 내부 분할 | 그 Run 의 format (좌우 동일 format 재발급 — 시드 불요) |
| 빈 runs (legacy 무 carrier 문단) | null — 시드 생략, 이후 첫 입력은 §20.5 의 문서 기본 상수로 낙하 |
| 빈 runs + carrier 보유 문단 | carrier 의 format (연속 분할의 승계 연속성 기제) |

**Run 경계 중간 분할의 우측 문단이 비어있지 않은 경우**는 조건부로 선두에 carrier 를 시드한다 — 분할 후 우측 첫 Run 의 format 이 유효 서식(override 전달 시 그 값, 아니면 F — §20.3 표와 동일 기준)과 다를 때만 시드하고, 같으면 시드하지 않는다(무변화·garbage 0). 이 조건부 시드가 "분리 지점의 표시 서식(F)"과 "첫 입력이 실제로 받는 서식"을 같은 원천(carrier)으로 일치시킨다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/document/ParagraphLookups.kt:findRunAtOffset` · `app/src/main/java/com/starpiece/docunote/domain/document/ParagraphLookups.kt:findRunIndexAtOffset`.

### 20.3 시드 지점 [계약]

| 경로 | 시드 지점 | carrier format |
|------|-----------|-----------------|
| 문단 끝/내부 분할의 빈 rightPart, Run 경계 중간 분할의 조건부 선두 | paragraph 분할(Enter·내부 개행 공용) | F(원본, charOffset) — override 전달 시 그 값 우선 |
| 문단 시작 분할의 빈 leftPart | 동일 | F(원본, 0) = 원본 첫 Run (override 미적용) |
| 새 페이지 삽입 첫 문단 | 새 페이지 삽입 | 선택이 있으면 삽입 base(`SelectionFormat.insertionBase`, §4.1.4), 없으면 커서 위치 실효 서식 F(커서 문단, cursor.charOffset) — 어느 쪽도 해상되지 않으면 §20.5 문서 기본 상수 (§8.1) |
| 문단의 마지막 글자 삭제 | 문자 삭제(사용자 Backspace · Delete — IME 조합 갱신은 커서 앞 대체로 아래 flow 범위 삭제 행을 지난다) | F(삭제 전 paragraph, absoluteCharOffset) — 삭제된 Run 과 항상 같은 값 |
| flow 범위 삭제의 접합(EphemeralPage 삭제 · 선택 범위 삭제 · 커서 앞 대체 — 흐름 횡단 선택은 흐름 구간마다) | flow 범위 삭제(joined 가 빈 경우) | F(원본 start 문단, startCharInPara) |
| (범위 밖) 레이아웃 재분할의 빈 paragraph | — 시드 미적용 | — (§20.1 규범 주체 한정 근거) |

paragraph 분할 알고리즘 자체(§4.1)는 변경되지 않는다 — 시드는 각 소비처(위 표의 경로) 수준에서 수행된다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/editor/engine/TextEditing.kt:insertParagraphBreak` (분할 경로 시드) · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/ParagraphRunEdits.kt:deleteCharAt` (마지막 글자 삭제 경로 시드) · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/FlowRangeDeletion.kt:deleteFlowCharRange` (flow 범위 삭제 접합 경로 시드 — EphemeralPage 삭제·선택 범위 삭제 공용) · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/PageStructureEditing.kt:insertNewPageAfter` (새 페이지 삽입 첫 문단 시드).

### 20.4 정리(흡수) 규칙 — zero-length garbage 봉쇄 [계약]

문단에 삽입이 발생하면, 삽입 결과에서 `text` 가 빈 Run 을 전량 제거한다. 삽입 text 는 non-empty 가 보장되므로 결과 문단이 다시 비는 경우는 없다. 필터는 인접 동일 format Run 병합보다 **먼저** 적용된다 — 이질 format carrier 가 병합을 가로막는 상태를 없애기 위함이다.

귀결: carrier 는 (i) 입력을 받아 실 Run 이 되거나, (ii) 그 문단의 다른 입력 시 제거된다. 문단당 carrier 는 최대 1개이며, 입력 직후에는 0개다. Run 경계 중간 분할의 선두 carrier(§20.2)는 같은 문단의 **다른 위치** 입력 시에도 제거된다 — 그 위치의 서식 의도는 소멸한다(워드프로세서의 캐럿 서식과 동일하게 transient).

범위 서식 적용(collapsed 아닌 `ApplyTextFormat`)은 zero-length carrier 를 `startOffset <= runStart <= endOffset` 조건으로 범위 안에 포함시켜 patch 를 적용한다(텍스트 분할 없이 format 교체만) — 그러지 않으면 선두 carrier 만 옛 서식으로 남아 조회(§20.6)와 이후 삽입이 stale 서식을 보게 된다.

collapsed `ApplyTextFormat` 은 도메인 NoOp 을 유지한다 — 빈 문단에서의 토글은 carrier 를 갱신하지 않고 `pendingFormat` 만 갱신한다.

**문단 병합의 정규화**: 두 문단을 하나로 합칠 때(Backspace / DeleteForward 의 문단 병합, 그리고 §20.3 의 "flow 범위 삭제의 접합" — EphemeralPage 삭제·선택 범위 삭제(§4.2.4) 공용 — 이 경유하는 공용 정규화) 결합 Run 열은 다음 3분기로 정규화된다.

| 결합 Run 열 | 정규화 결과 |
|---|---|
| 실 텍스트 Run 이 1개 이상 | 빈 Run 을 전량 제거한다 — 병합 후 위치 0 의 서식은 남은 첫 텍스트 Run 의 format 이다 |
| 전부 carrier | 첫 1개만 보존한다 — head 쪽 carrier 가 생존하므로 빈 문단 2개를 합쳐도 문자 서식이 남는다 |
| 양쪽 모두 빈 리스트 | 빈 리스트를 유지한다 — carrier 없는 문단끼리의 병합에는 승계 원천이 없다 |

`ParagraphId` 와 `ParagraphFormat` 은 세 분기 모두에서 head 를 보존한다. 이 정규화로 병합 결과 문단의 carrier 는 최대 1개이며, 실 텍스트가 있으면 0개다.

**4단계 — 인접 동일 format Run 병합**: 위 3분기 정규화의 산출에 인접한 동일 format `Run` 을 추가로 병합한다(`head` Run 의 id 보존). Backspace 문단 병합 · DeleteForward 문단 병합 · 범위 삭제(선택 범위 삭제 §4.2.4 · EphemeralPage 삭제)의 코어 접합, 세 호출자가 이 4단계를 공용한다 — 단일 Run 문단끼리의 병합이 같은 서식이었을 때 편집 반복마다 동일 format Run 이 단조 증가하는 것을 막는다. 빈 Run 필터는 걸지 않는다 — 3분기 산출은 이미 carrier 1개 이하이므로 4단계가 그것을 파괴하지 않는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/editor/engine/ParagraphRunEdits.kt:insertWithOverrideFormat` (삽입 시 빈 Run 전량 제거 — `app/src/main/java/com/starpiece/docunote/domain/editor/engine/ParagraphRunEdits.kt:mergeAdjacentSameFormat` 보다 선행) · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/ParagraphRunEdits.kt:mergeContent` (문단 병합 3분기 정규화 + 인접 동일 format Run 병합, 세 호출자 공용).

### 20.5 기본 서식 SSoT 상수 [계약]

carrier 승계 원천이 없는 모든 낙하 지점(legacy 무 carrier 문단의 첫 입력, 빈 줄 높이 측정의 무 carrier 폴백 등)은 `TextFormat.DOCUMENT_DEFAULT`(12pt, [Overview §5.2](../../Overview.md) SSoT 지정)로 통일한다. `TextFormat()` 생성자 기본값(11pt)과 `DOCUMENT_DEFAULT`(12pt)는 서로 다른 값이므로, 낙하 지점의 첫 입력 서식과 빈 줄 높이는 후자를 기준으로 관측된다. `TextFormat()` 생성자 자체의 기본값은 변경하지 않는다 — kotlinx.serialization 의 생략 필드 복원 의미론이 걸려 있다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/document/model/TextFormat.kt:DOCUMENT_DEFAULT`.

### 20.6 소비 (조회·착지·측정) [계약]

- **조회**: `findRunAtOffset` 이 carrier 를 자연 반환하므로, 선택이 없을 때의 툴바 표시(§4.3.3.4 · §11.4.2 cursor 서식)는 추가 코드 없이 carrier format 을 base 로 삼는다. `pendingFormat` 소비(§4.3.3.2)의 base 조회도 동일 경로다. 선택이 있을 때의 툴바 표시(§11.4.3 선택 범위 서식 요약)는 carrier 를 세지 않는다 — 범위에 보이는 글자가 없을 때만 삽입 base(§4.1.4)를 쓴다.
- **착지**: override 없는 삽입의 착지 Run 은 F 와 같은 조회(`findRunIndexAtOffset`)로 정해지므로 §20.2 케이스 표가 그대로 착지 표다. 단독·선두의 도달 가능한 carrier 는 그 조회가 자연 반환하므로 직접 삽입되어 실 Run 이 된다. override 있는 삽입(§4.3.3.2)은 carrier 앞에 새 Run 을 삽입하고, §20.4 의 정리 규칙이 남은 carrier 를 제거한다.
- **측정**: 빈 문단의 줄 높이·baseline 측정은 carrier Run 의 format 을 기준으로 한다 — 승계 서식이 빈 줄의 표시 높이에도 반영된다. 승계 원천이 없는 legacy 무 carrier 문단은 §20.5 문서 기본 상수로 측정한다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/document/ParagraphLookups.kt:findRunAtOffset` · `app/src/main/java/com/starpiece/docunote/domain/document/ParagraphLookups.kt:findRunIndexAtOffset` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/ParagraphRunEdits.kt:insert`.

관련 ADR: [ADR-0095](../../Decisions/ADR-0095-Run경계착지정책의단일소유.md)(§17).

### 20.7 모듈 용어 [위임]

→ §22.

---

## 21. 저장 실패 스냅샷 격리 보존 + 복구 제안 [계약]

자동 저장 실패(§12.3)가 세션·기기 재시작까지 이어지면 마지막 성공 저장 이후의 편집 내용은 §12.3 의 마커(실패 **사실**)만으로는 되찾을 수 없다. 본 절은 그 최후 방어선 — 실패 시점 편집 문서 **본문**을 본 `.dnote` 와 분리된 위치에 격리 보존하고, Editor 재진입 시 복구를 제안하는 사슬 — 을 규정한다. 결정 근거는 [ADR-0043](../../Decisions/ADR-0043-저장실패스냅샷보존의커버경계.md)·[ADR-0045](../../Decisions/ADR-0045-복구실행의편집세션주입의미론.md)·[ADR-0046](../../Decisions/ADR-0046-복구스냅샷수명정책.md)·[ADR-0048](../../Decisions/ADR-0048-사용자개시1회수동저장액션도입.md) 이 소유하며, 본 절은 계약 서술만 담는다. 사이드카 저장소 자체의 구현 계약(경로·2 파일 커밋 프로토콜·세대 대조 산식)은 `RecoverySnapshotStore` 포트를 구현하는 Library 모듈의 [Library Spec](../library/docunote-library-spec.md) §9(§9.2 복구 사이드카 · §9.3 세대 대조와 제시 판정)가 소유하고 여기서 중복 정의하지 않는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/application/autosave/AutoSaveController.kt:handleSaveFailure`.

### 21.1 복구 사슬 개관 [계약]

다섯 고리로 구성되며, 각 고리는 정확히 하나의 소유자를 가진다.

| 고리 | 소유자 | 트리거 |
|---|---|---|
| 기록 (write) | `AutoSaveController.handleSaveFailure` → `RecoverySnapshotStore.record` | 자동 저장 실패 (§12.3 의 비전파 흡수 경로 — 루프 / `ON_PAUSE` / `onDispose` 3 진입점 공용) |
| 감지 (detect) | `RecoverySnapshotStore.findProposable` (Library 모듈 내부 봉인) | Editor `produceState` 진입 시 1 회 |
| 읽기 (read) | `RecoverySnapshotStore.readDocument` → `DnoteDocumentSerializer.openForRecovery` | 복구 제안 modal 의 "복구" 선택 |
| 주입 (inject) | `EditorViewModel.installRecoveredDocument` | 복구본 read 성공 후 `EditorContent` 진입 |
| 처분 (purge) | `RecoverySnapshotStore.clear` / `.purgeOrphans` | §21.5 수명 규칙 |

코드 대응: `app/src/main/java/com/starpiece/docunote/application/autosave/AutoSaveController.kt:AutoSaveController`, `app/src/main/java/com/starpiece/docunote/domain/library/repository/RecoverySnapshotStore.kt:RecoverySnapshotStore`.

기록 트리거는 **저장 실패뿐**이다 — 예방적 스냅샷이나 성공 경로의 추가 기록은 없다. 프로세스 킬·크래시로 인한 소실은 이 사슬의 커버 밖이며 §21.6 이 명시한다.

### 21.2 `RecoverySnapshotStore` 소비 계약 (Editor/UI 조립 측) [계약]

포트 자체(6 연산 — `record` / `findProposable` / `readDocument` / `clear` / `purgeOrphans` / `rewriteMainPreservingLineage`)의 시그니처와 예외 계약은 Library 모듈(`app/src/main/java/com/starpiece/docunote/domain/library/repository/RecoverySnapshotStore.kt`)이 소유한다 — 정본은 [Library Spec](../library/docunote-library-spec.md) §2.1 · §2.3 이다. 본 절은 그 포트를 소비하는 두 Editor 지점의 계약만 규정한다. 내용 비승계 재기록(`rewriteMainPreservingLineage`)은 Library 저장소의 이름 변경만 소비하고 Editor 쪽은 쓰지 않는다.

- **`AutoSaveController`**: 생성자에 `recoverySnapshotStore: RecoverySnapshotStore` 를 추가해 협력자가 7 개가 된다. `record` / `clear` 만 소비하며(§21.3), `findProposable` / `readDocument` / `purgeOrphans` 는 소비하지 않는다.
- **`EditorScreenHost`**(Presentation): `findProposable` / `readDocument` / `clear` 3 연산을 직접 소비한다(§21.4). 이 지점은 `EditorContent`(= `EditorViewModel` 생성) **이전** 시점이라 Application seam 이 존재하지 않는다 — host 가 도메인 포트를 직접 호출하는 것이 **수용 편차**다.
  - **불변식 I-EG1 (레이어 수용 편차 경계)**: host 가 직접 소비하는 도메인 연산은 위 3 연산으로 **한정**된다. 세대 대조·stale/손상 cull·수명 산식은 전부 포트 구현 내부에 봉인되며, host 에 그 판정 로직이 새로 생기면 이 불변식 위반이다.

### 21.3 기록 — `AutoSaveController.handleSaveFailure` 확장 [계약]

실패 시 `_savingState` 는 **2 단으로 전이**한다 — 이유는 관측 즉시성이다(스냅샷 직렬화·fsync 완료까지 실패 표출을 지연시키지 않는다).

1. `reason = SaveFailureReason.from(예외)`(대상 부재는 `SaveFailureReason.TARGET_ABSENT`) — 마커 · 사이드카 · 상태가 같은 `reason` 을 싣는다. `failedAt = System.currentTimeMillis()` — **이 시각이 마커·사이드카 양쪽의 유일 생산 지점**이다(§1.3 SSoT 승계 — `recordFailure` 시그니처가 `failedAt` 을 인자로 받는다). 이어서 `lastFailedVersion = version` — 루프 재진입 경계(§12.1)를 기록 성패와 무관하게 즉시 세운다. **이 경계 대입은 2 항의 1 차 전이보다 앞에 놓이며, 그 순서 자체가 계약이다** — 두 대입이 같은 값을 싣는 것만으로는 부족하고, `Error` 가 현재값인 **모든** 시점에 `failedVersion == lastFailedVersion` 이 성립하려면(§21.3.1 항등) 경계가 문면보다 먼저 서야 한다. 두 문장 사이에 정지점이 없어 이 순서는 3 항의 취소 면역 구간과 무관하며, `TARGET_ABSENT` 경로도 이 대입은 거친다(그 경로가 건너뛰는 것은 3·4 항이다).
2. `_savingState.value = Error(reason, snapshotPreserved = null, settled = false, failedVersion = version)` — 실패를 즉시 확정 표출(AppBar). `settled = false` 는 기록이 아직 끝나지 않은 1 차 전이임을 선언한다(§21.3.1). **`failedVersion` 은 이 1 차 전이에서 확정된다** — `TARGET_ABSENT` 는 아래 3·4 항(기록 블록과 그 안의 확정 재전이)을 건너뛰므로 1 차 전이가 최종값이다(그 경로는 1 차 전이에서 `settled = true` 로 세운다 — 아래 `TARGET_ABSENT` 문단·§21.3.1).
3. **`withContext(NonCancellable)` 블록 안에서** 마커 기록(`recordFailure`) → 스냅샷 기록(`recordSnapshot`) 순서로 개별 흡수 진행. 스냅샷 기록은 `recordedSnapshotVersion` memo 로 실패 version 당 최대 1 회만 재직렬화한다(§12.1 `recordedFailureVersion` 과 동형 축 — C-1 예산 완충). 이 블록은 취소에 면역이다 — 정지점(스토어 write I/O)이 취소 요청을 관측하지 않고 완주한다.
4. `_savingState.value = Error(reason, snapshotPreserved = preserved, settled = true, failedVersion = version)` — 3 항 블록 **안에서** 4 치 값으로 재전이(§21.3.1). `failedVersion` 은 2 항의 값을 그대로 싣는다 — 이 재전이 시점에 문서 version 을 다시 읽지 않는다(재독하면 3-4 항 사이의 편집 개입으로 확정값이 2 항과 달라져 §12.1 `lastFailedVersion` 항등이 깨진다). 3-4 항을 함께 취소 면역으로 묶는 것이 **불변식 I-8** 이다 — "1 차 전이(2 항)가 방출된 실패는 확정 재전이(4 항)가 반드시 뒤따른다". 이 불변식이 §21.6 ②의 표출 유예(확정값만 Snackbar 표출)를 "영원한 유예" 로 퇴화시키지 않는 근거다.

**I-8 의 예외 2 종** — 이 두 경로에서는 확정 재전이가 방출되지 않고, §21.6 ②의 표출 유예가 그 세션 안에서는 해소되지 않는 잔여로 남는다(살아있는 Error 세션에서의 관측면은 AppBar 의 Error 아이콘·팝업·상세 다이얼로그다 — §21.3.1·§21.6 ②. 세션 밖 표출은 §12.3 마커 경로가 담당한다).

- **프로세스 강제 종료** — 원리상 불가피(§21.7 1 항과 같은 축).
- **스토어 자체의 CancellationException** — 3 항 블록은 취소 **요청**의 착지를 막을 뿐, 블록 안에서 스토어 구현이 스스로 던진 CancellationException 까지 삼키지는 않는다. 그 rethrow 는 블록을 탈출해 4 항에 도달하지 못한다(협조적 취소 관례상 CE 를 흡수하지 않는 방어 분기가 의도한 동작이며, 이 이상 신호는 진단 로그로 관측한다).

대상 항목이 저장 도중 삭제된 경우(`LibraryRepository.saveDocument` 가 `SaveDocumentOutcome.TARGET_ABSENT` 반환)는 `handleSaveFailure` 를 **마커·스냅샷 기록 없이** 통과시키고(`snapshotPreserved = null`, `settled = true` 확정 — 1 차 전이가 곧 최종값이며, 보존은 원리상 무의미한 경로) 이후 저장 시도를 세션 종료까지 종결시킨다(`targetAbsent` latch — 동일 version 재시도 방벽인 `lastFailedVersion` 만으로는 편집이 계속돼 재발화하는 무한 재시도를 막지 못하기 때문이다).

**§12.3 과의 관계**: 예외 유래 실패 경로에서는 §12.3 의 3 단계 통지(`Error` 전이 / `SaveFailureStore.record` / `Logger.error`)가 유지되고, 본 절은 그 사슬에 스냅샷 기록을 나란히 추가한다. `TARGET_ABSENT` 경로는 `Error` 전이 + `Logger.error` 2 단계만 거친다(마커·스냅샷 미기록 — 바로 위 문단). `Error` 전이 자체는 양 경로 모두 위 2 단 전이로 확장된다. 통지의 비전파·개별 흡수 계약(§12.3 상단)은 변경되지 않는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/application/autosave/AutoSaveController.kt:handleSaveFailure`.

#### 21.3.1 `SavingState.Error` 확정 축 — `snapshotPreserved` 3 치 표출 계약 + `settled` 확정 축 + `failedVersion` 억제 해제 판별자 [목표 설계]

`Error(reason, snapshotPreserved: Boolean?, settled: Boolean, failedVersion: Long)`. 유일 생산자는 `AutoSaveController` 이며 네 필드 모두 기본값이 없다(매 전이가 명시 선언). `reason` 은 실패 원인(분류 · 진단 코드)이고, 표면 문면은 표시 계층이 분류로 만든다 — Snackbar 는 분류 문면만, AppBar 상세 다이얼로그는 분류 문면 + 진단 코드([ADR-0189](../../Decisions/ADR-0189-저장로드실패문면의표면별진단수준과분류운반.md)).

| 값 | 의미 | 대표 사례 |
|---|---|---|
| `true` | 이번 실패의 편집 스냅샷이 보존됨 | 정상 경로 |
| `false` | 보존을 시도했으나 실패 | 디스크 풀 등 사이드카 write 동반 실패, 또는 원 저장 실패가 직렬화 단계 자체(media byte 해석 실패 등)에 있어 스냅샷 기록의 직렬화도 동일하게 실패한 경우(§21.6 (iv)) |
| `null` | 보존 시도 이전(1 차 전이 값) 또는 대상 삭제로 보존이 무의미 | `TARGET_ABSENT` |

문면이 보존 성공 여부를 오도하지 않는다는 계약을 타입으로 강제한다 — 예컨대 `TARGET_ABSENT`("삭제되어 저장할 수 없습니다")에 `false`("보존도 실패했습니다")를 씌우면 사용자가 존재하지 않는 스냅샷을 찾게 된다.

`settled` 은 이 `Error` 값이 이번 실패의 **최종 표출값**인지를 선언한다 — 표출 투영(§21.6 ②)이 이 축만 읽어 Snackbar 표출 여부를 결정한다. **AppBar 는 이 축과 무관하게 `Error` 값이면 아이콘·팝업·상세 표면을 제공한다** — 상세 다이얼로그는 미확정값에서도 접미사 없는 실패 사실만 전달하므로 보존 여부를 오도하지 않는다(§21.6 ②). `settled` 축으로 갈리는 것은 팝업 "지금 저장" 의 활성 여부와 Snackbar 표출 여부다.

| 값 | 의미 | 생산 지점 |
|---|---|---|
| `false` | 1 차 전이 — 기록 착수 전, 곧 확정 재전이가 뒤따른다(불변식 I-8, §21.3) | §21.3 2 항 |
| `true` | 확정 재전이 — 이번 실패의 최종 표출값 | §21.3 4 항, 또는 `TARGET_ABSENT`(1 차 전이가 곧 확정) |

`snapshotPreserved` 와 `settled` 는 독립 축이다 — `TARGET_ABSENT` 는 `settled = true` 이면서 `snapshotPreserved = null` 인 조합(확정됐지만 보존 시도는 애초에 무의미)으로, 두 축을 하나로 합치면 이 조합을 표현할 수 없다.

**`failedVersion` — 억제 해제 판별자(편집 단위)**: 실패한 그 시도가 진입 시 캡처한 문서 version 이다. 같은 편집분의 반복 실패(수명주기 flush 재실패·수동 재시도 재실패)는 항상 같은 값을 갖고, 새 편집이 개입한 뒤의 실패는 다른 값을 갖는다. 1 차 전이(§21.3 2 항)에서 확정되며 확정 재전이(4 항)는 같은 값을 그대로 싣는다 — `TARGET_ABSENT` 는 확정 재전이를 건너뛰므로 1 차 전이가 최종값이다. §12.1 의 루프 재진입 경계 값 `lastFailedVersion` 과 항등이다 — `Error` 가 현재값인 **모든** 시점에 `failedVersion == lastFailedVersion` 이며, 이 전 시점 항등은 경계 대입이 1 차 전이보다 앞에 놓이는 생산 순서(§21.3 1 항이 소유)로 성립한다. `Error` 의 값 동등성(`equals`)에 참여한다 — 같은 사유·같은 보존 판정의 *새 편집분* 실패가 상태 방출의 동일값 무방출을 넘어 표출 층에 도달하는 근거가 이 필드이며(§21.6 ② dismiss 재무장의 유일한 발화 근거), 동등성에서 제외되면 그 재무장이 무발화로 퇴화한다. 표출 정체성(`Show` 2 필드, §21.6 ②)에는 편입되지 않는다 — 이 값은 억제 해제 축만 소비하고, 자동 재방출 접기(안정 상주)는 별도로 무접촉이다.

`snapshotPreserved`·`settled`·`failedVersion` 세 축은 서로 독립이다 — 예컨대 같은 `failedVersion` 을 가진 실패가 재시도 후 `snapshotPreserved` 값만 달리 재확정될 수 있다(디스크 상태 변화 등).

### 21.4 감지·읽기·주입 — Editor 재진입 게이트 [계약]

`EditorScreenHost` 의 `LoadResult` 는 `Loading` / `Success(item, document, recovery: RecoverySnapshotMeta?)` / `NotFound` / `Error(cause, item: LibraryItem?, recovery: RecoverySnapshotMeta?)` 4 분기이며, 복구 게이트가 관여하는 것은 `Success` · `Error` 두 분기다. `recovery` 는 `produceState` 안에서 `findProposable` 을 1 회 조회한 결과다.

**진입 전 필수 선택 modal** — `recovery != null` 이면(성공 로드 후이든, 로드 자체가 실패했든) `RecoveryProposalDialog` 가 `EditorContent` composition **이전**에 표출된다(`DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)`). `NotFound` 와 `Error(item == null 또는 recovery == null)` 은 기존 `LoadFailedDialog` 로 무변경 — 복구 제안은 **Editor 재진입 경로에 한정**되며 그 밖(항목 조회 자체 실패, 스냅샷 부재)은 이 절의 대상이 아니다.

선택 결과:

- **복구** — `readDocument(item.id)` 로 읽은 문서(저장소가 본문 항목까지 검증하고 원본을 올리지 않은 채 돌려준다)로 `EditorContent(recoveredEntry = true)` 에 진입한다 — host 는 다시 검증하지 않고, 원본은 설치 뒤 원본 상주 관리자가 보이는 페이지부터 올린다(§33 · [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §9.2). 이 문서는 `openForRecovery` 를 경유해 도메인 검증(`DocumentValidator.validate`)을 **생략**한 상태로 도착하지만, `EditorContent` 의 표준 재-layout 경로(로드본과 동일)를 그대로 타므로 표시 경계류 위반은 재-layout 이 자연 정규화한다(`Specs/domain-model/docunote-domain-model-spec` 의 검증 invariant 는 재저장 시 표준 게이트에서 다시 확인된다).
  - 진입 효과가 `EditorViewModel.installRecoveredDocument(sourceKey, document, bodies, cursor, selection)` 을 호출한다 — `installDocument` 와 동일한 멱등 가드(`installedSourceKey`)를 공유해 재호출(Activity 재생성 등)이 세션 편집분을 되감지 않게 하되, **`markInstalled()` 를 호출하지 않는다**. 그 결과 복구본은 `documentVersion` 증가가 그대로 dirty 로 반영되어 표준 자동 저장이 본 파일에 영속화한다(§12.1 dirty 판정 재사용 — 별도 저장 경로 없음).
  - 스냅샷이 손상되어 `readDocument` 가 `null` 을 반환하면 저장소가 이미 양 파일을 소거한 상태이고, host 는 "복구할 수 없습니다" 표출만 하고 표준 경로(디스크 본 로드 또는 `LoadFailedDialog`)로 폴백한다.
- **폐기** — `clear(item.id)` 호출(흡수) 후 표준 경로로 진입(`Error` 분기는 `onNavigateUp`).

선택 상태는 `rememberSaveable(key = itemId)` 로 보존된다 — 선택 전 이탈(앱 전환·프로세스 종료)은 `EditorContent` 가 composition 되지 않은 상태이므로 자동 저장이 기동한 적이 없고, 따라서 저장 성공 소거 훅(§21.5)이 발화할 수 없다. 이 렌더 분기 결선(불변식 I-EG2 — §21.4.1)으로 **Editor 쪽 소거 경로는 미선택 사이드카를 지우지 못한다**. Editor 밖에서 본 파일을 다시 쓰는 앱 조작인 Library 의 이름 변경도 미선택 사이드카를 지우지 않는다 — 이름 변경은 본문을 다시 써서 본 파일의 수정 시각을 바꾸지만, 그 재기록을 내용 비승계 재기록으로 써서 사이드카의 계보(세대 대조 기준선)를 이월하므로 다음 진입의 `findProposable` 이 그 사이드카를 계속 제시한다([Library Spec](../library/docunote-library-spec.md) §9.3 · LIB-INV16 · [ADR-0211](../../Decisions/ADR-0211-이름변경재기록의복구사이드카계보이월.md)). 복구본은 이름 변경 전 표시명을 싣고 있지만, 복구 뒤 첫 저장은 Library 저장소가 쓰는 문서의 표시명을 항목 표시명으로 맞추므로(Library Spec LIB-INV15) 새 이름이 유지된다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:LoadResult`, `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/RecoveryProposalDialog.kt:RecoveryProposalDialog`.

#### 21.4.1 불변식 I-EG2 — 렌더 분기와 소거 훅의 상호 배제 [목표 설계]

사용자 선택 없이 사이드카가 소멸하는 경로는 없다(문서가 남아 있는 한 — 문서 삭제 · Missing 은 §21.5 의 처분 지점이다). Editor 밖의 이름 변경은 계보를 이월해 이 성질을 깨지 않는다(§21.4). Editor 쪽 이 성질은 **렌더 분기 사실**에 의존한다 — modal 미선택 상태에서 `EditorContent` 가 composition 되면(결선 실수) 자동 저장이 기동해 소거 훅이 미선택 사이드카를 지울 수 있다. 이 결선을 지키는 것은 `LoadResult.Success(recovery != null)` && 미선택 시 `EditorContent` 가 호출되지 않는다는 사실이며, 값 오라클이 아니라 소스 텍스트(렌더 분기) 게이트로 검증한다.

### 21.5 수명 규칙 [계약]

| 처분 지점 | 트리거 | 연산 |
|---|---|---|
| 저장 성공 | `saveOnce` 성공 확정 밖 독립 블록 | `clearRecoverySnapshot()` — `withContext(NonCancellable)` 블록에서 마커 소거(`clearFailureRecord()`)와 나란히 취소에 면역으로 완주한다. 소거 실패는 저장 성공 판정을 뒤집지 않는다(§12.1 의 I-3 흡수 원칙 재사용) |
| modal "폐기" | 사용자 선택 | `clear(itemId)` |
| 문서 삭제 | `LibraryRepository.delete` | `clear(itemId)` (마커 정리 훅과 나란히) |
| reconcile Missing | 인덱스 로드 시 | 제거 항목별 `clear(itemId)` |
| reconcile sweep | `performLoadAndReconcile` 말미 | `purgeOrphans(생존 item id 집합)` — 항목별 훅이 놓친 잔존 사이드카 일괄 회수. **생존 항목이 0 개면 sweep 을 건너뛴다** — sweep 은 인덱스를 유일 진실로 삼으므로, 인덱스 로드·재구성이 일시적 I/O 이상으로 빈 결과를 준 상황에서 그대로 실행하면 실제로는 살아 있는 항목의 사이드카까지 전량 orphan 으로 오판해 지운다. 건너뛴 대가는 진짜 orphan 이 다음 로드까지 한 회차 더 생존하는 것뿐이고, 라이브러리가 실제로 빈 상태로 지속되는 동안 잔존 사이드카가 회수되지 않는 잔여는 수용한다 |
| 세대 불일치·본 파일 부재 | `findProposable` 내부 | 제시하지 않고 즉시 cull — Library 이름 변경의 재기록은 계보를 이월하므로 세대 불일치를 만들지 않는다(Library Spec LIB-INV16) |
| 손상 payload | `readDocument` 내부 | 제시하지 않고 즉시 cull |

보존 기한(자동 만료)은 없다 — 항목당 최신 1 세대만 유지되고(신규 실패가 구 세대를 원자 교체), 소멸은 위 표의 처분 지점을 통해서만 일어난다. 세대 대조 산식(mtime 기준선)과 파일 배치는 `RecoverySnapshotStore` 구현(Library 모듈)이 소유한다 — 정본은 [Library Spec](../library/docunote-library-spec.md) §9.2 · §9.3 이며, 이후의 성공 저장 · 시계 역행 · 백업 복원처럼 본 파일의 수정 시각을 바꾸는 쓰기는 세대 불일치로 판정되고, 이름 변경의 재기록은 계보를 이월해 세대 불일치를 만들지 않는다(§21.4).

코드 대응: `app/src/main/java/com/starpiece/docunote/application/autosave/AutoSaveController.kt:AutoSaveController`.

### 21.6 표출 규약 — modal / Snackbar 3 표출 [계약]

세 표출은 모두 `EditorScreenHost` 의 독립 채널이며 명령 dispatch 결과 채널(§11.2 `ExecutionOutcome`)에 얹지 않는다.

| # | 표출 | 조건 | 문면·부가 규칙 |
|---|---|---|---|
| ① | 복구 제안 modal | 진입 시 `recovery != null` | **문면 출처** — 실패 시각·사유(실패 원인 — 사유 줄은 분류 문면 + 진단 코드, 분류가 없는 구 레코드는 "원인을 알 수 없습니다", [ADR-0189](../../Decisions/ADR-0189-저장로드실패문면의표면별진단수준과분류운반.md))는 `SaveFailureStore.get` 마커가 **정본**, 마커 부재 시에만 사이드카 meta 로 폴백(두 기록은 독립 흡수라 한쪽만 성공하는 상태가 정상 계약 — §12.3). 시각 포맷은 `formatFailureTimestamp` 단일 함수 재사용(포맷 2 벌 금지) |
| ② | 세션 내 실패 Snackbar | `SavingState.Error` 의 **확정 전이**(`settled = true`) | **표출 구조** — **제어(seam) / 값(투영) / 렌더(host content)** 3자 분담이다. `SaveFailureSnackbarEffect` seam(`app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SaveFailureSnackbarEffect.kt`)이 `savingState` 를 표출 투영(`projectSaveFailurePresentation` — `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SaveFailurePresentation.kt`)으로 접어 소비하고, 투영 `Show` 로부터 표출 descriptor 를 만들어 1 회 표출한다. 렌더는 공유 host content(`SaveFailureSnackbarHost` — `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SaveFailureSnackbarHost.kt`)가 소유한다 — descriptor 유형별로 분기해 그리며, descriptor 와 host 가 하향한 활성값만 읽고 문면을 재조립하지 않는다. `Saving`·미확정 전이(`settled = false`)는 투영이 방출을 유예한다 — Snackbar 채널만 잠시 비고, AppBar 는 그 사이에도 즉시 Error 를 보여준다(§21.3.1). 확정 전이만 §21.3.1 의 3 치 문면으로 표출된다(**이 확정값 한정은 Snackbar 채널의 계약이다** — AppBar 표면(아이콘·팝업·상세 다이얼로그)은 §21.3.1 원칙대로 `settled` 축과 무관하게 `Error` 값이면 가용하다) — `duration = Indefinite`, `withDismissAction = true` 는 seam 이 투영 `Show` 로부터 만드는 표출 descriptor 가 명시한다; 공유 host content 는 그 descriptor 와 host 가 하향한 활성값만 읽고 문면을 재조립하지 않는다. **action 부착 조건** — `snapshotPreserved != null` 인 확정값에 한해서만 action **"지금 저장"**(`autoSave.flushNow()` 재사용)을 붙인다. `null` 인 확정값(`TARGET_ABSENT` — `targetAbsent` latch 가 선 최종값)에서는 action 을 부착하지 않는다 — "지금 저장" 이 그 latch 에 걸려 무반응이므로(§21.3), 눌러도 아무 일이 일어나지 않는 action 을 노출하지 않는다. **상주 표출** — action("지금 저장")은 hoist 된 위임을 직접 실행하며 Snackbar 를 소거하지 않는다(반환은 dismiss 뿐이며 action 복귀 경로가 없다). 표출이 떠 있는 동안에는 투영 값(`Show` 동등성)이 바뀔 때만 교체되고(성공 → 소거, 다른 확정값 → 새 표출), 같은 확정값의 재시도 실패는 표출을 유지한다(재생성 없음). action 의 활성은 투영 actionable(host 산출·하향)이 라이브로 정한다 — Saving·미확정 구간은 일시 비활성이며 방벽은 여전히 saveMutex 다. **사용자 dismiss(X) — 억제와 재무장**. 억제 기준선(억제 해제 정체성 — `failedVersion`, §21.3.1)은 표출 개시 시점의 확정 identity 에서 출발해 **표출이 떠 있는 동안 착지한 최신 확정 identity 로 전진한다**(미확정 값은 기준선을 덮어쓰지 않는다). 자동 재방출의 접기(위 항)와 dismiss 억제는 **서로 다른 축의 값 동등성**으로 판정된다 — 표출 정체성(`Show` 값)이 같으면 새 방출을 접고, 억제 해제 정체성(`failedVersion`)은 표출 기간 중 전진한다. dismiss 는 **그때까지 통지된 편집분 전부**를 억제하고, 그 뒤 새 편집분의 확정 실패가 착지하면 재무장해 재표출한다. **같은** 기준선의 재실패(수명주기 flush 재실패·수동 재시도 재실패)는 재표출하지 않는다 — 그 국면의 재시도 피드백은 AppBar 상주 표면(아래 "저장 개시 표면" 항)이 담당한다(이 조건부는 살아있는 Error 세션에 한정된다 — ③ 재진입 마커 국면에는 적용되지 않는다). **억제 수명** 은 identity(`failedVersion`) 값 × composition 세션이다 — 이 앱은 회전을 봉쇄하고(`AndroidManifest.xml` `screenOrientation="landscape"`) 화면 이탈이 곧 세션 소멸이므로, composition 재생성을 안전판으로 두지 않는다. **수용 잔여(D21)** — X(dismiss)는 action 바로 오른쪽에 간격 없이 놓인다(material 기본 배치, host content 는 이 배치를 그대로 따른다). 정착 상태에서 경계 인접 탭이 dismiss 로 갈 수 있으며 이는 수용된 잔여다 — 그 국면의 재시도 수단은 AppBar Error 팝업과 재무장이 담당한다. D22 로 dismiss 는 표출 중 착지한 편집분까지 억제하므로, 오탭 dismiss 직후의 회수 경로는 AppBar Error 팝업 단일이며 Snackbar 는 새 편집분의 확정 실패가 착지해야 돌아온다. **소거** — 저장 성공(`Idle`) 시 투영이 소거 명령을 방출하고 seam 의 구독(`collectLatest`)이 진행 중이던 표출 블록을 취소해 Snackbar 를 제거한다 — 구독측의 취소가 소거하는 것이지, LaunchedEffect 의 재시작이 소거하는 것이 아니다(이 seam 의 effect key 는 `Unit` 고정이며 재시작하지 않는다 — 자기취소를 원천 배제하기 위함, 아래 실행 컨텍스트 항 참조). **실행 컨텍스트** — action 의 저장 개시(`onManualSave`)는 공유 host content 가 직접 호출하며(seam 은 이 위임을 소비하지 않는다), 표출 effect 의 표시 수명이 아니라 `applicationScope` **장수명 scope** 에서 실행된다([ADR-0050](../../Decisions/ADR-0050-사용자개시저장의장수명scope실행계약.md)) — 화면 이탈·회전으로 표출 effect 가 취소돼도 진행 중인 저장은 완주한다. 그 저장은 `saveMutex`(§12.1)에 도달해 자동 저장 경로와 직렬화되며, **연타의 실 방벽은 이 mutex 다** — [ADR-0048](../../Decisions/ADR-0048-사용자개시1회수동저장액션도입.md) :42 이 서술한 "저장 뮤텍스가 연타를 직렬화" 논거는 이 결선에서 비로소 성립한다(수동 저장이 처음으로 실제 mutex 에 도달하므로). **저장 개시 표면 — 둘**([ADR-0054](../../Decisions/ADR-0054-저장실패재시도표면의이중화AppBar팝업중개.md)) — "지금 저장" 은 이 Snackbar action 과 AppBar Error 팝업(`flushNow()` 재사용, 클릭 → 팝업의 "지금 저장" 항목) 두 표면에서 개시할 수 있다. 두 표면 모두 saveMutex 도달 전 단계의 UI 층 완충이며, 연타 직렬화의 본체는 이 mutex 다. 팝업 "지금 저장" 의 활성 조건은 Snackbar action 부착 조건과 동일한 투영 actionable(`snapshotPreserved != null` 인 확정값)이며 host 가 산출해 하향한다 — `TARGET_ABSENT`·미확정 구간은 비활성이다. 이 표면 확장은 진입점 수(§12.1 "자동 3 + 사용자 개시 1")를 늘리지 않는다 — 코드 경로 계수는 그대로이고 그 1 개 경로에 도달하는 UI 표면만 둘이 됐다 |
| ③ | 재진입 마커 Snackbar (§12.3 기존) | `EditorContent` 진입 시 1 회 (`LaunchedEffect(item.id)`) | **억제 규칙** — 복구를 채택해 진입한 세션(`recoveredEntry == true`)에서만 억제한다(①이 같은 사실을 이미 전달했으므로). **폐기** 선택 세션과 스냅샷 손상 폴백 세션은 `recoveredEntry == false` 이므로 마커(별개 기록)에 의한 ③ 표출이 유지된다 — 복구가 성립하지 않았다는 사실 자체를 사용자가 관측해야 한다. 공유 host content 는 descriptor 유형으로 분기한다 — 이 표출은 ②의 앱 소유 descriptor 가 아니므로 기본 렌더를 그대로 받는다 |

"지금 저장" 은 `AutoSaveController.flushNow()` 재사용이다 — 신규 저장 API 나 자동 재시도 루프를 도입하지 않는다(§12.1 의 재진입 경계를 명시 호출로 우회하는 기존 계약 그대로). 사용자 1 회 개시로만 발화하며, 실패 상태가 지속되는 한 자동으로 다시 시도하지 않는다.

### 21.7 커버 한계 (R11) [계약]

본 최후 방어선이 보존을 보장하지 않는 경로 4 종을 명시한다 — "저장 실패 시 편집 스냅샷을 격리 보존한다"는 문면의 과잉 해석을 막기 위함이다.

1. **프로세스 킬·크래시**: 기록 트리거는 §21.1 의 자동 저장 실패 경로(`handleSaveFailure`) 하나뿐이다. 프로세스가 강제 종료되거나 크래시하면(자동 저장 루프의 다음 debounce 주기 도달 전) 그 사이 편집은 기록되지 않는다. 예방적 스냅샷이나 `ON_PAUSE` 보강은 도입하지 않는다.
2. **디스크 풀 등 사이드카 write 동반 실패**: `SavingState.Error.snapshotPreserved = false` 로 정직하게 표출된다(§21.3.1) — 침묵하지 않는다.
3. **대상 항목이 저장 도중 삭제된 경우** (`TARGET_ABSENT`): 세션 내 관측(Snackbar/AppBar)은 성립하나 편집 스냅샷은 보존되지 않는다 — 기록 즉시 orphan(제시 경로 없음)이 되는 write-only 기록을 피하기 위한 의도적 처분이다.
4. **실패 원인이 직렬화 단계 자체에 있는 유형** (media byte 해석 실패·OOM 등): 원 저장 실패를 일으킨 것과 동일한 직렬화 경로가 스냅샷 기록에도 쓰이므로 사이드카 기록도 동일하게 실패한다 — `snapshotPreserved = false` 로 표출된다(2 항과 동일 축).

코드 대응: `app/src/main/java/com/starpiece/docunote/application/autosave/AutoSaveController.kt:handleSaveFailure`.

### 21.8 모듈 용어 [위임]

→ §22.

---

## 22. 모듈 용어 [계약]

§18.6·§19.6·§20.7·§21.8·§23.7 이 담던 용어를 이 절로 통합한다.

| 용어 | 정의 (이 컨텍스트에서의 의미) | 코드 대응 |
|------|------|------|
| IME 기본 focus 소유자 | invisible BasicTextField — 화면 진입 시 최초 점유하고, §18.1 조건 하에 조건부로 focus 를 되찾는 (reclaim) 대상. "화면 안 유일한 focusable 노드" 를 의미하지 않는다 — 편집형 필드 등 다른 focusable 노드가 공존할 수 있다 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt` — invisible BasicTextField + `imeFocusRequester` |
| 재획득 (reclaim) | IME 기본 focus 소유자가 focus 상실 후 §18.1 조건 하에 focus 를 자동으로 되찾는 동작. 무조건이 아니라 편집형 양보 신호가 없을 때만 발화한다 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorImeSession.kt:shouldReclaimImeFocus` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorImeSession.kt:ImeFocusReclaimEffect` |
| 편집형 양보 (claim) | 편집형 입력 필드가 focus 를 쥔 동안 §18.1 재획득을 억제하기 위해 올리는 신호. 카운터로 집계되며 필드 이탈 시 release 가 보증된다 | `app/src/main/java/com/starpiece/docunote/presentation/compose/util/EditableFocusClaimState.kt:EditableFocusClaimState` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/EditableFocusClaimState.kt:applyEditableFocusClaimDelta` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/EditableFocusClaimState.kt:onClaimChanged`(호출측은 이 참조를 onFocusClaimChanged 콜백 파라미터로 전달한다) |
| 진입 리다이렉트 | 편집 진입 호스트의 focus 그룹(앱 바 + Editor 화면)이 Compose focus 가 빈 상태의 첫 진입을 재획득과 같은 판정식으로 배정하는 동작 — 양보가 없으면 IME 기본 focus 소유자에게 그 자리에서, 양보가 있으면 진입 취소(§18.1). 재획득의 동기 형태다 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorFocusEntry.kt:editorFocusEntryRedirect` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorFocusEntry.kt:editorFocusEntryTarget` |
| 진입 홀더 | 편집 창 focus 진입 홀더 — IME 기본 focus 소유자의 요청자와 편집형 양보 카운터를 한 벌로 묶은 것. 편집 진입 호스트가 만들어, 진입 리다이렉트와 Editor 화면(IME 통로 필드 결선 · 재획득 · 양보 집계)이 같은 인스턴스를 쓴다(§18.1 · §18.5) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorFocusEntry.kt:EditorFocusEntry` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorFocusEntry.kt:rememberEditorFocusEntry` |
| 스크롤 보유 탭 | §19.1 계약을 만족하는 탭 — 콘텐츠 루트 `Column` 이 `verticalScroll` 조상을 보유한다. 현행 4탭 전건이 이에 해당하고, 신설 탭의 기본값도 이 쪽이다 | §19.4 정의처의 스크롤 보유 탭 소스 집합 |
| 무스크롤 탭 | 위 계약을 만족하지 않는 탭 — 우주에서 스크롤 보유 탭을 뺀 여집합이며 현재 공집합이다. 콘텐츠가 패널 세로 예산을 넘으면 압착·클립되므로, 이 탭에만 성립하는 판정(세로 예산 초과 부기 등)은 대상이 비어 도달 불가 상태다 | §19.4 정의처의 무스크롤 탭 소스 집합 |
| carrier (Run) | `text = ""` 인 `Run` 으로서 빈 문단의 문자 서식 운반체. Domain Model 상 특별 타입이 아니다 | `app/src/main/java/com/starpiece/docunote/domain/document/model/Run.kt` |
| 승계 기준 F | 분리 지점의 실효 서식 조회 산식 — `findRunAtOffset` 경계 정책의 재사용 | `app/src/main/java/com/starpiece/docunote/domain/document/ParagraphLookups.kt:findRunAtOffset` · `app/src/main/java/com/starpiece/docunote/domain/document/ParagraphLookups.kt:findRunIndexAtOffset` |
| 복구 스냅샷 (사이드카) | 저장 실패 시점의 편집 문서 본문을 본 `.dnote` 와 분리 보존한 사본 — 도메인 검증을 통과했다는 보장이 없는 상태 그대로 담긴다 | `app/src/main/java/com/starpiece/docunote/domain/library/repository/RecoverySnapshotStore.kt` |
| 진입 전 게이트 | `EditorContent` composition 이전에 강제되는 필수 선택 modal — 미선택 상태에서는 자동 저장이 기동하지 않는다 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/RecoveryProposalDialog.kt:RecoveryProposalDialog` |
| 세대 (generation) | 사이드카 기록 시점의 본 `.dnote` 상태(mtime 기준선)와 현재 상태의 대조 단위 — 계보가 끊기면 제시하지 않는다 | `app/src/main/java/com/starpiece/docunote/domain/library/repository/RecoverySnapshotStore.kt:findProposable` |
| 억제 해제 identity (`failedVersion`) | dismiss 억제를 해제하는 편집 단위 판별자 — 표출 개시 시점의 확정 판별자에서 출발해, 표출이 떠 있는 동안 착지하는 최신 확정 판별자로 전진한다(억제 기준선, §21.6 ②). 표출 정체성(`Show` 값 동등성, 자동 재방출 접기 소유)과는 분리된 축이다. 필드는 1 차 전이부터 값을 갖고, 억제 판정에 쓰이는 투영 산출(`saveFailureSuppressionIdentity`)만 확정 실패에서 값을 갖는다(미확정·`Idle`·`Saving` 은 `null`) | `SavingState.Error.failedVersion`, `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SaveFailurePresentation.kt:saveFailureSuppressionIdentity` |
| 상주 표출 | 세션 내 실패 Snackbar 가 action 실행에 소거·재생성되지 않고, (dismiss 억제가 걸리지 않은 표출 기간 동안) 투영 값(`Show` 동등성)의 교체로만 갱신되는 표출 방식(§21.6 ②) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SaveFailureSnackbarHost.kt:SaveFailureSnackbarHost`, `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SaveFailureSnackbarEffect.kt:toSnackbarVisuals` |
| 표출 descriptor | seam 이 투영 `Show` 로부터 만들어 host 에 넘기는 커스텀 SnackbarVisuals — 문면·actionLabel·duration·dismissAction 을 싣는다. host content 는 이 유형으로 분기해 렌더하며 문면을 재조립하지 않는다(§21.6 ②) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SaveFailureSnackbarEffect.kt:SaveFailureSnackbarVisuals`, `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SaveFailureSnackbarEffect.kt:toSnackbarVisuals` |
| 시각 라인 (wrap 라인) | 정의는 [LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md) §17 이 소유한다 (라인 격자를 소유한 모듈이 용어의 본가). 본 문서에서는 Up/Down 이동과 bare Home/End 가 다루는 이동 단위로 쓴다(§23.1) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:locateVisualLine` |
| 목표 X (goal X) | 연속된 수직 이동(Up/Down) 동안 유지되는 contentArea-local caret X 좌표 — 워드프로세서의 "caret이 기억하는 가로 위치" 관용을 구현한다. `EditorViewModel.verticalGoal` 이 보유하고 (Document 인스턴스, Cursor 값) 쌍 결합(`I-EE3`)으로 무효화한다(§23.2) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:verticalGoal` · `app/src/main/java/com/starpiece/docunote/domain/editor/CursorTarget.kt:goalXInContent` |
| wrap 경계 caret 상한 (`I-EE8`) | 시각 라인 위에 실제로 그려지는 마지막 caret offset — 말단·비말단을 가리지 않고 그 라인의 `endCharOffset` 그대로다. 비말단 라인의 그 자리는 `Cursor.affinity = Upstream` 으로 표현된다. 수직 이동 착지·`MoveDirection.LineEnd`·문서 최하단 clamp 가 공유하는 단일 정의(§23.4) | `app/src/main/java/com/starpiece/docunote/domain/layout/model/ParagraphLineLayout.kt:lineEndCaretOffset` |
| affinity | 같은 `charOffset` 이 두 시각 위치(wrap 경계·페이지 fit 경계)를 가질 때 어느 쪽인지를 가르는 `Cursor` 의 1비트 축(§3.1). 소비 질의가 유효성을 판정하는 힌트이며, 문서 안에 영속하지 않는 세션 내 축이다 | `app/src/main/java/com/starpiece/docunote/domain/editor/Cursor.kt:Cursor` · `app/src/main/java/com/starpiece/docunote/domain/layout/model/CursorAffinity.kt:CursorAffinity` |
| upstream / downstream | `CursorAffinity` 의 두 값 — upstream 은 앞(위) 시각 라인의 끝에 caret 을 그리고, downstream 은 다음(아래) 시각 라인의 시작에 그린다. downstream 이 기본값(현행 거동)이다 | `app/src/main/java/com/starpiece/docunote/domain/layout/model/CursorAffinity.kt:CursorAffinity` |
| 텍스트 단위 범위 (`TextUnitRange`) | 문단 plain text 안 한 단어 / 문장 / 문단의 char offset 반개구간 `[start, endExclusive)` — `SelectWordAt`(§24.1)·`SelectTextUnitAt`(§24.10) 이 selection 의 anchor / focus 로 승격시키는 값이다. 지점에 그 단위 범위가 없으면 범위 자체가 부재(`null`)이며 영-길이 범위로 표현하지 않는다 | `app/src/main/java/com/starpiece/docunote/domain/editor/TextBoundaryResolver.kt:TextUnitRange` |
| 텍스트 컨텍스트 메뉴 신호 (`TextContextMenuRequest`) | 메뉴 **종류만** 싣는 표출 신호(`Selection` / `Caret`) — `Selection` 은 비-collapsed selection 의 파생이라 수명이 그 선택과 결속되고, `Caret` 은 1 회성이다. 기하는 싣지 않고 소비측이 표시 시점에 산출한다(§24.4). 선택 element 메뉴 신호와 타입이 달라 값 병합이 성립하지 않으며, 화면 hub 가 element 메뉴 신호가 non-null 인 동안 텍스트 신호를 렌더용으로 `null` 하향해(`resolveRenderedTextContextMenuRequest`) 표출 공존을 배제한다 | `app/src/main/java/com/starpiece/docunote/application/viewmodel/text/TextContextMenuRequest.kt:TextContextMenuRequest` |
| 선택 fragment (`SelectionFragment`) | 정의는 [LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md) §13.1 이 소유한다 (선택 기하를 산출하는 모듈이 용어의 본가). 본 문서에서는 하이라이트 렌더(§24.3)와 메뉴 anchor 산출(§24.4)이 공유하는 질의 산출물로 쓴다 | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:resolveSelectionBounds` |
| anchor 세로 gap | 텍스트 컨텍스트 메뉴의 상·하 anchor 를 기준 rect 에서 각각 위·아래로 물리는 EMU 간격(약 2mm, §24.4) — 선택 element 의 회전 핸들 오프셋과 별개 상수다(텍스트 selection·caret 에는 회전 핸들이 없어 그 상수의 근거가 성립하지 않는다) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/TextContextMenuAnchor.kt:TEXT_CONTEXT_MENU_ANCHOR_GAP_EMU` |
| 하단 anchor 핸들 여유 | 비-collapsed selection 메뉴의 하단 anchor 에만 더하는 화면 dp 고정 여유(선택 핸들 시각 지름 25 dp + 여백 4 dp, §24.4) — 메뉴가 선택 아래로 뒤집혀 놓일 때 Popup 상단이 핸들 시각 하단 아래에 오게 한다. 표시 시점 배율로 나눠 page-local EMU 로 환산하므로 화면에서는 배율 무관 일정하다. 그 환산 함수는 element 선택 chrome (§27) 과 공유하는 화면 길이 → page-local EMU 권위다 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/TextContextMenuAnchor.kt:TEXT_CONTEXT_MENU_HANDLE_CLEARANCE_DP` · `app/src/main/java/com/starpiece/docunote/presentation/layout/ScreenLengthConversions.kt:screenLengthToPageLocalEmu` |
| 기대 에코 (expected echo) | IME 배치 flush 가 뒤늦게 올리는, 앱이 방금 자기 손으로 닫은 조합 텍스트와 동일한 값 — 새 입력이 아니라 배치 잔존물이므로 dispatch·대입·통지 없이 흡수한다(§25.2) | `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeInputCoordinator.kt:expectedEcho` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeBufferGuards.kt:isExpectedEcho` |
| IME 배치 경계 (batch boundary) | IME 가 여러 편집 명령을 `beginBatchEdit`~`endBatchEdit` 로 묶어 한 번에 flush 하는 경계 — 앱은 이 경계 진행 여부를 질의할 공개 API 를 갖지 않는다(§25.1) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorKeyRouting.kt:resolveBareKeyRoute` |
| 재동기 (resync) | coordinator 버퍼를 빈 값으로 되돌려 모델과의 정합을 다시 세우는 동작 — 거부된 값 뒤(`resyncBufferToModel`) 또는 자기 dispatch 뒤 버퍼가 모델 커서 직전 텍스트의 접미가 아니게 된 뒤(§25.3) 발생하며, 재정합 직후 관측한 모델 상태로 기대 상태를 다시 기준선 잡는다 | `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeInputCoordinator.kt:resyncBufferToModel` |
| 건전성 술어 (mapping health) | 도착한 IME 값의 편집 구간이 버퍼→모델 사상으로 안전하게 착지할 수 있는지 판정하는 순수 함수 — 버퍼 중간 편집·문단 경계 밖 제거·창 초과·커서 미해상을 거부 사유로 분류한다(§25.3) | `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeBufferGuards.kt:assessImeMappingHealth` |
| 앱 발 재시작 (app-initiated restart) | coordinator 의 프로그래밍적 버퍼 대입(I-EE6 의 두 쓰기 — 비어 있지 않던 버퍼를 비움 · text 를 보존한 채 조합만 닫음)이 Compose `EditingBuffer` 와의 불일치를 만들어 유발하는 IME 세션 재시작 — 그 창의 IME 입력은 플랫폼이 무음 폐기한다(known limitation, §25.5) | `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeInputCoordinator.kt:updateBuffer` |
| 삽입 base | 선택 대체·재입력 시 새 Run 의 base 서식이자, 선택 중 새 페이지 삽입의 첫 문단 carrier 서식. 비-collapsed 는 **선택 첫 문자를 포함하는 길이>0 Run**(전방 경계 — 그 offset 이후 실 문자가 없으면 F 로 폴백)이며, 분리 지점 조회인 **승계 기준 F**(경계에서 직전 Run)와 값이 다를 수 있다 — 적용 범위는 선택 대체(§4.1.4)와 선택 중 새 페이지 첫 문단(§8.1) 두 경로, 그리고 보이는 글자가 없는 선택의 툴바 서식 표시(§11.4.3) 한정 | `app/src/main/java/com/starpiece/docunote/domain/editor/SelectionFormat.kt:insertionBase` |
| 선택 범위 서식 요약 | 비-collapsed 선택 범위 안 보이는 글자(길이 > 0 Run)들의 문자 서식을 필드별로 요약한 값 — 필드마다 모두 같으면 그 값, 다르면 혼합(`null`), 그리고 범위 첫 보이는 글자의 서식(`leading`). 보이는 글자가 없으면 삽입 base 를 균일 값으로 쓴다. 툴바 서식 표시의 원천(§11.4.3) | `app/src/main/java/com/starpiece/docunote/domain/editor/SelectionFormat.kt:summarize` |
| 혼합 (서식) | 선택 범위 서식 요약에서 한 필드의 값이 범위 안에서 둘 이상인 상태. 툴바는 토글 꺼짐 · 크기 빈 칸 · 색 "현재 색 없음" 으로 표시한다(§11.4.3 · §18.9, ADR-0187) | `app/src/main/java/com/starpiece/docunote/application/viewstate/FormattingViewState.kt:FormattingViewState` |
| 선택 대체 프롤로그 | 비-collapsed selection 위 텍스트 변경 4명령(`InsertText`·`DeleteBackward`·`DeleteForward`·`InsertParagraphBreak`)의 dispatch 레벨 선행 범위 삭제(§4.1.4·§4.2.4) | `app/src/main/java/com/starpiece/docunote/domain/editor/engine/SelectionReplacer.kt:replace` |
| 표시 페이지 텍스트 범위 | 한 표시 페이지가 표시하는 owner flow 안 텍스트 구간을 `Selection` 으로 사상한 값(anchor = 시작, focus = 끝점 정규형, §24.8) | `app/src/main/java/com/starpiece/docunote/domain/editor/PageTextSelection.kt:rangeOf` |
| 끝점 정규형 | flow 끝형 `(size,0)` 과 문단 경계형 `(Q,0)` 을 직전 문단 끝 `Cursor` 로 접는 규칙 — 문단 break 를 범위 밖에 둔다(§24.8) | `app/src/main/java/com/starpiece/docunote/domain/editor/PageTextSelection.kt:rangeOf` |
| 선택 인지 표시 페이지 | 선택이 있으면 그 선택이 시작된 지점(Document 순서 시작점), collapsed 면 커서 — 두 갈래 모두 표시 페이지는 소비 시점 산출이다. 전체 선택의 한 장 갈래(§24.8)와 그 활성 술어가 쓰는 편집 엔진 내부 합성 지점이다(페이지 단위 명령의 대상은 하이라이트 페이지 — 아래 행) | `app/src/main/java/com/starpiece/docunote/domain/editor/engine/SelectionEditing.kt:resolveDisplayPageId` |
| 하이라이트 페이지 (사이드바 현재 페이지) | 사이드바가 하이라이트하는 페이지 — 뷰포트 중앙점을 품은 페이지를 1-based 표시 인덱스로 사상한 값(renderer Spec §16.2 · §16.5)을 화면이 ViewModel 에 통지한다. 페이지 삭제의 대상, LAYOUT 표시·적용과 새 페이지 삽입의 대상(그 소유 PermanentPage)이며 커서 · selection 과 무관하다(§8.1 · §8.6.4 · §8.7.1 · [ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md)) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:highlightedPageId` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:EditorScreen` |
| 화면 유지 요청 | 페이지 삭제 · LAYOUT 적용이 성공한 직후 한 번, 편집 캔버스가 커서 추종 대신 명령 직전 화면 중앙 앵커를 다시 화면 중앙에 두게 하는 단발 요청(§11.2 · renderer Spec §20.4 8 항 ⑩ · §24.8 · [ADR-0234](../../Decisions/ADR-0234-페이지명령뒤커서보존과적용전화면중앙자리유지.md)) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:viewportHoldRequest` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/ViewportHoldRequest.kt:ViewportHoldRequest` |
| 흐름 구간 | Document 순서로 정렬한 selection 범위가 한 흐름(PermanentPage) 안에서 차지하는 부분 — 시작 흐름은 시작점부터 흐름 끝까지, 사이 흐름은 전부, 끝 흐름은 흐름 머리부터 끝점까지이며 문단이 없는 흐름은 구간을 만들지 않는다. 선택 하이라이트 산출, 범위 편집 소비자(추출·삭제·서식·전체 선택), 툴바 서식 표시의 선택 범위 요약(§11.4.3)이 공유하는 분해 단위다(§6.3) | `app/src/main/java/com/starpiece/docunote/domain/document/FlowSegments.kt:flowSegmentsBetween` · `:FlowSegment` |
| 흐름 조각 | 선택 범위를 클립보드로 옮기는 값 — 문단 목록이고 문단마다 텍스트 · 인라인 수식 조각(비면 빈 줄) 또는 블록 수식 하나. 텍스트는 서식을 싣지 않고 수식은 복사한 Run 서식을 싣는다. 평문은 이 값에서 파생한다(§24.2 · §37.1) | `app/src/main/java/com/starpiece/docunote/domain/editor/fragment/FlowFragment.kt:FlowFragment` |
| 앱 전용 표현 | 흐름 조각을 직렬화한 문자열 — 수식이 든 복사에서 클립 설명 extras 에 평문과 함께 실려, 앱 붙여넣기 경로가 수식을 되살리는 데 쓴다(§24.4 · §37.5) | `app/src/main/java/com/starpiece/docunote/domain/editor/fragment/FlowFragmentCodec.kt:FlowFragmentCodec` |
| 걸친 페이지 | selection 이 텍스트를 걸친 시각 페이지(PermanentPage 자신 또는 그 자식 EphemeralPage) — 흐름 구간과 그 장의 텍스트 범위(끝점 정규형)가 문서 위치 순서로 겹치면 걸친 것이다. 장 안의 문단 break 만 덮어도 걸치고, 장의 마지막 글자 뒤에서 시작하는 구간은 그 장에 걸치지 않으며, 흐름 경계만 덮은 selection 은 어느 장에도 걸치지 않는다. 두 장 이상이면 전체 선택이 걸친 장 전부로 넓어진다(§24.8) | `app/src/main/java/com/starpiece/docunote/domain/editor/PageTextSelection.kt:spannedRange` |
| IME 세션 활성 / 비활성 | invisible `BasicTextField` 의 `readOnly` 로 토글되는 축(§18.8) — focus 보유와는 독립이며, 활성일 때만 caret 이 그려지고 문자 입력·소프트 키보드가 성립한다. 소프트 키보드 하강 · 앱 전환 · 편집형 필드 진입 · 모달 창(색상 팔레트 · 수식 편집 패널) 열림에서 비활성으로 떨어지고, §18.9 의 IME 중립 표면 조작은 이 축을 건드리지 않는다 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorImeSession.kt:ImeSessionController`(`active`) |
| 커서 비의존 명령 | 세션 비활성 중에도 위임(Delegate)되는 5종 — Undo·Redo·PageNavigate(PageUp/Down)·JumpFirstPage·JumpLastPage(Ctrl+Home/End). 실행이 현재 caret 위치를 참조하지 않는다는 성질을 공유한다 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorKeyRouting.kt:resolveInactiveSessionKeyDisposition` |
| 페이지 밖 tap | 페이지 사각형 밖(문서 주축 범위 밖, 또는 hit 은 성립하되 이웃 페이지 사이 간격 · 교차축 회색 — 주축 · 교차축 · 페이지 간격은 [Overview](../../Overview.md) §5.6)에서 발생하는 tap — IME 세션을 종료하고 활성 선택을 접는다(§18.8, §24.5 "여백 tap" ①) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:isTapOutsidePageRect` |
| IME 중립 표면 | 문서가 focus 를 쥔 상태에서 열고 닫고 고르는 동안 소프트 키보드 · IME 세션 · caret · 선택을 유지하는 서식 조작 표면 — 툴바 드롭다운(앵커가 focus 를 수용하지 않는다 — 편집형 필드가 focus 를 쥔 동안의 용지 · 여백 앵커 열기는 그 필드의 focus 를 해제해 값을 확정한다, §18.9)이 이에 해당한다. 색상 팔레트는 IME 중립 표면이 아니다 — 색상 팔레트 모달 창으로 뜬다(§18.9) | `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt:PageSizeDropdown` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/HomeTab.kt:FontSizeDropdown` |
| 소프트 키보드 하강 에지 | 소프트 키보드가 표출에서 비표출로 넘어가기 **시작**하는 프레임 — 인셋 애니메이션의 목표값이 0 이 되는 시점이며 애니메이션이 끝나는 시점이 아니다. §18.8 세션 종료 트리거의 관측 채널이다 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorImeSession.kt:ImeSessionEffects`(`imeAnimationTarget` 관측) |
| 선택 핸들 | 비-collapsed 텍스트 selection 의 양 끝(시작·끝)에 무상태로 파생되는 조작 표면 — 화면 배율과 무관하게 항상 같은 dp 크기로 보이고 잡힌다(§24.9) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/SelectionHandleLayer.kt:SelectionHandleLayer` |
| 잡은 끝 (`SelectionEdge`) | selection 의 두 끝을 anchor / focus 가 아니라 **Document 순서**(시작 / 끝)로 가리키는 축 — 핸들 조작·escalation 이 참조하는 것은 이 축이며, anchor / focus 중 어느 쪽이 그 끝인지는 매 시점 정렬해야 알 수 있다(§24.9) | `app/src/main/java/com/starpiece/docunote/domain/editor/SelectionEdge.kt:SelectionEdge` |
| 역할 정렬 (`AlignSelectionFocus`) | 잡은 끝이 이미 focus 가 아니면 anchor / focus 를 맞바꾸는 선행 명령 — 핸들 드래그가 "잡은 끝을 계속 움직인다"를 `ExtendSelection` 하나로 표현하기 위한 전제다(§24.9) | `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:AlignSelectionFocus` |
| 잡기 오프셋 (grab offset) | 핸들을 잡은 pointer 위치와 그 끝의 **focus 기준점**(rect 안쪽 x · 세로 중앙 — 시각 anchor 인 좌하/우하와 분리) 사이의 화면 px 차 — 드래그 진행 프레임마다 이 오프셋을 보상해 무점프를 보증한다(§24.9) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:beginSelectionDrag` |
| escalation 단위 (문장 / 문단) | 더블탭이 겨냥하는 문장, 트리플탭(4 회 이상은 문단 유지)이 겨냥하는 문단 — `TextSelectionUnit` 이 표현하는 범위 종류이며 산식은 `TextBoundaryResolver.sentenceRangeAt`/`paragraphRange`(§24.10) | `app/src/main/java/com/starpiece/docunote/domain/editor/TextSelectionUnit.kt:TextSelectionUnit` |
| tap 사슬 | 연속된 tap 의 누적 횟수와 사슬 첫 tap 의 해석 문서를 gesture 사이에 이어 가는 어댑터 상태 — 누적 횟수가 escalation 단위를 사상하고, 다중 tap 은 그 해석 문서로 위치를 해석한다(§24.10). 사슬을 잇는 판정(시간 창 · 거리 · 상한 · 사슬을 잇는 gesture 종료)은 [Gesture Spec](../gesture/docunote-gesture-spec.md) §10 이 규정한다 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:TapChain` |
| 가장자리 밴드 | 텍스트 선택 드래그 중 포인터가 뷰포트 가장자리로부터 이 폭(48 dp) 안에 들어오면 자동 스크롤이 무장하는 판정대 — 침투 깊이에 비례해 300~1,500 dp/s 로 속도가 오른다([renderer Spec](../renderer/docunote-renderer-spec.md) §22) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/TextSelectionEdgeScroll.kt:TextSelectionEdgeScroll` |
| 선택 chrome (화면 상수) | 선택된 도형·이미지 위에 그려지는 편집 표면 일체 — 8 방향 resize 핸들 · 회전 핸들 · 선택 bounding box 테두리 · crop 미리보기 외곽선과 모서리 마크. 크기가 문서 길이가 아니라 화면 dp 로 규정되어 배율(zoom)과 무관하게 화면에서 같은 크기로 보이고 같은 면적으로 잡힌다(§27). 텍스트 선택 핸들(§24.9)과 같은 규약을 쓰되 dp 상수는 서로 독립이다 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/ElementHandleMetrics.kt:ElementHandleMetrics` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ElementChrome.kt:ResolvedHandleChrome` |
| 회전 핸들 오프셋 (화면 dp) | 회전 핸들 중심이 선택 bounding box 상단 중앙에서 위로 떨어지는 거리(40 dp) — 화면 상수라 hit 반경(24 dp) · 핸들 시각 반지름(8 dp) 과의 비가 배율 무관이며, 그 덕분에 회전 핸들 중심이 어떤 배율에서도 인접 상단 중앙 핸들의 hit 원 밖에 있다(§27). 텍스트 컨텍스트 메뉴의 anchor 세로 gap 과는 무관한 별개 축이다 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/ElementHandleMetrics.kt:ROTATION_HANDLE_OFFSET_DP` |
| 되돌림 대상 (RevealTarget) | Undo / Redo 가 복원한 변경 지점을 owner PermanentPage 와 영역(변경 요소 자체 — 표시 자리가 오버플로 자식이면 그 오버플로 자식 순번과 함께 · 실제로 바뀐 문자 범위와 그 범위에서 사라진 조각 · 페이지 본문 영역 전체)으로 기술하는 값 — 복원 결과가 선택 필드로 운반하고 화면이 소비한다(§10.4). 요소와 문단은 문서 전역 식별자로 대조되어 다른 page 로 옮겨진 요소는 도착 page 의 변경이며, 문자 범위는 복원 후 문서의 모델 좌표(문단 식별자 + UTF-16 오프셋)다. 표시 좌표 · 형상은 골라 싣지 않는다(요소는 자기 기하를 가진 채 그대로 실린다) — 요소의 `bounds` 는 변환 이전 기준 사각형이라 화면에 보이는 자리가 아니며, 화면이 재계산 후 문서에 대한 해상으로 착지 사각형과 강조의 **표시 기하**(대상이 화면에 보이는 형상 — 줄 사각형 · 획 경로 · 도형 · 이미지 회전 사각형)를 정한다. 표시(뷰포트 배치 · 강조 렌더)의 계약 정본은 [renderer Spec](../renderer/docunote-renderer-spec.md) §23 이다 | `app/src/main/java/com/starpiece/docunote/domain/editor/RevealTarget.kt:RevealTarget` · `:RevealArea` |
| 순서 조정 (reorder) | 선택된 도형·이미지 하나를 같은 겹침 층 안에서 앞뒤로 옮기는 네 동작 — 맨 앞으로 · 앞으로 · 뒤로 · 맨 뒤로(§28.1). 층을 넘지 않으므로 손글씨 위로 올라가거나 텍스트 뒤로 내려가지 않는다. 겹침 층의 정의는 [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §11 이 소유한다 | `app/src/main/java/com/starpiece/docunote/domain/document/OverlayReorder.kt:OverlayReorder` |
| 이웃 (순서 조정) | 순서 조정 대상과 같은 겹침 층에 속한 같은 page 의 element 들 — 합성 순서에서 대상과 같은 층 값을 가진 원소만 걸러 낸 부분열이며, "한 칸" 과 "맨 앞 · 맨 뒤" 는 이 부분열 위에서 센다(§28.1) | `app/src/main/java/com/starpiece/docunote/domain/document/OverlayReorder.kt:canReorder` |
| 순서 조정 활성 집합 | 선택 element 가 지금 받을 수 있는 순서 조정 동작의 집합 — 선택이 없으면 없음(`null`), 조작 중이면 빈 집합, 그 밖에는 명령의 `NoOp` 조건과 같은 판정으로 산출한다. 두 진입 표면이 이 한 값을 공유한다(§28.2) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementTransformController.kt:enabledReorders` |
| 최근 사용 색 | 커스텀 색 편집 팝업에서 확정해 그 팝업이 닫힐 때 대상에 남은 색, 색상 팔레트 팝업의 최근 사용 색 행에서 다시 고른 색, 스포이드 카드로 고른 색의 앱 전역 목록 — RGB 24비트 · 최신 우선 · 최대 6개이며 문서 · 표면과 무관하게 하나다. 각 표면은 자기 알파로 합성하고 자기 팔레트에 이미 있는 색을 뺀 결과를 팝업의 한 행으로 보인다. 문서 상태가 아니어서 편집 명령 · Undo · 자동 저장과 무관하다(§29) | `app/src/main/java/com/starpiece/docunote/domain/preferences/RecentColorPolicy.kt:RecentColorPolicy` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/RecentColorRow.kt:RecentColorRow` |
| 색상 팔레트 모달 창 | 색상 팔레트의 세 카드(색상 팔레트 팝업 · 커스텀 색 편집 팝업 · 스포이드 카드)가 뜨는 focus 를 갖는 전체 화면 대화상자 창 — 트리거 아래에 뜨는 두 팝업은 창 밖 전체를, 스포이드 카드는 고를 영역 밖을 dim 하고, 모든 입력을 막으며, 열린 동안 편집형 양보 1 을 쥐어 문서 IME 세션을 끝내되 선택을 보존한다. 세 카드는 창을 바꾸지 않고 카드만 교체된다(§18.9). §18.7 의 focus 무보유 규범의 명시 예외다 | `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/PaletteModalWindow.kt:PaletteModalWindow` |
| 올가미 모드 | DRAW 탭의 다섯째 도구 "올가미" 를 고른 입력 모드(`InputMode.Lasso`) — 스타일러스는 언제나 올가미를 그리고, 한 손가락은 현재 선택 위가 아니면 올가미를 그린다(§38.2) | `app/src/main/java/com/starpiece/docunote/presentation/input/InputMode.kt:InputMode` |
| 올가미 | 올가미 모드에서 그린 닫힌 경로 — 손을 떼면 보이는 잉크에 일부라도 걸친 element 를 고른다. 화면 길이가 touch slop 이하인 작은 올가미 · 손가락 tap 은 아무것도 고르지 않는 올가미다(§38.3) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/LassoSelectionController.kt:LassoSelectionController` |
| 묶음 선택 | 올가미가 고른 element 가 둘 이상이거나 손글씨를 포함한 결과 — 한 페이지(올가미를 시작한 페이지) 소유이고 이동 · 삭제 · 잘라내기 · 복사만 받는다. 도형 · 이미지 하나면 묶음이 아니라 기존 단일 선택이다(§38.3) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/LassoSelectionController.kt:BundleSelection` |
| element 클립보드 | 복사 · 잘라내기한 element 와 그 원본을 쥐는 앱 수명 저장소 — 마지막 복사 하나, 앱 안 문서 사이에 붙인다(§38.5) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementClipboard.kt:ElementClipboard` |
| 클립보드 표지 | element 를 복사할 때 시스템 클립보드에 쓰는 빈 평문 클립과 그 클립 설명 extras 의 값 — element 클립보드의 값과 같으면 시스템 클립보드의 최신이 element 클립이다(§38.5) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementClipMarker.kt:ElementClipMarker` |
| 경계 막힘 하이라이트 | element 를 끄는 조작이 페이지 벽에 막힌 동안 막힌 변의 접촉 구간 주변을 파랑 네온으로 밝히고, 풀리면 짧게 페이드하는 화면 전용 표시(§39) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/BoundaryHighlightLayer.kt:BoundaryHighlightLayer` |
| 막힌 변 | 포인터를 그대로 따른 후보(벽 적용 전)가 그 조작의 벽을 넘는 쪽의 페이지 변 — 변마다 판정해 모서리에서는 둘, 페이지보다 큰 축은 빈틈이 생기는 반대쪽 변(§39.1) | `app/src/main/java/com/starpiece/docunote/domain/layout/PageSides.kt:PageSides` |
| 접촉 구간 | 막힌 변 위에서 밝히는 구간 — 지금 보이는 결과의 잉크 경계를 그 변 방향으로 투영해 페이지 변 길이로 자른 구간(§39.3) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/BoundaryHighlightGeometry.kt:contactSpanEmu` |
| 수식 편집 패널 | 수식을 넣고 고치는 편집 위치 카드 모달 창 — 색상 팔레트 모달 창과 같은 창 골격, 카드 위 미리보기 그림 · 아래 typst 소스 칸, 성공한 조판마다 문서의 그 수식을 고치고 패널 세션이 되돌리기 1 단위다(§35.7) | `app/src/main/java/com/starpiece/docunote/application/formula/FormulaPanelViewModel.kt:FormulaPanelViewModel` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/FormulaPanelHost.kt:FormulaPanelHost` |
| 색상 팔레트 팝업 | 색 선택 표면의 트리거가 여는 첫 팝업 — 스와치 그리드 · 최근 사용 색 행(§29) · "사용자 지정…" 항목과, 편집 화면이 문서 그림 공급자를 내려 줄 때 "스포이드" 항목을 담는다. 스와치 · 최근 행 tap 은 1 탭 커밋 뒤 팝업을 닫는다(§18.9) | `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ColorPalettePopup.kt:ColorPalettePopup` |
| 커스텀 색 편집 팝업 | 색상 팔레트 팝업의 "사용자 지정…" 이 같은 자리에 교체해 여는 팝업 — 헤더(라벨 · 닫기 버튼) · 미리보기 칩 · 색 고르기 면 · 색상 코드 칸만 담는다. 확정(손을 떼어 끝낸 색 고르기 면 제스처 · 색상 코드 유효 6자리 — 시스템 터치 취소로 끝난 제스처는 확정이 아니다)은 즉시 대상에 적용되고, 팝업이 닫힐 때 마지막 확정값 1 건이 최근 사용 색으로 기록된다(§18.9 · §29.3) | `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/CustomColorPickerPopup.kt:CustomColorPickerPopup` |
| 스포이드 카드 | 색상 팔레트 팝업의 "스포이드" 가 같은 창 안에서 교체해 여는 창 전체 카드 — 진입 순간의 효과 없는 문서 그림(렌더 파이프라인이 다시 그린 문서 — 선택 하이라이트 · 핸들 · caret · 조합 구간 표지 · 되돌림 강조 같은 화면 효과가 없다)을 고를 영역(가시 페이지 안쪽 ∩ viewport)에 덮고 그 밖을 dim 한다. 포인터 하나의 누르기 · 끌기(돋보기) · 떼기 한 번으로 고른 색을(두 번째 포인터가 닿은 gesture 는 고르기가 아니다) 표면 알파로 합성해 적용하고 최근 사용 색에 기록한 뒤 색상 팔레트 팝업으로 돌아오며, 안내 배너의 취소 · back · Esc 는 적용 · 기록 없이 돌아온다(§18.9 · §29.3) | `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/EyedropperCard.kt:EyedropperCard` |
| 커서 앞 대체 (IME 대체 명령) | 커서 바로 앞 N자를 다른 텍스트로 바꾸는 단일 편집 명령 — IME 버퍼 차이에 제거와 삽입이 함께 있는 값(조합 갱신 자모 → 음절 · 자동 수정 · 추천 단어 대체)의 사상이다. 대체된 첫 글자의 서식을 잇고 대기 서식을 소비하며, 대기 서식 해제 대상이 아니다(§2.3.2 I-DIFF3 · §31 I-EE11) | `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:ReplaceTextBeforeCursor` |
| 조합 구간 | IME 버퍼에서 IME 가 아직 확정하지 않은 글자 구간 — 버퍼 끝에 붙어 있고 버퍼와 모델이 정합하면 모델의 커서 앞 N자와 같은 글자다. 조합 중 서식 변경은 이 구간을 선택된 텍스트처럼 다뤄 서식을 바로 입힌다. 언어 · IME 와 무관하게 버퍼의 조합 구간 그대로다(§4.3.3.5 · §31 I-EE12) | `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeBufferGuards.kt:compositionFormatLength` |
| 조합 구간 표지 | 조합 중인 글자(조합 구간이 판정으로 확인된 모델의 커서 앞 N자) 아래 줄 박스 아래 끝에 caret 과 같은 색 · 두께로 긋는 화면 전용 밑줄. 조합 중 서식 변경이 서식을 입히는 글자와 같은 글자를 가리키고, 판정이 서지 않으면 그리지 않는다. 문서 · 매체 출력에는 없다(§32 I-EE13) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/ComposingUnderlineLayer.kt:ComposingUnderlineLayer` |
| 회전 스냅 | 도형 · 이미지 회전 중 화면상 각도(고유 축 + 저장 회전)가 목표(0 · 90 · 180 · 270°)와 허용각 이하로 떨어져 있으면 그 목표로 붙는 것. 설정을 끄거나 그 프레임에 Shift 를 누르고 있으면 붙지 않는다(§34) | `app/src/main/java/com/starpiece/docunote/domain/layout/RotationSnap.kt:snappedRotation` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:rotationSnapActive` |
| 원본 구성 | 상주 계획이 보는 문서의 모양 — 페이지 id 순서와 페이지별 원본 키 집합. 텍스트 · 서식만 바뀐 문서는 같은 원본 구성이라 다시 계획하지 않는다(§33.1) | `app/src/main/java/com/starpiece/docunote/application/residency/BodyLayout.kt:BodyLayout` |
| 이웃 서식 | 블록 수식 문단에서 갈라져 나왔거나 수식을 잃어 블록이 아니게 된 문단이 받는 문단 서식 — 같은 흐름 안에서 앞쪽으로 가장 가까운 블록 수식 문단이 아닌 문단의 서식, 없으면 뒤쪽, 둘 다 없으면 기본 서식(§36.2) | `app/src/main/java/com/starpiece/docunote/domain/editor/engine/BlockFormulaParagraphs.kt:neighborFormat` |

컨텍스트 횡단 용어의 정의는 [Overview](../../Overview.md) 가 소유하며 여기서 중복 정의하지 않는다.

---

## 23. 커서 상하 이동과 목표 X 보존 [계약]

키보드 방향키 Up/Down 에 의한 시각 라인(wrap 라인) 단위 커서 이동과, 연속 이동 동안 caret 의 가로 위치(목표 X, goal X)를 보존하는 계약을 규정한다. Left/Right 의 `PermanentPage` 흐름 횡단, `MoveDirection.LineStart`/`MoveDirection.LineEnd`(bare Home/End)의 시각 라인 의미도 이 절이 함께 규정한다 — 넷 다 "비변이 커서 이동" 이라는 같은 범주이기 때문이다. 결정 근거는 [ADR-0061](../../Decisions/ADR-0061-시각라인이웃해상의LayoutEngine소유.md)(시각 라인 이웃 해상의 Layout 소유) · [ADR-0062](../../Decisions/ADR-0062-목표X의Application보유와도메인표면왕복.md)(목표 X 의 Application 보유) · [ADR-0063](../../Decisions/ADR-0063-커서방향이동의PermanentPage흐름횡단.md)(PermanentPage 흐름 횡단) · [ADR-0087](../../Decisions/ADR-0087-키보드선택확장결선과목표X주입대상확장.md)(키보드 선택 확장 결선과 목표 X 주입 대상 확장 — ADR-0062 의 주입 대상 1항 부분 대체)이 소유하며 본 절은 계약 서술만 담는다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/engine/CursorNavigation.kt:resolveVerticalCursor` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:verticalGoal`

### 23.1 시각 라인 이동 [계약]

`MoveDirection.Up`/`Down` 은 `MoveGranularity.Line` 조합에서만 동작한다 — 그 외 granularity(Word/Paragraph/Page)는 null 반환으로 `ExecutionOutcome.NoOp` 강등된다(§11.1 · §13.1 `EditorEngine` 인터페이스). 이 `NoOp` 은 사용자에게 표출되지 않는다(silent, §13.1.1). 이동은 [LayoutEngine.locateVisualLine](../layout-engine/docunote-layout-engine-spec.md)(현재 커서가 놓인 시각 라인의 사실 조회) → [LayoutEngine.resolveVerticalNeighbor](../layout-engine/docunote-layout-engine-spec.md)(그 방향의 이웃 시각 라인 탐색, 목표 X 역매핑) 순으로 진행한다 — Editor 자신은 line 격자나 Y 좌표를 산출하지 않는다(ADR-0036 재유도 금지 정합). `locateVisualLine` 이 null(대상 문단이 Document 안에 없음)이면 그 시점에서 `NoOp` 이다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/engine/CursorNavigation.kt:resolveVerticalCursor` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:locateVisualLine` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:resolveVerticalNeighbor`

### 23.2 목표 X(goal X)의 보존과 무효화 (`I-EE3`) [계약]

> **I-EE3**: 슬롯 `EditorViewModel.verticalGoal` 이 실은 목표 X 는, 그 값을 산출한 시점의 (Document 인스턴스, Cursor 값) 쌍이 dispatch 시점 현재 상태와 (인스턴스 `===`, 값 `==`) 로 **둘 다** 일치할 때만 다음 수직 이동에 주입된다. 쌍이 하나라도 불일치하면 슬롯은 무시되고, 엔진이 현재 caret 위치의 X 를 새로 캡처한다.

별도 리셋 표를 두지 않는다 — 문서를 바꾸는 모든 조작(`applyResult` 의 새 `Document` 인스턴스 대입, `setDocument` 의 3 진입점)과 커서를 옮기는 모든 조작이 쌍 불일치로 자동 무효화한다(§11.2). 슬롯은 `EditorResult.goalXInContent` 가 non-null 인 결과(수직 이동의 성공·clamp)에서만 갱신되고, 그 외 명령(`InsertText`/`NoOp` 등)은 슬롯을 건드리지 않는다.

**`Cursor` 값 동등의 범위**: 쌍 비교의 값 축은 `Cursor` 의 세 필드 전부이며 `affinity`(§3.1)를 포함한다 — 논리 위치가 그대로이고 `affinity` 만 바뀌는 이동도 쌍 불일치로 슬롯을 무효화한다([ADR-0106](../../Decisions/ADR-0106-wrap경계커서affinity축도입과소비시점정규화.md)). `affinity` 무감 비교(`Cursor.samePositionAs`)는 이 판정에 쓰이지 않는다.

**수용된 이탈**: 다음 두 국면은 쌍이 계속 일치해 이전 goal X 가 유지된다 — 실질 피해가 없는 값 동등성 국면이라 별도 처분을 두지 않는다.
- 커서 값이 원위치로 돌아오는 왕복(예: Left→Right, 같은 offset 을 다시 탭). 단 wrap 경계에서는 성립하지 않는다 — Left/Right 산출 커서의 `affinity` 는 항상 `CursorAffinity.Downstream` 이므로, `Upstream` 을 기점으로 한 왕복은 값 불일치로 슬롯이 무효화된다.
- 커서 값이 아예 바뀌지 않는 조작(예: 이미 라인 시작에 있는 커서에서 bare Home) — 결과 `EditorResult.goalXInContent` 가 null 이므로 슬롯도 갱신되지 않을 뿐, 무효화되지도 않는다.

이 수용 이탈 때문에 §9.4/§23.5 의 "Home/End 는 goal X 를 무효화한다" 는 서술은 **커서 값이 실제로 바뀌는 경우**로 한정된다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:VerticalGoal` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:verticalGoal` · `app/src/main/java/com/starpiece/docunote/domain/editor/CursorTarget.kt:goalXInContent` · `app/src/main/java/com/starpiece/docunote/domain/editor/EditorResult.kt:goalXInContent`

### 23.3 경계 정책 [계약]

| 경계 | 처분 |
|---|---|
| 대상 문단이 Document 안에 없음 | `locateVisualLine` null → `NoOp`(ADR-0031 소비 시점 재해석 강등과 동형) |
| 문서 최상단에서 Up / 최하단에서 Down | `resolveVerticalNeighbor` null("그 방향으로 시각 라인 없음", 문서 끝 한 가지 뜻) → 현재 시각 라인의 시작(Up)/끝(Down) 으로 clamp. 결과가 현재 커서와 같아도 `Success` + 같은 goal X 로 돌려 슬롯이 유지된다 |
| 표시 페이지 경계 (부모↔자식 EphemeralPage) | `resolveVerticalNeighbor` 내부에서 횡단 — Editor 는 관여하지 않는다 |
| `PermanentPage` 흐름 경계 (Up/Down) | `resolveVerticalNeighbor` 가 `Document.pages` 순서로 표시 페이지를 ±1 전진하며 내부에서 횡단한다(ADR-0063) — 흐름이 바뀌어도 이동이 멈추지 않는다 |
| `PermanentPage` 흐름 경계 (Left/Right) | 소유 `PermanentPage` 의 첫/마지막 문단에서 `Document.findPreviousPermanentPage`/`findNextPermanentPage` 를 반복 적용해 인접 `PermanentPage`(빈 flow 는 건너뜀)의 마지막/첫 문단으로 이동한다(ADR-0063). `MoveDirection.DocumentStart`/`MoveDirection.DocumentEnd` 와 같은 방향 정렬. Document 처음/끝까지 없으면 `NoOp` |

**fail-loud 예외**: `resolveVerticalNeighbor` 가 조회하는 표시 슬라이스가 불변식을 위반한 경우(대상 문단 entry 부재 / 시각 라인 `EMPTY`)는 위 표의 강등 대상이 아니라 `LayoutEngine.resolveCaretPosition` 과 같은 fail-loud(예외 전파)다 — `EditorEngine.execute` 의 4 단계 atomic 실패 보고 계약(§13.1)의 명시 예외다. 정상 경로에서는 `locateVisualLine` 이 같은 `(document, paragraphId, charOffset)` 으로 이미 그 문단의 존재를 확인했으므로 이 예외에 도달하지 않는다.

**산출 커서의 표시 페이지 정합**: `resolveVerticalNeighbor` 의 산출 커서는 **같은 LayoutEngine 인스턴스**의 `resolveCaretPosition` 이 고르는 표시 페이지와 정합한다 — 후보 라인의 표시 페이지(렌더 귀속)와 산출 offset 의 구조 귀속이 갈리는 교차 세대 이음매 형상에서는 LayoutEngine 이 같은 라인 안에서 offset 을 보정해 정합시키며(착지 라인 불변, X 만 이동, goal X 는 슬롯에 보존), Editor 는 관여하지 않는다. 보정은 위 fail-loud 예외의 범위를 넓히지 않는다 — 산출측 예외는 없고, 격자 발산(한 line 의 중복/결락 배정) 축과 다른 엔진 인스턴스가 해상하는 표시 페이지는 이 보장의 범위 밖이다. 보장은 후보 라인의 char 구간과 그 표시 페이지의 귀속 구간이 겹치는 형상에서 성립하며, 겹치지 않으면 보정 없이 역매핑값이 그대로 산출된다 — 정확한 성립 범위와 무보정 반환 경로는 [LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md) §13.1 이 소유한다.

**I-FP5 와의 관계**: 흐름 격리·Backspace 문단 병합 차단(I-FP5, [Domain Model Spec](../domain-model/docunote-domain-model-spec.md))은 변이 명령(Backspace)에만 적용되는 제약이며, 비변이 커서 이동(Up/Down/Left/Right)의 흐름 횡단을 제약하지 않는다(ADR-0063).

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/engine/CursorNavigation.kt:resolveVerticalCursor` · `app/src/main/java/com/starpiece/docunote/domain/document/DocumentLookups.kt:findPreviousPermanentPage` · `app/src/main/java/com/starpiece/docunote/domain/document/DocumentLookups.kt:findNextPermanentPage`

### 23.4 wrap 경계 caret 상한 (`I-EE8`) [계약]

> **I-EE8**: 시각 라인 위에 실제로 그려지는 마지막 caret offset 은 말단·비말단을 가리지 않고 그 라인의 `endCharOffset` 이다. 이 규칙의 정의는 `ParagraphLineLayout.lineEndCaretOffset` 한 곳뿐이며, 수직 이동 착지(`resolveVerticalNeighbor`) · `MoveDirection.LineEnd`(§23.5) · 문서 최하단 Down clamp(§23.3) 가 모두 이 정의를 소비한다.

비말단 라인의 그 자리(`endCharOffset`)는 `findLineIndexForOffset` 의 엄격 사상만으로는 다음 라인 시작에 귀속된다 — `Cursor.affinity = CursorAffinity.Upstream` 이 그 자리를 앞 줄 끝으로 겨냥하는 표현이며, 유효성은 `ParagraphLineLayout.upstreamLineIndexOrNull` 이 소비 시점에 판정한다(§3.1 · [LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md) §10.1). 빈 라인과 1 자 라인에서는 하한 `lineStart` 가 유지된다.

**입력 직후 커서의 조립**: `EditorCommand.InsertText` 가 산출하는 커서는 `CursorAffinity.Upstream` 으로 조립된다 — 줄을 꽉 채운 입력에서 caret 이 방금 친 글자 바로 뒤에 그려지게 하기 위함이다(§4.1). 엔진은 라인 격자를 알지 못하므로 경계 여부를 가리지 않고 항상 `Upstream` 을 싣고, 그 offset 이 실제 wrap·페이지 fit 경계가 아니면 소비 질의가 `Downstream` 과 같은 결과로 되돌린다(§3.1). 반대로 글자를 없애는 입력(`DeleteBackward` 등)과 문단 분할 산출 커서는 `Upstream` 을 실을 근거가 없어 `CursorAffinity.Downstream` 으로 조립된다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/layout/model/ParagraphLineLayout.kt:lineEndCaretOffset`

### 23.5 LineStart / LineEnd — bare Home / End [계약]

`MoveDirection.LineStart`/`MoveDirection.LineEnd` 는 granularity 를 보지 않고 `locateVisualLine` 의 시각 라인 시작/끝 caret 상한(§23.4)으로 해상한다 — 문단 시작/끝이 아니라 **시각 라인** 시작/끝이다(문단이 wrap 되어 있으면 `MoveDirection.ParagraphStart`/`MoveDirection.ParagraphEnd` 와 다른 결과). `MoveDirection.LineStart` 는 `(lineStartCharOffset, CursorAffinity.Downstream)` 으로, `MoveDirection.LineEnd` 는 `(VisualLineBounds.lineEndCaretOffset, VisualLineBounds.lineEndAffinity)` 로 커서를 조립한다 — 비말단 라인의 `MoveDirection.LineEnd` 는 그 줄의 끝을 겨냥하는 `CursorAffinity.Upstream` 이 실린다(§23.4). Presentation 은 bare(Ctrl 미눌림) Home/End 키를 `EditorCommand.MoveCursor(LineStart/LineEnd, Line)` 로 결선한다(§9.4) — Ctrl+Home/End 는 뷰포트 페이지 전환(첫/마지막 page)이며 이 결선과 무관하다 — 시각 라인 해상은 뷰포트·`pageJumpRequest`·`CursorLayer` 어느 쪽에도 관여하지 않는다. 라우팅 판정(`resolveBareKeyRoute`)은 `shiftPressed` 를 인자로 받으므로 Shift+Home/End 는 같은 `MoveDirection.LineStart`/`MoveDirection.LineEnd` target 을 실은 `EditorCommand.ExtendSelection` 을 dispatch 한다 — anchor 는 보존되고 focus 만 시각 라인 시작/끝으로 이동한다(§23.6) — 비말단 라인의 Shift+End 는 focus 를 `I-EE8` 상한(`endCharOffset`, §23.4)까지 옮기므로 선택 끝점에 그 라인의 마지막 글자가 포함된다([ADR-0108](../../Decisions/ADR-0108-시각라인caret상한의endCharOffset승격.md)). composing commit guard 는 Home/End 를 bare 전용 집합으로만 확정 대상에 넣어(§9.3), Ctrl+Home/End 를 포함한 기존 8 키(`navigationOrControlKeys`)의 판정을 바꾸지 않는다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorKeyRouting.kt:resolveBareKeyRoute` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorKeyRouting.kt:bareOnlyComposingGuardKeys` · `app/src/main/java/com/starpiece/docunote/domain/editor/CursorTarget.kt:MoveDirection`

### 23.6 ExtendSelection 과의 해상 공유와 goal X 주입 [계약]

커서 이동 협력 객체의 `CursorNavigation.moveCursor` 와 `extendSelection` 은 같은 `resolveCursorTarget`(따라서 §23.1~§23.5 의 Up/Down·LineStart/LineEnd 해상 전부)을 공유한다 — `ExtendSelection(Direction(Up/Down))` 도 `MoveCursor` 와 동일한 해상을 쓴다. Shift+방향키(§9.4)가 `resolveBareKeyRoute(shiftPressed)` 로 이 명령을 dispatch 하므로, `EditorViewModel.dispatch` 의 Phase 2b `injectGoalX(command, goalX)`(§11.2)는 `MoveCursor` 뿐 아니라 수직 `CursorTarget.Direction` 을 실은 `ExtendSelection` 에도 goal X 를 주입한다 — 명령 종류는 보존된다(재작성이 `MoveCursor` 로 갈아치우지 않는다). 슬롯의 형상·무효화 조건((Document 인스턴스, Cursor 값) 쌍 결합, `I-EE3`)은 바꾸지 않는다 — 실행 결과의 커서 자리에 selection 의 focus 가 실려 화면 상태로 착지하므로, 기존 쌍 결합이 focus 끝점을 그대로 추적해 Shift+아래 연쇄와 맨 아래 화살표가 같은 슬롯을 공유한다(열 연속성). `extendSelection` 은 흐름(PermanentPage) 경계에서 focus 를 되돌리지 않으므로(§6.3) 해상된 goal X 를 그대로 싣는다 — 흐름을 넘는 Shift+아래 연쇄도 같은 target 의 `MoveCursor` 와 같은 열을 이어 간다. anchor 미해상 강등(`NoOp`)은 goal X 를 싣지 않는다. 단어 선택(`SelectWordAt`)은 별도 경로로 dispatch 되며 주입 대상이 아니다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/engine/CursorNavigation.kt:extendSelection` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/CursorNavigation.kt:resolveCursorTarget` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:injectGoalX` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorKeyRouting.kt:resolveBareKeyRoute`

### 23.7 모듈 용어 [위임]

→ §22.

---

## 24. 텍스트 선택 표면 — long-press 단어 선택·하이라이트·컨텍스트 메뉴 [계약]

본문 텍스트 위 long-press **와 키보드 선택 확장(§9.4·§23.5), 전체 선택(§24.8)** 이 여는 표면을 규정한다 — 지점 기반 단어 선택 명령(§24.1), 선택 조각 추출(§24.2), 선택 하이라이트 렌더(§24.3), 텍스트 컨텍스트 메뉴(§24.4), 소거 트리거(§24.5), 선택 상태의 입력 semantics(§24.6), IME buffer 불변식(§24.7), 전체 선택(§24.8). 결정 근거는 [ADR-0073](../../Decisions/ADR-0073-단어경계산식의플랫폼BreakIterator위임재등재.md)(단어 경계 산식) · [ADR-0068](../../Decisions/ADR-0068-텍스트선택표면의자체ComposePopup채택.md)(메뉴 표면의 형태) · [ADR-0069](../../Decisions/ADR-0069-영길이단어범위의커서배치와붙여넣기전용메뉴.md)(단어 부재 지점의 처분) · [ADR-0070](../../Decisions/ADR-0070-선택하이라이트렌더의전용레이어귀속과화면엔진세대결속.md)(하이라이트 렌더의 귀속과 엔진 세대) · [ADR-0074](../../Decisions/ADR-0074-텍스트클립보드host결선의CompositionLocalseam채택.md)(클립보드 host 결선의 seam) · [ADR-0077](../../Decisions/ADR-0077-텍스트컨텍스트메뉴의선택결속생명주기.md)(메뉴 수명의 선택 결속) · [ADR-0080](../../Decisions/ADR-0080-텍스트선택수명의맥락이탈트리거확장.md)(선택 수명의 맥락 이탈 트리거) · [ADR-0081](../../Decisions/ADR-0081-element선택중본문longpress의해제후단어선택.md)(element 선택 중 본문 long-press 라우팅) · [ADR-0086](../../Decisions/ADR-0086-선택대체semantics의도메인단일transaction.md)(선택 대체 semantics 의 도메인 단일 transaction) · [ADR-0087](../../Decisions/ADR-0087-키보드선택확장결선과목표X주입대상확장.md)(키보드 선택 확장 결선) · [ADR-0088](../../Decisions/ADR-0088-전체선택범위의표시페이지단위한정.md)(전체 선택 범위의 시각 페이지 단위 한정) · [ADR-0134](../../Decisions/ADR-0134-흐름횡단텍스트선택의개방과범위편집의흐름별구간처리.md)(흐름 횡단 선택과 범위 편집의 흐름별 구간 처리) · [ADR-0136](../../Decisions/ADR-0136-전체선택의걸친시각페이지전구간확장.md)(전체 선택의 걸친 시각 페이지 확장)이 소유하며, 본 절은 계약 서술만 담는다.

세 층의 게이팅이 서로 다르다는 점이 이 표면의 골격이다 — **실행(명령 dispatch)은 `InputMode` 무관**이고, **하이라이트와 메뉴 표출은 `TextInput` 결합**이다. 이는 tap → cursor 이동이 모드 무관으로 실행되는 한편 caret 은 `TextInput` 분기에서만 그려지는 기존 비대칭을 그대로 승계한 것이며, 모드 전환 시점의 잔존 처분은 §24.5 가 담당한다. IME 세션 활성 축(§18.8)은 이 골격과 직교한다 — `InputMode` 가 바꾸지 않는 별도 축이며, 이 절의 게이팅 서술 어디에도 세션 상태를 조건으로 넣지 않는다.

코드 대응(대표 앵커 — 지점 기반 단어 선택 실행부): `app/src/main/java/com/starpiece/docunote/domain/editor/engine/SelectionEditing.kt:selectTextUnit`.

### 24.1 지점 기반 단어 선택 — `SelectWordAt` [계약]

`EditorCommand.SelectWordAt(pageId, pointPageLocal, basis)` 은 long-press 지점이 가리키는 단어를 selection 으로 설정하는 명령이다. 어댑터는 좌표를 해상하지 않고 **`PageId` + page-local `PointEMU` 와 선택적 해석 기준 문서(`LayoutBasis`)라는 도메인 타입만** 실어 보내며(§1.3 dispatch 관문 준수), 문단·문자 offset·단어 경계의 해상은 전부 Editor 실행부가 수행한다.

**해석 기준 문서**: 좌표 명령 세 갈래(`MoveCursor(Coordinate)` · `SelectWordAt` · `SelectTextUnitAt`)는 해석 기준 문서(`LayoutBasis`)를 선택적으로 싣는다. 입력 계층은 텍스트 tap(여백 tap · element 해제 tap 포함) · long-press 가 편집형 칸 확정 훅(§18.2)을 부르는 그 자리 바로 앞에서 화면에 그려진 문서를 잡아 화면 → 페이지 사상과 이 기준에 함께 쓴다 — 실행 갈래 첫머리이고, 손가락 펜 켬의 손가락은 잉크 경로 첫머리다(손가락이 닿을 때 훅이 불리고 tap · long-press 판정은 그 뒤 프레임에 나므로, 판정이 넘긴 실행 갈래가 손가락이 닿은 순간의 문서를 쓴다). 다중 tap 은 새로 잡지 않고 tap 사슬 첫 tap 이 잡은 문서를 잇는다(§24.10). 엔진의 해석 규칙(`resolveTextHit`)은 다음과 같다.

1. 기준이 없거나 지금 문서와 같은 참조면 지금 문서로 해석한다.
2. 기준이 다른 문서면 hit test 를 기준 문서로 한다. 기준 문서에서 hit 가 없으면 미해상이다(지금 문서로 다시 해석하지 않는다 — 사용자가 본 화면에서 글자가 없던 자리다).
3. 기준 hit 의 문단이 지금 문서에 있고 그 문단의 plain text 가 같으면 기준 해석(문단 · offset)을 쓰고, 글자 box 판정(`isPointOnGlyphAt`)과 단어 · 문장 · 문단 경계도 기준 문서로 판정한다. 결과 cursor · selection 은 지금 문서에 적용한다.
4. 문단이 없거나 글자가 다르면(같은 프레임 안 텍스트 편집 등) 지금 문서로 다시 해석한다.

편집형 칸 확정은 문단 서식 · 페이지 설정만 바꾸므로 3 이 늘 성립한다. 선택 핸들 끌기의 좌표 확장(§24.9)은 기준을 싣지 않는다. 좌표 커서 이동 · 지점 선택의 디버그 로그는 어느 갈래였는지를 `basis=none|same|distinct|fallback` 로 남긴다. 결정 근거는 [ADR-0273](../../Decisions/ADR-0273-칸확정뒤텍스트좌표조작은화면에그려진확정전레이아웃으로위치를해석한다.md) 이 소유한다. 코드 대응: `app/src/main/java/com/starpiece/docunote/domain/editor/engine/TextHitResolution.kt:resolveTextHit` · `app/src/main/java/com/starpiece/docunote/domain/editor/LayoutBasis.kt:LayoutBasis`.

**결과 3갈래**

| 조건 | cursor / selection | outcome |
|---|---|---|
| `LayoutEngine.hitTestText` 가 매핑을 돌려주지 않거나 그 `paragraphId` 가 해석 문서에서 해상되지 않음 | 둘 다 무변동 | `ExecutionOutcome.NoOp(SELECT_WORD_AT_UNRESOLVABLE_REASON)` |
| 히트 지점이 글자 box 밖이거나, 글자 위지만 그 지점에 단어가 없음 | cursor = 히트 지점, selection = 그 지점 collapsed | `ExecutionOutcome.WordAbsentCaretPlaced` |
| 히트 지점이 글자 위이고 단어 범위가 있음 | anchor = 범위 시작, focus = 범위 끝(exclusive), cursor = focus | `ExecutionOutcome.WordSelected` |

cursor 를 focus 에 두는 것은 `ExtendSelection` 과 같은 처분이다. 범위 선택 중 caret 은 §24.3 이 숨긴다.

**element 선택 중 본문 long-press**

도형 · 이미지가 선택된 상태에서 페이지 히트가 성립하는 지점(element 밖)의 long-press 가 **element 선택 해제**와 **텍스트 처분**을 내는 판정(두 처분의 순서와 실행층의 무재판정 실행)은 [Gesture Spec](../gesture/docunote-gesture-spec.md) §7.2 가 규정한다. 해제는 그 element 의 컨텍스트 메뉴 신호도 함께 지운다. 텍스트 처분은 위 3갈래를 그대로 따른다. 페이지 **좌우 옆**의 회색 여백도 히트가 성립하므로 이 규칙 안이다(히트 성립 범위는 §24.5 "여백 tap" 행이 정의한다) — 그곳의 long-press 역시 element 선택을 해제하며, 텍스트 처분은 페이지 폭 안으로 clamp 된 지점에 대해 위 3갈래를 따른다. 히트가 실패하는 곳의 long-press 만 무동작이고 element 선택이 유지된다. image crop 세션 중이면 해제에 앞서 세션이 커밋된다.

**단어 경계 산식**

`TextBoundaryResolver.wordRangeAt(text, offset)` 이 문단 plain text 안의 단어 범위(`TextUnitRange` — 반개구간 `[start, endExclusive)`)를 돌려주는 단일 SSoT 다. 산식은 `java.text.BreakIterator.getWordInstance` 에 위임하며 Domain Layer 의 Android 비의존을 유지한다. 같은 객체의 `sentenceRangeAt`/`paragraphRange` 가 문장·문단 단위(§24.10)의 대응 SSoT 다.

1. `text` 가 비면 `null`. `offset` 은 `[0, text.length]` 로 clamp 한다.
2. `Locale.ROOT` 로 고정한 `java.text.BreakIterator` 에 `text` 를 싣는다 — 기기 locale 별 tailoring 편차를 배제한다.
3. **포함 세그먼트** (`offset < text.length`): `offset` 을 감싸는 세그먼트가 단어면 그 범위를 돌려준다.
4. **직전 세그먼트 fallback**: 포함 세그먼트가 단어가 아니거나 `offset == text.length` 일 때, `offset` 직전 문자가 letter/digit 인 경우에만 그 앞 세그먼트를 검사해 단어면 돌려준다. 이 조건이 단어 끝 경계 위 long-press(단어 뒤 공백·구두점 세그먼트 위를 눌러 offset 이 그 세그먼트 시작에 놓인 경우)를 구제하면서, 순수 공백 구간 한가운데를 눌렀을 때 앞 단어가 잡히는 오판정은 배제한다.
5. 둘 다 아니면 `null` — 그 지점에 단어가 없다.

단어성은 세그먼트 문자열의 코드포인트 중 하나라도 `Character.isLetterOrDigit` 이면 참이다(서로게이트 페어 안전). `java.text.BreakIterator` 는 Android 에서 ICU 백엔드, 순수 JVM 에서 규칙 기반 구현이므로 사전 분절이 필요한 스크립트에서 두 구현이 갈릴 수 있다 — 선택 범위는 영속 상태가 아니므로 이 편차가 `.dnote` 결과를 바꾸지 않는다.

문단 plain text 는 `Paragraph.plainText()` 가 산출한다(`runs` 의 `text` 결합) — 단어 산식과 §24.2 의 추출이 이 helper 를 공유한다.

**글자 위 판정 (`isPointOnGlyphAt`)**

"본문 영역 안이지만 글자가 없는 곳" 위의 long-press 를 두 번째 갈래로 떨어뜨리는 술어다. `hitTestText` 는 contentArea 안 빗나감을 마지막 표시 line 으로 Y clamp 한 non-null 로 돌려주므로 그 자체로는 빈 곳을 구분하지 못한다. 판정은 Layout 자신의 산출물로 묻는다.

```
frags = LayoutEngine.resolveSelectionBounds(해석 문서,
            hit.paragraphId, hit.charOffset, hit.paragraphId, hit.charOffset + 1)
rects = frags 중 같은 pageId 인 것들의 rects
return rects 중 하나라도 pointPageLocal 을 포함
```

`hitTestText` 의 `charOffset` 은 언제나 "그 지점이 속한 글자의 왼쪽 경계" 이므로 `[offset, offset + 1)` 의 selection rect 가 곧 그 글자의 box 다. 마지막 줄 아래(Y 밖) · 줄 끝 오른쪽(빈 range → rect 없음) · wrap 줄 끝(다음 글자가 다음 줄) · 빈 문단 · 들여쓰기 왼쪽 여백이 모두 이 포함 검사 하나로 걸러진다. 판정은 `LayoutEngine` 공개 API 만 쓴다. 이 분류("wrap 줄 끝 = 글자 없음")는 그대로 유지된다 — 단어 부재 시 배치되는 caret 은 `hitTestText` 산출 `TextHitResult.affinity` 를 승계하므로(`WordAbsentCaretPlaced` 행), wrap 줄 끝 여백의 long-press 는 탭과 같은 자리(그 줄의 끝)에 caret 을 둔다.

**한 흐름 안 범위**

단어 범위는 단일 문단 안이고 문단은 단일 PermanentPage 소유이므로 단어 선택은 언제나 한 흐름 안에서 성립한다 — 흐름 횡단 selection(§6.3)은 단어 선택 뒤의 확장(§24.9 long-press 유지 드래그 등)으로만 생긴다. 이음매 단어(PermanentPage → 자식 EphemeralPage)는 `resolveSelectionBounds` 가 표시 페이지별 fragment 로 쪼갠다.

**Undo·buffer·IME**

- 명령 속성 `EditorCommand.traits()` 에서 `SelectWordAt` · `CollapseSelection` 은 `recordsUndo = false` 다. `traits()` 는 `else` 없는 전수 `when` 이라 새 명령의 속성 누락은 컴파일 오류다.
- `bufferable` 은 두 명령 모두 `false`.
- Document 는 무변동이므로 `documentVersion` 이 증가하지 않고 자동 저장 dirty 판정에 영향을 주지 않는다.
- IME 동기는 §9.5 가 규정한다 — dispatch 직전 composing 확정, 직후 buffer reset, `onTapDispatched` 미호출.

**실행층 모드 무관**

long-press 실행의 `InputMode` 무게이팅, 히트 해상 실패 시의 무dispatch, down 소비의 판정은 [Gesture Spec](../gesture/docunote-gesture-spec.md) §7.3 이 규정한다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:SelectWordAt` · `app/src/main/java/com/starpiece/docunote/domain/editor/EditorResult.kt:WordSelected` · `app/src/main/java/com/starpiece/docunote/domain/editor/EditorResult.kt:WordAbsentCaretPlaced` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/SelectionEditing.kt:selectTextUnit` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/SelectionEditing.kt:isPointOnGlyphAt` · `app/src/main/java/com/starpiece/docunote/domain/editor/ExecutionOutcomeReasons.kt:SELECT_WORD_AT_UNRESOLVABLE_REASON` · `app/src/main/java/com/starpiece/docunote/domain/editor/TextBoundaryResolver.kt:wordRangeAt` · `app/src/main/java/com/starpiece/docunote/domain/editor/TextBoundaryResolver.kt:TextUnitRange` · `app/src/main/java/com/starpiece/docunote/domain/document/ParagraphLookups.kt:plainText` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:dispatchSelectTextAtScreenPixel`

### 24.2 선택 조각 추출 — `extractSelectedFragment` [계약]

`EditorEngine.extractSelectedFragment(document, selection): FlowFragment?` 는 selection 범위를 **흐름 조각**(§22)으로 돌려주는 도메인 순수 질의다 — 복사 · 잘라내기의 유일한 원천이며, 클립보드 접근은 이 API 밖(Presentation)에 있다. 조각은 문단 목록이고 문단마다 텍스트 · 인라인 수식 조각(`Inline` — 비면 빈 줄)이거나 블록 수식 하나(`BlockFormula`)다. 텍스트는 서식을 싣지 않고, 수식은 그 수식 Run 의 서식을 싣는다([ADR-0294](../../Decisions/ADR-0294-붙여넣은수식은복사한수식의서식을유지하고같이붙인텍스트는넣는자리서식을따른다.md)).

| 입력 | 결과 |
|---|---|
| collapsed selection | `null` |
| 같은 문단 안 범위 | 조각 문단 하나 — 그 문단의 `[start.charOffset, end.charOffset)` |
| 같은 흐름(PermanentPage) 안 여러 문단 | 문단마다 조각 문단 하나 — 첫 문단은 `start.charOffset` 부터, 마지막 문단은 `end.charOffset` 까지, 중간 문단은 전체 |
| 여러 흐름에 걸친 범위 | 흐름 구간(§22)마다 위 규칙으로 조각 문단을 잇는다 — 흐름 경계는 문단 경계 하나다. 문단이 없는 흐름은 구간을 만들지 않아 아무것도 보태지 않는다 |
| 흐름 경계만 덮은 범위(앞 흐름 마지막 문단 끝 ~ 다음 흐름 첫 문단 머리) | 빈 줄 둘 — 평문은 `"\n"` |
| 시작·끝 문단 중 하나라도 어느 PermanentPage 에도 없음 | `null` |

문단 조각은 그 문단 텍스트 길이로 offset 을 clamp 한 `[s, e)` 다. 텍스트 문단은 Run 을 차례로 잘라 이웃 텍스트를 한 조각으로 잇고 수식 Run 은 인라인 수식 조각으로 낸다 — 문서 모델은 텍스트 Run 안의 `'\n'` 을 막지 않으므로(가져온 문서 등) 텍스트 안의 `'\n'` 에서 조각 문단을 나눈다. 블록 수식 문단은 수식 글자를 덮을 때(`s == 0 && e == 1`)만 블록 조각이고, 경계만 덮으면(`0..0` · `1..1`) 빈 줄이다. 문단 순회는 흐름 구간의 owner `PermanentPage` 의 `flow.paragraphs` 를 대상으로 한다 — `EphemeralPage` 는 `flow` 를 보유하지 않고 `flowRange` 만 가지므로 `Document.pages` 직접 순회는 타입상 성립하지 않는다.

**평문**: 클립보드 평문은 `FlowFragment.plainText()` 하나가 만든다 — 조각 문단을 `"\n"` 으로 잇고, 인라인 수식은 `$소스$`, 블록 수식 문단은 `$ 소스 $`(typst 표기)다. 수식이 없는 범위의 평문은 문단 평문(`Paragraph.plainText()`)을 잘라 이은 것과 같다. 문단 평문 자체와 단어 · 문장 · 문단 경계 · hit 판정은 이 평문을 쓰지 않는다([ADR-0283](../../Decisions/ADR-0283-수식이섞인선택의복사는한클립에앱전용표현과평문typst소스를함께싣는다.md)).

흐름 경계를 문단 경계로 적으므로, 흐름을 넘는 범위를 잘라내 같은 자리에 붙여 넣으면 원래 구조로 돌아오지 않는다 — 클립보드는 흐름 경계를 싣지 못해 붙여넣기(§4.1.4 선택 대체 · §37)가 끝 흐름의 내용을 시작 흐름 안의 새 문단으로 넣는다.

**흐름 구간 분해 소유**: selection 범위를 흐름 구간으로 나누는 규칙은 `Document.flowSegmentsBetween`(`domain/document`) 하나가 정의한다 — 정렬은 하지 않고 Document 순서로 정렬된 두 점을 받으며, 어느 끝점이든 소유 PermanentPage 로 해상되지 않거나 두 점이 역순이면 `null` 이다. 구간의 char offset 은 범위 검사 없이 실리고, 범위 밖 offset 의 처분(추출 clamp · 삭제 NoOp · 화면 좌표 clamp)은 소비자 정책이다. 소비자는 `LayoutEngine` 의 선택 하이라이트 산출, 본 절의 추출, `DeleteSelection`(§4.2.4), 두 서식 명령(§4.3), 걸친 페이지 판정(§24.8), 툴바 서식 표시의 선택 범위 서식 요약(§11.4.3)이다.

**default body 를 두지 않는다.** 무동작 fallback 은 복사가 아무것도 싣지 않는 침묵 결함이 되므로, 구현체가 이 멤버를 반드시 채우도록 추상 멤버로 남긴다(§13.1 `rebindLayoutEngine` 과 같은 근거).

**정렬 helper 소유**

`orderSelectionByDocumentPosition(document, selection): OrderedSelection` 과 그 보조 `absoluteParagraphIndex` 는 `domain/editor/SelectionOrdering.kt` 가 소유하는 **selection 문서 순서 정렬의 단일 SSoT** 다. anchor / focus 의 문서 순서 비교는 `Document.pages` 안 `PermanentPage.flow.paragraphs` 의 문단 index 누적으로 수행한다. 소비자는 일곱이다 — 본 절의 추출, 화면이 선택 기하를 질의하기 전 수행하는 정규화(§24.3), `AlignSelectionFocus` 의 역할 정렬(§24.9), `orderSelectionEndpoints`(§4.2.4 `DeleteSelection` 과 §4.3 서식 적용이 쓰는 owner 해상 전 정렬), `SelectionFormat.insertionBase`(§4.1.4 삽입 base 서식), 그리고 `PageTextSelection.anchorPoint` 와 `PageTextSelection.isFullySelected`(§24.8 대상 페이지 권위·전부 선택 판정). `PageTextSelection.spannedRange`(§24.8 걸친 페이지 판정)와 `SelectionFormat.summarize`(§11.4.3 선택 범위 서식 요약)는 아래 null 전파 변형을 직접 쓴다. 화면 정규화 소비자(§24.3)가 필수인 이유는 `LayoutEngine.resolveSelectionBounds` 가 역순 입력에 빈 결과를 돌려주고 정상화 책임을 Editor 영역으로 명시하기 때문이다. `orderSelectionEndpoints` 는 이 SSoT 를 감싸는 **null 강등 래퍼(위임)** 위상이다 — 동일 문단 안 selection 은 owner 해상 없이 charOffset 만 비교해 단축하고(owner 해상은 이 갈래에서 수행되지 않으므로 호출자가 그 사실을 알고 별도로 검사해야 한다), 다른 문단 selection 은 SSoT 의 null 전파 변형 `orderSelectionByDocumentPositionOrNull`(양 끝점의 `absoluteParagraphIndex` 를 한 번씩만 구해 하나라도 미해상이면 `null`)에 위임한다 — 새 정렬 알고리즘도 null 검사용 index 재계산도 두지 않는다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/EditorEngine.kt:extractSelectedFragment` · `app/src/main/java/com/starpiece/docunote/domain/editor/EditorEngineImpl.kt:extractSelectedFragment` · `app/src/main/java/com/starpiece/docunote/domain/editor/SelectionFragment.kt:extract` · `app/src/main/java/com/starpiece/docunote/domain/editor/fragment/FlowFragment.kt:FlowFragment` · `app/src/main/java/com/starpiece/docunote/domain/editor/SelectionOrdering.kt:orderSelectionByDocumentPosition` · `app/src/main/java/com/starpiece/docunote/domain/editor/SelectionOrdering.kt:orderSelectionByDocumentPositionOrNull` · `app/src/main/java/com/starpiece/docunote/domain/editor/SelectionOrdering.kt:absoluteParagraphIndex` · `app/src/main/java/com/starpiece/docunote/domain/editor/SelectionOrdering.kt:orderSelectionEndpoints` · `app/src/main/java/com/starpiece/docunote/domain/document/FlowSegments.kt:flowSegmentsBetween`

관련 ADR: [ADR-0134](../../Decisions/ADR-0134-흐름횡단텍스트선택의개방과범위편집의흐름별구간처리.md)(흐름 경계 = 줄바꿈 · 흐름 구간 분해)(§17).

### 24.3 선택 하이라이트 렌더 — `SelectionLayer` [계약]

선택 하이라이트는 렌더 파이프라인에 편입되지 않고 **전용 Compose 레이어**가 그린다 — 파이프라인의 세 진입점은 선택 상태를 받는 자리가 없고, 그 자리를 만들면 PDF·썸네일 매체까지 하이라이트가 번진다.

**기하 질의 — 화면 엔진 세대 결속**

선택 fragment 는 **화면이 조립한 `LayoutEngine` 인스턴스**로 질의한다. ViewModel 이 보유한 편집 엔진의 `LayoutEngine` 참조를 쓰지 않으며, ViewModel 파생 StateFlow 도 두지 않는다 — caret 이 화면 엔진 기준이므로([Renderer Spec](../renderer/docunote-renderer-spec.md) §18.1) 다른 인스턴스로 질의하면 Activity 재생성 세션에서 글자·caret 과 하이라이트가 다른 줄바꿈 격자로 그려진다.

질의는 `EditorCanvas` 가 `selection` · `document` · `layoutEngine` 을 키로 한 번만 수행해 hoist 하며, 그 한 값을 하이라이트 렌더와 §24.4 의 메뉴 anchor 산출이 공유한다. `selection` 이 부재·collapsed 이거나 화면 `LayoutEngine` 이 아직 없으면 빈 목록이며 하이라이트와 메뉴 anchor 가 함께 미표시된다. 질의 직전 정렬은 §24.2 의 승격된 domain helper 가 담당한다.

**좌표 변환**

fragment 의 rect 는 page-local EMU 다. 위치 합성 함수 `pageLocalRectToContentPx` 가 그 page 의 `PageViewport` 가 운반하는 페이지 원점(`pageOriginContentPx` — 가로 · 세로 2 차원)과 화면 dpi 로 content space pixel 사각형을 한 번에 낸다 — 환산한 네 변 **모두**에 원점이 가산된다. 원점의 주축 성분은 앞 page 주축 길이와 그 사이 페이지 간격의 누적이고, 교차축 성분은 문서 최대 교차축 길이 중심축 정렬 값이라 교차축이 가장 긴 page 는 0 이며 그보다 작은 page 는 교차축 두 변도 그만큼 옮겨진다 — 상하 배열이면 최대 폭 page 의 가로 성분이 0 이고, 좁은 page 는 `left` / `right` 도 오른쪽으로 옮겨진다(좌우 배열은 높이 · `top` / `bottom` 의 거울). page-local rect → content rect 변환은 `computePageLocalContentRects` 한 곳이 소유하며(caret 을 그리는 `CursorLayer` 도 같은 함수를 호출한다), `computeSelectionContentRects` 는 fragment 별로 그 함수에 위임할 뿐이다. Composable 본문에는 좌표 산식이 없다.

**미해결 처리**: fragment 의 `pageId` 에 해당하는 `PageViewport` 가 가시 목록에 없으면 그 fragment 를 결과에서 제외한다 — 0 좌표로 대체하지 않는다(`CursorLayer` 와 같은 처분).

**합성 위치**: content-anchored sub-Box 안, 다른 시각 Layer 와 형제로 Z 슬롯 **2.8** 에 놓인다. 본 절은 자기 슬롯만 규정하며 형제 Layer 의 배열은 열거하지 않는다 — sub-Box 를 이루는 Layer 집합의 정본은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §6.1.1 이다. `InputMode.TextInput` 분기 안에 배치되므로 다른 모드에서는 렌더가 0 이다.

**caret 숨김**: 비-collapsed 선택 하이라이트가 보이는 동안 `CursorLayer` 는 진입하지 않는다 — 하이라이트와 깜빡이는 caret 이 동시에 보이는 상태를 만들지 않는다. 게이트는 `CursorLayer` 호출 site 의 조건이며 `CursorLayer` 자신은 선택 유무를 알지 못한다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/SelectionLayer.kt:SelectionLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/SelectionLayer.kt:computeSelectionContentRects` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/PageLocalContentRects.kt:computePageLocalContentRects` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `app/src/main/java/com/starpiece/docunote/presentation/layout/PageLocalContentConversions.kt:pageLocalRectToContentPx`

### 24.4 텍스트 컨텍스트 메뉴 [계약]

**신호와 파생 규칙**

`TextContextMenuRequest` 는 메뉴 **종류만** 싣고 기하는 싣지 않는다(`Selection` / `Caret`). 배치 기하는 소비측이 표시 시점에 별도 산출한다 — 선택 element 메뉴 신호와 같은 원칙이다. 신호의 SSoT 는 `TextContextMenuController.request` 이며, application 이 dispatch 결과의 **selection 과 outcome** 에서 파생한다.

| 조건 (우선순위 순) | 신호 |
|---|---|
| selection 이 비-collapsed | `TextContextMenuRequest.Selection` |
| selection 이 collapsed ∧ outcome = `ExecutionOutcome.WordAbsentCaretPlaced` | `TextContextMenuRequest.Caret` |
| 그 밖 (collapsed ∧ 위 outcome 아님) | `null` (소거) |

두 갈래는 `EditorEngine` 의 반환 형상에서 **서로소**다 — `WordAbsentCaretPlaced` 는 항상 collapsed selection 을 함께 돌리므로 우선순위는 형식적 안전장치일 뿐 충돌 케이스가 없다.

`applyOutcome` 은 dispatch 결과 착지점에서 selection 대입 직후 **매 dispatch 마다 정확 1회**, 외부 문서 설치가 1회 호출한다. `Selection` 신호의 수명은 selection 의 수명과 같다 — 선택이 살아 있는 동안 어떤 outcome 이 와도 메뉴가 유지되고, 선택이 collapse 되면 메뉴도 함께 사라진다. `Caret` 신호는 다음 dispatch 또는 명시 소거(§24.5)까지의 1 회성이다. Undo / Redo 는 selection 을 collapsed 로 돌리므로(§10.3) 되돌리기로 `Selection` 신호가 재파생되는 경우는 없다. 신호와 selection 갱신이 같은 결과 처리 안에서 순서대로 일어나므로 메뉴가 자기 표출 프레임에서 스스로 닫히는 경합이 없다. 신호를 어댑터가 아니라 application 이 파생하는 이유는 selection 과 outcome 을 바꾸는 모든 생산자 — 제스처 어댑터 · 하드웨어 키 · IME · 툴바 · Undo/Redo · 외부 문서 설치 — 가 결과 처리 착지점 두 곳(dispatch 의 `applyResult` · 외부 설치의 `setDocument`)만을 거쳐 selection 을 바꾸므로, 그 두 곳에서 파생하면 생산자를 빠짐없이 덮기 때문이다. 어댑터마다 파생을 두면 생산자가 늘 때마다 파생 누락이 생긴다(래치를 두지 않는 이유와 같다).

파생이 상태를 쌓지 않는(래치를 두지 않는) 형태인 것이 규칙의 본체다 — 래치는 선택을 만드는 새 생산자가 늘어날 때마다 "선택은 살아 있는데 메뉴는 없는" 상태를 다시 낳는다.

**종류별 항목과 활성 여부**

| 종류 | 항목 |
|---|---|
| `Selection` | 잘라내기, 복사, 붙여넣기, 전체 선택, 삭제 |
| `Caret` | 붙여넣기, 전체 선택 |

**클립보드 상태로 항목을 제거하지 않는다.** 붙여넣기 항목은 언제나 노출하고, 클립보드에 텍스트가 없으면 그 항목을 비활성(Material 3 disabled content 색)으로 표시하며 tap 을 무시한다. 따라서 `Caret` 메뉴는 클립보드 상태와 무관하게 항상 표출된다. 노출 항목 목록(`resolveTextContextMenuActions`)과 항목별 활성 여부(`isTextContextMenuActionEnabled`)가 분리된 두 산출인 것이 이 정책의 형태이며, 메뉴 표면의 원칙은 "노출 = 실동작" 이 아니라 **"활성 항목 = 실동작"** 이다.

활성 술어: **잘라내기·복사·삭제는 항상 활성**이다(`Selection` 갈래는 항상 비-collapsed selection 을 전제하므로 "활성 항목 = 실동작" 이 그대로 성립한다). 붙여넣기는 host 술어를 그대로 반영한다 — host 술어는 `hasPrimaryClip()` 과 `primaryClipDescription` 이 `text/plain` 또는 `text/html` MIME 타입을 보유하는지만 본다. 표준 생성자(`ClipData.newPlainText` / `newHtmlText`)로 만든 클립에서는 활성 여부와 실동작(첫 항목의 `text` 존재)이 정합하며, URI·Intent 클립(`text/uri-list` 등)은 두 MIME 을 모두 갖지 않아 술어가 비활성으로 처분한다. 그런 클립은 첫 항목에 `text` 도 없으므로 이 처분은 실동작과 정합한다. 정합이 깨지는 경우는 둘이며 모두 수용한다 — 표준 생성자를 쓰지 않고 description 에 `text/plain` 을 직접 선언한 클립은 활성이지만 첫 항목에 `text` 가 없어 무동작일 수 있고, 비표준 text 서브타입(`text/csv` 등)에 텍스트를 실은 클립은 실동작이 가능하나 비활성으로 처분된다. 어느 쪽도 클립보드 **내용**을 읽지 않고는 판별할 수 없다. 이 조회는 내용을 읽지 않으므로 플랫폼의 클립보드 접근 알림을 유발하지 않는다. 수식 앱 전용 표현을 실은 Docunote 클립(아래 액션 실동작)도 평문 항목 클립이라 `text/plain` 으로 활성이다. element 클립 표지(§38.5)를 실은 클립은 host 술어가 비활성으로 처분한다(표지 클립의 빈 평문이 본문에 들어가지 않게 — 설명 extras 만 본다). 다만 `Caret` 메뉴의 붙여넣기는 element 클립이 시스템 클립보드의 최신이면 활성이다 — 그때 붙여넣기는 누른 점에 element 를 붙인다(§38.6). **전체 선택은 `EditorViewModel.canSelectPageText()`(도메인 `EditorEngine.canSelectPageText` 위임)를 표출 프레임에 평가한 값** — 대상 범위(선택이 텍스트를 두 장 이상의 시각 페이지에 걸쳐 있으면 걸친 장 전부, 아니면 표시 페이지 한 장)에 선택할 텍스트가 없거나 이미 전부 선택되어 있으면 비활성(흐림 표시, 항목 제거 아님 — 붙여넣기와 같은 처분, §24.8).

액션 실동작: 복사는 §24.2 의 추출 조각을 시스템 클립보드에 쓴다 — 평문(`FlowFragment.plainText()`) 항목 하나이고, 조각에 수식이 있으면 그 조각을 직렬화한 **앱 전용 표현**을 같은 클립의 설명 extras(`com.starpiece.docunote.clip.fragment` 키)에 싣는다(둘째 항목은 두지 않는다 — [ADR-0283](../../Decisions/ADR-0283-수식이섞인선택의복사는한클립에앱전용표현과평문typst소스를함께싣는다.md) · [ADR-0293](../../Decisions/ADR-0293-수식이섞인선택의앱전용표현은클립설명의extras에싣는다.md)). 수식이 없는 조각은 평문만 싣는다. 표현을 실은 쓰기가 실패하면(표현이 큰 선택이 시스템 클립보드 서비스로 넘기는 거래 크기 한도를 넘는 경우 등) 평문만으로 한 번 더 쓴다 — 그 복사는 앱 안에서도 평문으로 붙는다. 평문이 빈 문자열이면 클립보드를 건드리지 않는다. **잘라내기**는 같은 쓰기가 성공했을 때만 `DeleteSelection` 을 dispatch 한다(쓰기 실패 시 삭제를 생략 — 원자성). **삭제**는 `DeleteSelection` 을 dispatch 한다(§4.2.4). **붙여넣기**는 `Caret` 메뉴에서 element 클립이 최신이면 길게 누른 점에 element 를 붙이고(§38.6 — 마무리의 선택 접기 · IME 버퍼 초기화는 같다), 그 밖에는 클립 첫 항목 텍스트를 개행 정규화한 뒤, **같은 클립 객체**의 설명 extras 표현이 해독되고(판 · 조각 불변식 · 조판 결과 형상 검사 — 형상이 어긋난 조판 결과는 그 결과만 버린다, [ADR-0296](../../Decisions/ADR-0296-붙여넣기표현의조판결과는해독때구조를검사하고어긋난결과만버려다시조판한다.md)) 그 조각에 수식이 있으며 조각의 평문(개행 정규화)이 항목 평문과 같을 때만 흐름 조각 붙여넣기(§37 — `EditorViewModel.pasteFragment`)로, 그 밖에는 `InsertText` 로 dispatch 한다 — 다른 앱에서 온 평문의 `$…$` 는 수식으로 해석하지 않는다. 선택 범위가 있으면 §4.1.4 의 선택 대체 프롤로그가 그 범위를 대체한다. 소프트 키보드의 클립보드 기능(최근 복사 제안 · 기록)으로 넣는 글자는 이 host 를 거치지 않는 IME 입력이라 평문 그대로 들어간다(범위 밖 — 수식 보존은 이 host 의 붙여넣기 경로뿐이다). **전체 선택**은 `SelectPageText` 를 dispatch 한다(§24.8) — 클립보드 host 무관, Toast 없음, 이어지는 소거 호출 없음(§24.5). 복사 성공 확인 Toast 는 API 33(TIRAMISU) 미만에서만 표출하며 **잘라내기도 동형**이다 — 33 이상은 플랫폼이 자체 복사 확인 UI 를 띄우므로 이중 안내가 된다. API 33 미만의 잘라내기 확인 Toast 는 `DeleteSelection` dispatch 의 결과(outcome)를 보지 않고 표출한다 — 쓰기 성공 뒤 삭제가 강등되는 경우(해상 불가 selection 뿐이라 실사용 노출이 없다)에도 뜬다. **붙여넣기는 확인 Toast 를 두지 않는다** — 삽입 텍스트의 가시화와 커서 추종이 곧 피드백이다. 삭제·전체 선택도 별도 확인 Toast 를 두지 않는다 — 선택 하이라이트의 소멸/성립이 곧 결과 피드백이다. 잘라내기의 쓰기 성공 후 삭제 강등(위 역방향)에서는 클립보드에 쓴 내용이 그대로 유지된다 — 삭제되지 않은 원문과 클립보드가 함께 남으므로 데이터 손실은 없다. 클립보드 쓰기 자체가 예외를 던지는 갈래(클립보드 host 구현 `SystemTextClipboardHost` 의 `clipboardWriter` 기본 구현이 런타임 예외를 잡아 `false` 로 강등하는 갈래)는 이 계약의 자동 검증 범위 밖이다 — manual 확인 잔여로 남는다.

화면 조립은 클립보드 host 를 구체 타입으로 알지 않는다 — 위 액션과 활성 술어는 `TextClipboardHost` 계약으로 라우팅되며, `MainActivity` 가 `setContent` 에서 그 구현(`SystemTextClipboardHost` — 앱 전용 표현 코덱 포트 `FlowFragmentCodec` 을 받는다)을 provide 하고 편집 화면 호스트는 `LocalTextClipboardHost` 를 읽어 결선한다. 흐름 조각 붙여넣기의 준비가 끝나면 편집 화면이 그것을 수집해 적용한다(§37.4) — host 계약은 그 적용을 알지 않는다. `EditorScreenHost` 를 호스팅하는 모든 지점이 구현 provide 의무를 지며, 미제공은 편집 화면 합성 시점에 즉시 실패한다.

**anchor — 2공급 종류 단일 산식**

메뉴를 붙일 기준 rect 의 공급원이 종류에 따라 둘이지만, 두 경로 모두 "문서 순서의 page 귀속 rect 목록" 으로 정규화되어 `textContextMenuAnchors(rects)` 한 함수로 수렴한다.

| 종류 | rect 공급 |
|---|---|
| `Selection` | §24.3 이 hoist 한 선택 fragment 의 rect 전량(문서 순서) |
| `Caret` | `LayoutEngine.resolveCaretPosition` 의 caret rect 단일 원소 |

산식: 상단 anchor = 첫 rect 상단 중앙에서 세로 gap 만큼 위, 하단 anchor = 마지막 rect 하단 중앙에서 같은 gap 에 **하단 anchor 핸들 여유**를 더한 만큼 아래. 각 anchor 의 `pageId` 는 그 anchor 를 낳은 rect 의 `pageId` 를 승계하므로 상·하 anchor 가 서로 다른 page 에 속할 수 있다. rect 목록이 비면 `null` 이며 메뉴를 표출할 anchor 가 없다는 뜻이다. gap 은 텍스트 메뉴 전용 상수(약 2mm, page-local EMU — 배율에 비례해 화면에서 늘고 준다)이며 선택 element 의 회전 핸들 오프셋을 재사용하지 않는다 — 텍스트 selection·caret 에는 회전 핸들이 없어 그 상수의 근거가 성립하지 않는다.

**하단 anchor 핸들 여유**는 `Selection` 종류에만 붙고 `Caret` 종류는 0 이다. 선택 핸들(§24.9)은 마지막 rect 의 하단 모서리에서 화면 dp 로 드리우므로(배율 무관), 메뉴가 배치 사다리의 세로 flip 으로 선택 **아래**에 놓이면 gap 만으로는 Popup window 가 핸들 위를 덮어 핸들 위 첫 down 을 Popup 이 소비한다(어댑터에 닿지 않는다). 여유는 핸들 시각 지름 25 dp + 여백 4 dp 의 **화면 dp 고정값**이며, 호출부가 자기 `Density` 로 px 화한 뒤 표시 시점 배율로 나눠 page-local EMU 길이로 환산해 산식에 넘긴다 — 같은 배율로 다시 정변환하면 화면에서 정확히 그 dp 만큼이므로 어느 배율에서도 뒤집힌 메뉴의 상단이 핸들 시각 하단 아래에 놓인다. EMU 상수로 두면 배율에 비례해 줄어들어 축소 배율에서 다시 겹치므로 dp 가 단위다. 상단 anchor 는 이 여유와 무관하다 — 핸들은 하이라이트 아래에만 드리우므로 위쪽 배치와는 겹치지 않으며, 위쪽 배치의 위치는 gap 만으로 정해진다. 여유는 핸들의 hit 반경(24 dp, 원 중심은 rect 하단 + 12.5 dp)을 전부 비우지는 않는다 — 시각 핸들 아래 약 7.5 dp 의 hit 원 하단 띠는 여전히 Popup 아래이며, 시각 핸들을 겨냥한 down 이 어댑터에 닿는 것이 이 여유의 목표다.

**동일 엔진 인스턴스 불변식**: 두 공급 종류의 rect 는 §24.3 과 **같은 화면 `LayoutEngine` 인스턴스**에서 나온다. 하이라이트와 메뉴 기준점이 서로 다른 줄바꿈 격자에서 산출되지 않는다.

**배치 3분할 재사용**

"anchor 위 중앙 배치" 는 세 지점이 분할 소유하며, 텍스트 메뉴는 선택 element 메뉴와 이 분할을 공유한다.

| 분할 | 소유 |
|---|---|
| 1. anchor 정의 (상·하 base 점, page-local EMU — 텍스트 `Selection` 은 하단 anchor 에 핸들 여유 가산, element 는 상·하 **비대칭** 화면 dp gap 을 물린다) | `textContextMenuAnchors` (텍스트, 여유 EMU 환산은 `screenLengthToPageLocalEmu`) / `selectedElementMenuAnchors` (element — 상단 53 dp · 하단 13 dp 를 같은 환산 함수로 EMU 화해 필수 인자로 받는다. 위쪽에만 회전 핸들이 있어 비대칭이며, 산식과 근거는 §27) |
| 2. 좌표 산출 (page-local EMU → viewport-local px) | `EditorCanvas` — `InputCoordinateResolver.pageLocalEmuToScreenPx` 의 `pageId` 키 형태 |
| 3. 재기준 + 배치 분기 (원점 가산 · y 정규화 · 사다리 3분기 · 가로 중앙 정렬 · 양변 clamp) | `AnchorPositionProvider` |

Popup·표면·항목 스택의 골격은 항목 불가지 공용 골격 `AnchoredContextMenuPopup` 이 소유하고, 항목 렌더만 `TextContextMenu` 가 slot 으로 채운다. 메뉴 표면은 플랫폼 텍스트 툴바가 아니라 자체 Compose `Popup` 이다 — 화면의 글자는 전부 앱이 직접 그리므로 플랫폼 텍스트 위젯의 선택 도구가 붙지 않는다.

**Popup 속성 계약**

골격은 **non-focusable 로 고정**된다(§18.7). 이 축은 파라미터화하지 않는다 — 호출부가 고를 수 있는 knob 으로 두면 그 knob 자체가 focus 탈취 상태로의 회귀 통로가 된다. 밖 tap 으로 표면이 **자기 자신을 닫을지**만 골격의 **필수 파라미터**(기본값 없음)로 호출부가 명시한다: 텍스트 메뉴는 자기 소거하지 않고(소거 권한은 §24.5 의 앱 상태 트리거가 전적으로 소유한다), 선택 element 메뉴는 자기 소거한다. 기본값을 두면 호출부의 배선 누락이 컴파일을 통과해 소거 정책이 조용히 뒤바뀌므로 금지한다(§18.2 공개 파라미터 계약과 같은 이유). 골격이 키 이벤트를 받지 않으므로 back 은 팝업에 배달되지 않고 편집 화면의 back 처리(§24.5)가 소비한다. 골격이 focus 를 갖지 않고 자기 소거하지 않으므로, 텍스트 메뉴 표출 중 팝업 밖 첫 tap 은 팝업 채널에 소비되지 않고 편집 화면에 **곧바로 착지**한다 — 본문 위면 그 tap 의 `MoveCursor` 가 selection 을 접고, 페이지 히트에 실패하면(§24.5 "여백 tap" 행 ①) 어댑터가 `collapseSelectionIfActive()` 를 호출하며, 히트는 성립하되 텍스트로 해상되지 않으면(같은 행 ②) 그 tap 의 `MoveCursor` 가 활성 selection 을 시작점으로 접는다(§24.5). 두 번째 tap 이 필요하지 않다.

**표출 게이트**

아래 전건이 성립할 때만 Popup 을 그린다. 하나라도 불성립하면 메뉴는 그려지지 않는다.

1. 신호가 non-null
2. `InputMode.TextInput` — 하이라이트(§24.3)와 **같은** 모드 조건. "하이라이트 없이 메뉴만" 표시되는 상태를 만들지 않는다
    - 역방향("메뉴 없이 하이라이트만")도 금지이나, 그 금지는 **트리거 단위**로 성립한다 — 어떤 사용자 조작 트리거도 "비-collapsed selection 이 보이는데 메뉴는 없는" 상태로 **끝나지** 않는다. 4·5·6·8 항은 selection 과 독립인 산출·상호배제 조건이라 **프레임 단위 예외**이며(그 프레임을 낳은 트리거는 여전히 규칙을 지킨다), 7 항은 선택 자체가 화면에 없는 구간이라 예외가 아니다
3. 노출 항목 목록이 비어 있지 않음
4. rect 목록에서 anchor 쌍이 산출됨
5. 두 anchor 의 화면 px 변환이 모두 성공
6. 선택 element 컨텍스트 메뉴 신호가 `null` — hub 가 element 신호 non-null 동안 텍스트 신호를 렌더용으로 하향한다(상호배제, element 우선). back 소비 술어·항목 산출·붙여넣기 술어 평가는 원 신호를 본다
7. anchor 공급 표의 rect 목록(`Selection` 은 선택 fragment 의 rect 전량, `Caret` 은 caret rect) 중 **하나 이상이 뷰포트 rect 와 교차**함 — 선택이 통째로 뷰포트 밖으로 나가면 메뉴도 숨고, 돌아오면 다시 표출된다. 술어를 anchor 두 점이 아니라 rect 전체로 잡는 이유: anchor 는 첫 rect 상단·마지막 rect 하단이므로 줄바꿈으로 wrap 된 다중 rect 선택에서는 두 anchor 가 모두 뷰포트 밖인데 중간 rect 는 화면에 보이는 배치가 성립하고, anchor 기준 술어는 그 경우 2 항이 금지하는 "메뉴 없이 하이라이트만" 을 스스로 만든다. 메뉴가 선택 수명 내내 상주하므로(§24.5) pan/zoom 으로 선택이 뷰포트를 벗어나는 구간은 상시적이며, 이 항이 없으면 배치 3분할 3 단(사다리 배치)의 세로 clamp 비대칭이 "선택은 안 보이는데 메뉴만 뷰포트 상단에 붙어 잔존" 하는 인공물로 노출된다
8. **선택 드래그 진행 프레임이 아님**(핸들 grab 또는 long-press 유지 드래그 프레임 포함 — arm 이 살아 있는 구간 전체, §24.9) — release·취소로 복귀하면 그 프레임에 즉시 다시 표출된다(별도 상태 없음, 드래그 진행 신호를 그대로 재사용). 트리거 단위로는 2 항을 충족한다 — release 로 조작이 끝나면 그 자리에 메뉴가 선다. 귀결: 단어 선택 long-press 의 메뉴는 **손을 뗄 때** 선다([ADR-0114](../../Decisions/ADR-0114-텍스트선택핸들드래그확장모델과드래그중메뉴프레임게이트.md))

**코드 대응**: `app/src/main/java/com/starpiece/docunote/application/viewmodel/text/TextContextMenuRequest.kt:TextContextMenuRequest` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/text/TextContextMenuController.kt:applyOutcome` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:textContextMenu` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:selectedFragment` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/TextContextMenuActions.kt:resolveTextContextMenuActions` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/TextContextMenuActions.kt:isTextContextMenuActionEnabled` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/TextContextMenuActions.kt:resolveRenderedTextContextMenuRequest` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/TextContextMenuAction.kt:TextContextMenuAction` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/TextContextMenuAnchor.kt:textContextMenuAnchors` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/TextContextMenuAnchor.kt:TEXT_CONTEXT_MENU_ANCHOR_GAP_EMU` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/TextContextMenuAnchor.kt:TEXT_CONTEXT_MENU_HANDLE_CLEARANCE_DP` · `app/src/main/java/com/starpiece/docunote/presentation/layout/ScreenLengthConversions.kt:screenLengthToPageLocalEmu` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/components/TextContextMenu.kt:TextContextMenu` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/components/AnchoredContextMenuPopup.kt:AnchoredContextMenuPopup` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/components/AnchorPositionProvider.kt:AnchorPositionProvider` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:anyTextMenuRectIntersectsViewport` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:pageLocalEmuToScreenPx` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SystemTextClipboardHost.kt:cut` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SystemTextClipboardHost.kt:copy` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SystemTextClipboardHost.kt:paste` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SystemTextClipboardHost.kt:delete` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SystemTextClipboardHost.kt:canPaste` · `app/src/main/java/com/starpiece/docunote/presentation/util/ClipboardTextNormalizer.kt:normalizeClipboardLineBreaks` · `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:DeleteSelection` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/TextClipboardHost.kt:TextClipboardHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/TextClipboardHost.kt:LocalTextClipboardHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorContent`(`LocalTextClipboardHost` 를 읽어 잘라내기·복사·붙여넣기·삭제·활성 술어를 화면에 결선하는 지점) · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorCommandHub.kt:onTextContextMenuAction`(메뉴 항목 액션 hub — 전체 선택 arm) · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas`(1 · 2 · 3 · 8 항 게이트 — 8 항은 `selectionDragActive`) · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:TextContextMenuHost`(anchor 산출 · 4 · 5 · 7 항 게이트) · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:EditorInputLayer`(`onSelectionDragActiveChanged` 콜백 발화 지점)

### 24.5 소거 트리거 [계약]

| 트리거 | 처분 |
|---|---|
| **다음 dispatch** | §24.4 파생 규칙의 **재계산**으로 처분된다. selection 을 collapse 시키는 결과(글자 tap `MoveCursor` · 타이핑·붙여넣기 `InsertText` 의 성공)에서는 신호가 `null` 로 소멸하고, selection 을 **보존**하는 결과(툴바 서식 `ApplyTextFormat` · 스트로크 추가 `AddOverlay` 의 성공 · 무변동 종료 `NoOp`(`SelectWordAt`·`ExtendSelection` 의 미해상))에서는 `Selection` 신호가 그대로 **유지**된다 — 하이라이트가 남는 동안 메뉴도 남는다. `MoveCursor(Coordinate)` 의 미해상 `NoOp` 은 예외다 — 활성 selection 을 Document 순서 시작점으로 접는 결과라 신호가 `null` 로 소멸한다("여백 tap" 행 ②). `AddOverlay` 의 보존은 형식적이다 — 스트로크 경로는 down 시점에 이미 접혀 있다(아래 **잉크 스트로크 시작** 행). Undo / Redo 는 selection 을 `snapshot.cursor` 에서 collapsed 로 돌리므로(§10.3), 되돌리기 · 다시 실행이 메뉴를 다시 세우는 경로는 없다. collapsed 상태에서 `WordAbsentCaretPlaced` 가 아닌 결과가 오면 `Caret` 신호는 소멸한다 |
| **여백 tap** | 히트 성립 여부로 두 갈래다. **① 페이지 사각형 밖** — 입력 어댑터가 **조건 없이** `collapseSelectionIfActive()` 를 호출하고 IME 세션을 종료한다(`onTapOutsidePage` 통지 — §18.8). 세 형상을 아우른다: 페이지 히트 자체가 실패하는 **문서 주축 범위 밖**(페이지가 이어지는 축의 문서 양 끝 바깥 — 상하 배열은 첫 페이지 위 · 마지막 페이지 아래, 좌우 배열은 첫 페이지 왼쪽 · 마지막 페이지 오른쪽), 히트는 성립하나 그 페이지의 **교차축 사각형 밖**(교차축 양쪽 회색 전부 — 상하 배열은 좌 · 우 회색, 좌우 배열은 위 · 아래 회색, 여백 값 무관), 히트는 성립하나 이웃한 두 페이지 사이의 **페이지 간격**(간격 중간점 기준 가까운 페이지에 속한다 — 간격 안 지점은 그 페이지의 주축 사각형 밖, [Renderer Spec](../renderer/docunote-renderer-spec.md) §11.9.2 소속 띠). 단 선택 element 의 핸들 위 down 은 이 갈래가 아니다 — 핸들 판정이 먼저라(교차축 회색 · 페이지 간격 · 문서 밖 공통) 핸들 조작이 된다([Gesture Spec](../gesture/docunote-gesture-spec.md) §5.3 1단계). 그리기·지우기 도구의 첫 down 이 페이지 사각형 밖이면 그 down 도 이 갈래로 처분된다(시작 게이트 — 잉크·도형·지우기·올가미를 시작하지 않으며, 시작 정의역의 정본은 [Handwriting Spec](../handwriting/docunote-handwriting-spec.md) §4.3 · [Shape Spec](../shape/docunote-shape-spec.md) §4.4). 세 형상 모두 `MoveCursor` 를 dispatch 하지 않으므로 파생 재계산이 일어나지 않으며, 명시 호출이 없으면 선택과 메뉴가 그대로 남는다. 메뉴가 떠 있어도 이 tap 은 팝업에 소비되지 않고 **한 번에** 착지한다(§24.4 Popup 속성 계약). **② 히트 성립 + 텍스트 미해상(페이지 사각형 안)** — `hitTestText` 가 매핑을 돌려주지 않는 지점이다. 그 정의역은 적중 게이트 `contentArea ∪ (그 페이지 텍스트 extent ∩ page bounds)` 의 밖, 즉 **텍스트 extent 밖 여백**이다(게이트와 텍스트 extent 의 정의는 [LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md) §11.1 이 소유한다). 도달 형상 예시: 텍스트가 그려지지 않은 페이지 안 **상하 여백 띠**와 (여백이 0 보다 클 때) 페이지 안 **좌·우 여백 띠**다 — 페이지 밖 회색은 ① 갈래(세션 종료)로 먼저 갈린다. 퇴화 구성에서 여백까지 나와 그려진 강제 배치 글자(강제 1 줄 · 강제 1 문자)의 자리는 게이트 안이라 이 갈래가 아니다 — 그 위 tap 은 "본문 텍스트 위 tap" 행이며 캐럿이 그 글자에 놓인다. 어댑터는 `MoveCursor(Coordinate)` 를 dispatch 하고, 엔진이 활성 selection 을 Document 순서 시작점으로 접으며 cursor 도 그 지점으로 옮긴다 — **캐럿은 찍은 지점에 놓이지 않는다**. outcome 은 미해상 `NoOp` 이라 관측 채록은 유지된다. long-press 는 이 갈래가 아니다(§24.1 첫 행 — selection 보존) |
| **본문 텍스트 위 tap** | 그 tap 이 내는 `MoveCursor` 가 selection 을 collapse 시키고, 그 결과의 파생 재계산이 신호를 소멸시킨다("다음 dispatch" 행과 같은 경로다). 해상에 실패한 tap 의 처분은 "여백 tap" 행 ② 다 |
| **back** | `collapseSelectionIfActive()` 를 호출한다. back 은 텍스트 메뉴 신호 또는 선택 element 메뉴 신호가 있을 때만 소비되므로, 둘 다 없을 때의 기존 back 동작은 보존된다. 텍스트 메뉴에는 별도 dismiss API 가 없다 — 메뉴가 선택의 파생이므로 선택을 접는 것이 곧 메뉴를 닫는 것이다. 소프트 키보드가 떠 있으면 첫 back 은 시스템이 키보드 하강에 소비하고, 그 하강 에지(§18.8)가 세션 · 선택 · 메뉴를 한 번에 정리한다 — 이 행이 규정하는 back 소비는 키보드가 없는 상태의 back 이다. 편집형 필드가 focus 를 쥔 동안은 첫 back 이 그 필드의 키보드만 내리고(문서 세션은 이미 비활성이라 하강 에지는 무발화) 둘째 back 이 이 행이다 — 양보 중 보존된 선택 · 메뉴는 그때 접힌다. 모달 창(색상 팔레트 §18.9 · 수식 편집 패널 §35.7)이 떠 있으면 back 은 그 창이 먼저 받는다 — focus 를 갖는 창이라 back 이 편집 화면에 오지 않는다. 색상 팔레트 모달 창 안 색상 코드 칸의 소프트 키보드가 떠 있으면 첫 back 은 키보드만 내리고(창은 그대로 — 문서 세션은 창이 열릴 때 이미 비활성이라 하강 에지는 무발화), 다음 back 이 창을 닫으며(최근 사용 색 기록 — §29.3), 선택은 그 닫힘의 양보 해제가 접는다(아래 편집형 claim 해제 행). 창이 스포이드 카드를 띄운 동안의 back 은 창을 닫지 않고 색상 팔레트 팝업으로 한 단계 돌아가며(§18.9 스포이드 카드 — 창이 그대로라 양보와 선택도 그대로다), 그 다음 back 이 창을 닫는다. 그 뒤의 back 은 선택 · 메뉴가 이미 접혀 이 행이 소비하지 않고 편집 화면의 기존 back 동작으로 간다. 수식 편집 패널 창(§35.7)도 같은 창 골격이라 같다 — 첫 back 은 소스 칸 키보드만 내리고, 다음 back 이 패널을 닫으며, 선택은 그 닫힘의 양보 해제가 접는다. 이미지 배치 모드에서는 배치 취소 처리기가 이 행보다 먼저 back 을 받아 배치만 취소한다([UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §4.4) — 배치 모드 진입이 선택을 이미 접어 두므로(아래 이미지 배치 모드 진입 행) 두 처분이 함께 서지 않는다. 소프트 키보드가 떠 있는 동안 back 은 IME 가 먼저 받으므로(창의 back 콜백은 IME 콜백보다 먼저 등록되어 같은 우선순위에서 뒤에 선다), 앱 안의 back 처리(모달 창 · 이 행)는 어느 것도 키보드 하강보다 앞서 불리지 않는다. 가장자리 스와이프 back 도 같은 순서다 |
| **메뉴 항목 tap** | 액션 실행 후 **전체 선택을 제외한** 항목 종류를 가리지 않고 `collapseSelectionIfActive()` 를 호출한다 — 복사는 선택과 메뉴가 **함께** 소멸하고, 붙여넣기·잘라내기·삭제는 각자의 명령(`InsertText`/`DeleteSelection`)이 이미 selection 을 collapse 시키므로 멱등 호출이다. **전체 선택은 이 호출을 건너뛴다**(§24.8, 이 절 계약의 유일한 예외) — `SelectPageText` dispatch 가 동기 완주해(§11.6 `I-EE9`) 이 시점에 이미 비-collapsed selection 이 서 있고, 조건 없이 collapse 를 부르면 방금 세운 선택이 즉시 접히기 때문이다 |
| **툴바 탭 전환** | 탭 패널이 **실제 탭 전이**에서만 올리는 콜백(같은 탭 재-tap 은 미발화)을 화면이 받아 `collapseSelectionIfActive()` 를 호출한다. 탭 전환은 `InputMode` 를 바꾸지 않으므로 모드 전환 트리거가 덮지 못하는 축이다. 이 콜백은 탭 패널 공개 컴포저블의 **필수 파라미터**(기본값 없음)다 — §18.2 공개 파라미터 계약과 같은 이유(기본값을 두면 호출부의 배선 누락이 컴파일을 통과해 소거가 조용히 끊긴다) |
| **element 선택 전이** | 도형·이미지 선택이 성립하면 `collapseSelectionIfActive()` 를 호출한다 — 텍스트 메뉴 신호와 element 메뉴 신호가 동시에 non-null 로 지속하는 상태를 만들지 않는다 |
| **비-collapsed 텍스트 선택 성립** | 위 "element 선택 전이" 행의 **대칭**이다([ADR-0115](../../Decisions/ADR-0115-비collapsed텍스트선택성립시element선택대칭해제.md) — 상호 배제의 양방향화) — 텍스트 selection 이 collapsed 에서 비-collapsed 로 전이하면 element 선택을 해제한다. 이 행은 `collapseSelectionIfActive()` 를 거치지 않는다 — 텍스트 selection 자신은 유지된 채 element 쪽만 해제되는 역방향 벨트이며, 아래 단일 진입점 서술의 대상 밖이다 |
| **element 메뉴 신호 성립** | 선택 element 컨텍스트 메뉴 신호가 서면 `collapseSelectionIfActive()` 를 호출한다. 감지는 두 신호를 **함께** key 로 삼아 순서 무관이다 — element 가 이미 선택된 채 메뉴만 새로 열리는 경로(선택 전이 없음)를 덮는다. element 메뉴 표출 중 본문 long-press 는 이 트리거가 아니라 §24.1 의 라우팅 전제(해제 후 텍스트 처분)가 처분한다 — 해제가 메뉴 신호를 함께 지우므로 두 신호가 함께 서는 프레임이 생기지 않는다. 규칙의 무결성을 element 팝업의 밖 tap 자기 소거라는 부수 효과에 의존시키지 않는다 |
| **`InputMode` 전환** | 전환 **방향 불문** `collapseSelectionIfActive()` 를 호출한다. 실행층이 모드 무관이므로(§24.1) 비-`TextInput` 모드에서 만들어진 보이지 않는 선택이 `TextInput` 복귀 시 메뉴와 함께 나타나는 상태를 막기 위해 돌아올 때도 소거한다 |
| **이미지 배치 모드 진입** | 배치 모드가 켜지는 순간(대기 이미지가 없다가 생김) 화면이 element 선택을 해제하고 `collapseSelectionIfActive()` 를 호출한다 — 입력 모드가 `TextInput` 이 아니면 되돌리므로 `InputMode` 전환 행도 함께 발화할 수 있다. 배치 모드가 끝날 때(확정 · 취소)는 호출하지 않는다 — 확정 직후 선택된 새 이미지를 지우지 않는다([Image Spec](../image/docunote-image-spec.md) §12.3) |
| **외부 문서 설치** | `setDocument` 가 주입된 selection 으로 신호를 **재파생**한다 — 주입 selection 이 collapsed 면 신호는 `null` 이 되어 stale 신호가 새 문서로 넘어가지 않고, 비-collapsed 면 그 선택의 파생으로 메뉴가 선다(하이라이트도 같은 선택의 파생이므로 두 표시물이 어긋나지 않는다). §11.2 의 세 진입점 공통 위임 대상이다 |
| **잉크 스트로크 시작** (첫 pointer down) | 손글씨 갈래(S 펜 · 지우개 포인터 · finger-as-pen 손가락)의 첫 down 이 입력 어댑터의 손글씨 판정을 통과하는 즉시 `collapseSelectionIfActive()` 를 호출한다 — page 밖 down · 지우개 drag 시작을 포함하며 잉크 성립 여부와 무관하다(finger-as-pen 손가락의 판정이 나중에 tap · long-press 로 나도 이미 접혔다 — 그 tap · long-press 가 caret · 새 선택을 만든다). finger-as-pen 손가락이 텍스트 선택 핸들 · 선택된 element 위에 내려오면 손글씨 갈래가 아니라 접지 않는다([Gesture Spec](../gesture/docunote-gesture-spec.md) §17 직행) |
| **앱 전환** (`ON_PAUSE`) | 편집 화면 생명주기의 `ON_PAUSE` 에서 `collapseSelectionIfActive()` 를 호출한다. 복귀 시 텍스트 선택 · 메뉴는 없다. element 선택 · 변형 핸들 · element 메뉴는 유지된다. IME 세션도 함께 종료한다(§18.8) — 복귀 시 caret 도 소프트 키보드도 없다 |
| **소프트 키보드 하강** | 소프트 키보드가 표출에서 비표출로 넘어가는 시작 에지에서 세션 종료(§18.8)를 거쳐 `collapseSelectionIfActive()` 를 호출한다. 시스템 back 뿐 아니라 IME 자신의 내리기 버튼, focus 를 갖는 별도 window 의 표출(AppBar 드롭다운 · 저장 실패 메뉴 · 다이얼로그), 하드웨어 키보드 연결에 따른 시스템 회수가 모두 이 행에 귀속된다. 문서가 focus 를 쥔 상태에서 §18.9 의 IME 중립 표면은 하강을 만들지 않으므로 이 행의 도달 경로가 아니다 — 편집형 필드가 focus 를 쥔 동안의 용지 · 여백 앵커 열기가 만드는 하강은 §18.8 대로 멱등이다(세션은 이미 비활성이고, 선택은 그 앵커 열기가 해제하는 양보 신호의 편집형 claim 해제 행이 접는다). 양보 신호(§18.2)가 걸린 동안의 하강은 세션을 끝내되 이 행의 `collapseSelectionIfActive()` 를 호출하지 않는다 — 색상 팔레트 모달 창이 열리며 문서 키보드가 내려가는 하강이 그 경우이며, 선택은 양보 해제 때 편집형 claim 해제 행이 접는다(§18.8) |
| **편집형 claim 획득** | 편집형 입력 필드(여백 mm · 용지 사용자 정의 치수 · HOME 줄 간격)가 focus 를 얻거나 색상 팔레트 모달 창(§18.9) · 수식 편집 패널 창(§35.7)이 열려 양보 신호(§18.2)가 0 에서 올라서는 순간, 세션을 종료하되(§18.8) **선택을 접지 않는다** — 양보가 걸린 동안 선택과 메뉴는 유지되고 그 사이 서식 표면(색상 팔레트의 스와치 · 최근 행 · 커스텀 색 편집 팝업의 확정 · 스포이드 고르기 등)의 확정은 그 선택 범위에 적용된다(§11.1 `ApplyTextFormat` — 조작 1회 = 되돌리기 1항목). HOME 줄 간격 칸의 확정과 그 동안 고른 정렬 · 줄 간격 프리셋은 그 선택 범위의 문단들에 적용된다(§4.3.2 `ApplyParagraphFormat`). 필드가 focus 를 쥔 채 문서를 조작하면 조작이 선택을 바꾸기 전에 필드의 편집이 이 선택에 확정된다(§18.2 문서 조작 직전 확정). 모달 창이 열린 동안 메뉴는 dim 아래라 닿지 않는다. 필드 사이 이동은 재발화하지 않는다 |
| **편집형 claim 해제** | 양보 신호가 0 으로 돌아오는 순간(완료 · 용지 · 여백 앵커 열기 · 색상 팔레트 모달 창 닫힘 · 수식 편집 패널 창 닫힘 · 툴바 탭 전환 · 컴포지션 이탈) 세션이 비활성이면 `collapseSelectionIfActive()` 를 호출한다. 세션이 활성이면(문서 tap · long-press 가 조작 직전 확정(§18.2)으로 필드의 focus 를 놓고 같은 입력 처리 안에서 세션을 켜는 경우) 호출하지 않는다 — 재개 tap 은 그 명령이 접고 long-press 는 새 선택을 세운다(§18.3) |

`EditorViewModel.collapseSelectionIfActive()` 는 위 표의 **명시 소거 트리거(dispatch 0 경로) 전부**의 **단일 진입점**이다 — 여백 tap · back · 메뉴 항목 tap · 툴바 탭 전환 · element 선택 전이 · element 메뉴 신호 성립 · `InputMode` 전환 · 이미지 배치 모드 진입 · 잉크 스트로크 시작 · 앱 전환 · 소프트 키보드 하강 · 편집형 claim 해제가 모두 이 메서드를 거친다. 동작은 두 단계다: `Caret` 1 회성 신호를 닫고(`dismissCaret` — 현 신호가 `Caret` 일 때만 닫히므로 `Selection` 신호를 건드릴 수 없다), selection 이 비-collapsed 일 때만 `EditorCommand.CollapseSelection` 을 dispatch 한다. `Selection` 신호는 이 메서드가 직접 지우지 않는다 — 그 dispatch 결과의 파생 재계산(§24.4)으로 소멸한다. 표의 "다음 dispatch"·"본문 텍스트 위 tap"·"외부 문서 설치" 세 행과 "여백 tap" 행의 ②는 dispatch 결과의 파생 재계산으로 처분되므로, "비-collapsed 텍스트 선택 성립" 행은 텍스트 selection 을 건드리지 않는 별도 소유자(`ElementTransformController.deselect`)로 처분되므로, 이 메서드를 지나지 않는다. 팝업 자체 dismiss(메뉴 골격의 `onDismiss`)는 표출 표면의 자기 소거라 §24.4 표출 정책 소관이어서 이 열거 밖이며 — 텍스트 메뉴 호출부는 골격에 `dismissOnClickOutside = false` 를 전달하므로(§24.4 Popup 속성 계약) 실질 도달 경로도 아니다 — 그럼에도 화면의 dismiss hub 는 규칙 정합을 위해 같은 단일 진입점으로 결선돼 있고, 도달 불가 경로를 트리거로 승격하지 않으므로 위 표에는 행을 두지 않는다.

신호를 지우는 API 를 `Caret` 한정으로 좁히는 것이 규칙의 구조적 보증이다 — 비-collapsed selection 위에서 `Selection` 신호만 지우는 금지 상태가 공개 API 로는 **표현 불가능**해진다. selection 을 직접 대입하지 않고 명령을 경유하는 것은 §1.3 dispatch SSoT 를 지키기 위함이며, `CollapseSelection` 이 별도 명령으로 존재하는 이유가 여기에 있다(`MoveCursor(Coordinate)` 는 좌표를 요구하고 element tap 지점은 텍스트 히트가 아니다).

`CollapseSelection` 은 Document 를 변경하지 않는다 — 이미 collapsed 면 NoOp, 아니면 selection 을 **Document 순서 시작점**(`PageTextSelection.anchorPoint` — 전체 선택과 같은 기준점)으로 접고 cursor 도 그 지점으로 옮긴 뒤 Success. 미해상 끝점은 정렬 fallback(anchor 우선)을 따른다. 따라서 접기 전후 선택 인지 표시 페이지(§24.8)는 변하지 않는다. Undo 비기록·buffer 비대상은 §24.1 과 같다. `MoveCursor(Coordinate)` 의 미해상 갈래는 활성 selection 에 한해 이 착지 규약에 위임한다(착지 산식은 한 곳).

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:CollapseSelection` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/SelectionEditing.kt:collapseSelection` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/CursorNavigation.kt:moveCursor`(접힘 생산자 — 미해상 갈래) · `app/src/main/java/com/starpiece/docunote/domain/editor/ExecutionOutcomeReasons.kt:isMoveCursorCoordinateUnresolvable`(미해상 갈래 판별 술어) · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:collapseSelectionIfActive` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/text/TextContextMenuController.kt:dismissCaret` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:setDocument` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:EditorScreen`(집행 지점 — back 소비 `BackHandler(…)`) · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SelectionLifecyclePolicy.kt:SelectionLifecycleEffects`(element 선택 전이 `LaunchedEffect(selectedShapeId, selectedImageId)` · element 메뉴 신호 성립 `LaunchedEffect(elementMenuRequest, textMenuRequest)` · 모드 전환 `LaunchedEffect(inputMode)`) · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SelectionLifecyclePolicy.kt:onToolbarTabSelected`(툴바 탭 전환) · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorCommandHub.kt:onTextContextMenuAction`(메뉴 항목 액션 hub) · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorImeSession.kt:ImeSessionEffects`(소프트 키보드 하강 에지 관측 · 편집형 claim 해제 관측 · 앱 전환 `ON_PAUSE` 관측) · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:dispatchTapAtScreenPixel`(여백 tap) · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:runStrokePath` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:runShapePath`(그리기·지우기 시작 게이트 — 여백 tap ①) · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ToolbarPanel.kt:ToolbarPanel`(탭 전이 콜백 생산) · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:EditorInputLayer`(잉크 스트로크 시작 — 진입 라우팅의 손글씨 · 지우개 경로) · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/TextSelectionPauseCollapseEffect.kt:TextSelectionPauseCollapseEffect`(앱 전환) · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/UndoHistory.kt:undo` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/UndoHistory.kt:redo`(되돌리기 · 다시 실행 반환 selection) · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementTransformController.kt:deselect`(element 해제가 메뉴 신호를 함께 지우는 단일 소유자) · `app/src/main/java/com/starpiece/docunote/presentation/gesture/HitTarget.kt:TextWithElementSelected` · `app/src/main/java/com/starpiece/docunote/presentation/gesture/GestureAction.kt:ElementDeselect`(§24.1 라우팅 전제의 엔진 어휘) · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SelectionLifecyclePolicy.kt:SelectionLifecycleEffects`(비-collapsed 텍스트 선택 성립 — `LaunchedEffect(selectionCollapsed)`)

관련 ADR: [ADR-0097](../../Decisions/ADR-0097-선택소거착지의Document순서시작점규약.md)·[ADR-0100](../../Decisions/ADR-0100-미해상tap접기착지의추종마크제외와포인터배치정의역한정.md) — 미해상 tap 의 부수 접힘(§24.5 "여백 tap" ②)도 같은 착지 규약을 따른다(§17). "비-collapsed 텍스트 선택 성립" 행은 [ADR-0115](../../Decisions/ADR-0115-비collapsed텍스트선택성립시element선택대칭해제.md) 가 소유한다.

### 24.6 선택 상태의 입력 semantics [위임]

선택 상태의 입력 semantics 는 §4.1.4 · §4.2.4 · §24.7 이 소유한다.

### 24.7 IME buffer 불변식 (`I-EE7`) [계약]

**비-collapsed selection 이 살아 있는 동안 IME buffer 는 빈 값이다.**

이 불변식이 성립하지 않으면, 선택이 살아 있는 동안 buffer 에 남은 조합 텍스트 위에서 IME 가 다음 값을 보내면 `ImeTextDiff` 의 suffix-stripping diff 가 선택과 무관한 buffer 기준 편집으로 사상된다 — 삭제(`DeleteBackward` × N)는 첫 1건이 선택 대체 프롤로그(§4.1.4)로 선택을 지운 뒤 나머지가 선택 범위 밖 문자까지 지우고, 커서 앞 대체(`ReplaceTextBeforeCursor`)는 사전조건(선택 collapsed — §31) 위반으로 `NoOp` 이 되어 buffer 와 모델이 어긋난다. 어느 쪽이든 선택 대체 프롤로그가 다루는 명령 dispatch 범위 밖의 파괴다.

**보증 수단** — selection 을 만드는 모든 생산자와 메뉴/Ctrl 발 모델 변경이 각각 buffer 를 finalize·reset 한다.

| 생산자 | 보증 지점 |
|---|---|
| `SelectWordAt`(long-press, §24.1) | dispatch 직전 `onSelectionChanging`(편집형 칸 확정 — §18.2) → `onTextSelectionDispatching`(finalize) · 직후 `onTextSelectionDispatched`(reset) |
| `ExtendSelection`(Shift+방향키, §9.4·§23.5) | bare 키 경로의 composing commit guard(§9.3, finalize) + 처리 후 reset |
| 메뉴 항목 tap(잘라내기·붙여넣기·전체 선택·삭제, §24.4) | hub 소비 지점의 wrapper — 실행 직후 `resetBuffer()`(Copy 만 제외 — 복사는 문서를 바꾸지 않고 선택 생산자도 아니다) |
| 전체 선택(메뉴, §24.8) — 위 행에 더해 | wrapper 가 dispatch **직전에도** `finalizeComposingIfActive()` 를 호출한다 — 다른 메뉴 항목과 달리 방금 세운 선택을 접지 않으므로(§24.5 예외), 직전 확정으로 조합이 메뉴 표출 중 활성일 수 없음을 결선으로 보증한다(직후 reset 은 위 행과 동일하게 적용된다) |
| Ctrl+X/C/V(§9.4) | `runClipboardAction` — Copy 제외 직전 finalize·직후 reset |
| Ctrl+Z/Y/A(Undo/Redo/전체 선택, §9.4) | 직전 finalize · dispatch · 직후 reset(동형 3단) |
| 핸들 드래그(§24.9) | grab 시점에 이미 비-collapsed selection 이 전제다(buffer 는 그 selection 을 만든 생산자 행이 이미 비운 값) — grab·드래그 진행(`AlignSelectionFocus`·`ExtendSelection` dispatch) 어느 쪽도 추가 finalize·reset 을 두지 않는다 |
| `SelectTextUnitAt`(더블탭·트리플탭, §24.10) | `SelectWordAt` 과 같은 훅 — dispatch 직전 `onSelectionChanging`(편집형 칸 확정 — §18.2) → `onTextSelectionDispatching`(finalize) · 직후 `onTextSelectionDispatched`(reset) |

**귀결**: 빈 buffer 위에서 `ImeTextDiff` 가 낼 수 있는 diff 는 `InsertText`(순삽입) 또는 `NoChange` 뿐이다 — 제거를 동반한 사상(삭제 · 커서 앞 대체)이 애초에 성립하지 않는다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:executeActions` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorKeyRouting.kt:handleEditorPreviewKey` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeInputCoordinator.kt:resetBuffer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeInputCoordinator.kt:finalizeComposingIfActive` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorCommandHub.kt:onTextContextMenuAction`(메뉴 항목 wrapper — finalize/reset 결선 지점) · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:beginSelectionDrag`(핸들 드래그 grab) · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:dispatchSelectTextAtScreenPixel`(`SelectTextUnitAt` 두 훅)

### 24.8 전체 선택 — `SelectPageText` [계약]

`EditorCommand.SelectPageText`(무인자)는 **시각 페이지 단위**로 텍스트를 selection 으로 세운다 — 사용자가 인지하는 단위인 "종이 한 장" 을 조작 단위로 삼으며(ADR-0088), 흐름 경계 · 자동 분할 경계 · 격상 경계를 구별하지 않는다. 대상 범위는 두 갈래다(ADR-0136).

1. **걸친 장 전부**: selection 이 텍스트를 두 장 이상의 시각 페이지에 걸쳐 있으면(§22 "걸친 페이지") 첫 걸친 장의 텍스트 처음부터 마지막 걸친 장의 텍스트 끝까지다(`PageTextSelection.spannedRange`). 장마다의 범위 산식은 아래 범위 산식과 같고, 흐름이 달라도 이어진 한 범위다.
2. **한 장**: 그 밖(collapsed · 한 장 안의 선택 · 걸친 장이 0 인 흐름 경계만 덮은 선택)에는 선택 시작점(collapsed 면 커서)의 **표시 페이지**가 표시하는 텍스트 전체다(`PageTextSelection.rangeOf`).

어느 갈래도 PermanentPage 흐름 전체나 문서 전체를 잡지 않는다.

**걸침 판정** (`PageTextSelection.spannedRange`): Document 순서로 정렬한 selection 을 흐름 구간(§22)으로 나눈 뒤, 구간마다 그 owner 의 시각 페이지(owner 자신과 `ephemeralPageIds` 순의 자식)를 차례로 보며 구간 `[s, e)` 와 그 장의 범위(아래 범위 산식 — 끝점 정규형) `[ps, pe)` 가 owner-local `(문단, char)` 사전식으로 `s < pe ∧ ps < e` 이면 걸친 것으로 친다 — 새 정렬 산식은 없다. 귀결: 장 안의 문단 break 만 덮는 선택도 그 장에 걸치고, 장의 마지막 글자 뒤에서 시작하는 선택은 그 장에 걸치지 않으며, 흐름 경계만 덮은 선택은 어느 장에도 걸치지 않는다. 판정은 `LayoutEngine` 을 부르지 않는다 — 시각 페이지의 범위가 `Document` 의 `flowRange` 로 닫혀 있다.

**한 장 갈래의 대상 페이지 권위**: 선택 시작점 — collapsed 면 커서, 아니면 Document 순서로 정렬한 시작(`PageTextSelection.anchorPoint`). 그 지점의 표시 페이지는 편집 엔진 내부 합성 `SelectionEditing.resolveDisplayPageId` 가 산출한다(공개 인터페이스 멤버가 아니다 — §13.1) — 페이지 단위 명령(삭제 · LAYOUT · 새 페이지 삽입)은 이 지점이 아니라 사이드바 하이라이트 페이지를 대상으로 삼는다(§8.7.1, [ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) — 전체 선택은 텍스트 명령이라 커서 기준을 유지한다). **끝점이 아니라 시작점**을 쓰는 이유는 구조적이다 — 페이지 끝 경계에 놓인 위치는 후행 페이지로 귀속되므로, 끝점을 기준으로 삼으면 전체 선택 직후 "현재 페이지" 가 다음 장으로 바뀌어 아래 활성 술어가 문단 중간에서 끊기는 페이지에서 깨진다.

**범위 산식** (`PageTextSelection.rangeOf`):

- `PermanentPage`: `(0,0)` ~ 첫 자식 `EphemeralPage` 의 `flowRange` 시작 tuple(자식이 없으면 flow 끝 `(size,0)`) — 자식 chain 순서 = 흐름 순서(I-PP4 인접 결합)이므로 `ephemeralPageIds.first()` 가 첫 자식이다.
- `EphemeralPage`: 자기 `flowRange`. owner 는 `findParentPermanentPage`.
- **끝점 정규형**(용어는 §22): raw 끝 tuple 이 `(Q,0)` 이고 `Q` 가 시작 문단 index 보다 크면(문단 경계형 — flow 끝 sentinel `(size,0)` 도 이 규칙에 포섭된다) `(Q−1, len(Q−1))` 로 접어 **문단 break 를 범위 밖에 둔다**. 그 외(문단 내부형, 또는 빈 범위)는 그대로 두되 문단 길이로 clamp 한다. 귀결: 삭제·잘라내기 뒤 그 페이지에 빈 문단 1줄이 남고, 선택 위 타이핑 대체(§4.1.4)는 다음 문단과 합쳐지지 않는다 — MS Word 의 ¶ 관례와 같다.
- 정규화 후 시작 tuple ≥ 끝 tuple 이면(빈 페이지·빈 범위) `null`. 상한 밖 입력도 `null`.

**결과**: anchor = 시작, focus = 끝(정규형), cursor = focus(단어 선택·selection 확장과 같은 처분), `ExecutionOutcome.Success`. **NoOp 2갈래**(입력 보존): ① 범위 해상 실패(대상 범위에 선택할 텍스트 없음) ② 이미 전부 선택돼 있음(`PageTextSelection.isFullySelected`).

**활성 술어**: `EditorEngine.canSelectPageText(document, cursor, selection)` = 합성 범위가 존재하고(①의 여집합) 아직 전부 선택돼 있지 않음(②의 여집합) — 명령이 성공(NoOp 아님)할 조건과 정확히 같다. `SelectionEditing.resolveSelectAllRange`(= 걸친 장 범위, 없으면 한 장 범위 `resolvePageTextRange`)가 `selectPageText` 와 `canSelectPageText` 의 유일 합성 지점이라 술어·실행이 다른 곳에서 재조립되지 않는다.

**재입력은 고정점**: 걸친 장 전부가 이미 선택돼 있으면 다시 입력해도 NoOp ② 이고 메뉴 항목은 비활성으로 표시된다 — 문서 전체로 승격하지 않는다. 한 장 갈래의 결과는 한 장 안의 선택이라 다음 입력도 같은 장을 가리키므로 역시 고정점이다.

**Undo·buffer**: 명령 속성 `EditorCommand.traits()` 에서 `SelectPageText` 는 `recordsUndo = false` — Document 무변동이므로 push 0. `bufferable = false`. 선택 대체 프롤로그(§4.1.4)의 대상 4명령이 아니라 `replacement = null` 이다 — 프롤로그는 이 값만 보고 갈리므로 별도 배제 분기가 없다.

**한계**: 흐름 전체·문서 전체를 한 번에 잡는 단일 조작은 없다. 한 장 갈래에서 한 문단이 두 표시 페이지에 걸치면 페이지 끝에서 끊긴다 — `ExtendSelection`(§9.4·§23.5)으로 선택을 다음 장까지 걸친 뒤 다시 전체 선택하면 걸친 장 전부가 잡힌다. 선택이 장 끝에서 시작해 다음 장 한 장에만 걸치면(걸친 장 1장) 한 장 갈래이므로 선택 시작점이 표시되는 앞 장이 잡힌다. 여러 장을 전체 선택한 뒤의 페이지 삭제는 선택된 장 전부가 아니라 사이드바 하이라이트 페이지 한 장을 지운다(§8.7.1 — 선택과 무관하며, 확인 다이얼로그가 뜨는 갈래에서는 문면이 대상 번호를 밝힌다).

**진입**: Ctrl+A(§9.4) · 텍스트 컨텍스트 메뉴 "전체 선택"(§24.4).

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:SelectPageText` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/SelectionEditing.kt:selectPageText` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/SelectionEditing.kt:resolveSelectAllRange` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/SelectionEditing.kt:resolvePageTextRange` · `app/src/main/java/com/starpiece/docunote/domain/editor/PageTextSelection.kt:spannedRange` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/SelectionEditing.kt:resolveDisplayPageId` · `app/src/main/java/com/starpiece/docunote/domain/editor/EditorEngineImpl.kt:canSelectPageText` · `app/src/main/java/com/starpiece/docunote/domain/editor/EditorEngine.kt:canSelectPageText` · `app/src/main/java/com/starpiece/docunote/domain/editor/PageTextSelection.kt:anchorPoint` · `app/src/main/java/com/starpiece/docunote/domain/editor/PageTextSelection.kt:rangeOf` · `app/src/main/java/com/starpiece/docunote/domain/editor/PageTextSelection.kt:isFullySelected` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:canSelectPageText` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/TextContextMenuActions.kt:isTextContextMenuActionEnabled` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorKeyRouting.kt:resolveCtrlShortcut` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorKeyRouting.kt:handleEditorPreviewKey`

관련 ADR: [ADR-0088](../../Decisions/ADR-0088-전체선택범위의표시페이지단위한정.md) · [ADR-0136](../../Decisions/ADR-0136-전체선택의걸친시각페이지전구간확장.md)(걸친 장 갈래 · 재입력 고정점)(§17).

---

### 24.9 선택 핸들 드래그 확장 [계약]

비-collapsed 텍스트 selection 의 양 끝에는 조작 가능한 핸들이 무상태로 파생되고, 그 핸들을 잡아 끌면 글자 단위로 selection 이 확장·축소된다(ADR-0114).

**표시 대상과 기하**: 핸들은 selection 이 비-collapsed 이고 `InputMode.TextInput` 인 동안에만 그려진다 — 별도 표시/숨김 상태를 두지 않는 무상태 파생이다(§24.3 하이라이트와 같은 원칙). 시각 anchor 는 §24.3 이 hoist 하는 선택 fragment 목록의 첫 rect 좌하단(시작 핸들) / 마지막 rect 우하단(끝 핸들)이며, 같은 함수 하나(`selectionHandleAnchors`)가 두 anchor 와 grab 오프셋 기준점(각 rect 의 안쪽 x · 세로 중앙)을 함께 산출한다 — 시각 anchor 를 grab 기준으로 그대로 쓰면 hit 이 다음 줄로 붙는 오차가 생기므로 두 값을 분리한다. 화면 draw 경로와 hit 판정 경로는 이 산출 하나만을 공유하며, 이미 화면 좌표로 변환된 값에서 anchor 를 다시 유도하지 않는다.

핸들 크기는 화면 배율(zoom)과 무관하게 항상 같은 dp 로 보이고 잡힌다 — 시각 지름 25 dp, hit 판정 반경 24 dp(`SelectionHandleMetrics`). 두 값 모두 dp 가 SSoT 이며 pixel 환산은 소비자가 각자의 `Density` 로 수행한다. culling 으로 화면에서 사라진 페이지(끝 페이지 등)에 속한 핸들은 그 페이지 자체가 그려지지 않으므로 함께 미표시된다.

**hit 순서**: element 핸들 · 텍스트 선택 핸들 · 본문 사이의 hit 판정 순서와 최근접 · 동률 규칙(tap 횟수와 무관함 포함)은 [Gesture Spec](../gesture/docunote-gesture-spec.md) §5.3 이 규정한다. element 핸들 쪽의 hit 반경과 동률 규격은 §27 이 정한다.

**두 진입점**: 드래그는 핸들 직접 grab 과 long-press 유지 드래그 두 진입점에서 열리며, 각 진입점의 트리거 · 진입 조건과 arm 이 잡는 끝의 판정은 [Gesture Spec](../gesture/docunote-gesture-spec.md) §8.3 이 규정한다.

**명령 경로**: grab 프레임에 `EditorCommand.AlignSelectionFocus(edge)` 를 정확히 1 회 dispatch 해 잡은 끝을 focus 로 정렬하고, 이후 진행 프레임마다 `EditorCommand.ExtendSelection(Coordinate(target))` 을 반복 dispatch 한다. `target` 은 이번 프레임 포인터 위치에서 잡기 오프셋(§22 "잡기 오프셋")을 보상한 좌표를 page-local EMU 로 역변환한 값이다 — 이 보상이 없으면 grab 순간 손가락 아래 지점과 실제로 잡힌 문자 경계 사이의 오차만큼 selection 이 갑자기 튄다(무점프 보증). 오프셋 산식은 코드 대응의 `beginSelectionDrag`/`executeSelectionDragFrame` 두 지점이 공유하는 어댑터 한 파일 안 값 하나가 소유한다: `grabOffset = downPx − screenPx(focusRef(edge))`, `target = pointerPx − grabOffset`.

**교차 허용**: 끝 핸들을 시작점보다 앞으로 끌거나 시작 핸들을 끝점보다 뒤로 끌면 selection 이 뒤집혀 유지된다 — `ExtendSelection` 은 anchor 를 그대로 두고 focus 만 옮기므로 교차 자체에 특별한 처리가 없으며, 소비측(§24.2 등)은 언제나 문서 순서 정렬(§24.2 "정렬 helper 소유")로 읽는다. 통과하는 순간에도 선택·메뉴가 소멸하거나 화면이 튀지 않는다(§24.4 8 항 — 진행 프레임은 메뉴가 숨어 있을 뿐 선택 자체는 계속 유효하다).

**흐름 경계 무정지**: 핸들 드래그·long-press 유지 드래그가 내는 `ExtendSelection` 은 흐름(PermanentPage) 경계에서 focus 를 되돌리지 않는다(§6.3) — 새 페이지 삽입으로 생긴 경계든 격상으로 생긴 경계든 넘어 확장·축소·교차하며, 하이라이트·양 끝 핸들·release 뒤 메뉴가 전 구간을 기준으로 선다. 이 절은 별도 규칙을 두지 않는다.

**핸들 위 tap · long-press**: 텍스트 선택 핸들 위의 무이동 tap · long-press 와 핸들 위 다중 tap 의 판정은 [Gesture Spec](../gesture/docunote-gesture-spec.md) §8.4 · §10 이 규정한다.

**2-finger 승격 · 취소**: 드래그 진행 중 두 번째 손가락이 닿거나 취소가 들어올 때의 판정은 [Gesture Spec](../gesture/docunote-gesture-spec.md) §9.1 이 규정한다.

**외부 소거 관측**: 진행 프레임마다 두 신호를 검사해 하나라도 성립하면 그 자리에서 드래그를 접는다(검사는 dispatch **앞**) — ⓐ 직전 자기 dispatch 직후의 selection 값과 현재 값이 다르고(자기 산물이 아닌 변화) 현재가 collapsed(Ctrl+Z 등 외부 write), ⓑ IME 세션이 비활성(소프트 키보드 하강 등 — 값이 바뀌지 않는 세션 종료를 값 비교만으로는 못 잡는 구멍을 메운다). 어느 쪽이든 어댑터가 취소 이벤트를 엔진에 주입해 드래그를 끝낸다.

**IME 세션 무접촉**: 드래그 진행 프레임은 §9.5 의 두 탭 세션 활성화 훅을 호출하지 않는다 — 세션을 켜거나 끄지 않는다. 읽기는 위 외부 소거 관측에서만 허용된다. grab·release 프레임의 IME buffer 처리는 §24.7 이 규정한다.

**가장자리 자동 스크롤**: 드래그 진행 중 포인터가 뷰포트 가장자리에 다가가면 뷰포트가 자동으로 흐른다 — 산식·write 경로의 정본은 [renderer Spec](../renderer/docunote-renderer-spec.md) §22 이며, 본 절은 그 존재와 커서 추종과의 정의역 분리만 위임한다.

**Touch 전용**: 핸들 grab 에 닿는 포인터 종류의 판정은 [Gesture Spec](../gesture/docunote-gesture-spec.md) §11.1 이 규정한다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:AlignSelectionFocus` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/SelectionEditing.kt:alignSelectionFocus` · `app/src/main/java/com/starpiece/docunote/domain/editor/SelectionEdge.kt:SelectionEdge` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/SelectionHandleGeometry.kt:selectionHandleAnchors` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/SelectionHandleGeometry.kt:SelectionHandleMetrics` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/SelectionHandleLayer.kt:SelectionHandleLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:TextSelectionGestureSession` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:beginSelectionDrag` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:executeSelectionDragFrame` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:endSelectionDrag`

관련 ADR: [ADR-0114](../../Decisions/ADR-0114-텍스트선택핸들드래그확장모델과드래그중메뉴프레임게이트.md) · [ADR-0134](../../Decisions/ADR-0134-흐름횡단텍스트선택의개방과범위편집의흐름별구간처리.md)(흐름 경계 무정지) · [ADR-0116](../../Decisions/ADR-0116-더블탭트리플탭텍스트단위선택escalation과단일tap즉시배치재판정.md)(long-press 유지 드래그의 진입 조건) · [ADR-0117](../../Decisions/ADR-0117-텍스트선택드래그의뷰포트가장자리자동스크롤과커서추종정의역분리.md)(가장자리 자동 스크롤 위임)(§17).

### 24.10 더블탭·트리플탭 텍스트 단위 선택 [계약]

같은 지점을 짧은 간격 안에 두 번·세 번 두드리면 각각 문장 · 문단 단위로 selection 이 성립한다 — 단어(long-press)보다 한 단계씩 넓은 단위로 escalation 한다(ADR-0116).

**tap 사슬**: 이 down 이 직전 tap 을 잇는지 — 시간 창 · 거리 · 누적 상한과 사슬을 잇는 gesture 종료 — 의 판정은 [Gesture Spec](../gesture/docunote-gesture-spec.md) §10 이 규정한다.

**단일 tap 즉시 배치, 둘째 tap 부터 재판정**: 매 tap 은 사슬 판정과 무관하게 즉시 `MoveCursor` 로 caret 을 배치한다(§9.5 의 즉시성 그대로) — 탭 횟수가 오르는 것은 그 **다음** 판정에만 영향을 준다. tapCount ≥ 2 인 down/up 에서만 `SelectTextUnitAt` 이 dispatch 되어 그 tap 이 사후적으로 문장/문단 선택으로 **격상**된다. 즉시성 전제(§9.5·ADR-0105)는 유지되며, 단일 tap 지연 대안의 기각 근거는 [ADR-0116](../../Decisions/ADR-0116-더블탭트리플탭텍스트단위선택escalation과단일tap즉시배치재판정.md) 이 소유한다. 예외 하나 — 지점 아래 글자가 수식인 손가락 tap 은 caret 을 놓지 않고 그 수식의 편집 패널을 연다(§35.7). 페이지 사각형 밖(페이지 간격 · 교차축 회색) tap 은 지점이 페이지 변으로 접혀 변에 닿은 수식을 짚더라도 이 예외가 아니다 — 수식 질의보다 사각형 밖 판정이 먼저라 §24.5 "여백 tap" ① 처분이다. 그 tap 은 세션을 켜지 않고 사슬도 남기지 않는다([ADR-0290](../../Decisions/ADR-0290-수식box안손가락tap은caret을놓지않고그수식의편집패널을연다.md)).

**단위 사상**: `count == 2` → 문장(`TextSelectionUnit.Sentence`), `count ≥ 3` → 문단(`TextSelectionUnit.Paragraph`). `count == 1`(단일 tap)은 이 사상의 대상이 아니다.

**글자 위 판정 공유**: `SelectTextUnitAt` 은 §24.1 의 `isPointOnGlyphAt` 게이트를 단어와 똑같이 통과한다(ADR-0116) — 글자 box 밖(줄 끝 여백·빈 문단·wrap 줄 끝 등)이면 문장·문단도 성립하지 않고 caret 만 그 지점에 배치된다. 별도의 "여백에서도 문단 성립" 완화는 두지 않는다.

**문장 trim 규칙**: `BreakIterator.getSentenceInstance` 원시 세그먼트에서 후행 공백만 trim 한 범위다 — 귀속(어느 문장에 속하는가)은 trim **전** 원시 세그먼트 경계로 판정하므로, 문장 사이 공백 위의 지점은 그 공백을 후행으로 둔 **앞 문장**에 귀속된다. trim 결과가 빈 범위(공백만으로 이뤄진 세그먼트)면 문장 부재로 처분한다(`null` — caret 배치 갈래). 약어 뒤(`Dr.` 등) 오분절은 JDK `BreakIterator` 위임의 채록된 대가로 수용한다(ADR-0073 확장).

**문단 범위**: `BreakIterator` 를 쓰지 않고 문단 plain text 전체 `[0, len)` 다 — 문단 break 자체는 범위 밖이다(§24.8 "끝점 정규형"과 같은 관례).

**핸들 위 다중 tap = 단위 선택(Up 판정)**: 텍스트 선택 핸들 위 다중 tap 이 단위 선택으로 가는지 핸들 드래그(§24.9)로 가는지의 판정은 [Gesture Spec](../gesture/docunote-gesture-spec.md) §10 이 규정한다.

**미발생 다중 tap 은 단일 tap 과 같은 처분**: hit null 이거나 페이지 사각형 밖이면 `SelectTextUnitAt` 이 dispatch 되지 않고, 그 낙하는 §24.5 "여백 tap" 행과 동일(`collapseSelectionIfActive()` + 페이지 밖 IME 세션 종료 통지)하게 처분된다. 이 낙하가 tap 사슬을 잇는지의 판정은 [Gesture Spec](../gesture/docunote-gesture-spec.md) §10 이 규정한다.

**사슬 첫 tap 의 해석 문서**: 다중 tap 의 위치는 tap 사슬 첫 tap 이 해석한 문서(§24.1 "해석 기준 문서")로 해석한다 — tap 사슬은 tap 마다 해석 문서를 이어 싣고, 사슬을 이은 down 의 다중 tap 실행 갈래가 그 문서를 쓴다. 첫 tap 이 편집형 칸을 확정하면 두 tap 사이에 화면이 확정 뒤 문서로 바뀌지만, 둘째 · 셋째 tap 이 겨눈 글자는 첫 tap 때 본 글자다. 사슬을 잇지 않은 down 은 그 시점 화면 문서를 잡는다.

**훅 재사용**: `SelectTextUnitAt` 의 dispatch 는 `SelectWordAt`(long-press)과 **같은 훅**을 쓴다 — dispatch 직전 `onSelectionChanging`(편집형 칸 확정 — §18.2) 과 `onTextSelectionDispatching`(finalize), 직후 `onTextSelectionDispatched`(reset). 세션 활성화는 §18.8 이 규정하는 대로 tap1(선행 단일 tap 의 즉시 배치)에서 이미 성립해 있다 — 더블탭·트리플탭 자체가 별도로 세션을 여닫지 않는다.

**Undo·buffer**: 명령 속성 `EditorCommand.traits()` 에서 `SelectTextUnitAt` 은 `SelectWordAt`·`SelectPageText` 와 같은 갈래(`recordsUndo = false` · `bufferable = false`)다 — Document 무변동, Undo 비기록.

**한 흐름 안 범위**: 문장·문단 범위 모두 단일 문단 안이므로 단위 선택은 언제나 한 흐름 안에서 성립한다 — 흐름 횡단 selection(§6.3)은 그 뒤의 확장으로만 생긴다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:SelectTextUnitAt` · `app/src/main/java/com/starpiece/docunote/domain/editor/EditorResult.kt:TextUnitSelected` · `app/src/main/java/com/starpiece/docunote/domain/editor/EditorResult.kt:TextUnitAbsentCaretPlaced` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/SelectionEditing.kt:selectTextUnit` · `app/src/main/java/com/starpiece/docunote/domain/editor/TextBoundaryResolver.kt:sentenceRangeAt` · `app/src/main/java/com/starpiece/docunote/domain/editor/TextBoundaryResolver.kt:paragraphRange` · `app/src/main/java/com/starpiece/docunote/domain/editor/TextSelectionUnit.kt:TextSelectionUnit` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:textMultiTapUnit` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:dispatchSelectTextAtScreenPixel`

관련 ADR: [ADR-0116](../../Decisions/ADR-0116-더블탭트리플탭텍스트단위선택escalation과단일tap즉시배치재판정.md) · [ADR-0273](../../Decisions/ADR-0273-칸확정뒤텍스트좌표조작은화면에그려진확정전레이아웃으로위치를해석한다.md)(사슬 첫 tap 의 해석 문서) · [ADR-0073](../../Decisions/ADR-0073-단어경계산식의플랫폼BreakIterator위임재등재.md)(문장 경계 산식이 확장하는 원 결정)(§17).

---

## 25. IME 배치 경계와 앱 버퍼 정합 [계약]

Editor 의 IME 어댑터(`ImeInputCoordinator`)가 소유하는 buffer(`TextFieldValue`)는 IME 로 가는 통로이지 문서 모델 자체가 아니다. 본 절은 그 통로가 IME 의 배치 경계와 어긋나는 두 방향의 문제 — ① IME 가 이미 보낸 배치를 앱이 볼 수 없어 자기 변이가 배치와 충돌하는 문제, ② buffer 가 자기 dispatch 밖에서 바뀐 모델을 보지 못해 편집 구간을 잘못 사상하는 문제 — 를 어댑터 안에서 닫는 방어 계약을 규정한다. 두 방어는 직교한다 — 에코(§25.2)는 빈 버퍼 기준 순수 삽입이라 건전성 조건이 vacuous 이고, 건전성 위반(§25.3)은 에코가 아닌 텍스트 상이에서만 발생한다.

### 25.1 IME 배치 경계 기제 [계약]

Android 의 IME 는 여러 편집 명령을 `beginBatchEdit` … `endBatchEdit` 로 묶어 배치가 닫힐 때 한꺼번에 편집 화면으로 flush 한다. 조합 중 Enter 를 누르면 일부 IME(HoneyBoard 형)는 `begin → finishComposingText(배치 대기) → sendKeyEvent(Enter, 배치를 우회해 메인 루퍼에 재게시) → end(flush)` 를 발행하며, 관측 조건에서는 재게시된 키 메시지가 flush 보다 먼저 처리된다. 앱은 이 배치 진행 여부를 질의하는 공개 API 를 갖지 않는다 — **앱은 경계를 볼 수 없다.**

편집 명령(Enter 를 포함한 navigation/control 키 전체, §9.3) 은 이 경계와 무관하게 자신의 처리를 완주한다. `finalizeComposingIfActive` 가 조합을 확정하고 `EditorCommand` 가 dispatch 되어 커서가 새 위치로 옮겨진 뒤 `resetBuffer` 가 buffer 를 비운다 — 이 셋은 키 처리 안에서 동기 완주하며(그 가운데 dispatch 의 결과 반영 완주는 §11.6 `I-EE9`) IME 배치의 flush 시점과 독립이다. 그 결과 IME 가 뒤늦게 flush 하는 값(finish 가 배치에 대기시켰던 조합 텍스트 전량)이 이미 비워진 buffer 에 "새 입력" 처럼 도착할 수 있다.

**판별자**: 어떤 값 도착이 "배치 잔존물" 인지 "진짜 새 입력" 인지는, 그 값이 도착하기 직전의 buffer 대입이 **직전 조합을 text 보존 상태로 닫았는가** 하나로 판별한다(§25.2). 호출자를 열거하지 않는 이유는 배치 경계의 실제 발현 순서(키가 flush 를 앞서는지, flush 가 키를 앞서는지)가 IME·기기·타이밍에 따라 갈리기 때문이다 — 판별자를 순서 독립 불변식으로 두면 양쪽 순서 모두 같은 규칙으로 흡수된다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorKeyRouting.kt:resolveBareKeyRoute`

### 25.2 기대 에코 억제 규약 (`I-EE4`) [계약]

> **I-EE4**: `ImeInputCoordinator` 는 **기대 에코 토큰**(`expectedEcho: String?`)을 보유한다. 토큰은 buffer 를 비우는 두 지점에서 각각 다른 원천으로 무장된다 — `resetBuffer` 는 **직전 buffer 대입이 text 를 보존한 채 조합을 닫았을 때**(무장 전제 — 아래) 그 닫힌 텍스트로, `resyncBufferToModel` 은 조합이 닫혔는지와 무관하게 **자신이 비우는 buffer 의 text 가 비어 있지 않을 때** 그 텍스트로 무장한다. 어느 쪽으로 무장했든 토큰은 다음 `updateBuffer` 호출에서 무효화된다. 토큰이 살아 있는 동안 도착한 IME 값이 `oldValue.text.isEmpty() ∧ newValue.composition == null ∧ newValue.text == expectedEcho` 를 만족하면(`isExpectedEcho`), 그 값은 **dispatch 없이 · buffer 대입 없이 · `notifyComposing` 통지 없이** 흡수된다. 흡수 횟수에 제한은 없다 — 토큰이 무효화되기 전까지 도착하는 모든 에코가 흡수 대상이다.

**무장 전제**는 "이번 키 처리에서 앱이 `finalizeComposingIfActive()` 를 호출했다" 가 아니라 **"직전 buffer 대입이 text 를 보존한 채 조합을 닫았다"** 이다 — 그 대입의 주체가 앱의 프로그래밍적 finalize 든, IME 자신이 발행한 finish 가 `onImeValueChange` 로 올라와 통상 경로로 처리된 것이든 같다. 판정·기록의 소유자는 buffer 쓰기의 단일 지점 `updateBuffer` 하나다 — 그 대입이 `old.composition != null ∧ new.composition == null ∧ new.text == old.text ∧ new.text ≠ ""` 를 만족하면(비어 있지 않은 text 보존 close) staging(`closedComposingText`)을 세우고, 그 밖의 모든 대입에서는 staging 을 지운다. `resetBuffer` 는 buffer 를 비우기 **직전**의 staging 값을 캡처해 자기 대입(빈 값 — text 를 바꾸므로 close 가 아니다) 뒤에 토큰으로 승격시킨다.

이 전제가 좁았다면(무장을 "앱 finalize" 단독으로 뒀다면) 조합이 두 번 닫히는 경로(IME 의 finish flush 가 키보다 먼저 도착해 먼저 닫고, 뒤이은 앱 finalize 는 이미 닫힌 조합에 no-op)에서 무장이 서지 않아 뒤이은 두 번째 flush 가 빈 buffer 위에 순수 삽입으로 사상돼 문장 중복이 재발한다. 전제를 넓혀도, IME 발 finish 가 아닌 **buffer 를 바꾸는** 프로그래밍적 대입(tap 에 의한 buffer 초기화 등)은 close 가 아니므로 무장되지 않는다 — 그 경로의 재시작은 규약 밖이다.

`resyncBufferToModel` 의 무장은 이 staging 을 경유하지 않는다 — 재동기는 조합이 닫혔는지와 무관하게(거부 처분·tail 정합) 일어나므로 무장 전제를 요구하면 무장이 서지 않는 경로가 남는다. 대신 자신이 비우는 buffer 의 비어 있지 않은 text 자체를 원천으로 삼는다. 이 두 번째 원천이 없으면 재동기와 recomposition 사이 창에서 flush 된 배치 잔존물이 빈 buffer 기준 순수 삽입으로 사상돼 §25.1 이 기술한 것과 같은 부류의 stale 삽입이 재발한다.

**적용 범위**: 이 규약은 Enter 전용이 아니다. `finalizeComposingIfActive` 를 거쳐 `resetBuffer` 로 착지하는 모든 호출자(§9.3 의 방향키 4종·Backspace·Delete·Enter·NumPadEnter 8키 및 bare Home/End, Ctrl+Z/Ctrl+Y — §10)에 호출자 열거가 아닌 불변식으로서 동일하게 적용된다.

**원리적 경계**: 이 규약이 식별하는 것은 **동일 텍스트 에코**뿐이다. 배치 flush 값이 기대 텍스트와 한 글자라도 다르면 그 값은 새 입력으로 취급되어 흡수되지 않는다 — 억제는 "방금 앱이 닫은 것과 완전히 같은 값의 뒤늦은 재도착" 이라는 좁은 사례만 겨냥한다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeInputCoordinator.kt:updateBuffer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeInputCoordinator.kt:resetBuffer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeInputCoordinator.kt:resyncBufferToModel` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeBufferGuards.kt:isExpectedEcho`

### 25.3 버퍼↔모델 정합 (`I-EE5`) [계약]

> **I-EE5**: `ImeInputCoordinator.onImeValueChange` 는 도착한 값을 곧바로 사상하지 않는다 — 사용 시점에 동기로 읽은 모델 관측(`observeModel()`)과 직전 기록해 둔 기대 상태를 대조해 `assessImeMappingHealth` 가 건전 판정(`null`)을 돌려줄 때만 dispatch 한다. 위반(비-null 사유)이면 dispatch 0 · buffer 는 빈 값으로 재동기한다.

**관측 공급자**: 생성자 인자 `observeModel: () -> ImeModelObservation` 이 사용 시점마다 `EditorViewModel` 의 `cursor`/`documentVersion` StateFlow 값과 `CursorPrecedingText.textBefore`(도메인 순수 함수 — 커서 소유 문단 안에서만, 문단 경계를 넘지 않는 창 조회)의 결과를 묶어 반환한다. 능동 관측 효과(`LaunchedEffect`/`snapshotFlow`)는 두지 않는다 — `EditorViewModel.dispatch` 가 suspend 지점 없이 `Main.immediate` 에서 동기 완주하므로(§11.6 `I-EE9`), dispatch 직후 시점에 관측하면 그 결과가 이미 반영돼 있다.

**기대 상태와 재기준선**: `ImeModelExpectation(cursor, documentVersion)` 은 세 지점에서 다시 잡힌다 — ① `resetBuffer`/`resyncBufferToModel` 말미(빈 값 대입 직후 관측), ② `onImeValueChange` 의 dispatch 루프 말미(자기 dispatch 반영 직후 관측) — 이 갈래는 사상 명령이 0 건인 항등 값에서도 지나가므로 재기준선은 그때도 갱신된다, ③ `applyFormatToComposition` 의 조합 구간 서식 적용 dispatch 직후(§31 I-EE12 — 직전 기대 상태가 관측과 같을 때만 dispatch 하므로, 이 재기준선이 전진시키는 것은 자기 dispatch 의 문서 세대뿐이다. buffer 는 쓰지 않는다). 기대 상태와 관측의 대조식은 `isExpectationStale` 하나로, 건전성 술어 ④ 와 ③ 의 판정이 함께 쓴다. 하드웨어 키 경로(Handle)의 dispatch 는 coordinator 를 지나지 않으므로 ① 이 그 경로의 유일한 재기준선 지점이다.

**건전성 술어** (`assessImeMappingHealth` — ①~⑤ 는 규칙 식별자이고, 실제 평가 순서는 ①②⑤③④ 다. 순수 삽입은 ② 직후 ⑤ 로 조기 건전 판정되어 ③④ 에 도달하지 않는다): ① 항등(제거·삽입 모두 없음)이면 건전. ② 편집 구간의 공통 접미 길이가 0 이 아니면(`suffixLength != 0`) 버퍼 중간 편집 — `MID_BUFFER_EDIT` 로 거부(삭제·삽입·치환 어느 축이든 버퍼 끝이 아닌 편집은 커서 위치 사상이 불건전하다는 한 조건으로 덮는다). ③ 제거가 있을 때만: 관측 창이 술어 자신의 상한(64자, `IME_PRECEDING_TEXT_WINDOW`) 미만이거나 제거 길이가 그 상한을 넘으면 `WINDOW_EXCEEDED`, 커서 직전 텍스트가 미해상(`null`)이면 `CURSOR_UNRESOLVED`. ④ 기대 상태와 관측이 (커서 또는 문서 세대 표식에서) 불일치하고 **제거가 동반**되면 `OUT_OF_BAND_REMOVAL`(ADR-0085 — 문서 세대 표식은 텍스트 무관 변경에도 전진하므로 불일치 단독은 거부 사유가 아니다). 이때 커서 불일치는 `Cursor.samePositionAs` 기준이다 — 논리 위치만 비교하는 `affinity` 무감 판정이라(§3.1) 같은 자리에서 `affinity` 만 바뀐 것은 불일치로 세지 않는다. 기대 상태가 아직 없으면(재기준선 부재) 이 불일치 검사는 면제된다. 불일치가 없거나 면제되면 제거된 문자열이 관측한 커서 직전 텍스트의 접미와 일치하는지 대조해 불일치면 `PRECEDING_TEXT_MISMATCH`. 이 접미 대조는 fail-closed 최후 항이다 — buffer 와 모델 tail 이 동기인 한 접미 불일치는 성립하지 않고, 밖에서 바뀐 모델은 문서 세대 표식이 모든 모델 변이에서 단조 전진하므로 ④ 전단이 먼저 걸러낸다. 그래서 이 사유의 거부가 어댑터 층에서 성립하는 경로는 buffer 가 stale 로 남는 국면(아래 "밖에서 바뀐 모델 위의 처분")뿐이며, 규칙 자체의 오라클은 순수 판정층이 소유한다. ⑤ 순수 삽입(제거 없음)은 기대 상태 일치 여부와 무관하게 건전 — 모델 커서가 착지의 진실이며 삽입은 기존 문자를 지우지 못한다.

**밖에서 바뀐 모델 위의 처분**(ADR-0085): 기대 불일치가 있는 상태에서 **제거**가 오면 거부 + 재동기 — 사용자는 그 1타를 잃지만 모델은 손상되지 않는다. 기대 불일치가 있는 상태에서 **순수 삽입**은 dispatch 되어 모델 커서에 착지한다 — 단 그 dispatch 도 재기준선을 다시 잡으므로, 불일치 신호는 그 1건으로 소비되고 buffer 는 관측되지 않은 stale 텍스트를 유지한 채 남을 수 있다. 그 뒤의 잔여 방어는 규칙 ④ 후단(접미 내용 일치 단독)이며, 실제 손상 지점(삽입분을 넘는 제거)에서는 여전히 거부된다.

**버퍼↔모델 tail 정합 재동기**: 자기 dispatch 뒤 모델 커서 직전 텍스트가 버퍼(창 정규화 — 버퍼의 마지막 `IME_PRECEDING_TEXT_WINDOW` 자만 대조)로 끝나지 않으면(`requiresResync`) buffer 는 빈 값으로 재동기한다. 빈 버퍼는 항등이므로 어느 갈래에도 걸리지 않고 재동기를 생략한다. 그 밖에 관측 창이 상한 미만이거나 커서가 미해상이면 접미 대조에 이르지 않고 fail-closed 로 재동기한다 — 상한의 집행자는 술어 자신이며(건전성 술어 ③ 과 동일 규율) 호출자가 같은 상수로 창을 조회했다는 무검증 합의에 기대지 않는다. 개행 분리·paste·문단 병합·같은 문단 안 조합 강등을 원인 열거 없이 한 규칙으로 덮는다. 수용 잔여는 둘이다 — ① 삽입 텍스트의 접미가 버퍼와 우연히 일치하는 다중 문단 변경에서는 재동기가 생략된다(§24.7 IME buffer 불변식이 선택 생산자 경로를 막아 폭이 좁다). ② 버퍼의 마지막 창 길이만 대조하므로 그보다 앞쪽에서만 어긋난 stale 은 이 술어가 잡지 못한다 — 그 구간의 제거는 건전성 술어 ③④(`WINDOW_EXCEEDED`·`PRECEDING_TEXT_MISMATCH`)가 거부한다.

**유실 대가**: 위반 처분은 항상 "값 1건 거부 + buffer 재동기" 이며, 그 뒤 IME 는 빈 buffer 로 재시작한다(§25.5). 사용자가 잃는 것은 거부된 값 1건(통상 자모 1타)뿐이며 데이터 손상은 없다. 재동기가 발화하지 않는 정합 갈래(위 접미 성립)에서는 조합 세션이 유지된다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeBufferGuards.kt:assessImeMappingHealth` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeBufferGuards.kt:requiresResync` · `app/src/main/java/com/starpiece/docunote/domain/editor/CursorPrecedingText.kt:textBefore`

관련 ADR: [ADR-0092](../../Decisions/ADR-0092-재동기트리거의버퍼모델tail정합정밀화.md)(§17).

### 25.4 IME 통로 필드의 EditorInfo 계약 [계약]

invisible `BasicTextField`(§9.1)는 `keyboardOptions`/`keyboardActions`/`imeAction`/`singleLine` 을 지정하지 않는다 — 기본값(`KeyboardType` 미지정에 따른 `MULTI_LINE` 입력 유형, `ImeAction.None` 에 따른 `NO_ENTER_ACTION` 플래그, action 값 `ACTION_UNSPECIFIED`)을 그대로 유지하며 액션 채널(`keyboardActions`)은 결선하지 않는다. Enter 처리는 §9.3/§9.4/§25.1 이 규정하는 키 이벤트·텍스트 채널 경로로만 이뤄지고, `ImeAction` 기반 액션 콜백 경로는 존재하지 않는다. `readOnly` 는 IME 세션 활성 축(§18.8)에 결선되어 세션 전이마다 값이 바뀐다 — 이 네 인자 미지정 계약과 아래 `EditorInfo` 계약은 세션이 **활성인 동안**의 값을 규정하며, `readOnly` 자체의 전이 여부와는 무관하게 불변이다.

**계약의 집행**: 이 계약은 두 층으로 봉인된다 — 층 1 은 소스 게이트로 `BasicTextField` 호출부에 위 네 인자가 지정되지 않은 상태를 고정하고, 층 2 는 계기 테스트가 실제 `EditorInfo` 를 읽어 입력 유형·`NO_ENTER_ACTION` 플래그·action 값 3 종을 단언한다. 어느 한 층만으로는 "지정하지 않았다" 와 "지정했지만 우연히 같은 비트가 나왔다" 를 구분하지 못한다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:EditorScreen`

### 25.5 앱 발 IME 재시작과 known limitation (`I-EE6`) [계약]

> **I-EE6**: `ImeInputCoordinator` 가 IME 발 값 이외에 buffer 에 가하는 프로그래밍적 쓰기는 두 종류뿐이다 — {text 보존 · composition 만 null 화(finalize), 빈 값(reset/resync)}. 그 밖의 쓰기 경로는 없다.

Compose 의 `BasicTextField` 는 recomposition 시점에 자신의 `EditingBuffer` 와 최신 buffer 값을 비교해, **text 가 다르거나, selection 이 같고 composition 이 다르면** IME 세션을 재시작한다(`restartInput` — Compose 1.7.3 의 텍스트 입력 서비스 TextInputServiceAndroid · LegacyPlatformTextInputServiceAdapter 가 상태를 갱신할 때의 조건). 그래서 비어 있지 않던 buffer 를 비울 때(reset/resync)뿐 아니라 text 를 보존한 채 composition 만 null 로 하는 finalize 도 통상 국면에서 재시작을 부른다(§9.3). 이 재시작은 앱이 의도적으로 요청한 것이 아니라 I-EE6 의 두 쓰기 종류 중 하나가 만드는 **부수효과**다.

**known limitation (B-1)**: 재시작이 진행되는 창의 IME 입력은 플랫폼이 무음으로 폐기한다 — 앱이 관측할 수도, 사용자에게 알릴 수도 없다. 이 창은 §25.2 가 buffer 를 비우는 모든 지점(조합 중 guard 키 8종·bare Home/End·Ctrl+Z/Y·Undo/Redo 뒤 재동기·tail 정합 재동기)에서 원리적으로 열릴 수 있다 — Enter 전용이 아니다. §25.2 의 억제로 buffer 가 빈 채 유지되는 형상은 이 무장 집합 전건에서 같기 때문이다.

**수용 근거**: 재시작 자체를 피하려면 buffer 를 결코 비우지도 프로그래밍적으로 확정하지도 않아야 하는데, 그러면 §25.3 의 재동기와 §9.5 의 tap reset, §9.3 의 조합 확정 가드가 성립하지 않는다. 이 결함은 플랫폼 제약(앱에 배치 경계 질의 API 가 없다, §25.1)이 만드는 구조적 하한이며, 방어의 목표는 재시작 창을 없애는 것이 아니라 그 창에서 데이터가 손상되지 않도록 하는 것이다 — coordinator 의 프로그래밍적 쓰기가 I-EE6 두 종류로 닫혀 있는 한(억제 시 쓰기 0), 재시작이 늘어나도 손상 위험은 늘지 않는다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeInputCoordinator.kt:updateBuffer`

### 25.6 모듈 용어 [위임]

본 절이 쓰는 용어(기대 에코 · IME 배치 경계 · 재동기 · 건전성 술어 · 앱 발 재시작)의 정의는 §22 모듈 용어 표로 통합한다. 본 절은 그 정의를 인용만 한다.

---

## 26. 페이지 설정의 승계 · 용지 선택 표면 · 페이지 패널 [계약]

`PageSettings`(실효 치수 `pageSize` + `margins`)는 PermanentPage 단위 값이며, 한 문서 안에서 페이지마다 다를 수 있다. 본 절은 그 값이 새 페이지 삽입에서 어떻게 승계되는지, LAYOUT 탭이 그 값을 어떤 표면으로 편집하는지, 페이지 패널이 무엇을 표시하지 않는지를 규정한다. 페이지마다 다른 설정이 화면·매체에서 어떻게 배치되는지(Editor 화면의 주축 누적 · 문서 최대 교차축 길이 중심축 정렬 — 상하 배열이면 세로 누적 · 최대 폭 중심축 가로 정렬 — 과 초기 맞춤 기준)는 [Renderer Spec](../renderer/docunote-renderer-spec.md) §21 이 소유한다.

### 26.1 새 페이지 삽입의 설정 승계 [계약]

새 페이지 삽입(§8.1)은 anchor 의 owner PermanentPage 의 `pageSettings` 를 그대로 승계한다 (§8.1.1 의사코드 `newPageSettings = anchorOwner.pageSettings`). 승계 이후 두 페이지의 설정은 독립이며 한쪽의 변경이 다른 쪽으로 전파되지 않는다 — §8.6 의 `ApplyPageSettings` 는 대상 PermanentPage 하나만 갱신한다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/engine/PageStructureEditing.kt:insertNewPageAfter`

### 26.2 나누기 · 합치기의 설정 처분 [위임]

폐지 — 페이지 나누기 · 합치기가 없다(§8.4 · §8.5). 절 번호는 비워 둔다.

### 26.3 방향 컨트롤 — 전치의 표면 [계약]

방향(세로 / 가로)은 `PageSettings` 의 필드가 아니라 실효 치수의 대소에서 파생된다 ([Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §3.10). LAYOUT 탭의 방향 세그먼트는 그 파생값을 선택 상태로 표시하고, 전환은 **실효 치수의 전치**를 발행한다 — "가로" 는 현재 치수가 wide 가 아닐 때, "세로" 는 wide 일 때 각각 전치한 `pageSize` 를 `PageSettings.withPageSize` 단일 관문([Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §3.10)으로 넘긴다. 이미 그 방향인 세그먼트를 눌러도 전치는 항등이므로 치수는 바뀌지 않는다 — 발행 값이 현재 설정과 같으면 §8.6 의 호출자 무변동 차단에 걸려 dispatch 되지 않는다. 다만 이 재클릭도 발행 경로여서 여백 접기 (§26.4) 를 지나므로, 본문 하한 밖 여백을 가진 페이지에서는 치수가 아니라 여백이 바뀐 값이 발행된다.

방향 세그먼트는 **용지 표시가 프리셋일 때만 존재한다**. 정사각을 포함한 비프리셋 임의 치수에서는 세그먼트가 렌더되지 않고, 방향은 폭 · 높이 두 필드가 직접 표현한다 (두 값을 맞바꾸는 것이 방향 반전이다).

프리셋 적용은 현재 방향을 유지한다 — 가로 상태에서 A5 를 고르면 카탈로그 치수를 전치한 7,560,000 × 5,328,000 EMU 가 들어간다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt:LayoutTab` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt:applyPagePreset` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:applyPageSettingsToCurrentPage`

### 26.4 임의 치수 입력과 여백 본문 하한 — 사용자 정의 용지 [계약]

용지 드롭다운은 사용자 정의를 포함한 항목 전부를 노출한다. 사용자 정의가 표시 중이면 방향 세그먼트 대신 **폭 · 높이 mm 2 필드**가 표출되며, 이 필드는 사용자 정의 여백의 mm 필드와 같은 컴포저블 · 같은 편집 규약을 쓴다 (입력은 정수 mm · 표시는 저장값 실값 · 입력 필터 · 완료 액션은 focus 해제 · 같은 탭의 용지 · 여백 드롭다운 열기도 그 필드가 focus 를 쥔 동안에는 focus 해제, §18.9).

- **commit 트리거는 blur 단독**이다. 표시 텍스트가 커밋된 값의 표시 문자열과 같으면 (무편집 blur · 마운트 시점의 focus 보고) 아무것도 발행하지 않는다. 이 규약은 폭 · 높이 2 필드와 사용자 정의 여백의 4 면 mm 필드에 같이 적용된다. blur 의 원인(완료 액션 · 다른 곳 tap · 같은 탭의 용지 · 여백 드롭다운 열기 · 문서 조작 직전 확정 — §18.2)은 가리지 않으며, 문서 조작(tap · long-press · element · 획 시작)으로 벗어나면 조작이 대상 페이지 · 선택을 바꾸기 전에 확정된다 — 입력값을 잃지 않는다. 드롭다운 열기가 그 원인에 드는 근거는 [ADR-0113](../../Decisions/ADR-0113-편집형필드focus중앵커열기확정과색상코드필드유효값즉시확정.md) 이 소유하고, 문서 조작 직전 확정의 근거는 [ADR-0271](../../Decisions/ADR-0271-편집형칸편집중문서조작이탈은조작이커서를옮기기전에칸의편집을확정한다.md) 이 소유한다.
- **치수 변경은 단일 관문을 지난다** — 새 `pageSize` 와 그 치수 기준으로 clamp 된 `margins` 가 함께 산출되므로 여백이 페이지를 넘는 인스턴스가 만들어지지 않고 (여백 불변식 `I-P2` — [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §5.2), 여백 mm 필드의 상한도 다음 렌더에서 새 치수 기준으로 재계산된다.
- **명시 선택의 수명은 일회성이다** — 사용자 정의를 고른 의도는 **같은 페이지에서 다음 `pageSize` 변화까지만** 유효하다. 값이 커밋되거나 (되돌리기 · 프리셋 적용으로 치수가 바뀌어도 같다) LAYOUT 의 대상 페이지(사이드바 하이라이트 페이지의 소유 PermanentPage, §8.6.4)가 다른 페이지로 전환되면 표시는 파생 판정으로 돌아간다. 스크롤 · 페이지 점프로 하이라이트가 다른 흐름의 장으로 넘어가는 순간이 이 전환이며(커서 · 선택의 이동은 전환이 아니다), 여백 프리셋 명시 의도도 같은 순간 새 대상 페이지의 값으로 다시 판정된다. 여백 프리셋의 명시 의도가 값 일치와 무관하게 지속되는 것과 다른 수명이며, 두 채널이 갈리는 근거는 §17 의 ADR 행이 소유한다.
- **파생 복귀**: 입력 값이 프리셋 치수와 일치하면 (전치도 일치로 본다) 앵커는 그 프리셋 라벨로 돌아가고 2 필드는 닫히며 방향 세그먼트가 복귀한다. 편집 도중의 중간 상태가 우연히 일치해도 같다 — 이어서 고치려면 사용자 정의를 한 번 더 고른다.
- **프리셋 선택은 임의 치수를 덮는다** — 정사각을 포함한 현재 치수가 카탈로그 치수로 대체된다. 복구 경로는 사용자 정의 재선택 + 2 필드 재입력이며, 사용자 정의가 목록에 있으므로 드롭다운을 여는 빈도 자체는 늘어난다.
- **프리셋 라벨은 이름만이고 카탈로그 치수는 항목 부제다** — 앵커와 항목 첫 줄은 `"A4"` · `"A5"` · `"B5"` · `"Letter"` · `"Legal"` · `"사용자 정의"` 이고, 용지 항목의 둘째 줄이 카탈로그 치수를 `"210 x 297 mm"` 형태(정수 mm 반올림 — Letter 는 `"216 x 279 mm"`, Legal 은 `"216 x 356 mm"`)로 말한다. 사용자 정의 항목에는 부제가 없다. 부제의 치수는 실효 치수가 아니라 카탈로그 치수다 — 실효 297 × 210 mm 인 페이지도 A4 항목의 부제는 "210 x 297 mm" 이며, 실효 방향은 세그먼트의 선택 상태가 말한다. 앵커 문면의 표시 보장 범위: 프리셋 5 종은 기기 글꼴 배율 2.0 까지 앵커 폭 안에 들고, `"사용자 정의"` 는 배율 2.0 한 칸만 예산을 근소하게 넘어 보장 밖이다(글꼴 advance 폭 예산 모델 기준).
- **입력 범위 `[100 mm, 1,500 mm]` 는 UI 입력 범위이고 로드 경로는 강제하지 않는다** — 범위 밖 치수를 가진 문서는 정규화 없이 그대로 열려 사용자 정의 + 실치수로 표시되고, 그 필드를 실제로 편집하는 순간에만 범위로 clamp 된다(경계값은 항등, 경계 밖 값은 가까운 경계로 접힌다). 정사각을 포함한 임의 형상은 범위 안에서 자유롭다. 하한 100 mm 는 **가장 넓은 기본 여백 프리셋을 사방에 적용해도 본문 하한(가로 · 세로 20 mm)이 접힘 없이 남는 최소 치수**다 — 여백 프리셋 카탈로그 전수의 축별 양면 합 최댓값에 본문 하한을 더한 값 이상이라는 성질로 규정하며, 카탈로그 수치 자체는 규범에 두지 않는다. 따라서 화면 입력 범위 안의 용지에서는 여백 프리셋 항목이 라벨값 그대로 적용되고, 프리셋 접힘은 범위 밖 치수를 가진 로드 문서에서만 남는다(§26.8). 상한 1,500 mm 는 ISO 216 기준 B0 의 긴 변(1,414 mm)을 품고 2A0(1,682 mm)은 품지 않는 위치다. 두 수치의 근거는 §17 의 ADR 행이 소유한다.
- **여백은 본문을 가로 · 세로 각각 20 mm 이상 남기도록 접힌다** — 페이지 설정 UI 가 발행하는 모든 값 (용지 프리셋 · 폭 · 높이 2 필드 · 방향 전치 · 여백 프리셋 · 여백 4 면) 이 이 조건을 만족한다. 편집한 면이 먼저 흡수하고 (반대 면은 움직이지 않는다), 그래도 넘는 축은 양면을 같은 값으로 접는다. 여백 mm 필드에 직접 입력하는 값에는 절대 상한 100 mm 가 함께 걸린다 — 편집한 면에만 적용되며, 로드 값이나 프리셋 · 치수 변경이 정규화를 거쳐 발행하는 값에는 이 상한이 개입하지 않는다. 치수가 20 mm 에 못 미치는 축 (로드로만 도달) 에서는 그 축 여백이 0 으로 수렴하며, 치수는 여백 편집으로 바뀌지 않는다. **이 보장은 UI 발행 경계의 것이다** — 모델과 로드 경로는 여백 합 < 치수 (`I-P2`) 만 요구하므로 범위 밖 치수 · 본문 20 mm 미만인 문서도 그대로 열려 실치수 · 실여백으로 표시되고, 그 값을 편집하는 순간에만 접힌다. 편집 없는 focus 이탈은 commit 트리거 규약대로 아무것도 발행하지 않아 접기도 일어나지 않는 반면, **이미 선택된 방향 세그먼트를 다시 누르는 조작은 값이 같더라도 발행 경로**여서 이 접기가 적용된다 (§26.3).
- **단위 표기는 섹션 라벨이 진다** — 용지 크기 · 여백 두 섹션의 라벨이 `"용지 크기 (mm)"` · `"여백 (mm)"` 로 단위를 말하고, mm 필드 자체는 접미사 · 후행 슬롯을 갖지 않는다(필드 라벨은 `"폭"` · `"높이"` · `"상단"` · `"하단"` · `"좌측"` · `"우측"`). 라벨은 섹션 단위라 프리셋이 표시 중이어서 그 섹션에 mm 필드가 없을 때도 "(mm)" 는 남는다. 필드 문면의 표시 보장 범위: 화면 입력으로 도달하는 표시 전건(4 자 이하 — 예 `"100"` · `"1500"`)과 비정수 저장값의 4 자 표시(예 `"12.7"`)는 기기 글꼴 배율 2.0 까지, 로드 값으로만 도달하는 5 ~ 6 자 표시(예 `"4166.7"`)는 배율 1.3 까지 필드 폭 안에 든다(글꼴 advance 폭 예산 모델 기준).
- **입력은 정수 mm, 표시는 저장값 실값이다** — 입력 필터는 정수 문자열(빈 문자열 포함)만 받으므로 화면 입력으로 도달하는 값은 정수 mm 뿐이고, 저장값이 비정수인 필드(범위 밖 로드 문서의 실치수 · 비정수 카탈로그값을 가진 여백 프리셋 · 본문 하한 접힘값)는 소수 1 자리로 실값을 그대로 보인다 — 표시를 위해 값을 반올림하지 않으며, 편집 없는 focus 이탈은 소수 표시값을 건드리지 않는다. 소수 표시값을 편집하면 첫 편집에서 소수부가 떨어져(소수점 앞 정수부만 남는다) 정수 입력으로 이어지고, 정수 표시값에 소수점을 넣는 편집은 거부되어 필드가 그대로다. 소프트 키보드에는 정수 입력 힌트를 준다.
- **붙여넣기는 되돌아가지 않는다** — mm 필드의 텍스트는 붙여넣기(하드웨어 Ctrl+V · 텍스트 메뉴) · 잘라내기 · 필드 되돌리기 · IME 입력이 함께 편집하는 한 상태다. 그래서 붙여넣은 직후 IME 의 편집 명령(조합 확정 등)이 와도 붙여넣기 전 텍스트로 되돌아가지 않고, 이어지는 확정은 붙여넣은 값을 확정한다. 붙여넣은 문자열도 같은 입력 필터를 지나 위 정수 입력 규칙(소수 표시값에서 벗어나는 첫 편집의 절사 포함)을 그대로 따르므로, 숫자가 아닌 문자열은 통째로 거부된다. 결정 근거는 [ADR-0197](../../Decisions/ADR-0197-레거시텍스트필드의상태기반예방전환과붙여넣기되울림종결.md) 가 소유한다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt:LayoutTab` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt:PageSizeDropdown` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt:PageSizeInputFields` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt:MmTextField` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt:withContentFloor` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt:MIN_CONTENT_EXTENT_EMU` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt:MIN_PAGE_DIMENSION_EMU` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt:MAX_PAGE_DIMENSION_EMU` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt:clampPageDimensionEmu` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt:dimensionLabel` · `app/src/main/java/com/starpiece/docunote/domain/layout/model/PageSizePreset.kt:PageSizePreset` · `app/src/main/java/com/starpiece/docunote/domain/document/model/PageSettings.kt:withPageSize` · `app/src/main/java/com/starpiece/docunote/domain/document/model/PageSettings.kt:clampedTo` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ToolbarPanel.kt:ToolbarPanel`

### 26.5 페이지 밖으로 나간 element [계약]

용지 크기·방향 변경으로 새 치수 밖에 놓이게 되는 **도형·이미지**는 같은 명령 안에서 페이지 안으로 평행 이동한다(§30.5) — 되돌리면(Undo 1회) 용지와 위치가 함께 돌아온다. 용지를 드롭다운에서 다시 골라 되돌리면 위치는 돌아오지 않는다.

**손글씨**는 좌표가 보정되지 않는다 — 손글씨는 페이지 밖으로 이어 그리는 것이 허용된 element 이고, 획을 옮기면 필기한 자리의 의미가 사라진다. 페이지 밖에 놓인 손글씨 부분은 잘려 보이지 않으며, 치수를 되돌리면 다시 보인다.

페이지 밖에 놓인 도형·이미지(기존 문서를 열었을 때 — 로드는 보정하지 않는다)의 본체도 잘려 보이지 않고, **이미 선택된 element 가 아니면** 조작으로 닿을 수 없다(페이지 사각형 밖의 down 은 element 첫 선택을 일으키지 않는다). 이미 선택된 element 는 선택 테두리와 핸들이 페이지 밖에서도 그려지며, 그 안쪽은 본체가 보이지 않아도 핸들·본체 모두 잡힌다 — 단 **문서 주축 범위 밖**(상하 배열은 첫 페이지 위 · 마지막 페이지 아래, 좌우 배열은 첫 페이지 왼쪽 · 마지막 페이지 오른쪽)에서는 핸들만 잡히고 본체는 잡히지 않는다(본체 재-grab 은 페이지 hit 뒤라 문서 주축 범위 안에서만 판정한다 — [Gesture Spec](../gesture/docunote-gesture-spec.md) §5.3). 상하 배열에서 첫 페이지 윗변에 붙은 element 의 회전 핸들(윗변 위 40dp)도 이렇게 잡힌다. 그 element 는 모델에 그대로 남는다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/document/model/PageElement.kt:translatedIntoPage` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:resolveHit` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:isTapOutsidePageRect` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementTransformController.kt:containsBody`

관련 ADR: [ADR-0163](../../Decisions/ADR-0163-용지변경시도형이미지페이지안밀어넣기와손글씨로드무보정.md) · [ADR-0122](../../Decisions/ADR-0122-선택element의pageagnostic조작도달성과첫선택의페이지사각형한정.md) · [ADR-0172](../../Decisions/ADR-0172-문서위아래밖포인터의연속좌표와선택핸들도달성.md)(문서 밖 핸들만 · 본체 제외)(§17).

### 26.6 페이지 패널의 표시 한계 [계약]

Editor 좌측 페이지 패널은 페이지별 용지 · 방향을 반영하지 않는다 — 전 항목이 같은 고정 비율 상자이며, 페이지마다 다른 치수를 쓰는 문서에서도 패널 항목의 형상은 서로 같다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/ThumbnailItem.kt:ThumbnailItem`

### 26.7 퇴화 구성의 위임 [위임]

콘텐츠 높이가 첫 줄 높이보다 작은 퇴화 구성의 레이아웃 거동(강제 1 줄 배치와 그 페이지 수 귀결)은 [LayoutEngine Spec §3.4](../layout-engine/docunote-layout-engine-spec.md) 가 소유한다. 페이지 설정 UI 는 이 구성을 상류에서 차단하지 않는다 — 용지 치수와 여백 두 축은 §26.4 가 좁히지만 (치수 하한 100 mm · 본문 가로 · 세로 20 mm), **폰트 크기 축** (본문 20 mm 에 첫 줄이 들어가지 못하는 줄 높이 — 폰트 크기 프리셋 중 48 pt · 72 pt) 과 **로드 경로** (범위 밖 치수 · 본문 20 mm 미만인 문서, 구세대 전치 정규화) 로 여전히 도달한다.

### 26.8 프리셋 항목의 적용값 예고 [계약]

용지 드롭다운과 여백 드롭다운의 항목은 **지금 이 항목을 고르면 실제로 발행될 여백이 항목이 약속한 값과 달라질 때만** 셋째 줄로 그 값을 예고한다. 항목이 약속하는 값이 두 드롭다운에서 다르므로 고지 사건도 다르다.

- **용지 항목**은 치수만 약속하므로 고지 사건은 "현재 여백이 줄어든다" 다 — 그 프리셋을 적용한 뒤 §26.4 의 본문 하한으로 접힌 여백이 **현재 여백**과 다를 때 표출한다(예: 300 × 300 mm + 사방 100 mm 에서 A4 항목은 좌우가 95 mm 로 접히므로 고지가 붙고, A5 항목은 상하 95 · 좌우 64 mm 두 축이 붙는다).
- **여백 항목**은 여백값 자체를 약속하므로 고지 사건은 "라벨과 다른 값이 적용된다" 다 — 그 프리셋을 적용한 뒤 접힌 여백이 **카탈로그 4 면**과 다를 때 표출한다. 화면 입력 범위 안의 용지에서는 발생하지 않으며(§26.4 하한의 고정점 성질), 범위 밖 치수를 가진 로드 문서에서만 도달한다(예: 80 × 80 mm 여백 0 에서 보통 항목은 상하 · 좌우 30 mm 로 접히므로 고지가 붙고, 좁게 항목은 접히지 않아 붙지 않는다).
- **사용자 정의 항목**은 값 공간에 대응점이 없어 어느 드롭다운에서도 고지가 없다.
- **예고값은 발행값이다** — 예고 술어는 항목 클릭이 발행하는 합성(프리셋 적용 → 본문 하한 접기, §26.4 의 단일 발행 관문과 같은 호출)을 그대로 평가하며 예고 전용 산식을 두지 않는다. 따라서 항목을 고른 뒤 여백 필드에 나타나는 값은 고지가 말한 값과 같다.
- **문면**은 접힌 축만, 상하 → 좌우 순으로 말한다 — 한 축이면 `"이 용지에선 상하 30mm"` / `"이 용지에선 좌우 30mm"`, 두 축이 같은 값이면 `"이 용지에선 상하·좌우 30mm"`, 다르면 `"이 용지에선 상하 30·좌우 25mm"` (값 자리는 실제 접힌 값). 접기는 축별 양면을 같은 값으로 접으므로 축당 값은 하나이며, 값 표기는 mm 필드와 같은 규약(정수는 정수, 아니면 소수 1 자리)이다. 값이 세 자리이거나 소수를 포함하고 두 축이 다른 조합에서는 문면이 항목 폭을 넘어 **항목 안에서 줄바꿈된다** — 잘리지 않는다.
- **표출 위치와 표시 형태**: 항목 첫 줄(이름) · 둘째 줄(용지는 카탈로그 치수 부제, 여백은 카탈로그 여백 설명) 아래 셋째 줄이며, 둘째 줄과 같은 보조 스타일이다. 기본 구성(A4 + 보통)에서는 두 드롭다운 모두 고지가 없다. 고지 줄은 프리셋 이름을 접미로 하는 테스트 태그로 식별한다 — 고지 문자열은 프리셋 간에 같을 수 있어 텍스트 단독 식별이 불안정하다.
- 고지는 **지금 상태 기준의 예고**다 — 같은 프리셋이 문서마다 다른 고지를 달 수 있고, 현재 페이지 설정이 바뀌면 문면도 바뀐다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt:presetClampNotice` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt:pagePresetMarginPreview` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt:marginPresetPreview` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt:PageSizeDropdown` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt:MarginPresetDropdown` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt:LayoutTabTestTags` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt:applyPagePreset` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt:applyMarginPreset` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt:withContentFloor` · `app/src/main/java/com/starpiece/docunote/domain/document/model/PageSettings.kt:clampedTo` · `app/src/main/java/com/starpiece/docunote/domain/layout/model/MarginPreset.kt:MarginPreset`

---

## 27. element 선택 chrome 의 화면 상수 규격 [계약]

선택된 도형·이미지 위에 그려지는 편집 표면(선택 chrome)과 그 판정 반경, 선택 element 컨텍스트 메뉴의 세로 gap 은 전부 **화면 dp** 규격이다 — 화면 배율(zoom)이 몇이든 화면에서 같은 크기로 보이고 같은 면적으로 잡힌다. 텍스트 선택 핸들이 §24.9 에서 쓰는 규약(dp 가 SSoT · 겹침은 최근접)을 element 축으로 확장한 것이며, 두 계열의 dp 상수는 값이 같아도 서로 독립이다. 올가미 경로 · 묶음 경계 점선은 선 두께만 이 표의 선택 bounding box 테두리 두께를 쓰고, 점선 간격은 자기 규격(§38.7)이다.

### 27.1 dp 규격과 세 소비자 [계약]

| 대상 | dp | 성격 |
|---|---|---|
| 핸들 원 path 반지름 | 8 | 그려지는 길이 (원 중심 ~ 테두리 중심선) |
| 핸들 원 테두리 두께 | 2 | 그려지는 길이 (path 를 가운데 두고 안팎 절반씩) |
| 핸들 원 시각 바깥 반지름 | 9 (= 8 + 2 ÷ 2) | 파생 — 원 **바깥**을 비우는 산식 전용 |
| 선택 bounding box 테두리 두께 | 1.5 | 그려지는 길이 |
| crop 미리보기 외곽선 두께 | 1.5 | 그려지는 길이 |
| crop 마크 길이 | 16 | 그려지는 길이 (꼭짓점 L 자의 팔) |
| crop 변 중점 막대 길이 | 28 | 그려지는 길이 — crop 마크 뒤 원의 지름(원 반지름의 두 배에서 파생 — 원 반지름을 바꾸면 따라간다) |
| crop 마크 두께 | 3 | 그려지는 길이 |
| crop 마크 뒤 원 반지름 | 14 | 그려지는 길이 — 흰 반투명 원(alpha 0.6 — 색은 렌더러 crop 미리보기 색 상수) |
| 핸들 hit 판정 반경 | 24 | 판정 길이 (지름 48 dp = 최소 터치 타깃) |
| 회전 핸들 오프셋 | 40 | 좌표 (bounding box 상단 중앙에서 위로) |
| 메뉴 상단 gap | 53 (= 40 + 9 + 4) | 좌표 |
| 메뉴 하단 gap | 13 (= 9 + 4) | 좌표 |

이 표가 규격의 **단일 원천**이며, 세 소비자가 여기서 갈라진다 — ① 렌더(핸들·테두리·crop 마크를 그린다) ② hit 판정(어느 핸들을 잡았는지 고른다) ③ 메뉴 배치(컨텍스트 메뉴 anchor 를 물린다). 소비자가 자기 상수를 따로 두지 않으므로 "보이는 자리 ≠ 잡히는 자리" 가 성립할 수 없다. 메뉴 gap 두 값은 다른 행에서 합성되며(오프셋 · **시각 바깥** 반지름 · 순수 여백 4 dp), 그 합성식의 보유처도 이 원천 하나다 — 소비자·테스트는 합성 결과를 값으로만 쓰고 산식을 재구성하지 않는다.

텍스트 선택 핸들(§24.9)의 hit 반경 24 dp 와 값이 같지만 **별개 상수**다. 같은 값인 근거는 외부 가이드라인(최소 터치 타깃)이지 코드가 소유한 지식이 아니며, 물방울 핸들 한 쌍과 한 element 위 최대 9 개 원은 서로 다른 UI 객체다 — 한쪽만 조정해도 다른 쪽이 조용히 따라 움직이지 않는다. 메뉴 여백 4 dp 와 텍스트 메뉴의 핸들 여유 여백도 같은 이유로 독립이다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/ElementHandleMetrics.kt:ElementHandleMetrics`

### 27.2 환산 두 갈래 [계약]

dp 는 소비 시점에 두 갈래로 환산되며, 어느 쪽도 배율을 인자로 더 받지 않는 형태로 소비자에게 전달된다.

| 갈래 | 대상 | 산식 | 결과 |
|---|---|---|---|
| 그려지는 길이 | 핸들 반지름 · 두 테두리 두께 · crop 마크 4 값(꼭짓점 팔 길이 · 변 막대 길이 · 두께 · 뒤 원 반지름) · crop 외곽선 | `dp → 화면 px(소비자 Density) ÷ 표시 배율` (`screenLengthToContentPx`) | content px |
| 좌표 · 판정 길이 | hit 반경 · 회전 핸들 오프셋 · 메뉴 상·하 gap | `dp → 화면 px(소비자 Density) ÷ 표시 배율 → page-local EMU` (`screenLengthToPageLocalEmu`) | page-local EMU |

첫 갈래의 결과가 content px 인 이유는 chrome 이 viewport 변환(zoom/pan) **안쪽** 레이어에서 그려지기 때문이다 — 미리 배율로 나눠 두면 상위 변환이 다시 곱해 화면에서 상쇄된다. 두 갈래는 한 파일의 함수 둘이고 둘째 갈래는 첫 갈래의 결과를 EMU 로 바꾼다 — 화면 길이 환산 권위는 이 두 함수뿐이며, 둘째 갈래는 텍스트 메뉴 하단 여유(§24.4)와 공유한다([Overview](../../Overview.md) §5.2). 길이 환산이므로 viewport offset·transformOrigin 항은 개입하지 않는다.

배율은 **draw 시점에** 읽는다 — 레이어가 배율을 Composable 인자로 직접 읽으면 zoom 프레임마다 recomposition 이 발생하므로, read 지점을 lambda 로 draw scope 까지 미룬다. hit 축은 입력 어댑터가 down 프레임의 배율로 같은 환산을 수행해 domain 판정 함수에 EMU 로 주입한다 — domain 은 dp·Density·배율을 모르고 EMU 만 안다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/ElementHandleMetrics.kt:elementHandleChrome` · `:elementCropChrome` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ElementChrome.kt:ResolvedHandleChrome` · `:ResolvedCropChrome` · `app/src/main/java/com/starpiece/docunote/presentation/layout/ScreenLengthConversions.kt:screenLengthToContentPx` · `app/src/main/java/com/starpiece/docunote/presentation/layout/ScreenLengthConversions.kt:screenLengthToPageLocalEmu` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/ShapeLayer.kt:ShapeLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/ImageLayer.kt:ImageLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:resolveHit`

### 27.3 회전 핸들 오프셋 불변식 [계약]

**`회전 핸들 오프셋 ≥ hit 반경 + 핸들 원 path 반지름`** (40 ≥ 24 + 8). 시각 바깥 반지름 9 로 재도 `40 ≥ 33` 이라 여유가 남는다.

세 값이 같은 dp 원천에서 같은 배율 역보정을 받으므로 서로의 비가 배율과 무관하다. 따라서 회전 핸들 중심은 **어떤 배율에서도** 인접한 상단 중앙 핸들의 hit 원 밖에 있고, 회전 핸들 정중앙 tap 은 전 배율에서 회전으로 판정된다. 값이 아니라 이 **관계**가 계약이다 — hit 반경을 올리면 오프셋도 함께 올려야 하며, 그 강제는 컴파일이 아니라 가드 테스트가 진다.

hit 반경에는 배율별 하한·상한을 두지 않는다. 전 배율에서 시각 크기와 hit 반경이 같은 화면 상수를 따르므로, 배율 2 에서 EMU 반경이 배율 1 의 절반이 되는 것은 화면 반경이 일정하다는 뜻이다. 귀결로 폭·높이가 약 48 dp(= hit 반경 × 2) 이하인 element 는 중심을 눌러도 코너 핸들이 먼저 잡혀 본체 드래그가 어렵다 — 구제 경로는 확대다. 화면 상수화 이후에는 확대할수록 핸들이 element 대비 상대적으로 작아져 본체 면적이 실제로 드러난다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/layout/model/HandlePosition.kt:boundsHandlePositions` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/util/HandleRenderer.kt:renderHandles`

### 27.4 겹침 최근접 판정 [계약]

hit 반경 안에 핸들이 둘 이상 들어오면 **중심까지의 거리가 최소인 핸들**을 택하고, 거리가 같으면 **핸들 집합의 순회 순서가 앞선 쪽**을 택한다. resize 핸들 집합(8 방향 + 회전 — 이미지의 crop rect 가 이미지 축에 나란하지 않으면 변 중점을 뺀 꼭짓점 4 + 회전, `ImageCrop?.isAlignedToImageAxes`)과 crop 모드 핸들 집합(crop rect 8 방향 + 회전 — crop 마크 다음 회전 순서, 회전 핸들은 crop rect 상단 중앙 위 같은 오프셋) 양쪽에 같은 규칙이 적용된다.

최근접은 반경 확대의 **전제**다 — 반경이 24 dp 로 커지면 작은 element 나 작은 crop rect 의 코너 근방에서 후보가 셋까지 늘고, 반경 안 첫 매치를 반환하는 판정은 그때 순회 순서라는 암묵 사실에 답을 맡긴다. 순회 순서는 핸들 집합 정의의 부수 효과이지 계약이 아니므로, 판정의 본류를 거리로 옮기고 순서는 동률 tie-break 로만 남긴다.

동률 tie-break 축이 텍스트 선택 핸들(§24.9)의 **End 우선**과 다르다 — 텍스트 핸들은 두 개뿐이라 의미 있는 끝을 직접 지정할 수 있지만, element 핸들 집합은 최대 9 개이고 그중 어느 쪽이 "의미 있는" 지가 상황마다 달라 순회 순서를 규칙으로 명문화한다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/layout/model/HandlePosition.kt:findHandleAt` · `:boundsHandlePositions` · `:cropHandlePositions` · `:cropModeHandlePositions` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementTransformController.kt:findHandleAt`

### 27.5 메뉴 세로 gap 비대칭 [계약]

선택 element 컨텍스트 메뉴의 상·하 anchor 는 회전 AABB 의 상·하 중앙 base 점에서 각각 **상단 53 dp · 하단 13 dp** 물러난다. 비대칭의 근거는 회전 핸들이 위쪽에만 있다는 사실 하나다 — 위쪽은 오프셋(40) + 핸들 원 시각 바깥 반지름(9) + 순수 여백(4)만큼 비워야 회전 핸들 시각 원 **전체**가 메뉴 밖에 놓이고, 아래쪽은 회전 핸들이 없으므로 시각 바깥 반지름(9) + 여백(4)이면 족하다. 두 값은 필수 인자로 주입되며 anchor 산출 함수는 자기 상수를 보유하지 않는다.

두 산식이 쓰는 반지름은 path 반지름(8)이 아니라 **시각 바깥 반지름**(9)이다 — 테두리는 path 를 가운데 두고 안팎으로 절반씩 얹히므로, path 반지름만 비우면 테두리 바깥 절반(1 dp)이 순수 여백을 잠식해 눈에 보이는 여백이 4 dp 가 아니라 3 dp 가 된다. "회전 핸들 시각 원 **전체**" 라는 이 절의 약속은 칠해지는 마지막 픽셀까지를 뜻한다.

base 점 산출(회전 4 꼭짓점의 AABB 상·하 중앙)·배치 사다리·Popup 골격은 §24.4 의 배치 3분할이 그대로 소유한다 — 이 절이 정하는 것은 base 점에서 물러나는 **거리의 단위와 대칭성**뿐이다. 텍스트 메뉴의 anchor 세로 gap(§24.4)은 EMU 상수이고 배율에 비례해 화면에서 늘고 주는 별개 축이다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/SelectedElementMenuAnchor.kt:selectedElementMenuAnchors` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas`

### 27.6 성립 조건과 매체 비출력 [계약]

**매체 비출력**: chrome 은 renderer 생성자가 아니라 **메서드 인자**로만 들어온다. 편집 화면 레이어만 핸들·crop 미리보기 렌더 메서드를 호출하고 PDF · 썸네일 렌더 경로는 호출하지 않으므로, 선택 chrome 은 매체 출력물에 나타나지 않는다. 이 사실은 매체 경로 소스에 해당 심볼군이 0 회 등장함을 구조 게이트가 검사해 봉인한다.

**조건부 성립**: 화면 상수성은 element 자신의 변형 배율이 1 인 경우에 성립한다. `ElementTransform` 의 scale 은 렌더에서 캔버스 배율로, hit 에서 좌표 역변환으로 적용되고 chrome 길이·판정 반경에는 적용되지 않으므로, scale ≠ 1 인 element 위에서는 chrome 이 그 배율만큼 함께 확대되어 보이고 같은 비율로 잡힌다. 현행 UI 의 리사이즈는 `bounds` 재작성으로 처리해 신규 element 의 scale 은 1 이며, 이 비대칭의 해소는 본 절의 범위 밖이다 — 계약이 무조건 성립한다고 적으면 거짓이 된다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/image/rendering/ImageRendererImpl.kt:renderCropPreview` · `app/src/main/java/com/starpiece/docunote/domain/layout/model/ElementTransform.kt:ElementTransform`

관련 ADR: [ADR-0128](../../Decisions/ADR-0128-element선택chrome의화면dp고정과핸들겹침최근접판정.md)(주 소유) · [ADR-0114](../../Decisions/ADR-0114-텍스트선택핸들드래그확장모델과드래그중메뉴프레임게이트.md)(텍스트 축 원 규약 — 본 절이 부분 확장하며 대체하지 않는다) · [ADR-0122](../../Decisions/ADR-0122-선택element의pageagnostic조작도달성과첫선택의페이지사각형한정.md)(판정 정의역, 무대체)(§17).

---

## 28. element 순서 조정 [계약]

선택된 도형·이미지를 같은 겹침 층 안에서 앞뒤로 옮기는 계약이다. 겹침 층은 페이지 overlay 의 합성 1차 구분으로, 도형·이미지 층이 아래 · 손글씨 층이 위이고 텍스트는 둘 다보다 아래다 — 층의 정의와 element 종류별 층 값 배정은 [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §3.9 · §11 이, 합성 순서(겹침 층 → 층 안 `overlays` 리스트 순서)의 렌더 계약은 [renderer Spec](../renderer/docunote-renderer-spec.md) §4.3 이 소유한다. 이 절은 그 합성 순서 위에서 사용자가 층 안 앞뒤를 바꾸는 명령 · 활성 판정 · 진입 표면 · 첫 선택 · 표시 귀결 · Undo 를 정한다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:ReorderOverlay` · `app/src/main/java/com/starpiece/docunote/domain/document/OverlayReorder.kt:OverlayReorder`

### 28.1 명령과 네 연산 [계약]

순서 변경은 `EditorCommand.ReorderOverlay(pageId, elementId, reorder)` 단일 명령으로만 일어난다(§1.3 단일 명령 dispatch 진입점). 정의역은 `pageId` PermanentPage 의 `overlays` 하나다 — 다른 page 의 element 와는 앞뒤를 비교하지 않는다.

대상의 **이웃**은 합성 순서에서 대상과 같은 겹침 층 값을 가진 원소만 걸러 낸 부분열이다. 순서 연산은 이 부분열을 합성 순서 함수의 결과에서 거르므로 "층 안 순서 = 리스트 순서" 규칙을 따로 재유도하지 않는다. 네 연산은 이 부분열 위에서 정의된다.

| 연산 | 옮겨 가는 자리 | 더 옮길 곳이 없는 경우 |
|---|---|---|
| 맨 앞으로 (`TO_FRONT`) | 부분열 마지막 원소 바로 뒤 — 도형·이미지 층의 맨 위(손글씨 아래) | 대상이 이미 부분열 마지막 |
| 앞으로 (`FORWARD`) | 바로 위 이웃 바로 뒤 — 도형·이미지 한 칸 | 대상이 이미 부분열 마지막 |
| 뒤로 (`BACKWARD`) | 바로 아래 이웃 바로 앞 — 도형·이미지 한 칸 | 대상이 이미 부분열 처음 |
| 맨 뒤로 (`TO_BACK`) | 부분열 첫 원소 바로 앞 — 도형·이미지 층의 맨 아래(텍스트 위) | 대상이 이미 부분열 처음 |

- 대상 하나만 리스트에서 자리를 옮기며 **대상 외 원소의 상대 순서는 바뀌지 않는다**. 다른 층의 원소(손글씨)는 대상이 지나가면서 리스트 인덱스만 밀릴 수 있고, 합성 순서는 층 값이 먼저 가르므로 화면상 자리는 그대로다.
- 한 칸은 겹침 여부와 무관하게 같은 층의 이웃 한 칸이다 — 대상과 겹치지 않는 element 를 지나치는 한 칸은 화면을 바꾸지 않는다.
- 층을 넘는 연산은 없다 — 도형·이미지는 손글씨 위로 올라가거나 텍스트 뒤로 내려가지 않는다.
- 이웃은 **execute 시점 문서**에서 해상한다 — dispatch 가 명령을 실행하는 시점의 문서를 쓰므로 명령을 만든 시점과 실행 시점 사이의 문서 변화와 무관하게 정합한다.

결과:

- **Success** — `overlays` 만 새 순서로 교체한 PermanentPage 로 바꾼다. `flow` · `pageSettings` 는 인스턴스를 그대로 두고 cursor · selection 도 그대로다. 텍스트 흐름과 무관하므로 reflow 가 없고, 대상이 이미 overlay 를 가진 PermanentPage 라 격상도 없다.
- **NoOp** — Page 부재 · EphemeralPage(`I-EP1` — overlay 가 없다) · 그 방향으로 더 옮길 곳이 없음(대상 부재 포함). 세 경우 모두 입력 Document **인스턴스를 그대로** 돌려준다 — 문서가 dirty 가 되지 않고 Undo entry 도 생기지 않는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:ReorderOverlay` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/OverlayEditing.kt:reorder` · `:reorderOverlayInPermanentPage` · `app/src/main/java/com/starpiece/docunote/domain/document/OverlayReorder.kt:reordered` · `:canReorder`

### 28.2 활성 집합 — 명령의 NoOp 조건과 같은 판정 [계약]

UI 가 어느 동작을 누를 수 있게 둘지는 **명령이 NoOp 이 되는지와 같은 판정**으로 정한다. "그 방향으로 더 옮길 곳이 있는가" 술어 하나를 명령 실행과 활성 판정이 함께 쓰므로, 누를 수 있는 동작이 아무 일도 하지 않거나 누를 수 없는 동작이 실제로는 가능한 불일치가 생기지 않는다. 도메인 질의(`Document.enabledReorders`)는 대상의 owner page 를 찾아 네 동작 각각에 그 술어를 적용하며, 대상이 없거나 층에 혼자면 빈 집합이다.

선택 element 의 활성 집합은 `ElementTransformController` 가 문서 · 선택 · 조작 상태의 파생으로 소유한다.

| 상태 | 활성 집합 |
|---|---|
| 선택 없음 | 없음(`null`) — 진입 표면이 순서 UI 를 드러내지 않는다 |
| 조작 중 (이동 · 리사이즈 · 회전, 그리고 crop 세션 전체) | 빈 집합 — 네 동작 모두 비활성 |
| 그 밖 | 도메인 `enabledReorders` 결과 |

실행 진입(`reorder`)도 같은 가드를 가진다 — 선택이 없거나 조작 중이거나 owner page 를 찾지 못하면 아무것도 하지 않고, 그 밖에는 `ReorderOverlay` 를 정확히 한 번 dispatch 한다. 도형 · 이미지 ViewModel 은 활성 집합과 실행 진입을 controller 에 그대로 전달할 뿐 판정을 두지 않는다.

선택은 element 식별자로 유지되므로 순서를 바꾼 뒤에도 같은 element 가 선택 상태로 남고, 활성 집합은 새 순서에서 다시 산출된다 — 끝에 닿은 방향이 그 자리에서 비활성이 된다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/document/OverlayReorder.kt:enabledReorders` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementTransformController.kt:enabledReorders` · `:reorder` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/ShapeViewModel.kt:shapeEnabledReorders` · `:reorderSelectedShape` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/ImageViewModel.kt:imageEnabledReorders` · `:reorderSelectedImage`

### 28.3 진입 표면 두 곳 [계약]

순서 조정에는 두 진입 표면이 있고, 두 표면은 **같은 활성 집합과 같은 실행 진입**을 쓴다 — 표면마다 따로 판정하거나 분기하지 않는다. 도형 · 이미지는 단일 선택이라 두 ViewModel 의 활성 집합 중 많아야 하나만 값이 있고, 그 값이 곧 선택 element 의 활성 집합이다.

| 표면 | 위치 · 모양 | 노출 | 실행 후 |
|---|---|---|---|
| INSERT 탭 "순서" 섹션 (주 진입) | 도형 종류 선택 grid 다음 · 선택 스타일 블록(이미지 테두리 · 자르기 / 도형 스타일) 앞. 구분선 + "순서" 라벨 + 아이콘 버튼 4개 한 줄(맨 앞으로 · 앞으로 · 뒤로 · 맨 뒤로). 버튼의 접근성 설명은 메뉴 항목 라벨과 같은 문자열 | 도형 · 이미지를 선택했을 때만 섹션이 있다 — 선택이 없으면 섹션 자체가 없다. 도형 · 이미지 선택 모두 같은 자리 | 탭이 그대로 열려 있다 — 반복 조정은 이 표면이 맡는다 |
| 선택 element 컨텍스트 메뉴 (보조 진입) | long-press 메뉴의 수직 행 4개(아이콘 + 라벨). 이미지는 [잘라내기 · 복사 · 자르기 · 맨 앞으로 · 앞으로 · 뒤로 · 맨 뒤로 · 삭제] 8행, 도형은 [잘라내기 · 복사 · 맨 앞으로 · 앞으로 · 뒤로 · 맨 뒤로 · 삭제] 7행(잘라내기 · 복사는 §38.6) | 메뉴가 뜨면 네 항목이 항상 있다 | 메뉴가 닫힌다 |

**비활성은 숨기지 않고 흐리게 한다** — 활성 집합에 없는 동작은 두 표면 모두 항목을 그대로 두고 흐린 모양(Material 3 disabled content alpha 0.38)으로 표시하며 탭을 무시한다. 노출 목록과 실행 가능 여부를 분리하는 규약은 텍스트 컨텍스트 메뉴의 붙여넣기 항목(§24.4)과 같고, 두 메뉴는 disabled alpha 상수 하나를 공유한다. 조작 중(crop 세션 포함)에는 네 동작이 모두 흐리다.

하드웨어 키보드 단축키는 두지 않는다 — 순서 조정의 진입은 위 두 표면뿐이다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/InsertTab.kt:InsertTab` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/SelectedElementMenuAction.kt:selectedElementMenuActionsFor` · `:isEnabledFor` · `:toOverlayReorder` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/components/SelectedElementContextMenu.kt:SelectedElementContextMenu` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/components/AnchoredContextMenuPopup.kt:CONTEXT_MENU_DISABLED_ALPHA` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:EditorScreen`

### 28.4 첫 선택 hit 의 후보 [계약]

선택이 없는 상태에서 element 를 고르는 첫 선택(tap · 미선택 element 의 grab · long-press)은 **합성 순서의 역순에서 선택 가능한 type 만 후보로** 훑는다. 선택 가능한 type 은 조작 controller 를 가진 type — 도형과 이미지 — 이고, 손글씨 획은 후보가 아니다. 지금 선택 중인 element 도 후보가 아니다 — 그 hit 는 라이브 기하(핸들 · 본체 판정)가 먼저 정하고, 커밋 전 문서 기하(이미지 자르기 세션의 진입 시점 bounds)로 다시 잡히지 않는다([ADR-0276](../../Decisions/ADR-0276-이미지자르기모드의회전은croprect를돌리고이미지는화면에고정하며croprect드래그는source안에서옮긴다.md) 결정 7).

- 손글씨는 위 층에 있어도 그 아래 도형·이미지의 첫 선택을 **가리지 않는다** — 손글씨로 주석을 단 도형·이미지와 맨 뒤로 보낸 element 도 첫 tap · long-press 로 잡힌다. 손글씨 위를 눌렀는데 그 아래 이미지가 잡히는 것은 손글씨에 선택 기능이 없다는 사실에 기댄 계약된 거동이다.
- 같은 층에서 겹친 지점은 **시각상 위 element** 가 잡힌다 — hit 가 렌더와 같은 합성 함수를 쓰므로 층 안 동률에서 렌더와 갈리지 않는다.
- 후보 술어의 소유자는 선택 해상 계층(`ElementControllerSet` — type → controller 사상)이고, hit 기하(역변환 · bounds 포함 판정)는 [LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md) §11.2 가 소유한다. 술어 인자에는 기본값이 없다.
- 이미 선택된 element 의 재-grab 이 합성 순서와 무관하게 우선하는 규칙(그래서 선택 중인 element 를 첫 선택 후보에서 빼도 일반 선택 상태의 결과는 같다 — 라이브 기하와 커밋 기하가 같다)과 페이지 사각형 밖의 down 이 첫 선택을 일으키지 않는 규칙(§26.5)은 그대로다 — 이 절은 첫 선택에서 **어느 element 를 고르는지**만 정한다.

코드 대응: `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementControllerSet.kt:resolve` · `:controllerFor` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:hitTestOverlay`

### 28.5 새 element 와 페이지 간 이동의 자리 [계약]

새로 넣은 도형·이미지와 다른 page 로 옮긴 element 는 대상 page `overlays` 의 끝에 붙으므로 **그 층의 맨 위**에 놓인다 — 손글씨는 여전히 그 위다. 새 손글씨 획도 손글씨 층의 맨 위에 놓인다. 층 값은 생산 시점에 element 종류가 정하며, 이동 · 변형 · 순서 조정은 층 값을 바꾸지 않는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/editor/engine/OverlayEditing.kt:addOverlayToPermanentPage` · `:relocate` · `app/src/main/java/com/starpiece/docunote/domain/document/model/StackingTier.kt:StackingTier`

### 28.6 조작 중 · 그리기 미리보기의 표시 [계약]

이동 · 리사이즈 · 회전 중인 도형·이미지와 crop 세션 중인 이미지, 그리고 그리기 중인 도형 미리보기는 합성 순서 밖에서 그려진다 — committed 본체는 합성에서 빠지고 편집 화면의 레이어가 합성 캔버스 전체 위에 그린다([renderer Spec](../renderer/docunote-renderer-spec.md) §4.3). 그래서 **그동안만 손글씨 위로 보이고**, 놓거나 crop 세션을 끝내거나 그리기를 확정하는 순간 합성 순서의 자리(손글씨 아래 · 층 안 원래 순서)로 돌아간다. 놓거나 crop 세션을 끝낸 뒤 선택이 유지되는 동안에도 그 자리에 머문다 — 조작 layer 의 게이트는 선택 controller 의 조작 mode(`isTransforming`) 하나이고, 놓거나 crop 세션을 끝내는 순간의 커밋은 mode 전이와 같은 입력 처리 안에서 이미 반영돼 있다(§11.6). 조작 layer 는 page bounds clip([renderer Spec](../renderer/docunote-renderer-spec.md) §3.3)을 거치지 않는다. 이동 · 리사이즈 · crop 은 조작 중에 잉크 경계가 페이지 변을 넘지 않으므로(§30) 페이지 밖으로 걸친 부분이 생기지 않고, 조작 중 페이지 밖이 보이는 것은 회전 중과, 페이지보다 크거나 grab 시점에 이미 페이지 밖이던 element 뿐이다. 회전과 조작 뒤에도 밖인 element 는 놓는 순간 페이지 안으로 평행 이동하고(§30.4), 페이지보다 큰 element 의 페이지 밖 부분은 놓는 순간 합성 경로의 page bounds clip 에 잘린다. 결함이 아니라 계약된 표시이며, PDF · 썸네일에는 나타나지 않는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/ShapeLayer.kt:ShapeLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/ImageLayer.kt:ImageLayer` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementTransformMode.kt:isTransforming`

### 28.7 Undo 와 되돌림 노출 [계약]

- Success 1회 = Undo entry 1개이며 debounce buffer 대상이 아니다 — "앞으로" 를 세 번 누르면 Undo 도 세 번이다. NoOp 은 entry 를 만들지 않는다.
- 순서 조정을 되돌리면 element 인스턴스 · 소유 page 가 모두 같고 합성 순서만 달라지므로, 되돌림 노출(§10.4)은 복원 전후의 합성 순서 대조로 대상을 좁힌다. 대상이 이웃 둘 이상을 지나친 이동을 되돌리면 옮긴 element 하나가, 이웃 하나와 자리를 맞바꾼 이동(앞으로 · 뒤로, 그리고 층 끝에서 한 칸 떨어진 element 의 맨 앞으로 · 맨 뒤로)을 되돌리면 **맞바뀐 두 element** 가 각자의 표시 형상으로 강조된다 — 문서 대조만으로는 둘 중 어느 쪽을 옮겼는지 가릴 수 없다. 대조 규칙의 정본은 [renderer Spec](../renderer/docunote-renderer-spec.md) §23.2 이다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/editor/engine/CommandTraits.kt:traits` · `app/src/main/java/com/starpiece/docunote/domain/editor/RevealTargetScanner.kt:movedByCompositionOrder`

관련 ADR: [ADR-0132](../../Decisions/ADR-0132-overlay겹침순서의겹침층모델과구문서reader관용정규화.md)(주 소유 — 겹침 층 모델 · 순서 연산 · 표시 귀결 · 되돌림 대조 갈래) · [ADR-0133](../../Decisions/ADR-0133-첫선택hit의합성역순과선택가능후보한정.md)(§28.4 첫 선택 후보) · [ADR-0012](../../Decisions/ADR-0012-명령dispatchSSoT.md)(명령 dispatch 준수) · [ADR-0122](../../Decisions/ADR-0122-선택element의pageagnostic조작도달성과첫선택의페이지사각형한정.md)(재-grab 우선 · 첫 선택 정의역, 무대체) · [ADR-0129](../../Decisions/ADR-0129-되돌림지점의산출권위를복원전후문서identitydiff로.md)(되돌림 대조 — 확장, 무대체)(§17).

---

## 29. 색상 팔레트 최근 사용 색 [계약]

색상 팔레트 팝업(§18.9)에 **최근 사용 색 행**을 두는 계약이다 — 무엇을 언제 목록에 기록하는지, 목록을 표면마다 어떻게 보이는지, 목록이 어떻게 남는지를 정한다. 목록은 문서가 아니라 앱 전역 사용자 설정이며, 팔레트를 여는 표면 다섯 곳(글자 색 · 펜 색 · 선 색 · 채우기 색 · 이미지 테두리 색)이 같은 목록 하나를 공유한다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/RecentColorRow.kt:RecentColorRow` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ColorPalettePopup.kt:ColorPalettePopup` · `app/src/main/java/com/starpiece/docunote/domain/preferences/RecentColorPolicy.kt:RecentColorPolicy`

### 29.1 표시 — 팝업 안 최근 사용 색 행 [계약]

- **자리** — 팝업의 스와치 그리드와 "사용자 지정…" 항목 사이의 한 행이다. 행 머리에 "최근 사용 색" 라벨(표시 문자열)을 두고, 그 아래에 원형 스와치를 최신 우선으로 왼쪽부터 놓는다.
- **표면별 표시값** — 목록의 각 RGB 를 그 표면의 알파로 합성한다(형광펜 표면은 반투명, 그 밖의 표면은 불투명 — 커스텀 색 편집 팝업 확정값의 합성과 같은 산식이다). 합성값이 그 표면의 팔레트에 이미 있으면 그 표면의 행에서 뺀다 — 같은 색이 그리드와 최근 행에 함께 뜨지 않는다. 뺀 항목은 목록에서 지워지지 않으므로 다른 표면에서는 보이고, 표면에 따라 보이는 개수가 6 보다 적을 수 있다.
- **빈 행 없음** — 보일 항목이 0 개면 행도 라벨도 그리지 않는다. 팝업은 그리드와 그 아래 항목("사용자 지정…" · 편집 화면에서는 "스포이드" — §18.9)만으로 이루어진다.
- **선택 표시** — 합성값이 현재 색과 정확히 같은 스와치가 선택으로 표시된다(그리드와 같은 규칙). 현재 색이 없으면(혼합 — §18.9) 어느 스와치도 선택으로 표시되지 않는다. 반투명 합성값은 체커보드 위에 그린다.
- **탭** — 그 표면의 합성값으로 커밋하고 팝업을 닫는다. 그리드 탭과 같은 1 탭 커밋이며, 그 색의 RGB 를 목록 맨 앞으로 옮긴다(§29.3). 팝업이 열린 동안 문서 IME 세션은 비활성이고 선택은 보존되어 커밋이 그 범위에 적용되며, 팝업이 닫히면 선택이 접힌다(§29.5).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/RecentColorRow.kt:visibleRecentSwatches` · `:composeSurfaceColor` · `:RecentColorRow` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ColorPaletteSelector.kt:ColorPaletteSelector`

### 29.2 기하 — 팝업 폭 고정과 최근 행 슬롯 [계약]

- 팝업 콘텐츠 폭은 **216 dp**(좌우 여백 12 dp 를 더한 외곽 240 dp)이며, 최근 사용 색의 개수와 행의 유무에 관계없이 고정이다. 이 폭은 그리드 4 열(48 dp 터치 슬롯 · 8 dp 간격)이 정한다.
- 최근 행 스와치는 터치 슬롯 **36 dp** · 슬롯 사이 간격 **0** · 시각 원 지름 **28 dp** 다. 6 개가 콘텐츠 폭을 정확히 채운다(6 × 36 dp = 216 dp).
- 이 치수는 최근 행에만 쓰인다 — 그리드와 인라인 프리셋 행의 스와치는 48 dp 슬롯 · 36 dp 원 그대로이며, 스와치 컴포넌트의 슬롯 치수를 호출부가 바꾸는 경우는 최근 행 하나뿐이다.
- 선택 이중 링의 외경(원 지름 + 9 dp = 37 dp)은 슬롯 36 dp 로 잘려 슬롯 밖으로 번지지 않는다 — 간격 0 으로 붙은 이웃 스와치와 겹치지 않는다.
- 행이 있으면 팝업은 라벨 높이 · 행 높이(36 dp) · 간격 두 칸(그리드와 라벨 사이 · 라벨과 스와치 사이, 각 8 dp)만큼 길어지고 폭은 그대로다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ColorPalettePopup.kt:ColorPalettePopup` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/RecentColorRow.kt:RecentColorRow` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ColorButton.kt:ColorButton` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ToolbarDimens.kt:ToolbarDimens`

### 29.3 기록 — 대상과 시점 [계약]

기록 대상은 세 가지다. 인라인 프리셋 행과 그리드 탭으로 고른 색은 기록하지 않는다.

| 대상 | 기록 시점 | 기록값 |
|---|---|---|
| 커스텀 색 편집 팝업으로 확정한 색 | **편집 팝업이 닫힐 때** — 팝업이 열려 있던 동안의 마지막 확정값 1 건. 확정이 한 번도 없었으면 기록하지 않는다 | 확정값의 RGB |
| 최근 행에서 다시 고른 색 | 탭 즉시(그 탭이 곧 팝업 닫힘이다) | 그 스와치의 RGB (목록 맨 앞으로 옮겨진다) |
| 스포이드 카드로 고른 색(§18.9) | 고르는 즉시 — 적용 직후, 색상 팔레트 팝업으로 돌아오기 전. 취소는 기록하지 않는다 | 고른 화소의 RGB(표면 알파 합성 전) |

확정은 손을 떼어 끝낸 색 고르기 면 제스처와 색상 코드 칸의 유효 6 자리 도달이다 — 시스템 텍스트 메뉴 · Ctrl+V 붙여넣기로 유효 6 자리가 된 값도 확정이다(§18.9). 색 고르기 면 · hue 끌기가 시스템 터치 취소로 끝나면 확정이 아니다 — 끌기 전 값으로 돌아오고 대기값도 바뀌지 않는다([ADR-0174](../../Decisions/ADR-0174-시스템터치취소의진행조작비확정과소비표지단일판별.md)). 확정은 곧바로 대상에 적용되고 편집 팝업은 열린 채 남는다. 팝업을 연 동안 여러 번 확정해도 닫힘이 기록하는 것은 마지막 값 하나다.

**기록값은 사용한 색이다** — 편집 팝업이 열린 동안 색상 팔레트 모달 창(§18.9)이 그 밖의 입력을 모두 막으므로, 대상에 닿는 경로는 편집 팝업의 확정뿐이다. 그래서 닫힘 순간의 마지막 확정값이 곧 대상에 남은 색이다 — 팝업이 열린 동안 대상 전환 · 프리셋 재선택 · 실행 취소로 확정값이 대상에서 사라지는 경로가 없다.

**닫힘은 한 통로로 모인다.** 닫기 버튼 · 바깥 tap · back · Esc · 편집 화면 생명주기의 일시정지(`ON_PAUSE` — 홈 · 다른 앱 전환 · 화면 끔) · 편집 화면 이탈이 모두 편집 팝업의 닫힘이다. 닫기 수단은 닫힘 통로 하나를 거쳐 그 자리에서 대기값을 기록하고 비운 뒤 팝업을 닫는다. 편집 팝업이 컴포지션에서 사라지는 사건(편집 화면 이탈로 팔레트째 사라지는 경우 포함)이 같은 기록을 한 번 더 보증하되 이미 비운 대기값은 다시 기록하지 않는다 — 닫힘 1 회는 기록 최대 1 건이다. 기록을 닫기 수단마다 두지 않으므로 새 닫기 수단이 생겨도 기록이 빠지지 않는다. 닫힘 요청 뒤 창이 사라지기 전에 도착한 확정(닫힘 요청과 같은 틈에 손을 떼어 끝난 드래그 등)은 적용하지도 기록하지도 않는다.

**일시정지는 닫힘이다** — 편집 팝업이 열린 채 일시정지가 오면 그 시점의 대기값을 기록하고 팝업을 닫는다. 복귀하면 팝업은 없다. 이 기록으로 백그라운드 뒤 프로세스가 회수되어도 색이 남는다. 전경에서 프로세스가 죽는 경우(크래시 · 강제 중지)는 생명주기 신호가 없어 기록되지 않는다 — 이 계약의 커버 밖이다.

**기록은 편집 명령이 아니다** — 목록 기록은 `EditorCommand` dispatch(§11.1)를 거치지 않아 Undo 스택 · 자동 저장 dirty 판정과 무관하다. 색 적용 자체는 기존 커밋 경로를 그대로 탄다. 적용을 되돌려도 목록에서 빠지지 않는다 — 목록은 문서 상태가 아니라 사용 사실이다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ColorPaletteSelector.kt:ColorPaletteSelector` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/CustomColorPickerPopup.kt:CustomColorPickerPopup` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/PaletteModalWindow.kt:PaletteModalWindow` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ColorPalettePopup.kt:ColorPalettePopup` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/EyedropperCard.kt:EyedropperCard`

### 29.4 목록 규칙과 영속 [계약]

목록의 규칙 · 파일 · 쓰기 직렬화 · 손상 · 예외 흡수 · 수명은 [사용자 설정 Spec](../preferences/docunote-preferences-spec.md) §3~§6 이 규정한다. 팔레트가 기대는 귀결은 다음뿐이다.

1. 목록은 최신 우선 RGB 최대 6 개이고, 이 상한이 곧 표시 상한이다(§29.2 슬롯 6 개의 근거).
2. 앱 전역 목록 하나이고, 표면 알파는 저장하지 않는다(§29.1 표면별 합성).
3. 관찰값이 빈 목록이면 행이 없다 — 첫 값이 도착하기 전과, 관찰이 실패한 뒤의 그 프로세스 동안에도 관찰값은 빈 목록이다.
4. 기록은 결과를 기다리지 않는다(§29.5).
5. 기록 1 건의 실패는 그 1 건만 잃는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/preferences/RecentColorPolicy.kt:CAPACITY` · `app/src/main/java/com/starpiece/docunote/application/preferences/RecentColorController.kt:recentColors` · `:record`

### 29.5 IME 세션과 선택 [계약]

최근 사용 색 행은 색상 팔레트 팝업 안의 스와치이므로 §18.9 의 색상 팔레트 모달 창 규칙을 따른다 — 팝업이 열리면 문서 IME 세션이 끝나 소프트 키보드가 내려가고 선택은 남아, 행의 스와치 탭이 그 선택 범위에 색을 적용한다. 탭으로 팝업이 닫히면 선택이 접힌다. 행이 담는 것은 행 머리 라벨과 스와치뿐이다. 기록은 앱 수명 스코프의 비동기 실행뿐이라 focus · 세션 · 선택에 닿지 않는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/RecentColorRow.kt:RecentColorRow` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ColorPalettePopup.kt:ColorPalettePopup` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/PaletteModalWindow.kt:PaletteModalWindow`

### 29.6 공급 경로 [계약]

팔레트 컴포넌트는 목록을 보유하지 않는다 — 목록 값(최신 우선 RGB)과 기록 콜백(RGB) 두 파라미터만 받는다. 편집 화면 호스트가 앱 수명 보유자에게서 목록을 수집해 편집 화면 → 툴바 패널 → 탭(HOME · DRAW · INSERT) → 팔레트로 내리고, 기록 콜백은 같은 경로를 거슬러 보유자의 기록 진입으로 이어진다(이미지 테두리 색은 INSERT 탭 안의 테두리 절을 한 번 더 거친다). 팔레트 · 탭 · 툴바 패널은 두 파라미터에 기본값(빈 목록 · 무동작)을 두어 단독 호스팅이 배선 없이 동작하고, 편집 화면은 기본값 없이 받아 호스트의 결선을 컴파일이 강제한다. 기본값이 있는 홉에서 결선이 끊기는 누락은 팔레트 호출 다섯 곳부터 호스트까지 전 홉의 관통을 검사하는 소스 게이트와, 실제 DI 구성 위에서 편집 화면 호스트를 띄우는 종단 가드가 막는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorScreenHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:EditorScreen` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ToolbarPanel.kt:ToolbarPanel` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ColorPaletteSelector.kt:ColorPaletteSelector` · `app/src/test/java/com/starpiece/docunote/presentation/compose/toolbar/ColorPaletteSurfaceSourceGateTest.kt:ColorPaletteSurfaceSourceGateTest` · `app/src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/RecentColorEndToEndGuardTest.kt:RecentColorEndToEndGuardTest`

관련 ADR: [ADR-0147](../../Decisions/ADR-0147-색상팔레트최근사용색의절닫힘기록과앱전역RGB목록.md)(주 소유 — 앱 전역 RGB 목록 · 최신 우선 6 개 1 행 · 표면별 제외 · 기록 대상 · 기록을 한 사건에 결속하는 구조 원리 · 명령이 아닌 기록. 기록 시점과 그 사건의 정의는 ADR-0152 가, 기록 대상의 스포이드 색은 ADR-0173 이 부분 대체) · [ADR-0173](../../Decisions/ADR-0173-색상팔레트스포이드의효과없는문서색과팔레트창안카드.md)(§29.3 — 스포이드로 고른 색의 즉시 기록) · [ADR-0152](../../Decisions/ADR-0152-커스텀색편집팝업과팝업닫힘시기록.md)(§29.3 — 커스텀 색 편집 팝업이 닫힐 때의 기록 · 닫힘 1 회 = 기록 1 건 · 일시정지 = 닫힘 · 사용한 색의 정의) · [ADR-0151](../../Decisions/ADR-0151-최근사용색행의좁은터치슬롯과팝업폭고정.md)(§29.2 — 팝업 폭 고정과 최근 행의 좁은 슬롯) · [ADR-0153](../../Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회.md)(§29.1 · §29.5 — 팝업이 열린 동안의 세션 종료 · 선택 보존과 닫힘의 선택 접힘) · [ADR-0146](../../Decisions/ADR-0146-사용자설정영속계층의typedDataStore채택과문서저장경계밖앱전역설정파일.md)(목록의 영속 — 파일 위치 · 백업 포함 · 손상 교체 · 예외 흡수 · 앱 수명 스코프) · [ADR-0012](../../Decisions/ADR-0012-명령dispatchSSoT.md)(명령 dispatch — 문서 상태가 아닌 목록 기록은 그 밖이다)(§17).

---

## 30. 도형·이미지 배치 경계 [계약]

도형·이미지는 **잉크 경계**(`inkBoundsEmu` — 회전·이동이 반영된 축 정렬 경계 상자에 도형 외곽선 · 이미지 테두리의 선 잉크 돌출량을 더한 경계)가 **owner 페이지 사각형 안**에 머문다 — 페이지보다 큰 축은 페이지를 덮는 범위 안에 머문다([Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §5.2 I-P6). 그래서 벽에 닿은 선이 페이지 경계에서 잘리지 않는다. 돌출량 산식은 [Shape Spec](../shape/docunote-shape-spec.md) 의 `LineInkExtent` 가 소유한다(화살표 머리 날개는 넣지 않는다). 선택 메뉴 anchor · 되돌림 강조 · 뷰포트 착지는 표시 rect(`displayBoundsEmu`)를 그대로 쓴다. 이 규칙은 모델 검증이 아니라 아래 조작 · 커밋 경계에서 집행하며, 판정·평행 이동·벽 따라 미끄러짐 산식은 [LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md) §19 의 `ElementPagePlacement` 한 곳이다. 손글씨는 그릴 때 이 절의 대상이 아니다(페이지 밖으로 이어 그리는 것이 허용된다 — [Handwriting Spec](../handwriting/docunote-handwriting-spec.md)). 올가미로 고른 묶음(손글씨 포함)의 이동은 같은 벽 산식의 비악화 갈래를 따른다(§38.4 — 획의 잉크 경계는 LOD 로 그린 렌더 곡선 · 끝 캡 · 반폭이 넘지 않는 상한이다, [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §3.9). 도형 그리기의 끝점 clamp 산식은 [LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md) §19.9 의 `drawingEndpoint` 이고, 그리기 흐름과 확정 평행 이동은 [Shape Spec](../shape/docunote-shape-spec.md) §4.4 가 소유한다. 조작이 벽에 막힌 동안의 화면 표시는 §39 다.

### 30.1 이동 — 페이지 변은 벽이다 [계약]

- 이동 중 element 가 페이지 변에 닿으면 **닿은 축만** 멈추고 다른 축은 손가락을 따른다.
- 벽에 붙은 뒤 손가락을 되돌리면, 잡은 지점까지 돌아와야 element 가 벽에서 떨어진다 — controller 가 손가락을 그대로 따른 clamp 전 위치를 따로 누적하고, 그 위치를 페이지 안으로 들인 결과를 보여 준다.
- 작은 페이지 옆의 교차축 회색 · 이웃 페이지 사이 간격이나 문서 주축 범위 밖(상하 배열은 첫 페이지 위 · 마지막 페이지 아래, 좌우 배열은 첫 페이지 왼쪽 · 마지막 페이지 오른쪽)으로 끌어도 element 는 페이지 안에 머문다. 문서 밖에서도 같은 규칙이다 — 닿은 벽의 축만 멈추고(상하 배열의 문서 위 · 아래 밖이면 세로) 다른 축은 손가락을 따르며, 되돌리면 잡은 지점까지 와야 벽에서 떨어진다(문서 밖 포인터도 연속 좌표로 산식에 넘어간다 — [Renderer Spec](../renderer/docunote-renderer-spec.md) §11.9.2).

### 30.2 페이지 전환 — 포인터 기준 [계약]

이동 중 **포인터**가 놓인 band(주축 위치로 고른 페이지 — 교차축으로는 작은 페이지 옆 회색이어도 그 줄의 페이지, 이웃 페이지 사이 간격이면 간격 중간점 기준 가까운 페이지)가 직전 프레임과 달라지는 순간, 그 band 가 owner 와 다르면 element 는 그 페이지 소유로 옮겨 가 그 페이지 안으로 들어온다(전환 순간 한 번 움직인다 — 앞 페이지 변에서 새 페이지 변까지 페이지 간격만큼 더 움직인다). 놓으면 그 페이지 소유로 커밋되고(`RelocateOverlay`), Undo 1회로 원위치한다. 판정 기준이 element 중심이 아닌 이유는 페이지보다 작은 element 의 중심이 벽 때문에 경계를 넘을 수 없기 때문이다. 포인터 band 를 owner 와 매 프레임 비교하지 않는다 — owner 밖 band 에서 다시 잡은 선택 element(돌출부 재-grab)가 경계를 넘지 않았는데 페이지를 옮기지 않도록, 기준은 grab 지점의 band 에서 시작한다. 포인터가 문서 주축 범위 밖이면 band 는 **가까운 끝 페이지**(주축 시작 앞 → 첫 페이지, 끝 뒤 → 마지막 페이지 — 상하 배열이면 첫 페이지 위 · 마지막 페이지 아래)다 — 한 프레임에 첫 페이지를 건너뛰어 문서 밖으로 나간 빠른 이동도 포인터 쪽 페이지로 옮겨 간다. 끝 페이지 귀속은 뷰포트 이탈 캡처와 같은 최근접 해상(`InputCoordinateResolver.screenPixelToNearestPageLocalEMU`) 하나가 정한다.

### 30.3 리사이즈·crop — 핸들이 페이지 변에 닿아 벽을 따라 미끄러진다 [계약]

리사이즈 핸들과 crop 마크(crop rect 를 넓히는 방향)는 결과가 grab 시점보다 페이지 밖으로 더 넘치면, **벽 쪽으로 미는 손가락 성분만 멈추고 다른 성분은 손가락을 그대로 따른다**(`ElementPagePlacement.wallSlideDelta` — [LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md) §19.3). 페이지 변에 닿은 뒤 포인터를 더 움직이면 변에 닿은 채 따라갈 수 있는 만큼 따라간다.

- 회전 없는 도형 · 변 중점 핸들 · 선·화살표 끝점은 닿은 축만 멈추고 다른 축은 포인터를 따른다.
- 회전 도형 · 회전 이미지 · 이미지 꼭짓점(회전 무관 — 종횡비를 지켜 두 성분이 함께 움직인다)은 변에 닿은 꼭짓점을 벽 쪽으로 더 세게 미는 손가락 성분을 멈추고(거의 같으면 그 벽의 축), 다른 성분은 포인터 값 그대로 벽을 따라 미끄러진다. 멈출 성분은 벽에 닿는 순간 정해 접촉 동안 바꾸지 않는다.
- **따라가는 성분은 손가락 반대로 가지 않는다** — 예외는 아래 튐 없음 항의 뒤처진 모양이 따라잡는 동안뿐이다(그동안은 규칙 결과 쪽으로 움직인다). 멈춘 성분에서는 끄는 꼭짓점이 손가락 반대로 갈 수 있다 — 벽에 닿은 꼭짓점이 끄는 꼭짓점이 아니거나, 45° 를 넘게 기운 도형에서 다른 성분이 더 세게 미는 경우다.
- 도형이 납작해져 반대 꼭짓점을 넘는 뒤집힘 구간도 벽을 따라가며 그대로 통과한다(다각형도 거울상으로 뒤집힌다 — [Shape Spec](../shape/docunote-shape-spec.md) §4.5).
- **두 곳에 막히면 모서리에서 멈춘다** — 선 끝이 다른 페이지 변에 막히거나, 멈춘 성분을 어떻게 줄여도 벽 안에 들 수 없으면(끄는 꼭짓점 자신이 벽에 닿은 경우 등) 그 모양에서 멈추고, 포인터가 안쪽으로 돌아오면 다시 따라간다.
- **crop** 은 같은 규칙 하나로 풀린다. crop rect 의 꼭짓점은 source rect 를 넘을 수 없으므로(crop rect 산식이 자른다) 벽을 따라가다 끄는 꼭짓점이 source 끝에 닿으면 거기서 멈추고, source 끝과 벽에 함께 걸리면 crop rect 가 그대로 멈춘다 — source 끝에서 도로 내려오지 않는다. 벽이 없으면 source 끝에 닿은 변만 멈추고 다른 변은 따라간다. crop rect 가 source 에 대해 돌았으면 source 끝이 기운 변이고, 끄는 꼭짓점은 그 변 위 가장 가까운 자리에 놓인다([ADR-0276](../../Decisions/ADR-0276-이미지자르기모드의회전은croprect를돌리고이미지는화면에고정하며croprect드래그는source안에서옮긴다.md)).
- **crop rect 이동**(crop 모드에서 crop rect 안 본체를 끈다)은 크기를 지킨 채 crop rect 를 source 안 · 잉크 경계가 페이지 안인 변위 중 손가락이 가리키는 변위에 가장 가까운 자리로 옮긴다 — 한 축이 source 끝이나 페이지 변에 닿으면 그 축만 멈추고 다른 축은 따라간다(element 가 돌아 있으면 페이지 축과 crop rect 축이 어긋나 기운 경계를 따라 미끄러진다). 둘이 함께 만족되지 않으면 source 안만 지킨다.
- **crop rect 회전**(crop 모드의 회전 핸들)은 crop rect 를 돌려(element 회전) 잉크 경계가 페이지 밖으로 나갈 수 있다 — 일반 회전과 같이 조작 중에는 막지 않고, 회전 핸들을 놓는 순간 crop rect 와 이미지를 함께 페이지 안으로 평행 이동한다(§30.4). crop rect 는 회전 핸들을 잡은 순간 크기를 상한으로 이미지 안에 맞춰 줄었다 커지며, 이 맞춤은 벽과 무관하다.
- **튐 없음** — 한 프레임에 모양이 포인터 이동의 2배 넘게 움직이지 않는다. 드문 전환(벽과 거의 나란한 도형에서 접촉 도중 벽을 누르는 꼭짓점이 바뀔 때 등 — [LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md) §19.5)에서는 튀는 대신 모양이 손가락보다 뒤처졌다가 따라잡으며, 따라잡기 전에 손을 떼면 뒤처진 모양(최대 약 5cm)으로 확정된다 — 벽 쪽으로 끄는 동안에는 그 모양도 벽에 닿아 있고, 안쪽으로 돌아오는 도중이면 벽에서 떨어져 있을 수 있다.
- 결과는 드래그 경로에 의존한다 — 벽에 어떤 경로로 닿았는지에 따라 같은 곳에 놓아도 결과가 다를 수 있다. 조작 중에도 잉크 경계는 페이지 안이며(판정에 허용 오차 없음), 회전 산술의 절사는 멈춘 성분의 수 EMU 로만 나타난다.
- grab 시점에 이미 페이지 밖이던 element 를 줄이는 방향은 막지 않는다.
- 핸들을 잡은 채 문서 주축 범위 밖(상하 배열은 문서 위 · 아래 밖)으로 끌어도 같은 규칙이다 — 그 쪽 벽(상하 배열은 윗벽 · 아랫벽)에서도 벽 쪽 성분만 멈추고 다른 성분은 따른다. 회전 핸들도 문서 밖에서 회전이 이어진다.

### 30.4 놓는 순간 — 페이지 안으로 평행 이동 [계약]

모든 조작(이동·리사이즈·회전·crop 세션)은 커밋 직전 잉크 경계를 owner 페이지 안으로 평행 이동한다. 회전은 조작 중 clamp 하지 않으므로(회전 각도 산출의 pivot 이 grab 시점 회전 중심이다) 이 단계에서 페이지 안으로 들어온다. 이동·리사이즈·crop 은 조작 중에 이미 들어와 있어 보통 이동량이 0 이고 조작 중 인스턴스를 그대로 커밋한다. grab 시점에 이미 밖이던 element 가 조작 뒤에도 밖이면 — 페이지보다 큰 element 를 페이지보다 작게 줄인 경우, 페이지보다 넓은 이미지의 crop rect 를 줄여 여전히 밖인 경우 — 여기서 들어온다.

이미지 자르기 모드의 회전(crop rect 회전)은 놓아도 커밋하지 않지만(세션 커밋까지 defer), 회전 핸들을 놓는 순간 같은 평행 이동을 세션 안 미리보기 element 에 적용한다 — crop rect 와 이미지가 함께 페이지 안으로 옮겨지고, dispatch 는 없다([ADR-0276](../../Decisions/ADR-0276-이미지자르기모드의회전은croprect를돌리고이미지는화면에고정하며croprect드래그는source안에서옮긴다.md)). crop 마크 · crop rect 이동의 놓는 순간은 조작 중 이미 페이지 안이라 옮기지 않는다. 그 뒤 원래 각도로 되돌려도 위치가 바뀌었으므로 세션은 커밋된다(세션 변경 판정이 변환을 함께 본다).

### 30.5 용지 변경 [계약]

용지 크기·방향 변경 명령(`ApplyPageSettings`)은 새 페이지 사각형 기준으로 도형·이미지를 페이지 안으로 평행 이동한다(§8.6.1). 손글씨와 이미 안에 있는 element 는 같은 인스턴스로 남고, 아무것도 옮기지 않으면 overlay 목록도 같은 인스턴스다(여백만 바꾼 명령 등). 한 명령이므로 Undo 1회로 용지와 위치가 함께 돌아온다. 이 명령을 되돌리거나 다시 실행하면 옮겨진 요소가 아니라 **페이지 전체**가 강조된다([renderer Spec](../renderer/docunote-renderer-spec.md) §23.2 — 페이지 설정 변경 우선). 로드는 보정하지 않는다 — 페이지 밖 좌표로 저장된 문서는 그대로 열린다(§26.5).

### 30.6 스타일 변경 커밋 [계약]

선택 element 의 스타일 변경(선 두께 · 패턴 · cap · join · 색, 이미지 테두리)은 단발 교체 커밋(`ElementTransformController.replace`)이 dispatch 직전 새 스타일의 잉크 경계를 owner 페이지 안으로 평행 이동한다 — 두께를 키우거나 테두리를 더해 잉크가 벽 밖이 되면 늘어난 돌출량만큼 안으로 옮겨진다. 기준 사각형은 dispatch 대상과 같은 owner 의 페이지 사각형이다. 잉크가 이미 페이지 밖이던 element(로드 무보정으로 열린 걸친 element — 표시 rect 는 페이지 안이지만 선 바깥이 벽 밖에 걸친 채 저장된 도형 포함)는 색만 바꿔도 이 커밋에서 들어온다 — §30.4 에서 grab 시점에 이미 밖이던 element 를 놓는 순간 들이는 처분과 같은 규칙이다. 잉크가 페이지 안에 있고 새 스타일도 안이면 위치는 그대로다(같은 인스턴스). crop 세션 커밋(`commitCrop`)도 이 커밋을 거친다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementTransformController.kt:move` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementTransformController.kt:rebaseOwner` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementTransformController.kt:resize` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementTransformController.kt:crop` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementTransformController.kt:finishTransform` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementTransformController.kt:commitCrop` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementTransformController.kt:replace` · `app/src/main/java/com/starpiece/docunote/domain/document/model/PageElement.kt:inkBoundsEmu` · `app/src/main/java/com/starpiece/docunote/domain/layout/ElementPagePlacement.kt:wallSlideDelta` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ImageCropGeometry.kt:adjustCropRect` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:reattributeOwnerToPointerBand` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/Formatting.kt:applyPageSettings` · `app/src/main/java/com/starpiece/docunote/domain/document/model/PageElement.kt:translatedIntoPage` · `app/src/main/java/com/starpiece/docunote/domain/layout/ElementPagePlacement.kt:ElementPagePlacement`

관련 ADR: [ADR-0162](../../Decisions/ADR-0162-도형이미지배치경계의owner페이지사각형한정과포인터기준페이지전환.md)(주 소유 — 배치 경계 규칙 · 벽 · 포인터 기준 전환 · 커밋 평행 이동) · [ADR-0169](../../Decisions/ADR-0169-리사이즈crop벽따라미끄러짐의축기준1D풀이와튐없음보장.md)(리사이즈·crop 벽 따라 미끄러짐 — §30.3) · [ADR-0171](../../Decisions/ADR-0171-crop벽따라미끄러짐의단일규칙적용과원본끝포화의창산식소유.md)(crop 단일 규칙 · 뒤처짐 — §30.3) · [ADR-0170](../../Decisions/ADR-0170-다각형리사이즈의거울상뒤집힘.md)(다각형 뒤집힘 — §30.3) · [ADR-0172](../../Decisions/ADR-0172-문서위아래밖포인터의연속좌표와선택핸들도달성.md)(문서 위 · 아래 밖 포인터 — §30.1 · §30.2 · §30.3) · [ADR-0168](../../Decisions/ADR-0168-배치판정입력의잉크경계와선폭반영.md)(판정 입력 = 잉크 경계 · 스타일 변경 커밋 — §30 본문 · §30.6) · [ADR-0163](../../Decisions/ADR-0163-용지변경시도형이미지페이지안밀어넣기와손글씨로드무보정.md)(용지 변경 · 손글씨 · 로드) · [ADR-0164](../../Decisions/ADR-0164-페이지설정변경항목의되돌림대상페이지전체우선.md)(되돌림 강조)(§17).

## 31. IME 대체의 서식 승계와 조합 구간 서식 적용 [계약]

IME 의 "대체"(조합 갱신 자모 → 음절, 자동 수정 · 추천 단어 선택처럼 버퍼 끝 글자를 다른 글자로 바꾸는 값)와, 조합 중 서식 변경의 도메인 · 어댑터 규칙이다. 사용자 관점 동작은 §4.3.3.5 가, IME 값 사상은 §2.3.2(I-DIFF3)가 서술한다.

> **I-EE11**: IME 대체는 커서 앞 대체 명령 하나(`ReplaceTextBeforeCursor(removedCount, text, overrideFormat)`)로 dispatch 된다. 엔진은 커서 앞 `removedCount` 자를 `precedingTextSelection` 으로 선택으로 만든 뒤 선택 위 입력 대체 경로(§4.1.4)를 그대로 탄다 — 지우기 **전** 범위 첫 글자의 서식(`SelectionFormat.insertionBase`)을 잡고, 범위를 지운 뒤 `overrideFormat ?: 그 서식` 으로 넣는다. 대기 서식이 있으면 ViewModel 이 같은 범위 · 같은 질의의 base 위에 대기 서식을 얹어 `overrideFormat` 을 채우고 소비한다(§4.3.3.2). 이 명령은 대기 서식 해제 대상이 아니다(§4.3.3.3).

**귀결**: 조합 중인 글자가 다음 갱신으로 바뀌어도 그 글자의 서식이 새 글자로 이어진다 — 조합 전 · 확정 뒤에 켠 대기 서식은 첫 자모의 삽입이 소비하고 이후 대체가 그 서식을 잇는다. 빈 문단 carrier(§20)에 기대지 않으므로 앞뒤에 글자가 있어도 같다. 자동 수정 · 추천 단어로 단어가 대체될 때의 서식도 "대체되는 첫 글자" 서식이다.

**사전조건**: 선택 collapsed · `removedCount >= 1` · `text` 비어 있지 않음 · `removedCount <= cursor.charOffset`. 위반이면 `NoOp`. 프로덕션 입력에서는 위반이 성립하지 않는다 — 건전성 술어(§25.3)가 공통 접미 0 · 커서 문단 지역 직전 텍스트 접미 일치를 요구하고, 선택 중에는 buffer 가 비어 `Replace` 가 나오지 않는다(I-EE7).

> **I-EE12**: 조합 중 툴바 서식 변경은 조합 구간(모델의 커서 앞 N자)에 `ApplyTextFormatToPrecedingText(N, patch)` 로 즉시 적용된다. 판정(`compositionFormatLength`)은 다음이 전부 성립할 때만 N 을 낸다 — (1) buffer 에 조합 구간이 있다 (2) 조합 구간이 buffer **끝**에 붙어 있고 길이 ≥ 1 (3) 직전 재기준선이 지금 관측과 같다(`isExpectationStale` 가 거짓 — 기대 상태가 아직 없으면 면제. 밖에서 옮겨진 커서를 덮지 않는다, [ADR-0085](../../Decisions/ADR-0085-기대상태불일치의제거동반한정거부.md) 보존) (4) 모델 커서 직전 텍스트가 buffer 로 끝난다(`requiresResync` 가 거짓). 성립하면 coordinator 가 명령을 dispatch 하고 재기준선을 다시 잡는다(§25.3 ③ — buffer 무쓰기). 불성립이면 호출자는 `ApplyTextFormat`(선택 범위 · 대기 서식)으로 보낸다(안전 측).

**재기준선이 필수인 이유**: 서식 적용으로 문서 세대가 올라가므로, 재기준선을 다시 잡지 않으면 이어지는 조합 갱신(제거 동반)이 `OUT_OF_BAND_REMOVAL` 로 거부되고 재동기 뒤 IME 의 다음 값이 빈 buffer 기준 순수 삽입으로 사상되어 문서가 손상된다 — 거부된 조합 글자는 바뀌지 않고 남는다.

**계측**: `applyFormatToComposition` 은 `BuildConfig.DEBUG` 게이트 안에서 적용 여부 · 구간 길이 · 불성립 사유 입력(조합 구간 · 기대 불일치 · tail 불일치)을 원문 없이 채록한다 — dispatch · 재기준선은 게이트 밖이다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:ReplaceTextBeforeCursor` · `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:ApplyTextFormatToPrecedingText` · `app/src/main/java/com/starpiece/docunote/domain/editor/PrecedingTextSelection.kt:precedingTextSelection` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/SelectionReplacer.kt:replaceTextBeforeCursor` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/Formatting.kt:applyTextFormatToPrecedingText` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:consumePendingFormatInto` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeTextDiff.kt:toEditorCommands` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeBufferGuards.kt:compositionFormatLength` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeBufferGuards.kt:isExpectationStale` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeInputCoordinator.kt:applyFormatToComposition`

관련 ADR: [ADR-0192](../../Decisions/ADR-0192-IME조합갱신의단일대체명령과조합중서식변경의조합구간즉시적용.md)(주 소유) · [ADR-0086](../../Decisions/ADR-0086-선택대체semantics의도메인단일transaction.md)(선택 대체 경로 재사용) · [ADR-0085](../../Decisions/ADR-0085-기대상태불일치의제거동반한정거부.md)(기대 불일치 거부 보존)(§17).

---

## 32. 조합 구간 표지 — 조합 중인 글자의 밑줄 [계약]

IME 가 아직 확정하지 않은 글자(조합 중인 글자 — §22 "조합 구간")를 확정된 글자와 구분해 보이게 하는 화면 표지다. 조합 상태에 따라 동작이 갈리는 조작(조합 중 Enter — §9.2.2 · §25.1, 조합 중 서식 변경 — §4.3.3.5)에서 사용자가 지금 조합 중인지를 눈으로 알 수 있게 한다. IME 통로 필드(§9.1)는 화면에 보이지 않으므로 표준 텍스트 필드가 조합 구간에 긋는 밑줄은 본문에 나타나지 않는다 — 본문 위에 이 절의 표지를 따로 그린다.

> **I-EE13**: 조합 구간 표지는 조합 중 서식 변경이 서식을 입히는 글자(§31 I-EE12 — `compositionFormatLength` 가 N 을 내는 경우의 모델 커서 앞 N자)와 **같은 글자** 아래에만 그려진다. 판정이 서지 않으면(조합 없음 · 조합 구간이 버퍼 끝이 아님 · 직전 재기준선과 관측 불일치 · 모델 커서 직전 텍스트가 버퍼로 끝나지 않음 · 커서 미해상) 표지를 그리지 않는다 — 다른 글자 아래에 긋지 않는 쪽으로 닫힌다.

**범위의 산출**: IME coordinator 의 읽기 전용 질의 `composingRange()` 가 관측 한 번으로 판정과 범위를 함께 낸다 — 커서 문단의 `[커서 − N, 커서)` 를 `Selection` 값으로, 판정 불성립이면 `null`. 범위의 끝 커서는 판정에 쓴 **같은 관측**의 모델 커서다(편집 화면이 collect 한 커서가 아니다). IME 버퍼와 collect 된 문서 · 커서가 한 프레임 어긋나도 범위가 다른 글자를 가리키지 않는다 — 어긋난 프레임의 최악은 그 프레임의 표지 누락이다. 질의는 버퍼 · 재기준선 · 기대 에코 · staging 어느 것도 바꾸지 않는다(§25 의 버퍼 정합 규칙 무접촉). 시작 offset 이 음수가 되면(관측 창 64자를 넘는 조합) `null` 이다.

**도출 · 하향**: 편집 화면(`EditorScreen`)이 이 질의를 버퍼 · 문서 · 커서가 바뀔 때만 다시 불러 콘텐츠 캔버스(`EditorCanvas`)에 `composingRange` 로 내려보낸다. 버퍼를 읽는 범위를 IME 통로 필드와 같은 본문 재구성 스코프(`EditorScreenBody`)로 두어 버퍼 변화가 다시 그리는 범위를 넓히지 않는다.

**기하**: 콘텐츠 캔버스가 선택 하이라이트와 **같은 질의**(화면 `LayoutEngine` 의 `resolveSelectionBounds` — §24.3 화면 엔진 세대 결속)로 범위의 줄 사각형을 hoist 하고, 표지 레이어가 같은 좌표 변환(`computeSelectionContentRects` → `computePageLocalContentRects`)으로 content px 사각형을 얻는다. 줄 사각형마다 선 하나를 긋는다 — 선은 사각형의 왼쪽 끝부터 오른쪽 끝까지, 세로는 **줄 박스 아래 끝**(선의 아래 끝이 줄 박스 아래 끝에 닿도록 선 중심을 `아래 끝 − 두께 / 2` 에 둔다 — 다음 줄로 번지지 않는다). 폭 0 사각형에는 긋지 않는다. 조합 구간이 줄 · 페이지 경계에 걸치면 줄마다 · 페이지마다 선이 나뉜다. 가시 목록 밖 페이지의 선은 그리지 않는다.

**모양**: caret 과 **같은 색 · 같은 두께**(검정 · 2 content px — 두 레이어가 한 정의 `EditingMarkStyle` 을 참조한다). 글자 서식(글자 색 · 밑줄 서식)과 무관하게 일정하다 — 흰색 · 연한 글자 위에서도 보이고, 밑줄 서식(글꼴이 정한 기준선 바로 아래)과는 위치로 구분된다. 두께는 content px 라 확대하면 글자 · caret 과 함께 굵어진다. 점멸하지 않는다.

**합성 위치**: content-anchored sub-Box 안, `InputMode.TextInput` 분기에서 Z 슬롯 **2.95**(선택 핸들 2.9 위 · caret 3 아래)에 놓인다 — sub-Box 레이어 집합의 정본은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §6.1.1, 구체 레이어 표는 [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §14.2 다. 다른 모드에서는 그리지 않는다.

**caret · 선택과의 관계**: 조합 중에도 caret 은 그대로 그린다(조합 중인 글자 뒤). 세션 · 선택 게이트를 두지 않는다 — IME 세션 비활성화는 조합을 먼저 확정하고(§18.8), 비-collapsed 선택 중에는 IME 버퍼가 비어 조합이 없으므로(§24.7 I-EE7) 표지가 선택 하이라이트와 함께 보이는 상태는 생기지 않는다.

**매체 비출력**: 표지는 화면 전용이다 — 렌더 파이프라인의 진입점(`renderPage` · `renderViewport`)은 조합 범위를 받는 자리가 없고, PDF Export · Library 썸네일 · 색상 팔레트 스포이드 그림은 렌더 파이프라인만 쓴다. 매체 경로 소스(export · library · `RenderingPipeline*` · `DefaultPageRenderer*` · 스포이드 그림의 `captureDocumentColorSnapshot` 파일)에 표지 심볼군이 0 회 등장함과 표지 레이어 호출이 콘텐츠 캔버스 한 곳임을 구조 게이트가 검사해 봉인한다.

**알려진 한계**: (1) 줄 박스 아래 끝은 그 줄에서 가장 큰 글자 기준이라, 크기가 섞인 줄에서 작은 조합 글자의 밑줄은 그 글자 아래 끝보다 아래에 놓인다. (2) 문단 줄 간격(`ParagraphFormat.lineSpacing`)이 1.0 보다 크면 늘어난 공간이 줄 아래에 붙어 밑줄이 글자에서 멀어진다 — 현재 사용자가 줄 간격을 바꾸는 UI 는 없으며, 그 기능을 도입하는 변경은 이 절의 세로 위치를 함께 다시 정한다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeInputCoordinator.kt:composingRange` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeBufferGuards.kt:compositionFormatLength` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:EditorScreen` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/ComposingUnderlineLayer.kt:ComposingUnderlineLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/ComposingUnderlineLayer.kt:computeComposingUnderlineSegments` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditingMarkStyle.kt:EditingMarkStyle` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/SelectionLayer.kt:computeSelectionContentRects`

관련 ADR: [ADR-0193](../../Decisions/ADR-0193-IME조합구간표지의화면전용레이어와caret동형밑줄.md)(주 소유) · [ADR-0192](../../Decisions/ADR-0192-IME조합갱신의단일대체명령과조합중서식변경의조합구간즉시적용.md)(조합 구간 판정 재사용) · [ADR-0070](../../Decisions/ADR-0070-선택하이라이트렌더의전용레이어귀속과화면엔진세대결속.md)(전용 레이어 · 화면 엔진 결속 원칙의 확장 적용)(§17).


---

## 33. 편집 세션의 원본 상주 [계약]

편집 화면은 3.0 문서의 획 · 이미지 원본을 열 때 메모리에 올리지 않는다 — 진입은 전 본문 항목을 읽어 검증만 하고([UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §9.1 · [ADR-0226](../../Decisions/ADR-0226-편집화면진입은전본문항목을검증만하고손상이면열지않는다.md)), 메모리에 둘 원본은 `EditorViewModel` 이 소유한 원본 상주 관리자가 정한다([ADR-0217](../../Decisions/ADR-0217-원본상주범위와LOD표시.md)).

### 33.1 상주 계획 [계약]

| 규칙 | 내용 |
|---|---|
| 입력 | 보이는 페이지 집합(편집 캔버스가 넘긴다 — 배율은 입력이 아니다) · 지금 문서의 원본 구성(페이지 id 순서와 페이지별 원본 키 집합 — `BodyLayout`) · 설치된 본문 저장소와 그 고정 전환 횟수 · 상주 세대 · 고정 원본 무게 합 · 바이트 예산 |
| 예산 | 힙 상한(`Runtime.maxMemory()`)의 1/16 — 보이는 페이지 밖에 둘 원본(상주 + 고정)의 상한이다. 값의 정본은 `ResidencyBudget.HEAP_DIVISOR` 하나다([ADR-0225](../../Decisions/ADR-0225-원본상주바이트예산은힙상한의16분의1.md)). 힙 상한은 매니페스트의 `largeHeap` 선언 아래 기기의 큰 힙 상한(`dalvik.vm.heapsize`)이다([ADR-0253](../../Decisions/ADR-0253-앱매니페스트에largeHeap을선언한다.md)) |
| 계획 | 보이는 페이지는 무게와 무관하게 언제나 둔다. 보이지 않는 곳의 고정 원본 무게(저장소 고정 합 − 보이는 페이지 고정, 0 아래면 0 — Undo 이력만 쥔 원본 · 보이지 않는 페이지의 고정)를 예산에서 먼저 뺀다(0 아래면 0). 보이지 않는 페이지를 가장 가까운 보이는 페이지까지의 순번 거리순으로(같은 거리는 뒤쪽 먼저) 방문하며, 내릴 수 있는 원본 무게가 남은 예산에 맞으면 두고 맞지 않으면 거기서 멈춘다 — 무게는 보이는 페이지와 방문한 페이지만 묻는다. 순수 함수 `ResidencyPlanner.plan` 이 정본이다 |
| 기억 | 앞 계획의 페이지별 무게 · 다 올라 있음을 다음 계획에 다시 쓴다 — 저장소 세대(`residencyGeneration`)가 앞 계획이 끝났을 때 기대한 값(시작 세대 + 자기 축출 · 적재 호출 몫)과 같을 때만. 세대가 다르거나(편집 고정 · 스포이드 적재 · 상주를 옮긴 끌어올림) 앞 계획이 취소 · 실패했으면 기억을 버리고, 세대는 같고 고정 전환만 늘면(저장의 끌어올림 · 재결선) 고정이 있거나 덜 올라간 페이지 기억만 버린다. 축출은 창을 떠난 페이지가 있거나, 키 집합이 바뀐 페이지(지운 키의 상주)가 있거나, 기억을 전부 · 일부 버린 계획일 때만 한다 — 일부 버림 뒤에도 축출하는 것은 저장의 재결선이 창 밖 페이지의 편집 고정 원본을 상주로 바꿨을 수 있어서다. 다 올라 있다고 기억한 페이지는 적재 확인을 건너뛴다. 이 계획에서 적재가 있었으면 남길 페이지 무게를 다시 묻는다(같은 원본이 여러 페이지에 배치됨). 저장소를 바꾸거나 놓으면 기억을 비운다. 계획 결과는 기억이 없을 때와 같다([ADR-0232](../../Decisions/ADR-0232-상주계획은지연계획과저장소세대로검증하는페이지기억을쓴다.md)) |
| 순서 | 축출하는 계획은 계획 밖 상주 원본을 **먼저** 내리고, 보이는 페이지부터 거리순으로 페이지마다 올린다(다 올라 있다고 기억한 페이지는 건너뛴다) — 연속 스크롤 중 다음 계획이 올리기 도중의 계획을 버려도 내리기는 끝나 있다 |
| 계기 | 보이는 페이지 집합 · 원본 구성 · 설치된 저장소 · 저장소의 고정 전환 횟수가 바뀔 때마다 다시 계획한다(앞 계획은 버린다). 텍스트 · 서식만 바뀐 문서는 원본 구성이 같아 다시 계획하지 않는다 — 획 · 이미지가 더해지거나 빠지거나(Undo 포함) 페이지 순서가 바뀔 때(흐름 넘침 포함) 계획한다. 고정 전환은 저장의 끌어올림 · 재결선처럼 문서 변경 없이 고정 ↔ 상주가 바뀐 것을 저장소가 알리는 것이다([Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §12.4 · [ADR-0231](../../Decisions/ADR-0231-상주재계획계기는원본구성변화와저장소의고정전환신호다.md)). 보이는 페이지가 없거나 지금 문서에 없으면 아무것도 하지 않는다 — 전부 내리지 않는다 |
| 실패 | 한 페이지의 원본을 읽지 못하면 그 페이지는 LOD 로 그리고(경고 로그) 나머지 페이지는 계속 올린다. 다음 계획 때 다시 시도한다 |
| 신호 | 원본이 새로 올라온 페이지마다 `residencyEpoch` 가 오른다 — 화면이 다시 그릴 신호다. 내리기 · 올리기 · 신호는 문서 값을 바꾸지 않아 명령 · Undo · 자동 저장 dirty 와 무관하다 |
| 관측 | 계획마다 디버그 로그 `residency plan visible= keep= evicted= loaded= failed= pinnedOutside= planMs= loadMs=` — `evicted` 는 저장소가 실제로 내린 수(레이아웃 밖 상주 포함), `pinnedOutside` 는 보이지 않는 곳의 고정 무게, `planMs` 는 무게 · 계획 · 내리기, `loadMs` 는 올리기(IO) 시간이다 |
| 2.x 문서 | 열 때 원본이 전부 고정이라 내릴 것이 없다 — 고정 무게가 예산을 넘친 채 두고 미리 올리는 페이지가 없다. 편집이 저장되면(재결선 — 3.0 컨테이너) 저장된 문서의 고정 원본이 상주로 바뀌어 그때부터 계획대로 내린다 — 재결선이 고정 전환을 알려 입력 · 스크롤 없이도 바로 다시 계획한다([Storage Spec](../storage/docunote-storage-spec.md) §13.3) |

무게는 원본을 읽지 않고 안다 — 메모리에 있는 원본은 획 점 수 × 점 하나의 메모리 무게 · 이미지 원본 바이트 수, 컨테이너에만 있는 획은 그 페이지 획 본문 항목 크기 × 계수 ÷ 그 항목의 획 수, 컨테이너에만 있는 이미지는 항목 크기다([Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §12.4 · [Storage Spec](../storage/docunote-storage-spec.md) §13.2).

### 33.2 원본이 필요한 연산 [계약]

| 연산 | 원본이 메모리에 없을 때 |
|---|---|
| 화면 렌더 | 그 획 · 이미지의 LOD 를 그리고, 원본이 오르면 다시 그린다. 이미지는 원본이 오른 뒤에도 원본 비트맵이 그리기 밖 작업자에서 준비될 때까지 LOD 를 그리고, 준비되면 다시 그린다([ADR-0247](../../Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md)) |
| 되돌림 강조 | 강조를 만들 때(강조 · 가시 페이지가 바뀔 때) 원본이 없던 획은 LOD 로 그리고, 강조가 떠 있는 동안 원본이 올라도 다시 만들지 않는다 |
| 지우개 판정 | LOD 점으로 판정한다 |
| 색상 팔레트 스포이드 | 지금 보이는 페이지의 원본이 오를 때까지 기다리고(`awaitOriginals`), 이어 보이는 이미지의 원본 비트맵이 준비될 때까지 기다린 뒤(`awaitDecoded`) 그림을 그린다 — 원본을 읽지 못하면 그림 없음(§18.9). 원본 비트맵이 메모리 부족 등으로 준비되지 못하면 그 이미지는 LOD 색으로 그린다 |
| 저장 · 복구 기록 | 메모리에 없는 원본은 옛 컨테이너 항목을 옮겨 쓴다([ADR-0224](../../Decisions/ADR-0224-저장은메모리에있는원본을새로부호화하고메모리에없는원본만옮겨쓴다.md)) — 원본을 상주로 올리지 않는다 |
| Editor PDF · 저장 뒤 썸네일 | 페이지마다 원본을 읽어 그리고 상주로 남기지 않는다 — 상주는 상주 관리자만 만든다 |

### 33.3 세션 해제 [계약]

ViewModel 이 해제되면(`onCleared`) 설치된 저장소의 보유를 닫고 그 참조를 원본을 쥐지 않는 닫힌 저장소로 바꾸며, 상주 관리자도 저장소 참조를 놓는다. 해제된 ViewModel 을 화면 쪽 내부 상태가 다음 편집 화면까지 붙들어도 문서 원본에 닿는 길이 남지 않는다. 대체 저장소는 닫힌 보유처럼 응답한다 — 해제 뒤 예약 없이 도는 자동 저장은 보유를 얻지 못해 저장을 건너뛰고(실패로 기록하지 않는다), 화면 이탈 flush 는 해제 전에 예약한 보유로 저장한다(§12.2).

코드 대응: `app/src/main/java/com/starpiece/docunote/application/residency/ResidencyController.kt:ResidencyController` · `app/src/main/java/com/starpiece/docunote/application/residency/BodyLayout.kt:BodyLayout` · `app/src/main/java/com/starpiece/docunote/application/residency/ResidencyBudget.kt:ResidencyBudget` · `app/src/main/java/com/starpiece/docunote/domain/document/body/ResidencyPlanner.kt:ResidencyPlanner` · `app/src/main/java/com/starpiece/docunote/application/residency/ReleasedBodyStore.kt:ReleasedBodyStore` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:EditorViewModel` · `app/src/test/java/com/starpiece/docunote/application/residency/ResidencyControllerTest.kt` · `app/src/test/java/com/starpiece/docunote/application/residency/ResidencyControllerMemoTest.kt` · `app/src/test/java/com/starpiece/docunote/application/residency/ResidencyControllerReleaseGuardTest.kt` · `app/src/test/java/com/starpiece/docunote/domain/document/body/ResidencyPlannerTest.kt` · `app/src/test/java/com/starpiece/docunote/application/viewmodel/EditorViewModelReleaseGuardTest.kt`

---

## 34. 도형 · 이미지 회전 스냅 [계약]

도형 · 이미지를 회전 핸들로 돌리는 동안 화면상 각도가 0 · 90 · 180 · 270° 근처에 오면 그 각도에 붙는다. 산식(목표 간격 · 허용각 · 붙이는 규칙 · 정규화)의 정본은 [LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md) §20 `RotationSnap` 이고, 이 절은 언제 붙는지와 조작 흐름을 소유한다. 회전 핸들 위치 · hit 규격(§27)과 놓는 순간 페이지 안 평행 이동(§30.4)은 그대로다.

### 34.1 붙는 규칙 [계약]

- **화면상 각도 기준** — 화면상 각도는 element 고유 축 각도 + 저장 회전이다. 선 · 화살표의 고유 축은 그린 방향(끝점 0 → 1)이라 화면상 선 방향이 목표에 붙고, 그 밖의 도형과 이미지는 고유 축이 0 이라 저장 회전이 곧 화면상 각도다([Shape Spec](../shape/docunote-shape-spec.md) §2.1 `baseAxisDegrees`). 그래서 선 · 화살표의 저장 회전은 목표 − 고유 축이며 0 · 90 이 아닐 수 있다.
- **자석형** — 목표와 허용각 이하로 떨어져 있으면(경계 포함) 목표, 밖이면 포인터를 그대로 따른다. 구간에 들어가고 나올 때 표시 각도가 한 번 움직이고(포인터 위치와의 차는 허용각 이하), 경계 근처 손 떨림에는 그만큼 깜박일 수 있다(받아들인 성질).
- **잡는 순간** — 목표 근처 각도로 놓여 있던 element(Shift · 설정 끔으로 만든 각도, 이 규칙 이전에 저장된 조금 기운 element)도 잡아 돌리기 시작하는 첫 회전 프레임부터 같은 규칙으로 붙는다. 따로 면제하지 않는다.
- 시각 피드백(각도 숫자 · 안내선)은 없다 — 붙은 동안 element 가 멈추는 것이 신호다.

### 34.2 스냅을 끄는 두 길 [계약]

| 길 | 규칙 |
|---|---|
| Shift | 하드웨어 키보드 Shift 를 누르고 있는 프레임은 붙지 않는다. Shift 는 키 이벤트가 아니라 **그 회전 프레임의 포인터 이벤트의 키보드 modifier** 로 읽는다 — 키 이벤트는 포커스 노드로 가므로 회전 프레임과 시점이 어긋날 수 있다. 회전 중 Shift 를 누르거나 떼면 그 다음 프레임부터 바뀌고, 표시 각도는 한 번 움직인다(포인터 위치와의 차는 허용각 이하). 기기 입력 스택이 외부 키보드 Shift 를 손가락 이벤트에 싣지 않으면 이 길은 동작하지 않는다 — 그때도 설정이 남는다 |
| 설정 | 앱 바 더보기 메뉴의 "회전 90° 맞춤" 체크 항목([UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §18.1)이 앱 전역 켬 · 끔이다. 처음은 켬이고, 끈 값은 모든 문서에 적용되며 앱을 다시 열어도 유지된다([Preferences Spec](../preferences/docunote-preferences-spec.md) §6.5). 끈 동안에는 Shift 와 무관하게 붙지 않는다 |

판정은 입력 어댑터의 순수 함수 하나(`rotationSnapActive` — 설정 켬 **이고** Shift 안 누름)다. 설정 값은 편집 진입 호스트가 보유자를 수집해 캔버스의 입력 계층까지 내리며, 입력 계층은 그 값을 `pointerInput` key 로 쓰지 않는다(바꿔도 진행 중 제스처를 다시 시작하지 않고 프레임마다 최신값을 읽는다). 회전 스냅 설정은 문서 편집이 아니다 — 명령 · Undo · 자동 저장과 무관하다.

### 34.3 회전 산출 [계약]

회전은 grab 시점 element 에서 매 프레임 다시 계산한다 — 결과 회전 = grab 시점 회전 + grab 이후 포인터가 회전 중심 둘레로 쓸고 간 각도(sweep, grab 지점과 현재 포인터가 grab 시점 회전 중심에서 이루는 각도 차). 스냅을 적용하면 그 값을 붙이고, 결과를 [0, 360) 으로 접는다. 스냅 결과는 표시 · 저장에만 쓰고 다음 프레임 계산에 넣지 않는다 — 직전 미리보기에 누적하면 한번 붙은 각도가 다음 프레임에도 허용각 안에 남아 떨어지지 않는다. 회전 중심은 grab 시점에 고정되며, 회전은 조작 중 페이지 안으로 clamp 하지 않는다(§30.4). element 재구성 전략은 받은 회전을 그 값으로 둔다(결합이 아니라 값 지정).

### 34.4 놓는 순간 [계약]

결과 회전이 접은 grab 시점 회전과 같으면 조작 중 미리보기는 grab 시점 element 그대로이고, 놓는 순간 커밋할 element 가 grab 시점과 같은 인스턴스면(페이지 안 평행 이동도 없으면) 커밋하지 않는다 — 스냅으로 원래 각도에 돌아와 놓은 회전은 Undo 항목을 만들지 않는다. 비교 기준이 접은 값이라 접히지 않은 회전(예: 450)으로 저장된 element 를 화면상 같은 각도로 놓아도 커밋하지 않는다. 다른 각도로 놓으면 단일 `ReplaceOverlay` 로 커밋하며 Undo 1회로 돌아온다. 이 비교는 회전에만 걸린다 — 이동 · 리사이즈는 매 프레임 새 element 를 만들어 이 비교로 커밋을 생략하지 않는다.

### 34.5 범위 [계약]

도형 6종 · 이미지가 대상이다(회전 핸들이 있는 element). 이미지 자르기 모드의 회전 핸들은 crop rect 를 돌리고 이미지는 화면에 고정하며([ADR-0276](../../Decisions/ADR-0276-이미지자르기모드의회전은croprect를돌리고이미지는화면에고정하며croprect드래그는source안에서옮긴다.md) — 조작 흐름은 [Image Spec](../image/docunote-image-spec.md) §4.4), 같은 자석형 규칙을 따르되 붙는 축은 이미지 축뿐이다 — crop rect 의 화면 각도(= element 회전)가 이미지 위 변의 화면 각도(로컬 source xAxis 를 element 선형부로 사상한 방향 φ)의 90° 배수에 붙는다(`RotationSnap.snappedRotation` 에 고유 축 자리로 `−φ` 를 넘긴다). 이미지가 돌아 있지 않으면 화면 축과 같고, 돌아 있으면 화면 수평에는 붙지 않는다. 각도는 grab 시점 값에서 매 프레임 다시 구한다(§34.3 과 같다). 이미지 축에 붙은 결과의 crop 은 부동소수 잡음을 접어 이미지 축에 정확히 나란하게 두어, 붙어서 결과 회전이 grab 시점과 같으면 미리보기는 grab 시점 element 그대로다. 자르기 모드의 회전은 세션 커밋(패널 토글 끔 · 선택 해제)까지 커밋하지 않으므로 §34.4 의 놓는 순간 비교 대신 세션 단위로 원상태 종료가 커밋을 만들지 않는다. 회전 프레임마다 DEBUG 빌드는 로그 `ElementRotate sweep= snap= rotation=` 을, 자르기 모드에서는 `CropRectRotate sweep= snap= rotation= cropW= cropH=`(rotation = crop rect 의 결과 회전 = element 회전, cropW · cropH = 그 프레임 crop rect 크기 EMU)를 남긴다(sweep 은 atan2 의 ±180° 경계에서 약 ±360° 꺾일 수 있다 — 결과 회전은 360° 주기라 같다).

**코드 대응**: `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementTransformController.kt:rotate` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementTransformController.kt:finishTransform` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementRebuilder.kt:rebuildRotated` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementRebuilder.kt:rotationDegrees` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementRebuilder.kt:baseAxisDegrees` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:rotationSnapActive` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:executeElementDrag` · `app/src/main/java/com/starpiece/docunote/domain/layout/RotationSnap.kt:RotationSnap` · `app/src/main/java/com/starpiece/docunote/application/preferences/RotationSnapController.kt:RotationSnapController`

관련 ADR: [ADR-0274](../../Decisions/ADR-0274-도형이미지회전은화면상각도를90도배수에자석형으로붙이고Shift와설정으로끈다.md)(§17) · [ADR-0276](../../Decisions/ADR-0276-이미지자르기모드의회전은croprect를돌리고이미지는화면에고정하며croprect드래그는source안에서옮긴다.md)(자르기 모드 crop rect 회전 · 이미지 축 스냅).

---

## 35. 인라인 수식 편집 [계약]

인라인 수식은 문단 텍스트의 개체 대체 문자(U+FFFC) 1 자이고 그 Run 이 수식 조각을 싣는다([Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §3.8 · I-R3). 편집 엔진은 수식을 1 자 원자로 다룬다 — 커서 이동 · 삭제 · 선택 범위는 다른 글자와 같은 1 자 단위다. 수식인지는 Run 의 `formula` 필드만으로 정한다(텍스트 Run 안의 U+FFFC 는 글자다). 수식은 편집 패널(§35.7)에서 넣고 고친다.

### 35.1 넣기 · 교체 명령 [계약]

- `InsertFormula(piece, format)` — 인라인 표시 형식이면 커서 자리에 수식 Run 하나(`format` 서식)를 넣고 커서를 그 뒤로 옮긴다. 블록 표시 형식이면 커서 자리에 블록 수식 문단을 넣는다(§36.1). 비-collapsed 선택이면 두 표시 형식 모두 선택 대체 프롤로그(§4.1.4)가 범위를 지운 뒤 접합점에서 넣는다. 커서가 블록 수식 문단 안이면 인라인 수식은 그 앞 · 뒤 새 문단에 들어간다(§36.3).
- `ReplaceFormula(paragraphId, charOffset, piece)` — 그 자리가 수식 Run 이 아니면(텍스트 · 범위 밖 · 문단 미발견) `NoOp`. 그 수식과 `piece` 의 표시 형식이 같으면 수식 조각만 바꾼다(Run id · 서식 · 커서 · 선택 그대로 — 블록 ← 블록 교체는 블록 수식 문단의 id · 서식도 그대로). 다르면 **전환**한다 — 그 수식을 지운 자리(`RemoveFormula` 와 같은 결과 — 블록이면 빈 문단 · 이웃 서식 §36.5)에 원 Run 서식으로 `piece` 를 `InsertFormula` 와 같은 규칙으로 넣는다. 인라인 → 블록은 §36.1 표대로 문단을 나누고(수식만 든 문단이면 그 문단이 블록 수식 문단), 블록 → 인라인은 빈 문단이 된 그 문단에 인라인 수식 하나가 든다. 전환 뒤 커서는 새 수식 뒤 · Upstream, 선택은 collapsed 다([ADR-0289](../../Decisions/ADR-0289-수식편집패널은성공한조판마다문서에반영하고패널세션을되돌리기한단위로묶는다.md)).
- `RemoveFormula(paragraphId, charOffset)` — 그 자리 수식 1 자를 지운다. 결과는 그 수식 뒤에 커서를 두고 Backspace 한 것과 같다(인라인은 1 자, 블록은 빈 문단 · 이웃 서식 §36.5). 커서는 지운 자리 · Downstream, 선택은 collapsed. 수식이 아니면 `NoOp`. 선택 대체 대상이 아니다. 수식 편집 패널이 재편집 소스를 비운 채 닫을 때 쓴다(§35.7).
- 두 명령 모두 조판이 끝난 조각을 받는다 — 명령은 조판 포트를 부르지 않는다([수식 Spec](../formula/docunote-formula-spec.md) FML-INV17). 조각의 결과가 그 Run 의 글자 크기로 조판한 것이 아니면 무효라 자리 표지로 그려지고 편집 화면을 다시 열 때 채워진다(§35.6).
- Undo 1단위 · buffer 비대상(`EditorCommand.traits()`).

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:InsertFormula` · `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:ReplaceFormula` · `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:RemoveFormula` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/TextEditing.kt:insertFormula` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/TextEditing.kt:replaceFormula` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/TextEditing.kt:removeFormula` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/CommandTraits.kt:traits`

### 35.2 Run 수술의 수식 규칙 [계약]

- **병합 제외** — 같은 서식의 이웃 Run 병합에서 수식 Run 은 빠진다(합치면 수식 조각이 사라진다). 수식 Run 둘이 이웃해도 합치지 않는다.
- **경계 입력** — 텍스트 삽입이 수식 Run 에 착지하면(수식 뒤, 또는 문단 맨 앞 수식 앞) 수식 Run 에 끼워 넣지 않고, 그 수식 Run 의 서식을 이은 새 텍스트 Run 으로 넣는다 — 이웃 같은 서식 텍스트 Run 과는 병합된다. 대기 서식(§4.3.3)이 있으면 그것이 우선한다.
- **나누기 · 지우기** — 문단 나누기 · 범위 삭제의 Run 분할은 수식 Run 을 쪼개지 않고(1 자) 수식 조각을 그대로 옮긴다. 수식 1 자를 지우면 그 Run 이 사라진다.
- **carrier** — 수식 Run 은 빈 문단 문자 서식 carrier(§20)가 되지 않는다(언제나 1 자).

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/engine/ParagraphRunEdits.kt:ParagraphRunEdits`

### 35.3 서식 적용 [계약]

수식에 쓰는 문자 서식은 글자 크기 · 색뿐이다. 범위 서식 적용(`ApplyTextFormat`)은 범위 안 수식 Run 에 글자 크기 · 색만 반영하고(`TextFormatPatch.applyToFormula`) 굵게 · 기울임 · 밑줄 · 취소선 · 글꼴은 건너뛴다. 선택 범위 서식 요약(§11.4.3)은 글자 크기 · 색을 보이는 글자 전체(수식 포함)로, 나머지 다섯 필드는 텍스트 Run 으로만 모은다 — 범위의 보이는 글자가 수식뿐이면 다섯 필드도 수식 Run 들의 값으로 낸다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/TextFormatPatch.kt:applyToFormula` · `app/src/main/java/com/starpiece/docunote/domain/editor/SelectionFormat.kt:summarize`

### 35.4 글자 크기 서식의 명령 안 재조판 [계약]

수식은 실제 크기로 조판하므로(크기가 무효 판정 키에 든다) 글자 크기가 바뀐 수식의 저장 결과는 무효가 된다. 서식 명령(`ApplyTextFormat` · `ApplyTextFormatToPrecedingText`)은 적용 전 · 뒤 문단을 비교해 **글자 크기가 바뀐 수식 Run 만** 새 크기로 그 명령 안에서 동기로 다시 조판한다 — 레이아웃 · 편집 명령이 조판 포트를 부르지 않는다는 규칙의 유일한 예외다([수식 Spec](../formula/docunote-formula-spec.md) FML-INV17 · [ADR-0282](../../Decisions/ADR-0282-수식은편집패널에서넣고고치며조판은패널미리보기단계에서끝내레이아웃과편집명령이엔진을기다리지않는다.md)). 조판에 실패하면 그 수식은 결과 없음으로 남아 자리 표지로 그려진다. 크기가 그대로인 수식(색만 바뀜)은 조판하지 않는다. 명령 안 조판은 메인 스레드를 시간 제한(1 초)까지 붙들 수 있다 — 편집 화면 열기가 엔진을 미리 적재해(§35.6) 첫 조판의 엔진 적재 비용을 덜어 둔다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/engine/Formatting.kt:retypesetResizedFormulas` · `app/src/main/java/com/starpiece/docunote/domain/document/FormulaLayoutFill.kt:retypeset`

### 35.5 단위 선택 [계약]

수식 위 hit 는 수식 폭의 절반 기준으로 수식 앞 · 뒤에 붙는다([LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md)). 그래서 단위 선택(`SelectWordAt` · `SelectTextUnitAt`)의 "지점 아래 글자" 는 hit offset 의 글자, 또는 hit 가 절반 기준으로 수식 뒤에 붙었고 지점이 그 수식 box 안이면 그 수식 글자다. `Word` 단위는 수식 위에서 그 수식 하나를 고른다(단어 경계 탐색은 U+FFFC 를 단어로 보지 않는다). 문장 · 문단 단위는 수식 글자를 기준점으로 같은 규칙을 쓴다. 선택 조각 추출(§24.2)은 수식을 인라인 수식 조각으로 내고, 그 평문은 `$소스$` 다(§37).

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/engine/SelectionEditing.kt:selectTextUnit` · `app/src/main/java/com/starpiece/docunote/domain/document/ParagraphLookups.kt:isFormulaCharAt`

### 35.6 편집 화면 열기의 결과 채움 [계약]

편집 화면 열기 · 복구 읽기는 문서를 편집 화면에 넘기기 전에 작업 스레드에서 결과가 없거나 무효인 수식만 조판해 채운다([ADR-0287](../../Decisions/ADR-0287-결과가없거나무효인수식은편집화면열기에서만채우고다음편집저장에싣는다.md)). 채움은 문서 값만 바꾸고 저장하지 않는다 — 채운 결과는 다음 편집 저장에 실린다(채움만으로 dirty 가 되지 않는다). 채움이 바꾼 것이 없으면(수식 없음 · 모두 유효 · 다시 실패) 같은 문서 인스턴스다. 수식이 든 문서는 열기 뒤 작업 스레드에서 작은 조판 요청 하나로 엔진을 미리 적재한다(열기를 기다리게 하지 않는다 — 복구 진입은 미리 적재하지 않는다). 채움 중 취소 · 실패면 연 문서(본문 저장소)를 닫는다. 결선의 계약은 [수식 Spec](../formula/docunote-formula-spec.md) §2.1 이 소유한다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/application/formula/FormulaOpenFill.kt:FormulaOpenFill` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorScreenHost`

### 35.7 수식 편집 패널 [계약]

수식은 편집 패널에서 넣고 고친다([ADR-0282](../../Decisions/ADR-0282-수식은편집패널에서넣고고치며조판은패널미리보기단계에서끝내레이아웃과편집명령이엔진을기다리지않는다.md)). 패널은 편집 위치에 붙는 카드 하나를 띄우는 모달 창이고(카드 위 = 미리보기 그림, 아래 = typst 소스 칸, 그 아래 인라인 / 블록 선택 · 닫기), 성공한 조판마다 문서의 그 수식을 고친다([ADR-0289](../../Decisions/ADR-0289-수식편집패널은성공한조판마다문서에반영하고패널세션을되돌리기한단위로묶는다.md)).

- **진입** — INSERT 탭 "수식 넣기": 선택이 수식 1 자와 정확히 같으면 그 수식의 재편집, 아니면 넣는 자리(커서 — 선택이 있으면 첫 반영이 그 범위를 대체)의 새 수식. 텍스트 입력 모드가 아니면 텍스트 입력으로 돌린다. 수식 box 안 손가락 tap: caret 대신 그 수식의 재편집(페이지 사각형 밖 tap 은 수식을 열지 않는다 — §24.5 ① · §24.10 · [Gesture Spec](../gesture/docunote-gesture-spec.md) §7.1 · [ADR-0290](../../Decisions/ADR-0290-수식box안손가락tap은caret을놓지않고그수식의편집패널을연다.md)).
- **서식** — 새 수식의 Run 서식은 열 때의 넣는 자리 서식(`SelectionFormat.insertionBase` 에 대기 서식을 얹은 값 — 대기 서식은 첫 반영의 `InsertFormula` 가 해제한다), 재편집 · 전환은 그 수식 Run 의 서식이다. 조판 글자 크기는 그 서식의 크기다.
- **조판** — 소스 · 표시 형식이 바뀔 때마다 작업 스레드에서 조판을 요청하고 대기는 최신 요청 하나만 남긴다. 기다리는 스레드를 인터럽트하지 않는다 — 조판 포트가 인터럽트를 시간 초과와 같이 처분해 작업자를 버리므로([수식 Spec](../formula/docunote-formula-spec.md) §5.2) 진행 중 조판은 끝까지 기다린다. 지금 입력과 다른 요청의 결과는 미리보기 · 반영에 쓰지 않는다. 빈 소스(공백만)는 조판하지 않는다.
- **반영** — 사용자가 소스 · 표시 형식을 바꾼 뒤 지금 입력의 조판이 성공하면 문서에 반영한다: 새 수식의 첫 반영은 `InsertFormula`, 이후는 `ReplaceFormula`(표시 형식이 바뀌면 전환 — §35.1). 반영 명령은 끝난 결과를 담아 엔진을 부르지 않는다. 실패 · 빈 소스 동안 문서는 마지막 성공(재편집이면 연 시점 수식, 새 수식은 첫 성공 전까지 넣지 않음)을 유지하고, 미리보기도 마지막 성공을 흐리게 보이며 진단(실패 종류 · 엔진 원문 · 소스 범위 밑줄)을 덧붙인다. 바꾸지 않고 닫으면 문서는 그대로다(결과 없는 수식을 연 그대로 닫아도 채우지 않는다).
- **되돌리기** — 패널 세션의 반영 전체가 되돌리기 1 단위다(§10.6).
- **닫힘** — 닫기 버튼 · 소스 칸 하드웨어 Enter(Shift 없음 — Shift+Enter 는 줄바꿈) · IME 완료 · 바깥 tap · back · Esc · 편집 화면 일시정지(`ON_PAUSE`). 취소는 없고 어느 닫힘이든 반영을 유지한다. 닫힘은 최종 입력의 조판 결과를 기다려 마지막 처분을 한 뒤 끝난다(그동안 카드는 남고 입력을 받지 않는다): 성공은 반영, 실패는 결과 없이 반영(문서에 자리 표지 — §35.6), 빈 소스는 재편집이면 `RemoveFormula`, 새 수식이면 넣은 것을 무른다(§10.6 — 되돌리기 항목 없음).
- **세션 · 선택** — 패널 창은 컴포지션에 있는 동안 편집형 양보 1 을 쥔다(§18.2 — 열림 = 편집형 claim 획득, 문서 세션 종료 · 선택 보존). 열 때 세션이 켜져 있었고 앱 안에서 닫혔으면 양보 해제 처분 · 활동 창 focus 회복 · 패널 키보드 하강이 끝난 뒤 세션을 다시 켠다(§18.8 · [ADR-0291](../../Decisions/ADR-0291-수식편집패널이앱안에서닫히면연시점에켜져있던문서입력세션을다시켠다.md)). 패널이 열린 동안 편집 화면은 키보드로 줄거나 펴지지 않는다 — 연 순간의 크기로 고정해 문서와 카드가 함께 머물고, 아래쪽 줄이면 키보드가 문서 위로 겹친다(카드는 키보드 위). 닫힌 뒤 활동 창 키보드가 고정값 이하로 내려오면 고정이 풀린다([ADR-0292](../../Decisions/ADR-0292-수식편집패널이열린동안편집화면크기를연순간그대로고정해키보드로줄지않게한다.md)).
- **커서 추종** — 패널이 열린 동안 커서 추종은 무동작이고, 닫힘 전이에서 지금 커서를 그 순간의 viewport 로 한 번 다시 평가한다([Renderer Spec](../renderer/docunote-renderer-spec.md) §20.4 규칙 11).
- **카드 배치** — 편집 위치 줄(새 수식은 열 때 커서의 caret, 재편집은 그 수식 글자) 아래가 기준이고 넘치면 위로 뒤집는다 — 뒤집은 카드의 아랫변(편집 위치 줄 윗변)도 아랫변 한계(화면 하단 여백 · 카드 안 focus 동안의 키보드 윗변 — §18.9 팝업과 같은 한계) 안일 때만이고, 아니면 아랫변을 그 한계에 맞춘다(편집 위치 줄을 가릴 수 있다). 앵커는 열 때 한 번 정한다 — 열린 동안 편집 화면 크기가 고정이라 앵커가 끝까지 맞다([UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §14.4).

**코드 대응**: `app/src/main/java/com/starpiece/docunote/application/formula/FormulaPanelViewModel.kt:FormulaPanelViewModel` · `app/src/main/java/com/starpiece/docunote/application/formula/FormulaPanelState.kt:FormulaPanelState` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:dispatchFormulaEdit` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/FormulaPanelHost.kt:FormulaPanelHost` · `app/src/main/java/com/starpiece/docunote/presentation/formula/panel/FormulaPanelCard.kt:FormulaPanelCard`

관련 ADR: [ADR-0281](../../Decisions/ADR-0281-수식은텍스트흐름안의원자이고인라인은대체문자1자블록은수식하나의문단이며수식끼리독립이다.md) · [ADR-0282](../../Decisions/ADR-0282-수식은편집패널에서넣고고치며조판은패널미리보기단계에서끝내레이아웃과편집명령이엔진을기다리지않는다.md) · [ADR-0287](../../Decisions/ADR-0287-결과가없거나무효인수식은편집화면열기에서만채우고다음편집저장에싣는다.md) · [ADR-0289](../../Decisions/ADR-0289-수식편집패널은성공한조판마다문서에반영하고패널세션을되돌리기한단위로묶는다.md) · [ADR-0290](../../Decisions/ADR-0290-수식box안손가락tap은caret을놓지않고그수식의편집패널을연다.md) · [ADR-0291](../../Decisions/ADR-0291-수식편집패널이앱안에서닫히면연시점에켜져있던문서입력세션을다시켠다.md) · [ADR-0292](../../Decisions/ADR-0292-수식편집패널이열린동안편집화면크기를연순간그대로고정해키보드로줄지않게한다.md)(§17)


## 36. 블록 수식 문단 편집 [계약]

블록 수식 문단은 표시 형식이 블록인 수식 Run 하나만 담은 문단이다([Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §3.7 · I-PA4 — 빈 carrier 도 두지 않는다). 커서는 그 안에서 수식 앞(offset 0) · 뒤(offset 1)에 선다. 편집 엔진은 문단을 만들거나 잇는 모든 자리에서 블록 수식과 다른 내용이 한 문단에 섞이지 않게 하고, 그 처분을 한 곳(`BlockFormulaParagraphs` — 블록 문단 서식 · 이웃 서식 · 두 문단 잇기 처분)에서 정한다([ADR-0288](../../Decisions/ADR-0288-블록수식문단은커서자리에넣고안의입력은이웃새문단으로보내며경계병합은빈쪽만지우고서식은넣은자리서식에서가운데정렬로둔다.md)). I-PA4 는 `Paragraph` 생성자가 검사하므로 처분을 빠뜨린 편집 경로는 예외로 끝난다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/document/model/Paragraph.kt:isBlockFormula` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/BlockFormulaParagraphs.kt:BlockFormulaParagraphs` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/BlockFormulaParagraphs.kt:BlockJoin`

### 36.1 넣는 자리 [계약]

`InsertFormula(piece, format)` 의 블록 표시 형식은 커서 문단 `P` · offset `c` · 길이 `L` 에 대해 위에서부터 첫 일치로 넣는다:

| 조건 | 결과(`P` 자리) |
|---|---|
| `P` 가 블록 수식 문단, `c == 0` | `[새 블록, P]` |
| `P` 가 블록 수식 문단, `c == 1` | `[P, 새 블록]` |
| `L == 0` | `P` 가 블록 수식 문단이 된다(id 유지) |
| `c == 0` | `[새 블록, P]` |
| `c == L` | `[P, 새 블록]` |
| 그 밖 | `P` 를 `c` 에서 나눠 그 사이에 새 블록(오른쪽은 새 id) |

커서는 블록 수식 문단의 수식 뒤(offset 1) · Upstream 이다. 비-collapsed 선택이면 선택 대체 프롤로그(§4.1.4)가 범위를 지운 뒤 접합점에서 위 규칙으로 넣는다. 넣는 UI 는 수식 편집 패널이다(§35.7).

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/engine/TextEditing.kt:insertFormula` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/CommandTraits.kt:traits`

### 36.2 문단 서식 [계약]

- **블록 수식 문단의 서식** — 넣은 자리 문단 서식에서 정렬만 가운데, 첫 줄 들여쓰기만 0 으로 바꾼다(줄 간격 · 좌우 들여쓰기 · 앞뒤 간격은 그대로). 넣은 뒤에는 다른 문단처럼 정렬 · 줄 간격을 바꿀 수 있다.
- **갈라져 나온 · 블록이 아니게 된 문단의 서식** — 블록 수식 문단에서 나눠 생긴 빈 문단(§36.4), 안의 입력으로 생긴 새 문단(§36.3), 수식을 지워 블록이 아니게 된 문단(§36.5 · §36.6)은 이웃 서식을 받는다: 그 문단을 뺀 같은 흐름 안 이웃 가운데 앞쪽으로 가장 가까운 블록 수식 문단이 아닌 문단의 서식, 없으면 뒤쪽으로 가장 가까운 것, 둘 다 없으면 기본 서식(`ParagraphFormat()`). 블록 수식 문단의 가운데 정렬이 이어 쓰는 본문으로 번지지 않는다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/engine/BlockFormulaParagraphs.kt:blockFormat` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/BlockFormulaParagraphs.kt:neighborFormat`

### 36.3 블록 수식 문단 안의 입력 [계약]

커서가 블록 수식 문단 안이면 텍스트 삽입(`InsertText` — 타이핑 · IME 확정 · 평문 붙여넣기)과 인라인 수식 넣기는 그 문단에 들어가지 않는다. 수식 앞(offset 0)이면 그 앞, 수식 뒤(offset 1)면 그 뒤에 빈 새 문단(서식 = 이웃 서식 §36.2)을 만들어 거기에 넣고, 커서는 새 문단의 넣은 글자 뒤다. 새 글자의 문자 서식은 승계 기준 F(§20.2 — 수식 Run 의 서식)이고 대기 서식(§4.3.3)이 있으면 그것이 우선한다. 줄바꿈이 든 텍스트는 segment 마다 같은 규칙을 탄다. IME 조합 교체(`ReplaceTextBeforeCursor`)가 수식을 덮으면 범위 삭제(§36.6) 뒤 그 자리에 넣는다. 블록 문단의 수식 앞 · 뒤에 블록 수식을 넣는 것은 §36.1.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/engine/TextEditing.kt:insertText`

### 36.4 문단 나누기 [계약]

블록 수식 문단에서 `InsertParagraphBreak` 를 하면 수식 앞(offset 0)이면 그 앞, 수식 뒤(offset 1)면 그 뒤에 빈 문단이 생긴다 — 그 빈 문단은 이웃 서식(§36.2)이고, 블록 수식 문단의 서식 · Run 은 그대로다(블록 쪽에는 빈 carrier 를 시드하지 않는다 — I-PA4). id 는 일반 나누기와 같아 왼쪽이 원 id 를 잇는다(수식 앞에서 나누면 빈 문단이 원 id, 블록 수식 문단이 새 id). 커서는 오른쪽 문단 머리다 — 수식 앞에서 나누면 블록 수식 문단의 수식 앞에 남는다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/engine/TextEditing.kt:insertParagraphBreak`

### 36.5 한 글자 삭제 · 경계 병합 [계약]

- **수식 삭제** — 수식 뒤 Backspace · 수식 앞 Delete 는 수식 1 자를 지운다(인라인과 같은 1 자 연산). 빈 문단이 남고 그 문단은 이웃 서식(§36.2)이다.
- **경계 병합** — 문단 머리 Backspace(앞 문단 + 현재) · 문단 끝 Delete(현재 + 다음 문단)의 두 문단에 블록 수식 문단이 끼면 처분은 다음과 같다(앞 = head, 뒤 = tail):

| head · tail | 처분 | 결과 · 커서 |
|---|---|---|
| 둘 다 블록 수식 문단이 아님 | 잇기 | 일반 병합(§4.2) |
| head 가 블록, tail 이 빈 문단 | head 만 남김 | tail 을 지운다. Backspace 커서는 수식 뒤, Delete 커서는 그대로(수식 뒤) |
| tail 이 블록, head 가 빈 문단 | tail 만 남김 | head 를 지운다 — 블록 수식 문단의 id · 서식 · Run 그대로, 커서는 수식 앞 |
| 그 밖(블록 + 글자 · 블록 + 블록) | 잇지 않음 | 문서는 그대로, 커서만 병합하려던 이웃 쪽 경계로 한 칸 — Backspace 는 앞 문단 끝, Delete 는 다음 문단 머리. outcome `BackspaceNoOp("block-formula-boundary (caret stepped)")` 이라 Undo 를 쌓지 않는다 |

잇지 않는 자리에서 이웃 문단에서 블록 쪽으로 누르면 다음 누름이 수식을 지우고(수식 뒤 Backspace · 수식 앞 Delete), 블록 수식 문단 안에서 바깥으로 누르면 커서가 이웃 문단으로 건너가 다음 누름은 이웃 문단의 글자를 지운다. 흐름(PermanentPage) 경계의 차단(§4.2.3 I-FP5)은 이 처분보다 먼저 걸린다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/engine/TextEditing.kt:deleteBackward` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/TextEditing.kt:deleteForward` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/TextEditing.kt:mergeWithPreviousParagraph` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/BlockFormulaParagraphs.kt:joinOf` · `app/src/main/java/com/starpiece/docunote/domain/editor/EditorResult.kt:BackspaceNoOp` · `app/src/main/java/com/starpiece/docunote/domain/editor/ExecutionOutcomeReasons.kt:BLOCK_FORMULA_BOUNDARY_REASON`

### 36.6 범위 접합 [계약]

범위 삭제(선택 삭제 §4.2.4 · 선택 대체 §4.1.4 · 넘침 페이지 삭제 §8.7)는 앞 잔여(시작 문단의 id)와 뒤 잔여(끝 문단의 id · 서식)를 §36.5 와 같은 처분으로 잇는다:

| 처분 | 결과 | 접합점(커서) |
|---|---|---|
| 잇기 | 일반 접합(앞 잔여의 id · 서식) | 앞 잔여 끝 |
| 앞만 남김(앞이 블록, 뒤 잔여가 빔) | 블록 수식 문단 | 수식 뒤 |
| 뒤만 남김(뒤가 블록, 앞 잔여가 빔) | 블록 수식 문단(끝 문단의 id · 서식) | 수식 앞 |
| 잇지 않음 | 두 문단 | 블록이 아닌 쪽의 이음 자리 — 앞 잔여가 블록이면 뒤 잔여 머리, 아니면 앞 잔여 끝 |

그래서 선택 대체로 친 글자는 블록 수식 문단이 남아도 남은 글자와 이어진다(예: 수식 뒤부터 다음 문단 중간까지 고르고 친 "z" 는 그 문단 나머지 앞에 붙는다). 시작 문단이 블록 수식 문단이었는데 결과가 블록이 아니면(수식이 범위에 들어 지워졌다) 그 문단은 이웃 서식(§36.2)이다. 넘침 페이지 삭제 뒤 커서 재사상은 끝 문단의 끝 offset 뒤 내용이 놓인 자리(이으면 앞 잔여 뒤, 잇지 않으면 끝 문단 머리부터)를 기준으로 한다. 블록 수식 문단과 다음 문단 사이의 문단 경계만 덮은 선택은 잇지 않음 처분이라 내용이 그대로인 채 `Success` 다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/engine/FlowRangeDeletion.kt:deleteFlowCharRange` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/FlowRangeDeletion.kt:DeleteFlowRangeResult` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/FlowRangeDeletion.kt:remapCursorAfterFlowRangeDeletion` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/SelectionEditing.kt:deleteSelection`

### 36.7 서식 · 교체 · 복사 [계약]

블록 수식 Run 의 문자 서식 규칙(글자 크기 · 색만 수식에 쓴다 §35.3)과 글자 크기 서식의 명령 안 재조판(§35.4 — 표시 형식 그대로 요청)은 인라인과 같다. 문단 서식(정렬 · 줄 간격)은 다른 문단처럼 바꾼다. `ReplaceFormula` 는 블록 ← 블록이면 내용만 바꾸고, 인라인 조각이면 블록 수식을 지운 빈 문단(이웃 서식)에 인라인 수식으로 전환한다(§35.1). 복사 · 붙여넣기에서 블록 수식 문단은 혼자 한 줄인 블록 조각이고 평문은 `$ 소스 $` 다(§24.2 · §37).

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/engine/Formatting.kt:retypesetResizedFormulas` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/ParagraphRunEdits.kt:replaceFormula`

관련 ADR: [ADR-0281](../../Decisions/ADR-0281-수식은텍스트흐름안의원자이고인라인은대체문자1자블록은수식하나의문단이며수식끼리독립이다.md) · [ADR-0282](../../Decisions/ADR-0282-수식은편집패널에서넣고고치며조판은패널미리보기단계에서끝내레이아웃과편집명령이엔진을기다리지않는다.md) · [ADR-0288](../../Decisions/ADR-0288-블록수식문단은커서자리에넣고안의입력은이웃새문단으로보내며경계병합은빈쪽만지우고서식은넣은자리서식에서가운데정렬로둔다.md)(§17)

## 37. 수식 복사 · 붙여넣기 [계약]

수식이 섞인 선택의 복사 · 잘라내기 · 붙여넣기다. 선택은 흐름 조각(§24.2)으로 뽑히고, 클립보드에는 평문(`$소스$` · `$ 소스 $`)과 — 수식이 있으면 — 앱 전용 표현(직렬화한 조각)이 한 클립에 함께 실린다(§24.4 · [ADR-0283](../../Decisions/ADR-0283-수식이섞인선택의복사는한클립에앱전용표현과평문typst소스를함께싣는다.md) · [ADR-0293](../../Decisions/ADR-0293-수식이섞인선택의앱전용표현은클립설명의extras에싣는다.md)). 앱 붙여넣기 경로(텍스트 메뉴 · Ctrl+V · 붙여넣기 키)는 앱 전용 표현이 맞으면 이 절의 흐름 조각 붙여넣기로, 아니면 평문 붙여넣기(`InsertText`)로 넣는다.

### 37.1 흐름 조각과 평문 [계약]

흐름 조각(`FlowFragment`)은 문단 목록이다(비지 않는다). 문단은 `Inline`(텍스트 · 인라인 수식 조각의 나열 — 비면 빈 줄) 또는 `BlockFormula`(표시 형식 블록 수식 하나)다. 텍스트 조각은 비지 않고 `'\n'` 이 없으며 서식을 싣지 않는다. 수식 조각은 수식 조각(소스 · 표시 형식 · 조판 결과)과 복사한 수식 Run 의 서식을 싣는다. 인라인 수식 조각은 표시 형식 인라인, 블록 조각은 블록이다 — 어긋난 값은 만들 수 없다(해독한 값도 같은 검사를 거친다).

평문 `plainText()` 는 조각 문단을 `"\n"` 으로 잇고 인라인 수식은 `$소스$`, 블록 조각은 `$ 소스 $` 다. 수식 소스 안의 줄바꿈은 그 평문에 그대로 실린다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/fragment/FlowFragment.kt:FlowFragment` · `app/src/main/java/com/starpiece/docunote/domain/editor/fragment/FlowFragment.kt:plainText`

### 37.2 조각 넣기 — `InsertFragment` [계약]

`InsertFragment(fragment, overrideFormat)` 은 조각을 한 명령(한 transaction · Undo entry 하나 — 연속 입력 묶음 대상이 아니다, §10.2.2)으로 넣는다. 명령은 조판하지 않는다 — 조각의 수식은 결과가 채워져 온다([ADR-0282](../../Decisions/ADR-0282-수식은편집패널에서넣고고치며조판은패널미리보기단계에서끝내레이아웃과편집명령이엔진을기다리지않는다.md) · §37.4). 비-collapsed 선택이면 선택 대체 프롤로그(§4.1.4)가 범위를 지운 뒤 접합점에서 넣는다. 조각이 빈 줄 하나뿐이면 문서를 바꾸지 않는 NoOp 이다.

결과 문단 배치는 "조각 문단마다 한 줄인 평문 붙여넣기" 와 같고 블록 수식 문단은 언제나 혼자 한 문단이다. 커서 문단 `P` · offset `c` 의 왼쪽을 `Lt`, 오른쪽을 `Rt`, 조각 문단을 `E1..En` 이라 할 때:

| 경우 | 결과 |
|---|---|
| `n == 1`, `Inline` | `P` 한 문단: `Lt + E1 + Rt` (id 유지) |
| `n == 1`, 블록 | §36.1 표와 같다 — `Lt` · `Rt` 중 비지 않은 것만 남기고 그 사이에 블록, 둘 다 비면 `P` 가 블록 수식 문단(id 유지) |
| `n ≥ 2` 첫 문단 | `E1` 이 `Inline` 이면 `Lt + E1`(id 유지 — 비어도 한 줄로 남는다), 블록이면 `Lt`(비지 않을 때만, id 유지) 뒤 블록 |
| 가운데 `E2..En-1` | 각자 새 문단 — `Inline` 은 `P` 의 문단 서식(블록 바로 뒤에 새로 여는 문단은 이웃 서식 §36.2), 빈 `Inline` 은 텍스트 서식 carrier, 블록은 §36.2 의 블록 문단 서식 |
| 끝 `En` | `Inline` 이면 `En + Rt` 한 문단, 블록이면 블록 뒤 `Rt`(비지 않을 때만). 블록이 둘 이상 이어져도 `Rt` 는 이어진 블록들의 마지막 블록 바로 다음 문단이다 |

커서가 블록 수식 문단 안이면 먼저 이웃 새 문단으로 옮긴다(§36.3). 커서는 `En` 이 `Inline` 이면 그 끝 · Upstream, 블록이면 그 블록 문단 offset 1 · Upstream 이고 선택은 collapsed 다. 블록 수식 문단을 걸친 범위를 잘라 같은 자리에 붙이면 잘라내기 전 문단 구조로 돌아온다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:InsertFragment` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/TextEditing.kt:insertFragment` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/SelectionReplacer.kt:continueAfterReplacement` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/CommandTraits.kt:traits`

### 37.3 서식 [계약]

텍스트 조각은 모두 한 서식으로 넣는다 — `overrideFormat`(대기 서식 소비분) ?: collapsed 면 접합점 착지 Run 서식, 범위 대체면 지우기 전 범위 첫 글자의 서식(§4.1.4 — 텍스트 붙여넣기와 같은 원천). 붙여 넣은 수식 뒤 텍스트도 이 서식이다(수식 Run 서식을 잇지 않는다). 수식은 조각에 실린 복사한 서식(글자 크기 · 색)을 쓰고 대기 서식을 받지 않는다([ADR-0294](../../Decisions/ADR-0294-붙여넣은수식은복사한수식의서식을유지하고같이붙인텍스트는넣는자리서식을따른다.md)). 텍스트 서식을 복사해 유지하는 것은 이 절의 범위 밖이다.

### 37.4 붙여넣기 준비와 적용 [계약]

수식이 든 조각의 붙여넣기는 두 단계다([ADR-0295](../../Decisions/ADR-0295-수식이든조각의붙여넣기는작업스레드에서준비하고메인에서적용한다.md)):

1. **준비** — `EditorViewModel.pasteFragment(fragment)` 가 메인에서 진입 시점을 기록한다(문서 판 `documentVersion` · 커서 · 선택, 대기 서식이 있으면 그것을 진입 선택 기준으로 소비한 텍스트 서식 — 대기 서식은 여기서 비워진다). 이어 작업 디스패처에서 조각 안 수식의 결과가 없거나 무효인 것만 그 수식 서식의 크기로 조판해 채우고(유효 판정의 폰트 digest 읽기 포함), 준비된 붙여넣기를 진입 순서대로 내보낸다(`preparedPastes`)
2. **적용** — 편집 화면이 준비된 붙여넣기를 수집해 키 경로의 클립보드 동작과 같은 IME 규율로 감싼다: 조합 확정 → `applyPreparedPaste` → IME 버퍼 초기화. 문서 판이 진입 때와 같으면 진입 시점 커서 · 선택 위에서, 다르면 지금 커서 · 선택 위에서 `InsertFragment` 를 실행한다 — 커서 · 선택만 바꾸는 명령(메뉴 경로의 직후 선택 접기 등)은 문서 판을 올리지 않아 진입 때 고른 범위가 대체된다

편집 화면을 떠나 ViewModel 이 정리되면 진행 중인 준비는 버린다. 수식이 없는 붙여넣기는 평문 경로라 이 두 단계를 타지 않는다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:pasteFragment` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:applyPreparedPaste` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/PreparedPaste.kt:PreparedPaste` · `app/src/main/java/com/starpiece/docunote/domain/editor/fragment/FlowFragmentLayoutFill.kt:fillInvalid` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorCommandHub.kt:onPreparedPaste`

### 37.5 앱 전용 표현 [계약]

앱 전용 표현은 조각을 직렬화한 문자열이고, 클립 설명 extras 에 실린다([ADR-0293](../../Decisions/ADR-0293-수식이섞인선택의앱전용표현은클립설명의extras에싣는다.md)). 직렬화 · 해독은 코덱 포트 `FlowFragmentCodec` 이고 구현은 Document Management 모듈이다([Storage Spec](../storage/docunote-storage-spec.md)). 해독은 실패를 예외 대신 null 로 돌려주고(평문 붙여넣기로 강등), 해독한 수식의 조판 결과가 렌더러 형상 검사([Formula Spec](../formula/docunote-formula-spec.md) — 그룹 중첩 상한 · 유한 계수 · 음수 아닌 길이)에 어긋나면 그 결과만 버린다 — 수식은 남고 붙여넣기 준비가 다시 조판한다([ADR-0296](../../Decisions/ADR-0296-붙여넣기표현의조판결과는해독때구조를검사하고어긋난결과만버려다시조판한다.md)).

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/fragment/FlowFragmentCodec.kt:FlowFragmentCodec`

관련 ADR: [ADR-0283](../../Decisions/ADR-0283-수식이섞인선택의복사는한클립에앱전용표현과평문typst소스를함께싣는다.md) · [ADR-0293](../../Decisions/ADR-0293-수식이섞인선택의앱전용표현은클립설명의extras에싣는다.md) · [ADR-0294](../../Decisions/ADR-0294-붙여넣은수식은복사한수식의서식을유지하고같이붙인텍스트는넣는자리서식을따른다.md) · [ADR-0295](../../Decisions/ADR-0295-수식이든조각의붙여넣기는작업스레드에서준비하고메인에서적용한다.md) · [ADR-0296](../../Decisions/ADR-0296-붙여넣기표현의조판결과는해독때구조를검사하고어긋난결과만버려다시조판한다.md)(§17)

## 38. 올가미 선택 · 묶음 조작 · element 클립보드 [계약]

손글씨 · 도형 · 이미지를 올가미로 골라 한꺼번에 옮기고 지우며, element 를 복사해 앱 안 문서 사이에 붙인다. 손글씨는 이 경로로만 선택된다 — 탭 첫 선택의 후보는 도형 · 이미지 그대로다(§28.4 · [ADR-0133](../../Decisions/ADR-0133-첫선택hit의합성역순과선택가능후보한정.md) 후속 기록). 결정 근거는 [ADR-0298](../../Decisions/ADR-0298-올가미는입력모드이고올가미모드에서스타일러스는언제나올가미를그리며선택조작은손가락이한다.md)(입력 모드 · 포인터 분리) · [ADR-0299](../../Decisions/ADR-0299-올가미는보이는잉크에일부라도걸친element를고르고종류필터는후보술어로만작동한다.md)(판정) · [ADR-0300](../../Decisions/ADR-0300-묶음선택은한페이지소유이며이동은비악화벽과포인터기준페이지전환을따르고변경은다건원자명령하나다.md)(묶음 · 이동 · 다건 명령) · [ADR-0301](../../Decisions/ADR-0301-element클립보드는앱안문서간이고시스템클립보드표지로최신클립을가른다.md)(클립보드)이다.

### 38.1 다건 overlay 명령 [계약]

`AddOverlays` · `RemoveOverlays` · `ReplaceOverlays` · `RelocateOverlays` 는 단건 명령(§5 · §13)과 같은 대상 해상 · 폴백 사다리 · 격상 · 리스트 위치 규칙을 여러 element 에 적용하는 한 transaction 이다 — Success 1회 = Undo entry 1개(연속 입력 묶음 대상 아님), 실행 속성은 단건과 같다(`EditorCommand.traits()`). **전부 아니면 무**: 목록이 비었거나, 목록 안에 같은 id 가 둘 있거나, 하나라도 조건에 어긋나면(추가 — 이미 문서 어느 페이지에 있는 id, 제거 · 교체 — 그 페이지에 없는 id, 재배치 — 원천이 PermanentPage 가 아니거나 id 를 하나라도 갖지 않음 · 대상 부재 · 원천과 대상이 같음) NoOp 이고 입력 Document 그대로다. 조건 검사는 대상 해상보다 먼저라 NoOp 은 폴백 관측을 남기지 않는다.

| 명령 | 쓰임 | 처리 |
|---|---|---|
| `AddOverlays(target, elements)` | 붙여넣기 | 대상 페이지 끝에 목록 순서대로 넣는다. 대상이 EphemeralPage 면 한 번 격상해 전부 넣는다(`OverlayAdded`) |
| `RemoveOverlays(pageId, ids)` | 묶음 삭제 · 잘라내기 | 그 페이지에서 전부 뺀다 |
| `ReplaceOverlays(pageId, elements)` | 같은 페이지 묶음 이동 | id 가 같은 element 를 제자리 교체 — 겹침 층 안 순서가 바뀌지 않는다 |
| `RelocateOverlays(from, to, elements)` | 묶음의 페이지 전환 이동 | 원천에서 빼고 대상 끝에 목록 순서대로 넣는다. 대상 존재를 원천 수정 전에 검사한다 |

**재배치의 격상 실패**: 대상이 EphemeralPage 이고 격상이 실패하면 원천 제거까지 버린 **입력 Document 그대로** `OverlayAdded(PromotionFailed)` 다 — 단건 `RelocateOverlay` 도 같다(격상 실패로 element 가 사라지지 않는다). 좌표는 해석하지 않는다 — element 는 이미 대상 page-local 로 정합된 채 들어온다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:AddOverlays` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/OverlayEditing.kt:addAll` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/OverlayEditing.kt:removeAll` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/OverlayEditing.kt:replaceAll` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/OverlayEditing.kt:relocateAll` · `app/src/main/java/com/starpiece/docunote/domain/editor/engine/OverlayEditing.kt:relocate`

### 38.2 올가미 모드와 입력 [계약]

올가미 도구는 DRAW 탭의 다섯째 도구(펜 · 필압 펜 · 형광펜 · 지우개 다음)이고, 고르면 입력 모드가 `InputMode.Lasso` 가 된다(이미 올가미 모드면 무동작, 이미지 배치 모드는 취소, IME 세션 종료 — §18.8). 올가미 모드인 동안 DRAW 탭은 색 · 두께 대신 **종류 필터**(손글씨 · 도형 · 이미지 세 칸 — 처음엔 셋 모두 켜짐, 마지막 하나는 끌 수 없다)를 보이고, 펜 버튼은 선택 표시가 꺼진다 — 펜 · 지우개 버튼을 누르면 그 도구로 돌아가며 입력 모드는 텍스트 입력이 된다(도형 도구 무장 중의 펜 설정 변경은 입력 모드를 건드리지 않는다).

| 입력 | 올가미 모드에서 |
|---|---|
| 스타일러스 | 언제나 올가미를 그린다 — 현재 선택 위에서 시작해도 새 올가미다. 길게 눌러도 메뉴가 없다 |
| 한 손가락 — 현재 선택(묶음 경계 · 선택된 도형 · 이미지의 핸들 · 본체) 위 | 그 선택의 조작 — 끌면 이동(단일 선택은 크기 · 회전 핸들 포함), 떼거나 길게 누르면 메뉴를 다시 띄운다 |
| 한 손가락 — 그 밖 | 올가미를 그린다. 정지 길게 누르기는 element 클립이 최신일 때 붙여넣기 메뉴(§38.6) |
| 두 손가락(그리기 시작 창 안) | 확대 · 이동 — 진행 중 올가미는 거두고 아무것도 고르지 않으며 선택은 그대로다. 올가미의 시작 창은 시간만 본다 — 첫 손가락이 미끄러졌거나 페이지 밖 · 문서 밖에서 시작했어도 창 안이면 같다([Gesture Spec](../gesture/docunote-gesture-spec.md) §9.2) |
| 지우개 입력(지우개 끝 · 측면 버튼) | 지운다(입력 모드 무관 — [Gesture Spec](../gesture/docunote-gesture-spec.md) §11.1) |

판정은 제스처 엔진의 진입 판정 하나가 내린다([Gesture Spec](../gesture/docunote-gesture-spec.md) §11.1 · §6). 올가미 모드를 떠나면(다른 모드로 — 펜 버튼 · 도형 도구 · 이미지 배치 진입 등) 그 모드에서 만든 묶음 선택과 올가미가 넘긴 단일 선택을 함께 푼다. 올가미 모드에 들어갈 때는 기존 단일 선택을 푼다(`ModeSelectionGuard` — 텍스트 입력 밖 모드 진입 규칙 그대로).

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/input/InputMode.kt:InputMode` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorCommandHub.kt:onLassoToolSelected` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LassoKindToggle.kt:toggledLassoKinds` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SelectionLifecyclePolicy.kt:SelectionLifecyclePolicy`

### 38.3 올가미 판정과 결과 [계약]

올가미는 손을 뗄 때 판정한다. 점은 올가미를 시작한 페이지(소유 페이지) 기준 page-local EMU 로 잘림 없이 누적되고(페이지 밖으로 이어 그릴 수 있다), 경로는 닫힌 다각형으로 본다. 시작이 페이지 사각형 밖 · 문서 밖이거나, 화면 경로 길이가 touch slop 이하인 작은 올가미이거나, 손가락 판정이 tap · 점이면 아무것도 고르지 않는다(선택을 모두 푼다). 손가락이 페이지 밖 · 문서 밖에서 시작하면 그 처분을 시작 창 동안 미룬다 — 창 안에 두 번째 손가락이 오면 처분 없이 확대 · 이동이다([Gesture Spec](../gesture/docunote-gesture-spec.md) §9.2, [ADR-0305](../../Decisions/ADR-0305-올가미경로의시작창은시간만으로닫고손가락의페이지밖시작은시작창동안처분을미룬다.md)).

element 는 **보이는 잉크에 일부라도 걸치면** 고른다 — 획은 잉크 경로(점 사이 선분까지 · 잉크 반폭 포함), 도형은 보이는 형상(채우기 없는 닫힌 도형은 테두리만), 이미지는 회전 사각형 면. 후보는 소유 페이지의 element 중 종류 필터가 켠 종류뿐이다(필터는 후보 술어로만 작동한다). 판정 산식은 [LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md) §11.4 가 소유한다.

| 고른 결과 | 처분 |
|---|---|
| 없음 | 선택을 모두 푼다 |
| 도형 · 이미지 하나(손글씨 없음) | 기존 단일 선택으로 넘기고 그 메뉴를 띄운다 — 조작은 단일 선택 규칙(§30) |
| 그 밖(둘 이상, 또는 손글씨 포함) | 묶음 선택 — 소유 페이지와 고른 id 를 쥐고 묶음 메뉴를 띄운다 |

묶음 선택은 고른 element 가 문서에서 하나라도 사라지면(Undo · 다른 경로의 삭제) 풀린다. 묶음의 경계는 고른 element 잉크 경계의 합집합이다(획 = LOD 로 그린 렌더 곡선 · 끝 캡 · 반폭이 넘지 않는 상한 — [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §3.9, [ADR-0306](../../Decisions/ADR-0306-획잉크경계는LOD렌더곡선의제어점상한으로element만으로산출한다.md)).

**코드 대응**: `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/LassoSelectionController.kt:selectByLasso` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/LassoSelectionController.kt:selectNothing` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:hitTestLasso` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:runLassoPath`

### 38.4 묶음 이동 · 삭제 [계약]

손가락이 묶음 경계를 화면 hit 반경(element 핸들 hit 반경과 같은 24 dp)만큼 넓힌 사각형 안에 내려와 끌면 묶음이 이동한다 — 고른 element 의 상대 위치를 유지한 채 같은 변위로 옮긴다.

- **비악화 벽**: 잡은 순간 묶음 합집합 잉크 경계가 페이지 밖으로 넘친 양을 허용량으로 잡고, 이동 결과가 그보다 더 넘치지 않게 축별로 멈춘다 — 밖에 걸친 채 잡은 묶음은 더 나가지 않고 들어오는 쪽으로만 자유롭다. 다 들어온 뒤에는 단일 element 와 같은 벽이다(§30.1). 산식은 [LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md) §19.7 의 `bundleMoveDelta` 다. 벽에 막힌 동안은 막힌 변이 밝아진다(§39).
- **페이지 전환**: 포인터 band 가 바뀌는 순간 그 band 가 묶음 소유 페이지와 다르면 묶음 전체를 그 페이지 소유로 옮기고 허용량을 0 으로 — 그 순간 새 페이지 안으로 들어온다(판정 기준은 단일 element 와 같은 포인터 band, §30.2).
- **놓기**: 같은 페이지면 `ReplaceOverlays`, 전환했으면 `RelocateOverlays` 한 번 — Undo 1회로 원위치. 변위가 0 이면 dispatch 하지 않는다. 취소(두 손가락 승격 · 시스템 취소)는 문서를 바꾸지 않는다.
- **삭제 · 잘라내기**: `RemoveOverlays` 한 번 뒤 선택을 지운다.
- **미리보기 값**: 끄는 동안 문서를 바꾸지 않고 이동 미리보기 `BundleMovePreview(sourcePageId, ownerPageId, grabbed, offsetEmu)` 만 낸다 — 잡은 element 목록(원천 페이지 page-local)은 이동 내내 같은 인스턴스이고 바뀌는 것은 누적 변위(소유 페이지 page-local 로 옮기는 총 EMU — 페이지 전환의 원점 차 포함)와 소유 페이지뿐이다. 끄는 프레임마다 옮긴 사본 목록을 만들지 않는다([ADR-0302](../../Decisions/ADR-0302-묶음이동미리보기는grab시점기하를한번기록하고레이어이동으로옮기며비용은같은문서단일element끌기대비로판정한다.md)). 합집합 잉크 경계는 메뉴 anchor · 손가락 재-grab 입력이라 프레임마다 낸다.

묶음에는 크기 조절 · 회전 · 겹침 순서가 없다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/LassoSelectionController.kt:BundleMovePreview` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/LassoSelectionController.kt:beginMove` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/LassoSelectionController.kt:moveBy` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/LassoSelectionController.kt:rebaseOwner` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/LassoSelectionController.kt:finishMove` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/LassoSelectionController.kt:delete` · `app/src/main/java/com/starpiece/docunote/domain/layout/ElementPagePlacement.kt:bundleMoveDelta`

### 38.5 element 클립보드 [계약]

**복사**: 고른 element(묶음 · 단일 선택)를 합성 순서로 모으고, 획 · 이미지 원본을 작업 디스패처에서 꺼내(문서 원본 조회의 `require`) 앱 수명 클립보드에 쥔다 — 마지막 복사 하나. 이어 시스템 클립보드에 **표지**를 쓴다: 빈 평문 클립과 그 클립 설명 extras(`com.starpiece.docunote.clip.elements` 키)의 값(쥔 클립의 값과 같은 임의 문자열). 원본을 읽지 못하면 클립보드 · 표지를 바꾸지 않고 "복사하지 못했습니다" 를 알린다. **잘라내기**는 복사가 성공한 뒤 그 선택이 그대로일 때만 삭제 경로(묶음 `RemoveOverlays`, 단일 선택은 메뉴 "삭제" 와 같은 경로)를 탄다 — 복사가 실패하면 지우지 않는다.

**최신 판정**: 시스템 클립보드의 최신 클립 설명의 표지가 쥔 클립의 값과 같을 때만 element 클립이 최신이다 — 그 뒤 다른 앱 · 앱 안에서 텍스트를 복사하면 텍스트 붙여넣기가 된다. 판정은 클립 설명만 읽는다(내용 read 알림 없음). 표지 클립은 텍스트 붙여넣기 술어가 비활성으로 처분한다(§24.4).

**붙여넣기**: element 클립이 최신일 때만 붙인다.

1. 사본 — 모든 element 에 새 id. 획은 새 원본 키를 같은 원본으로 고정한다(같은 키 획 둘은 저장이 거부한다). 이미지는 같은 문서면 같은 원본 키(메모리에 고정 · 상주 원본이 없을 때만 쥔 원본으로 고정 — 확인과 고정은 저장소 잠금 안 한 번, `BodyPinning.pinIfAbsent`. 나눠 하면 그 사이 상주 적재가 같은 키를 올려 고정이 실패할 수 있다), 다른 문서면 새 키로 고정한다. 고정은 dispatch 보다 먼저다.
2. 위치 — 사본 합집합 **표시** 경계의 중심을 누른 점(없으면 대상 페이지 가운데)에 놓고, 합집합 **잉크** 경계가 페이지 밖이면 최소한으로 들인다(`ElementPagePlacement.translationInto`).
3. `AddOverlays` 한 번 — Undo 1회. 각 element 는 원래 zOrder(겹침 층)와 상대 순서를 지킨다.
4. 결과 선택 — 입력 모드를 올가미로 바꾸고 붙인 결과를 §38.3 결과 규칙으로 선택한다(도형 · 이미지 하나면 단일 선택). 이미 올가미 모드면 곧바로, 아니면 모드 전환이 선택 수명 정책에 반영된 뒤(정책의 모드 진입 처분이 같은 프레임에 만든 선택을 풀지 않게) 적용한다. 붙이지 못했으면(최신 아님 · NoOp · 격상 실패) 모드도 바꾸지 않는다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementClipboardController.kt:copy` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementClipboardController.kt:paste` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementClipboardController.kt:hasLatestClip` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementClipboard.kt:ClippedElements` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SystemTextClipboardHost.kt:SystemTextClipboardHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/ElementEditActions.kt:onInputModeApplied`

### 38.6 메뉴 · 붙여넣기 진입 · 키 [계약]

| 표면 | 항목 · 동작 |
|---|---|
| 묶음 메뉴 | 잘라내기 · 복사 · 삭제. 올가미 직후 자동으로 뜨고, 묶음 위 손가락 떼기 · 길게 누르기로 다시 뜬다. 합집합 잉크 경계 위(공간이 없으면 아래)에 4 dp 떨어져 뜨고, 밖을 누르면 닫힌다(선택은 남는다). 이동을 시작하면 닫힌다 |
| 단일 선택 메뉴 | 잘라내기 · 복사를 맨 앞에 더한다(도형 7행 · 이미지 8행 — §28.3). 복제(클립보드를 거치지 않는 즉시 사본)는 없다 |
| `Caret` 메뉴(텍스트 입력 모드의 빈 곳 길게 누르기) | 붙여넣기 — element 클립이 최신이면 길게 누른 점에 붙인다(§24.4) |
| 올가미 붙여넣기 메뉴 | 올가미 모드에서 손가락 정지 길게 누르기 — element 클립이 최신일 때만 그 점에 "붙여넣기" 하나를 띄운다. 나머지 끌기는 흡수한다 |

**키**: 편집형 필드가 focus 를 쥐지 않은 KeyDown 에서 텍스트 경로 · 비활성 세션 처분(§18.8)보다 먼저 판정한다.

| 키 | 조건 | 동작 |
|---|---|---|
| Ctrl+X · Ctrl+C · `Key.Cut` · `Key.Copy` | element 선택(묶음 또는 단일)이 있다 | 잘라내기 · 복사 |
| Delete · Backspace | element 선택이 있다 | 삭제 |
| Ctrl+V · `Key.Paste` | element 클립이 최신이다(선택 · 세션 무관 — 텍스트 편집 중에도 먼저) | 하이라이트 페이지(페이지 명령 대상) 가운데에 붙여넣기 |

element 조작(묶음 이동 포함) 중에는 element 경로로 보내지 않는다(Ctrl 단축키는 소비만 — 기존 처분). 그 밖의 키는 기존 경로다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorKeyRouting.kt:resolveElementKeyAction` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/ElementEditActions.kt:ElementEditActions` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/BundleMenuAction.kt:BundleMenuAction` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/SelectedElementMenuAction.kt:selectedElementMenuActionsFor` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/text/TextContextMenuController.kt:CaretPress`

### 38.7 표시 [계약]

- 진행 중 올가미 — 소유 페이지 위 점선(화면 1.5 dp 두께 · 6 dp / 4 dp 간격, 파란색).
- 묶음 선택 — 고른 element 마다 되돌림 강조와 같은 형상 · 색을 피크 알파로 고정해 칠하고(페이드 없음 — [Renderer Spec](../renderer/docunote-renderer-spec.md) §23 의 형상 · 색 재사용, 되돌림 강조와 별도 상태), 합집합 잉크 경계를 같은 규격의 점선 사각형으로 그린다.
- 이동 중 — 잡은 element 본체를 기존 획 · 도형 · 이미지 렌더러로 자르지 않고 그리고(고른 획의 페이지 밖 몫도 보인다 — 강조 · 점선도 자르지 않는다), 문서 합성은 그 id 를 건너뛴다. 본체 · 강조 · 점선 사각형은 원천 페이지 자리에 한 번 그려 두고 변위는 레이어 이동으로만 따른다 — 끄는 프레임마다 경로 생성 · 강조 기하 산출 · 표시 목록 재기록을 하지 않는다([ADR-0302](../../Decisions/ADR-0302-묶음이동미리보기는grab시점기하를한번기록하고레이어이동으로옮기며비용은같은문서단일element끌기대비로판정한다.md)). 원본(획 점 · 이미지 비트맵)이 이동 중 올라오면 다시 그린다.
- 멈춘 묶음 선택의 페이지 밖 몫 — 고른 획 가운데 잉크 경계가 기준 페이지 밖에 걸친 획은 그 페이지 사각형 밖으로만 잘라 같은 잉크로 그린다(페이지 안 몫은 문서 렌더가 그린다 — 두 번 그리지 않는다). 그래서 고른 획은 멈춤 · 끌기 · 놓은 뒤 모두 페이지 밖 몫까지 보이고, 선택을 풀면 다시 문서 렌더대로 잘린다([ADR-0307](../../Decisions/ADR-0307-고른획의페이지밖몫은묶음선택층이같은잉크로그린다.md)).

화면 전용 표시라 PDF · 썸네일에 나오지 않는다. 층 배치는 [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §14 가 소유한다.

**코드 대응**: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/LassoSelectionLayer.kt:LassoSelectionLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/LassoPreviewLayer.kt:LassoPreviewLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/LassoSelectionLayer.kt:movingBundleIds` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/LassoSelectionLayer.kt:bundleLayerTranslationPx` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/LassoSelectionLayer.kt:drawOffPageStrokeBodies`

관련 ADR: [ADR-0298](../../Decisions/ADR-0298-올가미는입력모드이고올가미모드에서스타일러스는언제나올가미를그리며선택조작은손가락이한다.md) · [ADR-0299](../../Decisions/ADR-0299-올가미는보이는잉크에일부라도걸친element를고르고종류필터는후보술어로만작동한다.md) · [ADR-0300](../../Decisions/ADR-0300-묶음선택은한페이지소유이며이동은비악화벽과포인터기준페이지전환을따르고변경은다건원자명령하나다.md) · [ADR-0301](../../Decisions/ADR-0301-element클립보드는앱안문서간이고시스템클립보드표지로최신클립을가른다.md)(§17)

## 39. 경계 막힘 하이라이트 [계약]

element 를 끄는 조작이 페이지 벽(§30 · §38.4)에 막히면, 막힌 변의 접촉 구간 주변을 화면에서 잠깐 밝혀 왜 멈췄는지 보여 준다. 배치 결과(element 기하)는 바꾸지 않는다 — 판정을 읽기만 한다([ADR-0308](../../Decisions/ADR-0308-element조작이페이지벽에막히면막힌변의접촉구간을파랑네온으로잠깐밝힌다.md)).

### 39.1 막힌 변 [계약]

**막힌 변**은 포인터를 그대로 따른 후보(벽 적용 전)가 그 조작의 벽을 넘는 쪽의 **페이지 변**이다. 변마다 판정하므로 모서리에 막히면 두 변이 함께 막힌다. 경계에 딱 닿은 자리는 막힘이 아니다. 판정은 배치 산식 `ElementPagePlacement` 한 곳이 한다([LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md) §19).

| 조작 | 벽 적용 전 후보 | 벽 · 막힌 변 |
|---|---|---|
| 이동 · 페이지 전환 (§30.1 · §30.2) | 손가락을 그대로 따른 clamp 전 위치의 잉크 경계 | `blockedSides` — 축이 페이지 이하면 넘은 쪽 변, 페이지보다 큰 축은 덮는 범위에 빈틈이 생기는 반대쪽 변. 전환 직후에는 새 페이지의 진입 변이 막힐 수 있다 |
| 리사이즈 · crop 마크 (§30.3) | 포인터 변위로 만든 후보 | `WallSlide.blocked` — 각 페이지 변과 grab 시점 잉크 경계 가운데 바깥을 벽으로, 후보가 넘는 변. grab 시점에 이미 밖이던 element 는 그 바깥 자리 안에서 줄이면 막힘이 아니다. 이동 한도로 결과가 뒤처진 프레임도 규칙 결과의 값이다 |
| crop rect 이동 (§30.3) | source 안만 지킨 자리 | 페이지 영역이 결과를 바꿨을 때만 막힘이고 그 자리의 잉크 경계로 `blockedSides` 다. source 끝에만 막히거나 페이지 영역과 source 영역이 겹치지 않으면 막힘이 아니다 |
| 올가미 묶음 이동 (§38.4) | 손가락 누적 변위 | `BundleMove.blocked` — 이 프레임의 비악화 벽(페이지를 허용 초과량만큼 넓힌 사각형)을 넘은 변 |
| 도형 그리기 끝점 ([Shape Spec](../shape/docunote-shape-spec.md) §4.4) | clamp 전 포인터 끝점 | `DrawingEndpoint.blocked` — 끝점이 페이지 사각형에서 선 잉크 돌출량만큼 안쪽 사각형 밖인 변 |

회전 · crop rect 회전은 조작 중 막지 않으므로(§30.4) 막힌 변이 없다. 그리는 선은 언제나 페이지 변이다 — grab 시점 바깥 자리 · 넓힌 벽 자리에 긋지 않는다.

### 39.2 막힘 상태 [계약]

조작 controller 가 막힌 동안 막힘 상태 `BoundaryBlock(pageId, sides, contactBounds)` 를 ephemeral StateFlow 로 내고, 막히지 않으면 null 이다 — 도형 · 이미지 조작은 `ElementTransformController.boundaryBlock`(두 ViewModel 이 `shapeBoundaryBlock` · `imageBoundaryBlock` 으로 전달), 도형 그리기는 `ShapeViewModel.drawingBoundaryBlock`, 올가미 묶음 이동은 `LassoSelectionController.boundaryBlock`.

- `pageId` 는 조작 중 owner 페이지(이동 중 전환하면 새 페이지)다.
- **접촉 경계** `contactBounds` 는 지금 보이는 결과의 잉크 경계다(묶음은 미리보기 위치의 합집합 잉크 경계, 그리는 도형은 확정과 같은 element 의 잉크 경계). 결과가 벽을 따라 미끄러지면 프레임마다 바뀐다.
- grab · release · 끌기 취소 · 선택 바뀜 · 선택 해제 · crop 세션 커밋 · 세션 취소, 묶음의 놓기 · 취소 · 선택 해제, 그리기의 시작 · 확정 · 폐기 · 취소에서 null 로 돌아간다.

### 39.3 표시 [계약]

- **범위** — 막힌 변마다 **접촉 구간**을 밝힌다: 접촉 경계를 그 변 방향으로 투영해(왼쪽 · 오른쪽 변은 세로 범위, 위 · 아래 변은 가로 범위) 페이지 변 길이로 자른 구간이다. 모든 조작 · 종류에 같은 정의라, 회전 도형 · 대각선으로 그리는 선은 실제로 닿은 점보다 길게 켜진다. 구간 양 끝에서는 빛 반지름의 원으로 둥글게 옅어진다 — 페이지 변 길이 밖으로도 번지고, 끝이 페이지 모서리 가까이 있으면 빛이 모서리를 돌아 옆 변 바깥까지 이어진다. 빛은 그 페이지 용지를 덮지 않는다.
- **효과** — 변 위에 따로 긋는 선 없이, 접촉 구간 선분까지의 거리 하나로 정해지는 빛(네온)을 용지 밖에 둔다 — 변 위 정점 알파에서 빛 반지름까지 ease-out 곡선으로 옅어지고, 용지 안 element 잉크를 덮지 않는다. 두 변이 모서리에서 함께 막히면 빛이 모서리를 사분원으로 돌아 이어진다. 빛이 겹치는 자리(모서리 · 한 변이 옅어지는 동안)는 더하지 않고 밝은 쪽이 남는다. 색은 테마마다 하나다 — 밝은 테마는 element 선택 chrome 과 같은 파랑(`#0000FF` — 정본 `ElementChromeColors.CHROME_ARGB`), 어두운 테마는 휘도 높고 채도 낮은 파랑(정본 `BoundaryHighlightStyle.DARK_THEME_ARGB`)이고, 테마는 편집 화면 배경 휘도로 판정한다. 선택 chrome 은 흰 용지 위에 그려지므로 어두운 테마에서도 `#0000FF` 다. 이웃 페이지를 마주한 변(편집 화면은 이웃 페이지 사이에 페이지 간격이 있다 — [Renderer Spec](../renderer/docunote-renderer-spec.md) §3.4)에서도 빛은 바깥(페이지 간격 쪽)으로 번지고, 빛 반지름이 화면의 간격보다 크면 이웃 페이지 가장자리까지 닿는다 — 어두운 테마에서 이웃 페이지 흰 용지에 닿은 부분은 옅게 보인다.
- **규격** — 빛 반지름은 화면 dp 라 배율과 무관하게 같은 폭으로 보인다(표시 시점 배율로 역보정). 시작값은 빛 반지름 24 dp · 정점 알파 0.8 · 곡선 `cubic-bezier(0, 0, 0.58, 1)` · 어두운 테마 색 `#A8C7FA` 이고, 값의 정본은 코드 상수(`BoundaryHighlightStyle`)다.
- **시간** — 막히면 즉시 켠다. 막힌 변이 빠지거나 손을 떼면(상태가 없어지면) 그 변은 마지막 구간에 남아 150 ms 동안 선형으로 옅어져 사라진다. 다시 막히면 즉시 켠다. 그래서 손을 뗀 뒤에는 페이드가 끝나면 남지 않는다.
- **화면 전용** — 편집 캔버스의 형제 레이어가 그린다(층 배치는 [UI 조립 Spec](../ui-assembly/docunote-ui-assembly-spec.md) §14.2). 렌더 파이프라인 밖이라 저장 · PDF · 썸네일에 나오지 않는다([Renderer Spec](../renderer/docunote-renderer-spec.md) §27).

**코드 대응**: `app/src/main/java/com/starpiece/docunote/domain/layout/ElementPagePlacement.kt:blockedSides` · `app/src/main/java/com/starpiece/docunote/domain/layout/ElementPagePlacement.kt:drawingEndpoint` · `app/src/main/java/com/starpiece/docunote/domain/layout/PageSides.kt:PageSides` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/BoundaryBlock.kt:BoundaryBlock` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementTransformController.kt:boundaryBlock` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/ShapeViewModel.kt:drawingBoundaryBlock` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/LassoSelectionController.kt:boundaryBlock` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/BoundaryHighlightLayer.kt:BoundaryHighlightLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/BoundaryHighlightTracker.kt:BoundaryHighlightTracker` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/BoundaryHighlightGeometry.kt:contactSpanEmu` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/BoundaryHighlightGeometry.kt:boundaryGlowSegment` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EdgeGlowPainter.kt:EdgeGlowPainter` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/BoundaryHighlightStyle.kt:BoundaryHighlightStyle` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/util/ElementChromeColors.kt:ElementChromeColors`

관련 ADR: [ADR-0308](../../Decisions/ADR-0308-element조작이페이지벽에막히면막힌변의접촉구간을파랑네온으로잠깐밝힌다.md)(주 소유) · [ADR-0309](../../Decisions/ADR-0309-도형그리기끝점clamp는배치산식한함수가하고사각형clamphelper는domain에둔다.md)(그리기 끝점 clamp 자리 — §39.1) · [ADR-0238](../../Decisions/ADR-0238-렌더파이프라인은문서만그리고화면표시효과는형제레이어가그린다.md)(화면 전용 — §39.3) · [ADR-0310](../../Decisions/ADR-0310-편집화면의이웃페이지사이에간격을두고간격안포인터는가까운페이지의사각형밖으로처분한다.md)(이웃 페이지를 마주한 변의 빛 — §39.3)(§17)

---

**문서 종료**
