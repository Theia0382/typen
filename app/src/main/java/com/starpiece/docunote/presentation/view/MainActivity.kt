package com.starpiece.docunote.presentation.view

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.annotation.VisibleForTesting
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
// [EditorViewModel] 단일 진입점.
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.presentation.compose.navigation.AppNavHost
import com.starpiece.docunote.presentation.compose.screens.editor.LocalTextClipboardHost
import com.starpiece.docunote.presentation.compose.screens.editor.TextClipboardHost
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.presentation.util.normalizeClipboardLineBreaks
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
 *   - ClipboardManager 통합 (Cut/Copy/Paste/Delete helper + 붙여넣기 활성 술어)
 *   - System UI (statusBar/navigationBar) 색상 설정
 *   - ACTION_VIEW intent 캡처 → AppNavHost 로 hoist
 * - `EditorScreenHost` 서브트리에 `LocalTextClipboardHost` provide (`setContent` 래핑 —
 *   삭제 시 편집 화면 진입(`EditorScreenHost` 의 `EditorContent` 합성) 시점에 `error` 로 발화)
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
     * [TextClipboardHost] 프로덕션 구현 — Cut/Copy/Paste/Delete/canPaste 5 override 를
     * 각 helper 로 라우팅한다. `internal` 인 이유는 이 위임 객체의 라우팅 5 override 자체를
     * `MainActivityClipboardHostTest` 가 직접 관측하기 위해서다.
     */
    internal val textClipboardHost: TextClipboardHost = object : TextClipboardHost {
        override fun cut(editorViewModel: EditorViewModel) = handleCutFromHost(editorViewModel)
        override fun copy(editorViewModel: EditorViewModel) = handleCopyFromHost(editorViewModel)
        override fun paste(editorViewModel: EditorViewModel) = handlePasteFromHost(editorViewModel)
        override fun delete(editorViewModel: EditorViewModel) = handleDeleteFromHost(editorViewModel)
        override fun canPaste(): Boolean = canPasteFromHost()
    }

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

        // Activity-level 초기화
        setupBackPressHandler()

        if (BuildConfig.DEBUG) {
            Log.d(TAG, "MainActivity.onCreate() complete - NavHost active")
        }
    }

    /**
     * Warm start ACTION_VIEW 처리 (singleTop 패턴).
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
    // Cut/Copy/Paste/Delete (EditorScreenHost → MainActivity 위임)
    // ============================================

    // Cut/Copy/Paste/Delete clipboard 결선.
    //
    // Copy/Cut 은 [EditorViewModel.selectedText] (domain 순수 추출)로 얻은 텍스트를
    // [clipboardWriter] 로 시스템 클립보드에 쓴다. Cut/Delete 는 [EditorCommand.DeleteSelection]
    // 을 dispatch해 선택 범위를 삭제한다(editor Spec §4.2.4 — 단일 transaction, reflow 포함).
    // Paste 는 클립보드 개행을 [normalizeClipboardLineBreaks] 로 도메인 개행(`\n` 단일)으로
    // 정규화한 뒤 [EditorCommand.InsertText] 로 dispatch한다.

    /**
     * 클립보드 plain text 쓰기 — 성공은 예외 미발생을 뜻한다.
     *
     * `internal fun interface` + `@VisibleForTesting internal var` 로 두어 테스트가 쓰기
     * 실패 경로(예외 시나리오)를 주입할 수 있는 seam 을 제공한다.
     *
     * 기본 구현의 예외 갈래(`RuntimeException` → `false`)는 테스트가 이 seam 을 교체해
     * 실패를 주입하므로 기본 구현 본체가 자동 테스트로 실행되지 않는다 — 실기기 관측 항목으로
     * 남는다.
     */
    internal fun interface PlainTextClipboardWriter {
        fun write(text: String): Boolean
    }

    @VisibleForTesting
    internal var clipboardWriter: PlainTextClipboardWriter = PlainTextClipboardWriter { text ->
        try {
            getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("Docunote", text))
            true
        } catch (e: RuntimeException) {
            Log.w(TAG, "clipboard write failed", e)
            false
        }
    }

    /**
     * Cut — 선택 텍스트를 클립보드에 쓴 뒤 [EditorCommand.DeleteSelection] 을 dispatch한다.
     *
     * 순서(쓰기 → dispatch)가 원자성 근거다 — 쓰기가 실패하면 삭제를 생략해
     * "클립보드는 비어 있는데 원문이 삭제됨" 을 막는다. 반대로 쓰기는 성공했는데 문서가
     * 바뀌지 않는 경로가 둘 있다 — 해상 불가 selection
     * ([com.starpiece.docunote.domain.editor.ExecutionOutcome.NoOp] 강등)과 흐름 경계만
     * 덮은 선택(실 삭제 구간이 0 개인
     * [com.starpiece.docunote.domain.editor.ExecutionOutcome.Success]). 둘 다 실사용
     * 노출이 낮고 클립보드 내용은 그대로 유지되므로 수용한다.
     */
    internal fun handleCutFromHost(editorViewModel: EditorViewModel) {
        val text = editorViewModel.selectedText()
        if (text.isEmpty()) return
        if (!clipboardWriter.write(text)) return
        editorViewModel.dispatch(EditorCommand.DeleteSelection)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(this, "잘라내기 완료", Toast.LENGTH_SHORT).show()
        }
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Text cut to clipboard: len=${text.length}")
        }
    }

    /**
     * Copy — [EditorViewModel.selectedText] 로 추출한 선택 텍스트를 시스템 클립보드에 쓴다.
     *
     * 빈 문자열(선택 없음/collapsed)이면 클립보드를 건드리지 않는다. Android 13(API 33, TIRAMISU)
     * 이상은 시스템이 자체 복사 확인 UI 를 표시하므로 앱 Toast 를 생략해 이중 안내를 피한다.
     */
    internal fun handleCopyFromHost(editorViewModel: EditorViewModel) {
        val text = editorViewModel.selectedText()
        if (text.isEmpty()) return
        if (!clipboardWriter.write(text)) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(this, "복사 완료", Toast.LENGTH_SHORT).show()
        }
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Text copied to clipboard: len=${text.length}")
        }
    }

    /**
     * Paste — Clipboard 텍스트를 [normalizeClipboardLineBreaks] 로 정규화한 뒤 현재 위치에
     * [EditorCommand.InsertText] 로 dispatch한다. 선택이 활성이면 프롤로그가 선택을 대체한다
     * (editor Spec §4.1.4).
     *
     * 확인 Toast 를 두지 않는다 — 삽입 텍스트의 가시화와 커서 추종이 곧 피드백이다
     * (editor Spec §24.4).
     */
    internal fun handlePasteFromHost(editorViewModel: EditorViewModel) {
        val clipboardManager = getSystemService(ClipboardManager::class.java)
        val clipData = clipboardManager.primaryClip
        if (clipData != null && clipData.itemCount > 0) {
            val text = clipData.getItemAt(0).text?.toString()
            if (!text.isNullOrEmpty()) {
                val normalized = normalizeClipboardLineBreaks(text)
                editorViewModel.dispatch(EditorCommand.InsertText(normalized))
                if (BuildConfig.DEBUG) {
                    Log.d(
                        TAG,
                        "Text pasted from clipboard: rawLen=${text.length} " +
                            "normalizedLen=${normalized.length} lineBreaksNormalized=${normalized != text}",
                    )
                }
            }
        }
    }

    /**
     * 클립보드에 `text/plain` 또는 `text/html` MIME 타입 데이터가 있는지 조회한다 — 붙여넣기
     * 항목의 활성 여부(editor Spec §24.4 항목 활성 규칙) 결선용 host 술어다.
     *
     * 두 MIME 타입을 개별 조회하는 이유: [ClipDescription.hasMimeType] 에 `text` 타입의 전체
     * 서브타입 와일드카드를 넘기면 `text/uri-list` 등 텍스트가 아닌 서브타입까지 매치되어
     * URI·Intent 클립에서도 활성으로 오판한다. `text/plain` 은 [ClipData.newPlainText] 클립을,
     * `text/html` 은 [ClipData.newHtmlText] 클립(description 이 `text/html` 단독을 싣고
     * `text/plain` 을 포함하지 않는다)을 포착한다.
     *
     * 클립보드 **내용**을 읽지 않고 [ClipboardManager.getPrimaryClipDescription] 의 MIME 타입만
     * 조회한다 — Android 12(API 31)+ 의 클립보드 접근 알림 Toast 는 내용 read 에서만 발화하므로,
     * 이 조회 자체는 그 알림을 유발하지 않는다.
     *
     * 앱 전환 후 복귀 직후에는 이 조회가 창이 실제 focus 를 되찾기 전에 먼저 일어날 수 있어,
     * 그 짧은 창에서는 클립보드 서비스가 갱신 전 값을 돌려줄 수 있다 — 텍스트 메뉴는 이 조회
     * 시점보다 뒤늦게 새로 열리므로 실사용 경로에서는 드러나지 않는다.
     */
    internal fun canPasteFromHost(): Boolean {
        val clipboardManager = getSystemService(ClipboardManager::class.java)
        val description = clipboardManager.primaryClipDescription
        return clipboardManager.hasPrimaryClip() &&
            (description?.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) == true ||
                description?.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML) == true)
    }

    /**
     * Delete — [EditorCommand.DeleteSelection] dispatch. Toast 없음 — 하이라이트 소멸이
     * 곧 삭제 완료의 시각 피드백이라 별도 안내가 불필요하다.
     */
    internal fun handleDeleteFromHost(editorViewModel: EditorViewModel) {
        editorViewModel.dispatch(EditorCommand.DeleteSelection)
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "Selection deleted via EditorCommand.DeleteSelection")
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
     * Back 버튼 처리 (Modern API).
     *
     * 이 콜백은 항상 활성이며 [finish] 만 한다. 합성 쪽 처리기(내비게이션 호스트의 back 처리,
     * Editor 화면의 메뉴 닫기 처리기 등)는 합성 시점에 등록되어 이 콜백보다 나중에 등록되므로
     * back 을 먼저 받는다 — back 우선순위는 등록 순서에 의존한다. 그 결과 이 콜백은 백 스택에
     * 이전 항목이 없는 Library 루트에서만 실제로 실행되어 Activity 를 종료한다(Android 12 이상의
     * 루트 런처 Activity 기본 동작인 task 후면 이동을 따르지 않는다).
     */
    internal fun setupBackPressHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finish()
            }
        })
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
