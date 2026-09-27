package com.starpiece.docunote.data.library

import com.starpiece.docunote.data.file.FileManager
import com.starpiece.docunote.domain.layout.ViewportAnchor
import com.starpiece.docunote.domain.library.repository.ViewportAnchorStore
import kotlinx.serialization.json.Json
import java.io.File

/**
 * [ViewportAnchorStore] 의 사이드카 파일 기반 구현 선언 — 시그니처와 의존만 갖추고
 * 아직 어떤 연산도 디스크를 건드리지 않는다.
 *
 * @property fileManager atomic write 위임 대상
 * @property json 앵커 payload 직렬화용 Json
 * @property baseDirProvider 라이브러리 .dnote 디렉토리 제공자
 */
class SidecarViewportAnchorStore(
    private val fileManager: FileManager,
    private val json: Json,
    private val baseDirProvider: () -> File,
) : ViewportAnchorStore {

    override suspend fun read(itemId: String): ViewportAnchor? = null

    override suspend fun write(itemId: String, anchor: ViewportAnchor) {}

    override suspend fun clear(itemId: String) {}

    override suspend fun purgeOrphans(liveItemIds: Set<String>) {}
}
