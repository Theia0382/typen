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
 * [LibraryScreenContent] Compose UI 단위 테스트
 * (DOCUNOTE-136 Stage 4 + DOCUNOTE-137 Stage 3 확장, Planning §6.3.2).
 *
 * # 검증 시나리오
 *
 * ## DOCUNOTE-136 기존 시나리오 (LS-1~6)
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | LS-1 | 빈 라이브러리 (items = emptyList) | LibraryEmptyState "문서가 없습니다" 노드 존재 |
 * | LS-2 | 항목 1개 | LibraryItemCard 노드 1개, displayName 텍스트 표시 |
 * | LS-3 | 항목 다수 (정렬 검증) | 호출자 책임 정렬 가정 — 첫 카드 displayName = 가장 최근 수정 |
 * | LS-4 | 카드 클릭 | onOpenEditor 콜백 — 인자 = item.id |
 * | LS-5 | FAB 클릭 | onCreateDocument 콜백 호출 |
 * | LS-6 | "라이브러리" AppBar 제목 표시 | LibraryAppBar 노드 존재 |
 *
 * ## DOCUNOTE-137 Stage 3 신규 시나리오 (LS-7~10)
 *
 * Planning §6.3.2 의 LS-4~7 매핑:
 *
 * | ID | Planning ID | 시나리오 | 검증 |
 * |---|---|---|---|
 * | **LS-7** | LS-4 (NEW) | AppBar Import 클릭 | onImport 콜백 1회 |
 * | **LS-8** | LS-5 (NEW) | 카드 ⋮ → "이름 변경" 클릭 | onRename(item) 콜백 1회 |
 * | **LS-9** | LS-6 (NEW) | 카드 ⋮ → "내보내기" 클릭 | onExport(item) 콜백 1회 |
 * | **LS-10** | LS-7 (NEW) | 카드 ⋮ → "삭제" 클릭 | onDelete(item) 콜백 1회 |
 *
 * Planning 의 NEW 시나리오 ID (LS-4~7) 와 기존 (LS-1~6) 가 충돌하므로 신규는 LS-7~10 으로
 * 시프트한다 (Stage 1 의 T26~T36 시프트와 동일 자율 판단). 시나리오 의미는 Planning 보존.
 *
 * ## DOCUNOTE-99 Stage 4 신규 시나리오 (LS-PDF1)
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | **LS-PDF1** | 카드 ⋮ → "PDF로 내보내기" 클릭 | onPdfExport(item) 콜백 1회 |
 *
 * SAF launcher / Toast 결선은 [LibraryScreen] 의 책임 (Robolectric 의 SAF 결과 콜백 mock 한계로
 * 단위 테스트 범위 외 — DOCUNOTE-141 통합 테스트 영역).
 *
 * # 테스트 대상
 *
 * 본 테스트는 [LibraryScreenContent] 를 직접 호출한다 (Koin 결선 우회). [LibraryScreen] 자체의
 * SAF launcher / Dialog 결선은 통합 테스트 (`androidTest/`) 또는 DOCUNOTE-141 으로 이관.
 * Planning §6.3.2 마지막 노트: "SAF launcher / Dialog 흐름 통합 테스트는 본 이슈 단위 테스트
 * 범위 외 (Robolectric 의 SAF 결과 콜백 mock 한계)" — DOCUNOTE-141 통합 테스트로 이관.
 *
 * # ContentDescription 정책
 *
 * - "새 문서": FAB 의 [androidx.compose.material.icons.filled.Add] (LibraryScreen.kt)
 * - "가져오기": AppBar Import IconButton (LibraryAppBar.kt, DOCUNOTE-137 Stage 3)
 * - "더보기": 카드 ⋮ IconButton (LibraryItemCard.kt)
 *
 * @see LibraryScreenContent
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33], qualifiers = "w1280dp-h800dp-land")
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
     * 단위로 검증하기 어렵다. 본 테스트는 정렬 알고리즘 검증의 핵심인 **첫 자리 항목** 만 검증.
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
        }

        composeTestRule
            .onNodeWithText("라이브러리")
            .assertIsDisplayed()
    }

    /**
     * LS-7 (Planning LS-4): AppBar Import IconButton 클릭 → [onImport] 콜백 1회 호출.
     *
     * # 검증 범위
     *
     * SAF launcher 자체는 [LibraryScreen] 의 책임이므로 본 단위 테스트는 콜백 트리거까지만 검증.
     * SAF UI 결과 처리는 통합 테스트 영역.
     */
    @Test
    fun LS7_appBarImportClickInvokesOnImport() {
        var importCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryScreenContent(
                    items = emptyList(),
                    onOpenEditor = {},
                    onCreateDocument = {},
                    onImport = { importCount++ },
                    onRename = {},
                    onExport = {},
                    onPdfExport = {},
                    onDelete = {},
                    thumbnailCache = thumbnailCache,
                    thumbnailGenerator = thumbnailGenerator,
                    documentRepository = documentRepository,
                )
            }
        }

        composeTestRule
            .onNodeWithContentDescription("가져오기")
            .performClick()

        composeTestRule.waitForIdle()

        assertThat(importCount).isEqualTo(1)
    }

    /**
     * LS-8 (Planning LS-5): 카드 ⋮ → DropdownMenu "이름 변경" 클릭 → [onRename] 콜백 1회 + 인자 = item.
     *
     * # 검증 범위
     *
     * Dialog 표시 자체는 [LibraryScreen] 의 책임 (renameTarget mutableStateOf). 본 테스트는
     * `LibraryItemCard` 의 메뉴 클릭이 [onRename] 콜백으로 정확히 결선되었는지만 검증.
     */
    @Test
    fun LS8_cardMenuRenameInvokesOnRenameWithItem() {
        val item = makeItem(id = "rename-target", displayName = "이름변경 대상", modifiedAt = 100L)
        val capturedItems = mutableListOf<LibraryItem>()

        composeTestRule.setContent {
            DocunoteTheme {
                TabletViewport {
                    LibraryScreenContent(
                        items = listOf(item),
                        onOpenEditor = {},
                        onCreateDocument = {},
                        onImport = {},
                        onRename = { capturedItems.add(it) },
                        onExport = {},
                        onPdfExport = {},
                        onDelete = {},
                        thumbnailCache = thumbnailCache,
                        thumbnailGenerator = thumbnailGenerator,
                        documentRepository = documentRepository,
                    )
                }
            }
        }

        composeTestRule.waitForIdle()

        // 카드 ⋮ IconButton → DropdownMenu 노출
        composeTestRule.onNodeWithContentDescription("더보기").performClick()
        composeTestRule.waitForIdle()

        // "이름 변경" 메뉴 클릭
        composeTestRule.onNodeWithText("이름 변경").performClick()
        composeTestRule.waitForIdle()

        assertThat(capturedItems).containsExactly(item)
    }

    /**
     * LS-9 (Planning LS-6): 카드 ⋮ → DropdownMenu "내보내기" 클릭 → [onExport] 콜백 1회 + 인자 = item.
     */
    @Test
    fun LS9_cardMenuExportInvokesOnExportWithItem() {
        val item = makeItem(id = "export-target", displayName = "내보내기 대상", modifiedAt = 100L)
        val capturedItems = mutableListOf<LibraryItem>()

        composeTestRule.setContent {
            DocunoteTheme {
                TabletViewport {
                    LibraryScreenContent(
                        items = listOf(item),
                        onOpenEditor = {},
                        onCreateDocument = {},
                        onImport = {},
                        onRename = {},
                        onExport = { capturedItems.add(it) },
                        onPdfExport = {},
                        onDelete = {},
                        thumbnailCache = thumbnailCache,
                        thumbnailGenerator = thumbnailGenerator,
                        documentRepository = documentRepository,
                    )
                }
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription("더보기").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("내보내기").performClick()
        composeTestRule.waitForIdle()

        assertThat(capturedItems).containsExactly(item)
    }

    /**
     * LS-10 (Planning LS-7): 카드 ⋮ → DropdownMenu "삭제" 클릭 → [onDelete] 콜백 1회 + 인자 = item.
     */
    @Test
    fun LS10_cardMenuDeleteInvokesOnDeleteWithItem() {
        val item = makeItem(id = "delete-target", displayName = "삭제 대상", modifiedAt = 100L)
        val capturedItems = mutableListOf<LibraryItem>()

        composeTestRule.setContent {
            DocunoteTheme {
                TabletViewport {
                    LibraryScreenContent(
                        items = listOf(item),
                        onOpenEditor = {},
                        onCreateDocument = {},
                        onImport = {},
                        onRename = {},
                        onExport = {},
                        onPdfExport = {},
                        onDelete = { capturedItems.add(it) },
                        thumbnailCache = thumbnailCache,
                        thumbnailGenerator = thumbnailGenerator,
                        documentRepository = documentRepository,
                    )
                }
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription("더보기").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("삭제").performClick()
        composeTestRule.waitForIdle()

        assertThat(capturedItems).containsExactly(item)
    }

    /**
     * LS-PDF1 (DOCUNOTE-99 Stage 4): 카드 ⋮ → DropdownMenu "PDF로 내보내기" 클릭 →
     * [LibraryScreenContent.onPdfExport] 콜백 1회 + 인자 = 클릭 대상 [LibraryItem].
     *
     * # 검증 범위
     *
     * SAF launcher / `exportToPdfUri` 호출은 [LibraryScreen] 의 책임 (Robolectric 의 SAF
     * mock 한계로 단위 테스트 영역 외 — DOCUNOTE-141 통합 테스트 영역). 본 테스트는
     * [LibraryItemCard] 의 메뉴 클릭이 [onPdfExport] 콜백으로 정확히 결선되었는지만 검증.
     */
    @Test
    fun LS_PDF1_cardMenuPdfExportInvokesOnPdfExportWithItem() {
        val item = makeItem(id = "pdf-target", displayName = "PDF Export 대상", modifiedAt = 100L)
        val capturedItems = mutableListOf<LibraryItem>()

        composeTestRule.setContent {
            DocunoteTheme {
                TabletViewport {
                    LibraryScreenContent(
                        items = listOf(item),
                        onOpenEditor = {},
                        onCreateDocument = {},
                        onImport = {},
                        onRename = {},
                        onExport = {},
                        onPdfExport = { capturedItems.add(it) },
                        onDelete = {},
                        thumbnailCache = thumbnailCache,
                        thumbnailGenerator = thumbnailGenerator,
                        documentRepository = documentRepository,
                    )
                }
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription("더보기").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("PDF로 내보내기").performClick()
        composeTestRule.waitForIdle()

        assertThat(capturedItems).containsExactly(item)
    }
}
