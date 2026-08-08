package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import android.graphics.Paint
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Orientation
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [BackgroundRendererImpl] 단위 테스트.
 *
 * # 검증 매트릭스 (BRI-1 ~ BRI-4)
 *
 * | ID | 시나리오 | 검증 |
 * |:-:|---|---|
 * | **BRI-1** | Plain background — 그림자 / 용지 / 테두리 3 회 drawRect 호출 (UDQ-2 = A) | mockk verify |
 * | **BRI-2** | Portrait orientation — pageSize.widthEmu / heightEmu 정의 그대로 사용 | 용지 drawRect 인자 리터럴 |
 * | **BRI-3** | Landscape orientation — width ↔ height 교환 | 용지 drawRect 인자 리터럴 + Portrait 대비 swap |
 * | **BRI-4** | SSoT const 회귀 차단 — SHADOW_OFFSET / BORDER_STROKE / 색상 hex | companion 값 |
 *
 * # 격리 / 검증 전략
 *
 * - [Canvas] mockk relaxed mock — drawRect 호출 인자 / 호출 수 검증.
 * - [PageSettings] 는 실제 도메인 인스턴스 (A4 default + Landscape 분기).
 *
 * @see BackgroundRendererImpl
 * @see BackgroundRenderer
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class BackgroundRendererImplTest : BaseTest() {

    /**
     * BRI-1: Plain background — 그림자 + 흰색 용지 + 테두리 → drawRect 3 회 호출.
     *
     * UDQ-2 = A 정합 — Grid / Lined / Dotted 분기는 도메인 모델 확장 후속 영역.
     */
    @Test
    fun bri1_plainBackground_drawsShadowPageBorder() {
        val canvas = mockk<Canvas>(relaxed = true)
        val renderer = BackgroundRendererImpl()

        renderer.render(
            canvas = canvas,
            pageSettings = PageSettings.DEFAULT,
            mediaContext = makeMediaContext()
        )

        // 그림자 + 용지 + 테두리 → drawRect 정확히 3 회 호출.
        verify(exactly = 3) {
            canvas.drawRect(any<Float>(), any(), any(), any(), any<Paint>())
        }
    }

    /**
     * BRI-2: Portrait orientation — pageSize.widthEmu / heightEmu 정의 그대로 사용.
     *
     * A4 (7,560,000 × 10,692,000 EMU) Portrait → drawRect 의 right > left 이고 bottom > top.
     */
    @Test
    fun bri2_portraitOrientation_dimensionsPreserved() {
        val canvas = mockk<Canvas>(relaxed = true)
        val renderer = BackgroundRendererImpl()
        val portraitSettings = PageSettings(
            pageSize = PageSize.A4,
            margins = PageMargins.DEFAULT_40MM,
            orientation = Orientation.Portrait
        )

        renderer.render(
            canvas = canvas,
            pageSettings = portraitSettings,
            mediaContext = makeMediaContext()
        )

        // 용지 rect (2번째 drawRect) 는 (0, 0, pageW, pageH).
        // A4 = 7,560,000 x 10,692,000 EMU, dpi = 320 → 914400 EMU/inch 기준
        // 7560000/914400*320 = 2645.6693 / 10692000/914400*320 = 3741.7323
        val paper = capturePaperRect(canvas)
        assertEquals(0f, paper[0], 0.01f)
        assertEquals(0f, paper[1], 0.01f)
        assertEquals(2645.6693f, paper[2], 0.01f)
        assertEquals(3741.7323f, paper[3], 0.01f)
    }

    /**
     * BRI-3: Landscape orientation — width ↔ height 교환.
     *
     * 독립 리터럴(`3741.7323f` / `2645.6693f`)로 Landscape 용지 rect 를 단언하고,
     * 동일 페이지를 Portrait 로도 렌더해 두 결과가 서로 swap 관계임을 교차 검증한다.
     */
    @Test
    fun bri3_landscapeOrientation_widthHeightSwapped() {
        val landscapeCanvas = mockk<Canvas>(relaxed = true)
        val renderer = BackgroundRendererImpl()
        val landscapeSettings = PageSettings(
            pageSize = PageSize.A4,
            margins = PageMargins.DEFAULT_40MM,
            orientation = Orientation.Landscape
        )

        renderer.render(
            canvas = landscapeCanvas,
            pageSettings = landscapeSettings,
            mediaContext = makeMediaContext()
        )

        // Landscape 용지 rect 는 Portrait 의 width / height 가 교환된 값이어야 한다.
        // 7560000/914400*320 = 2645.6693 (세로) / 10692000/914400*320 = 3741.7323 (가로)
        val landscapePaper = capturePaperRect(landscapeCanvas)
        assertEquals(0f, landscapePaper[0], 0.01f)
        assertEquals(0f, landscapePaper[1], 0.01f)
        assertEquals(3741.7323f, landscapePaper[2], 0.01f)
        assertEquals(2645.6693f, landscapePaper[3], 0.01f)

        // swap 관계 자체도 고정한다 — orientedPageSize 가 Portrait 를 반환하도록 퇴행하면
        // 두 렌더 결과가 같아져 아래 단언이 RED 가 된다.
        val portraitCanvas = mockk<Canvas>(relaxed = true)
        renderer.render(
            canvas = portraitCanvas,
            pageSettings = PageSettings(
                pageSize = PageSize.A4,
                margins = PageMargins.DEFAULT_40MM,
                orientation = Orientation.Portrait
            ),
            mediaContext = makeMediaContext()
        )
        val portraitPaper = capturePaperRect(portraitCanvas)
        assertEquals(portraitPaper[3], landscapePaper[2], 0.01f)
        assertEquals(portraitPaper[2], landscapePaper[3], 0.01f)
    }

    /**
     * 3 회 `drawRect` 중 2번째(흰색 용지) 호출의 `(left, top, right, bottom)` 를 반환한다.
     *
     * 1번째는 그림자(offset 적용), 3번째는 테두리(용지와 동일 rect)다.
     */
    private fun capturePaperRect(canvas: Canvas): FloatArray {
        val lefts = mutableListOf<Float>()
        val tops = mutableListOf<Float>()
        val rights = mutableListOf<Float>()
        val bottoms = mutableListOf<Float>()
        verify(exactly = 3) {
            canvas.drawRect(
                capture(lefts),
                capture(tops),
                capture(rights),
                capture(bottoms),
                any<Paint>()
            )
        }
        return floatArrayOf(lefts[1], tops[1], rights[1], bottoms[1])
    }

    /**
     * BRI-4: companion const SSoT 회귀 차단.
     *
     * 시각 상수 (SHADOW_OFFSET / BORDER_STROKE / 색상 hex) 변경 회귀를 즉시 감지한다.
     */
    @Test
    fun bri4_companionConstants_regressionGuard() {
        // SSoT 값 — LegacyBackgroundRenderer 와 수치 동등.
        assertThat(BackgroundRendererImpl.SHADOW_OFFSET_PX).isEqualTo(4f)
        assertThat(BackgroundRendererImpl.BORDER_STROKE_WIDTH_PX).isEqualTo(1f)
        assertThat(BackgroundRendererImpl.SHADOW_COLOR_HEX).isEqualTo("#CCCCCC")
        assertThat(BackgroundRendererImpl.BORDER_COLOR_HEX).isEqualTo("#DDDDDD")
    }

    // ==================== Test fixtures ====================

    private fun makeMediaContext(): RenderMediaContext = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = 320f,
        clipBounds = null,
        dirtyRect = null,
        reservedColor = ColorSpaceHint.SRGB
    )
}
