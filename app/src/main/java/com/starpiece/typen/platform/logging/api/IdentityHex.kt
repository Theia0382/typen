package com.starpiece.typen.platform.logging.api

/**
 * 객체의 JVM identity(참조 동일성)를 16진 문자열로 사상한다.
 *
 * [System.identityHashCode] 위임 — 값 동등성이 아니라 참조 동일성을 관측 채널에 싣기 위해
 * 쓴다. 다시 만들어져 갈라진 두 인스턴스처럼, 세대가 다른 두 객체를 로그에서 구분하는 것이 유일한
 * 목적이며 프로덕션 로직의 판단 근거로 쓰이지 않는다(디버그 채록 전용) — 순수 JVM API 만 사용해
 * Android 의존이 없다.
 *
 * 객체를 로그에 싣는 자리는 모두 이 함수를 쓴다 — 표기가 같아야 계층이 다른 로그끼리 견줄 수 있다.
 */
fun identityHex(any: Any): String = Integer.toHexString(System.identityHashCode(any))
