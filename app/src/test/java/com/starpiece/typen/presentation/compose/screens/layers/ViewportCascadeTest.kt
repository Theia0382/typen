package com.starpiece.typen.presentation.compose.screens.layers

import androidx.compose.ui.unit.IntSize
import com.starpiece.typen.core.document.geometry.CoordinateSystem
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.domain.layout.PageFlowAxis
import com.starpiece.typen.domain.layout.TransformState
import com.starpiece.typen.domain.layout.model.PointPx
import com.starpiece.typen.presentation.compose.screens.input.viewportCascade
import com.starpiece.typen.presentation.gesture.GestureAction
import com.starpiece.typen.presentation.rendering.ViewportCalculator
import com.starpiece.typen.presentation.rendering.ViewportManagerImpl
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * [viewportCascade] 단위 테스트 — `ViewportTransform` 합성 액션의 [TransformState] cascade 검증.
 *
 * # 검증 영역
 *
 * - **1-finger pan (factor=1f)**: scale 불변 + pan 부호 반전 적용.
 * - **2-finger zoom + pan**: zoom(centroid pivot) → pan(zoomed.scale 기준) cascade 순서.
 * - **constrainTransform 위임**: cascade 결과가 [ViewportCalculator.constrainTransform] 에 전달되고
 *   그 반환이 곧 cascade 산출.
 * - **부호 반전**: `panDelta` 가 부호 반전(`-`)되어 [TransformState.pan] 에 전달.
 *
 * cascade 산식 자체의 정합을 isolate 하기 위해, constrainTransform clamp 영향이 없는 케이스
 * ([IntSize.Zero] → 입력 그대로 반환)와 mock 위임 검증을 함께 둔다.
 */
class ViewportCascadeTest {

    // constrainTransform(viewportSize = Zero) 은 입력 그대로 반환 → cascade 산식만 isolate.
    private val realCalculator: ViewportCalculator = ViewportManagerImpl(PageFlowAxis.VERTICAL)
    private val document: Document = Document.createEmpty()

    private fun action(
        centroidX: Float = 0f,
        centroidY: Float = 0f,
        factor: Float = 1f,
        panX: Float = 0f,
        panY: Float = 0f
    ): GestureAction.ViewportTransform = GestureAction.ViewportTransform(
        centroid = PointPx(centroidX, centroidY),
        factor = factor,
        panDelta = PointPx(panX, panY)
    )

    @Test
    fun `1-finger pan factor 1f — scale 불변 + pan 부호 반전`() {
        val base = TransformState.IDENTITY // scale=1, offset=(0,0)

        // panDelta=(30, 50) (finger 이동) → pan(deltaScreen=-30, -50, scale=1) → content delta = (-30, -50).
        val result = viewportCascade(
            base = base,
            action = action(factor = 1f, panX = 30f, panY = 50f),
            documentProvider = { document },
            viewportSize = IntSize.Zero, // constrain no-op
            viewportCalculator = realCalculator,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertEquals(1f, result.scale, 1e-4f)
        assertEquals(-30f, result.offsetX, 1e-4f)
        assertEquals(-50f, result.offsetY, 1e-4f)
    }

    @Test
    fun `1-finger pan — scale 2 시 content delta 는 screen delta 절반`() {
        // base scale=2 → screen pixel delta 는 content pixel 절반 (손가락 추종 정합).
        val base = TransformState(scale = 2f)

        val result = viewportCascade(
            base = base,
            action = action(factor = 1f, panX = 40f, panY = 20f),
            documentProvider = { document },
            viewportSize = IntSize.Zero,
            viewportCalculator = realCalculator,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertEquals(2f, result.scale, 1e-4f)
        // deltaScreen=-40 / scale 2 = content -20.
        assertEquals(-20f, result.offsetX, 1e-4f)
        assertEquals(-10f, result.offsetY, 1e-4f)
    }

    @Test
    fun `2-finger zoom — scale 가 factor 배율로 갱신`() {
        val base = TransformState.IDENTITY

        val result = viewportCascade(
            base = base,
            action = action(centroidX = 100f, centroidY = 100f, factor = 2f, panX = 0f, panY = 0f),
            documentProvider = { document },
            viewportSize = IntSize.Zero,
            viewportCalculator = realCalculator,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        // scale 1 * 2 = 2.
        assertEquals(2f, result.scale, 1e-4f)
    }

    @Test
    fun `viewportCascade — zoom-then-pan cascade 가 constrainTransform 에 전달되고 반환이 곧 산출`() {
        val mockCalculator: ViewportCalculator = mockk()
        val passed = slot<TransformState>()
        val sentinel = TransformState(scale = 3f, offsetX = 7f, offsetY = 9f)
        every {
            mockCalculator.constrainTransform(any(), capture(passed), any(), any())
        } returns sentinel

        val base = TransformState.IDENTITY
        val result = viewportCascade(
            base = base,
            action = action(centroidX = 50f, centroidY = 60f, factor = 1.5f, panX = 10f, panY = 20f),
            documentProvider = { document },
            viewportSize = IntSize(800, 600),
            viewportCalculator = mockCalculator,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        // 반환은 constrainTransform 의 반환 그대로.
        assertEquals(sentinel, result)

        // constrainTransform 에 전달된 것은 zoom→pan cascade 결과.
        // zoom pivot 은 viewport 중앙(Px=800/2=400, Py=600/2=300) 보정 후 전달: centroid(50,60) → (-350,-240).
        val expectedZoomed = base.zoom(factor = 1.5f, pivotX = 50f - 400f, pivotY = 60f - 300f)
        val expectedPanned = expectedZoomed.pan(
            deltaScreenX = -10f,
            deltaScreenY = -20f,
            scale = expectedZoomed.scale
        )
        assertEquals(expectedPanned, passed.captured)

        verify(exactly = 1) {
            mockCalculator.constrainTransform(document, expectedPanned, IntSize(800, 600), CoordinateSystem.DEFAULT_DPI)
        }
    }

    /**
     * 중앙 screen pivot forward 모델: `screenCoord = (content − offset)·scale + P·(1 − scale)`.
     * 화면 변환 layer pivot 이 viewport 중앙(P = viewport/2)에 놓인 라이브 합성과 동형.
     */
    private fun screenForward(content: Float, offset: Float, scale: Float, pivotCenter: Float): Float =
        (content - offset) * scale + pivotCenter * (1f - scale)

    /** 화면 좌표 → content 좌표 (위 forward 의 역). */
    private fun screenToContent(screen: Float, offset: Float, scale: Float, pivotCenter: Float): Float =
        (screen - pivotCenter * (1f - scale)) / scale + offset

    @Test
    fun `zoom pivot 중앙 보정 — 화면 centroid 가 zoom 전후 같은 screen 위치에 양축 고정`() {
        // viewport 2330x1494 (실기기), centroid 화면(200, 1200). 중앙 Px=1165, Py=747.
        // 중앙 보정 pivot 은 viewportSize 에서 산출되므로 실측 viewportSize 를 전달하고,
        // constrainTransform 은 입력 그대로 통과시키는 mock 으로 두어 zoom 산식만 isolate.
        val viewport = IntSize(2330, 1494)
        val pivotCx = viewport.width.toFloat() / 2f
        val pivotCy = viewport.height.toFloat() / 2f
        val base = TransformState(scale = 1.0f, offsetX = 50f, offsetY = 80f)
        val centroidScreenX = 200f
        val centroidScreenY = 1200f

        val passthroughCalculator: ViewportCalculator = mockk()
        val cascaded = slot<TransformState>()
        every {
            passthroughCalculator.constrainTransform(any(), capture(cascaded), any(), any())
        } answers { cascaded.captured }

        // 화면 centroid 위치에 현재 보이는 content 점.
        val contentAtCentroidX = screenToContent(centroidScreenX, base.offsetX, base.scale, pivotCx)
        val contentAtCentroidY = screenToContent(centroidScreenY, base.offsetY, base.scale, pivotCy)

        // factor=0.5 zoom-out — viewportCascade 가 중앙 보정 pivot 으로 zoom 적용 (pan/constrain 무영향).
        val result = viewportCascade(
            base = base,
            action = action(centroidX = centroidScreenX, centroidY = centroidScreenY, factor = 0.5f),
            documentProvider = { document },
            viewportSize = viewport,
            viewportCalculator = passthroughCalculator,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        // zoom 후 같은 content 점의 화면 위치가 centroid 에 양축 고정.
        val newScreenX = screenForward(contentAtCentroidX, result.offsetX, result.scale, pivotCx)
        val newScreenY = screenForward(contentAtCentroidY, result.offsetY, result.scale, pivotCy)
        assertEquals(centroidScreenX, newScreenX, 1e-2f)
        assertEquals(centroidScreenY, newScreenY, 1e-2f)
    }

    @Test
    fun `중앙 보정 없는 raw centroid pivot 은 화면 centroid 가 drift — negative oracle`() {
        // 보정이 없을 때(raw centroid 를 origin-relative pivot 으로 직접 사용) 화면 centroid 가 고정되지
        // 않고 drift 함을 단정 — 중앙 보정의 필요성 가드.
        val pivotCx = 1165f // viewport width 2330 / 2
        val base = TransformState(scale = 1.0f, offsetX = 0f, offsetY = 0f)
        val centroidScreenX = 200f

        val contentAtCentroidX = screenToContent(centroidScreenX, base.offsetX, base.scale, pivotCx)

        // 보정 없는 raw pivot 직접 zoom (중앙 보정 미적용 동작 모사).
        val rawZoomed = base.zoom(factor = 0.5f, pivotX = centroidScreenX, pivotY = 0f)
        val driftedScreenX = screenForward(contentAtCentroidX, rawZoomed.offsetX, rawZoomed.scale, pivotCx)

        // drift 발생 — raw centroid 를 origin-relative pivot 으로 직접 쓰면 forward 의 Px 항
        // (P·(1−scale)) 이 보정되지 않아 화면 centroid 가 고정되지 않는다.
        val drift = kotlin.math.abs(driftedScreenX - centroidScreenX)
        org.junit.Assert.assertTrue(
            "raw centroid pivot 은 화면 centroid 를 고정하지 못하고 drift 해야 함 (drift=$drift)",
            drift > 100f
        )
        // 수치 정합: drift = Px·(1 − scale) = 1165·(1 − 0.5) = 582.5px.
        assertEquals(582.5f, drift, 1e-1f)
    }

    @Test
    fun `viewportCascade — pan 0 + factor 1f 는 base 와 동일 (no-op)`() {
        val base = TransformState(scale = 1.5f, offsetX = 100f, offsetY = 200f)

        val result = viewportCascade(
            base = base,
            action = action(factor = 1f, panX = 0f, panY = 0f),
            documentProvider = { document },
            viewportSize = IntSize.Zero,
            viewportCalculator = realCalculator,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertEquals(base.scale, result.scale, 1e-4f)
        assertEquals(base.offsetX, result.offsetX, 1e-4f)
        assertEquals(base.offsetY, result.offsetY, 1e-4f)
    }

    /**
     * edge scroll 부호 문서화(회귀 대조, RED 없음) — `TextSelectionEdgeScroll.edgePanDelta` 가
     * 낳는 `panDelta.y` 음수(아래쪽 가장자리 체류)가 이 기존 cascade 를 거치면 `offsetY` 증가로
     * 뒤집힘을 고정한다. `panY=−10`, scale=1 → `offsetY = -panY/scale = +10`(손계산).
     */
    @Test
    fun `edge scroll pan sign — negative panY increases offsetY at scale 1`() {
        val base = TransformState.IDENTITY

        val result = viewportCascade(
            base = base,
            action = action(factor = 1f, panX = 0f, panY = -10f),
            documentProvider = { document },
            viewportSize = IntSize.Zero,
            viewportCalculator = realCalculator,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertEquals(10f, result.offsetY, 1e-4f)
    }

    /**
     * 같은 부호 문서화 — scale=2 시 content px 이동은 screen px 의 절반(`+5`)이다(손계산,
     * `-panY/scale`).
     */
    @Test
    fun `edge scroll pan sign — negative panY increases offsetY by half at scale 2`() {
        val base = TransformState(scale = 2f)

        val result = viewportCascade(
            base = base,
            action = action(factor = 1f, panX = 0f, panY = -10f),
            documentProvider = { document },
            viewportSize = IntSize.Zero,
            viewportCalculator = realCalculator,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertEquals(2f, result.scale, 1e-4f)
        assertEquals(5f, result.offsetY, 1e-4f)
    }
}
