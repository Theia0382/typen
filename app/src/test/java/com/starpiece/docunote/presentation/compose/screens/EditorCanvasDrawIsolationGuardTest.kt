package com.starpiece.docunote.presentation.compose.screens

import android.graphics.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import io.mockk.mockk
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * main 렌더 [androidx.compose.foundation.Canvas]([EditorCanvasTestTags.CONTENT_CANVAS])가 draw
 * 무효화 격리 원소를 실노드로 보유함을 봉인하는 광역 측 구조 가드(AC4).
 *
 * # 판별자 — caret 측 반전 가드와 같은 `modifier` 축, 다른 판별 방식
 *
 * `ModifierInfo.extra != null` 은 비판별(plain 노드도 보고)이므로 채택하지 않는다.
 * `getModifierInfo().map { it.modifier }.contains(Modifier.graphicsLayer())` (원소 값 동치)를
 * 판별자로 쓴다 — 본 가드는 **양성** 단언(원소가 있다)이므로 값 동치가 "원소 존재 ∧ 전 인자
 * identity" 를 한 번에 봉인하는 강점이 된다(정변환 인자 봉인의 소유자는 본 가드다). caret 측은
 * 음성 단언(원소가 없다)이라 값 동치로는 비-identity 부여가 통과해 판별이 헐거워지므로 원소
 * **타입** 축을 쓴다 — `extra` 비판별 실측 근거와 판별자 채택 근거는
 * [CursorLayerIsolationAbsenceGuardTest] KDoc 참조.
 *
 * # 봉인 범위 — 구조 한정(R11)
 *
 * 본 가드가 봉인하는 것은 **구조**(격리 원소의 실노드 잔존 + 전 인자 identity)다 — 실효(오버레이
 * 조작 중 재렌더율 감소)의 1차 판정 근거는 실기기 configurePaint 발화율 사전/사후 대조다.
 *
 * # fixture — 실 [EditorCanvas] 직접 호스팅
 *
 * [EditorCanvasRealHostingPlacementTest] 조립 양식(파일 로컬 재조립, private 헬퍼 추출 금지)을
 * 재사용한다. `cursor`/`layoutEngine` 은 기본 null 로 두어 caret 을 자연 회피한다 — main
 * 렌더 Canvas 는 InputMode 분기와 무관하게 항상 배치되므로 이 fixture 최소 구성으로 충분하다.
 *
 * # 재현 절차 (판별력 유효성 확인)
 *
 * [EditorCanvas] main 렌더 Canvas 의 `drawInvalidationIsolation()` 호출 **1행만** 제거 → 본
 * 가드 재실행 → FAIL (fixture 자가 단언은 PASS 를 유지한 채 판별 단언만 `expected to be true`
 * 로 실패해야 한다). 이때 `git diff -- app/src/main` 이 그 1행 외의 변경을 보이면 채록은
 * 무효다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class EditorCanvasDrawIsolationGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /**
     * 페이지 본문 draw 를 수행하지 않는 no-op [RenderingPipeline] — 본 가드는 격리 원소의
     * 실노드 잔존만 측정하므로 실제 glyph draw 는 불필요하다.
     */
    private class NoOpRenderingPipeline : RenderingPipeline {
        override fun renderPage(
            canvas: Canvas,
            document: Document,
            page: Page,
            mediaContext: RenderMediaContext
        ) { /* no-op */ }

        override fun renderDocument(
            document: Document,
            mediaContext: RenderMediaContext,
            onPageBegin: (page: Page, pageIndex: Int) -> Canvas,
            onPageEnd: (page: Page, pageIndex: Int) -> Unit
        ) { /* no-op */ }

        override fun renderViewport(
            canvas: Canvas,
            document: Document,
            viewportPages: List<PageViewport>,
            mediaContext: RenderMediaContext,
            skipElementIds: Set<com.starpiece.docunote.domain.document.model.ElementId>
        ) { /* no-op */ }

        override fun invalidateAllCaches() { /* no-op */ }
    }

    @Test
    fun content_canvas_owns_invalidation_isolation_element() {
        val document = buildSinglePagePortraitA4Document()
        val viewportManager = ViewportManagerImpl()
        val pipeline = NoOpRenderingPipeline()
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)
        val viewportWidth = 2000
        val viewportHeight = 1400

        composeTestRule.setContent {
            val density = LocalDensity.current
            Box(
                modifier = Modifier.requiredSize(
                    width = with(density) { viewportWidth.toDp() },
                    height = with(density) { viewportHeight.toDp() }
                )
            ) {
                EditorCanvas(
                    document = document,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = pipeline,
                    viewportCalculator = viewportManager,
                    inputCoordinateResolver = viewportManager,
                    positionCalculator = positionCalculator,
                    handwritingViewModel = null,
                    cursor = null,
                    editorViewModel = null,
                    layoutEngine = null,
                    shapeViewModel = null,
                    imageViewModel = null,
                    elementControllers = null,
                    shapeRenderer = null,
                    imageRenderer = null,
                    modifier = Modifier.requiredSize(
                        width = with(density) { viewportWidth.toDp() },
                        height = with(density) { viewportHeight.toDp() }
                    )
                )
            }
        }
        composeTestRule.waitForIdle()

        // fixture 자가 단언 — main 렌더 Canvas 가 실제 배치됐다.
        composeTestRule.onNodeWithTag(EditorCanvasTestTags.CONTENT_CANVAS).assertExists()

        // 판별 단언 — 격리 원소(원소 값 동치)의 실노드 잔존.
        val ownsIsolationElement = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.CONTENT_CANVAS)
            .fetchSemanticsNode()
            .layoutInfo
            .getModifierInfo()
            .map { it.modifier }
            .contains(Modifier.graphicsLayer())
        assertThat(ownsIsolationElement).isTrue()
    }

    // ==============================
    // Fixture (EditorCanvasRealHostingPlacementTest 와 동일 패턴)
    // ==============================

    private fun buildSinglePagePortraitA4Document(
        id: DocumentId = DocumentId.generate()
    ): Document {
        val run = Run(
            id = RunId.generate(),
            text = "",
            format = SimpleTextFormat().toTextFormat()
        )
        val paragraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(run)
        )
        val flow = TextFlow(paragraphs = listOf(paragraph))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize.A4,
                margins = PageMargins.DEFAULT_40MM
            ),
            overlays = emptyList(),
            flow = flow,
            ephemeralPageIds = emptyList()
        )
        return Document(
            id = id,
            pages = listOf(page),
            metadata = null
        )
    }
}
