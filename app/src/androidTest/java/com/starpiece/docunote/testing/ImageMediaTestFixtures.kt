package com.starpiece.docunote.testing

import com.starpiece.docunote.domain.image.model.ImageMedia
import com.starpiece.docunote.domain.image.model.MediaBytes

/**
 * 테스트용 이미지 미디어 — 참조 키와 바이트를 가진 [ImageMedia].
 *
 * [com.starpiece.docunote.domain.document.model.ImageElement] 는 바이트를 가진 미디어 없이 만들 수 없다.
 * 바이트 내용을 보지 않는 테스트는 기본 바이트(디코딩되지 않는 수기 4바이트)를 쓴다. 바이트를 단언하거나
 * 디코딩하는 테스트는 [bytes] 를 넘긴다.
 *
 * @param referenceKey `.dnote` media 항목 이름.
 * @param bytes 원본 바이트 (호출마다 새 배열 — 소유권이 [MediaBytes] 로 넘어간다).
 */
fun testImageMedia(referenceKey: String, bytes: ByteArray = byteArrayOf(1, 2, 3, 4)): ImageMedia =
    ImageMedia(referenceKey, MediaBytes(bytes))
