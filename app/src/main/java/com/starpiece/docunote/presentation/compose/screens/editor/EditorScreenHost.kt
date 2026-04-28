package com.starpiece.docunote.presentation.compose.screens.editor

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.application.manager.DocumentManager
import com.starpiece.docunote.application.viewmodel.CursorViewModel
import com.starpiece.docunote.application.viewmodel.FormattingViewModel
import com.starpiece.docunote.application.viewmodel.ParagraphViewModel
import com.starpiece.docunote.application.viewmodel.RenderingViewModel
import com.starpiece.docunote.application.viewmodel.TextInputViewModel
import com.starpiece.docunote.di.EDITOR_SCOPE_QUALIFIER
import com.starpiece.docunote.di.EditorDependencies
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.presentation.compose.editor.EditorScreen
import com.starpiece.docunote.presentation.compose.navigation.AppRoutes
import com.starpiece.docunote.presentation.view.MainActivity
import org.koin.androidx.compose.koinViewModel
import org.koin.core.context.GlobalContext
import org.koin.core.parameter.parametersOf

private const val TAG = "EditorScreenHost"

/**
 * Editor destination 어댑터 (DOCUNOTE-133).
 *
 * AppNavHost의 `editor/{itemId}` destination에서 호출되어 itemId 기반 Document 로드,
 * Koin custom scope ([EDITOR_SCOPE_QUALIFIER]) 생성/관리, ViewModel 초기화,
 * MainActivity bind/unbind를 담당한다.
 *
 * # DOCUNOTE-133 도입 변경
 *
 * 1. **itemId 기반 Document 로드**: [LibraryRepository]에서 [com.starpiece.docunote.domain.library.model.LibraryItem]
 *    조회 후 [Document] 로드. 단, 본 이슈에서는 파일 로드 흐름이 미구현 (DOCUNOTE-138)이므로
 *    기존 항목/[AppRoutes.EDITOR_NEW_ID] 모두 [Document.createEmpty]로 fallback.
 *
 * 2. **Koin custom scope**: [EditorDependencies] + [DocumentManager]를 itemId-named scope에 묶고,
 *    `DisposableEffect.onDispose`에서 명시적 close. scope close 시 EditorDependencies가 보유한
 *    12개 의존성도 함께 GC 대상이 됨.
 *
 * 3. **6 ViewModel**: 기존 [koinViewModel] 패턴 그대로 유지 (NavBackStackEntry-default
 *    ViewModelStoreOwner). DOCUNOTE-135에서 `koinNavViewModel` 명시 전환 예정.
 *
 * # 라이프사이클 (Planning §3.2)
 *
 * ```
 * [EditorScreenHost(itemId=A) 진입]
 *   ├─ produceState: itemId 기반 Document 결정 (현재 fallback to createEmpty)
 *   ├─ getOrCreateScope("editor-A", EDITOR_SCOPE_QUALIFIER) → 새 scope
 *   ├─ scope.get<EditorDependencies> { parametersOf(document) }
 *   │  └─ EditorDependencies + 12개 의존성 인스턴스화 (모두 scoped)
 *   ├─ scope.get<DocumentManager> { parametersOf(deps, callback) }
 *   ├─ koinViewModel × 5 (NavBackStackEntry-scoped, parametersOf(deps))
 *   ├─ MainActivity.bindEditorScope(...)
 *   └─ EditorScreen 렌더링
 *
 * [popBackStack]
 *   ├─ NavBackStackEntry.lifecycle → DESTROYED → 5 ViewModel.onCleared()
 *   ├─ DisposableEffect.onDispose
 *   │  ├─ MainActivity.unbindEditorScope()
 *   │  └─ scope.close() → EditorDependencies + 12개 + DocumentManager 해제
 *   └─ Library 화면 복귀
 * ```
 *
 * # 본 이슈 (DOCUNOTE-133) 미구현 항목
 *
 * - **파일 로드 (DOCUNOTE-138)**: 기존 LibraryItem 진입 시 `documentRepository.loadDocument(item.sourceUri)`
 *   호출은 본 이슈에서 미구현. 모두 [Document.createEmpty]로 fallback (P9).
 * - **6 ViewModel scope (DOCUNOTE-135)**: NavBackStackEntry-default ViewModelStoreOwner 유지
 * - **MainActivity bind/unbind 회수 (DOCUNOTE-134/135)**: SAF launcher / Clipboard helper가
 *   Activity Context를 요구하므로 잔존
 *
 * @param itemId LibraryItem.id 또는 [AppRoutes.EDITOR_NEW_ID]
 * @param onNavigateUp NavController.popBackStack 콜백
 * @param modifier Compose Modifier
 */
@Composable
fun EditorScreenHost(
    itemId: String,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activity = context as? MainActivity

    if (BuildConfig.DEBUG) {
        Log.d(TAG, "EditorScreenHost composed - itemId=$itemId")
    }

    // 1. itemId → Document 결정 (P9: fallback to createEmpty)
    //    - EDITOR_NEW_ID: 빈 문서 생성
    //    - 기존 itemId: LibraryRepository에서 조회 시도 후 createEmpty로 fallback
    //    - 파일 로드 (documentRepository.loadDocument)는 DOCUNOTE-138 범위
    val koin = remember { GlobalContext.get() }
    val libraryRepository: LibraryRepository = remember { koin.get() }

    val documentState = produceState<Document?>(initialValue = null, key1 = itemId) {
        value = if (itemId == AppRoutes.EDITOR_NEW_ID) {
            Document.createEmpty()
        } else {
            // DOCUNOTE-138: 본 이슈에서는 파일 로드 미구현. LibraryRepository 조회만 수행.
            val item = libraryRepository.get(itemId)
            if (item == null && BuildConfig.DEBUG) {
                Log.w(TAG, "LibraryItem not found: itemId=$itemId — fallback to createEmpty (P9)")
            }
            // 본 이슈 단순화: 항목 존재 여부와 무관하게 createEmpty 사용 (DOCUNOTE-138에서 loadDocument 도입)
            Document.createEmpty()
        }
    }
    val document = documentState.value ?: return  // 로딩 중에는 아무것도 렌더링 안 함

    // 2. Koin custom scope 생성 — itemId를 scope ID로 사용
    //    같은 itemId로 popBackStack 후 재진입 시 새 scope 인스턴스 생성됨 (이전 scope는 close됨)
    val scopeId = remember(itemId) { "editor-$itemId" }
    val editorScope = remember(scopeId) {
        koin.getOrCreateScope(scopeId, EDITOR_SCOPE_QUALIFIER)
    }

    // 3. EditorDependencies + DocumentManager를 scope에서 획득
    val editorDeps: EditorDependencies = remember(editorScope, document) {
        editorScope.get { parametersOf(document) }
    }

    val documentManager: DocumentManager = remember(editorScope, editorDeps) {
        val callback: (Document) -> Unit = { _: Document ->
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Document changed callback triggered")
            }
        }
        editorScope.get { parametersOf(editorDeps, callback) }
    }

    // 4. ViewModel은 기존 koinViewModel 패턴 유지 (NavBackStackEntry-default ViewModelStoreOwner)
    //    DOCUNOTE-135에서 koinNavViewModel 명시 전환 예정
    val cursorViewModel: CursorViewModel = koinViewModel(
        parameters = { parametersOf(editorDeps) }
    )
    val textInputViewModel: TextInputViewModel = koinViewModel(
        parameters = { parametersOf(editorDeps, cursorViewModel) }
    )
    val formattingViewModel: FormattingViewModel = koinViewModel(
        parameters = { parametersOf(editorDeps) }
    )
    val paragraphViewModel: ParagraphViewModel = koinViewModel(
        parameters = { parametersOf(editorDeps, cursorViewModel) }
    )
    val renderingViewModel: RenderingViewModel = koinViewModel(
        parameters = { parametersOf(editorDeps) }
    )

    // 5. scope 라이프사이클 — itemId 변경 또는 destination dispose 시 명시적 close
    //    MainActivity bind/unbind도 동일 라이프사이클에 맞춤
    DisposableEffect(scopeId, paragraphViewModel, renderingViewModel, documentManager) {
        activity?.bindEditorScope(
            paragraphViewModel = paragraphViewModel,
            renderingViewModel = renderingViewModel,
            documentManager = documentManager,
        )
        onDispose {
            activity?.unbindEditorScope()
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Closing editor scope: scopeId=$scopeId")
            }
            editorScope.close()
        }
    }

    // 6. 기존 EditorScreen 호출 (시그니처 변경 0)
    EditorScreen(
        documentManager = documentManager,
        cursorViewModel = cursorViewModel,
        textInputViewModel = textInputViewModel,
        formattingViewModel = formattingViewModel,
        paragraphViewModel = paragraphViewModel,
        renderingViewModel = renderingViewModel,
        textEditorEngine = editorDeps.textEditorEngine,
        editorDependencies = editorDeps,
        onCutAction = {
            activity?.handleCutFromHost(paragraphViewModel)
        },
        onCopyAction = {
            activity?.handleCopyFromHost(paragraphViewModel)
        },
        onPasteAction = {
            activity?.handlePasteFromHost(paragraphViewModel)
        },
        onDeleteAction = {
            activity?.handleDeleteFromHost(paragraphViewModel)
        },
    )
}
