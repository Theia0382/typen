package com.starpiece.docunote.presentation.view

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.R
import com.starpiece.docunote.application.manager.DocumentManager
import com.starpiece.docunote.application.viewmodel.ParagraphViewModel
import com.starpiece.docunote.application.viewmodel.RenderingViewModel
import com.starpiece.docunote.data.serializer.dnote.DnoteFormat
import com.starpiece.docunote.domain.exception.CorruptedContainerException
import com.starpiece.docunote.domain.exception.InvalidDnoteFormatException
import com.starpiece.docunote.domain.exception.UnsupportedFormatVersionException
import com.starpiece.docunote.presentation.compose.navigation.AppNavHost
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.presentation.input.KeyboardShortcutManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 단일 Activity (DOCUNOTE-132).
 *
 * Master HLD v1.2 §1.2 / Library Module HLD v1.0 §8.4 D4 결정에 따라 기존
 * `EditorActivity`를 `MainActivity`로 rename하고, 단일 Activity + Compose Navigation
 * 패턴을 적용한다. NavHost는 [AppNavHost] 컴포저블이 담당한다.
 *
 * 책임 (SRP):
 * - NavHost 호스팅 (AppNavHost 호출)
 * - Activity-level 시스템 통합:
 *   - SAF launcher (CreateDocument / OpenDocument) — DOCUNOTE-127 회귀 0건 보장
 *   - ClipboardManager 통합 (Cut/Copy/Paste/Delete helper 4종)
 *   - KeyboardShortcutManager 초기화
 *   - System UI (statusBar/navigationBar) 색상 설정
 * - EditorScreenHost가 활성화되어 있는 동안에 한해 ViewModel 인스턴스를 임시 보관
 *   ([bindEditorScope] / [unbindEditorScope]) — 본 이슈 임시 우회.
 *   DOCUNOTE-134에서 SAF launcher 자체를 EditorScreenHost로 이전하면서 정리 예정.
 *
 * 본 이슈에서 제거된 책임:
 * - `initializeViewModels()` → EditorScreenHost로 이동
 * - `setContent { EditorScreen(...) }` → AppNavHost + EditorScreenHost로 이동
 * - `observeViewModelEvents()` → 제거 (Compose UI는 collectAsState로 자동 구독,
 *   디버그 로그만 손실, DOCUNOTE-134에서 EditorScreenHost 내부로 이전 검토)
 * - `handleIntentAction(action=save/load extra)` → 제거 (사전 회귀 동의 항목,
 *   DOCUNOTE-134/136에서 LibraryScreen 진입 시 자동 navigate로 대체)
 * - `TestCommandHandler reflection 초기화` → 제거 (사전 회귀 동의 항목,
 *   DOCUNOTE-134에서 EditorScreenHost 내부로 이전)
 *
 * VIEW intent (.dnote 파일 열기) — DOCUNOTE-139:
 * - cold start: [onCreate] 의 `savedInstanceState == null` 분기에서 [extractViewIntent] 후
 *   [pendingViewIntent] 로 hoist.
 * - warm start (singleTop): [onNewIntent] 가 호출되면 `setIntent(intent)` 후 동일하게 hoist.
 * - 실제 importFromStream + navigate 흐름은 [AppNavHost] 의 LaunchedEffect 가 담당 (Stage 2,
 *   DOCUNOTE-149 Stage 5 D1 stream 화).
 */
class MainActivity : ComponentActivity() {

    private companion object {
        const val KEY_SCROLL_Y = "scrollY"
        const val KEY_KEYBOARD_VISIBLE = "keyboardVisible"
        const val TAG = "MainActivity"
    }

    /**
     * ACTION_VIEW intent 를 AppNavHost 로 hoist 하기 위한 state holder (DOCUNOTE-139, A2).
     *
     * - cold start: [onCreate] 에서 `savedInstanceState == null` 일 때만 set (R6 — recreate 재처리 방지).
     * - warm start: [onNewIntent] 에서 set (singleTop, D5).
     * - 소비: AppNavHost LaunchedEffect 가 importFromStream 성공/실패 후 `onViewIntentConsumed`
     *   콜백으로 null 로 reset (Stage 2 결선, DOCUNOTE-149 Stage 5 D1 stream 화).
     *
     * `MutableStateFlow` 사용 근거: NavHost LaunchedEffect 가 Compose 외부에서 emit 되는
     * intent 변화를 collectAsState 로 안정적으로 관찰하기 위함. `mutableStateOf` 도 가능하지만
     * Activity 필드로서 lifecycle-friendly 한 Flow 가 더 자연스럽다.
     */
    private val pendingViewIntent: MutableStateFlow<Intent?> = MutableStateFlow(null)

    /**
     * EditorScreenHost가 활성화되어 있는 동안 ViewModel 인스턴스를 보관하는 임시 스코프.
     *
     * 본 이슈 임시 우회: SAF launcher / Clipboard helper가 Activity Context를 요구하므로
     * MainActivity에 잔존시키되, 실제 ViewModel 인스턴스는 EditorScreenHost가 관리 →
     * DisposableEffect로 [bindEditorScope] / [unbindEditorScope] 호출.
     *
     * DOCUNOTE-134에서 SAF launcher / Clipboard 통합을 EditorScreenHost로 이전하면서 제거.
     */
    private data class EditorScope(
        val paragraphViewModel: ParagraphViewModel,
        val renderingViewModel: RenderingViewModel,
        val documentManager: DocumentManager,
    )

    private var editorScope: EditorScope? = null

    /** 키보드 단축키 관리 */
    private lateinit var keyboardShortcutManager: KeyboardShortcutManager

    // SAF Launchers — DOCUNOTE-127 .dnote vendor MIME
    private val saveDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument(DnoteFormat.MIME_TYPE)
    ) { uri ->
        uri?.let { handleSaveResult(it) }
    }

    private val openDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { handleLoadResult(it) }
    }

    /** Progress Dialog */
    private var progressDialog: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Edge-to-edge 레이아웃
        WindowCompat.setDecorFitsSystemWindows(window, false)

        // System UI 설정
        setupSystemUI()

        // DOCUNOTE-139: cold start ACTION_VIEW 처리 (R6 — savedInstanceState 가드로 recreate 재처리 방지).
        // warm start 는 onNewIntent 에서 별도 처리.
        if (savedInstanceState == null) {
            extractViewIntent(intent)?.let { viewIntent ->
                pendingViewIntent.value = viewIntent
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Cold start ACTION_VIEW captured: data=${viewIntent.data}")
                }
            }
        }

        // Compose UI: 단일 NavHost
        setContent {
            DocunoteTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    AppNavHost(
                        pendingViewIntent = pendingViewIntent.asStateFlow(),
                        onViewIntentConsumed = { pendingViewIntent.value = null },
                    )
                }
            }
        }

        // Activity-level 초기화
        setupKeyboardShortcuts()
        setupBackPressHandler()

        if (savedInstanceState != null) {
            restoreInstanceState(savedInstanceState)
        }

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "MainActivity.onCreate() complete - NavHost active")
        }
    }

    /**
     * Warm start ACTION_VIEW 처리 (singleTop 패턴, DOCUNOTE-139 D5).
     *
     * `setIntent(intent)` 는 singleTop 표준 패턴 — 이후 `getIntent()` 호출이 새 intent 를
     * 반환하도록 보장한다. 이후 [extractViewIntent] 로 ACTION_VIEW 만 필터하여 [pendingViewIntent]
     * 로 hoist.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractViewIntent(intent)?.let { viewIntent ->
            pendingViewIntent.value = viewIntent
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Warm start ACTION_VIEW captured: data=${viewIntent.data}")
            }
        }
    }

    /**
     * ACTION_VIEW + data != null 만 통과시키는 필터 (DOCUNOTE-139, A5 — KISS).
     *
     * vendor MIME 검증, 파일 헤더 검증 등은 importFromStream 단계에서 처리되므로 여기서는
     * 최소 조건만 검사한다. LAUNCHER intent 등은 null 반환으로 무시된다.
     */
    private fun extractViewIntent(intent: Intent?): Intent? {
        if (intent == null) return null
        if (intent.action != Intent.ACTION_VIEW) return null
        if (intent.data == null) return null
        return intent
    }

    // ============================================
    // EditorScope binding (본 이슈 임시 우회)
    // ============================================

    /**
     * EditorScreenHost가 활성화되었음을 알리고 ViewModel 인스턴스를 등록한다.
     *
     * DisposableEffect로 호출되어 EditorScreenHost composable의 lifecycle 동안만
     * SAF launcher / Clipboard helper가 ViewModel에 접근할 수 있도록 한다.
     *
     * 본 이슈 임시 우회. DOCUNOTE-134에서 SAF launcher / Clipboard 통합을
     * EditorScreenHost composable 내부로 이전하면서 제거.
     */
    internal fun bindEditorScope(
        paragraphViewModel: ParagraphViewModel,
        renderingViewModel: RenderingViewModel,
        documentManager: DocumentManager,
    ) {
        editorScope = EditorScope(
            paragraphViewModel = paragraphViewModel,
            renderingViewModel = renderingViewModel,
            documentManager = documentManager,
        )
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "EditorScope bound - VMs registered for SAF/Clipboard helpers")
        }
    }

    /**
     * EditorScreenHost가 dispose 되었음을 알리고 ViewModel 인스턴스 참조를 해제한다.
     */
    internal fun unbindEditorScope() {
        editorScope = null
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "EditorScope unbound")
        }
    }

    // ============================================
    // Cut/Copy/Paste/Delete (EditorScreenHost → MainActivity 위임)
    // ============================================

    /**
     * Cut 액션 처리 — Selection 텍스트를 Clipboard에 복사 후 삭제.
     * EditorScreenHost의 onCutAction 콜백에서 호출.
     */
    internal fun handleCutFromHost(paragraphViewModel: ParagraphViewModel) {
        val text = paragraphViewModel.handleCut()
        if (text != null) {
            val clipboardManager = getSystemService(ClipboardManager::class.java)
            val clip = ClipData.newPlainText("Docunote", text)
            clipboardManager.setPrimaryClip(clip)
            Toast.makeText(this, "잘라내기 완료", Toast.LENGTH_SHORT).show()
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Text cut to clipboard: $text")
            }
        }
    }

    /**
     * Copy 액션 처리 — Selection 텍스트를 Clipboard에 복사.
     */
    internal fun handleCopyFromHost(paragraphViewModel: ParagraphViewModel) {
        val text = paragraphViewModel.handleCopy()
        if (text != null) {
            val clipboardManager = getSystemService(ClipboardManager::class.java)
            val clip = ClipData.newPlainText("Docunote", text)
            clipboardManager.setPrimaryClip(clip)
            Toast.makeText(this, "복사됨", Toast.LENGTH_SHORT).show()
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Text copied to clipboard: $text")
            }
        }
    }

    /**
     * Paste 액션 처리 — Clipboard 텍스트를 현재 위치에 붙여넣기.
     */
    internal fun handlePasteFromHost(paragraphViewModel: ParagraphViewModel) {
        val clipboardManager = getSystemService(ClipboardManager::class.java)
        val clipData = clipboardManager.primaryClip
        if (clipData != null && clipData.itemCount > 0) {
            val text = clipData.getItemAt(0).text?.toString()
            if (!text.isNullOrEmpty()) {
                paragraphViewModel.handlePaste(text)
                Toast.makeText(this, "붙여넣기 완료", Toast.LENGTH_SHORT).show()
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Text pasted from clipboard: $text")
                }
            }
        }
    }

    /**
     * Delete 액션 처리 — Selection 텍스트 삭제.
     */
    internal fun handleDeleteFromHost(paragraphViewModel: ParagraphViewModel) {
        paragraphViewModel.handleDelete()
        Toast.makeText(this, "삭제됨", Toast.LENGTH_SHORT).show()
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Selection deleted")
        }
    }

    // ============================================
    // System UI / Keyboard / Back press
    // ============================================

    /**
     * 시스템 UI (statusBar/navigationBar) 색상 설정.
     */
    internal fun setupSystemUI() {
        window.statusBarColor = ContextCompat.getColor(this, R.color.status_bar_background)
        window.navigationBarColor = ContextCompat.getColor(this, R.color.status_bar_background)

        WindowCompat.getInsetsController(window, window.decorView)?.apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "System UI configuration complete")
        }
    }

    /**
     * 키보드 단축키 설정.
     */
    internal fun setupKeyboardShortcuts() {
        keyboardShortcutManager = KeyboardShortcutManager(this)
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "KeyboardShortcutManager initialized")
        }
    }

    /**
     * 키 이벤트 인터셉트 (하드웨어 키보드 단축키).
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (::keyboardShortcutManager.isInitialized) {
            if (keyboardShortcutManager.handleKeyEvent(event)) {
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    /**
     * Back 버튼 처리 (Modern API).
     *
     * 본 이슈 placeholder: 바로 종료. DOCUNOTE-136에서 NavController.popBackStack
     * 우선 처리 + Library 화면에서 종료 확인 다이얼로그 추가 예정.
     */
    internal fun setupBackPressHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finish()
            }
        })
    }

    /**
     * 상태 복원.
     */
    internal fun restoreInstanceState(savedState: Bundle) {
        val scrollY = savedState.getFloat(KEY_SCROLL_Y, 0f)
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "State restoration pending - scrollY=$scrollY")
        }
    }

    /**
     * 상태 저장.
     */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putFloat(KEY_SCROLL_Y, 0f)
        outState.putBoolean(KEY_KEYBOARD_VISIBLE, false)
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "State saved")
        }
    }

    /**
     * Activity 종료 — 리소스 해제.
     */
    override fun onDestroy() {
        super.onDestroy()
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "onDestroy() called")
        }
    }

    // ============================================
    // 저장/불러오기 (SAF)
    // ============================================

    /**
     * 저장 다이얼로그 표시. EditorScreenHost / Toolbar에서 호출.
     */
    fun saveDocument() {
        val defaultFileName = generateDefaultFileName()
        saveDocumentLauncher.launch(defaultFileName)
    }

    /**
     * 불러오기 다이얼로그 표시. EditorScreenHost / Toolbar에서 호출.
     */
    fun loadDocument() {
        openDocumentLauncher.launch(arrayOf(DnoteFormat.MIME_TYPE))
    }

    /**
     * 저장 결과 처리 — DocumentManager에 위임.
     */
    private fun handleSaveResult(uri: Uri) {
        val documentManager = editorScope?.documentManager
        if (documentManager == null) {
            Log.w(TAG, "handleSaveResult invoked without active EditorScope")
            return
        }

        progressDialog = showProgressDialog("문서를 저장하는 중...")

        lifecycleScope.launch {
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
     * 불러오기 결과 처리 — DocumentManager에 위임.
     */
    private fun handleLoadResult(uri: Uri) {
        val scope = editorScope
        if (scope == null) {
            Log.w(TAG, "handleLoadResult invoked without active EditorScope")
            return
        }

        progressDialog = showProgressDialog("문서를 불러오는 중...")

        lifecycleScope.launch {
            val result = scope.documentManager.loadDocumentFromUri(uri, applicationContext)
            hideProgressDialog(progressDialog)

            result.fold(
                onSuccess = {
                    showToast("문서를 불러왔습니다")
                    scope.renderingViewModel.triggerRender()
                    Log.i(TAG, "Document loaded successfully from URI: $uri")
                },
                onFailure = { e ->
                    val errorMessage = when (e) {
                        is InvalidDnoteFormatException -> e.message ?: "유효한 .dnote 파일이 아닙니다"
                        is CorruptedContainerException -> e.message ?: "문서가 손상되었습니다"
                        is UnsupportedFormatVersionException -> e.message ?: "지원하지 않는 .dnote 형식 버전입니다"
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
     * 기본 파일명 생성 — `docunote_YYYYMMDD_HHmmss.dnote`.
     */
    private fun generateDefaultFileName(): String {
        val dateFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())
        val timestamp = dateFormat.format(Date())
        return "docunote_$timestamp${DnoteFormat.EXTENSION_WITH_DOT}"
    }

    private fun showProgressDialog(message: String): AlertDialog {
        val dialog = AlertDialog.Builder(this)
            .setMessage(message)
            .setCancelable(false)
            .create()
        dialog.show()
        return dialog
    }

    private fun hideProgressDialog(dialog: AlertDialog?) {
        dialog?.dismiss()
    }

    private fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
