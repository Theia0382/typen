package com.starpiece.docunote.presentation.compose.screens.licenses

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 앱이 직접 선언한 런타임 의존이 번들 서드파티 고지(`src/main/assets/LICENSE.txt`)에 올라 있는지 보는 구조 가드.
 *
 * 고지 정본은 APK 자산 `LICENSE.txt` 하나이고 런타임 라이브러리는 그 PART 3 에 프로젝트 묶음 단위로 수기 기재한다
 * (ADR-0275). 수기 목록은 의존을 더하거나 뺄 때 갱신을 잊기 쉬우므로, 이 가드가 빌드 스크립트의 직접 의존 선언을
 * [LEDGER] 와 대조해 그 순간을 실패로 드러낸다 — 의존을 바꾼 사람은 원장과 고지를 함께 고친다.
 *
 * # 판정
 *
 * - **G-L1**: `app/build.gradle.kts` 의 `dependencies { }` 안에서 줄 머리가 `implementation(` 인 선언의 인자 토큰 집합이
 *   [LEDGER] 키 집합과 같다. `testImplementation` · `androidTestImplementation` · `debugImplementation` 은 APK 런타임에
 *   들지 않거나(테스트) 디버그 빌드에만 들어 대상이 아니다
 * - **G-L2**: [LEDGER] 의 값(고지의 묶음 이름) 각각이 `LICENSE.txt` PART 3 의 번호 붙은 항목 머리(`8. Koin` 꼴)로 있다 —
 *   본문 어딘가의 부분 일치(출처 URL 의 `InsertKoinIO/koin` 등)로는 통과하지 않는다
 * - **G-L3**: `LICENSE.txt` 머리 목차가 세 부(폰트 · 아이콘 · 라이브러리)를 적는다
 * - **G-L4**: `dependencies { }` 안 선언은 알려진 구성([KNOWN_CONFIGURATIONS])만 쓰고, `implementation` 선언은 모두 G-L1 이
 *   읽는 한 줄 꼴이다 — 다른 런타임 구성(`runtimeOnly` · `api` · `releaseImplementation` 등)이나 설정 블록을 단
 *   `implementation(…) {` 꼴로 들어온 의존이 G-L1 을 조용히 비켜 가지 않게 한다
 * - **G-L0**: 파서 자기진단과 스캔 하한 — 경로 오타 · 형식 변경으로 스캔이 비어 공허하게 통과하지 않게 한다
 *
 * # 한계
 *
 * 직접 의존만 본다. 직접 의존이 그대로인데 전이 의존으로 새 라이브러리 묶음이 들어오면(예: 라이브러리 판 올림이 새
 * 프로젝트에 의존) 잡지 못한다 — 그런 변경은 release 런타임 의존성 트리(`:app:dependencies --configuration
 * releaseRuntimeClasspath`)를 고지 PART 3 와 대조해 확인한다.
 *
 * # 입력
 *
 * 두 파일은 단위 테스트 태스크의 명시 입력이다(`app/build.gradle.kts` 의 `unitTests.all` 배선) — 바이트코드를 바꾸지 않는
 * 의존 선언 · 고지 문면 변경에도 이 가드가 다시 돈다. 경로는 단위 테스트 작업 디렉터리(`app/`) 기준이다.
 */
class BundledLicenseNoticeGuardTest {

    private val declared: List<String> by lazy { implementationTokens(File(BUILD_SCRIPT).readText()) }

    private val notice: String by lazy { File(NOTICE_FILE).readText(Charsets.UTF_8) }

    @Test
    fun `G-L0 - 파서는 implementation 선언만 뽑고 스캔은 비지 않는다`() {
        val sample = """
            plugins {
                implementation("not.in:dependencies")
            }
            dependencies {
                // implementation("commented:out")
                implementation(composeBom)
                testImplementation(libs.junit)
                androidTestImplementation("androidx.test:core")
                debugImplementation("androidx.compose.ui:ui-tooling")
                implementation("androidx.compose.ui:ui")  // 꼬리 주석
            }
        """.trimIndent().replace("\n", "\r\n")

        assertThat(implementationTokens(sample)).containsExactly("composeBom", "androidx.compose.ui:ui").inOrder()
        assertThat(declarationHeads(sample)).containsExactly(
            "implementation",
            "testImplementation",
            "androidTestImplementation",
            "debugImplementation",
            "implementation",
        ).inOrder()
        assertWithMessage("빌드 스크립트 스캔 결과가 하한보다 적다 — 경로 · 형식을 확인한다")
            .that(declared.size).isAtLeast(MIN_DECLARED)
    }

    @Test
    fun `G-L1 - 직접 런타임 의존 선언은 원장과 같다`() {
        assertWithMessage(
            "app/build.gradle.kts 의 implementation 선언이 원장과 다르다 — 의존을 더하거나 뺐으면 " +
                "src/main/assets/LICENSE.txt PART 3 와 이 테스트의 LEDGER 를 함께 고친다"
        ).that(declared.toSet()).isEqualTo(LEDGER.keys)
        assertWithMessage("같은 의존을 두 번 선언했다").that(declared).containsNoDuplicates()
    }

    @Test
    fun `G-L2 - 원장의 묶음 이름은 모두 고지 PART 3 의 항목 머리에 있다`() {
        val part3 = notice.substringAfter(PART3_TITLE, missingDelimiterValue = "")
        assertWithMessage("LICENSE.txt 에 PART 3 절 제목이 없다").that(part3).isNotEmpty()
        val headings = ITEM_HEADING.findAll(part3).map { it.groupValues[1] }.toList()
        assertWithMessage("PART 3 에서 번호 붙은 항목 머리를 찾지 못했다").that(headings).isNotEmpty()

        val missing = LEDGER.values.toSet().filterNot { name -> headings.any { it == name || it.startsWith("$name ") } }
        assertWithMessage("LICENSE.txt PART 3 에 항목이 없는 묶음 — PART 3 에 항목을 더한다").that(missing).isEmpty()
    }

    @Test
    fun `G-L3 - 고지 머리 목차는 세 부를 적는다`() {
        val head = notice.lineSequence().take(HEAD_LINES).joinToString("\n")
        assertThat(head).contains("PART 1 of 3")
        assertThat(head).contains("PART 2 of 3")
        assertThat(head).contains("PART 3 of 3")
    }

    @Test
    fun `G-L4 - 의존 선언은 알려진 구성만 쓰고 implementation 선언은 모두 읽힌다`() {
        val heads = declarationHeads(File(BUILD_SCRIPT).readText())

        assertWithMessage(
            "app/build.gradle.kts 의 dependencies 에 알려진 구성 밖의 선언이 있다 — APK 런타임에 드는 구성이면 이 가드의 " +
                "판정 대상과 LICENSE.txt PART 3 를 함께 고친다"
        ).that(heads.toSet() - KNOWN_CONFIGURATIONS).isEmpty()
        assertWithMessage("G-L1 이 읽지 못한 implementation 선언이 있다(한 줄 꼴이 아니다)")
            .that(declared.size).isEqualTo(heads.count { it == "implementation" })
    }

    private companion object {
        const val BUILD_SCRIPT = "build.gradle.kts"
        const val NOTICE_FILE = "src/main/assets/LICENSE.txt"

        /** 고지 PART 3 의 절 제목 줄. */
        const val PART3_TITLE = "PART 3 — Bundled Libraries"

        /** 머리 목차를 찾는 범위(줄 수) — 목차는 제목 세 줄 바로 아래다. */
        const val HEAD_LINES = 10

        /** 현재 선언 26개보다 조금 낮은 하한 — 스캔이 비거나 반쯤 끊긴 경우만 잡는다. */
        const val MIN_DECLARED = 20

        val IMPLEMENTATION = Regex("""^\s*implementation\((.+?)\)\s*(//.*)?$""")

        /** 선언 줄의 머리 — 줄 머리의 식별자와 여는 괄호(`implementation(` · `testImplementation(` …). */
        val DECLARATION_HEAD = Regex("""^\s*([A-Za-z]+)\(""")

        /** 고지 항목 머리 — 줄 머리의 번호와 이름(`8. Koin`). 이름만 잡는다. */
        val ITEM_HEADING = Regex("""^\d+\. (.+?)\r?$""", RegexOption.MULTILINE)

        /**
         * `dependencies { }` 안에서 허용하는 구성. `implementation` 만 APK 런타임 구성이고 G-L1 의 판정 대상이다 — 나머지는
         * 테스트 소스셋 · 디버그 빌드 전용이다.
         */
        val KNOWN_CONFIGURATIONS = setOf(
            "implementation",
            "testImplementation",
            "androidTestImplementation",
            "debugImplementation",
        )

        /** 직접 런타임 의존 선언(빌드 스크립트의 인자 문면) → 고지 PART 3 의 묶음 이름. */
        val LEDGER: Map<String, String> = mapOf(
            "composeBom" to "AndroidX",
            "androidx.compose.ui:ui" to "AndroidX",
            "androidx.compose.ui:ui-graphics" to "AndroidX",
            "androidx.compose.ui:ui-tooling-preview" to "AndroidX",
            "androidx.compose.material3:material3" to "AndroidX",
            "androidx.compose.material:material-icons-extended" to "AndroidX",
            "androidx.compose.foundation:foundation" to "AndroidX",
            "androidx.compose.foundation:foundation-layout" to "AndroidX",
            "androidx.activity:activity-compose:1.9.0" to "AndroidX",
            "androidx.lifecycle:lifecycle-viewmodel-compose:2.7.0" to "AndroidX",
            "androidx.lifecycle:lifecycle-runtime-compose:2.7.0" to "AndroidX",
            "libs.androidx.core.ktx" to "AndroidX",
            "libs.androidx.appcompat" to "AndroidX",
            "libs.material" to "Material Components for Android",
            "libs.androidx.lifecycle.viewmodel.ktx" to "AndroidX",
            "libs.androidx.lifecycle.runtime.ktx" to "AndroidX",
            "libs.androidx.activity.ktx" to "AndroidX",
            "libs.kotlinx.coroutines.android" to "kotlinx.coroutines",
            "libs.kotlinx.coroutines.core" to "kotlinx.coroutines",
            "libs.kotlinx.serialization.json" to "kotlinx.serialization",
            "libs.androidx.datastore.core" to "AndroidX",
            "libs.koin.android" to "Koin",
            "libs.koin.androidx.compose" to "Koin",
            "libs.androidx.tracing.ktx" to "AndroidX",
            "libs.androidx.profileinstaller" to "AndroidX",
            "libs.androidx.navigation.compose" to "AndroidX",
        )

        /**
         * 빌드 스크립트 문면에서 최상위 `dependencies { }` 블록 안 `implementation(…)` 선언의 인자를 순서대로 뽑는다.
         * 문자열 인자는 따옴표를 벗긴다. 블록 경계는 줄 머리의 `dependencies {` 부터 중괄호 짝이 닫히는 줄까지다.
         */
        fun implementationTokens(script: String): List<String> = dependencyBlockLines(script).mapNotNull { line ->
            IMPLEMENTATION.matchEntire(line)?.groupValues?.get(1)?.trim()?.removeSurrounding("\"")
        }

        /** 최상위 `dependencies { }` 블록 안 선언 줄의 머리 식별자를 순서대로 뽑는다. 주석 줄은 건너뛴다. */
        fun declarationHeads(script: String): List<String> = dependencyBlockLines(script).mapNotNull { line ->
            DECLARATION_HEAD.find(line.substringBefore("//"))?.groupValues?.get(1)
        }

        /** 줄 머리의 `dependencies {` 다음 줄부터 중괄호 짝이 닫히기 전 줄까지(줄 끝 `\r` 은 벗긴다). */
        private fun dependencyBlockLines(script: String): List<String> {
            val lines = mutableListOf<String>()
            var depth = 0
            var inside = false
            for (raw in script.lines()) {
                val line = raw.trimEnd('\r')
                if (!inside) {
                    if (line.trim() == "dependencies {") {
                        inside = true
                        depth = 1
                    }
                    continue
                }
                val code = line.substringBefore("//")
                depth += code.count { it == '{' } - code.count { it == '}' }
                if (depth <= 0) break
                lines += line
            }
            return lines
        }
    }
}
