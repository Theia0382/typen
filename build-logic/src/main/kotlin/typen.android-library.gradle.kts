// Android 라이브러리 모듈의 공통 설정
//
// Kotlin 은 AGP 내장 Kotlin 으로 컴파일한다. gradle.properties 가 내장 Kotlin 을 끄고 있어 모듈마다 플러그인으로 켠다. 옛 Kotlin
// 플러그인(org.jetbrains.kotlin.android)은 test fixtures 의 Kotlin 을 컴파일하지 않으면서 빌드는 성공시킨다.

import com.android.build.api.dsl.LibraryExtension

plugins {
    id("typen.unit-test")
}

pluginManager.apply("com.android.library")
pluginManager.apply("com.android.built-in-kotlin")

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
