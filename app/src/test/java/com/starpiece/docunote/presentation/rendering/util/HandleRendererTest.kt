package com.starpiece.docunote.presentation.rendering.util

import android.graphics.Canvas
import android.graphics.Paint
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.rendering.ResolvedHandleChrome
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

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

    /** 구 하드코딩 상수(HANDLE_RADIUS_PX=8 / HANDLE_STROKE_WIDTH_PX=2 / BOUNDS_BORDER_STROKE_WIDTH_PX=1.5)
     * 와 동값인 chrome — 이 값 자체가 검증 대상이 아닌 leg([renderHandles_drawsBoundsBorder_once] 등)
     * 는 회전 오프셋도 구 상수([HandlePosition.ROTATION_HANDLE_OFFSET])와 동값으로 둔다. */
    private val legacyChrome = ResolvedHandleChrome(
        handleRadiusPx = 8f,
        handleStrokeWidthPx = 2f,
        boundsBorderStrokeWidthPx = 1.5f,
        rotationHandleOffsetEmu = 180_000L
    )

    /**
     * 선택 영역 테두리(bounds 4변)가 drawRect 로 정확히 1회 그려진다.
     */
    @Test
    fun renderHandles_drawsBoundsBorder_once() {
        val canvas = mockk<Canvas>(relaxed = true)
        val renderer = HandleRenderer()

        renderer.renderHandles(canvas, bounds, ElementTransform.IDENTITY, dpi, legacyChrome)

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

        renderer.renderHandles(canvas, bounds, ElementTransform.IDENTITY, dpi, legacyChrome)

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

        renderer.renderHandles(canvas, bounds, rotated, dpi, legacyChrome)

        // 비-항등 transform → save/restore 1쌍 안에서 테두리 + 핸들이 함께 그려진다.
        verify(exactly = 1) { canvas.save() }
        verify(exactly = 1) { canvas.restore() }
        verify(exactly = 1) { canvas.drawRect(any<Float>(), any(), any(), any(), any<Paint>()) }
        verify(exactly = 18) { canvas.drawCircle(any(), any(), any(), any()) }
    }

    /**
     * 주입된 [ResolvedHandleChrome] 이 핸들 시각 반지름·회전 핸들 위치에 그대로 반영된다(AC1) —
     * 핸들 시각 크기와 회전 오프셋이 화면 dp 규격 단일 원천에서 나온다.
     *
     * 리터럴은 production 어느 상수와도 다른 값(반지름 3.5 / 오프셋 268,605 EMU)이라, 본문이 주입을
     * 무시하고 구 하드코딩 상수를 계속 쓰면 실패한다. `268,605 = 5,715 × 47` 이라 dpi 160 에서
     * 회전 핸들 중심 y 가 정확히 `-47.0f` 로 변환된다(`emuToPixel = emu × dpi / 914,400`).
     */
    @Test
    fun renderHandles_injectedChrome_appliesRadiusAndRotationOffset() {
        val canvas = mockk<Canvas>(relaxed = true)
        val renderer = HandleRenderer()
        val chrome = ResolvedHandleChrome(
            handleRadiusPx = 3.5f,
            handleStrokeWidthPx = 0.5f,
            boundsBorderStrokeWidthPx = 0.25f,
            rotationHandleOffsetEmu = 268_605L
        )

        renderer.renderHandles(canvas, bounds, ElementTransform.IDENTITY, dpi, chrome)

        // 9 핸들 × 2 원 = 18 회 모두 주입된 반지름(3.5)으로 그려진다.
        verify(exactly = 18) {
            canvas.drawCircle(any(), any(), 3.5f, any())
        }
        // 회전 핸들(1 핸들 × 2 원)만 y = -47.0f(±0.001) 에서 그려진다.
        verify(exactly = 2) {
            canvas.drawCircle(any(), match { abs(it - (-47f)) < 0.001f }, 3.5f, any())
        }
    }
}
