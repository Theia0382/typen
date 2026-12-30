import org.gradle.api.Project
import org.gradle.api.file.Directory
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.testing.Test
import java.io.File

/** 앱에 싣는 폰트의 자산 디렉터리 — Rust 테스트와, 폰트를 파일로 읽는 단위 테스트가 쓴다. */
val Project.fontDir: Directory get() = rootProject.layout.projectDirectory.dir("app/src/main/assets/fonts")

/** 호스트용 수식 엔진 라이브러리 — `app` 의 `cargoBuildHost` 가 만든다. 파일 이름은 빌드가 도는 OS 의 규칙을 따른다(`.so` · `.dylib` · `.dll`). */
val Project.formulaHostLibrary: File
    get() = rootProject.layout.projectDirectory
        .file("app/build/rust/target/release/${System.mapLibraryName("typen_formula")}").asFile

/**
 * 실제 수식 엔진을 적재하는 단위 테스트의 연결 — 호스트용 라이브러리를 먼저 만들어 적재 경로에 두고, 엔진에 넣을 폰트의 폴더를 시스템
 * 속성 `typen.fontDir` 로 넘긴다. 둘 다 테스트 클래스패스 밖의 파일이라 입력으로 배선해, 바뀌면 테스트가 다시 돈다(stale-pass 차단).
 */
fun Test.useFormulaEngine() {
    val library = project.formulaHostLibrary
    val fonts = project.fontDir
    dependsOn(":app:cargoBuildHost")
    inputs.file(library).withPropertyName("formulaHostLibrary").withPathSensitivity(PathSensitivity.NONE)
    inputs.dir(fonts).withPropertyName("fonts").withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("typen.fontDir", fonts.asFile.absolutePath)
    // 탐색 경로는 덮어쓰지 않고 앞에 더한다
    systemProperty(
        "java.library.path",
        listOfNotNull(library.parentFile.absolutePath, System.getProperty("java.library.path")).joinToString(File.pathSeparator)
    )
}
