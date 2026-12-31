package com.starpiece.typen.document.storage.adapter.typen.serializer.typen.v3

import com.starpiece.typen.document.CorruptedContainerException
import java.io.ByteArrayOutputStream

/**
 * `.typen` 3.x 판의 레코드 항목(획 본문 · 획 LOD) 공통 틀 — 머리 다음에 레코드가 순서대로 온다.
 *
 * ```
 * 항목   = 매직 4 B (ASCII) · 부호 판 1 B · 레코드 수 varint · 레코드 × 수
 * 레코드 = keyLen varint · key UTF-8 · payloadLen varint · payload
 * ```
 *
 * 레코드 하나가 획 하나이고, payload 는 항목 종류마다 다르다([StrokeBodyCodec] · [StrokeLodCodec]). 레코드는 앞뒤 레코드와
 * 무관하게 바이트를 그대로 옮길 수 있다 — 저장이 다른 페이지 항목의 레코드를 해석 없이 옮겨 쓴다.
 */
internal class RecordEntryCodec(private val varInt: VarInt) {

    /** 레코드 하나 — 획 원본 키 이름과 payload. */
    class Record(val keyRaw: String, val payload: ByteArray)

    /** 해석한 레코드 하나의 위치 — payload 는 항목 바이트의 [payloadOffset] 부터 [payloadLength] 바이트다. */
    class RecordRef(val keyRaw: String, val payloadOffset: Int, val payloadLength: Int)

    /** [magic] 머리와 [records] 로 항목 바이트를 만든다. */
    fun encode(magic: String, records: List<Record>): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(magicBytes(magic))
        out.write(VERSION)
        varInt.writeUnsigned(out, records.size.toLong())
        for (record in records) {
            val key = record.keyRaw.toByteArray(Charsets.UTF_8)
            varInt.writeUnsigned(out, key.size.toLong())
            out.write(key)
            varInt.writeUnsigned(out, record.payload.size.toLong())
            out.write(record.payload)
        }
        return out.toByteArray()
    }

    /**
     * 항목 바이트를 레코드 위치 목록으로 해석한다. payload 는 해석하지 않는다.
     *
     * @param entryName 오류 문구에 쓸 항목 이름.
     * @throws CorruptedContainerException 매직 · 판 불일치, 길이 초과, 남는 바이트, 같은 키 이름의 레코드가 둘인 경우.
     */
    fun decode(magic: String, bytes: ByteArray, entryName: String): List<RecordRef> {
        val reader = VarInt.Reader(bytes, 0, bytes.size, entryName)
        val expectedMagic = magicBytes(magic)
        if (bytes.size < expectedMagic.size + 1 || !expectedMagic.indices.all { bytes[it] == expectedMagic[it] }) {
            throw CorruptedContainerException("레코드 항목의 머리가 맞지 않습니다 (entry=$entryName)")
        }
        reader.position = expectedMagic.size
        val version = reader.readByte()
        if (version != VERSION) {
            throw CorruptedContainerException("알 수 없는 레코드 부호 판입니다 (entry=$entryName, version=$version)")
        }
        val count = reader.readCount(minBytesPerItem = MIN_RECORD_BYTES)
        val refs = ArrayList<RecordRef>(count)
        val seen = HashSet<String>(count)
        repeat(count) {
            val keyLength = reader.readLength()
            val keyRaw = String(bytes, reader.position, keyLength, Charsets.UTF_8)
            reader.skip(keyLength)
            if (!seen.add(keyRaw)) {
                throw CorruptedContainerException("같은 획 키의 레코드가 둘입니다 (entry=$entryName, key=$keyRaw)")
            }
            val payloadLength = reader.readLength()
            refs += RecordRef(keyRaw, reader.position, payloadLength)
            reader.skip(payloadLength)
        }
        if (reader.position != bytes.size) {
            throw CorruptedContainerException("레코드 항목 끝에 남는 바이트가 있습니다 (entry=$entryName)")
        }
        return refs
    }

    private fun magicBytes(magic: String): ByteArray {
        val bytes = magic.toByteArray(Charsets.US_ASCII)
        require(bytes.size == MAGIC_LENGTH) { "magic must be $MAGIC_LENGTH ASCII bytes: $magic" }
        return bytes
    }

    companion object {
        /** 지금 쓰는 부호 판. reader 는 이 밖의 판을 손상으로 거부한다. */
        const val VERSION: Int = 1

        private const val MAGIC_LENGTH = 4

        /** 레코드 하나의 최소 바이트 — keyLen 1 · payloadLen 1. */
        private const val MIN_RECORD_BYTES = 2
    }
}
