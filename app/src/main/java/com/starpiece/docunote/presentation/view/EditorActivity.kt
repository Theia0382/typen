package com.starpiece.docunote.presentation.view

import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import android.content.ClipboardManager
import android.content.ClipData
import com.starpiece.docunote.BuildConfig
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.starpiece.docunote.DocunoteApplication
import com.starpiece.docunote.R
import android.view.KeyEvent
import androidx.lifecycle.ViewModelProvider
import com.starpiece.docunote.presentation.input.InputHandlerManager
import com.starpiece.docunote.presentation.input.KeyboardShortcutManager
import com.starpiece.docunote.presentation.view.MainEditorView
import com.starpiece.docunote.presentation.view.PageThumbnailPanel
import com.starpiece.docunote.presentation.view.EditorToolbar
import com.starpiece.docunote.presentation.view.StatusBar
import com.starpiece.docunote.presentation.view.ToolbarPanel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*
import com.starpiece.docunote.presentation.manager.DocumentManager
import com.starpiece.docunote.presentation.viewmodel.CursorViewModel
import com.starpiece.docunote.presentation.viewmodel.TextInputViewModel
import com.starpiece.docunote.presentation.viewmodel.FormattingViewModel
import com.starpiece.docunote.presentation.viewmodel.ParagraphViewModel
import com.starpiece.docunote.presentation.viewmodel.RenderingViewModel
import com.starpiece.docunote.presentation.viewmodel.EditorViewModel
import com.starpiece.docunote.presentation.viewmodel.EditorViewModelFactory
import com.starpiece.docunote.presentation.viewmodel.RenderingViewModelFactory
import com.starpiece.docunote.presentation.init.EditorComponentInitializer
import com.starpiece.docunote.presentation.init.EditorViews
import com.starpiece.docunote.presentation.input.TextInputViewProvider
import com.starpiece.docunote.presentation.input.InvisibleIMEEditText
import com.starpiece.docunote.presentation.viewstate.SavingState
import com.starpiece.docunote.presentation.viewstate.EditorViewState
import com.starpiece.docunote.presentation.viewmodel.ClipboardEvent

/**
 * 메인 편집 Activity (MVP Phase 1 - 3단 레이아웃)
 *
 * 책임:
 * - 3단 레이아웃 UI 컴포넌트 생명주기 관리
 * - ViewModel 초기화 및 연결
 * - StateFlow 구독 및 UI 업데이트
 * - EditorView 인터페이스 구현 (MVP Pattern)
 * - TextInputViewProvider 인터페이스 구현 (Phase 2 개선)
 *
 * MVP Pattern:
 * - EditorView 인터페이스 구현 (View 책임)
 * - EditorPresenter를 통한 비즈니스 로직 위임
 * - Activity는 순수한 UI 업데이트만 담당
 *
 * MVP Phase 1 간소화:
 * - 단일 Activity (멀티 액티비티 없음)
 * - 3단 레이아웃 (좌측 썸네일, 중앙 편집, 우측 도구)
 * - Phase 2 컴포넌트는 기본 구조만 (PageThumbnailPanel, EditorToolbar, StatusBar)
 * - 기본 상태 복원 (Phase 2: 완전한 상태 복원)
 *
 * Phase 2 확장:
 * - PageThumbnailPanel 활성화
 * - EditorToolbar 활성화 (Undo/Redo, 줌)
 * - StatusBar 활성화 (페이지 정보, 단어 수)
 * - 완전한 상태 복원
 * - 키보드 단축키 지원
 *
 * Phase 2 재설계:
 * - TextInputViewProvider 구현 (Android 의존성 추상화)
 * - InputHandlerManager를 ViewModel에서 관리
 * - Activity는 순수 렌더링만 수행
 *
 * Clean Architecture 준수:
 * - DocunoteApplication에서 DocumentRepository 주입 (DI 준비)
 * - Presentation → Domain Layer 의존성만 유지
 *
 * 메모리 누수 방지:
 * - onDestroy()에서 리소스 해제
 * - InvisibleIMEEditText cleanup() 호출
 *
 * 사용 예시:
 * ```xml
 * <activity
 *     android:name=".presentation.ui.EditorActivity"
 *     android:exported="true">
 *     <intent-filter>
 *         <action android:name="android.intent.action.MAIN" />
 *         <category android:name="android.intent.category.LAUNCHER" />
 *     </intent-filter>
 * </activity>
 * ```
 */
class EditorActivity : AppCompatActivity(), EditorView, com.starpiece.docunote.presentation.input.TextInputViewProvider {

    // ============================================
    // Phase 3 Stage 6: 6개 Specialized ViewModels 직접 선언
    // ============================================
    // All 6 specialized ViewModels are now directly declared in EditorActivity
    // EditorViewModel aggregator pattern removed
    //
    // ViewModels:
    // 1. DocumentManager - Document I/O operations
    // 2. CursorViewModel - Cursor position and movement
    // 3. TextInputViewModel - Text input and editing
    // 4. FormattingViewModel - Text formatting operations
    // 5. ParagraphViewModel - Paragraph-level operations
    // 6. RenderingViewModel - Rendering pipeline and input modes

    // All ViewModels initialized from EditorViewModel's internal instances
    internal lateinit var documentManager: DocumentManager
    internal lateinit var cursorViewModel: CursorViewModel
    internal lateinit var textInputViewModel: TextInputViewModel
    internal lateinit var formattingViewModel: FormattingViewModel
    internal lateinit var paragraphViewModel: ParagraphViewModel
    internal lateinit var renderingViewModel: RenderingViewModel

    // Temporary EditorViewModel for legacy compatibility (Phase 3 Stage 6)
    // Used for: StateFlows (viewState, clipboardEvent, selectionStateFlow)
    // Will be removed in Phase 4 when StateFlows are migrated to specialized ViewModels
    // internal: accessible from tests
    internal lateinit var legacyViewModel: EditorViewModel

    // 상태 복원 키 (Configuration change 대응)
    private companion object {
        const val KEY_SCROLL_Y = "scrollY"
        const val KEY_KEYBOARD_VISIBLE = "keyboardVisible"
        const val TAG = "EditorActivity"
    }

    // ViewModel (Jetpack ViewModel) - DocumentRepository 주입
    // Phase 2 개선: TextInputViewProvider(this) 전달
    // DOCUNOTE-33 Phase 4: mainEditorView 전달 (Context Menu anchor)
    // internal: 단위 테스트에서 접근 가능하도록 설정
    //
    // Note: mainEditorView를 Factory에 전달해야 하므로,
    // ComponentInitializer.initialize()로 mainEditorView 초기화 후
    // ViewModel을 수동으로 초기화해야 합니다. (by viewModels 제거)
    //
    // 초기화 순서 (Stage 6 수정):
    // 1. onCreate() → ComponentInitializer.initialize() → mainEditorView 생성
    // 2. EditorViewModelFactory(mainEditorView) → Temporary EditorViewModel 생성
    // 3. Extract specialized ViewModels from temp EditorViewModel
    // 4. Initialize components with specialized ViewModels directly
    //
    // Note: EditorViewModel is created temporarily only to extract specialized ViewModels
    // This allows gradual migration without breaking existing initialization logic

    // Views (ComponentInitializer 패턴으로 초기화)
    private lateinit var views: com.starpiece.docunote.presentation.init.EditorViews
    private lateinit var mainEditorView: MainEditorView
    private lateinit var toolbarPanel: ToolbarPanel
    private lateinit var pageThumbnailPanel: PageThumbnailPanel
    private lateinit var editorToolbar: EditorToolbar
    private lateinit var statusBar: StatusBar

    // 키보드 단축키 관리 (Phase 2)
    private lateinit var keyboardShortcutManager: KeyboardShortcutManager

    // MVP Presenter
    private lateinit var presenter: EditorPresenter

    // RenderingPipeline Factory (Phase 2: Factory 패턴 도입)
    private lateinit var pipelineFactory: com.starpiece.docunote.presentation.rendering.factory.RenderingPipelineFactory

    // SAF Launchers (Storage Access Framework)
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

    // Progress Dialog
    private var progressDialog: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Edge-to-edge 레이아웃 활성화 (상태바 뒤로 그리기)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        setContentView(R.layout.activity_editor)

        // DOCUNOTE-33 Phase 4: 간소화된 초기화 (ViewModel 순환 의존성 해결)
        // 초기화 순서: Window → Basic Views → ViewModel → ToolbarPanel → Connect

        // 1. Window 설정
        setupSystemUI()

        // 2. Basic Views 초기화 (findViewById) - ToolbarPanel은 ViewModel 생성 후
        mainEditorView = findViewById(R.id.main_editor_view)
        pageThumbnailPanel = findViewById(R.id.page_thumbnail_panel)
        editorToolbar = findViewById(R.id.editor_toolbar)
        statusBar = findViewById(R.id.status_bar)
        if (BuildConfig.DEBUG) {
            Log.d("EditorActivity", "Basic views initialized")
        }

        // 3. Phase 3 Stage 6: Create temporary EditorViewModel to extract specialized ViewModels
        val app = application as DocunoteApplication
        val editorViewModelFactory = com.starpiece.docunote.presentation.viewmodel.EditorViewModelFactory(
            context = applicationContext,
            documentRepository = app.documentRepository,
            viewProvider = this,
            editorView = mainEditorView  // DOCUNOTE-33 Phase 4: Context Menu anchor
        )
        legacyViewModel = ViewModelProvider(this, editorViewModelFactory)[EditorViewModel::class.java]
        if (BuildConfig.DEBUG) {
            Log.d("EditorActivity", "Legacy EditorViewModel created for extraction")
        }

        // Extract specialized ViewModels from legacy EditorViewModel
        documentManager = legacyViewModel.documentManager
        cursorViewModel = legacyViewModel.cursorViewModel
        textInputViewModel = legacyViewModel.textInputViewModel
        formattingViewModel = legacyViewModel.formattingViewModel
        paragraphViewModel = legacyViewModel.paragraphViewModel

        // Create RenderingViewModel via Factory (uses legacyViewModel's renderingPipeline)
        val renderingViewModelFactory = com.starpiece.docunote.presentation.viewmodel.RenderingViewModelFactory(
            renderingPipeline = legacyViewModel.renderingPipeline,
            strokeEngine = legacyViewModel.strokeEngine
        )
        renderingViewModel = ViewModelProvider(this, renderingViewModelFactory)[RenderingViewModel::class.java]
        if (BuildConfig.DEBUG) {
            Log.d("EditorActivity", "All 6 specialized ViewModels extracted and initialized")
        }

        // 4. ToolbarPanel 초기화 (Phase 3 Stage 6: renderingViewModel only)
        val toolbarPanelView = findViewById<ViewGroup>(R.id.toolbar_panel)
        toolbarPanel = ToolbarPanel(toolbarPanelView, legacyViewModel, renderingViewModel)
        toolbarPanel.setupTabs()
        if (BuildConfig.DEBUG) {
            Log.d("EditorActivity", "ToolbarPanel initialized with RenderingViewModel")
        }

        // 5. EditorViews 구성
        views = EditorViews(
            mainEditorView, toolbarPanel, pageThumbnailPanel, editorToolbar, statusBar
        )
        if (BuildConfig.DEBUG) {
            Log.d("EditorActivity", "All views initialized")
        }

        // 6. Connect specialized ViewModels to Views
        mainEditorView.viewModel = legacyViewModel  // Temporary for compatibility
        mainEditorView.renderingPipeline = legacyViewModel.renderingPipeline
        if (BuildConfig.DEBUG) {
            Log.d("EditorActivity", "Legacy ViewModel connected to views (temporary)")
        }

        // Phase 3 Stage 6: MainEditorView specialized ViewModels setup
        mainEditorView.setup(
            cursor = cursorViewModel,
            rendering = renderingViewModel,
            paragraph = paragraphViewModel
        )
        if (BuildConfig.DEBUG) {
            Log.d("EditorActivity", "MainEditorView specialized ViewModels configured")
        }

        // Presenter 생성 (Phase 3 Stage 6: specialized ViewModels 사용)
        presenter = EditorPresenter(
            view = this,
            textInputViewModel = textInputViewModel,
            cursorViewModel = cursorViewModel
        )
        if (BuildConfig.DEBUG) {
            Log.d("EditorActivity", "EditorPresenter created with specialized ViewModels")
        }

        // Phase 3 Stage 6: InputHandlerManager 생성 (specialized ViewModels 사용)
        val inputHandlerManager = InputHandlerManager(
            renderingViewModel = renderingViewModel,
            textInputViewModel = textInputViewModel,
            cursorViewModel = cursorViewModel,
            viewModel = legacyViewModel,  // Temporary for ShapeDrawingHandler
            viewProvider = this
        )
        renderingViewModel.setInputHandlerManager(inputHandlerManager)
        legacyViewModel.setInputHandlerManager(inputHandlerManager)
        legacyViewModel.initInputHandlers()
        if (BuildConfig.DEBUG) {
            Log.d("EditorActivity", "InputHandlerManager initialized with specialized ViewModels (Phase 3 Stage 6)")
        }

        // MainEditorView는 ViewModel.handleTouchEvent()를 통해 InputHandlerManager에 간접 접근
        // MVVM 패턴: View → ViewModel → InputHandlerManager
        if (BuildConfig.DEBUG) {
            Log.d("EditorActivity", "InputHandlerManager ready for touch event delegation via ViewModel")
        }

        // 키보드 단축키 설정 (Phase 2 준비)
        setupKeyboardShortcuts()

        // Back 버튼 처리 설정
        setupBackPressHandler()

        // StateFlow 구독
        observeViewModel()

        // Phase 2: Factory 패턴으로 RenderingPipeline 초기화
        // Phase 3 Stage 7: 직접 의존성 주입 (ISP 준수)
        // EditorViewModel 의존성 제거 → 필요한 의존성만 전달
        pipelineFactory = com.starpiece.docunote.presentation.rendering.factory.RenderingPipelineFactoryImpl(
            context = this,
            documentManager = documentManager,
            cursorViewModel = cursorViewModel,
            paragraphViewModel = paragraphViewModel,
            strokeEngine = legacyViewModel.strokeEngine
        )
        initRenderingPipeline()

        // 5. State restoration (if needed)
        if (savedInstanceState != null) {
            restoreInstanceState(savedInstanceState)
        }

        // 초기 문서 로드 (새 Activity 시작 시에만)
        if (savedInstanceState == null) {
            handleIntentAction()
        }

        // 테스트 명령 핸들러 초기화 (Debug 빌드만)
        // Phase 3 Stage 6: Use legacyViewModel for TestCommandHandler
        // BuildConfig.DEBUG가 Gradle에서 자동 생성되므로 조건부로 초기화
        if (BuildConfig.DEBUG) {
            try {
                // Debug 빌드에서만 TestCommandHandler 초기화
                // Release 빌드에서는 클래스가 존재하지 않으므로 reflection 사용
                val handlerClass = Class.forName("com.starpiece.docunote.test.TestCommandHandler")
                val initializeMethod = handlerClass.getDeclaredMethod(
                    "initialize",
                    com.starpiece.docunote.presentation.viewmodel.EditorViewModel::class.java
                )
                initializeMethod.invoke(null, legacyViewModel)
                Log.d("EditorActivity", "TestCommandHandler initialized for debugging")
            } catch (e: ClassNotFoundException) {
                // Release 빌드에서는 TestCommandHandler가 없음 (정상)
                Log.d("EditorActivity", "TestCommandHandler not available (Release build)")
            } catch (e: Exception) {
                Log.e("EditorActivity", "Failed to initialize TestCommandHandler", e)
            }
        }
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
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "initRenderingPipeline() - Starting RenderingPipeline creation via Factory")
        }

        // Factory로 RenderingPipeline 생성 (단일 호출로 모든 컴포넌트 생성)
        val pipeline = pipelineFactory.create()
        mainEditorView.renderingPipeline = pipeline

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "initRenderingPipeline() - RenderingPipeline created successfully via Factory")
        }
    }

    /**
     * 상태 복원 (Configuration change 대응)
     *
     * 화면 회전 등의 configuration change 후 상태를 복원합니다.
     * - 스크롤 위치
     * - 키보드 가시성
     *
     * @param savedState 저장된 Bundle
     */
    internal fun restoreInstanceState(savedState: Bundle) {
        // 스크롤 위치 복원 (layout 완료 후 실행)
        val scrollY = savedState.getFloat(KEY_SCROLL_Y, 0f)
        mainEditorView.post {
            mainEditorView.scrollToY(scrollY)
            if (BuildConfig.DEBUG) {
                Log.d("EditorActivity", "State restored - scrollY=$scrollY")
            }
        }

        // 키보드 상태 복원 (Phase 2: InputHandlerManager 통합 후 구현)
        if (savedState.getBoolean(KEY_KEYBOARD_VISIBLE, false)) {
            // TODO: InputHandlerManager.showKeyboard() 구현 후 사용
            if (BuildConfig.DEBUG) {
                Log.d("EditorActivity", "State restored - keyboard restore pending")
            }
        }
    }

    /**
     * Intent로 전달된 액션 처리 (E2E 테스트용)
     *
     * 사용 예시:
     * - 저장: adb shell am start -n com.starpiece.docunote/.presentation.ui.EditorActivity --es action save --es path /sdcard/test.json
     * - 불러오기: adb shell am start -n com.starpiece.docunote/.presentation.ui.EditorActivity --es action load --es path /sdcard/test.json
     *
     * MVP Phase 1: 간단한 테스트용 구현
     * Phase 2: UI를 통한 파일 선택 다이얼로그
     */
    private fun handleIntentAction() {
        val action = intent.getStringExtra("action")
        val path = intent.getStringExtra("path")

        when (action) {
            "save" -> {
                if (path != null) {
                    lifecycleScope.launch {
                        try {
                            documentManager.saveDocument(path)
                            Log.i("EditorActivity", "✅ Document saved successfully to: $path")
                        } catch (e: Exception) {
                            Log.e("EditorActivity", "❌ Failed to save document", e)
                        }
                    }
                } else {
                    Log.e("EditorActivity", "❌ Save action requires 'path' extra")
                    documentManager.createNewDocument()
                }
            }
            "load" -> {
                if (path != null) {
                    lifecycleScope.launch {
                        try {
                            documentManager.loadDocument(path)
                            Log.i("EditorActivity", "✅ Document loaded successfully from: $path")
                        } catch (e: Exception) {
                            Log.e("EditorActivity", "❌ Failed to load document", e)
                            // 실패 시 빈 문서 생성
                            documentManager.createNewDocument()
                        }
                    }
                } else {
                    Log.e("EditorActivity", "❌ Load action requires 'path' extra")
                    documentManager.createNewDocument()
                }
            }
            else -> {
                // 액션이 없으면 새 문서 생성
                documentManager.createNewDocument()
            }
        }
    }

    /**
     * 시스템 UI 설정 (상태바 다크 그레이, 아이콘 밝은색)
     *
     * Modern API (WindowCompat) 사용으로 deprecated API 제거
     * - window.statusBarColor: API 35에서는 deprecated이지만, 색상 설정은 여전히 필요
     * - WindowCompat.getInsetsController(): API 23+ 통합 지원
     *
     * 디버깅 목적으로 상태바를 다크 그레이로 설정하여 UI 요소와의 겹침을 시각적으로 확인
     *
     * 주의: setContentView() 이후에 호출해야 window.insetsController가 null이 아님
     */
    internal fun setupSystemUI() {
        // 상태바 색상 설정 (colors.xml 리소스 사용)
        window.statusBarColor = ContextCompat.getColor(this, R.color.status_bar_background)

        // 네비게이션바 색상 설정 (상태바와 동일한 색상으로 일관성 유지)
        window.navigationBarColor = ContextCompat.getColor(this, R.color.status_bar_background)

        if (BuildConfig.DEBUG) {
            Log.d("EditorActivity", "Status bar color set to: ${window.statusBarColor}")
        }
        if (BuildConfig.DEBUG) {
            Log.d("EditorActivity", "Navigation bar color set to: ${window.navigationBarColor}")
        }

        // Modern API 사용 (WindowCompat - API 23+ 통합 지원)
        // 상태바 아이콘을 밝은 색(흰색)으로 표시 (검은 배경에 적합)
        WindowCompat.getInsetsController(window, window.decorView)?.apply {
            isAppearanceLightStatusBars = false  // 어두운 배경에 밝은 아이콘
            isAppearanceLightNavigationBars = false  // 네비게이션바도 동일
        }

        if (BuildConfig.DEBUG) {
            Log.d("EditorActivity", "System UI configuration complete: dark bars with light icons")
        }
    }

    /**
     * ViewModel StateFlow 구독
     *
     * ViewState 통합 패턴 (Section 6 해결방안 2.3):
     * - 개별 StateFlow 4개 → 단일 EditorViewState 1개로 통합
     * - 4개 lifecycleScope.launch → 1개 collect로 간소화
     * - updateUI() 메서드로 모든 UI 업데이트 중앙화
     *
     * DOCUNOTE-33 Phase 1:
     * - ClipboardEvent 수집 추가
     *
     * DOCUNOTE-58 Phase 3.3:
     * - SelectionState StateFlow 수집 추가 (Handler 폴링 대체)
     * - lifecycleScope 자동 정리 (메모리 누수 방지)
     */
    private fun observeViewModel() {
        // DOCUNOTE-64 Stage 8-4: 개별 ViewModel StateFlow 구독
        // EditorViewState 분해: 13개 필드 → 5개 ViewState로 마이그레이션

        // ========================================
        // DOCUNOTE-64 Stage 8-4 Step 1: RenderingViewModel State 구독
        // ========================================
        var previousRenderVersion = 0
        lifecycleScope.launch {
            renderingViewModel.renderingState.collect { state ->
                // renderVersion 변경 시 invalidate (중복 방지)
                if (state.renderVersion > previousRenderVersion) {
                    mainEditorView.invalidate()
                    previousRenderVersion = state.renderVersion
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "RenderingState: renderVersion=${ state.renderVersion} → invalidate()")
                    }
                }

                // inputMode, stylusOnlyMode는 ViewModel 내부에서 처리
                // Activity는 State 관찰만 (로그 출력)
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "RenderingState: inputMode=${state.inputMode}, stylusOnlyMode=${state.stylusOnlyMode}")
                }
            }
        }

        // ========================================
        // DOCUNOTE-64 Stage 8-4 Step 2: CursorViewModel State 구독
        // ========================================
        lifecycleScope.launch {
            cursorViewModel.cursorState.collect { state ->
                // cursorPosition, selectionState는 MainEditorView에서 렌더링
                // Activity는 State 관찰만 (로그 출력)
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "CursorState: cursorPosition=${state.cursorPosition}, selectionState=${state.selectionState}")
                }

                // MainEditorView의 onDraw()에서 커서/선택 영역 렌더링
                // invalidate()는 RenderingViewModel State에서 수행
            }
        }

        // ========================================
        // DOCUNOTE-64 Stage 8-4 Step 3: FormattingViewModel State 구독
        // ========================================
        lifecycleScope.launch {
            formattingViewModel.formattingState.collect { state ->
                // 서식 변경 시 툴바 업데이트
                toolbarPanel.updateFormatState(state.currentFormat)
                toolbarPanel.updateAlignmentState(state.currentAlignment)

                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "FormattingState: format=${state.currentFormat}, alignment=${state.currentAlignment}")
                }
            }
        }

        // ========================================
        // DOCUNOTE-64 Stage 8-4 Step 4: DocumentManager State 구독
        // ========================================
        lifecycleScope.launch {
            documentManager.documentState.collect { state ->
                // Undo/Redo 버튼 (주석 처리 유지 - editorToolbar 미구현)
                // editorToolbar.setUndoEnabled(state.canUndo)
                // editorToolbar.setRedoEnabled(state.canRedo)
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "DocumentState: canUndo=${state.canUndo}, canRedo=${state.canRedo}")
                }

                // 페이지 정보 (주석 처리 유지 - statusBar 미구현)
                // statusBar.setPageInfo(state.currentPage, state.totalPages)
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "DocumentState: page=${state.currentPage}/${state.totalPages}")
                }

                // 줌 레벨 (주석 처리 유지 - mainEditorView.setZoom 미구현)
                // mainEditorView.setZoom(state.zoomLevel)
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "DocumentState: zoomLevel=${state.zoomLevel}")
                }

                // 문서 수정 상태
                // titleBar.setModified(state.documentModified)  // 미구현
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "DocumentState: documentModified=${state.documentModified}")
                }

                // 저장 상태
                when (state.savingState) {
                    com.starpiece.docunote.presentation.viewstate.SavingState.Idle -> {
                        // 정상 상태
                        if (BuildConfig.DEBUG) {
                            Log.d(TAG, "DocumentState: SavingState.Idle")
                        }
                    }
                    com.starpiece.docunote.presentation.viewstate.SavingState.Saving -> {
                        // statusBar.showSaving()  // 미구현
                        if (BuildConfig.DEBUG) {
                            Log.d(TAG, "DocumentState: SavingState.Saving - Saving document...")
                        }
                    }
                    is com.starpiece.docunote.presentation.viewstate.SavingState.Error -> {
                        // statusBar.showError(state.savingState.message)  // 미구현
                        Log.e(TAG, "DocumentState: SavingState.Error - ${state.savingState.message}")
                    }
                }
            }
        }

        // ========================================
        // DOCUNOTE-64 Stage 8-4 Step 5: TextInputViewModel State 구독
        // ========================================
        lifecycleScope.launch {
            textInputViewModel.inputState.collect { state ->
                // composingText (한글 입력 중 텍스트)
                // IME Handler 미구현, 로그만 출력
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "InputState: composingText='${state.composingText}'")
                }

                // 향후 IME Handler 구현 시:
                // imeHandler.updateComposingText(state.composingText)
            }
        }

        // DOCUNOTE-64 Stage 8-1: ClipboardEvent 수집 (paragraphViewModel로 마이그레이션)
        // Before: legacyViewModel.clipboardEvent
        // After: paragraphViewModel.clipboardEvent
        lifecycleScope.launch {
            paragraphViewModel.clipboardEvent.collect { event ->
                handleClipboardEvent(event)
            }
        }

        // DOCUNOTE-64 Stage 8-1: SelectionState StateFlow 수집 (paragraphViewModel로 마이그레이션)
        // Before: legacyViewModel.selectionStateFlow
        // After: paragraphViewModel.selectionStateFlow
        // Handler 폴링 완전 제거 → lifecycleScope + StateFlow collect
        // CPU 사용량 0% (Idle 시), 메모리 누수 방지
        lifecycleScope.launch {
            paragraphViewModel.selectionStateFlow.collect { state ->
                handleSelectionStateChange(state)
            }
        }
    }

    /**
     * SelectionState 변경 처리 (DOCUNOTE-58 Phase 3.3)
     *
     * ViewModel의 selectionStateFlow 변경 시 호출됩니다.
     * MainEditorView의 public API를 통해 Context Menu를 제어합니다.
     *
     * Before (Phase 2):
     * - MainEditorView가 Handler로 500ms마다 폴링
     * - CPU 낭비, 메모리 누수 위험
     *
     * After (Phase 3.3):
     * - Activity lifecycleScope에서 collect
     * - State 변경 시 즉시 반응 (폴링 불필요)
     * - lifecycleScope 자동 정리 (메모리 안전)
     *
     * 책임:
     * - SelectionState → Context Menu 표시/숨김 매핑
     * - MainEditorView public API 호출
     * - 화면 갱신 트리거
     *
     * @param state 새로운 SelectionState
     */
    private fun handleSelectionStateChange(state: com.starpiece.docunote.ui.selection.SelectionState) {
        when (state) {
            is com.starpiece.docunote.ui.selection.SelectionState.Range -> {
                // Range 상태: Context Menu 표시
                mainEditorView.showContextMenu(state)
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "State Machine: Range → Context Menu shown")
                }
            }

            is com.starpiece.docunote.ui.selection.SelectionState.Hidden -> {
                // Hidden 상태: Context Menu 숨김 (Selection Highlight 유지)
                mainEditorView.hideContextMenu(state)
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "State Machine: Hidden → Context Menu hidden")
                }
            }

            com.starpiece.docunote.ui.selection.SelectionState.None -> {
                // None 상태: Context Menu 숨김
                mainEditorView.hideContextMenu(state)
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "State Machine: None → Context Menu hidden")
                }
            }
        }

        // Selection Highlight 및 Handles는 MainEditorView.onDraw()에서 렌더링
        // invalidate()는 showContextMenu()/hideContextMenu()에서 호출됨
    }

    /**
     * UI 업데이트 (단일 진입점) - DEPRECATED
     *
     * DOCUNOTE-64 Stage 8-4 Step 6: 개별 ViewModel StateFlow로 마이그레이션 완료
     * 이 메서드는 더 이상 사용되지 않습니다.
     *
     * Before (Legacy):
     * - EditorViewState 단일 collect → updateUI() 호출
     * - 13개 필드를 한 곳에서 처리
     *
     * After (Stage 8-4):
     * - 5개 ViewModel StateFlow 개별 collect
     * - renderingViewModel.renderingState (Step 1)
     * - cursorViewModel.cursorState (Step 2)
     * - formattingViewModel.formattingState (Step 3)
     * - documentManager.documentState (Step 4)
     * - textInputViewModel.inputState (Step 5)
     *
     * @param state 현재 EditorViewState (사용 안 함)
     */
    @Deprecated(
        message = "개별 ViewModel StateFlow로 마이그레이션 완료 (DOCUNOTE-64 Stage 8-4)",
        replaceWith = ReplaceWith("각 ViewModel의 StateFlow를 개별적으로 collect하세요"),
        level = DeprecationLevel.WARNING
    )
    private fun updateUI(state: com.starpiece.docunote.presentation.viewstate.EditorViewState) {
        // 렌더링 (renderVersion이 변경되면 재렌더링)
        if (state.renderVersion > 0) {
            mainEditorView.invalidate()
        }

        // Phase 2: 툴바 상태 업데이트
        toolbarPanel.updateFormatState(state.currentFormat)
        toolbarPanel.updateAlignmentState(state.currentAlignment)

        // Phase 2: Undo/Redo 버튼
        // editorToolbar.setUndoEnabled(state.canUndo)
        // editorToolbar.setRedoEnabled(state.canRedo)

        // Phase 2: 페이지 정보
        // statusBar.setPageInfo(state.currentPage, state.totalPages)

        // Phase 2: 줌 레벨
        // mainEditorView.setZoom(state.zoomLevel)

        // Phase 2 개선: InputHandlerManager 호출 제거
        // ViewModel.setInputMode()에서 직접 switchMode() 호출
        // Activity는 State 관찰만

        // 저장 상태
        when (state.savingState) {
            com.starpiece.docunote.presentation.viewstate.EditorViewState.SavingState.Idle -> {
                // 정상 상태
            }
            com.starpiece.docunote.presentation.viewstate.EditorViewState.SavingState.Saving -> {
                // Phase 2: statusBar.showSaving()
                if (BuildConfig.DEBUG) {
                    Log.d("EditorActivity", "Saving document...")
                }
            }
            is com.starpiece.docunote.presentation.viewstate.EditorViewState.SavingState.Error -> {
                // Phase 2: statusBar.showError(state.savingState.message)
                Log.e("EditorActivity", "Save error: ${state.savingState.message}")
            }
        }
    }

    // Phase 2 개선: setupKeyboardInput() 제거
    // InputHandlerManager는 ViewModel에서 관리
    // Activity는 TextInputViewProvider 구현만

    /**
     * 키보드 단축키 설정 (Phase 2 준비)
     *
     * KeyboardShortcutManager를 초기화합니다.
     * Phase 1: 스켈레톤만 구현 (로그만 출력)
     * Phase 2: 실제 단축키 활성화
     */
    internal fun setupKeyboardShortcuts() {
        // Phase 3 Stage 6: KeyboardShortcutManager still uses legacyViewModel (temporary)
        keyboardShortcutManager = KeyboardShortcutManager(this, legacyViewModel)
        if (BuildConfig.DEBUG) {
            Log.d("EditorActivity", "KeyboardShortcutManager initialized (Phase 2 준비)")
        }
    }

    // ========================================
    // TextInputViewProvider 인터페이스 구현 (Phase 2)
    // ========================================

    /**
     * IME 입력 View 생성
     *
     * InvisibleIMEEditText를 생성하고 IME 콜백을 연결합니다.
     * TextInputHandler가 activate() 시 호출합니다.
     *
     * @param callbacks IME 이벤트 콜백
     * @return 생성된 InvisibleIMEEditText View
     */
    override fun createInputView(callbacks: com.starpiece.docunote.presentation.input.InvisibleIMEEditText.IMECallbacks): View {
        return com.starpiece.docunote.presentation.input.InvisibleIMEEditText(this, callbacks).apply {
            tag = "InvisibleIMEEditText"
        }
    }

    /**
     * IME 입력 View를 레이아웃에 추가
     *
     * rootLayout에 View를 추가하고 Z-index를 설정하여 뒤로 배치합니다.
     *
     * @param view 추가할 View (createInputView()로 생성)
     */
    override fun addInputView(view: View) {
        val rootLayout = findViewById<ViewGroup>(android.R.id.content)
        rootLayout.addView(view, ViewGroup.MarginLayoutParams(1, 1))
        view.z = -100f
    }

    /**
     * IME 입력 View를 레이아웃에서 제거
     *
     * @param view 제거할 View
     */
    override fun removeInputView(view: View) {
        val rootLayout = findViewById<ViewGroup>(android.R.id.content)
        rootLayout.removeView(view)
    }

    // ========================================
    // EditorView 인터페이스 구현 (MVP Pattern)
    // ========================================

    /**
     * 문서 렌더링
     *
     * MainEditorView.invalidate()를 호출하여 화면을 다시 그립니다.
     */
    override fun renderDocument() {
        mainEditorView.invalidate()
    }

    /**
     * 툴바 상태 업데이트 (Phase 2)
     *
     * 현재 커서 위치의 서식과 정렬 상태를 툴바에 반영합니다.
     */
    override fun updateToolbar(format: com.starpiece.docunote.domain.editor.model.SimpleTextFormat, alignment: com.starpiece.docunote.domain.document.model.TextAlignment) {
        // Phase 2: toolbarPanel 활성화 시 구현
        // toolbarPanel.updateFormatState(format)
        // toolbarPanel.updateAlignmentState(alignment)
    }

    /**
     * Undo/Redo 버튼 상태 업데이트 (Phase 2)
     */
    override fun updateUndoRedoButtons(canUndo: Boolean, canRedo: Boolean) {
        // Phase 2: editorToolbar 활성화 시 구현
        // editorToolbar.setUndoEnabled(canUndo)
        // editorToolbar.setRedoEnabled(canRedo)
    }

    /**
     * 페이지 정보 업데이트 (Phase 2)
     */
    override fun updatePageInfo(current: Int, total: Int) {
        // Phase 2: statusBar 활성화 시 구현
        // statusBar.setPageInfo(current, total)
    }

    /**
     * 키보드 표시
     *
     * InvisibleIMEEditText에 포커스를 주고 소프트 키보드를 표시합니다.
     */
    override fun showKeyboard() {
        val rootLayout = findViewById<ViewGroup>(android.R.id.content)
        val imeEditText = rootLayout.findViewWithTag<View>("InvisibleIMEEditText")

        imeEditText?.let { editText ->
            editText.requestFocus()
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(editText, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    /**
     * 키보드 숨기기
     *
     * InvisibleIMEEditText에서 포커스를 제거하고 소프트 키보드를 숨깁니다.
     */
    override fun hideKeyboard() {
        val rootLayout = findViewById<ViewGroup>(android.R.id.content)
        val imeEditText = rootLayout.findViewWithTag<View>("InvisibleIMEEditText")

        imeEditText?.let { editText ->
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(editText.windowToken, 0)
        }
    }

    /**
     * 저장 중 표시 (Phase 2)
     */
    override fun showSaving() {
        // Phase 2: statusBar 활성화 시 구현
        // statusBar.showSaving()
        if (BuildConfig.DEBUG) {
            Log.d("EditorActivity", "Saving document...")
        }
    }

    /**
     * 에러 메시지 표시 (Phase 2)
     */
    override fun showError(message: String) {
        // Phase 2: statusBar 활성화 시 구현
        // statusBar.showError(message)
        Log.e("EditorActivity", "Error: $message")
    }

    /**
     * 키 이벤트 인터셉트 (Phase 2)
     *
     * 하드웨어 키보드 단축키를 처리합니다.
     * Phase 1: 스켈레톤만 존재, 실제 단축키는 Phase 2에서 활성화
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // Phase 1: KeyboardShortcutManager가 처리하지 않음 (항상 false 반환)
        // Phase 2: KeyboardShortcutManager로 단축키 처리
        if (::keyboardShortcutManager.isInitialized) {
            if (keyboardShortcutManager.handleKeyEvent(event)) {
                return true
            }
        }

        // 기본 처리
        return super.dispatchKeyEvent(event)
    }

    /**
     * Back 버튼 처리 설정 (Modern API)
     *
     * onBackPressed() deprecated 대체
     * onBackPressedDispatcher.addCallback() 사용
     *
     * MVP Phase 1: 바로 종료
     * Phase 2: 저장 여부 확인 다이얼로그 추가
     */
    internal fun setupBackPressHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // MVP Phase 1: 바로 종료
                // Phase 2: 저장 여부 확인 다이얼로그
                finish()
            }
        })
    }

    /**
     * Activity 일시 정지
     */
    override fun onPause() {
        super.onPause()
        // 키보드 숨기기
        hideKeyboard()
    }

    /**
     * Activity 재개
     */
    override fun onResume() {
        super.onResume()
        // 키보드 표시 (선택적)
        // showKeyboard()
    }

    /**
     * 상태 저장 (Configuration change 대응)
     *
     * 화면 회전 등의 configuration change 발생 시 상태를 저장합니다.
     * - 스크롤 위치
     * - 키보드 가시성
     *
     * @param outState 저장할 Bundle
     */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)

        // 스크롤 위치 저장
        outState.putFloat(KEY_SCROLL_Y, mainEditorView.getCurrentScrollY())

        // 키보드 가시성 저장
        val rootLayout = findViewById<ViewGroup>(android.R.id.content)
        val imeEditText = rootLayout.findViewWithTag<View>("InvisibleIMEEditText")
        outState.putBoolean(KEY_KEYBOARD_VISIBLE, imeEditText?.hasFocus() == true)

        if (BuildConfig.DEBUG) {
            Log.d("EditorActivity", "State saved - scrollY=${mainEditorView.getCurrentScrollY()}, keyboardVisible=${imeEditText?.hasFocus()}")
        }
    }

    /**
     * Activity 종료 (메모리 누수 방지)
     *
     * 모든 리스너와 리소스를 해제하여 메모리 누수를 방지합니다.
     *
     * Phase 2 개선:
     * - InputHandlerManager는 ViewModel.onCleared()에서 정리
     * - Activity는 View 리소스만 정리
     *
     * 해제 대상:
     * - MainEditorView 콜백 (onDoubleTapListener)
     * - TestCommandHandler
     */
    override fun onDestroy() {
        super.onDestroy()

        if (BuildConfig.DEBUG) {
            Log.d("EditorActivity", "onDestroy() called - cleaning up resources")
        }

        // Phase 2: Factory 리소스 정리
        if (::pipelineFactory.isInitialized) {
            pipelineFactory.cleanup()
            if (BuildConfig.DEBUG) {
                Log.d("EditorActivity", "RenderingPipelineFactory cleanup() called")
            }
        }

        // Phase 2 개선: InputHandlerManager는 ViewModel에서 정리
        // viewModel.onCleared()에서 inputHandlerManager.cleanup() 호출

        // MainEditorView 콜백 해제
        if (::mainEditorView.isInitialized) {
            mainEditorView.onDoubleTapListener = null
        }

        // 테스트 명령 핸들러 정리 (Debug 빌드만)
        if (BuildConfig.DEBUG) {
            try {
                val handlerClass = Class.forName("com.starpiece.docunote.test.TestCommandHandler")
                val cleanupMethod = handlerClass.getDeclaredMethod("cleanup")
                cleanupMethod.invoke(null)
            } catch (e: ClassNotFoundException) {
                // Release 빌드에서는 TestCommandHandler가 없음 (정상)
            } catch (e: Exception) {
                Log.e("EditorActivity", "Failed to cleanup TestCommandHandler", e)
            }
        }

        if (BuildConfig.DEBUG) {
            Log.d("EditorActivity", "onDestroy() complete - all resources released")
        }
    }

    // ========================================
    // 저장/불러오기 기능 (MVP Phase 1 마무리)
    // ========================================

    /**
     * 저장 다이얼로그 표시
     *
     * HomeTabView에서 호출됩니다.
     * Storage Access Framework를 사용하여 파일 저장 위치를 선택합니다.
     */
    fun saveDocument() {
        val defaultFileName = generateDefaultFileName()
        saveDocumentLauncher.launch(defaultFileName)
    }

    /**
     * 불러오기 다이얼로그 표시
     *
     * HomeTabView에서 호출됩니다.
     * Storage Access Framework를 사용하여 파일을 선택합니다.
     */
    fun loadDocument() {
        openDocumentLauncher.launch(arrayOf("application/json"))
    }

    /**
     * 저장 결과 처리
     *
     * SAF CREATE_DOCUMENT intent의 결과를 처리합니다.
     *
     * @param uri 저장 위치 URI
     */
    private fun handleSaveResult(uri: Uri) {
        progressDialog = showProgressDialog("문서를 저장하는 중...")

        lifecycleScope.launch {
            // Phase 3 Stage 6: Use documentManager for I/O operations
            val result = documentManager.saveDocumentToUri(uri, applicationContext)

            hideProgressDialog(progressDialog)

            result.fold(
                onSuccess = {
                    showToast("문서가 저장되었습니다")
                    Log.i(TAG, "Document saved successfully to URI: $uri")
                },
                onFailure = { e ->
                    val errorMessage = when (e) {
                        is IllegalStateException -> "문서 저장 실패: 유효하지 않은 문서 구조"
                        is java.io.IOException -> "문서 저장 실패: 파일 쓰기 오류"
                        is SecurityException -> "파일 접근 권한이 없습니다"
                        else -> "문서 저장 실패: ${e.message}"
                    }
                    showToast(errorMessage)
                    Log.e(TAG, "Save failed", e)
                }
            )
        }
    }

    /**
     * 불러오기 결과 처리
     *
     * SAF OPEN_DOCUMENT intent의 결과를 처리합니다.
     *
     * @param uri 불러올 파일 URI
     */
    private fun handleLoadResult(uri: Uri) {
        progressDialog = showProgressDialog("문서를 불러오는 중...")

        lifecycleScope.launch {
            // Phase 3 Stage 6: Use documentManager for I/O operations
            val result = documentManager.loadDocumentFromUri(uri, applicationContext)

            hideProgressDialog(progressDialog)

            result.fold(
                onSuccess = { doc ->
                    showToast("문서를 불러왔습니다")
                    mainEditorView.invalidate() // 렌더링 트리거
                    Log.i(TAG, "Document loaded successfully from URI: $uri")
                },
                onFailure = { e ->
                    val errorMessage = when (e) {
                        is java.io.FileNotFoundException -> "파일을 찾을 수 없습니다"
                        is IllegalStateException -> "손상된 문서 파일입니다"
                        is java.io.IOException -> "문서 불러오기 실패: 파일 읽기 오류"
                        is SecurityException -> "파일 접근 권한이 없습니다"
                        else -> "문서 불러오기 실패: ${e.message}"
                    }
                    showToast(errorMessage)
                    Log.e(TAG, "Load failed", e)
                }
            )
        }
    }

    /**
     * 기본 파일명 생성
     *
     * 형식: docunote_YYYYMMDD_HHmmss.json
     * 예: docunote_20251013_153000.json
     *
     * @return 기본 파일명
     */
    private fun generateDefaultFileName(): String {
        val dateFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())
        val timestamp = dateFormat.format(Date())
        return "docunote_$timestamp.json"
    }

    /**
     * Progress Dialog 표시
     *
     * 저장/불러오기 중 진행 상태를 표시합니다.
     *
     * @param message 표시할 메시지
     * @return AlertDialog 인스턴스
     */
    private fun showProgressDialog(message: String): AlertDialog {
        val dialog = AlertDialog.Builder(this)
            .setMessage(message)
            .setCancelable(false)
            .create()
        dialog.show()
        return dialog
    }

    /**
     * Progress Dialog 숨기기
     *
     * @param dialog 숨길 Dialog 인스턴스
     */
    private fun hideProgressDialog(dialog: AlertDialog?) {
        dialog?.dismiss()
    }

    /**
     * Toast 메시지 표시
     *
     * @param message 표시할 메시지
     */
    private fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    /**
     * ClipboardEvent 처리 (DOCUNOTE-33 Phase 1)
     *
     * ViewModel에서 발행된 ClipboardEvent를 처리하여 ClipboardManager와 통합합니다.
     *
     * Event 종류:
     * - Copy: 선택된 텍스트를 Clipboard에 복사
     * - Paste: Clipboard의 텍스트를 가져와 선택 영역에 붙여넣기
     * - Delete: 선택 영역 삭제 (Toast 표시)
     *
     * ClipboardManager는 Context가 필요하므로 Activity에서 처리합니다.
     * ViewModel은 Android 의존성을 최소화하여 테스트 용이성을 유지합니다.
     *
     * @param event ClipboardEvent (Copy, Paste, Delete)
     */
    private fun handleClipboardEvent(event: ClipboardEvent) {
        when (event) {
            is ClipboardEvent.Copy -> {
                // Phase 3 Stage 6: Use legacyViewModel for clipboard operations (temporary)
                val text = legacyViewModel.copySelection()
                if (text != null) {
                    val clipboardManager = getSystemService(ClipboardManager::class.java)
                    val clip = ClipData.newPlainText("Docunote Selection", text)
                    clipboardManager.setPrimaryClip(clip)
                    Toast.makeText(this, "복사됨", Toast.LENGTH_SHORT).show()
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "Text copied to clipboard: $text")
                    }
                } else {
                    Toast.makeText(this, "복사할 텍스트가 없습니다", Toast.LENGTH_SHORT).show()
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "Copy requested but no selection available")
                    }
                }
            }

            is ClipboardEvent.Paste -> {
                // Clipboard에서 텍스트 가져와 붙여넣기
                val clipboardManager = getSystemService(ClipboardManager::class.java)
                val clipData = clipboardManager.primaryClip

                if (clipData != null && clipData.itemCount > 0) {
                    val text = clipData.getItemAt(0).text?.toString()
                    if (!text.isNullOrEmpty()) {
                        // Phase 3 Stage 6: Use legacyViewModel for clipboard operations (temporary)
                        legacyViewModel.pasteAtSelection(text)
                        Toast.makeText(this, "붙여넣기 완료", Toast.LENGTH_SHORT).show()
                        if (BuildConfig.DEBUG) {
                            Log.d(TAG, "Text pasted from clipboard: $text")
                        }
                    } else {
                        Toast.makeText(this, "클립보드가 비어있습니다", Toast.LENGTH_SHORT).show()
                        if (BuildConfig.DEBUG) {
                            Log.d(TAG, "Clipboard is empty (text is null or empty)")
                        }
                    }
                } else {
                    Toast.makeText(this, "클립보드가 비어있습니다", Toast.LENGTH_SHORT).show()
                    if (BuildConfig.DEBUG) {
                        Log.d(TAG, "Clipboard is empty (no clip data)")
                    }
                }
            }

            is ClipboardEvent.Delete -> {
                // 삭제 완료 (이미 ViewModel에서 처리됨)
                Toast.makeText(this, "삭제됨", Toast.LENGTH_SHORT).show()
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Selection deleted")
                }
            }
        }
    }
}
