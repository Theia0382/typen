package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.TestBodies
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.body.BodyKey
import com.starpiece.docunote.domain.document.body.BodyLookup
import com.starpiece.docunote.domain.document.body.BodyStore
import com.starpiece.docunote.domain.document.body.BodyUnavailableException
import com.starpiece.docunote.domain.document.body.MediaBody
import com.starpiece.docunote.domain.document.body.MediaBodyKey
import com.starpiece.docunote.domain.document.body.StrokeBody
import com.starpiece.docunote.domain.document.body.StrokeBodyKey
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.testImage
import com.starpiece.docunote.testMedia
import com.starpiece.docunote.testStroke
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
import com.starpiece.docunote.presentation.compose.toolbar.DocumentColorSnapshot
import com.starpiece.docunote.presentation.image.cache.ScreenOriginalBitmaps
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import com.starpiece.docunote.presentation.rendering.fixtures.NoOpRenderingPipeline
import io.mockk.mockk
import kotlin.math.abs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlin.math.roundToInt
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 실 production [EditorCanvas] 를 호스팅해 스포이드 그림 provider 의 등록 결선
 * (`onDocumentColorSnapshotProviderChanged`)을 실노드로 봉인한다.
 *
 * # 오라클 — 실노드
 *
 * provider 가 내는 값을 산식 재현값이 아니라 편집 캔버스의 실제 노드와 비교한다.
 * - 원점: viewport 노드([EditorCanvasTestTags.VIEWPORT_BOX])의 화면 좌표(반올림). 호스트(2000 × 1400 px)가
 *   테스트 창보다 커서 가운데 정렬로 원점이 `(0, 0)` 이 아니다 — 기록 칸을 쓰지 않는 결선(초기값 `(0, 0)`)과
 *   구별되도록 사전조건으로 단언한다.
 * - 고를 영역: 단일 페이지(A4) 문서의 첫 페이지 앵커 노드([EditorCanvasTestTags.FIRST_PAGE_ANCHOR] —
 *   단일 페이지라 폭이 그 페이지 폭)의 root 경계를 viewport 노드 기준으로 옮기고 viewport 와 교집합한
 *   사각형. 고를 영역은 안쪽 정수화이므로 변마다 ±1px 허용.
 * - 최신값: 호스트 크기를 바꾸면 viewport 크기 · 화면 좌표가 바뀌고 진입 배치가 새 크기로 다시 맞춰져
 *   변환도 바뀐다. 그 뒤 provider 를 다시 부르면 새 viewport 크기의 그림 · 새 노드 화면 좌표의 원점 ·
 *   새 노드 위치의 영역을 낸다(등록 람다와 원점 기록 칸이 앞선 값에 묶이지 않는다). 크기 변경이 노드의
 *   화면 좌표와 첫 페이지 영역을 실제로 옮겼는지는 노드끼리 비교하는 사전조건으로 단언한다(판별면 확보).
 * - 매 호출 새 그림: 아무것도 바꾸지 않고 연달아 불러도 둘째 그림은 첫 그림과 다른 Bitmap 이고, 첫 그림을
 *   해제해도 해제되지 않은 상태다(셀렉터가 모드를 나갈 때 그림을 해제하므로 provider 는 그림을 보관하지 않는다).
 *
 * # guard-first RED
 *
 * 등록 콜백 파라미터만 받고 부르지 않는 스텁에서 provider 를 받지 못해 결선 leg 가 실패한다. 콜백을
 * 넘기지 않아도 캔버스가 뜨는 leg 는 스텁에서도 통과하는 대조다.
 *
 * 렌더 파이프라인은 [NoOpRenderingPipeline] — 이 가드는 그림 화소가 아니라 결선 · 좌표 · 크기를 잰다
 * (화소는 `DocumentColorSnapshotCaptureTest` 가 실 렌더 스택으로 잰다).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorCanvasColorSnapshotProviderTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val notifications = mutableListOf<(suspend () -> DocumentColorSnapshot?)?>()
    private var hostWidth by mutableStateOf(2000)
    private var hostHeight by mutableStateOf(1400)
    private val attached = mutableStateOf(true)

    private fun host(
        registerCallback: Boolean = true,
        document: Document = singleA4Document(),
        editorViewModel: EditorViewModel? = null,
        screenOriginalBitmaps: ScreenOriginalBitmaps? = null,
    ) {
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)
        composeTestRule.setContent {
            val density = LocalDensity.current
            if (attached.value) {
                val size = Modifier.requiredSize(
                    width = with(density) { hostWidth.toDp() },
                    height = with(density) { hostHeight.toDp() }
                )
                Box(modifier = size) {
                    if (registerCallback) {
                        EditorCanvas(
                            document = document,
                            inputMode = InputMode.TextInput,
                            renderingPipeline = NoOpRenderingPipeline(),
                            viewportCalculatorFor = { viewportManager },
                            inputCoordinateResolverFor = { viewportManager },
                            positionCalculator = positionCalculator,
                            editorViewModel = editorViewModel,
                            screenOriginalBitmaps = screenOriginalBitmaps,
                            onDocumentColorSnapshotProviderChanged = { notifications += it },
                            modifier = size
                        )
                    } else {
                        EditorCanvas(
                            document = document,
                            inputMode = InputMode.TextInput,
                            renderingPipeline = NoOpRenderingPipeline(),
                            viewportCalculatorFor = { viewportManager },
                            inputCoordinateResolverFor = { viewportManager },
                            positionCalculator = positionCalculator,
                            modifier = size
                        )
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
    }

    private fun provider(): suspend () -> DocumentColorSnapshot? {
        val latest = notifications.lastOrNull()
        assertWithMessage("편집 캔버스가 스포이드 그림 provider 를 등록하지 않았다").that(latest).isNotNull()
        return latest!!
    }

    private fun boundsInRoot(tag: String): Rect =
        composeTestRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    /** viewport 노드의 화면 좌표(반올림) — 원점 오라클. */
    private fun viewportNodeOriginOnScreen(): IntOffset {
        val origin = composeTestRule.onNodeWithTag(EditorCanvasTestTags.VIEWPORT_BOX)
            .fetchSemanticsNode().layoutInfo.coordinates.positionOnScreen()
        return IntOffset(origin.x.roundToInt(), origin.y.roundToInt())
    }

    /** 첫 페이지 앵커를 viewport 노드 기준으로 옮겨 viewport 와 교집합한 사각형. */
    private fun expectedFirstPageRect(): Rect {
        val viewport = boundsInRoot(EditorCanvasTestTags.VIEWPORT_BOX)
        val page = boundsInRoot(EditorCanvasTestTags.FIRST_PAGE_ANCHOR)
        return page.translate(-viewport.left, -viewport.top)
            .intersect(Rect(0f, 0f, viewport.width, viewport.height))
    }

    private fun assertRectNear(actual: IntRect, expected: Rect) {
        listOf(
            "left" to (actual.left - expected.left),
            "top" to (actual.top - expected.top),
            "right" to (actual.right - expected.right),
            "bottom" to (actual.bottom - expected.bottom),
        ).forEach { (edge, diff) ->
            assertWithMessage("고를 영역 $edge 변이 첫 페이지 노드와 1px 넘게 다르다 — 실제=$actual 기대=$expected")
                .that(abs(diff)).isAtMost(1f)
        }
    }

    @Test
    fun `등록된 provider는 viewport 노드 화면 좌표를 원점으로 첫 페이지 노드 영역을 고를 영역으로 낸다`() {
        host()

        val snapshot = runBlocking { provider().invoke() }

        assertWithMessage("provider 가 그림을 내지 못했다").that(snapshot).isNotNull()
        val viewportOrigin = viewportNodeOriginOnScreen()
        assertWithMessage("사전조건 — viewport 노드 화면 좌표가 (0, 0) 이면 기록 칸을 쓰지 않는 결선(초기값)과 구별되지 않는다")
            .that(viewportOrigin).isNotEqualTo(IntOffset.Zero)
        assertThat(snapshot!!.originOnScreen).isEqualTo(viewportOrigin)
        val viewport = boundsInRoot(EditorCanvasTestTags.VIEWPORT_BOX)
        assertThat(snapshot.bitmap.width).isEqualTo(viewport.width.roundToInt())
        assertThat(snapshot.bitmap.height).isEqualTo(viewport.height.roundToInt())
        assertThat(snapshot.pickableRects).hasSize(1)
        assertRectNear(snapshot.pickableRects.single(), expectedFirstPageRect())
    }

    @Test
    fun `호스트 크기가 바뀐 뒤 다시 부르면 새 viewport 와 노드 위치로 낸다`() {
        host()
        runBlocking { provider().invoke() }?.bitmap?.recycle()
        val originBefore = viewportNodeOriginOnScreen()
        val pageRectBefore = expectedFirstPageRect()

        composeTestRule.runOnUiThread {
            hostWidth = 1600
            hostHeight = 1200
        }
        composeTestRule.waitForIdle()
        val snapshot = runBlocking { provider().invoke() }

        assertWithMessage("크기 변경 뒤 provider 가 그림을 내지 못했다").that(snapshot).isNotNull()
        val viewport = boundsInRoot(EditorCanvasTestTags.VIEWPORT_BOX)
        assertWithMessage("그림 폭이 새 viewport 폭이 아니다").that(snapshot!!.bitmap.width).isEqualTo(viewport.width.roundToInt())
        assertWithMessage("그림 높이가 새 viewport 높이가 아니다").that(snapshot.bitmap.height).isEqualTo(viewport.height.roundToInt())
        val originAfter = viewportNodeOriginOnScreen()
        assertWithMessage("사전조건 — 크기 변경이 viewport 노드 화면 좌표를 옮기지 않았다(원점 최신값 판별면 없음)")
            .that(originAfter).isNotEqualTo(originBefore)
        assertWithMessage("그림 원점이 크기 변경 뒤 viewport 노드 화면 좌표가 아니다")
            .that(snapshot.originOnScreen).isEqualTo(originAfter)
        val pageRectAfter = expectedFirstPageRect()
        val pageRectMoved = listOf(
            pageRectAfter.left - pageRectBefore.left,
            pageRectAfter.top - pageRectBefore.top,
            pageRectAfter.right - pageRectBefore.right,
            pageRectAfter.bottom - pageRectBefore.bottom,
        ).any { abs(it) > 1f }
        assertWithMessage(
            "사전조건 — 크기 변경 뒤 첫 페이지 노드 영역이 1px 넘게 옮겨지지 않았다(변환 최신값 판별면 없음)" +
                " — 전=$pageRectBefore 후=$pageRectAfter"
        ).that(pageRectMoved).isTrue()
        assertRectNear(snapshot.pickableRects.single(), pageRectAfter)
    }

    /**
     * 셀렉터 계약 — 셀렉터는 받은 그림을 스포이드 모드를 나갈 때 해제한다. provider 가 그림을 보관했다가 다시
     * 내면 두 번째 진입이 해제된 그림을 그리고 읽는다. 아무것도 바뀌지 않은 채 연달아 불러도 매번 새 그림이어야 한다.
     */
    @Test
    fun `연달아 부르면 앞 그림 해제와 무관하게 매번 새 그림을 낸다`() {
        host()
        val first = runBlocking { provider().invoke() }
        assertWithMessage("첫 호출에서 provider 가 그림을 내지 못했다").that(first).isNotNull()
        first!!.bitmap.recycle()

        val second = runBlocking { provider().invoke() }

        assertWithMessage("둘째 호출에서 provider 가 그림을 내지 못했다").that(second).isNotNull()
        assertWithMessage("둘째 그림이 첫 그림과 같은 Bitmap 이다(보관한 그림을 다시 냈다)")
            .that(second!!.bitmap).isNotSameInstanceAs(first.bitmap)
        assertWithMessage("둘째 그림이 이미 해제돼 있다").that(second.bitmap.isRecycled).isFalse()
    }

    @Test
    fun `컴포지션을 나가면 provider 등록을 null 로 해제한다`() {
        host()
        assertWithMessage("사전조건 — 등록된 provider 가 없다").that(notifications.lastOrNull()).isNotNull()

        composeTestRule.runOnUiThread { attached.value = false }
        composeTestRule.waitForIdle()

        assertWithMessage("이탈 뒤 마지막 통지가 null 이 아니다").that(notifications.last()).isNull()
    }

    /** 대조 — 등록 콜백을 넘기지 않아도(기본값) 편집 캔버스는 정상으로 뜬다. */
    @Test
    fun `등록 콜백을 넘기지 않아도 편집 캔버스가 뜬다`() {
        host(registerCallback = false)

        composeTestRule.onAllNodesWithTag(EditorCanvasTestTags.VIEWPORT_BOX).assertCountEquals(1)
        assertThat(notifications).isEmpty()
    }

    // ============================================================
    // 원본 대기 — 보이는 페이지의 원본이 메모리에 오를 때까지 그리지 않는다
    // ============================================================

    @Test
    fun `provider는 보이는 페이지 원본이 오를 때까지 그리지 않는다`() {
        val gate = CompletableDeferred<Unit>()
        val (document, viewModel) = documentWithStrokeOn(GatedBodyStore(gate))
        host(document = document, editorViewModel = viewModel)
        val provider = provider()

        val result = CoroutineScope(Dispatchers.Unconfined).async { provider() }
        composeTestRule.waitForIdle()

        assertWithMessage("원본이 오르기 전에 그림을 냈다").that(result.isCompleted).isFalse()
        gate.complete(Unit)
        composeTestRule.waitForIdle()
        assertWithMessage("원본이 오른 뒤에도 그림을 내지 않았다").that(result.isCompleted).isTrue()
        assertThat(runBlocking { result.await() }).isNotNull()
    }

    @Test
    fun `provider는 보이는 페이지 원본을 읽지 못하면 그림 없이 끝난다`() {
        val gate = CompletableDeferred<Unit>()
        val (document, viewModel) = documentWithStrokeOn(GatedBodyStore(gate))
        host(document = document, editorViewModel = viewModel)
        val provider = provider()

        val result = CoroutineScope(Dispatchers.Unconfined).async { provider() }
        gate.completeExceptionally(BodyUnavailableException("gated"))
        composeTestRule.waitForIdle()

        assertThat(result.isCompleted).isTrue()
        assertThat(runBlocking { result.await() }).isNull()
    }

    // ============================================================
    // 원본 비트맵 대기 — 보이는 이미지의 원본 비트맵이 준비될 때까지 그리지 않는다
    // ============================================================

    @Test
    fun `provider는 보이는 이미지의 원본 비트맵이 준비될 때까지 그리지 않는다`() {
        val gate = CompletableDeferred<Unit>()
        val bitmaps = GatedOriginalBitmaps(gate)
        val first = testMedia("media/img-snapshot-1.png")
        val second = testMedia("media/img-snapshot-2.png")
        val (document, viewModel) = documentWithOverlays(
            TestBodies.store,
            listOf(
                testImage(ElementId("i1"), RectEMU(100_000, 100_000, 400_000, 400_000), 1, first, "image/png"),
                testImage(ElementId("i2"), RectEMU(500_000, 100_000, 800_000, 400_000), 2, second, "image/png"),
            ),
        )
        host(document = document, editorViewModel = viewModel, screenOriginalBitmaps = bitmaps)
        val provider = provider()

        val result = CoroutineScope(Dispatchers.Unconfined).async { provider() }
        composeTestRule.waitForIdle()

        assertWithMessage("원본 비트맵이 준비되기 전에 그림을 냈다").that(result.isCompleted).isFalse()
        assertWithMessage("기다린 원본 키").that(bitmaps.awaited).containsExactly(first.key, second.key)
        assertWithMessage("기다린 세션 표지 = 그 ViewModel 의 원본 조회").that(bitmaps.sessions.single()).isSameInstanceAs(viewModel.bodies)
        gate.complete(Unit)
        composeTestRule.waitForIdle()
        assertWithMessage("원본 비트맵이 준비된 뒤에도 그림을 내지 않았다").that(result.isCompleted).isTrue()
        assertThat(runBlocking { result.await() }).isNotNull()
    }

    /** 원본 비트맵 대기가 [gate] 가 열릴 때까지 멈추고, 기다린 원본 키를 모으는 화면 원본 비트맵 면. */
    private class GatedOriginalBitmaps(private val gate: CompletableDeferred<Unit>) : ScreenOriginalBitmaps {
        val awaited = mutableListOf<MediaBodyKey>()
        val sessions = mutableListOf<BodyLookup>()
        override val readyEpoch: StateFlow<Long> = MutableStateFlow(0L)
        override fun retain(keys: Set<MediaBodyKey>) = Unit
        override suspend fun awaitDecoded(bodies: Map<MediaBodyKey, MediaBody>, session: BodyLookup) {
            awaited += bodies.keys
            sessions += session
            gate.await()
        }
    }

    /** 첫 페이지에 [overlays] 를 둔 문서와, 그 문서를 [bodies] 와 함께 설치한 실 ViewModel. */
    private fun documentWithOverlays(bodies: BodyStore, overlays: List<PageElement>): Pair<Document, EditorViewModel> {
        val base = singleA4Document()
        val page = base.pages.single() as PermanentPage
        val withOverlays = PermanentPage(
            id = page.id, pageSettings = page.pageSettings, overlays = overlays, flow = page.flow,
            ephemeralPageIds = page.ephemeralPageIds,
        )
        val document = Document(id = base.id, pages = listOf(withOverlays), metadata = null)
        val viewModel = EditorViewModel(
            editorEngine = EditorEngineImpl(layoutEngine = StubLayoutEngine()),
            initialDocument = document,
            initialBodies = bodies,
        )
        return document to viewModel
    }

    /** 첫 페이지에 획 하나를 둔 문서와, 그 문서를 [bodies] 와 함께 설치한 실 ViewModel. */
    private fun documentWithStrokeOn(bodies: BodyStore): Pair<Document, EditorViewModel> {
        val base = singleA4Document()
        val page = base.pages.single() as PermanentPage
        val stroke = testStroke(
            ElementId("s"), RectEMU(100_000, 100_000, 200_001, 200_001), 2, PenType.PEN, 0, 3f,
            listOf(StrokePoint(100_000, 100_000, 0.5f, 0), StrokePoint(200_000, 200_000, 0.5f, 8)),
        )
        val withStroke = PermanentPage(
            id = page.id, pageSettings = page.pageSettings, overlays = listOf(stroke), flow = page.flow,
            ephemeralPageIds = page.ephemeralPageIds,
        )
        val document = Document(id = base.id, pages = listOf(withStroke), metadata = null)
        val viewModel = EditorViewModel(
            editorEngine = EditorEngineImpl(layoutEngine = StubLayoutEngine()),
            initialDocument = document,
            initialBodies = bodies,
        )
        return document to viewModel
    }

    /** 원본 올리기가 [gate] 가 열릴 때까지 멈추는 저장소 — 열리기 전에는 획 원본이 메모리에 없다. */
    private class GatedBodyStore(private val gate: CompletableDeferred<Unit>) : BodyStore by TestBodies.store {
        @Volatile private var opened = false

        override fun peek(key: StrokeBodyKey): StrokeBody? = if (opened) TestBodies.store.peek(key) else null

        override suspend fun load(keys: Collection<BodyKey>) {
            gate.await()
            opened = true
        }
    }

    private fun singleA4Document(): Document {
        val run = Run(id = RunId.generate(), text = "", format = SimpleTextFormat().toTextFormat())
        val paragraph = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(run))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(pageSize = PageSize.A4, margins = PageMargins.DEFAULT_40MM),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
    }
}
