package com.starpiece.docunote.domain.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * [CursorPolicy] 의 default 값 / data class equality / copy 동작 단위 테스트.
 *
 * Editor spec §13.4 의 default 정책 값을 검증합니다.
 */
class CursorPolicyTest {

    @Test
    fun `default policy holds spec standard values`() {
        val policy = CursorPolicy.default()

        assertEquals(
            "insertBufferWindowMs default must be 800ms (Editor spec §13.4)",
            800L,
            policy.insertBufferWindowMs
        )
    }

    @Test
    fun `data class equality based on all fields`() {
        val policyA = CursorPolicy(insertBufferWindowMs = 1000L)
        val policyB = CursorPolicy(insertBufferWindowMs = 1000L)

        assertEquals(policyA, policyB)
        assertEquals(policyA.hashCode(), policyB.hashCode())
    }

    @Test
    fun `copy produces new instance with overridden field`() {
        val original = CursorPolicy.default()
        val modified = original.copy(insertBufferWindowMs = 1200L)

        assertEquals(1200L, modified.insertBufferWindowMs)
        assertNotEquals(
            "copy with different field produces non-equal instance",
            original,
            modified
        )
    }
}
