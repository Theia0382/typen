package com.starpiece.docunote.domain.document.format

/**
 * `.dnote` 가 담는 이미지 원본 형식 — PNG · JPEG · WebP 의 닫힌 집합.
 *
 * 새로 넣는 이미지는 이 셋 중 하나다 — 고른 바이트의 형식을 판별해 셋 중 하나면 그대로, 아니면 셋 중 하나로 다시 부호화해
 * 받는다([com.starpiece.docunote.domain.image.ImageIntake], ADR-0270). 원본 키의 확장자([extension] —
 * [DnoteMedia.entryName])와 element 의 MIME 타입([mimeType])은 이 값에서만 나온다.
 *
 * 이미 저장된 문서의 이미지는 이 집합 밖의 MIME · 확장자를 담을 수 있다 — reader · writer 는 MIME 을 검사하지 않으므로
 * 그런 element 는 이 enum 을 거치지 않고 문자열 그대로 읽고 쓴다.
 *
 * @property mimeType MIME 타입.
 * @property extension media 항목 이름의 확장자 (dot 제외).
 */
enum class MediaFormat(val mimeType: String, val extension: String) {
    PNG("image/png", "png"),
    JPEG("image/jpeg", "jpg"),
    WEBP("image/webp", "webp");

    companion object {

        /**
         * [mimeType] 과 정확히 같은 MIME 의 형식, 없으면 null — 포함 판정이 아니다(`image/jpg` · 대소문자가 다른 값도 null).
         *
         * 디코더가 판별한 MIME 문자열을 형식으로 바꾸는 데 쓴다.
         */
        fun ofMimeType(mimeType: String): MediaFormat? = entries.firstOrNull { it.mimeType == mimeType }
    }
}
