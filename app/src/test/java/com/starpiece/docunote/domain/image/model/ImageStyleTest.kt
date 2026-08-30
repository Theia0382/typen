package com.starpiece.docunote.domain.image.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.shape.model.LineCap
import com.starpiece.docunote.domain.shape.model.LineDash
import com.starpiece.docunote.domain.shape.model.LineJoin
import com.starpiece.docunote.domain.shape.model.LineStyle
import org.junit.Test

/**
 * [ImageStyle] / [ImageCrop] 단위 테스트.
 *
 * 테스트 범위:
 * - ImageStyle: 기본값(DEFAULT = border null + crop null), with* 메서드 4종
 *   (테두리 없음 상태 자동 활성 포함), 불변성
 * - ImageCrop: 기본값(전체 이미지 = (0, 0, 1, 1)), 커스텀 값
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class ImageStyleTest : BaseTest() {

    // ========================================================================
    // ImageStyle 기본값
    // ========================================================================

    @Test
    fun `DEFAULT style has no border and no crop`() {
        val style = ImageStyle.DEFAULT

        assertThat(style.border).isNull()
        assertThat(style.crop).isNull()
    }

    @Test
    fun `default constructor equals DEFAULT`() {
        assertThat(ImageStyle()).isEqualTo(ImageStyle.DEFAULT)
    }

    // ========================================================================
    // withBorder — 설정/해제
    // ========================================================================

    @Test
    fun `withBorder sets border line style`() {
        val border = LineStyle(color = 0xFFFF0000.toInt(), width = 3.0f)

        val style = ImageStyle.DEFAULT.withBorder(border)

        assertThat(style.border).isEqualTo(border)
        assertThat(style.crop).isNull()
    }

    @Test
    fun `withBorder null clears border`() {
        val bordered = ImageStyle(border = LineStyle())

        val style = bordered.withBorder(null)

        assertThat(style.border).isNull()
    }

    // ========================================================================
    // withBorderColor / withBorderWidth / withBorderDash — 기존 border 변경
    // ========================================================================

    @Test
    fun `withBorderColor changes color only on existing border`() {
        val bordered = ImageStyle(
            border = LineStyle(
                color = 0xFF000000.toInt(),
                width = 5.0f,
                dashPattern = LineDash.DASH
            )
        )

        val style = bordered.withBorderColor(0xFF00FF00.toInt())

        assertThat(style.border?.color).isEqualTo(0xFF00FF00.toInt())
        assertThat(style.border?.width).isEqualTo(5.0f)
        assertThat(style.border?.dashPattern).isEqualTo(LineDash.DASH)
    }

    @Test
    fun `withBorderWidth changes width only on existing border`() {
        val bordered = ImageStyle(
            border = LineStyle(color = 0xFF0000FF.toInt(), width = 2.0f)
        )

        val style = bordered.withBorderWidth(7.5f)

        assertThat(style.border?.width).isEqualTo(7.5f)
        assertThat(style.border?.color).isEqualTo(0xFF0000FF.toInt())
    }

    @Test
    fun `withBorderDash changes dash pattern only on existing border`() {
        val bordered = ImageStyle(
            border = LineStyle(color = 0xFF0000FF.toInt(), width = 4.0f)
        )

        val style = bordered.withBorderDash(LineDash.DOT)

        assertThat(style.border?.dashPattern).isEqualTo(LineDash.DOT)
        assertThat(style.border?.color).isEqualTo(0xFF0000FF.toInt())
        assertThat(style.border?.width).isEqualTo(4.0f)
    }

    // ========================================================================
    // 테두리 없음 상태 자동 활성 (총함수 — 호출 순서 종속성 제거)
    // ========================================================================

    @Test
    fun `withBorderColor on no border activates default LineStyle with color`() {
        val style = ImageStyle.DEFAULT.withBorderColor(0xFFFF0000.toInt())

        assertThat(style.border).isEqualTo(
            LineStyle(
                color = 0xFFFF0000.toInt(),
                width = 2.0f,
                dashPattern = LineDash.SOLID,
                capStyle = LineCap.ROUND,
                joinStyle = LineJoin.ROUND
            )
        )
    }

    @Test
    fun `withBorderWidth on no border activates default LineStyle with width`() {
        val style = ImageStyle.DEFAULT.withBorderWidth(6.0f)

        assertThat(style.border).isEqualTo(
            LineStyle(
                color = 0xFF000000.toInt(),
                width = 6.0f,
                dashPattern = LineDash.SOLID,
                capStyle = LineCap.ROUND,
                joinStyle = LineJoin.ROUND
            )
        )
    }

    @Test
    fun `withBorderDash on no border activates default LineStyle with pattern`() {
        val style = ImageStyle.DEFAULT.withBorderDash(LineDash.DASH)

        assertThat(style.border).isEqualTo(
            LineStyle(
                color = 0xFF000000.toInt(),
                width = 2.0f,
                dashPattern = LineDash.DASH,
                capStyle = LineCap.ROUND,
                joinStyle = LineJoin.ROUND
            )
        )
    }

    // ========================================================================
    // withCrop — 설정/해제 + border 보존
    // ========================================================================

    @Test
    fun `withCrop sets crop region`() {
        val crop = ImageCrop(left = 0.1f, top = 0.2f, right = 0.9f, bottom = 0.8f)

        val style = ImageStyle.DEFAULT.withCrop(crop)

        assertThat(style.crop).isEqualTo(crop)
        assertThat(style.border).isNull()
    }

    @Test
    fun `withCrop null clears crop`() {
        val cropped = ImageStyle(crop = ImageCrop(left = 0.1f, top = 0.1f, right = 0.9f, bottom = 0.9f))

        val style = cropped.withCrop(null)

        assertThat(style.crop).isNull()
    }

    @Test
    fun `withCrop preserves existing border`() {
        val border = LineStyle(color = 0xFF00FF00.toInt(), width = 3.0f, dashPattern = LineDash.DASH)
        val bordered = ImageStyle(border = border)

        val style = bordered.withCrop(ImageCrop(left = 0.2f, top = 0.2f, right = 0.8f, bottom = 0.8f))

        assertThat(style.border).isEqualTo(border)
        assertThat(style.crop).isEqualTo(ImageCrop(left = 0.2f, top = 0.2f, right = 0.8f, bottom = 0.8f))
    }

    @Test
    fun `withCrop does not mutate original`() {
        val original = ImageStyle.DEFAULT

        original.withCrop(ImageCrop(left = 0.1f, top = 0.1f, right = 0.9f, bottom = 0.9f))

        assertThat(original.crop).isNull()
        assertThat(original).isEqualTo(ImageStyle.DEFAULT)
    }

    // ========================================================================
    // 불변성
    // ========================================================================

    @Test
    fun `with methods do not mutate original`() {
        val original = ImageStyle.DEFAULT

        original.withBorder(LineStyle())
        original.withBorderColor(0xFFFF0000.toInt())
        original.withBorderWidth(9.0f)
        original.withBorderDash(LineDash.DOT)

        assertThat(original.border).isNull()
        assertThat(original.crop).isNull()
        assertThat(original).isEqualTo(ImageStyle.DEFAULT)
    }

    @Test
    fun `with methods preserve crop`() {
        val crop = ImageCrop(left = 0.1f, top = 0.2f, right = 0.9f, bottom = 0.8f)
        val cropped = ImageStyle(crop = crop)

        val style = cropped.withBorderColor(0xFFFF0000.toInt())

        assertThat(style.crop).isEqualTo(crop)
    }

    // ========================================================================
    // ImageCrop
    // ========================================================================

    @Test
    fun `ImageCrop default is full image`() {
        val crop = ImageCrop()

        assertThat(crop.left).isEqualTo(0f)
        assertThat(crop.top).isEqualTo(0f)
        assertThat(crop.right).isEqualTo(1f)
        assertThat(crop.bottom).isEqualTo(1f)
    }

    @Test
    fun `ImageCrop custom normalized fractions`() {
        val crop = ImageCrop(left = 0.25f, top = 0.1f, right = 0.75f, bottom = 0.9f)

        assertThat(crop.left).isEqualTo(0.25f)
        assertThat(crop.top).isEqualTo(0.1f)
        assertThat(crop.right).isEqualTo(0.75f)
        assertThat(crop.bottom).isEqualTo(0.9f)
    }
}
