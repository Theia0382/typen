package com.starpiece.typen.document.storage.adapter.typen.serializer.typen

import com.starpiece.typen.document.FormatDetector
import com.starpiece.typen.document.InvalidTypenFormatException
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.io.NoCloseInputStream
import java.io.BufferedInputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

/**
 * [FormatDetector] 의 구현 — 상태가 없다. 직렬화기의 읽기가 안에서 만들어 쓰고, Library 의 가져오기 검사 · 스테이징 복사는 DI 가
 * 만든 것을 받는다.
 */
class DefaultFormatDetector : FormatDetector {

 override val headProbeSize: Int get() = HEAD_PROBE_SIZE

 override fun verifyMagic(input: InputStream) {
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
 throw InvalidTypenFormatException(InvalidTypenFormatException.Reason.EMPTY_FILE)
 }
 if (!header.contentEquals(ZIP_LOCAL_HEADER)) {
 throw InvalidTypenFormatException(InvalidTypenFormatException.Reason.NOT_A_ZIP)
 }
 buffered.reset()

 // Step 2: ZipInputStream으로 첫 entry 검증
 // NoCloseInputStream으로 underlying stream 보호 (호출자 close 권한 유지)
 val zipIn = try {
 ZipInputStream(NoCloseInputStream(buffered))
 } catch (e: ZipException) {
 throw InvalidTypenFormatException(
 InvalidTypenFormatException.Reason.NOT_A_ZIP,
 cause = e
 )
 }

 try {
 val entry = try {
 zipIn.nextEntry
 } catch (e: ZipException) {
 throw InvalidTypenFormatException(
 InvalidTypenFormatException.Reason.NOT_A_ZIP,
 cause = e
 )
 } ?: throw InvalidTypenFormatException(
 InvalidTypenFormatException.Reason.MISSING_MIMETYPE_ENTRY
 )

 try {
 verifyFirstEntry(entry, zipIn)
 } catch (e: ZipException) {
 throw InvalidTypenFormatException(
 InvalidTypenFormatException.Reason.NOT_A_ZIP,
 cause = e
 )
 }
 } finally {
 // ZipInputStream만 close (NoCloseInputStream이 underlying buffered 보호)
 zipIn.close()
 }
 }

 override fun verifyHead(head: ByteArray, length: Int, ended: Boolean) {
 if (length < ZIP_LOCAL_HEADER.size) {
 if (ended) throw InvalidTypenFormatException(InvalidTypenFormatException.Reason.EMPTY_FILE)
 return
 }
 for (i in ZIP_LOCAL_HEADER.indices) {
 if (head[i] != ZIP_LOCAL_HEADER[i]) {
 throw InvalidTypenFormatException(InvalidTypenFormatException.Reason.NOT_A_ZIP)
 }
 }
 if (length < LOCAL_HEADER_FIXED_SIZE) return
 val nameLength = (head[LOCAL_HEADER_NAME_LENGTH_OFFSET].toInt() and 0xFF) or
 ((head[LOCAL_HEADER_NAME_LENGTH_OFFSET + 1].toInt() and 0xFF) shl 8)
 if (nameLength != MIMETYPE_NAME_BYTES.size) {
 throw InvalidTypenFormatException(InvalidTypenFormatException.Reason.MISSING_MIMETYPE_ENTRY)
 }
 val available = minOf(length - LOCAL_HEADER_FIXED_SIZE, nameLength)
 for (i in 0 until available) {
 if (head[LOCAL_HEADER_FIXED_SIZE + i] != MIMETYPE_NAME_BYTES[i]) {
 throw InvalidTypenFormatException(InvalidTypenFormatException.Reason.MISSING_MIMETYPE_ENTRY)
 }
 }
 }

 override fun verifyFirstEntry(entry: ZipEntry, zipIn: ZipInputStream): ByteArray {
 if (entry.name != TypenFormat.MIMETYPE_ENTRY_NAME) {
 throw InvalidTypenFormatException(InvalidTypenFormatException.Reason.MISSING_MIMETYPE_ENTRY)
 }
 val buffer = ByteArray(MIMETYPE_READ_LIMIT + 1)
 var count = 0
 while (count < buffer.size) {
 val read = zipIn.read(buffer, count, buffer.size - count)
 if (read < 0) break
 count += read
 }
 if (count > MIMETYPE_READ_LIMIT) {
 throw InvalidTypenFormatException(InvalidTypenFormatException.Reason.MIMETYPE_CONTENT_MISMATCH)
 }
 val content = buffer.copyOf(count)
 if (content.toString(Charsets.UTF_8).trimEnd('\n', '\r') != TypenFormat.MIME_TYPE) {
 throw InvalidTypenFormatException(InvalidTypenFormatException.Reason.MIMETYPE_CONTENT_MISMATCH)
 }
 return content
 }

 companion object {
 /** mark/reset 버퍼 크기 (ZIP 로컬 헤더 4 bytes 검증용 여유 공간) */
 private const val MARK_LIMIT: Int = 1024

 /** ZIP 로컬 파일 헤더 시그니처 (PK\x03\x04) */
 private val ZIP_LOCAL_HEADER: ByteArray = byteArrayOf(0x50, 0x4B, 0x03, 0x04)

 /** ZIP 로컬 파일 헤더의 고정 부분 길이 — 이름은 그 뒤에 온다. */
 private const val LOCAL_HEADER_FIXED_SIZE: Int = 30

 /** 로컬 파일 헤더 안 이름 길이(little-endian 2 바이트)의 위치. */
 private const val LOCAL_HEADER_NAME_LENGTH_OFFSET: Int = 26

 /** 첫 항목 이름(`mimetype`)의 바이트. */
 private val MIMETYPE_NAME_BYTES: ByteArray = TypenFormat.MIMETYPE_ENTRY_NAME.toByteArray(Charsets.UTF_8)

 /**
 * mimetype 항목 내용을 읽는 최대 바이트 — vendor MIME 길이 + 개행 여유(CR LF). 내용이 이보다 길면 MIME 문자열과 같을 수
 * 없으므로 더 읽지 않고 내용 불일치로 판정한다.
 */
 internal val MIMETYPE_READ_LIMIT: Int = TypenFormat.MIME_TYPE.toByteArray(Charsets.UTF_8).size + 2

 /** [verifyHead] 가 첫 항목 이름까지 판정하는 데 필요한 앞부분 길이 — 로컬 헤더 고정부 + `mimetype` 이름. */
 val HEAD_PROBE_SIZE: Int = LOCAL_HEADER_FIXED_SIZE + MIMETYPE_NAME_BYTES.size
 }
}
