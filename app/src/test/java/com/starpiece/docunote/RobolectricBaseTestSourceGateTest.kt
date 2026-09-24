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
 * 오염된 테스트 자신의 실패가 아니라, 실행 순서에 따라 나타나거나 사라지는 비결정론적 연쇄
 * 실패로 드러난다.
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
 * 각 파일에서 [RUNNER_FAMILY_REGEX] 로 러너 어노테이션을 찾고, 그 매치 직후 처음 나오는
 * `class` 선언의 헤더(선언 시작부터 그 선언의 첫 `{` 까지 — 여러 줄에 걸친 생성자 헤더도
 * 포함한다)에 `BaseTest()` 상위 타입(FQN 허용)이 있는지를 [BASE_TEST_SUPERTYPE_REGEX] 로
 * 검사한다. `AndroidJUnit4` 도 family 에 넣는다 — 이 모듈의 단위 테스트에서 현재 0건이나
 * Robolectric 러너로 동작하는 계열이라 구조적으로 함께 덮는다. `::class)` 형태는 `class`
 * 뒤에 공백과 식별자가 오지 않아 [CLASS_DECLARATION_REGEX] 가 클래스 선언으로 오인하지
 * 않는다.
 *
 * 우주 크기는 정확 등호로 고정하지 않는다 — 이 이슈와 무관한 테스트 파일 증감마다 깨지기
 * 때문이다. 대신 러너 어노테이션이 매치된 파일 수가 [MIN_RUNNER_MATCHED_FILES] 미만으로
 * 떨어지면 우주 정의 자체가 무너진 것으로 보고 실패한다(vacuous-green 방지 하한).
 *
 * 매치 전에 주석(`/* … */`·`//`)을 걷어낸다 — [BaseTest] 자신의 KDoc 이 이 상속 규약을
 * 설명하며 `@RunWith(RobolectricTestRunner::class)` 문면을 예시로 그대로 인용하는데, 주석을
 * 걷어내지 않으면 그 문서화 문장이 실제 어노테이션 사용으로 오인되어 [BaseTest] 자신이(그
 * 뒤 처음 나오는 `class` 선언이 자기 자신이라) 상속 위반으로 잘못 잡힌다. 문자열 리터럴은
 * 걷어내지 않는다 — 위조 샘플이 문자열 리터럴 안에 러너 어노테이션·`class` 선언을 그대로
 * 담기 때문이다(그 경로는 파일 스캔이 아니라 판별식을 직접 호출하므로 이 문제와 무관하다).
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
            val codeText = stripComments(file.readText(Charsets.UTF_8))
            val runnerMatches = RUNNER_FAMILY_REGEX.findAll(codeText).toList()
            if (runnerMatches.isEmpty()) continue
            matchedFileCount++

            for (runnerMatch in runnerMatches) {
                val classMatch = CLASS_DECLARATION_REGEX.find(codeText, runnerMatch.range.last + 1)
                if (classMatch == null) {
                    violations += "${file.path} — 러너 어노테이션 뒤에서 class 선언을 찾지 못했다"
                    continue
                }
                val headerEnd = codeText.indexOf('{', classMatch.range.first)
                val header = if (headerEnd >= 0) {
                    codeText.substring(classMatch.range.first, headerEnd + 1)
                } else {
                    codeText.substring(classMatch.range.first)
                }
                if (!BASE_TEST_SUPERTYPE_REGEX.containsMatchIn(header)) {
                    val className = classMatch.groupValues[1]
                    violations += "${file.path} — class $className 이 BaseTest 를 상속하지 않는다"
                }
            }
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
     * 위조 양성·음성 대조 — 러너 family 정규식과 BaseTest 상위 타입 정규식이 실제로 검출력을
     * 가지는지, 위 테스트가 쓰는 바로 그 판별식 인스턴스로 직접 검증한다.
     */
    @Test
    fun `러너 family·BaseTest 상위 타입 판별식이 위조 샘플에 대해 기대대로 매치한다`() {
        // ① Robolectric 러너 + 비상속 → 위반
        assertInheritanceViolation(
            source = """
                @RunWith(RobolectricTestRunner::class)
                class ForgedNotInherited {
                }
            """.trimIndent(),
            expectViolation = true
        )

        // ② FQN 상속 → 통과
        assertInheritanceViolation(
            source = """
                @RunWith(RobolectricTestRunner::class)
                class ForgedFqnInherited : com.starpiece.docunote.BaseTest() {
                }
            """.trimIndent(),
            expectViolation = false
        )

        // ③ 여러 줄 생성자 헤더 + 상속 → 통과
        assertInheritanceViolation(
            source = """
                @RunWith(RobolectricTestRunner::class)
                class ForgedMultilineHeader(
                    private val x: Int
                ) : BaseTest() {
                }
            """.trimIndent(),
            expectViolation = false
        )

        // ④ AndroidJUnit4 러너 + 비상속 → 위반
        assertInheritanceViolation(
            source = """
                @RunWith(AndroidJUnit4::class)
                class ForgedAndroidJUnit4NotInherited {
                }
            """.trimIndent(),
            expectViolation = true
        )
    }

    /**
     * 주석 안에서 러너 어노테이션 문면을 예시로 인용하는 KDoc 은 실제 어노테이션 사용이
     * 아니므로 매치 대상에서 빠져야 한다 — [stripComments] 가 없으면 이 KDoc 뒤 첫 `class`
     * 선언(자기 자신)이 상속 위반으로 오검출된다.
     */
    @Test
    fun `주석에 인용된 러너 어노테이션 문면은 매치되지 않는다`() {
        val sourceWithQuotedAnnotationInKDoc = """
            /**
             * `@RunWith(RobolectricTestRunner::class)` 로 도는 클래스는 이 클래스를 상속해야 한다.
             */
            abstract class ForgedSelfReferencingBaseTest {
            }
        """.trimIndent()

        val codeText = stripComments(sourceWithQuotedAnnotationInKDoc)
        assertWithMessage("주석 제거 뒤에도 러너 family 정규식이 매치했다:\n$codeText")
            .that(RUNNER_FAMILY_REGEX.containsMatchIn(codeText)).isFalse()
    }

    /** 블록 주석(`/* … */`)과 줄 주석(`//`)을 제거한다 — 문자열 리터럴 내용은 건드리지 않는다. */
    private fun stripComments(source: String): String {
        val result = StringBuilder(source.length)
        var i = 0
        while (i < source.length) {
            when {
                source.startsWith("/*", i) -> {
                    val end = source.indexOf("*/", i + 2)
                    i = if (end >= 0) end + 2 else source.length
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

    private fun assertInheritanceViolation(source: String, expectViolation: Boolean) {
        val runnerMatch = RUNNER_FAMILY_REGEX.find(source)
        assertWithMessage("러너 family 정규식이 위조 샘플을 매치하지 못했다:\n$source")
            .that(runnerMatch).isNotNull()
        val classMatch = CLASS_DECLARATION_REGEX.find(source, runnerMatch!!.range.last + 1)
        assertWithMessage("class 선언 정규식이 위조 샘플을 매치하지 못했다:\n$source")
            .that(classMatch).isNotNull()
        val headerEnd = source.indexOf('{', classMatch!!.range.first)
        val header = source.substring(classMatch.range.first, headerEnd + 1)
        val violates = !BASE_TEST_SUPERTYPE_REGEX.containsMatchIn(header)
        assertWithMessage("BaseTest 상속 위반 판정이 기대와 다르다:\n$header")
            .that(violates).isEqualTo(expectViolation)
    }

    private companion object {
        /**
         * 이 게이트 자신은 우주에서 제외한다 — 위조 샘플 리터럴이 러너 어노테이션과 `class`
         * 선언 형태를 그대로 담아, 포함하면 게이트가 자기 자신만 보고 상시 위반한다.
         */
        private const val SELF_FILE_NAME = "RobolectricBaseTestSourceGateTest.kt"

        /** 러너 매치 파일 수가 이 미만이면 우주 정의 붕괴로 본다(vacuous-green 방지 하한). */
        private const val MIN_RUNNER_MATCHED_FILES = 200

        /** 러너 family — `AndroidJUnit4` 도 Robolectric 으로 도는 계열이라 함께 덮는다. */
        private val RUNNER_FAMILY_REGEX = Regex(
            """@RunWith\(\s*(?:[\w.]+\.)?(RobolectricTestRunner|ParameterizedRobolectricTestRunner|AndroidJUnit4)::class\s*\)"""
        )

        /** `class` 뒤 공백과 식별자가 이어져야 선언으로 본다 — `::class)` 는 매치되지 않는다. */
        private val CLASS_DECLARATION_REGEX = Regex("""\bclass\s+(\w+)""")

        /** 상위 타입 선언 — FQN 허용. */
        private val BASE_TEST_SUPERTYPE_REGEX = Regex("""(?:[\w.]+\.)?BaseTest\(\)""")
    }
}
