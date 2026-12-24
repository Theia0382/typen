// Android 에 의존하지 않는 순수 Kotlin 모듈의 공통 설정

import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension

plugins {
    id("typen.unit-test")
}

pluginManager.apply("org.jetbrains.kotlin.jvm")

extensions.configure<JavaPluginExtension> {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}

extensions.configure<KotlinJvmProjectExtension> {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_11)
        // Android SDK 가 아니라 빌드하는 JDK 를 보고 컴파일하므로, 기기에 없는 새 JDK API 를 쓰면 여기서 오류가 나게 한다
        freeCompilerArgs.add("-Xjdk-release=11")
    }
}
