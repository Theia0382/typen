package com.starpiece.docunote.data.preferences

import androidx.datastore.core.CorruptionException
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

/**
 * [UserPreferencesSerializer] 의 읽기·쓰기·손상 처리를 검사한다. 오라클은 독립 리터럴(JSON
 * 문자열)이며 [UserPreferencesSerializer] 내부 로직을 재유도하지 않는다.
 */
class UserPreferencesSerializerTest {

    private val json = Json {
        prettyPrint = false
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val serializer = UserPreferencesSerializer(json)

    @Test
    fun writesCompactJsonAndReadsTheSameRecordBack() = runBlocking {
        val record = UserPreferencesRecord(recentColors = listOf(0x1A5E9C))
        val output = ByteArrayOutputStream()

        serializer.writeTo(record, output)

        // 기본값 필드도 적힌다(`encodeDefaults`) — 앱 기본 페이지 배열 축의 초기값 "vertical" · 회전 스냅 초기값 켬.
        assertThat(output.toString(StandardCharsets.UTF_8.name()))
            .isEqualTo("{\"recentColors\":[1728156],\"defaultPageFlowAxis\":\"vertical\",\"rotationSnapEnabled\":true}")
        assertThat(serializer.readFrom(ByteArrayInputStream(output.toByteArray())))
            .isEqualTo(record)
    }

    @Test
    fun readsRecordAndIgnoresUnknownFields() = runBlocking {
        val bytes = "{\"recentColors\":[1728156],\"futureKey\":1}"
            .toByteArray(StandardCharsets.UTF_8)

        val record = serializer.readFrom(ByteArrayInputStream(bytes))

        assertThat(record.recentColors).isEqualTo(listOf(1728156))
    }

    /** 회전 스냅 필드가 없는 옛 앱의 파일 — 켬으로 읽는다. */
    @Test
    fun missingRotationSnapField_readsEnabled() = runBlocking {
        val bytes = "{\"recentColors\":[],\"defaultPageFlowAxis\":\"vertical\"}"
            .toByteArray(StandardCharsets.UTF_8)

        val record = serializer.readFrom(ByteArrayInputStream(bytes))

        assertThat(record.rotationSnapEnabled).isTrue()
    }

    @Test
    fun rotationSnapDisabled_roundTrips() = runBlocking {
        val output = ByteArrayOutputStream()

        serializer.writeTo(UserPreferencesRecord(rotationSnapEnabled = false), output)

        assertThat(output.toString(StandardCharsets.UTF_8.name())).contains("\"rotationSnapEnabled\":false")
        assertThat(serializer.readFrom(ByteArrayInputStream(output.toByteArray())).rotationSnapEnabled).isFalse()
    }

    @Test
    fun throwsCorruptionExceptionOnUnparseableBytes() {
        val truncated = "{\"recentColors\":".toByteArray(StandardCharsets.UTF_8)
        val empty = ByteArray(0)

        assertThrows(CorruptionException::class.java) {
            runBlocking { serializer.readFrom(ByteArrayInputStream(truncated)) }
        }
        assertThrows(CorruptionException::class.java) {
            runBlocking { serializer.readFrom(ByteArrayInputStream(empty)) }
        }
    }
}
