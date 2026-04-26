package com.starpiece.docunote.data.serializer.dnote.internal

/**
 * 미디어 추출 중간 결과 (직렬화 단계 전용).
 *
 * Document 를 deep-copy 하면서 ImageElement.imageData (Base64) 를 referenceKey 로
 * 치환할 때, 추출된 원본 byte 데이터를 referenceKey 와 함께 보관하기 위한 internal DTO.
 *
 * Lifecycle:
 * 1. DnoteDocumentSerializer.serialize 단계에서 생성 — Document 순회 중 ImageElement 별로 1개
 * 2. ZIP "media/" entry 작성 시 사용 (referenceKey == ZIP entry name)
 * 3. serialize 종료 시점에 GC 대상 (외부 노출 없음)
 *
 * @property referenceKey ZIP entry name = 치환된 imageData 값
 *                       형식: `media/image-{uuid}.{ext}`
 * @property mimeType MIME 타입 (예: `image/png`, `image/jpeg`, `image/webp`)
 * @property bytes Base64 디코드된 원본 바이너리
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
