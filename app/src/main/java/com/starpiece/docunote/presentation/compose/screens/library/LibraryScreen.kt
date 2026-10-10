package com.starpiece.docunote.presentation.compose.screens.library

import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.data.library.thumbnail.ThumbnailCache
import com.starpiece.docunote.data.serializer.dnote.DnoteFormat
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.presentation.compose.screens.library.dialogs.DeleteConfirmDialog
import com.starpiece.docunote.presentation.compose.screens.library.dialogs.RenameDialog
import com.starpiece.docunote.presentation.compose.util.withMainResume
import com.starpiece.docunote.presentation.export.PdfFormat
import com.starpiece.docunote.presentation.util.exportResultNotice
import com.starpiece.docunote.presentation.util.importFailureMessage
import com.starpiece.docunote.presentation.util.openExportOutputStream
import com.starpiece.docunote.presentation.util.queryDisplayName
import com.starpiece.docunote.presentation.util.showExportResultToast
import com.starpiece.docunote.presentation.util.sanitizeForFileName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.context.GlobalContext

private const val TAG = "LibraryScreen"

/**
 * Library 화면.
 *
 * # 책임
 *
 * - [LibraryRepository.observeAll] 구독 → 정렬 → [LazyVerticalGrid] 렌더링
 * - 항목 0개 시 [LibraryEmptyState] 표시
 * - FAB 클릭 시 [LibraryRepository.createDocument] 후 [onOpenEditor] 콜백
 * - 카드 클릭 시 [onOpenEditor] (Editor 진입은 NavHost 가 라우팅)
 *
 * # 액션 결선
 *
 * - **AppBar Import** ([Icons.Outlined.FileDownload]) 클릭 → SAF
 *   [OpenableOpenDocument] launcher → [LibraryRepository.importFromStream]
 * - **카드 ⋮ → "이름 변경"** → [RenameDialog] → [LibraryRepository.rename]
 * - **카드 ⋮ → "내보내기"** → SAF [ActivityResultContracts.CreateDocument] launcher
 *   ([DNOTE_GENERIC_MIME_TYPE]) → [LibraryRepository.exportToStream]
 * - **카드 ⋮ → "삭제"** → [DeleteConfirmDialog] → [LibraryRepository.delete]
 *
 * # PDF Export 결선
 *
 * - **카드 ⋮ → "PDF로 내보내기"** → SAF
 *   [ActivityResultContracts.CreateDocument] launcher (`application/pdf`) →
 *   [LibraryRepository.exportToPdfStream]
 * - 성공 시 "PDF 내보내기 완료"(이름 충돌로 번호가 붙었으면 충돌 안내) / 실패 시 "PDF 내보내기 실패" Toast.
 *
 * # ContentResolver 책임 이관
 *
 * Domain Layer 순수성 회복을 위해 [LibraryRepository] interface 가 [java.io.InputStream] /
 * [java.io.OutputStream] 만 수신하도록 정제됨에 따라, SAF Uri ↔ stream 변환
 * (`context.contentResolver.openInputStream` / [openExportOutputStream] + `use` 블록) 책임은
 * 본 호출 사이트로 이관되었습니다. SAF 메타데이터에서 `displayName` 추출
 * ([dnoteImportDisplayName]) 도 호출자 책임입니다 — PdfExporter 패턴 일관.
 *
 * # SAF launcher 2종
 *
 * - **Import**: [OpenableOpenDocument] (`ActivityResultContracts.OpenDocument` 서브클래스,
 *   `Intent.CATEGORY_OPENABLE` 부여 — byte stream 으로 열 수 없는 가상(클라우드 전용) 문서는
 *   picker 에서 배제된다) — 사용자 선택 URI 로 부터 byte stream 복사 (transient 권한). 적용
 *   MIME allowlist = [DNOTE_IMPORT_MIME_TYPES] (3종) (vendor MIME + `application/octet-stream`
 *   + `application/zip`) — SAF 제공자가 vendor MIME 을 보고하지 않는 경우의 picker 비활성을
 *   완화하는 안내일 뿐, 최종 판정은 [LibraryRepository.importFromStream] 사후 검증이 담당한다.
 * - **Export**: [ActivityResultContracts.CreateDocument] — 요청 MIME 은 [DNOTE_GENERIC_MIME_TYPE]
 *   (`application/octet-stream`)다. 형식 MIME 을 요청하면 문서 제공자가 이름 충돌 번호를 확장자 뒤에 붙여
 *   (`새 문서.dnote (1)`) 확장자가 깨지고, 저장 화면이 기존 `.dnote` 파일을 골라 덮어쓰지 못한다(ADR-0213).
 *   suggestedName 은 `sanitizeForFileName(item.displayName)` + `.dnote`. 출력 대상은
 *   [openExportOutputStream] 으로 잘라 내며 연다 — 사용자가 저장 화면에서 기존 파일을 골라 "바꾸기" 하면
 *   그 기존 문서가 대상이 된다.
 *
 * # Toast 안내
 *
 * 실패는 모두 Toast 로 단일 패턴. 두 내보내기의 성공 문면은 [exportResultNotice] 가 정한다 — 결과 문서의
 * 실제 이름([queryDisplayName])이 제안 이름에 이름 충돌 번호가 붙은 꼴(`새 문서 (1).dnote`)이면 "같은 이름의
 * 파일이 있어 '{실제 이름}'(으)로 저장했습니다"(긴 Toast), 아니면 완료 문면이다. Import 실패 문면은 [importFailureMessage] 가
 * 예외 타입별로 형식 거부 / 비형식 실패 / 손상·비호환 3종으로 분류해 생성한다 —
 * 상세 원인은 Logcat 으로 확인.
 *
 * # Dialog 상태 관리
 *
 * `renameTarget` / `deleteTarget` `mutableStateOf<LibraryItem?>`. non-null 일 때 Dialog 노출.
 * Dialog 의 onConfirm/onDismiss 가 상태를 null 로 되돌려 닫는다 (단방향 흐름).
 *
 * # Export pending state
 *
 * `pendingExport` · `pendingPdfExport` 는 SAF launcher 의 콜백 시점에 어떤 항목을 어떤 제안 이름으로
 * 내보내는지 추적하는 대기 칸([PendingExport]). launcher.launch() 시점에 set, 콜백 진입 즉시 clear
 * (idempotent). 사용자가 SAF UI 를 취소해도 pending 이 정확히 정리됨.
 *
 * # DI 주입 (Koin GlobalContext)
 *
 * [com.starpiece.docunote.presentation.compose.screens.editor.EditorScreenHost] 와 동일한
 * [GlobalContext.get] 패턴.
 *
 * # SRP / 테스트 가능성
 *
 * 본 Composable 은 DI 결선 + Flow 구독 + SAF launcher + Dialog 상태 관리 + 콜백 라우팅을
 * 담당하고, 실제 UI 조립은 [LibraryScreenContent] 로 분리되어 있다. 단위 테스트는
 * [LibraryScreenContent] 를 직접 호출하여 Koin 의존성 / SAF 환경 없이 검증.
 *
 * - 본 Composable: 데이터 구독 + SAF launcher + Dialog 상태 + DI 결선
 * - UI 조립 (Scaffold + AppBar + FAB + Grid + Empty): [LibraryScreenContent]
 * - 카드 단일 표시 / 썸네일 폴백 / DropdownMenu: [LibraryItemCard]
 * - Editor 라우팅: NavHost (콜백 위임)
 *
 * @param onOpenEditor Editor 진입 콜백 ([com.starpiece.docunote.domain.library.model.LibraryItem.id])
 * @param modifier Compose Modifier
 */
@Composable
fun LibraryScreen(
    onOpenEditor: (itemId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    // DI 2종 — Koin GlobalContext (EditorScreenHost 와 동일 패턴)
    val koin = remember { GlobalContext.get() }
    val libraryRepository: LibraryRepository = remember { koin.get() }
    val thumbnailCache: ThumbnailCache = remember { koin.get() }

    // 카드가 소비하는 썸네일 확보 콜백 — 그리드 전 카드로 전파되므로 인스턴스를 고정한다
    // (미고정 시 LibraryScreen 재구성마다 새 람다가 내려가 카드 전량이 재구성된다).
    val onEnsureThumbnail: suspend (String) -> String? =
        remember(libraryRepository) { libraryRepository::ensureThumbnail }

    // observeAll() Flow → State (lifecycle-aware). 목록은 저장소 잠금 디스패처(IO)에서 갱신되므로 수집 문맥을
    // 메인으로 둔다(ui-assembly Spec UI-INV7 — 수명 인지 수집도 수집 블록은 호출자 문맥에서 돈다).
    val items by libraryRepository.observeAll()
        .collectAsStateWithLifecycle(initialValue = emptyList(), context = Dispatchers.Main.immediate)

    // 정렬 — 최근 수정 우선, items 참조 변경 시에만 재계산
    val sortedItems = remember(items) {
        items.sortedByDescending { it.modifiedAt }
    }

    // Dialog 상태
    var renameTarget by remember { mutableStateOf<LibraryItem?>(null) }
    var deleteTarget by remember { mutableStateOf<LibraryItem?>(null) }

    // Export pending state — SAF launcher 콜백 시점에 어떤 항목을 어떤 제안 이름으로 내보내는지 추적
    var pendingExport by remember { mutableStateOf<PendingExport?>(null) }

    // PDF Export pending state (.dnote pending 과 분리하여 동시 진행 안전)
    var pendingPdfExport by remember { mutableStateOf<PendingExport?>(null) }

    // Import launcher (SAF OpenableOpenDocument, DNOTE_IMPORT_MIME_TYPES allowlist)
    // ContentResolver.openInputStream + use 블록 책임은 호출자.
    // SAF 메타데이터에서 displayName 추출하여 Repository 에 전달.
    val importLauncher = rememberLauncherForActivityResult(
        contract = OpenableOpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult // 사용자 취소
        val resolver = context.contentResolver
        coroutineScope.launch {
            try {
                // SAF 메타데이터에서 displayName 추출 (null 이면 Repository 가 문서 metadata 표시명으로 폴백)
                val safDisplayName = dnoteImportDisplayName(resolver, uri)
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
                    Log.d(TAG, "Imported document: id=${item.id}, displayName=${item.displayName}")
                }
                Toast.makeText(
                    context,
                    "Import 완료: ${item.displayName}",
                    Toast.LENGTH_SHORT,
                ).show()
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (t: Throwable) {
                Log.w(TAG, "Import failed", t)
                // 예외 타입별 분류 문면 — 상세 원인은 Logcat
                Toast.makeText(
                    context,
                    importFailureMessage(t),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    // Export launcher (SAF CreateDocument, 일반 바이너리 MIME — 형식 MIME 을 요청하면 제공자가 이름 충돌 번호를
    // 확장자 뒤에 붙인다. DNOTE_GENERIC_MIME_TYPE KDoc)
    // 출력 스트림은 openExportOutputStream(잘라 내기 모드)으로 열고 use 블록으로 닫는다.
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(DNOTE_GENERIC_MIME_TYPE),
    ) { uri: Uri? ->
        // pending 정리는 idempotent — 사용자 취소 시에도 안전
        val pending = pendingExport
        pendingExport = null
        if (uri == null || pending == null) return@rememberLauncherForActivityResult
        val resolver = context.contentResolver
        coroutineScope.launch {
            val notice = try {
                withMainResume {
                    withContext(Dispatchers.IO) {
                        val output = openExportOutputStream(resolver, uri)
                            ?: throw java.io.IOException("Cannot open output stream for URI: $uri")
                        val ok = output.use { stream ->
                            libraryRepository.exportToStream(pending.itemId, stream)
                        }
                        // 실제 저장 이름은 스트림을 닫은 뒤 조회한다 — 이름 충돌로 번호가 붙었으면 안내한다
                        if (ok) {
                            exportResultNotice("내보내기 완료", pending.suggestedName, queryDisplayName(resolver, uri))
                        } else {
                            null
                        }
                    }
                }
            } catch (t: Throwable) {
                // exportToStream 은 실패를 false 로 반환하고 취소는 그대로 전파한다 — 여기서는 ContentResolver
                // 단계 예외와 함께 화면 scope 가 취소될 때의 취소도 잡아 실패로 표시한다
                Log.w(TAG, "Export failed (exception)", t)
                null
            }
            showExportResultToast(context, notice, failureMessage = "내보내기 실패")
        }
    }

    // PDF Export launcher (SAF CreateDocument, application/pdf MIME)
    //
    // .dnote launcher 와 동일 패턴 (pending state idempotent 정리, 잘라 내기 모드 출력, 결과 안내 Toast).
    val pdfExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(PdfFormat.MIME_TYPE),
    ) { uri: Uri? ->
        val pending = pendingPdfExport
        pendingPdfExport = null
        if (uri == null || pending == null) return@rememberLauncherForActivityResult
        val resolver = context.contentResolver
        coroutineScope.launch {
            val notice = try {
                withMainResume {
                    withContext(Dispatchers.IO) {
                        val output = openExportOutputStream(resolver, uri)
                            ?: throw java.io.IOException("Cannot open output stream for URI: $uri")
                        val ok = output.use { stream ->
                            libraryRepository.exportToPdfStream(pending.itemId, stream)
                        }
                        if (ok) {
                            exportResultNotice("PDF 내보내기 완료", pending.suggestedName, queryDisplayName(resolver, uri))
                        } else {
                            null
                        }
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "PDF Export failed (exception)", t)
                null
            }
            showExportResultToast(context, notice, failureMessage = "PDF 내보내기 실패")
        }
    }

    LibraryScreenContent(
        items = sortedItems,
        onOpenEditor = onOpenEditor,
        onCreateDocument = {
            // createDocument() 인자 생략 → 기본 displayName 자동 발급 (DefaultFileNameGenerator)
            coroutineScope.launch {
                try {
                    val item = withMainResume { libraryRepository.createDocument() }
                    if (BuildConfig.DEBUG) {
                        Log.d(
                            TAG,
                            "Created new document: id=${item.id}, sourceUri=${item.sourceUri}",
                        )
                    }
                    onOpenEditor(item.id)
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to create new document", t)
                    Toast.makeText(
                        context,
                        "문서 생성 실패",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        },
        onImport = {
            // OpenDocument 의 input = MIME types 배열. allowlist 는 DNOTE_IMPORT_MIME_TYPES SSoT.
            importLauncher.launch(DNOTE_IMPORT_MIME_TYPES.toTypedArray())
        },
        onRename = { item -> renameTarget = item },
        onExport = { item ->
            // suggestedName: sanitize(displayName).dnote — 결과 안내가 같은 이름과 실제 저장 이름을 비교한다
            val suggestedName = "${sanitizeForFileName(item.displayName)}${DnoteFormat.EXTENSION_WITH_DOT}"
            pendingExport = PendingExport(item.id, suggestedName)
            exportLauncher.launch(suggestedName)
        },
        onPdfExport = { item ->
            // suggestedName: sanitize(displayName).pdf
            val suggestedName = "${sanitizeForFileName(item.displayName)}${PdfFormat.EXTENSION_WITH_DOT}"
            pendingPdfExport = PendingExport(item.id, suggestedName)
            pdfExportLauncher.launch(suggestedName)
        },
        onDelete = { item -> deleteTarget = item },
        thumbnailCache = thumbnailCache,
        onEnsureThumbnail = onEnsureThumbnail,
        modifier = modifier,
    )

    // RenameDialog — renameTarget non-null 시 노출
    renameTarget?.let { target ->
        RenameDialog(
            initialName = target.displayName,
            onConfirm = { newName ->
                coroutineScope.launch {
                    val ok = try {
                        withMainResume { libraryRepository.rename(target.id, newName) }
                    } catch (t: Throwable) {
                        Log.w(TAG, "Rename failed (exception)", t)
                        false
                    }
                    if (!ok) {
                        Toast.makeText(
                            context,
                            "이름 변경 실패",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
                renameTarget = null
            },
            onDismiss = { renameTarget = null },
        )
    }

    // DeleteConfirmDialog — deleteTarget non-null 시 노출
    deleteTarget?.let { target ->
        DeleteConfirmDialog(
            displayName = target.displayName,
            onConfirm = {
                coroutineScope.launch {
                    val ok = try {
                        withMainResume { libraryRepository.delete(target.id) }
                    } catch (t: Throwable) {
                        Log.w(TAG, "Delete failed (exception)", t)
                        false
                    }
                    if (!ok) {
                        Toast.makeText(
                            context,
                            "삭제 실패",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null },
        )
    }
}

/**
 * Library 화면의 순수 UI 부분.
 *
 * # 추출 사유 (테스트 가능성)
 *
 * [LibraryScreen] 은 [GlobalContext.get] 으로 Koin 의존성을 직접 acquire 하며 SAF launcher 와
 * Dialog 상태를 관리하므로 단위 테스트에서 직접 호출하기 어렵다. 본 Composable 은 모든 의존성과
 * 콜백을 파라미터로 받아 테스트 친화적이다 (DIP).
 *
 * # 책임
 *
 * - [Scaffold] 구성 (TopAppBar = [LibraryAppBar], FAB = [FloatingActionButton])
 * - [items] 가 비어 있으면 [LibraryEmptyState], 아니면 [LazyVerticalGrid] + [LibraryItemCard]
 * - FAB / AppBar / 카드 / 카드 메뉴 클릭 → 콜백 위임 (실제 SAF / Repository / Toast / Dialog 트리거는 [LibraryScreen] 의 책임)
 *
 * # 정렬 가정
 *
 * 호출자 ([LibraryScreen]) 가 이미 [LibraryItem.modifiedAt] 내림차순으로 정렬한 리스트를
 * 전달한다고 가정한다. 본 함수 내부에서 재정렬하지 않는다.
 *
 * @param items 표시할 라이브러리 항목 (호출자가 정렬 책임)
 * @param onOpenEditor 카드 / FAB 진입 콜백 — 인자: `LibraryItem.id`
 * @param onCreateDocument FAB 클릭 콜백
 * @param onImport AppBar Import IconButton 클릭 콜백
 * @param onRename 카드 메뉴 "이름 변경" 콜백 — 인자: 대상 [LibraryItem]
 * @param onExport 카드 메뉴 "내보내기" 콜백 — 인자: 대상 [LibraryItem]
 * @param onPdfExport 카드 메뉴 "PDF로 내보내기" 콜백 — 인자: 대상 [LibraryItem]
 * @param onDelete 카드 메뉴 "삭제" 콜백 — 인자: 대상 [LibraryItem]
 * @param thumbnailCache [LibraryItemCard] 에 전달
 * @param onEnsureThumbnail [LibraryItemCard] 에 전달 — `id` → 썸네일 절대 경로(또는 `null`) 콜백.
 *   [LibraryScreen] 이 [LibraryRepository.ensureThumbnail] 을 닫아 넘긴다
 * @param modifier Compose Modifier
 */
@Composable
internal fun LibraryScreenContent(
    items: List<LibraryItem>,
    onOpenEditor: (itemId: String) -> Unit,
    onCreateDocument: () -> Unit,
    onImport: () -> Unit,
    onRename: (LibraryItem) -> Unit,
    onExport: (LibraryItem) -> Unit,
    onPdfExport: (LibraryItem) -> Unit,
    onDelete: (LibraryItem) -> Unit,
    thumbnailCache: ThumbnailCache,
    onEnsureThumbnail: suspend (String) -> String?,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = { LibraryAppBar(onImport = onImport) },
        floatingActionButton = {
            FloatingActionButton(onClick = onCreateDocument) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "새 문서",
                )
            }
        },
    ) { padding ->
        if (items.isEmpty()) {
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
                    items = items,
                    key = { it.id }, // stable key — 빠른 스크롤 시 carry-over 방지
                ) { item ->
                    LibraryItemCard(
                        item = item,
                        thumbnailCache = thumbnailCache,
                        onEnsureThumbnail = onEnsureThumbnail,
                        onClick = { onOpenEditor(item.id) },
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

/**
 * 내보내기 선택기를 연 항목과 선택기에 넘긴 제안 파일 이름 — 선택기 결과가 올 때 내보낼 항목을 찾고, 실제 저장
 * 이름과 비교해 이름 충돌 안내를 정한다([exportResultNotice]).
 */
private data class PendingExport(val itemId: String, val suggestedName: String)
