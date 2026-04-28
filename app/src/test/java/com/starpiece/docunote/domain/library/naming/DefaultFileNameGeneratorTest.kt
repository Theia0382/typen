package com.starpiece.docunote.domain.library.naming

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * [DefaultFileNameGeneratorImpl] 단위 테스트 (DOCUNOTE-137).
 *
 * # 시나리오 (Planning §6.1.1)
 *
 * - DFG-1: 빈 컬렉션 → "새 문서"
 * - DFG-2: "새 문서" 만 존재 → "새 문서 (2)"
 * - DFG-3: "새 문서", "새 문서 (2)" 존재 → "새 문서 (3)"
 * - DFG-4: "새 문서 (2)" 만 존재 (gap) → "새 문서" (base 가 비었으므로)
 * - DFG-5: 전혀 다른 이름 ("Untitled") 만 존재 → "새 문서"
 *
 * # 도메인 단위 테스트
 *
 * Android 의존성 없이 순수 JVM 에서 실행됩니다 (Robolectric 불필요).
 */
class DefaultFileNameGeneratorTest {

    private val generator = DefaultFileNameGeneratorImpl()

    /** DFG-1: 빈 컬렉션 → "새 문서" */
    @Test
    fun DFG_1_emptyCollection_returnsBase() {
        val result = generator.generateDefault(emptyList())

        assertThat(result).isEqualTo("새 문서")
    }

    /** DFG-2: "새 문서" 만 존재 → "새 문서 (2)" */
    @Test
    fun DFG_2_baseOnly_returnsSecond() {
        val result = generator.generateDefault(listOf("새 문서"))

        assertThat(result).isEqualTo("새 문서 (2)")
    }

    /** DFG-3: "새 문서" + "새 문서 (2)" 존재 → "새 문서 (3)" */
    @Test
    fun DFG_3_baseAndSecond_returnsThird() {
        val result = generator.generateDefault(listOf("새 문서", "새 문서 (2)"))

        assertThat(result).isEqualTo("새 문서 (3)")
    }

    /** DFG-4: "새 문서 (2)" 만 존재 (gap) → "새 문서" (base 비어있음) */
    @Test
    fun DFG_4_secondOnly_returnsBase() {
        val result = generator.generateDefault(listOf("새 문서 (2)"))

        assertThat(result).isEqualTo("새 문서")
    }

    /** DFG-5: 전혀 다른 이름 ("Untitled") 만 존재 → "새 문서" */
    @Test
    fun DFG_5_unrelatedNames_returnsBase() {
        val result = generator.generateDefault(listOf("Untitled", "회의록", "문서"))

        assertThat(result).isEqualTo("새 문서")
    }

    /** 추가 회귀: 큰 갭 ("새 문서 (5)") 도 base 가 비어있으면 base 반환 */
    @Test
    fun bigGap_baseStillReturned() {
        val result = generator.generateDefault(listOf("새 문서 (5)", "새 문서 (10)"))

        assertThat(result).isEqualTo("새 문서")
    }

    /** 추가 회귀: 연속 충돌에서 첫 번째 빈 슬롯 반환 */
    @Test
    fun consecutiveCollisions_findsFirstAvailable() {
        val result = generator.generateDefault(
            listOf("새 문서", "새 문서 (2)", "새 문서 (3)", "새 문서 (5)")
        )

        // (4) 가 비어있으므로 (4) 반환 (순차 증가 알고리즘)
        assertThat(result).isEqualTo("새 문서 (4)")
    }
}
