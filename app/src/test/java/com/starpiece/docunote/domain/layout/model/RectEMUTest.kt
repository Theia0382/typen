package com.starpiece.docunote.domain.layout.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.layout.CoordinateValidator
import org.junit.Test

/**
 * RectEMU 단위 테스트
 *
 *  (P1): RectEMU 유효성 검증
 */
class RectEMUTest : BaseTest() {

    // ========================================================================
    //  (P1): RectEMU.validate 테스트
    // ========================================================================

    @Test
    fun `validate should accept valid non-negative coordinates`() {
        // Given: 유효한 RectEMU
        //    (-5 = A) — MAX_EMU_COORDINATE Long 격상 후 .toLong 변환 부재.
        val validRects = listOf(
            RectEMU(0, 0, 100, 100),
            RectEMU(100, 100, 200, 200),
            RectEMU(0, 0, 1_000_000, 1_000_000),
            RectEMU(0, 0, CoordinateValidator.MAX_EMU_COORDINATE, CoordinateValidator.MAX_EMU_COORDINATE)
        )

        // When & Then: 예외 없이 검증 통과
        validRects.forEach { rect ->
            rect.validate() // 예외 없음
            assertThat(rect.isValid()).isTrue()
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `validate should reject negative left`() {
        // Given: 음수 left
        val rect = RectEMU(-100, 0, 100, 100)

        // When: 검증 시도
        rect.validate()

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `validate should reject negative top`() {
        // Given: 음수 top
        val rect = RectEMU(0, -100, 100, 100)

        // When: 검증 시도
        rect.validate()

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `validate should reject negative right`() {
        // Given: 음수 right
        val rect = RectEMU(0, 0, -100, 100)

        // When: 검증 시도
        rect.validate()

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `validate should reject negative bottom`() {
        // Given: 음수 bottom
        val rect = RectEMU(0, 0, 100, -100)

        // When: 검증 시도
        rect.validate()

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `validate should reject left greater than right`() {
        // Given: left > right (음수 width)
        val rect = RectEMU(200, 0, 100, 100)

        // When: 검증 시도
        rect.validate()

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `validate should reject top greater than bottom`() {
        // Given: top > bottom (음수 height)
        val rect = RectEMU(0, 200, 100, 100)

        // When: 검증 시도
        rect.validate()

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `validate should reject left exceeding MAX_EMU_COORDINATE`() {
        // Given: left 최대값 초과
        //    (-5 = A) — MAX_EMU_COORDINATE Long 격상 후 .toLong 변환 부재.
        val rect = RectEMU(CoordinateValidator.MAX_EMU_COORDINATE + 1L, 0L, CoordinateValidator.MAX_EMU_COORDINATE + 100L, 100L)

        // When: 검증 시도
        rect.validate()

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `validate should reject right exceeding MAX_EMU_COORDINATE`() {
        // Given: right 최대값 초과
        val rect = RectEMU(0L, 0L, CoordinateValidator.MAX_EMU_COORDINATE + 1L, 100L)

        // When: 검증 시도
        rect.validate()

        // Then: IllegalArgumentException 발생
    }

    @Test
    fun `validate should accept boundary value MAX_EMU_COORDINATE`() {
        // Given: 경계값 MAX_EMU_COORDINATE
        val rect = RectEMU(0L, 0L, CoordinateValidator.MAX_EMU_COORDINATE, CoordinateValidator.MAX_EMU_COORDINATE)

        // When: 검증 실행
        rect.validate()

        // Then: 예외 없이 통과
        assertThat(rect.isValid()).isTrue()
    }

    @Test
    fun `isValid should return false for invalid rect without throwing exception`() {
        // Given: 유효하지 않은 RectEMU들
        //    (-5 = A) — MAX_EMU_COORDINATE Long 격상 후 .toLong 변환 부재.
        val invalidRects = listOf(
            RectEMU(-100, 0, 100, 100),           // 음수 left
            RectEMU(200, 0, 100, 100),            // left > right
            RectEMU(0L, 0L, CoordinateValidator.MAX_EMU_COORDINATE + 1L, 100L) // 최대값 초과
        )

        // When & Then: 예외 없이 false 반환
        invalidRects.forEach { rect ->
            assertThat(rect.isValid()).isFalse()
        }
    }

    @Test
    fun `isValid should return true for valid rect`() {
        // Given: 유효한 RectEMU
        val validRect = RectEMU(0, 0, 100, 100)

        // When: isValid() 호출
        val result = validRect.isValid()

        // Then: true 반환
        assertThat(result).isTrue()
    }

    @Test
    fun `validate exception message should include coordinate name and value`() {
        // Given: 음수 left를 가진 RectEMU
        val rect = RectEMU(-50, 0, 100, 100)

        // When: 검증 시도 및 예외 캡처
        try {
            rect.validate()
            org.junit.Assert.fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            // Then: 예외 메시지에 "left", 값 포함
            assertThat(e.message).contains("left")
            assertThat(e.message).contains("-50")
        }
    }

    @Test
    fun `validate exception message for inverted rect should include both coordinates`() {
        // Given: left > right인 RectEMU
        val rect = RectEMU(200, 0, 100, 100)

        // When: 검증 시도 및 예외 캡처
        try {
            rect.validate()
            org.junit.Assert.fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            // Then: 예외 메시지에 "left", "right", 값들 포함
            assertThat(e.message).contains("left")
            assertThat(e.message).contains("right")
            assertThat(e.message).contains("200")
            assertThat(e.message).contains("100")
        }
    }

    // ========================================================================
    // RectEMU.ensurePositive() 테스트
    // ========================================================================

    @Test
    fun `ensurePositive returns this when already positive`() {
        // Given: width > 0 && height > 0
        val rect = RectEMU(100L, 200L, 500L, 600L)

        // When
        val result = rect.ensurePositive()

        // Then: 동일 인스턴스 반환 (불필요한 인스턴스 생성 방지)
        assertThat(result).isSameInstanceAs(rect)
    }

    @Test
    fun `ensurePositive pads right when width is zero`() {
        // Given: left == right (width = 0)
        val rect = RectEMU(100L, 200L, 100L, 600L)

        // When
        val result = rect.ensurePositive()

        // Then: right = left + EPSILON
        assertThat(result.left).isEqualTo(100L)
        assertThat(result.right).isEqualTo(100L + RectEMU.EPSILON)
        assertThat(result.top).isEqualTo(200L)
        assertThat(result.bottom).isEqualTo(600L)
        assertThat(result.width).isGreaterThan(0L)
    }

    @Test
    fun `ensurePositive pads bottom when height is zero`() {
        // Given: top == bottom (height = 0)
        val rect = RectEMU(100L, 200L, 500L, 200L)

        // When
        val result = rect.ensurePositive()

        // Then: bottom = top + EPSILON
        assertThat(result.left).isEqualTo(100L)
        assertThat(result.right).isEqualTo(500L)
        assertThat(result.top).isEqualTo(200L)
        assertThat(result.bottom).isEqualTo(200L + RectEMU.EPSILON)
        assertThat(result.height).isGreaterThan(0L)
    }

    @Test
    fun `ensurePositive pads both when point rect`() {
        // Given: width = 0 && height = 0 (단일 점)
        val rect = RectEMU(300L, 400L, 300L, 400L)

        // When
        val result = rect.ensurePositive()

        // Then: right + bottom 모두 padded
        assertThat(result.left).isEqualTo(300L)
        assertThat(result.right).isEqualTo(300L + RectEMU.EPSILON)
        assertThat(result.top).isEqualTo(400L)
        assertThat(result.bottom).isEqualTo(400L + RectEMU.EPSILON)
        assertThat(result.width).isGreaterThan(0L)
        assertThat(result.height).isGreaterThan(0L)
    }

    @Test
    fun `ensurePositive pads when right less than left`() {
        // Given: right < left (negative width)
        val rect = RectEMU(500L, 200L, 100L, 600L)

        // When
        val result = rect.ensurePositive()

        // Then: right = left + EPSILON
        assertThat(result.right).isEqualTo(500L + RectEMU.EPSILON)
        assertThat(result.bottom).isEqualTo(600L)
    }

    @Test
    fun `ensurePositive preserves left and top unchanged`() {
        // Given: 패딩이 필요한 경우에도 left, top 보존
        val rect = RectEMU(1000L, 2000L, 1000L, 2000L)

        // When
        val result = rect.ensurePositive()

        // Then
        assertThat(result.left).isEqualTo(1000L)
        assertThat(result.top).isEqualTo(2000L)
    }

    // ========================================================================
    //    (D8 = C, -6 = A):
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
        val rect = RectEMU(100L, 100L, 300L, 300L)

        // When & Then: 내부 점 → true
        assertThat(rect.contains(101L, 101L)).isTrue()  // 좌상단 인접 내부
        assertThat(rect.contains(200L, 200L)).isTrue()  // 중앙
        assertThat(rect.contains(299L, 299L)).isTrue()  // 우하단 인접 내부 (right - 1, bottom - 1)
    }

    @Test
    fun `contains returns true for points exactly on left and top edges (closed boundary)`() {
        // Given: rect = (100, 100) ~ (300, 300)
        val rect = RectEMU(100L, 100L, 300L, 300L)

        // When & Then: left / top 경계 → 포함 (반열림 닫힌 쪽)
        assertThat(rect.contains(100L, 100L)).isTrue()  // 좌상단 꼭지점
        assertThat(rect.contains(100L, 200L)).isTrue()  // left 경계 위 (y 중앙)
        assertThat(rect.contains(200L, 100L)).isTrue()  // top 경계 위 (x 중앙)
        assertThat(rect.contains(100L, 299L)).isTrue()  // left 경계 + bottom 인접 내부
    }

    @Test
    fun `contains returns false for points exactly on right and bottom edges (open boundary)`() {
        // Given: rect = (100, 100) ~ (300, 300)
        val rect = RectEMU(100L, 100L, 300L, 300L)

        // When & Then: right / bottom 경계 → 제외 (반열림 열린 쪽)
        assertThat(rect.contains(300L, 200L)).isFalse()  // right 경계 위 (y 중앙) — 제외
        assertThat(rect.contains(200L, 300L)).isFalse()  // bottom 경계 위 (x 중앙) — 제외
        assertThat(rect.contains(300L, 300L)).isFalse()  // 우하단 꼭지점 — 제외
        assertThat(rect.contains(300L, 100L)).isFalse()  // 우상단 꼭지점 (right + top) — right 제외
        assertThat(rect.contains(100L, 300L)).isFalse()  // 좌하단 꼭지점 (left + bottom) — bottom 제외
    }

    @Test
    fun `contains returns false for points outside rect`() {
        // Given: rect = (100, 100) ~ (300, 300)
        val rect = RectEMU(100L, 100L, 300L, 300L)

        // When & Then: 외부 점 → false
        assertThat(rect.contains(99L, 200L)).isFalse()   // left 외부
        assertThat(rect.contains(200L, 99L)).isFalse()   // top 외부
        assertThat(rect.contains(301L, 200L)).isFalse()  // right 외부
        assertThat(rect.contains(200L, 301L)).isFalse()  // bottom 외부
        assertThat(rect.contains(50L, 50L)).isFalse()    // 좌상단 멀리
        assertThat(rect.contains(500L, 500L)).isFalse()  // 우하단 멀리
    }

    @Test
    fun `contains adjacent rectangles share boundary without overlap`() {
        // Given: 인접 영역 A=[100,300) × [100,300), B=[300,500) × [100,300)
        //   - A 의 right 와 B 의 left 가 동일 (300) — 반열림 정합 시 단 하나만 hit
        val rectA = RectEMU(100L, 100L, 300L, 300L)
        val rectB = RectEMU(300L, 100L, 500L, 300L)

        // When & Then: x=300 (공유 경계) → A 제외 (right open), B 포함 (left closed)
        assertThat(rectA.contains(300L, 200L)).isFalse()  // A 의 right 경계 → 제외
        assertThat(rectB.contains(300L, 200L)).isTrue()   // B 의 left 경계 → 포함
        // → 인접 영역 hit 중복 0 ( 정정 효과)

        // 내부 확인 (sanity check)
        assertThat(rectA.contains(200L, 200L)).isTrue()
        assertThat(rectB.contains(400L, 200L)).isTrue()
    }

    @Test
    fun `contains returns false for empty rect (width or height zero)`() {
        // Given: 너비 0 또는 높이 0 — 반열림 의미 상 어떠한 점도 포함하지 않음
        val emptyWidth = RectEMU(100L, 100L, 100L, 300L)  // left == right
        val emptyHeight = RectEMU(100L, 100L, 300L, 100L) // top == bottom
        val degenerate = RectEMU(100L, 100L, 100L, 100L)  // 점

        // When & Then: 어떠한 점도 포함되지 않음
        assertThat(emptyWidth.contains(100L, 200L)).isFalse()  // x == left == right → false (x < right 위반)
        assertThat(emptyHeight.contains(200L, 100L)).isFalse() // y == top == bottom → false (y < bottom 위반)
        assertThat(degenerate.contains(100L, 100L)).isFalse() // 점 → false
    }

    // ========================================================================
    // : RectEMU.EPSILON 상수 검증
    // ========================================================================

    @Test
    fun `EPSILON is 1L`() {
        assertThat(RectEMU.EPSILON).isEqualTo(1L)
    }

    @Test
    fun `EPSILON is Long type usable with RectEMU Long coordinates`() {
        // EPSILON이 RectEMU(Long 좌표) 산술에 직접 사용 가능함을 검증
        val rect = RectEMU(left = 0, top = 0, right = 100, bottom = 100)
        val expanded = RectEMU(
            left = rect.left,
            top = rect.top,
            right = rect.right + RectEMU.EPSILON,
            bottom = rect.bottom + RectEMU.EPSILON
        )
        assertThat(expanded.right).isEqualTo(101L)
        assertThat(expanded.bottom).isEqualTo(101L)
    }

    // ========================================================================
    //    (D8 = C, -6 = A):
    //   RectEMU.contains Long range testcase
    // ========================================================================

    // ========================================================================
    // RectEMU.union 테스트
    // ========================================================================

    @Test
    fun `union of disjoint rects returns bounding box covering both`() {
        // Given: 서로 교차하지 않는 두 rect
        val rectA = RectEMU(0L, 0L, 100L, 100L)
        val rectB = RectEMU(200L, 200L, 300L, 300L)

        // When
        val result = rectA.union(rectB)

        // Then: 둘을 모두 포함하는 최소 bounding rect
        assertThat(result).isEqualTo(RectEMU(0L, 0L, 300L, 300L))
    }

    @Test
    fun `union where one rect fully contains the other returns the containing rect`() {
        // Given: rectB 가 rectA 를 완전히 포함
        val rectA = RectEMU(100L, 100L, 200L, 200L)
        val rectB = RectEMU(0L, 0L, 300L, 300L)

        // When
        val result = rectA.union(rectB)

        // Then: 더 큰 쪽(rectB)과 동일
        assertThat(result).isEqualTo(rectB)
    }

    @Test
    fun `union of partially overlapping rects returns bounding box of extremes`() {
        // Given: 부분 겹침 두 rect
        val rectA = RectEMU(0L, 0L, 150L, 150L)
        val rectB = RectEMU(50L, 50L, 200L, 200L)

        // When
        val result = rectA.union(rectB)

        // Then: left/top 은 min, right/bottom 은 max
        assertThat(result).isEqualTo(RectEMU(0L, 0L, 200L, 200L))
    }

    @Test
    fun `union with itself returns an equal rect`() {
        // Given: 자기 자신과의 union
        val rect = RectEMU(10L, 20L, 300L, 400L)

        // When
        val result = rect.union(rect)

        // Then: 동일한 좌표
        assertThat(result).isEqualTo(rect)
    }

    @Test
    fun `contains handles large EMU coordinates safely (Long range)`() {
        // Given: 대규모 좌표 (A0 페이지 + multi-page 누적 영역, > 2^31 가능)
        //  D3=A 정합 — Long 좌표 안전.
        val rect = RectEMU(
            left = 1_000_000_000L,
            top = 2_000_000_000L,
            right = 3_000_000_000L,
            bottom = 4_000_000_000L
        )

        // When & Then: 내부 점 → true
        assertThat(rect.contains(2_000_000_000L, 3_000_000_000L)).isTrue()

        // 경계 좌표 검증 (반열림)
        assertThat(rect.contains(1_000_000_000L, 2_000_000_000L)).isTrue()  // left/top closed
        assertThat(rect.contains(3_000_000_000L, 4_000_000_000L)).isFalse() // right/bottom open
    }
}
