package com.starpiece.docunote.presentation.ui

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsetsController
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.starpiece.docunote.R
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
 * - 키보드 입력 처리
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

    // ViewModel (Jetpack ViewModel)
    private val viewModel: EditorViewModel by viewModels {
        EditorViewModelFactory(applicationContext)
    }

    // Views
    private lateinit var mainEditorView: MainEditorView
    private lateinit var toolbarPanel: ToolbarPanel
    private lateinit var pageThumbnailPanel: PageThumbnailPanel
    private lateinit var editorToolbar: EditorToolbar
    private lateinit var statusBar: StatusBar

    // 키보드 입력 관리 (숨김 EditText)
    private var hiddenEditText: EditText? = null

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

        // 키보드 입력 설정
        setupKeyboardInput()

        // 초기 문서 로드 (또는 새 문서 생성)
        if (savedInstanceState == null) {
            // MVP: 새 빈 문서 생성
            viewModel.createNewDocument()
        }
    }

    /**
     * 시스템 UI 설정 (상태바 다크 그레이, 아이콘 밝은색)
     *
     * 디버깅 목적으로 상태바를 다크 그레이로 설정하여 UI 요소와의 겹침을 시각적으로 확인
     *
     * 주의: setContentView() 이후에 호출해야 window.insetsController가 null이 아님
     */
    private fun setupSystemUI() {
        // 상태바 색상 설정 (colors.xml 리소스 사용)
        @Suppress("DEPRECATION")
        window.statusBarColor = ContextCompat.getColor(this, R.color.status_bar_background)

        // 네비게이션바 색상 설정 (상태바와 동일한 색상으로 일관성 유지)
        @Suppress("DEPRECATION")
        window.navigationBarColor = ContextCompat.getColor(this, R.color.status_bar_background)

        Log.d("EditorActivity", "Status bar color set to: ${window.statusBarColor} (from R.color.status_bar_background)")
        Log.d("EditorActivity", "Navigation bar color set to: ${window.navigationBarColor}")

        // 상태바 아이콘을 밝은 색(흰색)으로 표시 (검은 배경에 적합)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Android 11 (API 30) 이상
            window.insetsController?.apply {
                setSystemBarsAppearance(
                    0, // LIGHT 모드 해제 (어두운 배경에 밝은 아이콘)
                    WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                )
                setSystemBarsAppearance(
                    0, // LIGHT 모드 해제
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                )
            }
            Log.d("EditorActivity", "System UI appearance set (API 30+): dark icons disabled")
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            // Android 6.0 (API 23) ~ Android 10 (API 29)
            @Suppress("DEPRECATION")
            var flags = window.decorView.systemUiVisibility
            flags = flags and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv() // 어두운 상태바 아이콘
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                flags = flags and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv() // 어두운 네비게이션바 아이콘
            }
            window.decorView.systemUiVisibility = flags
            Log.d("EditorActivity", "System UI flags set (API 23-29): flags=$flags")
        }

        Log.d("EditorActivity", "System UI configuration complete: black bars with light icons")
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
     * 키보드 입력 설정
     *
     * MVP Phase 1: 소프트 키보드 입력을 받기 위한 숨김 EditText 사용
     * Phase 2: 하드웨어 키보드 직접 처리
     */
    private fun setupKeyboardInput() {
        // 숨김 EditText 생성 (소프트 키보드 입력용)
        hiddenEditText = EditText(this).apply {
            // 터치 이벤트를 받지 않도록 설정 (키보드 입력만 받음)
            isFocusableInTouchMode = true
            isFocusable = true
            isClickable = false  // 클릭 이벤트 차단
            isEnabled = true  // 키보드 입력은 받아야 함

            // IME 옵션 설정
            imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI

            // 텍스트 변경 리스너
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}

                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    // 입력된 텍스트를 ViewModel에 전달
                    s?.let { text ->
                        if (text.isNotEmpty()) {
                            val newText = text.substring(start, start + count)
                            if (newText.isNotEmpty()) {
                                Log.d("EditorActivity", "Text input detected: '$newText' (start=$start, count=$count)")
                                viewModel.insertText(newText)
                            }
                        }
                    }
                }

                override fun afterTextChanged(s: android.text.Editable?) {
                    // EditText 내용 클리어 (다음 입력 준비)
                    s?.clear()
                }
            })

            // 키 이벤트 리스너 (백스페이스, 엔터, 화살표 등)
            setOnKeyListener { _, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN) {
                    when (keyCode) {
                        KeyEvent.KEYCODE_DEL -> {
                            // Backspace 키
                            Log.d("EditorActivity", "Backspace key detected")
                            viewModel.deleteText()
                            true
                        }
                        KeyEvent.KEYCODE_ENTER -> {
                            // Enter 키
                            Log.d("EditorActivity", "Enter key detected")
                            viewModel.createNewParagraph()
                            true
                        }
                        // 화살표 키
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            Log.d("EditorActivity", "Left arrow key detected")
                            viewModel.moveCursorLeft()
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            Log.d("EditorActivity", "Right arrow key detected")
                            viewModel.moveCursorRight()
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            Log.d("EditorActivity", "Up arrow key detected (Phase 2)")
                            viewModel.moveCursorUp()
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            Log.d("EditorActivity", "Down arrow key detected (Phase 2)")
                            viewModel.moveCursorDown()
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            }
        }

        // 루트 레이아웃에 추가 (크기를 1x1로 설정하여 터치 이벤트를 차단)
        val rootLayout = findViewById<ViewGroup>(android.R.id.content)
        val layoutParams = ViewGroup.LayoutParams(1, 1)  // 1x1 픽셀 크기
        rootLayout.addView(hiddenEditText, layoutParams)

        // MainEditorView 더블탭 콜백 설정
        // - 싱글탭: MainEditorView.handleTap()이 커서 이동 처리
        // - 더블탭: 키보드 표시
        mainEditorView.onDoubleTapListener = {
            Log.d("EditorActivity", "Double-tap callback: showing keyboard")
            hiddenEditText?.requestFocus()
            showKeyboard()
        }

        // 초기 포커스
        hiddenEditText?.requestFocus()
    }

    /**
     * 키보드 표시
     */
    private fun showKeyboard() {
        hiddenEditText?.let { editText ->
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(editText, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    /**
     * 키보드 숨기기
     */
    private fun hideKeyboard() {
        hiddenEditText?.let { editText ->
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(editText.windowToken, 0)
        }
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
     * 뒤로 가기 버튼
     */
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // MVP Phase 1: 바로 종료
        // Phase 2: 저장 여부 확인 다이얼로그
        @Suppress("DEPRECATION")
        super.onBackPressed()
    }
}
