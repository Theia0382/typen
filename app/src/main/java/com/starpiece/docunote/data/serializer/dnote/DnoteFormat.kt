package com.starpiece.docunote.data.serializer.dnote

import com.starpiece.docunote.domain.document.version.DnoteFormatVersion

/**
 * .dnote 파일 형식 상수 정의 (SSoT).
 *
 * Docunote 독자 파일 형식(.dnote)의 식별자, MIME 타입, ZIP entry 명명 규칙,
 * 체크섬 알고리즘 등을 정의합니다.
 *
 * .dnote는 ZIP 컨테이너 기반의 파일 형식으로, EPUB과 유사한 구조를 가집니다:
 * ```
 * .dnote (ZIP)
 * ├── mimetype          (entry 0, STORED, no compression)
 * ├── media/            (선택, STORED)
 * │   ├── img-{uuid}.{ext}
 * │   └── ...
 * ├── document.json     (DEFLATED level 6)
 * └── manifest.json     (DEFLATED level 6, 마지막 entry)
 * ```
 *
 * 본 object는 상수만 보유하며, 직렬화/역직렬화 로직은 포함하지 않습니다 (SRP).
 *
 * @see DnoteFormatVersion 형식 버전 정의
 * @see DnoteManifest manifest.json 스키마
 */
object DnoteFormat {

    // ─────────── 파일 확장자 ───────────

    /** 확장자 (dot 제외): "dnote" */
    const val EXTENSION: String = "dnote"

    /** 확장자 (dot 포함): ".dnote" — SAF intent filter 등에서 사용 */
    const val EXTENSION_WITH_DOT: String = ".dnote"

    // ─────────── MIME 타입 ───────────

    /**
     * .dnote 파일의 MIME 타입.
     *
     * RFC 6838 vendor tree (`vnd.docunote`) 사용. ZIP 컨테이너이므로 `+zip` suffix 부여.
     */
    const val MIME_TYPE: String = "application/vnd.docunote.document+zip"

    // ─────────── ZIP Entry 명명 ───────────

    /**
     * mimetype entry 이름.
     *
     * EPUB 관례 차용 — ZIP 첫 entry, STORED(무압축), UTF-8 텍스트, 끝 개행 없음.
     * 매직 바이트 역할 수행 (file(1) 명령으로 식별 가능).
     */
    const val MIMETYPE_ENTRY_NAME: String = "mimetype"

    /** manifest.json entry 이름 */
    const val MANIFEST_ENTRY_NAME: String = "manifest.json"

    /** document.json entry 이름 (도메인 직렬화 결과) */
    const val DOCUMENT_ENTRY_NAME: String = "document.json"

    /** 미디어 디렉토리 prefix (반드시 trailing slash 포함) */
    const val MEDIA_DIRECTORY_PREFIX: String = "media/"

    // ─────────── manifest.json 식별자 ───────────

    /**
     * manifest.json 의 `format` 필드 고정 값.
     *
     * 다른 ZIP 기반 형식(.docx, .epub 등)과 구별하기 위한 식별자.
     */
    const val FORMAT_IDENTIFIER: String = "dnote"

    // ─────────── 체크섬 ───────────

    /**
     * 체크섬 알고리즘 prefix.
     *
     * 형식: `"sha256:<64자 hex 소문자>"`.
     * 향후 SHA-512 등 추가 시 prefix로 알고리즘 구별 가능 (확장성).
     */
    const val CHECKSUM_ALGORITHM_PREFIX: String = "sha256:"

    /** 체크섬 hex 길이 (SHA-256 = 32 bytes = 64 hex chars) */
    const val CHECKSUM_HEX_LENGTH: Int = 64

    // ─────────── 형식 버전 ───────────

    /**
     * 현재 .dnote 형식 버전.
     *
     * [DnoteFormatVersion.CURRENT] 를 참조 (DRY, SSoT는 DnoteFormatVersion).
     */
    val CURRENT_FORMAT_VERSION: DnoteFormatVersion get() = DnoteFormatVersion.CURRENT
}
