package com.starpiece.typen.document.model.domain.body

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.ImageLod
import com.starpiece.typen.document.MediaBytes
import com.starpiece.typen.document.StrokeBody
import org.junit.Assert.assertThrows
import org.junit.Test

/** 본문 · 이미지 LOD 값의 상수와 생성 조건. */
class BodyValuesTest {

    @Test
    fun imageLodMaxDimensionLiteral() {
        assertThat(ImageLod.MAX_DIMENSION).isEqualTo(512)
    }

    @Test
    fun encodedImageLod_requiresAPositiveSize() {
        val bytes = MediaBytes(byteArrayOf(1))

        assertThat(ImageLod.Encoded(bytes, 1, 1).widthPx).isEqualTo(1)
        assertThrows(IllegalArgumentException::class.java) { ImageLod.Encoded(bytes, 0, 1) }
        assertThrows(IllegalArgumentException::class.java) { ImageLod.Encoded(bytes, 1, 0) }
    }

    @Test
    fun emptyStrokeBody_givesAnEmptyLod() {
        // 점 없는 획을 실은 파일도 열린다 — 원본 · LOD 모두 점 0 개.
        assertThat(ArrayStrokeLod.of(StrokeBody(emptyList())).size).isEqualTo(0)
    }
}
