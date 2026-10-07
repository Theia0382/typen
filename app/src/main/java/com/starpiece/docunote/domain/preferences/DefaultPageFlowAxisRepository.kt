package com.starpiece.docunote.domain.preferences

import com.starpiece.docunote.domain.layout.PageFlowAxis
import kotlinx.coroutines.flow.Flow

/**
 * 앱 전역 기본 페이지 배열 축(문서별 값이 없는 문서를 여는 축)을 관찰·기록하는 포트다. 값이 없거나 모르는
 * 값이면 [DefaultPageFlowAxisPolicy.INITIAL] 로 읽는다. 관찰과 기록 모두 I/O 실패로 예외를 던질 수 있고 호출자가 그 예외를 전량 흡수할
 * 책임을 진다 — 이 포트 자신은 재시도·복구를 하지 않는다.
 */
interface DefaultPageFlowAxisRepository {

    /** 앱 기본 축. 관찰 도중 I/O 실패가 나면 예외로 흐름이 끝날 수 있다. */
    val defaultAxis: Flow<PageFlowAxis>

    /** 앱 기본 축을 [axis] 로 기록한다. I/O 실패 시 예외를 던질 수 있다. */
    suspend fun set(axis: PageFlowAxis)
}
