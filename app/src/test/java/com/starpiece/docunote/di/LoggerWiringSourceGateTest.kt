package com.starpiece.docunote.di

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.testing.stripKotlinComments
import org.junit.Test
import java.io.File

/**
 * 로깅 포트 결선 소스 게이트 — 로그 발신자가 앱 조립에서 실 포트를 받는가, 그리고 앱의 출력 지점이 빌드 여부를
 * `BuildConfig.DEBUG` 에서 받는가를 소스 텍스트로 본다.
 *
 * # 포트 결선
 *
 * DI 가 만드는 로그 발신자 가운데 생성자에 `logger: Logger = NoOpLogger` 기본값을 두는 것(domain 엔진 · data 저장소 ·
 * 직렬화기 · 파일 연산 · 편집 · 손글씨 · 도형 · 이미지 ViewModel)이 있다 — 직접 생성하는 테스트가 포트를 넘기지 않아도
 * 되게 하려는 것이다. 그 대가로 앱 조립이 `logger` 인자를 빠뜨려도 컴파일 · 기동이 모두 성공하고 로그만 조용히 사라진다. 이 게이트는 그 공백을 구조적 형태로 메운다:
 *
 * 1. main 소스(di 패키지 밖)에서 주 생성자에 `logger: Logger = NoOpLogger` 를 가진 클래스를 찾는다 — 집합은 손으로
 *    적지 않고 소스에서 얻는다
 * 2. main 소스에서 그 클래스를 생성하는 호출(완전한 이름 접두 포함)은 모두 최상위 인자로 `logger =` 를 넘긴다
 * 3. 그 호출이 di 패키지 안에 있으면 넘기는 값이 `get()` 또는 `get<Logger>()` 다
 *
 * 포함 leg 는 data 저장소 · 직렬화기 · 파일 연산 8개와 손글씨 · 도형 · 이미지 ViewModel 3개를 수기 리터럴로 적어, 집합
 * 탐색이 그들을 실제로 잡는지 확인한다 — 탐색이 형태를 놓치면 본 단언이 빈 집합 위에서 공허하게 통과하기 때문이다.
 *
 * # 빌드 결선
 *
 * 단위 테스트는 디버그 변형이라 `BuildConfig.DEBUG` 가 늘 참이다. 그래서 `AndroidLogger` 가 출력 판정에 `true` 리터럴을
 * 넘겨도, Koin 기동이 수준을 상수로 박아도 값 테스트(`PlatformLogSinkTest`)는 통과한다. 그 결선은 문면으로만 관측된다.
 *
 * # 오라클 성격
 *
 * "결선이 포트 조회 · 빌드 플래그를 인자로 넘기는가" 만 재고 실행 의미는 재지 않는다(존재 게이트). 판정 전에 주석을
 * 걷는다([stripKotlinComments]).
 */
class LoggerWiringSourceGateTest {

    private val mainSources: Map<String, String> by lazy {
        File(MAIN_ROOT).walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .associate { it.invariantSeparatorsPath to stripKotlinComments(it.readText()) }
    }

    /** di 패키지 밖에서 주 생성자에 `logger: Logger = NoOpLogger` 를 가진 클래스 이름. */
    private val loggerDefaultClasses: Set<String> by lazy {
        mainSources.filterKeys { !isDiSource(it) }.values
            .flatMap { classesWithDefaultLogger(it) }
            .toSet()
    }

    @Test
    fun `스캔 범위가 비어 있지 않다`() {
        assertWithMessage("main 스캔 파일 수").that(mainSources.size).isAtLeast(MIN_SCANNED_FILES)
    }

    @Test
    fun `포함 - data 저장소 · 직렬화기 · 파일 연산과 손글씨 · 도형 · 이미지 ViewModel 이 집합에 든다`() {
        assertWithMessage("생성자에 logger: Logger = NoOpLogger 를 가진 클래스 집합")
            .that(loggerDefaultClasses)
            .containsAtLeast(
                "LocalFileManager",
                "DnoteDocumentSerializer",
                "LibraryIndexStore",
                "MarkerFileSaveFailureStore",
                "SidecarRecoverySnapshotStore",
                "SidecarViewportAnchorStore",
                "SidecarPageFlowAxisStore",
                "LocalLibraryRepository",
                "HandwritingViewModel",
                "ShapeViewModel",
                "ImageViewModel",
            )
    }

    @Test
    fun `포트 결선 - 기본값 있는 로그 발신자의 생성은 모두 logger 를 넘기고 di 에서는 DI 의 포트를 넘긴다`() {
        val violations = mutableListOf<String>()
        var calls = 0
        for ((path, code) in mainSources) {
            for (name in loggerDefaultClasses) {
                for (args in constructorCallArguments(code, name)) {
                    calls++
                    val logger = LOGGER_ARGUMENT.find(topLevel(args))
                    when {
                        logger == null -> violations += "$path: $name( … ) — logger 인자 없음"
                        isDiSource(path) && !DI_LOGGER_VALUE.matches(logger.groupValues[1].trim()) ->
                            violations += "$path: $name( … logger = ${logger.groupValues[1].trim()} ) — DI 의 포트가 아님"
                    }
                }
            }
        }
        assertWithMessage("판정한 생성 호출 수 — 0 이면 호출 탐색이 형태를 놓친 것이다").that(calls).isAtLeast(MIN_CHECKED_CALLS)
        assertWithMessage("logger 결선 누락 · 오결선").that(violations).isEmpty()
    }

    @Test
    fun `빌드 결선 - 출력 지점과 Koin 기동이 BuildConfig DEBUG 를 넘긴다`() {
        assertWithMessage("AndroidLogger 가 PlatformLogSink(debugBuild = BuildConfig.DEBUG) 에 위임하는 선언")
            .that(mainSources.getValue(ANDROID_LOGGER_PATH))
            .containsMatch(ANDROID_LOGGER_DELEGATION.toPattern())
        assertWithMessage("Koin 기동이 androidLogger(containerLogLevel(BuildConfig.DEBUG)) 로 수준을 정하는 호출")
            .that(mainSources.getValue(APPLICATION_PATH))
            .containsMatch(CONTAINER_LEVEL_WIRING.toPattern())
    }

    @Test
    fun `대조 - 판정식은 기본값 있는 logger 생성자 · 최상위 인자 · DI 값 · 빌드 결선 문면을 가른다`() {
        assertThat(classesWithDefaultLogger("class Foo(\n    private val a: Int,\n    private val logger: Logger = NoOpLogger,\n) {"))
            .containsExactly("Foo")
        assertThat(classesWithDefaultLogger("internal class Bar(private val logger: Logger) {")).isEmpty()
        assertThat(classesWithDefaultLogger("class Baz(a: Int) { fun f(logger: Logger = NoOpLogger) = Unit }")).isEmpty()

        val nested = constructorCallArguments("val x = Outer(\n inner = Deps(logger = get()),\n a = 1\n)", "Outer").single()
        assertThat(LOGGER_ARGUMENT.containsMatchIn(topLevel(nested))).isFalse()
        val qualified = constructorCallArguments("com.example.Outer(a = 1, logger = get<Logger>())", "Outer").single()
        assertThat(LOGGER_ARGUMENT.find(topLevel(qualified))?.groupValues?.get(1)?.trim()).isEqualTo("get<Logger>()")
        assertThat(constructorCallArguments("class Outer(a: Int)", "Outer")).isEmpty()
        assertThat(constructorCallArguments("val y = MyOuter(a = 1)", "Outer")).isEmpty()

        assertThat(DI_LOGGER_VALUE.matches("get()")).isTrue()
        assertThat(DI_LOGGER_VALUE.matches("NoOpLogger")).isFalse()
        assertThat(ANDROID_LOGGER_DELEGATION.containsMatchIn("object AndroidLogger : Logger by PlatformLogSink(debugBuild = true)"))
            .isFalse()
        assertThat(CONTAINER_LEVEL_WIRING.containsMatchIn("androidLogger(Level.DEBUG)")).isFalse()
    }

    private companion object {
        const val MAIN_ROOT = "src/main/java/com/starpiece/docunote"
        const val ANDROID_LOGGER_PATH = "$MAIN_ROOT/presentation/logging/AndroidLogger.kt"
        const val APPLICATION_PATH = "$MAIN_ROOT/DocunoteApplication.kt"

        /** 스캔 파일 수 하한 — 범위가 통째로 비는 공허 통과만 막는다. */
        const val MIN_SCANNED_FILES = 400

        /** 판정한 생성 호출 수 하한 — data 8 · application 3 의 DI 결선만으로도 넘는다. */
        const val MIN_CHECKED_CALLS = 11

        val CLASS_HEADER = Regex("""\bclass\s+(\w+)\s*(?:(?:private|internal|public)\s+constructor\s*)?\(""")
        val DEFAULT_LOGGER_PARAMETER = Regex("""\blogger\s*:\s*Logger\s*=\s*NoOpLogger\b""")
        val LOGGER_ARGUMENT = Regex("""(?:^|,)\s*logger\s*=\s*([^,]+)""")
        val DI_LOGGER_VALUE = Regex("""get\(\)|get<Logger>\(\)""")
        val ANDROID_LOGGER_DELEGATION =
            Regex("""object\s+AndroidLogger\s*:\s*Logger\s+by\s+PlatformLogSink\(\s*debugBuild\s*=\s*BuildConfig\.DEBUG\s*\)""")
        val CONTAINER_LEVEL_WIRING = Regex("""androidLogger\(\s*containerLogLevel\(\s*BuildConfig\.DEBUG\s*\)\s*\)""")

        fun isDiSource(path: String): Boolean = path.contains("/docunote/di/")

        /** [code] 에서 주 생성자 매개변수 목록에 `logger: Logger = NoOpLogger` 를 가진 클래스 이름. */
        fun classesWithDefaultLogger(code: String): List<String> =
            CLASS_HEADER.findAll(code).mapNotNull { header ->
                val open = header.range.last
                val parameters = code.substring(open + 1, matchingClose(code, open))
                header.groupValues[1].takeIf { DEFAULT_LOGGER_PARAMETER.containsMatchIn(parameters) }
            }.toList()

        /**
         * [code] 에서 [name] 의 생성 호출마다 괄호 안 인자 텍스트. 이름 앞이 식별자 문자이거나(다른 이름의 꼬리) 바로 앞
         * 낱말이 `class` 면(선언) 호출로 세지 않는다. 완전한 이름 접두(`a.b.Name(`)는 호출로 센다.
         */
        fun constructorCallArguments(code: String, name: String): List<String> =
            Regex("""(?<![\w])${Regex.escape(name)}\(""").findAll(code)
                .filterNot { DECLARATION_PREFIX.containsMatchIn(code.substring(0, it.range.first)) }
                .map { call ->
                    val open = call.range.last
                    code.substring(open + 1, matchingClose(code, open))
                }.toList()

        private val DECLARATION_PREFIX = Regex("""\bclass\s+$""")

        /** 인자 텍스트에서 중첩 괄호 · 중괄호 · 대괄호 안을 지운 최상위 텍스트. */
        fun topLevel(arguments: String): String = buildString {
            var depth = 0
            for (c in arguments) {
                when (c) {
                    '(', '{', '[' -> depth++
                    ')', '}', ']' -> depth--
                    else -> if (depth == 0) append(c)
                }
                if (depth > 0 && (c == '(' || c == '{' || c == '[') && depth == 1) append("()")
            }
        }

        /** [open] 위치의 `(` 와 짝인 `)` 의 위치. */
        fun matchingClose(code: String, open: Int): Int {
            var depth = 0
            for (i in open until code.length) {
                when (code[i]) {
                    '(' -> depth++
                    ')' -> if (--depth == 0) return i
                }
            }
            error("짝이 없는 괄호: ${code.substring(open, minOf(code.length, open + 80))}")
        }
    }
}
