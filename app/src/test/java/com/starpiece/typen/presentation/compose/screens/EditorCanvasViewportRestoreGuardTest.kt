package com.starpiece.typen.presentation.compose.screens

import com.starpiece.typen.document.Emu
import androidx.compose.runtime.CompositionLocalProvider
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
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.PointEMU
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
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.viewport.ViewportAnchor
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.core.rendering.ViewportManagerImpl
import com.starpiece.typen.core.rendering.testing.NoOpRenderingPipeline
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.model.SimpleTextFormat
import com.starpiece.typen.presentation.input.InputMode
import io.mockk.mockk
import java.util.concurrent.atomic.AtomicReference
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * 실 production [EditorCanvas] 를 직접 호스팅하여, [restoreAnchor][EditorCanvas] 가 초기 배치의
 * 목표점을 첫 페이지 중앙 대신 그 지점으로 바꾸고(fit-whole 배율은 그대로), 그 배치가 표시
 * 밀도·재측정·단계 측정·커서 추종 arming 을 가로질러 안정적으로 유지됨을 실 노드
 * [androidx.compose.ui.layout.LayoutCoordinates.localToRoot] 측정으로 봉인한다.
 *
 * 오라클은 F5(A4 세로 5장, 사방 914,400 EMU 여백) EMU 값에서 손 계산한 독립 리터럴이다 —
 * [com.starpiece.typen.core.rendering.ViewportManagerImpl.computeInitialTransform] 을
 * 재호출해 기대값을 만들지 않는다([EditorCanvasRealHostingPlacementTest] 의 규율과 동형).
 *
 * 측정은 [EditorCanvasTestTags.CONTENT_ANCHOR] 노드의 로컬 content px 좌표를 `localToRoot` 로
 * 화면 좌표로 사영한다 — 이 노드의 로컬 좌표계는 (절사 전) content px 와 1:1 이므로, 임의의
 * content Y(앵커의 페이지 내 세로 위치를 포함해 그 좌표만큼)를 넘겨도 노드 자신의 크기 밖이어도
 * graphicsLayer 변환이 선형이라 정확한 화면 위치가 나온다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class EditorCanvasViewportRestoreGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val recorder = ViewportWriteRecorder()

    /** 초기 배치가 쓴 기록 — 변환과 부가 관측(기준 크기 · 적용 축 · 복원 앵커). */
    private fun initialPlacements(): List<Pair<ViewportWriteOutcome.Wrote, ViewportWriteDetail.InitialPlacement>> =
        recorder.wrote(ViewportWriter.INITIAL_PLACEMENT).map { it to (it.detail as ViewportWriteDetail.InitialPlacement) }

    private val fullW = 2000
    private val fullH = 1400

    /**
     * F5 문서 위 앵커 — page[2] 가로 중앙 · 위에서 2,000,000 EMU(= 349.956 px @160dpi). content Y =
     * 2 × (1870.866142 + 페이지 사이 간격 54,000 / 5,715 = 9.448819) + 349.956397 = 4110.586177 px.
     */
    private fun buildF5AnchorForPageTwo(document: Document): ViewportAnchor = ViewportAnchor(
        pageId = document.pages[2].id,
        pageIndex = 2,
        point = PointEMU(Emu(3_780_000L), Emu(2_000_000L))
    )

    /**
     * [EditorCanvasTestTags.CONTENT_ANCHOR] 의 로컬 content px 좌표 (contentX, contentY) 를
     * `localToRoot` 로 화면 좌표로 사영하고, host root 기준 상대 좌표로 환산한다.
     */
    private fun measureContentPoint(
        hostRootX: Float,
        hostRootY: Float,
        contentX: Float,
        contentY: Float
    ): Offset {
        val coords = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode().layoutInfo.coordinates
        val root = coords.localToRoot(Offset(contentX, contentY))
        return Offset(root.x - hostRootX, root.y - hostRootY)
    }

    // ============================================================
    // 첫 컴포지션 배치
    // ============================================================

    @Test
    fun `앵커가 주어지면 첫 컴포지션에서 그 페이지 지점이 화면 정중앙에 온다`() {
        val document = buildF5Document()
        val anchor = buildF5AnchorForPageTwo(document)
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

        val pageTop = measureContentPoint(hostRootX.get(), hostRootY.get(), 0f, 0f)
        val anchorPoint = measureContentPoint(hostRootX.get(), hostRootY.get(), 0f, 4110.586177f)

        assertWithMessage("첫 페이지 top 이 앵커 복원 배치(-2129.94)가 아니다 — 앵커를 무시한 fit-whole 이면 첫 페이지 세로 중앙 배치")
            .that(pageTop.y.toDouble()).isWithin(1.0).of(-2129.94)
        assertWithMessage("앵커 지점이 viewport 세로 정중앙(700.0)에 오지 않는다")
            .that(anchorPoint.y.toDouble()).isWithin(1.0).of(700.0)
    }

    // ============================================================
    // 복원 배치 commit 기록 — fit-whole 선행 commit 없이 앵커 배치 1회로 남는다
    // ============================================================

    @Test
    fun `복원 배치 commit 기록은 fit-whole 선행 없이 앵커 배치로만 남고 저장된 순번을 담는다`() {
        recorder.clear()
        val document = buildF5Document()
        val anchor = buildF5AnchorForPageTwo(document)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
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
                        restoreAnchor = anchor,
                        modifier = Modifier.requiredSize(
                            width = with(density) { fullW.toDp() },
                            height = with(density) { fullH.toDp() }
                        )
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        val placements = initialPlacements()
        val restorePlacements = placements.mapNotNull { it.second.restoreAnchor }

        assertWithMessage("초기 배치 기록이 1회 이상이어야 한다").that(placements.size).isAtLeast(1)
        assertWithMessage("복원 앵커를 실은 초기 배치 기록 수가 초기 배치 기록 수와 같아야 한다(fit-whole 선행 commit 없음)")
            .that(restorePlacements.size).isEqualTo(placements.size)
        assertWithMessage("모든 복원 배치 기록이 저장된 순번(page#=3)을 담아야 한다")
            .that(restorePlacements.all { it.pageIndex + 1 == 3 }).isTrue()
    }

    /**
     * 복원 배치 기록은 두 축의 앵커 성분 · 산출 offset 과 적용 축을 함께 싣는다 — 상하 배치. 앵커 X 리터럴 3780000 은
     * [buildF5AnchorForPageTwo] 의 `PointEMU(3_780_000L, …)` 를 다시 적은 것이다.
     *
     * offset 은 F5 EMU 값에서 손 계산한 독립 리터럴이다(@160dpi, 화면 2000 × 1400 의 중앙 (1000, 700)) — 앵커 X =
     * 3,780,000 EMU = 661.417323 px(page 가로 중앙, 모든 page 폭이 같아 교차축 원점 0) → offsetX = 661.417323 − 1000
     * = −338.582677. 앵커 content Y = 4110.586177 px → offsetY = 4110.586177 − 700 = 3410.586177.
     */
    @Test
    fun `상하 배치의 복원 배치 기록은 축과 두 축 성분을 담는다`() {
        val restorePlacements = composeAndCollectRestorePlacements(PageFlowAxis.VERTICAL)

        assertWithMessage("복원 배치 기록이 1회 이상이어야 한다").that(restorePlacements).isNotEmpty()
        restorePlacements.forEach { (wrote, detail) ->
            val anchor = detail.restoreAnchor!!
            assertWithMessage("기록에 적용 축이 실려야 한다: $detail").that(detail.axis).isEqualTo(PageFlowAxis.VERTICAL)
            assertWithMessage("기록에 앵커 X 가 실려야 한다: $detail").that(anchor.point.x).isEqualTo(Emu(3_780_000L))
            assertWithMessage("기록에 앵커 Y 가 실려야 한다: $detail").that(anchor.point.y).isEqualTo(Emu(2_000_000L))
            assertWithMessage("기록의 offsetX 가 교차축 산출값이어야 한다: $wrote")
                .that(wrote.after.offsetX.value.toDouble()).isWithin(1.0).of(-338.582677)
            assertWithMessage("기록의 offsetY 가 주축 산출값이어야 한다: $wrote")
                .that(wrote.after.offsetY.value.toDouble()).isWithin(1.0).of(3410.586177)
        }
    }

    /**
     * 좌우 배치 — 주축이 X 라 X 성분 없이는 복원을 판정할 수 없다. 적용 축이 좌우로 실린다.
     *
     * offsetX 는 손 계산 독립 리터럴이다 — page[2] 의 주축 원점 X = 앞 두 page 폭 · 페이지 사이 간격 누적
     * 2 × (1322.834646 + 9.448819) = 2664.566929 px, 앵커 content X = 2664.566929 + 661.417323 = 3325.984252 → offsetX =
     * 3325.984252 − 1000 = 2325.984252(문서 주축 한가운데라 이동 범위 제한에 걸리지 않는다).
     */
    @Test
    fun `좌우 배치의 복원 배치 기록은 좌우 축과 X 성분을 담는다`() {
        val restorePlacements = composeAndCollectRestorePlacements(PageFlowAxis.HORIZONTAL)

        assertWithMessage("복원 배치 기록이 1회 이상이어야 한다").that(restorePlacements).isNotEmpty()
        restorePlacements.forEach { (wrote, detail) ->
            val anchor = detail.restoreAnchor!!
            assertWithMessage("기록에 적용 축이 실려야 한다: $detail").that(detail.axis).isEqualTo(PageFlowAxis.HORIZONTAL)
            assertWithMessage("기록에 앵커 X 가 실려야 한다: $detail").that(anchor.point.x).isEqualTo(Emu(3_780_000L))
            assertWithMessage("기록의 offsetX 가 주축 산출값이어야 한다: $wrote")
                .that(wrote.after.offsetX.value.toDouble()).isWithin(1.0).of(2325.984252)
            assertWithMessage("기록이 저장된 순번(page#=3)을 담아야 한다: $detail").that(anchor.pageIndex + 1).isEqualTo(3)
        }
    }

    /** [axis] 배치의 F5 문서를 page[2] 앵커로 열고 복원 앵커를 실은 초기 배치 기록을 모은다. */
    private fun composeAndCollectRestorePlacements(
        axis: PageFlowAxis
    ): List<Pair<ViewportWriteOutcome.Wrote, ViewportWriteDetail.InitialPlacement>> {
        recorder.clear()
        val document = buildF5Document()
        val anchor = buildF5AnchorForPageTwo(document)
        val viewportManager = ViewportManagerImpl(axis)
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
                        pageFlowAxis = axis,
                        restoreAnchor = anchor,
                        modifier = Modifier.requiredSize(
                            width = with(density) { fullW.toDp() },
                            height = with(density) { fullH.toDp() }
                        )
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        return initialPlacements().filter { it.second.restoreAnchor != null }
    }

    /** 대조 — 앵커가 없으면 초기 배치 기록이 복원 앵커를 싣지 않는다. */
    @Test
    fun `앵커가 없으면 복원 배치 기록이 남지 않는다`() {
        recorder.clear()
        val document = buildF5Document()
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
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
                        modifier = Modifier.requiredSize(
                            width = with(density) { fullW.toDp() },
                            height = with(density) { fullH.toDp() }
                        )
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        val placements = initialPlacements()

        assertWithMessage("초기 배치 기록이 1회 이상이어야 한다").that(placements.size).isAtLeast(1)
        assertWithMessage("앵커가 없으면 초기 배치 기록이 복원 앵커를 싣지 않아야 한다")
            .that(placements.map { it.second.restoreAnchor }.all { it == null }).isTrue()
    }

    // ============================================================
    // 가로 성분 — fit 배율이 하한(0.25)에 걸리는 넓은 문서에서도 유지된다
    // ============================================================

    @Test
    fun `가로 성분은 fit 배율이 하한에 걸리는 넓은 문서에서도 유지된다`() {
        val document = buildFWideDocument()
        val anchor = ViewportAnchor(
            pageId = document.pages[0].id,
            pageIndex = 0,
            point = PointEMU(Emu(25_717_500L), Emu(5_346_000L))
        )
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

        val contentOrigin = measureContentPoint(hostRootX.get(), hostRootY.get(), 0f, 0f)

        assertWithMessage("가로 하한 배율 영역에서 콘텐츠 원점 left 가 앵커 X 를 반영하지 않는다")
            .that(contentOrigin.x.toDouble()).isWithin(1.0).of(-125.0)
    }

    // ============================================================
    // 표시 밀도 무관 — EMU 앵커라 density 가 바뀌어도 같은 배치. 페이지 사이 간격도 EMU(54,000)라 xhdpi(dpi 320)에서
    // 18.897638 px 로 page 치수와 같은 비율로 커진다 — 첫 페이지 top 은 160dpi 와 같은 −2129.94 다.
    // ============================================================

    @Config(manifest = Config.NONE, qualifiers = "xhdpi")
    @Test
    fun `표시 밀도가 바뀌어도 EMU 앵커는 같은 배치로 수렴한다`() {
        val document = buildF5Document()
        val anchor = buildF5AnchorForPageTwo(document)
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

        val pageTop = measureContentPoint(hostRootX.get(), hostRootY.get(), 0f, 0f)

        assertWithMessage("xhdpi 에서도 첫 페이지 top 이 160dpi 와 같은 화면 위치로 수렴하지 않는다")
            .that(pageTop.y.toDouble()).isWithin(1.0).of(-2129.94)
    }

    // ============================================================
    // viewport 재측정 — 같은 앵커가 새 viewport 중앙으로 재배치된다(분할 화면 등)
    // ============================================================

    @Test
    fun `viewport 가 재측정되면 같은 앵커가 새 viewport 정중앙으로 재배치된다`() {
        val document = buildF5Document()
        val anchor = buildF5AnchorForPageTwo(document)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val hostRootX = AtomicReference(0f)
        val hostRootY = AtomicReference(0f)
        var stageWidthPx by mutableStateOf(fullW)
        var stageHeightPx by mutableStateOf(fullH)

        composeTestRule.setContent {
            CompositionLocalProvider(LocalViewportWriteObserver provides recorder) {
                val density = LocalDensity.current
                val wDp: Dp = with(density) { stageWidthPx.toDp() }
                val hDp: Dp = with(density) { stageHeightPx.toDp() }
                Box(modifier = Modifier.requiredSize(width = wDp, height = hDp)) {
                    TestEditorCanvas(
                        document = document,
                        inputMode = InputMode.TextInput,
                        renderingPipeline = NoOpRenderingPipeline(),
                        viewportCalculatorFor = { viewportManager },
                        inputCoordinateResolverFor = { viewportManager },
                        restoreAnchor = anchor,
                        modifier = Modifier
                            .requiredSize(width = wDp, height = hDp)
                            .onGloballyPositioned { coords ->
                                hostRootX.set(coords.positionInRoot().x)
                                hostRootY.set(coords.positionInRoot().y)
                            }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        val firstPageTop = measureContentPoint(hostRootX.get(), hostRootY.get(), 0f, 0f)
        assertWithMessage("최초 측정 배치가 앵커 첫 컴포지션 오라클과 어긋난다(전제)")
            .that(firstPageTop.y.toDouble()).isWithin(1.0).of(-2129.94)

        // 사용자 조작 없이 viewport 세로만 축소(분할 화면 근사) — 같은 앵커가 새 viewport 정중앙으로.
        stageHeightPx = 1000
        composeTestRule.waitForIdle()

        val resizedPageTop = measureContentPoint(hostRootX.get(), hostRootY.get(), 0f, 0f)
        val resizedAnchorPoint = measureContentPoint(hostRootX.get(), hostRootY.get(), 0f, 4110.586177f)

        assertWithMessage("재측정 뒤 첫 페이지 top 이 새 viewport 기준 배치로 수렴하지 않는다")
            .that(resizedPageTop.y.toDouble()).isWithin(1.0).of(-1521.38)
        assertWithMessage("재측정 뒤 앵커 지점이 새 viewport 세로 정중앙(500.0)에 오지 않는다")
            .that(resizedAnchorPoint.y.toDouble()).isWithin(1.0).of(500.0)
    }

    // ============================================================
    // 단계 측정 — 폭 먼저, 높이 나중이어도 같은 배치로 수렴한다
    // ============================================================

    @Test
    fun `단계 측정을 거쳐도 앵커 배치는 같은 화면 위치로 수렴한다`() {
        val document = buildF5Document()
        val anchor = buildF5AnchorForPageTwo(document)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val hostRootX = AtomicReference(0f)
        val hostRootY = AtomicReference(0f)
        var stageWidthPx by mutableStateOf(fullW)
        var stageHeightPx by mutableStateOf(1)

        composeTestRule.setContent {
            CompositionLocalProvider(LocalViewportWriteObserver provides recorder) {
                val density = LocalDensity.current
                val wDp: Dp = with(density) { stageWidthPx.toDp() }
                val hDp: Dp = with(density) { stageHeightPx.toDp() }
                Box(modifier = Modifier.requiredSize(width = wDp, height = hDp)) {
                    TestEditorCanvas(
                        document = document,
                        inputMode = InputMode.TextInput,
                        renderingPipeline = NoOpRenderingPipeline(),
                        viewportCalculatorFor = { viewportManager },
                        inputCoordinateResolverFor = { viewportManager },
                        restoreAnchor = anchor,
                        modifier = Modifier
                            .requiredSize(width = wDp, height = hDp)
                            .onGloballyPositioned { coords ->
                                hostRootX.set(coords.positionInRoot().x)
                                hostRootY.set(coords.positionInRoot().y)
                            }
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        stageHeightPx = 200
        composeTestRule.waitForIdle()

        stageHeightPx = fullH
        composeTestRule.waitForIdle()

        val pageTop = measureContentPoint(hostRootX.get(), hostRootY.get(), 0f, 0f)

        assertWithMessage("단계 측정을 거친 뒤 첫 페이지 top 이 단일-shot 측정과 다르다")
            .that(pageTop.y.toDouble()).isWithin(1.0).of(-2129.94)
    }

    // ============================================================
    // 커서 추종 arming — 진입 커서가 복원 뷰포트를 끌어가지 않는다
    // ============================================================

    @Test
    fun `진입 커서의 추종 arming 이 복원 뷰포트를 끌어가지 않는다`() {
        recorder.clear()
        val document = buildF5Document()
        val anchor = buildF5AnchorForPageTwo(document)
        val cursor = Cursor(paragraphId = (document.pages[0] as PermanentPage).flow.paragraphs.first().id, charOffset = 0)
        val layoutEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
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

        val pageTop = measureContentPoint(hostRootX.get(), hostRootY.get(), 0f, 0f)
        val followWrites = recorder.wrote(ViewportWriter.CARET_FOLLOW).size
        val armingSkips = recorder.skipped(ViewportWriter.CARET_FOLLOW).count { it.reason == ViewportSkipReason.FOLLOW_ARMING }

        assertWithMessage("진입 커서의 arming 소진 전에 추종이 발화해 복원 배치를 끌어갔다")
            .that(pageTop.y.toDouble()).isWithin(1.0).of(-2129.94)
        assertWithMessage("진입 커서 관측은 arming 으로 소진되어야 한다(실측 기록=${recorder.records})")
            .that(armingSkips).isEqualTo(1)
        assertWithMessage("진입 커서 관측은 추종 write 를 발화하지 않아야 한다").that(followWrites).isEqualTo(0)
    }

    // ==============================
    // Fixtures (ViewportAnchorPlacementTest 와 동일 F5·F-wide 구성)
    // ==============================

    /** F5 — A4 세로 5장, 사방 914,400 EMU(1인치) 여백. */
    private fun buildF5Document(): Document = buildDocumentOfSizes(
        List(5) { PageSize.A4 },
        margins = PageMargins(left = Emu(914_400L), top = Emu(914_400L), right = Emu(914_400L), bottom = Emu(914_400L))
    )

    /** F-wide — [CUSTOM 1500×297mm, A4 세로]. 문서 최대 폭이 viewport 대비 매우 넓다. */
    private fun buildFWideDocument(): Document = buildDocumentOfSizes(
        listOf(
            PageSize(widthEmu = Emu(54_000_000L), heightEmu = Emu(10_692_000L)),
            PageSize.A4
        )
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
