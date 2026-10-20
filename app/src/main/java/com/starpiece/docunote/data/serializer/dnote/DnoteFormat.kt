package com.starpiece.docunote.data.serializer.dnote

import com.starpiece.docunote.domain.document.format.DnoteFileType
import com.starpiece.docunote.domain.document.format.DnoteMedia
import com.starpiece.docunote.domain.document.version.DnoteFormatVersion

/**
 * .dnote 파일 형식 상수 정의 (SSoT).
 *
 * Docunote 독자 파일 형식(.dnote)의 식별자, MIME 타입, ZIP entry 명명 규칙,
 * 체크섬 알고리즘 등을 정의합니다. 확장자 · MIME 타입 · media 항목 접두는 domain 의 형식 정의
 * ([DnoteFileType] · [DnoteMedia])를 가리킵니다(값의 정의는 그곳).
 *
 * .dnote는 ZIP 컨테이너 기반의 파일 형식으로, EPUB과 유사하게 첫 항목 `mimetype`(STORED)과 마지막 항목 `manifest.json` 사이에
 * 구조 `document.json` 과 원본 · LOD 항목을 둔다. 현행 형식(3.x 판 컨테이너)의 항목 구성 · 순서 · 압축은
 * [com.starpiece.docunote.data.serializer.dnote.v3.DnoteV3Writer], 항목 이름은
 * [com.starpiece.docunote.data.serializer.dnote.v3.DnoteV3Entries] 가 정본이다.
 *
 * 본 object는 상수만 보유하며, 직렬화/역직렬화 로직은 포함하지 않습니다 (SRP).
 *
 * @see DnoteFormatVersion 형식 버전 정의
 * @see DnoteManifest manifest.json 스키마
 */
object DnoteFormat {

    // ─────────── 파일 확장자 ───────────

    /** 확장자 (dot 제외) — 값의 정의는 [DnoteFileType.EXTENSION]. */
    const val EXTENSION: String = DnoteFileType.EXTENSION

    /** 확장자 (dot 포함) — 값의 정의는 [DnoteFileType.EXTENSION_WITH_DOT]. */
    const val EXTENSION_WITH_DOT: String = DnoteFileType.EXTENSION_WITH_DOT

    // ─────────── MIME 타입 ───────────

    /** .dnote 파일의 MIME 타입 — 값의 정의는 [DnoteFileType.MIME_TYPE]. */
    const val MIME_TYPE: String = DnoteFileType.MIME_TYPE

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

    /** 미디어 디렉토리 prefix (반드시 trailing slash 포함) — 값의 정의는 [DnoteMedia.DIRECTORY_PREFIX]. */
    const val MEDIA_DIRECTORY_PREFIX: String = DnoteMedia.DIRECTORY_PREFIX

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
