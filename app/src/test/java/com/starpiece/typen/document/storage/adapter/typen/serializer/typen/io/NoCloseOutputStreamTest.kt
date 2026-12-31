package com.starpiece.typen.document.storage.adapter.typen.serializer.typen.io

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.FilterOutputStream
import java.io.OutputStream

/**
 * [NoCloseOutputStream] 단위 테스트.
 *
 * 검증 항목:
 * - close() 호출이 underlying stream 에 전파되지 않음
 * - close() 호출 시 flush 는 수행됨 (write 누락 방지)
 * - write(int) 가 underlying stream 에 정상 위임
 * - write(byte[], off, len) 가 한 번에 위임 (성능 최적화)
 * - flush 가 underlying stream 에 정상 위임
 *
 * @see NoCloseOutputStream
 * @see NoCloseInputStreamTest 입력 버전 대칭 패턴
 */
class NoCloseOutputStreamTest {

    /**
     * close / flush 호출 횟수 및 write 위임 호출 횟수를 추적하는 OutputStream wrapper.
     *
     * write(byte[], off, len) 가 한 번에 위임되는지 검증하기 위해
     * write(int) 호출 횟수와 write(byte[], off, len) 호출 횟수를 따로 집계합니다.
     */
    private class TrackingOutputStream(
        private val delegate: OutputStream
    ) : FilterOutputStream(delegate) {
        var closeCallCount: Int = 0
            private set
        var flushCallCount: Int = 0
            private set
        var writeIntCallCount: Int = 0
            private set
        var writeBulkCallCount: Int = 0
            private set

        override fun close() {
            closeCallCount++
            super.close()
        }

        override fun flush() {
            flushCallCount++
            super.flush()
        }

        override fun write(b: Int) {
            writeIntCallCount++
            delegate.write(b)
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            writeBulkCallCount++
            delegate.write(b, off, len)
        }
    }

    @Test
    fun `close - underlying stream을 close하지 않음`() {
        // Given
        val tracking = TrackingOutputStream(ByteArrayOutputStream())
        val noClose = NoCloseOutputStream(tracking)

        // When
        noClose.close()

        // Then
        assertThat(tracking.closeCallCount).isEqualTo(0)
    }

    @Test
    fun `close - underlying stream을 flush함 (write 누락 방지)`() {
        // Given
        val tracking = TrackingOutputStream(ByteArrayOutputStream())
        val noClose = NoCloseOutputStream(tracking)

        // When
        noClose.close()

        // Then: close 후에도 flush 호출 (Output 누락 방지)
        assertThat(tracking.flushCallCount).isAtLeast(1)
    }

    @Test
    fun `write(int) - underlying stream에 위임`() {
        // Given
        val byteArray = ByteArrayOutputStream()
        val noClose = NoCloseOutputStream(byteArray)

        // When
        noClose.write('H'.code)
        noClose.write('i'.code)

        // Then
        assertThat(byteArray.toByteArray()).isEqualTo("Hi".toByteArray())
    }

    @Test
    fun `write(byte array) - underlying stream에 한 번에 위임 (성능 최적화)`() {
        // Given
        val tracking = TrackingOutputStream(ByteArrayOutputStream())
        val noClose = NoCloseOutputStream(tracking)
        val data = "Hello, World!".toByteArray()

        // When: 13 byte를 한 번에 write
        noClose.write(data, 0, data.size)

        // Then: bulk 한 번만 위임 (1-byte씩 13번 호출되면 안 됨)
        assertThat(tracking.writeBulkCallCount).isEqualTo(1)
        assertThat(tracking.writeIntCallCount).isEqualTo(0)
    }

    @Test
    fun `write(byte array) - 데이터가 정확히 underlying stream에 기록됨`() {
        // Given
        val byteArray = ByteArrayOutputStream()
        val noClose = NoCloseOutputStream(byteArray)
        val data = "Hello, World!".toByteArray()

        // When
        noClose.write(data)

        // Then
        assertThat(byteArray.toByteArray()).isEqualTo(data)
    }

    @Test
    fun `flush - underlying stream에 위임`() {
        // Given
        val tracking = TrackingOutputStream(ByteArrayOutputStream())
        val noClose = NoCloseOutputStream(tracking)

        // When
        noClose.flush()

        // Then
        assertThat(tracking.flushCallCount).isAtLeast(1)
    }

    @Test
    fun `close 후 underlying stream에 추가 write 가능 (소유권 보존)`() {
        // Given
        val byteArray = ByteArrayOutputStream()
        val noClose = NoCloseOutputStream(byteArray)
        noClose.write("First".toByteArray())

        // When: wrapper close
        noClose.close()

        // Then: underlying stream은 여전히 사용 가능
        byteArray.write("-After".toByteArray())
        assertThat(byteArray.toByteArray()).isEqualTo("First-After".toByteArray())
    }
}
