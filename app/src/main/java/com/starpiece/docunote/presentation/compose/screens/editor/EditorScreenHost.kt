package com.starpiece.docunote.presentation.compose.screens.editor

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import com.starpiece.docunote.di.EditorDependencies
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.presentation.compose.editor.EditorScreen
import com.starpiece.docunote.presentation.view.MainActivity
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

private const val TAG = "EditorScreenHost"

/**
 * Editor destination 어댑터.
 *
 * AppNavHost의 `editor/{itemId}` destination에서 호출되어, 기존 EditorActivity의
 * ViewModel 초기화 + EditorScreen 호출 로직을 Composable로 옮긴 임시 wrapper.
 *
 * 본 이슈(DOCUNOTE-132) 임시 어댑터 정당화:
 * - 인프라 skeleton만이 목적이므로, "기존 로직을 Composable로 옮긴 형태"로 시작
 * - itemId 인자는 받지만 사용하지 않음 (Document.createEmpty() 패턴 잔존)
 * - SAF launcher / observeViewModelEvents / KeyboardShortcut 은 MainActivity에 잔존
 *   (DOCUNOTE-127 회귀 0건 보장)
 *
 * 후속 이슈에서 정식 정리:
 * - DOCUNOTE-134: itemId 기반 Document load + DocumentManager NavGraph scoping
 * - DOCUNOTE-135: 6 Specialized ViewModel을 `koinNavViewModel { parametersOf(deps) }`로 전환
 *   (NavBackStackEntry scope으로 같은 destination 재진입에서 ViewModel 재사용)
 * - DOCUNOTE-138: itemId 기반 placeholder Document 표시
 *
 * Cut/Copy/Paste/Delete 콜백은 ClipboardManager가 Activity Context를 요구하므로
 * MainActivity의 internal helper 4종에 위임한다 (DOCUNOTE-134에서 Composable 내부로 이전 검토).
 *
 * @param itemId LibraryItem.id 또는 [com.starpiece.docunote.presentation.compose.navigation.AppRoutes.EDITOR_NEW_ID].
 *               본 이슈에서는 미사용 (Document.createEmpty() 패턴).
 * @param onNavigateUp NavController.popBackStack 콜백. 본 이슈 placeholder에서는 호출되지 않음
 *                     (Editor 내부에 Up 버튼 미구현, DOCUNOTE-136에서 AppBar Up 액션과 연결).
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
        Log.d(TAG, "EditorScreenHost composed - itemId=$itemId (unused in this issue)")
    }

    // 본 이슈 임시: Document.createEmpty() + Koin parametersOf 패턴 유지
    // DOCUNOTE-134에서 itemId 기반 load + koinNavViewModel { parametersOf(deps) }로 전환
    val editorDeps: EditorDependencies = remember {
        val document = Document.createEmpty()
        org.koin.java.KoinJavaComponent.getKoin().get<EditorDependencies> { parametersOf(document) }
    }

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

    // DocumentManager는 callback이 필요한 factory binding이므로 Koin get로 직접 생성
    val documentManager: DocumentManager = remember(editorDeps) {
        val callback: (Document) -> Unit = { _: Document ->
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Document changed callback triggered")
            }
        }
        org.koin.java.KoinJavaComponent.getKoin().get<DocumentManager> {
            parametersOf(editorDeps, callback)
        }
    }

    // MainActivity가 Cut/Copy/Paste/Delete를 위해 ViewModel 인스턴스를 필요로 하므로 등록.
    // SAF launcher (saveDocument/loadDocument)도 MainActivity가 ViewModel을 통해 동작.
    DisposableEffect(activity, paragraphViewModel, renderingViewModel, documentManager) {
        activity?.bindEditorScope(
            paragraphViewModel = paragraphViewModel,
            renderingViewModel = renderingViewModel,
            documentManager = documentManager,
        )
        onDispose {
            activity?.unbindEditorScope()
        }
    }

    // 기존 EditorScreen 호출 (시그니처 변경 0)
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
