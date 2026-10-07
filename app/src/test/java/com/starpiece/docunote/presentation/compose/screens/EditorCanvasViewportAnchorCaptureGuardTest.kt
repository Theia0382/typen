package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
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
import com.starpiece.docunote.domain.layout.ViewportAnchor
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import com.starpiece.docunote.presentation.rendering.fixtures.NoOpRenderingPipeline
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.mockk.mockk
import kotlin.math.abs
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 실 production [EditorCanvas] 를 직접 호스팅하여 이탈 캡처 효과(`ON_PAUSE` · composition 이탈)의
 * 판정 결과 통지([EditorCanvas] 의 `onViewportAnchorCaptured`)를 봉인한다.
 *
 * 오라클은 F5(A4 세로 5장, 사방 914,400 EMU 여백) 문서 위에서 [ViewportManagerImpl
 * .computePageJumpTransform] 이 점프 대상 페이지를 세로 정중앙에 두는 결과를 손 계산한
 * 독립값이다(대상 페이지 중앙 = 페이지 폭/높이의 절반) — [ViewportAnchorCaptureDecision] 자체를
 * 재호출해 기대값을 만들지 않는다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class EditorCanvasViewportAnchorCaptureGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val fullW = 2000
    private val fullH = 1400

    private fun buildF5AnchorForPageTwo(document: Document): ViewportAnchor = ViewportAnchor(
        pageId = document.pages[2].id,
        pageIndex = 2,
        point = PointEMU(3_780_000L, 2_000_000L)
    )

    private fun assertIsPageThreeCenterAnchor(anchor: ViewportAnchor?, targetPageId: PageId) {
        assertWithMessage("캡처된 앵커가 null 이다").that(anchor).isNotNull()
        assertThat(anchor!!.pageId).isEqualTo(targetPageId)
        assertThat(anchor.pageIndex).isEqualTo(3)
        assertWithMessage("앵커 X 가 점프 대상 페이지 가로 중앙(3,780,000 EMU)에서 벗어났다")
            .that(abs(anchor.point.x - 3_780_000L)).isAtMost(10L)
        assertWithMessage("앵커 Y 가 점프 대상 페이지 세로 중앙(5,346,000 EMU)에서 벗어났다")
            .that(abs(anchor.point.y - 5_346_000L)).isAtMost(10L)
    }

    // ============================================================
    // 사용자 조작(페이지 점프) 뒤 composition 이탈 — 캡처된 지점을 기록한다
    // ============================================================

    @Test
    fun `사용자 조작 뒤 이탈하면 캡처된 지점이 기록된다`() {
        val document = buildF5Document()
        val targetPageId = document.pages[3].id
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)
        val captured = mutableListOf<ViewportAnchor?>()
        var pageJumpRequest by mutableStateOf<PageId?>(targetPageId)
        val attached = mutableStateOf(true)

        composeTestRule.setContent {
            val density = LocalDensity.current
            if (attached.value) {
                Box(
                    modifier = Modifier.requiredSize(
                        width = with(density) { fullW.toDp() },
                        height = with(density) { fullH.toDp() }
                    )
                ) {
                    EditorCanvas(
                        document = document,
                        inputMode = InputMode.TextInput,
                        renderingPipeline = NoOpRenderingPipeline(),
                        viewportCalculatorFor = { viewportManager },
                        inputCoordinateResolverFor = { viewportManager },
                        positionCalculator = positionCalculator,
                        pageJumpRequest = pageJumpRequest,
                        onPageJumpHandled = { pageJumpRequest = null },
                        onViewportAnchorCaptured = { captured.add(it) },
                        modifier = Modifier.requiredSize(
                            width = with(density) { fullW.toDp() },
                            height = with(density) { fullH.toDp() }
                        )
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        assertWithMessage("이탈 전 캡처 콜백이 이미 호출됐다(전제 위반)").that(captured).isEmpty()

        composeTestRule.runOnUiThread { attached.value = false }
        composeTestRule.waitForIdle()

        assertWithMessage("이탈 캡처 콜백이 정확히 1회 호출돼야 한다").that(captured).hasSize(1)
        assertIsPageThreeCenterAnchor(captured.single(), targetPageId)
    }

    // ============================================================
    // 사용자 미조작 + 진입 앵커 있음 — 이탈해도 재기록하지 않는다(유지)
    // ============================================================

    @Test
    fun `사용자 미조작 구간에 진입 앵커가 있으면 이탈해도 재기록하지 않는다`() {
        val document = buildF5Document()
        val anchor = buildF5AnchorForPageTwo(document)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)
        val captured = mutableListOf<ViewportAnchor?>()
        val attached = mutableStateOf(true)

        composeTestRule.setContent {
            val density = LocalDensity.current
            if (attached.value) {
                Box(
                    modifier = Modifier.requiredSize(
                        width = with(density) { fullW.toDp() },
                        height = with(density) { fullH.toDp() }
                    )
                ) {
                    EditorCanvas(
                        document = document,
                        inputMode = InputMode.TextInput,
                        renderingPipeline = NoOpRenderingPipeline(),
                        viewportCalculatorFor = { viewportManager },
                        inputCoordinateResolverFor = { viewportManager },
                        positionCalculator = positionCalculator,
                        restoreAnchor = anchor,
                        onViewportAnchorCaptured = { captured.add(it) },
                        modifier = Modifier.requiredSize(
                            width = with(density) { fullW.toDp() },
                            height = with(density) { fullH.toDp() }
                        )
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.runOnUiThread { attached.value = false }
        composeTestRule.waitForIdle()

        assertWithMessage("무조작 이탈에서 진입 앵커가 있으면 콜백이 발화하지 않아야 한다")
            .that(captured).isEmpty()
    }

    // ============================================================
    // 사용자 미조작 + 진입 앵커 없음 — 이탈 시 지운다(순수 fit-whole 세션)
    // ============================================================

    @Test
    fun `사용자 미조작 구간에 진입 앵커도 없으면 이탈 시 지운다`() {
        val document = buildF5Document()
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)
        val captured = mutableListOf<ViewportAnchor?>()
        val attached = mutableStateOf(true)

        composeTestRule.setContent {
            val density = LocalDensity.current
            if (attached.value) {
                Box(
                    modifier = Modifier.requiredSize(
                        width = with(density) { fullW.toDp() },
                        height = with(density) { fullH.toDp() }
                    )
                ) {
                    EditorCanvas(
                        document = document,
                        inputMode = InputMode.TextInput,
                        renderingPipeline = NoOpRenderingPipeline(),
                        viewportCalculatorFor = { viewportManager },
                        inputCoordinateResolverFor = { viewportManager },
                        positionCalculator = positionCalculator,
                        onViewportAnchorCaptured = { captured.add(it) },
                        modifier = Modifier.requiredSize(
                            width = with(density) { fullW.toDp() },
                            height = with(density) { fullH.toDp() }
                        )
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.runOnUiThread { attached.value = false }
        composeTestRule.waitForIdle()

        assertWithMessage("무조작 이탈에서 진입 앵커도 없으면 콜백이 정확히 1회 null 로 발화해야 한다")
            .that(captured).containsExactly(null as ViewportAnchor?)
    }

    // ============================================================
    // 사용자 조작 뒤 ON_PAUSE — composition 이 남아 있어도 즉시 같은 지점을 기록한다
    // ============================================================

    @Test
    fun `사용자 조작 뒤 ON_PAUSE 로도 같은 지점이 즉시 기록된다`() {
        val document = buildF5Document()
        val targetPageId = document.pages[3].id
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)
        val captured = mutableListOf<ViewportAnchor?>()
        var pageJumpRequest by mutableStateOf<PageId?>(targetPageId)
        val owner = TestLifecycleOwner().apply { registry.currentState = Lifecycle.State.RESUMED }

        composeTestRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                Box(
                    modifier = Modifier.requiredSize(
                        width = with(density) { fullW.toDp() },
                        height = with(density) { fullH.toDp() }
                    )
                ) {
                    EditorCanvas(
                        document = document,
                        inputMode = InputMode.TextInput,
                        renderingPipeline = NoOpRenderingPipeline(),
                        viewportCalculatorFor = { viewportManager },
                        inputCoordinateResolverFor = { viewportManager },
                        positionCalculator = positionCalculator,
                        pageJumpRequest = pageJumpRequest,
                        onPageJumpHandled = { pageJumpRequest = null },
                        onViewportAnchorCaptured = { captured.add(it) },
                        modifier = Modifier.requiredSize(
                            width = with(density) { fullW.toDp() },
                            height = with(density) { fullH.toDp() }
                        )
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        assertWithMessage("ON_PAUSE 전 캡처 콜백이 이미 호출됐다(전제 위반)").that(captured).isEmpty()

        composeTestRule.runOnUiThread {
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        }
        composeTestRule.waitForIdle()

        assertWithMessage("ON_PAUSE 캡처 콜백이 정확히 1회 호출돼야 한다").that(captured).hasSize(1)
        assertIsPageThreeCenterAnchor(captured.single(), targetPageId)
    }

    // ==============================
    // Fixture (ViewportAnchorPlacementTest 와 동일 F5 구성)
    // ==============================

    private fun buildF5Document(): Document = buildDocumentOfSizes(
        List(5) { PageSize.A4 },
        margins = PageMargins(left = 914_400L, top = 914_400L, right = 914_400L, bottom = 914_400L)
    )

    private fun buildDocumentOfSizes(
        sizes: List<PageSize>,
        margins: PageMargins = PageMargins.DEFAULT_40MM
    ): Document {
        fun buildPage(size: PageSize): PermanentPage {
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
                pageSettings = PageSettings(pageSize = size, margins = margins),
                overlays = emptyList(),
                flow = flow,
                ephemeralPageIds = emptyList()
            )
        }
        return Document(
            id = DocumentId.generate(),
            pages = sizes.map { buildPage(it) },
            metadata = null
        )
    }
}

/** [LifecycleRegistry] 를 테스트가 직접 구동하는 최소 [LifecycleOwner] ([AutoSaveEffectLifecycleFlushTest] 관용구). */
private class TestLifecycleOwner : LifecycleOwner {
    val registry: LifecycleRegistry = LifecycleRegistry.createUnsafe(this)
    override val lifecycle: Lifecycle get() = registry
}
