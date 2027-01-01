package com.starpiece.typen.document

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * [MarginPreset] 단위 테스트
 *
 * #    — R5 신규 단위 테스트
 *
 * 4면 필드 순서 통일 (`left, top, right, bottom`) 후 enum entry 의 위치 인자
 * 매핑 정합을 강제 검증합니다. 특히 [MarginPreset.WIDE] 는 좌우 (1,371,600 EMU)
 * 와 상하 (1,440,000 EMU) 가 비대칭이므로 위치 인자 순서 변경 시 사일런트
 * mismatch 위험이 높습니다 (R5 — High Severity).
 *
 * # Test Matrix
 *
 * | Test | 검증 항목 | 위험 |
 * |------|-----------|------|
 * | `wide_leftEMU` | `WIDE.leftEMU == 1_371_600` | R5 비대칭 정합 |
 * | `wide_topEMU` | `WIDE.topEMU == 1_440_000` | R5 비대칭 정합 |
 * | `wide_rightEMU` | `WIDE.rightEMU == 1_371_600` | R5 비대칭 정합 |
 * | `wide_bottomEMU` | `WIDE.bottomEMU == 1_440_000` | R5 비대칭 정합 |
 * | `normal_allFour` | `NORMAL` 4면 모두 `1_440_000` | 대칭 회귀 방지 |
 * | `narrow_allFour` | `NARROW` 4면 모두 `457_200` | 대칭 회귀 방지 |
 * | `custom_allZero` | `CUSTOM` 4면 모두 `0` | CUSTOM 정합 |
 * | `fromMargins_normal` | `fromMargins(left, top, right, bottom)` 매칭 정합 |  시그니처 |
 * | `fromMargins_wide` | `WIDE` 비대칭 값 fromMargins 정합 | R5 +  결합 |
 * | `fromMargins_unmatched_returnsCustom` | 매칭 없을 때 CUSTOM 반환 | fromMargins 폴백 |
 *
 * @see MarginPreset
 * @see <a href="https://starpiecenet.atlassian.net/browse/DOCUNOTE-162">DOCUNOTE-162 동의어 좌표 타입 통합</a>
 */
class MarginPresetTest {

    // ===== R5 — WIDE 비대칭 entry 위치 인자 정합 ( 핵심) =====

    @Test
    fun `WIDE leftEMU equals 1_371_600`() {
        assertThat(MarginPreset.WIDE.leftEMU.value).isEqualTo(1_371_600)
    }

    @Test
    fun `WIDE topEMU equals 1_440_000`() {
        assertThat(MarginPreset.WIDE.topEMU.value).isEqualTo(1_440_000)
    }

    @Test
    fun `WIDE rightEMU equals 1_371_600`() {
        assertThat(MarginPreset.WIDE.rightEMU.value).isEqualTo(1_371_600)
    }

    @Test
    fun `WIDE bottomEMU equals 1_440_000`() {
        assertThat(MarginPreset.WIDE.bottomEMU.value).isEqualTo(1_440_000)
    }

    // ===== 대칭 entry 회귀 방지 =====

    @Test
    fun `NORMAL has all four sides equal to 1_440_000`() {
        assertThat(MarginPreset.NORMAL.leftEMU.value).isEqualTo(1_440_000)
        assertThat(MarginPreset.NORMAL.topEMU.value).isEqualTo(1_440_000)
        assertThat(MarginPreset.NORMAL.rightEMU.value).isEqualTo(1_440_000)
        assertThat(MarginPreset.NORMAL.bottomEMU.value).isEqualTo(1_440_000)
    }

    @Test
    fun `NARROW has all four sides equal to 457_200`() {
        assertThat(MarginPreset.NARROW.leftEMU.value).isEqualTo(457_200)
        assertThat(MarginPreset.NARROW.topEMU.value).isEqualTo(457_200)
        assertThat(MarginPreset.NARROW.rightEMU.value).isEqualTo(457_200)
        assertThat(MarginPreset.NARROW.bottomEMU.value).isEqualTo(457_200)
    }

    @Test
    fun `CUSTOM has all four sides equal to zero`() {
        assertThat(MarginPreset.CUSTOM.leftEMU.value).isEqualTo(0)
        assertThat(MarginPreset.CUSTOM.topEMU.value).isEqualTo(0)
        assertThat(MarginPreset.CUSTOM.rightEMU.value).isEqualTo(0)
        assertThat(MarginPreset.CUSTOM.bottomEMU.value).isEqualTo(0)
    }

    // ===== fromMargins (left, top, right, bottom) 시그니처 정합 =====

    @Test
    fun `fromMargins matches NORMAL when all sides are 1_440_000`() {
        val preset = MarginPreset.fromMargins(
            left = Emu(1_440_000),
            top = Emu(1_440_000),
            right = Emu(1_440_000),
            bottom = Emu(1_440_000)
        )
        assertThat(preset).isEqualTo(MarginPreset.NORMAL)
    }

    @Test
    fun `fromMargins matches NARROW when all sides are 457_200`() {
        val preset = MarginPreset.fromMargins(
            left = Emu(457_200),
            top = Emu(457_200),
            right = Emu(457_200),
            bottom = Emu(457_200)
        )
        assertThat(preset).isEqualTo(MarginPreset.NARROW)
    }

    @Test
    fun `fromMargins matches WIDE when left and right are 1_371_600 and top and bottom are 1_440_000`() {
        val preset = MarginPreset.fromMargins(
            left = Emu(1_371_600),
            top = Emu(1_440_000),
            right = Emu(1_371_600),
            bottom = Emu(1_440_000)
        )
        assertThat(preset).isEqualTo(MarginPreset.WIDE)
    }

    @Test
    fun `fromMargins returns CUSTOM when values do not match any preset`() {
        val preset = MarginPreset.fromMargins(
            left = Emu(0),
            top = Emu(1),
            right = Emu(2),
            bottom = Emu(3)
        )
        assertThat(preset).isEqualTo(MarginPreset.CUSTOM)
    }

    /**
     * [Int.MAX_VALUE] 를 넘는 `left` 를 `Int` 로 좁히면 하위 32비트가 [MarginPreset.NORMAL]
     * 의 `1_440_000` 과 우연히 일치해 CUSTOM 이 아닌 NORMAL 로 오라벨된다 — `Long` 오버로드가
     * 좁히지 않고 직접 비교함을 이 leg 이 pin 한다.
     */
    @Test
    fun `fromMargins Long overload returns CUSTOM when left exceeds Int range without narrowing collision`() {
        val preset = MarginPreset.fromMargins(
            left = Emu(1_440_000L + 4_294_967_296L),
            top = Emu(1_440_000L),
            right = Emu(1_440_000L),
            bottom = Emu(1_440_000L)
        )
        assertThat(preset).isEqualTo(MarginPreset.CUSTOM)
    }

    // ===== R5 추가 회귀 — WIDE 비대칭 값 위치 뒤바뀜 검출 =====

    /**
     * 만약 위치 인자 순서 변경 시 사일런트 mismatch 가 발생했다면 (예: `left ↔ top` 뒤바뀜),
     * 좌우 (1,371,600) 와 상하 (1,440,000) 의 비대칭으로 인해 본 테스트가 fail 합니다.
     *
     * `WIDE` 의 좌우 (`leftEMU == rightEMU`) 와 상하 (`topEMU == bottomEMU`) 의 동일성을
     * 검증함으로써 (left ↔ top, right ↔ bottom 등) 단일 면 뒤바뀜은 자동 검출됩니다.
     */
    @Test
    fun `WIDE has left equal to right and top equal to bottom but left not equal to top`() {
        assertThat(MarginPreset.WIDE.leftEMU).isEqualTo(MarginPreset.WIDE.rightEMU)
        assertThat(MarginPreset.WIDE.topEMU).isEqualTo(MarginPreset.WIDE.bottomEMU)
        assertThat(MarginPreset.WIDE.leftEMU).isNotEqualTo(MarginPreset.WIDE.topEMU)
    }
}
