package com.starpiece.typen.renderbaseline

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * [RenderBaselineUpdate.resolve] — 기준을 다시 쓰는 모드는 표준 개발 환경(`standard`)에서만 받는다.
 *
 * 표지 값은 `tools/dev-env/run.sh` 와 맺은 약속이라 상수가 아니라 리터럴로 쓴다 — 한쪽 값만 바뀌면 여기서 드러난다.
 */
class RenderBaselineUpdateTest {

    @Test
    fun `표준 환경 밖에서는 기준 그림을 다시 쓰지 않는다`() {
        val error = assertThrows(IllegalStateException::class.java) { RenderBaselineUpdate.resolve("images", "") }
        assertThat(error).hasMessageThat().contains("tools/dev-env/run.sh")
    }

    @Test
    fun `표준 환경 밖에서는 기준 문서를 다시 쓰지 않는다`() {
        assertThrows(IllegalStateException::class.java) { RenderBaselineUpdate.resolve("document", "") }
    }

    @Test
    fun `에뮬레이션으로 도는 표준 환경에서는 기준을 다시 쓰지 않는다`() {
        val error = assertThrows(IllegalStateException::class.java) { RenderBaselineUpdate.resolve("images", "emulated") }
        assertThat(error).hasMessageThat().contains("에뮬레이션")
    }

    @Test
    fun `표지는 대소문자까지 정확히 맞아야 한다`() {
        val error = assertThrows(IllegalStateException::class.java) { RenderBaselineUpdate.resolve("images", "Standard") }
        assertThat(error).hasMessageThat().contains("tools/dev-env/run.sh")
    }

    @Test
    fun `표준 환경에서는 기준 그림을 다시 쓴다`() {
        assertThat(RenderBaselineUpdate.resolve("images", "standard")).isEqualTo(RenderBaselineUpdate.IMAGES)
    }

    @Test
    fun `표준 환경에서는 기준 문서를 다시 쓴다`() {
        assertThat(RenderBaselineUpdate.resolve("document", "standard")).isEqualTo(RenderBaselineUpdate.DOCUMENT)
    }

    @Test
    fun `비교는 표준 환경 밖에서도 돈다`() {
        assertThat(RenderBaselineUpdate.resolve("", "")).isEqualTo(RenderBaselineUpdate.NONE)
    }

    @Test
    fun `모르는 갱신 옵션은 환경과 상관없이 거부한다`() {
        assertThrows(IllegalArgumentException::class.java) { RenderBaselineUpdate.resolve("imgs", "standard") }
        assertThrows(IllegalArgumentException::class.java) { RenderBaselineUpdate.resolve("imgs", "") }
    }
}
