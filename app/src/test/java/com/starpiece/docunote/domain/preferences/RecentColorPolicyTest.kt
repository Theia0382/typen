package com.starpiece.docunote.domain.preferences

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * [RecentColorPolicy] 단위 테스트. Android·코루틴 의존 없는 순수 Kotlin 정책을 독립 리터럴로
 * 검증한다 — 산식을 테스트 안에서 재유도하지 않고, 기대값을 손으로 계산해 적는다.
 */
class RecentColorPolicyTest {

    private val colorA = 0x1A5E9C
    private val colorB = 0x2A9D8F
    private val colorC = 0x264653

    @Test
    fun record_emptyList_prependsNormalizedRgb() {
        val result = RecentColorPolicy.record(emptyList(), colorA)

        assertThat(result).isEqualTo(listOf(colorA))
    }

    @Test
    fun record_existingSingleColor_prependsNewColorAheadOfExisting() {
        val result = RecentColorPolicy.record(listOf(colorA), colorB)

        assertThat(result).isEqualTo(listOf(colorB, colorA))
    }

    @Test
    fun record_reselectingExistingColor_movesItToFrontWithoutDuplication() {
        val result = RecentColorPolicy.record(listOf(colorA, colorB, colorC), colorB)

        assertThat(result).isEqualTo(listOf(colorB, colorA, colorC))
    }

    @Test
    fun record_atCapacity_dropsOldestToKeepCapacityEntries() {
        val full = listOf(1, 2, 3, 4, 5, 6)

        val result = RecentColorPolicy.record(full, 7)

        assertThat(result).isEqualTo(listOf(7, 1, 2, 3, 4, 5))
    }

    @Test
    fun record_rgbCarriesAlphaChannel_normalizesToRgbBeforeStoring() {
        val rgbWithAlpha = 0xFF1A5E9C.toInt()

        val result = RecentColorPolicy.record(emptyList(), rgbWithAlpha)

        assertThat(result).isEqualTo(listOf(colorA))
    }

    @Test
    fun record_currentHoldsAlphaVariantOfSameRgb_collapsesToSingleFrontEntry() {
        val current = listOf(0xFF1A5E9C.toInt(), colorB)

        val result = RecentColorPolicy.record(current, colorA)

        assertThat(result).isEqualTo(listOf(colorA, colorB))
    }

    @Test
    fun normalize_mixedAlphaAndDuplicatesOverCapacity_keepsFirstOccurrenceUpToCapacity() {
        val stored = listOf(0xFF1A5E9C.toInt(), colorA, colorB, 1, 2, 3, 4, 5)

        val result = RecentColorPolicy.normalize(stored)

        assertThat(result).isEqualTo(listOf(colorA, colorB, 1, 2, 3, 4))
    }

    @Test
    fun capacity_isSix() {
        assertThat(RecentColorPolicy.CAPACITY).isEqualTo(6)
    }
}
