package com.starpiece.typen.data.library

import com.starpiece.typen.core.storage.file.FileManager
import com.starpiece.typen.platform.logging.api.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 항목마다 파일 하나인 사이드카(`{baseDir}/{itemId}{suffix}`)의 파일 연산 — 경로 · 읽기 골격 · 원자 쓰기 · 지움 ·
 * 고아 회수. 뷰포트 앵커([SidecarViewportAnchorStore])와 페이지 배열 축([SidecarPageFlowAxisStore]) 사이드카가
 * 함께 쓴다 — 두 저장소는 각자의 포트와 wire payload(해독 · 부호화)만 갖고 파일 연산은 이 구성요소에 위임한다.
 *
 * # 스캔 비오염
 *
 * [suffix] 는 `.typen` 으로 끝나지 않아야 한다(예: `.typen.viewport`) — 그래야 라이브러리 인덱스 자가 복구
 * 스캔(`.typen` 확장자 필터)이 이 파일을 문서로 흡수하지 않는다. 접미사 값은 각 저장소가 이 조건대로 정한다.
 *
 * # 원자성
 *
 * [write] 는 [FileManager.writeAtomic] 을 쓴다. [read] · [clear] · [purgeOrphans] 는 소형 단일 파일의 읽기 · 삭제라
 * 원자성 요구가 없어 [File] API 를 직접 쓴다.
 *
 * @property fileManager 원자 쓰기 위임 대상
 * @property baseDirProvider 라이브러리 `.typen` 디렉터리 제공자 — 경로 SSoT 를 주입으로 공유한다
 * @property suffix 사이드카 파일 접미사(값의 소유자는 각 저장소)
 * @property logTag 로그 태그(각 저장소의 태그)
 * @property label 로그 문구의 사이드카 이름(예: `"viewport anchor"`)
 * @property logger 사이드카 읽기 · 삭제 실패를 남기는 로깅 포트(각 저장소가 받은 포트)
 */
internal class ItemSidecarFiles(
    private val fileManager: FileManager,
    private val baseDirProvider: () -> File,
    private val suffix: String,
    private val logTag: String,
    private val label: String,
    private val logger: Logger,
) {

    /** [itemId] 의 사이드카 파일 경로. */
    fun file(itemId: String): File = File(baseDirProvider(), "$itemId$suffix")

    /**
     * [itemId] 의 사이드카를 읽어 [decode] 로 해독한다 — 협조적 취소를 제외하면 던지지 않는다.
     *
     * 파일이 없으면 `null`. [decode] 가 던진 예외(비 JSON · 스키마 불일치 · 도메인 불변식 위반)와 경로를 얻지 못한 실패 ·
     * 읽기 실패는 경고 로그를 남기고 `null`(값 없음)로 축약한다. [decode] 가 `null` 을 돌려주면(해독은 됐으나 값으로 쓸 수 없음) 그대로
     * `null` 이다.
     */
    suspend fun <T : Any> read(itemId: String, decode: (String) -> T?): T? = withContext(Dispatchers.IO) {
        var file: File? = null
        try {
            file = file(itemId)
            if (!file.exists()) return@withContext null
            decode(file.readText(Charsets.UTF_8))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warning(logTag, "Unreadable $label sidecar, treating as absent: ${file?.absolutePath ?: itemId}", e)
            null
        }
    }

    /** [itemId] 의 사이드카를 [payload](UTF-8)로 원자 교체한다. I/O 실패로 던질 수 있다. */
    suspend fun write(itemId: String, payload: String) {
        fileManager.writeAtomic(file(itemId).absolutePath) { output ->
            output.write(payload.toByteArray(Charsets.UTF_8))
        }
    }

    /** [itemId] 의 사이드카를 지운다(멱등) — 삭제 실패는 경고 로그만 남긴다. */
    suspend fun clear(itemId: String): Unit = withContext(Dispatchers.IO) {
        val file = file(itemId)
        if (file.exists() && !file.delete()) {
            logger.warning(logTag, "Failed to delete $label sidecar: ${file.absolutePath}")
        }
    }

    /** 파일 목록에서 [suffix] 를 벗겨 [liveItemIds] 밖 itemId 의 사이드카만 소거한다. */
    suspend fun purgeOrphans(liveItemIds: Set<String>): Unit = withContext(Dispatchers.IO) {
        val files = baseDirProvider().takeIf { it.exists() && it.isDirectory }?.listFiles() ?: return@withContext
        files.asSequence()
            .filter { it.isFile && it.name.endsWith(suffix) }
            .map { it.name.removeSuffix(suffix) }
            .filter { it !in liveItemIds }
            .forEach { orphanId ->
                val file = file(orphanId)
                if (file.exists() && !file.delete()) {
                    logger.warning(logTag, "Failed to delete orphan $label sidecar: ${file.absolutePath}")
                }
            }
    }
}
