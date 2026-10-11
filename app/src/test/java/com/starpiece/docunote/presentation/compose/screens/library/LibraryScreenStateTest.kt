package com.starpiece.docunote.presentation.compose.screens.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.library.LibraryUiState
import com.starpiece.docunote.domain.library.model.LibraryItem
import com.starpiece.docunote.presentation.compose.theme.DocunoteTheme
import io.mockk.every
import io.mockk.mockk
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [LibraryScreenContent] 의 목록 상태 분기(첫 로드 중 · 빈 라이브러리)와 생성 진행 중 카드 열기 차단.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class LibraryScreenStateTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val thumbnailCache: ThumbnailBitmapCache = mockk<ThumbnailBitmapCache>(relaxed = true).also {
        every { it.get(any(), any()) } returns null
    }

    private val item = LibraryItem(id = "id-1", displayName = "보고서", sourceUri = "/x/id-1.dnote", createdAt = 0L, modifiedAt = 0L)

    /** Robolectric 의 0×0 측정을 피하는 태블릿 크기 상자 — LazyVerticalGrid 가 칸을 배치하게 한다. */
    @Composable
    private fun TabletViewport(content: @Composable () -> Unit) {
        Box(modifier = Modifier.size(width = 1280.dp, height = 800.dp)) { content() }
    }

    private fun setContent(uiState: LibraryUiState, openEnabled: Boolean = true, onOpen: (String) -> Unit = {}) {
        composeTestRule.setContent {
            DocunoteTheme {
                TabletViewport {
                    LibraryScreenContent(
                        uiState = uiState,
                        openEnabled = openEnabled,
                        onOpenEditor = onOpen,
                        onCreateDocument = {},
                        onImport = {},
                        onRename = {},
                        onExport = {},
                        onPdfExport = {},
                        onDelete = {},
                        thumbnailCache = thumbnailCache,
                        onEnsureThumbnail = { null },
                    )
                }
            }
        }
    }

    @Test
    fun `G6b - 첫 로드 중에는 진행 표시만 보이고 빈 상태 문구는 없다`() {
        setContent(LibraryUiState.Loading)

        composeTestRule.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)).assertExists()
        assertThat(composeTestRule.onAllNodesWithTextCount("문서가 없습니다")).isEqualTo(0)
    }

    @Test
    fun `G6b 대조 - 로드가 끝난 빈 라이브러리는 빈 상태 문구를 보인다`() {
        setContent(LibraryUiState.Ready(emptyList()))

        assertThat(composeTestRule.onAllNodesWithTextCount("문서가 없습니다")).isEqualTo(1)
        composeTestRule.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)).assertDoesNotExist()
    }

    @Test
    fun `G6c - 생성 진행 중에는 카드를 눌러도 열지 않는다`() {
        val opened = mutableListOf<String>()
        setContent(LibraryUiState.Ready(listOf(item)), openEnabled = false, onOpen = { opened += it })

        composeTestRule.onNodeWithText("보고서").performClick()

        assertThat(opened).isEmpty()
    }

    @Test
    fun `G6c 대조 - 생성 중이 아니면 카드를 눌러 연다`() {
        val opened = mutableListOf<String>()
        setContent(LibraryUiState.Ready(listOf(item)), openEnabled = true, onOpen = { opened += it })

        composeTestRule.onNodeWithText("보고서").performClick()

        assertThat(opened).containsExactly("id-1")
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextCount(text: String): Int =
        onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().size
}
