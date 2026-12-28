// Compose 컴파일러를 쓰는 모듈의 공통 설정 — 앱 코드가 Gradle 모듈 하나에 있어 컴파일러가 앱의 모든 클래스의 안정성을 직접 판정한다

pluginManager.apply("org.jetbrains.kotlin.plugin.compose")
