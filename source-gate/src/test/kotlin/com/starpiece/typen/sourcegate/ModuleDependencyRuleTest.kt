package com.starpiece.typen.sourcegate

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * Gradle 모듈 사이의 의존을 빌드 파일로 검사한다. Gradle 모듈의 목록은 Overview §4.3 에 있다. 앱 패키지 아래의 폴더를 모듈로
 * 보는 구조 규칙은 `app` 의 구조 검사(`com.starpiece.typen.architecture`)가 본다.
 *
 * 빌드 파일에 선언하지 않은 모듈은 컴파일러가 보지 못하므로, 선언만 규칙을 지키면 코드도 지킨다. 순환은 Gradle 이 막는다.
 *
 * # 규칙
 *
 * - 앱 코드는 Gradle 모듈 하나(`app`)에 있다. 허용하는 프로젝트 의존은 `source-gate` 의 test fixtures 를 테스트 구성에서 쓰는
 *   것 하나다. 도구 모듈([RepositorySources.TOOLING_MODULES])은 다른 모듈의 코드를 쓰지 않고, 아무도 `app` 을 쓰지 않는다
 * - 패키지 하나는 Gradle 모듈 하나에만 있다(테스트 소스도 같다) — 측정 모듈이 앱과 같은 패키지를 쓰면 설치가 서로를 덮어쓴다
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

        assertThat(declarationsIn(app)).contains(Declaration("testImplementation", "source-gate", testFixtures = true))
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
        assertThat(violationsIn("app", """testImplementation(testFixtures(project(":source-gate")))""")).isEmpty()
        assertThat(violationsIn("app", """androidTestImplementation(testFixtures(project(":source-gate")))""")).isEmpty()
    }

    @Test
    fun `방향을 어긴 선언은 위반이다`() {
        assertThat(violationsIn("app", """implementation(project(":source-gate"))""")).hasSize(1)
        assertThat(violationsIn("app", """implementation(testFixtures(project(":source-gate")))""")).hasSize(1)
        assertThat(violationsIn("app", """implementation(project(":benchmark"))""")).hasSize(1)
        assertThat(violationsIn("app", """implementation(project(":core:document"))""")).hasSize(1)
        assertThat(violationsIn("app", """testImplementation(project(":core:testing"))""")).hasSize(1)
        assertThat(violationsIn("source-gate", """testImplementation(project(":app"))""")).hasSize(1)
        assertThat(violationsIn("benchmark", """implementation(project(":app"))""")).hasSize(1)
        assertThat(violationsIn("benchmark", """testImplementation(testFixtures(project(":source-gate")))""")).hasSize(1)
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

        /** 허용하는 의존은 도구 모듈이 아닌 모듈이 `source-gate` 의 test fixtures 를 테스트 구성에서 쓰는 것 하나다. */
        private fun isAllowed(module: String, declaration: Declaration): Boolean =
            module !in RepositorySources.TOOLING_MODULES && declaration.target == "source-gate" && declaration.testFixtures &&
                TEST_CONFIGURATION.matches(declaration.configuration)
    }
}
