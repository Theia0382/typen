package com.starpiece.docunote.data.serializer.dnote.internal

/**
 * 미디어 수집 중간 결과 (직렬화 단계 전용).
 *
 * ImageElement 는 byte 데이터를 직접 보유하지 않고 referenceKey 만 보유한다.
 * DnoteDocumentSerializer.serialize 는 Document 의 Page 트리를 순회하며 각 ImageElement 의
 * referenceKey 를 ImageByteSourceResolver 로 resolve 하여 원본 byte 데이터를 수집한다
 * (Document mutation 없음). 본 internal DTO 는 그렇게 resolve 된 byte 를 referenceKey 와
 * 함께 보관한다.
 *
 * Lifecycle:
 * 1. DnoteDocumentSerializer.serialize 단계에서 생성 — resolve 성공한 referenceKey 별로 1개
 *    (동일 referenceKey 의 다중 ImageElement placement 는 dedup — 단일 ImageData)
 * 2. ZIP "media/" entry 작성 시 사용 (referenceKey == ZIP entry name)
 * 3. serialize 종료 시점에 GC 대상 (외부 노출 없음)
 *
 * @property referenceKey ZIP entry name (= ImageElement.referenceKey).
 *                       형식: `media/img-{uuid}.{ext}`
 * @property mimeType MIME 타입 (예: `image/png`, `image/jpeg`, `image/webp`)
 * @property bytes resolve 된 원본 바이너리
 */
internal data class ImageData(
    val referenceKey: String,
    val mimeType: String,
    val bytes: ByteArray
) {
    /**
     * data class 의 기본 equals 는 [ByteArray] 를 reference 비교하므로
     * 의도한 값 비교를 위해 명시적으로 override 합니다.
     */
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ImageData) return false
        return referenceKey == other.referenceKey &&
            mimeType == other.mimeType &&
            bytes.contentEquals(other.bytes)
    }

    /**
     * equals 와 일관된 hashCode 계산을 위해 [ByteArray.contentHashCode] 사용.
     */
    override fun hashCode(): Int {
        var result = referenceKey.hashCode()
        result = 31 * result + mimeType.hashCode()
        result = 31 * result + bytes.contentHashCode()
        return result
    }
}
