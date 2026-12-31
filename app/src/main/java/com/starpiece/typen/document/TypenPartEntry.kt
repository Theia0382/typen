package com.starpiece.typen.document

import kotlinx.serialization.Serializable

/**
 * .typen 파일 내 단일 part(ZIP entry)의 메타데이터.
 *
 * manifest.json 의 `parts` 배열 항목으로 직렬화됩니다.
 *
 * JSON 예시:
 * ```json
 * {
 *   "name": "document.json",
 *   "type": "application/json",
 *   "required": true,
 *   "checksum": "sha256:e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
 * }
 * ```
 *
 * 검증 규칙:
 * - `name`: 비어 있지 않음 (ZIP entry 이름과 일치)
 * - `type`: 비어 있지 않음 (MIME 타입)
 * - `checksum`: `"sha256:"` prefix + 64자 hex 소문자 (총 71자)
 *
 * @property name ZIP entry 이름 (예: "document.json", "media/img-abc.png")
 * @property type MIME 타입 (예: "application/json", "image/png")
 * @property required 필수 여부 (기본값 false — forward compat 친화적)
 * @property checksum 체크섬 ("sha256:" + 64자 hex 소문자)
 * @throws IllegalArgumentException 검증 규칙 위반 시
 */
@Serializable
data class TypenPartEntry(
    val name: String,
    val type: String,
    val required: Boolean = false,
    val checksum: String
) {
    init {
        require(name.isNotBlank()) { "name must not be blank" }
        require(type.isNotBlank()) { "type must not be blank" }
        require(checksum.startsWith(CHECKSUM_ALGORITHM_PREFIX)) {
            "checksum must start with \"$CHECKSUM_ALGORITHM_PREFIX\": $checksum"
        }
        val hex = checksum.removePrefix(CHECKSUM_ALGORITHM_PREFIX)
        require(hex.length == CHECKSUM_HEX_LENGTH) {
            "checksum hex length must be $CHECKSUM_HEX_LENGTH: ${hex.length}"
        }
        require(hex.all { it in '0'..'9' || it in 'a'..'f' }) {
            "checksum hex must be lowercase: $checksum"
        }
    }

    companion object {
        /**
         * 체크섬 알고리즘 prefix.
         *
         * 형식: `"sha256:<64자 hex 소문자>"`.
         * 향후 SHA-512 등 추가 시 prefix로 알고리즘 구별 가능 (확장성).
         */
        const val CHECKSUM_ALGORITHM_PREFIX: String = "sha256:"

        /** 체크섬 hex 길이 (SHA-256 = 32 bytes = 64 hex chars) */
        const val CHECKSUM_HEX_LENGTH: Int = 64
    }
}
