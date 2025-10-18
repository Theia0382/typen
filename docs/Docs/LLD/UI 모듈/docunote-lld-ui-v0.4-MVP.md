# Docunote UI 모듈 LLD - MVP Phase 2 재설계

## 문서 정보

**문서 번호**: DOC-LLD-UI-MVP-001
**버전**: v0.4 (MVP Phase 2 - InputHandlerManager 재설계 반영)
**작성일**: 2025-10-15
**작성자**: design-architect (Claude)
**기준 문서**:
- UI 모듈 LLD v0.3-MVP
- HLD 0.12 (섹션 3.2.9, 8.1.12)
- InputHandlerManager 재설계 방안 (20251015-112624)
- MVP 로드맵 v0.4 (Font Family 추가)
- 레이아웃 모듈 LLD v0.1-MVP
- 텍스트 편집 모듈 LLD v0.1-MVP
- 렌더링 모듈 LLD v0.1-MVP

---

## 변경 이력

| 버전 | 날짜 | 변경 내용 |
|------|------|-----------|
| 0.1 | 2025-10-07 | MVP Phase 1 초기 버전 작성 (텍스트 편집 UI만) |
| 0.2 | 2025-10-07 | HTML 프리뷰 디자인에 맞게 3단 레이아웃 반영 |
| 0.3 | 2025-10-14 | 실제 구현 반영: Font Family UI 추가, Phase 1.5+ 개선사항, SAF 저장/불러오기 |
| 0.4 | 2025-10-15 | **Phase 2 InputHandlerManager 재설계 반영**: ViewModel 이동, TextInputViewProvider 인터페이스, MVVM 완성 |

## v0.4 주요 변경 사항

### 1. InputHandlerManager 아키텍처 재설계 (Phase 2 핵심)

**Before (v0.3 - Phase 1)**:
```kotlin
class EditorActivity {
    private lateinit var inputHandlerManager: InputHandlerManager  // ❌ Activity 소유
    private var currentInputMode: InputMode? = null

    private fun updateUI(state: EditorViewState) {
        // ❌ View가 비즈니스 로직 수행
        if (currentInputMode != state.inputMode) {
            inputHandlerManager.switchMode(state.inputMode)
            currentInputMode = state.inputMode
        }
    }
}

class EditorViewModel {
    fun setInputMode(mode: InputMode) {
        _viewState.update { it.copy(inputMode = mode) }  // ❌ State만 업데이트
        // InputHandlerManager를 모르므로 switchMode() 호출 불가
    }
}
```

**After (v0.4 - Phase 2 개선)**:
```kotlin
class EditorActivity : AppCompatActivity(), TextInputViewProvider {
    // ❌ 제거: inputHandlerManager, currentInputMode

    // ✅ TextInputViewProvider 인터페이스 구현
    override fun createInputView(callbacks: IMECallbacks): View { ... }
    override fun addInputView(view: View) { ... }
    override fun removeInputView(view: View) { ... }

    private fun updateUI(state: EditorViewState) {
        // ✅ 순수 렌더링만
        mainEditorView.invalidate()
        toolbarPanel.updateFormatState(state.currentFormat)
        // InputHandlerManager 호출 제거!
    }
}

class EditorViewModel(
    private val inputHandlerManager: InputHandlerManager  // ✅ ViewModel 소유
) {
    fun setInputMode(mode: InputMode) {
        // ✅ 1. 비즈니스 로직 실행 (ViewModel의 책임)
        inputHandlerManager.switchMode(mode)

        // ✅ 2. State 업데이트 (View 동기화)
        _viewState.update { it.copy(inputMode = mode) }
    }
}
```

**개선 효과**:
- **MVVM 패턴 완벽 준수**: ViewModel이 모든 비즈니스 로직 수행
- **책임 분리 명확화**: Activity는 순수 렌더링만, ViewModel은 입력 모드 제어
- **테스트 가능성 극대화**: InputHandlerManager를 Mock으로 대체하여 ViewModel 단위 테스트
- **Android 의존성 추상화**: TextInputViewProvider 인터페이스로 View 의존성 격리

### 2. TextInputViewProvider 인터페이스 추가

**목적**: Android 플랫폼 의존성(Context, ViewGroup)을 인터페이스로 추상화

```kotlin
/**
 * 텍스트 입력 View 제공자 인터페이스
 *
 * Android 플랫폼 의존성을 추상화하여 InputHandlerManager와 TextInputHandler가
 * Activity에 직접 의존하지 않도록 합니다.
 *
 * 책임:
 * - InvisibleIMEEditText View 생성
 * - View를 Activity의 레이아웃에 추가/제거
 * - IME 이벤트 콜백 연결
 *
 * 구현:
 * - EditorActivity가 구현
 * - EditorViewModelFactory에서 ViewModel 생성 시 주입
 */
interface TextInputViewProvider {
    fun createInputView(callbacks: InvisibleIMEEditText.IMECallbacks): View
    fun addInputView(view: View)
    fun removeInputView(view: View)
}
```

**설계 근거**:
- **최소 인터페이스**: View 생성/추가/제거만 추상화
- **Android 의존성 격리**: View, Context, ViewGroup 의존성을 Activity로 제한
- **테스트 가능**: Mock TextInputViewProvider로 ViewModel 단위 테스트 가능
- **Clean Architecture**: Presentation Layer 인터페이스, ViewModel은 인터페이스에만 의존

### 3. EditorViewModelFactory 개선

**순환 참조 해결 패턴**:
```kotlin
class EditorViewModelFactory(
    private val context: Context,
    private val documentRepository: DocumentRepository,
    private val viewProvider: TextInputViewProvider  // ✅ Activity에서 주입
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        // ... 기존 의존성 생성 ...

        // 1. ViewModel 먼저 생성 (inputHandlerManager 없이)
        val viewModel = EditorViewModel(
            textEditorEngine = textEditorEngine,
            renderingPipeline = renderingPipeline,
            layoutEngine = layoutEngine,
            positionCalculator = positionCalculator,
            cursorManager = cursorManager,
            documentRepository = documentRepository,
            strokeEngine = strokeEngine,
            inputHandlerManager = null  // 임시 null
        )

        // 2. InputHandlerManager 생성 (viewModel 참조 가능)
        val inputHandlerManager = InputHandlerManager(
            viewModel = viewModel,
            viewProvider = viewProvider
        )

        // 3. ViewModel에 InputHandlerManager 설정
        viewModel.setInputHandlerManager(inputHandlerManager)

        return viewModel as T
    }
}
```

### 4. EditorViewModel 확장

**추가된 메서드**:
```kotlin
class EditorViewModel(
    val textEditorEngine: TextEditorEngine,
    val renderingPipeline: RenderingPipeline,
    val layoutEngine: LayoutEngine,
    private val positionCalculator: PositionCalculator,
    private val cursorManager: CursorManager,
    private val documentRepository: DocumentRepository,
    val strokeEngine: StrokeEngine,
    inputHandlerManager: InputHandlerManager? = null
) : ViewModel() {

    private var _inputHandlerManager: InputHandlerManager? = inputHandlerManager
    private val inputHandlerManager: InputHandlerManager
        get() = _inputHandlerManager ?: error("InputHandlerManager not initialized")

    /**
     * InputHandlerManager 설정 (Factory에서 호출)
     */
    fun setInputHandlerManager(manager: InputHandlerManager) {
        _inputHandlerManager = manager
    }

    /**
     * InputHandlerManager 초기화 (Activity에서 ViewModel 생성 후 호출)
     */
    fun initInputHandlers() {
        inputHandlerManager.setup(positionCalculator)
    }

    /**
     * 입력 모드 설정 (Phase 2 개선)
     *
     * MVVM 패턴 준수:
     * - ViewModel이 비즈니스 로직 수행
     * - Activity는 State 관찰 및 렌더링만
     */
    fun setInputMode(mode: InputMode) {
        // ✅ 1. 비즈니스 로직 실행 (ViewModel의 책임)
        inputHandlerManager.switchMode(mode)

        // ✅ 2. State 업데이트 (View 동기화)
        updateViewState {
            copy(inputMode = mode)
        }
    }

    /**
     * 터치 이벤트 처리 (Phase 2 추가)
     */
    fun handleTouchEvent(event: MotionEvent): Boolean {
        return inputHandlerManager.handleTouchEvent(event)
    }

    override fun onCleared() {
        super.onCleared()
        cursorManager.release()
        renderingPipeline.cleanup()
        _inputHandlerManager?.cleanup()  // ✅ 추가: 정리
    }
}
```

### 5. EditorActivity 간소화

**변경 요약**:
- ❌ 제거: `InputHandlerManager` 멤버 변수
- ❌ 제거: `currentInputMode` 추적 변수
- ❌ 제거: `updateUI()`에서 `switchMode()` 호출
- ✅ 추가: `TextInputViewProvider` 인터페이스 구현
- ✅ 추가: `initInputHandlers()` 호출
- ✅ 변경: Factory에 `viewProvider=this` 전달

---

## 1. 모듈 개요

### 1.1 MVP 범위 정의

본 문서는 **MVP Phase 2 (손글씨 기능 추가 + 아키텍처 개선)** 에 필요한 UI 모듈의 설계를 다룹니다.

**MVP 철학**: "MVVM 패턴을 완벽하게 준수하는 아키텍처가 유지보수성과 확장성을 보장한다"

#### 포함 기능 (MVP Phase 2)

✅ **MainEditorView (기본 편집 캔버스)**
- Custom View 기반 렌더링
- 터치 이벤트 처리 (텍스트 모드 + 손글씨 모드)
- 기본 스크롤 (세로 스크롤만)
- 문서 렌더링 (RenderingPipeline 연동)

✅ **ToolbarPanel (우측 도구 패널)**
- HOME 탭 (텍스트 서식 도구)
- INSERT 탭은 Phase 2, LAYOUT 탭은 Phase 3
- 입력 모드 전환 (텍스트 ↔ 손글씨)
- 텍스트 서식 도구: Bold, Italic, Underline, FontFamily(3종), FontSize(3단계), Alignment(3단계)
- 문서 도구: 저장, 불러오기 (SAF 기반)

✅ **EditorViewModel (MVVM 패턴 완성)**
- 문서 상태 관리 (Document)
- 커서 위치 상태 (CursorPosition)
- 현재 서식 상태 (SimpleTextFormat with FontFamily)
- **입력 모드 상태 (InputMode)** - Phase 2 추가
- Composing 텍스트 상태 (한글 조합 중)
- **InputHandlerManager 소유** - Phase 2 아키텍처 개선
- 통합 EditorViewState (단일 StateFlow)
- SAF 기반 저장/불러오기 메서드

✅ **EditorActivity (진입점 - 간소화)**
- 3단 레이아웃 관리
- ViewModel 생명주기 관리
- View 초기화 및 연결
- StateFlow 구독 및 UI 업데이트
- **TextInputViewProvider 구현** - Phase 2 인터페이스

✅ **InputHandlerManager (ViewModel 소유) - Phase 2 핵심**
- 입력 모드 전환 로직 (Strategy Pattern)
- TextInputHandler, HandwritingInputHandler 관리
- 현재 활성 InputHandler로 이벤트 라우팅

#### 제외 기능 (Phase 2+ 이후)

❌ **PageThumbnailView (Phase 2+)**
- 좌측 페이지 썸네일 목록
- 페이지 네비게이션
- 썸네일 이미지 생성 및 캐싱
- **MVP Phase 2**: 레이아웃 구조만 준비, visibility="gone"으로 숨김

❌ **EditorToolbar (중앙 상단 툴바, Phase 2+)**
- 편집 모드 전환 (선택, 텍스트, 펜, 지우개)
- Undo/Redo 버튼
- 줌 제어 (확대/축소/100%)
- **MVP Phase 2**: 기본 구조만 준비

❌ **StatusBar (하단 상태바, Phase 2+)**
- 페이지 번호 표시
- 줌 레벨 표시
- 단어 수 표시
- **MVP Phase 2**: 기본 구조만 준비

### 1.2 책임 범위

**UI 모듈의 핵심 책임**:

1. **View 계층 관리**: Android View 생명주기 및 렌더링
2. **사용자 입력 라우팅**: 터치 이벤트를 ViewModel로 전달 (비즈니스 로직 수행 안 함)
3. **상태 표시**: ViewModel 상태를 UI로 반영
4. **Android 플랫폼 인터페이스 제공**: TextInputViewProvider 구현

**UI 모듈이 하지 않는 것**:

- ❌ 비즈니스 로직 (ViewModel, Engine 책임)
- ❌ 입력 모드 전환 로직 (InputHandlerManager 책임)
- ❌ 레이아웃 계산 (Layout Module 책임)
- ❌ 렌더링 로직 (Rendering Module 책임)
- ❌ 파일 I/O (Document Management Module 책임)

### 1.3 다른 모듈과의 관계

```mermaid
flowchart TD
    subgraph UI_Layer[UI Layer - Presentation]
        A[EditorActivity<br/>TextInputViewProvider 구현]
        MEV[MainEditorView]
        TP[ToolbarPanel]
    end

    subgraph ViewModel_Layer[ViewModel Layer - MVVM]
        VM[EditorViewModel<br/>✅ InputHandlerManager 소유]
        IHM[InputHandlerManager]
    end

    subgraph Domain_Layer[Domain Layer]
        TE[TextEditorEngine]
        SE[StrokeEngine]
        LE[LayoutEngine]
        DOC[Document]
    end

    A -.->|Factory에 제공| TIVP[TextInputViewProvider<br/>인터페이스]
    A -->|생성| VM
    A -->|생성| MEV
    A -->|생성| TP

    MEV -->|ViewModel 참조| VM
    TP -->|ViewModel 참조| VM

    VM -->|소유| IHM
    IHM -.->|의존| TIVP

    VM -->|의존| TE
    VM -->|의존| SE
    VM -->|의존| LE
    VM -->|의존| DOC

    MEV -->|onDraw 호출| RP[RenderingPipeline]
    MEV -->|터치 이벤트| VM

    style VM fill:#ffe1e1
    style IHM fill:#e1f5ff
    style TIVP fill:#ccffee
    style A fill:#e1f5ff
```

**의존성 방향 (Phase 2 개선)**:
- Activity → ViewModel (MVVM 패턴)
- ViewModel → InputHandlerManager (비즈니스 로직 소유)
- InputHandlerManager → TextInputViewProvider (인터페이스 의존, Android 의존성 격리)
- Activity → TextInputViewProvider 구현 (인터페이스 구현체 제공)

**핵심 원칙**:
- **ViewModel이 InputHandlerManager 소유**: 비즈니스 로직 책임
- **Activity는 순수 렌더링만**: View 업데이트, 비즈니스 로직 수행 안 함
- **인터페이스 추상화**: Android 플랫폼 의존성 격리

---

## 2. 클래스 다이어그램

### 2.1 전체 구조 (Phase 2 개선)

```mermaid
classDiagram
    class EditorActivity {
        -viewModel: EditorViewModel
        -mainEditorView: MainEditorView
        -toolbarPanel: ToolbarPanel
        +onCreate(savedInstanceState: Bundle?)
        -observeViewModel()
        -setupViews()
        +createInputView(callbacks): View
        +addInputView(view: View)
        +removeInputView(view: View)
    }

    class TextInputViewProvider {
        <<interface>>
        +createInputView(callbacks): View
        +addInputView(view: View)
        +removeInputView(view: View)
    }

    class MainEditorView {
        -viewModel: EditorViewModel
        -renderingPipeline: RenderingPipeline
        -positionCalculator: PositionCalculator
        -scroller: OverScroller
        +onDraw(canvas: Canvas)
        +onTouchEvent(event: MotionEvent): Boolean
        -handleTap(x: Float, y: Float)
    }

    class EditorViewModel {
        -textEditorEngine: TextEditorEngine
        -renderingPipeline: RenderingPipeline
        -layoutEngine: LayoutEngine
        -inputHandlerManager: InputHandlerManager
        -strokeEngine: StrokeEngine
        +setInputMode(mode: InputMode)
        +handleTouchEvent(event: MotionEvent)
        +initInputHandlers()
        +setInputHandlerManager(manager)
    }

    class InputHandlerManager {
        -viewModel: EditorViewModel
        -viewProvider: TextInputViewProvider
        -handlers: Map~InputMode,InputHandler~
        -currentHandler: InputHandler
        +setup(positionCalculator)
        +switchMode(mode: InputMode)
        +handleTouchEvent(event: MotionEvent)
    }

    class InputHandler {
        <<interface>>
        +activate()
        +deactivate()
        +onTouchEvent(event): Boolean
        +onKeyEvent(event): Boolean
    }

    class TextInputHandler {
        -viewModel: EditorViewModel
        -viewProvider: TextInputViewProvider
        -imeEditText: View
        +activate()
        +deactivate()
    }

    class HandwritingInputHandler {
        -viewModel: EditorViewModel
        -strokeEngine: StrokeEngine
        -positionCalculator: PositionCalculator
        +activate()
        +deactivate()
        +onTouchEvent(event): Boolean
    }

    class EditorViewModelFactory {
        -context: Context
        -documentRepository: DocumentRepository
        -viewProvider: TextInputViewProvider
        +create(modelClass): ViewModel
    }

    EditorActivity ..|> TextInputViewProvider : implements
    EditorActivity --> EditorViewModel : creates
    EditorActivity --> MainEditorView : creates
    EditorActivity --> EditorViewModelFactory : uses

    EditorViewModel --> InputHandlerManager : owns
    EditorViewModelFactory --> EditorViewModel : creates
    EditorViewModelFactory --> InputHandlerManager : creates
    EditorViewModelFactory ..> TextInputViewProvider : receives

    InputHandlerManager --> TextInputViewProvider : depends
    InputHandlerManager --> InputHandler : manages
    InputHandler <|.. TextInputHandler : implements
    InputHandler <|.. HandwritingInputHandler : implements

    TextInputHandler --> TextInputViewProvider : depends
    MainEditorView --> EditorViewModel : observes
```

### 2.2 주요 클래스 관계 (Phase 2 업데이트)

**EditorActivity**:
- 단일 책임: 3단 레이아웃 관리, TextInputViewProvider 구현
- 상태: ViewModel, View 인스턴스
- **Phase 2 변경**: InputHandlerManager 멤버 제거, TextInputViewProvider 구현 추가

**EditorViewModel**:
- 단일 책임: UI 상태 관리 및 비즈니스 로직 조율
- 상태: Document, CursorPosition, TextFormat, Alignment, **InputMode**
- **Phase 2 변경**: InputHandlerManager 소유, setInputMode() 비즈니스 로직 수행

**InputHandlerManager**:
- 단일 책임: 입력 모드 전환 로직 (Strategy Pattern)
- 상태: 현재 활성 InputHandler, Handler 맵
- **Phase 2 변경**: ViewModel 소유, TextInputViewProvider 의존

**TextInputViewProvider**:
- 단일 책임: Android 플랫폼 의존성 추상화
- 구현: EditorActivity
- **Phase 2 신규**: 인터페이스 추가

---

## 3. 핵심 클래스 설계

### 3.1 EditorActivity (Phase 2 개선)

#### 3.1.1 책임

**핵심 책임**:
- 앱 진입점 및 3단 레이아웃 UI 컴포넌트 생명주기 관리
- **TextInputViewProvider 인터페이스 구현** (Android 플랫폼 의존성 제공)

**Phase 2 변경**:
- ❌ 제거: 입력 모드 전환 비즈니스 로직 (ViewModel로 이동)
- ✅ 추가: TextInputViewProvider 구현
- ✅ 간소화: updateUI()는 순수 렌더링만

#### 3.1.2 구현

```kotlin
/**
 * 메인 편집 Activity (MVP Phase 2 - MVVM 완성)
 *
 * 책임:
 * - 3단 레이아웃 UI 컴포넌트 생명주기 관리
 * - ViewModel 초기화 및 연결
 * - StateFlow 구독 및 UI 업데이트
 * - TextInputViewProvider 인터페이스 구현 (Android 플랫폼 의존성 제공)
 *
 * Phase 2 개선:
 * - InputHandlerManager 소유권 ViewModel로 이동
 * - 비즈니스 로직 제거 (순수 렌더링만)
 * - TextInputViewProvider 구현으로 Android 의존성 추상화
 */
class EditorActivity : AppCompatActivity(), TextInputViewProvider {

    // ViewModel (Jetpack ViewModel)
    private val viewModel: EditorViewModel by viewModels {
        EditorViewModelFactory(
            context = applicationContext,
            documentRepository = documentRepository,
            viewProvider = this  // ✅ TextInputViewProvider 구현체 주입
        )
    }

    // Views
    private lateinit var mainEditorView: MainEditorView
    private lateinit var toolbarPanel: ToolbarPanel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_editor)

        // Views 초기화
        setupViews()

        // ViewModel 연결
        connectViewModel()

        // ✅ InputHandlerManager 초기화 (ViewModel에서 수행)
        viewModel.initInputHandlers()

        // StateFlow 구독
        observeViewModel()

        // 초기 문서 로드
        if (savedInstanceState == null) {
            viewModel.createNewDocument()
        }
    }

    // ========================================
    // TextInputViewProvider 인터페이스 구현
    // ========================================

    /**
     * IME 입력 View 생성 (TextInputViewProvider 구현)
     *
     * InvisibleIMEEditText를 생성하고 초기화합니다.
     */
    override fun createInputView(callbacks: InvisibleIMEEditText.IMECallbacks): View {
        return InvisibleIMEEditText(this, callbacks).apply {
            tag = "InvisibleIMEEditText"
        }
    }

    /**
     * IME 입력 View를 레이아웃에 추가 (TextInputViewProvider 구현)
     */
    override fun addInputView(view: View) {
        val rootLayout = findViewById<ViewGroup>(R.id.root_layout)
        rootLayout.addView(view, ViewGroup.MarginLayoutParams(1, 1))
        view.z = -100f  // 화면 뒤에 배치
    }

    /**
     * IME 입력 View를 레이아웃에서 제거 (TextInputViewProvider 구현)
     */
    override fun removeInputView(view: View) {
        val rootLayout = findViewById<ViewGroup>(R.id.root_layout)
        rootLayout.removeView(view)
    }

    // ========================================
    // View 초기화 및 연결
    // ========================================

    private fun setupViews() {
        mainEditorView = findViewById(R.id.main_editor_view)
        val toolbarPanelView = findViewById<ViewGroup>(R.id.toolbar_panel)
        toolbarPanel = ToolbarPanel(toolbarPanelView, viewModel)
        toolbarPanel.setupTabs()
    }

    private fun connectViewModel() {
        mainEditorView.viewModel = viewModel
    }

    // ========================================
    // ViewModel StateFlow 구독
    // ========================================

    private fun observeViewModel() {
        // EditorViewState 통합 구독 (Phase 1.5+)
        lifecycleScope.launch {
            viewModel.viewState.collect { state ->
                updateUI(state)
            }
        }
    }

    /**
     * UI 업데이트 (단일 진입점)
     *
     * Phase 2 개선:
     * - InputHandlerManager 호출 제거
     * - 순수 렌더링만 수행
     *
     * MVVM 패턴 준수:
     * - State 관찰 → UI 렌더링
     * - 비즈니스 로직은 ViewModel에서 수행
     */
    private fun updateUI(state: EditorViewState) {
        // ✅ 순수 렌더링만
        if (state.renderVersion > 0) {
            mainEditorView.invalidate()
        }

        // ToolbarPanel 상태 업데이트
        toolbarPanel.updateFormatState(state.currentFormat)
        toolbarPanel.updateAlignmentState(state.currentAlignment)

        // ❌ 제거: InputHandlerManager.switchMode() 호출
        // 입력 모드 전환 로직은 ViewModel.setInputMode()에서 수행
    }
}
```

### 3.2 EditorViewModel (Phase 2 확장)

#### 3.2.1 책임

**핵심 책임**:
- UI 상태 관리 (Document, Cursor, Format, **InputMode**)
- 비즈니스 로직 조율 (TextEditorEngine, **InputHandlerManager**)
- **입력 모드 전환 제어** (Phase 2 추가)

**Phase 2 변경**:
- ✅ 추가: InputHandlerManager 소유
- ✅ 추가: setInputMode() 비즈니스 로직 수행
- ✅ 추가: handleTouchEvent() InputHandlerManager 위임

#### 3.2.2 구현

```kotlin
/**
 * EditorViewModel (MVVM Pattern - Phase 2 완성)
 *
 * 책임:
 * - UI 상태 관리 (Document, Cursor, Format, InputMode)
 * - 비즈니스 로직 조율 (TextEditorEngine, InputHandlerManager)
 * - StateFlow 통합 관리 (EditorViewState)
 *
 * Phase 2 개선:
 * - InputHandlerManager 소유 및 제어
 * - 입력 모드 전환 비즈니스 로직 수행
 * - Activity는 순수 렌더링만 수행하도록 간소화
 */
class EditorViewModel(
    val textEditorEngine: TextEditorEngine,
    val renderingPipeline: RenderingPipeline,
    val layoutEngine: LayoutEngine,
    private val positionCalculator: PositionCalculator,
    private val cursorManager: CursorManager,
    private val documentRepository: DocumentRepository,
    val strokeEngine: StrokeEngine,
    inputHandlerManager: InputHandlerManager? = null  // ✅ nullable (Factory에서 설정)
) : ViewModel() {

    // ========================================
    // InputHandlerManager 관리 (Phase 2)
    // ========================================

    private var _inputHandlerManager: InputHandlerManager? = inputHandlerManager
    private val inputHandlerManager: InputHandlerManager
        get() = _inputHandlerManager ?: error("InputHandlerManager not initialized")

    /**
     * InputHandlerManager 설정
     *
     * EditorViewModelFactory에서 ViewModel 생성 후 호출됩니다.
     * 순환 참조를 방지하기 위한 2단계 초기화 패턴입니다.
     */
    fun setInputHandlerManager(manager: InputHandlerManager) {
        _inputHandlerManager = manager
    }

    /**
     * InputHandlerManager 초기화
     *
     * EditorActivity.onCreate()에서 ViewModel 생성 후 즉시 호출합니다.
     *
     * 이유:
     * - InputHandlerManager는 ViewModel이 소유하지만,
     * - setup()은 positionCalculator가 필요하므로 생성자에서 호출 불가
     * - Factory에서 ViewModel 생성 → Activity에서 initInputHandlers() 호출
     */
    fun initInputHandlers() {
        inputHandlerManager.setup(positionCalculator)
    }

    // ========================================
    // 입력 모드 제어 (Phase 2 핵심)
    // ========================================

    /**
     * 입력 모드 설정
     *
     * Phase 2 개선:
     * - InputHandlerManager.switchMode()를 직접 호출
     * - ViewState 업데이트로 View 동기화
     *
     * MVVM 패턴 준수:
     * - ViewModel이 비즈니스 로직 수행
     * - Activity는 State 관찰 및 렌더링만
     *
     * @param mode 설정할 입력 모드 (TextInput, Handwriting, ShapeDrawing)
     */
    fun setInputMode(mode: InputMode) {
        // ✅ 1. 비즈니스 로직 실행 (ViewModel의 책임)
        inputHandlerManager.switchMode(mode)

        // ✅ 2. State 업데이트 (View 동기화)
        updateViewState {
            copy(inputMode = mode)
        }

        Log.d(TAG, "Input mode changed to: ${mode.displayName()}")
    }

    /**
     * 터치 이벤트 처리
     *
     * MainEditorView에서 onTouchEvent()를 통해 호출됩니다.
     * 현재 활성 InputHandler로 이벤트를 라우팅합니다.
     *
     * @param event MotionEvent
     * @return true: 이벤트 소비, false: 이벤트 전파
     */
    fun handleTouchEvent(event: MotionEvent): Boolean {
        return inputHandlerManager.handleTouchEvent(event)
    }

    // ========================================
    // 생명주기 관리
    // ========================================

    override fun onCleared() {
        super.onCleared()
        cursorManager.release()
        renderingPipeline.cleanup()
        _inputHandlerManager?.cleanup()  // ✅ 추가: InputHandlerManager 정리
    }

    companion object {
        private const val TAG = "EditorViewModel"
    }
}
```

### 3.3 EditorViewModelFactory (Phase 2 신규)

#### 3.3.1 책임

**핵심 책임**:
- EditorViewModel 생성 및 의존성 주입
- **순환 참조 해결** (ViewModel ↔ InputHandlerManager)
- **TextInputViewProvider 주입** (Activity에서 전달받음)

#### 3.3.2 구현

```kotlin
/**
 * EditorViewModel 생성 Factory (Phase 2 신규)
 *
 * 책임:
 * - EditorViewModel 및 모든 의존성 생성
 * - InputHandlerManager 생성 및 주입
 * - 순환 참조 해결 (ViewModel ↔ InputHandlerManager)
 *
 * 순환 참조 해결 패턴:
 * 1. ViewModel 먼저 생성 (inputHandlerManager = null)
 * 2. InputHandlerManager 생성 (viewModel 참조 가능)
 * 3. ViewModel.setInputHandlerManager() 호출
 */
class EditorViewModelFactory(
    private val context: Context,
    private val documentRepository: DocumentRepository,
    private val viewProvider: TextInputViewProvider  // ✅ Activity에서 주입
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(EditorViewModel::class.java)) {
            // 기존 의존성 생성
            val document = Document.createEmpty()
            val screenDensity = context.resources.displayMetrics.density
            val positionCalculator = PositionCalculatorImpl(document, screenDensity)
            val layoutEngine = LayoutEngineImpl()
            layoutEngine.calculateLayout(document)
            val cursorManager = CursorManager()
            val textEditorEngine = TextEditorEngineImpl(document, positionCalculator, layoutEngine)
            val dpi = context.resources.displayMetrics.densityDpi.toFloat()
            val handwritingRenderer = HandwritingRenderer(dpi)
            val renderingPipeline = RenderingPipeline(positionCalculator, handwritingRenderer)
            val strokeEngine = StrokeEngineImpl(document)

            // ========================================
            // 순환 참조 해결 패턴
            // ========================================

            // 1. ViewModel 먼저 생성 (inputHandlerManager 없이)
            val viewModel = EditorViewModel(
                textEditorEngine = textEditorEngine,
                renderingPipeline = renderingPipeline,
                layoutEngine = layoutEngine,
                positionCalculator = positionCalculator,
                cursorManager = cursorManager,
                documentRepository = documentRepository,
                strokeEngine = strokeEngine,
                inputHandlerManager = null  // ✅ 임시 null
            )

            // 2. InputHandlerManager 생성 (viewModel 참조 가능)
            val inputHandlerManager = InputHandlerManager(
                viewModel = viewModel,
                viewProvider = viewProvider  // ✅ Activity에서 주입받은 인터페이스
            )

            // 3. ViewModel에 InputHandlerManager 설정
            viewModel.setInputHandlerManager(inputHandlerManager)

            // ✅ InputHandlerManager setup 호출은 Activity에서 수행
            // viewModel.initInputHandlers() - Activity.onCreate()에서 호출

            return viewModel as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
```

### 3.4 TextInputViewProvider 인터페이스 (Phase 2 신규)

#### 3.4.1 책임

**핵심 책임**:
- Android 플랫폼 의존성(Context, ViewGroup) 추상화
- InvisibleIMEEditText View 생성/추가/제거 인터페이스 제공

**설계 근거**:
- **최소 인터페이스**: View 생성/추가/제거만 추상화
- **Android 의존성 격리**: View, Context, ViewGroup 의존성을 Activity로 제한
- **테스트 가능**: Mock TextInputViewProvider로 ViewModel 단위 테스트 가능
- **Clean Architecture**: Presentation Layer 인터페이스

#### 3.4.2 인터페이스 정의

```kotlin
/**
 * 텍스트 입력 View 제공자 인터페이스 (Phase 2 신규)
 *
 * Android 플랫폼 의존성을 추상화하여 InputHandlerManager와 TextInputHandler가
 * Activity에 직접 의존하지 않도록 합니다.
 *
 * 책임:
 * - InvisibleIMEEditText View 생성
 * - View를 Activity의 레이아웃에 추가/제거
 * - IME 이벤트 콜백 연결
 *
 * 구현:
 * - EditorActivity가 구현
 * - EditorViewModelFactory에서 ViewModel 생성 시 주입
 *
 * Clean Architecture 준수:
 * - Presentation Layer 인터페이스
 * - ViewModel은 인터페이스에만 의존
 * - Activity가 구현체 제공
 */
interface TextInputViewProvider {

    /**
     * IME 입력 View 생성
     *
     * InvisibleIMEEditText를 생성하고 초기화합니다.
     * 생성된 View는 addInputView()를 통해 레이아웃에 추가됩니다.
     *
     * @param callbacks IME 이벤트 콜백
     * @return 생성된 IME 입력 View
     */
    fun createInputView(callbacks: InvisibleIMEEditText.IMECallbacks): View

    /**
     * IME 입력 View를 레이아웃에 추가
     *
     * rootLayout에 View를 추가하고 Z-index를 설정합니다.
     *
     * @param view 추가할 View (createInputView()로 생성)
     */
    fun addInputView(view: View)

    /**
     * IME 입력 View를 레이아웃에서 제거
     *
     * @param view 제거할 View
     */
    fun removeInputView(view: View)
}
```

---

## 4. Before/After 비교

### 4.1 아키텍처 다이어그램 비교

**Before (v0.3 - Phase 1)**:
```
EditorActivity (Presentation)
├─ inputHandlerManager: InputHandlerManager  ❌ Activity 소유
├─ currentInputMode: InputMode?  ❌ State 추적
└─ updateUI(state) {
       if (state.inputMode != currentInputMode) {
           inputHandlerManager.switchMode(mode)  ❌ View가 비즈니스 로직
       }
   }

EditorViewModel (ViewModel)
└─ setInputMode(mode) {
       _viewState.update { copy(inputMode = mode) }  ❌ State만 업데이트
   }
```

**After (v0.4 - Phase 2)**:
```
EditorActivity (Presentation) : TextInputViewProvider
├─ createInputView(callbacks): View  ✅ 인터페이스 구현
├─ addInputView(view): void
├─ removeInputView(view): void
└─ updateUI(state) {
       mainEditorView.invalidate()  ✅ 순수 렌더링만
   }

EditorViewModel (ViewModel)
├─ inputHandlerManager: InputHandlerManager  ✅ ViewModel 소유
└─ setInputMode(mode) {
       inputHandlerManager.switchMode(mode)  ✅ 비즈니스 로직 수행
       _viewState.update { copy(inputMode = mode) }  ✅ State 동기화
   }
```

### 4.2 코드 비교

#### EditorActivity

**Before (v0.3)**:
```kotlin
class EditorActivity : AppCompatActivity() {
    private lateinit var inputHandlerManager: InputHandlerManager  // ❌ Activity 소유
    private var currentInputMode: InputMode? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        // ... 생성자에서 InputHandlerManager 생성 ...
        inputHandlerManager = InputHandlerManager(
            context = this,
            viewModel = viewModel,
            rootLayout = findViewById(R.id.root_layout)
        )
        inputHandlerManager.setup(positionCalculator)
    }

    private fun updateUI(state: EditorViewState) {
        // ❌ View가 비즈니스 로직 수행
        if (::inputHandlerManager.isInitialized && currentInputMode != state.inputMode) {
            inputHandlerManager.switchMode(state.inputMode)
            currentInputMode = state.inputMode
        }
    }
}
```

**After (v0.4)**:
```kotlin
class EditorActivity : AppCompatActivity(), TextInputViewProvider {
    // ❌ 제거: inputHandlerManager, currentInputMode

    override fun onCreate(savedInstanceState: Bundle?) {
        // ✅ Factory에 TextInputViewProvider(this) 전달
        val factory = EditorViewModelFactory(
            context = applicationContext,
            documentRepository = documentRepository,
            viewProvider = this  // ✅ 인터페이스 구현체 주입
        )
        viewModel = ViewModelProvider(this, factory)[EditorViewModel::class.java]

        // ✅ InputHandlerManager 초기화 (ViewModel에서 수행)
        viewModel.initInputHandlers()
    }

    private fun updateUI(state: EditorViewState) {
        // ✅ 순수 렌더링만
        mainEditorView.invalidate()
        toolbarPanel.updateFormatState(state.currentFormat)
        // InputHandlerManager 호출 제거!
    }

    // ✅ TextInputViewProvider 인터페이스 구현
    override fun createInputView(callbacks: IMECallbacks): View { ... }
    override fun addInputView(view: View) { ... }
    override fun removeInputView(view: View) { ... }
}
```

#### EditorViewModel

**Before (v0.3)**:
```kotlin
class EditorViewModel(...) : ViewModel() {
    fun setInputMode(mode: InputMode) {
        _viewState.update { it.copy(inputMode = mode) }  // ❌ State만 업데이트
        // InputHandlerManager를 모르므로 switchMode() 호출 불가
    }
}
```

**After (v0.4)**:
```kotlin
class EditorViewModel(
    private val inputHandlerManager: InputHandlerManager  // ✅ ViewModel 소유
) : ViewModel() {
    fun setInputMode(mode: InputMode) {
        // ✅ 1. 비즈니스 로직 실행 (ViewModel의 책임)
        inputHandlerManager.switchMode(mode)

        // ✅ 2. State 업데이트 (View 동기화)
        _viewState.update { it.copy(inputMode = mode) }
    }

    fun handleTouchEvent(event: MotionEvent): Boolean {
        return inputHandlerManager.handleTouchEvent(event)
    }
}
```

### 4.3 데이터 흐름 비교

**Before (v0.3)**:
```
User 액션 (손글씨 탭 클릭)
    ↓
EditorActivity
    ↓
EditorViewModel.setInputMode(HANDWRITING)
    ↓
❌ _viewState.update { inputMode = mode } (State만 업데이트)
    ↓
EditorActivity.updateUI(state)
    ↓
❌ if (state.inputMode != currentInputMode) { ... } (View가 판단)
    ↓
❌ inputHandlerManager.switchMode(mode) (View가 호출)
    ↓
InputHandlerManager.switchMode()
```

**After (v0.4)**:
```
User 액션 (손글씨 탭 클릭)
    ↓
EditorActivity
    ↓
EditorViewModel.setInputMode(HANDWRITING)
    ↓
✅ inputHandlerManager.switchMode(HANDWRITING) (직접 호출)
    ↓
✅ _viewState.update { inputMode = mode } (State 동기화)
    ↓
EditorActivity.updateUI(state)
    ↓
✅ mainEditorView.invalidate() (순수 렌더링만)
```

### 4.4 개선 효과 요약

| 항목 | Before (v0.3) | After (v0.4) | 개선 효과 |
|------|---------------|--------------|-----------|
| **InputHandlerManager 소유** | Activity | ViewModel | MVVM 패턴 준수 |
| **비즈니스 로직 위치** | Activity.updateUI() | ViewModel.setInputMode() | 책임 분리 |
| **Activity 책임** | State 관찰 + 비즈니스 로직 | State 관찰 + 렌더링만 | 간소화 |
| **Android 의존성** | Context, ViewGroup 직접 의존 | TextInputViewProvider 인터페이스 | 추상화 |
| **테스트 가능성** | Activity 통합 테스트만 | ViewModel 단위 테스트 가능 | 테스트 용이 |
| **코드 라인 수** | Activity 많음 | Activity 적음, ViewModel 적절 | 유지보수성 향상 |

---

## 5. 마이그레이션 가이드

### 5.1 단계별 적용 순서

**Step 1: TextInputViewProvider 인터페이스 추가**
- 새 파일 생성: `TextInputViewProvider.kt`
- 인터페이스 메서드 정의

**Step 2: InputHandlerManager 리팩토링**
- 생성자에서 `Context`, `ViewGroup` 제거
- `TextInputViewProvider` 파라미터 추가

**Step 3: EditorViewModel 확장**
- `inputHandlerManager` 멤버 추가
- `setInputHandlerManager()`, `initInputHandlers()` 메서드 추가
- `setInputMode()` 수정 (switchMode() 직접 호출)

**Step 4: EditorViewModelFactory 생성**
- Factory 클래스 생성
- 순환 참조 해결 로직 구현

**Step 5: EditorActivity 수정**
- `TextInputViewProvider` 구현
- `inputHandlerManager` 멤버 제거
- Factory에 `viewProvider=this` 전달
- `updateUI()` 간소화

### 5.2 테스트 전략

**단위 테스트**:
```kotlin
@Test
fun `setInputMode should switch handler and update state`() {
    // Given
    val mockInputHandlerManager = mock<InputHandlerManager>()
    val viewModel = EditorViewModel(
        // ... 기타 의존성 ...
        inputHandlerManager = mockInputHandlerManager
    )

    // When
    viewModel.setInputMode(InputMode.Handwriting)

    // Then
    verify(mockInputHandlerManager).switchMode(InputMode.Handwriting)
    assertEquals(InputMode.Handwriting, viewModel.viewState.value.inputMode)
}
```

**통합 테스트**:
```kotlin
@Test
fun `input mode change should work end-to-end`() {
    // Given
    val mockViewProvider = object : TextInputViewProvider {
        override fun createInputView(callbacks: IMECallbacks): View = mockView
        override fun addInputView(view: View) {}
        override fun removeInputView(view: View) {}
    }
    val factory = EditorViewModelFactory(context, repository, mockViewProvider)
    val viewModel = factory.create(EditorViewModel::class.java)
    viewModel.initInputHandlers()

    // When
    viewModel.setInputMode(InputMode.Handwriting)

    // Then
    assertEquals(InputMode.Handwriting, viewModel.viewState.value.inputMode)
}
```

---

## 6. 문서 승인 및 검토

**작성자**: design-architect (Claude)
**검토자**: (검토 후 추가)
**승인자**: (승인 후 추가)
**승인일**: (승인 후 추가)

---

**문서 종료**
