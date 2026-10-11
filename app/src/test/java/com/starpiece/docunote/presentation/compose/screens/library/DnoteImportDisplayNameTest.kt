package com.starpiece.docunote.presentation.compose.screens.library

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Import 표시명([dnoteImportDisplayName]) 단위 테스트 — Library 가져오기와 외부 열기가 쓰는 정책을 고정한다: 문서 선택기
 * 표시 이름에서 끝의 `.dnote` 를 대소문자를 가려 떼고, 비면 `null`.
 *
 * | ID | 표시 이름 | 기대 |
 * |---|---|---|
 * | T-I1 | `보고서.dnote` | `보고서` |
 * | T-I2 | `보고서` | `보고서` |
 * | T-I3 | `.dnote` | `null` |
 * | T-I4 | `보고서.DNOTE` | `보고서.DNOTE` |
 * | T-I5 | 표시 이름 없음(`null` — 조회 실패 포함, 조회 쪽 폴백은 `SafDocuments.queryDisplayName`) | `null` |
 */
class DnoteImportDisplayNameTest {

    @Test
    fun TI1_dnoteSuffixIsRemoved() {
        assertThat(dnoteImportDisplayName("보고서.dnote")).isEqualTo("보고서")
    }

    @Test
    fun TI2_nameWithoutSuffixIsKept() {
        assertThat(dnoteImportDisplayName("보고서")).isEqualTo("보고서")
    }

    @Test
    fun TI3_suffixOnlyBecomesNull() {
        assertThat(dnoteImportDisplayName(".dnote")).isNull()
    }

    @Test
    fun TI4_suffixComparisonIsCaseSensitive() {
        assertThat(dnoteImportDisplayName("보고서.DNOTE")).isEqualTo("보고서.DNOTE")
    }

    @Test
    fun TI5_missingDisplayNameIsNull() {
        assertThat(dnoteImportDisplayName(null)).isNull()
    }
}
