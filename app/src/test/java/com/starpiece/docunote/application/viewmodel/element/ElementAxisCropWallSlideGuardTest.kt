package com.starpiece.docunote.application.viewmodel.element

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.inkBoundsEmu
import com.starpiece.docunote.domain.image.model.ImageCrop
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.layout.ElementPagePlacement
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Random
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * 회전 이미지 crop 이 벽에 닿으면 벽 쪽으로 미는 성분만 멈추고 다른 성분은 손가락을 따른다 — 원본 끝(더 넓힐 수 없는
 * frame 한계)에 닿기 전까지는 따라가고, 원본 끝과 페이지 벽에 함께 걸리면 그 모양에서 멈춘다. 페이지 벽이 없으면
 * 지금처럼 원본 끝에 닿은 변만 멈추고 다른 변은 따라간다.
 *
 * - **원본 끝까지 추종**: 벽을 따라 끄는 동안 따라가는 성분이 손가락을 따르고, 창의 변이 원본 끝에 닿으면 멈춘다.
 * - **원본 끝 + 벽 = 멈춤**: 두 곳에 모두 닿으면 창이 그대로다(원본 끝에서 도로 내려오지 않는다).
 * - **벽이 없으면 그대로**: 결과가 포인터를 그대로 쓴 crop 창과 같다.
 * - **연속**: 결과 창 네 모서리의 프레임 간 이동이 포인터 이동의 상한 배수를 넘지 않는다.
 *
 * A4 세로(오른쪽 벽 7,560,000). 이미지는 테두리 없음(잉크 돌출 0). 1프레임 s = 57,150 EMU.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ElementAxisCropWallSlideGuardTest : BaseTest() {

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
    // G14-8 ① 원본 끝까지 추종 뒤 멈춤
    // ========================================

    /**
     * 45° 회전 이미지 2,000,000 × 1,400,000(crop 0.2~0.8)을 잉크 right 7,560,000 · top 2,000,000 에 두고 CROP_TOP_RIGHT 를
     * (+s, +s). 오른쪽 벽이 가로를 막아 가로를 멈추고 세로를 따른다 — 창 오른변이 원본 끝에 닿을 때까지 잉크 top 이 프레임마다
     * 28,575 씩 내려가고, 닿은 뒤로는 창이 그대로다.
     */
    @Test
    fun `G14-8 rotated crop follows along the wall until the frame edge then stops`() = runTest {
        val image = image(0, 0, 2_000_000, 1_400_000, 45f, ImageCrop(0.2f, 0.2f, 0.8f, 0.8f)).let { im ->
            val ink = im.inkBoundsEmu(); ImageElementRebuilder().rebuildMoved(im, 7_560_000L - ink.right, 2_000_000L - ink.top)
        }
        val grab = image.transform.transformedCorners(image.bounds)[1]
        val pts = straight(1.0, 1.0, 50)
        val frames = crop(image, HandlePosition.CROP_TOP_RIGHT, grab, pts)
        val reach = frames.indexOfFirst { atFrameRight(it) }
        assertTrue("창 오른변이 원본 끝에 닿아야 한다", reach > 0)
        var top = image.inkBoundsEmu().top
        for (i in 0 until reach) {
            val t = frames[i].inkBoundsEmu().top
            assertTrue("k=${i + 1} 잉크 top 이 28,575 씩 내려가야 한다: ${t - top}", abs(t - top - 28_575L) <= SLACK)
            top = t
        }
        val held = frames[reach].inkBoundsEmu()
        for ((i, e) in frames.withIndex().drop(reach)) {
            assertTrue("k=${i + 1} 원본 끝 도달 뒤 그대로여야 한다: ${e.inkBoundsEmu()} vs $held", same(e.inkBoundsEmu(), held, SLACK))
        }
        for (e in frames) assertTrue("잉크 right ${e.inkBoundsEmu().right} ≤ 7,560,000", e.inkBoundsEmu().right <= 7_560_000L)
        assertContinuous(image, frames, pts, 2.0)
    }

    // ========================================
    // G14-8 ② 원본 끝과 벽에 함께 걸리면 멈춘다
    // ========================================

    /** G11-8 fixture — 창 윗변이 원본 끝에 먼저 닿고 오른쪽이 벽에 닿으면, 그 뒤로 창이 그대로이고 윗변이 원본 끝에 머문다. */
    @Test
    fun `G14-8 frame edge and wall together hold the window`() = runTest {
        val image = image(5_900_000, 3_000_000, 6_900_000, 4_000_000, 30f, ImageCrop(0.25f, 0.25f, 0.75f, 0.75f))
        val grab = image.transform.transformedCorners(image.bounds)[1]
        val frames = crop(image, HandlePosition.CROP_TOP_RIGHT, grab, straight(1.0, -1.0, 40))
        val wall = frames.indexOfFirst { 7_560_000L - it.inkBoundsEmu().right <= SLACK }
        assertTrue("벽에 닿아야 한다", wall >= 0)
        val held = frames[wall].inkBoundsEmu()
        for ((i, e) in frames.withIndex().drop(wall)) {
            assertTrue("k=${i + 1} 두 곳 도달 뒤 그대로여야 한다: ${e.inkBoundsEmu()} vs $held", same(e.inkBoundsEmu(), held, SLACK))
            assertEquals("k=${i + 1} 창 윗변이 원본 끝에 머문다", 0f, e.style.crop!!.top)
        }
    }

    // ========================================
    // G14-8 ③ 벽이 없으면 지금과 같다
    // ========================================

    /** 페이지 가운데 30° 이미지 crop — 매 프레임 결과 창이 포인터를 그대로 쓴 crop 창과 ±2 EMU. */
    @Test
    fun `G14-8 crop without a wall is unchanged`() = runTest {
        val image = image(3_000_000, 4_000_000, 4_000_000, 5_000_000, 30f, ImageCrop(0.25f, 0.25f, 0.75f, 0.75f))
        val grab = image.transform.transformedCorners(image.bounds)[1]
        val pts = straight(1.0, -1.0, 30)
        val frames = crop(image, HandlePosition.CROP_TOP_RIGHT, grab, pts)
        for ((i, e) in frames.withIndex()) {
            val expected = pointerWindow(image, HandlePosition.CROP_TOP_RIGHT, grab, pts[i])
            assertTrue("k=${i + 1} 결과 창 ${e.bounds} 이 포인터 창 $expected 과 같아야 한다", same(e.bounds, expected, 2L))
        }
    }

    // ========================================
    // G14-8 ④ 변 핸들 — 창이 그대로인 구간에서 모양이 움직이지 않는다
    // ========================================

    @Test
    fun `G14-8 edge handle at the wall does not move the window`() = runTest {
        val image = image(0, 0, 2_000_000, 1_400_000, 45f, ImageCrop(0.2f, 0.2f, 0.8f, 0.8f)).let { im ->
            val ink = im.inkBoundsEmu(); ImageElementRebuilder().rebuildMoved(im, 7_560_000L - ink.right, 2_000_000L - ink.top)
        }
        val cs = image.transform.transformedCorners(image.bounds)
        val grab = PointEMU((cs[1].x + cs[2].x) / 2, (cs[1].y + cs[2].y) / 2)
        val frames = crop(image, HandlePosition.CROP_MIDDLE_RIGHT, grab, straight(1.0, 1.0, 30))
        val all = listOf(image) + frames
        for (i in 1 until all.size) {
            val move = window(all[i]).zip(window(all[i - 1])).maxOf { (a, b) -> hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble()) }
            assertTrue("k=$i 창이 움직이지 않아야 한다: $move", move <= SLACK)
        }
    }

    // ========================================
    // G14-6 ② ③ crop 무작위 조작
    // ========================================

    /** crop 직선 드래그 300회 × 30 · 80프레임 — 결과 창 네 모서리의 프레임 간 이동 ≤ 2.5 × 포인터 이동, 엄격 허용. */
    @Test
    fun `G14-6 random crop straight drags never jump`() = runTest {
        for (frames in listOf(30, 80)) {
            val rnd = Random(4227L)
            var over = 0
            val worst = StringBuilder()
            repeat(300) { t ->
                val (image, handle, grab) = randomCrop(rnd)
                val ang = rnd.nextDouble() * 2 * Math.PI
                val mag = 0.5 + rnd.nextDouble() * 1.5
                val pts = straight(mag * cos(ang), mag * sin(ang), frames)
                val results = crop(image, handle, grab, pts)
                assertAllowed("cz$t", image, results)
                val ratio = maxRatio(image, results, pts)
                if (ratio > 2.5) { over++; worst.append(" cz$t=${"%.2f".format(ratio)}") }
            }
            assertEquals("frames=$frames 2.5배 넘게 튄 조작 수 —$worst", 0, over)
        }
    }

    /** crop 되돌아가는 경로 300회 — 튐 없음 · 엄격 허용 · 경로 끝 창이 출발점 쪽 포인터 창이 아닌 조작 1% 이하. */
    @Test
    fun `G14-6 random crop return paths never jump`() = runTest {
        val rnd = Random(4402L)
        var over = 0
        var notBack = 0
        val worst = StringBuilder()
        repeat(300) { t ->
            val (image, handle, grab) = randomCrop(rnd)
            val a1 = rnd.nextDouble() * 2 * Math.PI; val m1 = 0.5 + rnd.nextDouble() * 1.5
            val a2 = rnd.nextDouble() * 2 * Math.PI; val m2 = 0.3 + rnd.nextDouble() * 1.2
            val s1 = cos(a1) * m1 to sin(a1) * m1
            val s2 = cos(a2) * m2 to sin(a2) * m2
            val pts = path(listOf(s1, s2, -s2.first to -s2.second, -s1.first to -s1.second), 25)
            val results = crop(image, handle, grab, pts)
            assertAllowed("cz$t", image, results)
            val ratio = maxRatio(image, results, pts)
            if (ratio > 2.5) { over++; worst.append(" cz$t=${"%.2f".format(ratio)}") }
            if (!same(results.last().bounds, pointerWindow(image, handle, grab, pts.last()), 2L)) notBack++
        }
        assertEquals("2.5배 넘게 튄 조작 수 —$worst", 0, over)
        assertTrue("경로 끝 창이 출발점 쪽 포인터 창이 아닌 조작 $notBack / 300 이 1% 이하여야 한다", notBack <= 3)
    }

    // ========================================
    // helpers
    // ========================================

    private fun TestScope.crop(image: ImageElement, handle: HandlePosition, grab: PointEMU, pointer: List<PointEMU>): List<ImageElement> {
        documentFlow.value = documentWith(listOf(image))
        val controller = ElementTransformController(
            editorViewModel = editorViewModel,
            rebuilder = ImageElementRebuilder(),
            elementType = ImageElement::class,
            scope = backgroundScope
        )
        controller.select(image.id)
        controller.enterCropMode()
        controller.beginTransform()
        return pointer.map { p ->
            controller.crop(handle, grab, PointEMU(grab.x + p.x, grab.y + p.y))
            controller.selectedElement.value!!
        }
    }

    /** 포인터를 그대로 쓴 crop 창 — 현행 `croppedCandidate` 산식(로컬 역변환 차분 → `adjustCropRect`). */
    private fun pointerWindow(image: ImageElement, handle: HandlePosition, grab: PointEMU, p: PointEMU): RectEMU {
        val rebuilder = ImageElementRebuilder()
        val lg = rebuilder.inverseTransformPoint(image, grab)
        val lc = rebuilder.inverseTransformPoint(image, PointEMU(grab.x + p.x, grab.y + p.y))
        val frame = ImageCropGeometry.uncrop(image.bounds, image.style.crop)
        return ImageCropGeometry.adjustCropRect(image.bounds, handle, lc.x - lg.x, lc.y - lg.y, frame)
    }

    /** 창 오른변이 원본 frame 오른변에서 [SLACK] 안인가. */
    private fun atFrameRight(e: ImageElement): Boolean =
        ImageCropGeometry.uncrop(e.bounds, e.style.crop).right - e.bounds.right <= SLACK

    private fun window(e: ImageElement): List<PointEMU> = e.transform.transformedCorners(e.bounds)

    private fun maxRatio(image: ImageElement, results: List<ImageElement>, pointer: List<PointEMU>): Double {
        val all = listOf(image) + results
        var max = 0.0
        var prev = PointEMU(0L, 0L)
        for (i in pointer.indices) {
            val step = hypot((pointer[i].x - prev.x).toDouble(), (pointer[i].y - prev.y).toDouble())
            prev = pointer[i]
            if (step <= 0.0) continue
            val move = window(all[i + 1]).zip(window(all[i])).maxOf { (a, b) -> hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble()) }
            max = maxOf(max, move / step)
        }
        return max
    }

    private fun assertContinuous(image: ImageElement, results: List<ImageElement>, pointer: List<PointEMU>, limit: Double) {
        val ratio = maxRatio(image, results, pointer)
        assertTrue("결과 창의 프레임 간 이동이 포인터 이동의 ${limit}배 이하여야 한다: ${"%.2f".format(ratio)}", ratio <= limit + 0.01)
    }

    private fun assertAllowed(label: String, image: ImageElement, results: List<ImageElement>) {
        val reference = image.inkBoundsEmu()
        for ((i, r) in results.withIndex()) {
            assertTrue("$label k=${i + 1} 엄격 허용이어야 한다: ${r.inkBoundsEmu()}",
                ElementPagePlacement.overflowNotIncreased(r.inkBoundsEmu(), reference, A4))
        }
    }

    private fun same(a: RectEMU, b: RectEMU, tolerance: Long): Boolean =
        abs(a.left - b.left) <= tolerance && abs(a.top - b.top) <= tolerance &&
            abs(a.right - b.right) <= tolerance && abs(a.bottom - b.bottom) <= tolerance

    private fun straight(xs: Double, ys: Double, n: Int): List<PointEMU> =
        (1..n).map { k -> PointEMU((xs * STEP * k).toLong(), (ys * STEP * k).toLong()) }

    private fun path(segments: List<Pair<Double, Double>>, per: Int): List<PointEMU> {
        val out = ArrayList<PointEMU>()
        var x = 0.0
        var y = 0.0
        for ((ax, ay) in segments) repeat(per) { x += ax * STEP; y += ay * STEP; out += PointEMU(x.toLong(), y.toLong()) }
        return out
    }

    /** 회전각 · crop 분율 · 페이지 네 모서리 근처 위치 · crop 핸들 8종 무작위 이미지와 핸들 grab 점. */
    private fun randomCrop(rnd: Random): Triple<ImageElement, HandlePosition, PointEMU> {
        val w = 600_000L + (rnd.nextDouble() * 2_400_000).toLong()
        val h = 600_000L + (rnd.nextDouble() * 2_400_000).toLong()
        val rot = (rnd.nextDouble() * 360).toFloat()
        val l = rnd.nextDouble() * 0.4
        val t = rnd.nextDouble() * 0.4
        val crop = ImageCrop(
            l.toFloat(), t.toFloat(),
            (l + 0.2 + rnd.nextDouble() * (0.8 - l - 0.2)).toFloat(), (t + 0.2 + rnd.nextDouble() * (0.8 - t - 0.2)).toFloat()
        )
        var image = image(0, 0, w, h, rot, crop)
        val ink = image.inkBoundsEmu()
        val cx = rnd.nextInt(2)
        val cy = rnd.nextInt(2)
        val gx = (rnd.nextDouble() * 600_000).toLong()
        val gy = (rnd.nextDouble() * 600_000).toLong()
        image = ImageElementRebuilder().rebuildMoved(
            image,
            if (cx == 0) gx - ink.left else (A4.right - gx) - ink.right,
            if (cy == 0) gy - ink.top else (A4.bottom - gy) - ink.bottom
        )
        val handle = CROP_HANDLES[rnd.nextInt(CROP_HANDLES.size)]
        val cs = image.transform.transformedCorners(image.bounds)
        fun mid(a: PointEMU, b: PointEMU) = PointEMU((a.x + b.x) / 2, (a.y + b.y) / 2)
        val grab = when (handle) {
            HandlePosition.CROP_TOP_LEFT -> cs[0]
            HandlePosition.CROP_TOP_RIGHT -> cs[1]
            HandlePosition.CROP_BOTTOM_RIGHT -> cs[2]
            HandlePosition.CROP_BOTTOM_LEFT -> cs[3]
            HandlePosition.CROP_TOP_CENTER -> mid(cs[0], cs[1])
            HandlePosition.CROP_MIDDLE_RIGHT -> mid(cs[1], cs[2])
            HandlePosition.CROP_BOTTOM_CENTER -> mid(cs[2], cs[3])
            else -> mid(cs[3], cs[0])
        }
        return Triple(image, handle, grab)
    }

    private fun image(left: Long, top: Long, right: Long, bottom: Long, rotation: Float, crop: ImageCrop) = ImageElement(
        id = ElementId.generate(),
        bounds = RectEMU(left, top, right, bottom),
        zOrder = 0,
        referenceKey = "media/img-crop-wall.png",
        mimeType = "image/png",
        transform = ElementTransform(rotation = rotation),
        style = ImageStyle(crop = crop)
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
        val A4 = RectEMU(0L, 0L, 7_560_000L, 10_692_000L)

        /** 벽 접촉 · 리터럴 대조 허용 오차 — 기존 벽 가드와 같은 512 EMU. */
        const val SLACK = 512L

        val CROP_HANDLES = listOf(
            HandlePosition.CROP_TOP_LEFT, HandlePosition.CROP_TOP_CENTER, HandlePosition.CROP_TOP_RIGHT, HandlePosition.CROP_MIDDLE_LEFT,
            HandlePosition.CROP_MIDDLE_RIGHT, HandlePosition.CROP_BOTTOM_LEFT, HandlePosition.CROP_BOTTOM_CENTER, HandlePosition.CROP_BOTTOM_RIGHT
        )
    }
}
