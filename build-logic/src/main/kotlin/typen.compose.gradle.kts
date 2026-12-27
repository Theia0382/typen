// Compose 컴파일러를 쓰는 모듈의 공통 설정
//
// Compose 컴파일러는 Compose 를 쓰지 않는 모듈의 클래스를 불안정으로 본다. 바뀌지 않는 값 클래스를 알려 주지 않으면 그 값을 받는
// composable 이 값이 같아도 인스턴스가 다를 때마다 다시 그린다. 목록이 규칙과 맞는지는 core/document 의 ComposeStabilityListTest 가 본다.

import org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerGradlePluginExtension
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

pluginManager.apply("org.jetbrains.kotlin.plugin.compose")

val stabilityList = rootProject.layout.projectDirectory.file("config/compose-stability.conf")

extensions.configure<ComposeCompilerGradlePluginExtension> {
    stabilityConfigurationFiles.add(stabilityList)
}

tasks.withType<KotlinCompile>().configureEach {
    // Compose 플러그인은 이 파일을 컴파일 입력으로 등록하지 않는다 — 목록만 바뀌어도 다시 컴파일하게 한다
    inputs.file(stabilityList).withPropertyName("composeStabilityList").withPathSensitivity(PathSensitivity.NONE)
}
