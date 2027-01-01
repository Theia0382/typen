package com.starpiece.typen.document.storage.adapter.typen.serializer.typen.v3

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.StrokeBody
import com.starpiece.typen.document.StrokeLod
import com.starpiece.typen.document.CorruptedContainerException
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.StrokePoint
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream
import com.starpiece.typen.document.model.domain.body.ArrayStrokeLod
import com.starpiece.typen.document.model.StrokeLodFactory

/**
 * `.typen` 3.x 판 획 레코드 부호 — 손으로 쓴 바이트 리터럴과 비교하고(산식 재유도 없음), 손상 입력을 갈래마다 거부한다.
 *
 * 리터럴 해설(점 2 개 획 — (0, 0, 0.5, t 1000) → (3, −2, 1.0, t 1008)):
 * - 점 수 2 → `02`
 * - 첫 점: Δx 0 → zigzag 0 → `00`, Δy 0 → `00`, 필압 0.5f = `3F000000`, Δt 1000 → zigzag 2000 → varint `D0 0F`
 * - 둘째 점: Δx 3 → zigzag 6 → `06`, Δy −2 → zigzag 3 → `03`, 필압 1.0f = `3F800000`, Δt 8 → zigzag 16 → `10`
 */
class StrokeRecordCodecTest {

    private val body = StrokeBody(
        listOf(
            StrokePoint(x = Emu(0), y = Emu(0), pressure = 0.5f, timestamp = 1000),
            StrokePoint(x = Emu(3), y = Emu(-2), pressure = 1.0f, timestamp = 1008),
        )
    )

    private val bodyPayload = bytes(
        0x02,
        0x00, 0x00, 0x3F, 0x00, 0x00, 0x00, 0xD0, 0x0F,
        0x06, 0x03, 0x3F, 0x80, 0x00, 0x00, 0x10,
    )

    /** LOD — 같은 좌표, 필압 단계 128 · 255. */
    private val lod = ArrayStrokeLod(intArrayOf(0, 3), intArrayOf(0, -2), byteArrayOf(128.toByte(), 255.toByte()))

    private val lodPayload = bytes(0x02, 0x00, 0x00, 0x80, 0x06, 0x03, 0xFF)

    /** 레코드 하나("stroke-a")의 본문 항목 — 매직 `DNSB` · 판 1 · 수 1 · keyLen 8 · key · payloadLen 16 · payload. */
    private val bodyEntry = bytes(0x44, 0x4E, 0x53, 0x42, 0x01, 0x01, 0x08) +
        "stroke-a".toByteArray(Charsets.US_ASCII) + bytes(0x10) + bodyPayload

    @Test
    fun bodyPayload_matchesHandWrittenBytes_andDecodesBack() {
        val encoded = StrokeBodyCodec(VarInt()).encodePayload(body)

        assertThat(encoded).isEqualTo(bodyPayload)
        val decoded = StrokeBodyCodec(VarInt()).decodePayload(encoded, 0, encoded.size, "test")
        assertThat(decoded.points).containsExactlyElementsIn(body.points).inOrder()
    }

    @Test
    fun bodyPayload_keepsPressureBitsAndLongCoordinates() {
        val odd = StrokeBody(
            listOf(
                StrokePoint(x = Emu(Long.MAX_VALUE / 2), y = Emu(Long.MIN_VALUE / 2), pressure = Float.fromBits(0x3EAAAAAB), timestamp = 0),
                StrokePoint(x = Emu(-1), y = Emu(1), pressure = -0.0f, timestamp = -5),
            )
        )

        val encoded = StrokeBodyCodec(VarInt()).encodePayload(odd)
        val decoded = StrokeBodyCodec(VarInt()).decodePayload(encoded, 0, encoded.size, "test").points

        assertThat(decoded.map { it.x.value }).containsExactly(Long.MAX_VALUE / 2, -1L).inOrder()
        assertThat(decoded.map { it.y.value }).containsExactly(Long.MIN_VALUE / 2, 1L).inOrder()
        assertThat(decoded.map { it.pressure.toRawBits() }).containsExactly(0x3EAAAAAB, (-0.0f).toRawBits()).inOrder()
        assertThat(decoded.map { it.timestamp }).containsExactly(0L, -5L).inOrder()
    }

    @Test
    fun lodPayload_matchesHandWrittenBytes_andDecodesBack() {
        val encoded = StrokeLodCodec(VarInt()).encodePayload(lod)

        assertThat(encoded).isEqualTo(lodPayload)
        val decoded = StrokeLodCodec(VarInt()).decodePayload(encoded, 0, encoded.size, "test", StrokeLodFactory.create())
        assertThat(decoded.contentEquals(lod)).isTrue()
    }

    @Test
    fun entry_matchesHandWrittenBytes_andLocatesThePayload() {
        val encoded = RecordEntryCodec(VarInt()).encode(StrokeBodyCodec.MAGIC, listOf(RecordEntryCodec.Record("stroke-a", bodyPayload)))

        assertThat(encoded).isEqualTo(bodyEntry)
        val refs = RecordEntryCodec(VarInt()).decode(StrokeBodyCodec.MAGIC, encoded, "test")
        assertThat(refs.map { it.keyRaw }).containsExactly("stroke-a")
        assertThat(encoded.copyOfRange(refs[0].payloadOffset, refs[0].payloadOffset + refs[0].payloadLength))
            .isEqualTo(bodyPayload)
    }

    @Test
    fun entry_keepsRecordOrderAndBytes_forSeveralRecords() {
        val records = listOf(
            RecordEntryCodec.Record("stroke-b", bytes(0x01, 0x02)),
            RecordEntryCodec.Record("stroke-a", bytes(0x03)),
        )

        val encoded = RecordEntryCodec(VarInt()).encode(StrokeLodCodec.MAGIC, records)
        val refs = RecordEntryCodec(VarInt()).decode(StrokeLodCodec.MAGIC, encoded, "test")

        assertThat(refs.map { it.keyRaw }).containsExactly("stroke-b", "stroke-a").inOrder()
        assertThat(refs.map { encoded.copyOfRange(it.payloadOffset, it.payloadOffset + it.payloadLength).toList() })
            .containsExactly(listOf<Byte>(1, 2), listOf<Byte>(3)).inOrder()
    }

    @Test
    fun entry_rejectsWrongMagic() {
        assertCorrupted("레코드 항목의 머리가 맞지 않습니다") { RecordEntryCodec(VarInt()).decode(StrokeLodCodec.MAGIC, bodyEntry, "test") }
    }

    @Test
    fun entry_rejectsUnknownVersion() {
        val versionTwo = bodyEntry.copyOf().also { it[4] = 0x02 }
        assertCorrupted("알 수 없는 레코드 부호 판입니다") { RecordEntryCodec(VarInt()).decode(StrokeBodyCodec.MAGIC, versionTwo, "test") }
    }

    @Test
    fun entry_rejectsLengthBeyondTheEntry() {
        val longKey = bodyEntry.copyOf().also { it[6] = 0x7F }
        assertCorrupted("길이가 항목을 넘습니다 (length=127)") { RecordEntryCodec(VarInt()).decode(StrokeBodyCodec.MAGIC, longKey, "test") }
    }

    @Test
    fun entry_rejectsTrailingBytes() {
        assertCorrupted("레코드 항목 끝에 남는 바이트가 있습니다") {
            RecordEntryCodec(VarInt()).decode(StrokeBodyCodec.MAGIC, bodyEntry + bytes(0x00), "test")
        }
    }

    @Test
    fun entry_rejectsACountTheEntryCannotHold() {
        // 레코드 수 127 — 머리 뒤 26 바이트에는 레코드(최소 2 바이트)가 13 개까지만 들어간다. 개수를 읽는 자리에서 거부해야
        // 그 수만큼 목록을 잡지 않는다(뒤 레코드를 읽다 잘림으로 끝나는 것과 구별한다).
        val manyRecords = bodyEntry.copyOf().also { it[5] = 0x7F }
        assertCorrupted("개수가 항목을 넘습니다 (count=127)") { RecordEntryCodec(VarInt()).decode(StrokeBodyCodec.MAGIC, manyRecords, "test") }
    }

    @Test
    fun entry_rejectsTwoRecordsWithTheSameKey() {
        val duplicate = RecordEntryCodec(VarInt()).encode(
            StrokeBodyCodec.MAGIC,
            listOf(RecordEntryCodec.Record("stroke-a", bytes(0x00)), RecordEntryCodec.Record("stroke-a", bytes(0x00))),
        )
        assertCorrupted("같은 획 키의 레코드가 둘입니다") { RecordEntryCodec(VarInt()).decode(StrokeBodyCodec.MAGIC, duplicate, "test") }
    }

    @Test
    fun bodyPayload_rejectsTruncationAndTrailingBytes() {
        // 배열은 16 바이트 그대로 두고 구간만 15 바이트로 — 구간 끝을 넘어 읽지 않아야 잘림으로 거부된다.
        assertCorrupted("항목이 잘려 있습니다") { StrokeBodyCodec(VarInt()).decodePayload(bodyPayload, 0, bodyPayload.size - 1, "test") }
        val trailing = bodyPayload + bytes(0x00)
        assertCorrupted("획 원본 레코드 끝에 남는 바이트가 있습니다") {
            StrokeBodyCodec(VarInt()).decodePayload(trailing, 0, trailing.size, "test")
        }
    }

    @Test
    fun lodPayload_rejectsACoordinateBeyondInt() {
        // 점 1 개, Δx = 2^31 → zigzag 2^32 → varint 80 80 80 80 10, Δy 0, 필압 0.
        val beyond = bytes(0x01, 0x80, 0x80, 0x80, 0x80, 0x10, 0x00, 0x00)
        assertCorrupted("획 LOD 좌표가 Int 범위를 넘습니다") { StrokeLodCodec(VarInt()).decodePayload(beyond, 0, beyond.size, "test", StrokeLodFactory.create()) }
    }

    @Test
    fun varint_keepsTheFull64Bits_andRejectsBitsBeyond() {
        // Long.MIN_VALUE → zigzag 2^64 − 1 → 7 bit 씩 9 바이트 FF 와 마지막 바이트 01(64 번째 비트 하나).
        val largest = bytes(0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0x01)
        val written = ByteArrayOutputStream().also { VarInt().writeSigned(it, Long.MIN_VALUE) }.toByteArray()
        assertThat(written).isEqualTo(largest)
        assertThat(VarInt.Reader(largest, 0, largest.size, "test").readSigned()).isEqualTo(Long.MIN_VALUE)

        // 마지막 바이트가 65 번째 비트를 싣는 경우, 마지막 바이트 뒤에도 이어지는 경우.
        val extraBit = largest.copyOf().also { it[9] = 0x02 }
        assertCorrupted("varint 가 64 bit 를 넘습니다") { VarInt.Reader(extraBit, 0, extraBit.size, "test").readSigned() }
        val continued = largest.copyOf().also { it[9] = 0x81.toByte() } + bytes(0x00)
        assertCorrupted("varint 가 64 bit 를 넘습니다") { VarInt.Reader(continued, 0, continued.size, "test").readSigned() }
    }

    @Test
    fun entryNames_followTheFormat() {
        val pageId = PageId("p-1")

        assertThat(TypenV3Entries().pageStrokes(pageId)).isEqualTo("pages/p-1/strokes")
        assertThat(TypenV3Entries().pageLod(pageId)).isEqualTo("pages/p-1/lod")
        assertThat(TypenV3Entries().imageLod("media/img-abc.jpg")).isEqualTo("lod/img-abc.jpg.webp")
        assertThat(TypenV3Entries().imageLod("media/img-abc.png")).isNotEqualTo(TypenV3Entries().imageLod("media/img-abc.jpg"))
        assertThrows(IllegalArgumentException::class.java) { TypenV3Entries().imageLod("img-abc.jpg") }
    }

    /** [block] 이 [reason] 갈래의 손상으로 거부되는가 — 문구로 갈래를 가려, 다른 갈래가 우연히 던져 통과하지 않게 한다. */
    private fun assertCorrupted(reason: String, block: () -> Unit) {
        val thrown = assertThrows(CorruptedContainerException::class.java) { block() }
        assertThat(thrown).hasMessageThat().contains(reason)
    }

    private fun bytes(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }
}
