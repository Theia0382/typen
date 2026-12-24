package com.starpiece.typen.sourcegate

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.security.MessageDigest

/**
 * 앱이 APK 에 싣는 서드파티 코드 · 폰트가 번들 고지(`app/src/main/assets/LICENSE.txt`)에 올라 있는지 보는 구조 가드.
 *
 * 고지 정본은 APK 자산 `LICENSE.txt` 하나다(ADR-0275). Gradle 런타임 라이브러리는 그 PART 3 에 프로젝트 묶음 단위로 수기
 * 기재하고, 수식 엔진 네이티브 라이브러리의 Rust 크레이트는 PART 4 에 `tools/rust_crate_notice.py` 가 생성한다. 수기 목록은
 * 의존을 더하거나 뺄 때 갱신을 잊기 쉬우므로 빌드 스크립트의 직접 의존 선언을 [LEDGER] 와, 생성 목록은 Rust 잠금 파일과
 * 대조해 그 순간을 실패로 드러낸다 — 의존을 바꾼 사람은 원장 · 고지를 함께 고치거나 고지를 다시 생성한다.
 *
 * # 판정
 *
 * - **G-L1**: 앱에 들어가는 모든 모듈([RepositorySources.shippingModules])의 `build.gradle.kts` 를 합쳐, `dependencies { }`
 *   안에서 줄 머리가 `implementation(` · `api(` 인 선언의 인자 토큰 집합이 [LEDGER] 키 집합과 같다. 저장소 안의 모듈
 *   (`project(…)`)은 서드파티가 아니라 뺀다. 같은 의존을 여러 모듈이 선언하는 것은 허용하고 한 모듈 안의 중복은 막는다.
 *   `testImplementation` · `androidTestImplementation` · `debugImplementation` 등은 APK 런타임에 들지 않거나(테스트) 디버그
 *   빌드에만 들어 대상이 아니다
 * - **G-L2**: [LEDGER] 의 값(고지의 묶음 이름) 각각이 `LICENSE.txt` PART 3 의 번호 붙은 항목 머리(`8. Koin` 꼴)로 있다 —
 *   본문 어딘가의 부분 일치(출처 URL 의 `InsertKoinIO/koin` 등)로는 통과하지 않는다. PART 3 범위는 PART 3 절 제목부터
 *   PART 4 절 제목 앞까지다(PART 4 의 크레이트 항목 머리가 섞이지 않게)
 * - **G-L3**: `LICENSE.txt` 머리 목차가 네 부(폰트 · 아이콘 · 라이브러리 · 수식 엔진)를 적는다
 * - **G-L4**: `dependencies { }` 안 선언은 알려진 구성([KNOWN_CONFIGURATIONS])만 쓰고, 런타임 구성([RUNTIME_CONFIGURATIONS])의
 *   선언은 모두 G-L1 이 읽는 한 줄 꼴이다 — 다른 런타임 구성(`runtimeOnly` · `releaseImplementation` 등)이나 설정 블록을 단
 *   `implementation(…) {` 꼴로 들어온 의존이 G-L1 을 조용히 비켜 가지 않게 한다. 모듈의 공통 설정(`build-logic` 의
 *   convention plugin)은 의존을 더하지 않는다 — 더하면 빌드 파일에 보이지 않는 의존이 생긴다
 * - **G-L5**: PART 4 머리의 `Cargo.lock sha256` 이 수식 엔진 크레이트 잠금 파일의 실제 sha256 과 같다 — 잠금 파일이 바뀌면
 *   고지를 다시 생성해야 통과한다
 * - **G-L6**: PART 4 의 크레이트 목록(`이름 판`)과 생성기가 함께 쓴 제외 목록(`notice-excluded.txt`)이 겹치지 않고, 둘의
 *   합집합이 잠금 파일의 `[[package]]` 전체와 같다. PART 4 목록은 하한([MIN_RUST_CRATES]) 이상이다. 잠금 파일에는 의존
 *   종류 · 플랫폼 조건이 없어 "링크되는 크레이트" 를 여기서 다시 셀 수 없으므로, 생성기의 분류를 잠금 파일 전체와 맞춰
 *   손 편집의 누락 · 오기를 잡는다
 * - **G-L7**: PART 1 에 수식 폰트 항목 머리(`New Computer Modern Math`)가 있고, GUST Font License · LaTeX Project Public
 *   License 전문이 첫 줄부터 끝 줄까지 실려 있다(각 전문의 머리 · 꼬리 문구)
 * - **G-L0**: 파서 자기진단과 스캔 하한 — 경로 오타 · 형식 변경으로 스캔이 비어 공허하게 통과하지 않게 한다
 *
 * # 한계
 *
 * Gradle 쪽은 직접 의존만 본다. 직접 의존이 그대로인데 전이 의존으로 새 라이브러리 묶음이 들어오면(예: 라이브러리 판 올림이
 * 새 프로젝트에 의존) 잡지 못한다 — 그런 변경은 release 런타임 의존성 트리(`:app:dependencies --configuration
 * releaseRuntimeClasspath`)를 고지 PART 3 와 대조해 확인한다. Rust 쪽의 링크 대상 판별(어느 크레이트가 라이브러리에
 * 들어가는가)은 생성기가 하고 이 가드는 그 결과와 잠금 파일의 정합만 본다 — 생성기 결과가 지금 잠금 파일 · 레지스트리와
 * 같은지는 `python3 tools/rust_crate_notice.py --check` 로 확인한다.
 *
 * # 입력
 *
 * 읽는 파일(모듈의 빌드 파일 · 고지 · Rust 잠금 파일 · 제외 목록)은 이 모듈의 테스트 작업의 명시 입력이다
 * (`source-gate/build.gradle.kts`) — 바이트코드를 바꾸지 않는 의존 선언 · 고지 문면 · 잠금 파일 변경에도 다시 돈다.
 */
class BundledLicenseNoticeGuardTest {

    private val sources = RepositorySources.repository

    /** 앱에 들어가는 모듈 → 빌드 파일 문면. */
    private val scripts: Map<String, String> by lazy {
        sources.buildScripts().filterKeys { it in sources.shippingModules }.mapValues { it.value.readText() }
    }

    /** 앱에 들어가는 모듈 → 서드파티 런타임 의존 선언. */
    private val declared: Map<String, List<String>> by lazy { scripts.mapValues { runtimeTokens(it.value) } }

    private val notice: String by lazy { sources.file(NOTICE_FILE).readText(Charsets.UTF_8) }

    @Test
    fun `G-L0 - 파서는 런타임 의존 선언만 뽑고 스캔은 비지 않는다`() {
        val sample = """
            plugins {
                implementation("not.in:dependencies")
            }
            dependencies {
                // implementation("commented:out")
                implementation(composeBom)
                api(libs.kotlinx.coroutines.core)
                implementation(project(":core:document"))
                testImplementation(testFixtures(project(":core:document")))
                testImplementation(libs.junit)
                androidTestImplementation("androidx.test:core")
                debugImplementation("androidx.compose.ui:ui-tooling")
                implementation("androidx.compose.ui:ui")  // 꼬리 주석
            }
        """.trimIndent().replace("\n", "\r\n")

        assertThat(runtimeTokens(sample))
            .containsExactly("composeBom", "libs.kotlinx.coroutines.core", "androidx.compose.ui:ui").inOrder()
        assertThat(declarationHeads(sample)).containsExactly(
            "implementation",
            "api",
            "implementation",
            "testImplementation",
            "testImplementation",
            "androidTestImplementation",
            "debugImplementation",
            "implementation",
        ).inOrder()
        assertThat(CONVENTION_PLUGIN_DEPENDENCY.containsMatchIn("dependencies {\n    implementation(libs.koin.android)\n}")).isTrue()
        assertThat(CONVENTION_PLUGIN_DEPENDENCY.containsMatchIn("""dependencies { "runtimeOnly"(libs.koin.android) }""")).isTrue()
        assertThat(CONVENTION_PLUGIN_DEPENDENCY.containsMatchIn("""project.dependencies.add("api", libs.koin.android)""")).isTrue()
        assertThat(CONVENTION_PLUGIN_DEPENDENCY.containsMatchIn("""    id("typen.unit-test")""")).isFalse()
        assertWithMessage("빌드 스크립트 스캔 결과가 하한보다 적다 — 경로 · 형식을 확인한다")
            .that(declared.values.sumOf { it.size }).isAtLeast(MIN_DECLARED)
    }

    @Test
    fun `G-L1 - 직접 런타임 의존 선언은 원장과 같다`() {
        assertWithMessage(
            "모듈 빌드 파일의 implementation · api 선언이 원장과 다르다 — 의존을 더하거나 뺐으면 " +
                "$NOTICE_FILE PART 3 와 이 테스트의 LEDGER 를 함께 고친다"
        ).that(declared.values.flatten().toSet()).isEqualTo(LEDGER.keys)
        for ((module, tokens) in declared) {
            assertWithMessage("$module 이 같은 의존을 두 번 선언했다").that(tokens).containsNoDuplicates()
        }
    }

    @Test
    fun `G-L2 - 원장의 묶음 이름은 모두 고지 PART 3 의 항목 머리에 있다`() {
        val part3 = notice.substringAfter(PART3_TITLE, missingDelimiterValue = "").substringBefore(PART4_TITLE)
        assertWithMessage("LICENSE.txt 에 PART 3 절 제목이 없다").that(part3).isNotEmpty()
        val headings = ITEM_HEADING.findAll(part3).map { it.groupValues[1] }.toList()
        assertWithMessage("PART 3 에서 번호 붙은 항목 머리를 찾지 못했다").that(headings).isNotEmpty()

        val missing = LEDGER.values.toSet().filterNot { name -> headings.any { it == name || it.startsWith("$name ") } }
        assertWithMessage("LICENSE.txt PART 3 에 항목이 없는 묶음 — PART 3 에 항목을 더한다").that(missing).isEmpty()
    }

    @Test
    fun `G-L3 - 고지 머리 목차는 네 부를 적는다`() {
        val head = notice.lineSequence().take(HEAD_LINES).joinToString("\n")
        assertThat(head).contains("PART 1 of 4")
        assertThat(head).contains("PART 2 of 4")
        assertThat(head).contains("PART 3 of 4")
        assertThat(head).contains("PART 4 of 4")
    }

    @Test
    fun `G-L5 - PART 4 는 지금 Rust 잠금 파일에서 생성됐다`() {
        val part4 = notice.substringAfter(PART4_TITLE, missingDelimiterValue = "")
        assertWithMessage("LICENSE.txt 에 PART 4 절 제목이 없다").that(part4).isNotEmpty()
        val recorded = LOCK_DIGEST.find(part4)?.groupValues?.get(1)
        assertWithMessage("PART 4 머리에 Cargo.lock sha256 줄이 없다").that(recorded).isNotNull()

        val actual = MessageDigest.getInstance("SHA-256").digest(sources.file(LOCK_FILE).readBytes())
            .joinToString("") { "%02x".format(it) }
        assertWithMessage(
            "Rust 잠금 파일이 바뀌었는데 고지 PART 4 가 그대로다 — python3 tools/rust_crate_notice.py --write 로 다시 만든다"
        ).that(recorded).isEqualTo(actual)
    }

    @Test
    fun `G-L6 - PART 4 크레이트와 제외 목록의 합집합은 잠금 파일 패키지 전체와 같다`() {
        val listed = RUST_CRATE_HEADING.findAll(notice.substringAfter(PART4_TITLE, missingDelimiterValue = ""))
            .map { it.groupValues[1] to it.groupValues[2] }.toList()
        val excluded = sources.file(EXCLUDED_FILE).readLines(Charsets.UTF_8)
            .filterNot { it.isBlank() || it.startsWith("#") }
            .map { line -> line.substringBefore(" — ").split(" ").let { it[0] to it[1] } }
        val locked = LOCK_PACKAGE.findAll(sources.file(LOCK_FILE).readText(Charsets.UTF_8))
            .map { it.groupValues[1] to it.groupValues[2] }.toSet()

        assertWithMessage("PART 4 크레이트 목록이 하한보다 적다 — 생성 결과 · 항목 머리 형식을 확인한다")
            .that(listed.size).isAtLeast(MIN_RUST_CRATES)
        assertWithMessage("PART 4 에 같은 크레이트가 두 번 있다").that(listed).containsNoDuplicates()
        assertWithMessage("PART 4 와 제외 목록에 함께 있는 크레이트").that(listed.toSet() intersect excluded.toSet()).isEmpty()
        assertWithMessage(
            "PART 4 · 제외 목록의 합집합이 Cargo.lock 패키지와 다르다 — python3 tools/rust_crate_notice.py --write 로 다시 만든다"
        ).that(listed.toSet() + excluded.toSet()).isEqualTo(locked)
    }

    @Test
    fun `G-L7 - PART 1 은 수식 폰트 항목과 GUST · LPPL 전문을 싣는다`() {
        val part1 = notice.substringAfter(PART1_TITLE, missingDelimiterValue = "").substringBefore(PART2_TITLE)
        assertWithMessage("LICENSE.txt 에 PART 1 절 제목이 없다").that(part1).isNotEmpty()
        val headings = ITEM_HEADING.findAll(part1).map { it.groupValues[1] }.toList()
        assertWithMessage("PART 1 에 수식 폰트 항목 머리가 없다").that(headings.any { it.startsWith("New Computer Modern Math") })
            .isTrue()
        assertThat(part1).contains("This is version 1.0, dated 22 June 2009, of the GUST Font License.")
        assertThat(part1).contains("is part of all distributions of LaTeX version 2006/05/20 or later.")
        assertThat(part1).contains("LPPL Version 1.3c  2008-05-04")
        assertThat(part1).contains("entitled to make reasonable conjectures as to which files comprise")
    }

    @Test
    fun `G-L4 - 의존 선언은 알려진 구성만 쓰고 런타임 구성의 선언은 모두 읽힌다`() {
        for ((module, script) in scripts) {
            val heads = declarationHeads(script)
            assertWithMessage(
                "$module 의 dependencies 에 알려진 구성 밖의 선언이 있다 — APK 런타임에 드는 구성이면 이 가드의 " +
                    "판정 대상과 LICENSE.txt PART 3 를 함께 고친다"
            ).that(heads.toSet() - KNOWN_CONFIGURATIONS).isEmpty()
            assertWithMessage("$module 에 G-L1 이 읽지 못한 런타임 의존 선언이 있다(한 줄 꼴이 아니다)")
                .that(runtimeArguments(script)).hasSize(heads.count { it in RUNTIME_CONFIGURATIONS })
        }

        val conventionPlugins = sources.file(CONVENTION_PLUGINS).walkTopDown().filter { it.isFile }.toList()
        assertWithMessage("$CONVENTION_PLUGINS 에서 파일을 찾지 못했다").that(conventionPlugins).isNotEmpty()
        assertWithMessage("모듈에 의존을 더하는 convention plugin — 의존은 모듈의 빌드 파일에 적는다")
            .that(conventionPlugins.filter { CONVENTION_PLUGIN_DEPENDENCY.containsMatchIn(stripKotlinComments(it.readText())) })
            .isEmpty()
    }

    private companion object {
        const val NOTICE_FILE = "app/src/main/assets/LICENSE.txt"

        const val LOCK_FILE = "app/src/main/rust/typen-formula/Cargo.lock"
        const val EXCLUDED_FILE = "app/src/main/rust/typen-formula/notice-excluded.txt"

        const val CONVENTION_PLUGINS = "build-logic/src/main/kotlin"

        /** convention plugin 이 모듈에 의존을 더하는 꼴 — 구성 이름과 무관하게 `dependencies { … }` 블록과 `dependencies.add(…)`. */
        val CONVENTION_PLUGIN_DEPENDENCY = Regex("""\bdependencies\s*[.{]""")

        /** 고지 각 부의 절 제목 줄. */
        const val PART1_TITLE = "PART 1 — Bundled Fonts"
        const val PART2_TITLE = "PART 2 — Bundled Icons"
        const val PART3_TITLE = "PART 3 — Bundled Libraries"
        const val PART4_TITLE = "PART 4 — Formula Engine (Rust crates)"

        /** 현재 링크되는 크레이트 248 개보다 낮은 하한 — 스캔이 비거나 반쯤 끊긴 경우만 잡는다. */
        const val MIN_RUST_CRATES = 200

        /** PART 4 머리의 잠금 파일 digest 줄. */
        val LOCK_DIGEST = Regex("""Cargo\.lock sha256: ([0-9a-f]{64})""")

        /** PART 4 크레이트 항목 머리 — `12. typst 0.15.1 [Apache-2.0]`. */
        val RUST_CRATE_HEADING = Regex("""^\d+\. (\S+) (\S+) \[[^\]]+\]\r?$""", RegexOption.MULTILINE)

        /** 잠금 파일의 패키지 머리 — `[[package]]` 바로 아래 name · version 두 줄. */
        val LOCK_PACKAGE = Regex("""^\[\[package\]\]\r?\nname = "([^"]+)"\r?\nversion = "([^"]+)"""", RegexOption.MULTILINE)

        /** 머리 목차를 찾는 범위(줄 수) — 목차는 제목 세 줄 바로 아래다. */
        const val HEAD_LINES = 10

        /** 현재 선언 26개보다 조금 낮은 하한 — 스캔이 비거나 반쯤 끊긴 경우만 잡는다. */
        const val MIN_DECLARED = 20

        /** APK 런타임에 드는 구성 — G-L1 의 판정 대상이다. */
        val RUNTIME_CONFIGURATIONS = setOf("implementation", "api")

        val RUNTIME_DECLARATION = Regex("""^\s*(?:implementation|api)\((.+?)\)\s*(//.*)?$""")

        /** 선언 줄의 머리 — 줄 머리의 식별자와 여는 괄호(`implementation(` · `testImplementation(` …). */
        val DECLARATION_HEAD = Regex("""^\s*([A-Za-z]+)\(""")

        /** 고지 항목 머리 — 줄 머리의 번호와 이름(`8. Koin`). 이름만 잡는다. */
        val ITEM_HEADING = Regex("""^\d+\. (.+?)\r?$""", RegexOption.MULTILINE)

        /**
         * `dependencies { }` 안에서 허용하는 구성. [RUNTIME_CONFIGURATIONS] 밖의 것은 테스트 소스셋 · test fixtures · 디버그 빌드
         * 전용이다.
         */
        val KNOWN_CONFIGURATIONS = RUNTIME_CONFIGURATIONS + setOf(
            "testFixturesImplementation",
            "testFixturesApi",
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
         * 빌드 스크립트 문면에서 최상위 `dependencies { }` 블록 안 런타임 구성([RUNTIME_CONFIGURATIONS]) 선언의 인자를 순서대로
         * 뽑는다. 문자열 인자는 따옴표를 벗긴다. 블록 경계는 줄 머리의 `dependencies {` 부터 중괄호 짝이 닫히는 줄까지다.
         */
        fun runtimeArguments(script: String): List<String> = dependencyBlockLines(script).mapNotNull { line ->
            RUNTIME_DECLARATION.matchEntire(line)?.groupValues?.get(1)?.trim()?.removeSurrounding("\"")
        }

        /** [runtimeArguments] 가운데 서드파티 의존 — 저장소 안의 모듈(`project(…)`)을 뺀 것. */
        fun runtimeTokens(script: String): List<String> = runtimeArguments(script).filterNot { it.startsWith("project(") }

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
