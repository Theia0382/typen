# Docunote UI 모듈 LLD - MVP Phase 1

## 문서 정보

**문서 번호**: DOC-LLD-UI-MVP-001
**버전**: v0.3 (MVP Phase 1 - 실제 구현 반영)
**작성일**: 2025-10-14
**작성자**: design-architect (Claude)
**기준 문서**:
- HLD 0.11 (섹션 3.2.9, 8.1.12)
- MVP 로드맵 v0.4 (Font Family 추가)
- 레이아웃 모듈 LLD v0.1-MVP
- 텍스트 편집 모듈 LLD v0.1-MVP
- 렌더링 모듈 LLD v0.1-MVP
- 실제 구현 코드 (app/src/main/java/com/starpiece/docunote/presentation/ui/)

---

## 변경 이력

| 버전 | 날짜 | 변경 내용 |
|------|------|-----------|
| 0.1 | 2025-10-07 | MVP Phase 1 초기 버전 작성 (텍스트 편집 UI만) |
| 0.2 | 2025-10-07 | HTML 프리뷰 디자인에 맞게 3단 레이아웃 반영 |
| 0.3 | 2025-10-14 | 실제 구현 반영: Font Family UI 추가, Phase 1.5+ 개선사항, SAF 저장/불러오기 |

## v0.3 주요 변경 사항

1. **폰트 패밀리 UI 추가** (MVP 로드맵 v0.4 반영):
   - `HomeTabView`에 `spinner_font_family` 추가
   - `FontFamily` 열거형 지원 (SANS_SERIF, SERIF, MONOSPACE)
   - `EditorViewModel.setFontFamily(fontFamily: FontFamily)` 메서드 추가
   - `SimpleTextFormat`에 `fontFamily` 필드 추가
   - UI 배치 순서 변경: 스타일 → 폰트 패밀리 → 폰트 크기 → 정렬 → 문서

2. **Phase 1.5+ UI 개선사항** (IME 및 Composing 텍스트):
   - `InvisibleIMEEditText`: 한글 조합 텍스트 처리
   - `EditorViewModel.setComposingText(text: String)` 메서드 추가
   - `EditorViewState.composingText` 필드 추가
   - `MainEditorView`에서 Composing 텍스트 실시간 렌더링
   - 커서 메트릭 계산 위임 (TextRenderer → RenderingPipeline)

3. **저장/불러오기 기능 구현** (SAF 기반):
   - `EditorViewModel.saveDocumentToUri(uri: Uri, context: Context)` 추가
   - `EditorViewModel.loadDocumentFromUri(uri: Uri, context: Context)` 추가
   - `EditorActivity`에 SAF Launcher 통합
   - `HomeTabView`에 저장/불러오기 버튼 추가

4. **MVP Pattern 도입**:
   - `EditorView` 인터페이스 정의
   - `EditorPresenter` 클래스 추가
   - Activity의 비즈니스 로직 분리

5. **리소스 파일 정비**:
   - `strings.xml`: 폰트 관련 문자열 추가
   - `arrays.xml`: `font_families` 배열 추가
   - `tab_home.xml`: 폰트 패밀리 Spinner 추가

---

## 1. 모듈 개요

### 1.1 MVP 범위 정의

본 문서는 **MVP Phase 1 (최소 기능 프로토타입)** 에 필요한 UI 모듈의 간소화된 설계를 다룹니다.

**MVP 철학**: "완벽한 UI 시스템보다 동작하는 텍스트 편집 화면이 더 많은 것을 가르쳐준다"

#### 포함 기능 (MVP Phase 1)

✅ **MainEditorView (기본 편집 캔버스)**
- Custom View 기반 렌더링
- 터치 이벤트 처리 (탭 → 커서 이동)
- 기본 스크롤 (세로 스크롤만)
- 문서 렌더링 (RenderingEngine 연동)

✅ **ToolbarPanel (우측 도구 패널)**
- HOME 탭만 (INSERT, LAYOUT 탭은 Phase 2)
- 텍스트 서식 도구: Bold, Italic, Underline, FontFamily(3종), FontSize(3단계), Alignment(3단계)
- 문서 도구: 저장, 불러오기 (SAF 기반)
- 탭 UI 구조 (확장 가능)

✅ **EditorViewModel (MVVM 패턴)**
- 문서 상태 관리 (Document)
- 커서 위치 상태 (CursorPosition)
- 현재 서식 상태 (SimpleTextFormat with FontFamily)
- Composing 텍스트 상태 (한글 조합 중)
- 통합 EditorViewState (단일 StateFlow)
- SAF 기반 저장/불러오기 메서드

✅ **EditorActivity (진입점)**
- 3단 레이아웃 관리
- ViewModel 생명주기 관리
- View 초기화 및 연결
- StateFlow 구독 및 UI 업데이트

#### 제외 기능 (Phase 2-3에서 추가)

❌ **PageThumbnailView (Phase 2)**
- 좌측 페이지 썸네일 목록
- 페이지 네비게이션
- 썸네일 이미지 생성 및 캐싱
- **MVP Phase 1**: 레이아웃 구조만 준비, visibility="gone"으로 숨김

❌ **EditorToolbar (중앙 상단 툴바, Phase 2)**
- 편집 모드 전환 (선택, 텍스트, 펜, 지우개)
- Undo/Redo 버튼
- 줌 제어 (확대/축소/100%)
- **MVP Phase 1**: 기본 구조만 준비

❌ **StatusBar (하단 상태바, Phase 2)**
- 페이지 번호 표시
- 줌 레벨 표시
- 단어 수 표시
- **MVP Phase 1**: 기본 구조만 준비

❌ **고급 제스처 (Phase 2-3)**
- 줌 제스처 (pinch-to-zoom)
- 팬 제스처
- 멀티터치

❌ **고급 입력 모드 (Phase 2-3)**
- 손글씨 입력 모드
- 도형 그리기 모드
- 드래그 선택 모드

### 1.2 책임 범위

**UI 모듈의 핵심 책임**:

1. **View 계층 관리**: Android View 생명주기 및 렌더링
2. **사용자 입력 처리**: 터치 이벤트를 비즈니스 로직으로 변환
3. **상태 표시**: ViewModel 상태를 UI로 반영
4. **이벤트 라우팅**: 사용자 액션을 적절한 모듈로 전달

**UI 모듈이 하지 않는 것**:

- ❌ 비즈니스 로직 (ViewModel, Engine 책임)
- ❌ 레이아웃 계산 (Layout Module 책임)
- ❌ 렌더링 로직 (Rendering Module 책임)
- ❌ 파일 I/O (Document Management Module 책임)

### 1.3 다른 모듈과의 관계

```mermaid
flowchart TD
    A[EditorActivity] -->|생성| VM[EditorViewModel]
    A -->|생성| MEV[MainEditorView]
    A -->|생성| TP[ToolbarPanel]
    A -->|생성| PTV[PageThumbnailView<br/>Phase 2]
    A -->|생성| ET[EditorToolbar<br/>Phase 2]
    A -->|생성| SB[StatusBar<br/>Phase 2]

    MEV -->|ViewModel 참조| VM
    TP -->|ViewModel 참조| VM
    PTV -.->|ViewModel 참조| VM
    ET -.->|ViewModel 참조| VM

    VM -->|의존| TE[TextEditorEngine]
    VM -->|의존| RE[RenderingEngine]
    VM -->|의존| LE[LayoutEngine]
    VM -->|의존| DOC[Document]

    MEV -->|onDraw 호출| RE
    MEV -->|터치 이벤트| PC[PositionCalculator]
    PC -->|DocumentPosition| VM

    style A fill:#e1f5ff
    style MEV fill:#fff4e1
    style TP fill:#fff4e1
    style VM fill:#ffe1e1
    style PTV fill:#ddd,stroke-dasharray: 5 5
    style ET fill:#ddd,stroke-dasharray: 5 5
    style SB fill:#ddd,stroke-dasharray: 5 5
```

**의존성 방향**: Activity → View/ViewModel → Domain Logic

**점선 컴포넌트**: Phase 2에 구현 예정

### 1.4 확장 계획

**Phase 2에서 추가될 기능**:
- PageThumbnailView 구현 (좌측 사이드바)
- EditorToolbar 구현 (중앙 상단 툴바)
- StatusBar 구현 (하단 상태바)
- INSERT, LAYOUT 탭 추가
- 손글씨 입력 모드 전환
- 줌/팬 제스처

**Phase 3에서 추가될 기능**:
- 드래그 선택 UI
- 컨텍스트 메뉴
- 키보드 단축키
- 접근성 지원
- 120Hz 최적화

---

## 2. 클래스 다이어그램

### 2.1 전체 구조

```mermaid
classDiagram
    class EditorActivity {
        -viewModel: EditorViewModel
        -mainEditorView: MainEditorView
        -toolbarPanel: ToolbarPanel
        -pageThumbnailView: PageThumbnailView
        -editorToolbar: EditorToolbar
        -statusBar: StatusBar
        +onCreate(savedInstanceState: Bundle?)
        -observeViewModel()
        -setupViews()
        -setupLayout()
    }

    class MainEditorView {
        -viewModel: EditorViewModel
        -renderingEngine: RenderingEngine
        -positionCalculator: PositionCalculator
        -scroller: OverScroller
        -scrollY: Float
        +onDraw(canvas: Canvas)
        +onTouchEvent(event: MotionEvent): Boolean
        +onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int)
        -handleTap(x: Float, y: Float)
        -handleScroll(deltaY: Float)
    }

    class ToolbarPanel {
        -viewModel: EditorViewModel
        -currentTab: ToolbarTab
        -homeTabView: HomeTabView
        -insertTabView: InsertTabView
        -layoutTabView: LayoutTabView
        +setupTabs()
        +switchTab(tab: ToolbarTab)
        +showTab(tab: ToolbarTab)
        +hideTab(tab: ToolbarTab)
    }

    class HomeTabView {
        -viewModel: EditorViewModel
        -btnBold: Button
        -btnItalic: Button
        -spinnerFontSize: Spinner
        -btnAlignLeft: Button
        -btnAlignCenter: Button
        -btnAlignRight: Button
        +setup()
        +updateFormatState(format: SimpleTextFormat)
        +updateAlignmentState(alignment: TextAlignment)
        -onBoldClicked()
        -onItalicClicked()
        -onFontSizeChanged(size: FontSize)
        -onAlignmentChanged(alignment: TextAlignment)
    }

    class PageThumbnailView {
        <<Phase 2>>
        -viewModel: EditorViewModel
        -thumbnailAdapter: ThumbnailAdapter
        +setPages(pages: List~Section~)
        +selectPage(index: Int)
        +updateThumbnail(index: Int, bitmap: Bitmap)
    }

    class EditorToolbar {
        <<Phase 2>>
        -viewModel: EditorViewModel
        -btnUndo: Button
        -btnRedo: Button
        -btnSelect: Button
        -btnText: Button
        -btnPen: Button
        -btnEraser: Button
        -btnZoomIn: Button
        -btnZoomOut: Button
        +setup()
        +updateMode(mode: EditMode)
        -onUndoClicked()
        -onRedoClicked()
        -onModeChanged(mode: EditMode)
    }

    class StatusBar {
        <<Phase 2>>
        -viewModel: EditorViewModel
        -txtPageInfo: TextView
        -txtZoomLevel: TextView
        -txtWordCount: TextView
        +setup()
        +updatePageInfo(current: Int, total: Int)
        +updateZoomLevel(zoom: Float)
        +updateWordCount(count: Int)
    }

    class EditorViewModel {
        -textEditorEngine: TextEditorEngine
        -renderingEngine: RenderingEngine
        -layoutEngine: LayoutEngine
        -positionCalculator: PositionCalculator
        -document: MutableStateFlow~Document~
        -cursorPosition: MutableStateFlow~DocumentPosition?~
        -currentFormat: MutableStateFlow~SimpleTextFormat~
        -currentAlignment: MutableStateFlow~TextAlignment~
        -renderTrigger: MutableSharedFlow~Unit~
        +insertText(text: String)
        +deleteText(direction: DeleteDirection)
        +moveCursor(direction: CursorDirection)
        +setCursorByScreenTouch(screenX: Float, screenY: Float)
        +applyFormat(format: SimpleTextFormat)
        +applyAlignment(alignment: TextAlignment)
        +loadDocument(path: String)
        +saveDocument(path: String)
    }

    class ToolbarTab {
        <<enumeration>>
        HOME
        INSERT
        LAYOUT
    }

    EditorActivity --> EditorViewModel
    EditorActivity --> MainEditorView
    EditorActivity --> ToolbarPanel
    EditorActivity --> PageThumbnailView
    EditorActivity --> EditorToolbar
    EditorActivity --> StatusBar

    MainEditorView --> EditorViewModel
    ToolbarPanel --> EditorViewModel
    ToolbarPanel --> HomeTabView
    ToolbarPanel --> ToolbarTab
    HomeTabView --> EditorViewModel
    PageThumbnailView --> EditorViewModel
    EditorToolbar --> EditorViewModel
    StatusBar --> EditorViewModel
```

### 2.2 주요 클래스 관계

**EditorActivity**:
- 단일 책임: 3단 레이아웃 관리 및 컴포넌트 조립
- 상태: ViewModel, View 인스턴스 (MainEditorView, ToolbarPanel, PageThumbnailView, EditorToolbar, StatusBar)
- 의존성: Android Activity 생명주기

**MainEditorView**:
- 단일 책임: 문서 렌더링 및 터치 이벤트 처리
- 상태: 스크롤 위치, 뷰포트
- 의존성: EditorViewModel, RenderingEngine

**ToolbarPanel**:
- 단일 책임: 우측 도구 패널 관리 (탭 전환 및 도구 표시)
- 상태: 현재 활성 탭, 탭별 뷰
- 의존성: EditorViewModel, HomeTabView (MVP Phase 1)

**HomeTabView**:
- 단일 책임: HOME 탭 도구 UI 관리 및 이벤트 처리
- 상태: 현재 선택된 도구
- 의존성: EditorViewModel

**EditorViewModel**:
- 단일 책임: UI 상태 관리 및 비즈니스 로직 조율
- 상태: Document, CursorPosition, TextFormat, Alignment
- 의존성: TextEditorEngine, RenderingEngine, LayoutEngine

---

## 3. 핵심 클래스 설계

### 3.1 EditorActivity

#### 3.1.1 책임

**핵심 책임**: 앱 진입점 및 3단 레이아웃 UI 컴포넌트 생명주기 관리

**왜 필요한가?**
- Android Activity 생명주기 관리
- 3단 레이아웃 (좌측 썸네일 + 중앙 편집 + 우측 도구) 조립
- ViewModel, View 인스턴스 생성 및 연결
- StateFlow 구독 및 UI 업데이트 조율

#### 3.1.2 구현

```kotlin
/**
 * 메인 편집 Activity (MVP Phase 1 - 3단 레이아웃)
 *
 * 책임:
 * - 3단 레이아웃 UI 컴포넌트 생명주기 관리
 * - ViewModel 초기화 및 연결
 * - StateFlow 구독 및 UI 업데이트
 *
 * MVP 간소화:
 * - 단일 Activity (멀티 액티비티 없음)
 * - 3단 레이아웃 (좌측 썸네일, 중앙 편집, 우측 도구)
 * - Phase 2 컴포넌트는 기본 구조만 (PageThumbnailView, EditorToolbar, StatusBar)
 * - 기본 상태 복원 (Phase 2: 완전한 상태 복원)
 */
class EditorActivity : AppCompatActivity() {

    // ViewModel (Jetpack ViewModel)
    private val viewModel: EditorViewModel by viewModels {
        EditorViewModelFactory(applicationContext)
    }

    // Views
    private lateinit var mainEditorView: MainEditorView
    private lateinit var toolbarPanel: ToolbarPanel
    private lateinit var pageThumbnailView: PageThumbnailView  // Phase 2
    private lateinit var editorToolbar: EditorToolbar  // Phase 2
    private lateinit var statusBar: StatusBar  // Phase 2

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_editor)

        // Views 초기화
        setupViews()

        // 레이아웃 설정
        setupLayout()

        // ViewModel 연결
        connectViewModel()

        // StateFlow 구독
        observeViewModel()

        // 초기 문서 로드 (또는 새 문서 생성)
        if (savedInstanceState == null) {
            // MVP: 새 빈 문서 생성
            viewModel.createNewDocument()
        }
    }

    /**
     * Views 초기화
     */
    private fun setupViews() {
        // 중앙 편집 영역
        mainEditorView = findViewById(R.id.main_editor_view)

        // 우측 도구 패널
        val toolbarPanelView = findViewById<ViewGroup>(R.id.toolbar_panel)
        toolbarPanel = ToolbarPanel(toolbarPanelView, viewModel)
        toolbarPanel.setupTabs()  // HOME 탭만 설정 (MVP)

        // 좌측 페이지 썸네일 (Phase 2)
        pageThumbnailView = findViewById(R.id.page_thumbnail_view)
        pageThumbnailView.visibility = View.GONE  // MVP: 숨김

        // 중앙 상단 편집 툴바 (Phase 2)
        editorToolbar = findViewById(R.id.editor_toolbar)
        editorToolbar.visibility = View.GONE  // MVP: 숨김

        // 하단 상태바 (Phase 2)
        statusBar = findViewById(R.id.status_bar)
        statusBar.visibility = View.GONE  // MVP: 숨김
    }

    /**
     * 레이아웃 설정
     */
    private fun setupLayout() {
        // MVP Phase 1: 기본 3단 레이아웃 구조
        // Phase 2: PageThumbnailView, EditorToolbar, StatusBar 표시
    }

    /**
     * ViewModel 연결
     */
    private fun connectViewModel() {
        // MainEditorView에 ViewModel 연결
        mainEditorView.viewModel = viewModel
    }

    /**
     * ViewModel StateFlow 구독
     */
    private fun observeViewModel() {
        // 렌더링 트리거 구독
        lifecycleScope.launch {
            viewModel.renderTrigger.collect {
                mainEditorView.invalidate()  // View 재렌더링
            }
        }

        // 현재 서식 상태 구독
        lifecycleScope.launch {
            viewModel.currentFormat.collect { format ->
                toolbarPanel.updateFormatState(format)
            }
        }

        // 현재 정렬 상태 구독
        lifecycleScope.launch {
            viewModel.currentAlignment.collect { alignment ->
                toolbarPanel.updateAlignmentState(alignment)
            }
        }

        // 커서 위치 구독 (Phase 2: 커서 표시 최적화)
        lifecycleScope.launch {
            viewModel.cursorPosition.collect { position ->
                // MVP: 전체 화면 재렌더링
                mainEditorView.invalidate()
            }
        }
    }

    /**
     * 상태 저장 (Phase 2: 완전한 상태 복원)
     */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // MVP: 간단한 상태만 저장
        // Phase 2: Document path, 스크롤 위치, 커서 위치 등
    }

    /**
     * 뒤로 가기 처리
     */
    override fun onBackPressed() {
        // MVP: 간단한 종료 확인
        // Phase 2: 저장 안 된 변경사항 확인
        finish()
    }
}

/**
 * EditorViewModel Factory
 */
class EditorViewModelFactory(
    private val context: Context
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(EditorViewModel::class.java)) {
            // 의존성 생성
            val document = Document()  // 새 빈 문서
            val layoutEngine = LayoutEngineImpl()
            val positionCalculator = PositionCalculatorImpl(
                document = document,
                layoutEngine = layoutEngine,
                screenDensity = context.resources.displayMetrics.densityDpi.toFloat()
            )
            val textEditorEngine = TextEditorEngineImpl(
                document, positionCalculator, layoutEngine
            )
            val renderingEngine = RenderingEngine(
                layoutEngine, positionCalculator
            )

            @Suppress("UNCHECKED_CAST")
            return EditorViewModel(
                document, textEditorEngine, renderingEngine, layoutEngine, positionCalculator
            ) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
```

---

### 3.2 MainEditorView

#### 3.2.1 책임

**핵심 책임**: 문서 렌더링 및 터치 이벤트 처리

**왜 필요한가?**
- Canvas 기반 커스텀 렌더링 필요
- 터치 이벤트를 문서 위치로 변환
- 스크롤 관리

#### 3.2.2 구현

```kotlin
/**
 * 메인 편집 View (Custom View)
 *
 * 책임:
 * - 문서 렌더링 (Canvas 기반)
 * - 터치 이벤트 처리 (탭 → 커서 이동)
 * - 스크롤 관리 (세로 스크롤)
 *
 * MVP 간소화:
 * - 단순 세로 스크롤만
 * - 줌 기능 없음 (1.0 고정)
 * - 기본 터치 이벤트만 (탭, 스크롤)
 *
 * Phase 2 확장:
 * - 손글씨 입력 모드
 * - 줌/팬 제스처
 * - 드래그 선택
 */
class MainEditorView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    // ViewModel 참조 (Activity에서 설정)
    lateinit var viewModel: EditorViewModel

    // 렌더링 엔진 (ViewModel에서 가져옴)
    private val renderingEngine: RenderingEngine
        get() = viewModel.getRenderingEngine()

    // 스크롤 관리
    private val scroller = OverScroller(context)
    private var scrollY: Float = 0f

    // 뷰포트 (화면 영역)
    private var viewport: Rect = Rect(0, 0, 0, 0)

    /**
     * onDraw - 문서 렌더링
     */
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        // 배경 그리기
        canvas.drawColor(Color.WHITE)

        // 스크롤 적용
        canvas.save()
        canvas.translate(0f, -scrollY)

        // 문서 렌더링
        val document = viewModel.document.value
        val cursorPosition = viewModel.cursorPosition.value

        renderingEngine.renderDocument(canvas, document, cursorPosition)

        canvas.restore()
    }

    /**
     * onTouchEvent - 터치 이벤트 처리
     */
    override fun onTouchEvent(event: MotionEvent): Boolean {
        // 제스처 감지기 사용 (간소화)
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                // 스크롤 중단
                scroller.forceFinished(true)

                // 탭 위치 저장
                lastTouchY = event.y
                return true
            }

            MotionEvent.ACTION_UP -> {
                // 탭 이벤트 처리 (커서 이동)
                handleTap(event.x, event.y + scrollY)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                // MVP: 간단한 스크롤만
                // Phase 2: 제스처 감지기로 개선
                if (event.pointerCount == 1) {
                    handleScroll(event.y - lastTouchY)
                    lastTouchY = event.y
                }
                return true
            }
        }

        return super.onTouchEvent(event)
    }

    private var lastTouchY: Float = 0f

    /**
     * 탭 이벤트 처리
     */
    private fun handleTap(screenX: Float, screenY: Float) {
        // ViewModel에 터치 위치 전달 (커서 이동)
        viewModel.setCursorByScreenTouch(screenX, screenY)
    }

    /**
     * 스크롤 처리
     */
    private fun handleScroll(deltaY: Float) {
        // 스크롤 위치 업데이트
        scrollY -= deltaY
        scrollY = scrollY.coerceIn(0f, getMaxScrollY())

        // 뷰포트 업데이트
        updateViewport()

        // 재렌더링
        invalidate()
    }

    /**
     * 최대 스크롤 Y 계산
     */
    private fun getMaxScrollY(): Float {
        // MVP: 단순 추정
        // Phase 2: LayoutEngine에서 문서 전체 높이 조회
        return 10000f  // 임시 값
    }

    /**
     * 뷰포트 업데이트
     */
    private fun updateViewport() {
        viewport.set(
            0,
            scrollY.toInt(),
            width,
            scrollY.toInt() + height
        )
        renderingEngine.updateViewport(viewport)
    }

    /**
     * onSizeChanged - 화면 크기 변경
     */
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateViewport()
    }

    /**
     * View 생명주기 - attached
     */
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // 초기 뷰포트 설정
        updateViewport()
    }

    /**
     * View 생명주기 - detached
     */
    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        // 리소스 정리 (필요 시)
    }
}
```

---

### 3.3 ToolbarPanel

#### 3.3.1 책임

**핵심 책임**: 우측 도구 패널 관리 (탭 전환 및 도구 표시)

**왜 필요한가?**
- HTML 프리뷰의 우측 패널 구조 구현
- 탭별 도구 UI 전환
- HOME 탭 도구 이벤트 처리

#### 3.3.2 구현

```kotlin
/**
 * 우측 도구 패널 (MVP Phase 1: HOME 탭만)
 *
 * 책임:
 * - 탭 UI 관리 (HOME, INSERT, LAYOUT)
 * - 탭 전환 처리
 * - 현재 탭에 따른 도구 UI 표시
 *
 * MVP 간소화:
 * - HOME 탭만 구현
 * - INSERT, LAYOUT 탭은 Phase 2
 *
 * Phase 2 확장:
 * - INSERT 탭 (손글씨, 도형 도구)
 * - LAYOUT 탭 (페이지 설정)
 */
class ToolbarPanel(
    private val panelView: ViewGroup,
    private val viewModel: EditorViewModel
) {

    // 탭 버튼
    private lateinit var btnHomeTab: Button
    private lateinit var btnInsertTab: Button
    private lateinit var btnLayoutTab: Button

    // 탭 컨텐츠
    private lateinit var homeTabView: HomeTabView
    private lateinit var insertTabContent: ViewGroup  // Phase 2
    private lateinit var layoutTabContent: ViewGroup  // Phase 2

    // 현재 활성 탭
    private var currentTab: ToolbarTab = ToolbarTab.HOME

    /**
     * 탭 설정
     */
    fun setupTabs() {
        // 탭 버튼 찾기
        btnHomeTab = panelView.findViewById(R.id.btn_tab_home)
        btnInsertTab = panelView.findViewById(R.id.btn_tab_insert)
        btnLayoutTab = panelView.findViewById(R.id.btn_tab_layout)

        // 탭 컨텐츠 찾기
        val homeTabContentView = panelView.findViewById<ViewGroup>(R.id.tab_content_home)
        homeTabView = HomeTabView(homeTabContentView, viewModel)
        homeTabView.setup()

        insertTabContent = panelView.findViewById(R.id.tab_content_insert)
        layoutTabContent = panelView.findViewById(R.id.tab_content_layout)

        // 탭 버튼 리스너 설정
        btnHomeTab.setOnClickListener { switchTab(ToolbarTab.HOME) }
        btnInsertTab.setOnClickListener { switchTab(ToolbarTab.INSERT) }
        btnLayoutTab.setOnClickListener { switchTab(ToolbarTab.LAYOUT) }

        // MVP: INSERT, LAYOUT 탭 비활성화
        btnInsertTab.isEnabled = false
        btnLayoutTab.isEnabled = false

        // 초기 탭 설정 (HOME)
        switchTab(ToolbarTab.HOME)
    }

    /**
     * 탭 전환
     */
    fun switchTab(tab: ToolbarTab) {
        // 현재 탭이 이미 선택되어 있으면 무시
        if (currentTab == tab) return

        // 모든 탭 버튼 비활성화
        btnHomeTab.isSelected = false
        btnInsertTab.isSelected = false
        btnLayoutTab.isSelected = false

        // 모든 탭 컨텐츠 숨김
        hideTab(ToolbarTab.HOME)
        hideTab(ToolbarTab.INSERT)
        hideTab(ToolbarTab.LAYOUT)

        // 선택된 탭 활성화
        currentTab = tab
        when (tab) {
            ToolbarTab.HOME -> {
                btnHomeTab.isSelected = true
                showTab(ToolbarTab.HOME)
            }
            ToolbarTab.INSERT -> {
                btnInsertTab.isSelected = true
                showTab(ToolbarTab.INSERT)
            }
            ToolbarTab.LAYOUT -> {
                btnLayoutTab.isSelected = true
                showTab(ToolbarTab.LAYOUT)
            }
        }
    }

    /**
     * 탭 컨텐츠 표시
     */
    fun showTab(tab: ToolbarTab) {
        when (tab) {
            ToolbarTab.HOME -> homeTabView.view.visibility = View.VISIBLE
            ToolbarTab.INSERT -> insertTabContent.visibility = View.VISIBLE
            ToolbarTab.LAYOUT -> layoutTabContent.visibility = View.VISIBLE
        }
    }

    /**
     * 탭 컨텐츠 숨김
     */
    fun hideTab(tab: ToolbarTab) {
        when (tab) {
            ToolbarTab.HOME -> homeTabView.view.visibility = View.GONE
            ToolbarTab.INSERT -> insertTabContent.visibility = View.GONE
            ToolbarTab.LAYOUT -> layoutTabContent.visibility = View.GONE
        }
    }

    /**
     * 서식 상태 업데이트 (HomeTabView에 위임)
     */
    fun updateFormatState(format: SimpleTextFormat) {
        homeTabView.updateFormatState(format)
    }

    /**
     * 정렬 상태 업데이트 (HomeTabView에 위임)
     */
    fun updateAlignmentState(alignment: TextAlignment) {
        homeTabView.updateAlignmentState(alignment)
    }
}

/**
 * 툴바 탭 열거형
 */
enum class ToolbarTab {
    HOME,    // 글꼴 및 단락
    INSERT,  // 삽입 (Phase 2)
    LAYOUT   // 레이아웃 (Phase 2)
}
```

---

### 3.4 HomeTabView

#### 3.4.1 책임

**핵심 책임**: HOME 탭 도구 UI 관리 및 이벤트 처리

**왜 필요한가?**
- HOME 탭의 텍스트 서식 도구 UI 제공
- 사용자 클릭을 ViewModel로 전달
- 현재 서식 상태 표시 (버튼 하이라이트)

#### 3.4.2 구현

```kotlin
/**
 * HOME 탭 뷰 (MVP Phase 1)
 *
 * 책임:
 * - HOME 탭 도구 UI 관리
 * - 도구 클릭 이벤트 처리
 * - 현재 서식 상태 표시
 *
 * MVP Phase 1 구현:
 * - 스타일: Bold, Italic, Underline (토글 버튼)
 * - 폰트 패밀리: Sans Serif, Serif, Monospace (스피너)
 * - 폰트 크기: Small, Normal, Large (스피너)
 * - 정렬: LEFT, CENTER, RIGHT (버튼)
 * - 문서: 저장, 불러오기 (SAF 기반)
 *
 * Phase 2 확장:
 * - 색상, 글머리 기호, 줄 간격
 */
class HomeTabView(
    private val tabContentView: ViewGroup,
    private val viewModel: EditorViewModel
) {

    // 스타일 버튼
    private lateinit var btnBold: Button
    private lateinit var btnItalic: Button
    private lateinit var btnUnderline: Button

    // 폰트 패밀리 스피너
    private lateinit var spinnerFontFamily: Spinner

    // 폰트 크기 스피너
    private lateinit var spinnerFontSize: Spinner

    // 정렬 버튼
    private lateinit var btnAlignLeft: Button
    private lateinit var btnAlignCenter: Button
    private lateinit var btnAlignRight: Button

    // 문서 버튼
    private lateinit var btnSave: Button
    private lateinit var btnLoad: Button

    // 현재 선택된 폰트 패밀리 인덱스
    private var currentFontFamilyIndex: Int = 0 // SANS_SERIF (기본값)

    // 현재 선택된 폰트 크기 인덱스
    private var currentFontSizeIndex: Int = 1 // Normal (기본값)

    /**
     * 설정
     *
     * UI 요소를 찾고 이벤트 리스너를 설정합니다.
     */
    fun setup() {
        // UI 요소 찾기
        btnBold = tabContentView.findViewById(R.id.btn_bold)
        btnItalic = tabContentView.findViewById(R.id.btn_italic)
        btnUnderline = tabContentView.findViewById(R.id.btn_underline)
        spinnerFontFamily = tabContentView.findViewById(R.id.spinner_font_family)
        spinnerFontSize = tabContentView.findViewById(R.id.spinner_font_size)
        btnAlignLeft = tabContentView.findViewById(R.id.btn_align_left)
        btnAlignCenter = tabContentView.findViewById(R.id.btn_align_center)
        btnAlignRight = tabContentView.findViewById(R.id.btn_align_right)
        btnSave = tabContentView.findViewById(R.id.btn_save)
        btnLoad = tabContentView.findViewById(R.id.btn_load)

        // 이벤트 리스너 설정
        setupStyleButtons()
        setupFontFamilySpinner()
        setupFontSizeSpinner()
        setupAlignmentButtons()
        setupDocumentButtons()
    }

    /**
     * 스타일 버튼 설정
     */
    private fun setupStyleButtons() {
        btnBold.setOnClickListener { onBoldClicked() }
        btnItalic.setOnClickListener { onItalicClicked() }
        btnUnderline.setOnClickListener { onUnderlineClicked() }
    }

    /**
     * 폰트 패밀리 스피너 설정
     */
    private fun setupFontFamilySpinner() {
        spinnerFontFamily.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (position != currentFontFamilyIndex) {
                    currentFontFamilyIndex = position
                    onFontFamilyChanged(position)
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {
                // 아무것도 하지 않음
            }
        }
    }

    /**
     * 폰트 크기 스피너 설정
     */
    private fun setupFontSizeSpinner() {
        spinnerFontSize.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (position != currentFontSizeIndex) {
                    currentFontSizeIndex = position
                    onFontSizeChanged(position)
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {
                // 아무것도 하지 않음
            }
        }
    }

    /**
     * 정렬 버튼 설정
     */
    private fun setupAlignmentButtons() {
        btnAlignLeft.setOnClickListener { onAlignmentChanged(TextAlignment.LEFT) }
        btnAlignCenter.setOnClickListener { onAlignmentChanged(TextAlignment.CENTER) }
        btnAlignRight.setOnClickListener { onAlignmentChanged(TextAlignment.RIGHT) }
    }

    /**
     * 문서 버튼 설정 (저장/불러오기)
     */
    private fun setupDocumentButtons() {
        btnSave.setOnClickListener { onSaveClicked() }
        btnLoad.setOnClickListener { onLoadClicked() }
    }

    /**
     * Bold 버튼 클릭 이벤트
     */
    private fun onBoldClicked() {
        viewModel.toggleBold()
    }

    /**
     * Italic 버튼 클릭 이벤트
     */
    private fun onItalicClicked() {
        viewModel.toggleItalic()
    }

    /**
     * Underline 버튼 클릭 이벤트
     */
    private fun onUnderlineClicked() {
        viewModel.toggleUnderline()
    }

    /**
     * 폰트 패밀리 변경 이벤트
     *
     * @param familyIndex 폰트 패밀리 인덱스 (0: Sans Serif, 1: Serif, 2: Monospace)
     */
    private fun onFontFamilyChanged(familyIndex: Int) {
        val fontFamily = when (familyIndex) {
            0 -> FontFamily.SANS_SERIF
            1 -> FontFamily.SERIF
            2 -> FontFamily.MONOSPACE
            else -> FontFamily.SANS_SERIF
        }
        viewModel.setFontFamily(fontFamily)
    }

    /**
     * 폰트 크기 변경 이벤트
     *
     * @param sizeIndex 폰트 크기 인덱스 (0: Small, 1: Normal, 2: Large)
     */
    private fun onFontSizeChanged(sizeIndex: Int) {
        val fontSize = when (sizeIndex) {
            0 -> FontSize.SMALL
            1 -> FontSize.NORMAL
            2 -> FontSize.LARGE
            else -> FontSize.NORMAL
        }
        viewModel.setFontSize(fontSize)
    }

    /**
     * 정렬 변경 이벤트
     *
     * @param alignment 새로운 정렬
     */
    private fun onAlignmentChanged(alignment: TextAlignment) {
        viewModel.applyAlignment(alignment)
    }

    /**
     * 저장 버튼 클릭 이벤트
     *
     * EditorActivity의 saveDocument()를 호출하여 SAF를 통해 저장합니다.
     */
    private fun onSaveClicked() {
        Log.d("HomeTabView", "Save button clicked")

        // MainActivity의 saveDocument() 호출
        val activity = tabContentView.context as? com.starpiece.docunote.presentation.ui.EditorActivity
        activity?.saveDocument() ?: Log.e("HomeTabView", "Activity is not EditorActivity")
    }

    /**
     * 불러오기 버튼 클릭 이벤트
     *
     * EditorActivity의 loadDocument()를 호출하여 SAF를 통해 불러옵니다.
     */
    private fun onLoadClicked() {
        Log.d("HomeTabView", "Load button clicked")

        // MainActivity의 loadDocument() 호출
        val activity = tabContentView.context as? com.starpiece.docunote.presentation.ui.EditorActivity
        activity?.loadDocument() ?: Log.e("HomeTabView", "Activity is not EditorActivity")
    }

    /**
     * 서식 상태 업데이트
     *
     * ViewModel의 서식 상태가 변경될 때 호출됩니다.
     * 버튼 상태를 업데이트합니다.
     *
     * @param format 현재 서식 상태
     */
    fun updateFormatState(format: SimpleTextFormat) {
        // Bold 버튼 상태
        if (format.isBold) {
            btnBold.setBackgroundColor(tabContentView.context.getColor(R.color.accent_blue_light))
            btnBold.setTextColor(tabContentView.context.getColor(R.color.accent_blue))
        } else {
            btnBold.setBackgroundColor(tabContentView.context.getColor(android.R.color.transparent))
            btnBold.setTextColor(tabContentView.context.getColor(R.color.text_primary))
        }

        // Italic 버튼 상태
        if (format.isItalic) {
            btnItalic.setBackgroundColor(tabContentView.context.getColor(R.color.accent_blue_light))
            btnItalic.setTextColor(tabContentView.context.getColor(R.color.accent_blue))
        } else {
            btnItalic.setBackgroundColor(tabContentView.context.getColor(android.R.color.transparent))
            btnItalic.setTextColor(tabContentView.context.getColor(R.color.text_primary))
        }

        // Underline 버튼 상태
        if (format.isUnderline) {
            btnUnderline.setBackgroundColor(tabContentView.context.getColor(R.color.accent_blue_light))
            btnUnderline.setTextColor(tabContentView.context.getColor(R.color.accent_blue))
        } else {
            btnUnderline.setBackgroundColor(tabContentView.context.getColor(android.R.color.transparent))
            btnUnderline.setTextColor(tabContentView.context.getColor(R.color.text_primary))
        }

        // 폰트 패밀리 스피너 상태
        val fontFamilyIndex = when (format.fontFamily) {
            FontFamily.SANS_SERIF -> 0
            FontFamily.SERIF -> 1
            FontFamily.MONOSPACE -> 2
        }
        if (spinnerFontFamily.selectedItemPosition != fontFamilyIndex) {
            spinnerFontFamily.setSelection(fontFamilyIndex)
            currentFontFamilyIndex = fontFamilyIndex
        }

        // 폰트 크기 스피너 상태
        val fontSizeIndex = when (format.fontSize) {
            FontSize.SMALL -> 0
            FontSize.NORMAL -> 1
            FontSize.LARGE -> 2
        }
        if (spinnerFontSize.selectedItemPosition != fontSizeIndex) {
            spinnerFontSize.setSelection(fontSizeIndex)
            currentFontSizeIndex = fontSizeIndex
        }
    }

    /**
     * 정렬 상태 업데이트
     *
     * ViewModel의 정렬 상태가 변경될 때 호출됩니다.
     * 정렬 버튼 상태를 업데이트합니다.
     *
     * @param alignment 현재 정렬 상태
     */
    fun updateAlignmentState(alignment: TextAlignment) {
        // 모든 정렬 버튼 초기화
        val normalColor = tabContentView.context.getColor(android.R.color.transparent)
        val normalTextColor = tabContentView.context.getColor(R.color.text_primary)
        val activeColor = tabContentView.context.getColor(R.color.accent_blue_light)
        val activeTextColor = tabContentView.context.getColor(R.color.accent_blue)

        btnAlignLeft.setBackgroundColor(normalColor)
        btnAlignLeft.setTextColor(normalTextColor)
        btnAlignCenter.setBackgroundColor(normalColor)
        btnAlignCenter.setTextColor(normalTextColor)
        btnAlignRight.setBackgroundColor(normalColor)
        btnAlignRight.setTextColor(normalTextColor)

        // 현재 정렬 버튼 강조
        when (alignment) {
            TextAlignment.LEFT -> {
                btnAlignLeft.setBackgroundColor(activeColor)
                btnAlignLeft.setTextColor(activeTextColor)
            }
            TextAlignment.CENTER -> {
                btnAlignCenter.setBackgroundColor(activeColor)
                btnAlignCenter.setTextColor(activeTextColor)
            }
            TextAlignment.RIGHT -> {
                btnAlignRight.setBackgroundColor(activeColor)
                btnAlignRight.setTextColor(activeTextColor)
            }
            else -> {
                // JUSTIFY는 MVP Phase 1에서 지원하지 않음
                btnAlignLeft.setBackgroundColor(activeColor)
                btnAlignLeft.setTextColor(activeTextColor)
            }
        }
    }
}
```

---

### 3.5 EditorViewModel

#### 3.5.1 책임

**핵심 책임**: UI 상태 관리 및 비즈니스 로직 조율

**왜 필요한가?**
- UI와 비즈니스 로직 분리
- 반응형 상태 관리 (StateFlow)
- 생명주기 독립적인 데이터 관리

#### 3.5.2 구현

```kotlin
/**
 * 편집기 ViewModel (MVP Phase 1)
 *
 * 책임:
 * - 문서 상태 관리
 * - UI 이벤트를 비즈니스 로직으로 변환
 * - 반응형 상태 제공 (StateFlow)
 *
 * MVP 간소화:
 * - 기본 텍스트 편집만
 * - 단순 상태 관리
 * - 파일 I/O 미구현 (Phase 2)
 *
 * Phase 2 확장:
 * - 손글씨 입력
 * - Undo/Redo
 * - 파일 I/O
 */
class EditorViewModel(
    private val initialDocument: Document,
    private val textEditorEngine: TextEditorEngine,
    private val renderingEngine: RenderingEngine,
    private val layoutEngine: LayoutEngine,
    private val positionCalculator: PositionCalculator
) : ViewModel() {

    // Document 상태
    private val _document = MutableStateFlow(initialDocument)
    val document: StateFlow<Document> = _document.asStateFlow()

    // 커서 위치 상태
    private val _cursorPosition = MutableStateFlow<DocumentPosition?>(null)
    val cursorPosition: StateFlow<DocumentPosition?> = _cursorPosition.asStateFlow()

    // 현재 서식 상태
    private val _currentFormat = MutableStateFlow(SimpleTextFormat())
    val currentFormat: StateFlow<SimpleTextFormat> = _currentFormat.asStateFlow()

    // 현재 정렬 상태
    private val _currentAlignment = MutableStateFlow(TextAlignment.LEFT)
    val currentAlignment: StateFlow<TextAlignment> = _currentAlignment.asStateFlow()

    // 렌더링 트리거 (SharedFlow: 일회성 이벤트)
    private val _renderTrigger = MutableSharedFlow<Unit>()
    val renderTrigger: SharedFlow<Unit> = _renderTrigger.asSharedFlow()

    init {
        // 초기 레이아웃 계산
        layoutEngine.calculateLayout(initialDocument)

        // 초기 커서 위치 설정 (문서 시작)
        val firstSection = initialDocument.sections.firstOrNull()
        val firstParagraph = firstSection?.paragraphs?.firstOrNull()
        if (firstSection != null && firstParagraph != null) {
            _cursorPosition.value = DocumentPosition(
                section = firstSection,
                paragraph = firstParagraph,
                run = firstParagraph.runs.firstOrNull(),
                offset = 0
            )
        }
    }

    /**
     * 새 빈 문서 생성
     */
    fun createNewDocument() {
        // MVP: 빈 문서 생성
        val newDocument = Document()
        val section = Section()
        val paragraph = Paragraph()
        val run = Run(text = "", format = TextFormat())

        paragraph.addElement(run)
        section.addParagraph(paragraph)
        newDocument.addSection(section)

        _document.value = newDocument
        layoutEngine.calculateLayout(newDocument)

        // 커서 위치 초기화
        _cursorPosition.value = DocumentPosition(
            section = section,
            paragraph = paragraph,
            run = run,
            offset = 0
        )

        triggerRender()
    }

    /**
     * 텍스트 입력
     */
    fun insertText(text: String) {
        viewModelScope.launch {
            textEditorEngine.insertText(text)
            updateCursorPosition()
            triggerRender()
        }
    }

    /**
     * 텍스트 삭제
     */
    fun deleteText(direction: DeleteDirection = DeleteDirection.BACKWARD) {
        viewModelScope.launch {
            textEditorEngine.deleteText(direction)
            updateCursorPosition()
            triggerRender()
        }
    }

    /**
     * 커서 이동
     */
    fun moveCursor(direction: CursorDirection) {
        viewModelScope.launch {
            textEditorEngine.moveCursor(direction)
            updateCursorPosition()
            triggerRender()
        }
    }

    /**
     * 화면 터치로 커서 위치 설정
     */
    fun setCursorByScreenTouch(screenX: Float, screenY: Float) {
        viewModelScope.launch {
            val position = positionCalculator.hitTest(screenX, screenY)
            textEditorEngine.setCursorPosition(position)
            updateCursorPosition()
            triggerRender()
        }
    }

    /**
     * 서식 적용
     */
    fun applyFormat(format: SimpleTextFormat) {
        viewModelScope.launch {
            textEditorEngine.applyFormat(format)
            _currentFormat.value = format
            // MVP: 다음 입력에만 적용되므로 렌더링 불필요
        }
    }

    /**
     * 정렬 변경
     */
    fun applyAlignment(alignment: TextAlignment) {
        viewModelScope.launch {
            textEditorEngine.applyAlignment(alignment)
            _currentAlignment.value = alignment
            triggerRender()
        }
    }

    /**
     * 키 이벤트 처리
     */
    fun handleKeyEvent(keyCode: Int): Boolean {
        return textEditorEngine.handleKeyEvent(keyCode).also { handled ->
            if (handled) {
                viewModelScope.launch {
                    updateCursorPosition()
                    triggerRender()
                }
            }
        }
    }

    /**
     * 문서 로드 (Phase 2)
     */
    fun loadDocument(path: String) {
        // Phase 2: DocumentManagementModule 사용
        // val document = documentManager.load(path)
        // _document.value = document
    }

    /**
     * 문서 저장 (Phase 2)
     */
    fun saveDocument(path: String) {
        // Phase 2: DocumentManagementModule 사용
        // documentManager.save(_document.value, path)
    }

    /**
     * 커서 위치 업데이트
     */
    private fun updateCursorPosition() {
        val position = textEditorEngine.getCursorPosition()
        _cursorPosition.value = position
    }

    /**
     * 렌더링 트리거
     */
    private suspend fun triggerRender() {
        _renderTrigger.emit(Unit)
    }

    /**
     * RenderingEngine 접근자 (MainEditorView용)
     */
    fun getRenderingEngine(): RenderingEngine = renderingEngine
}
```

---

### 3.6 PageThumbnailView (Phase 2 준비)

#### 3.6.1 책임

**핵심 책임**: 좌측 페이지 썸네일 목록 표시 및 페이지 네비게이션

**왜 필요한가?**
- 페이지 간 빠른 이동
- 문서 전체 구조 파악
- 페이지 추가/삭제 시각화

#### 3.6.2 구현 (Phase 2)

```kotlin
/**
 * 페이지 썸네일 뷰 (Phase 2)
 *
 * 책임:
 * - 페이지 썸네일 목록 표시
 * - 페이지 선택 및 네비게이션
 * - 썸네일 이미지 생성 및 캐싱
 *
 * MVP Phase 1: 기본 구조만 준비
 */
class PageThumbnailView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : RecyclerView(context, attrs, defStyleAttr) {

    lateinit var viewModel: EditorViewModel

    /**
     * 페이지 설정 (Phase 2 구현)
     */
    fun setPages(pages: List<Section>) {
        // Phase 2: RecyclerView Adapter 구현
    }

    /**
     * 페이지 선택 (Phase 2 구현)
     */
    fun selectPage(pageIndex: Int) {
        // Phase 2: 선택된 페이지로 스크롤 이동
    }

    /**
     * 썸네일 업데이트 (Phase 2 구현)
     */
    fun updateThumbnail(pageIndex: Int, thumbnail: Bitmap) {
        // Phase 2: 썸네일 이미지 캐싱 및 표시
    }
}
```

---

### 3.7 EditorToolbar (Phase 2 준비)

#### 3.7.1 책임

**핵심 책임**: 중앙 상단 편집 툴바 관리 (편집 모드, Undo/Redo, 줌)

**왜 필요한가?**
- 편집 모드 전환 (선택, 텍스트, 펜, 지우개)
- Undo/Redo 버튼
- 줌 제어

#### 3.7.2 구현 (Phase 2)

```kotlin
/**
 * 편집 툴바 (Phase 2)
 *
 * 책임:
 * - 편집 모드 전환 버튼
 * - Undo/Redo 버튼
 * - 줌 제어 버튼
 *
 * MVP Phase 1: 기본 구조만 준비
 */
class EditorToolbar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    lateinit var viewModel: EditorViewModel

    private lateinit var btnUndo: Button
    private lateinit var btnRedo: Button
    private lateinit var btnSelect: Button
    private lateinit var btnText: Button
    private lateinit var btnPen: Button
    private lateinit var btnEraser: Button
    private lateinit var btnZoomIn: Button
    private lateinit var btnZoomOut: Button
    private lateinit var btnZoom100: Button

    /**
     * 설정 (Phase 2 구현)
     */
    fun setup() {
        // Phase 2: 버튼 초기화 및 리스너 설정
    }

    /**
     * 편집 모드 업데이트 (Phase 2 구현)
     */
    fun updateMode(mode: EditMode) {
        // Phase 2: 선택된 모드 버튼 하이라이트
    }
}

/**
 * 편집 모드 (Phase 2)
 */
enum class EditMode {
    SELECT,   // 선택 도구
    TEXT,     // 텍스트 입력
    PEN,      // 펜
    ERASER    // 지우개
}
```

---

### 3.8 StatusBar (Phase 2 준비)

#### 3.8.1 책임

**핵심 책임**: 하단 상태바 정보 표시 (페이지 번호, 줌 레벨, 단어 수)

**왜 필요한가?**
- 현재 페이지 정보
- 줌 레벨 표시
- 문서 통계

#### 3.8.2 구현 (Phase 2)

```kotlin
/**
 * 상태바 (Phase 2)
 *
 * 책임:
 * - 페이지 정보 표시
 * - 줌 레벨 표시
 * - 단어 수 표시
 *
 * MVP Phase 1: 기본 구조만 준비
 */
class StatusBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    lateinit var viewModel: EditorViewModel

    private lateinit var txtPageInfo: TextView
    private lateinit var txtZoomLevel: TextView
    private lateinit var txtWordCount: TextView

    /**
     * 설정 (Phase 2 구현)
     */
    fun setup() {
        // Phase 2: TextView 초기화
    }

    /**
     * 페이지 정보 업데이트 (Phase 2 구현)
     */
    fun updatePageInfo(currentPage: Int, totalPages: Int) {
        // Phase 2: "Page X of Y" 표시
    }

    /**
     * 줌 레벨 업데이트 (Phase 2 구현)
     */
    fun updateZoomLevel(zoomPercent: Float) {
        // Phase 2: "100%" 표시
    }

    /**
     * 단어 수 업데이트 (Phase 2 구현)
     */
    fun updateWordCount(count: Int) {
        // Phase 2: "1,234 words" 표시
    }
}
```

---

## 4. UI 레이아웃

### 4.1 화면 구성 (MVP Phase 1 - HTML 프리뷰 기반)

```
┌────────┬─────────────────────────────┬───────────┐
│ Page   │   Editor Toolbar            │           │
│ Thumb  │   [Phase 2]                 │  Toolbar  │
├────────┼─────────────────────────────┤  Panel    │
│        │                             │  (Tabs)   │
│        │   Canvas Page               │           │
│ Phase  │   (MainEditorView)          │  HOME/    │
│   2    │                             │  INSERT/  │
│        │                             │  LAYOUT   │
│        │                             │           │
├────────┼─────────────────────────────┤           │
│        │   Status Bar [Phase 2]      │           │
└────────┴─────────────────────────────┴───────────┘
```

**레이아웃 특징**:
- **좌측 (120dp)**: PageThumbnailView (Phase 2, MVP에서는 gone)
- **중앙 (flex)**: EditorArea (EditorToolbar + MainEditorView + StatusBar)
- **우측 (320dp)**: ToolbarPanel (탭 구조, HOME 탭만 활성)

### 4.2 레이아웃 XML

#### activity_editor.xml (3단 레이아웃)

```xml
<?xml version="1.0" encoding="utf-8"?>
<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
    android:layout_width="match_parent"
    android:layout_height="match_parent"
    android:orientation="horizontal">

    <!-- 좌측: 페이지 썸네일 (Phase 2) -->
    <com.docunote.ui.PageThumbnailView
        android:id="@+id/page_thumbnail_view"
        android:layout_width="120dp"
        android:layout_height="match_parent"
        android:background="@color/thumbnail_panel_background"
        android:visibility="gone"/>

    <!-- 중앙: 편집 영역 -->
    <LinearLayout
        android:id="@+id/editor_area"
        android:layout_width="0dp"
        android:layout_height="match_parent"
        android:layout_weight="1"
        android:orientation="vertical"
        android:background="@color/editor_background">

        <!-- 상단: 편집 툴바 (Phase 2) -->
        <com.docunote.ui.EditorToolbar
            android:id="@+id/editor_toolbar"
            android:layout_width="match_parent"
            android:layout_height="48dp"
            android:background="@color/toolbar_background"
            android:elevation="2dp"
            android:visibility="gone"/>

        <!-- 중앙: 메인 편집 뷰 -->
        <com.docunote.ui.MainEditorView
            android:id="@+id/main_editor_view"
            android:layout_width="match_parent"
            android:layout_height="0dp"
            android:layout_weight="1"/>

        <!-- 하단: 상태바 (Phase 2) -->
        <com.docunote.ui.StatusBar
            android:id="@+id/status_bar"
            android:layout_width="match_parent"
            android:layout_height="24dp"
            android:background="@color/status_bar_background"
            android:visibility="gone"/>
    </LinearLayout>

    <!-- 우측: 도구 패널 -->
    <LinearLayout
        android:id="@+id/toolbar_panel"
        android:layout_width="320dp"
        android:layout_height="match_parent"
        android:orientation="vertical"
        android:background="@color/toolbar_panel_background"
        android:elevation="4dp">

        <!-- 탭 네비게이션 -->
        <LinearLayout
            android:id="@+id/tab_navigation"
            android:layout_width="match_parent"
            android:layout_height="48dp"
            android:orientation="horizontal"
            android:background="@color/tab_navigation_background">

            <Button
                android:id="@+id/btn_tab_home"
                android:layout_width="0dp"
                android:layout_height="match_parent"
                android:layout_weight="1"
                android:text="글꼴 및 단락"
                android:textSize="13sp"
                style="@style/TabButton"/>

            <Button
                android:id="@+id/btn_tab_insert"
                android:layout_width="0dp"
                android:layout_height="match_parent"
                android:layout_weight="1"
                android:text="삽입"
                android:textSize="13sp"
                android:enabled="false"
                style="@style/TabButton"/>

            <Button
                android:id="@+id/btn_tab_layout"
                android:layout_width="0dp"
                android:layout_height="match_parent"
                android:layout_weight="1"
                android:text="레이아웃"
                android:textSize="13sp"
                android:enabled="false"
                style="@style/TabButton"/>
        </LinearLayout>

        <!-- HOME 탭 컨텐츠 -->
        <include
            android:id="@+id/tab_content_home"
            layout="@layout/tab_home"
            android:layout_width="match_parent"
            android:layout_height="0dp"
            android:layout_weight="1"/>

        <!-- INSERT 탭 컨텐츠 (Phase 2) -->
        <LinearLayout
            android:id="@+id/tab_content_insert"
            android:layout_width="match_parent"
            android:layout_height="0dp"
            android:layout_weight="1"
            android:orientation="vertical"
            android:visibility="gone"/>

        <!-- LAYOUT 탭 컨텐츠 (Phase 2) -->
        <LinearLayout
            android:id="@+id/tab_content_layout"
            android:layout_width="match_parent"
            android:layout_height="0dp"
            android:layout_weight="1"
            android:orientation="vertical"
            android:visibility="gone"/>
    </LinearLayout>
</LinearLayout>
```

#### tab_home.xml (HOME 탭 도구)

```xml
<?xml version="1.0" encoding="utf-8"?>
<ScrollView xmlns:android="http://schemas.android.com/apk/res/android"
    android:layout_width="match_parent"
    android:layout_height="match_parent"
    android:padding="16dp">

    <LinearLayout
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:orientation="vertical">

        <!-- 폰트 섹션 -->
        <TextView
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:text="폰트"
            android:textSize="12sp"
            android:textStyle="bold"
            android:textColor="@color/section_title"
            android:layout_marginBottom="12dp"/>

        <!-- 폰트 크기 -->
        <TextView
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:text="폰트 크기"
            android:textSize="12sp"
            android:textColor="@color/property_label"
            android:layout_marginBottom="6dp"/>

        <Spinner
            android:id="@+id/spinner_font_size"
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:layout_marginBottom="24dp"/>

        <!-- 스타일 섹션 -->
        <TextView
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:text="스타일"
            android:textSize="12sp"
            android:textStyle="bold"
            android:textColor="@color/section_title"
            android:layout_marginBottom="12dp"/>

        <GridLayout
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:columnCount="3"
            android:rowCount="1"
            android:layout_marginBottom="24dp">

            <!-- Bold 버튼 -->
            <Button
                android:id="@+id/btn_bold"
                android:layout_width="0dp"
                android:layout_height="80dp"
                android:layout_columnWeight="1"
                android:layout_margin="4dp"
                android:text="B"
                android:textSize="24sp"
                android:textStyle="bold"
                style="@style/ToolButton"/>

            <!-- Italic 버튼 -->
            <Button
                android:id="@+id/btn_italic"
                android:layout_width="0dp"
                android:layout_height="80dp"
                android:layout_columnWeight="1"
                android:layout_margin="4dp"
                android:text="I"
                android:textSize="24sp"
                android:textStyle="italic"
                style="@style/ToolButton"/>
        </GridLayout>

        <!-- 정렬 섹션 -->
        <TextView
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:text="정렬"
            android:textSize="12sp"
            android:textStyle="bold"
            android:textColor="@color/section_title"
            android:layout_marginBottom="12dp"/>

        <GridLayout
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:columnCount="3"
            android:rowCount="1">

            <!-- Align Left -->
            <Button
                android:id="@+id/btn_align_left"
                android:layout_width="0dp"
                android:layout_height="80dp"
                android:layout_columnWeight="1"
                android:layout_margin="4dp"
                android:text="≡"
                android:textSize="24sp"
                style="@style/ToolButton"/>

            <!-- Align Center -->
            <Button
                android:id="@+id/btn_align_center"
                android:layout_width="0dp"
                android:layout_height="80dp"
                android:layout_columnWeight="1"
                android:layout_margin="4dp"
                android:text="≣"
                android:textSize="24sp"
                style="@style/ToolButton"/>

            <!-- Align Right -->
            <Button
                android:id="@+id/btn_align_right"
                android:layout_width="0dp"
                android:layout_height="80dp"
                android:layout_columnWeight="1"
                android:layout_margin="4dp"
                android:text="≡"
                android:textSize="24sp"
                style="@style/ToolButton"/>
        </GridLayout>
    </LinearLayout>
</ScrollView>
```

#### styles.xml (스타일 정의)

```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <!-- Tab Button Style -->
    <style name="TabButton">
        <item name="android:background">@drawable/tab_button_selector</item>
        <item name="android:textColor">@color/tab_button_text_selector</item>
        <item name="android:fontFamily">sans-serif-medium</item>
        <item name="android:gravity">center</item>
        <item name="android:paddingTop">12dp</item>
        <item name="android:paddingBottom">12dp</item>
    </style>

    <!-- Tool Button Style -->
    <style name="ToolButton">
        <item name="android:background">@drawable/tool_button_selector</item>
        <item name="android:textColor">@color/tool_button_text_selector</item>
        <item name="android:gravity">center</item>
    </style>
</resources>
```

#### colors.xml

```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <!-- Background Colors -->
    <color name="thumbnail_panel_background">#2c2c2c</color>
    <color name="editor_background">#e8e8e8</color>
    <color name="toolbar_background">#ffffff</color>
    <color name="toolbar_panel_background">#ffffff</color>
    <color name="tab_navigation_background">#fafafa</color>
    <color name="status_bar_background">#2c2c2c</color>

    <!-- Text Colors -->
    <color name="section_title">#666666</color>
    <color name="property_label">#555555</color>

    <!-- Button Colors -->
    <color name="tab_button_normal">#666666</color>
    <color name="tab_button_active">#2196F3</color>
    <color name="tool_button_normal">#333333</color>
    <color name="tool_button_active">#2196F3</color>
</resources>
```

---

## 5. 상호작용 다이어그램

### 5.1 터치 이벤트 → 커서 이동 시퀀스

```mermaid
sequenceDiagram
    participant User
    participant MEV as MainEditorView
    participant VM as EditorViewModel
    participant PC as PositionCalculator
    participant TE as TextEditorEngine
    participant RE as RenderingEngine

    User->>MEV: 화면 터치 (150px, 200px)
    MEV->>MEV: onTouchEvent(ACTION_UP)
    MEV->>VM: setCursorByScreenTouch(150, 200)
    activate VM

    VM->>PC: hitTest(150, 200)
    PC-->>VM: DocumentPosition(section1, paragraph1, run1, offset=0)

    VM->>TE: setCursorPosition(position)
    VM->>VM: updateCursorPosition()
    VM->>VM: _cursorPosition.value = position
    VM->>VM: triggerRender()
    VM->>VM: _renderTrigger.emit()

    deactivate VM
    VM-->>MEV: renderTrigger (Flow)
    MEV->>MEV: invalidate()
    MEV->>MEV: onDraw(canvas)
    MEV->>RE: renderDocument(canvas, document, cursorPosition)
```

### 5.2 툴바 클릭 → 서식 적용 시퀀스

```mermaid
sequenceDiagram
    participant User
    participant HTV as HomeTabView
    participant VM as EditorViewModel
    participant TE as TextEditorEngine

    User->>HTV: Bold 버튼 클릭
    HTV->>HTV: onBoldClicked()
    HTV->>VM: currentFormat (read)
    VM-->>HTV: SimpleTextFormat(isBold=false)

    HTV->>VM: applyFormat(SimpleTextFormat(isBold=true))
    activate VM

    VM->>TE: applyFormat(format)
    VM->>VM: _currentFormat.value = format

    deactivate VM
    VM-->>HTV: currentFormat (Flow)
    HTV->>HTV: updateFormatState(format)
    HTV->>HTV: btnBold.isSelected = true
```

### 5.3 키보드 입력 → 텍스트 렌더링 시퀀스

```mermaid
sequenceDiagram
    participant User
    participant MEV as MainEditorView
    participant VM as EditorViewModel
    participant TE as TextEditorEngine
    participant LE as LayoutEngine
    participant RE as RenderingEngine

    User->>MEV: 키보드 입력 "H"
    MEV->>VM: insertText("H")
    activate VM

    VM->>TE: insertText("H")
    TE->>TE: 현재 Run에 "H" 삽입
    TE->>LE: invalidate(paragraph)

    VM->>VM: updateCursorPosition()
    VM->>VM: triggerRender()
    VM->>VM: _renderTrigger.emit()

    deactivate VM
    VM-->>MEV: renderTrigger (Flow)
    MEV->>MEV: invalidate()
    MEV->>MEV: onDraw(canvas)
    MEV->>RE: renderDocument(canvas, document, cursorPosition)
```

---

## 6. MVVM 패턴 적용

### 6.1 MVVM 계층 구조

```
┌─────────────────────────────────────┐
│           View Layer                │
│  (EditorActivity, MainEditorView,   │
│   ToolbarPanel, HomeTabView)        │
└──────────────┬──────────────────────┘
               │
               │ StateFlow/SharedFlow
               │ (관찰)
               ↓
┌─────────────────────────────────────┐
│         ViewModel Layer             │
│  (EditorViewModel)                  │
└──────────────┬──────────────────────┘
               │
               │ 메서드 호출
               │
               ↓
┌─────────────────────────────────────┐
│         Model/Domain Layer          │
│  (TextEditorEngine, RenderingEngine,│
│   LayoutEngine, Document)           │
└─────────────────────────────────────┘
```

### 6.2 데이터 흐름

**ViewModel → View (상태 전파)**:
```kotlin
// ViewModel
private val _cursorPosition = MutableStateFlow<DocumentPosition?>(null)
val cursorPosition: StateFlow<DocumentPosition?> = _cursorPosition.asStateFlow()

// View (Activity)
lifecycleScope.launch {
    viewModel.cursorPosition.collect { position ->
        mainEditorView.invalidate()  // UI 업데이트
    }
}
```

**View → ViewModel (이벤트 전달)**:
```kotlin
// View (MainEditorView)
private fun handleTap(screenX: Float, screenY: Float) {
    viewModel.setCursorByScreenTouch(screenX, screenY)
}

// ViewModel
fun setCursorByScreenTouch(screenX: Float, screenY: Float) {
    viewModelScope.launch {
        val position = positionCalculator.hitTest(screenX, screenY)
        textEditorEngine.setCursorPosition(position)
        updateCursorPosition()
        triggerRender()
    }
}
```

### 6.3 생명주기 관리

**ViewModel의 장점**:
- Activity/View 생명주기와 독립적
- Configuration 변경 (화면 회전 등)에도 상태 유지
- 비동기 작업 관리 (viewModelScope)

**StateFlow vs SharedFlow**:
- **StateFlow**: 상태를 가지는 데이터 (Document, CursorPosition, Format)
  - 항상 최신 값 보유
  - 새 구독자에게 즉시 현재 값 전달
- **SharedFlow**: 일회성 이벤트 (renderTrigger)
  - 값 보유 없음
  - 이벤트 발생 시점에 구독 중인 View에만 전달

---

## 7. 성능 최적화

### 7.1 MVP Phase 1 목표

| 지표 | 목표 | 측정 방법 |
|------|------|----------|
| **초기 로딩** | <500ms | Activity onCreate → onDraw |
| **터치 응답** | <16ms (60Hz) | 터치 → 커서 이동 |
| **스크롤 부드러움** | 30Hz+ | OverScroller 사용 |
| **메모리 사용량** | <100MB | Memory Profiler |

### 7.2 최적화 전략

#### 7.2.1 View.onDraw() 최적화

**문제**: onDraw()는 매 프레임마다 호출되므로 성능 critical

**해결책**:
```kotlin
override fun onDraw(canvas: Canvas) {
    // ✅ 최소한의 작업만 수행
    canvas.drawColor(Color.WHITE)

    // ✅ 변환 작업 캐싱
    canvas.save()
    canvas.translate(0f, -scrollY)

    // ✅ RenderingEngine에 위임 (복잡한 로직 분리)
    renderingEngine.renderDocument(canvas, document, cursorPosition)

    canvas.restore()

    // ❌ 피해야 할 것:
    // - 객체 생성 (GC 압력)
    // - 복잡한 계산
    // - 동기화 블록
}
```

#### 7.2.2 StateFlow 구독 최적화

**문제**: 모든 상태 변경마다 UI 업데이트는 비효율적

**해결책**:
```kotlin
// ✅ Conflate 사용 (중간 값 건너뛰기)
lifecycleScope.launch {
    viewModel.renderTrigger
        .conflate()  // 빠른 변경 시 중간 값 무시
        .collect {
            mainEditorView.invalidate()
        }
}

// ✅ Debounce 사용 (연속 입력 처리)
lifecycleScope.launch {
    viewModel.currentFormat
        .debounce(100)  // 100ms 디바운스
        .collect { format ->
            toolbarPanel.updateFormatState(format)
        }
}
```

#### 7.2.3 스크롤 최적화

**문제**: 스크롤 중 끊김 현상

**해결책**:
```kotlin
// ✅ OverScroller 사용 (부드러운 스크롤)
private val scroller = OverScroller(context)

private fun handleScroll(deltaY: Float) {
    scrollY -= deltaY
    scrollY = scrollY.coerceIn(0f, getMaxScrollY())

    // 뷰포트 업데이트 (부분 렌더링)
    updateViewport()

    invalidate()
}

// ✅ Fling 제스처 지원 (Phase 2)
private fun handleFling(velocityY: Float) {
    scroller.fling(
        0, scrollY.toInt(),
        0, velocityY.toInt(),
        0, 0,
        0, getMaxScrollY().toInt()
    )
}
```

### 7.3 Phase 2-3 최적화 계획

**Phase 2**:
- 더티 렉트 무효화 (변경된 영역만 재렌더링)
- Bitmap 캐싱 (Paragraph 단위)
- 손글씨 입력 최적화 (Path 단순화)
- 60Hz 목표

**Phase 3**:
- Hardware Acceleration (GPU 렌더링)
- 더블 버퍼링
- 120Hz 최적화
- 멀티스레드 렌더링

---

## 8. 테스트 계획

### 8.1 단위 테스트

#### 8.1.1 EditorViewModel 테스트

```kotlin
class EditorViewModelTest {

    private lateinit var viewModel: EditorViewModel
    private lateinit var mockTextEditorEngine: TextEditorEngine
    private lateinit var mockRenderingEngine: RenderingEngine

    @Before
    fun setup() {
        mockTextEditorEngine = mockk(relaxed = true)
        mockRenderingEngine = mockk(relaxed = true)
        val mockLayoutEngine = mockk<LayoutEngine>(relaxed = true)
        val mockPositionCalculator = mockk<PositionCalculator>()

        val document = createTestDocument()

        viewModel = EditorViewModel(
            document,
            mockTextEditorEngine,
            mockRenderingEngine,
            mockLayoutEngine,
            mockPositionCalculator
        )
    }

    @Test
    fun `insertText should trigger render`() = runTest {
        // Given
        val renderEvents = mutableListOf<Unit>()
        val job = launch {
            viewModel.renderTrigger.collect {
                renderEvents.add(Unit)
            }
        }

        // When
        viewModel.insertText("Hello")
        advanceUntilIdle()

        // Then
        assertTrue(renderEvents.isNotEmpty())
        verify { mockTextEditorEngine.insertText("Hello") }

        job.cancel()
    }

    @Test
    fun `applyFormat should update currentFormat state`() = runTest {
        // Given
        val format = SimpleTextFormat(isBold = true)

        // When
        viewModel.applyFormat(format)
        advanceUntilIdle()

        // Then
        assertEquals(format, viewModel.currentFormat.value)
        verify { mockTextEditorEngine.applyFormat(format) }
    }

    @Test
    fun `setCursorByScreenTouch should update cursor position`() = runTest {
        // Given
        val mockPosition = DocumentPosition(mockk(), mockk(), mockk(), 0)
        every { mockPositionCalculator.hitTest(any(), any()) } returns mockPosition

        // When
        viewModel.setCursorByScreenTouch(100f, 200f)
        advanceUntilIdle()

        // Then
        assertEquals(mockPosition, viewModel.cursorPosition.value)
    }
}
```

#### 8.1.2 ToolbarPanel 테스트

```kotlin
class ToolbarPanelTest {

    private lateinit var toolbarPanel: ToolbarPanel
    private lateinit var mockViewModel: EditorViewModel
    private lateinit var mockPanelView: ViewGroup

    @Before
    fun setup() {
        mockViewModel = mockk(relaxed = true)
        mockPanelView = mockk(relaxed = true)

        // Mock Button Views
        every { mockPanelView.findViewById<Button>(R.id.btn_tab_home) } returns mockk(relaxed = true)
        every { mockPanelView.findViewById<Button>(R.id.btn_tab_insert) } returns mockk(relaxed = true)
        every { mockPanelView.findViewById<Button>(R.id.btn_tab_layout) } returns mockk(relaxed = true)

        toolbarPanel = ToolbarPanel(mockPanelView, mockViewModel)
    }

    @Test
    fun `switchTab should update tab visibility`() {
        // Given
        toolbarPanel.setupTabs()

        // When
        toolbarPanel.switchTab(ToolbarTab.HOME)

        // Then
        verify { homeTabView.view.visibility = View.VISIBLE }
    }
}
```

### 8.2 UI 테스트 (Espresso)

#### 8.2.1 기본 상호작용 테스트

```kotlin
@RunWith(AndroidJUnit4::class)
class EditorActivityTest {

    @get:Rule
    val activityRule = ActivityScenarioRule(EditorActivity::class.java)

    @Test
    fun `bold button click should apply bold format`() {
        // When: Bold 버튼 클릭
        onView(withId(R.id.btn_bold)).perform(click())

        // Then: 버튼이 선택 상태로 변경
        onView(withId(R.id.btn_bold)).check(matches(isSelected()))

        // When: 다시 클릭
        onView(withId(R.id.btn_bold)).perform(click())

        // Then: 버튼 선택 해제
        onView(withId(R.id.btn_bold)).check(matches(not(isSelected())))
    }

    @Test
    fun `main editor view should be displayed`() {
        // Then: MainEditorView가 화면에 표시됨
        onView(withId(R.id.main_editor_view))
            .check(matches(isDisplayed()))
    }

    @Test
    fun `toolbar panel should be displayed with HOME tab`() {
        // Then: 툴바 패널의 HOME 탭이 표시됨
        onView(withId(R.id.btn_tab_home)).check(matches(isDisplayed()))
        onView(withId(R.id.tab_content_home)).check(matches(isDisplayed()))
    }

    @Test
    fun `page thumbnail view should be hidden in MVP Phase 1`() {
        // Then: PageThumbnailView가 숨겨져 있음
        onView(withId(R.id.page_thumbnail_view))
            .check(matches(not(isDisplayed())))
    }
}
```

### 8.3 통합 테스트

```kotlin
@RunWith(AndroidJUnit4::class)
class UIIntegrationTest {

    @get:Rule
    val activityRule = ActivityScenarioRule(EditorActivity::class.java)

    @Test
    fun `text editing workflow - bold formatting`() {
        // Given: 초기 상태

        // When: Bold 버튼 클릭
        onView(withId(R.id.btn_bold)).perform(click())

        // When: 텍스트 입력 (키보드 시뮬레이션)
        // Note: 실제 키보드 입력은 복잡하므로 ViewModel 직접 테스트 권장

        // Then: 렌더링된 텍스트가 Bold 형식
        // Note: Canvas 렌더링 검증은 어려우므로 ViewModel 상태 확인
    }
}
```

### 8.4 테스트 커버리지 목표

| 컴포넌트 | 목표 커버리지 | 우선순위 |
|---------|-------------|---------|
| `EditorViewModel` | 80% | 최고 |
| `ToolbarPanel` | 70% | 높음 |
| `HomeTabView` | 70% | 높음 |
| `MainEditorView` | 60% | 중간 |
| `EditorActivity` | 50% | 중간 |

**전체 목표**: **70% 코드 커버리지**

---

## 9. MVP 간소화 전략

### 9.1 제외 기능 상세

#### 9.1.1 PageThumbnailView (Phase 2)

**제외 내용**:
- 좌측 사이드바 페이지 썸네일
- 페이지 선택 네비게이션
- 썸네일 이미지 생성 및 캐싱

**MVP 동작**:
- 페이지 썸네일 없음
- `visibility="gone"` 처리
- 레이아웃 구조만 유지

**Phase 2 추가 계획**:
```kotlin
// Phase 2: PageThumbnailView 구현
class PageThumbnailView : RecyclerView {
    fun setPages(pages: List<Section>)
    fun selectPage(pageIndex: Int)
    fun updateThumbnail(pageIndex: Int, thumbnail: Bitmap)
}
```

#### 9.1.2 EditorToolbar (Phase 2)

**제외 내용**:
- 중앙 상단 편집 툴바
- Undo/Redo 버튼
- 편집 모드 전환 (선택, 텍스트, 펜, 지우개)
- 줌 제어 버튼

**MVP 동작**:
- 툴바 없음
- `visibility="gone"` 처리
- 레이아웃 구조만 유지

**Phase 2 추가 계획**:
```kotlin
// Phase 2: EditorToolbar 구현
class EditorToolbar : LinearLayout {
    fun updateMode(mode: EditMode)
    fun updateUndoRedoState(canUndo: Boolean, canRedo: Boolean)
    fun updateZoomLevel(zoom: Float)
}
```

#### 9.1.3 StatusBar (Phase 2)

**제외 내용**:
- 하단 상태바
- 페이지 번호 표시
- 줌 레벨 표시
- 단어 수 표시

**MVP 동작**:
- 상태바 없음
- `visibility="gone"` 처리
- 레이아웃 구조만 유지

**Phase 2 추가 계획**:
```kotlin
// Phase 2: StatusBar 구현
class StatusBar : LinearLayout {
    fun updatePageInfo(current: Int, total: Int)
    fun updateZoomLevel(zoom: Float)
    fun updateWordCount(count: Int)
}
```

#### 9.1.4 INSERT, LAYOUT 탭 (Phase 2)

**제외 내용**:
- INSERT 탭 (손글씨, 도형 도구)
- LAYOUT 탭 (페이지 설정)

**MVP 동작**:
- HOME 탭만 활성화
- INSERT, LAYOUT 탭 버튼 비활성화 (`enabled="false"`)
- 탭 컨텐츠 영역은 준비되어 있으나 숨김

**Phase 2 추가 계획**:
```xml
<!-- INSERT 탭 구현 -->
<include
    android:id="@+id/tab_content_insert"
    layout="@layout/tab_insert"
    android:visibility="gone"/>

<!-- LAYOUT 탭 구현 -->
<include
    android:id="@+id/tab_content_layout"
    layout="@layout/tab_layout"
    android:visibility="gone"/>
```

#### 9.1.5 고급 제스처 (Phase 2-3)

**제외 내용**:
- Pinch-to-zoom (줌 제스처)
- 팬 제스처 (가로 스크롤)
- 멀티터치

**MVP 동작**:
- 단순 탭 및 세로 스크롤만
- 줌 레벨 1.0 고정

**Phase 2-3 추가 계획**:
```kotlin
// Phase 2-3: GestureDetector 사용
class MainEditorView : View {
    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onScroll(e1: MotionEvent, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            // 스크롤 처리
        }

        override fun onFling(e1: MotionEvent, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            // Fling 처리
        }
    })

    private val scaleGestureDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            // 줌 처리
        }
    })
}
```

### 9.2 리팩토링 예상 부분

#### 9.2.1 View 계층 확장

**현재 (MVP Phase 1)**:
```
EditorActivity
├─ PageThumbnailView (hidden)
├─ EditorArea
│  ├─ EditorToolbar (hidden)
│  ├─ MainEditorView
│  └─ StatusBar (hidden)
└─ ToolbarPanel
   └─ HomeTabView
```

**Phase 2 확장**:
```
EditorActivity
├─ PageThumbnailView (visible, implemented)
├─ EditorArea
│  ├─ EditorToolbar (visible, implemented)
│  ├─ MainEditorView
│  └─ StatusBar (visible, implemented)
└─ ToolbarPanel
   ├─ HomeTabView
   ├─ InsertTabView (new)
   └─ LayoutTabView (new)
```

#### 9.2.2 인터페이스 확장

**현재 (MVP Phase 1)**:
```kotlin
class MainEditorView {
    fun onDraw(canvas: Canvas)
    fun onTouchEvent(event: MotionEvent): Boolean
}
```

**Phase 2-3 확장**:
```kotlin
class MainEditorView {
    // 기존 메서드
    fun onDraw(canvas: Canvas)
    fun onTouchEvent(event: MotionEvent): Boolean

    // Phase 2 추가
    fun setZoomLevel(zoom: Float)
    fun scrollTo(position: DocumentPosition)
    fun showCursor(position: DocumentPosition)
    fun hideCursor()

    // Phase 3 추가
    fun setInputMode(mode: InputMode)  // TEXT, HANDWRITING, SHAPE
    fun startSelection(start: DocumentPosition)
    fun updateSelection(end: DocumentPosition)
}

enum class InputMode {
    TEXT, HANDWRITING, SHAPE
}
```

### 9.3 확장 우선순위

**Phase 2 (손글씨 추가)**:
1. ✅ PageThumbnailView 구현 (페이지 네비게이션)
2. ✅ EditorToolbar 구현 (편집 모드, Undo/Redo, 줌)
3. ✅ StatusBar 구현 (페이지 번호, 줌 레벨, 단어 수)
4. ✅ INSERT 탭 추가 (손글씨, 도형 도구)
5. ✅ LAYOUT 탭 추가 (페이지 설정)
6. ✅ 입력 모드 전환 (텍스트 ↔ 손글씨)
7. ✅ 줌 제스처

**Phase 3 (전체 기능 완성)**:
1. ✅ 드래그 선택 UI
2. ✅ 컨텍스트 메뉴
3. ✅ 키보드 단축키
4. ✅ 접근성 지원
5. ✅ 120Hz 최적화

---

## 10. 구현 가이드

### 10.1 구현 순서 (Day 9-10)

#### Day 9 오전: MainEditorView 기본 구조

**작업 내용**:
1. **MainEditorView 클래스 생성**
   - Custom View 상속
   - 기본 onDraw() 구현
   - 배경 색상 렌더링

2. **3단 레이아웃 XML 작성**
   - activity_editor.xml 생성
   - 좌측 PageThumbnailView (hidden)
   - 중앙 EditorArea (MainEditorView)
   - 우측 ToolbarPanel

3. **EditorActivity 기본 구조**
   - onCreate() 구현
   - View 초기화

**체크포인트**:
- [ ] MainEditorView가 화면에 흰색 배경으로 표시됨
- [ ] 3단 레이아웃 구조가 올바르게 배치됨
- [ ] Activity가 정상적으로 시작됨

#### Day 9 오후: 터치 이벤트 및 렌더링 연동

**작업 내용**:
1. **onTouchEvent() 구현**
   - 탭 이벤트 감지
   - 스크롤 처리

2. **RenderingEngine 연동**
   - onDraw()에서 renderDocument() 호출
   - 문서 렌더링 확인

3. **EditorViewModel 기본 구조**
   - StateFlow 정의
   - 기본 메서드 구현

**체크포인트**:
- [ ] 터치 이벤트가 감지됨
- [ ] 문서가 화면에 렌더링됨
- [ ] ViewModel이 초기화됨

#### Day 10 오전: ToolbarPanel 및 HomeTabView

**작업 내용**:
1. **ToolbarPanel 클래스 구현**
   - 탭 UI 구조
   - 탭 전환 로직

2. **HomeTabView 구현**
   - 도구 버튼 레이아웃
   - Click Listener 설정

3. **서식 적용 로직**
   - applyFormat() 구현
   - updateFormatState() 구현

**체크포인트**:
- [ ] 우측 패널에 탭 UI가 표시됨
- [ ] HOME 탭 도구 버튼이 표시됨
- [ ] Bold/Italic 버튼 클릭 동작
- [ ] 버튼 상태 하이라이트 표시

#### Day 10 오후: 통합 및 테스트

**작업 내용**:
1. **전체 통합**
   - Activity, View, ViewModel 연결
   - 데이터 흐름 검증

2. **StateFlow 구독**
   - Activity에서 Flow 구독
   - UI 업데이트 확인

3. **테스트 작성**
   - EditorViewModel 단위 테스트
   - UI 테스트 (Espresso)

4. **버그 수정 및 최적화**
   - 렌더링 성능 확인
   - 메모리 누수 확인

**체크포인트**:
- [ ] 텍스트 입력 → 렌더링 플로우 동작
- [ ] 서식 적용 → UI 업데이트 동작
- [ ] 정렬 변경 → 문서 업데이트 동작
- [ ] 단위 테스트 통과
- [ ] UI 테스트 통과

### 10.2 Kotlin 코드 예시

#### 10.2.1 StateFlow 구독 패턴

```kotlin
// Activity에서 StateFlow 구독 (생명주기 인식)
class EditorActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // lifecycleScope 사용 (자동 취소)
        lifecycleScope.launch {
            viewModel.renderTrigger.collect {
                mainEditorView.invalidate()
            }
        }

        // repeatOnLifecycle 사용 (더 안전)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.currentFormat.collect { format ->
                    toolbarPanel.updateFormatState(format)
                }
            }
        }
    }
}
```

#### 10.2.2 Custom View에서 ViewModel 접근

```kotlin
class MainEditorView : View {
    lateinit var viewModel: EditorViewModel

    private fun handleTap(screenX: Float, screenY: Float) {
        // ViewModel 메서드 직접 호출
        viewModel.setCursorByScreenTouch(screenX, screenY)
    }

    override fun onDraw(canvas: Canvas) {
        // ViewModel 상태 읽기
        val document = viewModel.document.value
        val cursorPosition = viewModel.cursorPosition.value

        // RenderingEngine 접근
        val renderingEngine = viewModel.getRenderingEngine()
        renderingEngine.renderDocument(canvas, document, cursorPosition)
    }
}
```

### 10.3 주의사항

#### 10.3.1 View 생명주기 관리

**문제**: StateFlow 구독 누수

**해결책**:
```kotlin
// ✅ 올바른 방법: lifecycleScope 사용
lifecycleScope.launch {
    viewModel.renderTrigger.collect {
        // 자동 취소 (Activity 종료 시)
    }
}

// ❌ 잘못된 방법: GlobalScope 사용
GlobalScope.launch {
    viewModel.renderTrigger.collect {
        // 메모리 누수 발생!
    }
}
```

#### 10.3.2 Canvas.save()/restore() 사용

**주의사항**: save() 호출 후 반드시 restore() 호출

```kotlin
// ✅ 올바른 방법
override fun onDraw(canvas: Canvas) {
    canvas.save()
    try {
        canvas.translate(0f, -scrollY)
        // 렌더링
    } finally {
        canvas.restore()  // 반드시 복원
    }
}

// ❌ 잘못된 방법
override fun onDraw(canvas: Canvas) {
    canvas.save()
    canvas.translate(0f, -scrollY)
    // restore() 누락 → 다음 onDraw()에 영향
}
```

#### 10.3.3 MotionEvent 좌표 변환

**주의사항**: 스크롤 시 화면 좌표와 문서 좌표 차이

```kotlin
// ✅ 올바른 방법: 스크롤 오프셋 보정
private fun handleTap(screenX: Float, screenY: Float) {
    val documentY = screenY + scrollY  // 스크롤 오프셋 추가
    viewModel.setCursorByScreenTouch(screenX, documentY)
}

// ❌ 잘못된 방법: 화면 좌표 그대로 사용
private fun handleTap(screenX: Float, screenY: Float) {
    viewModel.setCursorByScreenTouch(screenX, screenY)
    // 스크롤 시 잘못된 위치
}
```

---

## 11. 부록

### 11.1 Android View 생명주기

```
Activity.onCreate()
    ↓
View.onAttachedToWindow()
    ↓
View.onMeasure()
    ↓
View.onLayout()
    ↓
View.onDraw()
    ↓
User Interaction
    ↓
View.invalidate() → View.onDraw() (반복)
    ↓
View.onDetachedFromWindow()
    ↓
Activity.onDestroy()
```

**주요 메서드**:
- `onAttachedToWindow()`: View가 Window에 연결됨 (초기화 작업)
- `onMeasure()`: View 크기 측정
- `onLayout()`: 자식 View 배치
- `onDraw()`: 실제 렌더링
- `onDetachedFromWindow()`: View가 Window에서 분리됨 (정리 작업)

### 11.2 StateFlow vs SharedFlow

| 특성 | StateFlow | SharedFlow |
|------|----------|------------|
| **값 보유** | 항상 최신 값 보유 | 값 보유 안 함 |
| **초기 값** | 필수 | 선택적 |
| **새 구독자** | 즉시 현재 값 전달 | 다음 emit부터 전달 |
| **사용 사례** | 상태 (Document, Format) | 이벤트 (renderTrigger) |
| **중복 제거** | 동일 값 emit 시 무시 | 모든 emit 전달 |

**StateFlow 예시**:
```kotlin
private val _document = MutableStateFlow(Document())
val document: StateFlow<Document> = _document.asStateFlow()

// 항상 최신 Document 값 보유
```

**SharedFlow 예시**:
```kotlin
private val _renderTrigger = MutableSharedFlow<Unit>()
val renderTrigger: SharedFlow<Unit> = _renderTrigger.asSharedFlow()

// 렌더링 요청 이벤트만 전달 (값 보유 안 함)
```

### 11.3 Jetpack ViewModel 패턴

**ViewModel의 장점**:
1. **생명주기 독립성**: Activity/Fragment 생명주기와 독립
2. **상태 유지**: Configuration 변경 (화면 회전) 시에도 상태 유지
3. **비동기 작업**: viewModelScope로 안전한 코루틴 실행
4. **UI 로직 분리**: View는 표시만, ViewModel은 로직만

**ViewModel 생성**:
```kotlin
// Activity에서
private val viewModel: EditorViewModel by viewModels {
    EditorViewModelFactory(applicationContext)
}

// Factory 구현
class EditorViewModelFactory(
    private val context: Context
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        // 의존성 주입
        return EditorViewModel(...) as T
    }
}
```

### 11.4 용어 정의

| 용어 | 정의 |
|------|------|
| **MVVM** | Model-View-ViewModel 아키텍처 패턴 |
| **StateFlow** | 상태를 가지는 반응형 데이터 스트림 |
| **SharedFlow** | 이벤트를 방출하는 반응형 데이터 스트림 |
| **Custom View** | Android View 클래스를 상속한 커스텀 UI 컴포넌트 |
| **Canvas** | Android 2D 그래픽 렌더링 API |
| **OverScroller** | 부드러운 스크롤 애니메이션 제공 헬퍼 |
| **ViewModel** | Jetpack 아키텍처 컴포넌트, UI 상태 관리 |
| **lifecycleScope** | Activity/Fragment 생명주기 인식 코루틴 스코프 |

### 11.5 참고 문서

**HLD 참조**:
- HLD 0.11 섹션 3.2.9: UI 모듈 개요
- HLD 0.11 섹션 8.1.12: UI 모듈 인터페이스

**관련 LLD**:
- 레이아웃 모듈 LLD v0.1-MVP: 좌표 변환 및 레이아웃 계산
- 텍스트 편집 모듈 LLD v0.1-MVP: 텍스트 편집 로직
- 렌더링 모듈 LLD v0.1-MVP: 문서 렌더링

**디자인 참조**:
- UIPreview/docunote-ui-sample.html: 최종 목표 디자인

**Android 문서**:
- Custom Views: https://developer.android.com/develop/ui/views/layout/custom-views/custom-drawing
- ViewModel: https://developer.android.com/topic/libraries/architecture/viewmodel
- StateFlow: https://developer.android.com/kotlin/flow/stateflow-and-sharedflow
- Canvas: https://developer.android.com/reference/android/graphics/Canvas

---

## 12. v0.3 추가 구현 내역

### 12.1 폰트 패밀리 지원

**EditorViewModel 추가 메서드**:
```kotlin
/**
 * 폰트 패밀리 설정
 *
 * @param fontFamily 폰트 패밀리
 */
fun setFontFamily(fontFamily: FontFamily) {
    val currentFormat = _viewState.value.currentFormat
    val newFormat = currentFormat.copy(fontFamily = fontFamily)
    applyFormat(newFormat)
}
```

**SimpleTextFormat 변경**:
```kotlin
data class SimpleTextFormat(
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isUnderline: Boolean = false,
    val fontSize: FontSize = FontSize.NORMAL,
    val fontFamily: FontFamily = FontFamily.SANS_SERIF  // 추가
)
```

**FontFamily 열거형** (Domain Layer):
```kotlin
enum class FontFamily {
    SANS_SERIF,  // 고딕 (기본값)
    SERIF,       // 명조
    MONOSPACE    // 고정폭
}
```

### 12.2 Underline 지원

**EditorViewModel 추가 메서드**:
```kotlin
/**
 * Underline 토글
 */
fun toggleUnderline() {
    val currentFormat = _viewState.value.currentFormat
    val newFormat = currentFormat.copy(isUnderline = !currentFormat.isUnderline)
    applyFormat(newFormat)
}
```

### 12.3 Composing 텍스트 지원 (한글 IME)

**EditorViewModel 추가 메서드**:
```kotlin
/**
 * Composing 텍스트 설정 (한글 조합 중인 텍스트)
 *
 * IME에서 한글 조합 중일 때 호출됩니다.
 * 예: "ㄱ" → "가" → "갑" 조합 과정을 실시간으로 화면에 표시
 *
 * @param text 조합 중인 텍스트 (빈 문자열이면 조합 종료)
 */
fun setComposingText(text: String) {
    updateViewState {
        copy(
            composingText = text,
            renderVersion = renderVersion + 1
        )
    }
}
```

**EditorViewState 필드 추가**:
```kotlin
data class EditorViewState(
    val renderVersion: Int,
    val currentFormat: SimpleTextFormat,
    val currentAlignment: TextAlignment,
    val cursorPosition: DocumentPosition?,
    val inputMode: InputMode,
    val composingText: String = "",  // 추가
    // ... 기타 필드
)
```

**InvisibleIMEEditText 구현**:
```kotlin
/**
 * 투명 IME 입력 EditText
 *
 * 소프트 키보드 입력을 받기 위한 투명한 EditText 컴포넌트입니다.
 * 한글 IME 처리를 포함한 모든 입력 처리 로직을 캡슐화합니다.
 */
class InvisibleIMEEditText(
    context: Context,
    private val callbacks: IMECallbacks
) : AppCompatEditText(context) {

    interface IMECallbacks {
        fun onTextCommitted(text: String)
        fun onComposingText(text: String)
        fun onBackspace()
        fun onForwardDelete()
        fun onEnter()
        fun onArrowKey(direction: ArrowDirection)
    }

    // ... 구현 세부사항 (실제 코드 참조)
}
```

### 12.4 SAF 기반 저장/불러오기

**EditorViewModel 추가 메서드**:
```kotlin
/**
 * URI를 통해 문서 저장 (SAF 지원)
 *
 * @param uri 저장 위치 URI (SAF CREATE_DOCUMENT 결과)
 * @param context Context (ContentResolver 접근용)
 * @return Result<Unit> 성공/실패 결과
 */
suspend fun saveDocumentToUri(uri: Uri, context: Context): Result<Unit> {
    return withContext(Dispatchers.IO) {
        try {
            val document = textEditorEngine.getDocument()

            if (!document.validate()) {
                throw IllegalStateException("Cannot save invalid document")
            }

            context.contentResolver.openOutputStream(uri)?.use { outputStream ->
                val serializer = JsonDocumentSerializer()
                val data = serializer.serialize(document)
                outputStream.write(data)
                outputStream.flush()
            } ?: throw IOException("Failed to open output stream for URI: $uri")

            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(IOException("Failed to save document", e))
        }
    }
}

/**
 * URI를 통해 문서 불러오기 (SAF 지원)
 *
 * @param uri 불러올 파일 URI (SAF OPEN_DOCUMENT 결과)
 * @param context Context (ContentResolver 접근용)
 * @return Result<Document> 불러온 Document 또는 에러
 */
suspend fun loadDocumentFromUri(uri: Uri, context: Context): Result<Document> {
    return withContext(Dispatchers.IO) {
        try {
            val data = context.contentResolver.openInputStream(uri)?.use { inputStream ->
                inputStream.readBytes()
            } ?: throw IOException("Failed to open input stream for URI: $uri")

            val serializer = JsonDocumentSerializer()
            val document = serializer.deserialize(data)

            if (!document.validate()) {
                throw IllegalStateException("Loaded document is invalid")
            }

            (textEditorEngine as? TextEditorEngineImpl)?.setDocument(document)
            updateCursorPosition()
            layoutEngine.calculateLayout(document)

            _document.value = document
            updateViewState {
                copy(renderVersion = renderVersion + 1)
            }

            Result.success(document)
        } catch (e: Exception) {
            Result.failure(IOException("Failed to load document", e))
        }
    }
}
```

**EditorActivity SAF Launcher**:
```kotlin
class EditorActivity : AppCompatActivity(), EditorView {

    // SAF Launchers
    private val saveDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri?.let { handleSaveResult(it) }
    }

    private val openDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { handleLoadResult(it) }
    }

    fun saveDocument() {
        val defaultFileName = generateDefaultFileName()
        saveDocumentLauncher.launch(defaultFileName)
    }

    fun loadDocument() {
        openDocumentLauncher.launch(arrayOf("application/json"))
    }

    private fun handleSaveResult(uri: Uri) {
        lifecycleScope.launch {
            val result = viewModel.saveDocumentToUri(uri, applicationContext)
            result.fold(
                onSuccess = { showToast("문서가 저장되었습니다") },
                onFailure = { e -> showToast("문서 저장 실패: ${e.message}") }
            )
        }
    }

    // ... 기타 메서드
}
```

### 12.5 통합 ViewState 패턴

**개별 StateFlow 4개 → 단일 EditorViewState 1개로 통합**:

```kotlin
// Before (v0.2)
private val _document = MutableStateFlow(initialDocument)
private val _cursorPosition = MutableStateFlow<DocumentPosition?>(null)
private val _currentFormat = MutableStateFlow(SimpleTextFormat())
private val _currentAlignment = MutableStateFlow(TextAlignment.LEFT)

// After (v0.3)
private val _viewState = MutableStateFlow(
    EditorViewState(
        renderVersion = 0,
        currentFormat = SimpleTextFormat(),
        currentAlignment = TextAlignment.LEFT,
        cursorPosition = null,
        inputMode = InputMode.TextInput,
        composingText = ""
    )
)
val viewState: StateFlow<EditorViewState> = _viewState.asStateFlow()
```

**장점**:
1. 단일 collect로 모든 상태 감시
2. 원자적 상태 업데이트
3. 코드 간결화 (4개 lifecycleScope.launch → 1개)
4. 상태 일관성 보장

### 12.6 MVP Pattern 도입

**EditorView 인터페이스**:
```kotlin
interface EditorView {
    fun renderDocument()
    fun updateToolbar(format: SimpleTextFormat, alignment: TextAlignment)
    fun updateUndoRedoButtons(canUndo: Boolean, canRedo: Boolean)
    fun updatePageInfo(current: Int, total: Int)
    fun showKeyboard()
    fun hideKeyboard()
    fun showSaving()
    fun showError(message: String)
}
```

**EditorPresenter 클래스** (Phase 2에서 활성화 예정):
```kotlin
class EditorPresenter(
    private val view: EditorView,
    private val viewModel: EditorViewModel
) {
    // Presenter 로직 (Phase 2에서 구현)
}
```

### 12.7 리소스 파일 변경

**strings.xml 추가**:
```xml
<!-- Font families (MVP Phase 1) -->
<string name="font_family_sans_serif">고딕</string>
<string name="font_family_serif">명조</string>
<string name="font_family_monospace">고정폭</string>

<!-- Document operations -->
<string name="section_document">문서</string>
<string name="btn_save">저장</string>
<string name="btn_load">불러오기</string>
```

**arrays.xml 추가**:
```xml
<!-- Font families for MVP Phase 1 -->
<string-array name="font_families">
    <item>@string/font_family_sans_serif</item>
    <item>@string/font_family_serif</item>
    <item>@string/font_family_monospace</item>
</string-array>
```

**tab_home.xml 변경**:
```xml
<!-- 폰트 패밀리 섹션 추가 -->
<TextView
    android:text="@string/label_font_family"
    ... />

<Spinner
    android:id="@+id/spinner_font_family"
    android:entries="@array/font_families"
    ... />

<!-- Underline 버튼 추가 -->
<Button
    android:id="@+id/btn_underline"
    android:text="U"
    ... />

<!-- 저장/불러오기 버튼 추가 -->
<Button
    android:id="@+id/btn_save"
    android:text="@string/btn_save"
    ... />

<Button
    android:id="@+id/btn_load"
    android:text="@string/btn_load"
    ... />
```

---

## 부록 B: MVP vs 완전 버전 비교

| 기능 | MVP Phase 1 | Phase 2 | Phase 3 (완전 버전) |
|------|-----------|---------|------------------|
| **레이아웃** | 3단 구조 (썸네일/편집/도구 패널) | 모든 컴포넌트 활성화 | 모든 컴포넌트 최적화 |
| **View 구성** | MainEditorView + ToolbarPanel | + PageThumbnailView + EditorToolbar + StatusBar | + 모든 UI |
| **Toolbar** | HOME 탭만 | + INSERT/LAYOUT 탭 | 전체 탭 + 도구 |
| **제스처** | 탭, 스크롤 | + 줌, 팬 | + 드래그 선택, 멀티터치 |
| **입력 모드** | 텍스트만 | + 손글씨 | + 도형, 이미지 |
| **성능 목표** | 30Hz+ | 60Hz | 120Hz |
| **최적화** | 기본 | 더티 렉트, 캐싱 | GPU 가속, 더블 버퍼링 |

---

## 부록 C: 재작업 리스크 평가

| 항목 | 리스크 수준 | 설명 |
|------|----------|------|
| **3단 레이아웃 구조** | 🟢 낮음 | XML 구조만 수정, Phase 2에서 visibility 변경 |
| **View 계층 확장** | 🟢 낮음 | PageThumbnailView, EditorToolbar, StatusBar는 독립적 추가 |
| **ToolbarPanel 확장** | 🟢 낮음 | 탭 구조 이미 준비됨, INSERT/LAYOUT 탭 추가만 |
| **제스처 시스템** | 🟢 낮음 | GestureDetector 추가만 필요 |
| **입력 모드 전환** | 🟡 중간 | MainEditorView 로직 확장 필요 |

**전체 재작업 리스크**: 🟢 낮음 (MVVM 패턴 + 3단 레이아웃으로 UI 확장 용이)

---

**문서 종료**
