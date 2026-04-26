package com.starpiece.docunote.data.serializer.dnote

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.exception.CorruptedContainerException
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * [DnoteDocumentSerializer] 자원 관리 + 예외 전파 테스트 (Planning §5.5, M1~M4).
 *
 * 테스트 ID 매핑 (Planning §5.5):
 * - M1: serialize 가 OutputStream 을 close 하지 않음 (NoCloseOutputStream 효과)
 * - M2: deserialize 가 InputStream 을 close 하지 않음 (NoCloseInputStream 효과)
 * - M3: serialize 도중 IOException 전파 (output.write 가 IOException throw 시 그대로 전파)
 * - M4: deserialize 도중 ZIP 손상 → CorruptedContainerException wrap
 *
 * M1 은 `DnoteDocumentSerializerSerializeTest` 에도 부분적으로 존재하지만
 * 본 클래스에서는 자원 관리 관점에서 별도로 검증합니다 (관심사 응집).
 *
 * @see DnoteDocumentSerializer
 * @see com.starpiece.docunote.data.serializer.dnote.io.NoCloseOutputStream
 * @see com.starpiece.docunote.data.serializer.dnote.io.NoCloseInputStream
 */
class DnoteDocumentSerializerResourceTest {

    private val serializer = DnoteDocumentSerializer()

    // ============================================================
    // 헬퍼
    // ============================================================

    private fun buildSampleDocument(): Document {
        val document = Document()
        val section = Section()
        val paragraph = Paragraph()
        paragraph.addElement(Run(text = "resource test"))
        section.addParagraph(paragraph)
        document.addSection(section)
        return document
    }

    private fun serializeToBytes(document: Document): ByteArray {
        val baos = ByteArrayOutputStream()
        serializer.serialize(document, baos)
        return baos.toByteArray()
    }

    /**
     * close 호출 횟수를 기록하는 OutputStream wrapper.
     * 실제 데이터 쓰기는 [delegate] 로 위임합니다.
     */
    private class CloseTrackingOutputStream(
        private val delegate: OutputStream
    ) : OutputStream() {
        var closeCount: Int = 0
            private set

        override fun write(b: Int) {
            delegate.write(b)
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            delegate.write(b, off, len)
        }

        override fun flush() {
            delegate.flush()
        }

        override fun close() {
            closeCount++
            // 실제 close 는 호출자(테스트) 가 수행하므로 여기서는 위임하지 않음.
        }
    }

    /**
     * close 호출 횟수를 기록하는 InputStream wrapper.
     */
    private class CloseTrackingInputStream(
        delegate: InputStream
    ) : FilterInputStream(delegate) {
        var closeCount: Int = 0
            private set

        override fun close() {
            closeCount++
            // 실제 close 는 호출자가 수행하므로 underlying 으로 위임하지 않음.
        }
    }

    // ============================================================
    // M1: serialize 가 OutputStream 을 close 하지 않음
    // ============================================================

    @Test
    fun `M1 - serialize 는 호출자의 OutputStream close 를 호출하지 않음`() {
        // Given
        val document = buildSampleDocument()
        val baos = ByteArrayOutputStream()
        val tracker = CloseTrackingOutputStream(baos)

        // When
        serializer.serialize(document, tracker)

        // Then
        assertThat(tracker.closeCount).isEqualTo(0)

        // 호출자가 close 후 추가 write 가능해야 함 (소유권 보존 검증)
        tracker.write("AFTER".toByteArray(Charsets.UTF_8))
        // baos 에는 ZIP byte + "AFTER" 가 누적됨 — close 가 호출되지 않았으므로 추가 write 가능
        assertThat(baos.size()).isGreaterThan("AFTER".length)
    }

    // ============================================================
    // M2: deserialize 가 InputStream 을 close 하지 않음
    // ============================================================

    @Test
    fun `M2 - deserialize 는 호출자의 InputStream close 를 호출하지 않음`() {
        // Given
        val zipBytes = serializeToBytes(buildSampleDocument())
        val source = ByteArrayInputStream(zipBytes)
        val tracker = CloseTrackingInputStream(source)

        // When
        val restored = serializer.deserialize(tracker)

        // Then: 정상 복원 + close 호출 0 회
        assertThat(restored.sections).hasSize(1)
        assertThat(tracker.closeCount).isEqualTo(0)
    }

    // ============================================================
    // M3: serialize 도중 IOException 전파
    // ============================================================

    @Test
    fun `M3 - serialize propagates IOException from output stream`() {
        // Given: write 호출 시 즉시 IOException 을 발생시키는 OutputStream
        val failingOutput = object : OutputStream() {
            override fun write(b: Int) {
                throw IOException("simulated downstream failure (write int)")
            }

            override fun write(b: ByteArray, off: Int, len: Int) {
                throw IOException("simulated downstream failure (write bulk)")
            }
        }

        // When
        val ex = runCatching { serializer.serialize(buildSampleDocument(), failingOutput) }
            .exceptionOrNull()

        // Then: IOException 이 그대로 전파 (DnoteDocumentSerializer 가 catch 하지 않음).
        // ZipOutputStream 등이 IOException 의 하위 클래스 (예: ZipException) 로 wrap 할 수 있으나
        // 모두 IOException 의 하위이므로 instanceOf 검증으로 충분.
        assertThat(ex).isInstanceOf(IOException::class.java)
    }

    // ============================================================
    // M4: deserialize 도중 ZIP 손상 → CorruptedContainerException wrap
    //     (NoCloseInputStream + ZipException 전파 차단 검증)
    // ============================================================

    @Test
    fun `M4 - deserialize 중 ZIP 손상이 발생하면 CorruptedContainerException 으로 wrap 되며 underlying stream 은 close 되지 않음`() {
        // Given: 정상 .dnote 의 첫 4 byte (PK\\x03\\x04) 는 그대로 두고, 그 뒤를 망가뜨림.
        // → readAllEntries 의 4 byte 사전 검사는 통과 → ZipInputStream 가 ZipException 발생
        val original = serializeToBytes(buildSampleDocument())
        val corrupted = original.copyOf().apply {
            // 처음 4 byte (PK signature) 는 보존, 그 다음 영역을 모두 0xFF 로 변조
            for (i in 4 until size) this[i] = 0xFF.toByte()
        }
        val source = ByteArrayInputStream(corrupted)
        val tracker = CloseTrackingInputStream(source)

        // When
        val ex = runCatching { serializer.deserialize(tracker) }.exceptionOrNull()

        // Then: ZipException → CorruptedContainerException 으로 wrap 됨
        assertThat(ex).isInstanceOf(CorruptedContainerException::class.java)
        // underlying input 의 close 는 여전히 호출되지 않음 (NoCloseInputStream 효과)
        assertThat(tracker.closeCount).isEqualTo(0)
    }
}
