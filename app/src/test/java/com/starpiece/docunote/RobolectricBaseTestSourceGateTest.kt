package com.starpiece.docunote

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * `@RunWith(RobolectricTestRunner::class)`(또는 `ParameterizedRobolectricTestRunner`·
 * `AndroidJUnit4`) 로 도는 모든 단위 테스트 클래스가 [BaseTest] 를 상속하는지 구조적으로
 * 검사한다.
 *
 * # 상속이 강제되는 이유 — 현재 상태
 *
 * [BaseTest.baseTearDown] 이 main Looper 대기 작업 소진·MockK 정리·Koin 정지를 맡는다. 이
 * 셋 중 하나라도 빠진 Robolectric 테스트 클래스가 하나 있으면, 그 클래스가 남긴 대기 작업·
 * mock 상태·Koin 인스턴스가 같은 테스트 JVM 안에서 실행되는 이후 테스트 전부를 오염시킨다 —
 * 오염을 남긴 클래스 자신의 실패가 아니라, 실행 순서에 따라 나타나거나 사라지는 순서 의존
 * 연쇄 실패로 드러난다.
 *
 * # 이 게이트가 재는 것 · 재지 않는 것 — [BaseTestMainLooperDrainGuardTest] 와의 분업
 *
 * 이 게이트는 **상속 구조의 존재**만 소스 텍스트로 검사한다 — 상속한 teardown 이 실제로
 * main Looper 를 비우는 효과를 내는지는 재지 않는다. 그 실행 오라클은
 * [BaseTestMainLooperDrainGuardTest] 가 별도로 맡는다: 이 게이트는 "상속했는가", 그 가드는
 * "상속한 teardown 이 실제로 동작하는가" 를 각각 담당한다.
 *
 * # 판별 방식
 *
 * 우주는 이 모듈의 `src/test/java` 아래 `.kt` 파일 전량이다(파일 시스템 walk — Gradle 단위
 * 테스트 작업 디렉터리는 모듈 루트이므로 상대 경로 `src/test/java` 가 그대로 성립한다). 이
 * 게이트 자신은 우주에서 제외한다 — 아래 위조 샘플 리터럴이 러너 어노테이션과 `class` 선언
 * 형태를 그대로 담고 있어, 포함하면 게이트가 자기 자신만 보고 상시 위반한다.
 *
 * 판정은 [judge] 한 곳이 한다 — 파일 스캔과 위조 샘플 대조가 같은 함수를 거친다. 소스에서
 * 주석을 걷어낸 뒤 [RUNNER_FAMILY_REGEX] 로 러너 어노테이션을 찾고, 그 매치 직후 처음 나오는
 * `class` 선언의 헤더(선언 시작부터 그 선언의 첫 `{` 까지 — 여러 줄에 걸친 생성자 헤더도
 * 포함한다)에 `BaseTest()` 상위 타입(FQN 허용)이 있는지를 [BASE_TEST_SUPERTYPE_REGEX] 로
 * 검사한다. 이름 끝만 같은 다른 타입(`EditorBaseTest()` 등)은 상속으로 보지 않는다.
 * `AndroidJUnit4` 도 family 에 넣는다 — 이 모듈의 단위 테스트에서 현재 0건이나 Robolectric
 * 러너로 동작하는 계열이라 구조적으로 함께 덮는다. `::class)` 형태는 `class` 뒤에 공백과
 * 식별자가 오지 않아 [CLASS_DECLARATION_REGEX] 가 클래스 선언으로 오인하지 않는다.
 *
 * 우주 크기는 정확 등호로 고정하지 않는다 — 게이트와 무관한 테스트 파일이 늘고 줄 때마다
 * 깨지기 때문이다. 대신 러너 어노테이션이 매치된 파일 수가 [MIN_RUNNER_MATCHED_FILES] 미만으로
 * 떨어지면 우주 정의 자체가 무너진 것으로 보고 실패한다(vacuous-green 방지 하한).
 *
 * 매치 전에 주석(`/* … */`·`//`)을 걷어낸다 — [BaseTest] 자신의 KDoc 이 이 상속 규약을
 * 설명하며 `@RunWith(RobolectricTestRunner::class)` 문면을 예시로 그대로 인용하는데, 주석을
 * 걷어내지 않으면 그 문서화 문장이 실제 어노테이션 사용으로 오인되어 [BaseTest] 자신이(그
 * 뒤 처음 나오는 `class` 선언이 자기 자신이라) 상속 위반으로 잘못 잡힌다. 문자열·문자
 * 리터럴은 내용 그대로 둔다 — 리터럴 안의 줄 주석·블록 주석 시작 문자를 주석으로 읽으면
 * 그 뒤의 실제 러너 어노테이션까지 걷혀 위반이 사라진다.
 */
class RobolectricBaseTestSourceGateTest {

    private val testSourceRoot = File("src/test/java")

    private val scannedFiles: List<File> by lazy {
        testSourceRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != SELF_FILE_NAME }
            .sortedBy { it.path }
            .toList()
    }

    @Test
    fun `Robolectric 러너 테스트는 모두 BaseTest 를 상속한다`() {
        var matchedFileCount = 0
        val violations = mutableListOf<String>()

        for (file in scannedFiles) {
            val judgement = judge(file.readText(Charsets.UTF_8))
            if (judgement.runnerMatchCount == 0) continue
            matchedFileCount++
            violations += judgement.violations.map { "${file.path} — $it" }
        }

        assertWithMessage(
            "러너 매치 파일 수(${matchedFileCount})가 하한(${MIN_RUNNER_MATCHED_FILES}) 미만이다 — " +
                "스캔 우주 정의가 실제 트리와 어긋났을 수 있다(vacuous-green 방지)"
        ).that(matchedFileCount).isAtLeast(MIN_RUNNER_MATCHED_FILES)

        assertWithMessage(
            "Robolectric(또는 AndroidJUnit4) 러너 테스트 클래스가 BaseTest 를 상속하지 않는다 — " +
                "이 상속이 빠지면 그 클래스가 남긴 main Looper 대기 작업·MockK 상태·Koin 인스턴스가 " +
                "같은 테스트 JVM 안 이후 테스트 전부를 오염시킨다:\n" + violations.joinToString("\n")
        ).that(violations).isEmpty()
    }

    /**
     * 위조 양성·음성 대조 — 파일 스캔이 쓰는 바로 그 [judge] 로 위조 샘플을 판정해 러너
     * family·상위 타입 판별식과 주석 제거가 실제로 검출력을 가지는지 검증한다.
     */
    @Test
    fun `판별식이 위조 샘플에 대해 기대대로 판정한다`() {
        // ① Robolectric 러너 + 비상속 → 위반
        assertJudgement(
            source = """
                @RunWith(RobolectricTestRunner::class)
                class ForgedNotInherited {
                }
            """.trimIndent(),
            expectedViolatingClasses = listOf("ForgedNotInherited")
        )

        // ② FQN 상속 → 통과
        assertJudgement(
            source = """
                @RunWith(RobolectricTestRunner::class)
                class ForgedFqnInherited : com.starpiece.docunote.BaseTest() {
                }
            """.trimIndent(),
            expectedViolatingClasses = emptyList()
        )

        // ③ 여러 줄 생성자 헤더 + 상속 → 통과
        assertJudgement(
            source = """
                @RunWith(RobolectricTestRunner::class)
                class ForgedMultilineHeader(
                    private val x: Int
                ) : BaseTest() {
                }
            """.trimIndent(),
            expectedViolatingClasses = emptyList()
        )

        // ④ AndroidJUnit4 러너 + 비상속 → 위반
        assertJudgement(
            source = """
                @RunWith(AndroidJUnit4::class)
                class ForgedAndroidJUnit4NotInherited {
                }
            """.trimIndent(),
            expectedViolatingClasses = listOf("ForgedAndroidJUnit4NotInherited")
        )

        // ⑤ 이름 끝만 BaseTest 인 다른 상위 타입 → 위반
        assertJudgement(
            source = """
                @RunWith(RobolectricTestRunner::class)
                class ForgedSuffixOnly : EditorBaseTest() {
                }
            """.trimIndent(),
            expectedViolatingClasses = listOf("ForgedSuffixOnly")
        )

        // ⑥ 앞선 문자열 리터럴 안의 블록 주석 시작 문자 → 주석으로 읽지 않아 뒤따르는 위반이 남는다
        assertJudgement(
            source = """
                private const val GLOB = "src/*.kt"
                @RunWith(RobolectricTestRunner::class)
                class ForgedAfterCommentOpenerInString {
                }
            """.trimIndent(),
            expectedViolatingClasses = listOf("ForgedAfterCommentOpenerInString")
        )
    }

    /**
     * 주석 안에서 러너 어노테이션 문면을 예시로 인용하는 것은 실제 어노테이션 사용이 아니므로
     * 매치 대상에서 빠져야 한다 — 주석 제거가 없으면 그 뒤 첫 `class` 선언이 상속 위반으로
     * 오검출된다.
     */
    @Test
    fun `주석에 인용된 러너 어노테이션 문면은 매치되지 않는다`() {
        val sourceWithQuotedAnnotations = """
            /**
             * `@RunWith(RobolectricTestRunner::class)` 로 도는 클래스는 이 클래스를 상속해야 한다.
             */
            // @RunWith(AndroidJUnit4::class) 도 마찬가지다.
            abstract class ForgedSelfReferencingBaseTest {
            }
        """.trimIndent()

        val judgement = judge(sourceWithQuotedAnnotations)
        assertWithMessage("주석 제거 뒤에도 러너 family 정규식이 매치했다:\n$sourceWithQuotedAnnotations")
            .that(judgement.runnerMatchCount).isEqualTo(0)
    }

    /** 한 소스의 판정 — 러너 어노테이션 매치 수와 위반 문면(파일 경로 없이) 목록. */
    private class Judgement(val runnerMatchCount: Int, val violations: List<String>)

    /**
     * 주석을 걷어낸 [source] 에서 러너 어노테이션마다 뒤따르는 첫 `class` 선언의 헤더를 보고,
     * `BaseTest()` 상위 타입이 없으면 위반으로 적는다.
     */
    private fun judge(source: String): Judgement {
        val codeText = stripComments(source)
        val runnerMatches = RUNNER_FAMILY_REGEX.findAll(codeText).toList()
        val violations = mutableListOf<String>()

        for (runnerMatch in runnerMatches) {
            val classMatch = CLASS_DECLARATION_REGEX.find(codeText, runnerMatch.range.last + 1)
            if (classMatch == null) {
                violations += "러너 어노테이션 뒤에서 class 선언을 찾지 못했다"
                continue
            }
            val headerEnd = codeText.indexOf('{', classMatch.range.first)
            val header = if (headerEnd >= 0) {
                codeText.substring(classMatch.range.first, headerEnd + 1)
            } else {
                codeText.substring(classMatch.range.first)
            }
            if (!BASE_TEST_SUPERTYPE_REGEX.containsMatchIn(header)) {
                violations += "class ${classMatch.groupValues[1]} 이 BaseTest 를 상속하지 않는다"
            }
        }
        return Judgement(runnerMatches.size, violations)
    }

    /**
     * 블록 주석(`/* … */`, 중첩 포함)과 줄 주석(`//`)을 걷어낸다. 문자열 리터럴(`"…"`·
     * `"""…"""`)과 문자 리터럴(`'…'`)은 내용 그대로 옮긴다 — 그 안의 줄 주석·블록 주석
     * 시작 문자는 주석 시작이 아니다.
     */
    private fun stripComments(source: String): String {
        val result = StringBuilder(source.length)
        var i = 0
        while (i < source.length) {
            when {
                source.startsWith(RAW_STRING_QUOTE, i) -> {
                    val close = source.indexOf(RAW_STRING_QUOTE, i + RAW_STRING_QUOTE.length)
                    var end = if (close >= 0) close + RAW_STRING_QUOTE.length else source.length
                    while (end < source.length && source[end] == '"') end++
                    result.append(source, i, end)
                    i = end
                }
                source[i] == '"' -> {
                    var j = i + 1
                    while (j < source.length && source[j] != '"' && source[j] != '\n') {
                        j += if (source[j] == '\\') 2 else 1
                    }
                    val end = minOf(j + 1, source.length)
                    result.append(source, i, end)
                    i = end
                }
                source[i] == '\'' -> {
                    val charLiteral = CHAR_LITERAL_REGEX.matchAt(source, i)
                    val end = if (charLiteral != null) charLiteral.range.last + 1 else i + 1
                    result.append(source, i, end)
                    i = end
                }
                source.startsWith("/*", i) -> {
                    var depth = 1
                    var j = i + 2
                    while (j < source.length && depth > 0) {
                        when {
                            source.startsWith("/*", j) -> { depth++; j += 2 }
                            source.startsWith("*/", j) -> { depth--; j += 2 }
                            else -> j++
                        }
                    }
                    i = j
                }
                source.startsWith("//", i) -> {
                    val end = source.indexOf('\n', i)
                    if (end >= 0) {
                        result.append('\n')
                        i = end + 1
                    } else {
                        i = source.length
                    }
                }
                else -> {
                    result.append(source[i])
                    i++
                }
            }
        }
        return result.toString()
    }

    private fun assertJudgement(source: String, expectedViolatingClasses: List<String>) {
        val judgement = judge(source)
        assertWithMessage("러너 family 정규식이 위조 샘플의 어노테이션을 정확히 1건 매치해야 한다:\n$source")
            .that(judgement.runnerMatchCount).isEqualTo(1)
        assertWithMessage("BaseTest 상속 위반 판정이 기대와 다르다:\n$source")
            .that(judgement.violations)
            .containsExactlyElementsIn(expectedViolatingClasses.map { "class $it 이 BaseTest 를 상속하지 않는다" })
    }

    private companion object {
        /**
         * 이 게이트 자신은 우주에서 제외한다 — 위조 샘플 리터럴이 러너 어노테이션과 `class`
         * 선언 형태를 그대로 담아, 포함하면 게이트가 자기 자신만 보고 상시 위반한다.
         */
        private const val SELF_FILE_NAME = "RobolectricBaseTestSourceGateTest.kt"

        /** 러너 매치 파일 수가 이 미만이면 우주 정의 붕괴로 본다(vacuous-green 방지 하한). */
        private const val MIN_RUNNER_MATCHED_FILES = 200

        private const val RAW_STRING_QUOTE = "\"\"\""

        /** 러너 family — `AndroidJUnit4` 도 Robolectric 으로 도는 계열이라 함께 덮는다. */
        private val RUNNER_FAMILY_REGEX = Regex(
            """@RunWith\(\s*(?:[\w.]+\.)?(RobolectricTestRunner|ParameterizedRobolectricTestRunner|AndroidJUnit4)::class\s*\)"""
        )

        /** `class` 뒤 공백과 식별자가 이어져야 선언으로 본다 — `::class)` 는 매치되지 않는다. */
        private val CLASS_DECLARATION_REGEX = Regex("""\bclass\s+(\w+)""")

        /**
         * 상위 타입 선언 — FQN 허용. 앞에 단어 경계를 둬 이름 끝만 같은 다른 타입
         * (`EditorBaseTest()`)은 매치하지 않는다.
         */
        private val BASE_TEST_SUPERTYPE_REGEX = Regex("""\b(?:[\w.]+\.)?BaseTest\(\)""")

        /** 문자 리터럴 — `'a'`·`'\''`·`'A'`. */
        private val CHAR_LITERAL_REGEX = Regex("""'(?:\\u[0-9A-Fa-f]{4}|\\.|[^'\\\n])'""")
    }
}
