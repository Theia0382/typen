package com.starpiece.docunote.presentation.view

import android.content.Intent
import android.os.Build
import android.os.Bundle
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
import com.starpiece.docunote.application.operation.CompletingOperations
import com.starpiece.docunote.presentation.compose.navigation.AppNavHost
import com.starpiece.docunote.presentation.compose.navigation.ExternalOpenRequests
import com.starpiece.docunote.presentation.compose.screens.editor.LocalElementClipMarker
import com.starpiece.docunote.presentation.compose.screens.editor.LocalTextClipboardHost
import com.starpiece.docunote.presentation.compose.screens.editor.SystemTextClipboardHost
import com.starpiece.docunote.presentation.compose.screens.editor.TextClipboardHost
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.presentation.logging.AndroidLogger
import com.starpiece.docunote.presentation.saf.SafDocumentTransfers
import org.koin.android.ext.android.get
import org.koin.android.ext.android.inject

/**
 * 단일 Activity.
 *
 * 단일 Activity + Compose Navigation 패턴을 적용한다. NavHost는 [AppNavHost] 컴포저블이 담당한다.
 *
 * 책임 (SRP):
 * - NavHost 호스팅 (AppNavHost 호출)
 * - Activity-level 시스템 통합:
 *   - System UI (statusBar/navigationBar) 색상 설정
 *   - ACTION_VIEW intent 캡처 → 외부 열기 가져오기 제출
 * - `EditorScreenHost` 서브트리에 `LocalTextClipboardHost` provide (`setContent` 래핑 — 구현은
 *   [SystemTextClipboardHost]. 삭제 시 편집 화면 진입(`EditorScreenHost` 의 `EditorContent` 합성) 시점에
 *   `error` 로 발화)
 *
 * back 콜백을 등록하지 않는다 — Library 루트의 back 은 플랫폼 기본 처분을 따른다(ADR-0243). 매니페스트의
 * `launchMode="singleTask"` 라 외부 열기는 언제나 앱의 기존 task 의 이 인스턴스가 받는다(ADR-0245).
 *
 * SAF launcher 는 보유하지 않는다 — 화면 구성은 AppNavHost + EditorScreenHost 가 담당한다.
 *
 * VIEW intent (.dnote 파일 열기) 흐름:
 * - cold start: [onCreate] 의 `savedInstanceState == null` 분기에서 [extractViewIntent] 후 [submitExternalOpen].
 *   재생성된 onCreate 는 저장 상태가 있어 같은 intent 를 다시 제출하지 않는다.
 * - warm start (singleTask): [onNewIntent] 가 호출되면 `setIntent(intent)` 후 동일하게 제출.
 * - 제출한 가져오기는 앱 수명에서 끝까지 가고([CompletingOperations]), 등재되면 그 항목 id 가 [ExternalOpenRequests]
 *   대기열에 들어가 [AppNavHost] 가 Editor 로 연다. 캡처한 intent 는 하나도 버리지 않는다.
 */
class MainActivity : ComponentActivity() {

    private companion object {
        const val TAG = "MainActivity"
    }

    private val operations: CompletingOperations by inject()
    private val transfers: SafDocumentTransfers by inject()
    private val externalOpenRequests: ExternalOpenRequests by inject()

    /**
     * 합성 루트에서 provide 하는 텍스트 클립보드 host — 구현 본체는 [SystemTextClipboardHost] 다.
     */
    private val systemClipboardHost = SystemTextClipboardHost(this, fragmentCodec = get())
    internal val textClipboardHost: TextClipboardHost = systemClipboardHost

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
                if (BuildConfig.DEBUG) {
                    AndroidLogger.debug(TAG, "Cold start ACTION_VIEW captured: data=${viewIntent.data}")
                }
                submitExternalOpen(viewIntent)
            }
        }

        // Compose UI: 단일 NavHost
        setContent {
            CompositionLocalProvider(
                LocalTextClipboardHost provides textClipboardHost,
                LocalElementClipMarker provides systemClipboardHost,
            ) {
                DocunoteTheme {
                    Surface(
                        // 프레임 측정 모듈(UiAutomator)이 testTag 를 resource-id 로 찾는다 — 시각 · 레이아웃 무영향.
                        // 모든 빌드 유형에 둔다 — 측정 빌드만 UI 트리가 달라지지 않게
                        modifier = Modifier
                            .fillMaxSize()
                            .semantics { testTagsAsResourceId = true },
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        AppNavHost()
                    }
                }
            }
        }

        if (BuildConfig.DEBUG) {
            AndroidLogger.debug(TAG, "MainActivity.onCreate() complete - NavHost active")
        }
    }

    /**
     * Warm start ACTION_VIEW 처리 (singleTask — 앱 task 의 기존 인스턴스가 새 intent 를 받는다).
     *
     * `setIntent(intent)` 는 onNewIntent 의 표준 패턴 — 이후 `getIntent()` 호출이 새 intent 를
     * 반환하도록 보장한다. 이후 [extractViewIntent] 로 ACTION_VIEW 만 필터하여 [submitExternalOpen] 으로 제출한다.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractViewIntent(intent)?.let { viewIntent ->
            if (BuildConfig.DEBUG) {
                AndroidLogger.debug(TAG, "Warm start ACTION_VIEW captured: data=${viewIntent.data}")
            }
            submitExternalOpen(viewIntent)
        }
    }

    /**
     * 외부 열기 가져오기를 앱 수명에서 시작한다 — 등재되면 그 항목 id 를 [ExternalOpenRequests] 에 넣어 내비게이션 호스트가
     * Library 위로 교체해 연다(ADR-0242). 실패는 가져오기가 알린다. Activity 가 사라져도 가져오기는 끝까지 간다.
     */
    private fun submitExternalOpen(viewIntent: Intent) {
        val uri = viewIntent.data ?: return
        operations.launch {
            transfers.importForOpen(uri)?.let { item -> externalOpenRequests.offer(item.id) }
        }
    }

    /**
     * ACTION_VIEW + data != null 만 통과시키는 필터 (KISS).
     *
     * 형식 검증(앞부분 판정 → ZIP 검사 게이트 → 열기 → 본문 선검증)은 가져오기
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
            AndroidLogger.debug(TAG, "System UI configuration complete")
        }
    }
}
