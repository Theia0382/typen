package com.starpiece.docunote.domain.preferences

import kotlinx.coroutines.flow.Flow

/**
 * 최근 사용 색 목록을 관찰·기록하는 포트다. 관찰값은 최신 사용 우선 RGB 목록이며 최대
 * [RecentColorPolicy.CAPACITY] 개다. 관찰과 기록 모두 I/O 실패로 예외를 던질 수 있고 호출자가
 * 그 예외를 전량 흡수할 책임을 진다 — 이 포트 자신은 재시도·복구를 하지 않는다.
 */
interface RecentColorRepository {

    /**
     * 최신 사용 우선 RGB 목록. 최대 [RecentColorPolicy.CAPACITY] 개. 관찰 도중 I/O 실패가
     * 나면 예외로 흐름이 끝날 수 있다.
     */
    val recentColors: Flow<List<Int>>

    /**
     * [rgb] 를 최근 사용 색 목록 맨 앞에 기록한다. 값은 [RecentColorPolicy] 규칙에 따라
     * 정규화·중복 제거·상한 적용된 뒤 저장된다. I/O 실패 시 예외를 던질 수 있다.
     */
    suspend fun record(rgb: Int)
}
