package com.starpiece.docunote.domain.library.fixtures

import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.library.repository.PageFlowAxisStore
import java.util.concurrent.ConcurrentHashMap

/**
 * [PageFlowAxisStore] 의 메모리 기반 테스트 픽스처.
 *
 * 실 디스크 I/O 없이 항목별 페이지 배열 축을 [ConcurrentHashMap] 에 보관한다 — 사이드카 파일 경로·직렬화·atomic
 * write 를 검증하지 않는 호출자(다른 저장소 훅을 겨냥한 테스트, 벤치마크 등)를 위한 대체물이다. 예외를 던지지
 * 않으며 [PageFlowAxisStore] 의 계약을 그대로 만족한다. 기록 내용은 [snapshot] 으로 읽는다.
 */
class InMemoryPageFlowAxisStore : PageFlowAxisStore {

    private val axes = ConcurrentHashMap<String, PageFlowAxis>()

    /** 지금 보관 중인 항목별 축의 사본. */
    fun snapshot(): Map<String, PageFlowAxis> = HashMap(axes)

    override suspend fun read(itemId: String): PageFlowAxis? = axes[itemId]

    override suspend fun write(itemId: String, axis: PageFlowAxis) {
        axes[itemId] = axis
    }

    override suspend fun clear(itemId: String) {
        axes.remove(itemId)
    }

    override suspend fun purgeOrphans(liveItemIds: Set<String>) {
        axes.keys.retainAll(liveItemIds)
    }
}
