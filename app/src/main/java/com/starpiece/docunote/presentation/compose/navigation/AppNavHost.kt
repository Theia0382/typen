package com.starpiece.docunote.presentation.compose.navigation

import android.content.Intent
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.presentation.compose.screens.editor.EditorScreenHost
import com.starpiece.docunote.presentation.compose.screens.library.LibraryScreen
import com.starpiece.docunote.presentation.compose.screens.library.dnoteImportDisplayName
import com.starpiece.docunote.presentation.compose.util.withMainResume
import com.starpiece.docunote.presentation.util.importFailureMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.koin.core.context.GlobalContext

/**
 * 앱 전역 NavHost.
 *
 * 단일 Activity + Compose Navigation 인프라 진입점. MainActivity의 setContent에서 호출된다.
 *
 * Destinations:
 * - [AppRoutes.LIBRARY] (start): [LibraryScreen] — 그리드 + 카드 + FAB
 * - [AppRoutes.EDITOR_PATTERN]: [EditorScreenHost] 어댑터 — itemId 기반 파일 로드 + 자동 저장
 *
 * # itemId 발급 정책
 *
 * `EDITOR_NEW_ID` sentinel 분기는 없으며 itemId 는 항상 유효 UUID 다. LibraryScreen 의 FAB
 * 흐름이 `LibraryRepository.createDocument()` 를 선행한 후 발급된 id 로 navigate 한다.
 * itemId 누락 시 즉시 `error()` — 잘못된 호출 경로를 fail-fast 로 감지한다.
 *
 * # 외부 진입 결선
 *
 * [pendingViewIntent], [onViewIntentConsumed] 파라미터로 MainActivity 가 hoist 한 ACTION_VIEW
 * intent state 를 NavHost 가 collect 한다. `pendingViewIntent` 가 emit 한 ACTION_VIEW intent 를
 * [collectAsStateWithLifecycle] 로 관찰하고, [LibraryRepository.importFromStream] suspend 호출 후
 * 성공 시 [AppRoutes.editor] 로 navigate, 실패 시 Toast 를 표시한다. try/catch/finally 구조에서
 * finally 의 [onViewIntentConsumed] 호출이 동일 intent 의 재처리를 차단한다 (recompose 시
 * LaunchedEffect 재실행 방지).
 *
 * # InputStream 수신 계약
 *
 * Domain Layer 순수성을 위해 [LibraryRepository.importFromStream] 은 [java.io.InputStream]
 * 만 수신한다. 따라서 ContentResolver.openInputStream 호출 + use 블록 close 책임이 본 NavHost 에
 * 있으며, SAF 메타데이터에서 displayName 추출 ([dnoteImportDisplayName]) 도 호출자 책임이다.
 *
 * ## ACTION_VIEW 흐름
 *
 * 1. MainActivity 가 cold/warm start 의 ACTION_VIEW intent 를 [pendingViewIntent]
 *    StateFlow 로 hoist.
 * 2. 본 NavHost 가 [collectAsStateWithLifecycle] 로 emit 을 관찰 → 변경 시 LaunchedEffect 트리거.
 * 3. ContentResolver.openInputStream(uri) → [LibraryRepository.importFromStream] 를 suspend
 *    호출 (Dispatchers.IO 처리). SAF 메타데이터 displayName 추출 후 인자 전달.
 * 4. 성공: [navController] 가 startDestination(library) 위에 editor/{itemId} push →
 *    백 스택 = [library, editor]. 사용자 "뒤로" → library 표시.
 * 5. 실패: Toast — [importFailureMessage] 가 예외 타입별로 생성한 문면 (LibraryScreen
 *    의 importLauncher 와 동일 매퍼 사용) + library 잔존 (startDestination 자동 — 별도
 *    navigate 없음).
 * 6. finally: [onViewIntentConsumed] 호출 → MainActivity 가 `pendingViewIntent.value = null`
 *    로 reset → 다음 LaunchedEffect 트리거에서 `viewIntent == null` 분기로 즉시 return.
 *
 * SRP: NavHost = 라우팅 + 외부 진입 결선 책임. ViewModel 초기화는 EditorScreenHost가, Activity-level
 * 책임(시스템 UI · ACTION_VIEW 캡처 · 텍스트 클립보드 host provide)은 MainActivity가 담당한다.
 *
 * @param navController NavController 인스턴스 (기본값: rememberNavController). 테스트/Preview 용이성.
 * @param pendingViewIntent MainActivity 가 hoist 한 ACTION_VIEW intent state.
 *   기본값은 항상 `null` 을 emit 하는 빈 StateFlow — Preview / 테스트 / 외부 진입 미사용 시 안전.
 * @param onViewIntentConsumed import 완료 후 (성공/실패 무관) 호출되는 콜백. MainActivity 의
 *   `pendingViewIntent.value = null` 로 mapping 되어 동일 intent 재처리를 방지한다.
 * @param modifier Compose Modifier
 */
@Composable
fun AppNavHost(
    navController: NavHostController = rememberNavController(),
    pendingViewIntent: StateFlow<Intent?> = MutableStateFlow<Intent?>(null).asStateFlow(),
    onViewIntentConsumed: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // ACTION_VIEW intent 결선
    // Koin DI — LibraryScreen / EditorScreenHost 와 동일 패턴.
    val context = LocalContext.current
    val libraryRepository: LibraryRepository = remember { GlobalContext.get().get() }

    // pendingViewIntent collect (lifecycle-aware). 값은 Activity 가 메인 스레드에서 쓰므로 수집 문맥을
    // 따로 두지 않는다(메인이 아닌 스레드에서 값을 내는 흐름만 수집 문맥을 메인으로 — ui-assembly Spec UI-INV7).
    val viewIntent: Intent? by pendingViewIntent.collectAsStateWithLifecycle()

    // ACTION_VIEW intent 변경 시 importFromStream + navigate
    // key = viewIntent: null → non-null 전이에서만 1회 트리거. finally 의 onViewIntentConsumed
    // 가 즉시 null 로 reset 하므로 동일 intent 재처리는 발생하지 않는다.
    //
    // ContentResolver.openInputStream + use 블록 책임은 본 호출 사이트.
    // SAF 메타데이터 displayName 추출 → Repository 인자 전달 (null 이면 문서 metadata 표시명 폴백).
    LaunchedEffect(viewIntent) {
        val intent = viewIntent ?: return@LaunchedEffect
        val uri = intent.data ?: run {
            // extractViewIntent 에서 이미 data != null 만 통과시키지만 방어적 분기.
            onViewIntentConsumed()
            return@LaunchedEffect
        }
        val resolver = context.contentResolver
        try {
            val safDisplayName = dnoteImportDisplayName(resolver, uri)
            val item = withMainResume {
                withContext(Dispatchers.IO) {
                    val input = resolver.openInputStream(uri)
                        ?: throw java.io.IOException("Cannot open input stream for URI: $uri")
                    input.use { stream ->
                        libraryRepository.importFromStream(stream, safDisplayName)
                    }
                }
            }
            if (BuildConfig.DEBUG) {
                Log.d(
                    TAG,
                    "ACTION_VIEW import succeeded: id=${item.id}, " +
                        "displayName=${item.displayName}",
                )
            }
            // stack=[library] 위에 editor/{itemId} push → [library, editor].
            // 사용자 "뒤로" → popBackStack → library 표시 (자연 동작, TaskStackBuilder 불필요).
            navController.navigate(AppRoutes.editor(item.id))
        } catch (c: kotlinx.coroutines.CancellationException) {
            throw c
        } catch (t: Throwable) {
            // Library 잔존 (startDestination 자동, 별도 navigate 없음).
            // LibraryScreen.importLauncher 와 동일 매퍼 사용 (DRY).
            Log.w(TAG, "ACTION_VIEW import failed", t)
            Toast.makeText(
                context,
                importFailureMessage(t),
                Toast.LENGTH_SHORT,
            ).show()
        } finally {
            // 성공/실패 무관 항상 consume → recompose 시 LaunchedEffect 재실행 방지.
            // MainActivity 가 pendingViewIntent.value = null 로 reset 하므로 다음 트리거는
            // viewIntent == null 분기로 즉시 return.
            onViewIntentConsumed()
        }
    }

    NavHost(
        navController = navController,
        startDestination = AppRoutes.LIBRARY,
        modifier = modifier,
    ) {
        composable(AppRoutes.LIBRARY) {
            // 이동 입력은 이 항목이 RESUMED 일 때만 받는다 — 연타가 Editor 를 두 번 쌓지 않는다
            val openEditor = rememberResumedOnly<String> { itemId ->
                navController.navigate(AppRoutes.editor(itemId))
            }
            LibraryScreen(onOpenEditor = openEditor)
        }
        composable(
            route = AppRoutes.EDITOR_PATTERN,
            arguments = listOf(
                navArgument(AppRoutes.EDITOR_ARG_ITEM_ID) { type = NavType.StringType }
            )
        ) { backStackEntry ->
            val itemId = backStackEntry.arguments
                ?.getString(AppRoutes.EDITOR_ARG_ITEM_ID)
                ?: error("itemId is required for editor destination")
            // 위로 이동의 모든 경로(앱 바 · 불러오기 실패 대화상자 닫기 · 복구 거절)가 이 한 람다를 지난다 —
            // 연타가 시작 destination 까지 꺼내지 않는다
            val navigateUp = rememberResumedOnly { navController.popBackStack() }
            EditorScreenHost(
                itemId = itemId,
                onNavigateUp = navigateUp,
            )
        }
    }
}

private const val TAG = "AppNavHost"
