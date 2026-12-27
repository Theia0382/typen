package com.starpiece.typen.presentation.util

import android.content.ContentResolver
import android.database.MatrixCursor
import android.net.Uri
import android.provider.OpenableColumns
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.testing.BaseTest
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException

/**
 * SAF 문서 도우미([queryDisplayName] · [openExportOutputStream]) 단위 테스트.
 *
 * 제공자는 MockK 로 만든 [ContentResolver] 가 돌려주는 [MatrixCursor] 로 흉내 낸다 — 판정 대상은 도우미가
 * 조회 결과를 어떻게 읽고 흡수하는가이며, 실제 제공자의 응답 형식은 플랫폼 소관이다.
 *
 * | ID | 준비 | 기대 |
 * |---|---|---|
 * | T-Q1 | 표시 이름 행 `새 문서 (1).typen` | 확장자를 포함한 그대로 |
 * | T-Q2 | 표시 이름이 빈 문자열 · 공백뿐 · null | `null` |
 * | T-Q3 | query 가 `SecurityException` | `null`(전파 없음) |
 * | T-Q4 | cursor 없음 · 행 없음 · 표시 이름 컬럼 없음 | `null` |
 *
 * 출력 열기는 실제 잘라 내기가 제공자(플랫폼) 성질이라 **어떤 모드로 여는가**를 오라클로 삼는다.
 *
 * | ID | 준비 | 기대 |
 * |---|---|---|
 * | T-O1 | `"wt"` 로 열림 | 그 스트림, `"wt"` 1 회 · `"w"` 0 회 · 모드 없는 오버로드 0 회 |
 * | T-O2 | `"wt"` → `FileNotFoundException` · `IllegalArgumentException` · `UnsupportedOperationException`, SIZE 0 | `"w"` 로 다시 연 스트림 |
 * | T-O3 | `"wt"` → `IllegalArgumentException`, SIZE 25 | 원래 예외, `"w"` 0 회 |
 * | T-O4 | `"wt"` → `FileNotFoundException`, SIZE 모름(cursor null · 컬럼 없음 · 값 null) | 원래 예외, `"w"` 0 회 |
 * | T-O5 | `"wt"` → `SecurityException` | 그대로 전파, SIZE 조회 0 회 |
 * | T-O6 | `"wt"` → null | null, 폴백 없음 |
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class SafDocumentsTest : BaseTest() {

    private val uri: Uri = Uri.parse("content://test.provider/document/1")
    private val resolver: ContentResolver = mockk()

    private fun displayNameCursor(value: String?): MatrixCursor =
        MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME)).apply { addRow(arrayOf<Any?>(value)) }

    private fun givenQueryReturns(cursor: MatrixCursor?) {
        every { resolver.query(uri, any(), null, null, null) } returns cursor
    }

    @Test
    fun TQ1_returnsRawDisplayNameIncludingExtension() {
        givenQueryReturns(displayNameCursor("새 문서 (1).typen"))

        assertThat(queryDisplayName(resolver, uri)).isEqualTo("새 문서 (1).typen")
    }

    @Test
    fun TQ2_blankOrNullDisplayNameIsNull() {
        for (value in listOf("", "   ", null)) {
            givenQueryReturns(displayNameCursor(value))

            assertThat(queryDisplayName(resolver, uri)).isNull()
        }
    }

    @Test
    fun TQ3_queryExceptionIsAbsorbedAsNull() {
        every { resolver.query(uri, any(), null, null, null) } throws SecurityException("denied")

        assertThat(queryDisplayName(resolver, uri)).isNull()
    }

    @Test
    fun TQ4_missingCursorRowOrColumnIsNull() {
        givenQueryReturns(null)
        assertThat(queryDisplayName(resolver, uri)).isNull()

        givenQueryReturns(MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME)))
        assertThat(queryDisplayName(resolver, uri)).isNull()

        givenQueryReturns(MatrixCursor(arrayOf(OpenableColumns.SIZE)).apply { addRow(arrayOf<Any?>(25L)) })
        assertThat(queryDisplayName(resolver, uri)).isNull()
    }

    private fun givenWtThrows(error: Exception) {
        every { resolver.openOutputStream(uri, "wt") } throws error
    }

    private fun givenSizeCursor(cursor: MatrixCursor?) {
        every { resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null) } returns cursor
    }

    private fun sizeCursor(value: Long?): MatrixCursor =
        MatrixCursor(arrayOf(OpenableColumns.SIZE)).apply { addRow(arrayOf<Any?>(value)) }

    @Test
    fun TO1_opensWithWriteTruncateMode() {
        val stream = ByteArrayOutputStream()
        every { resolver.openOutputStream(uri, "wt") } returns stream

        assertThat(openExportOutputStream(resolver, uri)).isSameInstanceAs(stream)
        verify(exactly = 1) { resolver.openOutputStream(uri, "wt") }
        verify(exactly = 0) { resolver.openOutputStream(uri, "w") }
        verify(exactly = 0) { resolver.openOutputStream(uri) }
    }

    @Test
    fun TO2_rejectedModeOnEmptyTargetFallsBackToWrite() {
        val rejections = listOf(
            FileNotFoundException("unsupported mode wt"),
            IllegalArgumentException("unsupported mode wt"),
            UnsupportedOperationException("unsupported mode wt"),
        )
        for (rejected in rejections) {
            val fallback = ByteArrayOutputStream()
            givenWtThrows(rejected)
            givenSizeCursor(sizeCursor(0L))
            every { resolver.openOutputStream(uri, "w") } returns fallback

            assertThat(openExportOutputStream(resolver, uri)).isSameInstanceAs(fallback)
        }
    }

    @Test
    fun TO3_rejectedModeOnNonEmptyTargetRethrows() {
        val rejected = IllegalArgumentException("unsupported mode wt")
        givenWtThrows(rejected)
        givenSizeCursor(sizeCursor(25L))

        val thrown = assertThrows(IllegalArgumentException::class.java) { openExportOutputStream(resolver, uri) }
        assertThat(thrown).isSameInstanceAs(rejected)
        verify(exactly = 0) { resolver.openOutputStream(uri, "w") }
    }

    @Test
    fun TO4_rejectedModeWithUnknownSizeRethrows() {
        val unknownSizes = listOf(
            null,
            MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME)).apply { addRow(arrayOf<Any?>("x.typen")) },
            sizeCursor(null),
        )
        for (cursor in unknownSizes) {
            val rejected = FileNotFoundException("unsupported mode wt")
            givenWtThrows(rejected)
            givenSizeCursor(cursor)

            val thrown = assertThrows(FileNotFoundException::class.java) { openExportOutputStream(resolver, uri) }
            assertThat(thrown).isSameInstanceAs(rejected)
        }
        verify(exactly = 0) { resolver.openOutputStream(uri, "w") }
    }

    @Test
    fun TO5_otherExceptionsPropagateWithoutSizeQuery() {
        givenWtThrows(SecurityException("no permission"))

        assertThrows(SecurityException::class.java) { openExportOutputStream(resolver, uri) }
        verify(exactly = 0) { resolver.query(uri, any(), any(), any(), any()) }
        verify(exactly = 0) { resolver.openOutputStream(uri, "w") }
    }

    @Test
    fun TO6_nullStreamIsReturnedWithoutFallback() {
        every { resolver.openOutputStream(uri, "wt") } returns null

        assertThat(openExportOutputStream(resolver, uri)).isNull()
        verify(exactly = 0) { resolver.openOutputStream(uri, "w") }
    }
}
