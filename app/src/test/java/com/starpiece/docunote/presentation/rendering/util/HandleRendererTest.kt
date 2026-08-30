package com.starpiece.docunote.presentation.rendering.util

import android.graphics.Canvas
import android.graphics.Paint
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.RectEMU
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [HandleRenderer] 단위 테스트.
 *
 * # 검증 영역
 *
 * - **선택 영역 테두리**: `renderHandles` 가 bounds 4변 테두리(drawRect)를 정확히 1회 그린다.
 * - **편집 핸들**: 8 ResizeHandle + 1 RotationHandle = 9 핸들, 각 핸들이 흰 채우기 + 파란 테두리
 *   2 원(drawCircle)을 그려 총 18 회 호출.
 * - **회전 정합**: 회전 transform 시 테두리/핸들이 모두 `withElementTransform` 블록 안에서
 *   그려지므로(save/restore) 테두리 사각형도 핸들과 함께 회전된다 — save/restore 1쌍 검증.
 *
 * # 격리 / 검증 전략
 *
 * - [Canvas] mockk relaxed mock — drawRect / drawCircle / save / restore 호출 수 검증.
 * - [withElementTransform] 의 transform 적용은 relaxed mock 에서 no-op 이므로
 *   그리기 호출 수가 transform 유무와 무관하게 동일하다 (테두리 1 + 핸들 18).
 *
 * @see HandleRenderer
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class HandleRendererTest : BaseTest() {

    private val bounds = RectEMU(0L, 0L, 1_000_000L, 800_000L)
    private val dpi = 160f

    /**
     * 선택 영역 테두리(bounds 4변)가 drawRect 로 정확히 1회 그려진다.
     */
    @Test
    fun renderHandles_drawsBoundsBorder_once() {
        val canvas = mockk<Canvas>(relaxed = true)
        val renderer = HandleRenderer()

        renderer.renderHandles(canvas, bounds, ElementTransform.IDENTITY, dpi)

        verify(exactly = 1) {
            canvas.drawRect(any<Float>(), any(), any(), any(), any<Paint>())
        }
    }

    /**
     * 9 핸들(8 ResizeHandle + 1 RotationHandle) × 2 원(흰 채우기 + 파란 테두리) = 18 회 drawCircle.
     */
    @Test
    fun renderHandles_drawsNineHandleCircles() {
        val canvas = mockk<Canvas>(relaxed = true)
        val renderer = HandleRenderer()

        renderer.renderHandles(canvas, bounds, ElementTransform.IDENTITY, dpi)

        verify(exactly = 18) {
            canvas.drawCircle(any(), any(), any(), any())
        }
    }

    /**
     * 회전 transform 시 테두리/핸들이 동일 [CanvasTransformHelper.withElementTransform] 블록 안에서
     * 그려진다 — save/restore 1쌍으로 묶여 테두리 사각형도 핸들과 함께 회전 정합됨을 검증.
     */
    @Test
    fun renderHandles_rotatedTransform_drawsInsideSingleSaveRestore() {
        val canvas = mockk<Canvas>(relaxed = true)
        val renderer = HandleRenderer()
        val rotated = ElementTransform.IDENTITY.copy(rotation = 30f)

        renderer.renderHandles(canvas, bounds, rotated, dpi)

        // 비-항등 transform → save/restore 1쌍 안에서 테두리 + 핸들이 함께 그려진다.
        verify(exactly = 1) { canvas.save() }
        verify(exactly = 1) { canvas.restore() }
        verify(exactly = 1) { canvas.drawRect(any<Float>(), any(), any(), any(), any<Paint>()) }
        verify(exactly = 18) { canvas.drawCircle(any(), any(), any(), any()) }
    }
}
