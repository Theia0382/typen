package com.starpiece.typen.presentation.compose.screens.editor

import com.starpiece.typen.document.Emu
import androidx.compose.runtime.CompositionLocalProvider
import com.starpiece.typen.document.Px
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.viewport.ViewportAnchor
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.core.rendering.ViewportManagerImpl
import com.starpiece.typen.core.rendering.testing.NoOpRenderingPipeline
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.presentation.compose.screens.LocalViewportWriteObserver
import com.starpiece.typen.presentation.compose.screens.ViewportSkipReason
import com.starpiece.typen.presentation.compose.screens.ViewportWriteDetail
import com.starpiece.typen.presentation.compose.screens.ViewportWriteRecorder
import com.starpiece.typen.presentation.compose.screens.ViewportWriter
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
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.model.SimpleTextFormat
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.presentation.compose.screens.TestEditorCanvas
import com.starpiece.typen.presentation.compose.screens.EditorCanvasTestTags
import com.starpiece.typen.presentation.input.InputMode
import io.mockk.mockk
import java.util.concurrent.atomic.AtomicReference
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.viewport.ScreenDensity
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * 래치 거짓 구간의 기준값 분기(페이지 점프 · 커서 추종 · 되돌림 노출 공통) 정밀화 —
 * [InitialPlacementBaseDecision] 결선을 실 production [EditorCanvas] 직접 호스팅으로 검증한다.
 *
 * F5(A4 세로 5 장, 사방 914,400 EMU 여백) + page[2] 앵커([ViewportAnchor] — page-local point
 * (3,780,000, 2,000,000) EMU)를 [EditorCanvasViewportRestoreGuardTest] 와 공유 오라클로 쓴다
 * (첫 컴포지션 배치의 화면 top −2129.94 — 이웃한 page 사이 간격 54,000 EMU 포함 — 은 그 클래스가 이미 실측한 값과 동일 조립이라 여기서는
 * 전제로만 재확인한다).
 *
 * 커서 추종 writer 의 기준값 분기는 [document] 를 다시 넘겨 초기 배치를 **재산출**하거나, 지금
 * 화면에 보이는 [androidx.compose.runtime.State] 값을 **그대로** 쓴다. 앵커가 페이지 id 로
 * 해상되므로, 앵커 앞에 새 [PermanentPage] 를 끼워 넣어도(문서 id · content 폭 · viewport 크기가
 * 전부 불변인 채) 재산출은 "새 위치의 앵커" 를 가리키는 다른 값을 내지만 화면은 그 commit 이후
 * 움직인 적이 없다 — 이 어긋남을 실 노드로 관측한다.
 *
 * @see InitialPlacementBaseDecision
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class InitialPlacementBaseGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val recorder = ViewportWriteRecorder()

    /** 커서 추종이 쓴 기록마다 그 기준값의 offsetY. */
    private fun followBaseOffsetYs(): List<Float> =
        recorder.wrote(ViewportWriter.CARET_FOLLOW).map { (it.detail as ViewportWriteDetail.CaretFollow).base.offsetY.value }

    private val fullW = 2000
    private val fullH = 1400

    /** 오라클 리터럴의 전제 dpi(160) — Robolectric mdpi 기본 density(1.0)의 실 변환. */
    private val dpi = ScreenDensity(1f).dpi

    private fun newLayoutEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    private fun buildF5Page(text: String): PermanentPage {
        val run = Run(id = RunId.generate(), text = text, format = SimpleTextFormat().toTextFormat())
        val paragraph = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(run))
        return PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize.A4,
                margins = PageMargins(left = Emu(914_400L), top = Emu(914_400L), right = Emu(914_400L), bottom = Emu(914_400L))
            ),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
    }

    /** F5 — A4 세로 5장, 사방 914,400 EMU 여백. 각 페이지 1 문단 텍스트(추종 charOffset 이동 여유 확보). */
    private fun buildF5Document(): Document = Document(
        id = DocumentId.generate(),
        pages = (0 until 5).map { buildF5Page("page-text-$it") },
        metadata = null
    )

    /** F5 문서 위 page[2] 앵커 — 가로 중앙 · 위에서 2,000,000 EMU(content Y 4110.586177 px @160dpi). [EditorCanvasViewportRestoreGuardTest] 와 같은 값. */
    private fun anchorForPageTwo(document: Document): ViewportAnchor = ViewportAnchor(
        pageId = document.pages[2].id,
        pageIndex = 2,
        point = PointEMU(Emu(3_780_000L), Emu(2_000_000L))
    )

    /** 같은 문서 id 로, 맨 앞에 새 A4 [PermanentPage] 를 끼워 넣은 문서 — 원 페이지 인스턴스는 그대로 재사용한다. */
    private fun prependA4Page(document: Document): Document = Document(
        id = document.id,
        pages = listOf(buildF5Page("page-text-new")) + document.pages,
        metadata = document.metadata
    )

    private fun contentAnchorCoordinates() = composeTestRule
        .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
        .fetchSemanticsNode().layoutInfo.coordinates

    private fun measureContentPoint(
        hostRootX: Float,
        hostRootY: Float,
        contentX: Float,
        contentY: Float
    ): Offset {
        val root = contentAnchorCoordinates().localToRoot(Offset(contentX, contentY))
        return Offset(root.x - hostRootX, root.y - hostRootY)
    }

    @Test
    fun `문서 교체로 앵커 앞에 페이지가 생겨도 추종은 화면에 보이는 변환을 기준으로 caret 를 들여온다`() {
        recorder.clear()
        val layoutEngine = newLayoutEngine()
        val document = layoutEngine.layoutDocument(buildF5Document())
        val anchor = anchorForPageTwo(document)
        val page2 = document.pages[2] as PermanentPage
        val cursor = Cursor(paragraphId = page2.flow.paragraphs.first().id, charOffset = 0)
        var documentState by mutableStateOf(document)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val hostRootX = AtomicReference(0f)
        val hostRootY = AtomicReference(0f)

        composeTestRule.setContent {
            CompositionLocalProvider(LocalViewportWriteObserver provides recorder) {
                val density = LocalDensity.current
                Box(
                    modifier = Modifier.requiredSize(
                        width = with(density) { fullW.toDp() },
                        height = with(density) { fullH.toDp() }
                    )
                ) {
                    TestEditorCanvas(
                        document = documentState,
                        inputMode = InputMode.TextInput,
                        renderingPipeline = NoOpRenderingPipeline(),
                        viewportCalculatorFor = { viewportManager },
                        inputCoordinateResolverFor = { viewportManager },
                        cursor = cursor,
                        layoutEngine = layoutEngine,
                        restoreAnchor = anchor,
                        modifier = Modifier
                            .requiredSize(
                                width = with(density) { fullW.toDp() },
                                height = with(density) { fullH.toDp() }
                            )
                            .onGloballyPositioned { coords ->
                                hostRootX.set(coords.positionInRoot().x)
                                hostRootY.set(coords.positionInRoot().y)
                            }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        val initialPageTop = measureContentPoint(hostRootX.get(), hostRootY.get(), 0f, 0f)
        assertWithMessage(
            "전제 — 첫 컴포지션이 앵커 배치(top≈-2129.94)로 시작하지 않았다(실측=${initialPageTop.y})"
        ).that(initialPageTop.y.toDouble()).isWithin(1.0).of(-2129.94)

        recorder.clear()
        documentState = prependA4Page(documentState)
        composeTestRule.waitForIdle()

        val followBases = followBaseOffsetYs()
        assertWithMessage("문서 교체 후 추종이 정확히 1 회 발화해야 한다(실측 ${followBases.size} 회)")
            .that(followBases).hasSize(1)
        val baseOffsetY = followBases.single().toDouble()
        assertWithMessage(
            "추종 기준값이 화면에 보이던 현재 변환(offsetY≈3410.59)이 아니라 재산출된 값이다(실측=$baseOffsetY)"
        ).that(baseOffsetY).isWithin(1.0).of(3410.586177)

        val caretPosition = layoutEngine.resolveCaretPosition(
            documentState,
            cursor.paragraphId,
            cursor.charOffset,
            cursor.affinity
        ) ?: error("전제 — caret 해상 실패")
        val pageOrigin = viewportManager.pageOriginContentPx(documentState, caretPosition.pageId, dpi)
            ?: error("전제 — 앵커 페이지의 원점 해상 실패")
        val caretContentY = Px(pageOrigin.y.value + caretPosition.rect.top.value / 5_715f)
        val caretScreen = measureContentPoint(hostRootX.get(), hostRootY.get(), 0f, caretContentY.value)

        assertWithMessage(
            "교체 뒤 caret 화면 top 이 가시 밴드 [0,1400) 밖이다(실측=${caretScreen.y}) — 추종이 " +
                "비가시 기준값에서 산출되어 무동작(규칙 6 오분류)했을 수 있다"
        ).that(caretScreen.y.toDouble()).isAtLeast(-1.0)
        assertWithMessage(
            "교체 뒤 caret 화면 top 이 가시 밴드 [0,1400) 밖이다(실측=${caretScreen.y})"
        ).that(caretScreen.y.toDouble()).isLessThan(1401.0)
    }

    /**
     * 문서 id 가 바뀌는 교체(같은 캔버스 composition 안의 문서 전환) 뒤에도 초기 배치 writer 의
     * commit 기록이 **새 문서**의 보관소에 남아, 그 문서 위의 기준값 판정이 현재 변환을 쓴다.
     *
     * 첫 문서를 거쳐 둘째 문서(다른 id, 같은 기하)로 전환하면 writer 가 둘째 문서의 초기 배치를
     * 다시 commit 한다. 그 뒤 둘째 문서의 앵커 페이지 앞에 페이지를 끼워 넣으면, 첫 번째 테스트와
     * 같은 이유로 추종은 화면에 보이는 변환(offsetY 3410.59)을 기준으로 1 회 발화해야 한다.
     * writer 가 첫 문서의 보관소에 계속 기록하면 둘째 문서의 보관소는 비어 있어 기준값이
     * 재산출되고(앵커 재해상 offsetY 5290.90 — caret 이 이미 보이는 것으로 판정), 추종이 0 회가 된다.
     */
    @Test
    fun `문서 id 가 바뀐 뒤에도 기준값 판정이 새 문서의 초기 배치 commit 을 본다`() {
        recorder.clear()
        val layoutEngine = newLayoutEngine()
        val firstDocument = layoutEngine.layoutDocument(buildF5Document())
        val secondDocument = layoutEngine.layoutDocument(buildF5Document())
        // 앵커는 둘째 문서의 page[2] — 첫 문서에서는 id 가 없어 같은 순번(2)으로 폴백해 같은 배치가 된다.
        val anchor = anchorForPageTwo(secondDocument)
        fun cursorOnPageTwo(document: Document): Cursor =
            Cursor(paragraphId = (document.pages[2] as PermanentPage).flow.paragraphs.first().id, charOffset = 0)
        var documentState by mutableStateOf(firstDocument)
        var cursorState by mutableStateOf(cursorOnPageTwo(firstDocument))
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val hostRootX = AtomicReference(0f)
        val hostRootY = AtomicReference(0f)

        composeTestRule.setContent {
            CompositionLocalProvider(LocalViewportWriteObserver provides recorder) {
                val density = LocalDensity.current
                Box(
                    modifier = Modifier.requiredSize(
                        width = with(density) { fullW.toDp() },
                        height = with(density) { fullH.toDp() }
                    )
                ) {
                    TestEditorCanvas(
                        document = documentState,
                        inputMode = InputMode.TextInput,
                        renderingPipeline = NoOpRenderingPipeline(),
                        viewportCalculatorFor = { viewportManager },
                        inputCoordinateResolverFor = { viewportManager },
                        cursor = cursorState,
                        layoutEngine = layoutEngine,
                        restoreAnchor = anchor,
                        modifier = Modifier
                            .requiredSize(
                                width = with(density) { fullW.toDp() },
                                height = with(density) { fullH.toDp() }
                            )
                            .onGloballyPositioned { coords ->
                                hostRootX.set(coords.positionInRoot().x)
                                hostRootY.set(coords.positionInRoot().y)
                            }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        val firstTop = measureContentPoint(hostRootX.get(), hostRootY.get(), 0f, 0f)
        assertWithMessage("전제 — 첫 문서가 순번 폴백 앵커 배치(top≈-2129.94)로 시작하지 않았다(실측=${firstTop.y})")
            .that(firstTop.y.toDouble()).isWithin(1.0).of(-2129.94)

        // 문서 전환(다른 id) — 커서도 둘째 문서의 page[2] 첫 문단으로 함께 옮긴다(첫 관측은 arming 이 소진).
        documentState = secondDocument
        cursorState = cursorOnPageTwo(secondDocument)
        composeTestRule.waitForIdle()

        val secondTop = measureContentPoint(hostRootX.get(), hostRootY.get(), 0f, 0f)
        assertWithMessage("전제 — 둘째 문서가 앵커 배치(top≈-2129.94)로 다시 배치되지 않았다(실측=${secondTop.y})")
            .that(secondTop.y.toDouble()).isWithin(1.0).of(-2129.94)

        recorder.clear()
        documentState = prependA4Page(documentState)
        composeTestRule.waitForIdle()

        val followBases = followBaseOffsetYs()
        assertWithMessage(
            "문서 전환 뒤 앵커 앞 페이지 삽입에서 추종이 정확히 1 회 발화해야 한다(실측 ${followBases.size} 회) — " +
                "0 회면 기준값이 새 문서의 commit 기록 없이 재산출된 것이다"
        ).that(followBases).hasSize(1)
        val baseOffsetY = followBases.single().toDouble()
        assertWithMessage(
            "추종 기준값이 화면에 보이던 현재 변환(offsetY≈3410.59)이 아니다(실측=$baseOffsetY)"
        ).that(baseOffsetY).isWithin(1.0).of(3410.586177)
    }

    /** 대조 — 문서 교체 없이 커서만 같은 문단 안에서 이동하면(규칙 6, 진짜 no-op) 변환이 그대로다. */
    @Test
    fun `같은 문단 안 커서 이동은 문서 구조가 불변이므로 변환을 바꾸지 않는다`() {
        recorder.clear()
        val layoutEngine = newLayoutEngine()
        val document = layoutEngine.layoutDocument(buildF5Document())
        val anchor = anchorForPageTwo(document)
        val page2 = document.pages[2] as PermanentPage
        var cursorState by mutableStateOf(Cursor(paragraphId = page2.flow.paragraphs.first().id, charOffset = 0))
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val hostRootX = AtomicReference(0f)
        val hostRootY = AtomicReference(0f)

        composeTestRule.setContent {
            CompositionLocalProvider(LocalViewportWriteObserver provides recorder) {
                val density = LocalDensity.current
                Box(
                    modifier = Modifier.requiredSize(
                        width = with(density) { fullW.toDp() },
                        height = with(density) { fullH.toDp() }
                    )
                ) {
                    TestEditorCanvas(
                        document = document,
                        inputMode = InputMode.TextInput,
                        renderingPipeline = NoOpRenderingPipeline(),
                        viewportCalculatorFor = { viewportManager },
                        inputCoordinateResolverFor = { viewportManager },
                        cursor = cursorState,
                        layoutEngine = layoutEngine,
                        restoreAnchor = anchor,
                        modifier = Modifier
                            .requiredSize(
                                width = with(density) { fullW.toDp() },
                                height = with(density) { fullH.toDp() }
                            )
                            .onGloballyPositioned { coords ->
                                hostRootX.set(coords.positionInRoot().x)
                                hostRootY.set(coords.positionInRoot().y)
                            }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        val initialPageTop = measureContentPoint(hostRootX.get(), hostRootY.get(), 0f, 0f)
        assertWithMessage(
            "전제 — 첫 컴포지션이 앵커 배치(top≈-2129.94)로 시작하지 않았다(실측=${initialPageTop.y})"
        ).that(initialPageTop.y.toDouble()).isWithin(1.0).of(-2129.94)

        recorder.clear()
        cursorState = cursorState.copy(charOffset = 1)
        composeTestRule.waitForIdle()

        val sameTargetSkips = recorder.skipped(ViewportWriter.CARET_FOLLOW)
            .count { it.reason == ViewportSkipReason.FOLLOW_SAME_TARGET }
        val followWrites = recorder.wrote(ViewportWriter.CARET_FOLLOW).size
        assertWithMessage("같은 줄 안 이동은 추종이 규칙 6(목표 = 기준값)으로 건너뛰어야 한다(실측 기록=${recorder.records})")
            .that(sameTargetSkips).isAtLeast(1)
        assertWithMessage("같은 줄 안 이동은 추종 write 를 유발하지 않아야 한다(실측 $followWrites 회)")
            .that(followWrites).isEqualTo(0)

        val pageTopAfter = measureContentPoint(hostRootX.get(), hostRootY.get(), 0f, 0f)
        assertWithMessage(
            "같은 줄 안 커서 이동 뒤에도 변환이 그대로여야 한다(실측=${pageTopAfter.y})"
        ).that(pageTopAfter.y.toDouble()).isWithin(1.0).of(-2129.94)
    }
}
