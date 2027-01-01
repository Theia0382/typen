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
import com.starpiece.typen.document.ImageCrop
import com.starpiece.typen.document.ImageStyle
import com.starpiece.typen.document.ElementPagePlacement
import com.starpiece.typen.document.WallSlide
import com.starpiece.typen.document.ImageCropGeometry
import com.starpiece.typen.document.HandlePosition
import com.starpiece.typen.document.layout.domain.testing.wallSlideBeforeMoveLimit
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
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
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry

/**
 * 회전 이미지 crop 이 벽에 닿으면 벽 쪽으로 미는 성분만 멈추고 다른 성분은 손가락을 따른다 — 원본 끝(더 넓힐 수 없는
 * frame 한계)에 닿기 전까지는 따라가고, 원본 끝과 페이지 벽에 함께 걸리면 그 모양에서 멈춘다. 페이지 벽이 없으면
 * 원본 끝에 닿은 변만 멈추고 다른 변은 따라간다(포인터를 그대로 쓴 crop rect).
 *
 * - **원본 끝까지 추종**: 벽을 따라 끄는 동안 따라가는 성분이 손가락을 따르고, 창의 변이 원본 끝에 닿으면 멈춘다.
 * - **원본 끝 + 벽 = 멈춤**: 두 곳에 모두 닿으면 창이 그대로다(원본 끝에서 도로 내려오지 않는다).
 * - **벽이 없으면 그대로**: 결과가 포인터를 그대로 쓴 crop rect 와 같다.
 * - **연속**: 결과 창 네 모서리의 프레임 간 이동이 포인터 이동의 상한 배수를 넘지 않는다.
 * - **이동 한도**: 드문 전환에서 결과 이동을 포인터 이동의 두 배로 묶어 튀지 않는 대신 뒤처질 수 있다 — 그 빈도와, 벽 쪽으로
 *   끄는 동안 뒤처진 채로도 벽에 닿아 있음을 본다.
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
            val ink = im.inkBoundsEmu(); ImageElementRebuilder().rebuildMoved(im, Emu(7_560_000L - ink.right.value), Emu(2_000_000L - ink.top.value))
        }
        val grab = image.transform.transformedCorners(image.bounds)[1]
        val pts = straight(1.0, 1.0, 50)
        val frames = crop(image, HandlePosition.CROP_TOP_RIGHT, grab, pts)
        val reach = frames.indexOfFirst { atFrameRight(it) }
        assertTrue("창 오른변이 원본 끝에 닿아야 한다", reach > 0)
        var top = image.inkBoundsEmu().top
        for (i in 0 until reach) {
            val t = frames[i].inkBoundsEmu().top
            assertTrue("k=${i + 1} 잉크 top 이 28,575 씩 내려가야 한다: ${t - top}", abs((t - top - Emu(28_575L)).value) <= SLACK)
            top = t
        }
        val held = frames[reach].inkBoundsEmu()
        for ((i, e) in frames.withIndex().drop(reach)) {
            assertTrue("k=${i + 1} 원본 끝 도달 뒤 그대로여야 한다: ${e.inkBoundsEmu()} vs $held", same(e.inkBoundsEmu(), held, SLACK))
        }
        for (e in frames) assertTrue("잉크 right ${e.inkBoundsEmu().right} ≤ 7,560,000", e.inkBoundsEmu().right <= Emu(7_560_000L))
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
        val wall = frames.indexOfFirst { 7_560_000L - it.inkBoundsEmu().right.value <= SLACK }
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

    /** 페이지 가운데 30° 이미지 crop — 매 프레임 결과 창이 포인터를 그대로 쓴 crop rect 와 ±2 EMU. */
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
            val ink = im.inkBoundsEmu(); ImageElementRebuilder().rebuildMoved(im, Emu(7_560_000L - ink.right.value), Emu(2_000_000L - ink.top.value))
        }
        val cs = image.transform.transformedCorners(image.bounds)
        val grab = PointEMU((cs[1].x + cs[2].x) / 2, (cs[1].y + cs[2].y) / 2)
        val frames = crop(image, HandlePosition.CROP_MIDDLE_RIGHT, grab, straight(1.0, 1.0, 30))
        val all = listOf(image) + frames
        for (i in 1 until all.size) {
            val move = window(all[i]).zip(window(all[i - 1])).maxOf { (a, b) -> hypot((a.x - b.x).value.toDouble(), (a.y - b.y).value.toDouble()) }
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

    /**
     * crop 되돌아가는 경로(바깥 25 → 옆 25 → 옆 되돌림 25 → 출발점 쪽 25) — 튐 없음 · 엄격 허용 · 경로 끝 창이 출발점 쪽
     * 포인터 창이 아닌 조작(이동 한도가 만든 뒤처짐을 경로 끝까지 따라잡지 못함) 1% 이하. 시드 하나(300회)의 그 비율은
     * 시드에 따라 0 ~ 1.3% 로 흔들려 1% 문턱을 넘나들므로, 시드 일곱 개(2,100회)의 합계로 잰다.
     */
    @Test
    fun `G14-6 random crop return paths never jump`() = runTest {
        var runs = 0
        var over = 0
        var notBack = 0
        val worst = StringBuilder()
        for (seed in RETURN_SEEDS) {
            val rnd = Random(seed)
            repeat(300) { t ->
                val (image, handle, grab) = randomCrop(rnd)
                val a1 = rnd.nextDouble() * 2 * Math.PI; val m1 = 0.5 + rnd.nextDouble() * 1.5
                val a2 = rnd.nextDouble() * 2 * Math.PI; val m2 = 0.3 + rnd.nextDouble() * 1.2
                val s1 = cos(a1) * m1 to sin(a1) * m1
                val s2 = cos(a2) * m2 to sin(a2) * m2
                val pts = path(listOf(s1, s2, -s2.first to -s2.second, -s1.first to -s1.second), 25)
                val results = crop(image, handle, grab, pts)
                assertAllowed("s$seed cz$t", image, results)
                val ratio = maxRatio(image, results, pts)
                if (ratio > 2.5) { over++; worst.append(" s$seed cz$t=${"%.2f".format(ratio)}") }
                if (!same(results.last().bounds, pointerWindow(image, handle, grab, pts.last()), 2L)) notBack++
                runs++
            }
        }
        assertEquals("2.5배 넘게 튄 조작 수 —$worst", 0, over)
        assertTrue("경로 끝 창이 출발점 쪽 포인터 창이 아닌 조작 $notBack / $runs 이 1% 이하여야 한다", notBack * 100 <= runs)
    }

    /**
     * 이동 한도(결과 이동 ≤ 포인터 이동 2배)의 crop 수용 범위 — 직선 드래그 80프레임과 바깥에서 끝나는 경로(바깥 25 → 옆 25 →
     * 옆 되돌림 25)를 각각 시드 세 개 × 300회 돌려, 직선에서 한도가 작동한 프레임이 1% 이하, 손을 떼는 순간 표시 결과가 규칙
     * 결과보다 512 EMU 넘게 뒤처진 조작이 각 모음에서 1% 이하이고, 그때도 표시 결과의 잉크 경계가 벽에 닿아 있다.
     *
     * 규칙 결과(이동 한도 전)는 controller 가 드러내지 않으므로 같은 후보 산식(로컬 역변환 차분 → `adjustCropRect` →
     * `rebuildCropped`)의 경계 함수로 [wallSlideBeforeMoveLimit] · [ElementPagePlacement.wallSlideDelta] 를 직접
     * 돌린다. 이 직접 경로가 controller 와 같은 결과를 내는지 25회마다 controller 로 다시 돌려 확인한다.
     */
    @Test
    fun `G14-6 crop move limit rarely engages and lag at release stays on the wall`() = runTest {
        data class Stat(var runs: Int = 0, var frames: Int = 0, var limited: Int = 0, var lagging: Int = 0, var offWall: Int = 0)
        fun TestScope.measure(stat: Stat, label: String, image: ImageElement, handle: HandlePosition, grab: PointEMU, pts: List<PointEMU>) {
            val reference = image.inkBoundsEmu()
            val boundsAt = { x: Long, y: Long -> candidate(image, handle, grab, x, y).inkBoundsEmu() }
            var previous: WallSlide? = null
            var rule: WallSlide? = null
            for (p in pts) {
                rule = wallSlideBeforeMoveLimit(p.x.value, p.y.value, reference, A4, boundsAt, previous)
                val shown = DefaultElementPagePlacement().wallSlideDelta(p.x, p.y, reference, A4, { dx, dy -> boundsAt(dx.value, dy.value) }, previous)
                if (shown.delta != rule.delta) stat.limited++
                stat.frames++
                previous = shown
            }
            val shown = candidate(image, handle, grab, previous!!.delta.x.value, previous.delta.y.value)
            if (stat.runs % 25 == 0) {
                assertEquals("$label 직접 경로가 controller 결과와 같아야 한다", crop(image, handle, grab, pts).last().bounds, shown.bounds)
            }
            stat.runs++
            val ruled = candidate(image, handle, grab, rule!!.delta.x.value, rule.delta.y.value)
            val lag = window(shown).zip(window(ruled)).maxOf { (a, b) -> hypot((a.x - b.x).value.toDouble(), (a.y - b.y).value.toDouble()) }
            if (lag > 512.0) {
                stat.lagging++
                val ink = shown.inkBoundsEmu()
                val touching = ink.left.value <= SLACK || ink.top.value <= SLACK || (A4.right - ink.right).value <= SLACK || (A4.bottom - ink.bottom).value <= SLACK
                if (!touching) stat.offWall++
            }
        }

        val straightStat = Stat()
        for (seed in STRAIGHT_LAG_SEEDS) {
            val rnd = Random(seed)
            repeat(300) { t ->
                val (image, handle, grab) = randomCrop(rnd)
                val ang = rnd.nextDouble() * 2 * Math.PI
                val mag = 0.5 + rnd.nextDouble() * 1.5
                measure(straightStat, "s$seed cz$t", image, handle, grab, straight(mag * cos(ang), mag * sin(ang), 80))
            }
        }
        val outStat = Stat()
        for (seed in OUTGOING_LAG_SEEDS) {
            val rnd = Random(seed)
            repeat(300) { t ->
                val (image, handle, grab) = randomCrop(rnd)
                val a1 = rnd.nextDouble() * 2 * Math.PI; val m1 = 0.5 + rnd.nextDouble() * 1.5
                val a2 = rnd.nextDouble() * 2 * Math.PI; val m2 = 0.3 + rnd.nextDouble() * 1.2
                val s1 = cos(a1) * m1 to sin(a1) * m1
                val s2 = cos(a2) * m2 to sin(a2) * m2
                measure(outStat, "s$seed cz$t", image, handle, grab, path(listOf(s1, s2, -s2.first to -s2.second), 25))
            }
        }

        assertTrue("직선: 이동 한도 작동 ${straightStat.limited} / ${straightStat.frames} 프레임이 1% 이하여야 한다",
            straightStat.limited * 100 <= straightStat.frames)
        for ((label, stat) in listOf("직선" to straightStat, "바깥에서 끝나는 경로" to outStat)) {
            assertTrue("$label: 손을 떼는 순간 뒤처진 조작 ${stat.lagging} / ${stat.runs} 이 1% 이하여야 한다", stat.lagging * 100 <= stat.runs)
            assertEquals("$label: 뒤처진 채 벽에서 떨어진 조작 수", 0, stat.offWall)
        }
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
            scope = backgroundScope,
            placement = DefaultElementPagePlacement(),
            cropGeometry = DefaultImageCropGeometry()
        )
        controller.select(image.id)
        controller.enterCropMode()
        controller.beginTransform()
        return pointer.map { p ->
            controller.crop(handle, grab, PointEMU(grab.x + p.x, grab.y + p.y))
            controller.selectedElement.value!!
        }
    }

    /** 포인터를 그대로 쓴 crop rect — controller 의 crop 후보 산식(로컬 역변환 차분 → `adjustCropRect`)의 crop rect. */
    private fun pointerWindow(image: ImageElement, handle: HandlePosition, grab: PointEMU, p: PointEMU): RectEMU {
        val rebuilder = ImageElementRebuilder()
        val lg = rebuilder.inverseTransformPoint(image, grab)
        val lc = rebuilder.inverseTransformPoint(image, PointEMU(grab.x + p.x, grab.y + p.y))
        val source = DefaultImageCropGeometry().sourcePlacement(image.bounds, image.style.crop)
        return DefaultImageCropGeometry().adjustCropRect(image.bounds, handle, lc.x - lg.x, lc.y - lg.y, source)
    }

    /** 변위 ([dx], [dy]) 의 crop 후보 — controller 의 crop 후보 산식(로컬 역변환 차분 → `adjustCropRect` → `cropFor` → `rebuildCropped`). */
    private fun candidate(image: ImageElement, handle: HandlePosition, grab: PointEMU, dx: Long, dy: Long): ImageElement {
        val rebuilder = ImageElementRebuilder()
        val lg = rebuilder.inverseTransformPoint(image, grab)
        val lc = rebuilder.inverseTransformPoint(image, PointEMU(grab.x + Emu(dx), grab.y + Emu(dy)))
        val source = DefaultImageCropGeometry().sourcePlacement(image.bounds, image.style.crop)
        val rect = DefaultImageCropGeometry().adjustCropRect(image.bounds, handle, lc.x - lg.x, lc.y - lg.y, source)
        return rebuilder.rebuildCropped(image, rect, DefaultImageCropGeometry().cropFor(rect, source))
    }

    /** crop rect 오른변이 source rect 오른변에서 [SLACK] 안인가 (이 가드의 crop 은 source 축 정렬 — 오프셋 0). */
    private fun atFrameRight(e: ImageElement): Boolean {
        val source = DefaultImageCropGeometry().sourcePlacement(e.bounds, e.style.crop)
        return source.origin.x + source.xAxis.x - e.bounds.right.value <= SLACK
    }

    private fun window(e: ImageElement): List<PointEMU> = e.transform.transformedCorners(e.bounds)

    private fun maxRatio(image: ImageElement, results: List<ImageElement>, pointer: List<PointEMU>): Double {
        val all = listOf(image) + results
        var max = 0.0
        var prev = PointEMU(Emu(0L), Emu(0L))
        for (i in pointer.indices) {
            val step = hypot((pointer[i].x - prev.x).value.toDouble(), (pointer[i].y - prev.y).value.toDouble())
            prev = pointer[i]
            if (step <= 0.0) continue
            val move = window(all[i + 1]).zip(window(all[i])).maxOf { (a, b) -> hypot((a.x - b.x).value.toDouble(), (a.y - b.y).value.toDouble()) }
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
                DefaultElementPagePlacement().overflowNotIncreased(r.inkBoundsEmu(), reference, A4))
        }
    }

    private fun same(a: RectEMU, b: RectEMU, tolerance: Long): Boolean =
        abs((a.left - b.left).value) <= tolerance && abs((a.top - b.top).value) <= tolerance &&
            abs((a.right - b.right).value) <= tolerance && abs((a.bottom - b.bottom).value) <= tolerance

    private fun straight(xs: Double, ys: Double, n: Int): List<PointEMU> =
        (1..n).map { k -> PointEMU(Emu((xs * STEP * k).toLong()), Emu((ys * STEP * k).toLong())) }

    private fun path(segments: List<Pair<Double, Double>>, per: Int): List<PointEMU> {
        val out = ArrayList<PointEMU>()
        var x = 0.0
        var y = 0.0
        for ((ax, ay) in segments) repeat(per) { x += ax * STEP; y += ay * STEP; out += PointEMU(Emu(x.toLong()), Emu(y.toLong())) }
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
            if (cx == 0) Emu(gx) - ink.left else (A4.right - Emu(gx)) - ink.right,
            if (cy == 0) Emu(gy) - ink.top else (A4.bottom - Emu(gy)) - ink.bottom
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

    private fun image(left: Long, top: Long, right: Long, bottom: Long, rotation: Float, crop: ImageCrop) = testImage(
        id = ElementId.generate(),
        bounds = RectEMU(Emu(left), Emu(top), Emu(right), Emu(bottom)),
        zOrder = 0,
        media = testMedia("media/img-crop-wall.png"),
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
        val A4 = RectEMU(Emu(0L), Emu(0L), Emu(7_560_000L), Emu(10_692_000L))

        /** 벽 접촉 · 리터럴 대조 허용 오차 — 기존 벽 가드와 같은 512 EMU. */
        const val SLACK = 512L

        /** 되돌아가는 경로 시드 — 7 × 300 = 2,100회. */
        val RETURN_SEEDS = listOf(4402L, 1L, 2L, 3L, 4L, 5L, 6L)

        /** 이동 한도 수용 범위 — 직선 80프레임 시드 3 × 300회. */
        val STRAIGHT_LAG_SEEDS = listOf(4227L, 11L, 12L)

        /** 이동 한도 수용 범위 — 바깥에서 끝나는 경로 시드 3 × 300회. */
        val OUTGOING_LAG_SEEDS = listOf(4403L, 21L, 22L)

        val CROP_HANDLES = listOf(
            HandlePosition.CROP_TOP_LEFT, HandlePosition.CROP_TOP_CENTER, HandlePosition.CROP_TOP_RIGHT, HandlePosition.CROP_MIDDLE_LEFT,
            HandlePosition.CROP_MIDDLE_RIGHT, HandlePosition.CROP_BOTTOM_LEFT, HandlePosition.CROP_BOTTOM_CENTER, HandlePosition.CROP_BOTTOM_RIGHT
        )
    }
}
