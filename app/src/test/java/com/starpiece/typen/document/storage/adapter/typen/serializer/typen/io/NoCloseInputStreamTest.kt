package com.starpiece.typen.document.storage.adapter.typen.serializer.typen.io

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream

/**
 * [NoCloseInputStream] 단위 테스트.
 *
 * 검증 항목:
 * - close() 호출이 underlying stream에 전파되지 않음
 * - read 메서드가 underlying stream에 정상 위임
 * - mark/reset 위임 동작
 *
 * @see NoCloseInputStream
 */
class NoCloseInputStreamTest {

    /**
     * close 호출 횟수를 추적하는 InputStream wrapper.
     */
    private class TrackingInputStream(delegate: InputStream) : java.io.FilterInputStream(delegate) {
        var closeCallCount: Int = 0
            private set

        override fun close() {
            closeCallCount++
            super.close()
        }
    }

    @Test
    fun `close - underlying stream을 close하지 않음`() {
        // Given
        val data = "Hello".toByteArray()
        val tracking = TrackingInputStream(ByteArrayInputStream(data))
        val noClose = NoCloseInputStream(tracking)

        // When
        noClose.close()

        // Then
        assertThat(tracking.closeCallCount).isEqualTo(0)
    }

    @Test
    fun `read - underlying stream에 위임`() {
        // Given
        val data = "Hello".toByteArray()
        val noClose = NoCloseInputStream(ByteArrayInputStream(data))

        // When
        val result = noClose.readBytes()

        // Then
        assertThat(result).isEqualTo(data)
    }

    @Test
    fun `mark and reset - underlying stream에 위임`() {
        // Given
        val data = "ABCDE".toByteArray()
        val noClose = NoCloseInputStream(ByteArrayInputStream(data))

        // When: mark 지원 여부 확인
        assertThat(noClose.markSupported()).isTrue()

        // When: 일부 read → mark → read → reset → read
        val first = noClose.read()  // 'A'
        noClose.mark(10)
        val second = noClose.read() // 'B'
        val third = noClose.read()  // 'C'
        noClose.reset()
        val afterReset = noClose.read() // 'B' (reset 후 다시 'B')

        // Then
        assertThat(first.toChar()).isEqualTo('A')
        assertThat(second.toChar()).isEqualTo('B')
        assertThat(third.toChar()).isEqualTo('C')
        assertThat(afterReset.toChar()).isEqualTo('B')
    }
}
