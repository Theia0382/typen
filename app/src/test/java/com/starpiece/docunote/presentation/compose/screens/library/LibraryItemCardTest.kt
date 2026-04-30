package com.starpiece.docunote.presentation.compose.screens.library

import android.graphics.Bitmap
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.data.library.thumbnail.ThumbnailCache
import com.starpiece.docunote.domain.document.repository.DocumentRepository
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.domain.library.thumbnail.ThumbnailGenerator
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

/**
 * [LibraryItemCard] Compose UI 단위 테스트 (DOCUNOTE-137 Stage 2 확장, Planning §6.2.3).
 *
 * # 검증 시나리오 (Stage 2 확장 — LIC-1/4/5 시그니처 보강 + LIC-6~13 + LIC-PDF 추가)
 *
 * | ID | 시나리오 | 검증 |
 * |---|---|---|
 * | LIC-1 | 메모리 캐시 hit + 콜백 5종 stub | Image 노드 + displayName + 콜백 0회 |
 * | LIC-4 | 모든 단계 실패 + 콜백 5종 stub | placeholder + displayName + 콜백 0회 |
 * | LIC-5 | 카드 클릭 → onClick | onClick 1회, 다른 콜백 0회 |
 * | **LIC-6** | ⋮ IconButton 클릭 | DropdownMenu 노출 (4개 항목 텍스트 가시) |
 * | **LIC-7** | ⋮ IconButton 클릭 → onClick (Card) propagate 차단 | onClick 0회 |
 * | **LIC-8** | "이름 변경" 클릭 | onRename 1회, 다른 콜백 0회 |
 * | **LIC-9** | "내보내기" 클릭 | onExport 1회, 다른 콜백 0회 |
 * | **LIC-10** | "삭제" 클릭 | onDelete 1회, 다른 콜백 0회 |
 * | **LIC-11** | fileSize 표시 | item.fileSize=1024 → "1.0 KB" 노드 가시 |
 * | **LIC-12** | fileSize null | "*KB"/"*MB"/"*B" 패턴 텍스트 부재 |
 * | **LIC-PDF1** | "PDF로 내보내기" 메뉴 항목 표시 (DOCUNOTE-99) | DropdownMenu 노출 시 텍스트 가시 |
 * | **LIC-PDF2** | "PDF로 내보내기" 클릭 (DOCUNOTE-99) | onPdfExport 1회, 다른 콜백 0회 |
 *
 * LIC-2/3 (Bitmap shadow) 기존 정책 (DOCUNOTE-141 통합 테스트 이관) 유지.
 *
 * # 테스트 환경
 *
 * Robolectric `RobolectricTestRunner` + `@Config(sdk = [33])` + Theme [DocunoteTheme].
 * MockK: `ThumbnailCache` / `ThumbnailGenerator` / `DocumentRepository` stub.
 *
 * @see LibraryItemCard
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class LibraryItemCardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var thumbnailCache: ThumbnailCache
    private lateinit var thumbnailGenerator: ThumbnailGenerator
    private lateinit var documentRepository: DocumentRepository

    private val sampleItem = LibraryItem(
        id = "item-1",
        displayName = "샘플 문서",
        sourceUri = "/tmp/test/item-1.dnote",
        createdAt = 1_700_000_000_000L,
        modifiedAt = 1_700_000_000_500L,
        thumbnailUri = null,
    )

    @Before
    fun setUp() {
        thumbnailCache = mockk(relaxed = true)
        thumbnailGenerator = mockk(relaxed = true)
        documentRepository = mockk(relaxed = true)
    }

    /**
     * LIC-1: 메모리 캐시 hit → 썸네일 [androidx.compose.foundation.Image] 즉시 렌더 +
     * displayName 표시 + 5종 콜백 모두 0회 호출 (DOCUNOTE-99: onPdfExport 추가).
     */
    @Test
    fun LIC1_memoryCacheHitDisplaysImageImmediately() {
        val cachedBitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        every { thumbnailCache.get(sampleItem.id) } returns cachedBitmap

        var clickCount = 0
        var renameCount = 0
        var exportCount = 0
        var pdfExportCount = 0
        var deleteCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryItemCard(
                    item = sampleItem,
                    thumbnailCache = thumbnailCache,
                    thumbnailGenerator = thumbnailGenerator,
                    documentRepository = documentRepository,
                    onClick = { clickCount++ },
                    onRename = { renameCount++ },
                    onExport = { exportCount++ },
                    onPdfExport = { pdfExportCount++ },
                    onDelete = { deleteCount++ },
                )
            }
        }

        composeTestRule.waitForIdle()

        // displayName 텍스트 노드 (메타데이터 영역)
        composeTestRule
            .onNodeWithText(sampleItem.displayName)
            .assertIsDisplayed()

        // 썸네일 Image 노드 (contentDescription = displayName)
        composeTestRule
            .onAllNodesWithContentDescription(sampleItem.displayName)
            .assertCountEquals(1)

        assertThat(clickCount).isEqualTo(0)
        assertThat(renameCount).isEqualTo(0)
        assertThat(exportCount).isEqualTo(0)
        assertThat(pdfExportCount).isEqualTo(0)
        assertThat(deleteCount).isEqualTo(0)
    }

    /**
     * LIC-4: 모든 단계 실패 → 썸네일 미렌더 + displayName 표시 + 5종 콜백 0회 + 예외 비전파
     * (DOCUNOTE-99: onPdfExport 추가).
     */
    @Test
    fun LIC4_allStepsFailKeepsPlaceholder() {
        every { thumbnailCache.get(sampleItem.id) } returns null
        coEvery { documentRepository.loadDocument(any()) } throws IOException("test failure")

        var clickCount = 0
        var renameCount = 0
        var exportCount = 0
        var pdfExportCount = 0
        var deleteCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryItemCard(
                    item = sampleItem,
                    thumbnailCache = thumbnailCache,
                    thumbnailGenerator = thumbnailGenerator,
                    documentRepository = documentRepository,
                    onClick = { clickCount++ },
                    onRename = { renameCount++ },
                    onExport = { exportCount++ },
                    onPdfExport = { pdfExportCount++ },
                    onDelete = { deleteCount++ },
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithText(sampleItem.displayName)
            .assertIsDisplayed()

        composeTestRule
            .onAllNodesWithContentDescription(sampleItem.displayName)
            .assertCountEquals(0)

        runBlocking {
            coVerifyLoadDocumentCalled()
        }

        assertThat(clickCount).isEqualTo(0)
        assertThat(renameCount).isEqualTo(0)
        assertThat(exportCount).isEqualTo(0)
        assertThat(pdfExportCount).isEqualTo(0)
        assertThat(deleteCount).isEqualTo(0)
    }

    /**
     * LIC-5: 카드 (displayName 텍스트 영역) 클릭 → onClick 1회, 다른 콜백 0회.
     */
    @Test
    fun LIC5_clickInvokesCallbackOnce() {
        every { thumbnailCache.get(sampleItem.id) } returns null

        var clickCount = 0
        var renameCount = 0
        var exportCount = 0
        var pdfExportCount = 0
        var deleteCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryItemCard(
                    item = sampleItem,
                    thumbnailCache = thumbnailCache,
                    thumbnailGenerator = thumbnailGenerator,
                    documentRepository = documentRepository,
                    onClick = { clickCount++ },
                    onRename = { renameCount++ },
                    onExport = { exportCount++ },
                    onPdfExport = { pdfExportCount++ },
                    onDelete = { deleteCount++ },
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithText(sampleItem.displayName)
            .performClick()

        composeTestRule.waitForIdle()

        assertThat(clickCount).isEqualTo(1)
        assertThat(renameCount).isEqualTo(0)
        assertThat(exportCount).isEqualTo(0)
        assertThat(pdfExportCount).isEqualTo(0)
        assertThat(deleteCount).isEqualTo(0)
    }

    /**
     * LIC-6: ⋮ IconButton 클릭 → DropdownMenu 노출 ("이름 변경" / "내보내기" /
     * "PDF로 내보내기" / "삭제" 텍스트 가시) (DOCUNOTE-99: PDF 항목 추가 검증).
     */
    @Test
    fun LIC6_overflowClickShowsDropdownMenu() {
        every { thumbnailCache.get(sampleItem.id) } returns null

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryItemCard(
                    item = sampleItem,
                    thumbnailCache = thumbnailCache,
                    thumbnailGenerator = thumbnailGenerator,
                    documentRepository = documentRepository,
                    onClick = {},
                    onRename = {},
                    onExport = {},
                    onPdfExport = {},
                    onDelete = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithContentDescription("더보기")
            .performClick()

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("이름 변경").assertIsDisplayed()
        composeTestRule.onNodeWithText("내보내기").assertIsDisplayed()
        composeTestRule.onNodeWithText("PDF로 내보내기").assertIsDisplayed()
        composeTestRule.onNodeWithText("삭제").assertIsDisplayed()
    }

    /**
     * LIC-7: ⋮ IconButton 클릭이 Card onClick 으로 전파되지 않는다 (consume).
     *
     * IconButton 자체가 click 을 consume 하므로 카드 onClick 은 호출되지 않아야 한다.
     */
    @Test
    fun LIC7_overflowClickDoesNotPropagateToCardOnClick() {
        every { thumbnailCache.get(sampleItem.id) } returns null
        var clickCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryItemCard(
                    item = sampleItem,
                    thumbnailCache = thumbnailCache,
                    thumbnailGenerator = thumbnailGenerator,
                    documentRepository = documentRepository,
                    onClick = { clickCount++ },
                    onRename = {},
                    onExport = {},
                    onPdfExport = {},
                    onDelete = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule
            .onNodeWithContentDescription("더보기")
            .performClick()

        composeTestRule.waitForIdle()

        // Card onClick 은 호출되지 않아야 함
        assertThat(clickCount).isEqualTo(0)

        // DropdownMenu 가 열려 있어야 함 (메뉴 항목 텍스트 가시로 확인)
        composeTestRule.onNodeWithText("이름 변경").assertIsDisplayed()
    }

    /**
     * LIC-8: DropdownMenu "이름 변경" 클릭 → onRename 1회, 다른 콜백 0회.
     */
    @Test
    fun LIC8_renameItemInvokesOnRename() {
        every { thumbnailCache.get(sampleItem.id) } returns null

        var clickCount = 0
        var renameCount = 0
        var exportCount = 0
        var pdfExportCount = 0
        var deleteCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryItemCard(
                    item = sampleItem,
                    thumbnailCache = thumbnailCache,
                    thumbnailGenerator = thumbnailGenerator,
                    documentRepository = documentRepository,
                    onClick = { clickCount++ },
                    onRename = { renameCount++ },
                    onExport = { exportCount++ },
                    onPdfExport = { pdfExportCount++ },
                    onDelete = { deleteCount++ },
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription("더보기").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("이름 변경").performClick()
        composeTestRule.waitForIdle()

        assertThat(renameCount).isEqualTo(1)
        assertThat(clickCount).isEqualTo(0)
        assertThat(exportCount).isEqualTo(0)
        assertThat(pdfExportCount).isEqualTo(0)
        assertThat(deleteCount).isEqualTo(0)
    }

    /**
     * LIC-9: DropdownMenu "내보내기" 클릭 → onExport 1회.
     */
    @Test
    fun LIC9_exportItemInvokesOnExport() {
        every { thumbnailCache.get(sampleItem.id) } returns null

        var clickCount = 0
        var renameCount = 0
        var exportCount = 0
        var pdfExportCount = 0
        var deleteCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryItemCard(
                    item = sampleItem,
                    thumbnailCache = thumbnailCache,
                    thumbnailGenerator = thumbnailGenerator,
                    documentRepository = documentRepository,
                    onClick = { clickCount++ },
                    onRename = { renameCount++ },
                    onExport = { exportCount++ },
                    onPdfExport = { pdfExportCount++ },
                    onDelete = { deleteCount++ },
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription("더보기").performClick()
        composeTestRule.waitForIdle()
        // "내보내기" 와 "PDF로 내보내기" 둘 다 "내보내기" 텍스트를 substring 으로 포함하므로
        // 정확히 일치하는 하나의 노드만 클릭하기 위해 onNodeWithText (정확 일치, 기본) 사용.
        // onNodeWithText 는 기본 substring=false 이므로 "내보내기" 정확 일치로 .dnote 항목만
        // 매칭된다.
        composeTestRule.onNodeWithText("내보내기").performClick()
        composeTestRule.waitForIdle()

        assertThat(exportCount).isEqualTo(1)
        assertThat(clickCount).isEqualTo(0)
        assertThat(renameCount).isEqualTo(0)
        assertThat(pdfExportCount).isEqualTo(0)
        assertThat(deleteCount).isEqualTo(0)
    }

    /**
     * LIC-10: DropdownMenu "삭제" 클릭 → onDelete 1회.
     */
    @Test
    fun LIC10_deleteItemInvokesOnDelete() {
        every { thumbnailCache.get(sampleItem.id) } returns null

        var clickCount = 0
        var renameCount = 0
        var exportCount = 0
        var pdfExportCount = 0
        var deleteCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryItemCard(
                    item = sampleItem,
                    thumbnailCache = thumbnailCache,
                    thumbnailGenerator = thumbnailGenerator,
                    documentRepository = documentRepository,
                    onClick = { clickCount++ },
                    onRename = { renameCount++ },
                    onExport = { exportCount++ },
                    onPdfExport = { pdfExportCount++ },
                    onDelete = { deleteCount++ },
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription("더보기").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("삭제").performClick()
        composeTestRule.waitForIdle()

        assertThat(deleteCount).isEqualTo(1)
        assertThat(clickCount).isEqualTo(0)
        assertThat(renameCount).isEqualTo(0)
        assertThat(exportCount).isEqualTo(0)
        assertThat(pdfExportCount).isEqualTo(0)
    }

    /**
     * LIC-11: `fileSize = 1024` → "1.0 KB" 텍스트 노드 표시.
     */
    @Test
    fun LIC11_fileSizeIsDisplayed() {
        every { thumbnailCache.get(any()) } returns null

        val item = sampleItem.copy(fileSize = 1024L)

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryItemCard(
                    item = item,
                    thumbnailCache = thumbnailCache,
                    thumbnailGenerator = thumbnailGenerator,
                    documentRepository = documentRepository,
                    onClick = {},
                    onRename = {},
                    onExport = {},
                    onPdfExport = {},
                    onDelete = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("1.0 KB").assertIsDisplayed()
    }

    /**
     * LIC-12: `fileSize = null` → KB/MB/GB/B 단위 표기 텍스트 부재 (구 인덱스 호환).
     *
     * 본 카드는 [com.starpiece.docunote.presentation.util.formatFileSize] 가 빈 문자열을
     * 반환하면 [androidx.compose.material3.Text] 가 비어 있어 "1.0 KB" 등의 노드가 트리에
     * 존재하지 않음을 검증한다.
     */
    @Test
    fun LIC12_nullFileSizeShowsNoSizeText() {
        every { thumbnailCache.get(any()) } returns null

        val item = sampleItem.copy(fileSize = null)

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryItemCard(
                    item = item,
                    thumbnailCache = thumbnailCache,
                    thumbnailGenerator = thumbnailGenerator,
                    documentRepository = documentRepository,
                    onClick = {},
                    onRename = {},
                    onExport = {},
                    onPdfExport = {},
                    onDelete = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        // 사이즈 단위 패턴이 트리에 없어야 함 — onAllNodesWithText + substring 으로 검출
        composeTestRule
            .onAllNodesWithContentDescription("__never__used__")
            .assertCountEquals(0) // sanity placeholder

        // 명시적: "KB" / "MB" / "GB" / " B" 어떤 형식 텍스트도 존재하지 않아야 함
        // formatFileSize(null) == "" 이므로 사이즈 Text 가 비어 있는 상태
        composeTestRule
            .onAllNodesWithSubstringText(" KB")
            .assertCountEquals(0)
        composeTestRule
            .onAllNodesWithSubstringText(" MB")
            .assertCountEquals(0)
        composeTestRule
            .onAllNodesWithSubstringText(" GB")
            .assertCountEquals(0)
    }

    /**
     * LIC-PDF1 (DOCUNOTE-99): ⋮ IconButton 클릭 → DropdownMenu 에 "PDF로 내보내기" 항목 가시.
     *
     * LIC-6 의 4개 항목 검증과 일부 중복되지만, PDF 항목이 신규 추가된 본 이슈의 회귀 보호용
     * 명시적 단위 테스트.
     */
    @Test
    fun LIC_PDF1_overflowMenuShowsPdfExportItem() {
        every { thumbnailCache.get(sampleItem.id) } returns null

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryItemCard(
                    item = sampleItem,
                    thumbnailCache = thumbnailCache,
                    thumbnailGenerator = thumbnailGenerator,
                    documentRepository = documentRepository,
                    onClick = {},
                    onRename = {},
                    onExport = {},
                    onPdfExport = {},
                    onDelete = {},
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription("더보기").performClick()
        composeTestRule.waitForIdle()

        // "PDF로 내보내기" 메뉴 텍스트 가시
        composeTestRule.onNodeWithText("PDF로 내보내기").assertIsDisplayed()
    }

    /**
     * LIC-PDF2 (DOCUNOTE-99): DropdownMenu "PDF로 내보내기" 클릭 → onPdfExport 1회,
     * 다른 콜백 0회.
     */
    @Test
    fun LIC_PDF2_pdfExportItemInvokesOnPdfExport() {
        every { thumbnailCache.get(sampleItem.id) } returns null

        var clickCount = 0
        var renameCount = 0
        var exportCount = 0
        var pdfExportCount = 0
        var deleteCount = 0

        composeTestRule.setContent {
            DocunoteTheme {
                LibraryItemCard(
                    item = sampleItem,
                    thumbnailCache = thumbnailCache,
                    thumbnailGenerator = thumbnailGenerator,
                    documentRepository = documentRepository,
                    onClick = { clickCount++ },
                    onRename = { renameCount++ },
                    onExport = { exportCount++ },
                    onPdfExport = { pdfExportCount++ },
                    onDelete = { deleteCount++ },
                )
            }
        }

        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithContentDescription("더보기").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("PDF로 내보내기").performClick()
        composeTestRule.waitForIdle()

        assertThat(pdfExportCount).isEqualTo(1)
        assertThat(clickCount).isEqualTo(0)
        assertThat(renameCount).isEqualTo(0)
        assertThat(exportCount).isEqualTo(0)
        assertThat(deleteCount).isEqualTo(0)
    }

    /**
     * LIC-4 보조 검증: `loadDocument` 가 lazy fallback 흐름에서 호출되었는지 coVerify.
     */
    private suspend fun coVerifyLoadDocumentCalled() {
        io.mockk.coVerify(atLeast = 1) {
            documentRepository.loadDocument(sampleItem.sourceUri)
        }
    }

    /**
     * 부분 일치로 텍스트 노드 검출 헬퍼 (LIC-12 용).
     */
    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithSubstringText(
        text: String,
    ) = this.onAllNodes(
        androidx.compose.ui.test.hasText(text, substring = true),
    )
}
