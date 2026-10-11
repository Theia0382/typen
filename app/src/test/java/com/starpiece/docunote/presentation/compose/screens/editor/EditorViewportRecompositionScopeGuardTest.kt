package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.text.TextContextMenuRequest
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.presentation.compose.screens.components.TextContextMenuTestTags
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTrace

/**
 * 뷰포트 변환이 바뀌는 프레임(pan · pinch · 텍스트 메뉴를 연 채 pan)이 콘텐츠 캔버스 · 편집 화면 루트 · 루트 Scaffold
 * content 를 다시 구성하지 않는다.
 *
 * 콘텐츠 캔버스는 변환을 composition 밖에서 읽는다 — 배율 · 이동 · transformOrigin 은 layer 속성 갱신 블록, padded 치수와
 * content origin 배치는 layout 블록, 가시 페이지 목록 · 현재 페이지는 파생 상태(같은 값이면 무효화하지 않는다), 메뉴의
 * anchor 산출은 메뉴 host 스코프다. 본문이 변환을 값으로 읽으면 pan · pinch 의 프레임마다 그 본문 전체가 다시 구성된다.
 *
 * # 관측 · 측정 창
 *
 * [EditorElementRecompositionScopeGuardTest] 와 같다 — 실 [EditorScreenHost] 조립, 재구성 trace 구간(앱 상수와 독립인
 * 리터럴)의 측정 창 앞뒤 수 차이, 이동 한 번마다 따로 주입 + idle 대기, 창 밖 첫 이동 1 회(touch slop · 제스처 시작) →
 * 창 안 이동 [K] 회. 오라클은 창 안 증가 수 0(수기 리터럴)이다.
 *
 * # 픽스처가 스스로 보이는 전제
 *
 * 가시 페이지 집합 · 현재 페이지가 바뀌는 프레임은 캔버스를 정당하게 다시 구성한다(콘텐츠 재기록 키 · 사이드바 통지).
 * 그래서 한 페이지 문서(가시 페이지 집합 · 현재 페이지가 언제나 그 한 페이지)에서 페이지 안에 머무는 짧은 이동만 쓴다 —
 * [DOCUMENT_PAGE_COUNT] 가 1 임을 테스트가 단언한다.
 *
 * # 대조
 *
 * - 창 안에서 가시 페이지 산출 구간(`Docunote:pageViewports`)이 1 이상 늘어난다 — 변환이 실제로 바뀌었다
 * - 창 전후로 콘텐츠 원점(CONTENT_ANCHOR)의 화면 위치가 달라진다 — pan 이 실제로 화면을 옮겼다
 * - pinch: 창 전후로 콘텐츠 원점 노드의 화면상 폭([PageNavigationGuardHarness.contentAnchorWidth] — layer 배율을 반영한
 *   실측)이 달라진다 — 배율이 실제로 바뀌었다. inner Box 의 semantics 크기는 바깥 modifier(viewport 크기) 기준이라 배율
 *   대조로 쓸 수 없다
 * - 텍스트 메뉴: 창 안에서 메뉴가 열려 있고, 메뉴 항목의 화면 위치가 창 전후로 달라진다 — 메뉴가 pan 을 따라간다
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
class EditorViewportRecompositionScopeGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Before
    fun setUp() {
        ShadowTrace.reset()
    }

    @Test
    fun `손가락 pan 의 프레임은 콘텐츠 캔버스 · 루트 · content 를 다시 구성하지 않는다`() {
        hostOnePageEditor()
        val downAt = pageInterior()

        val anchorBefore = contentAnchorRoot()
        val window = panWindow(downAt)
        val anchorAfter = contentAnchorRoot()

        window.assertTransformChangedAndNoRecomposition()
        assertWithMessage("대조 — 창 전후로 콘텐츠 원점의 화면 위치가 같다(pan 이 화면을 옮기지 않았다)")
            .that(anchorAfter).isNotEqualTo(anchorBefore)
        composeTestRule.onRoot().performTouchInput { up() }
        composeTestRule.waitForIdle()
    }

    @Test
    fun `두 손가락 pinch 의 프레임은 콘텐츠 캔버스를 다시 구성하지 않는다`() {
        hostOnePageEditor()
        val center = pageInterior()

        val widthBefore = PageNavigationGuardHarness.contentAnchorWidth(composeTestRule)
        val before = sectionCounts()
        composeTestRule.onRoot().performTouchInput {
            down(0, center - Offset(PINCH_HALF_SPAN_PX, 0f))
            down(1, center + Offset(PINCH_HALF_SPAN_PX, 0f))
        }
        // 창 밖 — 두 손가락이 slop 을 넘겨 pinch 를 시작한다
        composeTestRule.onRoot().performTouchInput {
            moveBy(0, Offset(-WARM_UP_PX, 0f))
            moveBy(1, Offset(WARM_UP_PX, 0f))
        }
        composeTestRule.waitForIdle()
        val windowStart = sectionCounts()
        repeat(K) {
            composeTestRule.onRoot().performTouchInput {
                moveBy(0, Offset(-STEP_PX, 0f))
                moveBy(1, Offset(STEP_PX, 0f))
            }
            composeTestRule.waitForIdle()
        }
        val windowEnd = sectionCounts()
        val widthAfter = PageNavigationGuardHarness.contentAnchorWidth(composeTestRule)

        Window(before, windowStart, windowEnd).assertTransformChangedAndNoRecomposition()
        assertWithMessage("대조 — 창 전후로 콘텐츠의 화면상 폭이 같다(배율이 바뀌지 않았다)")
            .that(widthAfter).isNotEqualTo(widthBefore)
        composeTestRule.onRoot().performTouchInput {
            up(0)
            up(1)
        }
        composeTestRule.waitForIdle()
    }

    @Test
    fun `텍스트 메뉴를 연 채 pan 하는 프레임은 콘텐츠 캔버스를 다시 구성하지 않는다`() {
        val store = hostOnePageEditor()
        val editorViewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)
        PageNavigationGuardHarness.activateImeSessionByPageTap(composeTestRule)
        editorViewModel.dispatch(
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.ParagraphStart, MoveGranularity.Character))
        )
        repeat(3) {
            editorViewModel.dispatch(
                EditorCommand.ExtendSelection(CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character))
            )
        }
        composeTestRule.waitForIdle()
        assertWithMessage("전제 — 선택이 텍스트 메뉴 요청을 세워야 한다")
            .that(editorViewModel.textContextMenu.request.value).isEqualTo(TextContextMenuRequest.Selection)
        val menuBefore = copyItemPosition()

        val window = panWindow(downAt = pageInterior(), root = { PageNavigationGuardHarness.mainContentRootNode(composeTestRule) })
        val menuAfter = copyItemPosition()

        window.assertTransformChangedAndNoRecomposition(screenScopes = false)
        assertWithMessage("대조 — 창 전후로 텍스트 메뉴의 화면 위치가 같다(메뉴가 pan 을 따라가지 않았다)")
            .that(menuAfter).isNotEqualTo(menuBefore)
        PageNavigationGuardHarness.mainContentRootNode(composeTestRule).performTouchInput { up() }
        composeTestRule.waitForIdle()
    }

    // ==================== 측정 창 ====================

    private class Window(
        val beforeDown: Map<String, Int>,
        val windowStart: Map<String, Int>,
        val windowEnd: Map<String, Int>,
    ) {
        /**
         * @param screenScopes true 면 루트 · content 구간도 0 을 단언한다. 텍스트 메뉴 레그는 메뉴가 루트 상태(선택)와 얽혀
         *   있어 캔버스만 본다 — 이 가드가 겨냥한 것은 캔버스 본문의 변환 읽기다.
         */
        fun assertTransformChangedAndNoRecomposition(screenScopes: Boolean = true) {
            assertWithMessage("대조 — 창 안에서 가시 페이지 산출 구간이 늘지 않았다(변환이 바뀌지 않았다)")
                .that(windowEnd.getValue(PAGE_VIEWPORTS) - windowStart.getValue(PAGE_VIEWPORTS)).isAtLeast(1)
            val names = if (screenScopes) listOf(SCREEN, SCREEN_CONTENT, CANVAS) else listOf(CANVAS)
            val grown = names.associateWith { windowEnd.getValue(it) - windowStart.getValue(it) }
            assertWithMessage("창 안 재구성 구간 증가(구간별) — 변환이 상위 재구성 스코프를 다시 구성했다")
                .that(grown).isEqualTo(names.associateWith { 0 })
        }
    }

    private fun panWindow(
        downAt: Offset,
        root: () -> androidx.compose.ui.test.SemanticsNodeInteraction = { composeTestRule.onRoot() }
    ): Window {
        val beforeDown = sectionCounts()
        root().performTouchInput { down(downAt) }
        root().performTouchInput { moveBy(Offset(0f, -WARM_UP_PX)) }
        composeTestRule.waitForIdle()
        val windowStart = sectionCounts()
        repeat(K) {
            root().performTouchInput { moveBy(Offset(0f, -STEP_PX)) }
            composeTestRule.waitForIdle()
        }
        return Window(beforeDown, windowStart, sectionCounts())
    }

    private fun hostOnePageEditor(): androidx.lifecycle.ViewModelStore {
        val document = PageNavigationGuardHarness.buildStaticDocument(pageCount = DOCUMENT_PAGE_COUNT)
        assertWithMessage("전제 — 가시 페이지 집합 · 현재 페이지가 고정되는 한 페이지 문서")
            .that(document.pages).hasSize(1)
        PageNavigationGuardHarness.startTestKoin(document)
        return PageNavigationGuardHarness.hostEditor(composeTestRule)
    }

    /** 페이지 안쪽 한 점(root px) — 첫 문단(머리 문구) 아래, 페이지 가운데 세로 위쪽. */
    private fun pageInterior(): Offset = Offset(
        PageNavigationGuardHarness.contentAnchorRootX(composeTestRule) + PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f,
        PageNavigationGuardHarness.contentAnchorRootY(composeTestRule) + 400f
    )

    private fun contentAnchorRoot(): Offset = Offset(
        PageNavigationGuardHarness.contentAnchorRootX(composeTestRule),
        PageNavigationGuardHarness.contentAnchorRootY(composeTestRule)
    )

    private fun copyItemPosition(): Offset =
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).fetchSemanticsNode().positionOnScreen

    private fun sectionCounts(): Map<String, Int> {
        val completed = ShadowTrace.getPreviousSections().toList()
        return listOf(SCREEN, SCREEN_CONTENT, CANVAS, PAGE_VIEWPORTS).associateWith { name -> completed.count { it == name } }
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onRoot() =
        PageNavigationGuardHarness.mainContentRootNode(this)

    private companion object {
        const val K = 5
        const val DOCUMENT_PAGE_COUNT = 1

        /** 창 밖 첫 이동 거리(px) — touch slop 을 넘긴다. */
        const val WARM_UP_PX = 30f

        /** 창 안 이동 한 번의 거리(px). 다섯 번 합쳐도 페이지 안에 머문다. */
        const val STEP_PX = 12f

        /** pinch 두 손가락의 중심에서의 반 간격(px). */
        const val PINCH_HALF_SPAN_PX = 100f

        const val SCREEN = "Docunote:composeEditorScreen"
        const val SCREEN_CONTENT = "Docunote:composeEditorScreenContent"
        const val CANVAS = "Docunote:composeEditorCanvas"
        const val PAGE_VIEWPORTS = "Docunote:pageViewports"
    }
}
