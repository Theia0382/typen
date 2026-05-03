package com.starpiece.docunote.domain.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * [CursorPolicy] 의 default 값 / data class equality / copy 동작 단위 테스트.
 *
 * Editor v0.3 spec §13.4 의 default 정책 값을 검증합니다.
 */
class CursorPolicyTest {

    @Test
    fun `default policy holds spec v0_3 standard values`() {
        val policy = CursorPolicy.default()

        assertEquals(
            "insertBufferWindowMs default must be 800ms (Editor spec v0.3 §13.4)",
            800L,
            policy.insertBufferWindowMs
        )
        assertEquals(
            "deleteBufferWindowMs default must be 400ms (Editor spec v0.3 §13.4)",
            400L,
            policy.deleteBufferWindowMs
        )
        assertFalse(
            "crossPermanentSelectionAllowed default must be false (Editor spec v0.3 §6.3 / §13.4)",
            policy.crossPermanentSelectionAllowed
        )
    }

    @Test
    fun `data class equality based on all fields`() {
        val policyA = CursorPolicy(
            insertBufferWindowMs = 1000L,
            deleteBufferWindowMs = 500L,
            crossPermanentSelectionAllowed = true
        )
        val policyB = CursorPolicy(
            insertBufferWindowMs = 1000L,
            deleteBufferWindowMs = 500L,
            crossPermanentSelectionAllowed = true
        )

        assertEquals(policyA, policyB)
        assertEquals(policyA.hashCode(), policyB.hashCode())
    }

    @Test
    fun `copy produces new instance with overridden field`() {
        val original = CursorPolicy.default()
        val modified = original.copy(insertBufferWindowMs = 1200L)

        assertEquals(1200L, modified.insertBufferWindowMs)
        assertEquals(
            "deleteBufferWindowMs preserved on copy",
            original.deleteBufferWindowMs,
            modified.deleteBufferWindowMs
        )
        assertEquals(
            "crossPermanentSelectionAllowed preserved on copy",
            original.crossPermanentSelectionAllowed,
            modified.crossPermanentSelectionAllowed
        )
        assertNotEquals(
            "copy with different field produces non-equal instance",
            original,
            modified
        )
    }
}
