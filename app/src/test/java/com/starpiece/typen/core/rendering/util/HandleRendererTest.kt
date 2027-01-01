package com.starpiece.typen.core.rendering.util

import android.graphics.Canvas
import android.graphics.Paint
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.RectEMU
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.rendering.ResolvedHandleChrome
import com.starpiece.typen.core.testing.BaseTest
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Px

/**
 * [HandleRenderer] 단위 테스트.
 *
 * # 검증 영역
 *
 * - **선택 영역 테두리**: `renderHandles` 가 bounds 4변 테두리(drawRect)를 정확히 1회 그린다.
 * - **편집 핸들**: 8 ResizeHandle + 1 RotationHandle = 9 핸들, 각 핸들이 흰 채우기 + 파란 테두리
 *   2 원(drawCircle)을 그려 총 18 회 호출. 변 중점을 빼면(`includeEdgeMidpoints = false` — 기운 crop 의 이미지)
 *   꼭짓점 4 + 회전 = 5 핸들, 10 회.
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
@Config(manifest = Config.NONE)
class HandleRendererTest : BaseTest() {

    private val bounds = RectEMU(Emu(0L), Emu(0L), Emu(1_000_000L), Emu(800_000L))
    private val dpi = 160f

    /** 구 하드코딩 상수(HANDLE_RADIUS_PX=8 / HANDLE_STROKE_WIDTH_PX=2 / BOUNDS_BORDER_STROKE_WIDTH_PX=1.5)
     * 와 동값인 chrome — 이 값 자체가 검증 대상이 아닌 leg([renderHandles_drawsBoundsBorder_once] 등)
     * 는 회전 오프셋도 구 상수(180,000 EMU)와 동값으로 둔다. */
    private val legacyChrome = ResolvedHandleChrome(
        handleRadiusPx = Px(8f),
        handleStrokeWidthPx = Px(2f),
        boundsBorderStrokeWidthPx = Px(1.5f),
        rotationHandleOffsetEmu = Emu(180_000L)
    )

    /**
     * 선택 영역 테두리(bounds 4변)가 drawRect 로 정확히 1회 그려진다.
     */
    @Test
    fun renderHandles_drawsBoundsBorder_once() {
        val canvas = mockk<Canvas>(relaxed = true)
        val renderer = HandleRenderer()

        renderer.renderHandles(canvas, bounds, ElementTransform.IDENTITY, dpi, legacyChrome, includeEdgeMidpoints = true)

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

        renderer.renderHandles(canvas, bounds, ElementTransform.IDENTITY, dpi, legacyChrome, includeEdgeMidpoints = true)

        verify(exactly = 18) {
            canvas.drawCircle(any(), any(), any(), any())
        }
    }

    /**
     * 변 중점을 빼면(기운 crop 의 이미지) 핸들 5개(꼭짓점 4 + 회전) × 원 2 = 10 회 drawCircle 이고, 원 중심이 꼭짓점 · 회전
     * 핸들 자리다. 리터럴(160 dpi — px = EMU × 160 / 914_400, 0.1 px 반올림): bounds (0,0)-(1_000_000,800_000) → px
     * (0,0)-(174.98, 139.98) ≈ (175, 140), 회전 오프셋 180_000 EMU → 31.50 px 위 → 회전 핸들 (87.49, −31.50) ≈ (87.5, −31.5).
     */
    @Test
    fun renderHandles_withoutEdgeMidpoints_drawsCornersAndRotationOnly() {
        val canvas = mockk<Canvas>(relaxed = true)
        val renderer = HandleRenderer()
        val xs = mutableListOf<Float>()
        val ys = mutableListOf<Float>()

        renderer.renderHandles(canvas, bounds, ElementTransform.IDENTITY, dpi, legacyChrome, includeEdgeMidpoints = false)

        verify(exactly = 10) { canvas.drawCircle(capture(xs), capture(ys), any(), any()) }
        val centers = xs.zip(ys).map { (x, y) -> Math.round(x * 10f) / 10f to Math.round(y * 10f) / 10f }.toSet()
        assertThat(centers).containsExactly(
            0f to 0f, 175f to 0f, 0f to 140f, 175f to 140f, 87.5f to -31.5f
        )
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

        renderer.renderHandles(canvas, bounds, rotated, dpi, legacyChrome, includeEdgeMidpoints = true)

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
     * 회전 핸들 중심 y 가 정확히 `-47.0f` 로 변환된다(`Emu.toPx` = emu × dpi / 914,400).
     */
    @Test
    fun renderHandles_injectedChrome_appliesRadiusAndRotationOffset() {
        val canvas = mockk<Canvas>(relaxed = true)
        val renderer = HandleRenderer()
        val chrome = ResolvedHandleChrome(
            handleRadiusPx = Px(3.5f),
            handleStrokeWidthPx = Px(0.5f),
            boundsBorderStrokeWidthPx = Px(0.25f),
            rotationHandleOffsetEmu = Emu(268_605L)
        )

        renderer.renderHandles(canvas, bounds, ElementTransform.IDENTITY, dpi, chrome, includeEdgeMidpoints = true)

        // 9 핸들 × 2 원 = 18 회 모두 주입된 반지름(3.5)으로 그려진다.
        verify(exactly = 18) {
            canvas.drawCircle(any(), any(), 3.5f, any())
        }
        // 회전 핸들(1 핸들 × 2 원)만 y = -47.0f(±0.001) 에서 그려진다.
        verify(exactly = 2) {
            canvas.drawCircle(any(), match { abs(it - (-47f)) < 0.001f }, 3.5f, any())
        }
    }

    /**
     * 주입된 [ResolvedHandleChrome] 의 **선 두께 2종** 이 실제 그리기에 쓰인 [Paint] 에 반영된다(AC1).
     *
     * 반지름·회전 오프셋은 좌표·크기 인자로 드러나 [renderHandles_injectedChrome_appliesRadiusAndRotationOffset]
     * 가 잡지만, 두께는 [Paint] 필드 대입이라 그리기 인자 어디에도 나타나지 않는다 — 대입 두 줄
     * (`handlePaint.strokeWidth` / `boundsBorderPaint.strokeWidth`)이 사라지면 Paint 기본값 `0f`
     * (hairline)로 조용히 퇴화하고, 서로 맞바꿔 대입해도 그리기 호출 수·좌표는 동일하다. 이 leg 은
     * 실제 [Canvas] 호출이 받은 Paint 를 캡처해 두 두께를 **서로 다른 값**(0.5 / 0.25)으로 대조하므로
     * 누락·교차 대입 양쪽을 모두 RED 로 만든다.
     *
     * 핸들 원은 흰 채우기(FILL) + 파란 테두리(STROKE) 2원이므로 STROKE style 인 Paint 만 두께 검사
     * 대상이다(FILL Paint 의 strokeWidth 는 렌더에 관여하지 않는다).
     */
    @Test
    fun `renderHandles_injectedChrome_appliesStrokeWidths`() {
        val canvas = mockk<Canvas>(relaxed = true)
        val renderer = HandleRenderer()
        val chrome = ResolvedHandleChrome(
            handleRadiusPx = Px(3.5f),
            handleStrokeWidthPx = Px(0.5f),
            boundsBorderStrokeWidthPx = Px(0.25f),
            rotationHandleOffsetEmu = Emu(268_605L)
        )

        renderer.renderHandles(canvas, bounds, ElementTransform.IDENTITY, dpi, chrome, includeEdgeMidpoints = true)

        // 선택 테두리(drawRect)는 boundsBorderStrokeWidthPx 로 그려진다.
        val borderPaint = slot<Paint>()
        verify(exactly = 1) {
            canvas.drawRect(any<Float>(), any(), any(), any(), capture(borderPaint))
        }
        assertThat(borderPaint.captured.strokeWidth).isEqualTo(0.25f)

        // 핸들 테두리 원(STROKE)은 handleStrokeWidthPx 로 그려진다 — 9 핸들 × 1 STROKE 원.
        val circlePaints = mutableListOf<Paint>()
        verify(exactly = 18) {
            canvas.drawCircle(any(), any(), any(), capture(circlePaints))
        }
        val strokePaints = circlePaints.filter { it.style == Paint.Style.STROKE }
        assertThat(strokePaints).hasSize(9)
        assertThat(strokePaints.map { it.strokeWidth }.toSet()).containsExactly(0.5f)
    }
}
