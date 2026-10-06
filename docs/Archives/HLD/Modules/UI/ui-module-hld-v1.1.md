# UI Module - High-Level Design (HLD)

## 1. 문서 정보

| 항목 | 내용 |
|------|------|
| 문서 버전 | v1.1 |
| 작성일 | 2026-04-28 |
| 작성자 | design-architect |
| 상태 | DOCUNOTE-131 반영 |

### 변경 이력

| 버전 | 날짜 | 변경 내용 | 작성자 |
|------|------|-----------|--------|
| v1.0 | 2025-11-22 | 초기 작성 (역설계 기반) | design-architect |
| v1.1 | 2026-04-28 | DOCUNOTE-131 반영 — `EditorActivity` → `MainActivity` 단일 Activity 전환, Compose Navigation (NavHost / NavController) 도입, `LibraryScreen` + `EditorScreen` 두 destination 라우팅, 화면 라이프사이클 Activity → Composable 이전, AppBar 패턴(LibraryAppBar/EditorAppBar), `Intent.ACTION_VIEW` deep link 처리 흐름 명시 | design-architect |

---

## 2. 모듈 개요

### 2.1 목적 및 책임

UI Module은 Docunote 애플리케이션의 사용자 인터페이스를 담당합니다. Jetpack Compose 기반의 선언형 UI와 Material 3 Design System을 사용하여 일관된 사용자 경험을 제공합니다.

> **v1.1 변경**: 단일 `EditorActivity` → **단일 `MainActivity` + Compose Navigation**으로 전환. NavHost가 `LibraryScreen` ↔ `EditorScreen` 두 destination을 라우팅하며, 화면 단위 라이프사이클이 Activity → Composable destination으로 이동.

**핵심 책임**:
- Jetpack Compose 기반 선언형 UI 제공
- Material 3 Design System 적용 (Color, Typography, Shape)
- **단일 Activity (`MainActivity`) + Compose Navigation 호스팅** (v1.1)
- **`NavHost` 정의 및 destination 라우팅** (`library`, `editor/{itemId}`) (v1.1)
- **`Intent.ACTION_VIEW` deep link 처리** (`.dnote` 외부 진입 → editor 직접 진입) (v1.1)
- ViewModel과 StateFlow 기반 상태 관리
- 사용자 입력 이벤트 처리 및 콜백 전달
- 3단 레이아웃 화면 구성 (EditorScreen 내부: 썸네일 패널, 에디터 캔버스, 툴바 패널)
- State Hoisting 패턴을 통한 단방향 데이터 흐름 (UDF)
- AppBar 패턴 (LibraryAppBar / EditorAppBar)

**아키텍처 원칙**:
- **MVVM 패턴**: ViewModel이 비즈니스 로직 담당, UI는 상태 표시만
- **State Hoisting**: UI 컴포넌트는 상태를 소유하지 않고 파라미터로 전달받음
- **Unidirectional Data Flow (UDF)**: State down, Events up
- **Single Activity Architecture** (v1.1): NavHost 기반 destination 전환

### 2.2 범위

**포함 (In Scope)**:
- Jetpack Compose 컴포넌트 (EditorScreen, ToolbarPanel, PageThumbnailPanel, **LibraryScreen — v1.1**)
- Material 3 테마 (DocunoteTheme, Color, Typography, Shape)
- Canvas 기반 렌더링 레이어 (TextLayer, CursorLayer, SelectionLayer, InkLayer)
- **NavHost 정의 + destination 등록 + deep link 매핑** (v1.1)
- **`MainActivity`** 단일 Activity (v1.1)
- ViewModel 및 StateFlow 기반 상태 관리
- 사용자 입력 처리 (터치 제스처, 키보드 이벤트)
- Custom Composable 컴포넌트 (DocunoteButton, DocunoteDialog 등)
- AppBar 패턴 (LibraryAppBar, EditorAppBar)

**제외 (Out of Scope)**:
- 비즈니스 로직 (Domain Layer에서 처리)
- 파일 I/O (Data Layer에서 처리)
- 렌더링 파이프라인 로직 (Rendering Module에서 처리)
- 레이아웃 계산 (Layout Module에서 처리)
- **Library 데이터 / 인덱스 / 썸네일 관리** (Library Module 담당 — v1.1; UI는 LibraryScreen Composable만 정의)

---

## 3. 아키텍처

### 3.1 컴포넌트 구조

```mermaid
graph TB
    subgraph "UI Module"
        subgraph "Activity (단일)"
            MA[MainActivity<br/>v1.1]
            NH[AppNavHost<br/>v1.1]
        end

        subgraph "Screens"
            LS[LibraryScreen<br/>v1.1]
            ES[EditorScreen]
            EC[EditorCanvas]
            TP[ToolbarPanel]
            PP[PageThumbnailPanel]
        end

        subgraph "Canvas Layers"
            TL[TextLayer]
            SL[SelectionLayer]
            IL[InkLayer]
            CL[CursorLayer]
            TGL[TextGestureLayer]
        end

        subgraph "Toolbar Tabs"
            HT[HomeTab]
            DT[DrawTab]
            IT[InsertTab]
            LT[LayoutTab]
        end

        subgraph "Theme"
            DT1[DocunoteTheme]
            CO[Color]
            TY[Typography]
            SH[Shape]
        end

        subgraph "Components"
            DB[DocunoteButton]
            DD[DocunoteDialog]
            DC[DocunoteCard]
            DI[DocunoteIcon]
        end
    end

    subgraph "Application Layer"
        CVM[CursorViewModel]
        TVM[TextInputViewModel]
        FVM[FormattingViewModel]
        PVM[ParagraphViewModel]
        RVM[RenderingViewModel]
        DM[DocumentManager]
    end

    MA --> NH
    NH -->|"library"| LS
    NH -->|"editor/{itemId}"| ES

    ES --> EC
    ES --> TP
    ES --> PP

    EC --> TL
    EC --> SL
    EC --> IL
    EC --> CL
    EC --> TGL

    TP --> HT
    TP --> DT
    TP --> IT
    TP --> LT

    ES --> CVM
    ES --> TVM
    ES --> FVM
    ES --> PVM
    ES --> RVM
    ES --> DM
```

### 3.2 핵심 클래스/Composable

| 컴포넌트 | 타입 | 책임 |
|----------|------|------|
| `MainActivity` *(v1.1)* | ComponentActivity | **단일 Activity 진입점**, AppNavHost 호스팅, `Intent.ACTION_VIEW` deep link 처리 |
| `AppNavHost` *(v1.1)* | Composable | NavController + NavHost, destination 등록, deep link 매핑 |
| `LibraryScreen` *(v1.1)* | Composable | Library 진입점 (LazyVerticalGrid + AppBar + FAB) — Library Module의 Composable이지만 NavHost는 UI Module이 정의 |
| `EditorScreen` | Composable | 에디터 화면 컴포저, 3단 레이아웃 구성 |
| `EditorCanvas` | Composable | 에디터 캔버스, 5개 레이어 통합 |
| `ToolbarPanel` | Composable | 우측 도구 모음, 4개 탭 구성 |
| `PageThumbnailPanel` | Composable | 좌측 페이지 썸네일 목록 |
| `EditorAppBar` *(v1.1)* | Composable | EditorScreen 상단 AppBar (제목 / Up / 저장 메뉴) |
| `LibraryAppBar` *(v1.1)* | Composable | LibraryScreen 상단 AppBar (앱 제목 / Import 액션) |
| `TextLayer` | Composable | 텍스트 렌더링 레이어 |
| `CursorLayer` | Composable | 커서 렌더링 레이어 |
| `SelectionLayer` | Composable | 선택 영역 하이라이트 레이어 |
| `InkLayer` | Composable | 손글씨 입력 레이어 |
| `TextGestureLayer` | Composable | 터치 제스처 처리 레이어 |
| `DocunoteTheme` | Composable | Material 3 테마 래퍼 |
| ~~`EditorActivity`~~ | ~~ComponentActivity~~ | **v1.1에서 `MainActivity`로 이름 변경** |

### 3.3 구조 다이어그램

```mermaid
flowchart TD
    subgraph "MainActivity (v1.1)"
        SC[setContent]
    end

    subgraph "EditorScreen"
        direction TB
        IS[InputMode State<br/>rememberSaveable]

        subgraph "3-Column Layout"
            direction LR
            PP[PageThumbnailPanel<br/>width=120dp]
            EC[EditorCanvas<br/>weight=1f]
            TP[ToolbarPanel<br/>width=240dp]
        end
    end

    subgraph "EditorCanvas Layers"
        direction TB
        BTF[BasicTextField<br/>Z=-1, off-screen]
        TL[TextLayer<br/>Z=0]
        SL[SelectionLayer<br/>Z=1]
        IL[InkLayer<br/>Z=2]
        CL[CursorLayer<br/>Z=3]
        TGL[TextGestureLayer<br/>Z=4]
    end

    SC --> EditorScreen
    IS --> EC
    IS --> TP

    EC --> BTF
    EC --> TL
    EC --> SL
    EC --> IL
    EC --> CL
    EC --> TGL
```

---

## 4. Jetpack Compose 컴포넌트

### 4.0 Compose Navigation (v1.1 신설)

UI Module은 v1.1부터 **단일 Activity + Compose Navigation** 패턴을 채택합니다.

#### Navigation 그래프

```mermaid
flowchart LR
    Launcher[앱 런처<br/>ACTION_MAIN]
    DnoteVIEW[".dnote VIEW intent<br/>ACTION_VIEW"]

    subgraph MA["MainActivity"]
        NH[AppNavHost]
        subgraph Routes["NavGraph"]
            R_LIB["library<br/>(start)"]
            R_ED["editor/{itemId}"]
        end
        NH --> R_LIB
        NH --> R_ED
    end

    Launcher --> NH
    DnoteVIEW -->|deep link| R_ED

    R_LIB -->|tap item / new / import| R_ED
    R_ED -->|popBackStack / Up| R_LIB
```

#### Routes

| Route | Destination Composable | Argument | Scope |
|-------|------------------------|----------|-------|
| `library` *(start)* | `LibraryScreen` | - | LibraryViewModel scope |
| `editor/{itemId}` | `EditorScreen` | `itemId: String` | DocumentManager + 6 Editor ViewModel scope |

#### ViewModel Scoping

Compose Navigation의 `viewModel(navBackStackEntry)` 패턴 사용:
- `LibraryViewModel`: `library` destination scope (Library 진입 시 생성, Library 종료 시 dispose)
- `DocumentManager` + `CursorViewModel` + `TextInputViewModel` + `FormattingViewModel` + `ParagraphViewModel` + `RenderingViewModel` + `EditorDependencies`: `editor/{itemId}` destination scope (Editor 진입마다 신규 그래프 생성, Up navigation 시 자동 dispose)
- 동일 itemId라도 Editor를 떠났다가 재진입하면 신규 인스턴스 생성 (상태 청결성 보장)

#### Deep Link 처리

`MainActivity`가 `Intent.ACTION_VIEW`를 수신하면:
1. `LibraryRepository.importFromUri(uri)` 호출 → `LibraryItem` 생성
2. `navController.navigate("editor/{itemId}")` 직접 진입
3. Back stack: 외부 진입의 경우에도 Up 시 LibraryScreen으로 이동 (Library에 항목으로 추가됨)

#### AppBar 패턴

| Screen | AppBar | 액션 |
|--------|--------|------|
| LibraryScreen | `LibraryAppBar` | 앱 제목, "새 문서" FAB, "Import" 메뉴 |
| EditorScreen | `EditorAppBar` | Up navigation, 문서 제목, "저장" / "다른 이름으로 저장" 메뉴 |

> Library Module은 `LibraryAppBar` Composable의 슬롯/콜백 정의를 제공하지만, AppBar 자체는 UI Module의 표준 패턴(예: Material 3 `TopAppBar` 래퍼)을 따른다. NavHost는 UI Module의 책임.

### 4.1 화면 구성

**EditorScreen** - 메인 에디터 화면
- 3단 레이아웃: `Row` 컨테이너
- 좌측: `PageThumbnailPanel` (120dp)
- 중앙: `EditorCanvas` (weight 1f)
- 우측: `ToolbarPanel` (240dp)
- InputMode State Hoisting (Single Source of Truth)
- 키보드 이벤트 처리 (Arrow keys, Backspace, Delete)

**EditorCanvas** - 에디터 캔버스
- 5개 레이어 통합 (Z-Order 관리)
- BasicTextField (off-screen, IME 전용)
- Context Menu (Material 3 DropdownMenu)
- IME Composing Text 처리

**ToolbarPanel** - 도구 모음 패널
- TabRow로 4개 탭 구성 (HOME, DRAW, INSERT, LAYOUT)
- 탭별 컨텐츠 조건부 렌더링
- Recomposition 최적화 (SideEffect 추적)

**PageThumbnailPanel** - 페이지 썸네일
- LazyColumn으로 스크롤 가능한 목록
- ThumbnailItem 개별 렌더링
- 페이지 선택 콜백

### 4.2 주요 Composable 함수

#### EditorScreen

```kotlin
@Composable
fun EditorScreen(
    documentManager: DocumentManager,
    cursorViewModel: CursorViewModel,
    textInputViewModel: TextInputViewModel,
    formattingViewModel: FormattingViewModel,
    paragraphViewModel: ParagraphViewModel,
    renderingViewModel: RenderingViewModel,
    textEditorEngine: TextEditorEngine,
    editorDependencies: EditorDependencies,
    initialInputMode: InputMode = InputMode.TextInput,
    onCutAction: () -> Unit = {},
    onCopyAction: () -> Unit = {},
    onPasteAction: () -> Unit = {},
    onDeleteAction: () -> Unit = {}
)
```

#### EditorCanvas

```kotlin
@Composable
fun EditorCanvas(
    textInputViewModel: TextInputViewModel,
    document: StateFlow<Document>,
    viewState: StateFlow<EditorViewState>,
    editorDependencies: EditorDependencies,
    renderingViewModel: RenderingViewModel,
    handwritingViewModel: HandwritingViewModel,
    paragraphViewModel: ParagraphViewModel,
    cursorViewModel: CursorViewModel,
    inputMode: InputMode,
    onCut: () -> Unit,
    onCopy: () -> Unit,
    onPaste: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
)
```

#### ToolbarPanel

```kotlin
@Composable
fun ToolbarPanel(
    formattingState: FormattingViewState,
    renderingState: RenderingViewState,
    currentInputMode: InputMode,
    currentPenConfig: PenConfig,
    onFormatChanged: (SimpleTextFormat) -> Unit,
    onAlignmentChanged: (TextAlignment) -> Unit,
    onInputModeChanged: (InputMode) -> Unit,
    onPenConfigChanged: (PenConfig) -> Unit,
    modifier: Modifier = Modifier
)
```

### 4.3 상태 관리 (State Hoisting)

**State Hoisting 패턴 적용**:
- EditorScreen이 `inputMode` 상태를 소유 (Single Source of Truth)
- `rememberSaveable`로 Configuration Change 대응
- 하위 컴포넌트에 state와 callback을 전달

**데이터 흐름**:
```
ViewModel StateFlow → collectAsState() → Compose State → UI 렌더링
                                                        ↓
User Action → Callback → ViewModel 함수 호출 → StateFlow 업데이트
```

**StateFlow 수집 예시**:
```kotlin
val renderingState by renderingViewModel.renderingState.collectAsState()
val cursorState by cursorViewModel.cursorState.collectAsState()
val formattingState by formattingViewModel.formattingState.collectAsState()
val documentState by documentManager.documentState.collectAsState()
val inputState by textInputViewModel.inputState.collectAsState()
```

---

## 5. Material 3 테마

### 5.1 Color Scheme

**Light Mode**:
```kotlin
val LightColorScheme = lightColorScheme(
    primary = Color(0xFF1976D2),           // 파란색 계열
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFBBDEFB),
    secondary = Color(0xFF455A64),          // 회색 계열
    background = Color(0xFFFAFAFA),
    surface = Color(0xFFFFFFFF),
    error = Color(0xFFD32F2F),
    outline = Color(0xFFBDBDBD)
)
```

**Dark Mode**:
```kotlin
val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF64B5F6),           // 밝은 파란색
    onPrimary = Color(0xFF0D47A1),
    background = Color(0xFF121212),        // Material Design 권장
    surface = Color(0xFF1E1E1E),
    error = Color(0xFFEF5350)
)
```

**Dynamic Color 지원**:
- Android 12 (API 31) 이상에서 `dynamicDarkColorScheme` / `dynamicLightColorScheme` 지원
- 기본값: `dynamicColor = false`

### 5.2 Typography

Material 3 Typography Scale 준수:

| 카테고리 | 용도 | 크기 |
|----------|------|------|
| Display | 온보딩, 랜딩 페이지 | 57sp / 45sp / 36sp |
| Headline | 섹션 제목 | 32sp / 28sp / 24sp |
| Title | 카드/다이얼로그 제목 | 22sp / 16sp / 14sp |
| Body | 본문 텍스트 | 16sp / 14sp / 12sp |
| Label | 버튼, 탭, 라벨 | 14sp / 12sp / 11sp |

```kotlin
val DocunoteTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 57.sp,
        lineHeight = 64.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)
```

### 5.3 Shape

```kotlin
val DocunoteShapes = Shapes(
    small = RoundedCornerShape(4.dp),      // 버튼, 칩
    medium = RoundedCornerShape(8.dp),     // 카드, 입력 필드
    large = RoundedCornerShape(16.dp),     // 다이얼로그, 바텀 시트
    extraLarge = RoundedCornerShape(28.dp) // 모달
)
```

---

## 6. Canvas Layers (Custom Views)

### 6.1 레이어 Z-Order

```mermaid
graph BT
    subgraph "Z-Order (Bottom to Top)"
        Z-1[Z=-1: BasicTextField<br/>off-screen, IME only]
        Z0[Z=0: TextLayer<br/>텍스트 렌더링]
        Z1[Z=1: SelectionLayer<br/>선택 영역 하이라이트]
        Z2[Z=2: InkLayer<br/>손글씨]
        Z3[Z=3: CursorLayer<br/>커서]
        Z4[Z=4: TextGestureLayer<br/>터치 제스처]
    end

    Z-1 --> Z0
    Z0 --> Z1
    Z1 --> Z2
    Z2 --> Z3
    Z3 --> Z4
```

### 6.2 각 레이어 책임

| 레이어 | Z-Order | 책임 | 조건부 렌더링 |
|--------|---------|------|---------------|
| BasicTextField | -1 | IME 입력 버퍼 (화면 밖) | 항상 |
| TextLayer | 0 | 텍스트 + Composing Text 렌더링 | 항상 |
| SelectionLayer | 1 | 선택 영역 하이라이트 | 항상 |
| InkLayer | 2 | 손글씨 입력 | HandwritingInput 모드 시 |
| CursorLayer | 3 | 커서 깜빡임 | 항상 |
| TextGestureLayer | 4 | 터치 제스처 처리 | TextInput 모드 시 |

### 6.3 Compose-View 상호운용

**현재 아키텍처**: Pure Compose (Phase 4 완료)
- AndroidView wrapper 0개
- Canvas Composable로 네이티브 Canvas 접근

**Canvas API 사용**:
```kotlin
Canvas(modifier = modifier.fillMaxSize()) {
    drawIntoCanvas { canvas ->
        val nativeCanvas = canvas.nativeCanvas
        // Android Canvas API 사용
        renderingViewModel.renderingPipeline.renderDocumentOnly(
            nativeCanvas,
            document,
            getParagraphBounds,
            selection,
            composingText,
            composingPosition
        )
    }
}
```

---

## 7. ViewModel 및 상태 관리

### 7.1 ViewModel 구조

```mermaid
classDiagram
    class BaseViewModel {
        <<abstract>>
        #_events: MutableSharedFlow~EditorEvent~
        +events: SharedFlow~EditorEvent~
        #emitEvent(event: EditorEvent)
    }

    class CursorViewModel {
        -_cursorState: MutableStateFlow~CursorViewState~
        +cursorState: StateFlow~CursorViewState~
        +moveCursorLeft()
        +moveCursorRight()
        +moveCursorUp()
        +moveCursorDown()
        +setCursorByScreenTouch()
    }

    class TextInputViewModel {
        -_inputState: MutableStateFlow~TextInputViewState~
        +inputState: StateFlow~TextInputViewState~
        +insertText(text: String)
        +deleteText()
        +setComposingText(text: String)
    }

    class FormattingViewModel {
        -_formattingState: MutableStateFlow~FormattingViewState~
        +formattingState: StateFlow~FormattingViewState~
        +applyFormat(format: SimpleTextFormat)
        +toggleBold()
        +toggleItalic()
    }

    class ParagraphViewModel {
        +selectionStateFlow: StateFlow~SelectionState~
        +copySelection(): String?
        +pasteAtSelection(text: String)
    }

    class RenderingViewModel {
        -_renderingState: MutableStateFlow~RenderingViewState~
        -_penConfig: MutableStateFlow~PenConfig~
        +renderingState: StateFlow~RenderingViewState~
        +penConfig: StateFlow~PenConfig~
        +triggerRender()
        +setPenConfig(config: PenConfig)
    }

    BaseViewModel <|-- CursorViewModel
    BaseViewModel <|-- TextInputViewModel
    BaseViewModel <|-- FormattingViewModel
    BaseViewModel <|-- ParagraphViewModel
    ViewModel <|-- RenderingViewModel
```

### 7.2 StateFlow/SharedFlow

**StateFlow** (지속적인 상태):
- `cursorState`: 커서 위치
- `formattingState`: 현재 서식
- `inputState`: 입력 상태 (composingText)
- `renderingState`: 렌더링 상태 (renderVersion, stylusOnlyMode)
- `documentState`: 문서 상태 (페이지 수, 저장 상태)
- `selectionState`: 선택 영역

**SharedFlow** (일회성 이벤트):
- `events`: EditorEvent 기반 이벤트
  - `CursorEvent.CursorPositionChanged`
  - `FormatEvent.FormatChanged`
  - `DocumentEvent.DocumentChanged`
  - `ParagraphEvent.AlignmentChanged`

### 7.3 이벤트 처리

**Event Emission**:
```kotlin
protected fun emitEvent(event: EditorEvent) {
    viewModelScope.launch {
        _events.emit(event)
    }
}
```

**Event Collection (Activity)**:
```kotlin
lifecycleScope.launch {
    cursorViewModel.events.collect { event ->
        when (event) {
            is CursorEvent.CursorPositionChanged -> { /* ... */ }
        }
    }
}
```

---

## 8. 데이터 흐름

### 8.1 사용자 입력 -> 상태 변경 흐름

```mermaid
sequenceDiagram
    participant U as User
    participant C as Composable
    participant VM as ViewModel
    participant E as Engine
    participant SF as StateFlow

    U->>C: Touch/Key Event
    C->>VM: Callback 호출 (예: onFormatChanged)
    VM->>E: 비즈니스 로직 실행
    E-->>VM: 결과 반환
    VM->>SF: StateFlow.value 업데이트
    SF-->>C: collectAsState() 트리거
    C-->>U: UI 업데이트
```

### 8.2 상태 -> UI 업데이트 흐름

**Compose Recomposition**:
1. ViewModel의 StateFlow 값 변경
2. `collectAsState()`가 변경 감지
3. Composable 함수 재실행 (Recomposition)
4. 변경된 부분만 UI 업데이트

**최적화 기법**:
- `remember`: 계산 결과 캐싱
- `key`: LazyColumn 아이템 안정성
- `SideEffect`: Recomposition 횟수 추적
- 조건부 렌더링: InputMode에 따른 레이어 표시/숨김

---

## 9. 의존성

### 9.1 내부 의존성

| 의존 대상 | 용도 |
|-----------|------|
| Application Layer (ViewModel) | 상태 관리 및 비즈니스 로직 호출 |
| Domain Layer (Models) | Document, Paragraph, Run 등 데이터 모델 |
| Rendering Module | RenderingPipeline 접근 (RenderingViewModel 통해) |
| Layout Module | PositionCalculator 접근 (EditorDependencies 통해) |

### 9.2 외부 의존성

| 라이브러리 | 버전 | 용도 |
|------------|------|------|
| Jetpack Compose BOM | 2024.09.03 | Compose UI 프레임워크 |
| Material 3 | BOM 포함 | Design System |
| Material Icons Extended | BOM 포함 | 아이콘 |
| Lifecycle ViewModel Compose | 2.7.0 | ViewModel 통합 |
| Activity Compose | 1.9.0 | Activity Compose 통합 |
| **androidx.navigation:navigation-compose** *(v1.1 신규)* | TBD (LLD 단계 결정) | NavHost / NavController, ViewModel scoping |

---

## 10. 설계 결정

### 10.1 주요 결정 및 근거

#### 결정 1: Pure Compose 아키텍처 (Phase 4)

**결정**: AndroidView wrapper를 완전히 제거하고 Pure Compose로 전환

**근거**:
- Compose 네이티브 포커스 시스템 활용
- 단일 State 시스템으로 복잡도 감소
- Preview 가능한 모든 컴포넌트
- 생산성 향상 및 코드 30-50% 감소

**Trade-off**:
- Canvas 렌더링 성능 검증 필요 (120Hz 목표)

#### 결정 2: State Hoisting for InputMode

**결정**: EditorScreen이 InputMode를 Single Source of Truth로 소유

**근거**:
- ViewModel에서 UI-only state 제거 (Clean Architecture)
- Compose 네이티브 State 관리 (`rememberSaveable`)
- Configuration Change 자동 복원
- 테스트 단순화 (ViewModel mocking 불필요)

**구현**:
```kotlin
var inputMode by rememberSaveable(stateSaver = InputModeSaver) {
    mutableStateOf(initialInputMode)
}
```

#### 결정 3: 6개 Specialized ViewModel

**결정**: 단일 EditorViewModel 대신 6개의 Specialized ViewModel로 분리

**근거**:
- **SRP (단일 책임 원칙)**: 각 ViewModel이 특정 관심사만 담당
- **테스트 용이성**: 개별 ViewModel 독립 테스트 가능
- **Recomposition 최적화**: 관련 상태 변경 시에만 해당 컴포넌트 recompose
- **Koin DI 통합**: 각 ViewModel 독립 주입

**ViewModel 목록**:
1. `DocumentManager` - 문서 I/O
2. `CursorViewModel` - 커서 위치
3. `TextInputViewModel` - 텍스트 입력
4. `FormattingViewModel` - 서식 적용
5. `ParagraphViewModel` - 단락 작업
6. `RenderingViewModel` - 렌더링 트리거

#### 결정 4 (v1.1 신설): 단일 Activity + Compose Navigation

**결정**: `EditorActivity` (단일 Activity)에서 → `MainActivity` (단일 Activity) + `NavHost` (`library`, `editor/{itemId}`).

**근거**:
- **다중 문서 패러다임**: Library 도입으로 화면 단위 라이프사이클이 필요 (한 Activity 내에 여러 destination)
- **Single Activity Architecture (Google 권장)**: Compose Navigation의 표준 패턴
- **NavGraph scoped ViewModel**: Editor 진입마다 신규 그래프 생성 → DocumentManager 자동 dispose (Singleton 잔존 회피)
- **Deep link 통합**: `Intent.ACTION_VIEW` → `editor/{itemId}` 직접 라우팅 자연스러움
- **Back stack 통일**: NavController가 popBackStack / Up 일관 처리

**Trade-off**:
- Compose Navigation 의존성 추가 (`androidx.navigation:navigation-compose`)
- 팀의 Compose Navigation 학습 비용 (단계적 도입: Library + Editor 2 destination 만)
- 기존 `EditorActivity` 단일 호출자 코드 마이그레이션 필요 (DOCUNOTE-131 S1)

**대안 고려**:
- 멀티 Activity 유지: Library Activity + Editor Activity, intent로 문서 전달 → Activity 라이프사이클 복잡, ViewModel scope 분리 어려움
- Fragment + Navigation: Compose 우선 정책에 역행

#### 결정 5: SharedFlow for One-time Events

**결정**: StateFlow (지속 상태)와 SharedFlow (일회성 이벤트) 분리

**근거**:
- 이벤트는 소비 후 사라져야 함 (`replay = 0`)
- 버퍼 오버플로우 방지 (`extraBufferCapacity = 64`)
- 타입 안전한 sealed interface 기반 이벤트

**설정**:
```kotlin
private val _events = MutableSharedFlow<EditorEvent>(
    replay = 0,
    extraBufferCapacity = 64,
    onBufferOverflow = BufferOverflow.DROP_OLDEST
)
```

---

## 11. 현재 상태 및 제약사항

### 11.1 Compose 마이그레이션 현황

| 컴포넌트 | 상태 | 비고 |
|----------|------|------|
| EditorScreen | Compose | Phase 4 완료 |
| EditorCanvas | Compose | Phase 4 완료, 5개 레이어 통합 |
| ToolbarPanel | Compose | Phase 2 완료 |
| PageThumbnailPanel | Compose | Phase 2 완료 |
| HomeTab | Compose | 서식 버튼 구현 |
| DrawTab | Compose | 펜 설정, 입력 모드 전환 |
| InsertTab | Compose | Phase 3 예정 (비활성) |
| LayoutTab | Compose | Phase 3 예정 (비활성) |
| TextLayer | Compose | Canvas API 사용 |
| Custom Views | 제거됨 | Pure Compose 완료 |
| **MainActivity** *(v1.1)* | **계획** | DOCUNOTE-131 S1 (`EditorActivity` → `MainActivity` 이름 변경 + NavHost 도입) |
| **AppNavHost** *(v1.1)* | **계획** | DOCUNOTE-131 S1 (`library`, `editor/{itemId}` 2 destination) |
| **LibraryScreen** *(v1.1)* | **계획** | DOCUNOTE-131 S5 (Library Module Composable, UI Module이 NavHost에 등록) |
| **EditorAppBar / LibraryAppBar** *(v1.1)* | **계획** | DOCUNOTE-130 + DOCUNOTE-131 S7 |

**마이그레이션 완료율**: 100% (Pure Compose) — Navigation 마이그레이션은 v1.1 추가 영역

### 11.2 알려진 제약사항

1. **120Hz 렌더링**: 현재 60Hz, Phase 2.5 완료 시 120Hz 검증 예정

2. **정렬 버튼 미구현**: HomeTab의 정렬 버튼 (Left, Center, Right, Justify) Phase 3 예정

3. **InsertTab/LayoutTab 비활성**: Phase 3에서 도형, 이미지, 수식 모듈 추가 시 활성화

4. **Stylus-only 모드**: DrawTab UI만 구현, 실제 기능 Phase 4+ 예정

5. **멀티 Paragraph 선택**: Phase 2 제약으로 같은 Paragraph 내에서만 선택 가능

6. **상태 복원**: Configuration Change 시 스크롤 위치 복원 Phase 3 예정

---

## 12. 관련 문서

### 상위 문서
- [Master HLD v1.1](/Docs/HLD/Master/docunote-master-hld-v1.1): 전체 시스템 아키텍처 (Navigation 아키텍처 §3.5 신설)

### 관련 Module HLD

| 문서 | 링크 | 설명 |
|------|------|------|
| **Library Module HLD v1.0** *(신규)* | [library-module-hld-v1.0](/Docs/HLD/Modules/Library/library-module-hld-v1.0) | 다중 문서 관리, LibraryScreen Composable, NavHost 진입점 |
| Text Editor Module HLD | [text-editor-module-hld-v1.0](/Docs/HLD/Modules/Text_Editor/text-editor-module-hld-v1.0) | 텍스트 편집 |
| Layout Module HLD | [layout-module-hld-v1.2](/Docs/HLD/Modules/Layout/layout-module-hld-v1.2) | 레이아웃 계산 |
| Rendering Module HLD | [rendering-module-hld-v1.0](/Docs/HLD/Modules/Rendering/rendering-module-hld-v1.0) | 렌더링 파이프라인 |
| Handwriting Module HLD | [handwriting-module-hld-v1.0](/Docs/HLD/Modules/Handwriting/handwriting-module-hld-v1.0) | 손글씨 입력 |
| Document Management Module HLD v1.1 | [document-management-module-hld-v1.1](/Docs/HLD/Modules/Document_Management/document-management-module-hld-v1.1) | 단일 문서 라이프사이클 (DocumentManager NavGraph scoped) |

### 참조 표준
- Material Design 3 Guidelines
- Jetpack Compose Documentation
