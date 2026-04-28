package com.starpiece.docunote.presentation.compose.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.starpiece.docunote.presentation.compose.screens.editor.EditorScreenHost
import com.starpiece.docunote.presentation.compose.screens.library.LibraryPlaceholderScreen

/**
 * 앱 전역 NavHost.
 *
 * Master HLD v1.2 §1.2 / UI Module HLD v1.1 §4.0의 단일 Activity + Compose Navigation
 * 인프라 진입점. MainActivity의 setContent에서 호출된다.
 *
 * Destinations:
 * - [AppRoutes.LIBRARY] (start): Library placeholder
 *   → DOCUNOTE-136에서 실제 LibraryScreen으로 교체
 * - [AppRoutes.EDITOR_PATTERN]: EditorScreenHost 어댑터
 *   → DOCUNOTE-134/135에서 NavGraph scoped ViewModel + itemId 기반 Document load 전환
 *
 * 본 이슈(DOCUNOTE-132): 인프라 skeleton만. itemId는 EditorScreenHost로 전달되지만 미사용
 * (Document.createEmpty() 패턴 잔존).
 *
 * SRP: NavHost = 라우팅 책임만. ViewModel 초기화는 EditorScreenHost가, Activity-level 책임
 * (SAF launcher, Clipboard, KeyboardShortcut)은 MainActivity가 담당한다.
 *
 * @param navController NavController 인스턴스 (기본값: rememberNavController). 테스트/Preview 용이성.
 * @param modifier Compose Modifier
 */
@Composable
fun AppNavHost(
    navController: NavHostController = rememberNavController(),
    modifier: Modifier = Modifier,
) {
    NavHost(
        navController = navController,
        startDestination = AppRoutes.LIBRARY,
        modifier = modifier,
    ) {
        composable(AppRoutes.LIBRARY) {
            LibraryPlaceholderScreen(
                onOpenEditor = { itemId ->
                    navController.navigate(AppRoutes.editor(itemId))
                }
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
                ?: AppRoutes.EDITOR_NEW_ID
            EditorScreenHost(
                itemId = itemId,
                onNavigateUp = { navController.popBackStack() }
            )
        }
    }
}
