// 모듈이 함께 쓰는 빌드 설정(convention plugin)을 담는 included build — 앱에 들어가지 않는다
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
    versionCatalogs {
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
}

rootProject.name = "build-logic"
