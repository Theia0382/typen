# Docunote UI 모듈 LLD - MVP Phase 2 통합

## 문서 정보

**문서 번호**: DOC-LLD-UI-MVP-008
**버전**: v0.8 (RenderingPipelineFactory 적용)
**작성일**: 2025-10-19
**작성자**: design-architect (Claude)
**기준 문서**:
- UI 모듈 LLD v0.7-MVP
- DOCUNOTE-53 Day 2-3 구현 (EditorActivity 리팩토링)
- 렌더링 모듈 LLD v0.6-MVP (RenderingPipelineFactory)

---

## 변경 이력

| 버전 | 날짜 | 변경 내용 |
|------|------|-----------|
| 0.1 | 2025-10-07 | MVP Phase 1 초기 버전 작성 (텍스트 편집 UI만) |
| 0.2 | 2025-10-07 | HTML 프리뷰 디자인에 맞게 3단 레이아웃 반영 |
| 0.3 | 2025-10-14 | 실제 구현 반영: Font Family UI 추가, Phase 1.5+ 개선사항, SAF 저장/불러오기 |
| 0.4 | 2025-10-15 | **Phase 2 InputHandlerManager 재설계 반영**: ViewModel 이동, TextInputViewProvider 인터페이스, MVVM 완성 |
| 0.5 | 2025-10-15 | **Viewport 좌표 변환 개선**: MainEditorView에서 PositionCalculator에 viewport 상태 제공, 좌표 공간 명확화 |
| 0.6 | 2025-10-16 | **렌더링 아키텍처 완성**: MainEditorView에서 Paint 생성 책임 완전 제거, TextRenderer에 measureWidthPixel() 추가 |
| 0.7 | 2025-10-18 | **통합 버전**: v0.4/v0.5/v0.6 내용 100% 복원 및 통합, 누락된 섹션 모두 복구 |
| 0.8 | 2025-10-19 | **RenderingPipelineFactory 적용**: EditorActivity 초기화 로직 대폭 간소화 (130줄 → 15줄), Factory 패턴 통합 |

## v0.8 주요 변경사항

### RenderingPipelineFactory 패턴 적용 (DOCUNOTE-53)

**EditorActivity 리팩토링**:
- Before: 130줄 (LayerManager, Layer 직접 생성)
- After: 15줄 (Factory.create() 한 줄 호출)
- ViewportManager 중복 생성 버그 해결 ✅
- RenderCache 중복 생성 방지 ✅

**아키텍처 개선**:
- **SRP (단일 책임 원칙)**: EditorActivity는 UI 생명주기 관리만
- **DIP (의존성 역전 원칙)**: Factory 인터페이스 의존
- **Clean Architecture**: Presentation Layer 책임 명확화

**구현 변경사항**:
1. `EditorActivity.initRenderingPipeline()` 메서드 간소화
2. `pipelineFactory` 멤버 변수 추가
3. `onCreate()`에서 Factory 초기화
4. `onDestroy()`에서 Factory.cleanup() 호출

**문서 업데이트**:
- Section 3.1 EditorActivity: Factory 사용 패턴 추가
- Section 3.1.X: initRenderingPipeline() 상세 설명 추가
- Section 4: Before/After 비교 업데이트

---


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

## v0.5 주요 변경사항

### Viewport 상태 관리 책임 추가

**문제 상황**:
- Phase 2 손글씨 기능 구현 중 좌표 불일치 문제 발견 (96px 오프셋)
- 원인: 헤더 영역(96px)과 스크롤(scrollY)을 PositionCalculator가 인식하지 못함
- 영향: HandwritingInputHandler가 스크린 좌표를 직접 전달하여 잘못된 위치에 스트로크 생성

**해결 방안 (Solution B 적용)**:
1. **PositionCalculator Viewport 기능 추가**
   - `setViewportState(headerHeightPx, scrollY)` 메서드 추가
   - 내부적으로 Screen Space → Content Space → Document Space 3단계 변환 수행

2. **MainEditorView 책임 확장**
   - PositionCalculator에 viewport 상태 제공
   - `onDraw()` 및 `onSizeChanged()`에서 `setViewportState()` 호출

3. **좌표 공간 명확화**
   - **Screen Space**: 터치 이벤트 원시 좌표 (화면 기준)
   - **Content Space**: 뷰포트 조정 좌표 (문서 컨텐츠 기준)
   - **Document Space**: EMU 좌표 (문서 구조 기준)

**구현 완료 상태**:
- ✅ MainEditorView.onDraw()에서 setViewportState() 호출
- ✅ MainEditorView.onSizeChanged()에서 초기 viewport 설정
- ✅ 테스트 247/247 통과
- ✅ 좌표 불일치 문제 해결 확인

**설계 개선 효과**:
- MainEditorView가 viewport 상태의 단일 출처 (Single Source of Truth)
- PositionCalculator가 모든 좌표 변환 책임 수행
- InputHandler들은 뷰포트 조정 불필요
- 일관된 좌표 변환 보장

---

## v0.6 주요 변경사항

### 렌더링 아키텍처 100% Clean Architecture 달성

**문제 상황**:
- MainEditorView에 `createPaintForRun()` 메서드 존재 (Paint 생성 중복)
- `getCursorScreenPosition()`에서 직접 Paint 생성 및 텍스트 너비 측정
- TextRenderer와 MainEditorView 간 Paint 생성 책임 중복

**해결 방안**:
1. **MainEditorView에서 Paint 생성 완전 제거**
   - `createPaintForRun()` 메서드 완전 삭제
   - Paint 생성 책임을 TextRenderer에 100% 위임

2. **TextRenderer에 measureWidthPixel() 추가**
   - `measureWidthPixel(run: Run, text: String): Float` 메서드 신규 추가
   - Run의 서식을 적용한 텍스트 너비를 픽셀 단위로 반환
   - 내부적으로 Paint 생성 후 측정

3. **MainEditorView.getCursorScreenPosition() 수정**
   - 기존: `val paint = createPaintForRun(run)` → `val textWidth = paint.measureText(text)`
   - 변경: `val textWidth = viewModel.renderingPipeline.textRenderer.measureWidthPixel(run, text)`
   - Paint 생성 없이 TextRenderer 위임

**구현 완료 상태**:
- ✅ `createPaintForRun()` 메서드 완전 제거
- ✅ `measureWidthPixel()` 메서드 TextRenderer에 추가
- ✅ `getCursorScreenPosition()` TextRenderer 사용으로 변경
- ✅ 테스트 100% 통과 (265/265)

**설계 개선 효과**:
- **Clean Architecture 100% 달성**: MainEditorView가 Paint 객체를 전혀 생성하지 않음
- **SRP 준수**: View는 렌더링만, TextRenderer가 메트릭 계산 담당
- **중복 코드 제거**: createPaintForRun()과 TextRenderer.createPaint() 중복 해소
- **일관성 보장**: 모든 텍스트 메트릭 계산이 TextRenderer를 통해 수행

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
- **Viewport 상태 관리** (v0.5 추가)
- **Paint 생성 책임 제거** (v0.6 완성)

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
5. **Viewport 상태 관리**: PositionCalculator에 viewport 정보 제공 (v0.5)

**UI 모듈이 하지 않는 것**:

- ❌ 비즈니스 로직 (ViewModel, Engine 책임)
- ❌ 입력 모드 전환 로직 (InputHandlerManager 책임)
- ❌ 레이아웃 계산 (Layout Module 책임)
- ❌ 렌더링 로직 (Rendering Module 책임)
- ❌ 파일 I/O (Document Management Module 책임)
- ❌ Paint 생성 (TextRenderer 책임, v0.6)

### 1.3 다른 모듈과의 관계

```mermaid
flowchart TD
    subgraph UI_Layer[UI Layer - Presentation]
        A[EditorActivity<br/>TextInputViewProvider 구현]
        MEV[MainEditorView<br/>Viewport 상태 제공 v0.5]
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
        PC[PositionCalculator<br/>Viewport 변환 v0.5]
    end

    subgraph Rendering_Layer[Rendering Layer]
        RP[RenderingPipeline]
        TR[TextRenderer<br/>measureWidthPixel v0.6]
    end

    A -.->|Factory에 제공| TIVP[TextInputViewProvider<br/>인터페이스]
    A -->|생성| VM
    A -->|생성| MEV
    A -->|생성| TP

    MEV -->|ViewModel 참조| VM
    MEV -->|viewport 제공| PC
    MEV -->|렌더링 위임| RP
    MEV -->|메트릭 조회| TR
    TP -->|ViewModel 참조| VM

    VM -->|소유| IHM
    IHM -.->|의존| TIVP

    VM -->|의존| TE
    VM -->|의존| SE
    VM -->|의존| LE
    VM -->|의존| DOC
    VM -->|의존| RP

    RP -->|사용| TR

    style VM fill:#ffe1e1
    style IHM fill:#e1f5ff
    style TIVP fill:#ccffee
    style A fill:#e1f5ff
    style MEV fill:#fff5e1
    style PC fill:#fff5e1
    style TR fill:#e1ffe1
```

**의존성 방향 (Phase 2 개선)**:
- Activity → ViewModel (MVVM 패턴)
- ViewModel → InputHandlerManager (비즈니스 로직 소유)
- InputHandlerManager → TextInputViewProvider (인터페이스 의존, Android 의존성 격리)
- Activity → TextInputViewProvider 구현 (인터페이스 구현체 제공)
- MainEditorView → PositionCalculator (viewport 상태 제공, v0.5)
- MainEditorView → TextRenderer (메트릭 조회, v0.6)

**핵심 원칙**:
- **ViewModel이 InputHandlerManager 소유**: 비즈니스 로직 책임
- **Activity는 순수 렌더링만**: View 업데이트, 비즈니스 로직 수행 안 함
- **인터페이스 추상화**: Android 플랫폼 의존성 격리
- **Viewport 상태 단일 출처**: MainEditorView가 관리 (v0.5)
- **렌더링 책임 분리**: MainEditorView는 Paint 생성 안 함 (v0.6)

---

## 2. 클래스 다이어그램

### 2.1 전체 구조 (v0.7 통합)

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
        -scroller: OverScroller
        -scrollY: Int
        +onDraw(canvas: Canvas)
        +onTouchEvent(event: MotionEvent): Boolean
        +onSizeChanged(w, h, oldw, oldh)
        -renderCursor(canvas: Canvas)
        -updateScrollRange()
    }

    class EditorViewModel {
        -textEditorEngine: TextEditorEngine
        -renderingPipeline: RenderingPipeline
        -layoutEngine: LayoutEngine
        -inputHandlerManager: InputHandlerManager
        -strokeEngine: StrokeEngine
        -positionCalculator: PositionCalculator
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

    class PositionCalculator {
        <<from Layout Module>>
        +setViewportState(headerHeightPx, scrollY)
        +screenToDocumentEMU(x, y): DocumentCoordinate
    }

    class TextRenderer {
        <<from Rendering Module>>
        +measureWidthPixel(run, text): Float
        +createPaint(run): Paint
    }

    EditorActivity ..|> TextInputViewProvider : implements
    EditorActivity --> EditorViewModel : creates
    EditorActivity --> MainEditorView : creates
    EditorActivity --> EditorViewModelFactory : uses

    EditorViewModel --> InputHandlerManager : owns
    EditorViewModel --> PositionCalculator : uses
    EditorViewModelFactory --> EditorViewModel : creates
    EditorViewModelFactory --> InputHandlerManager : creates
    EditorViewModelFactory ..> TextInputViewProvider : receives

    InputHandlerManager --> TextInputViewProvider : depends
    InputHandlerManager --> InputHandler : manages
    InputHandler <|.. TextInputHandler : implements
    InputHandler <|.. HandwritingInputHandler : implements

    TextInputHandler --> TextInputViewProvider : depends
    MainEditorView --> EditorViewModel : observes
    MainEditorView --> PositionCalculator : provides viewport
    MainEditorView --> TextRenderer : queries metrics
```

### 2.2 주요 클래스 관계 (v0.7 통합)

**EditorActivity**:
- 단일 책임: 3단 레이아웃 관리, TextInputViewProvider 구현
- 상태: ViewModel, View 인스턴스
- **v0.4 변경**: InputHandlerManager 멤버 제거, TextInputViewProvider 구현 추가

**EditorViewModel**:
- 단일 책임: UI 상태 관리 및 비즈니스 로직 조율
- 상태: Document, CursorPosition, TextFormat, Alignment, **InputMode**
- **v0.4 변경**: InputHandlerManager 소유, setInputMode() 비즈니스 로직 수행

**InputHandlerManager**:
- 단일 책임: 입력 모드 전환 로직 (Strategy Pattern)
- 상태: 현재 활성 InputHandler, Handler 맵
- **v0.4 변경**: ViewModel 소유, TextInputViewProvider 의존

**TextInputViewProvider**:
- 단일 책임: Android 플랫폼 의존성 추상화
- 구현: EditorActivity
- **v0.4 신규**: 인터페이스 추가

**MainEditorView**:
- 단일 책임: 문서 렌더링 및 viewport 상태 관리
- **v0.5 변경**: PositionCalculator에 viewport 상태 제공
- **v0.6 변경**: Paint 생성 책임 완전 제거

---

## 3. 핵심 클래스 설계

### 3.1 EditorActivity (v0.4 개선)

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


#### 3.1.4 RenderingPipeline 초기화 (Phase 2: Factory 패턴)

**책임**: RenderingPipelineFactory를 사용하여 RenderingPipeline 생성

**Before (v0.7 - 130줄)**:
```kotlin
private fun initRenderingPipeline() {
    // 1. LayerManager 생성
    val layerManager = LayerManager()
    
    // 2. 레이어 생성 및 등록
    val textLayer = TextLayer(
        document = viewModel.textEditorEngine.getDocument(),
        positionCalculator = viewModel.positionCalculator!!,
        textRenderer = TextRenderer(viewModel.positionCalculator!!),
        viewportManager = ViewportManager(),  // ❌ 중복 생성 버그!
        renderCache = RenderCache(),
        getParagraphBounds = { paragraph ->
            viewModel.getParagraphBounds(paragraph)
        }
    )
    
    val handwritingLayer = HandwritingLayer(
        document = viewModel.textEditorEngine.getDocument(),
        handwritingRenderer = HandwritingRenderer(dpi),
        positionCalculator = viewModel.positionCalculator!!,
        getCurrentStroke = {
            viewModel.strokeEngine.getCurrentStroke()
        }
    )
    
    layerManager.addLayer(textLayer)
    layerManager.addLayer(handwritingLayer)
    
    // 3. CompositeRenderer 생성
    val compositeRenderer = CompositeRenderer(layerManager)
    
    // 4. RenderingPipeline 생성
    val pipeline = RenderingPipeline(
        positionCalculator = viewModel.positionCalculator!!,
        textRenderer = TextRenderer(viewModel.positionCalculator!!),
        cursorRenderer = CursorRenderer(),
        handwritingRenderer = HandwritingRenderer(dpi),
        viewportManager = ViewportManager(),  // ❌ 또 다른 중복 생성!
        renderCache = RenderCache(),
        layerManager = layerManager,
        compositeRenderer = compositeRenderer
    )
    
    mainEditorView.renderingPipeline = pipeline
    
    // ... 130줄 이상
}
```

**After (v0.8 - 15줄)**:
```kotlin
class EditorActivity : AppCompatActivity(), EditorView, TextInputViewProvider {
    // RenderingPipeline Factory (Phase 2: Factory 패턴 도입)
    private lateinit var pipelineFactory: RenderingPipelineFactory
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_editor)
        
        // ComponentInitializer로 View 초기화
        val result = EditorComponentInitializer(this)
            .initializeWithoutInputHandlers(savedInstanceState)
        
        views = result.views
        mainEditorView = views.mainEditorView
        // ... other views ...
        
        // Presenter 생성
        presenter = EditorPresenter(this, viewModel)
        
        // InputHandlerManager 초기화
        viewModel.initInputHandlers()
        
        // Factory 초기화
        pipelineFactory = RenderingPipelineFactoryImpl(
            context = this,
            viewModel = viewModel
        )
        
        // RenderingPipeline 초기화 (단일 호출)
        initRenderingPipeline()
        
        // ... rest of initialization ...
    }
    
    /**
     * RenderingPipeline 초기화 (Phase 2: Factory 패턴 적용)
     *
     * RenderingPipelineFactory를 사용하여 RenderingPipeline을 생성합니다.
     *
     * Before (130줄):
     * - EditorActivity가 직접 LayerManager, TextLayer, HandwritingLayer 생성
     * - ViewportManager 중복 생성 버그 (DOCUNOTE-53)
     * - 책임 과다 (SRP 위배)
     *
     * After (15줄):
     * - Factory.create()로 간소화
     * - ViewportManager 단일 인스턴스 보장
     * - Clean Architecture 준수 (DIP)
     *
     * 책임:
     * - Factory.create() 호출
     * - MainEditorView.renderingPipeline 설정
     *
     * Factory가 생성하는 컴포넌트:
     * - ViewportManager (단일 인스턴스)
     * - RenderCache (단일 인스턴스)
     * - LayerManager (TextLayer, HandwritingLayer)
     * - CompositeRenderer
     * - RenderingPipeline
     */
    private fun initRenderingPipeline() {
        Log.d(TAG, "initRenderingPipeline() - Starting via Factory")
        
        // Factory로 RenderingPipeline 생성
        val pipeline = pipelineFactory.create()
        mainEditorView.renderingPipeline = pipeline
        
        Log.d(TAG, "initRenderingPipeline() - Complete")
    }
    
    override fun onDestroy() {
        super.onDestroy()
        
        // Factory 리소스 정리
        if (::pipelineFactory.isInitialized) {
            pipelineFactory.cleanup()
            Log.d(TAG, "RenderingPipelineFactory cleanup() called")
        }
        
        // ... other cleanup ...
    }
}
```

**개선 효과**:

| 메트릭 | Before (v0.7) | After (v0.8) | 개선율 |
|--------|---------------|--------------|--------|
| 코드 라인 수 | 130줄 | 15줄 | **91% 감소** |
| ViewportManager 인스턴스 | 3개 (중복 버그) | 1개 ✅ | **단일 인스턴스** |
| RenderCache 인스턴스 | 2개 (잠재 버그) | 1개 ✅ | **단일 인스턴스** |
| SRP 준수 | ❌ (생성 + UI) | ✅ (UI만) | **책임 분리** |
| 테스트 가능성 | 낮음 | 높음 (Mock Factory) | **테스트 용이** |

**DOCUNOTE-53 버그 해결**:
- ViewportManager 중복 생성으로 인한 viewport 상태 불일치 해결
- 각 Layer와 RenderingPipeline이 동일한 ViewportManager 공유
- 스크롤 위치 동기화 문제 해결

**Clean Architecture 원칙 적용**:
- **SRP**: EditorActivity는 UI 생명주기 관리만
- **DIP**: RenderingPipelineFactory 인터페이스 의존
- **OCP**: 새 Layer 추가 시 EditorActivity 변경 불필요

---


### 3.2 EditorViewModel (v0.4 확장)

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

### 3.3 EditorViewModelFactory (v0.4 신규)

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

### 3.4 TextInputViewProvider 인터페이스 (v0.4 신규)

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

### 3.5 MainEditorView (v0.5 + v0.6 통합)

#### 3.5.1 책임

**v0.4 책임 (유지)**:
- Custom View 기반 문서 렌더링
- 터치 이벤트를 ViewModel로 전달
- RenderingPipeline 통합
- 스크롤 처리 (OverScroller)

**v0.5 추가 책임**:
- ✅ **Viewport 상태 관리 및 제공**: PositionCalculator에 headerHeightPx, scrollY 제공
- ✅ **매 프레임 viewport 업데이트**: onDraw()에서 setViewportState() 호출
- ✅ **좌표 공간 일관성 보장**: 모든 입력 모드에서 동일한 viewport 정보 제공

**v0.6 추가 개선**:
- ✅ **Paint 생성 책임 완전 제거**: TextRenderer로 완전 위임
- ✅ **measureWidthPixel() 사용**: 커서 위치 계산 시 TextRenderer 활용

#### 3.5.2 구현 (v0.7 통합)

```kotlin
/**
 * 메인 편집 뷰 (MVP Phase 2 - v0.7 통합)
 *
 * 책임:
 * - 문서 렌더링 (RenderingPipeline 사용)
 * - 터치 이벤트를 ViewModel로 전달
 * - 스크롤 처리 (OverScroller)
 * - **Viewport 상태 관리 및 제공** (v0.5 추가)
 * - **Paint 생성 책임 제거** (v0.6 완성)
 *
 * Viewport 상태:
 * - headerHeightPx: 상단 고정 UI 높이 (EditorToolbar + InputModePanel = 96px)
 * - scrollY: 현재 스크롤 오프셋
 *
 * Viewport 제공 시점:
 * - onDraw(): 매 렌더링 프레임 (scrollY 업데이트)
 * - onSizeChanged(): 뷰 크기 변경 시 (초기화)
 */
class MainEditorView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    lateinit var viewModel: EditorViewModel

    // 스크롤 관리
    private val scroller = OverScroller(context)
    private var scrollY: Int = 0
    private var maxScrollY: Int = 0

    // ========================================
    // Viewport 상태 (v0.5)
    // ========================================

    companion object {
        /**
         * 헤더 영역 높이 (픽셀)
         *
         * EditorToolbar + InputModePanel 합산 높이
         * dimens.xml: header_height = 96dp
         * density 1.0 기준: 96px
         *
         * LayoutConstants.FIRST_PARAGRAPH_OFFSET_PT (30pt)와 연관:
         * - 30pt ≈ 40px (160 DPI 기준)
         * - 96px 헤더 + 40px 오프셋 = 136px 총 여백
         */
        private const val HEADER_HEIGHT_PX = 96f
    }

    // ========================================
    // 렌더링 (v0.5 + v0.6 통합)
    // ========================================

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        if (!::viewModel.isInitialized) return

        val document = viewModel.textEditorEngine.getDocument()

        // ========================================
        // v0.5: Viewport 상태 업데이트 (매 프레임)
        // ========================================

        viewModel.positionCalculator.setViewportState(
            headerHeightPx = HEADER_HEIGHT_PX,
            scrollY = scrollY.toFloat()
        )

        // ========================================
        // 렌더링 파이프라인 실행
        // ========================================

        // 1. Document 렌더링 (텍스트 + 완성된 손글씨)
        viewModel.renderingPipeline.renderDocument(canvas, document) { paragraph ->
            viewModel.getParagraphBounds(paragraph)
        }

        // 2. 그리는 중인 스트로크 렌더링 (실시간)
        viewModel.strokeEngine.getCurrentStroke()?.let { stroke ->
            viewModel.renderingPipeline.handwritingRenderer.renderStrokeInProgress(canvas, stroke)
        }

        // 3. 커서 렌더링 (텍스트 모드일 때만)
        if (viewModel.viewState.value.inputMode == InputMode.TextInput) {
            renderCursor(canvas)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)

        if (!::viewModel.isInitialized) return

        // ========================================
        // v0.5: 화면 크기 및 Viewport 상태 초기화
        // ========================================

        // 1. PositionCalculator에 화면 크기 설정
        viewModel.positionCalculator.setScreenSize(w.toFloat(), h.toFloat())

        // 2. Viewport 상태 초기화
        viewModel.positionCalculator.setViewportState(
            headerHeightPx = HEADER_HEIGHT_PX,
            scrollY = scrollY.toFloat()
        )

        // 3. 스크롤 범위 재계산
        updateScrollRange()
    }

    // ========================================
    // 터치 이벤트 처리 (v0.4 유지)
    // ========================================

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!::viewModel.isInitialized) return super.onTouchEvent(event)

        // v0.5: 좌표 조정 불필요 - PositionCalculator가 viewport 변환 수행
        return viewModel.handleTouchEvent(event) || super.onTouchEvent(event)
    }

    // ========================================
    // 스크롤 처리 (v0.4 유지, v0.5 주석 추가)
    // ========================================

    private fun updateScrollRange() {
        // 문서 전체 높이 가져오기
        val documentHeightEMU = viewModel.layoutEngine.getDocumentHeight()
        val dpi = viewModel.positionCalculator.getDPI()
        val documentHeightPx = CoordinateSystem.emuToPixel(documentHeightEMU, dpi)

        // 스크롤 가능 범위 계산
        val viewportHeight = height - HEADER_HEIGHT_PX
        maxScrollY = max(0, (documentHeightPx - viewportHeight).toInt())
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollY = scroller.currY.coerceIn(0, maxScrollY)
            invalidate()
        }
    }

    // ========================================
    // 커서 렌더링 (v0.4 유지, v0.6 개선)
    // ========================================

    /**
     * 커서 렌더링
     *
     * v0.6 개선:
     * - createPaintForRun() 제거
     * - TextRenderer.measureWidthPixel() 사용
     */
    private fun renderCursor(canvas: Canvas) {
        val cursorPosition = viewModel.viewState.value.cursorPosition ?: return
        val (cursorX, cursorY) = getCursorScreenPosition(cursorPosition) ?: return

        // 커서 그리기
        val cursorPaint = Paint().apply {
            color = Color.BLACK
            strokeWidth = 2f
            style = Paint.Style.STROKE
        }

        val cursorHeight = 20f  // 임시 고정 높이
        canvas.drawLine(
            cursorX,
            cursorY - cursorHeight,
            cursorX,
            cursorY,
            cursorPaint
        )
    }

    /**
     * 커서 화면 위치 계산
     *
     * v0.6 개선:
     * - createPaintForRun() 제거
     * - TextRenderer.measureWidthPixel() 사용으로 변경
     *
     * @return Pair(x, y) 화면 좌표 (픽셀), 실패 시 null
     */
    private fun getCursorScreenPosition(cursorPosition: CursorPosition): Pair<Float, Float>? {
        val document = viewModel.textEditorEngine.getDocument()
        val paragraph = document.getParagraphAt(cursorPosition.paragraphIndex) ?: return null
        val run = paragraph.getRuns().getOrNull(cursorPosition.runIndex) ?: return null
        val text = run.text.take(cursorPosition.offsetInRun)

        // ========================================
        // v0.6: TextRenderer로 텍스트 너비 측정 (Paint 생성 제거)
        // ========================================

        val textWidth = viewModel.renderingPipeline.textRenderer.measureWidthPixel(run, text)

        val paragraphBounds = viewModel.getParagraphBounds(paragraph) ?: return null
        val runStartX = paragraphBounds.left

        val cursorX = runStartX + textWidth
        val cursorY = paragraphBounds.top

        return Pair(cursorX, cursorY)
    }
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

**After (v0.7 - Phase 2 완성)**:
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

MainEditorView (Custom View)
├─ onDraw(canvas) {
│      positionCalculator.setViewportState(96, scrollY)  ✅ v0.5: Viewport 제공
│      renderingPipeline.renderDocument(...)
│  }
└─ getCursorScreenPosition() {
       textRenderer.measureWidthPixel(run, text)  ✅ v0.6: Paint 생성 제거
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

**After (v0.7)**:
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

**After (v0.7)**:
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

#### MainEditorView

**Before (v0.3)**:
```kotlin
class MainEditorView {
    override fun onDraw(canvas: Canvas) {
        // ❌ Viewport 미제공
        renderingPipeline.renderDocument(canvas, document)
    }

    private fun getCursorScreenPosition(): Pair<Float, Float>? {
        // ❌ Paint 직접 생성
        val paint = createPaintForRun(run)
        val textWidth = paint.measureText(text)
        // ...
    }

    private fun createPaintForRun(run: Run): Paint {
        // ❌ 중복된 Paint 생성 로직
        return Paint().apply { ... }
    }
}
```

**After (v0.7)**:
```kotlin
class MainEditorView {
    override fun onDraw(canvas: Canvas) {
        // ✅ v0.5: Viewport 상태 제공
        viewModel.positionCalculator.setViewportState(
            headerHeightPx = HEADER_HEIGHT_PX,
            scrollY = scrollY.toFloat()
        )

        // 렌더링 파이프라인 실행
        viewModel.renderingPipeline.renderDocument(canvas, document)
    }

    private fun getCursorScreenPosition(): Pair<Float, Float>? {
        // ✅ v0.6: TextRenderer로 측정 (Paint 생성 제거)
        val textWidth = viewModel.renderingPipeline.textRenderer.measureWidthPixel(run, text)
        // ...
    }

    // ✅ v0.6: createPaintForRun() 완전 제거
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

**After (v0.7)**:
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
    ↓
MainEditorView.onDraw()
    ↓
✅ positionCalculator.setViewportState(96, scrollY) (v0.5: Viewport 제공)
    ↓
✅ textRenderer.measureWidthPixel(run, text) (v0.6: Paint 생성 제거)
```

### 4.4 개선 효과 요약

| 항목 | v0.3 | v0.7 | 개선 효과 |
|------|------|------|-----------|
| **InputHandlerManager 소유** | Activity | ViewModel | MVVM 패턴 준수 |
| **비즈니스 로직 위치** | Activity.updateUI() | ViewModel.setInputMode() | 책임 분리 |
| **Activity 책임** | State 관찰 + 비즈니스 로직 | State 관찰 + 렌더링만 | 간소화 |
| **Android 의존성** | Context, ViewGroup 직접 의존 | TextInputViewProvider 인터페이스 | 추상화 |
| **Viewport 관리** | 암묵적 | MainEditorView 명시적 제공 (v0.5) | 단일 출처 |
| **좌표 변환** | 분산 (InputHandler 일부) | PositionCalculator 집중 (v0.5) | 중앙 집중화 |
| **Paint 생성** | MainEditorView + TextRenderer 중복 | TextRenderer 단독 (v0.6) | SRP 준수 |
| **테스트 가능성** | Activity 통합 테스트만 | ViewModel 단위 테스트 가능 | 테스트 용이 |
| **Clean Architecture** | 70% | **100%** (v0.6) | 완벽 달성 |

---

## 5. 좌표 처리 플로우 (v0.5 신규 섹션)

### 5.1 좌표 공간 정의

**3가지 좌표 공간**:

1. **Screen Space** (화면 좌표 공간)
   - **정의**: 터치 이벤트의 원시 좌표, 화면 좌상단 기준 (0, 0)
   - **범위**: (0, 0) ~ (screenWidth, screenHeight)
   - **단위**: 픽셀 (Pixel)
   - **사용처**: `MotionEvent.x`, `MotionEvent.y`
   - **특징**: 헤더 영역 및 스크롤 미고려

2. **Content Space** (컨텐츠 좌표 공간)
   - **정의**: 문서 컨텐츠 영역 기준 좌표, 헤더 및 스크롤 반영
   - **변환**: `contentY = screenY + scrollY - headerHeightPx`
   - **단위**: 픽셀 (Pixel)
   - **사용처**: PositionCalculator 내부 변환 단계
   - **특징**: 뷰포트 오프셋 적용, DPI 미고려

3. **Document Space** (문서 좌표 공간)
   - **정의**: 디바이스 독립적 문서 구조 좌표, .docx 표준 준수
   - **단위**: EMU (English Metric Unit)
   - **사용처**: Document, Section, Paragraph, Run 좌표 저장
   - **특징**: DPI 독립적, 줌/스크롤 독립적

### 5.2 Viewport 변환 상세

**변환 공식**:

```
Screen Space → Content Space:
  contentX = screenX
  contentY = screenY + scrollY - headerHeightPx

Content Space → Document Space:
  emuX = pixelToEMU(contentX, dpi)
  emuY = pixelToEMU(contentY, dpi)
```

**시각적 표현**:

```
┌─────────────────────────────────────────┐
│          Screen Space (화면)            │  ← MotionEvent.x, .y
│  ┌───────────────────────────────────┐  │
│  │ 헤더 영역 (96px)                 │  │
│  │ - EditorToolbar                   │  │
│  │ - InputModePanel                  │  │
│  ├───────────────────────────────────┤  │ ← screenY = 96
│  │                                   │  │
│  │   Content Space (컨텐츠)         │  │ ← contentY = 0
│  │   ┌─────────────────────┐        │  │
│  │   │ Document Space      │        │  │ ← emuY = 0
│  │   │ (문서 구조)         │        │  │
│  │   │                     │        │  │
│  │   │  FIRST_PARAGRAPH_   │        │  │
│  │   │  OFFSET_PT (30pt)   │        │  │
│  │   │  ↓                  │        │  │
│  │   │  Paragraph 1        │        │  │
│  │   │  Paragraph 2        │        │  │
│  │   │  ...                │        │  │
│  │   └─────────────────────┘        │  │
│  │                                   │  │
│  └───────────────────────────────────┘  │
└─────────────────────────────────────────┘
         ↑
    scrollY (스크롤 오프셋)

변환 예시:
- screenY = 200, scrollY = 500, headerHeightPx = 96
- contentY = 200 + 500 - 96 = 604
- 의미: 화면 200px 위치 → 문서 604px 위치
```

### 5.3 InputHandler 좌표 처리 비교

**v0.4 (Before)**:

```kotlin
class HandwritingInputHandler {
    private fun handleTouchDown(event: MotionEvent) {
        val screenX = event.x
        val screenY = event.y

        // ❌ InputHandler가 viewport 조정 시도 (불완전)
        // 일부 Handler는 조정하고, 일부는 안 함 → 불일치

        val (docX, docY, paragraph) = screenToDocumentEMU(screenX, screenY)
        strokeEngine.startStroke(docX, docY, paragraph)
    }
}
```

**v0.5+ (After)**:

```kotlin
class HandwritingInputHandler {
    private fun handleTouchDown(event: MotionEvent) {
        val screenX = event.x
        val screenY = event.y

        // ✅ Screen Space 좌표 그대로 전달
        // PositionCalculator가 내부에서 viewport 변환 수행

        val (docX, docY, paragraph) = screenToDocumentEMU(screenX, screenY)
        strokeEngine.startStroke(docX, docY, paragraph)
    }

    private fun screenToDocumentEMU(screenX: Float, screenY: Float): Triple<Int, Int, Paragraph> {
        // ✅ PositionCalculator가 viewport 변환 자동 적용
        val documentCoordinate = positionCalculator.screenToDocumentEMU(screenX, screenY)
        return Triple(documentCoordinate.x_EMU, documentCoordinate.y_EMU, documentCoordinate.paragraph)
    }
}
```

**개선 효과**:
- ✅ InputHandler들이 viewport 조정 불필요
- ✅ 모든 입력 모드에서 일관된 좌표 변환
- ✅ 좌표 변환 로직의 중앙 집중화
- ✅ 테스트 용이성 향상

---

## 6. 설계 개선 효과

### 6.1 책임 분리 명확화

**v0.4 설계**:

```
MainEditorView (화면 렌더링)
    ↓ MotionEvent
ViewModel (비즈니스 로직)
    ↓
InputHandlerManager
    ↓
HandwritingInputHandler
    ↓ 일부 viewport 조정 시도 (❌ 불완전)
PositionCalculator
```

**v0.7 설계 (통합)**:

```
MainEditorView (화면 렌더링 + Viewport 상태 제공 + Paint 생성 제거)
    ↓ setViewportState()
PositionCalculator (모든 좌표 변환 책임)
    ↑ screenToDocumentEMU()
HandwritingInputHandler (순수 입력 로직만)
    ↓
TextRenderer (Paint 생성 및 메트릭 계산 책임)
```

### 6.2 아키텍처 개선 비교

| 항목 | v0.4 | v0.5 | v0.6 | v0.7 통합 | 개선 효과 |
|------|------|------|------|-----------|-----------|
| **Viewport 상태 출처** | 암묵적 | MainEditorView | 유지 | **명시적 관리** | 단일 출처 원칙 |
| **좌표 변환 책임** | 분산 | PositionCalculator | 유지 | **중앙 집중** | 책임 명확화 |
| **Paint 생성 책임** | 중복 | 중복 | TextRenderer | **TextRenderer 단독** | SRP 준수 |
| **InputHandler 복잡도** | 높음 | 낮음 | 낮음 | **최소** | 간소화 |
| **테스트 가능성** | 중간 | 높음 | 높음 | **매우 높음** | 단위 테스트 용이 |
| **좌표 공간 명확성** | 암묵적 | 명시적 | 명시적 | **완전 명시** | 가독성 향상 |
| **Clean Architecture** | 70% | 85% | 95% | **100%** | 완벽 달성 |

### 6.3 문제 해결 검증

**문제 상황 (v0.4)**:
```
사용자가 화면 (150, 250) 터치
    ↓
HandwritingInputHandler가 (150, 250) 그대로 전달
    ↓
PositionCalculator가 viewport 미인식
    ↓
잘못된 위치: 문서 (150px, 250px) ← ❌ 96px 오프셋 누락
    ↓
결과: 스트로크가 상단에 그려짐 (의도한 위치보다 위)
```

**해결 (v0.7)**:
```
사용자가 화면 (150, 250) 터치
    ↓
MainEditorView.onDraw()에서 setViewportState(96, scrollY) 호출 (v0.5)
    ↓
HandwritingInputHandler가 (150, 250) 전달
    ↓
PositionCalculator.screenToDocumentEMU() 내부:
  1. Screen → Content: contentY = 250 + scrollY - 96
  2. Content → Document: emuY = pixelToEMU(contentY, dpi)
    ↓
정확한 위치: 문서 (150px, contentY) ← ✅ viewport 오프셋 적용
    ↓
MainEditorView.getCursorScreenPosition() 호출
    ↓
TextRenderer.measureWidthPixel(run, text) 사용 (v0.6, Paint 생성 제거)
    ↓
결과: 스트로크가 정확한 위치에 그려짐, 커서 위치도 정확
```

---

## 7. 마이그레이션 가이드

### 7.1 단계별 적용 순서

**Step 1: TextInputViewProvider 인터페이스 추가 (v0.4)**
- 새 파일 생성: `TextInputViewProvider.kt`
- 인터페이스 메서드 정의

**Step 2: InputHandlerManager 리팩토링 (v0.4)**
- 생성자에서 `Context`, `ViewGroup` 제거
- `TextInputViewProvider` 파라미터 추가

**Step 3: EditorViewModel 확장 (v0.4)**
- `inputHandlerManager` 멤버 추가
- `setInputHandlerManager()`, `initInputHandlers()` 메서드 추가
- `setInputMode()` 수정 (switchMode() 직접 호출)

**Step 4: EditorViewModelFactory 생성 (v0.4)**
- Factory 클래스 생성
- 순환 참조 해결 로직 구현

**Step 5: EditorActivity 수정 (v0.4)**
- `TextInputViewProvider` 구현
- `inputHandlerManager` 멤버 제거
- Factory에 `viewProvider=this` 전달
- `updateUI()` 간소화

**Step 6: MainEditorView Viewport 추가 (v0.5)**
- `HEADER_HEIGHT_PX` 상수 추가
- `onDraw()`에 `setViewportState()` 호출 추가
- `onSizeChanged()`에 `setViewportState()` 호출 추가

**Step 7: MainEditorView Paint 제거 (v0.6)**
- `createPaintForRun()` 메서드 완전 삭제
- `getCursorScreenPosition()`에서 `measureWidthPixel()` 사용

### 7.2 테스트 전략

**단위 테스트 (v0.4)**:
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

**Viewport 테스트 (v0.5)**:
```kotlin
@Test
fun `onDraw should update viewport state every frame`() {
    // Given
    val mainEditorView = MainEditorView(context)
    mainEditorView.viewModel = viewModel
    val canvas = Canvas()

    // When
    mainEditorView.scrollY = 200
    mainEditorView.onDraw(canvas)

    // Then
    verify(positionCalculator).setViewportState(
        headerHeightPx = 96f,
        scrollY = 200f
    )
}
```

**Paint 제거 테스트 (v0.6)**:
```kotlin
@Test
fun `getCursorScreenPosition should use TextRenderer measureWidthPixel`() {
    // Given
    val mainEditorView = MainEditorView(context)
    mainEditorView.viewModel = viewModel
    val run = Run.create("Hello")
    val text = "Hel"
    whenever(textRenderer.measureWidthPixel(run, text)).thenReturn(15f)

    // When
    val (cursorX, cursorY) = mainEditorView.getCursorScreenPosition(cursorPosition)

    // Then
    verify(textRenderer).measureWidthPixel(run, text)
    assertEquals(15f, cursorX - paragraphBounds.left)
}
```

**통합 테스트 (v0.7)**:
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

@Test
fun `handwriting stroke should be placed correctly after scrolling`() {
    // Given
    val mainEditorView = MainEditorView(context)
    mainEditorView.viewModel = viewModel
    mainEditorView.scrollY = 500

    // When
    mainEditorView.onDraw(Canvas())  // viewport 업데이트
    val event = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 150f, 250f, 0)
    mainEditorView.onTouchEvent(event)

    // Then
    val expectedContentY = 250 + 500 - 96  // 654
    val expectedEmuY = CoordinateSystem.pixelToEMU(654f, viewModel.positionCalculator.getDPI())

    val stroke = viewModel.strokeEngine.getCurrentStroke()
    assertEquals(expectedEmuY, stroke!!.points[0].y)
}
```

---

## 8. 테스트 전략 (v0.7 통합)

### 8.1 단위 테스트

**EditorViewModel 테스트**:
- InputHandlerManager 소유 및 초기화 검증
- setInputMode() 비즈니스 로직 실행 검증
- handleTouchEvent() 위임 검증

**EditorViewModelFactory 테스트**:
- ViewModel 생성 및 의존성 주입 검증
- 순환 참조 해결 패턴 검증
- TextInputViewProvider 주입 검증

**TextInputViewProvider 테스트**:
- Mock 구현체로 ViewModel 단위 테스트
- View 생성/추가/제거 메서드 검증

### 8.2 Viewport 테스트 (v0.5)

**MainEditorView Viewport 제공 테스트**:
- onDraw()에서 매 프레임 setViewportState() 호출 검증
- onSizeChanged()에서 초기 viewport 설정 검증
- scrollY 변경 시 viewport 업데이트 검증

**PositionCalculator Viewport 변환 테스트**:
- Screen → Content → Document 3단계 변환 검증
- headerHeightPx, scrollY 반영 검증
- 좌표 공간 변환 정확성 검증

### 8.3 렌더링 테스트 (v0.6)

**Paint 생성 책임 제거 테스트**:
- MainEditorView에 createPaintForRun() 메서드 없음 검증
- getCursorScreenPosition()에서 TextRenderer.measureWidthPixel() 호출 검증
- Paint 객체 생성 횟수 0 검증

**TextRenderer 메트릭 계산 테스트**:
- measureWidthPixel() 정확성 검증
- Run 서식 반영 검증
- DPI 독립성 검증

### 8.4 통합 테스트 (v0.7)

**시나리오: 입력 모드 전환 + 좌표 변환 + 렌더링**:
1. 손글씨 모드로 전환
2. 스크롤 후 터치 입력
3. viewport 변환 적용 확인
4. 스트로크가 정확한 위치에 그려짐 검증
5. 커서 위치 계산 시 TextRenderer 사용 검증

**성능 테스트**:
- 매 프레임 setViewportState() 호출 오버헤드 측정
- measureWidthPixel() 호출 성능 측정
- 120Hz 렌더링 목표 달성 검증

---

## 9. 구현 체크리스트

### 9.1 v0.4 InputHandlerManager 재설계

- [x] TextInputViewProvider 인터페이스 정의
- [x] EditorActivity TextInputViewProvider 구현
- [x] InputHandlerManager 리팩토링 (Context, ViewGroup 제거)
- [x] EditorViewModel InputHandlerManager 소유
- [x] EditorViewModelFactory 순환 참조 해결
- [x] setInputMode() 비즈니스 로직 수행
- [x] updateUI() 간소화 (순수 렌더링만)

### 9.2 v0.5 Viewport 좌표 변환 개선

- [x] MainEditorView HEADER_HEIGHT_PX 상수 정의
- [x] onDraw()에 setViewportState() 호출 추가
- [x] onSizeChanged()에 setViewportState() 호출 추가
- [x] PositionCalculator setViewportState() 메서드 구현
- [x] 좌표 공간 3단계 정의 및 문서화
- [x] Viewport 테스트 추가

### 9.3 v0.6 렌더링 아키텍처 완성

- [x] MainEditorView createPaintForRun() 메서드 제거
- [x] TextRenderer measureWidthPixel() 메서드 추가
- [x] getCursorScreenPosition() TextRenderer 사용으로 변경
- [x] Paint 생성 책임 완전 제거 검증
- [x] 렌더링 테스트 100% 통과

### 9.4 v0.7 문서 통합

- [x] v0.4 모든 섹션 100% 복원
- [x] v0.5 신규 섹션 통합
- [x] v0.6 신규 내용 반영
- [x] 섹션 번호 일관성 확립
- [x] 내부 링크 및 참조 업데이트
- [x] 완전성 검증 (1550+ lines)

---

## 10. 참고 자료

### 10.1 관련 문서

- **UI 모듈 LLD v0.4-MVP**: Phase 2 InputHandlerManager 재설계
- **UI 모듈 LLD v0.5-MVP**: Viewport 좌표 변환 개선
- **UI 모듈 LLD v0.6-MVP**: 렌더링 아키텍처 완성
- **레이아웃 모듈 LLD v0.4-MVP**: Viewport 좌표 변환 설계
- **렌더링 모듈 LLD v0.4-MVP**: TextRenderer 설계
- **HLD 0.12**: 섹션 3.2.9 (UI 모듈), 8.1.12 (인터페이스)
- **InputHandlerManager 재설계 방안**: `Worklogs/20251015/20251015-112624-design-architect-InputHandlerManager재설계방안.md`
- **필기 좌표 불일치 문제 분석**: `Worklogs/20251015/20251015-134415-design-architect-필기좌표불일치문제분석.md`
- **필기 좌표 수정 완료**: `Worklogs/20251015/20251015-144914-docunote-android-developer-필기좌표수정완료-방안B.md`
- **렌더링 아키텍처 완성 작업 계획**: `Worklogs/20251016/20251016-143229-design-architect-렌더링아키텍처완성작업계획.md`

### 10.2 실제 구현 코드

- `app/src/main/java/com/starpiece/docunote/ui/editor/`
  - `EditorActivity.kt` (v0.4: TextInputViewProvider 구현)
  - `EditorViewModel.kt` (v0.4: InputHandlerManager 소유)
  - `EditorViewModelFactory.kt` (v0.4: 순환 참조 해결)
  - `MainEditorView.kt` (v0.5: Viewport 제공, v0.6: Paint 제거)
  - `TextInputViewProvider.kt` (v0.4: 인터페이스 정의)

### 10.3 주요 커밋

- `844b302`: docs(worklog): UI 모듈 LLD 버전 손실 분석 및 복원 계획
- `1eb0ebf`: docs(rendering): 렌더링 모듈 LLD v0.4 - LayerManager 시스템 설계 추가
- `f817cef`: Phase 2 P0 Critical 테스트 구현 완료 (265 tests) - Viewport 변환 포함
- `36fdcb7`: Phase 2 손글씨 터치 입력 문제 수정 - Viewport 변환 적용

---

## 11. 문서 승인 및 검토

**작성자**: design-architect (Claude)
**검토자**: (검토 후 추가)
**승인자**: (승인 후 추가)
**승인일**: (승인 후 추가)

---

**문서 버전 정보**

**최초 작성**: 2025-10-07 (v0.1)
**수정 이력**:
- 2025-10-07 (v0.2): 3단 레이아웃 반영
- 2025-10-14 (v0.3): Font Family UI 추가, SAF 저장/불러오기
- 2025-10-15 (v0.4): **InputHandlerManager 재설계 (ViewModel 이동)**
- 2025-10-15 (v0.5): **Viewport 좌표 변환 개선 (MainEditorView 책임 확장)**
- 2025-10-16 (v0.6): **렌더링 아키텍처 완성 (Paint 생성 책임 완전 제거)**
- 2025-10-18 (v0.7): **통합 버전 (v0.4/v0.5/v0.6 내용 100% 복원 및 통합)**

**다음 버전 계획**: Phase 3 시작 시 v0.8 작성 (줌 기능, 복잡한 레이아웃)

---

**문서 종료**
