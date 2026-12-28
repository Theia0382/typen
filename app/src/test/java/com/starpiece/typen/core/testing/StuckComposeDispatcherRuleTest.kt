package com.starpiece.typen.core.testing

import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.robolectric.RobolectricTestRunner

/** [StuckComposeDispatcherRule] 이 멈춘 디스패처에서만 테스트를 실패시키는지 본다. */
@RunWith(RobolectricTestRunner::class)
class StuckComposeDispatcherRuleTest : BaseTest() {

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `a test starting with a stuck dispatcher fails without running and names the previous test`() {
        // 이 환경의 디스패처를 만든다
        runComposeUiTest { setContent { BasicText("dispatcher") } }
        val rule = StuckComposeDispatcherRule()
        var ran = 0
        val body = object : Statement() {
            override fun evaluate() {
                ran++
            }
        }

        // 대조 — 멈추지 않았으면 본문이 돈다
        rule.apply(body, Description.createTestDescription("p.Culprit", "leaks")).evaluate()
        assertThat(ran).isEqualTo(1)

        // 앱의 Application 은 Koin 을 시작해 둔다 — 그렇지 않은 환경에서는 여기서 시작해 같은 상태를 만든다
        if (GlobalContext.getOrNull() == null) startKoin { }

        // 콜백 없이 예약 플래그만 선 상태 = 멈춤
        ComposeDispatcherState.trampolineScheduled = true
        try {
            repeat(2) {
                val error = assertThrows(AssertionError::class.java) {
                    rule.apply(body, Description.createTestDescription("p.Victim", "later$it")).evaluate()
                }
                assertThat(error).hasMessageThat().contains("leaks(p.Culprit)")
                // 남겨 두면 다음 테스트가 Koin 중복 시작으로 실패해 이유가 가려진다
                assertThat(GlobalContext.getOrNull()).isNull()
            }
            assertThat(ran).isEqualTo(1)
        } finally {
            ComposeDispatcherState.trampolineScheduled = false
        }
    }
}
