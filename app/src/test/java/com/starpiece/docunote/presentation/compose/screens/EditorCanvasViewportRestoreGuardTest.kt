package com.starpiece.docunote.presentation.compose.screens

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
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.ViewportAnchor
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import com.starpiece.docunote.presentation.rendering.fixtures.NoOpRenderingPipeline
import io.mockk.mockk
import java.util.concurrent.atomic.AtomicReference
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

/**
 * 실 production [EditorCanvas] 를 직접 호스팅하여, [restoreAnchor][EditorCanvas] 가 초기 배치의
 * 목표점을 첫 페이지 중앙 대신 그 지점으로 바꾸고(fit-whole 배율은 그대로), 그 배치가 표시
 * 밀도·재측정·단계 측정·커서 추종 arming 을 가로질러 안정적으로 유지됨을 실 노드
 * [androidx.compose.ui.layout.LayoutCoordinates.localToRoot] 측정으로 봉인한다.
 *
 * 오라클은 F5(A4 세로 5장, 사방 914,400 EMU 여백) EMU 값에서 손 계산한 독립 리터럴이다 —
 * [com.starpiece.docunote.presentation.rendering.ViewportManagerImpl.computeInitialTransform] 을
 * 재호출해 기대값을 만들지 않는다([EditorCanvasRealHostingPlacementTest] 의 규율과 동형).
 *
 * 측정은 [EditorCanvasTestTags.CONTENT_ANCHOR] 노드의 로컬 content px 좌표를 `localToRoot` 로
 * 화면 좌표로 사영한다 — 이 노드의 로컬 좌표계는 (절사 전) content px 와 1:1 이므로, 임의의
 * content Y(앵커의 페이지 내 세로 위치를 포함해 그 좌표만큼)를 넘겨도 노드 자신의 크기 밖이어도
 * graphicsLayer 변환이 선형이라 정확한 화면 위치가 나온다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class EditorCanvasViewportRestoreGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val fullW = 2000
    private val fullH = 1400

    /**
     * F5 문서 위 앵커 — page[2] 가로 중앙 · 위에서 2,000,000 EMU(= 349.956 px @160dpi). content Y =
     * 2 × 1870.866142 + 349.956397 = 4091.688539 px.
     */
    private fun buildF5AnchorForPageTwo(document: Document): ViewportAnchor = ViewportAnchor(
        pageId = document.pages[2].id,
        pageIndex = 2,
        point = PointEMU(3_780_000L, 2_000_000L)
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
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)
        val hostRootX = AtomicReference(0f)
        val hostRootY = AtomicReference(0f)

        composeTestRule.setContent {
            val density = LocalDensity.current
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
        composeTestRule.waitForIdle()

        val pageTop = measureContentPoint(hostRootX.get(), hostRootY.get(), 0f, 0f)
        val anchorPoint = measureContentPoint(hostRootX.get(), hostRootY.get(), 0f, 4091.688539f)

        assertWithMessage("첫 페이지 top 이 앵커 복원 배치(-2116.93)가 아니다 — 앵커를 무시한 fit-whole 이면 첫 페이지 세로 중앙 배치")
            .that(pageTop.y.toDouble()).isWithin(1.0).of(-2116.93)
        assertWithMessage("앵커 지점이 viewport 세로 정중앙(700.0)에 오지 않는다")
            .that(anchorPoint.y.toDouble()).isWithin(1.0).of(700.0)
    }

    // ============================================================
    // 복원 배치 commit 로그 — fit-whole 선행 commit 없이 앵커 배치 1회로 남는다
    // ============================================================

    @Test
    fun `복원 배치 commit 로그는 fit-whole 선행 없이 앵커 배치로만 남고 저장된 순번을 담는다`() {
        ShadowLog.clear()
        val document = buildF5Document()
        val anchor = buildF5AnchorForPageTwo(document)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)

        composeTestRule.setContent {
            val density = LocalDensity.current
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
                    modifier = Modifier.requiredSize(
                        width = with(density) { fullW.toDp() },
                        height = with(density) { fullH.toDp() }
                    )
                )
            }
        }
        composeTestRule.waitForIdle()

        val centerBasisLogs = ShadowLog.getLogsForTag("EditorCanvas").count { it.msg.startsWith("center basis=") }
        val restoreAnchorLogs = ShadowLog.getLogsForTag("EditorCanvas")
            .filter { it.msg.startsWith("restore anchor ") }

        assertWithMessage("center basis 채록이 1회 이상이어야 한다").that(centerBasisLogs).isAtLeast(1)
        assertWithMessage("restore anchor 채록 수가 center basis 채록 수와 같아야 한다(fit-whole 선행 commit 없음)")
            .that(restoreAnchorLogs.size).isEqualTo(centerBasisLogs)
        assertWithMessage("모든 restore anchor 채록이 저장된 순번(page#=3)을 담아야 한다")
            .that(restoreAnchorLogs.all { it.msg.contains("page#=3") }).isTrue()
    }

    /**
     * 복원 채록은 두 축의 앵커 성분 · 산출 offset 과 적용 축을 함께 싣는다 — 상하 배치. 앵커 X 리터럴 3780000 은
     * [buildF5AnchorForPageTwo] 의 `PointEMU(3_780_000L, …)` 를 다시 적은 것이다.
     *
     * offset 은 F5 EMU 값에서 손 계산한 독립 리터럴이다(@160dpi, 화면 2000 × 1400 의 중앙 (1000, 700)) — 앵커 X =
     * 3,780,000 EMU = 661.417323 px(page 가로 중앙, 모든 page 폭이 같아 교차축 원점 0) → offsetX = 661.417323 − 1000
     * = −338.582677. 앵커 content Y = 4091.688539 px → offsetY = 4091.688539 − 700 = 3391.688539.
     */
    @Test
    fun `상하 배치의 복원 채록은 축과 두 축 성분을 담는다`() {
        val restoreAnchorLogs = composeAndCollectRestoreLogs(PageFlowAxis.VERTICAL)

        assertWithMessage("restore anchor 채록이 1회 이상이어야 한다").that(restoreAnchorLogs).isNotEmpty()
        restoreAnchorLogs.forEach { msg ->
            assertWithMessage("채록에 적용 축이 실려야 한다: $msg").that(msg).contains(" axis=VERTICAL ")
            assertWithMessage("채록에 앵커 X 가 실려야 한다: $msg").that(msg).contains(" x=3780000 ")
            assertWithMessage("채록에 앵커 Y 가 실려야 한다: $msg").that(msg).contains(" y=2000000 ")
            assertWithMessage("채록의 offsetX 가 교차축 산출값이어야 한다: $msg")
                .that(logField(msg, "offsetX")).isWithin(1.0).of(-338.582677)
            assertWithMessage("채록의 offsetY 가 주축 산출값이어야 한다: $msg")
                .that(logField(msg, "offsetY")).isWithin(1.0).of(3391.688539)
        }
    }

    /**
     * 좌우 배치 — 주축이 X 라 X 성분 없이는 복원을 판정할 수 없다. 적용 축이 좌우로 실린다.
     *
     * offsetX 는 손 계산 독립 리터럴이다 — page[2] 의 주축 원점 X = 앞 두 page 폭 누적 2 × 1322.834646 =
     * 2645.669291 px, 앵커 content X = 2645.669291 + 661.417323 = 3307.086614 → offsetX = 3307.086614 − 1000 =
     * 2307.086614(문서 주축 한가운데라 이동 범위 제한에 걸리지 않는다).
     */
    @Test
    fun `좌우 배치의 복원 채록은 좌우 축과 X 성분을 담는다`() {
        val restoreAnchorLogs = composeAndCollectRestoreLogs(PageFlowAxis.HORIZONTAL)

        assertWithMessage("restore anchor 채록이 1회 이상이어야 한다").that(restoreAnchorLogs).isNotEmpty()
        restoreAnchorLogs.forEach { msg ->
            assertWithMessage("채록에 적용 축이 실려야 한다: $msg").that(msg).contains(" axis=HORIZONTAL ")
            assertWithMessage("채록에 앵커 X 가 실려야 한다: $msg").that(msg).contains(" x=3780000 ")
            assertWithMessage("채록의 offsetX 가 주축 산출값이어야 한다: $msg")
                .that(logField(msg, "offsetX")).isWithin(1.0).of(2307.086614)
            assertWithMessage("채록이 저장된 순번(page#=3)을 담아야 한다: $msg").that(msg).contains("page#=3")
        }
    }

    /** 채록 [msg] 의 ` [name]=<수>` 필드 값. 필드가 없으면 실패한다. */
    private fun logField(msg: String, name: String): Double {
        val match = Regex(" $name=(-?[0-9.]+(?:E-?[0-9]+)?)").find(msg)
        assertWithMessage("채록에 $name 필드가 실려야 한다: $msg").that(match).isNotNull()
        return match!!.groupValues[1].toDouble()
    }

    /** [axis] 배치의 F5 문서를 page[2] 앵커로 열고 `restore anchor ` 채록 문구를 모은다. */
    private fun composeAndCollectRestoreLogs(axis: PageFlowAxis): List<String> {
        ShadowLog.clear()
        val document = buildF5Document()
        val anchor = buildF5AnchorForPageTwo(document)
        val viewportManager = ViewportManagerImpl(axis)
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)

        composeTestRule.setContent {
            val density = LocalDensity.current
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
                    pageFlowAxis = axis,
                    restoreAnchor = anchor,
                    modifier = Modifier.requiredSize(
                        width = with(density) { fullW.toDp() },
                        height = with(density) { fullH.toDp() }
                    )
                )
            }
        }
        composeTestRule.waitForIdle()

        return ShadowLog.getLogsForTag("EditorCanvas")
            .map { it.msg }
            .filter { it.startsWith("restore anchor ") }
    }

    /** 대조 — 앵커가 없으면 restore anchor 채록이 0 이고 center basis 채록만 남는다. */
    @Test
    fun `앵커가 없으면 복원 배치 로그가 남지 않는다`() {
        ShadowLog.clear()
        val document = buildF5Document()
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)

        composeTestRule.setContent {
            val density = LocalDensity.current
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
                    modifier = Modifier.requiredSize(
                        width = with(density) { fullW.toDp() },
                        height = with(density) { fullH.toDp() }
                    )
                )
            }
        }
        composeTestRule.waitForIdle()

        val centerBasisLogs = ShadowLog.getLogsForTag("EditorCanvas").count { it.msg.startsWith("center basis=") }
        val restoreAnchorLogs = ShadowLog.getLogsForTag("EditorCanvas").count { it.msg.startsWith("restore anchor ") }

        assertWithMessage("center basis 채록이 1회 이상이어야 한다").that(centerBasisLogs).isAtLeast(1)
        assertWithMessage("앵커가 없으면 restore anchor 채록이 없어야 한다").that(restoreAnchorLogs).isEqualTo(0)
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
            point = PointEMU(25_717_500L, 5_346_000L)
        )
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)
        val hostRootX = AtomicReference(0f)
        val hostRootY = AtomicReference(0f)

        composeTestRule.setContent {
            val density = LocalDensity.current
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
        composeTestRule.waitForIdle()

        val contentOrigin = measureContentPoint(hostRootX.get(), hostRootY.get(), 0f, 0f)

        assertWithMessage("가로 하한 배율 영역에서 콘텐츠 원점 left 가 앵커 X 를 반영하지 않는다")
            .that(contentOrigin.x.toDouble()).isWithin(1.0).of(-125.0)
    }

    // ============================================================
    // 표시 밀도 무관 — EMU 앵커라 density 가 바뀌어도 같은 배치
    // ============================================================

    @Config(manifest = Config.NONE, sdk = [33], qualifiers = "xhdpi")
    @Test
    fun `표시 밀도가 바뀌어도 EMU 앵커는 같은 배치로 수렴한다`() {
        val document = buildF5Document()
        val anchor = buildF5AnchorForPageTwo(document)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)
        val hostRootX = AtomicReference(0f)
        val hostRootY = AtomicReference(0f)

        composeTestRule.setContent {
            val density = LocalDensity.current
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
        composeTestRule.waitForIdle()

        val pageTop = measureContentPoint(hostRootX.get(), hostRootY.get(), 0f, 0f)

        assertWithMessage("xhdpi 에서도 첫 페이지 top 이 160dpi 와 같은 화면 위치로 수렴하지 않는다")
            .that(pageTop.y.toDouble()).isWithin(1.0).of(-2116.93)
    }

    // ============================================================
    // viewport 재측정 — 같은 앵커가 새 viewport 중앙으로 재배치된다(분할 화면 등)
    // ============================================================

    @Test
    fun `viewport 가 재측정되면 같은 앵커가 새 viewport 정중앙으로 재배치된다`() {
        val document = buildF5Document()
        val anchor = buildF5AnchorForPageTwo(document)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)
        val hostRootX = AtomicReference(0f)
        val hostRootY = AtomicReference(0f)
        var stageWidthPx by mutableStateOf(fullW)
        var stageHeightPx by mutableStateOf(fullH)

        composeTestRule.setContent {
            val density = LocalDensity.current
            val wDp: Dp = with(density) { stageWidthPx.toDp() }
            val hDp: Dp = with(density) { stageHeightPx.toDp() }
            Box(modifier = Modifier.requiredSize(width = wDp, height = hDp)) {
                EditorCanvas(
                    document = document,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculatorFor = { viewportManager },
                    inputCoordinateResolverFor = { viewportManager },
                    positionCalculator = positionCalculator,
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
        composeTestRule.waitForIdle()

        val firstPageTop = measureContentPoint(hostRootX.get(), hostRootY.get(), 0f, 0f)
        assertWithMessage("최초 측정 배치가 앵커 첫 컴포지션 오라클과 어긋난다(전제)")
            .that(firstPageTop.y.toDouble()).isWithin(1.0).of(-2116.93)

        // 사용자 조작 없이 viewport 세로만 축소(분할 화면 근사) — 같은 앵커가 새 viewport 정중앙으로.
        stageHeightPx = 1000
        composeTestRule.waitForIdle()

        val resizedPageTop = measureContentPoint(hostRootX.get(), hostRootY.get(), 0f, 0f)
        val resizedAnchorPoint = measureContentPoint(hostRootX.get(), hostRootY.get(), 0f, 4091.688539f)

        assertWithMessage("재측정 뒤 첫 페이지 top 이 새 viewport 기준 배치로 수렴하지 않는다")
            .that(resizedPageTop.y.toDouble()).isWithin(1.0).of(-1512.09)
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
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)
        val hostRootX = AtomicReference(0f)
        val hostRootY = AtomicReference(0f)
        var stageWidthPx by mutableStateOf(fullW)
        var stageHeightPx by mutableStateOf(1)

        composeTestRule.setContent {
            val density = LocalDensity.current
            val wDp: Dp = with(density) { stageWidthPx.toDp() }
            val hDp: Dp = with(density) { stageHeightPx.toDp() }
            Box(modifier = Modifier.requiredSize(width = wDp, height = hDp)) {
                EditorCanvas(
                    document = document,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculatorFor = { viewportManager },
                    inputCoordinateResolverFor = { viewportManager },
                    positionCalculator = positionCalculator,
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
        composeTestRule.waitForIdle()

        stageHeightPx = 200
        composeTestRule.waitForIdle()

        stageHeightPx = fullH
        composeTestRule.waitForIdle()

        val pageTop = measureContentPoint(hostRootX.get(), hostRootY.get(), 0f, 0f)

        assertWithMessage("단계 측정을 거친 뒤 첫 페이지 top 이 단일-shot 측정과 다르다")
            .that(pageTop.y.toDouble()).isWithin(1.0).of(-2116.93)
    }

    // ============================================================
    // 커서 추종 arming — 진입 커서가 복원 뷰포트를 끌어가지 않는다
    // ============================================================

    @Test
    fun `진입 커서의 추종 arming 이 복원 뷰포트를 끌어가지 않는다`() {
        ShadowLog.clear()
        val document = buildF5Document()
        val anchor = buildF5AnchorForPageTwo(document)
        val cursor = Cursor(paragraphId = (document.pages[0] as PermanentPage).flow.paragraphs.first().id, charOffset = 0)
        val layoutEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
            cacheConfig = LayoutCacheConfig.default()
        )
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)
        val hostRootX = AtomicReference(0f)
        val hostRootY = AtomicReference(0f)

        composeTestRule.setContent {
            val density = LocalDensity.current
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
        composeTestRule.waitForIdle()

        val pageTop = measureContentPoint(hostRootX.get(), hostRootY.get(), 0f, 0f)
        val followLogs = ShadowLog.getLogsForTag("EditorCanvas").count { it.msg.startsWith("follow offsetY ") }

        assertWithMessage("진입 커서의 arming 소진 전에 추종이 발화해 복원 배치를 끌어갔다")
            .that(pageTop.y.toDouble()).isWithin(1.0).of(-2116.93)
        assertWithMessage("진입 커서 관측은 arming 으로 소진되어 추종 write 가 발화하지 않아야 한다")
            .that(followLogs).isEqualTo(0)
    }

    // ==============================
    // Fixtures (ViewportAnchorPlacementTest 와 동일 F5·F-wide 구성)
    // ==============================

    /** F5 — A4 세로 5장, 사방 914,400 EMU(1인치) 여백. */
    private fun buildF5Document(): Document = buildDocumentOfSizes(
        List(5) { PageSize.A4 },
        margins = PageMargins(left = 914_400L, top = 914_400L, right = 914_400L, bottom = 914_400L)
    )

    /** F-wide — [CUSTOM 1500×297mm, A4 세로]. 문서 최대 폭이 viewport 대비 매우 넓다. */
    private fun buildFWideDocument(): Document = buildDocumentOfSizes(
        listOf(
            PageSize(widthEmu = 54_000_000L, heightEmu = 10_692_000L),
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
