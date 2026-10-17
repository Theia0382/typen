package com.starpiece.docunote.domain.exception

import com.starpiece.docunote.domain.document.version.DnoteFormatVersion

/**
 * .dnote 파일 형식 검증 실패 예외.
 *
 * Magic bytes 검증 (ZIP 헤더 + mimetype entry + 내용) 단계에서 실패할 때 throw됩니다.
 * 손상된 컨테이너(읽기 도중 ZIP CRC 실패 등)는 [CorruptedContainerException] 사용.
 *
 * 발생 시점:
 * - 파일이 ZIP 형식이 아님 (PK\x03\x04 헤더 누락)
 * - 빈 파일 또는 ZIP 헤더 미만
 * - 첫 entry 이름이 "mimetype"이 아님
 * - mimetype entry 내용이 [com.starpiece.docunote.domain.document.format.DnoteFileType.MIME_TYPE]과 다름
 *
 * 처리 방법:
 * - UI에 reason별 한국어 메시지 표시
 * - 사용자에게 파일 형식 안내
 * - 다른 파일 선택 유도
 *
 * @property reason 실패 카테고리 (디버깅 및 UI 안내 용)
 * @param cause 원인 예외 (ZipException, IOException 등, nullable)
 */
class InvalidDnoteFormatException(
    val reason: Reason,
    cause: Throwable? = null
) : DocumentException(buildMessage(reason), cause) {

    /**
     * 형식 검증 실패 카테고리.
     *
     * - [NOT_A_ZIP]: ZIP 로컬 헤더(PK\x03\x04)가 없거나 ZIP 파싱 도중 오류
     * - [EMPTY_FILE]: 0 bytes 또는 헤더 읽기 미만 (4 bytes 미만)
     * - [MISSING_MIMETYPE_ENTRY]: ZIP 첫 entry가 없거나 이름이 "mimetype"이 아님
     * - [MIMETYPE_CONTENT_MISMATCH]: mimetype entry 내용이
     *   [com.starpiece.docunote.domain.document.format.DnoteFileType.MIME_TYPE]과 다름
     */
    enum class Reason {
        NOT_A_ZIP,
        EMPTY_FILE,
        MISSING_MIMETYPE_ENTRY,
        MIMETYPE_CONTENT_MISMATCH
    }

    companion object {
        private fun buildMessage(reason: Reason): String = when (reason) {
            Reason.NOT_A_ZIP -> "유효한 .dnote 파일이 아닙니다 (ZIP 형식이 아님)"
            Reason.EMPTY_FILE -> "유효한 .dnote 파일이 아닙니다 (빈 파일 또는 ZIP 헤더 부족)"
            Reason.MISSING_MIMETYPE_ENTRY -> "유효한 .dnote 파일이 아닙니다 (mimetype 항목 누락)"
            Reason.MIMETYPE_CONTENT_MISMATCH -> "유효한 .dnote 파일이 아닙니다 (다른 형식의 ZIP 파일)"
        }
    }
}

/**
 * .dnote 컨테이너 무결성 검증 실패 예외.
 *
 * 발생 시점:
 * - ZIP 자체 손상 (잘림, EOF 도중, CRC 불일치)
 * - 필수 part 누락 (manifest.json, document.json)
 * - 체크섬 불일치 (manifest의 expected vs actual)
 *
 * 책임입니다.
 *
 * 처리 방법:
 * - UI에 "문서가 손상되었습니다" 메시지 표시
 * - 복구 불가능 안내
 * - 백업 파일 확인 유도
 * - 로그 기록하여 원인 분석
 *
 * @param message 한국어 사용자 친화 메시지 (손상 원인 포함 권장)
 * @param cause 원인 예외 (ZipException, IOException 등, nullable)
 */
class CorruptedContainerException(
    message: String,
    cause: Throwable? = null
) : DocumentException(message, cause)

/**
 * .dnote 형식 버전 비호환 예외.
 *
 * 호환성 정책 (Loose): 앱은 manifest.json 의 Major 로 reader 를 고른다 — 앱이 읽는 Major(2 와 3.x 판의 3 · 4) 밖이면 이 예외다.
 *
 * 처리 방법:
 * - UI에 "지원하지 않는 버전" 메시지 표시
 * - 앱 업데이트 안내
 *
 * @property requiredMajor 앱이 쓰는 현행 형식의 major 버전(메시지의 "앱: N.x") — 앱이 읽는 major 는 이 값 하나가 아니다(2 와 3.x 판의 3 · 4)
 * @property actualVersion 파일에서 읽은 [DnoteFormatVersion]
 * @param cause 원인 예외 (선택)
 */
class UnsupportedFormatVersionException(
    val requiredMajor: Int,
    val actualVersion: DnoteFormatVersion,
    cause: Throwable? = null
) : DocumentException(
    message = "지원하지 않는 .dnote 형식 버전입니다 (앱: ${requiredMajor}.x, 파일: $actualVersion)",
    cause = cause
)

/**
 * 외부 .dnote 입력이 앱이 메모리에 올릴 수 없는 크기라 거부한다 — Import 게이트만 던진다.
 *
 * 크기 정책이 아니라 기술 경계다: 넘은 상한은 정상 문서가 닿지 않는 값(그 크기면 이 앱이 어차피 읽을 수 없다)이라
 * 확실한 메모리 부족을 깨끗한 거부로 바꿀 뿐이다. 사용자 문면은 이 타입으로 고르고, [limit] 은 로그 · 진단용이다.
 *
 * @property limit 넘은 기술 상한의 종류.
 * @param message 개발자 진단용 메시지 (넘은 값 · 상한 포함 권장)
 */
class InputTooLargeException(
    val limit: Limit,
    message: String,
) : DocumentException(message) {

    /** 기술 상한의 종류. */
    enum class Limit {
        /** 항목 하나의 풀린 크기. */
        ENTRY_SIZE,

        /** 3.x 판을 열 때 한꺼번에 메모리에 오르는 항목(manifest · 구조 · 전 LOD)의 풀린 크기 합. */
        EAGER_TOTAL,

        /** 2.x(또는 판 미상) 파일의 전 항목 풀린 크기 합 — 2.x reader 는 전체를 메모리에 올린다. */
        LEGACY_TOTAL,

        /** 항목 수. */
        ENTRY_COUNT,

        /** 항목 이름의 UTF-8 바이트 수. */
        ENTRY_NAME_LENGTH,
    }
}
