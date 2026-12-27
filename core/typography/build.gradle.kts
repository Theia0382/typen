// 타이포그래피 — 폰트 자산과 그 해석, 글자 폭 측정, 줄바꿈, 텍스트용 Paint. 레이아웃 엔진이 정한 인터페이스를 Android 로 구현한다.
plugins {
    id("typen.android-library")
}

// 문서 모듈의 main 에서 막아 둔 생성자를 테스트와 test fixtures 컴파일에 허용한다
optInTestOnlyConstructors()
verifyComposeStabilityList()

dependencies {
    api(project(":core:layout")) // ITextMeasurement · ILineBreaker 를 구현한다

    testFixturesImplementation(testFixtures(project(":core:layout"))) // 시험용 수식 폰트 정체
    testFixturesImplementation(libs.androidx.test.core)

    testImplementation(project(":core:testing")) // BaseTest
    testImplementation(testFixtures(project(":core:document"))) // ComposeStabilityCheck
    testImplementation(testFixtures(project(":core:layout"))) // 시험용 텍스트 측정 · 줄바꿈
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.junit)
    testImplementation(libs.mockk)
    testImplementation(libs.robolectric)
    testImplementation(libs.truth)
}
