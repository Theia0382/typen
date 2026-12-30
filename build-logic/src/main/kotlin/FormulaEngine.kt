import org.gradle.api.Project
import org.gradle.api.file.Directory
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.testing.Test
import java.io.File

/** 앱에 싣는 폰트의 자산 디렉터리 — Rust 테스트와, 폰트를 파일로 읽는 단위 테스트가 쓴다. */
val Project.fontDir: Directory get() = rootProject.layout.projectDirectory.dir("app/src/main/assets/fonts")

/**
 * 호스트용 수식 엔진 라이브러리 — `app` 의 `cargoBuildHost` 가 만든다. 파일 이름은 빌드가 도는 OS 의 규칙을 따른다(`.so` · `.dylib` · `.dll`).
 *
 * cargo 산출물 폴더는 표준 개발 환경([devEnv]) 안팎에서 나눈다. 호스트용 산출물(라이브러리와 cargo 의 build script)은 그 환경의
 * glibc · 링커에 묶이는데 cargo 의 지문은 그것을 보지 않아, 같은 폴더를 함께 쓰면 다른 쪽이 만든 산출물을 최신으로 보고 그대로 쓴다.
 * 이 폴더의 부모가 Android 대상 빌드의 `CARGO_TARGET_DIR` 이기도 하다(`app` 의 `cargoTargetDir`).
 */
val Project.formulaHostLibrary: File
    get() = rootProject.layout.projectDirectory
        .file("app/build/rust/${if (devEnv.isEmpty()) "target" else "target-dev-env"}/release/${System.mapLibraryName("typen_formula")}")
        .asFile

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
