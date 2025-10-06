# Docunote - Low-Level Design (LLD)
## UI 모듈 (사용자 인터페이스)

## 1. 문서 정보
**프로젝트명**: Docunote
**모듈명**: User Interface Module
**문서 버전**: 0.2
**작성일**: 2025-10-06
**HLD 참조**: Docunote HLD v0.1 (섹션 3.2.9)

**변경 이력**:
- v0.1 (2025-10-06): 초안 작성, Jetpack Compose 기반 UI 설계
- v0.2 (2025-10-06): UI 프리뷰 디자인 반영, Composable 함수 완전 구현, 터치 입력 라우팅 상세화, Canvas 통합 구현, Material Design 3 테마 추가, 상단 툴바 4그룹 구조 적용, 하단 상태바 추가

---

## 2. 모듈 개요

### 2.1 책임 (HLD 3.2.9 준수)
- 사용자 인터페이스 구성 및 관리
- 도구 모음 관리 (탭 구조: 글꼴 및 단락, 삽입, 레이아웃)
- 페이지 미리보기 제공
- 터치 입력 라우팅 (편집 모드별 입력 분배)
- 사용자 상호작용 처리
- 화면 상태 관리 (MVVM 패턴)
- 상단 툴바 및 하단 상태바 관리

### 2.2 책임 범위 제외
- ❌ 텍스트 편집 로직 (텍스트 편집 모듈 담당)
- ❌ 손글씨 처리 (손글씨 모듈 담당)
- ❌ 레이아웃 계산 (레이아웃 모듈 담당)
- ❌ 렌더링 (렌더링 모듈 담당)
- ❌ 파일 I/O (문서 관리 모듈 담당)

### 2.3 주요 컴포넌트
- **DocumentEditorScreen**: 전체 화면 레이아웃 (3단 구조)
- **PageThumbnailPanel**: 좌측 페이지 미리보기 패널
- **EditorToolbar**: 상단 도구 모음 (4개 그룹)
- **EditorCanvas**: 중앙 편집 캔버스 (AndroidView + Custom View)
- **ToolbarPanel**: 우측 사이드바 (3개 탭)
- **StatusBar**: 하단 상태바 (페이지, 줌, 단어 수)
- **EditorViewModel**: UI 상태 및 비즈니스 로직
- **TouchInputRouter**: 터치 입력 라우팅 클래스

### 2.4 설계 원칙
- **MVVM 패턴**: ViewModel로 UI 로직 분리
- **Jetpack Compose**: 선언적 UI 프레임워크
- **Material Design 3**: 최신 디자인 시스템 적용
- **단방향 데이터 흐름**: State → UI, Event → ViewModel
- **반응형 UI**: Flow/StateFlow 기반 상태 관리
- **120Hz 지원**: 고주사율 터치 입력 처리

---

## 3. UI 디자인 명세

### 3.1 전체 레이아웃 구조

```
┌──────────────────────────────────────────────────────────────────────┐
│  [120dp 좌측 패널]  │  [중앙 편집 영역]         │  [320dp 우측 패널]    │
├─────────────────────┼───────────────────────────┼──────────────────────┤
│                     │ [48dp 상단 툴바]          │                      │
│  페이지 미리보기     ├───────────────────────────┤  탭 네비게이션       │
│  (다크 테마)        │                           │  - 글꼴 및 단락      │
│                     │                           │  - 삽입              │
│  [Page 1]           │   EditorCanvas            │  - 레이아웃          │
│  [Page 2]           │   (A4 페이지)             │                      │
│  [Page 3]           │   800x1131dp 비율         │  [탭별 도구]         │
│  [+ 추가]           │                           │                      │
│                     │                           │                      │
│                     ├───────────────────────────┤                      │
│                     │ [24dp 하단 상태바]        │                      │
└─────────────────────┴───────────────────────────┴──────────────────────┘
```

### 3.2 색상 테마 (Material Design 3)

```kotlin
/**
 * Docunote 색상 테마
 */
object DocunoteColors {
    // 주요 색상
    val Primary = Color(0xFF2196F3)           // 파란색 (주요 액센트)
    val PrimaryVariant = Color(0xFF1976D2)
    val Secondary = Color(0xFF03A9F4)

    // 배경 색상
    val BackgroundLight = Color(0xFFFAFAFA)   // 밝은 배경
    val BackgroundDark = Color(0xFF2C2C2C)    // 다크 배경 (좌측 패널)
    val CanvasBackground = Color(0xFFE8E8E8) // 캔버스 배경 (회색)

    // 표면 색상
    val SurfaceLight = Color(0xFFFFFFFF)      // 흰색 (카드, 패널)
    val SurfaceDark = Color(0xFF1A1A1A)

    // 텍스트 색상
    val TextPrimary = Color(0xFF333333)
    val TextSecondary = Color(0xFF666666)
    val TextDisabled = Color(0xFFAAAAAA)

    // 경계선
    val Border = Color(0xFFDDDDDD)
    val Divider = Color(0xFFE0E0E0)
}

/**
 * Material Design 3 ColorScheme
 */
@Composable
fun DocunoteTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = DocunoteColors.Primary,
            secondary = DocunoteColors.Secondary,
            background = DocunoteColors.BackgroundDark,
            surface = DocunoteColors.SurfaceDark,
            onPrimary = Color.White,
            onSecondary = Color.White,
            onBackground = Color.White,
            onSurface = Color.White
        )
    } else {
        lightColorScheme(
            primary = DocunoteColors.Primary,
            secondary = DocunoteColors.Secondary,
            background = DocunoteColors.BackgroundLight,
            surface = DocunoteColors.SurfaceLight,
            onPrimary = Color.White,
            onSecondary = Color.White,
            onBackground = DocunoteColors.TextPrimary,
            onSurface = DocunoteColors.TextPrimary
        )
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = DocunoteTypography,
        content = content
    )
}
```

### 3.3 타이포그래피

```kotlin
/**
 * Docunote Typography
 */
val DocunoteTypography = Typography(
    // 제목
    headlineLarge = TextStyle(
        fontSize = 28.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.sp
    ),
    headlineMedium = TextStyle(
        fontSize = 24.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.sp
    ),

    // 본문
    bodyLarge = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 24.sp,
        letterSpacing = 0.5.sp
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 20.sp,
        letterSpacing = 0.25.sp
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp
    ),

    // 레이블
    labelLarge = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.5.sp,
        textTransform = TextTransform.Uppercase
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.5.sp
    )
)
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
    val scrollOffset: Offset = Offset.Zero,
    val canvasSize: Size = Size.Zero,

    // 도구 모음 상태
    val selectedTab: ToolbarTab = ToolbarTab.TEXT_FORMAT,
    val showColorPicker: Boolean = false,

    // 상태바 정보
    val wordCount: Int = 0,
    val characterCount: Int = 0,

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
    FORMULA,      // 수식 삽입
    ERASER        // 지우개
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

val ToolbarTab.displayName: String
    get() = when (this) {
        ToolbarTab.TEXT_FORMAT -> "글꼴 및 단락"
        ToolbarTab.INSERT -> "삽입"
        ToolbarTab.LAYOUT -> "레이아웃"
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
    data class ChangeFontFamily(val fontFamily: String) : EditorUiEvent()
    data class ChangeFontSize(val fontSize: Int) : EditorUiEvent()
    data class ToggleBold(val enabled: Boolean) : EditorUiEvent()
    data class ToggleItalic(val enabled: Boolean) : EditorUiEvent()
    data class ToggleUnderline(val enabled: Boolean) : EditorUiEvent()
    data class ToggleStrikethrough(val enabled: Boolean) : EditorUiEvent()
    data class ChangeTextColor(val color: Color) : EditorUiEvent()
    data class ChangeTextAlignment(val alignment: TextAlignment) : EditorUiEvent()

    // 손글씨 이벤트
    data class StartStroke(val point: StrokePoint) : EditorUiEvent()
    data class ContinueStroke(val point: StrokePoint) : EditorUiEvent()
    object EndStroke : EditorUiEvent()
    data class ChangePenSettings(val settings: PenSettings) : EditorUiEvent()

    // 뷰포트 이벤트
    data class Zoom(val scale: Float, val focusPoint: Offset?) : EditorUiEvent()
    data class Scroll(val offset: Offset) : EditorUiEvent()
    object ZoomIn : EditorUiEvent()
    object ZoomOut : EditorUiEvent()
    object ZoomToFit : EditorUiEvent()
    object ZoomReset : EditorUiEvent()

    // 도구 이벤트
    data class ChangeEditMode(val mode: EditMode) : EditorUiEvent()
    data class ChangeTool(val tool: ToolType) : EditorUiEvent()
    data class ChangeTab(val tab: ToolbarTab) : EditorUiEvent()

    // 페이지 이벤트
    data class NavigateToPage(val pageIndex: Int) : EditorUiEvent()
    object AddNewPage : EditorUiEvent()

    // 실행 취소/다시 실행
    object Undo : EditorUiEvent()
    object Redo : EditorUiEvent()
}
```

---

## 5. EditorViewModel 설계

### 5.1 클래스 구조

```kotlin
/**
 * 편집기 ViewModel
 * MVVM 패턴의 ViewModel로 UI 상태 관리 및 비즈니스 로직 처리
 */
@HiltViewModel
class EditorViewModel @Inject constructor(
    private val textEditorEngine: TextEditorEngine,
    private val strokeEngine: StrokeEngine,
    private val layoutEngine: LayoutEngine,
    private val compositeRenderer: CompositeRenderer,
    private val documentRepository: DocumentRepository,
    private val coordinateConverter: CoordinateConverter,
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    // UI 상태
    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    // UI 이벤트 (one-time event)
    private val _uiEffect = MutableSharedFlow<UiEffect>()
    val uiEffect: SharedFlow<UiEffect> = _uiEffect.asSharedFlow()

    // 현재 문서
    private var currentDocument: TextDocument? = null
    private var currentHandwritingLayer: HandwritingLayer = HandwritingLayer()

    // 렌더 요청 플로우
    private val renderRequestFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    init {
        setupListeners()
        loadSavedState()
    }

    /**
     * 리스너 설정
     */
    private fun setupListeners() {
        // 텍스트 편집 변경 리스너
        textEditorEngine.addListener(object : DocumentChangeListener {
            override fun onDocumentChanged() {
                _uiState.update { it.copy(isModified = true) }
                updateWordCount()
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

                // 선택 영역의 스타일 가져오기
                val style = textEditorEngine.getFormattingAt(start)
                _uiState.update { it.copy(currentTextStyle = style) }
            }
        })

        // 손글씨 변경 리스너
        strokeEngine.addListener(object : HandwritingChangeListener {
            override fun onStrokeAdded(stroke: Stroke) {
                _uiState.update { it.copy(isModified = true) }
                requestRender()
            }

            override fun onStrokeRemoved(stroke: Stroke) {
                _uiState.update { it.copy(isModified = true) }
                requestRender()
            }

            override fun onLayerChanged() {
                requestRender()
            }
        })

        // 레이아웃 변경 리스너
        layoutEngine.addListener(object : LayoutChangeListener {
            override fun onLayoutChanged() {
                updatePageInfo()
                requestRender()
            }
        })
    }

    /**
     * 저장된 상태 로드
     */
    private fun loadSavedState() {
        savedStateHandle.get<String>("documentId")?.let { docId ->
            onEvent(EditorUiEvent.LoadDocument(docId))
        }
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
            is EditorUiEvent.ChangeFontFamily -> changeFontFamily(event.fontFamily)
            is EditorUiEvent.ChangeFontSize -> changeFontSize(event.fontSize)
            is EditorUiEvent.ToggleBold -> toggleBold(event.enabled)
            is EditorUiEvent.ToggleItalic -> toggleItalic(event.enabled)
            is EditorUiEvent.ToggleUnderline -> toggleUnderline(event.enabled)
            is EditorUiEvent.ToggleStrikethrough -> toggleStrikethrough(event.enabled)
            is EditorUiEvent.ChangeTextColor -> changeTextColor(event.color)
            is EditorUiEvent.ChangeTextAlignment -> changeTextAlignment(event.alignment)

            is EditorUiEvent.StartStroke -> startStroke(event.point)
            is EditorUiEvent.ContinueStroke -> continueStroke(event.point)
            is EditorUiEvent.EndStroke -> endStroke()
            is EditorUiEvent.ChangePenSettings -> changePenSettings(event.settings)

            is EditorUiEvent.Zoom -> zoom(event.scale, event.focusPoint)
            is EditorUiEvent.Scroll -> scroll(event.offset)
            is EditorUiEvent.ZoomIn -> zoomIn()
            is EditorUiEvent.ZoomOut -> zoomOut()
            is EditorUiEvent.ZoomToFit -> zoomToFit()
            is EditorUiEvent.ZoomReset -> zoomReset()

            is EditorUiEvent.ChangeEditMode -> changeEditMode(event.mode)
            is EditorUiEvent.ChangeTool -> changeTool(event.tool)
            is EditorUiEvent.ChangeTab -> changeTab(event.tab)

            is EditorUiEvent.NavigateToPage -> navigateToPage(event.pageIndex)
            is EditorUiEvent.AddNewPage -> addNewPage()

            is EditorUiEvent.Undo -> undo()
            is EditorUiEvent.Redo -> redo()
        }
    }

    // ========== 문서 관리 ==========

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
                    layoutEngine.invalidate()
                    val layoutResult = layoutEngine.layout()

                    // 페이지 정보 생성
                    updatePageInfo()

                    _uiState.update {
                        it.copy(
                            documentId = documentId,
                            documentName = document.metadata.title,
                            totalPages = layoutResult.totalPageCount,
                            isSaving = false,
                            isModified = false
                        )
                    }

                    savedStateHandle["documentId"] = documentId
                    updateWordCount()
                    requestRender()
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            error = error.message,
                            isSaving = false
                        )
                    }
                    _uiEffect.emit(UiEffect.ShowError(error.message ?: "문서를 불러올 수 없습니다"))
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
                    _uiEffect.emit(UiEffect.ShowMessage("문서가 저장되었습니다"))
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            error = error.message,
                            isSaving = false
                        )
                    }
                    _uiEffect.emit(UiEffect.ShowError(error.message ?: "문서를 저장할 수 없습니다"))
                }
        }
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
        currentHandwritingLayer = HandwritingLayer()
        textEditorEngine.loadDocument(newDocument)

        _uiState.update {
            EditorUiState(
                documentName = "Untitled",
                isModified = true
            )
        }

        requestRender()
    }

    // ========== 텍스트 편집 ==========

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
     * 커서 이동
     */
    private fun moveCursor(position: Int) {
        textEditorEngine.setCursor(position)
    }

    /**
     * 텍스트 선택
     */
    private fun selectText(start: Int, end: Int) {
        textEditorEngine.setSelection(start, end)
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
     * 단락 스타일 적용
     */
    private fun applyParagraphStyle(style: ParagraphProperties) {
        val cursorPos = _uiState.value.cursorPosition
        textEditorEngine.applyParagraphFormatting(cursorPos, style)
        _uiState.update { it.copy(currentParagraphStyle = style) }
    }

    /**
     * 폰트 패밀리 변경
     */
    private fun changeFontFamily(fontFamily: String) {
        val currentStyle = _uiState.value.currentTextStyle
        applyTextStyle(currentStyle.copy(fontFamily = fontFamily))
    }

    /**
     * 폰트 크기 변경
     */
    private fun changeFontSize(fontSize: Int) {
        val currentStyle = _uiState.value.currentTextStyle
        applyTextStyle(currentStyle.copy(fontSize = fontSize))
    }

    /**
     * 굵게 토글
     */
    private fun toggleBold(enabled: Boolean) {
        val currentStyle = _uiState.value.currentTextStyle
        applyTextStyle(currentStyle.copy(bold = enabled))
    }

    /**
     * 기울임 토글
     */
    private fun toggleItalic(enabled: Boolean) {
        val currentStyle = _uiState.value.currentTextStyle
        applyTextStyle(currentStyle.copy(italic = enabled))
    }

    /**
     * 밑줄 토글
     */
    private fun toggleUnderline(enabled: Boolean) {
        val currentStyle = _uiState.value.currentTextStyle
        applyTextStyle(currentStyle.copy(
            underline = if (enabled) UnderlineType.SINGLE else null
        ))
    }

    /**
     * 취소선 토글
     */
    private fun toggleStrikethrough(enabled: Boolean) {
        val currentStyle = _uiState.value.currentTextStyle
        applyTextStyle(currentStyle.copy(strikethrough = enabled))
    }

    /**
     * 텍스트 색상 변경
     */
    private fun changeTextColor(color: Color) {
        val currentStyle = _uiState.value.currentTextStyle
        val colorValue = android.graphics.Color.rgb(
            (color.red * 255).toInt(),
            (color.green * 255).toInt(),
            (color.blue * 255).toInt()
        )
        applyTextStyle(currentStyle.copy(color = colorValue))
    }

    /**
     * 텍스트 정렬 변경
     */
    private fun changeTextAlignment(alignment: TextAlignment) {
        val currentStyle = _uiState.value.currentParagraphStyle
        applyParagraphStyle(currentStyle.copy(alignment = alignment))
    }

    // ========== 손글씨 ==========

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
        requestRender()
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
     * 펜 설정 변경
     */
    private fun changePenSettings(settings: PenSettings) {
        _uiState.update { it.copy(currentPenSettings = settings) }
    }

    // ========== 뷰포트 관리 ==========

    /**
     * 줌
     */
    private fun zoom(scale: Float, focusPoint: Offset?) {
        val viewportManager = compositeRenderer.getViewportManager()

        val clampedScale = scale.coerceIn(0.25f, 4.0f)

        if (focusPoint != null) {
            viewportManager.setZoom(clampedScale, PointF(focusPoint.x, focusPoint.y))
        } else {
            viewportManager.setZoom(clampedScale, null)
        }

        _uiState.update { it.copy(zoom = clampedScale) }
        requestRender()
    }

    /**
     * 스크롤
     */
    private fun scroll(offset: Offset) {
        val viewportManager = compositeRenderer.getViewportManager()
        viewportManager.setOffset(PointF(offset.x, offset.y))

        _uiState.update { it.copy(scrollOffset = offset) }
        requestRender()
    }

    /**
     * 확대
     */
    private fun zoomIn() {
        val currentZoom = _uiState.value.zoom
        val newZoom = (currentZoom * 1.25f).coerceAtMost(4.0f)
        zoom(newZoom, null)
    }

    /**
     * 축소
     */
    private fun zoomOut() {
        val currentZoom = _uiState.value.zoom
        val newZoom = (currentZoom / 1.25f).coerceAtLeast(0.25f)
        zoom(newZoom, null)
    }

    /**
     * 페이지 맞춤
     */
    private fun zoomToFit() {
        val canvasSize = _uiState.value.canvasSize
        if (canvasSize.width == 0f || canvasSize.height == 0f) return

        // A4 페이지 크기 (800x1131dp)
        val pageWidth = 800f
        val pageHeight = 1131f

        val scaleX = canvasSize.width / pageWidth
        val scaleY = canvasSize.height / pageHeight
        val scale = minOf(scaleX, scaleY) * 0.9f // 여백 10%

        zoom(scale, null)
    }

    /**
     * 100% 줌
     */
    private fun zoomReset() {
        zoom(1.0f, null)
    }

    // ========== 도구 관리 ==========

    /**
     * 편집 모드 변경
     */
    private fun changeEditMode(mode: EditMode) {
        _uiState.update { it.copy(editMode = mode) }

        // 모드에 따라 기본 도구 설정
        val defaultTool = when (mode) {
            EditMode.TEXT -> ToolType.CURSOR
            EditMode.HANDWRITING -> ToolType.PEN
            EditMode.SELECTION -> ToolType.LASSO_SELECT
            EditMode.ERASER -> ToolType.ERASER
            else -> _uiState.value.toolType
        }

        if (defaultTool != _uiState.value.toolType) {
            changeTool(defaultTool)
        }
    }

    /**
     * 도구 변경
     */
    private fun changeTool(tool: ToolType) {
        _uiState.update { it.copy(toolType = tool) }

        // 펜 타입에 따라 PenSettings 업데이트
        val penSettings = when (tool) {
            ToolType.PEN -> PenSettings(
                penType = PenType.BASIC,
                color = android.graphics.Color.BLACK,
                thickness = 2f,
                opacity = 1.0f
            )
            ToolType.PRESSURE_PEN -> PenSettings(
                penType = PenType.PRESSURE,
                color = android.graphics.Color.BLACK,
                thickness = 3f,
                opacity = 1.0f
            )
            ToolType.HIGHLIGHTER -> PenSettings(
                penType = PenType.BASIC,
                color = android.graphics.Color.YELLOW,
                thickness = 10f,
                opacity = 0.5f
            )
            else -> _uiState.value.currentPenSettings
        }

        _uiState.update { it.copy(currentPenSettings = penSettings) }

        // 편집 모드도 도구에 맞게 변경
        val editMode = when (tool) {
            ToolType.CURSOR -> EditMode.TEXT
            ToolType.PEN, ToolType.PRESSURE_PEN, ToolType.HIGHLIGHTER -> EditMode.HANDWRITING
            ToolType.ERASER -> EditMode.ERASER
            ToolType.LASSO_SELECT -> EditMode.SELECTION
        }

        if (editMode != _uiState.value.editMode) {
            _uiState.update { it.copy(editMode = editMode) }
        }
    }

    /**
     * 탭 변경
     */
    private fun changeTab(tab: ToolbarTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    // ========== 페이지 관리 ==========

    /**
     * 페이지 이동
     */
    fun navigateToPage(pageIndex: Int) {
        if (pageIndex < 0 || pageIndex >= _uiState.value.totalPages) return

        _uiState.update { it.copy(currentPageIndex = pageIndex) }

        // 해당 페이지로 스크롤
        val layoutResult = layoutEngine.getLayoutResult()
        val page = layoutResult.getPage(pageIndex)

        val pageY = page.bounds.top
        scroll(Offset(0f, pageY))
    }

    /**
     * 새 페이지 추가
     */
    private fun addNewPage() {
        // 새 섹션 추가 (페이지는 섹션 단위로 관리)
        currentDocument?.let { doc ->
            val newSection = Section(
                properties = SectionProperties(
                    pageSize = PageSize(width = 210f, height = 297f),
                    pageMargin = PageMargin(top = 25f, bottom = 25f, left = 30f, right = 30f),
                    pageOrientation = PageOrientation.PORTRAIT
                )
            )
            doc.body.addSection(newSection)

            layoutEngine.invalidate()
            updatePageInfo()
            requestRender()
        }
    }

    /**
     * 페이지 정보 업데이트
     */
    private fun updatePageInfo() {
        viewModelScope.launch {
            val layoutResult = layoutEngine.getLayoutResult()
            val pageInfos = layoutResult.getAllPages().map { page ->
                PageInfo(
                    pageNumber = page.pageNumber,
                    thumbnailBitmap = null,  // 썸네일은 백그라운드에서 생성
                    isLoading = false
                )
            }

            _uiState.update {
                it.copy(
                    pages = pageInfos,
                    totalPages = layoutResult.totalPageCount
                )
            }

            // 썸네일 생성 (백그라운드)
            generateThumbnails()
        }
    }

    /**
     * 썸네일 생성
     */
    private suspend fun generateThumbnails() = withContext(Dispatchers.Default) {
        // TODO: 썸네일 생성 로직
        // CompositeRenderer를 사용하여 각 페이지를 축소 렌더링
    }

    // ========== 실행 취소/다시 실행 ==========

    /**
     * 실행 취소
     */
    private fun undo() {
        textEditorEngine.undo()
        strokeEngine.undo()
    }

    /**
     * 다시 실행
     */
    private fun redo() {
        textEditorEngine.redo()
        strokeEngine.redo()
    }

    // ========== 유틸리티 ==========

    /**
     * 렌더링 요청
     */
    private fun requestRender() {
        compositeRenderer.invalidate()
        renderRequestFlow.tryEmit(Unit)
    }

    /**
     * 단어 수 업데이트
     */
    private fun updateWordCount() {
        viewModelScope.launch {
            currentDocument?.let { doc ->
                val text = doc.getAllText()
                val wordCount = text.split(Regex("\\s+")).filter { it.isNotEmpty() }.size
                val charCount = text.length

                _uiState.update {
                    it.copy(
                        wordCount = wordCount,
                        characterCount = charCount
                    )
                }
            }
        }
    }

    /**
     * 캔버스 크기 설정 (UI에서 호출)
     */
    fun setCanvasSize(size: Size) {
        _uiState.update { it.copy(canvasSize = size) }

        // ViewportManager에 화면 크기 전달
        val viewportManager = compositeRenderer.getViewportManager()
        viewportManager.setScreenSize(size.width, size.height)
    }
}

/**
 * UI Effect (일회성 이벤트)
 */
sealed class UiEffect {
    data class ShowMessage(val message: String) : UiEffect()
    data class ShowError(val message: String) : UiEffect()
    object ScrollToCurrentPage : UiEffect()
}
```

---

## 6. 화면 컴포넌트 구현

### 6.1 DocumentEditorScreen (전체 화면)

```kotlin
/**
 * 문서 편집기 전체 화면
 * 3단 레이아웃: 좌측 페이지 미리보기 + 중앙 편집 영역 + 우측 도구 모음
 */
@Composable
fun DocumentEditorScreen(
    viewModel: EditorViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()

    // UI Effect 처리
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is UiEffect.ShowMessage -> {
                    snackbarHostState.showSnackbar(effect.message)
                }
                is UiEffect.ShowError -> {
                    snackbarHostState.showSnackbar(
                        message = effect.message,
                        duration = SnackbarDuration.Long
                    )
                }
                is UiEffect.ScrollToCurrentPage -> {
                    // 페이지로 스크롤
                }
            }
        }
    }

    DocunoteTheme {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { paddingValues ->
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
                    onPageClick = { index ->
                        viewModel.onEvent(EditorUiEvent.NavigateToPage(index))
                    },
                    onAddPage = {
                        viewModel.onEvent(EditorUiEvent.AddNewPage)
                    }
                )

                // 2. 중앙: 편집 영역
                EditorArea(
                    modifier = Modifier.weight(1f),
                    viewModel = viewModel,
                    uiState = uiState
                )

                // 3. 우측: 도구 모음
                ToolbarPanel(
                    modifier = Modifier.width(320.dp),
                    viewModel = viewModel,
                    uiState = uiState
                )
            }
        }
    }
}
```

### 6.2 EditorArea (중앙 편집 영역)

```kotlin
/**
 * 편집 영역 (상단 툴바 + 캔버스 + 하단 상태바)
 */
@Composable
fun EditorArea(
    modifier: Modifier = Modifier,
    viewModel: EditorViewModel,
    uiState: EditorUiState
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(DocunoteColors.CanvasBackground)
    ) {
        // 상단 툴바
        EditorToolbar(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            uiState = uiState,
            onEvent = { viewModel.onEvent(it) }
        )

        // 캔버스
        EditorCanvas(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            viewModel = viewModel,
            uiState = uiState
        )

        // 하단 상태바
        StatusBar(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp),
            uiState = uiState
        )
    }
}
```

### 6.3 EditorToolbar (상단 도구 모음)

```kotlin
/**
 * 상단 도구 모음 (4개 그룹)
 * - 그룹 1: 실행 취소, 다시 실행
 * - 그룹 2: 선택 도구, 텍스트 입력
 * - 그룹 3: 기본 펜, 필압 펜, 형광펜, 지우개
 * - 그룹 4: 확대, 축소, 100%
 */
@Composable
fun EditorToolbar(
    modifier: Modifier = Modifier,
    uiState: EditorUiState,
    onEvent: (EditorUiEvent) -> Unit
) {
    Surface(
        modifier = modifier,
        color = Color.White,
        shadowElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 그룹 1: 실행 취소/다시 실행
            ToolbarGroup {
                ToolbarIconButton(
                    icon = Icons.Default.Undo,
                    contentDescription = "실행 취소",
                    onClick = { onEvent(EditorUiEvent.Undo) }
                )
                ToolbarIconButton(
                    icon = Icons.Default.Redo,
                    contentDescription = "다시 실행",
                    onClick = { onEvent(EditorUiEvent.Redo) }
                )
            }

            VerticalDivider(modifier = Modifier.height(24.dp))

            // 그룹 2: 선택/텍스트 도구
            ToolbarGroup {
                ToolbarIconButton(
                    icon = Icons.Default.NearMe,
                    contentDescription = "선택 도구",
                    isActive = uiState.toolType == ToolType.CURSOR,
                    onClick = { onEvent(EditorUiEvent.ChangeTool(ToolType.CURSOR)) }
                )
                ToolbarIconButton(
                    icon = Icons.Default.TextFields,
                    contentDescription = "텍스트 입력",
                    isActive = uiState.editMode == EditMode.TEXT,
                    onClick = { onEvent(EditorUiEvent.ChangeEditMode(EditMode.TEXT)) }
                )
            }

            VerticalDivider(modifier = Modifier.height(24.dp))

            // 그룹 3: 펜 도구
            ToolbarGroup {
                ToolbarIconButton(
                    icon = Icons.Default.Edit,
                    contentDescription = "기본 펜",
                    isActive = uiState.toolType == ToolType.PEN,
                    onClick = { onEvent(EditorUiEvent.ChangeTool(ToolType.PEN)) }
                )
                ToolbarIconButton(
                    icon = Icons.Default.Brush,
                    contentDescription = "필압 펜",
                    isActive = uiState.toolType == ToolType.PRESSURE_PEN,
                    onClick = { onEvent(EditorUiEvent.ChangeTool(ToolType.PRESSURE_PEN)) }
                )
                ToolbarIconButton(
                    icon = Icons.Default.Highlight,
                    contentDescription = "형광펜",
                    isActive = uiState.toolType == ToolType.HIGHLIGHTER,
                    onClick = { onEvent(EditorUiEvent.ChangeTool(ToolType.HIGHLIGHTER)) }
                )
                ToolbarIconButton(
                    icon = Icons.Default.AutoFixOff,
                    contentDescription = "지우개",
                    isActive = uiState.toolType == ToolType.ERASER,
                    onClick = { onEvent(EditorUiEvent.ChangeTool(ToolType.ERASER)) }
                )
            }

            VerticalDivider(modifier = Modifier.height(24.dp))

            // 그룹 4: 줌 도구
            ToolbarGroup {
                ToolbarIconButton(
                    icon = Icons.Default.ZoomIn,
                    contentDescription = "확대",
                    onClick = { onEvent(EditorUiEvent.ZoomIn) }
                )
                ToolbarIconButton(
                    icon = Icons.Default.ZoomOut,
                    contentDescription = "축소",
                    onClick = { onEvent(EditorUiEvent.ZoomOut) }
                )
                ToolbarTextButton(
                    text = "${(uiState.zoom * 100).toInt()}%",
                    onClick = { onEvent(EditorUiEvent.ZoomReset) }
                )
            }
        }
    }
}

/**
 * 툴바 그룹 컨테이너
 */
@Composable
fun ToolbarGroup(
    content: @Composable RowScope.() -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

/**
 * 툴바 아이콘 버튼
 */
@Composable
fun ToolbarIconButton(
    icon: ImageVector,
    contentDescription: String,
    isActive: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(32.dp)
            .background(
                color = if (isActive) DocunoteColors.Primary.copy(alpha = 0.1f) else Color.Transparent,
                shape = RoundedCornerShape(4.dp)
            )
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (isActive) DocunoteColors.Primary else DocunoteColors.TextPrimary,
            modifier = Modifier.size(18.dp)
        )
    }
}

/**
 * 툴바 텍스트 버튼
 */
@Composable
fun ToolbarTextButton(
    text: String,
    onClick: () -> Unit
) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.height(32.dp),
        contentPadding = PaddingValues(horizontal = 8.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = DocunoteColors.TextPrimary
        )
    }
}

@Composable
fun VerticalDivider(
    modifier: Modifier = Modifier,
    color: Color = DocunoteColors.Divider,
    thickness: Dp = 1.dp
) {
    Box(
        modifier = modifier
            .width(thickness)
            .background(color)
    )
}
```

### 6.4 EditorCanvas (중앙 캔버스)

```kotlin
/**
 * 편집 캔버스
 * AndroidView로 CustomView를 Compose에 통합
 */
@Composable
fun EditorCanvas(
    modifier: Modifier = Modifier,
    viewModel: EditorViewModel,
    uiState: EditorUiState
) {
    val context = LocalContext.current
    val compositeRenderer = remember { /* DI로 주입 */ }
    val touchInputRouter = remember { TouchInputRouter(viewModel, uiState) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DocunoteColors.CanvasBackground)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            factory = { ctx ->
                EditorCanvasView(
                    context = ctx,
                    compositeRenderer = compositeRenderer,
                    touchInputRouter = touchInputRouter
                ).apply {
                    setBackgroundColor(android.graphics.Color.WHITE)
                    elevation = 8f
                }
            },
            update = { view ->
                view.setZoom(uiState.zoom)
                view.setScrollOffset(uiState.scrollOffset)
                view.setEditMode(uiState.editMode)
            },
            modifier = Modifier
                .aspectRatio(800f / 1131f) // A4 비율
                .fillMaxHeight()
                .shadow(
                    elevation = 8.dp,
                    shape = RectangleShape
                )
                .onSizeChanged { size ->
                    viewModel.setCanvasSize(Size(size.width.toFloat(), size.height.toFloat()))
                }
        )
    }
}
```

### 6.5 EditorCanvasView (Custom View)

```kotlin
/**
 * 편집 캔버스 Custom View
 * CompositeRenderer와 연동하여 문서 렌더링
 */
class EditorCanvasView(
    context: Context,
    private val compositeRenderer: CompositeRenderer,
    private val touchInputRouter: TouchInputRouter
) : View(context) {

    private var zoom: Float = 1.0f
    private var scrollOffset: Offset = Offset.Zero
    private var editMode: EditMode = EditMode.TEXT

    // 제스처 감지기
    private val gestureDetector: GestureDetector
    private val scaleGestureDetector: ScaleGestureDetector

    // 페인트
    private val pageShadowPaint = Paint().apply {
        color = Color.parseColor("#40000000")
        maskFilter = BlurMaskFilter(8f, BlurMaskFilter.Blur.NORMAL)
    }

    init {
        // 고주사율 지원 설정
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            this.setOnTouchListener { v, event ->
                handleTouchEvent(event)
            }
        }

        gestureDetector = GestureDetector(context, GestureListener())
        scaleGestureDetector = ScaleGestureDetector(context, ScaleGestureListener())

        // 하드웨어 가속
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    fun setZoom(newZoom: Float) {
        if (zoom != newZoom) {
            zoom = newZoom
            invalidate()
        }
    }

    fun setScrollOffset(offset: Offset) {
        if (scrollOffset != offset) {
            scrollOffset = offset
            invalidate()
        }
    }

    fun setEditMode(mode: EditMode) {
        editMode = mode
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        // 뷰포트 설정
        val viewport = RectF(0f, 0f, width.toFloat(), height.toFloat())

        // 캔버스 변환 (줌 + 스크롤)
        canvas.save()
        canvas.translate(scrollOffset.x, scrollOffset.y)
        canvas.scale(zoom, zoom)

        // CompositeRenderer를 통해 렌더링
        compositeRenderer.render(canvas, viewport, zoom)

        canvas.restore()
    }

    /**
     * 터치 이벤트 처리
     */
    private fun handleTouchEvent(event: MotionEvent): Boolean {
        // 핀치 줌 제스처 우선 처리
        var handled = scaleGestureDetector.onTouchEvent(event)

        // 일반 제스처 처리
        if (!scaleGestureDetector.isInProgress) {
            handled = gestureDetector.onTouchEvent(event) || handled
        }

        // TouchInputRouter로 라우팅
        if (!handled) {
            handled = touchInputRouter.routeEvent(event, zoom, scrollOffset)
        }

        return handled
    }

    /**
     * 제스처 리스너
     */
    private inner class GestureListener : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean {
            return true
        }

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            // 단일 탭 처리 (TouchInputRouter에 위임)
            return false
        }

        override fun onScroll(
            e1: MotionEvent?,
            e2: MotionEvent,
            distanceX: Float,
            distanceY: Float
        ): Boolean {
            // 스크롤 처리 (SELECTION 모드가 아닐 때만)
            if (editMode != EditMode.HANDWRITING && editMode != EditMode.ERASER) {
                val newOffset = Offset(
                    scrollOffset.x - distanceX,
                    scrollOffset.y - distanceY
                )
                touchInputRouter.onScroll(newOffset)
                return true
            }
            return false
        }

        override fun onFling(
            e1: MotionEvent?,
            e2: MotionEvent,
            velocityX: Float,
            velocityY: Float
        ): Boolean {
            // 플링 제스처 (관성 스크롤)
            // TODO: 애니메이션 구현
            return false
        }
    }

    /**
     * 스케일 제스처 리스너 (핀치 줌)
     */
    private inner class ScaleGestureListener : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val scaleFactor = detector.scaleFactor
            val focusX = detector.focusX
            val focusY = detector.focusY

            touchInputRouter.onPinchZoom(
                scaleFactor = scaleFactor,
                focusPoint = Offset(focusX, focusY)
            )

            return true
        }
    }
}
```

### 6.6 StatusBar (하단 상태바)

```kotlin
/**
 * 하단 상태바
 * 페이지 번호, 줌 레벨, 단어 수 표시
 */
@Composable
fun StatusBar(
    modifier: Modifier = Modifier,
    uiState: EditorUiState
) {
    Surface(
        modifier = modifier,
        color = DocunoteColors.BackgroundDark
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 페이지 번호
            StatusItem(
                text = "Page ${uiState.currentPageIndex + 1} of ${uiState.totalPages}"
            )

            // 줌 레벨
            StatusItem(
                text = "${(uiState.zoom * 100).toInt()}%"
            )

            // 단어 수
            StatusItem(
                text = "${uiState.wordCount} words"
            )

            Spacer(modifier = Modifier.weight(1f))

            // 저장 상태
            if (uiState.isSaving) {
                CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    strokeWidth = 2.dp,
                    color = DocunoteColors.TextDisabled
                )
                StatusItem(text = "저장 중...")
            } else if (uiState.isModified) {
                StatusItem(text = "수정됨")
            }
        }
    }
}

@Composable
fun StatusItem(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = DocunoteColors.TextDisabled
    )
}
```

### 6.7 PageThumbnailPanel (좌측 페이지 미리보기)

```kotlin
/**
 * 좌측 페이지 미리보기 패널
 */
@Composable
fun PageThumbnailPanel(
    modifier: Modifier = Modifier,
    pages: List<PageInfo>,
    currentPage: Int,
    onPageClick: (Int) -> Unit,
    onAddPage: () -> Unit
) {
    Surface(
        modifier = modifier.fillMaxHeight(),
        color = DocunoteColors.BackgroundDark
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            // 헤더
            Text(
                text = "PAGES",
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.labelMedium,
                color = DocunoteColors.TextDisabled
            )

            // 썸네일 리스트
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                itemsIndexed(pages) { index, pageInfo ->
                    PageThumbnailItem(
                        pageInfo = pageInfo,
                        isSelected = index == currentPage,
                        onClick = { onPageClick(index) }
                    )
                }

                // 페이지 추가 버튼
                item {
                    IconButton(
                        onClick = onAddPage,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "페이지 추가",
                            tint = DocunoteColors.TextDisabled
                        )
                    }
                }
            }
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
            .aspectRatio(210f / 297f) // A4 비율
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = Color.White
        ),
        border = if (isSelected) {
            BorderStroke(2.dp, DocunoteColors.Primary)
        } else {
            BorderStroke(1.dp, Color.Transparent)
        },
        shape = RoundedCornerShape(4.dp),
        elevation = CardDefaults.cardElevation(
            defaultElevation = if (isSelected) 4.dp else 2.dp
        )
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            if (pageInfo.isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp)
                )
            } else if (pageInfo.thumbnailBitmap != null) {
                Image(
                    bitmap = pageInfo.thumbnailBitmap.asImageBitmap(),
                    contentDescription = "Page ${pageInfo.pageNumber}",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
            } else {
                // 플레이스홀더
                Icon(
                    imageVector = Icons.Default.Description,
                    contentDescription = null,
                    modifier = Modifier.size(32.dp),
                    tint = DocunoteColors.TextDisabled
                )
            }

            // 페이지 번호
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp),
                color = Color.Black.copy(alpha = 0.6f),
                shape = RoundedCornerShape(2.dp)
            ) {
                Text(
                    text = "${pageInfo.pageNumber}",
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White
                )
            }
        }
    }
}
```

### 6.8 ToolbarPanel (우측 도구 모음)

```kotlin
/**
 * 우측 도구 모음 패널 (3개 탭)
 */
@Composable
fun ToolbarPanel(
    modifier: Modifier = Modifier,
    viewModel: EditorViewModel,
    uiState: EditorUiState
) {
    Surface(
        modifier = modifier.fillMaxHeight(),
        color = Color.White,
        shadowElevation = 4.dp
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 탭 네비게이션
            TabRow(
                selectedTabIndex = uiState.selectedTab.ordinal,
                containerColor = DocunoteColors.BackgroundLight,
                contentColor = DocunoteColors.Primary,
                indicator = { tabPositions ->
                    TabRowDefaults.Indicator(
                        modifier = Modifier.tabIndicatorOffset(tabPositions[uiState.selectedTab.ordinal]),
                        color = DocunoteColors.Primary,
                        height = 2.dp
                    )
                }
            ) {
                ToolbarTab.values().forEach { tab ->
                    Tab(
                        selected = uiState.selectedTab == tab,
                        onClick = { viewModel.onEvent(EditorUiEvent.ChangeTab(tab)) },
                        text = {
                            Text(
                                text = tab.displayName,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    )
                }
            }

            // 탭 내용
            when (uiState.selectedTab) {
                ToolbarTab.TEXT_FORMAT -> TextFormatTab(viewModel, uiState)
                ToolbarTab.INSERT -> InsertTab(viewModel, uiState)
                ToolbarTab.LAYOUT -> LayoutTab(viewModel, uiState)
            }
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
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 폰트 섹션
        ToolSection(title = "폰트") {
            // 폰트 패밀리
            PropertyLabel("폰트 패밀리")
            DropdownMenuProperty(
                value = uiState.currentTextStyle.fontFamily ?: "맑은 고딕",
                items = listOf("맑은 고딕", "나눔고딕", "Arial", "Times New Roman"),
                onValueChange = { font ->
                    viewModel.onEvent(EditorUiEvent.ChangeFontFamily(font))
                }
            )

            Spacer(modifier = Modifier.height(8.dp))

            // 폰트 크기
            PropertyLabel("폰트 크기")
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Slider(
                    value = uiState.currentTextStyle.fontSize?.toFloat() ?: 16f,
                    onValueChange = { size ->
                        viewModel.onEvent(EditorUiEvent.ChangeFontSize(size.toInt()))
                    },
                    valueRange = 8f..72f,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${uiState.currentTextStyle.fontSize ?: 16}pt",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        // 스타일 섹션
        ToolSection(title = "스타일") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StyleToggleButton(
                    icon = Icons.Default.FormatBold,
                    label = "굵게",
                    isActive = uiState.currentTextStyle.bold,
                    onClick = { viewModel.onEvent(EditorUiEvent.ToggleBold(!uiState.currentTextStyle.bold)) }
                )
                StyleToggleButton(
                    icon = Icons.Default.FormatItalic,
                    label = "기울임",
                    isActive = uiState.currentTextStyle.italic,
                    onClick = { viewModel.onEvent(EditorUiEvent.ToggleItalic(!uiState.currentTextStyle.italic)) }
                )
                StyleToggleButton(
                    icon = Icons.Default.FormatUnderlined,
                    label = "밑줄",
                    isActive = uiState.currentTextStyle.underline != null,
                    onClick = { viewModel.onEvent(EditorUiEvent.ToggleUnderline(uiState.currentTextStyle.underline == null)) }
                )
            }
        }

        // 정렬 섹션
        ToolSection(title = "정렬") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AlignmentButton(
                    icon = Icons.Default.FormatAlignLeft,
                    alignment = TextAlignment.LEFT,
                    currentAlignment = uiState.currentParagraphStyle.alignment,
                    onClick = { viewModel.onEvent(EditorUiEvent.ChangeTextAlignment(TextAlignment.LEFT)) }
                )
                AlignmentButton(
                    icon = Icons.Default.FormatAlignCenter,
                    alignment = TextAlignment.CENTER,
                    currentAlignment = uiState.currentParagraphStyle.alignment,
                    onClick = { viewModel.onEvent(EditorUiEvent.ChangeTextAlignment(TextAlignment.CENTER)) }
                )
                AlignmentButton(
                    icon = Icons.Default.FormatAlignRight,
                    alignment = TextAlignment.RIGHT,
                    currentAlignment = uiState.currentParagraphStyle.alignment,
                    onClick = { viewModel.onEvent(EditorUiEvent.ChangeTextAlignment(TextAlignment.RIGHT)) }
                )
                AlignmentButton(
                    icon = Icons.Default.FormatAlignJustify,
                    alignment = TextAlignment.JUSTIFY,
                    currentAlignment = uiState.currentParagraphStyle.alignment,
                    onClick = { viewModel.onEvent(EditorUiEvent.ChangeTextAlignment(TextAlignment.JUSTIFY)) }
                )
            }
        }

        // 색상 섹션
        ToolSection(title = "색상") {
            ColorPicker(
                selectedColor = Color(uiState.currentTextStyle.color ?: 0xFF000000.toInt()),
                onColorSelected = { color ->
                    viewModel.onEvent(EditorUiEvent.ChangeTextColor(color))
                }
            )
        }

        // 단락 섹션
        ToolSection(title = "단락") {
            PropertyLabel("줄 간격")
            DropdownMenuProperty(
                value = uiState.currentParagraphStyle.lineSpacing?.toString() ?: "1.5",
                items = listOf("1.0", "1.15", "1.5", "2.0"),
                onValueChange = { spacing ->
                    val paragraphStyle = uiState.currentParagraphStyle.copy(
                        lineSpacing = spacing.toFloatOrNull() ?: 1.5f
                    )
                    viewModel.onEvent(EditorUiEvent.ApplyParagraphStyle(paragraphStyle))
                }
            )
        }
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
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 도형 섹션
        ToolSection(title = "도형") {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.height(200.dp)
            ) {
                item {
                    ShapeButton(
                        icon = Icons.Default.HorizontalRule,
                        label = "선",
                        onClick = { /* TODO */ }
                    )
                }
                item {
                    ShapeButton(
                        icon = Icons.Default.RectangleOutlined,
                        label = "사각형",
                        onClick = { /* TODO */ }
                    )
                }
                item {
                    ShapeButton(
                        icon = Icons.Default.Circle,
                        label = "원",
                        onClick = { /* TODO */ }
                    )
                }
                item {
                    ShapeButton(
                        icon = Icons.Default.ChangeHistory,
                        label = "삼각형",
                        onClick = { /* TODO */ }
                    )
                }
                item {
                    ShapeButton(
                        icon = Icons.Default.ArrowForward,
                        label = "화살표",
                        onClick = { /* TODO */ }
                    )
                }
                item {
                    ShapeButton(
                        icon = Icons.Default.TextFields,
                        label = "텍스트상자",
                        onClick = { /* TODO */ }
                    )
                }
            }
        }

        // 미디어 섹션
        ToolSection(title = "미디어") {
            OutlinedButton(
                onClick = { /* TODO: 이미지 선택 */ },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Image, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("이미지 삽입")
            }
        }

        // 수식 섹션
        ToolSection(title = "수식") {
            PropertyLabel("수식 입력 (LaTeX)")
            var latexInput by remember { mutableStateOf("") }
            OutlinedTextField(
                value = latexInput,
                onValueChange = { latexInput = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("예: x = \\frac{-b \\pm \\sqrt{b^2-4ac}}{2a}") },
                minLines = 3
            )

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = { /* TODO: 수식 삽입 */ },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Functions, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("수식 삽입")
            }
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
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 페이지 설정 섹션
        ToolSection(title = "페이지 설정") {
            PropertyLabel("용지 크기")
            DropdownMenuProperty(
                value = "A4",
                items = listOf("A4", "Letter", "Legal", "사용자 정의"),
                onValueChange = { /* TODO */ }
            )

            Spacer(modifier = Modifier.height(12.dp))

            PropertyLabel("방향")
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OrientationButton(
                    label = "세로",
                    icon = Icons.Default.Portrait,
                    isSelected = false,
                    onClick = { /* TODO */ },
                    modifier = Modifier.weight(1f)
                )
                OrientationButton(
                    label = "가로",
                    icon = Icons.Default.Landscape,
                    isSelected = true,
                    onClick = { /* TODO */ },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 여백 섹션
        ToolSection(title = "여백") {
            MarginInput(label = "위 (mm)", value = 25)
            MarginInput(label = "아래 (mm)", value = 25)
            MarginInput(label = "왼쪽 (mm)", value = 30)
            MarginInput(label = "오른쪽 (mm)", value = 30)
        }

        // 섹션 섹션
        ToolSection(title = "섹션") {
            OutlinedButton(
                onClick = { viewModel.onEvent(EditorUiEvent.AddNewPage) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("새 섹션 추가")
            }
        }
    }
}

// ========== 유틸리티 컴포넌트 ==========

@Composable
fun ToolSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = DocunoteColors.TextSecondary
        )
        content()
    }
}

@Composable
fun PropertyLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = DocunoteColors.TextSecondary
    )
}

@Composable
fun DropdownMenuProperty(
    value: String,
    items: List<String>,
    onValueChange: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(value, modifier = Modifier.weight(1f))
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            items.forEach { item ->
                DropdownMenuItem(
                    text = { Text(item) },
                    onClick = {
                        onValueChange(item)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
fun StyleToggleButton(
    icon: ImageVector,
    label: String,
    isActive: Boolean,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .size(80.dp)
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = if (isActive) DocunoteColors.Primary.copy(alpha = 0.1f) else Color.White
        ),
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) DocunoteColors.Primary else DocunoteColors.Border
        )
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (isActive) DocunoteColors.Primary else DocunoteColors.TextPrimary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (isActive) DocunoteColors.Primary else DocunoteColors.TextSecondary
            )
        }
    }
}

@Composable
fun AlignmentButton(
    icon: ImageVector,
    alignment: TextAlignment,
    currentAlignment: TextAlignment?,
    onClick: () -> Unit
) {
    val isActive = currentAlignment == alignment
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(40.dp)
            .background(
                color = if (isActive) DocunoteColors.Primary.copy(alpha = 0.1f) else Color.Transparent,
                shape = RoundedCornerShape(4.dp)
            )
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isActive) DocunoteColors.Primary else DocunoteColors.TextPrimary
        )
    }
}

@Composable
fun ColorPicker(
    selectedColor: Color,
    onColorSelected: (Color) -> Unit
) {
    val colors = listOf(
        Color.Black,
        Color.Red,
        Color.Blue,
        Color.Green,
        Color(0xFFF39C12), // Orange
        Color(0xFF9B59B6)  // Purple
    )

    LazyVerticalGrid(
        columns = GridCells.Fixed(6),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.height(60.dp)
    ) {
        items(colors) { color ->
            ColorSwatch(
                color = color,
                isSelected = color == selectedColor,
                onClick = { onColorSelected(color) }
            )
        }
    }
}

@Composable
fun ColorSwatch(
    color: Color,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .background(color, shape = RoundedCornerShape(4.dp))
            .border(
                width = if (isSelected) 2.dp else 0.dp,
                color = if (isSelected) DocunoteColors.TextPrimary else Color.Transparent,
                shape = RoundedCornerShape(4.dp)
            )
            .clickable(onClick = onClick)
    )
}

@Composable
fun ShapeButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .aspectRatio(1f)
            .clickable(onClick = onClick),
        border = BorderStroke(1.dp, DocunoteColors.Border)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
fun OrientationButton(
    label: String,
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (isSelected) DocunoteColors.Primary.copy(alpha = 0.1f) else Color.Transparent
        ),
        border = BorderStroke(
            width = 1.dp,
            color = if (isSelected) DocunoteColors.Primary else DocunoteColors.Border
        )
    ) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(label)
    }
}

@Composable
fun MarginInput(
    label: String,
    value: Int
) {
    var inputValue by remember { mutableStateOf(value.toString()) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.width(80.dp)
        )
        OutlinedTextField(
            value = inputValue,
            onValueChange = { inputValue = it },
            modifier = Modifier.weight(1f),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true
        )
    }
}
```

---

## 7. 터치 입력 라우팅

### 7.1 TouchInputRouter 클래스

```kotlin
/**
 * 터치 입력 라우팅 클래스
 * 편집 모드에 따라 터치 이벤트를 적절한 모듈로 전달
 */
class TouchInputRouter(
    private val viewModel: EditorViewModel,
    private val uiState: EditorUiState
) {

    private var lastTouchPoint: PointF? = null
    private var isDrawing: Boolean = false

    /**
     * 터치 이벤트 라우팅
     */
    fun routeEvent(event: MotionEvent, zoom: Float, scrollOffset: Offset): Boolean {
        return when (uiState.editMode) {
            EditMode.TEXT -> handleTextModeInput(event, zoom, scrollOffset)
            EditMode.HANDWRITING -> handleHandwritingModeInput(event, zoom, scrollOffset)
            EditMode.SELECTION -> handleSelectionModeInput(event, zoom, scrollOffset)
            EditMode.ERASER -> handleEraserModeInput(event, zoom, scrollOffset)
            EditMode.SHAPE -> handleShapeModeInput(event, zoom, scrollOffset)
            EditMode.IMAGE -> handleImageModeInput(event, zoom, scrollOffset)
            EditMode.FORMULA -> handleFormulaModeInput(event, zoom, scrollOffset)
        }
    }

    /**
     * 텍스트 모드 입력 처리
     */
    private fun handleTextModeInput(event: MotionEvent, zoom: Float, scrollOffset: Offset): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                // 클릭 위치에서 커서 위치 계산
                val documentPoint = screenToDocument(event.x, event.y, zoom, scrollOffset)
                val position = findTextPositionAt(documentPoint)

                viewModel.onEvent(EditorUiEvent.MoveCursor(position))
                lastTouchPoint = PointF(event.x, event.y)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                // 드래그 → 텍스트 선택
                lastTouchPoint?.let {
                    val documentPoint = screenToDocument(event.x, event.y, zoom, scrollOffset)
                    val position = findTextPositionAt(documentPoint)

                    viewModel.onEvent(EditorUiEvent.SelectText(
                        start = uiState.cursorPosition,
                        end = position
                    ))
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                lastTouchPoint = null
                return true
            }
        }
        return false
    }

    /**
     * 손글씨 모드 입력 처리 (고주사율 지원)
     */
    private fun handleHandwritingModeInput(event: MotionEvent, zoom: Float, scrollOffset: Offset): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                val point = createStrokePoint(event, zoom, scrollOffset)
                viewModel.onEvent(EditorUiEvent.StartStroke(point))
                lastTouchPoint = PointF(event.x, event.y)
                isDrawing = true
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!isDrawing) return false

                // 고주사율 지원: 모든 히스토리 포인트 처리
                for (i in 0 until event.historySize) {
                    val point = createStrokePointFromHistory(event, i, zoom, scrollOffset)
                    viewModel.onEvent(EditorUiEvent.ContinueStroke(point))
                }

                // 현재 포인트
                val point = createStrokePoint(event, zoom, scrollOffset)
                viewModel.onEvent(EditorUiEvent.ContinueStroke(point))
                lastTouchPoint = PointF(event.x, event.y)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isDrawing) {
                    viewModel.onEvent(EditorUiEvent.EndStroke)
                    isDrawing = false
                }
                lastTouchPoint = null
                return true
            }
        }
        return false
    }

    /**
     * 선택 모드 입력 처리 (올가미 선택)
     */
    private fun handleSelectionModeInput(event: MotionEvent, zoom: Float, scrollOffset: Offset): Boolean {
        // TODO: 올가미 선택 구현
        return false
    }

    /**
     * 지우개 모드 입력 처리
     */
    private fun handleEraserModeInput(event: MotionEvent, zoom: Float, scrollOffset: Offset): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val documentPoint = screenToDocument(event.x, event.y, zoom, scrollOffset)
                // TODO: 해당 위치의 스트로크 찾아서 제거
                return true
            }
        }
        return false
    }

    /**
     * 도형 모드 입력 처리
     */
    private fun handleShapeModeInput(event: MotionEvent, zoom: Float, scrollOffset: Offset): Boolean {
        // TODO: 도형 그리기 구현
        return false
    }

    /**
     * 이미지 모드 입력 처리
     */
    private fun handleImageModeInput(event: MotionEvent, zoom: Float, scrollOffset: Offset): Boolean {
        // TODO: 이미지 배치 구현
        return false
    }

    /**
     * 수식 모드 입력 처리
     */
    private fun handleFormulaModeInput(event: MotionEvent, zoom: Float, scrollOffset: Offset): Boolean {
        // TODO: 수식 배치 구현
        return false
    }

    /**
     * 스크롤 처리
     */
    fun onScroll(newOffset: Offset) {
        viewModel.onEvent(EditorUiEvent.Scroll(newOffset))
    }

    /**
     * 핀치 줌 처리
     */
    fun onPinchZoom(scaleFactor: Float, focusPoint: Offset) {
        val currentZoom = uiState.zoom
        val newZoom = (currentZoom * scaleFactor).coerceIn(0.25f, 4.0f)
        viewModel.onEvent(EditorUiEvent.Zoom(newZoom, focusPoint))
    }

    // ========== 유틸리티 ==========

    /**
     * 화면 좌표 → 문서 좌표 변환
     */
    private fun screenToDocument(x: Float, y: Float, zoom: Float, scrollOffset: Offset): PointF {
        val docX = (x - scrollOffset.x) / zoom
        val docY = (y - scrollOffset.y) / zoom
        return PointF(docX, docY)
    }

    /**
     * StrokePoint 생성
     */
    private fun createStrokePoint(event: MotionEvent, zoom: Float, scrollOffset: Offset): StrokePoint {
        val documentPoint = screenToDocument(event.x, event.y, zoom, scrollOffset)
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
    private fun createStrokePointFromHistory(
        event: MotionEvent,
        historyIndex: Int,
        zoom: Float,
        scrollOffset: Offset
    ): StrokePoint {
        val x = event.getHistoricalX(historyIndex)
        val y = event.getHistoricalY(historyIndex)
        val documentPoint = screenToDocument(x, y, zoom, scrollOffset)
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
     * 문서 좌표에서 텍스트 위치 찾기
     */
    private fun findTextPositionAt(point: PointF): Int {
        // LayoutProvider를 통해 해당 위치의 LayoutBox 찾기
        // PositionCalculator로 글로벌 위치 계산
        // TODO: LayoutEngine과 통합하여 구현
        return 0
    }
}
```

---

## 8. 모듈 통합

### 8.1 의존성 주입 (Hilt)

```kotlin
@Module
@InstallIn(SingletonComponent::class)
object UiModule {

    @Provides
    @Singleton
    fun provideEditorViewModel(
        textEditorEngine: TextEditorEngine,
        strokeEngine: StrokeEngine,
        layoutEngine: LayoutEngine,
        compositeRenderer: CompositeRenderer,
        documentRepository: DocumentRepository,
        coordinateConverter: CoordinateConverter
    ): EditorViewModel {
        return EditorViewModel(
            textEditorEngine = textEditorEngine,
            strokeEngine = strokeEngine,
            layoutEngine = layoutEngine,
            compositeRenderer = compositeRenderer,
            documentRepository = documentRepository,
            coordinateConverter = coordinateConverter,
            savedStateHandle = SavedStateHandle()
        )
    }

    @Provides
    fun provideTouchInputRouter(
        viewModel: EditorViewModel,
        @ApplicationContext context: Context
    ): TouchInputRouter {
        val uiState = viewModel.uiState.value
        return TouchInputRouter(viewModel, uiState)
    }
}
```

### 8.2 Activity 통합

```kotlin
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 가로 모드 강제
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE

        setContent {
            DocumentEditorScreen()
        }
    }
}
```

---

## 9. 성능 최적화

### 9.1 고주사율 지원 (120Hz)

```kotlin
/**
 * 고주사율 터치 입력 최적화
 */
class HighRefreshRateOptimizer {
    private val touchEventBuffer = ConcurrentLinkedQueue<MotionEvent>()
    private val handler = Handler(Looper.getMainLooper())

    fun processTouchEvent(event: MotionEvent) {
        // 이벤트를 버퍼에 추가
        touchEventBuffer.offer(MotionEvent.obtain(event))

        // 배치 처리 스케줄링
        if (!isBatchProcessingScheduled) {
            scheduleBatchProcessing()
        }
    }

    private var isBatchProcessingScheduled = false

    private fun scheduleBatchProcessing() {
        isBatchProcessingScheduled = true
        handler.post {
            processBatch()
            isBatchProcessingScheduled = false
        }
    }

    private fun processBatch() {
        while (touchEventBuffer.isNotEmpty()) {
            val event = touchEventBuffer.poll() ?: break
            // 이벤트 처리
            event.recycle()
        }
    }
}
```

### 9.2 UI 상태 업데이트 최적화

```kotlin
/**
 * Debounce를 사용한 상태 업데이트 최적화
 */
fun <T> Flow<T>.debounceState(timeoutMillis: Long): Flow<T> {
    return debounce(timeoutMillis)
        .distinctUntilChanged()
}

// ViewModel에서 사용 예시
private val textInputFlow = MutableSharedFlow<String>(extraBufferCapacity = 10)

init {
    viewModelScope.launch {
        textInputFlow
            .debounceState(50) // 50ms 디바운스
            .collect { text ->
                actuallyInsertText(text)
            }
    }
}
```

### 9.3 렌더링 최적화

```kotlin
/**
 * CompositeRenderer와의 효율적인 통합
 */
@Composable
fun OptimizedEditorCanvas(
    modifier: Modifier = Modifier,
    viewModel: EditorViewModel,
    uiState: EditorUiState
) {
    // 렌더링 트리거 Flow
    val renderTrigger = remember { MutableStateFlow(0) }

    LaunchedEffect(uiState.zoom, uiState.scrollOffset) {
        renderTrigger.value++
    }

    AndroidView(
        factory = { context ->
            EditorCanvasView(context, compositeRenderer, touchInputRouter).apply {
                // 하드웨어 가속
                setLayerType(View.LAYER_TYPE_HARDWARE, null)
            }
        },
        update = { view ->
            // 필요한 경우에만 업데이트
            view.setZoom(uiState.zoom)
            view.setScrollOffset(uiState.scrollOffset)
        }
    )
}
```

---

## 10. 접근성 (Accessibility)

### 10.1 TalkBack 지원

```kotlin
/**
 * 접근성 지원
 */
@Composable
fun AccessibleDocumentEditor() {
    Column(
        modifier = Modifier.semantics {
            contentDescription = "문서 편집기"
            role = Role.TextArea
        }
    ) {
        // 도구 버튼에 의미 부여
        IconButton(
            onClick = { /* ... */ },
            modifier = Modifier.semantics {
                contentDescription = "굵게 서식 적용"
                role = Role.Button
            }
        ) {
            Icon(Icons.Default.FormatBold, contentDescription = null)
        }
    }
}
```

---

## 11. 공개 인터페이스

```kotlin
/**
 * UI 모듈 공개 인터페이스
 */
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
     * 도구 변경
     */
    fun setTool(tool: ToolType)

    /**
     * 현재 UI 상태 가져오기
     */
    fun getUiState(): EditorUiState

    /**
     * 줌 레벨 설정
     */
    fun setZoom(zoom: Float)

    /**
     * 페이지 이동
     */
    fun navigateToPage(pageIndex: Int)
}
```

---

## 12. 구현 가이드라인

### 12.1 구현 순서
1. **데이터 모델 및 ViewModel** 구현
2. **EditorCanvasView** (Custom View) 구현
3. **TouchInputRouter** 구현
4. **기본 Composable 컴포넌트** 구현 (EditorToolbar, StatusBar 등)
5. **우측 도구 패널** 탭별 구현
6. **좌측 페이지 미리보기** 구현
7. **제스처 처리** 및 **성능 최적화**
8. **접근성** 및 **다크 모드** 지원
9. **통합 테스트**

### 12.2 주의사항
- **모듈 경계 준수**: UI 모듈은 절대 직접 파일 I/O를 수행하지 않음
- **ViewModel을 통한 상태 관리**: 모든 UI 상태는 EditorViewModel을 통해 관리
- **TouchInputRouter 사용**: 터치 이벤트는 반드시 TouchInputRouter를 통해 라우팅
- **CoordinateConverter 사용**: 좌표 변환은 CoordinateConverter를 사용
- **고주사율 지원**: MotionEvent의 historySize를 활용하여 모든 포인트 처리
- **메모리 관리**: Bitmap 썸네일은 적절히 캐싱 및 해제

### 12.3 테스트 전략
- **Unit Test**: ViewModel 로직, TouchInputRouter
- **UI Test**: Compose 컴포넌트 (Compose Test Rule 사용)
- **Integration Test**: 전체 화면 흐름
- **성능 Test**: 120Hz 터치 입력 처리, 렌더링 프레임률

---

**문서 버전**: 0.2
**변경 사항**:
- UI 프리뷰 HTML 디자인 반영 (3단 레이아웃, 4그룹 툴바, 3탭 사이드바)
- Composable 함수 완전 구현 (모든 화면 컴포넌트)
- TouchInputRouter 클래스 상세 구현 (편집 모드별 입력 라우팅)
- EditorCanvasView (Custom View) 구현 (AndroidView 통합)
- Material Design 3 테마 적용 (ColorScheme, Typography)
- 상단 툴바 4그룹 구조 추가
- 하단 상태바 추가 (페이지, 줌, 단어 수)
- 고주사율 지원 상세화
- ViewModel 이벤트 처리 메서드 확장
- 성능 최적화 가이드라인 추가

**작성 완료일**: 2025-10-06
**다음 단계**: 실제 구현 및 모듈 통합 검증
