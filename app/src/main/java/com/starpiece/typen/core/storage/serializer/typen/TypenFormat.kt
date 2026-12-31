package com.starpiece.typen.core.storage.serializer.typen

import com.starpiece.typen.core.document.format.TypenFileType
import com.starpiece.typen.core.document.version.TypenFormatVersion
import com.starpiece.typen.core.document.body.BodyKey

/**
 * .typen 파일 형식 상수 정의 (SSoT).
 *
 * Typen 독자 파일 형식(.typen)의 식별자, MIME 타입, ZIP entry 명명 규칙,
 * 체크섬 알고리즘 등을 정의합니다. 확장자 · MIME 타입 · media 항목 접두는 domain 의 형식 정의
 * ([TypenFileType] · [BodyKey.MEDIA_DIRECTORY_PREFIX])를 가리킵니다(값의 정의는 그곳).
 *
 * .typen은 ZIP 컨테이너 기반의 파일 형식으로, EPUB과 유사하게 첫 항목 `mimetype`(STORED)과 마지막 항목 `manifest.json` 사이에
 * 구조 `document.json` 과 원본 · LOD 항목을 둔다. 현행 형식(3.x 판 컨테이너)의 항목 구성 · 순서 · 압축은
 * [com.starpiece.typen.core.storage.serializer.typen.v3.TypenV3Writer], 항목 이름은
 * [com.starpiece.typen.core.storage.serializer.typen.v3.TypenV3Entries] 가 정본이다.
 *
 * 본 object는 상수만 보유하며, 직렬화/역직렬화 로직은 포함하지 않습니다 (SRP).
 *
 * @see TypenFormatVersion 형식 버전 정의
 * @see TypenManifest manifest.json 스키마
 */
object TypenFormat {

    // ─────────── 파일 확장자 ───────────

    /** 확장자 (dot 제외) — 값의 정의는 [TypenFileType.EXTENSION]. */
    const val EXTENSION: String = TypenFileType.EXTENSION

    /** 확장자 (dot 포함) — 값의 정의는 [TypenFileType.EXTENSION_WITH_DOT]. */
    const val EXTENSION_WITH_DOT: String = TypenFileType.EXTENSION_WITH_DOT

    // ─────────── MIME 타입 ───────────

    /** .typen 파일의 MIME 타입 — 값의 정의는 [TypenFileType.MIME_TYPE]. */
    const val MIME_TYPE: String = TypenFileType.MIME_TYPE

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

    /** 미디어 디렉토리 prefix (반드시 trailing slash 포함) — 값의 정의는 [BodyKey.MEDIA_DIRECTORY_PREFIX]. */
    const val MEDIA_DIRECTORY_PREFIX: String = BodyKey.MEDIA_DIRECTORY_PREFIX

    // ─────────── manifest.json 식별자 ───────────

    /**
     * manifest.json 의 `format` 필드 고정 값.
     *
     * 다른 ZIP 기반 형식(.docx, .epub 등)과 구별하기 위한 식별자.
     */
    const val FORMAT_IDENTIFIER: String = "typen"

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
     * 현재 .typen 형식 버전.
     *
     * [TypenFormatVersion.CURRENT] 를 참조 (DRY, SSoT는 TypenFormatVersion).
     */
    val CURRENT_FORMAT_VERSION: TypenFormatVersion get() = TypenFormatVersion.CURRENT
}
