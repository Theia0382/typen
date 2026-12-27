// 렌더링 — 문서를 Canvas 에 그리는 파이프라인과 종류별 렌더러, 화면 · 페이지 좌표의 변환, 이미지 비트맵. 화면 · PDF · 썸네일이 함께 쓴다.
plugins {
    id("typen.android-library")
    id("typen.compose") // composable 은 없지만 화면이 이 모듈의 타입을 composable 인자로 받는다 — 안정성을 컴파일러가 판정하게 한다
}

android {
    buildFeatures {
        buildConfig = true // 디버그 빌드에서만 비트맵 캐시의 동작을 로그로 남긴다
    }
}

// 문서 모듈의 main 에서 막아 둔 생성자를 테스트와 test fixtures 컴파일에 허용한다
optInTestOnlyConstructors()

dependencies {
    api(project(":core:typography")) // 렌더 스택 조립이 폰트 해석기와 레이아웃 엔진을 받고 돌려준다
    implementation(project(":platform:logging:android"))
    val composeBom = platform(libs.androidx.compose.bom)
    api(composeBom)
    api("androidx.compose.ui:ui") // 뷰포트 좌표의 Offset · IntSize

    testFixturesImplementation(testFixtures(project(":core:document"))) // TestBodies
    testFixturesImplementation(libs.mockk)

    testImplementation(project(":core:testing")) // BaseTest
    testImplementation(testFixtures(project(":core:document"))) // TestBodies · TestDocuments
    testImplementation(testFixtures(project(":core:layout"))) // 시험용 텍스트 측정 · 줄바꿈
    testImplementation(testFixtures(project(":core:typography"))) // 실제 폰트의 측정 · 래스터 조립
    testImplementation(testFixtures(project(":platform:logging:api"))) // RecordingLogger
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockk)
    testImplementation(libs.robolectric)
    testImplementation(libs.truth)
}
