package com.starpiece.typen.sourcegate

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * Gradle 모듈 사이의 의존이 정해진 방향으로만 흐르는지 빌드 파일로 검사한다. Gradle 모듈의 목록과 이 방향은 Overview §4.3 에
 * 있다. 앱 패키지 아래의 폴더를 모듈로 보는 구조 규칙은 `app` 의 구조 검사(`com.starpiece.typen.architecture`)가 본다.
 *
 * 빌드 파일에 선언하지 않은 모듈은 컴파일러가 보지 못하므로, 선언만 규칙을 지키면 코드도 지킨다. 순환은 Gradle 이 막는다.
 *
 * # 규칙
 *
 * - 의존은 `app` → 기능 → `core` → `platform` 으로만 흐른다. `platform` 은 `platform` 만, `core` 는 `core` 와 `platform` 만, 기능은
 *   그 둘과 같은 기능 안의 모듈만 쓴다. 아무도 `app` 을 쓰지 않는다
 * - `editor` 아래의 모듈들은 한 기능이다. 그 밖의 최상위 모듈(`library` 등)은 저마다 한 기능이다
 * - 서로 다른 기능 사이의 의존은 상대가 공개한 포트만 쓰거나 화면 조립 모듈이 이어 붙이는 경우만 허용하고,
 *   [ALLOWED_FEATURE_DEPENDENCIES] 에 올린다. 이유는 Overview §4.3 에 적는다
 * - 도구 모듈([RepositorySources.TOOLING_MODULES])은 앱의 모듈을 쓰지 않는다. 앱의 모듈은 `source-gate` 의 test fixtures 를
 *   테스트 구성에서만 쓸 수 있다
 * - 테스트 환경 모듈([RepositorySources.TESTING_MODULE])은 앱에 들어가지 않으므로 테스트 구성에서만 쓴다. `core` 의 모듈을 알기
 *   때문에 `platform` 은 테스트에서도 쓰지 못한다
 * - 패키지 하나는 모듈 하나에만 있다(테스트 소스도 같다) — import 만 보고 어느 모듈의 것인지 안다
 *
 * 테스트 구성의 의존도 같은 방향을 따른다.
 */
class ModuleDependencyRuleTest {

    @Test
    fun `모든 모듈의 의존 선언이 규칙을 지킨다`() {
        val scripts = RepositorySources.repository.buildScripts().mapValues { stripKotlinComments(it.value.readText()) }
        val violations = scripts.flatMap { (module, script) -> violationsIn(module, script) }

        assertWithMessage("모듈 의존 규칙 위반").that(violations).isEmpty()
    }

    /** 실제 저장소에서 선언을 하나라도 읽었는지 — 읽는 꼴이 어긋나면 위 검사가 공허하게 통과한다. */
    @Test
    fun `이 저장소의 모듈 의존 선언을 읽는다`() {
        val app = stripKotlinComments(RepositorySources.repository.buildScripts().getValue("app").readText())

        assertThat(declarationsIn(app)).containsAtLeast(
            Declaration("implementation", "core/document", testFixtures = false),
            Declaration("testImplementation", "source-gate", testFixtures = true),
        )
    }

    /** 문서 모델은 모든 기능이 쓰는 바닥이다 — 다른 모듈이나 Android 를 쓰기 시작하면 그 의존이 전 모듈로 퍼진다. */
    @Test
    fun `문서 모듈은 다른 모듈과 Android 플러그인을 쓰지 않는다`() {
        val script = stripKotlinComments(RepositorySources.repository.buildScripts().getValue("core/document").readText())

        assertThat(script).contains("id(\"typen.kotlin-module\")")
        assertWithMessage("문서 모듈의 모듈 의존").that(ANY_MODULE_REFERENCE.findAll(script).map { it.value }.toList()).isEmpty()
        assertWithMessage("문서 모듈의 Android 참조").that(script.lowercase()).doesNotContain("android")
    }

    @Test
    fun `패키지 하나는 모듈 하나에만 있다`() {
        val sources = RepositorySources.repository
        val modules = sources.buildScripts().keys
        val modulesByPackage = sources.allKotlin().groupBy(
            { PACKAGE_DECLARATION.find(stripKotlinComments(it.readText()))?.groupValues?.get(1).orEmpty() },
            { file -> modules.single { sources.pathOf(file).startsWith("$it/src/") } },
        ).mapValues { it.value.toSet() }

        assertThat(modulesByPackage).containsKey("com.starpiece.typen.core.document.model")
        assertWithMessage("두 모듈에 걸친 패키지").that(modulesByPackage.filterValues { it.size > 1 }).isEmpty()
    }

    @Test
    fun `방향을 지키는 선언은 통과한다`() {
        assertThat(violationsIn("app", """implementation(project(":editor:screen"))""")).isEmpty()
        assertThat(violationsIn("app", """implementation(project(":core:document"))""")).isEmpty()
        assertThat(violationsIn("editor/session", """implementation(project(":editor:engine"))""")).isEmpty()
        assertThat(violationsIn("library", """api(project(":core:document"))""")).isEmpty()
        assertThat(violationsIn("core/layout", """api(project(":core:document"))""")).isEmpty()
        assertThat(violationsIn("app", """testImplementation(testFixtures(project(":source-gate")))""")).isEmpty()
        assertThat(violationsIn("core/layout", """testImplementation(testFixtures(project(":core:document")))""")).isEmpty()
        assertThat(violationsIn("platform/logging/android", """api(project(":platform:logging:api"))""")).isEmpty()
        assertThat(violationsIn("core/layout", """implementation(project(":platform:logging:api"))""")).isEmpty()
        assertThat(violationsIn("library", """implementation(project(":platform:logging:android"))""")).isEmpty()
        assertThat(violationsIn("core/typography", """testImplementation(project(":core:testing"))""")).isEmpty()
        assertThat(violationsIn("core/typography", """testFixturesApi(project(":core:testing"))""")).isEmpty()
        assertThat(violationsIn("core/testing", """api(testFixtures(project(":core:document")))""")).isEmpty()
    }

    @Test
    fun `방향을 어긴 선언은 위반이다`() {
        assertThat(violationsIn("core/document", """implementation(project(":library"))""")).hasSize(1)
        assertThat(violationsIn("core/document", """testImplementation(project(":library"))""")).hasSize(1)
        assertThat(violationsIn("core/layout", """implementation(project(":app"))""")).hasSize(1)
        assertThat(violationsIn("library", """implementation(project(":editor:engine"))""")).hasSize(1)
        assertThat(violationsIn("editor/toolbar", """implementation(project(":preferences"))""")).hasSize(1)
        assertThat(violationsIn("app", """implementation(project(":source-gate"))""")).hasSize(1)
        assertThat(violationsIn("app", """implementation(testFixtures(project(":source-gate")))""")).hasSize(1)
        assertThat(violationsIn("app", """implementation(project(":benchmark"))""")).hasSize(1)
        assertThat(violationsIn("source-gate", """testImplementation(project(":core:document"))""")).hasSize(1)
        assertThat(violationsIn("platform/logging/api", """implementation(project(":core:document"))""")).hasSize(1)
        assertThat(violationsIn("platform/logging/api", """implementation(project(":library"))""")).hasSize(1)
        assertThat(violationsIn("platform/logging/android", """testImplementation(project(":core:testing"))""")).hasSize(1)
        assertThat(violationsIn("core/ui", """implementation(project(":core:testing"))""")).hasSize(1)
        assertThat(violationsIn("core/testing", """implementation(project(":library"))""")).hasSize(1)
    }

    @Test
    fun `읽지 못하는 꼴의 모듈 의존은 위반이다`() {
        assertThat(violationsIn("app", """implementation(project(path = ":library"))""")).hasSize(1)
        assertThat(violationsIn("app", """implementation(projects.library)""")).hasSize(1)
        assertThat(violationsIn("app", """implementation(rootProject.project(":library"))""")).hasSize(1)
        assertThat(violationsIn("app", """"implementation"(project(":library"))""")).hasSize(1)
        assertThat(violationsIn("app", """implementation(project(":${'$'}name"))""")).hasSize(1)
        assertThat(violationsIn("app", "val target = project.layout.projectDirectory")).isEmpty()
    }

    private data class Declaration(val configuration: String, val target: String, val testFixtures: Boolean)

    private companion object {
        /** 허용한 기능 사이의 의존(쓰는 모듈 to 쓰이는 모듈) — 더할 때는 Overview §4 에 이유를 적는다. */
        val ALLOWED_FEATURE_DEPENDENCIES: Set<Pair<String, String>> = emptySet()

        val MODULE_DECLARATION = Regex("""\b(\w+)\(\s*(testFixtures\(\s*)?project\(\s*"(:[^"$]+)"\s*\)""")

        /** 모듈 의존을 적는 모든 꼴 — `project(…)` 호출(`rootProject.project(…)` 포함)과 타입 안전 접근자(`projects.…`). */
        val ANY_MODULE_REFERENCE = Regex("""(?<!\w)project\s*\(|(?<![\w.])projects\s*\.""")

        val PACKAGE_DECLARATION = Regex("""^package\s+([\w.]+)""", RegexOption.MULTILINE)

        val TEST_CONFIGURATION = Regex("""(?:test|androidTest|testFixtures)[A-Z]\w*""")

        fun declarationsIn(script: String): List<Declaration> = MODULE_DECLARATION.findAll(script).map {
            Declaration(it.groupValues[1], it.groupValues[3].trim(':').replace(':', '/'), it.groupValues[2].isNotEmpty())
        }.toList()

        /** [module] 의 빌드 파일 [script](주석을 걷은 것)에 있는 위반. */
        fun violationsIn(module: String, script: String): List<String> {
            val declarations = declarationsIn(script)
            val unread = ANY_MODULE_REFERENCE.findAll(script).count() - declarations.size
            return declarations.filterNot { isAllowed(module, it) }.map { "$module → ${it.target} (${it.configuration})" } +
                if (unread > 0) listOf("$module 에 읽지 못한 모듈 의존 선언 ${unread}건 — project(\":경로\") 꼴로 적는다") else emptyList()
        }

        private fun isAllowed(module: String, declaration: Declaration): Boolean {
            val target = declaration.target
            return when {
                target == "source-gate" -> declaration.testFixtures && TEST_CONFIGURATION.matches(declaration.configuration)
                module in RepositorySources.TOOLING_MODULES || target in RepositorySources.TOOLING_MODULES -> false
                target == "app" -> false
                isPlatform(module) -> isPlatform(target)
                target == RepositorySources.TESTING_MODULE -> TEST_CONFIGURATION.matches(declaration.configuration)
                module == "app" || isPlatform(target) || isCore(target) -> true
                isCore(module) -> false
                featureOf(module) == featureOf(target) -> true
                else -> module to target in ALLOWED_FEATURE_DEPENDENCIES
            }
        }

        private fun isPlatform(module: String): Boolean = module.startsWith("platform/")

        private fun isCore(module: String): Boolean = module.startsWith("core/")

        /** 모듈이 속한 기능 — 경로의 첫 토막(`editor/engine` → `editor`, `library` → `library`). */
        private fun featureOf(module: String): String = module.substringBefore('/')
    }
}
