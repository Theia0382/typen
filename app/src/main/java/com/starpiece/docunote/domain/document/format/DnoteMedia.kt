package com.starpiece.docunote.domain.document.format

import java.util.UUID

/**
 * `.dnote` 이미지 원본(media) 항목의 이름 규칙 — `media/img-{UUID}.{ext}`.
 *
 * 이미지 element 의 원본 키(`raw`)가 곧 이 항목 이름이다. 새 원본 키는
 * [com.starpiece.docunote.domain.document.body.BodyKeys.newMedia] 가 이 규칙으로 발급하고, 직렬화 계층의 형식 정의는
 * [DIRECTORY_PREFIX] 를 가리킨다(값의 정의는 이곳 한 곳).
 */
object DnoteMedia {

    /** media 항목 디렉터리 접두 (끝 `/` 포함). */
    const val DIRECTORY_PREFIX: String = "media/"

    /** 이미지 원본 항목 이름 — `media/img-{id}.{format 확장자}`. */
    fun entryName(id: UUID, format: MediaFormat): String = "${DIRECTORY_PREFIX}img-$id.${format.extension}"
}
