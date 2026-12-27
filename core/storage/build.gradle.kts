// 저장 — `.typen` 직렬화와 컨테이너 세션, 파일 I/O, 문서 저장소. 문서 모델이 정한 저장소 인터페이스를 구현한다.
plugins {
    id("typen.android-library")
    alias(libs.plugins.kotlin.serialization)
}

android {
    testOptions {
        unitTests.all {
            // 소스 문면을 읽는 테스트가 있다 — 바이트코드를 바꾸지 않는 변경에도 다시 돈다(stale-pass 차단)
            it.inputs.dir(project.layout.projectDirectory.dir("src/main/kotlin"))
                .withPropertyName("sourceGateMainSources").withPathSensitivity(PathSensitivity.RELATIVE)
        }
    }
}

// 문서 모듈의 main 에서 막아 둔 생성자를 테스트와 test fixtures 컴파일에 허용한다
optInTestOnlyConstructors()
verifyComposeStabilityList()

dependencies {
    // 공개 타입에 드러난다(문서 모델 · 저장소 인터페이스 · Logger)
    api(project(":core:document"))
    api(project(":platform:logging:api"))

    testFixturesImplementation(testFixtures(project(":core:document"))) // TestBodies · 문서 저장소 어댑터

    testImplementation(project(":core:testing")) // BaseTest
    testImplementation(testFixtures(project(":core:document"))) // TestBodies · TestDocuments
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.junit)
    testImplementation(libs.koin.test)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockk)
    testImplementation(libs.robolectric)
    testImplementation(libs.truth)
}
