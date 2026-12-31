package com.starpiece.typen.document.storage.adapter.typen.testing

/**
 * Import 검사 게이트의 시험 입력 — `src/test/resources/typen-import/` 의 파일들이다. [ORIGINAL] 은 앱의 3.0 직렬화기가 쓴 정상
 * 문서(이미지 하나 · 획 있는 페이지 하나)이고, 나머지는 그 바이트에서 성질 하나만 바꾼 파일이다. 바꾼 성질은 각 상수가 적는다 —
 * 원본이 게이트를 통과하므로, 고친 파일의 거부는 그 성질 하나에서 온다. 고친 파일은 `tools/typen_import_fixtures.py` 가 원본에서
 * 다시 만든다.
 */
object ImportFixtureFiles {

    /** 정상 3.0 문서. */
    const val ORIGINAL = "original.typen"

    /** 중앙 디렉터리의 `document.json` 풀린 크기 선언이 실제보다 1 크다. */
    const val DECLARED_SIZE_MISMATCH = "declared-size-mismatch.typen"

    /** 중앙 디렉터리에만 있는 항목 — 로컬 헤더 순차 읽기는 원본 6 항목 뒤에서 끝나고, 중앙 디렉터리는 7 항목을 적는다. */
    const val CENTRAL_ONLY_ENTRY = "central-only-entry.typen"

    /** 중앙 디렉터리의 두 항목(`pages/…/strokes` · `pages/…/lod`)이 같은 로컬 데이터를 가리킨다. */
    const val OVERLAPPING_ENTRIES = "overlapping-entries.typen"

    /**
     * [OVERLAPPING_ENTRIES] 에서 중앙 디렉터리 `pages/…/lod` 의 CRC-32 · 압축 크기 · 풀린 크기까지 가리키는 `pages/…/strokes`
     * 데이터의 값으로 맞췄다 — 중앙 디렉터리 해석 안에서는 선언과 실제가 맞고, 로컬 순차 해석이 같은 순번에서 센 크기 · CRC 와만
     * 다르다.
     */
    const val OVERLAPPING_ENTRIES_SELF_CONSISTENT = "overlapping-entries-self-consistent.typen"

    /** `pages/…/strokes` 의 CRC-32 가 로컬 헤더와 중앙 디렉터리에서 다르다. */
    const val CRC_MISMATCH = "crc-mismatch.typen"

    /** 같은 이름(`pages/…/strokes`)의 항목이 둘이다 — 로컬 헤더 · 중앙 디렉터리 모두. */
    const val DUPLICATE_NAME = "duplicate-name.typen"

    /** 이미지 원본 항목의 이름에 UTF-8 로 풀리지 않는 바이트(0xFF)가 있다 — 로컬 헤더 · 중앙 디렉터리 모두, UTF-8 플래그는 켜져 있다. */
    const val INVALID_UTF8_NAME = "invalid-utf8-name.typen"

    /** `document.json` 이 풀면 256 MiB + 1 바이트다(압축 약 255 KiB) — 선언 크기 · CRC 는 실제와 같다. */
    const val BOMB = "bomb.typen"

    /** [name] 파일의 바이트. */
    fun bytes(name: String): ByteArray =
        requireNotNull(ImportFixtureFiles::class.java.classLoader?.getResourceAsStream("typen-import/$name")) {
            "시험 입력이 없습니다: typen-import/$name"
        }.use { it.readBytes() }
}
