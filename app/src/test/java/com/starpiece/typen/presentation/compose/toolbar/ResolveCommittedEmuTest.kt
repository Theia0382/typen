package com.starpiece.typen.presentation.compose.toolbar

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import com.starpiece.typen.document.Emu

/**
 * [resolveCommittedEmu] 경계 단위 케이스 (P20) — mm ↔ EMU 표시 포맷 왕복에서 생기는
 * ±1 EMU 드리프트 흡수 규칙을 순수 함수 수준에서 직접 단언한다(Robolectric 불요 —
 * plain JUnit4).
 *
 * `resolveCommittedEmu` 는 이 이슈에서 새로 도입된 함수라 이 파일의 케이스는 "회귀 재현"
 * 이 아니라 새 순수 함수의 경계 정확성을 고정하는 통상 단위 테스트다 — pre-fix RED 대상은
 * `LayoutTabMarginCommitTest` 의 W1 compose 가드가 담당한다(그 가드는 `resolveCommittedEmu`
 * 존재 여부와 무관하게 UI commit 경로 자체의 값 동일성을 잰다).
 */
class ResolveCommittedEmuTest {

    @Test
    fun `diff of zero is identity via the equality branch`() {
        val result = resolveCommittedEmu(parsedEmu = Emu(2_664_000L), currentEmu = Emu(2_664_000L))

        assertWithMessage("차이가 0 이면 currentEmu 를 그대로 반환해야 한다 — 실제=${result.value}")
            .that(result.value)
            .isEqualTo(2_664_000L)
    }

    @Test
    fun `diff of plus one is absorbed to currentEmu`() {
        // 절사 cap 리터럴(2,663,999) 이 표시 포맷 왕복에서 +1 EMU 로 드리프트하는 실측 사례.
        val result = resolveCommittedEmu(parsedEmu = Emu(2_664_000L), currentEmu = Emu(2_663_999L))

        assertWithMessage(
            "차이가 +1 EMU 면 드리프트로 간주해 currentEmu(2,663,999) 로 흡수해야 한다 — 실제=${result.value}"
        )
            .that(result.value)
            .isEqualTo(2_663_999L)
    }

    @Test
    fun `diff of minus one is absorbed to currentEmu symmetrically`() {
        val result = resolveCommittedEmu(parsedEmu = Emu(2_663_998L), currentEmu = Emu(2_663_999L))

        assertWithMessage(
            "차이가 -1 EMU 인 대칭 방향도 currentEmu(2,663,999) 로 흡수해야 한다 — 실제=${result.value}"
        )
            .that(result.value)
            .isEqualTo(2_663_999L)
    }

    @Test
    fun `diff of plus two is a real edit and passes through as parsedEmu`() {
        // 0.1mm = 3,600 EMU 이므로 ±2 EMU 는 최소 유효 편집(0.1mm)의 1/1800 에 불과하지만,
        // tolerance 상한(±1)을 벗어나므로 실 편집으로 취급해 흡수하지 않아야 한다.
        val result = resolveCommittedEmu(parsedEmu = Emu(2_664_001L), currentEmu = Emu(2_663_999L))

        assertWithMessage(
            "차이가 +2 EMU 면 드리프트 tolerance(±1)를 벗어나 parsedEmu(2,664,001) 를 그대로 " +
                "반환해야 한다 — 실제=${result.value}"
        )
            .that(result.value)
            .isEqualTo(2_664_001L)
    }

    @Test
    fun `diff of minus two is a real edit and passes through as parsedEmu`() {
        val result = resolveCommittedEmu(parsedEmu = Emu(2_663_997L), currentEmu = Emu(2_663_999L))

        assertWithMessage(
            "차이가 -2 EMU 면 드리프트 tolerance(±1)를 벗어나 parsedEmu(2,663,997) 를 그대로 " +
                "반환해야 한다 — 실제=${result.value}"
        )
            .that(result.value)
            .isEqualTo(2_663_997L)
    }
}
