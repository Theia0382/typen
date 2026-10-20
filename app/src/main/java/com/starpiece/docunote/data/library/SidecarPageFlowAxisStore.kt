package com.starpiece.docunote.data.library

import com.starpiece.docunote.data.file.FileManager
import com.starpiece.docunote.data.serializer.PageFlowAxisWire
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.common.logging.NoOpLogger
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.library.repository.PageFlowAxisStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * [PageFlowAxisStore] 의 사이드카 파일 기반 구현.
 *
 * `filesDir/library/{itemId}.dnote.pageflow` 소형 JSON 파일 하나에 항목의 축만 기록한다 — 문서 본문·wire
 * 포맷과 분리된 앱 로컬 기록이며 항목당 파일은 최대 1개다. 파일 연산(경로 · 읽기 골격 · 원자 쓰기 · 지움 ·
 * 고아 회수 — 스캔 비오염 · 원자성 포함)은 [ItemSidecarFiles] 에 위임하고, 이 클래스는 축 payload 의 해독 ·
 * 부호화만 갖는다.
 *
 * 축은 [PageFlowAxisWire] 문자열로 적는다 — 모르는 값은 [read] 가 null(기록 없음)로 읽는다.
 *
 * @param fileManager atomic write 위임 대상([FileManager.writeAtomic])
 * @property json payload 직렬화용 Json
 * @param baseDirProvider 라이브러리 .dnote 디렉토리 제공자 — 경로 SSoT 를 주입으로 공유한다
 * @property logger 모르는 축 값 · 사이드카 파일 연산 실패를 남기는 로깅 포트
 */
class SidecarPageFlowAxisStore(
    fileManager: FileManager,
    private val json: Json,
    baseDirProvider: () -> File,
    private val logger: Logger = NoOpLogger,
) : PageFlowAxisStore {

    private companion object {
        private const val TAG = "SidecarPageFlowAxisStore"

        /** 사이드카 파일 접미사 — `.dnote` 로 끝나지 않아 인덱스 스캔 필터를 자연히 벗어난다. */
        private const val PAGE_FLOW_SUFFIX = ".dnote.pageflow"
    }

    private val files = ItemSidecarFiles(
        fileManager = fileManager,
        baseDirProvider = baseDirProvider,
        suffix = PAGE_FLOW_SUFFIX,
        logTag = TAG,
        label = "page flow axis",
        logger = logger,
    )

    /** 손상 payload · 모르는 축 값 · 읽기 실패는 모두 `null` 로 축약한다([PageFlowAxisStore.read] 계약). */
    override suspend fun read(itemId: String): PageFlowAxis? = files.read(itemId) { text ->
        val wire = json.decodeFromString(PageFlowAxisWirePayload.serializer(), text)
        PageFlowAxisWire.decode(wire.axis).also {
            if (it == null) {
                logger.warning(TAG, "Unknown page flow axis '${wire.axis}', treating as absent: ${files.file(itemId).absolutePath}")
            }
        }
    }

    override suspend fun write(itemId: String, axis: PageFlowAxis) {
        val payload = json.encodeToString(
            PageFlowAxisWirePayload.serializer(),
            PageFlowAxisWirePayload(axis = PageFlowAxisWire.encode(axis)),
        )
        files.write(itemId, payload)
    }

    override suspend fun clear(itemId: String) = files.clear(itemId)

    override suspend fun purgeOrphans(liveItemIds: Set<String>) = files.purgeOrphans(liveItemIds)
}

/** [SidecarPageFlowAxisStore] 사이드카 파일의 wire 페이로드 — 축은 [PageFlowAxisWire] 문자열. */
@Serializable
private data class PageFlowAxisWirePayload(
    val axis: String,
)
