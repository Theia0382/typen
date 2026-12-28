import org.gradle.api.Project
import org.gradle.api.file.FileCollection
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.named
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

/**
 * 이 모듈의 테스트가 Compose 안정성 목록(`config/compose-stability.conf`)을 자기 클래스와 대조할 수 있게 한다 — 규칙은
 * `core/document` 의 test fixtures 에 있는 `ComposeStabilityCheck`, 부르는 것은 모듈마다의 `ComposeStabilityListTest` 다.
 *
 * 목록에 클래스를 올리는 모듈은 모두 부른다. 부르지 않은 모듈의 클래스가 목록에 있으면 `source-gate` 의 검사가 실패한다.
 */
fun Project.verifyComposeStabilityList() {
    val list = rootDir.resolve("config/compose-stability.conf")
    // 목록과 대조할 이 모듈의 클래스 — 테스트 클래스패스에는 jar 로 올라와 폴더로 훑을 수 없다. Android 모듈의 단위 테스트는 디버그
    // 변형이라 그 컴파일 작업의 출력 폴더를 읽는다
    val classes: FileCollection = if (pluginManager.hasPlugin("com.android.library") || pluginManager.hasPlugin("com.android.application")) {
        files(provider { tasks.named<KotlinCompile>("compileDebugKotlin").flatMap { it.destinationDirectory } })
    } else {
        extensions.getByType<SourceSetContainer>().getByName("main").output.classesDirs
    }
    tasks.withType<Test>().configureEach {
        inputs.file(list).withPropertyName("composeStabilityList").withPathSensitivity(PathSensitivity.NONE)
        systemProperty("typen.composeStability.list", list.absolutePath)
        systemProperty("typen.composeStability.classes", classes.asPath)
    }
}
