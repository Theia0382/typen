package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.ui.unit.IntSize
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.Point2D
import com.starpiece.docunote.presentation.gesture.GestureAction
import com.starpiece.docunote.presentation.rendering.ViewportCalculator
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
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
    private val realCalculator: ViewportCalculator = ViewportManagerImpl()
    private val document: Document = Document.createEmpty()

    private fun action(
        centroidX: Float = 0f,
        centroidY: Float = 0f,
        factor: Float = 1f,
        panX: Float = 0f,
        panY: Float = 0f
    ): GestureAction.ViewportTransform = GestureAction.ViewportTransform(
        centroid = Point2D(centroidX, centroidY),
        factor = factor,
        panDelta = Point2D(panX, panY)
    )

    @Test
    fun `1-finger pan factor 1f — scale 불변 + pan 부호 반전`() {
        val base = TransformState.IDENTITY // scale=1, offset=(0,0)

        // panDelta=(30, 50) (finger 이동) → pan(deltaScreen=-30, -50, scale=1) → content delta = (-30, -50).
        val result = viewportCascade(
            base = base,
            action = action(factor = 1f, panX = 30f, panY = 50f),
            document = document,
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
            document = document,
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
            document = document,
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
            document = document,
            viewportSize = IntSize(800, 600),
            viewportCalculator = mockCalculator,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        // 반환은 constrainTransform 의 반환 그대로.
        assertEquals(sentinel, result)

        // constrainTransform 에 전달된 것은 zoom→pan cascade 결과.
        val expectedZoomed = base.zoom(factor = 1.5f, pivotX = 50f, pivotY = 60f)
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

    @Test
    fun `viewportCascade — pan 0 + factor 1f 는 base 와 동일 (no-op)`() {
        val base = TransformState(scale = 1.5f, offsetX = 100f, offsetY = 200f)

        val result = viewportCascade(
            base = base,
            action = action(factor = 1f, panX = 0f, panY = 0f),
            document = document,
            viewportSize = IntSize.Zero,
            viewportCalculator = realCalculator,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertEquals(base.scale, result.scale, 1e-4f)
        assertEquals(base.offsetX, result.offsetX, 1e-4f)
        assertEquals(base.offsetY, result.offsetY, 1e-4f)
    }
}
