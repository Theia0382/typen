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
 * - mimetype entry 내용이 [com.starpiece.docunote.data.serializer.dnote.DnoteFormat.MIME_TYPE]과 다름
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
     *   [com.starpiece.docunote.data.serializer.dnote.DnoteFormat.MIME_TYPE]과 다름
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
 * 본 이슈(DOCUNOTE-124)에서는 클래스 정의만 제공하며,
 * 실제 throw는 DOCUNOTE-125 ([com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer])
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
 * 호환성 정책 (Loose, [DnoteFormatVersion.isCompatibleWith]):
 *  reader.major == file.major 일 때만 호환됩니다.
 *
 * 본 이슈(DOCUNOTE-124)에서는 클래스 정의만 제공하며,
 * 실제 throw는 DOCUNOTE-125 ([com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer])
 * 책임입니다 (manifest.json 파싱 후 호환성 판정).
 *
 * 처리 방법:
 * - UI에 "지원하지 않는 버전" 메시지 표시
 * - 앱 업데이트 안내
 *
 * @property requiredMajor reader가 지원하는 major 버전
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
