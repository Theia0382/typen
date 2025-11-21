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
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.appcompat.app.AlertDialog
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.starpiece.docunote.DocunoteApplication
import com.starpiece.docunote.R
import android.view.KeyEvent
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.presentation.input.InputHandlerManager
import org.koin.android.ext.android.get
import org.koin.androidx.viewmodel.ext.android.getViewModel
import org.koin.androidx.viewmodel.ext.android.viewModel
import org.koin.core.parameter.parametersOf
import com.starpiece.docunote.di.EditorDependencies
import com.starpiece.docunote.presentation.input.KeyboardShortcutManager
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*
import com.starpiece.docunote.application.manager.DocumentManager
import com.starpiece.docunote.application.viewmodel.CursorViewModel
import com.starpiece.docunote.application.viewmodel.TextInputViewModel
import com.starpiece.docunote.application.viewmodel.FormattingViewModel
import com.starpiece.docunote.application.viewmodel.ParagraphViewModel
import com.starpiece.docunote.application.viewmodel.RenderingViewModel
import com.starpiece.docunote.application.viewstate.SavingState
import com.starpiece.docunote.application.viewstate.EditorViewState
import com.starpiece.docunote.application.viewmodel.ClipboardEvent
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.presentation.compose.editor.EditorScreen
import com.starpiece.docunote.application.events.CursorEvent
import com.starpiece.docunote.application.events.FormatEvent
import com.starpiece.docunote.application.events.ParagraphEvent
import com.starpiece.docunote.application.events.DocumentEvent

/**
 * 메인 편집 Activity (MVP Phase 1 - 3단 레이아웃)
 *
 * 책임:
 * - 3단 레이아웃 UI 컴포넌트 생명주기 관리
 * - ViewModel 초기화 및 연결
 * - StateFlow 구독 및 UI 업데이트
 * - Jetpack Compose 기반 선언형 UI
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
class EditorActivity : ComponentActivity() {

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

    // DOCUNOTE-74 Stage 7: EditorDependencies for shared dependencies
    internal lateinit var editorDeps: EditorDependencies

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

    // Views (Phase 4: Pure Compose 전환 완료, AndroidView wrapper 모두 제거)

    // 키보드 단축키 관리 (Phase 2)
    private lateinit var keyboardShortcutManager: KeyboardShortcutManager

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

        // ============================================
        // Phase 2 Stage 4: setContent { } 전환
        // ============================================

        // Edge-to-edge 레이아웃 활성화
        WindowCompat.setDecorFitsSystemWindows(window, false)

        // 1. ViewModel 초기화 (기존 로직 유지)
        initializeViewModels()

        // 2. Window 설정
        setupSystemUI()

        // 3. Compose UI 설정
        setContent {
            DocunoteTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    EditorScreen(
                        documentManager = documentManager,
                        cursorViewModel = cursorViewModel,
                        textInputViewModel = textInputViewModel,
                        formattingViewModel = formattingViewModel,
                        paragraphViewModel = paragraphViewModel,
                        renderingViewModel = renderingViewModel,
                        textEditorEngine = editorDeps.textEditorEngine,
                        editorDependencies = editorDeps,
                        // DOCUNOTE-92 Stage 5: Context Menu 콜백 정의
                        onCutAction = {
                            val text = paragraphViewModel.handleCut()
                            if (text != null) {
                                val clipboardManager = getSystemService(ClipboardManager::class.java)
                                val clip = ClipData.newPlainText("Docunote", text)
                                clipboardManager.setPrimaryClip(clip)
                                Toast.makeText(this@EditorActivity, "잘라내기 완료", Toast.LENGTH_SHORT).show()
                                if (BuildConfig.DEBUG) {
                                    Log.d(TAG, "Text cut to clipboard: $text")
                                }
                            }
                        },
                        onCopyAction = {
                            val text = paragraphViewModel.handleCopy()
                            if (text != null) {
                                val clipboardManager = getSystemService(ClipboardManager::class.java)
                                val clip = ClipData.newPlainText("Docunote", text)
                                clipboardManager.setPrimaryClip(clip)
                                Toast.makeText(this@EditorActivity, "복사됨", Toast.LENGTH_SHORT).show()
                                if (BuildConfig.DEBUG) {
                                    Log.d(TAG, "Text copied to clipboard: $text")
                                }
                            }
                        },
                        onPasteAction = {
                            val clipboardManager = getSystemService(ClipboardManager::class.java)
                            val clipData = clipboardManager.primaryClip
                            if (clipData != null && clipData.itemCount > 0) {
                                val text = clipData.getItemAt(0).text?.toString()
                                if (!text.isNullOrEmpty()) {
                                    paragraphViewModel.handlePaste(text)
                                    Toast.makeText(this@EditorActivity, "붙여넣기 완료", Toast.LENGTH_SHORT).show()
                                    if (BuildConfig.DEBUG) {
                                        Log.d(TAG, "Text pasted from clipboard: $text")
                                    }
                                }
                            }
                        },
                        onDeleteAction = {
                            paragraphViewModel.handleDelete()
                            Toast.makeText(this@EditorActivity, "삭제됨", Toast.LENGTH_SHORT).show()
                            if (BuildConfig.DEBUG) {
                                Log.d(TAG, "Selection deleted")
                            }
                        }
                    )
                }
            }
        }

        // 4. ViewModel 이벤트 수집 시작 (DOCUNOTE-73 Phase 1 Stage 1)
        observeViewModelEvents()

        // 5. 나머지 초기화 로직
        setupKeyboardShortcuts()
        setupBackPressHandler()

        // Phase 2 Stage 7: RenderingPipeline 초기화
        pipelineFactory = com.starpiece.docunote.presentation.rendering.factory.RenderingPipelineFactoryImpl(
            context = this,
            documentManager = documentManager,
            cursorViewModel = cursorViewModel,
            paragraphViewModel = paragraphViewModel,
            strokeEngine = editorDeps.strokeEngine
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

        // 테스트 명령 핸들러 초기화 (Debug 빌드만, DOCUNOTE-74 Stage 8-4)
        if (BuildConfig.DEBUG) {
            try {
                val handlerClass = Class.forName("com.starpiece.docunote.test.TestCommandHandler")
                val initializeMethod = handlerClass.getDeclaredMethod(
                    "initialize",
                    com.starpiece.docunote.domain.editor.TextEditorEngine::class.java,
                    CursorViewModel::class.java,
                    TextInputViewModel::class.java,
                    FormattingViewModel::class.java,
                    ParagraphViewModel::class.java,
                    RenderingViewModel::class.java
                )
                initializeMethod.invoke(
                    null,
                    editorDeps.textEditorEngine,
                    cursorViewModel,
                    textInputViewModel,
                    formattingViewModel,
                    paragraphViewModel,
                    renderingViewModel
                )
                Log.d(TAG, "TestCommandHandler initialized with 6 specialized ViewModels")
            } catch (e: ClassNotFoundException) {
                Log.d(TAG, "TestCommandHandler not available (Release build)")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to initialize TestCommandHandler", e)
            }
        }
    }

    /**
     * ViewModel 초기화 (DOCUNOTE-74 Stage 7: EditorDependencies 기반 Koin DI)
     *
     * EditorDependencies를 먼저 생성하고 각 Specialized ViewModel을 독립적으로 주입합니다.
     * Phase 4: EditorCanvas Composable이 렌더링 담당 (AndroidView wrapper 제거 완료)
     *
     * Before (DOCUNOTE-73):
     * - EditorViewModel 생성 후 내부에서 Specialized ViewModel 추출
     * - legacyViewModel.cursorViewModel 형태로 접근
     *
     * After (DOCUNOTE-74 Stage 7):
     * - EditorDependencies 생성 (공유 의존성)
     * - 각 ViewModel을 getViewModel { parametersOf(editorDeps) }로 독립 주입
     * - legacyViewModel은 최소한만 유지 (Stage 8에서 완전 제거)
     */
    private fun initializeViewModels() {
        // DOCUNOTE-74 Stage 7: EditorDependencies 기반 Koin DI
        val document = Document.createEmpty()

        // 1. EditorDependencies 생성 (모든 공유 의존성)
        editorDeps = get<EditorDependencies> { parametersOf(document) }

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "EditorDependencies created via Koin DI")
        }

        // 2. 각 Specialized ViewModel 독립 주입
        cursorViewModel = getViewModel<CursorViewModel> { parametersOf(editorDeps) }
        textInputViewModel = getViewModel<TextInputViewModel> { parametersOf(editorDeps, cursorViewModel) }
        formattingViewModel = getViewModel<FormattingViewModel> { parametersOf(editorDeps) }
        paragraphViewModel = getViewModel<ParagraphViewModel> { parametersOf(editorDeps, cursorViewModel) }
        renderingViewModel = getViewModel<RenderingViewModel> { parametersOf(editorDeps) }

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "All 5 specialized ViewModels created independently via Koin DI")
        }

        // 3. DocumentManager 생성 (콜백 필요)
        val documentChangedCallback: (Document) -> Unit = { doc: Document ->
            // Document 변경 시 처리
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Document changed callback triggered")
            }
        }
        documentManager = get<DocumentManager> {
            parametersOf(editorDeps, documentChangedCallback)
        }

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "DocumentManager created via Koin DI")
        }

        // 4. InputHandlerManager 생성
        val inputHandlerManager = InputHandlerManager(
            renderingViewModel = renderingViewModel,
            textInputViewModel = textInputViewModel,
            cursorViewModel = cursorViewModel
        )
        renderingViewModel.setInputHandlerManager(inputHandlerManager)

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "InputHandlerManager created and connected")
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

        // Phase 4: EditorCanvas Composable이 RenderingViewModel을 통해 pipeline에 접근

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
        // Phase 4: Pure Compose 전환 완료, State는 ViewModel에서 관리
        // TODO: ViewModel State Hoisting으로 스크롤 위치 복원 구현

        val scrollY = savedState.getFloat(KEY_SCROLL_Y, 0f)
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "State restoration pending - scrollY=$scrollY (Phase 3 구현 예정)")
        }

        // 키보드 상태 복원
        if (savedState.getBoolean(KEY_KEYBOARD_VISIBLE, false)) {
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "State restored - keyboard restore pending")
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
     * ViewModel 이벤트 수집 (DOCUNOTE-74 Stage 6: legacyViewModel.events 제거)
     *
     * Before (DOCUNOTE-73):
     * - legacyViewModel.events를 수집하고 각 specialized ViewModel도 개별 수집
     * - 이벤트가 중복 처리될 가능성
     *
     * After (DOCUNOTE-74 Stage 6):
     * - legacyViewModel.events 수집 제거
     * - 각 specialized ViewModel의 events만 직접 수집
     * - 중복 이벤트 처리 제거
     *
     * 설계:
     * - 각 specialized ViewModel (BaseViewModel 상속)의 events를 개별 collect
     * - 이벤트 타입별 분기 처리 (sealed interface)
     * - Compose UI에서 StateFlow를 collectAsState로 관찰하므로 대부분 로깅만 수행
     *
     * 이벤트 발행 ViewModel:
     * - CursorEvent: CursorViewModel
     * - FormatEvent: FormattingViewModel
     * - ParagraphEvent: ParagraphViewModel
     * - DocumentEvent: TextInputViewModel
     */
    private fun observeViewModelEvents() {
        // CursorViewModel 이벤트
        lifecycleScope.launch {
            cursorViewModel.events.collect { event ->
                when (event) {
                    is CursorEvent.CursorPositionChanged -> {
                        // 커서 위치 변경 처리
                        // Compose에서 cursorViewModel.cursorState를 collectAsState로 관찰하므로
                        // Activity에서는 특별한 처리 불필요
                        if (BuildConfig.DEBUG) {
                            Log.d(TAG, "[CursorViewModel] CursorPositionChanged: ${event.position}")
                        }
                    }
                    is CursorEvent.CursorVisibilityToggled -> {
                        // 커서 깜빡임 토글
                        // Compose에서 자동 처리
                        if (BuildConfig.DEBUG) {
                            Log.d(TAG, "[CursorViewModel] CursorVisibilityToggled")
                        }
                    }
                    else -> {
                        // CursorViewModel은 CursorEvent만 발행
                    }
                }
            }
        }

        // FormattingViewModel 이벤트
        lifecycleScope.launch {
            formattingViewModel.events.collect { event ->
                when (event) {
                    is FormatEvent.FormatChanged -> {
                        // 서식 변경 처리
                        // Compose ToolbarPanel에서 formattingViewModel.formattingState를 관찰
                        if (BuildConfig.DEBUG) {
                            Log.d(TAG, "[FormattingViewModel] FormatChanged: ${event.format}")
                        }
                    }
                    else -> {
                        // FormattingViewModel은 FormatEvent만 발행
                    }
                }
            }
        }

        // ParagraphViewModel 이벤트
        lifecycleScope.launch {
            paragraphViewModel.events.collect { event ->
                when (event) {
                    is ParagraphEvent.AlignmentChanged -> {
                        // 정렬 변경 처리
                        // Compose ToolbarPanel에서 paragraphViewModel state를 관찰
                        if (BuildConfig.DEBUG) {
                            Log.d(TAG, "[ParagraphViewModel] AlignmentChanged: ${event.alignment}")
                        }
                    }
                    else -> {
                        // ParagraphViewModel은 ParagraphEvent만 발행
                    }
                }
            }
        }

        // TextInputViewModel 이벤트
        lifecycleScope.launch {
            textInputViewModel.events.collect { event ->
                when (event) {
                    is DocumentEvent.DocumentChanged -> {
                        // 문서 변경
                        renderingViewModel.triggerRender()
                        // Compose에서 documentManager.documentState를 관찰
                        if (BuildConfig.DEBUG) {
                            Log.d(TAG, "[TextInputViewModel] DocumentChanged")
                        }
                    }
                    else -> {
                        // TextInputViewModel은 DocumentEvent만 발행
                        if (BuildConfig.DEBUG) {
                            Log.d(TAG, "[TextInputViewModel] Event: $event")
                        }
                    }
                }
            }
        }

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "observeViewModelEvents() initialized - specialized ViewModels connected via SharedFlow")
        }
    }

    // ============================================
    // Phase 2 Stage 4: observeViewModel() 제거
    // ============================================
    // StateFlow 구독은 EditorScreen Composable에서 collectAsState()로 처리됨
    // - renderingViewModel.renderingState → EditorScreen에서 collect
    // - cursorViewModel.cursorState → EditorScreen에서 collect
    // - formattingViewModel.formattingState → ToolbarPanel에서 collect
    // - documentManager.documentState → EditorScreen/PageThumbnailPanel에서 collect
    // - textInputViewModel.inputState → EditorScreen에서 collect
    //
    // TODO Phase 3: Context Menu 처리는 Composable 방식으로 재구현
    // - paragraphViewModel.clipboardEvent → Composable에서 처리
    // - paragraphViewModel.selectionStateFlow → Composable에서 처리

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
    private fun updateUI(state: com.starpiece.docunote.application.viewstate.EditorViewState) {
        // Phase 2 Stage 4: 이 메서드는 더 이상 사용되지 않음
        // StateFlow → Composable collectAsState()로 마이그레이션됨

        // Phase 2 Stage 4: mainEditorView, toolbarPanel은 Composable에서 관리됨
        // // 렌더링 (renderVersion이 변경되면 재렌더링)
        // if (state.renderVersion > 0) {
        //     mainEditorView.invalidate()
        // }

        // Phase 2 Stage 4: 툴바 상태 업데이트는 ToolbarPanel Composable에서 처리
        // toolbarPanel.updateFormatState(state.currentFormat)
        // toolbarPanel.updateAlignmentState(state.currentAlignment)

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
            com.starpiece.docunote.application.viewstate.EditorViewState.SavingState.Idle -> {
                // 정상 상태
            }
            com.starpiece.docunote.application.viewstate.EditorViewState.SavingState.Saving -> {
                // Phase 2: statusBar.showSaving()
                if (BuildConfig.DEBUG) {
                    Log.d("EditorActivity", "Saving document...")
                }
            }
            is com.starpiece.docunote.application.viewstate.EditorViewState.SavingState.Error -> {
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
     *
     * DOCUNOTE-74 Stage 5: EditorViewModel 의존성 제거
     * - Phase 2에서 필요한 Specialized ViewModel을 추가 예정
     * - FormattingViewModel (Ctrl+B/I/U)
     * - ParagraphViewModel (Ctrl+C/V/X)
     * - DocumentManager (Ctrl+S)
     */
    internal fun setupKeyboardShortcuts() {
        // DOCUNOTE-74 Stage 5: EditorViewModel 의존성 제거
        keyboardShortcutManager = KeyboardShortcutManager(this)
        if (BuildConfig.DEBUG) {
            Log.d("EditorActivity", "KeyboardShortcutManager initialized (Phase 2 준비)")
        }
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
        // Phase 4: BasicTextField가 포커스 해제 시 자동으로 키보드 숨김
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

        // Phase 4: Pure Compose 전환 완료, State는 ViewModel에서 관리
        // TODO: ViewModel State Hoisting으로 스크롤 위치 저장 구현

        // 스크롤 위치 저장 (임시로 0f 저장)
        outState.putFloat(KEY_SCROLL_Y, 0f)

        // Phase 4: BasicTextField 포커스 상태는 Compose에서 자동 관리
        outState.putBoolean(KEY_KEYBOARD_VISIBLE, false)

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "State saved - scrollY=0f (pending)")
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

        // Phase 2 Stage 4: mainEditorView는 Composable에서 관리되므로 직접 정리 불필요
        // Phase 4: EditorCanvas Composable이므로 별도 cleanup 불필요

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
                    // Phase 2 Stage 4: renderingViewModel을 통한 렌더링 트리거
                    // TODO: Phase 3에서 renderingViewModel.triggerRender() 구현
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
                // DOCUNOTE-74 Stage 3: Use paragraphViewModel for clipboard operations
                val text = paragraphViewModel.copySelection()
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
                        // DOCUNOTE-74 Stage 3: Use paragraphViewModel for clipboard operations
                        paragraphViewModel.pasteAtSelection(text)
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
