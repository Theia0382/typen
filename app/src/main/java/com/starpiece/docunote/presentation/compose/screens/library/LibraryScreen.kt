package com.starpiece.docunote.presentation.compose.screens.library

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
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
import com.starpiece.docunote.presentation.util.importFailureMessage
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
 *   (vendor MIME) → [LibraryRepository.exportToStream]
 * - **카드 ⋮ → "삭제"** → [DeleteConfirmDialog] → [LibraryRepository.delete]
 *
 * # PDF Export 결선
 *
 * - **카드 ⋮ → "PDF로 내보내기"** → SAF
 *   [ActivityResultContracts.CreateDocument] launcher (`application/pdf`) →
 *   [LibraryRepository.exportToPdfStream]
 * - 성공 시 "PDF 내보내기 완료" / 실패 시 "PDF 내보내기 실패" Toast.
 *
 * # ContentResolver 책임 이관
 *
 * Domain Layer 순수성 회복을 위해 [LibraryRepository] interface 가 [java.io.InputStream] /
 * [java.io.OutputStream] 만 수신하도록 정제됨에 따라, SAF Uri ↔ stream 변환
 * (`context.contentResolver.openInputStream` / `openOutputStream` + `use` 블록) 책임은
 * 본 호출 사이트로 이관되었습니다. SAF 메타데이터에서 `displayName` 추출
 * ([extractDisplayNameFromUri]) 도 호출자 책임입니다 — PdfExporter 패턴 일관.
 *
 * # SAF launcher 2종
 *
 * - **Import**: [OpenableOpenDocument] (`ActivityResultContracts.OpenDocument` 서브클래스,
 *   `Intent.CATEGORY_OPENABLE` 부여 — byte stream 으로 열 수 없는 가상(클라우드 전용) 문서는
 *   picker 에서 배제된다) — 사용자 선택 URI 로 부터 byte stream 복사 (transient 권한). 적용
 *   MIME allowlist = [DNOTE_IMPORT_MIME_TYPES] (3종) (vendor MIME + `application/octet-stream`
 *   + `application/zip`) — SAF 제공자가 vendor MIME 을 보고하지 않는 경우의 picker 비활성을
 *   완화하는 안내일 뿐, 최종 판정은 [LibraryRepository.importFromStream] 사후 검증이 담당한다.
 * - **Export**: [ActivityResultContracts.CreateDocument] — vendor MIME 으로 새 파일 생성.
 *   suggestedName 은 `sanitizeForFileName(item.displayName).dnote`.
 *
 * # Toast 안내
 *
 * 실패는 모두 Toast 로 단일 패턴. Import 실패 문면은 [importFailureMessage] 가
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
 * `pendingExportItemId` 는 SAF launcher 의 콜백 시점에 어떤 항목이 export 대상인지 추적하기 위한
 * pendant. launcher.launch() 시점에 set, 콜백 진입 즉시 clear (idempotent). 사용자가 SAF UI 를
 * 취소해도 pending 이 정확히 정리됨.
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

    // Export pending state — SAF launcher 콜백 시점에 어떤 항목이 export 대상인지 추적
    var pendingExportItemId by remember { mutableStateOf<String?>(null) }

    // PDF Export pending state (.dnote pending 과 분리하여 동시 진행 안전)
    var pendingPdfExportItemId by remember { mutableStateOf<String?>(null) }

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
                // SAF 메타데이터에서 displayName 추출 (manifest.displayName 폴백 가능)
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

    // Export launcher (SAF CreateDocument, vendor MIME 만 발급)
    // ContentResolver.openOutputStream + use 블록 책임은 호출자.
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(DnoteFormat.MIME_TYPE),
    ) { uri: Uri? ->
        // pending 정리는 idempotent — 사용자 취소 시에도 안전
        val itemId = pendingExportItemId
        pendingExportItemId = null
        if (uri == null || itemId == null) return@rememberLauncherForActivityResult
        val resolver = context.contentResolver
        coroutineScope.launch {
            val ok = try {
                withMainResume {
                    withContext(Dispatchers.IO) {
                        val output = resolver.openOutputStream(uri)
                            ?: throw java.io.IOException("Cannot open output stream for URI: $uri")
                        output.use { stream ->
                            libraryRepository.exportToStream(itemId, stream)
                        }
                    }
                }
            } catch (t: Throwable) {
                // exportToStream 은 실패를 false 로 반환하고 취소는 그대로 전파한다 — 여기서는 ContentResolver
                // 단계 예외와 함께 화면 scope 가 취소될 때의 취소도 잡아 실패로 표시한다
                Log.w(TAG, "Export failed (exception)", t)
                false
            }
            Toast.makeText(
                context,
                if (ok) "내보내기 완료" else "내보내기 실패",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    // PDF Export launcher (SAF CreateDocument, application/pdf MIME)
    //
    // .dnote launcher 와 동일 패턴 (pending state idempotent 정리, Toast 안내).
    // ContentResolver.openOutputStream + use 블록 책임은 호출자.
    val pdfExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(PdfFormat.MIME_TYPE),
    ) { uri: Uri? ->
        val itemId = pendingPdfExportItemId
        pendingPdfExportItemId = null
        if (uri == null || itemId == null) return@rememberLauncherForActivityResult
        val resolver = context.contentResolver
        coroutineScope.launch {
            val ok = try {
                withMainResume {
                    withContext(Dispatchers.IO) {
                        val output = resolver.openOutputStream(uri)
                            ?: throw java.io.IOException("Cannot open output stream for URI: $uri")
                        output.use { stream ->
                            libraryRepository.exportToPdfStream(itemId, stream)
                        }
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "PDF Export failed (exception)", t)
                false
            }
            Toast.makeText(
                context,
                if (ok) "PDF 내보내기 완료" else "PDF 내보내기 실패",
                Toast.LENGTH_SHORT,
            ).show()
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
            pendingExportItemId = item.id
            // suggestedName: sanitize(displayName).dnote
            exportLauncher.launch("${sanitizeForFileName(item.displayName)}.dnote")
        },
        onPdfExport = { item ->
            // suggestedName: sanitize(displayName).pdf
            pendingPdfExportItemId = item.id
            pdfExportLauncher.launch(
                "${sanitizeForFileName(item.displayName)}${PdfFormat.EXTENSION_WITH_DOT}",
            )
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
 * SAF [Uri] 메타데이터에서 표시 이름 ([OpenableColumns.DISPLAY_NAME]) 을 추출합니다.
 *
 * # 책임
 *
 * SAF launcher 결과 Uri 는 일반적으로 `content://...` 스킴을 가지며, ContentResolver 의
 * cursor query 로 사용자 가시 파일명을 얻을 수 있습니다. 본 함수는 `LibraryRepository
 * .importFromStream` 호출 직전 메타데이터를 추출하여 `displayName` 인자로 전달하기
 * 위한 호출자 책임을 담당합니다 (Domain Layer 순수성 보존).
 *
 * # 폴백 정책
 *
 * - cursor query 실패 / DISPLAY_NAME 컬럼 부재 / 빈 값 → `null` 반환
 * - `null` 반환 시 [com.starpiece.docunote.domain.library.repository.LibraryRepository
 *   .importFromStream] 가 manifest.displayName 폴백을 사용 (.dnote 자체 메타데이터)
 * - `.dnote` 확장자가 포함된 경우 제거 (SAF 가 일반적으로 확장자 포함 반환)
 *
 * # 예외 정책
 *
 * 본 함수는 예외를 전파하지 않습니다 — 메타데이터 추출 실패는 manifest 폴백이 정상 흐름이므로
 * 일반 호출 사이트에서 try/catch 가 필요 없습니다.
 *
 * @param resolver [android.content.ContentResolver] (`context.contentResolver`)
 * @param uri SAF [OpenableOpenDocument] 결과 URI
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
