// 수식 — 내장 typst 엔진(Rust 크레이트 typen-formula)의 빌드와 어댑터, 조판 결과의 렌더러. 조판 포트는 core/document, 수식 렌더러의
// 인터페이스는 core/rendering 에 있다.
//
// Android 대상(arm64-v8a)은 cargo-ndk 로 빌드해 빌드 유형마다 jniLibs 생성 원천으로 싣고, 호스트 대상은 엔진 통합 테스트와
// Rust 테스트용으로 빌드한다. Rust 는 debug 앱에서도 release 프로필로 빌드한다(조판 시간 실측은 최적화한 엔진의 값이어야
// 한다). 툴체인 판은 크레이트의 rust-toolchain.toml 이 고정한다. cargo · cargo-ndk 는 ~/.cargo/bin 을 먼저 찾는다 —
// Gradle daemon 의 PATH 에 그 디렉터리가 없을 수 있다.
plugins {
    id("typen.android-library")
}

val crateDir = layout.projectDirectory.dir("src/main/rust/typen-formula")
val cargoTargetDir = formulaHostLibrary.parentFile.parentFile // 라이브러리는 이 아래 release/ 에 놓인다

android {
    ndkVersion = libs.versions.ndk.get()

    testOptions {
        unitTests.all {
            it.useFormulaEngine()
            // Rust 테스트는 단위 테스트 전체 실행에 함께 걸린다
            it.dependsOn("cargoTestHost")
            // 엔진 판 고정 가드가 읽는 크레이트 선언 · 잠금 파일 · 엔진 판 문면 — 라이브러리 바이트가 그대로인 판 지정 변경에도 다시 돈다
            it.inputs.files(crateDir.file("Cargo.toml"), crateDir.file("Cargo.lock"), crateDir.file("src/lib.rs"))
                .withPropertyName("formulaPinGuardCrate").withPathSensitivity(PathSensitivity.RELATIVE)
        }
    }
}

// 문서 모듈의 main 에서 막아 둔 생성자를 테스트와 test fixtures 컴파일에 허용한다
optInTestOnlyConstructors()
verifyComposeStabilityList()

/**
 * cargo-ndk 로 Android 라이브러리를 빌드해 [jniLibsDir]/<ABI>/ 에 놓는 작업 — 출력 디렉터리는 AGP 가 정하고, 실행마다 비운 뒤
 * 채운다(이름이 바뀌거나 없어진 라이브러리가 남아 APK 에 함께 실리지 않게).
 */
abstract class CargoNdkBuild : Exec() {
    @get:OutputDirectory
    abstract val jniLibsDir: DirectoryProperty
}

val cargoBinDir = File(providers.environmentVariable("HOME").get(), ".cargo/bin")
val cargoExecutable = cargoBinDir.resolve("cargo").takeIf { it.canExecute() }?.absolutePath ?: "cargo"
val cargoSearchPath = listOf(cargoBinDir.absolutePath, providers.environmentVariable("PATH").getOrElse(""))
    .joinToString(File.pathSeparator)
val crateInputs = listOf("src", "Cargo.toml", "Cargo.lock", "rust-toolchain.toml").map { crateDir.file(it).asFile }
val androidNdkDir = androidComponents.sdkComponents.ndkDirectory

androidComponents {
    onVariants { variant ->
        val cargoBuildAndroid = tasks.register<CargoNdkBuild>(
            "cargoBuildAndroid${variant.name.replaceFirstChar { it.uppercase() }}"
        ) {
            description = "수식 엔진 Rust 라이브러리를 arm64-v8a 로 빌드한다 (${variant.name})"
            workingDir = crateDir.asFile
            executable = cargoExecutable
            environment("CARGO_TARGET_DIR", cargoTargetDir.absolutePath)
            environment("PATH", cargoSearchPath)
            inputs.files(crateInputs).withPropertyName("formulaCrate").withPathSensitivity(PathSensitivity.RELATIVE)
            val outDir = jniLibsDir
            val ndkDir = androidNdkDir
            // cargo-ndk 의 선택지는 cargo 인자 앞에 와야 하므로 인자 전체를 실행 시점 값으로 만든다
            argumentProviders.add(CommandLineArgumentProvider {
                listOf(
                    "ndk", "-t", "arm64-v8a", "--platform", "31", "-o", outDir.get().asFile.absolutePath,
                    "build", "--release", "--locked",
                )
            })
            doFirst {
                outDir.get().asFile.run { deleteRecursively(); mkdirs() }
                (this as Exec).environment("ANDROID_NDK_HOME", ndkDir.get().asFile.absolutePath)
            }
        }
        variant.sources.jniLibs?.addGeneratedSourceDirectory(cargoBuildAndroid, CargoNdkBuild::jniLibsDir)
    }
}

tasks.register<Exec>("cargoBuildHost") {
    description = "수식 엔진 Rust 라이브러리를 호스트용으로 빌드한다 (엔진 통합 테스트 입력, 테스트 진입점 포함)"
    workingDir = crateDir.asFile
    commandLine(cargoExecutable, "build", "--release", "--locked", "--features", "test-hooks")
    environment("CARGO_TARGET_DIR", cargoTargetDir.absolutePath)
    environment("PATH", cargoSearchPath)
    inputs.files(crateInputs).withPropertyName("formulaCrate").withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.file(formulaHostLibrary)
}

tasks.register<Exec>("cargoTestHost") {
    description = "수식 엔진 Rust 단위 테스트를 돌린다 (단위 테스트 전체 실행에 함께 걸린다)"
    workingDir = crateDir.asFile
    commandLine(cargoExecutable, "test", "--release", "--locked", "--features", "test-hooks")
    environment("CARGO_TARGET_DIR", cargoTargetDir.absolutePath)
    environment("PATH", cargoSearchPath)
    inputs.files(crateInputs).withPropertyName("formulaCrate").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir(fontDir).withPropertyName("formulaFonts")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    val okMarker = layout.buildDirectory.file("rust/host/cargo-test.ok").get().asFile
    outputs.file(okMarker)
    doLast { okMarker.writeText("ok\n") }
}

dependencies {
    api(project(":core:rendering")) // FormulaRenderer 를 구현한다. 조판 포트와 폰트 해석기도 이 아래에 있다
    implementation(project(":platform:logging:android"))

    testImplementation(project(":core:testing")) // BaseTest
    testImplementation(testFixtures(project(":core:document"))) // TestBodies · 조판 결과의 깊이
    testImplementation(testFixtures(project(":platform:logging:api"))) // RecordingLogger
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.junit)
    testImplementation(libs.mockk)
    testImplementation(libs.robolectric)
    testImplementation(libs.truth)
}
