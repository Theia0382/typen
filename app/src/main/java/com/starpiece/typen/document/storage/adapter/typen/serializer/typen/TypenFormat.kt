package com.starpiece.typen.document.storage.adapter.typen.serializer.typen

import com.starpiece.typen.document.TypenFileType
import com.starpiece.typen.document.model.TypenFormatVersion
import com.starpiece.typen.document.BodyKey
import com.starpiece.typen.document.TypenManifest
import com.starpiece.typen.document.TypenPartEntry

/**
 * .typen 파일 형식 상수 정의 (SSoT).
 *
 * Typen 독자 파일 형식(.typen)의 식별자, MIME 타입, ZIP entry 명명 규칙,
 * 체크섬 알고리즘 등을 정의합니다. 확장자 · MIME 타입 · media 항목 접두 · manifest 식별자 · 체크섬 형식은 문서 루트의
 * 형식 정의([TypenFileType] · [BodyKey.MEDIA_DIRECTORY_PREFIX] · [TypenManifest.FORMAT_IDENTIFIER] ·
 * [TypenPartEntry.CHECKSUM_ALGORITHM_PREFIX] · [TypenPartEntry.CHECKSUM_HEX_LENGTH])를 가리킵니다(값의 정의는 그곳).
 *
 * .typen은 ZIP 컨테이너 기반의 파일 형식으로, EPUB과 유사하게 첫 항목 `mimetype`(STORED)과 마지막 항목 `manifest.json` 사이에
 * 구조 `document.json` 과 원본 · LOD 항목을 둔다. 현행 형식(3.x 판 컨테이너)의 항목 구성 · 순서 · 압축은
 * [com.starpiece.typen.document.storage.adapter.typen.serializer.typen.v3.TypenV3Writer], 항목 이름은
 * [com.starpiece.typen.document.storage.adapter.typen.serializer.typen.v3.TypenV3Entries] 가 정본이다.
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

    /** manifest.json 의 `format` 필드 고정 값 — 정의는 [TypenManifest.FORMAT_IDENTIFIER]. */
    const val FORMAT_IDENTIFIER: String = TypenManifest.FORMAT_IDENTIFIER

    // ─────────── 체크섬 ───────────

    /** 체크섬 알고리즘 prefix — 정의는 [TypenPartEntry.CHECKSUM_ALGORITHM_PREFIX]. */
    const val CHECKSUM_ALGORITHM_PREFIX: String = TypenPartEntry.CHECKSUM_ALGORITHM_PREFIX

    /** 체크섬 hex 길이 — 정의는 [TypenPartEntry.CHECKSUM_HEX_LENGTH]. */
    const val CHECKSUM_HEX_LENGTH: Int = TypenPartEntry.CHECKSUM_HEX_LENGTH

    // ─────────── 형식 버전 ───────────

    /**
     * 현재 .typen 형식 버전.
     *
     * [TypenFormatVersion.CURRENT] 를 담는다 (DRY, SSoT는 TypenFormatVersion).
     */
    val CURRENT_FORMAT_VERSION: TypenFormatVersion = TypenFormatVersion.CURRENT
}
