// 문서 모델 — 문서 · 페이지 · 문단과 그 값 타입(좌표 · 획 · 도형 · 이미지 스타일 · 수식 조판 결과). 다른 모듈과 Android 에 의존하지 않는다.
plugins {
    id("typen.kotlin-module")
    alias(libs.plugins.kotlin.serialization)
    `java-test-fixtures`
}

// main 에서 막아 둔 생성자를 테스트와 test fixtures 컴파일에 허용한다
optInTestOnlyConstructors()

dependencies {
    // 공개 타입에 드러난다(KSerializer · StateFlow)
    api(libs.kotlinx.serialization.json)
    api(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
}

tasks.test {
    // 소스 검사가 읽는 이 모듈의 소스 — 바이트코드를 바꾸지 않는 변경에도 다시 돈다(stale-pass 차단)
    inputs.dir(layout.projectDirectory.dir("src/main/kotlin"))
        .withPropertyName("sourceGateMainSources").withPathSensitivity(PathSensitivity.RELATIVE)
    val stabilityList = rootDir.resolve("config/compose-stability.conf")
    inputs.file(stabilityList).withPropertyName("composeStabilityList").withPathSensitivity(PathSensitivity.NONE)
    systemProperty("typen.composeStability.list", stabilityList.absolutePath)
    // 목록과 대조할 이 모듈의 클래스 — 테스트 클래스패스에는 jar 로 올라와 폴더로 훑을 수 없다
    systemProperty("typen.composeStability.classes", sourceSets.main.get().output.classesDirs.asPath)
}
