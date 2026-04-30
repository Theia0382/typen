package com.starpiece.docunote.presentation.compose.screens.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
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
 * LIB-COMPOSE-SCROLL-PERF-1 (Tier 2 Compose UI 단순 동작 검증)
 * (DOCUNOTE-141 Stage 6, Planning §3.2.7 / §3.7 R1 / §3.8.7).
 *
 * # 진입점 (UDQ-3)
 *
 * Stage 4 [LibraryImportFlowTest] / Stage 5 [LibraryEmptyStateScenarioTest] 와 동일 패턴 —
 * [LibraryScreenContent] 를 직접 호출 ([LibraryScreen] 의 SAF launcher / Editor 진입은 검증 영역 외).
 *
 * # 본 Stage 의 위치 (D4, R1 완화)
 *
 * Planning **D4** 결정에 따라 본 Stage 는 **단순 동작 검증** 만 담당:
 *
 * - **검증 대상**: 대량 카드 (100 / 1000) 합성 + 스크롤 동작 시 충돌/예외 없음
 * - **비검증 대상**: 정량 성능 지표 (FPS / 프레임시간 / 메모리) — 별도 이슈 (Macrobenchmark)
 * - **R1 완화**: Robolectric LazyVerticalGrid 1000 카드 OOM 가능성 → (a) Lazy 가시 영역 합성 의존
 *   (b) `useUnmergedTree = true` 의 fetchSemanticsNodes 결과 size 상한 검증 (50)
 *   (c) 실 [LibraryScreenContent] 의 stable key (LibraryScreen.kt L402) 활용으로 carry-over 효율
 *
 * # Test Double 전략 (D5)
 *
 * - **Repository**: [InMemoryLibraryRepositoryFake] — Stage 4/5 패턴 ([MutableStateFlow]) 일관 재사용,
 *   본 Stage 의 책임에 맞게 `simulateAddItem` (단일 emit) + `simulateClear` (전체 비움) 메서드만 추가.
 * - **ThumbnailCache / ThumbnailGenerator / DocumentRepository**: `mockk(relaxed = true)`.
 *
 * # Cleanup (D7)
 *
 * 메서드 단위 격리 — Compose rule 자동 + [BaseTest] 의 `clearAllMocks` + `stopKoin`.
 *
 * # 테스트 케이스 (Planning §3.8.7 + 사용자 프롬프트 §A)
 *
 * | ID | 메서드 | 시나리오 | 검증 포인트 |
 * |---|---|---|---|
 * | A | `LIB-COMPOSE-SCROLL-PERF-1-A 100 items composes without crash` | items=List(100) | 합성 성공 + 첫 카드 노드 표시 + 가시 ⋮ 노드 size 상한 |
 * | B | `LIB-COMPOSE-SCROLL-PERF-1-B 1000 items composes without crash` | items=List(1000) | 합성 성공 + 첫 카드 노드 표시 + 가시 ⋮ 노드 size 상한 (R1 완화) |
 * | C | `LIB-COMPOSE-SCROLL-PERF-1-C 1000 items scroll to last index reaches end` | scrollToIndex(N-1) | 스크롤 후 마지막 카드 노드 표시 (예외 없음) |
 * | D | `LIB-COMPOSE-SCROLL-PERF-1-D large library card menu click shows menu` | 1000 카드 + ⋮ 클릭 | "이름 변경" 등 DropdownMenu 항목 표시 (대량 카드 환경 UI 상호작용 회귀) |
 * | E | `LIB-COMPOSE-SCROLL-PERF-1-E empty to thousand then back to empty restores empty state` | 0 → 1000 → 0 | 최종 EmptyState 노출 (state 누수 없이 빈 상태 복귀) |
 *
 * **Planning §3.8.7 와의 대응 / 변경**:
 * - A ← `scroll_100items_compositionPasses` (1:1)
 * - B ← `scroll_1000items_compositionPasses` (R1 완화 검증) + `scroll_500items_visibleNodesLimited` 의
 *   visibleNodes 상한 검증을 흡수 (`isAtMost(50)`). KISS — N=500 단계 폴백 케이스는 본 Stage 의 N=1000
 *   경량 단순 동작 검증으로 통합 (fetchSemanticsNodes size 상한 검증 자체는 보존).
 * - C / D / E ← 사용자 프롬프트의 추가 회귀 가드 (Planning §3.5 의 "스크롤 동작" 정책 + UI 상호작용 + state 라운드트립).
 *
 * **Note**: D4 / R1 에 따라 정량 성능 측정 (예: BenchmarkRule, frame timing) 은 본 Stage 비범위 →
 * 별도 이슈 (Macrobenchmark 인프라 도입 시).
 *
 * @see LibraryScreenContent
 * @see LibraryEmptyStateScenarioTest
 * @see LibraryImportFlowTest
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h800dp-land")
class LibraryScrollScenarioTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /**
     * 테스트용 [LibraryItem] 생성 헬퍼 ([LibraryScreenTest] L111~121 동일 패턴).
     *
     * # modifiedAt 사용
     *
     * production [LibraryScreen] L134~136 의 `items.sortedByDescending { it.modifiedAt }` 로 인해
     * 정렬 결과가 결정된다. 본 테스트는 modifiedAt 을 인덱스로 사용하여 카드 displayName "Doc N"
     * 의 표시 순서를 예측 가능하게 한다 (큰 modifiedAt → 상단).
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
     * 인덱스 i 에 대한 fake [LibraryItem] 생성 — `modifiedAt = i.toLong()` 으로 정렬 후
     * `Doc {N-1-i}` 가 상단에 오도록 (Stage 4/5 의 단일 카드 패턴과 의도적으로 동일 사상 유지).
     *
     * 단, 본 Stage 는 정렬 첫 자리 vs 마지막 자리 카드의 displayName 매칭을 사용하므로 modifiedAt
     * 의 정렬 의미를 이용한다 — `seedItems(N)` 호출자가 인덱스/displayName 매핑을 명시.
     */
    private fun seedItems(count: Int): List<LibraryItem> = List(count) { i ->
        makeItem(
            id = "id-$i",
            displayName = "Doc $i",
            modifiedAt = i.toLong(),
        )
    }

    /**
     * LIB-COMPOSE-SCROLL-PERF-1-A: 100 카드 합성 시 충돌/예외 없이 첫 카드 노드가 표시된다.
     *
     * # 검증 범위
     *
     * (a) [LibraryScreenContent] + [LazyVerticalGrid] 가 100 카드 입력에서 합성을 완료
     * (b) 정렬 첫 자리 카드 (`Doc 99` — 가장 큰 modifiedAt) 가 표시
     * (c) 가시 ⋮ ("더보기") 노드 size 가 viewport 영역 상한 (50) 이하 — Lazy 동작 회귀 가드
     */
    @Test
    fun `LIB-COMPOSE-SCROLL-PERF-1-A 100 items composes without crash`() {
        val fakeRepo = InMemoryLibraryRepositoryFake(initial = seedItems(100))

        composeTestRule.setContent {
            DocunoteTheme {
                TabletViewport {
                    ScrollTestHost(repository = fakeRepo)
                }
            }
        }

        composeTestRule.waitForIdle()

        // (b) 정렬 첫 자리 카드 표시 — production 의 sortedByDescending 결과 첫 번째
        composeTestRule
            .onNodeWithText("Doc 99")
            .assertIsDisplayed()

        // (c) Lazy 동작 회귀 — 가시 영역의 ⋮ 노드 size 상한 50 (R1 완화 검증)
        val visibleMoreNodes = composeTestRule
            .onAllNodesWithContentDescription("더보기", useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertThat(visibleMoreNodes.size).isAtMost(50)
        assertThat(visibleMoreNodes.size).isAtLeast(1)
    }

    /**
     * LIB-COMPOSE-SCROLL-PERF-1-B: 1000 카드 합성 시 충돌/예외 없이 첫 카드 노드가 표시된다 (R1 완화 검증).
     *
     * # 검증 범위
     *
     * Planning §3.7 R1 의 핵심 검증: Robolectric LazyVerticalGrid 가 1000 카드 입력에서도
     * (a) 합성 성공 (OOM 없음), (b) 정렬 첫 자리 카드 표시, (c) 가시 영역만 합성 (size <= 50).
     */
    @Test
    fun `LIB-COMPOSE-SCROLL-PERF-1-B 1000 items composes without crash`() {
        val fakeRepo = InMemoryLibraryRepositoryFake(initial = seedItems(1000))

        composeTestRule.setContent {
            DocunoteTheme {
                TabletViewport {
                    ScrollTestHost(repository = fakeRepo)
                }
            }
        }

        composeTestRule.waitForIdle()

        // 정렬 첫 자리 카드 표시 (Doc 999 — 가장 큰 modifiedAt)
        composeTestRule
            .onNodeWithText("Doc 999")
            .assertIsDisplayed()

        // R1 완화 — 1000 카드 입력에서도 가시 영역만 합성 (size 상한 50)
        val visibleMoreNodes = composeTestRule
            .onAllNodesWithContentDescription("더보기", useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertThat(visibleMoreNodes.size).isAtMost(50)
        assertThat(visibleMoreNodes.size).isAtLeast(1)
    }

    /**
     * LIB-COMPOSE-SCROLL-PERF-1-C: 1000 카드 + 스크롤 → 마지막 영역 카드 도달 (충돌 없음).
     *
     * # 검증 범위
     *
     * `performScrollToIndex(999)` 로 LazyVerticalGrid 스크롤 액션을 트리거하여
     * (a) 스크롤 동작에서 충돌 없음, (b) 인덱스 0 의 카드 (정렬 후 마지막 자리 = `Doc 0`) 가
     * 합성/표시되는지 검증 — Lazy 가시 영역 갱신의 회귀 가드.
     *
     * # 정렬 의미
     *
     * production 의 `sortedByDescending { it.modifiedAt }` (LibraryScreen.kt L134~136) 로 인해
     * `seedItems(1000)` (modifiedAt = i) 입력은 [`Doc 999`, `Doc 998`, ..., `Doc 0`] 순으로 정렬된다.
     * 따라서 마지막 인덱스 (999) 위치의 카드는 `Doc 0`.
     *
     * # `hasScrollAction` 매칭 안전성
     *
     * Compose semantic 트리에서 `ScrollBy` action 을 가진 노드는 LazyVerticalGrid 본체이며,
     * Scaffold / FAB / Card 등은 가지지 않는다 (FAB 는 ClickAction, Card 는 onClick semantic).
     * 본 setContent 트리에서 ScrollAction 노드는 단일이라 `onNode(hasScrollAction())` 로 안전 매칭.
     */
    @Test
    fun `LIB-COMPOSE-SCROLL-PERF-1-C 1000 items scroll to last index reaches end`() {
        val fakeRepo = InMemoryLibraryRepositoryFake(initial = seedItems(1000))

        composeTestRule.setContent {
            DocunoteTheme {
                TabletViewport {
                    ScrollTestHost(repository = fakeRepo)
                }
            }
        }

        composeTestRule.waitForIdle()

        // 스크롤 가능한 컨테이너 (LazyVerticalGrid) → 마지막 인덱스로 스크롤 (예외 없음 검증)
        composeTestRule
            .onNode(hasScrollAction())
            .performScrollToIndex(999)

        composeTestRule.waitForIdle()

        // 스크롤 후 마지막 자리 카드 (`Doc 0`) 노드 표시 — Lazy 가시 영역 갱신 회귀 가드
        composeTestRule
            .onNodeWithText("Doc 0")
            .assertIsDisplayed()
    }

    /**
     * LIB-COMPOSE-SCROLL-PERF-1-D: 1000 카드 합성 환경에서 가시 카드의 ⋮ 메뉴 클릭 →
     * DropdownMenu 정상 표시 (대량 카드 환경 UI 상호작용 회귀 가드).
     *
     * # 검증 범위
     *
     * 1000 카드 합성 환경에서도 가시 영역의 첫 카드 ⋮ ([androidx.compose.material.icons.filled
     * .MoreVert]) 클릭이 정상 동작하여 DropdownMenu 의 "이름 변경" 항목이 표시되는지 회귀 가드.
     * 단일 카드 환경 ([LibraryItemCardTest.LIC-6]) 과 달리 본 케이스는 다수 ⋮ 노드 중 첫 번째 노드
     * 클릭 시 정확한 카드의 메뉴가 열림을 보장한다.
     *
     * # 스크롤 + 메뉴 클릭 분리 사유
     *
     * Robolectric Compose 환경에서 LazyVerticalGrid `performScrollToIndex` 직후 `onAllNodes
     * .WithContentDescription("더보기")[0]` 의 첫 번째 노드는 viewport 경계 영역의 잔존 노드를
     * 가리킬 수 있다 (semantic recomposition 타이밍 한계). 본 Stage 의 단순 동작 검증 (D4) 정책에
     * 따라, "스크롤 동작 자체" 는 LIB-COMPOSE-SCROLL-PERF-1-C 가 단독 검증하고, "메뉴 상호작용" 은
     * 본 케이스가 1000 카드 합성 환경 (스크롤 없이 초기 viewport) 에서만 검증한다.
     */
    @Test
    fun `LIB-COMPOSE-SCROLL-PERF-1-D large library card menu click shows menu`() {
        val fakeRepo = InMemoryLibraryRepositoryFake(initial = seedItems(1000))

        composeTestRule.setContent {
            DocunoteTheme {
                TabletViewport {
                    ScrollTestHost(repository = fakeRepo)
                }
            }
        }

        composeTestRule.waitForIdle()

        // 초기 viewport 의 첫 카드 (Doc 999) 가 표시되어 있는지 사전 확인
        composeTestRule
            .onNodeWithText("Doc 999")
            .assertIsDisplayed()

        // 가시 영역의 첫 번째 ⋮ 노드 클릭 → DropdownMenu open
        val moreButtons = composeTestRule
            .onAllNodesWithContentDescription("더보기", useUnmergedTree = true)
        assertThat(moreButtons.fetchSemanticsNodes().size).isAtLeast(1)
        moreButtons[0].performClick()

        composeTestRule.waitForIdle()

        // DropdownMenu 의 "이름 변경" 항목 표시 — 1000 카드 환경 메뉴 결선 회귀 가드
        composeTestRule
            .onNodeWithText("이름 변경")
            .assertIsDisplayed()
    }

    /**
     * LIB-COMPOSE-SCROLL-PERF-1-E: empty → 1000 → empty 라운드트립 → 빈 상태로 정상 복귀.
     *
     * # 검증 범위
     *
     * (a) 초기 빈 상태 → EmptyState 표시
     * (b) `simulateAddItem` 1000 회 → 카드 합성 (정렬 첫 자리 노드 표시)
     * (c) `simulateClear()` → EmptyState 복귀 — state 누수 없이 분기 전환
     *
     * # 1000 회 emit 처리
     *
     * `simulateAddItem` 단순 호출 (mutex/launch 없이 단일 emit) — Compose 의 collectAsState 가
     * 자동 recomposition 처리. 본 케이스는 1000 회 emit 의 누적 효과만 검증 (각 단계 emit 의
     * 합성 동작 검증은 A/B 케이스가 담당).
     */
    @Test
    fun `LIB-COMPOSE-SCROLL-PERF-1-E empty to thousand then back to empty restores empty state`() {
        val fakeRepo = InMemoryLibraryRepositoryFake(initial = emptyList())

        composeTestRule.setContent {
            DocunoteTheme {
                TabletViewport {
                    ScrollTestHost(repository = fakeRepo)
                }
            }
        }

        // (a) 초기 빈 상태
        composeTestRule.waitForIdle()
        composeTestRule
            .onNodeWithText("문서가 없습니다")
            .assertIsDisplayed()

        // (b) 1000 카드 일괄 emit (단일 update — 1000 카드 list 한 번에 전달)
        fakeRepo.simulateBulkSet(seedItems(1000))

        composeTestRule.waitUntil(timeoutMillis = 30_000L) {
            fakeRepo.snapshot().size == 1000
        }
        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithText("Doc 999")
            .assertIsDisplayed()

        // (c) 전체 비움 → EmptyState 복귀
        fakeRepo.simulateClear()

        composeTestRule.waitUntil(timeoutMillis = 5_000L) {
            fakeRepo.snapshot().isEmpty()
        }
        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithText("문서가 없습니다")
            .assertIsDisplayed()

        // 카드 미존재 (semantics 트리에서 노드 자체 부재)
        composeTestRule
            .onNodeWithText("Doc 999")
            .assertDoesNotExistSafely()
    }

    /**
     * `assertDoesNotExist` 의 SemanticsNodeInteraction 확장 alias — 가독성 향상.
     *
     * Compose UI Test API 의 `assertDoesNotExist` 와 동일하나, 본 Stage 에서 호출 일관성을 위해
     * 명시적 별칭 사용.
     */
    private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertDoesNotExistSafely() {
        assertDoesNotExist()
    }

    // ─────────── Test 전용 wrapper / fake ───────────

    /**
     * [LibraryScreen] 의 LazyVerticalGrid 결선 패턴을 재현하는 테스트 wrapper Composable.
     *
     * Stage 4/5 의 wrapper Composable 와 동일 사상 — production 의 정렬 + 콜백 결선만 1:1 재현,
     * SAF launcher / Editor 진입 / Toast / Dialog 결선은 본 Stage 책임 외.
     */
    @Composable
    private fun ScrollTestHost(
        repository: InMemoryLibraryRepositoryFake,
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

        // production [LibraryScreen] L134~136 의 정렬 패턴 동일 적용
        val sortedItems = items.sortedByDescending { it.modifiedAt }

        LibraryScreenContent(
            items = sortedItems,
            onOpenEditor = {},
            onCreateDocument = {},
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
     * ([LibraryScreenTest.TabletViewport] / [LibraryEmptyStateScenarioTest.TabletViewport] 동일).
     */
    @Composable
    private fun TabletViewport(content: @Composable () -> Unit) {
        Box(modifier = Modifier.size(width = 1280.dp, height = 800.dp)) {
            content()
        }
    }

    /**
     * 대량 카드 시나리오 시뮬레이션을 지원하는 fake Repository (Tier 2 fake StateFlow 패턴).
     *
     * Stage 4 [LibraryImportFlowTest.InMemoryLibraryRepositoryFake] / Stage 5
     * [LibraryEmptyStateScenarioTest.InMemoryLibraryRepositoryFake] 와 동일 사상 — 본 Stage 의
     * 책임에 맞게 `simulateBulkSet` / `simulateClear` 메서드만 추가 (YAGNI). 공통화는 후속 평가.
     *
     * # 책임
     *
     * - `simulateBulkSet(items)` — 1000 카드 일괄 emit (단일 update — Compose recomposition 1회)
     * - `simulateClear()` — 전체 비움 (EmptyState 복귀 회귀 가드)
     */
    private class InMemoryLibraryRepositoryFake(initial: List<LibraryItem>) {
        private val _items = MutableStateFlow(initial.toList())

        fun observeAll(): StateFlow<List<LibraryItem>> = _items.asStateFlow()

        fun snapshot(): List<LibraryItem> = _items.value

        /**
         * 대량 카드 일괄 설정 — production 의 `repository.observeAll()` flow 가 단일 emit 을
         * 받아 Compose recomposition 1회로 처리되는 흐름을 모방.
         */
        fun simulateBulkSet(newItems: List<LibraryItem>) {
            _items.update { newItems.toList() }
        }

        /**
         * 전체 비움 — `LibraryRepository.deleteAll` 또는 사용자 일괄 삭제 시나리오 모방.
         */
        fun simulateClear() {
            _items.update { emptyList() }
        }
    }

    /**
     * (사용처: `onNode(hasScrollAction())`) — 본 클래스는 별도 헬퍼 없이 직접 [hasScrollAction]
     * 매처를 사용한다. SemanticsMatcher import 의 lint warning 회피용 alias 미사용.
     */
    @Suppress("unused")
    private fun scrollableMatcher(): SemanticsMatcher = hasScrollAction()
}
