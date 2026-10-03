# Docunote UI 모듈 LLD - MVP Phase 1

## 문서 정보

**문서 번호**: DOC-LLD-UI-MVP-001
**버전**: v0.1 (MVP Phase 1 간소화 버전)
**작성일**: 2025-10-07
**작성자**: design-architect (Claude)
**기준 문서**:
- HLD 0.11 (섹션 3.2.9, 8.1.12)
- MVP 로드맵 v0.1 (섹션 3.2.5)
- 레이아웃 모듈 LLD v0.1-MVP
- 텍스트 편집 모듈 LLD v0.1-MVP
- 렌더링 모듈 LLD v0.1-MVP

---

## 변경 이력

| 버전 | 날짜 | 변경 내용 |
|------|------|-----------|
| 0.1 | 2025-10-07 | MVP Phase 1 초기 버전 작성 (텍스트 편집 UI만) |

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

✅ **ToolbarManager (간소화된 툴바)**
- HOME 탭만 (INSERT, VIEW 탭 제외)
- 텍스트 서식 도구만: Bold, Italic, FontSize, Alignment
- 도구 클릭 이벤트 처리

✅ **EditorViewModel (MVVM 패턴)**
- 문서 상태 관리 (Document)
- 커서 위치 상태 (CursorPosition)
- 현재 서식 상태 (SimpleTextFormat)
- StateFlow/SharedFlow 기반 반응형 상태

✅ **EditorActivity (진입점)**
- ViewModel 생명주기 관리
- View 초기화 및 연결
- StateFlow 구독 및 UI 업데이트

#### 제외 기능 (Phase 2-3에서 추가)

❌ **PageThumbnailView (Phase 2)**
- 페이지 썸네일 목록
- 페이지 네비게이션
- 좌측 사이드바

❌ **TabNavigator (Phase 2)**
- 탭 전환 시스템
- INSERT 탭 (손글씨, 도형 도구)
- VIEW 탭 (줌, 페이지 뷰)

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
    A -->|생성| TM[ToolbarManager]

    MEV -->|ViewModel 참조| VM
    TM -->|ViewModel 참조| VM

    VM -->|의존| TE[TextEditorEngine]
    VM -->|의존| RE[RenderingEngine]
    VM -->|의존| LE[LayoutEngine]
    VM -->|의존| DOC[Document]

    MEV -->|onDraw 호출| RE
    MEV -->|터치 이벤트| PC[PositionCalculator]
    PC -->|DocumentPosition| VM

    style A fill:#e1f5ff
    style MEV fill:#fff4e1
    style TM fill:#fff4e1
    style VM fill:#ffe1e1
```

**의존성 방향**: Activity → View/ViewModel → Domain Logic

### 1.4 확장 계획

**Phase 2에서 추가될 기능**:
- PageThumbnailView (좌측 사이드바)
- TabNavigator (INSERT, VIEW 탭)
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
        -toolbarManager: ToolbarManager
        +onCreate(savedInstanceState: Bundle?)
        -observeViewModel()
        -setupViews()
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

    class ToolbarManager {
        -toolbarView: ViewGroup
        -viewModel: EditorViewModel
        +setupHomeTab()
        +setToolClickListener(listener: ToolClickListener)
        +updateFormatState(format: SimpleTextFormat)
        +updateAlignmentState(alignment: TextAlignment)
        -onBoldClicked()
        -onItalicClicked()
        -onFontSizeChanged(size: FontSize)
        -onAlignmentChanged(alignment: TextAlignment)
    }

    class EditorViewModel {
        -textEditorEngine: TextEditorEngine
        -renderingEngine: RenderingEngine
        -layoutEngine: LayoutEngine
        -positionCalculator: PositionCalculator
        -document: MutableStateFlow~Document~
        -cursorPosition: MutableStateFlow~DocumentPosition?~
        -currentFormat: MutableStateFlow~SimpleTextFormat~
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

    class ToolClickListener {
        <<interface>>
        +onBoldClicked()
        +onItalicClicked()
        +onFontSizeChanged(size: FontSize)
        +onAlignmentChanged(alignment: TextAlignment)
    }

    EditorActivity --> EditorViewModel
    EditorActivity --> MainEditorView
    EditorActivity --> ToolbarManager

    MainEditorView --> EditorViewModel
    ToolbarManager --> EditorViewModel
    ToolbarManager ..> ToolClickListener
```

### 2.2 주요 클래스 관계

**EditorActivity**:
- 단일 책임: UI 생명주기 관리 및 컴포넌트 조립
- 상태: ViewModel, View 인스턴스
- 의존성: Android Activity 생명주기

**MainEditorView**:
- 단일 책임: 문서 렌더링 및 터치 이벤트 처리
- 상태: 스크롤 위치, 뷰포트
- 의존성: EditorViewModel, RenderingEngine

**ToolbarManager**:
- 단일 책임: 툴바 UI 관리 및 도구 이벤트 처리
- 상태: 현재 선택된 도구
- 의존성: EditorViewModel

**EditorViewModel**:
- 단일 책임: UI 상태 관리 및 비즈니스 로직 조율
- 상태: Document, CursorPosition, TextFormat
- 의존성: TextEditorEngine, RenderingEngine, LayoutEngine

---

## 3. 핵심 클래스 설계

### 3.1 EditorActivity

#### 3.1.1 책임

**핵심 책임**: 앱 진입점 및 UI 컴포넌트 생명주기 관리

**왜 필요한가?**
- Android Activity 생명주기 관리
- ViewModel, View 인스턴스 생성 및 연결
- StateFlow 구독 및 UI 업데이트 조율

#### 3.1.2 구현

```kotlin
/**
 * 메인 편집 Activity (MVP Phase 1)
 *
 * 책임:
 * - UI 컴포넌트 생명주기 관리
 * - ViewModel 초기화 및 연결
 * - StateFlow 구독 및 UI 업데이트
 *
 * MVP 간소화:
 * - 단일 Activity (멀티 액티비티 없음)
 * - 간단한 레이아웃 (툴바 + 편집 뷰)
 * - 기본 상태 복원 (Phase 2: 완전한 상태 복원)
 */
class EditorActivity : AppCompatActivity() {

    // ViewModel (Jetpack ViewModel)
    private val viewModel: EditorViewModel by viewModels {
        EditorViewModelFactory(applicationContext)
    }

    // Views
    private lateinit var mainEditorView: MainEditorView
    private lateinit var toolbarManager: ToolbarManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_editor)

        // Views 초기화
        setupViews()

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
        // MainEditorView 찾기
        mainEditorView = findViewById(R.id.main_editor_view)

        // ToolbarManager 초기화
        val toolbarView = findViewById<ViewGroup>(R.id.toolbar)
        toolbarManager = ToolbarManager(toolbarView, viewModel)
        toolbarManager.setupHomeTab()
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
                toolbarManager.updateFormatState(format)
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

### 3.3 ToolbarManager

#### 3.3.1 책임

**핵심 책임**: 툴바 UI 관리 및 도구 이벤트 처리

**왜 필요한가?**
- 텍스트 서식 도구 UI 제공
- 사용자 클릭을 ViewModel로 전달
- 현재 서식 상태 표시 (버튼 하이라이트)

#### 3.3.2 구현

```kotlin
/**
 * 툴바 관리자 (MVP Phase 1: HOME 탭만)
 *
 * 책임:
 * - HOME 탭 도구 UI 관리
 * - 도구 클릭 이벤트 처리
 * - 현재 서식 상태 표시
 *
 * MVP 간소화:
 * - HOME 탭만 (INSERT, VIEW 제외)
 * - 기본 도구만: Bold, Italic, FontSize, Alignment
 * - 단순 버튼 UI
 *
 * Phase 2 확장:
 * - INSERT 탭 (손글씨, 도형 도구)
 * - VIEW 탭 (줌, 페이지 네비게이션)
 * - 탭 전환 시스템
 */
class ToolbarManager(
    private val toolbarView: ViewGroup,
    private val viewModel: EditorViewModel
) {

    // Toolbar Buttons
    private lateinit var btnBold: Button
    private lateinit var btnItalic: Button
    private lateinit var spinnerFontSize: Spinner
    private lateinit var btnAlignLeft: Button
    private lateinit var btnAlignCenter: Button
    private lateinit var btnAlignRight: Button

    /**
     * HOME 탭 설정
     */
    fun setupHomeTab() {
        // Views 찾기
        btnBold = toolbarView.findViewById(R.id.btn_bold)
        btnItalic = toolbarView.findViewById(R.id.btn_italic)
        spinnerFontSize = toolbarView.findViewById(R.id.spinner_font_size)
        btnAlignLeft = toolbarView.findViewById(R.id.btn_align_left)
        btnAlignCenter = toolbarView.findViewById(R.id.btn_align_center)
        btnAlignRight = toolbarView.findViewById(R.id.btn_align_right)

        // Click Listeners 설정
        btnBold.setOnClickListener { onBoldClicked() }
        btnItalic.setOnClickListener { onItalicClicked() }
        btnAlignLeft.setOnClickListener { onAlignmentChanged(TextAlignment.LEFT) }
        btnAlignCenter.setOnClickListener { onAlignmentChanged(TextAlignment.CENTER) }
        btnAlignRight.setOnClickListener { onAlignmentChanged(TextAlignment.RIGHT) }

        // FontSize Spinner 설정
        setupFontSizeSpinner()
    }

    /**
     * FontSize Spinner 설정
     */
    private fun setupFontSizeSpinner() {
        val fontSizes = arrayOf("Small (12pt)", "Normal (14pt)", "Large (18pt)")
        val adapter = ArrayAdapter(
            toolbarView.context,
            android.R.layout.simple_spinner_item,
            fontSizes
        )
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinnerFontSize.adapter = adapter

        spinnerFontSize.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val fontSize = when (position) {
                    0 -> FontSize.SMALL
                    1 -> FontSize.NORMAL
                    2 -> FontSize.LARGE
                    else -> FontSize.NORMAL
                }
                onFontSizeChanged(fontSize)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    /**
     * Bold 버튼 클릭
     */
    private fun onBoldClicked() {
        val currentFormat = viewModel.currentFormat.value
        val newFormat = currentFormat.copy(isBold = !currentFormat.isBold)
        viewModel.applyFormat(newFormat)
    }

    /**
     * Italic 버튼 클릭
     */
    private fun onItalicClicked() {
        val currentFormat = viewModel.currentFormat.value
        val newFormat = currentFormat.copy(isItalic = !currentFormat.isItalic)
        viewModel.applyFormat(newFormat)
    }

    /**
     * FontSize 변경
     */
    private fun onFontSizeChanged(fontSize: FontSize) {
        val currentFormat = viewModel.currentFormat.value
        val newFormat = currentFormat.copy(fontSize = fontSize)
        viewModel.applyFormat(newFormat)
    }

    /**
     * Alignment 변경
     */
    private fun onAlignmentChanged(alignment: TextAlignment) {
        viewModel.applyAlignment(alignment)
    }

    /**
     * 서식 상태 업데이트 (버튼 하이라이트)
     */
    fun updateFormatState(format: SimpleTextFormat) {
        // Bold 버튼 상태
        btnBold.isSelected = format.isBold

        // Italic 버튼 상태
        btnItalic.isSelected = format.isItalic

        // FontSize Spinner 상태
        val position = when (format.fontSize) {
            FontSize.SMALL -> 0
            FontSize.NORMAL -> 1
            FontSize.LARGE -> 2
        }
        spinnerFontSize.setSelection(position)
    }

    /**
     * 정렬 상태 업데이트 (버튼 하이라이트)
     */
    fun updateAlignmentState(alignment: TextAlignment) {
        // 모든 정렬 버튼 해제
        btnAlignLeft.isSelected = false
        btnAlignCenter.isSelected = false
        btnAlignRight.isSelected = false

        // 현재 정렬 버튼 선택
        when (alignment) {
            TextAlignment.LEFT -> btnAlignLeft.isSelected = true
            TextAlignment.CENTER -> btnAlignCenter.isSelected = true
            TextAlignment.RIGHT -> btnAlignRight.isSelected = true
        }
    }
}
```

---

### 3.4 EditorViewModel

#### 3.4.1 책임

**핵심 책임**: UI 상태 관리 및 비즈니스 로직 조율

**왜 필요한가?**
- UI와 비즈니스 로직 분리
- 반응형 상태 관리 (StateFlow)
- 생명주기 독립적인 데이터 관리

#### 3.4.2 구현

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

## 4. UI 레이아웃

### 4.1 화면 구성 (MVP Phase 1)

```
┌─────────────────────────────────────────────────┐
│             Toolbar (HOME Tab)                  │
│  [B] [I] [Size▼] [⬅] [≡] [➡]                  │
├─────────────────────────────────────────────────┤
│                                                 │
│                                                 │
│           MainEditorView                        │
│           (텍스트 편집 캔버스)                     │
│                                                 │
│                                                 │
│                                                 │
│                                                 │
│                                                 │
└─────────────────────────────────────────────────┘
```

### 4.2 레이아웃 XML

#### activity_editor.xml

```xml
<?xml version="1.0" encoding="utf-8"?>
<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
    android:layout_width="match_parent"
    android:layout_height="match_parent"
    android:orientation="vertical">

    <!-- Toolbar (HOME Tab) -->
    <LinearLayout
        android:id="@+id/toolbar"
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:orientation="horizontal"
        android:padding="8dp"
        android:background="@color/toolbar_background">

        <!-- Bold Button -->
        <Button
            android:id="@+id/btn_bold"
            android:layout_width="48dp"
            android:layout_height="48dp"
            android:text="B"
            android:textStyle="bold"
            android:layout_marginEnd="4dp"/>

        <!-- Italic Button -->
        <Button
            android:id="@+id/btn_italic"
            android:layout_width="48dp"
            android:layout_height="48dp"
            android:text="I"
            android:textStyle="italic"
            android:layout_marginEnd="4dp"/>

        <!-- Font Size Spinner -->
        <Spinner
            android:id="@+id/spinner_font_size"
            android:layout_width="120dp"
            android:layout_height="48dp"
            android:layout_marginEnd="8dp"/>

        <!-- Align Left -->
        <Button
            android:id="@+id/btn_align_left"
            android:layout_width="48dp"
            android:layout_height="48dp"
            android:text="⬅"
            android:layout_marginEnd="4dp"/>

        <!-- Align Center -->
        <Button
            android:id="@+id/btn_align_center"
            android:layout_width="48dp"
            android:layout_height="48dp"
            android:text="≡"
            android:layout_marginEnd="4dp"/>

        <!-- Align Right -->
        <Button
            android:id="@+id/btn_align_right"
            android:layout_width="48dp"
            android:layout_height="48dp"
            android:text="➡"/>
    </LinearLayout>

    <!-- Main Editor View -->
    <com.docunote.ui.MainEditorView
        android:id="@+id/main_editor_view"
        android:layout_width="match_parent"
        android:layout_height="0dp"
        android:layout_weight="1"/>
</LinearLayout>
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
    participant TM as ToolbarManager
    participant VM as EditorViewModel
    participant TE as TextEditorEngine

    User->>TM: Bold 버튼 클릭
    TM->>TM: onBoldClicked()
    TM->>VM: currentFormat (read)
    VM-->>TM: SimpleTextFormat(isBold=false)

    TM->>VM: applyFormat(SimpleTextFormat(isBold=true))
    activate VM

    VM->>TE: applyFormat(format)
    VM->>VM: _currentFormat.value = format

    deactivate VM
    VM-->>TM: currentFormat (Flow)
    TM->>TM: updateFormatState(format)
    TM->>TM: btnBold.isSelected = true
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
│   ToolbarManager)                   │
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
            toolbarManager.updateFormatState(format)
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

#### 8.1.2 ToolbarManager 테스트

```kotlin
class ToolbarManagerTest {

    private lateinit var toolbarManager: ToolbarManager
    private lateinit var mockViewModel: EditorViewModel
    private lateinit var mockToolbarView: ViewGroup

    @Before
    fun setup() {
        mockViewModel = mockk(relaxed = true)
        mockToolbarView = mockk(relaxed = true)

        // Mock Button Views
        every { mockToolbarView.findViewById<Button>(R.id.btn_bold) } returns mockk(relaxed = true)
        every { mockToolbarView.findViewById<Button>(R.id.btn_italic) } returns mockk(relaxed = true)
        // ... (other buttons)

        toolbarManager = ToolbarManager(mockToolbarView, mockViewModel)
    }

    @Test
    fun `bold button click should toggle bold format`() {
        // Given
        val currentFormat = SimpleTextFormat(isBold = false)
        every { mockViewModel.currentFormat.value } returns currentFormat

        // When
        toolbarManager.onBoldClicked()  // Private, need to expose or use reflection

        // Then
        val expectedFormat = SimpleTextFormat(isBold = true)
        verify { mockViewModel.applyFormat(expectedFormat) }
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
    fun `toolbar should be displayed with HOME tab tools`() {
        // Then: 툴바의 모든 도구 버튼이 표시됨
        onView(withId(R.id.btn_bold)).check(matches(isDisplayed()))
        onView(withId(R.id.btn_italic)).check(matches(isDisplayed()))
        onView(withId(R.id.spinner_font_size)).check(matches(isDisplayed()))
        onView(withId(R.id.btn_align_left)).check(matches(isDisplayed()))
        onView(withId(R.id.btn_align_center)).check(matches(isDisplayed()))
        onView(withId(R.id.btn_align_right)).check(matches(isDisplayed()))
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
| `ToolbarManager` | 70% | 높음 |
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
- 단일 화면만 표시

**Phase 2 추가 계획**:
```kotlin
// Phase 2: PageThumbnailView 추가
class PageThumbnailView : RecyclerView {
    fun setPages(pages: List<Section>)
    fun selectPage(pageIndex: Int)
    fun updateThumbnail(pageIndex: Int, thumbnail: Bitmap)
}
```

#### 9.1.2 TabNavigator (Phase 2)

**제외 내용**:
- INSERT 탭 (손글씨, 도형 도구)
- VIEW 탭 (줌, 페이지 뷰)
- 탭 전환 시스템

**MVP 동작**:
- HOME 탭만 고정 표시
- 탭 전환 없음

**Phase 2 추가 계획**:
```kotlin
// Phase 2: TabNavigator 추가
interface TabNavigator {
    fun switchToTab(tab: ToolbarTab)
    fun observeTabChanges(): Flow<ToolbarTab>
}

enum class ToolbarTab {
    HOME, INSERT, VIEW
}
```

#### 9.1.3 고급 제스처 (Phase 2-3)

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

**현재 (MVP)**:
```
EditorActivity
├─ MainEditorView
└─ ToolbarManager
```

**Phase 2 확장**:
```
EditorActivity
├─ PageThumbnailView (좌측)
├─ MainEditorView (중앙)
└─ ToolbarManager (우측)
    ├─ TabNavigator
    └─ ToolContentView (탭별 도구)
```

#### 9.2.2 인터페이스 확장

**현재 (MVP)**:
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
1. ✅ TabNavigator (INSERT 탭 추가)
2. ✅ 입력 모드 전환 (텍스트 ↔ 손글씨)
3. ✅ PageThumbnailView (페이지 네비게이션)
4. ✅ 줌 제스처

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

2. **레이아웃 XML 작성**
   - activity_editor.xml 생성
   - MainEditorView 배치

3. **EditorActivity 기본 구조**
   - onCreate() 구현
   - View 초기화

**체크포인트**:
- [ ] MainEditorView가 화면에 흰색 배경으로 표시됨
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

#### Day 10 오전: ToolbarManager 및 서식 적용

**작업 내용**:
1. **ToolbarManager 클래스 구현**
   - HOME 탭 버튼 레이아웃
   - Click Listener 설정

2. **서식 적용 로직**
   - applyFormat() 구현
   - updateFormatState() 구현

3. **StateFlow 구독**
   - Activity에서 Flow 구독
   - UI 업데이트

**체크포인트**:
- [ ] 툴바 버튼이 표시됨
- [ ] Bold/Italic 버튼 클릭 동작
- [ ] 버튼 상태 하이라이트 표시

#### Day 10 오후: 통합 및 테스트

**작업 내용**:
1. **전체 통합**
   - Activity, View, ViewModel 연결
   - 데이터 흐름 검증

2. **테스트 작성**
   - EditorViewModel 단위 테스트
   - UI 테스트 (Espresso)

3. **버그 수정 및 최적화**
   - 렌더링 성능 확인
   - 메모리 누수 확인

**체크포인트**:
- [ ] 텍스트 입력 → 렌더링 플로우 동작
- [ ] 서식 적용 → UI 업데이트 동작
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
                    toolbarManager.updateFormatState(format)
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

**Android 문서**:
- Custom Views: https://developer.android.com/develop/ui/views/layout/custom-views/custom-drawing
- ViewModel: https://developer.android.com/topic/libraries/architecture/viewmodel
- StateFlow: https://developer.android.com/kotlin/flow/stateflow-and-sharedflow
- Canvas: https://developer.android.com/reference/android/graphics/Canvas

---

## 부록 B: MVP vs 완전 버전 비교

| 기능 | MVP Phase 1 | Phase 2 | Phase 3 (완전 버전) |
|------|-----------|---------|------------------|
| **View 구성** | MainEditorView + Toolbar | + PageThumbnailView | + 모든 UI |
| **Toolbar** | HOME 탭만 | + INSERT/VIEW 탭 | 전체 탭 + 도구 |
| **제스처** | 탭, 스크롤 | + 줌, 팬 | + 드래그 선택, 멀티터치 |
| **입력 모드** | 텍스트만 | + 손글씨 | + 도형, 이미지 |
| **성능 목표** | 30Hz+ | 60Hz | 120Hz |
| **최적화** | 기본 | 더티 렉트, 캐싱 | GPU 가속, 더블 버퍼링 |

---

## 부록 C: 재작업 리스크 평가

| 항목 | 리스크 수준 | 설명 |
|------|----------|------|
| **View 계층 확장** | 🟢 낮음 | PageThumbnailView 추가는 독립적 |
| **TabNavigator 도입** | 🟡 중간 | ToolbarManager 리팩토링 필요 |
| **제스처 시스템** | 🟢 낮음 | GestureDetector 추가만 필요 |
| **입력 모드 전환** | 🟡 중간 | MainEditorView 로직 확장 필요 |

**전체 재작업 리스크**: 🟢 낮음 (MVVM 패턴으로 UI 확장 용이)

---

**문서 종료**
