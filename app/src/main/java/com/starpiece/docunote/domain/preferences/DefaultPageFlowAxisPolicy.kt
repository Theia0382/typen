package com.starpiece.docunote.domain.preferences

import com.starpiece.docunote.domain.layout.PageFlowAxis

/**
 * 앱 기본 페이지 배열 축의 초기값 정책이다 — 이 값의 유일한 정의처다.
 *
 * 앱 기본 축이 기록된 적 없거나, 저장된 값을 모르거나(더 새 앱이 쓴 값), 읽지 못했을 때(I/O 실패) 모두 이 값을
 * 쓴다. 방향 선택이 생기기 전부터 쓰던 사용자의 화면이 그대로이도록 기존 배치(상하)다.
 */
object DefaultPageFlowAxisPolicy {

    /** 앱 기본 축의 초기값 · 대체값. */
    val INITIAL: PageFlowAxis = PageFlowAxis.VERTICAL
}
