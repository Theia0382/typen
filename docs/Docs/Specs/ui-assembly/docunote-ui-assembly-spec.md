# Docunote UI 조립 Spec

## 메타데이터

| 항목 | 내용 |
|---|---|
| Date | 2026-09-25 |
| Status | Draft |
| Scope | UI 조립 — 앱 셸(단일 Activity · 합성 루트 · 라우트와 백 스택 · 외부 열기 · 테마 · 표시 서식 유틸)과 Editor 화면 조립(편집 진입 호스트 · 컴포지션 트리 · 상태 소유 · 명령 경로 · IME 배치 · 콘텐츠 캔버스 레이어 스택 · 뷰포트 변환 소비 · 좌표 환산 소비 · 툴바 호스팅 · 표면 목록). 화면의 행동 계약은 기능 Spec 이 소유하고, 본 문서는 합성 · 상태 소유 · 명령 경로 · 결선을 규정한다 |
| Bounded Context | UI 조립 (`presentation/compose` · `presentation/view` · `presentation/util`) — 편집 명령 · 뷰포트 변환 · 좌표 환산 · IME 판정의 권위를 소비만 하고 소유하지 않는다 |
| Related | [Editor Spec](/Docs/Specs/editor/docunote-editor-spec), [Gesture Spec](/Docs/Specs/gesture/docunote-gesture-spec), [Renderer Spec](/Docs/Specs/renderer/docunote-renderer-spec), [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec), [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec), [Handwriting Spec](/Docs/Specs/handwriting/docunote-handwriting-spec), [Shape Spec](/Docs/Specs/shape/docunote-shape-spec), [Image Spec](/Docs/Specs/image/docunote-image-spec) |

---

## 0. 표기 규약

- 본 문서의 의사코드·타입 표기는 추상 표기이며, 실제 Kotlin 시그니처·문법을 전제하지 않는다. 실 시그니처의 정본은 각 절 코드 대응 앵커가 가리키는 코드다.
- 모든 절 제목(`##` · `###` · `####`)에는 등급을 표기한다. 무표기 절은 금지된다 — 예외는 문서 머리의 메타데이터 표와 본 "§0 표기 규약" 절 자신뿐이다.
  - **[계약]** — 코드와의 일치가 실측 검증된 규범. 코드 대응 앵커 필수. 문서-코드 게이트의 강제 검사 대상이며, 구현·재구현의 근거로 인용할 수 있다.
  - **[목표 설계]** — 설계 의도. 코드와 일치하지 않을 수 있으며, 구현 근거로 인용해서는 안 된다.
  - **[위임]** — 정본을 타 문서로 넘기거나 참조 목록만 담는 절. 자체 규범을 갖지 않는다.
- 절 번호는 개정 간 안정 유지한다. 재배열·번호 재사용 금지, 신설 절은 말미 추가. (코드 KDoc 의 무버전 인용 "ui-assembly Spec §N" 이 성립하기 위한 전제)
- 본 문서는 두 부로 나뉘며 부 경계는 최상위 절 번호 구간이다 — §4~§8 은 앱 셸 부, §9~§18 은 Editor 화면 부, §0~§3 과 §19~§21 은 두 부 공통이다(§1.1).
- 규칙 ID 는 접두 `UI-INV` 를 쓰며 본 문서의 이력 전체에서 전역 유일하다 — 폐기된 ID 도 재사용하지 않고, 의미가 바뀌면 새 ID 를 부여한다.
- 타 모듈의 책임을 서술하지 않는다. 책임 분배의 정본은 [Overview](/Docs/Overview) §4.2 모듈 표이며, 본 문서는 자기 모듈의 의존 관계를 §2.2 Outbound 로만 표현한다.
- 코드 대응 앵커는 심볼 기반(`{경로.kt:심볼}`)으로 적고 라인 번호는 적지 않는다. 경로는 코드 저장소 루트 기준이다.
- 좌표 공간(화면 px · content px · page-local EMU)의 정의 정본은 [Overview](/Docs/Overview) §5.1 과 [Renderer Spec](/Docs/Specs/renderer/docunote-renderer-spec) §8.5 다.

---

## 1. Purpose 와 경계 [계약]

코드 대응(대표 앵커 — 합성 루트 · 편집 진입 호스트): `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:MainActivity` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorScreenHost`

### 1.1 목적 [계약]

사용자가 보는 화면을 조립한다. 앱 셸은 플랫폼 진입(런처 실행 · 다른 앱의 문서 열기)을 받아 Library 와 Editor 두 화면 사이의 이동을 운영하고, Editor 화면 조립은 문서를 로드해 편집 세션을 세운 뒤 캔버스 · 툴바 · 페이지 패널 · IME 통로 · 표면(메뉴 · 대화상자 · Snackbar)을 한 화면으로 결선한다.

이 모듈은 편집 명령 · 뷰포트 변환 · 좌표 환산 · IME 판정의 권위를 소유하지 않는다 — 편집 세션 문서의 변이는 명령 dispatch 로, 뷰포트는 정변환 권위로, 입력 좌표 해석은 역변환 권위로 보낸다(§3). 본 문서가 규정하는 것은 합성 구조 · 상태 소유 · 명령 경로 · 결선이며, 각 화면의 행동 계약은 그 기능의 Spec 이 소유한다([ADR-0148](/Docs/Decisions/ADR-0148-UI조립Spec단일2부구성과화면행동계약의기능Spec귀속)).

| 부 | 절 | 대상 |
|---|---|---|
| 공통 | §0~§3 · §19~§21 | 경계 · 공개 인터페이스 · 핵심 규칙 · 용어 · 관련 ADR · 코드 위치 |
| 앱 셸 부 | §4~§8 | 앱 진입점 · 라우트와 백 스택 · 외부 열기 · 테마 · 표시 서식 유틸 |
| Editor 화면 부 | §9~§18 | 편집 진입 호스트 · 컴포지션 트리와 3단 레이아웃 · 상태 소유 · 명령 경로 · IME 배치 · 콘텐츠 캔버스 레이어 스택 · 뷰포트 변환 소비 · 좌표 환산 소비 · 툴바 호스팅 · 표면 목록 |

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppNavHost.kt:AppNavHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorScreen.kt:EditorScreen`

### 1.2 경계와 범위 밖 [계약]

**본 문서가 소유하는 것**: 앱 셸의 계약(§4~§8 — 단일 Activity 구성, 합성 루트, 라우트와 이동 규칙, 외부 열기 결선, 테마, 표시 서식 유틸)과 Editor 화면의 조립(§9~§18 — 어느 Composable 이 어느 상태를 보유하는가, 사용자 입력이 어느 경로로 명령에 도달하는가, 레이어와 표면이 어떤 순서 · 조건으로 붙는가).

**화면의 행동 계약은 기능 Spec 이 소유한다.** 본 문서는 조립만 규정하고 아래 정본으로 위임한다.

| 대상 | 정본 |
|---|---|
| IME 통합 아키텍처 · IME 처리 · 하드웨어 키보드 키의 의미 | [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §2.3 · §9 |
| recomposition 트리거 · 서식 표시값 파생 · element 스타일 패널 표시값 | [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §11.3–11.5 |
| 자동 저장의 화면 생명주기 어댑터 | [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §12.2 |
| IME 통합 컴포넌트의 인터페이스 | [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §13 |
| focus 계약 · 별도 window 표면의 focus 무보유 · IME 세션 활성 축 | [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §18 |
| 툴바 탭 패널 스크롤 | [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §19 |
| 저장 실패 복구 제안의 재진입 게이트 · 표출 | [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §21 |
| 텍스트 선택 표면(하이라이트 · 컨텍스트 메뉴 · 클립보드 액션 · 소거 트리거 · 선택 핸들 · 다중 tap 단위 선택) | [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §24 |
| IME 배치 경계와 앱 버퍼 정합 | [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §25 |
| 페이지 설정 표면 · 페이지 패널의 표시 한계 | [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §26 |
| element 선택 chrome 의 화면 규격 | [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §27 |
| element 순서 조정 표면 | [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §28 |
| 색상 팔레트 최근 사용 색 | [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §29 |
| 콘텐츠 캔버스의 Compose 레이어 합성 모델 | [Renderer Spec](/Docs/Specs/renderer/docunote-renderer-spec) §6.1.1 |
| 뷰포트 변환의 보유와 ViewModel · Compose 협력 | [Renderer Spec](/Docs/Specs/renderer/docunote-renderer-spec) §12.1 |
| 사이드바 페이지 전환 · 커서 추종 스크롤 · 선택 드래그 가장자리 자동 스크롤 · 되돌림 지점 노출 | [Renderer Spec](/Docs/Specs/renderer/docunote-renderer-spec) §16 · §20 · §22 · §23 |
| 포인터 입력 판정과 엔진-어댑터 경계 계약 | [Gesture Spec](/Docs/Specs/gesture/docunote-gesture-spec) |
| Library 화면의 행동 계약(그리드 · 정렬 · 카드 메뉴 · 대화상자 · 문서 선택기 결선 · 빈 상태) | Library 모듈 — [Overview](/Docs/Overview) §4.2 의 Library 행이 지목하는 문서 |
| PDF 출력 | Export 모듈 — [Overview](/Docs/Overview) §4.2 의 Export 행이 지목하는 문서 |
| 외부 문서 Import 의 수용 / 거부 판정 | [Overview](/Docs/Overview) §5.2 (import 판정 권위 행) |

**Editor 화면 전용 메뉴 골격**: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/components/` 의 메뉴 골격(anchor 기반 Popup · anchor 위치 산출 · 텍스트 메뉴 · element 메뉴)은 Editor 화면만 소비한다 — 조립은 Editor 화면 부가, 행동 계약은 [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §18.7 · §24.4 · §28.3 이 규정한다.

**Library 화면 코드의 자리**: Library 화면 Composable 은 이 모듈 패키지에 있으나(`app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/LibraryScreen.kt:LibraryScreen`), 본 문서는 그것이 라우트에 붙는 자리(§5)만 규정한다.

### 1.3 종단 시나리오 [계약]

**① 외부 열기로 시작하는 기동** — 다른 앱이 `.dnote` 문서 열기를 요청해 앱이 새로 시작될 때.

```mermaid
sequenceDiagram
    participant S as 다른 앱 · 시스템
    participant A as MainActivity
    participant N as AppNavHost
    participant L as LibraryRepository
    participant H as EditorScreenHost
    S->>A: ACTION_VIEW (data = 문서 Uri)
    A->>A: onCreate — 저장 상태 없음 · VIEW 캡처 → 대기 intent 한 칸에 보관
    A->>N: 합성 루트 — 클립보드 host 제공 → 테마 → 배경 Surface → AppNavHost
    N->>N: 시작 destination library 표시
    N->>N: 대기 intent 관찰 · 표시명 조회 (Main)
    N->>L: importFromStream(stream, 표시명) (IO)
    L-->>N: 새 항목
    N->>H: editor/{id} 로 이동 (library 위에 push)
    N->>A: 소비 통지 → 대기 intent 비움
```

**② 편집 진입** — Editor destination 이 편집 세션을 세운다(상세 §9).

```mermaid
sequenceDiagram
    participant N as AppNavHost
    participant H as EditorScreenHost
    participant R as Library · 문서 저장소
    participant V as EditorViewModel
    participant E as EditorScreen
    N->>H: editor/{itemId}
    H->>R: 항목 조회 → 문서 로드 → 제시 가능한 복구 스냅샷 조회 (IO)
    R-->>H: 로드 결과 (성공 · 항목 없음 · 실패)
    H->>H: 복구 제안이 있으면 사용자 선택 대기 (Editor Spec §21.4)
    H->>H: 편집 스코프 획득 → 스코프 공유 의존 조립
    H->>V: 편집 ViewModel 획득 (백 스택 항목 소유) · 문서 설치
    H->>E: Editor 화면 합성
```

**③ 하드웨어 키 입력** — 키는 공통 조상에서 먼저 가로채지고, 문자는 IME 통로로 간다(키 의미는 Editor Spec §9.4).

```mermaid
sequenceDiagram
    participant U as 사용자
    participant B as 키 인터셉터 (공통 조상 Box)
    participant F as IME 통로 필드
    participant C as ImeInputCoordinator
    participant V as EditorViewModel
    U->>B: KeyDown
    B->>B: 비활성 세션 키 처분 (Editor Spec §18.8) — 삼킴이면 여기서 소비
    B->>B: 편집형 필드가 focus 를 쥐고 있으면 전 키 통과
    B->>V: 명령 키 → dispatch
    B-->>F: 문자 키는 소비하지 않음
    F->>C: 값 변경 통지
    C->>V: 판정이 dispatch 면 명령 dispatch
```

**④ 캔버스 tap** — 입력 어댑터가 엔진 판정을 받아 커서를 옮기고 IME 세션을 연다(판정 흐름은 Gesture Spec §1.3 ①).

```mermaid
sequenceDiagram
    participant U as 사용자
    participant I as 입력 어댑터 (EditorInputLayer)
    participant R as InputCoordinateResolver
    participant V as EditorViewModel
    participant E as EditorScreen
    U->>I: 손가락 tap
    I->>I: 제스처 엔진 판정 → TextTap
    I->>R: 화면 좌표 → page-local 역변환
    R-->>I: page-local hit
    I->>V: dispatch MoveCursor
    I->>E: tap 통지
    E->>E: IME 세션 활성 · 소프트 키보드 표출 요청 · IME 버퍼 재기준
    Note over I,E: hit 가 없거나 페이지 사각형 밖이면 커서를 옮기지 않고 선택을 접은 뒤 페이지 밖 통지 → 세션 종료
```

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:onCreate` · `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppNavHost.kt:AppNavHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorContent` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorScreen.kt:handleEditorPreviewKey` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorScreen.kt:resolveInactiveSessionKeyDisposition` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeInputCoordinator.kt:onImeValueChange` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:dispatchTapAtContentPixel`

---

## 2. 공개 인터페이스 [계약]

코드 대응(대표 앵커 — 내비게이션 호스트 · 편집 진입 호스트): `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppNavHost.kt:AppNavHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorScreenHost`

### 2.1 Inbound — 제공하는 API [계약]

모듈 밖 소비자는 플랫폼(매니페스트가 지목하는 Activity)과 테스트 하네스(화면 Composable 을 직접 호스팅하고 두 seam 을 대역으로 provide 한다)다.

| API | 계약 요약 | 코드 대응 |
|---|---|---|
| `MainActivity` | 앱의 유일한 Activity — 런처 진입과 문서 열기 intent 를 받는다(§4 · §6) | `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:MainActivity` |
| `AppNavHost(navController, pendingViewIntent, onViewIntentConsumed, modifier)` | 앱 전역 내비게이션 호스트 — Library 와 Editor 두 destination 을 두고, 외부 열기 대기 intent 를 관찰해 Import 뒤 Editor 로 이동한다(§5 · §6). 기본값은 새 NavController · 항상 비어 있는 intent 흐름 · 무동작 소비 콜백이라 Preview · 테스트가 인자 없이 호스팅할 수 있다 | `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppNavHost.kt:AppNavHost` |
| `AppRoutes` | 라우트 상수 `LIBRARY` · `EDITOR_PATTERN` · 인자 키 `EDITOR_ARG_ITEM_ID` 와 Editor 라우트 빌더 `editor(itemId)`(§5.1) | `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppRoutes.kt:AppRoutes` |
| `EditorScreenHost(itemId, onNavigateUp, modifier)` | Editor destination 의 진입 호스트 — 항목 id 로 문서를 로드하고 편집 세션을 조립한다(§9). 호스팅하는 자리는 `LocalTextClipboardHost` 를 provide 해야 한다(UI-INV6) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorScreenHost` |
| `TextClipboardHost` · `LocalTextClipboardHost` | 텍스트 클립보드 다섯 동작(잘라내기 · 복사 · 붙여넣기 · 삭제 · 붙여넣기 가능 여부)의 seam — 편집 화면은 이 계약만 알고 구현은 호스팅하는 자리가 provide 한다. 기본값은 즉시 실패(§4.5) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/TextClipboardHost.kt:TextClipboardHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/TextClipboardHost.kt:LocalTextClipboardHost` |
| `LocalUptimeClock` | 포인터 이벤트와 같은 시각축의 "지금" 을 읽는 시계 seam — 기본값은 시스템 uptime 시계이고, Compose 테스트 하네스가 가상 시계로 덮는다 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/UptimeClock.kt:LocalUptimeClock` |
| `DocunoteTheme(darkTheme, dynamicColor, content)` | 앱의 Material 테마 — 색 체계 · chrome 타이포그래피 · 모양(§7) | `app/src/main/java/com/starpiece/docunote/presentation/compose/theme/Theme.kt:DocunoteTheme` |
| 표시 서식 유틸 `formatFileSize` · `sanitizeForFileName` · `importFailureMessage` · `normalizeClipboardLineBreaks` | 파일 크기 표기 · 저장 제안 파일명 · Import 실패 문면 · 클립보드 개행 정규화(§8) | `app/src/main/java/com/starpiece/docunote/presentation/util/FileSizeFormatter.kt:formatFileSize` · `app/src/main/java/com/starpiece/docunote/presentation/util/DisplayNameSanitizer.kt:sanitizeForFileName` · `app/src/main/java/com/starpiece/docunote/presentation/util/ImportFailureMessages.kt:importFailureMessage` · `app/src/main/java/com/starpiece/docunote/presentation/util/ClipboardTextNormalizer.kt:normalizeClipboardLineBreaks` |

### 2.2 Outbound — 의존하는 타 모듈 API [계약]

정본 Spec 이 아직 없는 모듈은 [Overview](/Docs/Overview) §4.2 의 해당 행이 소유 문서를 지목한다.

| 의존 API | 소유 모듈 (Spec) | 코드 대응 |
|---|---|---|
| 편집 명령 단일 관문 `dispatch` · 편집 상태 흐름(문서 · 문서 버전 · 커서 · 선택 · 최근 명령 결과 등) · 선택 텍스트 추출 `selectedText` | 명령 dispatch · 화면 상태 — [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:dispatch` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:selectedText` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:lastOutcome` |
| 편집 세션 주입 `installDocument` · `installRecoveredDocument` 와 재생성 채택 `adoptRelayout` | [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §21.4 · [Overview](/Docs/Overview) §5.2 (렌더 · install 대상 문서 산출 행) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:installDocument` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:installRecoveredDocument` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:adoptRelayout` |
| 편집 명령 어휘 `EditorCommand` · 명령 결과 `ExecutionOutcome` | [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §11.1 | `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:EditorCommand` · `app/src/main/java/com/starpiece/docunote/domain/editor/EditorResult.kt:ExecutionOutcome` |
| element 변형 제어 묶음 `ElementControllerSet` | 명령 dispatch · 화면 상태 — [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementControllerSet.kt:ElementControllerSet` |
| 손글씨 · 도형 · 이미지의 화면 상태 보유자 | [Handwriting Spec](/Docs/Specs/handwriting/docunote-handwriting-spec) · [Shape Spec](/Docs/Specs/shape/docunote-shape-spec) · [Image Spec](/Docs/Specs/image/docunote-image-spec) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/HandwritingViewModel.kt:HandwritingViewModel` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/ShapeViewModel.kt:ShapeViewModel` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/ImageViewModel.kt:ImageViewModel` |
| 뷰포트 정변환 `TransformState` · 입력 역변환 `InputCoordinateResolver` · 가시 페이지 산출 `ViewportCalculator` · 렌더 `RenderingPipeline` | [Renderer Spec](/Docs/Specs/renderer/docunote-renderer-spec) §8.6 · §11.9 · §12.1 | `app/src/main/java/com/starpiece/docunote/domain/layout/TransformState.kt:TransformState` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:InputCoordinateResolver` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportCalculator.kt:ViewportCalculator` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/RenderingPipeline.kt:RenderingPipeline` |
| 위치 계산 `PositionCalculator` · caret · 선택 경계 해상 `resolveCaretPosition` · `resolveSelectionBounds` · overlay hit `hitTestOverlay` | [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec) | `app/src/main/java/com/starpiece/docunote/domain/layout/PositionCalculator.kt:PositionCalculator` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:resolveCaretPosition` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:resolveSelectionBounds` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:hitTestOverlay` |
| 화면 길이 → page-local EMU 환산 `screenLengthToPageLocalEmu` | Layout — [Overview](/Docs/Overview) §5.2 (화면 길이 환산 행) | `app/src/main/java/com/starpiece/docunote/presentation/layout/ScreenLengthEmuConversions.kt:screenLengthToPageLocalEmu` |
| 앱 내장 폰트 자산 경로 상수 | [Renderer Spec](/Docs/Specs/renderer/docunote-renderer-spec) §9.2 | `app/src/main/java/com/starpiece/docunote/presentation/layout/FontResolver.kt:ASSET_NOTO_SANS_CJK_REGULAR` · `app/src/main/java/com/starpiece/docunote/presentation/layout/FontResolver.kt:ASSET_NOTO_SANS_CJK_BOLD` |
| 포인터 입력 판정(제스처 엔진) · 입력 모드 `InputMode` | [Gesture Spec](/Docs/Specs/gesture/docunote-gesture-spec) | `app/src/main/java/com/starpiece/docunote/presentation/gesture/GestureEngine.kt:GestureEngine` · `app/src/main/java/com/starpiece/docunote/presentation/input/InputMode.kt:InputMode` |
| Library 저장소 포트 `LibraryRepository` · 저장 실패 사실 `SaveFailureStore` · 복구 스냅샷 `RecoverySnapshotStore` · 항목 `LibraryItem` · 썸네일 메모리 캐시 `ThumbnailCache` (Library 화면이 Data 계층 구체 클래스를 직접 참조한다) | Library — [Overview](/Docs/Overview) §4.2 | `app/src/main/java/com/starpiece/docunote/domain/library/repository/LibraryRepository.kt:LibraryRepository` · `app/src/main/java/com/starpiece/docunote/domain/library/repository/SaveFailureStore.kt:SaveFailureStore` · `app/src/main/java/com/starpiece/docunote/domain/library/repository/RecoverySnapshotStore.kt:RecoverySnapshotStore` · `app/src/main/java/com/starpiece/docunote/domain/library/model/LibraryItem.kt:LibraryItem` · `app/src/main/java/com/starpiece/docunote/data/library/thumbnail/ThumbnailCache.kt:ThumbnailCache` |
| 문서 로드 포트 `DocumentRepository.loadDocument` | 저장·직렬화 — [Overview](/Docs/Overview) §4.2 | `app/src/main/java/com/starpiece/docunote/domain/document/repository/DocumentRepository.kt:loadDocument` |
| `.dnote` 확장자 상수 — Data 계층 구체 클래스를 직접 참조한다 | 저장·직렬화 — [Overview](/Docs/Overview) §4.2 | `app/src/main/java/com/starpiece/docunote/data/serializer/dnote/DnoteFormat.kt:DnoteFormat` |
| PDF 출력 포트 `PdfExporter` · PDF 확장자 · MIME 상수 `PdfFormat` | Export — [Overview](/Docs/Overview) §4.2 | `app/src/main/java/com/starpiece/docunote/domain/export/PdfExporter.kt:PdfExporter` · `app/src/main/java/com/starpiece/docunote/presentation/export/PdfFormat.kt:PdfFormat` |
| 문서 예외 계층 `DocumentException` (Import 실패 분류의 입력) | [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) | `app/src/main/java/com/starpiece/docunote/domain/exception/DocumentException.kt:DocumentException` |
| 편집 스코프 한정자 `EDITOR_SCOPE_QUALIFIER` · 스코프 공유 의존 `EditorDependencies` · 앱 수명 코루틴 스코프 · 로깅 보조 `identityHex` | DI·로깅 기반 — [Overview](/Docs/Overview) §4.2 | `app/src/main/java/com/starpiece/docunote/di/EditorScope.kt:EDITOR_SCOPE_QUALIFIER` · `app/src/main/java/com/starpiece/docunote/di/EditorDependencies.kt:EditorDependencies` · `app/src/main/java/com/starpiece/docunote/di/DataModule.kt` · `app/src/main/java/com/starpiece/docunote/domain/common/logging/IdentityHex.kt:identityHex` |

화면 Composable 은 Koin 전역 컨텍스트에서 의존을 직접 조회한다(내비게이션 호스트 · Library 화면 · 편집 진입 호스트) — 주입 경로의 배선은 DI·로깅 기반 모듈이 소유한다.

---

## 3. 핵심 규칙 [계약]

| ID | 규칙 | 코드 대응 |
|---|---|---|
| UI-INV1 | **편집 세션 문서의 변이는 명령 dispatch 로만 일어난다.** UI 조립의 모든 입력 경로(키 · IME · 포인터 · 툴바 · 메뉴 · AppBar · 클립보드 host)는 편집 ViewModel 의 `dispatch` 또는 내부에서 `dispatch` 하는 ViewModel · controller 메서드에 도달한다. Composable 이 `Document` 를 직접 바꾸는 경로는 없다. `dispatch` 밖에서 편집 세션 문서를 바꾸는 것은 세션 주입(`installDocument` · `installRecoveredDocument` · `adoptRelayout`)뿐이며 이는 편집이 아니다([ADR-0012](/Docs/Decisions/ADR-0012-명령dispatchSSoT)). Library 저장소 연산(생성 · 이름 변경 · 삭제 · Import · 내보내기)은 편집 세션 밖의 저장 파일을 다루는 Library 포트 호출이다 | `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:dispatch` · `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:handleCutFromHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorContent` |
| UI-INV2 | **뷰포트 정변환의 권위는 `TransformState` 하나, 입력 역변환(화면 좌표 → page-local)의 권위는 `InputCoordinateResolver` 하나다.** `TransformState` 는 콘텐츠 캔버스 Composable 이 UI 전용 상태로 보유하고([Renderer Spec](/Docs/Specs/renderer/docunote-renderer-spec) §12.1), 가시 페이지 산출 · graphicsLayer 인자 · 입력 역변환 · 메뉴 anchor 정변환이 모두 이 두 권위를 거친다. UI 조립에 사설 zoom · pan 산식이나 사설 역변환은 없다([ADR-0011](/Docs/Decisions/ADR-0011-가역Viewport변환계약) · [ADR-0013](/Docs/Decisions/ADR-0013-ViewportCenterPivot채택)) | `app/src/main/java/com/starpiece/docunote/domain/layout/TransformState.kt:TransformState` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:InputCoordinateResolver` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` |
| UI-INV3 | **좌표 · 길이 환산의 현행 소비 경로.** 화면 dp 로 규정된 길이는 쓰임에 따라 세 방식으로 소비된다 — ① 그려지는 길이(element chrome 의 반지름 · 테두리, 텍스트 선택 핸들 크기)는 표시 배율로 나눈 content px([Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §27.2) ② 문서 좌표계에 놓는 길이(element 핸들 hit 반경 · 회전 핸들 오프셋 · element 메뉴 세로 gap · 텍스트 메뉴 하단 여유)는 `screenLengthToPageLocalEmu` 를 거친 page-local EMU ③ 텍스트 선택 핸들의 hit 판정은 핸들 anchor 를 화면 px 로 정변환해 화면 px 거리로 비교한다. page-local EMU → content px 위치는 대부분 `PositionCalculator` 를 인자로 받아 산출하지만, 되돌림 강조 기하와 element 이동 중 owner 재귀속 판정은 `CoordinateSystem.emuToPixel` 을 직접 호출해 page 원점을 더하고(되돌림 강조 기하는 page 밖으로 나간 음수 page-local 을 거부하지 않기 위해서다), 지우개 커서 반경의 EMU → px 길이 환산도 같은 함수를 직접 쓴다. 위치 계산 권위의 지정은 [Overview](/Docs/Overview) §5.2 가 소유하며, 소비 현황의 상세는 §16 이다 | `app/src/main/java/com/starpiece/docunote/presentation/layout/ScreenLengthEmuConversions.kt:screenLengthToPageLocalEmu` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/ElementHandleMetrics.kt:elementHandleChrome` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/SelectionHandleLayer.kt:selectionHandleDrawSpecs` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:resolveSelectionHandle` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/RevealBandGeometry.kt:buildRevealDrawItems` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:reattributeOwnerIfCrossedBand` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/InkPreviewLayer.kt:drawEraserCursorContent` |
| UI-INV4 | **명령 결과 알림과 저장 실패 알림은 서로 다른 Snackbar 채널이다.** 명령 결과의 실패(`ExecutionOutcome` 중 문면이 정의된 실패)는 Editor 화면의 Snackbar host 가 `editorOutcomeMessage` 문면으로 표출하고, 자동 저장 실패와 재진입 시 지난 실패 사실은 편집 진입 호스트의 Snackbar host 가 표출한다(표출 계약은 [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §21.6). 한 채널의 표출이 다른 채널의 알림을 대체하거나 소거하지 않는다 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorScreen.kt:editorOutcomeMessage` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SaveFailureSnackbarHost.kt:SaveFailureSnackbarHost` |
| UI-INV5 | **Activity 재생성에서 보장되는 화면 상태는 ViewModel 이 보유한 상태, 저장 · 복원 대상으로 선언된(`rememberSaveable`) 화면 상태, 내비게이션 백 스택이다.** composition 수명 상태(뷰포트 변환 · IME 조합 버퍼 · 대화상자 표시 여부 등)와 Activity 필드(외부 열기 대기 intent)는 재생성 경로에서 리셋되며, 이 리셋은 수용된 성질이다([ADR-0055](/Docs/Decisions/ADR-0055-Activity구성변경처리정책과잔여재생성경로보장범위) · [ADR-0104](/Docs/Decisions/ADR-0104-Dpad클래스키보드navigation축자체처리와관측축선언경계적용)). 재생성이 일어나는 축은 §4.3 | `app/src/main/AndroidManifest.xml` · `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:pendingViewIntent` · `app/src/test/java/com/starpiece/docunote/presentation/view/MainActivityConfigChangesGuardTest.kt` |
| UI-INV6 | **CompositionLocal seam 의 기본값.** 호스팅하는 자리가 구현을 provide 해야 하는 seam(`LocalTextClipboardHost`)은 기본값이 즉시 실패다 — provide 없이 편집 화면을 조립하면 조용한 무동작 대신 composition 시점에 실패한다([ADR-0074](/Docs/Decisions/ADR-0074-텍스트클립보드host결선의CompositionLocalseam채택)). 프로덕션 값이 하나로 정해진 seam(`LocalUptimeClock` — 시스템 uptime 시계)은 그 값을 기본값으로 두고 테스트 하네스만 덮는다. 두 seam 모두 세션 중 값이 바뀌지 않아 static CompositionLocal 이다 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/TextClipboardHost.kt:LocalTextClipboardHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/UptimeClock.kt:LocalUptimeClock` |

**프레임 단위 상태의 구독 위치 — 현행.** 프레임마다 새 값이 나오는 상태(획 점 · element 드래그 · 도형 미리보기 · 뷰포트 변환)의 구독 위치는 일정하지 않다. 잉크 미리보기 레이어는 라이브 획 · 지우개 커서를 레이어 안에서 구독한다. 반면 Editor 화면 루트는 라이브 획(존재 여부만 쓴다)과 선택 도형 · 이미지 element(드래그 프레임마다 새 값)를 본문에서 읽고, 콘텐츠 캔버스 본문은 도형 미리보기 상태 · 선택 element · 뷰포트 변환을 본문에서 읽는다 — 값이 바뀌는 프레임마다 그 본문이 재구성 대상이 된다. 재구성 비용은 측정되지 않았다. 목표는 §3.1 이다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/InkPreviewLayer.kt:InkPreviewLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorScreen.kt:EditorScreen` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas`

### 3.1 프레임 단위 상태의 구독 위치 [목표 설계]

프레임 단위로 바뀌는 상태(획 점 · 드래그 · 도형 미리보기 · pan / zoom)는 그 상태를 그리는 레이어 안에서만 구독한다. 상위 Composable 이 구독하면 그 본문 전체가 프레임마다 재구성되어, [Overview](/Docs/Overview) §1.2 의 렌더 성능 목표(120Hz — 프레임 예산 8.3ms)를 잠식한다. 상위가 전이만 필요하면(예: 획 진행 여부) 흐름 단계에서 전이 값으로 좁혀 구독한다.

뷰포트 변환은 콘텐츠 캔버스의 노드 치수가 배율에 의존하므로(노드 extent 예산 — [Renderer Spec](/Docs/Specs/renderer/docunote-renderer-spec) §6.1.1) 읽기 위치를 옮길 때 keystone 계약(가역 변환 · center-pivot · 노드 예산)을 바꾸지 않는다.

---

## 4. 앱 진입점 [계약]

코드 대응(대표 앵커): `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:MainActivity` · `app/src/main/AndroidManifest.xml`

### 4.1 Activity 구성 [계약]

앱은 Activity 하나(`MainActivity`) 위에서 모든 화면을 Compose 로 합성한다. 매니페스트 선언은 다음과 같다.

| 속성 | 값 |
|---|---|
| exported | 참 — 런처와 다른 앱의 문서 열기 intent 를 받는다 |
| launchMode | singleTop — 최상단 인스턴스가 새 intent 를 onNewIntent 로 받는다(§6.2) |
| screenOrientation | landscape |
| configChanges | orientation · screenSize · keyboard · keyboardHidden · navigation (§4.3) |
| intent 필터 | 런처(MAIN · LAUNCHER) 1종 + 문서 열기(VIEW) 2종(§6.1) |

onCreate 의 순서는 ① 창 decor 의 시스템 인셋 맞춤을 끈다(edge-to-edge — 인셋은 앱 콘텐츠가 처리한다) ② 상태 바 · 내비게이션 바 색을 고정 어두운 색(`status_bar_background`)으로 두고 두 바의 밝은 모양을 끈다 — 이 설정은 테마의 명암 모드를 따르지 않는다 ③ 저장 상태가 없을 때만 시작 intent 에서 문서 열기를 캡처한다(§6.2) ④ 합성 루트를 세운다(§4.2) ⑤ back 콜백을 등록한다(§4.4).

Activity 필드는 외부 열기 대기 intent 한 칸 · 텍스트 클립보드 host 구현 객체 · 클립보드 쓰기 seam(§4.5)이다. Activity 수준 ViewModel 은 없다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:onCreate` · `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:setupSystemUI` · `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:pendingViewIntent` · `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:textClipboardHost`

### 4.2 합성 루트 [계약]

setContent 가 세우는 최상위 사슬은 바깥에서 안으로 다음 순서다.

1. 텍스트 클립보드 host 제공 — `LocalTextClipboardHost` 에 Activity 의 구현을 provide 한다(§4.5). 사슬의 가장 바깥이므로 그 아래 모든 destination(편집 진입 호스트 포함)이 제공 의무를 충족한다(UI-INV6).
2. 테마 — `DocunoteTheme` 을 기본 인자로 부른다(§7).
3. 배경 — 화면을 채우는 Surface 가 테마의 background 색을 깐다.
4. 내비게이션 호스트 — `AppNavHost` 에 외부 열기 대기 intent 의 읽기 전용 흐름과, 소비 시 그 칸을 비우는 콜백을 넘긴다(§6.3).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:onCreate` · `app/src/main/java/com/starpiece/docunote/presentation/compose/theme/Theme.kt:DocunoteTheme` · `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppNavHost.kt:AppNavHost`

### 4.3 구성 변경과 재생성 [계약]

선언된 구성 축(회전 · 화면 크기 · 하드웨어 키보드 연결 · 키보드 숨김 · D-pad 클래스 키보드가 바꾸는 navigation)은 Activity 가 자체 처리해 재생성하지 않는다([ADR-0055](/Docs/Decisions/ADR-0055-Activity구성변경처리정책과잔여재생성경로보장범위) · [ADR-0104](/Docs/Decisions/ADR-0104-Dpad클래스키보드navigation축자체처리와관측축선언경계적용)). 그 밖의 축(시스템 글꼴 크기 · 언어 · 야간 모드 · density 등)이 바뀌면 Activity 가 재생성된다 — 야간 모드 전환도 이 경로이며, 재생성된 합성이 새 모드의 색 체계를 고른다(§7.1).

재생성에서 보장되는 것과 리셋되는 것은 UI-INV5 다. 앱 셸에서 리셋되는 상태는 외부 열기 대기 intent 이며, 재생성된 onCreate 는 저장 상태가 있으므로 시작 intent 를 다시 캡처하지 않는다 — 같은 문서가 두 번 Import 되지 않는다. 편집 세션이 재생성을 넘는 방식(같은 ViewModel 의 재설치 무시와 새 스코프 엔진 산출의 채택)은 §9 다.

코드 대응: `app/src/main/AndroidManifest.xml` · `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:onCreate` · `app/src/test/java/com/starpiece/docunote/presentation/view/MainActivityConfigChangesGuardTest.kt`

### 4.4 back 처리 [계약]

back 은 활성 콜백 중 가장 나중에 등록된 것이 받는다. Activity 는 onCreate 에서 항상 활성인 콜백(`finish()`)을 등록하고, 합성 쪽 처리기는 합성 시점에 등록되므로 합성 쪽이 먼저 받는다 — 이 우선순위는 등록 순서에 의존한다.

| 순위 | 처리기 | 활성 조건 | 동작 |
|---|---|---|---|
| 1 | Editor 화면의 메뉴 닫기 처리기 | element 컨텍스트 메뉴 신호 또는 텍스트 메뉴 신호가 있을 때 | 메뉴 닫기 · 선택 접기([Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §24.5 back 행) |
| 2 | 내비게이션 호스트의 back 처리 | 백 스택에 이전 항목이 있을 때 | 현재 destination pop |
| 3 | Activity 콜백 | 항상 | `finish()` |

Library 루트(백 스택 항목 1개)에서 back 을 누르면 Activity 콜백이 Activity 를 종료한다 — Android 12 이상의 루트 런처 Activity 기본 동작(종료하지 않고 task 를 뒤로 보냄)을 따르지 않으며, 다음 진입은 Activity 생성 경로를 탄다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:setupBackPressHandler` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorScreen.kt:EditorScreen` · `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppNavHost.kt:AppNavHost`

### 4.5 텍스트 클립보드 host [계약]

Editor 화면의 클립보드 동작(잘라내기 · 복사 · 붙여넣기 · 삭제 · 붙여넣기 가능 여부)의 구현은 Activity 가 소유한다. Activity 는 `TextClipboardHost` 다섯 메서드를 자기 helper 로 위임하는 객체를 만들어 합성 루트에서 provide 하고(§4.2), 편집 진입 호스트는 `LocalTextClipboardHost` 를 읽어 결선한다 — 편집 화면은 Activity 타입을 알지 않는다([ADR-0074](/Docs/Decisions/ADR-0074-텍스트클립보드host결선의CompositionLocalseam채택)).

- 동작의 의미(선택 텍스트 추출 · 잘라내기의 쓰기 성공 뒤 삭제 · 붙여넣기의 선택 대체 · 붙여넣기 활성 술어의 MIME 판정)는 [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §24.4 · §4.1.4 · §4.2.4 가 규정한다. helper 는 그 의미대로 편집 ViewModel 에 `DeleteSelection` · `InsertText` 를 dispatch 한다(UI-INV1).
- 붙여넣기는 시스템 클립보드 첫 항목의 텍스트를 `normalizeClipboardLineBreaks` 로 정규화한 뒤 dispatch 한다(§8).
- 잘라내기 · 복사의 확인 Toast 는 Android 13 미만에서만 띄운다 — Android 13 이상은 시스템이 복사 확인 UI 를 표시한다.
- 클립보드 쓰기는 교체 가능한 쓰기 seam 을 거친다 — 테스트가 쓰기 실패를 주입하기 위한 seam 이다([ADR-0051](/Docs/Decisions/ADR-0051-테스트가요구하는프로덕션seam허용원칙)).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:textClipboardHost` · `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:handleCutFromHost` · `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:handlePasteFromHost` · `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:canPasteFromHost` · `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:clipboardWriter` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/TextClipboardHost.kt:TextClipboardHost`

---

## 5. 라우트와 백 스택 [계약]

코드 대응(대표 앵커): `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppRoutes.kt:AppRoutes` · `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppNavHost.kt:AppNavHost`

### 5.1 라우트 [계약]

| 라우트 | 인자 | 화면 | 행동 계약 |
|---|---|---|---|
| `library` (시작 destination) | — | Library 화면 | Library 모듈 — [Overview](/Docs/Overview) §4.2 |
| `editor/{itemId}` | `itemId` — 문자열, Library 항목 id | 편집 진입 호스트(§9) | [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) 의 화면 계약 절 + 본 문서 Editor 화면 부 |

`itemId` 는 언제나 존재하는 Library 항목의 id 이고 센티널 값을 쓰지 않는다 — 새 문서는 Library 저장소가 항목을 만든 뒤, 외부 열기는 Import 가 항목을 등재한 뒤에 그 id 로 이동한다(두 경로 모두 저장소가 UUID 를 발급한다). Editor 라우트 문자열은 빌더 `AppRoutes.editor(itemId)` 로만 만든다. 인자가 없으면 destination 이 즉시 실패한다. destination 에는 전환 애니메이션을 지정하지 않아 Compose Navigation 의 기본 전환이 적용된다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppRoutes.kt:EDITOR_PATTERN` · `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppRoutes.kt:editor` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/LibraryScreen.kt:LibraryScreen`

### 5.2 이동 규칙 [계약]

| 계기 | 동작 | 결과 백 스택 |
|---|---|---|
| Library 카드 선택 | `editor/{id}` push | `[library, editor(id)]` |
| Library 새 문서 | 저장소의 항목 생성이 끝난 뒤 `editor/{새 id}` push | `[library, editor(새 id)]` |
| 외부 열기 성공 | 현재 백 스택 위에 `editor/{새 id}` push(§6.3) | Library 에서: `[library, editor(새 id)]` · Editor 에서: `[library, editor(A), editor(새 id)]` |
| Editor 의 위로 이동 | 현재 항목 pop | 직전 항목 |
| 시스템 back | §4.4 | — |

Editor 의 편집 ViewModel 은 그 백 스택 항목이 보유한다 — pop 되기 전까지 항목마다 문서 · Undo 이력 등 편집 세션 상태가 살아 있다(§9). 외부 열기를 반복하면 Editor 항목이 그만큼 쌓인다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppNavHost.kt:AppNavHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorContent`

### 5.3 재진입 가드 [계약]

이동 호출에는 재진입 가드가 없다 — 이동은 single-top · pop-up-to 옵션 없이 호출되고, 호출하는 자리(카드 선택 · 새 문서 · Editor 의 위로 이동)도 수명주기 상태 확인이나 연타 흡수를 하지 않는다. 같은 `editor/{id}` 이동이 두 번 도달하면 같은 항목의 Editor 가 백 스택에 두 번 쌓이고, `[library, editor]` 에서 pop 이 두 번 도달하면 시작 destination 까지 꺼낸다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppNavHost.kt:AppNavHost`

---

## 6. 외부 열기 (ACTION_VIEW) [계약]

코드 대응(대표 앵커): `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:extractViewIntent` · `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppNavHost.kt:AppNavHost`

### 6.1 intent 필터 [계약]

| 필터 | action · category | data |
|---|---|---|
| vendor MIME | VIEW · DEFAULT · BROWSABLE | MIME `application/vnd.docunote.document+zip`, scheme `content` · `file` |
| 확장자 (vendor MIME 을 모르는 보내는 쪽 대비) | VIEW · DEFAULT · BROWSABLE | MIME 전체, scheme `content` · `file`, host 전체, 경로가 `.dnote` 로 끝나는 path 패턴 3종 |

필터는 선택 게이트이지 형식 판정이 아니다 — 필터를 통과해 들어온 파일이 `.dnote` 인지는 Import 의 3단 게이트가 판정한다([Overview](/Docs/Overview) §5.2 import 판정 권위 행 · [ADR-0040](/Docs/Decisions/ADR-0040-Import필터하이브리드정책)).

코드 대응: `app/src/main/AndroidManifest.xml`

### 6.2 캡처 [계약]

캡처 조건은 action 이 VIEW 이고 data 가 있는 것 둘뿐이며, 형식 검사는 하지 않는다.

- **새로 시작(cold)**: onCreate 에서 저장 상태가 없을 때만 시작 intent 를 캡처한다 — 재생성된 onCreate 는 같은 intent 를 다시 캡처하지 않는다(§4.3).
- **최상단 인스턴스(warm)**: singleTop 인스턴스가 onNewIntent 로 새 intent 를 받으면 Activity 의 현재 intent 를 교체한 뒤 캡처한다.

캡처한 intent 는 대기 칸 한 칸(상태 흐름)에 쓴다. 소비 전에 다음 intent 가 캡처되면 앞의 것은 덮여 사라진다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:extractViewIntent` · `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:onCreate` · `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:onNewIntent`

### 6.3 소비 — Import 와 이동 [계약]

내비게이션 호스트는 대기 칸을 수명주기 인지 방식(STARTED 이상에서만)으로 관찰하고, 값이 바뀔 때마다 그 값을 키로 한 효과를 시작한다. 값이 비어 있으면 아무것도 하지 않는다. 값이 있으면:

1. 문서 선택기 메타데이터에서 표시명을 조회한다(Main 에서). 조회 실패 · 빈 값이면 표시명 없음으로 넘기고 — 이 경우 Import 는 문서 안의 표시명을 쓴다 — 끝의 `.dnote` 는 뗀다.
2. IO 에서 입력 스트림을 열고(열 수 없으면 I/O 실패) Library 저장소의 `importFromStream` 에 넘긴다. 스트림을 닫는 책임은 이 자리에 있다.
3. 성공하면 새 항목 id 로 `editor/{id}` 로 이동한다(§5.2).
4. 실패하면 `importFailureMessage` 문면(§8)을 Toast 로 띄우고 현재 화면에 머문다. 취소는 실패로 다루지 않고 다시 던진다.
5. 성공 · 실패 · 취소와 무관하게 마지막에 소비 콜백을 불러 대기 칸을 비운다 — 같은 intent 를 다시 처리하지 않는다.

표시명 조회 함수는 같은 정책의 사본이 Library 화면의 Import 결선에도 따로 있다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppNavHost.kt:AppNavHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppNavHost.kt:extractDisplayNameFromUri` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/LibraryScreen.kt:extractDisplayNameFromUri` · `app/src/main/java/com/starpiece/docunote/domain/library/repository/LibraryRepository.kt:importFromStream`

### 6.4 겹쳐 도착한 intent [계약]

Import 가 진행 중일 때 새 intent 가 캡처되면, 대기 칸 값이 바뀌어 진행 중인 효과가 취소되고 새 intent 의 효과가 시작된다. 취소된 효과의 마지막 단계(§6.3 의 5)가 대기 칸을 현재 값과 무관하게 비우므로, 새 intent 의 효과도 곧바로 취소된다 — 두 문서 모두 Editor 로 열리지 않는다. 첫 Import 가 저장소 안에서 어디까지 진행했는지에 따라 그 문서가 Library 에 등재된 채 남을 수 있다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppNavHost.kt:AppNavHost` · `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:pendingViewIntent`

---

## 7. 테마 [계약]

코드 대응(대표 앵커): `app/src/main/java/com/starpiece/docunote/presentation/compose/theme/Theme.kt:DocunoteTheme`

### 7.1 색 체계와 모양 [계약]

`DocunoteTheme` 의 인자는 명암 모드(기본값 — 시스템 야간 모드 여부)와 동적 색 사용 여부(기본값 — 사용 안 함)다. 동적 색을 쓰면 시스템 동적 색 체계를, 아니면 앱 정의 색 체계(`LightColorScheme` · `DarkColorScheme`)를 명암 모드에 따라 고른다. 합성 루트는 기본 인자로 부르므로 앱은 시스템 야간 모드를 따르고 동적 색은 쓰지 않는다.

두 앱 정의 색 체계는 Material 색 역할 전부를 명시 값으로 채운다 — 라이브러리 기본 팔레트로 떨어지는 역할이 없다. 모양은 `DocunoteShapes`(모서리 반경 2 · 4 · 8 · 20 · 32 dp) 이다. 상태 · 내비게이션 바 색은 테마가 아니라 Activity 가 고정한다(§4.1).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/theme/Color.kt:LightColorScheme` · `app/src/main/java/com/starpiece/docunote/presentation/compose/theme/Color.kt:DarkColorScheme` · `app/src/main/java/com/starpiece/docunote/presentation/compose/theme/Shape.kt:DocunoteShapes` · `app/src/test/java/com/starpiece/docunote/presentation/compose/theme/ColorShapeAuthoringGuardTest.kt`

### 7.2 chrome 타이포그래피 [계약]

앱 UI 표면의 텍스트(chrome)는 단일 SANS 패밀리를 쓴다 — 앱 내장 Noto Sans KR 의 Regular(400) · Bold(700) 이며, 자산 경로는 콘텐츠 폰트 해석기의 상수를 그대로 쓴다(폰트 자산 단일 소스 — [Renderer Spec](/Docs/Specs/renderer/docunote-renderer-spec) §9.2). 패밀리는 자산 관리자가 필요해 합성 안에서 조립하고, 타이포그래피 템플릿 `DocunoteTypography` 의 15 스타일에 크기 · 줄 높이 · 자간 · 굵기는 그대로 둔 채 패밀리만 주입한다.

chrome 은 SERIF · MONOSPACE 를 조립하지 않는다. 문서 본문의 폰트와 측정은 콘텐츠 폰트 해석기가 전담하므로 chrome 타이포그래피는 문서 레이아웃에 관여하지 않는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/theme/Theme.kt:rememberDocunoteTypography` · `app/src/main/java/com/starpiece/docunote/presentation/compose/theme/DocunoteFontFamily.kt:buildDocunoteSansFontFamily` · `app/src/main/java/com/starpiece/docunote/presentation/compose/theme/Typography.kt:buildDocunoteTypography` · `app/src/main/java/com/starpiece/docunote/presentation/compose/theme/Typography.kt:DocunoteTypography`

### 7.3 텍스트 선택 색 토큰 [계약]

텍스트 선택 하이라이트와 선택 핸들의 색은 `TextSelectionColors` 하나에서 나온다 — 하이라이트는 테마 primary 를 alpha 0.35 로, 핸들은 불투명 primary 로 쓴다. 두 소비 레이어(선택 하이라이트 · 선택 핸들)는 primary 나 alpha 값을 직접 인라인하지 않는다. 하이라이트 렌더의 계약은 [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) §24.3 이다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/theme/TextSelectionColors.kt:TextSelectionColors`

---

## 8. 표시 서식 유틸 [계약]

화면 표시 · 파일명 제안 · 알림 문면을 만드는 순수 함수들이다. 도메인 정책이 아니라 표시 규칙이므로 이 모듈에 둔다.

| 함수 | 규칙 | 소비처 |
|---|---|---|
| `formatFileSize(bytes)` | 1024 기반 자동 단위 — 1 KB 미만은 정수 B, 1 MB 미만은 소수 1자리 KB, 1 GB 미만은 소수 2자리 MB, 그 이상은 소수 2자리 GB. 소수 구분자는 기기 지역과 무관하게 `.` 이다. 입력이 없으면(null) 빈 문자열 | Library 카드의 크기 표기 |
| `sanitizeForFileName(name)` | 파일명 금지 문자(슬래시 · 역슬래시 · 콜론 · 별표 · 물음표 · 큰따옴표 · 부등호 두 종 · 세로 막대 · NUL)를 `_` 로 바꾸고 앞뒤 공백을 떼며, 결과가 비면 `untitled`. 확장자는 붙이지 않는다 — 호출처가 붙인다 | 문서 선택기의 저장 제안 파일명 — Library 의 `.dnote` · PDF 내보내기, Editor 의 PDF 내보내기 |
| `importFailureMessage(cause)` | Import 실패 원인을 세 문면으로 분류한다(아래). 모든 문면은 "Import 실패: " 로 시작한다 | Library 화면의 Import · 외부 열기(§6.3) |
| `normalizeClipboardLineBreaks(text)` | `\r\n` 을 먼저 `\n` 으로, 남은 단독 `\r` 을 `\n` 으로 바꾼다 — 순서가 바뀌면 `\r\n` 이 두 번 바뀐다 | 클립보드 붙여넣기(§4.5) |

**Import 실패 문면 분류**

| 분류 | 원인 | 문면의 뜻 |
|---|---|---|
| 형식 거부 | `InvalidDnoteFormatException` (magic 게이트 거부) | `.dnote` 파일이 아니라 가져올 수 없다 |
| 손상 · 비호환 | `CorruptedContainerException` · `DeserializationException` · `InvalidDocumentException` · `UnsupportedFormatVersionException` · `SerializationException` | 손상되었거나 호환되지 않는 `.dnote` 파일이다 |
| 비형식 실패 | 도메인 파일 없음 · I/O · 저장 공간 부족 예외, 그리고 `DocumentException` 계열 밖의 모든 예외(스트림 열기 실패 · 권한 예외 등) | 파일을 열 수 없다 — 기기에 내려받은 뒤 다시 시도하라 |

`DocumentException` 하위 타입의 분류는 전 하위 타입을 열거하는 분기로 쓰여 있어, 하위 타입이 새로 생기면 분류 누락이 컴파일 오류로 드러난다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/util/FileSizeFormatter.kt:formatFileSize` · `app/src/main/java/com/starpiece/docunote/presentation/util/DisplayNameSanitizer.kt:sanitizeForFileName` · `app/src/main/java/com/starpiece/docunote/presentation/util/ImportFailureMessages.kt:importFailureMessage` · `app/src/main/java/com/starpiece/docunote/presentation/util/ClipboardTextNormalizer.kt:normalizeClipboardLineBreaks` · `app/src/main/java/com/starpiece/docunote/domain/exception/DocumentException.kt:DocumentException`

---

## 19. 모듈 용어 [계약]

| 용어 | 정의 (이 컨텍스트에서의 의미) | 코드 대응 |
|---|---|---|
| 앱 셸 | 단일 Activity · 합성 루트 · 라우트와 백 스택 · 외부 열기 결선 · 테마 · 표시 서식 유틸 — 본 문서 §4~§8 이 규정하는 부분 | `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:MainActivity` |
| 합성 루트 | setContent 가 세우는 최상위 사슬 — 클립보드 host 제공 → 테마 → 배경 Surface → 내비게이션 호스트(§4.2) | `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:onCreate` |
| 외부 열기 대기 intent | 캡처됐으나 아직 소비되지 않은 문서 열기 intent 한 칸 — 소비가 끝나면 비운다(§6) | `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:pendingViewIntent` |
| 편집 진입 호스트 | Editor destination 의 진입 Composable — 항목 id 로 로드하고 복구 게이트를 거쳐 편집 세션을 조립한다(§9) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorScreenHost` |
| 제공 의무 | 기본값이 즉시 실패인 CompositionLocal seam 을 호스팅하는 자리가 반드시 provide 해야 하는 의무(UI-INV6) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/TextClipboardHost.kt:LocalTextClipboardHost` |
| chrome 폰트 | 앱 UI 표면의 텍스트에 쓰는 단일 SANS 패밀리 — 문서 본문 폰트와 별개다(§7.2) | `app/src/main/java/com/starpiece/docunote/presentation/compose/theme/DocunoteFontFamily.kt:buildDocunoteSansFontFamily` |
| 표시 서식 유틸 | 화면 표시 · 파일명 제안 · 알림 문면을 만드는 순수 함수 묶음(§8) | `app/src/main/java/com/starpiece/docunote/presentation/util/` |

---

## 20. 관련 ADR [위임]

| ADR | 제목 | 본 문서와의 관계 |
|---|---|---|
| [ADR-0148](/Docs/Decisions/ADR-0148-UI조립Spec단일2부구성과화면행동계약의기능Spec귀속) | UI 조립 Spec 의 단일 2부 구성과 화면 행동 계약의 기능 Spec 귀속 | 본 문서의 두 부 구성과 부 경계(§1.1), 행동 계약의 기능 Spec 위임(§1.2) |
| [ADR-0002](/Docs/Decisions/ADR-0002-JetpackCompose전면전환) | Jetpack Compose 전면 전환 | 단일 Activity 위 Compose 합성(§4) |
| [ADR-0007](/Docs/Decisions/ADR-0007-앱내장폰트채택) | 앱 내장 폰트 채택 | chrome 타이포그래피도 같은 내장 폰트 자산을 쓴다(§7.2) |
| [ADR-0011](/Docs/Decisions/ADR-0011-가역Viewport변환계약) | 가역 Viewport 변환 계약 (keystone ①) | 정변환 · 역변환 권위의 소비(UI-INV2) |
| [ADR-0012](/Docs/Decisions/ADR-0012-명령dispatchSSoT) | 명령 dispatch SSoT (keystone ②) | 편집 세션 문서 변이의 단일 경로(UI-INV1) |
| [ADR-0013](/Docs/Decisions/ADR-0013-ViewportCenterPivot채택) | Viewport center-pivot 채택 | 정변환 권위의 pivot 정책(UI-INV2) |
| [ADR-0014](/Docs/Decisions/ADR-0014-제스처엔진presentation귀속) | 제스처 엔진 presentation 귀속 | 캔버스 입력의 판정 · 라우팅 · 실행 분리(§1.3 ④) |
| [ADR-0040](/Docs/Decisions/ADR-0040-Import필터하이브리드정책) | Import picker MIME 필터 하이브리드 정책 | 외부 열기 필터는 안내이고 판정은 Import 게이트다(§6.1) |
| [ADR-0051](/Docs/Decisions/ADR-0051-테스트가요구하는프로덕션seam허용원칙) | 테스트가 요구하는 프로덕션 seam 의 허용 원칙 | 클립보드 쓰기 seam(§4.5) · CompositionLocal seam(UI-INV6) |
| [ADR-0055](/Docs/Decisions/ADR-0055-Activity구성변경처리정책과잔여재생성경로보장범위) | Activity 구성 변경 처리 정책과 잔여 재생성 경로의 보장 범위 | 구성 변경 선언과 재생성 보장 범위(§4.3 · UI-INV5) |
| [ADR-0074](/Docs/Decisions/ADR-0074-텍스트클립보드host결선의CompositionLocalseam채택) | 텍스트 클립보드 host 결선의 CompositionLocal seam 채택 | 클립보드 host 의 배치 · 제공 의무 · 즉시 실패 기본값(§4.5 · UI-INV6) |
| [ADR-0104](/Docs/Decisions/ADR-0104-Dpad클래스키보드navigation축자체처리와관측축선언경계적용) | D-pad 클래스 하드웨어 키보드의 navigation 축 자체 처리 | 구성 변경 선언의 navigation 축(§4.3) |

---

## 21. 관련 코드 위치 [계약]

| 목적 | 경로 |
|---|---|
| 앱 진입 Activity (합성 루트 · 외부 열기 캡처 · 클립보드 host · back) | `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt` |
| 매니페스트 (Activity 속성 · intent 필터) | `app/src/main/AndroidManifest.xml` |
| 내비게이션 호스트 · 라우트 | `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppNavHost.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppRoutes.kt` |
| 테마 | `app/src/main/java/com/starpiece/docunote/presentation/compose/theme/` |
| 표시 서식 유틸 | `app/src/main/java/com/starpiece/docunote/presentation/util/` |
| 공통 seam (클립보드 host · 포인터 시각 시계) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/TextClipboardHost.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/UptimeClock.kt` |
| Editor destination 진입 호스트 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt` |
| Library destination 화면 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/LibraryScreen.kt` |
| Editor 화면 전용 메뉴 골격 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/components/` |
