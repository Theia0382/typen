package com.starpiece.typen.presentation.compose.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.starpiece.typen.presentation.compose.screens.editor.EditorScreenHost
import com.starpiece.typen.presentation.compose.screens.library.LibraryScreen
import com.starpiece.typen.presentation.compose.screens.licenses.OpenSourceLicensesScreen
import com.starpiece.typen.presentation.compose.util.rememberResumedOnly
import kotlinx.coroutines.Dispatchers
import org.koin.compose.koinInject

/**
 * 앱 전역 NavHost.
 *
 * 단일 Activity + Compose Navigation 인프라 진입점. MainActivity의 setContent에서 호출된다.
 *
 * Destinations:
 * - [AppRoutes.LIBRARY] (start): [LibraryScreen] — 그리드 + 카드 + FAB
 * - [AppRoutes.EDITOR_PATTERN]: [EditorScreenHost] 어댑터 — itemId 기반 파일 로드 + 자동 저장
 * - [AppRoutes.LICENSES]: [OpenSourceLicensesScreen] — 번들 서드파티 고지 전문 (Library 앱 바 더보기 메뉴에서 진입)
 *
 * # itemId 발급 정책
 *
 * `EDITOR_NEW_ID` sentinel 분기는 없으며 itemId 는 항상 유효 UUID 다. LibraryScreen 의 FAB
 * 흐름은 Library 상태 보유자가 문서를 만든 뒤 그 생성 완료 사건(`onOpenCreated`)의 id 로 navigate 한다.
 * itemId 누락 시 즉시 `error()` — 잘못된 호출 경로를 fail-fast 로 감지한다.
 *
 * # 이동 입력의 재진입 가드
 *
 * Library 카드 선택 · 라이선스 진입과 Editor · 라이선스 화면의 위로 이동은 그 destination 이 RESUMED 일 때만
 * 받는다([rememberResumedOnly]) — 이동 전환 동안 나가는 화면에 들어온 연타가 같은 화면을 두 번 쌓거나 시작
 * destination 까지 꺼내지 않는다.
 *
 * # 외부 열기 (ACTION_VIEW)
 *
 * MainActivity 가 캡처한 문서를 앱 수명에서 가져오고, 등재된 항목 id 를 [ExternalOpenRequests] 대기열에 넣는다. 이
 * 호스트는 대기열을 수명 인지 방식으로 관찰해 머리 항목을 Library 위로 교체해 열고([openEditorReplacingStack] —
 * 결과 백 스택 `[library, editor(id)]`, ADR-0242), 연 그 id 하나만 꺼낸다. 이 효과는 NavHost 바깥이라 destination
 * 이동으로 취소되지 않고, 화면이 STARTED 아래일 때 끝난 가져오기는 대기열에 남았다가 다시 보일 때 열린다. 가져오기
 * 실패는 가져오기 쪽이 알린다.
 *
 * SRP: NavHost = 라우팅 + 외부 열기 대기열 소비. ViewModel 초기화는 EditorScreenHost가, Activity-level
 * 책임(시스템 UI · ACTION_VIEW 캡처 · 텍스트 클립보드 host provide)은 MainActivity가 담당한다.
 *
 * @param navController NavController 인스턴스 (기본값: rememberNavController). 테스트/Preview 용이성.
 * @param modifier Compose Modifier
 */
@Composable
fun AppNavHost(
    navController: NavHostController = rememberNavController(),
    modifier: Modifier = Modifier,
) {
    val externalOpenRequests: ExternalOpenRequests = koinInject()

    // 대기열은 앱 수명 가져오기(IO)가 갱신한다 — 수집 문맥을 메인으로 둔다(ui-assembly Spec UI-INV7)
    val pendingExternalOpens by externalOpenRequests.pending
        .collectAsStateWithLifecycle(context = Dispatchers.Main.immediate)

    // 머리 항목을 열고 그 id 만 꺼낸다 — 이동과 꺼냄 사이에 중단점이 없어 연 id 를 잃거나 두 번 열지 않는다
    LaunchedEffect(pendingExternalOpens) {
        val head = pendingExternalOpens.firstOrNull() ?: return@LaunchedEffect
        navController.openEditorReplacingStack(head)
        externalOpenRequests.consumed(head)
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
            val openLicenses = rememberResumedOnly { navController.navigate(AppRoutes.LICENSES) }
            LibraryScreen(
                onOpenEditor = openEditor,
                // 생성 완료 이동은 상태 보유자의 단일 사건이라 가드를 지나지 않는다 — 생성이 끝나는 순간 이 항목이
                // RESUMED 가 아니어도(화면이 다시 보일 때 받는다) 버려지지 않게
                onOpenCreated = { itemId -> navController.navigate(AppRoutes.editor(itemId)) },
                onOpenLicenses = openLicenses,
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
                ?: error("itemId is required for editor destination")
            // 위로 이동의 모든 경로(앱 바 · 불러오기 실패 대화상자 닫기 · 복구 거절)가 이 한 람다를 지난다 —
            // 연타가 시작 destination 까지 꺼내지 않는다
            val navigateUp = rememberResumedOnly { navController.popBackStack() }
            EditorScreenHost(
                itemId = itemId,
                onNavigateUp = navigateUp,
            )
        }
        composable(AppRoutes.LICENSES) {
            val navigateUp = rememberResumedOnly { navController.popBackStack() }
            OpenSourceLicensesScreen(onNavigateUp = navigateUp)
        }
    }
}
