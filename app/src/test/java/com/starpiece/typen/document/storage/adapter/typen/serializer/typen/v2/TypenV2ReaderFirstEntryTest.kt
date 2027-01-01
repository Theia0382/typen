package com.starpiece.typen.document.storage.adapter.typen.serializer.typen.v2

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.domain.testing.TestImageLodEncoder
import com.starpiece.typen.document.CorruptedContainerException
import com.starpiece.typen.document.InvalidTypenFormatException
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.TypenDocumentSerializer
import com.starpiece.typen.document.storage.adapter.typen.testing.FormatDetectorTestFixtures
import com.starpiece.typen.platform.logging.api.NoOpLogger
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import com.starpiece.typen.document.model.StrokeLodFactory
import com.starpiece.typen.document.model.DocumentValidator
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.ContainerCodecs
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.DefaultFormatDetector
import com.starpiece.typen.document.storage.adapter.typen.testing.FormatDetectorTestFixtures.CountingInputStream

/**
 * 2.x 순차 reader 의 첫 항목 처리 — 이름을 내용보다 먼저 보고, mimetype 내용은 판정에 필요한 만큼만 읽어 크거나 이름이 틀린
 * 첫 항목을 끝까지 읽기 전에 거부한다.
 */
class TypenV2ReaderFirstEntryTest {

    private val reader = TypenV2Reader(TypenDocumentSerializer.createDefaultJson(), TestImageLodEncoder, NoOpLogger, StrokeLodFactory.create(), DocumentValidator.create(), ContainerCodecs(), DefaultFormatDetector())

    @Test
    fun `첫 항목이 1 MiB 큰 항목이면 내용을 읽기 전에 MISSING_MIMETYPE_ENTRY`() {
        val input = CountingInputStream(ByteArrayInputStream(FormatDetectorTestFixtures.createLargeFirstEntryBytes(1_048_576)))

        val exception = assertThrows(InvalidTypenFormatException::class.java) { reader.read(input, validate = true) }

        assertThat(exception.reason).isEqualTo(InvalidTypenFormatException.Reason.MISSING_MIMETYPE_ENTRY)
        assertThat(input.count).isLessThan(65_536L)
    }

    @Test
    fun `mimetype 내용 뒤에 1 MiB 꼬리가 붙으면 끝까지 읽기 전에 MIMETYPE_CONTENT_MISMATCH`() {
        val input = CountingInputStream(ByteArrayInputStream(FormatDetectorTestFixtures.createOversizedMimetypeBytes(1_048_576)))

        val exception = assertThrows(InvalidTypenFormatException::class.java) { reader.read(input, validate = true) }

        assertThat(exception.reason).isEqualTo(InvalidTypenFormatException.Reason.MIMETYPE_CONTENT_MISMATCH)
        assertThat(input.count).isLessThan(65_536L)
    }

    @Test
    fun `대조 - 정상 mimetype 첫 항목은 첫 항목 판정을 통과해 다음 항목으로 넘어간다`() {
        // mimetype 하나만 있는 ZIP — 첫 항목 판정을 통과하면 manifest 누락으로 손상 판정에 이른다
        val input = ByteArrayInputStream(FormatDetectorTestFixtures.createValidTypenBytes())

        val exception = assertThrows(Exception::class.java) { reader.read(input, validate = true) }

        assertThat(exception).isInstanceOf(CorruptedContainerException::class.java)
    }
}
