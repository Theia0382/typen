package com.starpiece.docunote.presentation.rendering

import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.body.StrokeLod
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.StackingTier
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.document.model.inkBoundsEmu
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.handwriting.rendering.BrushPathBuilder
import com.starpiece.docunote.testStroke
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * 획 잉크 경계가 LOD 로 그린 렌더 곡선을 덮는다 — 렌더(점 걸러내기 · Catmull-Rom · 필압 펜 외곽선 · 끝 캡)가 만든 경로의
 * `Path.computeBounds`(제어점 상자 — 곡선은 제어점 껍질 안)를, 펜 · 형광펜은 Paint 선 반폭만큼 넓혀, 잉크 경계(px 환산) 안인지
 * 본다. 실 Skia(NATIVE)로 경로를 만든다.
 *
 * 여유는 부동소수 0.01 px 뿐이다 — 안티앨리어싱 몫(0.5 px)을 두면 72 dpi 에서 6,350 EMU 로 걸러내기 거리 상한과 같은 크기라 산식의
 * 걸러내기 몫이 빠져도 통과한다.
 *
 * 고정 획: ⓐ 걸러내기가 연달아 일어나는 몰린 점 + 도약(PEN 0.3 pt — 72 dpi 에서 0.5 px = 6,350 EMU 안에 점 64 개가 몰림).
 * 몰린 점은 한 직선 위라 LOD 생성(직선까지의 거리로 솎음)이 버리므로, LOD 를 그 점 그대로 둔 element 로 본다 — 산식은 어떤 LOD
 * 에도 렌더 곡선을 덮어야 하고, 이 leg 는 렌더의 점 걸러내기가 연달아 일어나는 이웃을 산식이 덮는지 본다(걸러내기 거리 상한을
 * 절반으로 줄이면 실패한다) ⓑ 10 cm 꺾임(펜 종류 셋). 그 밖에 씨앗 고정 무작위 획(걸러내기 거리 안 걸음과 도약을 섞음, 펜 종류 셋)을 dpi 72 · 160 · 420 에서.
 * 원본으로 그린 곡선은 산식 보장 밖이라 보지 않는다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StrokeInkBoundsRenderCoverageTest : BaseTest() {

    private val dpis = listOf(72f, 160f, 420f)
    private val inkPens = listOf(PenType.PEN, PenType.PRESSURE_PEN, PenType.HIGHLIGHTER)

    private fun stroke(penType: PenType, baseWidth: Float, points: List<StrokePoint>): StrokeElement = testStroke(
        id = ElementId.generate(),
        bounds = RectEMU(points.minOf { it.x }, points.minOf { it.y }, points.maxOf { it.x }, points.maxOf { it.y }),
        zOrder = StackingTier.HANDWRITING.zOrder,
        penType = penType,
        color = 0xFF000000.toInt(),
        baseWidth = baseWidth,
        points = points
    )

    /** [element] 의 LOD 를 [points] 그대로(솎지 않음)로 바꾼 element — 상대 좌표는 element 원점 기준, 필압 단계 128. */
    private fun withUnthinnedLod(element: StrokeElement, points: List<StrokePoint>): StrokeElement {
        val origin = element.origin
        val lod = StrokeLod(
            IntArray(points.size) { (points[it].x - origin.x).toInt() },
            IntArray(points.size) { (points[it].y - origin.y).toInt() },
            ByteArray(points.size) { 128.toByte() }
        )
        return StrokeElement(
            id = element.id, bounds = element.bounds, zOrder = element.zOrder, penType = element.penType,
            color = element.color, baseWidth = element.baseWidth, body = element.body, lod = lod
        )
    }

    private fun point(x: Long, y: Long, pressure: Float = 0.5f, t: Long = 0L) = StrokePoint(x = x, y = y, pressure = pressure, timestamp = t)

    /** [element] 를 LOD 로 [dpi] 에서 그린 경로의 제어점 상자(펜 · 형광펜은 선 반폭만큼 넓힘)가 잉크 경계 안인지. */
    private fun assertCovered(label: String, element: StrokeElement, dpi: Float) {
        val path = BrushPathBuilder.buildPath(
            strokePointsToDraw(element, body = null, lodAllowed = true),
            element.penType, element.baseWidth, StrokePathGenerator(dpi), Path()
        ) ?: return
        val drawn = RectF().also { path.computeBounds(it, true) }
        val paint = Paint()
        BrushPathBuilder.configureLivePaint(paint, PenConfig(penType = element.penType, baseWidth = element.baseWidth), dpi)
        if (paint.style == Paint.Style.STROKE) drawn.inset(-paint.strokeWidth / 2f, -paint.strokeWidth / 2f)
        val ink = element.inkBoundsEmu()
        val tolerance = 0.01f
        val message = "$label dpi=$dpi drawn=$drawn ink=$ink"
        assertWithMessage(message).that(drawn.left).isAtLeast(CoordinateSystem.emuToPixel(ink.left, dpi) - tolerance)
        assertWithMessage(message).that(drawn.top).isAtLeast(CoordinateSystem.emuToPixel(ink.top, dpi) - tolerance)
        assertWithMessage(message).that(drawn.right).isAtMost(CoordinateSystem.emuToPixel(ink.right, dpi) + tolerance)
        assertWithMessage(message).that(drawn.bottom).isAtMost(CoordinateSystem.emuToPixel(ink.bottom, dpi) + tolerance)
    }

    @Test
    fun `clustered points followed by a jump stay inside the ink bounds`() {
        val points = (0..64).map { point(0L, 6_400L - 100L * it, t = it.toLong()) } +
            (1..63).map { point(-100L * it, 0L, t = 64L + it) } +
            point(-25_350L, 0L, t = 128L)
        val element = withUnthinnedLod(stroke(PenType.PEN, 0.3f, points), points)
        assertWithMessage("LOD keeps every clustered point").that(element.lod.size).isEqualTo(points.size)

        dpis.forEach { assertCovered("clustered", element, it) }
    }

    @Test
    fun `a ten centimetre bend stays inside the ink bounds for every pen`() {
        val points = listOf(point(0L, 0L), point(2_540_000L, 0L, t = 1L), point(0L, 254_000L, t = 2L))

        for (pen in inkPens) {
            val element = stroke(pen, 2f, points)
            dpis.forEach { assertCovered("bend $pen", element, it) }
        }
    }

    @Test
    fun `seeded random strokes stay inside the ink bounds`() {
        val random = Random(338)
        repeat(300) { index ->
            val pen = inkPens[random.nextInt(inkPens.size)]
            val baseWidth = 0.3f + random.nextFloat() * 7.7f
            var x = 1_000_000.0
            var y = 1_000_000.0
            val points = (0 until 3 + random.nextInt(60)).map { t ->
                val step = if (random.nextFloat() < 0.6f) random.nextDouble(0.0, 8_000.0) else random.nextDouble(8_000.0, 250_000.0)
                val angle = random.nextDouble(0.0, 2 * Math.PI)
                x += step * cos(angle)
                y += step * sin(angle)
                point(x.toLong(), y.toLong(), pressure = random.nextFloat(), t = t.toLong())
            }
            val element = stroke(pen, baseWidth, points)
            dpis.forEach { assertCovered("random#$index $pen w=$baseWidth", element, it) }
        }
    }
}
