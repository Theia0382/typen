package com.starpiece.typen.presentation.compose.screens.editor

import com.starpiece.typen.document.Emu
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.presentation.compose.screens.ViewportWriteDetail
import com.starpiece.typen.presentation.compose.screens.ViewportWriteRecorder
import com.starpiece.typen.presentation.compose.screens.ViewportWriter
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.presentation.compose.screens.PageThumbnailPanelTestTags
import com.starpiece.typen.presentation.compose.toolbar.LayoutTabTestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 페이지 단위 명령(페이지 삭제 · LAYOUT 적용)이 사이드바 하이라이트 페이지에 작용하는지 — 실
 * [EditorScreenHost] 조립 위([PageNavigationGuardHarness.hostEditor]) 화면 결선 가드(ADR-0233 ·
 * ADR-0234).
 *
 * # 시나리오
 *
 * 정적 문서 3 장(400 × 900 px, 여백 0, 장마다 문단 "pageN"). 설치 직후 커서는 첫 장 첫 문단 offset 0
 * 이다. 사이드바 썸네일 3 을 눌러 셋째 장을 화면 중앙(하이라이트)에 두면, 커서 장(첫 장)과 하이라이트
 * 장(셋째 장)이 갈린다 — 대상이 커서 기준이면 첫 장이, 하이라이트 기준이면 셋째 장이 작용 대상이다.
 *
 * - 삭제: INSERT 탭 "페이지 삭제" → 확인 대화상자 문면이 "3 페이지를" 로 시작하고, 확인하면 셋째 장만
 *   지워지며 커서는 그대로다. 화면 유지 요청이 실렸는지는 편집 캔버스의 화면 유지 writer 기록(page 앵커)으로
 *   본다(삭제는 page 앵커만 싣는다) — 앵커 provider 상향 등록과 호출부 결선이 끊기면 요청이 없어 기록이
 *   남지 않는다.
 * - LAYOUT: 용지 크기 "A5" → 셋째 장만 148 × 210 mm(5,328,000 × 7,560,000 EMU, 1 mm = 36,000 EMU)로
 *   바뀌고 커서는 그대로다. 화면 중앙(셋째 장 가운데 — 여백 0 이라 텍스트 적중 게이트 안)은 내용 앵커로
 *   잡히므로 화면 유지 기록이 내용 앵커로 남는다.
 *
 * 기대 페이지 번호 · 크기는 하네스 고정 기하에서 손으로 정한 리터럴이다.
 *
 * @see ViewportHoldGuardTest
 * @see PageNavigationGuardHarness
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
class PageCommandHighlightTargetGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val recorder = ViewportWriteRecorder()

    /** 3 장 문서를 띄우고 썸네일 3 으로 셋째 장을 하이라이트한다 — 커서는 첫 장에 남는다. */
    private fun hostAndHighlightThirdPage(): EditorViewModel {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(3))
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, viewportWriteObserver = recorder)
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        val pages = editorViewModel.document.value.pages

        assertWithMessage("전제 — 설치 직후 커서는 첫 장 첫 문단이다")
            .that(editorViewModel.cursor.value.paragraphId)
            .isEqualTo((pages[0] as PermanentPage).flow.paragraphs.first().id)

        composeTestRule.onNodeWithTag(PageThumbnailPanelTestTags.ITEM_PREFIX + "3").performClick()
        composeTestRule.waitForIdle()

        assertWithMessage("썸네일 3 을 누르면 화면이 ViewModel 에 셋째 장을 하이라이트로 통지한다")
            .that(editorViewModel.highlightedPageId.value).isEqualTo(pages[2].id)
        return editorViewModel
    }

    /** 화면 유지 writer 가 쓴 기록마다 내용 앵커로 해상됐는가. */
    private fun holdTextAnchors(): List<Boolean> =
        recorder.wrote(ViewportWriter.VIEWPORT_HOLD).map { (it.detail as ViewportWriteDetail.ViewportHold).textAnchor }

    @Test
    fun `페이지 삭제는 하이라이트 페이지를 대화상자에 지목하고 확인하면 그 페이지를 지운다`() {
        val editorViewModel = hostAndHighlightThirdPage()
        val before = editorViewModel.document.value.pages.map { it.id }
        val cursorBefore = editorViewModel.cursor.value

        recorder.clear()
        composeTestRule.onNodeWithContentDescription("삽입").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("페이지 삭제").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNode(
            SemanticsMatcher("삭제 확인 문면이 \"3 페이지를\" 로 시작") { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text.startsWith("3 페이지를") } == true
            }
        ).assertExists()

        composeTestRule.onNodeWithText("삭제").performClick()
        composeTestRule.waitForIdle()

        assertWithMessage("확인한 삭제는 셋째 장만 지운다")
            .that(editorViewModel.document.value.pages.map { it.id })
            .containsExactly(before[0], before[1]).inOrder()
        assertWithMessage("커서는 지워지지 않은 첫 장에 그대로 남는다")
            .that(editorViewModel.cursor.value).isEqualTo(cursorBefore)
        val holds = holdTextAnchors()
        assertWithMessage("삭제는 page 앵커만 실은 화면 유지 요청을 한 번 낸다(내용 앵커 여부=$holds)")
            .that(holds).containsExactly(false)
    }

    @Test
    fun `LAYOUT 용지 변경은 하이라이트 페이지에만 적용되고 화면 유지는 내용 앵커로 배치된다`() {
        val editorViewModel = hostAndHighlightThirdPage()
        val cursorBefore = editorViewModel.cursor.value
        val portrait = PageSize(widthEmu = Emu(400L * PageNavigationGuardHarness.EMU_PER_PX), heightEmu = Emu(900L * PageNavigationGuardHarness.EMU_PER_PX))
        val a5 = PageSize(widthEmu = Emu(5_328_000L), heightEmu = Emu(7_560_000L))

        recorder.clear()
        composeTestRule.onNodeWithContentDescription("레이아웃").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ANCHOR).performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(LayoutTabTestTags.PAGE_SIZE_ITEM_PREFIX + "A5").performClick()
        composeTestRule.waitForIdle()

        val pages = editorViewModel.document.value.pages
        assertWithMessage("페이지 수는 그대로다").that(pages).hasSize(3)
        assertWithMessage("하이라이트(셋째 장)만 A5 가 된다")
            .that((pages[2] as PermanentPage).pageSettings.pageSize).isEqualTo(a5)
        assertWithMessage("커서 장(첫 장)은 그대로다")
            .that((pages[0] as PermanentPage).pageSettings.pageSize).isEqualTo(portrait)
        assertWithMessage("둘째 장은 그대로다")
            .that((pages[1] as PermanentPage).pageSettings.pageSize).isEqualTo(portrait)
        assertWithMessage("커서는 움직이지 않는다").that(editorViewModel.cursor.value).isEqualTo(cursorBefore)
        val holds = holdTextAnchors()
        assertWithMessage("LAYOUT 적용은 내용 앵커로 화면 유지를 배치한다(내용 앵커 여부=$holds)")
            .that(holds).containsExactly(true)
    }
}
