package com.starpiece.docunote.presentation.compose.screens.library

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.library.LibraryUiState
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import com.starpiece.docunote.testing.compose.LibraryTabletViewport
import com.starpiece.docunote.testing.compose.cardMoreButton
import io.mockk.every
import io.mockk.mockk
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [LibraryScreenContent] Compose UI 단위 테스트.
 *
 * # 검증 시나리오
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | LS-1 | 빈 라이브러리 (items = emptyList) | LibraryEmptyState "문서가 없습니다" 노드 존재 |
 * | LS-2 | 항목 1개 | LibraryItemCard 노드 1개, displayName 텍스트 표시 |
 * | LS-3 | 항목 다수 (받은 순서) | 첫 카드 displayName = 맨 앞에 준 항목 (정렬은 상태 보유자 소관) |
 * | LS-4 | 카드 클릭 | onOpenEditor 콜백 — 인자 = item.id |
 * | LS-5 | FAB 클릭 | onCreateDocument 콜백 호출 |
 * | LS-6 | "라이브러리" AppBar 제목 표시 | LibraryAppBar 노드 존재 |
 * | **LS-7** | AppBar Import 클릭 | onImport 콜백 1회 |
 * | **LS-8** | 카드 ... → "이름 변경" 클릭 | onRename(item) 콜백 1회 |
 * | **LS-9** | 카드 ... → "내보내기" 클릭 | onExport(item) 콜백 1회 |
 * | **LS-10** | 카드 ... → "삭제" 클릭 | onDelete(item) 콜백 1회 |
 * | **LS-PDF1** | 카드 ... → "PDF로 내보내기" 클릭 | onPdfExport(item) 콜백 1회 |
 * | **LS-L1** | AppBar 더보기 → "오픈소스 라이선스" 클릭 (`openEnabled` 참 / 거짓) | onOpenLicenses 1회 / 0회 |
 *
 * 선택기를 띄우는 것은 [LibraryScreen], 가져오기 · 내보내기 연산과 결과 알림은 SAF 결선 컴포넌트 · 알림 구현의
 * 몫이다 — 화면에서 그쪽으로 가는 결선은 `LibraryScreenHarness` 로 실제 화면을 합성하는 테스트가 본다.
 *
 * # 테스트 대상
 *
 * 본 테스트는 [LibraryScreenContent] 를 직접 호출한다 (Koin 결선 우회). [LibraryScreen] 자체의
 * 대화상자 · 새 문서 · 가져오기 선택기 결선은 `LibraryScreenHarness` 로 실제 화면을 합성하는 테스트
 * (`LibraryRenameDialogTest` · `LibraryDeleteDialogTest` · `LibraryImportFlowTest` 등)가 본다.
 *
 * # ContentDescription 정책
 *
 * - "새 문서": FAB 의 [androidx.compose.material.icons.filled.Add] (LibraryScreen.kt)
 * - "가져오기": AppBar Import IconButton (LibraryAppBar.kt)
 * - "더보기": 카드 ... IconButton (LibraryItemCard.kt) · AppBar 더보기 IconButton (LibraryAppBar.kt) — 카드 버튼은
 *   격자 안의 "더보기"([cardMoreButton])로 찾는다
 *
 * @see LibraryScreenContent
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h800dp-land")
class LibraryScreenTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var thumbnailCache: ThumbnailBitmapCache

    /** 콜백 결선 자체를 검증하는 테스트라 항상 null 반환 — Repository 를 거치지 않는다. */
    private val onEnsureThumbnail: suspend (String) -> String? = { null }

    @Before
    fun setUp() {
        thumbnailCache = mockk(relaxed = true)

        // 모든 카드의 썸네일 lookup 은 메모리 miss 로 통일 — placeholder 렌더 (테스트 안정성)
        every { thumbnailCache.get(any(), any()) } returns null
    }

    /**
     * 테스트용 [LibraryItem] 생성 헬퍼.
     *
     * [LibraryItem] 의 init block 은 `modifiedAt >= createdAt` 을 require 하므로 본 헬퍼는
     * `createdAt = 0L` 로 고정하여 임의의 [modifiedAt] (small int 포함) 을 허용한다.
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
     * LS-1: 빈 라이브러리 → [LibraryEmptyState] 의 안내 문구 표시.
     */
    @Test
    fun LS1_emptyLibraryShowsEmptyState() {
        composeTestRule.setContent {
            DocunoteTheme {
                LibraryScreenContent(
                    uiState = LibraryUiState.Ready(emptyList()),
                    onOpenEditor = {},
                    onCreateDocument = {},
                    onImport = {},
                    onOpenLicenses = {},
                    onRename = {},
                    onExport = {},
                    onPdfExport = {},
                    onDelete = {},
                    thumbnailCache = thumbnailCache,
                    onEnsureThumbnail = onEnsureThumbnail,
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
                    uiState = LibraryUiState.Ready(listOf(item)),
                    onOpenEditor = {},
                    onCreateDocument = {},
                    onImport = {},
                    onOpenLicenses = {},
                    onRename = {},
                    onExport = {},
                    onPdfExport = {},
                    onDelete = {},
                    thumbnailCache = thumbnailCache,
                    onEnsureThumbnail = onEnsureThumbnail,
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithText("첫번째 문서")
            .assertIsDisplayed()
    }

    /**
     * LS-3: [LibraryScreenContent] 는 받은 목록 순서대로 그린다 — 맨 앞에 준 항목이 첫 자리에 보인다.
     *
     * 정렬(수정 시각 내림차순)은 상태 보유자 소관이라 이 Composable 은 재정렬하지 않는다. 정렬 규칙의 판정은 상태 보유자
     * 테스트가, 정렬 결과가 실제 화면에 그려지는 것은 `LibraryScreenHarness` 테스트가 본다. Compose UI Test 는 격자의
     * 칸 위치를 직접 단언하기 어려워 첫 자리 항목의 표시만 본다.
     */
    @Test
    fun LS3_rendersItemsInGivenOrder() {
        val newest = makeItem(id = "id-3", displayName = "최근 문서", modifiedAt = 300L)
        val mid = makeItem(id = "id-2", displayName = "중간 문서", modifiedAt = 200L)
        val oldest = makeItem(id = "id-1", displayName = "예전 문서", modifiedAt = 100L)

        // 상태 보유자가 넘기는 표시 순서 그대로의 목록
        val sorted = listOf(newest, mid, oldest)

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryTabletViewport {
                    LibraryScreenContent(
                        uiState = LibraryUiState.Ready(sorted),
                        onOpenEditor = {},
                        onCreateDocument = {},
                        onImport = {},
                        onOpenLicenses = {},
                        onRename = {},
                        onExport = {},
                        onPdfExport = {},
                        onDelete = {},
                        thumbnailCache = thumbnailCache,
                        onEnsureThumbnail = onEnsureThumbnail,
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
                    uiState = LibraryUiState.Ready(listOf(item)),
                    onOpenEditor = { capturedIds.add(it) },
                    onCreateDocument = {},
                    onImport = {},
                    onOpenLicenses = {},
                    onRename = {},
                    onExport = {},
                    onPdfExport = {},
                    onDelete = {},
                    thumbnailCache = thumbnailCache,
                    onEnsureThumbnail = onEnsureThumbnail,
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
                    uiState = LibraryUiState.Ready(emptyList()),
                    onOpenEditor = {},
                    onCreateDocument = { createCount++ },
                    onImport = {},
                    onOpenLicenses = {},
                    onRename = {},
                    onExport = {},
                    onPdfExport = {},
                    onDelete = {},
                    thumbnailCache = thumbnailCache,
                    onEnsureThumbnail = onEnsureThumbnail,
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
                    uiState = LibraryUiState.Ready(emptyList()),
                    onOpenEditor = {},
                    onCreateDocument = {},
                    onImport = {},
                    onOpenLicenses = {},
                    onRename = {},
                    onExport = {},
                    onPdfExport = {},
                    onDelete = {},
                    thumbnailCache = thumbnailCache,
                    onEnsureThumbnail = onEnsureThumbnail,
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
                    uiState = LibraryUiState.Ready(emptyList()),
                    onOpenEditor = {},
                    onCreateDocument = {},
                    onImport = { importCount++ },
                    onOpenLicenses = {},
                    onRename = {},
                    onExport = {},
                    onPdfExport = {},
                    onDelete = {},
                    thumbnailCache = thumbnailCache,
                    onEnsureThumbnail = onEnsureThumbnail,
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
                LibraryTabletViewport {
                    LibraryScreenContent(
                        uiState = LibraryUiState.Ready(listOf(item)),
                        onOpenEditor = {},
                        onCreateDocument = {},
                        onImport = {},
                        onOpenLicenses = {},
                        onRename = { capturedItems.add(it) },
                        onExport = {},
                        onPdfExport = {},
                        onDelete = {},
                        thumbnailCache = thumbnailCache,
                        onEnsureThumbnail = onEnsureThumbnail,
                    )
                }
            }
        }

        composeTestRule.waitForIdle()

        // 카드 ⋮ IconButton → DropdownMenu 노출
        composeTestRule.onNode(cardMoreButton).performClick()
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
                LibraryTabletViewport {
                    LibraryScreenContent(
                        uiState = LibraryUiState.Ready(listOf(item)),
                        onOpenEditor = {},
                        onCreateDocument = {},
                        onImport = {},
                        onOpenLicenses = {},
                        onRename = {},
                        onExport = { capturedItems.add(it) },
                        onPdfExport = {},
                        onDelete = {},
                        thumbnailCache = thumbnailCache,
                        onEnsureThumbnail = onEnsureThumbnail,
                    )
                }
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNode(cardMoreButton).performClick()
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
                LibraryTabletViewport {
                    LibraryScreenContent(
                        uiState = LibraryUiState.Ready(listOf(item)),
                        onOpenEditor = {},
                        onCreateDocument = {},
                        onImport = {},
                        onOpenLicenses = {},
                        onRename = {},
                        onExport = {},
                        onPdfExport = {},
                        onDelete = { capturedItems.add(it) },
                        thumbnailCache = thumbnailCache,
                        onEnsureThumbnail = onEnsureThumbnail,
                    )
                }
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNode(cardMoreButton).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("삭제").performClick()
        composeTestRule.waitForIdle()

        assertThat(capturedItems).containsExactly(item)
    }

    /**
     * LS-PDF1: 카드 ... -> DropdownMenu "PDF로 내보내기" 클릭 ->
     * [LibraryScreenContent.onPdfExport] 콜백 1회 + 인자 = 클릭 대상 [LibraryItem].
     *
     * PDF 선택기를 띄우는 것은 [LibraryScreen], 선택기 결과의 PDF 출력은 SAF 결선 컴포넌트의 몫이다. 본 테스트는
     * [LibraryItemCard] 의 메뉴 클릭이 [onPdfExport] 콜백으로 정확히 결선되었는지만 검증.
     */
    @Test
    fun LS_PDF1_cardMenuPdfExportInvokesOnPdfExportWithItem() {
        val item = makeItem(id = "pdf-target", displayName = "PDF Export 대상", modifiedAt = 100L)
        val capturedItems = mutableListOf<LibraryItem>()

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryTabletViewport {
                    LibraryScreenContent(
                        uiState = LibraryUiState.Ready(listOf(item)),
                        onOpenEditor = {},
                        onCreateDocument = {},
                        onImport = {},
                        onOpenLicenses = {},
                        onRename = {},
                        onExport = {},
                        onPdfExport = { capturedItems.add(it) },
                        onDelete = {},
                        thumbnailCache = thumbnailCache,
                        onEnsureThumbnail = onEnsureThumbnail,
                    )
                }
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNode(cardMoreButton).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("PDF로 내보내기").performClick()
        composeTestRule.waitForIdle()

        assertThat(capturedItems).containsExactly(item)
    }

    /**
     * LS-L1: AppBar 더보기 → "오픈소스 라이선스" 는 [openEnabled] 가 참일 때만 [onOpenLicenses] 를 부른다 — 생성 진행 중에는
     * 받지 않는다(카드 탭과 같다). 빈 목록이라 화면의 "더보기" 는 앱 바 버튼 하나다.
     */
    @Test
    fun LS_L1_licensesMenuRespectsOpenEnabled() {
        var licensesCount = 0
        var openEnabled by mutableStateOf(true)

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryScreenContent(
                    uiState = LibraryUiState.Ready(emptyList()),
                    openEnabled = openEnabled,
                    onOpenEditor = {},
                    onCreateDocument = {},
                    onImport = {},
                    onOpenLicenses = { licensesCount++ },
                    onRename = {},
                    onExport = {},
                    onPdfExport = {},
                    onDelete = {},
                    thumbnailCache = thumbnailCache,
                    onEnsureThumbnail = onEnsureThumbnail,
                )
            }
        }

        composeTestRule.onNodeWithContentDescription("더보기").performClick()
        composeTestRule.onNodeWithText("오픈소스 라이선스").performClick()
        composeTestRule.waitForIdle()
        assertThat(licensesCount).isEqualTo(1)

        // 생성 진행 중 — 같은 조작이 콜백에 닿지 않는다
        openEnabled = false
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("더보기").performClick()
        composeTestRule.onNodeWithText("오픈소스 라이선스").performClick()
        composeTestRule.waitForIdle()
        assertThat(licensesCount).isEqualTo(1)
    }
}
