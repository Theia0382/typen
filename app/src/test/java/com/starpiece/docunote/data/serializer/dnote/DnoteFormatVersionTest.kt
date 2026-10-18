package com.starpiece.docunote.data.serializer.dnote

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.version.DnoteFormatVersion
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * [DnoteFormatVersion] 단위 테스트.
 *
 * Semver Major.Minor 파싱, 순서 비교(Comparable),
 * 직렬화 표현 (toString)을 검증합니다.
 *
 * 테스트 범위:
 * - parse(): 정상/실패 케이스 (단일 자리, 다자리, 0, Patch 거부, prefix 거부 등)
 * - parseOrNull(): null 반환 케이스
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
 * Lineage (DnoteFormatVersion.kt 의 CURRENT KDoc 참조): 1.0 → 1.1 → 2.0 ~ 2.7 (Page-First) → 3.0 (페이지 단위 컨테이너 — 획 본문 ·
 * LOD 를 페이지별 이진 항목으로, 이미지 LOD 를 별도 항목으로) → 4.0 (`ImageCrop` 평행사변형 — 기존 필드 뜻이 바뀌어 major,
 * 컨테이너는 3.0 과 같음) → 4.1 (Run 의 선택 키 `formula` — 인라인 수식 조각, 기본값 있는 필드 추가라 minor). 앱은 Major 로
 * reader 를 고른다 — 2 는 전체 읽기, 3 · 4 는 지연 읽기.
 */
 @Test
 fun `CURRENT should be 4 dot 1 (Run 수식 조각 선택 키)`() {
 val current = DnoteFormatVersion.CURRENT

 assertThat(current).isEqualTo(DnoteFormatVersion(4, 1))
 assertThat(current.toString()).isEqualTo("4.1")
 }
}
