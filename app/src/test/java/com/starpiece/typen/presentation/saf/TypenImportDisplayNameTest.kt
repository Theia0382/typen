package com.starpiece.typen.presentation.saf

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Import 표시명([typenImportDisplayName]) 단위 테스트 — Library 가져오기와 외부 열기가 쓰는 정책을 고정한다: 문서 선택기
 * 표시 이름에서 끝의 `.typen` 을 대소문자를 가려 떼고, 비면 `null`.
 *
 * | ID | 표시 이름 | 기대 |
 * |---|---|---|
 * | T-I1 | `보고서.typen` | `보고서` |
 * | T-I2 | `보고서` | `보고서` |
 * | T-I3 | `.typen` | `null` |
 * | T-I4 | `보고서.TYPEN` | `보고서.TYPEN` |
 * | T-I5 | 표시 이름 없음(`null` — 조회 실패 포함, 조회 쪽 폴백은 `SafDocuments.queryDisplayName`) | `null` |
 */
class TypenImportDisplayNameTest {

    @Test
    fun TI1_typenSuffixIsRemoved() {
        assertThat(typenImportDisplayName("보고서.typen")).isEqualTo("보고서")
    }

    @Test
    fun TI2_nameWithoutSuffixIsKept() {
        assertThat(typenImportDisplayName("보고서")).isEqualTo("보고서")
    }

    @Test
    fun TI3_suffixOnlyBecomesNull() {
        assertThat(typenImportDisplayName(".typen")).isNull()
    }

    @Test
    fun TI4_suffixComparisonIsCaseSensitive() {
        assertThat(typenImportDisplayName("보고서.TYPEN")).isEqualTo("보고서.TYPEN")
    }

    @Test
    fun TI5_missingDisplayNameIsNull() {
        assertThat(typenImportDisplayName(null)).isNull()
    }
}
