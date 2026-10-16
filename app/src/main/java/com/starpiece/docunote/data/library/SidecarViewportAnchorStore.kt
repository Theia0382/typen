package com.starpiece.docunote.data.library

import com.starpiece.docunote.data.file.FileManager
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.common.logging.NoOpLogger
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.ViewportAnchor
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.library.repository.ViewportAnchorStore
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
 * 파일 연산(경로 · 읽기 골격 · 원자 쓰기 · 지움 · 고아 회수 — 스캔 비오염 · 원자성 포함)은
 * [ItemSidecarFiles] 에 위임하고, 이 클래스는 앵커 payload 의 해독 · 부호화만 갖는다.
 *
 * @param fileManager atomic write 위임 대상([FileManager.writeAtomic])
 * @property json 앵커 payload 직렬화용 Json
 * @param baseDirProvider 라이브러리 .dnote 디렉토리 제공자 — 경로 SSoT
 *   ([com.starpiece.docunote.data.file.LocalFileManager.getDefaultDirectory])를 상수 복제
 *   대신 주입으로 공유한다
 * @param logger 사이드카 파일 연산 실패를 남기는 로깅 포트(사이드카 파일 구성요소에 넘긴다)
 */
class SidecarViewportAnchorStore(
    fileManager: FileManager,
    private val json: Json,
    baseDirProvider: () -> File,
    logger: Logger = NoOpLogger,
) : ViewportAnchorStore {

    private companion object {
        private const val TAG = "SidecarViewportAnchorStore"

        /** 사이드카 파일 접미사 — `.dnote` 로 끝나지 않아 인덱스 스캔 필터를 자연히 벗어난다. */
        private const val ANCHOR_SUFFIX = ".dnote.viewport"
    }

    private val files = ItemSidecarFiles(
        fileManager = fileManager,
        baseDirProvider = baseDirProvider,
        suffix = ANCHOR_SUFFIX,
        logTag = TAG,
        label = "viewport anchor",
        logger = logger,
    )

    /**
     * 사이드카를 조회한다 — 협조적 취소를 제외하면 던지지 않는다([ViewportAnchorStore.read]
     * 예외 계약).
     *
     * 손상 payload(비 JSON·스키마 불일치·[ViewportAnchor] invariant 위반인 음수 순번
     * 포함)·읽기 실패는 모두 `null`(앵커 없음)로 축약한다.
     */
    override suspend fun read(itemId: String): ViewportAnchor? = files.read(itemId) { text ->
        val wire = json.decodeFromString(ViewportAnchorWirePayload.serializer(), text)
        ViewportAnchor(
            pageId = PageId(wire.pageId),
            pageIndex = wire.pageIndex,
            point = PointEMU(wire.x, wire.y),
        )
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
        files.write(itemId, payload)
    }

    override suspend fun clear(itemId: String) = files.clear(itemId)

    override suspend fun purgeOrphans(liveItemIds: Set<String>) = files.purgeOrphans(liveItemIds)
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
