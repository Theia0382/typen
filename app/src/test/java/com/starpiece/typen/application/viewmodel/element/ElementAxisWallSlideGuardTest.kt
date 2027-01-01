package com.starpiece.typen.application.viewmodel.element

import com.starpiece.typen.document.Emu
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import com.starpiece.typen.document.ElementPagePlacement
import com.starpiece.typen.document.HandlePosition
import com.starpiece.typen.document.layout.domain.testing.wallSlideBeforeMoveLimit
import com.starpiece.typen.core.testing.BaseTest
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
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
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry

/**
 * 리사이즈가 벽에 닿으면 **벽 쪽으로 미는 성분만 멈추고 다른 성분은 손가락을 그대로 따른다** — 도형이 납작해져
 * 뒤집히는 구간도 그대로 통과하고, 처음 벽에 닿은 모양으로 되돌아가거나 튀지 않는다.
 *
 * - **뒤집힘 통과**: 벽을 따라 끌다 도형 높이가 0 을 지나면 뒤집힌 채 계속 따라간다(첫 접촉 모양으로 돌아가지 않음).
 * - **따라가는 성분 추종**: 오른쪽 벽이 막으면 끄는 꼭짓점의 y 는 손가락 y 와 같다(손가락 반대로 가지 않음).
 * - **멈춤**: 두 벽에 모두 닿거나, 끄는 꼭짓점 자신이 벽에 닿아 멈춘 성분으로는 더 벽 안에 들 수 없으면 그 모양에서 멈춘다.
 * - **멈출 성분**: 벽 쪽으로 더 세게 미는 성분을 멈춘다 — 조금 기운 도형이 윗벽에 닿으면 가로가 멈춘다.
 * - **연속**: 결과 모양(뒤집힘에 불변인 네 모서리)의 프레임 간 이동이 포인터 이동의 상한 배수를 넘지 않는다.
 * - **이동 한도**: 드문 전환에서 결과 이동을 포인터 이동의 두 배로 묶어 튀지 않는 대신 뒤처질 수 있다 — 그 빈도와, 뒤처진 채로도
 *   벽에 닿아 있음을 본다.
 *
 * A4 세로(오른쪽 벽 7,560,000 · 아래 벽 10,692,000). 도형은 기본 2pt 선(잉크 돌출 12,700). 1프레임 s = 57,150 EMU.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ElementAxisWallSlideGuardTest : BaseTest() {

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
    // G14-1 뒤집힘 통과 — 45° 정사각형 TR (+s, +s)
    // ========================================

    /**
     * 45° 정사각형 (5,500,000, 3,000,000)-(6,500,000, 4,000,000) — grab TR 모서리 (6,707,107, 3,500,000). TR 을 (x, y)
     * 끌면 TR 모서리 = grab TR + (x, y) 이고, 잉크 right = TR x + 12,700 이라 x = 840,193 에서 벽에 닿는다. 그 뒤 y 는 손가락을
     * 따르고 높이 1,000,000 − (y − 840,193)/√2 가 dy = 2,254,407(40번째 프레임 사이)에서 0 을 지나 뒤집힌다. 뒤집힌 뒤에는
     * 원래 BR 모서리가 오른쪽 끝이 되어 x = 3,094,600 − y.
     */
    @Test
    fun `G14-1 rotated square corner flips through along the wall`() = runTest {
        val shape = square45()
        val frames = drag(shape, HandlePosition.TOP_RIGHT, straight(1.0, 1.0, 60))
        for ((i, r) in frames.withIndex()) {
            val k = i + 1
            val tr = corners(r)[1]
            assertNear("k=$k TR y", 3_500_000L + STEP * k, tr.y.value)
            if (k >= 15) assertWall("k=$k ink right", 7_560_000L, r.inkBoundsEmu().right.value)
            if (k >= 40) {
                assertTrue("k=$k 높이가 음수(뒤집힘)여야 한다: ${height(r)}", height(r) < 0L)
                assertNear("k=$k TR x 이동", 3_094_600L - STEP * k, tr.x.value - Emu(6_707_107L).value)
            }
        }
        assertContinuous(listOf(corners(shape)) + frames.map(::corners), straight(1.0, 1.0, 60), 2.0)
    }

    // ========================================
    // G14-2 grab 시점에 벽에 붙은 도형 — 뒤집혀도 grab 모양으로 굳지 않는다
    // ========================================

    /** 실기기에서 저장된 45.17° 회전 사각형 기하를 표시 right 7,547,300 · top 3,000,000 에 두고 TR 을 (+s, +2s) — TR y 가 2s 씩 따라간다. */
    @Test
    fun `G14-2 shape touching the wall at grab keeps following through the flip`() = runTest {
        val base = rectangle(5_678_977, 2_240_818, 9_216_925, 3_934_786, 45.170948f, -1_926_960, -378_083)
        val start = base.displayBoundsEmu()
        val shape = base.translated(Emu(7_547_300L - start.right.value), Emu(3_000_000L - start.top.value))
        val grabTr = corners(shape)[1]
        val frames = drag(shape, HandlePosition.TOP_RIGHT, straight(1.0, 2.0, 45))
        for ((i, r) in frames.withIndex()) {
            val k = i + 1
            assertNear("k=$k TR y 이동", 2 * STEP * k, corners(r)[1].y.value - grabTr.y.value)
            assertTrue("k=$k 잉크 right ${r.inkBoundsEmu().right} ≤ 7,560,000", r.inkBoundsEmu().right <= Emu(7_560_000L))
        }
    }

    // ========================================
    // G14-3 따라가는 성분은 손가락을 그대로 따른다 — 45° BR (+s, +s)
    // ========================================

    /**
     * 45° 정사각형 BR 을 (x, y) 끌면 오른쪽 끝은 TR 모서리이고 TR 은 (x + y)/2 만큼 오른쪽으로 → 접촉 뒤 x = 1,680,386 − y.
     * BR 모서리 = grab BR (6,000,000, 4,207,107) + (x, y) — y 는 손가락을 그대로 따르고(위로 가지 않음) x 는 왼쪽으로 간다.
     */
    @Test
    fun `G14-3 following component keeps the finger when the pushing corner is not the dragged one`() = runTest {
        val shape = square45()
        val frames = drag(shape, HandlePosition.BOTTOM_RIGHT, straight(1.0, 1.0, 40))
        for ((i, r) in frames.withIndex()) {
            val k = i + 1
            val br = corners(r)[2]
            assertNear("k=$k BR y", 4_207_107L + STEP * k, br.y.value)
            if (k >= 15) {
                assertNear("k=$k BR x", 6_000_000L + 1_680_386L - STEP * k, br.x.value)
                assertWall("k=$k ink right", 7_560_000L, r.inkBoundsEmu().right.value)
            }
        }
    }

    // ========================================
    // G14-4 모서리 — 더 따라갈 수 없으면 멈춘다
    // ========================================

    @Test
    fun `G14-4 corner of two walls stops the shape`() = runTest {
        val nearCorner = rectangle(0, 0, 2_000_000, 1_400_000, 30f).let { r ->
            val ink = r.inkBoundsEmu(); r.translated(Emu(7_300_000L - ink.right.value), Emu(10_600_000L - ink.bottom.value))
        }
        val nearTop = rectangle(0, 0, 2_000_000, 1_400_000, 30f).let { r ->
            val ink = r.inkBoundsEmu(); r.translated(Emu(7_000_000L - ink.right.value), Emu(2_000_000L - ink.top.value))
        }
        assertCornerStop("30° BR (+s,+s)", nearCorner, HandlePosition.BOTTOM_RIGHT, straight(1.0, 1.0, 40))
        assertCornerStop("30° BR (+s,-s)", nearTop, HandlePosition.BOTTOM_RIGHT, straight(1.0, -1.0, 75))

        // TR (+s,+s) 는 아래 벽이 먼저 막는다. 아래 변은 x 쪽이 더 민감해(cos 30°·sin 30° 대 sin² 30°) x 를 멈추고 y 는
        // 손가락을 따른다 — 끄는 TR 모서리 y = grab + 57,150k. TR 자신이 아래 벽(잉크 돌출 12,700 안쪽 10,679,300)에 닿으면
        // 가로선 위 어떤 x 로도 아래 벽 안에 들 수 없어(선이 빔) 그 자리에서 멈춘다 — 두 벽이 아니라 아래 벽 하나에 두
        // 꼭짓점(TR · BR)이 닿은 모양.
        val trPts = straight(1.0, 1.0, 40)
        val trFrames = drag(nearCorner, HandlePosition.TOP_RIGHT, trPts)
        assertFollowsUntilCornerAtWall("30° TR (+s,+s) TR y", trFrames, 0, corners(nearCorner)[1].y.value, 10_692_000L - 12_700L) {
            corners(it)[1].y.value
        }
        assertContinuous(listOf(corners(nearCorner)) + trFrames.map(::corners), trPts, 2.5)
    }

    // ========================================
    // G14-5 멈출 성분 — 벽 쪽으로 더 세게 미는 성분
    // ========================================

    /** −5° · −2° · −10° 사각형 BR 을 오른쪽으로만 — 위 꼭짓점이 윗벽에 닿은 뒤 가로가 멈춰 BR 이 제자리에 머문다. */
    @Test
    fun `G14-5 slightly tilted shape touching the top wall stops the horizontal component`() = runTest {
        for (rot in listOf(-5f, -2f, -10f)) {
            val shape = tilted(rot)
            val frames = drag(shape, HandlePosition.BOTTOM_RIGHT, straight(1.0, 0.0, 30))
            val touch = frames.indexOfFirst { it.inkBoundsEmu().top <= Emu(2L) }
            assertTrue("rot=$rot 윗벽에 닿아야 한다", touch >= 0)
            val held = corners(frames[touch])[2]
            for (r in frames.drop(touch)) {
                assertNear("rot=$rot BR x 정지", held.x.value, corners(r)[2].x.value)
                assertNear("rot=$rot BR y 정지", held.y.value, corners(r)[2].y.value)
            }
            assertContinuous(listOf(corners(shape)) + frames.map(::corners), straight(1.0, 0.0, 30), 2.5)
        }
    }

    /** 85° 사각형 TR 을 오른쪽으로만 — 가로가 멈춘다. */
    @Test
    fun `G14-5 near vertical shape stops the horizontal component`() = runTest {
        val shape = tilted(85f)
        val frames = drag(shape, HandlePosition.TOP_RIGHT, straight(1.0, 0.0, 30))
        val touch = frames.indexOfFirst { it.inkBoundsEmu().top <= Emu(2L) }
        assertTrue("윗벽에 닿아야 한다", touch >= 0)
        val held = corners(frames[touch])[1]
        for (r in frames.drop(touch)) assertNear("TR x 정지", held.x.value, corners(r)[1].x.value)
        assertContinuous(listOf(corners(shape)) + frames.map(::corners), straight(1.0, 0.0, 30), 2.5)
    }

    /**
     * 50° 정사각형 BR 을 (+s, +s) — 오른쪽 벽을 미는 성분은 y 쪽이 더 세서 y 를 멈추고 x 는 손가락을 따른다: 벽에 닿은 뒤에도
     * BR x = grab + 57,150k. 끄는 BR 모서리 자신이 오른쪽 벽(잉크 돌출 12,700 안쪽 7,547,300)에 닿으면 세로선 위 어떤 y 로도
     * 벽 안에 들 수 없어 그 자리에서 멈추고, 그 뒤로는 그대로다.
     */
    @Test
    fun `G14-5 fifty degree square stops the vertical component and follows horizontally until the corner`() = runTest {
        val shape = rectangle(5_500_000, 3_000_000, 6_500_000, 4_000_000, 50f)
        val grabBr = corners(shape)[2]
        val frames = drag(shape, HandlePosition.BOTTOM_RIGHT, straight(1.0, 1.0, 40))
        val touch = frames.indexOfFirst { 7_560_000L - it.inkBoundsEmu().right.value <= SLACK }
        assertTrue("오른쪽 벽에 닿아야 한다", touch >= 0)
        assertFollowsUntilCornerAtWall("50° BR x", frames, touch, grabBr.x.value, 7_560_000L - 12_700L) { corners(it)[2].x.value }
        assertContinuous(listOf(corners(shape)) + frames.map(::corners), straight(1.0, 1.0, 40), 2.5)
    }

    // ========================================
    // G14-7 다각형 뒤집힘 — 거울상으로 이어진다
    // ========================================

    /**
     * 30° 회전 직각삼각형 다각형(G11-9 fixture)의 TOP_RIGHT 를 (+s, +s). 벽에서 먼 곳은 로컬 변위 (1.366s, 0.366s) 라 윗변이
     * 0.366s 씩 내려와 높이 1,000,000 − 0.366 × 57,150k 가 48번째 프레임에서 음수가 된다(아랫변을 넘음). 벽을 따라 가는
     * 곳(G11-9 위치)은 16번째 프레임에 오른쪽 벽에 닿은 뒤 가로가 멈춰 윗변이 더 빨리 내려오므로 그보다 먼저 뒤집힌다.
     * 두 곳 모두 뒤집히는 프레임에 원래 모양으로 돌아가지 않고 정점이 이어서 움직이며(프레임 간 이동 ≤ 포인터 이동 2배),
     * 49번째 프레임부터는 정점이 grab 기하와 다르고 세 정점의 회전 방향이 grab 과 반대인 거울상이다.
     */
    @Test
    fun `G14-7 polygon flips through as a mirror image`() = runTest {
        val base = ShapeElement(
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
        for ((label, polygon) in listOf("벽에서 먼 곳" to base.translated(Emu(-5_000_000L), Emu(2_000_000L)), "벽 따라" to base)) {
            val pts = straight(1.0, 1.0, 55)
            val frames = drag(polygon, HandlePosition.TOP_RIGHT, pts)
            val grab = vertices(polygon)
            assertContinuousAs(label, listOf(grab) + frames.map(::vertices), pts, 2.0)
            for ((i, r) in frames.withIndex().drop(48)) {
                val v = vertices(r)
                assertTrue("$label k=${i + 1} 뒤집힌 뒤 정점이 grab 기하와 달라야 한다: $v",
                    v.zip(grab).any { (a, b) -> abs((a.x - b.x).value) > SLACK || abs((a.y - b.y).value) > SLACK })
                assertEquals("$label k=${i + 1} 뒤집힌 뒤 세 정점의 회전 방향이 grab 과 반대(거울상)여야 한다: $v",
                    -turn(grab), turn(v))
            }
            assertAllowed(label, polygon, frames)
        }
    }

    // ========================================
    // G14-6 무작위 조작 — 튐 없음 · 엄격 허용 · 출발점 복귀
    // ========================================

    /** 직선 드래그 400회 × 30 · 80프레임 — 결과 모양의 프레임 간 이동 ≤ 2.5 × 포인터 이동, 모든 프레임 엄격 허용. */
    @Test
    fun `G14-6 random straight drags never jump`() = runTest {
        for (frames in listOf(30, 80)) {
            val rnd = Random(227L)
            var over = 0
            val worst = StringBuilder()
            repeat(400) { t ->
                val (shape, handle) = randomShape(rnd)
                val ang = rnd.nextDouble() * 2 * Math.PI
                val mag = 0.5 + rnd.nextDouble() * 1.5
                val pts = straight(mag * cos(ang), mag * sin(ang), frames)
                val results = drag(shape, handle, pts)
                assertAllowed("fz$t", shape, results)
                val ratio = maxRatio(listOf(corners(shape)) + results.map(::corners), pts)
                if (ratio > 2.5) { over++; worst.append(" fz$t=${"%.2f".format(ratio)}") }
            }
            assertEquals("frames=$frames 2.5배 넘게 튄 조작 수 —$worst", 0, over)
        }
    }

    /** 되돌아가는 경로(바깥 25 → 옆 25 → 옆 되돌림 25 → 출발점 쪽 25) 400회 — 튐 없음 · 엄격 허용 · 경로 끝에서 출발점 모양. */
    @Test
    fun `G14-6 random return paths never jump and come back to the grab shape`() = runTest {
        val rnd = Random(4401L)
        var over = 0
        var notBack = 0
        val worst = StringBuilder()
        repeat(400) { t ->
            val (shape, handle) = randomShape(rnd)
            val a1 = rnd.nextDouble() * 2 * Math.PI; val m1 = 0.5 + rnd.nextDouble() * 1.5
            val a2 = rnd.nextDouble() * 2 * Math.PI; val m2 = 0.3 + rnd.nextDouble() * 1.2
            val s1 = cos(a1) * m1 to sin(a1) * m1
            val s2 = cos(a2) * m2 to sin(a2) * m2
            val pts = path(listOf(s1, s2, -s2.first to -s2.second, -s1.first to -s1.second), 25)
            val results = drag(shape, handle, pts)
            assertAllowed("pz$t", shape, results)
            val ratio = maxRatio(listOf(corners(shape)) + results.map(::corners), pts)
            if (ratio > 2.5) { over++; worst.append(" pz$t=${"%.2f".format(ratio)}") }
            val expected = ShapeElementRebuilder().rebuildResized(shape, handle, pts.last().x, pts.last().y)
            if (corners(results.last()).zip(corners(expected)).any { (a, b) -> abs((a.x - b.x).value) > 2 || abs((a.y - b.y).value) > 2 }) notBack++
        }
        assertEquals("2.5배 넘게 튄 조작 수 —$worst", 0, over)
        // 경로 끝에서 출발점 모양으로 돌아오지 못하는 조작은 이동 한도가 만든 뒤처짐뿐이다 — 1% 이하.
        assertTrue("경로 끝 모양이 출발점 모양이 아닌 조작 $notBack / 400 이 1% 이하여야 한다", notBack <= 4)
    }

    /**
     * 이동 한도(결과 이동 ≤ 포인터 이동 2배)의 수용 범위 — 직선 드래그 80프레임 400회에서 한도가 작동한 프레임이 1% 이하,
     * 바깥에서 끝나는 경로(바깥 25 → 옆 25 → 옆 되돌림 25) 400회와 직선 드래그에서 손을 떼는 순간 표시 결과가 규칙 결과보다
     * 512 EMU 넘게 뒤처진 조작이 각각 1% 이하이고, 그때도 표시 결과의 잉크 경계가 벽에 닿아 있다(벽에서 떨어지지 않음).
     */
    @Test
    fun `G14-6 move limit rarely engages and lag at release stays on the wall`() = runTest {
        data class Stat(var runs: Int = 0, var frames: Int = 0, var limited: Int = 0, var lagging: Int = 0, var offWall: Int = 0)
        fun run(stat: Stat, shape: ShapeElement, handle: HandlePosition, pts: List<PointEMU>) {
            val rebuilder = ShapeElementRebuilder()
            val reference = shape.inkBoundsEmu()
            val boundsAt = { x: Long, y: Long -> rebuilder.rebuildResized(shape, handle, Emu(x), Emu(y)).inkBoundsEmu() }
            var previous: com.starpiece.typen.document.WallSlide? = null
            var rule: com.starpiece.typen.document.WallSlide? = null
            for (p in pts) {
                rule = wallSlideBeforeMoveLimit(p.x.value, p.y.value, reference, A4, boundsAt, previous)
                val shown = DefaultElementPagePlacement().wallSlideDelta(p.x, p.y, reference, A4, { dx, dy -> boundsAt(dx.value, dy.value) }, previous)
                if (shown.delta != rule.delta) stat.limited++
                stat.frames++
                previous = shown
            }
            stat.runs++
            val shown = rebuilder.rebuildResized(shape, handle, previous!!.delta.x, previous.delta.y)
            val ruled = rebuilder.rebuildResized(shape, handle, rule!!.delta.x, rule.delta.y)
            val lag = corners(shown).zip(corners(ruled)).maxOf { (a, b) -> hypot((a.x - b.x).value.toDouble(), (a.y - b.y).value.toDouble()) }
            if (lag > 512.0) {
                stat.lagging++
                val ink = shown.inkBoundsEmu()
                val touching = ink.left.value <= SLACK || ink.top.value <= SLACK || 7_560_000L - ink.right.value <= SLACK || 10_692_000L - ink.bottom.value <= SLACK
                if (!touching) stat.offWall++
            }
        }

        val straightStat = Stat()
        val rnd = Random(227L)
        repeat(400) {
            val (shape, handle) = randomShape(rnd)
            val ang = rnd.nextDouble() * 2 * Math.PI
            val mag = 0.5 + rnd.nextDouble() * 1.5
            run(straightStat, shape, handle, straight(mag * cos(ang), mag * sin(ang), 80))
        }
        val outStat = Stat()
        val rndOut = Random(4403L)
        repeat(400) {
            val (shape, handle) = randomShape(rndOut)
            val a1 = rndOut.nextDouble() * 2 * Math.PI; val m1 = 0.5 + rndOut.nextDouble() * 1.5
            val a2 = rndOut.nextDouble() * 2 * Math.PI; val m2 = 0.3 + rndOut.nextDouble() * 1.2
            val s1 = cos(a1) * m1 to sin(a1) * m1
            val s2 = cos(a2) * m2 to sin(a2) * m2
            run(outStat, shape, handle, path(listOf(s1, s2, -s2.first to -s2.second), 25))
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

    private fun TestScope.drag(shape: ShapeElement, handle: HandlePosition, pointer: List<PointEMU>): List<ShapeElement> {
        documentFlow.value = documentWith(listOf(shape))
        val controller = ElementTransformController(
            editorViewModel = editorViewModel,
            rebuilder = ShapeElementRebuilder(),
            elementType = ShapeElement::class,
            scope = backgroundScope,
            placement = DefaultElementPagePlacement(),
            cropGeometry = DefaultImageCropGeometry()
        )
        controller.select(shape.id)
        controller.beginTransform()
        return pointer.map { p ->
            controller.resize(handle, p.x, p.y)
            controller.selectedElement.value!!
        }
    }

    /** 두 벽 — 두 벽에 모두 닿은 첫 프레임부터 잉크 경계가 [CORNER_TOLERANCE] 안에서 그대로이고, 전 구간이 연속이다. */
    private fun TestScope.assertCornerStop(label: String, shape: ShapeElement, handle: HandlePosition, pts: List<PointEMU>) {
        val frames = drag(shape, handle, pts)
        fun walls(r: ShapeElement): Int {
            val ink = r.inkBoundsEmu()
            return listOf(ink.left <= Emu(SLACK), ink.top <= Emu(SLACK), 7_560_000L - ink.right.value <= SLACK, 10_692_000L - ink.bottom.value <= SLACK).count { it }
        }
        val both = frames.indexOfFirst { walls(it) >= 2 }
        assertTrue("$label 두 벽에 닿아야 한다", both >= 0)
        val held = frames[both].inkBoundsEmu()
        for (r in frames.drop(both)) {
            assertTrue("$label 두 벽 도달 뒤 그대로여야 한다: ${r.inkBoundsEmu()} vs $held", sameInk(r.inkBoundsEmu(), held))
        }
        assertContinuous(listOf(corners(shape)) + frames.map(::corners), pts, 2.5)
    }

    /**
     * 끄는 꼭짓점의 따라가는 좌표([coordinate])가 손가락을 따르다가(grab + 57,150k), 꼭짓점 자신이 벽 [stopAt](잉크 돌출
     * 12,700 안쪽)에 닿으면 그 자리에서 멈춘다 — 멈춘 성분의 선 위 어떤 값으로도 벽 안에 들 수 없어서다. [from] 프레임부터
     * 본다. 멈춘 첫 프레임부터 잉크 경계가 [CORNER_TOLERANCE] 안에서 그대로다.
     */
    private fun assertFollowsUntilCornerAtWall(
        label: String,
        frames: List<ShapeElement>,
        from: Int,
        grab: Long,
        stopAt: Long,
        coordinate: (ShapeElement) -> Long
    ) {
        var stop = -1
        for (i in from until frames.size) {
            val k = i + 1
            val finger = grab + STEP * k
            val actual = coordinate(frames[i])
            if (finger <= stopAt) {
                assertNear("$label k=$k 손가락을 따라야 한다", finger, actual)
                continue
            }
            if (stop < 0) stop = i
            assertTrue("$label k=$k $actual 가 벽 $stopAt 에서 멈춰야 한다", actual in (stopAt - SLACK)..stopAt)
            val held = frames[stop].inkBoundsEmu()
            assertTrue("$label k=$k 멈춘 뒤 그대로여야 한다: ${frames[i].inkBoundsEmu()} vs $held", sameInk(frames[i].inkBoundsEmu(), held))
        }
        assertTrue("$label 끄는 꼭짓점이 벽에 닿아야 한다", stop >= 0)
    }

    private fun sameInk(a: RectEMU, b: RectEMU): Boolean =
        abs((a.left - b.left).value) <= CORNER_TOLERANCE && abs((a.top - b.top).value) <= CORNER_TOLERANCE &&
            abs((a.right - b.right).value) <= CORNER_TOLERANCE && abs((a.bottom - b.bottom).value) <= CORNER_TOLERANCE

    private fun assertAllowed(label: String, shape: ShapeElement, results: List<ShapeElement>) {
        val reference = shape.inkBoundsEmu()
        for ((i, r) in results.withIndex()) {
            assertTrue("$label k=${i + 1} 엄격 허용이어야 한다: ${r.inkBoundsEmu()}",
                DefaultElementPagePlacement().overflowNotIncreased(r.inkBoundsEmu(), reference, A4))
        }
    }

    private fun assertContinuousAs(label: String, geometry: List<List<PointEMU>>, pointer: List<PointEMU>, limit: Double) {
        val ratio = maxRatio(geometry, pointer)
        assertTrue("$label 정점의 프레임 간 이동이 포인터 이동의 ${limit}배 이하여야 한다: ${"%.2f".format(ratio)}", ratio <= limit + 0.01)
    }

    /** 세 정점 v0 → v1 → v2 의 회전 방향 — 외적 부호(+1 · −1, 한 직선이면 0). 거울상이면 부호가 바뀐다. */
    private fun turn(v: List<PointEMU>): Int {
        val cross = (v[1].x - v[0].x).value.toDouble() * (v[2].y - v[0].y).value - (v[1].y - v[0].y).value.toDouble() * (v[2].x - v[0].x).value
        return cross.compareTo(0.0).coerceIn(-1, 1)
    }

    /** 다각형 정점 — 회전 적용(피벗 = 정점 bounds 중심). */
    private fun vertices(shape: ShapeElement): List<PointEMU> {
        val pivot = shape.geometry.calculateBounds()
        return shape.geometry.vertices.map { shape.transform.apply(it, pivot.centerX, pivot.centerY) }
    }

    private fun assertContinuous(geometry: List<List<PointEMU>>, pointer: List<PointEMU>, limit: Double) {
        val ratio = maxRatio(geometry, pointer)
        assertTrue("결과 모양의 프레임 간 이동이 포인터 이동의 ${limit}배 이하여야 한다: ${"%.2f".format(ratio)}", ratio <= limit + 0.01)
    }

    /** [geometry] 는 grab 모양 + 프레임별 모양, [pointer] 는 프레임별 포인터 변위. */
    private fun maxRatio(geometry: List<List<PointEMU>>, pointer: List<PointEMU>): Double {
        var max = 0.0
        var prev = PointEMU(Emu(0L), Emu(0L))
        for (i in pointer.indices) {
            val step = hypot((pointer[i].x - prev.x).value.toDouble(), (pointer[i].y - prev.y).value.toDouble())
            prev = pointer[i]
            if (step <= 0.0) continue
            val move = geometry[i + 1].indices.maxOf { k ->
                hypot((geometry[i + 1][k].x - geometry[i][k].x).value.toDouble(), (geometry[i + 1][k].y - geometry[i][k].y).value.toDouble())
            }
            max = maxOf(max, move / step)
        }
        return max
    }

    /** 뒤집힘에 불변인 네 모서리 — 비정규화 정점 (v0, v1) 에서 (v0.x,v0.y) (v1.x,v0.y) (v1.x,v1.y) (v0.x,v1.y), 회전 적용. */
    private fun corners(shape: ShapeElement): List<PointEMU> {
        val v = shape.geometry.vertices
        val pivot = shape.geometry.calculateBounds()
        return listOf(PointEMU(v[0].x, v[0].y), PointEMU(v[1].x, v[0].y), PointEMU(v[1].x, v[1].y), PointEMU(v[0].x, v[1].y))
            .map { shape.transform.apply(it, pivot.centerX, pivot.centerY) }
    }

    private fun height(shape: ShapeElement): Long = shape.geometry.vertices[1].y.value - shape.geometry.vertices[0].y.value

    private fun straight(xs: Double, ys: Double, n: Int): List<PointEMU> =
        (1..n).map { k -> PointEMU(Emu((xs * STEP * k).toLong()), Emu((ys * STEP * k).toLong())) }

    private fun path(segments: List<Pair<Double, Double>>, per: Int): List<PointEMU> {
        val out = ArrayList<PointEMU>()
        var x = 0.0
        var y = 0.0
        for ((ax, ay) in segments) repeat(per) { x += ax * STEP; y += ay * STEP; out += PointEMU(Emu(x.toLong()), Emu(y.toLong())) }
        return out
    }

    private fun randomShape(rnd: Random): Pair<ShapeElement, HandlePosition> {
        val w = 300_000L + (rnd.nextDouble() * 2_700_000).toLong()
        val h = 300_000L + (rnd.nextDouble() * 2_700_000).toLong()
        val rot = (rnd.nextDouble() * 360).toFloat()
        var shape = rectangle(0, 0, w, h, rot)
        val ink = shape.inkBoundsEmu()
        val cx = rnd.nextInt(2)
        val cy = rnd.nextInt(2)
        val gx = (rnd.nextDouble() * 600_000).toLong()
        val gy = (rnd.nextDouble() * 600_000).toLong()
        shape = shape.translated(
            if (cx == 0) Emu(gx) - ink.left else (A4.right - Emu(gx)) - ink.right,
            if (cy == 0) Emu(gy) - ink.top else (A4.bottom - Emu(gy)) - ink.bottom
        )
        return shape to HANDLES[rnd.nextInt(HANDLES.size)]
    }

    private fun square45() = rectangle(5_500_000, 3_000_000, 6_500_000, 4_000_000, 45f)

    /** 2,000,000 × 1,000,000 사각형을 [rotation] 으로 돌려 잉크 right 5,000,000 · top 50,000 에 둔다. */
    private fun tilted(rotation: Float) = rectangle(0, 0, 2_000_000, 1_000_000, rotation).let { r ->
        val ink = r.inkBoundsEmu(); r.translated(Emu(5_000_000L - ink.right.value), Emu(50_000L - ink.top.value))
    }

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

    private fun assertNear(label: String, expected: Long, actual: Long) {
        assertTrue("$label: 기대 $expected, 실제 $actual (차 ${actual - expected})", abs(actual - expected) <= SLACK)
    }

    private fun assertWall(label: String, wall: Long, actual: Long) {
        assertTrue("$label $actual 가 벽 $wall 에 닿아야 한다", actual in (wall - SLACK)..wall)
    }

    private companion object {
        /** 증분 drag 한 프레임 — 10px @160dpi. */
        const val STEP = 57_150L

        /** A4 세로 페이지 사각형. */
        val A4 = RectEMU(Emu(0L), Emu(0L), Emu(7_560_000L), Emu(10_692_000L))

        /** 벽 접촉 · 리터럴 대조 허용 오차 — 기존 벽 가드와 같은 512 EMU. */
        const val SLACK = 512L

        /** 모서리 정지 판정 폭 — 모서리 탐색 종료 폭 64 EMU. */
        const val CORNER_TOLERANCE = 64L

        val HANDLES = listOf(
            HandlePosition.TOP_LEFT, HandlePosition.TOP_RIGHT, HandlePosition.BOTTOM_RIGHT, HandlePosition.BOTTOM_LEFT,
            HandlePosition.TOP_CENTER, HandlePosition.MIDDLE_RIGHT, HandlePosition.BOTTOM_CENTER, HandlePosition.MIDDLE_LEFT
        )
    }
}
