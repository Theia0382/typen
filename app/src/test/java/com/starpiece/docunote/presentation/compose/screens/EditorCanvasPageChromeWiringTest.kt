package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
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
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import com.starpiece.docunote.presentation.rendering.fixtures.NoOpRenderingPipeline
import com.starpiece.docunote.testing.compose.isDrawInvalidationIsolationElement
import io.mockk.mockk
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 편집 캔버스의 페이지 chrome 레이어([EditorCanvasTestTags.PAGE_CHROME]) 결선 — 페이지 그림자 · 테두리를 그리는
 * 화면 전용 레이어가 graphicsLayer inner Box 안에서 content Canvas 보다 **앞**(아래 합성)에 놓이고, content Canvas 와
 * 같은 draw 무효화 격리 원소를 가진다.
 *
 * # 무엇을 재는가
 *
 * - **합성 순서**: inner Box([EditorCanvasTestTags.GRAPHICS_LAYER_BOX])의 미병합 semantics 자식 순서에서
 *   `PAGE_CHROME` → `CONTENT_CANVAS` → `CONTENT_ANCHOR` 다. Box 자식은 선언 순서대로 그려지므로(zIndex 없음) 이 순서가
 *   곧 그림자 · 테두리가 흰 용지 · 내용 아래, sub-Box 의 dim · 선택 · 핸들 · caret 아래에 놓인다는 뜻이다.
 * - **격리**: `PAGE_CHROME` 노드의 modifier 원소에 격리 원소가 있다 — 타입 판별은 단일 정의처
 *   [isDrawInvalidationIsolationElement], 전 인자 identity 는 원소 값 동치 `Modifier.graphicsLayer()`
 *   (main 렌더 Canvas 의 [EditorCanvasDrawIsolationGuardTest] 와 같은 양성 봉인).
 *
 * # fixture — 실 [EditorCanvas] 직접 호스팅
 *
 * [EditorCanvasDrawIsolationGuardTest] 조립 양식(파일 로컬 재조립)을 따른다. 페이지 chrome 레이어는 InputMode 와
 * 무관하게 항상 배치된다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class EditorCanvasPageChromeWiringTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun page_chrome_layer_precedes_content_canvas_and_owns_isolation_element() {
        hostEditorCanvas()

        val childTags = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.GRAPHICS_LAYER_BOX, useUnmergedTree = true)
            .fetchSemanticsNode()
            .children
            .mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }
        val chromeIndex = childTags.indexOf(EditorCanvasTestTags.PAGE_CHROME)
        val contentIndex = childTags.indexOf(EditorCanvasTestTags.CONTENT_CANVAS)
        val anchorIndex = childTags.indexOf(EditorCanvasTestTags.CONTENT_ANCHOR)
        assertWithMessage("inner Box 자식 태그 $childTags 에 페이지 chrome 레이어가 있어야 한다").that(chromeIndex).isAtLeast(0)
        assertWithMessage("inner Box 자식 태그 $childTags 에 content Canvas 가 있어야 한다").that(contentIndex).isAtLeast(0)
        assertWithMessage("inner Box 자식 태그 $childTags 에 content-anchored sub-Box 가 있어야 한다").that(anchorIndex).isAtLeast(0)
        assertWithMessage("페이지 chrome 레이어는 content Canvas 보다 앞(아래)이다 — $childTags")
            .that(chromeIndex).isLessThan(contentIndex)
        assertWithMessage("content-anchored sub-Box 는 content Canvas 보다 뒤(위)다 — $childTags")
            .that(anchorIndex).isGreaterThan(contentIndex)

        val chromeModifiers = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.PAGE_CHROME, useUnmergedTree = true)
            .fetchSemanticsNode()
            .layoutInfo
            .getModifierInfo()
        assertWithMessage("페이지 chrome 레이어의 격리 원소 (타입 판별)")
            .that(chromeModifiers.any { it.isDrawInvalidationIsolationElement() }).isTrue()
        assertWithMessage("페이지 chrome 레이어의 격리 원소는 전 인자 identity 다 (값 동치)")
            .that(chromeModifiers.map { it.modifier }.contains(Modifier.graphicsLayer())).isTrue()
    }

    private fun hostEditorCanvas() {
        val document = buildSinglePagePortraitA4Document()
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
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
                    viewportCalculatorFor = { viewportManager },
                    inputCoordinateResolverFor = { viewportManager },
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
    }

    private fun buildSinglePagePortraitA4Document(): Document {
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
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize.A4,
                margins = PageMargins.DEFAULT_40MM
            ),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
    }
}
