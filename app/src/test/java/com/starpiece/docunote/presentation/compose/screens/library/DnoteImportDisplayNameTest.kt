package com.starpiece.docunote.presentation.compose.screens.library

import android.content.ContentResolver
import android.database.MatrixCursor
import android.net.Uri
import android.provider.OpenableColumns
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import io.mockk.every
import io.mockk.mockk
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Import 표시명([dnoteImportDisplayName]) 단위 테스트 — Library 화면 Import 와 외부 열기가 쓰는 정책을
 * 고정한다: 문서 선택기 표시 이름에서 끝의 `.dnote` 를 대소문자를 가려 떼고, 비면 `null`.
 *
 * | ID | 표시 이름 | 기대 |
 * |---|---|---|
 * | T-I1 | `보고서.dnote` | `보고서` |
 * | T-I2 | `보고서` | `보고서` |
 * | T-I3 | `.dnote` | `null` |
 * | T-I4 | `보고서.DNOTE` | `보고서.DNOTE` |
 * | T-I5 | 조회 실패(`SecurityException`) | `null` |
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class DnoteImportDisplayNameTest : BaseTest() {

    private val uri: Uri = Uri.parse("content://test.provider/document/1")
    private val resolver: ContentResolver = mockk()

    private fun givenDisplayName(value: String) {
        every { resolver.query(uri, any(), null, null, null) } returns
            MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME)).apply { addRow(arrayOf<Any?>(value)) }
    }

    @Test
    fun TI1_dnoteSuffixIsRemoved() {
        givenDisplayName("보고서.dnote")

        assertThat(dnoteImportDisplayName(resolver, uri)).isEqualTo("보고서")
    }

    @Test
    fun TI2_nameWithoutSuffixIsKept() {
        givenDisplayName("보고서")

        assertThat(dnoteImportDisplayName(resolver, uri)).isEqualTo("보고서")
    }

    @Test
    fun TI3_suffixOnlyBecomesNull() {
        givenDisplayName(".dnote")

        assertThat(dnoteImportDisplayName(resolver, uri)).isNull()
    }

    @Test
    fun TI4_suffixComparisonIsCaseSensitive() {
        givenDisplayName("보고서.DNOTE")

        assertThat(dnoteImportDisplayName(resolver, uri)).isEqualTo("보고서.DNOTE")
    }

    @Test
    fun TI5_queryFailureIsNull() {
        every { resolver.query(uri, any(), null, null, null) } throws SecurityException("denied")

        assertThat(dnoteImportDisplayName(resolver, uri)).isNull()
    }
}
