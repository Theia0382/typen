package com.starpiece.typen.presentation.input

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Test

/**
 * [ShapeToolRelease.shouldRelease] — 도형 도구는 그리기 완결 횟수가 늘 때만, 그리고 도형 도구가 무장돼 있을 때만 풀린다.
 *
 * | 직전 → 지금 | 입력 모드 | 풀림 |
 * |---|---|---|
 * | 3 → 4 | 도형 도구 | 예 |
 * | 3 → 3 (취소 — 완결 아님) | 도형 도구 | 아니오 |
 * | 3 → 4 | 텍스트 입력(이미 나감) | 아니오 |
 */
class ShapeToolReleaseTest : BaseTest() {

    @Test
    fun `완결 횟수가 늘면 무장된 도형 도구를 푼다`() {
        assertThat(ShapeToolRelease.shouldRelease(3L, 4L, InputMode.ShapeDrawing)).isTrue()
    }

    @Test
    fun `완결 횟수가 그대로면 풀지 않는다`() {
        assertThat(ShapeToolRelease.shouldRelease(3L, 3L, InputMode.ShapeDrawing)).isFalse()
    }

    @Test
    fun `이미 다른 모드로 나갔으면 덮어쓰지 않는다`() {
        assertThat(ShapeToolRelease.shouldRelease(3L, 4L, InputMode.TextInput)).isFalse()
    }
}
