package com.starpiece.docunote.presentation.compose.screens.editor

import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import com.starpiece.docunote.application.autosave.SavingState
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.di.EDITOR_SCOPE_QUALIFIER
import com.starpiece.docunote.di.EditorDependencies
import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.export.PdfExporter
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.domain.library.repository.SaveFailureStore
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
 * - [AutoSaveEffect] 는 [EditorViewModel.autoSave] 로 Compose 생명주기 flush 를 위임하는
 *   얇은 어댑터다 — 트리거 구독/저장은 controller 소관.
 * - [EditorViewModel.autoSave] 의 `savingState` 를 collect 해 [EditorAppBar] 로 하향하고,
 *   `→ Error` 전이를 host 전용 [androidx.compose.material3.SnackbarHost] 로 표출한다
 *   (EditorScreen 내부의 dispatch 결과 Snackbar 와 분리된 채널).
 * - Editor 재진입 시 [com.starpiece.docunote.domain.library.repository.SaveFailureStore] 를
 *   조회해 지난 세션의 저장 실패 사실을 같은 채널로 표출한다 (세션 밖 관측).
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
    val documentRepository: DocumentRepository = remember { koin.get() }
    val applicationScope: CoroutineScope = remember {
        koin.get(named("applicationScope"))
    }

    // 1. itemId → LoadResult — domain 포트(DocumentRepository)만을 경유하는 단일 로드 경로.
    //    Presentation 계층이 FileManager/DocumentSerializer 를 직접 조립하지 않음으로써
    //    레이어 방향(Presentation → Domain)을 지키고, LocalDocumentRepository.loadDocument
    //    와 로드 로직이 두 곳에 중복되지 않게 한다.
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
                val document = documentRepository.loadDocument(item.sourceUri)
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
                reason = formatLoadFailureReason(state.cause),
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
    val saveFailureStore: SaveFailureStore = remember { koin.get() }

    // 2. Koin custom scope 생성
    val scopeId = remember(item.id) { "editor-${item.id}" }
    val editorScope = remember(scopeId) {
        koin.getOrCreateScope(scopeId, EDITOR_SCOPE_QUALIFIER)
    }

    // 3. EditorDependencies
    val editorDeps: EditorDependencies = remember(editorScope, document) {
        editorScope.get { parametersOf(document) }
    }

    // 4. EditorViewModel 단일 주입 (itemId — AutoSaveController 조립 재료)
    val editorViewModel: EditorViewModel = koinViewModel(
        parameters = { parametersOf(editorDeps, item.id) }
    )

    // 5. 로드된 Document 를 EditorViewModel 에 명시 적용 — installDocument 의 멱등 가드가
    //    Activity 재생성으로 인한 재호출(같은 item.id)을 no-op 으로 흡수한다(F6). install 대상은
    //    디스크 원본이 아니라 editorDeps.document(이 scope 엔진 격자로 재-layout 된 산출)이다 —
    //    화면이 그리는 chain 과 install 되는 chain 을 자기정합시킨다. 재호출이 no-op(재생성)이면
    //    신규 scope 의 layoutEngine 으로 VM 의 현재(편집 반영) 문서를 재-layout·채택한다
    //    (EditorViewModel.adoptRelayout — 디스크 재독이 아니므로 세션 편집분을 덮지 않는다).
    DisposableEffect(editorViewModel, document) {
        val installTarget = editorDeps.document
        val firstPage = installTarget.pages.first()
        val firstPermanentPage =
            firstPage as? PermanentPage
                ?: error("Document.pages.first() 가 PermanentPage 가 아님 (load 직후 invariant 위반)")
        val firstParagraph = firstPermanentPage.flow.paragraphs.first()
        val initialCursor = Cursor(
            pageId = firstPermanentPage.id,
            paragraphId = firstParagraph.id,
            charOffset = 0
        )
        val initialSelection = Selection.collapsed(initialCursor)
        val installed =
            editorViewModel.installDocument(item.id, installTarget, initialCursor, initialSelection)
        if (!installed) {
            editorViewModel.adoptRelayout(editorDeps.layoutEngine.layoutDocument(editorViewModel.document.value))
        }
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

    // 7. 자동 저장 생명주기 flush 어댑터 (트리거/저장은 EditorViewModel.autoSave 소관)
    AutoSaveEffect(
        editorViewModel = editorViewModel,
        applicationScope = applicationScope,
    )

    // 8. AppBar displayName 실시간 반영
    val items by libraryRepository.observeAll().collectAsState(initial = emptyList())
    val currentDisplayName = items.firstOrNull { it.id == item.id }?.displayName ?: item.displayName

    // 9-1. 저장 상태 — AutoSaveController.savingState 하향 (AppBar Idle/Saving/Error 표시 SSoT)
    val savingState by editorViewModel.autoSave.savingState.collectAsStateWithLifecycle()

    // 9-2. 저장 실패 전이 Snackbar — host 전용 독립 채널. EditorScreen 내부의 dispatch 결과
    //      Snackbar (EditorViewModel.lastOutcome) 와 분리한다 — 명령 dispatch 관문(ADR-0012)의
    //      결과 채널에 저장 실패를 얹지 않는다는 금지선이다.
    //
    //      표출 빈도: 이 LaunchedEffect 는 composition 수명 안에서 `→ Error` 전이당 1회 실행된다.
    //      동일 실패가 지속돼도 재표출되지 않는 이유는 AutoSaveController 의 재진입 경계
    //      (lastFailedVersion — 같은 version 의 재시도를 루프가 건너뛴다) 가 재대입 자체를
    //      막기 때문이다. Activity 재생성으로 composition 이 새로 서면 같은 Error 상태로
    //      한 번 더 표출될 수 있다 (설계상 허용 — 실패 사실은 계속 관측 대상이다).
    val autoSaveSnackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(savingState) {
        val state = savingState
        if (state is SavingState.Error) {
            autoSaveSnackbarHostState.showSnackbar("저장 실패: ${state.message}")
        }
    }

    // 9-3. 세션 밖 표출 — Editor 재진입 시 지난 세션 저장 실패 기록 조회. 표출 범위는 Editor
    //      재진입 한정이며 Library 카드 표출은 범위 밖이다. 조회는 기록을 소거하지 않는다 —
    //      해소는 오직 다음 저장 성공(saveOnce) 또는 문서 삭제 시에만 일어난다. composition
    //      진입마다 1회 실행되므로 Activity 재생성 시에는 다시 표출된다(설계상 허용 — 저장
    //      성공 없이 재진입만 반복하면 계속 표출되는 것이 의도된 계약이다).
    LaunchedEffect(item.id) {
        val failure = saveFailureStore.get(item.id)
        if (failure != null) {
            autoSaveSnackbarHostState.showSnackbar(
                "이전 세션에서 마지막 저장이 실패했습니다 (${formatFailureTimestamp(failure.failedAt)})",
            )
        }
    }

    // 9-4. Undo/Redo 가용 상태 — host 가 표시 전용으로 collect 후 AppBar 하향.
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
                savingState = savingState,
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
        snackbarHost = { SnackbarHost(autoSaveSnackbarHostState) },
    ) { padding ->
        EditorScreen(
            // 인셋 소비 신호 게시 — padding 은 공간 축소일 뿐 소비 신호가 아니므로,
            //   consumeWindowInsets(padding) 으로 4변 소비를 신고한다. EditorScreen 내부
            //   Scaffold(topBar/bottomBar/FAB 없음)는 이 신호를 onConsumedWindowInsetsChanged
            //   로 수신해 자신의 contentWindowInsets(systemBars)를 exclude 하는 자기보정을
            //   수행한다 — 이 결선이 없으면 내부 Scaffold 가 topBar 부재로 systemBars 원값을
            //   그대로 재계상해 4변 인셋이 이중 계상된다 (DOCUNOTE-221).
            //   성립 근거는 material3 1.3.0 / foundation-layout 1.7.3 (BOM 2024.09.03) 구현이며,
            //   BOM 상향으로 이 자기보정 거동이 바뀌면 EditorInsetSingleCountGuardTest 가
            //   콘텐츠 원점 4변 실측으로 감지한다 (소스 텍스트가 아니라 기하를 잰다).
            //   전제: EditorScreen 은 받은 modifier 를 내부 Scaffold 에 그대로 싣는다 — 소비
            //   신고 노드가 내부 Scaffold 의 onConsumedWindowInsetsChanged 콜백보다 상류에
            //   있어야 자기보정이 성립한다. EditorScreen 이 향후 이 modifier 를 내부 Box 등
            //   하류로 옮기면 소비 신호가 밀려 조용히 회귀할 수 있다.
            modifier = Modifier
                .padding(padding)
                .consumeWindowInsets(padding),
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

/**
 * 로드 실패 원인을 사용자 표시용 문구로 변환한다.
 *
 * `DocumentRepository.loadDocument` 경유 로드는 domain 검증 실패를
 * `DeserializationException` 으로 wrap 한다 (`LocalDocumentRepository.loadDocument` —
 * 직렬화기 내부 검증이 먼저 실패해 [DomainInvariantViolation] 을 던지고, 이를 감싼 마지막
 * catch 가 `DeserializationException("Failed to deserialize document: …", cause)` 로
 * 재포장한다). 그대로 노출하면 `invariantId` 가 표면에서 사라져 진단성이 후퇴하므로,
 * cause chain 을 훑어 [DomainInvariantViolation] 을 찾으면 그 `invariantId` 를 메시지에
 * 보존한다.
 *
 * 화면 문구에 싣는 것은 `invariantId` 까지이고 위반 본문 메시지는 생략한다 — 사용자에게
 * 의미 있는 식별자만 남기려는 의도적 선택이며, 진단에 필요한 전문은 호출 지점의 `Log.e`
 * 가 stack 과 함께 보존한다.
 *
 * @param cause [LoadResult.Error.cause]
 * @return 사용자 표시용 실패 사유 문구
 */
internal fun formatLoadFailureReason(cause: Throwable): String {
    val invariantViolation = generateSequence(cause) { it.cause }
        .filterIsInstance<DomainInvariantViolation>()
        .firstOrNull()
    return if (invariantViolation != null) {
        "문서 검증 실패 (${invariantViolation.invariantId})"
    } else {
        "문서 열기 실패: ${cause.message ?: cause::class.simpleName}"
    }
}

/** 세션 밖 저장 실패 표출 Snackbar 문구용 시각 포맷 — 상대 시간 등 부가 기능은 미도입(KISS). */
private fun formatFailureTimestamp(epochMillis: Long): String {
    val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
    return formatter.format(Date(epochMillis))
}
