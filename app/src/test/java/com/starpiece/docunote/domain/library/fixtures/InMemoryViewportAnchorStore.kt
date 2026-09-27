package com.starpiece.docunote.domain.library.fixtures

import com.starpiece.docunote.domain.layout.ViewportAnchor
import com.starpiece.docunote.domain.library.repository.ViewportAnchorStore
import java.util.concurrent.ConcurrentHashMap

/**
 * [ViewportAnchorStore] 의 메모리 기반 테스트 픽스처.
 *
 * 실 디스크 I/O 없이 항목별 마지막 뷰포트 앵커를 [ConcurrentHashMap] 에 보관한다 — 사이드카
 * 파일 경로·직렬화·atomic write 를 검증하지 않는 호출자(다른 저장소 훅을 겨냥한 테스트,
 * 벤치마크 등)를 위한 생성자 기본값 대체물이다. 예외를 던지지 않으며 [ViewportAnchorStore]
 * 의 계약을 그대로 만족한다.
 */
class InMemoryViewportAnchorStore : ViewportAnchorStore {

    private val anchors = ConcurrentHashMap<String, ViewportAnchor>()

    override suspend fun read(itemId: String): ViewportAnchor? = anchors[itemId]

    override suspend fun write(itemId: String, anchor: ViewportAnchor) {
        anchors[itemId] = anchor
    }

    override suspend fun clear(itemId: String) {
        anchors.remove(itemId)
    }

    override suspend fun purgeOrphans(liveItemIds: Set<String>) {
        anchors.keys.retainAll(liveItemIds)
    }
}
