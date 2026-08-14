package com.starpiece.docunote.data.library

import android.content.Context
import android.util.Log
import com.starpiece.docunote.data.file.FileManager
import com.starpiece.docunote.domain.library.repository.SaveFailureRecord
import com.starpiece.docunote.domain.library.repository.SaveFailureStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * [SaveFailureStore] 의 마커 파일 기반 구현 (확정 방침 P4).
 *
 * `filesDir/library/{itemId}.dnote.savefail` 소형 JSON 파일에 실패 시각 + 원인 한 줄만
 * 기록한다 — 문서 본문은 어떤 형태로도 담지 않는다(D5-A 경계). 실패 스냅샷 보존(검증 우회
 * 직렬화·복구 UX)은 이 스토어의 책임 밖이다.
 *
 * # 스캔 비오염
 *
 * 자가 복구 스캔([com.starpiece.docunote.data.library.index.LibraryIndexStore.rebuildFromScan])
 * 은 `.dnote` 확장자로 끝나는 파일만 필터한다. 본 마커의 파일명은 `.dnote.savefail` 로 끝나
 * `.dnote` 로 끝나지 않으므로 스캔 대상에서 자연히 제외된다 — 인덱스 재구성이 마커를 소거하지도,
 * 오염시키지도 않는다.
 *
 * # Atomic Write
 *
 * [record] 는 [FileManager.writeAtomic] 을 재사용한다(atomic 정책은 그 계약에 봉인되어 있다).
 * [get] / [clear] 는 소형 단일 파일의 읽기/삭제라 원자성 요구가 없어 직접 [File] API 를 쓴다 —
 * `LibraryIndexStore.load()` 가 같은 이유로 읽기에 raw File 을 쓰는 선례와 동형이다.
 *
 * @property context `filesDir` 접근용 Application Context
 * @property fileManager atomic write 위임 대상([FileManager.writeAtomic])
 * @property json 마커 페이로드 직렬화용 Json
 */
class MarkerFileSaveFailureStore(
    private val context: Context,
    private val fileManager: FileManager,
    private val json: Json,
) : SaveFailureStore {

    private companion object {
        private const val TAG = "MarkerFileSaveFailureStore"

        /** 마커 파일 접미사 — `.dnote` 로 끝나지 않아 인덱스 스캔 필터를 자연히 벗어난다. */
        private const val MARKER_SUFFIX = ".dnote.savefail"

        /** 마커 파일 디렉토리 이름 — .dnote 본문과 동일 디렉토리(`filesDir/library`). */
        private const val LIBRARY_DIR_NAME = "library"
    }

    private fun markerFile(itemId: String): File =
        File(File(context.filesDir, LIBRARY_DIR_NAME), "$itemId$MARKER_SUFFIX")

    override suspend fun record(itemId: String, record: SaveFailureRecord) {
        val payload = json.encodeToString(
            SaveFailureMarkerPayload.serializer(),
            SaveFailureMarkerPayload(failedAt = record.failedAt, reason = record.reason),
        )
        fileManager.writeAtomic(markerFile(itemId).absolutePath) { output ->
            output.write(payload.toByteArray(Charsets.UTF_8))
        }
    }

    override suspend fun clear(itemId: String): Unit = withContext(Dispatchers.IO) {
        val file = markerFile(itemId)
        if (file.exists() && !file.delete()) {
            Log.w(TAG, "Failed to delete save-failure marker: ${file.absolutePath}")
        }
    }

    override suspend fun get(itemId: String): SaveFailureRecord? = withContext(Dispatchers.IO) {
        val file = markerFile(itemId)
        if (!file.exists()) return@withContext null

        try {
            val text = file.readText(Charsets.UTF_8)
            val payload = json.decodeFromString(SaveFailureMarkerPayload.serializer(), text)
            SaveFailureRecord(failedAt = payload.failedAt, reason = payload.reason)
        } catch (e: kotlinx.serialization.SerializationException) {
            Log.w(TAG, "Corrupted save-failure marker, treating as absent: ${file.absolutePath}", e)
            null
        } catch (e: java.io.IOException) {
            Log.w(TAG, "Failed to read save-failure marker: ${file.absolutePath}", e)
            null
        }
    }
}

/**
 * [MarkerFileSaveFailureStore] 마커 파일의 wire 페이로드 — [SaveFailureRecord] 의 직렬화 형태.
 *
 * 필드 2종만 보유한다(D5-A 경계) — 문서 본문·스냅샷은 어떤 형태로도 포함하지 않는다.
 */
@Serializable
private data class SaveFailureMarkerPayload(val failedAt: Long, val reason: String)
