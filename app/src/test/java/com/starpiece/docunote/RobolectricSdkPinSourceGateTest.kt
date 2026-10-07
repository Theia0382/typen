package com.starpiece.docunote

import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.testing.stripKotlinComments
import org.junit.Test
import java.io.File

/**
 * Robolectric 하네스의 Android SDK 정본이 `src/test/resources/robolectric.properties` 하나인지를
 * 소스 텍스트로 검사한다.
 *
 * # 지키는 규약
 *
 * 단위 테스트 전체가 같은 SDK 로 돌도록, SDK 값은 전역 `robolectric.properties` 한 곳에만 둔다.
 * 테스트 클래스 · 메서드의 `@Config` 에서 SDK 를 따로 고르는 것(`sdk` · `minSdk` · `maxSdk`)은
 * 그 SDK 에서만 성립하는 분기를 재야 하는 경우에 한해, [ALLOWED_PINS] 에 사유와 함께 올린 것만
 * 허용한다. 사유 없는 개별 고정이 퍼지면 하네스 SDK 가 여러 값으로 갈려, 같은 테스트 문면이 어느
 * SDK 에서 검증된 것인지가 파일마다 달라진다.
 *
 * Robolectric 은 패키지 경로의 `robolectric.properties` 도 읽으므로, 애노테이션 밖에서 패키지
 * 단위 고정이 생기지 않게 `src/test/resources` 아래 `robolectric.properties` 가 정확히 1개이고
 * 그 안의 `sdk` 키 줄(구분자 `=` · `:` · 공백)이 정확히 1개인지도 단언한다. 값은 단언하지 않는다
 * — 값의 정본은 그 파일이다.
 *
 * # 판별 방식
 *
 * 우주는 이 모듈의 `src/test/java` 아래 `.kt` 파일 전량이고(Gradle 단위 테스트 작업 디렉터리가
 * 모듈 루트라 상대 경로가 그대로 성립한다), 이 게이트 자신은 제외한다 — 아래 위조 샘플 리터럴이
 * 개별 고정 애노테이션 문면을 그대로 담고 있다.
 *
 * 판정은 [judge] 한 곳이 한다 — 파일 스캔과 위조 샘플 대조가 같은 함수를 거친다. [stripKotlinComments]
 * 로 주석을 걷어낸 코드에서 `@Config(` (FQN `@org.robolectric.annotation.Config(` 포함)를 찾고,
 * 괄호 짝이 닫히는 곳까지(여러 줄 가능)를 인자로 읽어 SDK 속성을 뽑는다. KDoc 이 애노테이션 문면을
 * 예시로 인용해도 주석이라 매치되지 않는다.
 *
 * 우주 크기는 정확 등호로 고정하지 않는다. 대신 `@Config(` 가 매치된 파일 수가
 * [MIN_CONFIG_MATCHED_FILES] 미만이면 우주 정의 자체가 무너진 것으로 보고 실패한다
 * (vacuous-green 방지 하한).
 */
class RobolectricSdkPinSourceGateTest {

    private val testSourceRoot = File("src/test/java")
    private val testResourceRoot = File("src/test/resources")

    @Test
    fun `Robolectric SDK 개별 고정은 사유가 있는 허용 목록뿐이다`() {
        val files = testSourceRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != SELF_FILE_NAME }
            .sortedBy { it.path }
            .toList()

        var configMatchedFileCount = 0
        val pinsByFile = mutableMapOf<String, MutableList<SdkPin>>()
        for (file in files) {
            val judgement = judge(file.readText(Charsets.UTF_8))
            if (judgement.configAnnotationCount == 0) continue
            configMatchedFileCount++
            if (judgement.pins.isNotEmpty()) pinsByFile.getOrPut(file.name) { mutableListOf() } += judgement.pins
        }

        assertWithMessage(
            "@Config 매치 파일 수(${configMatchedFileCount})가 하한(${MIN_CONFIG_MATCHED_FILES}) 미만이다 — " +
                "스캔 우주 정의가 실제 트리와 어긋났을 수 있다(vacuous-green 방지)"
        ).that(configMatchedFileCount).isAtLeast(MIN_CONFIG_MATCHED_FILES)

        val violations = mutableListOf<String>()
        for ((fileName, pins) in pinsByFile) {
            for ((pin, count) in pins.groupingBy { it }.eachCount()) {
                val allowed = ALLOWED_PINS.firstOrNull {
                    it.fileName == fileName && it.attribute == pin.attribute && it.value == pin.value
                }
                if (allowed == null) {
                    violations += "$fileName — ${pin.attribute} = ${pin.value} ×$count (허용 목록에 없다)"
                } else if (allowed.count != count) {
                    violations += "$fileName — ${pin.attribute} = ${pin.value} ×$count " +
                        "(허용 목록은 ×${allowed.count} — 목록이나 고정 중 하나가 낡았다)"
                }
            }
        }
        for (allowed in ALLOWED_PINS) {
            val present = pinsByFile[allowed.fileName].orEmpty()
                .any { it.attribute == allowed.attribute && it.value == allowed.value }
            if (!present) violations += "${allowed.fileName} — 허용 목록 항목이 소스에 없다(목록이 낡았다)"
        }

        assertWithMessage(
            "Robolectric SDK 를 테스트에서 따로 고른 곳이 허용 목록과 다르다 — SDK 는 전역 " +
                "robolectric.properties 가 정본이고, 개별 고정은 사유와 함께 허용 목록에 올린 것만 둔다:\n" +
                violations.joinToString("\n")
        ).that(violations).isEmpty()
    }

    @Test
    fun `하네스 SDK 정본은 robolectric properties 하나다`() {
        val propertyFiles = testResourceRoot.walkTopDown()
            .filter { it.isFile && it.name == PROPERTIES_FILE_NAME }
            .map { it.path }
            .toList()
        assertWithMessage("src/test/resources 아래 $PROPERTIES_FILE_NAME 는 루트의 1개뿐이어야 한다")
            .that(propertyFiles)
            .containsExactly(File(testResourceRoot, PROPERTIES_FILE_NAME).path)

        val sdkLines = sdkKeyLines(File(testResourceRoot, PROPERTIES_FILE_NAME).readLines(Charsets.UTF_8))
        assertWithMessage("$PROPERTIES_FILE_NAME 의 sdk 줄은 정확히 1개여야 한다")
            .that(sdkLines).hasSize(1)
    }

    /**
     * 위조 양성 · 음성 대조 — 파일 스캔이 쓰는 바로 그 [judge] · [sdkKeyLines] 로 위조 샘플을 판정해
     * 애노테이션 탐지 · 인자 파싱 · 주석 제거 · 속성 파일의 `sdk` 키 줄 탐지가 실제로 검출력을 가지는지
     * 검증한다.
     */
    @Test
    fun `판별식이 위조 샘플에 대해 기대대로 판정한다`() {
        // ① 단독 개별 고정 → 고정 1건
        assertPins("@Config(sdk = [30])\nclass A", listOf(SdkPin("sdk", "[30]")))
        // ② 다른 속성 사이의 개별 고정 → 고정 1건
        assertPins(
            "@Config(manifest = Config.NONE, sdk = [36], qualifiers = \"w1280dp-h800dp-land\")\nclass A",
            listOf(SdkPin("sdk", "[36]"))
        )
        // ③ 허용 목록과 같은 꼴도 판별식은 고정으로 뽑는다(허용 여부는 목록 대조가 가른다)
        assertPins("@Test\n@Config(sdk = [32])\nfun f() {}", listOf(SdkPin("sdk", "[32]")))
        // ④ KDoc 에 인용된 애노테이션 문면 → 매치 없음
        assertPins("/**\n * `@Config(sdk = [30])` 로 돈다.\n */\nclass A", emptyList(), expectedAnnotations = 0)
        // ⑤ SDK 속성 없는 @Config → 고정 0건
        assertPins("@Config(qualifiers = \"w1280dp-h800dp-land\")\nclass A", emptyList())
        // ⑥ minSdk 도 하네스 SDK 를 고르는 속성이다 → 고정 1건
        assertPins("@Config(minSdk = 30)\nclass A", listOf(SdkPin("minSdk", "30")))
        // ⑦ 여러 줄에 걸친 인자 → 고정 1건
        assertPins(
            "@Config(\n    manifest = Config.NONE,\n    sdk = [31]\n)\nclass A",
            listOf(SdkPin("sdk", "[31]"))
        )
        // ⑧ FQN 애노테이션 → 고정 1건
        assertPins("@org.robolectric.annotation.Config(sdk = [35])\nclass A", listOf(SdkPin("sdk", "[35]")))
        // ⑨ 속성 파일의 sdk 키 줄 — 키 · 값 구분자 `=` · `:` · 공백을 모두 sdk 줄로 세고, 주석 줄과
        //    이름이 sdk 로 시작하는 다른 키는 세지 않는다
        assertWithMessage("robolectric.properties 의 sdk 키 줄 탐지가 기대와 다르다")
            .that(sdkKeyLines(listOf("# sdk=30", "! sdk=30", "sdk=34", "  sdk: 35", "sdk 36", "sdkVersion=31")))
            .containsExactly("sdk=34", "sdk: 35", "sdk 36")
    }

    /** 속성 파일 줄 중 `sdk` 키를 정하는 줄 — Java properties 의 키 · 값 구분자(`=` · `:` · 공백)를 모두 받는다. */
    private fun sdkKeyLines(lines: List<String>): List<String> =
        lines.map { it.trim() }.filter { PROPERTIES_SDK_KEY_REGEX.containsMatchIn(it) }

    private fun assertPins(source: String, expected: List<SdkPin>, expectedAnnotations: Int = 1) {
        val judgement = judge(source)
        assertWithMessage("@Config 애노테이션 매치 수가 기대와 다르다:\n$source")
            .that(judgement.configAnnotationCount).isEqualTo(expectedAnnotations)
        assertWithMessage("SDK 개별 고정 판정이 기대와 다르다:\n$source")
            .that(judgement.pins).containsExactlyElementsIn(expected)
    }

    /** 한 SDK 개별 고정 — 속성 이름과 값 문면(공백 제거). */
    private data class SdkPin(val attribute: String, val value: String)

    /** 허용된 개별 고정 — 파일 이름 · 속성 · 값 · 그 파일 안의 횟수 · 사유. */
    private data class AllowedPin(
        val fileName: String,
        val attribute: String,
        val value: String,
        val count: Int,
        val reason: String,
    )

    /** 한 소스의 판정 — `@Config(` 애노테이션 수와 그 인자에서 뽑은 SDK 개별 고정 목록. */
    private class Judgement(val configAnnotationCount: Int, val pins: List<SdkPin>)

    private fun judge(source: String): Judgement {
        val code = stripKotlinComments(source)
        val pins = mutableListOf<SdkPin>()
        var annotationCount = 0
        for (match in CONFIG_ANNOTATION_REGEX.findAll(code)) {
            annotationCount++
            val arguments = argumentsFrom(code, match.range.last + 1)
            for (attribute in SDK_ATTRIBUTE_REGEX.findAll(arguments)) {
                pins += SdkPin(attribute.groupValues[1], attribute.groupValues[2].filterNot { it.isWhitespace() })
            }
        }
        return Judgement(annotationCount, pins)
    }

    /** 여는 괄호 바로 뒤 [start] 부터 짝이 맞는 닫는 괄호 앞까지 — 문자열 리터럴 안 괄호는 세지 않는다. */
    private fun argumentsFrom(code: String, start: Int): String {
        var depth = 1
        var i = start
        while (i < code.length && depth > 0) {
            when (code[i]) {
                '"' -> {
                    i++
                    while (i < code.length && code[i] != '"') i += if (code[i] == '\\') 2 else 1
                }
                '(' -> depth++
                ')' -> depth--
            }
            i++
        }
        return code.substring(start, (i - 1).coerceAtLeast(start))
    }

    private companion object {
        /** 이 게이트 자신은 우주에서 제외한다 — 위조 샘플 리터럴이 개별 고정 문면을 담는다. */
        private const val SELF_FILE_NAME = "RobolectricSdkPinSourceGateTest.kt"

        private const val PROPERTIES_FILE_NAME = "robolectric.properties"

        /** 줄 앞뒤 공백을 걷은 속성 파일 줄이 `sdk` 키를 정하는지 — 주석 줄(`#` · `!`)은 맞지 않는다. */
        private val PROPERTIES_SDK_KEY_REGEX = Regex("""^sdk(?:\s*[=:]|\s|$)""")

        /** `@Config(` 매치 파일 수가 이 미만이면 우주 정의 붕괴로 본다(vacuous-green 방지 하한). */
        private const val MIN_CONFIG_MATCHED_FILES = 150

        private val CONFIG_ANNOTATION_REGEX = Regex("""@(?:org\.robolectric\.annotation\.)?Config\(""")

        /** 하네스 SDK 를 고르는 `@Config` 속성 — 값은 배열 리터럴 또는 단일 식. */
        private val SDK_ATTRIBUTE_REGEX = Regex("""\b(sdk|minSdk|maxSdk)\s*=\s*(\[[^\]]*]|[^,\s)]+)""")

        /** 사유가 있는 개별 고정 — 새로 둘 때는 사유와 함께 여기에 올린다. */
        private val ALLOWED_PINS = listOf(
            AllowedPin(
                fileName = "MainActivityClipboardHostTest.kt",
                attribute = "sdk",
                value = "[32]",
                count = 3,
                reason = "API 33(TIRAMISU) 미만에서만 앱이 복사 · 잘라내기 Toast 를 띄우는 분기 실측",
            ),
        )
    }
}
