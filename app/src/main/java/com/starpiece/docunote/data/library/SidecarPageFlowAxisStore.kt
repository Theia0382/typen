package com.starpiece.docunote.data.library

import android.util.Log
import com.starpiece.docunote.data.file.FileManager
import com.starpiece.docunote.data.serializer.PageFlowAxisWire
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.library.repository.PageFlowAxisStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * [PageFlowAxisStore] 의 사이드카 파일 기반 구현.
 *
 * `filesDir/library/{itemId}.dnote.pageflow` 소형 JSON 파일 하나에 항목의 축만 기록한다 — 문서 본문·wire
 * 포맷과 분리된 앱 로컬 기록이며 항목당 파일은 최대 1개다. 파일명이 `.dnote` 로 끝나지 않아 라이브러리 인덱스
 * 자가 복구 스캔(`.dnote` 확장자 필터)이 이 파일을 문서로 흡수하지 않는다. [write] 는
 * [FileManager.writeAtomic] 을, [read] / [clear] 는 소형 단일 파일이라 [File] API 를 쓴다 —
 * [SidecarViewportAnchorStore] 와 같은 구성이다.
 *
 * 축은 [PageFlowAxisWire] 문자열로 적는다 — 모르는 값은 [read] 가 null(기록 없음)로 읽는다.
 *
 * @property fileManager atomic write 위임 대상([FileManager.writeAtomic])
 * @property json payload 직렬화용 Json
 * @property baseDirProvider 라이브러리 .dnote 디렉토리 제공자 — 경로 SSoT 를 주입으로 공유한다
 */
class SidecarPageFlowAxisStore(
    private val fileManager: FileManager,
    private val json: Json,
    private val baseDirProvider: () -> File,
) : PageFlowAxisStore {

    private companion object {
        private const val TAG = "SidecarPageFlowAxisStore"

        /** 사이드카 파일 접미사 — `.dnote` 로 끝나지 않아 인덱스 스캔 필터를 자연히 벗어난다. */
        private const val PAGE_FLOW_SUFFIX = ".dnote.pageflow"
    }

    private fun axisFile(itemId: String): File = File(baseDirProvider(), "$itemId$PAGE_FLOW_SUFFIX")

    /** 손상 payload · 모르는 축 값 · 읽기 실패는 모두 `null` 로 축약한다([PageFlowAxisStore.read] 계약). */
    override suspend fun read(itemId: String): PageFlowAxis? = withContext(Dispatchers.IO) {
        val file = axisFile(itemId)
        if (!file.exists()) return@withContext null

        try {
            val wire = json.decodeFromString(PageFlowAxisWirePayload.serializer(), file.readText(Charsets.UTF_8))
            PageFlowAxisWire.decode(wire.axis).also {
                if (it == null) Log.w(TAG, "Unknown page flow axis '${wire.axis}', treating as absent: ${file.absolutePath}")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.w(TAG, "Unreadable page flow axis sidecar, treating as absent: ${file.absolutePath}", e)
            null
        }
    }

    override suspend fun write(itemId: String, axis: PageFlowAxis) {
        val payload = json.encodeToString(
            PageFlowAxisWirePayload.serializer(),
            PageFlowAxisWirePayload(axis = PageFlowAxisWire.encode(axis)),
        )
        fileManager.writeAtomic(axisFile(itemId).absolutePath) { output ->
            output.write(payload.toByteArray(Charsets.UTF_8))
        }
    }

    override suspend fun clear(itemId: String): Unit = withContext(Dispatchers.IO) {
        val file = axisFile(itemId)
        if (file.exists() && !file.delete()) {
            Log.w(TAG, "Failed to delete page flow axis sidecar: ${file.absolutePath}")
        }
    }

    /** 파일 목록에서 접미사를 벗겨 살아있지 않은 itemId 의 사이드카만 소거한다. */
    override suspend fun purgeOrphans(liveItemIds: Set<String>): Unit = withContext(Dispatchers.IO) {
        val files = baseDirProvider().takeIf { it.exists() && it.isDirectory }?.listFiles() ?: return@withContext
        files.asSequence()
            .filter { it.isFile && it.name.endsWith(PAGE_FLOW_SUFFIX) }
            .map { it.name.removeSuffix(PAGE_FLOW_SUFFIX) }
            .filter { it !in liveItemIds }
            .forEach { orphanId ->
                val file = axisFile(orphanId)
                if (file.exists() && !file.delete()) {
                    Log.w(TAG, "Failed to delete orphan page flow axis sidecar: ${file.absolutePath}")
                }
            }
    }
}

/** [SidecarPageFlowAxisStore] 사이드카 파일의 wire 페이로드 — 축은 [PageFlowAxisWire] 문자열. */
@Serializable
private data class PageFlowAxisWirePayload(
    val axis: String,
)
