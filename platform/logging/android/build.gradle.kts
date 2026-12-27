// 로깅 포트의 Android 구현 — 빌드별로 어느 수준을 내보낼지 여기서 정한다.
plugins {
    id("typen.android-library")
}

android {
    buildFeatures {
        buildConfig = true // 디버그 빌드 여부로 출력 하한을 정한다
    }
}

dependencies {
    api(project(":platform:logging:api")) // AndroidLogger 가 Logger 다

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
}
