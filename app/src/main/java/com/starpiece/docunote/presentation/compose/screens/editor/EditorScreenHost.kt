package com.starpiece.docunote.presentation.compose.screens.editor

import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.data.file.FileManager
import com.starpiece.docunote.data.serializer.DocumentSerializer
import com.starpiece.docunote.di.EDITOR_SCOPE_QUALIFIER
import com.starpiece.docunote.di.EditorDependencies
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.export.PdfExporter
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.presentation.compose.editor.EditorScreen
import com.starpiece.docunote.presentation.export.PdfFormat
import com.starpiece.docunote.presentation.util.sanitizeForFileName
import com.starpiece.docunote.presentation.view.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.androidx.compose.koinViewModel
import org.koin.core.context.GlobalContext
import org.koin.core.parameter.parametersOf
import org.koin.core.qualifier.named

private const val TAG = "EditorScreenHost"

/**
 * Editor destination 어댑터.
 *
 * # EditorViewModel 단일 진입점
 *
 * 본 호스트는 단일
 * [EditorViewModel] 만 koinViewModel 으로 주입하고 EditorScreen 으로 cascading 합니다.
 *
 * - 렌더링 trigger 는 [EditorViewModel.documentVersion] StateFlow 구독으로 자연 처리한다
 *   (별도 RenderingViewModel 없음).
 * - EditorScreen 의 splitPageAtCursor 는 본 cascading 으로 [EditorViewModel.splitPageAtCursor]
 *   를 호출한다.
 * - [AutoSaveEffect] 는 [EditorViewModel.documentVersion] 을 직접 구독한다.
 *
 * @param itemId LibraryItem.id (UUID, 항상 유효)
 * @param onNavigateUp NavController.popBackStack 콜백
 * @param modifier Compose Modifier
 */
@Composable
fun EditorScreenHost(
    itemId: String,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (BuildConfig.DEBUG) {
        Log.d(TAG, "EditorScreenHost composed - itemId=$itemId")
    }

    val koin = remember { GlobalContext.get() }
    val libraryRepository: LibraryRepository = remember { koin.get() }
    val fileManager: FileManager = remember { koin.get() }
    val documentSerializer: DocumentSerializer = remember { koin.get() }
    val applicationScope: CoroutineScope = remember {
        koin.get(named("applicationScope"))
    }

    // 1. itemId → LoadResult
    val loadState = produceState<LoadResult>(
        initialValue = LoadResult.Loading,
        key1 = itemId,
    ) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val item = libraryRepository.get(itemId)
                if (item == null) {
                    return@runCatching LoadResult.NotFound
                }
                val document = fileManager.readStream(item.sourceUri) { input ->
                    documentSerializer.deserialize(input)
                }
                LoadResult.Success(item, document)
            }.getOrElse { e ->
                Log.e(TAG, "Failed to load document: itemId=$itemId", e)
                LoadResult.Error(e)
            }
        }
    }

    when (val state = loadState.value) {
        LoadResult.Loading -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        LoadResult.NotFound -> {
            LoadFailedDialog(
                reason = "항목을 찾을 수 없습니다 (id=$itemId)",
                onDismiss = onNavigateUp,
            )
        }
        is LoadResult.Error -> {
            LoadFailedDialog(
                reason = "문서 열기 실패: ${state.cause.message ?: state.cause::class.simpleName}",
                onDismiss = onNavigateUp,
            )
        }
        is LoadResult.Success -> {
            EditorContent(
                item = state.item,
                document = state.document,
                libraryRepository = libraryRepository,
                applicationScope = applicationScope,
                onNavigateUp = onNavigateUp,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun EditorContent(
    item: LibraryItem,
    document: Document,
    libraryRepository: LibraryRepository,
    applicationScope: CoroutineScope,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activity = context as? MainActivity
    val coroutineScope = rememberCoroutineScope()

    val koin = remember { GlobalContext.get() }
    val pdfExporter: PdfExporter = remember { koin.get() }

    // 2. Koin custom scope 생성
    val scopeId = remember(item.id) { "editor-${item.id}" }
    val editorScope = remember(scopeId) {
        koin.getOrCreateScope(scopeId, EDITOR_SCOPE_QUALIFIER)
    }

    // 3. EditorDependencies
    val editorDeps: EditorDependencies = remember(editorScope, document) {
        editorScope.get { parametersOf(document) }
    }

    // 4. EditorViewModel 단일 주입
    val editorViewModel: EditorViewModel = koinViewModel(
        parameters = { parametersOf(editorDeps) }
    )

    // 5. 로드된 Document 를 EditorViewModel 에 명시 적용 (load 직후 documentVersion = 0 보장)
    DisposableEffect(editorViewModel, document) {
        val firstPage = document.pages.first()
        val firstPermanentPage =
            firstPage as? com.starpiece.docunote.domain.document.model.PermanentPage
                ?: error("Document.pages.first() 가 PermanentPage 가 아님 (load 직후 invariant 위반)")
        val firstParagraph = firstPermanentPage.flow.paragraphs.first()
        val initialCursor = Cursor(
            pageId = firstPermanentPage.id,
            paragraphId = firstParagraph.id,
            charOffset = 0
        )
        val initialSelection = Selection.collapsed(initialCursor)
        editorViewModel.setDocument(document, initialCursor, initialSelection)
        editorDeps.layoutEngine.calculateLayout(document)
        onDispose { /* no-op */ }
    }

    // 6. scope 라이프사이클 + MainActivity bind/unbind (Clipboard helper 영역)
    DisposableEffect(scopeId, editorViewModel) {
        activity?.bindEditorScope(editorViewModel = editorViewModel)
        onDispose {
            activity?.unbindEditorScope()
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Closing editor scope: scopeId=$scopeId")
            }
            editorScope.close()
        }
    }

    // 7. 자동 저장 (EditorViewModel.documentVersion 구독)
    AutoSaveEffect(
        editorViewModel = editorViewModel,
        libraryRepository = libraryRepository,
        item = item,
        applicationScope = applicationScope,
    )

    // 8. AppBar displayName 실시간 반영
    val items by libraryRepository.observeAll().collectAsState(initial = emptyList())
    val currentDisplayName = items.firstOrNull { it.id == item.id }?.displayName ?: item.displayName

    // 9. saving 상태 — 현재 false 고정 (향후 저장 상태 결선)
    val saving = false

    // 9-1. Undo/Redo 가용 상태 — host 가 표시 전용으로 collect 후 AppBar 하향.
    //      가용 상태로 분기 로직을 두지 않으며, 트리거는 단일 undo()/redo() dispatch 로만 연결.
    val canUndo by editorViewModel.canUndo.collectAsStateWithLifecycle()
    val canRedo by editorViewModel.canRedo.collectAsStateWithLifecycle()

    // 10. PDF Export launcher
    val pdfExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(PdfFormat.MIME_TYPE),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val currentDocument = editorViewModel.document.value
        coroutineScope.launch {
            val ok = try {
                val outputStream = context.contentResolver.openOutputStream(uri)
                if (outputStream == null) {
                    Log.w(TAG, "PDF Export failed (Editor): cannot open OutputStream uri=$uri")
                    false
                } else {
                    outputStream.use { stream ->
                        pdfExporter.export(currentDocument, stream).isSuccess
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "PDF Export failed (Editor)", t)
                false
            }
            Toast.makeText(
                context,
                if (ok) "PDF 내보내기 완료" else "PDF 내보내기 실패",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    // 11. Scaffold + EditorAppBar + EditorScreen
    Scaffold(
        modifier = modifier,
        topBar = {
            EditorAppBar(
                displayName = currentDisplayName,
                saving = saving,
                canUndo = canUndo,
                canRedo = canRedo,
                onUndo = { editorViewModel.undo() },
                onRedo = { editorViewModel.redo() },
                onNavigateUp = onNavigateUp,
                onPdfExport = {
                    pdfExportLauncher.launch(
                        "${sanitizeForFileName(currentDisplayName)}${PdfFormat.EXTENSION_WITH_DOT}",
                    )
                },
            )
        },
    ) { padding ->
        EditorScreen(
            modifier = Modifier.padding(padding),
            editorViewModel = editorViewModel,
            editorDependencies = editorDeps,
            onCutAction = { activity?.handleCutFromHost(editorViewModel) },
            onCopyAction = { activity?.handleCopyFromHost(editorViewModel) },
            onPasteAction = { activity?.handlePasteFromHost(editorViewModel) },
            onDeleteAction = { activity?.handleDeleteFromHost(editorViewModel) },
        )
    }
}

private sealed interface LoadResult {
    data object Loading : LoadResult
    data class Success(val item: LibraryItem, val document: Document) : LoadResult
    data object NotFound : LoadResult
    data class Error(val cause: Throwable) : LoadResult
}
