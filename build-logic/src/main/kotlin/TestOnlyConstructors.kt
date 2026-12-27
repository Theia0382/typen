import org.gradle.api.Project
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

/** 테스트 컴파일 전체에 허용하는 생성자의 opt-in 표지 — main 에서는 컴파일 오류이거나 정해진 자리에서만 개별로 opt-in 한다. */
private val TEST_ONLY_CONSTRUCTOR_MARKERS = listOf(
    "com.starpiece.typen.core.document.model.TextRunConstructor",
    "com.starpiece.typen.core.document.body.StrokeLodConstructor",
)

/**
 * main 에서 함부로 부르지 못하게 막아 둔 생성자의 표지([TEST_ONLY_CONSTRUCTOR_MARKERS])를 이 모듈의 테스트 컴파일에 opt-in
 * 한다. 표지마다 막는 이유는 그 애노테이션의 KDoc 에 있다.
 *
 * 표지를 볼 수 있는 모듈만 부른다 — 표지가 클래스패스에 없으면 컴파일러가 경고한다.
 */
fun Project.optInTestOnlyConstructors() {
    tasks.withType<KotlinCompile>().configureEach {
        if (TEST_COMPILE_NAMES.any(name::contains)) compilerOptions.optIn.addAll(TEST_ONLY_CONSTRUCTOR_MARKERS)
    }
}

/** 테스트 컴파일 작업 이름에 드는 토막 — Android 단위 · 계측 테스트, 순수 Kotlin 모듈의 테스트, 두 종류 모듈의 test fixtures. */
private val TEST_COMPILE_NAMES = listOf("UnitTest", "AndroidTest", "compileTest", "TestFixtures")
