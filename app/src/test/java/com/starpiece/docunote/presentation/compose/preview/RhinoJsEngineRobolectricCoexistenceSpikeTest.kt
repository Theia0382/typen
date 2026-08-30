package com.starpiece.docunote.presentation.compose.preview

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.javascript.Context
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * `RobolectricTestRunner` 의 AndroidSandbox classloader 안에서도 Rhino 인터프리트 모드
 * 산술 평가가 성립하는지 실측한다.
 *
 * 이 결과는 결정론 기하 엔진의 주 게이트 배치를 (비 Robolectric) 순수 JUnit 으로 할지,
 * Robolectric 실노드 대조와 동거시킬지 정하는 입력 자료일 뿐이다 — [RhinoJsEngineSpikeTest]
 * 가 이미 순수 JUnit 환경에서의 실행 가능성을 확정했으므로, 이 클래스의 성공·실패 어느 쪽도
 * Rhino 반입 자체의 성패를 좌우하지 않는다. 그래서 이 테스트는 평가가 예외 없이 끝났을
 * 때에만 반환값의 정확성을 단언하고(그 경로에서는 실오라클), classloader 상호작용 실패
 * (예: AndroidSandbox 가 씌운 클래스 정의와 Rhino 의 런타임 코드 생성이 충돌하는 경우)는
 * 실패로 보지 않고 결과만 기록한다 — 정보 수집이 이 클래스의 유일한 목적이기 때문이다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class RhinoJsEngineRobolectricCoexistenceSpikeTest : BaseTest() {

    private sealed interface CoexistenceOutcome {
        data class Evaluated(val value: Any) : CoexistenceOutcome
        data class Failed(val throwable: Throwable) : CoexistenceOutcome
    }

    @Test
    fun `Robolectric 클래스 안에서 동일 ES5 산술 평가를 시도하고 결과를 기록한다`() {
        val script = "Math.floor(17.0 / 5.0) * 2.0 + Math.max(3.5, 1.2) - Math.min(10.0, 4.0);"
        val expected = 5.5

        val outcome: CoexistenceOutcome = try {
            val context = Context.enter()
            try {
                context.optimizationLevel = -1
                val scope = context.initStandardObjects()
                CoexistenceOutcome.Evaluated(
                    context.evaluateString(scope, script, "rhino-spike-s1g3", 1, null)
                )
            } finally {
                Context.exit()
            }
        } catch (t: Throwable) {
            CoexistenceOutcome.Failed(t)
        }

        when (outcome) {
            is CoexistenceOutcome.Evaluated -> {
                println("[RhinoJsEngineRobolectricCoexistenceSpikeTest] 평가 성공, 반환값=${outcome.value}")
                assertThat(outcome.value).isInstanceOf(java.lang.Double::class.java)
                assertThat(outcome.value as Double).isEqualTo(expected)
            }
            is CoexistenceOutcome.Failed -> {
                // 배치 결정 입력으로만 기록한다 — 이 분기에서 테스트를 실패시키지 않는다.
                println(
                    "[RhinoJsEngineRobolectricCoexistenceSpikeTest] 평가 실패(정보 기록, 비하중): " +
                        "${outcome.throwable::class.java.name}: ${outcome.throwable.message}"
                )
            }
        }
    }
}
