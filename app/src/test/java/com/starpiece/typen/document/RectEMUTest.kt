package com.starpiece.typen.document

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * RectEMU 단위 테스트
 *
 * 정규화(`ensurePositive`) · 포함 판정(`contains`) · 합집합(`union`) 등 산술 동작을 검증한다.
 */
class RectEMUTest {

    // ========================================================================
    // RectEMU.ensurePositive() 테스트
    // ========================================================================

    @Test
    fun `ensurePositive returns this when already positive`() {
        // Given: width > 0 && height > 0
        val rect = RectEMU(Emu(100L), Emu(200L), Emu(500L), Emu(600L))

        // When
        val result = rect.ensurePositive()

        // Then: 동일 인스턴스 반환 (불필요한 인스턴스 생성 방지)
        assertThat(result).isSameInstanceAs(rect)
    }

    @Test
    fun `ensurePositive pads right when width is zero`() {
        // Given: left == right (width = 0)
        val rect = RectEMU(Emu(100L), Emu(200L), Emu(100L), Emu(600L))

        // When
        val result = rect.ensurePositive()

        // Then: right = left + EPSILON
        assertThat(result.left).isEqualTo(Emu(100L))
        assertThat(result.right).isEqualTo(Emu(100L + RectEMU.EPSILON.value))
        assertThat(result.top).isEqualTo(Emu(200L))
        assertThat(result.bottom).isEqualTo(Emu(600L))
        assertThat(result.width.value).isGreaterThan(0L)
    }

    @Test
    fun `ensurePositive pads bottom when height is zero`() {
        // Given: top == bottom (height = 0)
        val rect = RectEMU(Emu(100L), Emu(200L), Emu(500L), Emu(200L))

        // When
        val result = rect.ensurePositive()

        // Then: bottom = top + EPSILON
        assertThat(result.left).isEqualTo(Emu(100L))
        assertThat(result.right).isEqualTo(Emu(500L))
        assertThat(result.top).isEqualTo(Emu(200L))
        assertThat(result.bottom).isEqualTo(Emu(200L + RectEMU.EPSILON.value))
        assertThat(result.height.value).isGreaterThan(0L)
    }

    @Test
    fun `ensurePositive pads both when point rect`() {
        // Given: width = 0 && height = 0 (단일 점)
        val rect = RectEMU(Emu(300L), Emu(400L), Emu(300L), Emu(400L))

        // When
        val result = rect.ensurePositive()

        // Then: right + bottom 모두 padded
        assertThat(result.left).isEqualTo(Emu(300L))
        assertThat(result.right).isEqualTo(Emu(300L + RectEMU.EPSILON.value))
        assertThat(result.top).isEqualTo(Emu(400L))
        assertThat(result.bottom).isEqualTo(Emu(400L + RectEMU.EPSILON.value))
        assertThat(result.width.value).isGreaterThan(0L)
        assertThat(result.height.value).isGreaterThan(0L)
    }

    @Test
    fun `ensurePositive pads when right less than left`() {
        // Given: right < left (negative width)
        val rect = RectEMU(Emu(500L), Emu(200L), Emu(100L), Emu(600L))

        // When
        val result = rect.ensurePositive()

        // Then: right = left + EPSILON
        assertThat(result.right).isEqualTo(Emu(500L + RectEMU.EPSILON.value))
        assertThat(result.bottom).isEqualTo(Emu(600L))
    }

    @Test
    fun `ensurePositive preserves left and top unchanged`() {
        // Given: 패딩이 필요한 경우에도 left, top 보존
        val rect = RectEMU(Emu(1000L), Emu(2000L), Emu(1000L), Emu(2000L))

        // When
        val result = rect.ensurePositive()

        // Then
        assertThat(result.left).isEqualTo(Emu(1000L))
        assertThat(result.top).isEqualTo(Emu(2000L))
    }

    // ========================================================================
    //   RectEMU.contains 반열림 본문 경계 좌표 회귀 testcase
    //
    // 본문 ( 정정): `left ≤ x < right && top ≤ y < bottom`
    //   - left / top 경계 → 포함 (true)
    //   - right / bottom 경계 → 제외 (false) — 인접 영역 hit 중복 방지
    //   - 인접 영역 (right1 == left2) 의 경계 좌표는 단 하나의 영역만 hit
    // ========================================================================

    @Test
    fun `contains returns true for points strictly inside rect`() {
        // Given: rect = (100, 100) ~ (300, 300)
        val rect = RectEMU(Emu(100L), Emu(100L), Emu(300L), Emu(300L))

        // When & Then: 내부 점 → true
        assertThat(rect.contains(Emu(101L), Emu(101L))).isTrue()  // 좌상단 인접 내부
        assertThat(rect.contains(Emu(200L), Emu(200L))).isTrue()  // 중앙
        assertThat(rect.contains(Emu(299L), Emu(299L))).isTrue()  // 우하단 인접 내부 (right - 1, bottom - 1)
    }

    @Test
    fun `contains returns true for points exactly on left and top edges (closed boundary)`() {
        // Given: rect = (100, 100) ~ (300, 300)
        val rect = RectEMU(Emu(100L), Emu(100L), Emu(300L), Emu(300L))

        // When & Then: left / top 경계 → 포함 (반열림 닫힌 쪽)
        assertThat(rect.contains(Emu(100L), Emu(100L))).isTrue()  // 좌상단 꼭지점
        assertThat(rect.contains(Emu(100L), Emu(200L))).isTrue()  // left 경계 위 (y 중앙)
        assertThat(rect.contains(Emu(200L), Emu(100L))).isTrue()  // top 경계 위 (x 중앙)
        assertThat(rect.contains(Emu(100L), Emu(299L))).isTrue()  // left 경계 + bottom 인접 내부
    }

    @Test
    fun `contains returns false for points exactly on right and bottom edges (open boundary)`() {
        // Given: rect = (100, 100) ~ (300, 300)
        val rect = RectEMU(Emu(100L), Emu(100L), Emu(300L), Emu(300L))

        // When & Then: right / bottom 경계 → 제외 (반열림 열린 쪽)
        assertThat(rect.contains(Emu(300L), Emu(200L))).isFalse()  // right 경계 위 (y 중앙) — 제외
        assertThat(rect.contains(Emu(200L), Emu(300L))).isFalse()  // bottom 경계 위 (x 중앙) — 제외
        assertThat(rect.contains(Emu(300L), Emu(300L))).isFalse()  // 우하단 꼭지점 — 제외
        assertThat(rect.contains(Emu(300L), Emu(100L))).isFalse()  // 우상단 꼭지점 (right + top) — right 제외
        assertThat(rect.contains(Emu(100L), Emu(300L))).isFalse()  // 좌하단 꼭지점 (left + bottom) — bottom 제외
    }

    @Test
    fun `contains returns false for points outside rect`() {
        // Given: rect = (100, 100) ~ (300, 300)
        val rect = RectEMU(Emu(100L), Emu(100L), Emu(300L), Emu(300L))

        // When & Then: 외부 점 → false
        assertThat(rect.contains(Emu(99L), Emu(200L))).isFalse()   // left 외부
        assertThat(rect.contains(Emu(200L), Emu(99L))).isFalse()   // top 외부
        assertThat(rect.contains(Emu(301L), Emu(200L))).isFalse()  // right 외부
        assertThat(rect.contains(Emu(200L), Emu(301L))).isFalse()  // bottom 외부
        assertThat(rect.contains(Emu(50L), Emu(50L))).isFalse()    // 좌상단 멀리
        assertThat(rect.contains(Emu(500L), Emu(500L))).isFalse()  // 우하단 멀리
    }

    @Test
    fun `contains adjacent rectangles share boundary without overlap`() {
        // Given: 인접 영역 A=[100,300) × [100,300), B=[300,500) × [100,300)
        //   - A 의 right 와 B 의 left 가 동일 (300) — 반열림 정합 시 단 하나만 hit
        val rectA = RectEMU(Emu(100L), Emu(100L), Emu(300L), Emu(300L))
        val rectB = RectEMU(Emu(300L), Emu(100L), Emu(500L), Emu(300L))

        // When & Then: x=300 (공유 경계) → A 제외 (right open), B 포함 (left closed)
        assertThat(rectA.contains(Emu(300L), Emu(200L))).isFalse()  // A 의 right 경계 → 제외
        assertThat(rectB.contains(Emu(300L), Emu(200L))).isTrue()   // B 의 left 경계 → 포함
        // → 인접 영역 hit 중복 0 ( 정정 효과)

        // 내부 확인 (sanity check)
        assertThat(rectA.contains(Emu(200L), Emu(200L))).isTrue()
        assertThat(rectB.contains(Emu(400L), Emu(200L))).isTrue()
    }

    @Test
    fun `contains returns false for empty rect (width or height zero)`() {
        // Given: 너비 0 또는 높이 0 — 반열림 의미 상 어떠한 점도 포함하지 않음
        val emptyWidth = RectEMU(Emu(100L), Emu(100L), Emu(100L), Emu(300L))  // left == right
        val emptyHeight = RectEMU(Emu(100L), Emu(100L), Emu(300L), Emu(100L)) // top == bottom
        val degenerate = RectEMU(Emu(100L), Emu(100L), Emu(100L), Emu(100L))  // 점

        // When & Then: 어떠한 점도 포함되지 않음
        assertThat(emptyWidth.contains(Emu(100L), Emu(200L))).isFalse()  // x == left == right → false (x < right 위반)
        assertThat(emptyHeight.contains(Emu(200L), Emu(100L))).isFalse() // y == top == bottom → false (y < bottom 위반)
        assertThat(degenerate.contains(Emu(100L), Emu(100L))).isFalse() // 점 → false
    }

    // ========================================================================
    // : RectEMU.EPSILON 상수 검증
    // ========================================================================

    @Test
    fun `EPSILON is 1L`() {
        assertThat(RectEMU.EPSILON).isEqualTo(Emu(1L))
    }

    @Test
    fun `EPSILON is Long type usable with RectEMU Long coordinates`() {
        // EPSILON이 RectEMU(Long 좌표) 산술에 직접 사용 가능함을 검증
        val rect = RectEMU(left = Emu(0), top = Emu(0), right = Emu(100), bottom = Emu(100))
        val expanded = RectEMU(
            left = rect.left,
            top = rect.top,
            right = rect.right + RectEMU.EPSILON,
            bottom = rect.bottom + RectEMU.EPSILON
        )
        assertThat(expanded.right).isEqualTo(Emu(101L))
        assertThat(expanded.bottom).isEqualTo(Emu(101L))
    }

    // ========================================================================
    // RectEMU.union 테스트
    // ========================================================================

    @Test
    fun `union of disjoint rects returns bounding box covering both`() {
        // Given: 서로 교차하지 않는 두 rect
        val rectA = RectEMU(Emu(0L), Emu(0L), Emu(100L), Emu(100L))
        val rectB = RectEMU(Emu(200L), Emu(200L), Emu(300L), Emu(300L))

        // When
        val result = rectA.union(rectB)

        // Then: 둘을 모두 포함하는 최소 bounding rect
        assertThat(result).isEqualTo(RectEMU(Emu(0L), Emu(0L), Emu(300L), Emu(300L)))
    }

    @Test
    fun `union where one rect fully contains the other returns the containing rect`() {
        // Given: rectB 가 rectA 를 완전히 포함
        val rectA = RectEMU(Emu(100L), Emu(100L), Emu(200L), Emu(200L))
        val rectB = RectEMU(Emu(0L), Emu(0L), Emu(300L), Emu(300L))

        // When
        val result = rectA.union(rectB)

        // Then: 더 큰 쪽(rectB)과 동일
        assertThat(result).isEqualTo(rectB)
    }

    @Test
    fun `union of partially overlapping rects returns bounding box of extremes`() {
        // Given: 부분 겹침 두 rect
        val rectA = RectEMU(Emu(0L), Emu(0L), Emu(150L), Emu(150L))
        val rectB = RectEMU(Emu(50L), Emu(50L), Emu(200L), Emu(200L))

        // When
        val result = rectA.union(rectB)

        // Then: left/top 은 min, right/bottom 은 max
        assertThat(result).isEqualTo(RectEMU(Emu(0L), Emu(0L), Emu(200L), Emu(200L)))
    }

    @Test
    fun `union with itself returns an equal rect`() {
        // Given: 자기 자신과의 union
        val rect = RectEMU(Emu(10L), Emu(20L), Emu(300L), Emu(400L))

        // When
        val result = rect.union(rect)

        // Then: 동일한 좌표
        assertThat(result).isEqualTo(rect)
    }

    // ========================================================================
    //   RectEMU.contains Long range testcase
    // ========================================================================

    @Test
    fun `contains handles large EMU coordinates safely (Long range)`() {
        // Given: 대규모 좌표 (A0 페이지 + multi-page 누적 영역, > 2^31 가능)
        //  D3=A 정합 — Long 좌표 안전.
        val rect = RectEMU(
            left = Emu(1_000_000_000L),
            top = Emu(2_000_000_000L),
            right = Emu(3_000_000_000L),
            bottom = Emu(4_000_000_000L)
        )

        // When & Then: 내부 점 → true
        assertThat(rect.contains(Emu(2_000_000_000L), Emu(3_000_000_000L))).isTrue()

        // 경계 좌표 검증 (반열림)
        assertThat(rect.contains(Emu(1_000_000_000L), Emu(2_000_000_000L))).isTrue()  // left/top closed
        assertThat(rect.contains(Emu(3_000_000_000L), Emu(4_000_000_000L))).isFalse() // right/bottom open
    }

    // ============================================================================
    // offset — 네 변을 같은 양만큼 옮긴다
    // ============================================================================

    @Test
    fun `offset moves all four edges by the same amount and keeps the size`() {
        assertThat(RectEMU(Emu(10L), Emu(20L), Emu(110L), Emu(220L)).offset(Emu(5L), Emu(-7L))).isEqualTo(RectEMU(Emu(15L), Emu(13L), Emu(115L), Emu(213L)))
    }

    @Test
    fun `offset by zero returns an equal rect`() {
        assertThat(RectEMU(Emu(10L), Emu(20L), Emu(110L), Emu(220L)).offset(Emu(0L), Emu(0L))).isEqualTo(RectEMU(Emu(10L), Emu(20L), Emu(110L), Emu(220L)))
    }
}
