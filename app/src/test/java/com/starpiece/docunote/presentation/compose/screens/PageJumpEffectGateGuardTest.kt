package com.starpiece.docunote.presentation.compose.screens

import android.graphics.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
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
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import io.mockk.mockk
import java.util.concurrent.atomic.AtomicReference
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DOCUNOTE-228 T10 — 점프 effect 측정 게이트·base 분기 봉인 (R4/R5, AC1/AC5).
 *
 * 최초 컴포지션부터 `pageJumpRequest` 가 non-null 인 상태로 실 production [EditorCanvas] 를
 * 단독 호스팅한다(EditorScreenHost 불요 — 채널 자체는 EditorCanvas 파라미터 3종만으로 완결된다).
 *
 * # 2 stage 구성
 *
 * - **stage 0** `(fullW, 0)` — height=0 이므로 소비 effect 의 측정 게이트
 *   (`viewportSize.width<=0 || viewportSize.height<=0`) 가 차단한다. 이 stage 에서:
 *   - (a-1) `onPageJumpHandled` 호출 0 (보류 — clear 아님).
 *   - (a-2) `transformState` 는 IDENTITY 그대로다 — [EditorCanvasTestTags.CONTENT_ANCHOR] 의
 *     root 기준 상대 X (`실측 X − EditorCanvas root X`) 가 IDENTITY 정의(offsetX=0, scale=1)에
 *     따라 0 이어야 한다(진입 fit-whole 중앙 정렬조차 아직 커밋되지 않았음을 증명 — CenterTrigger
 *     effect 도 동일 게이트로 차단된다).
 * - **stage 1** `(fullW, fullH)` — 측정 완료. 이 stage 에서:
 *   - (b) `onPageJumpHandled` 누적 호출이 정확히 1 이다(점프가 실제로 발화).
 *   - (c) 결과 offsetX 가 **초기 가로 중앙 리터럴과 동일**하다 — base 분기
 *     (`userHasTransformed=false` 이므로 `computeInitialTransform` 이 기준) 가 미적용 center 를
 *     선반영함을, `computePageJumpTransform`(신설물, 이 테스트가 검증하는 대상)을 재호출하지
 *     **않고** `ViewportManagerImpl.computeInitialTransform`(기존 SSoT, 본 Stage 이전부터 존재)의
 *     offsetX 로 독립 산출한 fit-whole 좌/우 마진과 실측 [EditorCanvasTestTags.CONTENT_ANCHOR]
 *     좌/우 edge 를 대조해 확인한다(R8 — 검증 대상 함수 재호출 금지).
 *
 * @see EditorCanvasStagedMeasurePlacementTest 동일 staged-hosting 기법의 선례
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class PageJumpEffectGateGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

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

    private val fullW = 2000
    private val fullH = 1400

    @Test
    fun `측정 전 프레임은 점프를 보류하고 측정 완료 후 초기 가로 중앙을 보존한 채 발화한다`() {
        val document = buildTwoPagePortraitA4Document()
        val targetPageId = document.pages[1].id
        val viewportManager = ViewportManagerImpl()
        val pipeline = NoOpRenderingPipeline()
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)
        val dpi = CoordinateSystem.DEFAULT_DPI

        val editorCanvasRootX = AtomicReference<Float>(Float.NaN)
        var handledCount = 0

        // stage 0 = (fullW, 0) — 측정 미완료(height=0) 상태로 최초 컴포지션.
        var stageWidthPx by mutableStateOf(fullW)
        var stageHeightPx by mutableStateOf(0)
        var pageJumpRequest by mutableStateOf<PageId?>(targetPageId)

        composeTestRule.setContent {
            val density = LocalDensity.current
            val wDp: Dp = with(density) { stageWidthPx.toDp() }
            val hDp: Dp = with(density) { stageHeightPx.toDp() }
            Box(modifier = Modifier.requiredSize(width = wDp, height = hDp)) {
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
                    pageJumpRequest = pageJumpRequest,
                    onPageJumpHandled = {
                        handledCount++
                        pageJumpRequest = null
                    },
                    modifier = Modifier
                        .requiredSize(width = wDp, height = hDp)
                        .onGloballyPositioned { coords ->
                            editorCanvasRootX.set(coords.positionInRoot().x)
                        }
                )
            }
        }
        composeTestRule.waitForIdle()

        // (a-1) 측정 전 프레임 — 소비 통지 0 (보류, clear 아님).
        assertThat(handledCount).isEqualTo(0)

        // (a-2) 측정 전 프레임 — transformState 는 IDENTITY 그대로(진입 center 조차 미적용).
        //   CONTENT_ANCHOR 의 root 기준 상대 X 가 IDENTITY 정의(offsetX=0, scale=1)에 따라 0.
        val relativeXBeforeMeasure = measureContentAnchorRelativeX(editorCanvasRootX.get())
        assertThat(relativeXBeforeMeasure.toDouble()).isWithin(1.0).of(0.0)

        // stage 1 = (fullW, fullH) — 측정 완료 전이.
        stageWidthPx = fullW
        stageHeightPx = fullH
        composeTestRule.waitForIdle()

        // (b) 측정 완료 후 — 소비 통지 정확히 1 회(점프 발화).
        assertThat(handledCount).isEqualTo(1)

        // (c) 결과 offsetX == 초기 가로 중앙 리터럴 — computePageJumpTransform(검증 대상)을
        //   재호출하지 않고, 기존 SSoT computeInitialTransform 의 offsetX 로 독립 산출한 fit-whole
        //   좌/우 마진과 실측 CONTENT_ANCHOR 좌/우 edge 를 대조한다(R8).
        val initialEntry = viewportManager.computeInitialTransform(
            document = document,
            viewportSize = IntSize(fullW, fullH),
            dpi = dpi
        )
        val contentWidthPx = viewportManager.computeCumulativeContentWidthPx(document, dpi)
        val px = fullW.toFloat() / 2f
        val expectedLeft = (0f - initialEntry.offsetX) * initialEntry.scale +
            px * (1f - initialEntry.scale)
        val expectedRight = (contentWidthPx - initialEntry.offsetX) * initialEntry.scale +
            px * (1f - initialEntry.scale)

        val (realLeft, realRight) = measureContentAnchorXEdges(editorCanvasRootX.get())
        assertThat(realLeft.toDouble()).isWithin(1.0).of(expectedLeft.toDouble())
        assertThat(realRight.toDouble()).isWithin(1.0).of(expectedRight.toDouble())
    }

    /**
     * [EditorCanvasTestTags.CONTENT_ANCHOR] 노드의 root 기준 상대 X (`localToRoot.x − editorCanvasRootX`).
     */
    private fun measureContentAnchorRelativeX(editorCanvasRootX: Float): Float {
        val coords = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode().layoutInfo.coordinates
        return coords.localToRoot(Offset.Zero).x - editorCanvasRootX
    }

    /**
     * [EditorCanvasTestTags.CONTENT_ANCHOR] 노드의 root 기준 좌/우 edge (실측, `localToRoot`).
     */
    private fun measureContentAnchorXEdges(editorCanvasRootX: Float): Pair<Float, Float> {
        val coords = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode().layoutInfo.coordinates
        val left = coords.localToRoot(Offset.Zero).x
        val right = coords.localToRoot(Offset(coords.size.width.toFloat(), 0f)).x
        return (left - editorCanvasRootX) to (right - editorCanvasRootX)
    }

    /** 2-페이지 portrait A4 문서 — pages[1] 이 점프 대상(pages[0] 과 구분되는 PageId). */
    private fun buildTwoPagePortraitA4Document(): Document {
        val page1 = buildPortraitA4Page()
        val page2 = buildPortraitA4Page()
        return Document(id = DocumentId.generate(), pages = listOf(page1, page2), metadata = null)
    }

    private fun buildPortraitA4Page(): PermanentPage {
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
        return PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize.A4,
                margins = PageMargins.DEFAULT_40MM
            ),
            overlays = emptyList(),
            flow = flow,
            ephemeralPageIds = emptyList()
        )
    }
}
