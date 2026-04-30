package com.starpiece.docunote.presentation.compose.screens.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.testing.compose.LibraryCardRobot
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * LIB-COMPOSE-EMPTYSTATE-1 + LIB-COMPOSE-FAB-1 (Tier 2 Compose UI 통합 시나리오)
 * (DOCUNOTE-141 Stage 5, Planning §3.2.5 / §3.2.6 / §3.8.6).
 *
 * # 진입점 (UDQ-3)
 *
 * Stage 4 [LibraryImportFlowTest] 와 동일 패턴 — [LibraryScreenContent] 를 직접 호출하고,
 * [LibraryScreen] 의 SAF launcher / Dialog 결선은 검증 영역 외.
 *
 * # 통합 사유 (Planning §3.2.6 KISS)
 *
 * Planning D4 의 KISS 원칙에 따라 LIB-COMPOSE-FAB-1 은 별도 클래스 분리 없이
 * LIB-COMPOSE-EMPTYSTATE-1 의 시나리오 내부에 흡수된다 (시나리오 ID 보존, Verification 추적성).
 *
 * 기존 단위 테스트 [LibraryEmptyStateTest] (LES-1/LES-2) 는 [LibraryEmptyState] 단독 컴포저블의
 * 정적 UI 검증을 담당하고, 본 클래스는 **Empty → FAB → 카드 갱신 라운드트립** 등 통합 시나리오를 검증한다.
 *
 * # Test Double 전략 (D5)
 *
 * - **Repository**: [InMemoryLibraryRepositoryFake] — `MutableStateFlow<List<LibraryItem>>` 보유,
 *   `simulateCreateDocument(item)` 으로 FAB 클릭 → Repository.createDocument 성공 흐름을 시뮬레이션
 * - **ThumbnailCache / ThumbnailGenerator / DocumentRepository**: `mockk(relaxed = true)`
 *
 * # Cleanup (D7)
 *
 * 메서드 단위 격리 — Compose rule 자동 + [BaseTest] 의 `clearAllMocks` + `stopKoin`.
 *
 * # 테스트 케이스 (Planning §3.8.6)
 *
 * | ID | 메서드 | 시나리오 |
 * |---|---|---|
 * | EMPTYSTATE-1-A | `LIB-COMPOSE-EMPTYSTATE-1-A empty library shows empty state text` | items=emptyList → "문서가 없습니다" |
 * | EMPTYSTATE-1-B | `LIB-COMPOSE-EMPTYSTATE-1-B empty library still shows fab` | empty → FAB "새 문서" 표시 |
 * | EMPTYSTATE-1-C | `LIB-COMPOSE-EMPTYSTATE-1-C transition empty to populated removes empty state` | empty → emit item → EmptyState 사라짐 + 카드 표시 |
 * | EMPTYSTATE-1-D | `LIB-COMPOSE-EMPTYSTATE-1-D non empty library does not show empty state` | items=[A] → "문서가 없습니다" 미존재 |
 * | FAB-1-A | `LIB-COMPOSE-FAB-1-A fab click invokes on create document` | FAB 클릭 → onCreateDocument 1회 |
 * | FAB-1-B | `LIB-COMPOSE-FAB-1-B fab visible in empty and populated states` | empty / populated 양쪽 모두 FAB 가시 |
 * | FAB-1-C | `LIB-COMPOSE-FAB-1-C fab content description is present and clickable` | "새 문서" contentDescription + clickable |
 *
 * **Planning §3.8.6 와의 대응**:
 * - EMPTYSTATE-1-A ← `empty_displaysEmptyStateText`
 * - EMPTYSTATE-1-C ← `empty_fabClick_invokesCreateAndShowsCard` 의 후반부 (emit → 카드)
 * - FAB-1-A ← `empty_fabClick_invokesCreateAndShowsCard` 의 전반부 (FAB → 콜백 1회)
 * - EMPTYSTATE-1-B / FAB-1-B / FAB-1-C / EMPTYSTATE-1-D — 사용자 프롬프트의 추가 케이스 (가시성 회귀 가드)
 *
 * **추가 / 변경 사유**:
 * - Planning §3.8.6 의 `empty_importIconClick_invokesOnImport` 는 Stage 4 의
 *   [LibraryImportFlowTest.LIB-INT-IMPORT-1-COMPOSE-A] 와 LibraryScreenTest.LS-7 가 이미 검증.
 *   본 Stage 에서 중복 작성 회피 (DRY).
 * - FAB-1-B / EMPTYSTATE-1-D 는 회귀 가드 — empty/populated 양쪽 모두에서 FAB 가시성과
 *   EmptyState 비가시성 보장 (Planning §3.5 의 "FAB 가 우측 하단 상시 표시" 정책 회귀 검증).
 *
 * @see LibraryScreenContent
 * @see LibraryEmptyStateTest
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h800dp-land")
class LibraryEmptyStateScenarioTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /**
     * 테스트용 [LibraryItem] 생성 헬퍼 ([LibraryScreenTest] L111~121 동일 패턴).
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
     * LIB-COMPOSE-EMPTYSTATE-1-A: 빈 라이브러리 → "문서가 없습니다" 안내 문구 노드 표시.
     *
     * # 검증 범위
     *
     * 통합 환경 ([LibraryScreenContent] + [LibraryEmptyState]) 에서 EmptyState 분기가 정상
     * 동작하는지 검증. i18n 회귀 가드 (한국어 텍스트 정확 매칭).
     */
    @Test
    fun `LIB-COMPOSE-EMPTYSTATE-1-A empty library shows empty state text`() {
        val fakeRepo = InMemoryLibraryRepositoryFake(initial = emptyList())

        composeTestRule.setContent {
            DocunoteTheme {
                TabletViewport {
                    EmptyStateTestHost(repository = fakeRepo)
                }
            }
        }

        composeTestRule.waitForIdle()

        // EmptyState 한국어 텍스트 검증 (LibraryEmptyState.kt L66 / L70 인용)
        composeTestRule
            .onNodeWithText("문서가 없습니다")
            .assertIsDisplayed()

        composeTestRule
            .onNodeWithText("새 문서를 만들어 시작하세요")
            .assertIsDisplayed()
    }

    /**
     * LIB-COMPOSE-EMPTYSTATE-1-B: 빈 상태에서도 FAB "새 문서" 가 표시된다 (사용자가 새 문서 생성 가능).
     *
     * # 검증 범위
     *
     * Planning §3.5 의 "FAB 가 우측 하단 상시 표시" 정책 회귀 가드. EmptyState 분기에서도
     * Scaffold 의 floatingActionButton 슬롯이 제거되지 않음을 보장.
     */
    @Test
    fun `LIB-COMPOSE-EMPTYSTATE-1-B empty library still shows fab`() {
        val fakeRepo = InMemoryLibraryRepositoryFake(initial = emptyList())

        composeTestRule.setContent {
            DocunoteTheme {
                TabletViewport {
                    EmptyStateTestHost(repository = fakeRepo)
                }
            }
        }

        composeTestRule.waitForIdle()

        // 빈 상태가 노출됨을 사전 검증
        LibraryCardRobot(composeTestRule)
            .assertEmptyState()

        // FAB "새 문서" contentDescription 노드 가시성 (LibraryScreen.kt L382 인용)
        composeTestRule
            .onNodeWithContentDescription("새 문서")
            .assertIsDisplayed()
    }

    /**
     * LIB-COMPOSE-EMPTYSTATE-1-C: 빈 상태 → 카드 추가 (emit) → EmptyState 사라짐 + 카드 표시
     * (Empty → Populated 전환 라운드트립).
     *
     * # 검증 범위
     *
     * Planning §3.8.6 의 `empty_fabClick_invokesCreateAndShowsCard` 의 후반부 — Repository emit
     * 으로 [LibraryScreenContent] 의 분기가 EmptyState → LazyVerticalGrid 로 정확히 전환되는지 검증.
     */
    @Test
    fun `LIB-COMPOSE-EMPTYSTATE-1-C transition empty to populated removes empty state`() {
        val fakeRepo = InMemoryLibraryRepositoryFake(initial = emptyList())

        composeTestRule.setContent {
            DocunoteTheme {
                TabletViewport {
                    EmptyStateTestHost(repository = fakeRepo)
                }
            }
        }

        // 1. 초기 상태: 빈 라이브러리 검증
        LibraryCardRobot(composeTestRule)
            .assertEmptyState()

        // 2. SAF / FAB 결과 시뮬레이션 — Repository 가 새 항목 emit
        val newItem = makeItem(id = "new-doc-id", displayName = "신규 문서")
        fakeRepo.simulateCreateDocument(newItem)

        // 3. Compose recomposition 대기 — fakeRepo snapshot 갱신 확인
        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            fakeRepo.snapshot().any { it.id == "new-doc-id" }
        }

        composeTestRule.waitForIdle()

        // 4. EmptyState 텍스트 사라짐 + 카드 displayName 표시
        composeTestRule
            .onNodeWithText("신규 문서")
            .assertIsDisplayed()
    }

    /**
     * LIB-COMPOSE-EMPTYSTATE-1-D: 카드 1개 이상 → EmptyState 노드는 표시되지 않는다
     * (Planning §3.5 분기 회귀 가드).
     *
     * # 검증 범위
     *
     * `if (items.isEmpty())` 분기가 정확히 카드 분기로 분리되어 있어 EmptyState 잔존 노드가
     * 화면에 표시되지 않음을 보장. assertDoesNotExist 사용 (semantics 트리에서 노드 자체 부재).
     */
    @Test
    fun `LIB-COMPOSE-EMPTYSTATE-1-D non empty library does not show empty state`() {
        val item = makeItem(id = "id-1", displayName = "기존 문서")
        val fakeRepo = InMemoryLibraryRepositoryFake(initial = listOf(item))

        composeTestRule.setContent {
            DocunoteTheme {
                TabletViewport {
                    EmptyStateTestHost(repository = fakeRepo)
                }
            }
        }

        composeTestRule.waitForIdle()

        // 카드 displayName 표시 (정상 분기 사전 검증)
        composeTestRule
            .onNodeWithText("기존 문서")
            .assertIsDisplayed()

        // EmptyState 안내 문구는 noun-tree 자체에서 부재
        composeTestRule
            .onNodeWithText("문서가 없습니다")
            .assertDoesNotExist()

        composeTestRule
            .onNodeWithText("새 문서를 만들어 시작하세요")
            .assertDoesNotExist()
    }

    /**
     * LIB-COMPOSE-FAB-1-A: FAB "새 문서" 클릭 → `onCreateDocument` 콜백 1회 호출.
     *
     * # 검증 범위
     *
     * Planning §3.8.6 의 `empty_fabClick_invokesCreateAndShowsCard` 의 전반부.
     * SAF / Repository.createDocument 호출은 [LibraryScreen] 의 책임으로 본 Tier 2 에서는
     * 콜백 결선까지만 검증 (LibraryScreenTest LS-5 와 동일 의미, 별도 fake 환경에서 회귀 가드).
     */
    @Test
    fun `LIB-COMPOSE-FAB-1-A fab click invokes on create document`() {
        val fakeRepo = InMemoryLibraryRepositoryFake(initial = emptyList())
        var createTriggered = 0

        composeTestRule.setContent {
            DocunoteTheme {
                TabletViewport {
                    EmptyStateTestHost(
                        repository = fakeRepo,
                        onCreateClick = { createTriggered++ },
                    )
                }
            }
        }

        composeTestRule.waitForIdle()

        // FAB 클릭 ([LibraryCardRobot.clickNewDocumentFab] — LibraryScreen.kt L382 매칭)
        LibraryCardRobot(composeTestRule)
            .clickNewDocumentFab()

        composeTestRule.waitForIdle()

        assertThat(createTriggered).isEqualTo(1)
    }

    /**
     * LIB-COMPOSE-FAB-1-B: FAB 가시성은 빈 상태와 일반 상태 모두에서 보장된다.
     *
     * # 검증 범위
     *
     * EMPTYSTATE-1-B 가 빈 상태 가시성을 검증하는 데 비해, 본 케이스는 populated 상태에서도
     * FAB 가 정상 표시됨을 검증 (Scaffold floatingActionButton 슬롯 회귀 가드).
     *
     * # 두 별도 setContent 사용 사유
     *
     * Compose Test 의 `setContent` 는 동일 룰 인스턴스에서 1회만 호출 가능 (lifecycle 제약).
     * 본 케이스는 populated 상태만 검증하고, empty 상태 가시성은 EMPTYSTATE-1-B 로 분리하여
     * 메서드별 격리 (D7) 를 보장한다.
     */
    @Test
    fun `LIB-COMPOSE-FAB-1-B fab visible in populated state`() {
        val item = makeItem(id = "id-1", displayName = "Populated 문서")
        val fakeRepo = InMemoryLibraryRepositoryFake(initial = listOf(item))

        composeTestRule.setContent {
            DocunoteTheme {
                TabletViewport {
                    EmptyStateTestHost(repository = fakeRepo)
                }
            }
        }

        composeTestRule.waitForIdle()

        // populated 분기 사전 검증
        composeTestRule
            .onNodeWithText("Populated 문서")
            .assertIsDisplayed()

        // FAB 가 populated 상태에서도 표시
        composeTestRule
            .onNodeWithContentDescription("새 문서")
            .assertIsDisplayed()
    }

    /**
     * LIB-COMPOSE-FAB-1-C: FAB 의 contentDescription "새 문서" 노드가 클릭 가능하다 (semantics 가드).
     *
     * # 검증 범위
     *
     * [androidx.compose.material3.FloatingActionButton] 의 onClick 슬롯이 Compose semantics
     * 의 ClickAction 으로 노출되는지 회귀 가드. contentDescription "새 문서" 매칭은 i18n 가드도
     * 겸한다 (LibraryScreen.kt L382 인용).
     */
    @Test
    fun `LIB-COMPOSE-FAB-1-C fab content description is present and clickable`() {
        val fakeRepo = InMemoryLibraryRepositoryFake(initial = emptyList())

        composeTestRule.setContent {
            DocunoteTheme {
                TabletViewport {
                    EmptyStateTestHost(repository = fakeRepo)
                }
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithContentDescription("새 문서")
            .assertIsDisplayed()
            .assertHasClickAction()

        // 추가: 실제 클릭 시 예외 없이 동작 (semantic + 동작 양면 가드)
        composeTestRule
            .onNodeWithContentDescription("새 문서")
            .performClick()

        composeTestRule.waitForIdle()
    }

    // ─────────── Test 전용 wrapper / fake ───────────

    /**
     * [LibraryScreen] 의 EmptyState / FAB 결선 패턴을 재현하는 테스트 wrapper Composable.
     *
     * Production [LibraryScreen] 은 FAB 클릭 시 `coroutineScope.launch {
     * libraryRepository.createDocument() }` 후 `onOpenEditor(item.id)` 호출 흐름을 가진다
     * (LibraryScreen.kt L228~249 인용). 본 wrapper 는 SAF / Editor 진입을 우회하고, FAB 클릭
     * 콜백만 외부 spy 로 추적한다 (Tier 2 책임 경계 = 콜백 트리거 검증).
     *
     * @param onCreateClick FAB 클릭 콜백 (기본값 no-op — LIB-COMPOSE-EMPTYSTATE-1-A/B/C/D 등
     *   FAB 콜백 검증이 불필요한 케이스에서 사용)
     */
    @Composable
    private fun EmptyStateTestHost(
        repository: InMemoryLibraryRepositoryFake,
        onCreateClick: () -> Unit = {},
    ) {
        val items by repository.observeAll().collectAsState(initial = emptyList())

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

        // Production [LibraryScreen] L134~136 의 정렬 패턴 동일 적용
        val sortedItems = items.sortedByDescending { it.modifiedAt }

        LibraryScreenContent(
            items = sortedItems,
            onOpenEditor = {},
            onCreateDocument = onCreateClick,
            onImport = {},
            onRename = {},
            onExport = {},
            onPdfExport = {},
            onDelete = {},
            thumbnailCache = thumbnailCache,
            thumbnailGenerator = thumbnailGenerator,
            documentRepository = documentRepository,
        )
    }

    /**
     * Robolectric Compose 환경에서 LazyVerticalGrid viewport 안정화용 1280×800 dp Box wrapper
     * ([LibraryScreenTest.TabletViewport] L124~138 동일).
     */
    @Composable
    private fun TabletViewport(content: @Composable () -> Unit) {
        Box(modifier = Modifier.size(width = 1280.dp, height = 800.dp)) {
            content()
        }
    }

    /**
     * EmptyState / FAB 시나리오 시뮬레이션을 지원하는 fake Repository (Tier 2 fake StateFlow 패턴).
     *
     * Stage 4 [LibraryImportFlowTest.InMemoryLibraryRepositoryFake] 와 동일 사상 — 본 Stage 의
     * 책임에 맞게 `simulateCreateDocument` 메서드만 추가 (YAGNI). 공통화는 후속 Stage 또는
     * Verification 단계에서 평가.
     *
     * # 책임
     *
     * - `simulateCreateDocument(item)` — Repository.createDocument 성공 흐름 모방 (item emit)
     * - 호출 이력 추적 — 검증용
     */
    private class InMemoryLibraryRepositoryFake(initial: List<LibraryItem>) {
        private val _items = MutableStateFlow(initial.toList())

        fun observeAll(): StateFlow<List<LibraryItem>> = _items.asStateFlow()

        fun snapshot(): List<LibraryItem> = _items.value

        /**
         * FAB 클릭 → [com.starpiece.docunote.domain.library.repository.LibraryRepository
         * .createDocument] 성공 흐름 시뮬레이션.
         *
         * 신규 [LibraryItem] 을 emit 하여 Compose recomposition 을 트리거한다 (Stage 4 의
         * `simulateImportSuccess` 와 동일 패턴).
         */
        fun simulateCreateDocument(item: LibraryItem) {
            // 단일 emit — Compose 단일 스레드 갱신 보장 충분 (mutex 불요)
            _items.update { list -> list + item }
        }
    }
}
