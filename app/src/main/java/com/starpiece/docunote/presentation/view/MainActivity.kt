package com.starpiece.docunote.presentation.view

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.R
import com.starpiece.docunote.presentation.compose.navigation.AppNavHost
import com.starpiece.docunote.presentation.compose.screens.editor.LocalTextClipboardHost
import com.starpiece.docunote.presentation.compose.screens.editor.SystemTextClipboardHost
import com.starpiece.docunote.presentation.compose.screens.editor.TextClipboardHost
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 단일 Activity.
 *
 * 단일 Activity + Compose Navigation 패턴을 적용한다. NavHost는 [AppNavHost] 컴포저블이 담당한다.
 *
 * 책임 (SRP):
 * - NavHost 호스팅 (AppNavHost 호출)
 * - Activity-level 시스템 통합:
 *   - System UI (statusBar/navigationBar) 색상 설정
 *   - ACTION_VIEW intent 캡처 → AppNavHost 로 hoist
 * - `EditorScreenHost` 서브트리에 `LocalTextClipboardHost` provide (`setContent` 래핑 — 구현은
 *   [SystemTextClipboardHost]. 삭제 시 편집 화면 진입(`EditorScreenHost` 의 `EditorContent` 합성) 시점에
 *   `error` 로 발화)
 *
 * back 콜백을 등록하지 않는다 — Library 루트의 back 은 플랫폼 기본 처분을 따른다(ADR-0243). 매니페스트의
 * `launchMode="singleTask"` 라 외부 열기는 언제나 앱의 기존 task 의 이 인스턴스가 받는다(ADR-0245).
 *
 * SAF Save/Load launcher 는 보유하지 않는다. Library 진입은 AppNavHost ACTION_VIEW +
 * LibraryScreen Import 로 흡수되며, 화면 구성은 AppNavHost + EditorScreenHost 가 담당한다.
 *
 * VIEW intent (.dnote 파일 열기) 흐름:
 * - cold start: [onCreate] 의 `savedInstanceState == null` 분기에서 [extractViewIntent] 후
 *   [pendingViewIntent] 로 hoist.
 * - warm start (singleTask): [onNewIntent] 가 호출되면 `setIntent(intent)` 후 동일하게 hoist.
 * - 실제 importFromStream + navigate 흐름은 [AppNavHost] 의 LaunchedEffect 가 담당한다.
 */
class MainActivity : ComponentActivity() {

    private companion object {
        const val TAG = "MainActivity"
    }

    /**
     * ACTION_VIEW intent 를 AppNavHost 로 hoist 하기 위한 state holder.
     *
     * - cold start: [onCreate] 에서 `savedInstanceState == null` 일 때만 set (recreate 재처리 방지).
     * - warm start: [onNewIntent] 에서 set (singleTask).
     * - 소비: AppNavHost LaunchedEffect 가 importFromStream 성공/실패 후 `onViewIntentConsumed`
     *   콜백으로 null 로 reset.
     *
     * `MutableStateFlow` 사용 근거: NavHost LaunchedEffect 가 Compose 외부에서 emit 되는
     * intent 변화를 collectAsState 로 안정적으로 관찰하기 위함. `mutableStateOf` 도 가능하지만
     * Activity 필드로서 lifecycle-friendly 한 Flow 가 더 자연스럽다.
     */
    private val pendingViewIntent: MutableStateFlow<Intent?> = MutableStateFlow(null)

    /**
     * 합성 루트에서 provide 하는 텍스트 클립보드 host — 구현 본체는 [SystemTextClipboardHost] 다.
     */
    internal val textClipboardHost: TextClipboardHost = SystemTextClipboardHost(this)

    // testTagsAsResourceId (Compose UI 1.7.3 실험 API) — Compose 루트 semantics 한 곳
    @OptIn(ExperimentalComposeUiApi::class)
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
            CompositionLocalProvider(LocalTextClipboardHost provides textClipboardHost) {
                DocunoteTheme {
                    Surface(
                        // 프레임 측정 모듈(UiAutomator)이 testTag 를 resource-id 로 찾는다 — 시각 · 레이아웃 무영향.
                        // 모든 빌드 유형에 둔다 — 측정 빌드만 UI 트리가 달라지지 않게
                        modifier = Modifier
                            .fillMaxSize()
                            .semantics { testTagsAsResourceId = true },
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        AppNavHost(
                            pendingViewIntent = pendingViewIntent.asStateFlow(),
                            onViewIntentConsumed = { pendingViewIntent.value = null },
                        )
                    }
                }
            }
        }

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "MainActivity.onCreate() complete - NavHost active")
        }
    }

    /**
     * Warm start ACTION_VIEW 처리 (singleTask — 앱 task 의 기존 인스턴스가 새 intent 를 받는다).
     *
     * `setIntent(intent)` 는 onNewIntent 의 표준 패턴 — 이후 `getIntent()` 호출이 새 intent 를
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
     * 형식 검증(앞부분 판정 → ZIP 검사 게이트 → 열기 → 본문 선검증)은 importFromStream
     * 단계에서 처리되므로 여기서는 최소 조건만 검사한다. LAUNCHER intent 등은 null 반환으로
     * 무시된다.
     */
    private fun extractViewIntent(intent: Intent?): Intent? {
        if (intent == null) return null
        if (intent.action != Intent.ACTION_VIEW) return null
        if (intent.data == null) return null
        return intent
    }

    // ============================================
    // System UI
    // ============================================

    /**
     * 시스템 UI (statusBar/navigationBar) 색상 · 모양 설정.
     *
     * 바 색 지정은 API 34 이하에서만 한다 — API 35 이상은 edge-to-edge 가 강제되어 창의 바 색 지정이 무효이고
     * 그 API 는 폐기 예정이다. 밝은 모양 끄기는 모든 버전에 적용한다.
     */
    internal fun setupSystemUI() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            @Suppress("DEPRECATION")
            window.statusBarColor = ContextCompat.getColor(this, R.color.status_bar_background)
            @Suppress("DEPRECATION")
            window.navigationBarColor = ContextCompat.getColor(this, R.color.status_bar_background)
        }

        WindowCompat.getInsetsController(window, window.decorView)?.apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "System UI configuration complete")
        }
    }
}
