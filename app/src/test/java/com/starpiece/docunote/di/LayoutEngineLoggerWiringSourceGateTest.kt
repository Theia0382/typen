package com.starpiece.docunote.di

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * `ViewModelModule` 의 `LayoutEngine` factory 결선 소스 드리프트 게이트 — D5(domain `Logger`
 * 주입) 의 마지막 이음매(화면 조립이 실제로 `Logger` 를 넘기는가)를 자동 증거로 닫는다.
 *
 * # 왜 소스 텍스트 게이트인가
 *
 * `LayoutEngineImpl` 생성자의 `logger` 파라미터는 default `NoOpLogger` 를 가지므로, DI 그래프를
 * 실기동하는 테스트라도 `logger` 인자를 아예 생략한 채로도 컴파일·기동 모두 성공한다 — "함수는
 * 옳은데 배선을 빠뜨린" 결함이 다른 모든 스위트를 GREEN 인 채로 통과한다. `LayoutEngineImpl`
 * 안 이음매 불일치 감지(`I-LE3`) 자체의 계약은 단위 오라클
 * (`LayoutEngineImplSeamMismatchLoggingTest`)이 봉인하지만, 그 오라클은 `logger` 를 직접
 * 주입해 자기 트리에서만 검증하므로 `ViewModelModule` 결선은 어느 값 오라클도 덮지 않는다. 그
 * 공백을 소스 텍스트의 구조적 정규식으로 메운다(선례
 * `presentation/compose/screens/editor/EditorLoadWiringSourceGateTest` — 같은 방식으로 결선
 * 존재를 소스 텍스트로 스캔한다).
 *
 * # 오라클 성격 — "존재 게이트" 한계 (ADR-0051)
 *
 * "결선이 `Logger` SSoT 조회를 인자로 넘기는가" 만 재고 실행 의미는 재지 않는다 — Koin 이 실제로
 * 어떤 `Logger` 구현체를 해석해 주입하는지, 그 구현체가 무엇을 로그하는지는 이 게이트의 판정
 * 범위 밖이다. denylist 가 아니라 구조적 형태 매칭이므로, 결선을 리터럴/별도 사본으로 바꾸는
 * 변경은 표현을 어떻게 고르든 매칭 실패로 드러난다.
 */
class LayoutEngineLoggerWiringSourceGateTest {

    private val viewModelModuleSource: String by lazy { File(VIEW_MODEL_MODULE_SOURCE_PATH).readText() }

    /** `LayoutEngineImpl(` 호출 블록이 `logger` 인자로 `Logger` SSoT 조회를 실제로 넘긴다. */
    @Test
    fun layoutEngineFactoryIsWiredToTheLoggerSsot() {
        val block = Regex("""LayoutEngineImpl\(([\s\S]{0,400}?)\n \)""")
            .find(viewModelModuleSource)
            ?.groupValues?.get(1)
        assertWithMessage(
            "ViewModelModule 소스에서 LayoutEngineImpl( 호출 블록을 찾지 못했다 — LayoutEngine" +
                " factory 결선이 제거됐거나 형태가 이탈했다"
        ).that(block).isNotNull()

        assertWithMessage(
            "LayoutEngineImpl 호출의 logger 인자가 Logger 조회에 결선돼 있지 않다 — 인자가" +
                " 생략되면 default NoOpLogger 로 조용히 퇴화해도 컴파일·기동 모두 성공하므로" +
                " I-LE3 감지가 화면에서 관측되지 않는다 — 실제 블록=$block"
        )
            .that(block)
            .containsMatch("""logger\s*=\s*get(<Logger>)?\(\s*\)""")
    }

    private companion object {
        private const val VIEW_MODEL_MODULE_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/di/ViewModelModule.kt"
    }
}
