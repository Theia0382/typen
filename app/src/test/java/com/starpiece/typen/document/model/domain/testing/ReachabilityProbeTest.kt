package com.starpiece.typen.document.model.domain.testing

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.lang.ref.WeakReference

/**
 * [ReachabilityProbe] 의 판별력 통제 실험 — 약한 참조 · GC 오라클을 가드로 쓰기 전에 두 성질을 확인한다.
 *
 * 1. 아무도 쥐지 않은 객체는 상한 안에 해제된다.
 * 2. 강하게 쥔 객체는 같은 상한 동안 해제되지 않는다.
 *
 * 둘 중 하나라도 깨지면 이 오라클을 쓰는 가드(원본 키 · 원본 회수 가드)의 GREEN · RED 는 근거가 없다.
 */
class ReachabilityProbeTest {

    /** 강한 참조를 쥐는 자리 — 테스트 함수 지역 변수가 아닌 필드. */
    private var held: Any? = null

    private fun unheldReference(): WeakReference<Any> = WeakReference(ByteArray(64))

    private fun heldReference(): WeakReference<Any> {
        val target = ByteArray(64)
        held = target
        return WeakReference(target)
    }

    @Test
    fun `아무도 쥐지 않은 객체는 상한 안에 해제된다`() {
        val reference = unheldReference()

        assertWithMessage("쥐지 않은 객체가 상한 ${ReachabilityProbe.MAX_ATTEMPTS} 회 안에 해제되지 않았다")
            .that(ReachabilityProbe.awaitCollected(reference)).isTrue()
    }

    @Test
    fun `강하게 쥔 객체는 상한 동안 해제되지 않는다`() {
        val reference = heldReference()

        assertWithMessage("강하게 쥔 객체가 해제됐다")
            .that(ReachabilityProbe.awaitCollected(reference)).isFalse()

        held = null
        assertWithMessage("놓은 뒤에는 해제돼야 한다").that(ReachabilityProbe.awaitCollected(reference)).isTrue()
    }
}
