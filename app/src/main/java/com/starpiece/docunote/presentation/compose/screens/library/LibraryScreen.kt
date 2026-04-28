package com.starpiece.docunote.presentation.compose.screens.library

import android.util.Log
import android.widget.Toast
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.data.library.thumbnail.ThumbnailCache
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.domain.library.thumbnail.ThumbnailGenerator
import kotlinx.coroutines.launch
import org.koin.core.context.GlobalContext

private const val TAG = "LibraryScreen"

/**
 * Library 화면 (DOCUNOTE-136 Stage 3, Planning §3.2 / §3.6, DOCUNOTE-140 흡수).
 *
 * # 책임
 *
 * - [LibraryRepository.observeAll] 구독 → 정렬 → [LazyVerticalGrid] 렌더링
 * - 항목 0개 시 [LibraryEmptyState] 표시 (Planning §3.5)
 * - FAB 클릭 시 [LibraryRepository.createDocument] 후 [onOpenEditor] 콜백 (Planning P8)
 * - 카드 클릭 시 [onOpenEditor] (Editor 진입은 NavHost 가 라우팅)
 *
 * # DI 주입 (Koin GlobalContext, P11 보류)
 *
 * [com.starpiece.docunote.presentation.compose.screens.editor.EditorScreenHost] 와 동일한
 * [GlobalContext.get] 패턴을 채택한다 (Planning §3.2). EditorScreenHost 와 차이:
 * - `applicationScope` **미사용** — FAB 트리거는 [rememberCoroutineScope] (화면 라이프사이클).
 *   `createDocument()` 자체는 짧은 atomic 동작이므로 화면 이탈 시 취소되어도 안전.
 * - `FileManager` / `DocumentSerializer` **직접 미사용** — [DocumentRepository.loadDocument]
 *   가 lazy fallback 경로를 캡슐화 ([LibraryItemCard] 내부에서 사용).
 *
 * # 정렬 (Planning P7)
 *
 * `remember(items) { items.sortedByDescending { it.modifiedAt } }` — 최근 수정 우선.
 * `items` 참조 변경 시에만 재계산 (recomposition 안정성).
 *
 * # 그리드 레이아웃 (Planning P3 / R1)
 *
 * - [LazyVerticalGrid] `columns = GridCells.Adaptive(minSize = 160.dp)` — 태블릿 화면폭에서
 *   10인치 → 약 7열. 카드 비율 5:7 ([LibraryItemCard]) 과 결합되어 자연스러운 thumbnail wall.
 * - `items(sortedItems, key = { it.id })` — stable key 로 빠른 스크롤 시 carry-over 보장 (R1).
 * - `contentPadding = 12dp`, `verticalArrangement = spacedBy(12.dp)`, `horizontalArrangement = spacedBy(12.dp)`.
 *
 * # FAB (Planning P8)
 *
 * 실패 시 [Toast] 만 표시 ([com.starpiece.docunote.presentation.compose.screens.library
 * .LibraryPlaceholderScreen] 패턴 계승, 본 이슈에서 placeholder 대체).
 *
 * # SRP / 테스트 가능성 (Stage 4)
 *
 * 본 Composable 은 DI 결선 + Flow 구독 + 코루틴 트리거만 담당하고, 실제 UI 조립은
 * [LibraryScreenContent] 로 분리되어 있다 (Stage 4 에서 추출). 단위 테스트는
 * [LibraryScreenContent] 를 직접 호출하여 Koin 의존성 없이 검증할 수 있다.
 *
 * - 본 Composable: 데이터 구독 + FAB 액션 라우팅 + DI 결선
 * - UI 조립 (Scaffold + AppBar + FAB + Grid + Empty): [LibraryScreenContent]
 * - 카드 단일 표시 / 썸네일 폴백: [LibraryItemCard]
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

    // DI 4종 — Koin GlobalContext (EditorScreenHost 와 동일 패턴, P11 보류)
    val koin = remember { GlobalContext.get() }
    val libraryRepository: LibraryRepository = remember { koin.get() }
    val thumbnailCache: ThumbnailCache = remember { koin.get() }
    val thumbnailGenerator: ThumbnailGenerator = remember { koin.get() }
    val documentRepository: DocumentRepository = remember { koin.get() }

    // observeAll() Flow → State (lifecycle-aware)
    val items by libraryRepository.observeAll()
        .collectAsStateWithLifecycle(initialValue = emptyList())

    // 정렬 (P7) — 최근 수정 우선, items 참조 변경 시에만 재계산
    val sortedItems = remember(items) {
        items.sortedByDescending { it.modifiedAt }
    }

    LibraryScreenContent(
        items = sortedItems,
        onOpenEditor = onOpenEditor,
        onCreateDocument = {
            // P8: createDocument() 인자 생략 → 기본 displayName 자동 발급
            coroutineScope.launch {
                try {
                    val item = libraryRepository.createDocument()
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
        thumbnailCache = thumbnailCache,
        thumbnailGenerator = thumbnailGenerator,
        documentRepository = documentRepository,
        modifier = modifier,
    )
}

/**
 * Library 화면의 순수 UI 부분 (DOCUNOTE-136 Stage 4).
 *
 * # 추출 사유 (테스트 가능성)
 *
 * [LibraryScreen] 은 [GlobalContext.get] 으로 Koin 의존성을 직접 acquire 하므로 단위 테스트에서
 * 직접 호출하기 어렵다. 본 Composable 은 모든 의존성을 파라미터로 받아 테스트 친화적이다 (DIP).
 *
 * # 책임
 *
 * - [Scaffold] 구성 (TopAppBar = [LibraryAppBar], FAB = [FloatingActionButton])
 * - [items] 가 비어 있으면 [LibraryEmptyState], 아니면 [LazyVerticalGrid] + [LibraryItemCard]
 * - FAB 클릭 시 [onCreateDocument] 콜백 호출 (코루틴 launch / Toast 표시는 호출자 책임)
 * - 카드 클릭 시 [onOpenEditor] (`item.id` 전달)
 *
 * # 정렬 가정
 *
 * 호출자 ([LibraryScreen]) 가 이미 [LibraryItem.modifiedAt] 내림차순으로 정렬한 리스트를
 * 전달한다고 가정한다 (Planning P7). 본 함수 내부에서 재정렬하지 않는다 — 테스트는 정렬된
 * 리스트를 직접 주입하여 검증.
 *
 * @param items 표시할 라이브러리 항목 (호출자가 정렬 책임)
 * @param onOpenEditor 카드 / FAB 진입 콜백 — 인자: `LibraryItem.id` (FAB 의 경우 호출자가
 *   `createDocument()` 결과의 id 를 전달해야 함)
 * @param onCreateDocument FAB 클릭 콜백 — 호출자가 `createDocument()` + `onOpenEditor` 책임
 * @param thumbnailCache [LibraryItemCard] 에 전달
 * @param thumbnailGenerator [LibraryItemCard] 에 전달
 * @param documentRepository [LibraryItemCard] 에 전달
 * @param modifier Compose Modifier
 */
@Composable
internal fun LibraryScreenContent(
    items: List<LibraryItem>,
    onOpenEditor: (itemId: String) -> Unit,
    onCreateDocument: () -> Unit,
    thumbnailCache: ThumbnailCache,
    thumbnailGenerator: ThumbnailGenerator,
    documentRepository: DocumentRepository,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = { LibraryAppBar() },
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
            // 빈 상태 — 별도 액션 버튼 없음 (FAB 가 우측 하단 상시 표시, Planning §3.5 KISS)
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
                    key = { it.id }, // R1: stable key — 빠른 스크롤 시 carry-over
                ) { item ->
                    LibraryItemCard(
                        item = item,
                        thumbnailCache = thumbnailCache,
                        thumbnailGenerator = thumbnailGenerator,
                        documentRepository = documentRepository,
                        onClick = { onOpenEditor(item.id) },
                        // Stage 2: 임시 빈 람다 stub — Stage 3 에서 SAF launcher / Dialog 와 결선 (Planning §7.2)
                        onRename = {},
                        onExport = {},
                        onDelete = {},
                    )
                }
            }
        }
    }
}
