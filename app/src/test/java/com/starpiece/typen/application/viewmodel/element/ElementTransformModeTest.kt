package com.starpiece.typen.application.viewmodel.element

import com.starpiece.typen.core.testing.BaseTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [ElementTransformMode] 판별 술어 단위 테스트.
 *
 * # 검증 영역
 *
 * - **isTransforming**: MOVING / RESIZING / ROTATING / CROPPING 이 true, SELECTED / IDLE 이 false.
 *   crop 편집도 미커밋 ephemeral(프리뷰)을 유통하므로 변환 활성으로 취급되어야 함.
 * - **isCropping**: CROPPING 만 true, 나머지 전부 false — 프리뷰 렌더 분기 전용 술어.
 * - **전이 집합 완결성**: 두 술어가 전 variant 를 남김없이 분류(누락/중복 없음).
 */
class ElementTransformModeTest : BaseTest() {

    @Test
    fun `isTransforming - CROPPING 포함 변환 활성 mode 는 true`() {
        assertTrue(ElementTransformMode.MOVING.isTransforming)
        assertTrue(ElementTransformMode.RESIZING.isTransforming)
        assertTrue(ElementTransformMode.ROTATING.isTransforming)
        assertTrue(ElementTransformMode.CROPPING.isTransforming)
    }

    @Test
    fun `isTransforming - 비활성 mode 는 false`() {
        assertFalse(ElementTransformMode.IDLE.isTransforming)
        assertFalse(ElementTransformMode.SELECTED.isTransforming)
    }

    @Test
    fun `isCropping - CROPPING 만 true`() {
        assertTrue(ElementTransformMode.CROPPING.isCropping)
    }

    @Test
    fun `isCropping - CROPPING 외 전부 false`() {
        assertFalse(ElementTransformMode.IDLE.isCropping)
        assertFalse(ElementTransformMode.SELECTED.isCropping)
        assertFalse(ElementTransformMode.MOVING.isCropping)
        assertFalse(ElementTransformMode.RESIZING.isCropping)
        assertFalse(ElementTransformMode.ROTATING.isCropping)
    }

    @Test
    fun `isCropping 이면 isTransforming - CROPPING 이 변환 게이트에 참여`() {
        // isCropping ⊂ isTransforming — 프리뷰 mode 가 세 변환 게이트에서 활성 취급됨을 고정
        for (mode in ElementTransformMode.entries) {
            if (mode.isCropping) {
                assertTrue(
                    "isCropping mode 는 반드시 isTransforming 이어야 함: $mode",
                    mode.isTransforming,
                )
            }
        }
    }

    @Test
    fun `술어 완결성 - 전 variant 는 isTransforming 로 정확히 이분됨`() {
        val transforming = ElementTransformMode.entries.filter { it.isTransforming }.toSet()
        val idle = ElementTransformMode.entries.filter { !it.isTransforming }.toSet()

        assertEquals(
            setOf(
                ElementTransformMode.MOVING,
                ElementTransformMode.RESIZING,
                ElementTransformMode.ROTATING,
                ElementTransformMode.CROPPING,
            ),
            transforming,
        )
        assertEquals(
            setOf(ElementTransformMode.IDLE, ElementTransformMode.SELECTED),
            idle,
        )
    }
}
