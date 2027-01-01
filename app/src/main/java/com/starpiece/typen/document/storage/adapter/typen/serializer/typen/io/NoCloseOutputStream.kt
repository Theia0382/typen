package com.starpiece.typen.document.storage.adapter.typen.serializer.typen.io

import java.io.FilterOutputStream
import java.io.OutputStream

/**
 * Underlying [OutputStream]의 close()를 무력화하는 [FilterOutputStream] 래퍼.
 *
 * 사용 시나리오:
 * - [java.util.zip.ZipOutputStream] 사용 시 underlying stream의 close 전파 차단
 * - kotlinx.serialization 의 `encodeToStream` 등이 close 를 호출해도 underlying 보호
 * - 호출자가 stream 소유권을 유지해야 하는 라이브러리 함수에 안전하게 stream 을 넘길 때
 *
 * write/flush 는 underlying stream에 그대로 위임하며,
 * close() 만 no-op 으로 오버라이드하여 underlying stream 의 소유권을 보호합니다.
 *
 * 성능 고려:
 * [FilterOutputStream] 의 기본 `write(byte[], off, len)` 구현은 1-byte 씩
 * `write(int)` 를 호출하므로, ZIP 의 큰 byte 청크가 들어올 때 매우 비효율적입니다.
 * 따라서 명시적으로 한 번에 위임하도록 오버라이드합니다.
 *
 * Internal 가시성:
 * `.typen` 직렬화 안에서만 사용 (TypenDocumentSerializer 공통 헬퍼).
 *
 * @param delegate 위임할 underlying [OutputStream] (호출자가 close 책임)
 *
 * @see NoCloseInputStream 입력 버전 (동일 패턴)
 */
internal class NoCloseOutputStream(delegate: OutputStream) : FilterOutputStream(delegate) {

    /**
     * 바이트 청크 쓰기 — underlying stream 에 한 번에 위임.
     *
     * [FilterOutputStream] 기본 구현은 byte 별 `write(int)` 호출로 비효율적이므로
     * 명시적으로 위임하여 성능 손실을 방지합니다.
     */
    override fun write(b: ByteArray, off: Int, len: Int) {
        out.write(b, off, len)
    }

    /**
     * Underlying stream을 close하지 않음 (의도적 no-op).
     *
     * 단, 누락된 write 결과 반영을 위해 flush() 는 호출합니다.
     * Underlying stream 의 소유권은 호출자에게 있으므로,
     * 본 wrapper 는 close 호출을 무시합니다.
     */
    override fun close() {
        // intentionally no-op: underlying stream의 소유권은 호출자에게 있음
        // flush 는 명시적으로 호출 (write 결과 반영 보장)
        flush()
    }
}
