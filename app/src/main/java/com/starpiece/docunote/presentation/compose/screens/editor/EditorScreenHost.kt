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
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.application.manager.DocumentManager
import com.starpiece.docunote.application.viewmodel.CursorViewModel
import com.starpiece.docunote.application.viewmodel.FormattingViewModel
import com.starpiece.docunote.application.viewmodel.ParagraphViewModel
import com.starpiece.docunote.application.viewmodel.RenderingViewModel
import com.starpiece.docunote.application.viewmodel.TextInputViewModel
import com.starpiece.docunote.application.viewstate.SavingState
import com.starpiece.docunote.data.file.FileManager
import com.starpiece.docunote.data.serializer.DocumentSerializer
import com.starpiece.docunote.di.EDITOR_SCOPE_QUALIFIER
import com.starpiece.docunote.di.EditorDependencies
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.editor.TextEditorEngineImpl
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
 * Editor destination 어댑터 (DOCUNOTE-133 → DOCUNOTE-138).
 *
 * AppNavHost 의 `editor/{itemId}` destination 에서 호출되어 다음을 담당한다:
 *
 * 1. **itemId → 파일 로드** (DOCUNOTE-138, Planning §2.4):
 *    - [LibraryRepository.get] 으로 [LibraryItem] 조회
 *    - [FileManager.readStream] + [DocumentSerializer.deserialize] 로 .dnote 로드
 *    - 실패 시 [LoadFailedDialog] 표시 → popBackStack
 * 2. **Koin custom scope** ([EDITOR_SCOPE_QUALIFIER]):
 *    - [EditorDependencies] + [DocumentManager] 를 itemId-named scope 에 묶고,
 *      `DisposableEffect.onDispose` 에서 명시적 close
 * 3. **Scaffold + EditorAppBar** (DOCUNOTE-138, Planning P3):
 *    - [EditorAppBar] 가 displayName / 뒤로가기 / saving spinner 표시
 *    - EditorScreen 시그니처 변경 0 (modifier 만 padding 전달)
 * 4. **자동 저장** (DOCUNOTE-138, Planning P1 / P7):
 *    - [AutoSaveEffect] 로 documentVersion 관찰 → debounce 2초 → saveToLibrary
 *    - onPause / onDispose 즉시 flush
 * 5. **MainActivity bind/unbind**: SAF launcher / Clipboard helper 가 Activity Context 를
 *    요구하므로 임시 잔존
 *
 * # DOCUNOTE-138 변경 사항
 *
 * - `EDITOR_NEW_ID` sentinel 분기 완전 제거 — itemId 는 항상 유효 UUID 가정 (Planning P5)
 * - `Document.createEmpty()` fallback 제거 — 실제 파일 로드 흐름으로 대체
 * - [Scaffold] + [EditorAppBar] 추가 (Planning P3)
 * - [AutoSaveEffect] 결선 (Planning P1)
 * - [LoadFailedDialog] 추가 (Planning P6)
 *
 * # 라이프사이클 (Planning §3.2)
 *
 * ```
 * [EditorScreenHost(itemId=A) 진입]
 *   ├─ produceState: LibraryItem.get → FileManager.readStream → Document
 *   │  └─ 실패 시 LoadResult.NotFound / Error → LoadFailedDialog
 *   ├─ getOrCreateScope("editor-A") → EditorDependencies + DocumentManager
 *   ├─ koinViewModel × 5 (NavBackStackEntry-scoped)
 *   ├─ MainActivity.bindEditorScope(...)
 *   ├─ AutoSaveEffect 시작 (documentVersion collect + debounce save)
 *   └─ Scaffold + EditorAppBar + EditorScreen 렌더링
 *
 * [popBackStack / 화면 전환]
 *   ├─ AutoSaveEffect onDispose: runBlocking { saveToLibrary }
 *   ├─ MainActivity.unbindEditorScope()
 *   └─ scope.close() → EditorDependencies + DocumentManager 해제
 * ```
 *
 * @param itemId LibraryItem.id (UUID, 항상 유효 — DOCUNOTE-138)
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

    // 1. itemId → LoadResult (DOCUNOTE-138 §2.4)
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
            // 로딩 중 indicator (대부분 케이스 < 200ms 이내 완료)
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

/**
 * 로드 성공 후 실제 Editor 렌더링 + 자동 저장 결선.
 *
 * EditorScreenHost 본체에서 분리 — produceState 분기 단순화 + 자동 저장 등 본체 로직 응집.
 */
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

    // 2. Koin custom scope 생성 — itemId 를 scope ID 로 사용
    val scopeId = remember(item.id) { "editor-${item.id}" }
    val editorScope = remember(scopeId) {
        koin.getOrCreateScope(scopeId, EDITOR_SCOPE_QUALIFIER)
    }

    // 3. EditorDependencies + DocumentManager 를 scope 에서 획득
    val editorDeps: EditorDependencies = remember(editorScope, document) {
        editorScope.get { parametersOf(document) }
    }

    // textEditorEngine 에 로드한 document 명시 적용 (load 직후 documentVersion = 0L)
    DisposableEffect(editorDeps, document) {
        (editorDeps.textEditorEngine as? TextEditorEngineImpl)?.setDocument(document)
        editorDeps.layoutEngine.calculateLayout(document)
        onDispose { /* 별도 cleanup 없음 — scope.close 가 처리 */ }
    }

    val documentManager: DocumentManager = remember(editorScope, editorDeps) {
        val callback: (Document) -> Unit = { _: Document ->
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Document changed callback triggered")
            }
        }
        editorScope.get { parametersOf(editorDeps, callback) }
    }

    // 4. ViewModel — 기존 koinViewModel 패턴 유지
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

    // 5. scope 라이프사이클 + MainActivity bind/unbind
    // DOCUNOTE-149 Stage 10 (D4 + UDQ-3): SAF Save/Load 흐름 제거에 따라 documentManager
    // 인자 제거. Clipboard helper 4종 (Cut/Copy/Paste/Delete) 만 ParagraphViewModel /
    // RenderingViewModel 에 접근하므로 두 VM 만 등록.
    DisposableEffect(scopeId, paragraphViewModel, renderingViewModel) {
        activity?.bindEditorScope(
            paragraphViewModel = paragraphViewModel,
            renderingViewModel = renderingViewModel,
        )
        onDispose {
            activity?.unbindEditorScope()
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Closing editor scope: scopeId=$scopeId")
            }
            editorScope.close()
        }
    }

    // 6. 자동 저장 (DOCUNOTE-138, Planning P1 / P7)
    AutoSaveEffect(
        textEditorEngine = editorDeps.textEditorEngine,
        documentManager = documentManager,
        libraryRepository = libraryRepository,
        item = item,
        applicationScope = applicationScope,
    )

    // 7. AppBar displayName 실시간 반영 (rename 자연 흡수, P10 일부)
    val items by libraryRepository.observeAll().collectAsState(initial = emptyList())
    val currentDisplayName = items.firstOrNull { it.id == item.id }?.displayName ?: item.displayName

    // 8. saving 상태 — DocumentViewState.savingState
    val documentState by documentManager.documentState.collectAsState()
    val saving = documentState.savingState is SavingState.Saving

    // 9. DOCUNOTE-99 Stage 4 — PDF Export launcher (Planning §3.7.4 / §12.5)
    //
    // Editor 는 메모리 [Document] 를 직접 사용 (자동 저장 미완료 변경사항도 PDF 에 반영).
    // [LibraryRepository.exportToPdfStream] 우회 — itemId → loadDocument 경로를 거치면 디스크에
    // 영속된 마지막 저장본만 출력되어 사용자 직관 (UX) 과 어긋난다.
    //
    // [PdfExporter.export] 는 예외 비전파 ([Result] 반환) 이지만 방어적으로 try/catch.
    //
    // # DOCUNOTE-147 D7
    //
    // PdfExporter 는 OutputStream 을 직접 수신 — ContentResolver 책임은 호출자 (본 launcher).
    // Editor 도 LocalLibraryRepository 와 동일하게 `contentResolver.openOutputStream(uri)?.use`
    // 패턴으로 stream 획득 + close 를 책임진다.
    val pdfExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(PdfFormat.MIME_TYPE),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            val ok = try {
                // DOCUNOTE-147 D7: ContentResolver.openOutputStream + use block 으로
                // stream lifecycle 책임 — PdfExporter 는 stream 을 close 하지 않음.
                val outputStream = context.contentResolver.openOutputStream(uri)
                if (outputStream == null) {
                    Log.w(TAG, "PDF Export failed (Editor): cannot open OutputStream uri=$uri")
                    false
                } else {
                    outputStream.use { stream ->
                        pdfExporter.export(document, stream).isSuccess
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

    // 10. Scaffold + EditorAppBar + EditorScreen (DOCUNOTE-138 Planning §2.5 / §2.6,
    //     DOCUNOTE-99 Stage 4 onPdfExport 결선)
    Scaffold(
        modifier = modifier,
        topBar = {
            EditorAppBar(
                displayName = currentDisplayName,
                saving = saving,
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
}

/**
 * itemId → Document 로드 결과 (DOCUNOTE-138, Planning §2.4).
 *
 * 4-state sealed interface 로 명시적 분기를 강제한다.
 */
private sealed interface LoadResult {
    /** 로드 진행 중 — CircularProgressIndicator 표시 */
    data object Loading : LoadResult

    /** 로드 성공 — EditorScreen 렌더링 */
    data class Success(val item: LibraryItem, val document: Document) : LoadResult

    /** LibraryItem 부재 — LoadFailedDialog ("항목을 찾을 수 없습니다") */
    data object NotFound : LoadResult

    /** I/O / 역직렬화 실패 — LoadFailedDialog ("문서 열기 실패: ...") */
    data class Error(val cause: Throwable) : LoadResult
}
