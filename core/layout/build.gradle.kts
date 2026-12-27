// 레이아웃 — 줄 · 페이지 배치 엔진과 화면 · 페이지 좌표의 산식. 글자 폭을 재는 방법은 인터페이스로만 안다. Android 에 의존하지 않는다.
plugins {
    id("typen.kotlin-module")
    alias(libs.plugins.kotlin.serialization)
    `java-test-fixtures`
}

// 문서 모듈의 main 에서 막아 둔 생성자를 테스트와 test fixtures 컴파일에 허용한다
optInTestOnlyConstructors()
verifyComposeStabilityList()

dependencies {
    // 공개 타입에 드러난다(문서 모델 · Logger)
    api(project(":core:document"))
    api(project(":platform:logging:api"))

    testFixturesImplementation(testFixtures(project(":core:document"))) // TestBodies
    testFixturesImplementation(libs.mockk)
    testFixturesImplementation(libs.truth)

    testImplementation(testFixtures(project(":core:document"))) // TestBodies · TestDocuments
    testImplementation(testFixtures(project(":platform:logging:api"))) // RecordingLogger
    testImplementation(libs.junit)
    testImplementation(libs.truth)
}
