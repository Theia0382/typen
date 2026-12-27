package com.starpiece.typen.testing.compose

import android.os.Looper
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import org.koin.core.context.stopKoin

/**
 * 테스트를 시작할 때 Compose UI 디스패처가 이미 멈춰 있으면([ComposeDispatcherState.isStuck]) 바로 실패시킨다.
 *
 * 앞선 테스트의 백그라운드 스레드가 정리 뒤에 Compose 상태를 쓰면, 그 통지 작업이 Robolectric 의 테스트 간 초기화에
 * 버려져 디스패처가 멈춘다. 그 뒤 같은 환경의 Compose 테스트는 저마다 60초씩 기다리다 실패하고 원인은 드러나지 않는다.
 * 이 규칙은 기다리지 않고 실패시키며, 멈춘 뒤 처음 시작한 테스트의 바로 앞 테스트를 원인 후보로 알린다.
 *
 * 다른 규칙(Compose 규칙 포함)보다 먼저 확인해야 하므로 가장 바깥에 둔다. Robolectric 환경이 아니면 아무것도 하지 않는다.
 */
internal class StuckComposeDispatcherRule : TestRule {

    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            if (Looper.getMainLooper() != null) {
                if (ComposeDispatcherState.isStuck()) {
                    val suspect = suspectOfStuck ?: previousTest.also { suspectOfStuck = it }
                    // 여기서 실패하면 BaseTest 의 teardown 이 돌지 않는다. Application 이 시작한 Koin 을 멈춰, 다음 테스트가
                    // Koin 중복 시작이 아니라 같은 이유로 실패하게 한다
                    stopKoin()
                    throw AssertionError(
                        "Compose 디스패처가 멈춘 채 테스트가 시작됐다 — 원인 후보: $suspect. " +
                            "그 테스트가 백그라운드 작업을 끝까지 기다리고 정리하는지 본다"
                    )
                }
                suspectOfStuck = null
                previousTest = description.displayName
            }
            base.evaluate()
        }
    }

    private companion object {
        /** 이 Robolectric 환경에서 마지막으로 시작한 테스트. */
        private var previousTest: String? = null

        /** 멈춤을 처음 발견했을 때의 바로 앞 테스트 — 뒤 테스트들도 같은 후보를 알린다. */
        private var suspectOfStuck: String? = null
    }
}
