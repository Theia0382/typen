package com.starpiece.docunote.domain.image.model

/**
 * 이미지 element 가 가리키는 미디어 — `.dnote` media 항목 이름(참조 키)과 그 원본 바이트.
 *
 * [com.starpiece.docunote.domain.document.model.ImageElement] 가 이 값을 가진다. 그래서 이미지
 * 바이트는 문서 값을 타고 다니며, 저장 · 렌더는 자기가 쥔 문서 값에서 바이트를 읽는다. wire 에는
 * [referenceKey] 문자열만 실리고 바이트는 같은 컨테이너의 media 항목으로 따로 실린다
 * (`.dnote` 형식 Spec §6.6.4 · §7).
 *
 * 같은 컨테이너에서 읽은 같은 참조 키의 element 들은 한 인스턴스를 공유한다. `equals` 를 재정의하지
 * 않는다(정체성).
 *
 * @property referenceKey `.dnote` media 항목 이름 (`media/img-{uuid}.{ext}`).
 * @property bytes 원본 인코딩 바이트.
 */
class ImageMedia(val referenceKey: String, val bytes: MediaBytes)
