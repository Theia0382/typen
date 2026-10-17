package com.starpiece.docunote.presentation.compose.screens.library

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.starpiece.docunote.application.library.LibraryUiState
import com.starpiece.docunote.application.library.LibraryViewModel
import com.starpiece.docunote.application.notice.ExportKind
import com.starpiece.docunote.domain.document.format.DnoteFileType
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.presentation.compose.navigation.rememberResumedOnly
import com.starpiece.docunote.presentation.compose.screens.library.dialogs.DeleteConfirmDialog
import com.starpiece.docunote.presentation.compose.screens.library.dialogs.RenameDialog
import com.starpiece.docunote.presentation.export.PdfFormat
import com.starpiece.docunote.presentation.saf.SafDocumentTransfers
import com.starpiece.docunote.presentation.util.sanitizeForFileName
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

/**
 * Library 화면 — 상태 보유자([LibraryViewModel])의 상태를 그리고 의도를 올린다.
 *
 * # 책임
 *
 * - 목록 상태 표시 — 첫 로드 중 진행 표시, 빈 라이브러리면 [LibraryEmptyState], 아니면 [LazyVerticalGrid]
 * - 카드 선택 → [onOpenEditor] (생성 진행 중에는 막는다 — 생성 완료 이동이 그 위에 또 쌓이지 않게)
 * - 앱 바 더보기 → "오픈소스 라이선스" → [onOpenLicenses] (생성 진행 중에는 막는다 — 생성 완료 이동이 라이선스 화면
 *   위에 쌓이지 않게)
 * - 새 문서 → [LibraryViewModel.createDocument] (이 항목이 RESUMED 일 때만 — 이동이 시작된 뒤의 연타가 두 번째 문서를
 *   만들지 않게), 생성 완료 → [onOpenCreated]
 * - 이름 변경 · 삭제 대화상자 → [LibraryViewModel.rename] · [LibraryViewModel.delete]
 * - 가져오기 · `.dnote` 내보내기 · PDF 내보내기 → SAF 선택기 → [SafDocumentTransfers]
 *
 * 연산은 모두 앱 수명에서 끝까지 가고 결과는 앱 수준 알림으로 뜬다 — 화면을 떠나도 결과가 같다. 이 화면은 연산 코루틴을
 * 띄우지 않는다 — 화면이 띄우는 효과는 생성 완료 사건 수집 하나이고, 목록 상태 · 생성 진행 중은 수명 인지 수집으로 그린다.
 *
 * # SAF 선택기 3종
 *
 * - **가져오기**: [OpenableOpenDocument](열 수 있는 문서만, MIME 허용 목록 [DNOTE_IMPORT_MIME_TYPES] — 안내일 뿐 최종 판정은
 *   [LibraryRepository.importFromStream] 의 검사 게이트). 고른 문서를 [SafDocumentTransfers.importDocument] 에 넘긴다
 * - **`.dnote` 내보내기**: [ActivityResultContracts.CreateDocument] — 요청 MIME 은 [DNOTE_GENERIC_MIME_TYPE]
 *   (`application/octet-stream`)이다. 형식 MIME 을 요청하면 문서 제공자가 이름 충돌 번호를 확장자 뒤에 붙여
 *   (`새 문서.dnote (1)`) 확장자가 깨지고, 저장 화면이 기존 `.dnote` 파일을 골라 덮어쓰지 못한다(ADR-0213).
 *   제안 이름은 `sanitizeForFileName(표시명)` + `.dnote`
 * - **PDF 내보내기**: [ActivityResultContracts.CreateDocument] (`application/pdf`), 제안 이름 `sanitizeForFileName(표시명)` + `.pdf`
 *
 * 내보내기 메뉴를 누르면 대상 항목과 제안 이름을 상태 보유자의 대기 칸에 두고 선택기를 연다. 결과가 오면 대기 칸을 먼저
 * 꺼낸다(선택을 취소해도 비워진다). 대기 칸이 있으면 [SafDocumentTransfers.exportLibraryItem], 없으면(저장 상태 복원이 실패해
 * 결과만 온 경우) [SafDocumentTransfers.discardTarget] 가 대상을 처분하고 실패를 알린다.
 *
 * # 대화상자 상태
 *
 * 이름 변경 · 삭제 대상은 화면 상태(`remember`)다 — non-null 일 때 대화상자를 띄우고 확인 · 취소가 null 로 되돌린다. 재생성 때
 * 리셋되는 것은 수용된 성질이다(ADR-0055).
 *
 * @param onOpenEditor 카드 선택 이동 — 호출자가 RESUMED 가드를 씌운다
 * @param onOpenCreated 생성 완료 이동 — 사용자 입력이 아닌 단일 사건이라 가드 없이 이동한다
 * @param onOpenLicenses 라이선스 화면 이동 — 호출자가 RESUMED 가드를 씌운다
 * @param modifier Compose Modifier
 * @param viewModel 상태 보유자 — Library 라우트 백 스택 항목 수명
 */
@Composable
fun LibraryScreen(
    onOpenEditor: (itemId: String) -> Unit,
    onOpenCreated: (itemId: String) -> Unit,
    onOpenLicenses: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = koinViewModel(),
) {
    val transfers: SafDocumentTransfers = koinInject()
    val thumbnailCache: ThumbnailBitmapCache = koinInject()
    val libraryRepository: LibraryRepository = koinInject()

    // 카드가 소비하는 썸네일 확보 콜백 — 그리드 전 카드로 전파되므로 인스턴스를 고정한다
    // (미고정 시 재구성마다 새 람다가 내려가 카드 전량이 재구성된다).
    val onEnsureThumbnail: suspend (String) -> String? =
        remember(libraryRepository) { libraryRepository::ensureThumbnail }

    // 상태 보유자의 상태는 메인에서 갱신된다(상류 수집이 ViewModel 범위) — 수집 문맥을 따로 두지 않는다
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val creating by viewModel.creating.collectAsStateWithLifecycle()

    // 생성 완료 이동 — 화면이 보이는 동안(STARTED) 받는다. 그 밖에서 끝난 생성은 다시 보일 때 받는다
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnOpenCreated by rememberUpdatedState(onOpenCreated)
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.openCreated.collect { itemId -> currentOnOpenCreated(itemId) }
        }
    }

    // 새 문서 — 이 항목이 RESUMED 일 때만. 생성 진행 중의 연타는 상태 보유자가 막는다
    val createDocument = rememberResumedOnly { viewModel.createDocument() }

    var renameTarget by remember { mutableStateOf<LibraryItem?>(null) }
    var deleteTarget by remember { mutableStateOf<LibraryItem?>(null) }

    val importLauncher = rememberLauncherForActivityResult(
        contract = OpenableOpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult // 사용자 취소
        transfers.importDocument(uri)
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(DNOTE_GENERIC_MIME_TYPE),
    ) { uri: Uri? -> onExportPicked(ExportKind.DNOTE, uri, viewModel, transfers) }

    val pdfExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(PdfFormat.MIME_TYPE),
    ) { uri: Uri? -> onExportPicked(ExportKind.PDF, uri, viewModel, transfers) }

    LibraryScreenContent(
        uiState = uiState,
        openEnabled = !creating,
        onOpenEditor = onOpenEditor,
        onCreateDocument = createDocument,
        onImport = {
            // OpenDocument 의 input = MIME types 배열. allowlist 는 DNOTE_IMPORT_MIME_TYPES SSoT.
            importLauncher.launch(DNOTE_IMPORT_MIME_TYPES.toTypedArray())
        },
        onOpenLicenses = onOpenLicenses,
        onRename = { item -> renameTarget = item },
        onExport = { item ->
            val suggestedName = "${sanitizeForFileName(item.displayName)}${DnoteFileType.EXTENSION_WITH_DOT}"
            viewModel.beginExport(ExportKind.DNOTE, item.id, suggestedName)
            exportLauncher.launch(suggestedName)
        },
        onPdfExport = { item ->
            val suggestedName = "${sanitizeForFileName(item.displayName)}${PdfFormat.EXTENSION_WITH_DOT}"
            viewModel.beginExport(ExportKind.PDF, item.id, suggestedName)
            pdfExportLauncher.launch(suggestedName)
        },
        onDelete = { item -> deleteTarget = item },
        thumbnailCache = thumbnailCache,
        onEnsureThumbnail = onEnsureThumbnail,
        modifier = modifier,
    )

    renameTarget?.let { target ->
        RenameDialog(
            initialName = target.displayName,
            onConfirm = { newName ->
                viewModel.rename(target.id, newName)
                renameTarget = null
            },
            onDismiss = { renameTarget = null },
        )
    }

    deleteTarget?.let { target ->
        DeleteConfirmDialog(
            displayName = target.displayName,
            onConfirm = {
                viewModel.delete(target.id)
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null },
        )
    }
}

/**
 * 내보내기 선택기 결과 처리 — 대기 칸을 먼저 꺼내고(취소해도 비운다), 대기 칸이 있으면 내보내고 없으면 대상을 처분한다.
 */
private fun onExportPicked(kind: ExportKind, uri: Uri?, viewModel: LibraryViewModel, transfers: SafDocumentTransfers) {
    val pending = viewModel.takePendingExport(kind)
    if (uri == null) return
    if (pending == null) {
        transfers.discardTarget(kind, uri)
    } else {
        transfers.exportLibraryItem(kind, pending.itemId, uri, pending.suggestedName)
    }
}

/**
 * Library 화면의 순수 UI 부분.
 *
 * # 추출 사유 (테스트 가능성)
 *
 * [LibraryScreen] 은 Koin 에서 상태 보유자 · 결선 컴포넌트를 얻고 SAF launcher 와 대화상자 상태를 다룬다 — 그 결선을 보는
 * 테스트는 Koin · 선택기 등록부 · 상태 보유자를 갖춘 하네스로 [LibraryScreen] 을 합성한다. 본 Composable 은 모든 상태와
 * 콜백을 파라미터로 받아, 그런 준비 없이 표시 · 콜백만 보는 테스트가 직접 합성할 수 있다.
 *
 * # 책임
 *
 * - [Scaffold] 구성 (TopAppBar = [LibraryAppBar], FAB = [FloatingActionButton])
 * - [uiState] 가 [LibraryUiState.Loading] 이면 진행 표시, [LibraryUiState.Ready] 의 목록이 비면 [LibraryEmptyState], 아니면
 *   [LazyVerticalGrid] + [LibraryItemCard]
 * - FAB / AppBar / 카드 / 카드 메뉴 클릭 → 콜백 위임
 *
 * # 정렬 가정
 *
 * 목록은 상태 보유자가 [LibraryItem.modifiedAt] 내림차순으로 정렬해 넘긴다. 본 함수 내부에서 재정렬하지 않는다.
 *
 * @param uiState 목록 상태
 * @param openEnabled 카드 선택 · 라이선스 진입을 받을지 — 생성 진행 중에는 거짓
 * @param onOpenEditor 카드 선택 콜백 — 인자: `LibraryItem.id`
 * @param onCreateDocument FAB 클릭 콜백
 * @param onImport AppBar 가져오기 클릭 콜백
 * @param onOpenLicenses AppBar 더보기 메뉴 "오픈소스 라이선스" 클릭 콜백 — [openEnabled] 가 거짓이면 부르지 않는다
 * @param onRename 카드 메뉴 "이름 변경" 콜백 — 인자: 대상 [LibraryItem]
 * @param onExport 카드 메뉴 "내보내기" 콜백 — 인자: 대상 [LibraryItem]
 * @param onPdfExport 카드 메뉴 "PDF로 내보내기" 콜백 — 인자: 대상 [LibraryItem]
 * @param onDelete 카드 메뉴 "삭제" 콜백 — 인자: 대상 [LibraryItem]
 * @param thumbnailCache [LibraryItemCard] 에 전달
 * @param onEnsureThumbnail [LibraryItemCard] 에 전달 — `id` → 썸네일 절대 경로(또는 `null`) 콜백
 * @param modifier Compose Modifier
 */
@Composable
internal fun LibraryScreenContent(
    uiState: LibraryUiState,
    onOpenEditor: (itemId: String) -> Unit,
    onCreateDocument: () -> Unit,
    onImport: () -> Unit,
    onOpenLicenses: () -> Unit,
    onRename: (LibraryItem) -> Unit,
    onExport: (LibraryItem) -> Unit,
    onPdfExport: (LibraryItem) -> Unit,
    onDelete: (LibraryItem) -> Unit,
    thumbnailCache: ThumbnailBitmapCache,
    onEnsureThumbnail: suspend (String) -> String?,
    modifier: Modifier = Modifier,
    openEnabled: Boolean = true,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            LibraryAppBar(
                onImport = onImport,
                // 생성 진행 중에는 받지 않는다 — 카드 탭과 같다
                onOpenLicenses = { if (openEnabled) onOpenLicenses() },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onCreateDocument) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "새 문서",
                )
            }
        },
    ) { padding ->
        when (uiState) {
            LibraryUiState.Loading -> {
                // 첫 로드 중 — 빈 라이브러리와 구분해 진행 표시만 보인다
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
            is LibraryUiState.Ready -> if (uiState.items.isEmpty()) {
                // 빈 상태 — 별도 액션 버튼 없음 (FAB 가 우측 하단 상시 표시, KISS)
                LibraryEmptyState(modifier = Modifier.padding(padding))
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 160.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(
                        items = uiState.items,
                        key = { it.id }, // stable key — 빠른 스크롤 시 carry-over 방지
                    ) { item ->
                        LibraryItemCard(
                            item = item,
                            thumbnailCache = thumbnailCache,
                            onEnsureThumbnail = onEnsureThumbnail,
                            onClick = { if (openEnabled) onOpenEditor(item.id) },
                            onRename = { onRename(item) },
                            onExport = { onExport(item) },
                            onPdfExport = { onPdfExport(item) },
                            onDelete = { onDelete(item) },
                        )
                    }
                }
            }
        }
    }
}
