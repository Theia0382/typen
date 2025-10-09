package com.starpiece.docunote.presentation.ui

import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.starpiece.docunote.DocunoteApplication
import com.starpiece.docunote.R
import com.starpiece.docunote.presentation.ui.input.InvisibleIMEEditText
import com.starpiece.docunote.presentation.ui.view.MainEditorView
import com.starpiece.docunote.presentation.ui.view.PageThumbnailPanel
import com.starpiece.docunote.presentation.ui.view.EditorToolbar
import com.starpiece.docunote.presentation.ui.view.StatusBar
import com.starpiece.docunote.presentation.ui.view.ToolbarPanel
import kotlinx.coroutines.launch

/**
 * 메인 편집 Activity (MVP Phase 1 - 3단 레이아웃)
 *
 * 책임:
 * - 3단 레이아웃 UI 컴포넌트 생명주기 관리
 * - ViewModel 초기화 및 연결
 * - StateFlow 구독 및 UI 업데이트
 * - 키보드 입력 처리 (InvisibleIMEEditText 사용)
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
class EditorActivity : AppCompatActivity() {

    // 상태 복원 키 (Configuration change 대응)
    private companion object {
        const val KEY_SCROLL_Y = "scrollY"
        const val KEY_KEYBOARD_VISIBLE = "keyboardVisible"
    }

    // ViewModel (Jetpack ViewModel) - DocumentRepository 주입
    private val viewModel: EditorViewModel by viewModels {
        val app = application as DocunoteApplication
        EditorViewModelFactory(
            applicationContext,
            app.documentRepository  // Application에서 DI
        )
    }

    // Views
    private lateinit var mainEditorView: MainEditorView
    private lateinit var toolbarPanel: ToolbarPanel
    private lateinit var pageThumbnailPanel: PageThumbnailPanel
    private lateinit var editorToolbar: EditorToolbar
    private lateinit var statusBar: StatusBar

    // 키보드 입력 관리 (InvisibleIMEEditText)
    private var imeEditText: InvisibleIMEEditText? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Edge-to-edge 레이아웃 활성화 (상태바 뒤로 그리기)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        setContentView(R.layout.activity_editor)

        // 시스템 UI 설정 (상태바 검은색 + WindowInsets 처리)
        setupSystemUI()

        // WindowInsets 적용 (상태바 영역 침범 방지)
        setupWindowInsets()

        // Views 초기화
        setupViews()

        // ViewModel 연결
        connectViewModel()

        // StateFlow 구독
        observeViewModel()

        // 키보드 입력 설정 (InvisibleIMEEditText 사용)
        setupKeyboardInput()

        // Back 버튼 처리 (Modern API)
        setupBackPressHandler()

        // 초기 문서 로드 (또는 새 문서 생성)
        if (savedInstanceState == null) {
            // Intent로 전달된 액션 확인 (테스트용)
            handleIntentAction()
        } else {
            // 상태 복원 (Configuration change 대응)
            restoreInstanceState(savedInstanceState)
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
    private fun restoreInstanceState(savedState: Bundle) {
        // 스크롤 위치 복원 (layout 완료 후 실행)
        val scrollY = savedState.getFloat(KEY_SCROLL_Y, 0f)
        mainEditorView.post {
            mainEditorView.scrollToY(scrollY)
            Log.d("EditorActivity", "State restored - scrollY=$scrollY")
        }

        // 키보드 상태 복원 (약간의 딜레이 필요)
        if (savedState.getBoolean(KEY_KEYBOARD_VISIBLE, false)) {
            imeEditText?.postDelayed({
                imeEditText?.requestFocus()
                showKeyboard()
                Log.d("EditorActivity", "State restored - keyboard shown")
            }, 100)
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
                            viewModel.saveDocument(path)
                            Log.i("EditorActivity", "✅ Document saved successfully to: $path")
                        } catch (e: Exception) {
                            Log.e("EditorActivity", "❌ Failed to save document", e)
                        }
                    }
                } else {
                    Log.e("EditorActivity", "❌ Save action requires 'path' extra")
                    viewModel.createNewDocument()
                }
            }
            "load" -> {
                if (path != null) {
                    lifecycleScope.launch {
                        try {
                            viewModel.loadDocument(path)
                            Log.i("EditorActivity", "✅ Document loaded successfully from: $path")
                        } catch (e: Exception) {
                            Log.e("EditorActivity", "❌ Failed to load document", e)
                            // 실패 시 빈 문서 생성
                            viewModel.createNewDocument()
                        }
                    }
                } else {
                    Log.e("EditorActivity", "❌ Load action requires 'path' extra")
                    viewModel.createNewDocument()
                }
            }
            else -> {
                // 액션이 없으면 새 문서 생성
                viewModel.createNewDocument()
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
    private fun setupSystemUI() {
        // 상태바 색상 설정 (colors.xml 리소스 사용)
        window.statusBarColor = ContextCompat.getColor(this, R.color.status_bar_background)

        // 네비게이션바 색상 설정 (상태바와 동일한 색상으로 일관성 유지)
        window.navigationBarColor = ContextCompat.getColor(this, R.color.status_bar_background)

        Log.d("EditorActivity", "Status bar color set to: ${window.statusBarColor}")
        Log.d("EditorActivity", "Navigation bar color set to: ${window.navigationBarColor}")

        // Modern API 사용 (WindowCompat - API 23+ 통합 지원)
        // 상태바 아이콘을 밝은 색(흰색)으로 표시 (검은 배경에 적합)
        WindowCompat.getInsetsController(window, window.decorView)?.apply {
            isAppearanceLightStatusBars = false  // 어두운 배경에 밝은 아이콘
            isAppearanceLightNavigationBars = false  // 네비게이션바도 동일
        }

        Log.d("EditorActivity", "System UI configuration complete: dark bars with light icons")
    }

    /**
     * WindowInsets 적용 (상태바 영역 침범 방지)
     *
     * 시스템 상태바 높이만큼 패딩을 적용하여 UI 요소가 상태바 영역을 침범하지 않도록 함
     */
    private fun setupWindowInsets() {
        val rootLayout = findViewById<View>(R.id.root_layout)

        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())

            Log.d("EditorActivity", "WindowInsets applied - top: ${systemBars.top}px, " +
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
     */
    private fun setupViews() {
        // 중앙 편집 영역
        mainEditorView = findViewById(R.id.main_editor_view)

        // 우측 도구 패널
        val toolbarPanelView = findViewById<ViewGroup>(R.id.toolbar_panel)
        toolbarPanel = ToolbarPanel(toolbarPanelView, viewModel)
        toolbarPanel.setupTabs()  // HOME 탭만 설정 (MVP)

        // 좌측 페이지 썸네일 (Phase 2)
        pageThumbnailPanel = findViewById(R.id.page_thumbnail_panel)
        // MVP: visibility="gone"이 XML에 설정되어 있음

        // 중앙 상단 편집 툴바 (Phase 2)
        editorToolbar = findViewById(R.id.editor_toolbar)
        // MVP: visibility="gone"이 XML에 설정되어 있음

        // 하단 상태바 (Phase 2)
        statusBar = findViewById(R.id.status_bar)
        // MVP: visibility="gone"이 XML에 설정되어 있음
    }

    /**
     * ViewModel 연결
     */
    private fun connectViewModel() {
        // MainEditorView에 ViewModel과 RenderingPipeline 연결
        mainEditorView.viewModel = viewModel
        mainEditorView.renderingPipeline = viewModel.renderingPipeline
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
     * 키보드 입력 설정 (InvisibleIMEEditText 사용)
     *
     * MVP Phase 1: InvisibleIMEEditText로 입력 처리 로직 캡슐화
     * Phase 2: 하드웨어 키보드 직접 처리
     *
     * 개선 효과:
     * - 입력 로직 분리로 Activity 코드 간소화 (229줄 → 30줄)
     * - 메모리 누수 방지 (cleanup() 메서드)
     * - 테스트 가능성 향상 (IMECallbacks 인터페이스)
     */
    private fun setupKeyboardInput() {
        // InvisibleIMEEditText 생성
        imeEditText = InvisibleIMEEditText(this, object : InvisibleIMEEditText.IMECallbacks {
            override fun onTextCommitted(text: String) = viewModel.insertText(text)
            override fun onComposingText(text: String) = viewModel.setComposingText(text)
            override fun onBackspace() = viewModel.deleteText()
            override fun onForwardDelete() = viewModel.deleteForward()
            override fun onEnter() = viewModel.createNewParagraph()
            override fun onArrowKey(direction: InvisibleIMEEditText.ArrowDirection) {
                when (direction) {
                    InvisibleIMEEditText.ArrowDirection.LEFT -> viewModel.moveCursorLeft()
                    InvisibleIMEEditText.ArrowDirection.RIGHT -> viewModel.moveCursorRight()
                    InvisibleIMEEditText.ArrowDirection.UP -> viewModel.moveCursorUp()
                    InvisibleIMEEditText.ArrowDirection.DOWN -> viewModel.moveCursorDown()
                }
            }
        })

        // 루트 레이아웃에 추가 (1x1 픽셀, 화면 왼쪽 상단)
        val rootLayout = findViewById<ViewGroup>(android.R.id.content)
        val layoutParams = ViewGroup.MarginLayoutParams(1, 1)
        rootLayout.addView(imeEditText, layoutParams)

        // Z-order 조정 (가장 뒤로)
        imeEditText?.z = -100f

        // MainEditorView 더블탭 콜백 설정
        // - 싱글탭: MainEditorView.handleTap()이 커서 이동 처리
        // - 더블탭: 키보드 표시
        mainEditorView.onDoubleTapListener = {
            Log.d("EditorActivity", "Double-tap callback: showing keyboard")
            imeEditText?.requestFocus()
            showKeyboard()
        }

        // 초기 포커스 (딜레이를 두어 레이아웃 완료 후 포커스 요청)
        imeEditText?.post {
            imeEditText?.requestFocus()
            val hasFocus = imeEditText?.hasFocus() ?: false
            Log.d("EditorActivity", "Initial focus requested: hasFocus=$hasFocus")
        }
    }

    /**
     * 키보드 표시
     */
    private fun showKeyboard() {
        imeEditText?.let { editText ->
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(editText, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    /**
     * 키보드 숨기기
     */
    private fun hideKeyboard() {
        imeEditText?.let { editText ->
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(editText.windowToken, 0)
        }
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
    private fun setupBackPressHandler() {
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
        outState.putBoolean(KEY_KEYBOARD_VISIBLE, imeEditText?.hasFocus() == true)

        Log.d("EditorActivity", "State saved - scrollY=${mainEditorView.getCurrentScrollY()}, keyboardVisible=${imeEditText?.hasFocus()}")
    }

    /**
     * Activity 종료 (메모리 누수 방지)
     *
     * 모든 리스너와 리소스를 해제하여 메모리 누수를 방지합니다.
     *
     * 해제 대상:
     * - InvisibleIMEEditText 리스너 (TextWatcher, KeyListener, FocusListener)
     * - MainEditorView 콜백 (onDoubleTapListener)
     * - InvisibleIMEEditText View 제거
     */
    override fun onDestroy() {
        super.onDestroy()

        Log.d("EditorActivity", "onDestroy() called - cleaning up resources")

        // InvisibleIMEEditText 리소스 정리
        imeEditText?.cleanup()

        // View 제거
        val rootLayout = findViewById<ViewGroup>(android.R.id.content)
        rootLayout?.removeView(imeEditText)

        // 참조 해제
        imeEditText = null
        mainEditorView.onDoubleTapListener = null

        Log.d("EditorActivity", "onDestroy() complete - all resources released")
    }
}
