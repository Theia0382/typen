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
// legacy ParagraphViewModel / RenderingViewModel 폐기에 따라
// [EditorViewModel] 단일 진입점으로 마이그레이션.
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.presentation.compose.navigation.AppNavHost
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.presentation.input.KeyboardShortcutManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 단일 Activity.
 *
 * Master HLD v1.2 §1.2 / Library Module HLD v1.0 §8.4 에 따라 단일 Activity + Compose
 * Navigation 패턴을 적용한다. NavHost는 [AppNavHost] 컴포저블이 담당한다.
 *
 * 책임 (SRP):
 * - NavHost 호스팅 (AppNavHost 호출)
 * - Activity-level 시스템 통합:
 *   - ClipboardManager 통합 (Cut/Copy/Paste/Delete helper 4종)
 *   - KeyboardShortcutManager 초기화
 *   - System UI (statusBar/navigationBar) 색상 설정
 *   - ACTION_VIEW intent 캡처 → AppNavHost 로 hoist
 * - EditorScreenHost가 활성화되어 있는 동안에 한해 ViewModel 인스턴스를 임시 보관
 *   ([bindEditorScope] / [unbindEditorScope]) — Clipboard helper 가 ParagraphViewModel
 *   접근에 사용한다. 이 보관은 현재 임시 우회이며 EditorScreenHost 내부로의 이관은 미구현이다.
 *
 * SAF Save/Load launcher 는 보유하지 않는다. Library 진입은 AppNavHost ACTION_VIEW +
 * LibraryScreen Import 로 흡수되며, 화면 구성은 AppNavHost + EditorScreenHost 가 담당한다.
 *
 * VIEW intent (.dnote 파일 열기) 흐름:
 * - cold start: [onCreate] 의 `savedInstanceState == null` 분기에서 [extractViewIntent] 후
 *   [pendingViewIntent] 로 hoist.
 * - warm start (singleTop): [onNewIntent] 가 호출되면 `setIntent(intent)` 후 동일하게 hoist.
 * - 실제 importFromStream + navigate 흐름은 [AppNavHost] 의 LaunchedEffect 가 담당한다.
 */
class MainActivity : ComponentActivity() {

    private companion object {
        const val KEY_SCROLL_Y = "scrollY"
        const val KEY_KEYBOARD_VISIBLE = "keyboardVisible"
        const val TAG = "MainActivity"
    }

    /**
     * ACTION_VIEW intent 를 AppNavHost 로 hoist 하기 위한 state holder.
     *
     * - cold start: [onCreate] 에서 `savedInstanceState == null` 일 때만 set (recreate 재처리 방지).
     * - warm start: [onNewIntent] 에서 set (singleTop).
     * - 소비: AppNavHost LaunchedEffect 가 importFromStream 성공/실패 후 `onViewIntentConsumed`
     *   콜백으로 null 로 reset.
     *
     * `MutableStateFlow` 사용 근거: NavHost LaunchedEffect 가 Compose 외부에서 emit 되는
     * intent 변화를 collectAsState 로 안정적으로 관찰하기 위함. `mutableStateOf` 도 가능하지만
     * Activity 필드로서 lifecycle-friendly 한 Flow 가 더 자연스럽다.
     */
    private val pendingViewIntent: MutableStateFlow<Intent?> = MutableStateFlow(null)

    /**
     * EditorScreenHost 활성화 동안의 ViewModel 임시 보관 스코프.
     *
     * 단일 [EditorViewModel] 만 보관한다. Clipboard helper 4종 (Cut / Copy / Paste / Delete) 는
     * [EditorViewModel.dispatch] + [EditorCommand] 로 라우팅된다.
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

        // cold start ACTION_VIEW 처리 (savedInstanceState 가드로 recreate 재처리 방지).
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
     * Warm start ACTION_VIEW 처리 (singleTop 패턴,  D5).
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
     * ACTION_VIEW + data != null 만 통과시키는 필터 (KISS).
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
    // EditorScope binding (임시 우회)
    // ============================================

    /**
     * EditorScreenHost가 활성화되었음을 알리고 ViewModel 인스턴스를 등록한다.
     *
     * DisposableEffect로 호출되어 EditorScreenHost composable의 lifecycle 동안만
     * Clipboard helper 가 ViewModel 에 접근할 수 있도록 한다.
     *
     * 현재 임시 우회이며, Clipboard 통합을 EditorScreenHost composable 내부로 이전하는 것은
     * 미구현이다. Clipboard helper 가 사용하는 ViewModel 만 등록한다.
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

    // legacy ParagraphViewModel.handleCut/Copy/Paste/Delete 폐기.
    //
    // Selection 텍스트 추출 / Clipboard 양방향 결선은 현재 미구현이다 — 향후
    // [com.starpiece.docunote.domain.editor.EditorEngine] 의 selection-aware text extraction
    // helper 와 함께 결선될 예정이다 ([com.starpiece.docunote.domain.editor.Selection] +
    // [com.starpiece.docunote.domain.document.model.Document.text] traversal 기반).
    //
    // 현재 4 개 helper 는 모두 EditorCommand dispatch 로 단순화하여 Clipboard
    // System Service 호출만 보존한다 (Selection 텍스트 추출은 미구현).

    /** Cut — Selection 영역 삭제 (Clipboard 복사 결선은 현재 미구현). */
    internal fun handleCutFromHost(editorViewModel: EditorViewModel) {
        editorViewModel.dispatch(EditorCommand.DeleteBackward)
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Cut dispatched — Clipboard 결선은 향후 영역")
        }
    }

    /** Copy — Selection 텍스트 추출 + Clipboard 복사 결선은 현재 미구현. */
    internal fun handleCopyFromHost(editorViewModel: EditorViewModel) {
        @Suppress("UNUSED_PARAMETER")
        val vm = editorViewModel
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Copy: Selection 추출 + Clipboard 복사 — 향후 영역")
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
     * 현재는 바로 종료한다. NavController.popBackStack 우선 처리 + Library 화면에서 종료
     * 확인 다이얼로그 추가는 미구현이다.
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
