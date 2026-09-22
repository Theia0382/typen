package com.starpiece.docunote.presentation.compose.screens.layers

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * G8 — [revealFadeFactor] 리터럴 오라클(D3=B·D7=B). 프레임워크·Compose 어느 것에도 의존하지
 * 않는 순수 함수이므로 산술 리터럴로 직접 검증한다 — [revealFadeFactor] 자신을 호출해 기대값을
 * 만드는 전방 산식 재유도는 하지 않는다.
 *
 * D7=B 값: hold 400ms + fade 400ms(선형) = 총 800ms.
 */
class RevealFadeFactorTest {

    @Test
    fun `elapsed 0 returns peak factor`() {
        assertThat(revealFadeFactor(0L)).isEqualTo(1f)
    }

    @Test
    fun `elapsed at end of hold returns peak factor`() {
        assertThat(revealFadeFactor(400L)).isEqualTo(1f)
    }

    @Test
    fun `elapsed at hold plus half fade returns half factor`() {
        assertThat(revealFadeFactor(600L)).isEqualTo(0.5f)
    }

    @Test
    fun `elapsed at hold plus fade returns zero factor`() {
        assertThat(revealFadeFactor(800L)).isEqualTo(0f)
    }

    @Test
    fun `elapsed beyond total duration returns zero factor`() {
        assertThat(revealFadeFactor(5_000L)).isEqualTo(0f)
    }

    @Test
    fun `negative elapsed returns peak factor`() {
        assertThat(revealFadeFactor(-100L)).isEqualTo(1f)
    }
}
