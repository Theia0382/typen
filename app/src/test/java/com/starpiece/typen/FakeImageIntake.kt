package com.starpiece.typen

import com.starpiece.typen.core.document.format.MediaFormat
import com.starpiece.typen.core.document.image.MediaBytes
import com.starpiece.typen.core.rendering.image.AcceptedImage
import com.starpiece.typen.core.rendering.image.ImageIntake
import com.starpiece.typen.core.rendering.image.PixelSize

/**
 * 테스트용 이미지 수용 포트 — 코덱 없이 고른 바이트를 그대로 [format] · [pixelSize] 로 받아들인다. [reject] 면 받아들이지
 * 않는다(null). 값은 테스트 안에서 바꿀 수 있다.
 */
class FakeImageIntake(
    var format: MediaFormat = MediaFormat.PNG,
    var pixelSize: PixelSize = PixelSize(2048, 1536),
    var reject: Boolean = false
) : ImageIntake {
    override fun accept(bytes: MediaBytes): AcceptedImage? = if (reject) null else AcceptedImage(bytes, format, pixelSize)
}
