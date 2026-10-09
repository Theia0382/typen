package com.starpiece.docunote.presentation.shape.rendering

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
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
import io.mockk.every
import io.mockk.mockk
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.starpiece.docunote.TestBodies

/**
 * [ShapeRendererImpl] 의 선 Paint 위임 관측 테스트.
 *
 * [ShapeRendererImpl.configureLinePaint] 는
 * [com.starpiece.docunote.presentation.rendering.util.LinePaintConfigurator.configure]
 * 위임 thin wrapper 다. 기존 Shape 렌더 suite(CacheKey / InvalidatePath / MediaRegression /
 * PathBounds / ResizePerf)에는 linePaint 필드 값 단언이 없어 위임 wrapper 의 인자 오결선
 * (잘못된 dpi / Paint 전달)을 잡지 못하므로, 본 테스트가 draw 호출 시점 Paint 필드 capture 로
 * paint 의미 회귀를 담당한다 — strokeWidth 기대값은 독립 리터럴 (산식 비복제).
 */
@RunWith(RobolectricTestRunner::class)
class ShapeRendererImplLinePaintDelegationTest : BaseTest() {

    /** draw 호출 시점의 Paint 필드 snapshot (풀링 Paint 변이 대비). */
    private data class PaintSnapshot(
        val color: Int,
        val strokeWidth: Float,
        val pathEffectPresent: Boolean,
        val style: Paint.Style
    )

    /** strokeWidth float 비교 허용 오차. */
    private val tolerance = 1e-4f

    private fun rectShape(lineStyle: LineStyle): ShapeElement = ShapeElement(
        id = ElementId("shape-delegation"),
        bounds = RectEMU(left = 0L, top = 0L, right = 914_400L, bottom = 914_400L),
        zOrder = 0,
        shapeType = ShapeType.RECTANGLE,
        geometry = ShapeGeometry(
            vertices = listOf(
                PointEMU(x = 0L, y = 0L),
                PointEMU(x = 914_400L, y = 914_400L)
            )
        ),
        style = ShapeStyle(
            lineStyle = lineStyle,
            // FillType.NONE — drawPath 가 선 1회만 발생하도록 고정 (관측 단순화).
            fillStyle = FillStyle(type = FillType.NONE)
        )
    )

    private fun mediaContext(dpi: Float) = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = dpi,
        dirtyRect = null,
        reservedColor = ColorSpaceHint.SRGB,
        bodies = TestBodies.store
    )

    @Test
    fun `SLD-1 — 2pt DASH 선이 160dpi 에서 4_444444px DASH Paint 로 그려진다`() {
        val renderer = ShapeRendererImpl(dpi = 160f)
        val snapshots = mutableListOf<PaintSnapshot>()
        val canvas = mockk<Canvas>(relaxed = true)
        every { canvas.drawPath(any<Path>(), any()) } answers {
            val paint = secondArg<Paint>()
            snapshots += PaintSnapshot(
                color = paint.color,
                strokeWidth = paint.strokeWidth,
                pathEffectPresent = paint.pathEffect != null,
                style = paint.style
            )
        }

        val element = rectShape(
            LineStyle(color = 0xFF336699.toInt(), width = 2f, dashPattern = LineDash.DASH)
        )

        renderer.render(canvas, element, mediaContext(dpi = 160f))

        // FillType.NONE — 선 drawPath 1회만 발생.
        assertThat(snapshots).hasSize(1)

        val line = snapshots[0]
        // 독립 리터럴: 2pt @ 160dpi => 4.444444…px — 위임 wrapper 가 자기 dpi / linePaint 를
        // 정확히 전달했는지(인자 오결선 회귀)를 draw 시점 관측으로 고정.
        assertThat(line.strokeWidth).isWithin(tolerance).of(4.444444f)
        assertThat(line.pathEffectPresent).isTrue()
        assertThat(line.color).isEqualTo(0xFF336699.toInt())
        assertThat(line.style).isEqualTo(Paint.Style.STROKE)
    }
}
