# Docunote - Low-Level Design (LLD)
## UI 모듈 (사용자 인터페이스)

## 1. 문서 정보
**프로젝트명**: Docunote
**모듈명**: User Interface Module
**문서 버전**: 0.1
**작성일**: 2025-10-06
**HLD 참조**: Docunote HLD v0.1 (섹션 3.2.9)

**변경 이력**:
- v0.1: 초안 작성, Jetpack Compose 기반 UI 설계

---

## 2. 모듈 개요

### 2.1 책임 (HLD 3.2.9 준수)
- 사용자 인터페이스 구성 및 관리
- 도구 모음 관리 (탭 구조)
- 페이지 미리보기 제공
- 터치 입력 라우팅
- 사용자 상호작용 처리
- 화면 상태 관리

### 2.2 책임 범위 제외
- ❌ 텍스트 편집 로직 (텍스트 편집 모듈 담당)
- ❌ 손글씨 처리 (손글씨 모듈 담당)
- ❌ 레이아웃 계산 (레이아웃 모듈 담당)
- ❌ 렌더링 (렌더링 모듈 담당)
- ❌ 파일 I/O (문서 관리 모듈 담당)

### 2.3 주요 컴포넌트 (HLD 명시)
- **MainEditorView**: 중앙 편집 화면
- **ToolbarManager**: 우측 사이드바 도구 모음
- **PageThumbnailView**: 좌측 페이지 미리보기
- **TabNavigator**: 탭 전환 관리
- **EditorViewModel**: UI 상태 및 비즈니스 로직
- **TouchInputRouter**: 터치 입력 라우팅

### 2.4 설계 원칙
- **MVVM 패턴**: ViewModel로 UI 로직 분리
- **Jetpack Compose**: 선언적 UI 프레임워크 사용
- **단방향 데이터 흐름**: State → UI, Event → ViewModel
- **반응형 UI**: Flow/StateFlow 기반 상태 관리
- **120Hz 지원**: 고주사율 터치 입력 처리

---

## 3. 화면 구성

### 3.1 전체 레이아웃

```
┌────────────────────────────────────────────────────────────────┐
│  Docunote - My Document                                    ⚙️  │ TopAppBar
├─────┬────────────────────────────────────────────────┬─────────┤
│     │                                                │         │
│  📄 │                                                │  [글꼴] │
│     │                                                │         │
│  📄 │           MainEditorView                       │  폰트:  │
│     │        (중앙 편집 화면)                          │  [Arial]│
│  📄 │                                                │         │
│     │                                                │  크기:  │
│     │                                                │  [14 ▼]│
│ 페이지│                                                │         │
│미리보기│                                                │  [B][I] │
│     │                                                │  [U][S] │
│  📄 │                                                │         │
│     │                                                │  정렬:  │
│  📄 │                                                │  [═][≡] │
│     │                                                │         │
│  📄 │                                                │ ─────── │
│     │                                                │ [삽입]  │
│  +  │                                                │ [레이아웃]│
└─────┴────────────────────────────────────────────────┴─────────┘
 120dp              Fill                                  280dp
```

### 3.2 화면 영역 분할

```kotlin
/**
 * 전체 화면 레이아웃
 */
@Composable
fun DocumentEditorScreen(
    viewModel: EditorViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()

    Scaffold(
        topBar = { TopAppBar(uiState, viewModel) },
        content = { paddingValues ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                // 1. 좌측: 페이지 미리보기
                PageThumbnailPanel(
                    modifier = Modifier.width(120.dp),
                    pages = uiState.pages,
                    currentPage = uiState.currentPageIndex,
                    onPageClick = { viewModel.navigateToPage(it) }
                )

                // 2. 중앙: 편집 화면
                MainEditorView(
                    modifier = Modifier.weight(1f),
                    viewModel = viewModel
                )

                // 3. 우측: 도구 모음
                ToolbarPanel(
                    modifier = Modifier.width(280.dp),
                    viewModel = viewModel
                )
            }
        }
    )
}
```

---

## 4. 데이터 모델

### 4.1 UI 상태

```kotlin
/**
 * UI 상태 (불변)
 */
data class EditorUiState(
    // 문서 상태
    val documentId: String? = null,
    val documentName: String = "Untitled",
    val isModified: Boolean = false,
    val isSaving: Boolean = false,

    // 페이지 상태
    val pages: List<PageInfo> = emptyList(),
    val currentPageIndex: Int = 0,
    val totalPages: Int = 0,

    // 편집 모드
    val editMode: EditMode = EditMode.TEXT,
    val toolType: ToolType = ToolType.CURSOR,

    // 텍스트 편집 상태
    val cursorPosition: Int = 0,
    val selectionStart: Int? = null,
    val selectionEnd: Int? = null,
    val currentTextStyle: RunProperties = RunProperties(),
    val currentParagraphStyle: ParagraphProperties = ParagraphProperties(),

    // 손글씨 편집 상태
    val currentPenSettings: PenSettings = PenSettings(),
    val isDrawing: Boolean = false,

    // 뷰포트 상태
    val zoom: Float = 1.0f,
    val scrollOffset: PointF = PointF(0f, 0f),

    // 도구 모음 상태
    val selectedTab: ToolbarTab = ToolbarTab.TEXT_FORMAT,
    val showColorPicker: Boolean = false,

    // 오류 상태
    val error: String? = null
)

/**
 * 편집 모드
 */
enum class EditMode {
    TEXT,         // 텍스트 편집
    HANDWRITING,  // 손글씨
    SELECTION,    // 선택
    SHAPE,        // 도형 삽입
    IMAGE,        // 이미지 삽입
    FORMULA       // 수식 삽입
}

/**
 * 도구 타입
 */
enum class ToolType {
    CURSOR,           // 커서 (텍스트 편집)
    PEN,              // 일반 펜
    PRESSURE_PEN,     // 필압 펜
    HIGHLIGHTER,      // 형광펜
    ERASER,           // 지우개
    LASSO_SELECT      // 올가미 선택
}

/**
 * 도구 모음 탭
 */
enum class ToolbarTab {
    TEXT_FORMAT,   // 글꼴 및 단락
    INSERT,        // 삽입
    LAYOUT         // 레이아웃
}

/**
 * 페이지 정보
 */
data class PageInfo(
    val pageNumber: Int,
    val thumbnailBitmap: Bitmap?,
    val isLoading: Boolean = false
)

/**
 * UI 이벤트
 */
sealed class EditorUiEvent {
    // 문서 이벤트
    data class LoadDocument(val documentId: String) : EditorUiEvent()
    object SaveDocument : EditorUiEvent()
    object CreateNewDocument : EditorUiEvent()

    // 텍스트 편집 이벤트
    data class InsertText(val text: String) : EditorUiEvent()
    data class DeleteText(val start: Int, val end: Int) : EditorUiEvent()
    data class MoveCursor(val position: Int) : EditorUiEvent()
    data class SelectText(val start: Int, val end: Int) : EditorUiEvent()

    // 서식 이벤트
    data class ApplyTextStyle(val style: RunProperties) : EditorUiEvent()
    data class ApplyParagraphStyle(val style: ParagraphProperties) : EditorUiEvent()

    // 손글씨 이벤트
    data class StartStroke(val point: StrokePoint) : EditorUiEvent()
    data class ContinueStroke(val point: StrokePoint) : EditorUiEvent()
    object EndStroke : EditorUiEvent()

    // 뷰포트 이벤트
    data class Zoom(val scale: Float, val focusPoint: PointF?) : EditorUiEvent()
    data class Scroll(val dx: Float, val dy: Float) : EditorUiEvent()

    // 도구 이벤트
    data class ChangeEditMode(val mode: EditMode) : EditorUiEvent()
    data class ChangeTool(val tool: ToolType) : EditorUiEvent()
    data class ChangeTab(val tab: ToolbarTab) : EditorUiEvent()

    // 페이지 이벤트
    data class NavigateToPage(val pageIndex: Int) : EditorUiEvent()
}
```

---

## 5. EditorViewModel 설계

### 5.1 클래스 구조

```kotlin
class EditorViewModel(
    private val textEditorEngine: TextEditorEngine,
    private val strokeEngine: StrokeEngine,
    private val layoutEngine: LayoutEngine,
    private val compositeRenderer: CompositeRenderer,
    private val documentRepository: DocumentRepository,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    // UI 상태
    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    // 현재 문서
    private var currentDocument: TextDocument? = null
    private var currentHandwritingLayer: HandwritingLayer = HandwritingLayer()

    init {
        // 문서 변경 리스너 등록
        textEditorEngine.addListener(object : DocumentChangeListener {
            override fun onDocumentChanged() {
                _uiState.update { it.copy(isModified = true) }
                requestRender()
            }

            override fun onCursorMoved(newPosition: Int) {
                _uiState.update { it.copy(cursorPosition = newPosition) }
            }

            override fun onSelectionChanged(start: Int, end: Int) {
                _uiState.update {
                    it.copy(
                        selectionStart = start,
                        selectionEnd = end
                    )
                }
            }
        })

        // 손글씨 변경 리스너 등록
        strokeEngine.addListener(object : HandwritingChangeListener {
            override fun onStrokeAdded(stroke: Stroke) {
                requestRender()
            }

            override fun onStrokeRemoved(stroke: Stroke) {
                requestRender()
            }

            override fun onLayerChanged() {
                requestRender()
            }
        })
    }

    /**
     * 이벤트 처리
     */
    fun onEvent(event: EditorUiEvent) {
        when (event) {
            is EditorUiEvent.LoadDocument -> loadDocument(event.documentId)
            is EditorUiEvent.SaveDocument -> saveDocument()
            is EditorUiEvent.CreateNewDocument -> createNewDocument()

            is EditorUiEvent.InsertText -> insertText(event.text)
            is EditorUiEvent.DeleteText -> deleteText(event.start, event.end)
            is EditorUiEvent.MoveCursor -> moveCursor(event.position)
            is EditorUiEvent.SelectText -> selectText(event.start, event.end)

            is EditorUiEvent.ApplyTextStyle -> applyTextStyle(event.style)
            is EditorUiEvent.ApplyParagraphStyle -> applyParagraphStyle(event.style)

            is EditorUiEvent.StartStroke -> startStroke(event.point)
            is EditorUiEvent.ContinueStroke -> continueStroke(event.point)
            is EditorUiEvent.EndStroke -> endStroke()

            is EditorUiEvent.Zoom -> zoom(event.scale, event.focusPoint)
            is EditorUiEvent.Scroll -> scroll(event.dx, event.dy)

            is EditorUiEvent.ChangeEditMode -> changeEditMode(event.mode)
            is EditorUiEvent.ChangeTool -> changeTool(event.tool)
            is EditorUiEvent.ChangeTab -> changeTab(event.tab)

            is EditorUiEvent.NavigateToPage -> navigateToPage(event.pageIndex)
        }
    }

    /**
     * 문서 로드
     */
    private fun loadDocument(documentId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }

            documentRepository.open(documentId)
                .onSuccess { document ->
                    currentDocument = document
                    textEditorEngine.loadDocument(document)

                    // 레이아웃 계산
                    val layoutResult = layoutEngine.layout()

                    // 페이지 정보 생성
                    val pageInfos = layoutResult.getAllPages().map { page ->
                        PageInfo(
                            pageNumber = page.pageNumber,
                            thumbnailBitmap = null,  // TODO: 썸네일 생성
                            isLoading = false
                        )
                    }

                    _uiState.update {
                        it.copy(
                            documentId = documentId,
                            documentName = document.metadata.title,
                            pages = pageInfos,
                            totalPages = layoutResult.totalPageCount,
                            isSaving = false,
                            isModified = false
                        )
                    }

                    requestRender()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            error = error.message,
                            isSaving = false
                        )
                    }
                }
        }
    }

    /**
     * 문서 저장
     */
    private fun saveDocument() {
        viewModelScope.launch {
            val docId = _uiState.value.documentId ?: return@launch
            val document = currentDocument ?: return@launch

            _uiState.update { it.copy(isSaving = true) }

            documentRepository.save(docId, document)
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            isModified = false
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            error = error.message,
                            isSaving = false
                        )
                    }
                }
        }
    }

    /**
     * 텍스트 삽입
     */
    private fun insertText(text: String) {
        textEditorEngine.insertText(_uiState.value.cursorPosition, text)
    }

    /**
     * 텍스트 삭제
     */
    private fun deleteText(start: Int, end: Int) {
        textEditorEngine.deleteText(start, end)
    }

    /**
     * 텍스트 스타일 적용
     */
    private fun applyTextStyle(style: RunProperties) {
        val selStart = _uiState.value.selectionStart
        val selEnd = _uiState.value.selectionEnd

        if (selStart != null && selEnd != null) {
            textEditorEngine.applyFormatting(selStart, selEnd, style)
        } else {
            // 선택 없으면 현재 스타일만 업데이트
            _uiState.update { it.copy(currentTextStyle = style) }
        }
    }

    /**
     * 손글씨 시작
     */
    private fun startStroke(point: StrokePoint) {
        strokeEngine.startStroke(point, _uiState.value.currentPenSettings)
        _uiState.update { it.copy(isDrawing = true) }
    }

    /**
     * 손글씨 계속
     */
    private fun continueStroke(point: StrokePoint) {
        strokeEngine.addPoint(point)
    }

    /**
     * 손글씨 종료
     */
    private fun endStroke() {
        val stroke = strokeEngine.endStroke()

        // HandwritingLayer에 추가
        stroke?.let {
            currentHandwritingLayer.addStroke(it)
        }

        _uiState.update { it.copy(isDrawing = false) }
    }

    /**
     * 줌
     */
    private fun zoom(scale: Float, focusPoint: PointF?) {
        val viewportManager = compositeRenderer.getViewportManager()
        viewportManager.setZoom(scale, focusPoint)

        _uiState.update { it.copy(zoom = scale) }
        requestRender()
    }

    /**
     * 스크롤
     */
    private fun scroll(dx: Float, dy: Float) {
        val viewportManager = compositeRenderer.getViewportManager()
        viewportManager.pan(dx, dy)

        _uiState.update {
            it.copy(scrollOffset = viewportManager.getOffset())
        }
        requestRender()
    }

    /**
     * 편집 모드 변경
     */
    private fun changeEditMode(mode: EditMode) {
        _uiState.update { it.copy(editMode = mode) }
    }

    /**
     * 도구 변경
     */
    private fun changeTool(tool: ToolType) {
        _uiState.update { it.copy(toolType = tool) }

        // 펜 타입에 따라 PenSettings 업데이트
        val penSettings = when (tool) {
            ToolType.PEN -> PenSettings(penType = PenType.BASIC)
            ToolType.PRESSURE_PEN -> PenSettings(penType = PenType.PRESSURE)
            ToolType.HIGHLIGHTER -> PenSettings(
                penType = PenType.BASIC,
                opacity = 0.5f,
                thickness = 10f
            )
            else -> _uiState.value.currentPenSettings
        }

        _uiState.update { it.copy(currentPenSettings = penSettings) }
    }

    /**
     * 탭 변경
     */
    private fun changeTab(tab: ToolbarTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    /**
     * 페이지 이동
     */
    fun navigateToPage(pageIndex: Int) {
        _uiState.update { it.copy(currentPageIndex = pageIndex) }

        // TODO: 해당 페이지로 스크롤
    }

    /**
     * 렌더링 요청
     */
    private fun requestRender() {
        // 렌더링은 MainEditorView에서 수행
        // 여기서는 무효화만 수행
        compositeRenderer.invalidate()
    }

    /**
     * 새 문서 생성
     */
    private fun createNewDocument() {
        val newDocument = TextDocument(
            body = Body(),
            metadata = DocumentMetadata(
                title = "Untitled",
                creator = "User"
            )
        )

        currentDocument = newDocument
        textEditorEngine.loadDocument(newDocument)

        _uiState.update {
            EditorUiState(
                documentName = "Untitled",
                isModified = true
            )
        }

        requestRender()
    }
}
```

---

## 6. MainEditorView 설계

### 6.1 Composable 구조

```kotlin
/**
 * 중앙 편집 화면
 */
@Composable
fun MainEditorView(
    modifier: Modifier = Modifier,
    viewModel: EditorViewModel
) {
    val uiState by viewModel.uiState.collectAsState()

    Box(modifier = modifier.fillMaxSize()) {
        // 1. 문서 렌더링 영역
        DocumentCanvas(
            modifier = Modifier.fillMaxSize(),
            viewModel = viewModel,
            uiState = uiState
        )

        // 2. 커서 (텍스트 모드)
        if (uiState.editMode == EditMode.TEXT && !uiState.isDrawing) {
            TextCursor(
                position = uiState.cursorPosition,
                visible = true
            )
        }

        // 3. 선택 영역 표시
        if (uiState.selectionStart != null && uiState.selectionEnd != null) {
            SelectionHighlight(
                start = uiState.selectionStart!!,
                end = uiState.selectionEnd!!
            )
        }
    }
}

/**
 * 문서 캔버스 (렌더링)
 */
@Composable
fun DocumentCanvas(
    modifier: Modifier = Modifier,
    viewModel: EditorViewModel,
    uiState: EditorUiState
) {
    val compositeRenderer = remember { /* DI로 주입 */ }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            DocumentCanvasView(context, compositeRenderer).apply {
                setOnTouchListener(TouchInputHandler(viewModel, uiState))
            }
        },
        update = { view ->
            view.setZoom(uiState.zoom)
            view.setScrollOffset(uiState.scrollOffset)
        }
    )
}

/**
 * 커스텀 캔버스 뷰 (Android View)
 */
class DocumentCanvasView(
    context: Context,
    private val compositeRenderer: CompositeRenderer
) : View(context) {

    private var zoom: Float = 1.0f
    private var scrollOffset: PointF = PointF(0f, 0f)

    fun setZoom(newZoom: Float) {
        zoom = newZoom
        invalidate()
    }

    fun setScrollOffset(offset: PointF) {
        scrollOffset = offset
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val viewport = RectF(0f, 0f, width.toFloat(), height.toFloat())
        compositeRenderer.render(canvas, viewport, zoom)
    }
}
```

### 6.2 터치 입력 처리

```kotlin
/**
 * 터치 입력 핸들러
 */
class TouchInputHandler(
    private val viewModel: EditorViewModel,
    private val uiState: EditorUiState
) : View.OnTouchListener {

    private var lastTouchPoint: PointF? = null
    private var gestureDetector: GestureDetector? = null
    private var scaleGestureDetector: ScaleGestureDetector? = null

    override fun onTouch(v: View, event: MotionEvent): Boolean {
        // 편집 모드에 따라 라우팅
        return when (uiState.editMode) {
            EditMode.TEXT -> handleTextInput(v, event)
            EditMode.HANDWRITING -> handleHandwritingInput(v, event)
            EditMode.SELECTION -> handleSelectionInput(v, event)
            else -> false
        }
    }

    /**
     * 텍스트 입력 처리
     */
    private fun handleTextInput(v: View, event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                // 클릭 위치에서 커서 위치 계산
                val documentPoint = screenToDocument(event.x, event.y)
                val position = findTextPosition(documentPoint)
                viewModel.onEvent(EditorUiEvent.MoveCursor(position))
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                // 드래그 → 텍스트 선택
                val documentPoint = screenToDocument(event.x, event.y)
                val position = findTextPosition(documentPoint)
                viewModel.onEvent(EditorUiEvent.SelectText(
                    start = uiState.cursorPosition,
                    end = position
                ))
                return true
            }
        }
        return false
    }

    /**
     * 손글씨 입력 처리
     */
    private fun handleHandwritingInput(v: View, event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                val point = createStrokePoint(event)
                viewModel.onEvent(EditorUiEvent.StartStroke(point))
                lastTouchPoint = PointF(event.x, event.y)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                // 고주사율 지원: 모든 히스토리 포인트 처리
                for (i in 0 until event.historySize) {
                    val point = createStrokePointFromHistory(event, i)
                    viewModel.onEvent(EditorUiEvent.ContinueStroke(point))
                }

                val point = createStrokePoint(event)
                viewModel.onEvent(EditorUiEvent.ContinueStroke(point))
                lastTouchPoint = PointF(event.x, event.y)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                viewModel.onEvent(EditorUiEvent.EndStroke)
                lastTouchPoint = null
                return true
            }
        }
        return false
    }

    /**
     * 선택 모드 입력 처리
     */
    private fun handleSelectionInput(v: View, event: MotionEvent): Boolean {
        // TODO: 올가미 선택 구현
        return false
    }

    /**
     * StrokePoint 생성
     */
    private fun createStrokePoint(event: MotionEvent): StrokePoint {
        val documentPoint = screenToDocument(event.x, event.y)
        val pressure = event.pressure
        val timestamp = event.eventTime

        return StrokePoint(
            x = documentPoint.x,
            y = documentPoint.y,
            pressure = pressure,
            timestamp = timestamp
        )
    }

    /**
     * 히스토리에서 StrokePoint 생성
     */
    private fun createStrokePointFromHistory(event: MotionEvent, historyIndex: Int): StrokePoint {
        val x = event.getHistoricalX(historyIndex)
        val y = event.getHistoricalY(historyIndex)
        val documentPoint = screenToDocument(x, y)
        val pressure = event.getHistoricalPressure(historyIndex)
        val timestamp = event.getHistoricalEventTime(historyIndex)

        return StrokePoint(
            x = documentPoint.x,
            y = documentPoint.y,
            pressure = pressure,
            timestamp = timestamp
        )
    }

    /**
     * 화면 좌표 → 문서 좌표
     */
    private fun screenToDocument(x: Float, y: Float): PointF {
        // ViewportManager 사용
        val viewportManager = /* DI로 주입 */
        return viewportManager.screenToDocument(PointF(x, y))
    }

    /**
     * 문서 좌표에서 텍스트 위치 찾기
     */
    private fun findTextPosition(point: PointF): Int {
        // LayoutProvider를 통해 해당 위치의 LayoutBox 찾기
        // PositionCalculator로 글로벌 위치 계산
        // TODO: 구현
        return 0
    }
}
```

---

## 7. ToolbarPanel 설계

### 7.1 도구 모음 컴포저블

```kotlin
/**
 * 우측 도구 모음
 */
@Composable
fun ToolbarPanel(
    modifier: Modifier = Modifier,
    viewModel: EditorViewModel
) {
    val uiState by viewModel.uiState.collectAsState()

    Column(modifier = modifier.fillMaxHeight()) {
        // 1. 탭 선택
        TabRow(selectedTabIndex = uiState.selectedTab.ordinal) {
            ToolbarTab.values().forEach { tab ->
                Tab(
                    selected = uiState.selectedTab == tab,
                    onClick = { viewModel.onEvent(EditorUiEvent.ChangeTab(tab)) },
                    text = { Text(tab.displayName) }
                )
            }
        }

        // 2. 탭 내용
        when (uiState.selectedTab) {
            ToolbarTab.TEXT_FORMAT -> TextFormatTab(viewModel, uiState)
            ToolbarTab.INSERT -> InsertTab(viewModel, uiState)
            ToolbarTab.LAYOUT -> LayoutTab(viewModel, uiState)
        }
    }
}

/**
 * 글꼴 및 단락 탭
 */
@Composable
fun TextFormatTab(
    viewModel: EditorViewModel,
    uiState: EditorUiState
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        // 폰트 선택
        Text("폰트", style = MaterialTheme.typography.labelMedium)
        Spacer(modifier = Modifier.height(4.dp))
        DropdownMenuButton(
            text = uiState.currentTextStyle.fontFamily ?: "Arial",
            items = listOf("Arial", "Times New Roman", "나눔고딕"),
            onItemSelected = { font ->
                viewModel.onEvent(
                    EditorUiEvent.ApplyTextStyle(
                        uiState.currentTextStyle.copy(fontFamily = font)
                    )
                )
            }
        )

        Spacer(modifier = Modifier.height(16.dp))

        // 폰트 크기
        Text("크기", style = MaterialTheme.typography.labelMedium)
        Spacer(modifier = Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Slider(
                value = uiState.currentTextStyle.fontSize?.toFloat() ?: 12f,
                onValueChange = { size ->
                    viewModel.onEvent(
                        EditorUiEvent.ApplyTextStyle(
                            uiState.currentTextStyle.copy(fontSize = size.toInt())
                        )
                    )
                },
                valueRange = 8f..72f,
                modifier = Modifier.weight(1f)
            )
            Text("${uiState.currentTextStyle.fontSize ?: 12}pt")
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 텍스트 스타일 버튼
        Text("스타일", style = MaterialTheme.typography.labelMedium)
        Spacer(modifier = Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconToggleButton(
                checked = uiState.currentTextStyle.bold,
                onCheckedChange = { bold ->
                    viewModel.onEvent(
                        EditorUiEvent.ApplyTextStyle(
                            uiState.currentTextStyle.copy(bold = bold)
                        )
                    )
                }
            ) {
                Icon(Icons.Default.FormatBold, contentDescription = "Bold")
            }

            IconToggleButton(
                checked = uiState.currentTextStyle.italic,
                onCheckedChange = { italic ->
                    viewModel.onEvent(
                        EditorUiEvent.ApplyTextStyle(
                            uiState.currentTextStyle.copy(italic = italic)
                        )
                    )
                }
            ) {
                Icon(Icons.Default.FormatItalic, contentDescription = "Italic")
            }

            IconToggleButton(
                checked = uiState.currentTextStyle.underline != null,
                onCheckedChange = { underline ->
                    viewModel.onEvent(
                        EditorUiEvent.ApplyTextStyle(
                            uiState.currentTextStyle.copy(
                                underline = if (underline) UnderlineType.SINGLE else null
                            )
                        )
                    )
                }
            ) {
                Icon(Icons.Default.FormatUnderlined, contentDescription = "Underline")
            }

            IconToggleButton(
                checked = uiState.currentTextStyle.strikethrough,
                onCheckedChange = { strike ->
                    viewModel.onEvent(
                        EditorUiEvent.ApplyTextStyle(
                            uiState.currentTextStyle.copy(strikethrough = strike)
                        )
                    )
                }
            ) {
                Icon(Icons.Default.FormatStrikethrough, contentDescription = "Strikethrough")
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 정렬
        Text("정렬", style = MaterialTheme.typography.labelMedium)
        Spacer(modifier = Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(
                onClick = {
                    viewModel.onEvent(
                        EditorUiEvent.ApplyParagraphStyle(
                            uiState.currentParagraphStyle.copy(alignment = TextAlignment.LEFT)
                        )
                    )
                }
            ) {
                Icon(Icons.Default.FormatAlignLeft, contentDescription = "Align Left")
            }

            IconButton(
                onClick = {
                    viewModel.onEvent(
                        EditorUiEvent.ApplyParagraphStyle(
                            uiState.currentParagraphStyle.copy(alignment = TextAlignment.CENTER)
                        )
                    )
                }
            ) {
                Icon(Icons.Default.FormatAlignCenter, contentDescription = "Align Center")
            }

            IconButton(
                onClick = {
                    viewModel.onEvent(
                        EditorUiEvent.ApplyParagraphStyle(
                            uiState.currentParagraphStyle.copy(alignment = TextAlignment.RIGHT)
                        )
                    )
                }
            ) {
                Icon(Icons.Default.FormatAlignRight, contentDescription = "Align Right")
            }

            IconButton(
                onClick = {
                    viewModel.onEvent(
                        EditorUiEvent.ApplyParagraphStyle(
                            uiState.currentParagraphStyle.copy(alignment = TextAlignment.JUSTIFY)
                        )
                    )
                }
            ) {
                Icon(Icons.Default.FormatAlignJustify, contentDescription = "Justify")
            }
        }

        // TODO: 색상, 줄 간격, 글머리 기호 등
    }
}

/**
 * 삽입 탭
 */
@Composable
fun InsertTab(
    viewModel: EditorViewModel,
    uiState: EditorUiState
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        // 도형 삽입
        Text("도형", style = MaterialTheme.typography.labelMedium)
        Spacer(modifier = Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(onClick = { /* TODO: 선 삽입 */ }) {
                Text("선")
            }
            Button(onClick = { /* TODO: 사각형 삽입 */ }) {
                Text("사각형")
            }
            Button(onClick = { /* TODO: 원 삽입 */ }) {
                Text("원")
            }
            Button(onClick = { /* TODO: 화살표 삽입 */ }) {
                Text("화살표")
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 이미지 삽입
        Text("이미지", style = MaterialTheme.typography.labelMedium)
        Spacer(modifier = Modifier.height(8.dp))
        Button(
            onClick = { /* TODO: 이미지 선택 */ },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Image, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("이미지 삽입")
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 수식 삽입
        Text("수식", style = MaterialTheme.typography.labelMedium)
        Spacer(modifier = Modifier.height(8.dp))
        Button(
            onClick = { /* TODO: 수식 편집기 */ },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Calculate, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("수식 삽입")
        }
    }
}

/**
 * 레이아웃 탭
 */
@Composable
fun LayoutTab(
    viewModel: EditorViewModel,
    uiState: EditorUiState
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
    ) {
        Text("페이지 설정", style = MaterialTheme.typography.labelMedium)
        Spacer(modifier = Modifier.height(8.dp))

        // TODO: 페이지 크기, 여백, 방향 설정
        Button(
            onClick = { /* TODO: 페이지 설정 다이얼로그 */ },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("페이지 설정")
        }
    }
}

/**
 * ToolbarTab 확장
 */
val ToolbarTab.displayName: String
    get() = when (this) {
        ToolbarTab.TEXT_FORMAT -> "글꼴"
        ToolbarTab.INSERT -> "삽입"
        ToolbarTab.LAYOUT -> "레이아웃"
    }
```

---

## 8. PageThumbnailPanel 설계

### 8.1 페이지 미리보기

```kotlin
/**
 * 좌측 페이지 미리보기 패널
 */
@Composable
fun PageThumbnailPanel(
    modifier: Modifier = Modifier,
    pages: List<PageInfo>,
    currentPage: Int,
    onPageClick: (Int) -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .verticalScroll(rememberScrollState())
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        pages.forEachIndexed { index, pageInfo ->
            PageThumbnailItem(
                pageInfo = pageInfo,
                isSelected = index == currentPage,
                onClick = { onPageClick(index) }
            )
        }

        // 페이지 추가 버튼
        IconButton(
            onClick = { /* TODO: 페이지 추가 */ },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Add, contentDescription = "Add Page")
        }
    }
}

/**
 * 개별 페이지 썸네일
 */
@Composable
fun PageThumbnailItem(
    pageInfo: PageInfo,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.7f)
            .clickable(onClick = onClick),
        border = if (isSelected) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        } else null
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            if (pageInfo.isLoading) {
                CircularProgressIndicator()
            } else if (pageInfo.thumbnailBitmap != null) {
                Image(
                    bitmap = pageInfo.thumbnailBitmap.asImageBitmap(),
                    contentDescription = "Page ${pageInfo.pageNumber}",
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                // 플레이스홀더
                Icon(
                    Icons.Default.Description,
                    contentDescription = null,
                    modifier = Modifier.size(48.dp)
                )
            }

            // 페이지 번호
            Text(
                text = "${pageInfo.pageNumber}",
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(4.dp),
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}
```

---

## 9. 모듈 통합

### 9.1 의존성 주입 (Hilt)

```kotlin
@Module
@InstallIn(SingletonComponent::class)
object EditorModule {

    @Provides
    @Singleton
    fun provideTextEditorEngine(): TextEditorEngine {
        return TextEditorEngine()
    }

    @Provides
    @Singleton
    fun provideStrokeEngine(): StrokeEngine {
        return StrokeEngine()
    }

    @Provides
    @Singleton
    fun provideLayoutEngine(
        textEditorEngine: TextEditorEngine,
        coordinateConverter: CoordinateConverter
    ): LayoutEngine {
        val document = textEditorEngine.getDocument()
        val pageManager = PageManager(coordinateConverter)
        val textMeasurer = AndroidTextMeasurer(/* context */)
        val lineBreaker = LineBreaker(textMeasurer)
        val paragraphLayouter = ParagraphLayouter(coordinateConverter, lineBreaker)

        return LayoutEngine(
            document = document,
            pageManager = pageManager,
            paragraphLayouter = paragraphLayouter,
            coordinateConverter = coordinateConverter
        )
    }

    @Provides
    @Singleton
    fun provideCompositeRenderer(
        layoutEngine: LayoutEngine,
        coordinateConverter: CoordinateConverter
    ): CompositeRenderer {
        val layoutProvider = LayoutEngineProvider(layoutEngine, coordinateConverter)
        val layerManager = LayerManager()
        val viewportManager = ViewportManager(/* screenWidth */, /* screenHeight */)
        val dirtyRegionTracker = DirtyRegionTracker()
        val renderCache = RenderCache()

        return CompositeRenderer(
            layoutProvider = layoutProvider,
            layerManager = layerManager,
            viewportManager = viewportManager,
            dirtyRegionTracker = dirtyRegionTracker,
            renderCache = renderCache,
            coordinateConverter = coordinateConverter
        )
    }

    @Provides
    @Singleton
    fun provideDocumentRepository(
        @ApplicationContext context: Context
    ): DocumentRepository {
        val baseDirectory = context.filesDir
        val fileManager = FileManager()
        val serializer = DocumentSerializer(
            XmlBuilder(),
            XmlParser(),
            DrawingMLConverter()
        )

        return DocumentRepositoryImpl(fileManager, serializer, baseDirectory)
    }

    @Provides
    @Singleton
    fun provideCoordinateConverter(): CoordinateConverter {
        return CoordinateConverter(dpi = 96f)
    }
}
```

### 9.2 Activity 통합

```kotlin
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            DocunoteTheme {
                DocumentEditorScreen()
            }
        }
    }
}

@Composable
fun DocunoteTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) {
        darkColorScheme()
    } else {
        lightColorScheme()
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
```

---

## 10. 성능 최적화

### 10.1 고주사율 지원 (120Hz)

```kotlin
/**
 * 고주사율 터치 입력 처리
 */
class HighRefreshRateTouchHandler : View.OnTouchListener {
    private val motionEventQueue = LinkedList<MotionEvent>()
    private val handler = Handler(Looper.getMainLooper())

    override fun onTouch(v: View, event: MotionEvent): Boolean {
        // 모든 히스토리 포인트 큐에 추가
        for (i in 0 until event.historySize) {
            val historicalEvent = MotionEvent.obtain(event)
            // ... 히스토리 포인트 처리
            motionEventQueue.offer(historicalEvent)
        }

        motionEventQueue.offer(MotionEvent.obtain(event))

        // 배치 처리
        processTouchEvents()

        return true
    }

    private fun processTouchEvents() {
        while (motionEventQueue.isNotEmpty()) {
            val event = motionEventQueue.poll() ?: break
            // 이벤트 처리
            event.recycle()
        }
    }
}
```

### 10.2 UI 상태 최적화

```kotlin
/**
 * 상태 업데이트 최적화
 */
class OptimizedEditorViewModel : EditorViewModel() {
    // Debounce를 위한 플로우
    private val textInputFlow = MutableSharedFlow<String>(extraBufferCapacity = 10)

    init {
        viewModelScope.launch {
            textInputFlow
                .debounce(50) // 50ms 디바운스
                .collect { text ->
                    actuallyInsertText(text)
                }
        }
    }

    fun insertTextOptimized(text: String) {
        textInputFlow.tryEmit(text)
    }
}
```

---

## 11. 접근성 (Accessibility)

### 11.1 TalkBack 지원

```kotlin
/**
 * 접근성 지원
 */
@Composable
fun AccessibleDocumentEditor() {
    // Semantic properties 추가
    Column(
        modifier = Modifier.semantics {
            contentDescription = "Document Editor"
            role = Role.TextArea
        }
    ) {
        // UI 구성
    }
}
```

---

## 12. 공개 인터페이스

```kotlin
interface IEditorUI {
    /**
     * 문서 로드
     */
    fun loadDocument(documentId: String)

    /**
     * 문서 저장
     */
    fun saveDocument()

    /**
     * 편집 모드 변경
     */
    fun setEditMode(mode: EditMode)

    /**
     * 현재 UI 상태 가져오기
     */
    fun getUiState(): EditorUiState
}
```

---

**문서 버전**: 0.1
**변경 사항**: 초안 작성, Jetpack Compose 기반 UI 설계 완료
**작성 완료일**: 2025-10-06
**다음 단계**: 모듈 통합 검증
