package com.starpiece.typen.core.rendering

import com.starpiece.typen.document.Emu
import android.graphics.Canvas
import android.graphics.Paint
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.core.testing.BaseTest

/**
 * [BackgroundRendererImpl] 단위 테스트.
 *
 * # 검증 매트릭스 (BRI-1 ~ BRI-3)
 *
 * | ID | 시나리오 | 검증 |
 * |:-:|---|---|
 * | **BRI-1** | Plain background — 흰 용지 drawRect 정확히 1 회, 페이지 테두리 없음 (dpi 72 · 160) | 호출 수 + 인자 리터럴 + Paint 색 · 스타일 |
 * | **BRI-2** | 세로 pageSize — widthEmu / heightEmu 정의 그대로 사용 | 용지 drawRect 인자 리터럴 |
 * | **BRI-3** | 가로(wide) pageSize — 실효 치수(width > height)를 그대로 소비 | 용지 drawRect 인자 리터럴 + 세로 대비 swap 관계 |
 *
 * 페이지 테두리는 렌더 파이프라인이 그리지 않는다 — 화면 전용 페이지 chrome 레이어 몫이라
 * 그 시각 값은 `PageChromePainterTest` 가 고정한다.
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
@Config(manifest = Config.NONE)
class BackgroundRendererImplTest : BaseTest() {

    /**
     * BRI-1: Plain background — 흰 용지만 그린다. `drawRect` 정확히 1 회, 인자는 page-local
     * `(0, 0, 폭, 높이)` 이고 Paint 는 흰색 · FILL 이다. 페이지 테두리(화면 전용 표시)는 그리지 않는다.
     *
     * A4 7,560,000 × 10,692,000 EMU — dpi 72: 7560000 / 914400 × 72 = 595.2756,
     * 10692000 / 914400 × 72 = 841.8898. dpi 160: 1322.8346 · 1870.8661.
     */
    @Test
    fun bri1_plainBackground_drawsOnlyWhitePaper() {
        listOf(
            72f to floatArrayOf(595.2756f, 841.8898f),
            160f to floatArrayOf(1322.8346f, 1870.8661f),
        ).forEach { (dpi, expected) ->
            val canvas = mockk<Canvas>(relaxed = true)
            val paint = slot<Paint>()

            BackgroundRendererImpl().render(
                canvas = canvas,
                pageSettings = PageSettings.DEFAULT,
                mediaContext = makeMediaContext(dpi)
            )

            val paper = capturePaperRect(canvas)
            assertEquals("dpi $dpi left", 0f, paper[0], 0.01f)
            assertEquals("dpi $dpi top", 0f, paper[1], 0.01f)
            assertEquals("dpi $dpi right", expected[0], paper[2], 0.01f)
            assertEquals("dpi $dpi bottom", expected[1], paper[3], 0.01f)
            verify { canvas.drawRect(any<Float>(), any(), any(), any(), capture(paint)) }
            assertThat(paint.captured.color).isEqualTo(0xFFFFFFFF.toInt())
            assertThat(paint.captured.style).isEqualTo(Paint.Style.FILL)
        }
    }

    /**
     * BRI-2: 세로 pageSize — widthEmu / heightEmu 정의 그대로 사용.
     *
     * A4 세로 (7,560,000 × 10,692,000 EMU) → drawRect 의 right > left 이고 bottom > top.
     */
    @Test
    fun bri2_tallPageSize_dimensionsPreserved() {
        val canvas = mockk<Canvas>(relaxed = true)
        val renderer = BackgroundRendererImpl()
        val portraitSettings = PageSettings(
            pageSize = PageSize.A4,
            margins = PageMargins.DEFAULT_40MM
        )

        renderer.render(
            canvas = canvas,
            pageSettings = portraitSettings,
            mediaContext = makeMediaContext()
        )

        // 용지 rect 는 (0, 0, pageW, pageH).
        // A4 = 7,560,000 x 10,692,000 EMU, dpi = 320 → 914400 EMU/inch 기준
        // 7560000/914400*320 = 2645.6693 / 10692000/914400*320 = 3741.7323
        val paper = capturePaperRect(canvas)
        assertEquals(0f, paper[0], 0.01f)
        assertEquals(0f, paper[1], 0.01f)
        assertEquals(2645.6693f, paper[2], 0.01f)
        assertEquals(3741.7323f, paper[3], 0.01f)
    }

    /**
     * BRI-3: 가로(wide) pageSize — 실효 치수(width > height)를 swap 없이 그대로 소비한다.
     *
     * 독립 리터럴(`3741.7323f` / `2645.6693f`)로 wide 용지 rect 를 단언하고, 세로 A4 로도
     * 렌더해 두 결과가 서로 전치 관계임을 교차 검증한다.
     */
    @Test
    fun bri3_widePageSize_effectiveDimensionsConsumed() {
        val wideCanvas = mockk<Canvas>(relaxed = true)
        val renderer = BackgroundRendererImpl()
        val wideSettings = PageSettings(
            pageSize = PageSize(widthEmu = Emu(10_692_000L), heightEmu = Emu(7_560_000L)),
            margins = PageMargins.DEFAULT_40MM
        )

        renderer.render(
            canvas = wideCanvas,
            pageSettings = wideSettings,
            mediaContext = makeMediaContext()
        )

        // wide 용지 rect — 7560000/914400*320 = 2645.6693 (높이) / 10692000/914400*320 = 3741.7323 (너비)
        val widePaper = capturePaperRect(wideCanvas)
        assertEquals(0f, widePaper[0], 0.01f)
        assertEquals(0f, widePaper[1], 0.01f)
        assertEquals(3741.7323f, widePaper[2], 0.01f)
        assertEquals(2645.6693f, widePaper[3], 0.01f)

        // 전치 관계 자체도 고정한다 — pageSize 원값 소비가 세로 A4 를 그리도록 퇴행하면
        // 두 렌더 결과가 같아져 아래 단언이 RED 가 된다.
        val portraitCanvas = mockk<Canvas>(relaxed = true)
        renderer.render(
            canvas = portraitCanvas,
            pageSettings = PageSettings(
                pageSize = PageSize.A4,
                margins = PageMargins.DEFAULT_40MM
            ),
            mediaContext = makeMediaContext()
        )
        val portraitPaper = capturePaperRect(portraitCanvas)
        assertEquals(portraitPaper[3], widePaper[2], 0.01f)
        assertEquals(portraitPaper[2], widePaper[3], 0.01f)
    }

    /**
     * `drawRect` 가 정확히 1 회(흰 용지)임을 단언하고 그 `(left, top, right, bottom)` 를 반환한다.
     */
    private fun capturePaperRect(canvas: Canvas): FloatArray {
        val lefts = mutableListOf<Float>()
        val tops = mutableListOf<Float>()
        val rights = mutableListOf<Float>()
        val bottoms = mutableListOf<Float>()
        verify(exactly = 1) {
            canvas.drawRect(
                capture(lefts),
                capture(tops),
                capture(rights),
                capture(bottoms),
                any<Paint>()
            )
        }
        return floatArrayOf(lefts[0], tops[0], rights[0], bottoms[0])
    }

    // ==================== Test fixtures ====================

    private fun makeMediaContext(dpi: Float = 320f): RenderMediaContext = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = dpi,
        dirtyRect = null,
        reservedColor = ColorSpaceHint.SRGB,
        bodies = TestBodies.store
    )
}
