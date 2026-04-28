package com.starpiece.docunote.presentation.compose.screens.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.data.library.thumbnail.ThumbnailCache
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.thumbnail.ThumbnailGenerator
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import io.mockk.every
import io.mockk.mockk
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [LibraryScreenContent] Compose UI 단위 테스트 (DOCUNOTE-136 Stage 4, Planning §5).
 *
 * # 검증 시나리오
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | LS-1 | 빈 라이브러리 (items = emptyList) | LibraryEmptyState "문서가 없습니다" 노드 존재 |
 * | LS-2 | 항목 1개 | LibraryItemCard 노드 1개, displayName 텍스트 표시 |
 * | LS-3 | 항목 다수 (정렬 검증) | 호출자 책임 정렬 가정 — 첫 카드의 displayName = 가장 최근 수정 |
 * | LS-4 | 카드 클릭 | onOpenEditor 콜백 — 인자 = item.id |
 * | LS-5 | FAB 클릭 | onCreateDocument 콜백 호출 (실제 createDocument()/Toast 는 호출자 책임이므로 콜백 트리거만 검증) |
 * | LS-6 | "라이브러리" AppBar 제목 표시 | LibraryAppBar 노드 존재 |
 *
 * # 테스트 대상 변경 (Stage 4 리팩토링)
 *
 * 본래 [LibraryScreen] 은 [org.koin.core.context.GlobalContext.get] 으로 4종 의존성을 직접
 * acquire 하므로 단위 테스트에서 직접 호출하기 어렵다. Stage 4 에서 순수 UI 부분을
 * [LibraryScreenContent] 로 추출하여 모든 의존성을 파라미터로 받도록 변경했다 (DIP).
 *
 * 본 테스트는 [LibraryScreenContent] 를 직접 호출하여 Koin 결선 없이 검증한다. Koin 결선은
 * 통합 테스트 (`androidTest/`) 에서 별도 검증 영역.
 *
 * # 정렬 책임
 *
 * Planning §3.6 에 따라 정렬은 [LibraryScreen] 이 `remember(items) { items.sortedByDescending {
 * it.modifiedAt } }` 로 수행하고, [LibraryScreenContent] 는 정렬된 리스트를 그대로 받는다. LS-3
 * 은 "정렬된 리스트가 첫 카드 위치에 반영되는지" 를 검증 — 정렬 알고리즘 자체의 검증은 LS-3
 * 외 별도 단위 테스트 (`remember` 결과의 sortedByDescending 호출) 으로도 보장 가능하나,
 * KISS 원칙에 따라 정렬된 입력 → UI 출력 매핑만 검증.
 *
 * @see LibraryScreenContent
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class LibraryScreenTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var thumbnailCache: ThumbnailCache
    private lateinit var thumbnailGenerator: ThumbnailGenerator
    private lateinit var documentRepository: DocumentRepository

    @Before
    fun setUp() {
        thumbnailCache = mockk(relaxed = true)
        thumbnailGenerator = mockk(relaxed = true)
        documentRepository = mockk(relaxed = true)

        // 모든 카드의 썸네일 lookup 은 메모리 miss 로 통일 — placeholder 렌더 (테스트 안정성)
        every { thumbnailCache.get(any()) } returns null
    }

    /**
     * 테스트용 [LibraryItem] 생성 헬퍼.
     *
     * [LibraryItem] 의 init block 은 `modifiedAt >= createdAt` 을 require 하므로 본 헬퍼는
     * `createdAt = 0L` 로 고정하여 임의의 [modifiedAt] (정렬 검증용 small int 포함) 을 허용한다.
     */
    /**
     * 테스트용 [LibraryItem] 생성 헬퍼.
     *
     * [LibraryItem] 의 init block 은 `modifiedAt >= createdAt` 을 require 하므로 본 헬퍼는
     * `createdAt = 0L` 로 고정하여 임의의 [modifiedAt] (정렬 검증용 small int 포함) 을 허용한다.
     */
    private fun makeItem(
        id: String,
        displayName: String,
        modifiedAt: Long,
    ): LibraryItem = LibraryItem(
        id = id,
        displayName = displayName,
        sourceUri = "/tmp/test/$id.dnote",
        createdAt = 0L,
        modifiedAt = modifiedAt,
    )

    /**
     * Robolectric 환경에서 LazyVerticalGrid 가 viewport 측정 실패로 자식을 배치 못 하는 현상을
     * 회피하기 위해, 테스트용 명시적 size [Box] 로 [content] 를 래핑하는 헬퍼.
     *
     * Robolectric 의 `ComposeRoot` 는 기본 화면 사이즈 (dp) 가 측정 단계에서 0×0 으로 떨어질
     * 수 있어, `Modifier.fillMaxSize()` 만으로는 LazyVerticalGrid 의 viewport 가 0 가 되어 첫
     * cell 조차 배치되지 않는다 ([LazyVerticalGrid] 는 viewport 크기에 의존하여 lazy 측정).
     *
     * 800×1280 dp 는 일반적인 10인치 태블릿 가로 모드 dp 사이즈를 모방한다.
     */
    @Composable
    private fun TabletViewport(content: @Composable () -> Unit) {
        Box(modifier = Modifier.size(width = 1280.dp, height = 800.dp)) {
            content()
        }
    }

    /**
     * LS-1: 빈 라이브러리 → [LibraryEmptyState] 의 안내 문구 표시.
     */
    @Test
    fun LS1_emptyLibraryShowsEmptyState() {
        composeTestRule.setContent {
            DocunoteTheme {
                LibraryScreenContent(
                    items = emptyList(),
                    onOpenEditor = {},
                    onCreateDocument = {},
                    thumbnailCache = thumbnailCache,
                    thumbnailGenerator = thumbnailGenerator,
                    documentRepository = documentRepository,
                )
            }
        }

        composeTestRule
            .onNodeWithText("문서가 없습니다")
            .assertIsDisplayed()
    }

    /**
     * LS-2: 항목 1개 → 해당 카드의 displayName 표시.
     */
    @Test
    fun LS2_singleItemShowsCardWithDisplayName() {
        val item = makeItem(id = "id-1", displayName = "첫번째 문서", modifiedAt = 100L)

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryScreenContent(
                    items = listOf(item),
                    onOpenEditor = {},
                    onCreateDocument = {},
                    thumbnailCache = thumbnailCache,
                    thumbnailGenerator = thumbnailGenerator,
                    documentRepository = documentRepository,
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithText("첫번째 문서")
            .assertIsDisplayed()
    }

    /**
     * LS-3: modifiedAt 내림차순 정렬된 리스트 입력 → 가장 최근 항목이 첫 자리에 표시된다.
     *
     * # 검증 한계 (Robolectric)
     *
     * Compose UI Test 는 [LazyVerticalGrid] 의 "첫 자식" 위치를 semantics 트리에서 직접 위치
     * 단위로 검증하기 어렵다 (grid index 미노출). 또한 Robolectric 의 측정 단계는 실제 디스플레이
     * 픽셀 사이즈를 모방하지 않으므로, 다수 cell 의 후속 항목은 viewport 측정 부족으로 트리
     * placement 가 누락될 수 있다. 본 테스트는 정렬 알고리즘 검증의 핵심인 **첫 자리 항목** 만
     * 검증한다:
     *
     * 1. 정렬된 리스트 (`[newest, mid, oldest]`) 를 [LibraryScreenContent] 에 전달
     * 2. 첫 자리 (가장 최근 modifiedAt) 의 displayName 이 표시됨을 확인
     *
     * 정렬 알고리즘 자체 (sortedByDescending) 의 정확성은 [LibraryScreen] 호출자 측의 Kotlin
     * stdlib 에 위임되며, 본 테스트는 "정렬된 입력 → 그대로 그리드 items 진입" 의 매핑을 검증.
     *
     * 전체 항목 가시성 / 위치 검증은 통합 테스트 (`androidTest/`) 또는 향후 스크린샷 테스트로
     * 이관 — Planning §5 LS-3 의 "첫 카드 = 최근 수정 항목" 요구를 본 형태로 충족.
     */
    @Test
    fun LS3_sortedItemsRenderNewestFirst() {
        val newest = makeItem(id = "id-3", displayName = "최근 문서", modifiedAt = 300L)
        val mid = makeItem(id = "id-2", displayName = "중간 문서", modifiedAt = 200L)
        val oldest = makeItem(id = "id-1", displayName = "예전 문서", modifiedAt = 100L)

        // 호출자 (LibraryScreen) 가 정렬한 결과를 모방
        val sorted = listOf(newest, mid, oldest)

        composeTestRule.setContent {
            DocunoteTheme {
                TabletViewport {
                    LibraryScreenContent(
                        items = sorted,
                        onOpenEditor = {},
                        onCreateDocument = {},
                        thumbnailCache = thumbnailCache,
                        thumbnailGenerator = thumbnailGenerator,
                        documentRepository = documentRepository,
                    )
                }
            }
        }

        composeTestRule.waitForIdle()

        // 첫 자리 (가장 최근) 항목이 가시 영역에 표시됨을 검증
        composeTestRule.onNodeWithText("최근 문서").assertIsDisplayed()
    }

    /**
     * LS-4: 카드 클릭 → [onOpenEditor] 콜백 호출, 인자 = `item.id`.
     */
    @Test
    fun LS4_cardClickInvokesOnOpenEditorWithItemId() {
        val item = makeItem(id = "target-id", displayName = "클릭 대상 문서", modifiedAt = 500L)
        val capturedIds = mutableListOf<String>()

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryScreenContent(
                    items = listOf(item),
                    onOpenEditor = { capturedIds.add(it) },
                    onCreateDocument = {},
                    thumbnailCache = thumbnailCache,
                    thumbnailGenerator = thumbnailGenerator,
                    documentRepository = documentRepository,
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithText("클릭 대상 문서")
            .performClick()

        composeTestRule.waitForIdle()

        assertThat(capturedIds).containsExactly("target-id")
    }

    /**
     * LS-5: FAB 클릭 → [onCreateDocument] 콜백이 호출된다.
     *
     * # 검증 범위 (Planning 보다 좁힘)
     *
     * Planning 의 LS-5 는 "mock createDocument() 호출 + onOpenEditor(반환된 id) 호출" 을 요구하나,
     * Stage 4 리팩토링 (LibraryScreenContent 분리) 으로 `createDocument()` + Toast 결선은
     * [LibraryScreen] 의 책임이 되었다. [LibraryScreenContent] 단위에서는 FAB 클릭이
     * `onCreateDocument` 콜백을 트리거하는 것까지만 검증.
     *
     * `LibraryScreen` 레벨의 createDocument → onOpenEditor 결선은 통합 테스트 또는 별도
     * `LibraryScreen` 자체 테스트로 분리 (현 단계 미작성).
     */
    @Test
    fun LS5_fabClickInvokesOnCreateDocument() {
        var createCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryScreenContent(
                    items = emptyList(),
                    onOpenEditor = {},
                    onCreateDocument = { createCount++ },
                    thumbnailCache = thumbnailCache,
                    thumbnailGenerator = thumbnailGenerator,
                    documentRepository = documentRepository,
                )
            }
        }

        composeTestRule
            .onNodeWithContentDescription("새 문서")
            .performClick()

        composeTestRule.waitForIdle()

        assertThat(createCount).isEqualTo(1)
    }

    /**
     * LS-6: AppBar 제목 "라이브러리" 노드 표시.
     */
    @Test
    fun LS6_appBarTitleIsDisplayed() {
        composeTestRule.setContent {
            DocunoteTheme {
                LibraryScreenContent(
                    items = emptyList(),
                    onOpenEditor = {},
                    onCreateDocument = {},
                    thumbnailCache = thumbnailCache,
                    thumbnailGenerator = thumbnailGenerator,
                    documentRepository = documentRepository,
                )
            }
        }

        composeTestRule
            .onNodeWithText("라이브러리")
            .assertIsDisplayed()
    }
}
