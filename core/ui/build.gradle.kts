// 화면 공용 — 테마, 둘 이상의 화면 모듈이 쓰는 컴포넌트와 Compose 도구, 결과 알림. 특정 화면의 상태와 편집 명령을 모른다.
plugins {
    id("typen.android-library")
    id("typen.compose")
}

android {
    buildFeatures {
        buildConfig = true // 디버그 빌드에서만 모달 창의 동작을 로그로 남긴다
    }
}

dependencies {
    implementation(project(":core:document")) // 가져오기 실패의 종류
    implementation(project(":core:typography")) // 테마 글꼴의 자산 경로
    implementation(project(":platform:logging:android"))

    // 공개 composable 의 인자와 테마에 드러난다
    val composeBom = platform(libs.androidx.compose.bom)
    api(composeBom)
    api("androidx.compose.foundation:foundation")
    api("androidx.compose.material3:material3")
    api("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview") // 테마 미리보기
    implementation(libs.androidx.lifecycle.runtime.compose)

    testFixturesImplementation(composeBom)
    testFixturesImplementation("androidx.compose.ui:ui-test-junit4")

    testImplementation(project(":core:testing")) // BaseTest
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.junit)
    testImplementation(libs.mockk)
    testImplementation(libs.robolectric)
    testImplementation(libs.truth)
    testImplementation(kotlin("reflect")) // 테마 값을 모두 훑는 검사
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("androidx.compose.ui:ui-test-manifest")
}
