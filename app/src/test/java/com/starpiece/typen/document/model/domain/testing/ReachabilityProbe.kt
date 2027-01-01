package com.starpiece.typen.document.model.domain.testing

import java.lang.ref.WeakReference

/**
 * 객체가 도달 불가능해져 GC 로 해제되는지 관측하는 테스트 도우미.
 *
 * [awaitCollected] 는 약한 참조의 대상이 해제될 때까지 GC 를 유도하고(상한 [MAX_ATTEMPTS] 회), 해제됐는지를
 * 돌려준다. 강하게 쥔 대상은 상한까지 해제되지 않으므로 같은 함수로 "아직 도달 가능하다" 도 관측한다 —
 * 판별력의 근거는 `ReachabilityProbeTest` 의 통제 실험이다.
 *
 * 관측 대상의 강한 참조를 테스트 함수의 지역 변수에 두지 않는다 — 지역 변수가 프레임에 남아 있으면 대상이
 * 해제되지 않아 거짓 실패가 난다. 대상은 별도 함수 안에서 만들고 약한 참조만 돌려받는다.
 */
object ReachabilityProbe {

    /** GC 유도 상한 횟수. */
    const val MAX_ATTEMPTS = 40

    /** 회차마다 만드는 할당 압력 크기 (바이트). */
    private const val PRESSURE_BYTES = 1 shl 20

    /**
     * [reference] 의 대상이 해제될 때까지 GC 를 유도한다.
     *
     * @param onEachAttempt 회차마다 먼저 부르는 동작. 약한 맵(`WeakHashMap`)이 쥔 값을 관측할 때 맵을 읽는 데 쓴다 — 풀린 키의
     *   항목은 맵에 접근할 때 정리되는데, JVM 이 풀린 키를 맵에 알리는 일은 약한 참조가 비워진 **뒤** 다른 스레드가 한다.
     *   한 번만 읽으면 그 알림보다 먼저 읽어 항목이 끝까지 남을 수 있다.
     * @return 상한 안에 해제되면 true, 상한까지 남아 있으면 false.
     */
    fun awaitCollected(reference: WeakReference<*>, onEachAttempt: () -> Unit = {}): Boolean {
        repeat(MAX_ATTEMPTS) {
            onEachAttempt()
            if (reference.get() == null) return true
            System.gc()
            // 할당 압력 — 명시 GC 만으로 젊은 세대를 비우지 않는 수집기에서도 수집을 일으킨다.
            ByteArray(PRESSURE_BYTES).also { it[0] = 1 }
            Thread.sleep(5)
        }
        return reference.get() == null
    }
}
