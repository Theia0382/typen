plugins {
    `kotlin-dsl`
}

dependencies {
    // 모듈이 쓰는 플러그인의 타입만 참조한다 — 실행할 판은 루트 build.gradle.kts 가 올린다
    compileOnly("org.jetbrains.kotlin:kotlin-gradle-plugin:${libs.versions.kotlin.get()}")
    compileOnly("org.jetbrains.kotlin:compose-compiler-gradle-plugin:${libs.versions.kotlin.get()}")
    compileOnly("com.android.tools.build:gradle-api:${libs.versions.agp.get()}")
}
