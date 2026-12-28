// Android 라이브러리 모듈의 공통 설정 — Kotlin 은 AGP 내장 Kotlin 이 컴파일한다(AGP 9 의 기본값)

import com.android.build.api.dsl.LibraryExtension

plugins {
    id("typen.unit-test")
}

pluginManager.apply("com.android.library")

val catalog = extensions.getByType<VersionCatalogsExtension>().named("libs")

fun sdkVersion(alias: String): Int = catalog.findVersion(alias).get().requiredVersion.toInt()

extensions.configure<LibraryExtension> {
    // 패키지 이름 규칙과 같다 — `com.starpiece.typen.<모듈 경로>`, `-` 는 뺀다
    namespace = "com.starpiece.typen" + path.replace(':', '.').replace("-", "")
    compileSdk = sdkVersion("compileSdk")

    defaultConfig {
        minSdk = sdkVersion("minSdk")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    testFixtures {
        enable = true
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }
    }
}
