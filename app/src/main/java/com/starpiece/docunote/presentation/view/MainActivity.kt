package com.starpiece.docunote.presentation.view

import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.R
// DOCUNOTE-158 Stage 1 (UDQ-1 = A): v1 ParagraphViewModel / RenderingViewModel 폐기에 따라
// v2 [EditorViewModel] 단일 진입점으로 마이그레이션.
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.presentation.compose.navigation.AppNavHost
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.presentation.input.KeyboardShortcutManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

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
 *   - ClipboardManager 통합 (Cut/Copy/Paste/Delete helper 4종)
 *   - KeyboardShortcutManager 초기화
 *   - System UI (statusBar/navigationBar) 색상 설정
 *   - ACTION_VIEW intent 캡처 → AppNavHost 로 hoist (DOCUNOTE-139)
 * - EditorScreenHost가 활성화되어 있는 동안에 한해 ViewModel 인스턴스를 임시 보관
 *   ([bindEditorScope] / [unbindEditorScope]) — Clipboard helper 가 ParagraphViewModel
 *   접근에 사용. DOCUNOTE-134 후속 이슈에서 EditorScreenHost 내부로 이관 예정.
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
 * # DOCUNOTE-149 Stage 10 (D4 + UDQ-3): SAF Save/Load launcher dead code 제거
 *
 * 본 Stage 에서 제거된 책임:
 * - `saveDocumentLauncher` / `openDocumentLauncher` (SAF CreateDocument / OpenDocument)
 *   — DOCUNOTE-138 이후 외부 호출 사이트 0건의 dead code (실측 grep 검증).
 *   Library 진입은 AppNavHost ACTION_VIEW + LibraryScreen Import 로 흡수됨.
 * - `saveDocument()` / `loadDocument()` 트리거 메서드 — 외부 호출 0건.
 * - `handleSaveResult` / `handleLoadResult` — `DocumentManager` Deprecated 메서드 호출처
 *   (Stage 10 에서 함께 제거).
 * - `generateDefaultFileName` / `progressDialog` / `showProgressDialog` /
 *   `hideProgressDialog` / `showToast` — SAF Save/Load 흐름 전용 헬퍼 (dead).
 *
 * VIEW intent (.dnote 파일 열기) 흐름은 정상 유지 — DOCUNOTE-139:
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
     * 본 이슈 임시 우회: Clipboard helper 4종 (Cut/Copy/Paste/Delete) 이 Activity Context
     * 와 ParagraphViewModel 접근을 함께 요구하므로 MainActivity 에 잔존시키되, 실제 ViewModel
     * 인스턴스는 EditorScreenHost 가 관리 → DisposableEffect 로 [bindEditorScope] /
     * [unbindEditorScope] 호출.
     *
     * DOCUNOTE-134 후속 이슈에서 Clipboard 통합을 EditorScreenHost 로 이전하면서 제거 예정.
     *
     * # DOCUNOTE-149 Stage 10 (D4 + UDQ-3)
     *
     * 기존 `documentManager` 필드는 SAF launcher (saveDocumentToUri / loadDocumentFromUri)
     * 호출에만 사용되었으나, 본 Stage 에서 SAF Save / Load 흐름과 Deprecated 메서드를
     * 일괄 제거하여 dead reference 가 되었으므로 함께 제거.
     */
    /**
     * EditorScreenHost 활성화 동안의 ViewModel 임시 보관 스코프.
     *
     * # DOCUNOTE-158 Stage 1 (UDQ-1 = A) 변경
     *
     * v1 5 ViewModel cascading 폐기에 따라 단일 [EditorViewModel] 만 보관합니다.
     * Clipboard helper 4종 (Cut / Copy / Paste / Delete) 는 [EditorViewModel.dispatch]
     * + [EditorCommand] 로 라우팅됩니다.
     */
    private data class EditorScope(
        val editorViewModel: EditorViewModel,
    )

    private var editorScope: EditorScope? = null

    /** 키보드 단축키 관리 */
    private lateinit var keyboardShortcutManager: KeyboardShortcutManager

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
     * Clipboard helper 가 ViewModel 에 접근할 수 있도록 한다.
     *
     * 본 이슈 임시 우회. DOCUNOTE-134 후속 이슈에서 Clipboard 통합을 EditorScreenHost
     * composable 내부로 이전하면서 제거 예정.
     *
     * # DOCUNOTE-149 Stage 10 (D4 + UDQ-3)
     *
     * SAF Save/Load 흐름 제거에 따라 `documentManager` 인자를 제거하고 Clipboard helper
     * 가 사용하는 두 ViewModel 만 등록하도록 시그니처 단순화.
     */
    internal fun bindEditorScope(
        editorViewModel: EditorViewModel,
    ) {
        editorScope = EditorScope(editorViewModel = editorViewModel)
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "EditorScope bound - EditorViewModel registered for Clipboard helpers")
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

    // DOCUNOTE-158 Stage 1 (UDQ-1 = A): v1 ParagraphViewModel.handleCut/Copy/Paste/Delete 폐기.
    //
    // Selection 텍스트 추출 / Clipboard 양방향 결선 본문은 Stage 2 ~ 6 영역에서 v2
    // [com.starpiece.docunote.domain.editor.EditorEngine] 의 selection-aware text extraction
    // helper 와 함께 결선됩니다 (현재 [com.starpiece.docunote.domain.editor.Selection] +
    // [com.starpiece.docunote.domain.document.model.Document.text] traversal 기반).
    //
    // 본 Stage 시점에는 4 개 helper 모두 EditorCommand dispatch 로 단순화하여 Clipboard
    // System Service 호출만 보존합니다 (Selection 텍스트 추출은 후속 Stage 영역).

    /** Cut — Selection 영역 삭제 (Clipboard 복사 결선은 Stage 2 ~ 6 영역). */
    internal fun handleCutFromHost(editorViewModel: EditorViewModel) {
        editorViewModel.dispatch(EditorCommand.DeleteBackward)
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "[DOCUNOTE-158 Stage 1] Cut dispatched — Clipboard 결선은 Stage 2 ~ 6 영역")
        }
    }

    /** Copy — Stage 2 ~ 6 영역에서 Selection 텍스트 추출 + Clipboard 복사 결선 예정. */
    internal fun handleCopyFromHost(editorViewModel: EditorViewModel) {
        @Suppress("UNUSED_PARAMETER")
        val vm = editorViewModel
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "[DOCUNOTE-158 Stage 1] Copy: Selection 추출 + Clipboard 복사 — Stage 2 ~ 6 영역")
        }
    }

    /** Paste — Clipboard 텍스트를 현재 위치에 [EditorCommand.InsertText] 로 dispatch. */
    internal fun handlePasteFromHost(editorViewModel: EditorViewModel) {
        val clipboardManager = getSystemService(ClipboardManager::class.java)
        val clipData = clipboardManager.primaryClip
        if (clipData != null && clipData.itemCount > 0) {
            val text = clipData.getItemAt(0).text?.toString()
            if (!text.isNullOrEmpty()) {
                editorViewModel.dispatch(EditorCommand.InsertText(text))
                Toast.makeText(this, "붙여넣기 완료", Toast.LENGTH_SHORT).show()
                if (BuildConfig.DEBUG) {
                    Log.d(TAG, "Text pasted from clipboard: $text")
                }
            }
        }
    }

    /** Delete — Selection 영역 삭제 ([EditorCommand.DeleteBackward] dispatch). */
    internal fun handleDeleteFromHost(editorViewModel: EditorViewModel) {
        editorViewModel.dispatch(EditorCommand.DeleteBackward)
        Toast.makeText(this, "삭제됨", Toast.LENGTH_SHORT).show()
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Selection deleted via EditorCommand.DeleteBackward")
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
}
