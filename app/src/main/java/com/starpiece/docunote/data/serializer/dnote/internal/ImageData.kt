package com.starpiece.docunote.data.serializer.dnote.internal

import com.starpiece.docunote.domain.image.model.MediaBytes

/**
 * 미디어 수집 중간 결과 (직렬화 단계 전용).
 *
 * ImageElement 는 원본 키([com.starpiece.docunote.domain.document.model.ImageElement.body])만 가지고 원본 바이트는
 * 본문 저장소가 쥔다. DnoteDocumentSerializer.serialize 는 Document 의 Page 트리를 순회하며 각 ImageElement 의
 * 원본 바이트를 본문 저장소에서 찾아 참조 키별로 모은다 (Document mutation 없음). 본 internal DTO 는 그 참조 키 · MIME · 바이트를
 * 함께 보관한다.
 *
 * Lifecycle:
 * 1. DnoteDocumentSerializer.serialize 단계에서 생성 — 참조 키별로 1개
 *    (동일 referenceKey 의 다중 ImageElement placement 는 dedup — 단일 ImageData)
 * 2. ZIP "media/" entry 작성 시 사용 (referenceKey == ZIP entry name)
 * 3. serialize 종료 시점에 GC 대상 (외부 노출 없음)
 *
 * @property referenceKey ZIP entry name (= ImageElement 원본 키의 `raw`).
 *                       형식: `media/img-{uuid}.{ext}`
 * @property mimeType MIME 타입 (예: `image/png`, `image/jpeg`, `image/webp`)
 * @property bytes 본문 저장소에서 찾은 원본 바이트
 */
internal data class ImageData(
    val referenceKey: String,
    val mimeType: String,
    val bytes: MediaBytes
)
