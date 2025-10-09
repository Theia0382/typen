package com.starpiece.docunote.presentation.ui

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsetsController
import android.text.InputType
import android.text.Spannable
import android.view.inputmethod.BaseInputConnection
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
            // Intent로 전달된 액션 확인 (테스트용)
            handleIntentAction()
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
     *
     * 한글 IME 처리:
     * - composing 중(ㄱ, 가 조합 중)에는 EditText에만 표시
     * - composition 완료 시(완성된 글자)만 ViewModel에 전달
     * - 백스페이스: composing 중이면 EditText 자체 처리, 완료 시 ViewModel 호출
     *
     * 엔터 후 회색 화면 문제 해결:
     * - EditText가 화면에 나타나는 문제 방지
     * - visibility = GONE (INVISIBLE이 아님)
     * - 배경 투명, 단일 줄 강제, 선택 불가, 화면 밖 배치
     * - 포커스 변경 시에도 GONE 유지
     */
    private fun setupKeyboardInput() {
        // 숨김 EditText 생성 (소프트 키보드 입력용)
        hiddenEditText = EditText(this).apply {
            // 터치 이벤트를 받지 않도록 설정 (키보드 입력만 받음)
            isFocusableInTouchMode = true
            isFocusable = true
            isClickable = false  // 클릭 이벤트 차단
            isEnabled = true  // 키보드 입력은 받아야 함

            // 단일 줄 모드 강제 (엔터 시 크기 변화 방지)
            setSingleLine(true)
            maxLines = 1

            // IME 옵션 설정
            imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_ACTION_NONE
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS

            // 배경 제거 (투명) - 회색 화면 방지
            background = null
            setBackgroundColor(Color.TRANSPARENT)

            // 선택 불가능 (선택 핸들 방지)
            isLongClickable = false
            setTextIsSelectable(false)

            // 초기에는 VISIBLE로 설정 (포커스 획득 위해)
            // 포커스 획득 후 INVISIBLE로 변경
            visibility = View.VISIBLE

            // 완전히 투명하게 (보이지는 않음)
            alpha = 0f

            // 텍스트 색상도 투명 (만약을 위해)
            setTextColor(Color.TRANSPARENT)
            setHintTextColor(Color.TRANSPARENT)

            // 포커스 변경 리스너 (항상 투명 유지)
            setOnFocusChangeListener { view, hasFocus ->
                Log.d("EditorActivity", "hiddenEditText focus changed: $hasFocus, visibility=${view.visibility}")
                // 투명도 유지
                if (view.alpha != 0f) {
                    Log.d("EditorActivity", "WARNING: alpha changed to ${view.alpha}, forcing 0f")
                    view.alpha = 0f
                }
                // 배경 강제 제거 (안전장치)
                view.background = null
            }

            // 텍스트 변경 리스너
            addTextChangedListener(object : android.text.TextWatcher {
                private var lastComposingText: CharSequence? = null

                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
                    // composing 상태 저장 (한글 조합 중인지 확인)
                    if (s is Spannable) {
                        val composingStart = BaseInputConnection.getComposingSpanStart(s)
                        val composingEnd = BaseInputConnection.getComposingSpanEnd(s)
                        if (composingStart >= 0 && composingEnd >= 0) {
                            lastComposingText = s.subSequence(composingStart, composingEnd)
                            Log.d("EditorActivity", "beforeTextChanged: composing='$lastComposingText' (start=$composingStart, end=$composingEnd)")
                        } else {
                            lastComposingText = null
                        }
                    }

                    // 디버깅: EditText 전체 내용 출력
                    Log.d("EditorActivity", "beforeTextChanged: EditText full text='$s' (length=${s?.length})")
                }

                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    s?.let { text ->
                        // 디버깅: EditText 전체 내용 출력
                        Log.d("EditorActivity", "onTextChanged: EditText full text='$text' (length=${text.length}, start=$start, before=$before, count=$count)")

                        // composing 상태 확인 (한글 조합 중)
                        val isComposing = if (text is Spannable) {
                            val composingStart = BaseInputConnection.getComposingSpanStart(text)
                            val composingEnd = BaseInputConnection.getComposingSpanEnd(text)
                            val hasComposing = composingStart >= 0 && composingEnd >= 0

                            if (hasComposing) {
                                val composingText = text.subSequence(composingStart, composingEnd).toString()
                                Log.d("EditorActivity", "onTextChanged: COMPOSING RANGE - start=$composingStart, end=$composingEnd, text='$composingText'")
                                // ViewModel에 composing 텍스트 전달 (실시간 표시)
                                viewModel.setComposingText(composingText)
                            } else {
                                // 조합 종료
                                Log.d("EditorActivity", "onTextChanged: NO COMPOSING (composingStart=$composingStart, composingEnd=$composingEnd)")
                                viewModel.setComposingText("")
                            }

                            hasComposing
                        } else {
                            Log.d("EditorActivity", "onTextChanged: text is NOT Spannable")
                            viewModel.setComposingText("")
                            false
                        }

                        // composing이 아니고, 새 텍스트가 추가된 경우만 처리
                        if (!isComposing && count > 0 && text.isNotEmpty()) {
                            val newText = text.substring(start, start + count)
                            if (newText.isNotEmpty()) {
                                Log.d("EditorActivity", "Text committed: '$newText' (start=$start, count=$count)")
                                viewModel.insertText(newText)
                            }
                        }
                    }
                }

                override fun afterTextChanged(s: android.text.Editable?) {
                    s?.let { editable ->
                        // composing 상태 확인
                        val composingStart = BaseInputConnection.getComposingSpanStart(editable)
                        val composingEnd = BaseInputConnection.getComposingSpanEnd(editable)
                        val isComposing = composingStart >= 0 && composingEnd >= 0

                        // 디버깅: EditText 전체 내용 및 composing 상태 출력
                        Log.d("EditorActivity", "afterTextChanged: EditText='$editable' (length=${editable.length}), isComposing=$isComposing (start=$composingStart, end=$composingEnd)")

                        // composing이 아니면 EditText 내용 클리어 (다음 입력 준비)
                        if (!isComposing && editable.isNotEmpty()) {
                            Log.d("EditorActivity", "afterTextChanged: clearing EditText (no composition)")
                            editable.clear()
                        } else if (isComposing) {
                            Log.d("EditorActivity", "afterTextChanged: keeping composing text (composition in progress)")
                        }
                    }
                }
            })

            // 키 이벤트 리스너 (백스페이스, Delete, 엔터, 화살표 등)
            setOnKeyListener { view, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN) {
                    when (keyCode) {
                        KeyEvent.KEYCODE_DEL -> {
                            // Backspace 키 (커서 앞 삭제)
                            // composing 중이면 EditText가 자체 처리 (ㄱ → 삭제)
                            // composing이 아니면 ViewModel 호출 (완성된 글자 삭제)
                            val editText = view as? EditText
                            val isComposing = editText?.text?.let { text ->
                                if (text is Spannable) {
                                    val composingStart = BaseInputConnection.getComposingSpanStart(text)
                                    composingStart >= 0
                                } else {
                                    false
                                }
                            } ?: false

                            if (isComposing) {
                                Log.d("EditorActivity", "Backspace during composition: let EditText handle it")
                                false  // EditText가 처리하도록 함
                            } else {
                                Log.d("EditorActivity", "Backspace key: deleting committed text")
                                viewModel.deleteText()
                                true
                            }
                        }
                        KeyEvent.KEYCODE_FORWARD_DEL -> {
                            // Delete 키 (커서 뒤 삭제)
                            Log.d("EditorActivity", "Delete key detected")
                            viewModel.deleteForward()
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

        // 루트 레이아웃에 추가 (1x1 픽셀, 화면 왼쪽 상단)
        // 주의: 0x0 크기나 화면 밖 배치는 Android가 포커스를 거부함
        val rootLayout = findViewById<ViewGroup>(android.R.id.content)
        val layoutParams = ViewGroup.MarginLayoutParams(1, 1).apply {
            // 화면 왼쪽 상단 구석 (보이지 않지만 포커스는 가능)
            leftMargin = 0
            topMargin = 0
        }
        rootLayout.addView(hiddenEditText, layoutParams)

        // Z-order 조정 (가장 뒤로)
        hiddenEditText?.z = -100f

        // MainEditorView 더블탭 콜백 설정
        // - 싱글탭: MainEditorView.handleTap()이 커서 이동 처리
        // - 더블탭: 키보드 표시
        mainEditorView.onDoubleTapListener = {
            Log.d("EditorActivity", "Double-tap callback: showing keyboard")
            hiddenEditText?.requestFocus()
            showKeyboard()
        }

        // 초기 포커스 (딜레이를 두어 레이아웃 완료 후 포커스 요청)
        hiddenEditText?.post {
            hiddenEditText?.requestFocus()
            val hasFocus = hiddenEditText?.hasFocus() ?: false
            Log.d("EditorActivity", "Initial focus requested: hasFocus=$hasFocus")
            if (!hasFocus) {
                Log.e("EditorActivity", "ERROR: Failed to get focus on hiddenEditText")
            }
        }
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
     * 하드웨어 키 이벤트 처리 (adb shell input keyevent용)
     *
     * 이 메서드는 하드웨어 키보드 및 adb shell input keyevent로부터 전달되는
     * 키 이벤트를 가장 먼저 받습니다.
     *
     * setOnKeyListener는 EditText에만 적용되어 소프트 키보드 입력만 받지만,
     * dispatchKeyEvent는 Activity 레벨에서 모든 키 이벤트를 받습니다.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        Log.d("EditorActivity", "=== dispatchKeyEvent called ===")
        Log.d("EditorActivity", "  keyCode: ${event.keyCode}, action: ${event.action}, " +
            "actionString: ${if (event.action == KeyEvent.ACTION_DOWN) "DOWN" else "UP"}")

        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_ENTER -> {
                    Log.d("EditorActivity", "=== ENTER KEY PRESSED (dispatchKeyEvent) ===")
                    Log.d("EditorActivity", "hiddenEditText: $hiddenEditText")
                    hiddenEditText?.let { editText ->
                        Log.d("EditorActivity", "  - width: ${editText.width}, height: ${editText.height}")
                        Log.d("EditorActivity", "  - x: ${editText.x}, y: ${editText.y}")
                        Log.d("EditorActivity", "  - visibility: ${editText.visibility} (0=VISIBLE, 4=INVISIBLE, 8=GONE)")
                        Log.d("EditorActivity", "  - alpha: ${editText.alpha}")
                        Log.d("EditorActivity", "  - hasFocus: ${editText.hasFocus()}")
                        Log.d("EditorActivity", "  - text: '${editText.text}'")
                        Log.d("EditorActivity", "  - background: ${editText.background}")
                        Log.d("EditorActivity", "  - isShown: ${editText.isShown}")
                    }

                    viewModel.createNewParagraph()

                    Log.d("EditorActivity", "=== AFTER createNewParagraph ===")
                    hiddenEditText?.let { editText ->
                        Log.d("EditorActivity", "  - width: ${editText.width}, height: ${editText.height}")
                        Log.d("EditorActivity", "  - visibility: ${editText.visibility} (0=VISIBLE, 4=INVISIBLE, 8=GONE)")
                        Log.d("EditorActivity", "  - hasFocus: ${editText.hasFocus()}")

                        // 엔터 후 EditText 상태 강제 복원 (투명 유지)
                        editText.post {
                            // VISIBLE 유지 (포커스를 받으려면 VISIBLE이어야 함)
                            if (editText.visibility != View.VISIBLE) {
                                Log.d("EditorActivity", "  - WARNING: visibility changed to ${editText.visibility}, forcing VISIBLE")
                                editText.visibility = View.VISIBLE
                            }
                            // 투명도 강제 설정 (보이지는 않음)
                            if (editText.alpha != 0f) {
                                Log.d("EditorActivity", "  - WARNING: alpha changed to ${editText.alpha}, forcing 0f")
                                editText.alpha = 0f
                            }
                            // 배경 제거 (회색 화면 방지)
                            if (editText.background != null) {
                                Log.d("EditorActivity", "  - WARNING: background is not null, removing")
                                editText.background = null
                            }
                            // 포커스 강제 복원 (중요!)
                            editText.requestFocus()
                            editText.postDelayed({
                                if (!editText.hasFocus()) {
                                    Log.e("EditorActivity", "  - ERROR: Focus restoration failed after Enter!")
                                    editText.requestFocus()
                                } else {
                                    Log.d("EditorActivity", "  - Focus successfully restored")
                                }
                            }, 50)
                            Log.d("EditorActivity", "  - Post-fix: visibility=${editText.visibility}, alpha=${editText.alpha}, hasFocus=${editText.hasFocus()}, background=${editText.background}")
                        }
                    }

                    return true  // 이벤트 소비
                }
                KeyEvent.KEYCODE_DEL -> {
                    Log.d("EditorActivity", "Backspace key (dispatchKeyEvent)")
                    // composing 중이면 EditText가 처리하도록 super 호출
                    val editText = hiddenEditText
                    val isComposing = editText?.text?.let { text ->
                        if (text is Spannable) {
                            val composingStart = BaseInputConnection.getComposingSpanStart(text)
                            composingStart >= 0
                        } else {
                            false
                        }
                    } ?: false

                    if (isComposing) {
                        Log.d("EditorActivity", "  - composing active, let EditText handle it")
                        return super.dispatchKeyEvent(event)
                    } else {
                        Log.d("EditorActivity", "  - no composing, delete committed text")
                        viewModel.deleteText()
                        return true
                    }
                }
                KeyEvent.KEYCODE_FORWARD_DEL -> {
                    Log.d("EditorActivity", "Delete key (dispatchKeyEvent)")
                    viewModel.deleteForward()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    Log.d("EditorActivity", "Left arrow (dispatchKeyEvent)")
                    viewModel.moveCursorLeft()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    Log.d("EditorActivity", "Right arrow (dispatchKeyEvent)")
                    viewModel.moveCursorRight()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_UP -> {
                    Log.d("EditorActivity", "Up arrow (dispatchKeyEvent)")
                    viewModel.moveCursorUp()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    Log.d("EditorActivity", "Down arrow (dispatchKeyEvent)")
                    viewModel.moveCursorDown()
                    return true
                }
            }
        }

        // 처리하지 않은 키는 상위로 전달 (EditText의 setOnKeyListener가 받음)
        return super.dispatchKeyEvent(event)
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
