package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.textLength
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.isMoveCursorCoordinateUnresolvable
import com.starpiece.docunote.presentation.compose.screens.components.TextContextMenuTestTags
import com.starpiece.docunote.presentation.compose.screens.layers.SelectionLayerTestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 페이지 안 contentArea 밖(하단 여백 띠) tap — 히트는 성립하되 텍스트로는 해상되지 않는
 * 갈래에서, 활성 텍스트 selection 이 Document 순서 시작점으로 접히는지 실 [EditorScreenHost]
 * 호스팅 + 실 [EditorViewModel] 오라클로
 * 확인한다(editor Spec §24.5 '여백 tap' 행 ②).
 *
 * @see PageNavigationGuardHarness
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
class PageMarginBandTapCollapseGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /** "page1"(5자) 전체를 문자 단위로 확장한다 — 실제 Home + Shift+→ 반복과 동형. */
    private fun establishSelection(editorViewModel: EditorViewModel) {
        editorViewModel.dispatch(
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.ParagraphStart, MoveGranularity.Character))
        )
        repeat(5) {
            editorViewModel.dispatch(
                EditorCommand.ExtendSelection(CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character))
            )
        }
    }

    @Test
    fun `tap on the bottom margin band collapses the active selection to its Document order start instead of the tapped point`() {
        val document = PageNavigationGuardHarness.buildStaticDocumentWithBottomMargin(pageCount = 2, bottomMarginPx = 100f)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)
        // 초기 배치 = 첫 page 세로 중앙: scale 1 에서 content 원점 root Y = viewportTop + (viewportHeight − 900)/2.
        val expectedEntryAnchorY =
            viewportRect.top + (viewportRect.height - PageNavigationGuardHarness.PAGE_HEIGHT_PX) / 2f
        assertWithMessage(
            "전제 — 초기 배치가 첫 page 세로 중앙이 아니다(anchorY=" +
                "${PageNavigationGuardHarness.contentAnchorRootY(composeTestRule)}, 기대=$expectedEntryAnchorY)"
        )
            .that(PageNavigationGuardHarness.contentAnchorRootY(composeTestRule).toDouble())
            .isWithin(1.0).of(expectedEntryAnchorY.toDouble())

        val firstParagraphId = (editorViewModel.document.value.pages.first() as PermanentPage)
            .flow.paragraphs.first().id

        establishSelection(editorViewModel)
        composeTestRule.waitForIdle()
        assertWithMessage("사전조건 — selection 이 성립해야 한다(비-collapsed)")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()
        composeTestRule.onNodeWithTag(SelectionLayerTestTags.SELECTION_CANVAS).assertExists()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertExists()

        // 페이지 사각형 밖(좌우 회색)은 세션 종료 tap 이므로(editor Spec §18.8·§24.5) 실측
        //   페이지 사각형 좌변(contentAnchorRootX)을 기준으로 앵커한다.
        val tapX = PageNavigationGuardHarness.contentAnchorRootX(composeTestRule) +
            PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f
        val tapRootY = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule) + 900f - 50f
        assertWithMessage(
            "전제 — tap 좌표가 viewport 밖이다(tapRootY=$tapRootY, viewport=" +
                "${viewportRect.top}..${viewportRect.bottom})"
        ).that(tapRootY >= viewportRect.top && tapRootY < viewportRect.bottom).isTrue()
        val copyItemBounds = composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM)
            .fetchSemanticsNode().boundsInRoot
        assertWithMessage(
            "전제 — tap 점이 텍스트 메뉴 팝업 rect 안에 있다(popup=$copyItemBounds, " +
                "tap=($tapX,$tapRootY))"
        ).that(copyItemBounds.contains(Offset(tapX, tapRootY))).isFalse()

        PageNavigationGuardHarness.mainContentRootNode(composeTestRule)
            .performTouchInput { click(Offset(tapX, tapRootY)) }
        composeTestRule.waitForIdle()

        val outcome = editorViewModel.lastOutcome.value
        assertWithMessage("전제 — tap 이 MoveCursor(Coordinate) 미해상 NoOp 을 내지 못했다(outcome=$outcome)")
            .that(outcome.isMoveCursorCoordinateUnresolvable()).isTrue()

        assertWithMessage("탭 뒤 cursor 가 selection 의 Document 순서 시작점에 착지해야 한다")
            .that(editorViewModel.cursor.value).isEqualTo(Cursor(firstParagraphId, 0))
        assertWithMessage("탭 뒤 selection 이 collapse 되어야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isTrue()
        composeTestRule.onNodeWithTag(SelectionLayerTestTags.SELECTION_CANVAS).assertDoesNotExist()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertDoesNotExist()
    }

    /**
     * 페이지를 걸친 선택 뒤 첫 페이지 하단 여백 띠 tap — 커서가 선택의 Document 순서 시작점(첫 페이지
     * 첫 단락)에 착지하고, 이어 연 삭제 확인 문면이 "1 페이지" 를 지목한다.
     *
     * 삭제 대상은 커서가 아니라 사이드바 하이라이트 페이지다(ADR-0233) — 이 하네스에서 화면은 첫 페이지에
     * 머무르므로 하이라이트도 1 페이지다. 따라서 대상 번호 단언은 접기 착지를 판별하지 않는다(커서가 어디에
     * 착지해도 1 이다). 접기 착지는 같은 테스트의 커서 단언이 맡고, 번호 단언은 "탭으로 화면이 움직이지
     * 않아 대화상자가 보이는 페이지를 지목한다" 는 연결을 본다.
     */
    @Test
    fun `tap on the first page bottom margin band after a cross-page selection targets the first page for delete confirmation`() {
        val document = PageNavigationGuardHarness.buildOverflowingDocumentWithBottomMargin(100f)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        val loaded = editorViewModel.document.value
        val page0 = loaded.pages[0] as PermanentPage
        assertWithMessage(
            "전제 — buildOverflowingDocumentWithBottomMargin 가 오버플로 자식을 만들지 못했다(자식 수=" +
                "${page0.ephemeralPageIds.size})"
        ).that(page0.ephemeralPageIds).isNotEmpty()

        val paragraphs = page0.flow.paragraphs
        val firstParagraph = paragraphs.first()
        val lastParagraph = paragraphs.last()
        val lastLength = lastParagraph.textLength()
        assertWithMessage("전제 — 마지막 단락이 비어 있어 비-collapsed 선택을 만들 수 없다")
            .that(lastLength).isGreaterThan(0)

        val firstCursor = Cursor(firstParagraph.id, 0)
        val lastCursor = Cursor(lastParagraph.id, lastLength)
        editorViewModel.setDocument(loaded, lastCursor, Selection(anchor = firstCursor, focus = lastCursor))
        composeTestRule.waitForIdle()

        assertWithMessage("전제 — 주입 직후 selection 이 비-collapsed 여야 한다")
            .that(editorViewModel.selection.value.isCollapsed).isFalse()
        assertWithMessage("전제 — 접기 전 삭제 대상(하이라이트) 페이지 번호가 1(첫 페이지)이어야 한다")
            .that(editorViewModel.deletePageTarget.value?.pageNumber).isEqualTo(1)

        // 페이지 사각형 밖(좌우 회색)은 세션 종료 tap 이므로(editor Spec §18.8·§24.5) 실측
        //   페이지 사각형 좌변(contentAnchorRootX)을 기준으로 앵커한다.
        val tapX = PageNavigationGuardHarness.contentAnchorRootX(composeTestRule) +
            PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f
        val tapRootY = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule) + 900f - 50f
        assertWithMessage(
            "전제 — tap 좌표가 viewport 밖이다(tapRootY=$tapRootY, viewport=" +
                "${viewportRect.top}..${viewportRect.bottom})"
        ).that(tapRootY >= viewportRect.top && tapRootY < viewportRect.bottom).isTrue()

        PageNavigationGuardHarness.mainContentRootNode(composeTestRule)
            .performTouchInput { click(Offset(tapX, tapRootY)) }
        composeTestRule.waitForIdle()

        val outcome = editorViewModel.lastOutcome.value
        assertWithMessage("전제 — tap 이 MoveCursor(Coordinate) 미해상 NoOp 을 내지 못했다(outcome=$outcome)")
            .that(outcome.isMoveCursorCoordinateUnresolvable()).isTrue()

        assertWithMessage("탭 뒤 cursor 가 selection 의 Document 순서 시작점(첫 페이지 첫 단락)에 착지해야 한다")
            .that(editorViewModel.cursor.value).isEqualTo(firstCursor)

        assertWithMessage("탭 뒤 삭제 대상(하이라이트) 페이지 번호가 1(첫 페이지)로 유지돼야 한다")
            .that(editorViewModel.deletePageTarget.value?.pageNumber).isEqualTo(1)

        composeTestRule.onNodeWithContentDescription("삽입").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("페이지 삭제").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNode(
            SemanticsMatcher("삭제 확인 문면이 \"1 페이지를\" 로 시작") { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.startsWith("1 페이지를") } == true
            }
        ).assertExists()
    }
}
