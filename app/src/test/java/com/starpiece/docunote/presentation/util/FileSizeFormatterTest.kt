package com.starpiece.docunote.presentation.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * [formatFileSize] 단위 테스트 (DOCUNOTE-137 Stage 2, Planning §6.2.1).
 *
 * # 시나리오
 *
 * | ID | 입력 (bytes) | 기대 출력 |
 * |---|---|---|
 * | FSF-1 | null | "" |
 * | FSF-2 | 0 | "0 B" |
 * | FSF-3 | 1023 | "1023 B" |
 * | FSF-4 | 1024 | "1.0 KB" |
 * | FSF-5 | 1536 | "1.5 KB" |
 * | FSF-6 | 1024 * 1024 | "1.00 MB" |
 * | FSF-7 | 1024^3 | "1.00 GB" |
 * | FSF-8 | ~5.49 GB | "5.49 GB" 근사 |
 *
 * # 환경
 *
 * 순수 JVM 단위 테스트 (Robolectric 불필요). 출력은 `Locale.US` 로 고정되어 환경 의존성 없음.
 *
 * @see formatFileSize
 */
class FileSizeFormatterTest {

    @Test
    fun FSF1_nullReturnsEmptyString() {
        assertThat(formatFileSize(null)).isEqualTo("")
    }

    @Test
    fun FSF2_zeroReturnsZeroB() {
        assertThat(formatFileSize(0L)).isEqualTo("0 B")
    }

    @Test
    fun FSF3_belowKbReturnsBytes() {
        assertThat(formatFileSize(1023L)).isEqualTo("1023 B")
    }

    @Test
    fun FSF4_oneKbReturnsKbWithOneDecimal() {
        assertThat(formatFileSize(1024L)).isEqualTo("1.0 KB")
    }

    @Test
    fun FSF5_oneAndHalfKbReturnsKbWithOneDecimal() {
        assertThat(formatFileSize(1536L)).isEqualTo("1.5 KB")
    }

    @Test
    fun FSF6_oneMbReturnsMbWithTwoDecimals() {
        assertThat(formatFileSize(1024L * 1024L)).isEqualTo("1.00 MB")
    }

    @Test
    fun FSF7_oneGbReturnsGbWithTwoDecimals() {
        assertThat(formatFileSize(1024L * 1024L * 1024L)).isEqualTo("1.00 GB")
    }

    @Test
    fun FSF8_aboutFiveAndHalfGbReturnsApproximateGb() {
        // 5 GB + 500 MB = 5.488... GB
        val bytes = (1024L * 1024L * 1024L * 5L) + (1024L * 1024L * 500L)
        assertThat(formatFileSize(bytes)).isEqualTo("5.49 GB")
    }
}
