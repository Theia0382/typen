package com.starpiece.docunote.presentation.ui.init

import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import com.starpiece.docunote.DocunoteApplication
import com.starpiece.docunote.R
import com.starpiece.docunote.presentation.ui.EditorActivity
import com.starpiece.docunote.presentation.ui.EditorViewModel
import com.starpiece.docunote.presentation.ui.EditorViewModelFactory
import com.starpiece.docunote.presentation.ui.view.MainEditorView
import com.starpiece.docunote.presentation.ui.view.PageThumbnailPanel
import com.starpiece.docunote.presentation.ui.view.EditorToolbar
import com.starpiece.docunote.presentation.ui.view.StatusBar
import com.starpiece.docunote.presentation.ui.view.ToolbarPanel

/**
 * EditorActivity 컴포넌트 초기화 책임 분리
 *
 * Builder 패턴을 사용하여 초기화 단계를 명확히 구조화합니다.
 * EditorActivity.onCreate()의 비대화를 방지하고, 각 초기화 단계를 독립적인 메서드로 관리합니다.
 *
 * 설계 원칙:
 * - 단일 책임 원칙 (SRP): 초기화 로직만 담당
 * - 확장성: Phase 2/3에서 setup 메서드만 추가하면 됨
 * - 캡슐화: 초기화 세부 사항을 Activity로부터 숨김
 * - 테스트 가능성: 각 setup 단계를 독립적으로 검증 가능
 *
 * Phase 2 확장 계획:
 * - setupPageThumbnailPanel(): 페이지 썸네일 활성화
 * - setupEditorToolbar(): Undo/Redo, 줌 컨트롤 활성화
 * - setupStatusBar(): 상태 정보 표시 활성화
 * - setupKeyboardShortcuts(): 하드웨어 키보드 단축키 설정
 *
 * 사용 예시:
 * ```kotlin
 * // EditorActivity.onCreate()
 * val result = EditorComponentInitializer(this).initialize(savedInstanceState)
 * viewModel = result.viewModel
 * views = result.views
 * ```
 */
class EditorComponentInitializer(private val activity: EditorActivity) {

    private lateinit var viewModel: EditorViewModel
    private lateinit var views: EditorViews

    /**
     * 전체 초기화 프로세스 실행 (입력 핸들러 제외)
     *
     * 단계별 초기화를 순차적으로 실행하고 결과를 반환합니다.
     * 입력 핸들러와 Back 버튼 처리는 EditorActivity에서 views 할당 후 직접 호출해야 합니다.
     * (setupKeyboardInput()이 mainEditorView에 접근하므로)
     *
     * @param savedInstanceState 저장된 상태 (null이면 새 Activity 시작)
     * @return InitializationResult ViewModel과 Views를 포함하는 결과 객체
     */
    fun initializeWithoutInputHandlers(savedInstanceState: Bundle?, editorView: android.view.View): InitializationResult {
        Log.d("ComponentInitializer", "Starting component initialization (without input handlers)")

        setupWindow()
        setupWindowInsets()
        setupViewModel(editorView)  // ViewModel을 먼저 초기화 (ToolbarPanel이 필요)
        setupViews()
        connectViewModel()

        Log.d("ComponentInitializer", "Component initialization complete (input handlers deferred)")

        return InitializationResult(viewModel, views)
    }

    /**
     * Window 설정 (상태바, 네비게이션바)
     *
     * 기존 EditorActivity.setupSystemUI() 로직을 호출합니다.
     * Activity의 메서드를 호출하므로 internal 접근 제한자가 필요합니다.
     */
    private fun setupWindow() {
        Log.d("ComponentInitializer", "Setting up window (status bar, navigation bar)")
        activity.setupSystemUI()
    }

    /**
     * WindowInsets 적용 (상태바 영역 침범 방지)
     *
     * 시스템 상태바 높이만큼 패딩을 적용하여 UI 요소가 상태바 영역을 침범하지 않도록 합니다.
     */
    private fun setupWindowInsets() {
        Log.d("ComponentInitializer", "Setting up window insets")

        val rootLayout = activity.findViewById<View>(R.id.root_layout)

        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())

            Log.d("ComponentInitializer", "WindowInsets applied - top: ${systemBars.top}px, " +
                "bottom: ${systemBars.bottom}px, left: ${systemBars.left}px, right: ${systemBars.right}px")

            // 상태바 및 네비게이션바 높이만큼 패딩 적용
            view.setPadding(
                systemBars.left,
                systemBars.top,    // 상태바 높이
                systemBars.right,
                systemBars.bottom  // 네비게이션바 높이
            )

            insets
        }
    }

    /**
     * Views 초기화
     *
     * 모든 UI 컴포넌트를 찾아서 EditorViews 객체로 래핑합니다.
     * MVP Phase 1: ToolbarPanel만 활성화, 나머지는 visibility="gone"
     *
     * Phase 3 Stage 2: ToolbarPanel에 EditorViewModel + RenderingViewModel 전달
     * (과도기 상태 - Stage 3에서 EditorViewModel 제거 예정)
     */
    private fun setupViews() {
        Log.d("ComponentInitializer", "Setting up views")

        // 중앙 편집 영역
        val mainEditorView: MainEditorView = activity.findViewById(R.id.main_editor_view)

        // 우측 도구 패널 (Phase 3 Stage 2: 2개 ViewModel 전달)
        val toolbarPanelView = activity.findViewById<ViewGroup>(R.id.toolbar_panel)
        val toolbarPanel = ToolbarPanel(toolbarPanelView, viewModel, activity.renderingViewModel)
        toolbarPanel.setupTabs()  // HOME 탭만 설정 (MVP)

        // 좌측 페이지 썸네일 (Phase 2)
        val pageThumbnailPanel: PageThumbnailPanel = activity.findViewById(R.id.page_thumbnail_panel)
        // MVP: visibility="gone"이 XML에 설정되어 있음

        // 중앙 상단 편집 툴바 (Phase 2)
        val editorToolbar: EditorToolbar = activity.findViewById(R.id.editor_toolbar)
        // MVP: visibility="gone"이 XML에 설정되어 있음

        // 하단 상태바 (Phase 2)
        val statusBar: StatusBar = activity.findViewById(R.id.status_bar)
        // MVP: visibility="gone"이 XML에 설정되어 있음

        views = EditorViews(
            mainEditorView = mainEditorView,
            toolbarPanel = toolbarPanel,
            pageThumbnailPanel = pageThumbnailPanel,
            editorToolbar = editorToolbar,
            statusBar = statusBar
        )

        Log.d("ComponentInitializer", "Views initialized successfully")
    }

    /**
     * ViewModel 초기화
     *
     * ViewModelProvider를 사용하여 EditorViewModel을 생성합니다.
     * DocunoteApplication에서 DocumentRepository를 주입받습니다 (DI 준비).
     *
     * Phase 2 개선:
     * - EditorActivity가 TextInputViewProvider를 구현
     * - Factory에 viewProvider(activity) 전달
     */
    private fun setupViewModel(editorView: android.view.View) {
        Log.d("ComponentInitializer", "Setting up ViewModel with editorView")

        val app = activity.application as DocunoteApplication
        viewModel = ViewModelProvider(
            activity,
            EditorViewModelFactory(
                context = activity,
                documentRepository = app.documentRepository,
                viewProvider = activity,  // Activity가 TextInputViewProvider 구현
                editorView = editorView  // DOCUNOTE-33 Phase 4: Context Menu anchor
            )
        )[EditorViewModel::class.java]

        Log.d("ComponentInitializer", "ViewModel created successfully with editorView")
    }

    /**
     * ViewModel 연결
     *
     * MainEditorView에 ViewModel과 RenderingPipeline을 연결합니다.
     */
    private fun connectViewModel() {
        Log.d("ComponentInitializer", "Connecting ViewModel to views")

        views.mainEditorView.viewModel = viewModel
        views.mainEditorView.renderingPipeline = viewModel.renderingPipeline

        Log.d("ComponentInitializer", "ViewModel connected successfully")
    }

    /**
     * 초기화 결과 반환 객체
     *
     * ViewModel과 Views를 Activity에 전달하기 위한 데이터 클래스입니다.
     *
     * @param viewModel 초기화된 EditorViewModel
     * @param views 초기화된 모든 View 컴포넌트
     */
    data class InitializationResult(
        val viewModel: EditorViewModel,
        val views: EditorViews
    )
}
