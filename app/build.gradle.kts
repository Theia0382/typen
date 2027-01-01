plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.serialization)
    id("typen.compose")
    id("typen.unit-test")
}

// 수식 엔진 — 내장 typst 엔진(Rust 크레이트 typen-formula)의 자리. 빌드 작업은 아래 "수식 엔진의 빌드" 에 있다
val crateDir = layout.projectDirectory.dir("src/main/rust/typen-formula")
val cargoTargetDir = formulaHostLibrary.parentFile.parentFile // 라이브러리는 이 아래 release/ 에 놓인다

// Robolectric 런타임(android-all-instrumented) — Gradle 이 테스트 전에 받아 한 폴더에 모으고, 테스트 JVM 은 그 폴더에서만 찾는다
// (robolectric.dependency.dir 을 주면 Robolectric 은 내려받지 않는다). 좌표는 버전 카탈로그의 robolectric-runtime 묶음이 정본이다.
// 테스트가 쓰는 SDK 의 jar 가 폴더에 없으면 그 SDK 의 테스트가 "Path is not a file" 로 실패한다.
// 좌표마다 따로 해석한다 — 모두 같은 모듈의 다른 판이라 한 설정에 담으면 Gradle 의 판 충돌 해결이 하나만 남긴다
val robolectricRuntimeJars = libs.bundles.robolectric.runtime.get().map { jar ->
    configurations.detachedConfiguration(dependencies.create("${jar.module}:${jar.version}")).apply { isTransitive = false }
}
val robolectricRuntimeDir = layout.buildDirectory.dir("robolectric-runtime")
val syncRobolectricRuntime = tasks.register<Sync>("syncRobolectricRuntime") {
    description = "Robolectric 런타임 jar 를 단위 테스트가 읽는 폴더에 모은다"
    from(robolectricRuntimeJars)
    into(robolectricRuntimeDir)
}

android {
    namespace = "com.starpiece.typen"
    compileSdk = libs.versions.compileSdk.get().toInt()
    buildToolsVersion = libs.versions.buildTools.get()
    ndkVersion = libs.versions.ndk.get() // 수식 엔진의 교차 빌드(cargo-ndk)와 네이티브 라이브러리의 심볼을 떼는 데 쓴다

    defaultConfig {
        applicationId = "com.starpiece.typen"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        // 프레임 측정 빌드(Macrobenchmark 대상) — release 와 같은 코드(R8 없음)를 비디버그 · profileable 로 만든다.
        // debug 앱과 나란히 설치되도록 applicationId 를 분리한다. 판정 정의 · 쓰임은 QA 문서 "프레임 성능 측정".
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
            isDebuggable = false
            applicationIdSuffix = ".benchmark"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        buildConfig = true  // Enable BuildConfig generation
        compose = true      // Enable Jetpack Compose
    }

    // 프레임 측정 시험 문서(측정 모듈 assets)를 단위 테스트 클래스패스에 연결한다 — 커밋된 바이트를 import 테스트가 그대로 읽는다
    sourceSets {
        getByName("test").resources.directories.add("../benchmark/src/main/assets")
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true  // Mock android.util.Log for unit tests
            all {
                // 소스 게이트(소스 텍스트를 읽는 테스트 — 순수성 게이트 · 결선 게이트)가 읽는 이 모듈의 소스를 테스트 태스크
                // 입력으로 배선한다. 바이트코드를 바꾸지 않는 변경(주석 · KDoc)에도 테스트가 최신이 아니게 되어 게이트가 다시
                // 돈다(stale-pass 차단). 모든 모듈을 훑는 검사는 source-gate 모듈에 있다. 경로는 구성 시점 값이다
                // (configuration cache 직렬화 제약 — 공통 설정 typen.unit-test 의 gc 주석과 같다).
                it.inputs.dir(project.layout.projectDirectory.dir("src/main/java"))
                    .withPropertyName("sourceGateMainSources")
                    .withPathSensitivity(PathSensitivity.RELATIVE)
                // 렌더 기준 비교가 실제 수식 엔진을, 글자 폭 예산 테스트가 폰트 파일을 쓴다
                it.useFormulaEngine()
                // Robolectric 런타임 — 모은 jar 를 입력으로 배선하고(모으는 작업에 의존한다) 그 폴더를 Robolectric 에 넘긴다
                it.inputs.files(syncRobolectricRuntime).withPropertyName("robolectricRuntime")
                    .withPathSensitivity(PathSensitivity.NAME_ONLY)
                it.systemProperty("robolectric.dependency.dir", robolectricRuntimeDir.get().asFile.absolutePath)
                // Rust 테스트는 단위 테스트 전체 실행에 함께 걸린다
                it.dependsOn("cargoTestHost")
                // 엔진 판 고정 가드가 읽는 크레이트 선언 · 잠금 파일 · 엔진 판 문면 — 라이브러리 바이트가 그대로인 판 지정 변경에도 다시 돈다
                it.inputs.files(crateDir.file("Cargo.toml"), crateDir.file("Cargo.lock"), crateDir.file("src/lib.rs"))
                    .withPropertyName("formulaPinGuardCrate").withPathSensitivity(PathSensitivity.RELATIVE)

                // 렌더 기준 비교(renderbaseline 패키지) — 기준 문서 · 그림의 자리와, 실패한 그림을 남길 자리를 넘긴다. 기준만 바뀌어도
                // 다시 돌도록 입력으로 배선한다(stale-pass 차단). 기준을 다시 쓸 때만
                // -Ptypen.renderBaseline.update=images(기준 그림) · document(기준 문서)를 준다. 갱신 실행은 skipped 로 끝난다.
                val renderBaselineDir = project.layout.projectDirectory.dir("src/test/render-baseline")
                val renderBaselineReportDir = project.layout.buildDirectory.dir("reports/render-baseline").get().asFile
                it.inputs.dir(renderBaselineDir)
                    .withPropertyName("renderBaseline")
                    .withPathSensitivity(PathSensitivity.RELATIVE)
                it.systemProperty("typen.renderBaseline.dir", renderBaselineDir.asFile.absolutePath)
                it.systemProperty("typen.renderBaseline.reportDir", renderBaselineReportDir.absolutePath)
                it.systemProperty(
                    "typen.renderBaseline.update",
                    project.providers.gradleProperty("typen.renderBaseline.update").getOrElse("")
                )
                // 기준을 다시 쓰는 실행은 표준 개발 환경에서만 받는다 — 그 표지를 넘긴다
                it.systemProperty("typen.devEnv", project.devEnv)
                it.doFirst { renderBaselineReportDir.deleteRecursively() }

                // 구조 검사(architecture 패키지)의 견본 — 견본 앱의 import 를 읽으려고 테스트 소스 폴더를 넘긴다
                it.systemProperty(
                    "typen.architecture.sampleSourceRoot",
                    project.layout.projectDirectory.dir("src/test/java").asFile.absolutePath
                )

                // 구조 검사가 읽는 제품 코드 — 앱 코드는 이 모듈 하나에 있다. import 만 바꾼 변경에도 다시 돌도록 소스를 입력으로
                // 배선한다(stale-pass 차단)
                val productModules = listOf(project)
                val productSourceRoots = productModules.flatMap { module ->
                    listOf("src/main/kotlin", "src/main/java").map(module.projectDir::resolve).filter { root -> root.isDirectory }
                }
                it.inputs.files(productSourceRoots)
                    .withPropertyName("architectureSources")
                    .withPathSensitivity(PathSensitivity.RELATIVE)
                // 디버그 소스는 미리보기만 담는지 본다 — 없는 폴더도 입력으로 두어 생기면 다시 돈다
                it.inputs.files(productModules.map { module -> module.projectDir.resolve("src/debug") })
                    .withPropertyName("architectureDebugSources")
                    .withPathSensitivity(PathSensitivity.RELATIVE)
                val debugSourceRoots = productModules.flatMap { module ->
                    listOf("src/debug/kotlin", "src/debug/java").map(module.projectDir::resolve).filter { root -> root.isDirectory }
                }
                it.systemProperty("typen.architecture.debugSourceRoots", debugSourceRoots.joinToString(",") { root -> root.absolutePath })
                it.systemProperty("typen.architecture.sourceRoots", productSourceRoots.joinToString(",") { root -> root.absolutePath })
                it.systemProperty("typen.architecture.moduleDirs", productModules.joinToString(",") { module -> module.projectDir.absolutePath })
                // Overview §4.4 의 의존 표와 규칙별 수를 배치표 · 예외 목록과 대조한다 — 문서만 바뀌어도 다시 돌도록 입력으로 배선한다
                val overview = project.rootProject.layout.projectDirectory.file("docs/Overview.md").asFile
                it.inputs.file(overview).withPropertyName("architectureOverview").withPathSensitivity(PathSensitivity.RELATIVE)
                it.systemProperty("typen.architecture.overview", overview.absolutePath)
                it.systemProperty(
                    "typen.architecture.reportDir",
                    project.layout.buildDirectory.dir("reports/architecture").get().asFile.absolutePath
                )
            }
        }
    }
}

// main 에서 막아 둔 생성자(표지 TextRunConstructor · StrokeLodConstructor)를 테스트 컴파일에 허용한다
optInTestOnlyConstructors()

// ===== 수식 엔진의 빌드 =====
// Android 대상(arm64-v8a)은 cargo-ndk 로 빌드해 빌드 유형마다 jniLibs 생성 원천으로 싣고, 호스트 대상은 엔진 통합 테스트와
// Rust 테스트용으로 빌드한다. Rust 는 debug 앱에서도 release 프로필로 빌드한다(조판 시간 실측은 최적화한 엔진의 값이어야
// 한다). 툴체인 판은 크레이트의 rust-toolchain.toml 이 고정한다. cargo · cargo-ndk 는 ~/.cargo/bin 을 먼저 찾는다 —
// Gradle daemon 의 PATH 에 그 디렉터리가 없을 수 있다.

/**
 * cargo-ndk 로 Android 라이브러리를 빌드해 [jniLibsDir]/<ABI>/ 에 놓는 작업 — 출력 디렉터리는 AGP 가 정하고, 실행마다 비운 뒤
 * 채운다(이름이 바뀌거나 없어진 라이브러리가 남아 APK 에 함께 실리지 않게).
 */
abstract class CargoNdkBuild : Exec() {
    @get:OutputDirectory
    abstract val jniLibsDir: DirectoryProperty
}

val cargoBinDir = File(providers.systemProperty("user.home").get(), ".cargo/bin")
val cargoExecutable = listOf("cargo", "cargo.exe").map(cargoBinDir::resolve).firstOrNull { it.canExecute() }?.absolutePath ?: "cargo"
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
    // ===== Jetpack Compose =====
    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    androidTestImplementation(composeBom)

    // Compose UI
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")

    // Material 3
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // Foundation
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.foundation:foundation-layout")

    // Integration with Activities
    implementation(libs.androidx.activity.compose)

    // ViewModel integration
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    // StateFlow integration
    implementation(libs.androidx.lifecycle.runtime.compose)

    // Compose Tooling (Debug only)
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    // Compose Testing
    testImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")

    // ===== Core Android =====
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)

    // Lifecycle & ViewModel
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.ktx)

    // Coroutines
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.core)

    // Serialization
    implementation(libs.kotlinx.serialization.json)

    // DataStore (typed — 사용자 설정 영속화)
    implementation(libs.androidx.datastore.core)

    // Koin DI
    implementation(libs.koin.android)
    implementation(libs.koin.androidx.compose)

    // 프레임 측정 trace 구간의 trace {} (구간 이름 · 비용은 domain/common/tracing/TraceSectionNames)
    implementation(libs.androidx.tracing.ktx)

    // 기준 프로필 설치 — 프레임 측정의 CompilationMode 가 API 34 이상 기기에서 1.4.0 이상을 요구한다(Compose 전이 판은 1.3.1)
    implementation(libs.androidx.profileinstaller)

    // Navigation Compose
    implementation(libs.androidx.navigation.compose)

    // Testing
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)

    // Unit Testing (추가)
    testImplementation(libs.mockito.kotlin)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.koin.test)
    testImplementation(kotlin("reflect")) // 테마 값을 모두 훑는 검사
    testImplementation(libs.turbine)
    testImplementation(libs.androidx.test.core) // ApplicationProvider for unit tests

    // UI Testing (추가)
    // 테스트 코드는 쓰지 않지만 빼면 계측 테스트가 빌드되지 않는다 — 앱이 고정한 concurrent-futures 1.1.0 과 androidx.test 가 요구하는 1.2.0 이
    // 충돌한다
    androidTestImplementation(libs.androidx.espresso.contrib)
    androidTestImplementation(libs.androidx.test.uiautomator)

    // Robolectric (빠른 UI 테스트)
    testImplementation(libs.robolectric)

    // 구조 검사 — 컴파일된 클래스의 참조와 Kotlin 선언의 종류를 읽는다
    testImplementation(libs.asm)
    testImplementation(libs.kotlin.metadata.jvm)

    // 길이 단위를 섞은 견본이 컴파일되지 않는지 — 견본을 실제로 컴파일해 본다
    testImplementation(libs.kotlin.compiler.embeddable)

    // Assertion Libraries
    testImplementation(libs.truth)
    testImplementation(testFixtures(project(":source-gate"))) // stripKotlinComments · kotlinCodeOnly
    androidTestImplementation(libs.truth)
}
