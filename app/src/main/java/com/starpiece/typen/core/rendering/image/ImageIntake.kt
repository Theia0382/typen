package com.starpiece.typen.core.rendering.image

import com.starpiece.typen.core.document.format.MediaFormat
import com.starpiece.typen.core.document.image.MediaBytes

/**
 * 고른 이미지 바이트를 `.typen` 이 담는 원본으로 받아들이는 포트 — 판별 · 디코드 · 부호화에 플랫폼 코덱이 필요해 구현은
 * `BitmapImageIntake` 로 나눠 둔다.
 *
 * 형식은 바이트로 판별한다(문서 선택기가 알려 준 MIME 은 쓰지 않는다). [MediaFormat] 셋 중 하나면 바이트를 그대로 받고,
 * 그 밖에 디코드할 수 있는 형식은 셋 중 하나로 다시 부호화해 받는다(ADR-0270). 디코드 · 부호화를 하므로 IO 디스패처에서
 * 부른다. 예외를 던지지 않는다.
 */
fun interface ImageIntake {

    /**
     * [bytes] 를 받아들인 원본 · 형식 · 픽셀 크기. 받아들일 수 없으면(빈 바이트 · 판별 불가 · 디코드 불가 · 부호화 실패 ·
     * 메모리 부족) null.
     */
    fun accept(bytes: MediaBytes): AcceptedImage?
}

/**
 * [ImageIntake] 가 받아들인 이미지.
 *
 * @property bytes 원본 바이트 — [format] 형식이다(그대로 받은 바이트이거나 다시 부호화한 바이트).
 * @property format 원본 형식.
 * @property pixelSize [bytes] 의 픽셀 크기 (긴 변 상한 적용 전).
 */
class AcceptedImage(val bytes: MediaBytes, val format: MediaFormat, val pixelSize: PixelSize)
