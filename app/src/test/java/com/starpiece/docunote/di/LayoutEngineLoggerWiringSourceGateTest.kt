package com.starpiece.docunote.di

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.testing.stripKotlinComments
import org.junit.Test
import java.io.File

/**
 * 레이아웃 엔진 `Logger` 결선 소스 드리프트 게이트 — 렌더 스택 조립 함수가 만드는 레이아웃 엔진(편집 화면 · PDF · 썸네일
 * 공통)이 실제로 DI 의 `Logger` 를 받는가를 소스 텍스트로 본다.
 *
 * # 왜 소스 텍스트 게이트인가
 *
 * `LayoutEngineImpl` 생성자의 `logger` 파라미터는 기본값 `NoOpLogger` 를 가지므로, 결선에서 `logger` 인자를 빠뜨려도
 * 컴파일 · 기동 모두 성공한다 — "함수는 옳은데 배선을 빠뜨린" 결함이 다른 모든 스위트를 통과한다. 레이아웃 엔진 안의
 * 이음매 불일치 감지(`I-LE3`) 자체는 단위 오라클(`LayoutEngineImplSeamMismatchLoggingTest`)이 `logger` 를 직접 주입해
 * 봉인하지만, 앱 조립이 그 `logger` 를 넘기는지는 어느 값 오라클도 덮지 않는다. 그 공백을 세 결선 지점의 구조적 정규식으로
 * 메운다:
 *
 * 1. 조립 함수의 `LayoutEngineImpl(` 블록이 `logger = logger` 를 넘긴다
 * 2. DI 의 `RenderStackAssembler(` 블록이 `logger = get()` 을 넘긴다
 * 3. 조립 함수 생성자의 `logger: Logger` 에 기본값이 없다 — 기본값이 있으면 2 를 빠뜨려도 컴파일된다
 *
 * # 오라클 성격 — "존재 게이트" 한계 (ADR-0051)
 *
 * "결선이 `Logger` SSoT 조회를 인자로 넘기는가" 만 재고 실행 의미는 재지 않는다 — Koin 이 실제로 어떤 `Logger` 구현체를
 * 주입하는지, 그 구현체가 무엇을 로그하는지는 판정 범위 밖이다. denylist 가 아니라 구조적 형태 매칭이므로, 결선을
 * 리터럴 · 별도 사본으로 바꾸는 변경은 표현을 어떻게 고르든 매칭 실패로 드러난다.
 */
class LayoutEngineLoggerWiringSourceGateTest {

    // 주석을 걷고 읽는다 — KDoc 이 결선 문면을 예시로 적어도 실제 코드로 오인하지 않는다.
    private val assemblerSource: String by lazy { stripKotlinComments(File(RENDER_STACK_ASSEMBLER_SOURCE_PATH).readText()) }
    private val presentationModuleSource: String by lazy {
        stripKotlinComments(File(PRESENTATION_MODULE_SOURCE_PATH).readText())
    }

    @Test
    fun `조립 함수의 LayoutEngineImpl 블록이 생성자로 받은 logger 를 넘긴다`() {
        val block = LAYOUT_ENGINE_BLOCK.find(assemblerSource)?.groupValues?.get(1)
        assertWithMessage(
            "RenderStackAssembler 소스에서 LayoutEngineImpl( 호출 블록을 찾지 못했다 — 조립이 옮겨 갔거나 형태가 이탈했다"
        ).that(block).isNotNull()

        assertWithMessage(
            "LayoutEngineImpl 호출의 logger 인자가 조립 함수의 logger 에 결선돼 있지 않다 — 인자가 생략되면 기본값" +
                " NoOpLogger 로 조용히 퇴화해도 컴파일 · 기동 모두 성공한다 — 실제 블록=$block"
        ).that(block).containsMatch(LOGGER_FORWARD.pattern)
    }

    @Test
    fun `DI 의 RenderStackAssembler 블록이 Logger 조회를 넘긴다`() {
        val block = ASSEMBLER_REGISTRATION_BLOCK.find(presentationModuleSource)?.groupValues?.get(1)
        assertWithMessage(
            "PresentationModule 소스에서 RenderStackAssembler( 등록 블록을 찾지 못했다 — 등록이 옮겨 갔거나 형태가 이탈했다"
        ).that(block).isNotNull()

        assertWithMessage(
            "RenderStackAssembler 등록의 logger 인자가 Logger 조회에 결선돼 있지 않다 — 실제 블록=$block"
        ).that(block).containsMatch(LOGGER_LOOKUP.pattern)
    }

    @Test
    fun `조립 함수 생성자의 logger 에 기본값이 없다`() {
        assertWithMessage(
            "RenderStackAssembler 생성자에 기본값 없는 logger: Logger 파라미터가 없다 — 기본값이 있으면 DI 결선에서 빠뜨려도" +
                " 컴파일된다"
        ).that(assemblerSource).containsMatch(LOGGER_PARAMETER_WITHOUT_DEFAULT.pattern)
    }

    @Test
    fun `대조 - 판정식은 결선 형태를 잡고 퇴화 형태는 잡지 않는다`() {
        assertThat(LOGGER_FORWARD.containsMatchIn("lineBreaker = lineBreaker,\n            logger = logger,")).isTrue()
        assertThat(LOGGER_FORWARD.containsMatchIn("lineBreaker = lineBreaker,\n")).isFalse()
        assertThat(LOGGER_LOOKUP.containsMatchIn("fontResolver = get(),\n logger = get(),")).isTrue()
        assertThat(LOGGER_LOOKUP.containsMatchIn("logger = get<Logger>()")).isTrue()
        assertThat(LOGGER_LOOKUP.containsMatchIn("logger = NoOpLogger,")).isFalse()
        assertThat(LOGGER_PARAMETER_WITHOUT_DEFAULT.containsMatchIn("    private val logger: Logger,\n)")).isTrue()
        assertThat(LOGGER_PARAMETER_WITHOUT_DEFAULT.containsMatchIn("    private val logger: Logger\n)")).isTrue()
        assertThat(LOGGER_PARAMETER_WITHOUT_DEFAULT.containsMatchIn("    private val logger: Logger = NoOpLogger,\n)")).isFalse()
    }

    private companion object {
        /** 조립 함수 안 `LayoutEngineImpl(` 호출부터 닫는 괄호 줄까지. */
        val LAYOUT_ENGINE_BLOCK = Regex("""LayoutEngineImpl\(([\s\S]{0,400}?)\n\s*\)""")

        /** DI 의 `RenderStackAssembler(` 등록부터 닫는 괄호 줄까지. */
        val ASSEMBLER_REGISTRATION_BLOCK = Regex("""RenderStackAssembler\(([\s\S]{0,400}?)\n\s*\)""")

        val LOGGER_FORWARD = Regex("""logger\s*=\s*logger\b""")
        val LOGGER_LOOKUP = Regex("""logger\s*=\s*get(<Logger>)?\(\s*\)""")
        val LOGGER_PARAMETER_WITHOUT_DEFAULT = Regex("""private\s+val\s+logger\s*:\s*Logger\s*[,)\n]""")

        const val RENDER_STACK_ASSEMBLER_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/presentation/rendering/assembly/RenderStackAssembler.kt"
        const val PRESENTATION_MODULE_SOURCE_PATH =
            "src/main/java/com/starpiece/docunote/di/PresentationModule.kt"
    }
}
