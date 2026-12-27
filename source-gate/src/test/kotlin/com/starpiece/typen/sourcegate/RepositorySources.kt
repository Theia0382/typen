package com.starpiece.typen.sourcegate

import java.io.File

/**
 * 소스 검사가 훑는 파일의 정의 — 모든 검사가 여기서 파일을 얻는다. 검사마다 폴더를 따로 적으면 모듈이 늘 때 그 모듈만
 * 조용히 빠진다.
 *
 * 빈 스캔은 전체 개수가 아니라 **모듈마다** 막는다 — 비지 않아야 할 모듈에서 파일을 하나도 찾지 못하면 실패한다. 파일이
 * 모듈 사이를 옮겨 다녀도 전체 개수는 그대로라, 개수의 하한으로는 모듈 하나가 빠진 것을 알 수 없다.
 *
 * @param root 저장소 루트
 * @param modules 모듈 디렉터리(루트 기준 `/` 구분 경로). [repository] 는 빌드가 넘긴 Gradle 모듈 전체다
 */
internal class RepositorySources(private val root: File, private val modules: List<String>) {

    /** 앱에 들어가는 모듈 — [NOT_SHIPPED_MODULES] 만 이름으로 뺀다. 그래서 새 모듈은 저절로 든다. */
    val shippingModules: List<String> = modules - NOT_SHIPPED_MODULES

    /** 앱에 들어가는 모듈의 `src/main` 에 있는 Kotlin 파일. 파일이 없는 모듈이 있으면 실패한다. */
    fun mainKotlin(): List<File> = shippingModules.flatMap { module ->
        kotlinFiles(module, "main").also { check(it.isNotEmpty()) { "$module 의 main 소스에서 Kotlin 파일을 찾지 못했다" } }
    }

    /**
     * 앱에 들어가는 모듈의 main 소스 가운데 [packages](앱 패키지 아래 경로, 예: `presentation/rendering`) 아래의 파일 — 어느
     * 모듈에 있는지와 무관하다. 파일이 없는 패키지가 하나라도 있으면 실패한다. 코드가 옮겨지거나 이름이 바뀌면 그 패키지만
     * 조용히 빠지지 않고 여기서 드러난다.
     */
    fun mainKotlinIn(packages: List<String>): List<File> = packages.flatMap { name ->
        mainKotlin().filter { packagePathOf(it).startsWith("$name/") }
            .also { check(it.isNotEmpty()) { "main 소스에서 패키지 $name 의 Kotlin 파일을 찾지 못했다" } }
    }

    /** 앱에 들어가는 모듈 가운데 순수 Kotlin 모듈 — 빌드 파일이 `typen.kotlin-module` 을 쓴다. */
    fun pureKotlinModules(): List<String> =
        shippingModules.filter { "id(\"typen.kotlin-module\")" in stripKotlinComments(buildScripts().getValue(it).readText()) }

    /**
     * 모든 모듈의 `src/test` · `src/testFixtures` 와 [TESTING_MODULE] 의 `src/main` 에 있는 Kotlin 파일 — 이 모듈의 main 은
     * 테스트가 쓰는 도구라 테스트 소스로 본다. `src/test` 폴더가 있는데 파일이 없는 모듈이 있으면 실패한다.
     */
    fun testKotlin(): List<File> = kotlinFiles(TESTING_MODULE, "main") + modules.flatMap { module ->
        val tests = kotlinFiles(module, "test")
        check(tests.isNotEmpty() || !sourceSet(module, "test").isDirectory) { "$module 의 test 소스에서 Kotlin 파일을 찾지 못했다" }
        tests + kotlinFiles(module, "testFixtures")
    }.also { check(it.isNotEmpty()) { "테스트 소스를 찾지 못했다" } }

    /** 모든 모듈의 `src/androidTest` 에 있는 Kotlin 파일. */
    fun androidTestKotlin(): List<File> = modules.flatMap { kotlinFiles(it, "androidTest") }
        .also { check(it.isNotEmpty()) { "계측 테스트 소스를 찾지 못했다" } }

    /** 모든 모듈 · 모든 소스셋의 Kotlin 파일. 파일이 없는 모듈이 있으면 실패한다. */
    fun allKotlin(): List<File> = modules.flatMap { module ->
        kotlinFilesUnder(root.resolve(module).resolve("src"))
            .also { check(it.isNotEmpty()) { "$module 에서 Kotlin 파일을 찾지 못했다" } }
    }

    /** 모든 모듈의 `src/test/resources` 와 [TESTING_MODULE] 의 `src/main/resources` 에서 이름이 `name` 인 파일. */
    fun testResources(name: String): List<File> =
        (modules.map { sourceSet(it, "test") } + sourceSet(TESTING_MODULE, "main")).flatMap { directory ->
            directory.resolve("resources").walkTopDown().filter { it.isFile && it.name == name }.toList()
        }

    /** 모듈 디렉터리 → 그 빌드 파일. */
    fun buildScripts(): Map<String, File> = modules.associateWith { root.resolve(it).resolve("build.gradle.kts") }

    /** 저장소 루트 기준 경로 `path` 의 파일. */
    fun file(path: String): File = root.resolve(path)

    /** 저장소 루트 기준 `/` 구분 경로. */
    fun pathOf(file: File): String = file.relativeTo(root).invariantSeparatorsPath

    /** 앱 패키지(`com.starpiece.typen`) 아래의 경로 — 어느 모듈 · 소스 폴더에 있는지와 무관하다. */
    fun packagePathOf(file: File): String = pathOf(file).substringAfter("/com/starpiece/typen/")

    private fun sourceSet(module: String, name: String): File = root.resolve(module).resolve("src").resolve(name)

    private fun kotlinFiles(module: String, sourceSet: String): List<File> = kotlinFilesUnder(sourceSet(module, sourceSet))

    private fun kotlinFilesUnder(directory: File): List<File> =
        directory.walkTopDown().filter { it.isFile && it.extension == "kt" }.sortedBy { it.path }.toList()

    companion object {
        /** 앱의 모듈을 쓰지 않는 도구 모듈 — 프레임 측정과 이 검사 모듈. */
        val TOOLING_MODULES = setOf("benchmark", "source-gate")

        /** 여러 모듈의 테스트가 쓰는 실행 환경 도구의 모듈 — 도구 모듈과 달리 앱의 모듈을 쓴다. */
        const val TESTING_MODULE = "core/testing"

        /** 앱에 들어가지 않는 모듈. */
        val NOT_SHIPPED_MODULES = TOOLING_MODULES + TESTING_MODULE

        /** 이 저장소 — 루트와 모듈 목록은 빌드(`source-gate/build.gradle.kts`)가 system property 로 넘긴다. */
        val repository: RepositorySources by lazy {
            RepositorySources(File(property("typen.sourceGate.root")), property("typen.sourceGate.modules").split(","))
        }

        private fun property(name: String): String =
            checkNotNull(System.getProperty(name)) { "system property $name 이 없다 — Gradle 의 :source-gate:test 로 돌린다" }
    }
}
