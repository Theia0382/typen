package com.starpiece.typen.application.viewmodel.element

import com.starpiece.typen.document.Emu
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.ImageCrop
import com.starpiece.typen.document.ImageStyle
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.HandlePosition
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.math.abs
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry

/**
 * 리사이즈·crop 이 페이지 벽을 따라 미끄러지는지 가드한다 — 벽 쪽으로 미는 성분만 멈추고 다른 성분은 포인터를
 * 그대로 따른다(벽 따라 미끄러짐). 두 성분이 함께 움직이는 회전 도형 · 회전 이미지 crop · 이미지 꼭짓점이 대상이다.
 * 뒤집힘 통과 · 두 벽 모서리 · 멈출 성분 · 무작위 연속성은 [ElementAxisWallSlideGuardTest] 가 가드한다.
 *
 * - **변 앞 정지 없음**: 포인터가 벽 너머면 어떤 변이 벽(잉크 기준)에 닿는다.
 * - **진동 없음**: 벽에 닿은 뒤 포인터를 한 방향으로 계속 끌면 경계 값이 한 방향으로만 움직인다 —
 *   조각난 허용 집합 위의 이분 탐색처럼 프레임마다 튀지 않는다. 단조성 판정은 절사 오차 [SLACK] 을 허용한다.
 * - **따라가는 성분은 포인터 방향**: 벽을 따라가는 성분에서 끄는 모서리가 포인터와 반대로 움직이지 않는다.
 *
 * A4 세로 오른쪽 벽 7,560,000. 도형은 기본 2pt 선(잉크 돌출 12,700), 이미지는 테두리 없음(돌출 0).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ElementWallSlideGuardTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var documentFlow: MutableStateFlow<Document>

    private val pageId: PageId = PageId.generate()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        editorViewModel = mockk(relaxed = true)
        documentFlow = MutableStateFlow(documentWith(emptyList()))
        every { editorViewModel.document } returns documentFlow.asStateFlow()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // ========================================
    // G11-1 한 번에 큰 변위 — 변 앞 정지 없음
    // ========================================

    /**
     * 45.17° 회전 사각형(실기기 E 저장본과 같은 기하)을 위쪽 변 근처 · 벽 안쪽(가시 top 300,000 · right
     * 6,600,000)에 두고 TOP_RIGHT 를 한 번에 (+1,726,400, +1,726,400) 끈다. 0° < θ < 90° 의 TOP_RIGHT 는 끄는
     * 모서리가 곧 오른쪽 끝이고 포인터 변위만큼 움직이므로 벽 제약은 dx 한 성분에만 민감하다 — x 를 멈추고 y 는 포인터를
     * 따라 결과는 (벽까지의 dx, 포인터 dy 전량) 이다. 기대: 잉크 right 가 벽에 닿고, 끄는 모서리 y 가 +1,726,400 을 따른다.
     * (순차 절차는 X 를 y = 0 자세의 위쪽 변에 먼저 막혀 어느 변에도 닿지 않은 채 멈춘다.)
     */
    @Test
    fun `G11-1 one big rotated corner drag reaches the wall and follows the pointer y`() = runTest {
        val base = rectangle(5_678_977, 2_240_818, 9_216_925, 3_934_786, 45.170948f, -1_926_960, -378_083)
        val start = base.displayBoundsEmu()
        val shape = base.translated(Emu(6_600_000L - start.right.value), Emu(300_000L - start.top.value))
        documentFlow.value = documentWith(listOf(shape))
        val controller = shapeController(backgroundScope)
        controller.select(shape.id)
        controller.beginTransform()
        val startTopRight = topRight(shape)

        controller.resize(HandlePosition.TOP_RIGHT, Emu(1_726_400L), Emu(1_726_400L))

        val result = controller.selectedElement.value!!
        val inkRight = result.inkBoundsEmu().right
        assertTrue("잉크 right $inkRight 가 벽 7,560,000 에 닿아야 한다", inkRight.value in (7_560_000L - SLACK)..7_560_000L)
        val followedY = topRight(result).y - startTopRight.y
        assertTrue("끄는 모서리 y 이동 $followedY 가 포인터 y 1,726,400 을 따라야 한다", abs((followedY - Emu(1_726_400L)).value) <= SLACK)
    }

    // ========================================
    // G11-2 · G11-3 · G11-4 증분 drag — 진동 · 무추종 · 역방향 없음
    // ========================================

    /** 45° 정사각형 TOP_RIGHT 를 (+s, +s), s = 57,150 × k 로 벽 너머까지 — top 수열이 한 방향으로만 움직인다. */
    @Test
    fun `G11-2 incremental rotated corner drag past the wall does not oscillate`() = runTest {
        val tops = dragRotatedSquare(HandlePosition.TOP_RIGHT, xSign = 1, ySign = 1).map { it.displayBoundsEmu().top }
        assertMonotone("top", tops)
    }

    /** 45° 정사각형 TOP_RIGHT 를 (+s, −s) — 벽에 닿은 뒤에도 top 이 포인터 y(위쪽)를 따라 줄어든다. */
    @Test
    fun `G11-3 rotated corner dragged up along the wall follows the pointer`() = runTest {
        val tops = dragRotatedSquare(HandlePosition.TOP_RIGHT, xSign = 1, ySign = -1).map { it.displayBoundsEmu().top }
        assertNonIncreasing("top", tops)
        assertTrue("마지막 top ${tops.last()} 이 처음 ${tops.first()} 보다 위여야 한다", tops.last() < tops.first())
    }

    /** 45° 정사각형 BOTTOM_RIGHT 를 (+s, +s) — 끄는 BR 모서리 y 가 포인터 y 와 반대로(위로) 가지 않는다. */
    @Test
    fun `G11-4 dragged bottom right corner does not move against the pointer`() = runTest {
        val cornerYs = dragRotatedSquare(HandlePosition.BOTTOM_RIGHT, xSign = 1, ySign = 1).map { bottomRight(it).y }
        assertNonDecreasing("BR corner y", cornerYs)
    }

    // ========================================
    // G11-5 회전 없는 이미지 꼭짓점 — 변 앞 정지 없음
    // ========================================

    /**
     * 이미지 (5,500,000, 3,000,000)-(6,500,000, 4,000,000) BOTTOM_RIGHT (+s, −0.25s). 꼭짓점 배율
     * `1 + (dx + dy)/2,000,000` 이라 right = 6,500,000 + (dx + dy)/2, 벽 조건 `dx + dy ≤ 2,120,000`. s = 3,000,000 ·
     * 5,000,000 은 dx + dy = 2,250,000 · 3,750,000 으로 벽 너머 → 두 성분의 민감도가 같아(동률) 오른쪽 변의 축 x 를 멈추고
     * y 는 포인터를 따라 벽에 닿는다.
     */
    @Test
    fun `G11-5 unrotated image corner dragged past the wall reaches it even with a shrinking cross component`() = runTest {
        for (s in listOf(3_000_000L, 5_000_000L)) {
            val right = resizeImage(HandlePosition.BOTTOM_RIGHT, s, -s / 4).displayBoundsEmu().right
            assertTrue("s=$s right $right 가 벽 7,560,000 에 닿아야 한다", right.value in (7_560_000L - SLACK)..7_560_000L)
        }
    }

    /** 대조 — 직교 성분이 이미지를 키우는 방향은 순차 절차도 벽에서 멈춘다. */
    @Test
    fun `G11-5 control — growing cross component reaches the wall`() = runTest {
        val right = resizeImage(HandlePosition.BOTTOM_RIGHT, 3_000_000L, 750_000L).displayBoundsEmu().right
        assertTrue("right $right", right.value in (7_560_000L - SLACK)..7_560_000L)
    }

    /** 대조 — s = 2,000,000 은 dx + dy = 1,500,000 으로 벽 전이라 무clamp 항등 (right 7,250,000). */
    @Test
    fun `G11-5 control — pointer before the wall is identity`() = runTest {
        assertEquals(Emu(7_250_000L), resizeImage(HandlePosition.BOTTOM_RIGHT, 2_000_000L, -500_000L).displayBoundsEmu().right)
    }

    // ========================================
    // G11-6 회전 이미지 crop 꼭짓점 — 진동 없음
    // ========================================

    /**
     * 45° 이미지 crop (0.4, 0.4, 0.6, 0.6) 창의 CROP_TOP_RIGHT 를 (+s, +s), s = 57,150 × k 로 벽 너머까지 —
     * top 수열이 한 방향으로만 움직인다.
     */
    @Test
    fun `G11-6 rotated crop corner dragged past the wall does not oscillate`() = runTest {
        val image = testImage(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(5_500_000L), Emu(3_000_000L), Emu(6_500_000L), Emu(4_000_000L)),
            zOrder = 0,
            media = testMedia("media/img-crop-rotated.png"),
            mimeType = "image/png",
            transform = ElementTransform(rotation = 45f),
            style = ImageStyle(crop = ImageCrop(0.4f, 0.4f, 0.6f, 0.6f))
        )
        documentFlow.value = documentWith(listOf(image))
        val controller = imageController(backgroundScope)
        controller.select(image.id)
        controller.enterCropMode()
        controller.beginTransform()
        val grab = PointEMU(Emu(6_700_000L), Emu(2_800_000L))

        val tops = (0..22).map { k ->
            val s = STEP * k
            controller.crop(HandlePosition.CROP_TOP_RIGHT, grab, PointEMU(grab.x + Emu(s), grab.y + Emu(s)))
            controller.selectedElement.value!!.displayBoundsEmu().top
        }

        assertMonotone("crop top", tops)
    }

    // ========================================
    // G11-8 · G11-9 봉인 leg — 경계가 변위의 1차식이 아닌 구간
    // ========================================

    /**
     * 30° 회전 이미지 (5,900,000, 3,000,000)-(6,900,000, 4,000,000) crop (0.25, 0.25, 0.75, 0.75) — 원본 frame 은
     * (5,400,000, 2,500,000)-(7,400,000, 4,500,000) 이다. CROP_TOP_RIGHT 를 (+s, −s) 로 끌면 로컬 변위는
     * (0.366s, −1.366s) 라, 창 윗변이 먼저 원본 frame 한계(`ImageCropGeometry.adjustCropRect` 의 coerceIn)에
     * 닿는다(s ≥ 366,025 — k = 7). 그 뒤 윗변은 변위에 무관해지고(후보가 변위의 1차식이 아니다) 오른쪽 변만
     * 자라, 잉크 right = 6,900,000 + (500,000 + 0.366s)·cos 30° 가 벽 7,560,000 에 닿는다(s ≥ 716,200 — k = 13).
     * 두 변이 모두 막힌 뒤 결과는 멈춘다.
     *
     * 모든 프레임에서 결과가 엄격 허용이고, frame 한계가 벽보다 먼저 오며, 마지막 프레임이 벽에 닿고, 경계가
     * 튀지 않는다.
     */
    @Test
    fun `G11-8 rotated crop corner past the frame limit stays allowed and does not oscillate`() = runTest {
        val image = testImage(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(5_900_000L), Emu(3_000_000L), Emu(6_900_000L), Emu(4_000_000L)),
            zOrder = 0,
            media = testMedia("media/img-crop-frame.png"),
            mimeType = "image/png",
            transform = ElementTransform(rotation = 30f),
            style = ImageStyle(crop = ImageCrop(0.25f, 0.25f, 0.75f, 0.75f))
        )
        documentFlow.value = documentWith(listOf(image))
        val controller = imageController(backgroundScope)
        controller.select(image.id)
        controller.enterCropMode()
        controller.beginTransform()
        val reference = image.inkBoundsEmu()
        val grab = topRightOf(image)

        val elements = (1..40).map { k ->
            val s = STEP * k
            controller.crop(HandlePosition.CROP_TOP_RIGHT, grab, PointEMU(grab.x + Emu(s), grab.y - Emu(s)))
            controller.selectedElement.value!!
        }
        val results = elements.map { it.inkBoundsEmu() }

        val frameFrame = elements.indexOfFirst { it.style.crop?.top == 0f }
        val wallFrame = results.indexOfFirst { 7_560_000L - it.right.value <= SLACK }
        assertTrue("창 윗변이 frame 한계에 닿아야 한다", frameFrame >= 0)
        assertTrue("frame 한계($frameFrame)가 벽($wallFrame)보다 먼저여야 한다", wallFrame > frameFrame)
        for (ink in results) assertTrue("엄격 허용: $ink", overflowNotIncreased(ink, reference))
        assertTrue("벽 접촉: ${results.last()}", 7_560_000L - results.last().right.value <= SLACK)
        assertMonotone("crop top", results.map { it.top })
        assertMonotone("crop right", results.map { it.right })
    }

    /**
     * 30° 회전 직각삼각형 POLYGON 의 TOP_RIGHT 를 (+s, −s)(다각형이 커지는 방향)로 벽 너머까지 — 가시 경계의 변이
     * "정점별 1차식의 최댓값" 이라 조각별 1차다. 모든 프레임에서 엄격 허용이고, 포인터가 벽 너머면 어떤 변이
     * 한계에 닿으며(변 앞 정지 없음), 벽에 닿은 뒤 경계가 튀지 않는다.
     *
     * 윗변이 아랫변을 넘어 거울상으로 뒤집히는 (+s, +s) 입력은 G14-7(ElementAxisWallSlideGuardTest)이 본다.
     */
    @Test
    fun `G11-9 rotated polygon corner past the wall stays allowed and reaches the wall`() = runTest {
        val polygon = ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(5_500_000L), Emu(3_000_000L), Emu(6_500_000L), Emu(4_000_000L)),
            zOrder = 0,
            shapeType = ShapeType.POLYGON,
            geometry = ShapeGeometry(
                vertices = listOf(
                    PointEMU(Emu(5_500_000L), Emu(3_000_000L)),
                    PointEMU(Emu(6_500_000L), Emu(4_000_000L)),
                    PointEMU(Emu(5_500_000L), Emu(4_000_000L))
                )
            ),
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform(rotation = 30f)
        )
        documentFlow.value = documentWith(listOf(polygon))
        val controller = shapeController(backgroundScope)
        controller.select(polygon.id)
        controller.beginTransform()
        val reference = polygon.inkBoundsEmu()

        val results = (1..40).map { k ->
            val s = STEP * k
            controller.resize(HandlePosition.TOP_RIGHT, Emu(s), Emu(-s))
            controller.selectedElement.value!!.inkBoundsEmu()
        }

        for (ink in results) assertTrue("엄격 허용: $ink", overflowNotIncreased(ink, reference))
        val last = results.last()
        assertTrue("벽 접촉: $last", 7_560_000L - last.right.value <= SLACK || last.top <= Emu(SLACK))
        assertMonotone("polygon top", results.map { it.top })
        // 벽에 닿는 프레임에서 아랫변의 방향이 한 번 바뀐다(닿기 전엔 커지고, 닿은 뒤엔 벽을 따라 미끄러진다) —
        // 진동 판정은 닿은 뒤 구간에서 한다.
        val sliding = results.drop(results.indexOfFirst { 7_560_000L - it.right.value <= SLACK })
        assertTrue("벽에 닿은 뒤 구간이 있어야 한다", sliding.size >= 10)
        assertMonotone("sliding right", sliding.map { it.right })
        assertMonotone("sliding bottom", sliding.map { it.bottom })
    }

    // ========================================
    // helpers
    // ========================================

    /** 45° 정사각형 (5,500,000, 3,000,000)-(6,500,000, 4,000,000) 을 [handle] 로 (xSign·s, ySign·s) 증분 drag. */
    private fun kotlinx.coroutines.test.TestScope.dragRotatedSquare(
        handle: HandlePosition,
        xSign: Int,
        ySign: Int
    ): List<ShapeElement> {
        val shape = rectangle(5_500_000, 3_000_000, 6_500_000, 4_000_000, 45f)
        documentFlow.value = documentWith(listOf(shape))
        val controller = shapeController(backgroundScope)
        controller.select(shape.id)
        controller.beginTransform()
        return (1..30).map { k ->
            val s = STEP * k
            controller.resize(handle, Emu(xSign * s), Emu(ySign * s))
            controller.selectedElement.value!!
        }
    }

    private fun kotlinx.coroutines.test.TestScope.resizeImage(handle: HandlePosition, dx: Long, dy: Long): ImageElement {
        val image = testImage(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(5_500_000L), Emu(3_000_000L), Emu(6_500_000L), Emu(4_000_000L)),
            zOrder = 0,
            media = testMedia("media/img-fixture.png"),
            mimeType = "image/png",
            transform = ElementTransform.IDENTITY,
            style = ImageStyle.DEFAULT
        )
        documentFlow.value = documentWith(listOf(image))
        val controller = imageController(backgroundScope)
        controller.select(image.id)
        controller.beginTransform()
        controller.resize(handle, Emu(dx), Emu(dy))
        return controller.selectedElement.value!!
    }

    private fun assertMonotone(label: String, values: List<Emu>) {
        val up = values.zipWithNext().all { (a, b) -> (b - a).value >= -SLACK }
        val down = values.zipWithNext().all { (a, b) -> (b - a).value <= SLACK }
        assertTrue("$label 수열이 한 방향이어야 한다: $values", up || down)
    }

    private fun assertNonIncreasing(label: String, values: List<Emu>) {
        assertTrue("$label 수열이 늘지 않아야 한다: $values", values.zipWithNext().all { (a, b) -> (b - a).value <= SLACK })
    }

    private fun assertNonDecreasing(label: String, values: List<Emu>) {
        assertTrue("$label 수열이 줄지 않아야 한다: $values", values.zipWithNext().all { (a, b) -> (b - a).value >= -SLACK })
    }

    private fun overflowNotIncreased(candidate: RectEMU, reference: RectEMU): Boolean =
        com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement().overflowNotIncreased(candidate, reference, A4)

    private fun topRightOf(image: ImageElement): PointEMU = image.transform.transformedCorners(image.bounds)[1]

    private fun topRight(shape: ShapeElement): PointEMU = shape.transform.transformedCorners(shape.bounds)[1]

    private fun bottomRight(shape: ShapeElement): PointEMU = shape.transform.transformedCorners(shape.bounds)[2]

    private fun shapeController(scope: CoroutineScope) = ElementTransformController(
        editorViewModel = editorViewModel,
        rebuilder = ShapeElementRebuilder(),
        elementType = ShapeElement::class,
        scope = scope,
        placement = DefaultElementPagePlacement(),
        cropGeometry = DefaultImageCropGeometry()
    )

    private fun imageController(scope: CoroutineScope) = ElementTransformController(
        editorViewModel = editorViewModel,
        rebuilder = ImageElementRebuilder(),
        elementType = ImageElement::class,
        scope = scope,
        placement = DefaultElementPagePlacement(),
        cropGeometry = DefaultImageCropGeometry()
    )

    private fun rectangle(
        left: Long,
        top: Long,
        right: Long,
        bottom: Long,
        rotation: Float,
        offsetX: Long = 0L,
        offsetY: Long = 0L
    ): ShapeElement = ShapeElement(
        id = ElementId.generate(),
        bounds = RectEMU(Emu(left), Emu(top), Emu(right), Emu(bottom)),
        zOrder = 0,
        shapeType = ShapeType.RECTANGLE,
        geometry = ShapeGeometry(vertices = listOf(PointEMU(Emu(left), Emu(top)), PointEMU(Emu(right), Emu(bottom)))),
        style = ShapeStyle.DEFAULT,
        transform = ElementTransform(offsetX = Emu(offsetX), offsetY = Emu(offsetY), rotation = rotation)
    )

    private fun documentWith(overlays: List<PageElement>): Document {
        val base = Document.createEmpty()
        val basePage = base.pages.first() as PermanentPage
        val page = PermanentPage(
            id = pageId,
            pageSettings = PageSettings.DEFAULT,
            overlays = overlays,
            flow = basePage.flow,
            ephemeralPageIds = emptyList()
        )
        return Document(id = base.id, pages = listOf<Page>(page), metadata = null)
    }

    private companion object {
        /** 증분 drag 한 프레임 — 10px @160dpi. */
        const val STEP = 57_150L

        /** A4 세로 페이지 사각형. */
        val A4 = RectEMU(Emu(0L), Emu(0L), Emu(7_560_000L), Emu(10_692_000L))

        /** 단조성 · 벽 접촉 판정의 허용 오차 — 법선 후퇴 상한(256 EMU) 두 배. 1px = 5,715 EMU 보다 충분히 작다. */
        const val SLACK = 512L
    }
}
