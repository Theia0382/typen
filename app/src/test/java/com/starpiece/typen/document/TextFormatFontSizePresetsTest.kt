package com.starpiece.typen.document

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.TextFormat
import org.junit.Test

/**
 * 글자 크기 프리셋(TextFormat 의 companion) 단위 테스트
 *
 * 글자 크기 프리셋의 모든 기능을 검증합니다:
 * - 포인트 <-> Half-points 변환
 * - 프리셋 값 검증
 * - 유효성 검사
 * - 클램핑 동작
 */
class TextFormatFontSizePresetsTest {

    // ===== toHalfPoints Tests =====

    @Test
    fun `toHalfPoints converts pt to half-points correctly`() {
        // 기본 변환 테스트
        assertThat(TextFormat.fontSizeToHalfPoints(Pt(12f))).isEqualTo(24)
        assertThat(TextFormat.fontSizeToHalfPoints(Pt(14f))).isEqualTo(28)
        assertThat(TextFormat.fontSizeToHalfPoints(Pt(18f))).isEqualTo(36)
        assertThat(TextFormat.fontSizeToHalfPoints(Pt(72f))).isEqualTo(144)
    }

    @Test
    fun `toHalfPoints handles decimal values`() {
        // 소수점 값 변환 (정수 변환 시 버림)
        assertThat(TextFormat.fontSizeToHalfPoints(Pt(12.5f))).isEqualTo(25)
        assertThat(TextFormat.fontSizeToHalfPoints(Pt(10.3f))).isEqualTo(20)
        assertThat(TextFormat.fontSizeToHalfPoints(Pt(14.9f))).isEqualTo(29)
    }

    @Test
    fun `toHalfPoints handles edge cases`() {
        // 최소값 및 최대값
        assertThat(TextFormat.fontSizeToHalfPoints(TextFormat.MIN_FONT_SIZE)).isEqualTo(2)
        assertThat(TextFormat.fontSizeToHalfPoints(TextFormat.MAX_FONT_SIZE)).isEqualTo(192)
        // 0 처리
        assertThat(TextFormat.fontSizeToHalfPoints(Pt(0f))).isEqualTo(0)
    }

    // ===== fromHalfPoints Tests =====

    @Test
    fun `fromHalfPoints converts half-points to pt correctly`() {
        // 기본 변환 테스트
        assertThat(TextFormat.fontSizeFromHalfPoints(24).value).isEqualTo(12f)
        assertThat(TextFormat.fontSizeFromHalfPoints(28).value).isEqualTo(14f)
        assertThat(TextFormat.fontSizeFromHalfPoints(36).value).isEqualTo(18f)
        assertThat(TextFormat.fontSizeFromHalfPoints(144).value).isEqualTo(72f)
    }

    @Test
    fun `fromHalfPoints handles odd values`() {
        // 홀수 half-points (소수점 결과)
        assertThat(TextFormat.fontSizeFromHalfPoints(25).value).isEqualTo(12.5f)
        assertThat(TextFormat.fontSizeFromHalfPoints(21).value).isEqualTo(10.5f)
        assertThat(TextFormat.fontSizeFromHalfPoints(29).value).isEqualTo(14.5f)
    }

    @Test
    fun `fromHalfPoints handles edge cases`() {
        // 0 처리
        assertThat(TextFormat.fontSizeFromHalfPoints(0).value).isEqualTo(0f)
        // MIN/MAX half-points
        assertThat(TextFormat.fontSizeFromHalfPoints(2).value).isEqualTo(1f) // MIN
        assertThat(TextFormat.fontSizeFromHalfPoints(192).value).isEqualTo(96f) // MAX
    }

    // ===== Roundtrip Conversion Tests =====

    @Test
    fun `roundtrip conversion preserves integer values`() {
        // 정수 포인트 값의 왕복 변환
        val originalValues = listOf(8f, 12f, 14f, 18f, 24f, 36f, 48f, 72f)
        for (original in originalValues) {
            val halfPoints = TextFormat.fontSizeToHalfPoints(Pt(original))
            val restored = TextFormat.fontSizeFromHalfPoints(halfPoints)
            assertThat(restored.value).isEqualTo(original)
        }
    }

    // ===== findNearest Tests =====

    @Test
    fun `findNearest returns exact match when available`() {
        // 정확히 프리셋 값인 경우
        assertThat(TextFormat.findNearestFontSize(Pt(12f)).value).isEqualTo(12f)
        assertThat(TextFormat.findNearestFontSize(Pt(14f)).value).isEqualTo(14f)
        assertThat(TextFormat.findNearestFontSize(Pt(72f)).value).isEqualTo(72f)
    }

    @Test
    fun `findNearest returns closest preset value`() {
        // 프리셋 사이 값
        assertThat(TextFormat.findNearestFontSize(Pt(13f)).value).isIn(listOf(12f, 14f))
        assertThat(TextFormat.findNearestFontSize(Pt(15f)).value).isIn(listOf(14f, 16f))
        assertThat(TextFormat.findNearestFontSize(Pt(25f)).value).isEqualTo(24f)
        assertThat(TextFormat.findNearestFontSize(Pt(50f)).value).isEqualTo(48f)
    }

    @Test
    fun `findNearest handles values outside preset range`() {
        // 프리셋 범위 밖 값
        assertThat(TextFormat.findNearestFontSize(Pt(1f)).value).isEqualTo(8f)
        assertThat(TextFormat.findNearestFontSize(Pt(5f)).value).isEqualTo(8f)
        assertThat(TextFormat.findNearestFontSize(Pt(100f)).value).isEqualTo(72f)
    }

    @Test
    fun `findNearest handles zero and negative values`() {
        // 0과 음수 값
        assertThat(TextFormat.findNearestFontSize(Pt(0f)).value).isEqualTo(8f)
        assertThat(TextFormat.findNearestFontSize(Pt(-5f)).value).isEqualTo(8f)
    }

    // ===== isValid Tests =====

    @Test
    fun `isValid returns true for valid range`() {
        // 유효 범위 내 값
        assertThat(TextFormat.isValidFontSize(Pt(12f))).isTrue()
        assertThat(TextFormat.isValidFontSize(Pt(36f))).isTrue()
        assertThat(TextFormat.isValidFontSize(TextFormat.MIN_FONT_SIZE)).isTrue()
        assertThat(TextFormat.isValidFontSize(TextFormat.MAX_FONT_SIZE)).isTrue()
    }

    @Test
    fun `isValid returns true for boundary values`() {
        // 경계값
        assertThat(TextFormat.isValidFontSize(Pt(1f))).isTrue() // MIN
        assertThat(TextFormat.isValidFontSize(Pt(96f))).isTrue() // MAX
    }

    @Test
    fun `isValid returns false for out of range`() {
        // 유효 범위 외 값
        assertThat(TextFormat.isValidFontSize(Pt(0f))).isFalse()
        assertThat(TextFormat.isValidFontSize(Pt(0.5f))).isFalse()
        assertThat(TextFormat.isValidFontSize(Pt(97f))).isFalse()
        assertThat(TextFormat.isValidFontSize(Pt(100f))).isFalse()
        assertThat(TextFormat.isValidFontSize(Pt(-1f))).isFalse()
    }

    // ===== clamp Tests =====

    @Test
    fun `clamp returns same value when in valid range`() {
        // 유효 범위 내 값은 그대로 반환
        assertThat(TextFormat.clampFontSize(Pt(12f)).value).isEqualTo(12f)
        assertThat(TextFormat.clampFontSize(Pt(50f)).value).isEqualTo(50f)
        assertThat(TextFormat.clampFontSize(TextFormat.MIN_FONT_SIZE)).isEqualTo(TextFormat.MIN_FONT_SIZE)
        assertThat(TextFormat.clampFontSize(TextFormat.MAX_FONT_SIZE)).isEqualTo(TextFormat.MAX_FONT_SIZE)
    }

    @Test
    fun `clamp constrains value to MIN when below range`() {
        // 최소값 미만은 MIN으로
        assertThat(TextFormat.clampFontSize(Pt(0f))).isEqualTo(TextFormat.MIN_FONT_SIZE)
        assertThat(TextFormat.clampFontSize(Pt(-5f))).isEqualTo(TextFormat.MIN_FONT_SIZE)
        assertThat(TextFormat.clampFontSize(Pt(0.5f))).isEqualTo(TextFormat.MIN_FONT_SIZE)
    }

    @Test
    fun `clamp constrains value to MAX when above range`() {
        // 최대값 초과는 MAX로
        assertThat(TextFormat.clampFontSize(Pt(97f))).isEqualTo(TextFormat.MAX_FONT_SIZE)
        assertThat(TextFormat.clampFontSize(Pt(100f))).isEqualTo(TextFormat.MAX_FONT_SIZE)
        assertThat(TextFormat.clampFontSize(Pt(1000f))).isEqualTo(TextFormat.MAX_FONT_SIZE)
    }

    // ===== values List Tests =====

    /** 표준 프리셋 전체의 포인트 수 — [TextFormat.fontSizePreset] 을 0 ~ [TextFormat.fontSizePresetCount] − 1 로 읽는다. */
    private val presets: List<Float> = List(TextFormat.fontSizePresetCount) { TextFormat.fontSizePreset(it).value }

    @Test
    fun `values contains expected preset sizes`() {
        // 15개 표준 프리셋
        assertThat(presets).hasSize(15)

        // 예상 값 포함 확인
        assertThat(presets).contains(8f)
        assertThat(presets).contains(12f)
        assertThat(presets).contains(14f)
        assertThat(presets).contains(18f)
        assertThat(presets).contains(24f)
        assertThat(presets).contains(36f)
        assertThat(presets).contains(48f)
        assertThat(presets).contains(72f)
    }

    @Test
    fun `values is sorted in ascending order`() {
        // 오름차순 정렬 확인
        val sorted = presets.sorted()
        assertThat(presets).isEqualTo(sorted)
    }

    @Test
    fun `values first and last elements`() {
        // 첫 번째와 마지막 요소
        assertThat(presets.first()).isEqualTo(8f)
        assertThat(presets.last()).isEqualTo(72f)
    }

    // ===== DEFAULT Tests =====

    @Test
    fun `DEFAULT is 12f`() {
        assertThat(TextFormat.DEFAULT_FONT_SIZE.value).isEqualTo(12f)
    }

    @Test
    fun `DEFAULT is in values list`() {
        assertThat(presets).contains(TextFormat.DEFAULT_FONT_SIZE.value)
    }

    @Test
    fun `DEFAULT is valid`() {
        assertThat(TextFormat.isValidFontSize(TextFormat.DEFAULT_FONT_SIZE)).isTrue()
    }

    // ===== Constants Tests =====

    @Test
    fun `MIN is 1f`() {
        assertThat(TextFormat.MIN_FONT_SIZE.value).isEqualTo(1f)
    }

    @Test
    fun `MAX is 96f`() {
        assertThat(TextFormat.MAX_FONT_SIZE.value).isEqualTo(96f)
    }

    @Test
    fun `MIN is less than MAX`() {
        assertThat(TextFormat.MIN_FONT_SIZE.value).isLessThan(TextFormat.MAX_FONT_SIZE.value)
    }

    @Test
    fun `all preset values are within MIN and MAX range`() {
        for (value in presets) {
            assertThat(TextFormat.isValidFontSize(Pt(value))).isTrue()
        }
    }
}
