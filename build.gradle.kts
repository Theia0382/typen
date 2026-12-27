// 저장소 전체에 걸리는 설정 — 플러그인 판과 전 모듈을 합치는 커버리지 보고서. 모듈이 함께 쓰는 설정은 build-logic 에 둔다.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.builtInKotlin) apply false
    alias(libs.plugins.android.test) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.kotlin.compose) apply false
    jacoco
}

// 라인 커버리지 — 모든 모듈의 실행 기록과 클래스를 합친 보고서 하나. 테스트를 돌리지 않고 남아 있는 실행 기록을 읽는다(테스트가
// 실패한 실행도 볼 수 있게 dependsOn 을 두지 않는다). 측정 정책은 QA 문서 "테스트 전략" §8.
tasks.register<JacocoReport>("jacocoTestReport") {
    description = "모든 모듈의 단위 테스트 라인 커버리지 보고서를 하나로 만든다"

    reports {
        xml.required.set(true)
        html.required.set(true)
        csv.required.set(false)
    }

    val generatedClasses = listOf(
        "**/R.class",
        "**/R$*.class",
        "**/BuildConfig.*",
        "**/Manifest*.*",
        "**/*Test*.*",
        "android/**/*.*",
        "**/data/binding/*",
        "**/databinding/*",
    )
    // 하위 프로젝트에서 읽는 것은 디렉터리 위치뿐이다. 앱에 들어가지 않는 테스트 도구 모듈은 재지 않는다
    val moduleDirs = subprojects.filter { it.path != ":core:testing" }.map { it.projectDir }
    // main 의 컴파일된 클래스가 놓이는 자리 — 옛 Kotlin 플러그인을 쓰는 Android 모듈, AGP 내장 Kotlin 을 쓰는 Android 모듈, 순수 Kotlin
    // 모듈. 모듈마다 하나에만 있다
    val classLocations = listOf(
        "build/tmp/kotlin-classes/debug",
        "build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes",
        "build/classes/kotlin/main",
    )
    sourceDirectories.setFrom(moduleDirs.flatMap { listOf(it.resolve("src/main/java"), it.resolve("src/main/kotlin")) })
    classDirectories.setFrom(
        moduleDirs.flatMap { module -> classLocations.map(module::resolve) }
            .map { classes -> fileTree(classes) { exclude(generatedClasses) } }
    )
    // 실행 기록이 놓이는 자리 — jacoco 플러그인의 기본 자리(앱 · 순수 Kotlin 모듈)와 AGP 가 라이브러리 모듈에 정하는 자리
    val executionLocations = listOf("build/jacoco", "build/outputs/unit_test_code_coverage")
    executionData.setFrom(
        moduleDirs.flatMap { module -> executionLocations.map(module::resolve) }.map { fileTree(it) { include("**/*.exec") } }
    )
    // 클래스나 실행 기록의 자리가 바뀌면 그 모듈의 몫은 보고서에서 오류 없이 빠진다 — main 소스가 있고 테스트를 돌린 모듈인데 둘 중
    // 하나라도 없으면 멈춘다
    doFirst {
        fun File.has(extension: String) = walkTopDown().any { it.extension == extension }
        val tested = moduleDirs.filter { it.resolve("src/main").has("kt") && it.resolve("build/test-results").has("xml") }
        val noClasses = tested.filter { module -> classLocations.none { module.resolve(it).isDirectory } }
        check(noClasses.isEmpty()) { "컴파일된 클래스를 찾지 못한 모듈: $noClasses" }
        val noRecords = tested.filter { module -> executionLocations.none { module.resolve(it).has("exec") } }
        check(noRecords.isEmpty()) { "실행 기록을 찾지 못한 모듈: $noRecords" }
    }
    // 순수 Kotlin 모듈에는 jacoco 플러그인이 만든 같은 이름의 작업이 있어 `jacocoTestReport` 로 부르면 그 모듈의 컴파일도 함께 돈다.
    // 테스트와 한 번에 부를 때도 있다. 둘 다 이 작업이 읽는 파일을 쓰므로 뒤에 돌게 한다
    mustRunAfter(subprojects.map { it.tasks.matching { task -> task.name.startsWith("compile") || task.name.startsWith("test") } })
}
