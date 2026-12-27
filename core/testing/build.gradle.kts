// Robolectric · Compose 테스트의 공통 실행 환경 — 다른 모듈의 테스트만 쓰고 앱에 들어가지 않는다. 테스트가 쓰는 도구라 main 에 둔다.
plugins {
    id("typen.android-library")
    id("typen.compose") // 이 모듈의 테스트가 composable 을 띄운다
}

dependencies {
    // BaseTest 의 공개 타입과 애너테이션
    api(libs.junit)
    implementation(testFixtures(project(":core:document"))) // TestBodies
    implementation(platform(libs.androidx.compose.bom))
    implementation("androidx.compose.ui:ui") // AndroidUiDispatcher · Snapshot
    implementation(libs.koin.test)
    implementation(libs.mockk)
    implementation(libs.robolectric)

    testImplementation(libs.truth)
    testImplementation("androidx.compose.foundation:foundation")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("androidx.compose.ui:ui-test-manifest")
}
