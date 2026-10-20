package com.starpiece.docunote.data.serializer.dnote

import com.starpiece.docunote.data.serializer.dnote.io.NoCloseInputStream
import com.starpiece.docunote.domain.exception.InvalidDnoteFormatException
import java.io.BufferedInputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

/**
 * .dnote 형식 식별 — ZIP 로컬 헤더 서명 · 첫 항목 이름 · mimetype 내용(magic bytes, EPUB 방식) 검사 (Stateless object).
 *
 * 파일 이름 · 확장자는 보지 않는다 — 식별 문맥(Import 의 스테이징 파일 · 3.x 판 열기)은 이름을 믿지 않는다.
 *
 * 본 object는 형식 식별만 수행하며,
 * 직렬화/역직렬화는 [com.starpiece.docunote.data.serializer.dnote] 패키지의
 * `DnoteDocumentSerializer` 책임입니다.
 *
 * 첫 항목 판정은 [verifyFirstEntry] 한 지점이다 — 이름을 내용보다 먼저 보고, mimetype 내용은 판정에 필요한
 * 만큼([MIMETYPE_READ_LIMIT])만 읽는다. [verifyMagic] 과 2.x reader 가 함께 쓴다.
 *
 * 자원 관리 계약:
 * - 받은 [InputStream] 을 close 하지 않음 (호출자 책임)
 * - 내부적으로 [BufferedInputStream] 으로 자동 래핑하므로 호출자는 mark 지원 여부 신경 X
 *
 * 예외 정책:
 * - 검사 실패는 [InvalidDnoteFormatException] (Reason 포함)
 * - 진정한 I/O 실패 (디스크 오류 등) 는 [java.io.IOException] 그대로 전파
 */
object FormatDetector {

 /** mark/reset 버퍼 크기 (ZIP 로컬 헤더 4 bytes 검증용 여유 공간) */
 private const val MARK_LIMIT: Int = 1024

 /** ZIP 로컬 파일 헤더 시그니처 (PK\x03\x04) */
 private val ZIP_LOCAL_HEADER: ByteArray = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

 /** ZIP 로컬 파일 헤더의 고정 부분 길이 — 이름은 그 뒤에 온다. */
 private const val LOCAL_HEADER_FIXED_SIZE: Int = 30

 /** 로컬 파일 헤더 안 이름 길이(little-endian 2 바이트)의 위치. */
 private const val LOCAL_HEADER_NAME_LENGTH_OFFSET: Int = 26

 /** 첫 항목 이름(`mimetype`)의 바이트. */
 private val MIMETYPE_NAME_BYTES: ByteArray = DnoteFormat.MIMETYPE_ENTRY_NAME.toByteArray(Charsets.UTF_8)

 /**
 * mimetype 항목 내용을 읽는 최대 바이트 — vendor MIME 길이 + 개행 여유(CR LF). 내용이 이보다 길면 MIME 문자열과 같을 수
 * 없으므로 더 읽지 않고 내용 불일치로 판정한다.
 */
 internal val MIMETYPE_READ_LIMIT: Int = DnoteFormat.MIME_TYPE.toByteArray(Charsets.UTF_8).size + 2

 /** [verifyHead] 가 첫 항목 이름까지 판정하는 데 필요한 앞부분 길이 — 로컬 헤더 고정부 + `mimetype` 이름. */
 internal val HEAD_PROBE_SIZE: Int = LOCAL_HEADER_FIXED_SIZE + MIMETYPE_NAME_BYTES.size

 /**
 * Magic bytes 검사 (EPUB 방식).
 *
 * 절차:
 * 1. ZIP 로컬 헤더 (PK\x03\x04, 4 bytes) 검증
 * 2. 첫 entry 를 [verifyFirstEntry] 로 판정 — 이름이 [DnoteFormat.MIMETYPE_ENTRY_NAME] 인지 먼저, 그다음 내용이
 *    [DnoteFormat.MIME_TYPE] 인지 (UTF-8, 끝 개행 trim, [MIMETYPE_READ_LIMIT] 바이트까지만 읽음)
 *
 * 자원 관리:
 * - [input] 을 close 하지 않음 (호출자 책임)
 * - [ZipInputStream] 사용 시 [NoCloseInputStream] 으로 underlying 보호
 * - [ZipInputStream] 자체는 try-finally로 명시적 close
 *
 * Import 게이트([DnoteImportInspector])와 3.x 판 reader([com.starpiece.docunote.data.serializer.dnote.v3.DnoteV3Reader])가
 * 본 메서드로 mimetype 을 검증하고, 2.x 순차 reader([com.starpiece.docunote.data.serializer.dnote.v2.DnoteV2Reader])는
 * 항목을 읽으며 [verifyFirstEntry] 로 같은 판정을 한다 — 로컬 헤더 서명 값 검사는 본 메서드만 한다.
 *
 * @param input 검사할 [InputStream]. mark 미지원 시 자동 [BufferedInputStream] 래핑.
 * @throws InvalidDnoteFormatException 검증 실패 시 (Reason 포함)
 * @throws java.io.IOException 진정한 I/O 실패 시
 */
 internal fun verifyMagic(input: InputStream) {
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

 // Step 2: ZipInputStream으로 첫 entry 검증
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

 try {
 verifyFirstEntry(entry, zipIn)
 } catch (e: ZipException) {
 throw InvalidDnoteFormatException(
 InvalidDnoteFormatException.Reason.NOT_A_ZIP,
 cause = e
 )
 }
 } finally {
 // ZipInputStream만 close (NoCloseInputStream이 underlying buffered 보호)
 zipIn.close()
 }
 }

 /**
 * 스테이징 복사가 받은 앞부분 [head] 의 첫 [length] 바이트로 ZIP 로컬 헤더 서명과 첫 항목 이름을 검사한다 — 입력을 끝까지
 * 복사하기 전에 `.dnote` 가 아닌 입력을 거부하는 조기 판정. 판정 reason 은 같은 입력에 대한 [verifyMagic] 과 같다.
 *
 * - 서명(앞 4 바이트)이 다르면 거부한다. 4 바이트를 받기 전에 입력이 끝났으면([ended]) 빈 파일로 거부한다
 * - 로컬 헤더의 이름 길이 · 이름이 `mimetype` 이 아니면 거부한다 — 이름까지 아직 받지 못했으면(길이 < [HEAD_PROBE_SIZE])
 *   받은 데까지만 보고 통과시킨다. 나머지(첫 항목 내용)는 복사 뒤 [verifyMagic] 이 한다
 *
 * @param head 앞부분 버퍼.
 * @param length [head] 에서 유효한 바이트 수.
 * @param ended 입력이 [length] 바이트에서 끝났는가.
 * @throws InvalidDnoteFormatException 서명 불일치(`NOT_A_ZIP`) · 4 바이트 미만으로 끝남(`EMPTY_FILE`) · 첫 이름이 mimetype 아님
 *   (`MISSING_MIMETYPE_ENTRY`)
 */
 internal fun verifyHead(head: ByteArray, length: Int, ended: Boolean) {
 if (length < ZIP_LOCAL_HEADER.size) {
 if (ended) throw InvalidDnoteFormatException(InvalidDnoteFormatException.Reason.EMPTY_FILE)
 return
 }
 for (i in ZIP_LOCAL_HEADER.indices) {
 if (head[i] != ZIP_LOCAL_HEADER[i]) {
 throw InvalidDnoteFormatException(InvalidDnoteFormatException.Reason.NOT_A_ZIP)
 }
 }
 if (length < LOCAL_HEADER_FIXED_SIZE) return
 val nameLength = (head[LOCAL_HEADER_NAME_LENGTH_OFFSET].toInt() and 0xFF) or
 ((head[LOCAL_HEADER_NAME_LENGTH_OFFSET + 1].toInt() and 0xFF) shl 8)
 if (nameLength != MIMETYPE_NAME_BYTES.size) {
 throw InvalidDnoteFormatException(InvalidDnoteFormatException.Reason.MISSING_MIMETYPE_ENTRY)
 }
 val available = minOf(length - LOCAL_HEADER_FIXED_SIZE, nameLength)
 for (i in 0 until available) {
 if (head[LOCAL_HEADER_FIXED_SIZE + i] != MIMETYPE_NAME_BYTES[i]) {
 throw InvalidDnoteFormatException(InvalidDnoteFormatException.Reason.MISSING_MIMETYPE_ENTRY)
 }
 }
 }

 /**
 * 첫 항목 [entry] 가 mimetype 인지 이름부터 보고, 내용을 [MIMETYPE_READ_LIMIT] + 1 바이트까지만 읽어 판정한다 — 첫 항목이
 * 크거나 이름이 틀린 입력을 끝까지 읽기 전에 거부한다.
 *
 * @param entry [zipIn] 이 방금 연 첫 항목.
 * @param zipIn 첫 항목에 놓인 스트림 — 내용을 최대 [MIMETYPE_READ_LIMIT] + 1 바이트 소비한다.
 * @return 읽은 mimetype 내용 바이트(판정을 통과했으면 [MIMETYPE_READ_LIMIT] 이하).
 * @throws InvalidDnoteFormatException 이름이 mimetype 아님(`MISSING_MIMETYPE_ENTRY`) · 내용 불일치(`MIMETYPE_CONTENT_MISMATCH`)
 * @throws ZipException 항목 데이터를 풀지 못한 경우 — 호출자가 자기 문맥의 예외로 바꾼다
 */
 internal fun verifyFirstEntry(entry: ZipEntry, zipIn: ZipInputStream): ByteArray {
 if (entry.name != DnoteFormat.MIMETYPE_ENTRY_NAME) {
 throw InvalidDnoteFormatException(InvalidDnoteFormatException.Reason.MISSING_MIMETYPE_ENTRY)
 }
 val buffer = ByteArray(MIMETYPE_READ_LIMIT + 1)
 var count = 0
 while (count < buffer.size) {
 val read = zipIn.read(buffer, count, buffer.size - count)
 if (read < 0) break
 count += read
 }
 if (count > MIMETYPE_READ_LIMIT) {
 throw InvalidDnoteFormatException(InvalidDnoteFormatException.Reason.MIMETYPE_CONTENT_MISMATCH)
 }
 val content = buffer.copyOf(count)
 if (content.toString(Charsets.UTF_8).trimEnd('\n', '\r') != DnoteFormat.MIME_TYPE) {
 throw InvalidDnoteFormatException(InvalidDnoteFormatException.Reason.MIMETYPE_CONTENT_MISMATCH)
 }
 return content
 }
}
