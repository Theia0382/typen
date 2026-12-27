// 저장소 전체의 소스 · 빌드 파일을 텍스트로 검사하는 테스트 — 앱에 들어가지 않고 다른 모듈의 코드를 참조하지 않는다.
// 한 모듈의 파일만 보는 검사는 그 모듈의 테스트에 둔다.
plugins {
    id("typen.kotlin-module")
    `java-test-fixtures`
}

dependencies {
    testImplementation(libs.junit)
    testImplementation(libs.truth)
}

tasks.test {
    // 모듈 목록의 정본은 settings.gradle.kts 다. 빌드 파일이 없는 중간 경로(:core)는 모듈이 아니다
    val modules = rootProject.subprojects.filter { it.buildFile.isFile }.map { it.projectDir }
    systemProperty("typen.sourceGate.root", rootDir.absolutePath)
    systemProperty("typen.sourceGate.modules", modules.joinToString(",") { it.relativeTo(rootDir).invariantSeparatorsPath })

    // 검사가 읽는 파일 전부 — 바이트코드를 바꾸지 않는 변경(주석 · 의존 선언 · 고지 문면)에도 다시 돈다(stale-pass 차단)
    inputs.files(modules.map { module -> fileTree(module.resolve("src")) { include("**/*.kt", "test/resources/**", "main/resources/**") } })
        .withPropertyName("repositorySources").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(modules.map { it.resolve("build.gradle.kts") })
        .withPropertyName("moduleBuildScripts").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(rootDir.resolve("config/compose-stability.conf"))
        .withPropertyName("composeStabilityList").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(fileTree(rootDir.resolve("build-logic/src")))
        .withPropertyName("conventionPlugins").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(
        rootDir.resolve("app/src/main/assets/LICENSE.txt"),
        rootDir.resolve("core/formula/src/main/rust/typen-formula/Cargo.lock"),
        rootDir.resolve("core/formula/src/main/rust/typen-formula/notice-excluded.txt"),
    ).withPropertyName("licenseNotice").withPathSensitivity(PathSensitivity.RELATIVE)
}
