package com.starpiece.typen.document.storage.adapter.typen.serializer.typen.io

import java.io.FilterInputStream
import java.io.InputStream

/**
 * Underlying [InputStream]의 close()를 무력화하는 [FilterInputStream] 래퍼.
 *
 * 사용 시나리오:
 * - [java.util.zip.ZipInputStream] 사용 시 underlying stream의 close 전파 차단
 * - 호출자가 stream 소유권을 유지해야 하는 라이브러리 함수에서 안전하게 ZIP 파싱
 *
 * 모든 read 메서드는 underlying stream에 그대로 위임 (FilterInputStream 기본 동작).
 * close()만 no-op으로 오버라이드하여 underlying stream의 소유권을 보호합니다.
 *
 * Internal 가시성:
 * `.typen` 직렬화 안에서만 사용 (FormatDetector, TypenDocumentSerializer 공통 헬퍼).
 *
 * @param delegate 위임할 underlying [InputStream] (호출자가 close 책임)
 */
internal class NoCloseInputStream(delegate: InputStream) : FilterInputStream(delegate) {
    /**
     * Underlying stream을 close하지 않음 (의도적 no-op).
     *
     * Underlying stream의 소유권은 호출자에게 있으므로,
     * 본 wrapper는 close 호출을 무시합니다.
     */
    override fun close() {
        // intentionally no-op: underlying stream의 소유권은 호출자에게 있음
    }
}
