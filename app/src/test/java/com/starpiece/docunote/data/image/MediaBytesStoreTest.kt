package com.starpiece.docunote.data.image

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.image.ImageByteSink
import org.junit.Test

/**
 * [MediaBytesStore] 의 등록 철회 — [ImageByteSink.discardBytes] 구현 단위 테스트.
 *
 * 철회는 포트 타입([ImageByteSink])으로 부르고, 결과는 같은 인스턴스의 조회
 * ([MediaBytesStore.resolveBytes])로 잰다 — 이미지 삽입 흐름이 포트로 철회하고 렌더·저장이 조회로
 * 읽는 실제 결선과 같은 모양이다.
 *
 * 검증 항목:
 * 1. 철회한 key 는 더 조회되지 않는다
 * 2. 다른 key 의 등록은 그대로다(대조)
 * 3. 등록된 적 없는 key 를 철회해도 예외 없이 아무것도 바뀌지 않는다
 */
class MediaBytesStoreTest : BaseTest() {

    private val pngKey = "media/img-a.png"
    private val jpegKey = "media/img-b.jpg"
    private val pngBytes = byteArrayOf(1, 2, 3)
    private val jpegBytes = byteArrayOf(4, 5)

    @Test
    fun `discardBytes - 철회한 key 는 더 조회되지 않는다`() {
        val store = MediaBytesStore()
        val sink: ImageByteSink = store
        sink.storeBytes(pngKey, pngBytes)

        sink.discardBytes(pngKey)

        assertThat(store.resolveBytes(pngKey)).isNull()
        assertThat(store.size()).isEqualTo(0)
    }

    @Test
    fun `discardBytes - 다른 key 의 등록은 그대로다`() {
        val store = MediaBytesStore()
        val sink: ImageByteSink = store
        sink.storeBytes(pngKey, pngBytes)
        sink.storeBytes(jpegKey, jpegBytes)

        sink.discardBytes(pngKey)

        assertThat(store.resolveBytes(jpegKey)).isEqualTo(byteArrayOf(4, 5))
        assertThat(store.keys()).containsExactly(jpegKey)
    }

    @Test
    fun `discardBytes - 등록된 적 없는 key 는 예외 없이 무시한다`() {
        val store = MediaBytesStore()
        val sink: ImageByteSink = store
        sink.storeBytes(pngKey, pngBytes)

        sink.discardBytes("media/img-never.png")

        assertThat(store.resolveBytes(pngKey)).isEqualTo(byteArrayOf(1, 2, 3))
        assertThat(store.size()).isEqualTo(1)
    }
}
