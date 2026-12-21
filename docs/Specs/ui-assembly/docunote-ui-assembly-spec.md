# Docunote UI 조립 Spec

## 메타데이터

| 항목 | 내용 |
|---|---|
| Date | 2026-09-25 |
| Status | Draft |
| Scope | UI 조립 — 앱 셸(단일 Activity · 합성 루트 · 라우트와 백 스택 · 외부 열기 · 테마 · 표시 서식 유틸)과 Editor 화면 조립(편집 진입 호스트 · 컴포지션 트리 · 상태 소유 · 명령 경로 · IME 배치 · 콘텐츠 캔버스 레이어 스택 · 뷰포트 변환 소비 · 좌표 환산 소비 · 툴바 호스팅 · 표면 목록). 화면의 행동 계약은 기능 Spec 이 소유하고, 본 문서는 합성 · 상태 소유 · 명령 경로 · 결선을 규정한다 |
| Bounded Context | UI 조립 (`presentation/compose` · `presentation/view` · `presentation/util`) — 편집 명령 · 뷰포트 변환 · 좌표 환산 · IME 판정의 권위를 소비만 하고 소유하지 않는다 |
| Related | [Editor Spec](../editor/docunote-editor-spec.md), [Gesture Spec](../gesture/docunote-gesture-spec.md), [Renderer Spec](../renderer/docunote-renderer-spec.md), [LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md), [Domain Model Spec](../domain-model/docunote-domain-model-spec.md), [Handwriting Spec](../handwriting/docunote-handwriting-spec.md), [Shape Spec](../shape/docunote-shape-spec.md), [Image Spec](../image/docunote-image-spec.md), [Library Spec](../library/docunote-library-spec.md), [Export Spec](../export/docunote-export-spec.md), [Storage Spec](../storage/docunote-storage-spec.md), [Foundation Spec](../foundation/docunote-foundation-spec.md), [사용자 설정 Spec](../preferences/docunote-preferences-spec.md) |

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
- 타 모듈의 책임을 서술하지 않는다. 책임 분배의 정본은 [Overview](../../Overview.md) §4.2 모듈 표이며, 본 문서는 자기 모듈의 의존 관계를 §2.2 Outbound 로만 표현한다.
- 코드 대응 앵커는 심볼 기반(`{경로.kt:심볼}`)으로 적고 라인 번호는 적지 않는다. 경로는 코드 저장소 루트 기준이다.
- 좌표 공간(화면 px · content px · page-local EMU)의 정의 정본은 [Overview](../../Overview.md) §5.1 과 [Renderer Spec](../renderer/docunote-renderer-spec.md) §8.5 다.

---

## 1. Purpose 와 경계 [계약]

코드 대응(대표 앵커 — 합성 루트 · 편집 진입 호스트): `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:MainActivity` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorScreenHost`

### 1.1 목적 [계약]

사용자가 보는 화면을 조립한다. 앱 셸은 플랫폼 진입(런처 실행 · 다른 앱의 문서 열기)을 받아 Library · Editor · 오픈소스 라이선스 세 화면 사이의 이동을 운영하고, Editor 화면 조립은 문서를 로드해 편집 세션을 세운 뒤 캔버스 · 툴바 · 페이지 패널 · IME 통로 · 표면(메뉴 · 대화상자 · Snackbar)을 한 화면으로 결선한다.

이 모듈은 편집 명령 · 뷰포트 변환 · 좌표 환산 · IME 판정의 권위를 소유하지 않는다 — 편집 세션 문서의 변이는 명령 dispatch 로, 뷰포트는 정변환 권위로, 입력 좌표 해석은 역변환 권위로 보낸다(§3). 본 문서가 규정하는 것은 합성 구조 · 상태 소유 · 명령 경로 · 결선이며, 각 화면의 행동 계약은 그 기능의 Spec 이 소유한다([ADR-0148](../../Decisions/ADR-0148-UI조립Spec단일2부구성과화면행동계약의기능Spec귀속.md)) — 기능 모듈이 없는 앱 셸 화면(오픈소스 라이선스)의 행동 계약만 본 문서가 소유한다(§1.2 · §5.4).

| 부 | 절 | 대상 |
|---|---|---|
| 공통 | §0~§3 · §19~§21 | 경계 · 공개 인터페이스 · 핵심 규칙 · 용어 · 관련 ADR · 코드 위치 |
| 앱 셸 부 | §4~§8 | 앱 진입점 · 라우트와 백 스택(오픈소스 라이선스 화면 포함) · 외부 열기 · 테마 · 표시 서식 유틸 |
| Editor 화면 부 | §9~§18 | 편집 진입 호스트 · 컴포지션 트리와 3단 레이아웃 · 상태 소유 · 명령 경로 · IME 배치 · 콘텐츠 캔버스 레이어 스택 · 뷰포트 변환 소비 · 좌표 환산 소비 · 툴바 호스팅 · 표면 목록 |

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppNavHost.kt:AppNavHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:EditorScreen`

### 1.2 경계와 범위 밖 [계약]

**본 문서가 소유하는 것**: 앱 셸의 계약(§4~§8 — 단일 Activity 구성, 합성 루트, 라우트와 이동 규칙, 오픈소스 라이선스 화면, 외부 열기 결선, 테마, 표시 서식 유틸)과 Editor 화면의 조립(§9~§18 — 어느 Composable 이 어느 상태를 보유하는가, 사용자 입력이 어느 경로로 명령에 도달하는가, 레이어와 표면이 어떤 순서 · 조건으로 붙는가).

**화면의 행동 계약은 기능 Spec 이 소유한다.** 본 문서는 조립만 규정하고 아래 정본으로 위임한다. 예외는 기능 모듈이 없는 앱 셸 화면이다 — 오픈소스 라이선스 화면은 이 모듈 패키지의 코드이고 그 화면이 쓰는 기능 모듈이 없으므로, 행동 계약도 본 문서 §5.4 가 소유한다.

| 대상 | 정본 |
|---|---|
| IME 통합 아키텍처 · IME 처리 · 하드웨어 키보드 키의 의미 | [Editor Spec](../editor/docunote-editor-spec.md) §2.3 · §9 |
| recomposition 트리거 · 서식 표시값 파생 · element 스타일 패널 표시값 | [Editor Spec](../editor/docunote-editor-spec.md) §11.3–11.5 |
| 자동 저장의 화면 생명주기 어댑터 | [Editor Spec](../editor/docunote-editor-spec.md) §12.2 |
| IME 통합 컴포넌트의 인터페이스 | [Editor Spec](../editor/docunote-editor-spec.md) §13 |
| focus 계약 · 별도 window 표면의 focus 무보유 · IME 세션 활성 축 | [Editor Spec](../editor/docunote-editor-spec.md) §18 |
| 툴바 탭 패널 스크롤 | [Editor Spec](../editor/docunote-editor-spec.md) §19 |
| 저장 실패 복구 제안의 재진입 게이트 · 표출 | [Editor Spec](../editor/docunote-editor-spec.md) §21 |
| 텍스트 선택 표면(하이라이트 · 컨텍스트 메뉴 · 클립보드 액션 · 소거 트리거 · 선택 핸들 · 다중 tap 단위 선택) | [Editor Spec](../editor/docunote-editor-spec.md) §24 |
| IME 배치 경계와 앱 버퍼 정합 | [Editor Spec](../editor/docunote-editor-spec.md) §25 |
| 페이지 설정 표면 · 페이지 패널의 표시 한계 | [Editor Spec](../editor/docunote-editor-spec.md) §26 |
| element 선택 chrome 의 화면 규격 | [Editor Spec](../editor/docunote-editor-spec.md) §27 |
| element 순서 조정 표면 | [Editor Spec](../editor/docunote-editor-spec.md) §28 |
| 색상 팔레트 최근 사용 색 | [Editor Spec](../editor/docunote-editor-spec.md) §29 (표시 · 기록 시점 · 공급 경로) · [사용자 설정 Spec](../preferences/docunote-preferences-spec.md) (목록 규칙 · 영속 · 앱 수명 보유자) |
| IME 조합 구간의 서식 즉시 적용 · 조합 구간 표지(조합 중인 글자의 밑줄) | [Editor Spec](../editor/docunote-editor-spec.md) §31 · §32 |
| 콘텐츠 캔버스의 Compose 레이어 합성 모델 | [Renderer Spec](../renderer/docunote-renderer-spec.md) §6.1.1 |
| 뷰포트 변환의 보유와 ViewModel · Compose 협력 | [Renderer Spec](../renderer/docunote-renderer-spec.md) §12.1 |
| 사이드바 페이지 전환 · 커서 추종 스크롤 · 선택 드래그 가장자리 자동 스크롤 · 되돌림 지점 노출 | [Renderer Spec](../renderer/docunote-renderer-spec.md) §16 · §20 · §22 · §23 |
| 페이지 배열 축(상하 · 좌우)의 기하 — 주축 · 교차축 배치 · 현재 페이지 정의 · 방향을 바꾸는 순간의 변환 산출 | [Renderer Spec](../renderer/docunote-renderer-spec.md) §11.9.1 · §16.2 · §25 |
| 앱 기본 페이지 배열 축의 영속과 보유자 | [사용자 설정 Spec](../preferences/docunote-preferences-spec.md) §6.4 |
| 문서별 페이지 배열 축의 영속과 보유자 | [Library Spec](../library/docunote-library-spec.md) §16 |
| 포인터 입력 판정과 엔진-어댑터 경계 계약 | [Gesture Spec](../gesture/docunote-gesture-spec.md) |
| Library 화면의 행동 계약(그리드 · 정렬 · 카드 메뉴 · 앱 바 더보기 메뉴 · 대화상자 · 문서 선택기 결선 · 빈 상태) | [Library Spec](../library/docunote-library-spec.md) §11 |
| PDF 출력 | [Export Spec](../export/docunote-export-spec.md) |
| 외부 문서 Import 의 수용 / 거부 판정 | [Overview](../../Overview.md) §5.2 (import 판정 권위 행) |

**Editor 화면 전용 메뉴 골격**: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/components/` 의 메뉴 골격(anchor 기반 Popup · anchor 위치 산출 · 텍스트 메뉴 · element 메뉴)은 Editor 화면만 소비한다 — 조립은 Editor 화면 부가, 행동 계약은 [Editor Spec](../editor/docunote-editor-spec.md) §18.7 · §24.4 · §28.3 이 규정한다.

**Library 화면 코드의 자리**: Library 화면 Composable 은 이 모듈 패키지에 있고(`app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/LibraryScreen.kt:LibraryScreen`) 그 상태 보유자는 application 계층에 있으나(`app/src/main/java/com/starpiece/docunote/application/library/LibraryViewModel.kt:LibraryViewModel`), 본 문서는 화면이 라우트에 붙는 자리(§5)만 규정한다.

### 1.3 종단 시나리오 [계약]

**① 외부 열기로 시작하는 기동** — 다른 앱이 `.dnote` 문서 열기를 요청해 앱이 새로 시작될 때.

```mermaid
sequenceDiagram
    participant S as 다른 앱 · 시스템
    participant A as MainActivity
    participant T as SafDocumentTransfers
    participant L as LibraryRepository
    participant Q as ExternalOpenRequests
    participant N as AppNavHost
    participant H as EditorScreenHost
    S->>A: ACTION_VIEW (data = 문서 Uri)
    A->>A: onCreate — 저장 상태 없음 · VIEW 캡처
    A->>T: importForOpen(Uri) 제출 (앱 수명)
    A->>N: 합성 루트 — 클립보드 host 제공 → 테마 → 배경 Surface → AppNavHost
    N->>N: 시작 destination library 표시
    T->>T: 표시명 조회 · 입력 스트림 열기 (IO)
    T->>L: importFromStream(stream, 표시명)
    L-->>T: 새 항목
    T-->>A: 새 항목 (같은 앱 수명 블록)
    A->>Q: 항목 id 를 대기열 끝에
    N->>Q: 대기열 관찰 (STARTED 이상)
    N->>H: editor/{id} 로 이동 (Library 위로 교체)
    N->>Q: 연 그 id 하나를 꺼냄
```

**② 편집 진입** — Editor destination 이 편집 세션을 세운다(상세 §9).

```mermaid
sequenceDiagram
    participant N as AppNavHost
    participant H as EditorScreenHost
    participant R as Library · 문서 저장소 · 앱 수명 보유자
    participant V as EditorViewModel
    participant E as EditorScreen
    N->>H: editor/{itemId}
    H->>R: 항목 조회 → 뷰포트 앵커 읽기 → 유효 페이지 배열 축 해상 → 문서 로드 → 제시 가능한 복구 스냅샷 조회 (IO)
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

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:onCreate` · `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppNavHost.kt:AppNavHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorContent` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorKeyRouting.kt:handleEditorPreviewKey` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorKeyRouting.kt:resolveInactiveSessionKeyDisposition` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeInputCoordinator.kt:onImeValueChange` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:dispatchTapAtScreenPixel`

---

## 2. 공개 인터페이스 [계약]

코드 대응(대표 앵커 — 내비게이션 호스트 · 편집 진입 호스트): `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppNavHost.kt:AppNavHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorScreenHost`

### 2.1 Inbound — 제공하는 API [계약]

모듈 밖 소비자는 플랫폼(매니페스트가 지목하는 Activity), 테스트 하네스(화면 Composable 을 직접 호스팅하고 두 seam 을 대역으로 provide 한다), Library 화면(표시 서식 유틸 · 상태 기반 외곽선 텍스트 필드 — [Library Spec](../library/docunote-library-spec.md) §2.2)이다. 콘텐츠 캔버스(`EditorCanvas`)는 같은 모듈의 Editor 화면만 부르는 `internal` Composable 이라 이 표에 없다 — 인자 계약은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §12.1 이다.

| API | 계약 요약 | 코드 대응 |
|---|---|---|
| `MainActivity` | 앱의 유일한 Activity — 런처 진입과 문서 열기 intent 를 받는다(§4 · §6) | `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:MainActivity` |
| `AppNavHost(navController, modifier)` | 앱 전역 내비게이션 호스트 — Library · Editor · 오픈소스 라이선스 세 destination 을 두고, 외부 열기 대기열을 관찰해 등재된 항목의 Editor 를 Library 위로 교체해 연다(§5 · §6). 대기열은 Koin 에서 얻는다 | `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppNavHost.kt:AppNavHost` |
| 이동 가드 `rememberResumedOnly` · 외부 열기 스택 규칙 `openEditorReplacingStack` | 이동 입력을 그 destination 이 RESUMED 일 때만 실행하는 람다(§5.3) · Library 위로 교체해 Editor 를 여는 이동(§5.2, [ADR-0242](../../Decisions/ADR-0242-외부열기성공은Library위로교체해Editor를연다.md)) | `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/NavigationGuards.kt:rememberResumedOnly` · `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/NavigationGuards.kt:openEditorReplacingStack` |
| 외부 열기 대기열 `ExternalOpenRequests` | 외부 열기로 등재된 항목 id 의 앱 수명 순서 대기열 — 넣기 `offer` · 연 그 id 하나 꺼내기 `consumed`(§6.3) | `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/ExternalOpenRequests.kt:ExternalOpenRequests` |
| `AppRoutes` | 라우트 상수 `LIBRARY` · `EDITOR_PATTERN` · `LICENSES` · 인자 키 `EDITOR_ARG_ITEM_ID` 와 Editor 라우트 빌더 `editor(itemId)`(§5.1) | `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppRoutes.kt:AppRoutes` |
| `EditorScreenHost(itemId, onNavigateUp, modifier)` | Editor destination 의 진입 호스트 — 항목 id 로 문서를 로드하고 편집 세션을 조립한다(§9). 호스팅하는 자리는 `LocalTextClipboardHost` 를 provide 해야 한다(UI-INV6) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorScreenHost` |
| `OpenSourceLicensesScreen(onNavigateUp, modifier)` | 오픈소스 라이선스 destination 의 화면 — 번들 서드파티 고지 자산의 전문을 보인다(§5.4) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/licenses/OpenSourceLicensesScreen.kt:OpenSourceLicensesScreen` |
| `TextClipboardHost` · `LocalTextClipboardHost` | 텍스트 클립보드 다섯 동작(잘라내기 · 복사 · 붙여넣기 · 삭제 · 붙여넣기 가능 여부)의 seam — 편집 화면은 이 계약만 알고 구현은 호스팅하는 자리가 provide 한다. 기본값은 즉시 실패(§4.5) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/TextClipboardHost.kt:TextClipboardHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/TextClipboardHost.kt:LocalTextClipboardHost` |
| `LocalUptimeClock` | 포인터 이벤트와 같은 시각축의 "지금" 을 읽는 시계 seam — 기본값은 시스템 uptime 시계이고, Compose 테스트 하네스가 가상 시계로 덮는다 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/UptimeClock.kt:LocalUptimeClock` |
| `DocunoteTheme(darkTheme, dynamicColor, content)` | 앱의 Material 테마 — 색 체계 · chrome 타이포그래피 · 모양(§7) | `app/src/main/java/com/starpiece/docunote/presentation/compose/theme/Theme.kt:DocunoteTheme` |
| 표시 서식 유틸 `formatFileSize` · `sanitizeForFileName` · `importFailureMessage` · `normalizeClipboardLineBreaks` · `exportResultNotice` | 파일 크기 표기 · 저장 제안 파일명 · Import 실패 문면 · 클립보드 개행 정규화 · 내보내기 결과 안내(§8) | `app/src/main/java/com/starpiece/docunote/presentation/util/FileSizeFormatter.kt:formatFileSize` · `app/src/main/java/com/starpiece/docunote/presentation/util/DisplayNameSanitizer.kt:sanitizeForFileName` · `app/src/main/java/com/starpiece/docunote/presentation/util/ImportFailureMessages.kt:importFailureMessage` · `app/src/main/java/com/starpiece/docunote/presentation/util/ClipboardTextNormalizer.kt:normalizeClipboardLineBreaks` · `app/src/main/java/com/starpiece/docunote/presentation/util/ExportResultNotice.kt:exportResultNotice` |
| SAF 문서 도우미 `queryDisplayName` · `querySize` · `openExportOutputStream` | 선택기 결과 문서의 표시 이름 · 크기 조회 · 내보내기 출력 열기(잘라 내기 모드, §8) | `app/src/main/java/com/starpiece/docunote/presentation/util/SafDocuments.kt:queryDisplayName` · `app/src/main/java/com/starpiece/docunote/presentation/util/SafDocuments.kt:querySize` · `app/src/main/java/com/starpiece/docunote/presentation/util/SafDocuments.kt:openExportOutputStream` |
| SAF 결선 컴포넌트 `SafDocumentTransfers` — `importDocument` · `importForOpen` · `exportLibraryItem` · `exportDocumentPdf` · `discardTarget` · 제공자 호출 경계 `SafDocumentResolver` | 문서 선택기 · 외부 열기 문서의 가져오기 · 내보내기를 한 자리에서 결선한다 — 앱 수명 실행, 제공자 호출 IO, 실패한 내보내기의 대상 처분, 결과 알림(§8, [ADR-0241](../../Decisions/ADR-0241-사용자가확인한문서연산은앱수명에서완주하고결과는앱수준알림으로뜬다.md) · [ADR-0244](../../Decisions/ADR-0244-내보내기실패시내용이비워진대상문서는지운다.md)). Library 화면 · 외부 열기 · Editor PDF 진입점이 모두 이것을 부른다 | `app/src/main/java/com/starpiece/docunote/presentation/saf/SafDocumentTransfers.kt:SafDocumentTransfers` · `app/src/main/java/com/starpiece/docunote/presentation/saf/SafDocumentResolver.kt:SafDocumentResolver` |
| 앱 수명 연산 실행기 `CompletingOperations` — `launch` · `complete` · 결과 알림 포트 `UserNotifier` · 알림 종류 `UserNotice` | 사용자가 확인한 문서 연산을 앱 수명 스코프에서 끝까지 실행하고(호출자가 취소되면 기다림만 끊긴다), 결과는 블록 안에서 알림 포트로 낸다 — application 계층은 알림의 종류만 내고 문면은 알림 구현이 정한다(UI-INV12). SAF 결선 컴포넌트 · 앱 진입 Activity · Library 화면 상태 보유자([Library Spec](../library/docunote-library-spec.md) §11.6)가 부른다 | `app/src/main/java/com/starpiece/docunote/application/operation/CompletingOperations.kt:CompletingOperations` · `app/src/main/java/com/starpiece/docunote/application/notice/UserNotifier.kt:UserNotifier` · `app/src/main/java/com/starpiece/docunote/application/notice/UserNotice.kt:UserNotice` |
| 결과 알림 구현 `ToastUserNotifier` | 알림 포트(`UserNotifier`)의 Toast 구현 — 알림 문면의 단일 위치, 애플리케이션 문맥이라 지금 보이는 화면 위에 뜬다(§18.3) | `app/src/main/java/com/starpiece/docunote/presentation/notice/ToastUserNotifier.kt:ToastUserNotifier` |
| `OutlinedStateTextField(state, label, modifier, inputTransformation, keyboardOptions, onKeyboardAction, isError, errorMessage, prefix, trailingIcon)` | 상태 기반 한 줄 외곽선 텍스트 필드 — 텍스트 상태 객체를 받아 Material 3 외곽선 필드와 같은 외형으로 그리고, 붙여넣기 · IME · 하드웨어 키가 한 상태를 편집해 붙여넣기 직후 IME 편집 명령이 이전 텍스트를 되울리지 않는다. 오류면 `errorMessage` 를 보조 문구 · 오류 의미 속성으로 단다(§21). `label` 이 `null` 이면 라벨과 라벨 위 여백이 없고(칸 위에 제목을 따로 둔 칸 — HOME 줄 간격 칸), `trailingIcon` 은 칸 끝 자리의 컴포저블이다(줄 간격 칸의 프리셋 메뉴 버튼) | `app/src/main/java/com/starpiece/docunote/presentation/compose/components/OutlinedStateTextField.kt:OutlinedStateTextField` |

### 2.2 Outbound — 의존하는 타 모듈 API [계약]

| 의존 API | 소유 모듈 (Spec) | 코드 대응 |
|---|---|---|
| 편집 명령 단일 관문 `dispatch` · 편집 상태 흐름(문서 · 문서 버전 · 커서 · 선택 · 최근 명령 결과 등) · 선택 조각 추출 `selectedFragment` · 흐름 조각 붙여넣기 준비 · 적용 `pasteFragment` · `preparedPastes` · `applyPreparedPaste` | 명령 dispatch · 화면 상태 — [Editor Spec](../editor/docunote-editor-spec.md) §24.2 · §37.4 | `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:dispatch` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:selectedFragment` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:pasteFragment` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:applyPreparedPaste` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:lastOutcome` |
| 편집 세션 주입 `installDocument` · `installRecoveredDocument` 와 재생성 채택 `adoptRelayout` | [Editor Spec](../editor/docunote-editor-spec.md) §21.4 · [Overview](../../Overview.md) §5.2 (렌더 · install 대상 문서 산출 행) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:installDocument` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:installRecoveredDocument` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:adoptRelayout` |
| 편집 명령 어휘 `EditorCommand` · 명령 결과 `ExecutionOutcome` | [Editor Spec](../editor/docunote-editor-spec.md) §11.1 | `app/src/main/java/com/starpiece/docunote/domain/editor/EditorCommand.kt:EditorCommand` · `app/src/main/java/com/starpiece/docunote/domain/editor/EditorResult.kt:ExecutionOutcome` |
| 서식 토글 종류 `TextFormatToggle` · 그 필드 하나만 채운 패치 `patch` — HOME 탭 토글 콜백의 종류 어휘이자 서식 토글 허브(§12.2)의 패치 산출 | [Editor Spec](../editor/docunote-editor-spec.md) §11.4.1 · §13.5 | `app/src/main/java/com/starpiece/docunote/domain/editor/TextFormatToggle.kt:TextFormatToggle` · `app/src/main/java/com/starpiece/docunote/domain/editor/TextFormatToggle.kt:patch` |
| element 변형 제어 묶음 `ElementControllerSet` | 명령 dispatch · 화면 상태 — [Editor Spec](../editor/docunote-editor-spec.md) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementControllerSet.kt:ElementControllerSet` |
| 올가미 묶음 선택 `LassoSelectionController` · element 클립보드 `ElementClipboardController` · 앱 수명 클립 `ElementClipboard` · 시스템 클립보드 표지 포트 `ElementClipMarker` · 획 판정 점 `strokePointsOf` | [Editor Spec](../editor/docunote-editor-spec.md) §38 · [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §12.2 | `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/LassoSelectionController.kt:LassoSelectionController` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementClipboardController.kt:ElementClipboardController` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementClipMarker.kt:ElementClipMarker` · `app/src/main/java/com/starpiece/docunote/domain/document/body/StrokePointSource.kt:strokePointsOf` |
| 손글씨 · 도형 · 이미지의 화면 상태 보유자 | [Handwriting Spec](../handwriting/docunote-handwriting-spec.md) · [Shape Spec](../shape/docunote-shape-spec.md) · [Image Spec](../image/docunote-image-spec.md) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/HandwritingViewModel.kt:HandwritingViewModel` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/ShapeViewModel.kt:ShapeViewModel` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/ImageViewModel.kt:ImageViewModel` |
| 뷰포트 정변환 `TransformState` · 입력 역변환 `InputCoordinateResolver` · 가시 페이지 산출 `ViewportCalculator` · 렌더 `RenderingPipeline` · 뷰포트 앵커 `ViewportAnchor`(재열기 복원 단위 — 캡처 `captureViewportAnchor` · 초기 배치 입력 `computeInitialTransform`) · 앵커 중앙 배치 산출 `computeAnchorCenteredTransform`(방향 전환 · 페이지 명령 뒤 화면 유지) · 지정 페이지 기준 화면 중앙 캡처 `captureViewportAnchorOn` · 문서 밖 점의 최근접 페이지 해상 `screenPixelToNearestPageLocalEMU` · 페이지 원점 차 `pageOriginDeltaEmu` | [Renderer Spec](../renderer/docunote-renderer-spec.md) §8.6 · §11.9 · §12.1 · §24 · §25 | `app/src/main/java/com/starpiece/docunote/domain/layout/TransformState.kt:TransformState` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:InputCoordinateResolver` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportCalculator.kt:ViewportCalculator` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/RenderingPipeline.kt:RenderingPipeline` · `app/src/main/java/com/starpiece/docunote/domain/layout/ViewportAnchor.kt:ViewportAnchor` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportCalculator.kt:computeAnchorCenteredTransform` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:captureViewportAnchorOn` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:screenPixelToNearestPageLocalEMU` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:pageOriginDeltaEmu` |
| 페이지 배열 축 값 타입 `PageFlowAxis`(상하 · 좌우 — 주축 · 교차축 성분 선택) | Layout(`domain/layout`) — 의미는 [Renderer Spec](../renderer/docunote-renderer-spec.md) | `app/src/main/java/com/starpiece/docunote/domain/layout/PageFlowAxis.kt:PageFlowAxis` |
| 위치 합성 `pageLocalToContentPx` · `pageLocalRectToContentPx`(page-local EMU 점 · 사각형을 page 원점 위 content px 에) · `contentRectToPageLocalPx`(content px 사각형을 page 원점으로 옮긴 캔버스의 page-local px 로 — 원점을 빼는 방향) | Layout — [Overview](../../Overview.md) §5.2 (위치 계산 행) | `app/src/main/java/com/starpiece/docunote/presentation/layout/PageLocalContentConversions.kt:pageLocalToContentPx` · `app/src/main/java/com/starpiece/docunote/presentation/layout/PageLocalContentConversions.kt:pageLocalRectToContentPx` · `app/src/main/java/com/starpiece/docunote/presentation/layout/PageLocalContentConversions.kt:contentRectToPageLocalPx` |
| caret · 선택 경계 해상 `resolveCaretPosition` · `resolveSelectionBounds`(콘텐츠 캔버스가 역할 타입 `TextGeometryQuery` 로 받는다) · overlay hit `hitTestOverlay` · 올가미 판정 `hitTestLasso`(합성 `LayoutEngine`) | [LayoutEngine Spec](../layout-engine/docunote-layout-engine-spec.md) | `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:resolveCaretPosition` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:resolveSelectionBounds` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:hitTestOverlay` · `app/src/main/java/com/starpiece/docunote/domain/layout/LayoutEngine.kt:hitTestLasso` |
| 화면 길이 환산 `screenLengthToContentPx`(→ content px — 표시 배율을 벗긴 길이) · `screenLengthToPageLocalEmu`(→ page-local EMU) | Layout — [Overview](../../Overview.md) §5.2 (화면 길이 환산 행) | `app/src/main/java/com/starpiece/docunote/presentation/layout/ScreenLengthConversions.kt:screenLengthToContentPx` · `app/src/main/java/com/starpiece/docunote/presentation/layout/ScreenLengthConversions.kt:screenLengthToPageLocalEmu` |
| 앱 내장 폰트 자산 경로 상수 | [Renderer Spec](../renderer/docunote-renderer-spec.md) §9.2 | `app/src/main/java/com/starpiece/docunote/presentation/layout/FontResolver.kt:ASSET_NOTO_SANS_CJK_REGULAR` · `app/src/main/java/com/starpiece/docunote/presentation/layout/FontResolver.kt:ASSET_NOTO_SANS_CJK_BOLD` |
| 포인터 입력 판정(제스처 엔진) · 입력 모드 `InputMode` | [Gesture Spec](../gesture/docunote-gesture-spec.md) | `app/src/main/java/com/starpiece/docunote/presentation/gesture/GestureEngine.kt:GestureEngine` · `app/src/main/java/com/starpiece/docunote/presentation/input/InputMode.kt:InputMode` |
| Library 저장소 포트 `LibraryRepository`(첫 로드 대기 `awaitLoaded` 포함) · 저장 실패 사실 `SaveFailureStore` · 복구 스냅샷 `RecoverySnapshotStore` · 항목 `LibraryItem` · Library 화면 상태 보유자 `LibraryViewModel` · 목록 상태 `LibraryUiState` | [Library Spec](../library/docunote-library-spec.md) §2.1 · §11 | `app/src/main/java/com/starpiece/docunote/domain/library/repository/LibraryRepository.kt:LibraryRepository` · `app/src/main/java/com/starpiece/docunote/domain/library/repository/LibraryRepository.kt:awaitLoaded` · `app/src/main/java/com/starpiece/docunote/domain/library/repository/SaveFailureStore.kt:SaveFailureStore` · `app/src/main/java/com/starpiece/docunote/domain/library/repository/RecoverySnapshotStore.kt:RecoverySnapshotStore` · `app/src/main/java/com/starpiece/docunote/domain/library/model/LibraryItem.kt:LibraryItem` · `app/src/main/java/com/starpiece/docunote/application/library/LibraryViewModel.kt:LibraryViewModel` · `app/src/main/java/com/starpiece/docunote/application/library/LibraryUiState.kt:LibraryUiState` |
| 문서 열기 포트 `DocumentRepository.openDocument`(문서와 그 본문 저장소의 한 쌍 `OpenedDocument`) | [Storage Spec](../storage/docunote-storage-spec.md) §2.1 · §4.2 | `app/src/main/java/com/starpiece/docunote/domain/document/repository/DocumentRepository.kt:openDocument` · `app/src/main/java/com/starpiece/docunote/domain/document/repository/OpenedDocument.kt:OpenedDocument` |
| `.dnote` 파일 식별 상수 `DnoteFileType`(확장자 · MIME) | Domain — 형식 상수의 wire 의미는 [.dnote 형식 Spec](../dnote/dnote-format-spec.md) §13.1 | `app/src/main/java/com/starpiece/docunote/domain/document/format/DnoteFileType.kt:DnoteFileType` |
| PDF 출력 포트 `PdfExporter` · PDF 확장자 · MIME 상수 `PdfFormat` | [Export Spec](../export/docunote-export-spec.md) §2.1 | `app/src/main/java/com/starpiece/docunote/domain/export/PdfExporter.kt:PdfExporter` · `app/src/main/java/com/starpiece/docunote/presentation/export/PdfFormat.kt:PdfFormat` |
| 문서 예외 계층 `DocumentException` (Import 실패 분류 · 로드 실패 문면 분류의 입력) | [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) | `app/src/main/java/com/starpiece/docunote/domain/exception/DocumentException.kt:DocumentException` |
| 저장 실패 원인 `SaveFailureReason` · 분류 `SaveFailureKind` (저장 실패 문면의 입력) · 진단 코드 `failureDiagnosticCode` (상세 표면 문면의 진단 단서) | [Library Spec](../library/docunote-library-spec.md) §12 · [Storage Spec](../storage/docunote-storage-spec.md) §4.3 | `app/src/main/java/com/starpiece/docunote/domain/library/model/SaveFailureReason.kt:SaveFailureReason` · `app/src/main/java/com/starpiece/docunote/domain/exception/FailureDiagnostics.kt:failureDiagnosticCode` |
| 최근 사용 색 앱 수명 보유자 `RecentColorController` — 목록 관찰 · 기록 진입 | [사용자 설정 Spec](../preferences/docunote-preferences-spec.md) §2.1 · §6 | `app/src/main/java/com/starpiece/docunote/application/preferences/RecentColorController.kt:RecentColorController` · `:recentColors` · `:record` |
| 지우개 크기 산식 `EraserSize` — DRAW 탭 크기 라벨이 지름을 받는다 | [Handwriting Spec](../handwriting/docunote-handwriting-spec.md) §2.8 · §2.10 | `app/src/main/java/com/starpiece/docunote/domain/handwriting/model/EraserSize.kt:EraserSize` |
| 항목별 뷰포트 앵커 앱 수명 보유자 `ViewportAnchorController` — 읽기 `read` · 기록 진입 `record`(앵커 · 지움) | [Library Spec](../library/docunote-library-spec.md) §15 | `app/src/main/java/com/starpiece/docunote/application/library/ViewportAnchorController.kt:ViewportAnchorController` · `:read` · `:record` |
| 문서별 페이지 배열 축 앱 수명 보유자 `PageFlowAxisController` — 읽기 `read`(값 없음은 `null`) · 기록 진입 `record` | [Library Spec](../library/docunote-library-spec.md) §16 | `app/src/main/java/com/starpiece/docunote/application/library/PageFlowAxisController.kt:PageFlowAxisController` · `:read` · `:record` |
| 앱 기본 페이지 배열 축 앱 수명 보유자 `DefaultPageFlowAxisController` — 관찰 `defaultAxis` · 첫 값 대기 조회 `current` · 기록 진입 `set` | [사용자 설정 Spec](../preferences/docunote-preferences-spec.md) §2.1 · §6.4 | `app/src/main/java/com/starpiece/docunote/application/preferences/DefaultPageFlowAxisController.kt:DefaultPageFlowAxisController` · `:defaultAxis` · `:current` · `:set` |
| 편집 스코프 한정자 `EDITOR_SCOPE_QUALIFIER` · 스코프 공유 의존 `EditorDependencies`(축별 산출점 접근자 `viewportCalculatorFor` · `inputCoordinateResolverFor` 포함) · 앱 수명 코루틴 스코프 · 로깅 보조 `identityHex` | [Foundation Spec](../foundation/docunote-foundation-spec.md) §2.1 · §2.3 · §3 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorDependencies.kt:EDITOR_SCOPE_QUALIFIER` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorDependencies.kt:EditorDependencies` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorDependencies.kt:viewportCalculatorFor` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorDependencies.kt:inputCoordinateResolverFor` · `app/src/main/java/com/starpiece/docunote/di/DataModule.kt` · `app/src/main/java/com/starpiece/docunote/domain/common/logging/IdentityHex.kt:identityHex` |
| 로그 출력 지점 — Android 구현 객체 `AndroidLogger`. 화면 조립 · 입력 어댑터 · IME 조정 · 툴바 · SAF 결선 · 진입 Activity 가 직접 부른다(생성자 주입 경로가 없는 Composable · `object` · 최상위 함수 · Activity) | [Foundation Spec](../foundation/docunote-foundation-spec.md) §5.2 · §5.3 · §3 FND-INV7 | `app/src/main/java/com/starpiece/docunote/presentation/logging/AndroidLogger.kt:AndroidLogger` |

내비게이션 호스트 · Library 화면 · 편집 진입 호스트는 `koinInject` · `koinViewModel` 로 의존을 받는다(편집 스코프는 편집 진입 호스트가 composition 의 컨테이너에서 얻는다). Composable 은 Koin 전역 컨텍스트를 직접 부르지 않고, presentation 은 DI 패키지를 참조하지 않는다 — 주입 경로의 배선과 의존 획득의 현행은 [Foundation Spec](../foundation/docunote-foundation-spec.md) §3 이 규정한다. presentation · application 은 data 계층 구체를 import 하지 않는다(레이어 경계 게이트 `LayerBoundarySourceGateTest`).

---

## 3. 핵심 규칙 [계약]

| ID | 규칙 | 코드 대응 |
|---|---|---|
| UI-INV1 | **편집 세션 문서의 변이는 명령 dispatch 로만 일어난다.** UI 조립의 모든 입력 경로(키 · IME · 포인터 · 툴바 · 메뉴 · AppBar · 클립보드 host)는 편집 ViewModel 의 `dispatch` 또는 내부에서 `dispatch` 하는 ViewModel · controller 메서드에 도달한다. 수식 편집 패널의 반영은 결과를 돌려받는 수식 편집 진입(`dispatchFormulaEdit` — 넣기 · 교체 · 삭제 세 명령만 받고 `dispatch` 와 같은 실행 · 적용 경로를 탄다)에 닿는다. 준비가 끝난 흐름 조각 붙여넣기의 적용(`applyPreparedPaste` — `InsertFragment` 하나를 `dispatch` 와 같은 실행 · 적용 경로로, 진입 시점 또는 지금 커서 · 선택 위에서 실행한다 — [Editor Spec](../editor/docunote-editor-spec.md) §37.4)도 같다. Composable 이 `Document` 를 직접 바꾸는 경로는 없다. `dispatch` 밖에서 편집 세션 문서를 바꾸는 것은 세션 주입(`installDocument` · `installRecoveredDocument` · `adoptRelayout`)뿐이며 이는 편집이 아니다([ADR-0012](../../Decisions/ADR-0012-명령dispatchSSoT.md)). Library 저장소 연산(생성 · 이름 변경 · 삭제 · Import · 내보내기)은 편집 세션 밖의 저장 파일을 다루는 Library 포트 호출이다. 툴바의 최근 사용 색 기록은 문서를 바꾸지 않는 앱 전역 설정 쓰기라 `dispatch` 가 아니라 앱 수명 보유자의 기록 진입에 닿는다([사용자 설정 Spec](../preferences/docunote-preferences-spec.md) §3). 앱 바 더보기 메뉴의 페이지 넘김 방향 선택과 "지금 방향을 기본값으로" 도 문서를 바꾸지 않는다 — 앞의 것은 화면의 유효 축 상태를 바꾸고 문서별 값 보유자에, 뒤의 것은 앱 기본값 보유자에 기록한다(§9.5, [ADR-0200](../../Decisions/ADR-0200-페이지배열축의선택과영속과전환.md)) | `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:dispatch` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:applyPreparedPaste` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SystemTextClipboardHost.kt:SystemTextClipboardHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorContent` |
| UI-INV2 | **뷰포트 정변환의 권위는 `TransformState` 하나, 입력 역변환(화면 좌표 → page-local)의 권위는 `InputCoordinateResolver` 하나다.** `TransformState` 는 콘텐츠 캔버스가 쥔 뷰포트 중재기가 UI 전용 상태로 보유하고(§15 · [Renderer Spec](../renderer/docunote-renderer-spec.md) §12.1), 가시 페이지 산출 · 변환 layer 인자 · 입력 역변환 · 메뉴 anchor 정변환이 모두 이 두 권위를 거친다. UI 조립에 사설 zoom · pan 산식이나 사설 역변환은 없다([ADR-0011](../../Decisions/ADR-0011-가역Viewport변환계약.md) · [ADR-0013](../../Decisions/ADR-0013-ViewportCenterPivot채택.md)) | `app/src/main/java/com/starpiece/docunote/domain/layout/TransformState.kt:TransformState` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:InputCoordinateResolver` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorViewportArbiter.kt:EditorViewportArbiter` |
| UI-INV3 | **좌표 · 길이 환산의 현행 소비 경로.** 화면 dp 로 규정된 길이는 쓰임에 따라 세 방식으로 소비된다 — ① 그려지는 길이(element chrome 의 반지름 · 테두리, 텍스트 선택 핸들 크기)는 `screenLengthToContentPx` 로 표시 배율을 벗긴 content px([Editor Spec](../editor/docunote-editor-spec.md) §27.2) ② 문서 좌표계에 놓는 길이(element 핸들 hit 반경 · 회전 핸들 오프셋 · element 메뉴 세로 gap · 텍스트 메뉴 하단 여유)는 `screenLengthToPageLocalEmu` 를 거친 page-local EMU ③ 텍스트 선택 핸들의 hit 판정은 핸들 anchor 를 화면 px 로 정변환해 화면 px 거리로 비교한다. page-local EMU 점 · 사각형을 content px 에 놓는 위치는 위치 합성 함수(`pageLocalToContentPx` · `pageLocalRectToContentPx` — 가시 페이지 원점과 화면 dpi 를 인자로 받고 음수 page-local 을 거부하지 않는다)를 한 번 불러 얻고, 소비자가 페이지 원점 가산과 EMU → px 환산을 손으로 조립하지 않는다. `CoordinateSystem.emuToPixel` 을 직접 쓰는 것은 원점이 필요 없는 스칼라 · 길이 환산뿐이다 — 지우개 커서 반경, 캔버스를 원점으로 옮긴 뒤 그리는 되돌림 강조의 이미지 꼭짓점 · 배치 고스트 오프스크린 범위, 이미 content-global 인 포인터로 band 를 고르는 element 이동 중 페이지 전환 판정. 화면 dpi 는 콘텐츠 캔버스가 산출한 값 하나다(§16.3). 위치 계산 권위의 지정은 [Overview](../../Overview.md) §5.2 가 소유하며, 소비 현황의 상세는 §16 이다 | `app/src/main/java/com/starpiece/docunote/presentation/layout/ScreenLengthConversions.kt:screenLengthToContentPx` · `app/src/main/java/com/starpiece/docunote/presentation/layout/ScreenLengthConversions.kt:screenLengthToPageLocalEmu` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/ElementHandleMetrics.kt:elementHandleChrome` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/SelectionHandleLayer.kt:selectionHandleDrawSpecs` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:resolveSelectionHandle` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/RevealBandGeometry.kt:buildRevealDrawItems` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:reattributeOwnerToPointerBand` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/InkPreviewLayer.kt:drawEraserCursorContent` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/VisiblePageRects.kt:visiblePageRectsContentPx` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/ImagePlacementGhostLayer.kt:drawPlacementGhost` |
| UI-INV4 | **명령 결과 · 이미지 준비 실패 알림과 저장 실패 알림은 서로 다른 Snackbar 채널이다.** 명령 결과의 실패(`ExecutionOutcome` 중 문면이 정의된 실패)와 이미지 배치 준비 실패(고른 이미지를 받아들이지 못함)는 Editor 화면의 Snackbar host 가 각각 `editorOutcomeMessage` · `imagePlacementPrepareMessage` 문면으로 표출하고, 자동 저장 실패와 재진입 시 지난 실패 사실은 편집 진입 호스트의 Snackbar host 가 표출한다(표출 계약은 [Editor Spec](../editor/docunote-editor-spec.md) §21.6). 한 채널의 표출이 다른 채널의 알림을 대체하거나 소거하지 않는다 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:editorOutcomeMessage` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:imagePlacementPrepareMessage` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SaveFailureSnackbarHost.kt:SaveFailureSnackbarHost` |
| UI-INV5 | **Activity 재생성에서 보장되는 화면 상태는 ViewModel 이 보유한 상태, 저장 · 복원 대상으로 선언된(`rememberSaveable`) 화면 상태, 내비게이션 백 스택, 그리고 Library 가 영속한 항목별 뷰포트 앵커로 복원되는 뷰포트 위치와 같은 로드 경로가 다시 정하는 유효 페이지 배열 축이다.** 축은 메뉴에서 바꿀 때마다 문서별 값 보유자에 기록되므로 새 composition 의 로드 경로가 같은 축을 읽는다(§9.1). 위치는 재열기와 같은 경로 — 콘텐츠 캔버스의 이탈 캡처 → 앱 수명 보유자 → 새 composition 의 로드 경로 읽기(§9.1) → 초기 배치 입력 — 로 되살아나며, 배율은 진입 맞춤이다([Renderer Spec](../renderer/docunote-renderer-spec.md) §24). composition 수명 상태(뷰포트 변환 상태 자체 — 배율 포함, 위치는 앵커로 복원 · IME 조합 버퍼 · 대화상자 표시 여부 등)는 재생성 경로에서 리셋되며, 이 리셋은 수용된 성질이다([ADR-0055](../../Decisions/ADR-0055-Activity구성변경처리정책과잔여재생성경로보장범위.md) · [ADR-0104](../../Decisions/ADR-0104-Dpad클래스키보드navigation축자체처리와관측축선언경계적용.md) · [ADR-0155](../../Decisions/ADR-0155-잔여재생성경로뷰포트위치의재열기영속경로복원.md)). 재생성이 일어나는 축은 §4.3 | `app/src/main/AndroidManifest.xml` · `app/src/main/java/com/starpiece/docunote/application/library/ViewportAnchorController.kt:ViewportAnchorController` · `app/src/main/java/com/starpiece/docunote/application/library/PageFlowAxisController.kt:PageFlowAxisController` · `app/src/test/java/com/starpiece/docunote/presentation/view/MainActivityConfigChangesGuardTest.kt` |
| UI-INV6 | **CompositionLocal seam 의 기본값.** 호스팅하는 자리가 구현을 provide 해야 하는 seam(`LocalTextClipboardHost`)은 기본값이 즉시 실패다 — provide 없이 편집 화면을 조립하면 조용한 무동작 대신 composition 시점에 실패한다([ADR-0074](../../Decisions/ADR-0074-텍스트클립보드host결선의CompositionLocalseam채택.md)). 프로덕션 값이 하나로 정해진 seam(`LocalUptimeClock` — 시스템 uptime 시계)은 그 값을 기본값으로 두고 테스트 하네스만 덮는다. 두 seam 모두 세션 중 값이 바뀌지 않아 static CompositionLocal 이다 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/TextClipboardHost.kt:LocalTextClipboardHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/UptimeClock.kt:LocalUptimeClock` |
| UI-INV7 | **composition 범위 코루틴이 메인이 아닌 스레드에서 끝나는 작업을 기다리면, 그 결과는 메인 스레드에서 상태에 반영한다.** composition 범위 코루틴은 상태 생산 효과 · 효과 · 화면 코루틴 스코프에서 시작한 코루틴이다. 메인이 아닌 스레드에서 끝나는 작업에는 화면이 직접 연 IO 구간뿐 아니라, 안에서 스레드를 바꾸는 포트 호출(저장소 · 출력 포트 · 썸네일 확보)도 든다. 결과를 받는 코드 형태는 공용 함수 `withMainResume` 하나다 — 그 블록 안에서 기다리고 블록 뒤에서 반영한다. 메인이 아닌 스레드에서 값을 내는 흐름은 수집 문맥을 메인으로 두고 모은다 — 수명 인지 수집도 수집 블록은 호출자 문맥에서 돌므로 같은 규칙을 따른다. 재개 스레드는 그 코루틴 문맥의 디스패처가 정하므로, 이 규칙은 문맥의 디스패처와 무관하게 코드로 성립시킨다([ADR-0194](../../Decisions/ADR-0194-composition범위코루틴결과의메인스레드반영규약.md)) | `app/src/main/java/com/starpiece/docunote/presentation/compose/util/MainResume.kt:withMainResume` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorScreenHost` · `app/src/test/java/com/starpiece/docunote/presentation/compose/CompositionMainResumeSourceGateTest.kt` |
| UI-INV8 | **Editor 진입이 연 문서는 설치되거나 정확히 한 번 닫힌다.** 연 문서(문서와 본문 저장소의 보유)는 편집 콘텐츠가 설치하면 ViewModel 이 쥐고(ViewModel 정리 때 닫는다), 설치 no-op(재생성)이면 편집 콘텐츠가 닫는다. 그 밖에는 호스트가 닫는다 — 복구 문서를 처분하면 쓰이지 않는 디스크 문서를 바로, 결과가 바뀌거나 호스트가 사라지면(복구 제안 중 이탈 등) 처분되지 않은 열기를, 열기가 끝난 뒤 메인 복귀 전에 취소돼 결과가 버려지면 그 자리에서. 호스트는 열기마다 처분(설치 · 닫기)을 기록해 두 번 닫지 않는다 — 열린 3.0 컨테이너 핸들을 남기지 않는다([Storage Spec](../storage/docunote-storage-spec.md) §13) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorScreenHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorContent` · `app/src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorOpenedDocumentReleaseTest.kt` · `app/src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorEntryBodyVerificationTest.kt` |
| UI-INV9 | **프레임 단위로 바뀌는 상태는 그리는 단계에서 읽고, 상위 Composable 은 그 상태의 전이 값만 구독한다.** 프레임 단위 상태는 펜 획 점 · 지우개 커서 · 선택 element 의 조작 중 값 · 도형 그리기 미리보기 · 이미지 배치 고스트 · 이미지 crop 모드 회전 핸들 끌기 표시(끌기를 시작하고 끝낼 때만 바뀌지만 같은 형태로 읽는다 — 끄는 동안의 각도는 선택 element 의 조작 중 값이 담는다) · 경계 막힘 상태(막힌 동안 접촉 경계가 프레임마다 바뀐다) · 뷰포트 변환(pan · pinch)이다. 그리는 레이어는 그 값을 provider 로 받아 그리기 단계에서 읽는다 — 값이 바뀌면 재구성 없이 그 노드만 다시 그린다. 편집 화면 루트 · 본문(`EditorScreenBody`) · 콘텐츠 캔버스 본문 · 콘텐츠 레이어 본문(`EditorContentLayers`)은 원값을 읽지 않고, 한 번 수집한 State 에서 필요한 전이 값(선택 id · 패널 스타일 · owner 페이지 · 가시 페이지 목록 · 현재 페이지)만 파생 상태로 구독한다 — 파생 값이 같으면(구조 동등) 무효화하지 않는다. 뷰포트 변환은 composition 밖에서 읽는다 — 배율 · 이동 · pivot 은 변환 노드 layout 블록의 배치 단계(명시 layer 에 쓴다), padded 치수와 content origin 배치는 layout 블록(배율과 무관한 값이라 pinch 에도 다시 돌지 않는다), 메뉴 anchor 는 메뉴가 열려 있는 동안 메뉴 host(캔버스 본문과 다른 재구성 스코프)가 읽는다. 산출 함수와 keystone 계약(가역 변환 · center-pivot · 노드 예산)은 그대로다. 예외: 이미지 crop 세션의 조작(crop 마크 · crop rect 회전 · crop rect 이동) 중에는 패널 이미지 스타일(편집의 builder base — crop 포함)이 프레임마다 바뀌어 패널을 읽는 스코프가 다시 구성된다. 근거: [ADR-0246](../../Decisions/ADR-0246-편집화면의프레임단위상태는그리는단계에서읽고뷰포트변환은composition밖에서읽는다.md) · [ADR-0248](../../Decisions/ADR-0248-편집화면뷰포트변환은명시GraphicsLayer속성으로배치단계에서반영한다.md) · [ADR-0250](../../Decisions/ADR-0250-편집화면변환노드의여백은viewport를최소배율로나눈값으로배율과무관하게둔다.md) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:EditorScreen` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorContentLayers.kt:EditorContentLayers` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:SelectedElementContextMenuHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:TextContextMenuHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/ShapeLayer.kt:ShapeLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/ImageLayer.kt:ImageLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/ImagePlacementGhostLayer.kt:ImagePlacementGhostLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/ImagePlacementDimLayer.kt:ImagePlacementDimLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/InkPreviewLayer.kt:InkPreviewLayer` · `app/src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorElementRecompositionScopeGuardTest.kt` · `app/src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorViewportRecompositionScopeGuardTest.kt` |
| UI-INV10 | **이동 입력은 그 입력을 낸 destination 이 RESUMED 일 때만 실행한다.** Library 카드 선택 · 새 문서 · 라이선스 진입(앱 바 더보기 메뉴) · Editor 의 위로 이동(앱 바 · 불러오기 실패 대화상자 닫기 · 복구 거절) · 라이선스 화면의 위로 이동은 이동 가드 `rememberResumedOnly` 를 지난다. 이동이 시작되면 나가는 항목은 전환 동안 탭을 받는 채 합성돼 있지만 RESUMED 아래로 내려가고, 들어오는 항목은 진입 전환이 끝나야 RESUMED 가 되므로 같은 이동 입력의 연타는 첫 입력만 실행된다. 시간 상수를 쓰지 않는다. 사용자 입력이 아닌 단일 사건(상태 보유자의 생성 완료 이동 · 외부 열기 대기열 소비)은 가드를 지나지 않는다(§5.3) | `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/NavigationGuards.kt:rememberResumedOnly` · `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppNavHost.kt:AppNavHost` · `app/src/test/java/com/starpiece/docunote/presentation/compose/navigation/NavigationGuardsTest.kt` |
| UI-INV11 | **캡처한 외부 열기 intent 는 하나도 버리지 않고, 등재된 항목은 Library 위로 교체해 연다.** 캡처하는 즉시 가져오기를 앱 수명에서 시작하고, 같은 블록이 등재된 항목 id 를 앱 수명 대기열 끝에 넣는다. 내비게이션 호스트는 대기열 머리를 Library 위로 교체해 열고(결과 백 스택 `[library, editor(id)]`) 연 그 id 하나만 꺼낸다. 앱은 task 하나에서 외부 열기를 받는다(매니페스트 `singleTask`)(§6, [ADR-0242](../../Decisions/ADR-0242-외부열기성공은Library위로교체해Editor를연다.md) · [ADR-0245](../../Decisions/ADR-0245-외부열기를받는Activity는앱의단일task에둔다.md)) | `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:submitExternalOpen` · `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/ExternalOpenRequests.kt:ExternalOpenRequests` · `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/NavigationGuards.kt:openEditorReplacingStack` · `app/src/main/AndroidManifest.xml` |
| UI-INV12 | **사용자가 확인한 문서 연산은 앱 수명에서 끝까지 가고, 결과는 앱 수준 알림으로 뜬다.** Library 의 생성 · 이름 변경 · 삭제 · 가져오기 · 두 내보내기, 외부 열기 가져오기, Editor 의 PDF 내보내기는 앱 수명 실행기에서 돌아 연산을 시작한 화면이 사라져도 결과가 같다. 결과 알림은 실행기 블록 안에서 알림 포트로 내고, 알림 구현이 지금 보이는 화면 위에 Toast 로 띄운다. 취소는 실패로 알리지 않는다. 앱 프로세스가 끝나면(최근 앱 화면에서 task 를 지우는 등) 진행 중인 연산도 결과 알림 없이 함께 끝난다 — 막지 않는 한계다. Library 저장소의 본문 · 인덱스 쓰기는 원자 쓰기라 반쯤 쓴 라이브러리 파일이 남지 않지만, 내보내기 대상(사용자가 고른 외부 위치)은 실패 처분이 돌지 못해 빈 채 또는 일부만 쓰인 채 남을 수 있다([ADR-0241](../../Decisions/ADR-0241-사용자가확인한문서연산은앱수명에서완주하고결과는앱수준알림으로뜬다.md)) | `app/src/main/java/com/starpiece/docunote/application/operation/CompletingOperations.kt:CompletingOperations` · `app/src/main/java/com/starpiece/docunote/presentation/saf/SafDocumentTransfers.kt:SafDocumentTransfers` · `app/src/main/java/com/starpiece/docunote/application/library/LibraryViewModel.kt:LibraryViewModel` · `app/src/main/java/com/starpiece/docunote/presentation/notice/ToastUserNotifier.kt:ToastUserNotifier` |

**프레임 단위 상태의 구독 위치 — 현행.** 규칙은 UI-INV9 이고, 형태와 측정은 §3.1 이다. 잉크 미리보기 레이어는 라이브 획 · 지우개 커서를 레이어 안에서 구독한다. 루트는 IME 세션 계기로 라이브 획 · 지우개 커서가 아니라 획마다 한 번 바뀌는 놓음 · 소멸 횟수를 읽는다(§13.3). 선택 요소 · 도형 미리보기 · 배치 고스트 · 뷰포트 변환은 UI-INV9 의 형태로 읽는다. 텍스트 선택 범위(편집 명령의 결과 — 문서 상태)는 루트가 본문에서 구독한다 — 선택 확장이 프레임마다 명령을 내는 가장자리 자동 스크롤에서는 루트가 프레임마다 다시 구성된다(UI-INV9 의 대상 밖).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/InkPreviewLayer.kt:InkPreviewLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:EditorScreen` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas`

### 3.1 프레임 단위 상태의 구독 위치 [계약]

UI-INV9 의 형태다. 상위 Composable 이 프레임 단위 상태를 구독하면 그 본문 전체가 프레임마다 재구성되어, [Overview](../../Overview.md) §1.2 의 렌더 성능 목표(120Hz — 프레임 예산 8.3ms)를 잠식한다.

| 상태 | 상위가 구독하는 전이 값(파생 상태) | 원값을 읽는 곳(단계) |
|---|---|---|
| 선택 도형 · 이미지(조작 중 값) | 루트: 패널 스타일 · 도형 종류. 캔버스: 선택 id(owner 원점 · 합성 제외 목록의 키) | 도형 · 이미지 레이어(그리기), 선택 element 메뉴 host(메뉴가 열려 있을 때) |
| 도형 그리기 미리보기 | 콘텐츠 레이어: owner 페이지 id | 도형 레이어(그리기) |
| 이미지 배치 고스트 | 캔버스: 고스트 페이지 id | 배치 고스트 레이어(그리기) |
| 이미지 crop 모드 회전 핸들 끌기(grab 반높이 — 끌기를 시작하고 끝낼 때 바뀐다) | 없음 — 콘텐츠 레이어가 State 로 수집해 provider 로 넘긴다 | 이미지 레이어(그리기 — 회전 핸들 자리) |
| 펜 획 점 · 지우개 커서 | 루트: 놓음 · 소멸 횟수(§13.3) | 잉크 미리보기 레이어(레이어 안 구독) |
| 뷰포트 변환 | 캔버스: 가시 페이지 목록(같은 페이지 · 같은 원점이면 같은 인스턴스) · 현재 페이지 | inner Box(layout — 배치 단계에서 명시 변환 layer 에 쓴다), content origin 배치(layout), 배치 dim(그리기), 두 메뉴 host · 입력 레이어 · chrome 길이(provider) |

- 파생 상태는 원값을 한 번 수집한 같은 State 에서 만든다 — 같은 값을 두 번 수집하지 않아, 한 프레임 안에서 composition(전이 값)과 그리기(원값)가 같은 값을 본다. 선택 element 가 조작 중이면 레이어가 그리고 본문 Canvas 가 같은 id 를 합성에서 빼는 게이트(§14.3)도 이 순서로 같은 프레임 값을 본다
- 가시 페이지 목록은 파생 State 의 값을 composition 에서 한 번 읽어 지역 목록으로 둔다 — 그리기 람다가 목록 값을 캡처해야 콘텐츠 재기록 키(목록 정체성 — [ADR-0240](../../Decisions/ADR-0240-콘텐츠Canvas재기록은가시페이지집합과문서변경으로한정한다.md))가 유지된다
- 뷰포트 변환의 읽기 위치를 옮겨도 keystone 계약(가역 변환 · center-pivot · 노드 extent 예산 — [Renderer Spec](../renderer/docunote-renderer-spec.md) §6.1.1 · §8.6.2)은 그대로다. padded 고정 크기는 값형 `requiredSize` 와 같은 dp 경유 정수 px 이고, content origin 배치는 정수 px 여백을 그대로 넘긴 `placeRelative`(배치 layer 없음)다. 변환은 명시 GraphicsLayer 를 배치 단계에서 갱신해 레이아웃 변화 통지를 내지 않는다([ADR-0248](../../Decisions/ADR-0248-편집화면뷰포트변환은명시GraphicsLayer속성으로배치단계에서반영한다.md) · [ADR-0250](../../Decisions/ADR-0250-편집화면변환노드의여백은viewport를최소배율로나눈값으로배율과무관하게둔다.md))
- 측정: 네 재구성 스코프(루트 · 본문 `EditorScreenBody` · 콘텐츠 캔버스 · 콘텐츠 레이어)는 본문 맨 앞에 재구성 trace 구간을 남긴다 — 한 스코프의 구간은 그 안 하위 스코프의 재구성을 세지 않는다. 프레임 측정과 재구성 가드가 같은 구간을 센다([프레임 성능 측정](../../QA/프레임성능측정.md) §4)

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/common/tracing/TraceSectionNames.kt:COMPOSE_EDITOR_SCREEN` · `app/src/main/java/com/starpiece/docunote/domain/common/tracing/TraceSectionNames.kt:COMPOSE_EDITOR_SCREEN_CONTENT` · `app/src/main/java/com/starpiece/docunote/domain/common/tracing/TraceSectionNames.kt:COMPOSE_EDITOR_CANVAS` · `app/src/main/java/com/starpiece/docunote/domain/common/tracing/TraceSectionNames.kt:COMPOSE_EDITOR_CONTENT_LAYERS` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas`

---

## 4. 앱 진입점 [계약]

코드 대응(대표 앵커): `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:MainActivity` · `app/src/main/AndroidManifest.xml`

### 4.1 Activity 구성 [계약]

앱은 Activity 하나(`MainActivity`) 위에서 모든 화면을 Compose 로 합성한다. 매니페스트 선언은 다음과 같다.

| 속성 | 값 |
|---|---|
| exported | 참 — 런처와 다른 앱의 문서 열기 intent 를 받는다 |
| launchMode | singleTask — 앱의 task 하나에 인스턴스 하나, 외부 열기도 그 인스턴스가 onNewIntent 로 받는다(§6.2, [ADR-0245](../../Decisions/ADR-0245-외부열기를받는Activity는앱의단일task에둔다.md)) |
| screenOrientation | landscape |
| configChanges | orientation · screenSize · keyboard · keyboardHidden · navigation (§4.3) |
| intent 필터 | 런처(MAIN · LAUNCHER) 1종 + 문서 열기(VIEW) 2종(§6.1) |

onCreate 의 순서는 ① 창 decor 의 시스템 인셋 맞춤을 끈다(edge-to-edge — 인셋은 앱 콘텐츠가 처리한다) ② API 34 이하에서 상태 바 · 내비게이션 바 색을 고정 어두운 색(`status_bar_background`)으로 두고(API 35 이상은 edge-to-edge 강제로 창의 바 색 지정이 무효라 하지 않는다), 모든 버전에서 두 바의 밝은 모양을 끈다 — 이 설정은 테마의 명암 모드를 따르지 않는다 ③ 저장 상태가 없을 때만 시작 intent 에서 문서 열기를 캡처해 가져오기를 제출한다(§6.2) ④ 합성 루트를 세운다(§4.2). back 콜백은 등록하지 않는다(§4.4).

Activity 필드는 텍스트 클립보드 host 구현 객체(§4.5 — 생성 때 앱 전용 표현 코덱을 Koin 에서 조회해 넘긴다)와, 외부 열기 제출에 쓰는 앱 수명 실행기 · SAF 결선 컴포넌트 · 외부 열기 대기열의 Koin 지연 주입이다. Activity 수준 ViewModel 은 없다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:onCreate` · `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:setupSystemUI` · `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:textClipboardHost`

### 4.2 합성 루트 [계약]

setContent 가 세우는 최상위 사슬은 바깥에서 안으로 다음 순서다.

1. 텍스트 클립보드 host 제공 — `LocalTextClipboardHost` 에 Activity 의 구현을 provide 한다(§4.5). 사슬의 가장 바깥이므로 그 아래 모든 destination(편집 진입 호스트 포함)이 제공 의무를 충족한다(UI-INV6).
2. 테마 — `DocunoteTheme` 을 기본 인자로 부른다(§7).
3. 배경 — 화면을 채우는 Surface 가 테마의 background 색을 깐다.
4. 내비게이션 호스트 — `AppNavHost` 를 인자 없이 부른다. 외부 열기 대기열은 호스트가 Koin 에서 얻는다(§6.3).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:onCreate` · `app/src/main/java/com/starpiece/docunote/presentation/compose/theme/Theme.kt:DocunoteTheme` · `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppNavHost.kt:AppNavHost`

### 4.3 구성 변경과 재생성 [계약]

선언된 구성 축(회전 · 화면 크기 · 하드웨어 키보드 연결 · 키보드 숨김 · D-pad 클래스 키보드가 바꾸는 navigation)은 Activity 가 자체 처리해 재생성하지 않는다([ADR-0055](../../Decisions/ADR-0055-Activity구성변경처리정책과잔여재생성경로보장범위.md) · [ADR-0104](../../Decisions/ADR-0104-Dpad클래스키보드navigation축자체처리와관측축선언경계적용.md)). 그 밖의 축(시스템 글꼴 크기 · 언어 · 야간 모드 · density 등)이 바뀌면 Activity 가 재생성된다 — 야간 모드 전환도 이 경로이며, 재생성된 합성이 새 모드의 색 체계를 고른다(§7.1).

재생성에서 보장되는 것과 리셋되는 것은 UI-INV5 다. 앱 셸은 재생성으로 잃는 상태가 없다 — 외부 열기 대기열은 앱 수명이다. 재생성된 onCreate 는 저장 상태가 있으므로 시작 intent 를 다시 캡처하지 않는다 — 같은 문서가 두 번 Import 되지 않는다. 편집 세션이 재생성을 넘는 방식(같은 ViewModel 의 재설치 무시와 새 스코프 엔진 산출의 채택)은 §9 다.

코드 대응: `app/src/main/AndroidManifest.xml` · `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:onCreate` · `app/src/test/java/com/starpiece/docunote/presentation/view/MainActivityConfigChangesGuardTest.kt`

### 4.4 back 처리 [계약]

back 은 활성 콜백 중 가장 나중에 등록된 것이 받는다. Activity 는 back 콜백을 등록하지 않고, 합성 쪽 처리기는 합성 시점에 등록된다 — 처리기 사이의 우선순위는 등록 순서에 의존한다. 툴바 표면의 처리기는 Editor 화면 본문보다 나중에 합성되는 툴바 패널 안에서 등록되므로 배치 취소 · 메뉴 닫기 처리기보다 먼저 받는다.

색상 팔레트 모달 창이 떠 있으면 back 은 이 표의 처리기보다 그 창이 먼저 받는다 — focus 를 갖는 대화상자 창이 자신의 back 디스패처에 콜백을 두며, 창 안 색상 코드 칸의 소프트 키보드가 떠 있으면 IME 콜백이 그 뒤에 등록되어 먼저 받는다. 그래서 첫 back 은 키보드만 내리고, 다음 back 이 창을 닫으며(선택은 닫힘의 양보 해제가 접는다), 그 뒤의 back 이 아래 표로 온다([Editor Spec](../editor/docunote-editor-spec.md) §18.9 · §24.5 back 행). 수식 편집 패널 창도 같은 창 골격이라 같다 — 첫 back 은 소스 칸의 키보드만 내리고 다음 back 이 패널을 닫는다(§18.4). 창이 스포이드 카드를 띄운 동안 창이 받은 back 은 창을 닫지 않고 색상 팔레트 팝업으로 한 단계 돌아가며(Esc 도 같다), 그 다음 back 이 창을 닫는다([Editor Spec](../editor/docunote-editor-spec.md) §18.9 스포이드 카드).

| 순위 | 처리기 | 활성 조건 | 동작 |
|---|---|---|---|
| 1 | 툴바 표면의 열림 처리기 — 드롭다운(글자 크기 · 용지 · 여백 — Material 드롭다운 골격이 열림 동안 처리기를 등록한다) | 그 표면이 열려 있을 때 | 그 표면 닫기 |
| 2 | Editor 화면의 배치 취소 처리기 | 이미지 배치 모드(대기 이미지 있음)일 때 | 배치 취소 — 편집 화면에 머문다([Image Spec](../image/docunote-image-spec.md) §12.3). 메뉴 닫기 처리기보다 나중에 등록되어 먼저 받는다 — 배치 모드 진입이 element 선택을 해제하고 텍스트 선택을 접어 두 신호가 함께 서는 일은 없다 |
| 3 | Editor 화면의 메뉴 닫기 처리기 | element 컨텍스트 메뉴 신호 또는 텍스트 메뉴 신호가 있을 때 | 메뉴 닫기 · 선택 접기([Editor Spec](../editor/docunote-editor-spec.md) §24.5 back 행) |
| 4 | 내비게이션 호스트의 back 처리 | 백 스택에 이전 항목이 있을 때 | 현재 destination pop |
| 5 | (활성 처리기 없음) | — | 플랫폼 기본 처분 — 아래 |

Library 루트(백 스택 항목 1개)에서 back 을 누르면 활성 처리기가 없어 플랫폼 기본 처분을 따른다([ADR-0243](../../Decisions/ADR-0243-Library루트back은플랫폼기본처분을따른다.md)). 런처에서 시작한 task 면 task 를 뒤로 보내고 Activity 를 유지한다 — 다시 들어오면 화면 상태 · 진행 중인 작업이 그대로다. 외부 열기로 시작한 task(앱 task 가 없을 때의 첫 외부 열기 — §6.2)면 Activity 를 끝낸다. 판정 규칙은 플랫폼 버전에 따라 다르다(현행 AOSP 는 홈에서 띄운 런처 intent 의 task 만 뒤로 보낸다).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:MainActivity` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:EditorScreen` · `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppNavHost.kt:AppNavHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/PaletteModalWindow.kt:PaletteModalWindow` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/HomeTab.kt:FontSizeDropdown` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt:PageSizeDropdown` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt:MarginPresetDropdown`

### 4.5 텍스트 클립보드 host [계약]

Editor 화면의 클립보드 동작(잘라내기 · 복사 · 붙여넣기 · 삭제 · 붙여넣기 가능 여부)의 구현은 `SystemTextClipboardHost` 다 — `TextClipboardHost` 다섯 메서드를 직접 구현한다. Activity 는 그 인스턴스를 앱 전용 표현 코덱 포트(`FlowFragmentCodec` — 구현은 [Storage Spec](../storage/docunote-storage-spec.md))와 함께 만들어 합성 루트에서 provide 하고(§4.2), 편집 진입 호스트는 `LocalTextClipboardHost` 를 읽어 결선한다 — 편집 화면은 Activity 타입도 구현 클래스도 알지 않는다([ADR-0074](../../Decisions/ADR-0074-텍스트클립보드host결선의CompositionLocalseam채택.md)).

- 동작의 의미(선택 조각 추출 · 수식이 있으면 클립 설명 extras 의 앱 전용 표현 · 잘라내기의 쓰기 성공 뒤 삭제 · 붙여넣기의 표현 판별과 선택 대체 · 붙여넣기 활성 술어의 MIME 판정)는 [Editor Spec](../editor/docunote-editor-spec.md) §24.4 · §37 · §4.1.4 · §4.2.4 가 규정한다. 구현은 그 의미대로 편집 ViewModel 에 `DeleteSelection` · `InsertText` 를 dispatch 하거나 흐름 조각 붙여넣기 준비 `pasteFragment` 를 부른다(UI-INV1 — 준비가 끝난 적용은 편집 화면 수집이 맡는다, §12.2).
- 붙여넣기는 시스템 클립보드 첫 항목의 텍스트를 `normalizeClipboardLineBreaks` 로 정규화하고, 같은 클립 객체의 설명 extras 표현은 해독한 조각의 평문을 같은 정규화로 맞춰 항목 평문과 대조한다(§8 · [ADR-0293](../../Decisions/ADR-0293-수식이섞인선택의앱전용표현은클립설명의extras에싣는다.md)).
- 잘라내기 · 복사의 확인 Toast 는 Android 13 미만에서만 띄운다 — Android 13 이상은 시스템이 복사 확인 UI 를 표시한다.
- 같은 인스턴스가 element 클립 표지 포트(`ElementClipMarker` — application 포트, 쓰기 · 최신 표지 읽기)도 구현한다 — 시스템 클립보드 접근은 이 한 클래스다. Activity 는 그 인스턴스를 `LocalElementClipMarker` 로도 provide 하고(기본값은 미제공 즉시 실패), 편집 진입 호스트가 읽어 Editor 화면 인자로 내린다. 표지 클립(빈 평문 + 클립 설명 extras 의 표지)은 텍스트 붙여넣기 술어가 비활성으로 처분한다([Editor Spec](../editor/docunote-editor-spec.md) §38.5 · [ADR-0301](../../Decisions/ADR-0301-element클립보드는앱안문서간이고시스템클립보드표지로최신클립을가른다.md)).
- 클립보드 쓰기는 구현 안의 교체 가능한 쓰기 seam(`clipboardWriter` — 평문 · 표현 두 인자)을 거친다 — 테스트가 쓰기 실패를 주입하기 위한 seam 이다([ADR-0051](../../Decisions/ADR-0051-테스트가요구하는프로덕션seam허용원칙.md)). 표현을 실은 쓰기가 실패하면 평문만으로 한 번 더 쓴다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:textClipboardHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SystemTextClipboardHost.kt:SystemTextClipboardHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SystemTextClipboardHost.kt:cut` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SystemTextClipboardHost.kt:paste` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SystemTextClipboardHost.kt:canPaste` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SystemTextClipboardHost.kt:clipboardWriter` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/TextClipboardHost.kt:TextClipboardHost`

---

## 5. 라우트와 백 스택 [계약]

코드 대응(대표 앵커): `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppRoutes.kt:AppRoutes` · `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppNavHost.kt:AppNavHost`

### 5.1 라우트 [계약]

| 라우트 | 인자 | 화면 | 행동 계약 |
|---|---|---|---|
| `library` (시작 destination) | — | Library 화면 | [Library Spec](../library/docunote-library-spec.md) §11 |
| `editor/{itemId}` | `itemId` — 문자열, Library 항목 id | 편집 진입 호스트(§9) | [Editor Spec](../editor/docunote-editor-spec.md) 의 화면 계약 절 + 본 문서 Editor 화면 부 |
| `licenses` | — | 오픈소스 라이선스 화면 | 본 문서 §5.4 |

`itemId` 는 언제나 존재하는 Library 항목의 id 이고 센티널 값을 쓰지 않는다 — 새 문서는 Library 저장소가 항목을 만든 뒤, 외부 열기는 Import 가 항목을 등재한 뒤에 그 id 로 이동한다(두 경로 모두 저장소가 UUID 를 발급한다). Editor 라우트 문자열은 빌더 `AppRoutes.editor(itemId)` 로만 만든다. 인자가 없으면 destination 이 즉시 실패한다. destination 에는 전환 애니메이션을 지정하지 않아 Compose Navigation 의 기본 전환이 적용된다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppRoutes.kt:EDITOR_PATTERN` · `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppRoutes.kt:LICENSES` · `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppRoutes.kt:editor` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/LibraryScreen.kt:LibraryScreen`

### 5.2 이동 규칙 [계약]

| 계기 | 동작 | 결과 백 스택 |
|---|---|---|
| Library 카드 선택 | `editor/{id}` push — 이동 가드를 지난다(§5.3). 새 문서를 만드는 중이면 받지 않는다 | `[library, editor(id)]` |
| Library 새 문서 | 상태 보유자가 항목 생성을 마치면 그 사건으로 `editor/{새 id}` push — 생성 완료 이동은 가드를 지나지 않는다 | `[library, editor(새 id)]` |
| Library 앱 바 더보기 → "오픈소스 라이선스" | `licenses` push — 이동 가드를 지난다(§5.3). 새 문서를 만드는 중이면 받지 않는다([Library Spec](../library/docunote-library-spec.md) §11.4) | `[library, licenses]` |
| 외부 열기 성공 | Library 까지 pop 한 뒤 `editor/{새 id}` push(§6.3, [ADR-0242](../../Decisions/ADR-0242-외부열기성공은Library위로교체해Editor를연다.md)) | 언제나 `[library, editor(새 id)]` — 보던 Editor 나 라이선스 화면은 백 스택에서 빠지고, Editor 의 편집은 화면 이탈 저장이 반영한다 |
| Editor 의 위로 이동 | 현재 항목 pop — 이동 가드를 지난다 | 직전 항목 |
| 라이선스 화면의 위로 이동 | 현재 항목 pop — 이동 가드를 지난다 | `[library]` |
| 시스템 back | §4.4 | — |

Editor 의 편집 ViewModel 은 그 백 스택 항목이 보유한다 — pop 되기 전까지 항목마다 문서 · Undo 이력 등 편집 세션 상태가 살아 있다(§9). 외부 열기는 Library 위로 교체하므로 Editor 항목이 쌓이지 않는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppNavHost.kt:AppNavHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/NavigationGuards.kt:openEditorReplacingStack` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorContent`

### 5.3 재진입 가드 [계약]

사용자 입력으로 일어나는 이동은 그 입력을 낸 destination 이 RESUMED 일 때만 실행한다(UI-INV10). 이동 가드 `rememberResumedOnly` 는 그 composition 의 수명주기 소유자(NavHost 안에서는 백 스택 항목)를 읽어, 람다를 부를 때 RESUMED 이상이면 이동을 실행하고 아니면 버린다.

- 이동이 시작되면 나가는 항목은 기본 전환(약 700ms 의 fade) 동안 합성된 채 탭을 받지만 수명주기는 RESUMED 아래로 내려간다. 들어오는 항목은 진입 전환이 끝나야 RESUMED 가 된다. 그래서 카드 · 새 문서 · 라이선스 진입 · 위로 이동을 연타해도 첫 입력만 실행된다 — 같은 화면이 두 번 쌓이거나 시작 destination 까지 꺼내지 않는다.
- 가드를 지나는 자리: Library 카드 선택, 새 문서 버튼, Library 앱 바 더보기 메뉴의 라이선스 진입, Editor 의 `onNavigateUp` 한 파라미터(앱 바 위로 이동 · 불러오기 실패 대화상자 닫기 · 복구 거절이 모두 이것을 부른다), 라이선스 화면의 `onNavigateUp`(앱 바 뒤로가기).
- 새 문서는 두 창을 따로 막는다 — 생성 진행 중의 연타는 상태 보유자의 생성 진행 중 상태가([Library Spec](../library/docunote-library-spec.md) §11.4), 생성이 끝나 이동이 시작된 뒤의 연타는 이 가드가 막는다.
- 라이선스 진입은 생성 진행 중에는 받지 않는다([Library Spec](../library/docunote-library-spec.md) §11.4) — 생성 완료 이동이 라이선스 화면 위에 Editor 를 쌓지 않게. 라이선스 진입 이동이 먼저 시작된 뒤의 새 문서 탭은 이 가드가 버린다.
- 가드를 지나지 않는 이동: 상태 보유자의 생성 완료 사건, 외부 열기 대기열 소비. 사용자 입력이 아닌 단일 사건이라 연타가 없고, 가드를 지나면 사건이 수명주기가 내려간 순간에 와서 버려진다.
- Editor 항목은 진입 전환이 끝나기 전에는 RESUMED 가 아니므로, 진입 직후 그 사이의 위로 이동 입력은 버려진다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/NavigationGuards.kt:rememberResumedOnly` · `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppNavHost.kt:AppNavHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/LibraryScreen.kt:LibraryScreen` · `app/src/test/java/com/starpiece/docunote/presentation/compose/navigation/NavigationGuardsTest.kt`

### 5.4 오픈소스 라이선스 화면 [계약]

`licenses` destination 의 행동 계약이다. 이 화면은 기능 모듈 없이 앱 셸에 속하므로 행동 계약도 본 문서가 소유한다(§1.2). 고지의 정본과 범위는 [ADR-0275](../../Decisions/ADR-0275-번들서드파티고지의정본은APK자산LICENSEtxt하나이고앱화면은그전문을보인다.md)다.

- **진입** — Library 앱 바 맨 오른쪽 더보기 메뉴의 항목 "오픈소스 라이선스"([Library Spec](../library/docunote-library-spec.md) §11.1 · §11.4). 이동 규칙은 §5.2 · §5.3.
- **앱 바** — 제목 "오픈소스 라이선스", 왼쪽 뒤로가기 아이콘(설명 "뒤로가기") — 누르면 `onNavigateUp`(이동 가드를 지난 pop). 시스템 back 은 내비게이션 호스트의 pop 이다(§4.4 4순위).
- **본문 원천** — 앱 자산 `LICENSE.txt` 하나(번들 서드파티 고지의 정본 — 폰트 · 아이콘 · 런타임 라이브러리의 저작권 고지와 라이선스 전문). 화면은 고지 문면을 코드에 갖지 않는다. 자산 경로는 상수 `LicenseNotice.ASSET_PATH` 하나다.
- **읽기** — 화면이 합성될 때 자산을 메인이 아닌 스레드(IO)에서 UTF-8 로 읽고, 결과를 메인에서 상태에 반영한다(UI-INV7). 상태는 읽는 중 · 읽음 · 실패 셋이며 화면 수명이다(destination 이 pop 되면 버려지고 다시 들어오면 다시 읽는다).
- **표시** — 읽는 중: 가운데 진행 표시. 읽음: 전문을 세로 스크롤로(좌우 24 dp · 위아래 16 dp 여백, 텍스트 선택 · 복사 가능). 글꼴은 chrome 타이포그래피 `bodyMedium` 이다(§7.2 — 고정폭을 조립하지 않는다). 실패: 가운데 "라이선스 정보를 불러오지 못했습니다". 자산을 열거나 읽는 입출력 실패만 실패로 바꾸고 취소는 전파한다.
- **스크롤 위치** — 화면 수명이라 다시 들어오면 맨 위에서 시작한다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/licenses/OpenSourceLicensesScreen.kt:OpenSourceLicensesScreen` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/licenses/OpenSourceLicensesScreen.kt:OpenSourceLicensesContent` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/licenses/LicenseNotice.kt:LicenseNotice` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/licenses/LicenseNotice.kt:LicenseNoticeState` · `app/src/test/java/com/starpiece/docunote/presentation/compose/screens/licenses/OpenSourceLicensesScreenTest.kt` · `app/src/test/java/com/starpiece/docunote/presentation/compose/navigation/AppNavHostLicensesRouteTest.kt`

---

## 6. 외부 열기 (ACTION_VIEW) [계약]

코드 대응(대표 앵커): `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:extractViewIntent` · `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppNavHost.kt:AppNavHost`

### 6.1 intent 필터 [계약]

| 필터 | action · category | data |
|---|---|---|
| vendor MIME | VIEW · DEFAULT · BROWSABLE | MIME `application/vnd.docunote.document+zip`, scheme `content` · `file` |
| 확장자 (vendor MIME 을 모르는 보내는 쪽 대비) | VIEW · DEFAULT · BROWSABLE | MIME 전체, scheme `content` · `file`, host 전체, 경로가 `.dnote` 로 끝나는 path 패턴 3종 |

필터는 선택 게이트이지 형식 판정이 아니다 — 필터를 통과해 들어온 파일이 `.dnote` 인지는 Import 의 스테이징 앞부분 판정 · ZIP 검사 게이트 · 열기 · 본문 선검증이 판정한다([Overview](../../Overview.md) §5.2 import 판정 권위 행 · [ADR-0040](../../Decisions/ADR-0040-Import필터하이브리드정책.md)).

코드 대응: `app/src/main/AndroidManifest.xml`

### 6.2 캡처 [계약]

캡처 조건은 action 이 VIEW 이고 data 가 있는 것 둘뿐이며, 형식 검사는 하지 않는다. 캡처하는 즉시 가져오기를 제출한다(§6.3).

- **새로 시작(cold)**: onCreate 에서 저장 상태가 없을 때만 시작 intent 를 캡처한다 — 재생성된 onCreate 는 같은 intent 를 다시 캡처하지 않는다(§4.3). 앱 task 가 없을 때의 첫 외부 열기는 그 intent 로 앱 task 를 새로 만든다.
- **기존 인스턴스(warm)**: 매니페스트가 `singleTask` 라 앱 task 의 인스턴스가 onNewIntent 로 새 intent 를 받는다 — 보내는 앱이 새 task 플래그 없이 보내도 보내는 앱의 task 에 두 번째 인스턴스를 만들지 않는다([ADR-0245](../../Decisions/ADR-0245-외부열기를받는Activity는앱의단일task에둔다.md)). Activity 의 현재 intent 를 교체한 뒤 캡처한다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:extractViewIntent` · `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:onCreate` · `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:onNewIntent` · `app/src/main/AndroidManifest.xml`

### 6.3 소비 — Import 와 이동 [계약]

캡처한 intent 마다 Activity 의 제출(`submitExternalOpen`)이 앱 수명 실행기에 블록 하나를 띄워 SAF 결선 컴포넌트의 외부 열기 가져오기(`importForOpen`)를 부른다(UI-INV12). 블록은 Activity 가 사라져도 끝까지 간다.

1. IO 에서 문서 선택기 메타데이터의 표시명을 조회한다. 조회 실패 · 빈 값이면 표시명 없음으로 넘기고 — 이 경우 Import 는 문서 안의 표시명을, 그것도 비었으면 기본 표시명을 쓴다([Library Spec](../library/docunote-library-spec.md) §7.2) — 끝의 `.dnote` 는 뗀다.
2. IO 에서 입력 스트림을 열고(열 수 없으면 I/O 실패) Library 저장소의 `importFromStream` 에 넘긴다. 스트림을 닫는 책임은 결선 컴포넌트에 있다.
3. 성공하면 같은 블록이 등재된 항목 id 를 외부 열기 대기열(`ExternalOpenRequests`, 앱 수명) 끝에 넣는다.
4. 실패하면 `importFailureMessage` 문면(§8)을 앱 수준 알림으로 띄운다. 취소는 실패로 다루지 않는다.

내비게이션 호스트는 대기열을 수명주기 인지 방식(STARTED 이상에서만, 수집 문맥은 메인)으로 관찰한다. 대기열 머리가 있으면 그 항목을 Library 위로 교체해 열고(§5.2) 연 그 id 하나만 꺼낸다 — 이동과 꺼냄 사이에 중단점이 없어 연 id 를 잃거나 두 번 열지 않는다. 이 효과는 NavHost 바깥(합성 루트)이라 destination 이동으로 취소되지 않는다. 화면이 STARTED 아래일 때 끝난 가져오기의 id 는 대기열에 남았다가 다시 보일 때 열리고, Activity 가 없을 때 끝난 것은 다음에 앱을 열 때 열린다. 대기열은 프로세스 메모리에 있다 — 프로세스가 끝나면 남은 id 는 사라지고, 끝나지 않은 가져오기는 대기열에 들어가지 않는다. 프로세스가 라이브러리 파일 쓰기를 마치기 전에 끝났으면 항목도 없고(원자 쓰기), 마친 뒤에 끝났으면 항목은 남는다 — 인덱스 저장 전이었으면 다음 로드가 그 파일을 항목으로 올린다([Library Spec](../library/docunote-library-spec.md) §5.4 orphan 흡수). 어느 경우든 그 문서는 저절로 열리지 않는다(UI-INV12).

표시명 조회는 Library 가져오기와 같은 Import 표시명 함수(`dnoteImportDisplayName` — 문서 선택기 표시 이름에서 끝의 `.dnote` 를 떼는 순수 함수, §8)를 쓴다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:submitExternalOpen` · `app/src/main/java/com/starpiece/docunote/presentation/saf/SafDocumentTransfers.kt:importForOpen` · `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/ExternalOpenRequests.kt:ExternalOpenRequests` · `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/AppNavHost.kt:AppNavHost` · `app/src/main/java/com/starpiece/docunote/presentation/saf/DnoteImportDisplayName.kt:dnoteImportDisplayName` · `app/src/main/java/com/starpiece/docunote/domain/library/repository/LibraryRepository.kt:importFromStream`

### 6.4 겹쳐 도착한 intent [계약]

캡처한 intent 는 하나도 버리지 않는다(UI-INV11). 각 intent 의 가져오기가 독립해 앱 수명에서 끝까지 가고, 등재는 저장소 잠금으로 직렬화된다. 끝난 순서대로 대기열에 들어가 차례로 열리므로 마지막에 끝난 문서가 화면에 남고, 앞의 문서들은 Library 에 등재된 채 남는다. Activity 가 STOPPED 인 동안 온 intent 도 캡처 즉시 제출되므로 대체되지 않는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:onNewIntent` · `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/ExternalOpenRequests.kt:consumed` · `app/src/test/java/com/starpiece/docunote/presentation/saf/SafDocumentTransfersTest.kt`

---

## 7. 테마 [계약]

코드 대응(대표 앵커): `app/src/main/java/com/starpiece/docunote/presentation/compose/theme/Theme.kt:DocunoteTheme`

### 7.1 색 체계와 모양 [계약]

`DocunoteTheme` 의 인자는 명암 모드(기본값 — 시스템 야간 모드 여부)와 동적 색 사용 여부(기본값 — 사용 안 함)다. 동적 색을 쓰면 시스템 동적 색 체계를, 아니면 앱 정의 색 체계(`LightColorScheme` · `DarkColorScheme`)를 명암 모드에 따라 고른다. 합성 루트는 기본 인자로 부르므로 앱은 시스템 야간 모드를 따르고 동적 색은 쓰지 않는다.

두 앱 정의 색 체계는 Material 색 역할 전부를 명시 값으로 채운다 — 라이브러리 기본 팔레트로 떨어지는 역할이 없다. 모양은 `DocunoteShapes`(모서리 반경 2 · 4 · 8 · 20 · 32 dp) 이다. 상태 · 내비게이션 바 색은 테마가 아니라 Activity 가 고정한다(§4.1).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/theme/Color.kt:LightColorScheme` · `app/src/main/java/com/starpiece/docunote/presentation/compose/theme/Color.kt:DarkColorScheme` · `app/src/main/java/com/starpiece/docunote/presentation/compose/theme/Shape.kt:DocunoteShapes` · `app/src/test/java/com/starpiece/docunote/presentation/compose/theme/ColorShapeAuthoringGuardTest.kt`

### 7.2 chrome 타이포그래피 [계약]

앱 UI 표면의 텍스트(chrome)는 단일 SANS 패밀리를 쓴다 — 앱 내장 Noto Sans KR 의 Regular(400) · Bold(700) 이며, 자산 경로는 콘텐츠 폰트 해석기의 상수를 그대로 쓴다(폰트 자산 단일 소스 — [Renderer Spec](../renderer/docunote-renderer-spec.md) §9.2). 패밀리는 자산 관리자가 필요해 합성 안에서 조립하고, 타이포그래피 템플릿 `DocunoteTypography` 의 15 스타일에 크기 · 줄 높이 · 자간 · 굵기는 그대로 둔 채 패밀리만 주입한다.

chrome 은 SERIF · MONOSPACE 를 조립하지 않는다. 문서 본문의 폰트와 측정은 콘텐츠 폰트 해석기가 전담하므로 chrome 타이포그래피는 문서 레이아웃에 관여하지 않는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/theme/Theme.kt:rememberDocunoteTypography` · `app/src/main/java/com/starpiece/docunote/presentation/compose/theme/DocunoteFontFamily.kt:buildDocunoteSansFontFamily` · `app/src/main/java/com/starpiece/docunote/presentation/compose/theme/Typography.kt:buildDocunoteTypography` · `app/src/main/java/com/starpiece/docunote/presentation/compose/theme/Typography.kt:DocunoteTypography`

### 7.3 텍스트 선택 색 토큰 [계약]

텍스트 선택 하이라이트와 선택 핸들의 색은 `TextSelectionColors` 하나에서 나온다 — 하이라이트는 테마 primary 를 alpha 0.35 로, 핸들은 불투명 primary 로 쓴다. 두 소비 레이어(선택 하이라이트 · 선택 핸들)는 primary 나 alpha 값을 직접 인라인하지 않는다. 하이라이트 렌더의 계약은 [Editor Spec](../editor/docunote-editor-spec.md) §24.3 이다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/theme/TextSelectionColors.kt:TextSelectionColors`

### 7.4 화면 dim 단계 [계약]

편집 화면 위에 띄우는 강조용 dim 은 정의 하나다([ADR-0278](../../Decisions/ADR-0278-화면dim은테마scrim에두단계농도를씌운정의하나와구멍뚫기그리기하나로둔다.md)) — 색은 테마 `scrim`, 농도는 두 단계 `DimLevel` 이다. 소비자는 `dimColor(DimLevel.…)` 로 색을 얻고, 구멍을 뚫는 그리기는 `DimOverlay`(바깥 도형을 칠하되 구멍들을 EvenOdd 로 뺀다 — 구멍끼리 겹치지 않게 넘긴다) 하나로 한다. 소비자는 농도 리터럴 · `scrim.copy(alpha …)` 를 따로 두지 않는다. dim 은 화면에서만 그리는 표시 효과다 — 문서 렌더(PDF · 썸네일)에는 들지 않는다.

| 단계 | 농도 | 소비자 |
|---|---|---|
| 1단계 `LIGHT` | 0.2 | 색상 팔레트 모달 창의 창 밖(카드 둘) · 수식 편집 패널 창의 창 밖 · 스포이드 카드의 고를 영역 밖 · 이미지 배치 모드의 페이지 바깥 · crop 미리보기의 source rect 안 crop rect 밖 |
| 2단계 `STRONG` | 0.5 | crop 미리보기의 source rect 밖 |

행동 계약(언제 · 어디를 덮는가)은 각 소비자의 Spec 이 소유한다 — 색상 팔레트 · 스포이드 [Editor Spec](../editor/docunote-editor-spec.md) §18.9, 수식 편집 패널 [Editor Spec](../editor/docunote-editor-spec.md) §35.7, 배치 [Image Spec](../image/docunote-image-spec.md) §12.4, crop 미리보기 [Image Spec](../image/docunote-image-spec.md) §5.1. 플랫폼 대화상자가 스스로 거는 창 dim 은 앱이 그리는 dim 이 아니라 대상이 아니다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/theme/Dim.kt:DimLevel` · `app/src/main/java/com/starpiece/docunote/presentation/compose/theme/Dim.kt:dimColor` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/util/DimOverlay.kt:DimOverlay` · `app/src/test/java/com/starpiece/docunote/presentation/compose/theme/DimDefinitionGateTest.kt`

---

## 8. 표시 서식 유틸 [계약]

화면 표시 · 파일명 제안 · 알림 문면을 만드는 순수 함수들이다. 도메인 정책이 아니라 표시 규칙이므로 이 모듈에 둔다.

| 함수 | 규칙 | 소비처 |
|---|---|---|
| `formatFileSize(bytes)` | 1024 기반 자동 단위 — 1 KB 미만은 정수 B, 1 MB 미만은 소수 1자리 KB, 1 GB 미만은 소수 2자리 MB, 그 이상은 소수 2자리 GB. 소수 구분자는 기기 지역과 무관하게 `.` 이다. 입력이 없으면(null) 빈 문자열 | Library 카드의 크기 표기 |
| `sanitizeForFileName(name)` | 파일명 금지 문자(슬래시 · 역슬래시 · 콜론 · 별표 · 물음표 · 큰따옴표 · 부등호 두 종 · 세로 막대 · NUL)를 `_` 로 바꾸고 앞뒤 공백을 떼며, 결과가 비면 `untitled`. 확장자는 붙이지 않는다 — 호출처가 붙인다 | 문서 선택기의 저장 제안 파일명 — Library 의 `.dnote` · PDF 내보내기, Editor 의 PDF 내보내기 |
| `importFailureMessage(cause)` | Import 실패 원인을 다섯 문면으로 분류한다(아래). 모든 문면은 "Import 실패: " 로 시작한다 | 결과 알림 구현의 가져오기 실패 문면 — Library 가져오기 · 외부 열기(§6.3) |
| `normalizeClipboardLineBreaks(text)` | `\r\n` 을 먼저 `\n` 으로, 남은 단독 `\r` 을 `\n` 으로 바꾼다 — 순서가 바뀌면 `\r\n` 이 두 번 바뀐다 | 클립보드 붙여넣기(§4.5) |
| `exportResultNotice(completedMessage, suggestedName, actualName)` | 내보내기 성공 알림. 제안 파일명을 마지막 `.` 에서 이름부와 `.확장자`(없으면 빈 값)로 나눠, 실제 저장 이름이 정확히 `이름부 (n).확장자`(n 은 앞자리 0 없는 1 이상의 정수, 이름부 · 확장자는 문자 그대로)면 "같은 이름의 파일이 있어 '{실제 이름}'(으)로 저장했습니다" 충돌 안내, 아니면 완료 문면이다. 실제 이름이 없거나(조회 실패) 제안 파일명과 같거나 꼴이 다르면(사용자가 저장 화면에서 이름을 바꾼 경우 포함) 완료 문면 — 문서 제공자가 같은 이름의 파일이 있을 때 붙이는 `" (n)"` 꼴만 충돌로 본다 | 결과 알림 구현의 내보내기 완료 문면 — Library 의 `.dnote` · PDF 내보내기, Editor 의 PDF 내보내기(§9.5) |

**Import 실패 문면 분류**

| 분류 | 원인 | 문면의 뜻 |
|---|---|---|
| 형식 거부 | `InvalidDnoteFormatException` (스테이징 앞부분 판정 · magic 판정 거부) | `.dnote` 파일이 아니라 가져올 수 없다 |
| 손상 · 비호환 | `CorruptedContainerException` · `DeserializationException` · `InvalidDocumentException` · `UnsupportedFormatVersionException` · `SerializationException` | 손상되었거나 호환되지 않는 `.dnote` 파일이다 |
| 너무 큼 | `InputTooLargeException`(Import 검사 게이트의 기술 상한 초과), 그리고 메모리 부족 오류(OutOfMemoryError — 진입점이 `Throwable` 을 잡으므로 여기로 온다) | 파일이 너무 커서 가져올 수 없다 |
| 저장 공간 부족 | `InsufficientStorageException`(스테이징 복사 · 본문 읽기 · 등재 쓰기) | 저장 공간이 부족하다 — 공간을 확보한 뒤 다시 시도하라 |
| 비형식 실패 | 도메인 파일 없음 · I/O 예외, 그리고 `DocumentException` 계열 밖의 모든 예외(스트림 열기 실패 · 권한 예외 등 — 메모리 부족 제외) | 파일을 열 수 없다 — 기기에 내려받은 뒤 다시 시도하라 |

`DocumentException` 하위 타입의 분류는 전 하위 타입을 열거하는 분기로 쓰여 있어, 하위 타입이 새로 생기면 분류 누락이 컴파일 오류로 드러난다.

**SAF 문서 도우미** — 같은 패키지에 있지만 순수 함수가 아니다. 문서 제공자에 질의해 제공자 IPC 를 하므로 호출처가 스레드를 고른다 — 현행 호출처는 SAF 결선 컴포넌트의 제공자 호출 경계(`AndroidSafDocumentResolver`)뿐이고, 결선 컴포넌트가 IO 에서 부른다.

| 함수 | 규칙 | 소비처 |
|---|---|---|
| `queryDisplayName(resolver, uri)` | 선택기 결과 · 외부 열기 문서의 표시 이름을 확장자를 포함해 돌려준다. 조회 결과 · 행 · 컬럼 · 값이 없거나 비면(공백뿐 포함) `null`, 조회 예외는 흡수해 `null` 이다 | 가져오기 표시명(Library 가져오기 · 외부 열기 — Import 표시명 함수 `dnoteImportDisplayName` 이 끝의 `.dnote` 를 뗀다, 표시명 규칙은 [Library Spec](../library/docunote-library-spec.md) §11.4, 외부 열기는 §6.3), 세 내보내기의 결과 문서 이름 |
| `querySize(resolver, uri)` | 문서 크기를 바이트로 돌려준다. 조회 결과 · 행 · 컬럼 · 값이 없으면 `null`, 조회 예외는 흡수해 `null` 이다 | 잘라 내기 모드 대체 판정(아래) · 실패한 내보내기의 대상 처분(아래) |
| `openExportOutputStream(resolver, uri)` | 내보내기 출력 대상을 잘라 내기 모드 `"wt"` 로 연다. 제공자가 그 모드를 받지 않으면(파일 없음 · 인자 · 미지원 예외) 대상 크기를 조회해 정확히 0 바이트일 때만 `"w"` 로 다시 열고, 크기를 모르거나 0 이 아니면 원래 예외를 다시 던진다. 그 밖의 예외는 전파한다. 모드 `"w"` 의 잘라 내기는 제공자 재량이라(로컬 저장소 제공자는 잘라 내지 않는다) 사용자가 저장 화면에서 기존 파일을 골라 "바꾸기" 하면 새 내용 뒤에 기존 파일의 꼬리 바이트가 남는다 — 그래서 SAF 출력 스트림은 이 함수로만 연다([ADR-0213](../../Decisions/ADR-0213-dnote내보내기선택기요청MIME분리와출력잘라내기모드.md)) | Library 의 `.dnote` · PDF 내보내기, Editor 의 PDF 내보내기(§9.5) |

**SAF 결선과 결과 알림** — 문서 선택기 결과(가져오기 원본 · 내보내기 대상)와 외부 열기 문서는 SAF 결선 컴포넌트 `SafDocumentTransfers` 한 곳이 다룬다(UI-INV12). 각 진입점은 앱 수명 실행기에서 돌고, 제공자 호출(표시명 · 크기 조회, 스트림 열기, 문서 삭제)은 제공자 호출 경계 `SafDocumentResolver` 를 지나 IO 에서 한다.

| 진입점 | 동작 | 결과 알림 |
|---|---|---|
| `importDocument(source)` | 표시명 조회 · 입력 스트림 열기 → Library 저장소 `importFromStream` | 성공 "Import 완료: {표시명}", 실패 `importFailureMessage` |
| `importForOpen(source)` | 같은 가져오기를 하고 등재된 항목을 돌려준다(여는 것은 호출처 — §6.3) | 실패만 |
| `exportLibraryItem(kind, itemId, target, suggestedName)` | 출력을 `openExportOutputStream` 으로 열어 Library 저장소의 `.dnote` · PDF 스트림 내보내기에 넘긴다 | 성공 `exportResultNotice`(충돌 안내면 긴 Toast), 실패는 아래 대상 처분 |
| `exportDocumentPdf(document, bodies, target, suggestedName)` | Editor 의 열린 문서를 PDF 출력 포트로 쓴다(§9.5) | 위와 같음 |
| `discardTarget(kind, target)` | 선택기가 대상을 만든 뒤 내보낼 항목이 사라진 경우 — 대상 처분만 하고 실패를 알린다 | 내보내기 실패 |

**실패한 내보내기의 대상 처분**([ADR-0244](../../Decisions/ADR-0244-내보내기실패시내용이비워진대상문서는지운다.md)): 출력을 연 뒤 실패하면 대상 문서를 지운다 — 잘라 내기 모드로 열어 이미 내용이 비었기 때문이다. 출력을 열지 못한 대상은 크기가 정확히 0 일 때만 지운다(사용자가 고른 기존 파일은 지우지 않는다). 지우지 못했거나 크기를 몰라 남았는지 알 수 없으면 실패 알림에 "불완전한 파일이 남았을 수 있습니다" 를 붙여 긴 Toast 로 띄운다. 취소는 실패로 알리지 않는다.

**결과 알림 구현** `ToastUserNotifier` 는 알림 종류(`UserNotice` — 가져오기 완료 · 실패, 내보내기 완료 · 실패, 생성 · 이름 변경 · 삭제 실패)를 문면으로 바꾸는 단일 위치다. 애플리케이션 문맥의 텍스트 Toast 라 지금 보이는 화면 위에 뜨고, 어느 스레드에서 불려도 메인 루퍼로 넘겨 띄운다. 생성 · 이름 변경 · 삭제는 화면 변화가 결과라 실패만 알린다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/util/FileSizeFormatter.kt:formatFileSize` · `app/src/main/java/com/starpiece/docunote/presentation/util/DisplayNameSanitizer.kt:sanitizeForFileName` · `app/src/main/java/com/starpiece/docunote/presentation/util/ImportFailureMessages.kt:importFailureMessage` · `app/src/main/java/com/starpiece/docunote/presentation/util/ClipboardTextNormalizer.kt:normalizeClipboardLineBreaks` · `app/src/main/java/com/starpiece/docunote/domain/exception/DocumentException.kt:DocumentException` · `app/src/main/java/com/starpiece/docunote/presentation/util/ExportResultNotice.kt:exportResultNotice` · `app/src/main/java/com/starpiece/docunote/presentation/util/SafDocuments.kt:queryDisplayName` · `app/src/main/java/com/starpiece/docunote/presentation/util/SafDocuments.kt:querySize` · `app/src/main/java/com/starpiece/docunote/presentation/util/SafDocuments.kt:openExportOutputStream` · `app/src/main/java/com/starpiece/docunote/presentation/saf/SafDocumentTransfers.kt:SafDocumentTransfers` · `app/src/main/java/com/starpiece/docunote/presentation/saf/SafDocumentResolver.kt:AndroidSafDocumentResolver` · `app/src/main/java/com/starpiece/docunote/presentation/notice/ToastUserNotifier.kt:ToastUserNotifier` · `app/src/main/java/com/starpiece/docunote/application/notice/UserNotice.kt:UserNotice`

---

## 9. 편집 진입 호스트 [계약]

코드 대응(대표 앵커 — 편집 진입 호스트 · 편집 콘텐츠): `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorScreenHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorContent`

Editor destination 은 편집 진입 호스트 하나로 들어온다. 호스트는 항목 id 로 문서를 읽고(§9.1), 로드 결과와 복구 제안에 따라 화면을 가르고(§9.2), 편집 콘텐츠에서 편집 스코프와 편집 ViewModel 을 얻어(§9.3) 문서를 설치한 뒤(§9.4), 앱 바 · 저장 실패 알림 · 수명주기 효과를 결선하고(§9.5) Editor 화면을 합성한다(§10). 복구 게이트의 행동 계약(필수 선택 · 복구 · 폐기의 의미)은 [Editor Spec](../editor/docunote-editor-spec.md) §21.4 가, 저장 실패 표출은 §21.6 이 규정한다 — 본 절은 그 분기와 결선의 자리를 규정한다.

### 9.1 로드 경로 [계약]

호스트는 composition 주입(`koinInject`)으로 Library 저장소 · 문서 저장소 · 복구 스냅샷 저장소 · 저장 실패 기록 저장소 · 뷰포트 앵커 보유자 · 문서별 페이지 배열 축 보유자 · 앱 기본 페이지 배열 축 보유자 · 앱 수명 코루틴 스코프를 받아 composition 동안 보유한다. 로드는 항목 id 를 키로 한 상태 생산 효과가 IO 에서 한 번 수행한다.

1. Library 저장소에서 항목을 조회한다 — 예외면 실패(항목 없음 · 복구 제안 없음 · 앵커 없음 — 편집 콘텐츠를 합성하지 않는 갈래라 축은 쓰이지 않는 자리값 상하를 싣는다), 결과가 없으면 항목 없음.
2. 뷰포트 앵커 보유자의 `read` 로 그 항목의 마지막 뷰포트 앵커를 읽는다 — 영속이 아직 끝나지 않은 기록이 있으면 그 값, 없으면 Library 사이드카의 값이다. 보유자가 읽기 실패를 흡수해 앵커 없음으로 강등하므로 이 단계는 로드를 막지 않는다([Library Spec](../library/docunote-library-spec.md) §15). 이어서 유효 페이지 배열 축을 정한다 — 문서별 페이지 배열 축 보유자의 `read` 가 값을 주면 그것, `null` 이면 앱 기본 페이지 배열 축 보유자의 첫 값 대기 조회 `current` 다(`resolveEntryPageFlowAxis`). 두 보유자 모두 실패를 흡수하므로(문서별 → `null`, 기본값 → 상하) 이 해상도 로드를 막지 않는다([Library Spec](../library/docunote-library-spec.md) §16.3 · [사용자 설정 Spec](../preferences/docunote-preferences-spec.md) §6.4).
3. 항목의 원본 경로로 `openDocument` 를 부르고, 이어서 문서의 모든 원본을 읽어 검증만 한다(`EditorBodyVerification.verified` — 3.0 은 열기가 원본 항목을 읽지 않으므로 여기서 읽는다. 원본은 메모리에 남기지 않는다 — 설치 뒤 원본 상주 관리자가 보이는 페이지부터 올린다, §22 · [ADR-0226](../../Decisions/ADR-0226-편집화면진입은전본문항목을검증만하고손상이면열지않는다.md)). 성공이면 성공(연 문서 = 문서와 그 본문 저장소의 한 쌍 — [Domain Model Spec](../domain-model/docunote-domain-model-spec.md) §12.4), 열기 · 검증의 예외면 실패(항목 있음 — 검증이 실패하면 연 문서를 닫는다 — 본문 항목이 손상된 문서는 저장이 그 항목을 옮겨 쓰지 못하므로 편집 화면에 들이지 않는다). 두 경우 모두 `findProposable` 로 제시 가능한 복구 스냅샷을 조회해 2 의 앵커 · 유효 축과 함께 결과에 싣는다.

결과가 나오기 전은 로딩이다. 편집 콘텐츠와 콘텐츠 캔버스는 결과가 나온 뒤에만 합성되므로, 앵커와 유효 축은 캔버스의 첫 측정 전에 확정된 입력으로 초기 배치에 들어간다 — 첫 프레임부터 그 축으로 배치한다([Renderer Spec](../renderer/docunote-renderer-spec.md) §24.5). 재열기 · Library 재진입 · 프로세스 사망 복귀 · Activity 재생성이 모두 이 한 경로로 위치와 축을 복원한다(UI-INV5). 유효 축의 해상은 진입 때 한 번이다 — 문서가 열린 동안 앱 기본값이 바뀌어도 열린 문서의 방향은 바뀌지 않는다. 문서는 도메인 포트로만 읽는다 — 호스트는 파일 I/O 나 직렬화를 조립하지 않는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorScreenHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorEntryDecision.kt:LoadResult` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:resolveEntryPageFlowAxis` · `app/src/main/java/com/starpiece/docunote/domain/library/repository/LibraryRepository.kt:LibraryRepository` · `app/src/main/java/com/starpiece/docunote/domain/document/repository/DocumentRepository.kt:openDocument` · `app/src/main/java/com/starpiece/docunote/application/residency/EditorBodyVerification.kt:verified` · `app/src/main/java/com/starpiece/docunote/domain/library/repository/RecoverySnapshotStore.kt:findProposable` · `app/src/main/java/com/starpiece/docunote/application/library/ViewportAnchorController.kt:read` · `app/src/main/java/com/starpiece/docunote/application/library/PageFlowAxisController.kt:read` · `app/src/main/java/com/starpiece/docunote/application/preferences/DefaultPageFlowAxisController.kt:current` · `app/src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/ResolveEntryPageFlowAxisTest.kt` · `app/src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorPageFlowAxisHostGuardTest.kt`

### 9.2 로드 결과와 화면 분기 [계약]

| 로드 결과 | 복구 제안 | 사용자 선택 | 화면 |
|---|---|---|---|
| 로딩 | — | — | 가운데 진행 표시 |
| 항목 없음 | — | — | 로드 실패 대화상자("항목을 찾을 수 없습니다") — 닫으면 위로 이동 |
| 성공 | 없음 | — | 편집 콘텐츠(디스크 문서) |
| 성공 | 있음 | 미선택 | 진행 표시 위에 복구 제안 대화상자 |
| 성공 | 있음 | 복구 | 스냅샷 읽기 — 정상이면 편집 콘텐츠(복구 문서), 손상이면 알림과 함께 편집 콘텐츠(디스크 문서) |
| 성공 | 있음 | 폐기 | 편집 콘텐츠(디스크 문서) |
| 실패(항목 있음) | 있음 | 미선택 | 진행 표시 위에 복구 제안 대화상자 — 문면 앞에 열기 실패 사유 |
| 실패(항목 있음) | 있음 | 복구 | 스냅샷 읽기 — 정상이면 편집 콘텐츠(복구 문서), 손상이면 알림과 함께 로드 실패 대화상자 |
| 실패(항목 있음) | 있음 | 폐기 | 폐기 선택이 위로 이동을 부른다 — 선택이 폐기로 남은 동안은 로드 실패 대화상자 |
| 실패 | 없음 또는 항목 없음 | — | 로드 실패 대화상자(열기 실패 사유) |

- 위 분기는 순수 판정 함수 `resolveEditorEntryScreen` 하나가 (로드 결과, 복구 선택, 복구본 읽기 결과)에서 정한다 — 호스트는 그 결과 화면을 그리고 선택 · 읽기 결과를 상태로 들 뿐이다. 분기표 단위 테스트가 판정을, 호스트 행동 테스트가 폐기 · 손상 · 로드 실패 · 항목 없음 분기의 화면을 잰다.
- 사용자 선택은 항목 id 를 키로 한 `rememberSaveable` 상태(미선택은 null, 복구 · 폐기는 열거 값 `RecoveryChoice`)라 Activity 재생성에서 복원된다(UI-INV5). 선택 전에는 편집 콘텐츠를 합성하지 않으므로 자동 저장도 기동하지 않는다.
- 폐기는 앱 수명 스코프에서 스냅샷 소거를 시작하고(실패는 삼킨다) 선택을 폐기로 둔다.
- 스냅샷 읽기는 복구가 선택됐을 때만 IO 에서 수행하며, 읽는 동안은 진행 표시다. 정상이면 결과는 연 복구 문서(복구 문서와 그 본문 저장소의 한 쌍)다 — 저장소의 읽기가 본문 항목까지 검증하고 원본을 남기지 않은 채 돌려주므로 호스트는 다시 검증하지 않고, 원본은 설치 뒤 원본 상주 관리자가 보이는 페이지부터 올린다(§22). 손상 표출은 저장소가 사이드카 소거를 끝낸 상태다.
- 연 문서(디스크 문서 · 복구 문서)는 편집 콘텐츠가 설치하면 ViewModel 이 쥐고, 그 밖에는 호스트가 정확히 한 번 닫는다(UI-INV8 — §9.4).
- 복구 제안 문면의 실패 시각 · 사유는 저장 실패 기록이 있으면 그것을, 없으면 스냅샷 메타를 쓴다. 저장 실패 기록은 복구 제안이 있는 진입에서만 조회한다. 사유 줄은 실패 원인의 분류 문면 + 진단 코드다(분류가 없는 구 기록은 "원인을 알 수 없습니다") — 기록에 남은 예외 메시지는 쓰지 않는다([ADR-0189](../../Decisions/ADR-0189-저장로드실패문면의표면별진단수준과분류운반.md)).
- 열기 실패 사유 문면은 "문서 열기 실패: {사유} (진단: {진단 코드})" 다 — 사유는 원인 사슬에서 가장 구체적인 분류로 고른다(문서 구조 검증 실패 · 더 새로운 버전의 앱에서 만든 문서 · 문서 파일 손상 · 문서 파일 없음 · 문서 파일 읽기 실패 · 원인 미상, 앞쪽이 우선). 진단 코드는 원인 사슬의 클래스 이름 · 불변식 ID 만 담는다([Storage Spec](../storage/docunote-storage-spec.md) §4.3) — 예외 메시지 · 절대 경로 · 항목 id 는 이 표면에 나오지 않는다. 항목 없음의 문면도 고정 문구이며 항목 id 는 로그에만 남는다([ADR-0189](../../Decisions/ADR-0189-저장로드실패문면의표면별진단수준과분류운반.md)).
- 성공 · 실패(항목 있음) 두 결과 모두 로드 경로에서 읽은 뷰포트 앵커와 유효 페이지 배열 축을 싣는다. 편집 콘텐츠를 합성하는 두 진입 화면(디스크 문서 편집 — 성공의 디스크 문서 · 복구 손상 폴백, 복구 문서 편집 — 성공 · 실패(항목 있음)의 복구 문서)이 모두 그 앵커와 축을 편집 콘텐츠에 넘긴다 — 복구 문서로 들어와도 같은 해상 규칙(페이지 id, 없으면 순번)으로 위치를 복원하고 같은 축으로 연다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorScreenHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorEntryDecision.kt:resolveEditorEntryScreen` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorEntryDecision.kt:RecoveryChoice` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:resolveRecoveryFailureInfo` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:composeRecoveryProposalMessage` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:formatLoadFailureReason` · `app/src/main/java/com/starpiece/docunote/presentation/util/DocumentFailureMessages.kt:loadFailureReasonText` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/RecoveryProposalDialog.kt:RecoveryProposalDialog` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/LoadFailedDialog.kt:LoadFailedDialog` · `app/src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorEntryDecisionTest.kt` · `app/src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorEntryRecoveryBranchTest.kt`

### 9.3 편집 스코프와 ViewModel 의 수명 [계약]

편집 콘텐츠가 합성되면 다음 순서로 편집 세션의 의존을 얻는다.

1. 편집 스코프 — id `editor-{항목 id}` 와 한정자 `EDITOR_SCOPE_QUALIFIER` 로 Koin 스코프를 얻거나 만든다.
2. 스코프 공유 의존 — 스코프에서 연 문서의 문서를 인자로 `EditorDependencies` 를 얻는다. 묶음은 렌더 스택 조립 함수가 앱 수명 이미지 비트맵 캐시로 조립한 스택(PDF · 썸네일과 같은 조립 — [Renderer Spec](../renderer/docunote-renderer-spec.md) §11.10)에서 편집 화면이 쓰는 부분을 담고, 그 문서는 스코프의 LayoutEngine 이 재-layout 한 산출이다([Overview](../../Overview.md) §5.2 렌더·install 대상 문서 산출 행).
3. 편집 ViewModel — `koinViewModel` 로 (스코프 공유 의존, 항목 id, 연 문서의 본문 저장소)를 인자로 얻는다 — 저장소는 ViewModel 을 처음 만들 때의 초기 저장소이고, 이미 있는 ViewModel 이면 쓰이지 않는다. 소유자는 합성 자리의 ViewModel 저장소 소유자, 즉 내비게이션 백 스택 항목이다(§5.2).

두 수명은 다르다. 편집 스코프의 수명은 편집 콘텐츠 composition 이다 — composition 을 떠날 때 스코프를 닫는다. 편집 ViewModel 과 Editor 화면이 얻는 손글씨 · 도형 · 이미지 ViewModel(§10.1)은 백 스택 항목이 pop 될 때까지 산다. 그래서 Activity 재생성처럼 composition 만 새로 서면, 같은 ViewModel 이 새 스코프의 새 의존 묶음(새 LayoutEngine)과 만난다 — 그 처리는 §9.4 다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorContent` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorDependencies.kt:EDITOR_SCOPE_QUALIFIER` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorDependencies.kt:EditorDependencies` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:EditorViewModel`

### 9.4 편집 세션 주입 [계약]

편집 ViewModel 과 로드 문서를 키로 한 효과가 합성 직후 설치를 시도한다.

1. 설치 대상은 디스크에서 읽은 문서가 아니라 스코프 공유 의존의 문서(스코프 LayoutEngine 의 재-layout 산출)다([ADR-0038](../../Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅.md)).
2. 초기 커서는 첫 페이지의 첫 문단 0 오프셋, 초기 선택은 그 커서로 접힌 선택이다. 첫 페이지가 영구 페이지가 아니면 즉시 실패한다.
3. 복구 문서로 들어왔으면 `installRecoveredDocument`, 아니면 `installDocument` 를 부른다 — 둘 다 연 문서의 본문 저장소를 함께 넘기고, ViewModel 의 원본 조회(`bodies` — 고정 인스턴스)가 그 저장소로 위임하게 된다. 둘 다 같은 항목으로 이미 설치된 ViewModel 이면 아무것도 하지 않고 거짓을 돌려준다(두 진입로의 의미는 [Editor Spec](../editor/docunote-editor-spec.md) §21.4 · [ADR-0045](../../Decisions/ADR-0045-복구실행의편집세션주입의미론.md)).
4. 거짓이면(재생성으로 같은 ViewModel 을 다시 만난 경우) ViewModel 의 현재 문서를 새 스코프의 LayoutEngine 으로 재-layout 한 산출을 그 엔진과 함께 `adoptRelayout` 으로 채택하고, 이번에 연 문서(설치되지 않았다)를 닫는다 — ViewModel 은 자기가 쥔 문서 · 저장소를 그대로 쓴다. 디스크를 다시 읽지 않으므로 세션 편집분을 덮지 않고, 편집 엔진의 LayoutEngine 참조가 같은 엔진으로 바뀐다([ADR-0066](../../Decisions/ADR-0066-편집엔진LayoutEngine참조의재생성시재바인딩.md)).
5. 설치했든 닫았든 그 열기의 처분을 호스트에 알린다. 복구 문서를 처분했으면 호스트는 쓰이지 않는 디스크 문서의 열기를 그 자리에서 닫는다(UI-INV8).

설치 · 채택은 명령 dispatch 가 아니라 세션 주입이다(UI-INV1).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorContent` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:installDocument` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:installRecoveredDocument` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:adoptRelayout`

### 9.5 호스트가 결선하는 효과 [계약]

| 결선 | 동작 | 행동 계약 정본 |
|---|---|---|
| 자동 저장 생명주기 어댑터 | `ON_PAUSE` 에 앱 수명 스코프에서 취소 면역으로 즉시 저장을 시작하고, composition 을 떠날 때 메인 스레드에서 즉시 저장이 끝날 때까지 블로킹한다 | [Editor Spec](../editor/docunote-editor-spec.md) §12.2 |
| 앱 전환 시 선택 접기 | `ON_PAUSE` 에 활성 텍스트 선택을 접는다 | [Editor Spec](../editor/docunote-editor-spec.md) §24.5 |
| 표시명 | Library 저장소 항목 목록 흐름을 이 항목의 표시명으로 사상하고 같은 값이 이어지면 거른 흐름을 수집한다(수집 문맥은 메인 — UI-INV7). 목록에 없으면 로드 시점 항목의 표시명을 쓴다. 사상 흐름은 항목 id 를 키로 기억해 재구성마다 다시 만들지 않는다 — 편집 저장(수정 시각 · 크기)과 썸네일 완료(완료 시각)가 목록을 방출해도 표시명이 같으면 그 방출로 호스트가 다시 구성되지 않는다 | — |
| 저장 상태 | 자동 저장의 저장 상태를 구독해 앱 바와 저장 실패 Snackbar 에 하향한다. "지금 저장" 활성값은 재구성마다 한 번 산출해 두 표면이 같은 값을 본다 | [Editor Spec](../editor/docunote-editor-spec.md) §21.6 |
| 수동 저장 위임 | 앱 수명 스코프에서 즉시 저장을 시작하고 실패를 삼킨다 — 화면 이탈이 진행 중인 저장을 끊지 않는다([ADR-0050](../../Decisions/ADR-0050-사용자개시저장의장수명scope실행계약.md)). 앱 바 오류 팝업과 저장 실패 Snackbar 가 이 위임 하나를 공유한다 | [Editor Spec](../editor/docunote-editor-spec.md) §21.6 |
| 저장 실패 알림 | 표출 seam 이 저장 상태를 호스트 Snackbar 에 표출한다. 복구를 채택해 들어온 진입이 아니면 진입 시 한 번 지난 세션의 저장 실패 기록을 같은 호스트에 표출한다 | [Editor Spec](../editor/docunote-editor-spec.md) §21.6 ② · ③ |
| 되돌리기 가용 | 편집 ViewModel 의 되돌리기 · 다시 실행 가용 상태를 구독해 앱 바에 하향한다 | — |
| PDF 내보내기 | 문서 선택기(생성, PDF MIME)로 저장 위치를 받으면 그 시점의 편집 문서와 편집 ViewModel 이 넘긴 원본 저장소 보유(`shareBodies`)를 SAF 결선 컴포넌트의 `exportDocumentPdf` 에 넘긴다(§8). 내보내기는 앱 수명 실행기에서 돌아 화면을 떠나도 끝까지 가고, 결과는 앱 수준 알림으로 뜬다(UI-INV12 · §18.3). 보유는 내보내기가 끝나면 결선 컴포넌트가 닫는다 — 위로 이동으로 편집 ViewModel 이 정리돼 제 보유를 닫아도 이 보유가 열린 컨테이너를 붙들어 원본을 읽는다([Storage Spec](../storage/docunote-storage-spec.md) INV-ST13). 문서와 보유는 같은 Main 콜백에서 함께 얻어 한 쌍이 어긋나지 않는다. 제안 파일명은 표시명을 `sanitizeForFileName` 으로 정리한 뒤 `.pdf` 를 붙이고, 선택기를 열 때 대기 칸에 두었다가 결과가 오면 먼저 비운다(선택을 취소해도 비워진다). 출력 대상은 선택기가 새로 만든 문서이거나 사용자가 저장 화면에서 골라 "바꾸기" 한 기존 PDF 이며, 출력 스트림은 `openExportOutputStream`(잘라 내기 모드)으로 연다. 실패하면 대상 문서를 처분한다(§8). 대기 칸이 비어 있으면(재생성 등) 이름 충돌을 판별하지 않고 완료 문면이다 | [Export Spec](../export/docunote-export-spec.md) §2.1 · §5 |
| 클립보드 host | `LocalTextClipboardHost` 를 읽어 다섯 동작을 편집 ViewModel 과 묶은 콜백으로 Editor 화면에 넘긴다(§4.5 · UI-INV6) | [Editor Spec](../editor/docunote-editor-spec.md) §24.4 |
| 수식 편집 패널 열림 → 콘텐츠 인셋 고정 | Editor 화면이 올리는 패널 열림 여부(닫힘 처분 중도 열림)를 받아, 열리는 순간 적용 중인 콘텐츠 인셋 하단을 구독 없이 한 번 읽어 고정하고(닫힌 뒤 해제 전 다시 열리면 고정값을 이어 쓴다), 닫힌 뒤 활동 창 IME 하단이 고정값 이하가 되면 푼다(§10.3) | [ADR-0292](../../Decisions/ADR-0292-수식편집패널이열린동안편집화면크기를연순간그대로고정해키보드로줄지않게한다.md) |
| 편집 창 focus 진입 | focus 진입 홀더(IME 기본 focus 소유자 요청자 · 편집형 양보 카운터)를 만들어 앱 바와 Editor 화면을 감싸는 Scaffold 에 진입 리다이렉트를 걸고, 같은 홀더를 Editor 화면에 기본값 없이 넘긴다 — Compose focus 가 빈 상태의 첫 진입이 양보가 없으면 IME 기본 소유자로, 양보가 있으면 취소된다 | [Editor Spec](../editor/docunote-editor-spec.md) §18.1 |
| 최근 사용 색 | 앱 수명 보유자의 목록을 수명 인지 수집해 Editor 화면에 내리고, 기록 콜백으로 보유자의 기록 진입을 넘긴다 | [Editor Spec](../editor/docunote-editor-spec.md) §29.6 |
| 뷰포트 앵커 | 로드 결과의 앵커를 Editor 화면에 초기 배치 입력(`initialViewportAnchor`)으로 내리고, 콘텐츠 캔버스의 이탈 캡처 판정 통지(`onViewportAnchorCaptured` — 앵커면 기록, 없음이면 지움, 유지 판정은 통지가 없다)를 항목 id 와 함께 뷰포트 앵커 보유자의 `record` 로 넘긴다. Editor 화면은 두 값을 기본값 없이 받아 콘텐츠 캔버스(`restoreAnchor` · `onViewportAnchorCaptured`)로 그대로 중계할 뿐 상태를 보유하지 않는다. 문서 편집 명령이 아니다 — `dispatch` 를 거치지 않으며 Undo 이력 · 자동 저장 변경 판정과 무관하다 | [Renderer Spec](../renderer/docunote-renderer-spec.md) §24 · [Library Spec](../library/docunote-library-spec.md) §15 |
| 페이지 넘김 방향 | 편집 콘텐츠가 이 문서의 유효 페이지 배열 축을 상태로 들고(항목 id 를 키로, 로드 결과의 축으로 시작), 앱 기본 페이지 배열 축 보유자의 관찰값을 메인 문맥으로 수명 인지 수집한다(UI-INV7). 두 값과 콜백 둘을 앱 바에 내린다 — 방향 선택 콜백은 유효 축 상태를 그 축으로 바꾸고 항목 id 와 함께 문서별 값 보유자의 `record` 로 넘기며, "지금 방향을 기본값으로" 콜백은 지금 유효 축을 앱 기본값 보유자의 `set` 으로 넘긴다(메뉴 표면은 §18.1). 유효 축은 Editor 화면에 `pageFlowAxis` 로 내리고, Editor 화면은 기본값 없이 받아 콘텐츠 캔버스로 그대로 중계할 뿐 상태를 보유하지 않는다 — 캔버스가 축이 바뀐 것을 보고 방향 전환 writer 로 배치를 바꾼다(§15.2). 앱 기본값의 관찰값은 메뉴 항목의 활성 판정에만 쓰이고 열린 문서의 축을 바꾸지 않는다. 문서 편집 명령이 아니다 — `dispatch` 를 거치지 않으며 Undo 이력 · 자동 저장 변경 판정과 무관하다(UI-INV1) | [Library Spec](../library/docunote-library-spec.md) §16 · [사용자 설정 Spec](../preferences/docunote-preferences-spec.md) §6.4 · [ADR-0200](../../Decisions/ADR-0200-페이지배열축의선택과영속과전환.md) |
| 회전 스냅 | 편집 콘텐츠가 회전 스냅 보유자를 주입해 관찰값을 메인 문맥으로 수명 인지 수집한다(UI-INV7). 값은 Editor 화면에 `rotationSnapEnabled` 로 내리고, Editor 화면은 기본값 없이 받아 콘텐츠 캔버스로, 캔버스는 입력 어댑터로 그대로 중계한다 — 입력 어댑터는 `rememberUpdatedState` 로 프레임마다 최신값을 읽고 포인터 입력 키에 넣지 않는다(바꿔도 진행 중 제스처를 다시 시작하지 않는다). 같은 값과 보유자의 `set` 을 앱 바에 내려 "회전 90° 맞춤" 항목이 체크 표시와 켬 · 끔 기록에 쓴다(§18.1). 문서 편집 명령이 아니다 — `dispatch` 를 거치지 않으며 Undo 이력 · 자동 저장 변경 판정과 무관하다 | [Editor Spec](../editor/docunote-editor-spec.md) §34 · [Preferences Spec](../preferences/docunote-preferences-spec.md) §6.5 |

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/AutoSaveEffect.kt:AutoSaveEffect` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/TextSelectionPauseCollapseEffect.kt:TextSelectionPauseCollapseEffect` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SaveFailureSnackbarEffect.kt:SaveFailureSnackbarEffect` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SaveFailurePresentation.kt:isManualSaveEnabled` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorContent` · `app/src/main/java/com/starpiece/docunote/domain/export/PdfExporter.kt:PdfExporter` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:EditorScreen` · `app/src/main/java/com/starpiece/docunote/application/library/ViewportAnchorController.kt:record` · `app/src/main/java/com/starpiece/docunote/application/library/PageFlowAxisController.kt:record` · `app/src/main/java/com/starpiece/docunote/application/preferences/DefaultPageFlowAxisController.kt:set` · `app/src/main/java/com/starpiece/docunote/application/preferences/DefaultPageFlowAxisController.kt:defaultAxis` · `app/src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorPageFlowAxisHostGuardTest.kt`

---

## 10. 화면 컴포지션 트리와 3단 레이아웃 [계약]

코드 대응(대표 앵커 — Editor 화면 · 콘텐츠 캔버스): `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:EditorScreen` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas`

### 10.1 컴포지션 트리 [계약]

```text
EditorScreenHost
└─ EditorContent            편집 스코프 · 편집 ViewModel · 호스트 효과 (§9)
   └─ Scaffold              상단 = 앱 바 · Snackbar = 저장 실패 host · 콘텐츠 인셋 = 시스템 바 ∪ IME (§10.3) · focus 진입 그룹 (§9.5 · §13.2)
      └─ EditorScreen       도구 상태 · 편집 세션 부품(보조 ViewModel 3종 · element 조작 묶음) · IME coordinator · IME 세션 · 명령 허브 · 선택 수명 효과 (§11~§13)
         └─ Box             루트 — 본문과 명령 결과 Snackbar 를 겹쳐 놓는다
            ├─ EditorScreenBody   본문 재구성 스코프
            │  └─ Box       키 인터셉터 — Row 와 IME 통로 필드의 공통 조상 (§10.2)
            │     ├─ Row    3단 레이아웃
            │     │  ├─ PageThumbnailPanel   120 dp (§18.5)
            │     │  ├─ EditorCanvas         나머지 폭 (§14 · §15)
            │     │  └─ ToolbarPanel         240 dp — HOME · DRAW · INSERT · LAYOUT 탭 (§17)
            │     ├─ DeletePageConfirmDialog 삭제 확인 표시 중에만 (§18.2)
            │     └─ IME 통로 필드            1 dp · 투명 (§13)
            └─ SnackbarHost       명령 결과 host — 하단 중앙
```

Editor 화면의 편집 세션 부품 조립(`rememberEditorSessionParts`)이 손글씨 · 도형 · 이미지 ViewModel 을 `koinViewModel` 로 얻는다 — 셋 다 편집 ViewModel 만 인자로 받는다(이미지 ViewModel 도 화면 dpi 를 받지 않는다 — §16.3). element 조작 묶음 `ElementControllerSet` 도 같은 자리가 조립한다 — 도형 · 이미지 ViewModel 의 조작 controller, 편집 스코프 LayoutEngine 의 overlay hit 질의(호출 시점 문서로 질의), 두 ViewModel 의 선택 · 해제 메서드를 묶는다. 이 묶음은 두 ViewModel · LayoutEngine · 편집 ViewModel 을 키로 기억되어 문서가 바뀌어도 다시 조립되지 않는다 — 입력 어댑터의 포인터 입력 키에 이 묶음이 들어가므로, 다시 조립되면 진행 중 gesture 가 재시작된다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:EditorScreen` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorSessionParts.kt:rememberEditorSessionParts` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorSessionParts.kt:EditorSessionParts` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementControllerSet.kt:ElementControllerSet` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/HandwritingViewModel.kt:HandwritingViewModel` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/ShapeViewModel.kt:ShapeViewModel` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/ImageViewModel.kt:ImageViewModel`

### 10.2 3단 레이아웃과 키 인터셉터 [계약]

- 3단 레이아웃은 본문을 채우는 Row 다(창 인셋은 호스트가 이미 적용했다 — §10.3). 왼쪽 페이지 패널은 120 dp, 가운데 콘텐츠 캔버스는 남은 폭 전부, 오른쪽 툴바 패널은 240 dp 이고 셋 다 높이 전체를 쓴다.
- 키 인터셉터는 Row 와 IME 통로 필드의 공통 조상 Box 의 preview 키 처리기다 — focus 를 쥔 자손(IME 통로 필드 또는 편집형 필드)보다 먼저 키를 본다. Row 는 focus 에 참여하지 않는다. 처리 순서는 ⓪ 이미지 배치 모드이고 KeyDown 이 Esc 면 배치를 취소하고 소비한다(편집형 필드 focus 와 무관 — [Image Spec](../image/docunote-image-spec.md) §12.3) ① KeyDown 이고 IME 세션이 비활성이며 편집형 필드가 focus 를 쥐지 않았으면 비활성 세션 키 처분을 판정해 삼킴만 여기서 소비하고 ② 그 밖에는 순수 함수 `handleEditorPreviewKey` 에 위임한다. 키의 의미와 처분은 [Editor Spec](../editor/docunote-editor-spec.md) §9.4 · §18.4 · §18.8 이 규정한다.
- IME 통로 필드는 Row 의 형제로 Box 좌상단에 놓인다 — 1 dp · 투명이라 Row 의 가시 영역을 가리지 않는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:EditorScreen` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorKeyRouting.kt:handleEditorPreviewKey` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorKeyRouting.kt:resolveInactiveSessionKeyDisposition` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorImeSession.kt:isEditableFieldFocused`

### 10.3 창 인셋 [계약]

- 호스트 Scaffold 의 콘텐츠 인셋은 Scaffold 기본 인셋(시스템 바)과 IME 인셋의 union(변마다 최댓값)이다 — 소프트 키보드가 뜨면 편집 화면 전체가 그 위로 줄어든다. 합이 아니라 union 이어서 IME 뒤에 가려진 내비게이션 바 여백이 이중으로 더해지지 않는다.
- 예외 — 수식 편집 패널이 열린 동안은 콘텐츠 인셋 하단을 연 순간 적용 중이던 값으로 고정한다(기본 인셋 ∪ 그 하단). 편집 화면이 키보드로 줄거나 펴지지 않아 문서와 열 때 정한 카드 앵커가 함께 머문다. 패널이 닫힌 뒤 활동 창 IME 하단이 고정값 이하로 내려오면 푼다 — 열 때 키보드가 없었으면 패널 키보드가 다 내려간 다음에, 열 때 키보드가 있었으면 닫히자마자 풀린다. 고정 · 해제는 호스트 지역 상태이고 편집 화면이 패널 열림 여부를 콜백으로 올린다(§9.5, [ADR-0292](../../Decisions/ADR-0292-수식편집패널이열린동안편집화면크기를연순간그대로고정해키보드로줄지않게한다.md)). 아래 IME 축소량도 같은 콘텐츠 인셋에서 파생하므로 고정 동안 "고정값 − 기본 하단" 이다.
- 호스트는 받은 콘텐츠 여백을 Editor 화면 modifier 에 적용하면서 네 변을 소비한 것으로 신고한다. Editor 화면 아래에는 창 인셋을 여백으로 더하는 노드가 없다 — 소비 신고는 하류에 그런 노드가 생겨도 같은 인셋을 다시 계상하지 않게 하는 경계이고, 인셋 단일 계상 가드 테스트가 콘텐츠 원점의 기하로 감시한다. 명령 결과 Snackbar host 는 Editor 화면 루트 Box 의 하단 중앙에 놓인다.
- IME 로 인한 추가 축소량(콘텐츠 인셋 하단 − 기본 인셋 하단)은 값이 아니라 지연 람다로 콘텐츠 캔버스까지 하향한다. 캔버스는 viewport 크기 변경 콜백 안에서 이 람다를 불러 IME 표출 이전 높이를 초기 배치 기준 크기로 삼는다(§15.2, [ADR-0079](../../Decisions/ADR-0079-초기배치기준높이의IME인셋이전측정높이채택.md)) — 같은 layout 프레임의 인셋 값을 읽으므로 프레임 어긋남이 없다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorContent` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:editorContentInsets` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:shouldReleaseFrozenContentInset` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:centerBasisSize` · `app/src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorInsetSingleCountGuardTest.kt`

---

## 11. 상태 소유 지도 [계약]

코드 대응(대표 앵커 — 상태 보유자): `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:EditorScreen` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ToolbarPanel.kt:ToolbarPanel`

### 11.1 보유 형태별 상태 [계약]

| 보유 형태 | 보유자 | 상태 | Activity 재생성 |
|---|---|---|---|
| 편집 ViewModel 상태 흐름 | 편집 ViewModel | Editor 화면이 구독 — 문서 · 커서 · 선택 · 최근 명령 결과 · 대기 서식 · 현재 페이지 설정 · 페이지 삭제 가능 · 되돌림 노출 요청 · 화면 유지 요청 · 텍스트 메뉴 신호(페이지 삭제 대상은 구독하지 않고 버튼 tap 시점에 값을 읽는다) / 호스트가 구독 — 저장 상태 · 되돌리기 · 다시 실행 가용 | 보존 |
| 보조 ViewModel 상태 흐름 | 손글씨 · 도형 · 이미지 ViewModel | Editor 화면이 구독 — 도형 도구 · 다음 그리기 스타일 · 선택 도형 · 그리기 완결 횟수 · 조작 mode · 메뉴 신호 · 순서 조정 활성 집합 · 선택 id · 선택 이미지 · 획 놓음 횟수 · 지우개 커서 소멸 횟수 · 대기 이미지(배치 모드)(선택 도형 · 선택 이미지는 State 로만 받아 본문은 패널 표시값만 파생 상태로 읽는다 — UI-INV9) / 콘텐츠 캔버스가 구독 — 조작 mode · 선택 element · 조작 중 owner · 도형 그리기 미리보기 · 대기 이미지 · 배치 고스트 · 경계 막힘 상태(도형 조작 · 도형 그리기 · 이미지 조작)(선택 element · 미리보기 · 고스트 · 막힘 상태는 State 로만 받아 본문은 전이 값만 파생 상태로 읽고, 원값은 레이어가 그리기 단계에서 읽는다 — UI-INV9) / 잉크 미리보기 레이어가 구독 — 라이브 획 · 지우개 커서 | 보존 |
| Library 화면 상태 보유자 상태 흐름 · 저장 상태 | Library 화면 상태 보유자(Library 백 스택 항목) | Library 화면이 구독 — 목록 상태 · 생성 진행 중 · 생성 완료 사건. 두 내보내기 대기 칸은 저장 상태(SavedStateHandle)에 둔다([Library Spec](../library/docunote-library-spec.md) §11.6) | 보존 — 대기 칸은 프로세스 복원도 넘는다 |
| 앱 수명 보유자 상태 흐름 | 최근 사용 색 보유자 | 호스트가 구독 — 최근 사용 색 목록 | 보존(앱 수명 single) |
| 〃 | 앱 기본 페이지 배열 축 보유자 | 호스트(편집 콘텐츠)가 구독 — 앱 기본 페이지 배열 축(더보기 메뉴 "지금 방향을 기본값으로" 의 활성 판정) | 보존(앱 수명 single · 사용자 설정 파일) |
| 〃 | 회전 스냅 보유자 | 호스트(편집 콘텐츠)가 구독 — 회전 스냅 켬 · 끔(입력 어댑터까지 하향 · 더보기 메뉴 "회전 90° 맞춤" 체크 표시) | 보존(앱 수명 single · 사용자 설정 파일) |
| 편집 스코프 보유자 상태 흐름 | 수식 편집 패널 보유자(`FormulaPanelViewModel` — 편집 세션 부품, 편집 스코프 수명) | Editor 화면이 구독 — 패널 상태(닫히면 null — 소스 · 표시 형식 · 미리보기 · 실패 · 앵커 · 닫힘 처분 중) · 닫힘 완료 사건(세션 재개 여부) | 보존 안 됨 — 새 스코프면 닫힌 채로 시작한다(스코프가 끝나기 전에 일시정지 닫힘이 먼저 온다. 처분이 끝나기 전에 보유자가 정리되면 처분은 일어나지 않고 열린 되돌리기 묶음만 확정한다) |
| 앱 수명 보유자 영속 대기 칸 | 뷰포트 앵커 보유자 | 호스트가 로드 경로에서 읽고 이탈 통지로 기록 — 영속이 아직 끝나지 않은 항목별 뷰포트 앵커(끝난 값은 Library 사이드카에 있다) | 보존(앱 수명 single · 사이드카) |
| 〃 | 문서별 페이지 배열 축 보유자 | 호스트가 로드 경로에서 읽고 메뉴의 방향 선택으로 기록 — 영속이 아직 끝나지 않은 항목별 페이지 배열 축(끝난 값은 Library 사이드카에 있다) | 보존(앱 수명 single · 사이드카) |
| 앱 수명 보유자 | element 클립보드(`ElementClipboard` — Koin single) | 마지막으로 복사한 element 와 그 원본 · 표지 값 — 문서 · 편집 화면을 넘어 붙여넣기에 쓴다([Editor Spec](../editor/docunote-editor-spec.md) §38.5) | 보존(앱 수명 single — 프로세스가 끝나면 사라진다) |
| 앱 수명 대기열 | 외부 열기 대기열 | 내비게이션 호스트가 구독 — 가져오기가 등재했으나 아직 열지 않은 항목 id(§6.3) | 보존(앱 수명 single) |
| 저장 · 복원 상태(`rememberSaveable`) | Editor 화면 | 도구 상태(`rememberEditorToolState` — 입력 모드(올가미 포함) · 손가락 펜 · 펜 설정(지우개 필압 반영 포함) · 펜 종류별 색 · 두께 기억 · 올가미 종류 필터(모르는 이름은 버리고 비면 셋 모두)) · 여백 프리셋 의도 · 직전 여백 seed owner | 복원 |
| 〃 | 툴바 패널 | 선택 탭 · 용지 프리셋 의도(owner 페이지 · 용지 치수를 키로 — 둘 중 하나가 바뀌면 초기화) | 복원 |
| 〃 | 편집 진입 호스트 | 복구 제안 선택(항목 id 키) | 복원 |
| composition 상태(`remember`) | Editor 화면 | 삭제 확인 대상(버튼 tap 시점 스냅숏) · 화면 유지 앵커 provider · 페이지 점프 요청 · 현재 페이지 id · 현재 페이지 번호 캐시 · IME coordinator(조합 버퍼) · IME 필드 focus 여부 · IME 세션 상태기계(활성) · 명령 허브 · 선택 수명 정책 · element 조작 묶음 · 올가미 선택 controller(묶음 선택 · 경계 · 이동 미리보기 · 경계 막힘 상태 · 메뉴 신호 · 진행 경로) · element 클립보드 controller · element 편집 실행(`ElementEditActions` — 올가미 붙여넣기 메뉴 위치 · 미룬 붙여넣기 결과 선택) | 리셋 |
| 〃 | 편집 진입 호스트 | focus 진입 홀더 — IME focus 요청자 · 편집형 양보 카운터(Editor 화면에 넘겨 함께 쓴다, §13.2) | 리셋 |
| 〃 | 편집 진입 호스트(편집 콘텐츠) | 유효 페이지 배열 축 — 항목 id 를 키로 로드 결과의 축으로 시작하고, 메뉴의 방향 선택이 바꾼다 | 리셋 — 새 composition 의 로드 경로가 문서별 값 · 앱 기본값으로 같은 축을 다시 정한다(UI-INV5) |
| 〃 | 편집 진입 호스트(편집 콘텐츠) | PDF 내보내기 대기 칸 — 선택기를 열 때 둔 제안 파일명(§9.5) | 리셋 — 재생성 뒤 도착한 선택기 결과는 이름 충돌 판별 없이 완료 문면으로 알린다 |
| 〃 | 콘텐츠 캔버스 | viewport 크기 · 초기 배치 기준 크기 · 선택 드래그 진행 | 리셋 |
| 〃 | 콘텐츠 캔버스 — 뷰포트 중재기(캔버스 수명) | 뷰포트 변환 · 사용자 변형 래치 · 되돌림 강조 · 포인터 배치 마크 · 축 전환 추종 억제 표지 · 직전 처리 입력 | 리셋 |
| 〃 | Editor 화면 — IME 세션 상태기계 | 수식 패널 닫힘 뒤 세션 재개 대기 · 마지막으로 관측한 활동 창 키보드 가시성 · 활동 창 focus · 처분한 양보(§13.3) | 리셋 |
| 〃 | 편집 진입 호스트(편집 콘텐츠) | 수식 편집 패널 열림 · 콘텐츠 인셋 하단 고정값(§10.3) | 리셋 |
| 〃 | 콘텐츠 캔버스 — 문서별 뷰포트 상태(문서 id 를 키로 새로 만든다) | 적용 페이지 배열 축(유효 축으로 시작 — §15.2 방향 전환 writer 가 바꾼다) · 커서 추종 arming · 초기 배치 commit 기록 · 재-clamp 기준 | 리셋 |
| 〃 | 입력 어댑터 | tap 사슬 — 포인터 입력 코루틴의 지역 상태라 입력 키가 바뀌어도 리셋된다 | 리셋 |
| Koin 편집 스코프 | 편집 진입 호스트 | 스코프 공유 의존(렌더 스택 조립 산출 — 재-layout 문서 · LayoutEngine · 렌더 파이프라인 · 획 · 도형 · 이미지 렌더러 — 와 좌표 해석기) | 새 스코프 |

- 뷰포트 변환은 콘텐츠 캔버스가 쥔 뷰포트 중재기의 UI 전용 상태다([Renderer Spec](../renderer/docunote-renderer-spec.md) §12.1 · UI-INV2 · §15). ViewModel 이 갖지 않는다. 재생성에서 변환 상태 자체(배율 포함)는 리셋되고, 위치는 이탈 캡처가 뷰포트 앵커 보유자에 남긴 앵커를 새 composition 의 로드 경로(§9.1)가 읽어 초기 배치에서 복원한다(UI-INV5 · [Renderer Spec](../renderer/docunote-renderer-spec.md) §24) — 변환에 저장 · 복원(`rememberSaveable`) 경로는 없다.
- IME 조합 버퍼의 단일 소유자는 IME coordinator 이고([Editor Spec](../editor/docunote-editor-spec.md) §2.3.3 · §25), coordinator 는 Editor 화면 composition 수명이다. IME 세션은 새 composition 마다 비활성으로 시작한다([Editor Spec](../editor/docunote-editor-spec.md) §18.8).
- 페이지 점프 요청과 현재 페이지 id 는 문서 id 가 바뀌면 비운다.
- 페이지 배열 축은 두 자리에 있다. 유효 축은 편집 콘텐츠가 소유하는 "이 문서를 어느 축으로 보는가" 의 값이고, 적용 축은 콘텐츠 캔버스가 소유하는 "지금 렌더 · 입력 · 파생이 쓰는 축" 이다. 둘이 다른 구간은 유효 축이 바뀐 뒤 방향 전환 writer 가 적용 축과 변환을 함께 바꾸기 전까지뿐이다(§15.2). 캔버스는 적용 축으로 스코프 공유 의존의 축별 접근자(`viewportCalculatorFor` · `inputCoordinateResolverFor`)에서 그 축의 산출점 인스턴스를 얻어 본문 전체가 쓰고, 축에 따라 달라지는 파생값(누적 콘텐츠 치수 · 맞춤 상자 · 문서 교차축 최대 길이 · 가시 페이지 · 현재 페이지 · 커서 추종 키 · 페이지 원점)은 적용 축을 기억 키에 넣어 축이 바뀌면 다시 산출한다. 입력 어댑터는 적용 축의 역변환 산출점을 받는다(§15.1).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:EditorScreen` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorToolState.kt:InputModeSaver` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:appliedAxis` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorViewportArbiter.kt:axisSwitchFollowMark` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorContent` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorToolState.kt:PenConfigSaver` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorViewportArbiter.kt:EditorViewportArbiter` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorViewportArbiter.kt:ViewportDocumentState` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorToolState.kt:rememberEditorToolState` · `app/src/main/java/com/starpiece/docunote/application/library/ViewportAnchorController.kt:ViewportAnchorController` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ToolbarPanel.kt:ToolbarPanel` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/InkPreviewLayer.kt:InkPreviewLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:TapChain` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorFocusEntry.kt:rememberEditorFocusEntry`

### 11.2 하향과 상향 [계약]

- 상태는 Editor 화면이 구독해 값으로 내려 보내고, 사용자 입력은 콜백으로 올라온다. 툴바 탭 · 페이지 패널 · 대화상자 · 메뉴 Composable 은 ViewModel 을 받지 않는다. ViewModel 을 직접 받는 하위는 셋이다 — 콘텐츠 캔버스(편집 세션 묶음 `EditorCanvasSession` — 편집 · 손글씨 · 도형 · 이미지 ViewModel 과 element 조작 묶음 · 올가미 선택 controller · 렌더 · 산출 협력자, 콜백 시점 최신값 읽기와 하위 레이어 결선), 잉크 미리보기 레이어(손글씨 ViewModel — 라이브 획 · 지우개 커서를 레이어 안에서 구독), 입력 어댑터(편집 · 손글씨 · 도형 ViewModel — 액션 실행).
- 장수명 효과와 포인터 입력 코루틴이 읽는 값(문서 · 커서 · 입력 모드 · 선택 fragment · IME 세션 활성 · 되돌림 요청 · LayoutEngine · 지우개 끝 설정 등)은 `rememberUpdatedState` 홀더를 거쳐 읽는다. 입력 어댑터에 넘기는 문서도 이 홀더를 역참조하는 provider 다([ADR-0024](../../Decisions/ADR-0024-gesture경로document신선도의provider승격.md)). 뷰포트 변환 · viewport 크기 · 변환 원점도 입력 어댑터에는 provider 로 넘기고 포인터 입력 키에 넣지 않는다 — 키가 바뀌면 진행 중 gesture 가 재시작된다.
- 이미지 배치 모드의 입력 결선은 Editor 화면의 인자 하향이 아니라 콘텐츠 캔버스 안에서 이뤄진다 — 캔버스가 받은 이미지 ViewModel 과 LayoutEngine 홀더로 입력 어댑터에 배치 모드 provider 와 배치 콜백 3종(고스트 · 고스트 거두기 · 확정)을 넘긴다. provider 는 대기 이미지를 호출 시점에 읽고, 고스트 · 확정 콜백은 LayoutEngine 홀더를 호출 시점에 읽어 현 편집 세대 엔진을 이미지 ViewModel 에 인자로 넘긴다 — 포인터 입력 코루틴은 콜백을 시작 시점 값으로 잡으므로 람다 캡처로는 세대가 바뀐 엔진을 받지 못한다. 이미지 ViewModel 은 엔진을 보관하지 않는다([Image Spec](../image/docunote-image-spec.md) §4.1).
- 요청 채널은 "요청 state 하향 + 처리 콜백 상향" 이다. 페이지 점프 요청은 Editor 화면이 소유하고 처리 통지를 받아 비운다. 되돌림 노출 요청은 편집 ViewModel 이 소유하고 처리 통지를 ViewModel 메서드로 넘겨 비운다. 현재 페이지는 콘텐츠 캔버스가 파생해 올려 보낸다(§15.4). 채널 프로토콜은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §16.3 · §23.1 이 규정한다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:currentDocument` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:EditorInputLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/InkPreviewLayer.kt:InkPreviewLayer` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:onRevealHandled` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:currentLayoutEngine`

---

## 12. 명령 경로와 허브 [계약]

코드 대응(대표 앵커 — 명령 단일 관문 · Editor 화면): `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:dispatch` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:EditorScreen`

### 12.1 입력 경로 [계약]

| 경로 | 결선 | 도착 |
|---|---|---|
| 하드웨어 키 | 공통 조상 Box → 배치 모드 Esc → element 경로 키(element 선택 · 최신 element 클립 — `ElementEditActions`, [Editor Spec](../editor/docunote-editor-spec.md) §38.6) → 비활성 세션 키 처분 → `handleEditorPreviewKey` | `dispatch` · 페이지 점프 요청(명령이 아니다 — §15.2) · 클립보드 host · IME coordinator 의 조합 확정 · 버퍼 초기화(§13.4) |
| IME | IME 통로 필드 값 변경 → IME coordinator | 판정이 dispatch 일 때만 `dispatch`([Editor Spec](../editor/docunote-editor-spec.md) §2.3.3) |
| 포인터 | 입력 어댑터 → 제스처 엔진 판정 → 액션 실행 | `dispatch` · 손글씨 · 도형 ViewModel · element 조작 묶음 · 뷰포트 writer · 배치 콜백(이미지 ViewModel 배치 API — §11.2) — 액션별 실행처는 [Gesture Spec](../gesture/docunote-gesture-spec.md) §7.1 |
| 툴바 | 탭 입력 → 툴바 패널 → Editor 화면 허브(§12.2) | `dispatch` · 내부에서 dispatch 하는 ViewModel 메서드 · IME coordinator 의 조합 구간 서식 적용(서식 · 크기 · 색 허브가 조합 중일 때 — §13.4) · IME coordinator 의 재기준선 dispatch(정렬 · 줄 간격 허브 — §13.4) · 보조 ViewModel 메서드 · Editor 화면 지역 상태 · 앱 수명 보유자(최근 사용 색 기록 — 기록 콜백은 허브를 거치지 않고 호스트 파라미터가 툴바 패널로 통과한다) |
| 컨텍스트 메뉴 | 메뉴 항목 → Editor 화면 허브 | 클립보드 host · `dispatch` · 선택 접기 · 보조 ViewModel 메서드 |
| 앱 바 | 호스트 결선 | 편집 ViewModel `undo` · `redo`(내부 dispatch) · 즉시 저장 · PDF 내보내기 |
| 클립보드 host | Activity 구현(§4.5) | `dispatch` · 흐름 조각 붙여넣기 준비 `pasteFragment`(적용은 편집 화면 수집 → 허브, §12.2) |

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorKeyRouting.kt:handleEditorPreviewKey` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeInputCoordinator.kt:onImeValueChange` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:EditorInputLayer` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:undo` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:redo`

### 12.2 명령 허브 [계약]

여러 표면이 합류하는 동작은 Editor 화면이 기억하는 명령 허브 `EditorCommandHub` 의 메서드로 한 번 정의해 표면에 넘긴다. 허브는 Compose 에 의존하지 않는 클래스다 — 화면이 composition 에서 읽어 둔 값(배치 모드 여부 · 표시 중인 기준 페이지 설정 · 메뉴 신호 · 선택 element)은 메서드 인자로 받고, 호출 순간의 값이 필요한 상태(도구 상태 · ViewModel 흐름 값)만 허브가 그 자리에서 읽는다.

| 허브 | 합류 표면 | 동작 |
|---|---|---|
| element 삭제 | element 메뉴 | 삭제 라우터(§12.3)가 고른 쪽 ViewModel 의 선택 삭제를 부른 뒤 두 ViewModel 의 메뉴 신호를 모두 지운다 |
| element 자르기 | element 메뉴 | 이미지 crop 편집에 들어간 뒤 두 메뉴 신호를 지운다 |
| element 순서 조정 | INSERT 탭 "순서" · element 메뉴 | 두 ViewModel 의 선택 순서 조정을 모두 부른다(선택이 없는 쪽은 무동작). 메뉴 경로만 이어서 두 메뉴 신호를 지운다 |
| element 메뉴 닫기 | element 메뉴 밖 tap · back | 두 메뉴 신호를 지운다 |
| element 잘라내기 · 복사 · 붙여넣기 · 삭제 | element 메뉴(잘라내기 · 복사) · 묶음 메뉴 · 올가미 붙여넣기 메뉴 · Caret 메뉴 붙여넣기 · element 경로 키 | 허브가 아니라 Editor 화면이 기억하는 element 편집 실행 `ElementEditActions` 가 한다 — 선택 대상(묶음 우선, 아니면 단일)을 가르고 element 클립보드 controller 의 복사 · 붙여넣기와 올가미 controller 의 삭제를 부른다. 단일 선택 삭제는 element 삭제 허브와 같은 함수(`deleteSelectedElement`)다. 붙여넣기 결과 선택은 올가미 모드 전환이 선택 수명 정책에 반영된 뒤 적용한다(§12.4 · [Editor Spec](../editor/docunote-editor-spec.md) §38.5) |
| 올가미 도구 · 종류 필터 | DRAW 다섯째 도구 · 필터 칸 | 배치 모드면 취소하고 입력 모드를 올가미로 바꾼 뒤 IME 세션을 끈다(이미 올가미 모드면 무동작). 필터 칸은 토글 함수(`toggledLassoKinds` — 마지막 하나는 끄지 않는다)로 도구 상태를 바꾼다 |
| 텍스트 메뉴 항목 | 텍스트 메뉴 | 잘라내기 · 복사 · 붙여넣기 · 삭제는 클립보드 host 로, 전체 선택은 `SelectPageText` dispatch 로 간다 — 단 붙여넣기는 먼저 element 붙여넣기 갈래(허브 인자 `elementPasteAtCaret` — Caret 메뉴에서 element 클립이 최신이면 누른 점에 element 를 붙인다)를 묻는다. 전체 선택이 아니면 이어서 선택을 접는다 |
| 준비된 붙여넣기 적용 | 편집 화면의 준비 수집(`preparedPastes` — 허브와 ViewModel 을 열쇠로 한 수집, 허브가 다시 만들어지면 수집도 새 허브로) | 조합 확정 → `applyPreparedPaste` → IME 버퍼 초기화 — 키 경로의 클립보드 동작과 같은 IME 규율([Editor Spec](../editor/docunote-editor-spec.md) §37.4 · [ADR-0295](../../Decisions/ADR-0295-수식이든조각의붙여넣기는작업스레드에서준비하고메인에서적용한다.md)) |
| 텍스트 메뉴 닫기 | 텍스트 메뉴의 닫기 요청 | 선택을 접는다. 텍스트 메뉴는 밖 tap 으로 스스로 닫히지 않아(§14.4) 이 요청은 실사용 경로에서 발화하지 않는다. back 은 이 허브를 거치지 않고 back 처리기가 같은 선택 접기를 직접 부른다(§4.4) |
| 서식 토글 | HOME 굵게 · 기울임 · 밑줄 · 취소선 | 탭이 올린 (토글 종류, 값)을 그 토글 필드 하나만 채운 패치(`TextFormatToggle.patch`)로 만들어 툴바 서식 라우팅 `applyToolbarTextFormat` 에 넘긴다 — 조합 중이면 조합 중인 글자에 바로 적용되고(coordinator 의 조합 구간 적용 — [Editor Spec](../editor/docunote-editor-spec.md) §4.3.3.5), 아니면 `ApplyTextFormat` 으로 dispatch 된다. 값은 툴바에 보이는 켜짐 여부의 반대다. 선택 범위가 있으면 범위 안 텍스트의 그 필드만 바뀌고 다른 문자 서식(글꼴 · 크기 · 색 · 나머지 토글)은 보존된다. 섞인 범위는 꺼짐으로 보이므로 누르면 범위 전체가 켜진다([Editor Spec](../editor/docunote-editor-spec.md) §11.4, [ADR-0187](../../Decisions/ADR-0187-선택범위서식의툴바표시와혼합규칙.md)) |
| 글자 크기 · 글자 색 | HOME | 그 필드 하나만 채운 패치를 `applyToolbarTextFormat` 에 넘긴다 — 서식 토글과 같은 두 갈래(조합 중이면 조합 구간, 아니면 `ApplyTextFormat`). 팔레트 창에서 고른 색은 창이 열릴 때 조합이 먼저 확정되므로 언제나 `ApplyTextFormat` 갈래다([Editor Spec](../editor/docunote-editor-spec.md) §4.3.3.5, [ADR-0192](../../Decisions/ADR-0192-IME조합갱신의단일대체명령과조합중서식변경의조합구간즉시적용.md)) |
| 문단 정렬 | HOME 정렬 버튼 4종 | `ApplyParagraphFormat(alignment)` 를 IME coordinator 의 재기준선 dispatch(`dispatchTextNeutral`)로 보낸다 — 조합 중이어도 조합이 이어진다([Editor Spec](../editor/docunote-editor-spec.md) §4.3.3.5). 탭은 꺼진 버튼을 누를 때만 올린다(켜진 버튼 = 범위 문단이 모두 그 값, [Editor Spec](../editor/docunote-editor-spec.md) §11.4.5) |
| 문단 줄 간격 | HOME 줄 간격 칸 · 프리셋 메뉴 | `ApplyParagraphFormat(lineSpacing)` 을 정렬과 같은 재기준선 dispatch 로 보낸다 — 탭은 현재 값과 다른 값일 때만 올린다. 칸은 완료 · focus 상실에서 확정하고(숫자가 아니면 표시값 복귀, 0.5 ~ 5.0 · 0.01 단위로 접음), 칸이 focus 를 쥔 동안 양보를 걸어 문서 텍스트 선택이 확정 대상으로 남는다 |
| 도형 도구 | INSERT | 배치 모드면 먼저 배치를 취소한다. 도형 그리기 모드에서 같은 도구를 다시 고르면 입력 모드를 텍스트 입력으로 되돌린다(도구는 유지). 아니면 도구를 정하고 입력 모드를 도형 그리기로 바꾼 뒤 IME 세션을 끈다 |
| 도형 · 이미지 스타일 | INSERT | 스타일 라우터(§12.3)가 고른 대상에 적용한다 |
| crop 토글 · 이미지 삽입 | INSERT | crop 편집 진입 · 커밋 / 시스템 이미지 선택기(§18.4)의 결과를 이미지 ViewModel 의 배치 준비(`prepareImagePlacement`)에 넘긴다 — 문서는 바뀌지 않고 배치 모드가 열린다. 삽입은 사용자가 캔버스를 누르고 떼는 확정이 한다([Image Spec](../image/docunote-image-spec.md) §12). 고른 이미지를 받아들이지 못하면 배치 모드가 열리지 않고 Snackbar 로 알린다(§18.3) |
| 새 페이지 · 페이지 삭제 | INSERT | `insertNewPageAfterCurrentPage`(하이라이트 페이지의 소유 PermanentPage chain 뒤) / 버튼 tap 시점의 `deletePageTarget` 을 스냅숏해 비어 있으면 `deletePage(대상, 화면 유지 앵커)` 를 즉시, 아니면 그 스냅숏으로 삭제 확인 대화상자(§18.2)를 연다 — 대상은 사이드바 하이라이트 페이지다(§18.5 · [ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md)) |
| 페이지 설정 | LAYOUT | 표시 중인 페이지 설정(하이라이트 페이지의 소유 PermanentPage)을 기준값으로 `applyPageSettingsToCurrentPage(기준값, 새 값, 화면 유지 앵커)` 를 부른다 — 기준값은 합성 시점에 고정한 값이고, 앵커는 dispatch 직전 캔버스 provider 로 캡처한다(§15.2 · [Renderer Spec](../renderer/docunote-renderer-spec.md) §24.8) |
| 의도 채널 · 모드 · 펜 | LAYOUT 여백 프리셋 · DRAW | Editor 화면 지역 상태를 갱신한다(§17.3) — dispatch 없음. 펜 설정 변경 · 손가락-펜 전환은 배치 모드면 먼저 배치를 취소한다. 올가미 모드에서 펜 설정을 바꾸면(펜 · 지우개 버튼) 입력 모드를 텍스트 입력으로 돌린다 — 도형 도구 무장 중의 펜 설정 변경은 입력 모드를 건드리지 않는다 |
| 수식 넣기 | INSERT "수식 넣기" | Editor 화면이 직접 결선한다(허브 메서드 아님) — 입력 모드가 텍스트 입력이 아니면 텍스트 입력으로 돌린 뒤, 선택이 수식 1 자와 정확히 같으면 그 수식의 재편집, 아니면 새 수식으로 수식 편집 패널을 연다(열 때의 세션 활성을 넘긴다 — [Editor Spec](../editor/docunote-editor-spec.md) §35.7) |
| 탭 전환 | 툴바 패널 | 선택을 접는다 — 배치 모드는 유지한다 |

문서를 바꾸는 허브는 전부 `dispatch` 또는 내부에서 dispatch 하는 ViewModel · controller 메서드에 도달한다(UI-INV1). 명령의 의미는 [Editor Spec](../editor/docunote-editor-spec.md)(서식 §4.3 · 페이지 §8 · 텍스트 메뉴 §24.4 · 전체 선택 §24.8 · 순서 조정 §28)과 [Shape Spec](../shape/docunote-shape-spec.md) · [Image Spec](../image/docunote-image-spec.md) 이 소유한다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorCommandHub.kt:EditorCommandHub` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorCommandHub.kt:onPreparedPaste` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorCommandHub.kt:onSelectedElementDelete` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorCommandHub.kt:onSelectedElementCrop` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorCommandHub.kt:onSelectedElementReorder` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorCommandHub.kt:onSelectedElementMenuReorder` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorCommandHub.kt:onSelectedElementDismiss` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorCommandHub.kt:onTextContextMenuAction` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorCommandHub.kt:onTextContextMenuDismiss` · `app/src/main/java/com/starpiece/docunote/domain/editor/TextFormatToggle.kt:patch` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ToolbarTextFormatRouting.kt:applyToolbarTextFormat` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:insertNewPageAfterCurrentPage` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:deletePage` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:applyPageSettingsToCurrentPage` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:EditorScreen`(준비된 붙여넣기 수집)

### 12.3 스타일 · 삭제 라우터 [계약]

| 라우터 | 입력 | 결과 |
|---|---|---|
| `resolveShapeStyleTarget` | 선택 도형 | 있으면 선택 element — 선택 도형의 스타일을 교체하는 명령 dispatch. 없으면 다음 그리기 — 도형 ViewModel 의 기본 스타일 갱신(dispatch 없음) |
| `resolveImageStyleTarget` | 선택 이미지 | 있으면 선택 element — 선택 이미지의 스타일 교체. 없으면 무동작 |
| `resolveSelectedElementDeleteTarget` | 도형 · 이미지 메뉴 신호 | 도형 신호가 있으면 도형, 아니면 이미지 신호가 있으면 이미지, 둘 다 없으면 없음. element 메뉴 항목 목록도 같은 판정으로 고른다. 삭제 실행은 `deleteSelectedElement`(라우터 판정 → 그쪽 ViewModel 선택 삭제 → 두 메뉴 신호 지움) 한 함수이고 element 삭제 허브와 element 편집 실행(잘라내기 · 키 삭제 — 메뉴 신호가 없으면 선택 id 로 신호 값을 만든다)이 함께 쓴다 |

패널 표시값(`resolvePanelShapeStyle` · `resolvePanelShapeType` · `resolvePanelImageStyle`)과 라우팅 판정은 한 번 구독한 같은 선택 element 값에서 파생된다 — 표시와 적용 대상이 갈라지지 않는다. 스타일 패널 표시값 파생의 정본은 [Editor Spec](../editor/docunote-editor-spec.md) §11.5 다. 라우터는 Compose 에 의존하지 않는 순수 함수다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/SelectedShapeStyleRouter.kt:resolveShapeStyleTarget` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/SelectedShapeStyleRouter.kt:resolvePanelShapeStyle` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/SelectedImageStyleRouter.kt:resolveImageStyleTarget` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/SelectedImageStyleRouter.kt:resolvePanelImageStyle` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/SelectedElementDeleteRouter.kt:resolveSelectedElementDeleteTarget` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/SelectedElementMenuAction.kt:selectedElementMenuActionsFor`

### 12.4 선택 수명의 결선 [계약]

텍스트 선택 · element 선택 · 메뉴의 상호 소거는 선택 수명 정책 `SelectionLifecyclePolicy`(관측별 처분 메서드)와 그 효과 열 `SelectionLifecycleEffects`(Editor 화면이 부른다), 허브가 결선한다. 소거 트리거의 행동 계약은 [Editor Spec](../editor/docunote-editor-spec.md) §24.5 가 규정한다.

| 관측 | 처분 |
|---|---|
| 도형 · 이미지 선택 id 의 변화로 element 선택 성립 | 텍스트 선택 · 메뉴 접기 |
| 비어 있지 않은 텍스트 선택 성립 | element 선택 모두 해제([ADR-0115](../../Decisions/ADR-0115-비collapsed텍스트선택성립시element선택대칭해제.md)) |
| element 메뉴 신호 성립 | 텍스트 선택 · 메뉴 접기 |
| 입력 모드 변화 | 직전 모드가 올가미이고 새 모드가 아니면 올가미 묶음 선택과 element 선택을 함께 해제(정책이 직전 모드를 기억한다). 텍스트 입력이 아닌 모드로 들어가면 element 선택 해제(`ModeSelectionGuard`), 방향과 무관하게 텍스트 선택 접기. 같은 효과 안에서 이어 모드 반영 콜백(`onInputModeApplied`)을 부른다 — element 편집 실행이 미뤄 둔 붙여넣기 결과 선택을 여기서 적용해 진입 해제에 풀리지 않는다 |
| 도형 그리기 완결 횟수(`ShapeViewModel.completedDrawings`)가 늘고 입력 모드가 도형 그리기(`ShapeToolRelease.shouldRelease`) | 입력 모드를 텍스트 입력으로 되돌린다 — 완결(확정 · 너무 작음 폐기 · 확정 실패 복귀)만 해당하고, 취소(두 번째 손가락 · 시스템 터치 취소 · 입력 코루틴 취소)는 도형 도구 무장을 남긴다([ADR-0210](../../Decisions/ADR-0210-도형도구1회성무장의그리기완결소비와취소유지.md)) |
| 툴바 탭 전환 | 텍스트 선택 접기 |
| 이미지 배치 모드 진입(대기 이미지가 없다가 생김) | element 선택 모두 해제 · 텍스트 선택 접기 · 입력 모드가 텍스트 입력이 아니면 텍스트 입력으로 되돌린다. 배치 모드가 끝날 때는 아무것도 하지 않는다 — 확정 직후 선택된 새 이미지를 지우지 않는다([Image Spec](../image/docunote-image-spec.md) §12.3) |
| back(메뉴 신호가 있을 때만) | element 메뉴 닫기 · 텍스트 선택 접기(§4.4) |
| 앱 전환 | 텍스트 선택 접기(§9.5) |

선택 접기는 편집 ViewModel `collapseSelectionIfActive`(caret 메뉴 신호를 지우고, 선택이 비어 있지 않으면 `CollapseSelection` 을 dispatch)이고, element 선택 해제는 element 조작 묶음의 `deselectAll` 이다. 해제는 편집 dispatch 를 내지 않으므로 두 방향의 효과가 서로를 되먹이지 않는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SelectionLifecyclePolicy.kt:SelectionLifecyclePolicy` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SelectionLifecyclePolicy.kt:SelectionLifecycleEffects` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:collapseSelectionIfActive` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/element/ElementControllerSet.kt:deselectAll` · `app/src/main/java/com/starpiece/docunote/presentation/input/ModeSelectionGuard.kt:shouldDeselectOnEnter` · `app/src/main/java/com/starpiece/docunote/presentation/input/ShapeToolRelease.kt:shouldRelease`

---

## 13. IME 연동의 배치 [계약]

코드 대응(대표 앵커 — IME coordinator · Editor 화면): `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeInputCoordinator.kt:ImeInputCoordinator` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:EditorScreen`

IME 판정과 불변식은 [Editor Spec](../editor/docunote-editor-spec.md) §2.3.3(값 변경 판정 사슬) · §9.3(조합 확정 가드) · §18(focus · IME 세션) · §25(배치 경계 · 버퍼 정합) · §31(IME 대체 · 조합 구간 서식 적용) · §32(조합 구간 표지)가 규정한다. 본 절은 그 구성 요소를 누가 어디에 보유하고 어디서 결선하는지를 규정한다.

### 13.1 구성 요소와 소유 [계약]

| 요소 | 소유 · 위치 | 결선 |
|---|---|---|
| IME coordinator(조합 버퍼의 단일 소유자) | Editor 화면 composition 의 `remember` — ViewModel 이 아니다 | 주입 람다 셋 — 명령 dispatch(편집 ViewModel `dispatch`) · 조합 상태 통지(`notifyComposingStateChanged`) · 모델 관측(커서 · 문서 버전 · 커서 앞 텍스트 창) |
| IME 통로 필드 | Editor 화면 Box 안 Row 의 형제(§10.2) | 값 = coordinator 버퍼, 값 변경 → coordinator, 읽기 전용 = IME 세션 비활성, 1 dp · 투명, focus 요청자와 focus 변화 관측 부착 |
| composition 이탈 시 조합 확정 | Editor 화면 | 열린 조합을 확정하는 dispose 효과 |
| 조합 범위 도출 | Editor 화면 본문 `EditorScreenBody`(IME 통로 필드와 같은 재구성 범위) | coordinator 의 읽기 전용 질의(조합 중인 글자의 모델 범위 — 조합 중 서식 적용과 같은 판정)를 버퍼 · 문서 · 커서가 바뀔 때만 다시 불러 콘텐츠 캔버스에 하향한다(§14.2 조합 구간 표지 레이어 · [Editor Spec](../editor/docunote-editor-spec.md) §32) |

coordinator 가 composition 수명이므로 Activity 재생성에서 조합 버퍼는 리셋된다(UI-INV5). 호스트의 앱 바는 coordinator 에 닿지 않는다(§13.4).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:imeCoordinator` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeBufferGuards.kt:IME_PRECEDING_TEXT_WINDOW` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorImeSession.kt:ComposingFinalizeOnDisposeEffect` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:notifyComposingStateChanged` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeInputCoordinator.kt:composingRange`

### 13.2 focus 결선 [계약]

- 첫 합성에서 IME 통로 필드에 focus 를 요청한다.
- 재획득 효과는 필드가 focus 를 잃었고 편집형 양보 카운터가 0 이면 다시 요청한다([Editor Spec](../editor/docunote-editor-spec.md) §18.1 · [ADR-0022](../../Decisions/ADR-0022-Editor기본focus재획득의편집형양보조건화.md)).
- 편집형 양보 카운터는 편집 진입 호스트의 focus 진입 홀더에 있고(Editor 화면이 같은 홀더를 받아 쓴다), 툴바 패널의 양보 신호 콜백으로 여백 · 용지 mm 필드와 HOME 줄 간격 칸(focus 실전이형), 색상 팔레트 모달 창(열린 동안 내내 — 컴포지션 수명형)의 양보를 받고, 수식 편집 패널 창(컴포지션 수명형)의 양보는 콘텐츠 캔버스의 패널 결선 묶음이 같은 카운터에 올린다([Editor Spec](../editor/docunote-editor-spec.md) §18.2). 두 모달 창이 열린 동안 키 · IME 는 그 창이 받는다 — Activity window 의 키 라우팅 전제의 명시 예외다([Editor Spec](../editor/docunote-editor-spec.md) §18.3 · §18.9).
- IME 세션 활성 전이 효과가 활성이 composition 에 반영된 뒤 필드에 focus 를 요청한다([Editor Spec](../editor/docunote-editor-spec.md) §18.3 · [ADR-0118](../../Decisions/ADR-0118-IME세션활성전이의지연focus요청과편집재개tap의서식의도보존.md)).
- 편집 진입 호스트의 Scaffold(앱 바 + Editor 화면)는 focus 그룹이다. Compose focus 가 빈 상태의 첫 진입을 재획득과 같은 판정식으로 배정한다 — 양보가 없으면 IME 통로 필드로 그 자리에서, 양보가 있으면 진입을 취소한다. 하드웨어 키로 터치 모드를 벗어난 뒤 편집형 필드가 focus 를 비울 때 앱 바 버튼이 focus 를 받지 않게 한다([Editor Spec](../editor/docunote-editor-spec.md) §18.1 · [ADR-0196](../../Decisions/ADR-0196-편집창focus진입의IME기본소유자리다이렉트.md)).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorImeSession.kt:ImeFocusReclaimEffect` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorImeSession.kt:shouldReclaimImeFocus` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/EditableFocusClaimState.kt:EditableFocusClaimState` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/EditableFocusClaimModifier.kt:editableFocusClaim` · `:EditableFocusClaimHold` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorFocusEntry.kt:EditorFocusEntry` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorFocusEntry.kt:editorFocusEntryRedirect`

### 13.3 IME 세션 상태와 트리거 결선 [계약]

IME 세션 활성 상태는 Editor 화면이 기억하는 IME 세션 상태기계 `ImeSessionController` 의 `active` 이며 쓰는 경로는 그 메서드 둘(활성화 `activate` · 비활성화 `deactivate` — 전이 트리거를 인자로 받는다)뿐이다. 관측 효과는 효과 열 `ImeSessionEffects` 가 한 자리에서 정해진 순서로 두고, 효과마다 상태기계의 관측 메서드를 부른다. 비활성화는 조합 확정 → 선택 접기(편집형 양보 획득 트리거는 건너뛴다) → 상태 쓰기 순서다. 상태 값은 콘텐츠 캔버스(caret 게이트)와 입력 어댑터(최신값 provider)에 하향한다. 전이 트리거는 11종이고 결선 위치는 다음과 같다.

| 트리거 | 방향 | 결선 위치 |
|---|---|---|
| 페이지 안 텍스트 tap | 활성 | 캔버스의 tap 통지 콜백 — 활성화 · 소프트 키보드 표출 요청 · 버퍼 초기화 |
| long-press · 다중 tap 단위 선택 | 활성 | 캔버스의 텍스트 선택 dispatch 완료 콜백 — 버퍼 초기화 · 활성화 |
| 수식 편집 패널 닫힘 | 활성 | 패널 보유자의 닫힘 완료 사건을 화면이 상태기계의 `onFormulaPanelClosed` 로 전한다 — 재개 요청이면 재개 대기를 세우고 아니면 남은 대기를 내린다. 켜는 판정은 상태기계 안 한 술어(대기 ∧ 양보 해제 처분 완료 ∧ 활동 창 focus ∧ 활동 창 키보드 내려감)이고, 효과 열의 세 관측(키보드 가시성 수집 — 하강 처리 직후 · 양보 관측 — 선택 접기 직후 · 활동 창 focus 수집)이 각자 처분 뒤 같은 호출에서 판정한다. 그래서 패널 창 제거의 키보드 하강은 언제나 재개보다 먼저 처리된다. 켰으면 효과 열 콜백이 소프트 키보드 표출 요청 · 버퍼 초기화를 한다. 대기는 켬 · `ON_PAUSE` · 다른 트리거의 활성 · 재개 요청이 아닌 닫힘에서 내린다 — 앱 전환은 세션을 되살리지 않는다([Editor Spec](../editor/docunote-editor-spec.md) §18.8 · [ADR-0291](../../Decisions/ADR-0291-수식편집패널이앱안에서닫히면연시점에켜져있던문서입력세션을다시켠다.md)) |
| 도형 도구 선택 | 비활성 | 도형 도구 허브(§12.2) |
| 올가미 도구 선택 | 비활성 | 올가미 도구 허브(§12.2) |
| 페이지 밖 tap | 비활성 | 캔버스의 페이지 밖 tap 콜백 |
| element 선택 · 조작 release | 비활성 | (선택 있음 · 조작 없음) 관측 효과 — 선택은 도형 · 이미지 선택 id 와 올가미 묶음 선택, 조작은 도형 · 이미지 조작 mode 와 묶음 이동 중(둘 다 화면이 파생 상태로 읽어 끄는 프레임마다 재구성하지 않는다) |
| 손글씨 스트로크 · 지우개(2종) | 비활성 | 손글씨 ViewModel 의 획 놓음 횟수 · 지우개 커서 소멸 횟수가 직전 관측값보다 느는 것을 각각 관측하는 효과 — 첫 composition 의 값은 기준점이라 발화하지 않는다. 판정으로 거둔 획 · 커서는 횟수를 늘리지 않는다(세는 규칙은 [Handwriting Spec](../handwriting/docunote-handwriting-spec.md) §4.3) |
| 소프트 키보드 하강 | 비활성 | IME 인셋 애니메이션 목표값 관측 효과 — 인셋 값은 snapshot 흐름 안에서만 읽어 인셋 프레임마다 재구성하지 않는다 |
| 편집형 양보 획득 | 비활성 | 양보 카운터 관측 효과 — 카운터가 0 으로 돌아왔을 때 세션이 비활성이면 선택을 접는다 |
| 앱 전환 | 비활성 | 수명주기 `ON_PAUSE` 관측 |

전이의 의미와 불변식은 [Editor Spec](../editor/docunote-editor-spec.md) §18.8 · [ADR-0105](../../Decisions/ADR-0105-IME세션활성축도입과focus유지세션토글HW무판독페이지밖tap종료.md) 이 규정한다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorImeSession.kt:ImeSessionController` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorImeSession.kt:activate` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorImeSession.kt:deactivate` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorImeSession.kt:ImeSessionEffects` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorImeSession.kt:ImeSessionTrigger`

### 13.4 조합 확정과 버퍼 초기화의 결선 지점 [계약]

| 진입점 | 결선 |
|---|---|
| 하드웨어 키 | 이동 · 제어 키(방향키 · Backspace · Delete · Enter 계열, Ctrl 없는 Home · End)는 처리 전에 조합을 확정한다([Editor Spec](../editor/docunote-editor-spec.md) §9.3). 되돌리기 · 다시 실행 · 전체 선택 단축키는 확정 → dispatch → 버퍼 초기화, 잘라내기 · 붙여넣기는 확정 → 클립보드 host → 초기화이고 복사는 둘 다 없다. 그 밖의 명령 키는 dispatch → 초기화, 페이지 이동 키는 둘 다 없다. 편집형 필드가 focus 를 쥔 동안의 처분은 [Editor Spec](../editor/docunote-editor-spec.md) §18.4 |
| 텍스트 메뉴 | 전체 선택이면 먼저 확정하고, 복사가 아니면 동작 뒤 초기화한다 |
| long-press · 다중 tap | dispatch 직전 확정, 직후 초기화 |
| 캔버스 tap | `MoveCursor` dispatch 뒤 tap 통지 콜백에서 초기화 |
| IME 세션 비활성화 | 확정 |
| 앱 바 되돌리기 · 다시 실행 | 결선 없음 — 편집 ViewModel `undo` · `redo` 만 부른다(조합 중인 경우의 귀결은 [Editor Spec](../editor/docunote-editor-spec.md) §10.2.3) |
| 툴바 서식 · 크기 · 색 | 확정 · 버퍼 초기화 결선은 없다. 조합 중이면 coordinator 의 조합 구간 서식 적용(`applyFormatToComposition`)에 결선된다 — 조합을 끊지 않고 조합 중인 글자에 서식을 입힌 뒤 재기준선만 다시 잡는다(buffer 무쓰기 — [Editor Spec](../editor/docunote-editor-spec.md) §31 I-EE12) |
| 툴바 문단 정렬 · 줄 간격 | 확정 · 버퍼 초기화 결선은 없다. 조합 여부와 무관하게 coordinator 의 재기준선 dispatch(`dispatchTextNeutral`)에 결선된다 — 명령을 dispatch 하고 직전 재기준선이 관측과 맞았으면 재기준선만 다시 잡는다(buffer 무쓰기 — [Editor Spec](../editor/docunote-editor-spec.md) §4.3.3.5) |
| 툴바 명령(페이지 · 도형 · 이미지) | 결선 없음 |

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorKeyRouting.kt:handleEditorPreviewKey` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeInputCoordinator.kt:finalizeComposingIfActive` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeInputCoordinator.kt:resetBuffer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/ImeInputCoordinator.kt:applyFormatToComposition`

---

## 14. 콘텐츠 캔버스 레이어 스택 [계약]

코드 대응(대표 앵커 — 콘텐츠 캔버스): `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas`

콘텐츠 캔버스의 레이어 합성 모델(레이어별 책임 · 좌표계)의 정본은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §6.1.1 이다. 본 절은 그 모델 위의 구체 노드 · 레이어 목록 · 마운트 조건을 규정한다.

캔버스는 세 단위로 나뉜다 — 캔버스 본문(상태 수집 · 파생 · viewport 노드 · 입력 어댑터 · 메뉴 host · 배치 안내 배너), 콘텐츠 레이어 `EditorContentLayers`(변환 노드와 그 안의 노드 · 시각 레이어 — 자기 재구성 스코프), 효과 단위 둘(뷰포트 writer 효과 `EditorViewportWriterEffects` — §15.2, 등록 효과 `EditorCanvasRegistrations` — 상주 통지 · 원본 보존 · 스포이드 그림 공급 · 현재 페이지 상향 · 화면 유지 앵커 공급 · 이탈 캡처). 아래 노드 2~5 와 §14.2 의 시각 레이어는 콘텐츠 레이어가 놓는다.

### 14.1 노드 구조 [계약]

1. **viewport 노드** — 콘텐츠 캔버스가 받은 modifier 위에 viewport clip 과 크기 관측을 붙인다(clip 의 소유 — [ADR-0026](../../Decisions/ADR-0026-캔버스콘텐츠의viewport경계클리핑소유.md)). 크기 콜백이 viewport 크기와 초기 배치 기준 크기(폭은 viewport 폭, 높이는 viewport 높이 + IME 추가 축소량 — §10.3)를 함께 갱신한다.
2. **변환 노드** — TopStart 정렬 · 상한 없는 wrap 으로 layout 원점을 viewport 좌상단에 고정하고, 노드 치수를 `graphicsLayerSpec` 이 낸 padded 치수(문서 누적 크기 + 2 × 배율 무관 여백)로 강제하며, 같은 산출의 배율 · 이동 · 변환 원점을 명시 GraphicsLayer 에 써서 그 layer 로 자식을 배치한다(UI-INV2). 치수는 layout 블록이, 배율 · 이동 · 변환 원점은 같은 블록의 배치 단계가 읽는다 — composition 은 변환을 읽지 않고(UI-INV9), pan · pinch 프레임은 같은 layer · 같은 위치의 재배치라 레이아웃 변화 통지가 없다([ADR-0248](../../Decisions/ADR-0248-편집화면뷰포트변환은명시GraphicsLayer속성으로배치단계에서반영한다.md)). 명시 layer 에 속성을 쓰는 곳은 함수 하나이고 clip 을 켜지 않는다.
3. **페이지 chrome 레이어** — 변환 노드의 첫 자식이라 본문 Canvas 아래에 합성된다. 본문 Canvas 와 같은 배치(여백 offset · 누적 콘텐츠 치수를 노드 extent 예산으로 절사한 크기)로 놓여 노드 원점이 콘텐츠 원점이고, 본문 Canvas 와 같은 draw 무효화 격리 layer 를 가진다. 원점을 옮기지 않고 가시 페이지 사각형(배치 dim 과 같은 산출)마다 용지 바로 바깥의 테두리 띠를 그린다 — 두께는 화면 1 px 를 표시 배율로 나눈 content px 라 배율 · pan 위치와 무관하게 늘 화면 1 px 이고 용지 위 콘텐츠를 덮지 않으며, 바깥 띠는 노드 범위 밖에 그려진다. 그림자는 없다. 배율은 변환에서 배율만 파생한 상태(`pageChromeScaleState`)를 그리기 단계에서 읽어, 배율이 바뀐 프레임(pinch)에만 다시 기록하고 pan 프레임에는 다시 기록하지 않는다(본문 Canvas 의 재기록 계기는 그대로). 문서가 아니라 화면 표시 효과라 렌더 파이프라인 밖에 있다([Renderer Spec](../renderer/docunote-renderer-spec.md) §27 · [ADR-0238](../../Decisions/ADR-0238-렌더파이프라인은문서만그리고화면표시효과는형제레이어가그린다.md)).
4. **본문 Canvas** — 콘텐츠 앵커 노드와 같은 배치(여백 offset · 누적 콘텐츠 치수를 노드 extent 예산으로 절사한 크기)로 놓여 노드 원점이 콘텐츠 원점이고, draw 무효화 격리 layer 를 가진다([ADR-0028](../../Decisions/ADR-0028-caret무효화격리철회및소비측단독격리.md)). 원점을 옮기지 않고 `renderViewport` 에 문서 · 가시 페이지 · 화면 매체(원본 조회는 편집 ViewModel 의 `bodies`) · 합성 제외 element(§14.3)를 넘겨 문서(용지 · 본문)를 그린다. 노드 크기와 그리기 입력이 배율 · pan 위치와 무관하고 가시 페이지 목록은 같은 페이지 · 같은 원점이면 같은 인스턴스라, 가시 페이지가 그대로인 pan · 확대에서는 본문을 다시 기록하지 않는다([ADR-0240](../../Decisions/ADR-0240-콘텐츠Canvas재기록은가시페이지집합과문서변경으로한정한다.md)).
5. **콘텐츠 앵커 노드** — 본문 Canvas · 페이지 chrome 레이어와 같은 배치 값을 쓴다. 변환 노드의 여백(viewport 를 최소 배율로 나눈 정수 px — 배율 무관, [ADR-0250](../../Decisions/ADR-0250-편집화면변환노드의여백은viewport를최소배율로나눈값으로배율과무관하게둔다.md))만큼 offset 하고(composition 이 아니라 layout 블록의 측정 람다가 그 값만의 파생 상태를 읽고, 배치 블록은 배치 layer 를 더 만들지 않는 `placeRelative` 만 한다), 크기는 누적 콘텐츠 치수를 노드 extent 예산으로 절사한 값이다. 그 안에 맞춤 상자 측정 앵커 노드(그리지 않는다 — 크기는 상하 배열이면 문서 최대 폭 × 첫 페이지 높이, 좌우 배열이면 첫 페이지 폭 × 문서 최대 높이)와 시각 레이어(§14.2)가 놓인다.
6. **입력 어댑터** — 변환 노드 밖, viewport 노드의 직접 자식이다(화면 px).
7. **컨텍스트 메뉴** 네 종 — viewport 노드 안에서 화면 px anchor 로 연다(§14.4).
8. **이미지 배치 안내 배너** — 배치 모드인 동안만 viewport 노드의 마지막 자식으로 상단 중앙에 내용 크기로 놓인다. 변환 노드 밖이라 zoom · pan 과 무관하게 제자리이고, 입력 어댑터보다 나중 자식이라 자기 영역의 터치를 먼저 받는다(배너 밖은 입력 어댑터가 받는다) — 일시 모드 공용 배너(`compose/components/` — 스포이드 카드와 같은 컴포저블)에 배치 문구 · 취소 라벨을 넘긴다. 문구 · 취소의 정본은 [Image Spec](../image/docunote-image-spec.md) §12.4.

누적 콘텐츠 치수의 원값은 좌표 · pan 경계 · 컬링 · 재배치 트리거가 쓰고, 절사값은 노드 치수 인자에만 쓴다([ADR-0099](../../Decisions/ADR-0099-콘텐츠캔버스노드extent예산절사채택.md) · [Renderer Spec](../renderer/docunote-renderer-spec.md) §21).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorContentLayers.kt:EditorContentLayers` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvasRegistrations.kt:EditorCanvasRegistrations` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/PageChromeLayer.kt:PageChromeLayer` · `app/src/main/java/com/starpiece/docunote/domain/layout/TransformState.kt:graphicsLayerSpec` · `app/src/main/java/com/starpiece/docunote/domain/layout/TransformState.kt:visibleSize` · `app/src/main/java/com/starpiece/docunote/presentation/compose/util/DrawInvalidationIsolation.kt:drawInvalidationIsolation` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/RenderingPipeline.kt:renderViewport` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/ContentCanvasNodeExtentBudget.kt:ContentCanvasNodeExtentBudget` · `app/src/main/java/com/starpiece/docunote/presentation/compose/components/ModeHintBanner.kt:ModeHintBanner`

### 14.2 레이어 z 순서와 마운트 조건 [계약]

| z | 레이어 | 마운트 조건 | 그리는 것 |
|---|---|---|---|
| 본문 Canvas 아래 | 페이지 chrome 레이어 | 항상 | 페이지 테두리(화면 전용 — 용지 바로 바깥 화면 1 px 띠라 흰 용지와 겹치지 않는다) |
| 콘텐츠 앵커 노드 아래 | 본문 Canvas | 항상 | 용지와 텍스트 · 손글씨 · 도형 · 이미지의 committed 본문 |
| 2 | `InkPreviewLayer` | 항상 | 라이브 획 미리보기 · 지우개 커서 — 두 상태를 레이어 안에서 구독한다 |
| 2.5 | `ShapeLayer` | 항상 | 도형 그리기 미리보기 · 선택 도형 chrome · 조작 중 본체. 미리보기 상태와 선택 도형은 캔버스가 State 로 수집해 provider 로 넘기고 레이어가 그리기 단계에서 읽는다(UI-INV9) |
| 2.7 | `ImageLayer` | 항상 | 선택 이미지 chrome · 조작 중 본체 · crop 미리보기 — crop 미리보기의 두 단계 dim(§7.4)이 이 레이어 안에서 그려진다. 2단계 dim 의 바깥 사각형은 배치 dim 과 같은 사각형(누적 콘텐츠 치수 원값 + viewport 여유)이라 아래 레이어 전체를 덮고, 위 레이어(되돌림 강조 · 텍스트 선택 · 핸들 · 조합 밑줄 · caret)는 덮지 않는다 — crop 세션 중에는 element 선택으로 텍스트 선택이 해제되고 IME 세션이 꺼져 있어 위 텍스트 레이어가 그려지지 않는다 |
| 2.71 | `ImagePlacementDimLayer` | 배치 모드(대기 이미지 있음) | 페이지 바깥 1단계 dim(§7.4) — 가시 페이지 사각형 전체(여백 포함)를 뚫는다. 바깥 사각형은 누적 콘텐츠 치수 원값 + viewport 여유에서 직접 잡는다(노드 치수 절사와 무관 — 긴 문서의 주축 끝까지 덮는다) |
| 2.72 | `ImagePlacementGhostLayer` | 위와 같음 — 그리기는 배치 고스트가 있을 때만 | 배치 고스트 — 고스트 페이지 원점으로 옮겨 이미지 렌더러로 반투명하게 그린다([Image Spec](../image/docunote-image-spec.md) §12.4) |
| 2.73 | `LassoSelectionLayer` | 항상 — 그리기는 묶음 선택이 있을 때만 | 묶음 선택 강조(되돌림 강조와 같은 형상 · 색, 피크 알파 고정) · 합집합 잉크 경계 점선 사각형 · 본체 — 이동 중이면 잡은 element 전부(자르지 않음), 멈춰 있으면 고른 획 가운데 페이지 밖에 걸친 획의 기준 페이지 밖 몫만(페이지 사각형 밖 clip — 페이지 안 몫은 본문 Canvas 가 그린다, [ADR-0307](../../Decisions/ADR-0307-고른획의페이지밖몫은묶음선택층이같은잉크로그린다.md)). 층 안 세 노드(본체 · 강조 · 점선)는 원천 페이지 자리에 한 번 그리고 변위는 레이어 이동 값으로만 따른다 — 그리기 람다는 표시 대상 · 두 원본 신호(`originalBitmapEpoch` · `residencyEpoch`) · 점선의 배율만 읽는다([ADR-0302](../../Decisions/ADR-0302-묶음이동미리보기는grab시점기하를한번기록하고레이어이동으로옮기며비용은같은문서단일element끌기대비로판정한다.md)). 선택 · 미리보기는 State 로 수집해 provider 로 넘긴다([Editor Spec](../editor/docunote-editor-spec.md) §38.7) |
| 2.74 | `BoundaryHighlightLayer` | 항상 — 그리기는 막힌 변이 있거나 옅어지는 동안만 | 경계 막힘 하이라이트 — 막힌 변의 접촉 구간 주변 네온(용지 밖에 구간까지 거리로 옅어지는 빛, 구간 양 끝은 둥글게, 모서리는 이어서)과 풀린 뒤 짧은 페이드([Editor Spec](../editor/docunote-editor-spec.md) §39.3). 네 막힘 상태(도형 조작 · 도형 그리기 · 이미지 조작 · 올가미 묶음 이동)를 캔버스가 State 로 수집해 provider 로 넘기고, 레이어는 효과(추적기 갱신 — 옅어지는 동안만 프레임 클록) · 그리기 단계에서만 읽는다(UI-INV9). element chrome(2.5 · 2.7)과 끄는 묶음 본체(2.73) 위라 큰 축에서 element 가 덮은 변도 보인다 |
| 2.75 | `RevealHighlightLayer` | 항상 | 되돌림 강조 — 강조가 없으면 그리지 않는다. 입력 모드와 무관하다([ADR-0131](../../Decisions/ADR-0131-되돌림강조의채움페이드형상과시간축Layer소유.md)) |
| 2.76 | `LassoPreviewLayer` | 항상 — 그리기는 진행 중 올가미가 있을 때만 | 진행 중 올가미 점선(소유 페이지 원점 + 위치 합성 함수) |
| 2.8 | `SelectionLayer` | 텍스트 입력 모드 ∧ 선택 fragment 가 있음 | 선택 하이라이트([ADR-0070](../../Decisions/ADR-0070-선택하이라이트렌더의전용레이어귀속과화면엔진세대결속.md)) |
| 2.9 | `SelectionHandleLayer` | 위와 같음 — IME 세션과 무관 | 선택 핸들 |
| 2.95 | `ComposingUnderlineLayer` | 텍스트 입력 모드 ∧ 조합 fragment 가 있음 | 조합 구간 표지 — 조합 중인 글자 아래 줄 박스 아래 끝에 caret 과 같은 색 · 두께의 밑줄([Editor Spec](../editor/docunote-editor-spec.md) §32, [ADR-0193](../../Decisions/ADR-0193-IME조합구간표지의화면전용레이어와caret동형밑줄.md)) |
| 3 | `CursorLayer` | 텍스트 입력 모드 ∧ 커서와 caret 위치가 해상됨 ∧ 선택 fragment 가 없음 ∧ IME 세션 활성 | caret |
| 변환 노드 밖 | `EditorInputLayer` | 항상 | — (포인터 입력) |

- 도형 그리기 모드와 올가미 모드에는 그 모드 전용 레이어가 없다 — 텍스트 입력 전용 네 레이어가 빠질 뿐이다(올가미 두 레이어는 입력 모드와 무관하게 마운트되고, 묶음 선택은 올가미 모드에서만 생긴다).
- 콘텐츠 캔버스의 인자는 18개이고 기본값은 수식 패널 묶음 · `modifier` 둘이다 — 편집 세션 협력자(ViewModel 4종 · element 조작 묶음 · 올가미 선택 controller · 렌더 · 산출 협력자 — 획 렌더러 포함)는 세션 묶음 `EditorCanvasSession` 으로, 펜(올가미 종류 필터 포함) · 세 메뉴(element · 올가미 · 텍스트) · 입력 콜백 · 뷰포트 요청 · 뷰포트 처리 콜백은 각 묶음으로 받는다. 협력자가 빠진 조립은 컴파일되지 않으므로 레이어가 조용히 마운트되지 않는 경로가 없다. Editor 화면(본문)은 묶음마다 그것이 담는 composition 값 전부를 키로 기억해 만든다 — 키가 빠지면 묶음 안 람다가 옛 값에 고착되고, 키 없이 매 구성 새로 만들면 캔버스가 재구성을 건너뛰지 못한다(묶음은 참조 동일성으로 비교한다). 프레임 값(변환 · viewport 크기)은 어느 묶음에도 들지 않는다(UI-INV9).
- 선택 fragment · 조합 fragment 와 caret 위치는 캔버스가 편집 스코프의 LayoutEngine 에 직접 질의해 한 곳에서 산출한다(조합 fragment 는 선택 fragment 와 같은 질의 함수로 조합 범위를 질의한다) — ViewModel 파생 상태를 두지 않는다([Editor Spec](../editor/docunote-editor-spec.md) §24.3). caret 위치는 입력 모드와 무관하게 늘 산출된다(커서 추종 키의 원천 — §15.2).
- chrome 을 그리는 레이어는 배율을 draw 시점에 provider 로 읽는다(§16.2). 도형 · 이미지 레이어는 뷰포트 변환을 받지 않는다 — 변환 노드 안에서 content px 로 그린다([Shape Spec](../shape/docunote-shape-spec.md) §5.3 · [Image Spec](../image/docunote-image-spec.md) §5.4).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvasBindings.kt:EditorCanvasSession` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorContentLayers.kt:EditorContentLayers` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:caretPosition` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:selectionFragments` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:composingFragments` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/InkPreviewLayer.kt:InkPreviewLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/ShapeLayer.kt:ShapeLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/ImageLayer.kt:ImageLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/ImagePlacementDimLayer.kt:ImagePlacementDimLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/VisiblePageRects.kt:visiblePageRectsContentPx` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/ImagePlacementGhostLayer.kt:ImagePlacementGhostLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/ImagePlacementGhostLayer.kt:drawPlacementGhost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/BoundaryHighlightLayer.kt:BoundaryHighlightLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/RevealHighlightLayer.kt:RevealHighlightLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/SelectionLayer.kt:SelectionLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/SelectionHandleLayer.kt:SelectionHandleLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/ComposingUnderlineLayer.kt:ComposingUnderlineLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/CursorLayer.kt:CursorLayer` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:EditorInputLayer`

### 14.3 조작 중 element 의 렌더 인계 [계약]

선택 element 가 조작(이동 · 크기 · 회전 · crop) 중이면 그 본체는 도형 · 이미지 레이어가 조작 중 값으로 그리고, 본문 Canvas 는 같은 id 를 합성에서 제외한다. 올가미 묶음 이동 중에는 묶음 선택 id 전부를 제외하고 묶음 선택 레이어가 잡은 element 를 레이어 이동으로 옮겨 자르지 않고 그린다(`movingBundleIds` — 미리보기가 있는 동안만, 화면이 파생 상태로 읽는다). 멈춘 묶음 선택은 제외하지 않는다 — 본문 Canvas 가 페이지 안 몫을, 묶음 선택 레이어가 고른 획의 페이지 밖 몫만 그린다. 도형 · 이미지의 게이트는 조작 mode 의 "조작 중" 여부 하나이며, 레이어와 합성 제외 목록이 이 값을 함께 읽는다([ADR-0143](../../Decisions/ADR-0143-명령dispatch본문의동기완주계약과비동기전환여지폐기.md)). 놓는 순간의 커밋은 mode 전이와 같은 입력 처리 안에서 반영되므로, 게이트가 꺼지는 재구성은 커밋된 문서를 본다([Editor Spec](../editor/docunote-editor-spec.md) §11.6). crop 편집도 조작 중에 포함되며, 그 동안 이미지 레이어는 편집 전용 미리보기를 그린다.

조작 중 본체와 도형 그리기 미리보기를 그릴 owner 페이지 원점은 조작 중 owner(페이지 경계를 넘는 재귀속)를 먼저, 없으면 문서상 owner 를 써서 `pageOriginContentPx` 로 얻는다. owner 페이지를 찾지 못하면 원점을 null 로 넘기고 레이어는 그 프레임을 그리지 않는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:skipElementIds` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:pageOriginContentPx`

### 14.4 컨텍스트 메뉴 표면 [계약]

| 메뉴 | 표출 조건 | anchor |
|---|---|---|
| element 메뉴 | element 메뉴 신호가 있고, 신호의 element 가 현재 선택 도형 또는 선택 이미지이며, 두 anchor 가 화면 px 로 해상됨 | 선택 element 의 bounds · 변형과 화면 dp 세로 gap(§16.2)으로 page-local anchor 둘을 정하고 `pageLocalEmuToScreenPx` 로 정변환한다 |
| 묶음 메뉴 | 올가미 controller 의 메뉴 신호가 있고 묶음 선택 · 경계가 있음(이동을 시작하면 신호가 꺼진다). 메뉴 host 는 신호가 켜졌을 때만 선택 · 경계 값을 읽는다 — 메뉴가 닫힌 이동 중에는 끄는 프레임마다 바뀌는 경계가 host 를 다시 구성하지 않는다 | 합집합 잉크 경계의 위 · 아래 변 가운데에서 화면 4 dp(`MENU_GAP_MARGIN_DP`) 떨어진 page-local anchor 둘을 소유 페이지 기준 `pageLocalEmuToScreenPx` 로 정변환한다. 신호 · 경계 · 배율은 메뉴 host 안에서 읽는다 |
| 올가미 붙여넣기 메뉴 | element 편집 실행의 붙여넣기 메뉴 위치가 있음(올가미 모드 손가락 길게 누르기 · element 클립 최신) | 누른 점을 정변환한다 |
| 텍스트 메뉴 | 렌더 게이트를 통과한 신호가 있고(element 메뉴 신호가 있으면 비워진다), 텍스트 입력 모드이며, 항목이 있고, 선택 드래그 중이 아니며, anchor 가 해상되고, 기준 rect 중 하나가 viewport 와 교차 | 선택이면 선택 fragment rect 에, caret 이면 caret rect 에서 anchor 둘을 정하고(선택이면 하단에 화면 dp 핸들 여유를 더한다) 정변환한다 |

네 메뉴는 focus 를 갖지 않는 공용 Popup 골격을 공유하고([Editor Spec](../editor/docunote-editor-spec.md) §18.7 · [ADR-0078](../../Decisions/ADR-0078-컨텍스트메뉴Popup의nonfocusable전역규약.md)), 밖 tap 으로 스스로 닫히는 것은 element 메뉴 · 묶음 메뉴 · 올가미 붙여넣기 메뉴다(텍스트 메뉴만 아니다). 표출 조건 가운데 신호 유무 · 입력 모드 · 항목 · 선택 드래그는 캔버스 본문이 판정하고, 기하 대조 · anchor 해상 · 뷰포트 교차(텍스트 메뉴)는 메뉴마다 자기 재구성 스코프(메뉴 host)에서 판정 · 산출한다 — 선택 element 값 · 배율 · 변환을 그 스코프에서 읽어, 텍스트 메뉴가 열린 채 pan · pinch 해도 캔버스 본문이 다시 구성되지 않는다(UI-INV9). host 는 레이아웃 노드를 만들지 않으므로 Popup 의 기준 노드는 캔버스의 viewport Box 그대로다. 항목 · 활성 · 소거의 계약은 [Editor Spec](../editor/docunote-editor-spec.md) §24.4 · §24.5 · §28.3 이 규정한다.

수식 편집 패널 창은 이 표의 메뉴가 아니지만 콘텐츠 캔버스가 띄운다 — 캔버스가 패널 상태의 앵커(새 수식은 열 때 커서, 재편집은 그 수식 자리)로 텍스트 메뉴와 같은 page-local anchor 산출과 `pageLocalEmuToScreenPx` 정변환을 거쳐 편집 위치 사각형을 얻고, 그 사각형 아래에 카드를 붙인다(넘치면 위로 뒤집되, 뒤집은 아랫변인 사각형 윗변도 아랫변 한계(화면 하단 여백 · 카드 안 focus 동안의 키보드 윗변) 안일 때만 — 아니면 아랫변을 그 한계에 맞춘다). 앵커 사각형은 패널 상태의 앵커가 바뀔 때(열 때)만 다시 구하고, 구하지 못하면 창을 띄우지 않는다(패널 상태는 열린 채다). 창은 색상 팔레트 모달 창과 같은 골격(§18.4)이다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:SelectedElementContextMenuHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:TextContextMenuHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/components/SelectedElementContextMenu.kt:SelectedElementContextMenu` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/components/TextContextMenu.kt:TextContextMenu` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/components/AnchoredContextMenuPopup.kt:AnchoredContextMenuPopup` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/TextContextMenuActions.kt:resolveRenderedTextContextMenuRequest` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/SelectedElementMenuAnchor.kt:selectedElementMenuAnchors` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/TextContextMenuAnchor.kt:textContextMenuAnchors` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:pageLocalEmuToScreenPx`

---

## 15. 뷰포트 변환 소비와 writer 중재 [계약]

코드 대응(대표 앵커 — 뷰포트 변환 보유 · 정변환 권위): `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorViewportArbiter.kt:EditorViewportArbiter` · `app/src/main/java/com/starpiece/docunote/domain/layout/TransformState.kt:TransformState`

뷰포트 변환은 콘텐츠 캔버스가 캔버스 수명으로 쥔 뷰포트 중재기 `EditorViewportArbiter` 의 상태다(UI-INV2) — writer 의 실행 · writer 사이 공유 상태 · 소진 통지 · writer 결과 기록도 중재기와 문서별 뷰포트 상태가 소유한다([ADR-0257](../../Decisions/ADR-0257-편집화면뷰포트writer는중재기하나가코드에적힌순서로처리한다.md)). clamp · 페이지 점프 · 커서 추종 · 가장자리 자동 스크롤 · 되돌림 노출의 산식은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §11.9.1 · §16 · §20 · §22 · §23 이, 초기 배치의 뷰포트 앵커 복원과 이탈 캡처 · 페이지 명령 뒤 화면 유지는 §24 가, 페이지 배열 축 전환의 변환 산출은 §25 가 소유한다. 본 절은 소비 지점과 writer 사이의 순서 · 래치를 규정한다. 모든 소비와 writer 는 적용 페이지 배열 축(§11.1)의 산출점 인스턴스를 쓴다.

### 15.1 소비 지점 [계약]

| 소비 | 읽는 방식 |
|---|---|
| 가시 페이지 산출 | `getPageViewports` 에 문서 · 변환 · viewport 크기 · dpi 를 넘긴다 — 컬링의 주축 offset 은 산출점이 변환에서 읽는다. 파생 상태로 산출하고, 같은 페이지 · 같은 원점이면 직전 목록 인스턴스를 쓴다. 캔버스 본문은 결과 목록만 읽는다(같은 인스턴스면 다시 구성되지 않는다) |
| 변환 노드 인자 | `visibleSize` · `graphicsLayerSpec` — 파생 상태로 산출하고, inner Box layout 블록의 배치 단계(배율 · 이동 · pivot — 명시 변환 layer 에 쓴다)와 측정(padded 치수 — 그 값만의 파생 상태), content origin 배치의 layout 블록(여백 — 그 값만의 파생 상태)이 읽는다. 배치 dim 의 바깥 사각형은 dim 레이어가 그리기 단계에서 가시 치수(`visibleSize`)로 읽는다 |
| 현재 페이지 파생 | viewport 중앙점을 `screenToContent` 로 역변환한다 — 파생 상태로 산출하고 캔버스 본문은 결과 페이지 id 만 읽는다(§15.4) |
| 입력 역변환 | 입력 어댑터에 변환 · 변환 원점 provider 로 넘겨 사용 시점에 읽는다. 역변환 산출점은 적용 축의 인스턴스이며, 입력 어댑터는 포인터 입력 키에 그 산출점의 축(`axis`)을 넣는다 — 축이 바뀌면 포인터 입력 세션이 다시 시작되어 진행 중인 제스처는 입력 모드 · 펜 설정이 바뀔 때와 같이 끊긴다 |
| 메뉴 anchor 정변환 | 메뉴 host 스코프(§14.4)가 `pageLocalEmuToScreenPx` 에 변환 provider 로 넘긴다 |
| chrome 길이 역보정 | 레이어에는 배율 provider(draw 시점), 메뉴 gap · 여유 환산에는 메뉴 host 스코프가 읽는 배율 값(§16.2) |
| 뷰포트 앵커 캡처 | 이탈 시점(`ON_PAUSE` · composition 이탈)에 `captureViewportAnchor` 로 변환 · viewport 크기를 그 순간 한 번 읽는다 — 변환을 쓰지 않으며 프레임마다 읽지 않는다([Renderer Spec](../renderer/docunote-renderer-spec.md) §24.3) |
| 방향 전환의 화면 중앙 지점 | 방향 전환 writer 가 전환 순간에 옛 축 인스턴스의 `captureViewportAnchor` 로 변환 · viewport 크기를 한 번 읽는다(§15.2) |

캔버스 본문은 변환을 값으로 읽지 않는다 — 변환만 바뀌는 pan · pinch 프레임은 캔버스를 다시 구성하지 않고, 가시 페이지 집합이나 현재 페이지가 바뀌는 프레임만 다시 구성한다(UI-INV9 · §3.1).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:viewportPages` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportCalculator.kt:getPageViewports` · `app/src/main/java/com/starpiece/docunote/domain/layout/TransformState.kt:screenToContent` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:captureViewportAnchor` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:axis` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:EditorInputLayer` · `app/src/test/java/com/starpiece/docunote/presentation/compose/screens/layers/InputLayerPageFlowAxisGuardTest.kt`

### 15.2 writer 와 처리 순서 [계약]

변환을 쓰는 지점(writer)은 여덟이고, 모두 중재기의 진입 메서드를 거친다. 2~7 은 처리 효과 하나가 부른다 — 발화 키 전부를 composition 이 만든 입력 값 하나(`ViewportWriterInputs`)로 묶어 그 효과의 키로 두고, 중재기가 직전 처리 입력과 writer 별 키를 비교해 **바뀐 writer 만** 표의 순서로 실행한다(첫 처리는 전부). 처리 순서는 writer 열거 `ViewportWriter` 의 선언 순서 하나이고, 그 맨 앞에 문서 전환의 래치 초기화(§15.3)가 선다. 같은 처리 안에서 앞 writer 가 바꾸는 값(변환 · 래치 · 마크 · 표지 · 강조 대상 · 적용 축 · arming · commit 기록 · 재-clamp 기준)은 뒤 writer 가 실시간으로 읽고, 나머지 입력(그 composition 의 적용 축과 산출점 · 교차축 길이 · 요청 · 커서 · 입력 모드 · 선택)은 composition 값으로 읽는다. 중재기는 같은 처리 안에서 자기 결과로 키 변화를 판정하지 않는다 — 앞 writer 의 결과가 뒤 writer 의 키를 바꾸면 그 writer 는 다음 composition 의 처리에서 실행된다. 1 은 composition 밖 상태를 관측하는 장수명 수집이, 8 은 입력 어댑터가 부르므로 이 순서 밖이다. 이 순서에 기대는 정확성(방향 전환이 쓴 결과를 재-clamp 가 입력으로 받아 그대로 지나보내고, 재-clamp 의 교차축 중심축 보정을 뒤 writer 가 보존하며, 화면 유지가 끝이라 페이지 명령 프레임의 배치를 소유한다)은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §11.9.1 이 규정한다. writer 한 번의 결과(썼음 — 전후 변환 · 부가 관측 / 무동작 — 사유)는 기록으로 나가고, 테스트 관측과 DEBUG 로그가 그 기록 하나에서 나온다. 기준값 분기와 래치의 writer 별 규칙은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §16.3 · §20.4 · §23.3 이, 방향 전환의 변환 산출은 §25 가 규정하며, 아래 표는 그 규칙들을 writer 사이에서 대조한 것이다.

| # | writer | 발화 | 기준값 | 사용자 변형 래치 |
|---|---|---|---|---|
| 1 | 초기 배치 | 장수명 효과가 (초기 배치 기준 폭 · 높이, 문서 교차축 최대 길이, 적용 축, 래치, 문서 id) 의 변화를 관측 — 래치가 거짓이고 초기 배치 기준 크기와 문서 교차축 최대 길이가 모두 0 보다 클 때만 쓴다. 문서 교차축 최대 길이는 상하 배열이면 문서 최대 폭, 좌우 배열이면 문서 최대 높이다 | 없음 — `computeInitialTransform` 을 초기 배치 기준 크기와 진입 뷰포트 앵커로 산출해 현재 viewport 크기로 clamp 한다. commit 마다 그 발화 입력을 문서별 commit 기록에 남긴다 | 세우지 않는다 |
| 2 | 방향 전환 | 호스트가 내린 유효 페이지 배열 축 · 문서 id 의 변화 — 유효 축이 적용 축과 다를 때만 쓴다. 문서가 바뀐 프레임은 적용 축이 이미 유효 축으로 다시 시작해 무동작이다 | 현재 변환 — 옛 축 인스턴스의 `captureViewportAnchor` 로 화면 중앙이 가리키던 페이지 지점을 잡고, 새 축 인스턴스의 `computeAnchorCenteredTransform` 이 그 지점을 새 배열의 화면 중앙에 두는 변환(배율 유지 · clamp 통과)을 산출한다. viewport 크기는 유효(소프트 키보드 반영) 크기다. 캡처가 없으면(측정 전 · 빈 문서) 변환을 쓰지 않고 적용 축만 바꾼다 — 그 상태의 배치는 초기 배치와 재-clamp 가 새 축으로 맡는다 | 세운다(캡처가 있을 때). 적용 축 · 변환 · 래치 · 축 전환 추종 억제 표지를 한 writer 실행 안에서 함께 쓰므로 "새 축 + 옛 변환" 프레임이 없다 |
| 3 | 재-clamp | 누적 콘텐츠 높이 · 폭, viewport 크기, 적용 축의 변화 — 적용 축을 키에 두는 것은 페이지가 한 장이면 두 배열의 누적 치수가 같아 방향 전환이 치수로는 재발화를 일으키지 않기 때문이다 | 현재 변환 | 읽기만 한다 — 래치가 참이고 같은 문서 · 같은 dpi · 같은 적용 축에서 문서 교차축 최대 길이가 바뀌었으면 교차축 중심축을 보존하는 clamp([ADR-0145](../../Decisions/ADR-0145-폭이다른페이지의가로중심축정렬과페이지원점2D단일권위.md)), 아니면 일반 clamp. 축이 바뀐 발화는 중심축 보정을 하지 않아 방향 전환 결과에 보정이 겹치지 않는다 |
| 4 | 페이지 점프 | 페이지 점프 요청 · viewport 크기의 변화 — 요청이 있고 viewport 가 측정됐을 때 | 래치가 참이거나 초기 배치의 마지막 commit 발화 입력이 지금과 같으면 현재 변환, 아니면 초기 배치 산출(진입 뷰포트 앵커 포함) | 세운다 · 처리 통지 |
| 5 | 커서 추종 | 커서 추종 키(caret 페이지 · caret rect · 그 페이지 원점의 주축 성분)의 변화 | 4 와 같은 분기 | 이동이 있을 때만 세운다 |
| 6 | 되돌림 노출 | 되돌림 요청 · viewport 크기의 변화 | 4 와 같은 분기 | 이동이 있을 때만 세운다 · 강조는 이동 여부와 무관하게 갱신 · 처리 통지 |
| 7 | 화면 유지 | 화면 유지 요청 · viewport 크기의 변화 — 페이지 삭제 · LAYOUT 적용이 성공한 직후 한 번, 요청이 있고 viewport 가 측정됐을 때 | 현재 변환의 배율 — 명령 직전 캡처한 앵커(내용 기준이 지금 문서에서 해상되면 그 자리, 아니면 page 앵커)를 `computeAnchorCenteredTransform` 으로 화면 중앙에 둔다. 같은 프레임의 마지막 write 다 | 세운다 · 처리 통지 ([ADR-0234](../../Decisions/ADR-0234-페이지명령뒤커서보존과적용전화면중앙자리유지.md)) |
| 8 | 제스처 | 입력 어댑터의 뷰포트 액션 실행 — pinch · pan · 선택 드래그 가장자리 자동 스크롤 tick([ADR-0117](../../Decisions/ADR-0117-텍스트선택드래그의뷰포트가장자리자동스크롤과커서추종정의역분리.md)) | 현재 변환 | 세운다 |

- 커서 추종의 무동작 규칙(문서당 첫 관측의 arming · 포인터 배치 커서 · 텍스트 입력 모드 한정 · viewport 미측정 · 결과 동일 · 선택 활성 · 선택 드래그 중 · 미처리 되돌림 요청 · 미처리 화면 유지 요청 · 수식 편집 패널 열림)은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §20 · §23 · §24.8 이 규정한다. 패널 열림 여부는 writer 입력 값에 들어 커서 추종의 발화 키다 — 닫힘 전이에서 커서 추종을 한 번 다시 평가한다(§20.1 수식 편집 패널 항).
- 축 전환 추종 억제 표지 — caret 이 첫 페이지가 아니면 커서 추종 키의 주축 원점 성분이 배열마다 달라 방향 전환만으로 키가 바뀐다. 그대로 두면 커서 추종이 caret 쪽으로 뷰포트를 옮겨 "화면 중앙 지점 유지" 를 깨므로, 방향 전환 writer 는 새 축에서의 추종 키를 표지로 남기고, 커서 추종은 같은 키를 관측하면 표지를 소비하고 쓰지 않는다(포인터 배치 마크와 같은 형태). 전환으로 키가 바뀌지 않으면(caret 이 첫 페이지) 표지는 다음 키 변화에서 비교가 어긋나 지워지므로 정당한 다음 추종을 삼키지 않는다. 규칙의 정본은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §20.1 · §25.4 다.
- 포인터 배치 마크는 캔버스가 tap 통지와 텍스트 선택 dispatch 완료 콜백을 감싸 기록한다 — 커서가 바뀌었고, tap 이면 히트 실패로 선택을 접은 착지가 아닐 때만 기록한다([ADR-0071](../../Decisions/ADR-0071-커서추종스크롤의트리거범위와포인터배치제외.md) · [ADR-0100](../../Decisions/ADR-0100-미해상tap접기착지의추종마크제외와포인터배치정의역한정.md)).
- 페이지 점프 요청은 사이드바 항목 tap 과 페이지 이동 키가 만든다. 키 경로는 처리 전 요청이 남아 있으면 그 대상에서 다음 대상을 산출한다 — 연속 키가 같은 대상을 다시 요청하지 않는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorViewportArbiter.kt:EditorViewportArbiter` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorViewportArbiter.kt:ViewportWriter` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorViewportArbiter.kt:ViewportWriterInputs` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorViewportArbiter.kt:EditorViewportWriterEffects` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorViewportArbiter.kt:CenterTriggerDecision` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorViewportArbiter.kt:InitialPlacementBaseDecision` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorViewportArbiter.kt:InitialPlacementCommitHolder` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorViewportArbiter.kt:ContentWidthReclampDecision` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:onTapDispatchedWithFollowMark` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:navigatePage` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportCalculator.kt:computeInitialTransform` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportCalculator.kt:computePageJumpTransform` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportCalculator.kt:computeBringIntoViewTransform` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportCalculator.kt:constrainTransformKeepingCenterAxis` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportCalculator.kt:computeAnchorCenteredTransform` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorViewportArbiter.kt:CenterTrigger` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorViewportArbiter.kt:ContentWidthBasis` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorViewportArbiter.kt:CaretFollowKey` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorViewportArbiter.kt:axisSwitchFollowMark` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:applyViewportAction` · `app/src/test/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvasPageFlowAxisSwitchGuardTest.kt`

### 15.3 사용자 변형 래치 [계약]

사용자 변형 래치는 중재기가 소유하고, 문서 id 가 바뀌면 처리의 첫 단계(문서 전환 래치 초기화)가 거짓으로 되돌린다. 참이면 초기 배치가 쓰지 않고, 페이지 점프 · 커서 추종 · 되돌림 노출은 현재 변환을 기준값으로 삼는다. 거짓인 동안 세 writer 는 초기 배치가 지금의 발화 입력(초기 배치 기준 크기 · 문서 교차축 최대 길이 · 적용 축 · 문서 id)으로 이미 commit 됐으면 현재 변환을, 아니면 초기 배치 기준 크기로 산출한 초기 배치(진입 뷰포트 앵커 포함)를 기준값으로 삼는다 — 앞 갈래는 commit 뒤 앵커 앞 페이지 구성이 바뀌어도 화면에 보이는 변환을 기준으로 두고([ADR-0156](../../Decisions/ADR-0156-래치거짓구간기준변환의초기배치반영판정.md)), 뒤 갈래는 초기 배치가 아직 commit 되지 않은 프레임에 들어와도 교차축 중앙 정렬이 사라지지 않게 한다. 발화 입력에 적용 축이 들어 있어, 축이 바뀐 뒤에는 옛 축의 commit 을 "지금과 같다" 로 보지 않는다. 판정 술어 `InitialPlacementBaseDecision` 하나를 세 writer 가 공유하고, commit 기록은 문서마다 새로 만드는 문서별 뷰포트 상태(`ViewportDocumentState`)의 비-State 보관소다(규칙의 정본은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §16.3 3항). 초기 배치 · 재-clamp 는 래치를 세우지 않으므로 이후의 초기 배치 재발화(viewport 재측정 · 문서 전환)를 막지 않는다 — 진입 뷰포트 앵커가 있으면 그 재발화도 앵커 지점으로 배치한다. 방향 전환은 래치를 세우므로, 전환 뒤의 viewport 재측정이 초기 배치로 전환 결과를 덮지 않는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorViewportArbiter.kt:userHasTransformed` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorViewportArbiter.kt:ViewportDocumentState` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorViewportArbiter.kt:InitialPlacementBaseDecision` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorViewportArbiter.kt:InitialPlacementCommitHolder`

### 15.4 현재 페이지 파생과 상향 통지 [계약]

현재 페이지는 viewport 중앙점이 든 소속 띠의 페이지다 — 소속 띠 시작(`PageGap.bandStartMainPx(원점 주축 성분, dpi)` — 앞 페이지와의 간격 중간점, 입력 역변환과 같은 경계)이 viewport 중앙점의 주축 content 좌표 이하인 마지막 가시 페이지이고(상하 배열은 Y, 좌우 배열은 X), 그런 페이지가 없으면 첫 가시 페이지다(이동 범위 제한이 화면 중앙을 문서 주축 범위 안에 두므로 방어 갈래다). 중앙점이 이웃 페이지 사이 간격의 뒤쪽 절반이면 뒤 페이지다 — 뷰포트 앵커 캡처가 고르는 페이지와 같다. 교차축은 보지 않는다 — 교차축이 작은 페이지 옆 회색 위에 중앙점이 있어도 그 페이지다. 파생 지점은 캔버스 한 곳이며, 적용 축이 바뀌면 다시 파생한다. 방향 전환은 화면 중앙 지점을 유지하므로 전환 앞뒤의 현재 페이지가 같다([ADR-0200](../../Decisions/ADR-0200-페이지배열축의선택과영속과전환.md)). 이 값이 바뀔 때만 등록 효과 단위의 키 효과가 올려 보내며, Editor 화면은 페이지 id 를 1 기반 번호로 사상해(현재 페이지 번호 캐시 — 페이지가 사라지면 직전 번호를 유지한다) 페이지 패널에 넘긴다. 정의와 사상 정책은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §16.2 · §16.5 가 규정한다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:currentVisiblePageId` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvasRegistrations.kt:EditorCanvasRegistrations` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/CurrentPageIndexMapping.kt:CurrentPageIndexCache`

---

## 16. 좌표·길이 환산 소비 [계약]

코드 대응(대표 앵커 — 위치 합성 함수 · 길이 환산): `app/src/main/java/com/starpiece/docunote/presentation/layout/PageLocalContentConversions.kt:pageLocalToContentPx` · `app/src/main/java/com/starpiece/docunote/presentation/layout/PageLocalContentConversions.kt:pageLocalRectToContentPx` · `app/src/main/java/com/starpiece/docunote/presentation/layout/ScreenLengthConversions.kt:screenLengthToContentPx` · `app/src/main/java/com/starpiece/docunote/presentation/layout/ScreenLengthConversions.kt:screenLengthToPageLocalEmu`

위치 계산 · 화면 길이 환산 · 페이지 원점의 권위 지정은 [Overview](../../Overview.md) §5.2 가 소유한다. 본 절은 UI 조립 코드가 그 환산을 현재 어떻게 소비하는지를 규정한다(UI-INV3).

### 16.1 위치 환산 [계약]

| 소비자 | 환산 경로 | 입력 정의역 |
|---|---|---|
| caret · 선택 하이라이트 · 조합 구간 표지 | `pageLocalRectToContentPx`(가시 페이지 원점 · 화면 dpi) | page 안 |
| 선택 핸들 중심 | `pageLocalToContentPx`(가시 페이지 원점 · 화면 dpi) | page 안 |
| 지우개 커서 | 중심은 `pageLocalToContentPx`(owner 페이지 원점 · 화면 dpi), 반경은 길이라 `CoordinateSystem.emuToPixel`(같은 dpi) | 중심은 page 사각형으로 clamp 된 역변환 결과 |
| 되돌림 강조 기하 | 사각형 항(본문 영역 · 텍스트 줄 · 폴백 사각형)은 `pageLocalRectToContentPx`(밴드 페이지 원점 · 화면 dpi), 이미지 꼭짓점 · 획 경로는 page-local px 로 `CoordinateSystem` 이 환산해 그릴 때 원점만큼 평행 이동, 도형은 도형 renderer 가 매체 문맥 dpi 로 | 음수 허용 — page 밖으로 나간 element 를 그대로 놓는다 |
| element 이동 중 페이지 전환 판정 | 포인터의 content-global EMU 를 `CoordinateSystem.emuToPixel`(화면 dpi)로 바로 환산해 최근접 페이지 해상(`screenPixelToNearestPageLocalEMU` — 항등 변환으로 부른다)으로 주축 band 를 고른다 — 이미 content-global 이라 페이지 원점을 더하지 않는다. 전환 시 owner 원점 차는 `pageOriginDeltaEmu` 로 구한다(교차축은 각 원점을 EMU 로 바꾼 뒤 빼고, 주축은 px 차를 먼저 구해 EMU 로 바꾼다 — 입력 계층에는 환산 순서가 없다) | 문서 주축 범위 밖이면 가까운 끝 페이지(주축 시작 앞 → 첫 페이지, 주축 끝 뒤 → 마지막 페이지 — [Editor Spec](../editor/docunote-editor-spec.md) §30.2), 교차축은 제한 없음 |
| 배치 고스트 누르기 | 누른 점을 page-local 로 역변환(`screenPixelToPageLocalEMU` — 주축 소속 띠)하고 페이지 사각형 밖을 도형 그리기 시작 게이트와 같은 판정(`isTapOutsidePageRect`)으로 가린다 — 주축은 역변환이 함께 낸 간격 표지(`PageLocalHit.inPageGap` — 이웃 페이지 사이 간격), 교차축은 owner 기준 역변환 결과의 교차축 성분을 그 페이지의 교차축 길이와 비교하는 한 축 술어(`isPageLocalOutsideSpan` — 교차축 회색)다 | 문서 밖 · 페이지 간격 · 교차축 회색이면 그 gesture 는 배치하지 않는다([Image Spec](../image/docunote-image-spec.md) §12.1) |
| 배치 고스트 끌기 | 포인터의 content-global EMU 로 element 이동과 같은 band 판정(`pointerBandOf` — 최근접 페이지 해상 `screenPixelToNearestPageLocalEMU` 의 페이지, 이웃 페이지 사이 간격이면 간격 중간점 기준 가까운 페이지)을 해 고스트 페이지를 고르고, 그 페이지 기준 **무절단** page-local 점(`screenPixelToOwnerPageLocalEMU`)을 낸다 | 문서 주축 범위 밖이면 가까운 끝 페이지([ADR-0172](../../Decisions/ADR-0172-문서위아래밖포인터의연속좌표와선택핸들도달성.md) — 끝 페이지 귀속 규칙은 최근접 해상 한 곳에 있다), 점은 음수 포함 — 페이지 안으로 넣는 것은 배치 산식([Image Spec](../image/docunote-image-spec.md) §12.2) |
| 조작 중 · 그리기 미리보기의 owner 원점 · 배치 고스트 원점 · 커서 추종 키의 페이지 주축 원점 | `InputCoordinateResolver.pageOriginContentPx` | 비가시 페이지 포함 |
| 페이지 바깥 dim 의 구멍 · 페이지 chrome | 가시 페이지마다 페이지 사각형(page-local `(0,0)`–`(폭, 높이)`)을 `pageLocalRectToContentPx`(그 페이지 원점 · 화면 dpi)로 | 가시 페이지 사각형 전체(여백 포함) |
| 화면 밖 이미지의 원본 보존 판정 | 이미지 표시 사각형을 `pageLocalRectToContentPx`(가시 페이지 원점 · 화면 dpi)로 놓아 보존 띠와 비교 | 음수 허용 |
| crop 미리보기 2단계 dim 의 바깥 사각형 | content px 로 구한 바깥 사각형(이미지 배치 dim 과 같은 출처)을 `contentRectToPageLocalPx`(owner 페이지 원점)로 옮겨 owner 원점으로 평행 이동한 캔버스에 넘긴다 — 단위 환산은 없다 | 음수 · page 밖 허용 |
| 배치 고스트의 오프스크린 범위 | 고스트 페이지 원점으로 옮긴 캔버스에서 고스트 사각형(page-local EMU)을 `CoordinateSystem.emuToPixel`(화면 dpi — 렌더 매체 문맥의 dpi)로 직접 환산한다 — 본체는 이미지 렌더러가 그린다 | 페이지 안(배치 산식 결과) |
| 메뉴 anchor · 텍스트 핸들 hit anchor | `InputCoordinateResolver.pageLocalEmuToScreenPx`(뷰포트 정변환 포함) | — |
| 스포이드 고를 영역 · 그림 사상 | 고를 영역은 가시 페이지마다 page-local `(0,0)` · `(폭, 높이)` 를 `InputCoordinateResolver.pageLocalEmuToScreenPx`(pivot = `ViewportPivot.center`)로 viewport px 로 바꿔 안쪽으로 정수화(left · top 올림, right · bottom 내림)하고 viewport 와 교집합한다. 그림은 오프스크린 캔버스에 content 원점의 화면 사상값(`transformState.contentToScreen(0, 0, pivot.x, pivot.y)`)으로 `translate` · `scale(scale, scale)` 을 건 뒤 렌더 파이프라인을 부른다 — 화면 graphicsLayer 와 같은 정변환. 그림 원점은 viewport 노드의 화면 좌표(기록 칸 — 관찰 상태 아님) | 가시 페이지 ∩ viewport(용지 위 화소만 — [Editor Spec](../editor/docunote-editor-spec.md) §18.9 스포이드 카드) |

page-local 점 · 사각형을 content px 에 놓는 소비자는 모두 위치 합성 함수를 부르며, 페이지 원점 가산과 EMU → px 환산을 스스로 조립하지 않는다. 함수는 음수 page-local 을 거부하지 않으므로 page 밖으로 나간 element(되돌림 강조 · 원본 보존 판정)도 같은 함수를 쓴다. `CoordinateSystem.emuToPixel` 직접 호출은 원점이 필요 없는 스칼라 · 길이 환산(지우개 반경 · 캔버스를 원점으로 옮긴 뒤의 이미지 꼭짓점 · 배치 고스트 오프스크린 범위 · 이미 content-global 인 포인터의 band 판정)에 한한다 ([ADR-0254](../../Decisions/ADR-0254-pagelocal좌표를content픽셀에놓는위치계산은공개위치합성함수하나가맡는다.md)).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/PageLocalContentRects.kt:computePageLocalContentRects` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/SelectionHandleLayer.kt:computeSelectionHandleCenters` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/InkPreviewLayer.kt:drawEraserCursorContent` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/RevealBandGeometry.kt:buildRevealDrawItems` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:reattributeOwnerToPointerBand` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:resolvePlacementStart` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:resolvePlacementMove` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:isPageLocalOutsideSpan` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:screenPixelToNearestPageLocalEMU` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/InputCoordinateResolver.kt:pageOriginDeltaEmu` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/VisiblePageRects.kt:visiblePageRectsContentPx` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/ImagePlacementGhostLayer.kt:drawPlacementGhost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/DocumentColorSnapshotCapture.kt:captureDocumentColorSnapshot` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/OriginalBitmapRetention.kt:originalBitmapRetentionKeys` · `app/src/main/java/com/starpiece/docunote/presentation/layout/PageLocalContentConversions.kt:pageLocalRectToContentPx` · `app/src/main/java/com/starpiece/docunote/domain/layout/CoordinateSystem.kt:emuToPixel`

### 16.2 화면 길이 환산 [계약]

| 길이 | 환산 | 소비자 |
|---|---|---|
| element chrome 의 핸들 반지름 · 테두리 · crop chrome | `screenLengthToContentPx` — dp → px 를 draw 시점 배율로 나눈 content px | 도형 · 이미지 레이어 |
| 텍스트 선택 핸들 크기 | `screenLengthToContentPx` — dp → px 를 배율로 나눈 content px | 선택 핸들 레이어 |
| 회전 핸들 오프셋(그리기) | `screenLengthToPageLocalEmu` | 도형 · 이미지 레이어 |
| element 핸들 hit 반경 · 회전 핸들 오프셋(hit) | `screenLengthToPageLocalEmu` | 입력 어댑터의 hit 해상 |
| element 메뉴 세로 gap · 텍스트 메뉴 하단 핸들 여유 | `screenLengthToPageLocalEmu` | 메뉴 host 의 anchor 산출(§14.4) |
| 텍스트 선택 핸들 hit | 핸들 anchor 를 화면 px 로 정변환해 화면 px 거리로 비교 | 입력 어댑터의 hit 해상 |

dp 규격 값의 정본은 `ElementHandleMetrics` · `SelectionHandleMetrics` 이고, 두 환산 함수는 한 파일에 있다 — `screenLengthToPageLocalEmu` 는 `screenLengthToContentPx` 의 결과를 EMU 로 바꾼다. 환산 두 갈래의 계약은 [Editor Spec](../editor/docunote-editor-spec.md) §27.2 · [ADR-0128](../../Decisions/ADR-0128-element선택chrome의화면dp고정과핸들겹침최근접판정.md) 이 규정한다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/layout/ScreenLengthConversions.kt:screenLengthToContentPx` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/ElementHandleMetrics.kt:elementHandleChrome` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/ElementHandleMetrics.kt:elementCropChrome` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/SelectionHandleLayer.kt:selectionHandleDrawSpecs` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/EditorInputLayer.kt:resolveHit` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/ElementHandleMetrics.kt:ElementHandleMetrics` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/SelectionHandleGeometry.kt:SelectionHandleMetrics`

### 16.3 dpi 의 출처 [계약]

화면 dpi 는 콘텐츠 캔버스가 합성 시점 density 에 `DpiConstants.densityToDpi` 를 적용해 얻는 값 하나다 — 화면 매체 문맥 · 입력 어댑터 · 레이어로 하향한다. 렌더 경로의 dpi 는 콘텐츠 캔버스가 매체 문맥에 실은 값 하나다 — 렌더러는 dpi 를 생성 인자로 받지 않고 렌더마다 매체 문맥에서 읽으며, 편집 스코프 조립은 dpi 를 산출하지 않는다([ADR-0255](../../Decisions/ADR-0255-렌더경로의dpi는매체문맥하나에서읽고렌더러는dpi를생성인자로받지않는다.md)). 이미지 삽입 경로는 화면 dpi 를 쓰지 않는다 — 삽입 이미지의 원본 크기는 기기 · 표시 크기 설정과 무관한 고정 96 dpi 로 환산하므로([Image Spec](../image/docunote-image-spec.md) §12.2), 이미지 ViewModel 은 dpi 를 생성 인자로도 상태로도 갖지 않는다([ADR-0269](../../Decisions/ADR-0269-이미지삽입원본크기는기기와무관한고정96dpi로환산한다.md)).

코드 대응: `app/src/main/java/com/starpiece/docunote/domain/layout/DpiConstants.kt:densityToDpi` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `app/src/main/java/com/starpiece/docunote/domain/image/ImagePlacement.kt:NATURAL_SIZE_DPI`

---

## 17. 툴바 패널 호스팅 [계약]

코드 대응(대표 앵커 — 툴바 패널): `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ToolbarPanel.kt:ToolbarPanel`

탭 패널의 스크롤은 [Editor Spec](../editor/docunote-editor-spec.md) §19, 페이지 설정 표면은 §26, 순서 조정 표면은 §28.3, 색상 선택 표면(색상 팔레트 모달 창)은 §18.9, 팔레트 최근 사용 색은 §29 가 규정한다. 본 절은 패널의 구성과 결선을 규정한다.

### 17.1 패널 구성과 탭 [계약]

툴바 패널은 아이콘 탭 넷(홈 · 그리기 · 삽입 · 레이아웃)의 탭 줄 아래에 선택된 탭 하나의 내용을 폭 전체로 그린다. 선택 탭 인덱스는 패널의 `rememberSaveable` 상태이고, 탭 전환 콜백은 인덱스가 실제로 바뀔 때만 부른다(Editor 화면은 이때 선택을 접는다 — §12.4).

- 패널은 재구성마다 재구성 횟수를 로그로 남긴다 — 빌드 종류로 거르지 않는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ToolbarPanel.kt:ToolbarPanel`

### 17.2 탭별 입력과 결선 [계약]

| 탭 | 입력 | Editor 화면 결선 |
|---|---|---|
| HOME | 글자 크기 · 서식 토글 4종 · 문단 정렬 · 줄 간격 · 글자 색 · 사용자 지정 색 편집 시작 색 · 최근 사용 색 목록 · 기록 콜백 · 편집형 양보 | 표시값은 Editor 화면의 서식 표시 상태(선택이 있으면 선택 범위 서식 요약 — 섞이면 토글 꺼짐 · 크기 칸 빈 칸 · 글자 색 "현재 색 없음", [Editor Spec](../editor/docunote-editor-spec.md) §11.4 · §18.9) · 서식 · 크기 · 색 허브(§12.2) · 최근 사용 색은 호스트 파라미터 통과([Editor Spec](../editor/docunote-editor-spec.md) §29.6). 문단 정렬 · 줄 간격은 서식 표시 상태의 `currentAlignment` · `currentLineSpacing`(범위 문단이 섞이면 `null` — 정렬 버튼 모두 꺼짐 · 줄 간격 칸 빈 칸, [Editor Spec](../editor/docunote-editor-spec.md) §11.4.5)으로 그리고 정렬 · 줄 간격 허브로 올린다. 줄 간격 칸은 편집형 양보 생산자이며, 그 칸이 focus 를 쥔 동안 글꼴 크기 앵커 · 프리셋 버튼을 열면 칸의 편집을 focus 를 놓지 않고 확정한다([Editor Spec](../editor/docunote-editor-spec.md) §18.9). 칸은 편집 중 바깥 값 변화로 입력한 글자를 잃지 않고 고치지 않은 글자만 바깥 값을 따라간다. 프리셋 메뉴 팝업은 focus 를 갖지 않고, 열린 동안 뒤로 가기는 메뉴만 닫는다 |
| DRAW | 펜 종류 · 올가미 도구(다섯째 버튼 — 올가미 모드면 색 · 두께 · 지우개 필압 대신 종류 필터 칸 셋: 손글씨 · 도형 · 이미지, 펜 버튼 선택 표시 꺼짐) · 펜 색 · 펜 두께 / 지우개 크기(라벨은 지우개 원의 지름 — `EraserSize.diameterPt`) · 지우개 필압 반영 스위치 · 손가락 펜 스위치 · 최근 사용 색 목록 · 기록 콜백 · 편집형 양보 | 올가미 도구 · 종류 필터 허브(§12.2) · 펜 설정(펜 종류별 색 · 두께 기억과 함께 갱신 — 이미 고른 도구 버튼을 다시 누르면 현재 설정을 그대로 올려 두께 · 크기가 유지된다. 값은 같아도 펜 설정 변경으로 올라가므로 그에 걸린 배치 모드 취소(§12.2)는 일어난다) · 손가락 펜 — Editor 화면 저장 · 복원 상태(§17.3). 두께 · 크기 슬라이더는 끄는 동안 thumb · 숫자만 따라가고 손을 뗄 때 한 번 올리며, 시스템 터치 취소로 끝난 끌기는 올리지 않는다 · 최근 사용 색은 호스트 파라미터 통과([Editor Spec](../editor/docunote-editor-spec.md) §29.6) |
| INSERT | 도형 도구 · 도형 스타일 · 이미지 스타일(이미지 선택 중에는 이미지 섹션으로 전환 — crop 토글 포함) · 이미지 삽입 · 수식 넣기 · 새 페이지 · 페이지 삭제(삭제 가능 여부로 활성) · 순서 조정(선택 element 가 있을 때만 섹션 표시) · 최근 사용 색 목록 · 기록 콜백 · 편집형 양보 | 도형 · 이미지 · 페이지 · 순서 허브 · 수식 넣기 결선(§12.2) · 최근 사용 색은 호스트 파라미터 통과([Editor Spec](../editor/docunote-editor-spec.md) §29.6) |
| LAYOUT | 표시 페이지 설정(방향 · 용지 · 여백) · 용지 프리셋 의도 · 여백 프리셋 의도 · 편집형 양보 | 페이지 설정 허브(§12.2) · 의도 채널(§17.3) |

편집형 양보 신호는 네 탭 모두 같은 콜백으로 Editor 화면이 받은 양보 카운터(편집 진입 호스트의 focus 진입 홀더)에 모인다(§13.2).

스포이드 그림 provider(진입 순간의 viewport 로 효과 없는 문서 그림과 고를 영역을 만드는 공급자 — [Editor Spec](../editor/docunote-editor-spec.md) §18.9)는 콘텐츠 캔버스가 합성 진입 시 등록하고 이탈 시 null 로 해제하는 통지로 Editor 화면에 오른다. Editor 화면은 그 provider 를 상태 한 칸에 보유해 툴바 패널 → HOME · DRAW · INSERT → 팔레트 다섯 곳(HOME 글자 색 · DRAW 펜 색 · INSERT 선 색 · 채우기 색, 그리고 INSERT 안 이미지 테두리 섹션을 한 번 더 거친 이미지 테두리 색)으로 그대로 내린다 — 값은 만들지 않고 중계만 한다. 하향 파라미터는 모두 기본값 null 이고, null 이면 팔레트에 "스포이드" 항목이 뜨지 않는다. provider 는 부를 때마다 새 그림을 만들고(그림 해제는 팔레트가 한다) main 스레드의 입력 처리에서 동기로 불린다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/HomeTab.kt:HomeTab` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/DrawTab.kt:DrawTab` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/InsertTab.kt:InsertTab` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt:LayoutTab`

### 17.3 의도 채널과 도구 상태의 소유 [계약]

| 상태 | 소유 | 규칙 |
|---|---|---|
| 여백 프리셋 의도 | Editor 화면 `rememberSaveable` | 여백 드롭다운 선택으로만 바뀐다(dispatch 없음). 표시 페이지 설정의 owner 페이지가 바뀌면 그 페이지 여백으로 다시 seed 한다 — 직전 owner 도 저장 · 복원해 복원 직후를 owner 변화로 오판하지 않는다([ADR-0019](../../Decisions/ADR-0019-프리셋의도채널의Presentation귀속.md) · [ADR-0034](../../Decisions/ADR-0034-여백프리셋의도채널의owner전환재seed.md)) |
| 용지 프리셋 의도 | 툴바 패널 `rememberSaveable` | owner 페이지 · 용지 치수를 키로 삼아 둘 중 하나가 바뀌면 초기화된다([ADR-0091](../../Decisions/ADR-0091-임의페이지치수입력UI노출과용지의도채널수명.md)) |
| 표시 페이지 설정 | 편집 ViewModel | 사이드바 하이라이트 페이지(§18.5)의 소유 영구 페이지의 (owner 페이지 id, 페이지 설정) 쌍을 구독해 LAYOUT 탭에 넘긴다 — 커서 · 선택은 관여하지 않는다([ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md)) |
| 입력 모드 · 손가락 펜 · 펜 설정 · 펜 종류별 색 · 두께 기억 | Editor 화면의 도구 상태(`rememberEditorToolState` — `rememberSaveable`) | 펜 설정 변경은 펜 종류별 색 · 두께 기억과 함께 한 번에 해상한다 — 같은 도구 안 변경은 그 도구의 색(지우개 제외) · 두께를 기록하고, 도구 전환은 그 도구의 기억된 색 · 두께를 적용한다(기억은 바꾸지 않음). 지우개 크기는 지우개를 고르지 않은 동안에도 기억에서 읽힌다 — Editor 화면이 그 값과 필압 반영으로 **지우개 끝 설정**(지금 지우개를 고르면 적용될 설정 — 도구 전환 해상 재사용)을 내 편집 캔버스를 거쳐 입력 어댑터에 넘긴다. 입력 어댑터는 포인터 입력 키가 아닌 최신값으로 down 마다 읽는다([ADR-0209](../../Decisions/ADR-0209-스타일러스지우개끝의입력모드우선과지우개도구설정.md)) |

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:shouldReseedMarginPreset` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorToolState.kt:EditorToolState` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ToolbarPanel.kt:ToolbarPanel` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/EditorViewModel.kt:currentPageSettings` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/PenToolMemory.kt:resolvePenConfigChange` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/PenToolMemory.kt:PenToolMemory` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/PenToolMemory.kt:eraserTipConfig`

---

## 18. 표면 목록 [계약]

코드 대응(대표 앵커 — 앱 바 · Editor 화면): `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorAppBar.kt:EditorAppBar` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:EditorScreen`

### 18.1 앱 바 [계약]

앱 바는 호스트 Scaffold 의 상단 표면이다. 제목은 표시명(한 줄, 넘치면 말줄임)이고, 뒤로 버튼은 위로 이동이다. 동작 영역은 앞에서부터 되돌리기 · 다시 실행(가용 상태로 활성), 저장 상태 표시, 더보기 메뉴다.

- 저장 상태 표시 — 저장 중이면 진행 표시, 실패면 오류 아이콘이 드롭다운("에러 전문 보기" · "지금 저장")을 열고 대기면 아무것도 없다. "에러 전문 보기" 는 저장 실패 상세 대화상자를 연다 — 문면은 "저장 실패: {사유} (진단: {진단 코드}).{보존 접미}" 로, Snackbar 문면(진단 코드 없음)에 진단 코드를 더한 상세 표면이다([ADR-0189](../../Decisions/ADR-0189-저장로드실패문면의표면별진단수준과분류운반.md)). "지금 저장" 은 호스트가 하향한 활성값으로 활성화되고 수동 저장 위임을 부른다([ADR-0054](../../Decisions/ADR-0054-저장실패재시도표면의이중화AppBar팝업중개.md)).
- 더보기 메뉴 — 아래 항목을 위에서부터 그린다. 어느 항목이든 누르면 메뉴를 먼저 닫고 동작한다.

| 항목 | 표시 | 활성 | 동작 |
|---|---|---|---|
| "페이지 넘김: 상하" | 지금 방향이면 뒤쪽에 체크 아이콘(설명 "선택됨") | 언제나 | 지금 방향이 아니면 이 문서의 방향을 상하로 바꾸고 문서별 값으로 저장한다. 지금 방향이면 메뉴만 닫는다 |
| "페이지 넘김: 좌우" | 위와 같음 | 언제나 | 위와 같음 — 좌우로 |
| "지금 방향을 기본값으로" | — | 지금 방향이 앱 기본값과 다를 때만 | 이 문서의 지금 방향을 앱 기본값으로 저장한다. 이 문서의 문서별 값은 그대로다 |
| 구분선 | — | — | — |
| "회전 90° 맞춤" | 켜져 있으면 뒤쪽에 체크 아이콘(설명 "켜짐") | 언제나 | 회전 스냅 설정을 지금의 반대로 바꿔 앱 전역 설정으로 저장한다 — 모든 문서에 적용된다 |
| 구분선 | — | — | — |
| "PDF로 내보내기" | 앞쪽에 PDF 아이콘 | 언제나 | PDF 저장 위치 선택기를 연다(§9.5) |

두 방향 줄은 지금 방향에 체크가 붙는 라디오 모양이다. 방향 항목의 결선 — 유효 축 상태 · 문서별 값 보유자 · 앱 기본값 보유자 — 은 §9.5 이며, 어느 방향 항목도 문서 편집 명령이 아니다(UI-INV1). "회전 90° 맞춤" 은 체크 항목이다 — 체크 설명을 방향 라디오의 "선택됨" 과 다른 "켜짐" 으로 두어 두 표시를 따로 구별한다. 결선(회전 스냅 보유자의 관찰값 · `set`)은 §9.5, 회전에 미치는 효과는 [Editor Spec](../editor/docunote-editor-spec.md) §34 이며, 이 항목도 문서 편집 명령이 아니다. 방향을 바꾸는 순간 화면 중앙이 가리키던 페이지 지점과 배율이 유지된다(§15.2 방향 전환 writer · [ADR-0200](../../Decisions/ADR-0200-페이지배열축의선택과영속과전환.md)).

저장 상태 표면의 행동 계약은 [Editor Spec](../editor/docunote-editor-spec.md) §21.6 이 규정한다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorAppBar.kt:EditorAppBar` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorAppBar.kt:pageFlowAxisLabel` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:composeSaveFailureDetail` · `app/src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorAppBarPageFlowMenuTest.kt` · `app/src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorAppBarRotationSnapMenuTest.kt`

### 18.2 대화상자 [계약]

| 대화상자 | 보유 | 표시 조건 | 닫기 |
|---|---|---|---|
| 복구 제안 | 편집 진입 호스트 | §9.2 | 밖 tap · back 으로 닫히지 않는다 — 복구 · 폐기 중 하나를 골라야 한다([Editor Spec](../editor/docunote-editor-spec.md) §21.4 · [ADR-0046](../../Decisions/ADR-0046-복구스냅샷수명정책.md)) |
| 로드 실패 | 편집 진입 호스트 | §9.2 | 확인 · 밖 tap · back 모두 위로 이동 |
| 페이지 삭제 확인 | Editor 화면 | 페이지 삭제 요청 ∧ tap 시점에 스냅숏한 삭제 대상(사이드바 하이라이트 페이지)이 비어 있지 않음 (대상이 문서에 없으면 스냅숏이 없어 대화상자를 열지 않는다 — [ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md)) | 삭제(오류 색)는 같은 스냅숏의 페이지로 `deletePage` 뒤 닫기, 취소 · 밖 tap · back 은 닫기만 한다. 문면에 대상 페이지 번호를 적는다([ADR-0098](../../Decisions/ADR-0098-페이지삭제확인문면의대상번호표기.md) · [Editor Spec](../editor/docunote-editor-spec.md) §8.7.7). 번호와 지우는 페이지가 같은 스냅숏에서 나온다([ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md)) |
| 저장 실패 상세 | 앱 바 | 오류 드롭다운 "에러 전문 보기" | 닫기 버튼 · 밖 tap · back |

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/RecoveryProposalDialog.kt:RecoveryProposalDialog` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/LoadFailedDialog.kt:LoadFailedDialog` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/DeletePageConfirmDialog.kt:DeletePageConfirmDialog` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorAppBar.kt:EditorAppBar`

### 18.3 알림 — Snackbar 와 Toast [계약]

| 알림 | 채널 | 조건 · 문면 |
|---|---|---|
| 명령 결과 | Editor 화면 루트 Box 하단 중앙의 Snackbar | 최근 명령 결과가 바뀔 때 `editorOutcomeMessage` 가 문면을 내는 결과만 표출한다 — 페이지 격상 · 삭제 실패와 overlay 추가 중 격상 실패([ADR-0029](../../Decisions/ADR-0029-격상실패표면화및관측성정책.md)). 성공 · 무해 결과는 문면이 없다 |
| 이미지 준비 실패 | 명령 결과와 같은 Editor 화면 Snackbar host | 시스템 이미지 선택기로 고른 이미지를 받아들이지 못했을 때(읽기 실패 · 판별 · 디코드 불가 — 준비 결과 `UNREADABLE`, [Image Spec](../image/docunote-image-spec.md) §4.4) `imagePlacementPrepareMessage` 의 "이미지를 넣을 수 없습니다 — 읽을 수 없는 형식이거나 손상된 파일입니다". 준비 성공 · 취소는 알리지 않는다. 준비 코루틴의 완료 콜백이 화면 composition 의 코루틴 스코프에서 띄운다 — 그 사이 화면이 재생성되면 알림은 사라질 수 있다 |
| 저장 실패 | 호스트 Scaffold 의 Snackbar | [Editor Spec](../editor/docunote-editor-spec.md) §21.6 ② — 앱 소유 표출 descriptor 를 host content 가 action · 닫기 버튼과 함께 그린다(action 부착 조건은 §21.6) |
| 지난 세션 저장 실패 | 호스트 Scaffold 의 Snackbar | [Editor Spec](../editor/docunote-editor-spec.md) §21.6 ③ — 기본 Snackbar 렌더 |
| PDF 내보내기 결과 | 앱 수준 알림(Toast — 결과 알림 구현, §8) | "PDF 내보내기 완료" — 이름 충돌로 번호가 붙어 저장됐으면 "같은 이름의 파일이 있어 '{실제 이름}'(으)로 저장했습니다"(긴 Toast) / "PDF 내보내기 실패"(대상이 남았을 수 있으면 그 안내를 붙인 긴 Toast). 화면을 떠난 뒤 끝나도 지금 보이는 화면 위에 뜬다(UI-INV12) |
| 스냅샷 손상 | Toast(호스트) | "스냅샷이 손상되어 복구할 수 없습니다" |

두 Snackbar 채널은 UI-INV4 대로 분리된다. 클립보드 확인 Toast 는 클립보드 host 구현이 띄운다(§4.5).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:editorOutcomeMessage` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:imagePlacementPrepareMessage` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SaveFailureSnackbarHost.kt:SaveFailureSnackbarHost` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SaveFailureSnackbarEffect.kt:SaveFailureSnackbarVisuals` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorContent` · `app/src/main/java/com/starpiece/docunote/presentation/notice/ToastUserNotifier.kt:ToastUserNotifier`

### 18.4 팝업과 시스템 선택기 [계약]

| 표면 | 여는 자리 | 비고 |
|---|---|---|
| element 메뉴 · 텍스트 메뉴 | 콘텐츠 캔버스(§14.4) | 메뉴 골격(`components/`)은 Editor 화면만 소비한다 — 자체 Popup([ADR-0068](../../Decisions/ADR-0068-텍스트선택표면의자체ComposePopup채택.md)) · focus 없음 |
| 색상 팔레트 팝업 | 툴바의 색상 선택 표면 트리거 | 색상 팔레트 모달 창(focus 를 갖는 전체 화면 대화상자 창)의 카드 — 창 밖 전체 dim · 바깥 tap 은 닫기만(소비) · 트리거 아래 기준 배치. 행동 계약 [Editor Spec](../editor/docunote-editor-spec.md) §18.9 · §29 |
| 커스텀 색 편집 팝업 | 색상 팔레트 팝업의 "사용자 지정…" | 같은 창 안에서 색상 팔레트 팝업과 교체되는 카드 — 같은 자리 · 같은 dim · 같은 닫기 규칙. 행동 계약 [Editor Spec](../editor/docunote-editor-spec.md) §18.9 · §29.3 |
| 스포이드 카드 | 색상 팔레트 팝업의 "스포이드"(provider 가 있을 때만) | 같은 창 안에서 교체되는 창 전체 카드 — scrim · 트리거 아래 배치 · 바깥 tap 닫기 없음, 고를 영역 밖 dim(상태바 제외) · 상단 안내 배너, back · Esc 는 색상 팔레트 팝업으로 복귀. 안내 배너는 공용 배너(`compose/components/`). 행동 계약 [Editor Spec](../editor/docunote-editor-spec.md) §18.9 · §29.3 |
| 수식 편집 패널 | INSERT "수식 넣기" · 수식 box 안 손가락 tap(콘텐츠 캔버스 — §14.4) | 색상 팔레트 모달 창과 같은 창 골격(`ModalCardWindow` — focus 를 갖는 전체 화면 대화상자 창 · 양보 1 · 창 밖 전체 dim · 바깥 tap 은 닫기만(소비) · back · Esc 닫기)의 편집 위치 카드 — 위 미리보기 그림 · 아래 소스 칸. 카드 아랫변은 소프트 키보드 위로 올린다. 행동 계약 [Editor Spec](../editor/docunote-editor-spec.md) §35.7 |
| 앱 바 드롭다운(저장 오류 · 더보기) | 앱 바(§18.1) | focus 를 가질 수 있는 별도 window 표면 — [Editor Spec](../editor/docunote-editor-spec.md) §18.7 |
| 시스템 이미지 선택기 | INSERT 이미지 삽입 허브 | 내용 가져오기, MIME `image/*`. 결과 Uri 를 이미지 ViewModel 의 배치 준비에 넘긴다 — 삽입 위치는 사용자가 배치 모드에서 누른 페이지 · 지점이다([Image Spec](../image/docunote-image-spec.md) §12) |
| 시스템 문서 생성 선택기 | 앱 바 PDF 내보내기 | PDF MIME, 제안 파일명(§9.5) |

메뉴가 떠 있을 때의 back 은 Editor 화면의 back 처리기가 받는다(§4.4 · §12.4). 색상 팔레트 모달 창 · 수식 편집 패널 창이 떠 있을 때의 back 은 그 창이 받는다(§4.4 — 스포이드 카드에서는 팝업으로 복귀).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/components/AnchoredContextMenuPopup.kt:AnchoredContextMenuPopup` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/PaletteModalWindow.kt:PaletteModalWindow` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ColorPalettePopup.kt:ColorPalettePopup` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/CustomColorPickerPopup.kt:CustomColorPickerPopup` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/EyedropperCard.kt:EyedropperCard` · `app/src/main/java/com/starpiece/docunote/presentation/compose/components/ModeHintBanner.kt:ModeHintBanner` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:imagePickerLauncher` · `app/src/main/java/com/starpiece/docunote/application/viewmodel/ImageViewModel.kt:prepareImagePlacement` · `app/src/main/java/com/starpiece/docunote/presentation/compose/components/ModalCardWindow.kt:ModalCardWindow` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/FormulaPanelHost.kt:FormulaPanelHost` · `app/src/main/java/com/starpiece/docunote/presentation/formula/panel/FormulaPanelCard.kt:FormulaPanelCard`

### 18.5 페이지 패널 [계약]

페이지 패널은 1 부터 페이지 수(최소 1)까지의 번호를 세로 목록으로 그린다 — 콘텐츠 캔버스의 페이지 배열 축과 무관하게 세로 목록이다. 항목은 번호만 그리는 고정 비율(가로 : 세로 = 0.7) 카드다 — 페이지 미리보기 렌더가 없고 페이지별 용지 · 방향을 반영하지 않는다([Editor Spec](../editor/docunote-editor-spec.md) §26.6). 현재 페이지(§15.4) 항목을 강조하고, 현재 페이지가 바뀌면 그 항목까지 목록을 애니메이션 스크롤한다. 강조된 항목의 페이지(하이라이트 페이지 — 1-based 강조 번호를 페이지 id 로 사상한 값)를 편집 화면이 ViewModel 에 통지하며, 이 페이지가 페이지 삭제 · LAYOUT · 새 페이지 삽입의 대상이다([ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) · [Editor Spec](../editor/docunote-editor-spec.md) §8.7.1). 항목 tap 은 번호를 페이지 id 로 사상해 페이지 점프 요청을 세운다(§15.2 · [Renderer Spec](../renderer/docunote-renderer-spec.md) §16).

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/PageThumbnailPanel.kt:PageThumbnailPanel` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/ThumbnailItem.kt:ThumbnailItem`

---

## 19. 모듈 용어 [계약]

| 용어 | 정의 (이 컨텍스트에서의 의미) | 코드 대응 |
|---|---|---|
| 앱 셸 | 단일 Activity · 합성 루트 · 라우트와 백 스택 · 외부 열기 결선 · 테마 · 표시 서식 유틸 — 본 문서 §4~§8 이 규정하는 부분 | `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:MainActivity` |
| 합성 루트 | setContent 가 세우는 최상위 사슬 — 클립보드 host 제공 → 테마 → 배경 Surface → 내비게이션 호스트(§4.2) | `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt:onCreate` |
| 화면 dim 단계 | 편집 화면 강조 dim 의 농도 — 1단계 0.2 · 2단계 0.5, 색은 테마 scrim(§7.4) | `app/src/main/java/com/starpiece/docunote/presentation/compose/theme/Dim.kt:DimLevel` |
| 외부 열기 대기열 | 외부 열기 가져오기가 등재한 항목 id 의 앱 수명 순서 대기열 — 내비게이션 호스트가 머리를 열고 연 그 id 하나만 꺼낸다(§6.3) | `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/ExternalOpenRequests.kt:ExternalOpenRequests` |
| 이동 가드 | 이동 입력을 그 입력을 낸 destination 이 RESUMED 일 때만 실행하는 람다 래퍼(§5.3 · UI-INV10) | `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/NavigationGuards.kt:rememberResumedOnly` |
| 앱 수명 연산 | 사용자가 확인해 시작한 문서 연산 — 앱 수명 실행기에서 돌아 시작한 화면이 사라져도 끝까지 가고 결과를 앱 수준 알림으로 낸다. 앱 프로세스가 끝나면 함께 끝난다(UI-INV12) | `app/src/main/java/com/starpiece/docunote/application/operation/CompletingOperations.kt:CompletingOperations` |
| SAF 결선 컴포넌트 | 문서 선택기 결과 · 외부 열기 문서의 가져오기 · 내보내기를 한 자리에서 다루는 컴포넌트 — 제공자 호출 IO, 실패한 내보내기의 대상 처분, 결과 알림(§8) | `app/src/main/java/com/starpiece/docunote/presentation/saf/SafDocumentTransfers.kt:SafDocumentTransfers` |
| 편집 진입 호스트 | Editor destination 의 진입 Composable — 항목 id 로 로드하고 복구 게이트를 거쳐 편집 세션을 조립한다(§9) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorScreenHost` |
| 제공 의무 | 기본값이 즉시 실패인 CompositionLocal seam 을 호스팅하는 자리가 반드시 provide 해야 하는 의무(UI-INV6) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/TextClipboardHost.kt:LocalTextClipboardHost` |
| chrome 폰트 | 앱 UI 표면의 텍스트에 쓰는 단일 SANS 패밀리 — 문서 본문 폰트와 별개다(§7.2) | `app/src/main/java/com/starpiece/docunote/presentation/compose/theme/DocunoteFontFamily.kt:buildDocunoteSansFontFamily` |
| 표시 서식 유틸 | 화면 표시 · 파일명 제안 · 알림 문면을 만드는 순수 함수 묶음과, 같은 패키지의 SAF 문서 도우미(§8) | `app/src/main/java/com/starpiece/docunote/presentation/util/` |
| 편집 콘텐츠 | 편집 진입 호스트가 로드 분기를 통과한 뒤 합성하는 Composable — 편집 스코프 · 편집 ViewModel · 호스트 효과 · 앱 바 · Editor 화면을 담는다(§9) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorContent` |
| 진입 게이트 | [Editor Spec](../editor/docunote-editor-spec.md) §22 의 "진입 전 게이트" — 본 문서는 그 분기의 합성 위치를 §9.2 로 규정한다 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:EditorScreenHost` |
| 3단 레이아웃 | Editor 화면의 가로 3분할 — 페이지 패널 120 dp · 콘텐츠 캔버스 나머지 폭 · 툴바 패널 240 dp(§10.2) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt:EditorScreen` |
| 키 인터셉터 | 3단 레이아웃과 IME 통로 필드의 공통 조상에 둔 preview 키 처리기 — focus 를 쥔 자손보다 먼저 키를 본다(§10.2) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorKeyRouting.kt:handleEditorPreviewKey` |
| 명령 허브 | 여러 표면이 합류하는 동작을 한 번 정의해 표면에 넘기는 Editor 화면의 허브 객체(`EditorCommandHub`)와 그 메서드(§12.2) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorCommandHub.kt:onSelectedElementDelete` |
| 스타일 · 삭제 라우터 | 선택 상태에서 스타일 적용 대상과 삭제 대상을 고르는 순수 함수(§12.3) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/SelectedShapeStyleRouter.kt:resolveShapeStyleTarget` |
| 콘텐츠 캔버스 | 뷰포트 변환을 보유하고 문서 본문 · 시각 레이어 · 입력 어댑터 · 컨텍스트 메뉴를 합성하는 Composable(§14 · §15) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` |
| 레이어 스택 | 콘텐츠 앵커 노드 안 시각 레이어의 z 순서와 마운트 조건(§14.2) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` |
| 조작 중 렌더 인계 | 조작 중인 element 의 본체를 도형 · 이미지 레이어가 그리고 본문 Canvas 가 같은 id 를 합성에서 빼는 규칙(§14.3) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:skipElementIds` |
| 렌더 게이트 | element 메뉴 신호가 있으면 텍스트 메뉴 신호를 표출 판정에서만 비우는 하향값 — 항목 · 활성 · back 판정은 원 신호를 본다(§14.4) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/TextContextMenuActions.kt:resolveRenderedTextContextMenuRequest` |
| 뷰포트 writer | 뷰포트 변환을 쓰는 일곱 지점 — 초기 배치 · 방향 전환 · 재-clamp · 페이지 점프 · 커서 추종 · 되돌림 노출 · 제스처(§15.2) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:transformState` |
| 유효 페이지 배열 축 | 이 문서를 보는 페이지 배열 축(상하 · 좌우 — 화면 문구 "페이지 넘김") — 편집 진입 때 문서별 값이 있으면 그것, 없으면 앱 기본값으로 정하고(§9.1), 더보기 메뉴의 방향 선택이 바꾼다. 편집 콘텐츠가 보유한다(§11.1) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt:resolveEntryPageFlowAxis` |
| 적용 페이지 배열 축 | 콘텐츠 캔버스의 렌더 · 입력 · 파생이 지금 쓰는 축 — 문서마다 유효 축으로 시작하고, 유효 축이 바뀌면 방향 전환 writer 가 변환과 함께 바꾼다(§11.2 · §15.2) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:appliedAxis` |
| 방향 전환 writer | 유효 축이 적용 축과 다를 때 화면 중앙이 가리키던 페이지 지점을 새 배열의 화면 중앙에 두고 배율을 유지하는 변환과 새 적용 축을 함께 쓰는 뷰포트 writer(§15.2) | `app/src/main/java/com/starpiece/docunote/presentation/rendering/ViewportCalculator.kt:computeAnchorCenteredTransform` |
| 화면 유지 writer | 페이지 삭제 · LAYOUT 적용이 성공한 직후 한 번, 명령 직전 화면 중앙 앵커를 다시 화면 중앙에 두고 그 프레임의 커서 추종을 건너뛰게 하는 뷰포트 writer(§15.2 · [Renderer Spec](../renderer/docunote-renderer-spec.md) §24.8) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` |
| 축 전환 추종 억제 표지 | 방향 전환만으로 바뀐 커서 추종 키가 추종을 일으키지 않게, 전환 writer 가 남기고 커서 추종이 같은 키를 관측하면 소비하는 일회성 표지(§15.2 — 정의 정본은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §20.1) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorViewportArbiter.kt:axisSwitchFollowMark` |
| 사용자 변형 래치 | 방향 전환 · 페이지 점프 · 커서 추종 · 되돌림 노출 · 제스처 중 하나가 뷰포트를 옮긴 적이 있는지 기록하는 불리언 — 문서가 바뀌면 거짓으로 돌아가고, 참이면 초기 배치가 쓰지 않는다(§15.3) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:userHasTransformed` |
| 뷰포트 앵커 | 재열기 · 재생성 뷰포트 위치 복원의 저장 단위 — 뷰포트 중앙이 가리키던 페이지 지점(페이지 id · 평탄 순번 · page-local EMU 점, 배율 없음). 본 모듈은 로드 경로에서 읽어 초기 배치 입력으로 하향하고 콘텐츠 캔버스의 이탈 캡처 판정을 보유자 기록으로 결선한다(§9.1 · §9.5). 정의 정본은 [Renderer Spec](../renderer/docunote-renderer-spec.md) §24 | `app/src/main/java/com/starpiece/docunote/domain/layout/ViewportAnchor.kt:ViewportAnchor` |
| element 편집 실행 | element 잘라내기 · 복사 · 붙여넣기 · 삭제를 표면(묶음 · 단일 메뉴 · Caret 메뉴 · 올가미 붙여넣기 메뉴 · 키)과 무관하게 한 곳에서 하는 Editor 화면의 실행 객체 — 선택 대상 갈림, 복사 성공 뒤 잘라내기 삭제, 붙여넣기 결과 선택의 미룸(§12.2 · §12.4) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/ElementEditActions.kt:ElementEditActions` |
| 모드 반영 콜백 | 선택 수명 효과 열이 입력 모드 변화에서 정책 처분 직후 부르는 콜백 — 모드를 바꾸며 미룬 선택을 그 처분에 풀리지 않게 적용하는 자리(§12.4) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SelectionLifecyclePolicy.kt:SelectionLifecycleEffects` |

---

## 20. 관련 ADR [위임]

| ADR | 제목 | 본 문서와의 관계 |
|---|---|---|
| [ADR-0148](../../Decisions/ADR-0148-UI조립Spec단일2부구성과화면행동계약의기능Spec귀속.md) | UI 조립 Spec 의 단일 2부 구성과 화면 행동 계약의 기능 Spec 귀속 | 본 문서의 두 부 구성과 부 경계(§1.1), 행동 계약의 기능 Spec 위임(§1.2) |
| [ADR-0002](../../Decisions/ADR-0002-JetpackCompose전면전환.md) | Jetpack Compose 전면 전환 | 단일 Activity 위 Compose 합성(§4) |
| [ADR-0007](../../Decisions/ADR-0007-앱내장폰트채택.md) | 앱 내장 폰트 채택 | chrome 타이포그래피도 같은 내장 폰트 자산을 쓴다(§7.2) |
| [ADR-0011](../../Decisions/ADR-0011-가역Viewport변환계약.md) | 가역 Viewport 변환 계약 (keystone ①) | 정변환 · 역변환 권위의 소비(UI-INV2 · §15) |
| [ADR-0012](../../Decisions/ADR-0012-명령dispatchSSoT.md) | 명령 dispatch SSoT (keystone ②) | 편집 세션 문서 변이의 단일 경로(UI-INV1 · §12) |
| [ADR-0013](../../Decisions/ADR-0013-ViewportCenterPivot채택.md) | Viewport center-pivot 채택 | 정변환 권위의 pivot 정책(UI-INV2 · §15.1) |
| [ADR-0014](../../Decisions/ADR-0014-제스처엔진presentation귀속.md) | 제스처 엔진 presentation 귀속 | 캔버스 입력의 판정 · 라우팅 · 실행 분리(§1.3 ④ · §12.1 · §14.2) |
| [ADR-0019](../../Decisions/ADR-0019-프리셋의도채널의Presentation귀속.md) | 프리셋 의도 채널의 Presentation 귀속 | 여백 · 용지 프리셋 의도를 화면 상태로 보유(§17.3) |
| [ADR-0022](../../Decisions/ADR-0022-Editor기본focus재획득의편집형양보조건화.md) | Editor 기본 focus 재획득의 편집형 양보 조건화 | IME 통로 필드의 focus 재획득 결선(§13.2). 양보 요청을 편집형 필드로 한정한 항은 색상 팔레트 모달 창의 컴포지션 수명 양보에 한해 [ADR-0153](../../Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회.md) 이, 수식 편집 패널 창의 같은 양보에 한해 [ADR-0289](../../Decisions/ADR-0289-수식편집패널은성공한조판마다문서에반영하고패널세션을되돌리기한단위로묶는다.md) 가 부분 대체 |
| [ADR-0024](../../Decisions/ADR-0024-gesture경로document신선도의provider승격.md) | gesture 경로 document 신선도의 provider 승격 | 입력 어댑터에 넘기는 문서 provider(§11.2) |
| [ADR-0026](../../Decisions/ADR-0026-캔버스콘텐츠의viewport경계클리핑소유.md) | viewport 경계 clip 의 Editor 합성층 소유 | viewport 노드의 clip(§14.1) |
| [ADR-0028](../../Decisions/ADR-0028-caret무효화격리철회및소비측단독격리.md) | caret 무효화 격리 철회 — draw 무효화 격리는 소비측 단독 배치 | 격리 layer 는 소비측 노드(본문 Canvas · 페이지 chrome 레이어)만 가지고 caret 같은 무효화 원인측에는 두지 않는다(§14.1) |
| [ADR-0029](../../Decisions/ADR-0029-격상실패표면화및관측성정책.md) | 격상 실패의 사용자 표면화와 관측성 | 명령 결과 Snackbar(§18.3) |
| [ADR-0034](../../Decisions/ADR-0034-여백프리셋의도채널의owner전환재seed.md) | 여백 프리셋 의도 채널의 owner 페이지 전환 재-seed | 여백 프리셋 의도의 재-seed(§17.3) |
| [ADR-0038](../../Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅.md) | 표시 경계의 자기정합 — 매체 · 로드 진입점의 재-layout 채택 | 설치 대상이 스코프 재-layout 산출(§9.4) |
| [ADR-0040](../../Decisions/ADR-0040-Import필터하이브리드정책.md) | Import picker MIME 필터 하이브리드 정책 | 외부 열기 필터는 안내이고 판정은 Import 게이트다(§6.1) |
| [ADR-0045](../../Decisions/ADR-0045-복구실행의편집세션주입의미론.md) | 복구 실행의 편집 세션 주입 의미론 | 복구 진입로의 설치(§9.4) |
| [ADR-0046](../../Decisions/ADR-0046-복구스냅샷수명정책.md) | 복구 스냅샷의 수명 정책 | 진입 전 필수 선택 분기(§9.2 · §18.2) |
| [ADR-0050](../../Decisions/ADR-0050-사용자개시저장의장수명scope실행계약.md) | 사용자 개시 저장의 장수명 scope 실행 계약 | 수동 저장 위임의 실행 스코프(§9.5) |
| [ADR-0051](../../Decisions/ADR-0051-테스트가요구하는프로덕션seam허용원칙.md) | 테스트가 요구하는 프로덕션 seam 의 허용 원칙 | 클립보드 쓰기 seam(§4.5) · CompositionLocal seam(UI-INV6) |
| [ADR-0054](../../Decisions/ADR-0054-저장실패재시도표면의이중화AppBar팝업중개.md) | 저장 실패 재시도 표면의 이중화 — AppBar Error 팝업 중개 | 앱 바 저장 오류 드롭다운(§18.1) |
| [ADR-0055](../../Decisions/ADR-0055-Activity구성변경처리정책과잔여재생성경로보장범위.md) | Activity 구성 변경 처리 정책과 잔여 재생성 경로의 보장 범위 | 구성 변경 선언과 재생성 보장 범위(§4.3 · UI-INV5 · §11.1). 잔여 재생성 경로에서 리셋되는 수용된 성질 가운데 뷰포트 위치 항은 [ADR-0155](../../Decisions/ADR-0155-잔여재생성경로뷰포트위치의재열기영속경로복원.md) 가 부분 대체 — 위치는 Library 가 영속한 뷰포트 앵커로 초기 배치에서 복원되고, 배율 · 나머지 항은 유효. 외부 열기 대기 intent 항은 대상이 사라졌다 — 캡처 즉시 앱 수명에서 가져오기를 시작하고 등재 id 는 앱 수명 대기열에 있다(UI-INV11) |
| [ADR-0066](../../Decisions/ADR-0066-편집엔진LayoutEngine참조의재생성시재바인딩.md) | 편집 엔진 LayoutEngine 참조의 재생성 시 재바인딩 | 재생성 시 재-layout 채택(§9.3 · §9.4) |
| [ADR-0068](../../Decisions/ADR-0068-텍스트선택표면의자체ComposePopup채택.md) | 텍스트 선택 표면의 자체 Compose Popup 채택 | 컨텍스트 메뉴 골격(§14.4 · §18.4) |
| [ADR-0070](../../Decisions/ADR-0070-선택하이라이트렌더의전용레이어귀속과화면엔진세대결속.md) | 선택 하이라이트 렌더의 전용 레이어 귀속과 화면 엔진 세대 결속 | 선택 하이라이트 레이어와 선택 fragment 질의 위치(§14.2) |
| [ADR-0071](../../Decisions/ADR-0071-커서추종스크롤의트리거범위와포인터배치제외.md) | 커서 추종 스크롤의 트리거 범위와 포인터 배치 제외 | 포인터 배치 마크(§15.2) |
| [ADR-0074](../../Decisions/ADR-0074-텍스트클립보드host결선의CompositionLocalseam채택.md) | 텍스트 클립보드 host 결선의 CompositionLocal seam 채택 | 클립보드 host 의 배치 · 제공 의무 · 즉시 실패 기본값(§4.5 · UI-INV6) |
| [ADR-0078](../../Decisions/ADR-0078-컨텍스트메뉴Popup의nonfocusable전역규약.md) | 컨텍스트 메뉴 Popup 의 non-focusable 전역 규약 | 메뉴 골격의 focus 무보유(§14.4). "별도 창은 focus 를 갖지 않는다" 원칙의 적용 범위는 색상 팔레트 모달 창을 예외로 [ADR-0153](../../Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회.md) 이, 수식 편집 패널 창을 예외로 [ADR-0289](../../Decisions/ADR-0289-수식편집패널은성공한조판마다문서에반영하고패널세션을되돌리기한단위로묶는다.md) 가 부분 대체 — 컨텍스트 메뉴 골격 규약은 유효 |
| [ADR-0079](../../Decisions/ADR-0079-초기배치기준높이의IME인셋이전측정높이채택.md) | 초기 배치 기준 높이의 IME 인셋 이전 측정 높이 채택 | IME 추가 축소량 람다와 초기 배치 기준 크기(§10.3 · §15.2) |
| [ADR-0091](../../Decisions/ADR-0091-임의페이지치수입력UI노출과용지의도채널수명.md) | 임의 페이지 치수 입력 UI 노출 | 용지 프리셋 의도의 일회성 수명 — owner 페이지 · 용지 치수가 바뀌면 초기화(§17.3). owner 페이지가 바뀌는 계기는 [ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) 이 사이드바 하이라이트의 소유 페이지 전환으로 부분 대체한다 |
| [ADR-0098](../../Decisions/ADR-0098-페이지삭제확인문면의대상번호표기.md) | 페이지 삭제 확인 문면의 대상 번호 표기 | §18.2 삭제 확인 행의 문면 번호(페이지 패널과 같은 평탄 순번). 번호의 입력과 대상이 문서에 없을 때의 처분은 [ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) 이 부분 대체한다 |
| [ADR-0099](../../Decisions/ADR-0099-콘텐츠캔버스노드extent예산절사채택.md) | 콘텐츠 캔버스 노드 extent 의 플랫폼 예산 절사 채택 | 노드 치수 절사와 원값의 분리(§14.1) |
| [ADR-0100](../../Decisions/ADR-0100-미해상tap접기착지의추종마크제외와포인터배치정의역한정.md) | 미해상 tap 접기 착지의 추종 마크 제외 | 포인터 배치 마크의 제외 조건(§15.2) |
| [ADR-0104](../../Decisions/ADR-0104-Dpad클래스키보드navigation축자체처리와관측축선언경계적용.md) | D-pad 클래스 하드웨어 키보드의 navigation 축 자체 처리 | 구성 변경 선언의 navigation 축(§4.3) |
| [ADR-0105](../../Decisions/ADR-0105-IME세션활성축도입과focus유지세션토글HW무판독페이지밖tap종료.md) | IME 세션 활성 축 도입 | IME 세션 상태와 트리거 결선(§13.3). 비활성 전이 · 비트리거 두 항은 [ADR-0109](../../Decisions/ADR-0109-소프트키보드하강의세션즉시종료와서식표면IME중립화.md) 가 부분 대체해 소프트 키보드 하강 · 앱 전환 · 편집형 필드 진입을 비활성 전이에 더했고(§13.3 트리거 표의 소프트 키보드 하강 · 편집형 양보 획득 · 앱 전환 행), 비활성 전이 항에 색상 팔레트 모달 창 열림을 더하는 부분은 [ADR-0153](../../Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회.md) 이 부분 대체, 펜 스트로크 · 지우개 커서 계기에서 판정으로 거둔 획 · 커서를 빼는 부분은 [ADR-0214](../../Decisions/ADR-0214-손가락펜손가락의시간거리의도판정.md) 가, 활성 전이 항에 수식 편집 패널 닫힘을 더하는 부분은 [ADR-0291](../../Decisions/ADR-0291-수식편집패널이앱안에서닫히면연시점에켜져있던문서입력세션을다시켠다.md) 이 부분 대체(§13.3 패널 닫힘 행) |
| [ADR-0115](../../Decisions/ADR-0115-비collapsed텍스트선택성립시element선택대칭해제.md) | 비어 있지 않은 텍스트 선택이 성립하면 요소 선택을 해제하는 대칭 규칙 | 선택 수명 결선(§12.4) |
| [ADR-0117](../../Decisions/ADR-0117-텍스트선택드래그의뷰포트가장자리자동스크롤과커서추종정의역분리.md) | 텍스트 선택 드래그의 뷰포트 가장자리 자동 스크롤 | 제스처 writer 의 tick(§15.2) |
| [ADR-0118](../../Decisions/ADR-0118-IME세션활성전이의지연focus요청과편집재개tap의서식의도보존.md) | IME 세션 활성 전이의 지연 focus 요청과 편집 재개 tap 의 서식 의도 보존 | 활성 전이 뒤 focus 요청(§13.2) |
| [ADR-0128](../../Decisions/ADR-0128-element선택chrome의화면dp고정과핸들겹침최근접판정.md) | element 선택 chrome 의 화면 dp 고정과 핸들 겹침 최근접 판정 | 화면 길이 환산(§16.2) |
| [ADR-0131](../../Decisions/ADR-0131-되돌림강조의채움페이드형상과시간축Layer소유.md) | 되돌림 강조의 채움 · 페이드 형상과 시간 축 Layer 소유 | 되돌림 강조 레이어의 배치(§14.2) |
| [ADR-0143](../../Decisions/ADR-0143-명령dispatch본문의동기완주계약과비동기전환여지폐기.md) | 명령 dispatch 본문의 동기 완주 계약과 조작 layer 게이트의 mode 단독 복귀 | 조작 중 렌더 인계의 게이트(§14.3) |
| [ADR-0145](../../Decisions/ADR-0145-폭이다른페이지의가로중심축정렬과페이지원점2D단일권위.md) | 폭이 다른 페이지의 가로 중심축 정렬과 페이지 원점 2D 단일 권위 | 재-clamp 의 중심축 보존과 페이지 원점 소비(§15.2 · §16.1) — 상하 배열의 가로 중심축 규칙이며, 좌우 배열은 그 거울(세로 중심축)이다([ADR-0200](../../Decisions/ADR-0200-페이지배열축의선택과영속과전환.md)) |
| [ADR-0165](../../Decisions/ADR-0165-이미지삽입의탭배치모드와누른페이지대상.md) | 이미지 삽입의 탭 배치 모드와 누른 페이지 대상 | 배치 취소 back 처리기의 순위(§4.4) · 배치 모드 Esc(§10.2) · 배치 상태 구독과 캔버스 안 결선(§11.1 · §11.2) · 이미지 삽입 허브와 도구 전환 취소(§12.2) · 배치 모드 진입 정리(§12.4) · 안내 배너 노드와 dim · 고스트 레이어(§14.1 · §14.2) · 시스템 이미지 선택기의 결과 처분(§18.4) |
| [ADR-0172](../../Decisions/ADR-0172-문서위아래밖포인터의연속좌표와선택핸들도달성.md) | 문서 위·아래 밖 포인터의 연속 좌표와 선택 핸들 도달성 | element 이동 중 페이지 전환 판정과 배치 고스트 끌기가 문서 주축 범위 밖 포인터를 가까운 끝 페이지로 보는 규칙(§16.1) — 좌우 배열에서는 왼쪽 · 오른쪽 밖이 그 거울이다 |
| [ADR-0153](../../Decisions/ADR-0153-색상팔레트두팝업의창모달과팔레트IME중립철회.md) | 색상 팔레트 두 팝업의 창 모달과 팔레트 IME 중립 철회 | 색상 팔레트 모달 창이 받는 back 의 순서(§4.4) · 창이 열린 동안의 컴포지션 수명 양보와 키 · IME 수신(§13.2) · 색상 선택 표면의 지목(§17) · 두 팝업이 한 대화상자 창 안에서 교체되는 카드(§18.4) |
| [ADR-0154](../../Decisions/ADR-0154-마지막뷰포트위치의앱로컬항목별사이드카영속과위치전용복원.md) | 마지막 뷰포트 위치의 앱 로컬 항목별 사이드카 영속과 위치 전용 복원 | 로드 경로의 뷰포트 앵커 읽기(§9.1) · 두 로드 결과의 앵커 운반(§9.2) · 이탈 캡처 통지의 기록 결선과 Editor 화면의 값 중계(§9.5) · 앵커 보유자의 상태 소유(§11.1) · 초기 배치 writer 의 앵커 입력(§15.2) |
| [ADR-0155](../../Decisions/ADR-0155-잔여재생성경로뷰포트위치의재열기영속경로복원.md) | 잔여 재생성 경로에서 뷰포트 위치를 재열기와 같은 영속 경로로 복원 | 재생성 보장 목록의 뷰포트 위치 항(UI-INV5) · 재열기와 재생성의 단일 복원 경로(§9.1 · §11.1) — [ADR-0055](../../Decisions/ADR-0055-Activity구성변경처리정책과잔여재생성경로보장범위.md) 의 수용된 성질 중 뷰포트 위치 항을 부분 대체 |
| [ADR-0156](../../Decisions/ADR-0156-래치거짓구간기준변환의초기배치반영판정.md) | 사용자 변형 래치가 거짓인 구간의 기준 변환은 초기 배치 반영 여부로 가른다 | 페이지 점프 · 커서 추종 · 되돌림 노출 세 writer 의 기준값 분기와 초기 배치 commit 기록(§15.2 · §15.3) |
| [ADR-0173](../../Decisions/ADR-0173-색상팔레트스포이드의효과없는문서색과팔레트창안카드.md) | 색상 팔레트 스포이드 — 효과 없는 문서 색 · 팔레트 창 안 세 번째 카드 · 페이지만 · 끌기와 돋보기 · 고른 뒤 격자 복귀 · 최근 색 기록 | 색상 팔레트 모달 창이 받는 back 의 스포이드 카드 처분(§4.4) · 스포이드 고를 영역 · 그림 사상의 위치 환산(§16.1) · 스포이드 그림 provider 의 등록 · 보유 · 하향(§17.2) · 스포이드 카드 표면(§18.4) |
| [ADR-0177](../../Decisions/ADR-0177-지우개크기조절의지름라벨필압스위치와잉크가장자리히트.md) | 지우개 크기 조절 — 펜 두께와 같은 눈금 · 원 지름 라벨 · 필압 반영 스위치(기본 끔) · 잉크 가장자리 히트 | DRAW 탭의 지우개 크기 라벨(원의 지름)과 필압 반영 스위치 입력(§17.2) · 지름 산식의 소비(§2.2 Outbound — 산식 정본은 [Handwriting Spec](../handwriting/docunote-handwriting-spec.md) §2.10) |
| [ADR-0178](../../Decisions/ADR-0178-도구전환시도구별마지막두께기억.md) | 도구 전환 시 도구별 마지막 두께 기억 — 4도구, 색 기억과 같은 구조 · 같은 수명 | 펜 종류별 색 · 두께 기억의 상태 소유(§11.1) · DRAW 탭 결선(§17.2) · 해상 규칙(§17.3) |
| [ADR-0179](../../Decisions/ADR-0179-DRAW탭두께크기슬라이더의시스템터치취소처분.md) | DRAW 탭 펜 두께 · 지우개 크기 슬라이더의 시스템 터치 취소 처분 | DRAW 탭 두께 · 크기 슬라이더의 반영 시점(§17.2 — 손 뗌 1회, 시스템 취소면 반영 없음) |
| [ADR-0187](../../Decisions/ADR-0187-선택범위서식의툴바표시와혼합규칙.md) | 선택 범위 서식의 툴바 표시와 혼합 규칙 | 서식 토글 허브의 단일 필드 패치(§12.2) · HOME 탭 표시값(§17.2) |
| [ADR-0189](../../Decisions/ADR-0189-저장로드실패문면의표면별진단수준과분류운반.md) | 저장 · 로드 실패 문면의 표면별 진단 수준과 분류 운반 | 로드 실패 대화상자 · 복구 제안의 열기 실패 줄 · 사유 줄과 앱 바 저장 실패 상세 대화상자의 문면 — 분류 문면 + 진단 코드, 예외 메시지 · 내부 식별자 미노출(§9.2 · §18.1) |
| [ADR-0191](../../Decisions/ADR-0191-Library변경연산의영속구간취소면역.md) | Library 변경 연산의 영속 구간 취소 면역 | 겹쳐 도착한 intent 로 취소된 Import 가 등재 쓰기를 시작했으면 등록 · 인덱스 저장까지 끝나 Library 에 남는다(§6.4) |
| [ADR-0192](../../Decisions/ADR-0192-IME조합갱신의단일대체명령과조합중서식변경의조합구간즉시적용.md) | IME 조합 갱신의 단일 대체 명령과 조합 중 서식 변경의 조합 구간 즉시 적용 | 서식 · 크기 · 색 허브의 조합 구간 라우팅(§12.2) · 툴바 서식의 조합 구간 적용 결선(§13.4) |
| [ADR-0193](../../Decisions/ADR-0193-IME조합구간표지의화면전용레이어와caret동형밑줄.md) | IME 조합 구간 표지의 화면 전용 레이어와 caret 동형 밑줄 | §14.2 의 Z=2.95 조합 구간 표지 레이어 행 · §13.1 조합 범위 도출 행 · §16.1 위치 환산 행의 근거 — 표지는 콘텐츠 캔버스의 화면 전용 레이어이고 조합 범위는 coordinator 의 읽기 전용 질의가 정한다 |
| [ADR-0194](../../Decisions/ADR-0194-composition범위코루틴결과의메인스레드반영규약.md) | composition 범위 코루틴 결과의 메인 스레드 반영 규약 | UI-INV7(§3) — 결과 반영 스레드를 호출자 문맥의 디스패처와 무관하게 코드로 성립시키는 근거와, 공용 함수 하나 · 흐름 수집 문맥 지정이라는 형태 |
| [ADR-0196](../../Decisions/ADR-0196-편집창focus진입의IME기본소유자리다이렉트.md) | 편집 창 focus 진입의 IME 기본 소유자 리다이렉트 | 편집 진입 호스트의 focus 진입 결선(§9.5) · 컴포지션 트리의 focus 진입 그룹(§10.1) · focus 진입 홀더의 보유(§11.1) · focus 결선의 진입 리다이렉트 항(§13.2) |
| [ADR-0197](../../Decisions/ADR-0197-레거시텍스트필드의상태기반예방전환과붙여넣기되울림종결.md) | 레거시 텍스트 필드의 상태 기반 예방 전환과 붙여넣기 되울림 종결 | 공용 컴포넌트 위치의 상태 기반 외곽선 텍스트 필드 — LAYOUT 탭 mm 필드 · 색상 코드 칸 · 이름 변경 입력 · HOME 줄 간격 칸이 외곽선 결선 하나를 공유한다(§21). 각 칸의 행동 계약은 [Editor Spec](../editor/docunote-editor-spec.md) §26.4 · §18.9 · [Library Spec](../library/docunote-library-spec.md) §11.5 |
| [ADR-0267](../../Decisions/ADR-0267-여러문단선택의정렬줄간격표시는모두같을때만보이고섞이면꺼짐빈칸이다.md) | 여러 문단 선택의 정렬 · 줄 간격 표시는 모두 같을 때만 보이고 섞이면 꺼짐 · 빈 칸이다 | HOME 탭 정렬 버튼 · 줄 간격 칸의 표시값 입력(§17.2)과 허브의 문단 정렬 · 줄 간격 행(켜진 버튼 · 같은 값 무발송) |
| [ADR-0271](../../Decisions/ADR-0271-편집형칸편집중문서조작이탈은조작이커서를옮기기전에칸의편집을확정한다.md) | 편집형 칸 편집 중 문서 조작 이탈은 조작이 커서 · 선택을 옮기기 전에 칸의 편집을 확정한다 | 캔버스 입력 상향 콜백의 커서 · 선택 변경 직전 훅(`CanvasInputCallbacks.onSelectionChanging`)과 Editor 화면의 결선(편집형 칸 focus 해제) |
| [ADR-0268](../../Decisions/ADR-0268-HOME탭앵커열기의줄간격칸편집중값제자리확정.md) | HOME 탭 앵커 열기는 줄 간격 칸의 편집 중 값을 focus 를 놓지 않고 그 자리에서 확정한다 | HOME 탭(§17.2)의 글꼴 크기 앵커 · 줄 간격 프리셋 버튼이 열릴 때 줄 간격 칸의 편집 중 값을 제자리에서 확정하는 결선 — 행동 계약은 [Editor Spec](../editor/docunote-editor-spec.md) §18.9 |
| [ADR-0200](../../Decisions/ADR-0200-페이지배열축의선택과영속과전환.md) | 페이지 배열 축(상하 · 좌우)의 선택 · 영속 · 전환 | 로드 경로의 유효 축 해상과 합성 전 확정(§9.1 · §9.2) · 메뉴 결선과 편집 명령 밖 경계(UI-INV1 · §9.5) · 재생성 보장 목록의 축 항(UI-INV5) · 유효 축과 적용 축의 상태 소유(§11.1 · §11.2) · 방향 전환 writer(§15.2) · 현재 페이지의 주축 판정(§15.4) · 앱 바 더보기 메뉴의 방향 라디오 두 줄과 "지금 방향을 기본값으로"(§18.1) |
| [ADR-0201](../../Decisions/ADR-0201-pan경계의주축화면중앙과교차축여유중앙수렴.md) | pan 경계의 주축 화면 중앙 한계와 교차축 여유 중앙 수렴 | 모든 writer 결과가 지나는 이동 범위 제한의 축 역할 규칙 — 방향 전환 결과의 clamp 통과와 재-clamp(§15.2), 현재 페이지 파생의 첫 가시 페이지 귀속이 방어 갈래인 이유(§15.4 — 화면 중앙이 문서 주축 범위 안에 머문다) |
| [ADR-0202](../../Decisions/ADR-0202-커서추종과되돌림노출의양축최소이동.md) | 커서 추종과 되돌림 노출의 양축 최소 이동 | 커서 추종 키에 caret 페이지 원점의 주축 성분만 넣는 규칙(§15.2 · §16.1) |
| [ADR-0209](../../Decisions/ADR-0209-스타일러스지우개끝의입력모드우선과지우개도구설정.md) | 스타일러스 지우개 끝의 입력 모드 우선과 지우개 도구 설정 | 지우개 끝 설정의 산출 · 전달(§17.3 상태 소유 행) |
| [ADR-0210](../../Decisions/ADR-0210-도형도구1회성무장의그리기완결소비와취소유지.md) | 도형 도구 1회성 무장의 그리기 완결 소비와 취소 유지 | §12.4 도형 도구 해제 행 — 완결 횟수 증가 관찰 |
| [ADR-0213](../../Decisions/ADR-0213-dnote내보내기선택기요청MIME분리와출력잘라내기모드.md) | `.dnote` 내보내기 선택기의 요청 MIME 분리와 내보내기 출력의 잘라 내기 모드 | SAF 출력 스트림을 잘라 내기 모드로 여는 출력 열기 함수와 그 빈 대상 한정 폴백(§8), Editor 의 PDF 내보내기 결선(§9.5) |
| [ADR-0214](../../Decisions/ADR-0214-손가락펜손가락의시간거리의도판정.md) | 손가락 펜 손가락의 시간 · 거리 의도 판정 | §13.3 손글씨 스트로크 · 지우개 행 — 라이브 획 · 지우개 커서의 있음 → 없음 전이가 아니라 손글씨 ViewModel 의 놓음 · 소멸 횟수 증가를 관측하는 결선(판정으로 거둔 획 · 커서는 세지 않는다). 판정 규칙 정본 [Gesture Spec](../gesture/docunote-gesture-spec.md) §17, 세션 규칙 정본 [Editor Spec](../editor/docunote-editor-spec.md) §18.8 |
| [ADR-0221](../../Decisions/ADR-0221-원본조회는렌더매체문맥이운반한다.md) | 원본 조회는 렌더 매체 문맥이 운반한다 | §9.3 · §9.4 편집 ViewModel 이 연 문서의 본문 저장소를 받아 설치하고 원본 조회를 위임 고정 인스턴스로 내놓으며 편집 캔버스가 그 인스턴스를 쓰는 결선, §9.5 Editor PDF 가 원본 저장소 보유를 하나 더 얻어(`shareBodies`) 출력 포트에 원본 조회로 넘기는 결선의 근거 |
| [ADR-0217](../../Decisions/ADR-0217-원본상주범위와LOD표시.md) | 원본 상주 범위와 LOD 표시 | §22 편집 캔버스가 보이는 페이지 집합을 상주 관리자에 넘기고, 원본이 오르면 콘텐츠를 다시 그리는 결선의 근거 |
| [ADR-0225](../../Decisions/ADR-0225-원본상주바이트예산은힙상한의16분의1.md) | 원본 상주 바이트 예산은 힙 상한의 1/16 | §22 상주 관리자가 받는 예산 — 편집 ViewModel 정의가 힙 상한으로 정한다 |
| [ADR-0226](../../Decisions/ADR-0226-편집화면진입은전본문항목을검증만하고손상이면열지않는다.md) | 편집 화면 진입은 전 본문 항목을 검증만 하고 손상이면 열지 않는다 | §9.1 3 단계의 진입 검증, §9.2 복구 진입이 다시 검증하지 않는 근거 |
| [ADR-0227](../../Decisions/ADR-0227-외부dnote입력은크기정책없이메모리에올릴수없는크기만기술상한으로거부한다.md) | 외부 .dnote 입력은 크기 정책 없이 메모리에 올릴 수 없는 크기만 기술 상한으로 거부한다 | §8 Import 실패 문면의 "너무 큼" 분류 — 기술 상한 초과와 메모리 부족을 같은 문면으로 안내하는 근거 |
| [ADR-0230](../../Decisions/ADR-0230-편집비트맵캐시는편집세션해제때비운다.md) | 편집 비트맵 캐시는 편집 세션 해제 때 비운다 | §22 편집 비트맵 캐시 항 — 편집 ViewModel 정의가 생성 때 한 번 해제 콜백을 등록하고 Activity 재생성은 비우지 않는 결선의 근거(적용 형태 1 · 2항 부분 대체 — ADR-0249) |
| [ADR-0233](../../Decisions/ADR-0233-페이지단위명령의대상은사이드바하이라이트페이지.md) | 페이지 단위 명령의 대상은 사이드바 하이라이트 페이지 | §12 INSERT · LAYOUT 행 · §18.2 삭제 확인 행 · §18.5 강조 항목의 통지 — 편집 화면이 하이라이트 페이지를 ViewModel 에 통지하고, 삭제는 tap 시점 스냅숏으로 문면과 대상을 정한다 |
| [ADR-0234](../../Decisions/ADR-0234-페이지명령뒤커서보존과적용전화면중앙자리유지.md) | 페이지 명령 뒤 커서 보존과 적용 전 화면 중앙 자리 유지 | §15.2 writer 7(화면 유지) · 커서 추종 무동작 규칙의 미처리 화면 유지 요청 |
| [ADR-0241](../../Decisions/ADR-0241-사용자가확인한문서연산은앱수명에서완주하고결과는앱수준알림으로뜬다.md) | 사용자가 확인한 문서 연산은 앱 수명에서 완주하고 결과는 앱 수준 알림으로 뜬다 | UI-INV12 · §6.3 외부 열기 가져오기 · §8 SAF 결선과 결과 알림 · §9.5 Editor PDF 내보내기 · §18.3 PDF 내보내기 결과 행 |
| [ADR-0242](../../Decisions/ADR-0242-외부열기성공은Library위로교체해Editor를연다.md) | 외부 열기 성공은 Library 위로 교체해 Editor 를 연다 | UI-INV11 · §5.2 외부 열기 성공 행 · §6.3 대기열 소비 |
| [ADR-0243](../../Decisions/ADR-0243-Library루트back은플랫폼기본처분을따른다.md) | Library 루트 back 은 플랫폼 기본 처분을 따른다 | §4.1 back 콜백 미등록 · §4.4 순위 5 와 Library 루트 back |
| [ADR-0244](../../Decisions/ADR-0244-내보내기실패시내용이비워진대상문서는지운다.md) | 내보내기 실패 시 내용이 비워진 대상 문서는 지운다 | §8 실패한 내보내기의 대상 처분 · §9.5 Editor PDF 의 실패 처분 |
| [ADR-0245](../../Decisions/ADR-0245-외부열기를받는Activity는앱의단일task에둔다.md) | 외부 열기를 받는 Activity 는 앱의 단일 task 에 둔다 | §4.1 launchMode 행 · §6.2 기존 인스턴스 캡처 · UI-INV11 |
| [ADR-0238](../../Decisions/ADR-0238-렌더파이프라인은문서만그리고화면표시효과는형제레이어가그린다.md) | 렌더 파이프라인은 문서만 그리고 화면 표시 효과는 형제 레이어가 그린다 | §14.1 3항 페이지 chrome 레이어 · §14.2 본문 Canvas 아래 행의 근거 — 페이지 chrome 은 변환 노드 첫 자식의 화면 전용 레이어가 그린다 |
| [ADR-0240](../../Decisions/ADR-0240-콘텐츠Canvas재기록은가시페이지집합과문서변경으로한정한다.md) | 콘텐츠 Canvas 재기록은 가시 페이지 집합 · 문서 변경으로 한정한다 | §14.1 3항 · 4항 · 5항의 페이지 chrome 레이어 · 본문 Canvas · 콘텐츠 앵커 노드의 같은 배치 · 가시 페이지가 그대로인 pan · 확대의 재기록 없음 |
| [ADR-0246](../../Decisions/ADR-0246-편집화면의프레임단위상태는그리는단계에서읽고뷰포트변환은composition밖에서읽는다.md) | 편집 화면의 프레임 단위 상태는 그리는 단계에서 읽고 뷰포트 변환은 composition 밖에서 읽는다 | UI-INV9 · §3.1 의 근거, §14.1 2항 · 5항의 읽기 단계, §14.4 의 메뉴 host, §15.1 의 소비 방식 |
| [ADR-0247](../../Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md) | 편집 화면 원본 이미지 비트맵은 그리기 밖에서 디코드하고 준비 전에는 LOD 를 그린다 | §22 원본 비트맵 준비 신호 · 보존 범위 하향 · 스포이드의 원본 비트맵 대기 결선 |
| [ADR-0248](../../Decisions/ADR-0248-편집화면뷰포트변환은명시GraphicsLayer속성으로배치단계에서반영한다.md) | 편집 화면의 뷰포트 변환은 명시 GraphicsLayer 속성으로 배치 단계에서 반영한다 | UI-INV9 · §3.1 의 변환 읽기 위치, §14.1 2항의 명시 변환 layer · 쓰기 지점 하나, §15.1 변환 노드 인자의 소비 방식 |
| [ADR-0249](../../Decisions/ADR-0249-편집이미지비트맵캐시는지금편집세션의해제에서만전부비운다.md) | 편집 이미지 비트맵 캐시는 지금 편집 세션의 해제에서만 전부 비운다 | §22 편집 비트맵 캐시 항의 세션 시작 · 해제 결선과 스포이드 대기의 세션 표지 |
| [ADR-0250](../../Decisions/ADR-0250-편집화면변환노드의여백은viewport를최소배율로나눈값으로배율과무관하게둔다.md) | 편집 화면 변환 노드의 여백은 viewport 를 최소 배율로 나눈 값으로 배율과 무관하게 둔다 | §3.1 의 content origin 배치, §14.1 2항 · 3항 · 4항 · 5항의 여백 offset, §15.1 변환 노드 인자 |
| [ADR-0254](../../Decisions/ADR-0254-pagelocal좌표를content픽셀에놓는위치계산은공개위치합성함수하나가맡는다.md) | page-local 좌표를 content 픽셀에 놓는 위치 계산은 공개 위치 합성 함수 하나가 맡는다 | UI-INV3 · §16 · §16.1 의 위치 환산 경로와 §2.2 Outbound 의 위치 합성 행 |
| [ADR-0255](../../Decisions/ADR-0255-렌더경로의dpi는매체문맥하나에서읽고렌더러는dpi를생성인자로받지않는다.md) | 렌더 경로의 dpi 는 매체 문맥 하나에서 읽고 렌더러는 dpi 를 생성 인자로 받지 않는다 | §16.3 dpi 의 출처 · UI-INV3 의 단일 화면 dpi |
| [ADR-0262](../../Decisions/ADR-0262-렌더스택조립은Rendering모듈의조립함수하나가맡고매체차이는이미지비트맵캐시인자로만표현한다.md) | 렌더 스택 조립은 Rendering 모듈의 조립 함수 하나가 맡고 매체 차이는 이미지 비트맵 캐시 인자로만 표현한다 | §9.3 스코프 공유 의존 묶음이 렌더 스택 조립 함수의 산출 가운데 편집 화면이 쓰는 부분을 담고, 편집 화면 · PDF · 썸네일이 같은 조립을 쓰는 근거 |
| [ADR-0257](../../Decisions/ADR-0257-편집화면뷰포트writer는중재기하나가코드에적힌순서로처리한다.md) | 편집 화면 뷰포트 writer 는 중재기 하나가 코드에 적힌 순서로 처리한다 | §15 의 변환 보유자 · §15.2 writer 처리 순서 · §15.3 래치 소유, §11.1 중재기 · 문서별 뷰포트 상태 |
| [ADR-0269](../../Decisions/ADR-0269-이미지삽입원본크기는기기와무관한고정96dpi로환산한다.md) | 이미지 삽입 원본 크기는 기기와 무관한 고정 96 dpi 로 환산한다 | §16.3 이미지 삽입 경로가 화면 dpi 를 쓰지 않고 이미지 ViewModel 이 dpi 를 받지 않는 근거, §10.1 편집 세션 부품 조립의 ViewModel 인자 |
| [ADR-0272](../../Decisions/ADR-0272-로그는로깅포트와Android구현객체하나로내고비디버그빌드는info이상을낸다.md) | 로그는 로깅 포트와 Android 구현 객체 하나로 내고 비디버그 빌드는 info 이상을 낸다 | 화면 조립 · 입력 어댑터 · SAF 결선 · 진입 Activity 가 Android 구현 객체를 직접 부르는 근거(§2.2) |
| [ADR-0274](../../Decisions/ADR-0274-도형이미지회전은화면상각도를90도배수에자석형으로붙이고Shift와설정으로끈다.md) | 도형 · 이미지 회전은 화면상 각도를 90° 배수에 자석형으로 붙이고 Shift 와 설정으로 끈다 | §9.5 회전 스냅 행(보유자 수집 · 입력 어댑터까지 하향) · §11.1 회전 스냅 보유자 행 · §18.1 "회전 90° 맞춤" 항목의 근거 — 회전 동작 규칙의 정본은 [Editor Spec](../editor/docunote-editor-spec.md) §34 |
| [ADR-0275](../../Decisions/ADR-0275-번들서드파티고지의정본은APK자산LICENSEtxt하나이고앱화면은그전문을보인다.md) | 번들 서드파티 고지의 정본은 APK 자산 LICENSE.txt 하나이고 앱 화면은 그 전문을 보인다 | 오픈소스 라이선스 화면의 본문 원천 · 화면 형태(§5.4) |
| [ADR-0278](../../Decisions/ADR-0278-화면dim은테마scrim에두단계농도를씌운정의하나와구멍뚫기그리기하나로둔다.md) | 화면 dim 은 테마 scrim 에 두 단계 농도를 씌운 정의 하나와 구멍 뚫기 그리기 하나로 둔다 | §7.4 화면 dim 단계 · §14.2 레이어 표의 crop 미리보기 · 배치 dim |
| [ADR-0276](../../Decisions/ADR-0276-이미지자르기모드의회전은croprect를돌리고이미지는화면에고정하며croprect드래그는source안에서옮긴다.md) | 이미지 자르기 모드의 회전은 crop rect 를 돌리고 이미지는 화면에 고정하며, crop rect 드래그는 source 안에서 옮긴다 | UI-INV9 의 그리기 단계 읽기 대상(회전 핸들 끌기 표시)와 crop 세션 예외 문면, §3.1 표 행 | 
| [ADR-0289](../../Decisions/ADR-0289-수식편집패널은성공한조판마다문서에반영하고패널세션을되돌리기한단위로묶는다.md) | 수식 편집 패널은 성공한 조판마다 문서에 반영하고 패널 세션을 되돌리기 한 단위로 묶는다 | UI-INV1 의 수식 편집 진입 · §11.1 패널 보유자 행 · §15.2 패널 열림 추종 키 · §18.4 패널 행 · §14.4 패널 앵커 |
| [ADR-0290](../../Decisions/ADR-0290-수식box안손가락tap은caret을놓지않고그수식의편집패널을연다.md) | 수식 box 안 손가락 tap 은 caret 을 놓지 않고 그 수식의 편집 패널을 연다 | §18.4 패널 행의 여는 자리 · §14.4 |
| [ADR-0291](../../Decisions/ADR-0291-수식편집패널이앱안에서닫히면연시점에켜져있던문서입력세션을다시켠다.md) | 수식 편집 패널이 앱 안에서 닫히면 연 시점에 켜져 있던 문서 입력 세션을 다시 켠다 | §13.3 패널 닫힘 트리거 행 · §11.1 IME 세션 상태기계 행(재개 대기) |
| [ADR-0292](../../Decisions/ADR-0292-수식편집패널이열린동안편집화면크기를연순간그대로고정해키보드로줄지않게한다.md) | 수식 편집 패널이 열린 동안 편집 화면 크기를 연 순간 그대로 고정해 키보드로 줄지 않게 한다 | §10.3 예외 · §9.5 패널 열림 → 콘텐츠 인셋 고정 행 · §11.1 호스트 지역 상태 행 |
| [ADR-0293](../../Decisions/ADR-0293-수식이섞인선택의앱전용표현은클립설명의extras에싣는다.md) | 수식이 섞인 선택의 앱 전용 표현은 클립 설명의 extras 에 싣는다 | 클립보드 host 의 쓰기 · 읽기 · 코덱 주입(§4.5) |
| [ADR-0295](../../Decisions/ADR-0295-수식이든조각의붙여넣기는작업스레드에서준비하고메인에서적용한다.md) | 수식이 든 조각의 붙여넣기는 작업 스레드에서 준비하고 메인에서 적용한다 | 준비된 붙여넣기 적용 허브 · 편집 화면 수집(§12.2) |
| [ADR-0298](../../Decisions/ADR-0298-올가미는입력모드이고올가미모드에서스타일러스는언제나올가미를그리며선택조작은손가락이한다.md) | 올가미는 입력 모드이고 올가미 모드에서 스타일러스는 언제나 올가미를 그리며 선택 조작은 손가락이 한다 | 도구 상태의 올가미 모드 · 종류 필터(§11.1), 올가미 도구 · 필터 허브와 올가미 모드의 펜 버튼(§12.2), 올가미 모드 이탈 해제(§12.4), IME 세션 올가미 도구 트리거(§13.3), DRAW 탭(§17.2) |
| [ADR-0300](../../Decisions/ADR-0300-묶음선택은한페이지소유이며이동은비악화벽과포인터기준페이지전환을따르고변경은다건원자명령하나다.md) | 묶음 선택은 한 페이지 소유이며 이동은 비악화 벽과 포인터 기준 페이지 전환을 따르고 변경은 다건 원자 명령 하나다 | 올가미 controller 의 composition 소유(§11.1), 묶음 선택 · 이동 미리보기 레이어와 이동 중 합성 제외(§14.2 · §14.3), 묶음 메뉴(§14.4), IME 관측의 묶음 선택 · 이동(§13.3) |
| [ADR-0301](../../Decisions/ADR-0301-element클립보드는앱안문서간이고시스템클립보드표지로최신클립을가른다.md) | element 클립보드는 앱 안 문서 간이고 시스템 클립보드 표지로 최신 클립을 가른다 | 표지 포트의 클립보드 host 겸 구현 · `LocalElementClipMarker`(§4.5), 앱 수명 element 클립보드(§11.1), element 편집 실행 · Caret 붙여넣기 허브 갈래(§12.2), element 경로 키(§12.1), 붙여넣기 결과 선택의 모드 반영 콜백(§12.4), 올가미 붙여넣기 메뉴(§14.4) |
| [ADR-0302](../../Decisions/ADR-0302-묶음이동미리보기는grab시점기하를한번기록하고레이어이동으로옮기며비용은같은문서단일element끌기대비로판정한다.md) | 묶음 이동 미리보기는 grab 시점 기하를 한 번 기록하고 레이어 이동으로 옮기며 비용은 같은 문서 단일 element 끌기 대비로 판정한다 | 묶음 선택 층의 세 노드 · 레이어 이동 · 원본 신호(§14.2), 묶음 메뉴 host 의 경계 읽기(§14.4) |
| [ADR-0307](../../Decisions/ADR-0307-고른획의페이지밖몫은묶음선택층이같은잉크로그린다.md) | 고른 획의 페이지 밖 몫은 묶음 선택 층이 같은 잉크로 그린다 | §14.2 2.73 층 본체 노드 · §14.3 이동 중 렌더 인계(자르지 않음) · 멈춘 묶음의 페이지 밖 몫 |
| [ADR-0308](../../Decisions/ADR-0308-element조작이페이지벽에막히면막힌변의접촉구간을파랑네온으로잠깐밝힌다.md) | element 조작이 페이지 벽에 막히면 막힌 변의 접촉 구간을 파랑 네온으로 잠깐 밝힌다 | §14.2 z 2.74 `BoundaryHighlightLayer` 행 · §11.1 막힘 상태 구독 · UI-INV9 프레임 단위 상태 열거의 경계 막힘 상태 |
| [ADR-0310](../../Decisions/ADR-0310-편집화면의이웃페이지사이에간격을두고간격안포인터는가까운페이지의사각형밖으로처분한다.md) | 편집 화면의 이웃 페이지 사이에 간격을 두고, 간격 안 포인터는 가까운 페이지의 사각형 밖으로 처분한다 | §15.4 현재 페이지의 소속 띠 경계 · §16.1 배치 고스트 누르기 행의 간격 표지 · 끌기 행의 간격 중간점 band |
| [ADR-0311](../../Decisions/ADR-0311-편집화면페이지chrome은그림자없이용지바로바깥화면1px테두리만그린다.md) | 편집 화면 페이지 chrome 은 그림자 없이 용지 바로 바깥의 화면 1 px 테두리만 그린다 | §14.1 3항 페이지 chrome 레이어의 용지 바로 바깥 화면 1 px 띠 · 배율 파생 상태 · pinch 프레임에만 재기록, §14.2 본문 Canvas 아래 행 |

---

## 21. 관련 코드 위치 [계약]

| 목적 | 경로 |
|---|---|
| 앱 진입 Activity (합성 루트 · 외부 열기 캡처와 제출) | `app/src/main/java/com/starpiece/docunote/presentation/view/MainActivity.kt` |
| 매니페스트 (Activity 속성 · intent 필터) | `app/src/main/AndroidManifest.xml` |
| 내비게이션 호스트 · 라우트 · 이동 가드 · 외부 열기 대기열 | `app/src/main/java/com/starpiece/docunote/presentation/compose/navigation/` |
| SAF 결선 컴포넌트 · 제공자 호출 경계 · Import 표시명 | `app/src/main/java/com/starpiece/docunote/presentation/saf/` |
| 앱 수명 연산 실행기 · 결과 알림 포트 · 결과 알림 구현 | `app/src/main/java/com/starpiece/docunote/application/operation/` · `app/src/main/java/com/starpiece/docunote/application/notice/` · `app/src/main/java/com/starpiece/docunote/presentation/notice/` |
| 테마 · 화면 dim 단계 | `app/src/main/java/com/starpiece/docunote/presentation/compose/theme/` |
| 화면 dim 구멍 뚫기 그리기 | `app/src/main/java/com/starpiece/docunote/presentation/rendering/util/DimOverlay.kt` |
| 표시 서식 유틸 · SAF 문서 도우미 | `app/src/main/java/com/starpiece/docunote/presentation/util/` |
| 공통 seam (클립보드 host · 포인터 시각 시계) · 클립보드 host 구현 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/TextClipboardHost.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/UptimeClock.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SystemTextClipboardHost.kt` |
| Editor destination 진입 호스트 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreenHost.kt` |
| Library destination 화면 · 그 상태 보유자 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/library/LibraryScreen.kt` · `app/src/main/java/com/starpiece/docunote/application/library/LibraryViewModel.kt` |
| 오픈소스 라이선스 destination 화면 · 번들 고지 자산 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/licenses/` · `app/src/main/assets/LICENSE.txt` |
| Editor 화면 전용 메뉴 골격 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/components/` |
| 일시 모드 공용 안내 배너 (이미지 배치 모드 · 스포이드 카드) · 상태 기반 외곽선 텍스트 필드 (LAYOUT 탭 mm 필드 · 색상 코드 칸 · 이름 변경 입력 · HOME 줄 간격 칸) | `app/src/main/java/com/starpiece/docunote/presentation/compose/components/` | 
| 모달 카드 창 골격 (색상 팔레트 · 수식 편집 패널) | `app/src/main/java/com/starpiece/docunote/presentation/compose/components/ModalCardWindow.kt` |
| 수식 편집 패널 (보유자 · 창 호스트 · 카드) | `app/src/main/java/com/starpiece/docunote/application/formula/FormulaPanelViewModel.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/FormulaPanelHost.kt` · `app/src/main/java/com/starpiece/docunote/presentation/formula/panel/` |
| Editor 화면 (컴포지션 루트 · 본문) · 도구 상태 · 편집 세션 부품 · IME 세션 · 선택 수명 · 명령 허브 · 키 라우팅 · 진입 판정 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorScreen.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorToolState.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorSessionParts.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorImeSession.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/SelectionLifecyclePolicy.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorCommandHub.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorKeyRouting.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorEntryDecision.kt` |
| 콘텐츠 캔버스 (본문 · 인자 묶음 · 콘텐츠 레이어 · 등록 효과 · 뷰포트 중재기와 writer 효과 · 레이어 스택 · 메뉴 anchor) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvasBindings.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorContentLayers.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvasRegistrations.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorViewportArbiter.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/ContentCanvasNodeExtentBudget.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/RevealGeometryResolver.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/CurrentPageIndexMapping.kt` |
| 편집 진입 호스트 부속 (생명주기 효과 · 저장 실패 표출 · 앱 바 · 대화상자 · focus 진입 홀더 · 진입 리다이렉트) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/` |
| 시각 레이어 · 입력 어댑터 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/` |
| 화면 모델 (메뉴 항목 · anchor · 핸들 기하 · chrome 규격 · 라우터) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/model/` |
| 툴바 패널 · 탭 | `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ToolbarPanel.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/HomeTab.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/DrawTab.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/InsertTab.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/LayoutTab.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ColorButton.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/TextColors.kt` |
| 툴바 부품 (색상 팔레트 · 아이콘 · 치수 · 펜 색 · 두께 기억) | `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/` |
| 페이지 패널 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/PageThumbnailPanel.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/ThumbnailItem.kt` |
| 텍스트 메뉴 항목 산출 · 렌더 게이트 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/TextContextMenuActions.kt` |
| IME · focus 유틸 · 포인터 시스템 터치 취소 판별 · 슬라이더 취소 래치 · composition 코루틴의 메인 복귀 | `app/src/main/java/com/starpiece/docunote/presentation/compose/util/` |
| 올가미 · element 클립보드 결선(세션 조립 · 편집 실행 · 표지 지역값) | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/EditorSessionParts.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/ElementEditActions.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/editor/TextClipboardHost.kt` |
| 올가미 레이어 · 메뉴 | `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/LassoSelectionLayer.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/layers/LassoPreviewLayer.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/components/LassoContextMenus.kt` |

---

## 22. 원본 상주 결선 [계약]

편집 화면의 획 · 이미지 원본은 열 때 메모리에 올리지 않는다(§9.1 3 단계 — 검증만. 2.x 문서는 열기가 전부 고정한다 — [Editor Spec](../editor/docunote-editor-spec.md) §33.1). 무엇을 메모리에 둘지는 편집 ViewModel 이 소유한 원본 상주 관리자가 정하고([Editor Spec](../editor/docunote-editor-spec.md) §33), 화면은 입력 하나와 신호 하나를 주고받는다. 이미지 원본은 메모리에 오른 뒤 편집 비트맵 캐시의 작업자가 그리기 밖에서 비트맵으로 디코드하며, 화면은 그 캐시와도 입력 하나(보존 범위)와 신호 하나(준비 신호)를 주고받는다([ADR-0247](../../Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md)).

- **보이는 페이지 하향** — 콘텐츠 캔버스는 가시 페이지 목록에서 페이지 id 집합을 만들어 ViewModel 의 `onVisiblePagesChanged` 로 넘긴다. 목록은 스크롤 · 확대 프레임마다 새로 산출되지만 집합이 같으면 다시 넘기지 않는다(효과의 키가 집합 값). 배율은 넘기지 않는다([ADR-0217](../../Decisions/ADR-0217-원본상주범위와LOD표시.md) 1항).
- **원본 적재 신호** — ViewModel 의 `residencyEpoch` 는 원본이 메모리에 오를 때마다 오른다. 콘텐츠 캔버스는 이 흐름을 메인 수집 문맥으로 모으고(UI-INV7) 콘텐츠 Canvas 의 그리기 단계에서 읽는다 — 원본이 오르면 그 Canvas 의 그리기만 다시 돌아, 원본이 없어 LOD 로 그린 획 · 이미지가 원본으로 바뀐다. 문서 값 · 레이아웃은 바뀌지 않는다. 다른 레이어(되돌림 강조 등)는 이 신호를 읽지 않는다 — 되돌림 강조는 강조 · 가시 페이지가 바뀌어 그릴 항목을 다시 만들 때 그 시점의 원본을 본다.
- **원본 비트맵 준비 신호** — 편집 비트맵 캐시의 `readyEpoch`(`ScreenOriginalBitmaps` — 의존 묶음 `EditorDependencies.screenOriginalBitmaps` 로 편집 캔버스에 하향, 이미지 렌더러가 쓰는 캐시와 같은 인스턴스)는 원본 이미지 비트맵 하나가 준비되거나 손상으로 확정될 때마다 오른다. 값은 작업자 스레드에서 오르므로 콘텐츠 캔버스가 메인 수집 문맥으로 모으고(UI-INV7), 콘텐츠 Canvas · 선택 이미지 레이어 · 배치 고스트가 각자 그리기 단계에서 읽는다 — 준비되면 그 Canvas 들의 그리기만 다시 돌아, 원본 비트맵이 준비되기 전에 LOD 로 그린 이미지가 원본으로 바뀐다([Renderer Spec](../renderer/docunote-renderer-spec.md) §26).
- **원본 비트맵 보존 범위 하향** — 콘텐츠 캔버스는 가시 페이지의 이미지 전부 · 화면 주축 구간을 양쪽으로 화면 주축 길이 1 개만큼 넓힌 띠에 표시 범위가 걸친 이미지 · 이미지 배치 고스트의 원본 키 집합을 캐시의 `retain` 으로 넘긴다. 변환 · viewport 크기 · 문서 · 가시 페이지 · 고스트가 바뀔 때마다 그리기 밖에서 다시 계산하되 집합이 같으면 넘기지 않는다(재구성 · 재기록 없음). 문서 · 가시 페이지 · 고스트는 효과가 뜬 때의 인스턴스에 묶이지 않게 갱신 홀더로 읽는다([Renderer Spec](../renderer/docunote-renderer-spec.md) §26 · [Image Spec](../image/docunote-image-spec.md) §5.3).
- **원본이 필요한 화면 연산** — 색상 팔레트 스포이드의 그림 공급자는 suspend 다. 지금 보이는 페이지의 원본을 ViewModel 의 `awaitOriginals` 로 올리고, 이어 보이는 이미지의 원본 비트맵 준비를 캐시의 `awaitDecoded` 로 기다린 뒤(세션 표지는 화면 매체 문맥의 원본 조회, 두 대기 모두 `withMainResume` 안 — UI-INV7) 그림을 그린다 — 그림이 LOD 색을 담지 않게. 원본을 읽을 수 없으면 그림 없이 끝나고 팔레트는 격자 카드에 머문다. 팔레트는 공급자를 코루틴에서 부르고, 기다리는 동안 다시 누른 것은 무시하며, 그림이 왔을 때 격자 카드를 이미 떠났으면(팔레트 닫힘 · 사용자 지정 색 카드) 그 그림을 쓰지 않고 해제한다.
- **편집 비트맵 캐시** — 편집 스택이 공유하는 이미지 비트맵 캐시에 편집 ViewModel 정의(DI)가 ViewModel 을 만들 때 그 원본 조회(`EditorViewModel.bodies`)로 세션을 시작하고(`begin`), ViewModel 이 해제될 때(백 스택에서 빠질 때) 같은 표지로 끝낸다(`release`) — 등록은 생성 때 한 번이다. 지금 세션의 해제는 캐시를 모두 비우고 그 전에 낸 디코드 요청의 결과를 넣지 않는다. 외부 열기로 편집 화면이 교체돼 다음 세션이 시작한 뒤 앞 세션의 해제가 오면 앞 세션의 요청과 LRU 만 놓아, 다음 화면이 넘긴 보존 범위 · 진행 중 디코드가 살아남는다([ADR-0249](../../Decisions/ADR-0249-편집이미지비트맵캐시는지금편집세션의해제에서만전부비운다.md)). Activity 재생성은 ViewModel 이 살아 같은 원본 키를 쓰므로 다시 시작하지도 해제하지도 않는다([Image Spec](../image/docunote-image-spec.md) §5.3).
- 콘텐츠 캔버스는 편집 ViewModel 과 화면 원본 비트맵 면을 세션 묶음으로 늘 받으므로 이 결선을 건너뛰는 합성은 없다. 보이는 페이지 하향 · 보존 범위 하향 · 스포이드 그림 공급자는 캔버스의 등록 효과 단위(`EditorCanvasRegistrations`)가, 두 신호 수집은 캔버스 본문이 맡는다.

코드 대응: `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvas.kt:EditorCanvas` · `app/src/main/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvasRegistrations.kt:EditorCanvasRegistrations` · `app/src/main/java/com/starpiece/docunote/presentation/image/cache/ScreenOriginalBitmaps.kt:ScreenOriginalBitmaps` · `app/src/main/java/com/starpiece/docunote/presentation/rendering/OriginalBitmapRetention.kt:originalBitmapRetentionKeys` · `app/src/test/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvasOriginalBitmapRetentionTest.kt` · `app/src/main/java/com/starpiece/docunote/presentation/compose/toolbar/ColorPaletteSelector.kt:ColorPaletteSelector` · `app/src/main/java/com/starpiece/docunote/di/ViewModelModule.kt:viewModelModule` · `app/src/test/java/com/starpiece/docunote/di/EditorBitmapCacheSessionWiringTest.kt` · `app/src/test/java/com/starpiece/docunote/presentation/compose/screens/EditorCanvasColorSnapshotProviderTest.kt` · `app/src/test/java/com/starpiece/docunote/presentation/compose/toolbar/ColorPaletteEyedropperFlowTest.kt`
