package com.starpiece.docunote.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * FontSizePresets 단위 테스트 (DOCUNOTE-39 Stage 3)
 *
 * FontSizePresets의 모든 기능을 검증합니다:
 * - 포인트 <-> Half-points 변환
 * - 프리셋 값 검증
 * - 유효성 검사
 * - 클램핑 동작
 */
class FontSizePresetsTest {

    // ===== toHalfPoints Tests =====

    @Test
    fun `toHalfPoints converts pt to half-points correctly`() {
        // 기본 변환 테스트
        assertThat(FontSizePresets.toHalfPoints(12f)).isEqualTo(24)
        assertThat(FontSizePresets.toHalfPoints(14f)).isEqualTo(28)
        assertThat(FontSizePresets.toHalfPoints(18f)).isEqualTo(36)
        assertThat(FontSizePresets.toHalfPoints(72f)).isEqualTo(144)
    }

    @Test
    fun `toHalfPoints handles decimal values`() {
        // 소수점 값 변환 (정수 변환 시 버림)
        assertThat(FontSizePresets.toHalfPoints(12.5f)).isEqualTo(25)
        assertThat(FontSizePresets.toHalfPoints(10.3f)).isEqualTo(20)
        assertThat(FontSizePresets.toHalfPoints(14.9f)).isEqualTo(29)
    }

    @Test
    fun `toHalfPoints handles edge cases`() {
        // 최소값 및 최대값
        assertThat(FontSizePresets.toHalfPoints(FontSizePresets.MIN)).isEqualTo(2)
        assertThat(FontSizePresets.toHalfPoints(FontSizePresets.MAX)).isEqualTo(192)
        // 0 처리
        assertThat(FontSizePresets.toHalfPoints(0f)).isEqualTo(0)
    }

    // ===== fromHalfPoints Tests =====

    @Test
    fun `fromHalfPoints converts half-points to pt correctly`() {
        // 기본 변환 테스트
        assertThat(FontSizePresets.fromHalfPoints(24)).isEqualTo(12f)
        assertThat(FontSizePresets.fromHalfPoints(28)).isEqualTo(14f)
        assertThat(FontSizePresets.fromHalfPoints(36)).isEqualTo(18f)
        assertThat(FontSizePresets.fromHalfPoints(144)).isEqualTo(72f)
    }

    @Test
    fun `fromHalfPoints handles odd values`() {
        // 홀수 half-points (소수점 결과)
        assertThat(FontSizePresets.fromHalfPoints(25)).isEqualTo(12.5f)
        assertThat(FontSizePresets.fromHalfPoints(21)).isEqualTo(10.5f)
        assertThat(FontSizePresets.fromHalfPoints(29)).isEqualTo(14.5f)
    }

    @Test
    fun `fromHalfPoints handles edge cases`() {
        // 0 처리
        assertThat(FontSizePresets.fromHalfPoints(0)).isEqualTo(0f)
        // MIN/MAX half-points
        assertThat(FontSizePresets.fromHalfPoints(2)).isEqualTo(1f) // MIN
        assertThat(FontSizePresets.fromHalfPoints(192)).isEqualTo(96f) // MAX
    }

    // ===== Roundtrip Conversion Tests =====

    @Test
    fun `roundtrip conversion preserves integer values`() {
        // 정수 포인트 값의 왕복 변환
        val originalValues = listOf(8f, 12f, 14f, 18f, 24f, 36f, 48f, 72f)
        for (original in originalValues) {
            val halfPoints = FontSizePresets.toHalfPoints(original)
            val restored = FontSizePresets.fromHalfPoints(halfPoints)
            assertThat(restored).isEqualTo(original)
        }
    }

    // ===== findNearest Tests =====

    @Test
    fun `findNearest returns exact match when available`() {
        // 정확히 프리셋 값인 경우
        assertThat(FontSizePresets.findNearest(12f)).isEqualTo(12f)
        assertThat(FontSizePresets.findNearest(14f)).isEqualTo(14f)
        assertThat(FontSizePresets.findNearest(72f)).isEqualTo(72f)
    }

    @Test
    fun `findNearest returns closest preset value`() {
        // 프리셋 사이 값
        assertThat(FontSizePresets.findNearest(13f)).isIn(listOf(12f, 14f))
        assertThat(FontSizePresets.findNearest(15f)).isIn(listOf(14f, 16f))
        assertThat(FontSizePresets.findNearest(25f)).isEqualTo(24f)
        assertThat(FontSizePresets.findNearest(50f)).isEqualTo(48f)
    }

    @Test
    fun `findNearest handles values outside preset range`() {
        // 프리셋 범위 밖 값
        assertThat(FontSizePresets.findNearest(1f)).isEqualTo(8f)
        assertThat(FontSizePresets.findNearest(5f)).isEqualTo(8f)
        assertThat(FontSizePresets.findNearest(100f)).isEqualTo(72f)
    }

    @Test
    fun `findNearest handles zero and negative values`() {
        // 0과 음수 값
        assertThat(FontSizePresets.findNearest(0f)).isEqualTo(8f)
        assertThat(FontSizePresets.findNearest(-5f)).isEqualTo(8f)
    }

    // ===== isValid Tests =====

    @Test
    fun `isValid returns true for valid range`() {
        // 유효 범위 내 값
        assertThat(FontSizePresets.isValid(12f)).isTrue()
        assertThat(FontSizePresets.isValid(36f)).isTrue()
        assertThat(FontSizePresets.isValid(FontSizePresets.MIN)).isTrue()
        assertThat(FontSizePresets.isValid(FontSizePresets.MAX)).isTrue()
    }

    @Test
    fun `isValid returns true for boundary values`() {
        // 경계값
        assertThat(FontSizePresets.isValid(1f)).isTrue() // MIN
        assertThat(FontSizePresets.isValid(96f)).isTrue() // MAX
    }

    @Test
    fun `isValid returns false for out of range`() {
        // 유효 범위 외 값
        assertThat(FontSizePresets.isValid(0f)).isFalse()
        assertThat(FontSizePresets.isValid(0.5f)).isFalse()
        assertThat(FontSizePresets.isValid(97f)).isFalse()
        assertThat(FontSizePresets.isValid(100f)).isFalse()
        assertThat(FontSizePresets.isValid(-1f)).isFalse()
    }

    // ===== clamp Tests =====

    @Test
    fun `clamp returns same value when in valid range`() {
        // 유효 범위 내 값은 그대로 반환
        assertThat(FontSizePresets.clamp(12f)).isEqualTo(12f)
        assertThat(FontSizePresets.clamp(50f)).isEqualTo(50f)
        assertThat(FontSizePresets.clamp(FontSizePresets.MIN)).isEqualTo(FontSizePresets.MIN)
        assertThat(FontSizePresets.clamp(FontSizePresets.MAX)).isEqualTo(FontSizePresets.MAX)
    }

    @Test
    fun `clamp constrains value to MIN when below range`() {
        // 최소값 미만은 MIN으로
        assertThat(FontSizePresets.clamp(0f)).isEqualTo(FontSizePresets.MIN)
        assertThat(FontSizePresets.clamp(-5f)).isEqualTo(FontSizePresets.MIN)
        assertThat(FontSizePresets.clamp(0.5f)).isEqualTo(FontSizePresets.MIN)
    }

    @Test
    fun `clamp constrains value to MAX when above range`() {
        // 최대값 초과는 MAX로
        assertThat(FontSizePresets.clamp(97f)).isEqualTo(FontSizePresets.MAX)
        assertThat(FontSizePresets.clamp(100f)).isEqualTo(FontSizePresets.MAX)
        assertThat(FontSizePresets.clamp(1000f)).isEqualTo(FontSizePresets.MAX)
    }

    // ===== values List Tests =====

    @Test
    fun `values contains expected preset sizes`() {
        // 15개 표준 프리셋
        assertThat(FontSizePresets.values).hasSize(15)

        // 예상 값 포함 확인
        assertThat(FontSizePresets.values).contains(8f)
        assertThat(FontSizePresets.values).contains(12f)
        assertThat(FontSizePresets.values).contains(14f)
        assertThat(FontSizePresets.values).contains(18f)
        assertThat(FontSizePresets.values).contains(24f)
        assertThat(FontSizePresets.values).contains(36f)
        assertThat(FontSizePresets.values).contains(48f)
        assertThat(FontSizePresets.values).contains(72f)
    }

    @Test
    fun `values is sorted in ascending order`() {
        // 오름차순 정렬 확인
        val sorted = FontSizePresets.values.sorted()
        assertThat(FontSizePresets.values).isEqualTo(sorted)
    }

    @Test
    fun `values first and last elements`() {
        // 첫 번째와 마지막 요소
        assertThat(FontSizePresets.values.first()).isEqualTo(8f)
        assertThat(FontSizePresets.values.last()).isEqualTo(72f)
    }

    // ===== DEFAULT Tests =====

    @Test
    fun `DEFAULT is 12f`() {
        assertThat(FontSizePresets.DEFAULT).isEqualTo(12f)
    }

    @Test
    fun `DEFAULT is in values list`() {
        assertThat(FontSizePresets.values).contains(FontSizePresets.DEFAULT)
    }

    @Test
    fun `DEFAULT is valid`() {
        assertThat(FontSizePresets.isValid(FontSizePresets.DEFAULT)).isTrue()
    }

    // ===== Constants Tests =====

    @Test
    fun `MIN is 1f`() {
        assertThat(FontSizePresets.MIN).isEqualTo(1f)
    }

    @Test
    fun `MAX is 96f`() {
        assertThat(FontSizePresets.MAX).isEqualTo(96f)
    }

    @Test
    fun `MIN is less than MAX`() {
        assertThat(FontSizePresets.MIN).isLessThan(FontSizePresets.MAX)
    }

    @Test
    fun `all preset values are within MIN and MAX range`() {
        for (value in FontSizePresets.values) {
            assertThat(FontSizePresets.isValid(value)).isTrue()
        }
    }
}
