package com.starpiece.docunote.domain.preferences

/**
 * 회전 스냅 켬 · 끔 설정의 초기값 정책이다 — 이 값의 유일한 정의처다.
 *
 * 설정이 기록된 적 없거나, 이 필드가 없는 더 오래된 설정 파일이거나, 읽지 못했을 때(I/O 실패) 모두 이 값을
 * 쓴다. 값은 켬이다 — 도형 · 이미지 회전이 0 · 90 · 180 · 270° 근처에서 그 각도에 붙는 것이 기본 동작이다.
 */
object RotationSnapPolicy {

    /** 회전 스냅 설정의 초기값 · 대체값(켬). */
    const val INITIAL: Boolean = true
}
