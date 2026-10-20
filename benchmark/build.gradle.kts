// 프레임 시간 측정 모듈 — 측정 앱(app 의 benchmark 빌드 유형)을 구동해 Perfetto 로 프레임을 잰다.
// self-instrumenting 이라 측정 APK 가 자기 프로세스에서 측정 앱을 조작한다. 판정 정의 · 쓰임은 QA 문서 "프레임 성능 측정".
plugins {
    alias(libs.plugins.android.test)
    alias(libs.plugins.kotlin.android)
}

android {
    // 측정 APK 의 package — 측정 앱 applicationId(com.starpiece.docunote.benchmark)와 겹치면 설치가 서로를 덮어쓴다
    namespace = "com.starpiece.docunote.macrobenchmark"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        create("benchmark") {
            isDebuggable = true
            signingConfig = getByName("debug").signingConfig
            matchingFallbacks += listOf("release")
        }
    }

    targetProjectPath = ":app"
    experimentalProperties["android.experimental.self-instrumenting"] = true

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
}

dependencies {
    implementation(libs.androidx.junit)
    implementation(libs.androidx.test.uiautomator)
    implementation(libs.androidx.benchmark.macro.junit4)
    implementation(libs.androidx.core.ktx) // FileProvider
}

// 측정 대상 빌드 유형만 만든다 — debug 변형은 측정 앱(비디버그)과 짝이 맞지 않는다
androidComponents {
    beforeVariants(selector().all()) { it.enable = it.buildType == "benchmark" }
}
