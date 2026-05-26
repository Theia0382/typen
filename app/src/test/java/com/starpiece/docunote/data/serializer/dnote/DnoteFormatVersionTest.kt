package com.starpiece.docunote.data.serializer.dnote

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.version.DnoteFormatVersion
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * [DnoteFormatVersion] 단위 테스트.
 *
 * Semver Major.Minor 파싱, 호환성 판정(Loose), 순서 비교(Comparable),
 * 직렬화 표현 (toString)을 검증합니다.
 *
 * 테스트 범위:
 * - parse(): 정상/실패 케이스 (단일 자리, 다자리, 0, Patch 거부, prefix 거부 등)
 * - parseOrNull(): null 반환 케이스
 * - isCompatibleWith(): Major 일치/불일치
 * - compareTo(): Major 우선, Minor 보조
 * - toString(): "Major.Minor" 형식
 *
 * @see DnoteFormatVersion
 */
class DnoteFormatVersionTest {

    @Test
    fun `parse should accept single digit version`() {
        // Given
        val input = "1.0"

        // When
        val result = DnoteFormatVersion.parse(input)

        // Then
        assertThat(result).isEqualTo(DnoteFormatVersion(1, 0))
    }

    @Test
    fun `parse should accept multi digit version`() {
        // Given
        val input = "10.42"

        // When
        val result = DnoteFormatVersion.parse(input)

        // Then
        assertThat(result).isEqualTo(DnoteFormatVersion(10, 42))
    }

    @Test
    fun `parse should accept zero version`() {
        // Given
        val input = "0.0"

        // When
        val result = DnoteFormatVersion.parse(input)

        // Then
        assertThat(result).isEqualTo(DnoteFormatVersion(0, 0))
    }

    @Test
    fun `parse should reject patch version`() {
        // Given
        val input = "1.0.0"

        // When + Then
        assertThrows(IllegalArgumentException::class.java) {
            DnoteFormatVersion.parse(input)
        }
    }

    @Test
    fun `parse should reject negative major`() {
        // Given
        val input = "-1.0"

        // When + Then
        assertThrows(IllegalArgumentException::class.java) {
            DnoteFormatVersion.parse(input)
        }
    }

    @Test
    fun `parse should reject prefix v`() {
        // Given
        val input = "v1.0"

        // When + Then
        assertThrows(IllegalArgumentException::class.java) {
            DnoteFormatVersion.parse(input)
        }
    }

    @Test
    fun `parse should reject empty string`() {
        // Given
        val input = ""

        // When + Then
        assertThrows(IllegalArgumentException::class.java) {
            DnoteFormatVersion.parse(input)
        }
    }

    @Test
    fun `parse should reject leading zero`() {
        // Given
        val input = "01.0"

        // When + Then
        assertThrows(IllegalArgumentException::class.java) {
            DnoteFormatVersion.parse(input)
        }
    }

    @Test
    fun `parseOrNull should return version on success`() {
        // Given
        val input = "1.0"

        // When
        val result = DnoteFormatVersion.parseOrNull(input)

        // Then
        assertThat(result).isEqualTo(DnoteFormatVersion(1, 0))
    }

    @Test
    fun `parseOrNull should return null on failure`() {
        // Given
        val input = "abc"

        // When
        val result = DnoteFormatVersion.parseOrNull(input)

        // Then
        assertThat(result).isNull()
    }

    @Test
    fun `isCompatibleWith should return true for same major`() {
        // Given
        val reader = DnoteFormatVersion(1, 0)
        val file = DnoteFormatVersion(1, 5)

        // When
        val compatible = reader.isCompatibleWith(file)

        // Then
        assertThat(compatible).isTrue()
    }

    @Test
    fun `isCompatibleWith should return false for different major`() {
        // Given
        val reader = DnoteFormatVersion(1, 0)
        val file = DnoteFormatVersion(2, 0)

        // When
        val compatible = reader.isCompatibleWith(file)

        // Then
        assertThat(compatible).isFalse()
    }

    @Test
    fun `compareTo should prioritize major over minor`() {
        // Given
        val v2_0 = DnoteFormatVersion(2, 0)
        val v1_99 = DnoteFormatVersion(1, 99)

        // When
        val result = v2_0.compareTo(v1_99)

        // Then
        assertThat(result).isGreaterThan(0)
        assertThat(v2_0 > v1_99).isTrue()
    }

    @Test
    fun `compareTo should compare minor when major equal`() {
        // Given
        val v1_5 = DnoteFormatVersion(1, 5)
        val v1_3 = DnoteFormatVersion(1, 3)
        val v1_3_dup = DnoteFormatVersion(1, 3)

        // When
        val gt = v1_5.compareTo(v1_3)
        val eq = v1_3.compareTo(v1_3_dup)

        // Then
        assertThat(gt).isGreaterThan(0)
        assertThat(eq).isEqualTo(0)
    }

    @Test
    fun `toString should produce Major dot Minor format`() {
        // Given
        val v = DnoteFormatVersion(1, 0)

        // When
        val str = v.toString()

        // Then
        assertThat(str).isEqualTo("1.0")
    }

    /**
     * CURRENT 버전 검증.
     *
     * Lineage (DnoteFormatVersion.kt 의 @JvmField CURRENT KDoc 참조):
     * - 1.0 (초기) → 1.1 (DOCUNOTE-134 displayName) → 2.0 / 2.1 / 2.3 / 2.4
     *   (Page-First v2 + char-level FlowRange + RectEMU/PointEMU Long 격상).
     *
     * 현재 SSoT 는 [DnoteFormatVersion.CURRENT] = 2.4 (DOCUNOTE-163 RectEMU/PointEMU
     * wire format Int → Long 표기 정합 + ParagraphFormat indent spec 표기 정렬).
     * Loose 호환성 (Major 일치) 정책 — Major 2 안 minor 변동 모두 호환.
     */
    @Test
    fun `CURRENT should be 2 dot 4 (DOCUNOTE-163 RectEMU PointEMU Long 격상)`() {
        // When
        val current = DnoteFormatVersion.CURRENT

        // Then
        assertThat(current).isEqualTo(DnoteFormatVersion(2, 4))
        assertThat(current.toString()).isEqualTo("2.4")
    }

    /**
     * Major 2 안 minor 호환성 — CURRENT (2.4) ↔ 2.0 / 2.1 / 2.3 Loose 호환.
     *
     * Major 1 (1.0 / 1.1) 은 v2 reader 호환 영역 외 (Major 불일치 — isCompatibleWith=false).
     */
    @Test
    fun `CURRENT 2_4 should be compatible with file versions 2_0 to 2_3 (Loose Major 2)`() {
        // Given
        val current = DnoteFormatVersion.CURRENT  // 2.4
        val fileV20 = DnoteFormatVersion(2, 0)
        val fileV21 = DnoteFormatVersion(2, 1)
        val fileV23 = DnoteFormatVersion(2, 3)

        // When + Then
        assertThat(current.isCompatibleWith(fileV20)).isTrue()
        assertThat(fileV20.isCompatibleWith(current)).isTrue()
        assertThat(current.isCompatibleWith(fileV21)).isTrue()
        // v2.3 ↔ v2.4 양방향 forward / backward compat (DOCUNOTE-163 Phase 5 Stage 15)
        assertThat(current.isCompatibleWith(fileV23)).isTrue()
        assertThat(fileV23.isCompatibleWith(current)).isTrue()
    }
}
