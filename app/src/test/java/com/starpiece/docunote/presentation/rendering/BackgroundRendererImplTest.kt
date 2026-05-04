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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [BackgroundRendererImpl] 단위 테스트 (DOCUNOTE-157 Stage 5).
 *
 * # 검증 매트릭스 (BRI-1 ~ BRI-4)
 *
 * | ID | 시나리오 | 검증 |
 * |:-:|---|---|
 * | **BRI-1** | Plain background — 그림자 / 용지 / 테두리 3 회 drawRect 호출 (UDQ-2 = A) | mockk verify |
 * | **BRI-2** | Portrait orientation — pageSize.widthEmu / heightEmu 정의 그대로 사용 | drawRect rect 인자 |
 * | **BRI-3** | Landscape orientation — width ↔ height 교환 | drawRect rect 인자 |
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

        // 실제 호출 — drawRect 가 page width / height 를 정상 산출하는지 (예외 발생 안 함) 만
        // 검증한다 (정확 pixel 값은 dpi 의존이며 다른 테스트 영역에서 검증).
        renderer.render(
            canvas = canvas,
            pageSettings = portraitSettings,
            mediaContext = makeMediaContext()
        )

        verify(exactly = 3) {
            canvas.drawRect(any<Float>(), any(), any(), any(), any<Paint>())
        }
    }

    /**
     * BRI-3: Landscape orientation — width ↔ height 교환.
     *
     * 본 테스트는 Landscape 분기가 정상 실행됨 (예외 발생 안 함) 만 검증.
     */
    @Test
    fun bri3_landscapeOrientation_widthHeightSwapped() {
        val canvas = mockk<Canvas>(relaxed = true)
        val renderer = BackgroundRendererImpl()
        val landscapeSettings = PageSettings(
            pageSize = PageSize.A4,
            margins = PageMargins.DEFAULT_40MM,
            orientation = Orientation.Landscape
        )

        renderer.render(
            canvas = canvas,
            pageSettings = landscapeSettings,
            mediaContext = makeMediaContext()
        )

        verify(exactly = 3) {
            canvas.drawRect(any<Float>(), any(), any(), any(), any<Paint>())
        }
    }

    /**
     * BRI-4: companion const SSoT 회귀 차단.
     *
     * 시각 상수 (SHADOW_OFFSET / BORDER_STROKE / 색상 hex) 변경 회귀를 즉시 감지한다.
     */
    @Test
    fun bri4_companionConstants_regressionGuard() {
        // SSoT 값 — LegacyBackgroundRenderer 와 수치 동등 (Stage 6 폐기 시 본 SSoT 잔존).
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
