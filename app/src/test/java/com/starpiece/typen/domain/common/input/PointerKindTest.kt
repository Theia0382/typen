package com.starpiece.typen.domain.common.input

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Test

/**
 * PointerKind 단위 테스트.
 *
 * 테스트 범위:
 * - 5-arm 정의(Touch / Stylus / Eraser / Mouse / Unknown) 존재 및 안정성
 *
 * 통합 제스처 엔진이 의존하는 도메인 입력 어휘이므로, 어댑터 매핑 누락을 막기 위해
 * 종류 집합을 명시적으로 고정한다.
 */
class PointerKindTest : BaseTest() {

    @Test
    fun `PointerKind defines exactly five arms`() {
        assertThat(PointerKind.entries).containsExactly(
            PointerKind.Touch,
            PointerKind.Stylus,
            PointerKind.Eraser,
            PointerKind.Mouse,
            PointerKind.Unknown
        )
    }

    @Test
    fun `PointerKind valueOf round-trips each name`() {
        for (kind in PointerKind.entries) {
            assertThat(PointerKind.valueOf(kind.name)).isEqualTo(kind)
        }
    }
}
