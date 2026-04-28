package com.starpiece.docunote.presentation.compose.navigation

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.starpiece.docunote.presentation.compose.screens.editor.EditorScreenHost
import com.starpiece.docunote.presentation.compose.screens.library.LibraryScreen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 앱 전역 NavHost.
 *
 * Master HLD v1.2 §1.2 / UI Module HLD v1.1 §4.0의 단일 Activity + Compose Navigation
 * 인프라 진입점. MainActivity의 setContent에서 호출된다.
 *
 * Destinations:
 * - [AppRoutes.LIBRARY] (start): [LibraryScreen] — 그리드 + 카드 + FAB (DOCUNOTE-136)
 * - [AppRoutes.EDITOR_PATTERN]: [EditorScreenHost] 어댑터
 *   → DOCUNOTE-138에서 itemId 기반 파일 로드 + 자동 저장 도입
 *
 * # DOCUNOTE-136 변경
 *
 * - `LibraryPlaceholderScreen` 제거 → [LibraryScreen] 으로 교체 (실제 그리드 + 카드 + FAB).
 *
 * # DOCUNOTE-138 변경
 *
 * - `EDITOR_NEW_ID` sentinel 분기 제거. itemId 는 항상 유효 UUID 가정 (Planning P5).
 *   LibraryScreen 의 FAB 흐름이 `LibraryRepository.createDocument()` 를
 *   선행한 후 발급된 id 로 navigate 한다.
 * - itemId 누락 시 즉시 `error()` — 잘못된 호출 경로를 fail-fast 로 감지.
 *
 * # DOCUNOTE-139 변경 (Stage 1)
 *
 * - 신규 파라미터 [pendingViewIntent], [onViewIntentConsumed] 추가 (D3 — MainActivity 가
 *   intent state 를 hoist 하여 NavHost 가 collect).
 * - **Stage 1 시점에서는 파라미터 정의만 추가** — LaunchedEffect collect / importFromUri /
 *   navigate 결선은 Stage 2 에서 추가된다. 이로써 MainActivity 변경과 NavHost 결선을
 *   별도 commit 으로 분리할 수 있다 (SRP per commit).
 *
 * SRP: NavHost = 라우팅 책임만. ViewModel 초기화는 EditorScreenHost가, Activity-level 책임
 * (Clipboard, KeyboardShortcut)은 MainActivity가 담당한다.
 *
 * @param navController NavController 인스턴스 (기본값: rememberNavController). 테스트/Preview 용이성.
 * @param pendingViewIntent MainActivity 가 hoist 한 ACTION_VIEW intent state (DOCUNOTE-139).
 *   기본값은 항상 `null` 을 emit 하는 빈 StateFlow — Preview / 테스트 / 외부 진입 미사용 시 안전.
 * @param onViewIntentConsumed import 완료 후 호출되는 콜백 (Stage 2 에서 사용). MainActivity 의
 *   `pendingViewIntent.value = null` 로 mapping 되어 동일 intent 재처리를 방지한다.
 * @param modifier Compose Modifier
 */
@Suppress("UNUSED_PARAMETER") // Stage 1: 파라미터 정의만 추가, Stage 2 에서 결선됨 (DOCUNOTE-139).
@Composable
fun AppNavHost(
    navController: NavHostController = rememberNavController(),
    pendingViewIntent: StateFlow<Intent?> = MutableStateFlow<Intent?>(null).asStateFlow(),
    onViewIntentConsumed: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // DOCUNOTE-139 Stage 1: 파라미터 정의만 추가 — collect / LaunchedEffect 결선은 Stage 2.
    // 현재는 외부 진입 흐름이 결선되어 있지 않아 LAUNCHER 진입과 100% 동일하게 동작한다.
    // Stage 2 에서 다음 흐름이 추가될 예정:
    //   val viewIntent by pendingViewIntent.collectAsState()
    //   LaunchedEffect(viewIntent) { ... importFromUri + navigate + onViewIntentConsumed() ... }
    NavHost(
        navController = navController,
        startDestination = AppRoutes.LIBRARY,
        modifier = modifier,
    ) {
        composable(AppRoutes.LIBRARY) {
            LibraryScreen(
                onOpenEditor = { itemId ->
                    navController.navigate(AppRoutes.editor(itemId))
                },
            )
        }
        composable(
            route = AppRoutes.EDITOR_PATTERN,
            arguments = listOf(
                navArgument(AppRoutes.EDITOR_ARG_ITEM_ID) { type = NavType.StringType }
            )
        ) { backStackEntry ->
            val itemId = backStackEntry.arguments
                ?.getString(AppRoutes.EDITOR_ARG_ITEM_ID)
                ?: error("itemId is required for editor destination (DOCUNOTE-138)")
            EditorScreenHost(
                itemId = itemId,
                onNavigateUp = { navController.popBackStack() }
            )
        }
    }
}
