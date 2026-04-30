package com.starpiece.docunote.presentation.compose.screens.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.presentation.compose.screens.library.dialogs.RenameDialog
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.testing.compose.LibraryCardRobot
import com.starpiece.docunote.testing.compose.LibraryScreenCallbacks
import com.starpiece.docunote.testing.compose.LibraryScreenTestSetup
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
 * LIB-INT-RENAME-1 (Tier 2 Compose UI 통합) — Rename UI → Repository 통합 시나리오
 * (DOCUNOTE-141 Stage 4, Planning §3.2.2 / §3.8.3).
 *
 * # 진입점 (UDQ-3)
 *
 * Stage 2 [LibraryScreenTestSetup] 와 동일하게 [LibraryScreenContent] 를 직접 호출한다.
 * 단, Stage 4 의 Rename 흐름은 [LibraryScreen] 의 `renameTarget` 상태 관리 + [RenameDialog]
 * 결선이 필요하다 — [LibraryScreenContent] 자체는 Dialog 를 노출하지 않으므로 본 테스트는
 * **LibraryScreen 의 Dialog 결선 패턴을 재현하는 테스트 전용 wrapper Composable** ([RenameTestHost])
 * 을 사용한다. wrapper 가 LibraryScreen 코드를 정확히 재현하지 못하면 검증 의미가 없으므로,
 * wrapper 내부 로직은 [LibraryScreen] L138~140, L274~298 의 Dialog 결선 코드와 1:1 대응한다.
 *
 * # Test Double 전략 (D5 — Tier 1/2 단위 패턴, Planning §3.3.4)
 *
 * - **Repository**: [InMemoryLibraryRepositoryFake] — `MutableStateFlow<List<LibraryItem>>` 보유,
 *   `rename(itemId, newName)` 호출 시 항목 displayName 갱신 + emit. 실 [LocalLibraryRepository] 와
 *   동일한 mutex 직렬화 의미를 보존한다.
 * - **ThumbnailCache / ThumbnailGenerator / DocumentRepository**: `mockk(relaxed = true)`
 *   (LibraryScreenTest 패턴 동일).
 *
 * # Cleanup (D7)
 *
 * 메서드 단위 격리. Compose rule 자동 + [BaseTest] 의 `clearAllMocks` + `stopKoin`.
 * fake Repository 는 테스트 인스턴스가 매번 신규 생성되므로 별도 cleanup 불필요.
 *
 * # 테스트 케이스 (Planning §3.8.3 — UDQ-1: Tier 2 only)
 *
 * | ID | 메서드 | 시나리오 |
 * |---|---|---|
 * | A | `LIB-INT-RENAME-1-A happy path updates card display name` | 정상 rename 흐름 + Repository 갱신 + UI 즉시 반영 |
 * | B | `LIB-INT-RENAME-1-B blank input disables confirm button` | RenameDialog 정책 — blank → confirm 비활성 |
 * | C | `LIB-INT-RENAME-1-C cancel preserves original name` | "취소" → 원본 displayName 유지 |
 * | D | `LIB-INT-RENAME-1-D unchanged input disables confirm button` | RenameDialog 정책 — 동일 이름 → confirm 비활성 |
 * | E | `LIB-INT-RENAME-1-E long name passes through trim only no length cap` | 256자 입력 — RenameDialog/Repository 모두 길이 제한 없음 정책 검증 |
 *
 * **Planning §3.8.3 와의 차이**:
 * - `rename_lengthOver_disablesConfirm` → 케이스 E 로 명세 수정 — 실 코드 ([RenameDialog]
 *   L46~91, [LocalLibraryRepository.rename] L241~274) 가 길이 제한을 두지 않으므로 YAGNI 원칙
 *   따라 길이 cap 부재를 명시적으로 검증한다 (회귀 가드).
 *
 * @see LibraryScreenContent
 * @see RenameDialog
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h800dp-land")
class LibraryRenameDialogTest : BaseTest() {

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
     * LIB-INT-RENAME-1-A: 정상 rename 흐름 — 카드 ⋮ → "이름 변경" → "변경됨" 입력 → "확인"
     * → Repository.rename 호출 + StateFlow emit + 카드 displayName 갱신.
     */
    @Test
    fun `LIB-INT-RENAME-1-A happy path updates card display name`() {
        val original = makeItem(id = "rename-a", displayName = "원본 이름")
        val fakeRepo = InMemoryLibraryRepositoryFake(initial = listOf(original))

        composeTestRule.setContent {
            DocunoteTheme {
                TabletViewport {
                    RenameTestHost(repository = fakeRepo)
                }
            }
        }

        LibraryCardRobot(composeTestRule)
            .assertCardVisible("원본 이름")
            .clickCardMenu("원본 이름")
            .clickRenameMenuItem()

        // RenameDialog 표시 검증
        composeTestRule.onNodeWithText("이름 변경").assertIsDisplayed()

        // 텍스트 입력 + 확인
        LibraryCardRobot(composeTestRule)
            .enterRenameText("변경된 이름")
            .confirmRenameDialog()

        // Repository 갱신 + UI 반영 대기 (coroutineScope.launch 비동기 흐름)
        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            fakeRepo.snapshot().firstOrNull { it.id == "rename-a" }?.displayName == "변경된 이름"
        }

        // Repository 측 확인
        assertThat(fakeRepo.renameCalls).containsExactly("rename-a" to "변경된 이름")
        assertThat(fakeRepo.snapshot().single().displayName).isEqualTo("변경된 이름")

        // UI 측 확인 — 갱신된 displayName 카드 표시 + 원본 미존재
        LibraryCardRobot(composeTestRule)
            .assertCardVisible("변경된 이름")

        // 원본 displayName 카드는 트리에서 제거되어야 함 (StateFlow emit 후 LazyVerticalGrid 갱신)
        composeTestRule.onNodeWithText("원본 이름").assertIsNotDisplayed()
    }

    /**
     * LIB-INT-RENAME-1-B: RenameDialog 의 정책 — 빈 문자열 입력 시 "확인" 버튼 비활성.
     *
     * # 검증 범위
     *
     * [RenameDialog] L55, L70~74 의 `isBlank` 분기 (supportingText 표시 + confirm enabled=false)
     * 가 LibraryScreen 통합 환경에서도 그대로 적용되는지 확인.
     */
    @Test
    fun `LIB-INT-RENAME-1-B blank input disables confirm button`() {
        val original = makeItem(id = "rename-b", displayName = "원본 이름")
        val fakeRepo = InMemoryLibraryRepositoryFake(initial = listOf(original))

        composeTestRule.setContent {
            DocunoteTheme {
                TabletViewport {
                    RenameTestHost(repository = fakeRepo)
                }
            }
        }

        LibraryCardRobot(composeTestRule)
            .clickCardMenu("원본 이름")
            .clickRenameMenuItem()
            .enterRenameText("") // 빈 문자열 = clear 후 입력 없음

        // supportingText 노출 + 확인 비활성
        composeTestRule.onNodeWithText("이름을 입력해 주세요").assertIsDisplayed()
        composeTestRule.onNodeWithText("확인").assertIsNotEnabled()

        // Repository 호출 0건
        assertThat(fakeRepo.renameCalls).isEmpty()
    }

    /**
     * LIB-INT-RENAME-1-C: "취소" 클릭 → Repository 미호출 + 원본 displayName 유지.
     */
    @Test
    fun `LIB-INT-RENAME-1-C cancel preserves original name`() {
        val original = makeItem(id = "rename-c", displayName = "원본 이름")
        val fakeRepo = InMemoryLibraryRepositoryFake(initial = listOf(original))

        composeTestRule.setContent {
            DocunoteTheme {
                TabletViewport {
                    RenameTestHost(repository = fakeRepo)
                }
            }
        }

        LibraryCardRobot(composeTestRule)
            .clickCardMenu("원본 이름")
            .clickRenameMenuItem()
            .enterRenameText("변경하려다 취소") // 입력은 했지만
            .cancelDialog() // 취소

        composeTestRule.waitForIdle()

        // 카드 displayName 변동 없음 + Repository 미호출
        assertThat(fakeRepo.renameCalls).isEmpty()
        assertThat(fakeRepo.snapshot().single().displayName).isEqualTo("원본 이름")

        LibraryCardRobot(composeTestRule)
            .assertCardVisible("원본 이름")
    }

    /**
     * LIB-INT-RENAME-1-D: RenameDialog 의 정책 — 동일 이름 입력 시 "확인" 비활성.
     *
     * # 검증 범위
     *
     * [RenameDialog] L56~57 의 `isUnchanged` 분기 (변경 사항 없음 UX 회피).
     */
    @Test
    fun `LIB-INT-RENAME-1-D unchanged input disables confirm button`() {
        val original = makeItem(id = "rename-d", displayName = "원본 이름")
        val fakeRepo = InMemoryLibraryRepositoryFake(initial = listOf(original))

        composeTestRule.setContent {
            DocunoteTheme {
                TabletViewport {
                    RenameTestHost(repository = fakeRepo)
                }
            }
        }

        LibraryCardRobot(composeTestRule)
            .clickCardMenu("원본 이름")
            .clickRenameMenuItem()

        // 초기 상태: TextField value = "원본 이름" (initialName 그대로) → 확인 비활성
        composeTestRule.onNodeWithText("확인").assertIsNotEnabled()

        // Repository 호출 0건
        assertThat(fakeRepo.renameCalls).isEmpty()
    }

    /**
     * LIB-INT-RENAME-1-E: 매우 긴 이름 입력 — RenameDialog/Repository 모두 길이 제한 없음 정책 검증.
     *
     * # 정책 (현 구현)
     *
     * [RenameDialog] (L46~91): 길이 cap 없음. blank/unchanged 만 차단.
     * [LocalLibraryRepository.rename] (L241~274): `require(newName.isNotBlank())` 만 강제.
     *
     * # YAGNI
     *
     * Planning §3.8.3 의 `rename_lengthOver_disablesConfirm` 은 가설 정책이었으나 실 코드가
     * 길이 제한을 두지 않으므로 본 케이스는 256자 입력이 정상 통과함을 검증하여 회귀 가드를
     * 제공한다 (향후 길이 정책 도입 시 본 테스트가 빨갛게 떨어져 결정 의식적 변경 가능).
     */
    @Test
    fun `LIB-INT-RENAME-1-E long name passes through trim only no length cap`() {
        val original = makeItem(id = "rename-e", displayName = "원본 이름")
        val fakeRepo = InMemoryLibraryRepositoryFake(initial = listOf(original))

        composeTestRule.setContent {
            DocunoteTheme {
                TabletViewport {
                    RenameTestHost(repository = fakeRepo)
                }
            }
        }

        // 256자 입력
        val longName = "긴".repeat(256)

        LibraryCardRobot(composeTestRule)
            .clickCardMenu("원본 이름")
            .clickRenameMenuItem()
            .enterRenameText(longName)
            .confirmRenameDialog()

        // Repository 갱신 대기
        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            fakeRepo.snapshot().single().displayName == longName
        }

        assertThat(fakeRepo.renameCalls).containsExactly("rename-e" to longName)
    }

    // ─────────── Test 전용 wrapper / fake ───────────

    /**
     * [LibraryScreen] 의 Dialog 결선 코드 (L138~140, L274~298) 를 정확히 재현하는 테스트 wrapper
     * Composable. wrapper 의 흐름이 production 과 어긋나면 검증 의미가 없으므로,
     * 본 wrapper 는 다음 production 코드를 1:1 매핑한다:
     *
     * ```
     * var renameTarget by remember { mutableStateOf<LibraryItem?>(null) }
     * ...
     * onRename = { item -> renameTarget = item }
     * ...
     * renameTarget?.let { target ->
     *     RenameDialog(
     *         initialName = target.displayName,
     *         onConfirm = { newName ->
     *             coroutineScope.launch {
     *                 try { libraryRepository.rename(target.id, newName) } catch (...) {}
     *             }
     *             renameTarget = null
     *         },
     *         onDismiss = { renameTarget = null },
     *     )
     * }
     * ```
     *
     * Toast 결선은 본 Tier 2 영역 외 (Robolectric Toast 검증 한계 — Tier 3/Manual).
     */
    @Composable
    private fun RenameTestHost(
        repository: InMemoryLibraryRepositoryFake,
    ) {
        val items by repository.observeAll().collectAsState(initial = emptyList())
        val coroutineScope = rememberCoroutineScope()
        var renameTarget by remember { mutableStateOf<LibraryItem?>(null) }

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

        LibraryScreenContent(
            items = items,
            onOpenEditor = {},
            onCreateDocument = {},
            onImport = {},
            onRename = { item -> renameTarget = item },
            onExport = {},
            onPdfExport = {},
            onDelete = {},
            thumbnailCache = thumbnailCache,
            thumbnailGenerator = thumbnailGenerator,
            documentRepository = documentRepository,
        )

        renameTarget?.let { target ->
            RenameDialog(
                initialName = target.displayName,
                onConfirm = { newName ->
                    coroutineScope.launch {
                        runCatching { repository.rename(target.id, newName) }
                    }
                    renameTarget = null
                },
                onDismiss = { renameTarget = null },
            )
        }

        // R3 완화: launchedEffect 로 첫 composition 직후 idle 보장 (LIB-INT-RENAME-1-A 의
        // waitUntil 가 첫 emit 을 놓치지 않도록 함). 부수 효과 없음 — observe Flow 활성화 trigger.
        LaunchedEffect(Unit) { /* compose flow subscription warmup */ }
    }

    /**
     * Robolectric Compose 환경에서 [androidx.compose.foundation.lazy.grid.LazyVerticalGrid] 의
     * viewport 측정 안정화를 위한 800×1280 dp Box wrapper (LibraryScreenTest L124~138 동일).
     */
    @Composable
    private fun TabletViewport(content: @Composable () -> Unit) {
        Box(modifier = Modifier.size(width = 1280.dp, height = 800.dp)) {
            content()
        }
    }

    /**
     * In-memory [LibraryItem] state 를 보유하는 fake Repository (Planning §3.3.4 — Tier 2 fake StateFlow 패턴).
     *
     * # 책임
     *
     * - `rename(itemId, newName)` 호출 시 displayName 갱신 + StateFlow emit
     * - 호출 이력 (`renameCalls`) 추적 — 검증용
     * - mutex 직렬화로 LocalLibraryRepository 의 동시성 정책 의미 보존
     *
     * # 비범위 (YAGNI)
     *
     * - delete / import / export / observeAll 외 메서드 미구현 — 본 테스트 영역에서 호출되지 않음
     * - [LibraryRepository] 인터페이스 전체 구현 X — Stage 4 Rename 시나리오만 지원
     */
    private class InMemoryLibraryRepositoryFake(initial: List<LibraryItem>) {
        private val _items = MutableStateFlow(initial.toList())
        private val mutex = Mutex()

        /** rename 호출 이력: (itemId, newName) — Tier 2 검증용. */
        val renameCalls: MutableList<Pair<String, String>> = mutableListOf()

        fun observeAll(): StateFlow<List<LibraryItem>> = _items.asStateFlow()

        fun snapshot(): List<LibraryItem> = _items.value

        suspend fun rename(itemId: String, newName: String): Boolean = mutex.withLock {
            require(newName.isNotBlank()) { "newName must not be blank" }
            renameCalls.add(itemId to newName)
            val item = _items.value.firstOrNull { it.id == itemId } ?: return@withLock false
            val now = System.currentTimeMillis()
            val updated = item.copy(
                displayName = newName,
                modifiedAt = maxOf(now, item.modifiedAt + 1),
            )
            _items.update { list -> list.map { if (it.id == itemId) updated else it } }
            true
        }
    }
}
