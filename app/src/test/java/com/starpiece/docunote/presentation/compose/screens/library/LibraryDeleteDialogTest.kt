package com.starpiece.docunote.presentation.compose.screens.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.presentation.compose.screens.library.dialogs.DeleteConfirmDialog
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.testing.compose.LibraryCardRobot
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * LIB-INT-DELETE-1 (Tier 2 Compose UI 통합) — Delete UI → Repository 인덱스 갱신 시나리오
 * (DOCUNOTE-141 Stage 4, Planning §3.2.3 / §3.8.4).
 *
 * # 진입점 (UDQ-3)
 *
 * Stage 2 [LibraryScreenTestSetup] 와 동일하게 [LibraryScreenContent] 를 직접 호출한다.
 * Delete 흐름은 [LibraryScreen] 의 `deleteTarget` 상태 관리 + [DeleteConfirmDialog] 결선이
 * 필요하므로, Stage 4 Rename 테스트와 동일한 구조의 wrapper Composable ([DeleteTestHost]) 을 사용한다.
 * wrapper 는 [LibraryScreen] L138~140, L300~324 의 Dialog 결선 코드와 1:1 대응한다.
 *
 * # Test Double 전략 (D5 — Tier 1/2 단위 패턴, Planning §3.3.4)
 *
 * - **Repository**: [InMemoryLibraryRepositoryFake] — `MutableStateFlow<List<LibraryItem>>` 보유,
 *   `delete(itemId)` 호출 시 항목 제거 + emit. 멱등성 정책 ([LocalLibraryRepository.delete])
 *   동일 — 이미 없으면 false 반환.
 * - **ThumbnailCache / ThumbnailGenerator / DocumentRepository**: `mockk(relaxed = true)`.
 *
 * # Cleanup (D7)
 *
 * 메서드 단위 격리. Compose rule 자동 + [BaseTest] 의 `clearAllMocks` + `stopKoin`.
 *
 * # 테스트 케이스 (Planning §3.8.4)
 *
 * | ID | 메서드 | 시나리오 |
 * |---|---|---|
 * | A | `LIB-INT-DELETE-1-A happy path removes card and updates repository` | 삭제 happy path: 다중 카드 중 1건 삭제 |
 * | B | `LIB-INT-DELETE-1-B cancel preserves item` | "취소" 클릭 → 항목 유지 |
 * | C | `LIB-INT-DELETE-1-C last item delete shows empty state` | 마지막 카드 삭제 → "문서가 없습니다" |
 * | D | `LIB-INT-DELETE-1-D dialog displays target display name` | 삭제 확인 다이얼로그가 대상 displayName 명시 |
 *
 * **Planning §3.8.4 와의 차이**:
 * - `delete_dialogDismiss_preservesItem` 은 시스템 백 누름 흐름이 Robolectric 환경에서 신뢰
 *   가능한 자동화가 어려워 (R3 — Compose dispose timing 비결정성), `dialog displays target
 *   display name` 으로 대체. 백 누름 검증은 Manual S-LIB-DELETE-1 보강 (Stage 10) 으로 이관.
 * - `delete_multipleItems_correctOneRemoved` 와 `delete_happyPath_removesCard` 는 동일 의미
 *   (다중 항목 중 1개 삭제 — A 케이스에 통합).
 *
 * @see LibraryScreenContent
 * @see DeleteConfirmDialog
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h800dp-land")
class LibraryDeleteDialogTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /**
     * 테스트용 [LibraryItem] 생성 헬퍼 (LibraryScreenTest L111~121 동일 패턴).
     */
    private fun makeItem(
        id: String,
        displayName: String,
        modifiedAt: Long = 100L,
    ): LibraryItem = LibraryItem(
        id = id,
        displayName = displayName,
        sourceUri = "/tmp/test/$id.dnote",
        createdAt = 0L,
        modifiedAt = modifiedAt,
    )

    /**
     * LIB-INT-DELETE-1-A: happy path — 다중 카드 중 1개 삭제 → 카드 사라짐 + Repository.delete
     * 호출 + 나머지 카드 유지.
     *
     * # 다중 카드 disambiguation
     *
     * 두 카드가 모두 표시된 상태에서 첫 카드 ⋮ 만 클릭하기 위해 "삭제 대상" 카드만 단일로 두고,
     * 두 번째 카드는 정렬된 위치에 표시한다. [LibraryCardRobot.clickCardMenu] 의 단일 카드 가정
     * (Stage 2 §2.2.2) 에 부합하도록 첫 카드 ⋮ → 메뉴 → "삭제" 흐름만 사용한다.
     *
     * Stage 4 의 Robot 한계로, 본 케이스는 두 카드가 displayName 으로 어느 한 쪽이 단일 매칭이
     * 되도록 두 카드의 ⋮ 노드를 모두 노출하되, 첫 ⋮ 노드 ([LibraryCardRobot.clickCardMenu] 가
     * `onAllNodesWithContentDescription("더보기")[0]` 사용) 를 클릭하여 정렬 첫 자리 카드를
     * 제거하는 시나리오로 구성한다 (Stage 6 의 다중 카드 정밀 disambiguation 은 본 Stage 비범위).
     */
    @Test
    fun `LIB-INT-DELETE-1-A happy path removes card and updates repository`() {
        val itemA = makeItem(id = "delete-a", displayName = "삭제 대상", modifiedAt = 200L)
        val itemB = makeItem(id = "keep-b", displayName = "유지 대상", modifiedAt = 100L)
        // modifiedAt 내림차순 정렬 (LibraryScreen 의 sortedItems 와 동일) — itemA 가 첫 자리
        val fakeRepo = InMemoryLibraryRepositoryFake(initial = listOf(itemA, itemB))

        composeTestRule.setContent {
            DocunoteTheme {
                TabletViewport {
                    DeleteTestHost(repository = fakeRepo)
                }
            }
        }

        LibraryCardRobot(composeTestRule)
            .assertCardVisible("삭제 대상")
            .assertCardVisible("유지 대상")

        // 첫 카드 ⋮ → "삭제" → DeleteConfirmDialog 표시 → "삭제" 확인
        LibraryCardRobot(composeTestRule)
            .clickCardMenu("삭제 대상")
            .clickDeleteMenuItem()

        // DeleteConfirmDialog 표시 검증 (title)
        composeTestRule.onNodeWithText("문서 삭제").assertIsDisplayed()

        // confirm "삭제" 클릭
        LibraryCardRobot(composeTestRule)
            .confirmDeleteDialog()

        // Repository 갱신 + UI 반영 대기
        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            fakeRepo.snapshot().size == 1
        }

        // Repository 측 확인
        assertThat(fakeRepo.deleteCalls).containsExactly("delete-a")
        assertThat(fakeRepo.snapshot().single().id).isEqualTo("keep-b")

        // UI 측 확인 — 유지 대상만 남음
        composeTestRule.onNodeWithText("유지 대상").assertIsDisplayed()
    }

    /**
     * LIB-INT-DELETE-1-B: "취소" 클릭 → Repository 미호출 + 항목 유지.
     */
    @Test
    fun `LIB-INT-DELETE-1-B cancel preserves item`() {
        val item = makeItem(id = "cancel-target", displayName = "취소 대상")
        val fakeRepo = InMemoryLibraryRepositoryFake(initial = listOf(item))

        composeTestRule.setContent {
            DocunoteTheme {
                TabletViewport {
                    DeleteTestHost(repository = fakeRepo)
                }
            }
        }

        LibraryCardRobot(composeTestRule)
            .clickCardMenu("취소 대상")
            .clickDeleteMenuItem()

        // Dialog 표시 후 "취소" 클릭
        composeTestRule.onNodeWithText("문서 삭제").assertIsDisplayed()

        LibraryCardRobot(composeTestRule)
            .cancelDialog()

        composeTestRule.waitForIdle()

        // Repository 미호출 + 항목 유지
        assertThat(fakeRepo.deleteCalls).isEmpty()
        assertThat(fakeRepo.snapshot()).containsExactly(item)

        LibraryCardRobot(composeTestRule)
            .assertCardVisible("취소 대상")
    }

    /**
     * LIB-INT-DELETE-1-C: 마지막 카드 삭제 → "문서가 없습니다" 빈 상태 UI 복귀.
     */
    @Test
    fun `LIB-INT-DELETE-1-C last item delete shows empty state`() {
        val item = makeItem(id = "last-target", displayName = "마지막 카드")
        val fakeRepo = InMemoryLibraryRepositoryFake(initial = listOf(item))

        composeTestRule.setContent {
            DocunoteTheme {
                TabletViewport {
                    DeleteTestHost(repository = fakeRepo)
                }
            }
        }

        LibraryCardRobot(composeTestRule)
            .assertCardVisible("마지막 카드")
            .clickCardMenu("마지막 카드")
            .clickDeleteMenuItem()
            .confirmDeleteDialog()

        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            fakeRepo.snapshot().isEmpty()
        }

        // EmptyState 노출 검증 (LibraryEmptyState 의 "문서가 없습니다")
        LibraryCardRobot(composeTestRule)
            .assertEmptyState()

        assertThat(fakeRepo.deleteCalls).containsExactly("last-target")
    }

    /**
     * LIB-INT-DELETE-1-D: DeleteConfirmDialog 가 대상 displayName 을 본문에 명시.
     *
     * # 검증 범위
     *
     * [DeleteConfirmDialog] L42~44 의 본문 텍스트 (`"\"$displayName\" 을(를) 삭제하시겠습니까?"`)
     * 가 LibraryScreen 통합 환경에서도 그대로 사용자에게 노출되는지 확인 (i18n / 잘못된 매핑
     * 회귀 가드).
     */
    @Test
    fun `LIB-INT-DELETE-1-D dialog displays target display name`() {
        val item = makeItem(id = "named-target", displayName = "이름표시 검증용")
        val fakeRepo = InMemoryLibraryRepositoryFake(initial = listOf(item))

        composeTestRule.setContent {
            DocunoteTheme {
                TabletViewport {
                    DeleteTestHost(repository = fakeRepo)
                }
            }
        }

        LibraryCardRobot(composeTestRule)
            .clickCardMenu("이름표시 검증용")
            .clickDeleteMenuItem()

        // Dialog 본문에 displayName 포함 (DeleteConfirmDialog L43)
        composeTestRule
            .onNodeWithText("\"이름표시 검증용\" 을(를) 삭제하시겠습니까?\n이 작업은 되돌릴 수 없습니다.")
            .assertIsDisplayed()
    }

    // ─────────── Test 전용 wrapper / fake ───────────

    /**
     * [LibraryScreen] 의 Dialog 결선 코드 (L138~140, L300~324) 를 정확히 재현하는 테스트 wrapper
     * Composable. wrapper 흐름이 production 과 어긋나면 검증 의미가 없으므로 본 wrapper 는
     * 다음 production 코드를 1:1 매핑한다:
     *
     * ```
     * var deleteTarget by remember { mutableStateOf<LibraryItem?>(null) }
     * ...
     * onDelete = { item -> deleteTarget = item }
     * ...
     * deleteTarget?.let { target ->
     *     DeleteConfirmDialog(
     *         displayName = target.displayName,
     *         onConfirm = {
     *             coroutineScope.launch {
     *                 try { libraryRepository.delete(target.id) } catch (...) {}
     *             }
     *             deleteTarget = null
     *         },
     *         onDismiss = { deleteTarget = null },
     *     )
     * }
     * ```
     */
    @Composable
    private fun DeleteTestHost(
        repository: InMemoryLibraryRepositoryFake,
    ) {
        val items by repository.observeAll().collectAsState(initial = emptyList())
        val coroutineScope = rememberCoroutineScope()
        var deleteTarget by remember { mutableStateOf<LibraryItem?>(null) }

        val thumbnailCache = remember {
            mockk<com.starpiece.docunote.data.library.thumbnail.ThumbnailCache>(relaxed = true)
                .also { every { it.get(any()) } returns null }
        }
        val thumbnailGenerator = remember {
            mockk<com.starpiece.docunote.domain.library.thumbnail.ThumbnailGenerator>(relaxed = true)
        }
        val documentRepository = remember {
            mockk<com.starpiece.docunote.domain.document.repository.DocumentRepository>(relaxed = true)
        }

        // LibraryScreen 의 sortedItems (modifiedAt 내림차순) 와 동일
        val sortedItems = items.sortedByDescending { it.modifiedAt }

        LibraryScreenContent(
            items = sortedItems,
            onOpenEditor = {},
            onCreateDocument = {},
            onImport = {},
            onRename = {},
            onExport = {},
            onPdfExport = {},
            onDelete = { item -> deleteTarget = item },
            thumbnailCache = thumbnailCache,
            thumbnailGenerator = thumbnailGenerator,
            documentRepository = documentRepository,
        )

        deleteTarget?.let { target ->
            DeleteConfirmDialog(
                displayName = target.displayName,
                onConfirm = {
                    coroutineScope.launch {
                        runCatching { repository.delete(target.id) }
                    }
                    deleteTarget = null
                },
                onDismiss = { deleteTarget = null },
            )
        }
    }

    /**
     * Robolectric Compose 환경에서 LazyVerticalGrid viewport 안정화용 800×1280 dp Box wrapper.
     */
    @Composable
    private fun TabletViewport(content: @Composable () -> Unit) {
        Box(modifier = Modifier.size(width = 1280.dp, height = 800.dp)) {
            content()
        }
    }

    /**
     * In-memory [LibraryItem] state 를 보유하는 fake Repository (Tier 2 fake StateFlow 패턴).
     *
     * # 책임
     *
     * - `delete(itemId)` 호출 시 항목 제거 + StateFlow emit
     * - 호출 이력 추적 (`deleteCalls`) — 검증용
     * - 멱등성 정책 ([LocalLibraryRepository.delete] L321~339) — 이미 없으면 false 반환
     */
    private class InMemoryLibraryRepositoryFake(initial: List<LibraryItem>) {
        private val _items = MutableStateFlow(initial.toList())
        private val mutex = Mutex()

        /** delete 호출 이력: itemId — Tier 2 검증용. */
        val deleteCalls: MutableList<String> = mutableListOf()

        fun observeAll(): StateFlow<List<LibraryItem>> = _items.asStateFlow()

        fun snapshot(): List<LibraryItem> = _items.value

        suspend fun delete(itemId: String): Boolean = mutex.withLock {
            deleteCalls.add(itemId)
            val existed = _items.value.any { it.id == itemId }
            _items.update { list -> list.filterNot { it.id == itemId } }
            existed
        }
    }
}
