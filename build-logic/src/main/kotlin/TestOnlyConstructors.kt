import org.gradle.api.Project
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

/** 테스트 컴파일에만 허용하는 생성자의 opt-in 표지. */
private val TEST_ONLY_CONSTRUCTOR_MARKERS = listOf(
    "com.starpiece.typen.domain.document.model.TextRunConstructor",
)

/**
 * 테스트 전용 생성자의 표지([TEST_ONLY_CONSTRUCTOR_MARKERS])를 이 모듈의 테스트 컴파일에만 opt-in 한다. main 에서 부르면 opt-in
 * 오류라, Run 을 다시 만드는 main 코드는 수식 조각 인자를 명시해야 한다.
 *
 * 표지를 볼 수 있는 모듈만 부른다 — 표지가 클래스패스에 없으면 컴파일러가 경고한다.
 */
fun Project.optInTestOnlyConstructors() {
    tasks.withType<KotlinCompile>().configureEach {
        if (TEST_COMPILE_NAMES.any(name::contains)) compilerOptions.optIn.addAll(TEST_ONLY_CONSTRUCTOR_MARKERS)
    }
}

/** 테스트 컴파일 작업 이름에 드는 토막 — Android 단위 · 계측 테스트, 순수 Kotlin 모듈의 테스트와 test fixtures. */
private val TEST_COMPILE_NAMES = listOf("UnitTest", "AndroidTest", "compileTest")
