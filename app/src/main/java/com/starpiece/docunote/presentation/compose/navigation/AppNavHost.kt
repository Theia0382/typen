package com.starpiece.docunote.presentation.compose.navigation

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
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
import com.starpiece.docunote.data.serializer.dnote.DnoteFormat
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.presentation.compose.screens.editor.EditorScreenHost
import com.starpiece.docunote.presentation.compose.screens.library.LibraryScreen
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
 * 있으며, SAF 메타데이터에서 displayName 추출 ([extractDisplayNameFromUri]) 도 호출자 책임이다.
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
 * 책임 (Clipboard, KeyboardShortcut)은 MainActivity가 담당한다.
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
    // SAF 메타데이터 displayName 추출 → Repository 인자 전달 (manifest 폴백 가능).
    LaunchedEffect(viewIntent) {
        val intent = viewIntent ?: return@LaunchedEffect
        val uri = intent.data ?: run {
            // extractViewIntent 에서 이미 data != null 만 통과시키지만 방어적 분기.
            onViewIntentConsumed()
            return@LaunchedEffect
        }
        val resolver = context.contentResolver
        try {
            val safDisplayName = extractDisplayNameFromUri(resolver, uri)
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
                ?: error("itemId is required for editor destination")
            EditorScreenHost(
                itemId = itemId,
                onNavigateUp = { navController.popBackStack() }
            )
        }
    }
}

private const val TAG = "AppNavHost"

/**
 * SAF [Uri] 메타데이터에서 표시 이름 ([OpenableColumns.DISPLAY_NAME]) 을 추출합니다.
 *
 * [com.starpiece.docunote.presentation.compose.screens.library.extractDisplayNameFromUri]
 * 와 동일한 정책 — Domain Layer 순수성 유지를 위해 호출 사이트별로 동일 패턴을 적용합니다.
 *
 * # 폴백 정책
 *
 * - cursor query 실패 / DISPLAY_NAME 컬럼 부재 / 빈 값 → `null` 반환
 * - `null` 반환 시 [com.starpiece.docunote.domain.library.repository.LibraryRepository
 *   .importFromStream] 가 자기 표시명 폴백(그 KDoc "# displayName 우선순위")을 사용
 * - `.dnote` 확장자가 포함된 경우 제거
 *
 * # 예외 정책
 *
 * 본 함수는 예외를 전파하지 않습니다 — 메타데이터 추출 실패는 manifest 폴백이 정상 흐름.
 *
 * @param resolver [ContentResolver] (`context.contentResolver`)
 * @param uri ACTION_VIEW intent 의 data URI
 * @return SAF 표시 이름 (`.dnote` 확장자 제거됨), 추출 실패 시 `null`
 */
private fun extractDisplayNameFromUri(resolver: ContentResolver, uri: Uri): String? {
    return try {
        resolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    val raw = cursor.getString(idx)
                    raw?.takeIf { it.isNotBlank() }
                        ?.removeSuffix(DnoteFormat.EXTENSION_WITH_DOT)
                        ?.takeIf { it.isNotBlank() }
                } else null
            } else null
        }
    } catch (e: Exception) {
        // SecurityException / IllegalArgumentException 등 — manifest 폴백으로 처리
        Log.w(TAG, "Failed to extract displayName from URI: $uri", e)
        null
    }
}
