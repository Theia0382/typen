package com.starpiece.docunote.presentation.compose.screens.fixtures

import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi

/**
 * composable 본문 실행 횟수를 세는 테스트 계측기 — 프로덕션 코드에 후크를 두지 않고 Compose 런타임의
 * 추적 후크([Composer.setTracer])로 관측한다.
 *
 * Compose 컴파일러는 restartable composable 본문마다 `traceEventStart(key, dirty1, dirty2, info)` 호출을
 * 넣고, `info` 에 함수의 정규 이름과 소스 위치를 `"<FQN> (<파일>:<줄>)"` 형태로 담는다. [install] 뒤
 * 그 호출 중 `info` 가 `"<접두사> ("` 로 시작하는 것을 접두사별로 센다 — 접두사를 함수 FQN 으로 주면
 * 같은 이름의 다른 함수(다른 패키지)와 섞이지 않는다.
 *
 * **공허 통과 방지**: 테스트 빌드에 추적 호출이 없으면 모든 수가 0 으로 남는다. 이 계측기를 쓰는 테스트는
 * 최초 composition 뒤 대상 수가 1 이상임을 먼저 단언해야 한다.
 *
 * **수명**: 추적 후크는 프로세스 전역이다. [install] 과 [uninstall] 을 `@Before` / `@After` 로 짝지어
 * 테스트 사이에 누수되지 않게 한다. 런타임에 현재 tracer 를 읽는 공개 API 가 없고 `setTracer` 는 null 을
 * 받지 않으며 앱은 tracer 를 설치하지 않으므로, 해제는 추적 진행 중이 아님(`isTraceInProgress() = false`)을
 * 답하는 빈 tracer 로 바꿔 끼운다 — tracer 가 없을 때와 같은 동작이다.
 *
 * @param targets 셀 composable 의 FQN 목록(예: `"com.starpiece.docunote.presentation.compose.screens.layers.CursorLayer"`).
 */
@OptIn(InternalComposeTracingApi::class)
class CompositionCountTracer(private val targets: List<String>) {

    private val counts = HashMap<String, Int>()

    private val tracer = object : CompositionTracer {
        override fun isTraceInProgress(): Boolean = true

        override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
            for (target in targets) {
                if (info.startsWith("$target (")) {
                    synchronized(counts) { counts[target] = (counts[target] ?: 0) + 1 }
                }
            }
        }

        override fun traceEventEnd() = Unit
    }

    /** 추적 후크를 설치한다. */
    fun install() {
        Composer.setTracer(tracer)
    }

    /** 추적 후크를 해제한다 — 추적을 끈 빈 tracer 로 바꿔 끼운다. */
    fun uninstall() {
        Composer.setTracer(InactiveTracer)
    }

    /** [target] 의 본문 실행 횟수 — 아직 실행되지 않았으면 0. */
    fun count(target: String): Int = synchronized(counts) { counts[target] ?: 0 }
}

/** 추적 진행 중이 아님을 답하는 빈 tracer — 런타임이 추적 호출을 건너뛴다. */
@OptIn(InternalComposeTracingApi::class)
private object InactiveTracer : CompositionTracer {
    override fun isTraceInProgress(): Boolean = false
    override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) = Unit
    override fun traceEventEnd() = Unit
}
