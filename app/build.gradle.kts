plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
    id("typen.compose")
    id("typen.unit-test")
}

// 수식 엔진(Rust 크레이트 typen-formula) 경로 — 아래 cargo 작업과 단위 테스트 배선이 함께 쓴다
val formulaCrateDir = layout.projectDirectory.dir("src/main/rust/typen-formula")
val formulaCargoTargetDir = layout.buildDirectory.dir("rust/target").get().asFile
/** 호스트용 수식 엔진 라이브러리(cargoBuildHost 산출) — 엔진 통합 테스트가 적재한다. */
val formulaHostLibrary = formulaCargoTargetDir.resolve("release/libtypen_formula.so")
/** 앱에 싣는 폰트의 자산 디렉터리 — Rust 테스트와, 폰트를 파일로 읽는 단위 테스트가 쓴다. */
val fontDir = rootProject.layout.projectDirectory.dir("core/typography/src/main/assets/fonts")

android {
    namespace = "com.starpiece.typen"
    compileSdk = libs.versions.compileSdk.get().toInt()
    // 수식 엔진(Rust) 교차 빌드에 쓰는 NDK — 16KB 페이지 정렬은 r28 이상 기본
    ndkVersion = "30.0.16248370"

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
    kotlinOptions {
        jvmTarget = "11"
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
                // 엔진 판 고정 가드가 읽는 크레이트 선언 · 잠금 파일 · 엔진 판 문면 — 라이브러리 바이트가 그대로인 판 지정 변경에도 다시 돈다
                it.inputs.files(
                    formulaCrateDir.file("Cargo.toml"),
                    formulaCrateDir.file("Cargo.lock"),
                    formulaCrateDir.file("src/lib.rs"),
                ).withPropertyName("formulaPinGuardCrate").withPathSensitivity(PathSensitivity.RELATIVE)

                // 수식 엔진 통합 테스트가 읽는 호스트용 네이티브 라이브러리 — 만드는 작업(아래 cargoBuildHost)과 Rust 테스트
                // (cargoTestHost)를 먼저 돌리고, 라이브러리를 입력으로 배선해 엔진이 바뀌면 테스트가 다시 돈다(stale-pass 차단).
                // 탐색 경로는 덮어쓰지 않고 앞에 더한다
                it.dependsOn("cargoBuildHost", "cargoTestHost")
                it.inputs.file(formulaHostLibrary)
                    .withPropertyName("formulaHostLibrary")
                    .withPathSensitivity(PathSensitivity.NONE)
                it.systemProperty(
                    "java.library.path",
                    listOfNotNull(formulaHostLibrary.parentFile.absolutePath, System.getProperty("java.library.path"))
                        .joinToString(File.pathSeparator)
                )
                // 폰트를 파일로 읽는 테스트(실제 수식 엔진 · 글자 폭 예산 · 수식 폰트 고정) — 다른 모듈의 자산이라 입력으로 배선한다
                it.inputs.dir(fontDir).withPropertyName("fonts").withPathSensitivity(PathSensitivity.RELATIVE)
                it.systemProperty("typen.fontDir", fontDir.asFile.absolutePath)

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
                it.doFirst { renderBaselineReportDir.deleteRecursively() }
            }
        }
    }
}

// main 에서 막아 둔 생성자(표지 TextRunConstructor · StrokeLodConstructor)를 테스트 컴파일에 허용한다
optInTestOnlyConstructors()

// ── 수식 엔진(Rust 크레이트 typen-formula) 빌드 ─────────────────────────────────────────────────────────────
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

val cargoBinDir = File(providers.environmentVariable("HOME").get(), ".cargo/bin")
val cargoExecutable = cargoBinDir.resolve("cargo").takeIf { it.canExecute() }?.absolutePath ?: "cargo"
val cargoSearchPath = listOf(cargoBinDir.absolutePath, providers.environmentVariable("PATH").getOrElse(""))
    .joinToString(File.pathSeparator)
val formulaCrateInputs = listOf("src", "Cargo.toml", "Cargo.lock", "rust-toolchain.toml").map { formulaCrateDir.file(it).asFile }
val androidNdkDir = androidComponents.sdkComponents.ndkDirectory

androidComponents {
    onVariants { variant ->
        val cargoBuildAndroid = tasks.register<CargoNdkBuild>(
            "cargoBuildAndroid${variant.name.replaceFirstChar { it.uppercase() }}"
        ) {
            description = "수식 엔진 Rust 라이브러리를 arm64-v8a 로 빌드한다 (${variant.name})"
            workingDir = formulaCrateDir.asFile
            executable = cargoExecutable
            environment("CARGO_TARGET_DIR", formulaCargoTargetDir.absolutePath)
            environment("PATH", cargoSearchPath)
            inputs.files(formulaCrateInputs).withPropertyName("formulaCrate").withPathSensitivity(PathSensitivity.RELATIVE)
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
    workingDir = formulaCrateDir.asFile
    commandLine(cargoExecutable, "build", "--release", "--locked", "--features", "test-hooks")
    environment("CARGO_TARGET_DIR", formulaCargoTargetDir.absolutePath)
    environment("PATH", cargoSearchPath)
    inputs.files(formulaCrateInputs).withPropertyName("formulaCrate").withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.file(formulaHostLibrary)
}

tasks.register<Exec>("cargoTestHost") {
    description = "수식 엔진 Rust 단위 테스트를 돌린다 (단위 테스트 전체 실행에 함께 걸린다)"
    workingDir = formulaCrateDir.asFile
    commandLine(cargoExecutable, "test", "--release", "--locked", "--features", "test-hooks")
    environment("CARGO_TARGET_DIR", formulaCargoTargetDir.absolutePath)
    environment("PATH", cargoSearchPath)
    inputs.files(formulaCrateInputs).withPropertyName("formulaCrate").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir(fontDir).withPropertyName("formulaFonts")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    val okMarker = layout.buildDirectory.file("rust/host/cargo-test.ok").get().asFile
    outputs.file(okMarker)
    doLast { okMarker.writeText("ok\n") }
}

dependencies {
    implementation(project(":core:document"))
    implementation(project(":core:layout"))
    implementation(project(":core:rendering"))
    implementation(project(":core:storage"))
    implementation(project(":core:typography"))
    implementation(project(":platform:logging:android"))
    implementation(project(":platform:logging:api"))
    testImplementation(testFixtures(project(":core:document"))) // TestBodies · TestDocuments
    testImplementation(testFixtures(project(":core:layout"))) // 시험용 텍스트 측정 · 줄바꿈
    testImplementation(testFixtures(project(":core:rendering"))) // 렌더 기록 · 시험용 렌더러
    testImplementation(testFixtures(project(":core:storage"))) // 시험용 직렬화기 · 저장 세션 관측 · 시험 파일
    testImplementation(testFixtures(project(":core:typography"))) // 실제 폰트의 측정 · 래스터 조립
    testImplementation(testFixtures(project(":platform:logging:api"))) // RecordingLogger
    testImplementation(project(":core:testing")) // BaseTest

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
    testImplementation(libs.turbine)
    testImplementation(libs.androidx.arch.core.testing) // InstantTaskExecutorRule
    testImplementation(libs.androidx.test.core) // ApplicationProvider for unit tests
    testImplementation(libs.androidx.test.ext.junit) // AndroidJUnit4 for unit tests

    // UI Testing (추가)
    androidTestImplementation(libs.androidx.espresso.contrib)
    androidTestImplementation(libs.androidx.espresso.intents)
    androidTestImplementation(libs.androidx.test.uiautomator)

    // Robolectric (빠른 UI 테스트)
    testImplementation(libs.robolectric)

    // Assertion Libraries
    testImplementation(libs.truth)
    testImplementation(testFixtures(project(":source-gate"))) // stripKotlinComments · kotlinCodeOnly
    androidTestImplementation(libs.truth)

    // Koin Test
    testImplementation(libs.koin.test)
    testImplementation(libs.koin.test.junit4)

    // Kotlin Reflection (테마 객체 프로퍼티 반사 열거 — memberProperties 기반 값 추출)
    testImplementation(kotlin("reflect"))
}