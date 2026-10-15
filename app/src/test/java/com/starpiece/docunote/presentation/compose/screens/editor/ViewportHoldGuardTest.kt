package com.starpiece.docunote.presentation.compose.screens.editor

import com.starpiece.docunote.presentation.compose.screens.ViewportSkipReason
import com.starpiece.docunote.presentation.compose.screens.ViewportWriteRecorder
import com.starpiece.docunote.presentation.compose.screens.ViewportWriter
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.layout.ViewportAnchor
import com.starpiece.docunote.domain.layout.ViewportHoldAnchor
import com.starpiece.docunote.domain.layout.model.PointEMU
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 페이지 명령(LAYOUT 적용 · 페이지 삭제) 뒤 화면 유지 — 실 [EditorScreenHost] 조립 위
 * ([PageNavigationGuardHarness.hostEditor]) 가드(ADR-0234).
 *
 * # 시나리오
 *
 * 정적 문서 4 장(400 × 900 px, scale 1). 커서는 3 번째 장(index 2), 화면은 맨 위로 pan 해 첫 장이
 * 화면 중앙 · 하이라이트다. 첫 장의 용지를 키우거나 첫 장을 지우면 커서 장의 원점이 옮겨져 커서 추종
 * 계기가 생긴다 — caret 은 화면 밖이라 추종이 일어나면 화면이 커서 장으로 이동한다.
 *
 * 화면 유지 요청(앵커 = 첫 장 page-local (200, 300) px)이 있으면 그 처리의 커서 추종 기록이 화면 유지 요청 미소진
 * 건너뜀(규칙 ⑩)이고 추종 쓰기가 없으며, 화면은 앵커를 중앙에 둔다 — scale 1 에서 화면 중앙의 content y = offsetY + 높이/2 이므로
 * 기대 offsetY = 앵커 페이지 원점 y + 300 − 높이/2(손계산, 주축 pan 밴드 안).
 *
 * # 오라클 규율
 *
 * 기대값은 하네스 고정 기하와 위 식으로 손계산한다 — [com.starpiece.docunote.presentation.rendering
 * .ViewportCalculator.computeAnchorCenteredTransform] 을 불러 기대값을 만들지 않는다.
 *
 * @see PageNavigationGuardHarness
 * @see UndoRevealGuardTest
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
class ViewportHoldGuardTest : com.starpiece.docunote.BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val recorder = ViewportWriteRecorder()

    private val anchorXPx = 200L
    private val anchorYPx = 300L

    private fun contentAnchorRootY(): Float = PageNavigationGuardHarness.contentAnchorRootY(composeTestRule)

    private fun panToTop(viewportRect: Rect) {
        val touchX = viewportRect.left + PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f
        composeTestRule.onRoot().performTouchInput {
            swipe(
                start = Offset(touchX, viewportRect.top + 20f),
                end = Offset(touchX, viewportRect.top + 20f + 5_000f),
                durationMillis = 300
            )
        }
        composeTestRule.waitForIdle()
    }

    private data class Scenario(
        val editorViewModel: EditorViewModel,
        val viewportRect: Rect,
        val document: Document,
        val cursor: Cursor
    )

    /** 4 장 문서 · 커서 3 번째 장 · 화면 맨 위(첫 장 하이라이트). */
    private fun setUpScenario(): Scenario {
        val document = PageNavigationGuardHarness.buildStaticDocument(4)
        PageNavigationGuardHarness.startTestKoin(document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, viewportWriteObserver = recorder)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val viewportRect = PageNavigationGuardHarness.measureViewportRect(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(viewportRect)

        val page2 = document.pages[2] as PermanentPage
        val cursor = Cursor(paragraphId = page2.flow.paragraphs.first().id, charOffset = 0)
        editorViewModel.setDocument(document, cursor, Selection.collapsed(cursor))
        composeTestRule.waitForIdle()
        panToTop(viewportRect)

        assertWithMessage("전제 — 화면 맨 위에서 하이라이트는 첫 장이다")
            .that(editorViewModel.highlightedPageId.value).isEqualTo(document.pages[0].id)
        assertWithMessage("전제 — 화면 맨 위 rootY(첫 장 위 끝이 화면 세로 중앙)")
            .that(contentAnchorRootY().toDouble()).isWithin(1.0).of((viewportRect.top + viewportRect.height / 2f).toDouble())
        return Scenario(editorViewModel, viewportRect, document, cursor)
    }

    private fun firstPageAnchor(document: Document): ViewportHoldAnchor = ViewportHoldAnchor(
        page = ViewportAnchor(
            pageId = document.pages[0].id,
            pageIndex = 0,
            point = PointEMU(anchorXPx * PageNavigationGuardHarness.EMU_PER_PX, anchorYPx * PageNavigationGuardHarness.EMU_PER_PX)
        ),
        text = null
    )

    /** 첫 장 용지 높이를 900 → 1,800 px 로 — 뒤 장 원점이 900 px 내려간다. */
    private fun tallerFirstPage(document: Document): Pair<PageSettings, PageSettings> {
        val base = (document.pages[0] as PermanentPage).pageSettings
        val taller = PageSettings(
            pageSize = PageSize(widthEmu = base.pageSize.widthEmu, heightEmu = base.pageSize.heightEmu * 2),
            margins = base.margins
        )
        return base to taller
    }

    private fun followWriteCount(): Int = recorder.wrote(ViewportWriter.CARET_FOLLOW).size

    /** 커서 추종이 화면 유지 요청 미소진(규칙 ⑩)으로 건너뛴 기록 수. */
    private fun followHoldSkipCount(): Int =
        recorder.skipped(ViewportWriter.CARET_FOLLOW).count { it.reason == ViewportSkipReason.FOLLOW_HOLD_PENDING }

    @Test
    fun `LAYOUT 적용 뒤 화면 유지 요청이 있으면 추종하지 않고 앵커를 화면 중앙에 둔다`() {
        val (editorViewModel, viewportRect, document, cursor) = setUpScenario()
        val (base, taller) = tallerFirstPage(document)

        recorder.clear()
        editorViewModel.applyPageSettingsToCurrentPage(base, taller, viewportHold = firstPageAnchor(document))
        composeTestRule.waitForIdle()

        assertWithMessage("전제 — 첫 장에 적용됐다")
            .that((editorViewModel.document.value.pages[0] as PermanentPage).pageSettings).isEqualTo(taller)
        assertWithMessage("커서는 움직이지 않는다").that(editorViewModel.cursor.value).isEqualTo(cursor)
        assertWithMessage("화면 유지 처리의 커서 추종은 규칙 ⑩ 으로 건너뛴다").that(followHoldSkipCount()).isEqualTo(1)
        assertWithMessage("화면 유지 처리에 추종 쓰기가 없어야 한다").that(followWriteCount()).isEqualTo(0)
        val expectedOffsetY = 0f + anchorYPx - viewportRect.height / 2f
        val expectedRootY = viewportRect.top - expectedOffsetY
        assertWithMessage("앵커(첫 장 y 300 px)가 화면 중앙")
            .that(contentAnchorRootY().toDouble()).isWithin(1.0).of(expectedRootY.toDouble())
        assertWithMessage("요청이 소진됐다").that(editorViewModel.viewportHoldRequest.value).isNull()
    }

    /** 대조 — 같은 적용을 화면 유지 요청 없이 하면 커서 장 원점 이동으로 추종이 일어난다. */
    @Test
    fun `LAYOUT 적용에 화면 유지 요청이 없으면 커서 추종이 일어난다`() {
        val (editorViewModel, _, document, _) = setUpScenario()
        val (base, taller) = tallerFirstPage(document)

        recorder.clear()
        editorViewModel.applyPageSettingsToCurrentPage(base, taller)
        composeTestRule.waitForIdle()

        assertWithMessage("요청 없는 적용은 추종 쓰기를 남긴다").that(followWriteCount()).isGreaterThan(0)
    }

    @Test
    fun `페이지 삭제 뒤 화면 유지 요청이 있으면 커서를 지키고 삭제한 슬롯을 화면 중앙에 둔다`() {
        val (editorViewModel, viewportRect, document, cursor) = setUpScenario()

        recorder.clear()
        editorViewModel.deletePage(document.pages[0].id, firstPageAnchor(document))
        composeTestRule.waitForIdle()

        val after = editorViewModel.document.value
        assertWithMessage("전제 — 첫 장이 지워졌다").that(after.pages.map { it.id })
            .containsExactly(document.pages[1].id, document.pages[2].id, document.pages[3].id).inOrder()
        assertWithMessage("커서는 지워지지 않은 장에 그대로 남는다").that(editorViewModel.cursor.value).isEqualTo(cursor)
        assertWithMessage("화면 유지 처리의 커서 추종은 규칙 ⑩ 으로 건너뛴다").that(followHoldSkipCount()).isEqualTo(1)
        assertWithMessage("화면 유지 처리에 추종 쓰기가 없어야 한다").that(followWriteCount()).isEqualTo(0)
        // 앵커 페이지가 사라져 평탄 순번 0 — 슬롯을 승계한 장(원래 2 번째 장, 원점 y 0) — 의 y 300 px 가 중앙.
        val expectedOffsetY = 0f + anchorYPx - viewportRect.height / 2f
        val expectedRootY = viewportRect.top - expectedOffsetY
        assertWithMessage("삭제한 슬롯(승계 장 y 300 px)이 화면 중앙")
            .that(contentAnchorRootY().toDouble()).isWithin(1.0).of(expectedRootY.toDouble())
    }
}
