package com.starpiece.docunote.data.serializer.dnote

import com.starpiece.docunote.data.serializer.dnote.io.NoCloseInputStream
import com.starpiece.docunote.domain.exception.InvalidDnoteFormatException
import java.io.BufferedInputStream
import java.io.InputStream
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

/**
 * .dnote 형식 자동 감지 유틸 (Stateless object).
 *
 * 정책 (HLD DOCUNOTE-120 D15):
 * - 확장자 우선 (빠른 경로, I/O 없음)
 * - 확장자 폴백 시 magic bytes 검증 (정확한 경로, EPUB 방식)
 *
 * 본 object는 형식 식별만 수행하며,
 * 직렬화/역직렬화는 [com.starpiece.docunote.data.serializer.dnote] 패키지의
 * `DnoteDocumentSerializer` (DOCUNOTE-125) 책임입니다.
 *
 * 자원 관리 계약:
 * - [detect] 는 [InputStream] 을 close 하지 않음 (호출자 책임)
 * - 내부적으로 [BufferedInputStream] 으로 자동 래핑하므로 호출자는 mark 지원 여부 신경 X
 *
 * 예외 정책:
 * - 확장자가 .dnote면 magic 검증 생략 → 항상 [DocumentFormat.DNOTE]
 * - 확장자가 다르면 magic 검증 진입 → 실패 시 [InvalidDnoteFormatException] throw
 * - 진정한 I/O 실패 (디스크 오류 등) 는 [java.io.IOException] 그대로 전파
 */
object FormatDetector {

    /** mark/reset 버퍼 크기 (ZIP 로컬 헤더 4 bytes 검증용 여유 공간) */
    private const val MARK_LIMIT: Int = 1024

    /** ZIP 로컬 파일 헤더 시그니처 (PK\x03\x04) */
    private val ZIP_LOCAL_HEADER: ByteArray = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

    /**
     * 복합 형식 감지 (확장자 우선, magic 폴백).
     *
     * 동작:
     * 1. 확장자가 .dnote면 즉시 [DocumentFormat.DNOTE] 반환 (magic 미검사, 빠른 경로)
     * 2. 확장자가 다르면 magic bytes 검증 진입
     *    - 실패 시 [InvalidDnoteFormatException] throw (Reason 포함)
     *    - 성공 시 [DocumentFormat.DNOTE] 반환
     *
     * 사용 예:
     * ```kotlin
     * val format = FormatDetector.detect("doc.dnote", inputStream)
     * // → DocumentFormat.DNOTE (확장자 신뢰)
     *
     * val format = FormatDetector.detect("doc.json", inputStream) // 실제로는 .dnote ZIP
     * // → DocumentFormat.DNOTE (magic 폴백으로 자동 복구)
     * ```
     *
     * @param filename 파일명 또는 path/URI (예: "doc.dnote", "/sdcard/x.json", "content://.../doc.dnote")
     * @param input magic 검사용 [InputStream]. 확장자가 .dnote면 사용되지 않음. 호출자가 close 책임.
     * @return [DocumentFormat.DNOTE] (정상)
     * @throws InvalidDnoteFormatException magic 검증 실패 시 (확장자가 .dnote가 아니고 magic도 .dnote가 아님)
     * @throws java.io.IOException 진정한 I/O 실패 시 (디스크 오류 등)
     */
    fun detect(filename: String, input: InputStream): DocumentFormat {
        if (detectByExtension(filename) == DocumentFormat.DNOTE) {
            return DocumentFormat.DNOTE
        }
        return detectByMagic(input)
    }

    /**
     * 확장자 기반 형식 감지 (I/O 없음).
     *
     * 마지막 '.' 이후 부분을 확장자로 간주하며, 대소문자를 무시합니다.
     * '/'를 포함하면 마지막 '/' 이후 부분만 사용합니다 (path/URI 지원).
     *
     * Edge case:
     * - 빈 문자열 → UNKNOWN
     * - "." 없음 → UNKNOWN
     * - dot로 시작 (".dnote") → UNKNOWN (hidden file 간주)
     * - dot로 끝 ("foo.") → UNKNOWN
     *
     * @param filename 파일명 또는 path/URI
     * @return 확장자가 [DnoteFormat.EXTENSION] (대소문자 무관) 이면 [DocumentFormat.DNOTE], 그 외 [DocumentFormat.UNKNOWN]
     */
    internal fun detectByExtension(filename: String): DocumentFormat {
        val basename = filename.substringAfterLast('/')
        val lastDot = basename.lastIndexOf('.')
        // hidden file (".dnote") 또는 확장자 없는 파일 ("foo.")은 UNKNOWN으로 간주
        if (lastDot <= 0 || lastDot == basename.length - 1) return DocumentFormat.UNKNOWN
        val ext = basename.substring(lastDot + 1)
        return if (ext.equals(DnoteFormat.EXTENSION, ignoreCase = true)) {
            DocumentFormat.DNOTE
        } else {
            DocumentFormat.UNKNOWN
        }
    }

    /**
     * Magic bytes 기반 형식 감지 (EPUB 방식).
     *
     * 절차:
     * 1. ZIP 로컬 헤더 (PK\x03\x04, 4 bytes) 검증
     * 2. 첫 entry 이름이 [DnoteFormat.MIMETYPE_ENTRY_NAME] ("mimetype") 인지 확인
     * 3. 첫 entry 내용이 [DnoteFormat.MIME_TYPE] 인지 확인 (UTF-8, 끝 개행 trim)
     *
     * 자원 관리:
     * - [input] 을 close 하지 않음 (호출자 책임)
     * - [ZipInputStream] 사용 시 [NoCloseInputStream] 으로 underlying 보호
     * - [ZipInputStream] 자체는 try-finally로 명시적 close
     *
     * @param input 검사할 [InputStream]. mark 미지원 시 자동 [BufferedInputStream] 래핑.
     * @return [DocumentFormat.DNOTE] (정상)
     * @throws InvalidDnoteFormatException 검증 실패 시 (Reason 포함)
     * @throws java.io.IOException 진정한 I/O 실패 시
     */
    internal fun detectByMagic(input: InputStream): DocumentFormat {
        val buffered: InputStream = if (input.markSupported()) {
            input
        } else {
            BufferedInputStream(input, MARK_LIMIT)
        }
        buffered.mark(MARK_LIMIT)

        // Step 1: ZIP 헤더 검증 (PK\x03\x04, 4 bytes)
        val header = ByteArray(4)
        val read = buffered.read(header)
        if (read < 4) {
            throw InvalidDnoteFormatException(InvalidDnoteFormatException.Reason.EMPTY_FILE)
        }
        if (!header.contentEquals(ZIP_LOCAL_HEADER)) {
            throw InvalidDnoteFormatException(InvalidDnoteFormatException.Reason.NOT_A_ZIP)
        }
        buffered.reset()

        // Step 2-3: ZipInputStream으로 첫 entry 검증
        // NoCloseInputStream으로 underlying stream 보호 (호출자 close 권한 유지)
        val zipIn = try {
            ZipInputStream(NoCloseInputStream(buffered))
        } catch (e: ZipException) {
            throw InvalidDnoteFormatException(
                InvalidDnoteFormatException.Reason.NOT_A_ZIP,
                cause = e
            )
        }

        try {
            val entry = try {
                zipIn.nextEntry
            } catch (e: ZipException) {
                throw InvalidDnoteFormatException(
                    InvalidDnoteFormatException.Reason.NOT_A_ZIP,
                    cause = e
                )
            } ?: throw InvalidDnoteFormatException(
                InvalidDnoteFormatException.Reason.MISSING_MIMETYPE_ENTRY
            )

            if (entry.name != DnoteFormat.MIMETYPE_ENTRY_NAME) {
                throw InvalidDnoteFormatException(
                    InvalidDnoteFormatException.Reason.MISSING_MIMETYPE_ENTRY
                )
            }

            val content = try {
                zipIn.readBytes().toString(Charsets.UTF_8).trimEnd('\n', '\r')
            } catch (e: ZipException) {
                throw InvalidDnoteFormatException(
                    InvalidDnoteFormatException.Reason.NOT_A_ZIP,
                    cause = e
                )
            }

            if (content != DnoteFormat.MIME_TYPE) {
                throw InvalidDnoteFormatException(
                    InvalidDnoteFormatException.Reason.MIMETYPE_CONTENT_MISMATCH
                )
            }

            return DocumentFormat.DNOTE
        } finally {
            // ZipInputStream만 close (NoCloseInputStream이 underlying buffered 보호)
            zipIn.close()
        }
    }
}

/**
 * 문서 형식 식별 결과.
 *
 * 향후 .docx 등 추가 시 enum 확장 (OCP 준수). 현재는 .dnote 단일 + UNKNOWN.
 *
 * - [DNOTE]: Docunote 독자 형식 (.dnote, ZIP 컨테이너)
 * - [UNKNOWN]: 식별되지 않은 형식
 */
enum class DocumentFormat {
    DNOTE,
    UNKNOWN
}
