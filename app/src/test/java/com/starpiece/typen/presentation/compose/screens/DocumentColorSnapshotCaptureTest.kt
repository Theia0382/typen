package com.starpiece.typen.presentation.compose.screens

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Px
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.viewport.TransformState
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.core.rendering.RenderMediaContext
import com.starpiece.typen.core.rendering.RenderTarget
import com.starpiece.typen.core.rendering.RenderingPipeline
import com.starpiece.typen.core.rendering.ViewportManagerImpl
import com.starpiece.typen.core.rendering.assembly.RenderStack
import com.starpiece.typen.core.rendering.assembly.RenderStackAssembler
import com.starpiece.typen.core.rendering.testing.RecordingFormulaRenderer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.typography.adapter.android.FontResolver
import com.starpiece.typen.platform.logging.api.NoOpLogger
import android.graphics.Color
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import com.starpiece.typen.presentation.compose.toolbar.DocumentColorSnapshot
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry

/**
 * [captureDocumentColorSnapshot] 계약 — 스포이드가 색을 고르는 "효과 없는 문서 그림" 과 고를 영역.
 *
 * # 무엇을 재는가
 *
 * - **그림 사상**: 편집 캔버스 graphicsLayer 와 같은 정변환(`screen = (content − offset) · scale +
 *   pivot · (1 − scale)`, pivot = viewport 중앙)으로 문서가 그려지는가 — 빨간 채움 도형 · 흰 용지 ·
 *   페이지 밖 투명 화소를 수기 산출한 bitmap 좌표에서 읽는다.
 * - **고를 영역**: 가시 페이지 사각형을 안쪽으로 정수화(left · top 올림, right · bottom 내림)하고
 *   viewport 와 교집합한 값 — 수기 산출 리터럴과 비교하고, 영역 네 모서리 화소가 불투명인지 본다.
 * - **null 조건**: viewport 미측정 · 가시 페이지 없음 · 고를 영역 없음 · 렌더 예외.
 *
 * # 렌더 스택과 DPI
 *
 * 실 렌더 스택은 [RenderStackAssembler.assembleIsolated] 로 조립하고 렌더러가 읽는 [RenderMediaContext] 의 dpi 를
 * 72 로 둔다(썸네일 매체의 래스터 DPI 와 같은 값). 72 dpi 에서 1 px = 12,700 EMU 다.
 * A4(7,560,000 × 10,692,000 EMU) = 595.2756 × 841.8898 px. 단일 페이지 문서의 페이지 원점은
 * content `(0, 0)` 이다(페이지 간격 없음 · 가로 중심축 정렬에서 최대 폭 = 자기 폭).
 *
 * # guard-first RED
 *
 * 최종 시그니처 스텁(항상 null 반환)에서 그림 · 영역 leg 는 `assertNotNull` 로 실패한다. null 조건
 * leg 는 스텁에서도 통과한다 — viewport 미측정 · 가시 페이지 없음 두 leg 는 같은 실행에서 하네스가
 * 정상임을 보이는 대조 leg 이고, 고를 영역 없음 · 렌더 예외 두 leg 는 그 분기를 지키는 봉인 leg 다
 * (판별력은 분기를 지운 임시 변이에서 실패하는 것으로 확인한다).
 *
 * # 테스트 환경
 *
 * 실 Bitmap 화소를 읽으므로 `@GraphicsMode(NATIVE)` 다(LEGACY 는 화소를 증명하지 못한다).
 * 글리프 래스터 차이를 피하려고 텍스트 없이 도형 · 용지 화소만 단언한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DocumentColorSnapshotCaptureTest : BaseTest() {

    private lateinit var stackAssembler: RenderStackAssembler
    private val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
    private val mediaContext = RenderMediaContext(target = RenderTarget.Screen, dpi = DPI, bodies = TestBodies.store)

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        stackAssembler = RenderStackAssembler(fontResolver = FontResolver(context.assets), logger = NoOpLogger, formulaFonts = TestFormulaFonts, formulaRenderer = RecordingFormulaRenderer(), cropGeometry = DefaultImageCropGeometry())
    }

    /**
     * scale 2.0 · offset (−150, −125) · viewport 400 × 300 · pivot (200, 150).
     *
     * 사상: `sx = (cx + 150) · 2 − 200 = 2cx + 100`, `sy = (cy + 125) · 2 − 150 = 2cy + 100`.
     * - 빨간 도형 bounds content 23.62 ~ 94.49 px(300,000 ~ 1,200,000 EMU) → screen 147.2 ~ 289.0.
     *   표본 (200, 200) → content (50, 50) — 도형 안 → `0xFFFF0000`.
     * - 표본 (350, 150) → content (125, 25) — 페이지 안 · 도형 밖 → 흰 용지 `0xFFFFFFFF`.
     * - 표본 (50, 50) → content (−25, −25) — 페이지 밖 → 투명 `0x00000000`.
     */
    @Test
    fun `그림은 편집 캔버스 정변환과 같은 자리에 문서만 그린다 — 도형 · 흰 용지 · 페이지 밖 투명`() {
        val stack = stackAssembler.assembleIsolated(redSquareDocument())
        val transform = TransformState(scale = 2f, offsetX = Px(-150f), offsetY = Px(-125f))
        val viewport = IntSize(400, 300)

        val snapshot = capture(stack, transform, viewport, origin = IntOffset(0, 0))

        assertWithMessage("스냅샷이 만들어져야 한다").that(snapshot).isNotNull()
        val bitmap = snapshot!!.bitmap
        assertThat(bitmap.width).isEqualTo(400)
        assertThat(bitmap.height).isEqualTo(300)
        assertWithMessage("도형 안 표본 (200,200)").that(bitmap.getPixel(200, 200)).isEqualTo(Color.RED)
        assertWithMessage("용지 표본 (350,150)").that(bitmap.getPixel(350, 150)).isEqualTo(Color.WHITE)
        assertWithMessage("페이지 밖 표본 (50,50)").that(bitmap.getPixel(50, 50)).isEqualTo(Color.TRANSPARENT)
    }

    /**
     * 같은 배치에서 고를 영역 — 페이지 좌상단 screen (100, 100), 우하단은 viewport 로 잘린다.
     * 안쪽 정수화 + 교집합 = `IntRect(100, 100, 400, 300)`. 원점은 받은 값 그대로 실린다.
     */
    @Test
    fun `고를 영역은 가시 페이지와 viewport 의 교집합이고 원점은 viewport 화면 좌표다`() {
        val stack = stackAssembler.assembleIsolated(redSquareDocument())
        val transform = TransformState(scale = 2f, offsetX = Px(-150f), offsetY = Px(-125f))

        val snapshot = capture(stack, transform, IntSize(400, 300), origin = IntOffset(37, 81))

        assertWithMessage("스냅샷이 만들어져야 한다").that(snapshot).isNotNull()
        assertThat(snapshot!!.pickableRects).containsExactly(IntRect(100, 100, 400, 300))
        assertThat(snapshot.originOnScreen).isEqualTo(IntOffset(37, 81))
        assertCornersOpaque(snapshot)
    }

    /**
     * scale 0.5 · offset (0, 0) · viewport 400 × 600 · pivot (200, 300) — 페이지 전체가 viewport 안.
     *
     * 사상: `sx = 0.5cx + 100`, `sy = 0.5cy + 150`.
     * 페이지 screen 사각형 = (100, 150) ~ (100 + 297.6378, 150 + 420.9449) = (100, 150) ~ (397.6378, 570.9449).
     * 안쪽 정수화: right · bottom 내림 → `IntRect(100, 150, 397, 570)`.
     */
    @Test
    fun `고를 영역의 오른쪽 · 아래 변은 내림으로 안쪽 정수화된다`() {
        val stack = stackAssembler.assembleIsolated(redSquareDocument())
        val transform = TransformState(scale = 0.5f, offsetX = Px(0f), offsetY = Px(0f))

        val snapshot = capture(stack, transform, IntSize(400, 600), origin = IntOffset(0, 0))

        assertWithMessage("스냅샷이 만들어져야 한다").that(snapshot).isNotNull()
        assertThat(snapshot!!.pickableRects).containsExactly(IntRect(100, 150, 397, 570))
        assertCornersOpaque(snapshot)
    }

    /**
     * scale 1.0 · offset (−10.4, −20.6) · viewport 400 × 300 — 페이지 좌상단 screen (10.4, 20.6).
     * 안쪽 정수화: left · top 올림 → `IntRect(11, 21, 400, 300)`.
     */
    @Test
    fun `고를 영역의 왼쪽 · 위 변은 올림으로 안쪽 정수화된다`() {
        val stack = stackAssembler.assembleIsolated(redSquareDocument())
        val transform = TransformState(scale = 1f, offsetX = Px(-10.4f), offsetY = Px(-20.6f))

        val snapshot = capture(stack, transform, IntSize(400, 300), origin = IntOffset(0, 0))

        assertWithMessage("스냅샷이 만들어져야 한다").that(snapshot).isNotNull()
        assertThat(snapshot!!.pickableRects).containsExactly(IntRect(11, 21, 400, 300))
        assertCornersOpaque(snapshot)
    }

    /**
     * 페이지 테두리는 화면 전용 표시라 렌더 파이프라인이 그리지 않는다 — 그림의 고를 영역 가장자리 화소는 흰 용지이고,
     * 페이지 밖은 투명이다.
     *
     * scale 2 · offset (−150, −125) · viewport 400 × 300 — 페이지 좌상단 screen (100, 100).
     * - 가장자리 표본 (100, 200) · (300, 100): 고를 영역의 왼쪽 열 · 위 행 — 흰 용지.
     * - 용지 바로 바깥 (99, 200) · (300, 99): 화면 1 px 테두리 띠(screen [99, 100))가 그려지면 이 화소가 `#DDDDDD` 가 된다 —
     *   투명이어야 한다.
     * - 안쪽 이웃 (102, 200) · (300, 102): 흰 용지 — 하네스 정상 대조.
     *
     * scale 0.5 · offset (0, 0) · viewport 400 × 600 — 페이지 screen (100, 150) ~ (397.6378, 570.9449).
     * - 페이지 오른쪽 밖 (398, 300): 용지 바로 바깥 테두리 띠(screen [397.6378, 398.6378))가 그려지면 칠해진다 — 투명이어야
     *   한다.
     */
    @Test
    fun `그림에는 페이지 테두리가 없다 — 가장자리는 흰 용지 · 페이지 밖은 투명`() {
        val stack = stackAssembler.assembleIsolated(redSquareDocument())

        val zoomedIn = capture(
            stack, TransformState(scale = 2f, offsetX = Px(-150f), offsetY = Px(-125f)), IntSize(400, 300), origin = IntOffset(0, 0)
        )
        assertWithMessage("스냅샷이 만들어져야 한다").that(zoomedIn).isNotNull()
        val edge = zoomedIn!!.bitmap
        assertWithMessage("안쪽 이웃 (102,200)").that(edge.getPixel(102, 200)).isEqualTo(0xFFFFFFFF.toInt())
        assertWithMessage("안쪽 이웃 (300,102)").that(edge.getPixel(300, 102)).isEqualTo(0xFFFFFFFF.toInt())
        assertWithMessage("고를 영역 왼쪽 열 (100,200)").that(edge.getPixel(100, 200)).isEqualTo(0xFFFFFFFF.toInt())
        assertWithMessage("고를 영역 위 행 (300,100)").that(edge.getPixel(300, 100)).isEqualTo(0xFFFFFFFF.toInt())
        assertWithMessage("용지 바로 왼쪽 밖 (99,200)").that(edge.getPixel(99, 200)).isEqualTo(0x00000000)
        assertWithMessage("용지 바로 위 밖 (300,99)").that(edge.getPixel(300, 99)).isEqualTo(0x00000000)

        val zoomedOut = capture(
            stack, TransformState(scale = 0.5f, offsetX = Px(0f), offsetY = Px(0f)), IntSize(400, 600), origin = IntOffset(0, 0)
        )
        assertWithMessage("스냅샷이 만들어져야 한다").that(zoomedOut).isNotNull()
        assertWithMessage("페이지 오른쪽 밖 (398,300)")
            .that(zoomedOut!!.bitmap.getPixel(398, 300)).isEqualTo(0x00000000)
    }

    /** 대조 leg — viewport 미측정(0 × 0)이면 그림을 만들지 않는다. */
    @Test
    fun `viewport 가 측정되지 않았으면 null 이다`() {
        val stack = stackAssembler.assembleIsolated(redSquareDocument())

        val snapshot = capture(stack, TransformState.IDENTITY, IntSize(0, 0), origin = IntOffset(0, 0))

        assertThat(snapshot).isNull()
    }

    /** 대조 leg — 가시 페이지가 없으면 그림을 만들지 않는다. */
    @Test
    fun `가시 페이지가 없으면 null 이다`() {
        val stack = stackAssembler.assembleIsolated(redSquareDocument())

        val snapshot = captureDocumentColorSnapshot(
            document = stack.document,
            viewportPages = emptyList(),
            transformState = TransformState.IDENTITY,
            viewportSize = IntSize(400, 300),
            viewportOriginOnScreen = IntOffset(0, 0),
            mediaContext = mediaContext,
            renderingPipeline = stack.pipeline,
            inputCoordinateResolver = viewportManager,
        )

        assertThat(snapshot).isNull()
    }

    /**
     * 가시 페이지가 있어도 고를 영역이 비면 null 이다. 가시 페이지 산출은 세로만 거르므로
     * scale 1 · offset (1000, 0) 에서 페이지는 가시 목록에 남지만 screen x 가 −1000 ~ −404.7 로
     * viewport 왼쪽 밖이다 — 교집합이 비어 그림을 만들지 않는다.
     */
    @Test
    fun `가시 페이지가 viewport 와 겹치지 않으면 null 이다`() {
        val stack = stackAssembler.assembleIsolated(redSquareDocument())
        val transform = TransformState(scale = 1f, offsetX = Px(1000f), offsetY = Px(0f))
        val viewport = IntSize(400, 300)
        val viewportPages = viewportManager.getPageViewports(
            document = stack.document,
            transformState = transform,
            viewportSize = viewport,
            dpi = DPI,
        )
        assertWithMessage("세로로는 가시 페이지가 있어야 한다").that(viewportPages).isNotEmpty()

        val snapshot = capture(stack, transform, viewport, origin = IntOffset(0, 0))

        assertThat(snapshot).isNull()
    }

    /**
     * 렌더 중 예외가 나면 그림을 버리고 null 이다. scale 1 · offset (0, 0) · viewport 400 × 300 이면
     * 고를 영역 `IntRect(0, 0, 400, 300)` 이 있으므로 렌더까지 간다 — 렌더가 한 번 불렸음을 함께
     * 확인해 앞 단계의 null 조건으로 통과하지 않게 한다.
     */
    @Test
    fun `렌더 중 예외가 나면 null 이다`() {
        val stack = stackAssembler.assembleIsolated(redSquareDocument())
        val viewport = IntSize(400, 300)
        val viewportPages = viewportManager.getPageViewports(
            document = stack.document,
            transformState = TransformState.IDENTITY,
            viewportSize = viewport,
            dpi = DPI,
        )
        val failingPipeline = mockk<RenderingPipeline>()
        every { failingPipeline.renderViewport(any(), any(), any(), any(), any()) } throws
            IllegalStateException("렌더 실패")

        val snapshot = captureDocumentColorSnapshot(
            document = stack.document,
            viewportPages = viewportPages,
            transformState = TransformState.IDENTITY,
            viewportSize = viewport,
            viewportOriginOnScreen = IntOffset(0, 0),
            mediaContext = mediaContext,
            renderingPipeline = failingPipeline,
            inputCoordinateResolver = viewportManager,
        )

        assertThat(snapshot).isNull()
        verify(exactly = 1) { failingPipeline.renderViewport(any(), any(), any(), any(), any()) }
    }

    private fun capture(
        stack: RenderStack,
        transform: TransformState,
        viewport: IntSize,
        origin: IntOffset,
    ): DocumentColorSnapshot? {
        val viewportPages = viewportManager.getPageViewports(
            document = stack.document,
            transformState = transform,
            viewportSize = viewport,
            dpi = DPI,
        )
        return captureDocumentColorSnapshot(
            document = stack.document,
            viewportPages = viewportPages,
            transformState = transform,
            viewportSize = viewport,
            viewportOriginOnScreen = origin,
            mediaContext = mediaContext,
            renderingPipeline = stack.pipeline,
            inputCoordinateResolver = viewportManager,
        )
    }

    /** 고를 영역 네 모서리 화소가 불투명(알파 `0xFF`)인지 — 안쪽 정수화의 보증. */
    private fun assertCornersOpaque(snapshot: DocumentColorSnapshot) {
        snapshot.pickableRects.forEach { rect ->
            listOf(
                rect.left to rect.top,
                rect.right - 1 to rect.top,
                rect.left to rect.bottom - 1,
                rect.right - 1 to rect.bottom - 1,
            ).forEach { (x, y) ->
                assertWithMessage("모서리 ($x,$y) 알파")
                    .that(Color.alpha(snapshot.bitmap.getPixel(x, y)))
                    .isEqualTo(0xFF)
            }
        }
    }

    /** A4 단일 페이지 + 빨간 채움 사각형(300,000 ~ 1,200,000 EMU) — 텍스트 없음. */
    private fun redSquareDocument(): Document {
        val square = ShapeElement(
            id = ElementId("shape-eyedropper-capture"),
            bounds = RectEMU(left = Emu(300_000), top = Emu(300_000), right = Emu(1_200_000), bottom = Emu(1_200_000)),
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(Emu(300_000), Emu(300_000)), PointEMU(Emu(1_200_000), Emu(1_200_000)))
            ),
            style = ShapeStyle.DEFAULT.withFillColor(Color.RED)
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = listOf(square),
            flow = TextFlow(paragraphs = emptyList())
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
    }

    private companion object {
        /** 그림의 매체 문맥 dpi — 썸네일 매체의 래스터 DPI 와 같은 값. */
        const val DPI = 72f
    }
}
