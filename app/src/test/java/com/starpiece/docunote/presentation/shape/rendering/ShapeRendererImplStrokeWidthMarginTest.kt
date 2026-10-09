package com.starpiece.docunote.presentation.shape.rendering

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.FillStyle
import com.starpiece.docunote.domain.shape.model.FillType
import com.starpiece.docunote.domain.shape.model.LineDash
import com.starpiece.docunote.domain.shape.model.LineStyle
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.rendering.ColorSpaceHint
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import com.starpiece.docunote.presentation.rendering.util.LinePaintConfigurator
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.starpiece.docunote.TestBodies

/**
 * [ShapeRendererImpl.render] 의 `strokeWidthMarginPt` 계약 테스트.
 *
 * 여유는 선·화살촉의 **두께에만** 더해지고, 화살촉 길이·dash 간격 같은 폭 종속 기하는 원본
 * [LineStyle.width] 기준으로 산출됨을 draw 호출 시점 관측으로 고정한다 — 기대값은 독립 리터럴
 * (production 산식 재유도 없음).
 *
 * `BaseTest()` 상속 필수 — 상속하지 않으면 같은 클래스의 둘째 테스트부터 `DocunoteApplication`
 * Koin 이중 시작으로 실패한다(기존 `RevealBandGeometryRenderTest` 선례와 동일 함정).
 */
@RunWith(RobolectricTestRunner::class)
class ShapeRendererImplStrokeWidthMarginTest : BaseTest() {

    /** draw 호출 시점의 Path 사본 + Paint 필드 snapshot (풀링 Path/Paint 변이 대비). */
    private data class DrawSnapshot(
        val path: Path,
        val strokeWidth: Float,
        val pathEffectPresent: Boolean
    )

    private fun mediaContext(dpi: Float) = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = dpi,
        dirtyRect = null,
        reservedColor = ColorSpaceHint.SRGB,
        bodies = TestBodies.store
    )

    private fun arrowElement(width: Float): ShapeElement = ShapeElement(
        id = ElementId.generate(),
        bounds = RectEMU(left = 0L, top = 0L, right = 1_270_000L, bottom = 1L),
        zOrder = 0,
        shapeType = ShapeType.ARROW,
        geometry = ShapeGeometry(
            vertices = listOf(PointEMU(x = 0L, y = 0L), PointEMU(x = 1_270_000L, y = 0L))
        ),
        style = ShapeStyle(
            lineStyle = LineStyle(width = width),
            fillStyle = FillStyle(type = FillType.NONE)
        )
    )

    private fun rectangleElement(width: Float, dashPattern: LineDash): ShapeElement = ShapeElement(
        id = ElementId.generate(),
        bounds = RectEMU(left = 0L, top = 0L, right = 914_400L, bottom = 914_400L),
        zOrder = 0,
        shapeType = ShapeType.RECTANGLE,
        geometry = ShapeGeometry(
            vertices = listOf(PointEMU(x = 0L, y = 0L), PointEMU(x = 914_400L, y = 914_400L))
        ),
        style = ShapeStyle(
            lineStyle = LineStyle(width = width, dashPattern = dashPattern),
            fillStyle = FillStyle(type = FillType.NONE)
        )
    )

    private fun boundsOf(path: Path): RectF {
        val r = RectF()
        path.computeBounds(r, true)
        return r
    }

    /** 호출마다 [Path] 사본과 [Paint] 필드를 뜨는 mock [Canvas] — 캐시/풀링 인스턴스 변이에 안전. */
    private fun capturingCanvas(snapshots: MutableList<DrawSnapshot>): Canvas {
        val canvas = mockk<Canvas>(relaxed = true)
        every { canvas.drawPath(any<Path>(), any()) } answers {
            val path = firstArg<Path>()
            val paint = secondArg<Paint>()
            snapshots += DrawSnapshot(
                path = Path(path),
                strokeWidth = paint.strokeWidth,
                pathEffectPresent = paint.pathEffect != null
            )
        }
        return canvas
    }

    @Test
    fun `L-W1 ARROW 여유 6pt 는 선 머리 두께를 8pt 로 키우되 머리 길이는 원본 폭 기준`() {
        val renderer = ShapeRendererImpl(dpi = 72f)
        val snapshots = mutableListOf<DrawSnapshot>()
        val canvas = capturingCanvas(snapshots)

        renderer.render(canvas, arrowElement(width = 2f), mediaContext(dpi = 72f), strokeWidthMarginPt = 6f)

        // 선(line) + 화살촉(head) — ARROW 는 열린 도형이라 채움 없음.
        assertThat(snapshots).hasSize(2)
        val line = snapshots[0]
        val head = snapshots[1]

        // 독립 리터럴: 원본 2pt + 여유 6pt = 8pt, dpi 72 에서 pointToPixel 항등이라 8.0px.
        assertThat(line.strokeWidth).isWithin(1e-3f).of(8.0f)
        assertThat(head.strokeWidth).isWithin(1e-3f).of(8.0f)

        // 독립 리터럴: 머리 길이는 원본 폭(2pt) × ARROW_HEAD_LENGTH_MULTIPLIER(4) = 8px(여유 무관).
        // 두 날개는 (ex, ey) 에서 각 ±30° 로 8px 뻗어 y 범위 [ey-4, ey+4](높이 8),
        // x 범위 [ex - 8·cos30°, ex](폭 8·cos30° = 6.9282).
        val headBounds = boundsOf(head.path)
        assertThat(headBounds.height()).isWithin(1e-3f).of(8.0f)
        assertThat(headBounds.width()).isWithin(1e-3f).of(6.9282f)
    }

    @Test
    fun `L-W2 3 인자 호출은 기본값 여유 0 이라 현행 거동과 동일`() {
        val renderer = ShapeRendererImpl(dpi = 72f)
        val snapshots = mutableListOf<DrawSnapshot>()
        val canvas = capturingCanvas(snapshots)

        renderer.render(canvas, arrowElement(width = 2f), mediaContext(dpi = 72f))

        assertThat(snapshots).hasSize(2)
        val line = snapshots[0]
        val head = snapshots[1]

        // 여유 0 → 두께는 원본 폭 그대로.
        assertThat(line.strokeWidth).isWithin(1e-3f).of(2.0f)
        assertThat(head.strokeWidth).isWithin(1e-3f).of(2.0f)
        // 머리 길이는 여유와 무관하게 원본 폭 기준이라 L-W1 과 동일.
        val headBounds = boundsOf(head.path)
        assertThat(headBounds.height()).isWithin(1e-3f).of(8.0f)
    }

    /**
     * L-W3 — 점선 도형에 여유를 주어도 dash 효과는 남고 두께만 8pt 가 된다. `DashPathEffect` 는
     * 생성 뒤 간격을 노출하지 않으므로 이 leg 는 효과의 **존재**만 관측한다 — 간격의 기준 폭은
     * L-W3b 가 판별한다.
     */
    @Test
    fun `L-W3 RECTANGLE DASH 는 여유가 두께에만 더해지고 dash 효과는 유지된다`() {
        val renderer = ShapeRendererImpl(dpi = 72f)
        val snapshots = mutableListOf<DrawSnapshot>()
        val canvas = capturingCanvas(snapshots)

        renderer.render(
            canvas,
            rectangleElement(width = 2f, dashPattern = LineDash.DASH),
            mediaContext(dpi = 72f),
            strokeWidthMarginPt = 6f
        )

        // FillType.NONE — 선 drawPath 1 회만 발생.
        assertThat(snapshots).hasSize(1)
        val line = snapshots[0]
        assertThat(line.strokeWidth).isWithin(1e-3f).of(8.0f)
        assertThat(line.pathEffectPresent).isTrue()
    }

    /**
     * L-W3b — dash 간격 산식([LinePaintConfigurator.dashIntervals])이 받는 기준 폭은 여유를 더하기 **전**
     * 원본 폭이다. 산식 SSoT 에 들어가는 인자를 관측해, 여유가 configure 앞에서 폭에 합쳐지면(기준
     * 폭 8px — 간격이 4 배로 벌어진다) RED 가 되도록 판별한다. 산식 자체는 원본 그대로 실행한다.
     */
    @Test
    fun `L-W3b RECTANGLE DASH 의 dash 간격 기준 폭은 여유 가산 전 원본 폭이다`() {
        val baseWidths = mutableListOf<Float>()
        mockkObject(LinePaintConfigurator)
        try {
            every { LinePaintConfigurator.dashIntervals(any(), any()) } answers {
                baseWidths += secondArg<Float>()
                callOriginal()
            }
            val renderer = ShapeRendererImpl(dpi = 72f)
            val snapshots = mutableListOf<DrawSnapshot>()

            renderer.render(
                capturingCanvas(snapshots),
                rectangleElement(width = 2f, dashPattern = LineDash.DASH),
                mediaContext(dpi = 72f),
                strokeWidthMarginPt = 6f
            )

            // 독립 리터럴: 원본 2pt, dpi 72 에서 pointToPixel 항등이라 기준 폭 2.0px(여유 6pt 무관).
            // 같은 호출의 두께는 2 + 6 = 8.0px 로 합성된다.
            assertThat(baseWidths).containsExactly(2.0f)
            assertThat(snapshots.single().strokeWidth).isWithin(1e-3f).of(8.0f)
            assertThat(snapshots.single().pathEffectPresent).isTrue()
        } finally {
            unmockkObject(LinePaintConfigurator)
        }
    }

    @Test
    fun `L-W4 dpi 160 에서 여유 6pt 는 pt-to-px 환산된 두께로 반영된다`() {
        val renderer = ShapeRendererImpl(dpi = 160f)
        val snapshots = mutableListOf<DrawSnapshot>()
        val canvas = capturingCanvas(snapshots)

        renderer.render(
            canvas,
            rectangleElement(width = 2f, dashPattern = LineDash.SOLID),
            mediaContext(dpi = 160f),
            strokeWidthMarginPt = 6f
        )

        assertThat(snapshots).hasSize(1)
        // 독립 리터럴: (2 + 6)pt × 160 / 72 = 17.777778px.
        assertThat(snapshots[0].strokeWidth).isWithin(1e-3f).of(17.7778f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `L-W5 음수 여유는 IllegalArgumentException`() {
        val renderer = ShapeRendererImpl(dpi = 72f)
        val canvas = mockk<Canvas>(relaxed = true)

        renderer.render(
            canvas,
            rectangleElement(width = 2f, dashPattern = LineDash.SOLID),
            mediaContext(dpi = 72f),
            strokeWidthMarginPt = -1f
        )
    }
}
