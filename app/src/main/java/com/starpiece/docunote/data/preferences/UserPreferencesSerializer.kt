package com.starpiece.docunote.data.preferences

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.Serializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets

/**
 * [UserPreferencesRecord] 를 UTF-8 JSON 으로 읽고 쓰는 typed DataStore [Serializer] 다.
 *
 * [json] 은 호출자가 주입한다 — 소형 단일 레코드 요구가 저장 실패 마커·복구 스냅샷 meta 와
 * 같아 그 두 소비자가 이미 쓰는 `Json` 설정을 재사용하는 것을 전제한다(별도 인스턴스를
 * 신설하지 않는다).
 *
 * # 손상 처리
 *
 * 디코드 실패(비 JSON · 역직렬화 스키마 불일치)는 [readFrom] 이 [CorruptionException] 으로
 * 감싸 던진다 — DataStore 는 이 예외를 잡아 손상 처리 핸들러(교체)로 넘긴다. 그 외의
 * 예외(디스크 I/O 등)는 감싸지 않고 그대로 전파한다 — 그것은 데이터 손상이 아니라 파일
 * 시스템 실패이기 때문이다.
 */
class UserPreferencesSerializer(private val json: Json) : Serializer<UserPreferencesRecord> {

    override val defaultValue: UserPreferencesRecord = UserPreferencesRecord()

    override suspend fun readFrom(input: InputStream): UserPreferencesRecord {
        val bytes = input.readBytes()
        if (bytes.isEmpty()) {
            throw CorruptionException("사용자 설정 파일이 비어 있다")
        }
        return try {
            json.decodeFromString(
                UserPreferencesRecord.serializer(),
                bytes.toString(StandardCharsets.UTF_8),
            )
        } catch (e: SerializationException) {
            throw CorruptionException("사용자 설정 파일을 역직렬화할 수 없다", e)
        } catch (e: IllegalArgumentException) {
            throw CorruptionException("사용자 설정 파일을 역직렬화할 수 없다", e)
        }
    }

    override suspend fun writeTo(t: UserPreferencesRecord, output: OutputStream) {
        output.write(json.encodeToString(UserPreferencesRecord.serializer(), t).toByteArray(StandardCharsets.UTF_8))
    }
}
