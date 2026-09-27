package com.starpiece.docunote.data.library

import android.util.Log
import com.starpiece.docunote.data.file.FileManager
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.ViewportAnchor
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.library.repository.ViewportAnchorStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * [ViewportAnchorStore] 의 사이드카 파일 기반 구현.
 *
 * `filesDir/library/{itemId}.dnote.viewport` 소형 JSON 파일 하나에 항목의 마지막 뷰포트
 * 앵커만 기록한다 — 문서 본문·wire 포맷과 완전히 분리된 앱 로컬 기록이며, 항목당 파일도
 * 최대 1개다(교체만 있고 세대 구분이 없다 — [SidecarRecoverySnapshotStore] 와 달리 대조
 * 판정이 없어 meta/payload 분리가 필요 없다).
 *
 * # 스캔 비오염
 *
 * 파일명이 `.dnote` 로 끝나지 않아([MarkerFileSaveFailureStore] 와 동형의 접미사 설계)
 * 라이브러리 인덱스 자가 복구 스캔(`.dnote` 확장자 필터)이 이 파일을 문서로 흡수하지
 * 않는다.
 *
 * # Atomic Write
 *
 * [write] 는 [FileManager.writeAtomic] 을 재사용한다. [read] / [clear] 는 소형 단일
 * 파일의 읽기/삭제라 원자성 요구가 없어 직접 [File] API 를 쓴다 — 두 선례
 * ([MarkerFileSaveFailureStore], [SidecarRecoverySnapshotStore]) 와 동형이다.
 *
 * @property fileManager atomic write 위임 대상([FileManager.writeAtomic])
 * @property json 앵커 payload 직렬화용 Json
 * @property baseDirProvider 라이브러리 .dnote 디렉토리 제공자 — 경로 SSoT
 *   ([com.starpiece.docunote.data.file.LocalFileManager.getDefaultDirectory])를 상수 복제
 *   대신 주입으로 공유한다
 */
class SidecarViewportAnchorStore(
    private val fileManager: FileManager,
    private val json: Json,
    private val baseDirProvider: () -> File,
) : ViewportAnchorStore {

    private companion object {
        private const val TAG = "SidecarViewportAnchorStore"

        /** 사이드카 파일 접미사 — `.dnote` 로 끝나지 않아 인덱스 스캔 필터를 자연히 벗어난다. */
        private const val ANCHOR_SUFFIX = ".dnote.viewport"
    }

    private fun anchorFile(itemId: String): File = File(baseDirProvider(), "$itemId$ANCHOR_SUFFIX")

    /**
     * 사이드카를 조회한다 — 협조적 취소를 제외하면 던지지 않는다([ViewportAnchorStore.read]
     * 예외 계약).
     *
     * 손상 payload(비 JSON·스키마 불일치·[ViewportAnchor] invariant 위반인 음수 순번
     * 포함)·읽기 실패는 모두 `null`(앵커 없음)로 축약한다.
     */
    override suspend fun read(itemId: String): ViewportAnchor? = withContext(Dispatchers.IO) {
        val file = anchorFile(itemId)
        if (!file.exists()) return@withContext null

        try {
            val text = file.readText(Charsets.UTF_8)
            val wire = json.decodeFromString(ViewportAnchorWirePayload.serializer(), text)
            ViewportAnchor(
                pageId = PageId(wire.pageId),
                pageIndex = wire.pageIndex,
                point = PointEMU(wire.x, wire.y),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.w(TAG, "Unreadable viewport anchor sidecar, treating as absent: ${file.absolutePath}", e)
            null
        }
    }

    override suspend fun write(itemId: String, anchor: ViewportAnchor) {
        val payload = json.encodeToString(
            ViewportAnchorWirePayload.serializer(),
            ViewportAnchorWirePayload(
                pageId = anchor.pageId.raw,
                pageIndex = anchor.pageIndex,
                x = anchor.point.x,
                y = anchor.point.y,
            ),
        )
        fileManager.writeAtomic(anchorFile(itemId).absolutePath) { output ->
            output.write(payload.toByteArray(Charsets.UTF_8))
        }
    }

    override suspend fun clear(itemId: String): Unit = withContext(Dispatchers.IO) {
        val file = anchorFile(itemId)
        if (file.exists() && !file.delete()) {
            Log.w(TAG, "Failed to delete viewport anchor sidecar: ${file.absolutePath}")
        }
    }

    /** 파일 목록에서 접미사를 벗겨 살아있지 않은 itemId 의 사이드카만 소거한다. */
    override suspend fun purgeOrphans(liveItemIds: Set<String>): Unit = withContext(Dispatchers.IO) {
        val files = baseDirProvider().takeIf { it.exists() && it.isDirectory }?.listFiles() ?: return@withContext
        files.asSequence()
            .filter { it.isFile && it.name.endsWith(ANCHOR_SUFFIX) }
            .map { it.name.removeSuffix(ANCHOR_SUFFIX) }
            .filter { it !in liveItemIds }
            .forEach { orphanId ->
                val file = anchorFile(orphanId)
                if (file.exists() && !file.delete()) {
                    Log.w(TAG, "Failed to delete orphan viewport anchor sidecar: ${file.absolutePath}")
                }
            }
    }
}

/**
 * [SidecarViewportAnchorStore] 사이드카 파일의 wire 페이로드 — [ViewportAnchor] 의 직렬화
 * 형태(배율 필드 없음).
 */
@Serializable
private data class ViewportAnchorWirePayload(
    val pageId: String,
    val pageIndex: Int,
    val x: Long,
    val y: Long,
)
